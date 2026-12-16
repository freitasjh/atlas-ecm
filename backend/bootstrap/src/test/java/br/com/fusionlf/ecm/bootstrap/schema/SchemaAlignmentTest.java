package br.com.fusionlf.ecm.bootstrap.schema;

import br.com.fusionlf.ecm.accesscontrol.impl.entity.AclAuditEventEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.AclResolutionSnapshotEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.AclAuditOperationEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.NodeGrantEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.NodeGrantSeedManifestEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.ProcessedEventEntity;
import br.com.fusionlf.ecm.audit.impl.entity.AuditEventEntity;
import br.com.fusionlf.ecm.audit.impl.entity.LegalHoldEntity;
import br.com.fusionlf.ecm.audit.impl.entity.RetentionPolicyEntity;
import br.com.fusionlf.ecm.audit.impl.entity.RetentionPurgeRunEntity;
import br.com.fusionlf.ecm.company.impl.entity.CompanyEntity;
import br.com.fusionlf.ecm.document.impl.entity.ContentEntity;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.entity.DocumentLockEntity;
import br.com.fusionlf.ecm.document.impl.entity.DocumentVersionEntity;
import br.com.fusionlf.ecm.document.impl.entity.FolderEntity;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserRoleEntity;
import br.com.fusionlf.ecm.identity.impl.entity.IdentityGlobalBlockAuditEntity;
import br.com.fusionlf.ecm.identity.impl.entity.RoleEntity;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;
import br.com.fusionlf.ecm.metadata.impl.entity.DocumentTypeEntity;
import br.com.fusionlf.ecm.metadata.impl.entity.DocumentTypeSchemaHistoryEntity;
import br.com.fusionlf.ecm.metadata.impl.entity.MetadataDefinitionEntity;
import br.com.fusionlf.ecm.organization.impl.entity.GroupEntity;
import br.com.fusionlf.ecm.organization.impl.entity.GroupMemberEntity;
import br.com.fusionlf.ecm.platform.impl.entity.OutboxEventEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * TD-01 gate: fails the build when any {@code @Column(name=...)} of a JPA
 * entity has no matching column in the Flyway migrations (company +
 * identity + organization + metadata, base versions plus amends).
 *
 * <p>Static gate on purpose: runs in Surefire with zero infrastructure
 * (no Testcontainers, no database). It catches the exact drift class that
 * blocked H3 in onboarding-public B2/B4: {@code plan}, {@code created_by},
 * {@code granted_by} absent from migrations, JSONB columns without
 * {@code @JdbcTypeCode}, and missing Boot starters.
 */
class SchemaAlignmentTest {

    private static final List<Class<?>> ENTITY_CLASSES = List.of(
            CompanyEntity.class,
            UserEntity.class,
            CompanyUserEntity.class,
            IdentityGlobalBlockAuditEntity.class,
            CompanyUserRoleEntity.class,
            RoleEntity.class,
            GroupEntity.class,
            GroupMemberEntity.class,
            DocumentTypeEntity.class,
            MetadataDefinitionEntity.class,
            DocumentTypeSchemaHistoryEntity.class,
            DocumentEntity.class,
            DocumentLockEntity.class,
            DocumentVersionEntity.class,
            ContentEntity.class,
            FolderEntity.class,
            NodeGrantEntity.class,
            NodeGrantSeedManifestEntity.class,
            AclAuditOperationEntity.class,
            AclAuditEventEntity.class,
            AclResolutionSnapshotEntity.class,
            ProcessedEventEntity.class,
            OutboxEventEntity.class,
            AuditEventEntity.class,
            RetentionPolicyEntity.class,
            LegalHoldEntity.class,
            RetentionPurgeRunEntity.class
    );

