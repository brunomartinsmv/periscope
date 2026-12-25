package br.ufmt.periscope.indexer.resources.analysis;

import java.io.Serializable;

import jakarta.inject.Inject;
import jakarta.inject.Named;

import org.apache.lucene.analysis.Analyzer;

/**
 *
 *
 * @author mattyws
 */
@Named
public class QuerySignaturesAnalyzer extends Analyzer  implements Serializable{

    private static final long serialVersionUID = 1L;

    @Inject
    private CommonDescriptorsSet descriptorSet;

    public QuerySignaturesAnalyzer() {
    }

    /** For unit tests without CDI. */
    public QuerySignaturesAnalyzer(CommonDescriptorsSet descriptorSet) {
        this.descriptorSet = descriptorSet;
    }

    
    @Override
    protected TokenStreamComponents createComponents(String field) {
        return FastJoinAnalyzer.buildComponents(descriptorSet, QuerySignaturesTokenFilter::new);
    }

}
