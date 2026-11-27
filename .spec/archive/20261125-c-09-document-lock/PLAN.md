# Implementation Plan — C-09: Check-in / check-out com `document_lock`

## 1. Context & SPEC Traceability

- **Target Specification**: `.spec/archive/20261125-c-09-document-lock/SPEC.md`
- **Approved source**: `.spec/archive/20261125-c-09-document-lock/PROPOSAL.md` — Opção 1, todas as decisões A1…A11 e emendas de revisão congeladas; nenhuma decisão é reaberta aqui.
- **Goal**: converter 15 RF + 8 RNF em sete tarefas atômicas, TDD-first, sem tocar frontend, `audit_event`, retenção, Quartz, C-07 `docker/`/runbook, migrations aplicadas ou a tabela `documents`.
- **Janela**: imediatamente após C-08; este artefato fixa a ordem de execução, não datas.

### 1.1 SPEC Validation Report
- **Status**: **Validated** — SPEC-GATE 11/11 (100%), 0 gaps 🔴/🟠; `spec-review` 100% dos aplicáveis, Frontend N/A justificado.
- **Gaps/Warnings**: nenhum bloqueante. Três pontos foram convertidos em decisão registrada, não em suposição silenciosa:
  1. a proposta permite ao implementador escolher a forma da FK do holder (§4) → SPEC ADR-C09-07 adota FK composta por tenant, como em `V20260928001`;
  2. `platform/api` não é gerenciado no BOM → `document/impl/pom.xml` declara versão `${project.version}` e escopo `provided`, sem editar `dependencies/pom.xml`;
  3. sete fases em vez de seis: guard centralizado, check-in atômico e controller são responsabilidades distintas e de alto risco; agrupá-las quebraria a granularidade < 2 h.
- **Assumptions Made**: `atlas.document.lock-ttl-minutes` é lido em `document/impl` com `@Value` e default 480; `OutboundEvent` é serializado com o `ObjectMapper` já disponível via `spring-boot-starter-web` em `document/impl`; o holder é `company_user.id` do `CompanyContext`, conforme C-08/ADR-009. Nenhuma dependência nova é adicionada além de `atlas-ecm-platform-api` em `document/impl`.

## 2. Technical Strategy

### 2.1 Backend Strategy
- Java 21 + Spring Boot 4.1.1, monólito modular; nenhum módulo Maven novo — `document/api`, `document/impl`, `document/dbupdate`, `document/web/internal` já existem no reactor.
- `document/api` ganha agregado `DocumentLock`, porta `DocumentLockService` e quatro exceções (todas `BaseException` + `CodedException`) em `domain/`, `service/`, `exception/`. Continua sem JPA, AMQP ou `platform/impl`.
- `document/impl` ganha `DocumentLockEntity` (`@Id` em `document_id`, sem `BaseEntity`), `DocumentLockRepository`, `DocumentLockServiceImpl`, `DocumentLockEventPublisher` e o guard em `DocumentVersionServiceImpl`. Único módulo com dependência `platform/api`.
- `document/dbupdate` ganha apenas `V20261216001__create_document_lock.sql` em `db/migration/document`; `ddl-auto=none` permanece; total de scripts 40 → 41.
- `document/web/internal` ganha `DocumentLockControllerV1`, `DocumentLockResponseDTO` e testes de contrato; cinco rotas em `/internal/documents/{documentId}/...`, sem `/v1`.
- Outbox, relay, exchange `atlas.events` e `capture-all` permanecem intactos (C-08). C-09 só publica quatro `OutboundEvent` na transação do produtor.

### 2.2 Frontend Strategy
- **N/A justificado**: nenhuma tela, componente Vue, store Pinia ou chamada de API nova; a proposta coloca UI de check-out/check-in fora do escopo. Nenhuma task FE foi criada nem omitida por acidente.

