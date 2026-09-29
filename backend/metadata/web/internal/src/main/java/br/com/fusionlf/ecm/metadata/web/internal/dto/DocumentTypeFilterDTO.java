package br.com.fusionlf.ecm.metadata.web.internal.dto;

import java.io.Serial;
import java.io.Serializable;

public class DocumentTypeFilterDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String q;
    private String status;

    public DocumentTypeFilterDTO() {
    }

    public String getQ() {
        return q;
    }

    public void setQ(String q) {
        this.q = q;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
