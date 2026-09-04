package br.com.fusionlf.ecm.identity.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class TenantRequiredException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public TenantRequiredException(String message) {
        super(message, HttpStatus.MULTIPLE_CHOICES);
    }

    public TenantRequiredException() {
        super("Multiple tenants available, companyId required", HttpStatus.MULTIPLE_CHOICES);
    }
}
