# REVIEW-L1-022-CONFIRMATION — Revalidação de escopo estreito das correções do lote L1

**Data**: 2026-09-28 · **Revisor**: `fullstack-code-reviewer` (somente leitura) · **Alvo**: correção do `REVIEW-L1-022` (🔴 2 · 🟡 6)
**Veredito**: **APPROVED** · 🔴 **0** · 🟡 **1** (não bloqueante, com gatilho nomeado) · 🟢 3 · **1 retratação**

> Escopo respeitado: B-1/B-2, C-1..C-6, C-4 e o saneamento do `DomainEventPublisher` não foram reabertos.
> Nenhum arquivo de código, `.agents/rules/`, `workflow-state.json`, SPEC/ADR/PLAN/TASKS foi alterado.

---

## 🛡️ Resumo

- **Status**: `APPROVED`
- **Match com a Spec**: **Sim**, verificado por leitura de código, não por relato.
- **Os 2 🔴 estão fechados** — 🔴-01 (frontend) e 🔴-02 (detector).
- **As duas contestações do dev se sustentam.** Reproduzi as duas. Uma delas **retrai** um achado
  meu: "nada no lote pega a mutação A" estava **errado**. O dev está certo, e reconheço formalmente.
- **Nada reabre 🔴.** A ressalva que sobra (derivar o id da raiz de um campo que aponta para a raiz)
  é 🟡 **com gatilho nomeado**, e §3 mostra por que ela é mais segura do que parece.

---

## 1. Os 2 🔴 estão fechados? (leitura de código, não relato)

### 🔴-01 — Frontend: **FECHADO**

| Exigência do review | Verificado | Estado |
|---|---|---|
| `isRoot` fora do seletor | `FolderTreeSelect.vue` — **0** ocorrências | ✅ |
| `:disabled` / `:title` de raiz fora | `<option>` é `v-for` puro sobre `flatNodes`, sem ramo de raiz | ✅ |
| Parágrafo da dica fora | `<template>` = `<select>` + `<span v-if="error">`. Nada mais | ✅ |
| `aria-describedby` só para o erro | `:aria-describedby="error ? id-error : undefined"` casa com o `:id` do `span` — sem referência órfã | ✅ |
| Chave `rootDisabled` removida | `grep -rn rootDisabled src/` → **1** ocorrência: a asserção negativa `FolderTreeSelect.spec.ts:59`. Zero em `pt-BR.ts`/`en-US.ts` | ✅ |
| Destino de topo restaurado | `FolderMoveDrawer.vue:47` (`topLevelId`), `:139` (item), `:144-153` (radio) | ✅ |
| Capacidade restaurada, não simulada | O valor emitido é o **id real da raiz**, aceito por `doMove` | ✅ |

O cabeçalho do componente (linhas 3-11) registra *por que* a ausência é a affordance e cita o motivo
real (`RootCannotContainDocuments` no backend). É comentário, não string de tela — o i18n segue íntegro.

**O dev fez melhor do que eu pediria**: não inventou nó de raiz sintético, e a decisão está escrita
**no componente** (`FolderMoveDrawer.vue:33-46`) **e no modelo** (`folder.ts:64-75`), incluindo o que
a entrada **não** é. É a forma correta de registrar decisão de forma.

### 🔴-02 — Detector: **FECHADO** (e minha medição anterior estava errada)

| Detector novo | Verificação |
|---|---|
| `whenTheBudgetFoldersPlusTheRoot_thenTheListingIsRefused` (G-04) | Lido: 1.000 pastas + raiz, `countFolders() == CANDIDATE_BUDGET + 1`, espera **503**. Rejeita filtro no repositório — **confirmado por mutação** (§2) |
| `whenSubtreeIsMoved_thenExactlyTheSubtreeRowsAreRewritten` (IT-17) | Lido: contagem do conjunto reescrito lida direto da tabela (R-11 §0.2 item 3) — a reescrita que o review exigia |
| `whenTheGridIsPaged_thenTheTotalOrderIsPreserved` (🟡-06) | **Reproduzi por mutação** (§2): `ORDER BY f.name` sem `depth` → **G-04 11/12, vermelha só esta**. Fixture adversarial real (depth-2 `Aaa` vs depth-1 `Zzz`); a sequência `containsExactly` não é produzível por outra ordenação. **🟡-06 fechado** |
| `whenBreadcrumbOfTheRootItself_thenItIsEmpty` (🟢-03) | Lido; fecha o `isAtRoot` do cliente contra o backend |

