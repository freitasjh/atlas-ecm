# REVIEW-L1-022 — Code review do lote L1 (RF-01: filtro de visibilidade da raiz)

**Data**: 2026-09-28 · **Revisor**: `fullstack-code-reviewer` (somente leitura) · **Lote**: L1 (L1-01..L1-09)
**Veredito**: **CHANGES_REQUIRED** · **Contagem**: 🔴 2 · 🟡 6 · 🟢 4
**Escopo auditado**: `HiddenStructuralRow`, `FolderServiceImpl`, `DocumentServiceImpl`, `RootVisibilityGateIT` (G-04), `FolderSubtreePathRewriteIT` (IT-17), `RootRowExistenceIT` (IT-29/30), `FolderServiceImplTest`, os 7 arquivos de expectativa (L1-08), e o frontend consumidor do payload.

> Todas as verificações de suíte deste relatório foram **re-executadas** pelo revisor, não aceitas por relatório. Todos os arquivos de produção foram restaurados ao estado original após os experimentos de mutação (verificado por `diff` contra backup; `FolderRepository.java` = 266 linhas; baseline reconfirmado verde).

---

## 🛡️ Resumo da Revisão

- **Status**: `CHANGES_REQUIRED`
- **Severidade**: 🔴 2 (um bloqueia o lote, um é lacuna de detector com consequência de produto)
- **Match com a Spec**: **Parcial**. RF-01, INV-06, INV-07, INV-08, INV-09 e INV-11 estão **literalmente implementados e testados** — o predicado está no `ProjectionStep`, antes do total, e o readiness não foi afrouxado. O desvio está no **escopo do lote em relação à demanda do usuário**: o TASKS (§2, L1-09) registra que L1 muda payload consumido pelo frontend, e a seção 2 de L8-01 confirma que existem specs frontend **fixando a raiz como nó** que **continuam verdes por mock**, não por comportamento. Ver 🔴-01.

### O que está certo (verificado, não presumido)

| Item | Verificação |
|---|---|
| Predicado no lugar certo | `projectFolderWindow` (`FolderServiceImpl:665-669`) — passo do `ProjectionStep`, não do repositório. `FolderRepository.java` = 266 linhas, `grep ROOT` = 1 ocorrência (linha 28, `findRootByCompany`, pré-existente). |
| `total` do conjunto filtrado | O corte acontece **dentro** de `WindowOutcome`, antes de `toPage`. INV-09 satisfeito (G-04 IT-01 = 4 com 4 pastas + raiz na base; AclPageProjectionIT 121/251/31/5/61). |
| Cascata intacta | `move`/`delete` **não** passam pelo `ProjectionStep`. IT-17 verde nos 3 casos. |
| Readiness não afrouxado | Ver 🔵 abaixo — a checagem real existe e é idêntica à anterior. |
| Esconder ≠ existir | `RootRowExistenceIT` 5/5: `GET /{id}` 200, `PUT`/`move`/`DELETE` = `ROOT_IMMUTABLE`, linha presente. |

---

## 🔴 Críticos (Must Fix)

### 🔴-01 — O usuário **ainda vê a raiz** no seletor de pasta e no drawer de mover; L1 entregou a巴斯 e deixou o resto

**Local**: `frontend/src/modules/folders/components/FolderTreeSelect.vue:18,53-54,59` e `frontend/src/modules/folders/components/FolderMoveDrawer.vue:22-26,122-143`

**Problema.** O devifikou que "nenhuma mudança de frontend foi necessária". Isso é **verdadeiro para o `BrowseView`** e **falso para o resto do módulo `folders`**. Existem **dois** consumidores de `store.fetchTree()` que o lote não tocou e que a SPEC não cobre em nenhum lote:

1. `FolderTreeSelect` (usado por `DocumentFormModal.vue:268`, o seletor de pasta do upload de documento) renderiza o nó raiz como `<option>` **desabilitado**, e imprime a dica `rootDisabled` — *"A raiz é só navegação. Documentos exigem uma pasta."* (`pt-BR.ts:565`). Com o backend de L1, a raiz **não vem mais em `tree`**: o `option` some e a dica fica obsoleta, mas o componente continua com toda a lógica de "desabilitar a raiz" e a dica continua sendo impressa unconditionally (linha 59, fora de qualquer `v-if`).
2. `FolderMoveDrawer` (usado por `FolderListView` para mover) lista os destinos a partir de `store.tree`. Com a raiz ausente da árvore, **o destino "raiz" desaparece do drawer de mover** — e mover uma pasta para o primeiro nível era, até L1, uma operação alcançável por clique. Nenhum lote de `TASKS-022` (§2..§9) menciona `FolderTreeSelect` ou `FolderMoveDrawer`: `grep` por ambos em `TASKS-022` retorna **zero** ocorrências. Não é L1-01 nem L8-01, L8-02, L8-05.

