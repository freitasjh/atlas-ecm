# UX-PARECER — `acl-member-root-personal` (Fase 1 · Análise)

**Autor:** ux-designer (FONTE DA VERDADE visual/UX) · **Data:** 2026-10-14
**Escopo:** A1 (raiz legível + criável por membros) + B1 ("Meus Documentos" exclusiva).
**Estatuto:** VINCULANTE para o `developer-engineer`. `[opcional]` = recomendação.
> Nota de persistência: consolidado pelo orchestrator a partir do parecer do `ux-designer` (que não tem tool de escrita). Conteúdo integral na sessão 2026-10-14.

## 0. Achados que mudam o enunciado
- **0.1** O frontend EXISTE (Vue 3 + shadcn-vue). O botão "Nova pasta" já existe (`BrowseView.vue:203`, empty state `:406`), `parentId=null` = raiz (`:414`). Falta **permissão** (A1) + **nomear o contexto**.
- **0.2** **Não existe árvore/sidebar de pastas no Drive** — é listagem plana (`BrowseView` → `BaseDataTable`). `FolderTreeView`/`FolderListView` são órfãos (`router/index.ts:95-100` redireciona `/folders`→`/drive`). ⇒ "Meus Documentos" = **seção fixada na home**, não sidebar.
- **0.3** `resolveRowCanManage(row)` **default = `true`** quando o payload não traz `canManage` (`BrowseView.vue:171`) → "Permissões" apareceria indevidamente. A UI precisa de sinal **explícito** de "pessoal".
- **0.5** 403/404 de permissão já é anti-oráculo unificado (`driveErrors.ts:149` → `browse.errors.noAccess`; recovery `orient` `errorRecovery.ts:40`). Reusar — **não** criar distinção nova.

## 1. Padrões preservados (não redecidir)
Um CTA primário por tela; anti-oráculo (403=404); recuperação por **código** (`retry/orient/escalate`); DEC-A11Y-05 (um destino de anúncio por tela); tokens Pulse (`text-pulse` = âmbar de **ação**; Badge `custom` = neutro); ícones só `lucide-vue-next`.

## 2. A1 — "Criar pasta na raiz"
- **REQ-A-01** O ponto de entrada é o MESMO botão "Nova pasta" (toolbar `:203` + empty `:406`), visível na home (`currentId===null`, breadcrumb "Raiz"). **Não** criar FAB/sidebar novo.
- **REQ-A-02** A home **é** a raiz. Adicionar cabeçalho de seção `drive.sections.company` = "Área da empresa" (`h2`, `text-display-lg` + `.pulse-accent-bar`).
- **REQ-A-03** Rótulo do CTA na raiz usa chave `drive.actions.createRootFolder` (valor `'Nova pasta'`); rótulo não muda entre raiz/subpasta.
- **REQ-A-04** "Enviar arquivo" continua **desabilitado na raiz** (`drive.uploadNeedsFolder`) — raiz não contém documentos (assimetria intencional, legível).
- **REQ-A-05** **Sem** diálogo de confirmação para criar pasta (não-destrutivo) — `FolderFormModal` já é o padrão.
- **REQ-A-06** Após criar: pasta aparece imediatamente sob "Área da empresa"; mantém `onFolderSaved`→reload+toast.
- **REQ-A-07** Criador fica **MANAGE da pasta criada** → item "Permissões" passa a renderizar nela. **Backend é a fonte de `canManage`** (nunca o default `true`).
  - **Interface obrigatória:** DTO de pasta em listagem/tree **DEVE** trazer `canManage: boolean` explícito.
- **REQ-A-08 `[opcional]`** Badge `drive.badges.owner` ("Sua pasta") na linha quando o usuário é dono e não admin.
- **REQ-A-09** Separar copy de pasta do de upload: `drive.folderCreated` / `drive.folderRenamed` / `drive.createError` (hoje reusa `drive.uploaded`, `useDriveActions.ts:174`).

