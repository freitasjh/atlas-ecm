package br.com.fusionlf.ecm.document.web.internal.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.UUID;

public class DocumentSummaryDTO {

    private UUID id;
    private String title;
    private String status;
    private UUID currentVersionId;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String effectivePermission;

    public DocumentSummaryDTO() {
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public UUID getCurrentVersionId() {
        return currentVersionId;
    }

    public void setCurrentVersionId(UUID currentVersionId) {
        this.currentVersionId = currentVersionId;
    }

    public String getEffectivePermission() {
        return effectivePermission;
    }

    public void setEffectivePermission(String effectivePermission) {
        this.effectivePermission = effectivePermission;
    }
}
