# P9 / B9.3 — Production Readiness Approval (sem deploy)

> ⚠️ **NOTA DE LOCALIZAÇÃO (conflito de gate declarado).** O contrato do batch
> pediu `.spec/backend/acl-secure-by-default/evidence/p9/production-readiness.md`.
> O gate deste repositório **nega** escrita de `qa-engineer` fora de `harness/`
> (`.opencode/plugins/gate.js:447` → `qa-scope-violation`; `harness.config.json`
> `evidence.path = "harness/"`). O arquivo foi escrito no **caminho permitido
> canônico** (`harness/`). Exceção explícita para `.spec/.../evidence/p9/` exige
> decisão do orquestrador — ver §10.

> Feature: `acl-secure-by-default` · Batch: **B9.3** (Release/Readiness) ·
> Stop gate **G9C**.
> Owner: **qa-engineer** · Date: 2026-10-14 · HEAD `35281d8`
> (`35281d8ba7e72ab858f7263eb9447b4b9ec13d9a`).
> Microtasks: `MT-B9.3-01` (suíte/review/H1-H5) · `MT-B9.3-02`
> (topologia/owners/freeze/maintenance/incident) · `MT-B9.3-03`
> (snapshot/restore/compensação + no-flag-removal) · `MT-B9.3-04` (assinar
> readiness; NÃO executar D0).
>
> **ZERO deploy, ZERO D0–D4, ZERO remoção/ativação de flag, ZERO migration nova
> ou editada, ZERO alteração de código/config de runtime/frontend.** Este batch
> **assina readiness apenas**. Nenhum stage, commit ou descarte. Flag
> `atlas.acl.enforcement.enabled` intacta.
>
> Contrato: `TASKS.md` §7 P9 B9.3 (linhas 1262-1290). Execução de D0–D4
> (`TASKS.md` §8, linhas 1292+) permanece **separada** e **fora deste batch**.

---

## 0. Declaração de escopo e método

| Item | Valor |
|---|---|
| Branch | `master` |
| HEAD | `35281d8ba7e72ab858f7263eb9447b4b9ec13d9a` (`35281d8`) |
| Evidence de B9.1 (bundle) | `.spec/backend/acl-secure-by-default/evidence/p9/bundle-manifest.md` ✅ |
| Evidence de B9.2 (review) | `.spec/backend/acl-secure-by-default/evidence/p9/code-review.md`, `.../security-review.md` ✅ |
| Vereditos upstream | G9A ✅ (bundle/manifest) · G9B ✅ (review+security, 0🔴, traceability 100%) |
| Método B9.3 | **aprovação de readiness** — verifica/cita evidências já produzidas; não re-executa deploy nem fase D0–D4 |

**Fronteira explícita (G9C ≠ D0).** G9C é prontidão de **engenharia** (bundle,
review, testes, plano de rollback). D0 é o gate **operacional** de preparação
(owners, janela, freeze ativado, canal de incidente, aprovação formal de release).
A ausência dos artefatos operacionais **não bloqueia G9C**, mas **bloqueia D0**
(§2.3).

---

## 1. MT-B9.3-01 — Confirmar suíte final, review e H1/H3/H4/H5

### 1.1 H1 — Suíte completa (citação de B9.1 + recontagem por XML)

- **Comando canônico** (de `harness.config.json` / AGENTS.md, executado em B9.1):
  `mvn clean install -Dintegration.test.skip=false -Pintegration`
  (a partir de `backend/`, `JAVA_HOME=21.0.8-zulu`).
- **Log versionado:** `.spec/backend/acl-secure-by-default/evidence/p9/logs/h1-suite-B91-20261014.log`
  (sha256 `e37b918be4b5a8ed14f7a7f4366e3818a9ccd709d520a2fab51ab140d10fcd34`).
  O log termina em `BUILD SUCCESS` · `Total time: 06:52 min` (linhas 6258, 6260).

| Camada | Arquivos XML | Testes | Falhas/Erros/Skips | Fonte |
|---|---|---|---|---|
| Backend surefire (unit) | 112 | 1050 | 0/0/0 | XML dos reports de B9.1 |
| Backend failsafe (IT) | 89 | 761 | 0/0/0 | XML dos reports de B9.1 |
| **Backend total** | **201** | **1811** | **0/0/0** | `backend/scripts/count-tests.py` |
| Frontend (vitest/happy-dom) | 100 spec | 918 | 0 falhas | `logs/frontend-tests-B91-20261014.log` |