`[A CONFIRMAR]` a cascata truncada "D-real" não foi re-executada por mim (custo alto, e a versão
literal é a que decide a questão). O dev a mediu; o mecanismo dela é independente do detector novo.

---

## 2. Veredito sobre as duas contestações (com reprodução)

Todas as rodadas com `./mvnw -o -q install -pl document/impl -am -DskipTests` **antes** dos testes
(armadilha do jar velho, §17.6). Mesma base nas 4 rodadas: **48 testes** em `RootVisibilityGateIT`,
`FolderSubtreePathRewriteIT`, `AclPageProjectionIT`, `AclPerformanceIT`.

| # | Mutação | G-04 | IT-17 | AclPage | AclPerf |
|---|---|---|---|---|---|
| — | baseline | 🟢 12/12 | 🟢 4/4 | 🟢 16/16 | 🟢 16/16 |
| **A** | filtro de raiz em `findCompanyWindow:102` | 🔴 **11/12** | 🟢 4/4 | 🟢 16/16 | 🔴 **15/16** |
| **D-literal** | `AND f.code <> :hiddenCode` em `updateSubtreePaths:192` | 🟢 12/12 | 🟢 4/4 | 🟢 16/16 | 🟢 16/16 |
| **ordem** (extra, minha) | `ORDER BY f.name` sem `depth` | 🔴 **11/12** | — | — | — |

### Contestação 1 — D-literal é mutante equivalente: **CONFIRMADA**

Reproduzi a forma exata (`f.code <> :hiddenCode`, parâmetro ligado): **48/48 verde**. O diagnóstico do
dev está certo e o meu estava errado no que importa: a raiz **nunca entra no conjunto reescrito**,
porque o `oldPrefix` é o `path` da pasta movida e `/root/` não casa com `/root/LEVEL_1/%`. Nenhum
teste pode rejeitar um mutante equivalente, e a pergunta honesta é se a mutação representa um defeito
que o usuário sentiria — não representa.

**Retração**: meu review anterior classificou D-literal como "a mais grave, e IT-17 continua verde" e
tratou isso como buraco. Não era buraco; era um mutante equivalente, e eu não fiz a pergunta certa.
**Aceito B e C pelo mesmo motivo**, pela mesma razão da §17.4.5.

**Lição adicional que a reprodução me deu** (não estava no relato do dev): minha **primeira** tentativa
de D-literal usou literal de enum em JPQL e produziu **HTTP 500**
(`Could not interpret path expression 'br.com...FolderCode.ROOT'`) — IT-17 ficou **4/4 vermelha**, o
que parece detecção e é apenas JPQL inválido. Uma mutação malformada produz **falso-vermelho**, tão
enganoso quanto o falso-verde do `-pl` sem `-am`. Registrado para que a próxima revisão não conte 500
como detecção.

### Contestação 2 — a mutação A já era rejeitada: **CONFIRMADA. Meu achado estava errado.**

Com o filtro em `findCompanyWindow`, `AclPerformanceIT.when1001FolderCandidates_thenEleventhWindowIsRefused`
fica **vermelha**: `Status expected:<503> but was:<200>`. A defesa existia, num gate de orçamento de
outro lote, que eu **não rodei** — a medição do review anterior cobriu G-04, IT-17 e
`AclPageProjectionIT`, e eu generalizei "nada no lote" a partir de três classes. **Retração formal**: a
afirmação "nada no lote pega a mutação A" é **falsa**, e o `must_fix` do meu JSON — que pedia detector
para a mutação A — estava mal construído.

**Uma correção ao dev, em troca.** A §17.4.4 afirma que **dois** testes do `AclPerformanceIT` ficam
vermelhos com a mutação A, "`whenFolderListingIsWindowed_thenBudgetIsTheSame` também (fixaria 1.000
linhas em vez de 999)". **Reproduzido: só um fica vermelho.** O outro continua **verde**, e por um
mecanismo que merece registro, porque é armadilha de leitura:

- `seedFolders(998)` → `raiz + branch + 998` = **1.000 candidatos** → 999 linhas, `totalElements: 999`.
- Com o filtro no repositório → **999 candidatos** → 999 linhas, `totalElements: 999`.

Os dois erros **se compensam**: um candidato a menos na entrada, uma linha a menos na saída. O assert
passa com e sem o filtro. É um **assert mascarado** — não fixa que a raiz é candidata, apenas que
`candidatos - 1 = linhas`. Só o teste de estouro (`1001`) fixa. Isso **reforça** a utilidade do teste
novo do G-04, em vez de torná-lo duplicata (§7).

