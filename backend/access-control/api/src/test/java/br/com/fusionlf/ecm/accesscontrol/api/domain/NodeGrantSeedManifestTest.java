package br.com.fusionlf.ecm.accesscontrol.api.domain;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NodeGrantSeedManifestTest {

    private static final LocalDateTime CAPTURED_AT = LocalDateTime.of(2026, 9, 24, 10, 0);
    private static final String SOURCE_MIGRATION = "V20260912006__backfill_root_grants.sql";

    @Test
    @DisplayName("whenLegacySeedHasProof_thenCaptureWithoutInventingOrigin")
    void whenLegacySeedHasProof_thenCaptureWithoutInventingOrigin() {
        UUID grantId = UUID.randomUUID();

        NodeGrantSeedManifest manifest = capture(grantId, GrantOrigin.LEGACY_SEED, SOURCE_MIGRATION, CAPTURED_AT);

        assertThat(manifest.getGrantId()).isEqualTo(grantId);
        assertThat(manifest.getState()).isEqualTo(NodeGrantSeedManifestState.CAPTURED);
        assertThat(manifest.getCapturedAt()).isEqualTo(CAPTURED_AT);
        assertThat(manifest.getRestoredAt()).isNull();
    }

    @Test
    @DisplayName("whenOriginIsNull_thenManifestIsAmbiguousAndBlocksRevocation")
    void whenOriginIsNull_thenManifestIsAmbiguousAndBlocksRevocation() {
        NodeGrantSeedManifest manifest = capture(UUID.randomUUID(), null, SOURCE_MIGRATION, CAPTURED_AT);

        assertThat(manifest.getState()).isEqualTo(NodeGrantSeedManifestState.AMBIGUOUS);
        assertThat(manifest.getCapturedAt()).isNull();
        assertThatThrownBy(() -> manifest.transitionTo(NodeGrantSeedManifestState.REVOKED, CAPTURED_AT))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("whenLegacyProofIsMissing_thenManifestIsAmbiguous")
    void whenLegacyProofIsMissing_thenManifestIsAmbiguous() {
        NodeGrantSeedManifest manifest = capture(
                UUID.randomUUID(), GrantOrigin.LEGACY_SEED, " ", CAPTURED_AT);

        assertThat(manifest.getState()).isEqualTo(NodeGrantSeedManifestState.AMBIGUOUS);
    }

    @Test
    @DisplayName("whenManualOrRootSeeder_thenRejectManifestCapture")
    void whenManualOrRootSeeder_thenRejectManifestCapture() {
        assertThatThrownBy(() -> capture(UUID.randomUUID(), GrantOrigin.MANUAL, SOURCE_MIGRATION, CAPTURED_AT))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("MANUAL");
        assertThatThrownBy(() -> capture(UUID.randomUUID(), GrantOrigin.ROOT_SEEDER, SOURCE_MIGRATION, CAPTURED_AT))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("ROOT_SEEDER");
    }

    @Test
    @DisplayName("whenCapturedLifecycleReplayed_thenTransitionsAreIdempotent")
    void whenCapturedLifecycleReplayed_thenTransitionsAreIdempotent() {
        NodeGrantSeedManifest manifest = capture(
                UUID.randomUUID(), GrantOrigin.LEGACY_SEED, SOURCE_MIGRATION, CAPTURED_AT);
        LocalDateTime restoredAt = CAPTURED_AT.plusHours(1);

        assertThat(manifest.transitionTo(NodeGrantSeedManifestState.REVOKED, CAPTURED_AT)).isTrue();
        assertThat(manifest.transitionTo(NodeGrantSeedManifestState.REVOKED, CAPTURED_AT)).isFalse();
        assertThat(manifest.transitionTo(NodeGrantSeedManifestState.RESTORED, restoredAt)).isTrue();
        assertThat(manifest.transitionTo(NodeGrantSeedManifestState.RESTORED, restoredAt.plusHours(1))).isFalse();
        assertThat(manifest.getState()).isEqualTo(NodeGrantSeedManifestState.RESTORED);
        assertThat(manifest.getRestoredAt()).isEqualTo(restoredAt);
    }

    @Test
    @DisplayName("whenRevoked_thenCompensationIsAllowed")
    void whenRevoked_thenCompensationIsAllowed() {
        NodeGrantSeedManifest manifest = capture(
                UUID.randomUUID(), GrantOrigin.LEGACY_SEED, SOURCE_MIGRATION, CAPTURED_AT);
        manifest.transitionTo(NodeGrantSeedManifestState.REVOKED, CAPTURED_AT);

        assertThat(manifest.transitionTo(NodeGrantSeedManifestState.COMPENSATED, CAPTURED_AT.plusHours(1)))
                .isTrue();
        assertThat(manifest.transitionTo(NodeGrantSeedManifestState.COMPENSATED, CAPTURED_AT.plusHours(2)))
                .isFalse();
    }

    @Test
    @DisplayName("whenTransitionIsInvalid_thenRejectWithoutMutation")
    void whenTransitionIsInvalid_thenRejectWithoutMutation() {
        NodeGrantSeedManifest manifest = capture(
                UUID.randomUUID(), GrantOrigin.LEGACY_SEED, SOURCE_MIGRATION, CAPTURED_AT);

        assertThatThrownBy(() -> manifest.transitionTo(NodeGrantSeedManifestState.COMPENSATED, CAPTURED_AT))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> manifest.transitionTo(NodeGrantSeedManifestState.RETENTION, CAPTURED_AT))
                .isInstanceOf(DomainException.class);
        assertThat(manifest.getState()).isEqualTo(NodeGrantSeedManifestState.CAPTURED);
    }

    @Test
    @DisplayName("whenStateCatalogRead_thenTransitionsAreClosed")
    void whenStateCatalogRead_thenTransitionsAreClosed() {
        assertThat(NodeGrantSeedManifestState.CAPTURED.allowedTargets())
                .containsExactly(NodeGrantSeedManifestState.REVOKED);
        assertThat(NodeGrantSeedManifestState.REVOKED.allowedTargets())
                .containsExactly(NodeGrantSeedManifestState.RESTORED, NodeGrantSeedManifestState.COMPENSATED);
        assertThat(NodeGrantSeedManifestState.RESTORED.allowedTargets()).isEmpty();
        assertThat(NodeGrantSeedManifestState.COMPENSATED.allowedTargets()).isEmpty();
        assertThat(NodeGrantSeedManifestState.CONFLICT.allowedTargets()).isEmpty();
        assertThat(NodeGrantSeedManifestState.AMBIGUOUS.allowedTargets()).isEmpty();
        assertThat(NodeGrantSeedManifestState.RETENTION.allowedTargets()).isEmpty();
    }

    private NodeGrantSeedManifest capture(UUID grantId, GrantOrigin origin, String sourceMigration,
                                          LocalDateTime capturedAt) {
        return NodeGrantSeedManifest.capture(
                grantId,
                UUID.fromString("10000000-0000-4000-8000-000000000001"),
                ResourceType.FOLDER,
                UUID.fromString("20000000-0000-4000-8000-000000000001"),
                true,
                PermissionLevel.READ,
                origin,
                sourceMigration,
                capturedAt);
    }
}
