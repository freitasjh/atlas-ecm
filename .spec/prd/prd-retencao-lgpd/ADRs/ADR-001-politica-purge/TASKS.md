# TASKS — ADR-001: Politica de retencao, legal hold e purge auditado (C-11)

> **Unidade**: ADR (sdd-compiler v2, modo `tasks-from-adr`). Sem `PLAN.md` — fonte e `SPEC.md` deste ADR + `ADR.md` (interface congelada §3).
> **Origem**: `.spec/prd/prd-retencao-lgpd/ADRs/ADR-001-politica-purge/SPEC.md` (RF-01..RF-14, NFR-01..NFR-06, CA-01..CA-08)
> **Gate**: `./mvnw clean install` em `backend/` (JDK 21 `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu` + Docker) = `commands.suiteFull`. ITs rodam no Failsafe dentro do `install`.
> **Branch**: `adr/prd-retencao-lgpd/01-politica-purge` (1 ADR = 1 branch = 1 PR, merge humano).

## 1. Traceability Context

- **Layout vigente (por ADR)**: `Source ADR/SPEC`: `.spec/prd/prd-retencao-lgpd/ADRs/ADR-001-politica-purge/ADR.md` + `SPEC.md`
- **Goal**: politica por tipo com fallback global, legal hold, scheduler dry-run-first + manual de confirmacao dupla com `RETENTION_PURGE` (29o), purge em lotes retomaveis na ordem binarios→documents→acl→audit_event, trilha `audit_event` so pelas funcoes guardadas na janela auditada (tripe B1, predicado dentro da funcao) — sem tocar `audit_event`/`acl_audit_*` do C-10.
- **Fora**: anonimizar `client_ip` em uso, tombstone/erasure (ADR-002 — consome `erase_audit_client_ip_batch` entregue em RT-001/RT-010); CRUD de politica por API/UI; trigger em `acl_audit_*` (divida DV-4).

## 2. Sprint Summary

| Phase | Task ID | Type | Priority | Risk | Complexity | Estimate (h) | Status |
|---|---|---|---|---|---|---|---|
| Phase 1 | `RT-001` | Infra | P0 | High | 5 | 2 | Todo |
| Phase 1 | `RT-002` | Domain | P0 | Medium | 3 | 1 | Todo |
| Phase 1 | `RT-003` | Domain | P0 | Medium | 3 | 1 | Todo |
| Phase 1 | `RT-004` | Domain | P0 | Medium | 3 | 2 | Todo |
| Phase 2 | `RT-005` | Domain | P0 | High | 5 | 2 | Todo |
| Phase 2 | `RT-006` | Domain | P0 | High | 5 | 1.5 | Todo |
| Phase 2 | `RT-012` | Domain | P0 | High | 3 | 1.5 | Todo |
| Phase 2 | `RT-007` | Domain | P0 | High | 5 | 2 | Todo |
| Phase 3 | `RT-008` | Test | P0 | High | 3 | 1.5 | Todo |
| Phase 3 | `RT-009` | Test | P0 | Medium | 3 | 1 | Todo |
| Phase 3 | `RT-010` | Test | P0 | High | 5 | 2 | Todo |
| Phase 4 | `RT-011` | Infra | P0 | Low | 2 | 1 | Todo |

> **Regra ≤2h**: toda task tem `Estimate` declarada e nenhuma excede 2h — complexidade 5 sinaliza risco, nao duracao; RT-007 foi fatiada (a porta de run + a janela de erasure viraram RT-012) para caber no teto com folga honesta.

## 3. Dependency Graph

```mermaid
graph TD
    RT-001 --> RT-002
    RT-001 --> RT-004
    RT-002 --> RT-004
    RT-002 --> RT-005
    RT-002 --> RT-006
    RT-003 --> RT-007
    RT-004 --> RT-005
    RT-004 --> RT-006
    RT-004 --> RT-007
    RT-005 --> RT-007
    RT-006 --> RT-007
    RT-002 --> RT-012
    RT-004 --> RT-012
    RT-012 --> RT-007
    RT-007 --> RT-008
    RT-002 --> RT-009
    RT-004 --> RT-008
    RT-005 --> RT-010
    RT-006 --> RT-010
    RT-007 --> RT-010
    RT-008 --> RT-010
    RT-012 --> RT-010
    RT-001 --> RT-011
    RT-003 --> RT-011
    RT-008 --> RT-011
    RT-009 --> RT-011
    RT-010 --> RT-011
    RT-012 --> RT-011
```

**Caminho critico**: RT-001 → RT-002 → RT-005 → RT-007 → RT-010 → RT-011

---

## 4. Task Backlog

### RT-001 — Migration V20261218001: 3 tabelas, 2 funcoes guardadas e grants do tripe

- **Constraint Ref**: SPEC RF-01, RF-12, NFR-01; ADR-001 §3.1, §3.2, §9
- **Depends on**: — (inicio)
- **Dependency Type**: Hard
- **Layer**: `audit/dbupdate`
- **Task Type**: Infra
- **Priority**: P0
- **Risk Level**: High
- **Estimate**: 2h
- **Parallelizable**: No
- **Artifact**: `backend/audit/dbupdate/src/main/resources/db/migration/audit/V20261218001__create_retention_purge.sql`
- **Framework Detail**: tx unica estilo Flyway (precedente `V20261217001`); location `classpath:db/migration/audit` ja vigente (8a, `application.properties:3`) — nenhuma nova; `IF NOT EXISTS` em tabelas/indices; constraints nomeadas `ck_*/fk_*/uq_*`; `ddl-auto=none` inalterado; **nenhum** UPDATE/backfill/seed de dado

#### 📝 Context & Domain Impact
- **Description**: cria `retention_policy` (forma do escopo por CHECK, unicidade `uq_retention_policy_scope NULLS NOT DISTINCT`), `legal_hold` (CHECK`BTRIM(reason) <> ''`), `retention_purge_run` (CHECK status, CHECK hash 64 hex, `counts` JSONB) + indices minimos do §5.1; cria as duas funcoes `SECURITY DEFINER` com `search_path` fixo `public, pg_temp` na forma B2/B3 (SELECT materializado `array_agg` → DELETE/UPDATE em statement separado, sem lock de linha, sem `USING`); grants do tripe: `REVOKE ALL ... FROM PUBLIC` nas duas, `GRANT EXECUTE` dinamico ao `current_user` (precedente `V20261217001:129-130`), bloco guardado `IF EXISTS(pg_roles 'retention_job')` p/ o chamador nominal, `REVOKE CREATE ON SCHEMA public FROM PUBLIC` guardado com `EXCEPTION WHEN insufficient_privilege THEN RAISE WARNING` (nunca aborta o Flyway, nunca silencioso). O dono DBA (`ALTER FUNCTION ... OWNER TO purge_dba`) **nao** mora aqui — e passo de deploy no runbook (RT-011); aqui a funcao nasce do usuario Flyway.
- **Domain Impact**: abre o schema de retencao do modulo `audit`; politica nasce vazia = fail-closed (nada elegivel ate existir linha `GLOBAL`/`TENANT`).

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: predicado de elegibilidade **dentro** da funcao (§3.3) — piso + politica resolvida `TENANT>GLOBAL` + sem-hold; `TYPE` nao se aplica a trilhas; sem politica aplicavel ⇒ intervalo = piso 7y.
- **Failure Mode**: funcao sem o predicado interno devolve a guarda ao `WHERE` do job (A1 por acidente) — bug de cutoff apaga trilha viva.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: migration aplica limpa e vazia
  - **Given** banco pre-`V20261218001` (Flyway/Testcontainers)
  - **When** boot aplica a migration em tx unica como `atlas_ecm`
  - **Then** as 3 tabelas existem vazias; as 2 funcoes existem com `prosecdef=t` e `proconfig search_path=public, pg_temp`; `flyway_schema_history` contem `20261218001`