- **Natureza desta confirmação (declarada, sem maquiar):** **NÃO** foi feito um
  `mvn clean install` fresco neste batch (a suíte completa leva ~7 min + Docker/
  Testcontainers; B9.3 é sign-off, não re-execução). A confirmação é **citação
  verificada** da evidência de B9.1: os relatórios `TEST-*.xml` deixados pela
  execução de B9.1 (mtime `2026-10-14 16:36`, coerente com o log) foram
  reprocessados por `backend/scripts/count-tests.py` (leitura pura), com
  resultado **`TOTAL testes = 1811 | falhas = 0 | erros = 0 | skips = 0`**
  (`exit=0`), e o split 112/1050 + 89/761 foi recontado por XML diretamente.
  O método por `.txt` é proibido: `@Nested` (SUREFIRE-3356) subnotifica
  `AclManageGuardTest` (0→15), `AclResolutionSnapshotServiceTest` (0→19),
  `PermissionApplicationServiceImplTest` (0→47), `AclPerformanceIT` (0→16),
  `FolderOwnerMappingTest` (0→8) — por isso a contagem é por XML.
- **Histórico de B9.1:** crescimento 1481 (B8.3) → 1811, vindo de testes novos dos
  ciclos paralelos presentes no bundle; sem perda de cobertura. Sem
  `@Disabled`/`@Ignore`/`assumeTrue`/skip disfarçado.
- **Frontend:** `Test Files 100 passed (100)` · `Tests 918 passed (918)`;
  `npm run build` → `✓ built in 6.52s` (exit 0). Logs
  `logs/frontend-tests-B91-20261014.log` e `logs/frontend-build-B91-20261014.log`.

### 1.2 Review (B9.2 / G9B)

- **Code review:** APPROVED sobre HEAD `35281d8` — **0 🔴**, **2 🟡**, **3 🟢**
  (`evidence/p9/code-review.md`).
- **Security review:** `evidence/p9/security-review.md` — OWASP Top 10 (2021) e
  OWASP API Top 10 (2023) sem fail (PASS ou N/A-justificado); anti-oracle,
  tenancy, anti-PII, fail-closed verificados.
- **Traceability:** RF/RNF/SEC → task → test = **74/74 (100%)**, **0 órfãos**
  (limiar ≥80%).
- **G9B: PASS** — os 2 🟡 tratados por *resolve/justify* (🟡-1 = atribuição/
  fora-de-escopo; 🟡-2 = N+1 do write-path, risco aceito + follow-up rastreado).

### 1.3 H2 — Débito pré-existente

- **0** falhas/erros/skips antes e depois do bundle (B9.1 §7). Nada foi
  `@Disabled`/`@Ignore`/`assumeTrue`/skip-comentado para "passar".

### 1.4 H3 — Harness E2E greenfield

- **N/A neste batch.** B9.3 **não** sobe browser/backend/frontend nem re-executa
  o H3 de 12 passos. O harness E2E greenfield da feature foi executado em
  sub-batches anteriores (evidência de UI em `evidence/p7/harness/` +
  `.spec/frontend/acl-panel/harness/`). Declaro N/A porque: (a) nenhuma mudança de
  código/frontend/rota/migration ocorreu em B9.3; (b) a execução de H3 pertence a
  **D0/D1** (freeze+snapshot+smoke) e a sub-fases de UI, não ao sign-off de
  engenharia. Ausência declarada, não silenciosa — o E2E de release ainda **não**
  foi reexecutado para o estado pós-bundle (ver §2.3 e §6).

### 1.5 H4 — Avaliação contínua (débitos/achados carregados)

| ID | Natureza | Severidade | Ação/carry |
|---|---|---|---|
| `🟡-2` N+1 write-path (`AclManageGuard.ancestorChain`, `DocumentNodeInheritanceReader.ancestorIds`) | Lógica/Perf | P2/P3 | Follow-up: reusar `PathNode`/`inheritPermissionsBatch`; **não bloqueia G9C** |
| `TD-ACL-B73-01` `npm run lint` não-executável (`eslint` fora de `devDependencies`) | Ferramenta | P2/P3 | Débito pré-existente, declarado (B9.1 §6) |
| `R-1` `.agents/rules/security-standard.md` **ausente** (árvore ativa) | Governança/doc | — | Fonte consultada via `.agents/bkp/`; restaurar (orquestrador) |
| `R-2` `.agents/schemas/harness-report.schema.json` **ausente** (F2) | Governança/harness | — | Risco aceito 2026-10-14 |
| `R-3` Backstop CI/pre-commit **ausente** (F5) | Governança/harness | — | Risco aceito 2026-10-14 |
| `R-4` OWASP Dependency-Check / `npm audit` não rodados | Ferramenta CI | — | Sem mudança de dependência; rodar no CI |
| `R-5` Security headers (CSP/HSTS…) na borda web | Infra/deploy | — | Terminam no reverse-proxy (D0) |

