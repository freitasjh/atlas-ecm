# Architecture & Software Specification — Folder Management Fase 1

> **ID**: `folder-management`
> **Status**: `Draft`
> **Author**: architect (Principal Engineer)
> **Date**: 2026-09-10
> **Source**: `.spec/backend/folder-management/PROPOSAL.md` + Fase 0 Architect/Product/UX
> **Stack**: Java 21 + Spring Boot 4.1.1, PostgreSQL LTS + Flyway, Vue 3 + shadcn-vue + Pinia + i18n
> **Fase**: 1 — sem código, sem publisher/autor/expira

---

## 1. Architecture Decision Records (ADRs)

### FLD-001: Folder dentro do BC `document` (sem novo módulo Maven)
- **Decision**: `api/domain/Folder`, `impl/entity/FolderEntity`, `web/internal/FolderControllerV1` dentro de `document/{api,impl,dbupdate,web/internal}`. Sem BC `folder/`.
- **Context**: Fase 1 = tree simples + regra parentFolder; sem ciclo de vida independente que justifique BC. Herda ADR-007.
- **Trade-offs**: + KISS, 1 Flyway, 1 transação, sem ciclo Maven, reutiliza CompanyContext/guard; − acoplamento folder↔document, extração futura move pacotes. Aceito.
- **Regra**: `api/` zero import infra; `CompanyContext` dono `commons` lido só em `impl`/`web`; `bootstrap` sem módulo novo.

### FLD-002: Tree 1-N + root física por tenant
- **Decision**: `folders.parent_id FK NULL=root`; 1 linha root física por `company_id` (`parent_id NULL`, `code='ROOT'`, `name='Raiz'`), criada via migration backfill + `ensureRoot` idempotente no service.
- **Context**: Root virtual quebra FK NOT NULL + breadcrumb + auditoria.
- **Trade-offs**: + query uniforme, FK simples, auditoria; − 1 linha extra por tenant (irrelevante).
- **Regra**: root `name` editável? NÃO fase 1 (imutável, rename 422 `ROOT_IMMUTABLE`); root `parent_id` sempre NULL; `depth(root)=0`.

### FLD-003: Materialized path TEXT + depth (closure adiada)
- **Decision**: `path TEXT NOT NULL` (`/<rootId>/<id>/.../` com UUIDs) + `depth INT NOT NULL CHECK 0..20`; índice `(company_id, path text_pattern_ops)`.
- **Context**: Leitura tree/breadcrumb/descendência em 1 query `LIKE`; move raro em ECM MVP.
- **Trade-offs**: + leitura O(1 query), sem JOIN recursivo; − move reescreve subtree (N UPDATEs, transação única, raro e pequeno). Closure fase 2 se provar lento.
- **Regra**: `path`/`depth` server-computed, nunca input; `depth>20` → 422 `DEPTH_EXCEEDED`.

### FLD-004: Move anti-ciclo transacional
- **Decision**: Move valida mesmo tenant + `dest != self` + `dest.path NOT LIKE concat(self.path,'%')` + `dest != descendant` na mesma transação com `SELECT FOR UPDATE` na linha movida; recompute `path/depth` da subtree via `REPLACE(path, oldPrefix, newPrefix)` + `depth + delta`.
- **Context**: Ciclo corrompe tree irreversivelmente sem reparo manual.
- **Trade-offs**: + invariante garantido no DB + app; − lock curto na subtree (aceitável).
- **Regra**: mover root → 422 `ROOT_IMMUTABLE`; mover para mesmo parent = noop 200 (idempotente).

### FLD-005: Delete 409/force guardado, nunca cascade docs
- **Decision**: Com filhos ou docs → 409 `FOLDER_NOT_EMPTY` sem `?force=true`; com `force=true` → se docs vivos em qualquer descendente → 422 `FOLDER_HAS_DOCUMENTS` (exige mover/arquivar docs primeiro); senão cascade recursivo só em subpastas vazias. `documents` nunca deletado por folder delete.
- **Context**: Cascade físico em docs destrói auditoria DOCUMENT≠VERSION≠CONTENT.
- **Trade-offs**: + segurança; − UX exige 2 passos quando há docs (intencional, modal 409 explica).
- **Regra**: delete root → 422 `ROOT_IMMUTABLE` mesmo com force.