- **Scenario 2 (Failure Mode - CHECKs)**: forma do escopo e motivo recusados
  - **Given** INSERTs com escopo `GLOBAL`+`company_id` preenchido, `reason='   '`, `retention_interval = INTERVAL '0'`
  - **When** cada INSERT roda
  - **Then** erro de CHECK nos tres casos (0 linhas novas)
- **Scenario 3 (Edge)**: idempotencia de re-aplicacao e grants minimos
  - **Given** migration ja aplicada; papel sem `EXECUTE`
  - **When** `has_function_privilege('PUBLIC', ..., 'EXECUTE')` e `has_schema_privilege('retention_job','public','CREATE')`
  - **Then** `false` nos dois (EXECUTE so chamador/datasource; CREATE negado a aplicacao)

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/retention/RetentionPurgeJobIT.java`: escrever **antes** os cenarios (a)(g) crus de SQL (migration aplicada via Flyway, donos/grants via `SET LOCAL ROLE`) — vermelho esperado ate a migration existir.
- [x] `backend/audit/dbupdate/src/main/resources/db/migration/audit/V20261218001__create_retention_purge.sql`: DDL §3.1 + funcoes §3.2 + grants do tripe em tx unica.
- [x] Conferir no arquivo: nenhum `UPDATE/DELETE` de dados (grep de revisao) — so `UPDATE client_ip` **dentro** do corpo da funcao `erase_*`.

#### 🏁 Definition of Done (DoD)
- [x] Migration aplica limpa no Testcontainers (Flyway JVM) com as 3 tabelas vazias e as 2 funcoes com `search_path` fixo.
- [x] CHECKs de forma/motivo/intervalo e grants minimos afirmados pelo IT.
- [x] Zero edicao em migrations aplicadas; nenhuma location Flyway nova.

---

### RT-002 — Entidades JPA das 3 tabelas e SchemaAlignmentTest

- **Constraint Ref**: SPEC RF-01, §5.5, §5.6, CA-01; ADR-001 §3.1, §8
- **Depends on**: RT-001
- **Dependency Type**: Hard
- **Layer**: `audit/impl`
- **Task Type**: Domain
- **Priority**: P0
- **Risk Level**: Medium
- **Estimate**: 1h
- **Parallelizable**: No
- **Artifact**: `RetentionPolicyEntity` + `LegalHoldEntity` + `RetentionPurgeRunEntity` + 3 repositorios em `audit/impl`
- **Framework Detail**: standalone como `AuditEventEntity` (sem `BaseEntity`: PKs nomeadas ≠ `id`; sem `@GeneratedValue` — o servico gera o UUID); repositorios estendem `AbstractRepository` (`commons/impl`); `retentionInterval` como `Duration` + `@Column(columnDefinition="INTERVAL")`; `counts` como `Map<String,Object>` + `@JdbcTypeCode(SqlTypes.JSON)`; sem Lombok, construtor/getters manuais

#### 📝 Context & Domain Impact
- **Description**: espelha as 3 tabelas coluna a coluna e estende `SchemaAlignmentTest`: as 3 entidades em `ENTITY_CLASSES`, entradas em `CRITICAL_COLUMNS` (§5.6), os 3 nomes no `containsAll` de tabelas migradas e `assertJsonField(RetentionPurgeRunEntity.class, "counts")`.
- **Domain Impact**: entidade e o espelho JPA consumido por servicos e seeds dos ITs; sem o registro, o gate de alinhamento passa silencioso sobre as tabelas novas.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: entidade × migration alinhadas coluna a coluna antes de qualquer IT/boot.
- **Failure Mode**: drift silencioso entre JPA e DDL so aparece em runtime (coluna ausente = boot quebra no H3 de onboarding).

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: alinhamento verde
  - **Given** entidades mapeadas e migration aplicada
  - **When** `./mvnw -pl bootstrap -am test -Dtest=SchemaAlignmentTest`
  - **Then** BUILD SUCCESS cobrindo as 3 tabelas novas (colunas criticas + `counts` JSON)
- **Scenario 2 (Failure Mode - drift)**: coluna divergente
  - **Given** `@Column` com nome divergente da migration
  - **When** `SchemaAlignmentTest` roda
  - **Then** vermelho nomeando a coluna divergente
- **Scenario 3 (Edge)**: sem colunas extras
  - **Given** entidades finais
  - **When** comparacao `SchemaAlignmentTest`
  - **Then** nenhum campo alem dos congelados (sem `created_at/updated_at` de `BaseEntity` — a trilha de autoria e coluna propria da DDL)

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/audit/impl/src/test/java/br/com/fusionlf/ecm/audit/impl/entity/RetentionPolicyEntityTest.java` + `LegalHoldEntityTest.java` + `RetentionPurgeRunEntityTest.java`: mapeamento por reflexao (sem Spring) + invariantes §7.1 — **antes** das entidades.
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/schema/SchemaAlignmentTest.java`: registrar as 3 entidades e os asserts do §5.6.
- [x] `backend/audit/impl/src/main/java/br/com/fusionlf/ecm/audit/impl/entity/{RetentionPolicyEntity,LegalHoldEntity,RetentionPurgeRunEntity}.java` + `.../repository/{RetentionPolicyRepository,LegalHoldRepository,RetentionPurgeRunRepository}.java`: implementar.

#### 🏁 Definition of Done (DoD)
- [x] Os 3 testes de entidade + `SchemaAlignmentTest` verdes.
- [x] `AuditEventEntity`/repositorio intocados (mutators seguem lancando).

---

### RT-003 — Contrato api: enums, literais AuditAction e codigo RETENTION_PURGE (29o)

- **Constraint Ref**: SPEC RF-09, RF-13, §3, §5.5, CA-06; ADR-001 D8, §3.5
- **Depends on**: — (contrato puro, paralelo a RT-001/RT-002)
- **Dependency Type**: Hard
- **Layer**: `audit/api` + `security/impl`
- **Task Type**: Domain
- **Priority**: P0
- **Risk Level**: Medium
- **Estimate**: 1h
- **Parallelizable**: Yes (com RT-001/RT-002)
- **Artifact**: `RetentionScope.java`, `RunStatus.java`, `RunKind.java` (novos), `AuditAction.java` (+5 literais), `PermissionCatalog.java` (+1 linha)
- **Framework Detail**: um enum por arquivo; `AuditAction` e a **unica fonte** de literais de `audit_event.action` (checa forma UPPER_SNAKE); catalogo e em memoria (codigo→papeis) — nenhuma seed em banco; `AUDIT_READ:137` e o 28o no conjunto `all`, `RETENTION_PURGE` e o 29o no mesmo conjunto

#### 📝 Context & Domain Impact
- **Description**: congela o vocabulario da decisao: escopos/status, os 5 literais novos (`RETENTION_PURGE_REQUESTED/CONFIRMED/REJECTED`, `LEGAL_HOLD_PLACED/RELEASED` — pedidos, confirmacoes/recusas e holds; a **execucao** nao e literal, a linha do run e a trilha) e o codigo `RETENTION_PURGE` nos papeis `all`. `PermissionCatalogTest` passa de 28→29 nos dois asserts de tamanho (construtor + stage A).
- **Inventario de testes existentes a atualizar (D-F, congelado)** — exatamente estes arquivos, nenhum outro:
  - `GlobalBlockPermissionTest.java:143`: `hasSize(28)` → `hasSize(29)` (e o `contains(...)` ganha `"RETENTION_PURGE"`);
  - `PermissionCatalogTest.java`: `ALL_CODES` ganha `"RETENTION_PURGE"`; os tres `hasSize(28)` (linhas 34 e 118 + o de conjunto) viram `hasSize(29)`; assercao nova de presenca (`allCodes().contains("RETENTION_PURGE")` + papeis `all`, fora de member/support);
  - `AuditActionTest.java`: `EXPECTED` (EnumSet) ganha os 5 literais novos; `hasSize(42)` → `hasSize(47)` passo explicito (42 atual + 5).
- **Domain Impact**: nenhum consumidor existente muda de comportamento; endpoints novos (RT-007) passam a ter o que proteger.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: literal novo **so** via `AuditAction` (nunca string solta no impl); `RETENTION_PURGE` fora de `read`/`withMember` (member/support nunca destrutivos).
- **Failure Mode**: codigo no conjunto errado entrega escrita destrutiva a membro — a matriz do `PermissionCatalogTest` reprova.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: 29 codigos com o novo em `all`
  - **Given** catalogo construido
  - **When** `PermissionCatalogTest` + `GlobalBlockPermissionTest:143` rodam
  - **Then** `allCodes()` tem 29 nos dois; `RETENTION_PURGE` ∈ `ALL_CODES` e resolve PLATFORM_ADMIN+COMPANY_ADMIN; member/support nao resolvem
- **Scenario 2 (Failure Mode - conjunto errado)**: membro com o codigo
  - **Given** catalogo adulterado p/ `read`
  - **When** o teste de matriz roda
  - **Then** vermelho nomeando o codigo (prova de que o assert pega a regressao)
- **Scenario 3 (Edge)**: literais casam a forma do CHECK
  - **Given** os 5 literais novos
  - **When** `AuditActionTest` roda
  - **Then** `EXPECTED` tem 47 (42+5, passo explicito); todos casam `^[A-Z][A-Z0-9_]{0,63}$` (nenhum INSERT de trilha quebra no CHECK)

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/security/impl/src/test/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalogTest.java` + `GlobalBlockPermissionTest.java` + `backend/audit/api/src/test/java/br/com/fusionlf/ecm/audit/api/domain/AuditActionTest.java`: atualizar asserts/inventario do D-F — **antes** do catalogo/enum (vermelho esperado).
- [x] `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalog.java`: 1 linha apos `AUDIT_READ` — `catalog.put("RETENTION_PURGE", all);`
- [x] `backend/audit/api/src/main/java/br/com/fusionlf/ecm/audit/api/domain/RetentionScope.java` + `RunStatus.java` + `RunKind.java` (enum `PURGE, ERASURE`, D-A — espelha `counts.run_kind`) + os 5 literais em `AuditAction.java`.

