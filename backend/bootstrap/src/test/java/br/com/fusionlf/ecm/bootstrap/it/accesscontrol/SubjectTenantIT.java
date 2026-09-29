package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.bootstrap.it.DeniedProjectionAssert;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B8.1 / SEC-05 - a grant subject must belong to the same tenant as the node.
 *
 * <p>RF-SEC-05 requires that a {@code USER} or {@code GROUP} subject of another tenant is a
 * {@code 404} (the anti-oracle answer, never a {@code 422} that would confirm the id exists) and
 * that {@code EVERYONE} never crosses a tenant boundary - an EVERYONE grant of tenant B grants
 * nothing to anybody in tenant A.</p>
 */
class SubjectTenantIT extends AbstractIT {

    private static final UUID COMPANY_B = UUID.fromString("00000000-0000-0000-0000-000000000f01");
    private static final UUID USER_B = UUID.fromString("00000000-0000-0000-0000-000000000f02");
    private static final UUID MEMBER_MB = UUID.fromString("00000000-0000-0000-0000-000000000f03");
    private static final UUID GROUP_B = UUID.fromString("00000000-0000-0000-0000-000000000f04");
    private static final UUID ROOT_B = UUID.fromString("00000000-0000-0000-0000-000000000f05");
    private static final String KEY = "subject-tenant:";

    /**
     * The single {@code 404} body of ADR-018: no ACL absence - unknown node, other tenant, no READ,
     * unknown subject, subject of another tenant - may answer anything else.
     */
    private static final String ANTI_ORACLE_BODY = "{\"message\":\"Resource not found\",\"status\":404}";

    /** Error code persisted for a write refused by the subject anti-oracle (OWASP A09 traceability). */
    private static final String SUBJECT_CROSS_TENANT_ERROR = "ACL_SUBJECT_CROSS_TENANT";

