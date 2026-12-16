package br.com.fusionlf.ecm.audit.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Typed execution failure of a purge run (C-11/ADR-001, SPEC section 5.5):
 * raised only after the run row has been closed {@code FAILED} with
 * {@code failed_step} + progress counts in its own transaction, so the manual
 * caller always maps to a generic 500 while the run row stays the trail. The
 * message carries no stack/SQL detail (SPEC section 4).
 */
public class RetentionPurgeExecutionException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public RetentionPurgeExecutionException(String message) {
        super(message, HttpStatus.INTERNAL_SERVER_ERROR);
    }

    public RetentionPurgeExecutionException(String message, Throwable cause) {
        super(message, cause, HttpStatus.INTERNAL_SERVER_ERROR);
    }
}
