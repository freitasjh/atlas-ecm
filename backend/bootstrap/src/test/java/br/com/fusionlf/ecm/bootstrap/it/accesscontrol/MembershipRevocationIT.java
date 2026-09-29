package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.identity.api.service.CompanyUserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * B6.3 / RF-SEC-16, RF-SEC-17 / SEC-16 — membership removed/blocked denies the
 * <b>next request</b> (request-time {@code ACTIVE} check) and keeps the grant
 * rows <b>dormant</b>: there is no automatic purge in this delivery. Reactivation
 * re-evaluates the existing rows without any implicit grant.
 */
class MembershipRevocationIT extends AbstractIT {

    private static final UUID OTHER_COMPANY = UUID.fromString("e4000000-0000-4000-8000-0000000000c1");
    private static final UUID OTHER_USER = UUID.fromString("e4000000-0000-4000-8000-0000000000c2");
    private static final UUID OTHER_MEMBERSHIP = UUID.fromString("e4000000-0000-4000-8000-0000000000c3");
    private static final UUID OTHER_FOLDER = UUID.fromString("e4000000-0000-4000-8000-0000000000c4");
    private static final UUID OTHER_DOC = UUID.fromString("e4000000-0000-4000-8000-0000000000c5");

    @Autowired
    private CompanyUserService companyUserService;

    @BeforeEach
    void seed() {
        seedSecureAclFixture();
        seedOtherTenant();
    }

    @AfterEach
    void clearContext() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("whenMembershipBlocked_thenNextRequestDeniedAndGrantsStayDormant")
    void whenMembershipBlocked_thenNextRequestDeniedAndGrantsStayDormant() throws Exception {
        asCompanyAdmin();
        assertThat(directLevelForMember()).isEqualTo(PermissionLevel.READ);

        companyUserService.block(FIXTURE_MEMBER_MEMBERSHIP, "policy violation reported by audit");

        // the next request is denied: the event is not authority, the status is
        assertGeneric404(() -> requireMemberRead());
        // dormant rows: retained, not purged
        assertThat(dormantGrantRows(FIXTURE_COMPANY, FIXTURE_DRAFT, FIXTURE_MEMBER_MEMBERSHIP)).isEqualTo(1);
        assertThat(processedCountFor(FIXTURE_MEMBER_MEMBERSHIP, "blocked")).isEqualTo(1);
    }

    @Test
    @DisplayName("whenMembershipRemoved_thenNextRequestDeniedAndGrantsStayDormant")
    void whenMembershipRemoved_thenNextRequestDeniedAndGrantsStayDormant() throws Exception {
        asCompanyAdmin();
        assertThat(directLevelForMember()).isEqualTo(PermissionLevel.READ);

        companyUserService.remove(FIXTURE_MEMBER_MEMBERSHIP);

        assertGeneric404(() -> requireMemberRead());
        assertThat(dormantGrantRows(FIXTURE_COMPANY, FIXTURE_DRAFT, FIXTURE_MEMBER_MEMBERSHIP)).isEqualTo(1);
        assertThat(processedCountFor(FIXTURE_MEMBER_MEMBERSHIP, "removed")).isEqualTo(1);
    }

    @Test
    @DisplayName("whenMembershipReactivated_thenDormantGrantBecomesEffectiveWithoutNewGrant")
    void whenMembershipReactivated_thenDormantGrantBecomesEffectiveWithoutNewGrant() throws Exception {
        asCompanyAdmin();
        companyUserService.block(FIXTURE_MEMBER_MEMBERSHIP, "temporary");
        assertGeneric404(() -> requireMemberRead());
        int before = dormantGrantRows(FIXTURE_COMPANY, FIXTURE_DRAFT, FIXTURE_MEMBER_MEMBERSHIP);

        companyUserService.unblock(FIXTURE_MEMBER_MEMBERSHIP);

        assertThat(directLevelForMember()).isEqualTo(PermissionLevel.READ);
        assertThat(dormantGrantRows(FIXTURE_COMPANY, FIXTURE_DRAFT, FIXTURE_MEMBER_MEMBERSHIP)).isEqualTo(before);
    }

    @Test
    @DisplayName("whenMembershipOfOtherTenantRemoved_thenGrantsOfBothTenantsUntouched")
    void whenMembershipOfOtherTenantRemoved_thenGrantsOfBothTenantsUntouched() throws Exception {
        asOtherTenantAdmin();

        companyUserService.remove(OTHER_MEMBERSHIP);

        assertGeneric404(() -> requireOtherTenantRead());
        // no purge anywhere, in any tenant
        assertThat(dormantGrantRows(OTHER_COMPANY, OTHER_DOC, OTHER_MEMBERSHIP)).isEqualTo(1);
        assertThat(dormantGrantRows(FIXTURE_COMPANY, FIXTURE_DRAFT, FIXTURE_MEMBER_MEMBERSHIP)).isEqualTo(1);
    }

