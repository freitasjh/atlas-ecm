# Parecer de UX — FE-01 e FE-02 (`acl-root-everyone-permissao-perdida`)

> Origem: subagente `ux-designer` (fonte da verdade visual), 2026-09-29, entrega 2/3 do ciclo
> `acl-root-everyone-permissao-perdida`, fase BugAnalysis. **Nenhum arquivo de `frontend/` foi escrito.**
> Persistido porque o `ux-designer` não tem ferramenta de escrita — sem este registro os achados
> viveriam só na conversa. Frontend: `frontend/DESIGN.md`, shadcn-vue, lucide-vue-next, i18n `pt-BR`.

---

## 0. Dois achados que mudam o enunciado antes de qualquer copy

**0.1 — O backend emite 5 motivos, não 3.** `driveErrors.ts:48-60` mapeia os **cinco** para uma
mensagem só. Quatro são causas distintas com conserto distinto.

| Motivo no `reason` | Fonte | Natureza | Quem causa |
|---|---|---|---|
| `root is missing` | `FolderServiceImpl:579`, `DocumentServiceImpl:380` | ambiente | ninguém na tela |
| `root inheritance must be closed` | `:585` / `:382` | **mudança de permissão** (P3 na raiz) | quem reabriu a herança |
| `root access state is unavailable` | `:589` / `:386` | ambiente | ninguém na tela |
| `root has no valid MANAGE grant` | `:593` / `:390` | **mudança de permissão** (P2, `EVERYONE` único) | quem fez o replace |
| `root seeder did not create a root` | `FolderServiceImpl:145` (`ensureRoot`) | ambiente | ninguém na tela |

**0.2 — O painel de permissões NÃO tem superfície para a pasta raiz.** A raiz é removida de toda
projeção por `HiddenStructuralRow.isHiddenStructuralRow` (`code='ROOT'`) — não é nó de `tree`
(`folder.ts:63-83`, ADR-022 RF-01). O único `openPanel` do app é `BrowseView.vue:164-174`,
alimentado por linhas de listagem; **linha de listagem nunca é a raiz**. E `resolveTopLevelId`
(usado só por `FolderMoveDrawer.vue:47`) deriva o id da raiz do `parentId` dos nós de depth 1 —
**e o `tree` que alimenta essa derivação é exatamente o GET que devolve 503** no estado quebrado.

**0.3 — O bug foi reproduzido por HTTP direto, não pela UI** (`TASKS.md:69-74`). O painel, aberto em
pasta não-raiz, **nunca** produz `EVERYONE` como único `MANAGE` da raiz. FE-02 é escudo para o
**caminho futuro** (ADR-022 tornando a raiz superfície), não para o incidente relatado.

---

## 1. FE-01 — uma chave por causa, com fallback explícito

### 1.1 Arquivos e funções

- `frontend/src/modules/drive/model/driveErrors.ts` — **manter** `isRootRepairRequired:30`;
  **nova** `export type RootRepairReason` + `rootRepairReason(error: unknown)`; **alterar**
  `driveFailure:58` (hoje `if (isRootRepairRequired) return {key:'browse.errors.rootRepair'}` → `switch`);
  **alterar** docblock `:45-57` (hoje afirma "the tenant's root was never created" — a afirmação
  factualmente errada que o bug expôs).
- `frontend/src/lib/errorRecovery.ts` — `RECOVERY_BY_ERROR_KEY:29-31`: trocar
  `'browse.errors.rootRepair': 'escalate'` pelas 5 chaves novas, todas `'escalate'`.
  Obrigatório: `driveErrors.spec.ts:94-103` deriva as chaves de `ptBR.browse.errors` e falha se faltar.
- `frontend/src/modules/drive/pages/BrowseView.vue` — banners de listing (`:235-273`) e de busca
  (`:290-333`) passam a ler o texto novo **sem mudança estrutural**; rótulo do botão (`:261`, `:321`)
  e hint (`:271`, `:331`) passam a ser **chave por causa**.
