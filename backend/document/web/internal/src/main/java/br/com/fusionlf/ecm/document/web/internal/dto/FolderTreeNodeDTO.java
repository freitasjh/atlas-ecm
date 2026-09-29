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

    public List<FolderTreeNodeDTO> getChildren() {
        return children;
    }

    public void setChildren(List<FolderTreeNodeDTO> children) {
        this.children = children;
    }
}
