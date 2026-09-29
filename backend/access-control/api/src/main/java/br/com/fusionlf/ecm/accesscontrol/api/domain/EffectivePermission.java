package br.com.fusionlf.ecm.accesscontrol.api.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record EffectivePermission(PermissionLevel level, boolean inherited, UUID sourceResourceId) {

    public boolean hasAccess() {
        return level != null;
    }
}