- i18n: `pt-BR.ts` (`browse.errors:754-759`, `browse.recovery:760-764`) e `en-US.ts:755-765`.

### 1.2 Copy pt-BR final

| Chave | pt-BR | Culpa | Recovery |
|---|---|---|---|
| `browse.errors.rootMissing` | `'A pasta raiz desta empresa não existe, então o Drive não abre. Seus arquivos continuam guardados e esta falha não depende de você.'` | ambiente | escalate |
| `browse.errors.rootInheritanceOpen` | `'A pasta raiz desta empresa voltou a herdar permissões de um item acima dela. Se a última alteração de permissões foi feita por você, ela é a causa. Seus arquivos continuam guardados.'` | terceiro (condicional) | escalate |
| `browse.errors.rootManageMissing` | `'A única permissão de Gestão da pasta raiz desta empresa passou a ser de Toda a empresa, e a raiz precisa de uma pessoa ou grupo com Gestão. Se a última alteração de permissões foi feita por você, ela é a causa. Seus arquivos continuam guardados.'` | **auto-causado** | escalate |
| `browse.errors.rootStateUnavailable` | `'O serviço de permissões da empresa não está devolvendo o estado da raiz, então o Drive não abre. Seus arquivos continuam guardados.'` | ambiente | escalate |
| `browse.errors.rootSeedFailed` | `'O provisionamento desta empresa tentou criar a pasta raiz e não conseguiu, então o Drive não abre. Seus arquivos continuam guardados.'` | ambiente | escalate |
| `browse.errors.rootRepairUnknown` | `'O estado das permissões da pasta raiz desta empresa não é válido e o Drive não abre. Seus arquivos continuam guardados.'` | **indeterminada** | escalate |

**Diferença estrutural entre as causas 2 e 3:** mesma forma gramatical, fato diferente — a diferença
que importa para o usuário é *qual alteração* desfazer, não *quem* fez.

**`browse.errors.rootRepair` SAI** (não é mantida): duas chaves para a mesma família, com verdades
diferentes, é a mesma armadilha em nível menor. O **fallback é obrigatório** — sem ele, um motivo
novo no backend cai na chave errada por *default*, que é exatamente o defeito que FE-01 existe para
fechar. O fallback é honesto: afirma o fato verificável e **não** afirma causa que o sistema não informou.

### 1.3 Hints — o passo literal, não a repetição

`browse.recovery.escalate` = `'Verificar com o administrador da empresa'` está **errado nas 3 causas
principais**: para `rootMissing`/`rootSeedFailed` o administrador não tem ação; para `rootManageMissing`
ele **é** provavelmente o usuário ao quem a tela o manda. Nova chave `browse.recovery.howToFix`
= `'Como resolver'` (rótulo neutro, usado **só** nas 5 chaves de raiz; `AclPanel.vue:458` continua
usando `escalate`).

| Hint | pt-BR |
|---|---|
| `browse.recovery.rootMissingHint` | `'O provisionamento desta empresa precisa ser refeito pela equipe da plataforma. Nenhuma ação sua resolve isso, e recarregar a tela só repete a falha.'` |
| `browse.recovery.rootSeedFailedHint` | `'A mesma pessoa da plataforma precisa reexecutar o provisionamento. Recarregar a tela não muda nada.'` |
| `browse.recovery.rootStateUnavailableHint` | `'A equipe da plataforma precisa verificar por que o serviço de permissões não está respondendo para esta empresa. Nenhuma ação sua resolve.'` |
| `browse.recovery.rootInheritanceOpenHint` | `'Alguém precisa fechar a herança de permissões da pasta raiz desta empresa. Se a última alteração foi sua, ela é a causa. Hoje a tela ainda não mostra as permissões da pasta raiz, então este ajuste é feito pela integração.'` |
| `browse.recovery.rootManageMissingHint` | `'Alguém precisa conceder Gestão da pasta raiz a uma pessoa ou a um grupo, substituindo a permissão de Toda a empresa. Se a última alteração foi sua, ela é a causa. Hoje a tela ainda não mostra as permissões da pasta raiz, então este ajuste é feito pela integração.'` |
| `browse.recovery.rootUnknownHint` | `'A equipe da plataforma precisa verificar o estado das permissões desta empresa. Informe o código ROOT_REPAIR_REQUIRED ao abrir um chamado.'` |

