package br.com.fusionlf.ecm.accesscontrol.api.events;

import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Published when grants are reset in bulk for a subtree (move-reset / purge).
 * Contract from SPEC §4.8: {@code {eventId, version=1, companyId, resourceType,
 * resourceIds, actor, action, at}} + deterministic {@code idempotencyKey}.
 *
 * <p>Idempotent by {@code idempotencyKey}: a consumer can receive the same event
 * twice without effect (BE-39 store).</p>
 */
public class NodeGrantsReset {

    public static final String ACTION_MOVE_RESET = "MOVE_RESET";

    private final UUID eventId;
    private final int version;
    private final UUID companyId;
    private final ResourceType resourceType;
    private final List<UUID> resourceIds;
    private final UUID actor;
    private final String action;
    private final Instant at;

    public NodeGrantsReset(UUID companyId, ResourceType resourceType, Collection<UUID> resourceIds,
                           UUID actor, String action) {
        this.eventId = UUID.randomUUID();
        this.version = 1;
        this.companyId = companyId;
        this.resourceType = resourceType;
        this.resourceIds = resourceIds == null ? List.of() : List.copyOf(resourceIds);
        this.actor = actor;
        this.action = action;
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

    public ResourceType getResourceType() {
        return resourceType;
    }

    public List<UUID> getResourceIds() {
        return resourceIds;
    }

    public UUID getActor() {
        return actor;
    }

    public String getAction() {
        return action;
    }

    public Instant getAt() {
        return at;
    }

    public String idempotencyKey() {
        String ids = resourceIds.stream().map(UUID::toString).sorted().collect(Collectors.joining(","));
        return companyId + ":grants-reset:" + resourceType + ":" + ids;
    }
}
