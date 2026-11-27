package br.com.fusionlf.ecm.document.web.internal.dto;

import jakarta.validation.constraints.Size;

public class DocumentLockForceUnlockDTO {

    @Size(max = 255)
    private String reason;

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
