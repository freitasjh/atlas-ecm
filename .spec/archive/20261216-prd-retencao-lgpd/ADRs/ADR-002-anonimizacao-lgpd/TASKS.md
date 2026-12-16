# TASKS — ADR-002: LGPD — tombstone de app_user, trilha intacta e client_ip guardado (C-11)

> **Unidade**: ADR (sdd-compiler v2, modo `tasks-from-adr`). Sem `PLAN.md` — fonte é `SPEC.md` deste ADR + `ADR.md` (interface congelada §3) + decisões do lead **D-A..D-K** (SPEC §§5.2, 6.2, 6.3, 6.4, 7.3, RF-01/RF-09, §9, §12).
> **Origem**: `.spec/prd/prd-retencao-lgpd/ADRs/ADR-002-anonimizacao-lgpd/SPEC.md` (RF-01..RF-10, NFR-01..NFR-04, CA-01..CA-07)
> **Depende de**: ADR-001 mergeado **com o fix do SPEC dele aplicado** — contrato consumido **por nome exato**: migration `V20261218001` (`retention_purge_run` com `counts` estendido D-A + `erase_audit_client_ip_batch` + janela/tripé B1/B3), porta **`RetentionRunPort`** (`audit/api/service`: `createRun(RunKind, companyId, dryRun, requestedBy, confirmationHash, Map counts)` / `completeRun(runId, approvedBy, Map)` / `failRun(runId, approvedBy, failedStep, reason, Map)` / `rejectRun(runId, reason)` / `findRun(runId)` → `RetentionRunView`), executor **`RetentionBatchExecutor.eraseAuditIpWindow`** (REQUIRES_NEW + advisory lock `hashtext('atlas.retention.purge')`), código `RETENTION_PURGE` (29º do catálogo), ITs `RetentionPolicyIT`/`LegalHoldIT`/`RetentionPurgeJobIT` verdes. Nenhum nome interno do ADR-001 além destes é inventado aqui.
> **Branch planejada**: `adr/prd-retencao-lgpd/02-anonimizacao-lgpd` (1 ADR = 1 branch = 1 PR, merge humano).
> **Gate**: `./mvnw clean install` em `backend/` (JDK 21 `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu` + Docker) = `commands.suiteFull`.

## 1. Traceability Context

- **Layout vigente (por ADR)**: `Source ADR/SPEC`: `.spec/prd/prd-retencao-lgpd/ADRs/ADR-002-anonimizacao-lgpd/ADR.md` + `SPEC.md`
- **Goal**: tombstone LGPD de `app_user` (`ERASED` + guardas), trilha intacta, `client_ip` só na janela do ADR-001 (predicado duplo, `ip_rows` DISTINCT), confirmação dupla com hash + aritmética de progresso (D-D) em `retention_purge_run` via `RetentionRunPort` (`company_id=NULL`, `run_kind=ERASURE` — D-A/D-B), `USER_ERASE` (30º sequencial, `PLATFORM_ADMIN`-only) — provados por `UserStatusTest`, unit do serviço/portas/guardas/catálogo e `LgpdErasureIT` (a)–(g). **Zero** literais `AuditAction` novos (D-G).
- **Fora**: política/hold/purge/janela (ADR-001, consumidos), qualificação jurídica DPO (pendência, §3.6 do ADR), restore/RF32 e painel UI, qualquer DDL além de `V20261218002`, literais `USER_ERASURE_*` (removidos — D-G).

## 2. Sprint Summary

| Phase | Task ID | Type | Priority | Risk | Complexity | Est. (h) | Status |
|---|---|---|---|---|---|---|---|
| Phase 1 | `LG-001` | Domain | P0 | Medium | 2 | 1.5 | Todo |
| Phase 1 | `LG-002` | API | P0 | High | 3 | 2 | Todo |
| Phase 1 | `LG-003` | Infra | P0 | High | 5 | 2 | Todo |
| Phase 1 | `LG-004` | Infra | P0 | High | 5 | 2 | Todo |
| Phase 2 | `LG-005` | API | P0 | High | 3 | 2 | Todo |
| Phase 2 | `LG-006` | API | P0 | Medium | 2 | 1 | Todo |
| Phase 2 | `LG-007` | API | P0 | High | 3 | 2 | Todo |
| Phase 3 | `LG-008` | Test | P0 | High | 5 | 2 | Todo |
| Phase 3 | `LG-009` | Test | P0 | Medium | 3 | 1.5 | Todo |

> Estimativas ≤2h por task (congelado: nenhuma task >2h; o IT completo (a)–(g) foi dividido — `LG-008` cobre (a)–(e), `LG-009` cobre (f)–(g) + gate estático/suiteFull/deltas de docs). Total ≈ 16h.

## 3. Dependency Graph

```mermaid
graph TD
    LG-001 --> LG-002
    LG-001 --> LG-005
    LG-002 --> LG-007
    LG-003 --> LG-007
    LG-004 --> LG-003
    LG-004 --> LG-007
    LG-005 --> LG-008
    LG-006 --> LG-007
    LG-007 --> LG-008
    LG-008 --> LG-009
```

**Caminho crítico**: LG-001 → LG-002 → LG-007 → LG-008 → LG-009

> Nota de ordem: LG-004 (porta `audit/api` + janela `RetentionBatchExecutor`) **precede** o tombstone executável de LG-003 na prática — `UserErasureServiceImpl.execute` precisa da porta para completar o passo (ii); o `requestErasure` (passo de leitura) só precisa da contagem de LG-004. LG-001 (migration+enum) precede tudo que lê/grava `ERASED` via JPA.

---

## 4. Task Backlog

### LG-001 — Enum UserStatus.ERASED + migration V20261218002 (CHECK ck_app_user_status, descoberta nome-primeiro D-K)

- **Constraint Ref**: SPEC RF-01, CA-01; ADR-002 §3.1, §9
- **Depends on**: — (base)
- **Dependency Type**: Hard
- **Layer**: `identity/api` (enum) + `identity/dbupdate` (migration)
- **Task Type**: Domain
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: No (precede LG-002/LG-005)
- **Artifact**: `UserStatus.ERASED`; `V20261218002__app_user_erased_status.sql`
- **Framework Detail**: enum puro em `identity/api/.../domain/UserStatus.java` (sem deps); migration com bloco `DO` guardado por `pg_constraint` com descoberta **nome-primeiro** (`conname = 'app_user_status_check'`, o inline de `V20260903002:14`) + **fallback** `pg_get_constraintdef LIKE '%status IN%'` (D-K), drop + add `ck_app_user_status` com `'ERASED'`, idempotente, **sem UPDATE de dado**; namespace Flyway global (`V20261218001` é do ADR-001 no `audit`)

