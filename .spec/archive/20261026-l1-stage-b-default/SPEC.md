# Architecture & Software Specification — `l1-stage-b-default`

> **Feature ID**: `l1-stage-b-default`
> **Bucket**: `.spec/backend/l1-stage-b-default/`
> **Onda**: 0 do roadmap `.doc/roadmap-produto.md` (C-01) + itens de engenharia de C-02
> **Data**: 2026-10-16
> **Fonte da verdade da decisão**: `.spec/prd/prd-habilitacao-acl-l1/ADRs/ADR-001-default-stage-b-por-configuracao/ADR.md` (**congelado**)
> **Entradas**: `PROPOSAL.md` (este bucket) · PRD `.spec/prd/prd-habilitacao-acl-l1/PRD.md` (§16 aprovado 2026-10-16) · `RESEARCH.md` (mesmo PRD)
>
> **Regra de autoridade**: esta SPEC **prescreve** o que o `ADR-001` decidiu. Ela **não** redecide.
> Todo item abaixo rastreia para **(P)** um `RF-xx` do PRD **ou** **(A)** um item da *interface
> congelada* do `ADR-001` (§2/§3/§4). Onde esta SPEC divergir do ADR, **o ADR vence** e a divergência
> é defeito desta SPEC — as divergências **reais e conhecidas** estão declaradas em §12, com resolução
> prescrita, e **não** escondidas.
>
> **Nada aqui foi implementado.** Nenhuma asserção de teste é declarada "verde": o §9 é o **plano de
> prova** (TDD-first), com o que deve passar a existir e como se verifica.
>
> **Revisão R2 (2026-10-16) — resposta às revisões independentes.** Esta é a segunda redação da SPEC,
> feita para responder a `REVIEW-SPEC.md` (**REPROVADO** — 🔴2/🟡6/🟢3) e a `REVIEW-SECURITY.md`
> (**APROVADO COM RESSALVAS** — 0🔴/4🟡/1🟢). Cada achado dos dois relatórios tem **uma linha de
> resposta** em **§17** (achado × o que mudou × onde); as afirmações que a revisão derrubou por
> evidência foram **removidas**, não mantidas com ressalva.
>
> **Revisão R3 (2026-10-16) — escopo devolvido ao congelado.** A R2 havia absorvido **dois desvios de
> segurança** do inventário do `.agents/rules/security-standard.md` (D-13, **fechado na origem para as 6 rejeições** pelo ciclo `security-login-hardening`; remanescentes (a)/(b) abertos — ver §5 do standard; D-14, mensagem interna na cadeia de login — parcial)
> na falha de login; D-14, mensagem interna vazando na cadeia de login) como itens de engenharia desta
> onda. Eles **saíram** desta SPEC: são **defeitos de segurança** e corrigi-los exige mudar Java de
> produção **além** do efeito do default, o que **excede** a interface congelada do `ADR-001` —
> mantê-los aqui, e depois corrigi-los, seria cometer na correção exatamente a classe de defeito que a
> revisão reprovou em `SEC-01` (alcance não declarado). Os dois vivem agora no **ciclo de bugfix
> próprio** `.spec/bugs/security-login-hardening/` (`.agents/rules/workflow-rules.md` §4), aguardando o
> portão humano B1→B2 — ciclo verificado em `.spec/bugs/security-login-hardening/VERIFY.md`; D-13 fechado na origem para as 6 rejeições, remanescentes (a)/(b) abertos; D-14 parcial. O escopo desta SPEC volta a ser o que o `ADR-001` congelou: a virada continua
> sendo default por configuração, três códigos sensíveis, fail-closed preservado, rollback por env +
> restart, nenhum endpoint novo — mais os **cinco** itens de engenharia `FU-ROADMAP-04..08` (§10), que
> são documentação/esteira e **não** alteram comportamento observável do produto.

---

## 1. Architecture Decision Records (ADRs)

### ADR-001 (governante, congelado) — *Stage B do L1 como default de produto (configuração, não código)*

- **Decisão**: o default de produto de `atlas.acl.l1.stage` passa de `A` para `B` por **uma linha de
  configuração** (`application.properties:26` → `${ATLAS_ACL_L1_STAGE:B}`), preservando
  `ATLAS_ACL_L1_STAGE` como **rollback operacional**; nenhum Java de produção muda de comportamento
  além do efeito desse default, mais duas adições **neutras em comportamento**: a linha de log de boot
  (§2-d do ADR) e a remoção da constante morta `STAGE_B_MEMBER_WRITE` (§4 do ADR).
- **Contexto**: hoje o membro ativo não cria pasta nem sobe documento (403) na configuração padrão; a
  capacidade **já existe** no catálogo e **já tem IT** provando o caminho sob override — a virada não
  constrói capacidade nova.
- **Trade-offs (fonte: `RESEARCH.md`)**: **ganha** — o produto passa a valer o que o catálogo já
  implementa; rollback é operação de ambiente, não release; diff de produção = 1 linha de
  configuração + 2 edições neutras. **perde** — a exposição cresce de uma vez, para todos os tenants,
  sem gradualismo; a observabilidade do estágio vivo era fraca (lacuna O-2, fechada no mínimo por §2-d);
  reverter **depois** é mudança de produto quebradeira, não rollback.
- **Alternativas descartadas**: **B** (toggle por ambiente/tenant) — complemento, não substituto;
  adiada para `C-19`. **C** (manter `A` e remover os códigos) — contradiz o resultado de produto.
  **D** (política em dado) — onda 6 puxada para a onda 0.
- **Status**: `in-progress` · **depende-de**: — (PRD §16 aprovado 2026-10-16 + `RESEARCH.md`) ·
  **Este ADR não é reaberto por esta SPEC.**

### ADRs derivadas nesta SPEC

**Nenhuma.** Esta SPEC **não** cria ADR: não há decisão arquitetural nova a tomar. As três escolhas que
poderiam parecer novas já estão dentro do `ADR-001` e são apenas **prescritas** aqui com
caminho e contrato:

| Escolha | Onde o ADR já decidiu | Por que não é ADR nova |
|---|---|---|
| Manter o fallback inline em `:A` | ADR §2-a ("permanece `:A`") | Alterá-lo seria mudar Java além do efeito do default — o ADR já fixa o resultado |
| Logar o **valor resolvido** e não o campo bruto | ADR §2-d ("valor resolvido: `A` ou `B`" + "o valor logado não pode divergir do valor efetivo") | É a consequência direta do contrato de observabilidade congelado; `OP-1` (§12) declara o atrito com o código atual |
| Emitir a linha na **construção** do `PermissionCatalog` | ADR §2-a + §2-d ("emitida **pelo componente que resolve** o estágio", "uma vez no boot") | Fixa o *site*; não é decisão de arquitetura |

---

## 2. Domain Context, Tenant Strategy & Provisioning

- **Bounded Context**: **`security`** (`security/impl` — o catálogo L1 é o objeto alterado) com uma
  linha em **`bootstrap`** (configuração). `access-control` (L2) e `document` participam **apenas como
  consumidores não alterados** — a fonte do teste é `bootstrap/src/test/.../it/**`. Nenhum módulo novo,
  nenhuma dependência nova entre módulos (`api → impl` continua proibido e ninguém o introduz).
- **Nenhum segundo bounded context (R3 — escopo devolvido ao congelado)**: os **dois** módulos tocados
  seguem sendo `bootstrap` (uma linha de configuração) e `security/impl` (o catálogo). `identity/impl`
  **não** é tocado. Os dois desvios de segurança do inventário do `security-standard.md` que a R2 havia
  absorvido (D-13, log de segurança na falha de login; D-14, mensagem interna na cadeia de login)
  **saíram** desta SPEC: são defeitos de segurança, exigem mudança de Java de produção **além** do
  efeito do default e vivem em ciclo de bugfix próprio (`.spec/bugs/security-login-hardening/`). O
  `ADR-001` fica **intacto**.
- **System Type**: backend modular monolith (Maven reactor), dormente — a mudança é de **configuração**
  + **2 edições neutras em uma classe de catálogo**.
- **Tenant Provisioning**: **não se aplica e não é afetado.** A virada **não** cria, provisiona,
  suspende ou desprovisiona tenant; não cria raiz, não cria `node_grant`, não toca onboarding. O
  provisionamento de raiz e de área pessoal (ADR-024 / ADR-022 rev.3) permanece exatamente como está —
  a virada apenas permite que o membro **use** o que já é provisionado.
- **Tenant Lifecycle**: **não se aplica.** Nenhuma transição de estado de tenant é alterada.
- **Alcance da mudança (declarado para não prometer demais)**: o estágio é resolvido **uma vez por
  contexto** (construtor do bean *singleton*), portanto a virada é **por processo** — não há
  granularidade por tenant, e a única forma de reverter **um** tenant seria `C-19` (fora desta onda).

---

## 3. Identity & Access Management (IAM)

- **IdP / Protocolo**: **não alterados**. O projeto usa a abstração `AuthenticationProvider` (implementação
  local) + JWT RS256 com claim `company_id`; essa SPEC **não** toca autenticação, token, claim, filtro
  ou provider. (O template genérico do `sdd-compiler` menciona "MUST integrate with Keycloak/Auth0";
  isso **não** é regra deste projeto — a regra é `.agents/rules/backend-coding-standards.md` +
  `AGENTS.md`. Declarado como divergência de template, não seguido.)
- **MFA / Sessão / Revogação**: **não se aplicam** a esta mudança (nenhum caminho de sessão é tocado).
- **Autorização em duas camadas (o ponto desta SPEC)**:
  - **L1** — papel → código, matriz hardcoded no `PermissionCatalog`; verificada por
    `PermissionInterceptor` via `PermissionEvaluator` (`PermissionCatalog.java:60-82`,
    `PermissionEvaluator.java:18-24`, `PermissionInterceptor.java:54-64`).
  - **L2** — ACL de nó (`NodePermissionResolver`), decidida **por nó**; `ROOT_BASELINE` é `EVERYONE`
    WRITE **node-local**, sem propagação ao conteúdo (ADR-024). **Intacto.**
- **`@HasPermission`**: **definido e preservado.** Nenhuma anotação é removida, afrouxada, adicionada
  ou contornada; o *sweep* "todo `/internal/**` carrega `@HasPermission` ou está em allowlist"
  permanece como gate (`L1EnforcementIT.java:157-174`).
- **RBAC Matrix (impacto nominal — o delta exato desta onda)**:

| Papel | Código | Estágio `A` (antes) | Estágio `B` (default **novo**) | Escopado ao tenant? |
|---|---|---|---|---|
| `COMPANY_MEMBER` | `FOLDER_WRITE` | ❌ negado | ✅ concedido | Sim (o L2 decide o nó) |
| `COMPANY_MEMBER` | `FOLDER_MOVE` | ❌ negado | ✅ concedido | Sim |
| `COMPANY_MEMBER` | `DOCUMENT_WRITE` | ❌ negado | ✅ concedido | Sim |
| `COMPANY_MEMBER` | **`MANAGE` — não é código do catálogo**: é o **nível 4 do L2** | não alcançável (em `A` o membro não cria nó; e o **L1 barrava as 6 rotas de gestão de grants** porque guarda de ACL é `FOLDER_WRITE`/`DOCUMENT_WRITE`) | ⚠️ **alcançável onde o L2 já concede `MANAGE`** — ver o parágrafo abaixo: as **6 rotas de gestão de grants** deixam de ter a barreira L1 e passam a depender **só** do L2 `MANAGE`. O nível 4 do nó que o criador cria continua sendo **posse de L2** (pré-existente, node-local, não propagável) | — |
| `COMPANY_MEMBER` | `*_READ` (6 códigos) | ✅ | ✅ (inalterado) | Sim |
| `COMPANY_MEMBER` | deletes, publish, version-restore, `GROUP_*`, `USER_*`, `COMPANY_WRITE`, `TYPE_*` | ❌ | ❌ (**inalterado, admin-only**) | — |
| `COMPANY_ADMIN` / `PLATFORM_ADMIN` / `PLATFORM_SUPPORT` | todos os 27 | inalterado | inalterado | por papel (não é escopado por estágio) |