### FLD-006: Eventos tipados agora, broker fase 2
- **Decision**: `FolderCreated/FolderRenamed/FolderMoved/FolderDeleted` com payload + `idempotencyKey`, via `DomainEventPublisher` noop/log V1; RabbitMQ + outbox fase 2 sem mudar `api/`.
- **Context**: search/index, audit, workflow futuros consomem move/delete.
- **Trade-offs**: + contrato estável V1; − sem entrega garantida V1 (log only).
- **Regra**: evento publicado APÓS commit (ou `afterCommit`); nunca bloqueia escrita se publisher falhar (log warn).

### FLD-007: 10 endpoints `internal/v1`, RBAC 4 permissões
- **Decision**: F1..F10 sob `@HasPermission FOLDER_*` (ver §3/§9); sem seed RBAC V1 (convenção + IT 403 por endpoint; grants em `access-control` futuro).
- **Permissões**: `FOLDER_READ/WRITE/DELETE/MOVE` (MOVE separado para permitir leitura+criação sem mover).

---

## 2. Domain Context, Tenant Strategy & Provisioning

- **Bounded Context**: `document` (owner Folder + Document/Version/ContentInfo). Consumido futuro por `access-control` (ACL por subtree), `search` (faceta pasta), `workflow`, `audit`.
- **System Type**: Core Backend CRUD hierárquico + UI gestão; sem worker/async V1.
- **Tenant Provisioning**: criar `company` não semeia pastas além da root (lazy via `ensureRoot` no primeiro uso OU backfill migration para tenants existentes); sem DDL por tenant (row-level).
- **Tenant Lifecycle**: Suspend → escrita folder 422 `TENANT_SUSPENDED`, leitura ok; Offboard → cascade `folders` + `documents` por `company_id`.
- **Tenant Strategy**: row-level (`company_id NOT NULL` + FK + índice em `folders` e `documents.parent_folder_id`). Resolução central `CompanyContext` dono `commons`; `api/` recebe `companyId` explícito; nenhum `companyId` em DTO/URL. Cross-tenant → 404 uniforme. Paginação cap 100 clamp (`size>100 → 100`, nunca 400).

---

## 3. Identity & Access Management (IAM)

- **IdP/Protocol/Session**: herdado identity (Local BCrypt + JWT RS256 `company_id`; Bearer obrigatório nos 10).
- **MFA**: fora de escopo V1.
- **RBAC Matrix** (`@HasPermission` por método, tenant-scoped):

| Permissão | Endpoints | Quem tem (convenção) |
|-----------|-----------|----------------------|
| `FOLDER_READ` | F2 filter, F3 tree, F4 get, F8 children, F9 breadcrumb, F10 docs-in-folder | TENANT_ADMIN, MEMBER, leitura |
| `FOLDER_WRITE` | F1 create, F5 rename/update | TENANT_ADMIN, MEMBER editor |
| `FOLDER_MOVE` | F6 move | TENANT_ADMIN, MEMBER editor |
| `FOLDER_DELETE` | F7 delete | TENANT_ADMIN |

---

## 4. Security, Key Management (KMS) & Disaster Recovery

- **Threat model (STRIDE leve)**:
  - Spoofing: JWT `company_id` forjado → RS256 + `iss/aud/exp/alg` server-side.
  - Tampering: `company_id/path/depth` no body → ignorados (server calcula); `parentId` validado pertence ao tenant senão 404.
  - Repudiation: `created_by` do JWT em toda escrita; audit log `folder_action={} folder={} by={} tenant={}`.
  - Info disclosure: cross-tenant → 404 uniforme (nunca 403 que confirma existência); DTOs projeção (sem `path` interno? expor `path` sim mas sem `company_id`); tree não vaza nomes de outro tenant.
  - DoS: Bean Validation + `name` cap 120 + paginação clamp + tree cap (profundidade 20, tree response cap 2000 nós com `?depth=` + lazy children); sem N+1 (1 query por nível/tree via `LIKE`).
  - EoP: `@HasPermission` nos 10 inclusive GETs; IT 403 por endpoint.
