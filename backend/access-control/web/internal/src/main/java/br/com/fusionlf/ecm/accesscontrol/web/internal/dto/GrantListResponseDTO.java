package br.com.fusionlf.ecm.accesscontrol.web.internal.dto;

import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;

import java.util.List;
import java.util.UUID;

public class GrantListResponseDTO {

    private ResourceType resourceType;
    private UUID resourceId;
    private boolean inheritPermissions;
    private List<GrantViewDTO> grants;
    private List<AclWarningDTO> warnings;

    public GrantListResponseDTO() {
    }

    public ResourceType getResourceType() {
        return resourceType;
    }

    public void setResourceType(ResourceType resourceType) {
        this.resourceType = resourceType;
    }

    public UUID getResourceId() {
        return resourceId;
    }

    public void setResourceId(UUID resourceId) {
        this.resourceId = resourceId;
    }

    public boolean isInheritPermissions() {
        return inheritPermissions;
    }

    public void setInheritPermissions(boolean inheritPermissions) {
        this.inheritPermissions = inheritPermissions;
    }

    public List<GrantViewDTO> getGrants() {
        return grants;
    }

    public void setGrants(List<GrantViewDTO> grants) {
        this.grants = grants;
    }

    public List<AclWarningDTO> getWarnings() {
        return warnings;
    }

    public void setWarnings(List<AclWarningDTO> warnings) {
        this.warnings = warnings;
    }
}