    private static final Map<String, Set<String>> CRITICAL_COLUMNS = Map.ofEntries(
            Map.entry("company", Set.of("plan", "created_by", "address_json", "settings")),
            Map.entry("app_user", Set.of("created_by")),
            Map.entry("company_user", Set.of("must_change_password", "suspension_source")),
            Map.entry("identity_global_block_audit", Set.of("user_id", "company_id", "action",
                    "origin", "acted_by", "occurred_at")),
            Map.entry("company_user_role", Set.of("granted_by", "assigned_at")),
            Map.entry("organization_group", Set.of("created_by", "type")),
            Map.entry("group_member", Set.of("added_by", "added_at")),
            Map.entry("document_type", Set.of("code", "status", "created_by", "schema_version", "parent_type_id")),
            Map.entry("metadata_definition", Set.of("field_key", "field_type", "is_required", "deprecated_at")),
            Map.entry("documents", Set.of("current_version_id", "deleted_at", "created_by", "parent_folder_id",
                    "inherit_permissions")),
            Map.entry("folders", Set.of("company_id", "parent_id", "code", "name", "path", "depth",
                    "created_by", "created_at", "updated_at", "inherit_permissions", "owner_company_user_id")),
            Map.entry("document_versions", Set.of("version_number", "content_hash", "storage_key", "metadata_json", "schema_version")),
            Map.entry("document_lock", Set.of("document_id", "company_id", "holder_company_user_id",
                    "lock_token", "base_version_id", "comment", "acquired_at", "expires_at", "reason")),
            Map.entry("document_type_schema_history", Set.of("document_type_id", "schema_version", "company_id", "snapshot", "schema_hash", "created_at")),
            Map.entry("contents", Set.of("content_hash", "storage_key", "ref_count")),
            Map.entry("node_grant", Set.of("resource_type", "resource_id", "subject_user_id",
                    "subject_group_id", "subject_everyone", "level", "granted_by", "grant_origin")),
            Map.entry("node_grant_seed_manifest", Set.of("grant_id", "company_id", "resource_type",
                    "resource_id", "subject_everyone", "level", "source_migration", "state", "created_at",
                    "captured_at", "restored_at")),
            Map.entry("acl_audit_operation", Set.of("operation_id", "company_id", "actor_company_user_id",
                    "resource_type", "resource_id", "action", "outcome", "occurred_at", "correlation_id",
                    "confirm_public_exposure", "payload_hash", "error_code", "idempotency_key",
                    "request_fingerprint", "retention_until")),
            Map.entry("acl_audit_event", Set.of("event_id", "operation_id", "company_id", "event_action",
                    "subject_type", "subject_id", "previous_level", "new_level", "outcome", "occurred_at",
                    "subject_metadata", "retention_until")),
            Map.entry("acl_resolution_snapshot", Set.of("snapshot_id", "company_id", "filter_hash",
                    "grant_revision", "last_sort_key", "created_at", "refreshed_at", "expires_at")),
            Map.entry("acl_grant_revision", Set.of("company_id", "revision", "updated_at")),
            Map.entry("processed_event", Set.of("consumer", "idempotency_key", "event_id", "processed_at")),
            Map.entry("domain_event_outbox", Set.of("id", "company_id", "event_type", "aggregate_type",
                    "aggregate_id", "idempotency_key", "payload_json", "status", "attempts",
                    "next_attempt_at", "created_at", "occurred_at", "delivered_at", "last_error")),
            Map.entry("audit_event", Set.of("event_id", "company_id", "actor_user_id",
                    "actor_company_user_id", "action", "resource_type", "resource_id", "outcome",
                    "occurred_at", "correlation_id", "idempotency_key", "request_fingerprint",
                    "payload_hash", "client_ip", "details", "retention_until"))
            ,
            Map.entry("retention_policy", Set.of("policy_id", "company_id", "document_type_id",
                    "scope", "retention_interval", "enabled")),
            Map.entry("legal_hold", Set.of("hold_id", "company_id", "resource_type", "resource_id",
                    "document_type_id", "reason", "placed_by", "placed_at", "expires_at",
                    "released_at", "released_by")),
            Map.entry("retention_purge_run", Set.of("run_id", "company_id", "dry_run", "status",
                    "requested_by", "approved_by", "confirmation_hash", "counts", "started_at",
                    "finished_at"))
    );

    @Test
    @DisplayName("whenEntitiesMapped_thenEveryColumnExistsInMigrations")
    void whenEntitiesMapped_thenEveryColumnExistsInMigrations() {
        Map<String, Set<String>> migrationColumns = loadMigrationColumns();

        assertThat(migrationColumns.keySet())
                .as("migrations must create company, identity, organization, metadata, document, ACL provenance and ACL audit tables")
                .containsAll(Set.of("company", "app_user", "role", "company_user", "company_user_role",
                        "organization_group", "group_member", "document_type", "metadata_definition",
                        "documents", "document_versions", "contents", "folders", "node_grant",
                        "node_grant_seed_manifest", "acl_audit_operation", "acl_audit_event",
                        "acl_resolution_snapshot", "acl_grant_revision", "document_type_schema_history",
                        "audit_event", "retention_policy", "legal_hold", "retention_purge_run"));

        List<String> missing = new ArrayList<>();
        for (Class<?> entityClass : ENTITY_CLASSES) {
            String table = tableNameOf(entityClass);
            Set<String> migrated = migrationColumns.getOrDefault(table, Set.of());
            for (String column : entityColumnsOf(entityClass)) {
                if (!migrated.contains(column)) {
                    missing.add(entityClass.getSimpleName() + "." + column
                            + " -> table '" + table + "' has no such column in migrations");
                }
            }
        }

        assertThat(missing)
                .as("entity columns without migration counterpart (add an ALTER TABLE amend, never edit applied migrations)")
                .isEmpty();
    }

