# Brain — pendente de replay (B7.3-UX-B)

> **Brain MCP em 410** durante este batch (o mesmo bloqueio do B7.3-UX-A). Gravado aqui para replay
> pelo orchestrator. Nenhum retry em loop; nenhum arquivo de produção foi alterado por causa da
> indisponibilidade.

## 10. `regras` · `atlas-ecm/frontend/data-table-narrow-layout` · scope=`projetos`

### Contexto
`BaseDataTable` compartilhado renderizava `min-w-[720px]` dentro de `overflow-x-auto`. Em 375×800 a
coluna "Ações" ficava em `left=505..601` e `elementFromPoint` no centro devolvia `null`: alvos de
44×44 **inalcançáveis**. UX-B83-P1-01.

### Decisões
1. **Card-linha abaixo de 768px, escolhido em JS (`useMediaQuery`), não em classe `md:`.** Renderizar
   as duas layouts ao mesmo tempo colocaria um gêmeo `display:none` de cada ação no DOM: ele continua
   com o `data-testid` da linha, passa na asserção de tamanho e não é clicável — "corrigido na tela,
   inalcançável no DOM". Uma única fonte de layout por viewport.
2. **O hospedeiro pergunta o breakpoint; a tabela não empurra o seu conteúdo.** Slot é compilado no
   escopo do hospedeiro, então `provide/inject` da tabela **não alcança** a ação da linha. A tentativa
   inicial foi `provide`/`inject` e só o teste Browser revelou que não funciona. A solução é um
   composable com **uma constante de breakpoint** (`DATA_TABLE_WIDE_QUERY`) lida pelos dois lados.
3. **O card tem que forçar o wrap do conteúdo da célula** (`[&>*]:flex-wrap`). Sem isso o `<span
   class="inline-flex">` das ações (3 botões + gaps) é um filho indivisível e transborda o card: medido
   em `/usuarios` e `/grupos` com a última ação em `right=402` numa viewport de 375. Wrap do próprio
   texto não resolve filho indivisível.
4. **A revelação por hover é metade do defeito.** Cinco listagens revelavam as ações com
   `opacity-0 group-hover:opacity-100`. Card não tem `group` e toque não tem hover: a ação ficaria no
   card, com largura total, clicável e **invisível**. `useRowActionRevealClass()` centraliza os dois
   formatos, e o padrão é do componente compartilhado — o harness encontrou isso em `/grupos` **depois**
   de a correção de layout já estar verde.

### Prevenção
- Ao trocar a *estrutura* de um componente compartilhado, audite **as duas metades**: onde o conteúdo
  fica e **como ele aparece**. O harness do A mediu posição; o ajuste seguinte inventou um segundo
  defeito de visibilidade, invisível para qualquer asserção de geometria.
- Teste de componente com `matchMedia` de happy-dom responde `true` a **toda** query, então a
  breakpoint precisa de um stub explícito (`src/test/viewport.ts`) para exercitar o layout estreito.
  E o stub precisa responder por query: um stub que devolve `true` para `min-width` e `max-width`
  seria complementar por construção, e um que devolvesse `true` para as duas não prova nada.
- Uma passagem de tela que **não renderiza listagem** (rota sem permissão para o papel) não pode
  reprovar um critério de layout: registre `noListing` com o texto que apareceu e exclua a tela do
  critério, em vez de afrouxar o critério ou sumir com a tela.

## 11. `regras` · `atlas-ecm/frontend/recovery-by-error-code` · scope=`projetos`

**A ação de recuperação é escolhida pelo código, nunca pela existência do erro** (UX-R06). Uma tabela
(`src/lib/errorRecovery.ts`) mapeia chave de i18n → `retry` | `orient` | `escalate`, com um teste que
exige cobertura de **todas** as 21 chaves de `acl.errors` e de todas as que o Drive produz: chave fora
da tabela significa um botão de retry adivinhado, que é exatamente o defeito.

Duas lições de medição:
- **5xx não é sinônimo de infraestrutura.** Um 503 genérico é transiente (retry); só o
  `ROOT_REPAIR_REQUIRED` é de provimento (escalonar). Tratar todo 5xx como infraestrutura mata o retry
  que funciona.
