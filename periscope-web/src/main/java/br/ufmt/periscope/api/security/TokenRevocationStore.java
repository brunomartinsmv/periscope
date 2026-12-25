package br.ufmt.periscope.api.security;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.ReplaceOptions;
import com.mongodb.client.model.UpdateOptions;
import com.mongodb.client.model.Updates;
import dev.morphia.Datastore;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.ws.rs.ServiceUnavailableException;
import java.time.Instant;
import java.util.Date;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bson.Document;

/**
 * Tracks revoked JWT IDs ({@code jti}) until expiration.
 * Uses an in-memory map for fast checks and mirrors to MongoDB ({@code revoked_tokens})
 * when a Morphia {@link Datastore} is active.
 */
@ApplicationScoped
public class TokenRevocationStore {

    private static final Logger LOG = Logger.getLogger(TokenRevocationStore.class.getName());
    private static final String COLLECTION = "revoked_tokens";
    private static final String USER_VERSIONS_COLLECTION = "revoked_token_versions";

    @Inject
    private Instance<Datastore> datastoreInstance;

    private final ConcurrentHashMap<String, Long> revokedMemory = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> minUserVersionMemory = new ConcurrentHashMap<>();
    private volatile boolean ttlIndexEnsured = false;

    public void revoke(String jti, long expEpochSeconds) {
        if (jti == null || jti.isBlank()) {
            return;
        }
        purgeExpiredMemory();
        revokedMemory.put(jti, expEpochSeconds);

        try {
            MongoCollection<Document> coll = mongoCollection();
            if (coll != null) {
                ensureTtlIndex(coll);
                Document doc = new Document("_id", jti)
                        .append("expireAt", Date.from(Instant.ofEpochSecond(expEpochSeconds)));
                coll.replaceOne(Filters.eq("_id", jti), doc, new ReplaceOptions().upsert(true));
            }
        } catch (RuntimeException ex) {
            LOG.log(Level.SEVERE, "Failed to persist JWT revocation in MongoDB; in-memory entry retained", ex);
        }
    }

    public boolean isRevoked(String jti) {
        if (jti == null || jti.isBlank()) {
            return false;
        }
        purgeExpiredMemory();
        Long exp = revokedMemory.get(jti);
        if (exp != null && exp > Instant.now().getEpochSecond()) {
            return true;
        }
        try {
            MongoCollection<Document> coll = mongoCollection();
            if (coll != null) {
                Document found = coll.find(Filters.eq("_id", jti)).first();
                if (found != null) {
                    Date expireAt = found.getDate("expireAt");
                    if (expireAt == null || expireAt.after(new Date())) {
                        revokedMemory.put(jti,
                                expireAt != null ? expireAt.toInstant().getEpochSecond() : Long.MAX_VALUE);
                        return true;
                    }
                }
            }
        } catch (RuntimeException ex) {
            LOG.log(Level.SEVERE, "Failed checking JWT revocation in MongoDB; failing closed", ex);
            throw new ServiceUnavailableException("Token revocation store unavailable", (Long) null, ex);
        }
        return false;
    }

    public void revokeAllForUserBeforeVersion(String username, long minValidVersion) {
        if (username == null || username.isBlank() || minValidVersion <= 0L) {
            return;
        }
        minUserVersionMemory.merge(username, minValidVersion, Math::max);
        try {
            MongoCollection<Document> coll = mongoCollection(USER_VERSIONS_COLLECTION);
            if (coll != null) {
                coll.updateOne(
                        Filters.eq("_id", username),
                        Updates.combine(
                                Updates.max("minTokenVersion", minValidVersion),
                                Updates.set("updatedAt", new Date())),
                        new UpdateOptions().upsert(true));
            }
        } catch (RuntimeException ex) {
            LOG.log(Level.SEVERE, "Failed to persist token version revocation in MongoDB; in-memory entry retained", ex);
        }
    }

    public boolean isVersionRevoked(String username, long tokenVersion) {
        if (username == null || username.isBlank()) {
            return false;
        }
        Long memMin = minUserVersionMemory.get(username);
        if (memMin != null && tokenVersion < memMin) {
            return true;
        }
        try {
            MongoCollection<Document> coll = mongoCollection(USER_VERSIONS_COLLECTION);
            if (coll != null) {
                Document found = coll.find(Filters.eq("_id", username)).first();
                if (found != null) {
                    Object raw = found.get("minTokenVersion");
                    if (raw instanceof Number n) {
                        long dbMin = n.longValue();
                        minUserVersionMemory.merge(username, dbMin, Math::max);
                        return tokenVersion < dbMin;
                    }
                }
            }
        } catch (RuntimeException ex) {
            LOG.log(Level.SEVERE, "Failed checking token version revocation in MongoDB; failing closed", ex);
            throw new ServiceUnavailableException("Token revocation store unavailable", (Long) null, ex);
        }
        return false;
    }

    private void purgeExpiredMemory() {
        long now = Instant.now().getEpochSecond();
        revokedMemory.entrySet().removeIf(e -> e.getValue() <= now);
    }

    private MongoCollection<Document> mongoCollection() {
        return mongoCollection(COLLECTION);
    }

    private MongoCollection<Document> mongoCollection(String collectionName) {
        if (datastoreInstance == null || datastoreInstance.isUnsatisfied() || datastoreInstance.isAmbiguous()) {
            return null;
        }
        Datastore ds = datastoreInstance.get();
        return ds != null ? ds.getDatabase().getCollection(collectionName) : null;
    }

    private void ensureTtlIndex(MongoCollection<Document> coll) {
        if (ttlIndexEnsured) {
            return;
        }
        synchronized (this) {
            if (!ttlIndexEnsured) {
                coll.createIndex(new Document("expireAt", 1),
                        new IndexOptions().expireAfter(0L, TimeUnit.SECONDS));
                ttlIndexEnsured = true;
            }
        }
    }
}
