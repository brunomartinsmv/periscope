package br.ufmt.periscope.api.resource;

import br.ufmt.periscope.api.ApiException;
import br.ufmt.periscope.api.dto.PriorityInputDTO;
import br.ufmt.periscope.enumerated.ClassificationType;
import br.ufmt.periscope.model.Applicant;
import br.ufmt.periscope.model.Classification;
import br.ufmt.periscope.model.Country;
import br.ufmt.periscope.model.Inventor;
import br.ufmt.periscope.model.Patent;
import br.ufmt.periscope.model.Priority;
import br.ufmt.periscope.model.Project;
import br.ufmt.periscope.repository.CountryRepository;
import br.ufmt.periscope.repository.PatentRepository;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Projections;
import dev.morphia.Datastore;
import dev.morphia.query.FindOptions;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.jboss.resteasy.plugins.providers.multipart.InputPart;

import static dev.morphia.query.filters.Filters.eq;

/**
 * Shared mapping and date-parsing utilities for patent REST endpoints.
 */
@ApplicationScoped
public class PatentMapperSupport {

    @Inject
    private CountryRepository countryRepository;

    public PatentMapperSupport() {
    }

    public PatentMapperSupport(CountryRepository countryRepository) {
        this.countryRepository = countryRepository;
    }

    public void applyFields(
            Patent patent,
            String title,
            String abstractText,
            String publicationNumber,
            String publicationDate,
            String applicationNumber,
            String applicationDate,
            String applicationCountry,
            String language,
            String mainClassification,
            List<String> classifications,
            List<String> applicants,
            List<String> inventors,
            List<PriorityInputDTO> priorities,
            Boolean blacklisted,
            Boolean completed) {

        if (title != null) {
            patent.setTitleSelect(title.trim());
        }
        if (abstractText != null) {
            patent.setAbstractSelect(abstractText);
        }
        if (publicationNumber != null) {
            patent.setPublicationNumber(blankToNull(publicationNumber));
        }
        if (publicationDate != null) {
            patent.setPublicationDate(publicationDate.isBlank() ? null : parseDate(publicationDate));
        }
        if (applicationNumber != null) {
            patent.setApplicationNumber(blankToNull(applicationNumber));
        }
        if (applicationDate != null) {
            patent.setApplicationDate(applicationDate.isBlank() ? null : parseDate(applicationDate));
        }
        if (applicationCountry != null) {
            patent.setApplicationCountry(resolveCountry(applicationCountry));
        }
        if (language != null) {
            patent.setLanguage(blankToNull(language));
        }
        if (mainClassification != null || classifications != null) {
            applyClassifications(patent, mainClassification, classifications);
        }
        if (applicants != null) {
            patent.setApplicants(mergeByName(patent.getApplicants(), applicants, Applicant::getName, Applicant::new));
        }
        if (inventors != null) {
            patent.setInventors(mergeByName(patent.getInventors(), inventors, Inventor::getName, Inventor::new));
        }
        if (priorities != null) {
            patent.setPriorities(mapPriorities(priorities));
        }
        if (blacklisted != null) {
            patent.setBlacklisted(blacklisted);
        }
        if (completed != null) {
            patent.setCompleted(completed);
        }
    }

    private void applyClassifications(Patent patent, String mainClassification, List<String> classifications) {
        String previousMain = patent.getMainClassification() != null
                ? patent.getMainClassification().getValue() : null;
        boolean clearedMain = mainClassification != null && mainClassification.isBlank();
        String main = blankToNull(mainClassification);
        if (main == null && previousMain != null && !clearedMain) {
            main = previousMain;
        }
        List<Classification> result = new ArrayList<>();
        if (main != null) {
            Classification mainCls = new Classification(main, ClassificationType.ICAI);
            patent.setMainClassification(mainCls);
            result.add(mainCls);
        } else if (clearedMain) {
            patent.setMainClassification(null);
        }

        List<String> extras = classifications;
        if (extras == null && patent.getClassifications() != null) {
            extras = patent.getClassifications().stream()
                    .filter(c -> c != null && c.getValue() != null)
                    .map(Classification::getValue)
                    .filter(v -> !clearedMain || previousMain == null || !v.equalsIgnoreCase(previousMain))
                    .toList();
        }
        if (extras != null) {
            for (String raw : extras) {
                if (raw == null || raw.isBlank()) {
                    continue;
                }
                String normalized = raw.trim().toUpperCase();
                if (main != null && normalized.equalsIgnoreCase(main)) {
                    continue;
                }
                result.add(new Classification(normalized, ClassificationType.IC));
            }
        }
        patent.setClassifications(result);
    }

