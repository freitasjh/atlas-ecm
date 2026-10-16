package br.com.fusionlf.ecm.bootstrap.it.company;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.vo.Document;
import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.company.api.domain.Company;
import br.com.fusionlf.ecm.company.api.domain.CompanyType;
import br.com.fusionlf.ecm.company.api.exception.CompanyAlreadyExistsException;
import br.com.fusionlf.ecm.company.api.service.CompanyService;
import br.com.fusionlf.ecm.company.api.service.TenantRootProvisioner;
import br.com.fusionlf.ecm.company.impl.ratelimit.CompanyCreateRateLimiter;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.service.CompanyUserService;
import br.com.fusionlf.ecm.registration.api.service.RegistrationResult;
import br.com.fusionlf.ecm.registration.api.service.RegistrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * BE-04 (bug {@code acl-seed-tenant-no-root}) — the tenant creation path
 * provisions the physical root in the same transaction, so no tenant is born
 * without a root (which used to make every content route answer
 * {@code 503 ROOT_REPAIR_REQUIRED} forever, with no UI recovery).
 *
 * <p>Root immutability is untouched: this is provisioning at creation time, not
 * self-healing. {@link br.com.fusionlf.ecm.bootstrap.it.accesscontrol.RootClosedIT}
 * and {@code AclRolloutReadinessIT} keep guarding the closed-root contract.</p>
 */
class CompanyRootProvisioningIT extends AbstractIT {

    @Autowired
    private CompanyService companyService;

    @Autowired
    private TenantRootProvisioner tenantRootProvisioner;

    @Autowired
    private CompanyUserService companyUserService;

    @Autowired
    private RegistrationService registrationService;

    @Autowired
    private CompanyCreateRateLimiter companyCreateRateLimiter;

