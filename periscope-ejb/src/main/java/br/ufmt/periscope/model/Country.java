package br.ufmt.periscope.model;

import dev.morphia.annotations.Entity;
import dev.morphia.annotations.Id;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.bson.types.ObjectId;

@Entity
public class Country implements Serializable, Comparable<Country> {

    private static final long serialVersionUID = 1L;

    @Id
    private ObjectId id;
    private String acronym;
    private String name;
    private List<State> states = new ArrayList<State>();

    public Country() {
    }

    public ObjectId getId() {
        return id;
    }

    public void setId(ObjectId id) {
        this.id = id;
    }

    public String getAcronym() {
        if (acronym != null) {
            acronym = acronym.toUpperCase();
        }
        return acronym;
    }

    public void setAcronym(String acronym) {
        this.acronym = acronym;
    }

    public String getName() {
        if (name != null) {
            name = name.toUpperCase();
        }
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public List<State> getStates() {
        return states;
    }

    public void setStates(List<State> states) {
        this.states = states;
    }

    private static final Comparator<String> NULL_SAFE_STR = Comparator.nullsFirst(Comparator.naturalOrder());

    @Override
    public int compareTo(Country o) {
        if (o == null) {
            return 1;
        }
        int ret = NULL_SAFE_STR.compare(this.getName(), o.getName());
        if (ret != 0) {
            return ret;
        }
        return NULL_SAFE_STR.compare(this.getAcronym(), o.getAcronym());
    }

}
