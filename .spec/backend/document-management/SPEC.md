# Architecture & Software Specification — Document Management MVP

> **ID**: `document-management`
> **Status**: `Draft`
> **Author**: architect (Principal Engineer)
> **Date**: 2026-09-10
> **Rev**: 2026-09-10 — correções A-01..A-06 + H-1/H-2 + M-1/M-2/L-1/L-2 (sem src)
> **Source**: `.spec/backend/document-management/PROPOSAL.md` + Fase 0 Architect/Product/UX
> **Stack**: Java 21 + Spring Boot 4.1.1, PostgreSQL LTS + Flyway, Vue 3 + shadcn-vue + Pinia + i18n

---

## 1. Architecture Decision Records (ADRs)

### DOC-001: Dois BCs `document` + `metadata` (não um só, não em contexto alheio)
- **Decision**: Criar `document/{api,impl,dbupdate,web/internal}` (ciclo de vida conteúdo) + `metadata/{api,impl,dbupdate,web/internal}` (catálogo tipos/schema).
- **Context**: Documento = entidade viva com versões/bytes; Tipo = catálogo administrativo de schema. Ciclos, donos e ritmo de mudança distintos.
- **Trade-offs**: + coesão, + extração futura independente; − 8 módulos no reactor (padrão já pago por company/identity/organization).
- **Consequência**: `document/api` depende de `metadata/api` SOMENTE via port `DocumentTypeValidator::validate(typeId, metadataJson, companyId)` — interface em `document/api/port`, impl `MetadataDocumentTypeValidator` em `metadata/impl` (A-02); zero `impl→impl`; `CompanyContext` dono `commons` (port `TenantResolver`/`CompanyContextPort` em `commons/api`, `CompanyContext` ThreadLocal + Filter em `commons/impl` — NUNCA em `company/impl`) lido SOMENTE em `impl`/`web`, nunca em `api/` (A-01); `bootstrap` agrega 8 módulos + 2 flyway locations.

### DOC-002: DOCUMENT≠VERSION≠CONTENT (3 tabelas, conteúdo imutável)
- **Decision**: `documents` (identidade + status + ponteiro current) + `document_versions` (imutável, 1 linha por versão) + `contents` (bytes dedupados por hash+tenant, ref_count).
- **Context**: Auditoria exige histórico intocável; reescrita destrói prova. Versão nova = INSERT; correção = nova versão; restore = nova versão copiando hash.
- **Trade-offs**: + histórico/auditoria triviais, + dedup barato; − 2 JOINs na leitura current (índice cobre); storage cresce (deduplicação compensa).
- **Regra**: `document_versions` sem UPDATE/DELETE via API (só INSERT); `contents.storage_key` imutável; delete documento = soft (`status` ou flag) + decremento `ref_count`, bytes removidos por job futuro quando `ref_count=0`.

### DOC-003: Dedup por SHA-256 escopado por tenant
- **Decision**: `contents` PK `(company_id, content_hash)`; upload calcula SHA-256 server-side streaming; hash igual no mesmo tenant reutiliza `storage_key` + `ref_count++`.
- **Context**: Mesmo arquivo anexado a N documentos não deve ocupar N× disco; mas dedup global vaza existência cross-tenant (oráculo).
- **Trade-offs**: + economia disco; − 1 SELECT por upload (índice PK, barato); colisão SHA-256 desprezível (aceita).
- **Regra**: Nunca retornar 409 por hash de outro tenant; erro de integridade hash→bytes (arquivo sumiu do disco) = 500 + log + `STORAGE_INCONSISTENT`.

### DOC-004: Snapshot de schema+metadata por versão (JSONB)
- **Decision**: `document_types.schema_json` (definição viva) + `document_versions.metadata_json` (valores + cópia do schema vigente na escrita, JSONB).
- **Context**: Tipo evolui (campo novo obrigatório); versões antigas devem continuar legíveis sem revalidação contra schema novo.
- **Trade-offs**: + leitura histórica estável; − JSONB duplica schema por versão (KBs, aceitável); validação só na escrita.
- **Regra**: escrita valida `metadata_json` contra `schema_json` atual (required/type/options); leitura nunca revalida; `schema_json` exige `@JdbcTypeCode(SqlTypes.JSON)`.