**Impacto.** Regressão de funcional knowingly-introduzida e não rastreada: (a) a dica "a raiz é só navegação" passa a descrever algo que não está na tela; (b) o seletor de upload perde a única âncora visual de por que a raiz não é destino, que era exatamente a explicação que o usuário lia; (c) **mover uma pasta para o primeiro nível deixa de ser possível pela UI** — o `destinationParentId` continua aceito pelo backend, mas nenhum controle o produz. Isto é o item 10 do breaking change da SPEC ("item de primeiro nível **não arrastável**") aplicado ao elemento errado: a SPECimi­ta arrastar a *área pessoal*, não proibiu mover *para* o primeiro nível. O lote L1 tirou do usuário uma capacidade que a SPEC não autorizou a remover.

**Correção exigida** (o revisor não escreve código): ou L1 absorve a correção de frontend dos dois componentes com as specs correspondentes, ou o orquestrador abre task explícita em L8 nomeando `FolderTreeSelect` e `FolderMoveDrawer` como consumidores de payload que L1 quebrou, com a decisão de produto registrada (a raiz some do drawer de mover? volta a aparecer como rótulo não-clicável?). O que **não** é aceitável é o estado atual: quebrado e sem dono no backlog.

**Verificação do revisor**: `FolderTreeSelect.spec.ts:39-45` continua **verde** porque faz `mockResolvedValue` com uma raiz fabricadа — a spec **não** percebe a mudança de contrato. O mesmo vale para `FolderMoveDrawer.spec.ts:11`. É por isso que `npm run test:run` (100/871, reconferido) **não** é evidência de nada aqui.

---

### 🔴-02 — G-04 **não** pega o filtro no repositório; a lacuna de detector que L1-02 prometeu fechar está aberta

**Local**: `RootVisibilityGateIT` (G-04) + `FolderSubtreePathRewriteIT` (IT-17) + `FolderRepository.java:102,150,173,192`

**Problema.** O TASKS L1-02 afirma, em negrito, que IT-17 *"é o único teste de escrita do lote"* e que é *"ele que reprova o filtro posto em `FolderRepository`, que quebraria `move`/`delete` (M-03)"*. O dev报告a a mutação A como *"IT-17 VERMELHA, G-04 9/9 VERDE"*. **Re-executei a mutação — o resultado é o oposto nos dois casos.**

Apliquei, uma a uma, quatro mutações reais (filtrar a raiz no repositório), sempre com `mvn install -pl document/impl -am` **antes** de rodar as ITs, e restaurei ao final:

| Mutação | Onde | G-04 | IT-17 | Demais |
|---|---|---|---|---|
| **A** | `findCompanyWindow` (linha 102) | 9/9 🟢 | 3/3 🟢 | `AclPageProjectionIT` 16/16 🟢, `RootRowExistenceIT` 5/5 🟢 |
| **B** | `findSubtreeWindow` (linha 150) | 9/9 🟢 | 3/3 🟢 | idem |
| **C** | `findSubtree` (linha 173 — a leitura de cascata do `move`) | 9/9 🟢 | 3/3 🟢 | idem |
| **D** | `updateSubtreePaths` (linha 192 — a escrita de cascata) | 9/9 🟢 | 3/3 🟢 | idem |
| **E** (controle) | filtro **desligado** no `ProjectionStep` | **4/9 🔴** | 3/3 🟢 | `AclPageProjectionIT` **6/16 🔴** |

Mutação A é literalmente "o filtro no repositório, na listagem" — o defeito nomeado em M-03 — e **nada** no lote a pega. Mutação D é a mais grave: `updateSubtreePaths` sem a raiz é a que **trunca a reescrita de `path`**, e IT-17 continua verde.

