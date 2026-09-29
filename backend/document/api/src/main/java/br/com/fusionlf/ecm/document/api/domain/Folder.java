package br.com.fusionlf.ecm.document.api.domain;

import br.com.fusionlf.ecm.commons.api.domain.BaseDomain;

import java.io.Serial;
import java.time.LocalDateTime;
import java.util.UUID;

public class Folder extends BaseDomain {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final int MAX_DEPTH = 20;
    public static final int TREE_CAP = 2000;

    private UUID companyId;
    private UUID parentId;
    private FolderCode code;
    private String name;
    private String path;
    private int depth;
    private UUID createdBy;
    private UUID ownerCompanyUserId;
    private LocalDateTime updatedAt;
    private String effectivePermission;

    public Folder() {
    }

    public boolean isRoot() {
        return code == FolderCode.ROOT;
    }

    /**
     * D-B: the "non-shareable" attribute is this derived predicate, not a stored column.
     *
     * <p>{@code null} owner is a corporate folder (and the root) — a valid state, never a broken
     * personal area. A {@code shareable} field would be a second source of truth for a fact this
     * column already states, and the two diverge on the first manual {@code UPDATE}, seed or dump
     * restore.</p>
     */
    public boolean isPersonalFolder() {
        return ownerCompanyUserId != null;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public void setCompanyId(UUID companyId) {
        this.companyId = companyId;
    }

    public UUID getParentId() {
        return parentId;
    }

    public void setParentId(UUID parentId) {
        this.parentId = parentId;
    }

    public FolderCode getCode() {
        return code;
    }

    public void setCode(FolderCode code) {
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public int getDepth() {
        return depth;
    }

    public void setDepth(int depth) {
        this.depth = depth;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(UUID createdBy) {
        this.createdBy = createdBy;
    }

    public UUID getOwnerCompanyUserId() {
        return ownerCompanyUserId;
    }

    public void setOwnerCompanyUserId(UUID ownerCompanyUserId) {
        this.ownerCompanyUserId = ownerCompanyUserId;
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
}
