# TASKS — ADR-002: Cobertura de escrita, download auditado e consulta AUDIT_READ (C-10)

> **Unidade**: ADR (sdd-compiler v2, modo `tasks-from-adr`). Sem `PLAN.md` — fonte é `SPEC.md` deste ADR + `ADR.md` (interface congelada §3).
> **Origem**: `.spec/prd/prd-auditoria-append-only/ADRs/ADR-002-cobertura-download/SPEC.md` (RF-01..RF-10, NFR-01..NFR-04, CA-01..CA-07)
> **Depende de**: ADR-001 mergeado (tabela `audit_event`, `AuditEventEntity`, módulo `audit`) — tasks AU-001..AU-007 do ADR-001. Esta branch consome aquela entrega.
> **Branch planejada**: `adr/prd-auditoria-append-only/02-cobertura-download` (1 ADR = 1 branch = 1 PR, merge humano).
> **Gate**: `./mvnw clean install` em `backend/` (JDK 21 `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu` + Docker) = `commands.suiteFull`.

## 1. Traceability Context

- **Layout vigente (por ADR)**: `Source ADR/SPEC`: `.spec/prd/prd-auditoria-append-only/ADRs/ADR-002-cobertura-download/ADR.md` + `SPEC.md`
- **Goal**: porta `AuditRecorder` fail-closed chamada nos serviços de escrita persistidos, download 200 auditado em tx curta, `AUDIT_READ` (28º) + consulta paginada anti-oráculo, guard R3 atualizado — provados por `AuditCoverageSweepIT`, `AuditDownloadIT`, `AuditQueryIT` e regressão ACL.
- **Fora**: login/negações (C-20, exceções nomeadas afirmadas com 0 eventos), purge/LGPD (C-11), painel frontend (fast-follow), qualquer DDL (sem migration própria — ADR §9).

## 2. Sprint Summary

| Phase | Task ID | Type | Priority | Risk | Complexity | Status |
|---|---|---|---|---|---|---|
| Phase 1 | `COV-001` | Domain | P0 | Medium | 3 | Todo |
| Phase 1 | `COV-002` | Infra | P0 | High | 5 | Todo |
| Phase 1 | `COV-003` | API | P0 | Medium | 3 | Todo |
| Phase 1 | `COV-004` | API | P0 | Medium | 3 | Todo |
| Phase 1 | `COV-005` | API | P0 | Medium | 2 | Todo |
| Phase 2 | `COV-006` | API | P0 | High | 5 | Todo |
| Phase 2 | `COV-007` | API | P0 | Medium | 3 | Todo |
| Phase 2 | `COV-008` | API | P0 | High | 5 | Done |
| Phase 2 | `COV-009` | Test | P0 | Medium | 2 | Todo |
| Phase 3 | `COV-010` | API | P0 | High | 5 | Done |
| Phase 3 | `COV-011` | Test | P0 | High | 5 | Done |

## 3. Dependency Graph

```mermaid
graph TD
    COV-001 --> COV-002
    COV-002 --> COV-003
    COV-002 --> COV-004
    COV-002 --> COV-005
    COV-002 --> COV-009
    COV-002 --> COV-006
    COV-002 --> COV-007
    COV-002 --> COV-008
    COV-009 --> COV-006
    COV-003 --> COV-011
    COV-004 --> COV-011
    COV-005 --> COV-011
    COV-006 --> COV-011
    COV-007 --> COV-011
    COV-008 --> COV-010
    COV-010 --> COV-011
```

**Caminho crítico**: COV-001 → COV-002 → COV-009 → COV-006 → COV-011

> Nota de ordem: COV-009 (guard R3) **precede** COV-006 — sem o guard atualizado, qualquer chamada ao recorder no module document reprova o gate do C-09.

---

## 4. Task Backlog

### COV-001 — Porta AuditRecorder, AuditUnavailableException, AuditEventDraft e enum AuditAction (audit/api)

- **Constraint Ref**: SPEC RF-01, RF-02; ADR-002 §3.1, §3.2
- **Depends on**: AU-003 (ADR-001 — entidade/módulo audit existem)
- **Dependency Type**: Hard
- **Layer**: `audit/api`
- **Task Type**: Domain
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: No
- **Artifact**: `AuditRecorder`, `AuditUnavailableException`, `AuditEventDraft`, `AuditAction` em `audit/api`
- **Framework Detail**: pacote `br.com.fusionlf.ecm.audit.api.service`; tipos puros (sem JPA/Spring no `api`); exceção estende `BaseException` (503) própria — nunca a aninhada da ACL

#### 📝 Context & Domain Impact
- **Description**: congela a porta e o draft: caller fornece `action` (enum), `resourceType`, `resourceId`, `outcome`, `correlationId`, `idempotencyKey`, `requestPayload`, `details` e `companyId` (override só registro/onboarding) — **nunca** ator, IP, hashes nem `retention_until`. O enum `AuditAction` (famílias de §3.2) é a única fonte de literais.
- **Domain Impact**: todo writer futuro nasce chamando esta porta; consumidor depende só de `audit/api`.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: `audit/api` puro (precedente `platform/api`); zero dependência de `audit/impl` ou de paquetes de impl alheios.
- **Failure Mode**: porta vazando JPA/framework contamina todos os consumidores.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: draft válido constrói
  - **Given** draft com ação do enum, ids e payload
  - **When** `AuditEventDraft` é construído
  - **Then** campos preservados; `companyId` override aceito só quando presente
