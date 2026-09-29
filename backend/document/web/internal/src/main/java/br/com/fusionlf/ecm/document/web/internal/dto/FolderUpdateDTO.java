package br.com.fusionlf.ecm.document.web.internal.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class FolderUpdateDTO {

    @NotBlank(message = "name must not be blank")
    @Size(min = 2, max = 120, message = "name must be between 2 and 120 characters")
    @Pattern(regexp = "^[^/\\p{Cntrl}]+$", message = "name must not contain '/' or control characters")
    private String name;

    public FolderUpdateDTO() {
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
