package br.com.fusionlf.ecm.bootstrap.it.document;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.identity.api.events.TenantMembershipActivated;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * BE-08 (ADR-022 rev.3, RF-03) — the personal folder is materialised by the
 * {@code TenantMembershipActivated} listener in the producer's transaction.
 *
 * <p>The listener and the provisioner are exercised on the real Spring context and the real
 * database, through the real event bus. The transaction shape is the subject: the provisioning joins
 * the publisher's transaction ({@code MANDATORY}), the marker and the folder commit together, and a
 * failure rolls them back with the membership.</p>
 */
class PersonalFolderProvisioningIT extends AbstractIT {

    private static final UUID COMPANY_ID = UUID.fromString("b0000000-0000-4000-8000-000000008001");
    private static final UUID ROOT_ID = UUID.fromString("b0000000-0000-4000-8000-000000008002");

    @Autowired
    private ApplicationEventPublisher publisher;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void resetState() {
        resetDatabase();
        seedCompanyWithRoot();
    }

    @Test
    @DisplayName("TC-01: whenTheMembershipActivationIsPublished_thenOneFolderAndTheOwnerGrantAreWritten")
    void whenTheMembershipActivationIsPublished_thenOneFolderAndTheOwnerGrantAreWritten() {
        UUID membershipId = insertActiveMembership();

        inTransaction(() -> publisher.publishEvent(new TenantMembershipActivated(COMPANY_ID, membershipId, null)));

        assertThat(personalFolderCount(membershipId)).isOne();
        UUID folderId = personalFolderId(membershipId);
        assertThat(jdbcTemplate.queryForObject("SELECT parent_id FROM folders WHERE id = ?", UUID.class, folderId))
                .isEqualTo(ROOT_ID);
        assertThat(jdbcTemplate.queryForObject("SELECT inherit_permissions FROM folders WHERE id = ?",
                Boolean.class, folderId)).isFalse();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_id = ? "
                        + "AND subject_user_id = ? AND level = 4 AND grant_origin IS NULL",
                Integer.class, COMPANY_ID, folderId, membershipId)).isOne();
    }

    @Test
    @DisplayName("TC-02: whenTheSameActivationIsRedelivered_thenItIsANoOp")
    void whenTheSameActivationIsRedelivered_thenItIsANoOp() {
        UUID membershipId = insertActiveMembership();
        TenantMembershipActivated event = new TenantMembershipActivated(COMPANY_ID, membershipId, null);

        inTransaction(() -> {
            publisher.publishEvent(event);
            publisher.publishEvent(event);
        });

        assertThat(personalFolderCount(membershipId)).isOne();
    }

    @Test
    @DisplayName("TC-03: whenTheActivationIsPublishedOutsideATransaction_thenItFailsClosed")
    void whenTheActivationIsPublishedOutsideATransaction_thenItFailsClosed() {
        UUID membershipId = insertActiveMembership();

        assertThatThrownBy(() -> publisher.publishEvent(
                new TenantMembershipActivated(COMPANY_ID, membershipId, null)))
                .isInstanceOf(RuntimeException.class);

        assertThat(personalFolderCount(membershipId)).isZero();
    }

    @Test
    @DisplayName("TC-04: whenTheProducerRollsBack_thenTheFolderIsRolledBackToo")
    void whenTheProducerRollsBack_thenTheFolderIsRolledBackToo() {
        UUID membershipId = insertActiveMembership();

        assertThatThrownBy(() -> inTransaction(() -> {
            publisher.publishEvent(new TenantMembershipActivated(COMPANY_ID, membershipId, null));
            throw new IllegalStateException("producer failure");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(personalFolderCount(membershipId)).isZero();
    }

    private void inTransaction(Runnable action) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> action.run());
    }

    private long personalFolderCount(UUID membershipId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM folders WHERE company_id = ? AND owner_company_user_id = ?",
                Long.class, COMPANY_ID, membershipId);
        return count == null ? 0L : count;
    }

    private UUID personalFolderId(UUID membershipId) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM folders WHERE company_id = ? AND owner_company_user_id = ?",
                UUID.class, COMPANY_ID, membershipId);
    }

    private void seedCompanyWithRoot() {
        jdbcTemplate.update("INSERT INTO company "
                        + "(id, legal_name, trade_name, document, slug, status, type, main_email, "
                        + "address_json, timezone, locale, settings) "
                        + "VALUES (?, 'Provisioning Co', 'Provisioning Co', '50000000000011', "
                        + "'personal-provisioning', 'ACTIVE', 'LEGAL_ENTITY', "
                        + "'provisioning@example.invalid', '{}'::jsonb, 'America/Sao_Paulo', 'pt_BR', "
                        + "'{}'::jsonb)", COMPANY_ID);
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, FALSE)",
                ROOT_ID, COMPANY_ID, "/" + ROOT_ID + "/");
    }

    private UUID insertActiveMembership() {
        UUID userId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                userId, userId + "@example.invalid", "Member " + userId);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                + "VALUES (?, ?, ?, 'ACTIVE')", membershipId, COMPANY_ID, userId);
        return membershipId;
    }
}
