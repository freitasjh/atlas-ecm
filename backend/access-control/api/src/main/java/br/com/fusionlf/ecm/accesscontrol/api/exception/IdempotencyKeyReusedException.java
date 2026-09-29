package br.com.fusionlf.ecm.accesscontrol.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Serialized-state conflict: {@code 409} (ADR-018 precedence step 6). Raised when an idempotency
 * key is reused with a different canonical fingerprint, or when the key is already occupied by a
 * {@code REJECTED} operation. Never writes a new operation/event and never mutates a grant.
 */
public class IdempotencyKeyReusedException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String CODE = "IDEMPOTENCY_KEY_REUSED";

    public IdempotencyKeyReusedException() {
        super(CODE, HttpStatus.CONFLICT);
    }
}
