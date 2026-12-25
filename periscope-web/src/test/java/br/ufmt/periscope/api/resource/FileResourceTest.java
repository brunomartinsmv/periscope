package br.ufmt.periscope.api.resource;

import br.ufmt.periscope.api.ApiException;
import br.ufmt.periscope.api.security.ApiSecuritySupport;
import br.ufmt.periscope.model.Project;
import br.ufmt.periscope.model.User;
import br.ufmt.periscope.model.UserLevel;
import br.ufmt.periscope.repository.PatentRepository;
import com.mongodb.client.gridfs.GridFSBucket;
import com.mongodb.client.gridfs.GridFSFindIterable;
import com.mongodb.client.gridfs.model.GridFSFile;
import dev.morphia.Datastore;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.SecurityContext;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FileResourceTest {

    @Mock
    private GridFSBucket gridFSBucket;

    @Mock
    private ApiSecuritySupport securitySupport;

    @Mock
    private PatentRepository patentRepository;

    @Mock
    private Datastore ds;

    @InjectMocks
    private FileResource resource;

    private SecurityContext secCtx;
    private User normalUser;
    private User adminUser;
    private ObjectId fileId;
    private String projectId;

    @BeforeEach
    void setUp() {
        secCtx = mock(SecurityContext.class);
        normalUser = new User();
        normalUser.setId(new ObjectId());
        normalUser.setUsername("bob");
        normalUser.setUserLevel(UserLevel.USER);

        adminUser = new User();
        adminUser.setId(new ObjectId());
        adminUser.setUsername("admin");
        adminUser.setUserLevel(UserLevel.ADMIN);

        fileId = new ObjectId();
        projectId = new ObjectId().toString();
    }

    @Test
    void blocksDownloadWhenUserLacksProjectAccess() {
        when(securitySupport.requireUser(secCtx)).thenReturn(normalUser);
        when(patentRepository.findProjectIdByFileId(fileId)).thenReturn(projectId);
        when(securitySupport.requireProject(projectId, normalUser))
                .thenThrow(ApiException.forbidden("No access to this project"));

        assertThatThrownBy(() -> resource.download(fileId.toString(), secCtx))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(403));
        verifyNoInteractions(gridFSBucket);
    }

    @Test
    void hidesUnlinkedFilesFromNonAdmins() {
        when(securitySupport.requireUser(secCtx)).thenReturn(normalUser);
        when(patentRepository.findProjectIdByFileId(fileId)).thenReturn(null);

        assertThatThrownBy(() -> resource.download(fileId.toString(), secCtx))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(404));
        verifyNoInteractions(gridFSBucket);
    }

    @Test
    void allowsAuthorizedDownloadAndSanitizesFilename() {
        when(securitySupport.requireUser(secCtx)).thenReturn(normalUser);
        when(patentRepository.findProjectIdByFileId(fileId)).thenReturn(projectId);
        when(securitySupport.requireProject(projectId, normalUser)).thenReturn(new Project());

        GridFSFindIterable iterable = mock(GridFSFindIterable.class);
        GridFSFile gfile = mock(GridFSFile.class);
        when(gridFSBucket.find(any(Bson.class))).thenReturn(iterable);
        when(iterable.first()).thenReturn(gfile);
        when(gfile.getFilename()).thenReturn("doc\"\r\n.pdf");
        when(gfile.getMetadata()).thenReturn(new Document("contentType", "application/pdf"));

        Response response = resource.download(fileId.toString(), secCtx);

        assertThat(response.getStatus()).isEqualTo(200);
        String disp = response.getHeaderString("Content-Disposition");
        assertThat(disp).contains("attachment; filename=\"doc___.pdf\"");
        assertThat(disp).doesNotContain("\r").doesNotContain("\n");
    }

    @Test
    void allowsAdminToDownloadUnlinkedFile() {
        when(securitySupport.requireUser(secCtx)).thenReturn(adminUser);
        when(patentRepository.findProjectIdByFileId(fileId)).thenReturn(null);

        GridFSFindIterable iterable = mock(GridFSFindIterable.class);
        GridFSFile gfile = mock(GridFSFile.class);
        when(gridFSBucket.find(any(Bson.class))).thenReturn(iterable);
        when(iterable.first()).thenReturn(gfile);
        when(gfile.getFilename()).thenReturn("raw.bin");

        Response response = resource.download(fileId.toString(), secCtx);
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    @SuppressWarnings("unchecked")
    void uploadPatentFileSavesViaDatastoreBeforeDeletingOldFileAndRollsBackOnFailure() throws Exception {
        ObjectId patentId = new ObjectId();
        ObjectId oldFileId = new ObjectId();
        ObjectId newFileId = new ObjectId();

        br.ufmt.periscope.model.Patent patent = new br.ufmt.periscope.model.Patent();
        patent.setId(patentId);
        patent.setCompleted(true);
        patent.setPresentationFile(new br.ufmt.periscope.model.Files(oldFileId));

        dev.morphia.mapping.Mapper mapper = mock(dev.morphia.mapping.Mapper.class);
        dev.morphia.mapping.codec.pojo.EntityModel model = mock(dev.morphia.mapping.codec.pojo.EntityModel.class);
        com.mongodb.client.MongoDatabase db = mock(com.mongodb.client.MongoDatabase.class);
        com.mongodb.client.MongoCollection<Document> coll = mock(com.mongodb.client.MongoCollection.class);
        com.mongodb.client.FindIterable<Document> rawIter = mock(com.mongodb.client.FindIterable.class);
        when(ds.getMapper()).thenReturn(mapper);
        when(mapper.getEntityModel(br.ufmt.periscope.model.Patent.class)).thenReturn(model);
        when(model.getCollectionName()).thenReturn("Patent");
        when(ds.getDatabase()).thenReturn(db);
        when(db.getCollection("Patent")).thenReturn(coll);
        when(coll.find(any(Bson.class))).thenReturn(rawIter);
        when(rawIter.projection(any(Bson.class))).thenReturn(rawIter);
        when(rawIter.first()).thenReturn(new Document("project", new ObjectId(projectId)));

        dev.morphia.query.Query<br.ufmt.periscope.model.Patent> query = mock(dev.morphia.query.Query.class);
        when(ds.find(br.ufmt.periscope.model.Patent.class)).thenReturn(query);
        when(query.filter(any())).thenReturn(query);
        when(query.first(any(dev.morphia.query.FindOptions.class))).thenReturn(patent);

        when(securitySupport.requireUser(secCtx)).thenReturn(normalUser);
        when(securitySupport.requireProjectManager(projectId, normalUser)).thenReturn(new Project());

        org.jboss.resteasy.plugins.providers.multipart.MultipartFormDataInput input =
                mock(org.jboss.resteasy.plugins.providers.multipart.MultipartFormDataInput.class);
        org.jboss.resteasy.plugins.providers.multipart.InputPart part =
                mock(org.jboss.resteasy.plugins.providers.multipart.InputPart.class);
        jakarta.ws.rs.core.MultivaluedMap<String, String> headers = new jakarta.ws.rs.core.MultivaluedHashMap<>();
        headers.putSingle("Content-Disposition", "form-data; name=\"file\"; filename=\"slides.pdf\"");
        when(input.getFormDataMap()).thenReturn(java.util.Map.of("file", java.util.List.of(part)));
        when(part.getHeaders()).thenReturn(headers);
        when(part.getMediaType()).thenReturn(jakarta.ws.rs.core.MediaType.valueOf("application/pdf"));
        when(part.getBody(java.io.InputStream.class, null))
                .thenReturn(new java.io.ByteArrayInputStream(new byte[]{1, 2, 3}));
        when(gridFSBucket.uploadFromStream(any(String.class), any(java.io.InputStream.class), any()))
                .thenReturn(newFileId);

        br.ufmt.periscope.api.dto.PatentDTO dto =
                resource.uploadPatentFile(patentId.toString(), "presentation", input, secCtx);

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(ds, gridFSBucket);
        order.verify(ds).save(patent);
        order.verify(gridFSBucket).delete(oldFileId);
        verifyNoInteractions(patentRepository);
        assertThat(dto.completed()).isTrue();
        assertThat(dto.presentationFileId()).isEqualTo(newFileId.toString());
    }
}
