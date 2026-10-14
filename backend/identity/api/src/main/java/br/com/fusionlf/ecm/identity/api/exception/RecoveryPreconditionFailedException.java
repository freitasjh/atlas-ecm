package br.com.fusionlf.ecm.identity.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class RecoveryPreconditionFailedException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public RecoveryPreconditionFailedException() {
        super("RECOVERY_PRECONDITION_FAILED", HttpStatus.CONFLICT);
    }

    public RecoveryPreconditionFailedException(String message) {
        super(message, HttpStatus.CONFLICT);
    }
}
