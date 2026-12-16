package br.com.fusionlf.ecm.identity.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * F1 (TOCTOU): the ADR-001 session advisory lock is held by another purge or
 * erasure window. Generic 409 with code {@code ERASURE_RUN_IN_PROGRESS} and
 * <b>zero run mutation</b> — the run stays RUNNING/FAILED for a later retry;
 * never {@code failRun}, never {@code rejectRun}.
 */
public class ErasureRunInProgressException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public ErasureRunInProgressException() {
        super("Another erasure or retention purge is in progress", HttpStatus.CONFLICT);
    }

    public String getCode() {
        return "ERASURE_RUN_IN_PROGRESS";
    }
}
