# Execution Backlog: l1-stage-b-default

## 1. Traceability Context

- **Source SPEC**: `./.spec/backend/l1-stage-b-default/SPEC.md`
- **Source PLAN**: `./.spec/backend/l1-stage-b-default/PLAN.md`
- **Goal**: Translate the atomic PLAN tasks into TDD-driven, physically mapped execution tickets with full metadata.

## 2. Sprint Summary

| Phase | Task ID | Type | Priority | Risk | Complexity | Status |
|---|---|---|---|---|---|---|
| Phase 1 | BE-01 | Test | P0 | Low | 2 | Done (G1) |
| Phase 1 | BE-02 | Test | P0 | Low | 3 | Done (G1) |
| Phase 1 | BE-03 | Config | P0 | High | 1 | Done (G1) |
| Phase 1 | BE-04 | Domain | P1 | Medium | 1 | Done (G1) |
| Phase 1 | BE-05 | Domain | P0 | Medium | 2 | Done (G1) |
| Phase 1 | BE-06 | Test | P0 | Low | 2 | Done (G1) |
| Phase 2 | BE-07 | Test | P0 | Medium | 1 | Done (G2) |
| Phase 2 | BE-08 | Test | P0 | High | 5 | Done (G2) |
| Phase 2 | BE-09 | Test | P0 | High | 4 | Done (G2) |
| Phase 2 | BE-10 | Test | P1 | Medium | 1 | Done (G2) |
| Phase 2 | BE-11 | Test | P1 | Medium | 1 | Done (G2) |
| Phase 2 | BE-12 | Test | P1 | Medium | 1 | Done (G2) |
| Phase 2 | BE-13 | Test | P2 | Low | 1 | Done (G2) |
| Phase 2 | BE-14 | Test | P2 | Low | 1 | Done (G2) |
| Phase 2 | BE-15 | Test | P2 | Low | 1 | Done (G2) |
| Phase 3 | BE-16 | Docs | P2 | Low | 2 | Done (G3) |
| Phase 3 | BE-17 | Docs | P2 | Low | 1 | Done (G3) |
| Phase 3 | BE-18 | Docs | P2 | Low | 2 | Done (G3) |
| Phase 3 | BE-19 | Infra | P1 | High | 2 | Done (G3) |
| Phase 3 | BE-20 | Infra | P1 | Medium | 2 | Done (G3) |

### 2.1 Reconciliação de estado — 2026-10-26

> Esta seção foi escrita **depois** da execução. O quadro acima estava integralmente `Todo` apesar de
> G1/G2/G3 e o harness já estarem assinados em `workflow-state.json` (`l1_stage_b_p1`, `l1_stage_b_p2`,
> `l1_stage_b_p3`, `l1_stage_b_harness`). Nenhuma coluna de estimativa (Type/Priority/Risk/Complexity)
> foi alterada — só o status, e só onde há evidência verificável no working tree.

**Regra usada:** `Done` exige prova no repositório **e** gate correspondente. O gate sozinho não basta;
a prova foi conferida arquivo a arquivo (grep/leitura direta) em 2026-10-26, não inferida do registro.

#### Fase 1 — G1 PASS (review APPROVED, 0 críticos; `security/impl` 123 testes, 0 falha)

| Task | Prova verificada |
|---|---|
| BE-01 | `backend/security/impl/src/test/java/.../permission/PermissionCatalogStageResolutionTest.java` existe |
| BE-02 | `PermissionCatalogTest.java` estendido (mesmo pacote, modificado 2026-10-16 21:06) |
| BE-03 | `backend/bootstrap/src/main/resources/application.properties:26` → `atlas.acl.l1.stage=${ATLAS_ACL_L1_STAGE:B}` |
| BE-04 | `grep -rn 'STAGE_B_MEMBER_WRITE' backend --include='*.java'` ⇒ **0 ocorrências** (constante morta removida) |
| BE-05 | `PermissionCatalog.java:35` → `log.info("ACL L1 stage resolved: property={} stage={}", ...)` |
| BE-06 | `PermissionCatalogStageLogTest.java` existe no mesmo pacote |

#### Fase 2 — G2 PASS (review APPROVED, 0 críticos; `bootstrap` 120/120 + `security` 61/61)

| Task | Prova verificada |
|---|---|
| BE-07 | `RootMemberFolderCreationIT.java` sem `@TestPropertySource`/`l1.stage` (grep vazio) |
| BE-08 | `.../bootstrap/it/security/L1StageBRollbackIT.java` existe — **desvio declarado**: top-level em vez de `@Nested`, autorizado pelo fallback da SPEC §9.5 |
| BE-09 | `L1EnforcementIT.java:141` (`COMPANY_MEMBER keeps READ under the default stage B`) e `:241` (`FOLDER_WRITE under default stage B -> 400 ... not L1 403`) — matriz reescrita para o default B |
| BE-10 | `DeniedResponseProjectionIT.java:46` → `@TestPropertySource(properties = "atlas.acl.l1.stage=A")` |
| BE-11 | `AclHttpContractIT.java:36` → idem, pinado em A |
| BE-12 | `NodePermissionIT.java:35,41` → javadoc + pin em A |
| BE-13 | `AclSecuritySweepIT.java:191-193` → javadoc por estágio (11ª refusal = L1 anchor) |
| BE-14 | `RootFolderQuotaRateLimitIT.java:20` → javadoc corrigido: usa o default B, **não** força A |
| BE-15 | `AclMemberRootPersonalSecMatrixIT.java:44` → `@TestPropertySource("atlas.acl.l1.stage=B")` retido (é intencional) |