`browse.recovery.rootRecheck` = `'Atualizar o Drive'` — botão **dentro** do hint expandido, junto do
passo. Resposta ao "o que a tela faz além de explicar": depois que o humano repara, o usuário
**confirma** na mesma tela, sem recarregar a página. **Não** é "Tentar novamente" — retry continua
proibido nestas 5 chaves (o GET é determinístico enquanto o reparo não acontece); é releitura depois
de um evento externo.

**Total: 14 chaves novas** em `browse` (6 errors + 1 rótulo + 6 hints + 1 recheck), paridade `en-US`
obrigatória (`driveErrors.spec.ts:134-135`).

### 1.4 Veredito de recuperabilidade (acceptance 2)

**Recuperável no backend, NÃO recuperável pela tela. FE-01 instrui; não reabre nada.** Três razões:

1. Não existe elemento que abra o painel da raiz (§0.2). Um botão "Abrir permissões da raiz" seria
   botão que não faz nada — pior que a instrução honesta, e exatamente o defeito que a doutrina de
   recovery do projeto proíbe (`errorRecovery.ts:4-11`).
2. O id da raiz não é derivável no estado quebrado: `resolveTopLevelId` depende do `tree`, e o `tree`
   é o GET que devolve 503. Não há `GET` que exponha o id da raiz (`folder.ts:66-74` = dívida L6/L8).
3. Ainda assim é recuperável por humano: `PUT /internal/folders/{root}/permissions` com `MANAGE` de
   sujeito identificável volta a 200 (`TASKS.md:102-116`) — **por integração**.

**O que a tela faz além de explicar:** confirmar o reparo (`rootRecheck`) e dizer o passo literal
("conceder Gestão a uma pessoa ou grupo, substituindo a permissão de Toda a empresa"), em vez de
"verificar com o administrador". **O que não se faz:** modal de reparo, atalho para integração, campo
para colar UUID — todos dependem de superfície que não existe.

---

## 2. FE-02 — portão no submit, não no GET

### 2.1 Onde

**No submit, dentro do painel, acima da camada do painel** — não no GET. No GET não há payload: a
tela não sabe o que o usuário vai mandar.

O risco só se materializa no **resultado agregado**: o painel monta o replace a partir do estado
carregado (`useAclPanel.ts:252-266`, `toInputs`) e mescla **uma** permissão editada
(`AclPanel.vue:255-275`). O caso perigoso que o formulário não enxerga: raiz hoje com
`EVERYONE MANAGE` + `admin MANAGE`; o usuário abre a linha do admin, baixa para Leitura, e o
resultado deixa `EVERYONE` como único `MANAGE`. O `GrantFormModal:304-340` só enxerga a permissão
sendo editada — **não pega esse caso**. Por isso o portão é do **painel**, não do modal.

O modal já faz a metade imediata (`grant-everyone-danger:316-318` + checkbox `grant-everyone-confirm:327-339`).
**Não duplicar:** o modal continua aviso de contexto, o painel vira portão do **payload completo**.

### 2.2 Componente e prioridade visual

`ConfirmDialog` (o componente que já existe, `src/components/ui/ConfirmDialog.vue`) com `danger` +
`checkboxLabel` + `confirm` próprios — mesma peça de "Interromper herança" (`:591-602`) e "Remover
permissão" (`:604-614`). Sem componente novo, sem `Modal`, sem toast.

