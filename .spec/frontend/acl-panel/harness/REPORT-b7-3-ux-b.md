# B7.3-UX-B — RELATÓRIO (rodada 2: C1, C2, C3 e os 🟡 de mais peso)

> 2ª rodada. O **código** da 1ª rodada (P1-01/02/03/04/10, P2-02) foi **aprovado** e **não foi
> reaberto**: nenhuma linha dos itens aprovados mudou de comportamento, e as contagens de baseline
> (813 testes / 100 arquivos) são o ponto de partida declarado aqui. O que faltava era fechar os três
> 🔴, os 🟡 de mais peso, e o artefato de relatório.
> Fonte de verdade visual: `.spec/frontend/acl-panel/UX-PARECER-B8.3.md` (vinculante).
> **Nenhum arquivo de backend, migration ou contrato de API foi alterado.** Nenhum teste removido,
> afrouxado ou pulado. Nenhum `@ts-ignore`.

## Contagens reais (derivadas, não declaradas)

| | Baseline (1ª rodada, aprovada) | Agora | Delta |
|---|---|---|---|
| Testes | 813 | **831** | **+18** |
| Arquivos de teste | 100 | **100** | **+0** |
| Falhas | 0 | **0** | — |
| `npm run build` | limpo | **limpo** | `vue-tsc --noEmit` + `vite build` |
| Harness (Playwright, real) | 16/17 | **19/20** | +3 checks (C1×2, C3) + P2-07 reescrito; **1 FAIL honesto** (P1-06, nomeado) |

Derivação: `npx vitest run --reporter=json --outputFile` → contagem por arquivo **somada**, não
declarada. A soma fecha em 831 e o número de arquivos com teste é 100, conferido no mesmo JSON.

A decomposição dos +18 (por rótulo explícito do batch dentro de cada spec, verificável com `grep`):

| Arquivo | Antes | Agora | Δ | Rótulo |
|---|---|---|---|---|
| `BrowseViewListingState.spec.ts` | 13 | 24 | **+11** | `C1` (3) + `C3` (6) + `C2` (2) |
| `AclPanel.spec.ts` | 77 | 84 | **+7** | 🟡-2: novo `describe` (6) + o teste de retry trocado por 2 (+1) |
| `driveErrors.spec.ts` | 15 | 15 | **0** | 🟡-4 reescreveu a derivação, não a contagem |
| **Total** | | | **+18** | 813 + 18 = 831 ✔ |

> Limitação declarada (mesma do A): `frontend/src/modules/{acl,drive}/` e `src/lib/errorRecovery.ts`
> estão **untracked** de batches anteriores, então o diff do git **não** isola o antes/depois. A
> atribuição acima é por rótulo, não por diff. Onde não há rótulo, nada foi atribuído.

## Prova de que cada teste novo falha antes

Nenhum teste foi escrito depois do código. Cada um foi revertido contra a implementação anterior e
observado falhar:

| Teste | Reversão aplicada | Falhas observadas |
|---|---|---|
| C1 (`searchGlobal` escreve em `listError`) | o `catch` da busca volta a escrever no erro de listagem | **2** (`C1` empty+CTA, `C1` recovery) |
| C3 (guarda de `onDrop` + `:disabled` do upload removidas) | `if (loadFailed) return` e `loadFailed \|\|` revertidos | **3** (drop na raiz, pasta que falha, upload na pasta) |
| C2 (contrato de classe da toolbar) | `flex-wrap` removido do `drive-toolbar` | **2** |
| 🟡-2 (painel) | `v-if="errorRecovery === 'retry'"` → `v-if="true"` no `acl-retry` | **7** |
| 🟡-4 (derivação das chaves) | `browse.errors.brandNewUnmapped` adicionada ao catálogo | **2** |

## 🔴 C1 — `drive.error` era compartilhado entre listagem e busca global

**Causa.** `useDriveBrowse` tinha um `ref` só. `load()` escrevia nele e limpava no início; `searchGlobal`
escrevia nele e **não** limpava no sucesso. `BrowseView.loadFailed` derivava desse ref.

**Correção.** `listError` e `searchError` separados; `loadFailed`, `listRecovery` e a supressão do empty
derivam **só** de `listError`; `searchGlobal` limpa `searchError` na entrada e no sucesso, e
`clearGlobal` também.

**Quatro defeitos medidos, todos fechados:**

1. Uma busca global 5xx **desarmava "Nova pasta"** num Drive carregado, com o motivo *"A criação fica
   disponível quando o Drive carregar. Resolva o erro acima"* — afirmação que a própria tela acabara de
   refutar. → `drive-new-folder` habilitada, sem `aria-describedby`, sem o motivo.
