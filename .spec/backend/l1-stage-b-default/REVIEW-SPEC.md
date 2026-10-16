# REVIEW-SPEC — `l1-stage-b-default`

> **Revisor**: sessão independente do autor (`architect`). Não participei da redação da SPEC, do
> PROPOSAL, do PRD, do RESEARCH nem do ADR.
> **Escopo**: conformidade da SPEC com as regras do projeto e com os asserts da esteira + integridade
> da análise de impacto declarada. Segurança da mudança de autorização está em `REVIEW-SECURITY.md`
> (aqui só o que atravessa as duas).
> **Artefatos lidos**: `.spec/backend/l1-stage-b-default/SPEC.md` (984 linhas) ·
> `PROPOSAL.md` (261) · `ADR-001` (142) · `PRD.md` (139) · `RESEARCH.md` (159) ·
> `asserts/spec-gate.md` · `asserts/proposal-gate.md` · `.agents/rules/{backend-coding-standards,
> backend-unit-tests,backend-integration-tests,db-migration-flyway,workflow-rules,harness-config,
> prd-adr-pipeline,gate-contract}.md` · `harness.config.json` · código em `backend/**`.
> **Nada foi alterado**: este relatório é parecer. Nenhuma linha da SPEC, do PROPOSAL ou do código foi
> editada (constraints da tarefa).
> **Data**: 2026-10-16

---

## 1. Veredito

**REPROVADO** — 🔴 2 · 🟡 6 · 🟢 3.

Não por estilo nem por "faltou detalhe": a SPEC afirma, como fato, que a superfície de regressão de
`L1EnforcementIT` **não muda** (§9.6, `SPEC.md:425`) e que a lista de ITs intocados fecha o impacto
(`SPEC.md:427`) — e as duas afirmações são falsas contra o código. Implementada como está, a onda
ou deixa a suíte vermelha ou é "consertada" afrouxando asserções, que é exatamente o que o §5 H1/H2 da
`workflow-rules.md` proíbe. O caminho de correção é pequeno e está no §2 abaixo.

---

## 2. Achados críticos (🔴)

### 🔴 RED-01 — `§9.6` declara "nenhuma alteração de expectativa" para uma matriz que contém 3 linhas quebradas

- **Local**: `.spec/backend/l1-stage-b-default/SPEC.md:425` (tabela §9.6) ·
  `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/L1EnforcementIT.java:95,96,99`
- **Problema**: a SPEC diz que `L1EnforcementIT` — "matriz parametrizada `matrix25` (`:111-128`)" — não
  tem **"nenhuma alteração de expectativa"**. A matriz, porém, tem **27** casos
  (`L1EnforcementIT.java:78-107`, apesar do nome do método), e nela o papel "sem o código" é
  `COMPANY_MEMBER` para exatamente os três códigos desta onda:
  `:95` `new Case("FOLDER_WRITE", "POST", "/internal/folders", member)` ·
  `:96` `new Case("FOLDER_MOVE", "POST", "/internal/folders/{id}/move", member)` ·
  `:99` `new Case("DOCUMENT_WRITE", "PUT", "/internal/documents/{id}", member)`.
  Essas linhas nasceram para provar a negação do L1 (`L1EnforcementIT.java:111-128`, `$.status == 403`).
  Depois da virada o L1 **concede** os três códigos ao membro
  (`PermissionCatalog.java:118,119,122`) e a requisição segue o fluxo normal:
  - `:95` → `PermissionInterceptor` aprova → `TenantContextInterceptor` aprova (o token de
    `bearer("COMPANY_MEMBER")` **tem** `company_id`; ver ATT-02) → `@Valid` sobre `{}` reprova
    `name` (`FolderSaveDTO.java:9-14`) → **400** (`GlobalExceptionHandler.java:224-231`);
  - `:96` → idem, `destinationParentId` `@NotNull` (`FolderMoveDTO.java:7-10`) → **400**;
  - `:99` → `DocumentUpdateDTO` não tem `@NotBlank` (`DocumentUpdateDTO.java:8-17`), então a
    validação passa e a resposta vem do serviço/L2 (404/403 conforme o grant) — **nunca 403 do L1**.
  - **Impacto**: 3 invocações parametrizadas passam a falhar; e, como o método é único, a falha
    derruba a matriz inteira do gate de L1 — o mesmo gate que a onda precisa manter verde como prova
    de que 24 códigos continuam invariantes ao estágio.
  - Irônico: a própria SPEC, em `OP-2` (`SPEC.md:654-658`), reconhece que "a validação `@Valid` do
    corpo `{}` ⇒ `400`" para o caso **isolado** (`:239-248`) — mas não propagou a mesma análise para as
    três linhas da matriz da mesma classe.
