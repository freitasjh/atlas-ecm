package br.com.fusionlf.ecm.bootstrap.it;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * ADR-015 — strict platform isolation. A {@code PLATFORM_ADMIN}/{@code PLATFORM_SUPPORT}
 * token scoped to the platform-owned company must not read ANY client-tenant
 * content: document, folder, version, document type, group and company user of
 * another tenant answer a uniform 404 (never 403, which would confirm existence).
 *
 * <p>Uses real services and real DB rows seeded per test (JDBC), with a JWT whose
 * {@code company_id} is the platform company.</p>
 */
class PlatformAdminContentAccessIT extends AbstractIT {

    private static final UUID PLATFORM_COMPANY = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    private static final UUID CLIENT_COMPANY = UUID.fromString("00000000-0000-0000-0000-0000000000a1");

    private static final UUID CLIENT_ROOT = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
    private static final UUID CLIENT_FOLDER = UUID.fromString("00000000-0000-0000-0000-0000000000a3");
    private static final UUID CLIENT_DOCUMENT = UUID.fromString("00000000-0000-0000-0000-0000000000a4");
    private static final UUID CLIENT_VERSION_ID = UUID.fromString("00000000-0000-0000-0000-0000000000a5");
    private static final UUID CLIENT_TYPE = UUID.fromString("00000000-0000-0000-0000-0000000000a6");
    private static final UUID CLIENT_GROUP = UUID.fromString("00000000-0000-0000-0000-0000000000a7");
    private static final UUID CLIENT_USER = UUID.fromString("00000000-0000-0000-0000-0000000000a8");
    private static final UUID CLIENT_MEMBERSHIP = UUID.fromString("00000000-0000-0000-0000-0000000000a9");

    private static final UUID PLATFORM_ROOT = UUID.fromString("00000000-0000-0000-0000-0000000000b2");
    private static final UUID PLATFORM_USER = UUID.fromString("00000000-0000-0000-0000-0000000000b3");
    private static final UUID PLATFORM_MEMBERSHIP = UUID.fromString("00000000-0000-0000-0000-0000000000b4");

    private static final String HASH = "a".repeat(64);

    @BeforeEach
    void seedTenancyFixture() {
        insertCompany(PLATFORM_COMPANY, "Atlas Platform IT", "atlas-platform-it", "10000000000001");
        insertCompany(CLIENT_COMPANY, "Cliente IT", "atlas-client-it", "10000000000002");
        insertFolder(CLIENT_ROOT, CLIENT_COMPANY, null, "ROOT", "Raiz", "/" + CLIENT_ROOT + "/", 0);
        insertFolder(CLIENT_FOLDER, CLIENT_COMPANY, CLIENT_ROOT, "CUSTOM", "Contratos", "/" + CLIENT_ROOT + "/" + CLIENT_FOLDER + "/", 1);
        insertFolder(PLATFORM_ROOT, PLATFORM_COMPANY, null, "ROOT", "Raiz", "/" + PLATFORM_ROOT + "/", 0);
        insertUser(CLIENT_USER, "cliente.user.it@atlas.local");
        insertUser(PLATFORM_USER, "platform.user.it@atlas.local");
        insertMembership(CLIENT_MEMBERSHIP, CLIENT_COMPANY, CLIENT_USER);
        insertMembership(PLATFORM_MEMBERSHIP, PLATFORM_COMPANY, PLATFORM_USER);
        insertDocument(CLIENT_DOCUMENT, CLIENT_COMPANY, CLIENT_FOLDER, "Contrato Cliente");
        insertVersion(CLIENT_VERSION_ID, CLIENT_DOCUMENT, 1);
        insertDocumentType(CLIENT_TYPE, CLIENT_COMPANY, "CONTRATO_IT", "Contrato IT");
        insertGroup(CLIENT_GROUP, CLIENT_COMPANY, "CLIENTE_IT", "Cliente IT");
    }

    @Test
    @DisplayName("PLATFORM_ADMIN cannot read client document/folder/version/type/group/user -> 404")
    void whenPlatformAdminCrossTenant_thenEverything404() throws Exception {
        String bearer = bearerForCompany(PLATFORM_COMPANY, "PLATFORM_ADMIN");

        expect404(bearer, "/internal/documents/" + CLIENT_DOCUMENT);
        expect404(bearer, "/internal/folders/" + CLIENT_FOLDER);
        expect404(bearer, "/internal/documents/" + CLIENT_DOCUMENT + "/versions/1");
        expect404(bearer, "/internal/types/" + CLIENT_TYPE);
        expect404(bearer, "/internal/groups/" + CLIENT_GROUP);
        expect404(bearer, "/internal/company-users/" + CLIENT_MEMBERSHIP);
    }

