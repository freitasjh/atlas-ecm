package br.com.fusionlf.ecm.identity.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.identity.api.domain.CompanyOption;
import org.springframework.http.HttpStatus;

import java.io.Serial;
import java.util.Collections;
import java.util.List;

public class TenantRequiredException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final List<CompanyOption> companies;

    public TenantRequiredException(String message) {
        super(message, HttpStatus.MULTIPLE_CHOICES);
        this.companies = List.of();
    }

    public TenantRequiredException() {
        super("Multiple tenants available, companyId required", HttpStatus.MULTIPLE_CHOICES);
        this.companies = List.of();
    }

    public TenantRequiredException(List<CompanyOption> companies) {
        super("Multiple tenants available, companyId required", HttpStatus.MULTIPLE_CHOICES);
        this.companies = companies == null ? List.of() : List.copyOf(companies);
    }

    public TenantRequiredException(String message, List<CompanyOption> companies) {
        super(message, HttpStatus.MULTIPLE_CHOICES);
        this.companies = companies == null ? List.of() : List.copyOf(companies);
    }

    public List<CompanyOption> getCompanies() {
        return Collections.unmodifiableList(companies);
    }
}