---

## 3. `resolveTopLevelId` é seguro? — a pergunta é boa; o dev respondeu melhor do que o relato sugere

Auditei o backend, como pedido. Três achados, em ordem de importância.

### 3.1 O id da raiz **é publicado**, e a SPEC **manda** publicar

Isto corrige a premissa da preocupação, e é decisivo:

| Fonte | Texto |
|---|---|
| `SPEC-022:469` | `parentId` \| UUID (existente) \| Pai físico \| **"Inalterado. Pode apontar para id que a listagem nunca devolve — daí `parentVisible`."** |
| `SPEC-022:189` | **"Uma pasta de primeiro nível devolve `parentVisible = false` e `parentId` = id da raiz."** |
| `FolderWebMapper.toTreeNodeDTO` | copia `node.getParentId()` **verbatim** |
| `FolderServiceImpl.tree:319-321` | `new FolderTreeNode(entity.getId(), entity.getParentId(), ...)` — o `parentId` físico, sem mascaramento |

Ou seja: o backend **não** "nunca publica o id da raiz" — publica o id da raiz **como campo `parentId`
de toda pasta de primeiro nível**, e a SPEC **exige** isso. E o motivo está no próprio desenho:
`parentVisible` **só existe** para dizer "este `parentId` é um id que a listagem nunca devolve". Se
`parentId` fosse `null` em primeiro nível, `parentVisible` não teria o que distinguir.

`resolveTopLevelId` não adivinha: **lê o campo que a SPEC declara ser o pai físico**. O dev estava
certo, e a preocupação ("o backend agora nunca publica o id da raiz") é uma leitura incompleta do
payload — o id não é *nó*, mas é *campo*.

### 3.2 O próprio backend já depende desse vínculo — quebrá-lo quebraria a árvore

`FolderServiceImpl.tree:322-329` monta a hierarquia assim:

```java
for (FolderTreeNode node : nodes.values()) {
    FolderTreeNode parent = nodes.get(node.getParentId());
    if (parent == null) { roots.add(node); }   // <-- a raiz estrutural: pai ausente do conjunto
    else { parent.getChildren().add(node); }
}
```

O código **depende** de o nó de primeiro nível ter `parentId` não-nulo e ausente do conjunto para
virar topo da lista. Se `parentId` fosse `null` em primeiro nível, `nodes.get(null)` também devolveria
`null` e a árvore **continuaria** montando — por isso a mudança passaria despercebida no backend e
**quebraria só o cliente**. A mesma deformação silenciosa dos dois lados.

### 3.3 A lacuna real: **não há teste que fixe esse contrato** — 🟡, com gatilho nomeado

Este é o único ponto que sobra, e é de **cobertura**, não de código:

- `grep 'parentId' --include='*IT.java' | grep jsonPath` → **1** ocorrência, e é `FolderControllerIT:297`,
  um **mapper testado com serviço mockado**, no `findById` — não no `tree`.
- `RootVisibilityGateIT.whenTreeIsProjected_thenItStartsOnTheFirstLevel:83-95` afirma `id`, `depth`,
  ausência da raiz e ausência de `"depth":0` — **não afirma `parentId`**.
- `folder.spec.ts:69-82` testa `resolveTopLevelId` com **fixture própria**; `FolderMoveDrawer.spec.ts`
  mocka a store. Nenhum dos dois vê o contrato real.

**Consequência concreta, não teórica**: o implementador de **L6-01/L6-02** tem a asserção
"`parentVisible = false` em pasta de primeiro nível" (UT-08). Ele pode satisfazê-la emitindo
`parentId = null` + `parentVisible = false` — **e nenhum teste fica vermelho**. O `resolveTopLevelId`
passa a devolver `null` em todo tenant, o drawer passa a mostrar "destino indisponível" para **todos**
os usuários, e nada no build reclama. É a mutação silenciosa exata que a preocupação apontava.

**Mitigação barata (2 linhas, no arquivo que o dev já tocou)**: em
`RootVisibilityGateIT.whenTreeIsProjected_thenItStartsOnTheFirstLevel`, acrescentar
`jsonPath("$[*].parentId")` contendo `FIXTURE_ROOT` — o mesmo estilo dos asserts vizinhos. Custo: um
assert. Benefício: transforma a SPEC §189 de frase em invariante verificada, e torna o teste novo do
G-04 o **único** lugar do projeto onde "a raiz custa um candidato mas publica o seu id" está fixada
nos dois lados.

