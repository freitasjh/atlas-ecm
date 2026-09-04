package br.com.fusionlf.ecm.company.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class CompanyImmutableFieldException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public CompanyImmutableFieldException(String message) {
        super(message, HttpStatus.BAD_REQUEST);
    }
}