**Harness degradado (risco aceito 2026-10-14):** `.agents/schemas/` **ausente**
(`ls` → não existe) ⇒ F2; `.github/workflows/` **ausente** ⇒ F5. Declarado, não
maquiado. Não bloqueia o veredito de engenharia do bundle ACL.

### 1.6 H5 — Encerramento limpo + Brain

- **Nenhum processo subido neste batch.** Portas verificadas: `:8080` **free**,
  `:5173` **free** (nenhum processo Atlas). Encerramento por porta/PID não se
  aplica (nada a encerrar). **Nunca `pkill -f`.** `:8080`/`:5173` do projeto
  `hive` **não foram tocados**.
- **`brain_store`** executado ao final (§8) — scope `projetos`, projeto
  `atlas-ecm`.

---

## 2. MT-B9.3-02 — Topologia, owners, freeze, maintenance/drain, incident channel

Fonte autoritativa do preflight: **registro B0.3** em `workflow-state.json`
(bloco `B0.3`, campos `topology`, `freeze_readiness`, `blockers`) + nota Brain
`regras/projetos/atlas-ecm/acl-secure-by-default/preflight-b0-3-2026-09-24`.
**Não existe `evidence/p0/topology-freeze.md`** (diretório `evidence/p0/` ausente
— declarado, não maquiado); o preflight vive no `workflow-state.json` + Brain.

### 2.1 O que EXISTE (documentado)

**Topologia de deploy (documentada, não materializada):**

| Camada | Artefato | Runtime |
|---|---|---|
| Backend | `atlas-ecm-bootstrap` `1.0.0-SNAPSHOT` | Java 21 · Spring Boot 4.1.1 · PostgreSQL 16 |
| Frontend | `atlas-ecm-frontend` `0.1.0` | Vue 3.5.13 · Vite 6.0.3 · dev `:5173` · proxy `/api` → backend sem prefixo duplicado |
| Ordem | freeze/drain → DB alvo → backend/Flyway readiness → frontend → smoke sintético → aprovação → tráfego | — |

Reactor: `dependencies → commons → identity → company → organization → metadata
→ document → access-control → security → registration → bootstrap`. Jar
executável único = `atlas-ecm-bootstrap`. Migrations via Flyway no startup do
`bootstrap` (6 locations, sem fase de migration separada).

**Freeze de escrita ACL (documentado, NÃO ativado):**
- Status B0.3: `DOCUMENTED_NOT_ACTIVATED`.
- Escopo de bloqueio de escrita documentado: `PUT /internal/folders/{id}/permissions`,
  `.../permissions/inheritance`, `DELETE .../permissions/{grantId}`, equivalentes
  em `documents`, e writes de folder/document/version/group/member que mudam ACL.
- `maintenance/drain`: drenar instâncias, bloquear ingress de escrita, inventário
  + snapshot pré-freeze, manter tráfego fechado durante apply/restart, reabrir só
  após smoke e gates. **Canary proibido** durante freeze.
- Smoke sintético obrigatório: admin ACTIVE com root MANAGE · member ACTIVE sem
  READ · DRAFT direct USER READ · GROUP READ · EVERYONE explícito.

**Snapshot/rollback:** snapshot testado antes de tráfego; compensação aprovada
depois (ver `rollback-compensation-plan.md`).

### 2.2 O que FALTA (declarado — do registro B0.3)

| Item | Estado | Evidência |
|---|---|---|
| Owner de produção / topology owner | **AUSENTE** (`owner: null`) | `workflow-state.json` B0.3 `freeze_readiness.owner=null`; blocker "No topology owner… assigned" |
| Owner de DBA | **AUSENTE** | idem ("No … DBA owner … assigned") |
| Incident channel | **AUSENTE** (`incident_channel: null`) | idem |
| Maintenance window | **AUSENTE** (`window: null`) | idem |
| Freeze de escrita ativado | **NÃO ATIVADO** (`DOCUMENTED_NOT_ACTIVATED`) | idem |
| Manifest de deploy | **AUSENTE** | "no production deployment manifest/owner is present"; `docker/docker-compose-postgresql.yml` = **apenas PostgreSQL local** (dev/H3), não é manifest de produção |
| `evidence/p0/topology-freeze.md` e `synthetic-users-redacted.md` | **NÃO criados** | diretório `evidence/p0/` ausente |