- **Scenario 2 (Failure Mode - contrato)**: draft rejeita caller com derivado
  - **Given** tentativa de suprir hash/ator/IP/`retention_until` no draft
  - **When** compilação/revisão da API (campos inexistentes) + unit
  - **Then** impossível por construção — API não expõe esses campos
- **Scenario 3 (Edge)**: ação fora do enum é impossível
  - **Given** writer querendo literal novo
  - **When** `grep` de literais de ação fora de `AuditAction` no repo
  - **Then** 0 hits fora do enum

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/audit/api/src/test/java/br/com/fusionlf/ecm/audit/api/service/AuditEventDraftTest.java` + `.../domain/AuditActionTest.java`: unit do draft/enum (campos congelados, famílias §3.2) — **antes** da API.
- [x] `backend/audit/api/src/main/java/br/com/fusionlf/ecm/audit/api/service/AuditRecorder.java`: `void record(AuditEventDraft draft) throws AuditUnavailableException`.
- [x] `backend/audit/api/src/main/java/br/com/fusionlf/ecm/audit/api/service/AuditEventDraft.java`, `.../exception/AuditUnavailableException.java` (503), `.../domain/AuditAction.java` (famílias por controller de §3.2).
- [x] Adicionar dependência `atlas-ecm-audit-api` nos poms dos impls consumidores (metadata/identity/organization/document/access-control/company/registration `impl`) — só `audit/api`, nunca `audit/impl`.

#### 🏁 Definition of Done (DoD)
- [x] Unit do draft/enum verde; API sem campos derivados expostos.
- [x] Impls consumidores compilam contra `audit/api` apenas.

---

### COV-002 — Impl AuditRecorderImpl: REQUIRED, enriquecimento ator/IP e fail-closed 503

- **Constraint Ref**: SPEC RF-01, RF-03, NFR-01, NFR-03, CA-01, CA-02; ADR-002 §3.1, §3.3
- **Depends on**: COV-001 (+ AU-003 entidade/repository do ADR-001)
- **Dependency Type**: Hard
- **Layer**: `audit/impl`
- **Task Type**: Infra
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `AuditRecorderImpl` em `audit/impl` + propriedade `atlas.audit.trusted-proxy`
- **Framework Detail**: `@Transactional(REQUIRED)` padrão `AclAuditServiceImpl`; lê ator de `CompanyContext` (`commons/impl`, ThreadLocal) e IP de `remoteAddr` (XFF só com proxy confiável configurado, default false); `save()`+`flush()` derivados: hashes SHA-256 hex, `retention_until = occurred_at + 7y`

#### 📝 Context & Domain Impact
- **Description**: o impl enriquece ator/IP (o caller nunca), deriva hashes e retenção, grava na tx do caller e transforma qualquer falha em `AuditUnavailableException` (503) — nunca grava async, nunca engole exceção. Sem contexto válido: atores NULL + `companyId` do draft (só registro/onboarding).
- **Domain Impact**: é o ponto único de prova; a fronteira transacional §8.1 nasce aqui.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: sem tx ativa no caminho de escrita ⇒ falha alto (`AuditUnavailable`), nunca commit próprio silencioso.
- **Failure Mode**: recorder fail-open ou fora da tx = prova faltando ou órfã.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: escrita auditada com enriquecimento
  - **Given** `CompanyContext` setado (company/user/companyUser) e `remoteAddr` presente
  - **When** `record(draft)` roda dentro da tx do caller
  - **Then** 1 linha com ator, IP=`remoteAddr`, hashes 64 hex, `retention_until = occurred_at + 7y`
- **Scenario 2 (Failure Mode - fail-closed)**: falha reprova a operação
  - **Given** persistência do evento forçada a falhar (constraint/repo indisponível)
  - **When** `record(draft)` roda
  - **Then** `AuditUnavailableException` 503; a tx do caller reprovada; 0 linhas de `audit_event`
- **Scenario 3 (Edge)**: XFF forjado e onboarding sem contexto
  - **Given** (a) header XFF forjado sem `trusted-proxy`; (b) registro sem `CompanyContext` válido
  - **When** `record(draft)` roda em cada caso
  - **Then** (a) IP gravado = `remoteAddr` (XFF ignorado); (b) `companyId` do draft, atores NULL honestos

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/audit/impl/src/test/java/br/com/fusionlf/ecm/audit/impl/service/AuditRecorderImplTest.java`: unit com fakes (enriquecimento, hashes, retenção, XFF default, sem-contexto, 503) — **antes** do impl.
- [x] `backend/audit/impl/src/main/java/br/com/fusionlf/ecm/audit/impl/service/AuditRecorderImpl.java`: implementar (construtor com repository + relógio; sem Lombok).
- [x] `backend/bootstrap/src/main/resources/application.properties`: adicionar `atlas.audit.trusted-proxy=${ATLAS_AUDIT_TRUSTED_PROXY:false}` (default seguro).
- [x] `./mvnw -pl audit/impl -am test`: verde (CA-01 unit).

#### 🏁 Definition of Done (DoD)
- [x] Unit verde cobrindo os 3 cenários; propriedade com default seguro presente.
- [x] Nenhum recall async/outbox; exceção nunca engolida.

