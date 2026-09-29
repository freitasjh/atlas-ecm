package br.com.fusionlf.ecm.document.web.internal.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public class FolderMoveDTO {

    @NotNull(message = "destinationParentId must not be null")
    private UUID destinationParentId;

    public FolderMoveDTO() {
    }

    public UUID getDestinationParentId() {
        return destinationParentId;
    }

    public void setDestinationParentId(UUID destinationParentId) {
        this.destinationParentId = destinationParentId;
    }
}
