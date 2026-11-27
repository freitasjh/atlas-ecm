# Implementation Plan — C-07: Pacote on-premise single-tenant (API-only)

## 1. Context & SPEC Traceability

- **Target Specification**: `.spec/archive/20261125-c-07-onpremise-package/SPEC.md`
- **Goal**: transformar os ADR-001…ADR-006 e os 8 RF/5 RNF em tarefas TDD-ready, sem tocar código de produção, migrations, frontend, CI ou capacidades arquivadas.
- **Janela**: 2026-11-27 → 2026-12-02.

### 1.1 SPEC Validation Report
- **Status**: **Validated** (SPEC-GATE pass; `spec-review` 100% aplicável, 0 🔴/0 🟠).
- **Gaps/Warnings**: nenhum bloqueante. Duas condições do ambiente viraram decisão em vez de suposição:
  1. o JAR do bootstrap é thin → runtime usa classpath explícito (ADR-002);
  2. upload exige `parentFolderId` e raiz não aceita documento → smoke cria pasta antes do upload (SPEC §5.2).
- **Assumptions Made**: `eclipse-temurin:21-jre` fornece `curl` ou `wget` para healthcheck; se não fornecer, o gate falha e a correção deve ser registrada como decisão de empacotamento, nunca mascarada com `--no-healthcheck`.

## 2. Technical Strategy

### 2.1 Backend Strategy
- Nenhuma alteração em `api/`, `impl/`, `dbupdate/`, controllers ou DTOs.
- Testes em `backend/bootstrap/src/test/java`: `OnPremPackageContractTest` (unitário puro) e `it/ops/OnPremSmokeIT` (Failsafe).
- ADR-007: `backend/bootstrap/pom.xml` declara `spring-boot-starter-logging` e `spring-boot-starter-tomcat` com escopo `runtime` para que o JAR thin tenha binding SLF4J e servlet container em `/app/deps`. Nenhum outro POM é alterado.

### 2.2 Frontend Strategy
- **N/A (API-only)**: sem Vue, Pinia, Nginx ou assets. Nenhuma tarefa FE.

### 2.3 Infrastructure Strategy
- Dockerfile multi-stage e compose versionado em `docker/`.
- Build da imagem com `-DskipTests` **somente no builder**; gate canônico continua `mvn clean install` sem skip.
- O runtime da imagem herda do POM do bootstrap as dependências efetivas de logging e Tomcat; o classpath `app.jar:deps/*` permanece o contrato de inicialização.
- Runbook em `docs/onprem.md`; nada em `.github/` ou `harness.config.json`.

## 3. Architecture Realization & Constraint Mapping

| SPEC Reference | Constraint | Enforcement Point | Failure Mode | Implementation Strategy |
|---|---|---|---|---|
| ADR-001 | API-only, sem frontend/license/OnlyOffice | `OnPremPackageContractTest` varre Dockerfile/compose | imagem traz SPA ou serviço extra | assert de ausência + revisão de diff |
| ADR-002 | JAR thin + classpath | Dockerfile `java -cp` e `dependency:copy-dependencies` | `java -jar` sem `Main-Class` | teste de contrato afirma `app.jar:/app/deps/*` e classe principal |
| ADR-002 | `-DskipTests` só no builder | Dockerfile + TASKS BE-06 | gate canônico sem IT | varredura por `@Disabled`/skip no gate; IT nomeado no Failsafe |
| ADR-003 | 2 serviços, healthchecks, volumes | compose + teste de contrato | app sobe antes do DB / dado some | `depends_on condition: service_healthy`, volumes nomeados |
| ADR-003 | secrets por env obrigatório | `${VAR:?...}` no compose | senha/chave default ou literal | `docker compose config` sem env falha; varredura de literais |
| ADR-004 | projeto isolado e `down -v` | `OnPremSmokeIT` | resíduo de contêiner/volume | `--project-name atlas-ecm-onprem-<UUID>` + `finally` |
| ADR-005 | air-gap e ≤30 min | `docs/onprem.md` + HITL | instalação tenta rede externa | lista de imagens pré-carregadas + cronômetro na bancada |
| ADR-006 | sem domínio/migration/RBAC/evento | gate BE-06 | escopo inflado | `git diff --name-only` comparado à whitelist do ciclo |
| ADR-007 | runtime logging + Tomcat no bootstrap | `OnPremPackageContractTest` e `OnPremSmokeIT` | app sem binding SLF4J ou sem porta HTTP | starters `runtime` no POM; jar de logback dentro de `/app/deps`; health UP |
| SPEC §5.2 | pasta antes do upload | `OnPremSmokeIT` caso (f) | 422 `ROOT_CANNOT_CONTAIN_DOCUMENTS` | POST `/internal/folders` e uso do `id` retornado |

## 4. Module & Code Structure

