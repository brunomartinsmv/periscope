package br.ufmt.periscope.indexer.resources.analysis;

import br.ufmt.periscope.indexer.resources.analysis.DataSignaturesTokenFilter.Signature;
import java.io.IOException;
import java.util.ArrayList;

import org.apache.lucene.analysis.TokenFilter;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;

/**
 * Class to generate Token-Sensitive Signatures, the query signature set
 *
 * @author horgun
 */
public final class QuerySignaturesTokenFilter extends TokenFilter {

    private final CharTermAttribute termAtt = addAttribute(CharTermAttribute.class);
    private final float editSimilarityThreshold = 0.75f;
    private final ArrayList<String> substrings = new ArrayList<>();
    private final ArrayList<Signature> signatures = new ArrayList<>();
    private int tokenNumber = 0;
    private boolean consumed = false;
    private String tokenSet = "";

    protected QuerySignaturesTokenFilter(TokenStream input) {
        super(input);
    }

    @Override
    public final boolean incrementToken() throws IOException {
        if (!consumed) {
            while (substrings.isEmpty() && input.incrementToken()) {
                tokenSet += termAtt.toString() + " ";
                consumed = true;
                tokenNumber++;

                int maxEditDistThresh = (int) Math.floor(((1 - editSimilarityThreshold) / editSimilarityThreshold) * termAtt.length());
                int partitions = (int) Math.ceil((maxEditDistThresh + 1) / 2.0);
                int l = (int) Math.floor(termAtt.length() / partitions);//tamanho de t' / d

                for (int i = 0; i < (partitions - 1) * l; i += l) {
                    substrings.add(termAtt.toString().substring(i, i + l));
                }
                substrings.add(termAtt.toString().substring((partitions - 1) * l, termAtt.length()));
                for (String substring : substrings) {
                    DataSignaturesTokenFilter.addSubstringSignatures(signatures, substring, tokenNumber);
                }

                substrings.clear();
            }

            tokenSet = tokenSet.trim();
            DataSignaturesTokenFilter.sortAndPruneSignatures(signatures, tokenSet, editSimilarityThreshold);
        }
        if (consumed && !signatures.isEmpty()) {
            Signature s = signatures.remove(0);
            termAtt.setEmpty();
            termAtt.append(s.getValue());
            return true;
        }

        clearState();
        return false;
    }

    @Override
    public void reset() throws IOException {
        super.reset();
        clearState();
    }

    private void clearState() {
        substrings.clear();
        signatures.clear();
        consumed = false;
        tokenNumber = 0;
        tokenSet = "";
    }
}
