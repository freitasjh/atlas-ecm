package br.com.fusionlf.ecm.document.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class FolderHasDocumentsException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public FolderHasDocumentsException(String message) {
        super(message, HttpStatus.UNPROCESSABLE_ENTITY);
    }
}
