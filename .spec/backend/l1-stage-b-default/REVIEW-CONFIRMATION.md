# REVIEW-CONFIRMATION — `l1-stage-b-default` (iteração 2, pós-R2)

> **Revisor**: sessão independente. **Os dois relatórios que este documento confirma são meus** —
> `REVIEW-SPEC.md` (**REPROVADO** — 🔴2/🟡6/🟢3) e `REVIEW-SECURITY.md` (**APROVADO COM RESSALVAS** —
> 0🔴/4🟡/1🟢) —, o que me obriga ao cuidado inverso: **eu já errei uma vez nesta SPEC** (§4, `NEU-01`)
> e o autor herdou o meu erro.
> **Objeto**: os **deltas** da rodada R2 (e o escopo devolvido na R3), não as 1512 linhas. A resposta do
> autor em `§17` foi lida como **prescrição a conferir**, nunca como evidência: **nenhum veredito abaixo
> se apoia em `§17`** — todos se apoiam em código lido (`backend/**`) ou em comando reexecutado.
> **Método**: para cada achado, procurei no código a afirmação que a correção introduziu; onde o texto
> prescreve um critério mecânico (`grep`), **reexecutei** o critério e comparei com o resultado exato
> prometido.
> **Nada foi alterado**: só este arquivo foi criado. Nenhum comando de escrita de git. Não executei
> build nem teste (limite registrado em §5).
> **Data**: 2026-10-16

---

## 1. Veredito final

**NÃO CONFIRMADO** — 🔴 **1** · 🟡 **4** · 🟢 **4** achados novos. Dos **19 itens** anteriores avaliados
(13 do `REVIEW-SPEC` — `RED-01/02` + `ATT-01a/01b` + `ATT-02..06a/06b` + `SUG-01..03` —, 5 do
`REVIEW-SECURITY` e a divergência da tabela de asserts): **14 fechados**, **4 parcialmente fechados**,
**1 resolvido** e **0 não fechados**.

A R2 **não é cosmética**: os dois 🔴 que reprovaram a primeira redação foram endereçados com correção
real (`RED-01` está fechado e provado no catálogo; os **dois** ITs que o `RED-02` nomeava receberam a
correção certa e ela é segura), os critérios de `grep` falsos foram refeitos com resultado exato, o
detector do `OP-3` passou a distinguir de fato, o `SR-25` virou requisito com asserção implementável e o
`security-standard.md` passou a ser aplicado em vez de citado de memória. O que impede a confirmação é o
resto: **a SPEC ainda prescreve uma ação que deixa a suíte vermelha** (`NEU-01`, no terceiro IT da mesma
família do `RED-02`, e o defeito é **maior** do que o meu próprio relatório anterior declarou),
**um critério de gate é falso por construção** (`NEU-02` — a mesma classe de defeito que a `ATT-01`
mandou corrigir, reintroduzida em `§16.2 B`), e **uma afirmação nova da justificativa de segurança é
falsa contra o código** (`NEU-03`).

---

## 2. Achado × veredito × linha da SPEC