---

### COV-003 — Cobertura metadata: DocumentTypeServiceImpl (8 endpoints persistidos)

- **Constraint Ref**: SPEC RF-04; ADR-002 §3.2 (família metadata)
- **Depends on**: COV-002
- **Dependency Type**: Hard
- **Layer**: `metadata/impl`
- **Task Type**: API
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: Yes (com COV-004/COV-005/COV-007)
- **Artifact**: chamadas `record(...)` em `DocumentTypeServiceImpl` após cada mutação persistida
- **Framework Detail**: métodos `create/update/delete/patchStatus/addField/updateField/removeField/setParent` (`DocumentTypeServiceImpl.java`); 1 chamada/operação HTTP feliz, literal do enum

#### 📝 Context & Domain Impact
- **Description**: grava `DOCUMENT_TYPE_CREATED/UPDATED/DELETED`, `FIELD_ADDED/UPDATED/REMOVED` (+ status) nos caminhos felizes persistidos, antes do commit, na tx existente do serviço.
- **Domain Impact**: primeiro controller do sweep (8/52); controller não chama o recorder (NFR-04).

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: chamar **depois** da mutação persistida e **antes** do commit; nunca em caminho de exceção não-persistida.
- **Failure Mode**: evento de escrita que rollbackou = órfão; evento faltando = sweep vermelho.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: create grava 1 evento
  - **Given** `create` feliz em `DocumentTypeServiceImplTest`
  - **When** a operação commita
  - **Then** exatamente 1 `record(DOCUMENT_TYPE_CREATED)` com resource do tipo criado
- **Scenario 2 (Failure Mode - fail-closed)**: recorder falhando reprova
  - **Given** mock de `AuditRecorder` lançando `AuditUnavailableException`
  - **When** `create` roda
  - **Then** exceção propaga (503); nenhuma escrita de domínio commitada
- **Scenario 3 (Edge)**: caminho não-persistente não grava
  - **Given** `findById/filter` (leituras)
  - **When** executam
  - **Then** 0 chamadas ao recorder

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/metadata/impl/src/test/java/br/com/fusionlf/ecm/metadata/impl/service/DocumentTypeServiceImplTest.java`: estender com mock `AuditRecorder` nos caminhos persistidos (cenários 1–3) — **antes** da chamada.
- [x] `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/service/DocumentTypeServiceImpl.java`: injetar `AuditRecorder` por construtor; 1 chamada por escrita feliz.
- [x] `./mvnw -pl metadata/impl -am test`: verde.

#### 🏁 Definition of Done (DoD)
- [x] Unit estendida verde; literais só do enum `AuditAction`.
- [x] Controller `DocumentTypeController` sem nenhuma chamada ao recorder.

---

### COV-004 — Cobertura identity: CompanyUser/User/change-password; exceções logout/login nomeadas

- **Constraint Ref**: SPEC RF-04, RF-05; ADR-002 §3.2 (identity 14 = company-users 7 + users 4 + auth 3)
- **Depends on**: COV-002
- **Dependency Type**: Hard
- **Layer**: `identity/impl`
- **Task Type**: API
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: Yes (com COV-003/COV-005/COV-007)
- **Artifact**: chamadas em `CompanyUserServiceImpl`, `UserServiceImpl` e `AuthServiceImpl` (só `change-password` persistido)
- **Framework Detail**: `logout` (POST no-op, `AuthController:54`) e login **não** chamam o recorder — exceção nomeada afirmada no sweep (COV-011); `change-password` (`AuthController:63`) grava `PASSWORD_CHANGED` sem payload sensível em `details`

#### 📝 Context & Domain Impact
- **Description**: grava as ações de company-users (`COMPANY_USER_*`, `ROLE_GRANTED/REVOKED`) e users (`USER_*`, `PASSWORD_CHANGED`) nos caminhos felizes; login falho/sucesso e logout ficam com 0 eventos **como comportamento desejado desta onda** (C-20/D-13).
- **Domain Impact**: nenhum segredo (password) entra em `details` — CHECK anti-PII do ADR-001 recusa.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: nada de `details` com password/token/email; login não grava evento global.
- **Failure Mode**: trilha de login prometida aqui vira dívida silenciosa do C-20; PII em `details` é recusado pelo banco.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: escrita de membership grava
  - **Given** `createDirect`/block/role-grant felizes
  - **When** commitam
  - **Then** 1 evento com a ação correspondente por operação
- **Scenario 2 (Failure Mode - exceção nomeada)**: login/logout com 0 eventos
  - **Given** `login` sucesso/falha e `logout` executados
  - **When** `count(*)` de `audit_event` global é lido
  - **Then** 0 eventos novos (afirmado também no sweep, COV-011)
- **Scenario 3 (Edge)**: change-password sem segredo
  - **Given** troca de senha feliz
  - **When** o draft é montado
  - **Then** `details` sem `password` — só ids/resultado

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/identity/impl/src/test/java/br/com/fusionlf/ecm/identity/impl/service/CompanyUserServiceImplTest.java`, `UserServiceImplTest.java`, `AuthServiceImplTest.java`: estender com mock do recorder (cenários 1–3) — **antes** das chamadas.
- [x] `backend/identity/impl/src/main/java/br/com/fusionlf/ecm/identity/impl/service/CompanyUserServiceImpl.java`, `UserServiceImpl.java`, `AuthServiceImpl.java` (só `changePassword`): injetar e chamar após persistir.
- [x] `./mvnw -pl identity/impl -am test`: verde.