#### 📝 Context & Domain Impact
- **Description**: `UserStatus` hoje tem {ACTIVE, INVITED, BLOCKED_GLOBAL}; sem `ERASED`, ler a linha tombstonada via `@Enumerated(STRING)` explode em runtime. A prova do CHECK é o `LgpdErasureIT` (b) (assert textual sobre `pg_get_constraintdef`) — **`SchemaAlignmentTest` não é prova** (não cobre enum/constraint, D-I); ele roda só como regressão geral no gate LG-009.
- **Domain Impact**: estado terminal explícito e auditável, distinto de bloqueio administrável; destrava LG-002/LG-005 (JPA lê/grava `ERASED`).

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: enum e migration entregam **juntos**; nunca editar `V20260903002` aplicada; constraint sempre nomeado (`ck_app_user_status`), nunca gerado; descoberta nome-primeiro com fallback (nunca só `LIKE`).
- **Failure Mode**: migration sem enum = boot explode ao ler titular erased; enum sem migration = UPDATE viola CHECK; descoberta só-textual quebra se outro CHECK casar o `LIKE` primeiro.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: pin + CHECK com ERASED
  - **Given** enum com `ERASED` e migration aplicada via Flyway
  - **When** `UserStatusTest` roda e `SELECT status FROM app_user` lê linha `ERASED` via JPA
  - **Then** pin exato de 4 valores verde; leitura via `UserStatus.ERASED` sem exceção (a afirmação textual do CHECK é do IT (b) — LG-008)
- **Scenario 2 (Failure Mode - idempotência)**: reaplicação não quebra
  - **Given** migration já aplicada (re-run em dev)
  - **When** bloco `DO` roda de novo
  - **Then** guard `NOT EXISTS ck_app_user_status` pula; nenhum erro, nenhum dado alterado
- **Scenario 3 (Edge)**: nenhum dado nasce erased
  - **Given** fixture pré-existente com `BLOCKED_GLOBAL`/`ACTIVE`
  - **When** migration roda
  - **Then** 0 linhas mudam de status (sem UPDATE de dado)

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/identity/api/src/test/java/br/com/fusionlf/ecm/identity/api/domain/UserStatusTest.java`: pin exato {ACTIVE, INVITED, BLOCKED_GLOBAL, ERASED} — **antes** do enum (vermelho até LG-001).
- [x] `backend/identity/api/src/main/java/br/com/fusionlf/ecm/identity/api/domain/UserStatus.java`: adicionar `ERASED`.
- [x] `backend/identity/dbupdate/src/main/resources/db/migration/identity/V20261218002__app_user_erased_status.sql`: bloco `DO` de §6.1 da SPEC (descoberta nome-primeiro `app_user_status_check` + fallback `LIKE`, drop do inline + add nomeado, guard de idempotência).
- [x] `./mvnw -pl identity/api -am test`: verde. (Prova `pg_get_constraintdef` do CHECK: `LgpdErasureIT` (b) em LG-008 — **sem** `SchemaAlignmentTest` como prova, D-I.)

#### 🏁 Definition of Done (DoD)
- [x] Unit pin verde; bloco `DO` nome-primeiro presente; reaplicação provada sem erro.

---

### LG-002 — Porta UserErasureService (identity/api): requestErasure/execute + hash canônico

- **Constraint Ref**: SPEC RF-02, RF-04; ADR-002 §3.1, §3.5
- **Depends on**: LG-001
- **Dependency Type**: Hard
- **Layer**: `identity/api`
- **Task Type**: API
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `UserErasureService`, `ErasurePreview`, `ErasureResult`, exceções `ErasureRunNotFoundException`/`SameAdminException`/`ErasureHashMismatchException`/`ErasureIpPartialException` em `identity/api/.../service/` + `.../exception/`
- **Framework Detail**: tipos puros (sem JPA/Spring no `api`); `requestErasure(userId, requestedBy)` cria o run **dry** via `RetentionRunPort` e devolve o preview (o javadoc "preview never writes" está **morto** — §6.2); `execute(runId, confirmedBy)` — **sem** `userId` (recuperado do run via `findRun().counts.subject_user_id`); hash canônico congelado (§6.3 da SPEC: `v1|user=…|byActor=…|byMembership=…|ip=…|memberships=…`, SHA-256 hex 64) como método `static` da porta ou VO — **nunca** lógica de negócio no web

#### 📝 Context & Domain Impact
- **Description**: congela o contrato do tombstone: `requestErasure` devolve contagens + hash e persiste **só** o run dry; `execute` valida/confirma, tombstona (ou skip se já erased) e devolve o resultado com `status`. O web (LG-007) só traduz REST ↔ porta.
- **Domain Impact**: todo chamador futuro depende só desta porta; o hash é a forma que o 2º confirma.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: `identity/api` puro — zero JPA/framework; nenhum campo de email/nome original nos records de retorno (preview/result carregam só ids/contagens/hash/status).
- **Failure Mode**: record vazando PII original vira log/resposta por acidente.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: hash estável
  - **Given** contagens fixas (5/3/2/4) e `userId`
  - **When** `ErasurePreview` é montado / hash computado duas vezes
  - **Then** mesmo hash de 64 hex nas duas computações (canônico determinístico)
- **Scenario 2 (Failure Mode - contrato)**: retorno sem PII + execute sem userId
  - **Given** revisão da API
  - **When** `grep -i email|name` nos records da porta e assinatura de `execute` inspecionada
  - **Then** 0 campos de dado original; `execute(UUID runId, UUID confirmedBy)` — **nenhum** parâmetro `userId`
- **Scenario 3 (Edge)**: já-erased sinalizado
  - **Given** titular `ERASED`
  - **When** preview é montado
  - **Then** `alreadyErased=true` e contagens lidas (execute será skip registrado)

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/identity/api/src/test/java/br/com/fusionlf/ecm/identity/api/service/ErasureHashTest.java`: hash canônico (estabilidade, sensibilidade a cada contagem, formato 64 hex) — **antes** da porta.
- [x] `backend/identity/api/src/main/java/br/com/fusionlf/ecm/identity/api/service/UserErasureService.java` + `ErasurePreview.java` + `ErasureResult.java` + exceções em `.../exception/`: interface + records congelados de §6.2; helper `confirmationHash(...)` estático.
- [x] `./mvnw -pl identity/api -am test`: verde.

