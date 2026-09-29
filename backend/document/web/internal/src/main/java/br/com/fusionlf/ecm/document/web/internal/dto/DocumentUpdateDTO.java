package br.com.fusionlf.ecm.document.web.internal.dto;

import jakarta.validation.constraints.Size;

import java.util.UUID;

public class DocumentUpdateDTO {

    @Size(min = 2, max = 200, message = "title must be between 2 and 200 characters")
    private String title;

    @Size(max = 1000, message = "description must be at most 1000 characters")
    private String description;

    private UUID documentTypeId;

    private UUID parentFolderId;

    public DocumentUpdateDTO() {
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
}
