package br.ufmt.periscope.model;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.bson.types.ObjectId;

import dev.morphia.annotations.Entity;
import dev.morphia.annotations.Id;
import dev.morphia.annotations.Reference;

@Entity
public class User implements Serializable {

    @Id
    private ObjectId id;
    private String username;
    private String password;
    private String firstname;
    private String lastname;
    private String email;
    private UserLevel userLevel;
    private Boolean mustChangePassword = false;
    private Long tokenVersion = 0L;
    /**
     * Lazy on purpose: this is the inverse of {@code Project.owner}/{@code Project.observers},
     * so eager resolution would make Morphia loop between user and project documents.
     */
    @Reference(lazy = true)
    private List<Project> projects = new ArrayList<Project>();

    public ObjectId getId() {
        return id;
    }

    public void setId(ObjectId id) {
        this.id = id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getFirstname() {
        return firstname;
    }

    public void setFirstname(String firstname) {
        this.firstname = firstname;
    }

    public String getLastname() {
        return lastname;
    }

    public void setLastname(String lastname) {
        this.lastname = lastname;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public UserLevel getUserLevel() {
        return userLevel;
    }

    public void setUserLevel(UserLevel userLevel) {
        this.userLevel = userLevel;
    }

    public Boolean getMustChangePassword() {
        return mustChangePassword;
    }

    public void setMustChangePassword(Boolean mustChangePassword) {
        this.mustChangePassword = mustChangePassword;
    }

    public long getTokenVersion() {
        return tokenVersion != null ? tokenVersion : 0L;
    }

    public void setTokenVersion(Long tokenVersion) {
        this.tokenVersion = tokenVersion != null ? tokenVersion : 0L;
    }

    public List<Project> getProjects() {
        return projects;
    }

    public void setProjects(List<Project> projects) {
        this.projects = projects;
    }

    @Override
    public String toString() {
        return this.firstname + " " + this.lastname;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof User o)) {
            return false;
        }
        return this.id != null && this.id.equals(o.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(this.id);
    }
}
