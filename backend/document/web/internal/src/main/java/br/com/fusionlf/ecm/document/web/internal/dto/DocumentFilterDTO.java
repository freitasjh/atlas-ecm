package br.com.fusionlf.ecm.document.web.internal.dto;

import br.com.fusionlf.ecm.document.api.domain.DocumentStatus;

import java.util.UUID;

public class DocumentFilterDTO {

    private String q;
    private DocumentStatus status;
    private UUID documentTypeId;

    public DocumentFilterDTO() {
    }

    public String getQ() {
        return q;
    }

    public void setQ(String q) {
        this.q = q;
    }

    public DocumentStatus getStatus() {
        return status;
    }

    public void setStatus(DocumentStatus status) {
        this.status = status;
    }

    public UUID getDocumentTypeId() {
        return documentTypeId;
    }

    public void setDocumentTypeId(UUID documentTypeId) {
        this.documentTypeId = documentTypeId;
    }
}
