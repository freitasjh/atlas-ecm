package br.com.fusionlf.ecm.identity.web.internal.dto;

import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import jakarta.validation.constraints.Max;

import java.io.Serial;
import java.io.Serializable;
import java.util.UUID;

public class CompanyUserFilterDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private UUID companyId;

    private String search;

    private CompanyUserStatus status;

    @Max(value = 100, message = "size max 100")
    private Integer size;

    private Integer page;

    public CompanyUserFilterDTO() {
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public void setCompanyId(UUID companyId) {
        this.companyId = companyId;
    }

    public String getSearch() {
        return search;
    }

    public void setSearch(String search) {
        this.search = search;
    }

    public CompanyUserStatus getStatus() {
        return status;
    }

    public void setStatus(CompanyUserStatus status) {
        this.status = status;
    }

    public Integer getSize() {
        return size;
    }

    public void setSize(Integer size) {
        this.size = size;
    }

    public Integer getPage() {
        return page;
    }

    public void setPage(Integer page) {
        this.page = page;
    }
}