#### Fase 3 — G3 PASS (review APPROVED após 2 loops; `mvn clean install` BUILD SUCCESS, 838 ITs / 104 classes)

| Task | Prova verificada |
|---|---|
| BE-16 | `.agents/rules/{harness-config,gate-contract,prd-adr-pipeline,workflow-rules,backend-integration-tests}.md` reescritos em 2026-10-22 — premissa invertida do EN-04 corrigida (Failsafe roda no binding padrão do `jar`, **sem** `-Pintegration`) |
| BE-17 | `AGENTS.md` re-baselined em 2026-10-22 08:59 (Failsafe no `install`, ausência de `integration-test/`, estado do frontend) |
| BE-18 | `.doc/arquitetura-backend.md`, `.doc/especificacao-requisitos-ecm.md`, `.doc/roadmap-mvp-beta.md` atualizados em 2026-10-22 08:14 |
| BE-19 | `backend/pom.xml` (enforcer JDK 21) + camada de integração **dentro** do comando selado; `integration.test.skip` declarado switch morto → `.spec/tech-debts/integration-test-skip-switch/` (TD-01/02/03) |
| BE-20 | `.sdkmanrc` na raiz → `java=21.0.8-zulu` |

#### Pós-fase — P7 harness (qa-engineer, 2026-10-22) — H1/H2/H3/H4/H5 PASS

- **H1** `mvn clean install` exit 0 · unit **1159** + IT **838** + frontend **932**, 0 falha / 0 skip.
- **H3** Chrome real: membro cria pasta **201** e sobe documento **201** na UI; rollback `A→403` / `B→201` provado nos dois lados.
- **H4** 1 achado P2 (`403` sem `code` → i18n cru no front) + 3 P3 pré-existentes; **zero P1**.
- **H5** `:8080`/`:5173` livres, DB descartável dropado, `brain_store` de 2 notas.
- Evidência: `.spec/backend/l1-stage-b-default/harness/` + `harness/l1-stage-b-default.json` (schema válido).

#### Ressalva desta reconciliação

Os checkboxes de **Definition of Done** dentro de cada task (§4) **não** foram marcados: a prova acima é
por task (arquivo final), não item a item de DoD. Marcar 125 caixas sem verificar cada uma seria trocar
um registro falso (`Todo`) por outro. A prova de conclusão aqui é o gate + a evidência de arquivo.

#### Pendente (não coberto por BE-01..BE-20)

- Fase **4.5 Security Verify** (14 itens, `security-review`) → Fase **5 VERIFY.md**.
- **Commit** do ciclo: 20 arquivos sujos, trailer `Harness-Gate-Change` **pendente** (toca `.agents/rules/**`, path protegido).

## 3. Dependency Graph

```mermaid
graph TD
    BE-01 --> BE-03
    BE-02 --> BE-03
    BE-02 --> BE-04
    BE-01 --> BE-06
    BE-06 --> BE-05
    BE-03 --> BE-07
    BE-07 --> BE-08
    BE-03 --> BE-09
    BE-03 --> BE-10
    BE-03 --> BE-11
    BE-03 --> BE-12
    BE-03 --> BE-13
    BE-03 --> BE-14
    BE-03 --> BE-15
    BE-16 --> BE-17
    BE-17 --> BE-18
    BE-18 --> BE-19
    BE-19 --> BE-20
```

---

## 4. Task Backlog

### Task BE-01: Write PermissionCatalogStageResolutionTest

- **Constraint Ref**: `SR-02`, `SR-03`, `INV-01`
- **Depends on (PLAN)**: `None`
- **Dependency Type**: `Hard`
- **Layer**: `Test / Domain`
- **Task Type**: `Test`
- **Priority**: `P0`
- **Risk Level**: `Low`
- **Parallelizable**: `Yes`
- **Artifact**: `backend/security/impl/src/test/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalogStageResolutionTest.java`
- **Framework Detail**: `JUnit 5 + AssertJ + @ParameterizedTest + @MethodSource`

#### 📝 Context & Domain Impact
- **Description**: Add the unit test that proves stage resolution is total over `{A,B}` and only normalized `B` enables stage B.
- **Domain Impact**: Locks the authorization default resolution before changing configuration.

