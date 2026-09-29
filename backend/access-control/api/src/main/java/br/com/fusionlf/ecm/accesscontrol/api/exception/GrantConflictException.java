package br.com.fusionlf.ecm.accesscontrol.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class GrantConflictException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public GrantConflictException(String message) {
        super(message, HttpStatus.CONFLICT);
    }

    public GrantConflictException() {
        super("Grant update conflict, retry the request", HttpStatus.CONFLICT);
    }
}