    @BeforeEach
    void resetState() {
        resetDatabase();
        companyCreateRateLimiter.clear();
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                + "('PLATFORM_ADMIN', 'PLATFORM', 'Platform administrator'), "
                + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator'), "
                + "('COMPANY_MEMBER', 'COMPANY', 'Company member') ON CONFLICT (code) DO NOTHING");
    }

    // ── Bug test 1: tenant created by CompanyService.create ──────────────────

    @Test
    @DisplayName("TC-01: whenTenantCreatedByCompanyService_thenExactlyOneClosedRootIsProvisioned")
    void whenTenantCreatedByCompanyService_thenExactlyOneClosedRootIsProvisioned() {
        Company created = companyService.create(company("52998224725", "Root Provisioned"));

        UUID rootId = rootIdOf(created.getId());
        assertThat(rootCount(created.getId())).isOne();
        assertThat(jdbcTemplate.queryForObject("SELECT parent_id FROM folders WHERE id = ?",
                UUID.class, rootId)).isNull();
        assertThat(jdbcTemplate.queryForObject("SELECT depth FROM folders WHERE id = ?",
                Integer.class, rootId)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT path FROM folders WHERE id = ?",
                String.class, rootId)).isEqualTo("/" + rootId + "/");
        assertThat(jdbcTemplate.queryForObject("SELECT inherit_permissions FROM folders WHERE id = ?",
                Boolean.class, rootId)).isFalse();
        // Requirement 7: the tenant creation path must not attribute the root to a
        // human actor; there is no membership yet, so created_by stays null.
        assertThat(jdbcTemplate.queryForObject("SELECT created_by FROM folders WHERE id = ?",
                UUID.class, rootId)).isNull();
    }

    @Test
    @DisplayName("TC-02: whenTenantCreatedByCompanyService_thenRootAndNodeLocalBaselineExist")
    void whenTenantCreatedByCompanyService_thenRootAndNodeLocalBaselineExist() {
        Company created = companyService.create(company("52998224725", "Root Before Grant"));

        assertThat(rootCount(created.getId())).isOne();
        // ADR-024: the provisioner writes the node-local EVERYONE WRITE baseline. No membership
        // exists yet, so there is no identifiable MANAGE carrier.
        assertThat(grantCount(created.getId())).isOne();
        assertThat(everyoneGrantCount(created.getId())).isOne();
        assertThat(manageGrantCount(created.getId(), 4)).isZero();
    }

    @Test
    @DisplayName("TC-03: whenRootIsProvisionedAgain_thenNoDuplicateRootAndNoGrant")
    void whenRootIsProvisionedAgain_thenNoDuplicateRootAndNoGrant() {
        Company created = companyService.create(company("52998224725", "Root Reprovisioned"));
        UUID rootId = rootIdOf(created.getId());

        UUID firstAgain = tenantRootProvisioner.provisionRoot(created.getId());
        UUID secondAgain = tenantRootProvisioner.provisionRoot(created.getId());

        assertThat(firstAgain).isEqualTo(rootId);
        assertThat(secondAgain).isEqualTo(rootId);
        assertThat(rootCount(created.getId())).isOne();
        // Reprovisioning is idempotent: the baseline is not duplicated.
        assertThat(grantCount(created.getId())).isOne();
    }

    @Test
    @DisplayName("TC-04: whenCreationIsRetried_thenSingleRootRemains")
    void whenCreationIsRetried_thenSingleRootRemains() {
        Company first = companyService.create(company("52998224725", "Root Retry"));

        assertThatThrownBy(() -> companyService.create(company("52998224725", "Root Retry")))
                .isInstanceOf(CompanyAlreadyExistsException.class);

        assertThat(rootCount(first.getId())).isOne();
    }

    /**
     * Bug test 1, second half (service level). A tenant created by {@code CompanyService.create} has
     * no membership yet, and the root-readiness contract ({@code RootAccessStateReader}) requires an
     * ACTIVE subject for the root MANAGE grant — a grant cannot be written at creation time without
     * a subject. The usable ACL is therefore asserted on the real onboarding step that follows (the
     * first tenant administrator), and the Drive must answer instead of 503.
     *
     * <p>Round 2 of the bug fix: this case <b>no longer calls
     * {@code rootGrantSeeder.seedRoot(...)} by hand</b>. It used to, and that manual step was
     * exactly what hid the defect (the production path had no seeder caller, so the tenant stayed
     * in {@code noValidManage}). The onboarding now goes through
     * {@code CompanyUserService.createDirectMember}, i.e. the production path, and the seeding is a
     * consequence. {@link #whenTenantAdminIsOnboardedViaHttp_thenDriveAnswersWithoutManualSeedRoot()}
     * is the same contract one layer up, on the real HTTP endpoint.</p>
     */
    @Test
    @DisplayName("TC-05: whenTenantAdministratorIsOnboarded_thenDriveAnswersInsteadOfRootRepair")
    void whenTenantAdministratorIsOnboarded_thenDriveAnswersInsteadOfRootRepair() throws Exception {
        Company created = companyService.create(company("52998224725", "Root Onboarded"));
        UUID companyId = created.getId();
        activateCompany(companyId);

        UUID platformUserId = UUID.randomUUID();
        insertUser(platformUserId, "root-onboarder@example.invalid");
        insertUser(UUID.randomUUID(), "root-onboarded-admin@example.invalid");

        CompanyContext.set(companyId, platformUserId, List.of("PLATFORM_ADMIN"));
        try {
            companyUserService.createDirectMember(companyId, "Root Onboarded Admin",
                    "root-onboarded-admin@example.invalid", List.of("COMPANY_ADMIN"), platformUserId);
        } finally {
            CompanyContext.clear();
        }

        UUID membershipId = onlyMembershipIdOf(companyId);
        assertThat(rootCount(companyId)).isOne();
        assertThat(manageGrantCount(companyId, 4)).isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT ng.grant_origin FROM node_grant ng JOIN folders f ON f.id = ng.resource_id "
                        + "AND f.company_id = ng.company_id "
                        + "WHERE ng.company_id = ? AND ng.resource_type = 'FOLDER' AND ng.level = 4 "
                        + "AND f.code = 'ROOT'", String.class, companyId)).isEqualTo("ROOT_SEEDER");

        mockMvc.perform(get("/internal/folders/tree").param("depth", "1")
                        .header("Authorization",
                                bearerForCompany(adminUserIdOf(membershipId), companyId, membershipId,
                                        "COMPANY_ADMIN")))
                .andExpect(status().isOk());
    }

    // ── Bug test 1b: the admin onboarding path must close the ACL by itself ──

    /**
     * Bug test 1, second half, <b>on the real HTTP path</b> (round 2 of the bug fix).
     *
     * <p>The previous version of this case called {@code rootGrantSeeder.seedRoot(...)} by hand
     * and therefore only proved that the seeder works — it hid the actual defect: no production
     * caller seeded the root when the first administrator arrived through
     * {@code POST /internal/company-users}. Now the admin is onboarded through the real endpoint
     * (real filter chain, real {@code @HasPermission}, real service), <b>without any manual
     * {@code seedRoot} call</b>, and the Drive must answer 200 for that brand-new administrator.</p>
     *
     * <p>The actor is a PLATFORM_ADMIN (the only role allowed to cross into a tenant that has no
     * administrator yet) whose token carries the new company as {@code company_id}.</p>
     */
    @Test
    @DisplayName("TC-08: whenTenantAdminIsOnboardedViaHttp_thenDriveAnswersWithoutManualSeedRoot")
    void whenTenantAdminIsOnboardedViaHttp_thenDriveAnswersWithoutManualSeedRoot() throws Exception {
        Company created = companyService.create(company("52998224725", "Http Onboarded"));
        UUID companyId = created.getId();
        activateCompany(companyId);

        UUID platformUserId = UUID.randomUUID();
        insertUser(platformUserId, "http-onboarder@example.invalid");

        mockMvc.perform(post("/internal/company-users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Http Tenant Admin\","
                                + "\"email\":\"http-tenant-admin@example.invalid\","
                                + "\"roleIds\":[\"COMPANY_ADMIN\"]}")
                        .header("Authorization",
                                bearerForCompany(platformUserId, companyId, "PLATFORM_ADMIN")))
                .andExpect(status().isCreated());

        UUID membershipId = onlyMembershipIdOf(companyId);
        UUID newAdminUserId = jdbcTemplate.queryForObject(
                "SELECT user_id FROM company_user WHERE id = ?", UUID.class, membershipId);

        // the root ACL was closed by the production path, not by a test helper
        assertThat(rootCount(companyId)).isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant ng JOIN folders f ON f.id = ng.resource_id "
                        + "AND f.company_id = ng.company_id "
                        + "WHERE ng.company_id = ? AND ng.resource_type = 'FOLDER' "
                        + "AND ng.level = 4 AND ng.subject_user_id = ? AND ng.subject_everyone = FALSE "
                        + "AND f.code = 'ROOT'",
                Integer.class, companyId, membershipId)).isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT ng.grant_origin FROM node_grant ng JOIN folders f ON f.id = ng.resource_id "
                        + "AND f.company_id = ng.company_id "
                        + "WHERE ng.company_id = ? AND ng.level = 4 AND f.code = 'ROOT'",
                String.class, companyId)).isEqualTo("ROOT_SEEDER");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM processed_event WHERE consumer = 'acl-root-bootstrap' "
                        + "AND idempotency_key = ?", Integer.class, membershipId + ":tenant-admin:v1"))
                .isOne();

        mockMvc.perform(get("/internal/folders/tree").param("depth", "1")
                        .header("Authorization",
                                bearerForCompany(newAdminUserId, companyId, membershipId, "COMPANY_ADMIN")))
                .andExpect(status().isOk());
    }

    /**
     * Same production path, reached through {@code CompanyUserService.createDirect} (the other
     * producer, also used by the registration flow). There is no HTTP endpoint for it, so the
     * tenant context is set exactly as {@code CompanyContextFilter} would; the Drive is still
     * read through MockMvc, so the ACL state is verified end to end.
     */
    @Test
    @DisplayName("TC-09: whenTenantAdminIsOnboardedViaCreateDirect_thenDriveAnswersWithoutManualSeedRoot")
    void whenTenantAdminIsOnboardedViaCreateDirect_thenDriveAnswersWithoutManualSeedRoot() throws Exception {
        Company created = companyService.create(company("52998224725", "Direct Onboarded"));
        UUID companyId = created.getId();
        activateCompany(companyId);

        UUID platformUserId = UUID.randomUUID();
        insertUser(platformUserId, "direct-onboarder@example.invalid");
        UUID newAdminUserId = UUID.randomUUID();
        insertUser(newAdminUserId, "direct-tenant-admin@example.invalid");

        CompanyContext.set(companyId, platformUserId, List.of("PLATFORM_ADMIN"));
        try {
            companyUserService.createDirect(companyId, newAdminUserId, List.of("COMPANY_ADMIN"),
                    platformUserId);
        } finally {
            CompanyContext.clear();
        }

        UUID membershipId = onlyMembershipIdOf(companyId);
        assertThat(manageGrantCount(companyId, 4)).isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant ng JOIN folders f ON f.id = ng.resource_id "
                        + "AND f.company_id = ng.company_id "
                        + "WHERE ng.company_id = ? AND ng.level = 4 AND ng.subject_user_id = ? "
                        + "AND f.code = 'ROOT'",
                Integer.class, companyId, membershipId)).isOne();

        mockMvc.perform(get("/internal/folders/tree").param("depth", "1")
                        .header("Authorization",
                                bearerForCompany(newAdminUserId, companyId, membershipId, "COMPANY_ADMIN")))
                .andExpect(status().isOk());
    }

    /**
     * A non-administrator member is not an authorization subject for the root: no event, no
     * grant, no seeded root. This is the negative half of the contract, and it also proves the
     * fix did not open a "grant on every membership" hole.
     */
    @Test
    @DisplayName("TC-10: whenOnlyNonAdminMemberIsOnboarded_thenNoRootGrantIsSeeded")
    void whenOnlyNonAdminMemberIsOnboarded_thenNoRootGrantIsSeeded() throws Exception {
        Company created = companyService.create(company("52998224725", "Member Only"));
        UUID companyId = created.getId();
        activateCompany(companyId);

        UUID platformUserId = UUID.randomUUID();
        insertUser(platformUserId, "member-only-onboarder@example.invalid");

        mockMvc.perform(post("/internal/company-users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Plain Member\","
                                + "\"email\":\"plain-member@example.invalid\","
                                + "\"roleIds\":[\"COMPANY_MEMBER\"]}")
                        .header("Authorization",
                                bearerForCompany(platformUserId, companyId, "PLATFORM_ADMIN")))
                .andExpect(status().isCreated());

        assertThat(rootCount(companyId)).isOne();
        // The baseline (written by the provisioner) is the only grant; no MANAGE for a member.
        assertThat(grantCount(companyId)).isOne();
        assertThat(manageGrantCount(companyId, 4)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM processed_event WHERE consumer = 'acl-root-bootstrap'",
                Integer.class)).isZero();
    }

    // ── Bug test 1c: the two remaining admin producers (round 3) ─────────────

    /**
     * Third and fourth admin onboarding chain, both entirely over HTTP: {@code invite} +
     * {@code accept}. This is the designed <b>first administrator</b> path -
     * {@code checkInviteAccess} only lets a COMPANY_ADMIN invite cross-tenant when the tenant has
     * no active administrator - and it was the worst of the two missing producers, because
     * {@code accept} flips {@code PENDING_INVITE → ACTIVE} without announcing anything. The tenant
     * ended up with a root and no usable ACL, answering 503 {@code noValidManage} forever.
     *
     * <p>One honest deviation, and it is not a manual repair step: the invite is issued through
     * {@code CompanyUserService.invite} — the very method the controller delegates to — because
     * {@code POST /internal/company-users/invite} answers 201 with a response DTO that
     * deliberately does not carry the raw token (a token must not travel in a response body).
     * Everything that produces the symptom — the accept, the seeding, the Drive read — goes
     * through the real HTTP endpoints, with no {@code seedRoot} anywhere.</p>
     */
    @Test
    @DisplayName("TC-11: whenTenantAdminIsOnboardedViaInviteAndAccept_thenDriveAnswersWithoutManualSeedRoot")
    void whenTenantAdminIsOnboardedViaInviteAndAccept_thenDriveAnswersWithoutManualSeedRoot() throws Exception {
        Company created = companyService.create(company("52998224725", "Invited Admin"));
        UUID companyId = created.getId();
        activateCompany(companyId);

        UUID platformUserId = UUID.randomUUID();
        insertUser(platformUserId, "invite-onboarder@example.invalid");
        UUID platformCompanyId = UUID.randomUUID();

        // the PLATFORM_ADMIN acts from its own tenant: this is the cross-tenant first-admin invite
        CompanyContext.set(platformCompanyId, platformUserId, List.of("PLATFORM_ADMIN"));
        br.com.fusionlf.ecm.identity.api.service.CompanyUserService.InviteResult invite;
        try {
            invite = companyUserService.invite(companyId, "invited-tenant-admin@example.invalid",
                    "Invited Tenant Admin", List.of("COMPANY_ADMIN"), platformUserId);
        } finally {
            CompanyContext.clear();
        }
        UUID membershipId = invite.companyUser().getId();
        UUID invitedUserId = jdbcTemplate.queryForObject(
                "SELECT user_id FROM company_user WHERE id = ?", UUID.class, membershipId);

        mockMvc.perform(post("/internal/company-users/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + invite.rawToken() + "\",\"password\":\"Secret123\"}"))
                .andExpect(status().isOk());

        assertThat(rootCount(companyId)).isOne();
        assertThat(manageGrantCount(companyId, 4)).isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT ng.grant_origin FROM node_grant ng JOIN folders f ON f.id = ng.resource_id "
                        + "AND f.company_id = ng.company_id "
                        + "WHERE ng.company_id = ? AND ng.level = 4 AND f.code = 'ROOT'",
                String.class, companyId)).isEqualTo("ROOT_SEEDER");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM processed_event WHERE consumer = 'acl-root-bootstrap' "
                        + "AND idempotency_key = ?", Integer.class, membershipId + ":tenant-admin:v1"))
                .isOne();

        mockMvc.perform(get("/internal/folders/tree").param("depth", "1")
                        .header("Authorization",
                                bearerForCompany(invitedUserId, companyId, membershipId, "COMPANY_ADMIN")))
                .andExpect(status().isOk());
    }

    /**
     * Promotion chain, also entirely over HTTP: a plain {@code COMPANY_MEMBER} is created and then
     * {@code PUT /internal/company-users/{id}} rewrites its roles to {@code COMPANY_ADMIN}.
     * {@code update} deletes the previous role links before inserting the new ones, so a promotion
     * is a revoke+grant, and it used to publish nothing: the promoted administrator had no MANAGE on
     * the root and the Drive answered 503 for the tenant.
     */
    @Test
    @DisplayName("TC-12: whenTenantMemberIsPromotedToAdminViaUpdate_thenDriveAnswersWithoutManualSeedRoot")
    void whenTenantMemberIsPromotedToAdminViaUpdate_thenDriveAnswersWithoutManualSeedRoot() throws Exception {
        Company created = companyService.create(company("52998224725", "Promoted Admin"));
        UUID companyId = created.getId();
        activateCompany(companyId);

        UUID platformUserId = UUID.randomUUID();
        insertUser(platformUserId, "promote-onboarder@example.invalid");

        mockMvc.perform(post("/internal/company-users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Promoted Member\","
                                + "\"email\":\"promoted-member@example.invalid\","
                                + "\"roleIds\":[\"COMPANY_MEMBER\"]}")
                        .header("Authorization",
                                bearerForCompany(platformUserId, companyId, "PLATFORM_ADMIN")))
                .andExpect(status().isCreated());
        UUID membershipId = onlyMembershipIdOf(companyId);
        UUID memberUserId = adminUserIdOf(membershipId);
        assertThat(processedEventCount()).isZero();

        mockMvc.perform(put("/internal/company-users/" + membershipId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleIds\":[\"COMPANY_ADMIN\"]}")
                        .header("Authorization",
                                bearerForCompany(platformUserId, companyId, "PLATFORM_ADMIN")))
                .andExpect(status().isOk());

        assertThat(manageGrantCount(companyId, 4)).isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT ng.grant_origin FROM node_grant ng JOIN folders f ON f.id = ng.resource_id "
                        + "AND f.company_id = ng.company_id "
                        + "WHERE ng.company_id = ? AND ng.level = 4 AND f.code = 'ROOT'",
                String.class, companyId)).isEqualTo("ROOT_SEEDER");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM processed_event WHERE consumer = 'acl-root-bootstrap' "
                        + "AND idempotency_key = ?", Integer.class, membershipId + ":tenant-admin:v1"))
                .isOne();

        mockMvc.perform(get("/internal/folders/tree").param("depth", "1")
                        .header("Authorization",
                                bearerForCompany(memberUserId, companyId, membershipId, "COMPANY_ADMIN")))
                .andExpect(status().isOk());
    }

    /**
     * Mandatory negative for the {@code accept} producer: accepting a <b>non</b>-administrator
     * invite announces nothing, so no grant and no {@code processed_event} row exist. Without it,
     * "announce on accept" would be indistinguishable from "grant the root to whoever accepts".
     */
    @Test
    @DisplayName("TC-13: whenInviteOfNonAdminIsAccepted_thenNoRootGrantIsSeeded")
    void whenInviteOfNonAdminIsAccepted_thenNoRootGrantIsSeeded() throws Exception {
        Company created = companyService.create(company("52998224725", "Accepted Member"));
        UUID companyId = created.getId();
        activateCompany(companyId);

        UUID platformUserId = UUID.randomUUID();
        insertUser(platformUserId, "accept-member-onboarder@example.invalid");

        // same tenant, so the invite is a plain member invite (no administrator involved)
        CompanyContext.set(companyId, platformUserId, List.of("PLATFORM_ADMIN"));
        br.com.fusionlf.ecm.identity.api.service.CompanyUserService.InviteResult invite;
        try {
            invite = companyUserService.invite(companyId, "accepted-member@example.invalid",
                    "Accepted Member", List.of("COMPANY_MEMBER"), platformUserId);
        } finally {
            CompanyContext.clear();
        }

        mockMvc.perform(post("/internal/company-users/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + invite.rawToken() + "\",\"password\":\"Secret123\"}"))
                .andExpect(status().isOk());

        assertThat(rootCount(companyId)).isOne();
        assertThat(grantCount(companyId)).isOne();
        assertThat(manageGrantCount(companyId, 4)).isZero();
        assertThat(processedEventCount()).isZero();
    }

    /**
     * Negative for the {@code update} producer, in both directions.
     *
     * <p>Demotion must not regrant: {@code MembershipGrantRevocationListener} keeps the grant row
     * dormant by design and the ACL gate re-reads the membership status, so a reactivation needs
     * no new grant. Re-promoting an already-processed membership is likewise a no-op, because the
     * idempotency key is per membership ({@code {companyUserId}:tenant-admin:v1}) — that is what
     * makes the union-based announcement in {@code update} safe.</p>
     *
     * <p>Two administrators are needed because {@code requireNotLastActiveAdmin} refuses to demote
     * the last active administrator — a correct business rule this test must not fight.</p>
     */
    @Test
    @DisplayName("TC-14: whenAdminIsDemotedAndPromotedAgain_thenNoAdditionalRootGrantIsSeeded")
    void whenAdminIsDemotedAndPromotedAgain_thenNoAdditionalRootGrantIsSeeded() throws Exception {
        Company created = companyService.create(company("52998224725", "Demoted Admin"));
        UUID companyId = created.getId();
        activateCompany(companyId);

        UUID platformUserId = UUID.randomUUID();
        insertUser(platformUserId, "demote-onboarder@example.invalid");
        createMemberOverHttp(companyId, platformUserId, "First Admin", "first-admin@example.invalid",
                "COMPANY_ADMIN");
        UUID firstAdminId = onlyMembershipIdOf(companyId);
        createMemberOverHttp(companyId, platformUserId, "Second Admin", "second-admin@example.invalid",
                "COMPANY_ADMIN");
        UUID secondAdminId = jdbcTemplate.queryForObject(
                "SELECT id FROM company_user WHERE company_id = ? AND id <> ? ORDER BY created_at",
                UUID.class, companyId, firstAdminId);

        assertThat(processedEventCount()).isEqualTo(2);
        assertThat(manageGrantCount(companyId, 4)).isEqualTo(2);

        mockMvc.perform(put("/internal/company-users/" + secondAdminId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleIds\":[\"COMPANY_MEMBER\"]}")
                        .header("Authorization",
                                bearerForCompany(platformUserId, companyId, "PLATFORM_ADMIN")))
                .andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM company_user_role cur JOIN role r ON r.id = cur.role_id "
                        + "WHERE cur.company_user_id = ? AND r.code = 'COMPANY_ADMIN'",
                Integer.class, secondAdminId)).isZero();

        mockMvc.perform(put("/internal/company-users/" + secondAdminId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleIds\":[\"COMPANY_ADMIN\"]}")
                        .header("Authorization",
                                bearerForCompany(platformUserId, companyId, "PLATFORM_ADMIN")))
                .andExpect(status().isOk());

        // no new announcement was processed and no grant was duplicated
        assertThat(processedEventCount()).isEqualTo(2);
        assertThat(manageGrantCount(companyId, 4)).isEqualTo(2);
    }

    private void createMemberOverHttp(UUID companyId, UUID actorUserId, String name, String email,
                                      String roleCode) throws Exception {
        mockMvc.perform(post("/internal/company-users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\","
                                + "\"email\":\"" + email + "\","
                                + "\"roleIds\":[\"" + roleCode + "\"]}")
                        .header("Authorization", bearerForCompany(actorUserId, companyId, "PLATFORM_ADMIN")))
                .andExpect(status().isCreated());
    }

    /**
     * {@code processed_event} has no {@code company_id} column, so the count is global; the
     * {@code @BeforeEach} truncation is what makes it tenant-scoped here.
     */
    private int processedEventCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM processed_event WHERE consumer = 'acl-root-bootstrap'", Integer.class);
        return count == null ? 0 : count;
    }

    // ── Bug test 2: registration path must stay the regression reference ─────

    @Test
    @DisplayName("TC-06: whenTenantCreatedByRegistration_thenSingleRootAndSingleManageGrant")
    void whenTenantCreatedByRegistration_thenSingleRootAndSingleManageGrant() {
        RegistrationResult result = registrationService.register(
                company("11144477735", "Registration Root"),
                registrationUser("registration-root@example.invalid"),
                "Secret123",
                "10.30.0.1");

        UUID companyId = result.company().getId();
        UUID rootId = rootIdOf(companyId);

        assertThat(rootCount(companyId)).isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT inherit_permissions FROM folders WHERE id = ?", Boolean.class, rootId)).isFalse();
        assertThat(jdbcTemplate.queryForObject("SELECT path FROM folders WHERE id = ?",
                String.class, rootId)).isEqualTo("/" + rootId + "/");
        assertThat(grantCount(companyId)).isEqualTo(2);
        assertThat(everyoneGrantCount(companyId)).isOne();
    }

    @Test
    @DisplayName("TC-07: whenRegistrationRunsAgainOnSameTenant_thenRootAndGrantAreNotDuplicated")
    void whenRegistrationRunsAgainOnSameTenant_thenRootAndGrantAreNotDuplicated() {
        RegistrationResult first = registrationService.register(
                company("11144477735", "Registration Retry"),
                registrationUser("registration-retry@example.invalid"),
                "Secret123",
                "10.30.0.2");

        assertThatThrownBy(() -> registrationService.register(
                company("11144477735", "Registration Retry"),
                registrationUser("registration-retry@example.invalid"),
                "Secret123",
                "10.30.0.2"))
                .isInstanceOf(BaseException.class);

        UUID companyId = first.company().getId();
        assertThat(rootCount(companyId)).isOne();
        assertThat(grantCount(companyId)).isEqualTo(2);
    }

    private Company company(String document, String name) {
        Company company = new Company();
        company.setLegalName(name);
        company.setTradeName(name);
        company.setDocument(Document.of(document));
        company.setType(CompanyType.LEGAL_ENTITY);
        company.setSlug(name.toLowerCase().replace(' ', '-'));
        company.setMainEmail(Email.of(name.toLowerCase().replace(' ', '-') + "@example.invalid"));
        return company;
    }

    private User registrationUser(String email) {
        User user = new User();
        user.setName("Root Administrator");
        user.setEmail(Email.of(email));
        return user;
    }

    private void activateCompany(UUID companyId) {
        jdbcTemplate.update("UPDATE company SET status = 'ACTIVE' WHERE id = ?", companyId);
    }

    private void insertUser(UUID userId, String email) {
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                userId, email, "Root Onboarded Admin");
    }

    private UUID onlyMembershipIdOf(UUID companyId) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM company_user WHERE company_id = ?", UUID.class, companyId);
    }

    private UUID adminUserIdOf(UUID membershipId) {
        return jdbcTemplate.queryForObject(
                "SELECT user_id FROM company_user WHERE id = ?", UUID.class, membershipId);
    }

    private UUID rootIdOf(UUID companyId) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM folders WHERE company_id = ? AND code = 'ROOT'", UUID.class, companyId);
    }

    private int rootCount(UUID companyId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM folders WHERE company_id = ? AND code = 'ROOT'",
                Integer.class, companyId);
        return count == null ? 0 : count;
    }

    private int grantCount(UUID companyId) {
        // ADR-022 rev.3: scoped to the tenant ROOT. The personal folder now carries its own owner
        // grant, which is not the subject of these root-provisioning assertions.
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant ng JOIN folders f ON f.id = ng.resource_id "
                        + "AND f.company_id = ng.company_id "
                        + "WHERE ng.company_id = ? AND ng.resource_type = 'FOLDER' AND f.code = 'ROOT'",
                Integer.class, companyId);
        return count == null ? 0 : count;
    }

    private int manageGrantCount(UUID companyId, int level) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant ng JOIN folders f ON f.id = ng.resource_id "
                        + "AND f.company_id = ng.company_id "
                        + "WHERE ng.company_id = ? AND ng.resource_type = 'FOLDER' AND ng.level = ? "
                        + "AND f.code = 'ROOT'", Integer.class, companyId, level);
        return count == null ? 0 : count;
    }

    private int everyoneGrantCount(UUID companyId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND subject_everyone = TRUE",
                Integer.class, companyId);
        return count == null ? 0 : count;
    }
}