    @Test
    @DisplayName("PLATFORM_SUPPORT cannot read client content either -> 404")
    void whenPlatformSupportCrossTenant_thenEverything404() throws Exception {
        String bearer = bearerForCompany(PLATFORM_COMPANY, "PLATFORM_SUPPORT");

        expect404(bearer, "/internal/documents/" + CLIENT_DOCUMENT);
        expect404(bearer, "/internal/folders/" + CLIENT_FOLDER);
        expect404(bearer, "/internal/types/" + CLIENT_TYPE);
        expect404(bearer, "/internal/groups/" + CLIENT_GROUP);
        expect404(bearer, "/internal/company-users/" + CLIENT_MEMBERSHIP);
    }

    @Test
    @DisplayName("normal access inside the platform company is allowed (200)")
    void whenPlatformAdminOwnCompany_thenAllowed() throws Exception {
        String bearer = bearerForCompany(PLATFORM_COMPANY, "PLATFORM_ADMIN");

        mockMvc.perform(get("/internal/types/filter").header("Authorization", bearer))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("tenant member without admin role on another user's groups -> 403 (own company)")
    void whenMemberWithoutGrant_then403() throws Exception {
        String bearer = bearerForCompany(PLATFORM_COMPANY, "COMPANY_MEMBER");

        mockMvc.perform(get("/internal/company-users/" + PLATFORM_MEMBERSHIP + "/groups")
                        .header("Authorization", bearer))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("every denial is a uniform 404 (never 403) confirming no existence leak")
    void whenCrossTenant_thenNever403() throws Exception {
        String bearer = bearerForCompany(PLATFORM_COMPANY, "PLATFORM_ADMIN");

        mockMvc.perform(get("/internal/documents/" + CLIENT_DOCUMENT).header("Authorization", bearer))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
        mockMvc.perform(get("/internal/groups/" + CLIENT_GROUP).header("Authorization", bearer))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    private void expect404(String bearer, String path) throws Exception {
        mockMvc.perform(get(path).header("Authorization", bearer)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    private void insertCompany(UUID id, String legalName, String slug, String document) {
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb) ON CONFLICT DO NOTHING",
                id, legalName, legalName, document, slug, legalName.toLowerCase().replace(' ', '.') + "@atlas.local");
    }

    private void insertFolder(UUID id, UUID companyId, UUID parentId, String code, String name, String path, int depth) {
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING",
                id, companyId, parentId, code, name, path, depth);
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

    private void insertDocument(UUID id, UUID companyId, UUID parentFolderId, String title) {
        jdbcTemplate.update("INSERT INTO documents (id, company_id, title, status, parent_folder_id) "
                        + "VALUES (?, ?, ?, 'PUBLISHED', ?) ON CONFLICT DO NOTHING",
                id, companyId, title, parentFolderId);
    }

    private void insertVersion(UUID id, UUID documentId, int number) {
        jdbcTemplate.update("INSERT INTO document_versions (id, document_id, version_number, content_hash, "
                        + "size_bytes, mime_type, storage_key) VALUES (?, ?, ?, ?, 10, 'application/pdf', ?) "
                        + "ON CONFLICT DO NOTHING",
                id, documentId, number, HASH, companyPath("it.pdf"));
    }

    private void insertDocumentType(UUID id, UUID companyId, String code, String name) {
        jdbcTemplate.update("INSERT INTO document_type (id, company_id, code, name, status) "
                        + "VALUES (?, ?, ?, ?, 'ACTIVE') ON CONFLICT DO NOTHING",
                id, companyId, code, name);
    }

    private void insertGroup(UUID id, UUID companyId, String code, String name) {
        jdbcTemplate.update("INSERT INTO organization_group (id, company_id, code, name, status) "
                        + "VALUES (?, ?, ?, ?, 'ACTIVE') ON CONFLICT DO NOTHING",
                id, companyId, code, name);
    }

    private String companyPath(String file) {
        return CLIENT_COMPANY + "/it/" + file;
    }
}
