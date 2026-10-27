# VERIFY — `l1-stage-b-default` (onda 0, C-01 + C-02)

> Modo: `sdd-compiler` → `verify`. Gate: `.agents/skills/sdd-compiler/asserts/verify-gate.md`.
> Data: **2026-10-26**. Fase canônica: `Testing` (mapa V17: `verify` ocorre em `Testing`).
> Insumos: `SPEC.md`, `PLAN.md`, `TASKS.md` (§2.1 reconciliação), `harness/l1-stage-b-default.json`,
> `workflow-state.json` (`l1_stage_b_p1/p2/p3/harness`, `l1_stage_b_security_verify_p45`).
>
> **Regra de leitura deste documento:** toda afirmação abaixo ou cita comando + saída, ou é marcada
> `NÃO VERIFICADO`. Nada é herdado como se fosse medido aqui; quando a evidência vem de outra fase,
> ela é nomeada como tal.

---

## Resultado das 3 dimensões

| Dimensão | Veredito | Base |
|---|---|---|
| 1. **Completude** | ✅ **APROVADO** (com observação declarada) | 20/20 tasks `Done (G1\|G2\|G3)`; DoD 104/125 com os 21 restantes declarados e classificados abaixo |
| 2. **Corretude** | ✅ **APROVADO** | build limpo (exit 0); 2929 testes, 0 falha; RF-01..RF-08 com prova nomeada; isolamento de tenant coberto |
| 3. **Coerência** | ✅ **APROVADO** | ADR-001 refletido (config, não código); sem vazamento de camada; convenções respeitadas |

**VERIFY STATUS: APPROVED ✅** — nenhum dos bloqueadores absolutos do gate está presente.

---

## Dimensão 1 — Completude

### 1.1 Tasks 100% — ✅

`TASKS.md` §2: **20/20** em `Done (G1)`, `Done (G2)` ou `Done (G3)`, cada uma com prova de arquivo na
§2.1 (conferida em 2026-10-26 por `grep`/leitura, não inferida do registro).

Gate por fase, do `workflow-state.json`:

| Fase | Tasks | Gate | Suíte |
|---|---|---|---|
| P1 | BE-01..BE-06 | G1 PASS (review `APPROVED`, 0 crítico) | `security/impl` 123 testes, 0 falha |
| P2 | BE-07..BE-15 | G2 PASS (review `APPROVED`, 0 crítico) | `bootstrap` 120/120 + `security` 61/61 |
| P3 | BE-16..BE-20 | G3 PASS (review `APPROVED` após 2 loops) | `mvn clean install` BUILD SUCCESS, 838 ITs / 104 classes |

### 1.2 Checkboxes de DoD — 104/125, com os 21 restantes declarados

`grep -c '\[x\]'` = **104**; `grep -c '\[ \]'` = **21**. O que ficou aberto, e por quê:

| Item aberto | Qtd | Motivo |
|---|---|---|
| "Test file created before implementation file" / "…before any production edit" | 20 | **Ordem TDD** é proveniência, não estado final. Não há granularidade de commit para provar a ordem (o ciclo está inteiro no working tree, sem commit intermediário) e nenhum artefato registra o instante do vermelho. Não é atestado; fica **declarado não-verificável**. |
| BE-20 "Validation on JDK 21 and JDK 25" | 1 | JDK 21 **medido** (`BUILD SUCCESS` com `JAVA_HOME=…/21.0.8-zulu`, `harness.config.json` e `.sdkmanrc`). JDK 25 **não re-medido neste ciclo** — a afirmação "o build falha de propósito com o JDK 25" é de ciclo anterior e não foi reproduzida aqui. |

Os 104 marcados são os três itens verificáveis em bloco, cada um com fato medido:

| Item | Verificação executada em 2026-10-26 |
|---|---|
| "Tests passing and covering the Failure Mode" | suíte completa do ciclo: **1159 unit + 838 IT + 932 frontend = 2929, 0 falha / 0 skip** (`harness/l1-stage-b-default.json`), re-execução parcial pelo revisor de segurança: 36 ITs + 76 unit verdes |
| "No TODOs pending" | `grep -rn 'TODO\|FIXME\|HACK'` nos 14 arquivos do ciclo (3 de produção + 11 de teste) ⇒ **zero ocorrências** |
| "Code implemented in the exact layer directory specified" | todos os caminhos **completos** citados nas tasks existem no disco (`for p in …; do [ -e "$p" ]`); as linhas abreviadas com `...` foram conferidas por caminho real |

### 1.3 Sem tasks puladas — ✅

Nenhuma task `N/A`. Os dois desvios do PLAN estão declarados e autorizados:
`L1StageAOverrideIT` **top-level** em vez de `@Nested` (fallback da `SPEC §9.5`) e a **11ª refusal**
(L1 anchor) no `AclSecuritySweepIT`.

### 1.4 Cenários BDD cobertos — ✅

Cada task traz 3 cenários (Sucesso / Falha / Borda) e o DoD correspondente. A cobertura do **modo de
falha** é o item "Tests passing and covering the Failure Mode", marcado com a suíte verde acima.

---

## Dimensão 2 — Corretude

### 2.1 Build limpo — ✅

`mvn clean install` de `backend/` com `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu`:
**exit 0**, `BUILD SUCCESS` (05:57), `sha256` do log em `harness/l1-stage-b-default.json`.
`npm run build` de `frontend/`: **exit 0**, 0 erros TypeScript.

### 2.2 Testes passando — ✅

| Camada | Executados | Falhas | Erros | Skips |
|---|---|---|---|---|
| Unit (Surefire, 120 classes / 18 módulos) | 1159 | 0 | 0 | 0 |
| Integração (Failsafe, 104 classes + 5 grupos `@Nested` em `bootstrap`) | 838 | 0 | 0 | 0 |
| Frontend (Vitest, 100 arquivos) | 932 | 0 | 0 | 0 |

> **Correção de procedência feita nesta fase:** `harness/h1-counts.json` dizia `it.tests = 835` sem
> declarar o método. Autoridade é o **sumário do Failsafe** (`h1-suite-full.log:6414` →
> `Tests run: 838`); 835 é a **soma dos XMLs**, que deduplica 3 nomes repetidos em
> `L1StageBRollbackIT` (18 executados / 15 nomes). O campo passou a `838` com `xmlSum: 835` e
> `countsNote` explicando — correção de evidência **com proveniência**, não troca de número.

### 2.3 Cobertura mínima — `NÃO VERIFICADO` (declarado, não bloqueante)

O gate pede Service ≥ 80% / Domain ≥ 90%. **Não é medível neste repositório:**
`backend/dependencies/pom.xml:24` declara `<jacoco.version>0.8.12</jacoco.version>`, mas
`grep -rn 'jacoco-maven-plugin' backend --include='pom.xml'` ⇒ **nenhuma ocorrência** e
`target/site/jacoco/` não existe após o build. Declarar percentual seria inventá-lo.
**Dívida correlata, já aberta:** `D-15` (`security-standard.md` §5) — ausência de tooling de auditoria.

### 2.4 Requisitos funcionais RF-01..RF-08 — todos com prova nomeada

