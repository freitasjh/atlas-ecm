package br.com.fusionlf.ecm.metadata.web.internal.dto;

import jakarta.validation.constraints.Size;

import java.io.Serial;
import java.io.Serializable;

public class DocumentTypeUpdateDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Size(min = 2, max = 120, message = "name size 2..120")
    private String name;

    @Size(max = 500, message = "description max 500")
    private String description;

    private String status;

    public DocumentTypeUpdateDTO() {
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
