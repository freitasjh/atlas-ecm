package br.com.fusionlf.ecm.bootstrap.it.audit;

import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// COV-011 (ADR-002 sections 3.2 and 8, SPEC-002 CA-03/CA-07): coverage sweep.
// Denominator = persisted operation. Inventory below names every HTTP write of
// the 14 controllers; the structural test crosses the real handler mapping
// against it, so a new write endpoint turns this IT red naming the orphan.
// Named exceptions (no literal this wave): logout and login 0 events (C-20).
// Folder move to current parent persists nothing (0 rows); same-holder
// check-out renewal persists and records DOCUMENT_CHECKED_OUT.
// Check-in HTTP is the named 2-line case: DOCUMENT_CHECKED_IN + VERSION_CREATED.
// COMPANY_USER_ROLE_GRANTED/REVOKED are sub-operations of PUT company-users
// (role rewrites emit one row per granted/revoked code besides UPDATED).
class AuditCoverageSweepIT extends AbstractIT {

    private static final Pattern WRITE_VERBS = Pattern.compile("^(POST|PUT|PATCH|DELETE)$");

    private static final Map<String, Set<String>> INVENTORY = inventory();

    private static Map<String, Set<String>> inventory() {
        Map<String, Set<String>> inv = new LinkedHashMap<>();
        inv.put("POST /internal/types", Set.of("DOCUMENT_TYPE_CREATED"));
        inv.put("PUT /internal/types/{id}", Set.of("DOCUMENT_TYPE_UPDATED"));
        inv.put("PATCH /internal/types/{id}/status", Set.of("DOCUMENT_TYPE_UPDATED"));
        inv.put("PUT /internal/types/{id}/parent", Set.of("DOCUMENT_TYPE_UPDATED"));
        inv.put("DELETE /internal/types/{id}", Set.of("DOCUMENT_TYPE_DELETED"));
        inv.put("POST /internal/types/{id}/fields", Set.of("FIELD_ADDED"));
        inv.put("PUT /internal/types/{id}/fields/{key}", Set.of("FIELD_UPDATED"));
        inv.put("DELETE /internal/types/{id}/fields/{key}", Set.of("FIELD_REMOVED"));
        inv.put("POST /internal/company-users/invite", Set.of("COMPANY_USER_CREATED"));
        inv.put("POST /internal/company-users/accept", Set.of("COMPANY_USER_UPDATED"));
        inv.put("POST /internal/company-users", Set.of("COMPANY_USER_CREATED"));
        inv.put("PUT /internal/company-users/{id}", Set.of("COMPANY_USER_UPDATED"));
        inv.put("POST /internal/company-users/{id}/block", Set.of("COMPANY_USER_BLOCKED"));
        inv.put("POST /internal/company-users/{id}/unblock", Set.of("COMPANY_USER_UNBLOCKED"));
        inv.put("DELETE /internal/company-users/{id}", Set.of("COMPANY_USER_DELETED"));
        inv.put("POST /internal/users", Set.of("USER_CREATED"));
        inv.put("PUT /internal/users/{id}", Set.of("USER_UPDATED"));
        inv.put("POST /internal/users/{id}/block-global", Set.of("USER_UPDATED"));
        inv.put("POST /internal/users/{id}/unblock-global", Set.of("USER_UPDATED"));
        inv.put("POST /internal/auth/login", Set.of());
        inv.put("POST /internal/auth/logout", Set.of());
        inv.put("POST /internal/auth/change-password", Set.of("PASSWORD_CHANGED"));
        inv.put("POST /internal/groups", Set.of("GROUP_CREATED"));
        inv.put("PUT /internal/groups/{id}", Set.of("GROUP_UPDATED"));
        inv.put("DELETE /internal/groups/{id}", Set.of("GROUP_DELETED"));
        inv.put("PATCH /internal/groups/{id}/status", Set.of("GROUP_UPDATED"));
        inv.put("POST /internal/groups/{id}/members", Set.of("GROUP_MEMBER_ADDED"));
        inv.put("DELETE /internal/groups/{id}/members/{companyUserId}", Set.of("GROUP_MEMBER_REMOVED"));
        inv.put("POST /internal/folders", Set.of("FOLDER_CREATED"));
        inv.put("PUT /internal/folders/{id}", Set.of("FOLDER_UPDATED"));
        inv.put("POST /internal/folders/{id}/move", Set.of("FOLDER_MOVED"));
        inv.put("DELETE /internal/folders/{id}", Set.of("FOLDER_DELETED"));
        inv.put("POST /internal/documents", Set.of("DOCUMENT_CREATED"));
        inv.put("PUT /internal/documents/{id}", Set.of("DOCUMENT_UPDATED"));
        inv.put("DELETE /internal/documents/{id}", Set.of("DOCUMENT_DELETED"));
        inv.put("PATCH /internal/documents/{id}/status", Set.of("DOCUMENT_STATUS_CHANGED"));
        inv.put("GET /internal/documents/{id}/content", Set.of("DOCUMENT_DOWNLOADED"));
        inv.put("POST /internal/documents/{documentId}/check-out", Set.of("DOCUMENT_CHECKED_OUT"));
        inv.put("DELETE /internal/documents/{documentId}/lock", Set.of("DOCUMENT_LOCK_RELEASED"));
        inv.put("POST /internal/documents/{documentId}/check-in", Set.of("DOCUMENT_CHECKED_IN", "VERSION_CREATED"));
        inv.put("POST /internal/documents/{documentId}/force-unlock", Set.of("DOCUMENT_FORCE_UNLOCKED"));
        inv.put("POST /internal/documents/{documentId}/versions", Set.of("VERSION_CREATED"));
        inv.put("POST /internal/documents/{documentId}/versions/{v}/restore", Set.of("VERSION_RESTORED"));
        inv.put("PUT /internal/folders/{id}/permissions", Set.of("PERMISSION_GRANTED"));
        inv.put("PUT /internal/folders/{id}/permissions/inheritance", Set.of("PERMISSION_REPLACED"));
        inv.put("DELETE /internal/folders/{id}/permissions/{grantId}", Set.of("PERMISSION_REVOKED"));
        inv.put("PUT /internal/documents/{id}/permissions", Set.of("PERMISSION_GRANTED"));
        inv.put("PUT /internal/documents/{id}/permissions/inheritance", Set.of("PERMISSION_REPLACED"));
        inv.put("DELETE /internal/documents/{id}/permissions/{grantId}", Set.of("PERMISSION_REVOKED"));
        inv.put("POST /internal/companies", Set.of("COMPANY_CREATED"));
        inv.put("PUT /internal/companies/{id}", Set.of("COMPANY_UPDATED"));
        inv.put("PATCH /internal/companies/{id}/status", Set.of("COMPANY_UPDATED"));
        inv.put("POST /internal/registrations", Set.of("COMPANY_REGISTERED"));
        inv.put("POST /internal/audit/retention/purge-runs", Set.of("RETENTION_PURGE_REQUESTED"));
        inv.put("POST /internal/audit/retention/purge-runs/{runId}/confirm",
                Set.of("RETENTION_PURGE_CONFIRMED", "RETENTION_PURGE_REJECTED"));
        inv.put("POST /internal/audit/legal-holds", Set.of("LEGAL_HOLD_PLACED"));
        inv.put("POST /internal/audit/legal-holds/{holdId}/release", Set.of("LEGAL_HOLD_RELEASED"));
        // C-11/ADR-002: erasure suspends AuditRecorder literals by design (D-G) — the
        // retention_purge_run row via RetentionRunPort is the trail (zero AuditAction literals).
        inv.put("POST /internal/users/{userId}/erasure-requests", Set.of());
        inv.put("POST /internal/users/{userId}/erasure-requests/{runId}/confirm", Set.of());
        return inv;
    }

