package br.com.fusionlf.ecm.identity.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class CompanyUserNotFoundException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public CompanyUserNotFoundException(String message) {
        super(message, HttpStatus.NOT_FOUND);
    }

    public CompanyUserNotFoundException() {
        super("Company user not found", HttpStatus.NOT_FOUND);
    }
}
