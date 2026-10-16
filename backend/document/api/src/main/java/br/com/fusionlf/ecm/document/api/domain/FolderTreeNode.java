package br.com.fusionlf.ecm.document.api.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class FolderTreeNode {

    private UUID id;
    private UUID parentId;
    private String name;
    private int depth;
    private String effectivePermission;
    /** ADR-025 — walk-up personal-area flag; resolved by the service from the ancestor chain. */
    private boolean personal;
    /**
     * ADR-025 / G8 — the label to show. {@code null} means "use {@link #name}"; the personal folder
     * carries the fixed {@link Folder#PERSONAL_DISPLAY_NAME} instead of its physical name.
     */
    private String displayName;
    private List<FolderTreeNode> children = new ArrayList<>();

    public FolderTreeNode() {
    }

    public FolderTreeNode(UUID id, UUID parentId, String name, int depth) {
        this.id = id;
        this.parentId = parentId;
        this.name = name;
        this.depth = depth;
    }

    public FolderTreeNode(UUID id, UUID parentId, String name, int depth, String effectivePermission) {
        this.id = id;
        this.parentId = parentId;
        this.name = name;
        this.depth = depth;
        this.effectivePermission = effectivePermission;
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

    public List<FolderTreeNode> getChildren() {
        return children;
    }

    public void setChildren(List<FolderTreeNode> children) {
        this.children = children;
    }
}