| # (relatório) | Veredito | Linha da SPEC onde a correção vive (e código conferido) |
|---|---|---|
| 🔴 `RED-01` — matriz do `L1EnforcementIT` com 3 linhas quebradas | **FECHADO** | `§9.7:637-669` (justificativa), `T3-07:464`, `SR-09:386`, `§9.6:615`, `§16.2 A:1388-1389` · código: `PermissionCatalog.java:21-25,84-137`, `L1EnforcementIT.java:76,95,96,99` |
| 🔴 `RED-02` — superfície de regressão omite ITs que quebram | **FECHADO** (para os dois ITs que o achado nomeia) | `§9.6:616-617`, `T3-08:465`, `T3-09:466`, `SR-17:394` · código: `DeniedResponseProjectionIT.java:48-53,94-104`, `AclHttpContractIT.java:41-43,176,251,263,270,276,307` — **o IT ao lado (`NodePermissionIT`) segue errado: ver `NEU-01` 🔴** |
| 🟡 `ATT-01a` — `grep "STAGE_B_MEMBER_WRITE"` "vazio antes" falso | **FECHADO** | `SR-21:398`, `§16.2 B:1400-1401`, `T1-04:425` · reexecutado: `grep -rn "STAGE_B_MEMBER_WRITE" backend/*/*/src` ⇒ **1 linha** (`PermissionCatalog.java:24`) |
| 🟡 `ATT-01b` — `grep "atlas.acl.l1.stage=B"` impreciso | **FECHADO**, com resíduo de forma (`NEU-06` 🟢) | `SR-17:394`, `§16.2 B:1396-1399` · reexecutado com `--include='*.java'`: **3 linhas hoje** → 2 depois de `T3-01` (`AclMemberRootPersonalSecMatrixIT.java:41,44`) |
| 🟡 `ATT-02` — premissa do `OP-2` falsa | **FECHADO** | `§12.2:937-980` (reescrito) · código: `JwtProvider.java:95`, `TenantContextInterceptor.java:47-49`, `AbstractIT.java:122-124` + `TestAuthHelper.bearer/token` |
| 🟡 `ATT-03` — detector do `OP-3` não detectava | **FECHADO** | `§12.3:982-1010`, `§9.5 item 1:527-540`, `INV-05:309`, `§16.2 A:1385-1387` |
| 🟡 `ATT-04` — `EN-05` × `JAVA_HOME` sem precondição | **FECHADO** | `§10 cabeçalho:694-697`, `EN-05:854-861`, `§16.2 A:1381-1384` · código/ambiente: `java -version` = 25.0.2, sem `.sdkmanrc`, sem `enforcer`, `dependencies/pom.xml:19` = 21 |
| 🟡 `ATT-05` — `§16.2` omitia H6 e ignorava `riskPaths` | **FECHADO** | `§16.2 D:1424-1446`, `§12.4:1018` · código: `harness.config.json:43-46` (`**/security/**`) e `:47-50` (`enforce`/`required`) |
| 🟡 `ATT-06a` — metade do critério de `EN-04` não verificável | **FECHADO** | `EN-04:819-831`, `§10.1:870` · `HARNESS_SEAL_JSON` **não publicado** neste ambiente (confirmado) ⇒ o limite declarado é real |
| 🟡 `ATT-06b` — trailer `Harness-Gate-Change` só em `§14.8` | **FECHADO** | `§10 cabeçalho:688-692`, `§10.1` · `harness.config.json:29-36` põe `.agents/rules/**` e `harness.config.json` em `protectedPaths` |
| 🟢 `SUG-01` — `AclSecuritySweepIT` descrito como "todo 403" | **FECHADO** quanto ao rótulo | `§4:201-206`, `§9.6:619` · **a contagem dentro da correção está errada: `NEU-04` 🟡** |
| 🟢 `SUG-02` — citação do `ListAppender` | **FECHADO** | `T3-03:441`, `§9.6:619` · código: `AclSecuritySweepIT.java:86-89` (bind/attach) e `:110-111` (detach/stop) |
| 🟢 `SUG-03` — reticências, classes sem caminho, `matrix25`=27 | **FECHADO** | `T1-04:425`, `§9.6:613-625` e `:634-635`, `§9.3.1:464` · resíduo cosmético: `NEU-07` 🟢 |
| divergência da tabela de asserts (2.1/2.3/3.3) | **RESOLVIDO** | `§15:1272-1313` · conferi o assert: `.agents/skills/sdd-compiler/asserts/spec-gate.md:11-13` — 2.1/2.2 têm "se aplicável", 2.3 **não** tem ⇒ a recusa do "✅ N/A" é honesta |
| 🟡 `SEC-01` — as 6 rotas de gestão de ACL | **PARCIALMENTE FECHADO** (ressalva `NEU-03` 🟡) | `§3:132-165`, `SR-07:384`, `§13.2:1054-1059`, `§9.5 item 3:555-563`, `§14.1:1123-1130` · código: `NodePermissionController.java:66,84,100` / `DocumentPermissionController.java:66,84,100` → `PermissionApplicationServiceImpl.java:155,231` → `AclManageGuard.java:63-75` |
| 🟡 `SEC-02` — mascaramento do sweep + 2 ITs irmãos | **PARCIALMENTE FECHADO** (ressalvas `NEU-01` 🔴 e `NEU-04` 🟡) | `§9.6:619`, `T3-08:465`, `T3-09:466`, `T3-11:468`, `§9.5 item 3:560-563`, `§4:201-206` |
| 🟡 `SEC-03` — veto de anotação de classe + detector | **PARCIALMENTE FECHADO** (ressalva `NEU-05` 🟡) | `T3-03:441`, `T3-04:442`, `§9.5:598-599`, `§12.2:968-970` · código: `PermissionInterceptor.java:92,95` |
| 🟡 `SEC-04` — o 503 do estado intermediário | **FECHADO** | `SR-25:402`, `§4:207-215`, `§7.2:322-328`, `§9.5 item 5:572-587`, `§16.1:1346` · código: `FolderServiceImpl.java:181 × 182-183`, `:636-638`, `RootRepairRequiredException.java:28,34-36,68-69`, `GlobalExceptionHandler.java:209-216` |
| 🟢 `SEC-05` — vazar o valor do estágio | **PARCIALMENTE FECHADO** (ressalva `NEU-02` 🟡) | `§16.2 B:1404-1406`, `§4:216-220` |

**Contagem**: **19 itens** anteriores avaliados — **14 fechados** (`RED-01`, `RED-02`, `ATT-01a`,
`ATT-01b`, `ATT-02`..`ATT-06b`, `SUG-01`..`SUG-03`, `SEC-04`) · **4 parciais** (`SEC-01`, `SEC-02`,
`SEC-03`, `SEC-05`) · **1 resolvido** (divergência da tabela de asserts) · **0 não fechados por omissão**.

### 2.1 Nota — o `PROPOSAL.md` também mudou (R2/R3) e as duas ressalvas da minha `§5.2` estão endereçadas

- **2.1 (In Scope)** — a minha ressalva era "lista arquivos, mas **não** as consequências de escopo".
  Agora lista: as **6 rotas** de gestão de grants que perdem a barreira L1 (`PROPOSAL.md:76-86`) e os
  **ajustes de teste** exigidos por evidência (`:145-156`, RED-01/RED-02/SEC-02/SEC-04). Conferido que o
  texto corresponde ao código (6 rotas = `NodePermissionController`/`DocumentPermissionController`).
- **3.3 (RBAC avaliado)** — segue como "não removido/afrouxado" **mais** o alcance declarado; o `SEC-01`
  é a fonte do parágrafo e a ressalva virou item explícito ✓.
