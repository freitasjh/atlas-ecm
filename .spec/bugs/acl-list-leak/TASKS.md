# BUG — ACL list leak: pastas/documentos sem grant aparecem na lista (B1 análise, sem fix)

> Fase B1 (análise harness-first). Nenhum código alterado. Fix fica para B2 após aprovação.

## Bug

Usuário membro (via grupo ou direto) sem grant no nó visualiza pastas/documentos na lista
(`/drive`: tree root, children, documents-in-folder, filter global) como se tivesse acesso.
Esperado: nós sem `READ` efetivo não aparecem na lista.

## Harness (2026-09-18)

- Backend: UP (`POST /internal/auth/login` 200, `GET /internal/folders/tree?depth=1` 200).
- Frontend: UP (`:5173` 200, login + `/drive` navegáveis).
- Console: 1 issue (`form field id/name`, a11y login, sem relação). Zero ERROR/WARN.
- Network XHR em `/drive` (admin Atlas Demo): `/api/internal/users/me` 200,
  `/api/internal/types/filter` 200, `/api/internal/folders/tree?depth=1` 200.
- Payload `tree`: `[{"id":"dd74e698-...","name":"Raiz",...}]` — **zero campo de permissão**
  (`effectivePermission`/`grants` ausentes; `FolderTreeNode` nem tem o campo). Frontend renderiza cego.
- Screenshots: `.spec/bugs/acl-list-leak/harness/drive-admin.png`.
- **Reproduzido como restrito na tela: NÃO** — bloqueado por fixture, não por código:
  `atlas-demo` tem só 1 membro (`admin@atlas-demo.local`); membros de `empresa-teste`
  (`uauario01@atlas.com.br`, `joaohf2@gmail.com`) recusam a senha padrão (`401`),
  senha real desconhecida. Prova do leak é código + API (abaixo) — com enforcement OFF
  o payload é independente do subject, logo o restrito recebe o mesmo não-filtrado.

## Causa raiz

1. **Enforcement desligado em dev/runtime (vetor principal).**
   `bootstrap/src/main/resources/application.properties:27`
   `atlas.acl.enforcement.enabled=${ATLAS_ACL_ENFORCEMENT_ENABLED:false}` e o backend em
   execução não tem a env (`/proc/772834/environ` sem `ATLAS_*` → default `false`).
   Com `false`, todo gate L2 é no-op e **toda listagem retorna sem filtrar**:
   - `FolderServiceImpl:592-597` `requireFolder` early-return; `599-604` `aclChain` vazia.
   - `FolderServiceImpl:642-644` `withEffectiveBatch`, `665-667` `withEffectiveDocumentsBatch`,
     `692-694` `filterReadableFolders` retornam `mapped`/`all`/`docs` intactos.
   - `DocumentServiceImpl:402-407`, `409-415`, `454-456`, `481-483`, `430-432` mesmo padrão.
   - Controllers só têm gate L1 (`@HasPermission("FOLDER_READ"/"DOCUMENT_READ")` —
     `FolderControllerV1:79,96,112,178,194,208`, `DocumentControllerV1:109,126,195`),
     que qualquer `COMPANY_MEMBER` passa. L1 ≠ visibilidade por nó.

2. **Mesmo com enforcement ON, `EVERYONE→READ` no root torna o leak "correto por construção".**
   `access-control/dbupdate/.../V20260912006__backfill_root_grants.sql:8` concede
   `EVERYONE→READ` na raiz de **todo** tenant (9 grants no banco confirmam, um `t` por tenant);
   `NodePermissionResolver:35-56` dobra grants próprios + ancestrais com `inherit=true` default,
   e `appliesTo:85-87` casa EVERYONE com qualquer subject do tenant. Membro sem grant direto
   resolve `READ` herdado em tudo abaixo do root. Decisão de produto pendente: ou o backfill
   é o acesso básico desejado (e o bug é só o item 1), ou a listagem deve ignorar EVERYONE.

