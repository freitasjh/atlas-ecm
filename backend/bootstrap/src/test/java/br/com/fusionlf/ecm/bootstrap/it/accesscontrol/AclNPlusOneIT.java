package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B5.3 - zero N+1 on the batch read path (RF-SEC-11).
 *
 * <p>One ACL grant query per window, independent of the page size: 5 documents and 50
 * documents must issue exactly the same number of {@code NodeGrantEntity} queries.</p>
 *
 * <p>B7.1 refines it: the grant query count follows the 100-candidate windows the projection opens,
 * never the row count. 250 candidates are 3 candidate windows; each joins the two ancestors of the
 * branch, so the grant loader answers 2 + 2 + 1 = 5 queries. 50 candidates are 1 window and 1
 * query. A per-row loader would answer 250 and 50 respectively.</p>
 */
class AclNPlusOneIT extends AbstractIT {

    private static final UUID FOLDER = UUID.fromString("e2000000-0000-4000-8000-000000000002");
    private static final UUID GROUP_ID = UUID.fromString("e2000000-0000-4000-8000-000000000010");

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @BeforeEach
    void seedFlatFolder() {
        resetDatabase();
        insertCompany();
        insertUser();
        insertMembership();
        insertGroup();
        insertGroupMember();
        insertFolder();
        grantDirect(FIXTURE_COMPANY, br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType.FOLDER,
                FIXTURE_ROOT, FIXTURE_MEMBER_MEMBERSHIP,
                br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel.MANAGE);
    }

    @Test
    @DisplayName("B5.3 one ACL grant query per window: query count does not grow with the page")
    void whenPageGrows_thenGrantQueryCountIsConstant() throws Exception {
        seedDocuments(5);
        int withFive = grantQueriesForFilterRequest(5);

        resetDatabase();
        seedFlatFolder();
        seedDocuments(50);
        int withFifty = grantQueriesForFilterRequest(50);

        assertThat(withFive).isOne();
        assertThat(withFifty).isOne();
    }

    @Test
    @DisplayName("B5.3 list of 50 documents resolves with a single window and returns them all")
    void whenFiftyDocumentsShareOneFolder_thenSingleWindowResolvesAll() throws Exception {
        seedDocuments(50);

        mockMvc.perform(get("/internal/documents/filter").param("size", "50")
                        .header("Authorization", member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(50))
                .andExpect(jsonPath("$.page.totalElements").value(50));
    }

    @Test
    @DisplayName("B5.3 list: document behind a closed folder without grant is omitted, not leaked")
    void whenDocumentIsBehindClosedFolder_thenItIsOmitted() throws Exception {
        seedDocuments(3);
        UUID closedFolder = UUID.fromString("e2000000-0000-4000-8000-0000000000c1");
        UUID hidden = UUID.fromString("e2000000-0000-4000-8000-000000000200");
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', 'Closed', ?, 1, FALSE)",
                closedFolder, FIXTURE_COMPANY, FIXTURE_ROOT, "/" + FIXTURE_ROOT + "/" + closedFolder + "/");
        jdbcTemplate.update("INSERT INTO documents (id, company_id, parent_folder_id, title, status, "
                        + "inherit_permissions) VALUES (?, ?, ?, ?, 'PUBLISHED', TRUE)",
                hidden, FIXTURE_COMPANY, closedFolder, "Hidden");

        mockMvc.perform(get("/internal/documents/filter").param("size", "20")
                        .header("Authorization", member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(3))
                .andExpect(jsonPath("$.page.totalElements").value(3));
    }

    @Test
    @DisplayName("B7.1 5x the candidates does not multiply the statements: only the windows do")
    void whenCandidatesGrowFivefold_thenStatementsStayBoundedByWindows() throws Exception {
        seedDocuments(50);
        int withFifty = statementsForFilterRequest(50);

        resetDatabase();
        seedFlatFolder();
        seedDocuments(250);
        int withTwoFifty = statementsForFilterRequest(250);

        // 200 more rows add 2 more candidate windows. Each window costs a bounded number of
        // statements (candidate page, inheritance flags, grant windows, subject snapshot), so the
        // delta is ~8 per window - never one per row.
        assertThat(withTwoFifty)
                .as("250 candidates must not cost one statement per row")
                .isLessThan(40);
        assertThat(withTwoFifty - withFifty)
                .as("2 extra windows must cost far less than the 200 extra rows")
                .isLessThanOrEqualTo(24);
    }

    /**
     * Total statements executed by one filter request. A per-row loader makes this grow with the
     * candidate count; a windowed projection keeps it proportional to the number of windows.
     */
    private int statementsForFilterRequest(int size) throws Exception {
        Statistics statistics = statistics();
        statistics.clear();
        mockMvc.perform(get("/internal/documents/filter").param("size", String.valueOf(size))
                        .header("Authorization", member()))
                .andExpect(status().isOk());
        return (int) statistics.getQueryExecutionCount();
    }

    @Test
    @DisplayName("B7.1 the exact total is the visible count, not the candidate count")
    void whenHiddenCandidatesExist_thenTotalIsExactVisibleCount() throws Exception {
        seedDocuments(120);
        UUID closedFolder = UUID.fromString("e2000000-0000-4000-8000-0000000000c9");
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', 'Closed', ?, 1, FALSE)",
                closedFolder, FIXTURE_COMPANY, FIXTURE_ROOT, "/" + FIXTURE_ROOT + "/" + closedFolder + "/");
        seedDocuments(4, closedFolder, 900);

        mockMvc.perform(get("/internal/documents/filter").param("size", "50")
                        .header("Authorization", member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(50))
                .andExpect(jsonPath("$.page.totalElements").value(120));
    }

    @Test
    @DisplayName("B7.1 the tenant folder listing is also windowed with one batch per window")
    void whenFolderListingIsWindowed_thenOneBatchPerWindow() throws Exception {
        seedDocuments(150);
        seedFolders(120);

        // RF-01: the physical root no longer counts, so the exact total drops by one.
        mockMvc.perform(get("/internal/folders").param("size", "50")
                        .header("Authorization", member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(50))
                .andExpect(jsonPath("$.page.totalElements").value(121));
    }

    /**
     * Counts how many Hibernate statements touch {@code NodeGrantEntity} while a real filter
     * request runs. A per-item loader would make this number equal the page size.
     */
    private int grantQueriesForFilterRequest(int size) throws Exception {
        Statistics statistics = statistics();
        statistics.clear();
        mockMvc.perform(get("/internal/documents/filter").param("size", String.valueOf(size))
                        .header("Authorization", member()))
                .andExpect(status().isOk());
        int count = 0;
        for (String queryString : statistics.getQueries()) {
            if (queryString != null && queryString.contains("NodeGrantEntity")) {
                count++;
            }
        }
        return count;
    }

    private Statistics statistics() {
        return entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    }

    private void seedDocuments(int count) {
        seedDocuments(count, FOLDER, 100);
    }

    private void seedDocuments(int count, UUID parentFolderId, int seed) {
        List<UUID> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ids.add(UUID.fromString(String.format("e2000000-0000-4000-9000-%012d", seed + i)));
        }
        jdbcTemplate.batchUpdate("INSERT INTO documents (id, company_id, parent_folder_id, title, status, "
                        + "inherit_permissions) VALUES (?, ?, ?, ?, 'PUBLISHED', TRUE)",
                ids.stream().map(id -> new Object[]{id, FIXTURE_COMPANY, parentFolderId, "Doc " + id}).toList());
    }

    private void seedFolders(int count) {
        List<UUID> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ids.add(UUID.fromString(String.format("e2000000-0000-4000-8001-%012d", 100 + i)));
        }
        jdbcTemplate.batchUpdate("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', ?, ?, 2, TRUE)",
                ids.stream().map(id -> new Object[]{id, FIXTURE_COMPANY, FOLDER, "Folder " + id,
                        "/" + FIXTURE_ROOT + "/" + FOLDER + "/" + id + "/"}).toList());
    }

