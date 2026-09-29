package br.com.fusionlf.ecm.metadata.web.internal.dto;

import br.com.fusionlf.ecm.metadata.api.domain.DocumentTypeStatus;
import jakarta.validation.constraints.NotNull;

import java.io.Serial;
import java.io.Serializable;

public class DocumentTypeStatusDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotNull(message = "status is required")
    private DocumentTypeStatus status;

    public DocumentTypeStatusDTO() {
    }

    public DocumentTypeStatus getStatus() {
        return status;
    }

    public void setStatus(DocumentTypeStatus status) {
        this.status = status;
    }
}