#### 🏁 Definition of Done (DoD)
- [x] `PermissionCatalogTest` + `GlobalBlockPermissionTest` verdes com 29; `AuditActionTest` verde com 47 (EXPECTED +5) na forma.
- [x] Nenhum endpoint ainda referencia o codigo (teaser de RT-007) — contrato compilavel isolado.

---

### RT-004 — Servico de legal hold: colocacao/liberacao auditaveis com corte tenant-wide

- **Constraint Ref**: SPEC RF-04, RF-13, §3, CA-03; ADR-001 D2, §3.1
- **Depends on**: RT-001, RT-002
- **Dependency Type**: Hard
- **Layer**: `audit/api` (contrato) + `audit/impl`
- **Task Type**: Domain
- **Priority**: P0
- **Risk Level**: Medium
- **Estimate**: 2h
- **Parallelizable**: No
- **Artifact**: `LegalHoldService` + `LegalHoldPlaceCommand` + `LegalHoldView` + `LegalHoldException` (api); `LegalHoldServiceImpl` (impl)
- **Framework Detail**: `@Transactional` REQUIRED nos metodos — o `AuditRecorder` (fail-closed sem tx) participa da **mesma** tx; autorizacao pelo `CompanyContext#getCurrentRoles()` (papel platform = string `"PLATFORM_ADMIN"` no context); sem tx ambiente nunca e aberta aqui

#### 📝 Context & Domain Impact
- **Description**: `place` grava a linha com ator da requisicao (nunca fabricado) + `LEGAL_HOLD_PLACED` na `audit_event` na mesma tx; `release` grava `released_at/released_by` + `LEGAL_HOLD_RELEASED`. Regra congelada: hold **tenant-wide** (3 alvos NULL) so `PLATFORM_ADMIN` coloca e libera (`COMPANY_ADMIN` ⇒ 403); direcionado exige tenant do contexto (ou platform com `companyId` explicito); alvo de outro tenant p/ nao-platform ⇒ 404 (via `LegalHoldException.Reason`); `expires_at` presente e nao-futuro ⇒ 422; liberar ja-liberado ⇒ 409.
- **Domain Impact**: o hold e o unico freio humano do purge — sem a trilha de quem/quando/porque, o bloqueio e invisivel ao auditor (RF-02/RF-08).

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: ator sempre do `CompanyContext` (user + companyUser); nunca do corpo da requisicao.
- **Failure Mode**: `placed_by` fabricado pelo chamador destroi o valor probatorio do hold.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: colocar e liberar com trilha dupla
  - **Given** COMPANY_ADMIN do tenant
  - **When** `place` direcionado e depois `release`
  - **Then** linha com ator/motivo gravados; 1 `LEGAL_HOLD_PLACED` + 1 `LEGAL_HOLD_RELEASED` em `audit_event` com o mesmo ator
- **Scenario 2 (Failure Mode - tenant-wide por tenant-admin)**: COMPANY_ADMIN tenta hold amplo
  - **Given** os 3 alvos NULL
  - **When** `place`
  - **Then** `LegalHoldException{TENANT_WIDE_REQUIRES_PLATFORM_ADMIN}` (→403) e **nenhuma** linha nem evento
