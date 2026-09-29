# HARNESS REPORT — Fechamento dos gaps residuais do L1 (feature 022)

**Data**: 2026-09-29 · **Executor**: `developer-engineer` · **Alvo**: gaps 1..6 do
`REVIEW-L1-022-CONFIRMATION` (1 🔴 latente, 5 🟡) · **Natureza**: fechamento de review, não lote novo

---

## H1 — Suite Completa

**Comando canônico** (rodado de `backend/`, `install` de todos os módulos antes das ITs):

```bash
./mvnw -o clean install -Dintegration.test.skip=false -Pintegration
→ [INFO] BUILD SUCCESS
→ [INFO] Total time: 03:42 min
```

### Breakdown reconciliado (contagem por **XML**, ver GAP 4)

| Camada | Testes | F | E | S |
|---|---|---|---|---|
| **unit** (surefire, 17 `*-reports`) | **907** | 0 | 0 | 0 |
| **it** (failsafe, 2 `*-reports`) | **633** | 0 | 0 | 0 |
| **TOTAL** | **1540** | **0** | **0** | **0** |

**Reconciliação contra o baseline 1539**: delta **+1**, e é exatamente um teste —
`RootVisibilityGateIT.whenFirstLevelFolderIsProjected_thenItPublishesTheRootIdAsParent` (GAP 1).
Nenhuma outra contagem mudou: `AclPerformanceIT` continua **16** (o GAP 3 reescreveu o *conteúdo*
do teste, não o seu número), `FolderSubtreePathRewriteIT` 4, `AclPageProjectionIT` 16.

**Comando de contagem oficial** (novo, GAP 4):

```bash
cd backend
python3 scripts/count-tests.py           # breakdown por módulo + divergências
python3 scripts/count-tests.py --quiet   # exit 1 se F/E/S ou divergência desconhecida
→ TOTAL testes = 1540 | falhas = 0 | erros = 0 | skips = 0   (exit 0)
```

**Zero tolerância a skip disfarçado**: 0 skips. As únicas coisas que alterariam o total sem
alterar o resultado seriam `@Disabled`/`assumeTrue` — **nenhum** foi introduzido neste lote
(nenhum arquivo de produção ou de teste de produção foi editado no total, exceto as duas
mutações, revertidas com `diff` vazio).

**Frontend**:

```bash
cd frontend
npm run test:run  → Test Files 100 passed (100) | Tests 878 passed (878)   exit 0
npm run build     → ✓ built in 4.51s                                          exit 0
```

**100 arquivos / 878 testes** — igual ao baseline. **Nenhum arquivo frontend foi tocado neste
lote**: os gaps 1, 3 e 4 são de teste backend e de artefato; os gaps 2, 5 e 6 são de DELTA.

---

## H2 — Débito pré-existente

Rodada de baseline antes de qualquer edição: **0 falhas**. Nenhum saneamento necessário
(H2.3 não se aplica).

---

## H3 — E2E Greenfield

**Não executado**, com o motivo que o próprio `REVIEW-L1-022-CONFIRMATION` §8 expôs (aceito
por mim como condição, não como desculpa):

- Nenhum código de **produção** mudou neste fechamento. As duas mutações foram revertidas
  byte-a-byte (`diff` vazio, `grep -rn MUTATION document/` → **0**).
- Os gaps são de **cobertura de teste** e de **honestidade de artefato**. A classe de defeito que
  H3 existe para pegar (tela quebrada, rota duplicada, header faltando, i18n não aplicado) **não
  mudou**: o contrato do `parentId` foi agora *fixado* no backend, o que torna o
  `resolveTopLevelId` **verificável** — mas a verificação de que ele funciona **no browser contra o
  payload real** é o H3 curto, e ele permanece condição de Archive conforme a §8.
- O H3 completo de 12 passos é de **L8-09** e pressupõe `L8-01..L8-08` (frontend que ainda não
  existe).

**Processos**: `8080 free`, `5173 free`. Nenhum servidor foi iniciado. Nenhum `pkill -f` usado.
`hive-redis`, `hive-redis-insight`, `rabbitmq`, `portainer` **intocados** (verificado por
`docker ps` antes e depois); `atlas-ecm-postgres` é infraestrutura pré-existente.

---

## H4 — Avaliação Contínua

