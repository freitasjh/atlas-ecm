package br.com.fusionlf.ecm.document.api.domain;

import java.util.UUID;

public class DocumentFilter {

    private String q;
    private DocumentStatus status;
    private UUID documentTypeId;

    public DocumentFilter() {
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
