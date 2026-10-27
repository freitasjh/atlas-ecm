package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeInheritanceReader;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.organization.api.events.GroupDeleted;
import br.com.fusionlf.ecm.organization.api.events.GroupMemberRemoved;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Pinned to stage A: the subject of
 * {@code whenPutWithoutWriteCode_then403} <b>is</b> the denial of L1. Under the product default (B)
 * the member holds {@code FOLDER_WRITE}, clears L1 and meets the L2 anti-oracle {@code 404} (the
 * {@code @Primary TestReader} answers an empty chain for {@code FOLDER_A}), so the old 403 premise
 * no longer holds there.
 */
@TestPropertySource(properties = "atlas.acl.l1.stage=A")
class NodePermissionIT extends AbstractIT {

    private static final UUID COMPANY_A = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final UUID COMPANY_B = UUID.fromString("00000000-0000-0000-0000-0000000000c2");
    private static final UUID ROOT_A = UUID.fromString("00000000-0000-0000-0000-0000000000c3");
    private static final UUID FOLDER_A = UUID.fromString("00000000-0000-0000-0000-0000000000c4");
    private static final UUID FOLDER_EMPTY = UUID.fromString("00000000-0000-0000-0000-0000000000c5");
    private static final UUID ROOT_B = UUID.fromString("00000000-0000-0000-0000-0000000000c6");
    private static final UUID DOC_A = UUID.fromString("00000000-0000-0000-0000-0000000000c7");
    private static final UUID ADMIN_USER_A = UUID.fromString("00000000-0000-0000-0000-0000000000c8");
    private static final UUID ADMIN_MA = UUID.fromString("00000000-0000-0000-0000-0000000000c9");
    private static final UUID MEMBER_USER_A = UUID.fromString("00000000-0000-0000-0000-0000000000ca");
    private static final UUID MEMBER_MA = UUID.fromString("00000000-0000-0000-0000-0000000000cb");
    private static final UUID PLATFORM_USER = UUID.fromString("00000000-0000-0000-0000-0000000000cc");
    private static final UUID MEMBER_MC = UUID.fromString("00000000-0000-0000-0000-0000000000cd");
    private static final UUID ADMIN_USER_B = UUID.fromString("00000000-0000-0000-0000-0000000000ce");
    private static final UUID MEMBER_MB = UUID.fromString("00000000-0000-0000-0000-0000000000cf");
    private static final UUID GROUP_A = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
    private static final String KEY_PREFIX = "node-permission-it:";

    @Autowired
    private ApplicationEventPublisher events;

    @Autowired
    private TestReader reader;

    @TestConfiguration
    static class AclTestConfig {
        @Bean
        @Primary
        TestReader testInheritanceReader() {
            return new TestReader();
        }
    }

    /**
     * Pure test fixture, not a production reader.
     *
     * <p>This in-memory double is {@code @Primary} on purpose: it lets a folder-only test decide
     * the chain and the inheritance flag of any node without touching {@code folders.path} or
     * {@code documents.parent_folder_id}. It answers an <b>empty ancestor chain</b> and
     * {@code inherit=true} for every id it was not seeded with, so it can never prove that the real
     * folder/document chain is walked.</p>
     *
     * <p>Consequence, and the reason {@code DocumentAclRealReaderIT} exists: this fixture hides a
     * cross-type {@code ancestorChain} defect, in which the guard asked the inheritance flag of a
     * {@code FOLDER} ancestor with {@code ResourceType.DOCUMENT} and every {@code DOCUMENT} route
     * answered 404 (B6.2 fix). Any behaviour that depends on the real tree must be covered there,
     * with the real {@code DocumentNodeInheritanceReader} and no {@code @Primary} override.</p>
     */
    public static class TestReader implements NodeInheritanceReader {
        private final Map<String, Boolean> flags = new ConcurrentHashMap<>();
        private final Map<String, List<UUID>> ancestors = new ConcurrentHashMap<>();

        private String key(UUID companyId, ResourceType type, UUID resourceId) {
            return companyId + ":" + type + ":" + resourceId;
        }

        void flag(UUID companyId, ResourceType type, UUID resourceId, boolean inherit) {
            flags.put(key(companyId, type, resourceId), inherit);
        }

        void ancestors(UUID companyId, ResourceType type, UUID resourceId, List<UUID> ids) {
            ancestors.put(key(companyId, type, resourceId), List.copyOf(ids));
        }