- **Scenario 3 (Edge)**: expirado nao bloqueia e liberar de novo falha
  - **Given** hold com `expires_at` passado; e um hold ja liberado
  - **When** `release` do segundo
  - **Then** predicates do purge/funcao ignoram o expirado (prova final no IT) e `release` do liberado ⇒ `ALREADY_RELEASED` (→409)

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/audit/impl/src/test/java/br/com/fusionlf/ecm/audit/impl/service/LegalHoldServiceImplTest.java`: matriz §3 (platform/tenant-admin/outro-tenant/tenant-wide/expirado) com fakes de repositorio/recorder — **antes** do impl.
- [x] `backend/audit/api/src/main/java/br/com/fusionlf/ecm/audit/api/service/LegalHoldService.java` + records `LegalHoldPlaceCommand`/`LegalHoldView` + `.../exception/LegalHoldException.java`.
- [x] `backend/audit/impl/src/main/java/br/com/fusionlf/ecm/audit/impl/service/LegalHoldServiceImpl.java`.

#### 🏁 Definition of Done (DoD)
- [x] Matriz de autorizacao verde no unit; trilha dupla afirmada (linha + evento).
- [x] `AuditRecorder` so chamado dentro da tx do servico (nunca sem tx).

---

### RT-005 — Porta de purge de documentos: binarios, locks, versoes e contents na ordem das FKs

- **Constraint Ref**: SPEC RF-02, RF-07, §5.5 (ordem interna), CA-02, CA-04(f); ADR-001 D6, §3.3.2, §3.4
- **Depends on**: RT-002, RT-004
- **Dependency Type**: Hard
- **Layer**: `document/api` (contrato) + `document/impl`
- **Task Type**: Domain
- **Priority**: P0
- **Risk Level**: High
- **Estimate**: 2h
- **Parallelizable**: Yes (com RT-006, apos RT-004)
- **Artifact**: `DocumentPurgePort` + `DocumentPurgeResult` (api/port); `DocumentPurgePortImpl` (impl)
- **Framework Detail**: `@Transactional(REQUIRES_NEW)` **no bean da porta** (um lote = uma tx curta); predicado com resolucao `TYPE>TENANT>GLOBAL` + default lixeira 30d **em SQL** (`INTERVAL` parametrizado); `ContentStorage.delete` idempotente (`deleteIfExists`); ordem §5.5 congelada

#### 📝 Context & Domain Impact
- **Description**: seleciona documentos elegiveis (`deleted_at` + intervalo resolvido por tipo + sem hold); **nao decrementa** `contents.ref_count` (o soft-delete ja o fez, uma vez por hash distinto — D-D); por `(company_id, content_hash)` distinto dos documentos removidos, apaga o binario (`contents.storage_key`, **sempre** a chave de `contents`, nunca a de versao) + a linha `contents` **somente se** `ref_count == 0` **e** nao restar versao referenciando o hash — senao mantem binario+linha; anula `documents.current_version_id` (FK RESTRICT deferrable `V20260910003:68-71`) **antes** das versoes, apaga `document_lock` (`base_version_id` RESTRICT `V20261216001:8`) **antes** das versoes, apaga versoes e documentos. `countPurgable` espelha a selecao (dry-run) e `countDanglingBlobs` mede a janela B4 (versoes elegiveis com blob ausente). `binaries_deleted` conta somente delecoes reais.
- **Domain Impact**: e o unico caminho destrutivo de `documents`/`contents` — o resto do modulo segue intocado; `load` de doc em purge permanece `StorageInconsistent` transitorio (comportamento atual preservado).

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: binario **antes** da linha (Q-03, refinamento D-D); purge **nunca** decrementa `ref_count`; blob compartilhado (`ref_count > 0` **ou** versao restante) nunca e apagado do storage nem perde a linha `contents`.
- **Failure Mode**: apagar o blob de conteudo ainda referenciado por versao viva destroi um documento que o purge nunca mirou.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: lote completo na ordem das FKs
  - **Given** doc soft-deletado vencido com lock, versoes e conteudo exclusivo `ref_count=1`
  - **When** `purgeDeletedBatch(now, companyId, 500)`
  - **Then** blob some do disco; `contents`/`document_versions`/`document_lock`/`documents` sem as linhas; contagens do record batem
- **Scenario 2 (Failure Mode - hold e nao-vencido)**: freios respeitados
  - **Given** doc vencido sob hold ativo e doc nao-vencido da mesma familia
  - **When** o mesmo lote roda
  - **Then** ambos preservados **inteiros** (linhas + blob); hash compartilhado entre doc vivo e doc purgado: blob + linha `contents` intactos (`ref_count` inalterado pelo purge), `binaries_deleted` nao conta o hash
- **Scenario 4 (Edge)**: mesmo documento multi-versao no mesmo hash
  - **Given** doc purgado com 2+ versoes no mesmo `content_hash` e nenhuma referencia restante
  - **When** o lote roda
  - **Then** binario apagado **uma** vez so; `binaries_deleted` conta 1 (distinto por `(company_id, content_hash)`)
- **Scenario 3 (Edge)**: reexecucao e chave ausente
  - **Given** lote ja purgado / blob ja ausente
  - **When** `purgeDeletedBatch` roda de novo
  - **Then** resultado zero (no-op idempotente); `deleteIfExists` nao lanca

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/retention/RetentionPolicyIT.java`: **primeiro arquivo** — cenarios (a)(c) de documents + (e) refcount D-D (hash compartilhado vivo/purgado preserva blob+linha; multi-versao mesmo hash conta 1) contra a porta real (fixture SQL) — vermelho ate o impl.
- [x] `backend/document/api/src/main/java/br/com/fusionlf/ecm/document/api/port/DocumentPurgePort.java` + record `DocumentPurgeResult` (contrato — o impl consome).
- [x] `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/DocumentPurgePortImpl.java`: os passos do §5.5/D-D em uma tx `REQUIRES_NEW` (sem decremento de `ref_count`).

#### 🏁 Definition of Done (DoD)
- [x] `RetentionPolicyIT` (a)(c)(e) verde; `ref_count` intocado pelo purge e blob compartilhado preservado provados.
- [x] Nenhum outro caminho de `document/impl` alterado (diff restrito a porta + impl).

---

### RT-006 — Porta de purge da trilha ACL: child-first com guarda NOT EXISTS

- **Constraint Ref**: SPEC RF-07, RF-14, §5.5 (ordem ACL), CA-04(f), CA-07; ADR-001 D9, §3.4 passo 3, SPIKE S2
- **Depends on**: RT-002, RT-004
- **Dependency Type**: Hard
- **Layer**: `access-control/api` (contrato) + `access-control/impl`
- **Task Type**: Domain
- **Priority**: P0
- **Risk Level**: High
- **Estimate**: 1.5h
- **Parallelizable**: Yes (com RT-005, apos RT-004)
- **Artifact**: `AclAuditPurgePort` + `AclAuditPurgeResult` (api/service); `AclAuditPurgePortImpl` (impl)
- **Framework Detail**: `@Transactional(REQUIRES_NEW)` por lote; predicado espelho (piso 7y + `TENANT>GLOBAL` + sem hold `ACL_AUDIT_EVENT`/tenant-wide) **em SQL**; keyset `(retention_until, event_id)`; **nenhum** trigger/REVOKE novo em `acl_audit_*` (D9)

#### 📝 Context & Domain Impact
- **Description**: apaga eventos elegiveis e depois operacoes elegiveis **sem filhos restantes** (guarda `NOT EXISTS` recomputada na mesma tx — recolhe operacao cujo ultimo evento morreu neste ou em lote anterior). `countExpirable` espelha a selecao p/ dry-run. A FK RESTRICT evento→operacao e a ultima defesa, nao a primeira.
- **Domain Impact**: fecha o passo 3 da ordem congelada sem endurecer a ACL (divida DV-4 registrada); o CHECK de 7 anos segue intocado (`AclAuditRetentionIT` verde por construcao).

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: operacao com filho vivo **nunca** entra (nem por lote parcial) — a guarda e o `NOT EXISTS`, a FK so confirma.
- **Failure Mode**: apagar operacao com evento vivo quebra a prova ACL inteira (FK barra, mas o lote inteiro rola back e perde a retomada).

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: evento e operacao vencidos somem juntos
  - **Given** operacao+evento ambos vencidos e sem hold
  - **When** `purgeExpiredBatch(now, companyId, 500)`
  - **Then** as duas linhas somem; record `(1,1)`
- **Scenario 2 (Failure Mode - filho vivo)**: operacao vencida com evento nao-vencido
  - **Given** par misto (SPIKE S2)
  - **When** o lote roda
  - **Then** evento nao-vencido fica **e** a operacao fica (`NOT EXISTS` barra); evento vencido do par e apagado sem erro
- **Scenario 3 (Edge)**: filho sob hold segura a operacao
  - **Given** evento vencido sob hold ativo
  - **When** o lote roda; depois o hold e liberado e roda de novo
  - **Then** preservado na 1a; purgado na 2a (sinal de retomada sem estado escondido)

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/service/AclAuditPurgePort.java` + record `AclAuditPurgeResult` (contrato primeiro).
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/retention/RetentionPurgeJobIT.java`: parte (f) do passo ACL (fixture SQL acl_audit_*) — vermelho ate o impl.
- [x] `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/service/AclAuditPurgePortImpl.java`.

#### 🏁 Definition of Done (DoD)
- [x] Par misto preservado e par vencido purgado provados no IT; zero DDL novo em `access-control/dbupdate`.
- [x] `AclAuditRetentionIT` segue verde (job inerte no fixture — RT-011).

---

