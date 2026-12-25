package br.ufmt.periscope.indexer.resources.search;

import br.ufmt.periscope.indexer.LuceneIndexerResources;
import br.ufmt.periscope.indexer.resources.analysis.FastJoinAnalyzer;
import br.ufmt.periscope.indexer.resources.analysis.QuerySignaturesAnalyzer;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import jakarta.inject.Inject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Named;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.document.Document;
import org.apache.lucene.index.IndexReader;
import org.apache.lucene.index.Term;
import org.apache.lucene.search.BooleanClause;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.search.TermQuery;

@ApplicationScoped
@Named
public class FuzzyTokenSimilaritySearch {
    private static final Logger LOG = Logger.getLogger(FuzzyTokenSimilaritySearch.class.getName());
    private final float editSimilarityThreshold = 0.75f;
    private final float tokenThreshold = 0.7f;
    private @Inject
    FastJoinAnalyzer fastJoinAnalyzer;
    private @Inject
    QuerySignaturesAnalyzer querySignaturesAnalyzer;
    private @Inject
    LuceneIndexerResources resources;

    public FuzzyTokenSimilaritySearch() {
    }

    public String getAnalyzed(String field, String string) {
        StringBuilder sb = new StringBuilder();
        try (TokenStream ts = fastJoinAnalyzer.tokenStream(field, string)) {
            CharTermAttribute attr = ts.getAttribute(CharTermAttribute.class);
            ts.reset();
            while (ts.incrementToken()) {
                if (sb.length() > 0) {
                    sb.append(' ');
                }
                sb.append(attr.toString());
            }
            ts.end();
        } catch (IOException ex) {
            LOG.log(Level.SEVERE, null, ex);
        }
        return sb.toString();
    }

    public List<Document> search(String field, String project, String value, int top) {
        TermQuery projQuery = new TermQuery(new Term("project", project));
        BooleanQuery.Builder bq = new BooleanQuery.Builder();

        try (TokenStream ts = querySignaturesAnalyzer.tokenStream(field, value)) {
            CharTermAttribute attr = ts.getAttribute(CharTermAttribute.class);
            ts.reset();
            while (ts.incrementToken()) {
                bq.add(new BooleanQuery.Builder()
                        .add(new TermQuery(new Term(field, attr.toString())), BooleanClause.Occur.MUST)
                        .add(projQuery, BooleanClause.Occur.MUST)
                        .build(), BooleanClause.Occur.SHOULD);
            }
            ts.end();
        } catch (IOException ex) {
            LOG.log(Level.SEVERE, null, ex);
        }

        IndexReader reader = resources.getReader();
        if (reader == null) {
            LOG.log(Level.WARNING, "Lucene IndexReader unavailable; returning no suggestions");
            return new ArrayList<>();
        }

        List<Document> docs = new ArrayList<>();
        try {
            IndexSearcher buscador = new IndexSearcher(reader);
            ScoreDoc[] resultados = buscador.search(bq.build(), top).scoreDocs;
            for (ScoreDoc resultado : resultados) {
                docs.add(buscador.storedFields().document(resultado.doc));
            }
        } catch (IOException ex) {
            LOG.log(Level.SEVERE, null, ex);
        } finally {
            resources.closeReader(reader);
        }

        List<Document> finalResults = new ArrayList<>();
        String analyzedQuery = getAnalyzed(field, value);
        if (analyzedQuery.isEmpty()) {
            return finalResults;
        }
        String[] t1 = analyzedQuery.split(" ");
        for (Document doc : docs) {
            String rawTokens = doc.get("tokens");
            if (rawTokens == null || rawTokens.isBlank()) {
                continue;
            }
            String[] t2 = rawTokens.trim().split(" ");
            float matchedWeight = computeMatchedWeight(t1, t2, editSimilarityThreshold);
            float denom = t1.length + t2.length - matchedWeight;
            float fuzzyJaccard = denom > 0f ? matchedWeight / denom : 0f;
            if (fuzzyJaccard >= tokenThreshold) {
                finalResults.add(doc);
            }
        }
        return finalResults;
    }

    static float computeMatchedWeight(String[] t1, String[] t2, float editThreshold) {
        if (t1.length == 0 || t2.length == 0) {
            return 0f;
        }
        DamerauLevenshteinAlgorithm dla = new DamerauLevenshteinAlgorithm(1, 1, 1, 1);
        record PairScore(int i, int j, float sim) {
        }
        List<PairScore> pairs = new ArrayList<>();
        for (int i = 0; i < t1.length; i++) {
            for (int j = 0; j < t2.length; j++) {
                int maxLen = Math.max(t1[i].length(), t2[j].length());
                if (maxLen == 0) {
                    continue;
                }
                float sim = 1.0f - (dla.execute(t1[i], t2[j]) * 1.0f / maxLen);
                if (sim > editThreshold) {
                    pairs.add(new PairScore(i, j, sim));
                }
            }
        }
        pairs.sort(Comparator.comparingDouble(PairScore::sim).reversed());
        boolean[] used1 = new boolean[t1.length];
        boolean[] used2 = new boolean[t2.length];
        float total = 0f;
        for (PairScore p : pairs) {
            if (!used1[p.i()] && !used2[p.j()]) {
                used1[p.i()] = true;
                used2[p.j()] = true;
                total += p.sim();
            }
        }
        return total;
    }
}