2. O **empty sumia** porque uma busca falhou. → O empty continua convidando.
3. O erro **grudava**: buscar de novo com sucesso não limpava, e a tela ficava em erro até navegar.
   → `searchError` limpo; a tela volta ao normal sem trocar de rota.
4. **Resíduo encontrado pelo harness e corrigido nesta rodada:** separar os refs não bastava, porque a
   *mensagem* também é estado. O `searchGlobal` reusava `drive.loadError`, cuja copy é *"Não foi
   possível carregar o Drive"* — medido em `RESULTS.json` num Drive saudável. Adicionado
   `drive.searchError` ("Não foi possível concluir a busca no Drive. O conteúdo desta pasta continua
   carregado."), com recovery `retry` lido da tabela. Um teste afirma
   `not.toContain(t('drive.loadError'))` para travar a conflação.

**Harness:** checks **16** e **17** (novos). PASS.

## 🔴 C2 — o CTA primário do Drive estava clipado em 375, e o check era fraco

**Causa.** `drive-toolbar` era `flex h-[52px] items-center gap-2` — sem wrap, altura fixa — dentro de uma
section `overflow-hidden`, com seis controles. `drive-new-folder` media `right=444` numa viewport de 375.

**Por que o check anterior passou.** `documentScrollsSideways` era `false`, e isso é **consequência** da
clipagem, não ausência dela: um elemento transbordando dentro de `overflow-hidden` é cortado, não
rolável. O `.mjs` já avaliava `spilling` nomeando o culpado — o check é que não lia.

**Correção (duas camadas).**
1. **Layout** — o P2-07 do parecer, literalmente: `flex-wrap` + `min-h-11 md:h-[52px] md:flex-nowrap`
   + `h-11 text-base md:h-7 md:text-[13px]` em todos os controles, e `hidden flex-1 md:block` no
   espaçador.
2. **Critério** — o check 9 foi reescrito para assertar **`spilling === []`** em todas as telas com
   listagem, com o motivo do padrão no detalhe do FAIL.

**Medido:** `spilling: []` em **7/7** telas (`/drive`, `/users`, `/groups`, `/types`, `/documents`,
`/folders`, `/companies`). Check 9 PASS. O check 6 (alvos dentro da viewport) segue PASS, e o check 19
(overflow dentro do modal) também — a mudança de layout é compartilhada e não regrediu o gate P2-12.

## 🔴 C3 — em falha de carga, "Enviar arquivo" e o drop zone continuavam vivos

**Causa.** Duas metades. O botão tinha `:disabled="!drive.currentId.value"`, e `load()` faz
`currentId = target` **antes** do request e **não** limpa no `catch` — então navegar *para dentro* de
uma pasta que falha é o caminho em que o id sobrevive à falha. E `onDrop` não tinha guarda nenhuma.

**Correção.** `:disabled="loadFailed || !drive.currentId.value"` + guarda em `onDrop`
(`event.preventDefault()` primeiro, para o browser nunca navegar para o arquivo) + `openUpload()`
guardado + `aria-describedby="drive-upload-reason"` apontando para o **mesmo** motivo, com `title`
correto para cada um dos dois estados.

**Medido (check 13, novo):** `uploadDisabled=true uploadDescribedby=drive-upload-reason
uploadMotivo="A criação fica disponível quando o Drive carregar. Resolva o erro acima para continuar.";
dropDespachado=true POSTs=0 dialogoAberto=false`.

**Testes:** 6 (o caso de raiz **e** o de pasta, porque no de raiz `currentId` é null e o teste passaria
por vacuidade; mais o caso saudável, para provar que a guarda não custou o caminho que o drop zone
existe para servir).

## 🟡 de mais peso

### 🟡-2 — `orient` implementado no painel (era o critério do P1-10, não P2)

`AclPanel` agora lê `recoveryForErrorKey(panel.error.value)`: retry só onde repetir resolve, escalate
onde a falha é da plataforma, e **`noAccess` sem retry nenhum**, com o controle `acl-back` ("Voltar ao
Drive") — a única saída de um item cuja existência é deliberadamente desconhecida.

Os **2 testes** que exigiam `acl-retry` foram **atualizados com o motivo**, não afrouxados: o critério
mudou do controle para *a ação que o estado merece*, e o estado não mudou. Ambos agora derivam a
expectativa do **mapper real + tabela real** (`mapAclErrorCode(toAclError(...))` →
`recoveryForErrorKey`), para que as duas metades não possam concordar por um bug compartilhado.

**Medido (check 18):** `orient→sem retry=true com saída=true; controles=["Voltar ao Drive"]`, e
`idêntico(1280)=true idêntico(375)=true` — o anti-oracle continua renders a mesma string no mesmo nó.
O estado anti-oracle deixa de estar bloqueado para aprovação visual.

### 🟡-1 — `BrowseView` importava a classe de revelação, não a reescrevia

`useRowActionRevealClass()` substitui as classes escritas à mão em `BrowseView.vue:70-72`. A afirmação do
docstring de `dataTableCompact.ts:35-36` — *"as duas variantes vivem aqui para que as seis listagens
não divirjam"* — era **falsa** para o 6º consumidor, que era exatamente o que o harness pegou. Agora é
verdadeira, e o teste existente (`P1-01 — o layout largo mantém a revelação por hover`) continua verde
sem alteração: a string é a mesma, com a ordem dos tokens diferente.

### 🟡-3 — `acl.errors.forbidden` era `orient` sem orientar → **P3-05 FECHADO**

Decisão: **corrigir a copy**, não deixar o item aberto. Um `orient` cuja mensagem não diz o que fazer é
um `orient` que não orienta — a tabela e a copy tinham que concordar.

- pt-BR: *"Você não tem gestão sobre este item. **Peça gestão a um administrador para alterar as
  permissões.**"*
- en-US: *"You do not manage this item. **Ask an administrator for management to change these
  permissions.**"*

A segunda frase só orienta; a primeira declarava um fato.

### 🟡-4 — `driveErrors.spec.ts` derivava 5 chaves à mão

Agora deriva de `ptBR`, como o lado ACL já fazia: `drive.*Error` (a convenção que o namespace já
segue) + todas as chaves de `browse.errors`. Um `browse.errors.*` novo passa a ser detectado — provado
adicionando `brandNewUnmapped` ao catálogo e vendo o teste falhar.

### 🟡-5 — P2-10 do `DESIGN.md` já está feito; sobra um ponteiro stale

**Não reaberto.** `DESIGN.md:59-71` já carrega a doutrina de anúncio único (DEC-A11Y-04 emendado em
B8.3) e o `GrantFormModal.vue` está **conforme** (P1-07 corrigido): um `aria-live="polite"` em
`grant-modal-live:279`, todo o resto `role="note"`, nenhum `role="alert"`. O único resíduo é o ponteiro.

**Texto exato a trocar** (orchestrator edita — este batch não toca em `DESIGN.md`):

- **Linha 70-71, atual:**
  ``  Aplicar em `AclPanel.vue` (já conforme), `GrantFormModal.vue` (divergente —
  ver `UX-B83-P1-07`), `BrowseView.vue` e demais telas de erro. ``
- **Substituir por:**
  ``  Aplicar em `AclPanel.vue` (já conforme), `GrantFormModal.vue` (já conforme —
  P1-07 corrigido), `BrowseView.vue` (já conforme — erros de listagem e de busca
  em nós `role="alert"` separados, com `role="note"` para os motivos) e demais
  telas de erro. ``

### 🟡-6 — `TD-ACL-B73-09` aponta para linha stale; o débito é real

O débito **subsiste** (o segundo destino de anúncio na paginação continua lá), só a coordenada mudou.
Coordenadas conferidas hoje:

| Onde o registro diz | Onde está agora |
|---|---|
| `BaseDataTable.vue:102` | **`BaseDataTable.vue:188`** (`<p … aria-live="polite">{{ pageInfo }}</p>`) |
| `Pagination.vue:42` | `Pagination.vue:42` ✔ (ainda certo) |
| `FilterTags.vue:90` | `FilterTags.vue:90` ✔ (ainda certo) |

**Texto exato a trocar** na coluna "Onde" da linha `TD-ACL-B73-09` de
`.spec/tech-debts/acl-secure-by-default/TASKS.md:171`:

- **Atual:** `` `src/components/ui/BaseDataTable.vue:102`; `Pagination.vue:42`; `FilterTags.vue:90` ``
- **Substituir por:** `` `src/components/ui/BaseDataTable.vue:188`; `Pagination.vue:42`; `FilterTags.vue:90` ``

E no corpo da mesma linha, `` de `BaseDataTable.vue:102` `` → `` de `BaseDataTable.vue:188` ``.

O item **não** foi corrigido: a decisão ("ou remove, ou `aria-live=off`+`role=note`, ou o P1-07 ganha
exceção") é do parecer, e este batch não tem autoridade para escolhê-la.

### 🟡-7 — este relatório

Padrão do Anexo B / H5.3 de `.agents/rules/harness-continuous.md`.

### 🟡-8 — `/empresas` nunca foi verificado em browser: **lacuna declarada**

`CompanyListView.vue:319` recebeu a mudança de 🟡-1 (é o 6º sítio de revelação) e **não** foi verificado
em browser, porque o harness navega com um **admin de tenant** e `/empresas` responde
`noListing` para esse papel — "Nada por aqui ainda / O conteúdo do painel aparecerá em breve".

**Motivo:** não há login de **platform admin** disponível no harness. O runner se registra pela API
como admin de tenant, e o `PLATFORM_ADMIN` exigiria um seed de plataforma que este batch não pode
criar (seria mudança de backend/seed).

**Mitigação aplicada:** a mudança em `CompanyListView.vue` é **a mesma** que o harness mediu nas outras
cinco listagens com `useRowActionRevealClass()` importado do mesmo módulo, e `CompanyListView.spec.ts`
cobre a classe nos dois breakpoints. Então o risco é baixo — mas **é uma inferência, não uma medição**,
e fica declarado como tal. **Dono:** orchestrator, com um harness rodado como platform admin.

## Verificação

### H1 — suíte completa
`npm run test:run` → **831 passed / 831, 0 failed, 100 arquivos**. `npm run build` → limpo.

### H3 — harness (real)
Backend `:8081` real, Postgres real, build de produção servido em `:5176`. **19/20.** Screenshots em
`.spec/frontend/acl-panel/harness/b7-3-ux-b/`.

O **único FAIL é o P1-06**, nomeado e pré-existente: alvos de 25×20 a 86×32 em `/usuarios`, `/grupos` e
no "Abrir: Raiz". Todos **alcançáveis e visíveis** (checks 6 e 7 medem isso separadamente), então a
ação existe e pode ser usada — o tamanho é o item P1-06 do parecer, de outro batch. O critério **não**
foi afrouxado.

### H5 — encerramento limpo
`run-b7-3-ux-b.mjs` foi SIGKILLado pelo reaper (exit 137) — o padrão já reconfirmado 4×, com stdout
piped. Os 20 checks completaram e o `RESULTS.json` foi escrito. Órfãos limpos **por PID**, conferindo
o dono por `/proc/<pid>/cwd`:

```
pid=177501 :8081 cwd=/home/joao/fusionlf/wsProjeto/atlas-ecm           -> OURS, killed
pid=177728 :8081 cwd=…/atlas-ecm/backend/bootstrap                     -> OURS, killed
:8081 free  :5176 free
:8080 pid=170221 cwd=/home/joao/fusionlf/wsProjeto/hive/backend        -> NOT OURS, left running
:5173 pid=166030 cwd=/home/joao/fusionlf/wsProjeto/hive/frontend       -> NOT OURS, left running
```

`:8080` e `:5173` são do **`~/wsProjeto/hive`**, não deste projeto: conferidos por `cwd` e **não
tocados**. Nenhum `pkill -f` foi usado.

## Mudança de ambiente (reportada, não escondida)

O runner apontava para `localhost:5433`, que é o container `atlas-pg16`. O volume dele tem um banco de
**6 migrations** de um build antigo, e o Flyway recusa com *checksum mismatch* em `20260907001`. O
container `postgres` em **5432** tem as **25 migrations** e valida.

Corrigi **apenas a URL do datasource que o runner injeta** (`:27` de `run-b7-3-ux-b.mjs`), com o motivo
em comentário no próprio arquivo. **Nenhuma migration foi tocada, nenhum `flyway repair`, nenhuma
mudança de backend.** Sem isso o harness não mede este código — mediria um schema obsoleto.

> O Brain tinha "Postgres do Atlas em `localhost:5433`" (`brain-pending-b7ux.md:100`). É informação de
> ambiente e envelheceu. Registrado como nota 21.

## Fora de escopo, deliberadamente

- **Nenhuma mudança de backend, migration ou contrato de API.**
- **Nenhum item aprovado reaberto.** P1-01/02/03/04/10 e P2-02 mantêm comportamento; o P1-10 ganhou
  **mais** uma asserção (o `orient` sem retry), nunca menos.
- **`npm run lint` não é executável** — `eslint` não está instalado e **não foi instalado**, conforme a
  instrução. Reportado, não contornado.
- **Brain MCP em 410** durante toda a rodada. Sem loop de retry. Seis lições (16–21) em
  `.spec/frontend/acl-panel/brain-pending-b7ux-b.md` para replay.
- **`workflow-state.json`, `JIRA_BOARD.md`, `DESIGN.md` e `.agents/rules/` não editados.** As mudanças
  de `DESIGN.md` e `TASKS.md` estão registradas acima como **texto exato a trocar**, para o orchestrator
  aplicar.
