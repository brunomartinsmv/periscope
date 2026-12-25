package br.ufmt.periscope.repository;

import br.ufmt.periscope.model.Applicant;
import br.ufmt.periscope.model.Country;
import br.ufmt.periscope.model.History;
import br.ufmt.periscope.model.Inventor;
import br.ufmt.periscope.model.Patent;
import br.ufmt.periscope.model.Project;
import br.ufmt.periscope.model.Rule;
import br.ufmt.periscope.model.RuleType;
import dev.morphia.Datastore;
import dev.morphia.query.FindOptions;
import dev.morphia.query.Query;
import jakarta.inject.Inject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Named;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Function;
import org.bson.types.ObjectId;

import static dev.morphia.query.filters.Filters.eq;

@ApplicationScoped
@Named
public class RuleRepository {

    private @Inject
    Datastore ds;

    public List<Rule> getAllRule(Project project) {
        FindOptions options = new FindOptions();
        options.projection().include("_id", "name", "acronym", "substitutions",
                "country", "state", "type", "nature");
        return ds.find(Rule.class)
                .filter(eq("project", project))
                .iterator(options)
                .toList();
    }

    public void undoApplicantRule(Project project, String name) {
        undoRule(project, "applicants.name", name, Patent::getApplicants,
                Applicant::getName, Applicant::getHistory, Applicant::setName,
                Applicant::setHarmonized, Applicant::getCountry, Applicant::setCountry);
    }

    public void undoInventorRule(Project project, String name) {
        undoRule(project, "inventors.name", name, Patent::getInventors,
                Inventor::getName, Inventor::getHistory, Inventor::setName,
                Inventor::setHarmonized, Inventor::getCountry, Inventor::setCountry);
    }

    private <T> void undoRule(
            Project project,
            String fieldPath,
            String name,
            Function<Patent, List<T>> itemsGetter,
            Function<T, String> nameGetter,
            Function<T, History> historyGetter,
            BiConsumer<T, String> nameSetter,
            BiConsumer<T, Boolean> harmonizedSetter,
            Function<T, Country> countryGetter,
            BiConsumer<T, Country> countrySetter) {
        List<Patent> patents = ds.find(Patent.class)
                .filter(eq("project", project), eq(fieldPath, name))
                .iterator()
                .toList();
        for (Patent patent : patents) {
            List<T> items = itemsGetter.apply(patent);
            if (items == null) {
                continue;
            }
            boolean changed = false;
            for (T item : items) {
                if (Objects.equals(nameGetter.apply(item), name)) {
                    restoreFromHistory(item, historyGetter, nameSetter, harmonizedSetter, countryGetter, countrySetter);
                    changed = true;
                }
            }
            if (changed) {
                ds.save(patent);
            }
        }
    }

    private static <T> void restoreFromHistory(
            T item,
            Function<T, History> historyGetter,
            BiConsumer<T, String> nameSetter,
            BiConsumer<T, Boolean> harmonizedSetter,
            Function<T, Country> countryGetter,
            BiConsumer<T, Country> countrySetter) {
        History history = historyGetter.apply(item);
        if (history == null) {
            return;
        }
        nameSetter.accept(item, history.getName());
        harmonizedSetter.accept(item, false);
        if (history.getCountry() != null) {
            Country current = countryGetter.apply(item);
            if (current == null) {
                countrySetter.accept(item, history.getCountry());
            } else {
                current.setName(history.getCountry().getName());
                current.setAcronym(history.getCountry().getAcronym());
            }
        }
    }

    public List<Rule> getApplicantRule(Project project) {
        return ds.find(Rule.class)
                .filter(eq("project", project), eq("type", RuleType.APPLICANT))
                .iterator()
                .toList();
    }

    public List<Rule> getInventorRule(Project project) {
        return ds.find(Rule.class)
                .filter(eq("project", project), eq("type", RuleType.INVENTOR))
                .iterator()
                .toList();
    }

    public void save(Rule rule) {
        Rule existing = rule.getProject() != null
                ? findByNameAndProject(rule.getName(), rule.getProject(), rule.getType())
                : null;
        ObjectId obsoleteId = null;
        if (existing != null && (rule.getId() == null || !existing.getId().equals(rule.getId()))) {
            if (existing.getSubstitutions() != null) {
                if (rule.getSubstitutions() == null) {
                    rule.setSubstitutions(new HashSet<>());
                }
                rule.getSubstitutions().addAll(existing.getSubstitutions());
            }
            if (rule.getId() == null) {
                rule.setId(existing.getId());
            } else {
                obsoleteId = existing.getId();
            }
        }
        ds.save(rule);
        if (obsoleteId != null) {
            delete(obsoleteId.toString());
        }
    }

    public void update(Rule rule) {
        ds.save(rule);
    }

    public Rule findByNameAndProject(String name, Project project, RuleType type) {
        if (name == null || name.isBlank() || project == null) {
            return null;
        }
        Query<Rule> query = ds.find(Rule.class)
                .filter(eq("project", project),
                        dev.morphia.query.filters.Filters.regex("name",
                                "^" + java.util.regex.Pattern.quote(name.trim()) + "$")
                                .caseInsensitive());
        if (type != null) {
            query.filter(eq("type", type));
        }
        return query.first();
    }

    public Rule findById(String id) {
        if (id == null || !ObjectId.isValid(id)) {
            return null;
        }
        return ds.find(Rule.class).filter(eq("_id", new ObjectId(id))).first();
    }

    public void delete(String id) {
        Rule rule = findById(id);
        if (rule != null) {
            ds.delete(rule);
        }
    }

}