- **KMS/BDR**: herdados (JWT Vault/env; PITR PostgreSQL; folders no backup global).

---

## 5. Data Model & Concurrency

### Entity-Relationship Diagram (ERD)

```mermaid
erDiagram
    company ||--o{ folders : "tenant"
    folders }o--o| folders : "parent"
    folders ||--o{ documents : "contains"
    company ||--o{ documents : "tenant"
    folders {
        uuid id PK
        uuid company_id FK_NOTNULL
        uuid parent_id FK_NULL
        varchar code_ROOT
        varchar name
        text path
        int depth
        uuid created_by
        timestamptz created_at
        timestamptz updated_at
    }
    documents {
        uuid id PK
        uuid company_id FK_NOTNULL
        uuid parent_folder_id FK_NOTNULL_2step
    }
```

### DDL planejado (1 migration `V20260910NNN__folders`)

```sql
CREATE TABLE IF NOT EXISTS folders (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    parent_id UUID REFERENCES folders(id) ON DELETE RESTRICT,
    code VARCHAR(32) NOT NULL DEFAULT 'CUSTOM' CHECK (code IN ('ROOT','CUSTOM')),
    name VARCHAR(120) NOT NULL CHECK (char_length(name) BETWEEN 2 AND 120),
    path TEXT NOT NULL,
    depth INT NOT NULL CHECK (depth BETWEEN 0 AND 20),
    created_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_folders_company_parent_name UNIQUE (company_id, parent_id, name),
    CONSTRAINT chk_root_parent CHECK ((code='ROOT' AND parent_id IS NULL) OR (code='CUSTOM'))
);
CREATE INDEX IF NOT EXISTS idx_folders_company_parent ON folders(company_id, parent_id);
CREATE INDEX IF NOT EXISTS idx_folders_company_path ON folders(company_id, path text_pattern_ops);
-- step 1: add nullable
ALTER TABLE documents ADD COLUMN IF NOT EXISTS parent_folder_id UUID REFERENCES folders(id) ON DELETE RESTRICT;
-- backfill: ensureRoot por company + UPDATE documents SET parent_folder_id=root WHERE NULL
-- step 2 (mesma migration, após backfill): SET NOT NULL
ALTER TABLE documents ALTER COLUMN parent_folder_id SET NOT NULL;
CREATE INDEX IF NOT EXISTS idx_documents_parent_folder ON documents(parent_folder_id);
```

> Nota: `UNIQUE (company_id, parent_id, name)` com NULL parent usa semântica Postgres (NULLs distintos) — reforçar unicidade de root via `UNIQUE (company_id) WHERE code='ROOT'` (partial index) + guard app. Sibling-name case-insensitive? Fase 1 case-sensitive exato; normalização `trim` app-side.

### Concurrency & Consistency

| Entity | Operation | Strategy | Rationale |
|--------|-----------|----------|-----------|
| folders | create/move/rename | Pessimistic (`SELECT FOR UPDATE` linha afetada) + transação REQUIRED | previne ciclo/path drift concorrente |
| folders | read tree/children | Optimistic/none, 1 query `LIKE`, SUPPORTS | leitura sem lock |
| documents | backfill parent | Batched por `company_id`, REQUIRED | evita lock longo |

---

## 6. Event Model, Integrations & Messaging Isolation

- **Messaging Isolation**: tópicos futuros tenant-aware (`atlas.{tenant}.folder.*`); V1 sem broker, sem leak possível (noop local).
- **Delivery Guarantee**: V1 noop/log (documentado); fase 2 Outbox + at-least-once.
- **Event Registry**:

| Event Name | Producer | Consumer(s) | Payload Structure | Idempotency Key |
|------------|----------|-------------|-------------------|-----------------|
| `FolderCreated` | FolderServiceImpl | — (fase 2: search/audit) | `{folderId, companyId, parentId, name, path, depth, by, at}` | `folder:{id}:created` |
| `FolderRenamed` | FolderServiceImpl | — | `{folderId, companyId, oldName, newName, by, at}` | `folder:{id}:rename:{ts}` |
| `FolderMoved` | FolderServiceImpl | — (fase 2: reindex subtree) | `{folderId, companyId, oldParentId, newParentId, oldPath, newPath, by, at}` | `folder:{id}:move:{ts}` |
| `FolderDeleted` | FolderServiceImpl | — | `{folderId, companyId, path, force, by, at}` | `folder:{id}:deleted` |

---

## 7. Invariants & Property-Based Testing (PBT)

### 7.1 Entity Invariants

| Entity | Property (Invariant) | Description |
|--------|----------------------|-------------|
| Folder | tenant-scoped | `folder.company_id == contexto`; cross-tenant sempre 404 |
| Folder | root única | 1 `code=ROOT, parent_id NULL` por `company_id` |
| Folder | root imutável | root nunca rename/move/delete (422) |
| Folder | path/depth server-computed | `path = parent.path + id + /`, `depth = parent.depth+1`; input ignorado |
| Folder | aciclicidade | `dest.path NOT LIKE self.path+%` + `dest != self` em todo move |
| Folder | sibling único | `(company_id, parent_id, name)` único (trim, 2..120 chars) |
| Folder | depth cap | `0 <= depth <= 20` |
| Document | parent obrigatório | `documents.parent_folder_id NOT NULL` pós-backfill; create/update sem pasta → 422 |
| Document | root nunca dona | documento com `parent = root` → 422 `ROOT_CANNOT_CONTAIN_DOCUMENTS` (root só navegação) |
| Folder | delete guard | filhos/docs → 409; force com docs → 422; nunca cascade docs |

### 7.2 Workflow & State Invariants

- **Move**: `ROOT` nunca movida; destino descendente/self → 422 `CYCLIC_MOVE`; mesmo parent = noop 200 idempotente.
- **Delete**: sem `force` + não-vazia → 409; com `force` + docs vivos na subtree → 422; com `force` + só subpastas vazias → cascade pastas 204.
- **NOT NULL 2-step**: migration aplica nullable → backfill `ensureRoot` → `SET NOT NULL` na mesma migration; SchemaAlignmentTest pinna coluna.
- **Publisher/autor/expira**: NENHUMA coluna nova além de `folders` + `documents.parent_folder_id`; PBT/revisão barra drift.

### 7.3 Generator Constraints (Testing Data)

| Field | Type | Range / Regex / Constraint | PBT Goal |
|-------|------|---------------------------|----------|
| name | string | `trim, 2..120, sem '/' nem controle` | sibling-unique, trim-collapse |
| parentId | uuid/null | `NULL=root só seed; CUSTOM exige parent mesma company` | tenant-mismatch → 404 |
| depth | int | `0..20` | 21 → 422 |
| force | boolean | query `?force=true` só delete | sem force + cheia → 409 |
| size/page | int | `size clamp 100` | 500 → 100 sem 400 |

---

## 8. Functional Requirements & Core Journeys

```mermaid
journey
    title Organizar documentos em pastas
    section Estruturar
    Criar pasta A: 5: TENANT_ADMIN
    Criar A/B: 5: TENANT_ADMIN
    Mover B para C: 4: TENANT_ADMIN
    section Usar
    Criar doc em B (parentFolder): 5: MEMBER
    Navegar breadcrumb: 5: MEMBER
    Tentar doc na root: 2: MEMBER
```

**RF-01** Criar pasta (`name` + `parentId`; `parentId` ausente = filha da root). **RF-02** Renomear/editar pasta (não-root). **RF-03** Mover pasta (anti-ciclo transacional). **RF-04** Deletar pasta (409/force/422, nunca cascade docs). **RF-05** Navegar (filter paginado + tree + children + breadcrumb + docs-in-folder). **RF-06** Documento sempre em pasta não-root (`parent_folder_id` obrigatório; root → 422). **RF-07** Root física auto por tenant (`ensureRoot` + backfill). **RF-08** RBAC `FOLDER_*` em todos endpoints.