- **Precisão (R3)**: o PROPOSAL mantém `:202-206` declarando que os cinco `FU-ROADMAP-04..08` "não alteram
  comportamento observável do produto" — a mesma imprecisão de rótulo do cabeçalho da SPEC (ver Q6),
  já que `FU-ROADMAP-07` mexe no comando selado e `FU-ROADMAP-08` no build. `PROPOSAL.md:174-175` os
  classifica corretamente como "build/contraprova" e "build/toolchain", o que torna a frase geral
  contraditória com a própria tabela **do mesmo arquivo**.

---

## 3. As 8 perguntas técnicas — conferidas no código

### Q1 — `RED-01`: `GUEST` pertence a algum conjunto do catálogo? → **NÃO. A asserção 403 é invariante ao estágio.**

`buildCatalog` (`PermissionCatalog.java:84-131`) usa **quatro** conjuntos: `all = {PLATFORM_ADMIN,
COMPANY_ADMIN}` (`:86`), `read = {PLATFORM_ADMIN, PLATFORM_SUPPORT, COMPANY_ADMIN, COMPANY_MEMBER}`
(`:87`), `adminOnly = {PLATFORM_ADMIN}` (`:88`) e `withMember(all)` = `all ∪ {COMPANY_MEMBER}`
(`:133-137`, usado em `:118,119,122`). **`"GUEST"` não aparece em nenhum deles** —
`grep -rn '"GUEST"' backend --include='*.java'` devolve **uma única ocorrência**, e é
`L1EnforcementIT.java:76` (`String guest = "GUEST"`), a variável que a matriz **já** usa em 6 linhas de
leitura (`:78,81,89,94,98,104`).

Consequências verificadas:
- `grantsRole(código, "GUEST") == false` para **todos** os 27 códigos, nos **dois** estágios ⇒ o
  `PermissionInterceptor` (`:55-65`) nega por papel sem o código, com o **mesmo** corpo literal de
  `:95`. A troca `member → guest` em `:95,:96,:99` preserva a asserção (`isForbidden()` +
  `$.status=403`) e torna a matriz invariante ao estágio — **a correção não troca um erro por outro**.
- O efeito lateral existe e é benigno: o bearer `guest` **tem** `company_id` (o `TestAuthHelper`
  emite `token(randomUUID(), randomUUID(), roles)`), logo o `TenantContextInterceptor` aprova e a
  negação é do L1, e o `@Valid` **não** é alcançado (é o mesmo caminho das 6 linhas `guest` já verdes
  hoje) — que era exatamente o modo de falha do `RED-01` (400 no corpo `{}`).
- `guest` **já existe** como variável local ⇒ `T3-07` é uma troca de três palavras; a SPEC não registra
  isso, o que é irrelevante.

### Q2 — `SEC-03`: o veto está escrito com a consequência? A prova positiva é bem-formada?

**O veto está completo** — `T3-04:442` diz "`@TestPropertySource` **de classe** é **vetado** nesta
classe" **e escreve a consequência**: todo o `L1EnforcementIT` rodaria em `A`, o caso de `T3-03`
voltaria a receber 403 do L1, o `@DisplayName` viraria mentira **com a suíte verde** e o probe de código
desconhecido (`:148-155`, independente do estágio) mataria o sinal de alarme. Repetido em `§9.5:598-599`
e em `§16.2 A:1389` ("nunca de classe"). **Fechado nesta dimensão.**

**A prova positiva está bem-formada em uma das duas dimensões.** `T3-03(c)` exige que o corpo **não**
seja o literal de deny — conferi o literal real: `PermissionInterceptor.java:95` =
`{"message":"Forbidden: authentication required","status":403}`; é um discriminador **positivo** (diz que
a resposta veio da camada de aplicação, não do L1). `T3-03(b)` proíbe `isNotForbidden()` sozinho e
`T3-03(d)` rebaixa o `ListAppender` a evidência complementar (correto: ausência de log é detector
negativo). **Onde é fraco, é fraco exatamente como a pergunta suspeita**: `T3-03(a)` fixa o status "ao
**valor observado**" e só proíbe pinar **403** — **não diz o que deve aparecer no lugar**, e um `5xx`
passaria nas duas asserções prescritas. Como a própria SPEC deriva `400` em **três** lugares
(`§4:184`, `§9.7:645-646`, `§12.2:953-954`), o critério deveria nomear `400`. Resíduo registrado em
`NEU-05`.

### Q3 — `OP-3`: o detector novo distingue de fato os dois contextos?

**Distingue.** `§9.5 item 1:527-540` exige, em **cada** `@Nested`: (i) asserção **positiva** do estágio
resolvido — `catalog.stage()` = `"B"` em `DefaultStage` e `"A"` em `StageAOverride`; (ii)
`grantsRole("FOLDER_WRITE","COMPANY_MEMBER")` ⇒ `true` × `false`. Com contexto compartilhado os valores
esperados são **opostos** ⇒ **uma das duas falha, nomeando o estágio errado** — que é o oposto do
detector antigo (a leitura "igual" do baseline, que passava nos dois casos). A precisão de `§9.5:544-547`
(rotular a leitura do baseline como garantia **negativa**) está correta e é a mesma conclusão da `ATT-03`.
Exequibilidade conferida: `PermissionCatalog` é `@Component` em
`br.com.fusionlf.ecm.security.impl.permission` e o `scanBasePackages` do `AtlasEcmApplication` cobre
`br.com.fusionlf.ecm` ⇒ o `@Autowired PermissionCatalog` funciona no IT. A prova por mutação
(`§9.5:537-540`, `§12.3:1001-1005`) é bem formulada (suíte **tem de** ficar vermelha com a mesma
propriedade nos dois `@Nested`). Nota: o detector também acusa um `ATLAS_ACL_L1_STAGE=A` exportado no
ambiente do operador — o que é desejável, mas significa que o gate não pode ser rodado sob rollback.