**Classificação**: 🟡 **Atenção, não bloqueante**. Não é 🔴 porque: (a) o comportamento está **certo
hoje**; (b) a SPEC **manda** o contrato atual, então a mudança seria violação de SPEC, não algo
"natural"; (c) o gatilho é datado — L6-01, o lote que toca `parentId`. Recomendo **fechar antes de
L6-01**.

---

## 4. O rótulo "Raiz" do breadcrumb: **residual nomeado, não 🔴 residual**

Verifiquei no frontend. O que a resposta do dev afirma é **exato**:

- `FolderBreadcrumb.vue:52,54` — `folders.breadcrumb.root` ("Raiz") nos dois ramos: botão quando
  `!isAtRoot`, `<span aria-current="page">` quando `isAtRoot`.
- `goRoot()` (linhas 20-22) emite `navigate, null` → **home**. **Não** carrega id de raiz.
- `isAtRoot` (linha 14) = `trail.length === 0`. A barra **nunca** recebe crumb de raiz, porque
  `breadcrumb()` no backend devolve lista vazia para a raiz e um item para pasta de primeiro nível
  (G-04 fixa os dois).

**Julgamento**: é um **rótulo de navegação**, não a raiz. Três razões para não reabrir 🔴:

1. **Não é a raiz** — não é nó, não tem id, não navega para a raiz, não carrega dado. Ele nomeia **o
   topo da tela**, e `navigate(null)` **é** o topo. A barra não pode ler a raiz porque a raiz não
   existe para o cliente, e o rótulo continua sendo o melhor nome disponível.
2. **Já tem dono, nomeado e datado** — `TASKS-022:252` (L8-02): *"Na UI, nenhum nó 'Raiz'; breadcrumb
   sem crumb de raiz. A navegação de topo passa a ser a **própria tela** (o grid)"*. O lote que remove
   o rótulo está escrito, com critério de aceite. Residual com dono é dívida; residual sem dono foi o
   🔴-01.
3. **Não entrou neste lote** — `FolderBreadcrumb.vue` não foi tocado pela correção. O rótulo é
   pré-existente; a correção do 🔴-01 não o degradou.

**Onde discordo do tom do dev.** Ele diz que o rótulo "não é um nó" — correto — mas o efeito real na
tela é que, **no topo**, a barra mostra "Raiz" como página atual enquanto a listagem embaixo mostra
**pastas de primeiro nível**. O rótulo nomeia um contêiner que não é exibido. Isso é **imprecisão de
rótulo**, não nó fantasma: nenhum usuário perde capacidade, nenhum id é publicado, nenhuma navegação
quebra. **Registrado como 🟢** para L8-02 consumir junto — o mesmo lote que já tem esse escopo.

**Nada a fazer em L1. A resposta do dev ao meu achado é correta e suficiente.**

---

## 5. O `radio` sintético é acessível e correto? — **Sim, com 2 🟢**

Lido em `FolderMoveDrawer.vue:139-159`.

| Critério | Verificação |
|---|---|
| `:checked` | `destinationId === topLevelId` sobre `ref` + `computed` → reativo, correto |
| `@change` | `destinationId = topLevelId` — ok |
| `aria-label` | `t('folders.move.topLevel')` — presente, e **igual** ao texto visível, então não há divergência entre nome acessível e rótulo visível |
| Agrupamento | `<fieldset>` + `<legend>` (nativo) **e** `role="radiogroup"` + `aria-label` no `<ul>`; todos os radios compartilham `name="move-destination"` → agrupamento nativo **e** explícito. Redundante, mas correto, e a redundância é pré-existente |
| **`isDisabled` no sintético** | **Pergunta respondida: NÃO, e está certo.** `excludedIds` = `{ folderId } ∪ descendentes`, montados a partir de nós **da árvore**. A raiz não está na árvore, logo nunca entra no conjunto de exclusão. Passar o sintético por `isDisabled` **o desabilitaria sempre** — seria um bug. O filtro de exclusão está corretamente onde deve: sobre os nós reais. E mover a área pessoal para si mesma é impossível por aqui porque o destino é a raiz, não a própria pasta |
| `noop` | Se a pasta já está no primeiro nível, `topLevelId === currentParentId` → `onConfirm` emite `noop` (linhas 94-97) em vez de chamar a API. Coberto pelo spec de `FolderMoveDrawer` |
| i18n | `topLevel` e `topLevelUnavailable` presentes em `pt-BR.ts:542-543` **e** `en-US.ts:543-544` |