**RN-01** Nome `trim`, 2..120, sem `/`, único entre irmãos. **RN-02** `depth ≤ 20`. **RN-03** Root única/imutável. **RN-04** Move anti-ciclo + mesmo tenant + transacional. **RN-05** Delete 409 sem force / 422 com docs / cascade só pastas vazias. **RN-06** `parent_folder_id` NOT NULL 2-step + FK RESTRICT. **RN-07** Root NÃO contém documentos (422). **RN-08** Tenant isolation + 404 uniforme + paginação clamp 100.

**BDD-01** Cria A na root → 201 com `path/depth` computados. **BDD-02** Cria A/B aninhada → 201 depth+1. **BDD-03** Nome duplicado no mesmo pai → 409 `FOLDER_NAME_CONFLICT`. **BDD-04** Rename B → 200 + evento. **BDD-05** Move B para C → 200 + subtree recomputed + breadcrumb ok. **BDD-06** Move A para dentro de A/B (descendente) → 422 `CYCLIC_MOVE`. **BDD-07** Delete vazia → 204. **BDD-08** Delete com filhos/docs sem force → 409. **BDD-09** Delete force com docs vivos → 422. **BDD-10** Cria doc sem parentFolder → 422; na root → 422; em pasta → 201. **BDD-11** Cross-tenant get/move → 404. **BDD-12** Tree/breadcrumb/children consistentes após move.

---

## 9. API Contracts, DTOs & Errors

Base: `/internal/v1/folders`. Auth: `Authorization: Bearer JWT`. Tenant: `CompanyContext` (nunca em DTO/URL). Todos `@HasPermission`. `size>100 → 100`.

| # | Método & Path | Permissão | 2xx | Erros |
|---|---------------|-----------|-----|-------|
| F1 | `POST /internal/v1/folders` | FOLDER_WRITE | 201 FolderResponse | 400 validation, 403, 404 parent, 409 name, 422 depth/root-docs |
| F2 | `GET /internal/v1/folders?name=&page=&size=&sort=` | FOLDER_READ | 200 Page<FolderResponse> | 400, 403 |
| F3 | `GET /internal/v1/folders/tree?depth=&rootId=` | FOLDER_READ | 200 FolderTreeNode[] (cap 2000) | 400, 403, 404 rootId |
| F4 | `GET /internal/v1/folders/{id}` | FOLDER_READ | 200 FolderResponse | 403, 404 |
| F5 | `PUT /internal/v1/folders/{id}` | FOLDER_WRITE | 200 FolderResponse | 400, 403, 404, 409 name, 422 root-immutable |
| F6 | `POST /internal/v1/folders/{id}/move` `{destinationParentId}` | FOLDER_MOVE | 200 FolderResponse (noop 200) | 400, 403, 404 dest, 422 cyclic/root |
| F7 | `DELETE /internal/v1/folders/{id}?force=` | FOLDER_DELETE | 204 | 403, 404, 409 not-empty, 422 has-docs/root |
| F8 | `GET /internal/v1/folders/{id}/children?page=&size=` | FOLDER_READ | 200 Page<FolderResponse> | 403, 404 |
| F9 | `GET /internal/v1/folders/{id}/breadcrumb` | FOLDER_READ | 200 FolderResponse[] root→self | 403, 404 |
| F10 | `GET /internal/v1/folders/{id}/documents?page=&size=` | FOLDER_READ | 200 Page<DocumentSummary> | 403, 404 |

**DTOs**:

```java
// input
record FolderSaveDTO(@NotBlank @Size(min=2,max=120) @Pattern(regexp="^[^/\\p{Cntrl}]+$") String name,
                     UUID parentId /*null=filha da root*/) {}
record FolderUpdateDTO(@NotBlank @Size(min=2,max=120) @Pattern(regexp="^[^/\\p{Cntrl}]+$") String name) {}
record FolderMoveDTO(@NotNull UUID destinationParentId) {}
// output
record FolderResponseDTO(UUID id, UUID parentId, String code, String name, String path, int depth,
                          UUID createdBy, Instant createdAt, Instant updatedAt) {}
record FolderTreeNodeDTO(UUID id, UUID parentId, String name, int depth, List<FolderTreeNodeDTO> children) {}
record DocumentSummaryDTO(UUID id, String title, String status, UUID currentVersionId) {}
// DocForm (documentos): parentFolderId @NotNull
record DocumentSaveDTOV2(... @NotNull UUID parentFolderId ...) {} // sem publisher/autor/expira
```

**Error codes**:

| HTTP | Code | Quando |
|------|------|--------|
| 400 | `VALIDATION_FAILED` | name blank/curto/longo/com `/`, UUID malformado, size inválido |
| 401 | `UNAUTHORIZED` | sem/expirado JWT |
| 403 | `FORBIDDEN` | sem `FOLDER_*` |
| 404 | `FOLDER_NOT_FOUND` | id/parent/dest inexistente OU outro tenant (uniforme) |
| 409 | `FOLDER_NOT_EMPTY` | delete sem force com filhos/docs; create/rename sibling duplicado (`FOLDER_NAME_CONFLICT` alias 409) |
| 422 | `ROOT_CANNOT_CONTAIN_DOCUMENTS` | doc com parent=root |
| 422 | `PARENT_FOLDER_REQUIRED` | doc sem parentFolder |
| 422 | `CYCLIC_MOVE` | dest self/descendente |
| 422 | `ROOT_IMMUTABLE` | rename/move/delete root |
| 422 | `FOLDER_HAS_DOCUMENTS` | delete force com docs vivos |
| 422 | `DEPTH_EXCEEDED` | depth>20 |
| 422 | `TENANT_SUSPENDED` | company bloqueada em escrita |

---

## 10. Frontend Specification — Fonte Única (§10 vinculante UX)

> Este §10 é a **fonte única** do frontend fase 1. PLAN/TASKS/implementação DEVEM espelhar exatamente estes componentes; divergência = gap Verify.

- **FolderTreeView** (`modules/folders/components/FolderTreeView.vue`): tree lazy (expande → `F8 children`; root carrega `F3 tree?depth=2`); estados loading (`Skeleton`) / empty (`folders.empty`) / error; a11y `role=tree/treeitem`, setas navegam, foco visível;seleção sincroniza DocList + breadcrumb.
- **FolderBreadcrumb** (`FolderBreadcrumb.vue`): `F9` root→self; clique navega; overflow `...` em depth>4; `aria-label=breadcrumb`.
- **FolderFormModal** (`FolderFormModal.vue`): create/rename com vee-validate+zod (`name` 2..120 sem `/`); erro 409 mostra `folders.errors.nameConflict`; root sem ação rename (botão oculto).
- **FolderMoveDrawer** (`FolderMoveDrawer.vue`): destinações = tree radio (exclui self+descendentes client-side); confirma → `F6`; erro 422 cyclic mostra `folders.errors.cyclic`; noop mesmo parent fecha com toast info.
- **FolderDeleteModal**: sem force → confirma simples; 409 → modal explica (N filhos/M docs) com ações [Mover docs] [Cancelar]; force checkbox + confirma textual; 422 has-docs bloqueia com guia.
- **DocumentForm parentFolder obrigatório** (`modules/documents`): campo `parentFolder` (TreeSelect, default última pasta visitada, nunca root — root desabilitada com hint `folders.docForm.rootDisabled`); submit sem pasta → validação client + server 422; edição permite mover doc entre pastas (PUT document com novo parentFolderId, mesma validação).
- **Stores/services**: `useFolderStore` (Pinia: `tree, current, breadcrumb, children`) + `FolderService` (axios `/internal/v1/folders`); `parentFolderId` em todo payload doc.
- **Visual Pulse**: mesma linguagem auth-onboarding (split não exigido aqui; cards shadcn-vue, `lucide` `Folder/FolderOpen/ChevronRight/Move/Trash2`, dark mode, contraste AA).
- **i18n `folders.*`** (pt-BR completo + en-US): `folders.title/list/tree/breadcrumb/actions.{create,rename,move,delete}/form.{name,parent,save}/errors.{nameConflict,cyclic,notEmpty,hasDocuments,rootImmutable,depthExceeded}/docForm.{parentFolder,rootDisabled}/empty/confirm`. Zero literal; `t()` + `labelKey`.
- **Rotas**: `/folders` (tree+lista docs da pasta), guard auth; deep-link `/folders/{id}` restaura seleção via `F4+F9`.

