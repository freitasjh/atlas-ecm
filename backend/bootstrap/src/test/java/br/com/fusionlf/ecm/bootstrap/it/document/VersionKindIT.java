package br.com.fusionlf.ecm.bootstrap.it.document;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;
import br.com.fusionlf.ecm.document.api.domain.VersionKind;
import br.com.fusionlf.ecm.document.api.domain.VersionLabel;
import br.com.fusionlf.ecm.document.api.service.DocumentVersionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * C-06 / IT-a…IT-g: the durable contract of {@code document_versions.version_kind}.
 *
 * <p>This slice proves the database, not the application: the column exists with the exact
 * {@code VARCHAR(8) NOT NULL DEFAULT 'MINOR'} shape, no derived {@code major}/{@code minor}
 * columns were introduced, the dense identity ({@code version_number}, its UNIQUE and the
 * document FK) is untouched, and an out-of-domain value is rejected by the named CHECK.</p>
 *
 * <p>IT-b…IT-f add the service-level bump, restore and density proofs; IT-g adds the HTTP
 * contract, including the 400-without-write rule for an invalid {@code versionKind}.</p>
 */
class VersionKindIT extends AbstractIT {

    private static final String CHECK_NAME = "chk_document_versions_version_kind";
    private static final String UNIQUE_NAME = "uq_document_versions_doc_number";

    @Autowired
    private DocumentVersionService versionService;

    private UUID actorUserId;
    private UUID actorMembership;