### Q4 — `SR-25`: o caso do 503 está implementável sem interpretação?

**Sim.** `SR-25:402` + `§9.5 item 5:572-587` fixam: tenant **sem raiz** (empresa própria + `company_user`
`ACTIVE`, nenhuma linha `folders code='ROOT'`, nenhum `node_grant`), membro `ACTIVE`,
`POST /internal/folders {"name":"x","parentId":null}` ⇒ **503** com `$.code=ROOT_REPAIR_REQUIRED`,
`$.reason=ROOT_MISSING`, `$.status=503`; **zero escrita** (contagens de `folders` e `node_grant` antes e
depois); e o contraste "raiz presente sem grant ⇒ 404". Conferi os três elos no código:
`FolderServiceImpl.java:181` chama `loadRoot` (`:636-638`) **antes** do `requireFolder` (`:182-183`) e
**antes** do guard de quota (`:186-189`); `RootRepairRequiredException.java:28` (`CODE`),
`:34-36` (`Reason`), `:68-69` (`SERVICE_UNAVAILABLE`); `GlobalExceptionHandler.java:209-216`
injeta `code` e `reason` (nome do enum) no corpo. Como o `throw` precede qualquer insert, a asserção de
zero escrita é consequência do código, não promessa. Único detalhe não escrito (irrelevante para a
execução): o fixture do tenant sem raiz não enumera as tabelas `app_user`/`company` — mas "empresa de
fixture própria" cobre o necessário. **Fechado.**

### Q5 — `SEC-01`: o `AclManageGuard` cobre as 6 rotas? A condição de prova é verificável?

**Cobre as 6, e confirmei o caminho de cada uma.** As 6 rotas estão em
`NodePermissionController.java:66,84,100` e `DocumentPermissionController.java:66,84,100`, todas com
`@HasPermission("FOLDER_WRITE")`/`("DOCUMENT_WRITE")`. Depois da virada elas não têm L1 (`:118,119,122`),
e o caminho passa a ser: `PermissionEndpointSupport.replace` → `applicationService.replaceAll`
(`PermissionApplicationServiceImpl.java:142` → **`:155`** `requireManage`); `setInheritance` →
`NodeGrantServiceImpl.setInheritance` → **`:142`** `requireManage`; `deleteGrant` →
`PermissionApplicationServiceImpl.java:218` → **`:231`** `requireManage`. **Não há rota de gestão de
grants sem `requireManage`** — o `:98` que a SPEC cita é o `list` (leitura), não uma das 6.
A guarda que permanece é exatamente a declarada: `AclManageGuard.java:63-75` — acima de `MANAGE` passa,
`READ` sem `MANAGE` ⇒ **403** (`:74`), sem `READ` ou nó de outro tenant ⇒ **404** anti-oracle (`:71-73`).

**A condição de prova declarada (`§3:158-161`, `§9.5 item 3:555-563`) é verificável**: o membro usa
`PUT /internal/folders/{novo}/permissions` na pasta que ele acabou de criar, onde `autoGrantCreator`
(`FolderServiceImpl.java:211` → `:934-944`) → `NodeGrantServiceImpl.ensureCreatorManage` (`:208+`) grava
`level = 4`. E o `200` é alcançável com "payload canônico": a pasta nova nasce
`inherit_permissions = TRUE` (default de `folders`, `V20260912002__inherit_permissions.sql:5`, e do
`FolderEntity:52`), logo `requireLastManage`
(`PermissionApplicationServiceImpl.java:449-464`) faz *early return* e não exige um `MANAGE` no payload.
Ressalva menor (não é achado): "payload canônico" não vem escrito — o termo mapeia para
`AclPayloadContract.CANONICAL`, e o payload precisa de `idempotencyKey` (senão 400, como em
`AclHttpContractIT:157-162`).

### Q6 — Transbordo de escopo: ainda prescreve só o congelado?

**Sim, sem resíduo e sem equivalente novo.** `EN-SEC-01`/`EN-SEC-02` e a `DIV-3` não existem mais:
`§10` tem **exatamente cinco** itens (`EN-01..EN-05:699,756,775,798,833`), a lista `SR-01..SR-25`
(`§8.2:378-402`) não tem nenhum requisito de login/identidade, e as **14** ocorrências de "D-13/D-14" no
arquivo são **todas** negações de escopo (`:26-36`, `:83-89`, `:191`, `:221-229`, `:679-682`, `:876-881`,
`:1036-1045`, `:1082-1086`, `:1419-1422`, `:1433-1434`, `:1464-1468`, `:1509`) — nenhuma delas prescreve
trabalho. `identity/impl` deixou de ser módulo tocado (`§2:83-89`, `§15:1275`, `§16.2 D:1433-1435`), e o
único módulo de produção com delta continua `security/impl` (`PermissionCatalog.java`) + uma linha em
`bootstrap`. **O que resta fora da letra do `ADR-001` são os cinco `FU-ROADMAP-04..08`**, declarados como
itens de **C-02** com id próprio, critério de pronto e a decisão do usuário registrada (`§10:675-697`,
`§10.1:863-871`, `PROPOSAL.md:76-86,165-175,202-206`) — a mesma situação que a primeira revisão aceitou
como *declarada*. Ressalva de rótulo (não contada como achado novo, mesma família já registrada na R1):
`§10.1:875-876` chama o conjunto de "build e toolchain", mas o cabeçalho da SPEC (`:35-36`) ainda o resume
a "documentação/esteira" — `EN-04` mexe no comando selado e `EN-05` torna o build *falível por design*.