#### 🏁 Definition of Done (DoD)
- [x] Unit verde; `login`/`logout` sem nenhuma chamada ao recorder (grep de revisão).
- [x] Nenhum `details` com chave proibida.

---

### COV-005 — Cobertura organization: GroupServiceImpl e GroupMemberServiceImpl (6 endpoints)

- **Constraint Ref**: SPEC RF-04; ADR-002 §3.2 (organization)
- **Depends on**: COV-002
- **Dependency Type**: Hard
- **Layer**: `organization/impl`
- **Task Type**: API
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: Yes (com COV-003/COV-004/COV-007)
- **Artifact**: chamadas em `GroupServiceImpl` (`create/update/delete/patchStatus`) e `GroupMemberServiceImpl` (`addMember/removeMember`)
- **Framework Detail**: literais `GROUP_CREATED/UPDATED/DELETED`, `GROUP_MEMBER_ADDED/REMOVED` do enum

#### 📝 Context & Domain Impact
- **Description**: grava 1 evento por escrita persistida de grupo/membro, na tx existente.
- **Domain Impact**: 6/52 do denominador (organization).

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: `safePublish` legado (engole falha de evento) **não** é reutilizado para a trilha — falha do recorder propaga.
- **Failure Mode**: engolir falha aqui reintroduz a falsa cobertura rejeitada no ADR §5-B.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: create/addMember gravam
  - **Given** escritas felizes de grupo e membro
  - **When** commitam
  - **Then** 1 evento por operação com a ação certa
- **Scenario 2 (Failure Mode - fail-closed)**: recorder falhando reprova
  - **Given** mock lançando `AuditUnavailableException`
  - **When** `addMember` roda
  - **Then** 503 propaga; associação não commita
- **Scenario 3 (Edge)**: leituras não gravam
  - **Given** `listMembers/countByGroup`
  - **When** executam
  - **Then** 0 chamadas ao recorder

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/organization/impl/src/test/java/br/com/fusionlf/ecm/organization/impl/service/GroupServiceImplTest.java` + `GroupMemberServiceImplTest.java`: estender com mock (cenários 1–3) — **antes** das chamadas.
- [x] `backend/organization/impl/src/main/java/br/com/fusionlf/ecm/organization/impl/service/GroupServiceImpl.java` + `GroupMemberServiceImpl.java`: injetar e chamar após persistir.
- [x] `./mvnw -pl organization/impl -am test`: verde.

#### 🏁 Definition of Done (DoD)
- [x] Unit verde; nenhuma chamada via `safePublish`.

---

### COV-006 — Cobertura document: folders/doc/lock/versions (14 endpoints) sobre o guard R3

- **Constraint Ref**: SPEC RF-04, RF-07; ADR-002 §3.2 (document), §3.5 (R3)
- **Depends on**: COV-002, COV-009 (guard atualizado **antes** — ver nota no grafo)
- **Dependency Type**: Hard
- **Layer**: `document/impl` (+ dependência `audit/api` nos poms de `document/impl`)
- **Task Type**: API
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No (depende do guard)
- **Artifact**: chamadas em `FolderServiceImpl`, `DocumentServiceImpl`, `DocumentLockServiceImpl`, `DocumentVersionServiceImpl`
- **Framework Detail**: literais `FOLDER_*`, `DOCUMENT_*` (+`STATUS_CHANGED`), `DOCUMENT_CHECKED_OUT/CHECKED_IN/LOCK_RELEASED/FORCE_UNLOCKED`, `VERSION_CREATED/RESTORED`; lote move/delete = **1 linha** com ids em `details` (ADR-001 §3.1)

#### 📝 Context & Domain Impact
- **Description**: grava as escritas de documento (folders 4 + doc 4 + lock 4 + versions 2 = 14). O `TenantAdminRootGrantListener`/convergência de raiz são leitura/provisionamento existente — quem grava é o serviço de escrita chamado, sem caminho novo de escrita de raiz.
- **Domain Impact**: maior pacote do denominador; depende do guard R3 para o módulo compilar sob a regra do C-09.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: só `audit/api` no document (import/uso da porta); nenhuma entidade/DDL própria de `audit_event` lá (guard).
- **Failure Mode**: entidade/repository de trilha no document reprova o guard e duplica a tabela.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: check-in grava CHECKED_IN + VERSION_CREATED conforme o fluxo
  - **Given** check-in feliz (`DocumentVersionServiceImplTest`)
  - **When** a tx commita versão+lock removido
  - **Then** eventos correspondentes exatamente 1 por operação HTTP
- **Scenario 2 (Failure Mode - lote)**: move em árvore = 1 linha
  - **Given** move de pasta com N descendentes persistido
  - **When** commit
  - **Then** exatamente 1 linha `FOLDER_MOVED` com ids afetados em `details` (array), nunca N linhas
- **Scenario 3 (Edge)**: lock ativo bloqueando escrita não grava sucesso
  - **Given** criação de versão barrada pelo guard de lock (sem persistir)
  - **When** a operação é recusada
  - **Then** 0 eventos `SUCCESS` novos dessa operação

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/document/impl/src/test/java/br/com/fusionlf/ecm/document/impl/service/FolderServiceImplTest.java`, `DocumentServiceImplTest.java`, `DocumentLockServiceImplTest.java`, `DocumentVersionServiceImplTest.java`: estender com mock do recorder (cenários 1–3) — **antes** das chamadas. (Batch 8: mocks `AuditRecorder` conferidos nos 4 tests + demais guards do document/impl.)
- [x] `backend/document/impl/pom.xml`: dependência `atlas-ecm-audit-api` (precedente access-control-api em `pom:67`). (Batch 8: dep `atlas-ecm-audit-api` em `backend/document/impl/pom.xml:56`.)
- [x] `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/FolderServiceImpl.java`, `DocumentServiceImpl.java`, `DocumentLockServiceImpl.java`, `DocumentVersionServiceImpl.java`: injetar e chamar após persistir; lote = 1 chamada. (Batch 8: `AuditRecorder` injetado nos 4 impls via `DocumentAuditRecorder`.)
- [x] `./mvnw -pl document/impl -am test` + `./mvnw -pl bootstrap -am verify -Dit.test=DocumentLockScopeTest`: verdes. (Batch 8: evidência da review final — dep audit-api + mocks + `DocumentLockScopeTest` 4/4 no surefire do bootstrap.)

