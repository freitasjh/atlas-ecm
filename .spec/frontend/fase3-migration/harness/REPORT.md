# Harness — Fase 3 Migração Telas (frontend only)

Data: 2026-09-11. Escopo: UserList, GroupList, TypesList, FolderList(docs), DocList, Drive BrowseView.

## O que foi migrado
- 6 views: `BaseSearchFilter` + quick-input avulso + `nav` paginação externa + empty-CTA externo
  → `FilterTags` (search debounced 300ms + tags ativas + remove-tag + clear-all + expandable) +
  `BaseDataTable` (loader bar + skeleton rows + empty rico icon+título+hint+`empty-actions` CTA + paginação interna `pagination`/`pageInfo`/`prev`/`next`).
- FolderList docs `<ul>` → `BaseDataTable` (loader/skeleton/empty rico). Sem paginação (endpoint fixo `0/20`).
- Drive: sem paginação interna (lista client-side do composable, sem páginas servidor).
- 6 modais → genérico `Modal` (Teleport + focus-trap + Escape + backdrop): User/Group/Type/Document/FolderForm + FolderDeleteModal.
- Mantidos: `ConfirmDialog`, drawers (Members/Move/Versions), `MustChangePasswordModal` (blocking, sem close).
- Dashboard: sem MetricCards (`DashboardShell` só empty) → pulado.

## Verificação
- `npm run test:run`: 81 files / 436 passed (baseline 427 + 9 novos).
- `npm run build` (`vue-tsc --noEmit` + vite): 0 erros.
- Zero literal: grep nos 12 arquivos → nenhum texto visível fora de `t()`; nenhuma chave i18n nova (paridade pt-BR/en-US intacta).
- Screenshots: 12 PNG (login/users/groups/types/documents/drive × 1280/375), API mockada via Playwright route interception, JWT fake local. Console: 0 errors. Network: 0 failed.
- Nota: `/folders` → `redirect: /drive` por decisão drive-style-navigation; `FolderListView` coberta por unit test.
- Nota 375px: tabela `min-w-[720px]` com scroll horizontal (padrão pré-existente); conteúdo empty centralizado exige scroll — sem regressão grave.

## Arquivos
Views (6) + specs (6) + modais (6) + modal specs (6). Sem backend, sem commit, sem portas órfãs (:5174 liberada; :5173/:8080 pré-existentes mantidos).
