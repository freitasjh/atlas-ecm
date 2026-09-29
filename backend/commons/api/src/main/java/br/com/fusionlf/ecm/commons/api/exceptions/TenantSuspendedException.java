package br.com.fusionlf.ecm.commons.api.exceptions;

import org.springframework.http.HttpStatus;

import java.io.Serial;

public class TenantSuspendedException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public TenantSuspendedException(String companyId) {
        super("Tenant suspended: " + companyId, HttpStatus.UNPROCESSABLE_ENTITY);
    }

    public TenantSuspendedException(String companyId, Throwable cause) {
        super("Tenant suspended: " + companyId, cause, HttpStatus.UNPROCESSABLE_ENTITY);
    }
}
