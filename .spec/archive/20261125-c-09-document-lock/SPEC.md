# Architecture & Software Specification — C-09: Check-in / check-out com `document_lock`

> **Versão**: v1.0 — 2026-11-25 (congelada a partir do `PROPOSAL.md` aprovado)
> **ID**: `c-09-document-lock`
> **Fonte de verdade**: `.spec/archive/20261125-c-09-document-lock/PROPOSAL.md` (aprovação humana do desenho; nenhuma emenda reabre decisão aqui)
> **Escopo aprovado**: **Opção 1** — tabela `document_lock` fora de `documents`, check-in atômico reaproveitando `DocumentVersionService`, quatro eventos no outbox da C-08. Sem frontend, `audit_event`, retenção, Quartz, heartbeat, mudança em `documents` ou nova permissão L1.

## 1. Architecture Decision Records (ADRs)

> **Numeração**: `ADR-C09-01…ADR-C09-07`, no padrão local usado por C-08 (`ADR-C08-*`) para não colidir com a numeração global. O mapa A1…A11 da proposta está no fim desta seção. Nenhuma decisão aprovada foi reaberta.

### ADR-C09-01 — `document_lock` é agregado separado (proposta A2; ADR-009 honrado)
- **Decisão**: criar `document_lock(document_id UUID PK, …)` em `db/migration/document`, com no máximo uma linha por documento. `documents` não ganha coluna de lock.
- **Contexto**: a proposta rejeita a coluna em `documents` e o `SELECT FOR UPDATE` sem estado persistido. ADR-009/RF-SEC-07 exigem check-out entre requisições, `base_version_id`, comentário, cancelamento pelo holder e force-unlock auditado.
- **Trade-offs**: uma tabela nova e quatro endpoints vs. misturar estado de edição com conteúdo. Aceito: o lock é agregado de colaboração, não metadado de conteúdo.
- **Verificação executável**: `DocumentLockIT.noLockColumnInDocuments` consulta `information_schema.columns` e exige zero colunas `*lock*` em `documents`; `SchemaAlignmentTest` verde com `DocumentLockEntity`.

### ADR-C09-02 — Guard de lock centralizado no serviço de versão (proposta A10)
- **Decisão**: `DocumentVersionServiceImpl` verifica lock ativo em `createVersion` (2 overloads), `createMetadataOnlyVersion` (2) e `restore` (2), falhando `409 DOCUMENT_LOCKED` mesmo para o holder. O check-in chama método interno do mesmo serviço sem reaplicar o guard; nenhuma assinatura pública é removida.
- **Contexto**: o controller não é ponto de confiança: `POST /versions` e `/restore` já existem. Um guard só no controller deixaria caminho alternativo de versão durante lock.
- **Trade-offs**: uma consulta a mais por criação de versão vs. corrida silenciosa entre editores. Aceito; a leitura usa PK por `document_id` e índice `(company_id, expires_at)`.
- **Verificação executável**: `DocumentVersionLockGuardTest` cobre as seis assinaturas; `DocumentLockIT.versionAndRestorePathsBlockedIncludingHolder` prova `409` com lock do próprio usuário.

### ADR-C09-03 — Check-in atômico com versão + remoção do lock (proposta A4)
- **Decisão**: check-in valida `lockToken` e `comment` (trim ≥ 10), chama o caminho interno de criação de versão e remove a linha com `DELETE … WHERE document_id = ? AND lock_token = ?` na mesma transação. Se o lock estiver expirado, o chamador com `WRITE` faz takeover com token novo e check-in na mesma transação, comparando antes o token enviado com o vigente.
- **Contexto**: versão sem remoção travaria o documento para sempre; remoção sem versão perderia a edição.
- **Trade-offs**: transação um pouco maior (storage + JPA) vs. dual write. Aceito: rollback desfaz ambos e nenhum evento é publicado.
- **Verificação executável**: `DocumentLockIT.checkinCreatesVersionAndDeletesLockInSameTx` e `checkinRollbackLeavesNoVersionAndNoLock`.

### ADR-C09-04 — Force-unlock por `MANAGE`, auditoria no outbox (proposta A5/A8)
- **Decisão**: `DOCUMENT_WRITE` continua sendo o L1 de entrada; `AclGate.require(..., PermissionLevel.MANAGE)` é exigido no documento. Sem `MANAGE`, `403 LOCK_MANAGE_REQUIRED`. A auditoria é o evento durável `DocumentLockForceReleased` no outbox até C-10 entregar `audit_event`.
- **Contexto**: não existe `PermissionLevel.EDIT`; criar código L1 novo violaria o catálogo atual. `AclGate` e a cadeia de pastas já existem.
- **Trade-offs**: admin precisa de `MANAGE` no recurso vs. escape global que furaria o isolamento. Aceito.
- **Verificação executável**: `DocumentLockIT.forceUnlockRequiresManageAndEmitsAuditableEvent` + `DocumentLockWebContractTest.forceUnlockHasWriteL1AndManageL2`.

### ADR-C09-05 — TTL de 8 horas configurável, sem heartbeat (proposta A3/A7)
- **Decisão**: `expires_at = now() + atlas.document.lock-ttl-minutes` com default `480` e override por `ATLAS_DOCUMENT_LOCK_TTL_MINUTES`. `EXPIRADO` é derivado por `expires_at <= now()`, sem coluna de status, job, Quartz ou heartbeat.
- **Contexto**: ADR-009/RF-SEC-08 fixam 8 h; heartbeat fica para Beta+1. Mesmo holder renova `expires_at` com token estável e sem evento; takeover rotaciona o token e emite evento.
- **Trade-offs**: lock abandonado só libera por TTL/takeover/force-unlock vs. complexidade de heartbeat. Aceito.
- **Verificação executável**: `DocumentLockConfigTest` afirma `${ATLAS_DOCUMENT_LOCK_TTL_MINUTES:480}` e override; `DocumentLockIT.checkoutSameHolderRenewsWithoutEvent` e `checkoutExpiredTakeoverRotatesToken` com `expires_at` backdated.