    @Test
    @DisplayName("whenMembershipBlocked_thenProcessedKeyCarriesNoPii")
    void whenMembershipBlocked_thenProcessedKeyCarriesNoPii() throws Exception {
        asCompanyAdmin();

        companyUserService.block(FIXTURE_MEMBER_MEMBERSHIP, "policy violation reported by audit");

        String key = jdbcTemplate.queryForObject(
                "SELECT idempotency_key FROM processed_event WHERE consumer = 'acl-revocation' "
                        + "AND idempotency_key LIKE ?", String.class, "%:membership:blocked:v1");
        assertThat(key).isEqualTo(FIXTURE_MEMBER_MEMBERSHIP + ":membership:blocked:v1");
        assertThat(key).doesNotContain("@").doesNotContain("violation").doesNotContain("audit");
    }

    private void asCompanyAdmin() {
        CompanyContext.set(FIXTURE_COMPANY, FIXTURE_ADMIN_USER, FIXTURE_ADMIN_MEMBERSHIP, List.of("COMPANY_ADMIN"));
    }

    private void asOtherTenantAdmin() {
        CompanyContext.set(OTHER_COMPANY, OTHER_USER, OTHER_MEMBERSHIP, List.of("COMPANY_ADMIN"));
    }

    private PermissionLevel directLevelForMember() {
        return aclGate.load(
                new NodeSubject(FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, List.of()),
                ResourceType.DOCUMENT, FIXTURE_DRAFT,
                List.of(new PathNode(FIXTURE_FOLDER, 1, true), new PathNode(FIXTURE_ROOT, 0, false)))
                .level();
    }

    private void requireOtherTenantRead() {
        aclGate.require(new NodeSubject(OTHER_COMPANY, OTHER_MEMBERSHIP, List.of()),
                ResourceType.DOCUMENT, OTHER_DOC, List.of(), PermissionLevel.READ);
    }

    private void requireMemberRead() {
        aclGate.require(
                new NodeSubject(FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, List.of()),
                ResourceType.DOCUMENT, FIXTURE_DRAFT,
                List.of(new PathNode(FIXTURE_FOLDER, 1, true), new PathNode(FIXTURE_ROOT, 0, false)),
                PermissionLevel.READ);
    }

    /**
     * A non-ACTIVE membership is denied as a generic 404 (anti-oracle): the caller
     * cannot tell "no grant" from "membership not ACTIVE".
     */
    private void assertGeneric404(ThrowingRunnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BaseException.class, error -> {
            assertThat(error.getHttpStatus().value()).isEqualTo(404);
            assertThat(error.getMessage()).isEqualTo("Resource not found");
        });
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Throwable;
    }

    private int dormantGrantRows(UUID companyId, UUID resourceId, UUID companyUserId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'DOCUMENT' "
                        + "AND resource_id = ? AND subject_user_id = ?",
                Integer.class, companyId, resourceId, companyUserId);
        return count == null ? 0 : count;
    }

    private int processedCountFor(UUID companyUserId, String action) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM processed_event WHERE consumer = 'acl-revocation' "
                        + "AND idempotency_key = ?",
                Integer.class, companyUserId + ":membership:" + action + ":v1");
        return count == null ? 0 : count;
    }

    private void seedOtherTenant() {
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                OTHER_COMPANY, "Other Tenant", "Other Tenant", "90000000000009", "other-tenant",
                "other-tenant@example.invalid");
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                OTHER_USER, "other-tenant-admin@example.invalid", "Other Tenant Admin");
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                + "VALUES (?, ?, ?, 'ACTIVE')", OTHER_MEMBERSHIP, OTHER_COMPANY, OTHER_USER);
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, FALSE)",
                OTHER_FOLDER, OTHER_COMPANY, "/" + OTHER_FOLDER + "/");
        jdbcTemplate.update("INSERT INTO documents (id, company_id, parent_folder_id, title, status, "
                + "inherit_permissions) VALUES (?, ?, ?, ?, 'DRAFT', FALSE)", OTHER_DOC, OTHER_COMPANY,
                OTHER_FOLDER, "Other Tenant DRAFT");
        jdbcTemplate.update("INSERT INTO node_grant "
                        + "(company_id, resource_type, resource_id, subject_user_id, level) "
                        + "VALUES (?, 'DOCUMENT', ?, ?, 1)",
                OTHER_COMPANY, OTHER_DOC, OTHER_MEMBERSHIP);
    }
}
