package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * BE-01 + BE-02 + the stable error contract of the root family
 * ({@code acl-root-everyone-permissao-perdida}, P0).
 *
 * <p>This class is the <b>class</b> of the defect, not the reported case. It pins three separate
 * properties of the same invariant, so that relaxing any one of them turns a test red:</p>
 * <ol>
 *   <li><b>writer never produces</b> - a replace whose only {@code MANAGE} is {@code EVERYONE} is
 *       refused with {@code 409}, the four content endpoints keep answering {@code 200} for the
 *       admin <em>and</em> for a member who took no part in it, and the database holds no
 *       {@code subject_everyone = TRUE} row on the root (asserted against the database, never from
 *       the response body);</li>
 *   <li><b>reader still refuses</b> - a root that <em>is</em> in that state - which is the state a
 *       tenant broken before this batch, or a direct database write, still carries - answers
 *       {@code 503} with the machine code and the machine reason on all four endpoints, for both
 *       roles. This is the only test that fails if
 *       {@code RootAccessStateReaderImpl}'s {@code subject_everyone = FALSE} predicate is relaxed;</li>
 *   <li><b>the pair</b> - one fixture, one tenant, both answers asserted together, so that opening
 *       the reader alone leaves the writer red and closing the writer alone leaves the reader
 *       red;</li>
 *   <li><b>both writers</b> - {@code node_grant} has TWO writers and the invariant is audited on
 *       each of them. {@code replaceAll} is the payload half; {@code deleteGrant} (P4) is the
 *       removal half, where the sibling guard counted MANAGE <em>rows</em> and therefore accepted a
 *       removal that left {@code EVERYONE} alone. Both go through the one {@code RootWriteGuard},
 *       and the DELETE case exercises writer and reader over the same state.</li>
 *   <li><b>the exit stays open</b> - a guard with no way through is not a fix, it is a lock. The
 *       admin who produced the broken state can remove the {@code EVERYONE} grant and get a
 *       {@code 204}; that path is asserted, because a future hardening that refuses it would strand
 *       the tenants that are broken <em>now</em>, which is precisely when being locked out is an
 *       emergency.</li>
 * </ol>
 */
class RootEveryoneLockoutIT extends AbstractIT {

    private static final String KEY = "root-everyone:";