- **Correção sugerida**: decidir por caminho, e declarar em §9.6 e §16.1 (SR-15):
  (a) trocar `member` por um papel que realmente não tem o código (`GUEST`, já usado nas linhas de
  leitura) nas três linhas; **ou** (b) mover as três linhas para o caso com
  `@TestPropertySource(properties = "atlas.acl.l1.stage=A")` (o override é admitido pelo ADR §3.6
  justamente porque aqui o sujeito **é** o L1); **ou** (c) realocar as três para a classe de override
  `A` prescrita em `T3-04`. Nenhum dos três afrouxa asserção.

### 🔴 RED-02 — a superfície de regressão declarada omite ≥2 ITs que quebram sob o novo default

- **Local**: `.spec/backend/l1-stage-b-default/SPEC.md:423-430` (tabela §9.6) ·
  `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/DeniedResponseProjectionIT.java:93-104` ·
  `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclHttpContractIT.java:248-253`
- **Problema**: §9.6 lista o que fica intocado e não menciona nenhum dos dois arquivos. Ambos
  afirmam o **403 do L1** para um `COMPANY_MEMBER` numa rota que carrega um dos três códigos:
  - `DeniedResponseProjectionIT.java:93-104` — `@DisplayName("SEC-19: 403 by L1 projects no secret...")`,
    `PUT /internal/folders/{FIXTURE_FOLDER}/permissions` com `member()`
    (`DeniedResponseProjectionIT.java:52-54` → `bearerForCompany(..., "COMPANY_MEMBER")`), esperando
    `status().isForbidden()` (`:99`), sobre `seedSecureAclFixture()` (`:56-58`).
  - `AclHttpContractIT.java:248-253` — mesma forma, mesmo fixture
    (`AclHttpContractIT.java:49-63` chama `seedSecureAclFixture()`), mesmo
    `member()` (`:41-43`), mesmo `isForbidden()` (`:253`).
  - Sob `B` o L1 aprova (`NodePermissionController.java:66` → `PermissionEndpointSupport.java:74-76` →
    `PermissionApplicationServiceImpl.java:155` → `AclManageGuard.java:63-75`). O fixture concede ao
    membro **apenas** `READ` no documento `FIXTURE_DRAFT` (`AbstractIT.java:161-163`); no
    `FIXTURE_FOLDER` ele não tem grant algum e o nó herda do root, que só tem `MANAGE` do admin
    (`AbstractIT.java:231-238` + `:218-224`). Sem `READ`, `AclManageGuard.java:71-73` responde o
    **404 anti-oracle**, não 403 → as duas asserções falham.
  - **Impacto**: dois gates anti-PII de segurança (`SEC-19`) ficam vermelhos e, na correria, a
    "correção" natural é trocar `isForbidden()` por `is4xxClientError()`, apagando a única prova da
    projeção do corpo do 403 do L1 — exatamente o anti-padrão que o §6.2/H1.2 da `workflow-rules.md`
    chama de retrabalho.
- **Correção sugerida**: nomear os dois arquivos em §9.6 e dar-lhes tratamento explícito. Como o
  **sujeito** dos dois é a negação do L1, o tratamento correto é fixar
  `@TestPropertySource(properties = "atlas.acl.l1.stage=A")` neles (a regra do ADR §3.6 admite override
  **forçando `A`**), atualizando `SR-17` e o `grep` mecânico de §16.2 por consequência (ver ATT-01).
  Varredura que fiz para achar candidatos (arquivos de teste com `COMPANY_MEMBER` **e** asserção de
  403): `grep` sobre `backend/bootstrap/src/test/java` devolve 15 arquivos; destes, os que afirmam 403
  de membro em rota com um dos três códigos e **não** foram tratados pela SPEC são os dois acima.
  `NodePermissionIT.java:185-189` (`@DisplayName("P2 without FOLDER_WRITE code -> 403 (L1 stage A)")`)
  **passa a passar por outro motivo** (o membro herda `READ` do root — `AbstractIT.java:252-265` — e o
  L2 responde 403 por `READ` sem `MANAGE`, `AclManageGuard.java:63-75`): o `@DisplayName` fica falso e
  o teste deixa de provar o que nomeia → ver `REVIEW-SECURITY.md` SEC-02.

---

## 3. Achados de atenção (🟡)

### 🟡 ATT-01 — dois critérios mecânicos de `grep` estão declarados com precisão falsa (e um deles aciona a própria cláusula de contenção)

- **Local**: `SPEC.md:273` (SR-17) · `SPEC.md:277` (SR-21) · `SPEC.md:967` · `SPEC.md:971` ·
  `PROPOSAL.md:207` · `PROPOSAL.md:209`
