package br.com.fusionlf.ecm.commons.api.exceptions;

import org.springframework.http.HttpStatus;

import java.io.Serial;

public class DomainException extends BaseException{

    @Serial
    private static final long serialVersionUID = 1L;

    public DomainException(String message) {
        super(message, HttpStatus.BAD_REQUEST);
    }

    public DomainException(String message, Throwable cause) {
        super(message, cause, HttpStatus.BAD_REQUEST);
    }
}
