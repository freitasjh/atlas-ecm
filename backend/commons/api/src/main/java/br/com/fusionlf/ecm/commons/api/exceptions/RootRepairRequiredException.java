package br.com.fusionlf.ecm.commons.api.exceptions;

import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * The tenant root is not in a state the system can read: every content endpoint of the tenant
 * answers this, for every user, whatever permission they hold.
 *
 * <p><strong>The stable contract</strong> ({@code acl-root-everyone-permissao-perdida}). The body
 * is {@code {code, reason, message, status}}: {@code code} is the closed family, {@code reason} is
 * the closed cause, and {@code message}/{@code status} are <b>byte-identical to what they were
 * before this class existed</b> — a broken tenant in production and the support grep both depend on
 * that sentence, so it is not a contract to be reworded. {@code reason} is what a client branches
 * on, and it is the only thing that says WHY; the message is text for humans and logs.
 *
 * <p>It lives in the shared kernel because it is thrown by {@code document} and rendered by the
 * global advice in {@code security}: neither may depend on the other, and duplicating the envelope
 * in two modules is how two spellings of the same 503 start drifting.</p>
 */
public class RootRepairRequiredException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    /** The only code of this family. Closed on purpose: a client branches on it, not on prose. */
    public static final String CODE = "ROOT_REPAIR_REQUIRED";

    /**
     * The closed set of causes. Each value names a fact about the root, never a person, and each one
     * has a different repair — which is the whole reason the client needs it instead of a sentence.
     */
    public enum Reason {
        /** The tenant has no root folder row at all. */
        ROOT_MISSING,
        /** The root inherits from a node above it; the root inherits from nothing. */
        ROOT_INHERITANCE_OPEN,
        /** The readiness query itself could not be answered. */
        ROOT_STATE_UNAVAILABLE,
        /** The root carries no MANAGE of an identifiable, active subject. */
        ROOT_MANAGE_MISSING,
        /** The provisioning ran and did not produce a root. */
        ROOT_SEED_FAILED,
    }

    private final Reason reason;

    /**
     * @param humanReason the sentence fragment that goes into {@code message} — unchanged from the
     *                    literal the call site used before this class existed
     * @param reason      the machine cause, mandatory: a family with no declared cause degrades the
     *                    client to the honest "unknown" key instead of guessing
     */
    public RootRepairRequiredException(String humanReason, Reason reason) {
        this(humanReason, reason, null);
    }

    /**
     * The same answer with the cause attached, for the paths where the cause is a component failure
     * rather than a fact read from the database — the readiness query that could not be answered.
     * {@code message} and {@code status} are assembled exactly as above: a broken tenant in
     * production and the support grep depend on that sentence, so a second constructor that changed
     * it would be a silent contract break, and the cause belongs in the log and the stack trace
     * rather than in the body a client parses.
     */
    public RootRepairRequiredException(String humanReason, Reason reason, Throwable cause) {
        super(CODE + ": " + humanReason + "; authorized human repair and audit are required",
                cause, HttpStatus.SERVICE_UNAVAILABLE);
        this.reason = reason;
    }

    public String getCode() {
        return CODE;
    }

    public Reason getReason() {
        return reason;
    }
}
