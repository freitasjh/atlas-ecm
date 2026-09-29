package br.com.fusionlf.ecm.metadata.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class TypeCodeExistsException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public TypeCodeExistsException(String message) {
        super(message, HttpStatus.CONFLICT);
    }
}
