# B2.3 — Migration Rollback, Compensation & Manifest States — QA Report

**Date:** 2026-09-24
**Owner:** qa-engineer (via orchestrator)
**Status:** ✅ PASS
**Depends on:** B2.1 PASS, B2.2 PASS/review APPROVED

---

## 1. Scope

| Item | Path | Action |
|------|------|--------|
| AclMigrationReversalIT | `backend/bootstrap/src/test/java/.../it/accesscontrol/AclMigrationReversalIT.java` | Extended (10→16 tests) |
| DocumentRootMigrationIT | `backend/bootstrap/src/test/java/.../it/accesscontrol/DocumentRootMigrationIT.java` | Verified (5/5 pass) |
| SchemaAlignmentTest | `backend/bootstrap/src/test/java/.../schema/SchemaAlignmentTest.java` | Verified (5/5 pass) |
| Evidence report | `.spec/backend/acl-secure-by-default/evidence/p2/migration-rollback-report.md` | Created |
| Production code | N/A | Zero changes |

---

## 2. Build Commands & Counts

### Unit Tests
```
mvn clean install
```
- **Total:** 607 unit tests, 0 failures, 0 errors, 0 skipped

### Integration Tests
```
mvn clean install -Dintegration.test.skip=false -Pintegration
```
- **Total:** 332 IT tests, 0 failures, 0 errors, 0 skipped

### ACL-Specific Tests
| Class | Tests | Status |
|-------|-------|--------|
| AclMigrationReversalIT | 16/16 | ✅ PASS |
| DocumentRootMigrationIT | 5/5 | ✅ PASS |
| AclAuditTransactionIT | 6/6 | ✅ PASS |
| AclAuditSchemaIT | 11/11 | ✅ PASS |
| NodePermissionIT | 15/15 | ✅ PASS |
| NodeGrantSeedManifestIT | 6/6 | ✅ PASS |
| SchemaAlignmentTest | 5/5 | ✅ PASS |
| **Total ACL** | **64/64** | ✅ PASS |

### Flyway Validation
- **Migrations applied:** 23/23 (6 locations: company, identity, organization, metadata, document, access-control)
- **Max version:** 20260924004 (ACL-REV)
- **Order verified:** ACL-PROC (20260924001) < ACL-AUDIT (20260924002) < DOC-ROOT (20260924003) < ACL-REV (20260924004)
- **Flyway validate:** PASS
- **SchemaAlignment:** 5/5 PASS (entity×migration, critical columns, JSONB, order, Boot starters)

---

## 3. Test Coverage Matrix (B2.3 Objectives)

### 3.1 Manifest State Transitions
| State | Test | Result |
|-------|------|--------|
| CAPTURED → REVOKED | `whenCapturedLegacyGrantExists_thenCaptureDeleteAndReplayAreIdempotent` | ✅ |
| CAPTURED (no grant) → graceful | `whenCapturedManifestGrantManuallyDeleted_thenMigrationHandlesGracefully` | ✅ |
| REVOKED (grant absent) → no-op | `whenRevokedManifestAndGrantAbsent_thenCompensationIsNoop` | ✅ |
| RESTORED → no-op | `whenRestoredManifestExists_thenReplayIsNoop` | ✅ |
| COMPENSATED → no-op | `whenCompensatedManifestExists_thenReplayIsNoop` | ✅ |
| RETENTION → no purge | `whenRetentionManifestExists_thenGrantNotPurged` | ✅ |
| CONFLICT → preserved | `whenConflictManifestExists_thenNotOverwrittenByMigration` | ✅ |
| AMBIGUOUS → blocks all | `whenAmbiguousManifestExists_thenMigrationRollsBackAllDeletes` | ✅ |
| Protected states (MANUAL/ROOT_SEEDER/null) | `whenManualRootNullAndProtectedStatesExist_thenPreserveEverything` | ✅ |

### 3.2 Company Isolation
| Scenario | Test | Result |
|----------|------|--------|
| Cross-tenant manifest | `whenManifestCompanyDiffersFromGrantCompany_thenTenantScopePreventsDelete` | ✅ |
| Multi-company capture+revoke | `whenMultipleCapturedGrantsInDifferentCompanies_thenOnlyMatchingCompanyRevoked` | ✅ |

