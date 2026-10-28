# REVIEW — Batch 4 · `metadata-rich-fields` (C-03)

> **Ciclo**: `.spec/backend/metadata-rich-fields/` · **Onda**: C-03 · **Batch**: 4 (`BE-17`..`BE-21`, F4 — o batch de autorização)
> **Autor do código**: `developer-engineer` · **Revisor**: `code-reviewer` (somente leitura — nenhum arquivo de código, teste ou artefato editado; a única escrita é este parecer)
> **Data**: 2026-10-28 · **Base**: `git diff` + 2 untracked sobre `HEAD@5b7206c` (`feat(metadata): batch 3 de C-03`)
> **Escopo do diff**: 11 arquivos — 9 modificados + 2 novos, todos em `access-control/{api,impl}` e `document/impl`
> **Régua**: `ADENDO-03` (`accepted`, 2026-10-27) + `SPEC.md` §3.4/§3.4.1/§3.10 + `TASKS.md` BE-17..BE-21 + `security-standard.md` §3.2/§3.2.4/§5.2/EX-01 + `backend-coding-standards.md`

---

## 1. Veredito

**APROVADO COM RESSALVAS** — **0 🔴**, **2 🟠**, **6 🟢**.

**Guarda de superfície: LEGÍTIMA** (não é afrouxamento) — §4.

O batch entrega exatamente os **três** elementos congelados do `ADENDO-03` §3, com as assinaturas literais e **nenhum quarto** ponto de autorização: `AclGate.loadIncludingDeletedTarget` (`AclGate.java:28-29`), `NodeInheritanceReader.inheritPermissionsIncludingDeleted` como `default` que **lança** (`NodeInheritanceReader.java:46-50`) e `AclContextAssembler.documentChainIncludingDeleted` (`AclContextAssembler.java:98-110`). O `resolve` único foi feito como a nota §8 pede (`AclGateImpl.java:77-92`), `load`/`require`/`resolvePage`/`filter` **não** mudaram de comportamento (§3 Q1), a cadeia é `documentChain` com **a única** troca da leitura e **prependada** (§3 Q5), e o repositório novo é JPQL parametrizada **com** `company_id` e **sem** `deleted_at` (§3 Q7).

As duas ressalvas não são de forma nem de contrato: uma é **guarda incompleta** (a superfície compara nomes, não assinaturas — a sobrecarga que o `ADENDO-03` §8.1(5) proíbe passaria) e a outra é **enforcement ausente** da lista fechada de chamadores que o `ADENDO-03` §8.1(7) declara (hoje só prosa; o único caller nasce em `BE-23`).

---

## 2. Método — o que foi reexecutado (não herdado, não somado de `.txt`)

| Prova | Comando / artefato | Resultado |
|---|---|---|
| Suíte canônica completa | `JAVA_HOME=…/21.0.8-zulu ./mvnw clean install` (workdir `backend/`) | **BUILD SUCCESS** · `Total time: 05:31 min` |
| Contagem unit (Surefire) | **sumário do Maven**, 18 módulos com `Tests run:` de topo | **1300**, `0/0/0` |
| Contagem integração (Failsafe) | **sumário do Maven**, `bootstrap` | **842**, `0/0/0` |
| Total | 1300 + 842 | **2142** — idêntico ao declarado (baseline 2128 = 1286 + 842) |
| Delta do batch — unit | `+4` `AclGateImplTest` (17→21) · `+4` `AclContextAssemblerTest` (6→10) · `+3` `NodeInheritanceReaderDefaultTest` · `+3` `DocumentNodeInheritanceReaderTest` | **+14** ⇒ 1286 + 14 = 1300 ✅ |
| Delta do batch — IT | `git status --short` não toca `bootstrap/src/test` nem `*/web/internal/src/test` | **0** ⇒ 842 ✅ |
| Módulos afetados isolados | `./mvnw -o test -pl access-control/api,access-control/impl,document/impl -am` | SUCCESS; `NodeInheritanceReaderDefaultTest` 3, `AclGateSurfaceTest` 5, `AclGateImplTest` 21, `AclContextAssemblerTest` 10, `DocumentNodeInheritanceReaderTest` 3 — `0/0/0` |
| Contraprova por mutação (executada) | cópia descartável `rsync` do `backend/` para `/tmp/probe-b4` (árvore revisada **intocada**), 4 mutações | **4/4 vermelhas** — §3 Q8 |
| `grep -c 'inheritPermissions(' AclGateImpl.java` | `HEAD` `:196` = **1** → agora `:215` = **1** | não aumentou ✅ |
| Chamadores dos 3 elementos novos | `grep -rn 'loadIncludingDeletedTarget\|documentChainIncludingDeleted\|inheritPermissionsIncludingDeleted\|findByIdAndCompanyIncludingDeleted' backend --include='*.java'` | 2 declarações (`AclGate.java:28`, `NodeInheritanceReader.java:46`) + 3 impls (`AclGateImpl.java:66`, `DocumentNodeInheritanceReader.java:68`, `AclContextAssembler.java:98`) + 1 leitura de repositório (`DocumentRepository.java:38`), consumida por **dois** (`AclContextAssembler.java:99`, `DocumentNodeInheritanceReader.java:73`); **zero** callers do caminho de lookup (chega em `BE-23`) |
| Failsafe — armadilha da contagem | `ls bootstrap/target/failsafe-reports/*.txt` = 105, dos quais **2** com `Tests run: 0` (`AclPerformanceIT`, `L1StageBRollbackIT`) | soma de `.txt` **não** reproduz 842 — por isso a contagem acima é a do sumário |