### 2.3 Infrastructure Strategy
- `backend/document/impl/pom.xml` recebe `atlas-ecm-platform-api` com `<version>${project.version}</version>` e `<scope>provided</scope>`. `backend/pom.xml`, `backend/document/pom.xml`, `backend/dependencies/pom.xml` e `backend/bootstrap/pom.xml` não mudam.
- `application.properties` recebe `atlas.document.lock-ttl-minutes=${ATLAS_DOCUMENT_LOCK_TTL_MINUTES:480}`; `spring.flyway.locations` não muda (location `document` já existe).
- Topologia RabbitMQ inalterada; nenhum `@RabbitListener`. Config por env, sem segredo novo.
- CI inalterado; gate canônico `mvn clean install` em `backend/` com JDK 21 e Docker. Nenhuma alteração em `docker/`, `docs/onprem.md` ou capacidades arquivadas.

## 3. Architecture Realization & Constraint Mapping

| SPEC Reference | Constraint | Enforcement Point | Failure Mode | Implementation Strategy |
|---|---|---|---|---|
| ADR-C09-01 / RF-C09-02 | `document_lock` fora de `documents` | `V20261216001` + `DocumentLockEntity` | coluna de lock no agregado de conteúdo | tabela nova, PK em `document_id`, nenhum `ALTER TABLE documents` |
| ADR-C09-02 / RF-C09-07 | lock ativo bloqueia todo caminho de versão, inclusive holder | guard no início dos 6 métodos públicos de `DocumentVersionServiceImpl` | versão criada por atalho durante edição | `409 DOCUMENT_LOCKED` antes de storage/ACL/write; check-in usa método interno sem guard |
| ADR-C09-03 / RF-C09-08 | versão + delete lock na mesma tx | `DocumentLockServiceImpl.checkIn` `@Transactional(REQUIRED)` | versão sem remoção ou remoção sem versão | chamar `DocumentVersionServiceImpl` interno e `DELETE … WHERE token = ?` na mesma tx |
| ADR-C09-04 / RF-C09-06 | force-unlock exige `MANAGE` sem novo L1 | `AclGate.require(..., MANAGE)` no serviço; `@HasPermission("DOCUMENT_WRITE")` no controller | admin global destrava sem permissão no recurso | `403 LOCK_MANAGE_REQUIRED`; `PermissionLevel` inalterado |
| ADR-C09-05 / RF-C09-12 | TTL 8 h configurável, sem job | `DocumentLockConfigTest` + cálculo de `expires_at` | lock abandonado eterno ou heartbeat fora do escopo | `expires_at <= now()` derivado; override por `ATLAS_DOCUMENT_LOCK_TTL_MINUTES` |
| ADR-C09-06 / RF-C09-11 | wire de eventos congelado | `DocumentLockEventPublisher` + asserts literais | consumidor C-10 quebrado por rename | 4 `eventType`, `aggregateType=DOCUMENT`, payload e keys exatos da SPEC §6 |
| ADR-C09-07 / RNF-C09-02 | holder do mesmo tenant | FK composta `(company_id, holder_company_user_id)` | lock com sujeito alienígena | mesma forma de `folders.owner_company_user_id`; `404` anti-oráculo na web |
| SPEC §5.3 / RNF-C09-03 | aquisição/takeover/check-in concorrentes | `ON CONFLICT DO NOTHING` + CAS por token | dois donos ou perdedor sobrescrever vencedor | `409 DOCUMENT_LOCKED` / `DOCUMENT_LOCK_CONFLICT`, sem retry automático |
| SPEC §4 / RNF-C09-04 | `409` só com `holderCompanyUserId`; logs sanitizados | exceções `CodedException` + `DocumentLockEventPublisherTest` | vazamento de e-mail/nome/conteúdo | `extraBody()` com um campo apenas; log só ids/token/resultado |
| SPEC §11 / RNF-C09-07 | escopo fechado e nota de estado | `DocumentLockScopeTest` sobre `git diff --name-only` | frontend/audit_event/Quartz/C-07 no diff | whitelist explícita; `AGENTS.md` só recebe a nota C-09 |

## 4. Module & Code Structure