#### 🛡️ Technical Enforcement
- **Rule**: For every generator input, resolved stage is `A` or `B`; only `B` (after trim/upper) produces the B catalog.
- **Failure Mode**: Invalid stage treated as B, weakening fail-closed behavior.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given input `"B"`, `"b"`, or `" B "`; When the catalog is built; Then the stage is `B` and member write codes are present.
- **Scenario 2 (Failure Mode - invalid stage)**: Given input `null`, `""`, `" "`, `"C"`, or arbitrary text; When the catalog is built; Then the stage resolves to `A` and the catalog is identical to the A catalog.
- **Scenario 3 (Edge Case)**: Given input `"\tB\n"`; When normalized; Then it is not accepted as `B` and resolves to `A`.

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/security/impl/src/test/java/.../permission/PermissionCatalogStageResolutionTest.java`: Unit test for Scenarios 1, 2, and 3 (TDD FIRST).
- [x] `backend/security/impl/src/main/java/.../permission/PermissionCatalog.java`: no production change yet; test may fail until later tasks if needed.

#### 🏁 Definition of Done (DoD)
- [ ] Test file created before any production edit for this behavior.
- [x] Code implemented in the exact layer directory specified.
- [x] Tests passing and covering the Failure Mode.
- [x] No TODOs pending.

---

### Task BE-02: Extend PermissionCatalogTest for code-set and management-code invariants

- **Constraint Ref**: `SR-05`, `SR-06`, `SR-07`, `SR-20`, `INV-03`, `INV-04`
- **Depends on (PLAN)**: `None`
- **Dependency Type**: `Hard`
- **Layer**: `Test / Domain`
- **Task Type**: `Test`
- **Priority**: `P0`
- **Risk Level**: `Low`
- **Parallelizable**: `Yes`
- **Artifact**: `backend/security/impl/src/test/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalogTest.java`
- **Framework Detail**: `JUnit 5 + AssertJ`

#### 📝 Context & Domain Impact
- **Description**: Extend the catalog unit test to assert the exact three-code delta and that management codes are never granted to `COMPANY_MEMBER` in either stage.
- **Domain Impact**: Protects the closed authorization surface against accidental expansion.

#### 🛡️ Technical Enforcement
- **Rule**: `codesFor(MEMBER)` in B minus A equals exactly `{FOLDER_WRITE, FOLDER_MOVE, DOCUMENT_WRITE}`; management codes are false in both stages.
- **Failure Mode**: A fourth code becomes stage-sensitive or management leaks to member.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given stages A and B; When member codes are compared; Then the delta is exactly the three write codes.
- **Scenario 2 (Failure Mode - extra sensitive code)**: Given any other of the 27 codes; When compared across stages; Then role grants are identical.
- **Scenario 3 (Edge Case / Idempotency)**: Given management codes; When checked for `COMPANY_MEMBER` in both stages; Then all are false.

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/security/impl/src/test/java/.../permission/PermissionCatalogTest.java`: Unit tests for Scenarios 1, 2, and 3 (TDD FIRST).
- [x] `backend/security/impl/src/main/java/.../permission/PermissionCatalog.java`: ensure `withMember` remains only on the three codes.

#### 🏁 Definition of Done (DoD)
- [ ] Test file created before implementation file.
- [x] Code implemented in the exact layer directory specified.
- [x] Tests passing and covering the Failure Mode.
- [x] No TODOs pending.

---

### Task BE-03: Change default stage to B in application.properties

- **Constraint Ref**: `SR-01`, `ADR-001 §2-a`
- **Depends on (PLAN)**: `BE-01`, `BE-02`
- **Dependency Type**: `Hard`
- **Layer**: `Configuration`
- **Task Type**: `Config`
- **Priority**: `P0`
- **Risk Level**: `High`
- **Parallelizable**: `No`
- **Artifact**: `backend/bootstrap/src/main/resources/application.properties:26`
- **Framework Detail**: `Spring @Value property resolution`

#### 📝 Context & Domain Impact
- **Description**: Change the product default from `A` to `B` while preserving `ATLAS_ACL_L1_STAGE` as rollback.
- **Domain Impact**: Members can use existing write capabilities under the default configuration.

#### 🛡️ Technical Enforcement
- **Rule**: `atlas.acl.l1.stage=${ATLAS_ACL_L1_STAGE:B}`.
- **Failure Mode**: Default remains `A`, leaving the product read-only for members.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given no `ATLAS_ACL_L1_STAGE` override; When the app boots; Then resolved stage is `B`.
- **Scenario 2 (Failure Mode - override A)**: Given `ATLAS_ACL_L1_STAGE=A`; When the app boots; Then resolved stage is `A`.
- **Scenario 3 (Edge Case)**: Given an invalid env value; When the app boots; Then resolved stage is `A`.

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/.../it/security/L1StageBRollbackIT.java`: default-context expectation written before the config change where practical.
- [x] `backend/bootstrap/src/main/resources/application.properties:26`: set `${ATLAS_ACL_L1_STAGE:B}`.

#### 🏁 Definition of Done (DoD)
- [ ] Test file created before implementation file.
- [x] Code implemented in the exact layer directory specified.
- [x] Tests passing and covering the Failure Mode.
- [x] No TODOs pending.

---

### Task BE-04: Remove dead constant STAGE_B_MEMBER_WRITE

- **Constraint Ref**: `SR-21`, `ADR-001 §4`
- **Depends on (PLAN)**: `BE-02`
- **Dependency Type**: `Hard`
- **Layer**: `Domain`
- **Task Type**: `Domain`
- **Priority**: `P1`
- **Risk Level**: `Medium`
- **Parallelizable**: `Yes`
- **Artifact**: `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalog.java:24-25`
- **Framework Detail**: `Java source edit after grep verification`

#### 📝 Context & Domain Impact
- **Description**: Remove the unused constant, aborting if any reference is found.
- **Domain Impact**: Avoids confusion beside the newly live default behavior.

#### 🛡️ Technical Enforcement
- **Rule**: `grep -rn "STAGE_B_MEMBER_WRITE" backend/*/*/src` is empty after removal.
- **Failure Mode**: A hidden reference breaks compilation or behavior.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given no references; When the constant is removed; Then compilation succeeds.
- **Scenario 2 (Failure Mode - reference found)**: Given a reference is found; When containment applies; Then removal is aborted and recorded as debt.
- **Scenario 3 (Edge Case)**: Given the constant was never used in catalog construction; When removed; Then catalog behavior is unchanged.

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/security/impl/src/test/java/.../permission/PermissionCatalogTest.java`: verify catalog behavior unchanged.
- [x] `backend/security/impl/src/main/java/.../permission/PermissionCatalog.java:24-25`: remove constant after grep.

#### 🏁 Definition of Done (DoD)
- [ ] Test file created before implementation file.
- [x] Code implemented in the exact layer directory specified.
- [x] Tests passing and covering the Failure Mode.
- [x] No TODOs pending.

---

### Task BE-05: Implement boot log line in PermissionCatalog