**🟢-01** — o `<li data-testid="move-dest-top-level-unavailable">` (linha 157) é filho de
`role="radiogroup"` sem ser `role="radio"`. ARIA estrita: os filhos de um `radiogroup` devem ser `radio`
ou `group`. É texto dentro de um campo de escolha, então o leitor de tela pode anunciar algo
inesperado. Alternativa barata: mover o texto para fora do `<ul>`.

**🟢-02** — o rótulo do item sintético não repete o `excludedHint` nem o `opacity-40` dos nós reais
(`:163`). Correto (a raiz nunca é excluída), mas a assimetria visual fica sem motivo visível para quem
lê o componente. O comentário já cobre; nenhum comentário novo é necessário.

---

## 6. A dívida "sem pasta de 1º nível visível" — **aceitável como dívida nomeada, MAS o dev errou o rótulo**

### 6.1 No cenário que motivou a feature, **há** pasta de 1º nível — a dívida não morde

Rastreado no código, não no relato:

- `FolderFormModal.vue:61` cria com `props.parentId`; na home esse valor é `null`.
- `FolderServiceImpl.create:164` resolve `parentId == null` → `loadRoot(companyId)` → `parent_id` =
  raiz, `depth = 1`.
- Logo **toda pasta criada a partir da home é de primeiro nível**.

O bug reportado era "a pasta criada não aparecia; o usuário tinha que clicar em **Raiz** para achá-la".
O tenant **tinha** pasta de 1º nível — era exatamente a que ele não via. Nesse tenant,
`resolveTopLevelId` devolve o id da raiz e o destino de topo **existe**.

### 6.2 Tenant recém-criado **sem** nenhuma pasta: a dívida também não morde

`FolderMoveDrawer` abre a partir de uma **linha** de `FolderListView`. Sem nenhuma pasta visível não
há linha, não há botão de mover, **o drawer não abre**. E a área pessoal — que a SPEC define como a
pasta inicial do usuário (`SPEC-022:177-178`, `parent_id` = raiz, portanto **primeiro nível**, visível
ao dono) — garante um nó de `depth === 1` assim que existir (lotes L3/L4).

### 6.3 O caso que **morde** é estreito, e é real

Um usuário com **pasta de profundidade ≥ 2 visível e nenhum nó de profundidade 1 visível**. Isso
exige ramo fechado (`inherit_permissions = false`) com grant direto num nó profundo, e nenhum primeiro
nível visível ao solicitante. Aí `tree` devolve o nó profundo como topo, `resolveTopLevelId` devolve
`null`, e o drawer **diz** "destino indisponível" em vez de oferecer controle quebrado. O
comportamento degradado é honesto.

### 6.4 Veredito

**Aceito como dívida nomeada**, com três qualidades que a tornam aceitável: (a) o gatilho está
**datado** (`TASKS-022` §8, "a raiz precisa ser identificável pelo cliente", resolvido por L6-02);
(b) o sintoma observável está **nomeado** (`move-dest-top-level-unavailable`); (c) o estado é **dito ao
usuário**, não silencioso. E o trade foi o correto: a alternativa era perder o destino **inteiro** para
**todo** mundo, que é o que o 🔴-01 original reprovava.

**Mas a justificação do dev está errada e precisa sair do artefato.** A §17.2 diz: *"não é regressão
de L1: antes de L1 o destino existia porque a raiz era um nó; hoje ele existe sempre que existe uma
pasta de primeiro nível."* A frase é **auto-contraditória**: admite, na mesma linha, que antes o destino
era **incondicional** e hoje é **condicional**. Isso **é** um estreitamento de cobertura de uma
capacidade que o 🔴-01 exigia devolver. Não é a mesma coisa que "regressão" (o destino não *desaparece*
— aparece no caso comum), mas também não é "não é regressão".

**Por que corrigir a frase**: a `DELTA-SPEC` é o artefato que o Archive funde em `.doc/`, e é o que o
próximo dev vai ler para decidir se a dívida importa. Uma dívida declarada "não é regressão" por um
dev que está errado é pior que uma dívida honestamente declarada: convence o leitor a **não priorizar**
a resolução. **Correção de uma frase, sem mudança de código.**

**Nada disto reabre 🔴.** É 🟡 de **honestidade do artefato**, com gatilho: Archive.

