package br.com.fusionlf.ecm.bootstrap.it.document;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = "atlas.acl.enforcement.enabled=true")
class DocumentPermissionIT extends AbstractIT {

    private static final UUID COMPANY_A = UUID.fromString("10000000-0000-0000-0000-0000000000a1");
    private static final UUID COMPANY_B = UUID.fromString("10000000-0000-0000-0000-0000000000a2");
    private static final UUID ROOT_A = UUID.fromString("10000000-0000-0000-0000-0000000000a3");
    private static final UUID FOLDER_A = UUID.fromString("10000000-0000-0000-0000-0000000000a4");
    private static final UUID FOLDER_DEST = UUID.fromString("10000000-0000-0000-0000-0000000000a5");
    private static final UUID FOLDER_ISOLATED = UUID.fromString("10000000-0000-0000-0000-0000000000a6");
    private static final UUID ROOT_B = UUID.fromString("10000000-0000-0000-0000-0000000000a7");
    private static final UUID DOC_DRAFT = UUID.fromString("10000000-0000-0000-0000-0000000000b1");
    private static final UUID DOC_PUB = UUID.fromString("10000000-0000-0000-0000-0000000000b2");
    private static final UUID DOC_ISOLATED = UUID.fromString("10000000-0000-0000-0000-0000000000b3");
    private static final UUID DOC_B = UUID.fromString("10000000-0000-0000-0000-0000000000b4");
    private static final UUID ADMIN_USER_A = UUID.fromString("10000000-0000-0000-0000-0000000000c1");
    private static final UUID MEMBER_USER_A = UUID.fromString("10000000-0000-0000-0000-0000000000c2");
    private static final UUID ADMIN_USER_B = UUID.fromString("10000000-0000-0000-0000-0000000000c3");
    private static final UUID ADMIN_MA = UUID.fromString("10000000-0000-0000-0000-0000000000d1");
    private static final UUID MEMBER_MA = UUID.fromString("10000000-0000-0000-0000-0000000000d2");
    private static final UUID ADMIN_MB = UUID.fromString("10000000-0000-0000-0000-0000000000d3");

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @BeforeEach
    void seedFixture() {
        resetDatabase();
        reseedRoles();
        insertCompany(COMPANY_A, "Tenant A Doc", "tenant-a-doc", "30000000000001");
        insertCompany(COMPANY_B, "Tenant B Doc", "tenant-b-doc", "30000000000002");
        insertUser(ADMIN_USER_A, "admin.a.doc@atlas.local");
        insertUser(MEMBER_USER_A, "member.a.doc@atlas.local");
        insertUser(ADMIN_USER_B, "admin.b.doc@atlas.local");
        insertMembership(ADMIN_MA, COMPANY_A, ADMIN_USER_A);
        insertMembership(MEMBER_MA, COMPANY_A, MEMBER_USER_A);
        insertMembership(ADMIN_MB, COMPANY_B, ADMIN_USER_B);
        insertFolder(ROOT_A, COMPANY_A, null, "ROOT", "Raiz", "/" + ROOT_A + "/", 0);
        insertFolder(FOLDER_A, COMPANY_A, ROOT_A, "CUSTOM", "Pasta", "/" + ROOT_A + "/" + FOLDER_A + "/", 1);
        insertFolder(FOLDER_DEST, COMPANY_A, ROOT_A, "CUSTOM", "Destino",
                "/" + ROOT_A + "/" + FOLDER_DEST + "/", 1);
        insertFolder(FOLDER_ISOLATED, COMPANY_A, ROOT_A, "CUSTOM", "Isolada",
                "/" + ROOT_A + "/" + FOLDER_ISOLATED + "/", 1);
        insertFolder(ROOT_B, COMPANY_B, null, "ROOT", "Raiz", "/" + ROOT_B + "/", 0);
        insertDocument(DOC_DRAFT, COMPANY_A, FOLDER_A, "Rascunho", "DRAFT");
        insertDocument(DOC_PUB, COMPANY_A, FOLDER_A, "Publicado", "PUBLISHED");
        insertDocument(DOC_ISOLATED, COMPANY_A, FOLDER_ISOLATED, "Isolado", "PUBLISHED");
        insertDocument(DOC_B, COMPANY_B, ROOT_B, "Doc B", "PUBLISHED");
        jdbcTemplate.update("UPDATE folders SET inherit_permissions = FALSE WHERE id = ?", FOLDER_ISOLATED);
         grantRootManage(COMPANY_A, ROOT_A, ADMIN_MA);
         grantRootManage(COMPANY_B, ROOT_B, ADMIN_MB);
         insertGrant(COMPANY_A, "FOLDER", FOLDER_A, MEMBER_MA, null, 1);
         insertGrant(COMPANY_A, "DOCUMENT", DOC_DRAFT, ADMIN_MA, null, 4);

    }

