package br.ufmt.periscope.repository;

import br.ufmt.periscope.importer.PatentImporter;
import br.ufmt.periscope.importer.decorator.PatentValidator;
import br.ufmt.periscope.indexer.PatentIndexer;
import br.ufmt.periscope.model.Patent;
import br.ufmt.periscope.model.Project;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import dev.morphia.Datastore;
import dev.morphia.query.FindOptions;
import dev.morphia.query.Query;
import static dev.morphia.query.filters.Filters.eq;
import static dev.morphia.query.filters.Filters.regex;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import jakarta.inject.Inject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Named;
import org.bson.Document;
import org.bson.types.ObjectId;

@ApplicationScoped
@Named
public class PatentRepository {

    private static final Logger LOG = Logger.getLogger(PatentRepository.class.getName());

    @Inject
    private Datastore ds;
    @Inject
    private PatentIndexer patentIndexer;
    @Inject
    private PatentValidator validator;

    public void savePatentToDatabase(PatentImporter patents, Project project) {
        savePatentToDatabase(patents, project, null);
    }

    public void savePatentToDatabase(PatentImporter patents, Project project, List<String> indexingWarnings) {
        List<Patent> patentsCache = new ArrayList<Patent>();
        Set<String> seenKeys = new HashSet<String>();
        int cont = 0;
        if (project.getPatents() == null) {
            project.setPatents(new ArrayList<Patent>());
        }
        while (patents.hasNext()) {
            Patent p = patents.next();
            if (p == null) {
                continue;
            }
            p.setProject(project);
            String dedupeKey = patentDedupeKey(p);
            if (dedupeKey != null && !seenKeys.add(dedupeKey)) {
                continue;
            }

            if (!patentExistsForProject(p, project)) {
                project.getPatents().add(p);
                patentsCache.add(p);
                cont++;
            }
            if (cont >= 30) {
                flushImportBatch(patentsCache, project, indexingWarnings);
                patentsCache.clear();
                cont = 0;
            }
        }
        if (cont > 0) {
            flushImportBatch(patentsCache, project, indexingWarnings);
            patentsCache.clear();
        }
    }

    private void flushImportBatch(List<Patent> patentsCache, Project project, List<String> indexingWarnings) {
        ds.save(patentsCache);
        ds.save(project);
        try {
            patentIndexer.indexPatents(patentsCache, project);
        } catch (RuntimeException ex) {
            LOG.log(Level.WARNING, "Lucene indexing warning after saving imported batch", ex);
            if (indexingWarnings != null) {
                indexingWarnings.add("Imported with indexing warning: " + ex.getMessage());
            }
        }
    }

    private static String patentDedupeKey(Patent patent) {
        if (patent.getPublicationNumber() != null && !patent.getPublicationNumber().isEmpty()) {
            return "pub:" + patent.getPublicationNumber();
        }
        if (patent.getApplicationNumber() != null && !patent.getApplicationNumber().isEmpty()) {
            return "app:" + patent.getApplicationNumber();
        }
        return null;
    }

    public void savePatentToDatabase(Patent p, Project project) {
        p.setProject(project);
        if (project.getPatents() == null) {
            project.setPatents(new ArrayList<Patent>());
        }
        if (!patentExistsForProject(p, project)) {
            validator.validate(p);
            project.getPatents().add(p);
            ds.save(p);
            ds.save(project);
            patentIndexer.indexPatent(p);
        }
    }

    public boolean patentExistsForProject(Patent patent, Project project) {
        if (patent.getPublicationNumber() != null && !patent.getPublicationNumber().equals("")) {
            return ds.find(Patent.class)
                    .filter(
                            eq("publicationNumber", patent.getPublicationNumber()),
                            eq("project", project))
                    .count() > 0;
        }
        return ds.find(Patent.class)
                .filter(
                        eq("applicationNumber", patent.getApplicationNumber()),
                        eq("project", project))
                .count() > 0;
    }

    public void savePatent(Patent patent) {
        validator.validate(patent);
        ds.save(patent);
        patentIndexer.indexPatent(patent);
    }

