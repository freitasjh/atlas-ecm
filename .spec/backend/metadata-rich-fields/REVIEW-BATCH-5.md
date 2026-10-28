# REVIEW — Batch 5 · `metadata-rich-fields` (C-03)

> **Ciclo**: `.spec/backend/metadata-rich-fields/` · **Onda**: C-03 · **Batch**: 5 (`BE-22` + `BE-23` + fix `F-2`, o coração do `ADENDO-03`)
> **Autor do código**: `developer-engineer` · **Revisor**: `code-reviewer` (somente leitura sobre a árvore revisada — a única escrita permanente é este parecer; a sonda temporária de §2.4 foi criada, executada e removida, com `git status` restaurado ao estado pré-revisão)
> **Data**: 2026-10-28 · **Base**: `git diff` (1 arquivo modificado) + 2 diretórios untracked sobre `HEAD`
> **Escopo do diff**: 6 arquivos — 2 de produção (`document/impl/.../lookup/`), 3 de teste novos no mesmo pacote, 1 teste modificado em `access-control/impl`
> **Régua**: `ADENDO-03` (`accepted`, 2026-10-27) §3/§5/§8 · `SPEC.md` §3.4/§3.4.1/§3.8/§3.9/§3.10/§8.1/§8.2 · `TASKS.md` BE-22/BE-23 · `security-standard.md` §3.2/§3.2.4/§5.2

---

## 1. Veredito

**APROVADO COM RESSALVAS** — **0 🔴**, **1 🟠**, **5 🟢**.

O batch entrega o **O0** (a correção que a revisão de segurança exigiu), o bloco único de `503` com o passo 1 **dentro** dele, o anti-oracle sem `403`/`404`, o cache de sujeito sem estado global e sem escopo inventado, a lista fechada de chamadores como **teste executável** (não prosa) e o fix `F-2` na forma prescrita. Tudo verificado **por execução**, não por leitura:

| Prova | Resultado medido |
|---|---|
| Suíte canônica (`mvn clean install`, `JAVA_HOME=…21.0.8-zulu`) | **BUILD SUCCESS**, `Total time: 05:14 min` |
| Contagem (sumário do Maven, nunca soma de `.txt`) | **2168 = 1326 + 842**, `0/0/0` — idêntico ao declarado (baseline 2142) |
| Delta reconciliado | `+16` `DocumentLookupResolverTest` + `+6` `AclSubjectRequestCacheTest` + `+3` `LookupAclCallerArchitectureTest` + `+1` `AclGateSurfaceTest` (5→6) = **+26** ⇒ 2142 + 26 = 2168 ✅ |
| Mutação **O0** (passo 1 para fora do `try`) | `DocumentLookupResolverTest` **2 falhas** — `whenStepOneReadFails_then503:191`, `whenStepOneReadRaises503:204` |
| Mutação **prepend** (removido de `documentChainIncludingDeleted`) | `DocumentLookupResolverTest` **16/16 verdes** · `AclContextAssemblerTest` **2 falhas** — §3 Q2 |
| Sonda **F-1** (chamador novo real) | **3/3 vermelhos**, nomeando o arquivo intruso — §2.4 |

A ressalva 🟠 **não é de comportamento**: é uma afirmação de prova **falsa em 4 lugares** (`DocumentLookupResolverTest.java:49-53`, `TASKS.md:925`, `TASKS.md:1081`, `SPEC.md:940`) — o `ArgumentCaptor` **não** falha com a cadeia errada, porque o assembler é `@Mock`. A cadeia errada é pega, mas por outro teste (`AclContextAssemblerTest.java:158-167`). Nada de produção precisa mudar; quatro frases precisam.

---

## 2. Método — o que foi reexecutado (não herdado, não somado de `.txt`)

### 2.1 Suíte e contagem

`./mvnw clean install` (workdir `backend/`, JDK 21 do `.sdkmanrc`) ⇒ `BUILD SUCCESS`. Failsafe: `Tests run: 842, Failures: 0, Errors: 0, Skipped: 0`. Surefire: **18** blocos `Results:` de módulo; o 19º bloco do log é o do Failsafe. Soma dos 19 = 2168 ⇒ Surefire = **1326**. Os três testes novos rodaram: `AclSubjectRequestCacheTest` 6, `LookupAclCallerArchitectureTest` 3, `DocumentLookupResolverTest` 16; `AclGateSurfaceTest` agora 6.

