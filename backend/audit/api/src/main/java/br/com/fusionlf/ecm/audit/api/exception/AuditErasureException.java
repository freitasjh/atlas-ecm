package br.com.fusionlf.ecm.audit.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Typed failure of the LGPD client_ip erasure window (SPEC-002 §6.3/§6.4).
 * The identity confirm flow translates it into a generic 502 and records
 * {@code client_ip_erased} on the run. The message carries no SQL, IP or
 * identity detail; only the progress counter is exposed.
 *
 * <p>Progress reading (ADR-001 landed contract): {@code eraseAuditIpWindow}
 * runs every slice in ONE {@code REQUIRES_NEW} transaction, so a mid-window
 * exception rolls back all slices and this exception honestly reports
 * {@code erasedSoFar == 0}. Progress from earlier successful executions lives
 * in the run's counts, owned by {@code RetentionRunPort} in identity.
 */
public class AuditErasureException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final long erasedSoFar;

    public AuditErasureException(String message, long erasedSoFar) {
        this(message, erasedSoFar, HttpStatus.BAD_GATEWAY);
    }

    public AuditErasureException(String message, Throwable cause, long erasedSoFar) {
        this(message, cause, erasedSoFar, HttpStatus.BAD_GATEWAY);
    }

    /** Explicit status: the advisory-lock precondition is a fail-closed 503 (unavailable). */
    public AuditErasureException(String message, long erasedSoFar, HttpStatus httpStatus) {
        super(message, httpStatus);
        this.erasedSoFar = erasedSoFar;
    }

    /**
     * Explicit status with cause: used when the dedicated lock connection
     * cannot be obtained (fail-closed 503, no window opened).
     */
    public AuditErasureException(String message, Throwable cause, long erasedSoFar, HttpStatus httpStatus) {
        super(message, cause, httpStatus);
        this.erasedSoFar = erasedSoFar;
    }

    /** Rows nulled by the FAILED execution itself (never the run's accumulated progress). */
    public long getErasedSoFar() {
        return erasedSoFar;
    }
}
