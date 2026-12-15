package br.com.fusionlf.ecm.audit.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Fail-closed signal of the {@link br.com.fusionlf.ecm.audit.api.service.AuditRecorder}
 * port (ADR-002 section 3.1): any persistence or idempotency failure becomes
 * HTTP 503 and rejects the caller's operation. Deliberately separate from the
 * nested ACL class -- this module never depends on the access-control impl.
 */
public class AuditUnavailableException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public AuditUnavailableException(String message) {
        super(message, HttpStatus.SERVICE_UNAVAILABLE);
    }

    public AuditUnavailableException(String message, Throwable cause) {
        super(message, cause, HttpStatus.SERVICE_UNAVAILABLE);
    }
}