### 3.3 Snapshot Restore / Integrity
| Scenario | Test | Result |
|----------|------|--------|
| Row count consistency pre/post | `whenSnapshotChecksumsComparedAfterMigration_thenIntegrityPreserved` | ✅ |
| No DDL/DML on main DB | `whenNoMainDbDdlDmlExecuted_thenMainDatabaseUntouched` | ✅ |
| Full 23-migration chain stable | `whenAclRevRunsAgainstAll23MigrationsInIsolatedDb_thenSchemaIsStable` | ✅ |

### 3.4 ACL-REV/DOC-ROOT Order
| Scenario | Test | Result |
|----------|------|--------|
| Migration order enforced | `whenFlywayRuns_thenAclRevFollowsProcAuditAndDocRoot` | ✅ |
| DOC-ROOT: root inherit=false, manual preserved | `whenRootsHaveManage_thenOnlyRootsCloseAndGrantsRemain` | ✅ |
| DOC-ROOT: missing MANAGE → rollback | `whenAnyRootHasNoManage_thenWholeMigrationRollsBack` | ✅ |
| DOC-ROOT: ambiguous blocks | `whenRootHasAmbiguousManifest_thenMigrationBlocksWithoutDeletingEvidence` | ✅ |
| DOC-ROOT: cross-company MANAGE rejected | `whenRootManageComesFromOtherCompany_thenMigrationBlocksBeforeClosing` | ✅ |
| DOC-ROOT: idempotent | `whenFlywayValidatesAndDocRootReplays_thenOrderAndIdempotencyAreStable` | ✅ |

### 3.5 Failure Injection / Rollback
| Scenario | Test | Result |
|----------|------|--------|
| AMBIGUOUS → entire TX rollback | `whenAmbiguousManifestExists_thenMigrationRollsBackAllDeletes` | ✅ |
| Missing MANAGE → TX rollback | `whenAnyRootHasNoManage_thenWholeMigrationRollsBack` | ✅ |
| Cross-company MANAGE → TX rollback | `whenRootManageComesFromOtherCompany_thenMigrationBlocksBeforeClosing` | ✅ |
| Manifest company mismatch → no delete | `whenManifestCompanyDiffersFromGrantCompany_thenTenantScopePreventsDelete` | ✅ |

---

## 4. Blockers

**None.** All B2.3 objectives met.

---

## 5. Git Diff (Production Code)

- **Modified test files:** `AclMigrationReversalIT.java` (extended, not created)
- **Production code changes:** Zero
- **New files:** None in `src/main/`

---

## 6. H4 — Debt / Findings

| ID | Severity | Finding | Action |
|----|----------|---------|--------|
| B2.3-01 | Advisory | `whenCapturedManifestGrantManuallyDeleted` accepts both CAPTURED and REVOKED as valid outcomes | Non-blocking — either state is acceptable when grant is pre-deleted |
| B2.3-02 | Advisory | RootGrantSeederImpl native SQL still omits `grant_origin` | Non-blocking follow-up (carry from B1.1/B2.2) |

---

## 7. H5 — Brain Store

| Path | Layer | Scope |
|------|-------|-------|
| `regras/projetos/atlas-ecm/acl-secure-by-default/b23-rollback-compensation-2026-09-24` | regras | projetos |

---

## 8. Cleanup

- Testcontainers PostgreSQL container: auto-stopped after test completion (shared via `AbstractIT.POSTGRES` static lifecycle)
- No processes started (no `:8080`/`:5173` — backend-only IT harness)
- No Docker containers to clean (Testcontainers manages lifecycle)

---

## 9. Recommendation

**G2C: GO** — All 16 AclMigrationReversalIT tests pass, including 10 new B2.3 tests. All 5 DocumentRootMigrationIT pass. SchemaAlignment 5/5. Full build 607 unit + 332 IT = 939 tests, zero failures. No production code changes. No blockers.
