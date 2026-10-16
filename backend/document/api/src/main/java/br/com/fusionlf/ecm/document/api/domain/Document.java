package br.com.fusionlf.ecm.document.api.domain;

import br.com.fusionlf.ecm.commons.api.domain.BaseDomain;

import java.io.Serial;
import java.time.LocalDateTime;
import java.util.UUID;

public class Document extends BaseDomain {

    @Serial
    private static final long serialVersionUID = 1L;

    private UUID companyId;
    private UUID documentTypeId;
    private UUID parentFolderId;
    private String title;
    private String description;
    private DocumentStatus status;
    private UUID currentVersionId;
    private Integer currentVersionNumber;
    private LocalDateTime deletedAt;
    private UUID createdBy;
    private LocalDateTime updatedAt;
    private String effectivePermission;
    /**
     * ADR-025 — walk-up personal-area flag (SPEC §12.1): {@code true} when the document's folder
     * chain reaches a personal folder. Resolved by the service, so the UI hides "Permissões" for a
     * document inside "Meus Documentos" as well.
     */
    private boolean personal;
    /** ADR-025 — explicit management signal; never inferred by the UI from an absent field. */
    private boolean canManage;

    public Document() {
    }

    public void transitionTo(DocumentStatus to) {
        DocumentStatus.checkTransition(this.status, to);
        this.status = to;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public void setCompanyId(UUID companyId) {
        this.companyId = companyId;
    }

    public UUID getDocumentTypeId() {
        return documentTypeId;
    }

    public void setDocumentTypeId(UUID documentTypeId) {
        this.documentTypeId = documentTypeId;
    }

    public UUID getParentFolderId() {
        return parentFolderId;
    }

    public void setParentFolderId(UUID parentFolderId) {
        this.parentFolderId = parentFolderId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public DocumentStatus getStatus() {
        return status;
    }

    public void setStatus(DocumentStatus status) {
        this.status = status;
    }

    public UUID getCurrentVersionId() {
        return currentVersionId;
    }

    public void setCurrentVersionId(UUID currentVersionId) {
        this.currentVersionId = currentVersionId;
    }

    public Integer getCurrentVersionNumber() {
        return currentVersionNumber;
    }

    public void setCurrentVersionNumber(Integer currentVersionNumber) {
        this.currentVersionNumber = currentVersionNumber;
    }

    public LocalDateTime getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(LocalDateTime deletedAt) {
        this.deletedAt = deletedAt;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(UUID createdBy) {
        this.createdBy = createdBy;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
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