### ADR-C09-06 — Contrato de wire congelado (proposta A11)
- **Decisão**: `eventType` exatamente `DocumentCheckedOut`, `DocumentCheckedIn`, `DocumentLockDiscarded`, `DocumentLockForceReleased`; `aggregateType = DOCUMENT`; `aggregateId = documentId.toString()`. Campos e tipos de payload são os da §6. `OutboundEvent` é a porta pura da C-08; `OutboxWriter`, relay, exchange e filas não mudam.
- **Contexto**: C-10 consumirá estes eventos sem retrabalho no domínio; mudar nome de campo quebraria o consumidor futuro.
- **Trade-offs**: contrato rígido agora vs. liberdade de evoluir depois. Aceito: evolução passa por novo `eventType`, nunca por mutação destes.
- **Verificação executável**: `DocumentLockEventPublisherTest` e `DocumentLockIT.eventWireContractIsFrozen` comparam nomes, `aggregateType`, chaves do JSON e `idempotencyKey` com os literais da §6.

### ADR-C09-07 — FK de holder composta por tenant (decisão de implementador permitida pela proposta §4)
- **Decisão**: `company_id UUID NOT NULL REFERENCES company(id)` e `FOREIGN KEY (company_id, holder_company_user_id) REFERENCES company_user(company_id, id) ON DELETE RESTRICT`, seguindo `V20260928001__folder_personal_owner.sql`. `base_version_id REFERENCES document_versions(id) ON DELETE RESTRICT`; `document_id REFERENCES documents(id) ON DELETE CASCADE`.
- **Contexto**: a proposta delega ao implementador a forma da FK com base nas migrations existentes. A FK simples prova existência, mas não coincidência de tenant — problema já resolvido para `folders.owner_company_user_id` (ADR-023).
- **Trade-offs**: uma constraint composta a mais vs. lock com holder alienígena. Aceito; nenhuma regra de domínio muda.
- **Verificação executável**: `DocumentLockIT.holderForeignKeyRejectsCrossTenant` exige violação de FK; `SchemaAlignmentTest` cobre as colunas.

### Mapa das decisões da proposta
| Proposta | ADR / seção desta SPEC |
|---|---|
| A1 (migration `V20261216001`) | ADR-C09-01, §2, §5, §11 |
| A2 (tabela fora de `documents`) | ADR-C09-01, §5 |
| A3 (renovação estável/takeover atômico) | ADR-C09-05, §5.3, §7 |
| A4 (check-in na mesma tx) | ADR-C09-03, §5.3, §8 |
| A5 (force-unlock com `MANAGE`) | ADR-C09-04, §3 |
| A6 (`document/impl → platform/api`) | §4, §11, PLAN §4 |
| A7 (TTL 480, env override) | ADR-C09-05, §11 |
| A8 (auditoria via outbox) | ADR-C09-04, §6 |
| A9 (ADR-009 honrado; `/internal` sem `/v1`) | ADR-C09-01, §3, §8 |
| A10 (guard no serviço) | ADR-C09-02, §5.3 |
| A11 (wire congelado) | ADR-C09-06, §6 |

## 2. Domain Context, Tenant Strategy & Provisioning

- **Bounded Context**: `document/collaboration` — estado de edição de documento dentro de `document`. Depende de `commons`, `identity-api`, `access-control-api` (`AclGate`) e `platform-api` (**somente em `document/impl`**). Não depende de `platform/impl`, Solr, storage, broker, Redis ou Quartz.
- **System Type**: capacidade de backend no monólito modular, com cinco endpoints em `document/web/internal`, um agregado persistido e eventos no outbox existente.
- **Tenant Strategy**: isolamento por linha; `company_id` do lock vem sempre de `CompanyContext`, nunca do body. FK composta impede holder de outro tenant (ADR-C09-07). As cinco rotas respondem `404` uniforme para documento de outro tenant.
- **Tenant Provisioning**: **N/A justificado** — C-09 não cria tenant, não altera `CompanyServiceImpl.create`, raiz ou ACL padrão; a tabela nova nasce vazia e não precisa de backfill. Provisionamento continua regido por ADR-024/ADR-022 rev.3.
- **Tenant Lifecycle**: inalterado (sem suspend/offboard/purge); linhas de lock são removidas por check-in, discard ou force-unlock; expirados permanecem até uma dessas ações.
- **Migrations**: uma nova, `V20261216001__create_document_lock.sql`, em `backend/document/dbupdate/src/main/resources/db/migration/document/`. `spring.flyway.locations` já contém `classpath:db/migration/document` — nenhuma mudança de location. Total passa de 40 para 41; nenhum script aplicado é editado; `spring.jpa.hibernate.ddl-auto=none` permanece.

## 3. Identity & Access Management (IAM)

- **Identity Provider (IdP)**: inalterado — `AuthenticationProvider` local (BCrypt); usuário global + membership `company_user`. `holderCompanyUserId` é `company_user.id`, não `app_user.id`.
- **Protocol**: JWT RS256 existente com claim `company_id`; nenhum token entra no payload do evento ou na URL.
- **MFA Strategy**: **N/A justificado** — nenhuma superfície nova de autenticação e nenhuma elevação fora do RBAC existente; MFA permanece fora do escopo.
- **Session & Token Management**: inalterado; `CompanyContext` continua resolvendo o tenant centralmente.
- **Regra crítica de permissão**: `PermissionLevel.WRITE` (`READ < WRITE < DELETE < MANAGE`). **Não existe `PermissionLevel.EDIT`** e nenhum código L1 novo é criado. Qualquer lock ativo bloqueia os caminhos existentes de versão, inclusive para o holder; somente check-in cria versão durante lock.
- **RBAC Matrix** (L1 = `@HasPermission` de entrada; L2 = `AclGate.require` no documento):

| Endpoint | L1 | L2 | Sucesso | Erros |
|---|---|---|---|---|
| `GET /internal/documents/{id}/lock` | `DOCUMENT_READ` | `READ` | `200` com lock ou `204` sem lock | `404` |
| `POST /internal/documents/{id}/check-out` | `DOCUMENT_WRITE` | `WRITE` | `200` com lock | `409`, `422` |
| `DELETE /internal/documents/{id}/lock` | `DOCUMENT_WRITE` | holder do lock (`WRITE`) | `204` (`DISCARDED`) | `403`, `404`, `409` |
| `POST /internal/documents/{id}/check-in` (multipart) | `DOCUMENT_WRITE` | `WRITE` | `201` com `VersionResponseDTO` | `400`, `403`, `409`, `413`, `415`, `422` |
| `POST /internal/documents/{id}/force-unlock` | `DOCUMENT_WRITE` | `MANAGE` | `204` | `403`, `404`, `409` |

