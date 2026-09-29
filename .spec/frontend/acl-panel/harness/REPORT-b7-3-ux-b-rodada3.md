# B7.3-UX-B — RELATÓRIO (rodada 3: P1-06, os 🟡-1/2/3 e os 🟢-1/2)

> 🚨 **ERRATA (rodada 4, 2026-09-27) — a atribuição do achado na seção "🟡-2" estava ERRADA.**
> Onde esta seção diz que `GET /folders/tree?depth=1` responde com `children: []` e atribui o defeito a
> `FolderServiceImpl.tree`, **a API devolve o filho** e `FolderServiceImpl.tree` **está correto**. A
> leitura de `children: []` veio de uma execução em que a **tabela `folders` não existia** no banco
> apontado (ver "Mudança de ambiente", mais abaixo: 14 das 21 chamadas de `/folders/tree` falharam com
> `relação "folders" não existe` e a tela caiu em `ROOT_REPAIR_REQUIRED`) — um `ROOT_REPAIR_REQUIRED`
> é um sintoma que mente sobre a causa, e foi lido como "a API não devolve o filho".
>
> A cadeia, em 5 elos, prova que o backend monta a árvore e devolve o filho:
> `RootFolderWriter:36,60` (raiz `path='/'`, `depth=0`) → `FolderServiceImpl.create:167,185` (filho:
> `depth = parent.depth+1`, `path = parent.path + id + '/'`) → `FolderServiceImpl.tree:316`
> (`maxDepth = root.getDepth() + depth` = 1) → `FolderRepository.findSubtreeWindow:153`
> (`path LIKE '/<rootId>/%' AND depth <= 1` ⇒ casa o filho) → no banco, a pasta está em `depth 1` com
> `node_grant level=4` (MANAGE) e `filterByLevels` (que exige `>= READ`) **mantém**.
>
> **A causa real é o mapeamento do frontend:** `frontend/src/modules/drive/composables/useDriveBrowse.ts:174-196`
> — no home, `load(null)` pede `folderService.tree(1)` e monta a listagem a partir do array de topo
> (`nodes`); `node.children` **nunca era lido**. E a criação no home manda `parentId = null` ⇒ a pasta
> criada vira filha da linha "Raiz" que a própria tela lista. **A tela que cria não mostrava o que
> criou.** Corrigido na rodada 4 (`flattenDriveTree`), com teste unitário e com check de browser que
> medem a pasta criada **aparecendo** na listagem do home em 375, e um check que confirma pela API, no
> run real, que `children` vem preenchido.
>
> Nenhum arquivo de backend, migration ou contrato de API foi alterado — o backend nunca precisou ser
> corrigido, e esta errata é a prova disso. Ver `REPORT-b7-3-ux-b-rodada4.md` e
> `.spec/bugs/acl-drive-child-not-in-home/TASKS.md`.
>
> O resto desta seção (o cenário de C1 rodando numa listagem de verdade vazia, check 17) permanece válido:
> a premissa era necessária para montar o cenário, e a montagem foi o que **descobriu** a atribuição errada.

> 3ª rodada. O **código** das rodadas 1 e 2 (P1-01/02/03/04/10, P2-02, C1, C2, C3, 🟡-1..8) foi **aprovado** e
> **não foi reaberto**: nenhuma linha aprovada mudou de comportamento, e as contagens de baseline
> (831 testes / 100 arquivos) são o ponto de partida declarado aqui.
> Fonte de verdade visual: `.spec/frontend/acl-panel/UX-PARECER-B8.3.md` (vinculante).
> **Nenhum arquivo de backend, migration ou contrato de API foi alterado.** Nenhum teste removido, afrouxado ou
> pulado. Nenhum `@ts-ignore`. Nenhuma dependência instalada.

## Contagens reais (derivadas, não declaradas)

