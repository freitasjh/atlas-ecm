package br.com.fusionlf.ecm.accesscontrol.api.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;

import java.util.Optional;
import java.util.UUID;

/**
 * ADR-022 rev.3 — the inverted port that answers "is this node inside a personal area, and who owns
 * it?".
 *
 * <p>{@code access-control} owns the policy of the personal area (which grants it refuses) and does
 * NOT own the fact of it: the area is a {@code folders} row (and its subtree) owned by
 * {@code document}. Rather than let the boundary rot, the question is declared <b>here</b> and
 * implemented <b>there</b> ({@code DocumentPersonalNodeAwareness}), so
 * {@code access-control/impl} never imports {@code document-impl} — a sibling of
 * {@link RootNodeAwareness}.</p>
 *
 * <p><b>Walk-up semantics (SPEC §12.1).</b> A node is inside the personal area when it is the
 * personal folder itself, a descendant folder, or a document whose parent folder chain reaches one.
 * The predicate is therefore NOT {@code owner_company_user_id IS NOT NULL} on the node — it is the
 * existence of a personal folder on the materialised ancestor path. That is what makes the veto
 * cover <b>subfolders and documents</b> of the area, not only its root.</p>
 *
 * <p>{@link #ownerOf} returns the owner of the area ({@code company_user.id}), or {@code Optional}
 * empty for a corporate node — never {@code null} and never an ambiguous empty. An infrastructure
 * failure must NOT answer empty: a caller that treated "I don't know" as "it is not personal" would
 * disarm exactly the write guards this port exists to arm. A broken read therefore fails closed with
 * a {@code 503}.</p>
 */
public interface PersonalNodeAwareness {

    /**
     * {@code true} when the node is the personal folder or any node of its subtree (walk-up).
     */
    boolean isWithinPersonalArea(UUID companyId, ResourceType type, UUID resourceId);

    /**
     * Owner ({@code company_user.id}) of the personal area containing the node, or empty when the
     * node is corporate. Never {@code null}.
     */
    Optional<UUID> ownerOf(UUID companyId, ResourceType type, UUID resourceId);
}