    private String admin() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
    }

    private String member() {
        return bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_MEMBER");
    }

    @BeforeEach
    void seed() {
        seedSecureAclFixture();
        // The member needs a real READ on the root, or the endpoints below would answer the
        // anti-oracle 404 and this test would pass without the root gate ever being consulted. With
        // the grant in place the ONLY thing that can stop a member from reading is `requireReadableRoot`.
        grantDirect(FIXTURE_COMPANY, br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType.FOLDER,
                FIXTURE_ROOT, FIXTURE_MEMBER_MEMBERSHIP,
                br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel.READ);
    }

    // ================================================================ writer

    @Test
    @DisplayName("BE-01: EVERYONE as the only MANAGE on the root is 409 and the tenant keeps reading")
    void whenRootReplaceLeavesEveryoneAsOnlyManage_then409AndTenantStillReads() throws Exception {
        assertThat(rootEveryoneRows()).isZero();

        mockMvc.perform(put("/internal/folders/" + FIXTURE_ROOT + "/permissions")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), everyoneManage())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_MANAGE_REQUIRED"));

        // The database is the source of truth for the invariant: a 409 that still wrote the row
        // would leave the tenant just as dead, with a truthful status code.
        assertThat(rootEveryoneRows())
                .as("a refused replace must not persist an EVERYONE row on the root")
                .isZero();
        assertThat(rootManageRows()).isOne();
        for (String endpoint : contentEndpoints()) {
            assertThat(statusOf(admin(), endpoint))
                    .as("admin keeps reading %s after the refusal", endpoint).isEqualTo(200);
            assertThat(statusOf(member(), endpoint))
                    .as("member keeps reading %s after the refusal", endpoint).isEqualTo(200);
        }
    }

    @Test
    @DisplayName("BE-01b: a MANAGE kept only by a BLOCKED membership is refused on the root")
    void whenRootReplaceKeepsOnlyBlockedMembershipManage_then409() throws Exception {
        blockMembership(FIXTURE_MEMBER_MEMBERSHIP);

        mockMvc.perform(put("/internal/folders/" + FIXTURE_ROOT + "/permissions")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), everyoneManage(), memberManage())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_MANAGE_REQUIRED"));

        assertThat(rootEveryoneRows()).isZero();
    }

    @Test
    @DisplayName("BE-01b: a MANAGE kept only by a membership whose user is globally blocked is refused")
    void whenRootReplaceKeepsOnlyGloballyBlockedUserManage_then409() throws Exception {
        jdbcTemplate.update("UPDATE app_user SET status = 'BLOCKED_GLOBAL' WHERE id = ?",
                FIXTURE_MEMBER_USER);

        mockMvc.perform(put("/internal/folders/" + FIXTURE_ROOT + "/permissions")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), everyoneManage(), memberManage())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_MANAGE_REQUIRED"));

        assertThat(rootEveryoneRows()).isZero();
    }

    @Test
    @DisplayName("BE-01b: a MANAGE kept only by an INACTIVE group is refused on the root")
    void whenRootReplaceKeepsOnlyInactiveGroupManage_then409() throws Exception {
        jdbcTemplate.update("UPDATE organization_group SET status = 'INACTIVE' WHERE id = ? AND company_id = ?",
                FIXTURE_GROUP, FIXTURE_COMPANY);

        mockMvc.perform(put("/internal/folders/" + FIXTURE_ROOT + "/permissions")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), everyoneManage(), groupManage())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_MANAGE_REQUIRED"));

        assertThat(rootEveryoneRows()).isZero();
    }

    @Test
    @DisplayName("BE-01c: EVERYONE MANAGE beside an ACTIVE identifiable MANAGE is accepted")
    void whenRootReplaceKeepsEveryoneManageBesideActiveIdentifiableManage_then200() throws Exception {
        mockMvc.perform(put("/internal/folders/" + FIXTURE_ROOT + "/permissions")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), everyoneManage(), memberManage())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grants[?(@.subjectType == 'EVERYONE')].level").value("MANAGE"));

        // EVERYONE really does carry MANAGE on the root here: the rule forbids it as the ONLY
        // carrier, not as a carrier. A fix that rejected any EVERYONE MANAGE would go red here.
        assertThat(rootEveryoneRows()).isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_everyone = TRUE AND level = 4",
                Integer.class, FIXTURE_COMPANY, FIXTURE_ROOT)).isOne();
        for (String endpoint : contentEndpoints()) {
            assertThat(statusOf(admin(), endpoint)).as("admin reads %s", endpoint).isEqualTo(200);
        }
    }

    @Test
    @DisplayName("BE-01: off the root, EVERYONE as the only MANAGE is untouched by the root rule")
    void whenNonRootReplaceLeavesEveryoneAsOnlyManage_thenStillGovernedByTheSiblingGuard() throws Exception {
        // FIXTURE_FOLDER inherits, so the closed-node guard does not apply there. This pins the
        // SCOPE of the new rule: it is the root's, and the root's alone.
        mockMvc.perform(put("/internal/folders/" + FIXTURE_FOLDER + "/permissions")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), everyoneManage())))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("BE-01d: a MANAGE kept only by a BLOCKED membership and no EVERYONE is refused (was 200)")
    void whenRootReplaceKeepsOnlyBlockedMembershipManageAndNoEveryone_then409() throws Exception {
        // The behaviour CHANGE this pins: before the root rule, a payload whose only MANAGE belonged
        // to a BLOCKED membership carried a MANAGE at all, so the sibling guard (`keepsManage`) was
        // satisfied and the replace answered 200 — writing a state the reader then calls a dead
        // tenant. Nothing here has an EVERYONE grant, so the ONLY reason to refuse is the ACTIVE
        // requirement: that is why this case needs its own line instead of riding on the
        // `everyoneManage()` cases, which would pass for the wrong reason.
        blockMembership(FIXTURE_MEMBER_MEMBERSHIP);

        mockMvc.perform(put("/internal/folders/" + FIXTURE_ROOT + "/permissions")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), memberManage())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_MANAGE_REQUIRED"));

        // Replace-all semantics: the refused payload would have DROPPED the admin's own MANAGE, so
        // a write that went through would have left the root with no identifiable carrier at all.
        assertThat(rootIdentifiableManageRows())
                .as("a refused replace must not drop the admin's MANAGE from the root").isOne();
        for (String endpoint : contentEndpoints()) {
            assertThat(statusOf(admin(), endpoint)).as("admin reads %s", endpoint).isEqualTo(200);
        }
    }

    // ================================================================ writer, second pipeline

    /**
     * The SECOND writer of the {@code node_grant} aggregate, and the vector BE-01 did not close.
     *
     * <p>{@code requireAnotherManageOnClosedNode} counted MANAGE <em>rows</em>: "is there another
     * MANAGE besides the one being removed" is true for {@code EVERYONE MANAGE}, so the DELETE of the
     * admin's own grant was accepted and left {@code EVERYONE} as the only carrier — the dead state,
     * reached without any malformed payload. The same rule, the same predicate, the same
     * {@code 409}: applied here, through {@code RootWriteGuard}, before the row count.</p>
     */
    @Test
    @DisplayName("P4: deleting the identifiable MANAGE on the root is 409, and reader/writer agree on the state")
    void whenRootDeleteLeavesEveryoneAsOnlyManage_then409AndTheSameStateStillReads() throws Exception {
        // The state the vector needs: EVERYONE MANAGE beside an identifiable MANAGE.
        mockMvc.perform(put("/internal/folders/" + FIXTURE_ROOT + "/permissions")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), everyoneManage(), adminManage())))
                .andExpect(status().isOk());
        assertThat(rootEveryoneRows()).isOne();
        assertThat(rootIdentifiableManageRows()).isOne();

        // Writer half: the removal is refused, so the state never becomes the dead one.
        UUID adminGrantId = adminRootManageGrantId();
        mockMvc.perform(delete("/internal/folders/" + FIXTURE_ROOT + "/permissions/" + adminGrantId)
                        .header("Authorization", admin())
                        .header("Idempotency-Key", KEY + UUID.randomUUID()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_MANAGE_REQUIRED"));

        assertThat(adminRootManageGrantId())
                .as("a refused delete must not remove the identifiable MANAGE").isEqualTo(adminGrantId);
        assertThat(rootIdentifiableManageRows())
                .as("subject_everyone must not become the only MANAGE on the root").isOne();

        // Reader half, on the SAME state — no fixture is rebuilt between the two halves. This is the
        // pair: the writer refuses to produce the state the reader would reject, and the reader
        // confirms the state that survived is a readable tenant, for the admin AND for a member who
        // took no part in any of it.
        for (String endpoint : contentEndpoints()) {
            assertThat(statusOf(admin(), endpoint))
                    .as("admin keeps reading %s after the refused delete", endpoint).isEqualTo(200);
            assertThat(statusOf(member(), endpoint))
                    .as("member keeps reading %s after the refused delete", endpoint).isEqualTo(200);
        }
    }

    @Test
    @DisplayName("P4: a delete that leaves an identifiable MANAGE on the root is still accepted")
    void whenRootDeleteKeepsAnActiveIdentifiableManage_then204() throws Exception {
        // The negative half, and the reason a blanket refusal would be wrong: removing a READ grant
        // does not touch the MANAGE carriers, and neither does removing the MANAGE of a subject the
        // root still has another MANAGE for. Both are ordinary writes and must keep answering.
        UUID memberReadGrantId = grantIdOf(FIXTURE_MEMBER_MEMBERSHIP, 1);

        mockMvc.perform(delete("/internal/folders/" + FIXTURE_ROOT + "/permissions/" + memberReadGrantId)
                        .header("Authorization", admin())
                        .header("Idempotency-Key", KEY + UUID.randomUUID()))
                .andExpect(status().isNoContent());

        assertThat(grantIdOf(FIXTURE_MEMBER_MEMBERSHIP, 1)).isNull();
        assertThat(rootIdentifiableManageRows()).isOne();
    }

    @Test
    @DisplayName("Recuperação por autoserviço: o admin que criou o lockout o desfaz — 204 ao remover o EVERYONE")
    void whenTheAdminRemovesTheEveryoneGrantTheyThemselvesAdded_then204AndTheTenantKeepsReading()
            throws Exception {
        // The exit from the P0, and the one path that was working but NOT pinned. Until now the suite
        // proved what the writer REFUSES; nothing proved that the door it deliberately leaves open
        // stays open. A future hardening that generalises the guard into "the root must never carry an
        // EVERYONE grant" would refuse this DELETE with a 409/422 — a correct-looking rule that
        // strands a tenant that is broken RIGHT NOW, in the one state where being locked out is the
        // emergency. That regression has to turn this suite red, which is the only reason this test
        // exists.
        //
        // Setup is the state the P0 actually produced: EVERYONE MANAGE accepted alongside an ACTIVE
        // identifiable MANAGE. The admin's own grant is the survivor, so removing the EVERYONE row
        // leaves the root governable — `requireRootKeepsIdentifiableManageAfterRemoval` finds the
        // active admin through the same predicate the reader uses and lets the write stand.
        //
        // `memberRead()` is in the payload on purpose. A replace REPLACES the whole set, so leaving it
        // out would wipe the member's direct READ that `@BeforeEach` seeded — and the member would
        // then be reading the root *through the EVERYONE grant*, which is precisely the grant this test
        // removes. Keeping the member's own READ makes the final assertion say what it should: the
        // tenant stays readable because real grants survived, not because a public one did.
        mockMvc.perform(put("/internal/folders/" + FIXTURE_ROOT + "/permissions")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), everyoneManage(), adminManage(),
                                memberRead())))
                .andExpect(status().isOk());
        assertThat(rootEveryoneRows()).isOne();
        assertThat(rootIdentifiableManageRows()).isOne();
        UUID everyoneGrantId = everyoneRootGrantId();
        assertThat(everyoneGrantId).as("the EVERYONE row must exist to be removable").isNotNull();

        // The removal. 204, not 409: the survivor is an identifiable, active subject.
        mockMvc.perform(delete("/internal/folders/" + FIXTURE_ROOT + "/permissions/" + everyoneGrantId)
                        .header("Authorization", admin())
                        .header("Idempotency-Key", KEY + UUID.randomUUID()))
                .andExpect(status().isNoContent());

        assertThat(rootEveryoneRows())
                .as("the self-service exit must actually remove the EVERYONE row").isZero();

        // The admin's own row is untouched — the guard refuses the removal that would strand the
        // root, and this asserts the other half: the removal it ALLOWS leaves the carrier alone.
        assertThat(adminRootManageGrantId())
                .as("the surviving identifiable MANAGE must not be collateral damage")
                .isNotNull();
        assertThat(rootIdentifiableManageRows())
                .as("the admin keeps MANAGE after recovering the root").isOne();

        // And the tenant is readable, for the admin who repaired it and for a member who took no part
        // in any of it. A 204 that left the tenant unreadable would be a repair that breaks the tenant.
        for (String endpoint : contentEndpoints()) {
            assertThat(statusOf(admin(), endpoint))
                    .as("admin keeps reading %s after the self-service recovery", endpoint).isEqualTo(200);
            assertThat(statusOf(member(), endpoint))
                    .as("member keeps reading %s after the self-service recovery", endpoint).isEqualTo(200);
        }
    }

    // ================================================================ reader

    @Test
    @DisplayName("Pino do reader: a root whose only MANAGE is EVERYONE answers 503 ROOT_REPAIR_REQUIRED")
    void whenRootOnlyEveryoneManagePersisted_thenEveryContentEndpoint503() throws Exception {
        breakRootIntoEveryoneOnlyManage();

        for (String endpoint : contentEndpoints()) {
            MvcResult adminResult = performAs(admin(), endpoint);
            adminResult.getResponse();
            assertThat(adminResult.getResponse().getStatus())
                    .as("admin on %s", endpoint).isEqualTo(503);
            assertRootRepairBody(adminResult, "ROOT_MANAGE_MISSING", endpoint, "admin");

            MvcResult memberResult = performAs(member(), endpoint);
            assertThat(memberResult.getResponse().getStatus())
                    .as("member on %s", endpoint).isEqualTo(503);
            assertRootRepairBody(memberResult, "ROOT_MANAGE_MISSING", endpoint, "member");
        }
    }

    @Test
    @DisplayName("Pino de coerência (par): o writer recusa o estado que o reader rejeita, no mesmo tenant")
    void whenWriterAndReaderAreBothExercisedOnTheSameState_thenWriterRedAndReaderRed() throws Exception {
        // 1. The writer half: the very payload that produces the dead state is refused.
        mockMvc.perform(put("/internal/folders/" + FIXTURE_ROOT + "/permissions")
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), everyoneManage())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_MANAGE_REQUIRED"));
        assertThat(rootEveryoneRows()).isZero();

        // 2. The reader half: the state itself - reached only by direct SQL now - still answers 503.
        breakRootIntoEveryoneOnlyManage();
        for (String endpoint : contentEndpoints()) {
            MvcResult result = performAs(admin(), endpoint);
            assertThat(result.getResponse().getStatus())
                    .as("reader half on %s", endpoint).isEqualTo(503);
            assertRootRepairBody(result, "ROOT_MANAGE_MISSING", endpoint, "admin");
        }
    }

    @Test
    @DisplayName("Contrato: the 503 body carries code and reason, with message and status byte-identical")
    void whenRootIsBroken_thenBodyCarriesCodeAndReason() throws Exception {
        breakRootIntoEveryoneOnlyManage();

        MvcResult result = performAs(admin(), contentEndpoints().getFirst());
        assertThat(result.getResponse().getStatus()).isEqualTo(503);

        String payload = result.getResponse().getContentAsString();
        assertThat(payload).contains("\"code\":\"ROOT_REPAIR_REQUIRED\"");
        assertThat(payload).contains("\"reason\":\"ROOT_MANAGE_MISSING\"");
        assertThat(payload).contains("\"status\":503");
        assertThat(payload).contains(
                "\"message\":\"ROOT_REPAIR_REQUIRED: root has no valid MANAGE grant; "
                        + "authorized human repair and audit are required\"");
    }

    @Test
    @DisplayName("Contrato: uma resposta que não é da família raiz não carrega code/reason de raiz")
    void whenHealthyRoot_thenNoRootRepairAnywhereInTheBody() throws Exception {
        // The negative half of the contract, over the same four endpoints: while the root is
        // healthy none of them may mention the root family at all, so a client branching on
        // `code`/`reason` can never be misled by a borrowed literal.
        for (String endpoint : contentEndpoints()) {
            String payload = performAs(admin(), endpoint).getResponse().getContentAsString();
            assertThat(payload).as("%s", endpoint).doesNotContain("ROOT_REPAIR_REQUIRED");
        }
    }

    // ================================================================ the other reasons, real path

    @Test
    @DisplayName("Contrato: um tenant SEM raiz responde 503 com reason=ROOT_MISSING, lido pelo reader")
    void whenRootRowIsMissing_then503WithRootMissingReason() throws Exception {
        // The real path, not the handler: the row is deleted in the database and the request goes
        // through the whole fan-out. Building the exception by hand would only prove that
        // `GlobalExceptionHandler` renders an envelope — which is a fact about the advice, not
        // about the root — and `RootClosedIT` already covers the sentence on this path without ever
        // naming the cause. What is missing is the CAUSE a client branches on, and the only place
        // it can be read from is the same reader call the other four reasons come from.
        //
        // Bottom-up, because the tenant is genuinely emptied: `folders.parent_id` and
        // `documents.parent_folder_id` are real foreign keys, and a rootless tenant has no subtree
        // either. An `UPDATE` that "un-parents" the children would be a state the schema forbids.
        jdbcTemplate.update("DELETE FROM node_grant WHERE company_id = ?", FIXTURE_COMPANY);
        jdbcTemplate.update("DELETE FROM documents WHERE company_id = ?", FIXTURE_COMPANY);
        jdbcTemplate.update("DELETE FROM folders WHERE company_id = ? AND id <> ?", FIXTURE_COMPANY, FIXTURE_ROOT);
        jdbcTemplate.update("DELETE FROM folders WHERE id = ? AND company_id = ?", FIXTURE_ROOT, FIXTURE_COMPANY);

        // Only the three projections that consult the root gate BEFORE resolving a node. `children`
        // is deliberately absent: it loads the folder by id first, so a root that does not exist is
        // a genuine absence of THAT resource and answers the anti-oracle 404 — the right answer, and
        // dressing it as a root-family 503 would leak the difference between "this folder is gone"
        // and "the tenant's root is gone".
        for (String endpoint : List.of("/internal/folders/tree?depth=1", "/internal/folders",
                "/internal/documents/filter")) {
            MvcResult result = performAs(admin(), endpoint);
            assertThat(result.getResponse().getStatus())
                    .as("admin on %s with no root row", endpoint).isEqualTo(503);
            assertRootRepairBody(result, "ROOT_MISSING", endpoint, "admin");
            assertThat(result.getResponse().getContentAsString())
                    .as("message is byte-identical on %s", endpoint)
                    .contains("\"message\":\"ROOT_REPAIR_REQUIRED: root is missing; "
                            + "authorized human repair and audit are required\"");
        }
    }

    // ================================================================ helpers

    private List<String> contentEndpoints() {
        return List.of(
                "/internal/folders/tree?depth=1",
                "/internal/folders/" + FIXTURE_ROOT + "/children",
                "/internal/folders/" + FIXTURE_ROOT + "/breadcrumb",
                "/internal/documents/filter");
    }

    private MvcResult performAs(String bearer, String endpoint) throws Exception {
        return mockMvc.perform(get(endpoint).header("Authorization", bearer)).andReturn();
    }

    private int statusOf(String bearer, String endpoint) throws Exception {
        return performAs(bearer, endpoint).getResponse().getStatus();
    }

    private void assertRootRepairBody(MvcResult result, String reason, String endpoint, String role)
            throws Exception {
        String payload = result.getResponse().getContentAsString();
        assertThat(payload)
                .as("%s on %s must carry the machine code", role, endpoint)
                .contains("\"code\":\"ROOT_REPAIR_REQUIRED\"");
        assertThat(payload)
                .as("%s on %s must carry the machine reason", role, endpoint)
                .contains("\"reason\":\"" + reason + "\"");
    }

    /**
     * Produces the dead state directly in the database. This is the only way to reach it after the
     * writer is fixed, which is exactly why it is a legitimate fixture: a tenant that was already
     * broken (or a row written by something other than the application service) must keep failing
     * closed.
     */
    private void breakRootIntoEveryoneOnlyManage() {
        jdbcTemplate.update("DELETE FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                + "AND resource_id = ?", FIXTURE_COMPANY, FIXTURE_ROOT);
        jdbcTemplate.update("INSERT INTO node_grant (company_id, resource_type, resource_id, subject_everyone, level) "
                + "VALUES (?, 'FOLDER', ?, TRUE, 4)", FIXTURE_COMPANY, FIXTURE_ROOT);
        assertThat(rootEveryoneRows()).isOne();
    }

    private void blockMembership(UUID companyUserId) {
        jdbcTemplate.update("UPDATE company_user SET status = 'BLOCKED' WHERE id = ? AND company_id = ?",
                companyUserId, FIXTURE_COMPANY);
    }

    private int rootEveryoneRows() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_everyone = TRUE",
                Integer.class, FIXTURE_COMPANY, FIXTURE_ROOT);
        return count == null ? 0 : count;
    }

    private int rootManageRows() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND level = 4",
                Integer.class, FIXTURE_COMPANY, FIXTURE_ROOT);
        return count == null ? 0 : count;
    }

    /**
     * The carriers the READER counts: a MANAGE held by somebody identifiable. Deliberately not the
     * READER's own predicate — the ACTIVE clauses are that query's business and are pinned by
     * {@code RootAccessStateReaderImplTest} and by the reader half of this class. What this counts is
     * the shape the writer must never leave behind: a MANAGE row that is not `subject_everyone`.
     */
    private int rootIdentifiableManageRows() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND level = 4 AND subject_everyone = FALSE",
                Integer.class, FIXTURE_COMPANY, FIXTURE_ROOT);
        return count == null ? 0 : count;
    }

    private UUID adminRootManageGrantId() {
        return grantIdOf(FIXTURE_ADMIN_MEMBERSHIP, 4);
    }

    /** The {@code EVERYONE} row on the root — it has no {@code subject_user_id} to look it up by. */
    private UUID everyoneRootGrantId() {
        List<UUID> ids = jdbcTemplate.queryForList(
                "SELECT id FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_everyone = TRUE",
                UUID.class, FIXTURE_COMPANY, FIXTURE_ROOT);
        return ids.isEmpty() ? null : ids.getFirst();
    }

    private UUID grantIdOf(UUID subjectUserId, int level) {
        List<UUID> ids = jdbcTemplate.queryForList(
                "SELECT id FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_user_id = ? AND level = ?",
                UUID.class, FIXTURE_COMPANY, FIXTURE_ROOT, subjectUserId, level);
        return ids.isEmpty() ? null : ids.getFirst();
    }

    private String adminManage() {
        return "{\"subjectType\":\"USER\",\"subjectUserId\":\"" + FIXTURE_ADMIN_MEMBERSHIP
                + "\",\"permissions\":[\"READ\",\"WRITE\",\"DELETE\",\"MANAGE\"]}";
    }

    private String everyoneManage() {
        return "{\"subjectType\":\"EVERYONE\",\"permissions\":[\"READ\",\"WRITE\",\"DELETE\",\"MANAGE\"]}";
    }

    private String memberManage() {
        return "{\"subjectType\":\"USER\",\"subjectUserId\":\"" + FIXTURE_MEMBER_MEMBERSHIP
                + "\",\"permissions\":[\"READ\",\"WRITE\",\"DELETE\",\"MANAGE\"]}";
    }

    private String memberRead() {
        return "{\"subjectType\":\"USER\",\"subjectUserId\":\"" + FIXTURE_MEMBER_MEMBERSHIP
                + "\",\"permissions\":[\"READ\"]}";
    }

    private String groupManage() {
        return "{\"subjectType\":\"GROUP\",\"subjectGroupId\":\"" + FIXTURE_GROUP
                + "\",\"permissions\":[\"READ\",\"WRITE\",\"DELETE\",\"MANAGE\"]}";
    }

    private String payload(String idempotencyKey, String... grants) {
        return "{\"idempotencyKey\":\"" + idempotencyKey + "\",\"confirmPublicExposure\":true"
                + ",\"grants\":[" + String.join(",", grants) + "]}";
    }
}
