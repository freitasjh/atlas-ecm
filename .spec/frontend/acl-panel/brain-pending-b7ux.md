# Brain — pendente de replay (B7.3-UX-A)

> **Brain MCP em 410** durante este batch. Gravado aqui para replay pelo orchestrator.
> Não houve retry em loop. Nenhum arquivo de produção foi alterado por causa da indisponibilidade.

## 1. `regras` · `atlas-ecm/frontend/layering-dialog-teleport` · scope=`projetos`

### Contexto
O bug UX-B83-P1-09 afirmava que `Esc` dentro do `GrantFormModal` fechava o painel de ACL e perdia o rascunho,
porque `useFocusTrap.ts:39` chama `onEscape()` sem `stopPropagation` e o modal seria filho de DOM do diálogo
do painel. O `fullstack-code-reviewer` confirmou o mecanismo no código.

### Lição
**A hipótese não se reproduziu, porque `Modal.vue:51` já embrulha tudo em `<Teleport to="body">`.**
`GrantFormModal` é filho de *componente* do `AclPanel`, mas não de *DOM*. Propagação de `keydown` segue a
árvore de DOM, então o trap do painel nunca vê o `keydown` do modal. O defeito real era outro: **dois
`aria-modal="true"`** simultâneos.

**`stopPropagation` em `useFocusTrap` NÃO foi aplicado**, contra a instrução expressa do bug doc de não
corrigir às cegas. Os 5 consumidores de camada única (`Modal`, `ConfirmDialog`, `VersionsDrawer`,
`GroupMembersDrawer`, `AclPanel`) teriam sido acoplados a uma forma de DOM que não controlam, para corrigir
um sintoma inexistente. No lugar, `useFocusTrap.spec.ts` fixa o comportamento atual: o composable **não**
engole `Escape`, e a correção de camada é propriedade do DOM, provada em `AclPanelLayering.spec.ts`.

### Prevenção
1. **Antes de corrigir um bug de `keydown`/`Escape`/foco, monte a árvore de DOM real.** Um spec que faz
   `stubs: { Teleport: true }` *forja* o bug: o modal passa a ser filho de DOM do painel. Foi exatamente o que
   `AclPanel.spec.ts` fazia, e é por isso que o mecanismo "confirmado no código" sobreviveu a uma revisão.
   Spec de camada/nesting **não** deve stubbar `Teleport`.
2. **`ConfirmDialog.vue` não usa `Teleport`, ao contrário de `Modal.vue`.** Dois componentes de diálogo com
   convenções de portal diferentes é a raiz de "um `aria-modal` a mais". Uniformizar o portal de todos os
   diálogos, ou marcar `aria-modal` dinamicamente no pai.
3. Diálogo aninhado: o pai deve ceder a modality enquanto um filho modal está aberto
   (`:aria-modal="hasOverlay ? 'false' : 'true'"`), e `hasOverlay` deve cobrir **todos** os overlays, não
   só o óbvio.

## 2. `regras` · `atlas-ecm/frontend/live-region-single-sink` · scope=`projetos`

### Contexto
P1-05 exigia que o live region do painel passasse a ser "o alvo" announcements = o modal, porque o region do
painel ficava atrás do scrim. A primeira implementação **movia** o elemento do painel para dentro do modal.

### Lição
Isso introduziu **dois** defeitos que nenhum teste unitário acusou, e que só o desenho cuidadoso do fluxo revelou:
1. **Anúncio perdido.** `saveGrants` anuncia "Permissões salvas com sucesso." e *depois* `AclPanel` fecha o
   formulário. O region morre com o modal. E **uma região viva criada já preenchida é silenciosa** — o
   usuário nunca ouviria a confirmação de sucesso.
2. **Destino duplo.** Com o region do painel dentro do modal, havia dois `[aria-live]` no mesmo diálogo,
   pronto a violar UX-R01/DEC-A11Y-05 tanto quanto o `role="alert"` que se pretendia remover.

### Solução
- Um único destino, no topo da pilha: o painel só renderiza `AclLiveRegion` quando **não** há overlay; o
  diálogo tem o seu (`grant-modal-live`) e recebe do painel **apenas** o anúncio produzido enquanto o
  formulário estava aberto.
- `AclLiveRegion` preenche o texto no `nextTick` **após a montagem**, para que a recriação causada pela troca
  de camada conte como *mudança* e a mensagem não se perca.
- Gate de "notícia velha": `formOpenedAtSeq` — só annonces com `seq` maior que o do momento da abertura são
  falados. Sem isso, o anúncio anterior é reanunciado na montagem, que é **exatamente** o defeito
  "anuncia a cada montagem" que UX-R01 proíbe.
