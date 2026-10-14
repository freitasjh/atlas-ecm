package br.com.fusionlf.ecm.bootstrap.it.identity;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.service.ActiveAdminReader;
import br.com.fusionlf.ecm.identity.impl.repository.ActiveAdminCarrierCounter;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRoleRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Equivalence gate for the canonical "active administrator" reader.
 *
 * <p>Canonical predicate (the only truth, copied verbatim):
 * {@code cu.status == ACTIVE AND u.globalStatus == ACTIVE AND roleCodes contains COMPANY_ADMIN}
 * (trim, case-exact).</p>
 *
 * <p>Scope: the reader ({@link ActiveAdminReader}) is implemented and this 12-state matrix is
 * green. No consumer is migrated here: the nine existing repetition points keep their current
 * semantics, {@code RootAccessStateReaderImpl} and {@code RootWriteGuard} are untouched, and
 * {@code commons/api} is untouched.</p>
 *
 * <p>Pinned divergences (fixed, never hidden): in S02, S03 and the S12 count, the legacy
 * identity-guard count ({@code CompanyUserRoleRepository.countActiveByCompanyAndRoleCode},
 * which joins no {@code app_user}) still sees an administrator the canonical reader no longer
 * counts. S07 pins that a SUSPENDED membership keeps its role link yet is never an active
 * administrator.</p>
 */
class ActiveAdminReaderEquivalenceIT extends AbstractIT {

    @Autowired
    private ActiveAdminReader reader;

    @Autowired
    private ActiveAdminCarrierCounter carrierCounter;

    @Autowired
    private CompanyUserRoleRepository guardCount;

    @Test
    @DisplayName("S01: ACTIVE membership + ACTIVE user + COMPANY_ADMIN -> reader true, all counts 1")
    void s01_activeAdmin_everythingAgrees() {
        UUID company = state("f1000000-0000-4000-8000-000000000001", "ACTIVE", "ACTIVE", "COMPANY_ADMIN");
        UUID membership = membershipOf(company);
        assertThat(reader.isActiveAdmin(membership)).as("S01 reader").isTrue();
        assertThat(reader.countActiveAdmins(company)).as("S01 reader count").isEqualTo(1L);
        assertThat(carrierCounter.countActiveAdmins(company)).as("S01 carrier count").isEqualTo(1L);
        assertThat(guardCount.countActiveByCompanyAndRoleCode(company, "COMPANY_ADMIN",
                CompanyUserStatus.ACTIVE)).as("S01 guard count").isEqualTo(1L);
        assertThat(reader.isActiveAdmin(null)).as("S01 null membership").isFalse();
        assertThat(reader.isActiveAdmin(UUID.randomUUID())).as("S01 unknown membership").isFalse();
        assertThat(reader.countActiveAdmins(null)).as("S01 null company").isZero();
    }

    @Test
    @DisplayName("S02: ACTIVE membership + BLOCKED_GLOBAL user + COMPANY_ADMIN -> reader false, guard still 1 (PINNED DIVERGENCE)")
    void s02_blockedGlobalUser_readerFalseGuardDiverges() {
        UUID company = state("f1000000-0000-4000-8000-000000000002", "ACTIVE", "BLOCKED_GLOBAL", "COMPANY_ADMIN");
        UUID membership = membershipOf(company);
        assertThat(reader.isActiveAdmin(membership)).as("S02 reader").isFalse();
        assertThat(reader.countActiveAdmins(company)).as("S02 reader count").isZero();
        assertThat(carrierCounter.countActiveAdmins(company)).as("S02 carrier count").isZero();
        assertThat(guardCount.countActiveByCompanyAndRoleCode(company, "COMPANY_ADMIN",
                CompanyUserStatus.ACTIVE))
                .as("PINNED DIVERGENCE S02: the identity-guard count joins no app_user, "
                        + "so it still sees 1 while the canonical reader sees 0")
                .isEqualTo(1L);
    }

    @Test
    @DisplayName("S03: ACTIVE membership + INVITED user + COMPANY_ADMIN -> reader false, guard still 1 (PINNED DIVERGENCE)")
    void s03_invitedUser_readerFalseGuardDiverges() {
        UUID company = state("f1000000-0000-4000-8000-000000000003", "ACTIVE", "INVITED", "COMPANY_ADMIN");
        UUID membership = membershipOf(company);
        assertThat(reader.isActiveAdmin(membership)).as("S03 reader").isFalse();
        assertThat(reader.countActiveAdmins(company)).as("S03 reader count").isZero();
        assertThat(carrierCounter.countActiveAdmins(company)).as("S03 carrier count").isZero();
        assertThat(guardCount.countActiveByCompanyAndRoleCode(company, "COMPANY_ADMIN",
                CompanyUserStatus.ACTIVE))
                .as("PINNED DIVERGENCE S03: the identity-guard count joins no app_user, "
                        + "so it still sees 1 while the canonical reader sees 0")
                .isEqualTo(1L);
    }