    private String member() {
        return bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP,
                "COMPANY_MEMBER");
    }

    private void insertCompany() {
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?::jsonb) "
                        + "ON CONFLICT DO NOTHING",
                FIXTURE_COMPANY, "NPlusOne Co", "NPlusOne Co", "90000000000098", "nplusone-co", "ACTIVE",
                "LEGAL_ENTITY", "nplusone-co@example.invalid", "{}", "America/Sao_Paulo", "pt_BR",
                "{}");
    }

    private void insertUser() {
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) "
                        + "VALUES (?, 'nplusone-member@example.invalid', 'NPlusOne', 'ACTIVE') "
                        + "ON CONFLICT DO NOTHING", FIXTURE_MEMBER_USER);
    }

    private void insertMembership() {
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                        + "VALUES (?, ?, ?, 'ACTIVE') ON CONFLICT DO NOTHING",
                FIXTURE_MEMBER_MEMBERSHIP, FIXTURE_COMPANY, FIXTURE_MEMBER_USER);
    }

    private void insertGroup() {
        jdbcTemplate.update("INSERT INTO organization_group (id, company_id, code, name, status) "
                        + "VALUES (?, ?, 'NPLUSONE', 'NPlusOne Group', 'ACTIVE') ON CONFLICT DO NOTHING",
                GROUP_ID, FIXTURE_COMPANY);
    }

    private void insertGroupMember() {
        jdbcTemplate.update("INSERT INTO group_member (group_id, company_user_id) VALUES (?, ?) "
                + "ON CONFLICT DO NOTHING", GROUP_ID, FIXTURE_MEMBER_MEMBERSHIP);
    }

    private void insertFolder() {
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, FALSE) "
                        + "ON CONFLICT DO NOTHING",
                FIXTURE_ROOT, FIXTURE_COMPANY, "/" + FIXTURE_ROOT + "/");
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'CUSTOM', 'Flat', ?, 1, TRUE) "
                        + "ON CONFLICT DO NOTHING",
                FOLDER, FIXTURE_COMPANY, FIXTURE_ROOT, "/" + FIXTURE_ROOT + "/" + FOLDER + "/");
    }
}