| Arquivo | Responsabilidade | Boundaries & Communication |
|---|---|---|
| `docker/Dockerfile` | construir imagem API-only | lê o repo; não altera POMs; runtime consome classpath |
| `docker/docker-compose.onprem.yml` | topologia app+Postgres | variáveis obrigatórias; healthchecks; volumes nomeados |
| `docs/onprem.md` | runbook humano/air-gap | somente documentação; sem script que esconda erro |
| `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/ops/OnPremPackageContractTest.java` | contrato estático (TDD-first) | JUnit + AssertJ, sem Spring/Docker |
| `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/ops/OnPremSmokeIT.java` | smoke real | `ProcessBuilder` + `HttpClient`, Failsafe |

## 5. Risks & Complexity Analysis

- **🔥 CRITICAL RISK: startup do JAR thin** — mitigado por ADR-002 e teste estático antes da imagem.
- **🔥 CRITICAL RISK: segredo hardcoded** — mitigado por `:?` e varredura; nenhum default de senha/chave.
- **Médio: flakiness de porta/projeto** — porta efêmera e project name UUID; cleanup em `finally`.
- **Médio: healthcheck depender de curl/wget** — detectado no primeiro `up`; falha é explícita, não silentizada.
- **Médio: bancada exige humano** — HITL registrado; sem automação que finja execução literal.

## 6. Implementation Phases & Dependencies

### Phase 1 — Contrato e imagem (BE-01)
- **Dependencies**: nenhuma.
- **Scope**: teste estático RED → Dockerfile multi-stage com classpath explícito.

### Phase 2 — Compose (BE-02)
- **Dependencies**: BE-01.
- **Scope**: teste estático do compose RED → compose com healthchecks, volumes e env obrigatório.

### Phase 3 — Smoke de subida e migrations (BE-03)
- **Dependencies**: BE-02.
- **Scope**: IT RED → helper de compose → health + 39 migrations + cleanup.

### Phase 4 — Smoke de fluxo do tenant (BE-04)
- **Dependencies**: BE-03.
- **Scope**: IT estendido RED → registro/login/pasta/upload reais.

### Phase 5 — Runbook e air-gap (BE-05)
- **Dependencies**: BE-04.
- **Scope**: teste de contrato do doc RED → `docs/onprem.md` + execução literal na bancada.

### Phase 6 — Gate canônico e fechamento (BE-06)
- **Dependencies**: BE-05.
- **Scope**: varredura de escopo/skip, `mvn clean install` completo, VERIFY e archive.

## 7. Critical Execution Path

`BE-01` → `BE-02` → `BE-03` → `BE-04` → `BE-05` → `BE-06`

Caminho mínimo sem considerar HITL separado: imagem → compose → subida+Flyway → fluxo API → doc → gate. Não há tarefa frontend, evento ou migration no caminho.

## 8. Atomic Task Breakdown & Execution Graph

### Backend/Infra Tasks

- **[BE-01]** [ ] `OnPremPackageContractTest` RED; criar `docker/Dockerfile` multi-stage com runtime não-root e classpath do JAR thin
  - **Depends on**: none
  - **Layer**: Infrastructure
  - **Artifact**: `docker/Dockerfile`, `OnPremPackageContractTest#dockerfileIsMultiStageApiOnly`
  - **Enforcement**: multi-stage, `USER` não-root, `EXPOSE 8080`, volume de storage, `java -cp "/app/app.jar:/app/deps/*"`
  - **Constraint Ref**: ADR-001, ADR-002, RF-C07-01, RNF-C07-01
  - **Framework Detail**: Maven builder + JRE runtime; `dependency:copy-dependencies`

- **[BE-02]** [ ] `OnPremPackageContractTest` RED; criar `docker/docker-compose.onprem.yml` com app+PostgreSQL, healthchecks e secrets obrigatórios
  - **Depends on**: BE-01
  - **Layer**: Infrastructure
  - **Artifact**: `docker/docker-compose.onprem.yml`, `OnPremPackageContractTest#composeHasTwoHealthyServicesAndNoHardcodedSecrets`
  - **Enforcement**: 2 serviços, `depends_on healthy`, volumes nomeados, `${VAR:?...}`, nenhum `container_name` fixo
  - **Constraint Ref**: ADR-003, RF-C07-02, RNF-C07-01
  - **Framework Detail**: Compose v2, `docker compose config`

- **[BE-03]** [ ] `OnPremSmokeIT` RED; subir compose isolado, esperar health e provar 39 migrations com cleanup
  - **Depends on**: BE-02
  - **Layer**: Integration
  - **Artifact**: `it/ops/OnPremSmokeIT.java` casos (c), (g), (h)
  - **Enforcement**: `--project-name` UUID, porta efêmera, `down -v` em `finally`, sem `@Disabled`
  - **Constraint Ref**: ADR-004, RF-C07-03, RF-C07-06, RNF-C07-04
  - **Framework Detail**: JUnit 5 + ProcessBuilder + HttpClient; Failsafe

