package br.ufmt.periscope.indexer.resources.analysis;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.apache.lucene.analysis.TokenFilter;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.analysis.tokenattributes.OffsetAttribute;

/**
 * The token filter that will remove the Common company descriptors
 *
 * @author mattyws
 */
public final class CommonDescriptorsTokenFilter extends TokenFilter {

    // The attribute to manupulate the token as a string
    private final CharTermAttribute termAtt = addAttribute(CharTermAttribute.class);
    // The attribute to control the positions of the tokens
    private final OffsetAttribute offsetAtt = addAttribute(OffsetAttribute.class);
    // This is the set for the common descriptors, this is the file for the descriptors
    private CommonDescriptorsSet descriptorsSet;
    // This will contain the tokens, because is more easy to control in a list
    public List<String> tokens = new ArrayList<String>();
    public List<String> tokensCopy = new ArrayList<String>();
    // Bolleans to help the operations
    public boolean consumed = false, removed = false, constructed = false,
            removeIt;
    // Auxiliar variables
    public int pos, start;
    public String text;

    /**
     * The default constructor for TokenFilter
     *
     * @param input the input TokenStream
     * @param descriptorsSet the common descriptorsSet
     */
    public CommonDescriptorsTokenFilter(TokenStream input, CommonDescriptorsSet descriptorsSet) {
        super(input);
        this.descriptorsSet = descriptorsSet;
    }

    @Override
    public final boolean incrementToken() throws IOException {
        // If we not consumed all tokens, then cosume it!
        while (!consumed) {
            consumed = true;
            while (input.incrementToken()) {
                if (!termAtt.toString().replaceAll("[^A-Za-z0-9_]", "").isEmpty()) {
                    tokens.add(termAtt.toString().replaceAll("[^A-Za-z0-9_]", ""));
                }
            }
            for (int i = 0; i < tokens.size(); i++){
                tokensCopy.add(i, tokens.get(i));
            }
            // The start position
            pos = 0;
        }
        // If we not remove the common descriptors, and the size of the
        // name it's greater than 2
        while (!removed && tokens.size() > 2) {
            // Remove the common descriptors
            while (pos < tokens.size()) {
                if (descriptorsSet.contains(tokens.get(pos).trim())) {
                    // In there we may remove it
                    removeIt = true;
                    int j = pos + 1;
                    while (j < tokens.size() && removeIt && pos != 0) {
                        // But if have some word after this that is not an
                        // common descriptor, we will not remove it
                        if (tokens.get(j).length() > 1 && !descriptorsSet.contains(tokens.get(j).trim())) {
                            removeIt = false;
                        }
                        j += 1;
                    }
                    // If we need to remove, so, remove
                    if (removeIt) {
                        tokens.remove(pos);
                        pos -= 1;
                    }
                }
                pos += 1;
            }
            if (tokens.isEmpty())
                tokens = tokensCopy;
            removed = true;
        }
        // Emit the filtered tokens directly
        if (removed || tokens.size() <= 2) {
            if (!constructed) {
                constructed = true;
                pos = 0;
                start = 0;
            }
            if (pos < tokens.size()) {
                String token = tokens.get(pos++);
                int end = start + token.length();
                offsetAtt.setOffset(start, end);
                termAtt.setEmpty().append(token);
                start = end + 1;
                return true;
            }
        }
        // Flush the results because the reuse strategy of the Lucene
        this.flush();
        return false;
    }

    @Override
    public void reset() throws IOException {
        super.reset();
        this.flush();
    }

    private void flush() {
        pos = 0;
        start = 0;
        text = null;
        tokens = new ArrayList<String>();
        tokensCopy = new ArrayList<String>();
        consumed = false;
        removed = false;
        constructed = false;
    }

}

