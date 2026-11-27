package br.com.fusionlf.ecm.document.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.CodedException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class DocumentLockConflictException extends BaseException implements CodedException {

    @Serial
    private static final long serialVersionUID = 1L;

    public DocumentLockConflictException() {
        super("DOCUMENT_LOCK_CONFLICT", HttpStatus.CONFLICT);
    }

    @Override
    public String code() {
        return "DOCUMENT_LOCK_CONFLICT";
    }
}
