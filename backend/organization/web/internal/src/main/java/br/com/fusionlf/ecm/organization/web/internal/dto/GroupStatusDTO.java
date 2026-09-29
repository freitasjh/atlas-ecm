package br.com.fusionlf.ecm.organization.web.internal.dto;

import br.com.fusionlf.ecm.organization.api.domain.GroupStatus;
import jakarta.validation.constraints.NotNull;

import java.io.Serial;
import java.io.Serializable;

public class GroupStatusDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotNull(message = "status is required")
    private GroupStatus status;

    public GroupStatusDTO() {
    }

    public GroupStatus getStatus() {
        return status;
    }

    public void setStatus(GroupStatus status) {
        this.status = status;
    }
}
