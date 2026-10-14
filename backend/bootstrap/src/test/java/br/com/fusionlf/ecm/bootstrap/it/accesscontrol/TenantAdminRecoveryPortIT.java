package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.exception.RecoveryPreconditionFailedException;
import br.com.fusionlf.ecm.identity.api.exception.UserAlreadyExistsException;
import br.com.fusionlf.ecm.identity.api.service.TenantAdminRecoveryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TenantAdminRecoveryPortIT extends AbstractIT {

    private static final UUID TENANT_WIPED = UUID.fromString("e4000000-0000-4000-8000-000000000001");
    private static final UUID TENANT_WIPED_ROOT = UUID.fromString("e4000000-0000-4000-8000-0000000000f1");
    private static final UUID TENANT_WIPED_EX_ADMIN_USER = UUID.fromString("e4000000-0000-4000-8000-0000000000a1");
    private static final UUID TENANT_WIPED_EX_ADMIN = UUID.fromString("e4000000-0000-4000-8000-0000000000c1");
    private static final UUID TENANT_WIPED_NOMINEE = UUID.fromString("e4000000-0000-4000-8000-0000000000a2");
    private static final UUID TENANT_WIPED_MEMBER_USER = UUID.fromString("e4000000-0000-4000-8000-0000000000a3");
    private static final UUID TENANT_WIPED_MEMBER = UUID.fromString("e4000000-0000-4000-8000-0000000000c3");

    private static final UUID TENANT_HEALTHY = UUID.fromString("e5000000-0000-4000-8000-000000000001");
    private static final UUID TENANT_HEALTHY_ROOT = UUID.fromString("e5000000-0000-4000-8000-0000000000f1");
    private static final UUID TENANT_HEALTHY_ADMIN_USER = UUID.fromString("e5000000-0000-4000-8000-0000000000a1");
    private static final UUID TENANT_HEALTHY_ADMIN = UUID.fromString("e5000000-0000-4000-8000-0000000000c1");
    private static final UUID TENANT_HEALTHY_NOMINEE = UUID.fromString("e5000000-0000-4000-8000-0000000000a2");

    private static final UUID RECOVERED_BY = UUID.fromString("e6000000-0000-4000-8000-0000000000a1");

    @Autowired
    private TenantAdminRecoveryPort recoveryPort;

    @BeforeEach
    void seedSyntheticTenants() {
        resetDatabase();
        seedRoles();
        insertCompany(TENANT_WIPED, "Tenant Apagado Port", "tenant-apagado-port", "11122233344");
        insertRoot(TENANT_WIPED, TENANT_WIPED_ROOT);
        insertUser(TENANT_WIPED_EX_ADMIN_USER, "ex.admin@apagado.local", "Ex Admin", null, "BLOCKED_GLOBAL");
        insertMembership(TENANT_WIPED_EX_ADMIN, TENANT_WIPED, TENANT_WIPED_EX_ADMIN_USER, "SUSPENDED");
        insertRoleLink(TENANT_WIPED_EX_ADMIN, "COMPANY_ADMIN");
        insertDormantGrant(TENANT_WIPED, TENANT_WIPED_ROOT, TENANT_WIPED_EX_ADMIN, TENANT_WIPED_EX_ADMIN_USER);
        insertUser(TENANT_WIPED_NOMINEE, "nominee@apagado.local", "Nominee", null, "ACTIVE");
        insertUser(TENANT_WIPED_MEMBER_USER, "member@apagado.local", "Member", null, "ACTIVE");
        insertMembership(TENANT_WIPED_MEMBER, TENANT_WIPED, TENANT_WIPED_MEMBER_USER, "ACTIVE");
        insertRoleLink(TENANT_WIPED_MEMBER, "COMPANY_MEMBER");

        insertCompany(TENANT_HEALTHY, "Tenant Saudavel Port", "tenant-saudavel-port", "55566677788");
        insertRoot(TENANT_HEALTHY, TENANT_HEALTHY_ROOT);
        insertUser(TENANT_HEALTHY_ADMIN_USER, "admin@saudavel.local", "Admin", null, "ACTIVE");
        insertMembership(TENANT_HEALTHY_ADMIN, TENANT_HEALTHY, TENANT_HEALTHY_ADMIN_USER, "ACTIVE");
        insertRoleLink(TENANT_HEALTHY_ADMIN, "COMPANY_ADMIN");
        insertDormantGrant(TENANT_HEALTHY, TENANT_HEALTHY_ROOT, TENANT_HEALTHY_ADMIN, TENANT_HEALTHY_ADMIN_USER);
        insertUser(TENANT_HEALTHY_NOMINEE, "nominee@saudavel.local", "Nominee", null, "ACTIVE");

        insertUser(RECOVERED_BY, "platform@recovery.local", "Platform", null, "ACTIVE");
    }

    @Test
    @DisplayName("TC-1: tenant sem admin ativo -> nominate instala admin ACTIVE e o grant de raiz nasce pelo listener existente")
    void whenTenantHasZeroActiveAdmins_thenNominateInstallsAdminAndRootGrant() {
        assertThat(activeAdminCount(TENANT_WIPED)).isZero();
        assertThat(validRootCarrierCount(TENANT_WIPED)).isZero();

        CompanyUser nominated = recoveryPort.nominate(TENANT_WIPED, TENANT_WIPED_NOMINEE, RECOVERED_BY);

        assertThat(nominated.getStatus()).isEqualTo(CompanyUserStatus.ACTIVE);
        assertThat(nominated.getCompanyId()).isEqualTo(TENANT_WIPED);
        assertThat(roleCodesOf(nominated.getId())).containsExactly("COMPANY_ADMIN");
        assertThat(activeAdminCount(TENANT_WIPED)).isOne();
        assertThat(validRootCarrierCount(TENANT_WIPED)).isOne();
        assertThat(rootBootstrapEventCount()).isOne();
    }

    @Test
    @DisplayName("TC-2: tenant com admin ativo -> nominate recusa com 409 e nao escreve nada")
    void whenTenantHasActiveAdmin_thenNominateRefusesWithoutWrites() {
        assertThat(activeAdminCount(TENANT_HEALTHY)).isOne();

        assertThatThrownBy(() -> recoveryPort.nominate(TENANT_HEALTHY, TENANT_HEALTHY_NOMINEE, RECOVERED_BY))
                .isInstanceOf(RecoveryPreconditionFailedException.class);
        assertThat(membershipCount(TENANT_HEALTHY)).isOne();
        assertThat(rootBootstrapEventCount()).isZero();
    }

    @Test
    @DisplayName("TC-3: nominee com conta BLOCKED_GLOBAL -> nominate recusa sem instalar o estado divergente")
    void whenNomineeIsBlockedGlobal_thenNominateRefusesWithoutWrites() {
        UUID blockedNominee = UUID.fromString("e4000000-0000-4000-8000-0000000000a4");
        insertUser(blockedNominee, "blocked@apagado.local", "Blocked", null, "BLOCKED_GLOBAL");

        assertThatThrownBy(() -> recoveryPort.nominate(TENANT_WIPED, blockedNominee, RECOVERED_BY))
                .isInstanceOf(RecoveryPreconditionFailedException.class);
        assertThat(activeAdminCount(TENANT_WIPED)).isZero();
        assertThat(validRootCarrierCount(TENANT_WIPED)).isZero();
        assertThat(rootBootstrapEventCount()).isZero();
    }

    @Test
    @DisplayName("TC-4: nominee que ja tem membership no tenant -> 409 MEMBERSHIP_EXISTS e aponta para reinstatement")
    void whenNomineeAlreadyMember_thenNominateRefusesWithConflict() {
        assertThatThrownBy(() -> recoveryPort.nominate(TENANT_WIPED, TENANT_WIPED_MEMBER_USER, RECOVERED_BY))
                .isInstanceOf(UserAlreadyExistsException.class);
        assertThat(activeAdminCount(TENANT_WIPED)).isZero();
        assertThat(rootBootstrapEventCount()).isZero();
    }

    private long activeAdminCount(UUID companyId) {
        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(DISTINCT cu.id) FROM company_user cu
                JOIN app_user u ON u.id = cu.user_id
                JOIN company_user_role cur ON cur.company_user_id = cu.id
                JOIN role r ON r.id = cur.role_id
                WHERE cu.company_id = ? AND cu.status = 'ACTIVE'
                  AND u.status = 'ACTIVE' AND r.code = 'COMPANY_ADMIN'
                """, Long.class, companyId);
        return count == null ? 0L : count;
    }

    private int validRootCarrierCount(UUID companyId) {
        Integer count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM node_grant g
                JOIN folders f ON f.id = g.resource_id AND f.company_id = g.company_id
                              AND f.code = 'ROOT'
                LEFT JOIN company_user cu ON cu.id = g.subject_user_id AND cu.company_id = g.company_id
                LEFT JOIN app_user u ON u.id = cu.user_id
                LEFT JOIN organization_group og ON og.id = g.subject_group_id AND og.company_id = g.company_id
                WHERE g.company_id = ?
                  AND f.company_id = ?
                  AND g.resource_type = 'FOLDER'
                  AND g.level = 4
                  AND g.subject_everyone = FALSE
                  AND ((g.subject_user_id IS NOT NULL AND g.subject_group_id IS NULL
                        AND cu.status = 'ACTIVE' AND u.status = 'ACTIVE')
                       OR (g.subject_user_id IS NULL AND g.subject_group_id IS NOT NULL
                           AND og.status = 'ACTIVE'))
                """, Integer.class, companyId, companyId);
        return count == null ? 0 : count;
    }

    private int rootBootstrapEventCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM processed_event WHERE consumer = 'acl-root-bootstrap'",
                Integer.class);
        return count == null ? 0 : count;
    }

    private int membershipCount(UUID companyId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM company_user WHERE company_id = ?", Integer.class, companyId);
        return count == null ? 0 : count;
    }

    private List<String> roleCodesOf(UUID companyUserId) {
        return jdbcTemplate.queryForList(
                "SELECT r.code FROM company_user_role cur JOIN role r ON r.id = cur.role_id "
                        + "WHERE cur.company_user_id = ?",
                String.class, companyUserId);
    }

    private void seedRoles() {
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                + "('PLATFORM_ADMIN', 'PLATFORM', 'Platform administrator'), "
                + "('PLATFORM_SUPPORT', 'PLATFORM', 'Platform support'), "
                + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator'), "
                + "('COMPANY_MEMBER', 'COMPANY', 'Company member') ON CONFLICT (code) DO NOTHING");
    }

    private void insertCompany(UUID id, String legalName, String slug, String document) {
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                id, legalName, legalName, document, slug, slug + "@atlas.local");
    }

    private void insertRoot(UUID companyId, UUID rootId) {
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, FALSE)",
                rootId, companyId, "/" + rootId + "/");
    }

    private void insertUser(UUID id, String email, String name, String passwordHash, String status) {
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, password_hash, status) "
                + "VALUES (?, ?, ?, ?, ?)", id, email, name, passwordHash, status);
    }

    private void insertMembership(UUID id, UUID companyId, UUID userId, String status) {
        // The conjunctive CHECK (V20261012001) requires a SUSPENDED row to carry provenance.
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status, suspension_source) "
                + "VALUES (?, ?, ?, ?, ?)", id, companyId, userId, status,
                "SUSPENDED".equals(status) ? "GLOBAL_BLOCK" : null);
    }

    private void insertRoleLink(UUID companyUserId, String roleCode) {
        jdbcTemplate.update("INSERT INTO company_user_role (company_user_id, role_id) "
                + "SELECT ?, id FROM role WHERE code = ? ON CONFLICT DO NOTHING",
                companyUserId, roleCode);
    }

    private void insertDormantGrant(UUID companyId, UUID rootId, UUID subjectUserId, UUID grantedBy) {
        jdbcTemplate.update("INSERT INTO node_grant (company_id, resource_type, resource_id, "
                + "subject_user_id, subject_everyone, level, granted_by, grant_origin) "
                + "VALUES (?, 'FOLDER', ?, ?, FALSE, 4, ?, 'ROOT_SEEDER')",
                companyId, rootId, subjectUserId, grantedBy);
    }
}
