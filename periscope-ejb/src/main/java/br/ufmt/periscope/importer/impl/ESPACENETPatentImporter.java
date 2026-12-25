package br.ufmt.periscope.importer.impl;

import br.ufmt.periscope.enumerated.ClassificationType;
import br.ufmt.periscope.importer.PatentImporter;
import br.ufmt.periscope.model.Applicant;
import br.ufmt.periscope.model.Classification;
import br.ufmt.periscope.model.Country;
import br.ufmt.periscope.model.History;
import br.ufmt.periscope.model.Inventor;
import br.ufmt.periscope.model.Patent;
import br.ufmt.periscope.model.Priority;
import br.ufmt.periscope.repository.CountryRepository;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.StringTokenizer;
import java.util.logging.Level;
import java.util.logging.Logger;
import jakarta.inject.Inject;
import org.apache.poi.hssf.usermodel.HSSFSheet;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;

public class ESPACENETPatentImporter implements PatentImporter {

    private static final Logger LOG = Logger.getLogger(ESPACENETPatentImporter.class.getName());

    private @Inject
    CountryRepository countryRepository;
    private String lang = "EN";
    private HSSFWorkbook wb;
    private HSSFSheet sheet;
    private Row row;
    private InputStreamReader isr;
    private BufferedReader br;
    private Iterator<Row> rowIterator;
    private String line;
    private SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
    private SimpleDateFormat sdf2 = new SimpleDateFormat("yyyyMMdd");
    private InputStream fileDetect;
    private InputStream content;
    private String fileType;
    private Patent patent;

    private record ParsedParty(String name, Country country, History history) {
    }

    @Override
    public boolean initWithStream(InputStream is) {
        if (is == null) {
            return false;
        }
        try {
            /*Clonando a inputstream para manipulá-la, são geradas outras 2 inputstream
             A primeira (fileDetect) é reponsável pela detecção do formato do arquivo
             A segunda (content) é o conteúdo em si da inputstream
             */
            cloneInputStream(is);
            isr = new InputStreamReader(fileDetect);
            br = new BufferedReader(isr);

            //Detectando o tipo de arquivo, a primeira linha do CSV sempre começa com "Title" ...
            String firstLine = br.readLine();
            if (firstLine == null) {
                return false;
            }
            if (!firstLine.matches("\"Title.*")) {
                fileType = "xls";
                if (!xlsManipulator()) {
                    return false;
                }
            } else {
                fileType = "csv";
                next();
            }

        } catch (IOException ex) {
            //Se entrar aqui é porque o arquivo não está no padrão
            LOG.log(Level.SEVERE, null, ex);
            return false;
        }
        return true;
    }