| | Banner `EVERYONE_PUBLIC_EXPOSURE` | Portão `acl.guard.everyoneSoleManage` |
|---|---|---|
| Camada | dentro do painel (`z-50` do drawer) | `ConfirmDialog` teletransportado acima |
| Cor | âmbar (informativo) | `danger` (vermelho) |
| Papel | descreve o **estado** atual | decide sobre o **payload** que vai sair |
| Persistência | fica enquanto o backend reportar | só no submit, some ao decidir |
| `role` | `note` (não anuncia) | `dialog` + `aria-labelledby`/`aria-describedby` |

**Regra: nunca dois vermelhos lado a lado.** O vermelho do portão significa bloqueio de envio; o âmbar
significa informação — cores não podem dividir o mesmo significado.

### 2.3 Mudanças

- `frontend/src/modules/acl/model/acl.ts` — **nova** `soleManagerIsEveryone(inputs): boolean`, ao lado
  de `hasEveryonePublicExposure:208`. `true` quando **nenhum** input com `subjectType !== 'EVERYONE'`
  contém `'MANAGE'` em `permissions` (via `toCumulativePermissions:100`) **e** ao menos um input
  `EVERYONE` contém `'MANAGE'`. `'GROUP'` conta como sujeito identificável (o backend conta
  `subject_group_id` ativo). Entrada vazia ⇒ `false`.
- `frontend/src/modules/acl/composables/useAclPanel.ts`
  - **alterar** `saveGrants` (**293-303**, antes do `hasDuplicateSubjects`): se `soleManagerIsEveryone(inputs)`
    e o usuário ainda não confirmou este payload, **não** chama `service.replace`; guarda em
    `pendingSoleEveryone` e retorna `false`.
  - **novos** `ref pendingSoleEveryone`, `confirmSoleEveryoneManage(): Promise<boolean>`,
    `cancelSoleEveryoneManage(): void`.
  - **alterar** `reset()` (**183-194**) e **`clearWriteRefusal()` (202-205)** — esta última é chamada
    por `GrantFormModal` a cada mudança de sujeito/nível, que é o ponto certo para **retirar** a
    confirmação, porque ela vale para **um payload**, não para a sessão.
  - **alterar** o `return` (**382-412**).
  - **Por que aqui:** `saveGrants` é o **único** caminho para a máquina (`AclPanel.vue:270` é o único
    chamador). Invariante no componente quebra no primeiro consumidor novo.
- `frontend/src/modules/acl/components/AclPanel.vue`
  - `hasOpenOverlay` (**92**) passa a incluir `pendingSoleEveryone !== null` — senão o DOM tem dois
    `aria-modal="true"` (invariante de `AclPanelLayering`).
  - **novo** `ConfirmDialog` após `:614`. O `GrantFormModal` **não** é fechado (o rascunho é do usuário).

### 2.4 Copy — bloco `acl.guard.everyoneSoleManage` (pt-BR + en-US)

| Chave | pt-BR |
|---|---|
| `.title` | `'A única permissão de Gestão deste item passa a ser de Toda a empresa'` |
| `.message` | `'Ninguém passa a ter Gestão em nome próprio: qualquer pessoa da empresa poderá gerenciar este item, e ninguém poderá corrigir essa configuração depois. Se este item for a pasta raiz da empresa, o Drive inteiro deixará de abrir até alguém com Gestão de pessoa ou grupo restaurá-la.'` |
| `.acknowledge` | `'Entendo que Toda a empresa ficará como único gestor deste item'` |
| `.confirm` | `'Salvar mesmo assim'` |

**Por que "Se este item for a pasta raiz" e não "Isto trava o Drive":** o painel não sabe se o recurso
é a raiz (§0.2) e hoje nenhum recurso alcançável pelo painel o é. Afirmar o lockout sem condicional
seria mentira em 100% dos casos alcançáveis hoje.