### RT-007 — Orquestrador do purge: janela por lote, dry-run, confirmacao dupla e scheduler

- **Constraint Ref**: SPEC RF-05, RF-06, RF-08, RF-09, RF-10, RF-13, §5.2, §5.3, CA-04; ADR-001 D3, D4, D8, §3.2, §3.5
- **Depends on**: RT-003, RT-004, RT-005, RT-006, RT-012
- **Dependency Type**: Hard
- **Layer**: `audit/api` (contrato) + `audit/impl`
- **Task Type**: Domain
- **Priority**: P0
- **Risk Level**: High
- **Estimate**: 2h
- **Parallelizable**: No
- **Artifact**: `RetentionPurgeService` (+`RetentionPurgeRequest`, `RetentionPurgeRunView`) e `RetentionPurgeRejectedException`/`RetentionPurgeExecutionException` (api); `RetentionPurgeServiceImpl`, `RetentionBatchExecutor`, `AuditEventPurgeRepository`, `RetentionPurgeScheduler`, `RetentionPurgeConfiguration` (impl)
- **Framework Detail**: orquestrador **sem** tx ambiente — `TransactionTemplate(REQUIRES_NEW)` p/ linhas de run; `RetentionBatchExecutor` bean separado `@Transactional(REQUIRES_NEW)` (DISABLE→funcao→ENABLE na mesma tx — sem self-invocation); gateway `JdbcTemplate` purpose-built (`purgeAuditEventBatch`, `countEligibleAuditEvents` espelho do predicado, `eraseAuditClientIpBatch` via `createArrayOf("uuid",...)`); advisory lock `pg_try_advisory_lock(hashtext('atlas.retention.purge'))` em **conexao dedicada** segurada pelo run inteiro; scheduler espelho de `OutboxRelayScheduler` (`@Value` + `@Bean`, sem `@ConfigurationProperties`)

#### 📝 Context & Domain Impact
- **Description**: `requestManualPurge` grava o run `RUNNING/dry` **commitado** via `RetentionRunPort.createRun` (RT-012 — `counts.run_kind=PURGE`; deny/global rules na borda do controller RT-008; aqui: hash das contagens dry via espelhos, `RETENTION_PURGE_REQUESTED` no recorder na tx do run-row) e devolve `runId + confirmationHash`; `confirmManualPurge` recusa hash divergente/mesmo-admin marcando `REJECTED` via porta (com `RETENTION_PURGE_REJECTED`) e, no caminho feliz, executa: lock → lotes (binarios/documents → acl → audit_event, `batchSize`) → agrega nas chaves do §5.4 (preservando o snapshot confirmado) → fecha via `completeRun` (flip `dry_run=false` na mesma tx de fechamento, D-A) ou `failRun` (`FAILED`+`failed_step`/`dangling_pending` em tx nova); `runScheduledOnce` e o mesmo caminho com `companyId = null`, `requestedBy/approvedBy = null` e **zero** evento de auditoria de pedido (runs globais nao emitem `audit_event`, D-E). Confirm de run `ERASURE` neste endpoint ⇒ **422** (SPEC §8.1/D-A); `FAILED` so retomavel com `failed_step=CLIENT_IP`. Canonico do hash congelado (por-kind PURGE): `company=<uuid-or-GLOBAL>;binaries_deleted=N;documents_deleted=N;document_versions_deleted=N;document_locks_deleted=N;contents_deleted=N;acl_audit_events_deleted=N;acl_audit_operations_deleted=N;audit_events_deleted=N` (8 chaves numericas, ordem fixa, SHA-256 hex minusculo — erasure canoniza pelo seu proprio conjunto, SPEC-002).
- **Domain Impact**: e o unico lugar onde run-row, janela e portas se encontram — a fronteira de tx do §5.2 vive aqui; nenhum outro servico toca DELETE destrutivo.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: nada e deletado antes do commit do run-row; nenhum `DELETE` em `audit_event` fora do gateway/funcao; dry-run **nunca** abre janela nem chama as portas de escrita (so os espelhos de contagem).
- **Failure Mode**: tx ambiente no orquestrador engole o `REQUIRES_NEW` dos lotes — falha parcial desfaz lotes commitados e apaga a propria trilha.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: scheduler completo fecha com contagens
  - **Given** elegiveis nas 3 familias, lock livre, `dryRun=false`
  - **When** `runScheduledOnce()`
  - **Then** ordem binarios→documents→acl→audit_event; run `COMPLETED` (via `RetentionRunPort`) com as 8 chaves do §5.4 + `run_kind=PURGE`/`client_ip_erased=0`; `dangling_pending=0`; **zero** literais novos em `audit_event` (D-E)
- **Scenario 2 (Failure Mode - excecao mid-window)**: lote da trilha lanca no meio
  - **Given** linhas elegiveis + falha injetada apos o DISABLE
  - **When** a execucao roda
  - **Then** rollback restaura linhas **e** trigger ENABLED; run `FAILED` vivo com `failed_step=AUDIT_EVENT`; proxima execucao converge (prova final no IT RT-010)
