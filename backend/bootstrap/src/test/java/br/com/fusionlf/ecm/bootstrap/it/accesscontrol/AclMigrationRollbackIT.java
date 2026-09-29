package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * B8.2 / MT-B8.2-03 - the referential half of the migration and rollback contract: the live
 * access-control schema carries <em>exactly</em> the foreign keys the migrations declare, and each of
 * them still refuses the row it is there to refuse.
 *
 * <p><strong>Why this is a separate class from {@code AclMigrationReversalIT}.</strong> That class
 * owns the <em>state machine</em> of the seed reversal - CAPTURED, REVOKED, RESTORED, COMPENSATED,
 * RETENTION, CONFLICT and AMBIGUOUS, the replay idempotency, the manifest-to-grant match and the
 * company scope (16 tests, all green). What no test proved is that the schema those states run on has
 * not drifted: an FK silently dropped by a later migration would keep every state test green while
 * removing the guarantee that an audit event can never outlive or cross its operation. Duplicating
 * the state machine here would add volume without adding a control, so this class covers only the
 * referential contract.</p>
 *
 * <p><strong>How each test can fail.</strong></p>
 * <ul>
 *   <li>{@link #whenAccessControlForeignKeysAreIntrospected_thenTheInventoryIsExactlyTheDeclaredOne()}
 *       compares the live {@code pg_constraint} inventory against a pinned set, so a FK added
 *       <em>or</em> removed by any future migration fails the build. It is a two-way gate on
 *       purpose: an audit table that quietly loses {@code fk_acl_audit_event_operation_company} is as
 *       much a defect as one that gains an unexpected cascade.</li>
 *   <li>{@link #whenAnAuditEventReferencesAnUnknownOperation_thenTheCompositeForeignKeyRejectsIt()}
 *       and {@link #whenAnAuditEventClaimsAnotherCompany_thenTheCompositeForeignKeyRejectsIt()} are
 *       the mutation proof: drop the composite FK and both stop throwing.</li>
 *   <li>{@link #whenAnOperationWithEventsIsDeleted_thenRestrictRefusesTheCascade()} proves the
 *       delete rule is RESTRICT and not CASCADE, which is what makes the 7-year retention of SEC-27
 *       hold when a node is deleted.</li>
 *   <li>{@link #whenTheManifestHasNoForeignKeyToNodeGrant_thenARevokedGrantLeavesTheManifestIntact()}
 *       pins an <em>intentional absence</em>, so a future "cleanup" migration that adds the FK would
 *       be caught: binding the manifest to {@code node_grant} would make the reversal history
 *       disappear together with the grant it exists to describe.</li>
 * </ul>
 */
class AclMigrationRollbackIT extends AbstractIT {

    private static final String HASH = "b".repeat(64);

    /** The pinned FK inventory: {@code table -> constraint -> (columns -> ref columns, delete rule)}. */
    private static final List<String> DECLARED_FOREIGN_KEYS = List.of(
            "acl_audit_event.fk_acl_audit_event_operation_company (operation_id,company_id)"
                    + " -> acl_audit_operation(operation_id,company_id) RESTRICT",
            "acl_audit_operation.fk_acl_audit_operation_company (company_id) -> company(id) RESTRICT",
            "acl_grant_revision.fk_acl_grant_revision_company (company_id) -> company(id) RESTRICT",
            "acl_resolution_snapshot.fk_acl_resolution_snapshot_company (company_id) -> company(id) CASCADE",
            "node_grant.node_grant_company_id_fkey (company_id) -> company(id) CASCADE",
            "node_grant.node_grant_granted_by_fkey (granted_by) -> app_user(id) SET NULL",
            "node_grant.node_grant_subject_group_id_fkey (subject_group_id) -> organization_group(id) CASCADE",
            "node_grant.node_grant_subject_user_id_fkey (subject_user_id) -> company_user(id) CASCADE",
            "node_grant_seed_manifest.node_grant_seed_manifest_company_id_fkey (company_id)"
                    + " -> company(id) CASCADE");

    @BeforeEach
    void seedCompanies() {
        resetDatabase();
        insertCompany(UUID.fromString("e3000000-0000-4000-8000-000000000001"), "FK Company A");
        insertCompany(UUID.fromString("e3000000-0000-4000-8000-000000000002"), "FK Company B");
    }

    @Test
    @DisplayName("MT-B8.2-03: the live access-control FK inventory is exactly the declared one, in both directions")
    void whenAccessControlForeignKeysAreIntrospected_thenTheInventoryIsExactlyTheDeclaredOne() {
        Set<String> live = liveForeignKeys();

        assertThat(live)
                .as("a foreign key added or removed by any migration must be a reviewed change")
                .containsExactlyInAnyOrderElementsOf(new LinkedHashSet<>(DECLARED_FOREIGN_KEYS));

        // The reverse direction, spelled out: a missing declared FK is a drift, not a subset.
        for (String declared : DECLARED_FOREIGN_KEYS) {
            assertThat(live).as("declared FK must still exist: %s", declared).contains(declared);
        }
    }

    @Test
    @DisplayName("MT-B8.2-03: an audit event pointing at an unknown operation is refused")
    void whenAnAuditEventReferencesAnUnknownOperation_thenTheCompositeForeignKeyRejectsIt() {
        UUID ghostOperation = UUID.fromString("e3000000-0000-4000-8000-0000000000aa");

        assertThatThrownBy(() -> insertEvent(ghostOperation, companyA(), "GRANT_UPDATED", "COMPANY_USER",
                subjectId()))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(eventCount(ghostOperation)).isZero();
    }

    @Test
    @DisplayName("MT-B8.2-03: an audit event claiming another tenant's operation is refused by the composite FK")
    void whenAnAuditEventClaimsAnotherCompany_thenTheCompositeForeignKeyRejectsIt() {
        UUID operationId = insertOperation(companyA(), "fk-cross-tenant");

        assertThatThrownBy(() -> insertEvent(operationId, companyB(), "GRANT_UPDATED", "COMPANY_USER",
                subjectId()))
                .as("the composite FK is (operation_id, company_id): a known operation of another "
                        + "tenant is still a violation")
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(eventCount(operationId))
                .as("the refused cross-tenant child left no row behind")
                .isZero();
    }

    @Test
    @DisplayName("MT-B8.2-03: an audit operation of an unknown company is refused")
    void whenAnAuditOperationReferencesAnUnknownCompany_thenTheForeignKeyRejectsIt() {
        UUID unknownCompany = UUID.fromString("e3000000-0000-4000-8000-0000000000bb");

        assertThatThrownBy(() -> insertOperation(unknownCompany, "fk-unknown-company"))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(operationCount("fk-unknown-company")).isZero();
    }

    @Test
    @DisplayName("MT-B8.2-03: deleting an operation that still has events is refused, not cascaded")
    void whenAnOperationWithEventsIsDeleted_thenRestrictRefusesTheCascade() {
        UUID operationId = insertOperation(companyA(), "fk-restrict");
        insertEvent(operationId, companyA(), "GRANT_UPDATED", "COMPANY_USER", subjectId());

        assertThatThrownBy(() -> jdbcTemplate.update("DELETE FROM acl_audit_operation WHERE operation_id = ?",
                operationId))
                .as("RESTRICT keeps the 7-year retention of SEC-27 true even when the node is deleted")
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(operationCount("fk-restrict"))
                .as("the refused delete left the operation in place")
                .isOne();
        assertThat(eventCount(operationId))
                .as("and left the event in place with it")
                .isOne();
    }

    @Test
    @DisplayName("MT-B8.2-03: the manifest is intentionally not bound to node_grant, so the history survives")
    void whenTheManifestHasNoForeignKeyToNodeGrant_thenARevokedGrantLeavesTheManifestIntact() {
        UUID grantId = UUID.fromString("e3000000-0000-4000-8000-0000000000cc");
        OffsetDateTime capturedAt = OffsetDateTime.parse("2026-09-24T10:00:00Z");
        jdbcTemplate.update("INSERT INTO node_grant_seed_manifest (grant_id, company_id, "
                        + "resource_type, resource_id, subject_everyone, level, source_migration, state, "
                        + "created_at, captured_at) VALUES (?, ?, 'FOLDER', ?, TRUE, 4, "
                        + "'V20260912006__backfill_root_grants.sql', 'CAPTURED', ?, ?)",
                grantId, companyA(), UUID.fromString("e3000000-0000-4000-8000-0000000000dd"),
                capturedAt, capturedAt);
        jdbcTemplate.update("INSERT INTO node_grant (id, company_id, resource_type, resource_id, "
                + "subject_everyone, level) VALUES (?, ?, 'FOLDER', ?, TRUE, 4)",
                grantId, companyA(), UUID.fromString("e3000000-0000-4000-8000-0000000000dd"));

        jdbcTemplate.update("DELETE FROM node_grant WHERE id = ?", grantId);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM node_grant WHERE id = ?",
                Integer.class, grantId))
                .as("precondition: the grant row is really gone, so the manifest below survives on "
                        + "its own and not by accident of a still-present grant")
                .isZero();

        assertThat(manifestStateOf(grantId))
                .as("a revoked grant must leave its manifest row readable: that row is the evidence "
                        + "the compensation path replays")
                .isEqualTo("CAPTURED");
        assertThat(liveForeignKeys())
                .as("binding the manifest to node_grant would delete the history it exists to keep")
                .noneMatch(key -> key.startsWith("node_grant_seed_manifest.")
                        && key.contains("node_grant("));
    }

    private Set<String> liveForeignKeys() {
        String sql = """
                SELECT child.relname || '.' || con.conname
                       || ' (' || con.childcols || ') -> '
                       || parent.relname || '(' || con.refcols || ') '
                       || CASE con.confdeltype
                              WHEN 'r' THEN 'RESTRICT'
                              WHEN 'c' THEN 'CASCADE'
                              WHEN 'n' THEN 'SET NULL'
                              WHEN 'a' THEN 'NO ACTION'
                              ELSE con.confdeltype::text
                          END
                FROM (
                    SELECT c.oid, c.conname, c.conrelid, c.confrelid, c.confdeltype,
                           (SELECT string_agg(att.attname, ',' ORDER BY k.ord)
                              FROM unnest(c.conkey) WITH ORDINALITY AS k(attnum, ord)
                              JOIN pg_attribute att
                                ON att.attrelid = c.conrelid AND att.attnum = k.attnum) AS childcols,
                           (SELECT string_agg(att.attname, ',' ORDER BY k.ord)
                              FROM unnest(c.confkey) WITH ORDINALITY AS k(attnum, ord)
                              JOIN pg_attribute att
                                ON att.attrelid = c.confrelid AND att.attnum = k.attnum) AS refcols
                      FROM pg_constraint c
                     WHERE c.contype = 'f'
                ) con
                JOIN pg_class child ON child.oid = con.conrelid
                JOIN pg_class parent ON parent.oid = con.confrelid
                JOIN pg_namespace n ON n.oid = child.relnamespace
                WHERE n.nspname = 'public'
                  AND child.relname ~ '^(acl_|node_grant|processed_event)'
                ORDER BY 1
                """;
        return new LinkedHashSet<>(jdbcTemplate.queryForList(sql, String.class));
    }

    private UUID insertOperation(UUID companyId, String key) {
        UUID operationId = UUID.randomUUID();
        OffsetDateTime occurredAt = OffsetDateTime.parse("2026-09-24T10:00:00Z");
        jdbcTemplate.update("INSERT INTO acl_audit_operation (operation_id, company_id, "
                        + "actor_company_user_id, resource_type, resource_id, action, outcome, occurred_at, "
                        + "correlation_id, confirm_public_exposure, payload_hash, idempotency_key, "
                        + "request_fingerprint, retention_until) VALUES (?, ?, ?, 'FOLDER', ?, 'GRANT_REPLACE', "
                        + "'SUCCESS', ?, ?, FALSE, ?, ?, ?, ?)",
                operationId, companyId, UUID.randomUUID(),
                UUID.fromString("e3000000-0000-4000-8000-0000000000ee"), occurredAt, UUID.randomUUID(),
                HASH, key, HASH, occurredAt.plusYears(7));
        return operationId;
    }

    private void insertEvent(UUID operationId, UUID companyId, String action, String subjectType,
                             UUID subjectId) {
        OffsetDateTime occurredAt = OffsetDateTime.parse("2026-09-24T10:00:00Z");
        jdbcTemplate.update("INSERT INTO acl_audit_event (event_id, operation_id, company_id, event_action, "
                        + "subject_type, subject_id, previous_level, new_level, outcome, occurred_at, "
                        + "subject_metadata, retention_until) VALUES (?, ?, ?, ?, ?, ?, 1, 2, 'SUCCESS', ?, "
                        + "'{}'::jsonb, ?)",
                UUID.randomUUID(), operationId, companyId, action, subjectType, subjectId,
                occurredAt, occurredAt.plusYears(7));
    }

    private int operationCount(String key) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_operation WHERE idempotency_key = ?", Integer.class, key);
        return count == null ? 0 : count;
    }

    private int eventCount(UUID operationId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM acl_audit_event WHERE operation_id = ?", Integer.class, operationId);
        return count == null ? 0 : count;
    }

    private String manifestStateOf(UUID grantId) {
        List<String> states = jdbcTemplate.queryForList(
                "SELECT state FROM node_grant_seed_manifest WHERE grant_id = ?", String.class, grantId);
        return states.isEmpty() ? null : states.get(0);
    }

    private UUID companyA() {
        return UUID.fromString("e3000000-0000-4000-8000-000000000001");
    }

    private UUID companyB() {
        return UUID.fromString("e3000000-0000-4000-8000-000000000002");
    }

    private UUID subjectId() {
        return UUID.fromString("e3000000-0000-4000-8000-0000000000ff");
    }

    private void insertCompany(UUID id, String legalName) {
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                id, legalName, legalName, "9300000000000" + (id.hashCode() & 0xFF), legalName.toLowerCase()
                        .replace(' ', '-'), legalName.toLowerCase().replace(' ', '.') + "@example.invalid");
    }
}