#### 🏁 Definition of Done (DoD)
- [x] Unit do hash verde; API sem campos de PII original; `execute` sem `userId`.

---

### LG-003 — Impl UserErasureServiceImpl (orquestrador não-transacional) + UserTombstoneWriter (identity/impl)

- **Constraint Ref**: SPEC RF-02, RF-04, RF-09, NFR-01; ADR-002 §3.1, §3.5 (D-F tx separation, D-D aritmética, D-A/D-B run port)
- **Depends on**: LG-002, LG-004 (portas audit para contagem/janela; `RetentionRunPort` do ADR-001)
- **Dependency Type**: Hard
- **Layer**: `identity/impl`
- **Task Type**: Infra
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `UserErasureServiceImpl` (orquestrador **sem** `@Transactional`) + `UserTombstoneWriter` (`@Transactional(REQUIRED)`) em `identity/impl/.../service/` + fake `UserErasureFake` se necessário (padrão `CompanyUserFake`)
- **Framework Detail**: tombstone **só** via `UserTombstoneWriter.tombstone(userId)` (tx própria **commitada** antes da janela — D-F); run só via `RetentionRunPort` (`audit/api`, D-B): `createRun("ERASURE", null, true, …)` no request, `findRun` no confirm, `completeRun`/`failRun(runId, "CLIENT_IP", …)`/`rejectRun` nas transições; contagem/IP só via `AuditErasurePort` (LG-004); nunca chama função SQL direto; log só com `userId`+contagens+`runId`; **zero** `AuditRecorder`/`AuditAction` neste fluxo (D-G)

#### 📝 Context & Domain Impact
- **Description**: `execute(runId, confirmedBy)` carrega o titular do run (`findRun().counts.subject_user_id` — D-A), valida_actor/hash pela aritmética D-D (`remaining <= preview ip_rows` ∧ `preview − remaining == client_ip_erased` registrado ∧ demais contagens iguais), tombstona via `UserTombstoneWriter` (já-`ERASED` ⇒ **skip**, branch de retomada), depois chama `AuditErasurePort.eraseClientIp(userId, memberships)` e fecha com `completeRun` (sucesso) ou `failRun(CLIENT_IP)` com o progresso acumulado (falha parcial ⇒ `ErasureIpPartialException` com `erasedSoFar`). `requestErasure` lê contagens e grava o run dry com as chaves D-A (`client_ip_erased=0`, `confirmed_snapshot=false`).
- **Domain Impact**: é o ponto único da orquestração de erasure; `audit/impl` nunca escreve `app_user`; o orquestrador **nunca** abre tx ambiente (senão a janela/IP na mesma tx desfaz o tombstone).

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: orquestrador **não-transacional**; tombstone-commita → janela/IP **sempre** separadas (D-F); falha no IP não desfaz o tombstone; progresso `client_ip_erased` persistido em `failRun` (D-D); nunca logar email/nome original; nunca DELETE de `app_user`/`company_user`; run desconhecido no confirm ⇒ `ErasureRunNotFoundException` **sem** `rejectRun` (D-E).
- **Failure Mode**: janela na mesma tx do tombstone = rollback apaga o tombstone (perda silenciosa) ou deixa IP sem run; aceitar drift ≠ progresso = confirmar contagens nunca pedidas.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: tombstone campo a campo + janela
  - **Given** titular `ACTIVE` com email/nome/username/senha reais (fake repo), run dry válido
  - **When** `execute(runId, B)` roda com hash válido
  - **Then** 6 campos conforme §3.1 do ADR (email formato, username NULL, name literal exato, password NULL, status ERASED, id igual) via `UserTombstoneWriter`; `company_user` intocado; `completeRun` chamado com counts finais
- **Scenario 2 (Failure Mode - retomada D-D)**: IP falha parcial, tombstone fica, re-confirm retoma
  - **Given** `AuditErasurePort.eraseClientIp` lançando falha parcial com `erasedSoFar=4` (preview `ip_rows=10`)
  - **When** `execute` roda, e depois roda de novo com o run `FAILED`
  - **Then** 1ª: tombstone commitado; `failRun(CLIENT_IP)` com `client_ip_erased=4`; exceção `ErasureIpPartialException`. 2ª: revalidação aceita (`remaining=6 <= 10` ∧ `10−6=4 == registrado`); tombstone **skip**; IP restante executado; `completeRun`
