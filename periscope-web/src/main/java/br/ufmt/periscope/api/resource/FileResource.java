package br.ufmt.periscope.api.resource;

import br.ufmt.periscope.api.ApiException;
import br.ufmt.periscope.api.dto.PatentDTO;
import br.ufmt.periscope.api.security.ApiSecuritySupport;
import br.ufmt.periscope.model.Files;
import br.ufmt.periscope.model.Patent;
import br.ufmt.periscope.model.User;
import br.ufmt.periscope.model.UserLevel;
import br.ufmt.periscope.repository.PatentRepository;
import com.mongodb.client.gridfs.GridFSBucket;
import com.mongodb.client.gridfs.model.GridFSFile;
import com.mongodb.client.gridfs.model.GridFSUploadOptions;
import com.mongodb.client.model.Filters;
import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.SecurityContext;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.jboss.resteasy.plugins.providers.multipart.InputPart;
import org.jboss.resteasy.plugins.providers.multipart.MultipartFormDataInput;

@Path("/files")
@RequestScoped
@RolesAllowed({"ADMIN", "USER"})
@Tag(name = "Files")
@SecurityRequirement(name = "bearerAuth")
public class FileResource {

    @Inject
    private GridFSBucket gridFSBucket;

    @Inject
    private ApiSecuritySupport securitySupport;

    @Inject
    private PatentRepository patentRepository;

    @Inject
    private dev.morphia.Datastore ds;

    @GET
    @Path("/{id}")
    @Produces(MediaType.APPLICATION_OCTET_STREAM)
    @Operation(summary = "Download de arquivo GridFS")
    public Response download(@PathParam("id") String id, @Context SecurityContext securityContext) {
        User user = securitySupport.requireUser(securityContext);
        if (id == null || !ObjectId.isValid(id)) {
            throw ApiException.badRequest("Invalid file id");
        }
        ObjectId oid = new ObjectId(id);
        String projectId = patentRepository.findProjectIdByFileId(oid);
        if (projectId != null) {
            securitySupport.requireProject(projectId, user);
        } else if (user.getUserLevel() != UserLevel.ADMIN) {
            throw ApiException.notFound("File not found");
        }

        GridFSFile gfile = gridFSBucket.find(Filters.eq("_id", oid)).first();
        if (gfile == null) {
            throw ApiException.notFound("File not found");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        gridFSBucket.downloadToStream(oid, out);
        String rawFilename = gfile.getFilename() != null ? gfile.getFilename() : id;
        String filename = rawFilename.replaceAll("[\\r\\n\"\\\\]", "_");
        String contentType = MediaType.APPLICATION_OCTET_STREAM;
        if (gfile.getMetadata() != null && gfile.getMetadata().getString("contentType") != null) {
            contentType = gfile.getMetadata().getString("contentType");
        }
        return Response.ok(out.toByteArray())
                .type(contentType)
                .header("Content-Disposition", "attachment; filename=\"" + filename + "\"")
                .build();
    }

    /**
     * Upload a patent attachment ({@code kind=presentation|patentInfo}).
     */
    @POST
    @Path("/patents/{patentId}")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "Upload de anexo de patente", description = "kind=presentation|patentInfo")
    public PatentDTO uploadPatentFile(
            @PathParam("patentId") String patentId,
            @QueryParam("kind") String kind,
            MultipartFormDataInput input,
            @Context SecurityContext securityContext) throws Exception {
        User user = securitySupport.requireUser(securityContext);
        if (patentId == null || !ObjectId.isValid(patentId)) {
            throw ApiException.badRequest("Invalid patent id");
        }
        ObjectId oid = new ObjectId(patentId);
        String projectId = PatentMapperSupport.findPatentProjectId(ds, oid);
        securitySupport.requireProjectManager(projectId, user);

        Patent patent = PatentMapperSupport.loadPatentByIdWithProjectStub(ds, oid, projectId);

        String attachmentKind = kind != null ? kind.trim().toLowerCase(Locale.ROOT) : "presentation";
        if (!"presentation".equals(attachmentKind) && !"patentinfo".equals(attachmentKind)) {
            throw ApiException.badRequest("kind must be presentation or patentInfo");
        }
        Map<String, List<InputPart>> form = input.getFormDataMap();
        List<InputPart> fileParts = form.get("file");
        if (fileParts == null || fileParts.isEmpty()) {
            throw ApiException.badRequest("Form field 'file' is required");
        }
        InputPart filePart = fileParts.get(0);
        String filename = PatentMapperSupport.extractFileName(filePart);
        String contentType = filePart.getMediaType() != null
                ? filePart.getMediaType().toString()
                : MediaType.APPLICATION_OCTET_STREAM;
        try (InputStream is = filePart.getBody(InputStream.class, null)) {
            ObjectId newId = gridFSBucket.uploadFromStream(
                    filename,
                    is,
                    new GridFSUploadOptions().metadata(new Document("contentType", contentType)));
            Files files = new Files(newId);
            files.setFilename(filename);
            files.setContentType(contentType);
            ObjectId previousFileId;
            if ("patentinfo".equals(attachmentKind)) {
                previousFileId = patent.getPatentInfo() != null ? patent.getPatentInfo().getId() : null;
                patent.setPatentInfo(files);
            } else {
                previousFileId = patent.getPresentationFile() != null ? patent.getPresentationFile().getId() : null;
                patent.setPresentationFile(files);
            }
            try {
                ds.save(patent);
            } catch (RuntimeException ex) {
                try {
                    gridFSBucket.delete(newId);
                } catch (RuntimeException ignored) {
                    // best-effort rollback of newly uploaded GridFS file
                }
                throw ex;
            }
            if (previousFileId != null) {
                try {
                    gridFSBucket.delete(previousFileId);
                } catch (RuntimeException ignored) {
                    // best-effort cleanup of replaced GridFS file
                }
            }
        }
        return PatentDTO.from(patent, projectId);
    }
}
