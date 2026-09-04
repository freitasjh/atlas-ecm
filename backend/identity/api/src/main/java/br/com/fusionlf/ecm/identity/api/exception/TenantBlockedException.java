package br.com.fusionlf.ecm.identity.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class TenantBlockedException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public TenantBlockedException(String message) {
        super(message, HttpStatus.FORBIDDEN);
    }

    public TenantBlockedException() {
        super("User blocked in this tenant", HttpStatus.FORBIDDEN);
    }
}
