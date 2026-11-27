# Execution Backlog — C-09: Check-in / check-out com `document_lock`

## 1. Traceability Context
- **Source SPEC**: `.spec/archive/20261125-c-09-document-lock/SPEC.md`
- **Source PLAN**: `.spec/archive/20261125-c-09-document-lock/PLAN.md`
- **Approved design**: `.spec/archive/20261125-c-09-document-lock/PROPOSAL.md` (Opção 1; não alterado).
- **Goal**: converter as sete tasks atômicas do PLAN em tickets TDD-ready, com caminhos físicos, cenários BDD e DoD verificável.
- **Escopo fixo**: `document/{api,impl,dbupdate,web/internal}`, `V20261216001`, porta `platform/api` em `document/impl`, `DocumentLockIT` em `bootstrap` e nota de estado em `AGENTS.md`. Fora: frontend, `audit_event`, retenção/LGPD, Quartz, heartbeat, webhook/OCR, `docker/`, `docs/onprem.md`, C-07 archive, migrations aplicadas e tabela `documents`.

## 2. Sprint Summary
| Phase | Task ID | Type | Priority | Risk | Complexity | Status |
|---|---|---|---|---|---|---|
| 1 — Fundação/API | BE-01 | Infra + API | P0 | Medium | 2h | Todo |
| 2 — Schema/Repositório | BE-02 | Data | P0 | High | 2h | Todo |
| 3 — Ciclo de lock/Eventos | BE-03 | Domain + Event | P0 | High | 2h | Todo |
| 4 — Guard de versão | BE-04 | Domain | P0 | High | 2h | Todo |
| 5 — Check-in atômico | BE-05 | Domain + Event | P0 | High | 2h | Todo |
| 6 — Controller/Contrato | BE-06 | API | P0 | Medium | 2h | Todo |
| 7 — Integração/Gate | BE-07 | Test | P0 | High | 2h | Todo |

## 3. Dependency Graph
```mermaid
graph TD
    BE-01 --> BE-02
    BE-02 --> BE-03
    BE-03 --> BE-04
    BE-04 --> BE-05
    BE-05 --> BE-06
    BE-06 --> BE-07
```

---

## 4. Task Backlog

### Task `BE-01`: Fundação de contratos, dependência e TTL
*Mapped directly from PLAN.md*

- **Constraint Ref**: RF-C09-01, RF-C09-12, RNF-C09-01, ADR-C09-04/05/06
- **Depends on (PLAN)**: none
- **Dependency Type**: Hard
- **Layer**: Domain contract + Infrastructure
- **Task Type**: Infra + API
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: No
- **Artifact**: `DocumentLock`, `DocumentLockService`, cinco exceções coded, `document/impl/pom.xml`, `application.properties`
- **Framework Detail**: `BaseException` + `CodedException`, `@Value`, `${revision}`/`${project.version}` no BOM

#### 📝 Context & Domain Impact
- **Description**: provar por teste estático que contratos, configuração e a porta durável estão disponíveis antes de qualquer persistência ou serviço. `PermissionLevel` e `DocumentVersionService` não são alterados aqui.
- **Domain Impact**: cria o agregado `DocumentLock` e a fronteira `DocumentLockService`; nenhuma regra de negócio executada nesta task.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: `PermissionLevel.WRITE`, nunca `EDIT`; `document/api` sem JPA/AMQP/`platform-impl`; `platform/api` somente em `document/impl` com versão `${project.version}` e escopo `provided`; TTL default `480` por env.
- **Failure Mode**: contrato acoplado à infra, novo código L1 ou TTL sem override — quebra C-10 e a regra de permissão.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: fundação completa
  - **Given** o reactor sem contrato de lock
  - **When** `mvn -q -pl document/api,document/impl,document/dbupdate,document/web/internal -am -DskipTests package` roda
  - **Then** BUILD SUCCESS, `DocumentApiPurityTest` não encontra imports proibidos e `DocumentLockConfigTest` confirma `atlas.document.lock-ttl-minutes=${ATLAS_DOCUMENT_LOCK_TTL_MINUTES:480}` e os cinco códigos de erro declarados
- **Scenario 2 (Failure Mode — pureza/permissão)**: acoplamento indevido
  - **Given** `import ...platform.impl...` em `document/api`, `jakarta.persistence` em `document/api` ou `PermissionLevel.EDIT`
  - **When** `DocumentApiPurityTest` roda
  - **Then** falha nomeando arquivo/import e nenhuma implementação é iniciada