- O backend responde `ROOT_REPAIR_REQUIRED` na **mensagem** de uma `BaseException`, não em `code` —
  o mesmo formato que `aclMachineCode()` já deserializava. Token por *substring*, com a frase em volta.

## 12. `regras` · `atlas-ecm/frontend/anti-oracle-403-404` · scope=`projetos`

O backend colapsa em **404** "sem READ / outra empresa / inexistente" e usa **403** para MANAGE —
contrato documentado em `PermissionEndpointSupport`. A UI, porém, diferenciava os dois textos, o que
devolve ao painel o oráculo que o servidor removeu: um chamador que separa 403 de 404 aprende quais
ids existem. **Na leitura, 403 e 404 renderizam a mesma string neutra e o mesmo nó**; a capacidade
não se perde, porque `canManage` continua vindo do status e move a nota de somente-leitura. **Na
escrita, 403 mantém mensagem própria** — "você não consegue alterar o que já consegue ler" é outra
pergunta, e é o que P2-01 vai dar orientação.

Custo: 7 expectativas existentes (`aclService.spec`, `useAclPanel.spec`, `AclPanel.spec`)-throughput
trocaram `acl.errors.forbidden` por `acl.errors.noAccess` **no caminho de leitura**. Elas foram
atualizadas, não afrouxadas: continuam comparando a chave exata e a string exata.

## 13. `regras` · `atlas-ecm/design/badge-rank-vs-state` · scope=`projetos`

Cor semântica é **estado**. Uma escala ordinal de 4 níveis (privilégio) não usa rampa de cor: usa
tipografia. `aclLevelVariant` passou a devolver `custom` para todo nível e `aclLevelTypography`
carrega a hierarquia (peso + tracking). Efeito colateral bom: o nível "Gestão" deixou de ser o mesmo
vermelho do botão "Remover" na mesma linha, e o mesmo nível deixou de ser verde na tabela e âmbar no
modal. Confirmado no `DESIGN.md` (Fase 1): a escala de status é `--success`/`--warning`/`--danger`, ou
seja, estado — mas a cláusula "badge semântico = estado" é citada do **Pulse** pelo parecer e **não**
existe literal no `DESIGN.md` deste repo. Registrado para o próximo não procurar a frase.

## 14. `regras` · `atlas-ecm/harness/atribuicao-de-causa-por-medida` · scope=`projetos`

**Uma medição pode ser correta e a atribuição errada.** Numa primeira passada eu atribuí o transbordo
horizontal em `/usuarios` e `/grupos` à toolbar (UX-B83-P2-07) sem medir o culpado. A medição seguinte
nomeou o elemento: era o `span.inline-flex` das **ações da linha**, e a correção de wrap do card a
resolveu — o check de P2-07 passou. Escrever "isto é o item X" no detalhe de um check é uma afirmação
sobre a **causa**, não só sobre o sintoma: ou o culpado é nomeado (tag/classe/`right=`), ou a
atribuição não deve ser feita.

## 15. `regras` · `atlas-ecm/harness/reaper-mata-runner-com-stdout-piped` (reconfirmação) · scope=`projetos`

Reconfirmado pela 3ª vez: `run-b7-3-ux-b.mjs` (boot + browser + cleanup num processo só) é
SIGKILLado quando a stdout é piped; os checks completam e o `RESULTS.json` é escrito, mas o backend
java e o `harness-server.mjs` ficam órfãos. Limpeza por `lsof -ti :PORT` → conferir
`/proc/<pid>/cwd` → `kill -9`, com evidência em `port-evidence-b7-3-ux-b.txt`. O `pkill -f` continua
proibido.

---

# Rodada 2 (C1/C2/C3 + 🟡-1..8) — lições a acrescentar

> Brain MCP segue em 410. Sem loop de retry.

## 16. `regras` · `atlas-ecm/frontend/um-ref-de-erro-para-duas-falhas` · scope=`projetos`

