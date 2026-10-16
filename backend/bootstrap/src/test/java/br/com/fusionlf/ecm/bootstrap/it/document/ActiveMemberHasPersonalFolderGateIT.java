package br.com.fusionlf.ecm.bootstrap.it.document;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * BE-16 (ADR-022 rev.3, INV-B1-3) — build gate: <strong>every ACTIVE membership has exactly one
 * personal folder</strong>.
 *
 * <p>It mirrors {@code TenantRootProvisioningGateIT}: the invariant "an ACTIVE member is reachable by
 * the personal area" is a data property that can only be observed against a real migrated
 * PostgreSQL, so it lives in Failsafe. The gate must fail <em>naming the company</em>, otherwise a
 * greenfield break is unactionable, and the offender dump is bounded while the count is exact so a
 * broken database cannot flood the CI log.</p>
 */
class ActiveMemberHasPersonalFolderGateIT extends AbstractIT {

    private static final int OFFENDER_LIMIT = 50;

    private static final UUID ROOT_ID = UUID.fromString("b0000000-0000-4000-8000-000000009002");

    private static final String GATE_QUERY = """
            SELECT c.slug
            FROM company_user cu
            JOIN company c ON c.id = cu.company_id
            WHERE cu.status = 'ACTIVE'
              AND (SELECT COUNT(*) FROM folders f
                   WHERE f.company_id = cu.company_id AND f.owner_company_user_id = cu.id) <> 1
            ORDER BY c.slug
            LIMIT ?
            """;

    private static final String GATE_COUNT_QUERY = """
            SELECT COUNT(*)
            FROM company_user cu
            WHERE cu.status = 'ACTIVE'
              AND (SELECT COUNT(*) FROM folders f
                   WHERE f.company_id = cu.company_id AND f.owner_company_user_id = cu.id) <> 1
            """;

    @BeforeEach
    void resetState() {
        resetDatabase();
        seedRoles();
    }

    @Test
    @DisplayName("TC-01: whenEveryActiveMemberHasExactlyOnePersonalFolder_thenGatePasses")
    void whenEveryActiveMemberHasOnePersonalFolder_thenGatePasses() {
        UUID companyId = insertCompany("personal-gate", "b0000000-0000-4000-8000-000000009001",
                "50000000000001");
        insertRoot(companyId, ROOT_ID);
        UUID membership = insertActiveMembership(companyId);
        insertPersonalFolder(companyId, membership);

        assertThat(tenantsInViolation()).isEmpty();
        assertThatCode(this::assertNoActiveMemberWithoutPersonalFolder).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("TC-02: whenAnActiveMemberHasNoPersonalFolder_thenGateFailsNamingTheCompany")
    void whenAnActiveMemberHasNoPersonalFolder_thenGateFailsNamingTheCompany() {
        UUID companyId = insertCompany("memberless-personal", "b0000000-0000-4000-8000-000000009011",
                "50000000000002");
        insertRoot(companyId, UUID.fromString("b0000000-0000-4000-8000-000000009012"));
        insertActiveMembership(companyId);

        List<String> violations = tenantsInViolation();
        assertThat(violations).containsExactly("memberless-personal");

        assertThatThrownBy(this::assertNoActiveMemberWithoutPersonalFolder)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("memberless-personal");
    }

    @Test
    @DisplayName("TC-03: whenAMembershipIsNotActive_thenItIsOutOfTheGate")
    void whenAMembershipIsNotActive_thenItIsOutOfTheGate() {
        UUID companyId = insertCompany("inactive-member", "b0000000-0000-4000-8000-000000009021",
                "50000000000003");
        insertRoot(companyId, UUID.fromString("b0000000-0000-4000-8000-000000009022"));
        // SUSPENDED membership has no personal folder and must not be counted
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                UUID.randomUUID(), "inactive-member@example.invalid", "Inactive Member");
        UUID userId = jdbcTemplate.queryForObject(
                "SELECT id FROM app_user WHERE email = 'inactive-member@example.invalid'", UUID.class);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status, suspension_source) "
                        + "VALUES (?, ?, ?, 'SUSPENDED', 'GLOBAL_BLOCK')",
                UUID.randomUUID(), companyId, userId);

        assertThat(tenantsInViolation()).isEmpty();
        assertThatCode(this::assertNoActiveMemberWithoutPersonalFolder).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("TC-04: whenTwoActiveMembersLackFolders_thenCountIsExactAndDumpIsBounded")
    void whenTwoActiveMembersLackFolders_thenCountIsExactAndDumpIsBounded() {
        UUID companyId = insertCompany("bulk-personal", "b0000000-0000-4000-8000-000000009031",
                "50000000000004");
        insertRoot(companyId, UUID.fromString("b0000000-0000-4000-8000-000000009032"));
        for (int i = 0; i < OFFENDER_LIMIT + 7; i++) {
            insertActiveMembership(companyId);
        }

        assertThat(totalActiveWithoutPersonalFolder()).isEqualTo(OFFENDER_LIMIT + 7);
        assertThat(tenantsInViolation()).hasSize(OFFENDER_LIMIT);
    }

    private void assertNoActiveMemberWithoutPersonalFolder() {
        long total = totalActiveWithoutPersonalFolder();
        if (total == 0) {
            return;
        }
        List<String> sample = tenantsInViolation();
        throw new IllegalStateException(
                "ACTIVE_MEMBER_WITHOUT_PERSONAL_FOLDER: " + total + " active membership(s) without a "
                        + "personal folder -> "
                        + (total > sample.size() ? "first " + sample.size() + " of " + total + ": " : "")
                        + sample);
    }

    private List<String> tenantsInViolation() {
        return jdbcTemplate.queryForList(GATE_QUERY, String.class, OFFENDER_LIMIT);
    }

    private long totalActiveWithoutPersonalFolder() {
        Long count = jdbcTemplate.queryForObject(GATE_COUNT_QUERY, Long.class);
        return count == null ? 0L : count;
    }

    private void seedRoles() {
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                + "('PLATFORM_ADMIN', 'PLATFORM', 'Platform administrator'), "
                + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator'), "
                + "('COMPANY_MEMBER', 'COMPANY', 'Company member') ON CONFLICT (code) DO NOTHING");
    }

    private UUID insertCompany(String slug, String id, String document) {
        UUID companyId = UUID.fromString(id);
        jdbcTemplate.update("INSERT INTO company "
                        + "(id, legal_name, trade_name, document, slug, status, type, main_email, "
                        + "address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                companyId, "Gate " + slug, "Gate " + slug, document, slug, slug + "@example.invalid");
        return companyId;
    }

    private void insertRoot(UUID companyId, UUID rootId) {
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, FALSE)",
                rootId, companyId, "/" + rootId + "/");
    }

    private UUID insertActiveMembership(UUID companyId) {
        UUID userId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                userId, userId + "@example.invalid", "Member " + userId);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                + "VALUES (?, ?, ?, 'ACTIVE')", membershipId, companyId, userId);
        return membershipId;
    }

    private void insertPersonalFolder(UUID companyId, UUID membershipId) {
        UUID folderId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "owner_company_user_id, inherit_permissions) "
                        + "VALUES (?, ?, ?, 'CUSTOM', ?, ?, 1, ?, FALSE)",
                folderId, companyId, rootOf(companyId), "Meus Documentos \u00b7 " + membershipId,
                "/" + rootOf(companyId) + "/" + folderId + "/", membershipId);
    }

    private UUID rootOf(UUID companyId) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM folders WHERE company_id = ? AND code = 'ROOT'", UUID.class, companyId);
    }
}