```text
backend/
├── document/
│   ├── api/src/main/java/br/com/fusionlf/ecm/document/api/
│   │   ├── domain/DocumentLock.java
│   │   ├── service/DocumentLockService.java
│   │   └── exception/
│   │       ├── DocumentLockedException.java              (409 + holderCompanyUserId)
│   │       ├── DocumentLockConflictException.java        (409)
│   │       ├── CheckinCommentRequiredException.java      (422)
│   │       ├── LockManageRequiredException.java          (403)
│   │       └── LockHolderRequiredException.java          (403)
│   ├── api/src/test/java/br/com/fusionlf/ecm/document/api/
│   │   ├── domain/DocumentLockTest.java
│   │   └── service/DocumentApiPurityTest.java
│   ├── impl/pom.xml                                      # + atlas-ecm-platform-api (provided)
│   ├── impl/src/main/java/br/com/fusionlf/ecm/document/impl/
│   │   ├── entity/DocumentLockEntity.java
│   │   ├── repository/DocumentLockRepository.java
│   │   ├── service/DocumentLockServiceImpl.java
│   │   ├── service/DocumentVersionServiceImpl.java       # guard + método interno de check-in
│   │   └── events/DocumentLockEventPublisher.java
│   ├── impl/src/test/java/br/com/fusionlf/ecm/document/impl/
│   │   ├── config/DocumentLockConfigTest.java
│   │   ├── service/DocumentLockServiceImplTest.java
│   │   ├── service/DocumentVersionLockGuardTest.java
│   │   └── events/DocumentLockEventPublisherTest.java
│   ├── dbupdate/src/main/resources/db/migration/document/
│   │   └── V20261216001__create_document_lock.sql
│   └── web/internal/src/main/java/br/com/fusionlf/ecm/document/web/internal/
│       ├── controller/DocumentLockControllerV1.java
│       └── dto/DocumentLockResponseDTO.java
│       └── (test) src/test/java/.../controller/DocumentLockWebContractTest.java
└── bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/
    ├── schema/SchemaAlignmentTest.java                    # estendido (DocumentLockEntity)
    └── it/document/DocumentLockIT.java                    # novo, Failsafe
```

| Arquivo / diretório | Responsabilidade | Boundaries & Communication |
|---|---|---|
| `document/api/.../DocumentLock.java` | valor imutável do agregado com os nove campos do GET e `expired` derivado | sem JPA, sem web, sem `platform/impl` |
| `document/api/.../DocumentLockService.java` | operações `checkOut`, `find`, `checkIn`, `discard`, `forceUnlock` | contrato de domínio; parâmetros em `UUID`/`String`/`InputStream` |
| `document/impl/.../DocumentLockRepository.java` | insert `ON CONFLICT DO NOTHING`, update CAS por token, delete CAS, leitura por `document_id` + tenant | native queries onde necessário; sem lógica de negócio |
| `document/impl/.../DocumentLockServiceImpl.java` | TTL, decisão renovação/`409`/takeover, `MANAGE` no force-unlock, tx do check-in | chama `AclGate`, `DocumentVersionServiceImpl` (interno) e `DocumentLockEventPublisher` |
| `document/impl/.../DocumentLockEventPublisher.java` | monta os quatro `OutboundEvent` com payload congelado e chama `AsyncDomainEventPublisher` | único ponto que conhece `platform/api`; serialização JSON local |
| `document/impl/.../DocumentVersionServiceImpl.java` | guard de lock nos 6 métodos públicos que criam versão | nenhuma assinatura pública removida; método interno sem guard para check-in |
| `document/web/internal/.../DocumentLockControllerV1.java` | cinco rotas, `@TenantScoped`, `@HasPermission`, `@Valid`, mapeamento de erro | sem regra de negócio; `companyId` nunca recebido do cliente |
| `V20261216001__create_document_lock.sql` | tabela, CHECK, FKs e índice `(company_id, expires_at)` | Flyway lê `classpath:db/migration/document`; nenhum backfill |
| `bootstrap/.../it/document/DocumentLockIT.java` | todos os cenários de integração da proposta §8 | `AbstractIT`, PostgreSQL 16, `DatabaseCleaner.reset()` |

