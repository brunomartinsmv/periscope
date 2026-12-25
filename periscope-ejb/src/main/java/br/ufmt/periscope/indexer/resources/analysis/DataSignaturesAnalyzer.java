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
public class DataSignaturesAnalyzer extends Analyzer  implements Serializable{

    private static final long serialVersionUID = 1L;

    @Inject
    private CommonDescriptorsSet descriptorSet;

    public DataSignaturesAnalyzer() {
    }

    /** For unit tests without CDI. */
    public DataSignaturesAnalyzer(CommonDescriptorsSet descriptorSet) {
        this.descriptorSet = descriptorSet;
    }
    
    @Override
    protected TokenStreamComponents createComponents(String field) {
        return FastJoinAnalyzer.buildComponents(descriptorSet, DataSignaturesTokenFilter::new);
    }

}
