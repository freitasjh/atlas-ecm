# B7.3-UX-A — RELATÓRIO (rodada 2: evidência e robustez)

> 2ª rodada. O **código** da 1ª rodada foi aprovado; o que faltava era **evidência** e **robustez**.
> Fonte de verdade visual: `.spec/frontend/acl-panel/UX-PARECER-B8.3.md` (vinculante). Bug doc:
> `.spec/bugs/acl-escape-nested-trap/TASKS.md`. **Nenhum arquivo de backend, migration ou contrato de
> API foi alterado.** Nenhum teste removido, afrouxado ou pulado.

## Contagens reais (derivadas, não declaradas)

| | 1ª rodada | Agora | Delta |
|---|---|---|---|
| Testes | 737 | **745** | **+8** |
| Arquivos de teste | 92 | **93** | **+1** (`AclLiveRegion.spec.ts`) |
| Falhas | 0 | **0** | — |
| `npm run build` | limpo | **limpo** | `vue-tsc --noEmit` + `vite build` |
| Harness (Playwright, real) | 17/17 | **17/18** | 1 check novo (gate P2-12) + 3 checks corrigidos; **1 FAIL honesto** (P1-01) |

Derivação: `npx vitest run --reporter=json` → contagem por arquivo somada, não declarada. 745 = soma dos
93 arquivos. As 8 adições desta rodada: **+3** em `AclPanelLayering.spec.ts` (9→12) e **+5** no novo
`AclLiveRegion.spec.ts`.

## Correção do breakdown da 1ª rodada (A-4)

A tabela da 1ª rodada declarava +27 e decompunha em 9 + 5 + 9 + 2 + 1 = **26**. O total estava certo;
a decomposição não. O arquivo subdeclarado é **`GrantFormModal.spec.ts`: +10, não +9**.

O teste faltante é `keeps interactive targets at 44px or more (B7.3-UX-A P1-06)`
(`GrantFormModal.spec.ts:342`), que vive **dentro de um `describe` pré-existente** de acessibilidade, e
não em um `describe` rotulado com o batch — por isso a contagem por rótulo o perdeu. Aritmética
fechada: 9 + 5 + **10** + 2 + 1 = **27**.

> Limitação declarada: os diretórios `acl/`, `drive/` e `useFocusTrap.ts` já estavam **untracked** de
> batches anteriores, então o diff do git **não** isola o antes/depois. A atribuição acima é por
> **rótulo explícito do batch dentro de cada arquivo**, verificável com `grep B7.3-UX-A`, e não por
> diff. Onde o rótulo não existe, nada foi atribuído — foi assim que o +1 ficou escondido.

## Item a item

### C-2 — gate P2-12: **CUMPRIDO nesta rodada**

O gate que faltava era o **P2-12**, não o P2-11 (que a 1ª rodada listou como ressalva de aprovação
provisória — são coisas diferentes: P2-11 é `en-US` não renderizado, P2-12 é a captura).

- `b7-3-ux-a.mjs` check **17**: abre o modal em 375×800, clica **"Toda a empresa"**, e produz
  `vp-375x800-acl-grant-everyone-warning.png` — a **captura nomeada** que o parecer declara gate de
  qualquer aprovação visual. Ela **existia**; verificada a olho, não só por número.
- **1 asserção de overflow** nesse estado, e ela é mais do que "o modal cabe": o cartão é trazido para
  a viewport com `scrollIntoView` (a corpo do diálogo é `max-h-[60vh]`, medir a frio só provaria que
  existe dobra) e então se exige, **todo** o conjunto:
  `cardPresente` ∧ `modalNãoEstouraDireita` ∧ `cardNãoEstouraDireita` ∧ `documentoNãoRolaNaHorizontal`
  ∧ `nenhumElementoDentroDoModalComRight > viewport` ∧ `cardInteiroDentroDaViewport`
  ∧ `alvoDaConfirmação ≥ 44px e dentro da viewport`.