Comando que provou os ausentes (reprodutível, leitura):
```sh
ls .agents/schemas/ .github/workflows/             # ambos ausentes (F2, F5)
ls .spec/backend/acl-secure-by-default/evidence/p0/ # ausente
find . -maxdepth 3 -iname 'Dockerfile*' -o -iname '*.yaml' -o -iname '*.yml' \
  | grep -v node_modules   # → só docker/docker-compose-postgresql.yml
```

### 2.3 Fronteira G9C ↔ D0 (obrigatória)

- **G9C (readiness de engenharia):** bundle + review + suíte + plano de rollback
  estão **presentes e verificados** ⇒ **desbloqueado**.
- **D0 (preparação operacional, `TASKS.md` §8 D0):** exige **aprovação de** bundle,
  owners, topologia, **janela**, **incident channel**, **freeze ativado** e
  **maintenance/drain**. Os itens de §2.2 são **pré-requisitos de D0** e hoje
  estão **AUSENTES**. Portanto: **D0 está bloqueado** até que owner/DBA/incident/
  janela existam e o freeze seja ativado por um operador humano autorizado.
- Regra: **G9C não autoriza D0.** A passagem G9C→D0 exige aprovação explícita
  separada (`TASKS.md` linhas 1290, 1306).

---

## 3. MT-B9.3-03 — Snapshot/restore/compensação + no-flag-removal

Plano completo em **`harness/rollback-compensation-plan.md`** (arquivo irmão).
Resumo do que é **assinado**:

- **Pré-tráfego:** rollback = **snapshot/restore testado** (nunca migration
  reversa improvisada). O snapshot é testado em DB isolado com comparação de
  contagens/checksums antes de qualquer DDL/DML no alvo (`RNF-15`, SPEC §6/§13).
- **Pós-tráfego:** rollback = **compensação aprovada** (nova migration/procedimento
  baseado no `node_grant_seed_manifest`; estados `CAPTURED`→`REVOKED`→
  `RESTORED`/`COMPENSATED`; `CONFLICT`/`AMBIGUOUS` exigem reparo humano;
  `RETENTION` não é removida). Snapshot não é assumido disponível para sempre.
- **PROIBIÇÃO (ADR-016):** `atlas.acl.enforcement.enabled=false` **NUNCA** é
  rollback. `false` é fail-closed (readiness DOWN, `require()` nega/503), não
  release. A flag não é mecanismo de operação nem de reversão
  (SPEC ADR-016 linhas 99-103).
- **No-flag-removal:** a remoção da flag é **PR separado de próximo release**,
  só após D4 verde; nunca no mesmo release, nunca automática, nunca por cron/CI
  (`evidence/p3/flag-lifecycle.md` §4; SPEC §8 D4 `MT-D4-04`). Guardas:
  `AclRolloutReadinessIT.TC-06` + code review + security review.

---

## 4. MT-B9.3-04 — Assinar readiness (NÃO executar D0)

| MT | Descrição | Status |
|---|---|---|
| `MT-B9.3-01` | confirmar suíte/review/H1/H3/H4/H5 + evidência | ✅ §1 (H1 citado+recontado; H3 N/A declarado; H4/H5 preenchidos) |
| `MT-B9.3-02` | confirmar topologia/owners/freeze/maintenance/incident | ✅ §2 (existe/falta declarados; fronteira G9C↔D0) |
| `MT-B9.3-03` | confirmar snapshot/restore/compensação + no-flag-removal | ✅ §3 + `rollback-compensation-plan.md` |
| `MT-B9.3-04` | assinar readiness; **não** executar D0 | ✅ este arquivo (veredito §5) |

> Os MT-B9.3-01..04 são registrados **aqui** (o REPORT). `TASKS.md` **não** foi
> alterado (não é de propriedade do qa-engineer; constraints 2 e 6 do contrato).

**D0 NÃO executado.** Nenhum item de `TASKS.md` §8 (D0–D4) foi iniciado.

---

## 5. Veredito G9C

> ## **G9C: PASS (readiness de engenharia) — CONDITIONAL para D0**
>
> **PASS de engenharia** (sem condição para G9C):
> - Bundle/manifest (G9A) ✅ · Review/security (G9B, 0🔴, traceability 100%) ✅.
> - Suíte: **1811 (1050 surefire/112 XML + 761 failsafe/89 XML), 0/0/0** +
>   frontend **918/918** + build **0** — **citação verificada de B9.1** (recontagem
>   por XML, exit 0). Nenhum `.txt`-count usado.
> - Plano de rollback pré/pós-tráfego + proibição do flag-como-rollback: ✅.
> - `brain_store` + encerramento limpo: ✅.
>
> **D0:** **BLOQUEADO** (não é responsabilidade de G9C desbloquear) — ver §6.
> Este veredito **não** constitui autorização de deploy. A passagem G9C→D0 exige
> **aprovação explícita separada**.