        void reset() {
            flags.clear();
            ancestors.clear();
        }

        @Override
        public boolean inheritPermissions(UUID companyId, ResourceType type, UUID resourceId) {
            return flags.getOrDefault(key(companyId, type, resourceId), true);
        }

        @Override
        public List<UUID> ancestorIds(UUID companyId, ResourceType type, UUID resourceId) {
            return ancestors.getOrDefault(key(companyId, type, resourceId), List.of());
        }

        @Override
        public void setInheritPermissions(UUID companyId, ResourceType type, UUID resourceId, boolean inherit) {
            flags.put(key(companyId, type, resourceId), inherit);
        }
    }

    @BeforeEach
    void seedFixture() {
        resetDatabase();
        reader.reset();
        insertCompany(COMPANY_A, "Tenant A IT", "tenant-a-it", "20000000000001");
        insertCompany(COMPANY_B, "Tenant B IT", "tenant-b-it", "20000000000002");
        insertUser(ADMIN_USER_A, "admin.a.it@atlas.local");
        insertUser(MEMBER_USER_A, "member.a.it@atlas.local");
        insertUser(PLATFORM_USER, "platform.c.it@atlas.local");
        insertUser(ADMIN_USER_B, "admin.b.it@atlas.local");
        insertMembership(ADMIN_MA, COMPANY_A, ADMIN_USER_A);
        insertMembership(MEMBER_MA, COMPANY_A, MEMBER_USER_A);
        insertMembership(MEMBER_MC, COMPANY_A, PLATFORM_USER);
        insertMembership(MEMBER_MB, COMPANY_B, ADMIN_USER_B);
        insertFolder(ROOT_A, COMPANY_A, null, "ROOT", "Raiz", "/" + ROOT_A + "/", 0);
        insertFolder(FOLDER_A, COMPANY_A, ROOT_A, "CUSTOM", "Pasta", "/" + ROOT_A + "/" + FOLDER_A + "/", 1);
        insertFolder(FOLDER_EMPTY, COMPANY_A, ROOT_A, "CUSTOM", "Vazia", "/" + ROOT_A + "/" + FOLDER_EMPTY + "/", 1);
        insertFolder(ROOT_B, COMPANY_B, null, "ROOT", "Raiz", "/" + ROOT_B + "/", 0);
        insertDocument(DOC_A, COMPANY_A, FOLDER_A, "Doc A");
        insertGroup(GROUP_A, COMPANY_A, "GRUPO_A_IT", "Grupo A IT");
        grantRootManage(COMPANY_A, ROOT_A, ADMIN_MA);
        grantRootManage(COMPANY_B, ROOT_B, MEMBER_MB);
        insertGrant(COMPANY_A, "FOLDER", FOLDER_A, ADMIN_MA, null, 4);
    }

    private String adminA() {
        return bearerForCompany(ADMIN_USER_A, COMPANY_A, ADMIN_MA, "COMPANY_ADMIN");
    }

    private String memberA() {
        return bearerForCompany(MEMBER_USER_A, COMPANY_A, MEMBER_MA, "COMPANY_MEMBER");
    }

    private String platformInA() {
        return bearerForCompany(PLATFORM_USER, COMPANY_A, MEMBER_MC, "PLATFORM_ADMIN");
    }

    private String adminB() {
        return bearerForCompany(ADMIN_USER_B, COMPANY_B, MEMBER_MB, "COMPANY_ADMIN");
    }

