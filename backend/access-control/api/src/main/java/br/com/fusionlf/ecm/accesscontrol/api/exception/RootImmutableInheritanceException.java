package br.com.fusionlf.ecm.accesscontrol.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * BE-02: the tenant root's inheritance cannot be reopened.
 *
 * <p>The literal is deliberately the same one the document aggregate already answers for a rename,
 * a move and a delete of the root ({@code ROOT_IMMUTABLE}): the root is immutable in every respect,
 * and a client that special-cased one of them would have to special-case four. The type is
 * <b>mirrored</b> here rather than imported from {@code document-api} precisely because importing
 * it would create the {@code access-control → document} dependency this boundary exists to forbid
 * (ADR-023) — the shared literal is the contract, the two classes are two aggregates' own.</p>
 *
 * <p>{@code 422}, not {@code 409}: the request is well formed and authorized, and what it asks for
 * is forbidden by a semantic rule — the same answer its sibling
 * {@link InheritanceRequiresOwnGrantException} gives. {@code 409} stays reserved for idempotency
 * and last-MANAGE (ADR-018).</p>
 */
public class RootImmutableInheritanceException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    /** The literal shared with the document aggregate's own root-immutability answer. */
    public static final String CODE = "ROOT_IMMUTABLE";

    public RootImmutableInheritanceException() {
        super(CODE, HttpStatus.UNPROCESSABLE_ENTITY);
    }

    public RootImmutableInheritanceException(String message) {
        super(message, HttpStatus.UNPROCESSABLE_ENTITY);
    }
}
