package br.ufmt.periscope.repository;

import br.ufmt.periscope.model.Project;
import br.ufmt.periscope.report.Pair;
import br.ufmt.periscope.util.Filters;
import dev.morphia.Datastore;
import java.util.List;
import jakarta.inject.Inject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Named;
import org.bson.Document;

@ApplicationScoped
@Named
public class PriorityDateRepository {

    private @Inject
    Datastore ds;

    public List<Pair> getPrioritiesByDate(Project currentProject, Filters filtro) {
        List<Document> pipeline = ApplicationDateRepository.baseMatchPipeline(currentProject, filtro, null);
        pipeline.add(new Document("$unwind", "$priorities"));
        if (filtro != null && filtro.getInicio() != null && filtro.getFim() != null) {
            pipeline.add(new Document("$match", new Document("priorities.date",
                    new Document("$gte", filtro.getInicio()).append("$lte", filtro.getFim()))));
        }
        pipeline.add(new Document("$sort", new Document("priorities.date", 1)));
        pipeline.add(new Document("$project", new Document("year1",
                new Document("$year", "$priorities.date"))));
        pipeline.add(new Document("$group", new Document("_id", "$_id")
                .append("year", new Document("$first", "$year1"))));
        pipeline.add(new Document("$group", new Document("_id", "$year")
                .append("prioritiesPerYear", new Document("$sum", 1))));

        return ApplicationDateRepository.sortAndCountPairs(ds, pipeline, "prioritiesPerYear");
    }
}
