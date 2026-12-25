package br.ufmt.periscope.model;

import dev.morphia.annotations.Embedded;
import java.io.Serializable;
import java.util.Comparator;
import java.util.Objects;

@Embedded
public class Inventor implements Serializable, Comparable<Inventor> {

    private static final Comparator<String> NULL_SAFE_STR = Comparator.nullsFirst(Comparator.naturalOrder());
    private String name;
    private String acronym;
    private History history;
    private Country country;
    private State state;
    private Boolean harmonized = false;

    private Integer documentCount = 0;

    public Inventor() {
        country = new Country();
        state = new State();
        history = new History();
    }

    public Inventor(String name) {
        this.name = name;
        this.history = new History();
        this.history.setName(name);
    }

    public State getState() {
        return state;
    }

    public void setState(State state) {
        this.state = state;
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

    public History getHistory() {
        return history;
    }

    public void setHistory(History history) {
        this.history = history;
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

    public Integer getDocumentCount() {
        return documentCount;
    }

    public void setDocumentCount(Integer documentCount) {
        this.documentCount = documentCount;
    }

    public String getAcronym() {
        return acronym;
    }

    public void setAcronym(String acronym) {
        this.acronym = acronym;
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
        if (!(o instanceof Inventor other)) {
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
    public int compareTo(Inventor o) {
        if (o == null) {
            return 1;
        }
        int ret = NULL_SAFE_STR.compare(this.getName(), o.getName());
        if (ret != 0) {
            return ret;
        }
        String thisCountryAcronym = this.country != null ? this.country.getAcronym() : null;
        String otherCountryAcronym = o.country != null ? o.country.getAcronym() : null;
        return NULL_SAFE_STR.compare(thisCountryAcronym, otherCountryAcronym);
    }

}