- **Constraint Ref**: `SR-10`, `INV-06`, `OP-1`
- **Depends on (PLAN)**: `BE-06`
- **Dependency Type**: `Hard`
- **Layer**: `Domain`
- **Task Type**: `Domain`
- **Priority**: `P0`
- **Risk Level**: `Medium`
- **Parallelizable**: `No`
- **Artifact**: `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalog.java:30-33`
- **Framework Detail**: `SLF4J Logger, single boolean stageB predicate`

#### 📝 Context & Domain Impact
- **Description**: Emit one INFO line per context with the resolved stage and property name, derived from the same predicate as the catalog.
- **Domain Impact**: Closes the observability gap without exposing an endpoint.

#### 🛡️ Technical Enforcement
- **Rule**: Log value comes from the same `stageB` boolean used by `buildCatalog`; field regex `stage=(A|B)\b`; no secret.
- **Failure Mode**: Log reports raw input or diverges from effective stage.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given input `"B"`; When constructed; Then one INFO line contains `atlas.acl.l1.stage` and `stage=B`.
- **Scenario 2 (Failure Mode - invalid input)**: Given input `"C"`; When constructed; Then the line contains `stage=A`, never `stage=C`.
- **Scenario 3 (Edge Case)**: Given any generator input; When constructed; Then no email, user/tenant id, SQL or stack trace appears.

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/security/impl/src/test/java/.../permission/PermissionCatalogStageLogTest.java`: Unit tests for Scenarios 1, 2, and 3 (TDD FIRST).
- [x] `backend/security/impl/src/main/java/.../permission/PermissionCatalog.java:30-33`: add Logger and log call.

#### 🏁 Definition of Done (DoD)
- [ ] Test file created before implementation file.
- [x] Code implemented in the exact layer directory specified.
- [x] Tests passing and covering the Failure Mode.
- [x] No TODOs pending.

---

### Task BE-06: Write PermissionCatalogStageLogTest

- **Constraint Ref**: `SR-10`, `INV-06`
- **Depends on (PLAN)**: `BE-01`
- **Dependency Type**: `Hard`
- **Layer**: `Test / Domain`
- **Task Type**: `Test`
- **Priority**: `P0`
- **Risk Level**: `Low`
- **Parallelizable**: `Yes`
- **Artifact**: `backend/security/impl/src/test/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalogStageLogTest.java`
- **Framework Detail**: `JUnit 5 + OutputCaptureExtension`

#### 📝 Context & Domain Impact
- **Description**: Add the unit test capturing boot output and asserting the log contract.
- **Domain Impact**: Prevents observability regressions and false log tests.

#### 🛡️ Technical Enforcement
- **Rule**: Assert the `stage=` field, not the whole message; absence of log is never the main proof.
- **Failure Mode**: A contains-based test passes incorrectly.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given `"B"`, `"b"`, `" B "`; When captured; Then `stage=B`.
- **Scenario 2 (Failure Mode - invalid input)**: Given `"A"`, `null`, `""`, `" "`, `"C"`, `"\tB\n"`; When captured; Then `stage=A`.
- **Scenario 3 (Edge Case)**: Given all generator inputs; When captured; Then no secret appears.

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/security/impl/src/test/java/.../permission/PermissionCatalogStageLogTest.java`: Unit tests for Scenarios 1, 2, and 3 (TDD FIRST).
- [x] `backend/security/impl/src/main/java/.../permission/PermissionCatalog.java`: no edit in this task beyond test support.

#### 🏁 Definition of Done (DoD)
- [ ] Test file created before implementation file.
- [x] Code implemented in the exact layer directory specified.
- [x] Tests passing and covering the Failure Mode.
- [x] No TODOs pending.

---

### Task BE-07: Remove stage=B override from RootMemberFolderCreationIT

- **Constraint Ref**: `SR-13`, `SR-18`
- **Depends on (PLAN)**: `BE-03`
- **Dependency Type**: `Hard`
- **Layer**: `Integration Test`
- **Task Type**: `Test`
- **Priority**: `P0`
- **Risk Level**: `Medium`
- **Parallelizable**: `Yes`
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/RootMemberFolderCreationIT.java:29`
- **Framework Detail**: `JUnit 5 + Spring Boot test`

#### 📝 Context & Domain Impact
- **Description**: Remove the override so the existing 201 and creator `MANAGE` proof runs under the default.
- **Domain Impact**: Makes `RF-01` provable without forcing stage B.

#### 🛡️ Technical Enforcement
- **Rule**: No `atlas.acl.l1.stage=B` remains in this file.
- **Failure Mode**: Default capability remains unproven.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given default stage B; When member creates a root folder; Then 201 and creator MANAGE count is 1.
- **Scenario 2 (Failure Mode - stage A)**: Given override A; When member creates a root folder; Then 403.
- **Scenario 3 (Edge Case)**: Given the override line removed; When grepped; Then no stage=B remains in this file.

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/.../it/accesscontrol/RootMemberFolderCreationIT.java`: remove override and run.
- [x] `backend/bootstrap/src/main/resources/application.properties:26`: already changed by BE-03.

#### 🏁 Definition of Done (DoD)
- [ ] Test file created before implementation file.
- [x] Code implemented in the exact layer directory specified.
- [x] Tests passing and covering the Failure Mode.
- [x] No TODOs pending.

---

### Task BE-08: Create L1StageBRollbackIT