    @Test
    @DisplayName("whenDocumentLockMigrated_thenPkFksCheckUniqueAndExpiryIndexArePresent")
    void whenDocumentLockMigrated_thenPkFksCheckUniqueAndExpiryIndexArePresent() {
        Path migration = findMigration(migrationSqlFiles(), 20261216001L)
                .orElseThrow(() -> new AssertionError("C-09 migration V20261216001 is missing"));
        String sql = stripComments(readFile(migration));

        assertThat(sql)
                .as("document_lock is a new table; documents gains no lock column")
                .containsPattern("(?is)CREATE\\s+TABLE\\s+IF\\s+NOT\\s+EXISTS\\s+document_lock")
                .doesNotContainPattern("(?is)ALTER\\s+TABLE\\s+documents");
        assertThat(sql).containsPattern("(?is)document_id\\s+UUID\\s+PRIMARY\\s+KEY\\s+REFERENCES\\s+documents\\s*"
                + "\\(\\s*id\\s*\\)\\s+ON\\s+DELETE\\s+CASCADE");
        assertThat(sql).containsPattern("(?is)company_id\\s+UUID\\s+NOT\\s+NULL\\s+REFERENCES\\s+company\\s*"
                + "\\(\\s*id\\s*\\)");
        assertThat(sql).containsPattern("(?is)base_version_id\\s+UUID\\s+NOT\\s+NULL\\s+REFERENCES\\s+"
                + "document_versions\\s*\\(\\s*id\\s*\\)\\s+ON\\s+DELETE\\s+RESTRICT");
        assertThat(sql).containsPattern("(?is)FOREIGN\\s+KEY\\s*\\(\\s*company_id\\s*,\\s*"
                + "holder_company_user_id\\s*\\)\\s+REFERENCES\\s+company_user\\s*"
                + "\\(\\s*company_id\\s*,\\s*id\\s*\\)\\s+ON\\s+DELETE\\s+RESTRICT");
        assertThat(sql).containsPattern("(?is)CHECK\\s*\\(\\s*expires_at\\s*>\\s*acquired_at\\s*\\)");
        assertThat(sql).containsPattern("(?is)UNIQUE\\s*\\(\\s*lock_token\\s*\\)");
        assertThat(sql).containsPattern("(?is)CREATE\\s+INDEX\\s+IF\\s+NOT\\s+EXISTS\\s+"
                + "idx_document_lock_tenant_expiry\\s+ON\\s+document_lock\\s*"
                + "\\(\\s*company_id\\s*,\\s*expires_at\\s*\\)");
    }

    @Test
    @DisplayName("whenCriticalColumnsKnown_thenMigrationsContainThem")
    void whenCriticalColumnsKnown_thenMigrationsContainThem() {
        Map<String, Set<String>> migrationColumns = loadMigrationColumns();

        List<String> missing = new ArrayList<>();
        CRITICAL_COLUMNS.forEach((table, columns) -> {
            Set<String> migrated = migrationColumns.getOrDefault(table, Set.of());
            for (String column : columns) {
                if (!migrated.contains(column)) {
                    missing.add("table '" + table + "' missing critical column '" + column + "'");
                }
            }
        });

        assertThat(missing)
                .as("regression pins: plan / created_by / granted_by broke H3 once and must never regress")
                .isEmpty();
    }

    @Test
    @DisplayName("whenFolderInheritanceNormalized_thenOnlyDocumentOwnedDocRootWritesIt")
    void whenFolderInheritanceNormalized_thenOnlyDocumentOwnedDocRootWritesIt() {
        List<Path> migrationFiles = migrationSqlFiles();
        Path docRoot = findMigration(migrationFiles, 20260924003L)
                .orElseThrow(() -> new AssertionError("DOC-ROOT V20260924003 is missing"));
        Path aclProc = findMigration(migrationFiles, 20260924001L)
                .orElseThrow(() -> new AssertionError("ACL-PROC V20260924001 is missing"));
        Path aclAudit = findMigration(migrationFiles, 20260924002L)
                .orElseThrow(() -> new AssertionError("ACL-AUDIT V20260924002 is missing"));

        assertThat(docRoot.getParent().getFileName().toString())
                .as("DOC-ROOT must be owned exclusively by document/dbupdate")
                .isEqualTo("document");
        assertThat(aclAudit.getParent().getFileName().toString())
                .as("ACL-AUDIT must remain in access-control/dbupdate")
                .isEqualTo("access-control");
        assertThat(flywayVersion(aclProc)).isLessThan(flywayVersion(aclAudit));
        assertThat(flywayVersion(aclAudit)).isLessThan(flywayVersion(docRoot));
        assertThat(flywayVersion(docRoot))
                .as("ACL-REV is reserved immediately after DOC-ROOT for separate B2.2")
                .isLessThan(20260924004L);

        findMigration(migrationFiles, 20260924004L).ifPresent(aclRevision -> {
            assertThat(aclRevision.getParent().getFileName().toString())
                    .as("reserved ACL-REV must remain in access-control/dbupdate")
                    .isEqualTo("access-control");
            assertThat(flywayVersion(docRoot)).isLessThan(flywayVersion(aclRevision));
        });

        List<Path> accessControlWritesToFolders = migrationFiles.stream()
                .filter(path -> path.getParent().getFileName().toString().equals("access-control"))
                .filter(path -> FOLDER_MUTATION.matcher(stripComments(readFile(path))).find())
                .toList();
        assertThat(accessControlWritesToFolders)
                .as("access-control migrations may read folders but must never mutate them")
                .isEmpty();

        List<Path> folderInheritanceNormalizers = migrationFiles.stream()
                .filter(path -> FOLDER_INHERITANCE_NORMALIZATION
                        .matcher(stripComments(readFile(path))).find())
                .toList();
        assertThat(folderInheritanceNormalizers)
                .as("DOC-ROOT must be the only migration normalizing folders.inherit_permissions")
                .containsExactly(docRoot);
    }

