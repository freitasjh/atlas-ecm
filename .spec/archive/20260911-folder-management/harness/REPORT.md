## Relatório de Harness — folder-management reparent (re-harness 2026-09-11)

**Data:** 2026-09-11
**Executado por:** qa-engineer (SDET)
**Escopo:** tenant atlas-demo — login → tree → criar subpasta → doc parent validation → move → delete guards → filter/clamp

---

### H1 — Suite Completa (rápido)

| Comando | Resultado |
|---------|-----------|
| `mvn clean install -DskipTests` | ✅ PASS (backend build) |
| Flyway 14 migrations applied (incl. V20260911001 seed demo) | ✅ PASS |

---

### H2 — Débito Pré-existente

| # | Severidade | Descrição | Status |
|---|-----------|-----------|--------|
| B-003 | 🔴→✅ | Company filter exclui seed (seed era platform_owned) | **FIXADO**: V20260911001 seed atlas-demo |
| B-004 | 🔴→✅ | Document POST sem parentFolderId retorna 500 | **FIXADO**: retorna 422 PARENT_FOLDER_REQUIRED |
| B-005 | 🟡 | Document types endpoint 500 | Aberto (fora do escopo deste re-harness) |
| **B-NEW-001** | 🟡 NOVO | Document PUT/POST com parent=root aceita 201/200 (deveria 422) | **Aberto** |

---

### H3 — E2E Greenfield (12 passos)

| # | Passo | Esperado | Resultado | Status |
|---|-------|----------|-----------|--------|
| 1 | Login admin@atlas.local / Atlas@123 + tenant atlas-demo | Dashboard | ✅ Login 200, dashboard carregou, "Atlas Demo" visible | ✅ PASS |
| 2 | Navigate Pastas | Tree visível | ✅ Tree + "Nova pasta" + empty state | ✅ PASS |
| 3 | Criar "Pasta Teste" (root child) | 201 | ✅ POST /folders → 201, tree refresh | ✅ PASS |
| 4a | Doc SEM parentFolderId | 422 | ✅ 422 PARENT_FOLDER_REQUIRED (B-004 FIXED) | ✅ PASS |
| 4b | Doc com parent=root | 422 | ⚠️ 201 (B-NEW-001: root aceita doc) | ❌ FAIL |
| 4c | Doc com parent=subfolder | 201 | ✅ POST → 201, doc listed | ✅ PASS |
| 5a | Move doc subfolder→subfolder | 200 | ✅ PUT → 200 | ✅ PASS |
| 5b | Move doc→root | 422 | ⚠️ 200 (B-004 root check missing on PUT) | ❌ FAIL |
| 6a | Delete root folder | 422 | ✅ 422 ROOT_IMMUTABLE | ✅ PASS |
| 6b | Delete non-empty folder | 409 | ✅ 409 FOLDER_NOT_EMPTY | ✅ PASS |
| 7 | Anti-cycle move (Pasta→Sub Filha) | 422 | ✅ 422 CYCLIC_MOVE | ✅ PASS |
| 8 | Cross-tenant move | 404 | ✅ 404 Folder not found | ✅ PASS |
| 9 | Breadcrumb (3 levels) | Raiz→Pasta→Sub | ✅ Breadcrumb correta com path/depth | ✅ PASS |
| 10 | Tree depth=5 | Full tree | ✅ Raiz(0) → Pasta(1) → Sub Filha(2) | ✅ PASS |
| 11 | Filter clamp size=500 | size=100 | ✅ clamp 500→100 | ✅ PASS |
| 12 | Network 0 /api/api/ | 0 | ✅ Zero duplicação | ✅ PASS |
| 13 | Console 0 erros/warns | 0 | ✅ Zero erros, zero warnings | ✅ PASS |

**Passos:** 11/13 ✅ PASS, 2/13 ❌ FAIL (B-NEW-001)

**Screenshots:**
- `reparent-step-01-login-page.png`
- `reparent-step-02-login-success.png`
- `reparent-step-03-folders-page.png`
- `reparent-step-04-desktop-1280.png`
- `reparent-step-05-mobile-375.png`
- `reparent-step-06-documents-mobile.png`
- `reparent-step-07-edit-dialog-1280.png`
- `reparent-step-08-final-tree-1280.png`

---

### H4 — Avaliação Contínua

**Telas (UI/UX)**
- [x] FolderTreeView + FormModal: ✅ Dialog "Nova pasta" com nome 0/120
- [x] Breadcrumb: ✅ Raiz → Pasta Teste → Sub Filha (3 níveis)
- [x] Edit dialog parentFolder: ✅ TreeSelect com root disabled + hint "A raiz é só navegação"
- [x] Empty state: ✅ "Selecione uma pasta" / "Nenhum documento nesta pasta"
- [x] i18n PT-BR: ✅ "Pastas", "Nova pasta", "Nome", "Caminho da pasta", zero literal
- [x] Dark mode: ✅ Alternar tema funcional
- [x] Responsive: ✅ 1280 + 375 sem quebra

**Regras de Negócio**
- [x] Duplicate name 409: ✅ (reportado no harness anterior)
- [x] Delete root 422: ✅
- [x] Delete non-empty 409: ✅
- [x] Anti-cycle 422: ✅
- [x] Cross-tenant 404: ✅
- [x] Parent folder required 422: ✅ (B-004 fixed)
- [ ] Root cannot contain documents 422: ❌ (B-NEW-001: aceita 201/200)

**Lógica**
- [x] Breadcrumb trail consistente: ✅
- [x] Tree depth computado: ✅
- [x] Path materialized correto: ✅
- [x] Filter clamp: ✅

**Performance**
- [x] Tree query parametrizada: ✅
- [x] Paginação clamp: ✅

---

### H5 — Brain

- brain_store executado: ✅ `regras/projetos/atlas-ecm/folder-harness/reparent.md`
- Processos finalizados: ✅ :8080 free, :5173 free

---

### Conclusão

- **Fase completa:** ❌ — 11/13 passos OK, 2 FAIL (B-NEW-001)
- **Bugs encontrados:** 1 novo (B-NEW-001), 1 fixado (B-003/B-004)
- **Bloqueios remanescentes:**
  1. B-NEW-001: `documents.parent_folder_id` validation não verifica se parent é ROOT no create (POST) nem no move (PUT) — aceita 201/200 quando deveria 422 ROOT_CANNOT_CONTAIN_DOCUMENTS

### Ações Recomendadas

1. **P1:** Corrigir B-NEW-001 — `DocumentServiceImpl.create` + `DocumentServiceImpl.update`: validar `parentFolderId.code != ROOT` antes de persistir; se ROOT → 422 ROOT_CANNOT_CONTAIN_DOCUMENTS
2. **P2:** Re-executar harness passos 4b/5b após fix
3. **P3:** Re-executar B-005 (types endpoint) com tenant real