**Flyway location exata**: `classpath:db/migration/document` — já configurada; a migration fica em `backend/document/dbupdate/src/main/resources/db/migration/document/V20261216001__create_document_lock.sql`. Nenhum módulo, `platform/web` ou `frontend/` é criado.

## 5. Risks & Complexity Analysis

- **🔥 CRITICAL RISK: corrida check-in × force-unlock/takeover** — CAS por `lock_token` + `ON CONFLICT DO NOTHING` + `409` sem retry; `DocumentLockIT.checkinWithStaleToken409` e `staleTakeoverLoserGets409`.
- **🔥 CRITICAL RISK: versão criada sem remover lock (ou vice-versa)** — única transação em `checkIn`; `checkinRollbackLeavesNoVersionAndNoLock` afirma os dois lados.
- **🔥 CRITICAL RISK: cross-tenant** — `company_id` do `CompanyContext`, FK composta de holder, `404` uniforme em cinco rotas; `crossTenantReturns404` e `holderForeignKeyRejectsCrossTenant`.
- **🔥 CRITICAL RISK: bypass do guard por caminho antigo de versão** — guard centralizado em `DocumentVersionServiceImpl`, incluindo restore; `versionAndRestorePathsBlockedIncludingHolder` e `publicSignaturesUnchanged`.
- **Médio: lock abandonado** — TTL 480 min configurável, takeover e force-unlock; heartbeat fica para Beta+1 (ADR-009).
- **Médio: evento publicado fora da tx** — `publish` exige transação ativa (C-08) e rollback é testado; nenhum listener síncrono é tocado.
- **Médio: quebra do contrato C-10** — payload e `eventType` congelados com teste literal.
- **Baixo: escopo inflado** — `DocumentLockScopeTest` falha se frontend, `audit_event`, Quartz, `docker/`, C-07, migrations aplicadas ou `documents` entrarem no diff.

## 6. Implementation Phases & Dependencies

### Phase 1 — Fundação, contratos e config (BE-01)
- **Dependencies**: nenhuma.
- **Scope**: testes estáticos RED → `DocumentLock`/`DocumentLockService`/exceções em `document/api`, dependência `platform/api` em `document/impl`, chave TTL em `application.properties`.

### Phase 2 — Schema e repositório (BE-02)
- **Dependencies**: BE-01.
- **Scope**: `SchemaAlignmentTest` RED → `V20261216001`, `DocumentLockEntity`, `DocumentLockRepository` com operações atômicas.

### Phase 3 — Ciclo de vida do lock e eventos (BE-03)
- **Dependencies**: BE-02.
- **Scope**: `DocumentLockServiceImplTest`/`DocumentLockEventPublisherTest` RED → check-out, `GET`, discard, force-unlock, `DocumentCheckedOut`/`Discarded`/`ForceReleased`, métricas.

### Phase 4 — Guard centralizado (BE-04)
- **Dependencies**: BE-03.
- **Scope**: `DocumentVersionLockGuardTest` RED → guard nos 6 métodos públicos e método interno sem guard para check-in; assinaturas preservadas.

### Phase 5 — Check-in atômico (BE-05)
- **Dependencies**: BE-04.
- **Scope**: teste de transação RED → validação de `lockToken`/`comment`, takeover + check-in, versão única, delete lock, `DocumentCheckedIn`.

### Phase 6 — Controller e contrato HTTP (BE-06)
- **Dependencies**: BE-05.
- **Scope**: `DocumentLockWebContractTest` RED → `DocumentLockControllerV1`, `DocumentLockResponseDTO`, L1/L2 e matriz de erro da proposta §5.

### Phase 7 — Integração, broker, regressão e gate (BE-07)
- **Dependencies**: BE-06.
- **Scope**: `DocumentLockIT` RED → todos os cenários da proposta §8, verificação de que os quatro eventos seguem pelo relay C-08 sem alteração de topologia, `DocumentLockScopeTest`, três ITs de regressão, `mvn clean install`, nota em `AGENTS.md`.