- **Scenario 3 (Edge Case / Idempotência)**: override do TTL
  - **Given** `ATLAS_DOCUMENT_LOCK_TTL_MINUTES=60` no ambiente
  - **When** `DocumentLockConfigTest` resolve a propriedade
  - **Then** o valor efetivo é `60`; sem env, é `480`, sem editar `application.properties`

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/document/api/src/test/java/br/com/fusionlf/ecm/document/api/domain/DocumentLockTest.java`: **primeiro**, escrever teste do valor imutável com os nove campos e `expired` derivado (RED).
- [x] `backend/document/api/src/test/java/br/com/fusionlf/ecm/document/api/service/DocumentApiPurityTest.java`: **primeiro**, escrever varredura de imports proibidos em `document/api` e de `PermissionLevel.EDIT` (RED).
- [x] `backend/document/impl/src/test/java/br/com/fusionlf/ecm/document/impl/config/DocumentLockConfigTest.java`: **primeiro**, escrever asserção da chave TTL, do default 480 e do override 60 (RED).
- [x] `backend/document/api/src/main/java/br/com/fusionlf/ecm/document/api/domain/DocumentLock.java`: criar valor imutável sem framework de persistência.
- [x] `backend/document/api/src/main/java/br/com/fusionlf/ecm/document/api/service/DocumentLockService.java`: declarar `checkOut`, `find`, `checkIn`, `discard`, `forceUnlock`.
- [x] `backend/document/api/src/main/java/br/com/fusionlf/ecm/document/api/exception/DocumentLockedException.java`, `DocumentLockConflictException.java`, `CheckinCommentRequiredException.java`, `LockManageRequiredException.java`, `LockHolderRequiredException.java`: estender `BaseException`, implementar `CodedException`; `DocumentLockedException.extraBody()` devolve somente `holderCompanyUserId`.
- [x] `backend/document/impl/pom.xml`: adicionar `atlas-ecm-platform-api` com `<version>${project.version}</version>` e `<scope>provided</scope>`.
- [x] `backend/bootstrap/src/main/resources/application.properties`: adicionar `atlas.document.lock-ttl-minutes=${ATLAS_DOCUMENT_LOCK_TTL_MINUTES:480}` após `atlas.storage.local-path`; não tocar `spring.flyway.locations`.
- [x] Reexecutar os três testes direcionados (GREEN) e o build dos módulos; registrar comandos no fechamento do ciclo.

#### 🏁 Definition of Done (DoD)
- [x] Testes escritos antes das classes de API, da dependência e da propriedade; RED observado.
- [x] Códigos `DOCUMENT_LOCKED`, `DOCUMENT_LOCK_CONFLICT`, `DOCUMENT_CHECKIN_COMMENT_REQUIRED`, `LOCK_MANAGE_REQUIRED`, `LOCK_HOLDER_REQUIRED` declarados.
- [x] `document/api` sem JPA/AMQP/`platform-impl`; `platform/api` apenas em `document/impl`.
- [x] TTL 480 configurável; nenhuma nova permissão L1.
- [x] Nenhum POM do reactor/BOM/bootstrap alterado além de `document/impl/pom.xml`.

---

### Task `BE-02`: Migration, entidade e repositório atômico
*Mapped directly from PLAN.md*

- **Constraint Ref**: RF-C09-02, RF-C09-13, RNF-C09-02/03, ADR-C09-01/07
- **Depends on (PLAN)**: BE-01
- **Dependency Type**: Hard
- **Layer**: Data
- **Task Type**: Data
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `V20261216001__create_document_lock.sql`, `DocumentLockEntity`, `DocumentLockRepository`, `SchemaAlignmentTest`
- **Framework Detail**: Flyway + JPA; `@Id` natural em `documentId`; `INSERT … ON CONFLICT DO NOTHING`

#### 📝 Context & Domain Impact
- **Description**: criar o schema do agregado e as operações atômicas de aquisição/takeover/remoção antes de implementar regras de serviço.
- **Domain Impact**: uma linha no máximo por documento; nenhuma coluna em `documents`; holder obrigatoriamente do mesmo tenant.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: PK `document_id`, `CHECK (expires_at > acquired_at)`, FK composta do holder, FK de `base_version_id`, índice `(company_id, expires_at)`; nenhuma migration aplicada editada; sem backfill.
- **Failure Mode**: lock cross-tenant, drift entre entidade e SQL, ou alteração indevida em `documents`.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: schema alinhado
  - **Given** 40 migrations aplicadas até `v20261203001`
  - **When** Flyway migra no boot do `AbstractIT`
  - **Then** `flyway_schema_history` tem exatamente uma linha `20261216001`, total 41, e `SchemaAlignmentTest` encontra todas as colunas de `DocumentLockEntity`
- **Scenario 2 (Failure Mode — tenant/estrutura)**: holder alienígena ou coluna em `documents`
  - **Given** tentativa de `INSERT` com `company_id=A` e `holder_company_user_id` de `B`, ou `ALTER TABLE documents ADD lock...`
  - **When** o teste de schema/IT roda
  - **Then** a FK composta rejeita o insert e o teste falha se qualquer coluna `*lock*` aparecer em `documents`
- **Scenario 3 (Edge Case / Idempotência)**: concorrência de insert
  - **Given** duas transações inserindo o mesmo `document_id`
  - **When** ambas executam `ON CONFLICT DO NOTHING`
  - **Then** exatamente uma linha existe e a segunda transação recebe 0 linhas afetadas para decidir `409`/renovação/takeover

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/schema/SchemaAlignmentTest.java`: **primeiro**, estender `ENTITY_CLASSES` com `DocumentLockEntity` e `CRITICAL_COLUMNS` com `document_lock` (RED).
- [x] `backend/document/dbupdate/src/main/resources/db/migration/document/V20261216001__create_document_lock.sql`: criar tabela, FKs, CHECK e `idx_document_lock_tenant_expiry`.
- [x] `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/entity/DocumentLockEntity.java`: mapear PK natural, colunas e getters/setters manuais, sem `BaseEntity` e sem Lombok.
- [x] `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/repository/DocumentLockRepository.java`: inserir com `ON CONFLICT DO NOTHING`, ler por `(document_id, company_id)`, atualizar por CAS de token/expiração e remover por CAS de token.
- [x] Reexecutar `SchemaAlignmentTest` (GREEN) e conferir que os 40 scripts anteriores não entraram no diff.