O checkbox não é carimbo: `ConfirmDialog.vue:77` exige `acknowledged` para habilitar o botão — mesmo
mecanismo de `acl.inheritance.breakAcknowledge` (`pt-BR.ts:790`), precedente do projeto para
"ação irreversível com consequência nomeada".

**Nenhum hard-refuse:** `EVERYONE` como único `MANAGE` em pasta não-raiz é exposição pública severa,
não lockout; bloquear sem override tiraria do usuário uma decisão legítima.

---

## 3. States da tela

| State | Existe? | Veredito |
|---|---|---|
| Loading (Drive) | ✅ `BrowseView.vue:342` `role="status"` + 3 skeletons | manter |
| Loading (painel ACL) | ✅ `AclPanel.vue:485-487` `role="status"` | manter |
| Erro (Drive listing) | ✅ mas 1 msg para 5 causas — `role="alert"` `:238` | corrigir texto |
| Erro (busca global) | ✅ `useDriveBrowse.ts:288-289` herda `driveFailure` | automático |
| Motivo ao lado do CTA | ✅ `:277-282` `role="note"` | genérico ok — aponta pro banner |
| Ação de recuperação | ⚠️ parcial | **corrige** — hoje gira disclosure sem passo certo |
| Estado "reparado" após recheck | ❌ **não existe** | **não entra** (P2: exigiria distinguir "reparado" de "outro motivo" + teste de transição) |
| Atribuição de quem causou | ❌ **não existe** (sem módulo de auditoria no frontend) | **não entra** — a copy resolve com auto-implicação condicional, não acusação |

---

## 4. a11y (doutrina `DESIGN.md` DEC-A11Y-05 — uma tela tem **um** destino de anúncio)

| Peça | `role` / `aria-live` |
|---|---|
| Banner de erro listing | **`role="alert"`** (mantém `:238`) — **não** adicionar `aria-live` junto, senão leitura dupla |
| Banner de erro busca | **`role="alert"`** separado (`:293`) — não fundir |
| Hint do passo | **`role="note"`** (mantém `:268`, `:329`) — é passo, não repetição; se repetir o texto do `alert`, o leitor lê duas vezes |
| Botão `Atualizar o Drive` | `<button>` puro, `focus-visible:outline-pulse`, `min-h-11` (44px), sem `aria-live` |
| Botão `Como resolver` | mantém `:256-257` (`aria-expanded`, `aria-controls`); **não** compartilhar os `id` (`:77-78`) |
| Portão FE-02 | `role="dialog"` + `aria-modal` + `aria-labelledby`/`aria-describedby`; foco no botão de confirmação (`initialSelector`, `ConfirmDialog.vue:27`) |
| Portão FE-02 × `announce()` | **não** chamar `panel.announce()` ao abrir — o diálogo **é** o destino; os dois = duas falas |
| Banner âmbar | `role="note"` (mantém `:372`) — nunca anuncia |

**Débito residual nomeado:** se listagem **e** busca global falharem com a mesma causa, há dois
`role="alert"` e a causa é anunciada duas vezes (comportamento já atual). **Não corrigir neste batch** —
medir no H3: reproduzir o 503, disparar a busca, contar anúncios.

---

## 5. Responsividade — **derivado de código, NÃO medido**

> Declaro honestamente: não rodei browser, não gerei screenshot, não medi bounding box. O screenshot
> `02-drive-503-root-repair-depois.png` lido é de ~1900px de largura. **O H3 do ciclo tem que medir
> antes de fechar.**