> Rotas seguem o padrão atual: `/internal`, **sem `/v1`** no path (proposta A9). `@TenantScoped` e `@HasPermission` obrigatórios; DTOs de entrada com `@Valid`.

## 4. Security, Key Management & Disaster Recovery

- **Key Management**: nenhuma chave nova. Segredos RabbitMQ/JWT continuam por env; `atlas.document.lock-ttl-minutes` não é segredo.
- **Key Lifecycle & Segregation**: **N/A justificado** — C-09 não gera, roda nem rotaciona chave; nenhuma chave é tenant-scoped de forma nova.
- **Backup/DR**: inalterado; `document_lock` segue o BDR do PostgreSQL de `document`. `ON DELETE CASCADE` em `documents.id` acompanha `document_versions`; sem retenção ou purge (C-11). RTO/PITR permanecem com a plataforma.
- **Limites de confiança**: `companyId`, `holderCompanyUserId` e `baseVersionId` nunca vêm do cliente; "expirado" é calculado no servidor; `comment` validado por `trim().length() >= 10`; `reason` limitado a 255 caracteres.
- **Resposta de erro**: exceções em `document/api` estendem `BaseException` e implementam `CodedException` para o `GlobalExceptionHandler` existente. `DOCUMENT_LOCKED` inclui **apenas** `holderCompanyUserId` — nunca e-mail, nome, token ou conteúdo.
- **Logs**: apenas `documentId`, `companyId`, `lockToken`, `versionNumber` e resultado. `reason`, comentário longo, conteúdo e PII não são logados.
- **Métricas**: `document_checkout_success`, `document_checkout_conflict`, `document_checkin_success`, `document_force_unlock_success`.
- **Eventos**: `aggregateType=DOCUMENT`, `aggregateId=documentId`, correlacionáveis por `lockToken`; nenhum payload carrega segredo, binário ou JWT.

## 5. Data Model & Concurrency

### 5.1 ERD

```mermaid
erDiagram
    COMPANY ||--o{ DOCUMENTS : "company_id"
    COMPANY ||--o{ DOCUMENT_LOCK : "company_id"
    COMPANY_USER ||--o{ DOCUMENT_LOCK : "company_id + holder (mesmo tenant)"
    DOCUMENTS ||--o| DOCUMENT_LOCK : "document_id (PK do lock)"
    DOCUMENTS ||--o{ DOCUMENT_VERSIONS : "document_id"
    DOCUMENT_VERSIONS ||--o| DOCUMENT_LOCK : "base_version_id"
    DOMAIN_EVENT_OUTBOX ||--o| DOCUMENT_LOCK : "aggregate_id = document_id (logico)"

    DOCUMENT_LOCK {
        UUID document_id PK
        UUID company_id
        UUID holder_company_user_id
        UUID lock_token
        UUID base_version_id
        VARCHAR comment
        TIMESTAMPTZ acquired_at
        TIMESTAMPTZ expires_at
        VARCHAR reason
    }
```

DDL exato planejado em `V20261216001__create_document_lock.sql` (proposta §4 + ADR-C09-07):

```sql
CREATE TABLE IF NOT EXISTS document_lock (
    document_id UUID PRIMARY KEY REFERENCES documents(id) ON DELETE CASCADE,
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    holder_company_user_id UUID NOT NULL,
    lock_token UUID NOT NULL,
    base_version_id UUID NOT NULL REFERENCES document_versions(id) ON DELETE RESTRICT,
    comment VARCHAR(1000) NULL,
    acquired_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expires_at TIMESTAMPTZ NOT NULL,
    reason VARCHAR(255) NULL,
    CONSTRAINT chk_document_lock_expiry CHECK (expires_at > acquired_at),
    CONSTRAINT fk_document_lock_holder_same_tenant
        FOREIGN KEY (company_id, holder_company_user_id)
        REFERENCES company_user (company_id, id) ON DELETE RESTRICT
);
CREATE INDEX IF NOT EXISTS idx_document_lock_tenant_expiry
    ON document_lock (company_id, expires_at);
```

- `expires_at` não tem default: é calculado pela aplicação com `atlas.document.lock-ttl-minutes` (ADR-C09-05). `acquired_at DEFAULT NOW()` é o relógio do banco; o evento usa `Instant` do produtor.
- **Sem backfill**: tabela nova e vazia. Nenhuma linha de `documents` é alterada; nenhuma coluna de lock aparece em `documents`.
- `DocumentLockEntity` usa `@Id` em `documentId` (PK natural) e **não** estende `BaseEntity` (que impõe `@GeneratedValue UUID id`); getters/setters manuais, sem Lombok.

### 5.2 Contrato HTTP (padrão `AbstractController` / `VersionResponseDTO`)

| Método | Rota | Parâmetros | Corpo de sucesso |
|---|---|---|---|
| `GET` | `/internal/documents/{documentId}/lock` | — | `200` com `documentId`, `companyId`, `lockToken`, `holderCompanyUserId`, `baseVersionId`, `comment`, `acquiredAt`, `expiresAt`, `expired`; `204` sem lock |
| `POST` | `/internal/documents/{documentId}/check-out` | `comment` opcional | `200` com os mesmos campos do lock |
| `DELETE` | `/internal/documents/{documentId}/lock` | — | `204` |
| `POST` | `/internal/documents/{documentId}/check-in` | `lockToken` (UUID, obrigatório), `comment` (≥10 após trim), `file`, `metadataJson`, `versionKind` | `201` com `VersionResponseDTO` existente |
| `POST` | `/internal/documents/{documentId}/force-unlock` | `reason` opcional (≤255) | `204` |

`GET /lock` expõe **exatamente** os nove campos listados — nem `reason` bruto, nem e-mail/nome do holder, nem campos internos. `expired` é derivado por `expires_at <= now()` no servidor.

### 5.3 Concorrência e consistência

