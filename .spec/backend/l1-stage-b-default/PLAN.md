# Implementation Plan: l1-stage-b-default

## 1. Context & SPEC Traceability

- **Target Specification**: `.spec/backend/l1-stage-b-default/SPEC.md`
- **Goal**: Translate the approved SPEC into an executable, risk-aware plan for turning the L1 stage default from `A` to `B` by configuration, plus the two neutral catalog edits and the five engineering re-baseline items. No new capability, no schema, no endpoint.

### 1.1 SPEC Validation Report

- **Status**: Strictly Validated (SPEC §15 gate passed with the documented ⚠️ on migration criterion 2.3; no content failures).
- **Identified Gaps/Warnings**:
  - `OP-1`: `PermissionCatalog.stage()` returns the normalized input, not the resolved stage. Resolution prescribed in SPEC §9.4/§12.1: log from the single predicate; do not change `stage()`.
  - `OP-2`: the 201 of the capability is provable only where a node fixture exists; `L1EnforcementIT` proves "L1 does not deny" instead. Divergence `DIV-1`/`DIV-2` declared, not ratified.
  - `OP-3`: `@Nested` context distinction must be proved by positive, differing assertions plus mutation proof.
- **Assumptions Made**: No new ADR is created. Engineering items `FU-ROADMAP-04..08` are treated as documentation/toolchain tasks, not functional requirements, per SPEC §10. `NodePermissionIT` uses the class-level pin `atlas.acl.l1.stage=A` (option (a)), counted as 5 admitted `A` overrides.

## 2. Technical Strategy

### 2.1 Backend Strategy

- **Framework**: Java 21 + Spring Boot 4.1.1 (existing reactor; no new dependency).
- **Architectural Pattern**: Modular monolith. Changes confined to `bootstrap` (one configuration line) and `security/impl` (catalog constructor + removal of a dead constant). `access-control` and `document` remain consumers, untouched.

### 2.2 Frontend Strategy

- **Framework**: N/A — no frontend file is changed. The default is a process-level authorization parameter; no UI, i18n or route is added. Frontend treatment of the newly reachable `503 ROOT_REPAIR_REQUIRED` is explicitly out of scope (SPEC §12.4).

### 2.3 Infrastructure Strategy

- **Deployment Model**: Same artifact in both modes; stage resolves once per context at boot. Rollback = `ATLAS_ACL_L1_STAGE=A` + restart. No hot-swap, no per-tenant granularity.
- **CI/CD**: No CI exists in this repo. `commands.suiteFull`/`commands.unit` are corrected by `EN-04` (`FU-ROADMAP-07`) and the JDK pin by `EN-05` (`FU-ROADMAP-08`).

## 3. Architecture Realization & Constraint Mapping

