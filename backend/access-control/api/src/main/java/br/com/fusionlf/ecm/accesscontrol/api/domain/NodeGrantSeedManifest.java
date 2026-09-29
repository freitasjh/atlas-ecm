package br.com.fusionlf.ecm.accesscontrol.api.domain;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;

import java.time.LocalDateTime;
import java.util.UUID;

public final class NodeGrantSeedManifest {

    private final UUID grantId;
    private final UUID companyId;
    private final ResourceType resourceType;
    private final UUID resourceId;
    private final boolean subjectEveryone;
    private final PermissionLevel level;
    private final String sourceMigration;
    private final LocalDateTime createdAt;
    private final LocalDateTime capturedAt;
    private LocalDateTime restoredAt;
    private NodeGrantSeedManifestState state;

    private NodeGrantSeedManifest(UUID grantId,
                                 UUID companyId,
                                 ResourceType resourceType,
                                 UUID resourceId,
                                 boolean subjectEveryone,
                                 PermissionLevel level,
                                 String sourceMigration,
                                 LocalDateTime observedAt,
                                 LocalDateTime capturedAt,
                                 LocalDateTime restoredAt,
                                 NodeGrantSeedManifestState state) {
        this.grantId = grantId;
        this.companyId = companyId;
        this.resourceType = resourceType;
        this.resourceId = resourceId;
        this.subjectEveryone = subjectEveryone;
        this.level = level;
        this.sourceMigration = normalizeSourceMigration(sourceMigration);
        this.createdAt = observedAt;
        this.capturedAt = capturedAt;
        this.restoredAt = restoredAt;
        this.state = state;
    }

    public static NodeGrantSeedManifest capture(UUID grantId,
                                                UUID companyId,
                                                ResourceType resourceType,
                                                UUID resourceId,
                                                boolean subjectEveryone,
                                                PermissionLevel level,
                                                GrantOrigin origin,
                                                String sourceMigration,
                                                LocalDateTime observedAt) {
        validateCandidate(grantId, companyId, resourceType, resourceId, subjectEveryone, level, observedAt);
        if (origin == GrantOrigin.MANUAL || origin == GrantOrigin.ROOT_SEEDER) {
            throw new DomainException("Grant origin " + origin + " must not be captured in seed manifest");
        }

        boolean provenLegacySeed = origin == GrantOrigin.LEGACY_SEED
                && sourceMigration != null
                && !sourceMigration.isBlank();
        NodeGrantSeedManifestState state = provenLegacySeed
                ? NodeGrantSeedManifestState.CAPTURED
                : NodeGrantSeedManifestState.AMBIGUOUS;
        LocalDateTime capturedAt = provenLegacySeed ? observedAt : null;
        return new NodeGrantSeedManifest(
                grantId,
                companyId,
                resourceType,
                resourceId,
                subjectEveryone,
                level,
                sourceMigration,
                observedAt,
                capturedAt,
                null,
                state);
    }

    public boolean transitionTo(NodeGrantSeedManifestState target) {
        return transitionTo(target, LocalDateTime.now());
    }

    public boolean transitionTo(NodeGrantSeedManifestState target, LocalDateTime occurredAt) {
        if (target == null) {
            throw new DomainException("Manifest target state is required");
        }
        if (state == target) {
            return false;
        }
        if (!state.canTransitionTo(target)) {
            throw new DomainException("Invalid seed manifest transition: " + state + " -> " + target);
        }
        if (target == NodeGrantSeedManifestState.RESTORED && occurredAt == null) {
            throw new DomainException("Restored timestamp is required");
        }
        state = target;
        if (target == NodeGrantSeedManifestState.RESTORED) {
            restoredAt = occurredAt;
        }
        return true;
    }

    public boolean blocksRevocation() {
        return state == NodeGrantSeedManifestState.CONFLICT
                || state == NodeGrantSeedManifestState.AMBIGUOUS;
    }

    public UUID getGrantId() {
        return grantId;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public ResourceType getResourceType() {
        return resourceType;
    }

    public UUID getResourceId() {
        return resourceId;
    }

    public boolean isSubjectEveryone() {
        return subjectEveryone;
    }

    public PermissionLevel getLevel() {
        return level;
    }

    public String getSourceMigration() {
        return sourceMigration;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getCapturedAt() {
        return capturedAt;
    }

    public LocalDateTime getRestoredAt() {
        return restoredAt;
    }

    public NodeGrantSeedManifestState getState() {
        return state;
    }

    private static void validateCandidate(UUID grantId,
                                          UUID companyId,
                                          ResourceType resourceType,
                                          UUID resourceId,
                                          boolean subjectEveryone,
                                          PermissionLevel level,
                                          LocalDateTime observedAt) {
        if (grantId == null) {
            throw new DomainException("Manifest grantId is required");
        }
        if (companyId == null) {
            throw new DomainException("Manifest companyId is required");
        }
        if (resourceType == null) {
            throw new DomainException("Manifest resourceType is required");
        }
        if (resourceId == null) {
            throw new DomainException("Manifest resourceId is required");
        }
        if (!subjectEveryone) {
            throw new DomainException("Seed manifest only supports EVERYONE legacy grants in B1.1");
        }
        if (level == null) {
            throw new DomainException("Manifest level is required");
        }
        if (observedAt == null) {
            throw new DomainException("Manifest observation timestamp is required");
        }
    }

    private static String normalizeSourceMigration(String sourceMigration) {
        if (sourceMigration == null || sourceMigration.isBlank()) {
            return null;
        }
        return sourceMigration;
    }
}
