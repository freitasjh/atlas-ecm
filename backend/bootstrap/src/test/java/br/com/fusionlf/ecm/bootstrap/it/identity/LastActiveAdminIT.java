package br.com.fusionlf.ecm.bootstrap.it.identity;

import br.com.fusionlf.ecm.accesscontrol.api.service.RootGrantSeeder;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.sql.Timestamp;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Bug {@code acl-last-admin-removable} (P0, child of {@code acl-secure-by-default}) — the
 * last-active-admin rule existed only on the role-rewrite path ({@code update}), so
 * {@code block} and {@code remove} could strip a tenant of its only ACTIVE
 * {@code COMPANY_ADMIN}. A tenant with zero active administrators has no in-product repair:
 * every later {@code RootGrantSeeder} call fails closed with
 * {@code "Root seed requires an active company administrator"}.
 *
 * <p>Real {@code CompanyUserService} and real {@code RootGrantSeeder}, JDBC-seeded rows, real
 * filter chain, real PostgreSQL 16 (Testcontainers). No mocks. Every state assertion reads the
 * database directly — never the response body — so a refused write cannot hide behind a body
 * that merely looks right.</p>
 *
 * <p>Each test owns a distinct company so no method can leak state into another.</p>
 */
class LastActiveAdminIT extends AbstractIT {

    @Autowired
    private RootGrantSeeder rootGrantSeeder;

    private static final String ADMIN_ROLE = "COMPANY_ADMIN";

