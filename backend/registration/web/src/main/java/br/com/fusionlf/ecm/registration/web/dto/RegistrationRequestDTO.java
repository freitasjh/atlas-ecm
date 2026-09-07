package br.com.fusionlf.ecm.registration.web.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.io.Serial;
import java.io.Serializable;

@JsonIgnoreProperties(ignoreUnknown = true)
public class RegistrationRequestDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotNull(message = "company is required")
    @Valid
    private RegistrationCompanyDTO company;

    @NotNull(message = "admin is required")
    @Valid
    private RegistrationAdminDTO admin;

    public RegistrationRequestDTO() {
    }

    public RegistrationCompanyDTO getCompany() {
        return company;
    }

    public void setCompany(RegistrationCompanyDTO company) {
        this.company = company;
    }

    public RegistrationAdminDTO getAdmin() {
        return admin;
    }

    public void setAdmin(RegistrationAdminDTO admin) {
        this.admin = admin;
    }
}
