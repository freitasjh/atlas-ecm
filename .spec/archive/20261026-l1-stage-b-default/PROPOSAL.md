# Change Proposal: L1 Stage B como default de produto (onda 0 — C-01 + C-02)

> **ID**: `l1-stage-b-default`
> **Status**: `Archived` — ciclo encerrado em 2026-10-26
> **Author**: architect (subagente) — onda 0 do roadmap
> **Date**: 2026-10-16
> **Source**: PRD aprovado `.spec/prd/prd-habilitacao-acl-l1/PRD.md` (§16 preenchido em 2026-10-16) → `RESEARCH.md` → **`ADRs/ADR-001-default-stage-b-por-configuracao/ADR.md`** (interface congelada).
> **Bucket**: `.spec/backend/` (features de backend) — `.spec/backend/l1-stage-b-default/`.
>
> **Nota de proveniência**: este PROPOSAL **não decide** nada. A decisão está congelada no
> `ADR-001`; o PRD fechou o resultado de produto. O que este documento faz é **declarar escopo,
> impacto e critérios** para o SPEC prescrever o que já foi decidido. Onde este documento
> divergir do ADR, **o ADR vence** e a divergência é defeito deste arquivo.
>
> **Revisão R2 (2026-10-16)**: este documento foi corrigido em resposta a `REVIEW-SPEC.md`
> (**REPROVADO** — 🔴2/🟡6/🟢3) e `REVIEW-SECURITY.md` (**APROVADO COM RESSALVAS** — 0🔴/4🟡/1🟢).
> As correções de escopo, alcance, critérios de `grep` e critérios de sucesso estão declaradas
> abaixo; o mapa achado × o que mudou × onde está na SPEC, §17. Nenhum dos dois relatórios foi
> alterado. O escopo do `ADR-001` **não** mudou (default por configuração, 3 códigos, fail-closed,
> rollback por env + restart, nenhum endpoint novo).
>
> **Revisão R3 (2026-10-16) — escopo devolvido ao congelado.** A R2 havia absorvido neste documento
> **dois desvios de segurança** do inventário do `.agents/rules/security-standard.md` (D-13, log de
> segurança na falha de login; D-14, mensagem interna na cadeia de login). Eles **saíram**: são
> **defeitos de segurança** e corrigi-los exige mudar Java de produção **além** do efeito do default,
> o que **excede** a interface congelada do `ADR-001`. Vivem agora no ciclo de bugfix próprio
> `.spec/bugs/security-login-hardening/` (`.agents/rules/workflow-rules.md` §4), aguardando o portão
> humano B1→B2. O que resta declarado aqui é o que o `ADR-001` já congelou, mais as consequências de
> **prova** e de **alcance** que a revisão exigiu (ajustes de teste de RED-01/RED-02 e as 6 rotas de
> gestão de grants de SEC-01).

---

## 1. Problem Statement

- **Contexto**: o catálogo de permissões do L1 (`PermissionCatalog`) é uma matriz hardcoded
  `Map<String, Set<String>>` de **27 códigos** (`backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalog.java:27,84`), e o estágio ativo é resolvido
  no construtor a partir de `atlas.acl.l1.stage`
  (`PermissionCatalog.java:30-33`). Hoje o default de produto é `A`
  (`backend/bootstrap/src/main/resources/application.properties:26` →
  `atlas.acl.l1.stage=${ATLAS_ACL_L1_STAGE:A}`).
- **Impacto atual**: em `A`, `COMPANY_MEMBER` recebe **apenas** os seis códigos de leitura
  (`PermissionCatalog.java:21-22,87`). Em `B`, o catálogo acrescenta o membro a **exatamente três**
  códigos — `FOLDER_WRITE`, `FOLDER_MOVE`, `DOCUMENT_WRITE` — via o helper `withMember`
  (`PermissionCatalog.java:118,119,122` + `:133-137`). Consequência de produto: na configuração
  padrão o membro comum **não cria pasta nem sobe documento** — o caso de uso mais básico de um ECM
  está indisponível, e a capacidade já existe e já é exercitada sob override por dois ITs
  (`RootMemberFolderCreationIT.java:29`, `AclMemberRootPersonalSecMatrixIT.java:44`). O produto fica
  **inerte para o usuário comum** e o admin é o único que cadastra conteúdo (PRD §1, §4).
- **Evidência**:
  1. `application.properties:26` — a alavanca desligada (default `A`).
  2. `L1EnforcementIT.java:239-248` — `@DisplayName("COMPANY_MEMBER FOLDER_WRITE in stage A -> 403 (transitory, documented)")`, corpo `whenMemberFolderWriteStageA_then403`, que espera `403`. É a documentação executável do comportamento transitório.
  3. `PermissionCatalogTest.java:35-53` — provas unitárias de que em `A` o membro tem zero códigos de escrita e em `B` tem os três.
  4. `RootFolderQuotaRateLimitIT.java:19-23` — o javadoc registra que o guard de quota usa o fixture
     **admin** justamente porque o default é `A` e a escrita de membro está atrás do estágio.
     **(R2)** Essa cláusula fica **falsa** após a virada: o texto do javadoc passa a declarar o default
     `B` e a razão real do fixture (o guard é **subject-agnostic**) — a SPEC §9.3.1 `T3-12`. O caminho do
     **membro** pelo guard **não** ganha IT nesta onda (limite declarado, SPEC §12.4).
  5. **(R2) A matriz do `L1EnforcementIT`** (`:78-107`, **27** casos) usa `member` como "papel que NÃO
     tem o código" em exatamente `FOLDER_WRITE` (`:95`), `FOLDER_MOVE` (`:96`) e `DOCUMENT_WRITE`
     (`:99`) — as três linhas param de ser 403 sob o default. É o achado 🔴 RED-01 da `REVIEW-SPEC.md`;
     a solução (papel `guest`, asserção inalterada) está na SPEC §9.7.
  6. **(R2) Dois ITs quebram por outro motivo**: `DeniedResponseProjectionIT.java:92-104` e
     `AclHttpContractIT.java:247-253` afirmam **403 do L1** para membro, e sob o default o L2 responde
     **404** (o membro não tem `READ` no `FIXTURE_FOLDER`) — achado 🔴 RED-02; tratamento na SPEC §9.6
     (`@TestPropertySource` de classe forçando `A`, sem afrouxar asserção).