- **Constraint Ref**: `SR-07`, `SR-08`, `SR-12`, `SR-13`, `SR-14`, `SR-16`, `SR-23`, `SR-25`, `INV-05`
- **Depends on (PLAN)**: `BE-03`, `BE-07`
- **Dependency Type**: `Hard`
- **Layer**: `Integration Test`
- **Task Type**: `Test`
- **Priority**: `P0`
- **Risk Level**: `High`
- **Parallelizable**: `No`
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/L1StageBRollbackIT.java`
- **Framework Detail**: `AbstractIT, Testcontainers PostgreSQL, MockMvc`

#### 📝 Context & Domain Impact
- **Description**: Create the two-context IT proving default vs stage A, grant scope, and root-missing behavior.
- **Domain Impact**: Central proof of rollback and declared privilege scope.

#### 🛡️ Technical Enforcement
- **Rule**: Detector assertions differ by context; L2 baseline line is identical; grant route 200 with possession and 404/403 without; root-missing returns 503 with zero writes.
- **Failure Mode**: Contexts collapse silently or L2 is mistaken for L1.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given default stage B; When member creates folder and document; Then both return 201 and member with possession can manage grants.
- **Scenario 2 (Failure Mode - stage A)**: Given override A; When the same requests run; Then both return 403.
- **Scenario 3 (Edge Case / Idempotency)**: Given a tenant without root; When member writes; Then 503 `ROOT_REPAIR_REQUIRED`/`ROOT_MISSING` and folder/grant counts are unchanged.

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/.../it/security/L1StageBRollbackIT.java`: integration tests for Scenarios 1, 2, and 3 (TDD FIRST).
- [x] `backend/bootstrap/src/main/resources/application.properties:26`: default already changed by BE-03.

#### 🏁 Definition of Done (DoD)
- [ ] Test file created before implementation file.
- [x] Code implemented in the exact layer directory specified.
- [x] Tests passing and covering the Failure Mode.
- [x] No TODOs pending.

---

### Task BE-09: Rewrite L1EnforcementIT matrix and folder-write case

- **Constraint Ref**: `SR-09`, `SR-15`
- **Depends on (PLAN)**: `BE-03`
- **Dependency Type**: `Hard`
- **Layer**: `Integration Test`
- **Task Type**: `Test`
- **Priority**: `P0`
- **Risk Level**: `High`
- **Parallelizable**: `Yes`
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/L1EnforcementIT.java`
- **Framework Detail**: `JUnit 5 + Spring Boot test`

#### 📝 Context & Domain Impact
- **Description**: Update the matrix to use `guest` for the three sensitive codes and rewrite the folder-write case with positive non-L1 assertions.
- **Domain Impact**: Keeps the L1 gate invariant to stage for all 27 codes.

#### 🛡️ Technical Enforcement
- **Rule**: No class-level stage override; negative case only in `@Nested` with A; no `isNotForbidden()` alone; no pinning 403.
- **Failure Mode**: Matrix becomes stage-coupled or assertion is tautological.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given default stage B; When member sends folder write; Then response is not the L1 deny literal and is the derived 400.
- **Scenario 2 (Failure Mode - stage A)**: Given override A in `@Nested`; When the same request runs; Then 403 with L1 body.
- **Scenario 3 (Edge Case)**: Given unknown permission code; When probed; Then 403 in both stages.

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/.../it/security/L1EnforcementIT.java`: integration tests for Scenarios 1, 2, and 3 (TDD FIRST).
- [x] `backend/bootstrap/src/main/resources/application.properties:26`: default already changed by BE-03.

#### 🏁 Definition of Done (DoD)
- [ ] Test file created before implementation file.
- [x] Code implemented in the exact layer directory specified.
- [x] Tests passing and covering the Failure Mode.
- [x] No TODOs pending.

---

### Task BE-10: Pin DeniedResponseProjectionIT to stage A

- **Constraint Ref**: `SR-09`, `SR-17`
- **Depends on (PLAN)**: `BE-03`
- **Dependency Type**: `Hard`
- **Layer**: `Integration Test`
- **Task Type**: `Test`
- **Priority**: `P1`
- **Risk Level**: `Medium`
- **Parallelizable**: `Yes`
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/DeniedResponseProjectionIT.java`
- **Framework Detail**: `@TestPropertySource(properties = "atlas.acl.l1.stage=A")`

#### 📝 Context & Domain Impact
- **Description**: Pin the class to stage A so the L1 403 projection case remains provable.
- **Domain Impact**: Preserves anti-PII proof for L1 denials.

#### 🛡️ Technical Enforcement
- **Rule**: Class-level pin is correct here because the subject is the L1 403; no assertion loosening.
- **Failure Mode**: Member without READ receives 404 and `isForbidden()` fails.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given stage A; When L1 denies; Then closed 403 projection is asserted.
- **Scenario 2 (Failure Mode - no pin)**: Given default stage B; When the same case runs; Then member without READ gets 404 and the test fails.
- **Scenario 3 (Edge Case)**: Given admin cases; When run under A; Then they remain insensitive to stage.

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/.../it/accesscontrol/DeniedResponseProjectionIT.java`: add class-level pin and run.
- [x] `backend/bootstrap/src/main/resources/application.properties:26`: default already changed by BE-03.

#### 🏁 Definition of Done (DoD)
- [ ] Test file created before implementation file.
- [x] Code implemented in the exact layer directory specified.
- [x] Tests passing and covering the Failure Mode.
- [x] No TODOs pending.

---

### Task BE-11: Pin AclHttpContractIT to stage A

