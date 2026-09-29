package br.com.fusionlf.ecm.accesscontrol.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Structural payload violation: {@code 400} (ADR-018 precedence step 1). The message is the
 * stable machine code; a structural failure never reserves an idempotency key, never writes audit
 * and never mutates a grant.
 */
public class AclPayloadException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String PERMISSIONS_REQUIRED = "ACL_PERMISSIONS_REQUIRED";
    public static final String IDEMPOTENCY_KEY_REQUIRED = "ACL_IDEMPOTENCY_KEY_REQUIRED";

    private final String code;

    public AclPayloadException(String code) {
        super(code, HttpStatus.BAD_REQUEST);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