    @BeforeEach
    void seedFixtureAndTenant() {
        seedSecureAclFixture();
        // A real but per-test actor keeps the upload rate bucket isolated without colliding with
        // the fixture's READ grant; document_versions.created_by still resolves to app_user and
        // the direct WRITE grant exercises the real ACL guard.
        actorUserId = UUID.randomUUID();
        actorMembership = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                actorUserId, "version-kind-" + actorUserId + "@example.invalid", "Version Kind Actor");
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                        + "VALUES (?, ?, ?, 'ACTIVE')", actorMembership, FIXTURE_COMPANY, actorUserId);
        grantDirect(FIXTURE_COMPANY, ResourceType.DOCUMENT, FIXTURE_DRAFT, actorMembership,
                PermissionLevel.WRITE);
        CompanyContext.set(FIXTURE_COMPANY, actorUserId, actorMembership, List.of("COMPANY_MEMBER"));
    }

    @AfterEach
    void clearTenant() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("IT-a: whenVersionKindColumnMigrated_thenDefaultMinorAndCheckEnforced")
    void whenVersionKindColumnMigrated_thenDefaultMinorAndCheckEnforced() {
        assertColumnCatalog();
        assertConstraintsCatalog();

        UUID versionId = insertVersionWithoutKind();
        assertThat(kindOf(versionId))
                .as("a linha criada sem kind herda o DEFAULT da migration")
                .isEqualTo("MINOR");

        jdbcTemplate.update("UPDATE document_versions SET version_kind = 'MAJOR' WHERE id = ?", versionId);
        assertThat(kindOf(versionId))
                .as("MAJOR pertence ao dominio da CHECK")
                .isEqualTo("MAJOR");

        assertThatThrownBy(() ->
                jdbcTemplate.update("UPDATE document_versions SET version_kind = 'PATCH' WHERE id = ?", versionId))
                .as("PATCH nao pertence ao dominio da CHECK e nao pode ser persistido")
                .hasMessageContaining(CHECK_NAME);
        assertThat(kindOf(versionId))
                .as("a tentativa rejeitada nao altera a linha")
                .isEqualTo("MAJOR");
    }

    @Test
    @DisplayName("IT-b: five MINOR versions derive labels 1.0..1.4 with dense numbers 1..5")
    void whenFiveMinorVersions_thenLabelsAreDerivedFromPersistedKinds() throws Exception {
        createFirstVersionWithoutKind();
        for (int i = 0; i < 3; i++) {
            versionService.createMetadataOnlyVersion(FIXTURE_DRAFT, "{}");
        }
        versionService.createMetadataOnlyVersion(FIXTURE_DRAFT, "{}", VersionKind.MINOR);

        List<VersionKind> kinds = persistedKinds();
        List<Integer> numbers = persistedNumbers();

        assertThat(kinds)
                .as("quatro criacoes com default e a quinta com MINOR explicito")
                .containsExactly(VersionKind.MINOR, VersionKind.MINOR, VersionKind.MINOR,
                        VersionKind.MINOR, VersionKind.MINOR);
        assertThat(numbers).containsExactly(1, 2, 3, 4, 5);
        assertThat(VersionLabel.of(kinds.subList(0, 1))).isEqualTo("1.0");
        assertThat(VersionLabel.of(kinds.subList(0, 2))).isEqualTo("1.1");
        assertThat(VersionLabel.of(kinds.subList(0, 3))).isEqualTo("1.2");
        assertThat(VersionLabel.of(kinds.subList(0, 4))).isEqualTo("1.3");
        assertThat(VersionLabel.of(kinds)).isEqualTo("1.4");
    }

    @Test
    @DisplayName("IT-c: MAJOR after 1.3 derives 2.0 without changing dense numbers")
    void whenMajorAfterMinorHistory_thenLabelIsTwoZero() throws Exception {
        createFirstVersionWithoutKind();
        for (int i = 0; i < 3; i++) {
            versionService.createMetadataOnlyVersion(FIXTURE_DRAFT, "{}");
        }
        versionService.createMetadataOnlyVersion(FIXTURE_DRAFT, "{}", VersionKind.MAJOR);

        List<VersionKind> kinds = persistedKinds();
        assertThat(kinds).containsExactly(VersionKind.MINOR, VersionKind.MINOR, VersionKind.MINOR,
                VersionKind.MINOR, VersionKind.MAJOR);
        assertThat(persistedNumbers()).containsExactly(1, 2, 3, 4, 5);
        assertThat(VersionLabel.of(kinds.subList(0, 4))).isEqualTo("1.3");
        assertThat(VersionLabel.of(kinds)).isEqualTo("2.0");
        Integer majorRows = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM document_versions
                 WHERE document_id = ? AND version_number = 5 AND version_kind = 'MAJOR'
                """, Integer.class, FIXTURE_DRAFT);
        assertThat(majorRows).as("apenas a quinta linha recebe o kind MAJOR").isOne();
    }

    @Test
    @DisplayName("IT-d: restore(v, MAJOR) creates v5 MAJOR with label 2.0 and leaves v1 byte-identical")
    void whenRestoreMajor_thenNewMajorVersionAndSourceIsUntouched() throws Exception {
        createFirstVersionWithoutKind();
        for (int i = 0; i < 3; i++) {
            versionService.createMetadataOnlyVersion(FIXTURE_DRAFT, "{}");
        }
        VersionPayload sourceBefore = payloadOf(1);

        DocumentVersion restored = versionService.restore(FIXTURE_DRAFT, 1, VersionKind.MAJOR);

        assertThat(restored.getVersionNumber()).isEqualTo(5);
        assertThat(restored.getVersionKind()).isEqualTo(VersionKind.MAJOR);
        assertThat(payloadOf(1))
                .as("a versao de origem nunca e reescrita pelo restore")
                .isEqualTo(sourceBefore);
        assertThat(kindOfNumber(1)).isEqualTo("MINOR");
        assertThat(payloadOf(5))
                .as("a linha nova copia o conteudo e o metadata da origem")
                .isEqualTo(sourceBefore);
        assertThat(kindOfNumber(5)).isEqualTo("MAJOR");
        assertThat(persistedNumbers()).containsExactly(1, 2, 3, 4, 5);

        List<VersionKind> kinds = persistedKinds();
        assertThat(kinds).containsExactly(VersionKind.MINOR, VersionKind.MINOR, VersionKind.MINOR,
                VersionKind.MINOR, VersionKind.MAJOR);
        assertThat(VersionLabel.of(kinds.subList(0, 4))).isEqualTo("1.3");
        assertThat(VersionLabel.of(kinds)).isEqualTo("2.0");
    }

    @Test
    @DisplayName("IT-e: default upload, metadata-only and restore persist MINOR; default restore after MAJOR derives 2.1")
    void whenDefaultPaths_thenAllPersistMinorAndRestoreAfterMajorDerivesTwoOne() throws Exception {
        createFirstVersionWithoutKind(); // upload sem kind: v1
        versionService.createMetadataOnlyVersion(FIXTURE_DRAFT, "{}"); // metadata-only sem kind: v2
        versionService.createMetadataOnlyVersion(FIXTURE_DRAFT, "{}"); // v3
        versionService.createMetadataOnlyVersion(FIXTURE_DRAFT, "{}"); // v4
        versionService.restore(FIXTURE_DRAFT, 1, VersionKind.MAJOR); // v5

        DocumentVersion restored = versionService.restore(FIXTURE_DRAFT, 1); // restore sem kind: v6

        assertThat(restored.getVersionNumber()).isEqualTo(6);
        assertThat(restored.getVersionKind()).isEqualTo(VersionKind.MINOR);
        assertThat(persistedNumbers()).containsExactly(1, 2, 3, 4, 5, 6);
        List<VersionKind> kinds = persistedKinds();
        assertThat(kinds).containsExactly(VersionKind.MINOR, VersionKind.MINOR, VersionKind.MINOR,
                VersionKind.MINOR, VersionKind.MAJOR, VersionKind.MINOR);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM document_versions
                 WHERE document_id = ? AND version_number IN (1, 2, 6) AND version_kind = 'MINOR'
                """, Integer.class, FIXTURE_DRAFT))
                .as("os tres caminhos com default gravam MINOR: upload, metadata-only e restore")
                .isEqualTo(3);
        assertThat(VersionLabel.of(kinds.subList(0, 5))).isEqualTo("2.0");
        assertThat(VersionLabel.of(kinds)).isEqualTo("2.1");
    }

    @Test
    @DisplayName("IT-f: restores stay dense 1..N with UNIQUE/catalog intact and 43 migrations")
    void whenRestoreRepeated_thenDenseIdentityAndCatalogPinsHold() throws Exception {
        createFirstVersionWithoutKind();
        versionService.createMetadataOnlyVersion(FIXTURE_DRAFT, "{}");
        versionService.restore(FIXTURE_DRAFT, 1, VersionKind.MAJOR);
        versionService.restore(FIXTURE_DRAFT, 2);
        versionService.restore(FIXTURE_DRAFT, 1, VersionKind.MINOR);

        assertThat(persistedNumbers()).containsExactly(1, 2, 3, 4, 5);
        assertThat(persistedKinds()).containsExactly(VersionKind.MINOR, VersionKind.MINOR,
                VersionKind.MAJOR, VersionKind.MINOR, VersionKind.MINOR);
        assertColumnCatalog();
        assertConstraintsCatalog();

        Integer appliedMigrations = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = TRUE", Integer.class);
        assertThat(appliedMigrations).as("pino atual de migrations (C-11/ADR-001 adiciona a 43ª, V20261218001)").isEqualTo(43);
        Integer versionKindMigration = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM flyway_schema_history
                 WHERE version = '20261123001' AND success = TRUE
                """, Integer.class);
        assertThat(versionKindMigration).isOne();
        Integer auditMigration = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM flyway_schema_history
                 WHERE version = '20261217001' AND success = TRUE
                """, Integer.class);
        assertThat(auditMigration)
                .as("C-10 terminal migration V20261217001 (audit_event) must be applied")
                .isOne();

        assertThatThrownBy(() -> insertVersionWithoutKind(3))
                .as("UM novo restore nao pode furar a UNIQUE(document_id, version_number)")
                .hasMessageContaining(UNIQUE_NAME);
        assertThat(persistedNumbers()).containsExactly(1, 2, 3, 4, 5);
    }

    @Test
    @DisplayName("IT-g: invalid versionKind on both create branches and restore -> 400 without write")
    void whenInvalidHttpVersionKind_then400AndVersionCountUnchanged() throws Exception {
        createFirstVersionWithoutKind();
        int before = versionCount();
        CompanyContext.clear();
        String bearer = actorBearer();

        for (String invalid : List.of("major", "PATCH", "")) {
            assertBadRequest(mockMvc.perform(multipart("/internal/documents/" + FIXTURE_DRAFT + "/versions")
                    .header("Authorization", bearer)
                    .param("metadataJson", "{}")
                    .param("versionKind", invalid)), before, "metadata-only " + invalid);
            assertBadRequest(mockMvc.perform(multipart("/internal/documents/" + FIXTURE_DRAFT + "/versions")
                    .header("Authorization", bearer)
                    .file(new MockMultipartFile("file", "invalid.pdf", "application/pdf", pdfBytes()))
                    .param("metadataJson", "{}")
                    .param("versionKind", invalid)), before, "file " + invalid);
            assertBadRequest(mockMvc.perform(post("/internal/documents/" + FIXTURE_DRAFT
                    + "/versions/1/restore")
                    .header("Authorization", bearer)
                    .param("versionKind", invalid)), before, "restore " + invalid);
        }

        assertThat(persistedNumbers()).as("nenhum dos 9 pedidos invalidos gravou versao").containsExactly(1);
    }

    @Test
    @DisplayName("IT-g: explicit MAJOR applies to create/restore; omitted parameter stays MINOR")
    void whenHttpVersionKindExplicitOrOmitted_thenResponseAndPersistenceAgree() throws Exception {
        createFirstVersionWithoutKind();
        CompanyContext.clear();
        String bearer = actorBearer();

        mockMvc.perform(multipart("/internal/documents/" + FIXTURE_DRAFT + "/versions")
                        .header("Authorization", bearer)
                        .param("metadataJson", "{}")
                        .param("versionKind", "MAJOR"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location",
                        "/internal/documents/" + FIXTURE_DRAFT + "/versions/2"))
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.versionKind").value("MAJOR"));

        mockMvc.perform(multipart("/internal/documents/" + FIXTURE_DRAFT + "/versions")
                        .header("Authorization", bearer)
                        .file(new MockMultipartFile("file", "major.pdf", "application/pdf", pdfBytes()))
                        .param("metadataJson", "{}")
                        .param("versionKind", "MAJOR"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location",
                        "/internal/documents/" + FIXTURE_DRAFT + "/versions/3"))
                .andExpect(jsonPath("$.version").value(3))
                .andExpect(jsonPath("$.versionKind").value("MAJOR"));

        mockMvc.perform(post("/internal/documents/" + FIXTURE_DRAFT + "/versions/1/restore")
                        .header("Authorization", bearer)
                        .param("versionKind", "MAJOR"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location",
                        "/internal/documents/" + FIXTURE_DRAFT + "/versions/4"))
                .andExpect(jsonPath("$.version").value(4))
                .andExpect(jsonPath("$.versionKind").value("MAJOR"));

        mockMvc.perform(multipart("/internal/documents/" + FIXTURE_DRAFT + "/versions")
                        .header("Authorization", bearer)
                        .param("metadataJson", "{}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location",
                        "/internal/documents/" + FIXTURE_DRAFT + "/versions/5"))
                .andExpect(jsonPath("$.version").value(5))
                .andExpect(jsonPath("$.versionKind").value("MINOR"));

        assertThat(persistedNumbers()).containsExactly(1, 2, 3, 4, 5);
        assertThat(persistedKinds()).containsExactly(VersionKind.MINOR, VersionKind.MAJOR,
                VersionKind.MAJOR, VersionKind.MAJOR, VersionKind.MINOR);
    }

    private void createFirstVersionWithoutKind() throws Exception {
        versionService.createVersion(FIXTURE_DRAFT,
                new ByteArrayInputStream(pdfBytes()), "v1.pdf", "application/pdf", "{}");
    }

    private String actorBearer() {
        return bearerForCompany(actorUserId, FIXTURE_COMPANY, actorMembership, "COMPANY_ADMIN");
    }

    private int versionCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM document_versions WHERE document_id = ?", Integer.class, FIXTURE_DRAFT);
        return count == null ? 0 : count;
    }

    private void assertBadRequest(ResultActions result, int expectedCount, String scenario) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").doesNotExist())
                .andExpect(jsonPath("$.content").doesNotExist())
                .andExpect(jsonPath("$.total").doesNotExist());
        assertThat(versionCount()).as("nenhuma escrita apos 400 em " + scenario).isEqualTo(expectedCount);
    }

    private byte[] pdfBytes() {
        return new byte[]{'%', 'P', 'D', 'F', '-', '1', '.', '4', '\n', 'a', 'b', 'c', 'd'};
    }

    private List<VersionKind> persistedKinds() {
        return jdbcTemplate.query("""
                SELECT version_kind FROM document_versions
                 WHERE document_id = ? ORDER BY version_number ASC
                """, (rs, rowNum) -> VersionKind.valueOf(rs.getString("version_kind")), FIXTURE_DRAFT);
    }

    private List<Integer> persistedNumbers() {
        return jdbcTemplate.query("""
                SELECT version_number FROM document_versions
                 WHERE document_id = ? ORDER BY version_number ASC
                """, (rs, rowNum) -> rs.getInt("version_number"), FIXTURE_DRAFT);
    }

    private String kindOfNumber(int versionNumber) {
        return jdbcTemplate.queryForObject("""
                SELECT version_kind FROM document_versions
                 WHERE document_id = ? AND version_number = ?
                """, String.class, FIXTURE_DRAFT, versionNumber);
    }

    private VersionPayload payloadOf(int versionNumber) {
        return jdbcTemplate.queryForObject("""
                SELECT content_hash, size_bytes, mime_type, storage_key, metadata_json::text AS metadata_json
                  FROM document_versions
                 WHERE document_id = ? AND version_number = ?
                """, (rs, rowNum) -> new VersionPayload(
                rs.getString("content_hash"),
                rs.getLong("size_bytes"),
                rs.getString("mime_type"),
                rs.getString("storage_key"),
                rs.getString("metadata_json")), FIXTURE_DRAFT, versionNumber);
    }

    private void assertColumnCatalog() {
        List<VersionKindColumn> columns = jdbcTemplate.query("""
                SELECT data_type, character_maximum_length, is_nullable, column_default
                  FROM information_schema.columns
                 WHERE table_schema = current_schema()
                   AND table_name = 'document_versions'
                   AND column_name = 'version_kind'
                """, (rs, rowNum) -> new VersionKindColumn(
                rs.getString("data_type"),
                (Integer) rs.getObject("character_maximum_length"),
                rs.getString("is_nullable"),
                rs.getString("column_default")));

        assertThat(columns)
                .as("V20261123001 must add document_versions.version_kind")
                .hasSize(1);
        VersionKindColumn column = columns.get(0);
        assertThat(column.dataType()).isEqualTo("character varying");
        assertThat(column.maximumLength()).isEqualTo(8);
        assertThat(column.isNullable()).isEqualTo("NO");
        assertThat(column.columnDefault())
                .as("the database default is the backwards-compatible MINOR")
                .contains("'MINOR'");

        Integer derivedColumns = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                 WHERE table_schema = current_schema()
                   AND table_name = 'document_versions'
                   AND column_name IN ('major', 'minor')
                """, Integer.class);
        assertThat(derivedColumns)
                .as("the MAJOR.MINOR label is derived, never persisted as major/minor columns")
                .isZero();

        Integer denseIdentity = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                 WHERE table_schema = current_schema()
                   AND table_name = 'document_versions'
                   AND column_name = 'version_number'
                   AND is_nullable = 'NO'
                """, Integer.class);
        assertThat(denseIdentity)
                .as("version_number remains the non-null identity of a version")
                .isOne();
    }

    private void assertConstraintsCatalog() {
        Integer check = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM pg_constraint
                 WHERE conrelid = 'document_versions'::regclass
                   AND contype = 'c'
                   AND conname = ?
                """, Integer.class, CHECK_NAME);
        assertThat(check)
                .as("the CHECK must be named so a rejected write can be diagnosed")
                .isOne();

        Integer unique = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM pg_constraint
                 WHERE conrelid = 'document_versions'::regclass
                   AND contype = 'u'
                   AND conname = ?
                """, Integer.class, UNIQUE_NAME);
        assertThat(unique)
                .as("UNIQUE(document_id, version_number) is the identity pin and must not change")
                .isOne();

        Integer documentForeignKeys = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM pg_constraint
                 WHERE conrelid = 'document_versions'::regclass
                   AND contype = 'f'
                   AND confrelid = 'documents'::regclass
                """, Integer.class);
        assertThat(documentForeignKeys)
                .as("the document foreign key must survive the additive migration")
                .isOne();
    }

    /** IT-a writes a raw row so the database DEFAULT is observed independently of the service. */
    private UUID insertVersionWithoutKind() {
        return insertVersionWithoutKind(1);
    }

    private UUID insertVersionWithoutKind(int versionNumber) {
        UUID versionId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO document_versions
                    (id, document_id, version_number, content_hash, size_bytes, mime_type,
                     storage_key, metadata_json)
                VALUES (?, ?, ?, ?, 32, 'application/octet-stream', ?, '{}'::jsonb)
                """, versionId, FIXTURE_DRAFT, versionNumber, "0".repeat(64),
                "it/version-kind/" + versionId);
        return versionId;
    }

    private String kindOf(UUID versionId) {
        return jdbcTemplate.queryForObject(
                "SELECT version_kind FROM document_versions WHERE id = ?", String.class, versionId);
    }

    private record VersionKindColumn(String dataType, Integer maximumLength, String isNullable,
                                     String columnDefault) {
    }

    private record VersionPayload(String contentHash, long sizeBytes, String mimeType, String storageKey,
                                  String metadataJson) {
    }
}
