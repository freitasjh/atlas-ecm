package br.com.fusionlf.ecm.identity.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Confirmation of an already closed run (SPEC §6.4.1 step 7): generic 409,
 * zero writes and no re-rejection. Added to cover the frozen step-7 contract
 * that the four named typed exceptions (404/403/422/502) did not name.
 */
public class ErasureRunTerminalException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public ErasureRunTerminalException() {
        super("Erasure run is already closed", HttpStatus.CONFLICT);
    }

    public String getCode() {
        return "ERASURE_RUN_TERMINAL";
    }
}