#### 🏁 Definition of Done (DoD)
- [x] Teste de schema escrito antes da migration e da entidade; RED e GREEN registrados.
- [x] Migration no local exato, com `V{YYYYMMDD}{NNN}`, sem backfill e sem `ALTER TABLE documents`.
- [x] FK composta por tenant e índice de expiração presentes.
- [x] Repositório expõe apenas operações atômicas; nenhuma regra de negócio nele.

---

### Task `BE-03`: Ciclo de vida do lock e três eventos de domínio
*Mapped directly from PLAN.md*

- **Constraint Ref**: RF-C09-03/04/05/06/09/10/11/12, RNF-C09-02/03/04/05/06, ADR-C09-04/05/06
- **Depends on (PLAN)**: BE-02
- **Dependency Type**: Hard
- **Layer**: Application + Event
- **Task Type**: Domain + Event
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `DocumentLockServiceImpl`, `DocumentLockEventPublisher`, testes unitários de serviço e eventos
- **Framework Detail**: `AclGate.require(..., WRITE|MANAGE)`, `AsyncDomainEventPublisher.publish(OutboundEvent)`, `MeterRegistry`

#### 📝 Context & Domain Impact
- **Description**: implementar check-out (incluindo renovação e takeover), leitura, discard e force-unlock, com os eventos `DocumentCheckedOut`, `DocumentLockDiscarded` e `DocumentLockForceReleased` na transação do produtor.
- **Domain Impact**: estados `FREE → LOCKED → (DISCARDED | FORCE_UNLOCKED | TAKEOVER)`; `EXPIRADO` derivado de `expires_at <= now()`.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: mesmo holder renova com token estável e **sem** evento; holder diferente com lock ativo ⇒ `409`; takeover expirado rotaciona token e emite `DocumentCheckedOut`; force-unlock exige `MANAGE`; `409` só com `holderCompanyUserId`.
- **Failure Mode**: token vazado no erro, evento duplicado na renovação, force-unlock sem `MANAGE` ou lock com token não rotacionado.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: check-out e leitura
  - **Given** documento ativo do tenant e membro com `WRITE`
  - **When** `checkOut` é chamado com `comment` opcional e `find` logo depois
  - **Then** linha com `baseVersionId`, `comment`, `acquiredAt`, `expiresAt = acquiredAt + TTL` e `lockToken` é criada; `DocumentCheckedOut` está no outbox com payload exato; leitura devolve os nove campos
- **Scenario 2 (Failure Mode — conflito/`MANAGE`)**: lock ativo e force-unlock sem permissão
  - **Given** lock ativo de outro holder e chamador sem `MANAGE`
  - **When** `checkOut` e `forceUnlock` são chamados
  - **Then** check-out devolve `409 DOCUMENT_LOCKED` com somente `holderCompanyUserId`; force-unlock devolve `403 LOCK_MANAGE_REQUIRED`; nenhum evento novo é gravado
- **Scenario 3 (Edge Case / Idempotência)**: renovação e takeover
  - **Given** lock do próprio holder com `expires_at` próximo e, em outro caso, `expires_at <= now()`
  - **When** o mesmo holder renova e um segundo membro faz takeover
  - **Then** renovação mantém `lockToken` e não emite evento; takeover gera token novo, emite `DocumentCheckedOut` e métricas `document_checkout_success`/`document_checkout_conflict` são incrementadas

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/document/impl/src/test/java/br/com/fusionlf/ecm/document/impl/service/DocumentLockServiceImplTest.java`: **primeiro**, escrever `checkoutRenewsSameHolderWithoutEvent`, `checkoutActiveHolderConflictExposesOnlyHolderId`, `checkoutExpiredTakeoverRotatesToken`, `forceUnlockRequiresManage`, `metricsAreNamed` (RED).
- [x] `backend/document/impl/src/test/java/br/com/fusionlf/ecm/document/impl/events/DocumentLockEventPublisherTest.java`: **primeiro**, escrever `eventWireContractIsFrozen`, `payloadHasNoSecrets`, `logsAreSanitized` para `DocumentCheckedOut`/`Discarded`/`ForceReleased` (RED).
- [x] `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/events/DocumentLockEventPublisher.java`: montar `OutboundEvent` com `aggregateType=DOCUMENT`, `aggregateId=documentId`, payload e chaves da SPEC §6; chamar a porta na tx do chamador.
- [x] `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/DocumentLockServiceImpl.java`: implementar `checkOut`, `find`, `discard`, `forceUnlock`, decisão renovação/`409`/takeover, `AclGate` e contadores.
- [x] Reexecutar os testes direcionados (GREEN) e conferir que nenhum evento foi publicado nos caminhos de falha.

#### 🏁 Definition of Done (DoD)
- [x] Testes escritos antes de `DocumentLockServiceImpl` e `DocumentLockEventPublisher`; RED e GREEN registrados.
- [x] Renovação estável sem evento; takeover com token novo e evento.
- [x] Force-unlock com `MANAGE`; `409` sem PII; logs sanitizados.
- [x] Payload, `eventType` e `idempotencyKey` idênticos à SPEC §6.

---

### Task `BE-04`: Guard centralizado em todos os caminhos de versão
*Mapped directly from PLAN.md*

- **Constraint Ref**: RF-C09-07, RNF-C09-08, ADR-C09-02
- **Depends on (PLAN)**: BE-03
- **Dependency Type**: Hard
- **Layer**: Application
- **Task Type**: Domain
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `DocumentVersionServiceImpl` (guard + caminho interno), `DocumentVersionLockGuardTest`
- **Framework Detail**: `@Transactional(REQUIRED)` existente; `DocumentLockRepository` por `document_id`

#### 📝 Context & Domain Impact
- **Description**: escrever o teste do guard antes de alterar o serviço de versão; cobrir as seis assinaturas públicas que criam versão e preservar um caminho interno para o check-in.
- **Domain Impact**: nenhuma versão pode nascer enquanto existir lock ativo, inclusive quando o chamador é o holder.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: guard no serviço, não no controller; `409 DOCUMENT_LOCKED` antes de storage/ACL/write; nenhuma assinatura pública removida; check-in usa método interno sem guard.
- **Failure Mode**: `POST /versions` ou `/restore` criam versão concorrente durante edição; holder se auto-burla; assinatura pública quebrada.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: sem lock, versão normal
  - **Given** documento sem lock e usuário com `WRITE`
  - **When** qualquer uma das seis assinaturas de criação/restauração é chamada
  - **Then** comportamento C-06 permanece idêntico (`VersionKind`, numeração e eventos inalterados)
- **Scenario 2 (Failure Mode — lock do holder)**: todas as rotas bloqueadas
  - **Given** lock ativo pertencente ao próprio chamador
  - **When** `createVersion` (2 overloads), `createMetadataOnlyVersion` (2) ou `restore` (2) é chamado
  - **Then** falha com `409 DOCUMENT_LOCKED`, sem storage, sem gravação de versão e sem `VersionCreated`
- **Scenario 3 (Edge Case / Idempotência)**: compatibilidade
  - **Given** as assinaturas públicas atuais de `DocumentVersionService`
  - **When** `publicSignaturesUnchanged` roda por reflection
  - **Then** nenhuma assinatura foi removida ou renomeada; o caminho interno usado pelo check-in não é exposto na interface

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/document/impl/src/test/java/br/com/fusionlf/ecm/document/impl/service/DocumentVersionLockGuardTest.java`: **primeiro**, escrever `guardBlocksAllSixPublicVersionMethods`, `guardBlocksHolderItself` e `publicSignaturesUnchanged` (RED).
- [x] `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/DocumentVersionServiceImpl.java`: adicionar verificação de lock no início dos seis métodos públicos e extrair método interno sem guard para o check-in.
- [x] Reexecutar `DocumentVersionServiceImplTest`, `DocumentVersionKindServiceTest`, `DocumentVersionServiceAclTest` e o novo teste (GREEN); `ConcurrencyIT`/`VersionKindIT` ficam para BE-07.

