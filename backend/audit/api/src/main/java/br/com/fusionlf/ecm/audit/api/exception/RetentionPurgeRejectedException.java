package br.com.fusionlf.ecm.audit.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Typed refusal of a manual purge confirm (C-11/ADR-001, SPEC section 5.5
 * frozen {@link Reason} set): every business refusal carries its HTTP status
 * frozen at the raise site, so the RT-008 controller only maps Reason -&gt;
 * status and never re-decides scope. Cross-tenant and nonexistent runs answer
 * identically (404 anti-oracle, {@link Reason#NOT_FOUND}).
 */
public class RetentionPurgeRejectedException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    /** The closed set of manual-confirm refusals. Each value names a fact, never a person. */
    public enum Reason {
        /** Confirmation hash diverges from the stored hash or the recomputed dry counts. Run is REJECTED. */
        HASH_MISMATCH(HttpStatus.UNPROCESSABLE_ENTITY),
        /** The confirming administrator is the requesting administrator. Run is REJECTED. */
        SAME_ADMIN(HttpStatus.FORBIDDEN),
        /** Run is already COMPLETED/REJECTED (or FAILED on a non-resumable step). */
        ALREADY_TERMINAL(HttpStatus.CONFLICT),
        /** Another run holds the advisory lock; this run stays RUNNING-dry (SPEC section 8.1). */
        RUN_IN_PROGRESS(HttpStatus.CONFLICT),
        /** Run does not exist, or belongs to another tenant (anti-oracle 404, SPEC section 8.1). */
        NOT_FOUND(HttpStatus.NOT_FOUND),
        /** Run kind is not PURGE (ERASURE confirms only on the ADR-002 endpoints, SPEC section 8.1). */
        NOT_PURGE(HttpStatus.UNPROCESSABLE_ENTITY),
        /** Global manual request by a non-PLATFORM_ADMIN actor (SPEC section 8.1; mirrors the LegalHoldException precedent). */
        GLOBAL_REQUIRES_PLATFORM_ADMIN(HttpStatus.FORBIDDEN);

        private final HttpStatus httpStatus;

        Reason(HttpStatus httpStatus) {
            this.httpStatus = httpStatus;
        }

        public HttpStatus getHttpStatus() {
            return httpStatus;
        }
    }

    private final Reason reason;

    public RetentionPurgeRejectedException(String message, Reason reason) {
        super(message, reason.httpStatus);
        this.reason = reason;
    }

    public RetentionPurgeRejectedException(String message, Reason reason, Throwable cause) {
        super(message, cause, reason.httpStatus);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
