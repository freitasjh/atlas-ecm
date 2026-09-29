# TASKS — Folder Management Fase 1

> 7 fases · 17 tasks (T0..T16) · 34 micros (FM-BE-01..20 + FM-FE-01..08 + FM-VAL-01..06)
> T0 FM-BE-01 bloqueia T1+. Cadeia crítica: T0→T5→T8→T9→T10/T11→T16. Sem `src`, sem commit.
> BDD base BDD-01..12 (SPEC §8) + borda E01..E06 (§4 PLAN). RN-01..RN-08 (RN-08 = tenant+clamp, contagem corrigida, sem RN-09).

## F0 — Foundations & migration (T0,T1 · FM-BE-01..04)
- [ ] T0 Migration + root seed [FM-BE-01, FM-BE-02]
  - [ ] FM-BE-01 DDL `V20260910NNN__folders`: folders + `uq (company,parent,name)` + `chk_root_parent` + **partial `uq_folders_root (company_id) WHERE code='ROOT'`** + idx path + `documents.parent_folder_id` NULL + backfill ensureRoot + `SET NOT NULL` + FK RESTRICT (T0 bloqueante)
  - [ ] FM-BE-02 Domain `api/`: Folder + FolderService iface + exceptions (`ROOT_IMMUTABLE/CYCLIC/DEPTH/HAS_DOCS/NOT_EMPTY/SUSPENDED`) + events Created/Renamed/Moved/Deleted + mapper; zero infra import
- [ ] T1 Entity + repo + ensureRoot [FM-BE-03, FM-BE-04]
  - [ ] FM-BE-03 FolderEntity + FolderRepository (findByCompany/parent/path LIKE/forUpdate) + DocumentEntity fim `parentFolderId`
  - [ ] FM-BE-04 `ensureRoot` idempotente + SchemaAlignmentTest pin (`folders.*`, `documents.parent_folder_id`, pins plan/created_by) + unit domain ≥90%

## F1 — CRUD core (T2,T3,T4 · FM-BE-05..10)
- [ ] T2 Create F1 [FM-BE-05, FM-BE-06]
  - [ ] FM-BE-05 Service create (trim 2..120 sem `/`, sibling único → 409, parent mesmo tenant senão 404, path/depth computed, depth>20 → 422) + publish Created afterCommit
  - [ ] FM-BE-06 Controller F1 + DTOs Save/Response + IT 201/400/404/409/422 (BDD-01..03)
- [ ] T3 Rename/update F5 + get/filter F2/F4 [FM-BE-07, FM-BE-08]
  - [ ] FM-BE-07 Service rename (root → BDD-E01 422, sibling → 409) + unit
  - [ ] FM-BE-08 Controllers F5/F2/F4 + clamp `size>100→100` + IT 200/400/409/422 (BDD-04)
- [ ] T4 Children/tree/breadcrumb/docs-in-folder F3/F8/F9/F10 [FM-BE-09, FM-BE-10]
  - [ ] FM-BE-09 Queries `LIKE path%` 1-query/nível, tree cap 2000 + `?depth=`, breadcrumb root→self
  - [ ] FM-BE-10 Controllers F3/F8/F9/F10 + IT consistência pós-move (BDD-12)

## F2 — Move anti-ciclo (T5,T6,T7 · FM-BE-11..16)
- [ ] T5 Move F6 core [FM-BE-11, FM-BE-12] — CRÍTICA
  - [ ] FM-BE-11 Service move: mesmo tenant + `dest!=self` + `dest.path NOT LIKE self.path%` senão 422 CYCLIC + FOR UPDATE + recompute subtree `REPLACE+delta` 1 txn + noop mesmo parent → 200 (BDD-E04)
  - [ ] FM-BE-12 Controller F6 + IT move ok (BDD-05) + ciclo (BDD-06) + noop (E04) + root (E02)
- [ ] T6 Depth guard [FM-BE-13, FM-BE-14]
  - [ ] FM-BE-13 depth>20 em create/move-subtree → 422 DEPTH_EXCEEDED (BDD-E05, depth21)
  - [ ] FM-BE-14 IT depth21 create + move profundo
- [ ] T7 Tenant-suspended escrita [FM-BE-15, FM-BE-16]
  - [ ] FM-BE-15 guard SUSPENDED em create/rename/move/delete → 422 TENANT_SUSPENDED, leitura ok
  - [ ] FM-BE-16 IT BDD-E06 (4 escritas 422 + 2 leituras 200)