## 7. Critical Execution Path

`BE-01` → `BE-02` → `BE-03` → `BE-04` → `BE-05` → `BE-06` → `BE-07`

Caminho mínimo: contratos/config → migration/repositório → ciclo de vida do lock → guard → check-in atômico → HTTP → IT/gate. Não há task frontend, Quartz, webhook, OCR, `audit_event` ou retenção no caminho.

## 8. Atomic Task Breakdown & Execution Graph

### Backend Tasks (Phase 1–7 — `document/*` e `bootstrap`)

- **[BE-01]** [ ] `DocumentApiPurityTest`/`DocumentLockConfigTest` RED; criar contratos `DocumentLock`, `DocumentLockService` e exceções coded em `document/api`, dependência `platform/api` em `document/impl` e `atlas.document.lock-ttl-minutes`
  - **Depends on**: none
  - **Layer**: Domain contract + Infrastructure
  - **Artifact**: `backend/document/api/src/main/java/br/com/fusionlf/ecm/document/api/domain/DocumentLock.java`, `.../service/DocumentLockService.java`, `.../exception/{DocumentLockedException,DocumentLockConflictException,CheckinCommentRequiredException,LockManageRequiredException,LockHolderRequiredException}.java`, `backend/document/impl/pom.xml`, `backend/bootstrap/src/main/resources/application.properties`
  - **Enforcement**: nenhum `PermissionLevel.EDIT`; `document/api` sem `platform/impl`/JPA/AMQP; TTL default `480` com override por env
  - **Constraint Ref**: RF-C09-01, RF-C09-12, RNF-C09-01, ADR-C09-04/05/06
  - **Framework Detail**: `BaseException` + `CodedException` para `GlobalExceptionHandler`; `@Value("${atlas.document.lock-ttl-minutes:480}")` em `document/impl`

- **[BE-02]** [ ] `SchemaAlignmentTest` RED; criar `V20261216001__create_document_lock.sql`, `DocumentLockEntity` e `DocumentLockRepository` com insert/update/delete CAS
  - **Depends on**: BE-01
  - **Layer**: Data
  - **Artifact**: `backend/document/dbupdate/src/main/resources/db/migration/document/V20261216001__create_document_lock.sql`, `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/entity/DocumentLockEntity.java`, `.../repository/DocumentLockRepository.java`, extensão de `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/schema/SchemaAlignmentTest.java`
  - **Enforcement**: PK em `document_id`, FK composta do holder, CHECK de expiração, índice `(company_id, expires_at)`, nenhuma coluna em `documents`
  - **Constraint Ref**: RF-C09-02, RF-C09-13, RNF-C09-02/03, ADR-C09-01/07
  - **Framework Detail**: Flyway + JPA; `@Id` natural em `documentId` sem `BaseEntity`; native query `ON CONFLICT DO NOTHING`

- **[BE-03]** [ ] `DocumentLockServiceImplTest`/`DocumentLockEventPublisherTest` RED; implementar check-out, `GET`, discard, force-unlock e os eventos `DocumentCheckedOut`, `DocumentLockDiscarded`, `DocumentLockForceReleased`
  - **Depends on**: BE-02
  - **Layer**: Application + Event
  - **Artifact**: `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/DocumentLockServiceImpl.java`, `.../events/DocumentLockEventPublisher.java`, `backend/document/impl/src/test/java/br/com/fusionlf/ecm/document/impl/service/DocumentLockServiceImplTest.java`, `.../events/DocumentLockEventPublisherTest.java`
  - **Enforcement**: renovação com token estável e sem evento; `409` com holder id apenas; `MANAGE` no force-unlock; `403 LOCK_MANAGE_REQUIRED`; payload e chaves congelados
  - **Constraint Ref**: RF-C09-03/04/05/06/09/10/11/12, RNF-C09-02/03/04/05/06, ADR-C09-04/05/06
  - **Framework Detail**: `AclGate.require(..., WRITE|MANAGE)`, `AsyncDomainEventPublisher.publish(OutboundEvent)` na tx do produtor, `MeterRegistry` com quatro contadores

