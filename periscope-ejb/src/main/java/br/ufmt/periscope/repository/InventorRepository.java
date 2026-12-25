package br.ufmt.periscope.repository;

import br.ufmt.periscope.indexer.resources.search.FuzzyTokenSimilaritySearch;
import br.ufmt.periscope.model.Country;
import br.ufmt.periscope.model.Inventor;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bson.Document;
import org.bson.conversions.Bson;

/**
 * This class have the methods with the queries for Inventor
 */
@RequestScoped
@Named
public class InventorRepository {

    private @Inject
    Datastore ds;
    private Project currentProject;
    private int count;
    private @Inject
    FuzzyTokenSimilaritySearch fs;

    private MongoCollection<Document> patentDocs() {
        return ds.getCollection(Patent.class).withDocumentClass(Document.class);
    }

    public List<Pair> updateInventors(Project currentProject, int limit, Filters filtro) {
        List<Bson> pipeline = new ArrayList<Bson>();

        pipeline.add(Aggregates.match(
                com.mongodb.client.model.Filters.eq("project.$id", currentProject.getId())));

        if (filtro.isComplete()) {
            pipeline.add(Aggregates.match(
                    com.mongodb.client.model.Filters.eq("completed", filtro.isComplete())));
        }

        if (filtro.getInicio() != null && filtro.getFim() != null) {
            if (filtro.getSelecionaData() == 1) {
                pipeline.add(Aggregates.match(new Document("publicationDate",
                        new Document("$gte", filtro.getInicio()).append("$lte", filtro.getFim()))));
            } else {
                pipeline.add(Aggregates.match(new Document("applicationDate",
                        new Document("$gte", filtro.getInicio()).append("$lte", filtro.getFim()))));
            }
        }

        pipeline.add(Aggregates.match(
                com.mongodb.client.model.Filters.eq("blacklisted", false)));
        pipeline.add(Aggregates.unwind("$inventors"));
        pipeline.add(Aggregates.group("$inventors",
                Accumulators.sum("applicationPerInventor", 1)));
        pipeline.add(Aggregates.sort(new Document("applicationPerInventor", -1)));
        pipeline.add(Aggregates.limit(limit));

        List<Document> outputResult = patentDocs().aggregate(pipeline)
                .into(new ArrayList<Document>());

        List<Pair> pairs = new ArrayList<Pair>();
        for (Document aux : outputResult) {
            Document inventorName = aux.get("_id", Document.class);
            if (inventorName == null || inventorName.get("name") == null) {
                continue;
            }
            String inventor = inventorName.get("name").toString();
            Integer countValue = ApplicantRepository.toInt(aux.get("applicationPerInventor"));
            pairs.add(new Pair(inventor, countValue));
        }
        return pairs;
    }

    public List<String> getInventors(Project project, String begins) {
        return ApplicantRepository.autocompleteNames(patentDocs(), project, "inventors", begins);
    }

    public Set<String> getInventorSugestions(Project project, int top, String... names) {
        Set<String> results = new HashSet<String>();

        for (String name : names) {
            List<org.apache.lucene.document.Document> docs =
                    fs.search("inventor", project.getId().toString(), name, top);
            for (org.apache.lucene.document.Document doc : docs) {
                results.add(doc.get("inventor"));
            }
        }

        return results;
    }

    public List<Inventor> load(int first, int pageSize, String sortField, int sortOrder,
            Map<String, String> filters, List<Inventor> list) {
        List<String> excludedNames = null;
        if (list != null && !list.isEmpty()) {
            excludedNames = new ArrayList<>();
            for (Inventor inv : list) {
                excludedNames.add(inv.getName());
            }
        }

        Document idData = new Document("name", "$inventors.name")
                .append("country", "$inventors.country")
                .append("state", "$inventors.state")
                .append("acronym", "$inventors.acronym")
                .append("harmonized", "$inventors.harmonized");

        ApplicantRepository.PagedDocs page = ApplicantRepository.runPagedEntityQuery(
                patentDocs(), currentProject, "inventors", idData,
                filters, excludedNames, first, pageSize, sortField, sortOrder);
        this.setCount(page.total());

        List<Inventor> datasource = new ArrayList<Inventor>();
        for (Document aux : page.items()) {
            Document result = aux.get("_id", Document.class);
            if (result == null || result.get("name") == null) {
                continue;
            }
            Inventor inventor = new Inventor();
            inventor.setName(result.get("name").toString());
            if (result.get("acronym") != null) {
                inventor.setAcronym(result.get("acronym").toString());
            }

            Document country = result.get("country", Document.class);
            if (country != null) {
                Country realCountry = new Country();
                realCountry.setAcronym((String) country.get("acronym"));
                realCountry.setName((String) country.get("name"));
                inventor.setCountry(realCountry);
            } else {
                inventor.setCountry(null);
            }

            Document state = result.get("state", Document.class);
            if (state != null) {
                State realState = new State();
                realState.setAcronym((String) state.get("acronym"));
                realState.setRegion((String) state.get("region"));
                realState.setName((String) state.get("name"));
                inventor.setState(realState);
            } else {
                inventor.setState(null);
            }
            inventor.setHarmonized(result.getBoolean("harmonized"));
            inventor.setDocumentCount(ApplicantRepository.toInt(aux.get("documentCount")));
            datasource.add(inventor);
        }

        return datasource;
    }

    public List<Inventor> load(int first, int pageSize, String sortField, int sortOrder,
            Map<String, String> filters) {
        return load(first, pageSize, sortField, sortOrder, filters, null);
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