---

## 7. `AclPerformanceIT` existe? Quantos testes? É duplicata?

**Existe.** `bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclPerformanceIT.java`.

**Contagem: 16, não 14.** 7 na classe externa + 7 em `@Nested P95LatencyBudget` + 2 em `@Nested
DeadlineBudget`. Nomes conferidos no XML do Failsafe. Nota de leitura: o `.txt` do Failsafe reporta
`Tests run: 0` para a classe externa porque os `@Nested` são contabilizados nos seus próprios containers
— **o `.txt` engana; o `TEST-*.xml` é a fonte**. Quem contar por `grep "Tests run" *.txt` erra por 16.

**O dev está correto sobre o que ela cobre** — e verifiquei o conteúdo, não o nome:
`when1001FolderCandidates_thenEleventhWindowIsRefused` faz `seedFolders(999)`, e o comentário do teste
vizinho `whenFolderListingIsWindowed_thenBudgetIsTheSame` (linhas 152-155) é explícito: *"root + open
branch + 998 descendants = exactly 1000 candidates, the whole budget. RF-01: the root is a candidate
and is not a row, so 1000 candidates answer 999 rows. That 1/1000 is the documented price of hiding it
(INV-11)"*. Ou seja: a classe **fixa o preço** da raiz, e foi reescrita no L1.

**O teste novo do G-04 é duplicata?** Não — é **quase-duplicata de mecanismo, não de poder de detecção**,
e a §2 mostra por quê:

| | `AclPerformanceIT.when1001FolderCandidates` | `RootVisibilityGateIT.whenTheBudgetFoldersPlusTheRoot` |
|---|---|---|
| Fixture | raiz + branch + 999 | 1.000 pastas, todas de 1º nível |
| Expectativa | 503 | 503 |
| Detecta filtro no repositório | ✅ (reproduzido) | ✅ (reproduzido) |

Os dois detectam a mesma mutação. **A duplicata se justifica**, por um motivo que é o mesmo que fez o
`AclPerformanceIT` justificar a si mesmo: **propriedade de invariante**. O `G-04` é o gate **do L1**; se
a defesa da invariante do L1 viver só num gate de outro lote, uma reordenação de lotes, um `-Dtest=` de
CI ou um recorte de suíte pode rodar o `G-04` sem o `AclPerformanceIT` — e o L1 passa sem verificação.
Custo: ~1.000 inserts, poucos segundos. Benefício: a invariante do L1 é verificada **no gate do L1**.

Isso é exatamente o que o dev escreveu na §17.4.4 ("o que faltava era o detector no gate do L1") e é a
razão certa. **Registrado como aprovado.**

---

## 8. H3 não foi executado — **Concordo com H3 curto separado, com uma condição**

**Concordo em não exigir H3 completo agora**, por três motivos verificáveis:

1. **Nenhum código de produção do backend mudou** nesta correção. O que mudou em `document/impl` foi
   **zero** — confirmei por diff contra backup (vazio) e baseline reconferido 48/48. Os 4 testes novos
   são **gate**, não produto. H3 existe para pegar tela quebrada, rota duplicada, header faltando, i18n
   não aplicado — nenhum desses mudou.
2. **O H3 completo de 12 passos é de L8-09** (`TASKS-022:259`, único lote com H3 obrigatório), e ele
   pressupõe `L8-01..L8-08` — ou seja, pressupõe o frontend que ainda **não** está pronto
   (`FolderMoveDrawer` synthetic, "Meus Documentos" de L8-03, tela de 503 de RF-09). Rodar os 12 passos
   hoje mediria telas que não são as do produto final.
3. **H3 é o único harness que pega a classe de defeito que o 🔴-01 era** — e essa classe **não existe
   mais** no código: não há mais nó raiz para renderizar, não há mais dica obsoleta, não há mais destino
   ausente. O `resolveTopLevelId` quebrado silenciosamente (§3.3) **é** uma classe que só o browser pega,
   e por isso ele justifica o H3.

**A condição que eu exijo** (é o que faz o H3 curto valer em vez de ser enfeite):

> O H3 curto **tem** de exercitar o drawer de mover com o payload real do backend de L1 e afirmar três
> coisas na tela: (a) o seletor de upload **não** mostra raiz nem dica; (b) o drawer de mover **tem** a
> entrada "Primeiro nível" **e** ela envia o id da raiz — provando, no browser, que `resolveTopLevelId`
> funciona contra o payload real, que é exatamente o contrato não fixado em §3.3; (c) **Network** sem
> 4xx/5xx e **Console** sem `[ERROR]`/`[WARN]`.

