package br.com.fusionlf.ecm.organization.web.internal.dto;

import br.com.fusionlf.ecm.organization.api.domain.GroupStatus;
import br.com.fusionlf.ecm.organization.api.domain.GroupType;

import java.io.Serial;
import java.io.Serializable;

public class GroupFilterDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String q;
    private GroupStatus status;
    private GroupType type;

    public GroupFilterDTO() {
    }

    public String getQ() {
        return q;
    }

    public void setQ(String q) {
        this.q = q;
    }

    public GroupStatus getStatus() {
        return status;
    }

    public void setStatus(GroupStatus status) {
        this.status = status;
    }

    public GroupType getType() {
        return type;
    }

    public void setType(GroupType type) {
        this.type = type;
    }
}