- **Medido:** `card 341..567 (h=226)`, `cardRight=334` contra `viewport=375`, `overflow=0`,
  `paginaRolaNaHorizontal=false`, `alvoDaConfirmacao={h:44, w:271, dentroDaViewport:true}`.
- O alvo da confirmação entrou no critério porque é o controle sem o qual **não se salva**, e o
  checkbox de 16px é só o glifo — o alvo é o `<label>` que o embrulha. Passa em 44px, e agora isso é
  **medido na captura-gate**, não afirmada.
- Corrigida a conclusão do relatório: P2-12 deixa de ser pendência e passa a ser **cumprido**.

### A-1 — check #7 usava critério mais fraco, com seletor errado: **CORRIGIDO**

A 1ª rodada contava `document.querySelectorAll('[aria-live]')` e asseria `>= 1`. Isso erra dos dois
lados: `aria-live="off"` é o marcador explícito de "nunca anunciar" (o painel o usa na linha de status
da herança, `AclPanel.vue:392`) e **era contado como destino**; e `>= 1` aceita 4, 5, 40.

Agora o probe replica o seletor e o escopo do spec unitário (`AclPanelLayering.spec.ts:189-193`) e do
parecer: dentro de `[data-testid="grant-modal"]`,
`querySelectorAll('[aria-live]:not([aria-live="off"]), [role="alert"]')`, asserido `=== 1`.
O seletor do spec unitário também foi **endurecido** para incluir `[role="alert"]`, que antes não
entrava — os três não podem mais divergir.

- **Medido:** `dentro de grant-modal = 1 ["grant-modal-live"]`; `[role=alert]` no cartão EVERYONE =
  `null`. O que o critério fraco contaria: `[aria-live]=3`, dos quais **1** é `aria-live="off"`.
- **Achado novo, nomeado e não varrido para baixo do tapete:** na página inteira há **2** destinos, e
  o segundo está **fora** do diálogo — `<p aria-live="polite">` de informação de paginação, de
  `BaseDataTable.vue:102` (também `Pagination.vue:42`, `FilterTags.vue:90`). Não é do escopo do P1-07,
  cujo critério é do diálogo, e o componente compartilhado fala por conta própria enquanto um modal
  está aberto. Registrado como **`TD-ACL-B73-03`**; o check 7 imprime o nó por nome em vez de somar
  tudo e dizer "ok".

### A-2 — check #14 media alvos inalcançáveis e reportava PASS: **CORRIGIDO, e agora falha**

`getBoundingClientRect` devolve 44×44 mesmo com o container em clip horizontal: o elemento está fora
da tela. Um alvo grande e inalcançável é o pior dos dois, porque a asserção de tamanho passa e o
usuário continua sem alcançar o controle.

O check 14 agora mede, por alvo, `dentroDaViewport` **e** `alcancavel` (o que um toque no centro do
próprio alvo realmente acerta, via `elementFromPoint` — a mesma técnica que o check 13 já usava com
`noTopo` para a recusa). O critério é tamanho **E** alcance. **Nada foi afrouxado.**

- **Resultado: FAIL.** `tam=ok alcance=FALHA`; `viewport=375`; alvos com `left=505 right=549` e
  `left=557 right=601` ⇒ ambos com `dentroDaViewport=false`, `alcancavel=false`, `atingidoPor=null`.
  2 de 2 alvos inalcançáveis.
- O detalhe do check **declara o defeito em texto**: *"UX-B83-P1-01 (Ações fora da tela em 375)
  permanece **ABERTO, medido**. Alvo grande e inalcançável é o pior dos dois; o critério NÃO foi
  afrouxado."*
- Captura nova: `vp-375x800-acl-panel-actions-reachability.png`.

### A-3 — a armadilha `stubs: { Teleport: true }`: **ARMADILHA REMOVIDADA, não comentada**

A instrução previa duas saídas: remover o stub, ou comentá-lo na linha 38. A primeira era possível, e
melhor. O stub **não** era decorativo — 13 testes dependiam dele, porque `wrapper.find` **não alcança
conteúdo teleportado** nesta versão do VTU. A opção do comentário teria deixado a forja no lugar.