O passo (b) **é** a verificação que falta hoje, e é a que transforma a dívida da §3.3 de "lógica correta
mas não testada" para "comprovadamente funcionando no estado de hoje". Sem ele, o H3 curto é retrabalho
de tela.

**Fora disso**: o L1 pode ser declarado fechado. H3 completo fica em L8-09, como já estava.

---

## 📈 Performance & Arquitetura

- [x] **Complexidade introduzida?** Nenhuma. `resolveTopLevelId` tem 8 linhas, sem estado, sem cache,
      O(n) sobre o **topo** da lista (early return no primeiro `depth === 1`). `flatNodes` não mudou.
- [x] **Overhead no payload?** Nenhum. Nenhuma requisição extra, nenhum campo novo. O `topLevelId` é
      derivado de um `store.tree` já carregado — o `onMounted:77-79` que busca a árvore não mudou.
- [x] **Backend: `document/impl` tocado por esta correção?** **Zero.** `FolderRepository.java` com 266
      linhas, idêntico ao estado anterior (diff vazio contra backup, três mutações desfeitas).
      `HiddenStructuralRow` intocado.
- [x] **A entrada sintética entra em algum índice de busca?** Não. `flatNodes` não a inclui; nenhum
      `findNode` a alcança; `excludedIds` não a produz. Ela só existe entre a montagem e o `@change`.
- [x] **Débito de performance nos testes?** Os 4 testes novos acrescentam ~1.000 inserts
      (`seedExactlyBudgetFolders`) e 2 páginas de grid. `AclPerformanceIT` já fazia isso. Custo de
      suite: segundos, dentro do perfil existente.
- [x] **Breaking change de API?** Nenhum novo. O `parentId` de primeiro nível **continua** o pai físico
      (§3.1) — que é o que mantém `resolveTopLevelId` e `parentVisible` coerentes entre si.

---

## 🔎 O que não foi verificado

- `[A CONFIRMAR]` **Cascata truncada "D-real"** não re-executada por mim. A versão literal (D-literal) é
  a que decide a questão do mutante equivalente e **foi** reproduzida. O mecanismo da D-real é
  independente do detector novo, e o dev a mediu com o mesmo protocolo.
- `[A CONFIRMAR]` **Contagem global de 1.539 testes** não re-executada (H1 completo). Re-executei os
  **4 IT** que as mutações tocam (48 testes) + a suíte frontend completa (878) + `npm run build`.
  **878 conferida por mim**; **1.539** aceita com ressalva, por impossibilidade de tempo.
- `[A CONFIRMAR]` **`backend/document/impl` não está versionado no git.** Achado de processo, fora do
  escopo funcional, mas que **enfraquece a rastreabilidade desta revisão inteira**: `git ls-files
  backend/document/impl` → **0 arquivos**; `git status` mostra `?? backend/document/impl/`. O
  `FolderRepository.java` — onde vivem as três mutações que medi — **não tem histórico git**. Não foi
  introduzido por esta correção (é estado pré-existente do repositório) e não é 🔴, mas o orquestrador
  precisa saber: **a invariante que este lote defende está em código não commitado**, e qualquer revisão
  que se apoie em `git diff` (inclusive a minha, que por isso usou backup) não a alcança. Recomendo
  commitar antes do Archive.

---

## ✅ Verificações re-executadas (não aceitas por relato)

