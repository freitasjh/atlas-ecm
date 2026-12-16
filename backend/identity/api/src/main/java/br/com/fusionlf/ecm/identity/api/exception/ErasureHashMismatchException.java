package br.com.fusionlf.ecm.identity.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/** D-D revalidation refused (SPEC §6.4.1 step 4): generic 422 with code
 *  {@code HASH_MISMATCH}. Never echoes the new counts or the expected hash. */
public class ErasureHashMismatchException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public ErasureHashMismatchException() {
        super("Erasure confirmation hash mismatch", HttpStatus.UNPROCESSABLE_ENTITY);
    }

    public String getCode() {
        return "HASH_MISMATCH";
    }
}
