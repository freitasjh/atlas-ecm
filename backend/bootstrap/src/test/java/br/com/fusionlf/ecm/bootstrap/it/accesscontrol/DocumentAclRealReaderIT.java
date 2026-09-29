package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeInheritanceReader;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.document.impl.acl.DocumentNodeInheritanceReader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B6.2 fix — the {@code DOCUMENT} permission routes (P5 list, P6 replace, P7 inheritance, P8
 * delete) against the <b>real</b> {@link DocumentNodeInheritanceReader}.
 *
 * <p>No {@code @TestConfiguration @Primary} reader is declared here on purpose.
 * {@code NodePermissionIT} installs a permissive in-memory {@code TestReader}, which is a
 * <b>fixture</b> and not a production reader: it answers an empty ancestor chain and
 * {@code inherit=true} for every id it was not seeded with, so it can never prove that the real
 * folder/document chain is walked. This class is the regression test of the cross-type
 * {@code ancestorChain} defect, where the guard asked the inheritance flag of a {@code FOLDER}
 * ancestor using {@code ResourceType.DOCUMENT} and every document write answered 404.</p>
 *
 * <p>Fixture: {@code ROOT (inherit=false, MANAGE for the admin)} → {@code FOLDER (inherit=true)}
 * → {@code SUBFOLDER (inherit=true)} → two documents, so the document inherits {@code MANAGE}
 * from the root through real folders. A {@code PLATFORM_ADMIN} membership is also seeded: it has
 * L1 {@code DOCUMENT_WRITE}/{@code DOCUMENT_READ} and no L2 grant at all, which is the only way to
 * exercise the L2 {@code 404}/{@code 403} answers without an L1 denial masking them (ADR-015).</p>
 */
class DocumentAclRealReaderIT extends AbstractIT {

    private static final UUID SUBFOLDER = UUID.fromString("b0000000-0000-4000-8000-000000000041");
    private static final UUID NESTED_DRAFT = UUID.fromString("b0000000-0000-4000-8000-000000000042");
    private static final UUID OTHER_COMPANY = UUID.fromString("b0000000-0000-4000-8000-000000000043");
    private static final UUID OTHER_ADMIN_USER = UUID.fromString("b0000000-0000-4000-8000-000000000044");
    private static final UUID OTHER_ADMIN_MEMBERSHIP = UUID.fromString("b0000000-0000-4000-8000-000000000045");
    private static final UUID PLATFORM_USER = UUID.fromString("b0000000-0000-4000-8000-000000000046");
    private static final UUID PLATFORM_MEMBERSHIP = UUID.fromString("b0000000-0000-4000-8000-000000000047");
    private static final String KEY = "document-real-reader:";

    @Autowired
    private NodeInheritanceReader inheritanceReader;