| SPEC Reference | Constraint | Enforcement Point | Failure Mode | Implementation Strategy |
|---|---|---|---|---|
| ADR-001 §2-a / SR-01 | Default of product becomes `B` | `application.properties:26` | Product stays read-only for members | Change `${ATLAS_ACL_L1_STAGE:A}` to `${ATLAS_ACL_L1_STAGE:B}` |
| ADR-001 §2-a / SR-02,SR-03 | Stage resolution total over `{A,B}` | `PermissionCatalog` constructor | Invalid stage silently treated as B | Keep `trim().toUpperCase()` and `"B".equals(...)`; invalid → `A` |
| ADR-001 §2-a / SR-04 | Inline fallback stays `:A` | `PermissionCatalog.java:30` | Java changed beyond default effect | Do not touch `@Value` fallback |
| ADR-001 §2-b / SR-05,SR-06,SR-20 | Exactly three sensitive codes | `buildCatalog(boolean)` | Extra code granted to member | `withMember` only on `FOLDER_WRITE`, `FOLDER_MOVE`, `DOCUMENT_WRITE` |
| ADR-001 §2-b,§5.1 / SR-07 | Member never gets management codes by L1; 6 grant routes become L2-only | `PermissionCatalog` + `AclManageGuard` | Undeclared privilege expansion | Catalog unchanged for management codes; prove grant routes with/without `MANAGE` |
| ADR-001 §2-c / SR-08,SR-09 | Fail-closed for unknown code and sweep | `PermissionInterceptor` + `isKnownCode` | Unknown code accepted | Leave interceptor/evaluator untouched; matrix uses `guest` |
| ADR-001 §2-d / SR-10,SR-11 | One INFO boot line, no endpoint/actuator | `PermissionCatalog` constructor | Log lies or leaks secret | Derive logged value from the same predicate; no new surface |
| ADR-001 §2-e / SR-12 | Rollback by env + restart, no hot-swap | Process bootstrap | Hot-swap promised | No runtime re-evaluation; two contexts in IT |
| ADR-001 §3.5 / SR-13,SR-14 | Member writes succeed under default | `FolderServiceImpl`/document flow | 201 not proved | Remove override in `RootMemberFolderCreationIT`; add `L1StageBRollbackIT` |
| ADR-001 §3.6 / SR-17,SR-18 | Override discipline (`B` only with declared justification) | Test annotations | Default proven by override instead of behavior | Remove one `stage=B`; keep one with justification |
| ADR-001 §4 / SR-21 | Dead constant removed (containment clause) | `PermissionCatalog.java:24-25` | Reference exists; build breaks | Grep first; abort removal if any reference |
| ADR-001 §5.1 / SR-22,SR-23,SR-24 | Tenant isolation and no schema change | Existing ITs + diff | Cross-tenant access or migration sneaks in | Leave L2 untouched; no `.sql`/`dbupdate`/`web` |
| ADR-001 fail-closed / SR-25 | Tenant without root fails closed with 503 | `FolderServiceImpl.loadRoot` | Member sees new 503 unproved | Add `RootMissingSubState` case with zero-write assertion |
| INV-01..INV-04 | Catalog invariants | `PermissionCatalog` unit tests | Stage resolution or code set drifts | Parameterized unit tests |
| INV-05..INV-07 | Context distinction / log / rollback | `L1StageBRollbackIT` | Two contexts silently identical | Positive differing assertions + mutation proof |
| EN-01..EN-05 | Prose/harness/toolchain honesty | Docs/config/pom | Gate claims mechanisms that do not run | Re-baseline docs and harness commands |

## 4. Module & Code Structure

| Module | Responsibilities | Boundaries & Communication |
|---|---|---|
| `bootstrap` | One configuration line (`application.properties:26`); integration tests for HTTP behavior | No domain logic; consumes `security` via existing wiring |
| `security/impl` | `PermissionCatalog` constructor (log) and removal of dead constant; unit tests | No dependency on `access-control`/`document`; no new public API |
| `access-control`, `document`, `identity` | Untouched consumers | No edits; existing ITs adjusted only where their premise changed |
| Root/docs/harness | Re-baseline prose and harness commands | `protectedPaths` require `Harness-Gate-Change` trailer |

## 5. Risks & Complexity Analysis

- **🔥 CRITICAL RISK: Multi-Tenant Data Leakage** — Mitigation: `TenantIsolationACLIT` and `TenantScopedRouteSweepIT` remain unchanged and must stay green; no route or tenant path is added.
- **Privilege expansion beyond declared scope**: the 6 grant-management routes become L2-only. Mitigation: prove 200 with possession and 404/403 without it in `L1StageBRollbackIT`; prove management operations still 403.
- **Context collapse in `@Nested` tests**: two Spring contexts may collapse. Mitigation: detector assertions with differing expected values plus mutation proof; promote `StageAOverride` to a top-level class if needed.
- **False-green test rewrites**: no assertion may be loosened (`isForbidden()` → `is4xxClientError()` is forbidden). Mitigation: SPEC §9.6/§9.7 and DoD checks.
- **Protected-path edits**: `EN-01`, `EN-04` touch `.agents/rules/**` and `harness.config.json`; require trailer and, for `EN-04`, seal re-publication.

## 6. Implementation Phases & Dependencies

### Phase 1: Catalog foundation (modules: `security/impl`, `bootstrap`)
- **Dependencies**: None.
- **Scope**: Unit tests for stage resolution, code-set invariants, and boot log; config default change; constant removal; log implementation.

### Phase 2: HTTP behavior proof (modules: `bootstrap` integration tests)
- **Dependencies**: Phase 1.
- **Scope**: Remove override in `RootMemberFolderCreationIT`; create `L1StageBRollbackIT`; rewrite `L1EnforcementIT`; pin/correct `DeniedResponseProjectionIT`, `AclHttpContractIT`, `NodePermissionIT`; update javadocs in `AclSecuritySweepIT` and `RootFolderQuotaRateLimitIT`.

