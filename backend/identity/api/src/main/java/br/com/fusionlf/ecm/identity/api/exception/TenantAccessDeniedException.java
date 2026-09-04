package br.com.fusionlf.ecm.identity.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class TenantAccessDeniedException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public TenantAccessDeniedException(String message) {
        super(message, HttpStatus.FORBIDDEN);
    }

    public TenantAccessDeniedException() {
        super("Access denied for this tenant", HttpStatus.FORBIDDEN);
    }
}
