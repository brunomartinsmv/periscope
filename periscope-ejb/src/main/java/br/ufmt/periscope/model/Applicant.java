package br.ufmt.periscope.model;

import java.io.Serializable;
import java.util.Comparator;
import java.util.Objects;

import dev.morphia.annotations.Embedded;
import dev.morphia.annotations.Transient;

@Embedded
public class Applicant implements Serializable, Comparable<Applicant> {

    private static final long serialVersionUID = 8189474165213004815L;
    private static final Comparator<String> NULL_SAFE_STR = Comparator.nullsFirst(Comparator.naturalOrder());
    private String name;
    private String acronym;
    private History history;
    private Country country;
    private State state;
    private ApplicantType type;
    private Boolean harmonized = false;
    @Transient
    private Integer documentCount = 0;

    public Applicant() {
        country = new Country();
        state = new State();
        type = new ApplicantType();
        history = new History();
    }

    public Applicant(String name) {
        this.name = name;
        this.history = new History();
        this.history.setName(name);
    }

    public String getName() {
        if (name != null) {
            name = name.toUpperCase();
        }
        return name;
    }

    public void setName(String name) {
        if (name != null) {
            name = name.toUpperCase();
        }
        this.name = name;
    }

    public String getAcronym() {
        return acronym;
    }

    public void setAcronym(String acronym) {
        this.acronym = acronym;
    }

    public History getHistory() {
        return history;
    }

    public void setHistory(History history) {
        this.history = history;
    }

    public State getState() {
        return state;
    }

    public void setState(State state) {
        this.state = state;
    }

    public Country getCountry() {
        return country;
    }

    public void setCountry(Country country) {
        this.country = country;
    }

    public Boolean getHarmonized() {
        return harmonized;
    }

    public void setHarmonized(Boolean harmonized) {
        this.harmonized = harmonized;
    }

    public ApplicantType getType() {
        return type;
    }

    public void setType(ApplicantType type) {
        this.type = type;
    }

    public Integer getDocumentCount() {
        return documentCount;
    }

    public void setDocumentCount(Integer documentCount) {
        this.documentCount = documentCount;
    }

    @Override
    public String toString() {
        return name;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Applicant other)) {
            return false;
        }
        String thisCountryAcronym = this.country != null ? this.country.getAcronym() : null;
        String otherCountryAcronym = other.country != null ? other.country.getAcronym() : null;
        return Objects.equals(this.getName(), other.getName())
                && Objects.equals(thisCountryAcronym, otherCountryAcronym);
    }

    @Override
    public int hashCode() {
        String countryAcronym = this.country != null ? this.country.getAcronym() : null;
        return Objects.hash(this.getName(), countryAcronym);
    }

    @Override
    public int compareTo(Applicant o) {
        if (o == null) {
            return 1;
        }
        int ret = NULL_SAFE_STR.compare(this.getName(), o.getName());
        if (ret != 0) {
            return ret;
        }
        ret = Comparator.nullsFirst(Country::compareTo).compare(this.country, o.country);
        if (ret != 0) {
            return ret;
        }
        return NULL_SAFE_STR.compare(this.acronym, o.acronym);
    }
}
