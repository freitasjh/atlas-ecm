package br.com.fusionlf.ecm.identity.web.internal.dto;

import jakarta.validation.constraints.Size;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

public class CompanyUserUpdateDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Size(min = 2, max = 120, message = "name size must be 2..120")
    private String name;

    private List<String> roleIds;

    public CompanyUserUpdateDTO() {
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