| | Baseline (rodada 2, aprovada) | Agora | Delta |
|---|---|---|---|
| Testes | 831 | **851** | **+20** |
| Arquivos de teste | 100 | **100** | **+0** |
| Falhas | 0 | **0** | — |
| `npm run build` | limpo | **limpo** | `vue-tsc --noEmit` + `vite build` |
| Harness (Playwright, real) | 19/20 (1 FAIL = P1-06) | **24/24** | **+4 checks** (densidade, premissa 🟡-2, 🟡-2, 🟡-1) + check 2 corrigido; **zero FAIL** |

Derivação: `npx vitest run --reporter=json --outputFile` nas duas pontas, contagem por arquivo **somada** a partir
do mesmo JSON. Os +20, por arquivo (nenhum atribuição por diff — os módulos de `acl`/`drive` seguem untracked):

| Arquivo | Antes | Agora | Δ | Rótulo |
|---|---|---|---|---|
| `src/components/ui/dataTableCompact.spec.ts` | 13 | 26 | **+13** | P1-06: 1 (a constante) + 6 (piso 44px em 375) + 6 (piso 32px em 1280) |
| `src/modules/drive/pages/BrowseViewListingState.spec.ts` | 24 | 28 | **+4** | 🟡-1: `it.each` 403/404/ROOT_REPAIR + 1 (transiente ainda tem retry) |
| `src/modules/drive/composables/useDriveBrowse.spec.ts` | 15 | 17 | **+2** | 🟢-1: `currentId` limpo no catch + 1 caso saudável |
| `src/modules/acl/components/AclPanel.spec.ts` | 84 | 85 | **+1** | 🟡-3: copy de recovery de `forbidden` em pt-BR + en-US |
| **Total** | | | **+20** | 831 + 20 = 851 ✔ |

## 🔴 P1-06 — FECHADO (o último P1 aberto)

**Por que ficou aberto duas rodadas.** O parecer enumerava `BrowseView.vue`, `AclPanel.vue` e
`GrantFormModal.vue`. ACL e Drive foram corrigidos e o item foi declarado fechado — com o próprio harness medindo
**11 alvos de 25×20 a 86×32 abertos** em `/usuarios` e `/grupos`. A enumeração nunca falou das **listagens**.
É o mesmo mecanismo que deixou `TD-ACL-B73-08` (input de 36px) fora do escopo de P1-06, e a nota do próprio débito
registra isso. `Documentos` e `Pastas` são o mesmo `BrowseView` (ambas as rotas redirecionam para `/drive`).

**Correção derivada, não 11 edições soltas.** `ROW_ACTION_TARGET_SIZE` em `dataTableCompact.ts:47` — a mesma
decisão, no mesmo lugar, ao lado de `useRowActionRevealClass()`:

```
min-h-11 min-w-11 md:min-h-8 md:min-w-8
```

Aplicado por `:class` nos **17** alvos de ação/nome das seis listagens (`UserListView` 3, `GroupListView` 4,
`TypesListView` 2, `CompanyListView` 2, `DocListView` 4, `BrowseView` nome-da-linha + menu + botão-da-grade).
O nome da pasta era o pior caso — um `<button>` de texto puro, 25×20 medidos.

**O botão de nome recebeu um restructure, não só uma classe.** `truncate` num botão que virou `inline-flex`
pararia de dar elipse (o texto viraria item flex anônimo), então o texto foi para um `<span class="truncate">`
interno. Sem isso, nomes longos de pasta teriam transbordado — uma regressão trocada por outra.

### 🟢 A escolha de densidade: `min-h-11 md:min-h-8`, e o preço, medido

