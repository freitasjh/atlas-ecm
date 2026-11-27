package br.com.fusionlf.ecm.document.web.internal.dto;

import jakarta.validation.constraints.Size;

public class DocumentLockCheckoutDTO {

    @Size(max = 1000)
    private String comment;

    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }
}
