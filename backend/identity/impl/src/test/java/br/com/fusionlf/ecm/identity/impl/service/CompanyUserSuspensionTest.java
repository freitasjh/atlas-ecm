package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.SuspensionSource;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CompanyUserSuspensionTest {

    private CompanyUserEntity membership(CompanyUserStatus status) {
        CompanyUserEntity entity = new CompanyUserEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(UUID.randomUUID());
        entity.setUserId(UUID.randomUUID());
        entity.setStatus(status);
        return entity;
    }

    @Test
    void whenActive_thenTransitionsToSuspendedWithGlobalBlock() {
        CompanyUserEntity entity = membership(CompanyUserStatus.ACTIVE);

        boolean transitioned = CompanyUserSuspension.applyGlobalBlock(entity);

        assertThat(transitioned).isTrue();
        assertThat(entity.getStatus()).isEqualTo(CompanyUserStatus.SUSPENDED);
        assertThat(entity.getSuspensionSource()).isEqualTo(SuspensionSource.GLOBAL_BLOCK);
    }

    @Test
    void whenAlreadySuspended_thenLeavesRowUntouched() {
        CompanyUserEntity entity = membership(CompanyUserStatus.SUSPENDED);

        boolean transitioned = CompanyUserSuspension.applyGlobalBlock(entity);

        assertThat(transitioned).isFalse();
        assertThat(entity.getStatus()).isEqualTo(CompanyUserStatus.SUSPENDED);
        assertThat(entity.getSuspensionSource())
                .as("already-suspended rows are never remarked")
                .isNull();
    }

    @Test
    void whenAlreadySuspendedWithProvenance_thenKeepsExistingProvenance() {
        CompanyUserEntity entity = membership(CompanyUserStatus.SUSPENDED);
        entity.setSuspensionSource(SuspensionSource.GLOBAL_BLOCK);

        boolean transitioned = CompanyUserSuspension.applyGlobalBlock(entity);

        assertThat(transitioned).isFalse();
        assertThat(entity.getSuspensionSource()).isEqualTo(SuspensionSource.GLOBAL_BLOCK);
    }

    @Test
    void whenBlockedRemovedOrPending_thenLeavesRowUntouched() {
        for (CompanyUserStatus status : new CompanyUserStatus[]{
                CompanyUserStatus.BLOCKED, CompanyUserStatus.REMOVED, CompanyUserStatus.PENDING_INVITE}) {
            CompanyUserEntity entity = membership(status);

            boolean transitioned = CompanyUserSuspension.applyGlobalBlock(entity);

            assertThat(transitioned).as("status %s must not transition", status).isFalse();
            assertThat(entity.getStatus()).isEqualTo(status);
            assertThat(entity.getSuspensionSource()).isNull();
        }
    }

    @Test
    void whenNull_thenReturnsFalse() {
        assertThat(CompanyUserSuspension.applyGlobalBlock(null)).isFalse();
    }

    @Test
    void whenRelease_thenClearsProvenanceSoNoNonSuspendedRowKeepsIt() {
        CompanyUserEntity entity = membership(CompanyUserStatus.SUSPENDED);
        entity.setSuspensionSource(SuspensionSource.GLOBAL_BLOCK);

        CompanyUserSuspension.release(entity);

        assertThat(entity.getSuspensionSource())
                .as("leaving SUSPENDED (e.g. tenant remove -> REMOVED) must clear the source")
                .isNull();
        assertThat(entity.getStatus()).isEqualTo(CompanyUserStatus.SUSPENDED);
    }

    @Test
    void whenReleaseNull_thenNoOp() {
        CompanyUserSuspension.release(null);
    }
}
