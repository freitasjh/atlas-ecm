package br.com.fusionlf.ecm.metadata.web.internal.dto;

import java.io.Serial;
import java.io.Serializable;
import java.util.UUID;

public class SetParentDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private UUID parentTypeId;

    public SetParentDTO() {
    }

    public UUID getParentTypeId() {
        return parentTypeId;
    }

    public void setParentTypeId(UUID parentTypeId) {
        this.parentTypeId = parentTypeId;
    }
}