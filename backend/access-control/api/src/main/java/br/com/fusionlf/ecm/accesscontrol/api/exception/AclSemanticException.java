package br.com.fusionlf.ecm.accesscontrol.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Semantic ACL violation: {@code 422} (ADR-018 precedence step 5). Covers non-cumulative
 * capabilities, a non-canonical payload shape and the conditional EVERYONE confirmation. The
 * application service persists a {@code REJECTED} audit-only operation for it and mutates zero
 * grants.
 */
public class AclSemanticException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String LEVEL_NOT_CUMULATIVE = "ACL_LEVEL_NOT_CUMULATIVE";
    public static final String NON_CANONICAL_PAYLOAD = "ACL_NON_CANONICAL_PAYLOAD";
    public static final String EVERYONE_CONFIRMATION_REQUIRED = "EVERYONE_CONFIRMATION_REQUIRED";
    public static final String DUPLICATE_SUBJECT = "ACL_DUPLICATE_SUBJECT";
    public static final String TOO_MANY_GRANTS = "ACL_TOO_MANY_GRANTS";

    private final String code;

    public AclSemanticException(String code) {
        super(code, HttpStatus.UNPROCESSABLE_ENTITY);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