## F3 — Delete + documents.parent (T8,T9 · FM-BE-17..20)
- [ ] T8 Delete F7 [FM-BE-17, FM-BE-18] — CRÍTICA
  - [ ] FM-BE-17 Service delete: root → 422 (E03, mesmo force); sem force + filhos/docs → 409; force + docs vivos subtree → 422 HAS_DOCS; force + só subpastas vazias → cascade pastas 204, nunca docs
  - [ ] FM-BE-18 Controller F7 + IT 204/409/422 (BDD-07..09 + E03)
- [ ] T9 Document parentFolder obrigatório + mover [FM-BE-19, FM-BE-20] — CRÍTICA
  - [ ] FM-BE-19 Doc create/update: `parentFolderId NOT NULL` senão 422 REQUIRED; parent=root → 422 ROOT_CANNOT_CONTAIN; **edição permite mover doc (novo parentFolderId, mesma validação)**; cross-tenant 404
  - [ ] FM-BE-20 IT doc sem pasta 422 + na root 422 + em pasta 201 + mover ok + mover p/ root 422 (BDD-10)

## F4 — RBAC + tenant/error matrix (T10,T11 · FM-VAL-01..04)
- [ ] T10 RBAC 4 permissões [FM-VAL-01, FM-VAL-02]
  - [ ] FM-VAL-01 `@HasPermission FOLDER_READ/WRITE/MOVE/DELETE` nos 10 (F1..F10) + IT 403 por endpoint sem grant
  - [ ] FM-VAL-02 IT 401 sem JWT + error codes table (§9 SPEC) checada
- [ ] T11 Tenant isolation + paginação [FM-VAL-03, FM-VAL-04]
  - [ ] FM-VAL-03 cross-tenant get/move/delete → 404 uniforme (BDD-11) + CompanyContext sem companyId em DTO/URL
  - [ ] FM-VAL-04 clamp `size=500→100` sem 400 em F2/F8/F10 + unit paginação

## F5 — Frontend §10 espelho (T12,T13,T14,T15 · FM-FE-01..08)
- [ ] T12 Tree + breadcrumb [FM-FE-01, FM-FE-02]
  - [ ] FM-FE-01 FolderTreeView lazy (F3 depth=2 + F8 expande) + Skeleton/empty/error + `role=tree` + store `useFolderStore` + service axios
  - [ ] FM-FE-02 FolderBreadcrumb F9 + overflow `...` depth>4 + deep-link `/folders/{id}` (F4+F9)
- [ ] T13 Form + move [FM-FE-03, FM-FE-04]
  - [ ] FM-FE-03 FolderFormModal vee+zod + 409 `nameConflict` + root sem rename
  - [ ] FM-FE-04 FolderMoveDrawer exclui self+descendentes + F6 + 422 cyclic + noop toast info
- [ ] T14 Delete modal [FM-FE-05, FM-FE-06]
  - [ ] FM-FE-05 FolderDeleteModal simples + 409 explica N filhos/M docs + ações [Mover docs][Cancelar]
  - [ ] FM-FE-06 force checkbox + confirma textual + 422 has-docs guia
- [ ] T15 DocForm parentFolder + i18n [FM-FE-07, FM-FE-08]
  - [ ] FM-FE-07 DocumentForm `parentFolder` TreeSelect default última visita, root desabilitada + hint + **suporte mover na edição** + client+server 422
  - [ ] FM-FE-08 i18n `folders.*` pt-BR+en-US zero literal + Pulse/lucide/dark-AA + rotas `/folders` guard auth

## F6 — Verify + harness (T16 · FM-VAL-05..06)
- [ ] T16 Harness + deltas [FM-VAL-05, FM-VAL-06]
  - [ ] FM-VAL-05 suite `mvn test` + `*IT` + SchemaAlignment + FE `test:run+build` + E2E wipe 12-passos + Network/Console zero + processos free
  - [ ] FM-VAL-06 verify-gate 3D + traceability ≥80% + deltas SPEC §12 + brain_store + workflow-state

## Counts
Fases 7 · Tasks 17 (T0..T16) · Micros 34 (BE 20 + FE 8 + VAL 6) · BDD base 12 + borda 6 = 18.
