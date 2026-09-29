package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B7.1 (RF-SEC-09) - exact page projection.
 *
 * <p>Candidates are selected by company, live state and business filter only; permission is
 * applied afterwards, one ACL batch per window of at most 100 candidates, and only READ-or-above
 * rows survive. {@code page.totalElements} is the exact size of that visible set - never
 * {@code count - hidden}, never an estimate derived from the requested page.</p>
 */
class AclPageProjectionIT extends AbstractIT {

    private static final UUID FOLDER = UUID.fromString("f7000000-0000-4000-8000-000000000002");
    private static final UUID CLOSED_FOLDER = UUID.fromString("f7000000-0000-4000-8000-0000000000c1");
    private static final UUID GROUP_ID = UUID.fromString("f7000000-0000-4000-8000-000000000010");
    private static final String FOLDER_PREFIX = "f7000000-0000-4000-8000-";
    private static final String FOREIGN_FOLDER_PREFIX = "f7000000-0000-4000-8001-";
    private static final String DOCUMENT_PREFIX = "f7000000-0000-4000-9000-";

    @BeforeEach
    void seedFlatFixture() {
        resetDatabase();
        insertCompany();
        insertUser();
        insertMembership();
        insertGroup();
        insertGroupMember();
        insertFolders();
        grantDirect(FIXTURE_COMPANY, ResourceType.FOLDER, FIXTURE_ROOT, FIXTURE_MEMBER_MEMBERSHIP,
                PermissionLevel.MANAGE);
    }