    @Autowired private RequestMappingHandlerMapping handlerMapping;
    @Autowired private EntityManagerFactory entityManagerFactory;

    private UUID docId;
    private UUID folderId;

    @BeforeEach
    void setUp() {
        seedSecureAclFixture();
        seedDocumentFixture();
    }

    @Test
    @DisplayName("COV-011 S1a: every real write mapping has an inventory row (no silent escape)")
    void whenEndpointExists_thenInventoryNamesIt() {
        Set<String> real = realWriteEndpoints();
        Set<String> missing = new LinkedHashSet<>(real);
        missing.removeAll(INVENTORY.keySet());
        assertThat(missing).as("write endpoints without an inventory row").isEmpty();
        Set<String> stale = new LinkedHashSet<>(INVENTORY.keySet());
        stale.removeAll(real);
        stale.remove("GET /internal/documents/{id}/content");
        assertThat(stale).as("inventory rows with no real endpoint").isEmpty();
    }

    @Test
    @DisplayName("COV-011 S1b: every inventoried action literal exists in the enum and is called in production")
    void whenActionInventoried_thenEnumAndCallExist() throws IOException {
        String production = readProductionJava(repoRoot().resolve("backend"));
        Set<String> enumNames = enumNames();
        List<String> problems = new ArrayList<>();
        for (Map.Entry<String, Set<String>> row : INVENTORY.entrySet()) {
            for (String literal : row.getValue()) {
                if (!enumNames.contains(literal)) {
                    problems.add(row.getKey() + " literal " + literal + " missing from AuditAction (design decision: stop and report)");
                } else if (!production.contains("AuditAction." + literal)) {
                    problems.add(row.getKey() + " literal " + literal + " has no production call site");
                }
            }
        }
        assertThat(problems).isEmpty();
    }

