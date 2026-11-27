package br.com.fusionlf.ecm.document.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.CodedException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class LockHolderRequiredException extends BaseException implements CodedException {

    @Serial
    private static final long serialVersionUID = 1L;

    public LockHolderRequiredException() {
        super("LOCK_HOLDER_REQUIRED", HttpStatus.FORBIDDEN);
    }

    @Override
    public String code() {
        return "LOCK_HOLDER_REQUIRED";
    }
}
