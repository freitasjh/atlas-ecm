package br.com.fusionlf.ecm.document.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class StorageInconsistentException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public StorageInconsistentException(String message) {
        super(message, HttpStatus.INTERNAL_SERVER_ERROR);
    }

    public StorageInconsistentException(String message, Throwable cause) {
        super(message, cause, HttpStatus.INTERNAL_SERVER_ERROR);
    }
}
