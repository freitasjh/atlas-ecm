package br.com.fusionlf.ecm.metadata.api.domain;

import java.io.Serial;
import java.io.Serializable;

public class DocumentTypeFilter implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String q;
    private DocumentTypeStatus status;

    public DocumentTypeFilter() {
    }

    public String getQ() {
        return q;
    }

    public void setQ(String q) {
        this.q = q;
    }

    public DocumentTypeStatus getStatus() {
        return status;
    }

    public void setStatus(DocumentTypeStatus status) {
        this.status = status;
    }
}
