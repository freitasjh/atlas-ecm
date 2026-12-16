package br.com.fusionlf.ecm.audit.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * F1(d) CAS guard: a terminal transition lost the race (the run is no longer
 * RUNNING/FAILED for complete/fail, or no longer RUNNING for reject). Generic
 * 409; the loser performs no write and cannot overwrite the winner's terminal
 * status. The message carries no ids or SQL detail.
 */
public class RetentionRunClaimException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public RetentionRunClaimException() {
        super("Retention run is no longer in a claimable state", HttpStatus.CONFLICT);
    }

    public String getCode() {
        return "RETENTION_RUN_CLAIM_CONFLICT";
    }
}
