package br.com.fusionlf.ecm.company.api.domain;

import java.io.Serial;
import java.io.Serializable;

public class CompanyFilter implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String name;
    private String slug;
    private CompanyStatus status;
    private CompanyType type;
    private String city;
    private String state;
    private String document;
    private boolean includeInternal = false;

    public CompanyFilter() {
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getSlug() {
        return slug;
    }

    public void setSlug(String slug) {
        this.slug = slug;
    }

    public CompanyStatus getStatus() {
        return status;
    }

    public void setStatus(CompanyStatus status) {
        this.status = status;
    }

    public CompanyType getType() {
        return type;
    }

    public void setType(CompanyType type) {
        this.type = type;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getState() {
        return state;
    }

    public void setState(String state) {
        this.state = state;
    }

    public String getDocument() {
        return document;
    }

    public void setDocument(String document) {
        this.document = document;
    }

    /**
     * When false (default), the internal platform company (slug atlas-platform)
     * is excluded from results. Opt-in via ?includeInternal=true.
     */
    public boolean isIncludeInternal() {
        return includeInternal;
    }

    public void setIncludeInternal(boolean includeInternal) {
        this.includeInternal = includeInternal;
    }
}