- **Scenario 3 (Edge)**: same-admin / hash / run desconhecido / já-erased
  - **Given** (a) confirmador == solicitante; (b) drift real (`remaining=9`, registrado `0`); (c) `runId` inexistente; (d) titular já `ERASED`
  - **When** `execute` roda em cada caso
  - **Then** (a) `SameAdminException` + `rejectRun(SAME_ADMIN)`, zero escrita; (b) `ErasureHashMismatchException` + `rejectRun(HASH_MISMATCH)`; (c) `ErasureRunNotFoundException`, **nenhum** `rejectRun`; (d) skip no tombstone, janela do restante, `completeRun`; log só `userId`/contagens/`runId` em todos

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/identity/impl/src/test/java/br/com/fusionlf/ecm/identity/impl/service/UserErasureServiceImplTest.java`: unit com fakes (cenários 1–3 + aritmética D-D) — **antes** do impl.
- [x] `backend/identity/impl/src/main/java/br/com/fusionlf/ecm/identity/impl/service/UserErasureServiceImpl.java`: implementar (construtor com `UserRepository` + `CompanyUserRepository` + `AuditErasurePort` + `RetentionRunPort`; **sem** `@Transactional` na classe; sem Lombok).
- [x] `backend/identity/impl/src/main/java/br/com/fusionlf/ecm/identity/impl/service/UserTombstoneWriter.java`: `@Transactional(REQUIRED)` tombstone campo a campo (já-`ERASED` ⇒ skip sem UPDATE).
- [x] `./mvnw -pl identity/impl -am test`: verde.

#### 🏁 Definition of Done (DoD)
- [x] Unit verde cobrindo os 3 cenários (+ aritmética D-D); orquestrador sem `@Transactional`; nenhum log com email/nome original.

---

### LG-004 — Porta AuditErasurePort (audit/api) + impl na janela via RetentionBatchExecutor (audit/impl)

- **Constraint Ref**: SPEC RF-03, RF-05; ADR-002 §3.3 (B1/B3, predicado duplo) (D-C: sem params de run; DISTINCT; lista vazia)
- **Depends on**: contrato ADR-001 (`erase_audit_client_ip_batch` + janela `RetentionBatchExecutor.eraseAuditIpWindow` + `retention_purge_run` por nome — `RetentionRunPort` é consumido de `identity/impl`, **não** desta porta)
- **Dependency Type**: Hard
- **Layer**: `audit/api` (porta) + `audit/impl` (impl)
- **Task Type**: Infra
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No (bloqueia LG-003 completo)
- **Artifact**: `AuditErasurePort` + `ErasureCounts` em `audit/api/.../service/`; `AuditErasurePortImpl` em `audit/impl/.../service/`
- **Framework Detail**: `countForTitular` read-only (COUNT agregado por `actor_user_id` e por `actor_company_user_id IN (…)`, `ip_rows` = `COUNT(DISTINCT event_id WHERE client_ip NOT NULL AND predicado duplo)` — D-C; JPQL parametrizada); `eraseClientIp(actorUserId, actorCompanyUserIds)` — **sem** `runId/requestedBy/approvedBy` — delega a `RetentionBatchExecutor.eraseAuditIpWindow` (REQUIRES_NEW + advisory lock `hashtext('atlas.retention.purge')` do ADR-001) que chama `erase_audit_client_ip_batch` (SELECT materializa ids → UPDATE em statement separado B3; tripé B1; sem re-REVOKE); `batchLimit` é interno ao impl; falha parcial propaga `AuditErasureException.erasedSoFar`; lista vazia ⇒ predicado actor-only (ANY vazio = false-safe, testado)

#### 📝 Context & Domain Impact
- **Description**: é a única ponte `identity → audit` do erasure. `identity/impl` já depende de `audit/api` (`pom.xml:59`) — direção permitida; `audit/api` não depende de `identity/*` (acíclico verificado). A contagem alimenta o hash do request; o erase só existe dentro da janela (o run é criado/commitado antes, pelo `RetentionRunPort` consumido em `identity/impl` — LG-003).
- **Domain Impact**: `client_ip` nunca é zerado por caminho de aplicação fora da janela; predicado duplo cobre evento com ator global NULL + membership erased; `ip_rows` DISTINCT impede hash inflado por sobreposição de ramos.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: nenhum UPDATE em `audit_event` fora da janela; nunca `DELETE … USING (SELECT …)`/`UPDATE … FROM` no mesmo statement (B3); nunca dono sob REVOKE (B1); predicado **duplo** sempre (nunca só `actor_user_id`); nunca params de run nesta porta (ciclo de vida é do `RetentionRunPort`).
- **Failure Mode**: erase fora da janela viola trigger P0001/REVOKE 42501 em prod; predicado simples deixa vazar IP de evento membership-only; `runId` nesta porta mistura ciclo de vida com lote.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: contagem DISTINCT + erase na janela
  - **Given** eventos com (a) `actor_user_id`=titular **e** `actor_company_user_id`∈memberships, (b) `actor_user_id` NULL + membership, (c) outro titular
  - **When** `countForTitular` roda e depois `eraseClientIp` dentro da janela
  - **Then** `ip_rows` conta (a) **uma vez** (DISTINCT); informacionais contam (a)+(b) com sobreposição permitida; pós-erase (a)(b) com `client_ip` NULL, (c) intacto
- **Scenario 2 (Failure Mode - fora da janela + lista vazia)**: UPDATE negado; actor-only
  - **Given** (a) UPDATE direto em `audit_event` fora da janela (papel app); (b) titular **sem memberships**
  - **When** o banco processa (a); `countForTitular`/`eraseClientIp` rodam com lista vazia (b)
  - **Then** (a) `42501` (sem privilégio) / `P0001` (superuser via trigger) — provado no impl/IT, nunca presumido; (b) predicado reduz a `actor_user_id` (ANY vazio false-safe), sem erro e sem casar memberships alheias
- **Scenario 3 (Edge)**: linhas já NULL casam 0; falha parcial carrega progresso
  - **Given** reexecução do erase após sucesso parcial; e janela que falha após N lotes
  - **When** `eraseClientIp` roda de novo / a falha ocorre
  - **Then** retorna 0 novas linhas (idempotente), sem erro; na falha, `AuditErasureException.erasedSoFar` = linhas nulled **nesta** execução

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/audit/impl/src/test/java/br/com/fusionlf/ecm/audit/impl/service/AuditErasurePortImplTest.java`: unit com fakes (DISTINCT + sobreposição informacional, lista vazia actor-only, delegação à janela, `erasedSoFar`) — **antes** do impl. (A prova `42501`/`P0001` fora da janela é do IT LG-008 — aqui o unit afirma a chamada à janela.)
- [x] `backend/audit/api/src/main/java/br/com/fusionlf/ecm/audit/api/service/AuditErasurePort.java` + `ErasureCounts.java`: interface congelada de §6.3 da SPEC (**sem** params de run).
- [x] `backend/audit/impl/src/main/java/br/com/fusionlf/ecm/audit/impl/service/AuditErasurePortImpl.java`: implementar sobre `AuditEventRepository` (contagens) + delegação a `RetentionBatchExecutor.eraseAuditIpWindow` (ADR-001) / função `erase_audit_client_ip_batch`.
- [x] `./mvnw -pl audit/impl -am test`: verde.

#### 🏁 Definition of Done (DoD)
- [x] Unit verde; predicado duplo + DISTINCT presentes em count e erase; zero escrita fora da janela; zero params de run.

---

### LG-005 — Guardas anti-ressurreição (login×2, accept load→guard→activate, createDirect por id, invite/createDirectMember defense-in-depth, grantPlatformRole, update/block/unblock)

- **Constraint Ref**: SPEC RF-06, CA-05, §7.3 (tabela completa de pontos, reordenação do `accept` verificada no código vivo); ADR-002 §3.1 (R1/R6) (D-H)
- **Depends on**: LG-001 (enum)
- **Dependency Type**: Hard
- **Layer**: `identity/impl`
- **Task Type**: API
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: Yes (com LG-002/LG-004, após LG-001)
- **Artifact**: guardas em `LocalAuthenticationProvider`, `AuthServiceImpl`, `CompanyUserServiceImpl`, `UserServiceImpl`
- **Framework Detail**: gate explícito `globalStatus == ERASED` por ponto com exception/HTTP congelados (§7.3): provider→`AuthResult.failure()` genérica; login→`InvalidCredentialsException` 401 genérica (nunca `GloballyBlockedException`); accept→`InviteNotFoundException` 404 ("Invite already used"); createDirect por id→`UserInactiveException` 403; invite/createDirectMember→`UserInactiveException` 403 **só no endereçamento ao email tombstone** (lookup-miss no email original ⇒ **nova** identidade — D-H); grantPlatformRole/update/block/unblock→`UserInactiveException` 403. `resolveLoginWithoutCompany`, `changePassword`, `ActiveAdminReader`, `TenantAdminRecovery` **sem mudança** (citados, seguros por construção)

#### 📝 Context & Domain Impact
- **Description**: o `password_hash` NULL sozinho não é o gate (`AuthServiceImpl:120` chama `matches` sem null-check). Cada ponto de entrada de identidade ganha o check explícito **antes** da escrita que ressuscitaria — em especial `accept` (código vivo: ativa a membership em `:232` **antes** de carregar o usuário em `:236-244` ⇒ exige **reordenar load→guard→activate**) e `unblockGlobal` (`UserServiceImpl:358` seta `ACTIVE`). **Política D-H**: re-registro do email original cria **nova** `app_user` (novo UUID) — predecessor tombstonado intacto; as guardas por email são defense-in-depth, a anti-ressurreição real é accept+login.
- **Domain Impact**: nenhum caminho volta `ERASED → ACTIVE` **na mesma linha**; `TenantAdminAssigned` nunca publica para erased (accept/createDirect* bloqueados antes do helper).

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: mensagem/exception **genérica** em todo ponto (nunca afirmar "erased" a quem não tem `USER_ERASE`); nunca novo literal em `LoginFailureReason`; nunca tocar os caminhos seguros listados; `accept` **reordena** antes de ativar (nunca confiar em rollback de tx para desfazer `:232`).
- **Failure Mode**: vazar "erased" em login = oráculo de enumeração; reusar `GloballyBlockedException` (403) distingue erased de bloqueado; guardar depois de `:232` persiste membership ACTIVE de erased.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success - recusas)**: erased recusado nos pontos reais
  - **Given** titular `ERASED` em cada chamador (unit por arquivo)
  - **When** login (provider + service), accept de invite pendente, createDirect por id, grantPlatformRole, update, blockGlobal, unblockGlobal executam
  - **Then** recusados com as exceções/HTTP de §7.3; zero escrita de `ACTIVE`/role/membership (inclusive membership do `accept **não** persistida como ACTIVE)
- **Scenario 2 (Failure Mode - anti-oráculo + D-H)**: login genérico; email original ⇒ nova identidade
  - **Given** (a) login erased vs senha errada; (b) `invite`/`createDirectMember` com o email **original** do titular erased; (c) os mesmos com o **email tombstone** literal
  - **When** cada chamada roda
  - **Then** (a) resposta byte-idêntica (401 "Invalid email or password" nos dois); (b) **nova** `app_user` criada (UUID distinto), tombstone intocado — comportamento permitido D-H afirmado em teste; (c) 403 `UserInactiveException`, zero reciclagem da linha tombstonada
- **Scenario 3 (Edge)**: caminhos seguros intactos
  - **Given** diff
  - **When** revisão
  - **Then** `resolveLoginWithoutCompany`/`changePassword`/`ActiveAdminReader`/`TenantAdminRecoveryServiceImpl` sem toque (só comentários/testes se houver)

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] Estender (cenários 1–2) **antes** do código: `LocalAuthenticationProviderTest`, `AuthServiceImplTest`, `CompanyUserServiceImplTest`, `UserServiceImplTest` (`identity/impl/.../service/` + `.../infra/auth/`).
- [x] Inserir as guardas nos pontos exatos de §7.3 (provider após :51 `BLOCKED_GLOBAL`; login após :116-119; **accept: mover load de `userEntity` para antes de `:232` e guardar antes de `:243-244`**; invite/createDirectMember após resolver `existing` por email; createDirect após o load por id (:289-292); grant após carregar membership; update/block/unblock após `findById`).
- [x] `./mvnw -pl identity/impl -am test`: verde (CA-05).

#### 🏁 Definition of Done (DoD)
- [x] Unit dos 4 arquivos verde com os 3 cenários; diff sem toque nos caminhos seguros; reordenação de `accept` presente.

---

### LG-006 — USER_ERASE (30º código, adminOnly, sequencial 29→30) + inventário completo de testes do catálogo

- **Constraint Ref**: SPEC RF-07, CA-06; ADR-002 §3.5 (R2) + sequência sequencial R-04 da SPEC (D-J)
- **Depends on**: contrato ADR-001 (`RETENTION_PURGE` = 29º **já no catálogo** — `hasSize(29)` é o estado de entrada desta task)
- **Dependency Type**: Hard
- **Layer**: `security/impl`
- **Task Type**: API
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: Yes (com LG-002/LG-005)
- **Artifact**: `catalog.put("USER_ERASE", adminOnly)` em `PermissionCatalog.java` (após `AUDIT_READ`) + atualização dos dois arquivos de teste do catálogo
- **Framework Detail**: molde de `USER_BLOCK_GLOBAL` (adminOnly = {PLATFORM_ADMIN} :92); comentário `28th code` (:134-137) reescrito para a sequência C-11 (28 até C-10 → 29 `RETENTION_PURGE` ADR-001 → 30 `USER_ERASE` ADR-002); sem seed SQL (catálogo em código, precedente `AUDIT_READ`)

#### 📝 Context & Domain Impact
- **Description**: `app_user` é global — erasure por tenant-admin apagaria a identidade nos outros tenants. Logo só `PLATFORM_ADMIN` concede/executa; tenant-admin recebe 403 por código. A entrega é **sequencial** sobre o ADR-001: o estado de entrada é 29 códigos (`hasSize(29)` escrito pelo fix do ADR-001); esta task sobe para 30 nos **dois** testes do catálogo.
- **Domain Impact**: endpoint LG-007 só liga `@HasPermission("USER_ERASE")` se este código existir.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: nunca `USER_ERASE` em `all`/`read` (só `adminOnly`, via `PLATFORM_ONLY` no teste); nunca seed SQL; nunca renumerar `AUDIT_READ`; atualizar **os dois** arquivos (`PermissionCatalogTest` **e** `GlobalBlockPermissionTest:143`).
- **Failure Mode**: `USER_ERASE` em `all` = tenant-admin tombstonando global (violação R2); esquecer `GlobalBlockPermissionTest:143` = suíte vermelha por `hasSize(29)` residual.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: 30 códigos, USER_ERASE só platform
  - **Given** catálogo atualizado (29 → 30)
  - **When** `PermissionCatalogTest` roda
  - **Then** `hasSize(30)`; `ALL_CODES` contém `USER_ERASE` (e `RETENTION_PURGE`); `PLATFORM_ONLY` contém `USER_ERASE` ⇒ `grantsRole("USER_ERASE","PLATFORM_ADMIN")=true`, `COMPANY_ADMIN=false` (teste `whenCompanyAdmin` verde via `PLATFORM_ONLY`); `RETENTION_PURGE` presente; `AUDIT_READ` tenant-grant inalterado
- **Scenario 2 (Failure Mode - inventário completo)**: segundo arquivo de teste acompanhado
  - **Given** `GlobalBlockPermissionTest:143` com `hasSize(29)` (estado ADR-001) e cadeia de comentários 26/27/28
  - **When** esta task roda
  - **Then** `hasSize(30)` com texto "update hasSize(29) to 30" equivalente (comentário estendido: 29 = `RETENTION_PURGE` ADR-001, 30 = `USER_ERASE` ADR-002); nenhum `hasSize(28)`/`hasSize(29)` residual como verdade vigente nos dois arquivos
- **Scenario 3 (Edge)**: comentário sem "28 codes" como verdade
  - **Given** `grep "28th code\|28 codes"` em `PermissionCatalog.java`/`PermissionCatalogTest.java`/`GlobalBlockPermissionTest.java`
  - **When** revisão
  - **Then** 0 ocorrências como afirmação vigente (só menção histórica datada, se houver)

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/security/impl/src/test/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalogTest.java`: estender para 30 (`ALL_CODES` += `USER_ERASE`, `PLATFORM_ONLY` += `USER_ERASE`, `hasSize(29)→30` em :34 e :118) — **antes** do catálogo (vermelho esperado até o put).
- [x] `backend/security/impl/src/test/java/br/com/fusionlf/ecm/security/impl/permission/GlobalBlockPermissionTest.java:143`: `hasSize(29)→30` + comentário da cadeia sequencial.
- [x] `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalog.java`: 30º `catalog.put("USER_ERASE", adminOnly)` + comentário da sequência.
- [x] `./mvnw -pl security/impl -am test`: verde (CA-06).

#### 🏁 Definition of Done (DoD)
- [x] Unit verde (30 códigos, os 3 cenários, nos **dois** arquivos); zero `hasSize(28)`/`hasSize(29)` residual como verdade.

---

### LG-007 — Controller + fluxo de confirmação dupla (identity/web/internal) — zero literais AuditAction (D-G)

- **Constraint Ref**: SPEC RF-04, RF-09, RF-10, CA-04; ADR-002 §3.5 (D-E split request/confirm, D-G sem recorder)
- **Depends on**: LG-002, LG-003, LG-004, LG-006
- **Dependency Type**: Hard
- **Layer**: `identity/web/internal` (controller+DTOs) — **sem** toque em `audit/api` (nenhum literal novo; `AuditActionTest` intocado por este ADR)
- **Task Type**: API
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `UserErasureController` (`POST /internal/users/{userId}/erasure-requests` + `…/{runId}/confirm`), DTOs `ErasureConfirmDTO`/`ErasurePreviewDTO`/`ErasureResultDTO` (request **sem body** — sem DTO); exceções de domínio mapeadas (404/403 `SAME_ADMIN`/422 `HASH_MISMATCH`/502 parcial/409)
- **Framework Detail**: `@HasPermission("USER_ERASE")` + `@Valid` DTOs; controller **só** traduz REST ↔ `UserErasureService` (nunca escreve entidade); request cria run dry via serviço (200 preview com hash); confirm delega a `execute(runId, confirmedBy)` (§6.4.1: 404 sem reject p/ run desconhecido/alheio; 403 `SAME_ADMIN` + `rejectRun`; 422 `HASH_MISMATCH` + `rejectRun`; parcial ⇒ 502 `ERASURE_IP_PARTIAL`; já `COMPLETED`/`REJECTED` ⇒ 409); **nenhum** `AuditRecorder` chamado (D-G — a linha do run é a trilha); `userId` inexistente ⇒ 404 genérico; já-erased ⇒ 200 skip. **Padrão de teste CONGELADO (sem condicional)**: **não há `@WebMvcTest` no repo** (grep `identity/`+`bootstrap` = 0; `identity/web` tem zero testes) — cobertura = **service-unit (LG-003) + IT HTTP (LG-009)**, **sem** web unit nova

#### 📝 Context & Domain Impact
- **Description**: fecha o fluxo humano: erasure-request grava run dry (`RUNNING`, `company_id=NULL`) e devolve hash; confirm valida ator distinto + hash (aritmética D-D — drift ⇒ recusa) e executa tombstone+janela. Sem literais: `AuditAction` ganha só os 5 literais do ADR-001; este ADR adiciona **zero** (a inserção mid-enum e o `AuditActionTest` evaporam — D-J).
- **Domain Impact**: clique único impossível por construção (execute exige run+hash+ator distinto); tentativa sem 2ª é auditada **na linha do run**, nunca silenciosa.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: `@HasPermission` decide **antes** do lookup (tenant-admin ⇒ 403, nunca 404); controller sem escrita; zero literais `USER_ERASURE_*` em nenhum arquivo; zero chamada a `AuditRecorder` no fluxo.
- **Failure Mode**: lookup antes da permissão = oráculo cross-tenant; emitir `audit_event` com `companyId` inventado = poluição cross-tenant/503 (D-G).

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: request → confirm executa
  - **Given** A=`PLATFORM_ADMIN` solicitando, B≠A confirmando com hash
  - **When** os dois POSTs rodam
  - **Then** request 200 com hash+contagens (só run dry gravado); confirm 200, tombstone+janela executados, run `COMPLETED` com `requestedBy=A`/`approvedBy=B`; **zero** linhas `audit_event` novas do fluxo
- **Scenario 2 (Failure Mode - recusa auditada no run)**: sem 2ª / hash errado / run desconhecido
  - **Given** (a) B=A; (b) hash divergente; (c) `runId` inexistente
  - **When** confirm roda em cada caso
  - **Then** (a) 403 `SAME_ADMIN` + run `REJECTED` (`rejection_reason=SAME_ADMIN`); (b) 422 `HASH_MISMATCH` + `REJECTED` (`HASH_MISMATCH`); (c) 404 **sem** linha `REJECTED` nova; `app_user`/`client_ip` intactos em todos
- **Scenario 3 (Edge)**: 403/404/no-op/parcial
  - **Given** (a) tenant-admin; (b) `userId` inexistente (ator com código); (c) titular já `ERASED`; (d) janela falha parcial no confirm
  - **When** cada request roda
  - **Then** (a) 403 em qualquer endpoint; (b) 404 genérico; (c) preview `alreadyErased=true`, confirm 200 skip com run registrado; (d) 502 `ERASURE_IP_PARTIAL`, run `FAILED` (`failed_step=CLIENT_IP`)

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] Fluxo coberto **antes** do controller pelo unit de LG-003 + IT de LG-009 — **sem** `UserErasureControllerTest` novo (padrão congelado acima: zero `@WebMvcTest` no repo; não inventar o primeiro).
- [x] `backend/identity/web/internal/src/main/java/br/com/fusionlf/ecm/identity/web/internal/controller/UserErasureController.java` + DTOs em `.../dto/`: implementar os 2 POSTs delegando à porta (request sem body; confirm com `ErasureConfirmDTO{confirmationHash}` `@Valid`).
- [x] `./mvnw -pl identity/web/internal -am test`: verde (compilação + testes existentes do módulo, sem suíte web nova).

#### 🏁 Definition of Done (DoD)
- [x] Controller/DTOs verdes; 403-antes-do-lookup provado no IT (LG-009); diff de `AuditAction.java`/`AuditActionTest.java` = **zero**; nenhum `details` com PII (não há `details` — D-G).

---

### LG-008 — LgpdErasureIT partes (a)–(e): trilha intacta, tombstone, janela, anti-ressurreição D-H

- **Constraint Ref**: SPEC RF-01..RF-03, RF-05, RF-06, CA-01..CA-03, CA-05; ADR-002 §8
- **Depends on**: LG-005, LG-007
- **Dependency Type**: Hard
- **Layer**: `bootstrap/it/retention`
- **Task Type**: Test
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/retention/LgpdErasureIT.java` (partes a–e; f–g entram em LG-009 na mesma classe)
- **Framework Detail**: estende `AbstractIT` (Testcontainers PostgreSQL + Flyway JVM; dois mundos de role para a janela conforme ADR-001 §8 — superuser + `SET LOCAL ROLE` no tripé, nunca `SET ROLE` genérico); fixtures via serviços reais (criar titular com memberships/eventos com IP; derivado nunca fabricado à mão fora do padrão dos ITs vizinhos)

#### 📝 Context & Domain Impact
- **Description**: é a primeira metade da prova do ciclo (sinal de rollback do PRD §2: trilha menor ou email/nome residual reprova). Cobre (a)–(e) de §9 da SPEC: contagem idêntica, tombstone campo a campo + CHECK textual (D-I), atores intactos, predicado duplo DISTINT + negação fora da janela, e anti-ressurreição **com a política D-H afirmada nos dois lados** (accept de invite pendente ⇒ 404 segue `ERASED`; re-registro do email original ⇒ **nova** identidade `ACTIVE`, UUID distinto, tombstone intacto).
- **Domain Impact**: verde destas partes + (f)–(g) de LG-009 = prova do ADR-002.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: IT roda o caminho **real** (Flyway/JVM), nunca psql/spike; re-registro D-H afirmado **explicitamente** (nunca presumir bloqueio por email — o lookup erra por desenho); nenhum assert afrouxado para passar.
- **Failure Mode**: IT que só testa o happy-path deixa ressurreição/predicado-simples escaparem; assert de "email original bloqueado" reprova contra a política congelada.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: (a)–(d) núcleo
  - **Given** titular com eventos (global + membership-only + evento casando os dois ramos) e IPs
  - **When** erasure-request+confirm executam
  - **Then** (a) contagem idêntica; (b) tombstone campo a campo + zero resíduo em app_user/details/logs/subject_metadata + definição do constraint contém `'ERASED'`; (c) atores inalterados; (d) fora da janela negado, dentro só predicado duplo mudou (`ip_rows` DISTINCT)
- **Scenario 2 (Failure Mode - anti-ressurreição D-H)**: (e)
  - **Given** invite pendente pré-erasure; titular erased; ator tenant-admin convidando
  - **When** accept roda; `createDirect` por id tenta; `invite`/`createDirectMember` endereçam o email tombstone; re-registro com o email **original** roda
  - **Then** accept ⇒ **404** e usuário segue `ERASED` (membership não ativa); createDirect ⇒ **403**; endereçamento ao tombstone ⇒ **403**; re-registro ⇒ **nova** `app_user` `ACTIVE` (UUID distinto), tombstone intacto — os dois lados afirmados
- **Scenario 3 (Edge)**: idempotência
  - **Given** segundo erasure completo do mesmo titular
  - **When** request+confirm rodam de novo
  - **Then** skip registrado (200), nenhum campo volta a dado real, `clientIpRowsNulled=0` se nada resta

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `LgpdErasureIT.java`: escrever (a)–(e) — o IT é TDD-first por natureza (vermelho até LG-003/LG-005/LG-007); rodar dirigido `./mvnw -pl bootstrap -am verify -Dit.test=LgpdErasureIT` confirmando vermelho pelo motivo certo antes de fechar as tasks de código.
- [x] `./mvnw -pl bootstrap -am verify -Dit.test=LgpdErasureIT`: verde nas partes (a)–(e) (CA-01/CA-02/CA-03 parciais).

#### 🏁 Definition of Done (DoD)
- [x] (a)–(e) verdes no caminho real; nenhum assert relaxado.

---

### LG-009 — LgpdErasureIT partes (f)–(g) (confirmação dupla D-D/D-E + completion) + gate estático + suiteFull + deltas de docs vivos

- **Constraint Ref**: SPEC RF-04, RF-08, RF-09, CA-04, CA-07, NFR-01, NFR-02, §14 (Delta Specs); ADR-002 §8 (gate estático)
- **Depends on**: LG-008
- **Dependency Type**: Hard
- **Layer**: `bootstrap/it/retention` (IT f–g + gate estático) + `AGENTS.md` + `.agents/rules/security-standard.md` (deltas §14 da SPEC)
- **Task Type**: Test
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: No
- **Artifact**: `LgpdErasureIT` partes (f)–(g) na mesma classe + extensão do teste de arquitetura do ADR-001 + deltas aplicadas
- **Framework Detail**: precedente `DocumentLockScopeTest` (varredura de literais/imports); deltas só nos alvos de SPEC §14 — `AGENTS.md` (44 migrations, terminal `V20261218002`, parágrafo C-11 ADR-002 sem literais) e `security-standard.md` D-16 (exceção nomeada C-11 + "auditada na linha do run"). `application.properties`: **sem delta**; `AuditAction`/`AuditActionTest`: **sem delta** (D-G)

#### 📝 Context & Domain Impact
- **Description**: fecha o ciclo: (f) prova a confirmação dupla inteira — recusas no run (403 `SAME_ADMIN`, 422 `HASH_MISMATCH`, 404 sem reject), 403 do tenant-admin, execução com as duas confirmações e a **retomada pós-`FAILED/CLIENT_IP`** pela aritmética D-D; (g) prova que completion de conteúdo é do purge físico; gate estático prova a fronteira das portas; suiteFull com regressão (ADR-001 ITs + `AclAuditRetentionIT` + `AuditActionTest` intocado + `SchemaAlignmentTest` como regressão apenas, D-I).
- **Domain Impact**: vazamento de porta (ex.: `audit/impl` importando `identity/impl`, ou `identity/impl` chamando a função SQL direto) fica vermelho permanente.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: delta só nos 2 docs nomeados; `acl_audit_*`/CHECK de 7 anos intocados (qualquer vermelho aqui é STOP, não ajuste); retomada afirmada via HTTP real (502 → re-confirm 200), nunca só por unit.
- **Failure Mode**: gate verde afrouxando assert = falsa prova (rollback do ciclo); (g) forçando purge em vez de consumi-lo mascara dono errado.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: (f)(g) + suiteFull verde
  - **Given** todas as tasks anteriores
  - **When** `./mvnw clean install` roda
  - **Then** verde incl. `LgpdErasureIT` (a)–(g), `RetentionPolicyIT`, `LegalHoldIT`, `RetentionPurgeJobIT`, `AclAuditRetentionIT`, `AuditActionTest` (intocado), `SchemaAlignmentTest` (regressão)
- **Scenario 2 (Failure Mode - retomada + porta vazando)**: (f) parcial e gate estático
  - **Given** janela que falha após N lotes no 1º confirm; import de `identity/impl` plantado em `audit/impl` (fixture temporária)
  - **When** confirm/re-confirm rodam; o teste de arquitetura roda
  - **Then** (f) 1º ⇒ **502** + run `FAILED` (`failed_step=CLIENT_IP`, `client_ip_erased` persistido); re-confirm do mesmo run ⇒ **200** `COMPLETED` com o restante; gate ⇒ vermelho nomeando o arquivo (removido ao fim)
- **Scenario 3 (Edge)**: deltas conferíveis
  - **Given** `grep` dos pins nos docs e no código
  - **When** revisão
  - **Then** `AGENTS.md` com 44/terminal/`V20261218002`; D-16 com exceção C-11; zero toque em `application.properties`; zero diff em `AuditAction.java`/`AuditActionTest.java`

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `LgpdErasureIT.java`: adicionar (f)–(g) (vermelho até LG-003/LG-007 na retomada/recusas — já coberto por LG-008 (a)–(e)); rodar dirigido `./mvnw -pl bootstrap -am verify -Dit.test=LgpdErasureIT`: verde completo.
- [x] Estender o teste de arquitetura do ADR-001 (ou `DocumentLockScopeTest` irmão em `it/retention/`): afirmar `audit/impl` sem escrita em `app_user` e `identity/impl` sem chamada direta à função SQL — plantar vazamento temporário e confirmar vermelho **antes** de afrouxar qualquer literal (padrão LG/COV-009).
- [x] Aplicar SPEC §14: `AGENTS.md` (parágrafo C-11 ADR-002 + contagem) e `.agents/rules/security-standard.md` (D-16 exceção).
- [x] `./mvnw clean install`: gate integral (CA-07) — BUILD SUCCESS, 1028/0/0 (2026-12-16).

#### 🏁 Definition of Done (DoD)
- [x] `LgpdErasureIT` (a)–(g) verde (6/6); suiteFull verde (1028/0/0) com sandbox amplo para o buildx do smoke; gate de arquitetura verde com a terceira porta (RetentionScopeTest 8/8); deltas aplicados nos 2 docs.

---

## 5. Coverage Validation

- [x] Todos os RF/NFR da SPEC mapeados 1:1 para tasks (RF-01→LG-001+LG-008(b); RF-02→LG-002/LG-003; RF-03→LG-004; RF-04→LG-003/LG-007/LG-009(f); RF-05→LG-003/LG-004/LG-008; RF-06→LG-005+LG-008(e); RF-07→LG-006; RF-08→LG-009(g); RF-09→LG-003/LG-007/LG-009(f) (trilha no run, D-G); RF-10→LG-007; NFR-01→LG-003/LG-009(f); NFR-02→LG-009; NFR-03→LG-004 (COUNT agregado DISTINCT); NFR-04→LG-007/LG-009(gate)).
- [x] Toda task com cenários sucesso/falha/borda, teste antes da implementação e paths físicos reais; estimativas ≤2h (LG-008/LG-009 dividem o IT (a)–(e)/(f)–(g)).
- [x] Grafo sem ciclos e sem órfãs; LG-009 fecha todas as cadeias; LG-004 precede LG-003 completo (janela antes do execute).
- [x] Dependência do ADR-001 explícita por **contrato nomeado exato** (`V20261218001`, `erase_audit_client_ip_batch`, `RetentionRunPort` + assinaturas D-B, `RetentionBatchExecutor.eraseAuditIpWindow`, `retention_purge_run`, `RETENTION_PURGE` 29º, ITs dele) — nenhum nome interno dele além dos congelados pelo lead.
- [x] IDs estáveis: LG-001..LG-009; escopo de LG-007 **sem** literais (D-G) e sem web-unit condicional (padrão congelado service+IT); LG-006 com inventário completo (`GlobalBlockPermissionTest:143` incluído — D-J).