### 2.2 Módulo isolado (offline, `-pl document/impl`)

`AclSubjectRequestCacheTest` + `DocumentLookupResolverTest` + `LookupAclCallerArchitectureTest` ⇒ `BUILD SUCCESS`, `25` testes, `0/0/0`.

### 2.3 Contraprova por mutação (cópia descartável `rsync` para `/tmp/probe-b5`, árvore revisada intocada)

| # | Mutação | Teste | Resultado |
|---|---|---|---|
| A | passo 1 movido **para fora** do `try` (`DocumentLookupResolver.java`) | `DocumentLookupResolverTest` | **2 falhas**: `whenStepOneReadFails_then503:191` ("the step-1 read must sit INSIDE the 503 block"), `whenStepOneReadRaises503:204` |
| B | prepend removido (`AclContextAssembler.java:107`, `chain.add(new PathNode(parent.getId()…))`) | `DocumentLookupResolverTest` | **16/16 verdes** — o captor **não** pega |
| B′ | a **mesma** mutação B | `AclContextAssemblerTest` | **2 falhas**: `whenDocumentChainIncludingDeleted_thenReadsTargetIncludingDeletedAndPrependsParent:160`, `whenParentFolderIsRoot_thenChainHasSingleNode:181` |

B × B′ é a evidência do único 🟠.

### 2.4 Sonda no pin `F-1` (arquivo temporário, removido; `git status` limpo depois)

| Passo | Arquivo de sonda | Resultado |
|---|---|---|
| 1 | chamada **real** `assembler.documentChainIncludingDeleted(id, company)` em `document/impl/.../lookup/` | **3/3 vermelhos**: `expected: ["DocumentLookupResolver.java"] but was: ["DocumentLookupResolver.java", "ReviewProbeNewCaller.java"]` |
| 2 | menções só em comentário de linha, bloco e literal (+ concatenação `"a" + "b"`) | **3/3 verdes** — o `blankCommentsAndLiterals` funciona |
| 3 | chamador **por reflexão**: `AclContextAssembler.class.getMethod("documentChainIncludingDeleted", …)` | **3/3 verdes** — escape de literais (achado 🟢 F-4) |

---

## 3. As oito perguntas

### Q1 — O0 (o passo 1 está dentro do bloco que converte em `503`)? **SIM, e o teste discrimina.**

`DocumentLookupResolver.java:79` abre o `try`; a leitura do passo 1 está em `:84-86`, **antes** do `catch (BaseException)` `:103` e do `catch (RuntimeException)` `:112`. `requireAclAvailable()` (`:80`) também está dentro — o javadoc `:122-124` declara a intenção, mas o que vale é a posição.

**Discriminação medida, não lida:** mutação A (§2.3) ⇒ `whenStepOneReadFails_then503` falha. A asserção `DocumentLookupResolverTest.java:191-193` exige `isInstanceOf(MetadataLookupUnavailableException.class)` **e** `getHttpStatus() == SERVICE_UNAVAILABLE`; com a mutação o `IllegalStateException` do repositório sobe cru e não satisfaz nenhuma das duas. O autor está **certo**.

Complemento útil: `whenStepOneReadRaises503_then503` (`:198-205`) cobre o caso em que a própria leitura já é `BaseException(503)` — reembrulhada em `:104-105` sem perder o status. Os dois juntos fecham O0.

### Q2 — O `ArgumentCaptor` discrimina? **Parcialmente — e NÃO pelo motivo declarado.**

O que **existe** (`DocumentLookupResolverTest.java:94-108`), e está correto:

- `chain.get(0).id()` = `parentFolder.getId()` (`:98-100`), `inheritPermissions()` (`:101`), `depth()` (`:102`), `hasSize(2)` (`:103`);
- `never().load(...)` (`:105`), `verify(documentChainIncludingDeleted(targetId, companyId))` (`:106`), `never().documentChain(...)` (`:107`) e `never().findActiveByIdAndCompany(...)` (`:108`) — **os três `never()` no mesmo teste**, como o `ADENDO-03` §5.1 itens 1-3 pede.

O que **não** é verdade: `chain` **vem do mock**. `aclContextAssembler` é `@Mock` (`:66-67`) e a cadeia é a fixture do próprio teste (`:81-83`). Remover o prepend do assembler **não toca** essa cadeia — medido: mutação B deixa os 16 verdes, B′ derruba o `AclContextAssemblerTest`. Portanto:

- o captor prova que o resolvedor **encaminha a cadeia do assembler sem reordenar/truncar/prepend** e que chama o **método certo** (`:106-107`);
- **não** prova que a cadeia começa na pasta-pai. Quem prova isso é `AclContextAssemblerTest.java:158-167` (`chain.get(0).id() == parentId`, `depth == 1`, `inheritPermissions == false`), de `BE-19`.

O conjunto das duas provas fecha a regra; a frase "é a asserção que falha de forma determinística" (`DocumentLookupResolverTest.java:49-53`, `TASKS.md:925`, `TASKS.md:1081`, `SPEC.md:940`) **é falsa como escrita**. Achado 🟠 F-1.

### Q3 — Anti-oracle: as 4 causas ⇒ `false`; nenhum `403`/`404`. **CONFIRMADO.**

| Causa | Caminho | Resultado | Prova |
|---|---|---|---|
| não existe | `findByIdAndCompanyIncludingDeleted` vazio (`:84-89`) | `false` | `whenTargetMissing_thenFalseWithoutAcl` (`:111-122`), com `verifyNoInteractions(aclContextAssembler, aclGate)` |
| outro tenant | a **mesma** query, filtrada por `company_id` (`DocumentRepository.java:38-46`) | `false` | mesma classe de caminho: o parâmetro `companyId` é o da query, não há ramo que distinga "existe em outro tenant" de "não existe" — o colapso é estrutural |
| tipo errado | comparação em Java (`:90-92`) | `false` | `whenTypeMismatch_thenFalseWithoutAcl` (`:124-134`) |
| sem READ | `permission == null` ou `level == null` ou `< READ` (`:101-102`) | `false` | `whenPermissionIsNull_thenFalse` (`:138-146`), `whenLevelIsNull_thenFalse` (`:148-157`) |

- `403`: **inexistente** no arquivo (nenhum `require`, nenhum `NodeAccessDeniedException`).
- `404`: `catch (BaseException)` (`:103-111`) devolve `false` quando o status não é `503`; os dois testes de `TenantResourceNotFoundException` (`:246-267`) provam que ele **não** é relançado — `INV-F4` cumprido.
- O `406` **não nasce aqui**: a porta devolve `boolean`; quem converte é `MetadataValueValidator.allResolvable` (`MetadataValueValidator.java:156-165`) → `LOOKUP_NOT_FOUND` (`:104`) → `MetadataInvalidException` no ponto único de validação. Correto.
- Nota de cobertura, não de defeito: `RNF-MR-01(a2)` pede `times(0)` "nos três casos de falha do passo 1"; existem `times(0)` para **ausente** e **tipo errado**, e "outro tenant" não tem caso próprio porque, por desenho, é a mesma linha de código (nenhum ramo diferencia). Não fabricar fixture que o código não distingue é a escolha certa; registrar a equivalência basta.

### Q4 — `AclSubjectRequestCache`: recusar `@Scope(SCOPE_REQUEST)` foi legítimo? **SIM.**

- **Zero estado estático mutável:** o único `static` é `public static final String KEY_PREFIX` (`AclSubjectRequestCache.java:40`) — imutável. O memo vive em `RequestAttributes` (`:44-56`), por requisição.
- **Chave inclui `companyId`** (`:48`) e `companyId == null` **nunca** é cacheado (`:45-47`); `whenTwoCompaniesInTheSameRequest_thenSupplierRunsTwice` (`AclSubjectRequestCacheTest.java:76-94`) e `whenCompanyIdIsNull_thenSupplierRunsTwiceAndNothingIsStored` (`:125-143`) provam.
- **Sem request ⇒ delega** (`:45-47`): `whenNoRequestContext_thenSupplierRunsTwice` (`:56-74`) mede 2 execuções **e** `getRequestAttributes()` continua `null` — não inventa escopo. Duas requisições ⇒ 2 execuções (`:96-112`).
- **Sobre o `@Scope`:** a recusa é tecnicamente correta. Um bean `@Scope(SCOPE_REQUEST)` com proxy falha com `IllegalStateException: No thread-bound request found` no primeiro toque fora de request — e a própria SPEC §3.4.2 exige o oposto ("sem request ativo … o holder delega direto, não inventa escopo"). As duas cláusulas da SPEC são **incompatíveis** se `SCOPE_REQUEST` for lida como escopo de *bean*; lida como escopo de *armazenamento* (`RequestAttributes.SCOPE_REQUEST`, que é literalmente o que `:49` e `:55` usam), o texto é honrado. `TASKS.md` BE-22-m2 já abria a porta: "`@Scope(SCOPE_REQUEST)` **(ou composição equivalente)** + `RequestContextHolder`". **Aceito**, sem ressalva de contrato — ver §4, pendência 1.