- **Scenario 3 (Edge)**: lock ocupado e dry-run
  - **Given** advisory lock segurado por outra conexao; e um run dry
  - **When** scheduler tenta; e dry roda
  - **Then** scheduler = no-op **sem run**; manual = `RUN_IN_PROGRESS` (409) com o run `RUNNING`-dry intacto; dry = contagens iguais ao elegivel real, zero DELETE, zero janela

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/audit/impl/src/test/java/br/com/fusionlf/ecm/audit/impl/service/RetentionPurgeServiceImplTest.java`: vetores do canonico do hash, fluxos RUNNING→COMPLETED/FAILED/REJECTED e lock ocupado com fakes de portas/gateway/executor — **antes** do impl.
- [x] `backend/audit/api/src/main/java/br/com/fusionlf/ecm/audit/api/service/{RetentionPurgeService,RetentionPurgeRequest,RetentionPurgeRunView}.java` + excecoes em `.../api/exception/` (assinaturas congeladas da SPEC §5.5).
- [x] `backend/audit/impl/src/main/java/br/com/fusionlf/ecm/audit/impl/repository/AuditEventPurgeRepository.java` (JdbcTemplate) + `.../service/RetentionBatchExecutor.java` (REQUIRES_NEW, DISABLE/ENABLE — `purgeAuditBatchWindow` aqui; `eraseAuditIpWindow` e da RT-012).
- [x] `backend/audit/impl/src/main/java/br/com/fusionlf/ecm/audit/impl/service/RetentionPurgeServiceImpl.java` (orquestrador sem tx ambiente; toda escrita de run via `RetentionRunPort` da RT-012).
- [x] `backend/audit/impl/src/main/java/br/com/fusionlf/ecm/audit/impl/service/RetentionPurgeScheduler.java` + `.../audit/impl/RetentionPurgeConfiguration.java`: `@Bean` com `@Value` (`atlas.retention.enabled:false`, `dry-run:true`, `batch-size:500`, `poll-interval-ms:3600000`), `fixedDelayString` — nunca espera de relogio nos testes.

#### 🏁 Definition of Done (DoD)
- [x] Vetores de hash + fluxos de estado verdes no unit; dry-run provado sem DELETE/janela via fakes.
- [x] Nenhum `@Transactional` de classe no orquestrador; nenhum `audit_event` escrito dentro da janela; scheduler-global sem literal novo (D-E).

---

### RT-012 — Porta de run `RetentionRunPort` e janela de erasure `eraseAuditIpWindow`

- **Constraint Ref**: SPEC RF-05, RF-11, RF-12, RF-13, §5.4, §5.5, CA-04(g)(h); D-B, D-C, D-A, D-E
- **Depends on**: RT-002, RT-004
- **Dependency Type**: Hard
- **Layer**: `audit/api` (contrato) + `audit/impl`
- **Task Type**: Domain
- **Priority**: P0
- **Risk Level**: High
- **Estimate**: 1.5h
- **Parallelizable**: Yes (com RT-005/RT-006, apos RT-002/RT-004)
- **Artifact**: `RetentionRunPort` + `RetentionRunView` (api/service); `RetentionRunPortImpl` + `RetentionBatchExecutor.eraseAuditIpWindow` (impl)
- **Framework Detail**: contrato literal da SPEC §5.5 (`createRun` tx propria commitada, `completeRun` com flip `dry_run=false` na tx de fechamento, `failRun`/`rejectRun`, `findRun` -> `Optional<RetentionRunView>`); `eraseAuditIpWindow(UUID, UUID[])` `REQUIRES_NEW` fatiando `atlas.retention.batch-size` sob o mesmo advisory lock `hashtext('atlas.retention.purge')`; a porta **nao** emite `audit_event` (D-E)

#### 📝 Context & Domain Impact
- **Description**: nasce aqui o unico caminho de escrita em `retention_purge_run` — `createRun` grava `RUNNING` commitado antes de qualquer janela (com `counts.run_kind` e, em `ERASURE`, `subject_user_id`), `completeRun` fecha com contagens reais + flip, `failRun`/`rejectRun` fecham `FAILED`/`REJECTED`. Consome o repositorio da RT-002; `identity/api` (ADR-002) consumira esta porta + `AuditErasurePort`. A janela de IP compartilha o lock com o purge: aquisicao falha ⇒ skip/`failRun(CLIENT_IP)` tipado, nunca janela concorrente.
- **Domain Impact**: desacopla o orquestrador (RT-007) da linha de run e entrega ao ADR-002 a superficie que ele precisa para erasure auditavel sem tocar `audit/impl`.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: escrita de run **so** por esta porta; `createRun` commitado antes da janela; lock de IP == lock de purge (mesma chave, conexao dedicada).
- **Failure Mode**: escrita direta do servico na entidade quebra a fronteira que o ADR-002 precisa consumir; janela paralela apaga IP sob DELETE concorrente.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: ciclo de vida completo do run
  - **Given** porta sobre o repositorio da RT-002
  - **When** `createRun(PURGE, companyId, true, requestedBy, hash, counts)` → `completeRun(runId, finalCounts)`
  - **Then** linha `RUNNING` visivel antes do complete; apos: `COMPLETED`, `dry_run=false`, contagens finais; `findRun` devolve `RetentionRunView` com `runKind` de `counts.run_kind`
- **Scenario 2 (Failure Mode - lock compartilhado)**: janela de IP sob lock ocupado
  - **Given** `hashtext('atlas.retention.purge')` segurado por outra conexao
  - **When** `eraseAuditIpWindow(actor, memberships)` e chamado
  - **Then** nunca abre janela: skip/`failRun(..., CLIENT_IP, ...)` com excecao tipada; zero `client_ip` tocado
- **Scenario 3 (Edge)**: erasure sem tenant e sem `audit_event`
  - **Given** `createRun(ERASURE, null, false, actor, hash, counts-com-subject_user_id)`
  - **When** o ciclo fecha
  - **Then** `company_id` NULL + `run_kind=ERASURE` discriminam; nenhum literal novo em `audit_event` (D-E)

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/audit/impl/src/test/java/br/com/fusionlf/ecm/audit/impl/service/RetentionRunPortImplTest.java`: ciclo create→complete/fail/reject + flip `dry_run` + `findRun`/view com fakes de repositorio — **antes** do impl.
- [x] `backend/audit/api/src/main/java/br/com/fusionlf/ecm/audit/api/service/{RetentionRunPort,RetentionRunView}.java` (assinaturas literais da SPEC §5.5).
- [x] `backend/audit/impl/src/main/java/br/com/fusionlf/ecm/audit/impl/service/RetentionRunPortImpl.java` + `RetentionBatchExecutor.eraseAuditIpWindow` (REQUIRES_NEW, lock compartilhado, fatia por `batch-size`, retorna total).
- [x] Prova do lock compartilhado no IT (CA-04(h)) vai em RT-010; aqui o unit afirma a negacao tipada com o lock ocupado simulado.

#### 🏁 Definition of Done (DoD)
- [x] Ciclo de run + janela de IP verdes no unit; nenhuma escrita em `retention_purge_run` fora da porta (grep).
- [x] Signature `eraseAuditIpWindow(UUID, UUID[])` exatamente como a SPEC §5.5 (array, D-C); porta sem nenhum literal de `AuditRecorder`.

---

### RT-008 — Controllers manuais: purge com confirmacao dupla e legal holds

- **Constraint Ref**: SPEC RF-04, RF-09, RF-13, §8.1 rotas, CA-03, CA-04(e); ADR-001 D8, §3.5
- **Depends on**: RT-004, RT-007
- **Dependency Type**: Hard
- **Layer**: `audit/web/internal`
- **Task Type**: Domain
- **Priority**: P0
- **Risk Level**: High
- **Estimate**: 1.5h
- **Parallelizable**: No
- **Artifact**: `RetentionPurgeController` + DTOs (`RetentionPurgeRequestDTO`, `RetentionPurgeConfirmDTO`, `RetentionPurgeRunResponseDTO`); `LegalHoldController` + DTOs (`LegalHoldCreateDTO`, `LegalHoldResponseDTO`) em `audit/web/internal`
- **Framework Detail**: `@RequestMapping("/internal/audit/retention")` e `"/internal/audit/legal-holds"` (precedente `AuditEventController` `@RequestMapping("/internal/audit")`); `@HasPermission("RETENTION_PURGE")` em **todos** os metodos; `@Valid` em todos os DTOs; company do `CompanyContext` (platform: `companyId` explicito ou `global=true`)

#### 📝 Context & Domain Impact
- **Description**: `POST /purge-runs` (201, cria pedido dry + hash), `POST /purge-runs/{id}/confirm` (200/403/409/422 conforme §8.1 — a traducao excecao→status mora no controller a partir dos `Reason` das excecoes; mesmo-admin ⇒ **403 SAME_ADMIN**; run `ERASURE` neste endpoint ⇒ **422**; `FAILED`+`CLIENT_IP` retomavel, demais terminais ⇒ **409**), `POST /legal-holds` (201) e `POST /legal-holds/{id}/release` (200, transicao — nunca DELETE). Lookup escopado: recurso de outro tenant p/ nao-platform ⇒ **404** (o controller consulta escopado antes de qualquer excecao de negocio); `global=true` sem platform ⇒ **403**.
- **Domain Impact**: unica superficie HTTP destrutiva da onda — fina, sem regra de negocio propria (tudo nos servicos RT-004/RT-007).

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: nenhuma regra de negocio no controller; `companyId` do corpo nunca vence o contexto p/ nao-platform.
- **Failure Mode**: controller que decide escopo vaza tenant ou aceita confirmacao do proprio pedido (a recusa e do servico, o 404 do lookup).

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: pedido → segundo admin confirma → executa
  - **Given** 2 admins distintos do tenant com `RETENTION_PURGE`
  - **When** POST purge-runs e depois POST confirm com o hash devolvido
  - **Then** 201 com `runId + confirmationHash`; 200 `COMPLETED` com contagens; `RETENTION_PURGE_REQUESTED` + `RETENTION_PURGE_CONFIRMED` em `audit_event`
- **Scenario 2 (Failure Mode - sem segunda confirmacao valida)**: mesmo admin / hash errado
  - **Given** pedido do admin A; confirmacao do proprio A; e confirmacao com hash adulterado por B em outro pedido
  - **When** cada POST confirm roda
  - **Then** 403 (`SAME_ADMIN`) e 422 (`HASH_MISMATCH`) respectivamente; os dois runs `REJECTED` com `rejection_reason` e `RETENTION_PURGE_REJECTED` na trilha; **zero** DELETE