- **Problema**: (a) SR-21/§16.2 prometem `grep -rn "STAGE_B_MEMBER_WRITE" backend/*/*/src`
  **"vazio antes e depois"**. Medido por mim: **não está vazio antes** — retorna a própria declaração
  (`PermissionCatalog.java:24`, `private static final Set<String> STAGE_B_MEMBER_WRITE = Set.of(`).
  Lida ao pé da letra, a cláusula de contenção do ADR §4 ("se **qualquer** referência for encontrada,
  a remoção é **abortada**") dispararia contra o objeto da própria remoção.
  (b) SR-17/§16.2 prometem `grep -rn "atlas.acl.l1.stage=B" backend` retornando "**só**
  `AclMemberRootPersonalSecMatrixIT.java:44`". Medido: retorna também **`:41`** (o literal dentro do
  javadoc `{@code atlas.acl.l1.stage=B}`) e ainda os avisos de binário em
  `bootstrap/target/test-classes/...class`.
- **Impacto**: critério de pronto que "não fecha" em implementação correta; do lado de SR-21, risco de
  aborto por leitura literal. Ambos são verificáveis por um comando e vão custar uma rodada de
  discussão no VERIFY.
- **Correção sugerida**: reescrever os dois critérios com o resultado **esperado exato**:
  SR-21 → "`grep -rn "STAGE_B_MEMBER_WRITE" backend/*/*/src` retorna **somente** a linha de declaração
  (`PermissionCatalog.java:24`) antes, e **vazio** depois; nenhuma outra ocorrência em
  `backend/**/*.java`"; SR-17 → `grep -rn "atlas.acl.l1.stage=B" backend --include='*.java'` retorna
  `AclMemberRootPersonalSecMatrixIT.java:41` (javadoc) e `:44` (anotação), com a justificativa de §9.3.

### 🟡 ATT-02 — a premissa de `OP-2` é factualmente errada: o token de `bearer("COMPANY_MEMBER")` **tem** contexto de tenant

- **Local**: `SPEC.md:654-658` (OP-2) — "usa `bearer("COMPANY_MEMBER")` — token **sem** contexto de
  tenant (`AbstractIT:122-124`)".
- **Problema**: `AbstractIT.java:122-124` chama `TestAuthHelper.bearer(roles)`, que chama
  `token(UUID.randomUUID(), UUID.randomUUID(), roles)` → `tokenIssuer.generateToken(user, companyUser, roles)`
  (`TestAuthHelper.java`, método `bearer(String...)`/`token(String...)`), e o emissor **grava** o claim:
  `JwtProvider.java:95` → `.withClaim("company_id", companyUser != null && ... ? companyId : null)`.
  Logo `company_id` **está presente** (aleatório, de empresa inexistente) e
  `TenantContextInterceptor.java:47-49` aprova. O que discrimina a resposta sob `B` não é o guard de
  tenant, e sim a validação `@Valid` (`400`) — como a própria OP-2 admite na sequência.
- **Impacto**: a proveniência do status fixado em `T3-03` (`SPEC.md:318`, alínea (d)) seria escrita
  errada; e, mais grave, a premissa errada é o que deixa RED-01 invisível — quem acredita em "sem
  contexto de tenant" espera 404 do guard e não vê que as três linhas da matriz morrem em `400`.
- **Correção sugerida**: reescrever OP-2 com a evidência correta (`JwtProvider.java:95` +
  `TenantContextInterceptor.java:47-49`) e usar a mesma análise para corrigir a matriz (RED-01).

### 🟡 ATT-03 — o "detector" prescrito em `OP-3` não detecta o problema que ele nomeia

- **Local**: `SPEC.md:670-678` (OP-3) — "a asserção de que a **linha de baseline de L2 é lida e
  conferida igual nos dois contextos** é o detector".
- **Problema**: se o Spring **reusar** o mesmo contexto para os dois `@Nested` (o risco que a própria
  OP-3 descreve), a linha do `node_grant` de baseline será lida **igual** nos dois — a asserção passa
  **nos dois casos**, com contexto distinto ou com contexto compartilhado. Ela não distingue nada. O
  que efetivamente denuncia o contexto compartilhado é o par de expectativas **opostas**
  (`@Nested DefaultStage` ⇒ 201 vs `@Nested StageAOverride` ⇒ 403): com contexto único, uma das duas
  falha. Ou seja: a SPEC atribui a garantia ao mecanismo errado e deixa a correta implícita.
- **Impacto**: risco de o implementador confiar no "detector" e não instrumentar nada; e, no VERIFY,
  risco de declarar fechado um teste que talvez não separe A de B.
- **Correção sugerida**: reapontar a redação de OP-3/§9.5 para o detector real (o par 201/403 + a
  promoção a classe irmã se o contexto for único) e, se quiser fechar de verdade, exigir no teste uma
  asserção positiva do estágio resolvido por contexto (ex.: leitura de `Environment`/bean por
  `@Autowired` em cada `@Nested`, ou `@DisplayName` que fixe o estágio — o que a SPEC já pede, mas como
  rótulo, não como asserção).

### 🟡 ATT-04 — `EN-05` torna o comando de contraprova falho nesta máquina e o critério de §16.2 não admite a precondição