#### 🏁 Definition of Done (DoD)
- [x] Unit estendida verde; guard R3 verde com a porta em uso. (Batch 8: guard R3 verde com a porta em uso — `DocumentLockScopeTest` 4/4.)
- [x] Zero entidade/DDL de `audit_event` sob `backend/document`. (Batch 8: nenhuma DDL/entidade própria sob `backend/document`; só menções à FK `fk_audit_event_company` em comentários.)

---

### COV-007 — Cobertura access-control, company e registration (6 + 3 + 1 endpoints)

- **Constraint Ref**: SPEC RF-04; ADR-002 §3.2 (access-control/company/registration), §3.3 (enriquecimento onboarding)
- **Depends on**: COV-002
- **Dependency Type**: Hard
- **Layer**: `access-control/impl`, `company/impl`, `registration/impl`
- **Task Type**: API
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: Yes (com COV-003/COV-004/COV-005)
- **Artifact**: chamadas em `PermissionApplicationServiceImpl`, `CompanyServiceImpl`, `RegistrationServiceImpl`
- **Framework Detail**: access-control usa os 3 literais genéricos (`PERMISSION_GRANTED/REVOKED/REPLACED`) no choke-point `PermissionApplicationServiceImpl` (atrás de `PermissionEndpointSupport`); `acl_audit_*` segue a prova da ACL, **intacta**; company grava `COMPANY_CREATED/UPDATED/DELETED`; registration grava `COMPANY_REGISTERED` com `companyId` do resultado e atores NULL

#### 📝 Context & Domain Impact
- **Description**: cobre os 10 endpoints restantes do denominador. `RegistrationServiceImpl` manipula `CompanyContext` manualmente (`:98-103`) — a **fonte** é o resultado da criação, não o ThreadLocal pré-existente.
- **Domain Impact**: fecha os 52 com os três contextos que o sweep mais fiscaliza (ACL congelada, onboarding sem ator fabricado).

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: nenhuma edição em `AclAuditServiceImpl`/`acl_audit_*`; `identity_global_block_audit` intocada.
- **Failure Mode**: tocar na trilha ACL quebra `EveryoneAuditRollbackIT`/`AclAuditTransactionIT` (RF-07).

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: grant via support grava genérico + trilha ACL segue
  - **Given** grant feliz via `NodePermissionController`/`DocumentPermissionController`
  - **When** commita
  - **Then** 1 linha global (`PERMISSION_GRANTED` etc.) **e** trilha `acl_audit_*` gravada como hoje
- **Scenario 2 (Failure Mode - onboarding honesto)**: registro sem contexto
  - **Given** `RegistrationServiceImpl` registrando empresa nova
  - **When** o draft roda
  - **Then** `companyId` do resultado persistido, atores NULL — nunca ator fabricado do ThreadLocal manipulado