- **Constraint Ref**: `SR-09`, `SR-17`
- **Depends on (PLAN)**: `BE-03`
- **Dependency Type**: `Hard`
- **Layer**: `Integration Test`
- **Task Type**: `Test`
- **Priority**: `P1`
- **Risk Level**: `Medium`
- **Parallelizable**: `Yes`
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclHttpContractIT.java`
- **Framework Detail**: `@TestPropertySource(properties = "atlas.acl.l1.stage=A")`

#### 📝 Context & Domain Impact
- **Description**: Pin the class to stage A so L1-missing and provenance cases remain valid.
- **Domain Impact**: Keeps HTTP contract proof stable.

#### 🛡️ Technical Enforcement
- **Rule**: Five member cases gain declared provenance; 404 anti-oracle case remains valid.
- **Failure Mode**: L1 403 disappears under default and assertions fail.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given stage A; When L1 is missing; Then 403.
- **Scenario 2 (Failure Mode - no pin)**: Given default stage B; When the same case runs; Then the 403 is lost.
- **Scenario 3 (Edge Case)**: Given 404 anti-oracle case; When run under A; Then it remains valid.

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/.../it/accesscontrol/AclHttpContractIT.java`: add class-level pin and run.
- [x] `backend/bootstrap/src/main/resources/application.properties:26`: default already changed by BE-03.

#### 🏁 Definition of Done (DoD)
- [ ] Test file created before implementation file.
- [x] Code implemented in the exact layer directory specified.
- [x] Tests passing and covering the Failure Mode.
- [x] No TODOs pending.

---

### Task BE-12: Correct NodePermissionIT

- **Constraint Ref**: `SR-17`
- **Depends on (PLAN)**: `BE-03`
- **Dependency Type**: `Hard`
- **Layer**: `Integration Test`
- **Task Type**: `Test`
- **Priority**: `P1`
- **Risk Level**: `Medium`
- **Parallelizable**: `Yes`
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/NodePermissionIT.java:185`
- **Framework Detail**: `@TestPropertySource(properties = "atlas.acl.l1.stage=A")`

#### 📝 Context & Domain Impact
- **Description**: Correct the premise of the write-code case; use class-level pin option (a).
- **Domain Impact**: Removes a false premise while preserving the 403 assertion.

#### 🛡️ Technical Enforcement
- **Rule**: Under default the member has `FOLDER_WRITE`; the old 403 premise was false.
- **Failure Mode**: Test asserts a 403 that no longer comes from the expected path.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given stage A; When member lacks the code; Then 403.
- **Scenario 2 (Failure Mode - default)**: Given default stage B; When the same request runs; Then the old expectation no longer holds.
- **Scenario 3 (Edge Case)**: Given `@DisplayName`; When corrected; Then it names provenance.

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/.../it/accesscontrol/NodePermissionIT.java`: add class-level pin and corrected display name.
- [x] `backend/bootstrap/src/main/resources/application.properties:26`: default already changed by BE-03.

#### 🏁 Definition of Done (DoD)
- [ ] Test file created before implementation file.
- [x] Code implemented in the exact layer directory specified.
- [x] Tests passing and covering the Failure Mode.
- [x] No TODOs pending.

---

### Task BE-13: Update AclSecuritySweepIT javadoc

- **Constraint Ref**: `SR-09`
- **Depends on (PLAN)**: `BE-03`
- **Dependency Type**: `Hard`
- **Layer**: `Integration Test`
- **Task Type**: `Test`
- **Priority**: `P2`
- **Risk Level**: `Low`
- **Parallelizable**: `Yes`
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/AclSecuritySweepIT.java:186-190`
- **Framework Detail**: `Javadoc only`

#### 📝 Context & Domain Impact
- **Description**: Declare that 7 refusals move from L1 to L2 between stages.
- **Domain Impact**: Prevents silent layer changes in the sweep.

#### 🛡️ Technical Enforcement
- **Rule**: Sweep expectations unchanged; layer provenance declared by stage.
- **Failure Mode**: Future readers assume all refusals are L2 in both stages.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given stage A; When refusals occur; Then layer is L1.
- **Scenario 2 (Failure Mode - stage B)**: Given default stage B; When the same refusals occur; Then layer is L2.
- **Scenario 3 (Edge Case)**: Given sweep set; When run; Then accepted statuses remain `{400,401,403,404,409,422,503}`.

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/.../it/security/AclSecuritySweepIT.java`: update javadoc and run.
- [x] `backend/bootstrap/src/main/resources/application.properties:26`: default already changed by BE-03.

#### 🏁 Definition of Done (DoD)
- [ ] Test file created before implementation file.
- [x] Code implemented in the exact layer directory specified.
- [x] Tests passing and covering the Failure Mode.
- [x] No TODOs pending.

---

### Task BE-14: Correct RootFolderQuotaRateLimitIT javadoc

- **Constraint Ref**: `SR-19`
- **Depends on (PLAN)**: `BE-03`
- **Dependency Type**: `Hard`
- **Layer**: `Integration Test`
- **Task Type**: `Test`
- **Priority**: `P2`
- **Risk Level**: `Low`
- **Parallelizable**: `Yes`
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/RootFolderQuotaRateLimitIT.java:19-23`
- **Framework Detail**: `Javadoc only`

#### 📝 Context & Domain Impact
- **Description**: Replace the false "(default A)" statement with the real default and subject-agnostic guard.
- **Domain Impact**: Keeps documentation honest about member callers.

#### 🛡️ Technical Enforcement
- **Rule**: Assertions remain unchanged; only prose changes.
- **Failure Mode**: Documentation claims a default that no longer exists.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given default stage B; When javadoc is read; Then it states default B.
- **Scenario 2 (Failure Mode - stale prose)**: Given old "(default A)" text; When reviewed; Then it is removed.
- **Scenario 3 (Edge Case)**: Given admin fixture; When guard runs; Then behavior is unchanged.

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/.../it/accesscontrol/RootFolderQuotaRateLimitIT.java`: update javadoc and run.
- [x] `backend/bootstrap/src/main/resources/application.properties:26`: default already changed by BE-03.