- **[BE-04]** [ ] `DocumentVersionLockGuardTest` RED; inserir guard de lock nos seis métodos públicos de versão e expor método interno sem guard para check-in
  - **Depends on**: BE-03
  - **Layer**: Application
  - **Artifact**: `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/DocumentVersionServiceImpl.java`, `backend/document/impl/src/test/java/br/com/fusionlf/ecm/document/impl/service/DocumentVersionLockGuardTest.java`
  - **Enforcement**: qualquer lock ativo ⇒ `409 DOCUMENT_LOCKED`, inclusive holder; nenhuma assinatura pública removida
  - **Constraint Ref**: RF-C09-07, RNF-C09-08, ADR-C09-02
  - **Framework Detail**: guard antes de storage/ACL/write; `@Transactional(REQUIRED)` existente preservado

- **[BE-05]** [ ] teste de transação RED; implementar check-in atômico com validação de `lockToken`/`comment`, takeover de expirado e `DocumentCheckedIn`
  - **Depends on**: BE-04
  - **Layer**: Application + Event
  - **Artifact**: `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/DocumentLockServiceImpl.java` (método `checkIn`), `.../events/DocumentLockEventPublisher.java` (evento `DocumentCheckedIn`), extensão de `DocumentLockServiceImplTest` e `DocumentLockEventPublisherTest`
  - **Enforcement**: `trim(comment).length() >= 10` ⇒ `422`; token divergente ⇒ `409`; versão única + delete lock na mesma tx; rollback sem versão, sem lock e sem evento
  - **Constraint Ref**: RF-C09-08/09/10/11, RNF-C09-03/04/05/06, ADR-C09-03/06
  - **Framework Detail**: caminho interno de `DocumentVersionServiceImpl`; `DELETE … WHERE document_id = ? AND lock_token = ?`

- **[BE-06]** [ ] `DocumentLockWebContractTest` RED; criar controller e DTO de resposta com as cinco rotas, L1/L2 e matriz de erro da proposta §5
  - **Depends on**: BE-05
  - **Layer**: Interface
  - **Artifact**: `backend/document/web/internal/src/main/java/br/com/fusionlf/ecm/document/web/internal/controller/DocumentLockControllerV1.java`, `.../dto/DocumentLockResponseDTO.java`, `backend/document/web/internal/src/test/java/br/com/fusionlf/ecm/document/web/internal/controller/DocumentLockWebContractTest.java`
  - **Enforcement**: `@TenantScoped`, `@HasPermission("DOCUMENT_READ"|"DOCUMENT_WRITE")`, `AclGate` `READ`/`WRITE`/`MANAGE` no serviço; `GET` com nove campos exatos; `409` só com `holderCompanyUserId`; sem `companyId` do cliente
  - **Constraint Ref**: RF-C09-04/05/06/08/13/14, RNF-C09-02/04, ADR-C09-04
  - **Framework Detail**: `AbstractController`, `VersionResponseDTO` existente, `@Valid` em DTOs de entrada, `@RequestParam` para `lockToken`/`comment`/`reason`