**Um `error` compartilhado entre duas falhas é um bug de estado, não de estilo.** `useDriveBrowse`
tinha `error` só; `searchGlobal` escrevia nele e não limpava no sucesso. Três consequências medidas, e
nenhuma delas visível olhando a tela com calma: (a) uma busca global 5xx **desarmava "Nova pasta"** num
Drive carregado, com o motivo *"a criação fica disponível quando o Drive carregar"* — uma afirmação
que a própria tela acabara de refutar; (b) o empty sumia porque uma **busca** falhou; (c) o erro
**grudava** — uma busca posterior bem-sucedida não limpava, e a tela ficava em erro até navegar.
Correção: `listError` e `searchError` separados, e `loadFailed` derivado **só** do primeiro.

Corolário que custou um check: separar os refs **não** basta. O `searchGlobal` ainda reusava
`drive.loadError`, cuja copy é *"Não foi possível carregar o Drive"* — o harness mediu
`searchErrorText="Não foi possível carregar o Drive."` num DriveHealthy. A conflação sobreviveu à
correção porque a *mensagem* também é estado. `drive.searchError` novo, com recovery `retry` (repetir
a busca é o que resolve), e um teste que afirma `not.toContain(t('drive.loadError'))`.

## 17. `regras` · `atlas-ecm/harness/ausencia-de-scroll-nao-prova-que-nada-esta-clipado` · scope=`projetos`

**"A página não rola na horizontal" e "nada está clipado" são fatos independentes, e o segundo
implica o primeiro.** A toolbar do Drive vivia numa section `overflow-hidden`: `drive-new-folder` media
`right=444` numa viewport de 375 e `documentScrollsSideways=false` — clipado, não rolável, e por isso
**invisível** para o check que só contava scroll. O `.mjs` já avaliava `spilling` com o motivo
explícito ("a página rola na horizontal não é acionável"); o check é que não lia. Duas lições:
- Se o `evaluate` nomeia o culpado, **o check tem de assertar o culpado**. Medir e não assertar é o mesmo
  defeito do de medição-atribuída-errada (nota 14), com uma agulha diferente.
- O sintoma de um item é também a **evidência de que outro item está fechado**. `right=444` com
  `documentScrollsSideways=false` é a assinatura de clipagem; trata-lo como "P2-07 passou" porque a
  página não rola é declarar verde por ausência de evidência.

## 18. `regras` · `atlas-ecm/frontend/ux-r05-cta-que-depende-do-recurso-que-falhou` · scope=`projetos`

UX-R05 ("nenhum CTA cujo sucesso depende do recurso que falhou ao carregar permanece habilitado") é
literal, e a leitura literal inclui o **drop zone**, não só os botões. `onDrop` não tinha guarda: em
`ROOT_REPAIR_REQUIRED` o usuário arrastava um arquivo, o modal abria, e o POST repetia o mesmo 503.
A `:disabled="!currentId"` do upload também não segurava, porque `load()` faz `currentId = target`
**antes** do request e **não** limpa no `catch` — então navegar *para dentro* de uma pasta que falha é o
caminho em que o id sobrevive à falha. A suíte tem o caso de raiz **e** o de pasta, porque no de raiz
`currentId` é null e o teste passaria por vacuidade.

## 19. `regras` · `atlas-ecm/frontend/orient-mapeado-e-nao-implementado` · scope=`projetos`

Uma tabela de decisão que mapeia e um componente que **ignora** é o pior dos dois: a tabela documenta
a intenção, o componente faz o contrário, e o leitor (ou o revisor) conclui que está implementado.
`errorRecovery` classificava `noAccess` como `orient`; o painel renderizava `acl-retry`
incondicionalmente, e o check 15 media o banner anti-oracle *incluindo* "Tentar novamente" e chamava
aquele estado de acionável. Regra: **um mapeamento sem consumidor é débito, e o consumidor se prova por
teste que falha antes** — "a tabela cobre a chave" é condição necessária, nunca suficiente.

Os 2 testes que exigiam `acl-retry` foram **atualizados com o motivo**, não afrouxados: o critério
mudou do controle para *a ação que o estado merece*, e o estado não mudou. O novo teste deriva a
expectativa do **mapper real + tabela real** (`mapAclErrorCode(toAclError(...))` → `recoveryForErrorKey`),
em vez de restatar status→chave: assim os dois lados não podem concordar por um bug compartilhado.