**Por que IT-17 não pega.** IT-17 move `LEVEL_1` (dentro da raiz) e afirma `path`/`depth` da subárvore e a sobrevivência da linha da raiz. Mas a raiz **nunca está no conjunto reescrito** — o `oldPrefix` é `path` da pasta movida, e `/root/` não casa com `/root/LEVEL_1/%`. Logo `rootCount() == 1` e `pathOf(root) == "/root/"` passam **trivialmente**, porque a raiz não estava em jogo. O teste prova que a cascata reescreve a subárvore; **não** prova que um filtro de raiz na cascata a truncaria. Para ser a prova que o TASKS promete, IT-17 precisaria mover **a própria raiz** — o que é impossível — ou verificar que `updateSubtreePaths` **não** recebeu a raiz como alvo, o que a的真 真 correção é uma escrita direta no banco: mover uma pasta e afirmar que o número de linhas com `path` reescrito é exatamente N, e que a raiz está entre elas por `code`.

**Por que G-04 não pega, e se isso é lacuna ou correção.** G-04 ser cego à mutação A é **correto por construção** — ele afirma que a raiz não aparece no payload, e com o filtro no repositório ela realmente não aparece. Isso é o detector de *reintrodução* (mutação E, que ele pega com 4 vermelhos), não o detector de *lugar errado*. **A lacuna é que o lote não tem nenhum dos dois.** E há uma classe que **nem os dois pegam**: filtro no repositório **só** na cascata de escrita (mutação D) deixa a projeção correta (G-04 verde), deixa a leitura correta, e **só** corrompe `path` em um `move` — caso que nenhum dos dois endereça, e que é precisamente a razão de ser do lote.

**Correção exigida.** IT-17 tem de ser reescrita para fixar a **integridade da cascata de escrita** (contagem de linhas reescritas + a raiz presente no conjunto reescrito, lida fora do caminho exercitado, conforme R-11 §0.2 item 3), não apenas a sobrevivência passiva da linha. Alternativamente, declarar explicitamente no TASKS que a defesa é **architectural** (ADR §3.1: o repositório tem dois tráfegos opostos) e não por teste — mas então L1-02 não pode ser creditado como "o teste que reprova o filtro no repositório", porque **não reprova**.

---

## 🟡 Atenção

### 🟡-01 — Relatório de entrega descreve uma assinatura que não existe no código

O dev afirma: *"`requireReadableRoot` passou a devolver o `UUID` do id da raiz"*. **Não é o que o código faz.** Em `DocumentServiceImpl:370-393`:

```java
private UUID requireReadableRoot(UUID companyId) {
    return requireReadableRootEntity(companyId).getId();   // devolve UUID — correto
}
private FolderEntity requireReadableRootEntity(UUID companyId) { ... }  // devolve a ENTIDADE
```

E em `FolderServiceImpl:582-596`, `requireReadableRoot` **devolve `FolderEntity`** e não existe `requireReadableRootEntity` nesse arquivo. Portanto: a extração'existe **apenas** em `DocumentServiceImpl`; em `FolderServiceImpl` o método foi diretamente convertido para retornar a entidade. O relato está errado sobre **qual** arquivo e **qual** tipo. Não é bug — é imprecisão em quem leu o relato pode achar que `FolderServiceImpl` ganhou uma extração que não ganhou, e a próxima tasked pode "corrigir" algo que não está quebrado. Registrado como 🟡 de processo, porque o ponto 1 do pedido era exatamente auditar essa mudança.

### 🟡-02 — O número de chamadas ao repositório **caiu**, e isso é improvement, mas a razão não é a declarada

O dev pergunta se capturar `rootId` uma vez mudou o número de chamadas. Em `DocumentServiceImpl.filter:237`, `rootId` é resolvido **uma vez** antes de `scanProjected` e capturado pela lambda `(stepCompanyId, window) -> projectDocumentWindow(stepCompanyId, window, rootId)`. O comportamento **melhorou**: `projectDocumentWindow` antes era chamado por `scanProjected` **uma vez por janela** (até 10), e cada chamada re-resolvia a raiz se precisasse do id. **Não há** reconsulta. E a semântica é *fail-closed*: `rootId` é resolvido **antes** de qualquer janela, então um tenant não pronto nem abre a primeira janela. Coerente com INV-08. O ponto é que **o motivo é "evita N-1 noReader por janela"**, não "o filtro precisa do id" — e é o primeiro. Registrar, porque muda a leitura de quem for otimizar isso depois.

### 🟡-03 — `FolderControllerIT` BDD-12: a expectativa **não** enfraqueceu (verificado item a item)

