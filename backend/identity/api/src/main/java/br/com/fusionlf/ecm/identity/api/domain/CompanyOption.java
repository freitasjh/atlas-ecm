package br.com.fusionlf.ecm.identity.api.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public class CompanyOption implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private UUID id;
    private CompanyUserStatus status;
    private String tradeName;
    private String slug;

    public CompanyOption() {
    }

    public CompanyOption(UUID id, CompanyUserStatus status, String tradeName, String slug) {
        this.id = id;
        this.status = status;
        this.tradeName = tradeName;
        this.slug = slug;
    }

    public static CompanyOption of(UUID id, CompanyUserStatus status) {
        return new CompanyOption(id, status, null, null);
    }

    public static CompanyOption of(UUID id, CompanyUserStatus status, String tradeName, String slug) {
        return new CompanyOption(id, status, tradeName, slug);
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public CompanyUserStatus getStatus() {
        return status;
    }

    public void setStatus(CompanyUserStatus status) {
        this.status = status;
    }

    public String getTradeName() {
        return tradeName;
    }

    public void setTradeName(String tradeName) {
        this.tradeName = tradeName;
    }

    public String getSlug() {
        return slug;
    }

    public void setSlug(String slug) {
        this.slug = slug;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof CompanyOption other)) {
            return false;
        }
        return Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }
}