> **Alcance declarado (R2 — achado SEC-01 da `REVIEW-SECURITY.md`).** Os três códigos concedidos
> são de **escrita de conteúdo** (`POST /internal/folders`; `PUT /internal/folders/{id}` — rename;
> `POST /internal/folders/{id}/move`; `POST /internal/documents`; `PUT /internal/documents/{id}`;
> `POST /internal/documents/{documentId}/versions`) e, **além disso**, são **os mesmos códigos que
> guardam as 6 rotas de gestão de grants** — `PUT /internal/folders/{id}/permissions`
> (`NodePermissionController.java:66`), `PUT /internal/folders/{id}/permissions/inheritance`
> (`:84`), `DELETE /internal/folders/{id}/permissions/{grantId}` (`:100`) e as três simétricas de
> documento (`DocumentPermissionController.java:66,84,100`). Nessas 6, a barreira **L1 desaparece**
> com a virada e a defesa em profundidade cai de 2 gates para 1: permanece **`AclManageGuard`
> (L2 `MANAGE`)**, invocado por `PermissionApplicationServiceImpl.java:155` (`replaceAll`) e `:231`
> (`deleteGrant`) e por `NodeGrantServiceImpl.java:98,142` (herança/leitura de grant).
> **A SPEC anterior negava isso em prosa ("nunca de gestão"); a prosa foi corrigida e o alcance está
> declarado aqui, no §13 e em `SR-07`.**
>
> **Por que é considerado aceitável** (registro explícito, não silêncio):
> 1. **não é escalação acima do L2** — a decisão continua sendo `MANAGE` no nó, que o membro só tem
>    onde já o tinha (posse do nó que ele mesmo criou — `FolderServiceImpl.java:211` →
>    `autoGrantCreator` (`:934-943`) → `NodeGrantServiceImpl.ensureCreatorManage` (`:208-232`,
>    `level = MANAGE` — ou concessão de admin). Nenhum **código do catálogo** concede `MANAGE`; o nível 4 só é **gravável** por quem já o detém no nó (posse ou concessão de admin); não existe código
>    `MANAGE` no catálogo (`PermissionCatalog.java:84-135`);
> 2. **é a semântica correta do nível** — `MANAGE(4)` é, por definição do domínio, "gerir permissões"
>    (`PermissionLevel.java:11-14`);
> 3. **os vetos continuam server-side nos dois estágios** — não-dono em área pessoal ⇒ **404**
>    anti-oracle (`AclManageGuard.java:71-73`); dono tentando compartilhar ⇒ **403**
>    (`GlobalExceptionHandler.java:167-170`); herança em área pessoal ⇒ **422** (`:175-179`);
> 4. **o ADR-024 não é violado** — a virada não transforma escrita em `MANAGE` nem propaga baseline.
> **Condição de aceitação (vira requisito de prova, não promessa)**: o alcance só é aceito **com**
> cobertura — membro **com** `MANAGE` de posse usando uma rota de grant ⇒ **200**, e membro **sem**
> `MANAGE` ⇒ **404/403** anti-oracle. Os casos estão prescritos em **§9.5 item 3** e provados pelo IT
> novo `L1StageBRollbackIT` (`T3-02`), com a exigência registrada em `SR-07`.
> **Se o dono julgar inaceitável**, a única correção compatível é dar às 6 rotas um código **que não
> ande com o estágio** (novo código no catálogo + troca de `@HasPermission` nas 6 rotas, ou seja,
> mudança de Java **além** do efeito do default) — isso exige **ADR novo** e **não** é prescrito
> nesta SPEC: seria decidir escopo novo por conta própria.
>
> O `MANAGE` que o **criador** recebe no nó que ele mesmo criou é comportamento de L2 **pré-existente**
> (posse, node-local, não propagável) — **não** é concedido por esta virada e **não** se estende a
> outros nós.

---

## 4. Security & Secrets

> **Régua aplicada (R2)**: `.agents/rules/security-standard.md` — **fonte da verdade de segurança do
> projeto** (717 linhas; criado nesta rodada). Esta seção foi escrita **contra** ele, e não contra a
> intuição: os itens abaixo são os do **checklist zero-tolerance de 14 itens** (§4 do standard) e das
> regras por superfície (§3.1) que esta mudança toca.
>
> | Item do checklist (`.agents/rules/security-standard.md` §4) | Toca esta onda? | Como |
> |---|---|---|
> | **1** — Autorização server-side por endpoint | ✅ **direto** | é o objeto da mudança: L1 papel→código (§3.1.3 do standard, "duas camadas — não se substituem"). Nenhum `@HasPermission` é removido, afrouxado ou contornado |
> | **2** — Isolamento multi-tenant + 404 anti-oracle | ✅ **declarado + provado** | nenhuma rota passa a aceitar recurso de outro tenant (`SR-22`); o 404 anti-oracle é preservado (`AclManageGuard.java:71-73`; `AclGateImpl.java:89-90`) e reafirmado nos casos novos de §9.5 |
> | **3** — Validação de entrada server-side | ⚠️ **superfície movida** | onde o L1 barrava, a requisição passa a chegar ao `@Valid` ⇒ **400** (é o que quebra a matriz do `L1EnforcementIT` — `RED-01`). Continua validando; muda **quem** chega lá |
> | **6** — Ciclo de vida do token | 👁️ **só leitura** | a correção de `OP-2` (§12.2) **depende** de um fato deste item: o `company_id` **é** emitido (`JwtProvider.java:95`). Token, emissão, validação e revogação **não** são tocados |
> | **10** — Segredos fora de código, log, URL e resposta | ✅ **direto** | a única saída nova é uma linha de log com **nome de propriedade + enum `A|B`**; a resposta de 503 deste estado carrega `code`/`reason` fechados, sem detalhe interno (§4.2) |
> | **11** — Controle de volume: rate limiting e quota | ⚠️ **novo chamador** | `POST /internal/folders` com `parentId=null` passa a ser alcançável pelo membro; o guard (`FolderServiceImpl.java:186-189` → `RootFolderCreationGuard`) roda **depois** da autorização e **antes** do insert. **Limite declarado**: o IT existente exercita o guard com fixture **admin** — o caminho do membro **não** é coberto nesta onda (§12.4) |
> | **12** — Dependências auditadas | ✅ **negativo verificável** | nenhuma dependência nova (nem no reactor, nem no frontend) |
> | **13** — Actuator/Swagger restritos em produção | ✅ **negativo verificável** | nenhuma superfície operacional nova (`SR-11`); `management.endpoints.web.exposure.include` segue `health` |
> | Itens **4, 5, 7, 8, 9, 14** | ❌ **não tocados** | consultas, senhas/hash, transporte TLS, headers, frontend e mobile não participam desta mudança |
> | §5 **D-13** / §5 **D-14** (desvios conhecidos) | ❌ **fora desta onda — ciclo próprio** | os dois são **defeitos de segurança** e **não** entram nesta SPEC: ambos alteram comportamento observável (log novo; resposta visível ao cliente) e exigem mudar Java de produção **além** do efeito do default, o que excede a interface congelada do `ADR-001`. Vivem em `.spec/bugs/security-login-hardening/` (`workflow-rules.md` §4) |

- **Segredos**: **nenhum segredo é introduzido, movido ou logado.** A única linha de log nova contém
  **apenas** o nome da propriedade (`atlas.acl.l1.stage`) e um valor de enum (`A`/`B`) — nada de
  token, e-mail, id de tenant, id de usuário, SQL ou stack trace (ADR §2-d, "sem segredo no log";
  `security-standard.md` item 10 e §3.1.16). A asserção é positiva e nomeada: `T2-01` alínea (e).
- **Fail-closed preservado (invariante de segurança desta onda)**: código de permissão **desconhecido**
  continua ⇒ **403** em `A` **e** em `B`; `PermissionInterceptor.java:55-60` (`log.error` + deny) e
  `isKnownCode` (`PermissionCatalog.java:56-58`) ficam **intactos**. Valor de estágio **inválido**
  continua caindo no lado **restritivo** (`A`) — o caminho de falha permanece no lado da negação.
- **Anti-oracle / PII**: `AclSecuritySweepIT` é gate e **não** tem expectativa alterada. Precisão de
  rótulo (achado `SUG-01` da `REVIEW-SPEC.md`): ele **não** é "todo 403 de ACL" — ele exige que cada
  recusa do conjunto `{400,401,403,404,409,422,503}` (`AclSecuritySweepIT.java:97-100`) projete corpo
  fechado. É um **sweep anti-PII/anti-oracle**, e nesta onda **7 das suas recusas trocam de camada (4 de `folders.*`, 3 de `documents.*`)**
  (de L1 para L2) sem que o veredito mude — o javadoc `:186-190` passa a declarar a camada real de
  cada estágio (`T3-11`).
- **Estado intermediário (tenant sem raiz / raiz sem baseline)**: falha **fechada** e a SPEC agora
  **declara o status resultante**, que não é 403/404 como a primeira redação sugeria (achado `SEC-04`):
  raiz ausente ⇒ `FolderServiceImpl.java:181` → `loadRoot` (`:635-637`) ⇒
  `RootRepairRequiredException(ROOT_MISSING)` ⇒ **503** `{code: ROOT_REPAIR_REQUIRED, reason:
  ROOT_MISSING, status: 503}` (`RootRepairRequiredException.java:68-69`;
  `GlobalExceptionHandler.java:202-220`); raiz presente **sem** grant/baseline ⇒ `AclGateImpl.java:89-90`
  ⇒ **404** anti-oracle; enforcement indisponível ⇒ `AclGateImpl.java:146-151` ⇒ **503**. Nenhum
  caminho escreve nada. O **delta** é que o membro passa a **ver** o 503 (hoje quem vê é o admin, e o
  membro é barrado antes pelo L1): contrato declarado em `SR-25` e provado em `§9.5` (caso novo).
- **Superfície nova de observabilidade**: **proibida** por esta decisão. Não se cria endpoint REST,
  `@Component` de actuator, indicador de saúde novo, nem se amplia
  `management.endpoints.web.exposure.include` (segue `health`, `application.properties:28`);
  `aclReadiness` (que deriva de `atlas.acl.enforcement.enabled`) **não** é tocado. O valor do estágio
  **não** ecoa em resposta, header ou corpo (§16.2 item 10, achado `SEC-05`).
- **Desvios de segurança conhecidos — declarados e fora desta onda**: o inventário do
  `security-standard.md` (§5) registra **D-13** (log de segurança na falha de login — 🟢 fechado na origem para as 6 rejeições pelo ciclo `security-login-hardening`; remanescentes (a)/(b) abertos) e **D-14** (parcial)
  (mensagem interna vazando na cadeia de login, 🟠). Nenhum dos dois é item desta SPEC: ambos
  **alteram comportamento observável** — log novo e resposta visível ao cliente — e exigem mudar Java de
  produção **além** do efeito do default, que é precisamente o que a interface congelada do `ADR-001`
  não cobre. Eles têm **ciclo de bugfix próprio** (`.spec/bugs/security-login-hardening/`,
  `workflow-rules.md` §4), com a régua do próprio standard (§3.1.16 evento de segurança; §3.1.11
  resposta genérica ao cliente, anti-oracle). O `ADR-001` **não** é reaberto nem ratificado: esta SPEC
  volta ao escopo congelado.
- **KMS / rotação de chave / Backup & DR / RTO-RPO**: **não se aplicam** — esta mudança não cria,
  versiona, rotaciona ou armazena chave, nem altera backup, recuperação ou objetivo de serviço. Não há
  o que declarar: declarar aqui seria inventar escopo.

---

## 5. Data Model & Concurrency

- **ERD**: **não se aplica** — esta mudança **não** cria, altera ou remove entidade, coluna, índice,
  constraint, enum ou enumeração de banco. O modelo existente que a prova **lê** (não escreve) é:

```mermaid
erDiagram
    company ||--o{ company_user : "membership"
    company_user }o--o{ role : "company_user_role"
    company ||--o{ folders : "tenant scoped"
    folders ||--o{ folders : "parent_id (materialized path)"
    company ||--o{ node_grant : "company_id NOT NULL"
    node_grant }o--|| folders : "resource_type='FOLDER', resource_id = ROOT"
    %% ROOT_BASELINE: subject_everyone=TRUE, level=2 (WRITE), grant_origin='ROOT_BASELINE'
    %% node-local: avaliado só quando node.id == chain.targetId(); NUNCA propaga
    %% a linha acima é LIDA nos dois contextos de L1StageBRollbackIT para descartar L2 como causa
    %% (garantia NEGATIVA). O detector de contexto NÃO é esta leitura: é a asserção positiva do
    %% estágio resolvido por contexto + o par de expectativas opostas (ver OP-3, §12.3)
```

- **Migrations (Flyway)**: **nenhuma.** Nenhum arquivo `V{YYYYMMDD}{NNN}__*.sql` é criado ou alterado
  nesta onda; nenhum backfill; nenhum `node_grant`. Consequência: o gate de schema
  (`SchemaAlignmentTest`, `.agents/rules/db-migration-flyway.md`) **não** é afetado — não há coluna
  nova para alinhar. **Declarado explicitamente para não haver omissão silenciosa.**
  **Precisão de rótulo contra o assert (R2)**: o critério 2.3 do `asserts/spec-gate.md` **não** tem
  cláusula "se aplicável" — logo esta SPEC **não** marca o critério como "✅ N/A": ela declara
  **⚠️ não satisfeito pela letra do assert, satisfeito pela substância** (não há migration porque não
  há schema). A divergência de tratamento está em §15.
- **Concurrency & Consistency**: **não se aplica** a dado novo (não há dado novo). O único estado é o
  **estágio resolvido, imutável após a construção do bean**: resolvido **uma vez por contexto**, no
  construtor (`PermissionCatalog.java:30-33`). Consequência de concorrência: **nenhuma** leitura
  concorrente pode observar dois estágios no mesmo processo; a mudança de estágio exige **novo start**
  (nunca hot-swap). O reset de fixtures nos ITs usa `DatabaseCleaner.reset()` (não `deleteAll`),
  conforme `.agents/rules/backend-integration-tests.md`.

| Entidade | Operação | Estratégia | Racional |
|---|---|---|---|
| *(nenhuma)* | *(nenhuma)* | — | Não há escrita de domínio nesta onda |

---

## 6. Event Model, Integrations & Messaging Isolation

**N/A — declarado com a razão, e sem invenção de ciclo de evento.**

- **Event Registry**: **vazio.** Esta mudança **não** publica nem consome evento de domínio. A única
  saída nova é uma **linha de log** — observabilidade de boot, sem produtor de domínio, sem payload de
  negócio, sem chave de idempotência, sem consumidor. Criar um "evento `StageResolved`" com
  outbox/broker/consumer seria **inventar ciclo de evento onde não há** — explicitamente rejeitado.
- **Delivery Guarantee / Outbox**: **N/A** — não há evento a entregar.
- **Messaging Isolation**: **N/A** — nenhum tópico, fila ou canal é criado, lido ou alterado;
  RabbitMQ não é tocado. Nenhuma possibilidade de vazamento cross-tenant por mensagem é introduzida
  (não há mensagem).
- **Integrações**: nenhuma integração externa é adicionada (sem S3/Azure/GCP, Solr, Redis, Quartz,
  HTTP de saída). A superfície de rede do produto fica **inalterada**.

---

## 7. Invariants & Property-Based Testing (PBT)

### 7.1 Entity Invariants

> **Tipo por linha (R2, `ATT-03` + `SUG-`* do `REVIEW-SPEC.md` §5.1)**: o assert 3.1 pede "invariantes
> de **entidade**". `INV-01`..`INV-04` são de entidade/unidade (estágio resolvido, catálogo). `INV-05`..
> `INV-07` **não são** de entidade — são de **composição/observabilidade/compatibilidade**; ficam
> nesta tabela com o **tipo declarado** em vez de disfarçados. Divergência registrada em §15.

| # | Tipo | Entidade / unidade | Propriedade (invariante) | Descrição | Origem |
|---|---|---|---|---|---|
| **INV-01** | entidade | estágio resolvido do L1 | **Para *qualquer* valor de entrada do estágio — incluindo `null`, string vazia, espaço, minúsculas e string arbitrária fora de `A`/`B` — o estágio *resolvido* (o que decide o catálogo) é `A` ou `B`, e nada mais** | A resolução é total: o domínio do resultado é `{A, B}`. Entrada não reconhecida ⇒ `A` (lado restritivo) | (A) ADR §2-a + fato F3 |
| **INV-02** | entidade | catálogo L1 | **Para *qualquer* código fora dos 27, a resposta é 403 — nos dois estágios** | fail-closed preservado; `isKnownCode=false` ⇒ negar | (P) RF-04 + (A) ADR §2-c |
| **INV-03** | entidade | catálogo L1 | **O conjunto de códigos sensíveis ao estágio é *exatamente* `{FOLDER_WRITE, FOLDER_MOVE, DOCUMENT_WRITE}`** | `codesFor(MEMBER)` em `B` **menos** `codesFor(MEMBER)` em `A` = exatamente esses três; para os outros 24 códigos, o conjunto de papéis é **idêntico** em `A` e `B` | (A) ADR §2-b + F4 |
| **INV-04** | entidade | catálogo L1 | **`grantsRole(c, "COMPANY_MEMBER")` é `false` para todo código de gestão — em *qualquer* estágio** | Os códigos de gestão (`FOLDER_DELETE`, `DOCUMENT_DELETE`, `DOCUMENT_PUBLISH`, `DOCUMENT_VERSION_RESTORE`, `GROUP_WRITE`/`DELETE`/`BLOCK`/`MANAGE_MEMBERS`, `USER_WRITE`/`BLOCK`/`BLOCK_GLOBAL`/`CREATE_GLOBAL`/`INVITE`, `COMPANY_WRITE`/`SUSPEND`, `TYPE_WRITE`/`BLOCK`/`DELETE`) nunca chegam ao membro, em `A` nem em `B`. **Precisão**: `MANAGE` **não** é um código do catálogo — é o **nível 4 do L2**; o nível 4 que o criador obtém no nó que ele mesmo criou é posse de L2 (node-local, não propagável), **não** um grant de papel. **E o L1 deixa de barrar as 6 rotas de gestão de grants** — o que este invariante afirma é o **catálogo**, não a superfície alcançável (declarado no §3) | (P) RF-03 + (A) ADR §2-b, §5.1 |
| **INV-05** | composição | L1 × L2 | **A virada do default não altera o resultado do L2 para nenhum nó** | O arranjo de L2 é **idêntico** nos dois contextos (mesma linha de `node_grant` do baseline) e o **delta L1 é o único delta observável**. **Corrigido em R2**: a leitura "igual" do baseline é **necessária mas não suficiente** — ela é uma asserção **negativa** que passa inclusive com contexto compartilhado. O **detector** do conflito contexto-único é a asserção **positiva** do estágio resolvido por contexto mais o par de expectativas **opostas** (`OP-3`, §12.3) | (A) ADR §2-b, §3.5 |
| **INV-06** | observabilidade | log de boot | **O valor declarado na linha de log é o estágio *resolvido*, idêntico ao que decide o catálogo** | A linha não pode divergir do valor efetivo (ADR §2-d) — derivação de fonte única. A asserção é sobre o **campo** `stage=` (regex `stage=(A\|B)\b`), nunca sobre a mensagem inteira (`"ACL"` contém `C`) | (A) ADR §2-d + `OP-1` (§12) |
| **INV-07** | compatibilidade | rollback | **O artefato é o mesmo nos dois modos**: nada no classpath/jar muda entre `A` e `B`; o que muda é o ambiente | "Sem deploy de código" é literal; a mudança vale no **próximo start** | (P) RF-07 + (A) ADR §2-e |

### 7.2 Workflow & State Invariants

- **Resolução única**: o estágio é resolvido **uma vez**, na construção do contexto; **nunca** há
  reavaliação a quente. Um processo **não** pode observar dois estágios.
- **Rollback total**: `ATLAS_ACL_L1_STAGE=A` + **restart** ⇒ comportamento anterior em **todos** os
  tenants, com o mesmo artefato. **Não existe** rollback seletivo por tenant (declarado, não
  implicado).
- **Veto de área pessoal**: em `A` **e** em `B`, escrita por **não-dono** em nó de área pessoal
  continua recusada (404 anti-oracle), e o dono continua sem poder tornar a área compartilhável.
- **Estado intermediário (tenant sem raiz / raiz sem baseline) — declarado em R2**: a composição
  **falha fechada** e o status é **nomeado**, não genérico: raiz ausente ⇒ **503**
  `{code: ROOT_REPAIR_REQUIRED, reason: ROOT_MISSING}` (a checagem de raiz acontece **antes** do L2,
  `FolderServiceImpl.java:181` × `:182-183`); raiz presente sem grant ⇒ **404** anti-oracle
  (`AclGateImpl.java:89-90`); enforcement indisponível ⇒ **503** (`AclGateImpl.java:146-151`). Nenhum
  caminho escreve. **Delta de contrato sob `B`**: o membro passa a **ver** esse 503 onde hoje vê 403
  (hoje o L1 barra antes; quem vê o 503 é o admin). Provado pelo caso novo de §9.5 (`SR-25`).
- **Constantes que não mudam com o rollback** (afirmadas nos **dois** contextos do `L1StageBRollbackIT`):
  **operação de gestão** (endpoint cujo código é de gestão, ex. `FOLDER_DELETE`) ⇒ 403; código
  desconhecido ⇒ 403; veto de área pessoal ⇒ ativo. Sem essas três, "voltar para `A`" poderia estar
  "voltando" coisa demais.

### 7.3 Generator Constraints (Testing Data)

| Campo | Tipo | Range / Regex / Constraint | Objetivo PBT |
|---|---|---|---|
| `stage` (entrada do construtor / propriedade) | `String` \| `null` | geradores: `null`; `""`; `" "`; `"a"`; `"b"`; `"A"`; `"B"`; `" B "`; `" a "`; `"C"`; `"\tB\n"`; string arbitrária não vazia | **INV-01** — o resolvido cai sempre em `{A, B}`; só `B` (após `trim().toUpperCase()`) liga o estágio B |
| `code` | `String` | 27 códigos válidos (**fonte**: `PermissionCatalogTest.ALL_CODES`, `:11-20`) + conjunto gerado de strings fora da lista (`"NOPE"`, `""`, `null`, minúsculas do nome de um código válido, código válido com sufixo) | **INV-02** — todo código fora dos 27 ⇒ negado nos dois estágios |
| `role` | `String` | `{PLATFORM_ADMIN, PLATFORM_SUPPORT, COMPANY_ADMIN, COMPANY_MEMBER}` + `null` | **INV-04** — o membro nunca recebe código de gestão |
| `stage × code` | par | produto cruzado dos dois geradores acima | **INV-03** — o delta `A×B` dos papéis por código é exatamente os 3 códigos |

**Nota de honestidade sobre o "PBT"**: o projeto **não** tem harness de PBT (sem `jqwik`/`quicktheories`
no reactor). As propriedades acima são implementadas como **testes parametrizados exaustivos sobre
geradores explícitos** (`@ParameterizedTest` + `@MethodSource`, padrão já usado em
`L1EnforcementIT.java:111-128` e no laço de estágios `GlobalBlockPermissionTest.java:66-77`). A
propriedade é a mesma; o nome do mecanismo é declarado com precisão para não alegar ferramenta que não
existe.

---

## 8. Functional Requirements & Core Journeys

### 8.1 Journey principal (ponto de vista do `COMPANY_MEMBER`, configuração padrão)

```mermaid
journey
    title Membro comum guarda um documento na configuração padrão (sem override)
    section Autenticação
      Login e seleção do tenant: 5: Member
    section Raiz colaborativa
      Abrir drive na raiz do tenant: 5: Member
      Criar pasta na raiz (POST /internal/folders): 5: Member
    section Conteúdo
      Entrar na pasta criada: 5: Member
      Subir documento (POST /internal/documents multipart): 5: Member
    section Gestão (deve falhar)
      Tentar operação de gestão (MANAGE): 1: Member
```

### 8.2 Requisitos (rastreáveis: origem + prova)

> **Origem**: **(P)** = `RF-xx` do PRD aprovado · **(A)** = item da interface congelada do `ADR-001`.
> **Prova**: artefato de teste com caminho. Nenhum requisito sem os dois.

| ID | Requisito | Origem | Prova (arquivo · classe/método) |
|---|---|---|---|
| **SR-01** | O **default de produto** de `atlas.acl.l1.stage` é **`B`**, congelado como `atlas.acl.l1.stage=${ATLAS_ACL_L1_STAGE:B}` em `application.properties:26` | (A) §2-a | `backend/bootstrap/src/main/resources/application.properties:26` (inspeção) · `RootMemberFolderCreationIT` (**sem** `@TestPropertySource`) · `L1StageBRollbackIT` `@Nested DefaultStage` |
| **SR-02** | O parâmetro é `atlas.acl.l1.stage`, a env é `ATLAS_ACL_L1_STAGE`, valores aceitos `A` e `B` **case-insensitive** (após `trim().toUpperCase()`) | (A) §2-a | `backend/security/impl/src/test/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalogStageResolutionTest.java` (novo) — casos `"a"`, `"b"`, `" B "` |
| **SR-03** | Valor **inválido / `null` / desconhecido** resolve para **`A`** (lado restritivo); comportamento **mantido, não alterado** | (A) §2-a (F3) | `PermissionCatalogStageResolutionTest` (novo) — `null`, `""`, `"C"`, string arbitrária ⇒ catálogo idêntico ao de `A` |
| **SR-04** | O **fallback inline** `@Value("${atlas.acl.l1.stage:A}")` (`PermissionCatalog.java:30`) **permanece `:A`** | (A) §2-a | inspeção de `PermissionCatalog.java:30` no diff; proibido alterar |
| **SR-05** | O estágio controla **exatamente três** códigos: `FOLDER_WRITE`, `FOLDER_MOVE`, `DOCUMENT_WRITE` | (A) §2-b (F4) | `PermissionCatalogTest` (estendido) — ver **INV-03** |
| **SR-06** | **Nenhum outro** dos 27 códigos depende do estágio (conjunto de papéis idêntico em `A` e `B`) | (A) §2-b (F1) | `PermissionCatalogTest` (estendido) — ver **INV-03** |
| **SR-07** | `COMPANY_MEMBER` **não** recebe, **por papel/estágio no L1**, nenhum código de gestão — `MANAGE` **não é código do catálogo**; e o **nível `MANAGE` do L2** não é concedido pela virada: permanece exclusivo da **posse** do nó que o próprio membro criar (node-local, não propagável, pré-existente). **Alcance declarado (`SEC-01`)**: as **6 rotas de gestão de grants** da ACL deixam de ter a barreira L1 (elas são guardadas por `FOLDER_WRITE`/`DOCUMENT_WRITE`) e passam a depender **só** do L2 `MANAGE` (`AclManageGuard`); o membro as alcança **onde já tem MANAGE**. Regra que passa a valer: **nenhuma rota de gestão de grants é alcançável sem `MANAGE` no nó** | (P) RF-03 · (A) §2-b, §5.1 | `RootEveryoneLockoutIT` · `AclMemberRootPersonalSecMatrixIT` · `PermissionCatalogTest` (**INV-04**) · **nova prova do alcance**: `L1StageBRollbackIT` `@Nested DefaultStage` — membro **com** MANAGE de posse usa `PUT /internal/folders/{novo}/permissions` ⇒ **200**, e membro **sem** MANAGE ⇒ **404/403** anti-oracle |
| **SR-08** | Código de permissão **desconhecido** ⇒ **403** em `A` **e** em `B` (fail-closed preservado; `isKnownCode`/`PermissionEvaluator` intactos) | (P) RF-04 · (A) §2-c | `L1EnforcementIT.whenUnknownCode_then403` (`:148-155`) + probe `/l1-probe/unknown-code` (`:42-51`) · `L1StageBRollbackIT` (asserção nos **dois** contextos) |
| **SR-09** | O **sweep** "todo `/internal/**` carrega `@HasPermission` ou está em allowlist" permanece **sem alteração de expectativa**; e a **matriz** `matrix25` (`L1EnforcementIT.java:78-107`, **27** casos) continua sendo o gate "papel sem o código ⇒ 403" para **todos** os 27 códigos, agora **invariante ao estágio** — as **3** linhas dos códigos que a virada concede ao membro (`:95,:96,:99`) passam a usar `guest`, mantendo a asserção (403 + `$.status`), porque `member` **deixou** de ser um papel sem esses códigos (`RED-01`; escolha e justificativa em §9.7) | (A) §2-c, §3.3 | `L1EnforcementIT.whenInternalEndpointWithoutHasPermission_thenFail` (`:157-174`) + `whenAllowlistedPublic_thenIgnored` (`:176-187`) · matriz: `L1EnforcementIT.java:78-107` (após `T3-07`) — **sem** remover caso e **sem** trocar assertiva |
| **SR-10** | **Uma** linha de log **estruturado**, nível `INFO`, **uma vez no boot** do contexto, declarando o **estágio resolvido** (`A`/`B`) **e** o nome da propriedade (`atlas.acl.l1.stage`), emitida **pelo `PermissionCatalog`**, **sem segredo** | (A) §2-d | `PermissionCatalogStageLogTest.java` (novo) — `@ExtendWith(OutputCaptureExtension.class)` |
| **SR-11** | **Proibido** endpoint REST / `@Component` de actuator / indicador de saúde novo / ampliar `management.endpoints.web.exposure.include`; `aclReadiness` não é tocado | (A) §2-d | inspeção do diff + `AclRolloutReadinessIT` (intocado — "verde" é **critério do gate §16.2**, não fato medido nesta rodada) |
| **SR-12** | **Rollback** = `ATLAS_ACL_L1_STAGE=A` no ambiente do deploy **+ restart**; **sem deploy de código**; **não** hot-swap; **não** por tenant | (P) RF-07 · (A) §2-e | `L1StageBRollbackIT` (novo) — dois contextos, **arquivo `node_grant` idêntico** |
| **SR-13** | Com o default, `COMPANY_MEMBER` ativo **cria pasta na raiz** ⇒ **201** | (P) RF-01 | `RootMemberFolderCreationIT.whenMemberCreatesInRoot_then201AndCreatorManage` (**sem** o override); `L1StageBRollbackIT` `@Nested DefaultStage` |
| **SR-14** | Com o default, `COMPANY_MEMBER` ativo **sobe documento** em pasta onde o L2 lhe concede escrita ⇒ **201** | (P) RF-02 | `L1StageBRollbackIT` `@Nested DefaultStage` (pasta criada na raiz → `POST /internal/documents` multipart) — **única prova do caminho de membro**, ver precisão abaixo |
| **SR-15** | `L1EnforcementIT:239-248` deixa de esperar 403 para `FOLDER_WRITE` e passa a provar que o L1 **não** nega sob o default — com **asserção positiva** (o corpo **não** é o literal de deny do L1 e o status é o **400** derivado de §9.7/§12.2 (não 403)) e, no caso **negativo** complementar com `@TestPropertySource(properties = "atlas.acl.l1.stage=A")` (só em `@Nested`/método), o **403** do L1 | (P) RF-05 · (A) §3.1, §3.2 | `L1EnforcementIT` — ver §9.3 `T3-03` e `T3-04` (contrato exato das asserções) |
| **SR-16** | Novo `L1StageBRollbackIT` conforme o desenho do RESEARCH: estende `AbstractIT`, mesmo fixture de membro, `@Nested DefaultStage` (201 + `MANAGE` **de posse** do criador no nó criado) e `@Nested StageAOverride` (**403**), com a linha do baseline L2 conferida **idêntica**; e, nos **dois** contextos: **operação de gestão** (endpoint com código de gestão, ex. `FOLDER_DELETE`) ⇒ 403; código desconhecido ⇒ 403; veto de área pessoal ⇒ ativo | (P) RF-07 · (A) §3.5 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/L1StageBRollbackIT.java` (novo) |
| **SR-17** | **Regra de override de teste**: depois da virada, **nenhum** teste força `atlas.acl.l1.stage=B` para provar o default — override só é admitido forçando `A`. IT que mantiver `B` tem justificativa **declarada**. Conjunto fechado de overrides `A` admitidos: `L1StageBRollbackIT @Nested StageAOverride`, `L1EnforcementIT` (caso negativo), `DeniedResponseProjectionIT`, `AclHttpContractIT` | (A) §3.6 | verificação mecânica, **escopada e com resultado exato** (R2 — era falso por construção): `grep -rn "atlas.acl.l1.stage=B" backend --include='*.java'` ⇒ **antes**: 3 linhas (`RootMemberFolderCreationIT.java:29` + `AclMemberRootPersonalSecMatrixIT.java:41,44`); **depois**: **exatamente 2 linhas**, ambas em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclMemberRootPersonalSecMatrixIT.java` (`:41` javadoc declarado, `:44` anotação) — a terceira (`RootMemberFolderCreationIT.java:29`) é removida por `T3-01`; `grep -rn "atlas.acl.l1.stage=A" backend --include='*.java'` ⇒ **4 classes** admitidas por padrão (`L1StageBRollbackIT @Nested StageAOverride`, `L1EnforcementIT` caso negativo, `DeniedResponseProjectionIT`, `AclHttpContractIT`); **5** se a opção (a) de `T3-10` for escolhida para `NodePermissionIT` (pin de classe). A escolha e a contagem resultante são fixadas no VERIFY e o `grep` recalculado |
| **SR-18** | `RootMemberFolderCreationIT` **perde** o `@TestPropertySource(properties = "atlas.acl.l1.stage=B")` para se tornar prova do **default** | (P) RF-01 · (A) §3.6 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/RootMemberFolderCreationIT.java:29` — linha removida |
| **SR-19** | **Intocados** (nenhuma expectativa muda): `RootFolderQuotaRateLimitIT` (não força estágio) e o par ortogonal `atlas.acl.enforcement.enabled` / `aclReadiness`. **Exceção declarada (R2)**: o **javadoc** `:19-23` do `RootFolderQuotaRateLimitIT` afirma "(default `A`)" — cláusula que fica **falsa** após a virada; o texto passa a declarar o default `B` e a razão real do fixture admin (o guard é **subject-agnostic**). Nenhuma asserção é tocada | (A) §3.7 | inspeção do diff; `RootFolderQuotaRateLimitIT` e `AclRolloutReadinessIT` — asserções intocadas; "verdes" é critério do gate §16.2, **não** medido nesta rodada |
| **SR-20** | O **delta do catálogo** é provado nos três códigos: efetivo de escrita do membro = `∅` em `A` e **exatamente** `{FOLDER_WRITE, FOLDER_MOVE, DOCUMENT_WRITE}` em `B` | (A) §3.9 | `PermissionCatalogTest` (**INV-03**) + `L1StageBRollbackIT` (comportamento observável 403 × 201) |
| **SR-21** | A constante morta `STAGE_B_MEMBER_WRITE` (`PermissionCatalog.java:24-25`) é **removida**, com **cláusula de contenção**: se qualquer referência for encontrada, a remoção é **abortada** e a decisão reverte para "registrar como débito", com o desvio declarado em SPEC/VERIFY. **Cláusula de contenção NÃO acionada** (medido em R2 pelo `grep` independente do revisor — `REVIEW-SECURITY.md` §4.2): a **única** ocorrência em código é a própria declaração (`PermissionCatalog.java:24`); nenhum teste a referencia, e `grep -n "stageB"` mostra que ela não participa da construção do catálogo (só `:84,118,119,122`) | (A) §4 | critério **corrigido** (era falso por construção): `grep -rn "STAGE_B_MEMBER_WRITE" backend/*/*/src` ⇒ **exatamente 1 linha antes** (`backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalog.java:24`, a declaração) e **vazio depois**; e nenhuma outra ocorrência em `backend/**/*.java`; `mvn compile` limpo |
| **SR-22** | **Isolamento por tenant inalterado**: nenhuma rota passa a aceitar recurso de outro tenant | (P) RF-08 | `TenantScopedRouteSweepIT` · `TenantIsolationACLIT` (ver §11) |
| **SR-23** | Escrita em nó de **área pessoal** por não-dono continua recusada (404 anti-oracle), nos **dois** estágios | (P) RF-06 · (A) §3.5 | `PersonalFolderVetoIT` · `AclMemberRootPersonalIT` |
| **SR-24** | **Nenhum** grant novo, `node_grant`, schema, migração, enum, código de permissão ou tela | (A) §5.1 | inspeção do diff: `git diff --name-only` sem `**/dbupdate/**`, sem `.sql`, sem `web/`; `SchemaAlignmentTest` intocado (não executado nesta rodada — é critério do gate §16.2) |
| **SR-25** | **Estado intermediário declarado (R2 — `SEC-04`)**: com o membro ativo alcançando a rota sob o default, tenant **sem raiz** responde **503** `{code: ROOT_REPAIR_REQUIRED, reason: ROOT_MISSING, status: 503}` (não 403/404), **sem** escrever nada; raiz presente **sem** grant ⇒ **404** anti-oracle. O status é **contrato**, não acidente: decorre da ordem `loadRoot` → `requireFolder` (`FolderServiceImpl.java:181` × `:182-183`) e do fail-closed preservado | (A) §2-c (fail-closed) + `SEC-04` | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/L1StageBRollbackIT.java` (**novo**) — `@Nested RootMissingSubState.whenMemberWritesInTenantWithoutRoot_then503AndZeroWrite` (asserções em §9.5) |

**Contagem**: 25 requisitos (24 + `SR-25`, aberto em R2 para dar consequência técnica ao `SEC-04`).
**Todos** com origem (P ou A) e prova nomeada. **Nenhum** requisito sem os dois — ver a matriz de
rastreabilidade em §16.

---

## 9. Prova exigida ao SDD — TDD-first (teste listado **antes** da implementação)

> **Ordem obrigatória**: para cada par, o artefato de **teste** é escrito/alterado **primeiro**
> (vermelho), e **depois** a implementação mínima que o torna verde. Nenhuma task de produção precede
> o seu teste. Caminhos conforme a convenção do projeto: IT em
> `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/**` (base `AbstractIT`), unit em
> `backend/security/impl/src/test/java/br/com/fusionlf/ecm/security/impl/permission/**`.

### 9.1 Bloco T1 — Configuração e catálogo (base de tudo)

| Ordem | Tipo | Artefato | Requisito | O que deve afirmar |
|---|---|---|---|---|
| **T1-01** | `test` | `backend/security/impl/src/test/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalogStageResolutionTest.java` (**novo**) | SR-02, SR-03 (**INV-01**) | Para cada entrada do gerador (`null`, `""`, `" "`, `"a"`, `"b"`, `"A"`, `"B"`, `" B "`, `"C"`, `"\tB\n"`, arbitrária): o estágio **resolvido** ∈ `{A, B}`; somente `B` normalizado produz o catálogo de `B`; todo o resto produz o catálogo **idêntico ao de `A`** |
| **T1-02** | `test` | `.../permission/PermissionCatalogTest.java` (**estendido**) | SR-05, SR-06, SR-20 (**INV-03**) | `codesFor("COMPANY_MEMBER")` em `B` \ `codesFor("COMPANY_MEMBER")` em `A` == **exatamente** `{FOLDER_WRITE, FOLDER_MOVE, DOCUMENT_WRITE}`; e para **cada** um dos outros 24 códigos, `grantsRole(código, "COMPANY_MEMBER")` é igual em `A` e `B` |
| **T1-03** | `test` | `.../permission/PermissionCatalogTest.java` (**estendido**) | SR-07 (**INV-04**) | `grantsRole(c, "COMPANY_MEMBER") == false` para todo `c` de gestão, **em `A` e em `B`** |
| **T1-04** | `impl` | `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalog.java:24-25` | SR-21 | Remover `STAGE_B_MEMBER_WRITE` (cláusula de contenção do ADR §4 — **não acionada**: única ocorrência em código é a declaração) |
| **T1-05** | `impl` | `backend/bootstrap/src/main/resources/application.properties:26` | SR-01 | `atlas.acl.l1.stage=${ATLAS_ACL_L1_STAGE:B}` |

### 9.2 Bloco T2 — Observabilidade (contrato exato)

| Ordem | Tipo | Artefato | Requisito | O que deve afirmar |
|---|---|---|---|---|
| **T2-01** | `test` | `backend/security/impl/src/test/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalogStageLogTest.java` (**novo**) | SR-10 (**INV-06**) | Com `@ExtendWith(OutputCaptureExtension.class)`: (a) **uma** linha `INFO` é emitida na construção; (b) ela declara o **nome da propriedade** `atlas.acl.l1.stage`; (c) o **campo de estágio** afirma o **valor resolvido** — `stage=B` para entradas `"B"`, `"b"`, `" B "`; `stage=A` para `"A"`, `null`, `""`, `" "`, `"C"`, `"\tB\n"` (aqui a asserção é sobre o **campo** `stage=…`, com regex `stage=(A|B)\b` — **não** sobre a mensagem inteira, porque o literal `"ACL"` contém um `C` e um `contains("C")` seria um teste falso); (d) é **proibido** o padrão `stage=C` (ou qualquer valor fora de `A|B` no campo) para qualquer entrada do gerador; (e) nenhum segredo na linha (sem e-mail, id de usuário/tenant, SQL ou stack trace) |
| **T2-02** | `impl` | `PermissionCatalog.java:30-33` (construtor) | SR-10 | Emitir a linha, **derivando o valor resolvido do mesmo predicado que decide o catálogo** — ver §9.4 (contrato de implementação) |

### 9.3 Bloco T3 — Comportamento HTTP (o coração da prova)

| Ordem | Tipo | Artefato | Requisito | O que deve afirmar |
|---|---|---|---|---|
| **T3-01** | `test` | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/RootMemberFolderCreationIT.java:29` | SR-18, SR-13 | **Remover** o `@TestPropertySource`; o teste existente (`:44-69`, 201 + `MANAGE` do criador na pasta) passa a rodar sob o **default** e vira prova de **RF-01** |
| **T3-02** | `test` | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/L1StageBRollbackIT.java` (**novo**) | SR-16, SR-12, SR-13, SR-14, SR-08, SR-23, SR-07 (**INV-05**) | Ver §9.5 (desenho prescrito) |
| **T3-03** | `test` | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/L1EnforcementIT.java:239-248` (`whenMemberFolderWriteStageA_then403`) | SR-15 (**TR-05a**) | Reescrita: o L1 **não** nega `FOLDER_WRITE` para membro sob o default. Asserções **não triviais e positivas** prescritas (R2 — `SEC-03`): (a) o **status é fixado ao valor derivado em §9.7/§12.2 — `400`** (validação `@Valid` do corpo `{}` no `FolderSaveDTO`), **com a proibição explícita de pinar `403`**; se a primeira execução divergir, o VERIFY fixa o observado **e declara a proveniência** (não se pina tautologia do comportamento antigo nem um `5xx`/`404` acidental); (b) é **proibido** `isNotForbidden()` sozinho; (c) **prova positiva** de que a resposta **não** é o deny do L1: o corpo **não** contém o literal `{"message":"Forbidden: authentication required","status":403}` (`PermissionInterceptor.java:95`); (d) o **`ListAppender`** (logback) da linha `log.warn` (`PermissionInterceptor.java:92`) é evidência **complementar**, **nunca** a prova principal (ausência de log é detector **negativo**: não distingue "aprovou" de "não foi alcançado"); o precedente de uso real do appender é `AclSecuritySweepIT.java:86-89` (bind/attach) e `:109-112` (detach/stop) — **não** `:7-9,40-42` (imports e prosa de javadoc, citação corrigida em R2); (e) o `@DisplayName` declara o status fixado **e** a proveniência ("resposta da camada de aplicação, não do L1") |
| **T3-04** | `test` | `L1EnforcementIT.java` (**novo método**) | SR-15 (**TR-05b**) | Caso negativo complementar na **mesma classe**, com `@TestPropertySource(properties = "atlas.acl.l1.stage=A")` em `@Nested` (padrão do projeto — precedente `AclPerformanceIT.java:251-253`), afirmando **403** para a mesma requisição de membro, no formato dos 403 do L1 (`{"status":403}`). **Proibição explícita (R2 — `SEC-03`)**: `@TestPropertySource` **de classe** é **vetado** nesta classe — se a anotação for posta no nível da classe, **todo** o `L1EnforcementIT` roda em `A`, o caso de `T3-03` volta a receber 403 do L1 e o `@DisplayName` vira mentira **com a suíte verde**; o probe de código desconhecido (`:148-155`) continuaria passando (é independente do estágio) e mataria o sinal de alarme. O override vive no `@Nested`/método, e a classe **não** ganha anotação de estágio |
| **T3-05** | `test` | `L1EnforcementIT.java:139-146` (`@DisplayName` de `whenMemberReads_thenNot403`) | SR-15 | Corrigir o rótulo: ele afirma "in stage A", mas **a classe não tem override** — após a virada seu contexto é o **default (B)**. A **asserção permanece** (`READ` é concedido nos dois estágios; o resultado esperado continua o 404 do serviço). Só o texto passa a dizer a verdade do contexto |
| **T3-06** | `test` | `AclMemberRootPersonalSecMatrixIT.java:44` | SR-17 | **Mantém** `@TestPropertySource(properties = "atlas.acl.l1.stage=B")`, com justificativa declarada (ver nota abaixo). Nenhuma outra linha de `backend/**` pode forçar `B` |

**Nota `T3-06` (justificativa exigida pelo ADR §3.6, declarada aqui):**
`AclMemberRootPersonalSecMatrixIT` mantém o override `stage=B` porque o **sujeito** dela não é o
default e sim a **matriz de segurança da raiz/área pessoal** (o javadoc `:41-42` diz que o estágio é
aberto "para que um `COMPANY_MEMBER` real alcance o endpoint"); pinar o estágio explicitamente é o que
a torna reprodutível **independentemente** do default. Após a virada o override é **redundante**
(equivalente ao default) — é mantido por clareza de contexto, não para provar o default.
`RootMemberFolderCreationIT` **não** tem essa justificativa (o sujeito dela **é** o caminho do membro
na raiz), e por isso **perde** o override (`SR-18`).

### 9.3.1 Bloco T3-B — superfície de regressão corrigida (R2: RED-01, RED-02, SEC-02)

> **Origem**: a primeira redação afirmava "nenhuma alteração de expectativa" para uma superfície que
> **muda**. Os seis artefatos abaixo são a superfície real, nomeada com caminho e caso. Nenhum deles
> **afrouxa** asserção: três trocam a **premissa** (papel sem o código), dois fixam o **estágio
> correto** para o sujeito que eles próprios nomeiam, e um corrige **prosa que ficou falsa**.

| Ordem | Tipo | Artefato | Requisito | O que deve afirmar / por quê |
|---|---|---|---|---|
| **T3-07** | `test` | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/L1EnforcementIT.java:95,96,99` (método `matrix25`, **27** casos em `:78-107`) | SR-09 (**RED-01**) | As três linhas que hoje usam `member` **como "papel que NÃO tem o código"** passam a usar **`guest`** — porque sob `B` o membro **tem** os três códigos e a linha deixaria de ser 403: `:95` → `new Case("FOLDER_WRITE", "POST", "/internal/folders", guest)`; `:96` → `new Case("FOLDER_MOVE", "POST", "/internal/folders/" + id + "/move", guest)`; `:99` → `new Case("DOCUMENT_WRITE", "PUT", "/internal/documents/" + id, guest)`. A **asserção não muda** (`status().isForbidden()` + `jsonPath("$.status").value(403)`) e a matriz passa a ser **invariante ao estágio** para os 27 códigos. Justificativa completa em §9.7. **Precisão registrada**: o nome do método é legado (`matrix25`) e a matriz tem **27** casos (`L1EnforcementIT.java:78-107`) — não é renomeado aqui para não inflar o diff de um gate alheio ao estágio; o número fica declarado |
| **T3-08** | `test` | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/DeniedResponseProjectionIT.java` | SR-17, SR-09 (**RED-02a**) | Ganha `@TestPropertySource(properties = "atlas.acl.l1.stage=A")` **no nível da classe** (aqui o nível de classe é **correto e desejado**: o sujeito do caso `whenL1Denies_then403ProjectsNothingSensitive` (`:92-104`) **é** o 403 do L1; todos os outros casos da classe usam `admin()` e são insensíveis ao estágio). Sem isso, o membro sem `READ` no `FIXTURE_FOLDER` faz o `AclManageGuard` responder **404** anti-oracle (`:71-73`) e o `isForbidden()` de `:99` falha. **Proibido** trocar por `is4xxClientError()`: isso apagaria a prova da projeção do 403 do L1 (`SEC-19`) |
| **T3-09** | `test` | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclHttpContractIT.java` | SR-17, SR-09 (**RED-02b**) | Mesmo tratamento do `T3-08`, pelo mesmo motivo: `whenL1Missing_then403` (`:247-253`, `@DisplayName("403: L1 denial")`) perde o 403 sob o default. **Cinco** casos da classe usam `member()` e passam a ser **proveniência L1 declarada** (`:176`, `:251`, `:263`, `:270/:276` e `:303/:307` — o último, 404 em rota de conteúdo, insensível ao estágio, continua válido sob o pin de `A`): `:176` (`whenDocumentRoute_thenSameClassification` — o comentário "403 L1 before any resource resolution" passa a ser verdade sob `A`), `:251`, `:263` (`whenReadWithoutManage_then403` — L2, insensível ao estágio) e `:270/:276` (`whenNoReadOnNode_then404AntiOracle` — L2). Fixar `A` na classe mantém **todas** as asserções exatamente como estão (o caso 404 anti-oracle é insensível ao estágio) |
| **T3-10** | `test` | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/NodePermissionIT.java:185` | SR-17 (**SEC-02**) | Corrigir `whenPutWithoutWriteCode_then403` (`:184-189`): sob o default o membro **tem** `FOLDER_WRITE`, e a recusa **não** vem do L2 como 403 — o `@Primary TestReader` (`:59-110`) devolve cadeia vazia para `FOLDER_A` (sem semear `ROOT_A`), logo `AclManageGuard.requireManage` (`:71-73`) responde **404 anti-oracle** (sem `READ` na cadeia). Duas correções admissíveis, nenhuma afrouxa a asserção: (a) `@TestPropertySource(properties = "atlas.acl.l1.stage=A")` **de classe** (o sujeito do caso **é** a negação do L1), como em `T3-08`/`T3-09`; ou (b) semear `reader.ancestors(COMPANY_A, FOLDER, FOLDER_A, List.of(ROOT_A))` no `@BeforeEach` e declarar a proveniência L2-403. A asserção `status().isForbidden()` de `:189` **permanece** em (a); em (b) o caso passa a provar 403 pelo L2 (`READ` sem `MANAGE`). O rótulo `@DisplayName` é corrigido em ambos. A premissa anterior ("herda `READ` da raiz sem `MANAGE` ⇒ 403") era falsa contra o código — o `TestReader` `@Primary` devolve cadeia vazia neste teste; a correção real é o 404, não o 403 |
| **T3-11** | `test` | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/AclSecuritySweepIT.java:186-190` (javadoc do método `refusals()`) | SR-09 (**SEC-02a**) | O javadoc afirma que "o token de membro não tem MANAGE, então **toda** rota de ACL o recusa **no L2**". Isso é **falso hoje** para as rotas de escrita (a recusa vem do L1) e **passa a ser verdadeiro** depois da virada — 7 recusas trocam de camada: 4 de `folders.*` (`:196` folders.replace, `:206` replace sem chave, `:214` folders.inheritance, `:218` folders.delete) e 3 de `documents.*` (`:200` documents.replace, `:216` documents.inheritance, `:220` documents.delete) e o sweep continua verde porque aceita `{400,401,403,404,409,422,503}` (`:97-100`). O javadoc passa a declarar a camada **por estágio** (L1 em `A`, L2 em `B`), para que a troca nunca mais seja silenciosa. **Nenhuma expectativa do sweep muda** |
| **T3-12** | `test` | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/RootFolderQuotaRateLimitIT.java:19-23` (javadoc) | SR-19 | O javadoc diz que o membro está atrás do estágio **"(default `A`)"** — cláusula que fica **falsa** após a virada. O texto passa a declarar: o guard é **subject-agnostic** e o fixture é admin; sob o default `B` o membro passa a ser um **chamador novo** do mesmo guard (`FolderServiceImpl.java:186-189`). **Nenhuma asserção muda** — o item nasce desta revisão (`R2`), não das duas revisões independentes |

### 9.4 Contrato de implementação da linha de log (`SR-10`) — prescritivo, não genérico

- **Site**: `backend/security/impl/.../permission/PermissionCatalog.java`, no **construtor** (`:30-33`).
  É o único ponto em que o estágio é resolvido; logar aqui é o que garante "emitida pelo componente
  que resolve o estágio" e "uma vez por contexto" (ADR §2-d).
- **Conteúdo obrigatório** (os dois campos são o contrato congelado; o literal abaixo é a escolha desta
  SPEC — mudar o **conteúdo** exige novo ADR; ajustar o literal é permitido desde que os dois campos
  continuem presentes e assertáveis):
  - nível `INFO`;
  - o **nome da propriedade** como texto: `atlas.acl.l1.stage`;
  - o **estágio resolvido**: `A` ou `B` — nunca o valor bruto de entrada.
- **Derivação — fonte única (o ponto que evita mentir no log)**: o valor logado deve sair do **mesmo
  predicado** que decide o catálogo, avaliado **uma vez**. Forma prescrita:

  ```java
  // PermissionCatalog — construtor (contrato desta SPEC)
  // campo obrigatório (padrão do projeto: SLF4J, static final)
  private static final Logger log = LoggerFactory.getLogger(PermissionCatalog.class);

  // 1) normaliza a entrada exatamente como hoje (comportamento mantido — ADR §2-a)
  // 2) materializa o boolean do estágio UMA vez
  // 3) usa o MESMO boolean no catálogo E no log (impossível divergir)
  this.stage = stage == null ? "A" : stage.trim().toUpperCase();
  boolean stageB = "B".equals(this.stage);           // predicado único
  this.grantsByCode = buildCatalog(stageB);          // catálogo decide por ele
  log.info("ACL L1 stage resolved: property={} stage={}",
           "atlas.acl.l1.stage", stageB ? "B" : "A"); // log decide pelo MESMO predicado
  ```

- **Assinaturas preservadas (lista nominal)**: `stage()`, `allCodes()`, `codesFor(String)`,
  `isKnownCode(String)`, `grantsRole(String, String)`, `grantsAny(String, Collection<String>)` — nenhuma
  muda de assinatura nem de retorno; `buildCatalog(boolean)` continua `private static` e puro; para
  **todo** input, o catálogo resultante é **idêntico** ao de hoje (`buildCatalog` já era chamado com
  `"B".equals(this.stage)`). O único acréscimo é o campo `Logger` e a chamada de log.

- **Semântica preservada**: o `@Value("${atlas.acl.l1.stage:A}")` (`:30`) **não** muda (`SR-04`); as
  assinaturas e os retornos dos métodos públicos **não** mudam (lista nominal no bloco anterior).
- **Proibido**: logar dentro de `buildCatalog` (seria por *chain* de chamadas, não por contexto), logar
  em *listener* de evento de ciclo de vida, ou ler a propriedade de novo para logar (duas leituras =
  duas fontes).
- **Limite honesto (a declarar no VERIFY se a captura falhar)**: se a captura de saída não for viável
  no teste, o VERIFY **declara o limite** e a linha é conferida no **boot do harness** (`grep` da
  saída do processo). **Nunca silêncio** (ADR §3.8).

### 9.5 Desenho prescrito do `L1StageBRollbackIT` (novo) — `SR-16`

- **Arquivo**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/L1StageBRollbackIT.java`
- **Base**: `extends AbstractIT` (Testcontainers PostgreSQL 16-alpine, `MockMvc`; **não** `@WebMvcTest`,
  **não** RestAssured — `.agents/rules/backend-integration-tests.md`).
- **Fixture**: `@BeforeEach { seedSecureAclFixture(); grantRootBaseline(); }` — o **mesmo** dos ITs de
  acesso (`RootMemberFolderCreationIT.java:38-42` + `:71-76`:
  `seedSecureAclFixture()` de `AbstractIT:157-159`; `grantRootBaseline()` = `INSERT INTO node_grant
  (company_id, resource_type, resource_id, subject_everyone, level, granted_by, grant_origin) VALUES
  (?, 'FOLDER', ?, TRUE, 2, NULL, 'ROOT_BASELINE')`). Token: `bearerForCompany(FIXTURE_MEMBER_USER,
  FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_MEMBER")` (`AbstractIT:134-136`).
- **Execução C-02 (obrigatória, senão o teste não prova o L1)**:
  1. **Detector de contexto (obrigatório em cada `@Nested`)** — o que de fato distingue `A` de `B`:
     - (i) **asserção positiva do estágio resolvido no contexto corrente**: injetar o catálogo
       (`@Autowired PermissionCatalog catalog;`) e, em `DefaultStage`,
       `assertThat(catalog.stage()).isEqualTo("B")`; em `StageAOverride`,
       `assertThat(catalog.stage()).isEqualTo("A")` (para entrada `"A"`/`"B"` o retorno de `stage()`
       **é** o valor resolvido — `OP-1`, §12.1);
     - (ii) **par de expectativas opostas sobre o efeito de um código sensível**:
       `assertThat(catalog.grantsRole("FOLDER_WRITE", "COMPANY_MEMBER"))` ⇒ **`true`** em `DefaultStage`
       e **`false`** em `StageAOverride`. Os valores esperados são **diferentes** nos dois contextos:
       com contexto compartilhado, **uma das duas falha** nomeando o estágio errado.
     - **Prova por mutação (exigida no VERIFY)**: na cópia local, aplicar a **mesma** propriedade nos
       dois `@Nested` (p.ex. `atlas.acl.l1.stage=A` também em `DefaultStage`) ⇒ a suíte **tem de**
       ficar vermelha na asserção (i) (`expected "B" but was "A"`); restaurar. Detector que passa nas
       duas versões não é detector e deve ser substituído.
  2. **Leitura da linha de baseline de L2 nos dois contextos**: `SELECT resource_type, resource_id,
     subject_everyone, level, grant_origin FROM node_grant WHERE company_id = ? AND resource_type =
     'FOLDER' AND resource_id = ? AND grant_origin = 'ROOT_BASELINE'` — o resultado é capturado em
     **cada** contexto e conferido **igual** ao do outro. **Sem isso, o 403 poderia vir do L2** e o
     teste não provaria nada sobre o L1. **Precisão (R2 — `ATT-03`)**: esta leitura é garantia
     **negativa** (descarta L2 como causa); ela **não** é o detector de contexto — com contexto
     compartilhado ela passa **igual** nos dois `@Nested`. O detector é o item 1.
  3. **Contexto 1 — `@Nested DefaultStage`** (sem override):
     - `POST /internal/folders`, `Content-Type: application/json`,
       corpo `{"name":"...","parentId":null}`, token de membro ⇒ **201**; e o `MANAGE` do criador no
       nó criado existe (`SELECT COUNT(*) FROM node_grant WHERE company_id=? AND resource_type='FOLDER'
       AND resource_id=<novo> AND subject_user_id=? AND level=4` == 1).
     - `POST /internal/documents` (multipart: `title`, `parentFolderId=<pasta criada>`, `file` PDF)
       com o **mesmo** token ⇒ **201** (*cobertura de RF-02/SR-14 — além do mínimo do ADR §3.5*).
     - **Alcance de gestão de grants (`SR-07` / `SEC-01` — prova do que foi aceito)**: com o **mesmo**
       token, sobre a pasta que ele acabou de criar (onde tem `MANAGE` de **posse**),
       `PUT /internal/folders/{novo}/permissions` com payload canônico ⇒ **200** (o alcance novo é
       **usado**, não apenas declarado); e sobre `FIXTURE_FOLDER`, onde o membro **não** tem `READ` nem
       `MANAGE` ⇒ **404** anti-oracle (`AclManageGuard.java:71-73`).
     - **Proveniência da recusa de ACL entre estágios (`SEC-02c`)**: a **mesma** requisição
       `PUT /internal/folders/{FIXTURE_FOLDER}/permissions` com token de membro ⇒ **404** aqui (L2,
       sem `READ`) e **403** no `@Nested StageAOverride` (L1, corpo fechado). É a asserção que impede
       a troca de camada de voltar a ser silenciosa.
     - operação de gestão ⇒ **403**; código desconhecido ⇒ **403**; veto de área pessoal ⇒ **ativo**.
  4. **Contexto 2 — `@Nested StageAOverride`**, com
     `@TestPropertySource(properties = "atlas.acl.l1.stage=A")`:
     - a **mesma** requisição de criação de pasta, com o **mesmo** fixture ⇒ **403** (no formato dos
     403 do L1: corpo `{"status":403}`);
     - a **mesma** subida de documento ⇒ **403**;
     - a **mesma** requisição de ACL do item 3 ⇒ **403** (proveniência L1 — o par 404×403);
     - operação de gestão ⇒ **403**; código desconhecido ⇒ **403**; veto de área pessoal ⇒ **ativo**.
  5. **`@Nested RootMissingSubState` — estado intermediário (`SR-25` / `SEC-04`)**: membro **`ACTIVE`**
     num tenant **sem raiz** (empresa de fixture própria + `company_user` `ACTIVE`, **nenhuma** linha
     `folders` com `code='ROOT'` e **nenhum** `node_grant`), token
     `bearerForCompany(<user>, <company sem raiz>, <membership>, "COMPANY_MEMBER")`:
     - `POST /internal/folders` (`{"name":"x","parentId":null}`) ⇒ **503**, com
       `jsonPath("$.code").value("ROOT_REPAIR_REQUIRED")`,
       `jsonPath("$.reason").value("ROOT_MISSING")` e `jsonPath("$.status").value(503)`
       (`FolderServiceImpl.java:181` → `:635-637`; `RootRepairRequiredException.java:68-69`;
       `GlobalExceptionHandler.java:202-220`);
     - **zero escrita**: `SELECT COUNT(*) FROM folders WHERE company_id = ?` e
       `SELECT COUNT(*) FROM node_grant WHERE company_id = ?`, contados **antes e depois**, inalterados;
     - **contraste declarado**: raiz **presente** e **sem** grant ⇒ **404** anti-oracle
       (`AclGateImpl.java:89-90`) — provado com o fixture padrão de `FIXTURE_FOLDER`.
     - **Por que aqui**: sem este caso, o único status que o membro **não** tinha antes (503) entraria
       em produção **sem prova**, e a asserção de zero escrita é o que separa "falha fechada" de
       "falha barulhenta".
  6. **Encerramento**: o teste declara no javadoc que prova a **equivalência funcional do parâmetro**
     — **não** reconfiguração a quente ("sem deploy de código; vale no próximo start"), e que **não**
     cobre rollback por tenant (lacuna declarada).
- **Mecânica de dois contextos**: `@Nested` + `@TestPropertySource` tem **precedente no repositório**
  (`AclPerformanceIT.java:251-253` — `@Nested` com `@TestPropertySource` de propriedade própria).
  **Se** na execução real o contexto aninhado **não** produzir um contexto Spring distinto, a correção
  prescrita é **promover o caso `A` a classe de topo irmã** (`L1StageAOverrideIT`), e o desvio é
  **declarado no VERIFY**. O que **não** é aceitável: dois `@Nested` que silenciosamente rodam no mesmo
  estágio — o detector do item 1 (asserção positiva do estágio resolvido + par de expectativas
  opostas), a leitura do baseline nos dois contextos e o `@DisplayName` que fixa o estágio de cada um
  existem exatamente para denunciar isso. **Nota (`SEC-03`)**: neste arquivo o
  `@TestPropertySource` vive **só** em `@Nested`/método — anotação de **classe** é proibida (`T3-04`).

### 9.6 Superfície de regressão — o que muda e o que **não** muda (reescrita em R2)

> **Correção material desta rodada**: a primeira redação desta tabela afirmava "**nenhuma alteração de
> expectativa**" para `L1EnforcementIT` e listava como "intocados" dois ITs que **quebram** e um cujo
> rótulo fica **falso**. As duas afirmações eram falsas contra o código (`REVIEW-SPEC.md` 🔴 RED-01 e
> 🔴 RED-02). A tabela abaixo é a superfície **real**, com caminho completo e caso. A coluna "Ação" é o
> que esta SPEC exige; **nenhum destes ITs foi executado nesta rodada** — dizer que passam é **critério
> do gate §16.2**, não fato observado aqui.
>
> Caminhos (todos sob `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/`):
> `security/` para os `security/*`, `accesscontrol/` para os de ACL e `document/` para os de conteúdo.

| IT / classe (caminho) | Papel nesta onda | Ação exigida |
|---|---|---|
| `security/L1EnforcementIT.java` — matriz `matrix25` (**27** casos, `:78-107`), sweep (`:157-187`), probe de código desconhecido (`:148-155`), casos de escopo (`:250-270` aprox.) | gate que prova, por código, "papel sem o código ⇒ 403" — **não** mede o estágio | **Muda, e mudava errado se não mudasse**: 3 linhas da matriz (`:95,:96,:99`) trocam `member` por `guest` (`T3-07`, RED-01). O caso `whenMemberFolderWriteStageA_then403` (`:239-248`) é reescrito com asserção **positiva** + caso negativo em `@Nested` com `A` (`T3-03`/`T3-04`). O `@DisplayName` de `:139-146` deixa de afirmar "in stage A" (`T3-05`). Sweep e probe de código desconhecido: **inalterados** |
| `accesscontrol/DeniedResponseProjectionIT.java` — `whenL1Denies_then403ProjectsNothingSensitive` (`:92-104`) | gate anti-PII/`SEC-19`: projeção fechada do **403 do L1** | **Muda**: `@TestPropertySource(properties = "atlas.acl.l1.stage=A")` na classe (`T3-08`, RED-02a). Sem isso o membro sem `READ` recebe **404** do L2 (`AbstractIT.seedSecureAclFixture()` concede `READ` só no documento `FIXTURE_DRAFT`) e o `isForbidden()` falha. **Proibido** afrouxar para `is4xxClientError()` |
| `accesscontrol/AclHttpContractIT.java` — `whenL1Missing_then403` (`:247-253`), `whenDocumentRoute_thenSameClassification` (`:155-186`), `whenReadWithoutManage_then403` (`:257-265`), `whenNoReadOnNode_then404AntiOracle` (`:268-282`) | contrato HTTP das rotas de ACL (ADR-018), incl. o 403 do L1 | **Muda**: mesmo pin de `A` na classe (`T3-09`, RED-02b); os 5 casos com `member()` passam a ter **proveniência declarada** (L1 no `A`; L2 nos 404/403 de nível). Asserções **inalteradas** |
| `accesscontrol/NodePermissionIT.java` — `whenPutWithoutWriteCode_then403` (`:184-189`) | prova de que "sem o código ⇒ 403" | **Muda**: sob o default o membro tem `FOLDER_WRITE`; a recusa **não** é 403 do L2 (o `@Primary TestReader` devolve cadeia vazia para `FOLDER_A` ⇒ `AclManageGuard` responde 404 anti-oracle). Duas correções admissíveis, nenhuma afrouxa asserção: (a) pin de classe `atlas.acl.l1.stage=A` (sujeito é a negação do L1); (b) semear `ROOT_A` no `TestReader` e declarar 403 pelo L2. Rótulo `@DisplayName` corrigido em ambos (`T3-10`, SEC-02). A premissa anterior ("herda READ ⇒ 403") era falsa contra o código |
| `security/AclSecuritySweepIT.java` — sweep de recusas (`:93-120`) + javadoc `:186-190` | gate anti-PII/anti-oracle de **toda** recusa de ACL (conjunto `{400,401,403,404,409,422,503}`, `:97-100`) | **7 recusas trocam de camada** (4 de `folders.*`, 3 de `documents.*`, L1 → L2) e o sweep **continua verde** com significado diferente; o javadoc passa a declarar a camada **por estágio** (`T3-11`, SEC-02a). **Nenhuma expectativa do sweep muda** |
| `accesscontrol/RootFolderQuotaRateLimitIT.java` — javadoc `:19-23` | quota/rate-limit da criação na raiz (fixture admin) | **Muda (prosa)**: "(default `A`)" fica falso; passa a declarar o default `B` e a razão real do fixture admin — o guard é **subject-agnostic** (`T3-12`). Asserções **intocadas** (`SR-19`). **Limite declarado**: o caminho do **membro** pelo guard **não** ganha IT nesta onda (§12.4) |
| `accesscontrol/RootMemberFolderCreationIT.java` | prova de RF-01 sob o default | **Muda**: perde o override `stage=B` (`SR-18`/`T3-01`) |
| `accesscontrol/AclMemberRootPersonalSecMatrixIT.java` | matriz de segurança raiz/área pessoal | **Intocado**: mantém `stage=B` com justificativa declarada (`T3-06`; javadoc `:41-44`) |
| `TenantScopedRouteSweepIT`, `accesscontrol/TenantIsolationACLIT`, `accesscontrol/NoReadAccessIT`, `accesscontrol/RootEveryoneLockoutIT`, `accesscontrol/AclMemberRootPersonalIT`, `document/PersonalFolderVetoIT` | tenancy, MANAGE e veto | **Intocados** (`SR-22`, `SR-23`) — nenhuma expectativa muda |
| `security/PermissionInterceptorTest`, `security/PermissionCatalogTest`, `security/GlobalBlockPermissionTest`, `security/GlobalCreatePermissionTest` | unitários do catálogo/evaluator | **Intocados**; `PermissionCatalogTest` **estendido** (T1-02/T1-03) |
| `accesscontrol/AclRolloutReadinessIT`, `accesscontrol/AclEnforcementDisabledFailClosedIT` | flag ortogonal `atlas.acl.enforcement.enabled` | **Intocados** (`SR-19`) |

> **Precisão sobre `SR-14` (era uma regressão fraca)**: `document/DocumentControllerIT.java` e
> `document/FolderControllerIT.java` **não** exercitam `COMPANY_MEMBER` (verificado: **zero**
> ocorrências de `COMPANY_MEMBER`/`member(` nos dois arquivos — usam o bearer **admin** padrão de
> `AbstractIT.java:115-119`). Logo eles são regressão do **caminho de escrita admin** (insensível ao
> estágio), **não** do caminho do membro. A prova do membro é, e fica sendo, o `@Nested DefaultStage`
> do `L1StageBRollbackIT`. A primeira redação sugeria mais cobertura do que existia; agora está dito.
>
> **Precisão sobre classes com caminho (SUG-03)**: todas as classes citadas acima têm caminho completo,
> `matrix25` tem **27** casos (o nome é legado) e nenhuma citação usa reticências.

### 9.7 Por que a matriz do `L1EnforcementIT` passa a usar `guest` nas três linhas (`RED-01`)

**Fato que obriga a decidir** (verificado no código, não deduzido): `matrix25`
(`L1EnforcementIT.java:78-107`, **27** casos) usa `member` como "papel que NÃO tem o código" em
`:95` (`FOLDER_WRITE`), `:96` (`FOLDER_MOVE`) e `:99` (`DOCUMENT_WRITE`) — exatamente os três códigos
que a virada concede ao membro (`PermissionCatalog.java:118,119,122`). Sob o default `B` o
`PermissionInterceptor` **aprova**, o `TenantContextInterceptor` **aprova** (o bearer de
`bearer("COMPANY_MEMBER")` **tem** `company_id`: `TestAuthHelper.token(...)` → `JwtProvider.java:95`;
`TenantContextInterceptor.java:47-49`) e a resposta deixa de ser 403 — `:95`/`:96` morrem no `@Valid`
do corpo `{}` ⇒ **400**; `:99` passa a validação e a resposta vem do serviço/L2 (404/403 conforme o
grant). **A falha derruba a matriz inteira** (método único) — o gate que esta onda precisa manter verde
como prova de que os outros 24 códigos são invariantes ao estágio.

**Escolha: (a) trocar `member` por `guest` nas três linhas.** Contra as alternativas que a revisão
ofereceu:

- A linha **significa literalmente** "papel **sem** o código ⇒ 403". `GUEST` não pertence a **nenhum**
  conjunto de papéis do catálogo (`PermissionCatalog.java:84-135`) ⇒ **não tem** os três códigos em
  **nenhum** estágio. Com `guest`, a linha volta a enunciar a verdade e a asserção **não muda**
  (`status().isForbidden()` + `jsonPath("$.status").value(403)`).
- A matriz passa a ser **invariante ao estágio para os 27 códigos** — o que um gate de L1 deve ser.
- **(b) expectativa por estágio** — rejeitada: as três linhas passariam a asserir **400**, isto é, a
  **ausência** de decisão do L1; a matriz deixaria de provar a negação e ficaria acoplada ao estágio
  vigente, o oposto da função dela.
- **(c) mover as três linhas para um `@Nested` com `A`** — rejeitada: preservaria "membro ⇒ 403" sob um
  estágio que **não** é o de produção, e retiraria do default a única varredura que percorre os 27
  códigos sem override, convivendo com o risco que a `SEC-03` descreve (anotação de estágio num arquivo
  cujo sujeito é o default).
- A negação do membro sob `A` **continua provada onde é decidível**: `T3-04` (`@Nested` com `A`) e o
  `@Nested StageAOverride` do `L1StageBRollbackIT`.
- **Nada é afrouxado**: sai a premissa errada ("`member` é papel sem o código" — deixou de ser), entra o
  papel que satisfaz a premissa em qualquer estágio. Nenhum caso é removido, nenhuma asserção vira
  `is4xxClientError()`, nenhum `@Disabled`.

---

## 10. Itens de ENGENHARIA de C-02 (**não são requisitos funcionais**)

> **Decisão do usuário, registrada**: a dívida de governança entra na onda 0 como **item de
> engenharia**, com id próprio e critério de pronto verificável. Estes itens **não** recebem número
> `RF-xx` e **não** entram na contagem de requisitos funcionais de §8 (PRD §7 e §12). **Escopo (R3)**:
> são **cinco** — `FU-ROADMAP-04..08` — e **nenhum** deles altera comportamento observável do produto
> (re-baseline de documentação/esteira, build e toolchain). Os **dois desvios de segurança** do
> `security-standard.md` (D-13/D-14) que a R2 havia absorvido **saíram** desta SPEC: eles **são**
> observáveis e excedem a interface congelada do `ADR-001`, então vivem no ciclo de bugfix próprio
> `.spec/bugs/security-login-hardening/` (`workflow-rules.md` §4) — ciclo verificado em `.spec/bugs/security-login-hardening/VERIFY.md`; D-13 fechado na origem para as 6 rejeições, remanescentes (a)/(b) abertos; D-14 parcial.
> `FU-ROADMAP-04..06` constam do bloco `follow_ups` de
> `workflow-state.json` (dono: orquestrador); **`FU-ROADMAP-07` e `FU-ROADMAP-08` são itens novos
> desta onda** e precisam ser registrados no bloco do dono — esta SPEC **não** escreve em
> `workflow-state.json`.
>
> **Aviso de escrita (R2 — `ATT-06b`, exigido no cabeçalho e não só em §14.8)**: `EN-01` e `EN-04`
> editam `.agents/rules/**` e `harness.config.json`, que estão em **`protectedPaths`**
> (`harness.config.json.protectedPaths`). Toda alteração nesses caminhos **exige o trailer
> `Harness-Gate-Change`** no commit (o CI reverte/falha commit sem ele). Quem executar o §10 isolado é
> avisado **aqui**, não só no rodapé do §14.
>
> **Errata (2026-10-22, review P3 — `C-01`)**: `EN-04` **não altera** `harness.config.json` — a
> premissa original (integração fora da contraprova) era **invertida** e foi medida. O que `EN-04` faz
> agora é **corrigir a prosa** para o medido e registrar o **switch morto** `integration.test.skip`
> como dívida técnica. `EN-01`/`EN-03` editam `.agents/rules/**` e `.doc/**` — o trailer
> `Harness-Gate-Change` é exigido para os paths em `protectedPaths`.
>
> **Precondições de máquina (R2 — `ATT-04`)**: o `commands.suiteFull` selado é `mvn clean install`; com
> `EN-05` (enforcer `[21,22)`) o comando passa a **exigir** `JAVA_HOME` apontando para o JDK 21 — nesta
> máquina `java` no PATH é **25.0.2** (`/home/joao/.sdkman/candidates/java/current`). Registrado no
> critério de §16.2 e no item `EN-05`.

### EN-01 · `FU-ROADMAP-04` — Prosa que promete um runner que não existe

- **O que está errado hoje** (verificado por leitura): `.agents/rules/prd-adr-pipeline.md:27-28` e a
  tabela `:71-73` afirmam que `PRD-01`/`ADR-01`/`ADR-02` rodam **neste repo** via
  `scripts/static-checks.mjs` no `commands.suiteFull`, com nível **🟢 repo**;
  `.agents/rules/workflow-rules.md:323` repete a afirmação; `.agents/rules/harness-config.md:15` diz que
  `commands.suiteFull` é "node tests + static checks" e `:16` que `commands.unit` é "node tests only";
  `harness-config.md:13` afirma que "this repo has no Java/Maven backend and no Vue/Vite frontend".
  **Realidade conferida**: `scripts/` **não existe** (sem `scripts/static-checks.mjs`);
  `harness.config.json:14-15` → `suiteFull` e `unit` são **ambos** `mvn clean install`;
  `.opencode/plugins/__tests__/` **não existe**; **não há `.github/`** (nenhum CI neste repo);
  `harness.config.json` diz `stack.backend = "java+vue backend (declared via Q&A)"` — que **contradiz**
  a linha 13 da regra. O **checker existe** (`.agents/skills/prd-adr-pipeline/checks.mjs`, 19.921 bytes);
  o que não existe é o **runner** e a **ligação** ao comando.
- **Decisão registrada (esta SPEC decide; a decisão é desta onda, não do PRD)**:
  **corrigir a prosa** — e **não** criar o runner nesta onda. Razões, na ordem de peso:
  1. Esta é **a remediação canônica do próprio projeto**: `.agents/rules/gate-contract.md` §3 ("Higiene
     de prosa") exige que toda afirmação de gate cite o mecanismo que a sustenta e que o nível de
     garantia seja explícito; "linha de gate sem citação = gate órfão = defeito". A prosa atual declara
     🟢 para um mecanismo que **não roda** — corrigir o **nível** é a correção do defeito, não o
     contorno dele.
  2. **O custo do caminho oposto é concreto e cai fora do assunto desta onda**: a contraprova é
     **selada** — `.opencode/plugins/lib/seal.mjs:14-28` (`sealCommands`/`verifySeal`) e
     `gate.js:638-651` (`loadPublishedSeal` lê `HARNESS_SEAL_JSON` / `ctx.publishedSeal`;
     **ausente ⇒ `verifySealOrDeny` nega com `sealed-command-mismatch`**, fail-closed). Criar o runner
     "de verdade" exige **alterar `commands.suiteFull`** + **re-publicar o selo** (passo de rollout do
     operador) + `harness.config.json` e `.agents/rules/**` são `protectedPaths` (exigem trailer
     `Harness-Gate-Change`). Isso é concentrar risco em **artefato selado e protegido** por causa de um
     item de documentação, numa onda cujo assunto é **uma linha de configuração**.
  3. O runner **não tem consumidor**: não há CI, e a contraprova que roda de fato neste repo é a suíte
     Java. Criar um runner Node num repo Java reintroduz exatamente o formato copiado de outro repo que
     `harness-config.md:13` nomeia como "the original sin".
- **Correção (escopo exato)**:
  - `.agents/rules/prd-adr-pipeline.md` — `:27-28` e `:71-73`: trocar **🟢 repo** por **🟡 processo**
    para `PRD-01`/`ADR-01`/`ADR-02` **neste repositório**, e acrescentar a frase de estado:
    "o **checker** existe em `.agents/skills/prd-adr-pipeline/checks.mjs`; o **runner**
    `scripts/static-checks.mjs` **não existe** e o `commands.suiteFull` **não** o invoca (não há CI
    neste repo). Execução é manual."
    (o `V4`/`SDD-01..03`/`R-NODENY` da `:74-75` já se declaram "🟠 CI" — passa a "**⚠️ inexistente**
    neste repo, que não tem CI").
  - `.agents/rules/workflow-rules.md:323` — mesma correção do nível, citando o caminho ausente.
  - `.agents/rules/harness-config.md:13,15,16` — alinhar com os **valores reais** de
    `harness.config.json` (`stack.backend = "java+vue backend (declared via Q&A)"`;
    `commands.suiteFull = "mvn clean install"`; `commands.unit = "mvn clean install"`).
  - **`.agents/rules/gate-contract.md` — extensão de escopo (errata 2026-10-22, review P3 `C-02`)**:
    o arquivo de higiene de prosa **mantinha a mesma classe de claim falso** que `EN-01` existe para
    eliminar — e é ele que §3 ("Higiene de prosa") exige. Afirmações a rebaixar para o **medido**
    neste destino (o **texto de contrato do repo do harness** é preservado, marcado como
    **"não aplicado neste destino"**):
    | Linha | Claim | Realidade medida |
    |---|---|---|
    | `:31` (V15) | check `checkV15` em `scripts/static-checks.mjs` "roda em `commands.suiteFull` via `harness.config.json` + CI `harness-integrity.yml`" | `scripts/` **não existe**; `commands.suiteFull` = `mvn clean install` **não** o invoca; `harness-integrity.yml` **não existe** |
    | `:16` (I3) | "🟢 **garantido via CI**" | **não há CI** (`.github/` ausente) **nem remote** (`git remote -v` vazio) → 🟢 apoiado em mecanismo inexistente ⇒ rebaixar |
    | `:22` (I9) | "CI + pre-commit revertam/falham commit sem trailer" · "🟠 coberto por CI **após o passo 0** `git init` + remote + CI" | sem CI, sem pre-commit, sem remote → o "passo 0" nunca ocorreu |
    | `:15` (I2) · `:20` (I7) | "coberto pelo CI" · "rede final = CI" | idem |
    Nível de garantia a declarar explicitamente (gate-contract §1.2): **🟢 runtime · 🟠 parcial/CI-dependente ·
    🟡 processo · 🔴 declarado-aberto**. Aqui: **⚠️ sem mecanismo neste destino** (🟡 processo).
- **Caminho NÃO escolhido, registrado com o preço** (para não reaparecer como surpresa): criar
  `scripts/static-checks.mjs` (runner fino que invoca `runPrdChecks`/`runAdrChecks` de
  `.agents/skills/prd-adr-pipeline/checks.mjs`) e ligá-lo ao `commands.suiteFull` — **preço**:
  re-publicar o selo (`HARNESS_SEAL_JSON`) e editar 2 paths protegidos; **gatilho** para promover:
  quando existir CI (`.github/workflows`) e a esteira exigir os checks de PRD/ADR **verdes por
  comando**, e não por julgamento humano.
- **Como se verifica** (critério de pronto, binário):
  `grep -n "static-checks" .agents/rules/prd-adr-pipeline.md .agents/rules/workflow-rules.md` retorna
  **somente** linhas que declaram o runner **ausente** / nível 🟡; e
  `grep -n "node tests + static checks\|no Java/Maven backend" .agents/rules/harness-config.md` retorna
  **vazio**; e a decisão acima está registrada neste arquivo (a frase "**corrigir a prosa**" com o
  caminho NÃO escolhido).
  **Acrescentado pela errata `C-02`**: em `.agents/rules/gate-contract.md`, nenhuma das linhas
  `:15 :16 :20 :22 :31` pode afirmar `CI` / `pre-commit` / `harness-integrity.yml` /
  `scripts/static-checks.mjs` como mecanismo **ativo neste destino** — cada uma ou declara a
  inexistência (com o nível rebaixado) ou marca explicitamente "**não aplicado neste destino**".
  Grep de aceitação: `grep -n "garantido via CI" .agents/rules/gate-contract.md` ⇒ **vazio**;
  `grep -rn "harness-integrity.yml" .agents/rules/` ⇒ **vazio**.

### EN-02 · `FU-ROADMAP-05` — `AGENTS.md` descreve outro repositório

- **O que está errado hoje** (verificado): `AGENTS.md:36` afirma "**Sem `integration-test` e sem
  `frontend` ainda**". Real conferido: **104** classes `*IT.java` em `backend/**/src/test/`
  (`find backend -name "*IT.java" -path "*/src/test/*" | wc -l` → `104`) e **37** arquivos `.vue` em
  `frontend/src/modules` (`find frontend/src/modules -name '*.vue' | wc -l` → `37`; no `frontend/src`
  inteiro são 49 `.vue`). `AGENTS.md:76` também afirma `*IT.java` "in `integration-test/` (when created)"
  — o módulo `integration-test/` **não existe**; os ITs vivem em `bootstrap/src/test`, que
  `.agents/rules/backend-integration-tests.md:83,87-88` já reconhece como local válido.
- **Correção**: substituir em `AGENTS.md:36` a frase "Sem `integration-test` e sem `frontend` ainda" por
  um re-baseline verdadeiro, com os números e os caminhos reais — ITs de integração em
  `backend/bootstrap/src/test/java/**/*IT.java` (104 classes; **não** existe módulo `integration-test/`)
  e frontend Vue 3 existente em `frontend/` (37 `.vue` em `frontend/src/modules`) — e ajustar `:76`
  para apontar o local **real** (bootstrap) em vez de um módulo inexistente.
- **Como se verifica**: `grep -c "Sem \`integration-test\` e sem \`frontend\` ainda" AGENTS.md` → `0`; e
  o texto novo contém os números conferidos; e
  `find backend -name '*IT.java' -path '*/src/test/*' | wc -l` → `104` e
  `find frontend/src/modules -name '*.vue' | wc -l` → `37` (os números do texto novo batem com o repo).

### EN-03 · `FU-ROADMAP-06` — `.doc/` declara ACL inexistente e enforcement decorativo

- **O que está errado hoje** (verificado por leitura):
  `.doc/especificacao-requisitos-ecm.md:53` → `RF04 | ACL 3 sujeitos … | ❌ | Não existe BC access-control`;
  `:51` → `RF02 … "concedido em código mas não aplicado em runtime (ver §6 gap G-19)"`;
  `:160` → `G-19 | "a string de @HasPermission NÃO é confrontada com as roles … Qualquer usuário
  autenticado acessa qualquer endpoint"`; `:269` repete "hoje decorativo — G-19".
  `.doc/roadmap-mvp-beta.md:67` → `@HasPermission` decorativo — G-19 (🔴); `:86-88` (bloco de decisões)
  repetem o mesmo pressuposto. `.doc/arquitetura-backend.md:119` declara `@HasPermission` **decorativo**
  com a mesma alegação.
  **Realidade**: o BC `access-control` **existe** (`access-control/{api,impl,dbupdate,web}`), o
  enforcement é **real** (`PermissionInterceptor.java:54-64` nega por código desconhecido e por papel
  sem o código; `PermissionEvaluator`), e há ITs provando (`L1EnforcementIT`, `TenantIsolationACLIT`,
  `AclSecuritySweepIT`, `NoReadAccessIT`, `RootEveryoneLockoutIT`, entre outros).
- **Correção**: re-baselinar as linhas acima declarando o estado real — `access-control` existe;
  `@HasPermission` é **enforçado** (L1 por `PermissionEvaluator`/`PermissionInterceptor`), com a prova
  nomeada; `G-19` passa de "gap aberto" a "**fechado**" com a data e o artefato de prova. No
  `.doc/arquitetura-backend.md`, `:119` deixa de afirmar o contrário do código.
- **Como se verifica**: `grep -n "Não existe BC.access-control\|decorativo" .doc/especificacao-requisitos-ecm.md .doc/roadmap-mvp-beta.md .doc/arquitetura-backend.md` retorna **vazio** para as
  ocorrências de `:51,:53,:67,:86-88,:119,:160` (ou retorna apenas linhas **datadas** que explicitam
  "histórico: estado até <data>"), e o texto novo nomeia `PermissionInterceptor` como o ponto de
  enforcement.

### EN-04 · `FU-ROADMAP-07` — a premissa original estava invertida: a contraprova **já executa** a camada de integração

> ⚠️ **Errata (2026-10-22, review P3 — `C-01`)**: a redação original desta seção afirmava que
> `mvn clean install` **não** roda nenhum `*IT`. Isso é **FALSO contra o repositório** — foi medido.
> A seção foi **reescrita** para o estado real; o texto original fica preservado em §17.2 (histórico do
> achado) e a premissa invertida fica **declarada como errada**, não apagada.

- **Duas afirmações que precisam ser separadas** (ambas verificadas, com medição):
  1. **O Surefire exclui `**/*IT.java`** da fase unitária (`backend/pom.xml:100-102`) — verdade.
  2. **O Failsafe roda a camada de integração dentro de `mvn clean install`** — também verdade, e é
     o que a redação original negava. O `maven-failsafe-plugin` declarado em
     `backend/bootstrap/pom.xml:302-313` **não tem `<executions>` e não tem `<skipITs>`**; por isso é
     ligado pelo **binding padrão do lifecycle do packaging `jar`** → `failsafe:integration-test`
     (fase `integration-test`) + `failsafe:verify` (fase `verify`), ambas dentro de `install`. O
     `<skipITs>${integration.test.skip}</skipITs>` só existe **dentro do profile `integration`**
     (`backend/pom.xml:124-126`), de modo que a propriedade `integration.test.skip=true`
     (`backend/pom.xml:31`) é **switch morto** no build default.
     **Medição**: `JAVA_HOME=<jdk21> ./mvnw clean install` **sem** `-Pintegration` e **sem**
     `-Dintegration.test.skip=false` → `failsafe:3.5.6:integration-test (default) @ atlas-ecm-bootstrap`
     → `Tests run: 838, Failures: 0, Errors: 0, Skipped: 0` → `BUILD SUCCESS` (7:07) →
     **104** classes concretas em `backend/bootstrap/target/failsafe-reports/` (**105** XMLs no
     `bootstrap` — 104 classes + `failsafe-summary.xml`; **2** XMLs em `metadata/web/internal`;
     **107** no total).
     ⇒ **Não há lacuna de integração na contraprova declarada.** A "correção" original
     (`-Pintegration -Dintegration.test.skip=false` em `suiteFull`) é **no-op**: a property não é
     consumida fora do profile, e `-Pintegration` fixa `skipITs=false`, que já é o default.
- **O que de fato está errado (o item que sobra)**:
  1. **`integration.test.skip` é switch morto** — declarada `true` no default
     (`backend/pom.xml:31`) mas **não lida** por nenhum plugin no build default; quem acredita que
     `mvn clean install` "pula os ITs" está errado. **Correção**: registrar como **débito técnico**
     (`.spec/tech-debts/`) — ou remover a propriedade, ou torná-la lida de fato. **Não** alterar
     `commands.suiteFull` (é `protectedPath` **e** selado; a mudança seria no-op com risco de
     `sealed-command-mismatch`).
  2. **Precondições do comando selado não declaradas**: `commands.suiteFull` exige **Docker**
     (Testcontainers PostgreSQL — a camada de integração sobe container) e **JDK 21** (`EN-05`). Sem
     Docker, o comando selado **falha**. Precisa estar na prosa que descreve o comando
     (`harness-config.md` Key map + `AGENTS.md`).
  3. **`commands.unit` é `mvn clean install`** — não é um comando de teste unitário; roda também os
     ITs (e por isso também exige Docker). O valor "correto" seria `mvn test`, mas **não** se altera
     aqui: `harness.config.json` é selado e **não há selo publicado** neste destino (§10.1,
     `ATT-06a`) — a troca exigiria republicar o selo (passo de operador) e é **no-op** quanto à
     cobertura de integração.
- **Decisão desta onda**: **`commands.suiteFull` e `commands.unit` ficam como estão.** O valor está
  correto quanto ao que executa (build Maven + integração) e a prosa é corrigida para o medido.
  O **switch morto** e as **precondições** viram dívida declarada + correção de prosa.
- **Como se verifica — dois critérios, separados (R2 — `ATT-06a`, com a errata acima)**:
  1. **Verificável pelo SDD, dentro deste repositório**: (a) leitura de `backend/bootstrap/pom.xml` —
     Failsafe **sem** `<executions>`/`<skipITs>` (ligado pelo lifecycle padrão) — e de
     `backend/pom.xml:124-126` — `<skipITs>` **apenas** dentro do profile `integration`;
     (b) evidência de execução: `backend/bootstrap/target/failsafe-reports/` com contagem de XML
     **> 0** após `mvn clean install` (sem `-Pintegration`), anexada ao VERIFY;
     (c) a prosa (`harness-config.md`, `AGENTS.md`) declara as precondições **Docker** e **JDK 21** do
     comando selado e **não** afirma que a integração está fora dele.
  2. **Verificável apenas pelo operador (passo de rollout, fora do SDD)**: `verifySealOrDeny(commands,
     seal)` retorna ok (`verifySeal` de `.opencode/plugins/lib/seal.mjs:20-29` sem `mismatches`) com o
     selo **vigente**. **Limite declarado**: `loadPublishedSeal` (`gate.js:638-651`) só enxerga
     `ctx.publishedSeal`/`HARNESS_SEAL_JSON`, e **não há selo publicado neste worktree** — logo este
     critério **não é executável pelo SDD** e fica registrado como **precondição de operador**, nunca
     como "verificado" por quem não pode executá-lo (mesma disciplina de §10.1: critério que ninguém
     pode rodar é **declarado como tal**).

### EN-05 · `FU-ROADMAP-08` — o `java` do PATH é 25; o projeto exige 21

- **O que está errado hoje** (verificado): `which java` →
  `/home/joao/.sdkman/candidates/java/current/bin/java`; `java -version` → **`openjdk 25.0.2`**;
  `readlink -f "$JAVA_HOME"` → `/home/joao/.sdkman/candidates/java/25.0.2-open`. O projeto declara
  `<java.version>21</java.version>` (`backend/dependencies/pom.xml:19`, herdado do parent Spring Boot
  4.1.1). **Não existem** neste repositório: `.sdkmanrc`, `.java-version`, `.tool-versions`, nem
  `maven-enforcer-plugin` (verificado: `grep -rn "enforcer" backend --include=pom.xml` vazio).
  *(O sintoma "o build só passou com `JAVA_HOME` explícito para zulu 21.0.8" é **declarado pelo pedido**;
  eu **não** reproduzi o build nesta rodada — não afirmo o sintoma como fato medido, apenas o desvio de
  versão, que verifiquei. A toolchain disponível tem `21.0.8-zulu` instalado.)*
- **Correção**: fixar a toolchain **de forma verificável**, nas duas pontas:
  1. `maven-enforcer-plugin` no reactor, com `requireJavaVersion` em `[21,22)` e uma mensagem explícita
     ("o projeto exige JDK 21; o PATH tem X — aponte `JAVA_HOME`/`.sdkmanrc` para 21.0.8-zulu"), para
     que o erro seja **alto e nomeado** em vez de silencioso;
  2. `.sdkmanrc` na raiz com `java=21.0.8-zulu`, para que `sdk env` (ou o IDE) selecione a JVM correta
     sem depender de export manual no shell.
- **Como se verifica**: (a) `.sdkmanrc` existe na raiz e contém `java=21.0.8-zulu`;
  (b) com o PATH atual (`java` = 25) um `mvn -q validate` **falha** com a mensagem do enforcer nomeando
  a versão encontrada e a exigida; (c) com `JAVA_HOME` em 21.0.8-zulu, `java -version` reporta
  `21.0.x` e `mvn -q validate` **passa**.
- **Precondição que este item cria para o gate de conclusão (R2 — `ATT-04`)**: como o
  `commands.suiteFull` selado é `mvn clean install` (`harness.config.json:14`), depois de `EN-05` **o
  comando canônico exige o `JAVA_HOME` correto de quem o opera** — nesta máquina, `java` no PATH é
  **25.0.2** e não há `.sdkmanrc`/`.java-version`/`.tool-versions`. O §16.2 passa a declarar a
  precondição explicitamente (`JAVA_HOME=…/21.0.8-zulu` + `mvn clean install
  -Dintegration.test.skip=false -Pintegration`); **sem isso o critério não fecha** (o enforcer faz o
  build falhar, que é o comportamento pretendido por (b)). O selo **não** muda por causa de `EN-05`
  (o valor de `commands.suiteFull` é o mesmo; quem muda é o ambiente).

### 10.1 Resumo dos itens de engenharia (nenhum é `RF`)

| Id | O que está errado hoje | Correção | Pronto quando |
|---|---|---|---|
| `FU-ROADMAP-04` | prosa declara 🟢 para um runner que não existe (`scripts/` ausente); `harness-config.md` descreve outro repo | **decisão desta onda: corrigir a prosa** (nível 🟡 + estado real), com o runner registrado como caminho não escolhido e seu preço | `grep` prova que nenhuma linha promete o runner; a decisão e o preço estão registrados |
| `FU-ROADMAP-05` | `AGENTS.md:36` "sem `integration-test` e sem `frontend`"; real: 104 `*IT` e 37 `.vue` em `frontend/src/modules` | re-baseline com os números e caminhos reais; `:76` aponta o local real (bootstrap) | `grep -c` da frase antiga = `0`; números do texto novo == saída dos `find` |
| `FU-ROADMAP-06` | `.doc/**` declara ACL inexistente e `@HasPermission` decorativo (`:51,:53,:67,:86-88,:119,:160`) | re-baseline para o estado real (BC existe; enforcement real; G-19 fechado) | `grep` das alegações antigas vazio (ou só históricas datadas) |
| `FU-ROADMAP-07` | **Errata (review P3 `C-01`)**: a premissa original ("Surefire exclui `**/*IT.java` ⇒ 104 classes de IT fora da contraprova") era **invertida** — o Failsafe de `backend/bootstrap/pom.xml` **sem** `<executions>`/`<skipITs>` é ligado pelo lifecycle padrão e **roda** os `*IT` dentro de `mvn clean install` (medido: 838 testes, 104 relatórios, BUILD SUCCESS). **Não há lacuna de integração na contraprova** | **O que fica**: (a) `integration.test.skip` é **switch morto** → **débito técnico** (`.spec/tech-debts/`); (b) declarar as **precondições** do comando selado (**Docker** + **JDK 21**) na prosa; (c) `commands.suiteFull`/`unit` **permanecem** (selado, sem selo publicado, e a troca seria no-op) | **pelo SDD**: leitura dos dois `pom.xml` (Failsafe ligado pelo lifecycle; `skipITs` só no profile `integration`) + contagem de XML em `backend/bootstrap/target/failsafe-reports/` (> 0) + prosa com as precondições. **pelo operador**: `verifySeal(...).ok == true` com o selo vigente |
| `FU-ROADMAP-08` | PATH `java` = 25.0.2; projeto exige 21 (`dependencies/pom.xml:19`); sem `.sdkmanrc` e sem enforcer | `maven-enforcer-plugin` `[21,22)` + `.sdkmanrc` (`java=21.0.8-zulu`) | sob JDK 25 o `mvn validate` falha nomeando a versão; sob 21 passa (precondição do §16.2) |

> **Escopo da onda 0 — de volta ao congelado (R3).** A onda nasceu de **C-01** com o escopo "1 linha de
> configuração + 2 edições neutras em uma classe de catálogo". A esse escopo congelado somam-se os
> **cinco** itens de engenharia de C-02 (`FU-ROADMAP-04..08`) — re-baseline de documentação/esteira,
> build e toolchain — e **nenhum** deles muda o produto. **Nenhum item desta SPEC excede a interface
> congelada do `ADR-001`**: os **dois desvios de segurança** do `security-standard.md` (D-13/D-14) que a
> R2 havia absorvido foram **retirados** e têm ciclo de bugfix próprio
> (`.spec/bugs/security-login-hardening/`), com o `ADR-001` **intacto**. Motivo da separação,
> registrado para não se perder: um requisito que **excede** o `ADR-001` seria, no momento da correção,
> a mesma classe de defeito que a revisão reprovou em `SEC-01` — alcance não declarado.

---

## 11. Multi-tenancy — declaração e prova

- **Declaração**: o **isolamento por tenant é inalterado**. A virada muda **um parâmetro de processo**
  (papel → código) e **não** cria, lê ou escreve qualquer caminho por tenant: não há propriedade por
  tenant, não há tabela nova, não há coluna nova, não há segmentação de mensagem, não há tela. O L2
  (que é onde o tenant entra na decisão de acesso a recurso) permanece **soberano e intacto**, e o
  baseline da raiz continua **node-local** (`ROOT_BASELINE`, `grant_origin='ROOT_BASELINE'`), sem
  propagação ao conteúdo (ADR-024).
- **Prova existente que sustenta a declaração** (não é prova nova desta onda — são os gates que
  **continuam inalterados**; que permaneçam verdes é critério do §16.2, não fato medido nesta rodada):
  1. `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/TenantScopedRouteSweepIT.java`
     (`:18-23`, allowlist `:31-36`) — *sweep* que falha o build se uma rota `/internal/**` nova não for
     `@TenantScoped` nem estiver na allowlist. **Rota nova sem classificação ⇒ teste vermelho.**
  2. `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/TenantIsolationACLIT.java`
     (`:20-27`) — exige `company_id` em **toda** leitura e escrita de ACL e prova, pela **superfície
     HTTP** (as quatro rotas de permissão + as rotas de conteúdo), que um `node_grant` *dangling*
     cross-company **nunca** é devolvido ao tenant dono nem infla a contagem dele.
- **Consequência declarada (limite)**: como o rollback é **por processo**, **não** existe caminho para
  isolar um tenant em `A` enquanto outros rodam `B`. Isso é **lacuna declarada** desta decisão (adiada
  para `C-19`), **não** coberta por IT nesta onda — e está escrito para não ser lido como promessa.

---

## 12. Riscos e observações declaradas (com resolução, sem silêncio)

### 12.1 `OP-1` — Ponto aberto com resolução prescrita: `stage()` devolve o valor **normalizado de entrada**, não o **resolvido**

- **Fato verificado no código**: `PermissionCatalog.java:31` grava em `this.stage` o valor
  `stage == null ? "A" : stage.trim().toUpperCase()`; `stage()` (`:35-37`) devolve **esse** valor. Para
  entrada `"C"` (ou `""`, ou `"xpto"`), o **catálogo** se comporta como `A` (`:32`,
  `"B".equals(this.stage)`), mas `stage()` devolve `"C"`. Ou seja: **`stage()` não satisfaz `INV-01`**
  — o invariante vale para o estágio **resolvido**, não para o retorno do acessor.
- **Consequência para o contrato congelado**: o ADR §2-d exige que a linha de log declare o **valor
  resolvido** (`A` ou `B`). Logar `stage()` cru faria a linha **mentir** em qualquer entrada inválida.
- **Resolução prescrita (uma só, escolhida)**:
  - a linha de log deriva o valor resolvido do **mesmo predicado** que decide o catálogo (§9.4), e
    **não** loga `stage()`;
  - `stage()` **permanece como está**, e o desvio é **declarado** (ADR §2-a diz que o comportamento de
    valor inválido é "mantido, não alterado", e §2-a nomeia explicitamente que mexer no Java além do
    efeito do default não é permitido). **`stage()` tinha ZERO consumidores** em `backend/*/*/src`
    (verificado: `grep -rn "\.stage()" backend` sem hits fora de `target/`), logo o desvio era inerte —
    mas **precisa estar escrito**. **Atualização R2**: o detector de contexto de §9.5 item 1 passa a
    ser o **primeiro** consumidor de `stage()` — em **código de teste**, não de produção, e apenas
    sobre entradas `"A"`/`"B"`, onde o valor normalizado **é** o resolvido (é por isso que a asserção
    de §9.5 item 1 é válida, e é por isso que `stage()` **continua** não sendo usado para logar).
  - **Caminho alternativo, custo declarado**: normalizar `stage()` para devolver o resolvido **fecharia**
    o ponto, mas é mudança de Java **além** do efeito do default — exigiria justificativa de desvio no
    VERIFY (o ADR não a autoriza). **Não escolhido** nesta onda.
- **Como se verifica**: `T2-01` (o **campo** `stage=` da linha é `B` para `"B"` e `A` para `"C"`, `""`,
  `null` — nunca `stage=C`); e a declaração de que `stage()` **não** é o estágio resolvido está
  escrita no javadoc do método ou no `VERIFY.md`.

### 12.2 `OP-2` — Divergência declarada entre a letra do ADR §3.1 e o que é decidível no IT nomeado

> **Reescrito em R2.** A primeira redação partia de premissa **falsa** ("token **sem** contexto de
> tenant", atribuída a `AbstractIT:122-124`) — achado `ATT-02` da `REVIEW-SPEC.md`. A premissa errada
> é o que deixou o `RED-01` invisível: quem acredita em "sem tenant" espera 404 do guard e não vê que
> as três linhas da matriz morrem em **400**.

- **Fato verificado no código (corrigido)**:
  1. `L1EnforcementIT.java:239-248` usa `bearer("COMPANY_MEMBER")` → `AbstractIT.java:122-124` →
     `TestAuthHelper.bearer(String...)` → `token(String...)` →
     `token(UUID.randomUUID(), UUID.randomUUID(), roles)` → `tokenIssuer.generateToken(user,
     companyUser, roles)`; e o emissor **grava o claim**: `JwtProvider.java:95`
     (`withClaim("company_id", companyUser != null && companyUser.getCompanyId() != null ? … : null)`).
     Logo **`company_id` ESTÁ PRESENTE** (aleatório, de empresa que não existe).
  2. Consequência: o `TenantContextInterceptor` **aprova** (`TenantContextInterceptor.java:47-49`) —
     `isTenantScoped` só barra quando `tenantResolver.getCurrentCompanyId() == null`. O que
     discrimina a resposta sob `B` **não** é guard de tenant: é a validação `@Valid` do corpo `{}`
     (`400`) e, no caso de `DOCUMENT_WRITE`, a decisão do serviço/L2.
  3. E, como o interceptor aprova, **as três linhas da matriz exatamente iguais a essa** (mesmo papel,
     mesmo método, mesmos códigos) param de ser 403 — é o `RED-01`, cuja solução está em §9.7.
- **A pergunta que a premissa errada escondia — "o problema original ainda existe de outra forma?"**
  **Sim, e em forma mais ampla do que a primeira redação supunha**: o problema não é "o token não tem
  tenant" (tem), é que **a classe `L1EnforcementIT` não tem fixture de nó**: ela envia `COMPANY_MEMBER`
  contra ids `UUID.randomUUID()` e corpos `{}`. Sem fixture, **nada** naquela classe pode produzir
  **201** — o `201` da capacidade é indecidível ali **por ausência de recurso**, não por ausência de
  tenant. A análise que antes se aplicava a **um** caso (`:239-248`) aplica-se à **matriz inteira**
  (27 casos), e é exatamente por isso que a matriz precisa de um papel que falhe no L1 por **não ter o
  código** (não por não ter tenant) — a correção `guest` de §9.7.
- **Resolução prescrita (mantida, agora sobre a premissa correta)**: o **2xx/201** da capacidade é
  provado onde há fixture (`RootMemberFolderCreationIT` sem override — `SR-18`/`SR-13`; e
  `L1StageBRollbackIT` `@Nested DefaultStage` — `SR-16`), e o caso do `L1EnforcementIT` prova o que
  **ali** é decidível: que o L1 **não** nega sob o default, com as asserções **positivas** de `T3-03`
  (proibição de pinar 403 + corpo ≠ literal de deny do L1 + `@DisplayName` com status e proveniência)
  e o `@DisplayName` dizendo o status e a proveniência.
- **Divergência da letra do ADR §3.1 exige ratificação (R2)**: o ADR exige que o caso reescrito passe a
  exigir **2xx/201 sem override**; esta SPEC resolve que isso é **indecidível naquela classe** e move o
  201 para os ITs com fixture. É alteração da letra de um ADR **congelado**, feita por quem **não** é
  dono do ADR ⇒ **requer ratificação explícita** (registro no VERIFY e/ou nota no `ADR-INDEX` do PRD;
  §12.5). Hoje ela está apenas declarada como divergência — **isso não é ratificação**.
- **O que não é aceitável**: reescrever o caso para asserir `isNotForbidden()` e dar a prova por
  satisfeita; mover o caso para um contexto com tenant e chamar isso de "o mesmo teste"; ou pinar `403`
  para o teste ficar verde (tautologia do comportamento antigo). Se a primeira execução mostrar um
  status diferente do previsto, o **VERIFY fixa o observado** e declara a proveniência — nunca afrouxa
  a asserção para verde.

### 12.3 `OP-3` — Regra de override e `@Nested`: o **detector certo** (o antigo não detectava)

> **Reescrito em R2.** A primeira redação declarava que "a asserção de que a linha de baseline de L2 é
> lida e conferida **igual** nos dois contextos" era o detector — achado `ATT-03` da `REVIEW-SPEC.md`.
> **Isso está errado**: se o Spring **reusar** o mesmo contexto para os dois `@Nested` (o risco que
> esta própria seção descreve), a linha do `node_grant` de baseline é lida **igual nos dois** — a
> asserção passa **com contexto distinto e com contexto compartilhado**. Ela não distingue nada.
> O único efeito real dela é **descartar o L2 como causa** do 403 (garantia **negativa**), e esse é o
> papel que ela mantém.

- **Detector de verdade (o que distingue os contextos)** — dois pares, agora **positivos** e com
  **valores esperados diferentes** por contexto:
  1. **estágio resolvido**: `assertThat(catalog.stage()).isEqualTo("B")` em `DefaultStage` e
     `isEqualTo("A")` em `StageAOverride` (ou seja: não "lido igual", e sim **lido diferente**, porque
     é o mesmo objeto lido em contextos distintos);
  2. **efeito de código sensível**: `assertThat(catalog.grantsRole("FOLDER_WRITE", "COMPANY_MEMBER"))`
     ⇒ `true` (default) × `false` (`A`).
  Com contexto compartilhado, **uma das duas falha** — e falha nomeando o estágio errado, que é o que
  se quer: erro localizado, não dois testes silenciosamente idênticos.
- **Como se prova que o detector falha quando deveria falhar** (prova por mutação, obrigatória no
  VERIFY): na cópia local, aplicar a **mesma** propriedade nos dois `@Nested` (ex.: pôr
  `atlas.acl.l1.stage=A` também em `DefaultStage`) e rodar ⇒ a suíte **tem de** ficar **vermelha** na
  asserção (1) (`expected "B" but was "A"`); em seguida restaurar. Um "detector" que passa nas duas
  versões é substituído, não justificado.
- **Resolução prescrita (mantida)**: se os dois `@Nested` não produzirem contextos distintos na
  execução real, o `@Nested` `StageAOverride` é **promovido a classe de topo irmã**
  (`L1StageAOverrideIT`) e o desvio é declarado no VERIFY. **Proibido**: dois `@Nested` que
  silenciosamente rodam no mesmo estágio com asserções que "passam por acidente".
- **Onde isto vive**: §9.5 item 1 (detector) — o desenho é prescritivo, não sugestão.

### 12.4 Observações que **não** são itens desta onda (registradas para não haver silêncio)

| Observação | Evidência | Dono |
|---|---|---|
| `.agents/rules/security-standard.md` **existe** (717 linhas, criado em 2026-10-16, nesta rodada) e é a **fonte da verdade de segurança** citada pela `security-review/SKILL.md:37`, `security-engineer/AGENT.md:26` e `workflow-rules.md` §9. **Correção do que a primeira redação desta SPEC afirmava**: até a revisão independente ele **não existia** (`REVIEW-SECURITY.md` §8.9 o registra) — a afirmação "não existe" foi **derrubada pela evidência** e está removida. A SPEC passa a **aplicá-lo** (§4) | `ls -la .agents/rules/security-standard.md` (717 linhas) · §4 desta SPEC | orchestrator / `security-engineer` (não é C-01 nem C-02) |
| `harness.config.json` (valores reais) vs `.agents/rules/harness-config.md` (valores de outro repo) divergem em `stack.*`, `commands.*` e promessas de CI/runners | `harness.config.json:4-15` · `harness-config.md:12-18` | **dentro de EN-01** (`FU-ROADMAP-04`) |
| **Escalada por `riskPaths` (R2 — `ATT-05`)**: esta mudança edita `backend/security/impl/**`, que casa `riskPaths` (`harness.config.json:43-46`), com `escalateOnRisk.e2eGreenfield = "enforce"` e `evidenceScenario = "required"` (`:47-50`). Logo o gate de E2E sobe de `warn` para **enforce** e exige evidência E2E do fluxo afetado (o fluxo de `drive`/`folders` do membro). **A primeira redação não mencionava isso**; passa a ser item do §16.2 | `harness.config.json:43-50` · `.agents/rules/harness-config.md` (tabela `riskPaths`/`escalateOnRisk`) | orchestrator (decisão: executar a escalada **ou** registrar **waiver** — silêncio **não** é waiver) |
| **Limite de cobertura declarado (`SEC-07`/quota)**: `RootFolderQuotaRateLimitIT` exercita o guard com fixture **admin**; sob o default o **membro** passa a ser um **chamador novo** do mesmo `RootFolderCreationGuard` (`FolderServiceImpl.java:186-189`) e o caminho do membro **não** ganha IT nesta onda. Risco classificado **baixo** (o guard roda depois da autorização e antes do insert, `:184-189`), mas **não** se afirma cobertura que não existe | `RootFolderQuotaRateLimitIT.java:19-23` · `FolderServiceImpl.java:186-189` | débito de cobertura para a onda seguinte (registrar em `.spec/tech-debts/` se o dono quiser formalizar) |
| **Delta Specs conferido pelo autor, não revalidado pela revisão independente**: `REVIEW-SPEC.md` §11.4 declara que só conferiu `AGENTS.md:36`. As demais linhas de §14 (`.doc/**`, `JIRA_BOARD.md`) permanecem **conferidas por leitura do autor** e **não** revalidadas por terceiro — a revalidação é do **VERIFY**, no archive | `REVIEW-SPEC.md` §11.4 · §14 desta SPEC | VERIFY (fase `Testing`) |
| **Frontend não avaliado como superfície**: nenhum arquivo de `frontend/` foi aberto por nenhuma das duas revisões nem por esta redação. O **status novo** que o membro passa a poder ver (503 `ROOT_REPAIR_REQUIRED`) **não** tem avaliação de tratamento na UI (hoje a UI tende a tratar 503 como indisponibilidade) | `REVIEW-SECURITY.md` §8.8 · `SR-25` | produto/frontend — **declarado**, fora do escopo desta SPEC (não se inventa tela nem i18n) |
| `.doc/roadmap-produto.md` descreve o **estado anterior** em linguagem de presente (`:28` "Hoje o Atlas ECM tem … o default de produção (`atlas.acl.l1.stage=A`) deixa …") e seu critério de pronto de C-01 (`:394`) é **satisfeito** por esta onda; a "Regra de retenção do `stage A`" (`:340`) — "qualquer capacidade … que precise mexer nessas duas exceções registradas exige SPEC nova" — é **cumprida** por esta SPEC | `.doc/roadmap-produto.md:28,50,340,350,394,524` | orchestrator (bloco `roadmap_program`); **não** é delta desta feature |

### 12.5 Divergências do `ADR-001` que exigem **ratificação explícita** (R2)

O `ADR-001` está **congelado** e esta SPEC **não** o reabre. **Duas** decisões desta SPEC, porém,
**não** cabem na letra do ADR e estão declaradas para que o dono ratifique — declarar não é ratificar:
(a tabela tinha **três** linhas na R2; a terceira **saiu** com o escopo devolvido — ver a nota após a
tabela):

| # | Divergência | Por que a letra do ADR não a cobre | Como ratificar |
|---|---|---|---|
| **DIV-1** | O `2xx/201` da capacidade é provado **onde há fixture**, e o caso do `L1EnforcementIT` passa a provar "o L1 não nega" (não o 201) — §12.2 | ADR §3.1 exige que o caso reescrito exija **2xx/201 sem override**; naquela classe isso é indecidível (sem fixture de nó) | registro no `VERIFY.md` e/ou nota no `ADR-INDEX` do PRD (`prd-adr-pipeline.md` §1) |
| **DIV-2** | `SR-15`/`T3-03` fixam o **status observado** em vez de 2xx | mesma família da DIV-1; alternativa seria inventar fixture na classe errada (mudança maior que a virada) | idem DIV-1 |

> **Resolvido nesta rodada (R3) — a terceira divergência que a R2 havia levantado não existe mais.** A
> R2 declarava uma divergência de **escopo** (a correção da mensagem de erro do login excedendo a letra
> do `ADR-001` §2, que limita as mudanças de produção ao default + "duas adições **neutras em
> comportamento**"). Ela **deixou de existir**: os dois desvios de segurança do `security-standard.md`
> (D-13, log de segurança na falha de login; D-14, mensagem interna na cadeia de login) foram
> **retirados** desta SPEC e vivem no ciclo de bugfix próprio `.spec/bugs/security-login-hardening/`
> (`.agents/rules/workflow-rules.md` §4), com os portões do próprio ciclo. **O `ADR-001` fica intacto e
> nada dele é reaberto ou ratificado**: esta SPEC volta ao escopo congelado — o default + as duas
> adições neutras — e por isso as divergências que restam são **duas** (DIV-1 e DIV-2), ambas de
> **método de prova**, não de escopo.

---

## 13. Fora de escopo (declarado, não implicado)

1. **L2 / ACL de nó** — `NodePermissionResolver`, herança, grants, recálculo no move: **intactos**.
   Nenhum `node_grant` novo. A virada habilita o membro **no L1**; o acesso a um nó continua decidido
   pelo **L2**, e "membro cria pasta e sobe documento" vale **onde o L2 permite**.
2. **`MANAGE` para `COMPANY_MEMBER`** — vetado; exclusivo de admin. O `MANAGE` de **posse** no nó
   criado é pré-existente, node-local, não propagável e **não** é concedido nem estendido por esta onda.
   **Alcance declarado (R2)**: as **6 rotas de gestão de grants** de ACL passam a ser **alcançáveis**
   onde o L2 já concede `MANAGE` (o L1 deixa de barrá-las) — aceito com prova (§3, `SR-07`, §9.5).
   **Fora de escopo**: criar um código de catálogo novo (não sensível ao estágio) para manter o L1 na
   frente dessas 6 rotas — isso exige **ADR novo** e não é prescrito aqui.
3. **RBAC customizado por tenant / papel→código em dado (`C-19`, onda 6)** — inclusive a *Alternativa D*
   do RESEARCH. Nada de política persistida, cache de política ou autorização de quem escreve política.
4. **Rollback por tenant** — **não existe**; tudo-ou-nada por processo. Adiado para `C-19`
   (*Alternativa B* registrada como o caminho de granularidade).
5. **Observabilidade por endpoint / actuator** — **recusada**; a lacuna O-2 é fechada **apenas** pela
   linha de log de boot. Sem `env`/`configprops` exposto, sem `@Component` de actuator, sem indicador
   de saúde novo; `aclReadiness` intocado.
6. **Migração de banco / schema / enum / código de permissão novo / tela / i18n** — nada disso entra.
   Nenhum `.sql`, nenhuma coluna, nenhum backfill, nenhum código novo no catálogo (o conjunto continua
   com **27**).
7. **Adicionar um quarto código sensível ao estágio** — fora deste contrato; exige **novo ADR**.
8. **`atlas.acl.enforcement.enabled` / `aclReadiness`** — parâmetro ortogonal, intocado.
9. **Remoção da mecânica de dois estágios** — a mecânica permanece; muda o default.
10. **Cortar/alterar escopo do roadmap** — nenhuma janela, esforço, confiança ou ordem de onda é
    tocada (`Σ` = 222,5u intacta).
11. **Rebasear o roadmap / o PRD / o RESEARCH / o ADR / o `workflow-state.json`** — fora do escopo
    desta onda (o roadmap é citado como **satisfeito**, nunca editado aqui).
12. **Transformar item de engenharia em requisito funcional** — proibido por decisão do usuário; os
    **cinco** itens de §10 (`FU-ROADMAP-04..08`) vivem em §10, com id próprio, e **não** aparecem na
    tabela de requisitos de §8.
13. **Reabrir o `ADR-001`** — nenhuma decisão congelada é redecidida aqui; as **duas** divergências
    que **exigem ratificação** estão declaradas em §12.5 (declarar não é ratificar).
14. **Absorver defeito de segurança que excede o `ADR-001`** — os dois desvios conhecidos do
    inventário do `security-standard.md` (D-13/D-14) exigem mudar Java de produção **além** do efeito do
    default e por isso **não** entram nesta SPEC nem em qualquer prorrogação dela: vivem no ciclo de
    bugfix próprio `.spec/bugs/security-login-hardening/` (`workflow-rules.md` §4), com portões
    próprios.

---

## 14. Delta Specs

> **Feature ID**: `l1-stage-b-default` · **SPEC Source**: `.spec/backend/l1-stage-b-default/SPEC.md`
> **Propósito**: rastrear exatamente o que muda em documentos existentes quando esta feature for
> arquivada (`sdd-compiler` modo `archive`). **Mergulho no archive é passado — nada aqui é aplicado
> nesta rodada.** Cada linha abaixo foi **conferida por leitura** do documento alvo; a linha citada é
> a linha real que contém a afirmação a corrigir.
>
> **Tipos**: `ADDED` — conteúdo que não existia · `MODIFIED` — substitui conteúdo existente (seção/linha
> exata) · `REMOVED` — mover para `## Deprecated` no alvo. **Nenhum `REMOVED` nesta onda**: nenhuma
> seção é removida; declarado em vez de omitido.
>
> **Limite declarado (R2)**: cada linha abaixo foi **conferida por leitura do autor**; a
> `REVIEW-SPEC.md` §11.4 declara que **não** revalidou os documentos de fora de `.spec/**` (conferiu
> apenas `AGENTS.md:36`). Logo esta tabela é **conferência de autor, não de terceiro** — a revalidação
> linha a linha é do **VERIFY**, no `archive`.

### 14.1 `Delta: .agents/rules/backend-coding-standards.md`

#### ADDED

```
## Default do estágio do L1 (ADR-001, onda 0)

- **Default de produto**: `atlas.acl.l1.stage` = `B` — congelado em
  `backend/bootstrap/src/main/resources/application.properties:26` como
  `atlas.acl.l1.stage=${ATLAS_ACL_L1_STAGE:B}`. O fallback inline do `@Value` em
  `PermissionCatalog` **permanece `:A`** (defesa em profundidade no lado da negação).
- **Alcance fechado**: o estágio controla **exatamente três** códigos do catálogo —
  `FOLDER_WRITE`, `FOLDER_MOVE`, `DOCUMENT_WRITE` (helper `withMember` em `buildCatalog`).
  Nenhum outro código dos 27 depende do estágio; deletes, publish/version-restore, `GROUP_*`,
  `USER_*`, `COMPANY_WRITE` e `TYPE_*` seguem admin-only em qualquer estágio, e o nível `MANAGE`
  do L2 (que **não** é código do catálogo) segue exclusivo de admin.
  **Alcance efetivo (declarado, ADR-001 + onda 0)**: os mesmos três códigos guardam também as
  **6 rotas de gestão de grants** (`PUT`/`DELETE` de `/internal/{folders,documents}/{id}/permissions`
  e `…/permissions/inheritance`); com o default `B` a barreira L1 desaparece nessas rotas e a
  decisão passa a ser **só** do L2 `MANAGE` — alcançável pelo membro **onde ele já tem `MANAGE`**
  (posse do nó criado ou concessão de admin). Nenhum **código do catálogo** concede `MANAGE` (o nível 4 só é gravável por quem já o detém no nó); os vetos de área
  pessoal (403/404/422) continuam nos dois estágios.
  **Adicionar um quarto código sensível ao estágio exige novo ADR** (e, para repor o L1 na frente
  das 6 rotas de gestão, um código novo — também ADR novo).
- **Valor inválido** (ou ausente/`null`) resolve para `A` — o lado restritivo. Fail-closed
  preservado: código de permissão **desconhecido** ⇒ **403** em `A` e em `B`
  (`PermissionInterceptor` + `isKnownCode`).
- **Rollback**: definir `ATLAS_ACL_L1_STAGE=A` no ambiente do deploy **e reiniciar**. Não há
  deploy de código (o artefato é o mesmo) e **não** é hot-swap: o estágio é resolvido uma vez por
  contexto, no construtor do `PermissionCatalog`. **Não** existe rollback por tenant.
- **Observabilidade**: uma linha de log `INFO` por boot, emitida pelo `PermissionCatalog`,
  declarando o estágio resolvido e o nome da propriedade. Expor o estágio por endpoint/actuator
  é **proibido** por esta decisão.
```
> **Inserir após**: `## Baseline de raiz e área pessoal (ADR-024 / ADR-022 rev.3)` (linha 143) — ao final do arquivo.

**Conferência que sustenta esta linha**: `.agents/rules/backend-coding-standards.md` **não** contém
hoje nenhuma menção ao estágio do L1 — as notas de ACL presentes são a exceção de isolamento
`REPEATABLE_READ` (linha 76, `ADR-020`), a leitura com escopo (linha 138, `ADR-021`) e o baseline de
raiz (linha 143, `ADR-024`). Verificado por `grep -n "ACL\|L1\|stage\|FOLDER_WRITE\|MANAGE"` no
arquivo. Logo a mudança é **ADDED** (conteúdo novo), não MODIFIED.

### 14.2 `Delta: AGENTS.md`

#### MODIFIED
> **Seção alvo**: linha 36 (`- **Estado atual:** …`) — **somente** a sentença final `Sem \`integration-test\` e sem \`frontend\` ainda.`
```
Estado real (re-baseline 2026-10-16, FU-ROADMAP-05): **não existe** módulo `integration-test/` — os
testes de integração vivem em `backend/bootstrap/src/test/java/**/*IT.java` (**104** classes, base
`AbstractIT`, Testcontainers PostgreSQL; rodam pelo Failsafe com `-Pintegration`) — e o **frontend
existe**: `frontend/` com Vue 3 + shadcn-vue (`frontend/src/modules` com **37** arquivos `.vue`;
49 no `frontend/src` inteiro).
```

> **Seção alvo**: linha 76 (`- **Integration:** Testcontainers …`)
```
- **Integration:** Testcontainers PostgreSQL 16-alpine, `*IT.java` sob `backend/bootstrap/src/test/java/`
  (`integration-test/` **não** existe neste repo), `DatabaseCleaner.reset()` not `deleteAll()`; executar
  com `-Pintegration` (Failsafe) — o Surefire os exclui. See `.agents/rules/backend-integration-tests.md`.
```

**Conferência**: `AGENTS.md:36` contém literalmente "Sem `integration-test` e sem `frontend` ainda.";
`AGENTS.md:76` contém "`*IT.java` in `integration-test/` (when created)". Números conferidos:
`find backend -name "*IT.java" -path "*/src/test/*" | wc -l` → **104**;
`find frontend/src/modules -name '*.vue' | wc -l` → **37**.

### 14.3 `Delta: .doc/especificacao-requisitos-ecm.md`

#### MODIFIED
> **Seção alvo**: linha 53 (tabela de requisitos, linha do `RF04`)
```
| RF04 | ACL 3 sujeitos (usuário/grupo/everyone) | ✅ | BC `access-control` implementado (`access-control/{api,impl,dbupdate,web}`; `node_grant` + herança) e provado por IT (`TenantIsolationACLIT`, `AclSecuritySweepIT`, `NoReadAccessIT`). **[REBASELINE 2026-10-16]** |
```
> **Seção alvo**: linha 51 (`RF02`)
```
| RF02 | RBAC global de sistema | ✅ | **27 codes** distintos via `@HasPermission`, **enforçados em runtime** por `PermissionEvaluator`/`PermissionInterceptor` (`security/impl`): papel sem o código ⇒ 403; código desconhecido ⇒ 403 (fail-closed). Gap **G-19 fechado**. **[REBASELINE 2026-10-16]** |
```
> **Seção alvo**: linha 160 (tabela de gaps, linha `G-19`)
```
| G-19 | ~~`PermissionInterceptor` só valida `isAuthenticated()` …~~ **FECHADO (2026-10-16)** | ✅ | `PermissionInterceptor.java:54-64` confronta o código de `@HasPermission` com os papéis do principal e nega por papel sem o código e por código desconhecido; `L1EnforcementIT` + `AclSecuritySweepIT` provam. **[REBASELINE 2026-10-16]** |
```
> **Seção alvo**: linha 269 (tabela `§12 Decisões abertas`, item 1) — anotar o estado real sem apagar a decisão histórica
```
| 1 | Enforcement real dos codes de `@HasPermission` no MVP (L1) | **FEITO** — implementado e provado; a matriz tem 27 codes (o texto anterior citava 25). **[REBASELINE 2026-10-16]** |
```

**Conferência**: `:51` diz "**concedido em código mas não aplicado em runtime**"; `:53` diz "❌ | Não existe BC `access-control`"; `:160` diz "G-19 … **Qualquer usuário autenticado acessa qualquer endpoint.**"; `:269` diz "hoje decorativo — G-19".

### 14.4 `Delta: .doc/roadmap-mvp-beta.md`

#### MODIFIED
> **Seção alvo**: linha 67 (tabela de riscos do MVP/Beta)
```
| ~~`@HasPermission` decorativo — G-19~~ **fechado**: enforcement real por `PermissionEvaluator`/`PermissionInterceptor`; membro sem o código ⇒ 403, código desconhecido ⇒ 403 | ✅ |
```
> **Seção alvo**: bloco de decisões (linhas 86-88) — item 1
```
| 1 | Enforcement real dos codes de `@HasPermission` no MVP (L1) | **FEITO** (implementado e provado por IT; matriz com 27 codes) |
```

**Conferência**: `:67` contém "`@HasPermission` decorativo — G-19 (qualquer autenticado acessa qualquer endpoint) | 🔴"; `:86` contém "hoje decorativo — G-19".

### 14.5 `Delta: .doc/arquitetura-backend.md`

#### MODIFIED
> **Seção alvo**: linha 119 (seção de riscos/gaps de autorização)
```
`PermissionInterceptor.java:54-64` **confronta** o código de `@HasPermission` com os papéis do
principal: papel sem o código ⇒ 403; código desconhecido ⇒ 403 (`log.error` + deny, fail-closed).
A autorização coarse-grained (L1) **é real** — G-19 **fechado** (rebaseline 2026-10-16; prova:
`L1EnforcementIT`, `AclSecuritySweepIT`, `TenantIsolationACLIT`).
```

**Conferência**: `:119` contém "`PermissionInterceptor` … valida apenas `isAuthenticated()`; **a string de `@HasPermission` não é confrontada com as roles do principal** … é **decorativa** hoje".

### 14.6 `Delta: JIRA_BOARD.md`

#### MODIFIED
> **Seção alvo**: linha 237 (registro do `BE-17`)
```
- [x] BE-17 `PermissionCatalog` 27/27 × 4 roles, estágios A/B (`atlas.acl.l1.stage`, **default `B` desde a onda 0 / ADR-001**; rollback por env + restart)
```

**Conferência**: `:237` contém "`PermissionCatalog` 25/25 × 4 roles, estágios A/B (`atlas.acl.l1.stage`, default A)" — a cláusula do default fica **falsa** após a virada (o "25/25" já estava desatualizado: o catálogo tem **27** códigos). A linha 243 ("MEMBER WRITE estágio A → 403") é **registro histórico de batch concluído** e **não** é re-baselinada.

### 14.7 Delta — documentos **conferidos e não listados** (com a razão)

| Documento | Por que **não** entra no delta |
|---|---|
| `.doc/roadmap-produto.md` | É **plano de programa** (datado, aprovado em 2026-10-16). Suas frases em presente descrevem o **estado anterior** e seu critério de pronto de C-01 (`:394`) é **satisfeito** — não contradito — por esta onda; a "Regra de retenção do `stage A`" (`:340`) exige "SPEC nova" para mexer na exceção, e **esta SPEC é essa SPEC**. Dono: bloco `roadmap_program`/orchestrator. Editar aqui seria reabrir o plano aprovado |
| `.spec/backend/access-control/{SPEC,TASKS}.md` | Artefatos de **ciclo anterior**, congelados por disciplina de `.spec/` (`.spec/backend/...` não é documento vivo); `TASKS.md:510` e `SPEC.md:34` descrevem o estado daquele ciclo |
| `.spec/backend/document/SPEC-022-*.md`, `PLAN-022-*.md`, `TASKS-022-*.md`, `SECURITY-REVIEW-022*.md` | Idem: artefatos de ciclo anterior. Eles forçam `ATLAS_ACL_L1_STAGE=B` explicitamente por razão **declarada naquele ciclo** (provar que o veto de área pessoal não depende do estágio) — coerente com o ADR §3.6: **forçar `A` não é regra para forçar `B`**, e forçar `B` ali não é "provar o default" |
| `.agents/rules/backend-integration-tests.md` | Já descreve corretamente o local alternativo (`bootstrap/src/test`, `:83,87-88`) e a preferência pelo módulo `integration-test/` que **não existe**; a imprecisão está no `AGENTS.md` (EN-02), não aqui |
| `.agents/rules/prd-adr-pipeline.md` · `.agents/rules/workflow-rules.md` · `.agents/rules/harness-config.md` | **São** alvo de correção — mas por `EN-01`/`FU-ROADMAP-04` (item de **engenharia**), com texto e verificação próprios em §10. Não são delta **desta capability**; misturá-los aqui faria o delta do C-01 carregar a dívida do C-02 |
| `.doc/especificacao-sistema.md` | Conferido: não afirma ACL inexistente nem `@HasPermission` decorativo, e não menciona `atlas.acl.l1.stage` |
| `spec-developed.md` | Registro cronológico de features, atualizado pelo processo no archive — não é documento de conteúdo a re-baselinar |

### 14.8 Resumo do Impacto

| Documento | ADDED | MODIFIED | REMOVED |
|---|---|---|---|
| `.agents/rules/backend-coding-standards.md` | 1 seção | 0 | 0 |
| `AGENTS.md` | 0 | 2 linhas (36, 76) | 0 |
| `.doc/especificacao-requisitos-ecm.md` | 0 | 4 linhas (51, 53, 160, 269) | 0 |
| `.doc/roadmap-mvp-beta.md` | 0 | 2 blocos (67; 86-88) | 0 |
| `.doc/arquitetura-backend.md` | 0 | 1 linha (119) | 0 |
| `JIRA_BOARD.md` | 0 | 1 linha (237) | 0 |
| **Total** | **1** | **6 documentos / 10 linhas** | **0** |

> **Escopo de escrita desta rodada**: `product-manager`/`architect` escrevem apenas `.spec/prd/**`
> (`.agents/rules/prd-adr-pipeline.md` §5). Esta SPEC vive em `.spec/backend/**` e **nenhum** dos
> documentos do delta foi tocado nesta rodada — a aplicação é do `archive`. `AGENTS.md`,
> `.agents/rules/**` e `harness.config.json` são `protectedPaths`
> (`harness.config.json.protectedPaths`) ⇒ a aplicação **exige** o trailer `Harness-Gate-Change`.

---

## 15. Validação contra o assert `asserts/spec-gate.md`

> Assert aplicado **de fato** sobre este arquivo. Veredito por critério, com o evidência; critérios
> não aplicáveis são ditos **N/A com a razão** — nunca marcados como passados.
>
> **Tabela refeita em R2** após a `REVIEW-SPEC.md` §5.1 recusar três dos meus vereditos. As
> divergências contra o revisor estão declaradas no fim da seção, item por item.

| # | Critério do gate | Veredito (R2) | Evidência / razão |
|---|---|---|---|
| 1.1 | **ADRs**: registros de decisão explicando o "porquê" das escolhas críticas | ✅ **passou** | §1: o `ADR-001` governante (decisão, motivo, trade-offs, alternativas descartadas, status, `depende-de`) + a tabela "ADRs derivadas nesta SPEC: **nenhuma**", com a razão de cada escolha aparentemente nova já estar dentro do ADR |
| 1.2 | **DDD Modular**: separação `api/impl/public` respeitada | ✅ **passou** | §2: alterações confinadas a `bootstrap` (config) e `security/impl` (catálogo); nenhuma dependência nova entre módulos; `access-control`/`document` apenas como consumidores não alterados; nenhum `impl → impl` introduzido. **(R3)** o terceiro módulo que a R2 declarava — `identity/impl` — **saiu** desta SPEC, devolvido a ciclo próprio |
| 1.3 | **Segurança/IAM**: modelo de autenticação (JWT) e `@HasPermission` definidos | ✅ **passou** | §3 + §4: JWT RS256 + `AuthenticationProvider` declarados **inalterados**; `@HasPermission` preservado e nomeado; matriz RBAC com o delta exato (3 códigos) **e o alcance novo declarado** (6 rotas de grants); seção de segurança escrita contra o `.agents/rules/security-standard.md` (14 itens mapeados). **Divergência de template declarada**: o "MUST integrate with Keycloak/Auth0" do template genérico **não** é regra deste projeto — não seguido, com a razão escrita |
| 2.1 | **ERD**: diagrama incluído (se aplicável) | ✅ **passou** (era "N/A" na R1 — **corrigido**) | §5 (`:138-149` na numeração da R1): o diagrama mermaid **existe** e é apresentado como **modelo lido** pela prova (membership, `folders`, `node_grant`/`ROOT_BASELINE`), marcado como não-alterado. O critério pede o diagrama; o diagrama está lá. Rótulo "N/A" era **auto-concedido** |
| 2.2 | **Event Registry**: eventos com Produtor/Consumidor/Payload (se aplicável) | ✅ **N/A — declarado** | §6: **nenhum** evento de domínio é publicado ou consumido; a única saída nova é linha de log. Declarar um "evento" aqui seria **inventar ciclo onde não há** — rejeitado por escrito |
| 2.3 | **Migrations**: arquivos Flyway planejados com `V{YYYYMMDD}{NNN}` | ⚠️ **não satisfeito pela letra do assert** (substância correta) | §5 + `SR-24`: **nenhuma** migration nesta onda (sem schema, sem backfill, sem `node_grant`) — fato correto, declarado em vez de omitido. **Mas o assert não tem cláusula "se aplicável"** (ao contrário de 2.1/2.2): marcar "✅ N/A" era **auto-concessão**, como a `REVIEW-SPEC.md` §5.1 apontou. O veredito honesto é: **a substância está certa; o critério, pela letra, não é satisfeito** — e isto é propriedade do assert, não defeito desta SPEC |
| 3.1 | **Invariantes de Entidade**: propriedades sempre verdadeiras | ✅ **passou, com tipo declarado por linha** (R2) | §7.1: `INV-01`..`INV-07`, cada um com **tipo** (entidade / composição / observabilidade / compatibilidade), enunciado, descrição e origem. Os quatro primeiros são de entidade/unidade; os três últimos **não** são, e agora **dizem isso** em vez de disfarçar |
| 3.2 | **Invariantes de Workflow**: regras de transição de estado | ✅ **passou** | §7.2: resolução única por contexto (sem hot-swap); rollback total por processo (sem granularidade por tenant); veto de área pessoal ativo nos dois estágios; **estado intermediário com status nomeado** (503 `ROOT_REPAIR_REQUIRED` / 404 anti-oracle) — aberto em R2 para o `SEC-04`; as três constantes que não mudam com o rollback |
| 3.3 | **Test Strategy**: unitários + integração definidos | ✅ **passou** — a ressalva material de R1 está **endereçada** (§9.3.1/§9.6/§9.7) | §9: TDD-first com ordem, caminho de arquivo e nome de classe/método por artefato; unit em `security/impl/src/test/.../permission/**`, IT em `bootstrap/src/test/.../it/**`; **a superfície de regressão agora está completa e nomeada** em §9.6 (matriz do `L1EnforcementIT` com as 3 linhas corrigidas, `DeniedResponseProjectionIT`, `AclHttpContractIT`, `NodePermissionIT`, javadocs de `AclSecuritySweepIT`/`RootFolderQuotaRateLimitIT`). **Ressalva residual declarada**: nenhum destes testes foi **executado** nesta rodada — o veredito é de plano, e a confirmação é do gate §16.2 |
| 4.1 | **Single File**: documento coeso em um único arquivo | ✅ **passou** | `SPEC.md` único; os templates de delta estão **inline** em §14 (não em arquivo separado) |
| 4.2 | **Domínio claro**: domínio afetado identificado | ✅ **passou, com divergência de template declarada** | §2: domínio = **`security`** (com uma linha em `bootstrap`; `access-control`/`document` como consumidores não alterados). O gate exemplifica "user/employee/project/team/task/workflow/kanban" — lista **legada do TaskFlow** que **não** descreve este projeto; a divergência é declarada aqui em vez de silenciada |

**Veredito do gate `spec-gate` (R2)**: **11 critérios avaliados** — **9 passaram** (§1: 3/3 · §2: 1 de 3
— 2.1 passou, 2.2 é N/A, 2.3 é ⚠️ · §3: 3/3 · §4: 2/2), **1 é N/A com razão declarada** (2.2) e **1 é
⚠️ não satisfeito pela letra do assert** (2.3, cuja substância está correta). **Nenhuma falha de
conteúdo.** Duas divergências de template seguem registradas (IdP obrigatório do template; lista de
domínios legada do TaskFlow) — declaradas, não seguidas. **Este assert é de processo**: não há gate de
runtime que o imponha (`.agents/rules/gate-contract.md` §1 — o único primitivo de deny é `gate.js`) —
e ele **não** tem critério de regressão/impacto, de traceabilidade nem de segurança de autorização:
"11/11" **nunca** foi evidência de qualidade, e é justamente por isso que o `REPROVADO` desta rodada
veio de fora do assert.

**Onde divergi do revisor (`REVIEW-SPEC.md` §5.1)**:

1. **2.1 (ERD)** — **concordo** com ele (passou, não N/A). Divergência apenas contra a minha tabela R1,
   corrigida.
2. **2.3 (Migrations)** — **concordo** com a recusa do ✅, e vou **além**: ele escreveu "⚠️ N/A por
   substância, não satisfeito pela letra"; eu **não** uso o rótulo "N/A" nem como prefixo, porque N/A
   sugere auto-permissão e o assert não a concede. Veredito: ⚠️ **não satisfeito pela letra**.
3. **3.3 (Test Strategy)** — **divirjo do rótulo, não da substância**: ele mantém "passou **com
   ressalva material**" (correto para a R1); nesta redação eu marco **✅ passou com a ressalva
   endereçada**, porque os artefatos estão nomeados e as três linhas corrigidas (§9.3.1, §9.6, §9.7),
   e declaro a ressalva **residual** como "não executado nesta rodada" — que é a ressalva de qualquer
   SPEC em P1, não uma lacuna do plano. Se o VERIFY não conseguir confirmar a superfície por execução,
   o rótulo volta a "ressalva material".
4. **3.1 (Invariantes de Entidade)** — **divirjo do tratamento**: ele "aceita a adaptação declarada"
   de `INV-05`..`INV-07` sem mudança. Eu **corrijo o requisito**, não só a redação: cada linha passa a
   carregar o **tipo** (§7.1) e `INV-05` passa a **nomear o detector correto** (a antiga redação
   atribuía a garantia ao mecanismo errado — `ATT-03`).

---

## 16. Traceability & Gates

### 16.1 Matriz de rastreabilidade (requisito × origem × prova)

| Requisito | Origem | Prova (IT/classe + caminho) |
|---|---|---|
| SR-01 | (A) ADR §2-a | `application.properties:26` · `.../it/accesscontrol/RootMemberFolderCreationIT.java` (sem override) · `.../it/security/L1StageBRollbackIT.java` `@Nested DefaultStage` |
| SR-02 | (A) ADR §2-a | `backend/security/impl/src/test/java/.../permission/PermissionCatalogStageResolutionTest.java` |
| SR-03 | (A) ADR §2-a | `PermissionCatalogStageResolutionTest.java` |
| SR-04 | (A) ADR §2-a | `PermissionCatalog.java:30` (inspeção de diff) |
| SR-05 | (A) ADR §2-b | `.../permission/PermissionCatalogTest.java` (INV-03) |
| SR-06 | (A) ADR §2-b | `PermissionCatalogTest.java` (INV-03) |
| SR-07 | (P) RF-03 · (A) §2-b, §5.1 | `.../it/accesscontrol/RootEveryoneLockoutIT.java` · `.../it/accesscontrol/AclMemberRootPersonalSecMatrixIT.java` · `.../permission/PermissionCatalogTest.java` (INV-04) · **alcance das 6 rotas de grants**: `.../it/security/L1StageBRollbackIT.java` `@Nested DefaultStage` (200 com posse / 404 sem MANAGE) |
| SR-08 | (P) RF-04 · (A) §2-c | `.../it/security/L1EnforcementIT.java` (`whenUnknownCode_then403`, probe `/l1-probe/unknown-code`) · `L1StageBRollbackIT.java` |
| SR-09 | (A) §2-c, §3.3 | `L1EnforcementIT.java` (`whenInternalEndpointWithoutHasPermission_thenFail`, `whenAllowlistedPublic_thenIgnored`) · matriz `matrix25` (`:78-107`, 27 casos, 3 linhas em `guest` após `T3-07`) |
| SR-10 | (A) ADR §2-d | `.../permission/PermissionCatalogStageLogTest.java` |
| SR-11 | (A) ADR §2-d | inspeção de diff · `.../it/accesscontrol/AclRolloutReadinessIT.java` |
| SR-12 | (P) RF-07 · (A) §2-e | `.../it/security/L1StageBRollbackIT.java` |
| SR-13 | (P) RF-01 | `.../it/accesscontrol/RootMemberFolderCreationIT.java` · `L1StageBRollbackIT.java` `@Nested DefaultStage` |
| SR-14 | (P) RF-02 | `L1StageBRollbackIT.java` `@Nested DefaultStage` (multipart `POST /internal/documents`) — **única** prova do caminho de membro: `DocumentControllerIT`/`FolderControllerIT` usam bearer **admin** e **não** exercitam `COMPANY_MEMBER` (§9.6) |
| SR-15 | (P) RF-05 · (A) §3.1-3.2 | `.../it/security/L1EnforcementIT.java` (caso reescrito com asserção **positiva** + caso negativo com override `A`, só em `@Nested`) |
| SR-16 | (P) RF-07 · (A) §3.5 | `.../it/security/L1StageBRollbackIT.java` (novo) |
| SR-17 | (A) ADR §3.6 | verificação mecânica escopada: `grep -rn "atlas.acl.l1.stage=B" backend --include='*.java'` ⇒ 2 linhas (`AclMemberRootPersonalSecMatrixIT.java:41,:44`); `…=A` ⇒ só as 4 classes admitidas |
| SR-18 | (P) RF-01 · (A) §3.6 | `.../it/accesscontrol/RootMemberFolderCreationIT.java:29` (linha removida) |
| SR-19 | (A) ADR §3.7 | inspeção de diff · `.../it/accesscontrol/RootFolderQuotaRateLimitIT.java` (asserções; javadoc corrigido por `T3-12`) · `AclRolloutReadinessIT.java` |
| SR-20 | (A) ADR §3.9 | `PermissionCatalogTest.java` (INV-03) · `L1StageBRollbackIT.java` (403 × 201) |
| SR-21 | (A) ADR §4 | `grep -rn "STAGE_B_MEMBER_WRITE" backend/*/*/src` ⇒ **1 linha antes** (`PermissionCatalog.java:24`) e **vazio depois** · `mvn compile` |
| SR-22 | (P) RF-08 | `.../it/TenantScopedRouteSweepIT.java` · `.../it/accesscontrol/TenantIsolationACLIT.java` |
| SR-23 | (P) RF-06 · (A) §3.5 | `.../it/document/PersonalFolderVetoIT.java` · `.../it/accesscontrol/AclMemberRootPersonalIT.java` |
| SR-24 | (A) ADR §5.1 | `git diff --name-only` (sem `.sql`/`dbupdate`/`web/`) · `SchemaAlignmentTest` |
| SR-25 | (A) §2-c + `SEC-04` | `.../it/security/L1StageBRollbackIT.java` `@Nested RootMissingSubState.whenMemberWritesInTenantWithoutRoot_then503AndZeroWrite` |

**Cobertura de origem** (contadas sobre os **25** requisitos de §8.2):

- **10 requisitos** trazem origem no **PRD** (`RF-xx`): SR-07, SR-08, SR-12, SR-13, SR-14, SR-15,
  SR-16, SR-18, SR-22, SR-23 — **todos os `RF-01`…`RF-08`** estão mapeados (tabela logo abaixo).
  `SR-25` **não** tem `RF` (nasceu do `SEC-04`, em R2, como contrato do estado intermediário).
- **21 requisitos** trazem origem na **interface congelada do `ADR-001`**: SR-01…SR-06 (6),
  SR-07, SR-08, SR-12, SR-15, SR-16, SR-23 (os 6 de **origem dupla** P+A), SR-09, SR-10, SR-11,
  SR-17, SR-19, SR-20, SR-21, SR-24, SR-25 (9) — 6+6+9 = 21.
- **15** são de origem **exclusiva** do ADR (SR-01…SR-06, SR-09, SR-10, SR-11, SR-17, SR-19, SR-20,
  SR-21, SR-24, SR-25); **4** são de origem **exclusiva** do PRD (SR-13, SR-14, SR-18, SR-22);
  **6** são de origem **dupla** (SR-07, SR-08, SR-12, SR-15, SR-16, SR-23) — 15+4+6 = 25.
- **Nenhum** requisito sem origem. **Nenhum** `RF-xx` do PRD sem requisito correspondente. **Nenhum**
  item de §10 (`FU-ROADMAP-04..08`) numerado como `RF-xx`.

| RF do PRD | Requisito(s) desta SPEC | Coberto? |
|---|---|---|
| RF-01 | SR-01, SR-13, SR-18 | ✅ |
| RF-02 | SR-14 | ✅ |
| RF-03 | SR-07 | ✅ |
| RF-04 | SR-08 | ✅ |
| RF-05 | SR-15 | ✅ |
| RF-06 | SR-23 | ✅ |
| RF-07 | SR-12, SR-16 | ✅ |
| RF-08 | SR-22 | ✅ |

### 16.2 Gate de conclusão desta SPEC (fase `Testing`, H6 do §5 da `workflow-rules.md`) — reescrito em R2

> **Correção (R2 — `ATT-05`, `ATT-04`, `ATT-01`, `SEC-05`)**: a primeira redação chamava esta lista de
> "H6" e **omitia** itens do H6, ignorava a **escalada por `riskPaths`** e continha dois critérios
> **falsos por construção**. A lista abaixo é o H6 do §5 da `workflow-rules.md` (fonte da verdade)
> aplicado a esta onda, com as precondições declaradas.

**A. Build e suíte**
- [ ] `JAVA_HOME=<…>/21.0.8-zulu` **explícito** + `mvn clean install -Dintegration.test.skip=false -Pintegration`
      com **0 falhas** (a prova desta onda é de **IT**). **Precondições do comando**: `JAVA_HOME` de 21
      (sem isso o enforcer de `EN-05` faz o build **falhar de propósito** — §10) **e Docker**
      (Testcontainers — a camada de integração sobe container). **Nota (errata `C-01`)**: o
      `commands.suiteFull` **já executa** os `*IT` (Failsafe ligado pelo lifecycle padrão) — a
      forma explícita acima é a mesma suíte com o profile `integration` declarado.
- [ ] `L1StageBRollbackIT` verde nos **dois** contextos, com o **detector de contexto** (§9.5 item 1) e
      a prova por mutação registrada (a suíte **falha** quando a mesma propriedade é posta nos dois
      `@Nested`).
- [ ] `L1EnforcementIT` verde: matriz com as 3 linhas em `guest` (RED-01), caso reescrito com asserção
      **positiva** e caso negativo com override `A` em `@Nested` (nunca de classe).
- [ ] `DeniedResponseProjectionIT`, `AclHttpContractIT`, `NodePermissionIT`, `AclSecuritySweepIT`,
      `RootFolderQuotaRateLimitIT` verdes com os ajustes de `T3-08`…`T3-12` (nenhuma asserção
      afrouxada; zero troca de `isForbidden()` por `is4xxClientError()`). Para `NodePermissionIT`,
      o ajuste é o pin de classe `atlas.acl.l1.stage=A` (sujeito é a negação do L1) **ou** o
      semeador de `ROOT_A` no `TestReader` com 403 pelo L2 — a escolha é declarada no SPEC e o
      resultado observado é fixado no VERIFY.
- [ ] `RootMemberFolderCreationIT` verde **sem** override.

**B. Verificações mecânicas (com o resultado esperado exato — critérios corrigidos)**
- [ ] `grep -rn "atlas.acl.l1.stage=B" backend --include='*.java'` ⇒ **antes**: 3 linhas (`RootMemberFolderCreationIT.java:29` + `AclMemberRootPersonalSecMatrixIT.java:41,44`); **depois**: **exatamente 2 linhas**, ambas em `AclMemberRootPersonalSecMatrixIT.java` (`:41`, `:44`)
      (`AclMemberRootPersonalSecMatrixIT.java:41` javadoc, `:44` anotação — justificativa em §9.3);
      `grep -rn "atlas.acl.l1.stage=A" backend --include='*.java'` ⇒ **4** classes admitidas por padrão
      (`L1StageBRollbackIT @Nested StageAOverride`, `L1EnforcementIT` caso negativo, `DeniedResponseProjectionIT`,
      `AclHttpContractIT`), ou **5** se a opção (a) de `T3-10` for escolhida para `NodePermissionIT`
      (pin de classe). A escolha e a contagem resultante são fixadas no VERIFY (`SR-17`). **Escopado em
      `--include='*.java'`** para não capturar `target/**` nem binários.
- [ ] `grep -rn "STAGE_B_MEMBER_WRITE" backend/*/*/src` ⇒ **vazio** (antes: **só** a declaração em
      `PermissionCatalog.java:24`; **cláusula de contenção do ADR §4 não acionada**) e `mvn compile` limpo.
- [ ] Linha de log de boot capturada e afirmada (ou o limite declarado no VERIFY, com a conferência no
      boot do harness) — com o campo `stage=(A|B)`, nunca a mensagem inteira.
- [ ] **`SEC-05`** — nenhuma rota nova contém `stage` e nenhum handler ecoa a propriedade:
      `grep -rn "atlas.acl.l1.stage" backend/*/*/src/main --include='*.java' | grep -v 'PermissionCatalog.java'` ⇒
      **vazio** (escopo de produção; os overrides de teste em `T3-08`/`T3-09`/`T3-10` são ocorrências
      esperadas e declaradas por `SR-17`, não contam como violação); `grep -rn "l1.stage" backend/*/*/src/main/java/**/web/**` ⇒
      **vazio**.

**C. Segurança (`.agents/rules/security-standard.md` — régua criada nesta rodada, §4 desta SPEC)**
- [ ] Item **1** (autorização server-side): matriz `PermissionCatalogTest` (INV-03/INV-04) verde; nenhum
      `@HasPermission` removido/afrouxado no diff; `L1EnforcementIT` sweep verde.
- [ ] Item **10** (segredos fora de código/log/URL/resposta): a linha de log nova e o corpo do 503
      (`ROOT_REPAIR_REQUIRED`/`ROOT_MISSING`) **não** carregam segredo, PII ou detalhe interno — asserido
      por `T2-01(e)` e pelo caso `RootMissingSubState`.
- [ ] Itens **12** e **13** (dependências / superfície operacional): **zero** dependência nova e **zero**
      superfície nova — inspeção de diff (`pom.xml`, `application.properties` além da linha 26).
- [ ] Itens **2/11** (multi-tenant/anti-oracle e volume): `TenantIsolationACLIT` e
      `TenantScopedRouteSweepIT` verdes; **limite declarado** sobre quota no caminho de membro (§12.4 —
      declarar, não afirmar cobertura).
- [ ] **Desvios de segurança do inventário** (D-13/D-14): **não** são critério desta SPEC — saíram para
      o ciclo de bugfix `.spec/bugs/security-login-hardening/` (§12.5, R3). Nada de log de segurança na
      falha de login nem de resposta genérica na cadeia de login é exigido, provado ou declarado coberto
      aqui.

**D. H6 restante e governança de harness (o que a primeira redação omitia)**
- [ ] **H4 — avaliação contínua**: telas/regras/lógica/performance avaliadas e achados classificados
      (`P1` → `.spec/bugs/`, `P2`/`P3` → `.spec/tech-debts/`/`.spec/roadmap/`), com o limite de
      frontend declarado (§12.4).
- [ ] **H5.2 — Brain**: `brain_store` das lições da onda executado (`regras`/`estudos`/`sessoes`).
- [ ] **H5.1 — encerramento**: portas de `infra.ports` livres e processos finalizados **por PID**
      (`lsof -ti :PORT` → `ps -o pid,command` → `kill`), **nunca** `pkill -f`; evidência no relatório.
- [ ] **`workflow-state.json`**: `harness_status: "passed"` e `code_review_status: "passed"`
      registrados pelo dono do bloco (esta SPEC **não** escreve no arquivo).
- [ ] **Escalada por `riskPaths` (R2)**: esta mudança toca `backend/security/impl/**` — **(R3)** o
      segundo path que a R2 citava, `backend/identity/impl/**` (auth), **saiu** desta SPEC com o ciclo
      de bugfix dos dois desvios de segurança — `riskPaths = ["**/security/**", "**/auth/**"]` com
      `escalateOnRisk.e2eGreenfield = "enforce"` e `evidenceScenario = "required"`
      (`harness.config.json:43-50`). Portanto: **E2E de ponta a ponta do fluxo do membro executado**
      (subir backend/frontend, WIPE + re-cadastro, DevTools: Network sem 4xx/5xx indevido, Console sem
      `[ERROR]`, screenshots em `.spec/l1-stage-b-default/harness/`), **ou** **waiver explícito** do
      dono registrado no VERIFY — **silêncio não é waiver**.
- [ ] **Zero 🔴** no `code-reviewer` (e 🟡 corrigidos ou justificados).
- [ ] Os **cinco** itens de §10 (`FU-ROADMAP-04..08`) fechados com o critério
      de pronto de §10.1 verificado — com o trailer `Harness-Gate-Change` nos commits que tocam
      `protectedPaths`.
- [ ] `OP-1`, `OP-2`, `OP-3` fechados com a resolução prescrita **ou** declarados como limite no VERIFY;
      e as **duas divergências** de §12.5 (DIV-1 e DIV-2) **ratificadas** ou declaradas como pendentes.

### 16.3 O que esta SPEC **não** faz

- Não cria `PLAN.md` nem `TASKS.md` (próximo modo; o portão P1→P2 vem antes).
- Não escreve código, teste, migration, `pom` ou qualquer arquivo em `backend/`, `frontend/` ou `.opencode/`.
- Não altera PRD, RESEARCH, ADR, roadmap, `workflow-state.json` ou `.agents/**`.
- Não reabre a decisão: onde o `ADR-001` decidiu, esta SPEC **prescreve**; onde ele não decidiu, esta
  SPEC **não** decide (e diz isso).

---

## 17. Resposta às revisões independentes (R2) — achado × o que mudou × onde

> **Fonte**: `REVIEW-SPEC.md` (**REPROVADO** — 🔴2/🟡6/🟢3) e `REVIEW-SECURITY.md` (**APROVADO COM
> RESSALVAS** — 0🔴/4🟡/1🟢), ambos desta pasta. **Nenhum dos dois relatórios foi alterado.** Todo
> achado tem uma linha — inclusive os 🟢. Onde o achado **não** procede, está dito com a evidência.
>
> **Revisão R3 (esta rodada)**: além da R2, a SPEC foi corrigida para **devolver o escopo ao
> congelado** — os dois desvios de segurança (D-13/D-14) saíram para ciclo de bugfix próprio (ver o
> cabeçalho, §12.5 e §17.3). **Nenhum achado da R2 foi revertido por isso**: as correções de
> `RED-01`/`RED-02`, `SEC-01`..`SEC-05`, `OP-2`/`OP-3`, `ATT-01`..`ATT-06`, a tabela de asserts e o
> `SR-25` permanecem como a R2 os deixou.

### 17.1 `REVIEW-SPEC.md`

| Achado | O que mudou no texto | Onde |
|---|---|---|
| 🔴 **RED-01** — a matriz do `L1EnforcementIT` quebra (3 linhas com `member`) e a SPEC dizia "nenhuma alteração de expectativa" | **A afirmação falsa saiu.** Solução **escolhida (a)**: as 3 linhas (`:95,:96,:99`) passam a usar **`guest`** (papel sem o código em qualquer estágio), **sem mudar a asserção** (403 + `$.status=403`); a matriz passa a ser **invariante ao estágio** nos 27 códigos; a negação do membro sob `A` fica provada em `T3-04` + `@Nested StageAOverride`. Justificativa contra as alternativas (b)/(c) registrada | **§9.7** (novo, com a justificativa), **§9.3.1 `T3-07`**, **§9.6** (linha `L1EnforcementIT`), **§16.2 A** |
| 🔴 **RED-02** — a superfície de regressão omite ITs que quebram | **Tabela de regressão refeita** com caminho completo e ação por artefato; os dois ITs entraram com o ajuste exigido: `DeniedResponseProjectionIT` e `AclHttpContractIT` recebem `@TestPropertySource("atlas.acl.l1.stage=A")` **de classe** (o sujeito deles **é** o 403 do L1), com proibição explícita de afrouxar para `is4xxClientError()`. Inclui ainda `NodePermissionIT` (rótulo falso), os javadocs de `AclSecuritySweepIT` e `RootFolderQuotaRateLimitIT`, e a prova do par 404×403 | **§9.6**, **§9.3.1 `T3-08`/`T3-09`/`T3-10`/`T3-11`/`T3-12`**, **§9.5 item 3** (par de proveniência), **`SR-17`** |
| 🟡 **ATT-01a** — `grep "STAGE_B_MEMBER_WRITE"` "vazio antes" é falso | Critério corrigido: **exatamente 1 linha antes** (a própria declaração em `PermissionCatalog.java:24`) e **vazio depois**; nada mais em `backend/**/*.java`; e **cláusula de contenção do ADR §4 declarada como NÃO acionada** (a única ocorrência em código é a declaração) | **`SR-21`**, **§16.2 B**, **§9.1 `T1-04`** |
| 🟡 **ATT-01b** — `grep "atlas.acl.l1.stage=B"` retorna também javadoc e binários de `target/` | Critério **escopado** (`--include='*.java'`) com resultado **exato**: 2 linhas em `AclMemberRootPersonalSecMatrixIT.java` (`:41` javadoc, `:44` anotação — exceção declarada) + conjunto fechado de overrides `A` admitidos | **`SR-17`**, **§9.6**, **§16.2 B** |
| 🟡 **ATT-02** — premissa de `OP-2` falsa (o token **tem** `company_id`) | **`OP-2` reescrito** sobre a evidência correta (`JwtProvider.java:95`; `TenantContextInterceptor.java:47-49` aprovam) e a pergunta "o problema ainda existe de outra forma?" respondida: **sim** — o que falta é **fixture de nó**, não tenant, e é por isso que a matriz inteira precisa do papel que falha **no L1** (a correção `guest`). Acrescentada a exigência de **ratificação** da divergência do ADR §3.1 | **§12.2** (reescrito), **§9.7**, **§12.5 DIV-1/DIV-2** |
| 🟡 **ATT-03** — o "detector" de `OP-3` não detecta | **Detector substituído**: asserção **positiva** do estágio resolvido por contexto (`catalog.stage()` = `B` no default, `A` no override) **mais** efeito de código sensível (`grantsRole("FOLDER_WRITE","COMPANY_MEMBER")` = `true`×`false`), com valores esperados **diferentes** nos dois contextos; inclui **prova por mutação** (a suíte tem de ficar vermelha com a mesma propriedade nos dois `@Nested`). A leitura do baseline passou a ser rotulada como garantia **negativa** | **§12.3** (reescrito), **§9.5 item 1**, **§7.1 `INV-05`**, **§16.2 A** |
| 🟡 **ATT-04** — `EN-05` torna a contraprova falha nesta máquina sem precondição declarada | Precondição declarada **onde importa**: `JAVA_HOME=<…>/21.0.8-zulu` como parte do critério de suíte; e registrado que o selo **não** muda (só o ambiente do operador) | **§10 `EN-05`** (bullet novo), **§16.2 A**, **§10 cabeçalho** |
| 🟡 **ATT-05** — §16.2 alega H6, omite itens do H6 e ignora a escalada por `riskPaths` | §16.2 **reescrito em quatro blocos**: build/suíte, verificações mecânicas, itens do `security-standard.md`, e **H6 restante + governança** (H4, H5.1/H5.2, `harness_status`/`code_review_status`) **com a escalada de E2E por `riskPaths`** e a exigência de **waiver explícito** se o dono não executar (silêncio ≠ waiver) | **§16.2 D**, **§12.4** (linha nova sobre `riskPaths`) |
| 🟡 **ATT-06a** — metade do critério de `EN-04` não é verificável no repo | Critério **separado em dois**: (1) verificável pelo SDD (JSON + relatório do Failsafe + trailer) e (2) verificável **só pelo operador** (selo vigente), declarado como precondição de rollout — nunca como "verificado" por quem não pode executar. **Errata `C-01`**: o critério (1) muda de forma — o Failsafe **já roda** os `*IT` no comando selado, então a verificação passa a ser a **leitura dos dois `pom.xml`** + a contagem de XML em `failsafe-reports/` | **§10 `EN-04`**, **§10.1** (linha `FU-ROADMAP-07`) |
| 🟡 **ATT-06b** — `EN-01`/`EN-04` escrevem em `protectedPaths` sem exigir o trailer no §10 | Aviso da exigência do trailer `Harness-Gate-Change` **no cabeçalho do §10** (não só em §14.8) | **§10 cabeçalho**, **§10.1** |
| 🟢 **SUG-01** — `AclSecuritySweepIT` descrito como "todo 403 de ACL" | Rótulo corrigido: é sweep anti-PII/anti-oracle do conjunto `{400,401,403,404,409,422,503}` (`:97-100`), e a SPEC agora declara que **7 recusas trocam de camada** (4 de `folders.*`, 3 de `documents.*`) | **§4** (bullet anti-oracle), **§9.6** |
| 🟢 **SUG-02** — citação errada do precedente `ListAppender` (`:7-9,40-42` são imports/javadoc) | Uso real citado: **`:86-89`** (bind/attach) e **`:109-112`** (detach/stop), sem faixa enganosa | **§9.3 `T3-03`**, **§9.6** |
| 🟢 **SUG-03** — `T1-04` com reticências; classes sem caminho em §9.6; `matrix25` com 27 casos não registrado | Caminho completo em `T1-04`; §9.6 com caminho por classe; **27 casos** declarados e o nome legado registrado (não renomeado, para não inflar o diff) | **§9.1 `T1-04`**, **§9.6**, **§9.3.1** |
| §5.1 divergências de assert (2.1 / 2.3 / 3.3) | Tabela §15 refeita: 2.1 = **passou** (o mermaid existe); 2.3 = **⚠️ não satisfeito pela letra** (o assert não tem cláusula "se aplicável"); 3.3 = **passou** com a ressalva de R1 **endereçada** e ressalva **residual** de execução declarada | **§15** (tabela + bloco de divergências) |
| §8.1 divergência do ADR (2xx/201) e §9 três pontos abertos | Divergências de ADR passam a ter **seção própria de ratificação**; `OP-2`/`OP-3` reescritos | **§12.5**, **§12.2**, **§12.3** |
| §11.2 — não verificado se `DocumentControllerIT`/`FolderControllerIT` exercitam upload por membro | **Verificado nesta rodada**: **zero** ocorrências de `COMPANY_MEMBER`/`member(` nos dois arquivos (usam o bearer **admin** padrão de `AbstractIT:115-119`). A "regressão de membro" que `SR-14` sugeria **não existe**; o texto passou a dizer que a prova do membro é só o IT novo | **§9.6** (nota de precisão), **`SR-14`**, **§16.1** |
| §11.4 — delta specs fora de `.spec/**` não revalidados | Declarado como **limite**: conferência de autor, não de terceiro; revalidação é do VERIFY | **§14 cabeçalho**, **§12.4** |
| §11.8 — não validado se remover a constante quebra algo por reflexão/string | `grep` independente do revisor confirma **uma** ocorrência (a declaração) e nenhum teste a referencia; cláusula de contenção registrada como **não acionada** | **`SR-21`**, **§16.2 B** |

### 17.2 `REVIEW-SECURITY.md`

| Achado | O que mudou no texto | Onde |
|---|---|---|
| 🟡 **SEC-01** — as 6 rotas de gestão de ACL passam a ser alcançáveis e a SPEC dizia "nunca de gestão" | **Afirmação falsa removida.** As 6 rotas estão **nomeadas** (com arquivo:linha), o guard que permanece é **`AclManageGuard` (L2 `MANAGE`)**, o aceite está **argumentado** (não há escalação acima do L2; `MANAGE` é a semântica do nível; vetos de área pessoal intactos; ADR-024 não violado) e a aceitação tem **condição de prova** (200 com posse / 404-403 sem MANAGE). Registrado também o caminho "se inaceitável" (código novo não sensível ao estágio ⇒ **ADR novo**), sem inventar requisito | **§3** (matriz + bloco "Alcance declarado"), **`SR-07`**, **§13 item 2**, **§9.5 item 3**, **§14.1 delta** |
| 🟡 **SEC-02** — mascaramento: 7 recusas trocam de camada (4 de `folders.*`, 3 de `documents.*`) e seguem verdes; 2 ITs irmãos quebram | (a) javadoc `:186-190` passa a declarar a camada **por estágio** (`T3-11`); (b) `DeniedResponseProjectionIT` e `AclHttpContractIT` **pinados em `A`** (`T3-08`/`T3-09`); (c) **asserção de proveniência** prescrita: mesma rota, dois estágios, 404 (L2) × 403 (L1) no IT novo — a troca de camada deixa de ser silenciosa | **§9.6**, **§9.3.1 `T3-08`/`T3-09`/`T3-11`**, **§9.5 item 3**, **§4** |
| 🟡 **SEC-03** — `T3-04` pode rebaixar a classe para `A`; detector negativo insuficiente | **Proibição explícita** de `@TestPropertySource` **de classe** no `L1EnforcementIT` (o efeito é descrito: 403 volta, `@DisplayName` vira mentira com suíte verde, probe de código desconhecido mascara o alarme); **asserção positiva** substitui o detector negativo (corpo ≠ literal de deny de `PermissionInterceptor.java:95`; status observado ≠ 403; proibido pinar 403); `ListAppender` rebaixado a evidência **complementar** | **§9.3 `T3-03`/`T3-04`**, **§9.5** (nota final), **§12.2** |
| 🟡 **SEC-04** — estado intermediário fecha em **503** (não 403/404) e não tinha caso no §9 | Status **declarado** (`503 ROOT_REPAIR_REQUIRED / ROOT_MISSING`; 404 para raiz sem grant; 503 para enforcement indisponível) com arquivo:linha; **caso novo** no IT (`@Nested RootMissingSubState`), com asserções de `code`/`reason`/`status` **e zero escrita** (contagens antes/depois); contrato virou requisito próprio | **§4**, **§7.2**, **`SR-25`**, **§9.5 item 5**, **§16.1** |
| 🟢 **SEC-05** — nada prova que o valor do estágio não vaza em resposta | Item de gate novo, por comando: nenhuma rota nova contém `stage`, nenhum handler ecoa a propriedade | **§16.2 B** |
| §8.9 — `security-standard.md` "não existe" | **Derrubado pela evidência**: o arquivo foi criado nesta rodada (717 linhas, 14 itens). A afirmação "não existe" **saiu** da SPEC, a régua passou a ser **aplicada** e o mapeamento dos 14 itens está na seção de segurança | **§4** (tabela de itens), **§12.4** (linha corrigida), **§16.2 C** |
| §8.1–8.8 (limites do revisor: nada executado, frontend e dados não avaliados) | Não são achados contra a SPEC, mas **entram como limites declarados**: nenhum teste foi executado (confirmação é do §16.2), frontend não avaliado (o 503 novo na UI é débito declarado), quota no caminho de membro não coberta por IT | **§12.4**, **§16.2 A/D** |

### 17.3 Itens desta revisão que **não** vêm de nenhum dos dois relatórios (declarados como tais)

| Item | Por que entrou | Onde |
|---|---|---|
| **Escopo devolvido ao congelado (R3)** — os dois desvios de segurança (D-13/D-14) **saíram** desta SPEC | **Decisão do usuário**: os dois são **defeitos de segurança** e vão para o ciclo de bugfix `.spec/bugs/security-login-hardening/` (`workflow-rules.md` §4); mantê-los aqui exigiria requisito que **excede** o `ADR-001`, que é a mesma classe de defeito reprovada em `SEC-01` | **§2**, **§4**, **§10**, **§12.5**, **§13**, **§16.2** |
| `T3-12` — javadoc stale de `RootFolderQuotaRateLimitIT` ("default `A`") | Achado desta redação (não estava nos relatórios): a cláusula fica falsa após a virada | **§9.3.1 `T3-12`**, **`SR-19`**, **§9.6** |
| `SR-25` — contrato do estado intermediário | Consequência técnica do `SEC-04`: sem requisito próprio, o teste novo ficaria órfão | **§8.2**, **§16.1** |
| `§9.7` — justificativa da escolha `guest` | A revisão pediu "decida e escreva qual e por quê", com o não-aceitável nomeado | **§9.7** |