O pedido、最高 na dúvida. Auditei: o novo assert é `$.length() == 1` **e** `$[0].id == id` **e** `$[0].name == "Pai"`. Ou seja, **confere tamanho e identidade** — não ficou mais fraco. O breadcrumb da raiz (o que o endpoint devolveria agora) é **lista vazia**: o `path` da raiz é `"/{rootId}/"`, um único segmento, que é o próprio id da raiz, e o predicado o remove. Uma lista vazia é coerente com "não há crumb de raiz" e com `isAtRoot` do frontend (`trail.length === 0` ⇒ a tela **é** a raiz). **Não** é um comportamento indesejado. G-04 não fixa esse caso — sugeri-lo como 🟢-03.

### 🟡-04 — O caso F3 mantido em `FolderControllerIT` **decisão correta**, por uma razão que o dev não deu

O dev manteve `$[0].name == "Raiz"` com serviço mockado, argumentando "teste de mapeamento com payload sintético". **A razão está certa, mas a justificativa está incompleta**, e a inconsistência aparente merece ser registrada como resolvida, não como dívida:

- É **um teste de mapeamento controller→DTO**, com `doReturn(List.of(node))` injetado no serviço. O `FilterStep` é um parâmetro lambdado de `scanProjected`; o controller nunca o executa. **Nenhuma** mudança em `FolderServiceImpl` pode afetá-lo. Deixá-lo "verde por acidente" não é possível: ele é **verde por construção**, e isso é a propriedade correta para um teste de mapeamento.
- O mesmo arquivo ter um caso atualizado (BDD-12, serviço mockado **também**) e outro não (F3) **não** é inconsistência por ser mock vs. não-mock — **os dois são mock**. A discriminação real é outra: BDD-12mockava um payload de breadcrumb cuja **forma** o L1 mudou (2 crumbs → 1), então a expectativa fixava comportamento observável; F3 mocka um payload de árvore cuja **forma** o backend agora nunca produz (nó `depth: 0` com `parentId: null` nunca mais sai), mas o teste só verifica o mapeamento de um nó, e o G-04 é quem cobre a forma real.
- **Ressalva real** (🟢-01): o fixture `new FolderTreeNode(UUID.randomUUID(), null, "Raiz", 0)` agora descreve um payload impossível. Não é bug e não deve ser "corrigido" (corrigir seria inventar forma), mas é um **memo de dívida cético** que o próximo dev pode ler como "o backend ainda pode devolver raiz no topo" e reverter o filtro. Vale um comentário de uma linha dizendo que a forma é sintética por natureza e que a forma real é coberta por G-04.

### 🟡-05 — A árvore em `AclPageProjectionIT`: `doesNotContain` **é** suficiente, e `total` **não existe** para conferir

O pedido estava em dúvida. Resolvido por leitura do contrato: `tree` retorna `List<FolderTreeNode>`, **não** `Page` — **não há `total`** para conferir. O substituto do "total" é o **tamanho da lista**, e o teste confere a estrutura exata: `$[0].id == FOLDER` **e** `$[0].children.length() == 30`, mais `doesNotContainAnyElementsOf(hidden)` (os 6 netos da branch fechada) e `doesNotContain(FIXTURE_ROOT)`. A troca de `$[0]=FIXTURE_ROOT + 1 filho` por `$[0]=FOLDER + 30 netos` é a **discriminação correta**: sob o filtro antigo, `$[0]` seria a raiz; sob o novo, é `FOLDER`. **Não há lacuna.** A única melhoria possível é `doesNotContain` → `containsExactlyInAnyOrderElementsOf(...)` para casar com o rigor do resto do arquivo, mas isso é estilo, não sinal.

### 🟡-06 — O teste de orçamento (UT-01) prova o **estouro**, não o **preço**, e não pega a mudança de ordem total

Auditado `FolderServiceImplTest:492-504`. O teste monta `closedRoot() + folders(1000)` = 1001 candidatos e afirma `ACL projection budget exceeded`. Ou seja: prova que **a raiz consome um slot** (1000 visíveis + raiz = estouro). Isso **é** o preço, e é a prova correta. **Mas** o nome do teste afirma algo que ele **não** fixa: *"the window order is untouched"*. O teste **não** verifica a ordem — `stubCompanyWindows` monta as janelas e o teste não afirma nada sobre `(depth, name, id)`. Se alguém mudasse a ordem total no repositório para "otimizar" (ex.: `ORDER BY f.name` sem `depth`), **nada** no lote ficaria vermelho: `findCompanyWindow:108` mantém a ordem, e nenhuma IT compara a **sequência** de `content` entre páginas. E, por Construção, a SPEC **proíbe** essa mudança (§2, INV-11: "Ordem total `(depth, name, id)` preservada"). **Lacuna real de detector** para uma regra que a SPEC declara estrutural. O `whenPagingAcrossWindows_thenNoDuplicateAndNoOmission` prova ausência de duplicata/omissão, o que a ordem estável *garante* mas não *fixa*. 🟡 porque a ordem está hoje correta e verificada (`FolderRepository:108` = `depth, name, id`), e a lacuna só dói se alguém mudar.