---

## 11. Test Strategy

- **Unit** (`document/impl`): FolderServiceImpl ≥80% (happy + 404/409/422/ciclo/root/force + ensureRoot idempotente); Folder domain/VO ≥90%; FolderDomainMapper via instância real, nunca mock; mocks para repos/publisher.
- **Integration** (`*IT` standalone MockMvc, padrão `DocumentControllerIT`): 10 endpoints happy + 400/403/404/409/422 + cross-tenant 404 + root-422 + NOT NULL doc sem pasta + clamp `size=500→100`; `DatabaseCleaner.reset()`; Testcontainers PG; `SchemaAlignmentTest` pinna `folders.*` + `documents.parent_folder_id`.
- **PBT sugerido**: nome generator (trim/slashes), move random sem ciclo, delete force matrix.

---

## 12. Delta Specs

> **Feature ID**: `folder-management`
> **SPEC Source**: `.spec/backend/folder-management/SPEC.md`

### Delta: `.doc/especificacao-sistema.md`
#### MODIFIED
> **Seção alvo**: `§6 SSoT — RF/RN document`
```
Adicionar RF-01..08/RN-01..08/BDD-01..12 folder-management fase 1: tree materialized, root física, parent_folder_id NOT NULL 2-step, root NÃO contém docs (422), 10 endpoints FOLDER_*, erros 409/422. Exclusões: sem publisher/autor/expira.
```
### Delta: `.doc/arquitetura-backend.md`
#### MODIFIED
> **Seção alvo**: `bounded contexts — document`
```
Folder vive dentro do BC `document` fase 1 (api/domain/Folder, impl/entity/FolderEntity, web/internal/FolderControllerV1). Sem módulo Maven novo. Extração futura quando search/workflow exigirem.
```
### Delta: `.agents/rules/db-migration-flyway.md`
#### MODIFIED
> **Seção alvo**: `Ordem das Migrations`
```
Após document 006 + metadata: `V20260910NNN__folders` (create folders + parent_folder_id 2-step + seed root + backfill + SET NOT NULL).
```
### Delta: `AGENTS.md`
#### MODIFIED
> **Seção alvo**: `Repo Layout / Estado atual`
```
`document` estendido com Folder (fase 1, sem publisher/autor/expira). 10 endpoints FOLDER_* + documents.parent_folder_id NOT NULL.
```
### Delta: `.agents/rules/security-standard.md`
#### ADDED
```
Exemplo A01/API5: `@HasPermission FOLDER_READ/WRITE/DELETE/MOVE` nos 10 endpoints folders (inclusive GETs); cross-tenant → 404 uniforme.
```
> **Inserir após**: `Exemplo A01/API5 DOCUMENT_*/TYPE_*`

### Resumo do Impacto

| Documento | ADDED | MODIFIED | REMOVED |
|-----------|-------|----------|---------|
| `.doc/especificacao-sistema.md` | 0 | 1 | 0 |
| `.doc/arquitetura-backend.md` | 0 | 1 | 0 |
| `.agents/rules/db-migration-flyway.md` | 0 | 1 | 0 |
| `AGENTS.md` | 0 | 1 | 0 |
| `.agents/rules/security-standard.md` | 1 | 0 | 0 |