#### 🏁 Definition of Done (DoD)
- [x] Teste escrito antes da alteração em `DocumentVersionServiceImpl`; RED e GREEN registrados.
- [x] Seis métodos públicos protegidos; lock do holder também bloqueia.
- [x] Nenhuma assinatura pública removida; nenhuma regra de `VersionKind` alterada.
- [x] Guard não vive no controller.

---

### Task `BE-05`: Check-in atômico e evento `DocumentCheckedIn`
*Mapped directly from PLAN.md*

- **Constraint Ref**: RF-C09-08/09/10/11, RNF-C09-03/04/05/06, ADR-C09-03/06
- **Depends on (PLAN)**: BE-04
- **Dependency Type**: Hard
- **Layer**: Application + Event
- **Task Type**: Domain + Event
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `DocumentLockServiceImpl.checkIn`, `DocumentLockEventPublisher` (`DocumentCheckedIn`)
- **Framework Detail**: `@Transactional(REQUIRED)`, caminho interno de `DocumentVersionServiceImpl`, `DELETE … WHERE document_id = ? AND lock_token = ?`

#### 📝 Context & Domain Impact
- **Description**: implementar a única saída de `LOCKED` que gera versão, com validação de comentário, CAS de token e publicação do evento na mesma transação.
- **Domain Impact**: `LOCKED → CHECKED_IN`; token obsoleto não pode remover lock de takeover mais novo.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: `lockToken` obrigatório; `trim(comment).length() >= 10` ⇒ `422`; token divergente ⇒ `409`; se expirado, comparar token enviado ao vigente antes da rotação; versão e delete lock na mesma tx; rollback também remove o evento.
- **Failure Mode**: versão órfã, lock preso, comentário curto aceito ou token antigo removendo lock novo.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: check-in atômico
  - **Given** lock ativo com token `T`, `baseVersionId` e `comment` capturados
  - **When** `checkIn(documentId, T, comment, file, metadataJson, versionKind)` roda
  - **Then** exatamente uma versão nova é criada pelo caminho interno, a linha de lock é removida, `VersionResponseDTO` é devolvido pelo controller e `DocumentCheckedIn` está no outbox com `versionNumber`, `versionKind`, `baseVersionId` e `comment`
- **Scenario 2 (Failure Mode — comentário/token)**: nada é gravado
  - **Given** `comment` com 9 caracteres após trim, ou token diferente do vigente
  - **When** `checkIn` roda
  - **Then** `422 DOCUMENT_CHECKIN_COMMENT_REQUIRED` ou `409 DOCUMENT_LOCK_CONFLICT`; nenhuma versão, nenhuma remoção e nenhum evento