    @Test
    @DisplayName("S04: BLOCKED membership + ACTIVE user + COMPANY_ADMIN -> all false/zero")
    void s04_blockedMembership_everythingAgreesOnFalse() {
        UUID company = state("f1000000-0000-4000-8000-000000000004", "BLOCKED", "ACTIVE", "COMPANY_ADMIN");
        assertThat(reader.isActiveAdmin(membershipOf(company))).as("S04 reader").isFalse();
        assertThat(reader.countActiveAdmins(company)).as("S04 reader count").isZero();
        assertThat(carrierCounter.countActiveAdmins(company)).as("S04 carrier count").isZero();
        assertThat(guardCount.countActiveByCompanyAndRoleCode(company, "COMPANY_ADMIN",
                CompanyUserStatus.ACTIVE)).as("S04 guard count").isZero();
    }

    @Test
    @DisplayName("S05: REMOVED membership + ACTIVE user + COMPANY_ADMIN -> all false/zero")
    void s05_removedMembership_everythingAgreesOnFalse() {
        UUID company = state("f1000000-0000-4000-8000-000000000005", "REMOVED", "ACTIVE", "COMPANY_ADMIN");
        assertThat(reader.isActiveAdmin(membershipOf(company))).as("S05 reader").isFalse();
        assertThat(reader.countActiveAdmins(company)).as("S05 reader count").isZero();
        assertThat(carrierCounter.countActiveAdmins(company)).as("S05 carrier count").isZero();
        assertThat(guardCount.countActiveByCompanyAndRoleCode(company, "COMPANY_ADMIN",
                CompanyUserStatus.ACTIVE)).as("S05 guard count").isZero();
    }

    @Test
    @DisplayName("S06: PENDING_INVITE membership + INVITED user + COMPANY_ADMIN -> all false/zero")
    void s06_pendingInvite_everythingAgreesOnFalse() {
        UUID company = state("f1000000-0000-4000-8000-000000000006", "PENDING_INVITE", "INVITED", "COMPANY_ADMIN");
        assertThat(reader.isActiveAdmin(membershipOf(company))).as("S06 reader").isFalse();
        assertThat(reader.countActiveAdmins(company)).as("S06 reader count").isZero();
        assertThat(carrierCounter.countActiveAdmins(company)).as("S06 carrier count").isZero();
        assertThat(guardCount.countActiveByCompanyAndRoleCode(company, "COMPANY_ADMIN",
                CompanyUserStatus.ACTIVE)).as("S06 guard count").isZero();
    }