| Entidade | Operação | Estratégia | Rationale |
|---|---|---|---|
| `DocumentLock` | checkout em documento livre | `INSERT … ON CONFLICT (document_id) DO NOTHING`; 0 linhas ⇒ ler existente e decidir renovação/`409`/takeover | no máximo um dono |
| `DocumentLock` | renovação pelo mesmo holder | `UPDATE … WHERE document_id = ? AND lock_token = ? AND holder_company_user_id = ?`, `expires_at = now() + TTL`; token preservado; sem evento | idempotência sem duplicar auditoria |
| `DocumentLock` | takeover de expirado | `UPDATE … WHERE document_id = ? AND lock_token = ? AND expires_at <= now()`, token novo | CAS impede dois takers; perdedor recebe `409 DOCUMENT_LOCK_CONFLICT`, sem retry |
| `DocumentLock` | check-in | `DELETE … WHERE document_id = ? AND lock_token = ?` na mesma tx da versão | token antigo não remove lock vigente |
| `DocumentLock` | discard / force-unlock | `DELETE … WHERE document_id = ? AND lock_token = ?` (force-unlock lê token vigente na mesma tx) | só uma operação remove a linha |
| `DocumentVersion` | criação pelo check-in | método interno de `DocumentVersionServiceImpl` sem guard, na tx do lock | sem janela entre versão e remoção |

Estados: `FREE → LOCKED → (CHECKED_IN | DISCARDED | FORCE_UNLOCKED | TAKEOVER)` e `LOCKED → EXPIRADO → (TAKEOVER | CHECK_IN | FORCE_UNLOCKED)`. `EXPIRADO` é derivado, não coluna; não existe job de transição.

## 6. Event Model, Integrations & Messaging Isolation

- **Messaging Isolation**: `company_id` é obrigatório no `OutboundEvent` e viaja no envelope C-08; não há endpoint de consulta do outbox. C-10 deve validar `companyId` contra seu contexto.
- **Delivery Guarantee**: outbox obrigatório (C-08). `AsyncDomainEventPublisher.publish` exige transação ativa e grava `PENDING` na transação do produtor; rollback não publica. Entrega at-least-once; a chave de idempotência é o contrato do consumidor.
- **Topologia**: **N/A justificado** — nenhuma fila, exchange, binding ou `@RabbitListener` novo; C-08 já entrega todo `PENDING` em `atlas.events` → `atlas.events.capture-all` com confirm. C-09 só produz eventos com `aggregateType=DOCUMENT`.
- **Event Registry** (contrato congelado — ADR-C09-06):

| Event Name | Producer | Consumer(s) | Payload Structure (campos exatos) | Idempotency Key |
|---|---|---|---|---|
| `DocumentCheckedOut` | `DocumentLockServiceImpl` (checkout novo ou takeover) | **N/A justificado** — C-10 consumirá depois; `capture-all` só retém | `documentId`, `companyId`, `holderCompanyUserId`, `lockToken`, `baseVersionId`, `comment`, `acquiredAt`, `expiresAt` | `document-lock:{documentId}:{lockToken}:checked-out` |
| `DocumentCheckedIn` | `DocumentLockServiceImpl` (check-in) | **N/A justificado** — C-10 consumirá depois | `documentId`, `companyId`, `actorCompanyUserId`, `lockToken`, `baseVersionId`, `versionNumber`, `versionKind`, `comment`, `occurredAt` | `document-lock:{documentId}:{lockToken}:checked-in` |
| `DocumentLockDiscarded` | `DocumentLockServiceImpl` (cancelamento pelo holder) | **N/A justificado** — C-10 consumirá depois | `documentId`, `companyId`, `actorCompanyUserId`, `lockToken`, `occurredAt` | `document-lock:{documentId}:{lockToken}:discarded` |
| `DocumentLockForceReleased` | `DocumentLockServiceImpl` (force-unlock por `MANAGE`) | **N/A justificado** — C-10 consumirá depois | `documentId`, `companyId`, `actorCompanyUserId`, `previousHolderCompanyUserId`, `lockToken`, `reason`, `occurredAt` | `document-lock:{documentId}:{lockToken}:force-unlocked` |

Regras comuns: `aggregateType = "DOCUMENT"`, `aggregateId = documentId.toString()`, `occurredAt` em ISO-8601 (instante do produtor), `payloadJson` serializado em `document/impl`. Nenhum payload contém segredo, conteúdo binário, token JWT, e-mail ou nome. Renovação pelo mesmo holder **não** emite evento; takeover emite `DocumentCheckedOut` com token novo. Nenhum evento é publicado em rollback.

## 7. Invariants & Property-Based Testing (PBT)

### 7.1 Invariantes de entidade

| Entity | Property (Invariant) | Verificação executável |
|---|---|---|
| `DocumentLock` | no máximo uma linha por `document_id`; `documents` sem coluna de lock | PK + `DocumentLockIT.checkoutAcquiresAtomically` + `noLockColumnInDocuments` |
| `DocumentLock` | `companyId` igual ao tenant do documento e do holder | FK composta + `DocumentLockIT.holderForeignKeyRejectsCrossTenant` + `crossTenantReturns404` |
| `DocumentLock` | `expiresAt > acquiredAt`; TTL default 480 min e configurável | CHECK SQL + `DocumentLockConfigTest` + `DocumentLockIT.expiryIsDerivedFromTtl` |
| `DocumentLock` | `lockToken` estável na renovação; rotacionado em takeover | `DocumentLockIT.checkoutSameHolderRenewsWithoutEvent` + `checkoutExpiredTakeoverRotatesToken` |
| `DocumentLock` | check-in com token antigo nunca remove lock vigente | CAS + `DocumentLockIT.checkinWithStaleToken409` |
| `DocumentVersion` | check-in cria exatamente uma versão e remove o lock na mesma tx; rollback desfaz ambos | `DocumentLockIT.checkinCreatesVersionAndDeletesLockInSameTx` + `checkinRollbackLeavesNoVersionAndNoLock` |
| `OutboundEvent` | quatro `eventType` exatos, `aggregateType=DOCUMENT`, payload e chaves congelados | `DocumentLockEventPublisherTest.eventWireContractIsFrozen` + `DocumentLockIT.eventWireContractIsFrozen` |

### 7.2 Invariantes de workflow

