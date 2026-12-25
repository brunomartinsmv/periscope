package br.ufmt.periscope.repository;

import java.util.ArrayList;
import java.util.Arrays;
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
public class ClassificationRepository {

    private @Inject
    Datastore ds;

    public List<Pair> getMainIPC(Project currentProject, boolean klass,
            boolean subKlass, boolean group, boolean subGroup, int limit, Filters filtro, int classification) {

        /**
         * EXEMPLO DA CONSULTA db.Patent.aggregate({ "$match" : {
         * "project.$id":ObjectId("537e0955e4b0cfbec0f0dc96") ,
         * "applicants.name" : "SAUDI ARABIAN OIL CO" , "blacklisted" : false ,
         * "mainClassification" : { "$exists" : true}}} , { "$project" : {
         * "group" : { "$concat" : [ "$mainClassification.klass" ,
         * "$mainClassification.group" , "/" ,
         * "$mainClassification.subgroup"]}}} , { "$group" : { "_id" : "$group"
         * , "applicationPerSector" : { "$sum" : 1}}} , { "$sort" : {
         * "applicationPerSector" : -1}} , { "$limit" : 8})
         *
         */
        Document fields = null;

        List<Document> pipeline = new ArrayList<Document>();

        Document matchParameters = new Document();

        matchParameters.put("project.$id", currentProject.getId());

        if (filtro.getApplicantName() != null && !filtro.getApplicantName().isEmpty()) {
            matchParameters.put("applicants.name", filtro.getApplicantName());
        }

        if (filtro.getInventorName() != null && !filtro.getInventorName().isEmpty()) {
            matchParameters.put("inventors.name", filtro.getInventorName());
        }

        if (filtro.isComplete()) {
            matchParameters.put("completed", filtro.isComplete());
        }

        if (filtro.getInicio() != null && filtro.getFim() != null) {
            if (filtro.getSelecionaData() == 1) {
                matchParameters.put("publicationDate",
                        new Document("$gte", filtro.getInicio()).append("$lte", filtro.getFim()));
            } else {
                matchParameters.put("applicationDate",
                        new Document("$gte", filtro.getInicio()).append("$lte", filtro.getFim()));
            }
        }

        matchParameters.put("blacklisted", false);

        if (classification == 2) {
            matchParameters.put("mainCPCClassification", new Document("$exists", true));
        } else {
            matchParameters.put("mainClassification", new Document("$exists", true));
        }

        pipeline.add(new Document("$match", matchParameters));

        if (!klass) {
            fields = getSection(pipeline, classification);
        } else if (!subKlass) {
            fields = getKlass(pipeline, classification);
        } else if (!group) {
            fields = getSubKlass(pipeline, classification);
        } else if (!subGroup) {
            fields = getGroup(pipeline, classification);
        } else {
            fields = getSubGroup(pipeline, classification);
        }

        pipeline.add(new Document("$group", fields));
        pipeline.add(new Document("$sort", new Document("applicationPerSector", -1)));
        pipeline.add(new Document("$limit", limit));

        MongoCollection<Document> coll = ds.getDatabase()
                .getCollection(ds.getMapper().getEntityModel(Patent.class).getCollectionName());

        List<Document> outputResult = coll.aggregate(pipeline).into(new ArrayList<Document>());

        List<Pair> pairs = new ArrayList<Pair>();
        for (Document aux : outputResult) {
            Object id = aux.get("_id");
            if (id == null) {
                continue;
            }
            String ipc = id.toString();
            Number count = (Number) aux.get("applicationPerSector");
            pairs.add(new Pair(ipc, count));
        }
        return pairs;
    }

    private static String classificationRoot(int classification) {
        return classification == 2 ? "$mainCPCClassification" : "$mainClassification";
    }

    private Document getSection(List<Document> pipeline, int classification) {
        String root = classificationRoot(classification);
        List<Object> list = Arrays.<Object>asList(root + ".value", 0, 1);
        pipeline.add(new Document("$project", new Document("section", new Document("$substr", list))));
        return new Document("_id", "$section")
                .append("applicationPerSector", new Document("$sum", 1));
    }

    private Document getKlass(List<Document> pipeline, int classification) {
        String root = classificationRoot(classification);
        List<Object> list = Arrays.<Object>asList(root + ".klass", 0, 3);
        pipeline.add(new Document("$project", new Document("section", new Document("$substr", list))));
        return new Document("_id", "$section")
                .append("applicationPerSector", new Document("$sum", 1));
    }

    private Document getSubKlass(List<Document> pipeline, int classification) {
        String root = classificationRoot(classification);
        return new Document("_id", root + ".klass")
                .append("applicationPerSector", new Document("$sum", 1));
    }

    private Document getGroup(List<Document> pipeline, int classification) {
        String root = classificationRoot(classification);
        List<Object> list = Arrays.<Object>asList(root + ".klass", root + ".group");
        pipeline.add(new Document("$project", new Document("group", new Document("$concat", list))));
        return new Document("_id", "$group")
                .append("applicationPerSector", new Document("$sum", 1));
    }

    private Document getSubGroup(List<Document> pipeline, int classification) {
        String root = classificationRoot(classification);
        List<Object> list = Arrays.<Object>asList(root + ".klass", root + ".group", "/", root + ".subgroup");
        pipeline.add(new Document("$project", new Document("group", new Document("$concat", list))));
        return new Document("_id", "$group")
                .append("applicationPerSector", new Document("$sum", 1));
    }
}
