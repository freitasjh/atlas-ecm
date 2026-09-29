package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeRef;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.exception.TooManyGrantsException;
import br.com.fusionlf.ecm.accesscontrol.impl.acl.AclChainBuilder;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B5.3 - batch budget of {@code MAX_BATCH_NODES = 100} against the real repository, plus the
 * phantom-UUID hardening: a node that does not exist must never inherit permissions permissively.
 *
 * <p>B7.1 adds the projection budget on top: at most 10 windows / 1.000 candidates per listing.
 * 1.000 candidates are projected with an exact total; 1.001 fail closed with a generic 503 and no
 * partial content or total.</p>
 */
class AclBatchLimitIT extends AbstractIT {

    private static final UUID FOLDER = UUID.fromString("e3000000-0000-4000-8000-000000000002");
    private static final UUID GROUP_ID = UUID.fromString("e3000000-0000-4000-8000-000000000010");
    private static final UUID PHANTOM = UUID.fromString("e3000000-0000-4000-8000-0000000000ff");

    @BeforeEach
    void seedFlatFolder() {
        resetDatabase();
        insertCompany();
        insertUser();
        insertMembership();
        insertGroup();
        insertGroupMember();
        insertFolder();
        grantDirect(FIXTURE_COMPANY, ResourceType.FOLDER, FIXTURE_ROOT, FIXTURE_MEMBER_MEMBERSHIP,
                PermissionLevel.READ);
    }

    @Test
    @DisplayName("B5.3 exactly 100 nodes resolve in one window")
    void whenExactly100Nodes_thenAllResolve() {
        List<NodeRef> refs = new ArrayList<>();
        Map<UUID, List<PathNode>> chains = new LinkedHashMap<>();
        for (UUID documentId : seedDocuments(100)) {
            refs.add(new NodeRef(ResourceType.DOCUMENT, documentId));
            chains.put(documentId, List.of(new PathNode(FOLDER, 1, true), new PathNode(FIXTURE_ROOT, 0, false)));
        }

        Map<UUID, EffectivePermission> resolved = aclGate.resolvePage(subject(), ResourceType.DOCUMENT,
                refs, chains);

        assertThat(AclChainBuilder.MAX_BATCH_NODES).isEqualTo(100);
        assertThat(resolved).hasSize(100);
        assertThat(resolved.values()).allSatisfy(permission -> {
            assertThat(permission.level()).isEqualTo(PermissionLevel.READ);
            assertThat(permission.inherited()).isTrue();
            assertThat(permission.sourceResourceId()).isEqualTo(FIXTURE_ROOT);
        });
    }

