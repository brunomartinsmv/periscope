package br.ufmt.periscope.repository;

import br.ufmt.periscope.indexer.resources.search.FuzzyTokenSimilaritySearch;
import br.ufmt.periscope.model.Applicant;
import br.ufmt.periscope.model.ApplicantType;
import br.ufmt.periscope.model.Country;
import br.ufmt.periscope.model.Patent;
import br.ufmt.periscope.model.Project;
import br.ufmt.periscope.model.State;
import br.ufmt.periscope.report.Pair;
import br.ufmt.periscope.util.Filters;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Accumulators;
import com.mongodb.client.model.Aggregates;
import dev.morphia.Datastore;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bson.Document;
import org.bson.conversions.Bson;

/**
 * This class have the methods with the queries for Applicant
 */
@RequestScoped
@Named
public class ApplicantRepository {

    record PagedDocs(List<Document> items, int total) {
    }

    private @Inject
    Datastore ds;
    private Project currentProject;
    private int count;
    private @Inject
    FuzzyTokenSimilaritySearch fs;

    private MongoCollection<Document> patentDocs() {
        return ds.getCollection(Patent.class).withDocumentClass(Document.class);
    }

    public List<String> getApplicants(Project project, String begins) {
        return autocompleteNames(patentDocs(), project, "applicants", begins);
    }

    public List<Pair> getMainApplicants(Project currentProject, int limit, Filters filtro) {
        Document match = new Document("project.$id", currentProject.getId())
                .append("blacklisted", false)
                .append("applicants", new Document("$exists", true));
        if (filtro != null) {
            if (filtro.isComplete()) {
                match.append("completed", true);
            }
            if (filtro.getInicio() != null && filtro.getFim() != null) {
                String dateField = filtro.getSelecionaData() == 1 ? "publicationDate" : "applicationDate";
                match.append(dateField,
                        new Document("$gte", filtro.getInicio()).append("$lte", filtro.getFim()));
            }
        }

        List<Bson> pipeline = new ArrayList<>();
        pipeline.add(Aggregates.match(match));
        pipeline.add(Aggregates.unwind("$applicants"));
        if (filtro != null && filtro.getApplicantType() != null && !filtro.getApplicantType().isEmpty()) {
            pipeline.add(Aggregates.match(new Document("$or", Arrays.asList(
                    new Document("applicants.type.name", filtro.getApplicantType()),
                    new Document("applicants.nature.name", filtro.getApplicantType())))));
        }
        pipeline.add(Aggregates.group("$applicants.name", Accumulators.sum("value", 1)));
        pipeline.add(Aggregates.sort(new Document("value", -1)));
        pipeline.add(Aggregates.limit(limit));

        List<Document> output = patentDocs().aggregate(pipeline).into(new ArrayList<>());
        List<Pair> pairs = new ArrayList<>();
        for (Document doc : output) {
            Object id = doc.get("_id");
            if (id == null) {
                continue;
            }
            pairs.add(new Pair(id.toString(), toInt(doc.get("value"))));
        }
        return pairs;
    }

    public Set<String> getApplicantSugestions(Project project, int top, String... names) {
        Set<String> results = new HashSet<String>();

        for (String name : names) {
            List<org.apache.lucene.document.Document> docs =
                    fs.search("applicant", project.getId().toString(), name, top);
            for (org.apache.lucene.document.Document doc : docs) {
                results.add(doc.get("applicant"));
            }
        }

        return results;
    }

    public List<Applicant> load(int first, int pageSize, String sortField, int sortOrder,
            Map<String, String> filters, List<Applicant> list) {
        List<String> excludedNames = null;
        if (list != null && !list.isEmpty()) {
            excludedNames = new ArrayList<>();
            for (Applicant ap : list) {
                excludedNames.add(ap.getName());
            }
        }
        Document idData = new Document("name", "$applicants.name")
                .append("country", "$applicants.country")
                .append("state", "$applicants.state")
                .append("acronym", "$applicants.acronym")
                .append("type", "$applicants.type")
                .append("nature", "$applicants.nature")
                .append("harmonized", "$applicants.harmonized");

        PagedDocs page = runPagedEntityQuery(
                patentDocs(), currentProject, "applicants", idData,
                filters, excludedNames, first, pageSize, sortField, sortOrder);
        this.setCount(page.total());

        List<Applicant> datasource = new ArrayList<Applicant>();
        for (Document aux : page.items()) {
            Document result = aux.get("_id", Document.class);
            if (result == null) {
                continue;
            }
            Applicant applicant = new Applicant();
            if (result.get("name") != null) {
                applicant.setName(result.get("name").toString());
            }
            if (result.get("acronym") != null) {
                applicant.setAcronym(result.get("acronym").toString());
            }
            Document nature = result.get("type", Document.class);
            if (nature == null) {
                nature = result.get("nature", Document.class);
            }
            if (nature != null) {
                ApplicantType realApplicantType = new ApplicantType();
                realApplicantType.setName((String) nature.get("name"));
                applicant.setType(realApplicantType);
            } else {
                applicant.setType(null);
            }

            Document country = result.get("country", Document.class);
            if (country != null) {
                Country realCountry = new Country();
                realCountry.setAcronym((String) country.get("acronym"));
                realCountry.setName((String) country.get("name"));
                applicant.setCountry(realCountry);
            } else {
                applicant.setCountry(null);
            }

            Document state = result.get("state", Document.class);
            if (state != null) {
                State realState = new State();
                realState.setAcronym((String) state.get("acronym"));
                realState.setRegion((String) state.get("region"));
                realState.setName((String) state.get("name"));
                applicant.setState(realState);
            } else {
                applicant.setState(null);
            }
            Boolean harmonized = result.getBoolean("harmonized");
            applicant.setHarmonized(harmonized);
            applicant.setDocumentCount(toInt(aux.get("documentCount")));
            datasource.add(applicant);
        }

        return datasource;
    }