### Q5 — Pin `F-1`: falha com chamador novo? **SIM — medido.** Scanner robusto? **Bom, com 1 escape declarado.** Fail-closed e guards-the-guard? **Sim.**

- **Falha com chamador novo:** sonda real (§2.4, passo 1) ⇒ `3/3` vermelhos nomeando `ReviewProbeNewCaller.java`; a mensagem cita `ADENDO-03` §8.1(7). Duas asserções independentes pegam (subset `:89-94` e igualdade do conjunto de chamadores `:107-109`), e a terceira (`:118-125`) também denuncia o intruso.
- **Comentários/literais removidos:** `blankCommentsAndLiterals` (`:181-213`) + `blankLiterals` (`:215-218`); sonda do passo 2 (comentário de linha, bloco, literal e concatenação) ⇒ **verde**. Sem isso, qualquer javadoc ou `String` que citasse o símbolo contaria como chamador — o autor previu, e a sonda mediu.
- **Guards-the-guard:** `whenTheScannerRuns_thenTheKnownFilesAreStillFound` (`:113-126`) exige `containsExactlyInAnyOrder` dos três conjuntos conhecidos ⇒ renomear/remover arquivo derruba, e um scan vazio (que faria as asserções de subset passarem vacuamente) também.
- **Fail-closed:** `scan()` asserta `BACKEND_ROOT.isDirectory()` (`:131-134`) **antes** de varrer; `resolveBackendRoot` (`:220-231`) devolve `Path.of("backend")` se não achar a raiz, que então **falha** a asserção em vez de varrer vazio. `IOException` ⇒ `UncheckedIOException` (`:146-148`, `:169-172`). ✔
- **Escape (achado 🟢 F-4):** o passo 3 da sonda (§2.4) prova que um chamador **por reflexão** (`getMethod("documentChainIncludingDeleted", …)`) não é visto, porque o literal é apagado antes da busca. É limite inerente a pin textual; hoje não existe reflexão no caminho de ACL. Na direção oposta, um *text block* (`"""…"""`) com o nome do símbolo **dentro** daria falso positivo, porque o branqueamento é linha-a-linha e só reconhece literais fechados na mesma linha — ruído, não furo.

### Q6 — Fix `F-2`: chave `name/arity`, sobrecarga, contrato fechado. **SIM, com resíduo de mesma aridade (🟢).**

- `CONTRACT_METHODS` agora é `{"load/4", "require/5", "resolvePage/4", "filter/4", "loadIncludingDeletedTarget/4"}` (`AclGateSurfaceTest.java:27-28`) e a chave é `method.getName() + "/" + method.getParameterCount()` (`:97-99`). A forma proibida pelo `ADENDO-03` §8.1(5) — `load(subject, type, id, ancestors, boolean)` — vira `load/5` ⇒ **falha**. O débito `F-2` está fechado na forma prescrita (`TASKS.md:181`, "`name + "/" + arity`").
- **Sobrecarga:** `whenOverloadAdded_thenSurfaceKeyDistinguishesIt` (`:46-53`) usa `OverloadedSample` (`:110-114`, `load(int)` × `load(int, boolean)`) e asserta `containsExactlyInAnyOrder("load/1", "load/2")` + `doesNotContain("load")`. Prova o mecanismo, não o gate real — o que é correto, porque o gate real não pode ter a sobrecarga.
- **Contrato fechado:** `isEqualTo(CONTRACT_METHODS)` nos três pontos (`:34`, `:42`, `:59`) — igualdade, não continência. Um 6º método público, ou a remoção/renomeação de um dos cinco, falha.
- **Resíduo 🟢 F-2:** aridade ≠ assinatura. `load(NodeSubject, ResourceType, UUID, boolean)` (4 parâmetros, tipos trocados) entra no conjunto como `load/4` e **não** muda o set ⇒ guarda verde. Não é o formato do adendo (que preserva `ancestors`, aridade 5) e não serve para nada útil, mas o pin é o único mecanismo da superfície e deveria fechar por tipos.
- Detalhe neutro: `surfaceKeys(AclGateImpl.class)` (`:57`) passou de `getDeclaredMethods()` a `getMethods()`. `AclGateImpl` não tem superclasse além de `Object` (filtrado em `:92`), então a direção que importa (adição de método público) continua coberta; o teste da impl ficou redundante com o da interface.