- **Check-out**: lock ativo de outro holder ⇒ `409 DOCUMENT_LOCKED` com **apenas** `holderCompanyUserId`; expirado ⇒ takeover atômico com token novo e `DocumentCheckedOut`.
- **Check-in**: `trim(comment).length() >= 10`; token ausente/divergente ⇒ `409 DOCUMENT_LOCK_CONFLICT`; comentário inválido ⇒ `422 DOCUMENT_CHECKIN_COMMENT_REQUIRED` sem versão e sem remoção.
- **Guard**: qualquer `createVersion*`/`createMetadataOnlyVersion*`/`restore*` com lock ativo falha `409 DOCUMENT_LOCKED`, inclusive para o holder.
- **Force-unlock**: exige `MANAGE`; sem isso `403 LOCK_MANAGE_REQUIRED`; auditoria é `DocumentLockForceReleased` no outbox, nunca `audit_event` (C-10).
- **Eventos**: renovação não emite evento; rollback não emite evento; entrega at-least-once, deduplicação pelo consumidor via chave.
- **Regressão**: `ConcurrencyIT`, `VersionKindIT` e `TenantAdminRootGrantTransactionIT` permanecem verdes e sem edição.

### 7.3 Geradores de teste (restrições de configuração)

| Field | Type | Range / Regex / Constraint | PBT Goal |
|---|---|---|---|
| `documentId` / `companyId` / `holderCompanyUserId` / `lockToken` / `baseVersionId` | UUID v4 | não nulos; holder e company do mesmo tenant | nenhuma linha órfã ou cross-tenant |
| `atlas.document.lock-ttl-minutes` | int | `> 0`; default `480` | `expires_at > acquired_at` sempre |
| `comment` (check-out) | String | `0..1000`, `null` permitido | sem overflow de coluna |
| `comment` (check-in) | String | `trim().length() ∈ [10,1000]` | nenhuma versão com comentário inválido |
| `reason` | String | `0..255`, `null` permitido | auditoria curta |
| `idempotencyKey` | String | `document-lock:{UUID}:{UUID}:{suffix}` | chave estável por token |
| `eventType` | String | um dos quatro literais congelados | nenhum consumidor quebrado por typo |

## 8. Functional Requirements & Core Journeys

### 8.1 Requisitos funcionais (RF)

| ID | Requisito | Critério executável |
|---|---|---|
| **RF-C09-01** | Contratos em `document/api` (`DocumentLock`, `DocumentLockService`, quatro exceções coded), dependência `document/impl → platform/api` e config `atlas.document.lock-ttl-minutes=${ATLAS_DOCUMENT_LOCK_TTL_MINUTES:480}`. | `mvn -q -pl document/api,document/impl,document/dbupdate,document/web/internal -am -DskipTests package` BUILD SUCCESS; `DocumentApiPurityTest` e `DocumentLockConfigTest` verdes; `rg 'atlas-ecm-platform-api' backend/**/pom.xml` aponta só `document/impl/pom.xml`. |
| **RF-C09-02** | Migration `V20261216001__create_document_lock.sql` no local exato, com PK, FKs, CHECK, índice e nenhuma coluna nova em `documents`. | `flyway_schema_history` com `version='20261203001'` intacta e `version='20261216001'` = 1; total 41 scripts; `SchemaAlignmentTest` verde; `information_schema.columns` de `documents` com `*lock*` retorna 0. |
| **RF-C09-03** | Check-out atômico: livre → lock; mesmo holder renova com token estável e sem evento; holder diferente com lock ativo → `409`; expirado → takeover com token novo + evento. | `DocumentLockIT.checkoutAcquiresAtomically`, `checkoutSameHolderRenewsWithoutEvent`, `checkoutActiveHolderConflictHasOnlyHolderId`, `checkoutExpiredTakeoverRotatesToken`; contagem de eventos antes/depois. |
| **RF-C09-04** | `GET /lock` devolve exatamente os nove campos da proposta, `200` com lock, `204` sem lock e `404` cross-tenant. | `DocumentLockIT.getLockReturnsExactFields`, `getLockWithoutLockReturns204`, `crossTenantReturns404`. |
| **RF-C09-05** | Cancelamento pelo holder (`DELETE /lock`) remove a linha, emite `DocumentLockDiscarded` e devolve `204`; não-holder recebe `403`. | `DocumentLockIT.discardByHolderEmitsEvent` e `discardByNonHolder403`. |
| **RF-C09-06** | Force-unlock com `MANAGE` devolve `204`, remove a linha e emite `DocumentLockForceReleased`; sem `MANAGE` → `403 LOCK_MANAGE_REQUIRED`; nenhum L1 novo. | `DocumentLockIT.forceUnlockRequiresManageAndEmitsAuditableEvent`; `DocumentLockWebContractTest.forceUnlockHasWriteL1AndManageL2`; varredura de `PermissionLevel` sem `EDIT`. |
| **RF-C09-07** | Guard centralizado bloqueia `createVersion` (2), `createMetadataOnlyVersion` (2) e `restore` (2) com qualquer lock ativo, inclusive do holder; assinaturas públicas preservadas. | `DocumentVersionLockGuardTest` (6 assinaturas) + `DocumentLockIT.versionAndRestorePathsBlockedIncludingHolder`; diff sem remoção de assinatura. |
| **RF-C09-08** | Check-in exige `lockToken` e `comment` com trim ≥ 10; cria exatamente uma versão e remove o lock na mesma transação; rollback desfaz ambos; aceita `file`/`metadataJson`/`versionKind`. | `DocumentLockIT.checkinCreatesVersionAndDeletesLockInSameTx`, `checkinCommentValidation`, `checkinRollbackLeavesNoVersionAndNoLock`, `checkinPersistsVersionKindAndMetadata`. |
| **RF-C09-09** | Token obsoleto após takeover → `409 DOCUMENT_LOCK_CONFLICT`; disputa de lock expirado tem um vencedor e perdedor `409`, sem retry automático. | `DocumentLockIT.checkinWithStaleToken409` e `staleTakeoverLoserGets409`. |
| **RF-C09-10** | `base_version_id` e `comment` capturados no check-out e visíveis em `GET /lock` e no payload de `DocumentCheckedOut`/`DocumentCheckedIn`. | `DocumentLockIT.baseVersionAndCommentPersisted`; `DocumentLockEventPublisherTest` compara os campos nos dois payloads. |
| **RF-C09-11** | Quatro eventos no outbox com nomes exatos, `aggregateType=DOCUMENT`, payload e chaves congelados, publicados na tx do produtor. | `DocumentLockIT.eventWireContractIsFrozen` consulta `domain_event_outbox` (`event_type`, `aggregate_type`, `idempotency_key`, `payload_json`); rollback afirma zero linha de evento. |
| **RF-C09-12** | TTL padrão 8 h configurável; expiração derivada de `expires_at <= now()`; renovação estende `expires_at`; sem heartbeat/Quartz. | `DocumentLockConfigTest` (480 e override 60) + `DocumentLockIT.expiryIsDerivedFromTtl`; varredura de POMs sem starter Quartz. |
| **RF-C09-13** | Isolamento: `companyId` nunca vem do cliente; cross-tenant é `404` uniforme nos cinco endpoints; holder FK do mesmo tenant. | `DocumentLockIT.crossTenantReturns404` (5 rotas) + `holderForeignKeyRejectsCrossTenant`; `DocumentLockWebContractTest` sem parâmetro `companyId`. |
| **RF-C09-14** | Contrato HTTP completo da proposta §5 (rotas, L1/L2, códigos, DTOs `@Valid`, `409` só com `holderCompanyUserId`). | `DocumentLockWebContractTest` por reflection + `DocumentLockIT.errorMatrixIsExact`; diff sem rota pública. |
| **RF-C09-15** | Gate canônico verde e escopo fechado: nenhum frontend, `audit_event`, retenção, Quartz, mudança em `documents`, `docker/`, runbook C-07 ou migrations aplicadas; nota de estado atualizada. | `mvn clean install` em `backend/` com JDK 21 e Docker, sem skip; `git diff --name-only` revisado; `AGENTS.md` com nota C-09. |