- O `role="note"` visível é decorativo; só o sink fala. E `aria-live="off"` **não** conta como destino
  (é uma negação explícita) — um seletor de auditoria que o trata como destino dá falso positivo.

### Prevenção
- Ao mover um live region entre camadas, trate "a região é recriada" como perda de anúncio por padrão.
  Preencha após a montagem.
- "Anunciar uma vez" não é "não ter dois sinks": mover o sink para dentro do diálogo **traz** o sink do pai
  junto. Conte os destinos no diálogo, não no documento.
- Contador de anúncios por `MutationObserver` no texto do live region **não** detecta o bug do
  `role="alert"` (o alert dispara na *inserção*, não na mudança de texto). Para detectar re-anúncio de
  conteúdo inicial, observe **nós inseridos** com semântica de live region.

## 3. `regras` · `atlas-ecm/frontend/touch-target-44px` · scope=`projetos`

### Contexto
P1-06 pediu `min-h-11 min-w-11` "efetivos" **e** `min-h-11 md:min-h-8` no mesmo item. As duas instruções se
contradizem: o critério de aceite mensurável é `height >= 44 && width >= 44`, e `md:min-h-8` dá 32px em
desktop.

### Decisão
**44px flat, sem `md:min-h-8`.** O critério mensurável prevalece, e o precedente do projeto
(`BaseDataTable.vue:109,119`, paginação com `min-h-[44px] min-w-[44px]`, já flat) é flat. Registrar como
divergência consciente, não descuido.

### Ressalva measureda em 375×800
Os alvos agora medem 44×44 em 375, **mas a coluna "Ações" da tabela do ACL continua fora da tela** e exige
scroll horizontal. Alvo grande e inalcançável é o pior dos dois: é **UX-B83-P1-01**, que é batch distinto.
P1-06 e P1-01 precisam ser julgados juntos.

## 4. `estudos` · `vitest-happy-dom-teleport-stub` · scope=`global`

`stubs: { Teleport: true }` no `@vue/test-utils` renderiza o conteúdo inline, no lugar original do template.
Para componentes que dependem de portal (diálogo, popover, dropdown), isso **inventa** uma hierarquia de DOM
que o browser não tem — e bugs de Escape/foco/`aria-modal` aparecem (ou desaparecem) por artefato do stub.
Regra: spec que testa *nesting, foco ou propagateção de evento* monta a árvore real. Spec de conteúdo puro
pode stubbar.

## 5. `regras` · `atlas-ecm/harness/playwright-atlas-ecm` · scope=`projetos`

Montar o harness de browser do Atlas ECM:
- Postgres do Atlas em `localhost:5433` (`SPRING_DATASOURCE_URL`), não 5432.
- Backend em `:8081` e build servido em `:5176` (evita `:8080`/`:5173`, que pertencem a `~/wsProjeto/hive`).
- O proxy do B8.3 (`harness-server.mjs`) precisa de `127.0.0.1`, não `localhost`: o backend faz bind em IPv4
  e `localhost` resolve para `::1`, o que aparece como **502 e parece bug da aplicação**.
- O `playwright` não está em `node_modules` do projeto; importe pelo caminho absoluto do cache npx
  (`/home/joao/.npm/_npx/e41f203b7505f1fb/node_modules/playwright/index.mjs`).
- **O backend precisa viver na mesma invocação de processo que a corrida do browser**: a sessão reaper mata o
  processo filho entre chamadas de ferramenta. `run-b7-3-ux-a.mjs` faz boot + harness + cleanup num script só.
- `POST /internal/registrations` valida o documento com **dígito verificador** (CPF de 11 dígitos numéricos, ou
  CNPJ alfanumérico `[A-Z0-9]{12}[0-9]{2}` também com dígito). `98765432100` é um CPF válido de teste. O
  e-mail do admin tem que ser **único por corrida** (o usuário é global → 409 na segunda vez).
- O admin do tenant recém-criado aterrissa em `/dashboard`, não em `/drive`.
- Selecione a pasta pelo testid exato (`drive-menu-<id>`), nunca "a primeira linha": a raiz do Drive também
  lista documentos, e pedir permissões de pasta de um documento é 400 — que apareceria como erro do produto.
- Uma falha 4xx que o **teste provocou de propósito** (o caminho de recusa do P1-05) precisa de uma janela
  "injetada", como o `consoleNoise` do harness B8.3. Sem ela, o teste é incapaz de provar o que existe para
  provar.

---