### Q7 — `aclGate`/`aclContextAssembler` aceitam `null` de propósito? **ACEITO, com 1 correção de observabilidade (🟢 F-3).**

Ver §4, pendência 2.

### Q8 — `canReference(null, …) ⇒ false`: segura? **SIM — deny, e é o lado certo.**

`DocumentLookupResolver.java:81-83` devolve `false` para `targetDocumentId`, `lookupTypeId` e `companyId` nulos, antes de qualquer query (`whenArgumentsAreNull_thenFalse`, `:299-309`, com `verifyNoInteractions`). É **deny**, não `503`: não há oráculo, não há trabalho de servidor, e o único chamador (`MetadataValueValidator.java:161-162`) já fez `UUID.fromString` — nulo ali é bug de chamador, não entrada de cliente. `503` seria pior: anunciaria "servidor quebrado" para um estado que só um erro de programação produz, e o corpo neutro impediria diagnosticar. A única tensão é textual: `ADENDO-03:147-148` diz "nunca `false` por estado inconsistente", e `companyId == null` **é** estado inconsistente de servidor (escopo de tenant não resolvido). Como a rota é `@TenantScoped` (`security-standard.md` §3.2.3 responde `404` antes do handler), é inalcançável hoje. **Fica `false`** (defesa em profundidade, fail-closed); o que falta é a política de nulos estar escrita na porta — achado 🟢 F-5.

---

## 4. Parecer sobre as duas pendências do autor

### Pendência 1 — `AclSubjectRequestCache` via `RequestAttributes` em vez de `@Scope(SCOPE_REQUEST)`: **ACEITAR.**

Motivo técnico, não estético: as duas cláusulas da `SPEC.md` §3.4.2 ("backing `RequestContextHolder`, `SCOPE_REQUEST`" × "sem request ativo … o holder delega direto") só coexistem se o escopo for o **armazenamento** de atributos. Com proxy de bean, o primeiro toque fora de request lança `IllegalStateException`; o comportamento testado em `AclSubjectRequestCacheTest.java:56-74` seria impossível. `TASKS.md` BE-22-m2 autoriza explicitamente "composição equivalente". O que a decisão **não** pode perder — e não perdeu: (a) nada de estado estático mutável; (b) chave com `companyId`; (c) sem request ⇒ 2 execuções; (d) 2 requests ⇒ 2 execuções. Todas as quatro têm teste.

Ressalva de registro (não de código): a classe explica muito bem **por que não** `@Scope` (`AclSubjectRequestCache.java:22-29`), mas a `SPEC.md` §3.4.2 continua dizendo `SCOPE_REQUEST` sem qualificar "de atributos". Uma errata de uma linha evita que o próximo leitor trate a implementação como desvio.

### Pendência 2 — `aclGate`/`aclContextAssembler` anuláveis: **ACEITAR, com log de construção.**

- É **contrato congelado**, não escolha livre: `SPEC.md` §3.4.1 O1 (`:446`) e `ADENDO-03` §4 (`:140`) põem "`acl == null`/`permissionService == null`" como origem de `503`, e `DocumentServiceImpl.java:735-739` já faz exatamente isso (`requireAclAvailable` → `aclUnavailable(...)` 503). Mudar para `Objects.requireNonNull` faria o **boot** falhar e perderia o status neutro — e criaria duas semânticas para o mesmo predicado no mesmo módulo.
- O **fail-fast não foi realmente perdido**: os dois colaboradores entram por injeção de construtor (`DocumentLookupResolver.java:60-74`); um bean ausente quebra o contexto no startup, antes de qualquer requisição. O ramo nulo é alcançável por teste ou por fiação opcional futura (`@Nullable`/`ObjectProvider`), não pelo Spring de hoje.
- **Risco real** (e o único que vale corrigir): esse ramo é **silencioso**. `requireAclAvailable` (`:126-129`) lança sem logar, e o `catch (BaseException)` (`:103-106`) reembrulha sem logar. Se alguém tornar a fiação opcional, **toda** validação de lookup passa a responder `503` neutro com **zero linha de log** — indisponibilidade total, corpo sem subsistema (por contrato) e nenhuma pista. Sugestão de 2 linhas em 🟢 F-3: um `log.error` **no construtor** quando qualquer dos dois for nulo (mantém o `503`, restaura o diagnóstico, não muda contrato). A assimetria com `Objects.requireNonNull` de `documentRepository`/`subjectCache` (`:65-66`, `:72`) está justificada em comentário (`:67-69`) — correta.