- **Scenario 3 (Edge Case / Idempotência)**: rollback e stale takeover
  - **Given** uma exceção após a criação da versão e, em outro caso, um takeover que rotacionou o token
  - **When** as transações são executadas
  - **Then** no rollback não há versão, lock ou evento; com token antigo o check-in falha `409` e o lock novo permanece

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/document/impl/src/test/java/br/com/fusionlf/ecm/document/impl/service/DocumentLockServiceImplTest.java`: **primeiro**, estender com `checkinCreatesVersionAndDeletesLockInSameTx`, `checkinCommentValidation`, `checkinWithStaleToken409`, `checkinExpiredTakeoverUsesCurrentToken` e `checkinRollbackLeavesNoVersionNoLockNoEvent` (RED).
- [x] `backend/document/impl/src/test/java/br/com/fusionlf/ecm/document/impl/events/DocumentLockEventPublisherTest.java`: **primeiro**, estender `eventWireContractIsFrozen` com o payload exato de `DocumentCheckedIn` (RED).
- [x] `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/DocumentLockServiceImpl.java`: implementar `checkIn` com validação, CAS de token, chamada ao método interno de versão e remoção do lock na mesma tx.
- [x] `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/events/DocumentLockEventPublisher.java`: publicar `DocumentCheckedIn` com a chave `document-lock:{documentId}:{lockToken}:checked-in`.
- [x] Reexecutar os testes direcionados e `DocumentVersionLockGuardTest` (GREEN); confirmar que o guard não foi reaplicado no caminho interno.

#### 🏁 Definition of Done (DoD)
- [x] Testes escritos antes da implementação de `checkIn`; RED e GREEN registrados.
- [x] Versão + delete lock na mesma transação; rollback provado nos três lados.
- [x] Comentário ≥ 10 após trim e token CAS respeitados.
- [x] `DocumentCheckedIn` com payload e chave congelados; sem novo overload público de versão.

---

### Task `BE-06`: Controller, DTO e contrato HTTP exato
*Mapped directly from PLAN.md*

- **Constraint Ref**: RF-C09-04/05/06/08/13/14, RNF-C09-02/04, ADR-C09-04
- **Depends on (PLAN)**: BE-05
- **Dependency Type**: Hard
- **Layer**: Interface
- **Task Type**: API
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: No
- **Artifact**: `DocumentLockControllerV1`, `DocumentLockResponseDTO`, `DocumentLockWebContractTest`
- **Framework Detail**: `AbstractController`, `@TenantScoped`, `@HasPermission`, `@Valid`, `VersionResponseDTO` existente

#### 📝 Context & Domain Impact
- **Description**: escrever o teste de contrato antes do controller e expor apenas as cinco rotas aprovadas, sem regra de negócio e sem aceitar `companyId` do cliente.
- **Domain Impact**: nenhuma regra nova; apenas tradução HTTP dos erros e do agregado.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: L1 `DOCUMENT_READ`/`DOCUMENT_WRITE`; L2 `READ`/`WRITE`/`MANAGE` no serviço; rotas `/internal/documents/{documentId}/...` sem `/v1`; `GET` com exatamente nove campos; `409` só com `holderCompanyUserId`; `@TenantScoped` e `@Valid`.
- **Failure Mode**: rota pública, campo de holder com PII, parâmetro `companyId` aceito ou L1 de force-unlock trocado por `MANAGE`.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: cinco rotas contratadas
  - **Given** token com `company_id` e membro com `WRITE`
  - **When** o contrato é inspecionado e as rotas são chamadas
  - **Then** `GET /lock` devolve os nove campos ou `204`, `POST /check-out` devolve `200`, `DELETE /lock` devolve `204`, `POST /check-in` devolve `201` com `VersionResponseDTO` e `POST /force-unlock` devolve `204` somente com `MANAGE`
- **Scenario 2 (Failure Mode — erro/tenant)**: matriz da proposta
  - **Given** lock de outro holder, token divergente, comentário curto ou documento de outro tenant
  - **When** as rotas são chamadas
  - **Then** `409` traz `errorCode` e somente `holderCompanyUserId`, `422`/`409`/`403` são distintos e cross-tenant é `404` uniforme sem pista de existência
- **Scenario 3 (Edge Case / Idempotência)**: renovação e responses
  - **Given** duas chamadas `POST /check-out` pelo mesmo holder
  - **When** ambas terminam
  - **Then** o mesmo `lockToken` é devolvido nas duas, `expiresAt` avança e nenhum campo extra aparece no DTO

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/document/web/internal/src/test/java/br/com/fusionlf/ecm/document/web/internal/controller/DocumentLockWebContractTest.java`: **primeiro**, escrever asserts de mapping, anotações, parâmetros proibidos, nove campos do DTO e matriz de erro (RED).
- [x] `backend/document/web/internal/src/main/java/br/com/fusionlf/ecm/document/web/internal/dto/DocumentLockResponseDTO.java`: criar DTO somente com `documentId`, `companyId`, `lockToken`, `holderCompanyUserId`, `baseVersionId`, `comment`, `acquiredAt`, `expiresAt`, `expired`.
- [x] `backend/document/web/internal/src/main/java/br/com/fusionlf/ecm/document/web/internal/controller/DocumentLockControllerV1.java`: implementar as cinco rotas, `@TenantScoped`, `@HasPermission`, `@Valid` e delegação integral ao `DocumentLockService`.
- [x] Reexecutar o teste de contrato e os testes de serviço (GREEN); conferir que nenhuma regra de negócio entrou no controller.

#### 🏁 Definition of Done (DoD)
- [x] Teste de contrato escrito antes do controller e do DTO; RED e GREEN registrados.
- [x] Cinco rotas em `/internal`, sem `/v1`; L1 e L2 conforme a proposta §5.
- [x] `GET /lock` com nove campos exatos; `409` sem e-mail/nome/token; nenhum `companyId` do cliente.
- [x] `PermissionLevel.WRITE` usado; nenhum `EDIT` ou código L1 novo.