### Phase 3: Engineering re-baseline (docs/toolchain)
- **Dependencies**: None (can run in parallel with Phases 1-2, but protected-path edits need review).
- **Scope**: `FU-ROADMAP-04..08` (EN-01..EN-05).

## 7. Critical Execution Path

`BE-01` → `BE-02` → `BE-06` → `BE-05` → `BE-03` → `BE-07` → `BE-08` → `BE-09`

## 8. Atomic Task Breakdown & Execution Graph

### Backend Tasks (Phase 1 – security/impl catalog)

- **[BE-01]** [ ] Write `PermissionCatalogStageResolutionTest` (unit)
  - **Depends on**: `None`
  - **Layer**: Test / Domain
  - **Artifact**: `backend/security/impl/src/test/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalogStageResolutionTest.java`
  - **Enforcement**: Stage resolution is total over `{A,B}`; only normalized `B` enables B
  - **Constraint Ref**: `SR-02`, `SR-03`, `INV-01` (T1-01)
  - **Framework Detail**: JUnit 5 + AssertJ, `@ParameterizedTest` + `@MethodSource`

- **[BE-02]** [ ] Extend `PermissionCatalogTest` for code-set and management-code invariants
  - **Depends on**: `None`
  - **Layer**: Test / Domain
  - **Artifact**: `backend/security/impl/src/test/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalogTest.java`
  - **Enforcement**: Delta `A×B` is exactly `{FOLDER_WRITE, FOLDER_MOVE, DOCUMENT_WRITE}`; management codes never granted to member
  - **Constraint Ref**: `SR-05`, `SR-06`, `SR-07`, `SR-20`, `INV-03`, `INV-04` (T1-02, T1-03)
  - **Framework Detail**: JUnit 5 + AssertJ

- **[BE-03]** [ ] Change default stage to `B` in `application.properties`
  - **Depends on**: `BE-01`, `BE-02`
  - **Layer**: Configuration
  - **Artifact**: `backend/bootstrap/src/main/resources/application.properties:26`
  - **Enforcement**: `atlas.acl.l1.stage=${ATLAS_ACL_L1_STAGE:B}`
  - **Constraint Ref**: `SR-01`, `ADR-001 §2-a` (T1-05)
  - **Framework Detail**: Spring `@Value` property resolution

- **[BE-04]** [ ] Remove dead constant `STAGE_B_MEMBER_WRITE` (containment clause)
  - **Depends on**: `BE-02`
  - **Layer**: Domain
  - **Artifact**: `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalog.java:24-25`
  - **Enforcement**: `grep -rn "STAGE_B_MEMBER_WRITE" backend/*/*/src` empty; `mvn compile` clean
  - **Constraint Ref**: `SR-21`, `ADR-001 §4` (T1-04)
  - **Framework Detail**: Java source edit after grep verification

- **[BE-05]** [ ] Implement boot log line in `PermissionCatalog` constructor
  - **Depends on**: `BE-06`
  - **Layer**: Domain
  - **Artifact**: `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalog.java:30-33`
  - **Enforcement**: Log derived from the same predicate that decides the catalog; field `stage=(A|B)`; no secret
  - **Constraint Ref**: `SR-10`, `INV-06`, `OP-1` (T2-02, §9.4)
  - **Framework Detail**: SLF4J `Logger`, single `boolean stageB`

- **[BE-06]** [ ] Write `PermissionCatalogStageLogTest` (unit)
  - **Depends on**: `BE-01`
  - **Layer**: Test / Domain
  - **Artifact**: `backend/security/impl/src/test/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalogStageLogTest.java`
  - **Enforcement**: One INFO line; property name present; resolved stage field; no secret
  - **Constraint Ref**: `SR-10`, `INV-06` (T2-01)
  - **Framework Detail**: JUnit 5 + `OutputCaptureExtension`

### Backend Tasks (Phase 2 – integration tests)

