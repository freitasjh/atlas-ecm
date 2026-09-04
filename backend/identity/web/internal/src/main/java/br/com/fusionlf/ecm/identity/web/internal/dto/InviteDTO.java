package br.com.fusionlf.ecm.identity.web.internal.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;
import java.util.UUID;

public class InviteDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private UUID companyId;

    @NotBlank(message = "email is required")
    @Email(message = "email must be valid")
    private String email;

    private String name;

    @NotEmpty(message = "roleIds must not be empty")
    private List<String> roleIds;

    public InviteDTO() {
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public void setCompanyId(UUID companyId) {
        this.companyId = companyId;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public List<String> getRoleIds() {
        return roleIds;
    }

    public void setRoleIds(List<String> roleIds) {
        this.roleIds = roleIds;
    }
}