---

### Task `BE-07`: Integração, eventos no relay, regressão e gate
*Mapped directly from PLAN.md*

- **Constraint Ref**: RF-C09-02/03/04/05/06/07/08/09/10/11/12/13/14/15, RNF-C09-01/02/03/04/05/06/07/08
- **Depends on (PLAN)**: BE-06
- **Dependency Type**: Hard
- **Layer**: Integration / Gate
- **Task Type**: Test
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `DocumentLockIT`, `DocumentLockScopeTest`, `AGENTS.md` (nota de estado), relatórios Surefire/Failsafe
- **Framework Detail**: JUnit 5 + Failsafe + `AbstractIT` (PostgreSQL 16) + `DatabaseCleaner.reset()` + `mvn clean install` com JDK 21/Docker

#### 📝 Context & Domain Impact
- **Description**: escrever primeiro os ITs e o teste de escopo que provam a proposta §8, incluindo rollback, concorrência, cross-tenant e auditoria; só depois alterar a nota de estado e rodar o gate.
- **Domain Impact**: nenhuma alteração de domínio; validação de que os quatro eventos chegam ao outbox seguido pelo relay C-08 inalterado e que os caminhos antigos continuam íntegros.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: `AbstractIT`, `DatabaseCleaner.reset()`, sem `@Disabled`, sem H2, sem `@SpringBootTest` novo; `mvn clean install` sem `-DskipTests`/`-DskipITs`; whitelist = `document/{api,impl,dbupdate,web/internal}`, `application.properties`, testes C-09 e a nota em `AGENTS.md`.
- **Failure Mode**: IT verde com banco errado, gateway de escopo inflado, regressão silenciosa em `ConcurrencyIT`/`VersionKindIT`/`TenantAdminRootGrantTransactionIT` ou relatório Failsafe sem `DocumentLockIT`.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: cenários completos da proposta
  - **Given** `AbstractIT` com PostgreSQL 16 e dois tenants
  - **When** `DocumentLockIT` roda pelo Failsafe
  - **Then** passam: aquisição atômica com perdedor `409`, check-in com versão + delete lock na mesma tx, validação de comentário, persistência de `base_version_id`/`comment`, takeover com perdedor `409`, discard pelo holder, force-unlock por `MANAGE` com evento no outbox, guard em `POST /versions`/metadata-only/restore inclusive para o holder, cross-tenant `404`, rollback sem versão/lock/evento e os quatro eventos com wire congelado
- **Scenario 2 (Failure Mode — escopo/regressão)**: diff ou IT proibido
  - **Given** alteração em `documents`, migration aplicada, frontend, `audit_event`, Quartz, `docker/`, `docs/onprem.md`, C-07 archive ou listener existente
  - **When** `DocumentLockScopeTest` e o gate rodam
  - **Then** o teste falha nomeando o arquivo e nenhum fechamento é permitido; `ConcurrencyIT`, `VersionKindIT` e `TenantAdminRootGrantTransactionIT` permanecem verdes sem edição
- **Scenario 3 (Edge Case / Idempotência)**: reexecução do gate
  - **Given** `mvn clean install` já executado uma vez
  - **When** é repetido sem mudança de código
  - **Then** `20261216001` continua com uma única linha em `flyway_schema_history`, os quatro eventos mantêm as mesmas chaves e os relatórios Failsafe listam `DocumentLockIT` com 0 falhas/0 erros/0 skips

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/document/DocumentLockIT.java`: **primeiro**, escrever os métodos `checkoutAcquiresAtomically`, `checkoutSameHolderRenewsWithoutEvent`, `checkoutExpiredTakeoverRotatesToken`, `baseVersionAndCommentPersisted`, `getLockReturnsExactFields`, `discardByHolderEmitsEvent`, `forceUnlockRequiresManageAndEmitsAuditableEvent`, `versionAndRestorePathsBlockedIncludingHolder`, `checkinCreatesVersionAndDeletesLockInSameTx`, `checkinCommentValidation`, `checkinRollbackLeavesNoVersionAndNoLock`, `checkinWithStaleToken409`, `staleTakeoverLoserGets409`, `eventWireContractIsFrozen`, `crossTenantReturns404`, `errorMatrixIsExact`, `noLockColumnInDocuments` e `holderForeignKeyRejectsCrossTenant` (RED).
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/document/DocumentLockScopeTest.java`: **primeiro**, escrever varredura estática da whitelist e da ausência de `@RabbitListener`, Quartz, `audit_event` e coluna de lock em `documents` (RED).
- [x] `AGENTS.md`: **depois dos testes**, acrescentar somente a nota de estado C-09 no item **Estado atual** de `## Repo Layout — Monólito Modular`, conforme `SPEC.md` §11.
- [x] Executar `ConcurrencyIT`, `VersionKindIT` e `TenantAdminRootGrantTransactionIT` sem editá-los.
- [x] Executar `mvn clean install` em `backend/` com `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu`, sem `-DskipTests`, sem `-DskipITs`, sem `@Disabled`.
- [x] Revisar relatórios Surefire/Failsafe, `git diff --name-only` e registrar VERIFY/estado no fechamento do ciclo; sem commit automático.

#### 🏁 Definition of Done (DoD)
- [x] ITs e teste de escopo escritos antes da edição de `AGENTS.md`; RED e GREEN registrados.
- [x] `DocumentLockIT` listado no Failsafe com todos os cenários da proposta §8 e 0 falhas.
- [x] Quatro eventos no outbox com nomes/payload/chaves exatos; rollback sem evento.
- [x] Três ITs de regressão verdes sem edição; nenhuma topologia ou listener alterado.
- [x] `mvn clean install` verde, sem skip; nota em `AGENTS.md` limitada ao texto aprovado.