---

## 5. Achados

### 🟠 Atenção

**F-1 — O `ArgumentCaptor` não é a prova determinística da cadeia; a afirmação está repetida em 4 artefatos.**
`DocumentLookupResolverTest.java:49-53` ("The chain assertion is the only one that fails deterministically with the wrong chain"), `TASKS.md:925` ("o `ArgumentCaptor` de `BE-23` falha por `id`/`depth` (é a asserção determinística)"), `TASKS.md:1081` ("é a **única** asserção que falha de forma determinística") e `SPEC.md:940` ("A asserção que fecha de fato é de unidade: `ArgumentCaptor<List<PathNode>>` em `loadIncludingDeletedTarget`").
**Problema:** `aclContextAssembler` é `@Mock` (`DocumentLookupResolverTest.java:66-67`) e a cadeia capturada é a fixture montada no próprio teste (`:81-83`). O captor só vê o que o resolvedor **repassa**; a montagem da cadeia não está no caminho do teste.
**Impacto medido:** removendo o prepend de `AclContextAssembler.java:107`, `DocumentLookupResolverTest` fica **16/16 verde** e só `AclContextAssemblerTest` falha (2 casos, `:160` e `:181`). O risco é de **auditoria**, não de comportamento: `RF-MR-03` declara fechado por uma prova que não fecha, e o próximo revisor/implementador confia nela.
**Sugestão:** manter o captor (ele pina o encaminhamento e o método — junto com `never().documentChain`, `:106-107`, é prova real) e **corrigir a frase** nos quatro pontos: "o captor prova que o resolvedor encaminha a cadeia do assembler e usa `documentChainIncludingDeleted`; o prepend é provado por `AclContextAssemblerTest.java:158-167`". Nenhum código de produção muda.

### 🟢 Sugestão

**F-2 — `name/arity` não distingue sobrecarga de mesma aridade.**
`AclGateSurfaceTest.java:27-28` (conjunto) + `:97-99` (`key`). `load(NodeSubject, ResourceType, UUID, boolean)` colapsa em `load/4`, igual ao método congelado, e o `isEqualTo` (`:34`) continua verde — o pin é o **único** mecanismo da superfície (o `ADENDO-03` §8.1(5) depende dele). A forma literal do adendo (5 parâmetros) **é** pega, então o débito está materialmente fechado; o que resta é chave por tipos (`Arrays.stream(method.getParameterTypes()).map(Class::getName).collect(joining(","))` ou `method.toGenericString()` normalizado).

**F-3 — O ramo `503` de O1 nasce sem nenhuma linha de log.**
`DocumentLookupResolver.java:126-129` lança `MetadataLookupUnavailableException` direto, e o `catch (BaseException)` (`:103-106`) reembrulha sem logar; o único log do arquivo é `:113` (`catch (RuntimeException)`), também sem a causa. Consequência: indisponibilidade estrutural (fiação/`enforcement` desligado) e `NullPointerException` de bug real produzem **a mesma resposta e o mesmo silêncio**, e o corpo é neutro por contrato (§3.8, S-6). Sugestão: `log.error` no construtor quando `aclGate`/`aclContextAssembler` vierem nulos (2 linhas, sem mudar comportamento) e, se a equipe aceitar, a causa no `:113` — o log é server-side e não carrega valor submetido além do UUID do alvo.

