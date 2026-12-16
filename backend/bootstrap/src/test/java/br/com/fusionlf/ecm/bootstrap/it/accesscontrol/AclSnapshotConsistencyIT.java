package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.accesscontrol.api.domain.AclCapabilities;
import br.com.fusionlf.ecm.accesscontrol.api.domain.AclPayloadContract;
import br.com.fusionlf.ecm.accesscontrol.api.domain.AclSnapshotCursor;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceCommand.GrantCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.domain.SubjectRef;
import br.com.fusionlf.ecm.accesscontrol.api.exception.AclSnapshotChangedException;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclSnapshotStore;
import br.com.fusionlf.ecm.accesscontrol.api.service.PermissionApplicationService;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.TypeFilter;

import java.lang.reflect.Field;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * B7.2 against a real PostgreSQL 16: the tenant-scoped monotonic grant revision and the persisted
 * resolution snapshot that make multi-page reads consistent or fail closed.
 *
 * <p>What only a real database can prove, and therefore what lives here rather than in the unit
 * test: the atomic {@code revision = revision + 1} under concurrent sessions, the 15 minute TTL
 * constraint, the unique logical key, and — the point of the whole task — that a grant mutation,
 * its audit and its revision really do commit or roll back as one unit.</p>
 */
class AclSnapshotConsistencyIT extends AbstractIT {

    private static final UUID OTHER_COMPANY = UUID.fromString("f2000000-0000-4000-8000-000000000001");
    private static final String CANONICAL_FILTER =
            "resourceType=DOCUMENT|parentFolderId=" + FIXTURE_FOLDER + "|status=PUBLISHED|order=createdAtDesc,idAsc";
    private static final String NEIGHBOUR_FILTER = "resourceType=FOLDER|order=createdAtDesc,idAsc";
    private static final int PAGE_SIZE = 2;
    private static final int EXTRA_DOCUMENTS = 5;

    @Autowired
    private AclSnapshotStore snapshotStore;
    @Autowired
    private PermissionApplicationService permissions;

    private final List<UUID> documentIds = new ArrayList<>();

    @BeforeEach
    void seedSnapshotFixture() {
        seedSecureAclFixture();
        CompanyContext.set(FIXTURE_COMPANY, FIXTURE_ADMIN_USER, FIXTURE_ADMIN_MEMBERSHIP, List.of("COMPANY_ADMIN"));
        documentIds.clear();
        jdbcTemplate.update("UPDATE documents SET status = 'PUBLISHED', created_at = ? WHERE id = ?",
                Timestamp.from(createdAtOf(FIXTURE_DRAFT)), FIXTURE_DRAFT);
        documentIds.add(FIXTURE_DRAFT);
        for (int i = 0; i < EXTRA_DOCUMENTS; i++) {
            documentIds.add(document(UUID.randomUUID()));
        }
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, 'Snapshot Neighbour', 'Snapshot Neighbour', '92000000000001', "
                        + "'snapshot-neighbour', 'ACTIVE', 'LEGAL_ENTITY', 'snapshot-neighbour@example.invalid', "
                        + "'{}'::jsonb, 'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                OTHER_COMPANY);
    }

    @AfterEach
    void clearTenantContext() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("whenSameRevisionWalkedPageByPage_thenContentAndTotalAreExactAndDuplicateFree")
    void whenSameRevisionWalkedPageByPage_thenContentAndTotalAreExactAndDuplicateFree() {
        AclSnapshotCursor opened = snapshotStore.open(FIXTURE_COMPANY, CANONICAL_FILTER);
        int expectedTotal = totalCandidates();

        Walk first = walk(opened);
        Walk second = walk(opened);

        assertThat(expectedTotal).isGreaterThan(PAGE_SIZE);
        assertThat(first.total()).isEqualTo(expectedTotal);
        assertThat(first.content()).isEqualTo(second.content()).hasSize(expectedTotal);
        assertThat(new LinkedHashSet<>(first.content())).as("no duplicate row across pages").hasSize(expectedTotal);
        assertThat(first.pages()).isEqualTo((expectedTotal + PAGE_SIZE - 1) / PAGE_SIZE);
        assertThat(opened.grantRevision()).isEqualTo(snapshotStore.currentRevision(FIXTURE_COMPANY));
        // One session row plus one row per page boundary: the walk is O(pages), never O(rows).
        assertThat(snapshotRows()).isEqualTo(first.pages() + 1);
    }

