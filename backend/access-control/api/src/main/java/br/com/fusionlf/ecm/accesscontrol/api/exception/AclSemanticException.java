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

    /**
     * BE-17 / SEC-02 (ADR-024): the tenant root's {@code EVERYONE} grant is system-owned. A client
     * payload that carries an {@code EVERYONE} subject on the root is refused — accepting it would
     * write a {@code MANUAL} EVERYONE that propagates to the whole content, exactly the exposure the
     * node-local baseline exists to prevent.
     */
    public static final String ROOT_EVERYONE_IS_SYSTEM_OWNED = "ROOT_EVERYONE_IS_SYSTEM_OWNED";

    private final String code;

    public AclSemanticException(String code) {
        super(code, HttpStatus.UNPROCESSABLE_ENTITY);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
