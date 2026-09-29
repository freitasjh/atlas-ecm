package br.com.fusionlf.ecm.accesscontrol.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class GrantNotFoundException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public GrantNotFoundException(String message) {
        super(message, HttpStatus.NOT_FOUND);
    }

    public GrantNotFoundException() {
        super("Grant not found", HttpStatus.NOT_FOUND);
    }
}