| Área | Veredito |
|---|---|
| Telas | n/a — nenhum arquivo frontend tocado. O 🟢 do rótulo "Raiz" (GAP 5) está registrado em DELTA §17.3 item 1 para L8-02 |
| Regras de negócio | ✅ GAP 1 fecha a pré-condição de RF-06 no backend. GAP 3 fecha INV-11 (o preço da raiz candidata) com assert que discrimina |
| Lógica | ✅ GAP 1: a deformação silenciosa (pai `null` = pai ausente do mapa) deixa de ser indetectável. GAP 4: a contagem deixa de mentir em 99 testes |
| Performance | ✅ Nenhuma regressão. Os testes novos acrescentam ~1.000 inserts na IT, custo de segundos, já coberto pelo perfil existente. `AclPerformanceIT` não ganhou fixture — a fronteira anda **uma** linha |
| **H4.1 (SQL/N+1)** | ✅ **Nenhuma query nova.** `FolderRepository` intacto: 266 linhas, `diff` vazio, zero método e zero `@Query` novos |
| **H4.1 (transações)** | ✅ `requireReadableRoot` nos **9** call sites, inalterado (7 em `FolderServiceImpl`, 2 em `DocumentServiceImpl`) |

---

## GAP 1 🔴 latente — `parentId` de primeiro nível nunca foi fixado por teste

**Fechado.** `RootVisibilityGateIT.whenFirstLevelFolderIsProjected_thenItPublishesTheRootIdAsParent`
afirma, contra payload real (não mock), que os nós de `depth 1` do `tree` trazem
`parentId` = **id da raiz lido por JDBC** (`SELECT id FROM folders WHERE code = 'ROOT'`), não a
constante de fixture.

Ler do banco e não da constante é deliberado: a constante só provaria que o fixture concorda
consigo mesmo, e a linha do banco prova que o valor é a raiz **física** — uma constante
desatualizada após um reparo de raiz mandaria o cliente para um id inexistente. O predicado é
`code = 'ROOT'` (o mesmo que a projeção oculta) e não `parent_id IS NULL`, que passaria mesmo se a
linho tivesse deixado de ser a raiz estrutural.

### Prova por mutação — **VERMELHO** (2 saídas)

**Mutação**: `FolderWebMapper.toTreeNodeDTO` passa a emitir `parentId = null` para `depth == 1`
(é exatamente o que L6-01 poderia fazer para satisfazer `parentVisible = false`).

```bash
# 1) instalar o módulo mutado ANTES da IT — sem -am roda o jar velho e dá falso-verde
./mvnw -o -q install -pl document/web/internal -am -DskipTests
INSTALL_EXIT=0

# 2) rodar a IT
./mvnw -o verify -pl bootstrap -Pintegration -Dit.test=RootVisibilityGateIT
```

**Saída 1 — a IT (13 testes, 1 vermelho, o novo):**

```
[ERROR] Tests run: 13, Failures: 1, Errors: 0, Skipped: 0 -- in ...RootVisibilityGateIT
[ERROR] ...RootVisibilityGateIT.whenFirstLevelFolderIsProjected_thenItPublishesTheRootIdAsParent
  -- Time elapsed: 0.173 s <<< FAILURE!
java.lang.AssertionError: JSON path "$[0].parentId" expected:<b0000000-0000-4000-8000-000000000002> but was:<null>
[ERROR]   ...:139 JSON path "$[0].parentId" expected:<...0002> but was:<null>
[ERROR] Tests run: 13, Failures: 1, Errors: 0, Skipped: 0
[INFO] BUILD FAILURE
```

**Saída 2 — o corpo real do payload, impresso na falha** (prova que a mutação é a do L6 e que o
assert pega, e que `depth 2` ficou intacto):

```json
[{"children":[{...,"depth":2,"id":"...0001","parentId":"...0002"}],
  "depth":1,"id":"...0001","parentId":null},
 {"children":[],"depth":1,"id":"...0004","parentId":null}]
```

Os **dois** nós de `depth 1` com `parentId: null`; o de `depth 2` com o pai intacto. Os outros 12
testes da classe ficaram **verdes** — o assert novo é o único discriminante.

**Restore + baseline reconferido**: `diff` contra backup **vazio**, 13/13 verde, `BUILD SUCCESS`.

### `parentVisible` — deliberadamente NÃO afirmado

