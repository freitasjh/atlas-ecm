package br.com.fusionlf.ecm.commons.api.exceptions;

import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Resource quota exhausted by a tenant/member: {@code 429} with a machine code.
 *
 * <p>Used by the collaborative root-folder creation guard (BE-20 / SEC-07): the per-member and
 * per-tenant caps on first-level folders must answer a distinguishable, machine-coded refusal so the
 * client can explain the limit instead of retrying blindly. It is a generic commons type so the
 * exception can be raised in {@code document} and rendered by the shared advice without either
 * module depending on the other.</p>
 */
public class QuotaExceededException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String ROOT_FOLDER_QUOTA_EXCEEDED = "ROOT_FOLDER_QUOTA_EXCEEDED";

    public QuotaExceededException(String code) {
        super(code, HttpStatus.TOO_MANY_REQUESTS);
    }
}