### Q7 — `security-standard.md`: citação correta?

**Existe e a citação confere.** `.agents/rules/security-standard.md` = **717 linhas**;
`§4` = "Checklist zero-tolerance — **14 itens**" (`:388`), com itens **1..14** na mesma ordem e com os
**mesmos nomes** que a tabela de `§4` da SPEC usa (`:411,431,444,455,466,477,489,501,514,524,536,550,562,576`):
item 1 autorização server-side, 2 multi-tenant/anti-oracle, 3 validação de entrada, 6 ciclo de vida do
token, 10 segredos fora de código/log/URL/resposta, 11 controle de volume, 12 dependências, 13
actuator/swagger — todos batem. `§3.1.3` = "Autorização em DUAS camadas — não se substituem" (`:122`) ✓;
`§3.1.11` = "Erros" (`:229`) ✓; `§3.1.16` = "Auditoria e log" (`:280`) e **exige** evento de segurança em
"negação de autorização" ✓ — que é o item que a SPEC usa para justificar por que D-13/D-14 não entram.
O mapeamento de `§16.2 C:1408-1422` (itens 1, 10, 12, 13, 2/11) não afirma cobertura que o standard não
dê: item 11 vem com o **limite declarado** (quota no caminho do membro não coberta, `§12.4:1019`), e os
itens 4/5/7/8/9/14 são corretamente marcados "não tocados" (`§4:190`). Ressalva: em `§16.2 C` o item
**11** fica no mesmo bullet que os dois ITs de tenancy (`:1416-1418`), sem evidência própria além do
limite declarado — não é cobertura falsa, é evidência ausente; e a linha "Itens 2/11" agrupa dois itens
distintos. Ver `NEU-09` para a defasagem de `D-13` no inventário (posterior à R2).

### Q8 — Achado novo da R2? → **Sim, nove.** `NEU-01` é 🔴.

Detalhe em §4. O mais grave não é "número errado": é que a correção do `RED-02`/`SEC-02` foi aplicada a
**duas** das três classes da mesma família e a terceira (`NodePermissionIT`) foi classificada como
"rótulo falso" com base em uma premissa que **contra o código é falsa** — e a premissa veio do **meu**
relatório anterior (`REVIEW-SPEC.md`, achado `RED-02`, último parágrafo).

---

## 4. Achados novos

### 🔴 NEU-01 — `T3-10` trata `NodePermissionIT:184-189` como "rótulo falso", mas sob o default o IT **quebra** (404, não 403)

- **Local**: `SPEC.md:467` (`T3-10`), `SPEC.md:618` (§9.6, linha da classe), `SPEC.md:1475` (resposta
  `§17.1`/`RED-02`), `SPEC.md:1390-1392` (§16.2 A, que **exige** o IT verde) ·
  `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/NodePermissionIT.java:59-110,120-142,184-189`.
- **O que a SPEC afirma**: "sob o default o membro **tem** `FOLDER_WRITE`, a recusa passa a vir do **L2**
  (herda `READ` da raiz sem `MANAGE` ⇒ 403) … **A asserção permanece** (403); só o rótulo passa a declarar
  a camada real". E `§16.2 A` exige `NodePermissionIT` verde "com os ajustes de `T3-08`…`T3-12`".
- **O que o código diz** (cadeia completa):
  1. O fixture da classe (`:120-142`) dá ao membro **`READ` no `ROOT_A`** (`grantRootManage`,
     `AbstractIT.java:252-273`: `level = 1` para **todo** `company_user ACTIVE`) e **`MANAGE` só ao
     admin** em `FOLDER_A` (`NodePermissionIT.java:142`);
  2. `NodePermissionIT` instala um `NodeInheritanceReader` **`@Primary`** em memória (`:59-110`) cujo
     `ancestorIds` devolve `List.of()` para toda id não semeada, e `@BeforeEach` chama `reader.reset()`
     (`:123`). Semeia ancestrais **apenas** nos testes de `:244` e `:256` — **não** em `:184-189`;
  3. `AclManageGuard.requireManage` monta a cadeia por `inheritanceReader.ancestorIds` (`:88-105`) e o
     `AclChainBuilder.assemble` (`:100-113`) só inclui **os ancestrais recebidos** (não há *walk* no
     banco) ⇒ a cadeia de `FOLDER_A` é `[FOLDER_A]` e o `READ` do `ROOT_A` **não é consultado**;
  4. Sem `READ`, `AclManageGuard.java:71-73` responde **404 anti-oracle** (não 403) — e não é o `403` de
     `:74`.
  Portanto, sob o default `B`, `PUT /internal/folders/{FOLDER_A}/permissions` com `memberA()` devolve
  **404** e a asserção `status().isForbidden()` de `:189` **falha**. A própria classe contém a contraprova
  da premissa: `:177-181` (`whenGetWithReadOnly_then403`) faz `GET .../ROOT_A/permissions` com o mesmo
  membro e **espera 403** (`P1 with only READ -> 403`) — ali o
  `READ` existe porque o `ROOT_A` é o **próprio alvo** da avaliação, não porque herda.