### 8.2 Requisitos não funcionais (RNF)

| ID | Requisito | Critério executável |
|---|---|---|
| **RNF-C09-01** | DDD modular: `document/api` sem JPA/AMQP/`platform-impl`; `platform/api` apenas em `document/impl`; nenhum código L1 novo. | `DocumentApiPurityTest` varre imports; `mvn dependency:tree -pl document/impl` mostra `platform-api`, não `platform-impl`; varredura de `PermissionLevel`. |
| **RNF-C09-02** | Multi-tenancy estrutural: tenant do `CompanyContext`, FK composta, `404` anti-oráculo. | `DocumentLockIT.crossTenantReturns404` + `holderForeignKeyRejectsCrossTenant`; nenhum parâmetro `companyId` no controller. |
| **RNF-C09-03** | Concorrência sem perda: `ON CONFLICT DO NOTHING`, CAS por token, nenhum retry automático, uma linha no máximo. | `DocumentLockIT.checkoutAcquiresAtomically` (duas requisições) + `staleTakeoverLoserGets409` + `checkinWithStaleToken409`. |
| **RNF-C09-04** | Higiene de erro/log: `409` só com `holderCompanyUserId`; logs sem comentário longo, `reason`, conteúdo ou PII. | `DocumentLockIT.errorMatrixIsExact` (body com chave exata) + `DocumentLockEventPublisherTest.logsAreSanitized`. |
| **RNF-C09-05** | Observabilidade: métricas `document_checkout_success`, `document_checkout_conflict`, `document_checkin_success`, `document_force_unlock_success`. | `DocumentLockServiceImplTest.metricsAreNamed` com `MeterRegistry` fake. |
| **RNF-C09-06** | Contrato de evento sem PII/segredo e imutável entre ciclos. | `DocumentLockEventPublisherTest.eventWireContractIsFrozen` e `payloadHasNoSecrets` comparando o conjunto exato de chaves. |
| **RNF-C09-07** | Fora de escopo respeitado: sem frontend, `audit_event`, retenção/LGPD, Quartz, webhook/OCR, C-07 `docker/`/docs e sem alteração em `documents`. | `DocumentLockScopeTest` estático sobre `git diff --name-only` + varredura de POMs/SQL. |
| **RNF-C09-08** | Compatibilidade: nenhuma assinatura pública de `DocumentVersionService` removida; listeners/provisionamento intactos. | `DocumentVersionLockGuardTest.publicSignaturesUnchanged` + `ConcurrencyIT`, `VersionKindIT` e `TenantAdminRootGrantTransactionIT` verdes sem edição. |

### 8.3 Jornada

```mermaid
journey
    title Check-out → edição → check-in com lock atômico
    section Abrir edição
      Usuario com WRITE pede check-out: 5: Usuario
      Lock inserido com token e base_version: 5: Sistema
      Evento DocumentCheckedOut no outbox: 5: Sistema
    section Editar
      POST /versions com lock ativo: 2: Usuario
      Guard responde 409 DOCUMENT_LOCKED: 5: Sistema
    section Fechar edicao
      Check-in com token e comentario: 5: Usuario
      Versao criada e lock removido na mesma tx: 5: Sistema
      Evento DocumentCheckedIn no outbox: 5: Sistema
    section Recuperacao
      TTL vence e outro membro faz takeover: 4: Usuario
      Admin com MANAGE force-unlock auditado: 5: Admin
```

### 8.4 Casos canônicos

| Caso | O que prova | Tipo |
|---|---|---|
| (a) | Contratos, POM e config TTL | estático/build |
| (b) | Migration `V20261216001`, schema e ausência de lock em `documents` | integração |
| (c) | Checkout atômico, renovação, `409`, takeover e expiração | integração |
| (d) | `GET /lock` campos exatos, `204` e `404` | integração |
| (e) | Discard e force-unlock com `MANAGE` + eventos | integração |
| (f) | Guard em todos os caminhos de versão, inclusive holder | unitário + integração |
| (g) | Check-in atômico, comentário ≥10 e rollback | integração |
| (h) | Token obsoleto e perdedor de disputa `409` | integração |
| (i) | Quatro eventos com wire congelado e zero evento no rollback | unitário + integração |
| (j) | Cross-tenant `404` nos cinco endpoints e FK de holder | integração |
| (k) | Métricas, logs e ausência de PII | unitário |
| (l) | Gate canônico, escopo, regressões e nota de estado | gate |

### 8.5 Matriz de erro

