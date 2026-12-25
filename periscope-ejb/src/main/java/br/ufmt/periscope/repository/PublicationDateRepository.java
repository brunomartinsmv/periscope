package br.ufmt.periscope.repository;

import java.util.List;

import jakarta.inject.Inject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Named;

import br.ufmt.periscope.model.Project;
import br.ufmt.periscope.report.Pair;
import br.ufmt.periscope.util.Filters;

import dev.morphia.Datastore;

@ApplicationScoped
@Named
public class PublicationDateRepository {

    private @Inject
    Datastore ds;

    public List<Pair> getPublicationsByDate(Project projetoAtual, Filters filtro) {
        return ApplicationDateRepository.countByYear(
                ds, projetoAtual, filtro, "publicationDate", "publicationPerYear");
    }
}