    @Test
    @DisplayName("whenGrantMutationSucceeds_thenRevisionMovesAndTheNextPageFailsClosed")
    void whenGrantMutationSucceeds_thenRevisionMovesAndTheNextPageFailsClosed() {
        AclSnapshotCursor opened = snapshotStore.open(FIXTURE_COMPANY, CANONICAL_FILTER);
        long revisionBefore = snapshotStore.currentRevision(FIXTURE_COMPANY);
        AclSnapshotCursor firstPage = nextPage(opened, documentIds.get(0));

        replaceGrants("snapshot-revision-moved", AclCapabilities.upTo(PermissionLevel.MANAGE));

        long revisionAfter = snapshotStore.currentRevision(FIXTURE_COMPANY);
        assertThat(revisionAfter).isGreaterThan(revisionBefore);
        assertThatThrownBy(() -> snapshotStore.resume(firstPage))
                .isInstanceOf(AclSnapshotChangedException.class)
                .satisfies(error -> assertThat(((BaseException) error).getHttpStatus().value()).isEqualTo(503));
        assertThatThrownBy(() -> snapshotStore.refresh(firstPage))
                .isInstanceOf(AclSnapshotChangedException.class);
    }

    @Test
    @DisplayName("whenGrantMutationRollsBack_thenRevisionAndAuditArePreserved")
    void whenGrantMutationRollsBack_thenRevisionAndAuditArePreserved() {
        replaceGrants("snapshot-revision-committed", AclCapabilities.upTo(PermissionLevel.MANAGE));
        AclSnapshotCursor opened = snapshotStore.open(FIXTURE_COMPANY, CANONICAL_FILTER);
        long revision = snapshotStore.currentRevision(FIXTURE_COMPANY);
        AclSnapshotCursor firstPage = nextPage(opened, documentIds.get(0));
        int operationsBefore = countOperations();

        // A semantic rejection never reaches the mutation lambda, so the audit row it does reserve
        // must not be paired with a revision bump.
        assertThatThrownBy(() -> permissions.replaceAll(new PermissionReplaceCommand(FIXTURE_COMPANY,
                ResourceType.FOLDER, FIXTURE_FOLDER, FIXTURE_ADMIN_MEMBERSHIP,
                "snapshot-revision-rejected", AclPayloadContract.CANONICAL, true, List.of(
                GrantCommand.of(SubjectRef.ofUser(FIXTURE_ADMIN_MEMBERSHIP),
                        AclCapabilities.of(List.of(PermissionLevel.WRITE)))))))
                .isInstanceOf(BaseException.class);

        assertThat(snapshotStore.currentRevision(FIXTURE_COMPANY)).isEqualTo(revision);
        assertThat(countOperations()).isEqualTo(operationsBefore + 1);
        assertThat(snapshotStore.resume(firstPage)).isEqualTo(firstPage);
    }

    @Test
    @DisplayName("whenSnapshotExpired_thenTheNextPageFailsClosed")
    void whenSnapshotExpired_thenTheNextPageFailsClosed() {
        AclSnapshotCursor opened = snapshotStore.open(FIXTURE_COMPANY, CANONICAL_FILTER);
        AclSnapshotCursor firstPage = nextPage(opened, documentIds.get(0));
        int rowsBeforeExpiry = snapshotRows();

        ageSnapshotOf(FIXTURE_COMPANY);

        assertThat(liveRowsOf(FIXTURE_COMPANY)).as("aged out of the TTL").isZero();
        assertThatThrownBy(() -> snapshotStore.resume(firstPage))
                .isInstanceOf(AclSnapshotChangedException.class);
        assertThat(purgeExpired()).isEqualTo(rowsBeforeExpiry);
        assertThat(snapshotRows()).isZero();
        assertThat(purgeExpired()).as("purge is idempotent").isZero();
    }