    @Test
    @DisplayName("COV-011 S1c: every enum literal is inventoried (no dead literal)")
    void whenLiteralExists_thenInventoried() {
        Set<String> inventoried = new LinkedHashSet<>();
        INVENTORY.values().forEach(inventoried::addAll);
        Set<String> orphan = new LinkedHashSet<>(enumNames());
        orphan.removeAll(inventoried);
        orphan.removeAll(Set.of("COMPANY_USER_ROLE_GRANTED", "COMPANY_USER_ROLE_REVOKED"));
        assertThat(orphan).as("enum literals with no inventory row (role literals are sub-operations of PUT /internal/company-users/{id})").isEmpty();
    }

    @Test
    @DisplayName("COV-011 S2b: fixture escape -- planted write mapping without row is named")
    void whenOrphanMappingExists_thenSweepNamesIt() throws IOException {
        Path probe = repoRoot().resolve("backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/audit/OrphanProbeController.java");
        Files.writeString(probe, probeSource());
        try {
            Set<String> orphans = new LinkedHashSet<>(parseControllerFile(probe));
            orphans.removeAll(INVENTORY.keySet());
            assertThat(orphans).containsExactly("POST /internal/sweep-probe/escape");
        } finally {
            Files.deleteIfExists(probe);
        }
    }

    @Test
    void metadataHappyPaths() throws Exception {
        long before = totalEvents();
        String token = admin();
        MvcResult created = mockMvc.perform(post("/internal/types").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content(typeCreateJson()))
                .andExpect(status().isCreated()).andReturn();
        UUID typeId = extractId(created);
        assertNewLines(before, "DOCUMENT_TYPE_CREATED", typeId);
        before = totalEvents();
        mockMvc.perform(put("/internal/types/" + typeId).header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content(json("name", "Contrato Sweep 2")))
                .andExpect(status().isOk());
        assertNewLines(before, "DOCUMENT_TYPE_UPDATED", typeId);
        before = totalEvents();
        mockMvc.perform(post("/internal/types/" + typeId + "/fields").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content(fieldJson()))
                .andExpect(status().isCreated());
        assertNewLines(before, "FIELD_ADDED", typeId);
        before = totalEvents();
        mockMvc.perform(put("/internal/types/" + typeId + "/fields/DATA_SWEEP").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content(fieldJson()))
                .andExpect(status().isOk());
        assertNewLines(before, "FIELD_UPDATED", typeId);
        before = totalEvents();
        mockMvc.perform(patch("/internal/types/" + typeId + "/status").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content(json("status", "BLOCKED")))
                .andExpect(status().isOk());
        assertNewLines(before, "DOCUMENT_TYPE_UPDATED", typeId);
        before = totalEvents();
        mockMvc.perform(put("/internal/types/" + typeId + "/parent").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content(emptyParentJson()))
                .andExpect(status().isOk());
        assertNewLines(before, "DOCUMENT_TYPE_UPDATED", typeId);
        before = totalEvents();
        mockMvc.perform(delete("/internal/types/" + typeId + "/fields/DATA_SWEEP").header("Authorization", token))
                .andExpect(status().isNoContent());
        assertNewLines(before, "FIELD_REMOVED", typeId);
        before = totalEvents();
        mockMvc.perform(delete("/internal/types/" + typeId).header("Authorization", token))
                .andExpect(status().isNoContent());
        assertNewLines(before, "DOCUMENT_TYPE_DELETED", typeId);
    }