3. **`totalElements` nunca ajustado após filtrar (leak de contagem).**
   `FolderServiceImpl:226`, `:246`, `:350` e `DocumentServiceImpl:222` montam
   `new PageImpl<>(content_filtrado, capped, page.getTotalElements())` — total é do banco,
   não do visível. UI exibe "N item(ns)" furado e paginação vaza existência.

4. **Frontend sem defesa em profundidade.**
   `useDriveBrowse.ts:87-115` `entries` mapeia tudo sem checar `effectivePermission`;
   `BrowseView.vue` só usa permissão para ações do menu (`acl.canManage`, `:199`),
   nunca para ocultar linhas. Com backend filtrando, invisível; sem filtrar (item 1), tudo aparece.

5. **`EffectivePermission` NON_NULL (`EffectivePermission.java:7`) + `tree` sem o campo:**
   `level==null` (sem acesso) serializa omitindo `level`, mas `tree` sequer retorna o objeto —
   cliente não tem como distinguir "sem acesso" de "sem dado".

## Solução proposta (B2, pós-aprovação)

- [ ] B2-1: ligar enforcement no ambiente dev/harness (`ATLAS_ACL_ENFORCEMENT_ENABLED=true`)
      e re-rodar harness como restrito (criar membro fixture sem grants via
      `POST /internal/company-users` + `change-password`, remover após).
- [ ] B2-2: decidir produto sobre `EVERYONE→READ` (manter como acesso básico vs filtrar EVERYONE
      na listagem). Se manter, fechar bug como "item 1 + 3 + 4"; se remover da lista,
      excluir grants `subject_everyone` do `resolveBatch` usado por listagens (manter em `require`).
- [ ] B2-3: ajustar `totalElements`/`totalPages` ao filtrar (contar visíveis da página ou
      documentar total=vazado como comportamento; preferido: filtrar antes de paginar —
      exige query com grants, custo avaliado em B2).
- [ ] B2-4: frontend oculta linhas sem READ (`effectivePermission == null` ou abaixo de READ)
      em `useDriveBrowse.entries` + `BrowseView rows` (defesa em profundidade, teste Vitest).
- [ ] B2-5: incluir `effectivePermission` (ou ao menos `level`) no `tree` (`FolderTreeNode`)
      ou documentar que tree é só estrutura e visibilidade vem de `children`.

Arquivos-alvo: `FolderServiceImpl.java`, `DocumentServiceImpl.java`,
`NodePermissionServiceImpl.java` (se B2-2), `useDriveBrowse.ts`, `BrowseView.vue`,
`FolderTreeNode`, `application.properties`/compose dev (flag).

## Testes necessários

- IT (`bootstrap/src/test/...`, `atlas.acl.enforcement.enabled=true`, padrão `DocumentPermissionIT`):
  membro sem grants lista `children`/`documents`/`filter`/`tree` → vazio + `totalElements=0`;
  membro com grant só numa subpasta → vê só ela; EVERYONE→READ cobre root (ou não, conforme B2-2).
- Unit: `FolderServiceImplTest`/`DocumentServiceImplTest` com enforcement ON/OFF
  (total ajustado, filtro sem-READ).
- Frontend (Vitest + happy-dom): `entries`/`rows` ocultam `effectivePermission=null`.
- Harness B2: login restrito → `/drive` → snapshot/network/console zero erro + screenshot.

## Riscos

- Ligar enforcement pode quebrar fluxos que hoje dependem do bypass (criação/root seed,
  `ensureRoot`, platform admin) — rodar suite completa antes/depois.
- B2-3 (filtrar antes de paginar) tem custo de query com grants; alternativa é paginar e
  filtrar na página (vazamento parcial de paginação permanece).
- Remover EVERYONE da listagem (B2-2 radical) muda UX de todos os membros — exige aval produto.
- Fixture de membro em dev deixa resíduo se o cleanup falhar — usar e-mail `+harness` descartável.