- **Scenario 3 (Edge)**: anti-oracle e sem permissao
  - **Given** admin de outro tenant; membro sem o codigo
  - **When** GET de confirmacao sobre run alheio; POST purge-runs sem o codigo
  - **Then** 404 (run alheio) e 403 do `PermissionInterceptor` (sem run criado)

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/retention/RetentionPurgeJobIT.java`: parte (e) via MockMvc (pedido/confirmacao/recusas) — vermelho ate os controllers.
- [x] `backend/audit/web/internal/src/main/java/br/com/fusionlf/ecm/audit/web/internal/controller/{RetentionPurgeController,LegalHoldController}.java` + DTOs em `.../dto/`.
- [x] Mapear `Reason` → HTTP exatamente como §8.1 (contract test dos status no mesmo IT).

#### 🏁 Definition of Done (DoD)
- [x] Fluxo dupla-confirmacao + recusas + 404/403 provados via MockMvc no IT.
- [x] Nenhuma regra de negocio fora dos servicos (controller fino — revisao de diff).

---

### RT-009 — Gate estatico de escopo: RetentionScopeTest das portas

- **Constraint Ref**: SPEC RF-11, CA-05, NFR-03; ADR-001 §3.6, §8
- **Depends on**: RT-002 (contratos api das portas)
- **Dependency Type**: Hard
- **Layer**: `bootstrap` (teste estatico, sem Spring/Docker)
- **Task Type**: Test
- **Priority**: P0
- **Risk Level**: Medium
- **Estimate**: 1h
- **Parallelizable**: Yes (desde RT-002 — escrito primeiro, verde conforme RT-005/006/012 aterrissam)
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/retention/RetentionScopeTest.java` (espelho de `DocumentLockScopeTest` — pacote **congelado** `it/retention`, ao lado dos ITs do ciclo; `it/document` fica com o precedente C-09)
- **Framework Detail**: varredura de fontes (nunca `git diff`), padrao `DocumentLockScopeTest` (whitelist de paths + tokens, literais divididos p/ nao auto-flagrar); roda no Surefire (sem infraestrutura)

#### 📝 Context & Domain Impact
- **Description**: reprova vazamento de porta: em `audit/impl`, proibidos imports de `document.impl`/`accesscontrol.impl`, entidades/repositorios alheios, `@ConfigurationProperties` novo, e o literal `purge_audit_event_batch` fora de `AuditEventPurgeRepository`; em `document/impl`/`access-control/impl`, proibido tocar `retention_*`/`legal_hold` fora das portas; escrita em `retention_purge_run` so via `RetentionRunPort` (`audit/api`) — nenhum `INSERT/UPDATE` direto fora dela. Lista branca = os arquivos das RT-001..RT-012. **Sequencia sem contradicao (D-F)**: esta task depende **so** de RT-002 (os contratos `api` das portas existem); o teste e escrito **primeiro** e vai ficando verde a medida que RT-005/RT-006/RT-012 aterrissam; o gate verde e afirmado em RT-011.
- **Domain Impact**: congela a aciclicidade do §3.6 sem runtime — regressao de dependencia destrutiva vira vermelho de CI antes de qualquer IT.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: o guard nao flagra a propria fonte (literais divididos, precedente `DocumentLockScopeTest:46-49`).
- **Failure Mode**: guard que se auto-reprova e desligado na primeira execucao — o precedente e a cura.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: portas atuais passam
  - **Given** RT-002 mergeada (contratos api) e RT-005/RT-006/RT-012 aterrissadas
  - **When** `./mvnw -pl bootstrap -am test -Dtest=RetentionScopeTest`
  - **Then** BUILD SUCCESS (whitelist bate com os arquivos reais)
- **Scenario 2 (Failure Mode - vazamento plantado)**: import proibido temporario
  - **Given** um `.java` de teste plantado em `audit/impl` importando `document.impl`
  - **When** o guard roda
  - **Then** vermelho nomeando path + token (assert de violacao nao-vazia)
- **Scenario 3 (Edge)**: fora da whitelist com token inocuo
  - **Given** doc `.md` citando `legal_hold` fora dos paths
  - **When** o guard roda
  - **Then** ignorado (suffixos escaneados + whitelist de docs do precedente)

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/retention/RetentionScopeTest.java`: escrever o guard **primeiro** (apos RT-002; ele nasce vermelho/sem whitelist completa e fica verde quando RT-005/RT-006/RT-012 aterrissam).
- [x] Ajustar a whitelist aos paths reais das tasks anteriores (sem afrouxar tokens).

#### 🏁 Definition of Done (DoD)
- [x] Guard verde no Surefire sem Docker; vazamento plantado reprova (provado uma vez, removido em seguida); gate verde reafirmado em RT-011.
- [x] `DocumentLockScopeTest.violations` continua vazio (as tasks nao poluem o guard do C-09).

---

### RT-010 — ITs de integracao do ciclo: politica, hold e job (caminho real Flyway/JVM)

- **Constraint Ref**: SPEC RF-02..RF-08, RF-12, RF-14, CA-02, CA-03, CA-04, CA-07; ADR-001 §8
- **Depends on**: RT-005, RT-006, RT-007, RT-008, RT-012
- **Dependency Type**: Hard
- **Layer**: `bootstrap/it/retention`
- **Task Type**: Test
- **Priority**: P0
- **Risk Level**: High
- **Estimate**: 2h
- **Parallelizable**: No
- **Artifact**: `RetentionPolicyIT.java`, `LegalHoldIT.java`, `RetentionPurgeJobIT.java` em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/retention/`
- **Framework Detail**: estendem `AbstractIT` (Testcontainers PostgreSQL 16, superuser `postgres`, perfil `it`); seeds por SQL respeitando CHECKs (`retention_until = occurred_at + 7 years` calculado no banco; intervalos em dias); coreografia do tripe do §5.3 (`SET LOCAL ROLE` por cenario, `purge_dba`/`retention_job`/`atlas_ecm_app` criados em `@BeforeAll` e removidos em `@AfterAll`); injecao de falha via `@SpyBean ContentStorage`

#### 📝 Context & Domain Impact
- **Description**: prova no caminho real (Flyway JVM + Testcontainers — o que o spike nao executou) as tabelas do §9: precedencia/piso + refcount D-D em `RetentionPolicyIT`; hold em `LegalHoldIT`; janela nos 2 mundos, excecao mid-window com run vivo, retomada, dry-run com paridade, dupla confirmacao, ordem por categoria com B4 fechando, e a janela da segunda funcao em `RetentionPurgeJobIT` (a-j: lock compartilhado, scheduler sem literal, retomada `CLIENT_IP`). Cada IT afirma **o erro** (SQLSTATE) e a linha-sentinela antes de mutar — verde-por-vazio reprova o ciclo.
- **Domain Impact**: e a prova executavel do criterio de pronto do programa para o C-11 (purge so de vencidos sem hold, job idempotente, `AclAuditRetentionIT` verde).

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: nunca `SET ROLE` generico; donos/papeis do tripe sao restaurados no `@AfterAll` (container compartilhado).
- **Failure Mode**: papel vazado entre ITs mascara `42501` de outro teste na mesma suíte — o @AfterAll e parte da prova.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: ciclo completo do scheduler
  - **Given** fixtures vencidas nas 3 familias com o job ligado (`@TestPropertySource` enabled, dry-run=false)
  - **When** `RetentionPurgeService.runScheduledOnce()` roda
  - **Then** ordem por categoria afirmada; run `COMPLETED` com as chaves do §5.4; reexecucao imediata = estado identico (idempotencia)