**Condições explícitas de D0 (todas devem ser verdadeiras antes de D0):**

1. **Owner de produção** (topology owner) nomeado e responsável pela janela.
2. **Owner de DBA / operador de backup** nomeado (snapshot/restore).
3. **Incident channel** registrado e observado durante D0–D4.
4. **Maintenance window** aprovada (início/fim, drain).
5. **Freeze de escrita ACL ATIVADO** (não só documentado) **antes** do snapshot
   (`TASKS.md` §8 D0 edge: "write freeze is active before snapshot").
6. **Manifest de deploy** real existente (o `docker-compose-postgresql.yml` é só
   PostgreSQL local; **não** serve como manifest de produção).
7. **Aprovação formal explícita** de release para iniciar D0 (`MT-D0-04`).
8. **Relatório de readiness** (este arquivo) anexado ao handoff.

Enquanto qualquer condição acima for falsa, **D0 permanece bloqueado** (BDD
failure de D0: "any missing item blocks D0") — mesmo com G9C = PASS.

---

## 6. Declarações honestas (limitações conhecidas)

1. **H1 é citação verificada, não re-execução** — os `TEST-*.xml` de B9.1 foram
   reprocessados (mtime 16:36). Um `mvn clean install` fresco **não** foi rodado
   em B9.3.
2. **H3 não reexecutado** no estado pós-bundle; o E2E de release pertence a D0/D1.
3. **Sujeira da árvore** pertence aos ciclos paralelos
   `acl-global-row-scope` / `acl-root-admin-carrier-invariant`; `access-control/`,
   `document/`, `security/`, `commons/` têm **0 alteração não-commitada**
   (B9.1 §1, B9.2 §0.2). O RC inclui esse conteúdo não-commitado — declarado.
4. **Migrations: 30 reais no bundle**, não 25 (baseline `flyway_schema_history`
   de um banco). Discrepância declarada em B9.1 §4 / `version-and-order.md` §4.
5. **Harness degradado** (F2 schema ausente, F5 backstop CI ausente) e
   **`.agents/rules/security-standard.md` ausente** — riscos aceitos/declarados.
6. **`evidence/p0/` ausente** — o preflight B0.3 vive no `workflow-state.json` +
   Brain, não em arquivo dedicado.

---

## 7. H5 / Encerramento

- **Processos:** nenhum subido; `:8080` e `:5173` **free**; nada do projeto
  `hive` tocado; **nunca `pkill -f`**. Nada a encerrar.
- **Banco principal:** **intocado** (nenhuma migration/DDL/DML executada).
- **`brain_store`:** executado (§8).

## 8. Brain

| Path | Layer | Scope | Conteúdo |
|---|---|---|---|
| `regras/projetos/atlas-ecm/acl-secure-by-default/b93-production-readiness-2026-10-14` | regras | projetos | G9C PASS (engenharia) + D0 bloqueado por owners/freeze/incident/window; rollback pré/pós; proibição flag-como-rollback |

## 9. Handoff

- **orquestrador:** promover G9C = PASS de engenharia; **não** iniciar D0 sem as 8
  condições de §5 e aprovação explícita. Repor `security-standard.md` (R-1) e o
  schema de harness (R-2).
- **`devops-engineer`/owner de produção:** fornecer owner/DBA, incident channel,
  maintenance window, manifest de deploy e ativar o freeze (pré-requisitos D0).
- **`developer-engineer`:** follow-up `🟡-2` (N+1 write-path) como débito P2/P3.

## 10. Conflito de gate (localização da evidência) — requer decisão

- **Regra violada:** `.opencode/plugins/gate.js:447` — `qa-engineer` que escreve
  fora de `harness/` recebe deny `qa-scope-violation` (GATE-05, I7/I9). A política
  vem de `harness.config.json` (`evidence.path = "harness/"`).
- **Pedido do contrato:** `.spec/backend/acl-secure-by-default/evidence/p9/production-readiness.md`
  e `.../rollback-compensation-plan.md` → **negado** pelo gate.
- **Caminho permitido mais próximo (usado):** `harness/production-readiness.md` e
  `harness/rollback-compensation-plan.md` (raiz do repo).
- **Exceção explícita necessária:** para materializar os arquivos em
  `.spec/.../evidence/p9/`, o orquestrador precisa autorizar/relocar (o
  qa-engineer não pode auto-conceder; escrita fora de `harness/` é deny). Registrar
  a decisão em `workflow-state.json.overrides` ou relocar a evidência para
  `harness/`.