    @Test
    @DisplayName("RF-01 B7.1 folders: 120 readable + 6 behind a closed branch, root hidden -> total is exactly 121")
    void whenHiddenInLaterWindow_thenTotalIsExactVisibleCount() throws Exception {
        seedFoldersUnder(FOLDER, 120, 11);
        seedFoldersUnder(CLOSED_FOLDER, 5, 12);

        mockMvc.perform(get("/internal/folders").param("size", "20")
                        .header("Authorization", member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(20))
                .andExpect(jsonPath("$.page.totalElements").value(121));
    }

    @Test
    @DisplayName("B7.1 folders: hidden rows never leak into the page content")
    void whenHiddenRowsExist_thenContentCarriesNoHiddenId() throws Exception {
        List<UUID> descendants = seedFoldersUnder(FOLDER, 60, 21);
        List<UUID> hidden = seedFoldersUnder(CLOSED_FOLDER, 5, 22);
        hidden.add(CLOSED_FOLDER);

        MvcResult result = mockMvc.perform(get("/internal/folders").param("size", "100")
                        .header("Authorization", member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(61))
                .andExpect(jsonPath("$.page.totalElements").value(61))
                .andReturn();

        assertThat(ids(result)).doesNotContainAnyElementsOf(hidden)
                .containsExactlyInAnyOrderElementsOf(withBase(descendants));
    }

    @Test
    @DisplayName("B7.1 folders: pages of one snapshot neither duplicate nor omit a row")
    void whenPagingAcrossWindows_thenNoDuplicateAndNoOmission() throws Exception {
        List<UUID> descendants = seedFoldersUnder(FOLDER, 250, 31);
        seedFoldersUnder(CLOSED_FOLDER, 7, 32);

        Set<UUID> paged = new LinkedHashSet<>();
        for (int pageNumber = 0; pageNumber < 3; pageNumber++) {
            MvcResult result = mockMvc.perform(get("/internal/folders")
                            .param("size", "100").param("page", String.valueOf(pageNumber))
                            .header("Authorization", member()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.page.totalElements").value(251))
                    .andReturn();
            paged.addAll(ids(result));
        }

        assertThat(paged).hasSize(251).containsExactlyInAnyOrderElementsOf(withBase(descendants));
    }

    @Test
    @DisplayName("B7.1 folders: a page beyond the visible set is empty, never a re-read")
    void whenPageIsBeyondTheVisibleSet_thenContentIsEmpty() throws Exception {
        seedFoldersUnder(FOLDER, 30, 41);

        mockMvc.perform(get("/internal/folders").param("size", "20").param("page", "9")
                        .header("Authorization", member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0))
                .andExpect(jsonPath("$.page.totalElements").value(31));
    }

    @Test
    @DisplayName("B7.1 children: total counts only the readable siblings")
    void whenChildrenContainHiddenSiblings_thenTotalIsExact() throws Exception {
        seedFoldersUnder(FOLDER, 40, 51);
        seedFoldersUnder(CLOSED_FOLDER, 4, 52);

        mockMvc.perform(get("/internal/folders/" + FOLDER + "/children").param("size", "20")
                        .header("Authorization", member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(20))
                .andExpect(jsonPath("$.page.totalElements").value(40));
    }

    @Test
    @DisplayName("B7.1 children: a request for the closed branch is refused, never emptied")
    void whenChildrenOfClosedBranchAreRequested_thenNotFound() throws Exception {
        seedFoldersUnder(CLOSED_FOLDER, 3, 61);

        mockMvc.perform(get("/internal/folders/" + CLOSED_FOLDER + "/children")
                        .header("Authorization", member()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("B7.1 documents: exact total over the visible set, hidden rows excluded")
    void whenDocumentsAreHidden_thenTotalIsExactVisibleCount() throws Exception {
        List<UUID> readable = seedDocuments(FOLDER, 150, 71);
        seedDocuments(CLOSED_FOLDER, 5, 72);

        MvcResult result = mockMvc.perform(get("/internal/documents/filter").param("size", "100")
                        .header("Authorization", member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(100))
                .andExpect(jsonPath("$.page.totalElements").value(150))
                .andReturn();

        assertThat(ids(result)).isSubsetOf(readable);
    }

    @Test
    @DisplayName("B7.1 documents: pages of one snapshot neither duplicate nor omit a row")
    void whenDocumentPagesAcrossWindows_thenNoDuplicateAndNoOmission() throws Exception {
        List<UUID> readable = seedDocuments(FOLDER, 240, 81);
        seedDocuments(CLOSED_FOLDER, 5, 82);

        Set<UUID> paged = new LinkedHashSet<>();
        for (int pageNumber = 0; pageNumber < 3; pageNumber++) {
            MvcResult result = mockMvc.perform(get("/internal/documents/filter")
                            .param("size", "100").param("page", String.valueOf(pageNumber))
                            .header("Authorization", member()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.page.totalElements").value(240))
                    .andReturn();
            paged.addAll(ids(result));
        }

        assertThat(paged).hasSize(240).containsExactlyInAnyOrderElementsOf(readable);
    }

    @Test
    @DisplayName("B7.1 documents: DRAFT behind an inheriting folder is never revealed")
    void whenDraftOnlyInheritsFolderPermission_thenItIsExcluded() throws Exception {
        List<UUID> drafts = seedDocuments(FOLDER, 1, 91);
        jdbcTemplate.update("UPDATE documents SET status = 'DRAFT' WHERE id = ?", drafts.get(0));
        seedDocuments(FOLDER, 4, 92);

        mockMvc.perform(get("/internal/documents/filter").param("size", "20")
                        .header("Authorization", member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(4))
                .andExpect(jsonPath("$.page.totalElements").value(4));
    }

    @Test
    @DisplayName("B7.1 documents: DRAFT with its own MANAGE grant is visible")
    void whenDraftHasOwnGrant_thenItIsVisible() throws Exception {
        List<UUID> drafts = seedDocuments(FOLDER, 1, 101);
        UUID draft = drafts.get(0);
        jdbcTemplate.update("UPDATE documents SET status = 'DRAFT' WHERE id = ?", draft);
        grantDirect(FIXTURE_COMPANY, ResourceType.DOCUMENT, draft, FIXTURE_MEMBER_MEMBERSHIP,
                PermissionLevel.MANAGE);

        mockMvc.perform(get("/internal/documents/filter").param("size", "20")
                        .header("Authorization", member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(draft.toString()))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    @DisplayName("B7.1 documents in folder: exact total with a DRAFT and a hidden document")
    void whenDocumentsInFolderContainDraftAndHidden_thenTotalIsExact() throws Exception {
        seedDocuments(FOLDER, 30, 111);
        List<UUID> drafts = seedDocuments(FOLDER, 1, 112);
        jdbcTemplate.update("UPDATE documents SET status = 'DRAFT' WHERE id = ?", drafts.get(0));
        seedDocuments(CLOSED_FOLDER, 9, 113);
        grantDirect(FIXTURE_COMPANY, ResourceType.DOCUMENT, drafts.get(0), FIXTURE_MEMBER_MEMBERSHIP,
                PermissionLevel.MANAGE);

        mockMvc.perform(get("/internal/folders/" + FOLDER + "/documents").param("size", "20")
                        .header("Authorization", member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(20))
                .andExpect(jsonPath("$.page.totalElements").value(31));
    }

    @Test
    @DisplayName("B7.1 documents in folder: nothing readable answers an exact total of zero")
    void whenFolderHasNoReadableDocument_thenTotalIsZero() throws Exception {
        seedDocuments(CLOSED_FOLDER, 6, 121);

        mockMvc.perform(get("/internal/folders/" + CLOSED_FOLDER + "/documents")
                        .header("Authorization", member()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("RF-01 B7.1 tree: the readable branch is the node root, with no synthetic ancestor")
    void whenTreeContainsClosedBranch_thenOnlyReadableNodesAreProjected() throws Exception {
        List<UUID> descendants = seedFoldersUnder(FOLDER, 30, 131);
        List<UUID> hidden = seedFoldersUnder(CLOSED_FOLDER, 6, 132);
        hidden.add(CLOSED_FOLDER);

        MvcResult result = mockMvc.perform(get("/internal/folders/tree").param("depth", "3")
                        .header("Authorization", member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(FOLDER.toString()))
                .andExpect(jsonPath("$[0].children.length()").value(30))
                .andReturn();

        assertThat(ids(result)).containsAnyElementsOf(descendants)
                .doesNotContainAnyElementsOf(hidden)
                .doesNotContain(FIXTURE_ROOT);
    }

    @Test
    @DisplayName("B7.1 tree: every node carries its own effective permission")
    void whenTreeIsProjected_thenEveryNodeCarriesEffectivePermission() throws Exception {
        seedFoldersUnder(FOLDER, 3, 141);

        mockMvc.perform(get("/internal/folders/tree").param("depth", "2")
                        .header("Authorization", member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].effectivePermission").value("MANAGE"))
                .andExpect(jsonPath("$[0].children[0].effectivePermission").value("MANAGE"));
    }

    @Test
    @DisplayName("B7.1 another tenant is never a candidate: no cross-company row in the projection")
    void whenAnotherTenantHasRows_thenTheyAreNeverCandidates() throws Exception {
        UUID foreignCompany = UUID.fromString("f7000000-0000-4000-8000-0000000f0001");
        UUID foreignRoot = UUID.fromString("f7000000-0000-4000-8000-0000000f0002");
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, 'Foreign', 'Foreign', '90000000000701', 'foreign', 'ACTIVE', "
                        + "'LEGAL_ENTITY', 'foreign@example.invalid', '{}'::jsonb, 'America/Sao_Paulo', "
                        + "'pt_BR', '{}'::jsonb) ON CONFLICT DO NOTHING", foreignCompany);
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, FALSE)",
                foreignRoot, foreignCompany, "/" + foreignRoot + "/");
        List<UUID> foreign = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            foreign.add(UUID.fromString(FOREIGN_FOLDER_PREFIX + String.format("%012d", i)));
        }
        jdbcTemplate.batchUpdate("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', ?, ?, 1, TRUE)",
                foreign.stream().map(id -> new Object[]{id, foreignCompany, foreignRoot, "Foreign " + id,
                        "/" + foreignRoot + "/" + id + "/"}).toList());
        List<UUID> readable = seedFoldersUnder(FOLDER, 4, 151);

        MvcResult result = mockMvc.perform(get("/internal/folders").param("size", "50")
                        .header("Authorization", member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(5))
                .andReturn();

        assertThat(ids(result)).doesNotContainAnyElementsOf(foreign)
                .containsExactlyInAnyOrderElementsOf(withBase(readable));
    }

    @Test
    @DisplayName("B7.1 business filter narrows the candidates before the ACL projection")
    void whenBusinessFilterIsApplied_thenOnlyMatchingCandidatesAreProjected() throws Exception {
        List<UUID> matching = seedFoldersNamedUnder(FOLDER, "Alvo", 3, 161);
        seedFoldersNamedUnder(FOLDER, "Outro", 12, 162);
        seedFoldersUnder(CLOSED_FOLDER, 4, 163);

        MvcResult result = mockMvc.perform(get("/internal/folders").param("size", "20").param("name", "Alvo")
                        .header("Authorization", member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(3))
                .andReturn();

        assertThat(ids(result)).containsExactlyInAnyOrderElementsOf(matching);
    }

    /** Every {@code id} field of the payload, in document order. */
    private List<UUID> ids(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString();
        List<UUID> ids = new ArrayList<>();
        int index = body.indexOf("\"id\":\"");
        while (index >= 0) {
            int start = index + 6;
            int end = body.indexOf('"', start);
            ids.add(UUID.fromString(body.substring(start, end)));
            index = body.indexOf("\"id\":\"", end);
        }
        return ids;
    }

    /**
     * RF-01 (L1-08): the listing no longer carries the readable root, so the base of a tenant
     * listing is the readable open branch alone. The root row still exists in the database - hiding
     * is not deleting (ADR-022 §6 item 1).
     */
    private List<UUID> withBase(List<UUID> descendants) {
        List<UUID> all = new ArrayList<>(descendants);
        all.add(FOLDER);
        return all;
    }

    private List<UUID> seedFoldersUnder(UUID parentId, int count, int seed) {
        return seedFoldersUnder(parentId, count, seed, FIXTURE_COMPANY, FOLDER_PREFIX);
    }

    private List<UUID> seedFoldersUnder(UUID parentId, int count, int seed, UUID companyId, String prefix) {
        List<UUID> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ids.add(UUID.fromString(prefix + String.format("%012d", (long) seed * 1000 + i)));
        }
        jdbcTemplate.batchUpdate("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', ?, ?, 2, TRUE)",
                ids.stream().map(id -> new Object[]{id, companyId, parentId, "Pasta " + id,
                        "/" + FIXTURE_ROOT + "/" + parentId + "/" + id + "/"}).toList());
        return ids;
    }

    private List<UUID> seedFoldersNamedUnder(UUID parentId, String prefixName, int count, int seed) {
        List<UUID> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ids.add(UUID.fromString(FOLDER_PREFIX + String.format("%012d", (long) seed * 1000 + i)));
        }
        jdbcTemplate.batchUpdate("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', ?, ?, 2, TRUE)",
                ids.stream().map(id -> new Object[]{id, FIXTURE_COMPANY, parentId,
                        prefixName + " " + id.toString().substring(id.toString().length() - 6),
                        "/" + FIXTURE_ROOT + "/" + parentId + "/" + id + "/"}).toList());
        return ids;
    }

    private List<UUID> seedDocuments(UUID parentFolderId, int count, int seed) {
        List<UUID> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ids.add(UUID.fromString(DOCUMENT_PREFIX + String.format("%012d", (long) seed * 1000 + i)));
        }
        jdbcTemplate.batchUpdate("INSERT INTO documents (id, company_id, parent_folder_id, title, status, "
                        + "inherit_permissions) VALUES (?, ?, ?, ?, 'PUBLISHED', TRUE)",
                ids.stream().map(id -> new Object[]{id, FIXTURE_COMPANY, parentFolderId, "Doc " + id}).toList());
        return ids;
    }

    private String member() {
        return bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP,
                "COMPANY_MEMBER");
    }

    private void insertCompany() {
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb) ON CONFLICT DO NOTHING",
                FIXTURE_COMPANY, "Projection Co", "Projection Co", "90000000000096", "projection-co",
                "projection-co@example.invalid");
    }

    private void insertUser() {
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) "
                        + "VALUES (?, 'projection-member@example.invalid', 'Projection', 'ACTIVE') "
                        + "ON CONFLICT DO NOTHING", FIXTURE_MEMBER_USER);
    }

    private void insertMembership() {
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                        + "VALUES (?, ?, ?, 'ACTIVE') ON CONFLICT DO NOTHING",
                FIXTURE_MEMBER_MEMBERSHIP, FIXTURE_COMPANY, FIXTURE_MEMBER_USER);
    }

    private void insertGroup() {
        jdbcTemplate.update("INSERT INTO organization_group (id, company_id, code, name, status) "
                        + "VALUES (?, ?, 'PROJECTION', 'Projection Group', 'ACTIVE') ON CONFLICT DO NOTHING",
                GROUP_ID, FIXTURE_COMPANY);
    }

    private void insertGroupMember() {
        jdbcTemplate.update("INSERT INTO group_member (group_id, company_user_id) VALUES (?, ?) "
                + "ON CONFLICT DO NOTHING", GROUP_ID, FIXTURE_MEMBER_MEMBERSHIP);
    }

    private void insertFolders() {
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, FALSE) "
                        + "ON CONFLICT DO NOTHING",
                FIXTURE_ROOT, FIXTURE_COMPANY, "/" + FIXTURE_ROOT + "/");
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', 'Aberta', ?, 1, TRUE) "
                        + "ON CONFLICT DO NOTHING",
                FOLDER, FIXTURE_COMPANY, FIXTURE_ROOT, "/" + FIXTURE_ROOT + "/" + FOLDER + "/");
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', 'Fechada', ?, 1, FALSE) "
                        + "ON CONFLICT DO NOTHING",
                CLOSED_FOLDER, FIXTURE_COMPANY, FIXTURE_ROOT, "/" + FIXTURE_ROOT + "/" + CLOSED_FOLDER + "/");
    }
}