| Viewport | Comportamento esperado | O que medir no H3 |
|---|---|---|
| 1280×800 | banner em bloco de largura total; hint de 2-4 linhas cabe; `Atualizar o Drive` cabe em `flex-wrap gap-3` (`:242`); painel `w-full max-w-md` (448px) | `data-testid="drive-error"` sem corte; botão com `height >= 44`; portão com foco no confirm |
| 375×800 | banner quebra (texto corrido, sem largura fixa) — OK; toolbar já `flex-wrap` (`:181`). Riscos: (a) hint longo da causa 3 (~240 chars) empurra a dobra; (b) **`UX-B83-P1-01` aberto** — coluna "Ações" fora de tela, então o menu de linha (e portanto "Permissões") **pode estar inalcançável**; (c) botão novo precisa de `min-h-11` | `left + width <= 375` **sem scroll horizontal**; `getBoundingClientRect().height >= 44`; **confirmar se "Permissões" é alcançável a 375** |

`UX-B83-P1-01` **não é corrigido aqui** (débito de `BaseDataTable.vue:38,46`, ortogonal). Mas a
consequência é registrada: a 375, se o menu de linha estiver fora de tela, o reparo de ACL é
**inalcançável no mobile independentemente deste batch**.

---

## 6. Fora deste batch, com motivo

| Item | Motivo |
|---|---|
| BE-01/BE-02/BE-03 (backend) | decidido no ADR-023; fora do escopo de tela |
| Expor a raiz como linha / superfície de ACL | precisa do id da raiz na API (L6/L8 do ADR-022) + decisão de produto "Meus Documentos"; é o que destrava §1.4 |
| Botão/modal de reparo no Drive | não existe elemento que abra o painel da raiz; offering seria botão decorativo |
| Tela de auditoria para dizer **quem** alterou | não existe no frontend; exige endpoint de leitura de `acl_audit_event` |
| Estado "reparado" | P2, teste de transição novo |
| Recusa `acl.errors.lastManage` tailorizada | o texto atual continua **verdadeiro** quando o 409 do ADR-023 chegar; tailgear escreve contra o backend em dois lugares |
| `UX-B83-P1-01` (ações fora de tela a 375) | débito de `BaseDataTable.vue`, ortogonal |
| Silenciar banner de busca quando listing tem a mesma causa | exige medição no H3 antes de existir teste |
| `frontend/DESIGN.md` | nenhuma decisão de token/cor/componente novo: só reuso de `ConfirmDialog`, `Button`, `TriangleAlert`/`Shield` e classes já usadas |

---

## 7. Risco por item

| Item | Falha possível | Fail-safe? | Silenciosa? |
|---|---|---|---|
| FE-01 · distinguir 5 causas por **substring** | backend reformula o motivo ⇒ tudo cai no fallback | ✅ pior caso = mensagem honesta e genérica | ❌ **não silenciosa** — o texto muda mas não indica que é fallback. **Risco real:** teste unitário por motivo **passa** se o backend mudar. **Recomendação dura: pedir `code` estável + `reason` estável ao architect.** Enquanto não vier, o fallback é o piso |
| FE-01 · causalidade condicional na copy | lido como acusação | ✅ nomeia o fato, não o autor | ⚠️ parcialmente; custo: frase mais longa |
| FE-01 · hint substituindo `escalate` | hint longo quebra layout a 375 | ✅ é disclosure, cabe por wrap | ⚠️ visual, não funcional |
| FE-01 · `Atualizar o Drive` clicado antes do reparo | vê o mesmo 503 | ✅ **fail-safe** — mesmo estado, mesmo `alert`, sem tela branca | ⚠️ o 503 repetido é ruído, mas é a mesma informação honesta |
| FE-02 · invariante em `saveGrants` | novo consumidor chamar `service.replace` direto | ✅ **fail-safe por construção** | ❌ não silenciosa |
| FE-02 · `hasOpenOverlay` não atualizado | dois `aria-modal="true"` | ⚠️ **falha silenciosa de a11y** — DOM inconsistente, leitor enganado, zero sinal visual. `AclPanelLayering.spec.ts` não cobre este `ConfirmDialog` novo — **exigir teste** | ⚠️ silenciosa |
| FE-02 · confirmação não retirada ao mudar payload | confirma payload A e salva B | ⚠️ **falha silenciosa de SEGURANÇA** — payload perigoso passa por confirmação de outro | ✅ mitigado: `clearWriteRefusal():202` é chamado a cada mudança de sujeito/nível (`GrantFormModal.vue:107,110,158,183,207`) — **exigir teste** |
| FE-02 · copy afirmar lockout sem condicional | mente em 100% dos recursos alcançáveis hoje | ✅ resolvido com a condicional | ❌ não silenciosa |
| FE-02 · checkbox como carimbo | marca sem ler | ⚠️ padrão já existente no projeto; mitigação é o texto **nomear a consequência** | ⚠️ silenciosa (debt aceito) |
| Chave nova sem paridade en-US | `driveErrors.spec.ts:134` falha | ✅ | ❌ quebra build |
| Chave nova fora da tabela de recovery | banner sem botão | ✅ `driveErrors.spec.ts:94-103` pega | ❌ não silenciosa |