Removido, e os 13 pontos de uso passaram a consultar o documento real por helpers (`q`, `click`,
`setChecked`, `setInput`, `isPresent`, `textOf`, `attrOf`), no mesmo padrão de `GrantFormModal.spec.ts`.
**Os 77 testes de `AclPanel.spec.ts` passam contra o portal real** — nenhum foi afrouxado, nenhum foi
removido, e a hierarquia de DOM forjada deixou de existir. Comentário no lugar permanece, no
`mountPanel`, apontando para `AclPanelLayering.spec.ts`, agora nos **dois** arquivos (o cabeçalho do
layering dizia "AclPanel.spec.ts stubs it", o que deixou de ser verdade).

**Caso que faltava, adicionado:** `Esc` dentro de `[data-testid="confirm-dialog-panel"]` **não** emite
`close` do painel. É o **outro** caminho de overlay, e o que não usa `Teleport` — `ConfirmDialog.vue`
renderiza inline, como **irmão** de `acl-body`, não dentro dele. Verificado no DOM real antes de
escrever a asserção: diálogo fecha, `close` **não** emitido, painel de pé. A razão pela qual a
proteção funciona hoje é **posicional**, e o teste fixa isso: mover o diálogo para dentro de `acl-body`
— refactor aparentemente inofensivo — passa a falhar alto em vez de fazer um `Esc` fechar duas camadas.
Registrado como `TD-ACL-B73-04`.

### A-4 — ver acima. **CORRIGIDO**, com a origem do delta identificada.

### A-5 — `acl-saving` era um segundo destino vivo dentro de `acl-body`: **CORRIGIDO em produção**

`AclPanel.vue:419` tinha `<p v-if="panel.isSaving.value" aria-live="polite">`, somado ao `AclLiveRegion`
(`:427`) ⇒ **dois** `[aria-live]` reais durante um save. A invariante "exatamente 1 destino" só
passava porque `isSaving` era `false` em todos os casos exercitados: **o estado de saving não era
testado**, e a quebra estava esperando o próximo teste que exercitasse save.

- **Correção:** o `aria-live` saiu do parágrafo, que continua sendo texto legível; a mensagem passou
  para o **mesmo buffer de `announcement`**, via `watch` em `panel.isSaving`. Os três caminhos de
  escrita anunciam no settle (`saveGrants`, `toggleInheritance`, `removeGrant` — este último via
  `reportError`), então nada fica preso no buffer com "Salvando...". Regra **DEC-A11Y-05**, não item
  de parecer: por isso foi corrigido, não ticketizado.
- **2 casos novos**, um por caminho de overlay, em `AclPanelLayering.spec.ts`:
  remoção em voo atrás do `ConfirmDialog` (buffer do painel: 1 destino, e o texto falado é
  `acl.form.saving`) e save em voo atrás do formulário de permissão (região do painel some, o diálogo
  tem 1, e o texto falado é `acl.form.saving`).
- **Verificado RED:** reintroduzi o `aria-live` no parágrafo e os 2 casos falham
  (`expected true to be false`; `expected [ …(1) ] to have a length of +0 but got 1`). Restaurado, 12/12.
  Um teste que não falha quando o defeito volta não é guarda, é decorativo.

## 🟢 Itens baratos

**G-1 — `TD-ACL-B73-02` (ticket, não corrigido).** `GrantFormModal.vue:354` (busca) e `:424`
(identificador) em `h-9` = 36px, abaixo de 44px no caminho primário. A enumeração do parecer não os
lista, mas a intenção do item cobre. Ticket em `.spec/tech-debts/acl-secure-by-default/TASKS.md` com
arquivo:linha, critério de aceite e a ressalva de que é **alvo pequeno e alcançável**, não inacessível
— prioridade P2, não P1.