| RF | Exigência (PRD `prd-habilitacao-acl-l1`) | Prova | Veredito |
|---|---|---|---|
| RF-01 | Membro ativo cria pasta na raiz ⇒ 2xx sob o default | `RootMemberFolderCreationIT` **sem** `@TestPropertySource` (`grep l1.stage` ⇒ vazio) + H3: `qa-h3-01-drive-root-member` / 201 na UI | ✅ |
| RF-02 | Membro sobe documento em pasta com escrita L2 ⇒ 2xx | H3: `qa-h3-03-member-document-created` (201 na UI, `POST /internal/documents` multipart) | ✅ |
| RF-03 | Membro **não** obtém `MANAGE`; gestão segue 403/404 | `PermissionCatalogTest` (61 testes, executados pelo revisor): 18 códigos de gestão negados nos **dois** estágios; `AclManageGuard:62-75`; H3 `member-put-perms-admin.json` = `404 {"message":"Resource not found"}` | ✅ |
| RF-04 | Código desconhecido ⇒ 403 nos dois estágios (fail-closed) | `L1EnforcementIT` probe `/l1-probe/unknown-code` + `L1StageBRollbackIT` asserção nos dois contextos (18 testes verdes pelo revisor) | ✅ |
| RF-05 | `L1EnforcementIT` deixa de esperar 403 para `FOLDER_WRITE` | `L1EnforcementIT:141` (READ sob B → 404 do serviço, não 403 do L1) e `:241` (FOLDER_WRITE sob B → **400** de validação, não 403 do L1) | ✅ |
| RF-06 | Área pessoal: não-dono recusado, 404 anti-oracle | `AclMemberRootPersonalSecMatrixIT` SEC-MR-03 (dono 403 / terceiro 404) e SEC-MR-04 (herança 422), executados pelo revisor | ✅ |
| RF-07 | Rollback `ATLAS_ACL_L1_STAGE=A` ⇒ 403, sem deploy | `L1StageBRollbackIT` (18 testes): `DefaultStage` 201 × `StageAOverride` 403, com a linha `node_grant` do baseline **idêntica** nos dois contextos | ✅ |
| RF-08 | Isolamento por tenant inalterado | SEC-MR-09 (cross-tenant ⇒ 404 genérico) executado pelo revisor; `TenantIsolationACLIT` / `TenantScopedRouteSweepIT` **dentro** dos 838 ITs do H1 (2026-10-22) — não re-executados pelo revisor | ✅ |

### 2.5 RBAC — ✅

`MANAGE` **não** é código de catálogo (é nível 4 do L2). O delta A→B do membro é **exatamente**
`{FOLDER_WRITE, FOLDER_MOVE, DOCUMENT_WRITE}` — provado por
`PermissionCatalogTest.whenBothStages_thenSensitiveDeltaIsExactlyThreeCodes` e pelo caso reverso
(`whenOtherCodes_thenGrantsIdenticalAcrossStages`). Nenhuma rota de gestão de grants é alcançável
sem `MANAGE` no nó.

### 2.6 Multi-tenancy — ✅

Toda leitura de nó é `findByIdAndCompany` (`FolderServiceImpl:627-634`); a resolução de ACL carrega
`subject.companyId()`; `AclManageGuard.requireManage` responde 404 quando `existsInOtherCompany`
(SQL parametrizado, `NodeGrantRepository:92-103`); corpos 404 são o **mesmo literal** nos dois casos.
**Nenhuma query nova** neste ciclo.

---

## Dimensão 3 — Coerência

### 3.1 ADRs refletidos — ✅

`ADR-001` (congelado) exige: **configuração, não código**; sem deploy; rollback por ambiente com restart.
O diff de produção prova a tese **literalmente**:

- `application.properties:26` — 1 linha;
- `PermissionCatalog.java` — 8 adições / 4 remoções: remoção da constante morta `STAGE_B_MEMBER_WRITE`
  e a linha de boot log. **Nenhum caminho de autorização novo.**

`INV-07` ("o artefato é o mesmo nos dois modos") é satisfeito por construção: o jar não muda entre A e B.

### 3.2 Sem vazamento de camada — ✅

Os 3 arquivos de produção do ciclo estão nas camadas corretas: `bootstrap` (config),
`security/impl` (catálogo L1), reactor `pom.xml` (build). Nenhuma dependência `impl → impl` nova; nenhum
DTO/entidade exposto; zero alteração em `web/` e em `frontend/`.

### 3.3 Naming e padrões — ✅