| Condição | HTTP / código | Corpo |
|---|---|---|
| Lock ativo de outro usuário no check-out; qualquer lock ativo em `POST /versions`/`restore`, inclusive do holder | `409` | `DOCUMENT_LOCKED` + somente `holderCompanyUserId` |
| Check-in sem lock, token divergente ou takeover disputado | `409` | `DOCUMENT_LOCK_CONFLICT` |
| Check-in sem comentário ou com `trim().length() < 10` | `422` | `DOCUMENT_CHECKIN_COMMENT_REQUIRED`; nenhuma versão e nenhuma remoção |
| Force-unlock sem `MANAGE` no documento | `403` | `LOCK_MANAGE_REQUIRED` |
| Discard por não-holder | `403` | `LOCK_HOLDER_REQUIRED` |
| Documento inexistente ou de outro tenant | `404` | corpo padrão anti-oráculo `Resource not found` |
| Documento arquivado | `422` | `ARCHIVED_IMMUTABLE` (comportamento existente) |
| Arquivo acima do limite / mime inválido / metadata inválida no check-in | `413` / `415` / `406` | códigos existentes de `DocumentVersionControllerV1` |

## 9. Test Strategy & Rastreabilidade 1:1

### 9.1 RF/RNF → PLAN → TASKS (espelho exato)

| ID | PLAN | TASKS | Casos |
|---|---|---|---|
| RF-C09-01 | BE-01 | BE-01 | (a) |
| RF-C09-02 | BE-02, BE-07 | BE-02, BE-07 | (b), (l) |
| RF-C09-03 | BE-03, BE-07 | BE-03, BE-07 | (c) |
| RF-C09-04 | BE-03, BE-06, BE-07 | BE-03, BE-06, BE-07 | (d), (j) |
| RF-C09-05 | BE-03, BE-06, BE-07 | BE-03, BE-06, BE-07 | (e) |
| RF-C09-06 | BE-03, BE-06, BE-07 | BE-03, BE-06, BE-07 | (e) |
| RF-C09-07 | BE-04, BE-07 | BE-04, BE-07 | (f) |
| RF-C09-08 | BE-05, BE-06, BE-07 | BE-05, BE-06, BE-07 | (g) |
| RF-C09-09 | BE-03, BE-05, BE-07 | BE-03, BE-05, BE-07 | (h) |
| RF-C09-10 | BE-03, BE-05, BE-07 | BE-03, BE-05, BE-07 | (i) |
| RF-C09-11 | BE-03, BE-05, BE-07 | BE-03, BE-05, BE-07 | (i) |
| RF-C09-12 | BE-01, BE-03, BE-07 | BE-01, BE-03, BE-07 | (c), (l) |
| RF-C09-13 | BE-02, BE-06, BE-07 | BE-02, BE-06, BE-07 | (j) |
| RF-C09-14 | BE-06, BE-07 | BE-06, BE-07 | (d), (j) |
| RF-C09-15 | BE-07 | BE-07 | (l) |
| RNF-C09-01 | BE-01, BE-07 | BE-01, BE-07 | (a), (l) |
| RNF-C09-02 | BE-02, BE-03, BE-07 | BE-02, BE-03, BE-07 | (j) |
| RNF-C09-03 | BE-02, BE-03, BE-05, BE-07 | BE-02, BE-03, BE-05, BE-07 | (c), (h) |
| RNF-C09-04 | BE-03, BE-05, BE-06, BE-07 | BE-03, BE-05, BE-06, BE-07 | (k) |
| RNF-C09-05 | BE-03, BE-05, BE-07 | BE-03, BE-05, BE-07 | (k) |
| RNF-C09-06 | BE-03, BE-05, BE-07 | BE-03, BE-05, BE-07 | (i) |
| RNF-C09-07 | BE-07 | BE-07 | (l) |
| RNF-C09-08 | BE-04, BE-07 | BE-04, BE-07 | (f), (l) |

Nenhum RF/RNF fica sem task; nenhuma task do PLAN fica sem RF/RNF. Nenhum critério de pronto da proposta (§7/§8) fica sem caso.

### 9.2 Estratégia