    @BeforeEach
    void seedRoles() {
        resetDatabase();
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                + "('PLATFORM_ADMIN', 'PLATFORM', 'Platform administrator'), "
                + "('PLATFORM_SUPPORT', 'PLATFORM', 'Platform support'), "
                + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator'), "
                + "('COMPANY_MEMBER', 'COMPANY', 'Company member') ON CONFLICT (code) DO NOTHING");
    }

    // ── (a) block on the last active admin ────────────────────────────────────────────────

    @Test
    @DisplayName("block the last ACTIVE COMPANY_ADMIN -> 409 and the membership row is untouched")
    void whenBlockingLastActiveAdmin_then409AndDatabaseUntouched() throws Exception {
        UUID companyId = UUID.fromString("d0000000-0000-4000-8000-0000000000a1");
        UUID admin = seedAdmin(companyId, "a-block@example.invalid");

        mockMvc.perform(post("/internal/company-users/" + admin + "/block")
                        .header("Authorization", bearerForCompany(admin, companyId, "COMPANY_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"self block\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("LAST_COMPANY_ADMIN_REQUIRED"))
                .andExpect(jsonPath("$.status").value(409));

        assertThat(statusOf(admin)).isEqualTo("ACTIVE");
        assertThat(blockedAtOf(admin)).isNull();
        assertThat(activeAdminCount(companyId)).isOne();
    }

    // ── (b) remove on the last active admin ───────────────────────────────────────────────

    @Test
    @DisplayName("remove the last ACTIVE COMPANY_ADMIN -> 409 and the membership row is untouched")
    void whenRemovingLastActiveAdmin_then409AndDatabaseUntouched() throws Exception {
        UUID companyId = UUID.fromString("d0000000-0000-4000-8000-0000000000b1");
        UUID admin = seedAdmin(companyId, "a-remove@example.invalid");

        mockMvc.perform(delete("/internal/company-users/" + admin)
                        .header("Authorization", bearerForCompany(admin, companyId, "COMPANY_ADMIN")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("LAST_COMPANY_ADMIN_REQUIRED"))
                .andExpect(jsonPath("$.status").value(409));

        assertThat(statusOf(admin)).isEqualTo("ACTIVE");
        assertThat(activeAdminCount(companyId)).isOne();
    }

    // ── (4) rollback proof: `remove` must not leave a mutilated membership ───────────────

    @Test
    @DisplayName("refused remove leaves invite_token_hash / invite_expires_at intact (no half-mutation)")
    void whenRemovingLastActiveAdmin_thenInviteTokenAndExpirySurvive() throws Exception {
        UUID companyId = UUID.fromString("d0000000-0000-4000-8000-0000000000c1");
        UUID admin = seedAdmin(companyId, "a-token@example.invalid");
        String tokenHash = "e".repeat(64);
        Timestamp expiresAt = Timestamp.valueOf("2031-01-02 03:04:05");
        jdbcTemplate.update("UPDATE company_user SET invite_token_hash = ?, invite_expires_at = ? WHERE id = ?",
                tokenHash, expiresAt, admin);

        mockMvc.perform(delete("/internal/company-users/" + admin)
                        .header("Authorization", bearerForCompany(admin, companyId, "COMPANY_ADMIN")))
                .andExpect(status().isConflict());

        assertThat(statusOf(admin)).isEqualTo("ACTIVE");
        assertThat(inviteTokenHashOf(admin)).isEqualTo(tokenHash);
        assertThat(inviteExpiresAtOf(admin)).isEqualTo(expiresAt);
    }

    // ── (5) the refused operation publishes no membership event ───────────────────────────
    //
    // CompanyMembershipBlocked/Removed are consumed by MembershipGrantRevocationListener, which
    // writes a processed_event row in the same transaction. No row => no event was published.

    @Test
    @DisplayName("refused block/remove publish no CompanyMembershipBlocked/Removed event")
    void whenRefused_thenNoMembershipEventPublished() throws Exception {
        UUID companyId = UUID.fromString("d0000000-0000-4000-8000-0000000000d1");
        UUID admin = seedAdmin(companyId, "a-event@example.invalid");
        String bearer = bearerForCompany(admin, companyId, "COMPANY_ADMIN");

        mockMvc.perform(post("/internal/company-users/" + admin + "/block")
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"refused\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(delete("/internal/company-users/" + admin)
                        .header("Authorization", bearer))
                .andExpect(status().isConflict());

        assertThat(revocationEventCount(admin)).isZero();
    }

    // ── (c) mandatory negative: an admin that is NOT the last may still be blocked/removed ─

    @Test
    @DisplayName("block an admin that is NOT the last -> 200 and the row really changes")
    void whenBlockingAdminThatIsNotTheLast_then200AndDatabaseUpdated() throws Exception {
        UUID companyId = UUID.fromString("d0000000-0000-4000-8000-0000000000c2");
        UUID admin1 = seedAdmin(companyId, "a-two-1@example.invalid");
        UUID admin2 = seedAdmin(companyId, "a-two-2@example.invalid");

        mockMvc.perform(post("/internal/company-users/" + admin2 + "/block")
                        .header("Authorization", bearerForCompany(admin1, companyId, admin1, "COMPANY_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"not the last\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));

        assertThat(statusOf(admin2)).isEqualTo("BLOCKED");
        assertThat(blockedAtOf(admin2)).isNotNull();
        assertThat(statusOf(admin1)).isEqualTo("ACTIVE");
        assertThat(activeAdminCount(companyId)).isOne();
    }

    @Test
    @DisplayName("remove an admin that is NOT the last -> 204 and the row really changes")
    void whenRemovingAdminThatIsNotTheLast_then204AndDatabaseUpdated() throws Exception {
        UUID companyId = UUID.fromString("d0000000-0000-4000-8000-0000000000d2");
        UUID admin1 = seedAdmin(companyId, "a-two-3@example.invalid");
        UUID admin2 = seedAdmin(companyId, "a-two-4@example.invalid");

        mockMvc.perform(delete("/internal/company-users/" + admin2)
                        .header("Authorization", bearerForCompany(admin1, companyId, admin1, "COMPANY_ADMIN")))
                .andExpect(status().isNoContent());

        assertThat(statusOf(admin2)).isEqualTo("REMOVED");
        assertThat(activeAdminCount(companyId)).isOne();
    }

    // ── (d) two active admins: first block passes, the second is refused ───────────────────

    @Test
    @DisplayName("two ACTIVE admins -> the first block passes and the second is refused")
    void whenTwoActiveAdmins_thenOnlyTheSecondBlockIsRefused() throws Exception {
        UUID companyId = UUID.fromString("d0000000-0000-4000-8000-0000000000e1");
        UUID admin1 = seedAdmin(companyId, "a-step-1@example.invalid");
        UUID admin2 = seedAdmin(companyId, "a-step-2@example.invalid");
        String bearer = bearerForCompany(admin1, companyId, admin1, "COMPANY_ADMIN");

        mockMvc.perform(post("/internal/company-users/" + admin2 + "/block")
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"step 1\"}"))
                .andExpect(status().isOk());
        assertThat(activeAdminCount(companyId)).isOne();

        // admin2 is now the ONLY active administrator, so this one must be refused
        mockMvc.perform(post("/internal/company-users/" + admin1 + "/block")
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"step 2\"}"))
                .andExpect(status().isConflict());

        assertThat(statusOf(admin1)).isEqualTo("ACTIVE");
        assertThat(activeAdminCount(companyId)).isOne();
    }

    // ── (e) the effect this bug produced: a seed against an admin-less tenant ─────────────

    @Test
    @DisplayName("a tenant with no ACTIVE COMPANY_ADMIN makes the root seed fail closed")
    void whenTenantHasNoActiveAdmin_thenRootSeedFailsClosed() {
        UUID companyId = UUID.fromString("d0000000-0000-4000-8000-0000000000f1");
        UUID member = seedMember(companyId, "a-plain@example.invalid");
        insertRoot(companyId, member);

        assertThat(activeAdminCount(companyId)).isZero();

        assertThatThrownBy(() -> rootGrantSeeder.seedRoot(companyId, member))
                .isInstanceOf(DomainException.class)
                .hasMessage("Root seed requires an active company administrator");
    }

    @Test
    @DisplayName("after a refused block the tenant still has its administrator, so the seed still runs")
    void whenLastAdminSurvivesRefusedBlock_thenRootSeedStillSucceeds() throws Exception {
        UUID companyId = UUID.fromString("d0000000-0000-4000-8000-0000000000f2");
        UUID admin = seedAdmin(companyId, "a-seed-ok@example.invalid");
        insertRoot(companyId, admin);

        mockMvc.perform(post("/internal/company-users/" + admin + "/block")
                        .header("Authorization", bearerForCompany(admin, companyId, admin, "COMPANY_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"must be refused\"}"))
                .andExpect(status().isConflict());

        assertThatCode(() -> rootGrantSeeder.seedRoot(companyId, admin)).doesNotThrowAnyException();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = (SELECT id FROM folders WHERE company_id = ? AND code = 'ROOT') "
                        + "AND subject_user_id = ? AND level = 4",
                Integer.class, companyId, companyId, admin)).isOne();
    }

    // ── helpers ───────────────────────────────────────────────────────────────────────────

    private UUID seedAdmin(UUID companyId, String email) {
        UUID membershipId = seedMembership(companyId, email, "ACTIVE");
        jdbcTemplate.update("INSERT INTO company_user_role (company_user_id, role_id) "
                + "SELECT ?, id FROM role WHERE code = ? ON CONFLICT DO NOTHING", membershipId, ADMIN_ROLE);
        return membershipId;
    }

    private UUID seedMember(UUID companyId, String email) {
        UUID membershipId = seedMembership(companyId, email, "ACTIVE");
        jdbcTemplate.update("INSERT INTO company_user_role (company_user_id, role_id) "
                + "SELECT ?, id FROM role WHERE code = 'COMPANY_MEMBER' ON CONFLICT DO NOTHING", membershipId);
        return membershipId;
    }

    private UUID seedMembership(UUID companyId, String email, String status) {
        insertCompany(companyId);
        UUID userId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                userId, email, "Seeded " + email);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES (?, ?, ?, ?)",
                membershipId, companyId, userId, status);
        return membershipId;
    }

    private void insertCompany(UUID companyId) {
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb) ON CONFLICT DO NOTHING",
                companyId, "LastAdmin " + companyId, "LastAdmin " + companyId,
                "8" + companyId.toString().replace("-", "").substring(0, 12),
                "lastadmin-" + companyId.toString().substring(0, 8),
                "lastadmin-" + companyId.toString().substring(0, 8) + "@example.invalid");
    }

    private void insertRoot(UUID companyId, UUID creatorMembershipId) {
        UUID creatorUserId = jdbcTemplate.queryForObject(
                "SELECT user_id FROM company_user WHERE id = ?", UUID.class, creatorMembershipId);
        UUID rootId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions, created_by) VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, FALSE, ?)",
                rootId, companyId, "/" + rootId + "/", creatorUserId);
    }

    private String statusOf(UUID membershipId) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM company_user WHERE id = ?", String.class, membershipId);
    }

    private Timestamp blockedAtOf(UUID membershipId) {
        return jdbcTemplate.queryForObject(
                "SELECT blocked_at FROM company_user WHERE id = ?", Timestamp.class, membershipId);
    }

    private String inviteTokenHashOf(UUID membershipId) {
        return jdbcTemplate.queryForObject(
                "SELECT invite_token_hash FROM company_user WHERE id = ?", String.class, membershipId);
    }

    private Timestamp inviteExpiresAtOf(UUID membershipId) {
        return jdbcTemplate.queryForObject(
                "SELECT invite_expires_at FROM company_user WHERE id = ?", Timestamp.class, membershipId);
    }

    private int activeAdminCount(UUID companyId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT cu.id) FROM company_user cu "
                        + "JOIN company_user_role cur ON cur.company_user_id = cu.id "
                        + "JOIN role r ON r.id = cur.role_id "
                        + "JOIN app_user u ON u.id = cu.user_id "
                        + "WHERE cu.company_id = ? AND cu.status = 'ACTIVE' AND u.status = 'ACTIVE' "
                        + "AND r.code = ?",
                Integer.class, companyId, ADMIN_ROLE);
        return count == null ? 0 : count;
    }

    private int revocationEventCount(UUID membershipId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM processed_event WHERE consumer = 'acl-revocation' AND idempotency_key = ?",
                Integer.class, membershipId + ":membership:blocked:v1");
        Integer removed = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM processed_event WHERE consumer = 'acl-revocation' AND idempotency_key = ?",
                Integer.class, membershipId + ":membership:removed:v1");
        return (count == null ? 0 : count) + (removed == null ? 0 : removed);
    }
}
