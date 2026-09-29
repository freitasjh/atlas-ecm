package br.com.fusionlf.ecm.organization.web.internal.dto;

import jakarta.validation.constraints.NotNull;

import java.io.Serial;
import java.io.Serializable;
import java.util.UUID;

public class MemberSaveDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotNull(message = "companyUserId is required")
    private UUID companyUserId;

    public MemberSaveDTO() {
    }

    public UUID getCompanyUserId() {
        return companyUserId;
    }

    public void setCompanyUserId(UUID companyUserId) {
        this.companyUserId = companyUserId;
    }
}