    @Test
    @DisplayName("S07: SUSPENDED membership + ACTIVE user + COMPANY_ADMIN link kept -> reader false, link present (PINNED)")
    void s07_suspendedMembership_linkPreservedButNeverAdmin() {
        UUID company = state("f1000000-0000-4000-8000-000000000007", "SUSPENDED", "ACTIVE", "COMPANY_ADMIN");
        UUID membership = membershipOf(company);
        assertThat(reader.isActiveAdmin(membership)).as("S07 reader").isFalse();
        assertThat(reader.countActiveAdmins(company)).as("S07 reader count").isZero();
        assertThat(carrierCounter.countActiveAdmins(company)).as("S07 carrier count").isZero();
        assertThat(guardCount.countActiveByCompanyAndRoleCode(company, "COMPANY_ADMIN",
                CompanyUserStatus.ACTIVE)).as("S07 guard count").isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM company_user_role WHERE company_user_id = ?",
                Integer.class, membership))
                .as("PINNED S07: the degradation preserves the role link, yet SUSPENDED "
                        + "is never an active administrator")
                .isOne();
    }

    @Test
    @DisplayName("S08: ACTIVE membership + ACTIVE user + COMPANY_MEMBER -> all false/zero")
    void s08_nonAdminRole_everythingAgreesOnFalse() {
        UUID company = state("f1000000-0000-4000-8000-000000000008", "ACTIVE", "ACTIVE", "COMPANY_MEMBER");
        assertThat(reader.isActiveAdmin(membershipOf(company))).as("S08 reader").isFalse();
        assertThat(reader.countActiveAdmins(company)).as("S08 reader count").isZero();
        assertThat(carrierCounter.countActiveAdmins(company)).as("S08 carrier count").isZero();
        assertThat(guardCount.countActiveByCompanyAndRoleCode(company, "COMPANY_ADMIN",
                CompanyUserStatus.ACTIVE)).as("S08 guard count").isZero();
    }

    @Test
    @DisplayName("S09: healthy admin + healthy non-admin member -> count 1, per-membership answers differ")
    void s09_adminPlusMember_countOne() {
        resetDatabase();
        seedRoles();
        UUID company = UUID.fromString("f1000000-0000-4000-8000-000000000009");
        insertCompany(company, "Tenant S09", "tenant-s09", "900000000009");
        UUID adminUser = UUID.fromString("f1000000-0000-4000-8000-000000000091");
        UUID adminMembership = UUID.fromString("f1000000-0000-4000-8000-000000000092");
        insertUser(adminUser, "s09.admin@local", "S09 Admin", "ACTIVE");
        insertMembership(adminMembership, company, adminUser, "ACTIVE");
        insertRoleLink(adminMembership, "COMPANY_ADMIN");
        UUID memberUser = UUID.fromString("f1000000-0000-4000-8000-000000000093");
        UUID memberMembership = UUID.fromString("f1000000-0000-4000-8000-000000000094");
        insertUser(memberUser, "s09.member@local", "S09 Member", "ACTIVE");
        insertMembership(memberMembership, company, memberUser, "ACTIVE");
        insertRoleLink(memberMembership, "COMPANY_MEMBER");
        assertThat(reader.isActiveAdmin(adminMembership)).as("S09 admin").isTrue();
        assertThat(reader.isActiveAdmin(memberMembership)).as("S09 member").isFalse();
        assertThat(reader.countActiveAdmins(company)).as("S09 reader count").isEqualTo(1L);
        assertThat(carrierCounter.countActiveAdmins(company)).as("S09 carrier count").isEqualTo(1L);
        assertThat(guardCount.countActiveByCompanyAndRoleCode(company, "COMPANY_ADMIN",
                CompanyUserStatus.ACTIVE)).as("S09 guard count").isEqualTo(1L);
    }

    @Test
    @DisplayName("S10: two healthy admins -> count 2, both true")
    void s10_twoAdmins_countTwo() {
        resetDatabase();
        seedRoles();
        UUID company = UUID.fromString("f1000000-0000-4000-8000-000000000010");
        insertCompany(company, "Tenant S10", "tenant-s10", "900000000010");
        UUID first = UUID.fromString("f1000000-0000-4000-8000-000000000101");
        UUID second = UUID.fromString("f1000000-0000-4000-8000-000000000102");
        for (UUID membership : new UUID[]{first, second}) {
            UUID user = UUID.randomUUID();
            insertUser(user, "s10." + membership.toString().substring(24) + "@local", "S10 Admin", "ACTIVE");
            insertMembership(membership, company, user, "ACTIVE");
            insertRoleLink(membership, "COMPANY_ADMIN");
        }
        assertThat(reader.isActiveAdmin(first)).as("S10 first").isTrue();
        assertThat(reader.isActiveAdmin(second)).as("S10 second").isTrue();
        assertThat(reader.countActiveAdmins(company)).as("S10 reader count").isEqualTo(2L);
        assertThat(carrierCounter.countActiveAdmins(company)).as("S10 carrier count").isEqualTo(2L);
        assertThat(guardCount.countActiveByCompanyAndRoleCode(company, "COMPANY_ADMIN",
                CompanyUserStatus.ACTIVE)).as("S10 guard count").isEqualTo(2L);
    }

    @Test
    @DisplayName("S11: healthy admin holding ADMIN + MEMBER links -> still exactly 1 (DISTINCT)")
    void s11_dualRoleLinks_countedOnce() {
        resetDatabase();
        seedRoles();
        UUID company = UUID.fromString("f1000000-0000-4000-8000-000000000011");
        insertCompany(company, "Tenant S11", "tenant-s11", "900000000011");
        UUID user = UUID.fromString("f1000000-0000-4000-8000-000000000111");
        UUID membership = UUID.fromString("f1000000-0000-4000-8000-000000000112");
        insertUser(user, "s11.admin@local", "S11 Admin", "ACTIVE");
        insertMembership(membership, company, user, "ACTIVE");
        insertRoleLink(membership, "COMPANY_ADMIN");
        insertRoleLink(membership, "COMPANY_MEMBER");
        assertThat(reader.isActiveAdmin(membership)).as("S11 reader").isTrue();
        assertThat(reader.countActiveAdmins(company)).as("S11 reader count").isEqualTo(1L);
        assertThat(carrierCounter.countActiveAdmins(company)).as("S11 carrier count").isEqualTo(1L);
        assertThat(guardCount.countActiveByCompanyAndRoleCode(company, "COMPANY_ADMIN",
                CompanyUserStatus.ACTIVE)).as("S11 guard count").isEqualTo(1L);
    }

    @Test
    @DisplayName("S12: healthy admin + BLOCKED_GLOBAL admin -> count 1, guard counts 2 (PINNED DIVERGENCE)")
    void s12_mixedTenant_readerOneGuardTwo() {
        resetDatabase();
        seedRoles();
        UUID company = UUID.fromString("f1000000-0000-4000-8000-000000000012");
        insertCompany(company, "Tenant S12", "tenant-s12", "900000000012");
        UUID healthyUser = UUID.fromString("f1000000-0000-4000-8000-000000000121");
        UUID healthy = UUID.fromString("f1000000-0000-4000-8000-000000000122");
        insertUser(healthyUser, "s12.healthy@local", "S12 Healthy", "ACTIVE");
        insertMembership(healthy, company, healthyUser, "ACTIVE");
        insertRoleLink(healthy, "COMPANY_ADMIN");
        UUID blockedUser = UUID.fromString("f1000000-0000-4000-8000-000000000123");
        UUID blocked = UUID.fromString("f1000000-0000-4000-8000-000000000124");
        insertUser(blockedUser, "s12.blocked@local", "S12 Blocked", "BLOCKED_GLOBAL");
        insertMembership(blocked, company, blockedUser, "ACTIVE");
        insertRoleLink(blocked, "COMPANY_ADMIN");
        assertThat(reader.isActiveAdmin(healthy)).as("S12 healthy").isTrue();
        assertThat(reader.isActiveAdmin(blocked)).as("S12 blocked-global").isFalse();
        assertThat(reader.countActiveAdmins(company)).as("S12 reader count").isEqualTo(1L);
        assertThat(carrierCounter.countActiveAdmins(company)).as("S12 carrier count").isEqualTo(1L);
        assertThat(guardCount.countActiveByCompanyAndRoleCode(company, "COMPANY_ADMIN",
                CompanyUserStatus.ACTIVE))
                .as("PINNED DIVERGENCE S12: the identity-guard count joins no app_user, "
                        + "so it sees 2 while the canonical reader sees 1")
                .isEqualTo(2L);
    }

    private UUID state(String companyId, String cuStatus, String userStatus, String roleCode) {
        resetDatabase();
        seedRoles();
        UUID company = UUID.fromString(companyId);
        String tag = companyId.substring(24);
        insertCompany(company, "Tenant " + tag, "tenant-" + tag, "900000" + tag.substring(tag.length() - 8));
        UUID user = UUID.randomUUID();
        UUID membership = UUID.randomUUID();
        insertUser(user, "state." + tag + "@local", "State " + tag, userStatus);
        insertMembership(membership, company, user, cuStatus);
        insertRoleLink(membership, roleCode);
        return company;
    }

    private UUID membershipOf(UUID company) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM company_user WHERE company_id = ?", UUID.class, company);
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
                id, legalName, legalName, document, slug, slug + "@local");
    }

    private void insertUser(UUID id, String email, String name, String status) {
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, ?)",
                id, email, name, status);
    }

    private void insertMembership(UUID id, UUID companyId, UUID userId, String status) {
        // The conjunctive CHECK (V20261012001) requires a SUSPENDED row to carry provenance.
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status, suspension_source) "
                + "VALUES (?, ?, ?, ?, ?)", id, companyId, userId, status,
                "SUSPENDED".equals(status) ? "GLOBAL_BLOCK" : null);
    }

    private void insertRoleLink(UUID membershipId, String roleCode) {
        jdbcTemplate.update("INSERT INTO company_user_role (company_user_id, role_id) "
                + "SELECT ?, id FROM role WHERE code = ? ON CONFLICT DO NOTHING",
                membershipId, roleCode);
    }
}