---

## 5. Coverage Validation

### 5.1 RF/RNF → Task (espelho de SPEC §9.1 e PLAN §10.1)
| RF/RNF | Task | Coberto? |
|---|---|---|
| RF-C09-01 | BE-01 | ✅ |
| RF-C09-02 | BE-02, BE-07 | ✅ |
| RF-C09-03 | BE-03, BE-07 | ✅ |
| RF-C09-04 | BE-03, BE-06, BE-07 | ✅ |
| RF-C09-05 | BE-03, BE-06, BE-07 | ✅ |
| RF-C09-06 | BE-03, BE-06, BE-07 | ✅ |
| RF-C09-07 | BE-04, BE-07 | ✅ |
| RF-C09-08 | BE-05, BE-06, BE-07 | ✅ |
| RF-C09-09 | BE-03, BE-05, BE-07 | ✅ |
| RF-C09-10 | BE-03, BE-05, BE-07 | ✅ |
| RF-C09-11 | BE-03, BE-05, BE-07 | ✅ |
| RF-C09-12 | BE-01, BE-03, BE-07 | ✅ |
| RF-C09-13 | BE-02, BE-06, BE-07 | ✅ |
| RF-C09-14 | BE-06, BE-07 | ✅ |
| RF-C09-15 | BE-07 | ✅ |
| RNF-C09-01 | BE-01, BE-07 | ✅ |
| RNF-C09-02 | BE-02, BE-03, BE-07 | ✅ |
| RNF-C09-03 | BE-02, BE-03, BE-05, BE-07 | ✅ |
| RNF-C09-04 | BE-03, BE-05, BE-06, BE-07 | ✅ |
| RNF-C09-05 | BE-03, BE-05, BE-07 | ✅ |
| RNF-C09-06 | BE-03, BE-05, BE-07 | ✅ |
| RNF-C09-07 | BE-07 | ✅ |
| RNF-C09-08 | BE-04, BE-07 | ✅ |

### 5.2 Critérios de pronto da proposta → Task
| Critério (`PROPOSAL.md` §7/§8) | Task | Casos |
|---|---|---|
| Tabela `document_lock` fora de `documents` + migration + schema | BE-01, BE-02 | (a), (b) |
| Aquisição atômica, renovação, takeover, expiração | BE-03 | (c) |
| Guard em versão/restore com lock ativo | BE-04, BE-07 | (f) |
| Check-in atômico + comentário + rollback | BE-05, BE-06 | (g), (h) |
| Discard/force-unlock e auditoria no outbox | BE-03, BE-07 | (e), (i) |
| Contrato HTTP e cross-tenant | BE-06, BE-07 | (d), (j) |
| Métricas, logs, escopo e gate | BE-07 | (k), (l) |

### 5.3 Decisões registradas (role do revisor)
| Decisão | Onde está registrada |
|---|---|
| `document_lock` fora de `documents`, ADR-009 honrado | PROPOSAL §2/A2/A9, SPEC ADR-C09-01, PLAN §3, TASKS BE-01/BE-02 |
| Guard centralizado com `409` inclusive para holder | PROPOSAL §2/A10, SPEC ADR-C09-02, PLAN §3, TASKS BE-04 |
| Check-in atômico versão + delete lock | PROPOSAL §2/A4, SPEC ADR-C09-03, PLAN §3, TASKS BE-05 |
| Force-unlock por `MANAGE` + outbox | PROPOSAL §2/A5/A8, SPEC ADR-C09-04, PLAN §3, TASKS BE-03/BE-06 |
| TTL 480 configurável sem heartbeat/Quartz | PROPOSAL §2/A7, SPEC ADR-C09-05, PLAN §2.3, TASKS BE-01/BE-03 |
| Wire de quatro eventos congelado | PROPOSAL §2/A11/§5, SPEC ADR-C09-06/§6, PLAN §9, TASKS BE-03/BE-05 |
| FK composta do holder (mesmo tenant) | PROPOSAL §4 (decisão do implementador), SPEC ADR-C09-07, PLAN §3, TASKS BE-02 |

### 5.4 Checklist
- [x] Todas as tasks do PLAN convertidas (BE-01…BE-07).
- [x] Todos os RF/RNF e critérios de pronto mapeados.
- [x] Cada task tem cenário de sucesso, falha e borda/idempotência.
- [x] Cada task lista arquivo de teste antes do arquivo de implementação.
- [x] Grafo sem ciclos e sem órfãs (todas as sete tasks conectadas).
- [x] Nenhuma macro-tarefa inventada além das sete do PLAN.
- [x] Checkboxes marcados na execução; o rascunho de planejamento foi entregue com todos desmarcados.

## 6. Plan Feedback

- **Sem contradição bloqueante**: `PROPOSAL.md` é a fonte de verdade; este backlog não reabre decisão aprovada.
- **Sete fases**: justificadas em `PLAN.md` §1.1 — guard, check-in e controller têm riscos distintos e não cabem em uma task atômica sem perder rastreabilidade.
- **Consumer N/A**: os quatro eventos não têm consumidor de domínio em C-09 (C-10 consumirá); `capture-all` retém, não consome. Registrado em `PLAN.md` §9.
- **Broker sem código novo**: relay/exchange/fila da C-08 são reutilizados; BE-07 apenas prova que os eventos seguem esse caminho. Nenhum `@RabbitListener` entra no diff.
- **Não verificado nesta fase**: nenhum build, teste, Docker, migration ou edição de código foi executado. Apenas os três artefatos de planejamento foram escritos.
- **Ambiente para execução**: JDK 21 via `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu` e daemon Docker disponível para os ITs; o gate é `mvn clean install` (não `-Pintegration`).
- **Selo do harness**: não publicado conforme `AGENTS.md`; não afeta este planejamento e permanece pendente na contraprova do gate.

