package br.com.fusionlf.ecm.identity.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/** Unknown erasure run at confirm time (SPEC §6.4.1 step 1): 404 generic, and
 *  deliberately NO {@code rejectRun} — there is no run row to reject. */
public class ErasureRunNotFoundException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public ErasureRunNotFoundException() {
        super("Erasure run not found", HttpStatus.NOT_FOUND);
    }

    public ErasureRunNotFoundException(String message) {
        super(message, HttpStatus.NOT_FOUND);
    }

    public String getCode() {
        return "ERASURE_RUN_NOT_FOUND";
    }
}