    @Test
    @DisplayName("P2+P1 folders: PUT grants then GET returns the set")
    void whenPutGrant_then200AndGet() throws Exception {
        String body = grantsJson(userGrant(ADMIN_MA, "MANAGE"), everyoneGrant("READ"));

        mockMvc.perform(put("/internal/folders/" + FOLDER_A + "/permissions").header("Authorization", adminA())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resourceType").value("FOLDER"))
                .andExpect(jsonPath("$.grants.length()").value(2));

        mockMvc.perform(get("/internal/folders/" + FOLDER_A + "/permissions").header("Authorization", adminA()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grants.length()").value(2));
    }

    @Test
    @DisplayName("P1 with only READ -> 403 (RN-19)")
    void whenGetWithReadOnly_then403() throws Exception {
        mockMvc.perform(get("/internal/folders/" + ROOT_A + "/permissions").header("Authorization", memberA()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("P2 without FOLDER_WRITE code -> 403 by L1 (class pinned to stage A)")
    void whenPutWithoutWriteCode_then403() throws Exception {
        mockMvc.perform(put("/internal/folders/" + FOLDER_A + "/permissions").header("Authorization", memberA())
                        .contentType(MediaType.APPLICATION_JSON).content(grantsJson(everyoneGrant("READ"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("PUT with other-tenant subject -> 404 uniform (RN-11)")
    void whenPutSubjectOtherTenant_then404() throws Exception {
        String body = grantsJson(userGrant(MEMBER_MB, "READ"));

        mockMvc.perform(put("/internal/folders/" + FOLDER_A + "/permissions").header("Authorization", adminA())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("EVERYONE of another tenant grants nothing -> 404 (cross-tenant)")
    void whenEveryoneOtherTenant_then404() throws Exception {
        mockMvc.perform(get("/internal/folders/" + ROOT_B + "/permissions").header("Authorization", adminA()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("201 grants in PUT -> 422 TOO_MANY_GRANTS (RN-14)")
    void when201Grants_then422() throws Exception {
        StringBuilder grants = new StringBuilder();
        for (int i = 0; i < 201; i++) {
            if (i > 0) {
                grants.append(',');
            }
            grants.append(everyoneGrant("READ"));
        }

        mockMvc.perform(put("/internal/folders/" + FOLDER_A + "/permissions").header("Authorization", adminA())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(keyedGrantsJson(KEY_PREFIX + UUID.randomUUID(), grants.toString())))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("DELETE grant of another node -> 404 GRANT_NOT_FOUND")
    void whenDeleteGrantOfOtherNode_then404() throws Exception {
        mockMvc.perform(put("/internal/folders/" + FOLDER_A + "/permissions").header("Authorization", adminA())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(grantsJson(userGrant(ADMIN_MA, "MANAGE"))))
                .andExpect(status().isOk());
        UUID grantId = grantId(COMPANY_A, "FOLDER", FOLDER_A, ADMIN_MA);

        mockMvc.perform(delete("/internal/folders/" + ROOT_A + "/permissions/" + grantId)
                        .header("Authorization", adminA())
                        .header("Idempotency-Key", KEY_PREFIX + UUID.randomUUID()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("break inheritance without own grant -> 422")
    void whenBreakWithoutOwnGrant_then422() throws Exception {
        reader.ancestors(COMPANY_A, ResourceType.FOLDER, FOLDER_EMPTY, List.of(ROOT_A));

        mockMvc.perform(put("/internal/folders/" + FOLDER_EMPTY + "/permissions/inheritance")
                        .header("Authorization", adminA())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"inherit\":false}"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("break inheritance without MANAGE on parent -> 403")
    void whenBreakWithoutManageOnParent_then403() throws Exception {
        insertGrant(COMPANY_A, "FOLDER", FOLDER_A, MEMBER_MC, null, 4);
        reader.ancestors(COMPANY_A, ResourceType.FOLDER, FOLDER_A, List.of(ROOT_A));

        mockMvc.perform(put("/internal/folders/" + FOLDER_A + "/permissions/inheritance")
                        .header("Authorization", platformInA())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"inherit\":false}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("PUT removing last MANAGE on break -> 409 LAST_MANAGE_REQUIRED")
    void whenReplaceRemovingLastManageOnBreak_then409() throws Exception {
        reader.flag(COMPANY_A, ResourceType.FOLDER, ROOT_A, false);

        mockMvc.perform(put("/internal/folders/" + ROOT_A + "/permissions").header("Authorization", adminA())
                        .contentType(MediaType.APPLICATION_JSON).content(grantsJson(everyoneGrant("READ"))))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("DELETE last MANAGE on break -> 409 LAST_MANAGE_REQUIRED")
    void whenDeleteLastManageOnBreak_then409() throws Exception {
        reader.flag(COMPANY_A, ResourceType.FOLDER, ROOT_A, false);
        UUID grantId = grantId(COMPANY_A, "FOLDER", ROOT_A, ADMIN_MA);

        mockMvc.perform(delete("/internal/folders/" + ROOT_A + "/permissions/" + grantId)
                        .header("Authorization", adminA())
                        .header("Idempotency-Key", KEY_PREFIX + UUID.randomUUID()))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("concurrent PUTs -> consistent final state, last writer wins")
    void whenConcurrentPut_thenConsistentFinalState() throws Exception {
        String setA = keyedGrantsJson(KEY_PREFIX + UUID.randomUUID(), userGrant(ADMIN_MA, "MANAGE"));
        String setB = keyedGrantsJson(KEY_PREFIX + UUID.randomUUID(),
                userGrant(ADMIN_MA, "MANAGE"), everyoneGrant("READ"));
        String bearer = adminA();
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger ok = new AtomicInteger();

        Runnable putA = () -> {
            try {
                start.await(5, TimeUnit.SECONDS);
                mockMvc.perform(put("/internal/folders/" + FOLDER_A + "/permissions")
                                .header("Authorization", bearer)
                                .contentType(MediaType.APPLICATION_JSON).content(setA))
                        .andExpect(status().isOk());
                ok.incrementAndGet();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        };
        Runnable putB = () -> {
            try {
                start.await(5, TimeUnit.SECONDS);
                mockMvc.perform(put("/internal/folders/" + FOLDER_A + "/permissions")
                                .header("Authorization", bearer)
                                .contentType(MediaType.APPLICATION_JSON).content(setB))
                        .andExpect(status().isOk());
                ok.incrementAndGet();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        };
        Thread first = new Thread(putA);
        Thread second = new Thread(putB);
        first.start();
        second.start();
        start.countDown();
        first.join(15000);
        second.join(15000);

        assertThat(ok.get()).isEqualTo(2);
        int count = grantCount(COMPANY_A, "FOLDER", FOLDER_A);
        assertThat(count).isIn(1, 2);
        if (count == 1) {
            assertThat(everyoneCount(COMPANY_A, "FOLDER", FOLDER_A)).isZero();
        }
    }

    @Test
    @DisplayName("GroupMemberRemoved preserves direct grants, marks processed (idempotent)")
    void whenMemberRemoved_thenDirectPreserved() throws Exception {
        insertGrant(COMPANY_A, "FOLDER", FOLDER_A, MEMBER_MA, null, 1);
        insertGroupGrant(COMPANY_A, "FOLDER", FOLDER_A, GROUP_A, 1);
        insertMember(GROUP_A, MEMBER_MA);

        events.publishEvent(new GroupMemberRemoved(COMPANY_A, GROUP_A, MEMBER_MA, ADMIN_MA));

        assertThat(userGrantCount(COMPANY_A, "FOLDER", FOLDER_A, MEMBER_MA)).isEqualTo(1);
        assertThat(processedCount()).isEqualTo(1);

        events.publishEvent(new GroupMemberRemoved(COMPANY_A, GROUP_A, MEMBER_MA, ADMIN_MA));

        assertThat(userGrantCount(COMPANY_A, "FOLDER", FOLDER_A, MEMBER_MA)).isEqualTo(1);
        assertThat(processedCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("GroupDeleted revokes group grants in bulk, re-delivery is a no-op")
    void whenGroupDeleted_thenGroupGrantsRevoked() throws Exception {
        insertGrant(COMPANY_A, "FOLDER", FOLDER_A, MEMBER_MA, null, 1);
        insertGroupGrant(COMPANY_A, "FOLDER", FOLDER_A, GROUP_A, 1);
        insertGroupGrant(COMPANY_A, "FOLDER", ROOT_A, GROUP_A, 2);

        events.publishEvent(new GroupDeleted(COMPANY_A, GROUP_A, ADMIN_MA));

        assertThat(groupGrantCount(COMPANY_A, GROUP_A)).isZero();
        assertThat(userGrantCount(COMPANY_A, "FOLDER", FOLDER_A, MEMBER_MA)).isEqualTo(1);

        events.publishEvent(new GroupDeleted(COMPANY_A, GROUP_A, ADMIN_MA));

        assertThat(groupGrantCount(COMPANY_A, GROUP_A)).isZero();
        assertThat(processedCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("P6+P5 documents: PUT then GET")
    void whenPutDocuments_then200AndGet() throws Exception {
        insertGrant(COMPANY_A, "DOCUMENT", DOC_A, ADMIN_MA, null, 4);

        mockMvc.perform(put("/internal/documents/" + DOC_A + "/permissions").header("Authorization", adminA())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(grantsJson(userGrant(ADMIN_MA, "MANAGE"), everyoneGrant("READ"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resourceType").value("DOCUMENT"));

        mockMvc.perform(get("/internal/documents/" + DOC_A + "/permissions").header("Authorization", adminA()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grants.length()").value(2));
    }

    /**
     * Canonical ADR-018 payload: {@code permissions:[...]} capabilities plus the mandatory
     * {@code idempotencyKey} and the conditional {@code confirmPublicExposure}. A fresh key per
     * call keeps every request an independent operation.
     */
    private String grantsJson(String... items) {
        return keyedGrantsJson(KEY_PREFIX + UUID.randomUUID(), items);
    }

    private String keyedGrantsJson(String idempotencyKey, String... items) {
        return "{\"idempotencyKey\":\"" + idempotencyKey + "\",\"confirmPublicExposure\":true,\"grants\":["
                + String.join(",", items) + "]}";
    }

    private String userGrant(UUID companyUserId, String level) {
        return "{\"subjectType\":\"USER\",\"subjectUserId\":\"" + companyUserId + "\",\"permissions\":"
                + capabilities(level) + "}";
    }

    private String everyoneGrant(String level) {
        return "{\"subjectType\":\"EVERYONE\",\"permissions\":" + capabilities(level) + "}";
    }

    private String capabilities(String level) {
        return switch (level) {
            case "READ" -> "[\"READ\"]";
            case "WRITE" -> "[\"READ\",\"WRITE\"]";
            case "DELETE" -> "[\"READ\",\"WRITE\",\"DELETE\"]";
            default -> "[\"READ\",\"WRITE\",\"DELETE\",\"MANAGE\"]";
        };
    }

    private UUID grantId(UUID companyId, String type, UUID resourceId, UUID subjectUserId) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM node_grant WHERE company_id = ? AND resource_type = ? AND resource_id = ? "
                        + "AND subject_user_id = ?",
                UUID.class, companyId, type, resourceId, subjectUserId);
    }

    private int grantCount(UUID companyId, String type, UUID resourceId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = ? AND resource_id = ?",
                Integer.class, companyId, type, resourceId);
        return count == null ? 0 : count;
    }

    private int userGrantCount(UUID companyId, String type, UUID resourceId, UUID subjectUserId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = ? AND resource_id = ? "
                        + "AND subject_user_id = ?",
                Integer.class, companyId, type, resourceId, subjectUserId);
        return count == null ? 0 : count;
    }

    private int groupGrantCount(UUID companyId, UUID groupId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND subject_group_id = ?",
                Integer.class, companyId, groupId);
        return count == null ? 0 : count;
    }

    private int everyoneCount(UUID companyId, String type, UUID resourceId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = ? AND resource_id = ? "
                        + "AND subject_everyone = TRUE",
                Integer.class, companyId, type, resourceId);
        return count == null ? 0 : count;
    }

    private int processedCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM processed_event WHERE consumer = 'acl-revocation'", Integer.class);
        return count == null ? 0 : count;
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

    private void insertDocument(UUID id, UUID companyId, UUID parentFolderId, String title) {
        jdbcTemplate.update("INSERT INTO documents (id, company_id, title, status, parent_folder_id) "
                        + "VALUES (?, ?, ?, 'PUBLISHED', ?) ON CONFLICT DO NOTHING",
                id, companyId, title, parentFolderId);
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

    private void insertGroup(UUID id, UUID companyId, String code, String name) {
        jdbcTemplate.update("INSERT INTO organization_group (id, company_id, code, name, status) "
                        + "VALUES (?, ?, ?, ?, 'ACTIVE') ON CONFLICT DO NOTHING",
                id, companyId, code, name);
    }

    private void insertMember(UUID groupId, UUID companyUserId) {
        jdbcTemplate.update("INSERT INTO group_member (group_id, company_user_id) VALUES (?, ?) "
                        + "ON CONFLICT DO NOTHING",
                groupId, companyUserId);
    }

    private void insertGrant(UUID companyId, String type, UUID resourceId, UUID subjectUserId, UUID subjectGroupId,
                             int level) {
        jdbcTemplate.update("INSERT INTO node_grant (company_id, resource_type, resource_id, subject_user_id, "
                        + "subject_group_id, level) VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING",
                companyId, type, resourceId, subjectUserId, subjectGroupId, level);
    }

    private void insertGroupGrant(UUID companyId, String type, UUID resourceId, UUID groupId, int level) {
        insertGrant(companyId, type, resourceId, null, groupId, level);
    }
}