---

## 3. As nove perguntas

### Q1 — `load` mudou de comportamento? **NÃO. Observável apenas reestruturado.**

`HEAD:AclGateImpl.java:55-73` × `AclGateImpl.java:56-92`:

| Elemento | Antes | Depois | Diferença |
|---|---|---|---|
| `@Transactional(SUPPORTS, readOnly=true)` | `:56` | `:57` | nenhuma |
| ordem das guardas | `requireEnforcementAvailable` → `requireTenantScope` → `requireTarget` (`:59-61`) | `:79-81` | **idêntica** |
| `chainBuilder.chain` | `:63-64` | `:83` | mesmo método, mesmo supplier (`() -> targetInherits(...)`, `:61`) |
| fold | `NodePermissionResolver.resolve` + `loadGrants` (`:65-66`) | `:84-85` | idêntico |
| `catch (BaseException) → rethrow` | `:67-68` | `:86-87` | idêntico |
| `catch (Exception)` → log + `503` | `:69-72`, literais `"ACL permission resolution dependency unavailable"` / `"…is unavailable"` | `:88-91` | **literais byte-idênticos** |

**Laziness preservada:** o supplier já era lambda em `HEAD:64`; `AclChainBuilder.chain` valida `ancestors` (`AclChainBuilder.java:85`) **antes** de chamar `inheritFlag.getAsBoolean()` (`:89`). Logo a leitura do flag do alvo acontece depois da validação da cadeia, como antes — a extração de `resolve` **não** antecipou nem postergou leitura.
`require` (`:94-113`), `resolvePage` (`:115-146`) e `filter` (`:148-163`) estão **fora do diff** (só deslocaram de linha). ✅

### Q2 — `resolve` é único? **SIM.** `grep 'inheritPermissions(' AclGateImpl.java`: **1** em `HEAD:196` → **1** agora (`:215`).

Um único corpo com guardas + `try/catch` (`:77-92`); as duas variantes diferem **só** no supplier (`:60-61` × `:68-69`). Nenhuma cópia de guarda — exatamente `ADENDO-03` §8.

### Q3 — (ver §4).

### Q4 — `default` que lança (BE-17)? **SIM, na forma congelada.**

- Corpo **lança** `UnsupportedOperationException`, **não** delega e **não** devolve `false`: `NodeInheritanceReader.java:46-50`.
- Teste com **impl anônima real** + `AtomicInteger`: `NodeInheritanceReaderDefaultTest.java:79-97` (`readerCounting`), usado em `:30` e `:41`; `whenDefaultNotOverridden_thenNeverDelegates` asserta `filteredReads == 0` (`:46`). **Nenhum mock** da interface — e o javadoc do teste (`:18-20`) registra por que (Mockito devolve `false` para `default` e o teste passaria vácuo). ✅
- `default` (não abstrato) é o que mantém `NodePermissionIT.TestReader` (`NodePermissionIT.java:92`) compilando; o `catch (Exception)` de `AclGateImpl targetInheritsIncludingDeleted` (`:229-238`) converte o lançamento em `503`.

### Q5 — a cadeia (BE-19)? **Literalmente `documentChain` com a leitura trocada, prependada.**