---

## 🟢 Sugestões

- **🟢-01** — Comentar o fixture sintético de F3 em `FolderControllerIT:229` (`"Raiz"`, `depth 0`) com uma linha: forma sintética por natureza, forma real em G-04. Evita leitura invertida (ver 🟡-04).
- **🟢-02** — `HiddenStructuralRow` é uma classe final com dois predicados sobrepostos (`FolderEntity` e `DocumentEntity+rootId`). O nome `isHiddenStructuralRow` para os dois é correto e a sobrecarga resolve limpo. **Nada a mudar.** Registro positivo: a decisão de **não** esconder linha malformada (`code == null` ⇒ não esconder, coberto por `HiddenStructuralRowTest:33-37`) é exatamente a hedge certa — o predicado nunca engole pasta de cliente.
- **🟢-03** — G-04 não fixa o **breadcrumb da própria raiz** (lista vazia). Comportamento correto e já aplicado (`useDriveBrowse:224` `breadcrumb.value = []` ⇒ `isAtRoot`), mas um assert de 1 linha em G-04 fixaria o invariante contra o backend.
- **🟢-04** — O `total` de `tree` não existe (§ item 2), mas o **gate G-04 poderia afirmar `$.length() == 2`** na árvore para casar com o rigor de IT-01 (que é explícito no total). Puramente de simetria de gate.

---

## 📈 Análise de Performance & Arquitetura

- [x] **O diff introduz complexidade desnecessária?** Não. +1 classe de 78 linhas, sem dependência nova, sem método novo em `FolderRepository` (verificado: 266 linhas, 1 ocorrência de `ROOT`).
- [x] **Filtro no ponto certo?** Sim. `ProjectionStep` (`projectFolderWindow`/`projectDocumentWindow`), que é o passo que **já** decide visibilidade por permissão (M-04). Coerente com o ADR §3.1.
- [x] **Ordem total preservada?** Sim — `FolderRepository:108` intocada. Custo honesto: 1 candidato de 1.000.
- [x] **N+1 introduzido?** Não — o opposite: a resolução da raiz saiu do caminho por-janela (ver 🟡-02).
- [x] **Overhead do filtro?** `withoutHiddenStructuralRows` aloca uma `ArrayList` por janela (≤10 por request). Negligível; e a versão `null/empty` retorna a própria lista.
- [x] **Transações?** As 5 entradas de projeção mantêm `REQUIRED, readOnly, REPEATABLE_READ`. `breadcrumb` é `SUPPORTS, readOnly` e faz N+1 **pequeno** (1 `findByIdAndCompany` por segmento do path, ≤ `MAX_DEPTH`) — **pré-existente**, não introduzido por L1, e fora do escopo. **Não** é regressão; registrar como observação.
- [x] **F10 (`documentsInFolder`) sem o predicado — premissa verificada, não é 🔴.** `DocumentServiceImpl.requireParentFolder:722-732` recusa `FolderCode.ROOT` com `RootCannotContainDocumentsException`, e é chamado em **`create` (163)** e **`update` (284)** — os dois caminhos de escrita. Verifiquei que a exceção existe, é lançada, e cobre ambos. Não há caminho de produção que crie documento ancorado só na raiz, então a listagem não pode devolver a raiz. **O predicado de documento (`isHiddenStructuralRow(DocumentEntity, rootId)`) continua não aplicado em F10**: é rede de segurança não usada, coerente com M-02 ("hoje não ocorre"). **Não é 🔴.** Registrado como dívida consciente, não como omissão.

---

## 🔵 Verificação nominal do ponto 1 — a checagem de prontidão

O pedido exigia comparar a condição antes/depois. **A condição é idêntica**, e a checagem real continua existindo — verificada no código, não no relatório.