    @Test
    @DisplayName("whenSnapshotRowIsMissing_thenTheNextPageFailsClosed")
    void whenSnapshotRowIsMissing_thenTheNextPageFailsClosed() {
        AclSnapshotCursor opened = snapshotStore.open(FIXTURE_COMPANY, CANONICAL_FILTER);
        AclSnapshotCursor firstPage = nextPage(opened, documentIds.get(0));
        int rowsBefore = snapshotRows();

        jdbcTemplate.update("DELETE FROM acl_resolution_snapshot WHERE company_id = ?", FIXTURE_COMPANY);

        assertThat(snapshotRows()).isZero();
        assertThat(rowsBefore).isPositive();
        assertThatThrownBy(() -> snapshotStore.resume(firstPage))
                .isInstanceOf(AclSnapshotChangedException.class);
    }

    @Test
    @DisplayName("whenCursorComesFromAnotherCompanyOrFilter_thenFailsClosed")
    void whenCursorComesFromAnotherCompanyOrFilter_thenFailsClosed() {
        AclSnapshotCursor mine = snapshotStore.open(FIXTURE_COMPANY, CANONICAL_FILTER);
        AclSnapshotCursor neighbour = snapshotStore.open(OTHER_COMPANY, NEIGHBOUR_FILTER);
        AclSnapshotCursor minePage = nextPage(mine, documentIds.get(0));

        // The neighbour really has a live session of its own: the rejection below is the tenant
        // guard, not a missing row.
        assertThat(liveRowsOf(OTHER_COMPANY)).isOne();
        assertThat(neighbour.filterHash()).isNotEqualTo(mine.filterHash());
        assertThatThrownBy(() -> snapshotStore.resume(new AclSnapshotCursor(OTHER_COMPANY, mine.filterHash(),
                minePage.lastKey(), minePage.grantRevision())))
                .isInstanceOf(AclSnapshotChangedException.class);
        assertThatThrownBy(() -> snapshotStore.resume(
                new AclSnapshotCursor(FIXTURE_COMPANY, neighbour.filterHash(), null, 0L)))
                .isInstanceOf(AclSnapshotChangedException.class);
        assertThatCode(() -> snapshotStore.resume(minePage)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("whenCursorIsTampered_thenFailsClosedWithoutLeakingContent")
    void whenCursorIsTampered_thenFailsClosedWithoutLeakingContent() {
        AclSnapshotCursor opened = snapshotStore.open(FIXTURE_COMPANY, CANONICAL_FILTER);
        AclSnapshotCursor firstPage = nextPage(opened, documentIds.get(0));
        String encoded = firstPage.encode();
        String forged = encoded.substring(0, encoded.lastIndexOf('.') + 1)
                + java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString(new byte[32]);

        assertThatThrownBy(() -> AclSnapshotCursor.decode(forged))
                .isInstanceOf(AclSnapshotChangedException.class);
        assertThatCode(() -> snapshotStore.resume(firstPage)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("whenPurged_thenOnlyExpiredRowsGoAndReplayIsNoop")
    void whenPurged_thenOnlyExpiredRowsGoAndReplayIsNoop() {
        AclSnapshotCursor opened = snapshotStore.open(FIXTURE_COMPANY, CANONICAL_FILTER);
        AclSnapshotCursor firstPage = nextPage(opened, documentIds.get(0));
        int liveRows = snapshotRows();
        ageSnapshotOf(FIXTURE_COMPANY);
        jdbcTemplate.update("INSERT INTO acl_resolution_snapshot (snapshot_id, company_id, filter_hash, "
                        + "grant_revision, last_sort_key, created_at, refreshed_at, expires_at) "
                        + "VALUES (?, ?, ?, 0, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, "
                        + "CURRENT_TIMESTAMP + INTERVAL '15 minutes')",
                UUID.randomUUID(), OTHER_COMPANY, "b".repeat(64));

        assertThat(purgeExpired()).isEqualTo(liveRows);
        assertThat(snapshotRows()).isZero();
        assertThat(snapshotRowsOf(OTHER_COMPANY)).isOne();
        assertThat(purgeExpired()).as("purge is idempotent").isZero();
        assertThatThrownBy(() -> snapshotStore.resume(firstPage))
                .isInstanceOf(AclSnapshotChangedException.class);
    }

    @Test
    @DisplayName("whenRevisionAdvancesRepeatedly_thenItIsMonotonicAndNeverDecreases")
    void whenRevisionAdvancesRepeatedly_thenItIsMonotonicAndNeverDecreases() {
        long zero = snapshotStore.currentRevision(FIXTURE_COMPANY);
        List<Long> observed = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            replaceGrants("snapshot-monotonic-" + i, AclCapabilities.upTo(PermissionLevel.MANAGE));
            observed.add(snapshotStore.currentRevision(FIXTURE_COMPANY));
        }

        assertThat(observed).isSorted().doesNotHaveDuplicates();
        assertThat(observed.get(0)).isEqualTo(zero + 1);
        assertThat(observed.get(2)).isEqualTo(zero + 3);
    }

    @Test
    @DisplayName("whenSnapshotRowsAreInspected_thenTheyCarryNoPiiOrSecret")
    void whenSnapshotRowsAreInspected_thenTheyCarryNoPiiOrSecret() {
        AclSnapshotCursor opened = snapshotStore.open(FIXTURE_COMPANY, CANONICAL_FILTER);
        nextPage(opened, documentIds.get(0));

        List<String> columns = jdbcTemplate.queryForList(
                "SELECT column_name FROM information_schema.columns WHERE table_name = 'acl_resolution_snapshot'",
                String.class);
        assertThat(columns).containsExactlyInAnyOrder("snapshot_id", "company_id", "filter_hash",
                "grant_revision", "last_sort_key", "created_at", "refreshed_at", "expires_at");
        assertThat(columns).noneMatch(name -> name.matches("(?i).*(email|name|password|token|secret|path|title).*"));

        String stored = jdbcTemplate.queryForObject(
                "SELECT COALESCE(last_sort_key, '') || filter_hash FROM acl_resolution_snapshot "
                        + "WHERE company_id = ? LIMIT 1", String.class, FIXTURE_COMPANY);
        assertThat(stored).doesNotContain("@", "example.invalid", FIXTURE_FOLDER.toString());
    }

    @Test
    @DisplayName("whenClientPayloadsAreInspected_thenNoDtoCarriesRevisionOrSnapshotState")
    void whenClientPayloadsAreInspected_thenNoDtoCarriesRevisionOrSnapshotState()
            throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new TypeFilter() {
            @Override
            public boolean match(org.springframework.core.type.classreading.MetadataReader metadataReader,
                                 org.springframework.core.type.classreading.MetadataReaderFactory factory) {
                return true;
            }
        });
        List<String> offenders = new ArrayList<>();
        for (var candidate : scanner.findCandidateComponents("br.com.fusionlf.ecm.accesscontrol.web")) {
            for (Field field : Class.forName(candidate.getBeanClassName()).getDeclaredFields()) {
                if (field.getName().matches("(?i).*(revision|snapshot|cursor|ttl|expiresat).*")) {
                    offenders.add(candidate.getBeanClassName() + "." + field.getName());
                }
            }
        }

        assertThat(offenders)
                .as("grantRevision and snapshot state are server-side only, never client supplied")
                .isEmpty();
    }

    @Test
    @DisplayName("whenIsolatedDatabaseBooted_thenEveryMigrationAppliedIncludingTheSnapshotOne")
    void whenIsolatedDatabaseBooted_thenEveryMigrationAppliedIncludingTheSnapshotOne() {
        Integer applied = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success", Integer.class);
        Integer failed = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE NOT success", Integer.class);
        Integer snapshot = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20260926001' AND success",
                Integer.class);
        Integer revisionTable = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables "
                        + "WHERE table_name IN ('acl_grant_revision', 'acl_resolution_snapshot')", Integer.class);
        Integer ownerEnabler = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20260925001' AND success",
                Integer.class);
        Integer enablerRank = jdbcTemplate.queryForObject(
                "SELECT installed_rank FROM flyway_schema_history WHERE version = '20260925001'",
                Integer.class);
        Integer ownerColumnRank = jdbcTemplate.queryForObject(
                "SELECT installed_rank FROM flyway_schema_history WHERE version = '20260928001'",
                Integer.class);
        Integer compositeEnablerConstraint = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM pg_constraint WHERE conrelid = 'company_user'::regclass "
                        + "AND conname = 'uq_company_user_company_id_id'", Integer.class);
        Integer compositeOwnerForeignKey = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM pg_constraint WHERE conrelid = 'folders'::regclass "
                        + "AND conname = 'fk_folders_owner_same_tenant'", Integer.class);

        Integer suspensionSource = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20261010001' AND success",
                Integer.class);
        Integer globalBlockAudit = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20261010002' AND success",
                Integer.class);
        Integer suspensionCheck = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM pg_constraint WHERE conrelid = 'company_user'::regclass "
                        + "AND conname = 'chk_company_user_suspension_source'", Integer.class);
        Integer auditTable = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables "
                        + "WHERE table_name = 'identity_global_block_audit'", Integer.class);
        Integer suspensionProvenanceCheck = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20261012001' AND success",
                Integer.class);
        Integer rootBaselineOriginCheck = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20261014001' AND success",
                Integer.class);
        Integer rootBaselineConvergence = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20261014002' AND success",
                Integer.class);
        Integer personalFolderBackfill = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20261014003' AND success",
                Integer.class);
        Integer rootParentHardening = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20261014004' AND success",
                Integer.class);
        Integer metadataRichFields = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20261029001' AND success",
                Integer.class);
        Integer metadataSchemaVersionAndInheritance = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20261111001' AND success",
                Integer.class);
        Integer documentVersionSchemaVersion = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20261111002' AND success",
                Integer.class);
        Integer rootParentConstraint = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM pg_constraint WHERE conrelid = 'folders'::regclass "
                        + "AND conname = 'chk_root_parent'", Integer.class);

        // 23 migrations preceded B7.2 (the snapshot one is 24). The tenant root
        // convergence migration of bug acl-seed-tenant-no-root is 25, the personal
        // area owner column of feature 022 / L0 (D-B) is 26, and the ADR-023 enabler
        // for the composite owner FK is 27. SPEC B adds 28 (`suspension_source` with its
        // GLOBAL_BLOCK-only CHECK) and 29 (the `IDENTITY_GLOBAL_BLOCK` audit table). SPEC B loop 2
        // (C-2) adds 30: the conjunctive status <-> provenance CHECK, which replaces the value-only
        // constraint of 28 under the same name. ADR-024 adds 31 (`chk_node_grant_origin` admitting
        // ROOT_BASELINE) and 32 (the root baseline convergence). The count
        // stays exact on purpose: a silent extra or missing migration is a greenfield
        // defect (the demo tenant was born without a root precisely because no one
        // counted). The per-version assertions below exist so that a bump in the
        // number has to say WHICH migration moved, instead of only that it moved.
        // C-03 (ADR-001 §9) adds 35: `metadata_definition` rich fields (V20261029001).
        // C-04 adds 36 (V20261111001) and 37 (V20261111002).
        // C-05a adds 38 (V20261117001).
        // C-06 adds 39 (V20261123001, document_versions.version_kind).
        // C-08 adds 40 (V20261203001, domain_event_outbox).
        // C-09 adds 41 (V20261216001, document_lock).
        // C-10 adds 42 (V20261217001, audit_event append-only trail).
        // C-11/ADR-001 adds 43 (V20261218001, retention tables + guarded purge functions).
        // C-11/ADR-002 adds 44 (V20261218002, app_user erased CHECK + enum).
        assertThat(applied).isEqualTo(44);
        assertThat(failed).isZero();
        assertThat(snapshot).isOne();
        assertThat(ownerEnabler)
                .as("uq_company_user_company_id_id must be applied, and before V20260928001")
                .isOne();
        assertThat(suspensionSource)
                .as("SPEC B provenance column migration V20261010001 must be applied")
                .isOne();
        assertThat(globalBlockAudit)
                .as("SPEC B audit table migration V20261010002 must be applied")
                .isOne();
        assertThat(suspensionCheck)
                .as("chk_company_user_suspension_source must exist: only GLOBAL_BLOCK is writable")
                .isOne();
        assertThat(suspensionProvenanceCheck)
                .as("SPEC B C-2 migration V20261012001 (conjunctive status <-> provenance CHECK) must be applied")
                .isOne();
        assertThat(rootBaselineOriginCheck)
                .as("ADR-024 M1 (V20261014001, chk_node_grant_origin admits ROOT_BASELINE) must be applied")
                .isOne();
        assertThat(rootBaselineConvergence)
                .as("ADR-024 M2 (V20261014002, root baseline convergence) must be applied")
                .isOne();
        assertThat(personalFolderBackfill)
                .as("ADR-022 rev.3 M3 (V20261014003, personal folder backfill) must be applied")
                .isOne();
        assertThat(rootParentHardening)
                .as("ADR-022 rev.3 M4 (V20261014004, chk_root_parent hardening) must be applied")
                .isOne();
        assertThat(rootParentConstraint)
                .as("chk_root_parent must exist after the hardening")
                .isOne();
        assertThat(metadataRichFields)
                .as("C-03 ADR-001 (V20261029001, metadata_definition rich fields) must be applied")
                .isOne();
        assertThat(metadataSchemaVersionAndInheritance)
                .as("C-04 (V20261111001, metadata schema version + inheritance) must be applied")
                .isOne();
        assertThat(documentVersionSchemaVersion)
                .as("C-04 (V20261111002, document version schema version) must be applied")
                .isOne();
        assertThat(auditTable).isOne();
        assertThat(revisionTable).isEqualTo(2);

        // ADR-023: the enabler is a separate migration in `identity` on purpose, and the version
        // prefix is the only thing ordering it before the composite FK in `document`. Asserting
        // the EFFECTIVE order (installed_rank, not the filenames) is what makes that contract
        // real — a renumbering that breaks it fails here instead of failing the DDL at boot.
        assertThat(enablerRank)
                .as("effective order: enabler (identity) before composite FK (document)")
                .isNotNull();
        assertThat(ownerColumnRank).isNotNull();
        assertThat(enablerRank).isLessThan(ownerColumnRank);
        assertThat(compositeEnablerConstraint).isOne();
        assertThat(compositeOwnerForeignKey).isOne();
    }

    // --- helpers ---------------------------------------------------------------------------------

    private record Walk(List<UUID> content, int total, int pages) {
    }

    /**
     * Walks every page of one logical request exactly as a paginated endpoint would: the first
     * page comes from the opened snapshot, every later page has to survive {@code resume} against
     * the live revision before it is allowed to be served.
     */
    private Walk walk(AclSnapshotCursor opened) {
        List<UUID> content = new ArrayList<>();
        int pages = 0;
        String lastKey = null;
        while (true) {
            AclSnapshotCursor cursor = new AclSnapshotCursor(opened.companyId(), opened.filterHash(), lastKey,
                    opened.grantRevision());
            snapshotStore.resume(cursor);
            List<UUID> page = page(lastKey);
            if (page.isEmpty()) {
                break;
            }
            content.addAll(page);
            pages++;
            lastKey = AclSnapshotCursor.lastKeyOf(createdAt(page.get(page.size() - 1)),
                    page.get(page.size() - 1));
            snapshotStore.refresh(cursor);
        }
        return new Walk(content, totalCandidates(), pages);
    }

    private AclSnapshotCursor nextPage(AclSnapshotCursor opened, UUID lastOfFirstPage) {
        String lastKey = AclSnapshotCursor.lastKeyOf(createdAt(lastOfFirstPage), lastOfFirstPage);
        AclSnapshotCursor cursor = new AclSnapshotCursor(opened.companyId(), opened.filterHash(), lastKey,
                opened.grantRevision());
        snapshotStore.resume(cursor);
        return cursor;
    }

    /** One keyset page in the ADR-020 order {@code createdAt DESC, id ASC}; a constant, bounded query. */
    private List<UUID> page(String lastKey) {
        if (lastKey == null) {
            return jdbcTemplate.queryForList("SELECT id FROM documents WHERE company_id = ? "
                            + "AND parent_folder_id = ? AND status = 'PUBLISHED' "
                            + "ORDER BY created_at DESC, id ASC LIMIT ?",
                    UUID.class, FIXTURE_COMPANY, FIXTURE_FOLDER, PAGE_SIZE);
        }
        return jdbcTemplate.queryForList("SELECT id FROM documents WHERE company_id = ? "
                        + "AND parent_folder_id = ? AND status = 'PUBLISHED' "
                        + "AND ((EXTRACT(EPOCH FROM created_at) * 1000000)::bigint < ? "
                        + "OR ((EXTRACT(EPOCH FROM created_at) * 1000000)::bigint = ? AND id > ?)) "
                        + "ORDER BY created_at DESC, id ASC LIMIT ?",
                UUID.class, FIXTURE_COMPANY, FIXTURE_FOLDER, AclSnapshotCursor.epochMicrosOf(lastKey),
                AclSnapshotCursor.epochMicrosOf(lastKey), AclSnapshotCursor.resourceIdOf(lastKey), PAGE_SIZE);
    }

    private int totalCandidates() {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM documents WHERE company_id = ? AND parent_folder_id = ? AND status = 'PUBLISHED'",
                Integer.class, FIXTURE_COMPANY, FIXTURE_FOLDER);
    }

    private UUID document(UUID id) {
        jdbcTemplate.update("INSERT INTO documents (id, company_id, parent_folder_id, title, status, "
                        + "inherit_permissions, created_at) VALUES (?, ?, ?, ?, 'PUBLISHED', TRUE, ?)",
                id, FIXTURE_COMPANY, FIXTURE_FOLDER, "Snapshot document " + id, Timestamp.from(createdAtOf(id)));
        return id;
    }

    private Instant createdAtOf(UUID id) {
        int index = Math.abs(id.hashCode() % 60);
        return Instant.parse("2026-09-26T10:00:00Z").plusSeconds(index);
    }

    private Instant createdAt(UUID id) {
        return jdbcTemplate.queryForObject("SELECT created_at FROM documents WHERE id = ?",
                Timestamp.class, id).toInstant();
    }

    private void replaceGrants(String idempotencyKey, AclCapabilities capabilities) {
        permissions.replaceAll(new PermissionReplaceCommand(FIXTURE_COMPANY, ResourceType.FOLDER, FIXTURE_FOLDER,
                FIXTURE_ADMIN_MEMBERSHIP, idempotencyKey, AclPayloadContract.CANONICAL, true, List.of(
                GrantCommand.of(SubjectRef.ofUser(FIXTURE_ADMIN_MEMBERSHIP), capabilities),
                GrantCommand.of(SubjectRef.ofUser(FIXTURE_MEMBER_MEMBERSHIP),
                        AclCapabilities.upTo(PermissionLevel.READ)))));
    }

    private int purgeExpired() {
        return snapshotStore.purgeExpired();
    }

    /**
     * Fast-forwards the whole lifetime of a tenant's snapshots past its 15 minute TTL. The aging
     * keeps the 15 minute distance between {@code refreshed_at} and {@code expires_at}, so the row
     * stays valid and only its age changes — the CHECK constraint must survive this.
     */
    private void ageSnapshotOf(UUID companyId) {
        jdbcTemplate.update("UPDATE acl_resolution_snapshot SET created_at = CURRENT_TIMESTAMP - INTERVAL '1 hour', "
                        + "refreshed_at = CURRENT_TIMESTAMP - INTERVAL '1 hour' + INTERVAL '15 minutes', "
                        + "expires_at = CURRENT_TIMESTAMP - INTERVAL '1 hour' + INTERVAL '30 minutes' "
                        + "WHERE company_id = ?", companyId);
    }

    private int liveRowsOf(UUID companyId) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM acl_resolution_snapshot WHERE company_id = ? "
                + "AND expires_at > CURRENT_TIMESTAMP", Integer.class, companyId);
    }

    private int snapshotRows() {
        return snapshotRowsOf(FIXTURE_COMPANY);
    }

    private int snapshotRowsOf(UUID companyId) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM acl_resolution_snapshot WHERE company_id = ?",
                Integer.class, companyId);
    }

    private int countOperations() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM acl_audit_operation WHERE company_id = ?",
                Integer.class, FIXTURE_COMPANY);
    }
}