`AclContextAssembler.java:98-110` × `:76-88`, linha a linha:

| `documentChain` | `documentChainIncludingDeleted` |
|---|---|
| `:77` `findActiveByIdAndCompany` | `:99` `findByIdAndCompanyIncludingDeleted` ← **única** diferença |
| `:79-81` `parentFolderId == null` ⇒ `unavailable(...)` | `:101-103` idem ⇒ **503** |
| `:82-83` pasta ausente ⇒ `unavailable(...)` | `:104-105` idem ⇒ **503** |
| `:84-86` `[PathNode(parent.id, parent.depth, parent.isInheritPermissions())] + chainFromPath(parent.path, parent.id, companyId)` | `:106-108` idem |

**Não** chama `folderChain` (`:70-74`, que responde `404`). `parentFolderId == null` ⇒ `503` e pasta ausente ⇒ `503`, ambos provados por `AclContextAssemblerTest.java:187-211`. ✅

### Q6 — `DOCUMENT` × `FOLDER` (BE-20)? **SIM.**

- `DOCUMENT` ⇒ `findByIdAndCompanyIncludingDeleted` (`DocumentNodeInheritanceReader.java:72-76`), **nunca** o filtrado — provado por `verify(documentRepository, never()).findActiveByIdAndCompany(any(), any())` (`DocumentNodeInheritanceReaderTest.java:65`).
- `FOLDER` ⇒ delega a `inheritPermissions` (`:77`), caminho atual preservado (`:50-58` → `assembler.folderInherit`, sem soft-delete de pasta), provado em `DocumentNodeInheritanceReaderTest.java:82-94` com `verifyNoInteractions(documentRepository)`.
- Documento ausente no tenant ⇒ `TenantResourceNotFoundException("Resource not found")` = **404** (`:75`), provado em `DocumentNodeInheritanceReaderTest.java:69-80`. Cross-tenant continua indistinguível de inexistente (o `WHERE` tem `company_id`).

### Q7 — repositório (BE-21)? **Tudo conforme.**

`DocumentRepository.java:37-46`: JPQL **parametrizada** (`setParameter` em `:42-43`), **com** `d.companyId = :companyId` (`:40`), `setMaxResults(1)` (`:44`), **sem** `d.deletedAt IS NULL`, **sem** reuso de `AbstractRepository.findByIdIncludingDeleted` — e o javadoc `:34-35` registra a proibição (nativo por `id` vazaria tenant). O filtrado vizinho segue intacto (`:19-27`).

### Q8 — as mutações são verificáveis? **SIM — 4 executadas, 4 vermelhas.**

| # | Mutação (em `/tmp/probe-b4`, árvore revisada intocada) | Teste | Resultado observado |
|---|---|---|---|
| A | prepend removido: `documentChainIncludingDeleted` devolve `chainFromPath(...)` puro | `AclContextAssemblerTest` | **2 failures**: `whenDocumentChainIncludingDeleted_thenReadsTargetIncludingDeletedAndPrependsParent`, `whenParentFolderIsRoot_thenChainHasSingleNode` |
| B | `DOCUMENT` delegando ao filtrado (`return inheritPermissions(...)`) | `DocumentNodeInheritanceReaderTest` | **2 failures**: `whenDocumentDeleted_thenUsesIncludingDeletedRead`, `whenDocumentMissing_then404` (`Wanted but not invoked`) |
| C | `default` delegando a `inheritPermissions` | `NodeInheritanceReaderDefaultTest` | **2 failures**: `whenDefaultNotOverridden_thenThrowsUnsupportedOperation`, `..._thenNeverDelegates` |
| D | `load` migrado para o reader inclusive-deleted | `AclGateImplTest` | **2 failures + 1 error**: `whenLoadWithValidSnapshot_thenReturnsDirectReadContext`, `whenLoad_thenKeepsFilteredReader` |

A/A e B/B são as duas pedidas; C e D provei por serem baratas e por cobrirem as proibições §8.1(4) e a paridade de `load`.

### Q9 — regressão de ACL? **NÃO HÁ. 842 ITs verdes, `0/0/0`, BUILD SUCCESS.**

`load`/`require`/`resolvePage`/`filter` intocados (§Q1) e os três elementos novos têm **zero** callers de produção no caminho de rota (o único é `DocumentLookupResolver`, `BE-23`). Nenhuma rota mudou de decisão: o diff não toca `web`, controller, filtro, contexto de tenant nem catálogo L1. `NodePermissionIT` (que usa `TestReader`, `:92`, e portanto o `default` que lança) segue verde porque nada no fluxo atual chama `inheritPermissionsIncludingDeleted`.