    private static <T> List<T> mergeByName(
            List<T> existing,
            List<String> names,
            Function<T, String> nameGetter,
            Function<String, T> factory) {
        Map<String, T> byUpperName = new LinkedHashMap<>();
        if (existing != null) {
            for (T item : existing) {
                if (item != null && nameGetter.apply(item) != null) {
                    byUpperName.putIfAbsent(nameGetter.apply(item).toUpperCase(), item);
                }
            }
        }
        List<T> out = new ArrayList<>();
        for (String raw : names) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String upper = raw.trim().toUpperCase();
            T prev = byUpperName.get(upper);
            out.add(prev != null ? prev : factory.apply(upper));
        }
        return out;
    }

    private List<Priority> mapPriorities(List<PriorityInputDTO> inputs) {
        List<Priority> out = new ArrayList<>();
        for (PriorityInputDTO input : inputs) {
            if (input == null) {
                continue;
            }
            boolean hasValue = input.value() != null && !input.value().isBlank();
            boolean hasCountry = input.countryAcronym() != null && !input.countryAcronym().isBlank();
            boolean hasDate = input.date() != null && !input.date().isBlank();
            if (!hasValue && !hasCountry && !hasDate) {
                continue;
            }
            Priority p = new Priority();
            if (hasValue) {
                p.setValue(input.value().trim());
            }
            p.setCountry(resolveCountry(input.countryAcronym()));
            if (hasDate) {
                p.setDate(parseDate(input.date()));
            }
            out.add(p);
        }
        return out;
    }

    public Country resolveCountry(String acronym) {
        if (acronym == null || acronym.isBlank()) {
            return null;
        }
        String code = acronym.trim().toUpperCase();
        Country found = countryRepository != null ? countryRepository.getCountryByAcronym(code) : null;
        Country copy = new Country();
        if (found != null) {
            copy.setId(found.getId());
            copy.setAcronym(found.getAcronym());
            copy.setName(found.getName());
        } else {
            copy.setAcronym(code);
            copy.setName(code);
        }
        copy.setStates(null);
        return copy;
    }

    public static Date parseDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        try {
            return Date.from(Instant.parse(trimmed));
        } catch (DateTimeParseException ignored) {
            // Try ISO local date or offset date time
        }
        try {
            return Date.from(OffsetDateTime.parse(trimmed).toInstant());
        } catch (DateTimeParseException ignored) {
            // Try YYYY-MM-DD
        }
        try {
            LocalDate ld = LocalDate.parse(trimmed);
            return Date.from(ld.atStartOfDay(ZoneOffset.UTC).toInstant());
        } catch (DateTimeParseException ex) {
            throw ApiException.badRequest("Invalid date format (expected YYYY-MM-DD or ISO-8601): " + raw);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    static int safeSkip(int page, int size) {
        long skip = (long) page * size;
        if (skip > Integer.MAX_VALUE) {
            throw ApiException.badRequest("page is too large");
        }
        return (int) skip;
    }

    static String findPatentProjectId(Datastore ds, ObjectId oid) {
        String collection = ds.getMapper().getEntityModel(Patent.class).getCollectionName();
        Document raw = ds.getDatabase().getCollection(collection)
                .find(Filters.eq("_id", oid))
                .projection(Projections.include("project"))
                .first();
        if (raw == null) {
            throw ApiException.notFound("Patent not found");
        }
        String projectId = PatentRepository.extractRefId(raw.get("project"));
        if (projectId == null) {
            throw ApiException.notFound("Patent has no project");
        }
        return projectId;
    }

    static Patent loadPatentByIdWithProjectStub(Datastore ds, ObjectId oid, String projectId) {
        Patent patent = ds.find(Patent.class)
                .filter(eq("_id", oid))
                .first(new FindOptions().projection().exclude("project"));
        if (patent == null) {
            throw ApiException.notFound("Patent not found");
        }
        Project stub = new Project();
        stub.setId(new ObjectId(projectId));
        patent.setProject(stub);
        return patent;
    }

    static LoadedPatent loadPatentWithProjectStub(Datastore ds, String id) {
        if (id == null || !ObjectId.isValid(id)) {
            throw ApiException.badRequest("Invalid patent id");
        }
        ObjectId oid = new ObjectId(id);
        String projectId = findPatentProjectId(ds, oid);
        Patent patent = loadPatentByIdWithProjectStub(ds, oid, projectId);
        return new LoadedPatent(patent, projectId);
    }

    static String extractFileName(InputPart part) {
        String header = part.getHeaders().getFirst("Content-Disposition");
        if (header == null) {
            return "upload";
        }
        for (String token : header.split(";")) {
            if (token.trim().startsWith("filename")) {
                String[] name = token.split("=", 2);
                if (name.length > 1) {
                    String cleaned = name[1].trim().replace("\"", "");
                    if (!cleaned.isEmpty()) {
                        return cleaned;
                    }
                }
            }
        }
        return "upload";
    }

    record LoadedPatent(Patent patent, String projectId) {
    }
}