- **Scenario 3 (Edge)**: company update/delete sem contexto de ator global
  - **Given** escrita de company com contexto válido
  - **When** commita
  - **Then** 1 evento com ator do contexto; `COMPANY_DELETED` respeita o RESTRICT da FK (empresa com eventos não apaga)

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/access-control/impl/src/test/java/br/com/fusionlf/ecm/accesscontrol/impl/service/PermissionApplicationServiceImplTest.java`, `backend/company/impl/src/test/java/br/com/fusionlf/ecm/company/impl/service/CompanyServiceImplTest.java`, `backend/registration/impl/src/test/java/br/com/fusionlf/ecm/registration/impl/RegistrationServiceImplTest.java`: estender com mock (cenários 1–3) — **antes** das chamadas.
- [x] `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/service/PermissionApplicationServiceImpl.java`: injetar e chamar no ponto único pós-persistência.
- [x] `backend/company/impl/src/main/java/br/com/fusionlf/ecm/company/impl/service/CompanyServiceImpl.java` + `backend/registration/impl/src/main/java/br/com/fusionlf/ecm/registration/impl/RegistrationServiceImpl.java`: idem (registration com `companyId` do resultado).
- [x] `./mvnw -pl access-control/impl,company/impl,registration/impl -am test`: verde.

#### 🏁 Definition of Done (DoD)
- [x] Unit verde nos três contextos; zero toque em `acl_audit_*`.

---

### COV-008 — Download auditado: 200 em tx curta fail-closed, 304 = 0 (DocumentControllerV1 + AuditDownloadIT)

- **Constraint Ref**: SPEC RF-06, CA-04; ADR-002 §3.4
- **Depends on**: COV-002
- **Dependency Type**: Hard
- **Layer**: `document/web/internal` (controller) + `bootstrap/it/audit` (IT)
- **Task Type**: API
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: Yes (com COV-003..COV-007, após COV-002)
- **Artifact**: integração em `DocumentControllerV1.download` (`:202-228`) + `AuditDownloadIT`
- **Framework Detail**: `openContent` é `SUPPORTS/readOnly` e publica `ContentDownloaded` pré-load sem `companyId` — **não** é a fonte; após sucesso do load, recorder em tx curta de escrita própria; stream só é devolvido após o commit da auditoria

#### 📝 Context & Domain Impact
- **Description**: 304 retorna **antes** de qualquer gravação; 200 grava exatamente 1 `DOCUMENT_DOWNLOADED` (`resourceType=DOCUMENT`, ator/IP do impl); falha de storage ⇒ 0 eventos; recorder falhando ⇒ 503 e **0 bytes** (stream aberto é fechado/descartado).
- **Domain Impact**: fecha a prova RF29 do DOWNLOAD — o único caminho sem precedente no padrão ACL.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: nunca reusar a tx readOnly de `openContent` nem o `ContentDownloaded` pré-load como prova; nunca entregar bytes antes do commit da tx de auditoria.
- **Failure Mode**: byte entregue sem linha = download inauditável (fail-open proibido).

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: 200 grava exatamente 1
  - **Given** documento com conteúdo e request sem `If-None-Match` válido
  - **When** `GET /internal/documents/{id}/content` responde 200
  - **Then** bytes entregues **e** exatamente 1 evento `DOCUMENT_DOWNLOADED` com ator/recurso/IP
- **Scenario 2 (Failure Mode - 304 e storage)**: zeros honestos
  - **Given** (a) `If-None-Match` válido batendo no ETag; (b) storage falhando no load
  - **When** cada request roda
  - **Then** (a) 304 e 0 eventos; (b) erro de storage e 0 eventos, 0 bytes de conteúdo
- **Scenario 3 (Edge - fail-closed)**: recorder falhando não entrega bytes
  - **Given** recorder forçado a falhar (`AuditUnavailable` 503)
  - **When** download 200 seria servido
  - **Then** resposta 503 com **0 bytes** do conteúdo (stream fechado antes de escrever)

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/audit/AuditDownloadIT.java`: escrever (a)–(d) completo — **antes** da integração no controller.
- [x] `backend/document/web/internal/src/main/java/br/com/fusionlf/ecm/document/web/internal/controller/DocumentControllerV1.java`: após `openContent` OK, gravar via recorder em tx curta própria (componente transacional dedicado chamado pelo controller — a exceção congelada de §3.4); só então devolver o stream; em falha, fechar o stream e responder 503.
- [x] `./mvnw -pl bootstrap -am verify -Dit.test=AuditDownloadIT`: verde.

#### 🏁 Definition of Done (DoD)
- [x] Os 4 comportamentos (200/304/storage/recorder) provados no IT.
- [x] Nenhum byte escrito antes do commit da auditoria (revisão do caminho).

---

### COV-009 — Guard R3: DocumentLockScopeTest permite a porta audit/api e proíbe DDL própria

- **Constraint Ref**: SPEC RF-07, CA-05; ADR-002 §3.5
- **Depends on**: COV-002
- **Dependency Type**: Hard
- **Layer**: `bootstrap/it/document` (teste)
- **Task Type**: Test
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: No (precede COV-006)
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/document/DocumentLockScopeTest.java:105-110` (`noBrokersSchedulersOrAuditTable`)
- **Framework Detail**: varre `backend/document` por literais; a atualização é **delimitada** ao alvo do guard — Rabbit listeners, Quartz e colunas de lock do C-09 **não mudam**

#### 📝 Context & Domain Impact
- **Description**: o guard passa a **permitir** import/uso de `AuditRecorder`/`AuditEventDraft`/`AuditAction` (a porta em `audit/api`) e continua **proibindo** DDL ou entidade própria de `audit_event` dentro de `backend/document`.
- **Domain Impact**: destrava COV-006 sem afrouxar a fronteira do C-09.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: mudança só no literal/alvo do guard de auditoria; demais asserções do C-09 intactas.
- **Failure Mode**: afrouxar além do literal = regressão silenciosa do escopo do lock.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: porta permitida, guard verde
  - **Given** módulo document usando `audit/api` (COV-006)
  - **When** `./mvnw -pl bootstrap -am verify -Dit.test=DocumentLockScopeTest`
  - **Then** verde
- **Scenario 2 (Failure Mode)**: DDL própria segue vermelha
  - **Given** `CREATE TABLE audit_event` ou `@Table` de auditoria plantado sob `backend/document` (caso de teste temporário, removido ao fim)
  - **When** o guard roda
  - **Then** vermelho nomeando o arquivo
- **Scenario 3 (Edge)**: restante do C-09 intacto
  - **Given** diff do teste
  - **When** revisão
  - **Then** só o alvo de auditoria mudou (nenhuma asserção de lock/broker alterada)

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] Plantar a DDL temporária e confirmar o guard **vermelho** pelo motivo certo (o teste do guard é a própria prova — escrever/afirmar antes de afrouxar). (Batch 8: evidência da review final do batch 5 — vermelho afirmado antes de afrouxar; DDL temporária removida, sem resíduo no diff.)
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/document/DocumentLockScopeTest.java`: reescrever o alvo para permitir a porta `audit/api` e seguir proibindo DDL/entidade própria. (Batch 8: alvo R3 reescrito — porta `audit/api` permitida, DDL/entidade própria proibida.)
- [x] Remover a DDL temporária; `./mvnw -pl bootstrap -am verify -Dit.test=DocumentLockScopeTest`: verde. (Batch 8: `DocumentLockScopeTest` 4/4 no surefire do bootstrap.)