---

## 2. Proposed Solution

**Resumo**: o **default de produto** de `atlas.acl.l1.stage` passa de `A` para `B` por **uma linha de
configuração**, preservando `ATLAS_ACL_L1_STAGE` como rollback operacional; nenhum Java de produção
muda de comportamento além do efeito desse default, mais duas adições **neutras em comportamento** —
a linha de log `INFO` de boot que declara o estágio resolvido (§2-d do ADR) e a remoção da constante
morta `STAGE_B_MEMBER_WRITE` (§4 do ADR).

> **Correção (R2) — o que o resumo acima **não** cobre, e passa a ser declarado aqui.** A onda **não**
> é "só a linha de configuração". Além dela há: (a) **ajustes de teste** exigidos por evidência —
> 3 linhas da matriz do `L1EnforcementIT` (RED-01) e 2 ITs pinados no estágio `A` (RED-02), SPEC §9.6;
> (b) **um alcance novo que a primeira redação negava**: as **6 rotas de gestão de grants** de ACL
> deixam de ter a barreira L1 e passam a depender **só** do L2 `MANAGE` (SPEC §3, achado `SEC-01`).
> Nada disso é capacidade nova de produto; tudo isso está declarado em vez de diluído.
>
> **(R3) O que saiu desta lista**: os dois desvios de segurança (D-13/D-14) que a R2 havia somado aqui
> **não** são mais escopo desta proposta — eles excedem o `ADR-001` e vivem no ciclo de bugfix
> `.spec/bugs/security-login-hardening/`. Com isso a proposta volta a descrever **o escopo congelado**
> mais as consequências de prova/alcance acima.

**Abordagem** (tudo congelado no `ADR-001`, §2):

- **Configuração** (`application.properties:26`): `atlas.acl.l1.stage=${ATLAS_ACL_L1_STAGE:B}`.
  Parâmetro `atlas.acl.l1.stage` / env `ATLAS_ACL_L1_STAGE`; valores `A|B` após `trim().toUpperCase()`.
- **Fallback inline preservado**: o `@Value("${atlas.acl.l1.stage:A}")` (`PermissionCatalog.java:30`)
  **permanece `:A`** — só a propriedade muda o default; o inline é defesa em profundidade no lado da
  negação.
- **Alcance exato**: três códigos (`FOLDER_WRITE`, `FOLDER_MOVE`, `DOCUMENT_WRITE`). Nenhum outro dos
  27 depende do estágio; `MANAGE` e deletes/publish/`GROUP_*`/`USER_*`/`COMPANY_WRITE`/`TYPE_*`
  seguem admin-only.
- **Fail-closed preservado**: código de permissão desconhecido continua ⇒ 403 em `A` e em `B`
  (`PermissionInterceptor.java:54-60`); valor de estágio inválido continua caindo no lado restritivo.
- **Observabilidade**: **uma** linha `INFO`, uma vez por contexto, emitida pelo componente que
  resolve o estágio, declarando o **valor resolvido** (`A`/`B`) e o **nome da propriedade**. Endpoint
  novo, indicador de saúde novo ou ampliação de
  `management.endpoints.web.exposure.include` (hoje `health`, `application.properties:28`) são
  **proibidos**.
- **Rollback**: `ATLAS_ACL_L1_STAGE=A` no ambiente do deploy **+ restart**. Sem deploy de código, o
  jar é byte-a-byte o mesmo. **Não** é hot-swap; **não** é por tenant.
- **Alternativas descartadas** (detalhe e fontes em `RESEARCH.md` e `ADR-001` §5.2):
  **B** (manter `A` e conceder os três códigos por configuração de ambiente/tenant) — complemento, não
  substituto do default; adiada para `C-19` (onda 6). **C** (manter `A` e remover os códigos de
  escrita) — contradiz o resultado de produto aprovado e torna o ECM read-only para o membro.
  **D** (mover papel→código para dado) — é a onda 6 puxada para a onda 0; destino estrutural de
  `C-19`.

---

## 3. Scope

### In Scope

**C-01 — virada do default do estágio (capacidade de produto)**

- [ ] `backend/bootstrap/src/main/resources/application.properties:26` — default de `A` para `B`
      (`${ATLAS_ACL_L1_STAGE:B}`).
- [ ] Linha de log `INFO` de boot com o **estágio resolvido** + nome da propriedade, emitida pelo
      `PermissionCatalog` (§2-d do ADR) — inclusive a derivação do valor **resolvido** (ver `OP-1` no
      SPEC §12.1: `stage()` devolve o valor normalizado de entrada, **não** o resolvido).
