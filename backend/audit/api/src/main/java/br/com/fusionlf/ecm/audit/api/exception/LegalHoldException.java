package br.com.fusionlf.ecm.audit.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Typed refusal of the legal-hold flows (C-11/ADR-001, SPEC section 3 and
 * section 5.5): every business refusal carries a closed {@link Reason} and its
 * HTTP status frozen at the raise site, so the RT-008 controller only maps
 * Reason -&gt; status and never re-decides scope. Cross-tenant and nonexistent
 * holds answer identically (404 anti-oracle, {@link Reason#CROSS_TENANT}).
 */
public class LegalHoldException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    /** The closed set of legal-hold refusals. Each value names a fact, never a person. */
    public enum Reason {
        /** Tenant-wide hold (3 targets NULL) attempted by a non-PLATFORM_ADMIN. */
        TENANT_WIDE_REQUIRES_PLATFORM_ADMIN(HttpStatus.FORBIDDEN),
        /** Hold of another tenant (or nonexistent) for a non-platform actor: anti-oracle 404. */
        CROSS_TENANT(HttpStatus.NOT_FOUND),
        /** Release attempted on a hold whose released_at is already set. */
        ALREADY_RELEASED(HttpStatus.CONFLICT),
        /** expires_at present but not in the future (now or past). */
        EXPIRES_AT_NOT_FUTURE(HttpStatus.UNPROCESSABLE_ENTITY);

        private final HttpStatus httpStatus;

        Reason(HttpStatus httpStatus) {
            this.httpStatus = httpStatus;
        }

        public HttpStatus getHttpStatus() {
            return httpStatus;
        }
    }

    private final Reason reason;

    public LegalHoldException(String message, Reason reason) {
        super(message, reason.httpStatus);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