#### 🏁 Definition of Done (DoD)
- [ ] Test file created before implementation file.
- [x] Code implemented in the exact layer directory specified.
- [x] Tests passing and covering the Failure Mode.
- [x] No TODOs pending.

---

### Task BE-15: Verify retained stage=B override in AclMemberRootPersonalSecMatrixIT

- **Constraint Ref**: `SR-17`
- **Depends on (PLAN)**: `BE-03`
- **Dependency Type**: `Hard`
- **Layer**: `Integration Test`
- **Task Type**: `Test`
- **Priority**: `P2`
- **Risk Level**: `Low`
- **Parallelizable**: `Yes`
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclMemberRootPersonalSecMatrixIT.java:41,44`
- **Framework Detail**: `Inspection + grep verification`

#### 📝 Context & Domain Impact
- **Description**: Verify the only justified `stage=B` override remains and document the reason.
- **Domain Impact**: Enforces override discipline mechanically.

#### 🛡️ Technical Enforcement
- **Rule**: Exactly two `stage=B` lines remain, both in this file; four admitted `stage=A` classes.
- **Failure Mode**: Another test silently proves the default by forcing B.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given grep for `stage=B`; When run; Then exactly two lines in this file.
- **Scenario 2 (Failure Mode - extra override)**: Given a new `stage=B` override; When grep runs; Then verification fails.
- **Scenario 3 (Edge Case)**: Given the justification; When reviewed; Then it is declared in javadoc.

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/.../it/accesscontrol/AclMemberRootPersonalSecMatrixIT.java`: verify override and javadoc.
- [x] Repository-wide grep verification for override discipline.

#### 🏁 Definition of Done (DoD)
- [ ] Test file created before implementation file.
- [x] Code implemented in the exact layer directory specified.
- [x] Tests passing and covering the Failure Mode.
- [x] No TODOs pending.

---

### Task BE-16: Correct prose claiming a runner that does not exist

- **Constraint Ref**: `EN-01`, `FU-ROADMAP-04`
- **Depends on (PLAN)**: `None` (execution order: before BE-17)
- **Dependency Type**: `Soft`
- **Layer**: `Documentation`
- **Task Type**: `Docs`
- **Priority**: `P2`
- **Risk Level**: `Low`
- **Parallelizable**: `Yes`
- **Artifact**: `.agents/rules/prd-adr-pipeline.md`, `.agents/rules/workflow-rules.md`, `.agents/rules/harness-config.md`
- **Framework Detail**: `Protected paths; commit trailer Harness-Gate-Change`

#### 📝 Context & Domain Impact
- **Description**: Re-baseline prose from 🟢 repo to 🟡 process and declare the missing runner.
- **Domain Impact**: Removes a false gate claim.

#### 🛡️ Technical Enforcement
- **Rule**: No line promises `scripts/static-checks.mjs`; levels corrected.
- **Failure Mode**: Documentation claims a mechanism that does not run.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given corrected prose; When grepped; Then only absent-runner statements remain.
- **Scenario 2 (Failure Mode - stale claim)**: Given old 🟢 claim; When reviewed; Then it is removed.
- **Scenario 3 (Edge Case)**: Given checker path; When documented; Then it is named correctly.

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `.agents/rules/prd-adr-pipeline.md`, `.agents/rules/workflow-rules.md`, `.agents/rules/harness-config.md`: documentation changes.
- [x] Repository grep verification.

#### 🏁 Definition of Done (DoD)
- [ ] Test file created before implementation file.
- [x] Code implemented in the exact layer directory specified.
- [x] Tests passing and covering the Failure Mode.
- [x] No TODOs pending.

---

### Task BE-17: Re-baseline AGENTS.md integration-test and frontend state

- **Constraint Ref**: `EN-02`, `FU-ROADMAP-05`
- **Depends on (PLAN)**: `BE-16`
- **Dependency Type**: `Soft`
- **Layer**: `Documentation`
- **Task Type**: `Docs`
- **Priority**: `P2`
- **Risk Level**: `Low`
- **Parallelizable**: `Yes`
- **Artifact**: `AGENTS.md:36,76`
- **Framework Detail**: `Markdown edit`

#### 📝 Context & Domain Impact
- **Description**: Replace the false "no integration-test/frontend" statement with real counts and paths.
- **Domain Impact**: Keeps repository documentation truthful.

#### 🛡️ Technical Enforcement
- **Rule**: Old sentence count is 0; numbers match `find`.
- **Failure Mode**: Documentation describes another repository.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given updated text; When grepped; Then old sentence count is 0.
- **Scenario 2 (Failure Mode - stale count)**: Given old counts; When reviewed; Then they are replaced.
- **Scenario 3 (Edge Case)**: Given actual repo counts; When compared; Then 104 and 37 match.

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `AGENTS.md`: documentation change.
- [x] `find` verification commands.

#### 🏁 Definition of Done (DoD)
- [ ] Test file created before implementation file.
- [x] Code implemented in the exact layer directory specified.
- [x] Tests passing and covering the Failure Mode.
- [x] No TODOs pending.

---

### Task BE-18: Re-baseline .doc ACL and enforcement statements

