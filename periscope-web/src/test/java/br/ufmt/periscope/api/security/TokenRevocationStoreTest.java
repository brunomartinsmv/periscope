package br.ufmt.periscope.api.security;

import com.mongodb.client.FindIterable;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.UpdateOptions;
import dev.morphia.Datastore;
import jakarta.enterprise.inject.Instance;
import jakarta.ws.rs.ServiceUnavailableException;
import java.lang.reflect.Field;
import java.time.Instant;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TokenRevocationStoreTest {

    @Test
    void revokesAndPurgesExpiredInMemoryWithoutDatastore() {
        TokenRevocationStore store = new TokenRevocationStore();
        long future = Instant.now().getEpochSecond() + 3600;
        long past = Instant.now().getEpochSecond() - 10;

        store.revoke("jti-active", future);
        store.revoke("jti-expired", past);

        assertThat(store.isRevoked("jti-active")).isTrue();
        assertThat(store.isRevoked("jti-expired")).isFalse();
        assertThat(store.isRevoked("jti-unknown")).isFalse();
        assertThat(store.isRevoked(null)).isFalse();
    }

    @Test
    void revokesAllTokensBelowMinUserVersion() {
        TokenRevocationStore store = new TokenRevocationStore();
        assertThat(store.isVersionRevoked("admin", 0L)).isFalse();

        store.revokeAllForUserBeforeVersion("admin", 2L);

        assertThat(store.isVersionRevoked("admin", 0L)).isTrue();
        assertThat(store.isVersionRevoked("admin", 1L)).isTrue();
        assertThat(store.isVersionRevoked("admin", 2L)).isFalse();
        assertThat(store.isVersionRevoked("other", 0L)).isFalse();
    }

    @Test
    @SuppressWarnings("unchecked")
    void usesAtomicMaxUpdateAndFailsClosedWhenMongoUnavailable() throws Exception {
        TokenRevocationStore store = new TokenRevocationStore();
        Instance<Datastore> instance = mock(Instance.class);
        Datastore ds = mock(Datastore.class);
        MongoDatabase db = mock(MongoDatabase.class);
        MongoCollection<Document> versionsColl = mock(MongoCollection.class);
        MongoCollection<Document> revokedColl = mock(MongoCollection.class);

        when(instance.isUnsatisfied()).thenReturn(false);
        when(instance.isAmbiguous()).thenReturn(false);
        when(instance.get()).thenReturn(ds);
        when(ds.getDatabase()).thenReturn(db);
        when(db.getCollection("revoked_token_versions")).thenReturn(versionsColl);
        when(db.getCollection("revoked_tokens")).thenReturn(revokedColl);

        Field f = TokenRevocationStore.class.getDeclaredField("datastoreInstance");
        f.setAccessible(true);
        f.set(store, instance);

        store.revokeAllForUserBeforeVersion("alice", 3L);

        ArgumentCaptor<Bson> updateCaptor = ArgumentCaptor.forClass(Bson.class);
        verify(versionsColl).updateOne(any(Bson.class), updateCaptor.capture(), any(UpdateOptions.class));
        assertThat(updateCaptor.getValue().toBsonDocument().toJson()).contains("$max").contains("minTokenVersion");

        FindIterable<Document> brokenIterable = mock(FindIterable.class);
        when(revokedColl.find(any(Bson.class))).thenReturn(brokenIterable);
        when(brokenIterable.first()).thenThrow(new RuntimeException("mongo down"));

        assertThatThrownBy(() -> store.isRevoked("unknown-jti"))
                .isInstanceOf(ServiceUnavailableException.class);
    }
}