    /**
     * G-05 (feature 022, lote L0): the owner column is not enough — its {@code ON DELETE} rule and the
     * absence of a {@code shareable} column are part of the contract, and neither is visible to the
     * entity-vs-migration comparison above.
     *
     * <p>The {@code ON DELETE} trap is real in this schema: {@code folders.created_by} is already
     * {@code ON DELETE SET NULL} ({@code V20260910005:19}), so the wrong rule is one copy-paste away.
     * {@code SET NULL} would silently turn the personal area back into an ordinary corporate folder
     * (RF-10 / INV-12) and no other test in this file would notice.</p>
     */
    @Test
    @DisplayName("whenPersonalAreaSchemaDefined_thenOwnerFkIsRestrictiveAndShareableDoesNotExist")
    void whenPersonalAreaSchemaDefined_thenOwnerFkIsRestrictiveAndShareableDoesNotExist() {
        String migrations = migrationSources().stream()
                .map(SchemaAlignmentTest::stripComments)
                .reduce("", (left, right) -> left + "\n" + right);

        assertThat(migrations)
                .as("D-B: non-shareable is the derived predicate owner_company_user_id IS NOT NULL; "
                        + "a shareable column would reintroduce debt 10 (state nobody queries diverges)")
                .doesNotContainPattern("(?i)shareable");

        assertThat(migrations)
                .as("the owner column must be declared exactly once")
                .containsPattern(OWNER_COLUMN_DECLARATION);

        String ownerColumn = OWNER_COLUMN_DECLARATION.matcher(migrations).results()
                .map(result -> result.group())
                .findFirst()
                .orElseThrow(() -> new AssertionError("owner_company_user_id declaration not found"));

        assertThat(ownerColumn)
                .as("ADR-023: a coluna nasce PLAIN e a FORE entra nomeada depois. Uma FORE embutida na "
                        + "coluna seria uma segunda fonte de verdade para a mesma garantia, e o rollback "
                        + "depois deixaria de ser idempotente")
                .doesNotContainPattern("(?i)REFERENCES");

        String ownerForeignKey = OWNER_FOREIGN_KEY_STATEMENT.matcher(migrations).results()
                .map(result -> result.group())
                .findFirst()
                .orElseThrow(() -> new AssertionError("owner_company_user_id foreign key not found"));

        assertThat(ownerForeignKey)
                .as("ON DELETE RESTRICT: CASCADE destroys the personal area subtree, SET NULL silently "
                        + "reverts it to a corporate folder. RESTRICT fails loud and matches folders.parent_id")
                .containsPattern("(?i)ON\\s+DELETE\\s+RESTRICT")
                .doesNotContainPattern("(?i)ON\\s+DELETE\\s+(CASCADE|SET\\s+NULL|NO\\s+ACTION)");

        assertThat(migrations)
                .as("INV-01 in the database: one personal area per company_user per tenant (ADR 3.2.2)")
                .containsPattern(OWNER_PARTIAL_UNIQUE_INDEX);
    }

    /**
     * G-05 pin (ADR-023 §6): the owner reference is <strong>composite</strong>, and this gate is the
     * only place that can say so statically.
     *
     * <p>Why this pin is needed at all: TD-01 is a column-vs-migration gate. The composite FK
     * introduces <em>no new column</em>, so restoring the simple FK would leave this file
     * entirely green while the cross-tenant hole reopened. That is precisely the regression class
     * the ADR named.</p>
     *
     * <p>What it deliberately is <strong>not</strong>: a proof. This is a textual pin over the
     * migration sources; the authoritative evidence is IT-51 (bank rejects, SQLSTATE 23503) and
     * IT-52 (corporate folders and the root still insert), both against a real PostgreSQL. A
     * future change that keeps the constraint name and drops the pair would pass this pin and fail
     * IT-51 — which is the correct order of authority, as long as nobody credits the pin as the
     * proof.</p>
     */
    @Test
    @DisplayName("whenOwnerFkDefined_thenItIsCompositeAndEnablerIsOrderedBeforeIt")
    void whenOwnerFkDefined_thenItIsCompositeAndEnablerIsOrderedBeforeIt() {
        String migrations = migrationSources().stream()
                .map(SchemaAlignmentTest::stripComments)
                .reduce("", (left, right) -> left + "\n" + right);

        assertThat(migrations)
                .as("ADR-023: a FK simples (REFERENCES company_user(id)) nao liga a pasta ao tenant do "
                        + "dono; e o indice parcial nao impede, so serializa")
                .doesNotContainPattern(OWNER_COLUMN_WITH_INLINE_SIMPLE_FOREIGN_KEY);

        String ownerForeignKey = OWNER_FOREIGN_KEY_STATEMENT.matcher(migrations).results()
                .map(result -> result.group())
                .findFirst()
                .orElseThrow(() -> new AssertionError("fk_folders_owner_same_tenant statement not found"));

        assertThat(ownerForeignKey)
                .as("o par (company_id, owner_company_user_id) -> company_user(company_id, id)")
                .containsPattern("(?is)FOREIGN\\s+KEY\\s*\\(\\s*company_id\\s*,\\s*owner_company_user_id\\s*\\)")
                .containsPattern("(?is)REFERENCES\\s+company_user\\s*\\(\\s*company_id\\s*,\\s*id\\s*\\)")
                .doesNotContainPattern("(?is)REFERENCES\\s+company_user\\s*\\(\\s*id\\s*\\)")
                .as("MATCH FULL obrigaria company_id a ser NULL junto, o que e impossivel numa coluna "
                        + "NOT NULL e derrubaria a arvore corporativa inteira")
                .doesNotContainPattern("(?is)MATCH\\s+FULL")
                .as("NOT VALID deixa a garantia mais fraca justamente para poder ser esquecida")
                .doesNotContainPattern("(?is)NOT\\s+VALID");

        // Revisão 🟡-3: this used to be `doesNotContainPattern("(?is)(?<!NOT )DEFERRABLE")`, a
        // fixed-width-4 lookbehind that assumes "NOT " sits on the same line as DEFERRABLE. A
        // reformat (sqlfluff, an 80-column wrap) turns that into a false RED with a message that
        // points nowhere, and a gate that cries wolf in a full build gets bypassed. Java has no
        // variable-width lookbehind, so the invariant is asserted structurally instead: normalise
        // the whitespace away and then require that EVERY occurrence of DEFERRABLE is negated.
        String normalizedForeignKey = normalizeWhitespace(ownerForeignKey);
        assertThat(normalizedForeignKey)
                .as("NOT DEFERRABLE: DEFERRABLE adia a verificacao para o commit, abrindo janela")
                .containsPattern("(?i)NOT\\s+DEFERRABLE");
        assertEveryDeferrableIsNegated(normalizedForeignKey);

        assertThat(migrations)
                .as("a constraint habilitadora e TAUTOLOGICA (id e PK) e vive no contexto identity")
                .containsPattern(OWNER_COMPOSITE_ENABLER_CONSTRAINT);

        List<Path> migrationFiles = migrationSqlFiles();
        Path enabler = findMigration(migrationFiles, 20260925001L)
                .orElseThrow(() -> new AssertionError("the enabler migration V20260925001 is missing"));
        Path ownerColumn = findMigration(migrationFiles, 20260928001L)
                .orElseThrow(() -> new AssertionError("DOC-OWNER V20260928001 is missing"));

        assertThat(enabler.getParent().getFileName().toString())
                .as("a habilitadora toca company_user, entao pertence ao contexto identity")
                .isEqualTo("identity");
        assertThat(ownerColumn.getParent().getFileName().toString())
                .as("a coluna de dono e a FORE composta pertencem ao contexto document")
                .isEqualTo("document");
        assertThat(flywayVersion(enabler))
                .as("a constraint habilitadora tem de existir ANTES da FORE composta que a referencia")
                .isLessThan(flywayVersion(ownerColumn));
    }