- **[BE-04]** [ ] Estender `OnPremSmokeIT` RED; registro, login, criação de pasta e upload reais
  - **Depends on**: BE-03
  - **Layer**: Integration
  - **Artifact**: `it/ops/OnPremSmokeIT.java` casos (d), (e), (f)
  - **Enforcement**: JWT real no `Authorization`, `parentFolderId` da pasta criada, sem tipo/metadado
  - **Constraint Ref**: RF-C07-04, RF-C07-05, RF-C07-06, SPEC §5.2
  - **Framework Detail**: `java.net.http.HttpClient` + multipart manual; asserts de status e corpo

- **[BE-05]** [ ] `OnPremPackageContractTest` RED; escrever `docs/onprem.md` e executar literalmente na bancada (HITL)
  - **Depends on**: BE-04
  - **Layer**: Documentation
  - **Artifact**: `docs/onprem.md`, `OnPremPackageContractTest#runbookIsLiteralAndAirGapReady`
  - **Enforcement**: imagens pré-carregadas listadas, comandos copiáveis, ≤30 min, aviso `down -v`
  - **Constraint Ref**: ADR-005, RF-C07-07, RNF-C07-02
  - **Framework Detail**: Markdown + cronômetro humano; sem script que altere comandos

- **[BE-06]** [ ] Gate canônico, varredura de escopo/skip e fechamento SDD
  - **Depends on**: BE-05
  - **Layer**: Integration
  - **Artifact**: `VERIFY.md`, `workflow-state.json`, relatório do gate
  - **Enforcement**: `mvn clean install` verde, `OnPremSmokeIT` no Failsafe, zero arquivos fora da whitelist
  - **Constraint Ref**: RF-C07-08, RNF-C07-03, RNF-C07-04, RNF-C07-05
  - **Framework Detail**: JDK 21 + Docker; `git diff --name-only`; `failsafe-reports`

### Frontend Tasks
**N/A** — API-only (ADR-001). Nenhuma task FE foi criada nem omitida por acidente.

## 9. Event Implementation Mapping (MANDATORY)

| Event Name | Producer Task ID | Outbox Task ID | Broker Task ID | Consumer Task ID |
|---|---|---|---|---|
| **N/A — nenhum evento novo** | N/A (ADR-006) | N/A | N/A | N/A |

Justificativa: C-07 não publica nem consome evento; a regra de 4 tarefas por evento é aplicável somente a eventos definidos na SPEC. A SPEC §6 registra explicitamente N/A.

## 10. Execution Readiness Checklist
- [x] Todas as tasks têm dependências válidas (grafo linear, sem ciclo).
- [x] Eventos da SPEC mapeados — nenhum evento novo; N/A justificado.
- [x] Testes obrigatórios de isolamento/cleanup criados (BE-03 caso h).
- [x] Testes de falha criados (BE-02 env ausente, BE-03 health, BE-06 gate).
- [x] Idempotência verificada por projeto único + `down -v`.
- [x] Infra base vem antes do fluxo de domínio (BE-01→BE-02→BE-03).
- [x] Caminho crítico contém apenas o necessário para a entrega API-only.

### 10.1 RF → Task e Caso → Task (cobertura 1:1)
| RF / Caso | Task | Arquivo de evidência |
|---|---|---|
| RF-C07-01 / (a) | BE-01 | `OnPremPackageContractTest`, `docker/Dockerfile` |
| RF-C07-02 / (b) | BE-02 | `OnPremPackageContractTest`, `docker/docker-compose.onprem.yml` |
| RF-C07-03 / (c) | BE-03 | `OnPremSmokeIT`, `flyway_schema_history` |
| RF-C07-04 / (d) | BE-04 | `OnPremSmokeIT`, resposta de login |
| RF-C07-05 / (e), (f) | BE-04 | `OnPremSmokeIT`, respostas de pasta/documento |
| RF-C07-06 / (g), (h) | BE-03, BE-04 | `OnPremSmokeIT`, cleanup |
| RF-C07-07 / (i) | BE-05 | `docs/onprem.md`, registro HITL |
| RF-C07-08 / (j) | BE-06 | `mvn clean install`, `failsafe-reports` |
| RNF-C07-01 | BE-01, BE-02, BE-03 | varredura de segredos + `:?` |
| RNF-C07-02 | BE-05 | runbook air-gap |
| RNF-C07-03 | BE-06 | `git diff --name-only` |
| RNF-C07-04 | BE-03, BE-04, BE-06 | asserts de falha e cleanup |
| RNF-C07-05 | BE-06 | varredura de rotas/permissões/eventos |
