# Change Proposal: Folder Management Fase 1

> **ID**: `folder-management`
> **Status**: `Under Review`
> **Author**: architect (Principal Engineer)
> **Date**: 2026-09-10
> **Source**: Fase 0 — Architect (BC document, tree materialized, root física, move anti-ciclo, 10 endpoints FOLDER_*, NOT NULL 2-step) + Product (RF-01..08, RN-01..08, BDD-01..12, root NÃO contém docs 422, Must fase 1) + UX (TreeView/breadcrumb/FormModal/MoveDrawer/delete409/DocForm parentFolder obrigatório, Pulse, i18n folders.*)

---

## 1. Problem Statement

- **Contexto**: Atlas ECM tem `document` 006 (`documents/versions/contents`, sem pasta) + `metadata` 005 + `groups`. Documentos vivem soltos por tenant, sem hierarquia navegável. ECM sem pastas não escala: usuário não organiza, não navega, não delega permissão futura por subtree.
- **Impacto atual**: sem tree, DocList vira flat list infinita; sem `parent_folder_id`, impossível enforcing "documento sempre em pasta"; search/workflow/ACL futuros sem âncora hierárquica. Downstream bloqueado.
- **Evidência**: Architect blueprint Fase 0 (folder dentro BC `document`, tree 1-N `parent_id`, path materialized + depth MVP, seed root física por tenant, move anti-ciclo via `path LIKE`, delete 409/force, RBAC `FOLDER_*`, ADR-007); Product Fase 0 (RF-01..08, RN-01..08, BDD-01..12, Must fase 1, root container nunca dono 422); UX parecer vinculante (TreeView + breadcrumb + FormModal + MoveDrawer + delete 409 + DocForm `parentFolder` obrigatório, Pulse, i18n `folders.*`).

---

## 2. Proposed Solution

**Resumo**: Criar `Folder` dentro do BC `document` (sem novo módulo Maven) com tree materialized (`parent_id` + `path` + `depth`), root física por tenant, move anti-ciclo transacional, delete 409/force guardado, `documents.parent_folder_id` NOT NULL em 2 steps, 10 endpoints RBAC `FOLDER_*`, UI espelho UX.

**Abordagem**:
- Sem novo BC/módulo: `api/domain/Folder`, `impl/entity/FolderEntity`, `web/internal/FolderControllerV1` dentro de `document/{api,impl,dbupdate,web/internal}` (ADR-007). Zero `impl→impl`, reutiliza `CompanyContext` + tenant guard + `GlobalExceptionHandler`.
- Modelo: `folders(id, company_id FK, parent_id FK NULL=root, name, path TEXT, depth INT, created_by/at, updated_at)` + `documents.parent_folder_id FK NULL→NOT NULL` em 2 steps (add nullable + backfill root + `SET NOT NULL`). Root lógica por tenant: 1 linha `parent_id NULL, code ROOT` por `company_id`, criada via migration backfill + service `ensureRoot` idempotente.
- Path materialized MVP (`path=/<rootId>/<id>/...`, `depth`): leitura tree/breadcrumb/children em 1 query `LIKE`; closure table adiada fase 2 (move raro em ECM MVP).
- Move: valida mesmo tenant + destino não descendente (`dest.path NOT LIKE concat(self.path,'%')`) + não self + mesma transação + recompute `path/depth` da subtree (1 UPDATE por descendente ou `replace()` batch).
- Delete: com docs vivos ou filhos → 409 `FOLDER_NOT_EMPTY` sem `?force=true`; com `force=true` → bloqueia se docs vivos (exige mover/arquivar primeiro, 422 `FOLDER_HAS_DOCUMENTS`) ou cascade só em subpastas vazias recursivas. Nunca cascade físico em `documents`.
- RBAC: 10 endpoints com `@HasPermission FOLDER_READ/WRITE/DELETE/MOVE` separados de `DOCUMENT_*`; STRIDE leve em SPEC §4.
- Eventos `FolderCreated/Renamed/Moved/Deleted` tipados como domain events com payload + idempotencyKey, publisher noop/log V1, broker RabbitMQ fase 2.
- Frontend espelho SPEC §10 (fonte única, vinculante UX): FolderTreeView, breadcrumb, FolderFormModal, MoveDrawer, delete 409 modal, DocForm `parentFolder` obrigatório, Pulse, i18n `folders.*`, a11y AA.

- **Alternativas descartadas e por quê**:
  - Novo BC `folder/` (4 submódulos + eventos): overhead Maven/broker para ganho zero fase 1; extração futura quando search/workflow precisarem.
  - Closure table já: over-engineering; `path LIKE` cobre tree MVP com índice GIN/btree; move raro.
  - Root virtual (sem linha): quebra FK NOT NULL + auditoria + breadcrumb; seed física mais simples e query uniforme.
  - N-N folder-document / multi-parent: viola "documento tem 1 pasta"; fase 1 1-N estrito.
  - Cascade físico em documents no delete force: destrói auditoria; bloqueado por invariante.

---

## 3. Scope

