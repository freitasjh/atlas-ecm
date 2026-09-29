package br.com.fusionlf.ecm.accesscontrol.impl.listener;

import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantRepository;
import br.com.fusionlf.ecm.accesscontrol.impl.service.ProcessedEventStore;
import br.com.fusionlf.ecm.identity.api.events.CompanyMembershipBlocked;
import br.com.fusionlf.ecm.identity.api.events.CompanyMembershipRemoved;
import br.com.fusionlf.ecm.organization.api.events.GroupDeleted;
import br.com.fusionlf.ecm.organization.api.events.GroupMemberRemoved;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

/**
 * B6.3 — consumer of the membership and group lifecycle events (SPEC §5.1, §5.2,
 * §9; RF-SEC-16, RF-SEC-17, RF-SEC-18; RNF-10).
 *
 * <p>Three different contracts, three different effects:</p>
 * <table border="1">
 *   <caption>event semantics</caption>
 *   <tr><th>Event</th><th>Grant effect</th></tr>
 *   <tr><td>{@code GroupMemberRemoved}</td>
 *       <td>none — direct grants preserved, no row deleted; the group subject
 *           simply stops counting at request time</td></tr>
 *   <tr><td>{@code CompanyMembershipBlocked/Removed}</td>
 *       <td>none — rows stay dormant, no purge; the request-time ACTIVE check is
 *           the authority, never this event</td></tr>
 *   <tr><td>{@code GroupDeleted}</td>
 *       <td>revokes the <b>group subject</b> only; direct user grants survive</td></tr>
 * </table>
 *
 * <p>Every delivery is gated by {@code processed_event(consumer, idempotency_key)}
 * written in the <b>same transaction</b> as the effect, so a replay or a
 * concurrent redelivery is a no-op. Logs are structured and PII-free (ids only).</p>
 */
@Component
public class MembershipGrantRevocationListener {

    public static final String CONSUMER = "acl-revocation";

    private static final Logger log = LoggerFactory.getLogger(MembershipGrantRevocationListener.class);

    private final NodeGrantRepository repository;
    private final ProcessedEventStore store;

    public MembershipGrantRevocationListener(NodeGrantRepository repository, ProcessedEventStore store) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.store = Objects.requireNonNull(store, "store must not be null");
    }

    /**
     * Left the group: acknowledgement only. Revoking a direct grant here would be
     * wrong — the direct grant is independent of the group.
     */
    @EventListener
    @Transactional(propagation = Propagation.REQUIRED)
    public void onGroupMemberRemoved(GroupMemberRemoved event) {
        if (event == null || event.getCompanyId() == null) {
            return;
        }
        store.processOnce(CONSUMER, event.idempotencyKey(), event.getEventId(), () ->
                log.info("acl_action=GROUP_MEMBER_REMOVED actorCompanyId={} actorCompanyUserId={} "
                        + "resourceType={} resourceId={} action={}", event.getCompanyId(), event.getCompanyUserId(),
                        "GROUP", event.getGroupId(), "direct-preserved"));
    }

    /**
     * Membership blocked: no grant mutation. Rows become dormant and the
     * request-time ACTIVE check denies the next request.
     */
    @EventListener
    @Transactional(propagation = Propagation.REQUIRED)
    public void onCompanyMembershipBlocked(CompanyMembershipBlocked event) {
        if (event == null || event.getCompanyId() == null) {
            return;
        }
        store.processOnce(CONSUMER, event.idempotencyKey(), event.getEventId(), () ->
                log.info("acl_action=MEMBERSHIP_BLOCKED actorCompanyId={} actorCompanyUserId={} "
                        + "action={}", event.getCompanyId(), event.getCompanyUserId(), "grants-dormant"));
    }

    /**
     * Membership removed: no grant mutation, for the same reason as
     * {@link #onCompanyMembershipBlocked(CompanyMembershipBlocked)}.
     */
    @EventListener
    @Transactional(propagation = Propagation.REQUIRED)
    public void onCompanyMembershipRemoved(CompanyMembershipRemoved event) {
        if (event == null || event.getCompanyId() == null) {
            return;
        }
        store.processOnce(CONSUMER, event.idempotencyKey(), event.getEventId(), () ->
                log.info("acl_action=MEMBERSHIP_REMOVED actorCompanyId={} actorCompanyUserId={} "
                        + "action={}", event.getCompanyId(), event.getCompanyUserId(), "grants-dormant"));
    }

    /**
     * Group deleted: revokes the group subject in bulk, scoped to the company, and
     * keeps every direct user grant. The revocation and its {@code processed_event}
     * row commit together.
     */
    @EventListener
    @Transactional(propagation = Propagation.REQUIRED)
    public void onGroupDeleted(GroupDeleted event) {
        if (event == null || event.getCompanyId() == null || event.getGroupId() == null) {
            return;
        }
        store.processOnce(CONSUMER, event.idempotencyKey(), event.getEventId(), () -> {
            int removed = repository.deleteByGroupSubject(event.getCompanyId(), event.getGroupId());
            log.info("acl_action=GROUP_DELETED actorCompanyId={} actorCompanyUserId={} resourceType={} "
                    + "resourceId={} action={}", event.getCompanyId(), event.getBy(),
                    "GROUP", event.getGroupId(), "revoked:" + removed);
        });
    }
}
