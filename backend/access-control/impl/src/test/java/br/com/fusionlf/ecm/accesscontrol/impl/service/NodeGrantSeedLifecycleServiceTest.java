package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantOrigin;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeGrantSeedManifestState;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.NodeGrantEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.NodeGrantSeedManifestEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantRepository;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantSeedManifestRepository;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class NodeGrantSeedLifecycleServiceTest {

    private static final String SOURCE_MIGRATION = "V20260912006__backfill_root_grants.sql";
    private static final UUID RESOURCE_ID = UUID.fromString("f2200000-0000-4000-8000-000000000001");

    @Mock
    private NodeGrantRepository grantRepository;

    @Mock
    private NodeGrantSeedManifestRepository manifestRepository;

    @Test
    @DisplayName("whenLegacyGrantCaptured_thenManifestCapturedBeforeRevocation")
    void whenLegacyGrantCaptured_thenManifestCapturedBeforeRevocation() {
        UUID companyId = UUID.randomUUID();
        UUID grantId = UUID.randomUUID();
        NodeGrantEntity grant = grant(companyId, grantId, GrantOrigin.LEGACY_SEED);
        doReturn(Optional.of(grant)).when(grantRepository).findByIdAndCompany(companyId, grantId);
        doReturn(Optional.empty()).when(manifestRepository).findByGrantIdAndCompany(companyId, grantId);
        doReturn(1).when(manifestRepository).insertIfAbsent(any(NodeGrantSeedManifestEntity.class));

        boolean captured = service().captureLegacySeed(companyId, grantId, SOURCE_MIGRATION);

        assertThat(captured).isTrue();
        ArgumentCaptor<NodeGrantSeedManifestEntity> captor = ArgumentCaptor.forClass(NodeGrantSeedManifestEntity.class);
        verify(manifestRepository).insertIfAbsent(captor.capture());
        assertThat(captor.getValue().getCompanyId()).isEqualTo(companyId);
        assertThat(captor.getValue().getGrantId()).isEqualTo(grantId);
        assertThat(captor.getValue().getState()).isEqualTo(NodeGrantSeedManifestState.CAPTURED);
        assertThat(captor.getValue().getSourceMigration()).isEqualTo(SOURCE_MIGRATION);
    }

    @Test
    @DisplayName("whenManualGrantCaptured_thenRejectWithoutManifestWrite")
    void whenManualGrantCaptured_thenRejectWithoutManifestWrite() {
        UUID companyId = UUID.randomUUID();
        UUID grantId = UUID.randomUUID();
        doReturn(Optional.of(grant(companyId, grantId, GrantOrigin.MANUAL)))
                .when(grantRepository).findByIdAndCompany(companyId, grantId);
        doReturn(Optional.empty()).when(manifestRepository).findByGrantIdAndCompany(companyId, grantId);

        assertThatThrownBy(() -> service().captureLegacySeed(companyId, grantId, SOURCE_MIGRATION))
                .isInstanceOf(DomainException.class);
        verify(manifestRepository, never()).insertIfAbsent(any());
    }

    @Test
    @DisplayName("whenCapturedLegacyGrantRevoked_thenDeleteAndTransitionShareTenantScope")
    void whenCapturedLegacyGrantRevoked_thenDeleteAndTransitionShareTenantScope() {
        UUID companyId = UUID.randomUUID();
        UUID grantId = UUID.randomUUID();
        NodeGrantSeedManifestEntity manifest = manifest(companyId, grantId, NodeGrantSeedManifestState.CAPTURED);
        doReturn(List.of()).when(manifestRepository).findAllByCompanyAndState(
                companyId, NodeGrantSeedManifestState.AMBIGUOUS);
        doReturn(List.of(manifest)).when(manifestRepository).findAllByCompanyAndState(
                companyId, NodeGrantSeedManifestState.CAPTURED);
        doReturn(Optional.of(grant(companyId, grantId, GrantOrigin.LEGACY_SEED)))
                .when(grantRepository).findByIdAndCompany(companyId, grantId);
        doReturn(1).when(grantRepository).deleteByIdAndCompany(companyId, grantId);
        doReturn(1).when(manifestRepository).transitionState(
                companyId, grantId, NodeGrantSeedManifestState.CAPTURED,
                NodeGrantSeedManifestState.REVOKED, null);

        int revoked = service().revokeCapturedLegacySeeds(companyId);

        assertThat(revoked).isOne();
        verify(grantRepository).deleteByIdAndCompany(companyId, grantId);
        verify(manifestRepository).transitionState(
                companyId, grantId, NodeGrantSeedManifestState.CAPTURED,
                NodeGrantSeedManifestState.REVOKED, null);
    }

    @Test
    @DisplayName("whenAmbiguousManifestExists_thenAbortBeforeAnyDelete")
    void whenAmbiguousManifestExists_thenAbortBeforeAnyDelete() {
        UUID companyId = UUID.randomUUID();
        doReturn(List.of(manifest(companyId, UUID.randomUUID(), NodeGrantSeedManifestState.AMBIGUOUS)))
                .when(manifestRepository).findAllByCompanyAndState(
                        companyId, NodeGrantSeedManifestState.AMBIGUOUS);

        assertThatThrownBy(() -> service().revokeCapturedLegacySeeds(companyId))
                .isInstanceOf(DomainException.class);

        verify(grantRepository, never()).findByIdAndCompany(any(), any());
        verify(grantRepository, never()).deleteByIdAndCompany(any(), any());
        verify(manifestRepository, never()).transitionState(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("whenManifestIsConflictOrNonCaptured_thenPreserveWithoutDelete")
    void whenManifestIsConflictOrNonCaptured_thenPreserveWithoutDelete() {
        UUID companyId = UUID.randomUUID();
        doReturn(List.of()).when(manifestRepository).findAllByCompanyAndState(
                companyId, NodeGrantSeedManifestState.AMBIGUOUS);
        doReturn(List.of()).when(manifestRepository).findAllByCompanyAndState(
                companyId, NodeGrantSeedManifestState.CAPTURED);

        assertThat(service().revokeCapturedLegacySeeds(companyId)).isZero();

        verify(grantRepository, never()).deleteByIdAndCompany(any(), any());
        verify(manifestRepository, never()).transitionState(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("whenCapturedManifestTargetsNonLegacyGrant_thenPreserveGrantAndManifest")
    void whenCapturedManifestTargetsNonLegacyGrant_thenPreserveGrantAndManifest() {
        UUID companyId = UUID.randomUUID();
        UUID grantId = UUID.randomUUID();
        doReturn(List.of()).when(manifestRepository).findAllByCompanyAndState(
                companyId, NodeGrantSeedManifestState.AMBIGUOUS);
        doReturn(List.of(manifest(companyId, grantId, NodeGrantSeedManifestState.CAPTURED)))
                .when(manifestRepository).findAllByCompanyAndState(
                        companyId, NodeGrantSeedManifestState.CAPTURED);
        doReturn(Optional.of(grant(companyId, grantId, GrantOrigin.ROOT_SEEDER)))
                .when(grantRepository).findByIdAndCompany(companyId, grantId);

        assertThat(service().revokeCapturedLegacySeeds(companyId)).isZero();

        verify(grantRepository, never()).deleteByIdAndCompany(any(), any());
        verify(manifestRepository, never()).transitionState(any(), any(), any(), any(), any());
    }

    private NodeGrantSeedLifecycleService service() {
        return new NodeGrantSeedLifecycleService(grantRepository, manifestRepository);
    }

    private NodeGrantEntity grant(UUID companyId, UUID grantId, GrantOrigin origin) {
        NodeGrantEntity grant = new NodeGrantEntity();
        grant.setId(grantId);
        grant.setCompanyId(companyId);
        grant.setResourceType(ResourceType.FOLDER);
        grant.setResourceId(RESOURCE_ID);
        grant.setSubjectEveryone(true);
        grant.setLevel(PermissionLevel.READ.value());
        grant.setGrantOrigin(origin);
        grant.setCreatedAt(LocalDateTime.of(2026, 9, 24, 10, 0));
        return grant;
    }

    private NodeGrantSeedManifestEntity manifest(UUID companyId, UUID grantId,
                                                   NodeGrantSeedManifestState state) {
        NodeGrantSeedManifestEntity manifest = new NodeGrantSeedManifestEntity();
        manifest.setGrantId(grantId);
        manifest.setCompanyId(companyId);
        manifest.setResourceType(ResourceType.FOLDER);
        manifest.setResourceId(RESOURCE_ID);
        manifest.setSubjectEveryone(true);
        manifest.setLevel(PermissionLevel.READ.value());
        manifest.setSourceMigration(SOURCE_MIGRATION);
        manifest.setState(state);
        manifest.setCreatedAt(LocalDateTime.of(2026, 9, 24, 10, 0));
        if (state == NodeGrantSeedManifestState.CAPTURED
                || state == NodeGrantSeedManifestState.REVOKED
                || state == NodeGrantSeedManifestState.RESTORED
                || state == NodeGrantSeedManifestState.COMPENSATED
                || state == NodeGrantSeedManifestState.RETENTION) {
            manifest.setCapturedAt(LocalDateTime.of(2026, 9, 24, 10, 1));
        }
        return manifest;
    }
}
