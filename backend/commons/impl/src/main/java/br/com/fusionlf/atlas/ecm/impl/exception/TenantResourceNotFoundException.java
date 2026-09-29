package br.com.fusionlf.atlas.ecm.impl.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Uniform 404 for tenant-scoped resources that are out of the caller's company
 * scope. Never reveals existence of another tenant's resource (ADR-015).
 */
public class TenantResourceNotFoundException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public TenantResourceNotFoundException(String message) {
        super(message, HttpStatus.NOT_FOUND);
    }

    public TenantResourceNotFoundException() {
        super("Resource not found", HttpStatus.NOT_FOUND);
    }
}