- **[BE-07]** [ ] Remove `@TestPropertySource(stage=B)` from `RootMemberFolderCreationIT`
  - **Depends on**: `BE-03`
  - **Layer**: Integration Test
  - **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/RootMemberFolderCreationIT.java:29`
  - **Enforcement**: Existing 201 + creator `MANAGE` now proves the default
  - **Constraint Ref**: `SR-13`, `SR-18` (T3-01)
  - **Framework Detail**: JUnit 5 + Spring Boot test

- **[BE-08]** [ ] Create `L1StageBRollbackIT` (default vs stage A + grant scope + root-missing)
  - **Depends on**: `BE-03`, `BE-07`
  - **Layer**: Integration Test
  - **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/L1StageBRollbackIT.java`
  - **Enforcement**: 201 under default, 403 under A; identical L2 baseline line; grant route 200 with possession / 404 without; 503 `ROOT_REPAIR_REQUIRED` with zero writes; detector assertions
  - **Constraint Ref**: `SR-07`, `SR-08`, `SR-12`, `SR-13`, `SR-14`, `SR-16`, `SR-23`, `SR-25`, `INV-05` (T3-02, §9.5)
  - **Framework Detail**: `AbstractIT`, Testcontainers PostgreSQL, MockMvc

- **[BE-09]** [ ] Rewrite `L1EnforcementIT` matrix and folder-write case
  - **Depends on**: `BE-03`
  - **Layer**: Integration Test
  - **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/L1EnforcementIT.java`
  - **Enforcement**: Three matrix lines use `guest`; positive non-L1 assertion; negative case only in `@Nested` with `A`; display name corrected
  - **Constraint Ref**: `SR-09`, `SR-15` (T3-03, T3-04, T3-05, T3-07, §9.7)
  - **Framework Detail**: JUnit 5 + Spring Boot test

- **[BE-10]** [ ] Pin `DeniedResponseProjectionIT` to stage A at class level
  - **Depends on**: `BE-03`
  - **Layer**: Integration Test
  - **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/DeniedResponseProjectionIT.java`
  - **Enforcement**: L1 403 projection stays provable; no loosening to `is4xxClientError()`
  - **Constraint Ref**: `SR-09`, `SR-17` (T3-08)
  - **Framework Detail**: `@TestPropertySource(properties = "atlas.acl.l1.stage=A")`

- **[BE-11]** [ ] Pin `AclHttpContractIT` to stage A at class level
  - **Depends on**: `BE-03`
  - **Layer**: Integration Test
  - **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclHttpContractIT.java`
  - **Enforcement**: L1-missing 403 and provenance cases remain valid
  - **Constraint Ref**: `SR-09`, `SR-17` (T3-09)
  - **Framework Detail**: `@TestPropertySource(properties = "atlas.acl.l1.stage=A")`

- **[BE-12]** [ ] Correct `NodePermissionIT.whenPutWithoutWriteCode_then403`
  - **Depends on**: `BE-03`
  - **Layer**: Integration Test
  - **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/NodePermissionIT.java:185`
  - **Enforcement**: Class-level pin `A` (option (a)); display name corrected; assertion remains 403
  - **Constraint Ref**: `SR-17` (T3-10, `SEC-02`)
  - **Framework Detail**: `@TestPropertySource(properties = "atlas.acl.l1.stage=A")`

- **[BE-13]** [ ] Update `AclSecuritySweepIT` javadoc layer declaration
  - **Depends on**: `BE-03`
  - **Layer**: Integration Test
  - **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/AclSecuritySweepIT.java:186-190`
  - **Enforcement**: Declare L1 in stage A and L2 in stage B for the 7 moved refusals; sweep expectations unchanged
  - **Constraint Ref**: `SR-09` (T3-11, `SEC-02a`)
  - **Framework Detail**: Javadoc only

- **[BE-14]** [ ] Correct `RootFolderQuotaRateLimitIT` javadoc default-stage statement
  - **Depends on**: `BE-03`
  - **Layer**: Integration Test
  - **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/RootFolderQuotaRateLimitIT.java:19-23`
  - **Enforcement**: Declare default `B` and subject-agnostic guard; assertions unchanged
  - **Constraint Ref**: `SR-19` (T3-12)
  - **Framework Detail**: Javadoc only