- **Unitário puro** (Surefire): `DocumentLockTest`, `DocumentApiPurityTest`, `DocumentLockConfigTest`, `DocumentLockServiceImplTest`, `DocumentLockEventPublisherTest`, `DocumentVersionLockGuardTest`, `DocumentLockWebContractTest`, `DocumentLockScopeTest`. JUnit 5 + Mockito + AssertJ, sem Spring context, sem Docker, sem H2.
- **Integração** (Failsafe): `DocumentLockIT` em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/document/`, com `AbstractIT` (PostgreSQL 16) e `DatabaseCleaner.reset()`. Nenhum IT novo em outro módulo.
- **Regressão**: `ConcurrencyIT`, `VersionKindIT` e `TenantAdminRootGrantTransactionIT` permanecem nos locais atuais e devem continuar verdes sem edição.
- **Gate**: `mvn clean install` em `backend/` com `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu` e Docker, sem `-DskipTests`, sem `-DskipITs`, sem `@Disabled`. `-Pintegration` é no-op fora da exceção conhecida (`DocumentTypeSecurityIT`).
- **TDD**: todo teste é escrito antes do arquivo de implementação correspondente; caminhos físicos em `PLAN.md` §4 e em cada bloco de `TASKS.md`.

### 9.3 Critérios de pronto da proposta → RF → task

| Critério (`PROPOSAL.md` §7/§8) | RF | Task | Casos |
|---|---|---|---|
| Tabela `document_lock` fora de `documents` + migration + schema | RF-C09-01, RF-C09-02 | BE-01, BE-02 | (a), (b) |
| Aquisição atômica, renovação, takeover, expiração | RF-C09-03, RF-C09-12 | BE-03 | (c) |
| Guard em versão/restore com lock ativo | RF-C09-07, RNF-C09-08 | BE-04, BE-07 | (f) |
| Check-in atômico + comentário + rollback | RF-C09-08, RF-C09-09 | BE-05, BE-06 | (g), (h) |
| Discard/force-unlock e auditoria no outbox | RF-C09-05, RF-C09-06, RF-C09-11 | BE-03, BE-07 | (e), (i) |
| Contrato HTTP e cross-tenant | RF-C09-04, RF-C09-13, RF-C09-14 | BE-06, BE-07 | (d), (j) |
| Métricas, logs, escopo e gate | RF-C09-15, RNF-C09-04…RNF-C09-07 | BE-07 | (k), (l) |

## 10. SPEC-GATE e revisão automática da SPEC

### 10.1 SPEC-GATE (`sdd-compiler`, 11 itens das seções 1–4 do gate)

| Item do gate | Resultado | Evidência nesta SPEC |
|---|---|---|
| ADRs | ✅ | ADR-C09-01…ADR-C09-07, com decisão/contexto/trade-off/verificação e mapa A1…A11. |
| DDD Modular | ✅ | `document/api` sem JPA/AMQP; `platform/api` só em `document/impl`; guard no serviço, não no controller. |
| Segurança/IAM | ✅ | RBAC L1/L2 por endpoint na §3; `WRITE`/`MANAGE`, sem `EDIT`; `409` com holder id apenas. |
| ERD | ✅ | §5.1 com `document_lock`, FKs, CHECK, índice e DDL nomeado. |
| Event Registry | ✅ | §6 com quatro eventos, produtor, consumidor N/A justificado, payload e idempotency keys. |
| Migrations | ✅ | `V20261216001__create_document_lock.sql` no local exato; nenhuma migration aplicada editada. |
| Invariantes de Entidade | ✅ | §7.1 com verificação executável por teste nomeado. |
| Invariantes de Workflow | ✅ | §7.2 com transições, TTL derivado, guard, rollback e regras de evento. |
| Test Strategy | ✅ | §9.2 com unitário/Failsafe/regressão/gate canônico e TDD-first. |
| Single File | ✅ | Este único arquivo cobre toda a capacidade C-09, layout legado 4 artefatos. |
| Domínio claro | ✅ | `document/collaboration` — estado de edição de documento, separado de conteúdo/versão. |

**Score SPEC-GATE**: 11 atendidos / 11 aplicáveis = **100%**; **0 N/A no gate**; 0 🔴, 0 🟠. Nenhum item "(se aplicável)" foi dispensado sem motivo.

### 10.2 Scorecard `spec-review` (autoaplicada neste artefato de planejamento)

| Categoria | Resultado | Observação |
|---|---|---|
| Estrutura da Spec | 100% conforme | 11 seções, fonte e escopo explícitos. |
| Requisitos Funcionais | 100% conforme | 15 RF + 8 RNF, cada um com critério executável e caso canônico. |
| DDD Modular | 100% conforme | contratos em `api`, JPA/adapters em `impl`, web isolado, porta durável separada. |
| Flyway | 100% conforme | `V20261216001` nova, location já existente, total 41, sem edição de script aplicado. |
| Frontend | 100% N/A justificado | nenhuma tela, componente Vue, store Pinia ou endpoint público neste ciclo. |
| Testes Backend | 100% conforme | `DocumentLockIT` + três ITs de regressão + unitários nomeados + gate canônico. |
| Segurança | 100% conforme | `WRITE`/`MANAGE`, tenant do contexto, FK composta, sem PII em payload/erro/log. |
| Performance | 100% conforme | PK por `document_id`, índice `(company_id, expires_at)`, CAS sem retry loop. |
| Convenções | 100% conforme | Java 21, sem Lombok/`@Autowired` de campo, `*Test`/`*IT`, `V{YYYYMMDD}{NNN}`, `/internal` sem `/v1`. |

**Score geral**: 100% dos itens aplicáveis (Frontend N/A justificado); 0 🔴 / 0 🟠. Score autoaplicado no artefato; nenhuma execução de build é reivindicada nesta fase de planejamento.

## 11. Delta Specs

### Delta: `backend/bootstrap/src/main/resources/application.properties`
### ADDED
> **Inserir após**: bloco `atlas.storage.local-path` (antes do bloco `atlas.acl.*`)
```
# C-09 document lock (ADR-009 / RF-SEC-08): 8h default, env override.
atlas.document.lock-ttl-minutes=${ATLAS_DOCUMENT_LOCK_TTL_MINUTES:480}
```
> `spring.flyway.locations` **não muda**: `classpath:db/migration/document` já está presente. Nenhuma chave de segredo é acrescentada.

### Delta: `backend/document/impl/pom.xml`
### ADDED
> **Inserir na seção `<dependencies>`**, junto às dependências de projeto:
```
<dependency>
    <groupId>br.com.fusionlf.atlas.ecm</groupId>
    <artifactId>atlas-ecm-platform-api</artifactId>
    <version>${project.version}</version>
    <scope>provided</scope>
</dependency>
```
> Versão e escopo explícitos porque `backend/dependencies/pom.xml` **não** gerencia `atlas-ecm-platform-api` (confirmado no BOM atual). `platform/impl` continua chegando ao runtime via `bootstrap/pom.xml`; `document/api` **não** recebe esta dependência. `backend/pom.xml`, `backend/document/pom.xml` e `backend/dependencies/pom.xml` permanecem intactos.

### Delta: `AGENTS.md`
### MODIFIED
> **Seção alvo**: `## Repo Layout — Monólito Modular`, item **Estado atual** (apenas a nota de estado; demais parágrafos intactos)
```
Acrescentar nota de estado: C-09 adiciona document_lock em db/migration/document
(V20261216001), agregado separado de documents; guard de lock centralizado no
DocumentVersionServiceImpl bloqueia todas as criacoes de versao com lock ativo; check-in
cria versao e remove lock na mesma transacao; force-unlock exige MANAGE e auditoria via
outbox (quatro eventos com aggregateType DOCUMENT); TTL padrao 480 min configuravel por
atlas.document.lock-ttl-minutes; DocumentLockIT vive em bootstrap/src/test/java/**
/it/document/ e roda no Failsafe dentro de mvn clean install. PermissionLevel.WRITE,
nunca EDIT.
```
> Fora desta nota: nenhuma outra linha de `AGENTS.md`, nenhum `.agents/rules/*`, nenhum `workflow-state.json`, `spec-developed.md`, `docker/`, `docs/onprem.md`, frontend ou migration aplicada.

### Resumo do Impacto
| Documento | ADDED | MODIFIED | REMOVED |
|---|---:|---:|---:|
| `backend/bootstrap/src/main/resources/application.properties` | 2 linhas | 0 | 0 |
| `backend/document/impl/pom.xml` | 1 dependência | 0 | 0 |
| `backend/document/dbupdate/.../V20261216001__create_document_lock.sql` | 1 arquivo | 0 | 0 |
| `AGENTS.md` | 0 | 1 nota | 0 |
| `backend/pom.xml` / `backend/dependencies/pom.xml` / `backend/bootstrap/pom.xml` | 0 | 0 | 0 |
| `documents` / `docker/` / `docs/onprem.md` / frontend | 0 | 0 | 0 |
