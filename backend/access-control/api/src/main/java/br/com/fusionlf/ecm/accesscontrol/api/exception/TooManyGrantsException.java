package br.com.fusionlf.ecm.accesscontrol.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class TooManyGrantsException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public TooManyGrantsException(String message) {
        super(message, HttpStatus.UNPROCESSABLE_ENTITY);
    }

    public TooManyGrantsException() {
        super("Too many grants", HttpStatus.UNPROCESSABLE_ENTITY);
    }
}