- [ ] Remoção da constante morta `STAGE_B_MEMBER_WRITE` (`PermissionCatalog.java:24-25`; **R2 — fato
      corrigido**: a **única** ocorrência em código é a **própria declaração** — `grep -rn
      "STAGE_B_MEMBER_WRITE" backend/*/*/src` retorna **1 linha antes** e **vazio depois**; o "vazio
      antes" que a R1 declarava era falso por construção), com a **cláusula de contenção** do ADR §4
      **não acionada**: se alguma referência aparecer, a remoção é **abortada** e a decisão reverte para
      "registrar como débito", com o desvio declarado no SPEC/VERIFY.
- [ ] Prova de teste reescrita/nova (ADR §3): `L1EnforcementIT:240` reescrito como **positivo sob o
      default** (com asserção **positiva**: corpo ≠ literal de deny do L1 e status ≠ 403) + caso
      negativo com `@TestPropertySource(properties = "atlas.acl.l1.stage=A")` **só em `@Nested`/método**
      (anotação de classe é **vetada** — SPEC `T3-04`);
      **`L1StageBRollbackIT`** novo conforme o desenho do RESEARCH (dois `@Nested`), com dois
      instrumentos distintos: (i) a linha de `node_grant` do baseline conferida **igual** nos dois
      contextos — garantia **negativa**, descarta o L2 como causa; (ii) o **detector de contexto** — a
      asserção **positiva** do estágio resolvido por contexto + o par de expectativas opostas sobre um
      código sensível (SPEC `OP-3`/§9.5 item 1), com **prova por mutação** exigida no VERIFY;
      `RootMemberFolderCreationIT` **perde** o override `stage=B` para virar prova do default;
      preservados o *sweep* de `@HasPermission` em `/internal/**` e o probe de código desconhecido.
- [ ] Cobertura adicional exigida por **RF-02** do PRD (subida de documento pelo membro sob o
      default): caso no `@Nested DefaultStage` do `L1StageBRollbackIT` (criar pasta na raiz → subir
      documento na pasta criada), com o simétrico em `A`. Declarada como cobertura **além** do mínimo
      do ADR §3.5 (que é um mínimo), sem alterar o contrato congelado.
- [ ] **(R2) Ajustes de teste exigidos por evidência** (achados RED-01/RED-02/SEC-02 — SPEC §9.3.1 e
      §9.6): as **3 linhas** da matriz do `L1EnforcementIT` que usam `member` como "papel sem o código"
      (`FOLDER_WRITE`, `FOLDER_MOVE`, `DOCUMENT_WRITE`) passam a usar **`guest`**, sem mudar a
      asserção; `DeniedResponseProjectionIT` e `AclHttpContractIT` recebem
      `@TestPropertySource(properties = "atlas.acl.l1.stage=A")` **de classe** (o sujeito deles é o
      403 do L1); o `@DisplayName` de `NodePermissionIT:185` e os javadocs de `AclSecuritySweepIT:186-190`
      e `RootFolderQuotaRateLimitIT:19-23` passam a declarar a camada/estágio reais. **Nenhuma
      asserção é afrouxada.**
- [ ] **(R2) Caso novo do estado intermediário** (achado SEC-04 → requisito `SR-25`): membro ativo em
      tenant **sem raiz** ⇒ **503** `{code: ROOT_REPAIR_REQUIRED, reason: ROOT_MISSING}` com **zero
      escrita**, mais o contraste 404 anti-oracle para raiz sem grant (SPEC §9.5 item 4).
- [ ] **(R2) Prova do alcance de gestão de grants** (achado SEC-01): membro **com** `MANAGE` de posse
      usando `PUT /internal/folders/{novo}/permissions` ⇒ **200**; membro **sem** `MANAGE` ⇒ **404**
      anti-oracle; e o par de proveniência 404 (L2, default) × 403 (L1, `A`) na mesma rota.

**C-02 — itens de ENGENHARIA (não-RF)** — decisão do usuário, registrada
com id próprio e critério de pronto verificável. **Não** ganham número de `RF-xx` e **não** entram na
contagem de requisitos funcionais (ver SPEC §10).

| Id | Item de engenharia | Natureza |
|---|---|---|
| `FU-ROADMAP-04` | Prosa vs. runner: decidir (corrigir a prosa **ou** criar `scripts/static-checks.mjs`) e registrar a decisão | documentação/esteira |
| `FU-ROADMAP-05` | Re-baseline do `AGENTS.md` ("sem `integration-test` e sem `frontend` ainda") | documentação/esteira |
| `FU-ROADMAP-06` | Re-baseline de `.doc/especificacao-requisitos-ecm.md` e `.doc/roadmap-mvp-beta.md` ("ACL inexistente", "`@HasPermission` decorativo") | documentação/esteira |
| `FU-ROADMAP-07` | `harness.config.json` → `commands.suiteFull = "mvn clean install"` **não roda nenhum `*IT`** | build/contraprova (artefato selado) |
| `FU-ROADMAP-08` | `java` do PATH é **25**; o projeto exige **21** | build/toolchain |

### Out of Scope

- **L2 / ACL de nó**: `NodePermissionResolver` e a decisão por nó ficam **intactos**; nenhum `node_grant`
  novo, nenhuma alteração de herança, nenhum recálculo de ACL. A virada habilita o membro **no L1**; em
  nó sem grant no L2 a resposta continua sendo negação.
- **`MANAGE` para `COMPANY_MEMBER`**: **vetado**; segue exclusivo de admin. O `MANAGE` de **posse** que
  o criador recebe no nó que ele mesmo criou é comportamento de L2 **pré-existente**, node-local e não
  propagável — a virada **não** o concede nem o estende.
  **(R2) Alcance declarado (achado SEC-01)**: as **6 rotas de gestão de grants** de ACL
  (`PUT`/`DELETE` em `/internal/{folders,documents}/{id}/permissions` e `…/permissions/inheritance`)
  são guardadas pelos **mesmos três códigos** que a virada concede; com o default `B` a barreira **L1
  desaparece** nelas e a decisão passa a ser **só** do L2 `MANAGE` (`AclManageGuard`). É alcance novo,
  aceito com prova (SPEC §3 e §9.5) e **não** escalação acima do L2. **Fora de escopo**: criar um
  código de catálogo novo, não sensível ao estágio, para repor o L1 nessas rotas — exige **ADR novo**.
- **RBAC customizado por tenant / papel→código em dado** (`C-19`, onda 6): não é desta virada.
- **Rollback por tenant**: adiado para `C-19`; esta virada **não** cria caminho de configuração por
  tenant.
- **Observabilidade por endpoint / actuator**: **recusada**; a lacuna é fechada **apenas** pela linha
  de log.
- **Migração de banco / schema / enum novo / código de permissão novo / tela**: nada disso entra. A
  virada **não** cria nem altera dado.
- **`atlas.acl.enforcement.enabled`** e `aclReadiness`: parâmetro ortogonal, **não** é tocado.
- **Remoção da mecânica de dois estágios**: a mecânica `A`/`B` permanece; muda o default.
- **Cortar/alterar escopo do roadmap**: nenhuma janela, esforço, confiança ou ordem de onda é tocada
  (`Σ` = 222,5u intacta).
- **C-02 também não é capacidade de produto**: os itens acima são re-baseline de
  documentação/esteira e correções de engenharia; **não** viram requisito funcional (PRD §7 e §12).
  **(R2/R3) Precisão necessária**: os **cinco** itens (`FU-ROADMAP-04..08`) **não** alteram
  comportamento observável do produto. Os **dois desvios de segurança** que a R2 havia acrescentado
  aqui (log de segurança na falha de login; mensagem interna na cadeia de login) **saíram**: eles
  **são** observáveis e excedem o `ADR-001`, então vivem no ciclo de bugfix
  `.spec/bugs/security-login-hardening/` (`workflow-rules.md` §4), com portões próprios. Manter aqui
  um requisito que excede o `ADR-001` seria, na correção, repetir a classe de defeito reprovada em
  `SEC-01` (alcance não declarado).

---

## 4. Architecture Impact

| Aspecto | Impacto | ADR Necessário? |
|---------|---------|-----------------|
| **Backend (módulos afetados)** | `bootstrap` (1 linha de `application.properties:26`) e `security/impl` (2 edições neutras em `PermissionCatalog`: remoção da constante morta `:24-25` e a linha de log de boot no construtor `:30-33`). **(R3) Nenhum terceiro módulo**: `identity/impl` **não** é tocado — os dois desvios de segurança que a R2 havia absorvido saíram para ciclo de bugfix próprio (`.spec/bugs/security-login-hardening/`). `security/api`, `access-control/*`, `document/*`, `identity/*`, `commons/*` **intactos** | **Não** — o `ADR-001` congelado cobre a decisão, e o escopo voltou ao que ele congelou |
| **Frontend (componentes/stores)** | **Nenhum arquivo é tocado.** A superfície de UI existente (`drive`/`folders`) passa a concluir para o membro comum; o 403 hoje é a única barreira. Nenhuma tela, store, rota ou chave i18n nova. **(R2) Declarado como limite**: o **status novo** que o membro passa a poder ver neste estado (503 `ROOT_REPAIR_REQUIRED`) **não** tem tratamento de UI avaliado nesta onda — nenhuma das duas revisões abriu `frontend/`, e esta proposta também não promete tela (SPEC §12.4) | **Não** |
| **Banco de dados (migrations)** | **Nenhuma migration, nenhum schema, nenhum backfill, nenhum `node_grant` novo.** O `SchemaAlignmentTest` do bootstrap não é afetado por não haver coluna nova | **Não** |
| **Multi-tenancy** | Isolamento **inalterado** e **não** ganha caminho novo. Declaração explícita: a virada é **por processo** (o estágio é resolvido uma vez por contexto, no construtor do bean singleton) — logo **não** existe rollback por tenant, e o dado de um tenant continua inacessível a outro. As 6 rotas de grants alcançáveis continuam decididas por nó **com `company_id`** (`AclManageGuard`; prova `TenantIsolationACLIT`) | **Não** |
| **Segurança / RBAC** | Impacto **nominal e fechado**: em `B`, o efetivo de escrita de `COMPANY_MEMBER` passa a ser **exatamente** `{FOLDER_WRITE, FOLDER_MOVE, DOCUMENT_WRITE}`; em `A`, `∅`. `MANAGE` (nível do L2) e todos os demais códigos **não** mudam e nenhum código novo existe. **(R2) Alcance adicional declarado**: nesses três códigos estão também as **6 rotas de gestão de grants**, que perdem a barreira L1 e passam a depender **apenas** do L2 `MANAGE` — aceito com prova (SPEC §3/§9.5), **sem** escalação acima do L2 e com os vetos de área pessoal intactos. Nenhum `@HasPermission` é removido, afrouxado ou contornado; o *sweep* "todo `/internal/**` carrega `@HasPermission` ou está em allowlist" permanece; fail-closed de código desconhecido permanece (403 nos dois estágios). **Régua**: `.agents/rules/security-standard.md` (itens 1, 2, 10, 11 desta mudança; SPEC §4) | **Não** |
| **Eventos (Kafka/RabbitMQ/async)** | **Nenhum evento novo, nenhum evento alterado.** A única saída nova é a linha de log de boot — observabilidade, **não** evento de domínio: sem produtor de domínio, sem payload de negócio, sem chave de idempotência, sem consumidor | **Não** |

---

## 5. Delta Preview

Documentos existentes que o SPEC desta feature afeta. Cada linha foi **conferida por leitura**; o
caminho e a linha estão no SPEC §14 (Delta Specs), com o texto novo.

| Documento Alvo | Tipo de Mudança | Seção / Linha Afetada (conferida) |
|----------------|-----------------|-----------------------------------|
| `.agents/rules/backend-coding-standards.md` | **ADDED** | nota nova sobre o default do L1 (B), rollback por env+restart e o conjunto fechado de 3 códigos; entra após a seção `## Baseline de raiz e área pessoal (ADR-024 / ADR-022 rev.3)` (linha 143) |
| `AGENTS.md` | **MODIFIED** | linha 36 ("Sem `integration-test` e sem `frontend` ainda") e linha 76 (`*IT.java` in `integration-test/` (when created)) — re-baseline `FU-ROADMAP-05` |
| `.doc/especificacao-requisitos-ecm.md` | **MODIFIED** | linhas 51 (RF02 "não aplicado em runtime"), 53 (RF04 "❌ Não existe BC `access-control`"), 160 (gap G-19), 269 ("hoje decorativo — G-19") — re-baseline `FU-ROADMAP-06` |
| `.doc/roadmap-mvp-beta.md` | **MODIFIED** | linha 67 (`@HasPermission` decorativo — G-19) e o bloco §"Decisões" linhas 86-88 — re-baseline `FU-ROADMAP-06` |
| `.doc/arquitetura-backend.md` | **MODIFIED** | linha 119 (declara `@HasPermission` **decorativo** / "qualquer usuário autenticado acessa qualquer endpoint") |
| `JIRA_BOARD.md` | **MODIFIED** | linha 237 (`estágios A/B (atlas.acl.l1.stage, default A)`) — uma cláusula; a linha 243 é registro histórico de batch e **não** é re-baselinada |

**Conferidos e NÃO listados** (verificados, sem necessidade de mudança — a razão está no SPEC §14.7):
`.doc/roadmap-produto.md` (plano de programa datado; a "Regra de retenção do `stage A`" da linha 340 é
**satisfeita** por esta SPEC, não contradita); `.spec/backend/access-control/{SPEC,TASKS}.md` e
`.spec/backend/document/SPEC-022-*.md` (artefatos de ciclo anteriores, congelados por disciplina de
arquivo); `.agents/rules/backend-integration-tests.md` (já descreve `bootstrap/src/test` como local
alternativo válido, linhas 83/87-88). **(R2)** Esta conferência é **do autor**; a `REVIEW-SPEC.md`
§11.4 declara que **não** revalidou os documentos de fora de `.spec/**` — a revalidação linha a linha é
do VERIFY, no `archive`.

---

## 6. Risk Assessment

| Risco | Probabilidade | Impacto | Mitigação |
|-------|---------------|---------|-----------|
| **R1 — a virada afrouxa o fail-closed**: código desconhecido passaria a ser aceito | Baixa | Alto | Código desconhecido segue **403 nos dois estágios** (`PermissionInterceptor.java:54-60`; `isKnownCode` intacto). Prova: probe `/l1-probe/unknown-code` no `L1EnforcementIT` + asserção nos dois contextos do `L1StageBRollbackIT` |
| **R2 — vaza escrita além do nó pretendido** | Baixa | Alto | O L2 decide; `ROOT_BASELINE` é **node-local** (`EVERYONE` WRITE só na raiz, nunca propaga — ADR-024, citado em `.agents/rules/backend-coding-standards.md:143`). Prova: `PersonalFolderVetoIT`, `NoReadAccessIT`, e o delta provado no próprio novo IT |
| **R3 — rollback impossível sem deploy** | Baixa | Alto | Rollback = env `ATLAS_ACL_L1_STAGE=A` + restart; `L1StageBRollbackIT` prova A→B→A. **Limite declarado**: não é hot-swap e não é por tenant |
| **R4 — nó na área pessoal aceitaria escrita de não-dono** | Baixa | Alto | Veto server-side de dono permanece nos **dois** estágios; `PersonalFolderVetoIT` e `AclMemberRootPersonalIT` como gate |
| **R5 — a linha de log diverge do estágio efetivo** | **Média** | Médio | A linha é emitida **pelo mesmo componente** que resolve o estágio e o valor logado deriva do **mesmo predicado** que decide o catálogo (contrato prescrito no SPEC; ver `OP-1`, porque `stage()` devolve o valor normalizado de entrada e **não** o resolvido para entrada inválida). Prova: teste de captura de saída |
| **R6 — teste força `stage=B` "para provar o default"** (prova falsa) | Média | Alto | Regra do ADR §3.6: depois da virada, **nenhum** teste pode forçar `B` para provar o default; override só é admitido forçando `A`. **(R2) Critério escopado e exato** (o anterior era falso por construção — `REVIEW-SPEC.md` ATT-01b): `grep -rn 'atlas.acl.l1.stage=B' backend --include='*.java'` deve retornar **exatamente 2 linhas**, ambas em `AclMemberRootPersonalSecMatrixIT.java` (`:41` javadoc declarado, `:44` anotação); `…=A` deve retornar só as **4** classes admitidas (SPEC `SR-17`) |
| **R7 — a prova desta onda fica fora da contraprova canônica** | **Alta** | Médio | `commands.suiteFull` é `mvn clean install` e o Surefire **exclui** `**/*IT.java` (`backend/pom.xml:66-71`); só o profile `integration` (Failsafe, `:85-109`) roda ITs. Mitigação: a prova é executada explicitamente com `-Pintegration` e registrada no VERIFY; a correção declarada do comando é `FU-ROADMAP-07` (item de engenharia desta mesma onda). **(R2) Precondição**: por `EN-05`, o comando passa a **exigir** `JAVA_HOME` no JDK 21 (`SPEC §10`, `EN-05`, §16.2) |
| **R8 — (R2) as 6 rotas de gestão de grants perdem a barreira L1** (achado SEC-01) | **Alta** (o alcance é certo) | Médio | Não há escalação acima do L2: a decisão continua `MANAGE` no nó, que o membro só tem onde já o tinha (posse do nó criado ou concessão de admin); `MANAGE` é a semântica do nível; vetos de área pessoal (403/404/422) intactos; ADR-024 não violado (prova `NodePermissionResolver.java:93-104`). **Mitigação**: declarado no SPEC §3/§13/`SR-07` e **provado** — membro com posse ⇒ 200 numa rota de grant; membro sem `MANAGE` ⇒ 404 anti-oracle (SPEC §9.5) |
| **R9 — (R2) o membro passa a ver 503 no estado intermediário** (achado SEC-04) | Média | Médio (contrato/suporte, não segurança) | Fail-closed **confirmado**: raiz ausente ⇒ 503 `ROOT_REPAIR_REQUIRED`/`ROOT_MISSING` (`FolderServiceImpl.java:181`→`:635-637`), raiz sem grant ⇒ 404 anti-oracle (`AclGateImpl.java:89-90`), e **zero escrita** nesses caminhos. **Mitigação**: status declarado (não acidental) e caso de teste próprio com asserção de `code`/`reason`/`status` e de zero escrita (SPEC `SR-25`, §9.5 item 4) |

---

## 7. Success Criteria

**Funcional (ponto de vista do usuário)**

- [ ] Com a configuração **padrão** (sem override), um `COMPANY_MEMBER` ativo **cria pasta na raiz**
      e a resposta é **201**.
- [ ] Com a configuração **padrão**, o mesmo membro **sobe documento** na pasta que ele criou e a
      resposta é **201**.
- [ ] Com a configuração **padrão**, o mesmo membro continua recebendo **403** em operação de
      **gestão** (`MANAGE`) — não ganhou gestão. **(R2) Precisão**: o membro **alcança** as 6 rotas de
      gestão de grants onde o L2 já lhe dá `MANAGE` (posse do nó que ele criou) — o que ele **não**
      ganha é `MANAGE` novo, e onde não tem `MANAGE` a resposta é 404/403 anti-oracle.
- [ ] **(R2) Estado intermediário**: com o membro alcançando a rota, um tenant **sem raiz** responde
      **503** `{code: ROOT_REPAIR_REQUIRED, reason: ROOT_MISSING}` — **não** 403/404 — e **zero escrita**
      acontece; raiz presente **sem** grant responde **404** anti-oracle.
- [ ] Definindo `ATLAS_ACL_L1_STAGE=A` no ambiente e reiniciando o processo, o membro **volta** a
      receber **403** ao criar pasta, com o **mesmo artefato** (sem deploy de código).

**Técnico (verificável, binário)**

- [ ] `application.properties:26` contém `${ATLAS_ACL_L1_STAGE:B}`.
- [ ] **(R2 — critério corrigido, era falso por construção)** `grep -rn "STAGE_B_MEMBER_WRITE"
      backend/*/*/src` retorna **exatamente 1 linha antes** (a própria declaração,
      `PermissionCatalog.java:24`) e **vazio depois**; nenhuma outra ocorrência em `backend/**/*.java`;
      **cláusula de contenção do ADR §4 declarada como NÃO acionada** (medida pelo `grep` independente
      da revisão — `REVIEW-SECURITY.md` §4.2), ou o desvio declarado conforme a cláusula.
- [ ] **(R2 — critério escopado)** `grep -rn "atlas.acl.l1.stage=B" backend --include='*.java'` retorna
      **exatamente 2 linhas**, ambas em `AclMemberRootPersonalSecMatrixIT.java` (`:41` javadoc, `:44`
      anotação — justificativa declarada); `…=A` retorna só as **4** classes admitidas. **Fora de
      `target/`** e sem binários.
- [ ] **(R2 — SEC-05)** o valor do estágio **não** vaza em resposta/header/corpo: nenhuma rota nova
      contém `stage` e nenhum handler ecoa a propriedade (`grep` em `web/**`, vazio).
- [ ] A linha de log de boot é capturada e afirma o estágio resolvido + `atlas.acl.l1.stage`.
- [ ] Build limpo (`mvn clean install`) **e** suíte de integração verde via
      `mvn clean install -Dintegration.test.skip=false -Pintegration` (**com `JAVA_HOME` no JDK 21 —
      precondição criada por `EN-05`, SPEC §10**) — a prova desta onda é de IT e
      **não** está no `suiteFull` (R7).
- [ ] **(R3) Desvios de segurança (D-13/D-14) fora desta proposta**: nenhum critério de log de
      segurança em falha de login nem de resposta genérica na cadeia de login é exigido aqui — os dois
      vivem em `.spec/bugs/security-login-hardening/` (`workflow-rules.md` §4), com portões próprios.
- [ ] **(R2) Detector de contexto** do `L1StageBRollbackIT` provado por mutação (a suíte **falha** se a
      mesma propriedade for posta nos dois `@Nested`) — SPEC §9.5 item 0.
- [ ] `PermissionCatalogTest` (A/B) e o novo teste de invariantes verdes; cobertura de service da
      `security/impl` preservada (≥ 80%).

**Qualidade**

- [ ] Zero 🔴 no `code-reviewer`; `🟡` corrigidos ou justificados.
- [ ] Nenhum requisito desta proposta sem prova nomeada (arquivo + classe/método) no SPEC.

---

## 8. Completion Metadata

- **Archived on**: —
- **Duration**: —
- **Archive path**: —
- **Files changed**: —

---

## 9. Validação contra o assert `asserts/proposal-gate.md`

> Assert aplicado **de fato** sobre este arquivo (leitura linha a linha), não declarado. Veredito por
> critério; critérios que não se aplicam são ditos como tal, com a razão.

| # | Critério do gate | Veredito | Evidência / razão |
|---|---|---|---|
| 1.1 | Problem Statement concreta, não abstrata, com evidência ou motivação real | ✅ **passou** | §1 cita `application.properties:26`, `L1EnforcementIT:239-248`, `PermissionCatalog.java:21-22,87,118-122` e `RootFolderQuotaRateLimitIT.java:19-23` |
| 1.2 | Impacto quantifica ou qualifica o custo do problema | ✅ **passou** | §1 "Impacto atual": membro sem pasta/documento (403) na configuração padrão; capacidade já existente e provada por 2 ITs sob override; admin como único capaz de cadastrar |
| 2.1 | In Scope específico, não vago | ✅ **passou, com ressalva endereçada (R2)** | §3 In Scope lista as entregas de C-01 com caminho/linha, **os ajustes de teste exigidos por evidência** (RED-01/RED-02), o caso do 503, a prova do alcance das 6 rotas e os **5** itens de engenharia com id. A `REVIEW-SPEC.md` §5.2 apontou que a R1 **não** listava as consequências de escopo (12 endpoints portadores dos 3 códigos, 6 deles de gestão de ACL; os ITs que mudam de camada) — agora listadas |
| 2.2 | Out of Scope explícito | ✅ **passou** | §3 Out of Scope com 9 exclusões nomeadas + **(R2)** o caminho "repor o L1 nas 6 rotas com código novo ⇒ ADR novo" declarado em Out of Scope |
| 2.3 | Escopo único (não mistura features distintas) | ✅ **passou, com ressalva declarada** | A unidade é **uma onda** (onda 0). C-02 **não é feature de produto**; ressalva honesta mantida: sob leitura estrita, C-02 poderia ser um ciclo próprio. **(R3) O escopo voltou ao congelado**: os dois itens de segurança (D-13/D-14) que a R2 havia absorvido foram **retirados** desta proposta e vivem em ciclo de bugfix próprio (`.spec/bugs/security-login-hardening/`), declarado em §2/§3/§4 |
| 3.1 | Architecture Impact preenchido em todos os aspectos relevantes | ✅ **passou** | §4 preenche backend, frontend, DB, multi-tenancy, RBAC e eventos |
| 3.2 | Conflitos identificados (nenhuma colisão `impl → impl` / regra DDD violada) | ✅ **passou** | §4: as edições ficam em `security/impl` (dono do catálogo); `security/api` intacto; nenhuma dependência nova entre módulos; `access-control` não passa a depender de `document/impl`. **(R3)** `identity/impl` deixou de ser módulo tocado |
| 3.3 | RBAC avaliado e explícito (mesmo que "sem impacto") | ✅ **passou, com ressalva endereçada (R2)** | §4 "Segurança / RBAC": delta nominal nos 3 códigos; `MANAGE` intacto; `@HasPermission` não é removido/afrouxado; fail-closed preservado. A `REVIEW-SPEC.md` §5.2 apontou que a R1 só afirmava "não removido/afrouxado" e **não** declarava a remoção da barreira L1 nas 6 rotas de gestão de ACL — **agora declarada** (SEC-01) |
| 4.1 | Ao menos um documento alvo identificado | ✅ **passou** | §5 lista 6 documentos |
| 4.2 | Cada documento tem ADDED/MODIFIED/REMOVED definido | ✅ **passou** | §5 com o tipo por linha; nenhum `REMOVED` — declarado: não há seção a remover |
| 5.1 | Success Criteria testáveis (binários) | ✅ **passou, com correções (R2)** | §7 — todos verificáveis por comando, arquivo ou resposta HTTP. **Corrigidos**: o `grep` da constante morta (que exigia "vazio **antes**", impossível) e o `grep` do override (que contava `target/` e javadoc como ocorrências). **Acrescentados**: 503 do estado intermediário, prova por mutação do detector de contexto e ausência de vazamento do valor de configuração. **(R3)** os critérios dos dois itens de segurança **saíram** (viraram o ciclo de bugfix próprio) |
| 5.2 | Ao menos um critério do ponto de vista do usuário | ✅ **passou** | §7 Funcional: 201 ao criar pasta, 201 ao subir documento, 403 em gestão (com a precisão do alcance novo), **503 declarado no estado intermediário**, 403 após rollback |
| 5.3 | Ao menos um critério técnico | ✅ **passou** | §7 Técnico: linha do properties, `grep` da constante morta (**1 linha antes / vazio depois**), `grep` do override (**escopado, 2 linhas**), `grep` de vazamento do estágio, captura da linha de log, build + `-Pintegration` (com `JAVA_HOME` 21), cobertura |
| **Bloqueador A** | Problem Statement não é "implementar X" | ✅ **não bloqueia** | §1 descreve a **situação** (membro sem escrita na configuração padrão) e o custo; a solução fica em §2 |
| **Bloqueador B** | Scope não inclui tudo que o Architecture Impact lista como afetado | ✅ **não bloqueia** | §4 lista `bootstrap` + `security/impl`; §3 In Scope cobre ambos (a linha de config, a linha de log e a remoção da constante) + os 6 documentos do delta em §5 |
| **Bloqueador C** | Success Criteria subjetivos ou não verificáveis | ✅ **não bloqueia** | §7 usa status HTTP, `grep`, captura de log e comandos Maven; nenhum critério de "qualidade percebida" |

**Veredito do gate `proposal-gate` (R2)**: **13/13 critérios avaliados; 13 passaram** (§1: 2/2 ·
§2: 3/3 · §3: 3/3 · §4: 2/2 · §5: 3/3) — **três** deles com ressalva declarada/endereçada (2.1 e 3.3,
apontados pela `REVIEW-SPEC.md` §5.2, mais 2.3 mantida como ressalva de escopo) — e **3/3 bloqueadores
avaliados como inativos**. Nenhuma falha declarada. **Onde divirjo do revisor**: ele marca **2.1** e
**3.3** como "passou **com ressalva**"; nesta redação eu marco os dois como "passou **com ressalva
endereçada**" — as duas lacunas que ele apontou (consequências de escopo não listadas; remoção da
barreira L1 nos 6 endpoints de gestão não declarada) estão **corrigidas no texto** (§2, §3, §4), e não
apenas admitidas. O que **não** faço é dizer que o veredito dele estava errado: estava certo para a R1.
**Este documento é declaração; o enforcement é do processo** (a skill do gate não é um gate de runtime
— `.agents/rules/gate-contract.md` §1: o único primitivo de deny é `gate.js`).


