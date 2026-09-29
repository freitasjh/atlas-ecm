package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantOrigin;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeGrantSeedManifest;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeGrantSeedManifestState;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.NodeGrantEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.NodeGrantSeedManifestEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantRepository;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantSeedManifestRepository;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NodeGrantSeedManifestIT extends AbstractIT {

    private static final UUID COMPANY_A = UUID.fromString("30000000-0000-4000-8000-000000000001");
    private static final UUID COMPANY_B = UUID.fromString("30000000-0000-4000-8000-000000000002");
    private static final LocalDateTime OBSERVED_AT = LocalDateTime.of(2026, 9, 24, 10, 0);
    private static final String SOURCE_MIGRATION = "V20260912006__backfill_root_grants.sql";

    @Autowired
    private NodeGrantSeedManifestRepository repository;

    @Autowired
    private NodeGrantRepository grantRepository;

    @BeforeEach
    void seedCompanies() {
        resetDatabase();
        insertCompany(COMPANY_A, "Manifest A", "manifest-a", "30000000000001");
        insertCompany(COMPANY_B, "Manifest B", "manifest-b", "30000000000002");
    }

    @Test
    @DisplayName("whenManifestEmpty_thenNoImplicitCaptureExists")
    void whenManifestEmpty_thenNoImplicitCaptureExists() {
        assertThat(repository.findAllByCompanyAndState(
                COMPANY_A, NodeGrantSeedManifestState.CAPTURED)).isEmpty();
        assertThat(manifestCount()).isZero();
    }

    @Test
    @DisplayName("whenLegacySeedCaptured_thenReplayIsNoOpAndManifestSurvivesGrantDelete")
    void whenLegacySeedCaptured_thenReplayIsNoOpAndManifestSurvivesGrantDelete() {
        UUID grantId = UUID.randomUUID();
        insertEveryoneGrant(grantId, COMPANY_A, GrantOrigin.LEGACY_SEED);
        NodeGrantSeedManifestEntity manifest = entity(capture(grantId, COMPANY_A, GrantOrigin.LEGACY_SEED));

        assertThat(repository.insertIfAbsent(manifest)).isOne();
        assertThat(repository.insertIfAbsent(manifest)).isZero();
        assertThat(manifestCount()).isOne();

        jdbcTemplate.update("DELETE FROM node_grant WHERE company_id = ? AND id = ?", COMPANY_A, grantId);

        assertThat(nodeGrantCount(grantId)).isZero();
        assertThat(repository.findByGrantIdAndCompany(COMPANY_A, grantId))
                .get()
                .extracting(NodeGrantSeedManifestEntity::getState)
                .isEqualTo(NodeGrantSeedManifestState.CAPTURED);
        Integer grantIdForeignKeys = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.key_column_usage kcu "
                        + "JOIN information_schema.referential_constraints rc "
                        + "ON rc.constraint_schema = kcu.constraint_schema "
                        + "AND rc.constraint_name = kcu.constraint_name "
                        + "WHERE kcu.table_schema = 'public' "
                        + "AND kcu.table_name = 'node_grant_seed_manifest' "
                        + "AND kcu.column_name = 'grant_id' "
                        + "AND rc.unique_constraint_name IN ("
                        + "SELECT constraint_name FROM information_schema.table_constraints "
                        + "WHERE table_schema = 'public' AND table_name = 'node_grant')",
                Integer.class);
        assertThat(grantIdForeignKeys).isZero();
    }

    @Test
    @DisplayName("whenManifestQueried_thenCompanyFilterIsMandatory")
    void whenManifestQueried_thenCompanyFilterIsMandatory() {
        UUID grantA = UUID.randomUUID();
        UUID grantB = UUID.randomUUID();
        assertThat(repository.insertIfAbsent(entity(capture(
                grantA, COMPANY_A, GrantOrigin.LEGACY_SEED)))).isOne();
        assertThat(repository.insertIfAbsent(entity(capture(
                grantB, COMPANY_B, GrantOrigin.LEGACY_SEED)))).isOne();

        assertThat(repository.findAllByCompanyAndState(
                COMPANY_A, NodeGrantSeedManifestState.CAPTURED))
                .extracting(NodeGrantSeedManifestEntity::getGrantId)
                .containsExactly(grantA);
        assertThat(repository.findByGrantIdAndCompany(COMPANY_B, grantA)).isEmpty();
    }

    @Test
    @DisplayName("whenGrantIsManualOrRootSeeder_thenManifestCaptureIsRejected")
    void whenGrantIsManualOrRootSeeder_thenManifestCaptureIsRejected() {
        UUID manualGrantId = UUID.randomUUID();
        UUID rootSeederGrantId = UUID.randomUUID();
        insertEveryoneGrant(manualGrantId, COMPANY_A, GrantOrigin.MANUAL);
        insertEveryoneGrant(rootSeederGrantId, COMPANY_A, GrantOrigin.ROOT_SEEDER);

        assertThatThrownBy(() -> capture(manualGrantId, COMPANY_A, GrantOrigin.MANUAL))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> capture(rootSeederGrantId, COMPANY_A, GrantOrigin.ROOT_SEEDER))
                .isInstanceOf(DomainException.class);
        assertThat(manifestCount()).isZero();
        assertThat(nodeGrantCount(manualGrantId)).isOne();
        assertThat(nodeGrantCount(rootSeederGrantId)).isOne();
    }

    @Test
    @DisplayName("whenOriginIsAmbiguous_thenManifestBlocksRevocationWithoutDeletingGrant")
    void whenOriginIsAmbiguous_thenManifestBlocksRevocationWithoutDeletingGrant() {
        UUID grantId = UUID.randomUUID();
        insertEveryoneGrant(grantId, COMPANY_A, null);
        NodeGrantSeedManifest manifest = capture(grantId, COMPANY_A, null);

        assertThat(manifest.getState()).isEqualTo(NodeGrantSeedManifestState.AMBIGUOUS);
        assertThat(repository.insertIfAbsent(entity(manifest))).isOne();
        assertThatThrownBy(() -> manifest.transitionTo(NodeGrantSeedManifestState.REVOKED, OBSERVED_AT))
                .isInstanceOf(DomainException.class);
        assertThat(nodeGrantCount(grantId)).isOne();
    }

    @Test
    @DisplayName("whenStateTransitionReplayed_thenIdempotentAndCompanyScoped")
    void whenStateTransitionReplayed_thenIdempotentAndCompanyScoped() {
        UUID grantId = UUID.randomUUID();
        repository.insertIfAbsent(entity(capture(grantId, COMPANY_A, GrantOrigin.LEGACY_SEED)));
        LocalDateTime restoredAt = OBSERVED_AT.plusHours(1);

        assertThat(repository.transitionState(
                COMPANY_A, grantId, NodeGrantSeedManifestState.CAPTURED,
                NodeGrantSeedManifestState.REVOKED, null)).isOne();
        assertThat(repository.transitionState(
                COMPANY_B, grantId, NodeGrantSeedManifestState.CAPTURED,
                NodeGrantSeedManifestState.REVOKED, null)).isZero();
        assertThat(repository.transitionState(
                COMPANY_A, grantId, NodeGrantSeedManifestState.REVOKED,
                NodeGrantSeedManifestState.RESTORED, restoredAt)).isOne();
        assertThat(repository.transitionState(
                COMPANY_A, grantId, NodeGrantSeedManifestState.REVOKED,
                NodeGrantSeedManifestState.RESTORED, restoredAt.plusHours(1))).isZero();

        NodeGrantSeedManifestEntity persisted = repository
                .findByGrantIdAndCompany(COMPANY_A, grantId)
                .orElseThrow();
        assertThat(persisted.getState()).isEqualTo(NodeGrantSeedManifestState.RESTORED);
        assertThat(persisted.getRestoredAt()).isEqualTo(restoredAt);
        assertThatThrownBy(() -> repository.transitionState(
                COMPANY_A, grantId, NodeGrantSeedManifestState.RESTORED,
                NodeGrantSeedManifestState.COMPENSATED, null))
                .isInstanceOf(DomainException.class);
    }

    /**
     * B8.1 review (Y-6): moved here from {@code TenantIsolationACLIT}, where the same property was
     * "proved" with a raw {@code COUNT(*)} over the two rows the test had just inserted - that
     * restates the Postgres unique constraint, not the application scoping. Here the same
     * {@code resource_id} is carried by two companies and the assertion goes through the
     * application repository, so it fails if {@code findByResource} ever drops the
     * {@code companyId} predicate (RF-SEC-04).
     */
    @Test
    @DisplayName("whenSameResourceIdInTwoCompanies_thenEachCompanySeesOnlyItsOwnGrant")
    void whenSameResourceIdInTwoCompanies_thenEachCompanySeesOnlyItsOwnGrant() {
        UUID sharedResourceId = UUID.fromString("30000000-0000-4000-8000-0000000000f1");
        UUID grantA = UUID.randomUUID();
        UUID grantB = UUID.randomUUID();
        insertSingleSubjectGrant(grantA, COMPANY_A, sharedResourceId, insertCompanyUser(COMPANY_A));
        insertSingleSubjectGrant(grantB, COMPANY_B, sharedResourceId, insertCompanyUser(COMPANY_B));

        assertThat(grantRepository.findByResource(COMPANY_A, ResourceType.FOLDER, sharedResourceId))
                .extracting(NodeGrantEntity::getId)
                .containsExactly(grantA);
        assertThat(grantRepository.findByResource(COMPANY_B, ResourceType.FOLDER, sharedResourceId))
                .extracting(NodeGrantEntity::getId)
                .containsExactly(grantB);
        assertThat(grantRepository.findByIdAndCompany(COMPANY_A, grantB))
                .as("a grant id of another company is unreachable through the company scope")
                .isEmpty();
    }

    private void insertSingleSubjectGrant(UUID grantId, UUID companyId, UUID resourceId,
                                          UUID companyUserId) {
        jdbcTemplate.update(
                "INSERT INTO node_grant "
                        + "(id, company_id, resource_type, resource_id, subject_user_id, level, grant_origin) "
                        + "VALUES (?, ?, 'FOLDER', ?, ?, 4, 'MANUAL')",
                grantId, companyId, resourceId, companyUserId);
    }

    private UUID insertCompanyUser(UUID companyId) {
        UUID userId = UUID.randomUUID();
        UUID companyUserId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                userId, userId + "@grant-scope.example.invalid", "Grant Scope User");
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                        + "VALUES (?, ?, ?, 'ACTIVE')",
                companyUserId, companyId, userId);
        return companyUserId;
    }

    private NodeGrantSeedManifest capture(UUID grantId, UUID companyId, GrantOrigin origin) {
        return NodeGrantSeedManifest.capture(
                grantId,
                companyId,
                ResourceType.FOLDER,
                UUID.randomUUID(),
                true,
                PermissionLevel.READ,
                origin,
                SOURCE_MIGRATION,
                OBSERVED_AT);
    }

    private NodeGrantSeedManifestEntity entity(NodeGrantSeedManifest manifest) {
        NodeGrantSeedManifestEntity entity = new NodeGrantSeedManifestEntity();
        entity.setGrantId(manifest.getGrantId());
        entity.setCompanyId(manifest.getCompanyId());
        entity.setResourceType(manifest.getResourceType());
        entity.setResourceId(manifest.getResourceId());
        entity.setSubjectEveryone(manifest.isSubjectEveryone());
        entity.setLevel(manifest.getLevel().value());
        entity.setSourceMigration(manifest.getSourceMigration());
        entity.setState(manifest.getState());
        entity.setCreatedAt(manifest.getCreatedAt());
        entity.setCapturedAt(manifest.getCapturedAt());
        entity.setRestoredAt(manifest.getRestoredAt());
        return entity;
    }

    private void insertEveryoneGrant(UUID grantId, UUID companyId, GrantOrigin origin) {
        jdbcTemplate.update(
                "INSERT INTO node_grant "
                        + "(id, company_id, resource_type, resource_id, subject_everyone, level, grant_origin) "
                        + "VALUES (?, ?, 'FOLDER', ?, TRUE, 1, ?)",
                grantId,
                companyId,
                UUID.randomUUID(),
                origin == null ? null : origin.name());
    }

    private int manifestCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant_seed_manifest", Integer.class);
        return count == null ? 0 : count;
    }

    private int nodeGrantCount(UUID grantId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE id = ?", Integer.class, grantId);
        return count == null ? 0 : count;
    }

    private void insertCompany(UUID id, String legalName, String slug, String document) {
        jdbcTemplate.update("INSERT INTO company "
                        + "(id, legal_name, trade_name, document, slug, status, type, main_email, "
                        + "address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                id,
                legalName,
                legalName,
                document,
                slug,
                legalName.toLowerCase().replace(' ', '.') + "@example.invalid");
    }
}