- **Impacto**: a onda fecha com `NodePermissionIT` **vermelho**, contradizendo `§16.2 A:1390-1392`; a
  única "correção" acessível a quem seguir a SPEC literalmente é afrouxar a asserção — exatamente o
  anti-padrão que o `RED-02`/`SEC-02` existiam para impedir. É a mesma classe do defeito reprovado,
  sobrevivendo em uma classe que a SPEC lista como "muda, e só no rótulo".
- **Correção (uma linha, mesma família de `T3-08`/`T3-09`)**: dar a `NodePermissionIT` o tratamento da
  classe irmã — `@TestPropertySource(properties = "atlas.acl.l1.stage=A")` no nível da classe (o sujeito
  do `:184-189` **é** a negação do L1) **ou** semear `reader.ancestors(COMPANY_A, FOLDER, FOLDER_A,
  List.of(ROOT_A))` no `@BeforeEach` e então declarar a proveniência L2-403. Em nenhuma das duas a
  asserção é afrouxada. `§13 item 12`/`SR-17` precisariam citar a 5ª classe se a escolha for o pin — e a
  correção tem de alcançar **também o `PROPOSAL.md`**, que repete a mesma premissa
  (`PROPOSAL.md:150-156`: "o `@DisplayName` de `NodePermissionIT:185` … passa a declarar a camada/estágio
  reais. **Nenhuma asserção é afrouxada**").
- **Nota de responsabilidade**: o **meu** `REVIEW-SPEC.md` (achado `RED-02`, último parágrafo: "*passa a
  passar por outro motivo* … o membro herda `READ` do root") deu a premissa errada — eu não conferi que o
  `TestReader` **`@Primary`** devolve cadeia vazia naquele teste. O autor adotou a minha frase. O achado
  correto é mais forte do que a minha redação original: não é "verde por outro motivo", é **vermelho**.

### 🟡 NEU-02 — o item `SEC-05` do `§16.2 B` é falso por construção (o `grep` nunca fica vazio)

- **Local**: `SPEC.md:1404-1405` (§16.2 B, primeiro `grep` do `SEC-05`), `SPEC.md:1501` (§17.2).
- **O critério escrito**: `grep -rn "atlas.acl.l1.stage" backend --include='*.java' | grep -v
  'PermissionCatalog.java'` ⇒ **vazio**.
- **Medido agora**: **5 linhas** — `RootMemberFolderCreationIT.java:23,29`;
  `AclMemberRootPersonalSecMatrixIT.java:41,44`; `RootFolderQuotaRateLimitIT.java:20`. E **depois** da
  onda piora para **4 classes** (`T3-04`, `T3-08`, `T3-09` **adicionam** `atlas.acl.l1.stage=A` em java):
  o critério é impossível de satisfazer em implementação **correta**.
- **Impacto**: critério de conclusão que "não fecha" e que seria "consertado" frouxando o `grep` no
  VERIFY — a família exata da `ATT-01a`/`ATT-01b` que a R2 corrigiu, reintroduzida na mesma seção. O
  segundo comando do item (`l1.stage` sob `main/java/**/web/**`) está correto.
- **Sugestão**: escopar o primeiro para produção —
  `grep -rn "atlas.acl.l1.stage" backend/*/*/src/main --include='*.java' | grep -v PermissionCatalog.java`
  ⇒ vazio — e declarar que os overrides de teste **são** ocorrências esperadas (`SR-17` já fixa esse
  conjunto).

### 🟡 NEU-03 — "Nenhuma rota concede `MANAGE`" é falso: a rota de grants grava `level 4`

- **Local**: `SPEC.md:150` (§3, bloco de aceite do `SEC-01`), replicado em `SPEC.md:1127` (§14.1, delta
  que será escrito em `.agents/rules/backend-coding-standards.md`).
- **Código**: `PUT /internal/folders/{id}/permissions` (e o simétrico de documento) aceita
  `permissions:[READ,WRITE,DELETE,MANAGE]` — `GrantSaveItemDTO.java:15,30` e `AclCapabilities.of`
  (`access-control/api/.../AclCapabilities.java:30-41`) aceitam `MANAGE`; `replaceAll` persiste a
  capability sem nenhum gate de papel além de `requireManage`
  (`PermissionApplicationServiceImpl.java:142-207`); e `requireLastManage` (`:449-464`) **exige** que o
  conjunto pedido contenha um `MANAGE` quando o nó **não** herda. Ou seja: um membro com `MANAGE` de
  posse pode, por essa mesma rota, **gravar um `MANAGE` para terceiro**.
- **Impacto**: não há buraco novo (é a semântica do nível 4 e a conclusão de segurança do `SEC-01`
  sobrevive — só quem já tem `MANAGE` alcança a rota), mas a SPEC troca uma afirmação falsa ("nunca de
  gestão", removida em R2) por **outra afirmação absoluta falsa**, agora no bloco que serve de
  justificativa de risco — e a versão do delta será re-baselinada para dentro de uma rules file.
- **Sugestão**: escrever o que é verdade e é suficiente — "nenhum **código do catálogo** concede
  `MANAGE`; o nível 4 só é **gravável** por quem já o detém no nó (posse ou concessão de admin), nunca
  por um membro sem `MANAGE`".

### 🟡 NEU-04 — a contagem "**4** recusas trocam de camada" no sweep é **7**

- **Local**: `SPEC.md:468` (`T3-11`), `SPEC.md:204` (§4), `SPEC.md:619` (§9.6), `SPEC.md:1498` (§17.2).
- **Código**: `AclSecuritySweepIT.refusals()` (`:191-222`) tem **7** recusas em rota guardada por código
  que o membro passa a ter: `folders.permissions.replace` (`:196`), `documents.permissions.replace`
  (`:200`), `folders.permissions.replace without idempotency key` (`:206`),
  `folders.permissions.inheritance` (`:214`), `documents.permissions.inheritance` (`:216`),
  `folders.permissions.delete` (`:218`), `documents.permissions.delete` (`:220`). As três de
  **documento** são guardadas por `DOCUMENT_WRITE` (`DocumentPermissionController.java:66,84,100`), que a
  virada concede ao membro, e sob `B` a recusa passa a vir do L2 (403, porque o membro tem `READ` no
  `FIXTURE_DRAFT`) — troca de camada silenciosa, exatamente o que o `SEC-02` acusa. As 3 restantes da
  lista são `GET` (`FOLDER_READ`/`DOCUMENT_READ`, concedidos nos dois estágios) e **não** trocam.
- **Impacto**: o inventário que sustenta a correção do mascaramento está errado por 3 rotas; quem usar a
  contagem para conferir cobertura deixará 3 recusas sem declaração de camada.
- **Sugestão**: "**7** recusas trocam de camada (4 de `folders.*`, 3 de `documents.*`)" — o texto do
  javadoc prescrito ("a camada por estágio") já cobre todas se for escrito genericamente, então o defeito
  é da contagem, não da ação.

### 🟡 NEU-05 — `T3-03(a)` aceita fixar qualquer status ≠ 403 (inclusive 5xx), apesar de a SPEC derivar 400

- **Local**: `SPEC.md:441` (`T3-03` alínea (a)), `SPEC.md:392` (`SR-15`), `SPEC.md:645-646` (§9.7),
  `SPEC.md:953-954` (§12.2), `SPEC.md:184` (§4 item 3).
- **Problema**: a SPEC **já sabe** o status esperado — "`@Valid` do corpo `{}`" ⇒ **400** — e o escreve
  em três lugares; e ainda assim o critério do teste diz apenas "fixado ao **valor observado**", com a
  proibição de pinar `403`. Um caso que fixe `500` ou `404` passaria nas duas asserções prescritas
  (corpo ≠ literal do L1; status ≠ 403) sem provar nada sobre a virada.
- **Impacto**: a correção do `SEC-03` fecha o veto (o que era o achado principal) mas deixa o critério de
  status sem valor de referência — a defesa contra "verde por acidente" fica dependente de disciplina de
  quem escreve o teste.
- **Sugestão**: nomear o esperado — "400 (derivado em §9.7/§12.2); se a primeira execução divergir, o
  VERIFY fixa o observado **e declara a proveniência**" — mantendo as proibições de 403/`isNotForbidden()`
  já escritas.

### 🟢 NEU-06 — o critério do `grep =B` não declara o estado "antes" (3 linhas hoje)

- **Local**: `SPEC.md:394` (`SR-17`), `SPEC.md:1396-1398` (§16.2 B).
- **Fato**: `grep -rn "atlas.acl.l1.stage=B" backend --include='*.java'` devolve **3** linhas hoje
  (`RootMemberFolderCreationIT.java:29` + `AclMemberRootPersonalSecMatrixIT.java:41,44`). O critério diz
  "**exatamente 2 linhas**, ambas em `AclMemberRootPersonalSecMatrixIT`", o que só vale **depois** de
  `T3-01` — o que é coerente com o plano, mas quem rodar a checagem antes verá 3 e lerá como falha.
  Correção de uma linha: declarar "antes: 3 (a terceira em `RootMemberFolderCreationIT.java:29`)".

### 🟢 NEU-07 — `§9.6` afirma "nenhuma citação usa reticências" e usa uma

- **Local**: `SPEC.md:615` (`casos de escopo (`:250-…`)`) × `SPEC.md:635`
  ("**nenhuma** citação usa reticências"). Cosmético; a `SUG-03` foi atendida nos caminhos de classe e em
  `T1-04`.

### 🟢 NEU-08 — "quatro casos da classe usam `member()`" em `AclHttpContractIT` são **cinco**

- **Local**: `SPEC.md:466` (`T3-09`), `SPEC.md:617` (§9.6).
- **Fato**: usam `member()` **cinco** métodos: `:176` (`whenDocumentRoute_thenSameClassification`),
  `:251` (`whenL1Missing_then403`), `:263` (`whenReadWithoutManage_then403`), `:270/:276`
  (`whenNoReadOnNode_then404AntiOracle`) e **`:303/:307`** (`whenNoRead_then404AntiOracle`, omitido da
  enumeração). Sem efeito de execução: o pin de `A` é de classe e o caso omitido (404 em rota de conteúdo,
  insensível ao estágio) continua válido — conferi que as **cinco** asserções sobrevivem ao pin.

### 🟢 NEU-09 — referências a `D-13` defasadas por commit **posterior** à R2 (não é defeito da R2)

- **Local**: `SPEC.md:32-33` ("aguardando o portão humano B1→B2"), `:222` ("D-13 …, 🔴"), `:682`.
- **Fato**: o commit seguinte (`63e6ebe`, `fix(identity): log de seguranca na falha de login…`) fechou o
  ciclo — `.spec/bugs/security-login-hardening/` tem `VERIFY.md` e `REVIEW-CONFIRMATION.md` — e o
  `security-standard.md` §5 passou a registrar `D-13` como "🟢 fechado na origem **apenas para as 6
  rejeições**" (a tabela de `§5` do standard foi editada em 4 linhas por esse mesmo commit). A R2 estava
  correta quando escrita (em `7521828`, `D-13` era "🔴 aberto"). Registro como defasagem a corrigir na
  próxima passagem pelo texto, **não** como defeito da correção sob revisão.

---

## 5. O que eu NÃO consegui verificar

1. **Não executei nada.** Sem `mvn`, sem Docker, sem uma única chamada HTTP — inclusive porque a tarefa
   proíbe escrever em `backend/**` (um build mexe em `backend/**/target`). Toda previsão de status
   (o **404** do `NEU-01`, o **400** do `NEU-05`, o **503** do `SR-25`, o **200** do `SEC-01`) é
   **derivada da leitura** de: `PermissionCatalog`, `PermissionInterceptor`, `AclManageGuard`,
   `AclChainBuilder.assemble`, `PermissionApplicationServiceImpl`, `FolderServiceImpl`, `TestReader` de
   `NodePermissionIT` e o fixture de `AbstractIT`. Nenhuma foi **observada**.
2. **A confirmação do `NEU-01` é a que mais pede execução.** Reconstruí a cadeia elo por elo (fixture →
   `@Primary TestReader` → `assemble` → `requireManage` → `:71-73`), mas o veredito "404 e não 403" não
   foi medido. A forma barata de medir sem editar arquivo: rodar `NodePermissionIT` com
   `ATLAS_ACL_L1_STAGE=B` no ambiente do fork (a propriedade resolve por env) e ver o status real na
   mensagem da falha — não rodei por causa da restrição acima.
3. **Não verifiquei** se o `@Nested` + `@TestPropertySource` de `L1EnforcementIT`/`L1StageBRollbackIT`
   produz, **em execução**, contexto Spring distinto. Confirmei apenas que o **precedente existe e
   funciona** (`AclPerformanceIT.java:251-253`, cujo teste depende do valor de 1 ms ter efeito) — o que
   sustenta o desenho, não o prova para o arquivo novo. O `NEU-01` **não** depende disso.
4. **Não rodei** o `grep` da "cláusula de contenção" **depois** da remoção (não existe estado "depois"):
   o que medi é o estado atual (1 ocorrência = a declaração) e a previsão de vazio.
5. **Não abri `frontend/`** (o 503 novo na UI do membro segue sem avaliação de tratamento, como a própria
   SPEC declara em `§12.4:1021`), nem os documentos do delta fora de `.spec/**`
   (`JIRA_BOARD.md`, `.doc/**`) — as linhas de `§14` continuam sendo **conferência de autor**, e a SPEC
   agora diz isso (`§14:1102-1105`).
6. **Não validei** `§12.4:1022` (`.doc/roadmap-produto.md:28,50,340,350,394,524`) nem
   `§14.7` (`especificacao-sistema.md`, `spec-developed.md`).
7. **Não reexecutei os asserts** `plan-gate`, `tasks-gate`, `verify-gate`, `traceability-gate` nem o
   `PRD-01` — fora do escopo. Do `spec-gate` conferi só os itens divergentes (2.1/2.2/2.3) contra o
   arquivo do assert.
8. **Não confirmei** o número 819 do pedido nem o "789" original: medi **790** hoje — e o delta está
   **explicado** (o commit posterior acrescentou 1 `@Test` em `AuthControllerIT`: 9 → 10), ou seja, os
   **789** da SPEC estavam certos quando escritos. Registro como "conferido e explicado", não como achado.
9. **Não verifiquei em execução** se o selo (`HARNESS_SEAL_JSON`) existe em outro ambiente: neste está
   **ausente** (verifiquei a variável e `loadPublishedSeal`, `gate.js:640-651`), o que confirma o limite
   que a `ATT-06a` exigia declarar, mas não prova nada sobre o ambiente do operador.

---

## 6. Contagem e veredito

| Severidade | Qtd | Itens |
|---|---|---|
| 🔴 crítico | **1** | `NEU-01` (`T3-10`: `NodePermissionIT` fica vermelho sob o default; asserção não pode permanecer) |
| 🟡 atenção | **4** | `NEU-02` (`grep` do `SEC-05` falso por construção) · `NEU-03` ("nenhuma rota concede MANAGE" é falso) · `NEU-04` ("4 recusas" são 7) · `NEU-05` (`T3-03(a)` sem status de referência) |
| 🟢 sugestão | **4** | `NEU-06` (estado "antes" do `grep =B`) · `NEU-07` (reticência em `§9.6`) · `NEU-08` (5 casos com `member()`, não 4) · `NEU-09` (defasagem pós-R2 em `D-13`) |

**Veredito final: NÃO CONFIRMADO.** A R2 corrigiu com substância **14 dos 19 itens** anteriores
(incluindo o `RED-01` inteiro, os dois ITs do `RED-02`, o detector do `OP-3`, os dois critérios de `grep`
da `ATT-01`, a premissa do `OP-2` e o `SR-25` do `SEC-04`), mas **não pode ser confirmada** enquanto:
(a) a SPEC prescrever, para `NodePermissionIT`, uma ação que deixa a suíte vermelha (§4, `NEU-01`);
(b) um critério do gate de conclusão for impossível de fechar em implementação correta (§4, `NEU-02`);
(c) uma afirmação absoluta nova da justificativa de segurança for falsa contra o código (§4, `NEU-03`).

Nenhuma correção foi aplicada por mim: este documento é parecer. As correções dos itens de §4 voltam ao
autor; não reabri decisão ratificada (opção **(b)** do ciclo do bugfix e opção **(i)** do mesmo ciclo são
contexto, não achado desta SPEC).