## 3. B1 — "Meus Documentos"
- **REQ-B-01** Aparece como **seção fixada (pinned)** no topo da home, acima de "Área da empresa", **fora** da listagem comum. **Não** criar sidebar.
- **REQ-B-02** Card-destino: ícone **`FolderLock` NEUTRO** (zinc, não âmbar); título `drive.personal.title` = "Meus Documentos" (`text-display-lg`); subtítulo `drive.personal.subtitle`; badge `drive.personal.badge` = "Pessoal" (`variant="custom"`); `aria-label` `drive.personal.open`; `min-h-44px`. Cabeçalho de seção `drive.sections.personal` = "Sua área".
- **REQ-B-03** Pasta pessoal **NÃO** renderizada como linha comum (evita confusão). Default: **pinned-only**.
- **REQ-B-04** Usa **`displayName`** da API. **Interface obrigatória:** DTO de pasta expõe `displayName: string`; UI usa `displayName ?? name`.
- **REQ-B-05** Ao entrar: **banner de contexto** persistente (ícone `FolderLock`, `drive.personal.bannerTitle`/`bannerBody`), `role="note"`, borda neutra (sem âmbar). Breadcrumb "Raiz" permanece como saída.
- **REQ-B-06** Na área pessoal (pasta + subtree), a ação **"Permissões" NÃO existe**: menu da pasta pessoal = só "Abrir"; subpastas = "Abrir/Renomear/Excluir" (sem "Permissões"). Gate pelo flag **`personal`** do payload (não `canManage`).
  - **Interface obrigatória:** DTO de pasta expõe **`personal: boolean`** (de `owner_company_user_id IS NOT NULL`; alternativa `shareable` invertido). Condição do menu vira `acl.canManage && !row.personal`.
- **REQ-B-07** Se `AclPanel` abrir em nó pessoal (deep-link): **estado bloqueado** — header `FolderLock`+`acl.panel.personalTitle`; banner `acl.panel.personalBlocked`/`...Hint` (`role="note"`); **nenhum** controle de escrita; sem `GrantFormModal`; tabela pode listar o grant do dono read-only (Badge MANAGE).
- **REQ-B-08** Backstop 403: `acl.errors.personalNotShareable` no banner de erro do painel (`data-testid="acl-error"`, `role="note"`) + recovery **`orient`** + botão "Voltar ao Drive".
- **REQ-B-09** Busca global/filtro não expõem pasta pessoal de terceiros (backend 404 anti-oráculo; sem regra nova).
- **REQ-B-10** Empty state próprio: `drive.personal.emptyTitle`/`emptyHint` (CTA "Nova pasta" habilitado).

## 4. Fluxos
1. **Membro novo abre Drive** → seção pessoal (card) + "Área da empresa" + lista 1º nível (sem 404).
2. **Criar pasta na raiz** → modal → POST `parentId=null` → 201 → toast `drive.folderCreated` → aparece sob "Área da empresa" → linha passa a ter "Permissões".
3. **Compartilhar na área pessoal** → ação oculta; se aberto → painel bloqueado; se server recusa → `acl.errors.personalNotShareable` + "Voltar ao Drive".
4. **Guardar arquivo na área pessoal** → `Enviar arquivo` habilitado (dono).

## 5. Estados
- Seção fixada: loading (skeleton), sucesso (card), ausente (não mostrar card — provisão não é lazy; gate server-side é a fonte), erro (já coberto por `listError`, não duplicar).
- 403/404: `browse.errors.noAccess` (orient); criar sem WRITE → `noAccess`(404)/`drive.createError`; conceder em pessoal → `acl.errors.personalNotShareable` (orient).
- `AclPanel` pessoal: sem `acl-add`, sem colunas de ação, toggle herança `disabled`+`aria-disabled`, sem `GrantFormModal`, foco inicial `#acl-panel-title`.

## 6. Acessibilidade (DEC-A11Y-05)
Card = link acessível + `aria-label`; Badge "Pessoal" com texto (não só cor); banners `role="note"`; **um** live region por tela (não criar 2º `alert`); alvos ≥44px; `focus-visible:outline-pulse`; hierarquia h1(sr-only)→h2.