    @Test
    @DisplayName("whenJsonbColumnsMapped_thenJdbcTypeCodeJsonPresent")
    void whenJsonbColumnsMapped_thenJdbcTypeCodeJsonPresent() throws NoSuchFieldException {
        for (String fieldName : List.of("addressJson", "settings")) {
            assertJsonField(CompanyEntity.class, fieldName);
        }
        assertJsonField(AclAuditEventEntity.class, "subjectMetadata");
        assertJsonField(MetadataDefinitionEntity.class, "valueRules");
        assertJsonField(AuditEventEntity.class, "details");
        assertJsonField(RetentionPurgeRunEntity.class, "counts");
    }

    @Test
    @DisplayName("whenAuditEventMapped_thenClientIpCarriesJdbcTypeCodeInet")
    void whenAuditEventMapped_thenClientIpCarriesJdbcTypeCodeInet() throws NoSuchFieldException {
        Field field = AuditEventEntity.class.getDeclaredField("clientIp");
        JdbcTypeCode annotation = field.getAnnotation(JdbcTypeCode.class);
        assertThat(annotation)
                .as("AuditEventEntity.clientIp must carry @JdbcTypeCode(SqlTypes.INET)")
                .isNotNull();
        assertThat(annotation.value())
                .as("AuditEventEntity.clientIp must map as SqlTypes.INET")
                .isEqualTo(SqlTypes.INET);
    }

    private static void assertJsonField(Class<?> entityClass, String fieldName) throws NoSuchFieldException {
        Field field = entityClass.getDeclaredField(fieldName);
        JdbcTypeCode annotation = field.getAnnotation(JdbcTypeCode.class);
        assertThat(annotation)
                .as("%s.%s must carry @JdbcTypeCode(SqlTypes.JSON)", entityClass.getSimpleName(), fieldName)
                .isNotNull();
        assertThat(annotation.value())
                .as("%s.%s must map as SqlTypes.JSON", entityClass.getSimpleName(), fieldName)
                .isEqualTo(SqlTypes.JSON);
    }

    @Test
    @DisplayName("whenBootStarts_thenRequiredStartersAndJpaSettingsPresent")
    void whenBootStarts_thenRequiredStartersAndJpaSettingsPresent() {
        String pom = readFile(findBootstrapPom());
        assertThat(pom)
                .as("bootstrap must depend on spring-boot-starter-data-jpa (was missing and broke Boot)")
                .contains("spring-boot-starter-data-jpa");
        assertThat(pom.contains("flyway-core") || pom.contains("spring-boot-flyway"))
                .as("bootstrap must depend on flyway (flyway-core or spring-boot-flyway)")
                .isTrue();

        String properties = readFile(findApplicationProperties());
        assertThat(properties)
                .as("Flyway owns the schema; Hibernate must never create tables")
                .contains("spring.jpa.hibernate.ddl-auto=none");
        assertThat(properties)
                .as("flyway locations must cover both company and identity migrations")
                .contains("db/migration/company");
        assertThat(properties)
                .as("flyway locations must cover both company and identity migrations")
                .contains("db/migration/identity");
        assertThat(properties)
                .as("flyway locations must cover organization migrations")
                .contains("db/migration/organization");
        assertThat(properties)
                .as("flyway locations must cover metadata migrations (005)")
                .contains("db/migration/metadata");
        assertThat(properties)
                .as("flyway locations must cover document migrations (006)")
                .contains("db/migration/document");
        assertThat(properties)
                .as("flyway locations must cover access-control migrations (E1 node_grant)")
                .contains("db/migration/access-control");
        assertThat(properties)
                .as("C-08: flyway locations must include the platform outbox migration")
                .contains("db/migration/platform");
        assertThat(properties)
                .as("C-10: flyway locations must include the audit migration (8th location, AU-006)")
                .contains("db/migration/audit");
    }