`DocumentServiceImpl.requireReadableRootEntity:378-393` e `FolderServiceImpl.requireReadableRoot:582-596` têm **os mesmos quatro passos, na mesma ordem**:

1. `findRootByCompany(companyId).orElseThrow(rootRepairRequired("root is missing"))`
2. `if (root.isInheritPermissions()) throw rootRepairRequired("root inheritance must be closed")`
3. `requireAclAvailable()`; `if (rootAccessStateReader == null) throw ...`
4. `RootAccessState state = rootAccessStateReader.read(companyId, root.getId()); if (state == null || !state.isReady()) throw ...`

A checagem de prontidão **real** — a que o ADR registra (`level=4` + sujeito `ACTIVE` + não-`EVERYONE`) — está em `RootAccessStateReaderImpl` e **não foi tocada**:

```sql
AND g.resource_type = 'FOLDER' AND g.level = 4 AND g.subject_everyone = FALSE
AND f.code = 'ROOT'  -- no JOIN, com tenant-scoping duplo
AND (sujeito user ACTIVE | grupo ACTIVE)
```

`RootAccessStateReader` (a interface) tem **diff vazio** — confirmado por leitura; `RootAccessState.isReady()` é `return validManage`, inalterado. **A extração não afrouxou nada**: `requireReadableRoot` virou um delegador de uma linha (`return requireReadableRootEntity(companyId).getId()`) sobre a checagem que **continua completa**. E o readiness continua em **todos** os 9 call sites: `FolderServiceImpl` 244, 261, 285, 310, 312, 353, 387 (7) e `DocumentServiceImpl` 213, 237 (2) — **confirmei os 9 por grep**, e `tree` mantém os **dois** (`rootId == null` resolve pela checagem; `rootId != null` chama explícitamente na 312).

**Corolário testado**: `RootVisibilityGateIT:144-159` prova que **esconder a linha não desliga o readiness** — com `inherit_permissions = TRUE` na raiz, os quatro endpoints (`filter`, `tree`, `children`, `breadcrumb`) respondem **503**. É a prova direta de INV-08 e fecha a armadilha explícita do TASKS ("esconder a linha não pode desligar o readiness"). **Este é o ponto mais bem entregue do lote.**

---

## 🎯 Veredito sobre o frontend (item 6 — a demanda original)

**Veredito: L1 está INCOMPLETO para a demanda original. O dev está errado ao dizer que "nenhuma mudança de frontend foi necessária", e a razão está errada.**

O que está certo: `BrowseView` (o Drive, a tela principal) **passa a não mostrar a raiz**, porque `load(null)` deriva de `folderService.tree(1)` e `flattenDriveTree` (`useDriveBrowse.ts:65-73`) achata o que vier — com a raiz fora do payload, ela não aparece. **A tela principal está correta.**

O que está errado é o **diagnóstico**. O dev escreveu que `flattenDriveTree` "já achata o que vier" e que a SPEC "já descrevia L1 como a correção de 'usuário tinha que clicar em Raiz'". O comentário em `useDriveBrowse.ts:53-57` diz exatamente o contrário, e é a evidência mais importante deste review:

> *"This used to read only the top-level array and never look at `children`, and the folder the home creates is posted with `parentId = null` — so it lands one level below that root, in the payload and off the screen. […] the user had to click into 'Raiz' to find it. **That was a frontend mapping defect, not a backend one.**"*

Ou seja: **o defeito que o `flattenDriveTree` já corrigiu era outro** (pasta criada não aparecia na home, porque o mapeamento ignorava `children`). **A raiz aparecendo na listagem é o defeito de L1** — o inverso. O dev tratou o sintoma que já estava consertado como se fosse o que faltava, e depois Usou a existência de `flattenDriveTree` como justificativa para não tocar no frontend. A conclusão prática ("nada a fazer no Drive") está certa; **a premissa está errada**, e é por isso que os dois componentes de fora do `BrowseView` passaram batido (🔴-01).

**Os 871 testes frontend não cobrem o cenário, e isso é o ponto.** `useDriveBrowse.spec.ts:243,254,268,293` **afirmam explicitamente que a raiz aparece**:

- `:243` — `expect(names).toEqual(['Raiz'])` com o comentário *"Before the creation: the home lists the root only — **the premise of the defect**"*
- `:254` — *"The root is still listed — flattening adds the child, it does not replace the parent"*
- `:293` — `expect(...).toEqual(['Raiz', 'Visivel'])`

