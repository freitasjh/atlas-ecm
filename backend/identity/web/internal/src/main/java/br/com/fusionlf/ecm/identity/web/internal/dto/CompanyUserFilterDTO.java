package br.com.fusionlf.ecm.identity.web.internal.dto;

import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.io.Serial;
import java.io.Serializable;
import java.util.UUID;

public class CompanyUserFilterDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private UUID companyId;

    @Size(max = 255, message = "search max 255")
    private String search;

    private CompanyUserStatus status;

    @Positive(message = "size min 1")
    private Integer size;

    @PositiveOrZero(message = "page min 0")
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
