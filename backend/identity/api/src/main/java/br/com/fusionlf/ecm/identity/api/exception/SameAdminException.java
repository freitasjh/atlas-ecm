package br.com.fusionlf.ecm.identity.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/** Second administrator equals the requester (SPEC §6.4.1 step 3): generic
 *  403 with code {@code SAME_ADMIN}; the run is rejected before this is thrown. */
public class SameAdminException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public SameAdminException() {
        super("Erasure confirmation requires a distinct administrator", HttpStatus.FORBIDDEN);
    }

    public String getCode() {
        return "SAME_ADMIN";
    }
}