`grep -rn parentVisible backend/ --include='*.java'` → **3 ocorrências, todas em prosa de Javadoc**
do teste novo. O **campo não existe** em `FolderTreeNodeDTO` — é **RF-06, lote L6**. Inventá-lo
agora violaria "não implemente L2..L8" e criaria contrato antes do lote dono. O que L1 fixa é a
**pré-condição** de RF-06: L6 pode qualificar o `parentId`, não pode mais apagá-lo em silêncio.
Registrado em DELTA §17.8.1.

---

## GAP 2 🟡 — §17.2 auto-contraditória

**Fechado**, sem código. A frase "não é regressão de L1" (que admitia, na mesma linha, que antes
era incondicional e hoje é condicional) foi substituída por prosa que declara o que era garantido,
o que passou a ser condicional, o ramo estreito onde morde, e por que é dívida e não bug (o caso
que motivou a feature não a sofre, e a correção exige contrato de API que a SPEC proíbe nesta
entrega). **DELTA §17.2.**

---

## GAP 3 🟡 — assert mascarado por compensação

**Fechado.** `AclPerformanceIT.whenFolderListingIsWindowed_thenBudgetIsTheSame` →
`whenFolderListingIsWindowed_thenTheRootCostsExactlyOneCandidate`, reescrito para andar a
**fronteira nos dois sentidos**:

- raiz + branch + **998** descendentes = **1.000 candidatos** → 200, 999 linhas;
- +1 descendente = **1.001 candidatos** → **503**.

O preço só é observável na fronteira, porque é o único lugar onde um único candidato muda a
resposta. Afirmar o total era o que produzia a máscara (1.000→999 e 999→999 dão o mesmo número).

Helper novo `seedOneMoreFolder()` — uma única linha, mesmo ramo e mesma profundidade de
`seedFolders(int)`, porque `seedFolders(999)` re-inseriria as 998 existentes e falharia na PK em
vez de mover a fronteira.

### Prova por mutação — **VERMELHO** (2 saídas)

**Mutação**: filtro da raiz no repositório, `AND f.code <> :hiddenCode` em
`FolderRepository.findCompanyWindow`, com **parâmetro ligado** (nunca literal de enum — o
literal produz HTTP 500 e é **falso-vermelho**, armadilha registrada em
`REVIEW-L1-022-CONFIRMATION` §2).

```bash
./mvnw -o -q install -pl document/impl -am -DskipTests
INSTALL_EXIT=0
./mvnw -o verify -pl bootstrap -Pintegration -Dit.test=AclPerformanceIT,RootVisibilityGateIT
```

**Saída 1 — as três vermelhas, incluindo a que era mascarada:**

```
[ERROR] Tests run: 13, Failures: 1, ... -- in ...RootVisibilityGateIT
  ...whenTheBudgetFoldersPlusTheRoot_thenTheListingIsRefused:271  Status expected:<503> but was:<200>
[ERROR] Tests run: 14, Failures: 2, ... -- in ...AclPerformanceIT$P95LatencyBudget
[ERROR] Tests run: 13, Failures: 2, ... -- in ...AclPerformanceIT
  ...whenFolderListingIsWindowed_thenTheRootCostsExactlyOneCandidate:201  Status expected:<503> but was:<200>
  ...when1001FolderCandidates_thenEleventhWindowIsRefused:212              Status expected:<503> but was:<200>
[ERROR] Tests run: 29, Failures: 3, Errors: 0, Skipped: 0
[INFO] BUILD FAILURE
```

**Saída 2 — a asserção que reprova, com o número do arquivo e da linha**, provando que o vermelho
vem da asserção esperada e **não** de JPQL inválido / HTTP 500:

```
[ERROR]   AclPerformanceIT.whenFolderListingIsWindowed_thenTheRootCostsExactlyOneCandidate:201
            Status expected:<503> but was:<200>
[ERROR]   AclPerformanceIT.when1001FolderCandidates_thenEleventhWindowIsRefused:212
            Status expected:<503> but was:<200>
[ERROR]   RootVisibilityGateIT.whenTheBudgetFoldersPlusTheRoot_thenTheListingIsRefused:271
            Status expected:<503> but was:<200>
```

29 testes, 3 vermelhos. O teste que **era mascarado** está na lista. Antes desta mudança, ele ficava
verde sob esta mutação.

