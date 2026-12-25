package br.ufmt.periscope.indexer;

import br.ufmt.periscope.indexer.resources.search.FuzzyTokenSimilaritySearch;
import br.ufmt.periscope.model.Applicant;
import br.ufmt.periscope.model.Inventor;
import br.ufmt.periscope.model.Patent;
import br.ufmt.periscope.model.Project;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.StringField;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.Term;

@Named
@RequestScoped
public class PatentIndexer {

    private @Inject
    LuceneIndexerResources resources;
    private @Inject
    Logger log;
    private @Inject
    FuzzyTokenSimilaritySearch fs;

    public void indexPatents(List<Patent> patents, Project project) {
        Set<String> applicants = new HashSet<String>();
        Set<String> inventors = new HashSet<String>();
        for (Patent patent : patents) {
            if (patent == null) {
                continue;
            }
            if (patent.getApplicants() != null) {
                for (Applicant pa : patent.getApplicants()) {
                    if (pa != null && pa.getName() != null) {
                        applicants.add(pa.getName());
                    }
                }
            }
            if (patent.getInventors() != null) {
                for (Inventor inv : patent.getInventors()) {
                    if (inv != null && inv.getName() != null) {
                        inventors.add(inv.getName());
                    }
                }
            }
        }
        index(new ArrayList<String>(applicants), new ArrayList<String>(inventors), project);
    }

    public void deleteIndexesForProject(Project project) {
        if (project == null || project.getId() == null) {
            return;
        }
        IndexWriter localWriter = resources.getIndexWriter();
        if (localWriter == null) {
            return;
        }
        try {
            localWriter.deleteDocuments(new Term("project", project.getId().toString()));
            if (log != null) {
                log.info("Indices deletados com sucesso");
            }
        } catch (IOException e) {
            if (log != null) {
                log.log(Level.SEVERE, "Ocorreu algum erro deletando os indices.", e);
            }
        } finally {
            resources.closeWriter(localWriter);
        }
    }

    public void index(List<String> pas, List<String> invs, Project project) {
        if (project == null || project.getId() == null) {
            return;
        }
        IndexWriter localWriter = resources.getIndexWriter();
        if (localWriter == null) {
            return;
        }
        String projectId = project.getId().toString();
        try {
            if (pas != null) {
                for (String a : pas) {
                    if (a != null && !a.isBlank()) {
                        upsertEntity(localWriter, projectId, "applicant", "app", a);
                    }
                }
            }
            if (invs != null) {
                for (String a : invs) {
                    if (a != null && !a.isBlank()) {
                        upsertEntity(localWriter, projectId, "inventor", "inv", a);
                    }
                }
            }
        } catch (IOException ex) {
            Logger.getLogger(PatentIndexer.class.getName()).log(Level.SEVERE, null, ex);
        } finally {
            resources.closeWriter(localWriter);
        }
    }

    public void indexRule(List<String> pas, String pa, List<String> invs, String inv, Project project) {
        if (project == null || project.getId() == null) {
            return;
        }
        IndexWriter localWriter = resources.getIndexWriter();
        if (localWriter == null) {
            return;
        }
        String projectId = project.getId().toString();
        try {
            if (pas != null) {
                deleteByIds(localWriter, projectId, "app", pas);
                if (pa != null && !pa.isBlank()) {
                    upsertEntity(localWriter, projectId, "applicant", "app", pa);
                }
            }
            if (invs != null) {
                deleteByIds(localWriter, projectId, "inv", invs);
                if (inv != null && !inv.isBlank()) {
                    upsertEntity(localWriter, projectId, "inventor", "inv", inv);
                }
            }
        } catch (IOException ex) {
            Logger.getLogger(PatentIndexer.class.getName()).log(Level.SEVERE, null, ex);
        } finally {
            resources.closeWriter(localWriter);
        }
    }

    public void indexPatent(Patent p) {
        List<String> pas = new ArrayList<String>();
        List<String> invs = new ArrayList<String>();
        if (p.getApplicants() != null) {
            for (Applicant a : p.getApplicants()) {
                if (a != null && a.getName() != null) {
                    pas.add(a.getName());
                }
            }
        }
        if (p.getInventors() != null) {
            for (Inventor a : p.getInventors()) {
                if (a != null && a.getName() != null) {
                    invs.add(a.getName());
                }
            }
        }
        index(pas, invs, p.getProject());
    }

    private void upsertEntity(IndexWriter writer, String projectId, String field, String idPrefix, String value)
            throws IOException {
        String id = entityId(projectId, idPrefix, value);
        Document doc = new Document();
        doc.add(new StringField("id", id, Field.Store.YES));
        doc.add(new TextField(field, value, Field.Store.YES));
        doc.add(new StringField("tokens", fs.getAnalyzed(field, value), Field.Store.YES));
        doc.add(new StringField("project", projectId, Field.Store.YES));
        writer.deleteDocuments(new Term("id", id));
        writer.addDocument(doc);
    }

    private static void deleteByIds(IndexWriter writer, String projectId, String idPrefix, List<String> values)
            throws IOException {
        for (String value : values) {
            if (value == null) {
                continue;
            }
            writer.deleteDocuments(new Term("id", entityId(projectId, idPrefix, value)));
        }
    }

    static String entityId(String projectId, String idPrefix, String value) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(value.getBytes(StandardCharsets.UTF_8));
            return projectId + ":" + idPrefix + ":" + HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
