package br.com.fusionlf.ecm.document.web.internal.dto;

import br.com.fusionlf.ecm.document.api.domain.DocumentStatus;
import jakarta.validation.constraints.NotNull;

public class StatusPatchDTO {

    @NotNull(message = "to is required")
    private DocumentStatus to;

    public StatusPatchDTO() {
    }

    public DocumentStatus getTo() {
        return to;
    }

    public void setTo(DocumentStatus to) {
        this.to = to;
    }
}