**Restore**: `FolderRepository.java` → 266 linhas, `diff` **vazio** contra backup.

---

## GAP 4 🟡 — `.txt` do Failsafe reporta 0

**Escolha: invariante de contagem por XML, com script que a aplica.** Não a correção do plugin.

**Por quê — causa raiz verificada, não estimada:** [SUREFIRE-3356]. Containers `@Nested`
compartilham o `sourceName` da classe externa e o Surefire abria/fechava um *test set* para cada
um, zerando o `.txt` externo; o XML segue certo porque acumula por *history map*. O fix é o PR
apache/maven-surefire#3454, **mesclado em 2026-09-14** — depois do **3.6.0** (2026-08-31), última
release. **Verificado por bytecode**: `surefire-junit-platform-3.6.0.jar` **não** contém
`isSurefireTestSetContainer`. **Não há release com a correção**; subir o plugin para uma
não-released trocaria risco conhecido por desconhecido em todo o reactor, por um defeito que só
afeta um arquivo de saída cosmético.

**Alcance real — maior que o do review**: **5 classes** com `@Nested`, **99 testes**
subnotificados por quem conta `.txt` (`AclPerformanceIT` 16,
`PermissionApplicationServiceImplTest` 41, `AclResolutionSnapshotServiceTest` 19,
`AclManageGuardTest` 15, `FolderOwnerMappingTest` 8). O review reportou só a primeira.

**O que foi feito**: `backend/scripts/count-tests.py` é a contagem oficial. Enumera **todos** os
`*-reports` de surefire **e** failsafe (o `bootstrap` roda os dois e os dois somam), conta por
**XML**, e **compara com o `.txt` de cada classe falhando** se alguma divergir sem causa
explicada. A lista de `@Nested` é lida do **código**, não mantida à mão: classe nova com
`@Nested` entra sozinha e o gate continua valendo. Divergência sem `@Nested` é **desconhecida** e
derruba o exit code.

```bash
cd backend
python3 scripts/count-tests.py           # breakdown por módulo + divergências
python3 scripts/count-tests.py --quiet   # exit 1 se F/E/S ou divergência desconhecida
```

Saída: `TOTAL testes = 1540 | falhas = 0 | erros = 0 | skips = 0`, exit **0**.

**Bug encontrado e corrigido durante a implementação**: a primeira versão derivava o caminho do
`.txt` como `xml[:-4] + ".txt"`, o que produz `TEST-*.txt` — arquivo que não existe, porque só os
`.xml` levam o prefixo `TEST-`. A checagem de divergência **nunca disparava** e o gate passava
verde sem medir nada. Corrigido para `<FQN>.txt`; a armadilha está documentada no script.

---

## GAP 5 🟡 — rótulo "Raiz" do breadcrumb

**Registrado** em DELTA §17.3 item 1, como 🟢 com dono nomeado (`TASKS-022:252`, L8-02): a
imprecisão é que **no topo a barra diz "Raiz" como página atual enquanto a listagem logo abaixo
mostra pastas de primeiro nível** — o rótulo nomeia um contêiner que não é exibido. Não é nó
fantasma, não publica id, não quebra navegação.

**`FolderBreadcrumb.vue` NÃO foi tocado neste lote** — confirmado por **mtime**
(`2026-09-12 17:57`, contra `2026-09-28 21:04..21:07` dos arquivos que o L1 de fato alterou) e por
`git` (arquivo não rastreado, sem diff). `goRoot()` continua emitindo `navigate, null` → home,
sem id.

---

## GAP 6 🟡 — dívida do "destino de topo indisponível"

**Análise confirmada por leitura de código** (não por relato):

- `FolderServiceImpl.create:164` — `parentId == null` resolve para `loadRoot(companyId)`, logo
  `depth = parent.getDepth() + 1 = 1`. **Toda pasta criada na home é de primeiro nível.** O tenant
  do bug reportado *tinha* a pasta que o usuário não via — e ela é de primeiro nível.
- `FolderMoveDrawer` abre a partir de uma **linha** de `FolderListView`. Tenant sem nenhuma pasta
  visível não tem linha, logo **o drawer nem abre**.
- A área pessoal (L3/L4) é `parent_id` = raiz, portanto **primeiro nível**, visível ao dono: garante
  um nó de `depth === 1` assim que existir.

