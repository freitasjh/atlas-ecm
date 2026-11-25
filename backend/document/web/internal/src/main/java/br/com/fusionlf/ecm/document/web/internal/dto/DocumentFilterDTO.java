package br.com.fusionlf.ecm.document.web.internal.dto;

import br.com.fusionlf.ecm.document.api.domain.DocumentStatus;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public class DocumentFilterDTO {

    private String q;
    private DocumentStatus status;
    private UUID documentTypeId;
    private String metadataField;
    private String metadataValue;

    public DocumentFilterDTO() {
    }

    public String getQ() {
        return q;
    }

    public void setQ(String q) {
        this.q = q;
    }

    public DocumentStatus getStatus() {
        return status;
    }

    public void setStatus(DocumentStatus status) {
        this.status = status;
    }

    public UUID getDocumentTypeId() {
        return documentTypeId;
    }

    public void setDocumentTypeId(UUID documentTypeId) {
        this.documentTypeId = documentTypeId;
    }

    @Pattern(regexp = "^[A-Z0-9_]{2,80}$", message = "metadataField format invalid")
    public String getMetadataField() {
        return metadataField;
    }

    public void setMetadataField(String metadataField) {
        this.metadataField = metadataField;
    }

    @Size(max = 512, message = "metadataValue max 512")
    public String getMetadataValue() {
        return metadataValue;
    }

    public void setMetadataValue(String metadataValue) {
        this.metadataValue = metadataValue;
    }

    @AssertTrue(message = "metadata pair must be complete")
    public boolean isMetadataPairComplete() {
        return (metadataField == null && metadataValue == null)
                || (metadataField != null && metadataValue != null);
    }

    @AssertTrue(message = "metadata pair requires documentTypeId")
    public boolean isMetadataPairHasDocumentTypeId() {
        return (metadataField == null && metadataValue == null) || documentTypeId != null;
    }
}