    /**
     * Clones an InputStream into two replayable streams.
     * Adapted from http://stackoverflow.com/questions/5923817/how-to-clone-an-inputstream
     */
    private void cloneInputStream(InputStream input) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buffer = new byte[1024];
        int len;
        while ((len = input.read(buffer)) > -1) {
            baos.write(buffer, 0, len);
        }
        baos.flush();
        byte[] bytes = baos.toByteArray();
        fileDetect = new ByteArrayInputStream(bytes);
        content = new ByteArrayInputStream(bytes);
    }

    @Override
    public boolean hasNext() {
        if ("xls".equalsIgnoreCase(fileType)) {
            return rowIterator != null && rowIterator.hasNext();
        }
        return line != null && !line.trim().isEmpty();
    }

    @Override
    public Patent next() {
        patent = new Patent();
        if ("xls".equalsIgnoreCase(fileType)) {
            parseLineXLS();
        } else {
            if (line != null) {
                fillPatentCSV();
            }
            nextLine();
        }
        return patent;
    }

    @Override
    public void remove() {
    }

    private boolean xlsManipulator() throws IOException {
        wb = new HSSFWorkbook(content);
        if (wb.getNumberOfSheets() == 0) {
            return false;
        }
        sheet = wb.getSheetAt(0);
        rowIterator = sheet.iterator();

        //Pulando 5 primeiras linhas (Logotipo, Numero de resultados, Titulo, Quantidade, Cabecalho)
        for (int i = 0; i < 5; i++) {
            if (!rowIterator.hasNext()) {
                return false;
            }
            rowIterator.next();
        }
        return true;
    }

    private void parseLineXLS() {

        String contentString;

        patent.setLanguage(lang);

        row = rowIterator.next(); //Percorrendo cada linha (patente)
        // Para cada linha (patente), pega cada atributo (Titulo, Publicação, Autor ...)
        Iterator<Cell> cellIterator = row.cellIterator();
        while (cellIterator.hasNext()) {

            Cell cell = cellIterator.next(); // Pegando cada coluna (atributo)

            switch (cell.getCellType()) {

                case CellType.STRING:
                    contentString = cell.getStringCellValue().replaceAll("[\u2002]", " "); // Isso é para substituir o caracter especial por espaço em codificaçao UTF8
                    fillPatentXLS(cell.getColumnIndex(), contentString.replaceAll("[\u00e2][\u20ac][\u201a]", " ")); // Isso é para substituir o caracter especial por espaço em codificaçao CP1252
                    break;

                default:
                    break;
            }

        }
    }

    private static Country emptyCountry() {
        Country nulCountry = new Country();
        nulCountry.setName("");
        nulCountry.setAcronym("");
        nulCountry.setStates(null);
        return nulCountry;
    }

    private List<ParsedParty> parseXlsParties(String contentString, Country nulCountry) {
        List<ParsedParty> parties = new ArrayList<>();
        StringTokenizer st = new StringTokenizer(contentString, "\n");
        while (st.hasMoreTokens()) {
            StringTokenizer st2 = new StringTokenizer(st.nextToken());
            StringBuilder nameBuilder = new StringBuilder();
            String countryCode = "";
            while (st2.hasMoreTokens()) {
                String aux = st2.nextToken();
                if (aux.matches("\\[.+\\]+")) {
                    countryCode = aux.replace("[", "").replace("]", "").trim();
                } else {
                    nameBuilder.append(aux).append(' ');
                }
            }
            String name = nameBuilder.toString();
            if (!name.trim().isEmpty()) {
                Country resolved = countryRepository.getCountryByAcronym(countryCode);
                if (resolved == null) {
                    resolved = nulCountry;
                }
                History h = new History();
                h.setName(name);
                h.setCountry(resolved);
                parties.add(new ParsedParty(name, resolved, h));
            }
        }
        return parties;
    }

    private ParsedParty parseCsvParty(String contentString, Country nulCountry) {
        String name = contentString.replaceAll("\\[.*]", "").trim();
        if (name.isEmpty()) {
            return null;
        }
        Country resolved = null;
        int open = contentString.indexOf('[');
        int close = contentString.indexOf(']');
        if (open >= 0 && close > open) {
            resolved = countryRepository.getCountryByAcronym(contentString.substring(open + 1, close));
        }
        if (resolved == null) {
            resolved = nulCountry;
        }
        History h = new History();
        h.setName(name);
        h.setCountry(resolved);
        return new ParsedParty(name, resolved, h);
    }

    private void fillPatentXLS(int columnIndex, String contentString) {
        Country nulCountry = emptyCountry();
        StringTokenizer st;
        switch (columnIndex) {
            case 0:
                patent.setTitleSelect(contentString);
                break;
            case 1:
                patent.setPublicationNumber(contentString);
                break;
            case 2:
                try {
                    patent.setPublicationDate(sdf.parse(contentString));
                } catch (ParseException ex) {
                    LOG.log(Level.SEVERE, null, ex);
                }
                break;
            case 3:
                List<Inventor> inventors = patent.getInventors();
                for (ParsedParty p : parseXlsParties(contentString, nulCountry)) {
                    Inventor inventor = new Inventor();
                    inventor.setName(p.name());
                    inventor.setCountry(p.country());
                    inventor.setHistory(p.history());
                    inventors.add(inventor);
                }
                patent.setInventors(inventors);
                break;
            case 4:
                List<Applicant> applicants = patent.getApplicants();
                for (ParsedParty p : parseXlsParties(contentString, nulCountry)) {
                    Applicant applicant = new Applicant();
                    applicant.setName(p.name());
                    applicant.setCountry(p.country());
                    applicant.setHistory(p.history());
                    applicants.add(applicant);
                }
                patent.setApplicants(applicants);
                break;
            case 5:
                List<Classification> classifications = patent.getClassifications();
                st = new StringTokenizer(contentString, "\n");
                while (st.hasMoreTokens()) {
                    String token = st.nextToken().trim();
                    if (!token.isEmpty()) {
                        Classification classification = new Classification();
                        classification.setType(ClassificationType.IC);
                        classification.setValue(token);
                        classifications.add(classification);
                    }
                }
                if (!classifications.isEmpty()) {
                    patent.setMainClassification(classifications.get(0));
                }
                patent.setClassifications(classifications);
                break;
            case 6:
                //"Cooperative Patent Classification: ";
                List<Classification> cpcClassifications = patent.getCpcClassifications();
                st = new StringTokenizer(contentString, "\n");
                while (st.hasMoreTokens()) {
                    String token = st.nextToken().trim();
                    if (!token.isEmpty()) {
                        Classification cpcClassification = new Classification();
                        cpcClassification.setType(ClassificationType.IC);
                        cpcClassification.setValue(token);
                        cpcClassifications.add(cpcClassification);
                    }
                }
                if (!cpcClassifications.isEmpty()) {
                    patent.setMainCPCClassification(cpcClassifications.get(0));
                }
                patent.setCpcClassifications(cpcClassifications);
                break;
            case 7:
                patent.setApplicationNumber(contentString);
                String trimmedApp = contentString.trim();
                if (trimmedApp.length() >= 2) {
                    patent.setApplicationCountry(countryRepository.getCountryByAcronym(trimmedApp.substring(0, 2).toUpperCase()));
                }
                break;
            case 8:
                try {
                    patent.setApplicationDate(sdf2.parse(contentString));
                } catch (ParseException ex) {
                    LOG.log(Level.SEVERE, null, ex);
                }
                break;
            case 9:
                List<Priority> priorities = patent.getPriorities();
                st = new StringTokenizer(contentString, "\n");
                while (st.hasMoreTokens()) {
                    String lineToken = st.nextToken().trim();
                    if (lineToken.isEmpty()) {
                        continue;
                    }
                    StringTokenizer st2 = new StringTokenizer(lineToken);
                    if (!st2.hasMoreTokens()) {
                        continue;
                    }
                    String codeToken = st2.nextToken();
                    Priority priority = new Priority();
                    if (codeToken.length() >= 2) {
                        priority.setCountry(countryRepository.getCountryByAcronym(codeToken.substring(0, 2)));
                        priority.setValue(codeToken.substring(2));
                    } else {
                        priority.setValue(codeToken);
                    }
                    if (st2.hasMoreTokens()) {
                        String dateToken = st2.nextToken();
                        try {
                            priority.setDate(sdf2.parse(dateToken));
                        } catch (ParseException ex) {
                            LOG.log(Level.SEVERE, null, ex);
                        }
                    }
                    priorities.add(priority);
                }
                patent.setPriorities(priorities);
                break;
        }

    }

    private void nextLine() {
        try {
            line = br.readLine();
        } catch (IOException e) {
            line = null;
        }
    }

    static List<String> parseCsvFields(String rawLine) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        int len = rawLine.length();
        for (int i = 0; i < len; i++) {
            char ch = rawLine.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < len && rawLine.charAt(i + 1) == '"') {
                        current.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    current.append(ch);
                }
            } else {
                if (ch == '"') {
                    inQuotes = true;
                } else if (ch == ',') {
                    fields.add(current.toString());
                    current.setLength(0);
                } else {
                    current.append(ch);
                }
            }
        }
        fields.add(current.toString());
        return fields;
    }

    private void fillPatentCSV() {
        patent.setLanguage(lang);
        List<String> columns = parseCsvFields(line);
        Country nulCountry = emptyCountry();

        List<Inventor> inventors = patent.getInventors();
        List<Applicant> applicants = patent.getApplicants();
        List<Classification> classifications = patent.getClassifications();
        List<Classification> cpcClassifications = patent.getCpcClassifications();
        List<Priority> priorities = patent.getPriorities();
        for (int i = 0; i < columns.size(); i++) {
            String[] parts = columns.get(i).split(";");
            for (int j = 0; j < parts.length; j++) {
                String contentString = parts[j].trim();

                switch (i) {
                    case 0:
                        patent.setTitleSelect(contentString);
                        break;
                    case 1:
                        patent.setPublicationNumber(contentString);
                        break;
                    case 2:
                        try {
                            if (!contentString.isEmpty()) {
                                patent.setPublicationDate(sdf.parse(contentString));
                            } else {
                                patent.setPublicationDate(null);
                            }
                        } catch (ParseException ex) {
                            LOG.log(Level.SEVERE, null, ex);
                        }
                        break;
                    case 3:
                        ParsedParty invParty = parseCsvParty(contentString, nulCountry);
                        if (invParty != null) {
                            Inventor inventor = new Inventor();
                            inventor.setName(invParty.name());
                            inventor.setCountry(invParty.country());
                            inventor.setHistory(invParty.history());
                            inventors.add(inventor);
                        }
                        break;
                    case 4:
                        ParsedParty appParty = parseCsvParty(contentString, nulCountry);
                        if (appParty != null) {
                            Applicant applicant = new Applicant();
                            applicant.setName(appParty.name());
                            applicant.setCountry(appParty.country());
                            applicant.setHistory(appParty.history());
                            applicants.add(applicant);
                        }
                        break;
                    case 5:
                        if (!contentString.isEmpty()) {
                            Classification classification = new Classification();
                            classification.setValue(contentString);
                            classification.setType(ClassificationType.IC);
                            classifications.add(classification);
                        }
                        break;
                    case 6:
                        //"Cooperative Patent Classification: ";
                        if (!contentString.isEmpty()) {
                            Classification cpcClassification = new Classification();
                            cpcClassification.setValue(contentString);
                            cpcClassification.setType(ClassificationType.IC);
                            cpcClassifications.add(cpcClassification);
                        }
                        break;
                    case 7:
                        patent.setApplicationNumber(contentString);
                        if (contentString.length() >= 2) {
                            patent.setApplicationCountry(countryRepository.getCountryByAcronym(contentString.substring(0, 2).toUpperCase()));
                        }
                        break;
                    case 8:
                        try {
                            if (!contentString.isEmpty()) {
                                patent.setApplicationDate(sdf2.parse(contentString));
                            } else {
                                patent.setApplicationDate(null);
                            }
                        } catch (ParseException ex) {
                            LOG.log(Level.SEVERE, null, ex);
                        }
                        break;
                    case 9:
                        if (!contentString.isEmpty()) {
                            Priority priority = new Priority();
                            int spaceIdx = contentString.indexOf(' ');
                            String codePart = spaceIdx >= 0 ? contentString.substring(0, spaceIdx).trim() : contentString;
                            String datePart = spaceIdx >= 0 ? contentString.substring(spaceIdx + 1).trim() : "";
                            if (codePart.length() >= 2) {
                                priority.setCountry(countryRepository.getCountryByAcronym(codePart.substring(0, 2)));
                                priority.setValue(codePart.substring(2).trim());
                            } else if (!codePart.isEmpty()) {
                                priority.setValue(codePart);
                            }
                            if (!datePart.isEmpty()) {
                                try {
                                    priority.setDate(sdf2.parse(datePart));
                                } catch (ParseException ex) {
                                    LOG.log(Level.SEVERE, null, ex);
                                }
                            }
                            if (priority.getCountry() != null
                                    || (priority.getValue() != null && !priority.getValue().isEmpty())
                                    || priority.getDate() != null) {
                                priorities.add(priority);
                            }
                        }
                        break;
                }
            }
        }
        patent.setApplicants(applicants);
        patent.setClassifications(classifications);
        patent.setCpcClassifications(cpcClassifications);
        if (!classifications.isEmpty()) {
            patent.setMainClassification(classifications.get(0));
        }
        if (!cpcClassifications.isEmpty()) {
            patent.setMainCPCClassification(cpcClassifications.get(0));
        }
        patent.setPriorities(priorities);
        patent.setInventors(inventors);
    }

    @Override
    public String provider() {
        return "ESPACENET";
    }
}