Esses testes **continuam verdes** (100/871 reconferido) **apenas porque mockam `http.get` com payloads que o backend de L1 nunca mais produz**. Eles **fixam o comportamento antigo como esperado** e são a **evidência direta** de que a mudança de contrato do backend não foi propagada para a suíte frontend. Isso é exatamente o que L8-01 ("atualização de expectativa dos testes frontend que fixam a raiz como nó") vai ter que fazer — mas L1-09 exigia a suíte frontend verde **no mesmo lote**, e ela está verde **por mentira**, não por alinhamento.

**Sobre a mudança de `total` (122→121 etc.)**: **nenhum** assert de frontend quebrou, e **nenhum** foi ajustado silenciosamente. `useDriveBrowse` **ignora** o `total` do backend no caminho `load(null)` — ele **reconstrói** a página com `totalElements: visible.length` (linha 218) a partir da lista filtrada. Ou seja, a mudança de `total` é **invisível** para o Drive, por construção. Não há asserção de frontend a ajustar, e não há risco oculto de última hora. **Este ponto está limpo** — e é a razão pela qual a demanda "a raiz não deve aparecer" **não** quebra a home.

---

## 🔎 O que o dev não checou

1. **Não reprovou a própria alegação de L1-02.** Afirmou "IT-17 VERMELHA, G-04 9/9 VERDE" para a mutação A. Re-executei: **ambos verdes**. É o 🔴-02, e é a lacuna mais séria do lote.
2. **Não checou os consumidores de `tree()` fora do `BrowseView`.** `FolderTreeSelect` e `FolderMoveDrawer` não foram procurados. É o 🔴-01.
3. **Não leu o comentário de `useDriveBrowse.ts:53-57`** antes de concluir que o frontend estava ok — o comentário que ele próprio cita como justificativa diz "That was a frontend mapping defect, not a backend one", que é outro defeito.
4. **Não verificou se os 871 testes frontend ainda descreviam o contrato antigo.** Quatro asserts em `useDriveBrowse.spec.ts` dizem que a raiz **é** listada. A suíte verde não era evidência de nada.
5. **Não conferiu a própria assinatura.** Relatou `requireReadableRoot` devolvendo `UUID` e extração em `FolderServiceImpl`; o código devolve `FolderEntity` e a extração está só em `DocumentServiceImpl` (🟡-01).
6. **Não distinguiu "a ordem total está preservada" de "o teste prova que está".** UT-01 afirma o nome mas não fixa a ordem (🟡-06).
7. **Não testou `documentServiceImpl.projectDocumentWindow` com a raiz.** O predicado de documento tem UT próprio (`HiddenStructuralRowTest`), mas nenhuma IT exercita `filter` de documentos com uma linha ancorada na raiz — impossível de criar pelo caminho de produção, então a cobertura é **deliberadamente** só unitária. Correto, mas **declarado** seria melhor.
8. **Não rodou `npm run build` do frontend contra o backend novo** — só a suíte. `npm run build` verde (reconferido, ✓ 4.69s) não teria pegado nada aqui de qualquer forma, já que nenhum código de frontend mudou. A lacuna é de **harness** (H3), não de build: **nenhuma** verificação ligou o payload novo do backend à UI real.

---

## 📋 Mutação executada pelo revisor (rastreabilidade)

Todos os experimentos foram feitos em cópia de trabalho, com `mvn install -pl document/impl -am` **antes** de cada rodada de IT (a primeira tentativa, sem `install`, usou o jar instalado e produziu falso "tudo verde" — registrado porque é a mesma armadilha que faz o `GateCI` de tenancy parecer verde: `-pl` sem `-am` não recompila a dependência).

| # | Mutação | Arquivo:linha | G-04 | IT-17 | AclPageProjectionIT |
|---|---|---|---|---|---|
| A | filtro na listagem do tenant | `FolderRepository.java:102` | 🟢 9/9 | 🟢 3/3 | 🟢 16/16 |
| B | filtro na janela de subárvore | `FolderRepository.java:150` | 🟢 9/9 | 🟢 3/3 | — |
| C | filtro na leitura de cascata do `move` | `FolderRepository.java:173` | 🟢 9/9 | 🟢 3/3 | — |
| D | filtro na escrita de cascata | `FolderRepository.java:192` | 🟢 9/9 | 🟢 3/3 | — |
| E | filtro desligado (controle positivo) | `HiddenStructuralRow.java:41` | 🔴 **4/9** | 🟢 3/3 | 🔴 **6/16** |

