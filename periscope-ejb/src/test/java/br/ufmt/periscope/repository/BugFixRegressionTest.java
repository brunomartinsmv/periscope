package br.ufmt.periscope.repository;

import br.ufmt.periscope.importer.PatentImporter;
import br.ufmt.periscope.indexer.PatentIndexer;
import br.ufmt.periscope.model.Patent;
import br.ufmt.periscope.model.Project;
import br.ufmt.periscope.model.Rule;
import br.ufmt.periscope.model.RuleType;
import br.ufmt.periscope.report.ApplicationDateReport;
import br.ufmt.periscope.report.ChartSeries;
import br.ufmt.periscope.report.Pair;
import br.ufmt.periscope.util.Filters;
import br.ufmt.periscope.util.Resources;
import com.mongodb.MongoClientSettings;
import dev.morphia.Datastore;
import dev.morphia.query.Query;
import dev.morphia.query.filters.Filter;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BugFixRegressionTest {

    @Test
    void buildClientSettingsPreservesSpecialCharsInSeparateMongoPassword() {
        Map<String, String> env = Map.of(
                "MONGODB_URI", "mongodb://mongo:27017/Periscope",
                "MONGODB_USERNAME", "periscope",
                "MONGODB_PASSWORD", "p@ss:w/rd#100%!",
                "MONGODB_AUTH_SOURCE", "admin");
        MongoClientSettings settings = Resources.buildClientSettings(env::get);

        assertThat(settings.getCredential()).isNotNull();
        assertThat(settings.getCredential().getUserName()).isEqualTo("periscope");
        assertThat(settings.getCredential().getSource()).isEqualTo("admin");
        assertThat(new String(settings.getCredential().getPassword())).isEqualTo("p@ss:w/rd#100%!");
    }

    @Test
    @SuppressWarnings("unchecked")
    void ruleSaveScopesExistingLookupByRuleType() throws Exception {
        Datastore ds = mock(Datastore.class);
        Query<Rule> query = mock(Query.class);
        when(ds.find(Rule.class)).thenReturn(query);
        when(query.filter(any(Filter[].class))).thenReturn(query);
        when(query.first()).thenReturn(null);

        RuleRepository repo = new RuleRepository();
        inject(repo, "ds", ds);

        Project project = new Project();
        project.setId(new ObjectId());

        Rule inventorRule = new Rule();
        inventorRule.setProject(project);
        inventorRule.setName("SILVA");
        inventorRule.setType(RuleType.INVENTOR);
        inventorRule.setSubstitutions(new HashSet<>(List.of("SILVA J")));

        repo.save(inventorRule);

        ArgumentCaptor<Filter[]> filterCaptor = ArgumentCaptor.forClass(Filter[].class);
        verify(query, org.mockito.Mockito.times(2)).filter(filterCaptor.capture());
        List<Filter> allFilters = filterCaptor.getAllValues().stream()
                .flatMap(Arrays::stream)
                .toList();
        assertThat(allFilters).anySatisfy(f -> {
            assertThat(f.getField()).isEqualTo("type");
            assertThat(f.getValue()).isEqualTo(RuleType.INVENTOR);
        });
        verify(ds).save(inventorRule);
    }

    @Test
    @SuppressWarnings("unchecked")
    void batchImportDeduplicatesIdenticalPublicationNumbersWithinSingleBatch() throws Exception {
        Datastore ds = mock(Datastore.class);
        PatentIndexer indexer = mock(PatentIndexer.class);
        Query<Patent> query = mock(Query.class);
        when(ds.find(Patent.class)).thenReturn(query);
        when(query.filter(any(Filter[].class))).thenReturn(query);
        when(query.count()).thenReturn(0L);

        PatentRepository repo = new PatentRepository();
        inject(repo, "ds", ds);
        inject(repo, "patentIndexer", indexer);

        Project project = new Project();
        project.setId(new ObjectId());

        Patent p1 = new Patent();
        p1.setPublicationNumber("BR100");
        Patent p2 = new Patent();
        p2.setPublicationNumber("BR100");
        Patent p3 = new Patent();
        p3.setPublicationNumber("BR200");

        Iterator<Patent> it = List.of(p1, p2, p3).iterator();
        PatentImporter importer = mock(PatentImporter.class);
        when(importer.hasNext()).thenAnswer(inv -> it.hasNext());
        when(importer.next()).thenAnswer(inv -> it.next());

        List<String> warnings = new ArrayList<>();
        repo.savePatentToDatabase(importer, project, warnings);

        assertThat(project.getPatents()).hasSize(2);
        assertThat(project.getPatents()).extracting(Patent::getPublicationNumber)
                .containsExactly("BR100", "BR200");
        assertThat(warnings).isEmpty();
    }

    @Test
    void applicationDateReportPreservesAscendingYearOrder() throws Exception {
        ApplicationDateRepository repo = mock(ApplicationDateRepository.class);
        Project project = new Project();
        project.setId(new ObjectId());
        Filters filters = new Filters();
        when(repo.getApplicationsByDate(eq(project), eq(filters)))
                .thenReturn(new ArrayList<>(List.of(new Pair("2020", 2), new Pair("2021", 5), new Pair("2022", 1))));

        ApplicationDateReport report = new ApplicationDateReport();
        inject(report, "repo", repo);

        ChartSeries series = report.applicationDateSeries(project, filters);
        assertThat(new ArrayList<>(series.getData().keySet())).containsExactly(2020, 2021, 2022);
    }

    private static void inject(Object target, String fieldName, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(fieldName);
        f.setAccessible(true);
        f.set(target, value);
    }
}