**G-4 — `aria-atomic` avaliado, aplicado, testado.** Adicionado `aria-atomic="true"` em
`AclLiveRegion.vue`. A região carrega **exatamente uma mensagem**, então "a região inteira" e "a
mensagem" são a mesma coisa, e `atomic` é o que garante a frase inteira em vez do pedaço que mudou.
O `limpar antes de gravar` **não** foi adotado, deliberadamente: acrescenta um tick de latência no
caminho do anúncio de save, que é justamente a regressão que a 1ª rodada quase introduziu, e o
`aria-atomic` já torna o caso da mensagem repetida uma propriedade do contrato em vez de depender de o
navegador tratar troca de nó como inserção. Coberto pelo novo `AclLiveRegion.spec.ts` (5 casos),
incluindo **a mesma mensagem duas vezes seguidas** (`:key` troca o nó, `atomic` garante a unidade) e o
histórico que não acumula.

## Arquivos alterados nesta rodada

**Produção (2)**
- `src/modules/acl/components/AclPanel.vue` — `acl-saving` sem `aria-live` próprio; `watch` de
  `isSaving` alimentando o buffer único
- `src/modules/acl/components/AclLiveRegion.vue` — `aria-atomic="true"`

**Testes (2)**
- `src/modules/acl/components/AclPanelLayering.spec.ts` — 9 → **12** (+`Esc` no `ConfirmDialog`, +2
  casos de escrita em voo); seletor do painel endurecido com `[role="alert"]`
- `src/modules/acl/components/AclLiveRegion.spec.ts` — **novo, 5**
- `src/modules/acl/components/AclPanel.spec.ts` — 77 (inalterado em número): `stubs: { Teleport: true }`
  removido, 13 pontos de uso passaram a consultar o portal real, comentário no lugar do stub

**Harness (1)** — `.spec/frontend/acl-panel/harness/b7-3-ux-a.mjs`: check 7 corrigido, check 14
corrigido, **check 17 novo** (gate P2-12) + `vp-375x800-acl-panel-actions-reachability.png`, check
antigo 17 renumerado para 18. 17 → 18 checks.

**Dívida (1)** — 3 itens novos em `.spec/tech-debts/acl-secure-by-default/TASKS.md`
(`TD-ACL-B73-02` alvos de 36px, `TD-ACL-B73-03` segundo destino da paginação, `TD-ACL-B73-04`
`ConfirmDialog` sem `Teleport`).

> O `git diff` **não** isola este batch: `src/modules/acl/` e `src/modules/drive/` já estavam
> **untracked** de batches anteriores. Nenhum arquivo de backend foi tocado.

## Harness — 17/18, e o 18º check é um check corrigido

Backend `:8081` real, Postgres `localhost:5433` real, build servido em `:5176`. **17/18.**

| # | Check | Resultado |
|---|---|---|
| 7 | destino único no diálogo (seletor e escopo do parecer) | PASS — `1 ["grant-modal-live"]`; 2 na página, o 2º nomeado |
| **14** | alvos ≥44×44 **e alcançáveis** em 375 | **FAIL — honesto.** 2/2 fora da viewport ⇒ **P1-01 ABERTO, medido** |
| **17** | **gate P2-12** — EVERYONE em 375, sem overflow, alvo ≥44px | PASS — captura nomeada produzida |
| 18 | console e rede fora das falhas injetadas | PASS — 0 respostas ≥400 fora da janela, 0 warns |

**Console/rede:** 0 erros e 0 respostas ≥400 fora da janela injetada. A única 4xx é o `400` do `PUT`
de recusa que o **teste provocou de propósito**.

**Verificado visualmente, não só por número:** a captura-gate mostra o cartão EVERYONE inteiro em
375×800, sem overflow horizontal, com a confirmação de 44px alcançável. A inspeção dessa captura é
o que levantou `TD-ACL-B73-02` (G-1) — o alvo da confirmação é o `<label>` de 44px, mas os inputs de
busca e identificador, logo acima, são de 36px.

