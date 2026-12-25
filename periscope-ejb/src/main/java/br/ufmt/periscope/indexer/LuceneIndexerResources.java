package br.ufmt.periscope.indexer;

import br.ufmt.periscope.bean.SeedBean;
import br.ufmt.periscope.indexer.resources.analysis.DataSignaturesAnalyzer;
import java.io.IOException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import org.apache.lucene.index.IndexReader;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.store.LockObtainFailedException;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.IndexFormatTooOldException;
import org.apache.lucene.store.Directory;
import org.apache.lucene.store.FSDirectory;

/**
 * Lucene index access for harmonization.
 * <p>
 * Lucene 6 indexes are incompatible with Lucene 9. On open failure due to an
 * old format under {@link SeedBean#PERISCOPE_DIR}, the directory is wiped so a
 * fresh Lucene 9 index can be built (reindex on next write / seed).
 */
@Named
@ApplicationScoped
public class LuceneIndexerResources {

    private static final Logger LOG = Logger.getLogger(LuceneIndexerResources.class.getName());
    private static final int LOCK_RETRY_ATTEMPTS = 5;
    private static final long LOCK_RETRY_DELAY_MS = 100L;

    private @Inject DataSignaturesAnalyzer dataSignaturesAnalyzer;

    public IndexReader getReader() {
        Directory dir = this.getLocalLuceneDirectory();
        if (dir == null) {
            return null;
        }
        try {
            if (!DirectoryReader.indexExists(dir)) {
                return null;
            }
            return DirectoryReader.open(dir);
        } catch (IndexFormatTooOldException e) {
            LOG.log(Level.WARNING, "Incompatible Lucene index under {0}; wiping for Lucene 9",
                    SeedBean.PERISCOPE_DIR);
            wipeIndexDirectory();
            return null;
        } catch (IOException e) {
            LOG.log(Level.SEVERE, "Failed to open Lucene IndexReader", e);
            return null;
        }
    }

    public IndexWriter getIndexWriter() {
        for (int attempt = 1; attempt <= LOCK_RETRY_ATTEMPTS; attempt++) {
            Directory dir = this.getLocalLuceneDirectory();
            if (dir == null) {
                return null;
            }
            try {
                return new IndexWriter(dir, this.getIndexConfig());
            } catch (IndexFormatTooOldException ex) {
                closeQuietly(dir);
                LOG.log(Level.WARNING, "Incompatible Lucene index under {0}; wiping and retrying",
                        SeedBean.PERISCOPE_DIR);
                wipeIndexDirectory();
                dir = this.getLocalLuceneDirectory();
                if (dir == null) {
                    return null;
                }
                try {
                    return new IndexWriter(dir, this.getIndexConfig());
                } catch (IOException retryEx) {
                    closeQuietly(dir);
                    LOG.log(Level.SEVERE, "Retry IndexWriter open failed", retryEx);
                    return null;
                }
            } catch (LockObtainFailedException ex) {
                closeQuietly(dir);
                if (attempt == LOCK_RETRY_ATTEMPTS) {
                    LOG.log(Level.SEVERE,
                            "Lucene index lock held by another active writer after retries; refusing to wipe index",
                            ex);
                    return null;
                }
                try {
                    Thread.sleep(LOCK_RETRY_DELAY_MS);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    LOG.log(Level.WARNING, "Interrupted while waiting for Lucene write lock", ie);
                    return null;
                }
            } catch (IOException ex) {
                closeQuietly(dir);
                LOG.log(Level.SEVERE, "Failed to open Lucene IndexWriter", ex);
                return null;
            }
        }
        return null;
    }

    private static void closeQuietly(Directory dir) {
        if (dir != null) {
            try {
                dir.close();
            } catch (IOException ignored) {
                // ignore
            }
        }
    }

    private IndexWriterConfig getIndexConfig() {
        return new IndexWriterConfig(dataSignaturesAnalyzer)
                .setOpenMode(IndexWriterConfig.OpenMode.CREATE_OR_APPEND);
    }

    public Directory getLocalLuceneDirectory() {
        try {
            File base = new File(SeedBean.PERISCOPE_DIR);
            if (!base.exists() && !base.mkdirs()) {
                LOG.warning("Could not create PERISCOPE_DIR: " + SeedBean.PERISCOPE_DIR);
            }
            return FSDirectory.open(base.toPath());
        } catch (IOException ex) {
            LOG.log(Level.SEVERE, "Failed to open Lucene directory", ex);
            return null;
        }
    }

    /**
     * Deletes all files under {@link SeedBean#PERISCOPE_DIR} so Lucene 9 can recreate the index.
     */
    public void wipeIndexDirectory() {
        Path root = new File(SeedBean.PERISCOPE_DIR).toPath();
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder())
                    .filter(p -> !p.equals(root))
                    .forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (IOException e) {
                            LOG.log(Level.WARNING, "Could not delete " + p, e);
                        }
                    });
        } catch (IOException e) {
            LOG.log(Level.SEVERE, "Failed wiping Lucene index directory", e);
        }
    }

    public void closeWriter(IndexWriter writer) {
        if (writer == null) {
            return;
        }
        Directory dir = writer.getDirectory();
        try {
            writer.deleteUnusedFiles();
            writer.commit();
        } catch (IOException | RuntimeException ex) {
            LOG.log(Level.SEVERE, "Failed committing Lucene IndexWriter", ex);
        } finally {
            try {
                writer.close();
            } catch (IOException ex) {
                LOG.log(Level.SEVERE, "Failed closing Lucene IndexWriter", ex);
            }
            if (dir != null) {
                try {
                    dir.close();
                } catch (IOException ex) {
                    LOG.log(Level.FINE, "Failed closing Lucene Directory", ex);
                }
            }
        }
    }

    public void closeReader(IndexReader reader) {
        if (reader == null) {
            return;
        }
        try {
            reader.close();
        } catch (IOException ex) {
            LOG.log(Level.SEVERE, null, ex);
        }
    }

}