    private String adminA() {
        return bearerForCompany(ADMIN_USER_A, COMPANY_A, ADMIN_MA, "COMPANY_ADMIN");
    }

    private String memberA() {
        return bearerForCompany(MEMBER_USER_A, COMPANY_A, MEMBER_MA, "COMPANY_MEMBER");
    }

    private String adminB() {
        return bearerForCompany(ADMIN_USER_B, COMPANY_B, ADMIN_MB, "COMPANY_ADMIN");
    }

    @Test
    @DisplayName("BE-36a RF14: DRAFT + READ-only -> 404 uniform")
    void whenDraftAndOnlyRead_then404() throws Exception {
        mockMvc.perform(get("/internal/documents/" + DOC_DRAFT).header("Authorization", memberA()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("BE-36a RF14: author with MANAGE sees own draft -> 200")
    void whenAuthor_then200() throws Exception {
        mockMvc.perform(get("/internal/documents/" + DOC_DRAFT).header("Authorization", adminA()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(DOC_DRAFT.toString()));
    }

    @Test
    @DisplayName("BE-36a RN-08: cross-tenant document -> 404 before gate")
    void whenCrossTenant_then404() throws Exception {
        mockMvc.perform(get("/internal/documents/" + DOC_B).header("Authorization", adminA()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("BE-36a RN-03: node without grant -> 404")
    void whenNoGrant_then404() throws Exception {
        mockMvc.perform(get("/internal/documents/" + DOC_ISOLATED).header("Authorization", memberA()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("B2-1/B2-3: member children of root -> isolated hidden (inherit break), total adjusted")
    void whenMemberListsChildren_thenOnlyReadableVisible() throws Exception {
        // Fixture: EVERYONE->READ on ROOT_A (grantRootManage) + member READ on FOLDER_A;
        // FOLDER_ISOLATED breaks inheritance and has no grant -> hidden from member.
        mockMvc.perform(get("/internal/folders/" + ROOT_A + "/children").param("size", "20")
                        .header("Authorization", memberA()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].effectivePermission").value("READ"))
                .andExpect(jsonPath("$.page.totalElements").value(2));
    }

    @Test
    @DisplayName("B2-1/B2-3: member global filter -> isolated + draft hidden, total adjusted")
    void whenMemberFiltersDocuments_thenOnlyReadablePublishedVisible() throws Exception {
        mockMvc.perform(get("/internal/documents/filter").param("size", "20")
                        .header("Authorization", memberA()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(DOC_PUB.toString()))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    @DisplayName("B2-2: EVERYONE->READ kept -> member sees isolated node")
    void whenEveryoneRead_thenMemberSeesNode() throws Exception {
        jdbcTemplate.update("INSERT INTO node_grant (company_id, resource_type, resource_id, "
                        + "subject_everyone, level) VALUES (?, 'FOLDER', ?, TRUE, ?) "
                        + "ON CONFLICT DO NOTHING",
                COMPANY_A, FOLDER_ISOLATED, 1);

        mockMvc.perform(get("/internal/folders/" + ROOT_A + "/children").param("size", "20")
                        .header("Authorization", memberA()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(3))
                .andExpect(jsonPath("$.page.totalElements").value(3));
    }

    @Test
    @DisplayName("B2-4: member tree with root READ -> inherited nodes visible with level, isolated hidden")
    void whenMemberTrees_thenNodesCarryEffectivePermission() throws Exception {
        insertGrant(COMPANY_A, "FOLDER", ROOT_A, MEMBER_MA, null, 1);

        // RF-01: the physical root is hidden, so the node roots are the two readable first-level
        // folders - ordered by name, "Destino" before "Pasta" - each inheriting the member READ.
        // The old expectation fixed the physical root as $[0] with two children.
        mockMvc.perform(get("/internal/folders/tree").param("depth", "2")
                        .header("Authorization", memberA()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(FOLDER_DEST.toString()))
                .andExpect(jsonPath("$[0].effectivePermission").value("READ"))
                .andExpect(jsonPath("$[0].children.length()").value(0))
                .andExpect(jsonPath("$[1].id").value(FOLDER_A.toString()))
                .andExpect(jsonPath("$[1].effectivePermission").value("READ"));
    }

    @Test
    @DisplayName("B2-1: member direct folder without grant -> 404")
    void whenMemberGetsIsolatedFolder_then404() throws Exception {
        mockMvc.perform(get("/internal/folders/" + FOLDER_ISOLATED)
                        .header("Authorization", memberA()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("B2-1: root admin sees inheriting nodes; isolated (inherit break, no grant) hidden")
    void whenAdminListsChildren_thenAllVisible() throws Exception {
        mockMvc.perform(get("/internal/folders/" + ROOT_A + "/children").param("size", "20")
                        .header("Authorization", adminA()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2));
    }

    @Test
    @DisplayName("BE-36b N+1: page of 20 -> one permission batch plus one root readiness query")
    void whenPageOf20_thenOnePermissionBatchAndOneRootReadinessQuery() throws Exception {
        for (int i = 0; i < 20; i++) {
            insertDocument(UUID.randomUUID(), COMPANY_A, FOLDER_A, "Doc " + i, "PUBLISHED");
        }
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        mockMvc.perform(get("/internal/documents/filter").param("size", "20")
                        .header("Authorization", memberA()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(20));

        long aclQueries = 0;
        for (String query : statistics.getQueries()) {
            if (query.contains("node_grant") || query.contains("NodeGrantEntity")) {
                aclQueries++;
            }
        }
        assertThat(aclQueries).isEqualTo(2);
    }

    @Test
    @DisplayName("BE-36b move: subtree grants deleted, inherit forced, MOVE_RESET path")
    void whenConcurrentMove_thenSubtreeGrantsGone() throws Exception {
        String body = "{\"destinationParentId\":\"" + FOLDER_DEST + "\"}";

        mockMvc.perform(post("/internal/folders/" + FOLDER_A + "/move")
                        .header("Authorization", adminA())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());

        Integer remaining = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_id IN (?, ?)",
                Integer.class, COMPANY_A, FOLDER_A, DOC_PUB);
        assertThat(remaining).isZero();
        Boolean inherit = jdbcTemplate.queryForObject(
                "SELECT inherit_permissions FROM folders WHERE id = ?", Boolean.class, FOLDER_A);
        assertThat(inherit).isTrue();
    }

    @Test
    @DisplayName("BE-36b RN-21: size=500 clamps to 100")
    void whenSize500_thenClamp100() throws Exception {
        mockMvc.perform(get("/internal/documents/filter").param("size", "500")
                        .header("Authorization", memberA()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.size").value(100));
    }

    private void reseedRoles() {
        jdbcTemplate.update("INSERT INTO role (id, code, type, description) VALUES "
                + "(gen_random_uuid(), 'PLATFORM_ADMIN', 'PLATFORM', 'Platform administrator'), "
                + "(gen_random_uuid(), 'PLATFORM_SUPPORT', 'PLATFORM', 'Platform support'), "
                + "(gen_random_uuid(), 'COMPANY_ADMIN', 'COMPANY', 'Company administrator'), "
                + "(gen_random_uuid(), 'COMPANY_MEMBER', 'COMPANY', 'Company member') "
                + "ON CONFLICT (code) DO NOTHING");
    }

    private void insertCompany(UUID id, String legalName, String slug, String document) {        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb) ON CONFLICT DO NOTHING",
                id, legalName, legalName, document, slug, legalName.toLowerCase().replace(' ', '.') + "@atlas.local");
    }

    private void insertFolder(UUID id, UUID companyId, UUID parentId, String code, String name, String path,
                              int depth) {
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING",
                id, companyId, parentId, code, name, path, depth);
    }

    private void insertDocument(UUID id, UUID companyId, UUID parentFolderId, String title, String status) {
        jdbcTemplate.update("INSERT INTO documents (id, company_id, title, status, parent_folder_id) "
                        + "VALUES (?, ?, ?, ?, ?) ON CONFLICT DO NOTHING",
                id, companyId, title, status, parentFolderId);
    }

    private void insertUser(UUID id, String email) {
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) "
                        + "VALUES (?, ?, 'IT User', 'ACTIVE') ON CONFLICT DO NOTHING",
                id, email);
    }

    private void insertMembership(UUID id, UUID companyId, UUID userId) {
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                        + "VALUES (?, ?, ?, 'ACTIVE') ON CONFLICT DO NOTHING",
                id, companyId, userId);
    }

    private void insertGrant(UUID companyId, String type, UUID resourceId, UUID subjectUserId,
                             UUID subjectGroupId, int level) {
        jdbcTemplate.update("INSERT INTO node_grant (company_id, resource_type, resource_id, subject_user_id, "
                        + "subject_group_id, level) VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING",
                companyId, type, resourceId, subjectUserId, subjectGroupId, level);
    }
}