**F-4 — O pin `F-1` é textual: chamador por reflexão escapa.**
`LookupAclCallerArchitectureTest.java:215-218` apaga literais antes de buscar o símbolo; medido (§2.4, passo 3): um chamador via `getMethod("documentChainIncludingDeleted", …)` mantém os **3/3 verdes**. Simétrico: um nome dentro de *text block* conta como menção (falso positivo), porque o branqueamento é linha-a-linha. O javadoc `:35-41` explica "the file, not the method"; falta a frase sobre reflexão para que a garantia declarada não seja lida como semântica. Nenhum chamador assim existe hoje; é limite, não defeito — declarar no javadoc basta.

**F-5 — A política de nulos da porta não está escrita.**
`DocumentLookupResolver.java:81-83` devolve `false` para os três nulos (decisão segura, Q8), mas `MetadataLookupResolver.java:20` não diz nada sobre nulos, e `MetadataValueValidator.java:161` garante o `UUID` mas não o `companyId`. Sem a frase na porta, o próximo implementador pode escolher `503` (ou `NullPointerException`) e a decisão — que é de contrato, não de implementação — vira acidente. Sugestão: uma linha no javadoc da porta ("argumento nulo ⇒ `false`; nunca exceção"), e, se o time quiser literalidade com `ADENDO-03:147-148`, tratar **só** `companyId == null` como `503` (escopo de tenant ausente), mantendo `false` para os dois ids client-side.

**F-6 — "1 chamada por alvo **distinto**" não é garantido: só o sujeito é memoizado.**
`DocumentLookupResolver.java:98` memoiza o `NodeSubject`; o alvo não tem memo. `MetadataValueValidator.java:156-165` chama a porta **uma vez por elemento** do array, então UUIDs repetidos num campo multi repetem o caminho inteiro (passo 1 + cadeia + flag ≈ 3 leituras) por repetição. `RNF-MR-01(b)` só é verdade trivialmente (os elementos do teste são distintos). O teto de elementos está **declaradamente fora do ciclo** (`RNF-MR-05`, R-12) e o upload tem rate limit, então não é bloqueio — mas "por alvo distinto" deveria virar memo por `targetDocumentId` na mesma requisição (reusa o `RequestAttributes` de `AclSubjectRequestCache.java:44-56`) ou ser reescrito como "por elemento".

---

## 6. Fecho

- **Bloqueia `BE-24`?** Não. **F-1 é correção de texto** (4 lugares: `DocumentLookupResolverTest.java:49-53`, `TASKS.md:925`, `TASKS.md:1081`, `SPEC.md:940`) e deve entrar antes do `archive`, porque `RF-MR-03` cita a prova errada. **F-2..F-6** são sugestões; F-3 é a de maior valor por custo (2 linhas).
- **Estado de contrato:** `ADENDO-03` §3 (3 elementos) intacto, §8.1 (proibições 1-7) respeitado — `load`/`require` nunca usados no lookup (`DocumentLookupResolverTest.java:105`, `:107` provam), `documentChain` nunca chamado (`:107`), `default` que lança nunca contornado (`whenReaderDoesNotImplementIncludingDeleted_then503`, `:234-244`), chamador único pinado por teste **executável**.
- **`security-standard.md` §3.2/§3.2.4:** tenant no passo 1 (`DocumentRepository.java:38-46`), colapso das 4 causas em `406` byte-idêntico, nenhum `403`, nenhum `404` de recurso, nenhum valor submetido em log (`DocumentLookupResolver.java:110`, `:113`). Sem achado.
- **Artefatos de harness:** `harness/` não tem `BATCH-3/4/5-suite-after.txt` (só `BATCH-1`, `BATCH-2` e os `BE-0*`); os `2168 = 1326 + 842` deste parecer existiam só em prosa e foram reproduzidos aqui (§2.1). Repetição do `F-3` do batch 4 — H1/H5 ficam dependentes de quem revisa enquanto o log não for anexado.
- **`workflow-state.json`:** `code_review` continua com o bloco de 2026-10-01 (outro ciclo); atualizar é do orquestrador (`workflow-rules.md` §6.4). `current_phase` = `Execution`, coerente.

```json
{
  "approval_status": "APPROVED_WITH_RESERVATIONS",
  "critical_issues_count": 0,
  "attention_issues_count": 1,
  "suggestion_issues_count": 5,
  "must_fix_before_archive": [
    "Corrigir a afirmação de prova do ArgumentCaptor em DocumentLookupResolverTest.java:49-53, TASKS.md:925, TASKS.md:1081 e SPEC.md:940 (o prepend é provado em AclContextAssemblerTest.java:158-167)"
  ]
}
```
