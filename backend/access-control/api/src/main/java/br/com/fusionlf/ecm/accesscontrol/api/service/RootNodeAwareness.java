package br.com.fusionlf.ecm.accesscontrol.api.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;

import java.util.UUID;

/**
 * ADR-023 — the inverted port that answers "is this node the tenant root?".
 *
 * <p>{@code access-control} owns the policy of the root (which writes it refuses) and does NOT own
 * the fact of it: the root is a {@code folders} row owned by {@code document}. Rather than let the
 * boundary rot, the question is declared <b>here</b> and implemented <b>there</b>
 * ({@code DocumentRootNodeAwareness}), so the dependency runs inward-out and
 * {@code access-control/impl} never imports {@code document-api}. The rule lives in one place; the
 * coordinate lives in one place; only the edge between them is a contract.</p>
 *
 * <p>Deliberately narrow — it does NOT answer authorization, readiness, the root's id, the root's
 * subtree, or the personal area of ADR-022. Those are different questions with different owners, and
 * a port that answers five questions is a port nobody can invalidate.</p>
 *
 * <p>The three answers it is allowed to give:</p>
 * <ul>
 *   <li>{@code true} — the node exists, belongs to {@code companyId} and <b>is</b> the root;</li>
 *   <li>{@code false} — it exists and is not the root, the type can never be a root, or the id does
 *       not exist;</li>
 *   <li>a {@code 503} — the coordinate could not be read. Never {@code false} for an infrastructure
 *       failure: a caller that treated "I don't know" as "it isn't the root" would disarm exactly the
 *       write guards this port exists to arm.</li>
 * </ul>
 */
public interface RootNodeAwareness {

    boolean isTenantRoot(UUID companyId, ResourceType type, UUID resourceId);
}
