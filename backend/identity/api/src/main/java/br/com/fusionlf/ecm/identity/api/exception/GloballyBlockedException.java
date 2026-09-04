package br.com.fusionlf.ecm.identity.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class GloballyBlockedException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public GloballyBlockedException(String message) {
        super(message, HttpStatus.FORBIDDEN);
    }

    public GloballyBlockedException() {
        super("User blocked globally", HttpStatus.FORBIDDEN);
    }
}
