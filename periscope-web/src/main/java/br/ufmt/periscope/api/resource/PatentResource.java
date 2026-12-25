package br.ufmt.periscope.api.resource;

import br.ufmt.periscope.api.ApiException;
import br.ufmt.periscope.api.dto.PatentDTO;
import br.ufmt.periscope.api.dto.PatentUpdateRequest;
import br.ufmt.periscope.api.security.ApiSecuritySupport;
import br.ufmt.periscope.model.Files;
import br.ufmt.periscope.model.Patent;
import br.ufmt.periscope.model.Project;
import br.ufmt.periscope.model.User;
import br.ufmt.periscope.repository.PatentRepository;
import com.mongodb.client.gridfs.GridFSBucket;
import dev.morphia.Datastore;
import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.SecurityContext;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bson.types.ObjectId;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/patents")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RequestScoped
@RolesAllowed({"ADMIN", "USER"})
@Tag(name = "Patents")
@SecurityRequirement(name = "bearerAuth")
public class PatentResource {

    private static final Logger LOG = Logger.getLogger(PatentResource.class.getName());

    @Inject
    private Datastore ds;

    @Inject
    private PatentRepository patentRepository;

    @Inject
    private ApiSecuritySupport securitySupport;

    @Inject
    private PatentMapperSupport patentMapper;

    @Inject
    private Instance<GridFSBucket> gridFSBucketProvider;

    @GET
    @Path("/{id}")
    @Operation(summary = "Obter patente")
    public PatentDTO get(@PathParam("id") String id, @Context SecurityContext securityContext) {
        User user = securitySupport.requireUser(securityContext);
        PatentMapperSupport.LoadedPatent loaded = PatentMapperSupport.loadPatentWithProjectStub(ds, id);
        securitySupport.requireProject(loaded.projectId(), user);
        return PatentDTO.from(loaded.patent(), loaded.projectId());
    }

    @PUT
    @Path("/{id}")
    @Operation(summary = "Atualizar patente")
    public PatentDTO update(@PathParam("id") String id, PatentUpdateRequest request,
                            @Context SecurityContext securityContext) {
        User user = securitySupport.requireUser(securityContext);
        PatentMapperSupport.LoadedPatent loaded = PatentMapperSupport.loadPatentWithProjectStub(ds, id);
        securitySupport.requireProjectManager(loaded.projectId(), user);
        if (request == null) {
            throw ApiException.badRequest("Body is required");
        }
        Patent patent = loaded.patent();
        patentMapper.applyFields(
                patent,
                request.title(),
                request.abstractText(),
                request.publicationNumber(),
                request.publicationDate(),
                request.applicationNumber(),
                request.applicationDate(),
                request.applicationCountry(),
                request.language(),
                request.mainClassification(),
                request.classifications(),
                request.applicants(),
                request.inventors(),
                request.priorities(),
                request.blacklisted(),
                request.completed());
        // Keep a stub project so Morphia save retains the DBRef
        Project stub = new Project();
        stub.setId(new ObjectId(loaded.projectId()));
        patent.setProject(stub);
        patentRepository.savePatent(patent);
        if (request.completed() != null && !request.completed().equals(patent.getCompleted())) {
            patent.setCompleted(request.completed());
            ds.save(patent);
        }
        return PatentDTO.from(patent, loaded.projectId());
    }

    @DELETE
    @Path("/{id}")
    @Operation(summary = "Excluir patente")
    public Response delete(@PathParam("id") String id, @Context SecurityContext securityContext) {
        User user = securitySupport.requireUser(securityContext);
        PatentMapperSupport.LoadedPatent loaded = PatentMapperSupport.loadPatentWithProjectStub(ds, id);
        Project project = securitySupport.requireProjectManager(loaded.projectId(), user);
        if (project.getPatents() != null) {
            ObjectId oid = loaded.patent().getId();
            project.getPatents().removeIf(p -> p.getId() != null && p.getId().equals(oid));
            ds.save(project);
        }
        ds.delete(loaded.patent());
        deleteAttachment(loaded.patent().getPresentationFile());
        deleteAttachment(loaded.patent().getPatentInfo());
        return Response.noContent().build();
    }

    private void deleteAttachment(Files file) {
        if (file == null || file.getId() == null
                || gridFSBucketProvider == null
                || gridFSBucketProvider.isUnsatisfied()
                || gridFSBucketProvider.isAmbiguous()) {
            return;
        }
        try {
            gridFSBucketProvider.get().delete(file.getId());
        } catch (RuntimeException ex) {
            LOG.log(Level.WARNING, "Failed to delete GridFS attachment " + file.getId(), ex);
        }
    }
}