    public List<Applicant> load(int first, int pageSize, String sortField, int sortOrder,
            Map<String, String> filters) {
        return load(first, pageSize, sortField, sortOrder, filters, null);
    }

    static List<String> autocompleteNames(
            MongoCollection<Document> coll, Project project, String arrayField, String begins) {
        List<Bson> pipeline = new ArrayList<>();
        pipeline.add(Aggregates.match(com.mongodb.client.model.Filters.and(
                com.mongodb.client.model.Filters.eq("project.$id", project.getId()),
                com.mongodb.client.model.Filters.eq("blacklisted", false))));
        pipeline.add(Aggregates.unwind("$" + arrayField));
        pipeline.add(Aggregates.match(com.mongodb.client.model.Filters.regex(
                arrayField + ".name", "^" + java.util.regex.Pattern.quote(begins != null ? begins : ""), "i")));
        pipeline.add(Aggregates.group("$" + arrayField + ".name"));

        List<Document> output = coll.aggregate(pipeline).into(new ArrayList<>());
        List<String> lista = new ArrayList<>();
        for (Document doc : output) {
            Object id = doc.get("_id");
            if (id != null) {
                lista.add(id.toString());
            }
        }
        return lista;
    }

    static PagedDocs runPagedEntityQuery(
            MongoCollection<Document> coll,
            Project project,
            String arrayField,
            Document idData,
            Map<String, String> filters,
            List<String> excludedNames,
            int first,
            int pageSize,
            String sortField,
            int sortOrder) {
        Document matchProj = new Document("project.$id", project.getId())
                .append("blacklisted", false);

        List<Bson> sharedStages = new ArrayList<>();
        sharedStages.add(Aggregates.unwind("$" + arrayField));

        if (filters != null && !filters.isEmpty()) {
            Document matchFilterItem = new Document();
            for (Map.Entry<String, String> entry : filters.entrySet()) {
                String value = java.util.regex.Pattern.quote(entry.getValue());
                matchFilterItem.put(arrayField + "." + entry.getKey(),
                        new Document("$regex", value).append("$options", "i"));
            }
            sharedStages.add(Aggregates.match(matchFilterItem));
        }

        if (excludedNames != null && !excludedNames.isEmpty()) {
            sharedStages.add(Aggregates.match(
                    new Document(arrayField + ".name", new Document("$nin", excludedNames))));
        }

        Document groupFields = new Document("_id", idData)
                .append("documentCount", new Document("$sum", 1));
        sharedStages.add(new Document("$group", groupFields));

        List<Bson> totalPipeline = new ArrayList<>();
        totalPipeline.add(Aggregates.match(matchProj));
        totalPipeline.addAll(sharedStages);
        totalPipeline.add(new Document("$group",
                new Document("_id", "nome").append("documentCount", new Document("$sum", 1))));

        int total = 0;
        List<Document> outputListTotal = coll.aggregate(totalPipeline).into(new ArrayList<>());
        for (Document result : outputListTotal) {
            total = toInt(result.get("documentCount"));
            break;
        }

        List<Bson> pagePipeline = new ArrayList<>();
        pagePipeline.add(Aggregates.match(matchProj));
        pagePipeline.addAll(sharedStages);
        if (sortField != null) {
            String sortKey = "documentCount".equals(sortField) ? sortField : "_id." + sortField;
            pagePipeline.add(Aggregates.sort(new Document(sortKey, sortOrder == 0 ? 1 : -1)));
        } else {
            pagePipeline.add(Aggregates.sort(new Document("_id.name", 1)));
        }
        pagePipeline.add(Aggregates.skip(first));
        pagePipeline.add(Aggregates.limit(pageSize));

        List<Document> items = coll.aggregate(pagePipeline).into(new ArrayList<>());
        return new PagedDocs(items, total);
    }

    static int toInt(Object value) {
        if (value == null) {
            return 0;
        }
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        return Integer.parseInt(value.toString());
    }

    public int getCount() {
        return count;
    }

    public void setCount(int count) {
        this.count = count;
    }

    public Project getCurrentProject() {
        return currentProject;
    }

    public void setCurrentProject(Project currentProject) {
        this.currentProject = currentProject;
    }
}
