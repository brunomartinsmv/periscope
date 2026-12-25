package br.ufmt.periscope.repository;

import br.ufmt.periscope.model.Project;
import br.ufmt.periscope.report.Pair;
import br.ufmt.periscope.util.Filters;
import dev.morphia.Datastore;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import jakarta.inject.Inject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Named;
import org.bson.Document;

@ApplicationScoped
@Named
public class NatureApplicantRepository {

    private @Inject
    Datastore ds;

    public List<Pair> getNatureApplicantRepository(Project currentProject, Filters filtro) {
        List<Document> pipeline = RegionDistribuitionRepository.applicantMatchAndUnwind(currentProject, filtro);

        // Applicant persists field as "type"; keep fallback to legacy "nature"
        pipeline.add(new Document("$project", new Document("applicantName", "$applicants.name")
                .append("natureName", new Document("$ifNull",
                        Arrays.asList("$applicants.type.name", "$applicants.nature.name")))));

        Document nature = new Document("nature", "$natureName")
                .append("name", "$applicantName");
        pipeline.add(new Document("$group", new Document("_id", nature)));

        pipeline.add(new Document("$group", new Document("_id", "$_id.nature")
                .append("count", new Document("$sum", 1))));

        pipeline.add(new Document("$sort", new Document("count", -1)));

        List<Document> outputResult = ApplicationDateRepository.patentCollection(ds)
                .aggregate(pipeline).into(new ArrayList<Document>());

        List<Pair> pairs = new ArrayList<Pair>();
        for (Document aux : outputResult) {
            if (aux.get("_id") != null) {
                String type = aux.get("_id").toString();
                Number count = (Number) aux.get("count");
                pairs.add(new Pair(type, count));
            }
        }

        return pairs;
    }
}