    private static String tableNameOf(Class<?> entityClass) {
        Table table = entityClass.getAnnotation(Table.class);
        assertThat(table)
                .as("%s must carry @Table", entityClass.getSimpleName())
                .isNotNull();
        return table.name().toLowerCase();
    }

    static Set<String> entityColumnsOf(Class<?> entityClass) {
        Set<String> columns = new LinkedHashSet<>();
        for (Class<?> current = entityClass; current != null && current != Object.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || Modifier.isTransient(field.getModifiers())) {
                    continue;
                }
                if (field.getAnnotation(Transient.class) != null) {
                    continue;
                }
                Column column = field.getAnnotation(Column.class);
                Id id = field.getAnnotation(Id.class);
                if (column != null && !column.name().isBlank()) {
                    columns.add(column.name().toLowerCase());
                } else if (column != null) {
                    columns.add(field.getName().toLowerCase());
                } else if (id != null) {
                    columns.add(field.getName().toLowerCase());
                }
            }
            if (current.getName().startsWith("java.")) {
                break;
            }
        }
        return columns;
    }

    static Map<String, Set<String>> loadMigrationColumns() {
        List<String> sources = migrationSources();
        assertThat(sources)
                .as("at least one migration SQL source must be found (checked filesystem dbupdate dirs + classpath)")
                .isNotEmpty();
        Map<String, Set<String>> columnsByTable = new LinkedHashMap<>();
        for (String sql : sources) {
            parseCreateTables(sql, columnsByTable);
            parseAlterAddColumns(sql, columnsByTable);
        }
        return columnsByTable;
    }

    private static List<Path> migrationSqlFiles() {
        List<Path> files = new ArrayList<>();
        for (Path dir : migrationDirs()) {
            if (!Files.isDirectory(dir)) {
                continue;
            }
            try (Stream<Path> stream = Files.list(dir)) {
                stream.filter(path -> path.getFileName().toString().endsWith(".sql"))
                        .sorted()
                        .forEach(files::add);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return List.copyOf(files);
    }

    private static Optional<Path> findMigration(List<Path> migrationFiles, long version) {
        return migrationFiles.stream()
                .filter(path -> flywayVersion(path) == version)
                .findFirst();
    }

    private static long flywayVersion(Path migration) {
        String fileName = migration.getFileName().toString();
        if (!fileName.startsWith("V") || !fileName.contains("__")) {
            throw new IllegalArgumentException("Invalid Flyway migration filename: " + fileName);
        }
        return Long.parseLong(fileName.substring(1, fileName.indexOf("__")));
    }

    private static List<String> migrationSources() {
        List<String> sources = new ArrayList<>();
        for (Path dir : migrationDirs()) {
            if (!Files.isDirectory(dir)) {
                continue;
            }
            try (Stream<Path> files = Files.list(dir)) {
                files.filter(p -> p.getFileName().toString().endsWith(".sql"))
                        .sorted()
                        .forEach(p -> sources.add(readFile(p)));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        if (sources.isEmpty()) {
            for (String resource : List.of(
                    "db/migration/company/V20260903001__create_company.sql",
                    "db/migration/company/V20260905001__add_plan_column.sql",
                    "db/migration/identity/V20260903002__create_identity.sql",
                    "db/migration/identity/V20260905002__add_missing_columns.sql",
                    "db/migration/identity/V20260906001__seed_platform_admin.sql",
                    "db/migration/identity/V20260907001__add_must_change_password.sql",
                    "db/migration/document/V20260910005__create_folders.sql",
                    "db/migration/document/V20260910006__document_parent.sql")) {
                try (var stream = SchemaAlignmentTest.class.getClassLoader().getResourceAsStream(resource)) {
                    if (stream != null) {
                        sources.add(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
        }
        return sources;
    }

    private static List<Path> migrationDirs() {
        Path here = Paths.get("").toAbsolutePath();
        return List.of(
                here.resolve("..").resolve("company")
                        .resolve("dbupdate/src/main/resources/db/migration/company").normalize(),
                here.resolve("..").resolve("identity")
                        .resolve("dbupdate/src/main/resources/db/migration/identity").normalize(),
                here.resolve("..").resolve("organization")
                        .resolve("dbupdate/src/main/resources/db/migration/organization").normalize(),
                here.resolve("..").resolve("metadata")
                        .resolve("dbupdate/src/main/resources/db/migration/metadata").normalize(),
                here.resolve("..").resolve("document")
                        .resolve("dbupdate/src/main/resources/db/migration/document").normalize(),
                here.resolve("..").resolve("access-control")
                        .resolve("dbupdate/src/main/resources/db/migration/access-control").normalize(),
                here.resolve("..").resolve("platform")
                        .resolve("dbupdate/src/main/resources/db/migration/platform").normalize(),
                here.resolve("..").resolve("audit")
                        .resolve("dbupdate/src/main/resources/db/migration/audit").normalize(),
                here.resolve("backend/company/dbupdate/src/main/resources/db/migration/company").normalize(),
                here.resolve("backend/identity/dbupdate/src/main/resources/db/migration/identity").normalize(),
                here.resolve("backend/organization/dbupdate/src/main/resources/db/migration/organization").normalize(),
                here.resolve("backend/metadata/dbupdate/src/main/resources/db/migration/metadata").normalize(),
                here.resolve("backend/document/dbupdate/src/main/resources/db/migration/document").normalize(),
                here.resolve("backend/access-control/dbupdate/src/main/resources/db/migration/access-control").normalize(),
                here.resolve("backend/platform/dbupdate/src/main/resources/db/migration/platform").normalize(),
                here.resolve("backend/audit/dbupdate/src/main/resources/db/migration/audit").normalize());
    }

    private static final Pattern CREATE_TABLE =
            Pattern.compile("(?i)CREATE\\s+TABLE\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?(\\w+)");
    private static final Pattern ALTER_ADD_COLUMN = Pattern.compile(
            "(?i)ALTER\\s+TABLE\\s+(?:IF\\s+EXISTS\\s+)?(\\w+)\\s+ADD\\s+COLUMN\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?(\\w+)");
    private static final Set<String> NON_COLUMN_KEYWORDS = Set.of(
            "constraint", "primary", "foreign", "unique", "check", "key", "like", "exclude");
    private static final Pattern FOLDER_MUTATION = Pattern.compile(
            "(?is)\\b(?:ALTER\\s+TABLE(?:\\s+IF\\s+EXISTS)?\\s+folders\\b"
                    + "|UPDATE(?:\\s+ONLY)?\\s+folders\\b"
                    + "|DELETE\\s+FROM\\s+folders\\b"
                    + "|INSERT\\s+INTO\\s+folders\\b"
                    + "|DROP\\s+TABLE(?:\\s+IF\\s+EXISTS)?\\s+folders\\b"
                    + "|TRUNCATE(?:\\s+TABLE)?\\s+folders\\b)");
    private static final Pattern FOLDER_INHERITANCE_NORMALIZATION = Pattern.compile(
            "(?is)UPDATE(?:\\s+ONLY)?\\s+folders\\s+SET(?:(?!WHERE).)*inherit_permissions");

    /**
     * The whole {@code ADD COLUMN ... owner_company_user_id ... ;} statement, up to the terminating
     * semicolon, so the assertion can read the {@code ON DELETE} rule that ships with the column
     * instead of guessing it from the surrounding file.
     */
    private static final Pattern OWNER_COLUMN_DECLARATION = Pattern.compile(
            "(?is)ADD\\s+COLUMN\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?owner_company_user_id\\s+UUID[^;]*;");
    /**
     * The whole {@code ADD CONSTRAINT fk_folders_owner_same_tenant ... ;} statement, so the
     * {@code ON DELETE} rule can be read from the constraint that actually carries the guarantee
     * instead of from the column declaration (ADR-023 moved the FK out of the column).
     */
    private static final Pattern OWNER_FOREIGN_KEY_STATEMENT = Pattern.compile(
            "(?is)ADD\\s+CONSTRAINT\\s+fk_folders_owner_same_tenant\\b[^;]*;");
    private static final Pattern OWNER_PARTIAL_UNIQUE_INDEX = Pattern.compile(
            "(?is)CREATE\\s+UNIQUE\\s+INDEX\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?\\S+\\s+ON\\s+folders\\s*"
                    + "\\([^)]*company_id[^)]*owner_company_user_id[^)]*\\)"
                    + "[^;]*WHERE\\s+owner_company_user_id\\s+IS\\s+NOT\\s+NULL");
    /**
     * The regression ADR-023 exists to prevent: the owner column shipped with the FK inline, and
     * that form is exactly the hole — {@code REFERENCES company_user(id)} proves the row exists,
     * not that it belongs to the same company.
     */
    private static final Pattern OWNER_COLUMN_WITH_INLINE_SIMPLE_FOREIGN_KEY = Pattern.compile(
            "(?is)owner_company_user_id\\s+UUID[^;]*REFERENCES\\s+company_user\\s*\\(\\s*id\\s*\\)");
    private static final Pattern OWNER_COMPOSITE_ENABLER_CONSTRAINT = Pattern.compile(
            "(?is)ADD\\s+CONSTRAINT\\s+uq_company_user_company_id_id\\s+UNIQUE\\s*\\(\\s*company_id\\s*,\\s*id\\s*\\)");
    private static final Pattern WHITESPACE_RUN = Pattern.compile("\\s+");
    private static final Pattern DEFERRABLE_TOKEN = Pattern.compile("(?i)DEFERRABLE");
    private static final Pattern NEGATED_BY_NOT = Pattern.compile("(?i)NOT\\s+$");


    static void parseCreateTables(String sql, Map<String, Set<String>> columnsByTable) {
        String stripped = stripComments(sql);
        Matcher matcher = CREATE_TABLE.matcher(stripped);
        while (matcher.find()) {
            String table = matcher.group(1).toLowerCase();
            int open = stripped.indexOf('(', matcher.end());
            if (open < 0) {
                continue;
            }
            int depth = 0;
            int close = -1;
            for (int i = open; i < stripped.length(); i++) {
                char c = stripped.charAt(i);
                if (c == '(') {
                    depth++;
                } else if (c == ')') {
                    depth--;
                    if (depth == 0) {
                        close = i;
                        break;
                    }
                }
            }
            if (close < 0) {
                continue;
            }
            Set<String> columns = columnsByTable.computeIfAbsent(table, t -> new LinkedHashSet<>());
            for (String segment : splitTopLevel(stripped.substring(open + 1, close))) {
                String first = firstToken(segment);
                if (!first.isEmpty() && !NON_COLUMN_KEYWORDS.contains(first)) {
                    columns.add(first);
                }
            }
        }
    }

    static void parseAlterAddColumns(String sql, Map<String, Set<String>> columnsByTable) {
        Matcher matcher = ALTER_ADD_COLUMN.matcher(stripComments(sql));
        while (matcher.find()) {
            columnsByTable.computeIfAbsent(matcher.group(1).toLowerCase(), t -> new LinkedHashSet<>())
                    .add(matcher.group(2).toLowerCase());
        }
    }

    private static List<String> splitTopLevel(String body) {
        List<String> segments = new ArrayList<>();
        int depth = 0;
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
            }
            if (c == ',' && depth == 0) {
                segments.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        if (!current.toString().isBlank()) {
            segments.add(current.toString());
        }
        return segments;
    }

    private static String firstToken(String segment) {
        String trimmed = segment.strip().replaceAll("^\"", "").replaceAll("^[`\\[]", "");
        int end = 0;
        while (end < trimmed.length()
                && (Character.isLetterOrDigit(trimmed.charAt(end)) || trimmed.charAt(end) == '_')) {
            end++;
        }
        return trimmed.substring(0, end).toLowerCase();
    }

    private static String stripComments(String sql) {
        StringBuilder out = new StringBuilder();
        for (String line : sql.split("\n")) {
            int comment = line.indexOf("--");
            out.append(comment < 0 ? line : line.substring(0, comment)).append('\n');
        }
        return out.toString();
    }

    /**
     * Collapses every whitespace run — line breaks included — into a single space.
     *
     * <p>Why: a gate over migration text must assert <em>semantics</em>, and SQL semantics do not
     * depend on where the author pressed enter. As long as the assertions see normalised whitespace,
     * reformatting a migration can no longer flip a gate, which is the only acceptable relationship
     * between a formatter and a build gate.</p>
     */
    private static String normalizeWhitespace(String sql) {
        return WHITESPACE_RUN.matcher(sql).replaceAll(" ").trim();
    }

    /**
     * Requires that every {@code DEFERRABLE} in the already-normalised statement is negated by
     * {@code NOT}.
     *
     * <p>This replaces a fixed-width lookbehind, which Java cannot make variable-width: matching
     * "not preceded by NOT" needs to look back over an unbounded amount of whitespace, and any
     * fixed-width window silently assumes a line layout. Walking the occurrences and inspecting the
     * normalised prefix has no layout assumption at all, and the {@code isPositive()} floor keeps
     * the check from passing vacuously on a statement that stopped mentioning DEFERRABLE.</p>
     */
    private static void assertEveryDeferrableIsNegated(String normalizedStatement) {
        Matcher matcher = DEFERRABLE_TOKEN.matcher(normalizedStatement);
        int occurrences = 0;
        while (matcher.find()) {
            occurrences++;
            String prefix = normalizedStatement.substring(0, matcher.start());
            assertThat(NEGATED_BY_NOT.matcher(prefix).find())
                    .as("toda mencao a DEFERRABLE tem de estar negada por NOT (revisão 🟡-3: isto "
                            + "substituiu o lookbehind de largura fixa, que quebrava com reformat). "
                            + "Trecho rejeitado: \"%s DEFERRABLE\" — DEFERRABLE adia a verificação "
                            + "para o commit e abre janela", prefix)
                    .isTrue();
        }
        assertThat(occurrences)
                .as("o gate precisa encontrar ao menos um DEFERRABLE para a checagem acima ter o que "
                        + "avaliar; se a migration parou de declarar a constraint de timing, isto e "
                        + "um salto de pin que precisa de review")
                .isPositive();
    }

    private static Path findBootstrapPom() {
        Path here = Paths.get("").toAbsolutePath();
        for (Path candidate : List.of(
                here.resolve("pom.xml"),
                here.resolve("bootstrap/pom.xml"),
                here.resolve("backend/bootstrap/pom.xml"))) {
            if (candidate.getFileName().toString().equals("pom.xml")
                    && Files.isRegularFile(candidate)
                    && readFile(candidate).contains("atlas-ecm-bootstrap")) {
                return candidate;
            }
        }
        throw new IllegalStateException("bootstrap pom.xml not found from " + here);
    }

    private static Path findApplicationProperties() {
        Path here = Paths.get("").toAbsolutePath();
        for (Path candidate : List.of(
                here.resolve("src/main/resources/application.properties"),
                here.resolve("bootstrap/src/main/resources/application.properties"),
                here.resolve("backend/bootstrap/src/main/resources/application.properties"))) {
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("application.properties not found from " + here);
    }

    private static String readFile(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
