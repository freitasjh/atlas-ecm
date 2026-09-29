package br.com.fusionlf.ecm.identity.web.internal.dto;

import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import java.io.Serial;
import java.io.Serializable;

public class UserFilterDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String search;

    private UserStatus status;

    @Positive(message = "size min 1")
    private Integer size;

    @PositiveOrZero(message = "page min 0")
    private Integer page;

    public UserFilterDTO() {
    }

    public String getSearch() {
        return search;
    }

    public void setSearch(String search) {
        this.search = search;
    }

    public UserStatus getStatus() {
        return status;
    }

    public void setStatus(UserStatus status) {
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
