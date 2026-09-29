package br.com.fusionlf.ecm.organization.web.internal.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.io.Serial;
import java.io.Serializable;

public class GroupSaveDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "name is required")
    @Size(min = 2, max = 120, message = "name size 2..120")
    private String name;

    @Size(max = 500, message = "description max 500")
    private String description;

    @NotBlank(message = "code is required")
    @Size(min = 2, max = 120, message = "code size 2..120 before normalization")
    private String code;

    public GroupSaveDTO() {
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }
}