| Verificação | Resultado |
|---|---|
| Baseline 4 ITs (após restore) | 🟢 **48** testes, 0 F / 0 E / 0 S · `BUILD SUCCESS` |
| Mutação **A** (`findCompanyWindow:102`) | 🔴 G-04 11/12 · 🔴 AclPerformance 15/16 · 🟢 IT-17 4/4 · 🟢 AclPage 16/16 |
| Mutação **D-literal** (`updateSubtreePaths:192`, param ligado) | 🟢 **48/48** — mutante equivalente confirmado |
| Mutação **D inválida** (literal de enum) | 🔴 4/4 com **HTTP 500** — falso-vermelho, não detecção |
| Mutação **ordem** (`ORDER BY f.name`) | 🔴 G-04 11/12, só `whenTheGridIsPaged_thenTheTotalOrderIsPreserved` |
| Restore | `diff` vs backup **vazio** · 266 linhas · baseline reconferido verde |
| `npm run test:run` | 🟢 **100 arquivos / 878 testes**, exit 0 |
| `npm run build` | 🟢 `✓ built in 3.96s`, exit 0 |
| `grep -rn rootDisabled src/` | 1 ocorrência (asserção negativa `FolderTreeSelect.spec.ts:59`) |
| `grep -c isRoot FolderTreeSelect.vue` | **0** |
| `FolderTreeNodeDTO` / `FolderWebMapper` / `FolderServiceImpl.tree` | `parentId` físico verbatim; `SPEC-022:189,469` manda publicar |
| `grep 'parentId' … --include='*IT.java' \| grep jsonPath` | **1**, em `FolderControllerIT:297` (mapper mockado, `findById`) |
| `AclPerformanceIT` contagem | **16** (7 + 7 `@Nested P95` + 2 `@Nested Deadline`) — não 14 |
| `requireReadableRoot` assinaturas | `FolderServiceImpl:582` → `FolderEntity`; `DocumentServiceImpl:370` → `UUID` + `:378 requireReadableRootEntity`. 🟡-01 **fechado**: a §17 está correta |
| `isDisabled` no sintético | Não aplicado, **e está certo** (§5) |
| Portas | `8080 free`, `5173 free` — nenhum processo iniciado por esta revisão |

**Nenhum `pkill -f` foi usado.** Nenhum servidor foi iniciado (frontend por suíte, backend por Failsafe
+ Testcontainers). O container `atlas-ecm-postgres` é infraestrutura **pré-existente**, não foi iniciado
nem tocado por esta revisão.

---

## 📌 Ações para o Orchestrator

1. **Aceitar a retratação**: a mutação A **já** era rejeitada por `AclPerformanceIT`; o `must_fix` do
   `REVIEW-L1-022` (JSON) estava mal construído e **não deve** ser preferido ao do dev.
2. **§3.3 — 1 assert de 2 linhas** em `RootVisibilityGateIT.whenTreeIsProjected_thenItStartsOnTheFirstLevel`:
   `jsonPath("$[*].parentId")` contendo `FIXTURE_ROOT`. **Antes de L6-01.** É o que impede o
   `resolveTopLevelId` de quebrar em silêncio quando L6 emitir `parentId = null`.
3. **§6.4 — corrigir 1 frase** da `DELTA-SPEC §17.2`: "não é regressão de L1" → "estreitamento de
   cobertura", com o caso e o sintoma. Sem mudança de código. **No Archive**, senão o `.doc/` herda a
   afirmação errada.
4. **§6.3 — L1 pode fechar.** A dívida é nomeada, datada, com gatilho, e o cenário que motivou a
   feature **não** a sofre. **§8 — H3 curto separado** com os 3 passos, antes do Archive; H3 completo
   permanece em L8-09.
5. **Commitar `backend/document/impl`.** Está `??` no git, sem histórico.
6. **Falso-vermelho** (§2): mutação com JPQL inválido produz 500 e parece detecção. Registrar junto da
   lição do `-pl` sem `-am` da §17.6.

```json
{
  "approval_status": "APPROVED",
  "critical_issues_count": 0,
  "closed_from_previous_review": ["🔴-01", "🔴-02", "🟡-01", "🟡-03", "🟡-04", "🟡-05", "🟡-06", "🟢-03"],
  "retracted_from_previous_review": [
    "A mutação A NÃO era inde detectada: AclPerformanceIT.when1001FolderCandidates_thenEleventhWindowIsRefused já a rejeitava (503 -> 200), confirmado por reprodução",
    "A mutação D-literal é mutante equivalente: nenhum teste pode rejeitá-la, e não representa defeito que o usuário sentiria",
    "As mutações B e C são mutantes equivalentes pelo mesmo motivo"
  ],
  "open_non_blocking": [
    "🟡 o contrato parentId de pasta de primeiro nível não é fixado por teste algum (SPEC-022:189 manda publicá-lo); 1 assert em G-04 fecha antes de L6-01",
    "🟡 a §17.2 da DELTA-SPEC chama a dívida de 'não é regressão'; é estreitamento de cobertura — corrigir a frase no Archive"
  ],
  "must_fix_before_archive": [
    "Acrescentar assert de parentId == FIXTURE_ROOT no teste de arvore do G-04",
    "Corrigir a frase de classificacao da divida na DELTA-SPEC 17.2",
    "Commit de backend/document/impl, hoje nao versionado"
  ]
}
```