## 20. `regras` · `atlas-ecm/harness/happy-dom-drope-o-dataTransfer-do-construtor` · scope=`projetos`

`new DragEvent('drop', { dataTransfer })` em happy-dom **descarta** `dataTransfer` (fica `undefined`).
Um teste de drop então passa "sem modal" pelos **dois** motivos — o guard funcionando e o payload
nunca tendo chegado — e o caso saudável (que deveria abrir o modal) quebra com um erro que não aponta
para a causa. Sintoma observado: `Cannot call setValue on an empty DOMWrapper` e um
`expected null not to be null` sem pista. Workaround: `new Event('drop', …)` + `Object.defineProperty
(event, 'dataTransfer', …)`, e **sempre** um caso saudável no mesmo `describe` para provar que o
payload chegou.

## 21. `regras` · `atlas-ecm/harness/porta-5433-aponta-para-schema-stale` · scope=`projetos`

O container `atlas-pg16` publica 5433 e o `postgres` publica 5432. O volume de `atlas-pg16` tem um
banco de **6 migrations** de um build antigo; Flyway recusa com *checksum mismatch* em `20260907001`.
O `postgres:5432` tem as **25 migrations** e valida. Uma nota de Brain que diz "Postgres em 5433" é
informação de ambiente e envelhece: **confirme com `select count(*) … from flyway_schema_history`
antes de tratar "banco fora do ar" como causa de falha de boot.** Nenhuma migration foi tocada — só
para qual instância já-migrada o harness fala.

---

# Rodada 3 (P1-06 + 🟡-1/2/3 + 🟢-1/2) — lições a acrescentar

> Brain MCP segue em 410. Sem loop de retry.

## 22. `regras` · `atlas-ecm/frontend/enumeracao-de-defeito-e-o-que-ela-deixa-de-fora` · scope=`projetos`

**Um item de parecer enumerado é um escopo, e o que ele não enumera vira escopo de outro item — duas vezes.** P1-06
listava `BrowseView.vue:201-206` (`min-h-[32px]`), `AclPanel.vue` e `GrantFormModal.vue`. ACL e Drive foram
corrigidos e o item foi declarado fechado com o harness medindo 11 alvos de 25×20 a 86×32 **abertos** em
`/usuarios` e `/grupos`: a enumeração nunca tinha falado das **listagens**. É literalmente o mesmo mecanismo que
deixou `TD-ACL-B73-08` (input de 36px) fora do escopo de P1-06, e a nota do próprio débito registra isso.

Duas formas de fechar a classe inteira, e as duas foram usadas:
1. **O floors vira derivado** (`ROW_ACTION_TARGET_SIZE`, um só lugar, seis listagens) em vez de 11 edições soltas.
2. **O teste mede o mesmo conjunto que o harness mede** — todo `button, a` dentro de um `row-card` — e falha com o
   nome do alvo e a classe. Uma linha nova amanhã sem a classe falha no `npm test`, não no próximo harness.

A lição de fundo: quando um item é corrigido e o check volta **vermelho** com alvos que ninguém tinha enumerated,
o item não estava corrigido — a **enumeração** estava incompleta. "Faltam alvos na medição" é um sinal sobre o
critério, não sobre o código.

## 23. `regras` · `atlas-ecm/frontend/piso-de-alvo-e-o-preco-da-escolha` · scope=`projetos`

44px não é um número, é uma escolha entre dois publics. O parecer prescreve `min-h-11 md:min-h-8`, e o bundle
pediu a **medição** da densidade antes de aceitar um alvo plano de 44px. Medido em 1280: a linha compacta é
`py-2` (16px) + borda (1px) + alvo. Com 32px → **49px**; com 44px planos → **61px** em toda listagem, ~25% de
altura a mais por página. O `md:min-h-8` preserva a densidade que já existia (`min-h-[32px]` e `min-h-8` são os
mesmos 32px) e dá 44px só onde há toque.

E o critério que mediu isso é **dirigido pelo conteúdo** — `linha <= alvo mais alto + 17` — não por um teto
absoluto, porque um teto absoluto não distingue "a linha cresceu" de "o alvo desta listagem já era maior". O
Drive mede 61px porque o gatilho do menu de linha é `min-h-11` **plano** desde a rodada 1, e isso não é desta
rodada. Um teto de 48px teria reprovado o Drive por um motivo pré-existente e escondido a regressão real.