### In Scope
- [ ] Backend `document` estendido (sem novo módulo): `api` (Folder domain, FolderService, FolderRepository port/interface, exceptions, converters), `impl` (FolderEntity + FolderRepository + FolderServiceImpl + ensureRoot), `dbupdate` (1 Flyway `V20260910NNN__folders` + 2-step parent_folder_id), `web/internal` (FolderControllerV1 10 endpoints + DTOs + mappers + `*IT` standalone MockMvc)
- [ ] RF Must 01..08 (ver SPEC §8): CRUD pasta, move, delete 409/force, tree/children/breadcrumb, docs só via parentFolder, root auto, RBAC FOLDER_*
- [ ] RN-01..08 enforcement + error codes 400/403/404/409/422 (inclui 422 root-com-docs + 409 not-empty)
- [ ] `documents.parent_folder_id` NOT NULL 2-step (nullable + backfill ensureRoot + SET NOT NULL + FK RESTRICT)
- [ ] Frontend §10 (fonte única): FolderTreeView, breadcrumb, FormModal, MoveDrawer, delete409, DocForm parentFolder obrigatório, i18n `folders.*`, Pulse
- [ ] SchemaAlignmentTest gate + paginação cap 100 clamp + tenant 404 uniforme
- [ ] Delta Specs (SSoT): impacto em `.doc/`/regras

### Out of Scope (Won't fase 1 → fase 2+)
- publisher/autor/expira em Folder ou Document (fase separada explícita, sem coluna)
- Closure table, versionamento de pasta, N-N folder-document, multi-parent/link
- Solr busca hierárquica facetada / OCR por subtree (ports futuros, eventos já tipados)
- ACL granular por pasta / herança com break-inheritance (access-control futuro consome tree)
- Quota por pasta, retention/legal-hold, drag-drop bulk move multi-seleção além de 1 move transacional
- Departments hierarchy (organization), e-signature

---

## 4. Architecture Impact

| Aspecto | Impacto | ADR Necessário? |
|---------|---------|-----------------|
| Backend (módulos afetados) | ESTENDE `document/{api,impl,dbupdate,web/internal}` (Folder*); `bootstrap` sem módulo novo, +1 flyway location já coberta `document` | Sim (FLD-001..006, herda ADR-007) |
| Frontend (componentes/stores) | NOVOS `modules/folders`: FolderTreeView, FolderBreadcrumb, FolderFormModal, FolderMoveDrawer, folder store Pinia + service axios; MODIFICA `modules/documents` DocForm (parentFolder obrigatório) | Sim (FLD-007 §10) |
| Banco de dados (migrations) | 1 migration `V20260910NNN__folders` (create folders + add parent_folder_id nullable + seed root por tenant + backfill + SET NOT NULL + índices); CHECKs + UNIQUE sibling + FKs | Sim (FLD-002/003) |
| Multi-tenancy | row-level `company_id` em `folders`; CompanyContext; cross-tenant 404; path nunca cruza tenant | Não (padrão herdado) |
| Segurança / RBAC | 4 permissões novas `FOLDER_READ/WRITE/DELETE/MOVE`; `@HasPermission` nos 10 | Sim (SPEC §3) |
| Eventos (async) | 4 domain events tipados, publisher noop V1, broker fase 2 | Sim (FLD-006) |

---

## 5. Delta Preview

| Documento Alvo | Tipo de Mudança | Seção Afetada |
|----------------|-----------------|---------------|
| `.doc/especificacao-sistema.md` | MODIFIED | §6 SSoT — adicionar folder RF/RN + regra root/documento |
| `.doc/arquitetura-backend.md` | MODIFIED | bounded contexts — folder dentro `document` (não novo BC) |
| `.agents/rules/db-migration-flyway.md` | MODIFIED | Ordem das Migrations — folders após document 006 |
| `AGENTS.md` | MODIFIED | Repo Layout / Estado atual — folder em document |
| `.agents/rules/security-standard.md` | ADDED | Exemplo A01/API5 FOLDER_* |

---

## 6. Risk Assessment

| Risco | Probabilidade | Impacto | Mitigação |
|-------|---------------|---------|-----------|
| Ciclo no move (pasta vira descendente de si) | Média | Alto | guard `dest.path NOT LIKE self.path+%` + self-check + IT ciclo → 422; transação única |
| Path/depth drift após move concorrente | Média | Médio | `SELECT FOR UPDATE` na subtree ou retry otimista; recompute em 1 transação; IT concorrência unit |
| Backfill NOT NULL trava tabela grande | Baixa | Médio | 2-step (nullable + backfill batched por company + SET NOT NULL); `IF NOT EXISTS`; SchemaAlignmentTest |
| Delete force apaga docs por engano | Baixa | Alto | force nunca cascade docs (422 se docs vivos); só subpastas vazias; IT 409/422 |
| Scope creep (publisher/autor/expira) | Média | Médio | Won't explícito + review barra coluna nova fora folders/documents.parent_folder_id |
| Tree profunda degrada LIKE | Baixa | Baixo | `depth` cap 20 (422 DEPTH_EXCEEDED) + índice `(company_id, path)`; closure fase 2 se provar lento |

---

## 7. Success Criteria

- [ ] TENANT_ADMIN cria root auto → cria A → cria A/B → move B para C → breadcrumb reflete → deleta vazia 204, com conteúdo 409, force com docs 422 (fluxo BDD-01..12 verde)
- [ ] 10 endpoints 2xx happy + 400/401/403/404/409/422 mapeados; cross-tenant 404; root com docs 422; `size=500` clampa 100 sem 400
- [ ] `mvn test` unit (service ≥80%, domain ≥90%) + `*IT` 10 endpoints + `SchemaAlignmentTest` verdes; zero import infra em `api/`; zero coluna publisher/autor/expira
- [ ] Frontend: TreeView expande/lazy, breadcrumb navega, FormModal valida, MoveDrawer move com anti-ciclo client, delete 409 modal, DocForm exige parentFolder, i18n PT-BR sem literal, console/network zero erro
- [ ] Gates: proposal-gate 11/11 + spec-gate 10/10 antes de PLAN

---

## 8. Completion Metadata

- **Archived on**: —
- **Duration**: —
- **Archive path**: —
- **Files changed**: —
