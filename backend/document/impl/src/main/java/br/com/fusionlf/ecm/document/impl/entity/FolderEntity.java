package br.com.fusionlf.ecm.document.impl.entity;

import br.com.fusionlf.atlas.ecm.impl.entity.BaseEntity;
import br.com.fusionlf.ecm.document.api.domain.FolderCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.io.Serial;
import java.util.UUID;

@Entity
@Table(name = "folders")
public class FolderEntity extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "parent_id")
    private UUID parentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "code", nullable = false, length = 32)
    private FolderCode code;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "path", nullable = false, columnDefinition = "TEXT")
    private String path;

    @Column(name = "depth", nullable = false)
    private int depth;

    @Column(name = "created_by")
    private UUID createdBy;

    /**
     * Owner of the personal area ({@code company_user.id}). {@code null} means a corporate folder —
     * the root included — and is never an invalid state. By D-B this column is also the whole
     * "non-shareable" attribute: there is no {@code shareable} column to diverge from it.
     */
    @Column(name = "owner_company_user_id")
    private UUID ownerCompanyUserId;

    @Column(name = "inherit_permissions", nullable = false)
    private boolean inheritPermissions = true;

    public FolderEntity() {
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

    public boolean isInheritPermissions() {
        return inheritPermissions;
    }

    public void setInheritPermissions(boolean inheritPermissions) {
        this.inheritPermissions = inheritPermissions;
    }
}