**Cleanup** por `lsof -ti :PORT` → PID, dono conferido via `/proc/<pid>/cwd` antes, **`pkill -f` nunca**.
`:8081` e `:5176` livres no fim; `:8080`/`:5173` não foram tocados (pertencem a `~/wsProjeto/hive`).
Evidência: `port-evidence.txt`.

**Falha operacional encontrada e reproduzida (não é o harness):** o `run-b7-3-ux-a.mjs` é **SIGKILLado
(exit 137) pelo reaper da sessão quando a stdout dele é piped ou redirectada** (`| sed`, `> arquivo`).
Reproduzido 2×, com padrão idêntico: os 18 checks **completam** e o `RESULTS.json` é escrito — quem
morre é o runner **depois**, no bloco de cleanup, deixando o `harness-server.mjs` órfão (ppid=1) e o
java do backend no ar. Com stdout no terminal a mesma execução termina e limpa sozinha. Os órfãos das
duas ocorrências foram mortos por PID, com dono conferido. Registrado como lição 9 no
`brain-pending-b7ux.md`: *"o harness não imprimiu nada" quer dizer "o reaper levou", não "o teste
quebrou"*, e por isso o `lsof` pós-corrida é obrigatório e não opcional.

## Pendências honestas

1. **UX-B83-P1-01 — ABERTO, agora medido.** Em 375×800 a coluna "Ações" está fora da tela: os alvos
   medem 44×44 e `left=505..601` numa viewport de 375, com `elementFromPoint` devolvendo `null`.
   O check 14 do harness **falha** por isso, e continua falhando até o sub-batch B corrigir. P1-06 e
   P1-01 precisam ser julgados juntos: alvo grande e inalcançável é o pior dos dois.
2. **UX-B83-P2-11 — `en-US` ainda não renderizado.** Não há troca de locale na UI. As 5 chaves novas
   são mais longas em inglês; verificadas por paridade (`i18n.spec.ts`, flatten de `acl`), **não**
   visualmente. A aprovação visual **parcialmente provisória** por este motivo — o mesmo motivo que o
   parecer já advertia. P2-12 deixou de ser parte disso.
3. **TD-ACL-B73-02** — busca e identificador em 36px (G-1), P2, ticket sem correção.
4. **TD-ACL-B73-03** — segundo destino de anúncio na página, de `BaseDataTable.vue:102`, **fora** do
   diálogo. Requer decisão de parecer, não correção local.
5. **TD-ACL-B73-04** — `ConfirmDialog.vue` sem `Teleport`: a proteção do painel hoje é posicional e
   acidental. Risco de regressão latente, sem defeito observável agora.
6. **UX-B83-P2-02** — cor codificando ranking de privilégio. **Não tocado**, por instrução.
7. **P3-05** — a recusa exercitada diz *"O sistema recusou o envio. Recarregue o painel e tente de
   novo."*, enganosa para uma recusa determinística (P2-01). Copy fora do escopo.
8. **TD-ACL-B73-01** — `npm run lint` continua não-executável (eslint ausente). **Nenhuma dependência
   instalada**, conforme instruído. Reportado, não instalado.
9. **Brain MCP em 410** — lições em `brain-pending-b7ux.md`, sem loop de retry.

## Conclusão

Os **6 itens desta rodada** (C-2, A-1, A-2, A-3, A-4, A-5) **fechados e verificáveis**, mais G-4
aplicado e G-1 ticketizado. **745 testes / 93 arquivos / 0 falhas**, `npm run build` limpo, nenhuma
regressão dos 737, nenhum afrouxamento — o único FAIL do harness é uma medição de defeito
**aberto e declarado**, não um teste quebrado. O `AclLiveRegion` ganhou um spec próprio, o stub de
`Teleport` que forjava a hierarquia de DOM **deixou de existir** (em vez de ser documentado), e a
armadilha do `acl-saving` foi corrigida em produção com teste que falha quando ela volta.
**Aprovação visual parcialmente provisória** — pendência 2 acima, e só ela.
