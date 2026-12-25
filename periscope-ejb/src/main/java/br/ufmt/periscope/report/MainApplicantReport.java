package br.ufmt.periscope.report;

import java.util.Collections;
import java.util.List;

import jakarta.inject.Inject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Named;

import br.ufmt.periscope.model.Project;
import br.ufmt.periscope.repository.ApplicantRepository;
import br.ufmt.periscope.util.Filters;

@ApplicationScoped
@Named
public class MainApplicantReport {

    private @Inject
    ApplicantRepository repo;

    public ChartSeries mainApplicantSeries(Project currentProject, int limit, Filters filtro) {
        ChartSeries series = new ChartSeries("Número de Depositos");
        List<Pair> items = repo.getMainApplicants(currentProject, limit, filtro);
        Collections.reverse(items);

        for (Pair pair : items) {
            String name = (String) pair.getKey();
            Number count = (Number) pair.getValue();
            series.set(name, count.intValue());
        }

        return series;
    }

}