---

## 8. Ordem de implementação e pontos de integração

`developer-engineer`, nesta ordem:
`acl.ts` → `useAclPanel.ts` → `AclPanel.vue` → `driveErrors.ts` → `errorRecovery.ts` → `BrowseView.vue` → i18n `pt-BR.ts` + `en-US.ts`.

Specs que **quebram** com a remoção de `browse.errors.rootRepair` / `browse.recovery.escalate`:
`driveErrors.spec.ts` (linhas `13-18`, `30`, `52-53`, `94-103`, `121-140`) e
`BrowseViewListingState.spec.ts` (`109-185`, `347-434`).

`qa-engineer`:
- `useAclPanel.spec.ts` — 3 casos: (a) payload com `EVERYONE MANAGE` único **não** chama `service.replace`;
  (b) `confirmSoleEveryoneManage` chama uma vez e limpa o pending; (c) **trocar o nível depois de
  confirmar reabre o portão**.
- `AclPanelLayering.spec.ts` — `hasOpenOverlay` com o novo `ConfirmDialog` (dois `aria-modal` nunca).
- `driveErrors.spec.ts` — `it.each` com as 5 strings literais de `reason` + o fallback.

`accessibility_specialist`: auditar (a) `hasOpenOverlay` com o novo overlay; (b) um único destino de
anúncio por camada; (c) `Atualizar o Drive` com `height >= 44` e foco visível.

---

## 9. Warnings

1. **A raiz não é alcançável por tela, nem em estado saudável.** Qualquer texto que prometa reparo pela
   tela é mentira; qualquer botão que abra "as permissões da raiz" é decorativo.
2. **O bug foi reproduzido por HTTP direto, não pela UI.** FE-02 é escudo para o caminho futuro — não
   dimensionar a copy como se hoje prevenisse o incidente.
3. **`UX-B83-P1-01` aberto** deixa, a 375, o caminho "Permissões" possivelmente inalcançável — verificar
   no H3 e reportar, sem corrigir aqui.
4. **Dois `role="alert"`** quando listagem e busca falham com a mesma causa (débito pré-existente).
5. **`acl.errors.lastManage`** continua com o texto atual; quando o 409 do ADR-023 chegar ele continua
   verdadeiro — não tailorizar agora, para não escrever contra o backend em dois lugares.
6. **Paridade en-US obrigatória:** 14 chaves em `browse` + 4 em `acl.guard`.

## 10. Premissas a verificar antes de codar

1. O backend **manterá** as 5 strings de `reason` — não há contrato; é a fragilidade real de FE-01.
2. `AclService.list/replace/setInheritance` **não** passam por `requireReadableRoot` — assumido por
   `TASKS.md:102-116` (o `PUT` de reparo responde 200). Se passassem, §1.4 muda de "instruir" para
   "impossível".
3. O painel nunca será aberto na raiz neste batch (ADR-022 não entra).
4. `ConfirmDialog.vue:77` continua exigindo `acknowledged` quando há `checkboxLabel`.