    @Test
    @DisplayName("B5.3 101 nodes violate MAX_BATCH_NODES and are rejected")
    void when101Nodes_thenLimitIsViolated() {
        List<NodeRef> refs = new ArrayList<>();
        Map<UUID, List<PathNode>> chains = new LinkedHashMap<>();
        for (UUID documentId : seedDocuments(101)) {
            refs.add(new NodeRef(ResourceType.DOCUMENT, documentId));
            chains.put(documentId, List.of(new PathNode(FOLDER, 1, true)));
        }

        assertThatThrownBy(() -> aclGate.resolvePage(subject(), ResourceType.DOCUMENT, refs, chains))
                .isInstanceOf(TooManyGrantsException.class)
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(422));
    }

    @Test
    @DisplayName("B5.3 phantom UUID has no inheritance flag: 503 fail-closed, never permissive")
    void whenPhantomUuidIsResolved_thenSnapshotIsIncomplete() {
        UUID real = seedDocuments(1).get(0);
        List<NodeRef> refs = List.of(new NodeRef(ResourceType.DOCUMENT, real),
                new NodeRef(ResourceType.DOCUMENT, PHANTOM));
        Map<UUID, List<PathNode>> chains = Map.of(real,
                List.of(new PathNode(FOLDER, 1, true), new PathNode(FIXTURE_ROOT, 0, false)),
                PHANTOM, List.of(new PathNode(FOLDER, 1, true), new PathNode(FIXTURE_ROOT, 0, false)));

        assertThatThrownBy(() -> aclGate.resolvePage(subject(), ResourceType.DOCUMENT, refs, chains))
                .isInstanceOfSatisfying(BaseException.class, error -> {
                    assertThat(error.getHttpStatus().value()).isEqualTo(503);
                    assertThat(error.getMessage()).isEqualTo("ACL inheritance snapshot is incomplete");
                });
    }

    @Test
    @DisplayName("B5.3 phantom UUID on the single-node path is not answered with permissive inheritance")
    void whenPhantomUuidIsLoaded_thenResolutionFailsClosed() {
        assertThatThrownBy(() -> aclGate.load(subject(), ResourceType.DOCUMENT, PHANTOM,
                List.of(new PathNode(FOLDER, 1, true))))
                .isInstanceOfSatisfying(BaseException.class, error -> {
                    assertThat(error.getHttpStatus().value()).isEqualTo(404);
                    assertThat(error.getMessage()).isEqualTo("Resource not found");
                });
    }

    @Test
    @DisplayName("B7.1 exactly 1000 candidates are projected in ten windows with an exact total")
    void when1000Candidates_thenExactTotal() throws Exception {
        promoteRootGrantToManage();
        seedDocuments(1000);

        mockMvc.perform(get("/internal/documents/filter").param("size", "20")
                        .header("Authorization", member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(20))
                .andExpect(jsonPath("$.page.totalElements").value(1000));
    }

    @Test
    @DisplayName("B7.1 1001 candidates exceed the projection budget -> 503, no partial page or total")
    void when1001Candidates_thenBudgetExceeded() throws Exception {
        promoteRootGrantToManage();
        seedDocuments(1001);

        mockMvc.perform(get("/internal/documents/filter").param("size", "20")
                        .header("Authorization", member()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.content").doesNotExist())
                .andExpect(jsonPath("$.page").doesNotExist())
                .andExpect(jsonPath("$.message").value("ACL projection budget exceeded"))
                .andExpect(jsonPath("$.status").value(503));
    }

    /**
     * The listing path requires a valid MANAGE grant on the root. {@code uq_node_grant_user} is
     * unique per (resource, subject), so the seeded READ row is promoted instead of added.
     */
    private void promoteRootGrantToManage() {
        jdbcTemplate.update("UPDATE node_grant SET level = 4 WHERE company_id = ? "
                        + "AND resource_type = 'FOLDER' AND resource_id = ? AND subject_user_id = ?",
                FIXTURE_COMPANY, FIXTURE_ROOT, FIXTURE_MEMBER_MEMBERSHIP);
    }

    private String member() {
        return bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP,
                "COMPANY_MEMBER");
    }

    private List<UUID> seedDocuments(int count) {
        List<UUID> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            UUID id = UUID.fromString(String.format("e3000000-0000-4000-8000-%012d", 100 + i));
            ids.add(id);
        }
        jdbcTemplate.batchUpdate("INSERT INTO documents (id, company_id, parent_folder_id, title, status, "
                        + "inherit_permissions) VALUES (?, ?, ?, ?, 'PUBLISHED', TRUE)",
                ids.stream().map(id -> new Object[]{id, FIXTURE_COMPANY, FOLDER, "Doc " + id}).toList());
        return ids;
    }

    private NodeSubject subject() {
        return new NodeSubject(FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, List.of(GROUP_ID));
    }

    private void insertCompany() {
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?::jsonb) "
                        + "ON CONFLICT DO NOTHING",
                FIXTURE_COMPANY, "BatchLimit Co", "BatchLimit Co", "90000000000097", "batchlimit-co", "ACTIVE",
                "LEGAL_ENTITY", "batchlimit-co@example.invalid", "{}", "America/Sao_Paulo", "pt_BR",
                "{}");
    }

    private void insertUser() {
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) "
                        + "VALUES (?, 'batchlimit-member@example.invalid', 'BatchLimit', 'ACTIVE') "
                        + "ON CONFLICT DO NOTHING", FIXTURE_MEMBER_USER);
    }

    private void insertMembership() {
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                        + "VALUES (?, ?, ?, 'ACTIVE') ON CONFLICT DO NOTHING",
                FIXTURE_MEMBER_MEMBERSHIP, FIXTURE_COMPANY, FIXTURE_MEMBER_USER);
    }

    private void insertGroup() {
        jdbcTemplate.update("INSERT INTO organization_group (id, company_id, code, name, status) "
                        + "VALUES (?, ?, 'BATCHLIMIT', 'BatchLimit Group', 'ACTIVE') ON CONFLICT DO NOTHING",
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