---

## 4. Guarda de superfície — **LEGÍTIMA**, não afrouxamento

`AclGateSurfaceTest.java:21-22` passou de 4 para 5 nomes e as asserções **continuam de igualdade**, não de continência: `assertThat(actual).isEqualTo(CONTRACT_METHODS)` na interface (`:31`), na guarda de sinônimos (`:41`) e na impl (`:64`). Consequência mecânica: **um 6º método público falha**, assim como remover ou renomear um dos cinco. O contrato segue **fechado**; o que mudou é o conteúdo do conjunto, e ele mudou **com decisão registrada**: `ADENDO-03` §3 elemento 1 (`accepted` em 2026-10-27), `SPEC.md` §3.4 passo 3 e `TASKS.md` BE-18 — e o comentário novo (`:16-20`) cita o `ADENDO-03` em vez de só renomear o teste.

O único efeito colateral é de sinal: os nomes `…thenOnlyFourPublicOperationsExist` viraram `…thenOnlyDeclaredPublicOperationsExist` (`:25`, `:58`), então o número deixou de aparecer no nome do teste. O comentário da constante preserva o motivo. **Não é afrouxamento**; é extensão contratada. O buraco real da guarda é outro (compara **nomes**, não assinaturas) — 🟠 F-2.

---

## 5. Achados

### 🟠 Atenção

**F-1 — A "lista fechada de chamadores" do `ADENDO-03` §8.1(7) é prosa, sem mecanismo.**
`AclGate.java:24-25` ("Its caller list is closed in `DocumentLookupResolver` — no other point may call it") e `ADENDO-03` §8.1(7). Hoje `loadIncludingDeletedTarget` tem **zero** callers de produção (`AclGateImpl.java:66` só define); quando `BE-23` criar o resolvedor, nada impede um segundo chamador de transformar "avaliar alvo soft-deleted" em caminho de autorização geral — que é a proibição nº 7 do adendo.
**Impacto:** regressão de regra de segurança que **nenhum teste atual falha** (o `.agents/rules/gate-contract.md` §I4 é explícito: portão só em prosa = 🟡 processo).
**Sugestão:** o repo já tem o padrão certo em `NodeGrantWriteGuardArchitectureTest` (`access-control/impl/src/test/...`, roda no Surefire, varre `src/main` por método). Um teste irmão de ~40 linhas fixando `loadIncludingDeletedTarget` ⇒ só `document/impl/lookup/DocumentLookupResolver.java`, `documentChainIncludingDeleted` ⇒ só o mesmo arquivo, e `inheritPermissionsIncludingDeleted` ⇒ só `AclGateImpl.java`, fecha as proibições §8.1(1)(2)(3)(4)(5)(7) de uma vez. Cabe no batch 5 ou como `TD` com data.

**F-2 — A guarda de superfície compara **nomes**, não assinaturas — a sobrecarga proibida pelo `ADENDO-03` §8.1(5) passaria.**
`AclGateSurfaceTest.java:26-29` faz `map(Method::getName).collect(toSet())`; `:59-62` idem sobre `getDeclaredMethods()`. Uma sobrecarga `load(NodeSubject, ResourceType, UUID, List<PathNode>, boolean targetInherits)` colapsa no mesmo nome e **mantém a guarda verde** — e essa é precisamente a forma que o adendo proíbe ("moveria uma decisão de ACL para fora do gate e permitiria expansão por parâmetro").
**Impacto:** a guarda que existe para impedir crescimento não vê a forma de crescimento mais perigosa. É buraco **pré-existente**, mas este batch é o momento de corrigi-lo — foi ele que mexeu no conjunto.
**Sugestão:** asserir assinatura, não nome: `method.getName() + "/" + method.getParameterCount()` (ou `toGenericString()` normalizado contra uma constante), nos três pontos (`:31`, `:41`, `:64`). Custo: 3 linhas; o conjunto continua fechado e passa a distinguir sobrecarga.

### 🟢 Sugestão