## 24. `regras` · `atlas-ecm/harness/parseint-de-string-composta-e-nan` · scope=`projetos`

Um check que filtra por `parseInt("Usuários=49px(alvo 32px)")` obtém **`NaN`**, e `NaN > 48` é `false`: o check
**PASSOU reportando 61px**. O detalhe do PASS trazia o número que o criterio não conseguia ler. É a mesma classe
da nota 17 (a ausência de scroll não provava ausência de clipagem) e da nota 14 (medição certa, atribuição
errada): **um check precisa conseguir ler o próprio número.** Um `PASS` cujo detalhe o contradiz é o sintoma.
Regra: o check carrega valores numéricos em campos, e o detalhe os formata — nunca filtra sobre a string que o
próprio check montou.

## 25. `regras` · `atlas-ecm/harness/check-vacuuo-e-o-assertion-que-nao-pode-falhar` · scope=`projetos`

`const folderId = (await page.locator('[data-testid^="drive-menu-"]').first().getAttribute(...))` seguido de
`expect(Boolean(folderId))` é um PASS que **nunca falha**: `drive-menu-*` existe na linha da raiz do Drive, que
existe sempre. Ele passou em duas rodadas com aclaim "Pasta criada pela UI", enquanto a pasta **não aparecia em
lugar nenhum** da tela — o POST respondia 201 e a listagem continuava mostrando só "Raiz". Duas rodadas de
relatório asserting uma criação que ninguém via.

A regra: **um check de "criei X" tem que verificar X, não a existência de um id qualquer.** E a de perto: o
`parse` que estoura aqui foi `getAttribute('data-testid').replace(...)` sobre `.first()` — `.first()` é uma
afirmação sobre a tela que o check está medindo, e ninguém leu a tela. Onde `.first()` escolhe o alvo, o check
tem que dizer **qual** alvo escolheu.

Achado de fundo (relatado, não corrigido — mudança de backend está fora deste batch): `GET /folders/tree?depth=1`
responde com o nó raiz e `children: []`, e `depth=2` e `depth=3` devolvem exatamente o mesmo. Uma pasta criada
na tela inicial do Drive **não é alcançável a partir da tela inicial do Drive**; ela só aparece um nível abaixo.
Consequência para o harness: a única listagem vazia que ele consegue montar é uma pasta criada **dentro** de
outra pasta.

## 26. `regras` · `atlas-ecm/harness/ambiente-do-harness-nao-foi-o-que-o-harness-medeu` · scope=`projetos`

No meio de uma rodada, o container `postgres` de `/opt/programas/docker/docker-compose-vetor.yml` — que o harness
usava em `:5432` desde a rodada 1 — foi **removido** do Docker, e a porta foi tomada por um PostgreSQL 9.4 nativo
que alguém abriu no DBeaver. A rodada seguinte morreu com `relação "folders" não existe` em 14 das 21 chamadas de
`/folders/tree`, e o sintoma no browser era `ROOT_REPAIR_REQUIRED` numa tela cujo banco estava de pé duas rodadas
antes.

Duas lições:
- **`ROOT_REPAIR_REQUIRED` é um sintoma que mente sobre a causa.** O mapeamento é correto; o que o produziu foi
  uma tabela que não existia, não uma raiz faltando. Um check que falha assim tem de ser lido pelo `backend.log`
  antes de virar bug de produto.
- **O harness precisa do banco que ele é dono.** O `docker/docker-compose-postgresql.yml` deste repo existe para
  exatamente isso e Apply-onde-o-setup-não-sabe-durar. A instância do harness passou a ser a do projeto, isolada
  em `:5434`, com as 25 migrations aplicadas pelo boot do Flyway. Nenhuma migration tocada, nenhum
  `flyway repair` — só *qual instância já-migrada* o harness fala. E `pkill -f` continua proibido: a limpeza
  conferiu o dono por `cwd` e deixou o `hive` (`:8080`) e o DBeaver intactos.