## 7. Responsivo
- **375×800**: seção pessoal acima do toolbar, largura total, card empilha; alvos ≥44px; sem overflow-x.
- **1280×800**: card fixado; "Área da empresa" abaixo; gap 16px; contraste ≥4.5:1.
- **Risco nomeado:** **UX-B83-P1-01** (coluna "Ações" fora de tela a 375) pode tornar o menu inalcançável no mobile — a descoberta de "Meus Documentos" (card) funciona; a prova negativa do menu exige medição via deep-link/`AclPanel`.

## 8. i18n — ~20 chaves novas (pt-BR + en-US obrigatórios)
`drive.sections.company` "Área da empresa" · `drive.sections.personal` "Sua área" · `drive.actions.createRootFolder` "Nova pasta" · `drive.folderCreated` "Pasta criada com sucesso." · `drive.folderRenamed` "Pasta renomeada com sucesso." · `drive.createError` "Não foi possível criar a pasta." · `drive.personal.title` "Meus Documentos" · `drive.personal.subtitle` "Sua área privada. Só você vê o que está aqui." · `drive.personal.badge` "Pessoal" · `drive.personal.open` "Abrir Meus Documentos" · `drive.personal.bannerTitle` "Meus Documentos" · `drive.personal.bannerBody` "Este espaço é só seu. Nada aqui pode ser compartilhado com outras pessoas, grupos ou com toda a empresa." · `drive.personal.shareBlocked` · `drive.personal.emptyTitle` "Sua área está vazia" · `drive.personal.emptyHint` · `drive.badges.owner`[opcional] "Sua pasta" · `acl.panel.personalTitle` "Meus Documentos" · `acl.panel.personalBlocked` "Meus Documentos é uma área pessoal. Não é possível conceder permissões aqui." · `acl.panel.personalBlockedHint` "Somente você acessa esta pasta." · `acl.errors.personalNotShareable` "Meus Documentos não pode ser compartilhada. Permissões não podem ser concedidas a outras pessoas, grupos ou para toda a empresa." · `folders.errors.PERSONAL_FOLDER_NOT_SHAREABLE` · `folders.errors.PERSONAL_FOLDER_IMMUTABLE` · `folders.errors.PERSONAL_FOLDER_MOVE_FORBIDDEN`.

## 9. Pulse + desvios
Zero token/componente novo. Desvios: D1 `FolderLock` neutro (âmbar é ação); D2 seção fixada (não sidebar); D3 `.pulse-accent-bar` sob header de seção com CTA; D4 Badge "Pessoal" `custom`.

## 10. Riscos de UX
R1 área comum poluível (mostrar **criador** nas pastas; `[opcional]` badge owner) · **R2 confundir pessoal×comum (🔴)** · R3 achar que pessoal é compartilhável (🟠) · **R4 "Permissões" indevido por default `canManage=true` (🔴)** · R5 pasta pessoal sem `displayName`/`personal` no DTO (🟠) · R6 UX-B83-P1-01 no mobile · R7 vazio ambíguo se sem baseline · R8 exposição B (não é problema de tela).

## 11. Checklist vinculante p/ o developer-engineer
1. `canManage` explícito no DTO; default do front vira `false` quando vier `false`. 2. `personal: boolean` no DTO. 3. `displayName: string`; UI usa `displayName ?? name`. 4. Seção fixada "Meus Documentos" (pinned-only) `FolderLock` neutro + badge. 5. Excluir pasta pessoal da listagem comum. 6. Menu de linha: pessoal = só "Abrir"; subtree = sem "Permissões". 7. `AclPanel` bloqueado quando `personal`; não montar `GrantFormModal`. 8. `acl.errors.personalNotShareable` + `orient` em `errorRecovery.ts` + "Voltar ao Drive". 9. i18n §8 (paridade en-US). 10. Copy de criação separada de upload. 11. Banners `role="note"`; alvos ≥44px. 12. Header de seção + `drive.actions.createRootFolder` na raiz.

## 12. Premissas a verificar
Subtree inteiro não-compartilhável (não só a raiz da pasta pessoal); nomes dos códigos server-side (`PERSONAL_FOLDER_*`) alinhados na SPEC-022; `browse.errors.noAccess` continua a resposta 403/404; sem mudança estrutural em `BaseDataTable` (UX-B83-P1-01 fora).
