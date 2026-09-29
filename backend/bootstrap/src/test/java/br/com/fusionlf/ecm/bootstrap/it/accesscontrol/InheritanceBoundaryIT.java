package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeRef;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B5.3 - inclusive inheritance boundary against the real schema.
 *
 * <p>Tree: {@code ROOT(closed) > MID(open) > LEAF(closed) > DOC(open)}. The first closed
 * ancestor ({@code LEAF}) must participate and stop the walk, so {@code ROOT}'s grant must
 * never reach {@code DOC} through {@code MID}.</p>
 */
class InheritanceBoundaryIT extends AbstractIT {

    private static final UUID ROOT = UUID.fromString("e1000000-0000-4000-8000-000000000001");
    private static final UUID MID = UUID.fromString("e1000000-0000-4000-8000-000000000002");
    private static final UUID LEAF = UUID.fromString("e1000000-0000-4000-8000-000000000003");
    private static final UUID DOC = UUID.fromString("e1000000-0000-4000-8000-000000000004");
    private static final UUID DOC_CLOSED = UUID.fromString("e1000000-0000-4000-8000-000000000005");

    private static final UUID GROUP_ID = UUID.fromString("e1000000-0000-4000-8000-000000000010");

    @BeforeEach
    void seedBoundaryTree() {
        resetDatabase();
        insertCompany();
        insertUser(FIXTURE_MEMBER_USER, "boundary-member@example.invalid");
        insertMembership(FIXTURE_MEMBER_MEMBERSHIP);
        insertGroup(GROUP_ID);
        insertGroupMember();
        insertFolder(ROOT, null, 0, false, "ROOT");
        insertFolder(MID, ROOT, 1, true, "CUSTOM");
        insertFolder(LEAF, MID, 2, false, "CUSTOM");
        insertDocument(DOC, LEAF, true);
        insertDocument(DOC_CLOSED, LEAF, false);
    }

    @Test
    @DisplayName("B5.3 nearest-first: chain is DOC > LEAF(closed), MID and ROOT are excluded")
    void whenBreakIsAtLeaf_thenChainStopsAtLeaf() {
        grant(ROOT, PermissionLevel.MANAGE);
        grant(LEAF, PermissionLevel.READ);

        EffectivePermission permission = load(DOC);

        assertThat(permission.level()).isEqualTo(PermissionLevel.READ);
        assertThat(permission.inherited()).isTrue();
        assertThat(permission.sourceResourceId()).isEqualTo(LEAF);
    }

    @Test
    @DisplayName("B5.3 grand-parent grant beyond the break never reaches the document")
    void whenOnlyGrandParentGrantExists_thenDocumentIsDenied() {
        grant(ROOT, PermissionLevel.MANAGE);
        grant(MID, PermissionLevel.MANAGE);

        EffectivePermission permission = load(DOC);

        assertThat(permission.level()).isNull();
        assertThat(permission.sourceResourceId()).isNull();
    }

    @Test
    @DisplayName("B5.3 closed node uses only its own grant")
    void whenNodeItselfIsClosed_thenAncestorGrantIsIgnored() {
        grant(ROOT, PermissionLevel.MANAGE);
        grant(LEAF, PermissionLevel.READ);

        EffectivePermission permission = load(DOC_CLOSED);

        assertThat(permission.level()).isNull();
        assertThat(permission.inherited()).isFalse();
    }

    @Test
    @DisplayName("B5.3 closed document with a direct grant resolves as direct, not inherited")
    void whenClosedDocumentHasOwnGrant_thenPermissionIsDirect() {
        grant(ROOT, PermissionLevel.MANAGE);
        grant(DOC_CLOSED, PermissionLevel.READ);

        EffectivePermission permission = load(DOC_CLOSED);

        assertThat(permission.level()).isEqualTo(PermissionLevel.READ);
        assertThat(permission.inherited()).isFalse();
        assertThat(permission.sourceResourceId()).isEqualTo(DOC_CLOSED);
    }

    @Test
    @DisplayName("B5.3 root without MANAGE keeps its own boundary closed")
    void whenRootIsClosed_thenRootResolvesWithOwnGrantOnly() {
        grant(ROOT, PermissionLevel.MANAGE);

        EffectivePermission permission = aclGate.load(subject(), ResourceType.FOLDER, ROOT, List.of());

        assertThat(permission.level()).isEqualTo(PermissionLevel.MANAGE);
        assertThat(permission.inherited()).isFalse();
        assertThat(permission.sourceResourceId()).isEqualTo(ROOT);
    }

