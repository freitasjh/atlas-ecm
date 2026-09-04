package br.com.fusionlf.ecm.company.web.internal.dto;

import br.com.fusionlf.ecm.company.api.domain.CompanyStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.io.Serial;
import java.io.Serializable;

public class StatusPatchDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotNull(message = "status is required")
    private CompanyStatus status;

    @Size(max = 500, message = "reason max 500")
    private String reason;

    public StatusPatchDTO() {
    }

    public CompanyStatus getStatus() {
        return status;
    }

    public void setStatus(CompanyStatus status) {
        this.status = status;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
