package br.com.fusionlf.ecm.identity.web.internal.dto;

import jakarta.validation.constraints.Size;

import java.io.Serial;
import java.io.Serializable;

public class BlockDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Size(max = 500, message = "reason max 500")
    private String reason;

    public BlockDTO() {
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
