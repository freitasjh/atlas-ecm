package br.com.fusionlf.ecm.accesscontrol.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * BE-04b / RF-10 (ADR-024): the tenant root's system-owned baseline cannot be removed.
 *
 * <p>The baseline is a system write, not a client one: an explicit deletion of the baseline grant
 * itself is refused with {@code 409} and the machine code {@code ROOT_BASELINE_REQUIRED}. A
 * {@code PUT} of the root, by contrast, PRESERVES the baseline silently — the system-origin grant is
 * excluded from the replace's delete+insert, so the replace answers {@code 200} with the baseline
 * intact (SPEC §12.8). There is deliberately no {@code 409} on the replace path.</p>
 *
 * <p>The answer mirrors {@code LAST_MANAGE_REQUIRED}: the same {@code 409} family (a write that
 * would strand the node / drop the member access), the same requirement that the client fix its
 * request instead of the server repairing silently.</p>
 */
public class RootBaselineRequiredException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String CODE = "ROOT_BASELINE_REQUIRED";

    public RootBaselineRequiredException() {
        super(CODE, HttpStatus.CONFLICT);
    }
}
