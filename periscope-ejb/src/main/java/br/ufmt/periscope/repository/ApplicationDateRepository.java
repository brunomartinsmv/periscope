package br.ufmt.periscope.repository;

import java.util.ArrayList;
import java.util.List;

import jakarta.inject.Inject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Named;

import br.ufmt.periscope.model.Patent;
import br.ufmt.periscope.model.Project;
import br.ufmt.periscope.report.Pair;
import br.ufmt.periscope.util.Filters;

import com.mongodb.client.MongoCollection;
import dev.morphia.Datastore;
import org.bson.Document;

@ApplicationScoped
@Named
public class ApplicationDateRepository {

    private @Inject
    Datastore ds;

    public List<Pair> getApplicationsByDate(Project projetoAtual, Filters filtro) {
        return countByYear(ds, projetoAtual, filtro, "applicationDate", "applicationPerYear");
    }

    static MongoCollection<Document> patentCollection(Datastore ds) {
        return ds.getDatabase()
                .getCollection(ds.getMapper().getEntityModel(Patent.class).getCollectionName());
    }

    static List<Document> baseMatchPipeline(Project project, Filters filtro, String dateField) {
        List<Document> pipeline = new ArrayList<>();
        pipeline.add(new Document("$match", new Document("project.$id", project.getId())));
        if (filtro != null && filtro.isComplete()) {
            pipeline.add(new Document("$match", new Document("completed", true)));
        }
        if (dateField != null && filtro != null && filtro.getInicio() != null && filtro.getFim() != null) {
            pipeline.add(new Document("$match", new Document(dateField,
                    new Document("$gte", filtro.getInicio()).append("$lte", filtro.getFim()))));
        }
        pipeline.add(new Document("$match", new Document("blacklisted", false)));
        return pipeline;
    }

    static List<Pair> sortAndCountPairs(Datastore ds, List<Document> pipeline, String countField) {
        pipeline.add(new Document("$sort", new Document("_id", 1)));
        List<Document> outputResult = patentCollection(ds).aggregate(pipeline).into(new ArrayList<>());
        List<Pair> pairs = new ArrayList<>();
        for (Document aux : outputResult) {
            Object id = aux.get("_id");
            if (id == null) {
                continue;
            }
            pairs.add(new Pair(id.toString(), (Number) aux.get(countField)));
        }
        return pairs;
    }

    static List<Pair> countByYear(Datastore ds, Project project, Filters filtro, String dateField, String countField) {
        List<Document> pipeline = baseMatchPipeline(project, filtro, dateField);
        pipeline.add(new Document("$project", new Document("year1",
                new Document("$year", "$" + dateField))));
        pipeline.add(new Document("$group", new Document("_id", "$year1")
                .append(countField, new Document("$sum", 1))));
        return sortAndCountPairs(ds, pipeline, countField);
    }
}