- **Scenario 2 (Failure Mode - rollback da janela)**: excecao pos-DISABLE
  - **Given** falha injetada apos o binario deletado (`@SpyBean` que deleta e lanca)
  - **When** a execucao roda e para; depois roda de novo sem a falha
  - **Then** 1a: linhas + trigger ENABLED restaurados, run `FAILED` com `dangling_pending > 0`; 2a: converge, `dangling_pending = 0`, nada alem do elegivel apagado
- **Scenario 3 (Edge)**: segunda funcao fora/dentro da janela
  - **Given** ator com `client_ip` preenchido e outro ator intacto, trigger ENABLED
  - **When** `erase_audit_client_ip_batch` roda fora da janela e dentro dela
  - **Then** fora: erro (`P0001`); dentro: so o ator do predicado perde o IP, o outro preserva, contagem de linhas identica

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `RetentionPolicyIT.java` (a-d) + `LegalHoldIT.java` (a-d): escritos scenario-primeiro contra as portas/servicos (vermelho ate RT-004..RT-006).
- [x] `RetentionPurgeJobIT.java` (a-j): coreografia §5.3 + injecoes; o arquivo nasce em RT-001 com os cenarios crus e completa aqui (h = lock compartilhado purge×IP, i = scheduler sem `audit_event`, j = retomada `CLIENT_IP`).
- [x] Habilitar o job **so** neste contexto: `@TestPropertySource(properties = {"atlas.retention.enabled=true", "atlas.retention.dry-run=false", "atlas.retention.poll-interval-ms=3600000"})`; perfil `it` segue inerte (RT-011).

#### 🏁 Definition of Done (DoD)
- [x] CA-02, CA-03, CA-04 verdes dirigidos; `AclAuditRetentionIT` verde sem afrouxar o CHECK.
- [x] Nenhum papel/dono vazado apos a suíte (rerun do trio na mesma JVM verde).

---

### RT-011 — Configuracao, runbook do passo DBA e gate suiteFull

- **Constraint Ref**: SPEC RF-01, RF-10, RF-14, NFR-01..NFR-03, CA-06, CA-07, CA-08, §14; ADR-001 §9
- **Depends on**: RT-001, RT-003, RT-008, RT-009, RT-010, RT-012
- **Dependency Type**: Hard
- **Layer**: `bootstrap` (config) + `docs`
- **Task Type**: Infra
- **Priority**: P0
- **Risk Level**: Low
- **Estimate**: 1h
- **Parallelizable**: No
- **Artifact**: `backend/bootstrap/src/main/resources/application.properties` (+bloco `atlas.retention.*`), `backend/bootstrap/src/test/resources/application-it.properties` (+`enabled=false`), `docs/onprem.md` (secao do passo DBA)
- **Framework Detail**: `@Value` + properties (precedente `atlas.outbox.*`/`atlas.audit.trusted-proxy`); defaults congelados do §1; nenhuma location/datasource muda

#### 📝 Context & Domain Impact
- **Description**: liga o contrato de config (enabled false / dry-run true / batch 500 / poll 3600000, env-overridable) e a inercia do fixture `it`; escreve no runbook on-prem o passo DBA obrigatorio (`CREATE ROLE purge_dba/retention_job NOLOGIN`, grants minimos, `ALTER FUNCTION ... OWNER TO purge_dba` nas duas) com o modo de falha nomeado (`42501` por dentro ⇒ run `FAILED` — nunca purge aberto) e a exigencia de backup verificado antes de `enabled=true`. Fecha com o gate integral.
- **Domain Impact**: sem o passo DBA documentado, o deploy em mundo separado nasce com a funcao sob REVOKE — falha fechada e silenciosa ate o primeiro run.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: defaults seguros (desligado + dry-run) — primeiro contato em producao conta, nunca apaga.
- **Failure Mode**: `enabled=true` como default ligaria um purge destrutivo sem operador ter visto a primeira contagem.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: defaults seguros e inertes no IT
  - **Given** propriedades aplicadas
  - **When** contexto sobe (prod-sim e perfil `it`)
  - **Then** scheduler no-op sem as props; `AclAuditRetentionIT` verde com `enabled=false` no perfil `it`
- **Scenario 2 (Failure Mode - passo DBA omitido, simulado)**: dono sob REVOKE
  - **Given** funcoes com dono sem grant de DELETE (mundo separado simulado no IT)
  - **When** uma execucao real roda
  - **Then** `42501` por dentro ⇒ run `FAILED` auditavel, zero linha apagada (a prova mora em RT-010(a); aqui o runbook declara o mesmo modo de falha)
- **Scenario 3 (Edge)**: suiteFull fecha o ciclo
  - **Given** RT-001..RT-010 + RT-012 concluidas (`RetentionScopeTest` verde desde RT-002, reafirmado aqui)
  - **When** `./mvnw clean install` em `backend/`
  - **Then** BUILD SUCCESS integral (unit + Failsafe `it/retention/` + regressao ACL/C-10)

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/main/resources/application.properties`: bloco `atlas.retention.*` apos `atlas.audit.trusted-proxy` (o teste e o gate de boot + `RetentionPurgeSchedulerTest` de RT-007).
- [x] `backend/bootstrap/src/test/resources/application-it.properties`: `atlas.retention.enabled=false` (a prova e `AclAuditRetentionIT` verde).
- [x] `docs/onprem.md`: secao "C-11 — retencao/purge: passo DBA obrigatorio pos-migration" com o SQL literal do §5.3.
- [x] `./mvnw clean install` (JDK 21 + Docker): gate final; qualquer vermelho de regressao (ACL, C-10, scope) reprova o PR. Evidencia: BUILD SUCCESS, 1022 testes, 0 falhas (2026-12-16).

#### 🏁 Definition of Done (DoD)
- [x] `commands.suiteFull` verde integral; diff de migrations = so `V20261218001` novo; zero toque em `acl_audit_*`/`audit_event` DDL.
- [x] Delta Specs do §14 confirmados prontos para o archive (AGENTS.md/contagem/security-standard/onprem — aplicacao e do archive, nao desta task).

---

## 5. Coverage Validation

- [x] Todos os RF/NFR da SPEC mapeados 1:1 para tasks (RF-01→RT-001; RF-02→RT-005; RF-03→RT-001/RT-005; RF-04→RT-004; RF-05→RT-007/RT-012; RF-06→RT-001/RT-007; RF-07→RT-005/RT-006; RF-08→RT-007/RT-012; RF-09→RT-003/RT-007/RT-008; RF-10→RT-007/RT-011; RF-11→RT-009/RT-012; RF-12→RT-001/RT-012/RT-010; RF-13→RT-004/RT-007/RT-012/RT-008; RF-14→RT-006/RT-010/RT-011; NFR-01→RT-001/RT-011; NFR-02→RT-006; NFR-03→RT-007/RT-009; NFR-04→RT-007/RT-012; NFR-05→RT-010; NFR-06→RT-007/RT-010). CA-01→RT-002; CA-02→RT-010; CA-03→RT-004/RT-010; CA-04→RT-007/RT-010/RT-012; CA-05→RT-009; CA-06→RT-003; CA-07→RT-010/RT-011; CA-08→RT-011.
- [x] Toda task com cenarios sucesso/falha/borda e teste antes da implementacao (arquivo de teste nomeado primeiro em cada Implementation Steps; RT-001/RT-003 sao contrato/migration com o IT-unit nascendo junto).
- [x] Grafo sem ciclos e sem orfas; RT-011 fecha todas as cadeias.
- [x] ADR-002 depende desta entrega (funcao `erase_*` + janela) — ver TASKS do ADR-002 quando ele nascer da branch seguinte.