    private String adminA() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
    }

    private String memberA() {
        return bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_MEMBER");
    }

    private String adminB() {
        return bearerForCompany(USER_B, COMPANY_B, MEMBER_MB, "COMPANY_ADMIN");
    }

    @BeforeEach
    void seedForeignSubject() {
        seedSecureAclFixture();
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                COMPANY_B, "Tenant B Subject", "Tenant B Subject", "90000000000066",
                "tenant-b-subject", "tenant-b-subject@example.invalid");
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                USER_B, "tenant-b-subject@example.invalid", "Tenant B Subject");
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES (?, ?, ?, 'ACTIVE')",
                MEMBER_MB, COMPANY_B, USER_B);
        jdbcTemplate.update("INSERT INTO organization_group (id, company_id, code, name, status) "
                        + "VALUES (?, ?, 'GRUPO_B', 'Grupo B', 'ACTIVE')",
                GROUP_B, COMPANY_B);
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz B', ?, 0, FALSE)",
                ROOT_B, COMPANY_B, "/" + ROOT_B + "/");
    }

    /**
     * SEC-05 core: a USER subject of another tenant is refused with the anti-oracle {@code 404} and
     * persists no grant.
     *
     * <p>BUG-ACL-01 (resolved in B8.1-fix, registered in
     * {@code .spec/bugs/acl-subject-anti-oracle/TASKS.md}): the status was already the anti-oracle
     * {@code 404}, but the body carried {@code "CompanyUser not found"} because
     * {@code CompanyUserServiceImpl#checkTenantAccess} raises that literal and
     * {@code assertSubjectsSameTenant} re-propagated it unchanged, while an unknown subject id
     * answered {@code "Resource not found"} - so a caller could tell "exists in another tenant"
     * from "does not exist at all". The literal that used to pin the defect here is now the
     * contract literal of ADR-018, and the proof of the oracle is the byte-identity asserted in
     * {@link #whenForeignAndUnknownSubject_thenBodiesAreByteIdentical()}.</p>
     *
     * <p>BUG-ACL-03 (resolved in B8.1-fix): the denial is now also a traceable security event
     * (OWASP A09), so the audit operation is no longer zero - zero remains the answer for
     * {@code node_grant}.</p>
     */
    @Test
    @DisplayName("SEC-05: a USER subject of another tenant is 404 and persists no grant")
    void whenUserSubjectOfAnotherTenant_then404AndZeroGrant() throws Exception {
        String key = KEY + UUID.randomUUID();

        String body = mockMvc.perform(put(folderPermissions()).header("Authorization", adminA())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key, true, manageGrant(MEMBER_MB))))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        // BUG-ACL-01 resolved: the literal is the ADR-018 anti-oracle one, not the identity's.
        assertThat(body).isEqualTo(ANTI_ORACLE_BODY);
        assertThat(grantsOf(FIXTURE_COMPANY, FIXTURE_FOLDER)).isZero();
        // BUG-ACL-03 resolved: the denial is audited, and the key is not reserved by that audit.
        assertThat(auditOperations(FIXTURE_COMPANY)).isOne();
        assertThat(rejectionErrorCodes(FIXTURE_COMPANY)).containsExactly(SUBJECT_CROSS_TENANT_ERROR);
    }

    @Test
    @DisplayName("SEC-05: a GROUP subject of another tenant is 404 and persists no grant")
    void whenGroupSubjectOfAnotherTenant_then404AndZeroGrant() throws Exception {
        mockMvc.perform(put(folderPermissions()).header("Authorization", adminA())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), true, manageGroupGrant(GROUP_B))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"));

        assertThat(grantsOf(FIXTURE_COMPANY, FIXTURE_FOLDER)).isZero();
        assertThat(rejectionErrorCodes(FIXTURE_COMPANY)).containsExactly(SUBJECT_CROSS_TENANT_ERROR);
    }

    @Test
    @DisplayName("SEC-05: an unknown subject id is the same 404 as a cross-tenant subject")
    void whenUnknownSubjectId_thenSameGeneric404() throws Exception {
        mockMvc.perform(put(folderPermissions()).header("Authorization", adminA())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), true, manageGrant(UUID.randomUUID()))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"));
    }

    /**
     * B8.1-fix etapa 3 (Y-1, OBRIGATÓRIO): the <strong>intentional</strong> status of a grant request
     * that arrives with no tenant context. A valid JWT without a {@code companyId} claim is refused by
     * the {@code @TenantScoped} guard (ADR-015) with the same anti-oracle {@code 404} - and, critically,
     * <em>no</em> {@code REJECTED} / {@code ACL_SUBJECT_CROSS_TENANT} row is written, because no subject
     * denial happened: the request never reached the subject lookup.
     *
     * <p>Why this test exists. Until B8.1-fix etapa 3 the subject check wrapped the origin call in
     * {@code catch (BaseException e) { throw new TenantResourceNotFoundException(...) }}, which also
     * converted the origin's answers for "the caller has no tenant context" into that {@code 404}: the
     * status of this path was decided by an over-broad normalizer, so a regression of it would have been
     * invisible. Pinning the status here makes the path intentional and, because the row count is
     * asserted too, proves that a {@code 404} on this path is not (and must not become) an audited
     * security event.</p>
     *
     * <p>Correction of a premise of the review that asked for this test: the {@code 300} from
     * {@code TenantRequiredException} is <strong>not</strong> reachable from this path.
     * {@code TenantRequiredException} is raised only by {@code AuthServiceImpl} (the login flow, when
     * the user is an ACTIVE member of more than one company), and {@code GroupServiceImpl
     * #requireCompanyId} raises {@code DomainException} - not {@code TenantRequiredException}. The
     * ACL routes are all {@code @TenantScoped}, so the guard answers before any service is reached.
     * The status actually observed and pinned here is therefore the intentional {@code 404}.</p>
     */
    @Test
    @DisplayName("SEC-05: a grant request without a tenant context is 404 and is not audited as a denial")
    void whenNoTenantContext_thenIntentional404WithoutAnyDenialAudit() throws Exception {
        String body = mockMvc.perform(put(folderPermissions())
                        .header("Authorization", bearerWithoutCompany("COMPANY_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), true, manageGrant(MEMBER_MB))))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        assertThat(body)
                .as("a request without a tenant context answers the same anti-oracle body")
                .isEqualTo(ANTI_ORACLE_BODY);
        DeniedProjectionAssert.assertDeniedBodyIsClean(body,
                FIXTURE_MAIL_LOCAL_PART, FIXTURE_MAIL_DOMAIN);
        assertThat(grantsOf(FIXTURE_COMPANY, FIXTURE_FOLDER)).isZero();
        assertThat(auditOperations(FIXTURE_COMPANY))
                .as("no denial happened, so no security event may be recorded")
                .isZero();
        assertThat(rejectionErrorCodes(FIXTURE_COMPANY)).isEmpty();
    }

    /**
     * B8.1-fix etapa 3 (Y-3): pins the matrix row that a denied request containing an
     * {@code EVERYONE} subject produces {@code event_action = 'EVERYONE_EXPOSE'} with
     * {@code outcome = 'REJECTED'} - and, above all, pins that no {@code EVERYONE_EXPOSE} row with
     * {@code outcome = 'SUCCESS'} exists. The row is required by the CHECK
     * {@code chk_acl_audit_event_subject_action} (which admits only {@code EVERYONE_EXPOSE} /
     * {@code EVERYONE_REVOKE} for {@code subject_type = 'EVERYONE'}) and no public exposure occurred.
     * A consumer that counts {@code event_action = 'EVERYONE_EXPOSE'} without filtering on
     * {@code outcome} reports an exposure that never happened, so the requirement is now a test and a
     * comment on {@code PermissionApplicationServiceImpl#rejectedEvents}, not only prose in the SPEC.
     */
    @Test
    @DisplayName("SEC-05/A09: a denied request with an EVERYONE subject is an EVERYONE_EXPOSE row with outcome REJECTED")
    void whenEveryOneIsRequestedWithAForeignSubject_thenTheRejectionRowIsExposeWithRejectedOutcome() throws Exception {
        String body = mockMvc.perform(put(folderPermissions()).header("Authorization", adminA())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), true,
                                manageGrant(MEMBER_MB), everyoneGrant())))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).isEqualTo(ANTI_ORACLE_BODY);
        assertThat(grantsOf(FIXTURE_COMPANY, FIXTURE_FOLDER))
                .as("a rejected request never writes a grant, not even a public one").isZero();

        assertThat(everyoneExposeOutcomes(FIXTURE_COMPANY))
                .as("the row exists because the CHECK demands it, and it must be REJECTED")
                .containsExactly("REJECTED");
        assertThat(everyoneExposeOutcomes(FIXTURE_COMPANY))
                .as("no public exposure happened: no EVERYONE_EXPOSE row may carry SUCCESS")
                .doesNotContain("SUCCESS");
        assertThat(auditEventActions(FIXTURE_COMPANY))
                .as("the foreign subject is still recorded as a grant attempt, never as an exposure")
                .containsExactlyInAnyOrder("GRANT_ADDED", "EVERYONE_EXPOSE");
    }

    /**
     * SEC-02 core, BUG-ACL-01 (fixed in B8.1-fix): the anti-oracle is proven by <em>identity</em>
     * of the two bodies, not by a literal copied twice. A subject that exists in another tenant and
     * a subject id that does not exist anywhere must produce byte-identical answers, otherwise the
     * response is an enumerable oracle over {@code company_user} ids.
     */
    @Test
    @DisplayName("SEC-02: a cross-tenant subject and an unknown subject answer byte-identically")
    void whenForeignAndUnknownSubject_thenBodiesAreByteIdentical() throws Exception {
        String foreign = submitManageGrantFor(MEMBER_MB);
        String unknown = submitManageGrantFor(UUID.randomUUID());

        assertThat(foreign).as("cross-tenant subject must answer the anti-oracle 404").isEqualTo(ANTI_ORACLE_BODY);
        assertThat(unknown).isEqualTo(ANTI_ORACLE_BODY);
        assertThat(foreign)
                .as("the existence of a company_user of another tenant must not be observable: %s", foreign)
                .isEqualTo(unknown);
    }

    /**
     * SEC-05 + OWASP A09, BUG-ACL-03 (fixed in B8.1-fix): the anti-oracle denial is refused
     * <em>and</em> audited. Both halves matter - zero grant proves the deny, a {@code REJECTED}
     * operation plus child events prove the traceability ("who probed a subject of another
     * company, how many times"). The audit never answers the caller: the body stays the generic
     * {@code 404} and stays inside the closed anti-PII projection.
     */
    @Test
    @DisplayName("SEC-05/A09: an anti-oracle denial is audited as REJECTED and writes no grant")
    void whenSubjectDeniedByAntiOracle_thenRejectionIsAuditedAndGrantsNothing() throws Exception {
        String foreign = submitManageGrantFor(MEMBER_MB);
        String unknown = submitManageGrantFor(UUID.randomUUID());

        assertThat(foreign).isEqualTo(ANTI_ORACLE_BODY);
        assertThat(unknown).isEqualTo(foreign);
        DeniedProjectionAssert.assertDeniedBodyIsClean(foreign,
                FIXTURE_MAIL_LOCAL_PART, FIXTURE_MAIL_DOMAIN);

        assertThat(grantsOf(FIXTURE_COMPANY, FIXTURE_FOLDER)).as("the denial must write no grant").isZero();

        assertThat(rejectionErrorCodes(FIXTURE_COMPANY))
                .as("both denials must be traceable as REJECTED with the subject error code")
                .containsExactly(SUBJECT_CROSS_TENANT_ERROR, SUBJECT_CROSS_TENANT_ERROR);
        assertThat(rejectedOutcomes(FIXTURE_COMPANY))
                .as("a REJECTED operation requires REJECTED children")
                .containsExactly("REJECTED", "REJECTED");
        assertThat(auditEventActions(FIXTURE_COMPANY))
                .as("a denied subject is never a grant")
                .doesNotContain("EVERYONE_EXPOSE");
    }

    /**
     * SEC-05 + A09, BUG-ACL-03: the audit of a denial must not reserve the caller's idempotency
     * key, otherwise a cross-tenant typo would poison the retry of the corrected request.
     */
    @Test
    @DisplayName("SEC-05/A09: an audited anti-oracle denial does not reserve the idempotency key")
    void whenForeignSubjectDenied_thenKeyIsNotReservedByTheAudit() throws Exception {
        String key = KEY + UUID.randomUUID();

        mockMvc.perform(put(folderPermissions()).header("Authorization", adminA())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key, true, manageGrant(MEMBER_MB))))
                .andExpect(status().isNotFound());
        mockMvc.perform(put(folderPermissions()).header("Authorization", adminA())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key, true, manageGrant(MEMBER_MB))))
                .andExpect(status().isNotFound());

        // Two denials of the same key: the audit of the first did not occupy it (no replay, no 409).
        assertThat(rejectionErrorCodes(FIXTURE_COMPANY)).hasSize(2);

        mockMvc.perform(put(folderPermissions()).header("Authorization", adminA())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key, true, manageGrant(FIXTURE_MEMBER_MEMBERSHIP))))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("SEC-05: a rejected foreign subject does not burn the idempotency key")
    void whenForeignSubjectRejected_thenKeyRemainsUsable() throws Exception {
        String key = KEY + UUID.randomUUID();

        mockMvc.perform(put(folderPermissions()).header("Authorization", adminA())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key, true, manageGrant(MEMBER_MB))))
                .andExpect(status().isNotFound());

        mockMvc.perform(put(folderPermissions()).header("Authorization", adminA())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key, true, manageGrant(FIXTURE_MEMBER_MEMBERSHIP))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grants.length()").value(1));
    }

    @Test
    @DisplayName("SEC-05: a group of the own tenant is accepted")
    void whenGroupSubjectOfOwnTenant_then200() throws Exception {
        mockMvc.perform(put(folderPermissions()).header("Authorization", adminA())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), true, manageGroupGrant(FIXTURE_GROUP))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grants.length()").value(1))
                .andExpect(jsonPath("$.grants[0].subjectType").value("GROUP"));
    }

    @Test
    @DisplayName("SEC-05: an EVERYONE grant of another tenant grants nothing here")
    void whenEveryoneGrantedInOtherTenant_thenItGrantsNothingHere() throws Exception {
        grantRootManage(COMPANY_B, ROOT_B, MEMBER_MB);
        // Tenant B opens its own root to EVERYONE.
        mockMvc.perform(put("/internal/folders/" + ROOT_B + "/permissions").header("Authorization", adminB())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), true,
                                manageGrant(MEMBER_MB), everyoneGrant())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warnings[0].code").value("EVERYONE_PUBLIC_EXPOSURE"));

        assertThat(everyoneRows(COMPANY_B, ROOT_B)).isOne();
        assertThat(everyoneRows(FIXTURE_COMPANY, FIXTURE_ROOT)).isZero();

        // Tenant A: the folder is closed and only the admin has MANAGE, so a member is refused.
        mockMvc.perform(get("/internal/folders/" + FIXTURE_FOLDER + "/permissions")
                        .header("Authorization", memberA()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"));
        // The same member is refused on a node of tenant B even though EVERYONE is granted there:
        // EVERYONE never crosses the tenant boundary.
        mockMvc.perform(get("/internal/folders/" + ROOT_B + "/permissions")
                        .header("Authorization", adminA()))
                .andExpect(status().isNotFound());
    }

    private int grantsOf(UUID companyId, UUID resourceId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ?", Integer.class, companyId, resourceId);
        return count == null ? 0 : count;
    }

    private int everyoneRows(UUID companyId, UUID resourceId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_everyone = TRUE", Integer.class, companyId, resourceId);
        return count == null ? 0 : count;
    }

    private int auditOperations(UUID companyId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_operation WHERE company_id = ?", Integer.class, companyId);
        return count == null ? 0 : count;
    }

    /** Body of a {@code PUT} that carries a single MANAGE grant for the given USER subject. */
    private String submitManageGrantFor(UUID subjectUserId) throws Exception {
        return mockMvc.perform(put(folderPermissions()).header("Authorization", adminA())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), true, manageGrant(subjectUserId))))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
    }

    private List<String> rejectionErrorCodes(UUID companyId) {
        return jdbcTemplate.queryForList(
                "SELECT error_code FROM acl_audit_operation WHERE company_id = ? AND outcome = 'REJECTED' "
                        + "ORDER BY occurred_at, operation_id", String.class, companyId);
    }

    private List<String> rejectedOutcomes(UUID companyId) {
        return jdbcTemplate.queryForList(
                "SELECT outcome FROM acl_audit_event WHERE company_id = ? ORDER BY occurred_at, event_id",
                String.class, companyId);
    }

    private List<String> auditEventActions(UUID companyId) {
        return jdbcTemplate.queryForList(
                "SELECT event_action FROM acl_audit_event WHERE company_id = ?", String.class, companyId);
    }

    /**
     * Outcomes of the {@code EVERYONE_EXPOSE} rows only - the exact query a consumer that wants
     * "public exposures that really happened" must run (Y-3).
     */
    private List<String> everyoneExposeOutcomes(UUID companyId) {
        return jdbcTemplate.queryForList(
                "SELECT outcome FROM acl_audit_event WHERE company_id = ? AND subject_type = 'EVERYONE' "
                        + "AND event_action = 'EVERYONE_EXPOSE' ORDER BY event_id", String.class, companyId);
    }

    private String folderPermissions() {
        return "/internal/folders/" + FIXTURE_FOLDER + "/permissions";
    }

    private String manageGrant(UUID companyUserId) {
        return "{\"subjectType\":\"USER\",\"subjectUserId\":\"" + companyUserId
                + "\",\"permissions\":[\"READ\",\"WRITE\",\"DELETE\",\"MANAGE\"]}";
    }

    private String manageGroupGrant(UUID groupId) {
        return "{\"subjectType\":\"GROUP\",\"subjectGroupId\":\"" + groupId
                + "\",\"permissions\":[\"READ\",\"WRITE\",\"DELETE\",\"MANAGE\"]}";
    }

    private String everyoneGrant() {
        return "{\"subjectType\":\"EVERYONE\",\"permissions\":[\"READ\"]}";
    }

    private String payload(String idempotencyKey, boolean confirm, String... grants) {
        return "{\"idempotencyKey\":\"" + idempotencyKey + "\",\"confirmPublicExposure\":" + confirm
                + ",\"grants\":[" + String.join(",", grants) + "]}";
    }
}
