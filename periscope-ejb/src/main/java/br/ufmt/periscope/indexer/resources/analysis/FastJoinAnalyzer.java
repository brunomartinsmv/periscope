package br.ufmt.periscope.indexer.resources.analysis;

import java.io.Serializable;
import java.util.function.UnaryOperator;

import jakarta.inject.Inject;
import jakarta.inject.Named;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.Tokenizer;
import org.apache.lucene.analysis.core.LowerCaseFilter;
import org.apache.lucene.analysis.core.StopFilter;
import org.apache.lucene.analysis.core.WhitespaceTokenizer;
import org.apache.lucene.analysis.en.EnglishAnalyzer;
import org.apache.lucene.analysis.miscellaneous.ASCIIFoldingFilter;

/**
 * The PatenteeAnalyzer class will make the patentee names pre-processing, the
 * operations is : Normalize (pass the characters to lowercase); Pass the chars
 * to your ASCII equivalents; Removes the English Stopwords; Removes the Common
 * Descriptors of the names.
 *
 * @author mattyws
 */
@Named
public class FastJoinAnalyzer extends Analyzer  implements Serializable{

    private static final long serialVersionUID = 1L;
    
    @Inject
    private CommonDescriptorsSet descriptorSet;

    public FastJoinAnalyzer() {
    }

    /** For unit tests without CDI. */
    public FastJoinAnalyzer(CommonDescriptorsSet descriptorSet) {
        this.descriptorSet = descriptorSet;
    }
    
    @Override
    protected TokenStreamComponents createComponents(String field) {
        return buildComponents(descriptorSet, UnaryOperator.identity());
    }

    static TokenStreamComponents buildComponents(
            CommonDescriptorsSet descriptorSet,
            UnaryOperator<TokenStream> tail) {
        Tokenizer source = new WhitespaceTokenizer();
        TokenStream stream = new LowerCaseFilter(source);
        stream = new ASCIIFoldingFilter(stream);
        stream = new StopFilter(stream, EnglishAnalyzer.ENGLISH_STOP_WORDS_SET);
        stream = new CommonDescriptorsTokenFilter(stream, descriptorSet);
        return new TokenStreamComponents(source, tail.apply(stream));
    }

}