    @Test
    @DisplayName("B5.3 batch resolution applies the same inclusive boundary")
    void whenBatchResolvesThroughBreak_thenGrandParentIsNotVisible() {
        grant(ROOT, PermissionLevel.MANAGE);
        grant(MID, PermissionLevel.MANAGE);
        grant(LEAF, PermissionLevel.READ);

        Map<UUID, EffectivePermission> resolved = aclGate.resolvePage(subject(), ResourceType.DOCUMENT,
                List.of(new NodeRef(ResourceType.DOCUMENT, DOC), new NodeRef(ResourceType.DOCUMENT, DOC_CLOSED)),
                Map.of(DOC, chain(), DOC_CLOSED, chain()));

        assertThat(resolved.get(DOC).level()).isEqualTo(PermissionLevel.READ);
        assertThat(resolved.get(DOC).sourceResourceId()).isEqualTo(LEAF);
        assertThat(resolved.get(DOC_CLOSED).level()).isNull();
    }

    @Test
    @DisplayName("B5.3 HTTP detail: document beyond the break is 404 (anti-oracle)")
    void whenDocumentIsBeyondBreak_thenDetailIs404() throws Exception {
        grant(ROOT, PermissionLevel.MANAGE);

        mockMvc.perform(get("/internal/documents/" + DOC).header("Authorization", member()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"));
    }

    @Test
    @DisplayName("B5.3 HTTP detail: document with a grant on the break ancestor is 200")
    void whenDocumentHasGrantOnBreakAncestor_thenDetailIs200() throws Exception {
        grant(ROOT, PermissionLevel.MANAGE);
        grant(LEAF, PermissionLevel.READ);

        mockMvc.perform(get("/internal/documents/" + DOC).header("Authorization", member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(DOC.toString()));
    }

    private List<PathNode> chain() {
        return List.of(new PathNode(LEAF, 2, false), new PathNode(MID, 1, true),
                new PathNode(ROOT, 0, false));
    }

    private EffectivePermission load(UUID documentId) {
        return aclGate.load(subject(), ResourceType.DOCUMENT, documentId, chain());
    }

    private NodeSubject subject() {
        return new NodeSubject(FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, List.of(GROUP_ID));
    }

    private String member() {
        return bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP,
                "COMPANY_MEMBER");
    }

    private void grant(UUID resourceId, PermissionLevel level) {
        jdbcTemplate.update("INSERT INTO node_grant "
                        + "(company_id, resource_type, resource_id, subject_user_id, level) "
                        + "VALUES (?, 'FOLDER', ?, ?, ?) ON CONFLICT DO NOTHING",
                FIXTURE_COMPANY, resourceId, FIXTURE_MEMBER_MEMBERSHIP, level.value());
    }

    private void insertCompany() {
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?::jsonb) "
                        + "ON CONFLICT DO NOTHING",
                FIXTURE_COMPANY, "Boundary Co", "Boundary Co", "90000000000099", "boundary-co", "ACTIVE",
                "LEGAL_ENTITY", "boundary-co@example.invalid", "{}", "America/Sao_Paulo", "pt_BR",
                "{}");
    }

    private void insertUser(UUID id, String email) {
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, 'Boundary', 'ACTIVE') "
                + "ON CONFLICT DO NOTHING", id, email);
    }

    private void insertMembership(UUID id) {
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                        + "VALUES (?, ?, ?, 'ACTIVE') ON CONFLICT DO NOTHING",
                id, FIXTURE_COMPANY, FIXTURE_MEMBER_USER);
    }

    private void insertGroup(UUID id) {
        jdbcTemplate.update("INSERT INTO organization_group (id, company_id, code, name, status) "
                + "VALUES (?, ?, 'BOUNDARY', 'Boundary Group', 'ACTIVE') ON CONFLICT DO NOTHING",
                id, FIXTURE_COMPANY);
    }

    private void insertGroupMember() {
        jdbcTemplate.update("INSERT INTO group_member (group_id, company_user_id) VALUES (?, ?) "
                + "ON CONFLICT DO NOTHING", GROUP_ID, FIXTURE_MEMBER_MEMBERSHIP);
    }

    private void insertFolder(UUID id, UUID parentId, int depth, boolean inherit, String code) {
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                id, FIXTURE_COMPANY, parentId, code, id.toString(), rootPathOf(parentId) + id + "/", depth,
                inherit);
    }

    private String rootPathOf(UUID parentId) {
        if (parentId == null) {
            return "/" + ROOT + "/";
        }
        if (ROOT.equals(parentId)) {
            return "/" + ROOT + "/";
        }
        if (MID.equals(parentId)) {
            return "/" + ROOT + "/" + MID + "/";
        }
        return "/" + ROOT + "/" + MID + "/" + LEAF + "/";
    }

    private void insertDocument(UUID id, UUID parentFolderId, boolean inherit) {
        jdbcTemplate.update("INSERT INTO documents (id, company_id, parent_folder_id, title, status, "
                        + "inherit_permissions) VALUES (?, ?, ?, ?, 'PUBLISHED', ?)",
                id, FIXTURE_COMPANY, parentFolderId, "Doc " + id, inherit);
    }
}
