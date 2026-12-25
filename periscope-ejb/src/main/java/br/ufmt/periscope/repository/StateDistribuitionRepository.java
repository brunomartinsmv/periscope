package br.ufmt.periscope.repository;

import br.ufmt.periscope.model.Project;
import br.ufmt.periscope.report.Pair;
import br.ufmt.periscope.util.Filters;
import dev.morphia.Datastore;
import java.util.List;
import jakarta.inject.Inject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Named;

@ApplicationScoped
@Named
public class StateDistribuitionRepository {

    private @Inject
    Datastore ds;

    public List<Pair> getStateDistribuitions(Project currentProject, Filters filtro) {
        return RegionDistribuitionRepository.getBrazilianStateDistribution(ds, currentProject, filtro, "acronym");
    }
}
