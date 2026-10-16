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
    /** ADR-025 — walk-up personal-area flag: true for a document inside "Meus Documentos". */
    private boolean personal;
    /** ADR-025 — explicit management signal; never inferred from an absent field. */
    private boolean canManage;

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

    public boolean isPersonal() {
        return personal;
    }

    public void setPersonal(boolean personal) {
        this.personal = personal;
    }

    public boolean isCanManage() {
        return canManage;
    }

    public void setCanManage(boolean canManage) {
        this.canManage = canManage;
    }
}
