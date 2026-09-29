package br.com.fusionlf.ecm.organization.api.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Published when a membership <b>leaves a group</b> (SPEC §5.1, RF-SEC-16).
 *
 * <p>Semantics are deliberately narrow, and the name says which family this
 * event belongs to:</p>
 * <ul>
 *   <li>it is a <b>group</b> event, never a tenant-membership event — leaving a
 *       group never removes or blocks the {@code company_user} membership;</li>
 *   <li>it carries <b>no revocation intent</b>: direct grants of the membership
 *       are preserved and no {@code node_grant} row is deleted;</li>
 *   <li>the only effect is that the group subject stops counting, because
 *       {@code group_member} is gone and {@code GroupMembershipQuery} no longer
 *       returns the group for that membership.</li>
 * </ul>
 *
 * <p>Payload is minimal and PII-free: event id, company, group, membership,
 * actor and timestamp. Idempotency key is deterministic so a redelivery is a
 * no-op ({@code {groupId}:{companyUserId}:removed:v1}).</p>
 */
public class GroupMemberRemoved {

    private final UUID eventId;
    private final int version;
    private final UUID companyId;
    private final UUID groupId;
    private final UUID companyUserId;
    private final UUID by;
    private final Instant at;

    public GroupMemberRemoved(UUID companyId, UUID groupId, UUID companyUserId, UUID by) {
        this.eventId = UUID.randomUUID();
        this.version = 1;
        this.companyId = companyId;
        this.groupId = groupId;
        this.companyUserId = companyUserId;
        this.by = by;
        this.at = Instant.now();
    }

    public UUID getEventId() {
        return eventId;
    }

    public int getVersion() {
        return version;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public UUID getGroupId() {
        return groupId;
    }

    public UUID getCompanyUserId() {
        return companyUserId;
    }

    public UUID getBy() {
        return by;
    }

    public Instant getAt() {
        return at;
    }

    public String idempotencyKey() {
        return groupId + ":" + companyUserId + ":removed:v1";
    }
}