#### 🏁 Definition of Done (DoD)
- [x] Guard verde com a porta em uso; DDL plantada reprova (provado e removido). (Batch 8: guard verde com a porta em uso, 4/4.)
- [x] Diff delimitado ao alvo de auditoria. (Batch 8: diff do guard delimitado ao alvo de auditoria.)

---

### COV-010 — AUDIT_READ (28º código) e consulta GET /internal/audit/events anti-oráculo + AuditQueryIT

- **Constraint Ref**: SPEC RF-08, RF-09, RF-10, CA-02, CA-06; ADR-002 §3.6
- **Depends on**: COV-008 (catálogo) — consome tabela/entidade do ADR-001 (AU-003)
- **Dependency Type**: Hard
- **Layer**: `security/impl` (catálogo) + `audit/impl` (query service) + `audit/web/internal` (controller)
- **Task Type**: API
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `PermissionCatalog` +28º código; `AuditEventController` (`GET /internal/audit/events`)
- **Framework Detail**: `@HasPermission(AUDIT_READ)` + `@Valid` DTOs; JPQL parametrizada; paginação default 0/20 teto 100 (`cap(pageable)` da casa); ordem `occurred_at DESC`; envelope `content/page/size/totalElements`

#### 📝 Context & Domain Impact
- **Description**: entra `AUDIT_READ` como 28º `catalog.put` (tenant-admin concede — sem redesenho, C-19 fora) e a consulta recortada ao tenant do ator. Parâmetro de empresa vindo do cliente é ignorado/recusado — nunca filtro.
- **Domain Impact**: leitura da prova com menor privilégio e sem oráculo cross-tenant; nenhum endpoint de escrita sobre a trilha.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: `company_id` sempre do `CompanyContext`; sem `AUDIT_READ` ⇒ 403 em qualquer leitura.
- **Failure Mode**: vazamento cross-tenant ou 403 distinguível de 404 = oráculo de existência.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: leitura do próprio tenant paginada e ordenada
  - **Given** ator com `AUDIT_READ` e eventos do seu tenant + filtros (`resourceType`, `from/to`)
  - **When** `GET /internal/audit/events?size=500`
  - **Then** 200 só com eventos do `company_id` do ator, `occurred_at DESC`, `size` capado em 100, envelope `content/page/size/totalElements`
- **Scenario 2 (Failure Mode - 403 e anti-oráculo)**: sem código / recurso alheio
  - **Given** (a) ator sem `AUDIT_READ`; (b) ator com código pedindo `resourceId` de outro tenant
  - **When** cada consulta roda
  - **Then** (a) 403; (b) 404 byte-idêntico ao de recurso inexistente (nunca 403 por recurso alheio)
- **Scenario 3 (Edge)**: vazio legítimo e XFF forjado
  - **Given** (a) tenant sem eventos e sem `resourceId`; (b) escrita com XFF forjado sem `trusted-proxy`
  - **When** consulta (a) e leitura da linha (b)
  - **Then** (a) 200 vazio; (b) `clientIp` = `remoteAddr` (CA-02)

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/security/impl/src/test/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalogTest.java`: estender afirmando 28 códigos com `AUDIT_READ` — **antes** do catálogo.
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/audit/AuditQueryIT.java`: escrever (a)–(e)/CA-02/CA-06 completo — **antes** do controller.
- [x] `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalog.java`: 28º `catalog.put(AUDIT_READ)` no molde dos demais (sem seed SQL).
- [x] `backend/audit/web/internal/src/main/java/br/com/fusionlf/ecm/audit/web/internal/controller/AuditEventController.java` (+ DTOs `@Valid` em `.../dto/` + service de consulta em `audit/impl` sobre `AuditEventRepository` com JPQL parametrizada): implementar rota, filtros, teto 100 e 404 anti-oráculo.
- [x] `./mvnw -pl bootstrap -am verify -Dit.test=AuditQueryIT`: verde.

#### 🏁 Definition of Done (DoD)
- [x] 403/200/404/vazio/XFF provados no IT; catálogo com 28 códigos no unit.
- [x] Nenhum parâmetro de empresa aceito do cliente; nenhum endpoint de escrita criado.

---

### COV-011 — AuditCoverageSweepIT: denominador persistido, exceções nomeadas e gate suiteFull

