# BUG — AclPanel não lista grupos ao dar permissão para grupo (análise B1, sem correção)

## Bug
No Drive (`/drive` → menu da linha → `Permissões` → `Adicionar permissão` → Tipo `Grupo`),
a listbox de sujeitos exibe sempre `Nenhum resultado para esta busca.` — mesmo existindo
grupos ativos na empresa (ex.: `Administradores` em Atlas Demo). O usuário só consegue
conceder a grupo colando o UUID manualmente no campo `ID do sujeito`.
O mesmo vazio afeta o Tipo `Usuário`. Tipo `Todos` não é afetado.

Reproduzido em harness 2026-09-18: login `admin@atlas-demo.local` / empresa Atlas Demo
(`da8909c5-826a-420d-9dc8-1ce671b497cd`) → `/drive` → pasta `Raiz` → `Permissões: Raiz`
→ `Adicionar permissão` → radio `Grupo` (`aria-checked=true`) → listbox vazia +
texto `Nenhum resultado para esta busca.`

## Causa raiz (código)
Cadeia de `candidates` sempre vazia; nenhum fetch de grupos/usuários existe no fluxo ACL:

1. `frontend/src/modules/acl/components/GrantFormModal.vue:57-61` — `filteredCandidates`
   filtra **apenas** `props.candidates` (client-side, `slice(0, 8)`). Nenhuma chamada a
   serviço, nenhum `watch` em `subjectType` para buscar. Sem candidatos injetados, GROUP
   (e USER) rendem sempre lista vazia → `acl.form.noCandidates`.
2. `frontend/src/modules/acl/components/AclPanel.vue:22-24,312` — prop `candidates`
   com default `() => []`, repassada ao modal (`:candidates="candidates"`). Nenhum
   preenchimento interno.
3. `frontend/src/modules/drive/pages/BrowseView.vue:220-228` — renderiza `<AclPanel>`
   **sem** `:candidates` → sempre `[]`. Nenhum outro chamador de `AclPanel` injeta
   candidatos (grep `candidates` só atinge specs + `MemberSearchCombobox` do módulo
   groups, não usado aqui).
4. `frontend/src/modules/acl/store/useAclStore.ts` — guarda só alvo do painel
   (`resourceType/Id/Name/Path/canManage`); sem estado/ação de busca de sujeitos.
5. Contraste: módulo groups tem `useMemberSearch.ts` + `GroupService.searchCandidates()`
   (`GET /internal/company-users/filter`, `status=ACTIVE`) usado por
   `MemberSearchCombobox.vue` — padrão existente a reutilizar para USER; para GROUP falta
   equivalente sobre `GroupService.filter()` (`GET /internal/groups/filter`).

Backend **inocente**: com token tenant (`company_id` Atlas Demo),
`GET /api/internal/groups/filter` → 200 (1 grupo `Administradores`/`ADMINISTRADORES`,
`SYSTEM`, `ACTIVE`, tabela `organization_group`); `GET /api/internal/company-users/filter`
→ 200 (1 usuário). Permissões `@HasPermission("GROUP_READ")` em
`backend/organization/web/internal/.../controller/GroupController.java:86,103` OK.
Network do harness confirma: ao abrir painel só sai
`GET /internal/folders/{id}/permissions` → 200; **zero** requests para
`/internal/groups/*` ou `/internal/company-users/*` ao abrir o modal ou trocar para
Grupo — o frontend simplesmente nunca pergunta.

Detalhe de seed/tenant: token sem `company_id` (ex. `admin@atlas.local` global) recebe
404 em `/internal/groups/filter` (tenant-scoped por desenho); login tenant exige
`companyId` + membership (`company_user` ACTIVE) — `admin@atlas-demo.local` tem,
`admin@atlas.local` não. Não é causa do bug, mas condiciona reprodução/testes.

## Solução proposta (não implementar nesta fase)
- Criar composable `frontend/src/modules/acl/composables/useGrantCandidates.ts`
  (espelho de `groups/composables/useMemberSearch.ts`): dado `subjectType` + `query`
  (debounce ~300ms), busca USER via `GroupService.searchCandidates()` (ou novo
  `UserService` equivalente) e GROUP via `GroupService.filter({ q, status:'ACTIVE',
  page:0, size:20 })`, mapeando para `AclSubjectCandidate[] { id, label }`, com
  estados `isSearching/searchError`.
- Usar o composable em `GrantFormModal.vue` (ou em `AclPanel.vue` com prop reativa):
  `watch(subjectType)` reseta seleção e dispara busca; `watch(query)` com debounce
  refina; listbox mostra skeleton/erro/empty conforme estado (manter
  `data-testid="grant-search"`, `grant-candidate-{id}`, `grant-chip`, `grant-subject-id`
  para compat com specs).
- Remover/derivar prop `candidates` (manter como override opcional p/ testes) e garantir
  `BrowseView.vue` não precisa mudar (fonte passa a ser o composable, não o pai).
- i18n: chaves `acl.form.*` para buscando/erro (ver `pt-BR.ts`/`en-US.ts`); sem literal.
- Arquivos a alterar: `GrantFormModal.vue`, novo `useGrantCandidates.ts` (+ spec),
  ajustes em `GrantFormModal.spec.ts` (mock dos services), `AclPanel.spec.ts` se preciso.
  Impacto: só frontend, módulo `acl`; sem mudança de API/backend/seed; sem migração.
- Respeitar: Composition API `<script setup>`, fetch via `src/lib/axios` (`http`),
  sem axios direto, ícones lucide, testes Vitest + happy-dom.

## Testes necessários
- Unit (Vitest): `useGrantCandidates.spec.ts` — GROUP retorna grupos mapeados;
  USER retorna usuários; debounce; erro de API expõe `searchError` sem quebrar;
  troca USER→GROUP limpa seleção.
- Componente: `GrantFormModal.spec.ts` — com services mockados, radio Grupo lista
  grupo (`grant-candidate-{id}`), clique forma chip, save emite
  `{ subjectType:'GROUP', subjectGroupId, level }`; busca filtra; EVERYONE segue sem busca.
- Harness Chrome DevTools (pós-fix): login `admin@atlas-demo.local` + empresa Atlas Demo
  → `/drive` → `Permissões` → `Adicionar` → Grupo → grupo `Administradores` visível;
  Network mostra `GET /internal/groups/filter` 200; Console zero ERROR/WARN;
  salvar grant GROUP → 200 + toast; screenshot em `.spec/bugs/acl-group-list/harness/`.
- Regressão: suite frontend `npm run test:run` + typecheck `vue-tsc --noEmit` verdes.

## Riscos
- Permissão: usuário sem `GROUP_READ` verá erro/empty no combobox de grupos — tratar
  como estado de erro legível (não vazio silencioso); USER usa `company-users/filter`
  (checar `@HasPermission` correspondente antes de assumir 200).
- Tenant: chamadas exigem JWT com `company_id`; fora de contexto tenant retornam 404 —
  o composable deve mapear 404/403 para mensagem, não crash.
- Performance: `groups/filter` pagina (size clamp 100, IT `GroupControllerV1IT:154`);
  usar `size=20` + query server-side, não full-scan client-side.
- Compat: specs atuais injetam `candidates` via prop — manter prop como override evita
  quebrar `AclPanel.spec.ts`/`GrantFormModal.spec.ts` existentes.
- Escopo: bug afeta USER também; corrigir só GROUP deixaria metade do modal quebrada —
  incluir USER no mesmo fix.