- **[BE-07]** [ ] `DocumentLockIT`/`DocumentLockScopeTest` RED; provar integração, entrega dos quatro eventos pelo relay C-08, regressões, gate canônico e nota de estado
  - **Depends on**: BE-06
  - **Layer**: Integration / Gate
  - **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/document/DocumentLockIT.java`, `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/document/DocumentLockScopeTest.java`, `AGENTS.md` (nota de estado), relatórios Surefire/Failsafe
  - **Enforcement**: PostgreSQL 16 via `AbstractIT`, `DatabaseCleaner.reset()`, sem `@Disabled`; `ConcurrencyIT`, `VersionKindIT` e `TenantAdminRootGrantTransactionIT` verdes sem edição; `mvn clean install` sem skip; whitelist de diff
  - **Constraint Ref**: RF-C09-02/03/04/05/06/07/08/09/10/11/12/13/14/15, RNF-C09-01/02/03/04/05/06/07/08
  - **Framework Detail**: JDK 21 via `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu`, Docker, Failsafe no `install`, `git diff --name-only`

### Frontend Tasks
**N/A justificado** — nenhuma tela, Pinia ou endpoint público (SPEC §2/§11); nenhuma task FE foi criada nem omitida por acidente.

## 9. Event Implementation Mapping (MANDATORY)

| Event Name | Producer Task ID | Outbox Task ID | Broker Task ID | Consumer Task ID |
|---|---|---|---|---|
| `DocumentCheckedOut` | BE-03 (checkout novo/takeover) | BE-01 (dependência `platform/api` + contrato `OutboundEvent` disponível em `document/impl`; `OutboxWriter` C-08 inalterado) | BE-07 (IT afirma linha `PENDING` e trânsito pelo relay/exchange C-08; nenhuma topologia nova) | **N/A justificado** — C-10 consumirá depois; `atlas.events.capture-all` só retém (SPEC §6) |
| `DocumentCheckedIn` | BE-05 (check-in) | BE-01 (mesma porta; publicação na tx do produtor) | BE-07 (mesmo relay C-08, sem alteração) | **N/A justificado** — C-10 consumirá depois |
| `DocumentLockDiscarded` | BE-03 (cancelamento pelo holder) | BE-01 (mesma porta) | BE-07 (mesmo relay C-08) | **N/A justificado** — C-10 consumirá depois |
| `DocumentLockForceReleased` | BE-03 (force-unlock por `MANAGE`) | BE-01 (mesma porta) | BE-07 (mesmo relay C-08) | **N/A justificado** — C-10 consumirá depois |

Os quatro eventos têm `aggregateType = DOCUMENT`, `aggregateId = documentId.toString()` e payload/chaves exatamente como em `SPEC.md` §6. Nenhum `@RabbitListener`, fila ou exchange é criado; `OutboxWriter`, `OutboxRelayService` e `RabbitMqEventSink` da C-08 não entram no diff. Nenhuma task BE é órfã: as sete aparecem em §8, no grafo de `TASKS.md` e na cadeia `BE-01 → … → BE-07`.

## 10. Execution Readiness Checklist

- [ ] Todas as tasks têm dependências válidas (grafo linear, sem ciclo).
- [ ] Cada um dos quatro eventos gerou as quatro colunas do ciclo de vida, com Consumer N/A justificado.
- [ ] Testes obrigatórios de isolamento por tenant e idempotência criados (BE-02, BE-03, BE-05, BE-07).
- [ ] Testes de falha criados (BE-02 schema, BE-03 conflito/`MANAGE`, BE-04 guard, BE-05 rollback/comentário, BE-07 escopo/gate).
- [ ] Infra base vem antes da lógica (BE-01 → BE-02 → BE-03).
- [ ] Caminho crítico contém só o necessário para C-09.

### 10.1 RF/RNF → Task (cobertura 1:1)
| RF / RNF | Task | Arquivo de evidência |
|---|---|---|
| RF-C09-01 / (a) | BE-01 | `DocumentApiPurityTest`, `DocumentLockConfigTest`, `document/impl/pom.xml` |
| RF-C09-02 / (b), (l) | BE-02, BE-07 | `V20261216001`, `SchemaAlignmentTest`, `flyway_schema_history` |
| RF-C09-03 / (c) | BE-03, BE-07 | `DocumentLockServiceImplTest`, `DocumentLockIT.checkout*` |
| RF-C09-04 / (d), (j) | BE-03, BE-06, BE-07 | `DocumentLockIT.getLockReturnsExactFields`, `DocumentLockWebContractTest` |
| RF-C09-05 / (e) | BE-03, BE-06, BE-07 | `DocumentLockIT.discardByHolderEmitsEvent` |
| RF-C09-06 / (e) | BE-03, BE-06, BE-07 | `DocumentLockIT.forceUnlockRequiresManageAndEmitsAuditableEvent` |
| RF-C09-07 / (f) | BE-04, BE-07 | `DocumentVersionLockGuardTest`, `DocumentLockIT.versionAndRestorePathsBlockedIncludingHolder` |
| RF-C09-08 / (g) | BE-05, BE-06, BE-07 | `DocumentLockIT.checkinCreatesVersionAndDeletesLockInSameTx` |
| RF-C09-09 / (h) | BE-03, BE-05, BE-07 | `DocumentLockIT.checkinWithStaleToken409`, `staleTakeoverLoserGets409` |
| RF-C09-10 / (i) | BE-03, BE-05, BE-07 | `DocumentLockIT.baseVersionAndCommentPersisted`, `DocumentLockEventPublisherTest` |
| RF-C09-11 / (i) | BE-03, BE-05, BE-07 | `DocumentLockIT.eventWireContractIsFrozen`, linhas em `domain_event_outbox` |
| RF-C09-12 / (c), (l) | BE-01, BE-03, BE-07 | `DocumentLockConfigTest`, `DocumentLockIT.expiryIsDerivedFromTtl` |
| RF-C09-13 / (j) | BE-02, BE-06, BE-07 | FK composta, `DocumentLockIT.crossTenantReturns404` |
| RF-C09-14 / (d), (j) | BE-06, BE-07 | `DocumentLockWebContractTest`, `DocumentLockIT.errorMatrixIsExact` |
| RF-C09-15 / (l) | BE-07 | `mvn clean install`, `DocumentLockScopeTest`, `AGENTS.md` |
| RNF-C09-01 / (a), (l) | BE-01, BE-07 | `DocumentApiPurityTest`, `dependency:tree`, varredura de `PermissionLevel` |
| RNF-C09-02 / (j) | BE-02, BE-03, BE-07 | FK composta + ITs de tenant |
| RNF-C09-03 / (c), (h) | BE-02, BE-03, BE-05, BE-07 | CAS nos ITs de checkout/takeover/check-in |
| RNF-C09-04 / (k) | BE-03, BE-05, BE-06, BE-07 | body do `409`, `logsAreSanitized` |
| RNF-C09-05 / (k) | BE-03, BE-05, BE-07 | `metricsAreNamed` + ITs |
| RNF-C09-06 / (i) | BE-03, BE-05, BE-07 | `eventWireContractIsFrozen`, `payloadHasNoSecrets` |
| RNF-C09-07 / (l) | BE-07 | `DocumentLockScopeTest`, `git diff --name-only` |
| RNF-C09-08 / (f), (l) | BE-04, BE-07 | `publicSignaturesUnchanged`, três ITs de regressão |

### 10.2 PLAN-GATE scorecard (autoaplicado)
| Item do gate | Resultado | Evidência |
|---|---|---|
| Traceability 1:1 | ✅ | 15 RF + 8 RNF mapeados em §10.1; cada task tem RF/RNF. |
| Constraint Mapping | ✅ | §3 com Constraint → Enforcement → Failure Mode → Strategy. |
| Infra Bootstrap First | ✅ | BE-01 cria contratos/config/dependência antes de BE-02 gravar schema. |
| Execution Graph | ✅ | BE-01 → BE-02 → BE-03 → BE-04 → BE-05 → BE-06 → BE-07 (contrato → dados → app → interface → gate). |
| Critical Execution Path | ✅ | §7 contém só o caminho mínimo de C-09. |
| 4-Task Event Lifecycle | ✅ | §9 com Producer/Outbox/Broker por evento e Consumer N/A justificado em todos (C-10). |
| Mandatory Testing Tasks | ✅ | BE-02/BE-03/BE-06/BE-07 cobrem isolamento multi-tenant. |
| Failure Mode Testing | ✅ | BE-02/BE-03/BE-04/BE-05/BE-07. |
| Idempotency Validation | ✅ | BE-03 renovação sem evento + BE-05 token CAS + BE-07 asserts de chave única. |

**Score PLAN-GATE**: 9 atendidos / 9 aplicáveis = **100%**; 0 N/A; 0 gaps 🔴/🟠. Pontuação autoaplicada neste artefato; nenhuma execução de build é reivindicada.