    @BeforeEach
    void seed() {
        seedSecureAclFixture();
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', 'Sub', ?, 2, TRUE)",
                SUBFOLDER, FIXTURE_COMPANY, FIXTURE_FOLDER,
                "/" + FIXTURE_ROOT + "/" + FIXTURE_FOLDER + "/" + SUBFOLDER + "/");
        jdbcTemplate.update("INSERT INTO documents (id, company_id, parent_folder_id, title, status, "
                        + "inherit_permissions) VALUES (?, ?, ?, ?, 'DRAFT', TRUE)",
                NESTED_DRAFT, FIXTURE_COMPANY, SUBFOLDER, "Nested DRAFT");
        seedMembership(PLATFORM_USER, PLATFORM_MEMBERSHIP, FIXTURE_COMPANY,
                "platform-real-reader@example.invalid", "Platform Real Reader");
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                OTHER_COMPANY, "Other Real Reader Company", "Other Real Reader Company", "90000000000900",
                "other-real-reader", "other-real-reader@example.invalid");
        seedMembership(OTHER_ADMIN_USER, OTHER_ADMIN_MEMBERSHIP, OTHER_COMPANY,
                "other-real-reader-admin@example.invalid", "Other Real Reader Admin");
    }

    private void seedMembership(UUID userId, UUID companyUserId, UUID companyId, String email, String name) {
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                userId, email, name);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES (?, ?, ?, 'ACTIVE')",
                companyUserId, companyId, userId);
    }

    private String admin() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
    }

    private String member() {
        return bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_MEMBER");
    }

    /** L1 granted by the role, L2 by nothing: only used to reach the L2 answer. */
    private String platformInA() {
        return bearerForCompany(PLATFORM_USER, FIXTURE_COMPANY, PLATFORM_MEMBERSHIP, "PLATFORM_ADMIN");
    }

    private String otherTenantAdmin() {
        return bearerForCompany(OTHER_ADMIN_USER, OTHER_COMPANY, OTHER_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
    }

    private String path(UUID documentId) {
        return "/internal/documents/" + documentId + "/permissions";
    }

    private String key() {
        return KEY + UUID.randomUUID();
    }

    private String userGrant(UUID companyUserId, String... permissions) {
        return "{\"subjectType\":\"USER\",\"subjectUserId\":\"" + companyUserId + "\",\"permissions\":["
                + quoted(permissions) + "]}";
    }

    private String legacyGrant() {
        return "{\"subjectType\":\"EVERYONE\",\"level\":\"MANAGE\"}";
    }

    private String quoted(String... values) {
        StringBuilder builder = new StringBuilder();
        for (String value : values) {
            if (builder.length() > 0) {
                builder.append(',');
            }
            builder.append('"').append(value).append('"');
        }
        return builder.toString();
    }

    private String payload(String idempotencyKey, String... grants) {
        return "{\"idempotencyKey\":\"" + idempotencyKey + "\",\"confirmPublicExposure\":true,\"grants\":["
                + String.join(",", grants) + "]}";
    }

    private UUID grantId(String resourceType, UUID resourceId, UUID subjectUserId) {
        List<UUID> ids = jdbcTemplate.queryForList(
                "SELECT id FROM node_grant WHERE company_id = ? AND resource_type = ? AND resource_id = ? "
                        + "AND subject_user_id = ?",
                UUID.class, FIXTURE_COMPANY, resourceType, resourceId, subjectUserId);
        assertThat(ids).as("the grant must exist for this step").hasSize(1);
        return ids.getFirst();
    }

    private int documentGrantCount(UUID resourceId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'DOCUMENT' "
                        + "AND resource_id = ?",
                Integer.class, FIXTURE_COMPANY, resourceId);
        return count == null ? 0 : count;
    }

    private boolean documentInherits(UUID documentId) {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT inherit_permissions FROM documents WHERE id = ?", Boolean.class, documentId));
    }

    // ------------------------------------------------------ the reader is the real one

    @Test
    @DisplayName("the injected reader is the real document reader, not a test double")
    void whenInjected_thenRealDocumentReader() {
        assertThat(inheritanceReader).isInstanceOf(DocumentNodeInheritanceReader.class);
        assertThat(inheritanceReader.inheritPermissions(FIXTURE_COMPANY, ResourceType.DOCUMENT, FIXTURE_DRAFT))
                .isTrue();
    }

    // ------------------------------------------------------------------ P5 list (GET)

    @Test
    @DisplayName("P5: list a DOCUMENT through the real folder/document chain, no 404")
    void whenListDocument_then200ThroughRealChain() throws Exception {
        mockMvc.perform(get(path(FIXTURE_DRAFT)).header("Authorization", admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resourceType").value("DOCUMENT"))
                .andExpect(jsonPath("$.resourceId").value(FIXTURE_DRAFT.toString()))
                .andExpect(jsonPath("$.inheritPermissions").value(true))
                .andExpect(jsonPath("$.grants.length()").value(1));

        mockMvc.perform(get(path(NESTED_DRAFT)).header("Authorization", admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resourceId").value(NESTED_DRAFT.toString()));
    }

    // ------------------------------------------------------------- P6 replace (PUT)

    @Test
    @DisplayName("P6: replace grants of a DOCUMENT with MANAGE inherited from the root")
    void whenReplaceDocument_then200WithInheritedManage() throws Exception {
        mockMvc.perform(put(path(FIXTURE_DRAFT)).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key(), userGrant(FIXTURE_ADMIN_MEMBERSHIP, "READ", "WRITE", "DELETE",
                                "MANAGE"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resourceType").value("DOCUMENT"))
                .andExpect(jsonPath("$.grants.length()").value(1))
                .andExpect(jsonPath("$.grants[0].level").value("MANAGE"));

        assertThat(documentGrantCount(FIXTURE_DRAFT)).isOne();
    }

    @Test
    @DisplayName("P6: replace grants of a document nested in two folders")
    void whenReplaceNestedDocument_then200() throws Exception {
        mockMvc.perform(put(path(NESTED_DRAFT)).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key(), userGrant(FIXTURE_ADMIN_MEMBERSHIP, "READ", "WRITE", "DELETE",
                                "MANAGE"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grants[0].level").value("MANAGE"));
    }

    // --------------------------------------------------------- P7 inheritance (PUT)

    @Test
    @DisplayName("P7: break inheritance of a DOCUMENT with MANAGE on node and parent")
    void whenBreakDocumentInheritance_then200() throws Exception {
        // The ACL administrator holds a direct MANAGE grant on the document it administers (the
        // shape ensureCreatorManage gives a creator), which is what keeps the answer reachable once
        // the break closes the chain on the document itself.
        grantDirect(FIXTURE_COMPANY, ResourceType.DOCUMENT, FIXTURE_DRAFT, FIXTURE_ADMIN_MEMBERSHIP,
                PermissionLevel.MANAGE);

        mockMvc.perform(put(path(FIXTURE_DRAFT) + "/inheritance").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"inherit\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inheritPermissions").value(false));

        assertThat(documentInherits(FIXTURE_DRAFT)).isFalse();
    }

    @Test
    @DisplayName("P7: break inheritance of a document nested in two folders")
    void whenBreakNestedDocumentInheritance_then200() throws Exception {
        grantDirect(FIXTURE_COMPANY, ResourceType.DOCUMENT, NESTED_DRAFT, FIXTURE_ADMIN_MEMBERSHIP,
                PermissionLevel.MANAGE);

        mockMvc.perform(put(path(NESTED_DRAFT) + "/inheritance").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"inherit\":false}"))
                .andExpect(status().isOk());

        assertThat(documentInherits(NESTED_DRAFT)).isFalse();
    }

    @Test
    @DisplayName("P7: break inheritance without MANAGE on the parent folder is 403, not 404")
    void whenBreakWithoutManageOnParent_then403() throws Exception {
        grantDirect(FIXTURE_COMPANY, ResourceType.DOCUMENT, FIXTURE_DRAFT, PLATFORM_MEMBERSHIP,
                PermissionLevel.MANAGE);

        mockMvc.perform(put(path(FIXTURE_DRAFT) + "/inheritance").header("Authorization", platformInA())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"inherit\":false}"))
                .andExpect(status().isForbidden());

        assertThat(documentInherits(FIXTURE_DRAFT)).isTrue();
    }

    @Test
    @DisplayName("P7: breaking inheritance closes the chain, so an actor without an own MANAGE grant is locked out")
    void whenBreakInheritanceWithoutOwnManage_thenActorIsLockedOutAfterTheChange() throws Exception {
        grantDirect(FIXTURE_COMPANY, ResourceType.DOCUMENT, NESTED_DRAFT, FIXTURE_MEMBER_MEMBERSHIP,
                PermissionLevel.READ);

        // The admin only holds MANAGE through the inherited chain. The break is authorized (MANAGE on
        // node and parent) and applied, but the response re-resolves MANAGE on the now closed
        // document: the actor has no grant of its own, so the anti-oracle 404 is the fail-closed
        // answer. The mutation itself is committed - the document really stops inheriting.
        mockMvc.perform(put(path(NESTED_DRAFT) + "/inheritance").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"inherit\":false}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"));

        assertThat(documentInherits(NESTED_DRAFT)).isFalse();
    }

    // -------------------------------------------------------------- P8 delete (DELETE)

    @Test
    @DisplayName("P8: delete a DOCUMENT grant through the real chain")
    void whenDeleteDocumentGrant_then204() throws Exception {
        UUID grant = grantId("DOCUMENT", FIXTURE_DRAFT, FIXTURE_MEMBER_MEMBERSHIP);

        mockMvc.perform(delete(path(FIXTURE_DRAFT) + "/" + grant).header("Authorization", admin())
                        .header("Idempotency-Key", key()))
                .andExpect(status().isNoContent());

        assertThat(documentGrantCount(FIXTURE_DRAFT)).isZero();
    }

    // -------------------------------------------------------- anti-oracle over DOCUMENT

    @Test
    @DisplayName("no READ, unknown id and cross-tenant answer one identical generic 404")
    void whenNoReadOrUnknownOrCrossTenant_thenIdenticalGeneric404() throws Exception {
        String noRead = mockMvc.perform(put(path(NESTED_DRAFT)).header("Authorization", platformInA())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key(), userGrant(PLATFORM_MEMBERSHIP, "READ"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"))
                .andReturn().getResponse().getContentAsString();

        String unknown = mockMvc.perform(put(path(UUID.randomUUID())).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key(), userGrant(FIXTURE_ADMIN_MEMBERSHIP, "READ", "WRITE", "DELETE",
                                "MANAGE"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"))
                .andReturn().getResponse().getContentAsString();

        String crossTenant = mockMvc.perform(get(path(FIXTURE_DRAFT))
                        .header("Authorization", otherTenantAdmin()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"))
                .andReturn().getResponse().getContentAsString();

        assertThat(noRead).isEqualTo(unknown).isEqualTo(crossTenant);
        assertThat(noRead)
                .doesNotContain(NESTED_DRAFT.toString())
                .doesNotContain(FIXTURE_FOLDER.toString())
                .doesNotContain("/" + FIXTURE_ROOT + "/")
                .doesNotContain(FIXTURE_COMPANY.toString())
                .doesNotContain("Exception");
    }

    @Test
    @DisplayName("READ confirmed without MANAGE is 403 on every document route")
    void whenReadWithoutManage_then403() throws Exception {
        grantDirect(FIXTURE_COMPANY, ResourceType.DOCUMENT, FIXTURE_DRAFT, PLATFORM_MEMBERSHIP, PermissionLevel.READ);

        mockMvc.perform(get(path(FIXTURE_DRAFT)).header("Authorization", platformInA()))
                .andExpect(status().isForbidden());

        mockMvc.perform(put(path(FIXTURE_DRAFT)).header("Authorization", platformInA())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(key(), userGrant(PLATFORM_MEMBERSHIP, "READ"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(put(path(FIXTURE_DRAFT) + "/inheritance").header("Authorization", platformInA())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"inherit\":false}"))
                .andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------- precedence (ADR-018)

    @Test
    @DisplayName("a non-canonical shape without READ is 404, never 422")
    void whenNonCanonicalShapeWithoutRead_then404BeforeSemantic() throws Exception {
        int before = documentGrantCount(NESTED_DRAFT);

        mockMvc.perform(put(path(NESTED_DRAFT)).header("Authorization", platformInA())
                        .contentType(MediaType.APPLICATION_JSON).content(payload(key(), legacyGrant())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"));

        assertThat(documentGrantCount(NESTED_DRAFT)).isEqualTo(before);
    }

    @Test
    @DisplayName("a non-canonical shape with READ but without MANAGE is 403, never 422")
    void whenNonCanonicalShapeWithReadOnly_then403BeforeSemantic() throws Exception {
        grantDirect(FIXTURE_COMPANY, ResourceType.DOCUMENT, NESTED_DRAFT, PLATFORM_MEMBERSHIP, PermissionLevel.READ);
        int before = documentGrantCount(NESTED_DRAFT);

        mockMvc.perform(put(path(NESTED_DRAFT)).header("Authorization", platformInA())
                        .contentType(MediaType.APPLICATION_JSON).content(payload(key(), legacyGrant())))
                .andExpect(status().isForbidden());

        assertThat(documentGrantCount(NESTED_DRAFT)).isEqualTo(before);
    }

    @Test
    @DisplayName("a non-canonical shape with MANAGE is 422 after requireManage and persists nothing")
    void whenNonCanonicalShapeWithManage_then422AfterRequireManage() throws Exception {
        int before = documentGrantCount(FIXTURE_DRAFT);

        mockMvc.perform(put(path(FIXTURE_DRAFT)).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON).content(payload(key(), legacyGrant())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ACL_NON_CANONICAL_PAYLOAD"));

        assertThat(documentGrantCount(FIXTURE_DRAFT)).isEqualTo(before);
    }
}