- **Local**: `SPEC.md:569-589` (EN-05) · `SPEC.md:972` (§16.2, "Suíte completa: `mvn clean install
  -Dintegration.test.skip=false -Pintegration` com `0 falhas`") · `harness.config.json:13-16`
- **Problema**: verifiquei o ambiente: `java -version` → **openjdk 25.0.2**; `JAVA_HOME`
  (`/home/joao/.sdkman/candidates/java/current`) → 25; `21.0.8-zulu` instalado; **não existe**
  `.sdkmanrc`/`.java-version`/`.tool-versions`. EN-05 manda acrescentar `maven-enforcer-plugin` com
  `requireJavaVersion [21,22)` — ou seja, o **mesmo** `mvn clean install` que é `commands.suiteFull`
  (`harness.config.json:14`) passa a **falhar** nesta máquina (é o comportamento pretendido por
  EN-05(b)) e o gate §16.2 fica inexequível sem `JAVA_HOME` explícito. A SPEC não declara essa
  precondição em nenhum lugar de §16.2, e `EN-04`/`EN-05` não tocam `commands.suiteFull` para
  incluir o ambiente.
- **Impacto**: a onda tem um critério de conclusão que só fecha com um export manual não escrito.
  Interage com EN-04 (mesma chave selada — ver ATT-06).
- **Correção sugerida**: declarar a precondição no critério ("`JAVA_HOME=.../21.0.8-zulu` +
  `mvn clean install -Dintegration.test.skip=false -Pintegration`") e no §10 EN-05; opcionalmente
  registrar que o `commands.suiteFull` selado continua sendo `mvn clean install` — o que significa que
  **o comando canônico passará a exigir o `JAVA_HOME` correto de quem o opera**.

### 🟡 ATT-05 — §16.2 alega ser o gate H6, mas omite itens do H6 e ignora a escalada por `riskPaths`

- **Local**: `SPEC.md:963-976` (§16.2) · `harness.config.json:43-50` · `.agents/rules/harness-config.md`
  (tabela de chaves: `riskPaths` / `escalateOnRisk`)
- **Problema**: o §16.2 lista 9 itens (build/suíte, ITs, grep, log, constante, code-review, EN-01..05,
  OP-1..03) e **omite**: H4 (avaliação contínua), `brain_store`/H5.2, encerramento de processos/H5.1 e o
  registro de `harness_status`/`code_review_status` em `workflow-state.json` — todos exigidos pelo §5 H6
  da `workflow-rules.md` (fonte da verdade, que prevalece). Mais: `harness.config.json:43-46` lista
  `riskPaths = ["**/security/**", "**/auth/**"]` com `escalateOnRisk.e2eGreenfield = "enforce"` e
  `evidenceScenario = "required"` (`:47-50`). Esta mudança edita `backend/security/impl/**`
  (`SPEC.md:60-63`, `:302`, `:310`) — ela **atinge um risk path** e, pela regra do config, o gate de
  E2E sobe de `warn` para **enforce**. A SPEC nunca menciona isso; ao contrário, declara "Frontend:
  nenhum" (`SPEC.md:146`) e não inclui nenhuma prova E2E no §16.2.
- **Impacto**: a onda pode ser declarada completa sem a evidência que o próprio config do harness
  exige, apesar de o fluxo afetado ser de UI (o PRD §11 diz que o fluxo de `drive`/`folders` passa a
  concluir onde hoje dá 403).
- **Correção sugerida**: acrescentar ao §16.2 os itens do H6 e um item explícito de E2E/escalada,
  com a decisão de quem a executa (e, se o dono decidir que a escalada não se aplica, escrever o
  **waiver** — silêncio não é waiver).

### 🟡 ATT-06 — metade do critério de pronto de `EN-04` não é verificável dentro deste repositório, e `EN-01`/`EN-04` escrevem em `protectedPaths` sem exigir o trailer

- **Local**: `SPEC.md:563-567` (EN-04, "Como se verifica") · `SPEC.md:475-486` (EN-01) ·
  `SPEC.md:873-877` (§14.8) · `harness.config.json:29-36` · `.opencode/plugins/gate.js:638-651` ·
  `.opencode/plugins/lib/seal.mjs:14-28`
- **Problema**: (a) as citações de código de EN-01/EN-04 estão **corretas** — conferi:
  `seal.mjs:14` = `sealCommands`, `seal.mjs:20` = `verifySeal`; `gate.js:640` = `loadPublishedSeal`
  dentro do intervalo `638-651` citado. Mas `loadPublishedSeal` só enxerga
  `ctx.publishedSeal`/`HARNESS_SEAL_JSON` e **não há selo publicado no worktree** — o critério
  "`verifySealOrDeny(commands, seal)` retorna ok com o selo vigente" (SPEC.md:565-566) não pode ser
  executado pelo SDD; ele depende de um passo de rollout do operador que a própria SPEC declara
  (`SPEC.md:557-562`). Como o §10 promete "critério de pronto **verificável**" para os cinco itens, um
  deles fica com metade não verificável.
  (b) EN-01 e EN-04 editam `.agents/rules/**` e `harness.config.json`, que estão em
  `protectedPaths` (`harness.config.json:29-36`); a exigência do trailer `Harness-Gate-Change` aparece
  só em §14.8 (`SPEC.md:873-877`), não no §10 — quem executar §10 isolado não é avisado.
- **Correção sugerida**: separar o critério de EN-04 em "verificável pelo SDD" (JSON + comando
  executando os `*IT` no relatório do Failsafe) e "verificável pelo operador" (selo), declarando os
  dois; e repetir a exigência do trailer no cabeçalho do §10.

---

## 4. Sugestões (🟢)

- 🟢 **SUG-01** — `SPEC.md:121` descreve `AclSecuritySweepIT` como "todo **403** de ACL projeta corpo
  fechado e log limpo"; o sweep aceita `{400,401,403,404,409,422,503}`
  (`AclSecuritySweepIT.java:97-100`) e é um sweep anti-PII, não um sweep de 403. A mesma imprecisão
  aparece na classificação de §9.6 (`SPEC.md:427`, "L2, tenancy, MANAGE e veto"). Ajuste de rótulo, sem
  efeito de execução.
- 🟢 **SUG-02** — `SPEC.md:318` cita o precedente do `ListAppender` como
  "`AclSecuritySweepIT.java:7-9,40-42`". `:7-9` são de fato os imports do logback; `:40-42` é **prosa de
  javadoc**. O uso real (bind/attach/detach) está em `AclSecuritySweepIT.java:86-89` e `:109-112`.
  Trocar a citação pelo intervalo real evita que o implementador "confira" o lugar errado.
- 🟢 **SUG-03** — precisões de forma na convenção de artefatos: `T1-04` usa caminho com reticências
  (`backend/security/impl/.../permission/PermissionCatalog.java:24-25`, `SPEC.md:302`), enquanto todos os
  demais itens de §9 usam caminho completo; e a tabela de regressão de §9.6 cita **classes sem caminho**
  (`SPEC.md:423-430`), o que obriga o leitor a localizá-las. Também vale registrar uma vez que
  `matrix25` tem **27** casos (`L1EnforcementIT.java:78-107`) — a SPEC é rigorosa com o "27 códigos" em
  §3 e não com o nome do método que cita.

---

## 5. Reaplicação dos asserts (feita por mim, não aceita da tabela do autor)

### 5.1 `asserts/spec-gate.md` — 11 critérios (4 seções)

| # | Critério | Meu veredito | Onde conferi |
|---|---|---|---|
| 1.1 | ADRs com o porquê | ✅ passou | `SPEC.md:23-42` (ADR-001 governante, trade-offs, alternativas) + `:44-54` ("ADRs derivadas: nenhuma" com razão por escolha) |
| 1.2 | DDD Modular `api/impl/public` | ✅ passou | `SPEC.md:60-65`; conferido no código: alterações em `bootstrap` (config) e `security/impl` (`PermissionCatalog.java`), `security/api` intocado |
| 1.3 | Segurança/IAM + `@HasPermission` | ✅ passou | `SPEC.md:79-108`; `PermissionInterceptor.java:47-65` e catálogo conferem |
| 2.1 | ERD (se aplicável) | ✅ **passou** (não N/A) | `SPEC.md:138-149` — o mermaid existe, marcado como modelo **lido** |
| 2.2 | Event Registry (se aplicável) | ✅ N/A com razão | `SPEC.md:170-181` — concordo (não há evento) |
| 2.3 | Migrations com `V{YYYYMMDD}{NNN}` | ⚠️ **N/A por substância, não satisfeito pela letra** | `SPEC.md:151-154` declara que não há migration — correto na substância; o assert (`spec-gate.md:13`) não tem cláusula "se aplicável", então "✅ N/A" é auto-concedido |
| 3.1 | Invariantes de entidade | ✅ passou, com nota | `SPEC.md:189-197` (INV-01..07; INV-05/06/07 não são de entidade — adaptação declarada, aceito) |
| 3.2 | Invariantes de workflow | ✅ passou | `SPEC.md:199-211` |
| 3.3 | Test Strategy (unit + IT) | ⚠️ **passou com ressalva material** | `SPEC.md:287-330` (+ caminho por artefato); a superfície de regressão declarada em `:418-430` está **incompleta** — RED-01/RED-02 |
| 4.1 | Single file | ✅ passou | `SPEC.md` único; deltas inline em §14 |
| 4.2 | Domínio claro | ✅ passou | `SPEC.md:60-65`; divergência de template (lista legada TaskFlow) declarada em `:898` |

**Divergências contra a tabela do autor (`SPEC.md:881-905`)**, que diz "8 passaram, 3 N/A, nenhuma falha":
1. **2.1 (ERD)** — o autor marcou "✅ N/A — declarado"; eu marco **passou**, porque o artefato *contém*
   o diagrama. Divergência de rótulo, não de conteúdo.
2. **2.3 (Migrations)** — o autor marcou "✅ N/A — declarado" e escreveu "critério satisfeito pela via
   'não aplicável + razão'"; eu **recuso** o ✅, porque o assert não prevê essa via. O conteúdo está
   certo; o rótulo de "satisfeito" não.
3. **3.3 (Test Strategy)** — o autor marcou ✅ sem ressalva; eu marco ✅ **com ressalva material**
   (RED-01/RED-02). É a divergência que importa: é ela que sustenta o veredito REPROVADO.
4. O gate **não tem** critério de regressão/impacto, de traceabilidade ou de segurança de autorização —
   logo "11/11" **não** é evidência de qualidade. O autor declara isso corretamente (`SPEC.md:904-905`).

### 5.2 `asserts/proposal-gate.md` — 13 critérios + 3 bloqueadores

| # | Critério | Meu veredito |
|---|---|---|
| 1.1 | Problem Statement concreta + evidência | ✅ (`PROPOSAL.md:19-38`) |
| 1.2 | Impacto quantificado/qualificado | ✅ (`:25-32`) |
| 2.1 | In Scope específico | ⚠️ **passou com ressalva** — `PROPOSAL.md:84-102` lista arquivos e artefatos com linha, mas **não** lista as consequências de escopo (12 endpoints portadores dos 3 códigos, 6 deles de gestão de ACL; os ITs que mudam de camada) |
| 2.2 | Out of Scope explícito | ✅ (`:116-137`, 9 exclusões) |
| 2.3 | Escopo único | ✅ com ressalva declarada (`:244`) — concordo com a ressalva |
| 3.1 | Architecture Impact completo | ✅ (`:143-150`, "nenhum" explícito em frontend/DB/eventos) |
| 3.2 | Conflitos / DDD | ✅ (`:145`) |
| 3.3 | RBAC avaliado | ✅ — mas só como "não removido/afrouxado" (`:149`); a remoção da **barreira L1** dos 6 endpoints de gestão de ACL não é declarada (REVIEW-SECURITY SEC-01) |
| 4.1 | Documentos alvo | ✅ (`:159-166`, 6 documentos) |
| 4.2 | ADDED/MODIFIED/REMOVED por documento | ✅ (`:159-173`) |
| 5.1 | Success criteria testáveis | ✅ (`:193-215`) |
| 5.2 | Critério funcional | ✅ 201/201/403 (`:195-202`) |
| 5.3 | Critério técnico | ✅ (`:206-215`) |
| A/B/C | Bloqueadores | ✅ inativos — concordo em especial com B (`:254`): §4 lista `bootstrap` + `security/impl` e o In Scope cobre ambos |

**Divergência contra a tabela do autor (`PROPOSAL.md:238-258`)**: ele marca 13/13 sem qualquer
ressalva além do 2.3; eu mantenho os 13 passando, mas com **ressalva em 2.1 e em 3.3**. Nenhum
bloqueador é acionado — o problema da onda não é o PROPOSAL, é o impacto declarado a menos na SPEC.

---

## 6. Rastreabilidade dos 24 `SR-xx`

- **Origem**: 24/24 têm origem — 10 trazem `RF-xx` (SR-07, 08, 12, 13, 14, 15, 16, 18, 22, 23) e 20
  trazem item do ADR (as duas contagens se sobrepõem nos 6 de origem dupla); **nenhum** sem origem. Os 8
  `RF-01..RF-08` do PRD estão mapeados
  (`SPEC.md:952-961`) e **nenhum** `RF-xx` ficou órfão. Confere com a contagem do autor
  (`SPEC.md:940-950`), que reapliquei linha a linha em §8.2 (`:257-280`).
- **Prova**: 24/24 nomeiam arquivo/classe. Os artefatos declarados "novo" são exatamente três
  (`PermissionCatalogStageResolutionTest`, `PermissionCatalogStageLogTest`, `L1StageBRollbackIT`) e
  todos os outros nomes existem no repositório — verifiquei um a um:
  `RootMemberFolderCreationIT`, `AclMemberRootPersonalSecMatrixIT`, `L1EnforcementIT`,
  `AclSecuritySweepIT`, `TenantScopedRouteSweepIT`, `TenantIsolationACLIT`, `NoReadAccessIT`,
  `RootEveryoneLockoutIT`, `AclMemberRootPersonalIT`, `PersonalFolderVetoIT`, `AclRolloutReadinessIT`,
  `DocumentControllerIT`, `FolderControllerIT`, `RootFolderQuotaRateLimitIT`, `SchemaAlignmentTest`,
  `PermissionCatalogTest`. **Nenhum `SR` sem prova.**
- **Qualidade das provas (defeitos, não ausências)**: SR-21 (grep falso por construção — ATT-01 a),
  SR-17 (grep impreciso — ATT-01 b) e SR-14, cuja prova principal é o `@Nested DefaultStage` do IT novo
  (válida) mas cuja "regressão" nomeia `DocumentControllerIT`/`FolderControllerIT` sem que eu tenha
  conseguido confirmar que eles exercitam upload por `COMPANY_MEMBER` (declarado em §11 abaixo).

---

## 7. Itens de engenharia de C-02 (§10)

- **Sem número de RF**: ✅ — `SPEC.md:437-441` declara "não recebem número `RF-xx`" e §13 item 12
  (`:714-715`) proíbe promovê-los; reapliquei a checagem: nenhum `EN-0x` aparece em §8.2 (`:257-280`)
  nem na matriz de §16.1 (`:913-938`).
- **Critério de pronto verificável**: ✅ na forma (todos os cinco têm "Como se verifica" com comando),
  com dois defeitos de conteúdo já achados: **ATT-04** (EN-05 × §16.2) e **ATT-06 a** (metade do
  critério de EN-04 depende do selo do operador). Precisões que conferi e que se sustentam:
  EN-01 (`SPEC.md:451-456`): `scripts/` **não existe**, `.github/` **não existe**,
  `harness.config.json:14-15` tem `suiteFull` e `unit` = `"mvn clean install"`, e
  `.agents/rules/harness-config.md:13`/`:15` contêm, de fato, "no Java/Maven backend" e
  "node tests + static checks" — a divergência prosa×config que EN-01 descreve é **real**.
  `.agents/rules/prd-adr-pipeline.md:27-28` e `:71-73` e `.agents/rules/workflow-rules.md:323` também
  conferem (declaram 🟢 repo via `scripts/static-checks.mjs`).
  EN-02 (`SPEC.md:502-517`): recontei — `find backend -name '*IT.java' -path '*/src/test/*' | wc -l`
  = **104**; `find frontend/src/modules -name '*.vue' | wc -l` = **37**; `frontend/src` = **49**.
  Os números do texto novo batem com o repositório.
- **Efeito do item sobre `protectedPaths`**: ver ATT-06 b (falta repetir a exigência do trailer no §10).

---

## 8. A SPEC prescreveu o que o ADR congelou? Prescreveu algo a mais?

- **Prescrito (ADR §2-a..e)**: parâmetro/valores/default (`SR-01`..`SR-04`), os três códigos
  (`SR-05`/`SR-06`), fail-closed + sweep (`SR-08`/`SR-09`), log de boot com valor resolvido
  (`SR-10`/`SR-11` + §9.4), rollback env+restart sem hot-swap e sem tenant (`SR-12`), prova de §3.1–3.9
  (§9.1–§9.5, incluindo o desenho de dois contextos e a regra de override de §3.6), remoção da constante
  com cláusula de contenção (`SR-21`). **Nada do que o ADR congelou ficou de fora.**
- **Divergências da letra do ADR (declaradas, não escondidas)**:
  1. ADR §3.1 exige que o caso reescrito de `L1EnforcementIT` passe a exigir **2xx/201 sem override**;
     a SPEC resolve por `OP-2` (`SPEC.md:652-668`) que naquela classe isso é indecidível e move o
     201 para os ITs com fixture. Tecnicamente **concordo** com a análise, mas é alteração da letra de
     um ADR **congelado**, feita por quem não é o dono do ADR: precisa de **ratificação explícita**
     (registro no VERIFY ou nota no ADR-INDEX) — hoje ela está apenas declarada como divergência.
  2. `SR-15`/`T3-03` fixam o status ao **observado** em vez de 2xx — mesma família da anterior.
- **Transbordo de escopo**: os cinco itens `EN-01..EN-05` (§10) não vêm do `ADR-001` — vêm de C-02, que
  o PRD §12 trata como habilitador de engenharia e que o usuário decidiu incluir na onda. A SPEC
  **declara** isso em vez de diluir (`SPEC.md:435-441`, `PROPOSAL.md:104-114`) e não promove nenhum item
  a requisito funcional. **Aceito como declarado**, com a ressalva de que dois deles (`EN-04` mexe em
  artefato selado; `EN-05` mexe no build) não são "re-baseline de documentação" e sim mudança de
  contrato de build — o texto de §10.1 (`SPEC.md:591-599`) os apresentaria, se lido apressadamente,
  como documentação. Não é defeito de escopo; é defeito de rótulo de risco.

---

## 9. Os três pontos abertos (`OP-1`, `OP-2`, `OP-3`)

- **OP-1** (`SPEC.md:628-650`) — **correto e verificado por mim**. Confirmei o fato: `stage()`
  (`PermissionCatalog.java:35-37`) devolve o valor normalizado de entrada e **não** tem consumidor
  algum — `grep -rn "\.stage()"` sobre o repositório inteiro retorna apenas menções em `.spec/**` e a
  própria declaração. A resolução (logar do mesmo predicado, deixar `stage()` intacto) é a certa e a
  alternativa cara (normalizar `stage()`) está nomeada com o preço. Sem achado.
- **OP-2** (`SPEC.md:652-668`) — **premissa falsa** (ATT-02). A conclusão (fixar o status observado,
  provar o 201 onde há fixture) sobrevive, mas a proveniência declarada está errada e a premissa errada
  é o que deixou RED-01 passar.
- **OP-3** (`SPEC.md:670-678`) — **detector errado** (ATT-03). Além disso, a "resolução prescrita" não
  é acionável como escrita: "declarar o desvio no VERIFY" depende de um detector que não detecta.

Nenhum dos três foi resolvido de forma a **esconder** problema real; dois foram resolvidos com base em
fato errado (OP-2) ou com garantia superestimada (OP-3). O que **esconde** problema real é a §9.6: a
tabela de regressão (RED-02) diz "intocado" para uma superfície que muda.

---

## 10. Requisito de teste sem caminho/nome de arquivo?

**Não há requisito de teste sem caminho/nome.** §9.1–§9.5 dão caminho completo + classe + método para
todo artefato de prova (`SPEC.md:299-303`, `:309-310`, `:316-321`, `:376-416`), e a convenção do
projeto está respeitada (IT em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/**`,
unit em `backend/security/impl/src/test/java/.../permission/**`, base `AbstractIT`, sem `@WebMvcTest`
nem RestAssured — `.agents/rules/backend-integration-tests.md`). Os defeitos são de **precisão de
citação** (`T1-04` com reticências; classes sem caminho em §9.6) e de **cobertura do impacto**
(RED-01/RED-02), não de forma do nome.

---

## 11. O que eu NÃO consegui verificar

1. **Não executei nada.** Não rodei `mvn`, não compilei, não executei um único teste. As previsões de
   status (400 nas linhas `:95`/`:96` da matriz, 404 nos dois ITs de anti-PII, 503 no tenant sem raiz)
   são **derivadas de leitura de código** — cadeia `@Valid`→`GlobalExceptionHandler.java:224-231`,
   `loadRoot`→`RootRepairRequiredException.java:68-69`, `AclManageGuard.java:63-75` — e não observadas.
   Elas precisam de confirmação na primeira execução (é exatamente o que `T3-03` alínea (a) prescreve).
2. **`DocumentControllerIT`/`FolderControllerIT` × `README` de SR-14**: não verifiquei se esses dois
   ITs exercitam upload por `COMPANY_MEMBER` (ou por admin). Se forem de admin, a "regressão" que SR-14
   nomeia não toca o caminho do membro — o que não invalida a prova principal (o IT novo), mas deixa a
   linha de regressão mais fraca do que o texto sugere.
3. **Não reapliquei** `plan-gate`, `tasks-gate`, `verify-gate`, `traceability-gate` nem `PRD-01`
   (fora do escopo pedido: só `spec-gate` e `proposal-gate`).
4. **Delta Specs (§14)**: não conferi linha a linha os documentos alvo de fora de `.spec/**` —
   em particular `JIRA_BOARD.md:237/243`, `.doc/especificacao-requisitos-ecm.md:51/53/160/269`,
   `.doc/roadmap-mvp-beta.md:67/86-88`, `.doc/arquitetura-backend.md:119` e `AGENTS.md:36/76`.
   Conferi apenas `AGENTS.md:36` (a frase existe) e os números de EN-02.
5. **Bloco `prd_adr`/`follow_ups` de `workflow-state.json`**: a SPEC afirma (`SPEC.md:438-441`) que
   `FU-ROADMAP-07/08` "precisam ser registrados no bloco do dono". Não verifiquei o conteúdo atual
   desse bloco (só vi, incidentalmente, `workflow-state.json:967` e `:985` tratando de O-1/O-2), nem se
   `FU-ROADMAP-04..06` já estão lá.
6. **Frontend**: não abri `frontend/`. A declaração "Nenhuma tela nova" (`SPEC.md:146`,
   `PROPOSAL.md:146`) e o impacto do novo status 503/404 na UI do membro não foram avaliados por mim.
7. **Estado do selo**: não verifiquei se `HARNESS_SEAL_JSON` está publicado nesta máquina/ambiente
   (só li `gate.js:638-651`). Por isso o critério de EN-04 permanece "não verificável por mim" e não
   "falso".
8. **Não validei** se `SR-21` (remoção da constante) quebra algum teste existente que a referencie por
   reflexão/string — o `grep` que fiz cobre texto, e nenhum *test* referencia a constante.