    @Test
    void identityUserHappyPaths() throws Exception {
        long before = totalEvents();
        String platform = bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "PLATFORM_ADMIN");
        MvcResult created = mockMvc.perform(post("/internal/users").header("Authorization", platform)
                        .contentType(MediaType.APPLICATION_JSON).content(userJson()))
                .andExpect(status().isCreated()).andReturn();
        UUID globalUser = extractId(created);
        assertNewLines(before, "USER_CREATED", globalUser);
        before = totalEvents();
        mockMvc.perform(put("/internal/users/" + globalUser).header("Authorization", platform)
                        .contentType(MediaType.APPLICATION_JSON).content(userUpdateJson()))
                .andExpect(status().isOk());
        assertNewLines(before, "USER_UPDATED", globalUser);
        before = totalEvents();
        mockMvc.perform(post("/internal/users/" + globalUser + "/block-global").header("Authorization", platform)
                        .contentType(MediaType.APPLICATION_JSON).content(json("reason", "sweep")))
                .andExpect(status().isNoContent());
        assertNewLines(before, "USER_UPDATED", globalUser);
        before = totalEvents();
        mockMvc.perform(post("/internal/users/" + globalUser + "/unblock-global").header("Authorization", platform))
                .andExpect(status().isNoContent());
        assertNewLines(before, "USER_UPDATED", globalUser);
    }

    @Test
    void loginLogoutWriteZeroEvents() throws Exception {
        jdbcTemplate.update("UPDATE app_user SET password_hash = ? WHERE id = ?", hashOf("Secret123"), FIXTURE_MEMBER_USER);
        long before = totalEvents();
        mockMvc.perform(post("/internal/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginJson("Secret123")))
                .andExpect(status().isOk());
        assertThat(totalEvents()).as("login success named exception (C-20): 0 events").isEqualTo(before);
        mockMvc.perform(post("/internal/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginJson("WrongPass1")))
                .andExpect(status().isUnauthorized());
        assertThat(totalEvents()).as("login failure named exception (C-20): 0 events").isEqualTo(before);
        mockMvc.perform(post("/internal/auth/logout").header("Authorization", member()))
                .andExpect(status().isNoContent());
        assertThat(totalEvents()).as("logout named exception: 0 events").isEqualTo(before);
    }

    @Test
    void checkInWritesTwoLines() throws Exception {
        MvcResult out = mockMvc.perform(post("/internal/documents/" + docId + "/check-out")
                        .header("Authorization", member()).contentType(MediaType.APPLICATION_JSON)
                        .content(json("comment", "sweep checkout")))
                .andExpect(status().isOk()).andReturn();
        UUID token = UUID.fromString(extract(out, "lockToken"));
        long before = totalEvents();
        mockMvc.perform(multipart("/internal/documents/" + docId + "/check-in")
                        .file(new MockMultipartFile("file", "v2.pdf", "application/pdf", pdf()))
                        .param("lockToken", token.toString()).param("comment", "sweep check-in comment long enough")
                        .header("Authorization", member()))
                .andExpect(status().isCreated());
        assertThat(totalEvents() - before).isEqualTo(2);
        assertThat(countActionSince(before, "DOCUMENT_CHECKED_IN")).isEqualTo(1);
        assertThat(countActionSince(before, "VERSION_CREATED")).isEqualTo(1);
    }

    @Test
    void zeroPersistAndRenewalDeclared() throws Exception {
        long before = totalEvents();
        mockMvc.perform(post("/internal/folders/" + folderId + "/move").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON).content(json("destinationParentId", FIXTURE_ROOT.toString())))
                .andExpect(status().isOk());
        assertThat(totalEvents()).as("move to current parent persists nothing: 0 rows").isEqualTo(before);
        mockMvc.perform(post("/internal/documents/" + docId + "/check-out").header("Authorization", member())
                        .contentType(MediaType.APPLICATION_JSON).content(json("comment", "sweep first")))
                .andExpect(status().isOk());
        before = totalEvents();
        mockMvc.perform(post("/internal/documents/" + docId + "/check-out").header("Authorization", member())
                        .contentType(MediaType.APPLICATION_JSON).content(json("comment", "sweep renew")))
                .andExpect(status().isOk());
        assertNewLines(before, "DOCUMENT_CHECKED_OUT", docId);
    }

    @Test
    void sampledWriteCostIsConstant() throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        mockMvc.perform(post("/internal/folders").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON).content(json("name", "Sweep Cost Folder")))
                .andExpect(status().isCreated());
        long auditStatements = 0;
        for (String query : statistics.getQueries()) {
            if (query != null && query.toLowerCase(Locale.ROOT).contains("audit_event")) {
                auditStatements++;
            }
        }
        assertThat(auditStatements).as("audit statements of one sampled write").isLessThanOrEqualTo(1);
        assertThat(totalEvents()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void organizationHappyPaths() throws Exception {
        long before = totalEvents();
        MvcResult created = mockMvc.perform(post("/internal/groups").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON).content(groupJson()))
                .andExpect(status().isCreated()).andReturn();
        UUID groupId = extractId(created);
        assertNewLines(before, "GROUP_CREATED", groupId);
        before = totalEvents();
        mockMvc.perform(put("/internal/groups/" + groupId).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON).content(json("name", "Financeiro Novo")))
                .andExpect(status().isOk());
        assertNewLines(before, "GROUP_UPDATED", groupId);
        before = totalEvents();
        mockMvc.perform(post("/internal/groups/" + groupId + "/members").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("companyUserId", FIXTURE_MEMBER_MEMBERSHIP.toString())))
                .andExpect(status().isCreated());
        assertNewLines(before, "GROUP_MEMBER_ADDED", groupId);
        before = totalEvents();
        mockMvc.perform(delete("/internal/groups/" + groupId + "/members/" + FIXTURE_MEMBER_MEMBERSHIP)
                        .header("Authorization", admin()))
                .andExpect(status().isNoContent());
        assertNewLines(before, "GROUP_MEMBER_REMOVED", groupId);
        before = totalEvents();
        mockMvc.perform(patch("/internal/groups/" + groupId + "/status").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON).content(json("status", "BLOCKED")))
                .andExpect(status().isOk());
        assertNewLines(before, "GROUP_UPDATED", groupId);
        before = totalEvents();
        mockMvc.perform(delete("/internal/groups/" + groupId).header("Authorization", admin()))
                .andExpect(status().isNoContent());
        assertNewLines(before, "GROUP_DELETED", groupId);
    }

    @Test
    void registrationHappyPath() throws Exception {
        long before = totalEvents();
        MvcResult created = mockMvc.perform(post("/internal/registrations")
                        .contentType(MediaType.APPLICATION_JSON).content(registrationJson()))
                .andExpect(status().isCreated()).andReturn();
        UUID companyId = UUID.fromString(extract(created, "companyId"));
        assertThat(totalEvents() - before).isEqualTo(1);
        assertNewLines(before, "COMPANY_REGISTERED", companyId);
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT actor_user_id FROM audit_event WHERE action = 'COMPANY_REGISTERED' AND resource_id = ?",
                companyId);
        assertThat(row.get("actor_user_id")).isNull();
    }

    private void seedDocumentFixture() {
        folderId = FIXTURE_FOLDER;
        docId = FIXTURE_DRAFT;
        grantDirect(FIXTURE_COMPANY, br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType.DOCUMENT,
                docId, FIXTURE_MEMBER_MEMBERSHIP,
                br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel.WRITE);
        grantDirect(FIXTURE_COMPANY, br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType.FOLDER,
                folderId, FIXTURE_ADMIN_MEMBERSHIP,
                br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel.MANAGE);
        UUID baseVersion = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO document_versions (id, document_id, version_number, content_hash, "
                        + "size_bytes, mime_type, storage_key) VALUES (?, ?, 1, ?, 24, 'application/pdf', ?)",
                baseVersion, docId, "0".repeat(64), "it/sweep/" + baseVersion);
        jdbcTemplate.update("UPDATE documents SET current_version_id = ? WHERE id = ?", baseVersion, docId);
        grantDirect(FIXTURE_COMPANY, br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType.FOLDER,
                folderId, FIXTURE_MEMBER_MEMBERSHIP,
                br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel.WRITE);
        grantDirect(FIXTURE_COMPANY, br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType.FOLDER,
                FIXTURE_ROOT, FIXTURE_MEMBER_MEMBERSHIP,
                br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel.WRITE);
    }

    private String admin() {
        return bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN");
    }

    private String member() {
        return bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_MEMBER");
    }

    private String hashOf(String raw) {
        return new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(raw);
    }

    private byte[] pdf() {
        return "%PDF-1.4 sweep body".getBytes(StandardCharsets.UTF_8);
    }

    private String json(String key, String value) {
        return "{" + quoted(key) + ":" + quoted(value) + "}";
    }

    private String quoted(String value) {
        return String.valueOf((char) 34) + value + String.valueOf((char) 34);
    }

    private String fieldJson() {
        return "{"
                + quoted("key") + ":" + quoted("DATA_SWEEP") + ","
                + quoted("label") + ":" + quoted("Data") + ","
                + quoted("fieldType") + ":" + quoted("DATE") + ","
                + quoted("required") + ":false,"
                + quoted("multi") + ":false,"
                + quoted("searchable") + ":true,"
                + quoted("ordinal") + ":1,"
                + quoted("valueRules") + ":{}"
                + "}";
    }

    private String emptyParentJson() {
        return "{" + quoted("parentTypeId") + ":null}";
    }

    private String typeCreateJson() {
        String field = "{" + quoted("key") + ":" + quoted("departamento") + ","
                + quoted("label") + ":" + quoted("Departamento") + ","
                + quoted("type") + ":" + quoted("TEXT") + ","
                + quoted("options") + ":[]}";
        return "{" + quoted("code") + ":" + quoted("qa_schema_type") + ","
                + quoted("name") + ":" + quoted("QA Schema Type") + ","
                + quoted("description") + ":" + quoted("Contract IT") + ","
                + quoted("schema") + ":{" + quoted("fields") + ":[" + field + "]}}";
    }

    private String userJson() {
        return "{" + quoted("name") + ":" + quoted("Sweep User") + ","
                + quoted("email") + ":" + quoted("sweep-user@example.invalid") + ","
                + quoted("username") + ":" + quoted("sweepuser") + ","
                + quoted("password") + ":" + quoted("Secret123") + "}";
    }

    private String userUpdateJson() {
        return "{" + quoted("name") + ":" + quoted("Sweep User 2") + ","
                + quoted("username") + ":" + quoted("sweepuser") + "}";
    }

    private String loginJson(String password) {
        return "{" + quoted("email") + ":" + quoted("acl-fixture-member@example.invalid") + ","
                + quoted("password") + ":" + quoted(password) + ","
                + quoted("companyId") + ":" + quoted(FIXTURE_COMPANY.toString()) + "}";
    }

    private String groupJson() {
        return "{" + quoted("name") + ":" + quoted("Financeiro Sweep") + ","
                + quoted("description") + ":" + quoted("Sweep") + ","
                + quoted("code") + ":" + quoted("sweep-fin") + "}";
    }

    private String registrationJson() {
        return "{" + quoted("company") + ":{"
                + quoted("legalName") + ":" + quoted("Sweep Corp Ltda") + ","
                + quoted("tradeName") + ":" + quoted("Sweep Corp") + ","
                + quoted("document") + ":" + quoted("52998224725") + ","
                + quoted("type") + ":" + quoted("LEGAL_ENTITY") + ","
                + quoted("mainEmail") + ":" + quoted("sweep-corp@example.invalid") + "},"
                + quoted("admin") + ":{"
                + quoted("name") + ":" + quoted("Root Admin") + ","
                + quoted("email") + ":" + quoted("sweep-root@example.invalid") + ","
                + quoted("password") + ":" + quoted("Secret123") + "}}";
    }

    private long totalEvents() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM audit_event", Long.class);
    }

    private long countActionSince(long mark, String action) {
        long delta = totalEvents() - mark;
        List<String> newest = jdbcTemplate.queryForList(
                "SELECT action FROM audit_event ORDER BY occurred_at DESC, ctid DESC LIMIT ?",
                String.class, (int) delta);
        return newest.stream().filter(action::equals).count();
    }

    private void assertNewLines(long before, String action, UUID resourceId) {
        long after = totalEvents();
        assertThat(after - before).as("exactly the inventoried lines for " + action).isEqualTo(1);
        Integer matches = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_event WHERE action = ? AND resource_id = ?",
                Integer.class, action, resourceId);
        assertThat(matches).as(action + " for resource " + resourceId).isGreaterThanOrEqualTo(1);
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT actor_user_id, actor_company_user_id, client_ip::text AS ip, action, resource_type "
                        + "FROM audit_event WHERE action = ? AND resource_id = ? ORDER BY occurred_at DESC, ctid DESC LIMIT 1",
                action, resourceId);
        assertThat(row.get("action")).isEqualTo(action);
        assertThat(row.get("resource_type")).isNotNull();
        assertThat(row.get("ip")).as(action + " must carry the client IP").isNotNull();
        if (!"COMPANY_REGISTERED".equals(action)) {
            assertThat(row.get("actor_user_id")).as(action + " must carry the actor").isNotNull();
            assertThat(row.get("actor_company_user_id")).as(action + " must carry the membership").isNotNull();
        }
    }

    private UUID extractId(MvcResult result) throws Exception {
        return UUID.fromString(extract(result, "id"));
    }

    private String extract(MvcResult result, String field) throws Exception {
        com.fasterxml.jackson.databind.JsonNode root =
                new com.fasterxml.jackson.databind.ObjectMapper().readTree(result.getResponse().getContentAsString());
        com.fasterxml.jackson.databind.JsonNode node = root.get(field);
        assertThat(node).as(field + " in body").isNotNull();
        return node.asText();
    }

    private Set<String> enumNames() {
        Set<String> names = new LinkedHashSet<>();
        for (AuditAction action : AuditAction.values()) {
            names.add(action.name());
        }
        return names;
    }

    private Set<String> realWriteEndpoints() {
        Set<String> endpoints = new LinkedHashSet<>();
        handlerMapping.getHandlerMethods().keySet().forEach(info -> {
            for (Object m : info.getMethodsCondition().getMethods()) {
                String method = String.valueOf(m);
                if (!WRITE_VERBS.matcher(method).matches()) {
                    continue;
                }
                for (String path : info.getPathPatternsCondition().getPatternValues()) {
                    endpoints.add(method + " " + path);
                }
            }
        });
        return endpoints;
    }

    private String probeSource() {
        String nl = System.lineSeparator();
        return "package br.com.fusionlf.ecm.bootstrap.it.audit;" + nl
                + "import org.springframework.web.bind.annotation.PostMapping;" + nl
                + "import org.springframework.web.bind.annotation.RequestMapping;" + nl
                + "import org.springframework.web.bind.annotation.RestController;" + nl
                + "@RestController @RequestMapping(" + quoted("/internal/sweep-probe") + ") class OrphanProbeController {"
                + " @PostMapping(" + quoted("/escape") + ") void escape() {} }" + nl;
    }

    private String quotedPrefix(String text) {
        int at = text.indexOf("@RequestMapping");
        if (at < 0) {
            return "";
        }
        int q1 = text.indexOf(34, at);
        int q2 = q1 >= 0 ? text.indexOf(34, q1 + 1) : -1;
        return q1 >= 0 && q2 > q1 ? text.substring(q1 + 1, q2) : "";
    }

    private Set<String> parseControllerFile(Path file) throws IOException {
        String text = Files.readString(file);
        String prefix = quotedPrefix(text);
        Set<String> endpoints = new LinkedHashSet<>();
        Matcher mappings = Pattern.compile("@(Get|Post|Put|Patch|Delete)Mapping").matcher(text);
        while (mappings.find()) {
            String verb = mappings.group(1).toUpperCase(Locale.ROOT);
            int open = text.indexOf('(', mappings.end());
            int close = text.indexOf(')', open);
            String arg = open >= 0 && close > open ? text.substring(open, close) : "";
            int q1 = arg.indexOf(34);
            int q2 = q1 >= 0 ? arg.indexOf(34, q1 + 1) : -1;
            String suffix = q1 >= 0 && q2 > q1 ? arg.substring(q1 + 1, q2) : "";
            endpoints.add(verb + " " + prefix + suffix);
        }
        return endpoints;
    }

    private String readProductionJava(Path backend) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (Stream<Path> files = Files.walk(backend)) {
            for (Path path : files.filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> !p.toString().contains("/target/"))
                    .filter(p -> !p.toString().contains("/src/test/"))
                    .toList()) {
                sb.append(Files.readString(path)).append(System.lineSeparator());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return sb.toString();
    }

    private static Path repoRoot() {
        Path here = Paths.get("").toAbsolutePath();
        for (Path candidate = here; candidate != null; candidate = candidate.getParent()) {
            if (Files.isRegularFile(candidate.resolve("AGENTS.md"))
                    && Files.isRegularFile(candidate.resolve("backend/pom.xml"))) {
                return candidate;
            }
        }
        throw new IllegalStateException("repository root not found from " + here);
    }
}
