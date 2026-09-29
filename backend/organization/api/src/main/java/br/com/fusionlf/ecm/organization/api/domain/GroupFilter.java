package br.com.fusionlf.ecm.organization.api.domain;

public class GroupFilter {

    private String q;
    private GroupStatus status;
    private GroupType type;

    public GroupFilter() {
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