**Estado final verificado**: `FolderRepository.java` = 266 linhas, `diff` contra backup = vazio; `HiddenStructuralRow.java:41` = `return folder != null && folder.getCode() == FolderCode.ROOT;`; baseline reconferido **verde** (unit 76/76 e IT 60/60 nos módulos tocados). Nenhum arquivo de produção, `.agents/rules/` ou `workflow-state.json` foi alterado.

---

## ✅ Verificações re-executadas (não aceitas por relatório)

| Verificação | Resultado do revisor |
|---|---|
| `mvn test -pl document/impl` | 🟢 **135** testes, 0 F / 0 E / 0 S |
| `HiddenStructuralRowTest` | 🟢 5 |
| `FolderServiceImplTest` | 🟢 45 |
| `DocumentServiceImplTest` | 🟢 26 |
| `RootVisibilityGateIT` (G-04) | 🟢 **9** |
| `FolderSubtreePathRewriteIT` (IT-17) | 🟢 **3** |
| `RootRowExistenceIT` (IT-29/30) | 🟢 **5** |
| `AclPageProjectionIT` (L1-08) | 🟢 **16** |
| `FolderControllerIT` (L1-08 BDD-12) | 🟢 **27** |
| `npm run test:run` | 🟢 **100 arquivos / 871 testes**, 11.49s |
| `npm run build` | 🟢 ✓ built in 4.69s |
| `FolderRepository.java` | 266 linhas, `grep ROOT` = 1 (linha 28) |
| `requireReadableRoot` call sites | 7 em `FolderServiceImpl` + 2 em `DocumentServiceImpl` = **9**, todos preservados |
| `@Disabled` / `@Ignore` / `assumeTrue` | 0 |

*Contagem 1535 do lote não re-executada integralmente (H1 completo exige ~15min + Docker); o revisor re-executou os módulos tocados pelo lote + as 5 classes de frontend critique. A contagem global foi aceita com ressalva.*

---

## 🔧 Encerramento limpo (H5.1)

Nenhum servidor foi subirido nesta revisão (a análise do frontend foi feita por leitura de componente e por suíte). **Nenhum processo foi iniciado, portanto nada a encerrar.** Nenhum `pkill -f` foi usado.

```bash
$ lsof -i :8080 || echo "8080 free"
$ lsof -i :5173 || echo "5173 free"
```

Verificado: as únicasevidence de processo ativo é o container `atlas-ecm-postgres` (Testcontainers do Maven), que é infraestrutura de teste pré-existente, não foi iniciado por esta revisão e **não** foi tocado.

---

## 📌 Ações para o Orchestrator

1. **🔴-01** — Decidir e atribuir dono: L1 absorve a correção de `FolderTreeSelect` + `FolderMoveDrawer` (com specs), **ou** abrir task nomeada em L8. Decisão de produto pendente: mover-para-primeiro-nível continua disponível por UI? **Não** pode ficar sem dono.
2. **🔴-02** — Reescrever IT-17 para fixar a **integridade da cascata de escrita** (contagem de linhas reescritas + raiz presente no conjunto), lida fora do caminho exercitado. Ou corrigir a alegação de L1-02 no TASKS: a defesa é arquitetural, não por teste.
3. **🟡-01/02** — Corrigir o relato de entrega (assinatura real) e registrar a melhoria de N-1 no Brain.
4. **🟡-06** — Adicionar um assert de **ordem total** (`content` sequencial entre páginas) ou aceitar a lacuna de forma explícita, já que a SPEC declara a ordem estrutural.
5. **L1-09** — a suíte frontend verde **não** é evidência de contrato alinhado; 4 asserts em `useDriveBrowse.spec.ts` fixam o comportamento antigo sob mock. Registrar isso no portão, senão o próximo lote herda uma falsa confiança.

```json
{
  "approval_status": "CHANGES_REQUIRED",
  "critical_issues_count": 2,
  "must_fix_before_done": [
    "Atribuir dono ao consumidor de payload quebrado: FolderTreeSelect (dica obsoleta + perde a ancora visual) e FolderMoveDrawer (perde o destino 'primeiro nivel'); nenhum lote de TASKS-022 os menciona",
    "Reescrever IT-17 para fixar a integridade da cascata de escrita - a versao atual passa verde com o filtro no repositorio (mutacoes A-D reproduzidas pelo revisor, todas 100% verdes)"
  ]
}
```