    public PatentPage loadPage(Project project, boolean blacklistedFlag, Boolean completedFlag,
            int first, int pageSize, String sortField, int sortOrder,
            Map<String, String> filters) {
        Query<Patent> query = ds.find(Patent.class)
                .filter(
                        eq("project", project),
                        eq("blacklisted", blacklistedFlag));
        if (completedFlag != null) {
            query.filter(eq("completed", completedFlag));
        }
        applyContainsFilters(query, filters);
        long total = query.count();

        FindOptions options = new FindOptions().skip(first).limit(pageSize);
        applySort(options, sortField, sortOrder);
        // Do NOT include "project": Morphia @Reference resolves it while the
        // outer cursor is open and exhausts the Mongo connection pool.
        options.projection().include(
                "_id", "applicationCountry", "titleSelect", "mainClassification",
                "publicationDate", "publicationNumber", "applicationDate", "applicationNumber",
                "applicants", "inventors",
                "blacklisted", "presentationFile", "patentInfo");
        return new PatentPage(query.iterator(options).toList(), total);
    }

    public PatentPage loadBrazilianPage(Project project, boolean blacklistedFlag,
            int first, int pageSize, String sortField, int sortOrder,
            Map<String, String> filters) {
        Query<Patent> query = ds.find(Patent.class)
                .filter(
                        eq("project", project),
                        eq("blacklisted", blacklistedFlag),
                        eq("priorities.country.acronym", "BR"));
        applyContainsFilters(query, filters);
        long total = query.count();

        FindOptions options = new FindOptions().skip(first).limit(pageSize);
        applySort(options, sortField, sortOrder);
        options.projection().include(
                "_id", "titleSelect", "mainClassification", "publicationDate", "publicationNumber",
                "applicationDate", "applicationNumber", "applicationCountry",
                "applicants", "inventors", "blacklisted", "completed",
                "presentationFile", "patentInfo");
        return new PatentPage(query.iterator(options).toList(), total);
    }

    public record PatentPage(List<Patent> content, long total) {
    }

    public String findProjectIdByFileId(ObjectId fileId) {
        if (fileId == null) {
            return null;
        }
        MongoCollection<Document> coll = ds.getDatabase()
                .getCollection(ds.getMapper().getEntityModel(Patent.class).getCollectionName());
        Document raw = coll.find(Filters.or(
                        Filters.eq("presentationFile.$id", fileId),
                        Filters.eq("patentInfo.$id", fileId),
                        Filters.eq("presentationFile", fileId),
                        Filters.eq("patentInfo", fileId)))
                .projection(com.mongodb.client.model.Projections.include("project"))
                .first();
        if (raw == null) {
            return null;
        }
        return extractRefId(raw.get("project"));
    }

    public static String extractRefId(Object ref) {
        if (ref == null) {
            return null;
        }
        if (ref instanceof com.mongodb.DBRef dbRef) {
            Object id = dbRef.getId();
            return id != null ? id.toString() : null;
        }
        if (ref instanceof Document doc) {
            Object id = doc.get("$id");
            if (id == null) {
                id = doc.get("_id");
            }
            return id != null ? id.toString() : null;
        }
        if (ref instanceof ObjectId oid) {
            return oid.toString();
        }
        return null;
    }

    private void applyContainsFilters(Query<Patent> query, Map<String, String> filters) {
        if (filters == null) {
            return;
        }
        for (Map.Entry<String, String> entry : filters.entrySet()) {
            Pattern pattern = Pattern.compile(Pattern.quote(entry.getValue()), Pattern.CASE_INSENSITIVE);
            query.filter(regex(entry.getKey(), pattern));
        }
    }

    private void applySort(FindOptions options, String sortField, int sortOrder) {
        if (sortField == null) {
            return;
        }
        if (sortOrder == 1) {
            options.sort(dev.morphia.query.Sort.descending(sortField));
        } else {
            options.sort(dev.morphia.query.Sort.ascending(sortField));
        }
    }

}