`grep 'lombok\|@Autowired'` nos arquivos de produção do ciclo ⇒ **zero**. Injeção por construtor
(`@Value` no construtor de `PermissionCatalog`). Logger via `LoggerFactory` (SLF4J). Log novo não
carrega segredo nem PII — loga `property` + `stage`.

### 3.4 Frontend DevTools — `N/A` nesta fase (com prova de origem)

O ciclo **não altera** `frontend/` (`git status frontend/` ⇒ 0 arquivos). O H3 foi executado no P7 por
`qa-engineer` em Chrome real + backend + PostgreSQL: membro cria pasta **201**, sobe documento **201**,
rollback `A→403`/`B→201`; 32 xhr (28×2xx, 4×4xx injetados, **zero 5xx**); console **0 erro de app**;
i18n pt-BR; 7 screenshots em `.spec/backend/l1-stage-b-default/harness/`. Não re-executado nesta fase.

---

## Observações (não bloqueadoras)

1. **D-13 ampliou de superfície** (Fase 4.5): 10 recusas migraram de L1-logado (`PermissionInterceptor:96-97`)
   para L2-não-logado (`AclManageGuard:74` → `NodeAccessDeniedException` sem handler/log). Registrado como
   `TD-SEC-D13-L2` (P2) em `.spec/tech-debts/l1-stage-b-default-security/TASKS.md`.
2. **Sem IT que leve um membro a 429** na raiz (`TD-SEC-RATE-MEMBER-IT`, P2): o guard existe e é
   subject-agnóstico (`FolderServiceImpl:187`), mas só é exercitado com token admin.
3. **Divergência da Fase 1 ainda não declarada aqui até agora** — `REVIEW-SPEC` RED-01/RED-02 apontaram que a
   matriz do `L1EnforcementIT` **quebraria** sob B, ao contrário do que a SPEC §:425 afirmava. Resolvido em
   BE-09 (matriz reescrita, `:141`/`:241`). A afirmação da SPEC foi corrigida pelo desvio, não por emenda textual.
4. **Item 7 (TLS) e item 12 (CVE) da Fase 4.5 = `not verifiable`**: sem perfil de produção e sem tooling de
   auditoria. O veredito de segurança é **`partial` com 0 bloqueio**, nunca `pass`.
5. **`security-standard.md` §5 `D-13`** ainda não contém a nota da extensão L2 — está no débito, não na régua.
6. **Drift corrigido nesta fase:** `security-standard.md:32` citava `PermissionCatalog.java:84-131`; a matriz
   está em `:88-135` após o log novo e a remoção da constante morta.

---

## Pendências para o Archive

| # | Pendência | Dono |
|---|---|---|
| 1 | **Commit** do ciclo (working tree suja) com trailer `Harness-Gate-Change` — toca `.agents/rules/**`, path protegido | humano |
| 2 | Delta Specs do `SPEC.md` → `.agents/rules/` / `AGENTS.md` (o ciclo já re-baselinou os docs à mão em BE-16..18; conferir se falta delta) | orquestrador + `sdd-compiler` |
| 3 | Mover `.spec/backend/l1-stage-b-default/` → `.spec/archive/20261026-l1-stage-b-default/` | orquestrador |
| 4 | `TD-SEC-D13-L2` e `TD-SEC-RATE-MEMBER-IT` — permanecem abertos; **não bloqueiam** archive | developer-engineer (ciclo próprio) |

---

## Veredito

```
VERIFY STATUS: APPROVED ✅

Dimensões: Completude ✅ | Corretude ✅ | Coerência ✅
Bloqueadores absolutos: 0/4 (build ✅, testes ✅, RF sem implementação: nenhum, vazamento de tenant: nenhum)
Declarado não-verificado: cobertura JaCoCo (3.2.3), ordem TDD de 20 tasks, validação em JDK 25,
                          TLS/HSTS (item 7), CVE/alcançabilidade (item 12)
Observações: 6 (nenhuma bloqueante)
Security Verify (Fase 4.5): partial, 0 falhas bloqueantes, recomendação proceed
```
