package br.com.fusionlf.ecm.accesscontrol.web.internal.dto;

import jakarta.validation.constraints.NotNull;

public class InheritancePatchDTO {

    @NotNull
    private Boolean inherit;

    public InheritancePatchDTO() {
    }

    public Boolean getInherit() {
        return inherit;
    }

    public void setInherit(Boolean inherit) {
        this.inherit = inherit;
    }
}