- **Constraint Ref**: SPEC RF-04, RF-05, NFR-02, CA-03, CA-07; ADR-002 §3.2, §8
- **Depends on**: COV-003, COV-004, COV-005, COV-006, COV-007, COV-010
- **Dependency Type**: Hard
- **Layer**: `bootstrap/it/audit`
- **Task Type**: Test
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/audit/AuditCoverageSweepIT.java` (inventário versionado dos 52)
- **Framework Detail**: estende `AbstractIT`; cruza mappings reais dos 14 controllers × literais/chamadas; deve falhar se endpoint persistido novo não tiver linha no inventário

#### 📝 Context & Domain Impact
- **Description**: é a prova de cobertura 100%: inventário versionado dos 52 endpoints (14 controllers) com denominador = operação persistida, exceções `logout`/login afirmadas com 0 eventos, e custo constante (≤1 query extra por escrita amostrada, PRE-01).
- **Domain Impact**: endpoint novo sem literal/chamada/inventário fica vermelho para sempre até ser coberto — nenhum escape silencioso.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: nenhuma exceção fora das nomeadas no ADR §3.2; exceção nova exige novo ADR.
- **Failure Mode**: sweep verde com endpoint descoberto = falsa cobertura (o defeito de B/AOP).

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: 100% dos persistidos com 1 evento/chamada feliz
  - **Given** inventário dos 52 cruzado com mappings reais
  - **When** cada escrita persistida executa a chamada feliz
  - **Then** exatamente 1 evento por operação (ator/ação/recurso/IP presentes); sweep verde
- **Scenario 2 (Failure Mode - exceções e escape)**: zeros nomeados e mapping órfão
  - **Given** (a) `logout` e login executados; (b) mapping de escrita novo sem linha no inventário (fixture temporária)
  - **When** o sweep roda
  - **Then** (a) 0 eventos confirmados nos dois caminhos; (b) vermelho nomeando o endpoint órfão
- **Scenario 3 (Edge)**: custo constante
  - **Given** escrita amostrada instrumentada (contagem de statements)
  - **When** a operação roda
  - **Then** ≤ 1 query extra por escrita (1 INSERT + flush); gate `./mvnw clean install` verde com `AclAuditTransactionIT`/`EveryoneAuditRollbackIT`/`AuditAppendOnlyIT`/`AuditRollbackIT`

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/audit/AuditCoverageSweepIT.java`: escrever inventário + denominador + exceções (o IT é TDD-first por natureza — vermelho até COV-003..COV-007). **Batch 7: 52 escritas inventariadas; HTTP feliz em 5 controllers + estrutural cruzando mapping real x inventário x enum x chamada nos 14; exceções login/logout=0; check-in=2 linhas; custo amostrados <=1 stmt.**
- [x] `./mvnw -pl bootstrap -am verify -Dit.test=AuditCoverageSweepIT`: verde (12 testes, BUILD SUCCESS literal).
- [x] `./mvnw clean install`: gate executado integral — **batch 7.1 (2026-12-15)**: as 4 regressoes reais dos batches 5/6 corrigidas (portas em `audit/api` + `recordDownload` em `DocumentVersionService`; company do resultado no accept/invite/download via draft override); restou apenas `OnPremSmokeIT` ambiental (docker buildx read-only do sandbox: `failed to update builder last activity time: open /home/joao/.docker/buildx/activity/...: read-only file system`). Literais: failsafe **123 classes, 955 run, 5 failures (todas OnPremSmokeIT), 0 errors, 0 skipped**; dirigidos verdes: ContentGateSweepIT 7/7, PlatformAdminNominationBrokenTenantIT 8/8, CompanyRootProvisioningIT 14/14, DocumentControllerIT 26/26, AuditDownloadIT 4/4, AuditQueryIT 6/6, AuditCoverageSweepIT 12/12, AuditAppendOnlyIT 9/9, AuditRollbackIT 3/3.

#### 🏁 Definition of Done (DoD)
- [x] Sweep verde com 100% + exceções afirmadas; fixture de escape removida após provar o vermelho.
- [x] `commands.suiteFull` verde integral exceto ambiental nomeado; SPEC §14 resolvida (D-16 resolvida no merge). **Batch 7.1: suiteFull verde exceto `OnPremSmokeIT` ambiental (docker buildx read-only do sandbox — causa literal acima; 5/6 failures, 123 classes/955 run/0 errors/0 skipped). Sem essa ressalva ambiental o BUILD e FAILURE apenas por essa classe.**

---

## 5. Coverage Validation

- [x] Todos os RF/NFR da SPEC mapeados 1:1 para tasks (RF-01→COV-001/COV-002; RF-02→COV-001; RF-03→COV-002; RF-04→COV-003..COV-007/COV-011; RF-05→COV-004/COV-011; RF-06→COV-008; RF-07→COV-009/COV-006; RF-08→COV-010; RF-09→COV-010; RF-10→COV-010; NFR-01→COV-002/COV-011; NFR-02→COV-007/COV-011; NFR-03→COV-011; NFR-04→COV-003..COV-007 (controllers sem chamada)).
- [x] Toda task com cenários sucesso/falha/borda, teste antes da implementação e paths físicos reais.
- [x] Grafo sem ciclos e sem órfãs; COV-011 fecha todas as cadeias; COV-009 precede COV-006 (guard R3).
- [x] Dependência do ADR-001 explícita (AU-003 em COV-001/COV-002; tabela consumida, nunca re-decidida).