**Ramo em que morde** (estreito e real): usuário com **pasta de profundidade ≥ 2 visível e nenhum nó
de profundidade 1 visível** — exige ramo fechado (`inherit_permissions = false`) com grant direto
num nó profundo. Aí `tree` devolve o nó profundo como topo, `resolveTopLevelId` devolve `null`, e o
drawer **diz** "destino indisponível" (`data-testid="move-dest-top-level-unavailable"`) em vez de
oferecer controle quebrado. Degradação honesta, sintoma nomeado.

**Registrado** em DELTA §17.2, junto com a reescrita do GAP 2: é **estreitamento de cobertura**
(garantia saiu de "sempre" para "sempre que exista"), não "não é regressão". Gatilho: primeira linha
de §8 cujo gatilho seja "a raiz precisa ser identificável pelo cliente". Fechá-la exige contrato de
API que a SPEC proíbe nesta entrega (§API: "não há endpoint novo").

---

## H5 — Brain

`brain_store` executado ✅ — **2 notas**, camada `estudos`, scope `global`:

| Path | Conteúdo |
|---|---|
| `estudos/global/atlas-ecm/testes/assert-mascarado-por-compensacao` | o padrão do assert que "bate" porque **dois erros se compensam** (1000→999 vira 999→999), por que a forma de fechar é afirmar o **mecanismo** (o preço) e não o **resultado** (o total), a fronteira como único ponto observável, 4 sinais de reconhecimento, a armadilha irmão do falso-vermelho por JPQL inválido, e a relação com detector-cego-por-construção |
| `estudos/global/atlas-ecm/testes/surefire-txt-zero-em-classes-com-nested` | SUREFIRE-3356, o `.txt` zerado em classe com `@Nested`, por que a lista de divergências conhecidas tem de ser **derivada do código** e não mantida à mão, a verificação por bytecode do `javap`, e as duas armadilhas de contagem (prefixo `TEST-` e glob por classe) |

Health check pós-store: **344 notas**, embedding coverage **99.77%**, Ollama alcançável, fila
drenada. Brain disponível.

---

## Conclusão

- **Os 6 gaps** (1 🔴 latente + 5 🟡) **fechados**.
- **2 provas por mutação**, ambas **VERMELHAS**, com as duas saídas anexadas e o comando exato.
  Zero falso-verde (ambos os `install -pl <módulo> -am` antes da IT) e zero falso-vermelho
  (parâmetro ligado no JPQL, sem literal de enum).
- **H1**: `BUILD SUCCESS`, **1540 testes** (unit 907 / it 633), **0 F / 0 E / 0 S**, reconciliado
  contra 1539 com delta **+1** nomeado. Frontend **100 arquivos / 878 testes** + `build` verde.
- **H2**: sem débito pré-existente.
- **H3**: não executado, com o motivo aceito na §8 da confirmação. **Processos finalizados**:
  `8080 free`, `5173 free`; nenhum servidor iniciado, nenhum `pkill -f`; `hive-redis` /
  `hive-redis-insight` / `rabbitmq` / `portainer` intocados.
- **Nada fora do escopo tocado**: `SPEC-022`, `ADR-022`, `ADR-023`, `PLAN-022`, `TASKS-022`,
  `.agents/rules/`, `workflow-state.json` — **intactos**. `parentVisible` **não** criado (RF-06/L6).
  Nenhuma migration nova. Nenhum arquivo frontend tocado.
- **Invariantes preservadas**: `FolderRepository` com **266 linhas**, `diff` vazio, **zero** método
  e **zero** `@Query` novos; `requireReadableRoot` nos **9** call sites.

**Bloqueios remanescentes**: nenhum para o Archive. Dois itens **pré-existentes** que não são
deste lote e seguem abertos para o orquestrador decidir:

1. `backend/document/impl` (e `document/web/internal`) **não estão versionados no git** — a
   invariante que este lote defende vive em código sem histórico. Commit antes do Archive.
2. **H3 curto** (§8 da confirmação): exercitar o drawer de mover contra o payload real e afirmar
   que ele **tem** a entrada "Primeiro nível" e **envia o id da raiz**, mais Network/Console limpos.
   É a verificação que falta para a dívida do GAP 6 deixar de ser "lógica correta mas não testada".
   O GAP 1 fecha o contrato **no backend**; o H3 fecha a derivação **no browser**.
