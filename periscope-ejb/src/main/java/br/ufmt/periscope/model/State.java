package br.ufmt.periscope.model;

import dev.morphia.annotations.Embedded;
import java.io.Serializable;
import java.util.Comparator;

@Embedded
public class State implements Serializable, Comparable<State> {

    private static final Comparator<String> NULL_SAFE_STR = Comparator.nullsFirst(Comparator.naturalOrder());

    private String name;
    private String acronym;
    private String region;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getAcronym() {
        return acronym;
    }

    public void setAcronym(String acronym) {
        this.acronym = acronym;
    }

    public String getRegion() {
        return region;
    }

    public void setRegion(String region) {
        this.region = region;
    }

    @Override
    public int compareTo(State o) {
        if (o == null) {
            return 1;
        }
        int ret = NULL_SAFE_STR.compare(this.name, o.name);
        if (ret != 0) {
            return ret;
        }
        return NULL_SAFE_STR.compare(this.acronym, o.acronym);
    }

}