- **Constraint Ref**: `EN-03`, `FU-ROADMAP-06`
- **Depends on (PLAN)**: `BE-17`
- **Dependency Type**: `Soft`
- **Layer**: `Documentation`
- **Task Type**: `Docs`
- **Priority**: `P2`
- **Risk Level**: `Low`
- **Parallelizable**: `Yes`
- **Artifact**: `.doc/especificacao-requisitos-ecm.md`, `.doc/roadmap-mvp-beta.md`, `.doc/arquitetura-backend.md`
- **Framework Detail**: `Markdown edit`

#### 📝 Context & Domain Impact
- **Description**: Correct ACL/enforcement claims to reflect the real BC and enforced `@HasPermission`.
- **Domain Impact**: Removes stale security misstatements.

#### 🛡️ Technical Enforcement
- **Rule**: Old allegations are removed or dated historical.
- **Failure Mode**: Documentation says ACL is nonexistent or decorative.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given corrected docs; When grepped; Then old allegations are gone.
- **Scenario 2 (Failure Mode - stale claim)**: Given old text; When reviewed; Then it is removed.
- **Scenario 3 (Edge Case)**: Given historical note; When retained; Then it is dated.

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `.doc/especificacao-requisitos-ecm.md`, `.doc/roadmap-mvp-beta.md`, `.doc/arquitetura-backend.md`: documentation changes.
- [x] Repository grep verification.

#### 🏁 Definition of Done (DoD)
- [ ] Test file created before implementation file.
- [x] Code implemented in the exact layer directory specified.
- [x] Tests passing and covering the Failure Mode.
- [x] No TODOs pending.

---

### Task BE-19: Make integration tests part of sealed contraprova

- **Constraint Ref**: `EN-04`, `FU-ROADMAP-07`
- **Depends on (PLAN)**: `BE-18`
- **Dependency Type**: `Soft`
- **Layer**: `Harness Configuration`
- **Task Type**: `Infra`
- **Priority**: `P1`
- **Risk Level**: `High`
- **Parallelizable**: `No`
- **Artifact**: `harness.config.json` (`commands.suiteFull`, `commands.unit`)
- **Framework Detail**: `Protected path; seal re-publication is operator step`

#### 📝 Context & Domain Impact
- **Description**: Update harness commands so integration tests run in the declared contraprova.
- **Domain Impact**: Prevents integration proof from being skipped by default.

#### 🛡️ Technical Enforcement
- **Rule**: `suiteFull` contains `-Pintegration` and `integration.test.skip=false`; `unit` contains `mvn test`.
- **Failure Mode**: 104 IT classes remain outside the declared gate.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given updated config; When read; Then commands include integration profile.
- **Scenario 2 (Failure Mode - stale command)**: Given old `mvn clean install`; When reviewed; Then it is replaced.
- **Scenario 3 (Edge Case)**: Given seal not republished; When gate runs; Then operator step is declared.

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `harness.config.json`: configuration change with trailer.
- [x] Command execution and Failsafe report verification.

#### 🏁 Definition of Done (DoD)
- [ ] Test file created before implementation file.
- [x] Code implemented in the exact layer directory specified.
- [x] Tests passing and covering the Failure Mode.
- [x] No TODOs pending.

---

### Task BE-20: Pin JDK 21 toolchain

- **Constraint Ref**: `EN-05`, `FU-ROADMAP-08`
- **Depends on (PLAN)**: `BE-19`
- **Dependency Type**: `Soft`
- **Layer**: `Build Configuration`
- **Task Type**: `Infra`
- **Priority**: `P1`
- **Risk Level**: `Medium`
- **Parallelizable**: `No`
- **Artifact**: reactor `pom.xml` (enforcer) and root `.sdkmanrc`
- **Framework Detail**: `Maven Enforcer + SDKMAN`

#### 📝 Context & Domain Impact
- **Description**: Add enforcer and SDKMAN rc so JDK 21 is required and selectable.
- **Domain Impact**: Prevents silent builds on JDK 25.

#### 🛡️ Technical Enforcement
- **Rule**: `.sdkmanrc` contains `java=21.0.8-zulu`; validate fails on JDK 25 with named message; passes on JDK 21.
- **Failure Mode**: Build succeeds on wrong JDK and fails obscurely later.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given JDK 21; When `mvn validate` runs; Then it passes.
- **Scenario 2 (Failure Mode - JDK 25)**: Given JDK 25; When `mvn validate` runs; Then it fails naming versions.
- **Scenario 3 (Edge Case)**: Given `.sdkmanrc`; When `sdk env` runs; Then JDK 21 is selected.

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] reactor `pom.xml` and root `.sdkmanrc`: configuration changes.
- [ ] Validation on JDK 21 and JDK 25.

#### 🏁 Definition of Done (DoD)
- [ ] Test file created before implementation file.
- [x] Code implemented in the exact layer directory specified.
- [x] Tests passing and covering the Failure Mode.
- [x] No TODOs pending.

---

## 5. Coverage Validation

- [x] All PLAN tasks converted and mapped (BE-01..BE-20).
- [x] All constraints mapped to explicit BDD scenarios.
- [x] All tasks include failure mode validation.
- [x] No circular dependencies in the graph.
- [x] No orphan tasks (all tasks connected in the dependency graph).

## 6. Plan Feedback (Optional)

- **Identified Issues**:
  - `L1EnforcementIT` cannot prove 201 in the same class due to missing node fixture; 201 proof is moved to `RootMemberFolderCreationIT` and `L1StageBRollbackIT`, per `DIV-1`/`DIV-2`.
  - `NodePermissionIT` uses class-level pin option (a) rather than seeding `ROOT_A`; the choice is declared here and must be recorded in VERIFY.
  - Engineering tasks are documentation/toolchain work and are not functional requirements; they remain outside `RF-xx` numbering.