- **[BE-15]** [ ] Verify retained override in `AclMemberRootPersonalSecMatrixIT`
  - **Depends on**: `BE-03`
  - **Layer**: Integration Test
  - **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclMemberRootPersonalSecMatrixIT.java:41,44`
  - **Enforcement**: Override `stage=B` retained with declared justification; no other `stage=B` override remains
  - **Constraint Ref**: `SR-17` (T3-06)
  - **Framework Detail**: Inspection + grep verification

### Backend Tasks (Phase 3 – engineering re-baseline)

- **[BE-16]** [ ] Correct prose claiming a runner that does not exist (EN-01 / FU-ROADMAP-04)
  - **Depends on**: `None`
  - **Layer**: Documentation
  - **Artifact**: `.agents/rules/prd-adr-pipeline.md`, `.agents/rules/workflow-rules.md`, `.agents/rules/harness-config.md`
  - **Enforcement**: No line promises `scripts/static-checks.mjs`; levels corrected to 🟡/⚠️
  - **Constraint Ref**: `EN-01`, `FU-ROADMAP-04` (§10)
  - **Framework Detail**: Protected paths; commit trailer `Harness-Gate-Change`

- **[BE-17]** [ ] Re-baseline `AGENTS.md` integration-test/frontend state (EN-02 / FU-ROADMAP-05)
  - **Depends on**: `None`
  - **Layer**: Documentation
  - **Artifact**: `AGENTS.md:36,76`
  - **Enforcement**: Old sentence count 0; numbers match `find` (104 `*IT`, 37 `.vue`)
  - **Constraint Ref**: `EN-02`, `FU-ROADMAP-05` (§10)
  - **Framework Detail**: Markdown edit

- **[BE-18]** [ ] Re-baseline `.doc/**` ACL/enforcement statements (EN-03 / FU-ROADMAP-06)
  - **Depends on**: `None`
  - **Layer**: Documentation
  - **Artifact**: `.doc/especificacao-requisitos-ecm.md`, `.doc/roadmap-mvp-beta.md`, `.doc/arquitetura-backend.md`
  - **Enforcement**: Old allegations (decorative/missing BC) removed or dated historical
  - **Constraint Ref**: `EN-03`, `FU-ROADMAP-06` (§10)
  - **Framework Detail**: Markdown edit

- **[BE-19]** [ ] Make integration tests part of the sealed contraprova (EN-04 / FU-ROADMAP-07)
  - **Depends on**: `None`
  - **Layer**: Harness Configuration
  - **Artifact**: `harness.config.json` (`commands.suiteFull`, `commands.unit`)
  - **Enforcement**: `suiteFull` contains `-Pintegration` and `integration.test.skip=false`; `unit` contains `mvn test`; trailer present
  - **Constraint Ref**: `EN-04`, `FU-ROADMAP-07` (§10)
  - **Framework Detail**: Protected path; seal re-publication is operator step

- **[BE-20]** [ ] Pin JDK 21 toolchain (EN-05 / FU-ROADMAP-08)
  - **Depends on**: `None`
  - **Layer**: Build Configuration
  - **Artifact**: reactor `pom.xml` (enforcer) and root `.sdkmanrc`
  - **Enforcement**: `.sdkmanrc` contains `java=21.0.8-zulu`; `mvn validate` fails on JDK 25 with named message; passes on JDK 21
  - **Constraint Ref**: `EN-05`, `FU-ROADMAP-08` (§10)
  - **Framework Detail**: Maven Enforcer + SDKMAN

## 9. Event Implementation Mapping (MANDATORY)

No domain event is published or consumed by this change (SPEC §6). The only new output is a boot log line, which is observability, not a domain event. Therefore no Producer/Outbox/Broker/Consumer tasks are generated; inventing an event cycle would violate SPEC §6.

| Event Name | Producer Task ID | Outbox Task ID | Broker Task ID | Consumer Task ID |
|---|---|---|---|---|
| (none) | N/A | N/A | N/A | N/A |

## 10. Execution Readiness Checklist

- [ ] All tasks have valid dependencies (no circular references).
- [ ] All SPEC requirements mapped to at least one PLAN task (traceability matrix in SPEC §16.1).
- [ ] All SPEC events generated the 4 mandatory tasks or N/A justified (no events).
- [ ] Mandatory testing tasks created for critical constraints (tenant isolation, fail-closed, stage contexts).
- [ ] Base infra/config task explicitly defined (`BE-03`).
- [ ] Critical Execution Path maps only the core flow.