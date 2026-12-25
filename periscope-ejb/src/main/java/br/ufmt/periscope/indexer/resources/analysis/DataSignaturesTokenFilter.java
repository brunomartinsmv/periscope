package br.ufmt.periscope.indexer.resources.analysis;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.apache.lucene.analysis.TokenFilter;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.analysis.tokenattributes.OffsetAttribute;

/**
 * Class to generate Token-Sensitive Signatures for finding candidates faster
 *
 * @author horgun
 */
public final class DataSignaturesTokenFilter extends TokenFilter {

    static final class Signature {
        private final String value;
        private final int tid;

        Signature(String value, int tid) {
            this.value = value;
            this.tid = tid;
        }

        String getValue() {
            return value;
        }

        int getTid() {
            return tid;
        }

        @Override
        public String toString() {
            return value + tid;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof Signature other)) {
                return false;
            }
            return tid == other.tid && Objects.equals(value, other.value);
        }

        @Override
        public int hashCode() {
            return Objects.hash(value, tid);
        }
    }

    private final CharTermAttribute termAtt = addAttribute(CharTermAttribute.class);
    private final OffsetAttribute offsetAtt = addAttribute(OffsetAttribute.class);
    private final float editSimilarityThreshold = 0.75f;
    private final float tokenThreshold = 0.7f;
    private final ArrayList<String> substrings = new ArrayList<>();
    private final ArrayList<Signature> signatures = new ArrayList<>();
    private int tokenNumber = 0;
    private boolean consumed = false;
    private String tokenSet = "";
    /** Monotonic offset cursor required by Lucene 9+ IndexWriter. */
    private int nextOffset = 0;

    protected DataSignaturesTokenFilter(TokenStream input) {
        super(input);
    }

    static void addSubstringSignatures(List<Signature> signatures, String substring, int tokenNumber) {
        Signature exact = new Signature(substring, tokenNumber);
        if (!signatures.contains(exact)) {
            signatures.add(exact);
        }
        if (substring.length() < 2) {
            return;
        }
        for (int i = 0; i < substring.length(); i++) {
            String deleted = substring.substring(0, i) + substring.substring(i + 1);
            Signature sig = new Signature(deleted, tokenNumber);
            if (!signatures.contains(sig)) {
                signatures.add(sig);
            }
        }
    }

    static void sortAndPruneSignatures(List<Signature> signatures, String tokenSet, float threshold) {
        signatures.sort((o1, o2) -> {
            if (o1.getValue().equals(o2.getValue())) {
                return Integer.compare(o2.getTid(), o1.getTid());
            }
            return o2.getValue().compareTo(o1.getValue());
        });

        String[] tokenSetTokens = tokenSet.split(" ");
        float c = threshold * tokenSetTokens.length;

        List<Integer> tids = new ArrayList<>();
        List<Signature> remover = new ArrayList<>();
        for (Signature s : signatures) {
            if (!tids.contains(s.getTid())) {
                tids.add(s.getTid());
                if (tids.size() >= c) {
                    break;
                }
            }
            remover.add(s);
        }
        signatures.removeAll(remover);
    }

    @Override
    public final boolean incrementToken() throws IOException {
        if (!consumed) {
            while (substrings.isEmpty() && input.incrementToken()) {
                tokenSet += termAtt.toString() + " ";
                consumed = true;
                tokenNumber++;
                int startLength = (int) Math.ceil(editSimilarityThreshold * termAtt.toString().length());
                int endLength = (int) Math.ceil(termAtt.toString().length() / editSimilarityThreshold);

                //Generate substrings
                for (int i = startLength; i <= endLength; i++) {

                    int maxEditDistThresh = (int) Math.floor(((1 - editSimilarityThreshold) / editSimilarityThreshold) * i);
                    int partitions = (int) Math.ceil((maxEditDistThresh + 1) / 2.0);
                    int editDistThresh = (int) Math.floor((1 - editSimilarityThreshold) * Integer.max(termAtt.toString().length(), i));
                    int l = (int) Math.floor(i / partitions);//tamanho de t' / d

                    //Case 1 - the first partition
                    for (int j = l - 2; j <= l; j++) {// [v-1, v+1]

                        int minEditDist = Math.abs((j) - (l - 1)) + Math.abs((termAtt.toString().length() - 1 - j) - (i - 1 - l));
                        if (j + 1 < termAtt.toString().length() && minEditDist <= editDistThresh && !substrings.contains(termAtt.toString().substring(0, j + 1)))
                            substrings.add(termAtt.toString().substring(0, j + 1));
                    }

                    //Case 2 - the last partition
                    int lastPartitionSize = i - ((partitions - 1) * l);
                    for (int j = termAtt.toString().length() - lastPartitionSize - 1; j <= termAtt.toString().length() - lastPartitionSize + 1; j++) {//[v-1, v+1]

                        int minEditDist = Math.abs((termAtt.toString().length() - 1 - j) - ((i - 1) - ((partitions - 1) * l))) + Math.abs(j - ((partitions - 1) * l));
                        if (j >= 0 && minEditDist <= editDistThresh && !substrings.contains(termAtt.toString().substring(j, termAtt.toString().length())))
                            substrings.add(termAtt.toString().substring(j, termAtt.toString().length()));
                    }

                    //Case 3 - the middle partitions
                    for (int j = l; j < ((partitions - 1) * l); j += l) {

                        for (int k = j - editDistThresh; k <= j + editDistThresh; k++) {
                            if (k < 0)
                                continue;

                            int minEditDist1 = Math.abs(((k + l - 2) - k) - ((j + l - 1) - j)) + Math.abs(k - j) + Math.abs((termAtt.toString().length() - (k + l - 2)) - (i - (j + l - 1)));
                            int minEditDist2 = Math.abs(((k + l - 1) - k) - ((j + l - 1) - j)) + Math.abs(k - j) + Math.abs((termAtt.toString().length() - (k + l - 1)) - (i - (j + l - 1)));
                            int minEditDist3 = Math.abs(((k + l) - k) - ((j + l - 1) - j)) + Math.abs(k - j) + Math.abs((termAtt.toString().length() - (k + l)) - (i - (j + l - 1)));

                            if (k + l - 2 < termAtt.toString().length() && minEditDist1 <= editDistThresh && k <= (j + editDistThresh - (2 * j / l)) && k >= (j - (editDistThresh - (2 * j / l))) && !substrings.contains(termAtt.toString().substring(k, k + l - 1)))
                                substrings.add(termAtt.toString().substring(k, k + l - 1));
                            if (k + l - 1 < termAtt.toString().length() && minEditDist2 <= editDistThresh && k <= (j + editDistThresh - (2 * j / l)) && k >= (j - (editDistThresh - (2 * j / l))) && !substrings.contains(termAtt.toString().substring(k, k + l)))
                                substrings.add(termAtt.toString().substring(k, k + l));
                            if (k + l < termAtt.toString().length() && minEditDist3 <= editDistThresh && k <= (j + editDistThresh - (2 * j / l)) && k >= (j - (editDistThresh - (2 * j / l))) && !substrings.contains(termAtt.toString().substring(k, k + l + 1)))
                                substrings.add(termAtt.toString().substring(k, k + l + 1));
                        }
                    }
                }

                for (String substring : substrings) {
                    addSubstringSignatures(signatures, substring, tokenNumber);
                }

                substrings.clear();
            }

            tokenSet = tokenSet.trim();
            sortAndPruneSignatures(signatures, tokenSet, tokenThreshold);
        }
        if (consumed && !signatures.isEmpty()) {
            Signature s = signatures.remove(0);
            termAtt.setEmpty();
            // Signatures are emitted in reverse-sorted order, so original
            // character offsets are non-monotonic; Lucene 9 rejects that.
            int start = nextOffset;
            int end = start + Math.max(1, s.getValue().length());
            nextOffset = end;
            offsetAtt.setOffset(start, end);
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
        nextOffset = 0;
    }
}