O bundle dizia que o projeto usa `min-h-11 md:min-h-8` na paginação do `BaseDataTable`. **Não usa** — a paginação
(`BaseDataTable.vue:195,205` e `Pagination.vue:51,62`) é `min-h-[44px] min-w-[44px]` **plano**, e não há
`md:min-h-8` em lugar nenhum do projeto. Quem tem o padrão é o **parecer** (`UX-PARECER-B8.3.md:52`, "Correção:
`min-h-11 md:min-h-8`"), que é vinculante. Adotado o padrão do parecer.

E a densidade foi **medida**, não assumida (check 10, novo), com critério **dirigido pelo conteúdo** —
`linha <= alvo mais alto + 17px` (`py-2` = 16px + borda 1px):

| Tela | Linha em 1280 | Alvo mais alto | Teto | Alvos |
|---|---|---|---|---|
| Drive | 61px | 44px | 61px | 2 |
| Usuários | 49px | 32px | 49px | 3 |
| Grupos | 49px | 32px | 49px | 1 |
| Documentos | 61px | 44px | 61px | 2 |
| Pastas | 61px | 44px | 61px | 2 |

**Nenhuma linha inflada.** `min-h-[32px]` → `min-h-8` são os mesmos 32px em 1280: a densidade desktop **não
mudou**. Os 61px do Drive vêm do gatilho do menu de linha, `min-h-11` **plano** desde a rodada 1 — pré-existente,
não desta rodada. Um alvo **plano** de 44px passaria o check de 44×44 e reprovaria aqui, com 61px em **toda**
listagem (+25% de altura por página). É por isso que o padrão tem breakpoint.

### O piso travado por teste

`dataTableCompact.spec.ts`, bloco novo `listing row targets carry the shared 44px floor (UX-B83-P1-06)`, 13 testes:
- a constante declara 44/44 em 375 e 32/32 em 1280, **em pixels** (um parser Tailwind), não comparando strings —
  um token pode ser redefinido no `tailwind.config.js` e um teste de string continuaria verde com o alvo menor;
- para cada uma das 6 listagens, em 375: **todo** `button, a` dentro de um `row-card` com `min-height >= 44` **e**
  `min-width >= 44`;
- para cada uma, em 1280: todo `button, a` dentro de um `data-row` com `min >= 32` nos dois eixos.

O conjunto medido é **o mesmo que o harness mede**, então a próxima linha nova falha no `npm test` e não no
próximo harness. **Provado por mutação:** removida a classe de um único botão de `UserListView` →
```
UserListView: alvo de listagem abaixo de 44x44 — "Bloquear: Ana": min-height=32 (piso 44) e
min-width=não declarado (piso 44) em class="inline-flex min-h-[32px] items-center gap-1 …"
```

### O check 8 do harness: PASS

`nenhum alvo abaixo de 44x44 em 375 nas 6 telas com listagem` — 0 alvos. Medido: `Abrir: Raiz 44×44`,
`Editar 65×44`, `Bloquear 86×44`, `Remover 85×44`, `members 44×44` (era 38×32), `Excluir 71×44`. O critério não
foi afrouxado; o que mudou foi o CSS.

### `spilling === []` preservado nas 6 telas com listagem (critério 2)

Check 11 PASS. O alvo maior **não** empurrou nada: a célula de ação já fazia wrap (`[&>*]:flex-wrap`, correção da
rodada 1) e só 2 dos 17 alvos realmente cresceram (o nome da pasta, 25×20 → 44×44, e o `members`, 38×32 → 44×44) —
os outros 13 já eram ≥65px de largura. O card-linha **não regrediu**: check 6 (alvos dentro da viewport) e check 8
(visibilidade ao toque) seguem PASS.

## 🟡-1 — a recusa determinística da busca não oferece mais retry

`useDriveBrowse.ts:246`: `failure.key === null ? null : failure.key === 'drive.loadError' ? 'drive.searchError' : failure.key`.

**Quem mentia: o código, não o comentário.** O comentário em `BrowseView.vue:275-276` afirmava *"a search that
cannot be repeated would not [offer the retry]"* — essa era a **intenção**, e o código fazia o contrário nas duas
rodadas em que o comentário esteve lá. O comentário foi corrigido para registrar isso explicitamente; o código é
que mudou.

**Teste unitário (4):** `it.each` sobre 403, 404 e `ROOT_REPAIR_REQUIRED` — o banner existe, traz a chave
determinística (`browse.errors.noAccess` / `browse.errors.rootRepair`), **não** traz `drive.searchError`,
`drive-search-retry` **ausente**, o erro de listagem **ausente**, e o empty continua lá. Falharam 3 antes da
correção (`expected 'Não foi possível concluir a busca no …' to contain 'Item indisponível…'`). O quarto fixa o
outro lado: um 503 transiente **continua** com `drive.searchError` e com retry.

**Prova no browser (check 21, novo):** 403 injetado no `GET /documents/filter` →
```
searchError=true drive-search-retry=false listError=false;
texto="Item indisponível. Ele pode não existir ou você não ter acesso a ele. Volte ao Drive ou peça acesso a um administrador."
```

**Resíduo declarado:** um `ROOT_REPAIR_REQUIRED` na busca agora mostra a copy de provimento **sem** o botão de
escalonar (o banner de busca só conhece `retry`). Isso é *melhor* que a alternativa anterior — uma copy que
declara a raiz faltando com um "Tentar novamente" que repete o mesmo 503 — mas é uma saída sem ação. Fica para o
parecer decidir se o banner de busca ganha escalate. **Não** foi blessingado por teste: o caso do
`ROOT_REPAIR_REQUIRED` afirma a chave e a ausência de retry, não a copy.

## 🟡-2 — o C1 no browser, com o empty renderizando

**A premissa podia ser montada, e foi montada.** O cenário agora roda numa listagem **vazia de verdade**: o harness
cria uma pasta dentro da pasta raiz e abre essa pasta, que não tem filhos nem documentos. Check 17 (novo) afirma a
premissa **antes** de ela ser usada, e reprova se não montar — para que o check de C1 não possa passar por vacuidade.

Check 18 (o C1) agora mede o que afirmava:
```
listagemVaziaAntes=true  emptyPresent=true  emptyHintPresent=true
depoisDaBuscaQueFalhou: searchError=true, listError=false, ctaDisabled=false,
                        ctaDescribedBy=null, reasonPresent=false, emptyPresent=true, searchRetry=true
```
Ou seja: **o empty continua lá** depois de uma busca que falhou — o defeito nº 2 de C1, agora observável no
browser e não só em teste unitário. A **frase do relatório muda** porque a evidência mudou: a rodada 2 afirmava
"quatro defeitos medidos" e este era o único que não tinha prova no browser. Não precisou ser reescrita: foi
medido.

**O que a montagem revelou (e é um achado, não uma gambiarra).** Para montar o cenário foi preciso descobrir
**por que** a pasta criada pela UI nunca aparecia na tela. `GET /folders/tree?depth=1` responde com o nó raiz e
`children: []` — e `depth=2` e `depth=3` devolvem exatamente o mesmo. Uma pasta criada na tela inicial do Drive
**não é alcançável a partir da tela inicial do Drive**; só aparece um nível abaixo. Medido pela API real: o POST
responde 201 com `parentId` correto, e `GET /folders/{raizId}/children` devolve a pasta. **Relatado, não
corrigido** — é backend, e este batch não muda backend.

## 🟡-3 — a copy de recovery de `acl.errors.forbidden` travada

`AclPanel.spec.ts`, 1 teste. Trava as três coisas que podiam regredir em silêncio:
- a classe é `orient` (repetir a escrita recusada não resolve), logo a mensagem **tem** de carregar o recovery;
- a ação aparece **nos dois locales, na língua de cada um**: `Peça gestão a um administrador` / `Ask an administrator`;
- `en-US ≠ pt-BR`, e o en-US não contém a palavra da fonte.

**Não é teste de paridade de chaves** — as duas chaves já existiam, e nunca foi esse o risco. E trava a regressão
literal do P3-05: `expect(pt).not.toBe('Você não tem gestão sobre este item.')`.

**Provado por mutação** (o teste passa no código atual, então precisou ser provado que morde):
- pt-BR revertido para a frase antiga → `expected 'Você não tem gestão sobre este item.' to contain 'Peça gestão a um administrador'`
- en-US substituído pelo texto pt-BR → `expected 'Você não tem gestão sobre este item. …' to contain 'Ask an administrator'`

## 🟢-1 — `currentId` limpo no `catch`

`useDriveBrowse.ts:216`. `load()` faz `currentId = target` **antes** do request, e o `catch` não limpava: uma pasta
que falhou continuava anunciando estar aberta. Inofensivo porque todo consumidor sensível é gateado por
`loadFailed`; limpar fecha a classe inteira.

**Um cuidado que o item trazia junto:** `reload()` lia `currentId`. Limpar sem mais nada faria "Tentar novamente"
numa pasta que falhou recarregar a **raiz** em vez da pasta. Então `load` passou a guardar o id **tentado** num
`lastAttemptedId` local, e é ele que `reload()` usa. Comportamento do retry **inalterado** — e o check 16 (retry
repete o mesmo GET) segue PASS. 2 testes: o `catch` limpa, e o caminho saudável preserva o id.

## 🟢-2 — `noListing` contado à parte no check de layout

Check 11 (P2-07) agora reporta o denominador real:
```
telas MEDIDAS (com listagem)=6/7 [Drive, Usuários, Grupos, Tipos, Documentos, Pastas];
telas SEM LISTAGEM para este papel, fora do critério (1): Empresas (Nada por aqui ainda / O conteúdo do painel aparecerá em breve.)
```
O veredito é sobre as telas **medidas**; `/empresas` é relatado como o que é — uma rota que este papel não lê, não
uma tela que passou.

## Corrigido de passagem: dois checks que mediam nada

Encontrados enquanto se montava o cenário do 🟡-2, e corrigidos porque um check que não pode falhar é pior que
ausência de check:

1. **Check 2 ("Pasta criada pela UI") era um PASS impossível.** `.first()` sobre `drive-menu-*` pegava a linha da
   **raiz**, que existe sempre; a asserção `Boolean(folderId)` passaria mesmo se a criação tivesse falhado. E
   falhava: a pasta não aparecia em lugar nenhum da tela. O claim agora diz o que mede
   (*"Pasta raiz do tenant disponível como alvo do painel de permissões"*), com o motivo no detalhe, e o **check 3
   (novo)** prova a criação onde ela de fato aparece.
2. **`openPanel` fazia `throw`.** Uma linha inalcançável abortava o processo antes do `RESULTS.json` ser escrito:
   uma falha custava **todos** os checks restantes. Agora devolve `null` com o diagnóstico (testids da página, url,
   cabeça do body) e cada check consumidor reprova com o culpado nomeado.

E um que o próprio batch criou: o check de densidade **primeira versão** filtrava por
`parseInt("Usuários=49px(alvo 32px)")` — que é `NaN`, e `NaN > 48` é `false`. Ele **PASSOU reportando 61px**. O
critério agora carrega valores numéricos e filtra sobre eles; a lição está no Brain (nota 24).

## Verificação

### H1 — suíte completa
`npm run test:run` → **851 passed / 851, 0 failed, 100 arquivos**. `npm run build` → limpo
(`vue-tsc --noEmit` + `vite build`, 4.62s). As 4 classes Tailwind novas (`min-h-11`, `min-w-11`, `md:min-h-8`,
`md:min-w-8`) foram conferidas no **CSS de produção**: o binding dinâmico a partir de uma constante em `.ts` é
visto pelo JIT, e a navbar não carrega nada que não exista.

### H3 — harness (real)
Backend `:8081` real, Postgres real, build de produção servido em `:5176`. **24/24.** Screenshots em
`.spec/frontend/acl-panel/harness/b7-3-ux-b/`.

Nenhuma falha declarada, nenhum critério afrouxado, nenhum item pré-existente folded into green.

### H5 — encerramento limpo
`run-b7-3-ux-b.mjs` rodou até o fim nesta rodada (exit 0, sem o SIGKILL do reaper). Órfãos limpos **por PID**,
conferindo o dono por `cwd`, evidência em `port-evidence.txt`:

```
:8081 pid=237802 owner=…/atlas-ecm/.spec/…/harness-server.mjs   -> OURS, killed
:8081 pid=238142 owner=…/atlas-ecm/backend/bootstrap/target/classes -> OURS, killed
:5176 já estava livre
AFTER: :8081 free  :5176 free
:8080 pid=170221 cwd=/home/joao/fusionlf/wsProjeto/hive/backend   -> NOT OURS, left running
```

`:8080` é do **`~/wsProjeto/hive`**: conferido por `cwd` e **não tocado**. Nenhum `pkill -f` foi usado.

## Mudança de ambiente (reportada, não escondida) — e um incidente

**O `postgres` de `:5432` foi removido do Docker no meio desta rodada.** Não por este batch. Ele pertencia a
`/opt/programas/docker/docker-compose-vetor.yml` (não é deste repo) e carregava as 25 migrations que o runner
usava desde a rodada 1. A rodada seguinte **morreu** com `relação "folders" não existe` em **14 das 21** chamadas
de `/folders/tree`, e o sintoma no browser era `ROOT_REPAIR_REQUIRED` numa tela cujo banco estava de pé duas
rodadas antes — ou seja, o mapeamento estava certo e a causa era uma tabela que não existia. Vale a lição: um
`ROOT_REPAIR_REQUIRED` é um sintoma que mente sobre a causa.

A porta `:5432` foi em seguida tomada por um **PostgreSQL 9.4 nativo** que alguém abriu no DBeaver, sem schema do
Atlas. Um harness que mede um schema que não é dele não é um harness.

**Correção:** a instância do harness passou a ser a do **próprio projeto**, isolada, com o
`docker/docker-compose-postgresql.yml` deste repo e as **25 migrations aplicadas pelo boot do Flyway**
(`select count(*) from flyway_schema_history where success` = **25**, conferido). Publicada em **`:5434`** porque
`:5432` está ocupada por um banco que não é nosso e `:5433` continua **proibido** (volume de 6 migrations de um
build antigo, recusado por checksum). O motivo está em comentário no próprio `run-b7-3-ux-b.mjs`.
**Nenhuma migration foi tocada, nenhum `flyway repair`, nenhuma mudança de backend** — só *qual instância o harness
fala*.

O container `atlas-ecm-postgres-uxb` (projeto compose `atlasb73ux`, volume novo) fica **de pé** para a próxima
rodada do harness; declarado aqui para que ninguém estranhe a porta.

## Fora de escopo, deliberadamente

- **Nenhuma mudança de backend, migration ou contrato de API.** O `tree?depth=1` que não expande fica relatado.
- **Nenhum item aprovado reaberto.** P1-01/02/03/04/10, P2-02, C1, C2, C3 e 🟡-1..8 mantêm comportamento; o P1-10
  ganhou **mais** asserções, nunca menos. As 13 asserções novas de P1-06 e as 4 de 🟡-1 são **novas**, nenhuma
  expectativa existente foi trocada.
- **`npm run lint` não é executável** — `eslint` não está instalado e **não foi instalado**
  (`TD-ACL-B73-01`). Reportado, não contornado.
- **Brain MCP em 410** durante toda a rodada. Sem loop de retry. Sete lições (22–26, mais as 16–21 herdadas) em
  `.spec/frontend/acl-panel/brain-pending-b7ux-b.md` para replay.
- **`workflow-state.json`, `JIRA_BOARD.md`, `DESIGN.md`, `.agents/rules/` e `.spec/tech-debts/` não editados.**

### Alvo abaixo de 44px observado e **não** corrigido (declarado)

O botão `×` de remoção de tag de filtro (`filter-tag-remove`, `h-5 w-5` = **20×20** em `UserListView`,
`GroupListView`, `TypesListView`, `CompanyListView`, `DocListView`) está abaixo do piso. Não é alvo de **ação de
listagem** — é chrome de filtro, fora do conjunto que o harness mede e fora do P1-06 tal como enumerado — e é
exatamente a categoria de `TD-ACL-B73-08` (36px), que o parecer deixou de fora de propósito. **Não corrigido**,
porque a decisão é do parecer, e este batch não tem autoridade para ampliá-lo. Registrado aqui para o dono.