# Rodada 2 — evidência e robustez (2026-09-27)

## 6. `regras` · `atlas-ecm/a11y/one-announcement-sink` · scope=`projetos`

**Um destino de anúncio por camada, e a invariante precisa ser exercitada no estado que quebra.**
`acl-saving` era um segundo `aria-live="polite"` dentro de `acl-body`, ao lado do `AclLiveRegion`. A
asserção "exatamente 1 destino" passava **porque nenhum teste exercitava `isSaving=true`** — a invariante
estava correta e não testada no único estado que a viola. Dois caminhos de escrita (atrás do
`ConfirmDialog`, atrás do formulário) e prova de RED: reintroduzir o atributo tem de fazer o teste falhar.
Corolário: `aria-live="off"` é "nunca anunciar" e **não** conta como destino num contador; `[role="alert"]`
**conta**, tenha ou não `aria-live`. Seletor canônico:
`[aria-live]:not([aria-live="off"]), [role="alert"]` — mesmo seletor no spec unitário e no harness, senão
divergem. A mesma armadilha em `getBoundingClientRect`: **medir tamanho não é medir alcançabilidade**. Um
alvo de 44×44 com `left=505` numa viewport de 375 passa a asserção de tamanho e é inalcançável. Medir
também `dentroDaViewport` e `elementFromPoint` no centro do alvo.

## 7. `regras` · `atlas-ecm/testes/stub-teleport-forja-dom` · scope=`global`

**`stubs: { Teleport: true }` num spec de componente forja a hierarquia de DOM e fabrica bugs que o
browser não tem.** No Atlas ECM ele custou uma revisão inteira: o revisor leu o DOM forjado (modal dentro
do diálogo do painel) e reportou um bug de modalidade aninhada inexistente. O `Modal.vue` faz
`Teleport to="body"`, então a propagação de `keydown` segue o DOM e o pai nunca vê o `Escape` do filho.
Duas lições: (a) **remova o stub, não o comente** — mas saiba que `wrapper.find` do VTU **não alcança
conteúdo teleportado** (13 testes quebraram); a saída é consultar `document.body` por helper, como em
`GrantFormModal.spec.ts`; (b) o bug **real** estava no caminho que o stub escondia — `ConfirmDialog.vue`
não usa `Teleport`, e é por ser **irmão** de `acl-body` que o `keydown` dele não sobe.OU seja: a
proteção é posicional e acidental, e um refactor inofensivo a quebra em silêncio. Spec de camada que
stubba `Teleport` não é spec de camada.

## 8. `regras` · `atlas-ecm/harness/declarar-falha-em-vez-de-afrouxar` · scope=`projetos`

Um check de harness que **reporta PASS medindo menos do que o parecer exige** é pior que check nenhum:
o número verde vira evidência falsa. 1ª rodada: `querySelectorAll('[aria-live]') >= 1` contava
`aria-live="off"` e aceitava 40 destinos; e o check de alvo mobile media só tamanho, publicando 44×44
para alvos em `left=505` numa viewport de 375. Correção: replicar **o seletor e o escopo** do spec
unitário e do parecer, e por check escrever o verbo no detalhe — "P1-01 permanece ABERTO, medido; o
critério NÃO foi afrouxado". Um FAIL que é medição de defeito conhecido é evidência; um PASS que
mediu menos é dívida. E quando o critério corrigido expõe um nó **fora** do escopo da afirmação
(aqui um segundo destino, da paginação de `BaseDataTable`), **nomeie o nó** no detalhe em vez de somar
tudo e dizer "ok".

## 9. `regras` · `atlas-ecm/harness/reaper-mata-runner-com-stdout-piped` · scope=`projetos`

`run-b7-3-ux-a.mjs` (boot + browser + cleanup num processo só) é **SIGKILLado (exit 137) pelo reaper da
sessão quando a stdout dele é piped ou redirectada** — `| sed`, `> arquivo`. Reproduzido 2×. O padrão
é exato: os 18 checks **completam** e o `RESULTS.json` é escrito; o que morre é o runner **depois**,
no bloco de cleanup, deixando o `harness-server.mjs` órfão (ppid=1) e o java do backend no ar. Com
stdout no terminal a mesma execução termina e limpa sozinha. Consequência prática: **rode o runner sem
pipe**; e sempre confira `lsof -ti :8081 :5176` depois, porque "o harness não imprimiu nada" quer dizer
"o reaper levou", não "o teste quebrou". O `pkill -f` continua proibido (H5.1): o cleanup é por PID,
 conferindo o dono via `/proc/<pid>/cwd`.
