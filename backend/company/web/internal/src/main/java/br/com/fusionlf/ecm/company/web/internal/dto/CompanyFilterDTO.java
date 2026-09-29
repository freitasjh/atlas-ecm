package br.com.fusionlf.ecm.company.web.internal.dto;

import br.com.fusionlf.ecm.company.api.domain.CompanyStatus;
import br.com.fusionlf.ecm.company.api.domain.CompanyType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.io.Serial;
import java.io.Serializable;

public class CompanyFilterDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Size(max = 255, message = "name max 255")
    private String name;

    @Size(max = 18, message = "document max 18")
    private String document;

    @Size(max = 64, message = "slug max 64")
    private String slug;

    private CompanyStatus status;

    private CompanyType type;

    @Size(max = 128, message = "city max 128")
    private String city;

    @Size(max = 64, message = "state max 64")
    private String state;

    private boolean includeInternal = false;

    @Min(value = 0, message = "page min 0")
    private Integer page = 0;

    @Min(value = 1, message = "size min 1")
    private Integer size = 20;

    private String sort = "createdAt,desc";

    public CompanyFilterDTO() {
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDocument() {
        return document;
    }

    public void setDocument(String document) {
        this.document = document;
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

    /**
     * Opt-in to include the internal platform company (slug atlas-platform).
     * Default false. Also accepted as ?includeInternal query param.
     */
    public boolean isIncludeInternal() {
        return includeInternal;
    }

    public void setIncludeInternal(boolean includeInternal) {
        this.includeInternal = includeInternal;
    }

    public Integer getPage() {
        return page;
    }

    public void setPage(Integer page) {
        this.page = page;
    }

    public Integer getSize() {
        return size;
    }

    public void setSize(Integer size) {
        this.size = size;
    }

    public String getSort() {
        return sort;
    }

    public void setSort(String sort) {
        this.sort = sort;
    }
}