### DOC-005: Porta `ContentStorage`, adapter local V1 (S3 fase 2)
- **Decision**: `document/api/.../port/ContentStorage{store/load/delete/exists}`; `document/impl/infra/storage/LocalFileSystemContentStorage` (base `${atlas.storage.local-path}`, layout `{companyId}/{hh}/{hash}`); `storage_key` opaco já compatível S3 (`s3://bucket/...` futuro).
- **Context**: MVP sem MinIO/S3 (Won't); mas `api/` não pode importar filesystem/AWS.
- **Trade-offs**: + troca S3 sem tocar `api/`/migrations; − filesystem local não escala horizontal (1 réplica V1, documentado).
- **Regra**: `api/` zero import `java.nio.file`/`software.amazon.*`; streaming (`InputStream`/`Resource`), nunca `byte[]` inteiro em memória; delete físico só via job `ref_count=0` (fora MVP).

### DOC-006: Eventos tipados agora, broker fase 2
- **Decision**: `DocumentCreated/VersionCreated/StatusChanged/TypeCreated/TypeChanged` com payload + `idempotencyKey`, via `DomainEventPublisher` noop/log V1; RabbitMQ + outbox fase 2 sem mudar `api/`.
- **Context**: OCR/Solr/workflow/audit futuros consomem esses eventos; broker agora = over-engineering.
- **Trade-offs**: + contrato estável desde V1; − sem entrega garantida V1 (log only, documentado).
- **Contrato futuro**: `ContentProcessingRequested{hash,mime}` (OCR) + `DocumentIndexed{documentId,version}` (Solr) já tipados em §6 como fase 2, producer declarado mas sem consumer V1.

### DOC-007: 15 endpoints `internal/v1`, RBAC em 9 permissões (catálogo lógico V1)
- **Decision**: 11 `DOCUMENT_*` + 4 `TYPE_*` sob `@HasPermission`; sem migration de seed RBAC V1 (convenção + IT 403 por endpoint; tabela grant em `access-control` futuro).
- **Context**: Padrão `CompanyControllerIT` + `GlobalExceptionHandler`; seed de permissões exige `access-control` ainda inexistente.
- **Permissões**: `DOCUMENT_READ/WRITE/DELETE/PUBLISH/VERSION_RESTORE`, `TYPE_READ/WRITE/DELETE/BLOCK` (BLOCK opcional p/ status tipo; ver §3).

---

## 2. Domain Context, Tenant Strategy & Provisioning

- **Bounded Contexts**: `document` (owner Document/Version/ContentInfo) + `metadata` (owner DocumentType). Consumidos futuro por `access-control` (ACL), `workflow`, `search` (Solr), `processing` (OCR).
- **System Type**: Core Backend CRUD + upload/download multipart + UI gestão; sem worker/async V1.
- **Tenant Provisioning**: criar `company` não semeia nada documental; sem DDL por tenant (row-level). Storage local cria dir `{companyId}/` sob demanda.
- **Tenant Lifecycle**: Suspend (`company BLOCKED`) → leitura ok, escrita/version 422 `TENANT_SUSPENDED`; Offboard → cascade `document_types/documents/versions/contents` por `company_id` + job apaga dirs (fase 2; V1 remove DB, files órfãos documentados como débito P2).
- **Tenant Strategy**: row-level (`company_id NOT NULL` + FK + índice nas 4 tabelas). Resolução central `CompanyContext` dono `commons` (port em `commons/api`, ThreadLocal + Filter global em `commons/impl`; proibido `company/impl` como dono — evita `impl→impl`) (A-01), lido SOMENTE em `impl`/`web`; `api/` recebe `companyId` explícito (testável). Nenhum `companyId` em DTO/URL. Paginação cap 100 clamp (`size>100 → 100`, nunca 400 — lição D1).

---

## 3. Identity & Access Management (IAM)

- **IdP/Protocol/Session**: herdado identity (Local BCrypt + JWT RS256 `company_id`; Bearer obrigatório nos 15).
- **MFA**: fora de escopo V1.
- **RBAC Matrix** (`@HasPermission` por método, tenant-scoped):

| Permissão | Endpoints | Quem tem (convenção) |
|-----------|-----------|----------------------|
| `DOCUMENT_READ` | D2 filter, D3 get, D8 list versions, D9 get version, D11 download | TENANT_ADMIN, MEMBER, roles leitura |
| `DOCUMENT_WRITE` | D1 create, D4 update, D7 new version | TENANT_ADMIN, MEMBER editor |
| `DOCUMENT_DELETE` | D5 delete | TENANT_ADMIN |
| `DOCUMENT_PUBLISH` | D6 status | TENANT_ADMIN |
| `DOCUMENT_VERSION_RESTORE` | D10 restore | TENANT_ADMIN |
| `TYPE_READ` | T2 filter (+ uso interno D1/D4/D7) | todos autenticados tenant |
| `TYPE_WRITE` | T1 create, T3 update | TENANT_ADMIN |
| `TYPE_DELETE` | T4 delete | TENANT_ADMIN |
| `TYPE_BLOCK` | T3 status via PUT (mesmo endpoint) | TENANT_ADMIN |

---

## 4. Security, Key Management (KMS) & Disaster Recovery

- **Threat model (STRIDE leve)**:
  - Spoofing: JWT `company_id` forjado → RS256 + `iss/aud/exp/alg` server-side.
  - Tampering: `company_id` no body → ignorado; `version_number` no POST → ignorado (server calcula); `storage_key/hash` no input → ignorado (server calcula).
  - Repudiation: `created_by` do JWT em toda escrita; audit log `doc_action={} doc={} v={} by={}` em create/version/status/delete/restore.
  - Info disclosure: cross-tenant → 404 uniforme; DTOs projeção (nunca entidade JPA); lista versões não expõe `storage_key` interno.
  - DoS: multipart cap 25 MB (`spring.servlet.multipart.max-file-size=25MB` + `max-request-size=26MB`, 413) + streaming (`InputStream`/`Resource`, NUNCA `getBytes()` em memória) + paginação clamp + Bean Validation; rate-limit: herdado identity 10/min geral (IP+user → 429 `Retry-After`) + **upload explícito 5/min por user+tenant em D1/D7 → 429 `RATE_LIMITED`** (H-2); quota tenant configurável (ex: 10 GB / 100k docs; excedeu → 413/422 `TENANT_QUOTA_EXCEEDED`; contador P2 derivado de `contents.size_bytes` por tenant — tech-debt registrado no PLAN).
  - EoP: `@HasPermission` nos 15 inclusive GETs; IT 403 por endpoint.
- **Upload** (H-1): allowlist extensões+mime `{pdf, png, jpg/jpeg, txt, docx}` (outros → 415 `UNSUPPORTED_MEDIA`); magic-bytes completo em `impl`: PDF (`%PDF`), PNG (`89 50 4E 47`), JPEG (`FF D8 FF`), DOCX (ZIP `PK\x03\x04` + entry `[Content_Types].xml`), TXT (UTF-8 válido, rejeita byte NUL); `xxx.exe` renomeado `.pdf` → 415. Fallback MVP: se validador docx/txt não pronto, restringir allowlist a `{pdf,png,jpg}` (decisão explícita no PLAN, sem silencioso).
- **KMS/BDR**: herdados (JWT Vault/env rotação 90d; PITR PostgreSQL; `documents/*` no backup global). Filesystem local V1 fora do backup PG — débito P2 documentado (S3 fase 2 resolve).
- **M-1 Virus scan (P2, fora MVP)**: port `MalwareScanner{scan(InputStream)→verdict}` em `document/api/port`, noop V1 (`NoOpMalwareScanner`); ClamAV/ICAP fase 2 sem mudar `api/`; débito P2 registrado no PLAN.
- **M-2 Download cache**: `Cache-Control: private, no-store` + `ETag: "{hash}"` + `If-None-Match` → 304 sem bytes (Could→Must parcial); `Accept-Ranges` fase 2.
- **L-1 Download audit**: todo D11 loga `doc_action=DOWNLOAD doc={} v={} by={} tenant={}` (SLF4J estruturado; evento fase 2).
- **L-2 Cleanup job (P2)**: `ContentCleanupJob` (manual V1, Quartz fase 2) apaga `contents` com `ref_count=0` + files órfãos do offboard.

---

## 5. Data Model & Concurrency

### Entity-Relationship Diagram (ERD)

```mermaid
erDiagram
    company ||--o{ document_types : "tenant"
    company ||--o{ documents : "tenant"
    company ||--o{ contents : "dedup scope"
    document_types ||--o{ documents : "typed by"
    documents ||--o{ document_versions : "has"
    documents }o--|| document_versions : "current"
    contents ||--o{ document_versions : "stored as"
    documents {
        uuid id PK
        uuid company_id FK
        uuid document_type_id FK_NULL
        varchar title
        varchar description
        varchar status
        uuid current_version_id FK_NULL_DEFERRABLE
        timestamptz deleted_at_null
        uuid created_by
        timestamptz created_at
        timestamptz updated_at
    }
    document_versions {
        uuid id PK
        uuid document_id FK
        int version_number
        char content_hash
        bigint size_bytes
        varchar mime_type
        varchar storage_key
        jsonb metadata_json
        uuid created_by
        timestamptz created_at
    }
    contents {
        uuid company_id PK
        char content_hash PK
        bigint size_bytes
        varchar mime_type
        varchar storage_key
        int ref_count
    }
    document_types {
        uuid id PK
        uuid company_id FK
        varchar code
        varchar name
        jsonb schema_json
        varchar status
        uuid created_by
        timestamptz created_at
        timestamptz updated_at
    }
```

### DDL pins (migrations)
- `V20260910001__create_metadata.sql` (**005 metadata, antes**: depende só company): `document_types` + `UNIQUE(company_id,code)` + `CHECK(status IN ('ACTIVE','BLOCKED'))` + `CHECK(code ~ '^[A-Z0-9_]{2,60}$')`.
- `V20260910002__create_document.sql` (**006 document, depois**: FK → types+company): `documents` (+`CHECK(status IN ('DRAFT','PUBLISHED','ARCHIVED'))` + `deleted_at TIMESTAMPTZ NULL` — soft-delete A-05: delete = `SET deleted_at=now()`, queries ativas `WHERE deleted_at IS NULL`; sem `status='DELETED'`), `contents` PK `(company_id,content_hash)` (imutável, sem `updated_at` — exceção `BaseEntity`, ver §9), `document_versions` + `UNIQUE(document_id,version_number)` + `CHECK(version_number>=1)` + índice `(company_id)` (imutável, sem `updated_at`); FK `documents.current_version_id → document_versions(id)` **DEFERRABLE INITIALLY DEFERRED** (A-04).
- NNN `V20260910` sem colisão com aplicadas (`...03001/03002/06001/07001/09001`).

### Concurrency & Consistency

| Entity | Operation | Strategy | Rationale |
|--------|-----------|----------|-----------|
| document_versions | POST new version | Otimista: `SELECT MAX(version)+1` + UNIQUE retry 1x | 2 uploads concorrentes → 1 retry, nunca buraco/duplicata |
| documents.current | version create/restore | Transação única **ordem fixa** (A-04): `INSERT documents(current_version_id=NULL)` → `INSERT version` → `UPDATE documents SET current_version_id` — `@Transactional(REQUIRED)`, FK `INITIALLY DEFERRED` | current nunca aponta versão inexistente; D1 cria doc+1ª versão na mesma tx |
| contents.ref_count | reuse/increment | `UPDATE ... ref_count+1` na mesma tx do version INSERT | dedup sem perda de referência |
| documents.status | PATCH | State machine em domain (DRAFT→PUBLISHED→ARCHIVED; ARCHIVED terminal) | transição ilegal → 422 |

---

## 6. Event Model, Integrations & Messaging Isolation

- **Isolation**: tópicos futuros `atlas.{tenant}.doc.*` ou header `tenant_id`; cross-tenant leakage impossível por design (payload carrega `companyId`, consumer valida).
- **Delivery**: V1 `DomainEventPublisher` noop/log (sem outbox); fase 2 outbox + at-least-once + consumer idempotente por `idempotencyKey`. **Regra (A-06)**: keys determinísticas — função pura de (id + versão/schema-hash), SEM timestamp/wall-clock; retry do mesmo input = mesma key.
- **Event Registry**:

| Event Name | Producer | Consumer(s) | Payload | Idempotency Key |
|------------|----------|-------------|---------|-----------------|
| `DocumentCreated` | document-impl | audit(f2), search(f2) | `{documentId, companyId, typeId, v:1, by, at}` | `doc:{id}:v1` |
| `VersionCreated` | document-impl | search(f2), ocr(f2) | `{documentId, version, hash, mime, size, by, at}` | `doc:{id}:v{N}` |
| `StatusChanged` | document-impl | audit(f2) | `{documentId, from, to, by, at, version}` | `doc:{id}:status:{to}:v{N}` (N=current na transição; determinística, sem timestamp) (A-06) |
| `TypeCreated/TypeChanged` | metadata-impl | audit(f2) | `{typeId, companyId, code, schemaHash, by, at}` | `type:{id}:schema:{schemaHash8}` (SHA-256 curto do `schema_json` normalizado; determinística) (A-06) |
| `ContentProcessingRequested` (F2) | document-impl | processing/OCR | `{hash, mime, storageKey, companyId}` | `ocr:{company}:{hash}` |
| `DocumentIndexed` (F2) | document-impl | search/Solr | `{documentId, version, title, metadata}` | `idx:{id}:v{N}` |

---

## 7. Invariants & Property-Based Testing (PBT)

### 7.1 Entity Invariants

| Entity | Property | Description |
|--------|----------|-------------|
| Document | `company_id` imutável e nunca nulo | mudança tenant = novo documento |
| Document | `current_version_id ∈ versions(document)` ou NULL (só pré-v1 transitório) | current sempre resolvível |
| Version | imutável após INSERT (todos os campos) | correção = nova versão |
| Version | `version_number` denso 1..N sem buraco por documento | `MAX+1` + UNIQUE |
| Content | `(company,hash) → storage_key` único; `ref_count == count(versions usando)` | dedup consistente |
| Type | `code` UPPER_SNAKE, único por tenant, imutável | PUT com code divergente → 400 |
| Type | `schema_json` válido (fields com key/type) | schema inválido → 422 na escrita do tipo |
| Document | soft-delete via `deleted_at` (NULL=ativo); nunca DELETE físico | delete = `SET deleted_at=now()` + `ref_count--`; listas/filtros `WHERE deleted_at IS NULL`; restore de deletado → 404 (A-05) |

### 7.2 Workflow & State Invariants
- Status machine: `DRAFT→PUBLISHED→ARCHIVED`; `PUBLISHED→DRAFT` proibido; `ARCHIVED` terminal (qualquer transição de ARCHIVED → 422 `ILLEGAL_STATUS`); delete só `DRAFT` (ou `?force` em PUBLISHED → 409 sem force `DOCUMENT_NOT_DRAFT`).
- Upload sem tipo: `document_type_id` NULL permite `metadata_json={}`; com tipo: metadata OBRIGATÓRIA e válida contra schema.
- Soft-delete (A-05): D5 nunca remove linha; `deleted_at` setado + audit WARN; `TYPE_IN_USE` conta só `deleted_at IS NULL`.
- Restore v_k cria v_{N+1} com mesmo `content_hash` (bytes compartilhados, `ref_count++`); nunca move ponteiro para trás.
- Download `?version=` fora do intervalo → 404; sem `version` → current.

### 7.3 Generator Constraints

| Field | Type | Constraint | PBT Goal |
|-------|------|------------|----------|
| title | string | 2..200 chars |liaison form/Bean |
| code | string | `^[A-Z0-9_]{2,60}$` | normalização NFD→ASCII upper |
| file | binary | ≤25 MB; mime allowlist | 413/415 |
| version_number | int | ≥1 denso | sem buraco após concorrência |
| metadata_json | object | keys ⊆ schema; required presentes; types (text/number/date/enum) | validação schema |

---

## 8. Functional Requirements & Core Journeys

```mermaid
journey
    title Tenant admin gerencia documento
    section Tipar
    Criar tipo com schema: 5: Admin
    section Documentar
    Criar doc com upload: 5: Admin
    Publicar: 4: Admin
    section Versionar
    Subir v2: 5: Admin
    Restaurar v1 como v3: 4: Admin
    Baixar bytes: 5: Membro
```

### RF-01..14 (Must MVP)

| ID | Requisito | Endpoint |
|----|-----------|----------|
| RF-01 | Criar documento (título+tipo opcional+metadata+arquivo v1) | D1 POST |
| RF-02 | Filtrar/listar paginado (q, status, typeId) cap 100 | D2 GET filter |
| RF-03 | Obter por id (com current + type snapshot resumido) | D3 GET |
| RF-04 | Atualizar metadados (title/description/type+metadata; nunca bytes) | D4 PUT |
| RF-05 | Excluir (DRAFT direto; PUBLISHED exige force; ARCHIVED bloqueia sem force) | D5 DELETE |
| RF-06 | Transicionar status (machine §7.2) | D6 PATCH status |
| RF-07 | Criar nova versão (upload; server numera, hasheia, dedupa) | D7 POST versions |
| RF-08 | Listar versões (desc, paginado) | D8 GET versions |
| RF-09 | Obter versão específica | D9 GET version |
| RF-10 | Restaurar versão (cria N+1 copiando hash) | D10 POST restore |
| RF-11 | Download bytes (current ou ?version=; Content-Disposition) | D11 GET content |
| RF-12 | Criar tipo documental (code+name+schema_json) | T1 POST types |
| RF-13 | Listar tipos (paginado) | T2 GET types/filter |
| RF-14 | Editar/excluir tipo (code imutável; delete bloqueia se docs usam → 409) | T3 PUT / T4 DELETE |

### RN-01..09

| ID | Regra | Enforcement |
|----|-------|-------------|
| RN-01 | Isolamento tenant (tudo escopado `company_id`; cross → 404) | CompanyContext + specs + IT |
| RN-02 | DOCUMENT≠VERSION≠CONTENT; versão imutável | sem endpoint UPDATE/DELETE version |
| RN-03 | Dedup SHA-256 por tenant com ref_count | service + contents PK |
| RN-04 | Snapshot metadata/schema por versão; validação só na escrita | validator port + JSONB |
| RN-05 | Upload ≤25 MB (413); mime allowlist (415); hash server-side | filter multipart + magic-bytes |
| RN-06 | `code` tipo UPPER_SNAKE único/tenant imutável | CHECK + UNIQUE + 400/409 |
| RN-07 | Status machine DRAFT→PUBLISHED→ARCHIVED terminal | domain method `transition()` |
| RN-08 | Auditoria `created_by/at` + log estruturado em escrita | JWT + SLF4J |
| RN-09 | RBAC nos 15 (`@HasPermission`); GETs inclusive | annotation + IT 403 |

### BDD-01..10 (resumo; cenários completos no PLAN)

1. Criar tipo `CONTRATO` com campo exigido → 201; criar doc sem o campo → 422.
2. Upload PDF 1 MB → 201 v1 com `content_hash` sha256; re-upload mesmo bytes em outro doc → mesmo hash, `ref_count=2`.
3. Upload 30 MB → 413 `FILE_TOO_LARGE`; `.exe` → 415 `UNSUPPORTED_MEDIA`.
4. `PUBLISHED→DRAFT` → 422; `ARCHIVED` + nova versão → 422 `ARCHIVED_IMMUTABLE`.
5. Restore v1 (N=2) → 201 v3 com hash de v1; download v3 == bytes v1.
6. Cross-tenant GET id alheio → 404 (não 403).
7. DELETE PUBLISHED sem force → 409; com `?force=true` → 204.
8. DELETE tipo em uso → 409 `TYPE_IN_USE`; tipo livre → 204.
9. `size=500` no filter → 200 com 100 itens (clamp, nunca 400).
10. Sem token → 401; sem permissão → 403 com `errorCode`.

### MoSCoW
- **Must**: RF-01..14 + RN-01..09 + 15 endpoints + UI §10.
- **Should**: magic-bytes check, clamp, masked storage_key, ETag no download.
- **Could**: preview PDF, ETag/If-None-Match, total bytes por tenant.
- **Won't (fase 2)**: OCR, Solr full-text, S3, ACL granular, workflow, retention.

---

## 9. API Contracts (15 endpoints `internal/v1`)

> Base: `/internal/v1` (padrão `web/internal`; gateway prefixa `/api`). Auth `Bearer` sempre. `companyId` do contexto, nunca URL/body.

### D1 `POST /internal/v1/documents` — `DOCUMENT_WRITE` — 201
Multipart `title (@Valid 2..200, espelho zod frontend), description?, documentTypeId?, metadataJson?, file` (streaming `InputStream`, nunca `getBytes()`). Sucesso `{id, title, status:DRAFT, currentVersion:1, contentHash, sizeBytes}`.
Erros: 400 validation, 401, 403, 404 type alheio, 409 n/a, 413 `FILE_TOO_LARGE`, 415 `UNSUPPORTED_MEDIA`, 422 schema `METADATA_INVALID`.

### D2 `GET /internal/v1/documents/filter?q=&status=&documentTypeId=&page=&size=` — `DOCUMENT_READ` — 200
Page `{content:[{id,title,status,typeCode,currentVersion,updatedAt}], page,size,total}`; `size` clamp 100.

### D3 `GET /internal/v1/documents/{id}` — `DOCUMENT_READ` — 200
`{id,title,description,status,type:{id,code,name},currentVersion:{number,hash,size,mime,createdAt},metadata:{...},createdBy/At}`. 404 cross/inválido.

### D4 `PUT /internal/v1/documents/{id}` — `DOCUMENT_WRITE` — 200
Body `{title, description, documentTypeId, metadataJson}` (bytes imutáveis aqui). ARCHIVED → 422. 422 schema.

### D5 `DELETE /internal/v1/documents/{id}[?force]` — `DOCUMENT_DELETE` — 204
DRAFT → 204; PUBLISHED sem force → 409 `DOCUMENT_NOT_DRAFT`; ARCHIVED sem force → 409; `force=true` permite (audit WARN).

### D6 `PATCH /internal/v1/documents/{id}/status` — `DOCUMENT_PUBLISH` — 200
Body `{to: PUBLISHED|ARCHIVED}`; machine §7.2; ilegal → 422 `ILLEGAL_STATUS`; tenant suspenso → 422 `TENANT_SUSPENDED`.

### D7 `POST /internal/v1/documents/{id}/versions` — `DOCUMENT_WRITE` — 201
Multipart `file + metadataJson?`; server numera/hash/dedupa; ARCHIVED → 422. Retorna `{version, hash, sizeBytes, deduped:true|false}`.

### D8 `GET /internal/v1/documents/{id}/versions?page=&size=` — `DOCUMENT_READ` — 200
Lista desc `{version,hash,size,mime,createdBy/At}` paginada clamp.

### D9 `GET /internal/v1/documents/{id}/versions/{v}` — `DOCUMENT_READ` — 200
Metadados da versão (sem bytes). Fora do intervalo → 404.

### D10 `POST /internal/v1/documents/{id}/versions/{v}/restore` — `DOCUMENT_VERSION_RESTORE` — 201
Cria N+1 copiando hash de v; ARCHIVED → 422. Retorna nova versão.

### D11 `GET /internal/v1/documents/{id}/content[?version=]` — `DOCUMENT_READ` — 200
Bytes `application/octet-stream` + `Content-Disposition: attachment; filename="doc-vN.ext"; filename*=UTF-8''{sanitized}` (sanitize: strip path, ASCII fallback, RFC 5987) + `ETag: "{hash}"` + `Cache-Control: private, no-store` + `If-None-Match` → 304 (M-2) + audit `DOWNLOAD` (L-1). `?version=` default current.

### T1 `POST /internal/v1/document-types` — `TYPE_WRITE` — 201
Body `{code, name, description?, schema:{fields:[{key,label,type:TEXT|NUMBER|DATE|ENUM,required,options?}]}, status?:ACTIVE}`. code normalizado NFD→UPPER_SNAKE; duplicado → 409 `TYPE_CODE_EXISTS`; schema inválido → 422 `SCHEMA_INVALID`.

### T2 `GET /internal/v1/document-types/filter?q=&status=&page=&size=` — `TYPE_READ` — 200
Page clamp 100.

### T3 `PUT /internal/v1/document-types/{id}` — `TYPE_WRITE` (+ `TYPE_BLOCK` quando campo `status` muda — OR: `has(TYPE_WRITE) OR (status-only AND has(TYPE_BLOCK))`; alternativa PATCH `/status` dedicada — decisão no PLAN) — 200
Body `{name, description, schema, status}` (`@Valid`; `code` divergente → 400 `IMMUTABLE_FIELD`); `status` BLOCKED com docs ativos → permitido (escrita nova bloqueia, leitura ok).

### T4 `DELETE /internal/v1/document-types/{id}` — `TYPE_DELETE` — 204
Em uso por documents → 409 `TYPE_IN_USE` (corpo `{documentCount}`); livre → 204.

### DTOs (nomes físicos web)
`DocumentCreateDTO(multipart)`, `DocumentResponseDTO`, `DocumentUpdateDTO(@Valid)`, `StatusPatchDTO`, `VersionResponseDTO`, `DocumentTypeSaveDTO(@Valid)`, `DocumentTypeResponseDTO`, mappers `toDomain/toResponse` (construtor privado + `of()`).

### Error codes (HTTP + `errorCode` corpo)

| Code | HTTP | Quando |
|------|------|--------|
| `METADATA_INVALID` | 422 | metadata viola schema do tipo |
| `SCHEMA_INVALID` | 422 | schema_json do tipo malformado |
| `TYPE_CODE_EXISTS` | 409 | UNIQUE(company,code) |
| `TYPE_IN_USE` | 409 | DELETE tipo com documents (corpo `documentCount`) |
| `IMMUTABLE_FIELD` | 400 | PUT tipo com `code` divergente |
| `ILLEGAL_STATUS` | 422 | transição fora da machine |
| `DOCUMENT_NOT_DRAFT` | 409 | DELETE PUBLISHED sem force |
| `ARCHIVED_IMMUTABLE` | 422 | version/restore em ARCHIVED |
| `FILE_TOO_LARGE` | 413 | >25 MB |
| `UNSUPPORTED_MEDIA` | 415 | fora allowlist / magic-bytes fail |
| `RATE_LIMITED` | 429 | upload >5/min (H-2; `Retry-After`) |
| `TENANT_QUOTA_EXCEEDED` | 413/422 | quota tenant excedida (H-2, P2 contador) |
| `TENANT_SUSPENDED` | 422 | company BLOCKED + escrita/version (enum `ErrorCode`, `TenantSuspendedException` em `commons/api`) |
| padrão | 400/401/403/404/409/422 | validation/authz/not-found(404 cross-tenant)/conflict/unprocessable |

> Handler: `commons` — `GlobalExceptionHandler` (`BaseException→httpStatus`; Bean/`HttpMessageNotReadable`→400; `MaxUploadSizeExceeded`→413 `FILE_TOO_LARGE`; 429 `Retry-After` + `RATE_LIMITED`). Enums em arquivos próprios (`DocumentStatus`, `DocumentTypeStatus`, `ErrorCode` incl. `TENANT_SUSPENDED`), `@Enumerated(STRING)`; `TENANT_SUSPENDED` via `TenantSuspendedException(422)` em `commons/api`.

### Acceptance Criteria p/ PLAN (M-01..M-09 → AC vinculantes)
- [ ] M-01 Ordem migrations 005 metadata (`V20260910001`) → 006 document (`V20260910002`); `flyway.locations` nessa ordem.
- [ ] M-02 `GlobalExceptionHandler` dono `commons` (não `security/impl`); cobre 429 + `TENANT_SUSPENDED`.
- [ ] M-03 T3 status: `TYPE_WRITE OR (status-only AND TYPE_BLOCK)` ou PATCH `/status` dedicado — PLAN decide, IT cobre 403 matriz.
- [ ] M-04 Multipart `max-file-size=25MB` + `max-request-size=26MB`; controller recebe `InputStream`, service streama até disco/hash; nenhum `getBytes()`/`byte[]` integral; IT 30 MB → 413.
- [ ] M-05 Download `Content-Disposition` com `filename*` RFC 5987 + sanitize (strip `/\\`, ASCII fallback); IT filename malicioso.
- [ ] M-06 `@Valid` em `title`/`metadataJson`/`TypeSaveDTO` + espelho zod no form dinâmico; 422 field error mapeado.
- [ ] M-07 `ContentEntity`/`DocumentVersionEntity` imutáveis sem `updated_at` (exceção `BaseEntity` documentada); `SchemaAlignmentTest` verde.
- [ ] M-08 `TENANT_SUSPENDED` em enum `ErrorCode` + `TenantSuspendedException(422)` em `commons/api`; D6 IT company BLOCKED → 422.
- [ ] M-09 UI espelho §10 vira AC funcionais do PLAN frontend (rotas/guards/drawer/i18n zero literal).

### Módulos físicos (8, padrão)

```
backend/document/{api,impl,dbupdate,web}  // web/internal/v1
api: domain/Document, DocumentVersion, ContentInfo; vo/DocumentTitle (`@Valid` title 2..200 espelho zod); port/ContentStorage, DocumentTypeValidator(interface, out→metadata), MalwareScanner(port noop V1, M-1); service/DocumentService, DocumentVersionService; exceptions/* (`TenantSuspendedException` reusa `commons/api`); converter/*
impl: entity/DocumentEntity, DocumentVersionEntity, ContentEntity; repository/* (AbstractRepository); service/*Impl; infra/storage/LocalFileSystemContentStorage
dbupdate: resources/db/migration/document/V20260910002__create_document.sql
web/internal: controller/DocumentControllerV1, DocumentVersionControllerV1; dto/*; mapper/*
backend/metadata/{api,impl,dbupdate,web}
api: domain/DocumentType; vo/TypeCode, TypeSchema; service/DocumentTypeService; exceptions/* (validator NÃO aqui — impl em `metadata/impl/adapter/MetadataDocumentTypeValidator`, A-02)
impl: entity/DocumentTypeEntity; repository/*; service/*Impl
dbupdate: resources/db/migration/metadata/V20260910001__create_metadata.sql
web/internal: controller/DocumentTypeControllerV1; dto/*; mapper/*
bootstrap: + 8 módulos + flyway locations += classpath:db/migration/metadata,classpath:db/migration/document (ordem 005→006) (multipart `max-file-size=25MB` + `max-request-size=26MB` em properties; streaming sem `getBytes()`)
```

### Test Strategy (A-03)
- Unit (`impl/src/test`): services (happy + machine ilegal + dedup reuse + restore copia hash + TYPE_IN_USE + METADATA_INVALID + concorrência MAX+1 retry + `TENANT_SUSPENDED` + quota), `TypeCode` normalização NFD→ASCII upper, `TypeSchema` validação, converters via `of()`; mocks `ContentStorage`/`DocumentTypeValidator`/`MalwareScanner`; coverage service ≥80%, domain ≥90%.
- Integration (`backend/integration-test/src/test/.../{document,metadata}/` ou `bootstrap/src/test` até harness existir; `@SpringBootTest(RANDOM_PORT)` + `@AutoConfigureMockMvc`, Testcontainers PostgreSQL 16-alpine, `DatabaseCleaner.reset()` TRUNCATE CASCADE — NUNCA `MockMvcBuilders.standaloneSetup`, NUNCA H2): 15 endpoints × (2xx + tabela erros + 401/403 + cross-tenant 404 + clamp `size=500→100` + multipart 413/415 + magic-bytes `exe→pdf`=415 + download bytes igualdade + `If-None-Match`→304 + `ref_count` após dedup + restore cria N+1 + soft-delete `deleted_at` setado + rate-limit upload 5/min→429).
- Gate: `SchemaAlignmentTest` (toda `@Column` ↔ migrations incl. `current_version_id DEFERRABLE`, `deleted_at`, `metadata_json` JSONB `@JdbcTypeCode`, `contents` PK composta; exceção documentada: `ContentEntity`/`DocumentVersionEntity` imutáveis sem `updated_at` — não estendem `BaseEntity` cheio) verde antes de IT/boot.

---

## 10. Frontend (espelho vinculante do parecer UX)

- **Rotas/nav**: `/documents` (lista, `DOCUMENT_READ`), `/documents/new`, `/documents/:id` (detail + drawer versões), `/types` (admin, `TYPE_READ`); nav `Conteúdo > Documentos`, `Admin > Tipos`; guards por permissão → 403 view; Pulse (direção visual global) nos headers/cards.
- **DocListView**: `BaseSearchFilter` (q + status + tipo select) + `BaseDataTable` (título, tipo badge, status badge DRAFT cinza/PUBLISHED verde/ARCHIVED âmbar, versão atual mono, atualizado em, ações ver/nova versão/excluir); paginação server-side clamp; `Skeleton`/empty/error; debounce 300ms.
- **DocumentFormView**: campos título (2-200 contador) + descrição (≤1000) + tipo select + **form dinâmico** renderizado do `schema.fields` (text/number/date/enum + required) via vee-validate+zod espelhando Bean; erro 422 `METADATA_INVALID` → field error + toast.
- **UploadZone**: drag-drop + click (input file), allowlist visível, barra progresso (axios `onUploadProgress`), pré-validação 25 MB client (UX) + server decide (413/415 → toast + estado erro); re-upload mesmo arquivo indica `deduped`.
- **VersionsDrawer** (`Sheet` 480px direita): timeline desc (badge vN + current, hash curto mono, tamanho, data, autor), botões baixar (por versão) + restaurar (confirm; 201 → toast + bump current); ARCHIVED → ações desabilitadas + tooltip.
- **Types admin**: `TypesListView` (tabela code mono/status/updated + ações) + `TypeFormModal` (code só create hint UPPER_SNAKE auto, nome, schema builder: add/remove field com tipo/required/options) + delete confirm com `documentCount`.
- **Store/service**: `src/modules/documents/{model,service,store,pages,components}` + `src/modules/types/...`; Pinia `useDocumentStore` (page, current, versions) + `useTypeStore`; axios `/api/internal/v1/documents|document-types`.
- **i18n keys** (`documents.*`, `types.*`, PT-BR + en-US, zero literal): `documents.title/list/search/upload/newVersion/restore/download/status/empty`, `documents.fields.{title,description,type,metadata,file}`, `documents.status.{DRAFT,PUBLISHED,ARCHIVED}`, `documents.errors.{METADATA_INVALID,FILE_TOO_LARGE,UNSUPPORTED_MEDIA,ILLEGAL_STATUS,DOCUMENT_NOT_DRAFT,ARCHIVED_IMMUTABLE}`, `types.title/fields/errors.{TYPE_CODE_EXISTS,TYPE_IN_USE,SCHEMA_INVALID,IMMUTABLE_FIELD}`.
- **a11y/vis**: WCAG AA (focus visível, aria-labels, Esc fecha drawer/modal, focus trap, contraste); 1280×800 + 375×800; dark mode; lazy routes.

---

## Delta Specs

> **Feature ID**: `document-management`
> **SPEC Source**: `.spec/backend/document-management/SPEC.md`

### Delta: `.doc/especificacao-sistema.md`
#### MODIFIED
> **Seção alvo**: `§6 SSoT`
```
Adicionar BCs document (RF-01..11, RN-01..05/07..09) + metadata (RF-12..14, RN-04/06); invariante DOCUMENT≠VERSION≠CONTENT; dedup SHA-256 tenant; snapshot JSONB; 10 error codes (413/415/422); Won't OCR/Solr/S3 fase 2.
```

### Delta: `.doc/arquitetura-backend.md`
#### MODIFIED
> **Seção alvo**: `bounded contexts`
```
Adicionar document/{api,impl,dbupdate,web/internal} (owner Document/Version/Content + port ContentStorage→adapter local) + metadata/{api,impl,dbupdate,web/internal} (owner DocumentType + validator port); api→commons/api (+doc→meta port, sem impl→impl); bootstrap +8 + 2 flyway locations; eventos Document*/Type* noop V1, broker fase 2.
```

### Delta: `.agents/rules/db-migration-flyway.md`
#### MODIFIED
> **Seção alvo**: `Ordem das Migrations`
```
Linhas 005 document (V20260910002, após metadata) + 006 metadata (V20260910001): types + documents/versions/contents, UNIQUEs, CHECKs, PK(hash,company), current FK deferrable; locations += db/migration/{document,metadata}.
```

### Delta: `AGENTS.md`
#### MODIFIED
> **Seção alvo**: `Repo Layout / Estado atual`
```
 document/ + metadata/ api/impl/dbupdate/web/internal (document-management SDD Fase 1: PROPOSAL+SPEC, sem src); bootstrap agrega 8 módulos quando PLAN/TASKS implementar.
```

### Delta: `.agents/rules/security-standard.md`
#### ADDED
```
Exemplo A01/API5: DOCUMENT_READ/WRITE/DELETE/PUBLISH/VERSION_RESTORE + TYPE_READ/WRITE/DELETE/BLOCK com @HasPermission nos 15; cross-tenant → 404; multipart 25 MB 413 + allowlist 415.
```
> **Inserir após**: `seção A01 — Broken Access Control`

### Resumo do Impacto

| Documento | ADDED | MODIFIED | REMOVED |
|-----------|-------|----------|---------|
| `.doc/especificacao-sistema.md` | 0 | 1 | 0 |
| `.doc/arquitetura-backend.md` | 0 | 1 | 0 |
| `.agents/rules/db-migration-flyway.md` | 0 | 1 | 0 |
| `AGENTS.md` | 0 | 1 | 0 |
| `.agents/rules/security-standard.md` | 1 | 0 | 0 |