---

## Metadados de conclusão (archive, 2026-10-26)

| Campo | Valor |
|---|---|
| **Status final** | `Archived` |
| **Abertura** | 2026-10-16 (PROPOSAL/SPEC/PLAN do mesmo dia) |
| **Encerramento** | 2026-10-26 |
| **Duração** | 11 dias corridos (≈ 6 dias úteis de execução) |
| **Commits** | `5088375` (ciclo completo) + commit de archive deste diretório |
| **Arquivos alterados no ciclo** | **80** arquivos, +12015 / −188 |
| **Produção alterada** | **3** arquivos — `application.properties` (1 linha), `PermissionCatalog.java` (8+ / 4−), `backend/pom.xml` (enforcer JDK 21) |
| **Migrations** | **zero** |
| **Frontend** | **zero** mudanças |
| **Testes** | 2929 (1159 unit + 838 IT + 932 frontend), 0 falha / 0 skip |
| **Gates** | G1 ✅ · G2 ✅ · G3 ✅ · H1/H2/H3/H4/H5 ✅ · Fase 4.5 security verify `partial` com **0** falhas bloqueantes · Fase 5 VERIFY `APPROVED` (3/3 dimensões) |
| **Desvios declarados** | `L1StageAOverrideIT` top-level em vez de `@Nested` (fallback SPEC §9.5); 11ª refusal (L1 anchor) no `AclSecuritySweepIT` |
| **Delta aplicado no archive** | §14.1 (`backend-coding-standards.md`, ADDED) e §14.6 (`JIRA_BOARD.md:237`, MODIFIED). §14.2 **superado** por BE-17 (AGENTS.md já declara Failsafe-no-install e 105/106 ITs — aplicar o texto do delta regrediria o documento). §14.3/14.4/14.5 já aplicados em 2026-10-22. |
| **Dívidas abertas** | `TD-SEC-D13-L2` (P2), `TD-SEC-RATE-MEMBER-IT` (P2) em `.spec/tech-debts/l1-stage-b-default-security/`; `TD-01/02/03` em `.spec/tech-debts/integration-test-skip-switch/` |
| **Rollback** | `ATLAS_ACL_L1_STAGE=A` no ambiente + restart (**sem** deploy de código). Não é hot-swap e não existe rollback por tenant |