### 6.1 Scorecards dos portões (autoaplicados neste rascunho)
| Portão | Item | Resultado | Evidência |
|---|---|---|---|
| SPEC-GATE | 11 itens das seções 1–4 | ✅ 11/11 | `SPEC.md` §10.1; 0 N/A no gate |
| PLAN-GATE | 9 itens | ✅ 9/9 | `PLAN.md` §10.2; eventos com 4 colunas e Consumer N/A justificado |
| TASKS-GATE | Traceability 1:1 | ✅ | IDs do PLAN e das TASKS são exatamente BE-01…BE-07 |
| TASKS-GATE | Metadata Enrichment | ✅ | Prioridade, risco, tipo e dependência preenchidos em cada task |
| TASKS-GATE | Layer-to-Folder Mapping | ✅ | Caminhos físicos completos em cada bloco TDD |
| TASKS-GATE | BDD Scenarios | ✅ | Sucesso, falha e borda/idempotência em cada task |
| TASKS-GATE | TDD Order | ✅ | Teste listado antes da implementação em cada task |
| TASKS-GATE | Granularidade | ✅ | Sete tasks atômicas, uma responsabilidade central cada |
| TASKS-GATE | Mermaid Graph | ✅ | Grafo linear, sem ciclo e sem órfãs |
| TASKS-GATE | Consistency Check | ✅ | Nenhuma macro-tarefa fora do PLAN |
| TASKS-GATE | DoD Per Task | ✅ | DoD explícito em cada task |

**Score SPEC-GATE**: 11/11 = **100%**; **Score PLAN-GATE**: 9/9 = **100%**; **Score TASKS-GATE**: 9/9 = **100%**; 0 N/A sem motivo, 0 gaps 🔴/🟠. Scores autoaplicados nos artefatos; nenhuma execução de build é reivindicada nesta seção e os checkboxes foram entregues desmarcados no rascunho.

---

## 7. Evidência de execução (2026-11-25)

- **BE-01** ✅ — contratos em `document/api`, `DocumentVersionCheckInWriter` (porta estreita para check-in), dependência `platform-api` em `document/impl`, `micrometer-core` gerenciado e `atlas.document.lock-ttl-minutes=${ATLAS_DOCUMENT_LOCK_TTL_MINUTES:480}`. `DocumentApiPurityTest` e `DocumentLockConfigTest` verdes.
- **BE-02** ✅ — `V20261216001__create_document_lock.sql`, `DocumentLockEntity`, `DocumentLockRepository` com insert `ON CONFLICT DO NOTHING` e CAS por token, `SchemaAlignmentTest` verde.
- **BE-03** ✅ — `checkOut`/`find`/`discard`/`forceUnlock`, renovação estável sem evento, takeover com token novo, `409` só com `holderCompanyUserId`, `403 LOCK_MANAGE_REQUIRED`, quatro contadores nomeados e eventos congelados no outbox.
- **BE-04** ✅ — guard nos seis métodos públicos de `DocumentVersionServiceImpl`, inclusive para o holder; assinaturas públicas preservadas; caminho interno sem guard para check-in.
- **BE-05** ✅ — `checkIn` atômico: comentário 10..1000 (422), token CAS (409), takeover expirado, versão criada pelo caminho interno, lock removido, evento `DocumentCheckedIn` e métrica na mesma transação; rollback provado. Injeção via `ObjectProvider<DocumentVersionCheckInWriter>` para não conflitar com `@MockitoBean DocumentVersionService` em ITs antigos.
- **BE-06** ✅ — `DocumentLockControllerV1` com cinco rotas `/internal`, L1 `DOCUMENT_READ`/`DOCUMENT_WRITE`, L2 `READ`/`WRITE`/`MANAGE`, DTO de resposta com nove campos exatos e nenhum `companyId` do cliente.
- **BE-07** ✅ — `DocumentLockIT` **23/0/0/0** com PostgreSQL real; `DocumentLockScopeTest` 4/4; `ConcurrencyIT` 5/0/0/0, `VersionKindIT` 8/0/0/0, `TenantAdminRootGrantTransactionIT` 1/0/0/0, `OnPremSmokeIT` 6/0/0/0 com 41 migrations até `v20261216001`.

**Gate canônico final**: `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -B clean install` em `backend/` → **BUILD SUCCESS**, 53 módulos, 06:22 min, JDK 21 + Docker/PostgreSQL. **2293 testes = 1386 Surefire + 907 Failsafe, 0 falhas / 0 erros / 0 skips**.

**Revisões**: BE-01..BE-04 com 1 🔴 + 3 🟠 corrigidos e re-revisados; BE-05..BE-07 com 1 🔴 + 2 🟠 corrigidos e re-revisados; revisão final de fechamento **PASSED, 0 findings**. Correções runtime registradas: ObjectMapper estático no publisher, fixture `expireLock` com backdating coerente, chave do evento de discard, allowlist dos pinos de migration e injeção lazy do writer. Sem commit automático.