**F-3 — Nenhum artefato de evidência do batch.** `.spec/backend/metadata-rich-fields/harness/` tem `BATCH-1-suite-after.txt`, `BATCH-2-suite-after.txt` e os `BE-0*`; **não** tem nada de batch 3 nem de batch 4. Os `2142 = 1300 + 842` deste batch existiam só em prosa — reproduzi (BUILD SUCCESS, 05:31). Anexar `harness/BATCH-4-suite-after.txt` (saída das duas fases) fecha H1/H5 sem depender de quem revisa.

**F-4 — Cópia byte-a-byte da montagem da cadeia.** `AclContextAssembler.java:98-110` repete o corpo de `:76-88` linha a linha, com `:77` × `:99` como única diferença. É o que `TASKS.md:909` (BE-19-m2, "clonando a forma") e o DoD "`documentChain` intocado" pedem — então **não** é desvio. Mas a forma da cadeia (prepend da pasta) é o ponto que o próprio `ADENDO-03` §8 identifica como "onde os dois caminhos divergem com o tempo"; uma futura correção em `documentChain` não alcança o lookup em silêncio. Extrair `private List<PathNode> chainAround(FolderEntity parent, UUID companyId)` e usar nos dois mantém `documentChain` com comportamento idêntico e remove o risco.

**F-5 — Dupla conversão de `503` no caminho O5.** `targetInheritsIncludingDeleted` (`AclGateImpl.java:229-238`) converte `Exception → 503`; se ele não existisse, `resolve` (`:86-91`) faria o mesmo com outra mensagem. Não é defeito (defesa em profundidade), mas o teste de `503` existente (`AclGateImplTest.java:321-338`) cobre só as guardas de dependência — **nenhum** teste pina qual camada responde no caso `default` lança. `O5` ponta-a-ponta fica em `BE-35` (declarado em `TASKS.md:236`), então não bloqueia; registrar que a mensagem visível hoje é a de `resolve`, não a de `targetInherits`.

**F-6 — `folderChain` literal sobrevive em dois textos vinculantes.** `TASKS.md:892` ("cadeia = `[PathNode(pasta)] + folderChain(pasta.id, companyId)`") e `SPEC.md:412` dizem `folderChain`, contradizendo o `ADENDO-03` §3.1(3) ("**Não** chama `folderChain`"), a errata de `SPEC.md:417-420` e o próprio `TASKS.md:896`. O código acertou (`chainFromPath`, `AclContextAssembler.java:108`). Risco: um implementador que leia só a linha `:892` reproduz o defeito do `BE-19 Failure Mode`. Vale uma nota de errata em `TASKS.md:892` na próxima passagem de SPEC.

**F-7 — Nomes de teste do DoD não existem.** `TASKS.md:914` exige `whenParentFolderMissing_thenServiceUnavailable` e `whenCalled_thenNeverUsesActiveRead`; o arquivo tem `whenParentFolderMissing_then503` (`AclContextAssemblerTest.java:201`) e `verify(documentRepository, never()).findActiveByIdAndCompany(...)` dentro das duas asserções (`:165`, `:184`). Mesma coisa em `TASKS.md:841` (`whenDefaultNotOverridden_thenDoesNotDelegateToInheritPermissions` × `whenDefaultNotOverridden_thenNeverDelegates`, `NodeInheritanceReaderDefaultTest.java:39`). Cobertura igual, nome divergente.

**F-8 — `BE-21-m1` pede algo impossível nesta classe.** `TASKS.md:976` ("declarar a assinatura com `@Query` JPQL") — `DocumentRepository` **não** é interface Spring Data (estende `AbstractRepository`, `:15`), logo `@Query` não se aplica; a implementação usou `TypedQuery` (`:39-45`), igual ao vizinho (`:20-26`) e ao texto vinculante de `SPEC.md` §3.4.1. Código certo, task desatualizada.

---

## 6. Fecho

- **Bloqueia o próximo batch?** Não. `BE-22`/`BE-23` podem começar; **F-1 deve ser fechada junto com `BE-23`** (é lá que o caller nasce) e **F-2** é de 3 linhas.
- **`workflow-state.json`**: `code_review.last_invoked_at` ainda é `2026-10-01`; este parecer é o do batch 4 — cabe ao orquestrador atualizar o bloco (§6.4 de `workflow-rules.md`).
- **Não reexecutado**: nada ficou sem prova além do que dependia de `BE-23` (resolvedor, `ArgumentCaptor` da cadeia, IT `c3-ii`), declarado em `ADENDO-03` §5 e fora do escopo deste batch.
