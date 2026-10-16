package br.com.fusionlf.ecm.document.web.internal.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class FolderTreeNodeDTO {

    private UUID id;
    private UUID parentId;
    private String name;
    private int depth;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String effectivePermission;
    /** ADR-025 — walk-up personal-area flag. */
    private boolean personal;
    /** ADR-025 / G8 — label to show; {@code name} unless the node is the personal folder. */
    private String displayName;
    /** ADR-025 — explicit management signal. */
    private boolean canManage;
    private List<FolderTreeNodeDTO> children = new ArrayList<>();

    public FolderTreeNodeDTO() {
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getParentId() {
        return parentId;
    }

    public void setParentId(UUID parentId) {
        this.parentId = parentId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public int getDepth() {
        return depth;
    }

    public void setDepth(int depth) {
        this.depth = depth;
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

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public boolean isCanManage() {
        return canManage;
    }

    public void setCanManage(boolean canManage) {
        this.canManage = canManage;
    }

    public List<FolderTreeNodeDTO> getChildren() {
        return children;
    }

    public void setChildren(List<FolderTreeNodeDTO> children) {
        this.children = children;
    }
}
