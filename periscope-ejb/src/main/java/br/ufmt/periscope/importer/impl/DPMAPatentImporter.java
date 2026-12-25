package br.ufmt.periscope.importer.impl;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import jakarta.enterprise.context.Dependent;
import jakarta.inject.Inject;
import jakarta.inject.Named;

import br.ufmt.periscope.enumerated.ClassificationType;
import br.ufmt.periscope.importer.PatentImporter;
import br.ufmt.periscope.model.Applicant;
import br.ufmt.periscope.model.Classification;
import br.ufmt.periscope.model.Country;
import br.ufmt.periscope.model.History;
import br.ufmt.periscope.model.Inventor;
import br.ufmt.periscope.model.Patent;
import br.ufmt.periscope.repository.CountryRepository;

@Dependent
@Named
public class DPMAPatentImporter implements PatentImporter {

    private static final Logger LOG = Logger.getLogger(DPMAPatentImporter.class.getName());

    private @Inject
    CountryRepository countryRepository;
    private BufferedReader bur = null;
    private String line = null;
    private Patent patent = null;
    private String lang = "EN";
    private SimpleDateFormat sdf = new SimpleDateFormat("dd.MM.yyyy");
    private SimpleDateFormat sdf2 = new SimpleDateFormat("yyyyMMdd");
    private String vet[] = null;

    @Override
    public boolean initWithStream(InputStream is) {
        if (is == null) {
            return false;
        }
        InputStreamReader isr = new InputStreamReader(is);
        bur = new BufferedReader(isr);
        try {
            String firstLine = bur.readLine();
            if (firstLine == null) {
                return false;
            }
            if (!firstLine.matches("\"Title.*")) {
                //Passa o cabeçalho
                line = bur.readLine();
                //Inicia na primeira linha dos dados
                line = bur.readLine();
                if (testLine(line)) {
                    patent = new Patent();
                    return true;
                }
            }
        } catch (IOException ex) {
            LOG.log(Level.SEVERE, "Failed to initialize DPMA stream", ex);
        }
        return false;
    }

    @Override
    public boolean hasNext() {
        return line != null && !line.trim().isEmpty();
    }

    @Override
    public Patent next() {
        try {
            parseLine();
        } catch (ParseException e) {
            LOG.log(Level.WARNING, "Failed to parse DPMA patent row; skipping record", e);
            patent = null;
        }
        nextLine();
        return patent;
    }

    private void parseLine() throws ParseException {
        patent = new Patent();
        vet = line.split("; ", -2);

        patent.setLanguage(lang);
        if (vet.length < 7) {
            patent = null;
            return;
        }
        if (vet[6].length() > 5) {
            patent.setTitleSelect(vet[6].substring(5));
        } else {
            patent = null;
            return;
        }
        String pubNumRaw = vet[0].trim();
        if (vet[2].length() > 0) {
            patent.setPublicationNumber(vet[0] + " " + sdf2.format(sdf.parse(vet[2])));
        } else {
            patent.setPublicationNumber(vet[0]);
        }
        Country pubCountry = pubNumRaw.length() >= 2
                ? countryRepository.getCountryByAcronym(pubNumRaw.substring(0, 2).toUpperCase())
                : null;
        patent.setPublicationCountry(pubCountry);
        if (vet[2].length() > 0) {
            patent.setPublicationDate(sdf.parse(vet[2]));
        } else {
            patent.setPublicationDate(null);
        }

        if (vet[1].length() > 0) {
            patent.setApplicationDate(sdf.parse(vet[1]));
        } else {
            patent.setApplicationDate(null);
        }
        patent.setApplicationCountry(pubCountry);

        //Carrega as classificações
        readClassifications();
        readApplicants();
        readInventors();
    }

    private boolean testLine(String test) {
        if (test == null) {
            return false;
        }
        String[] vetor = test.split("; ", -2);
        return vetor.length >= 7;
    }

    private List<History> parseParties(String raw) {
        List<History> parsed = new ArrayList<>();
        Country nulCountry = new Country();
        nulCountry.setName("");
        nulCountry.setAcronym("");
        nulCountry.setStates(null);

        String[] parts = raw.split(", ", -2);
        if (parts.length == 0 || parts[0].trim().isEmpty()) {
            return parsed;
        }

        parsed.add(buildPartyHistory(parts[0].trim(), parts.length > 1 ? parts[1] : null, nulCountry));
        for (int i = 1; i < parts.length; i++) {
            if (parts[i].trim().length() > 3 && parts[i].length() > 2) {
                String name = parts[i].substring(2).trim();
                if (!name.isEmpty()) {
                    parsed.add(buildPartyHistory(name, i + 1 < parts.length ? parts[i + 1] : null, nulCountry));
                }
            }
        }
        return parsed;
    }

    private History buildPartyHistory(String name, String nextSegment, Country fallbackCountry) {
        Country country = null;
        if (nextSegment != null && nextSegment.length() >= 2) {
            country = countryRepository.getCountryByAcronym(nextSegment.substring(0, 2));
        }
        if (country == null || country.getName() == null) {
            country = fallbackCountry;
        }
        History history = new History();
        history.setName(name);
        history.setCountry(country);
        return history;
    }

    private void readInventors() {
        List<Inventor> listInventors = patent.getInventors();
        for (History history : parseParties(vet[4])) {
            Inventor inventor = new Inventor();
            inventor.setName(history.getName());
            inventor.setCountry(history.getCountry());
            inventor.setHistory(history);
            listInventors.add(inventor);
        }
        patent.setInventors(listInventors);
    }

    private void readApplicants() {
        List<Applicant> listPa = patent.getApplicants();
        for (History history : parseParties(vet[5])) {
            Applicant applicant = new Applicant();
            applicant.setName(history.getName());
            applicant.setCountry(history.getCountry());
            applicant.setHistory(history);
            listPa.add(applicant);
        }
        patent.setApplicants(listPa);
    }

    private void readClassifications() {
        List<Classification> icais = patent.getClassifications();
        if (vet[3].trim().length() > 0) {
            String cleaned = vet[3].replace(" ", "");
            Classification icai = new Classification(cleaned, ClassificationType.ICAI);
            if (patent.getMainClassification() == null) {
                patent.setMainClassification(icai);
            }
            icais.add(icai);
        }
        patent.setClassifications(icais);
    }

    private void nextLine() {
        try {
            line = bur.readLine();
        } catch (IOException e) {
            LOG.log(Level.SEVERE, "I/O error while reading DPMA stream", e);
            throw new UncheckedIOException("Failed to read next DPMA line", e);
        }
    }

    @Override
    public void remove() {
    }

    @Override
    public String provider() {
        return "DPMA";
    }
}
