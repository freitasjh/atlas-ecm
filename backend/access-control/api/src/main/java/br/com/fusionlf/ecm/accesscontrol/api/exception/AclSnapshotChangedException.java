package br.com.fusionlf.ecm.accesscontrol.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Fail-closed snapshot outcome (SPEC §2.6 item 7 and §2.4 pagination contract): the cursor is
 * invalid, malformed, tampered, expired, missing, bound to another company, or the tenant
 * {@code grantRevision} moved since the snapshot was opened. Answer is always the same generic
 * {@code 503} with the stable machine code — never a page, never a total, never a hint about
 * whether the resource exists, so a stale cursor cannot be used as an oracle.
 */
public class AclSnapshotChangedException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String CODE = "ACL_SNAPSHOT_CHANGED";

    public AclSnapshotChangedException() {
        super(CODE, HttpStatus.SERVICE_UNAVAILABLE);
    }
}
