# Execution Backlog — C-07: Pacote on-premise single-tenant (API-only)

## 1. Traceability Context
- **Source SPEC**: `./.spec/archive/20261125-c-07-onpremise-package/SPEC.md`
- **Source PLAN**: `./.spec/archive/20261125-c-07-onpremise-package/PLAN.md`
- **Goal**: transformar as 6 tasks atômicas em tickets TDD-ready, com caminhos físicos, cenários BDD e DoD verificável.
- **Escopo fixo**: **API-only**. Sem frontend, OnlyOffice, license, quota, RBAC novo, domínio, controller, migration, CI, harness ou capacidades arquivadas.
- **Fechamento 2026-11-25**: BE-06 concluído com gate canônico verde (`2301 = 1389 + 912`, `0/0/0`) e VERIFY **APROVADO COM RESSALVA HITL**. A ressalva “não verificado nesta fase” em §6 é registro histórico do planejamento de 24/11, superado pela evidência de BE-06 abaixo. O critério (i), execução literal do runbook por humano com cronômetro, continua pendente e não foi reivindicado.

## 2. Sprint Summary
| Phase | Task ID | Type | Priority | Risk | Complexity | Status |
|---|---|---|---|---|---|---|
| 1 — Imagem | BE-01 | Infra | P0 | High | 2h | Done |
| 2 — Compose | BE-02 | Infra | P0 | High | 2h | Done |
| 3 — Subida/Flyway | BE-03 | Test | P0 | High | 2h | Done |
| 4 — Fluxo API | BE-04 | Test | P0 | Medium | 2h | Done |
| 5 — Runbook | BE-05 | Infra/Doc | P1 | Medium | 2h | Done |
| 6 — Gate | BE-06 | Test | P0 | High | 2h | Done |

## 3. Dependency Graph
```mermaid
graph TD
    BE-01 --> BE-02
    BE-02 --> BE-03
    BE-03 --> BE-04
    BE-04 --> BE-05
    BE-05 --> BE-06
```

---

## 4. Task Backlog

### Task `BE-01`: Contrato estático e Dockerfile multi-stage (JAR thin)
*Mapped directly from PLAN.md*

- **Constraint Ref**: ADR-001, ADR-002, RF-C07-01, RNF-C07-01
- **Depends on (PLAN)**: none
- **Dependency Type**: Hard
- **Layer**: Infrastructure
- **Task Type**: Infra
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `docker/Dockerfile`
- **Framework Detail**: builder `maven:3.9-eclipse-temurin-21`, runtime `eclipse-temurin:21-jre`, `dependency:copy-dependencies`, classpath explícito

#### 📝 Context & Domain Impact
- **Description**: provar por teste estático que o Dockerfile será API-only e compatível com o JAR thin do bootstrap; só depois criar o Dockerfile.
- **Domain Impact**: nenhum. Nenhuma classe de domínio é tocada.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: não usar `java -jar`; usar `java -cp "/app/app.jar:/app/deps/*" br.com.fusionlf.ecm.AtlasEcmApplication`. Sem POM/fat-jar.
- **Failure Mode**: imagem sobe, mas o processo morre com `no main manifest attribute`; pacote traz frontend; segredo embutido na imagem.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Dockerfile válido
  - **Given** o repositório sem `docker/Dockerfile`
  - **When** o teste de contrato é executado
  - **Then** ele falha (RED) e, após a criação do Dockerfile, afirma `FROM ... AS builder`, `FROM eclipse-temurin:21-jre`, `EXPOSE 8080`, `USER` não-root, volume de storage e o `java -cp` com `deps/*`
- **Scenario 2 (Failure Mode — JAR thin)**: ausência de classpath
  - **Given** um Dockerfile com `java -jar /app/app.jar`
  - **When** o teste roda
  - **Then** falha com mensagem exigindo classpath explícito
- **Scenario 3 (Edge Case / Idempotência)**: escopo
  - **Given** um Dockerfile que instala Nginx, copia `frontend/` ou usa OnlyOffice
  - **When** o teste roda
  - **Then** falha; o pacote permanece API-only

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/ops/OnPremPackageContractTest.java`: **primeiro**, escrever `dockerfileIsMultiStageApiOnly` (RED — arquivo ainda não existe).
- [x] `docker/Dockerfile`: criar multi-stage; builder com `mvn -B -DskipTests clean install` **somente para empacotamento**; `mvn -B -pl bootstrap dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory=/build/deps`; runtime com JAR + deps, usuário não-root, `EXPOSE 8080`, volume `/var/lib/atlas/storage`.
- [x] Reexecutar o teste direcionado (GREEN) e registrar o comando.

**Comandos de referência** (rama `backend/`):
```bash
JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q test -pl bootstrap -am -Dtest=OnPremPackageContractTest -Dsurefire.failIfNoSpecifiedTests=false
```

#### 🏁 Definition of Done (DoD)
- [x] Teste criado **antes** do Dockerfile e RED observado.
- [x] Dockerfile existe apenas em `docker/` e não contém frontend/Nginx/OnlyOffice/licença.
- [x] Classpath explícito presente; nenhum `Main-Class` assumido.
- [x] Teste direcionado verde; nenhuma alteração em POM, produção ou migrations.

#### 📌 Evidência de execução (2026-11-24)
- **RED**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q test -pl bootstrap -am -Dtest=OnPremPackageContractTest -Dsurefire.failIfNoSpecifiedTests=false` em `backend/`, antes de `docker/Dockerfile`: exit 1; `Tests run: 1, Failures: 1, Errors: 0, Skipped: 0`; falha em `OnPremPackageContractTest.java:28` com `docker/Dockerfile deve existir na raiz do repositório`.
- **GREEN**: mesmo comando após criar `docker/Dockerfile`: exit 0; relatório `backend/bootstrap/target/surefire-reports/br.com.fusionlf.ecm.bootstrap.it.ops.OnPremPackageContractTest.txt` com `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0`.
- **Contrato verificado**: builder `maven:3.9-eclipse-temurin-21 AS builder`, runtime `eclipse-temurin:21-jre`, `WORKDIR /build/backend` (raiz do reactor, onde fica `backend/pom.xml`), `-DskipTests` uma única vez no builder, `dependency:copy-dependencies`, JAR thin + `/app/app.jar:/app/deps/*`, `EXPOSE 8080`, `USER atlas:atlas`, `VOLUME /var/lib/atlas/storage`, ausência de `java -jar`/frontend/Nginx/OnlyOffice/licença/segredos literais.
- **Escopo**: somente teste de contrato, `docker/Dockerfile`, TASKS e estado; nenhum POM, produção, migration, frontend, compose, smoke, docs, CI, harness ou capacidade arquivada alterado; `docker build` não executado (validação estática); `backend/.flattened-pom.xml` e `backend/bootstrap/.flattened-pom.xml` restaurados ao HEAD; nenhum commit.

---

### Task `BE-02`: Compose app+PostgreSQL com healthchecks e secrets obrigatórios
*Mapped directly from PLAN.md*

- **Constraint Ref**: ADR-003, RF-C07-02, RNF-C07-01
- **Depends on (PLAN)**: BE-01
- **Dependency Type**: Hard
- **Layer**: Infrastructure
- **Task Type**: Infra
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `docker/docker-compose.onprem.yml`
- **Framework Detail**: Compose v2, `depends_on: condition: service_healthy`, `${VAR:?...}`

#### 📝 Context & Domain Impact
- **Description**: estender o teste de contrato para o compose e só então escrever o compose. Nenhuma configuração de domínio muda.
- **Domain Impact**: nenhum; apenas topologia de execução.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: exatamente 2 serviços (`app`, `postgres`); healthcheck no banco e no actuator; volumes nomeados; segredos sem default; `container_name` e project name não fixos.
- **Failure Mode**: app conecta antes do banco; dado some com `down`; senha `postgres/postgres` vaza no arquivo.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: compose íntegro
  - **Given** o Dockerfile de BE-01
  - **When** o teste de contrato lê `docker-compose.onprem.yml`
  - **Then** afirma 2 serviços, `pg_isready`, healthcheck HTTP em `/actuator/health`, `depends_on` saudável, volumes nomeados e `ATLAS_STORAGE_PATH=/var/lib/atlas/storage`
- **Scenario 2 (Failure Mode — segredo)**: env obrigatório
  - **Given** `POSTGRES_PASSWORD`, `JWT_PRIVATE_KEY` ou `JWT_PUBLIC_KEY` ausentes
  - **When** `docker compose --env-file ... config` é executado
  - **Then** falha nomeando a variável; nenhum literal de senha/chave existe no arquivo
- **Scenario 3 (Edge Case / Idempotência)**: isolamento
  - **Given** duas execuções com `--project-name` diferentes
  - **When** ambas sobem
  - **Then** não há colisão de contêiner/volume; porta é configurável por `ATLAS_HTTP_PORT`

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `OnPremPackageContractTest.java`: **primeiro**, escrever `composeHasTwoHealthyServicesAndNoHardcodedSecrets` (RED).
- [x] `docker/docker-compose.onprem.yml`: criar serviços, healthchecks, volumes, `build: { context: .., dockerfile: docker/Dockerfile }`, env `SPRING_DATASOURCE_*`, `JWT_*`, `ATLAS_STORAGE_PATH`, `ATLAS_HTTP_PORT`.
- [x] Verificar `docker compose config` sem env (falha esperada) e com env de teste (sucesso); reexecutar teste direcionado (GREEN).

#### 🏁 Definition of Done (DoD)
- [x] Teste RED antes do compose e GREEN depois.
- [x] Nenhuma credencial/chave literal; todo segredo usa `:?`.
- [x] Healthchecks presentes; `depends_on` condicionado ao health do banco.
- [x] Nenhum `container_name` fixo; volumes nomeados; porta parametrizada.
- [x] Nenhuma alteração em `docker-compose-postgresql.yml` (compose de dev permanece intacto).

#### 📌 Evidência de execução (2026-11-24)
- **RED**: `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q test -pl bootstrap -am -Dtest=OnPremPackageContractTest -Dsurefire.failIfNoSpecifiedTests=false` em `backend/`, antes de criar o compose e o `.dockerignore`: exit 1; `Tests run: 3, Failures: 2, Errors: 0, Skipped: 0`; falhas em `composeHasTwoHealthyServicesAndNoHardcodedSecrets` (`docker/docker-compose.onprem.yml deve existir...`) e `dockerignoreKeepsBuildContextLean` (`.dockerignore deve existir...`). O teste do Dockerfile já estava verde.
- **Ajuste de contrato após o primeiro GREEN**: a asserção de serviços usava `containsExactly("app", "postgres")`; o compose declara `postgres` antes de `app` e a ordem é irrelevante em Compose. Trocada por `containsExactlyInAnyOrder`, preservando a exigência de conjunto exato de 2 serviços. Nenhuma linha do compose foi alterada por isso.
- **GREEN direcionado**: mesmo comando: exit 0; `backend/bootstrap/target/surefire-reports/br.com.fusionlf.ecm.bootstrap.it.ops.OnPremPackageContractTest.txt` com `Tests run: 3, Failures: 0, Errors: 0, Skipped: 0`.
- **Suíte unitária**: `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q test` em `backend/`: exit 0; 137 relatórios Surefire somando `1386 testes, 0 falhas, 0 erros, 0 skips` (1383 anteriores + 3 do contrato).
- **Compose sem segredos**: `env -u POSTGRES_PASSWORD -u JWT_PRIVATE_KEY -u JWT_PUBLIC_KEY docker compose -f docker/docker-compose.onprem.yml config --quiet`: exit 1; mensagens nomeando `JWT_PRIVATE_KEY`, `JWT_PUBLIC_KEY` e `POSTGRES_PASSWORD` — nenhum default secreto.
- **Compose com env de teste gerado fora do repo**: `env POSTGRES_PASSWORD="$(openssl rand -hex 24)" JWT_PRIVATE_KEY="$(openssl rand -hex 48)" JWT_PUBLIC_KEY="$(openssl rand -hex 48)" docker compose -f docker/docker-compose.onprem.yml config --quiet`: exit 0 (`CONFIG_OK`). Valores efêmeros não foram gravados em arquivo nem ecoados.
- **Contrato verificado**: exatamente `app` e `postgres`; `postgres:16`; `pg_isready` e `GET /actuator/health` em healthchecks; `depends_on: postgres: condition: service_healthy`; volumes nomeados `postgres-data` e `atlas-storage`; `ATLAS_STORAGE_PATH=/var/lib/atlas/storage`; porta `${ATLAS_HTTP_PORT:-8080}:8080`; `build.context=..` e `dockerfile=docker/Dockerfile`; apenas `POSTGRES_DB`/`POSTGRES_USER` com default não-secreto; senha e chaves JWT com `${VAR:?...}`; sem `container_name`, `name:`, `COMPOSE_PROJECT_NAME` ou PEM literal.
- **Build context**: `.dockerignore` exclui `.git`, `.github`, `**/target`, `**/node_modules`, `frontend/node_modules`, `frontend/dist`, `.spec`, `.agents`, `.codex`, `*.log` e `**/*.log`, sem curinga global e sem excluir `backend/`, `docker/`, POMs ou `mvnw` usados pelo `COPY . .` + `WORKDIR /build/backend` do Dockerfile.
- **Escopo**: nenhum `docker compose up`, nenhum `docker build`, nenhuma alteração em produção Java, migrations, frontend, smoke IT, `docs/onprem`, POM, Dockerfile, CI, harness, C-05b/C-06/archive ou `docker-compose-postgresql.yml`; `backend/.flattened-pom.xml` e `backend/bootstrap/.flattened-pom.xml` restaurados ao HEAD; nenhum commit.

---

### Task `BE-03`: Smoke de subida isolada, health e 39 migrations
*Mapped directly from PLAN.md*

- **Constraint Ref**: ADR-004, RF-C07-03, RF-C07-06, RNF-C07-04
- **Depends on (PLAN)**: BE-02
- **Dependency Type**: Hard
- **Layer**: Integration
- **Task Type**: Test
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/ops/OnPremSmokeIT.java` casos (c), (g), (h); guarda de runtime em `OnPremPackageContractTest` e `backend/bootstrap/pom.xml` (ADR-007)
- **Framework Detail**: JUnit 5 + `ProcessBuilder` + `java.net.http.HttpClient`; Failsafe

#### 📝 Context & Domain Impact
- **Description**: escrever o IT RED antes de qualquer helper; provar que o compose sobe do zero, fica healthy e aplica as 39 migrations. Cleanup é parte do teste.
- **Domain Impact**: nenhum; valida infraestrutura e schema já existente.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: `--project-name atlas-ecm-onprem-<UUID>`, porta livre, segredos gerados, `down -v` em `finally`/`@AfterEach`. Sem `@SpringBootTest`, sem `AbstractIT`, sem `@Disabled`.
- **Failure Mode**: resíduo de volume; porta ocupada; health nunca fica UP; Flyway para em 38 migrations.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: subida limpa
  - **Given** nenhum contêiner do projeto de teste
  - **When** o IT executa `up -d --build --wait` com env efêmero
  - **Then** `/actuator/health` responde 200 UP e `flyway_schema_history` tem 39 linhas com terminal `v20261123001`
- **Scenario 2 (Failure Mode — env/health)**: falha explícita
  - **Given** segredo ausente ou banco unhealthy
  - **When** o IT tenta subir
  - **Then** falha com código de saída do compose, sem tentar registro; cleanup roda
- **Scenario 3 (Edge Case / Idempotência)**: cleanup
  - **Given** sucesso ou falha em qualquer etapa
  - **When** o teste termina
  - **Then** `docker compose --project-name <UUID> down -v` remove contêineres e volumes; segundo `up` com mesmo projeto não herda estado

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `it/ops/OnPremSmokeIT.java`: **primeiro**, escrever os testes (c), (g), (h) e vê-los falhar (RED — compose/helper ainda ausentes ou asserções não cumpridas).
- [x] Apenas depois, criar o helper privado de execução de comando e espera de health dentro do próprio IT (sem produção Java).
- [x] Gerar `POSTGRES_PASSWORD` e par RSA-2048 em memória; nunca gravá-los em arquivo committed.
- [x] Adicionar guarda de contrato para `spring-boot-starter-logging` runtime no POM do bootstrap (RED: 4 testes/1 falha; GREEN: 5/0/0/0 após ADR-007).
- [x] Adicionar verificação real em `OnPremSmokeIT`: `docker compose exec -T app sh -c 'ls /app/deps | grep -E "logback-(classic|core)"'`; a primeira subida com Docker (antes do Tomcat runtime) permaneceu `unhealthy`, registrando o RED da fatia.
- [x] Declarar `spring-boot-starter-logging` e `spring-boot-starter-tomcat` com escopo `runtime` em `backend/bootstrap/pom.xml` (ADR-007, aprovada pelo owner em 2026-11-25).
- [x] Reexecutar IT direcionado (GREEN) com Docker autorizado: 3/0/0/0.

**Comando de referência** (rama `backend/`):
```bash
JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q -Pintegration verify -pl bootstrap -am -Dit.test=OnPremSmokeIT -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false
```

#### 🏁 Definition of Done (DoD)
- [x] IT escrito antes do helper; RED documentado.
- [x] Health UP e 39 migrations provados por HTTP/JDBC real; `v20261123001` confirmado após a correção do classpath de runtime.
- [x] Projeto isolado e `down -v` executados inclusive em falha; o `@AfterEach` não produziu falha de cleanup nos 3 casos.
- [x] Nenhum `@Disabled`, nenhum skip, nenhum segredo impresso.
- [x] Relatório Failsafe nomeia `OnPremSmokeIT`.

#### 📌 Evidência de execução (2026-11-24)
- **Ressalva do review BE-02 fechada**: `OnPremPackageContractTest.dockerignoreKeepsBuildContextLean` passou a exigir `.env`, `*.pem`, `*.key` e `.aws`; RED antes da edição do `.dockerignore`: exit 1, `Tests run: 3, Failures: 1`, faltando os quatro padrões. Após incluí-los no `.dockerignore`: exit 0, `Tests run: 3, Failures: 0, Errors: 0, Skipped: 0`.
- **RED do smoke**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q -pl bootstrap -am test-compile` em `backend/`, com os três casos escritos e antes do helper: exit 1, 22 referências a métodos privados ausentes (`cannot find symbol`). O helper foi criado somente depois.
- **RED ambiental no sandbox**: o mesmo `-Pintegration verify ... -Dit.test=OnPremSmokeIT` sem autorização do daemon falhou em `ServerSocket(0)` (`Operação não permitida`) e no Docker (`permission denied`); o `tearDown` foi protegido para não gerar NPE quando o `setUp` não completa.
- **Gate real com Docker autorizado**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q -Pintegration verify -pl bootstrap -am -Dit.test=OnPremSmokeIT -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false` ⇒ exit 1; `backend/bootstrap/target/failsafe-reports/br.com.fusionlf.ecm.bootstrap.it.ops.OnPremSmokeIT.txt:4`: `Tests run: 3, Failures: 2, Errors: 0, Skipped: 0, Time elapsed: 373.1 s`. O caso (g) passou; (c) e (h) falharam com `exit=1` do `docker compose up -d --build --wait`: `container ...-app-1 is unhealthy`. Não houve falha de cleanup.
- **Causa raiz diagnosticada**: o runtime da imagem contém apenas `slf4j-api-2.0.18.jar` em `/app/deps` (131 jars), sem `logback-classic`/`logback-core`. Sem provider SLF4J o processo Spring Boot encerra a thread `main` silenciosamente e deixa somente a thread não-daemon do Quartz viva; `curl` em `localhost:8080/actuator/health` retorna conexão recusada. Thread dump (`SIGQUIT`) confirmou `DestroyJavaVM` e ausência da thread `main`.
- **Prova de causa única**: executando a mesma imagem com `logback-classic-1.5.34.jar` + `logback-core-1.5.34.jar` injetados apenas em container temporário de diagnóstico (fora do repo), a app iniciou em 5,2 s, aplicou as 39 migrations até `v20261123001` e o `docker compose run --rm ...` terminou com `Started AtlasEcmApplication`. `LOGGING_SYSTEM=none` e `-Dlogging.system=none` **não** contornam o defeito.
- **Bloqueio de escopo (histórico, superado em 2026-11-25)**: a correção exigia acrescentar o backend de logging ao runtime; o owner autorizou a Opção 1 no POM do bootstrap. Ver § "Fechamento ADR-007 (2026-11-25)" abaixo.
- **Suíte unitária**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q test` em `backend/`: exit 0; 137 relatórios Surefire somando `1386 testes, 0 falhas, 0 erros, 0 skips`.
- **Higiene**: `python3 -m json.tool workflow-state.json` OK; `git diff --check` limpo; `backend/.flattened-pom.xml` e `backend/bootstrap/.flattened-pom.xml` restaurados ao conteúdo de `HEAD`; nenhum commit.

#### 📌 Fechamento ADR-007 (2026-11-25)
- **Aprovação do owner**: Opção 1 — autorização para alterar `backend/bootstrap/pom.xml`, incluindo `org.springframework.boot:spring-boot-starter-logging` e `org.springframework.boot:spring-boot-starter-tomcat` com `<scope>runtime</scope>` (o Tomcat foi a segunda causa descoberta no gate real). Autorização limitada a esse POM, artefatos SDD, `workflow-state.json` e testes de contrato/smoke; sem commit.
- **RED da guarda de logging**: antes do POM, `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q test -pl bootstrap -am -Dtest=OnPremPackageContractTest -Dsurefire.failIfNoSpecifiedTests=false` em `backend/` ⇒ exit 1; `Tests run: 4, Failures: 1`; `[o bootstrap precisa declarar explicitamente spring-boot-starter-logging] Expected size: 1 but was: 0`.
- **Primeiro gate com logging (ainda vermelho)**: com logback no runtime, `env JAVA_HOME=... ./mvnw -q -Pintegration verify -pl bootstrap -am -Dit.test=OnPremSmokeIT ...` ⇒ exit 1; `Tests run: 3, Failures: 2`, `container ...-app-1 is unhealthy`, `Time elapsed: 342.8 s`. Diagnóstico com compose temporário mostrou `Started AtlasEcmApplication in 4.725 seconds` e as 39 migrations aplicadas, mas nenhuma linha de Tomcat e `curl: (56) Recv failure`. `dependency:tree -Dincludes='org.apache.tomcat.embed:*'` mostrou `spring-boot-starter-tomcat:provided`; `dependency:copy-dependencies -DincludeScope=runtime` copiava apenas `tomcat-embed-el`.
- **Segunda causa e correção**: `spring-boot-starter-tomcat` passou a ser declarado com `<scope>runtime</scope>` e `<version>${spring.boot.version}</version>` no mesmo POM (o `dependencyManagement` do reactor fixa o escopo `provided` sem versão). RED da guarda correspondente: exit 1, `Tests run: 5, Failures: 1`, `[o bootstrap precisa declarar explicitamente spring-boot-starter-tomcat no runtime] Expected size: 1 but was: 0`. Após a correção: `dependency:tree` mostra Tomcat e logback como `runtime`; `copy-dependencies` copia `logback-classic-1.5.38.jar`, `logback-core-1.5.38.jar`, `tomcat-embed-core-11.0.24.jar` e `tomcat-embed-websocket-11.0.24.jar`.
- **GREEN final do contrato**: mesmo comando direcionado ⇒ exit 0; `Tests run: 5, Failures: 0, Errors: 0, Skipped: 0`.
- **GREEN final do smoke**: `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q -Pintegration verify -pl bootstrap -am -Dit.test=OnPremSmokeIT -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false` em `backend/`, com Docker autorizado ⇒ exit 0; `backend/bootstrap/target/failsafe-reports/br.com.fusionlf.ecm.bootstrap.it.ops.OnPremSmokeIT.txt:4`: `Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 194.5 s`. XML confirma os três casos `(c)`, `(g)` e `(h)` sem `<failure>`, `<error>` ou `<skipped>`.
- **Suíte unitária final**: `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q test` em `backend/` ⇒ exit 0; 137 arquivos Surefire somando `1388 testes, 0 falhas, 0 erros, 0 skips` (1386 anteriores + 2 guardas de runtime).
- **ADR e rastreabilidade**: `SPEC.md` ADR-007 registra contexto, trade-off e aprovação do owner em 2026-11-25; `PLAN.md` §2.1/§2.3 e matriz ADR-007 refletem a decisão. `workflow-state.json` registra `next_phase=BE-04`.
- **Higiene**: `python3 -m json.tool workflow-state.json` OK; `git diff --check` limpo; `backend/.flattened-pom.xml` e `backend/bootstrap/.flattened-pom.xml` restaurados ao conteúdo de `HEAD`; nenhum commit. Nenhuma alteração em `dependencies/pom.xml`, Dockerfile, compose, lógica de produção Java, migrations, frontend, CI, C-05b/C-06/archive.

---

### Task `BE-04`: Smoke de registro, login, pasta e upload reais
*Mapped directly from PLAN.md*

- **Constraint Ref**: RF-C07-04, RF-C07-05, RF-C07-06, SPEC §5.2
- **Depends on (PLAN)**: BE-03
- **Dependency Type**: Hard
- **Layer**: Integration
- **Task Type**: Test
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: No
- **Artifact**: `it/ops/OnPremSmokeIT.java` casos (d), (e), (f)
- **Framework Detail**: `java.net.http.HttpClient` com JSON manual e multipart `multipart/form-data`

#### 📝 Context & Domain Impact
- **Description**: estender o mesmo IT para o fluxo do administrador inicial. O upload usa a pasta criada porque a raiz não aceita documento (SPEC §5.2).
- **Domain Impact**: nenhuma regra de domínio é alterada; apenas exercita endpoints já existentes.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: usar token retornado pelo login no header `Authorization: Bearer <jwt>`; não reusar o token do registro como atalho.
- **Failure Mode**: 300 em login sem `companyId`; 422/400 no upload por `parentFolderId` ausente/raiz; token inválido por chave efêmera.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: fluxo ponta a ponta
  - **Given** app healthy e tenant ainda não registrado
  - **When** o IT registra empresa+admin, faz login com `companyId`, cria pasta e envia um `.txt`
  - **Then** registro retorna 201 com `COMPANY_ADMIN`, login retorna 200 com JWT, pasta retorna 201 com `id`, upload retorna 201 com `currentVersion=1`
- **Scenario 2 (Failure Mode — auth)**: token ausente
  - **Given** uma requisição de criação de pasta sem `Authorization`
  - **When** o IT a envia
  - **Then** resposta é 401 e nenhuma pasta é criada
- **Scenario 3 (Edge Case / Idempotência)**: unicidade do tenant
  - **Given** slug/e-mail com sufixo UUID
  - **When** o fluxo roda duas vezes em projetos distintos
  - **Then** ambas terminam 201 sem conflito `409`

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `OnPremSmokeIT.java`: **primeiro**, escrever os casos (d), (e), (f) e executar RED antes do helper de requisições.
- [x] Depois, adicionar helpers privados de JSON/multipart no IT; enviar `title`, `parentFolderId`, `file`; omitir `documentTypeId` e `metadataJson`.
- [x] Afirmar status, `companyId`, `roles`, `accessToken` (somente tamanho, nunca o valor), `id` da pasta e `currentVersion=1` do documento; reexecutar GREEN.

#### 🏁 Definition of Done (DoD)
- [x] RED registrado antes da implementação dos helpers (por compilação: símbolos ausentes); RED por asserção capturado no upload real (500 / `MultipartException`).
- [x] Login real com `companyId`, não apenas token do registro.
- [x] Upload usa `parentFolderId` da pasta criada; raiz nunca usada para documento.
- [x] Nenhum log com token/senha/PEM; respostas e logs de diagnóstico passam por `safeText`.
- [x] Cleanup `down -v` continua executando em todas as fatias.

#### 📌 Evidência de execução (2026-11-25)
- **RED antes dos helpers**: `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q -pl bootstrap -am test-compile` em `backend/` ⇒ exit 1; 56 ocorrências de `cannot find symbol` em `OnPremSmokeIT.java` (`uniqueSuffix`, `registrationBody`, `postJson`, `postMultipart`, `jsonField`, `jsonNumber`, `jsonArray`, `folderCount`, `assertNoSensitiveLeak`). Nenhum helper de requisição existia nesse ponto.
- **Primeiro gate com os 6 casos**: mesmo comando canônico ⇒ exit 1; `Tests run: 6, Failures: 1, Errors: 0, Skipped: 0`. A única falha foi o upload da fatia (d): esperado 201, veio 500. Os casos (e) e (f) já estavam verdes.
- **Causa raiz (sem fix de sintoma)**: os logs do app no container registraram `Unexpected error type=MultipartException`; o corpo multipart montado pelo teste terminava o conteúdo do arquivo com `\n` antes do delimitador de fechamento. A especificação multipart exige CRLF antes de `--boundary--`. Correção mínima: `\r\n` após o conteúdo do arquivo, sem tocar produção, Dockerfile ou compose.
- **GREEN direcionado após a correção**: `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q -Pintegration verify -pl bootstrap -am -Dit.test=OnPremSmokeIT#adminRegistersLogsInCreatesFolderAndUploadsDocument -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false` em `backend/`, com Docker autorizado ⇒ exit 0; `OnPremSmokeIT.txt`: `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 97.84 s`.
- **GREEN final dos 6 casos**: `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q -Pintegration verify -pl bootstrap -am -Dit.test=OnPremSmokeIT -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false` em `backend/`, com Docker autorizado ⇒ exit 0; `backend/bootstrap/target/failsafe-reports/br.com.fusionlf.ecm.bootstrap.it.ops.OnPremSmokeIT.txt:4`: `Tests run: 6, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 123.3 s`. XML confirma os cinco casos anteriores e os novos `(d)`, `(e)` e `(f)`, sem `<failure>`, `<error>` ou `<skipped>`.
- **Contratos provados**: (d) registro 201 com `COMPANY_ADMIN` e `companyId`, login real 200 com `companyId`, criação de pasta 201 com `id`, upload 201 na pasta com `currentVersion=1`; o JWT do registro é lido apenas para provar que existe e nunca é usado no `Authorization`. (e) `POST /internal/folders` sem `Authorization` devolve 401 e `COUNT(*) FROM folders WHERE name = '<único>'` não muda. (f) dois registros com sufixos UUID distintos devolvem 201 sem 409, com `slug`, `companyId` e e-mail distintos; cada caso roda em projeto Compose isolado, portanto a não-colisão também é exercitada entre execuções.
- **Formato seguido no código**: `DocumentResponseDTO` expõe `currentVersion`; `FolderSaveDTO` aceita `parentId=null` para criar sob a raiz; `DocumentControllerV1.create` recebe `title`, `parentFolderId` e `file` como parâmetros de formulário. Nenhum controller, service ou DTO foi alterado.
- **Suíte unitária final**: `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q test` em `backend/` ⇒ exit 0; 137 relatórios Surefire somando `1388 testes, 0 falhas, 0 erros, 0 skips`.
- **Ressalvas do review BE-03 fechadas**: (1) `backend/bootstrap/.flattened-pom.xml` foi restaurado ao conteúdo exato de `HEAD` (`git diff --quiet -- backend/bootstrap/.flattened-pom.xml` ⇒ 0); a redação de higiene deste ciclo agora nomeia os dois POMs gerados, não só o da raiz. (2) a aprovação da Opção 1 passa a dizer explicitamente que autorizou alterar `backend/bootstrap/pom.xml`, incluindo `spring-boot-starter-logging` e `spring-boot-starter-tomcat` em `runtime`.
- **Escopo**: somente `OnPremSmokeIT.java`, artefatos SDD do ciclo, `workflow-state.json` e restauração do POM gerado; nenhum commit, nenhuma migration, frontend, Dockerfile, compose, `.dockerignore`, produção Java, CI ou capacidade arquivada alterada neste lote.

---

### Task `BE-05`: Runbook `docs/onprem.md` e execução literal na bancada
*Mapped directly from PLAN.md*

- **Constraint Ref**: ADR-005, RF-C07-07, RNF-C07-02
- **Depends on (PLAN)**: BE-04
- **Dependency Type**: Hard
- **Layer**: Documentation
- **Task Type**: Infra/Doc
- **Priority**: P1
- **Risk Level**: Medium
- **Parallelizable**: No
- **Artifact**: `docs/onprem.md`
- **Framework Detail**: Markdown, Compose v2, `docker save`/`load`

#### 📝 Context & Domain Impact
- **Description**: testar o contrato do documento antes de escrevê-lo; depois executar literalmente como humano e cronometrar.
- **Domain Impact**: nenhum.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: documentação não pode conter senha/chave real, nem comando que desative healthcheck, nem passo que esconda erro. Instalação offline exige imagens pré-carregadas.
- **Failure Mode**: operador segue o doc em VM sem rede e `pull` falha; operador roda `down` sem `-v` e acha que limpou.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: runbook executável
  - **Given** VM com Docker 24+/compose v2 e imagens carregadas
  - **When** o humano copia os comandos do doc literalmente
  - **Then** sobe app+DB, valida health, registra admin, faz login, cria pasta, sobe documento e desce com `down -v` em ≤30 min
- **Scenario 2 (Failure Mode — air-gap)**: imagem ausente
  - **Given** VM sem internet e sem `docker load`
  - **When** o operador executa o `up`
  - **Then** o doc já avisou o pré-requisito e a falha é atribuível ao pré-carregamento, não a erro de código
- **Scenario 3 (Edge Case / Idempotência)**: reinstalação
  - **Given** projeto anterior foi removido com `down -v`
  - **When** o runbook é repetido
  - **Then** novo tenant é criado sem resíduo do anterior

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `OnPremPackageContractTest.java`: **primeiro**, escrever `runbookIsLiteralAndAirGapReady` (RED).
- [x] `docs/onprem.md`: escrever pré-requisitos, lista de imagens, `.env` de exemplo sem valores reais, comandos `up -d --build --wait`, verificação passo a passo, `down -v`, aviso de perda de dados.
- [ ] Executar literalmente na bancada com cronômetro; registrar duração, versão do Docker e resultado HITL. **Pendente: operador humano não disponível neste lote; não reivindicado.**

#### 🏁 Definition of Done (DoD)
- [x] Teste de contrato RED antes do documento e GREEN depois.
- [x] Nenhum segredo real no documento.
- [x] Comandos copiáveis, sem placeholders não explicados.
- [x] Air-gap declarado com as três imagens.
- [ ] Execução humana registrada com tempo ≤30 min: **HITL pendente**; o green do `OnPremSmokeIT` prova o fluxo automatizado, não a bancada. BE-05 fica `Done` para a entrega documental; o critério (i) só fecha com operador.

**Evidência BE-05 (2026-11-25, sem commit)**
- **RED do contrato**: `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q test -pl bootstrap -am -Dtest=OnPremPackageContractTest#runbookIsLiteralAndAirGapReady -Dsurefire.failIfNoSpecifiedTests=false` em `backend/` ⇒ exit 1; `Tests run: 1, Failures: 1, Errors: 0, Skipped: 0`; `AssertionFailedError: docs/onprem.md deve existir na raiz do repositório`, antes da criação do runbook.
- **GREEN do contrato**: mesmo comando após `docs/onprem.md` ⇒ exit 0; relatório `backend/bootstrap/target/surefire-reports/br.com.fusionlf.ecm.bootstrap.it.ops.OnPremPackageContractTest.txt` com `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0`. O contrato afirma imagens `maven:3.9-eclipse-temurin-21`/`eclipse-temurin:21-jre`/`postgres:16`, `docker save`/`docker load`, Docker 24+ e Compose v2, compose real, `up -d --build --wait`, `down -v` com aviso de perda de dados, HITL, variáveis obrigatórias com placeholders, ausência de PEM, health `"status":"UP"`, `39|39|20261123001`, registro/login/pasta/upload com `currentVersion` e critério `≤ 30 min`.
- **Ressalva do review BE-04 fechada**: `assertNoSensitiveLeak` em `OnPremSmokeIT.java` passou a inspecionar o texto original e os valores efêmeros antes de qualquer `safeText`/`redact`; também cobre a forma compactada de chaves com whitespace. Nenhuma mensagem de falha expõe o valor.
- **Drift documental fechado**: `SPEC.md` e esta `TASKS.md` agora dizem `currentVersion=1`, como `DocumentResponseDTO` e o smoke green de BE-04. Nenhuma produção ou teste de API foi alterado.
- **HITL**: não executado neste lote por ausência de operador; registrado honestamente como pendente em `workflow-state.json`. A bancada deve cronometrar ≤30 min e anotar versão do Docker/Compose e resultado de cada etapa antes de reivindicar o critério (i).
- **Contrato completo e suíte unitária**: com o runbook presente, `OnPremPackageContractTest` fecha `Tests run: 6, Failures: 0, Errors: 0, Skipped: 0`; `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q test` em `backend/` ⇒ exit 0; 137 relatórios Surefire somando `1389 testes, 0 falhas, 0 erros, 0 skips` (1388 anteriores + 1 caso BE-05).
- **Escopo**: somente teste de contrato, novo `docs/onprem.md`, `OnPremSmokeIT.java`, artefatos SDD do ciclo e `workflow-state.json`; nenhum Dockerfile, compose, `.dockerignore`, POM de produção, produção Java, migration, frontend, CI, C-05b/C-06/archive ou commit. Os POMs gerados `backend/.flattened-pom.xml` e `backend/bootstrap/.flattened-pom.xml` foram restaurados ao conteúdo exato de `HEAD` (`git diff --quiet` ⇒ 0 em ambos).

**Correção do review BE-05 (2026-11-25, sem commit)**
- **Bloqueante fechado**: `OnPremSmokeIT.java` não passa mais `loginToken` como `extra` proibido em `assertNoSensitiveLeak`; o corpo legítimo do login continua fazendo parte do texto inspecionado, mas o JWT devolvido ao próprio teste não é tratado como vazamento. A prova de uso do token foi preservada: `postJson("/internal/folders", ..., loginToken)` e `postMultipart("/internal/documents", ..., loginToken)` continuam usando o token do login no header. `assertNoSensitiveLeak` continua inspecionando o texto original contra segredos efêmeros, senha e PEM, e `assertNoSecretLeak` continua verificando a saída do Compose.
- **GREEN do smoke após a correção**: `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q -Pintegration verify -pl bootstrap -am -Dit.test=OnPremSmokeIT -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false` em `backend/`, com Docker autorizado ⇒ exit 0. Relatório `backend/bootstrap/target/failsafe-reports/br.com.fusionlf.ecm.bootstrap.it.ops.OnPremSmokeIT.txt`: `Tests run: 6, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 186.8 s`; XML com 6 `<testcase>` e nenhum `<failure>`, `<error>` ou `<skipped>`. Mtime do relatório `09:38:06` posterior à edição do teste `09:32:48`.
- **Suíte unitária**: `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q test` em `backend/` ⇒ exit 0; 137 relatórios Surefire somando `1389 testes, 0 falhas, 0 erros, 0 skips`.
- **🟠 do review fechados**: a whitelist planejada de BE-06 admite explicitamente `backend/bootstrap/pom.xml` como único POM autorizado em C-07 por ADR-007/aprovação do owner em 2026-11-25; qualquer outro POM continua proibido. `SPEC.md` agora cita ADR-001…ADR-007.
- **Higiene e estado**: `python3 -m json.tool workflow-state.json` OK; `git diff --check` limpo; `backend/.flattened-pom.xml` e `backend/bootstrap/.flattened-pom.xml` restaurados ao conteúdo exato de `HEAD` (`git diff --quiet` ⇒ 0 em ambos); `next_phase` permanece `BE-06`.
- **Escopo**: somente `OnPremSmokeIT.java`, `SPEC.md`, `TASKS.md` e `workflow-state.json`; nenhum Dockerfile, compose, `.dockerignore`, `docs/onprem.md`, POM de produção, produção Java, migration, frontend, CI, C-05b/C-06/archive ou commit.

---

### Task `BE-06`: Gate canônico, varredura de escopo e fechamento SDD
*Mapped directly from PLAN.md*

- **Constraint Ref**: RF-C07-08, RNF-C07-03, RNF-C07-04, RNF-C07-05
- **Depends on (PLAN)**: BE-05
- **Dependency Type**: Hard
- **Layer**: Integration
- **Task Type**: Test
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `VERIFY.md`, `workflow-state.json`, relatório do gate
- **Framework Detail**: `mvn clean install`, Failsafe, `git diff --name-only`

#### 📝 Context & Domain Impact
- **Description**: confirmar que o pacote não vazou para código de produção e que o gate canônico inclui o IT sem desativação.
- **Domain Impact**: nenhuma alteração de domínio permitida; a varredura falha se houver.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: `mvn clean install` sem `-DskipTests`/`-DskipITs`; `OnPremSmokeIT` no Failsafe; whitelist de arquivos alterados apenas `docker/`, `docs/`, testes de pacote, artefatos SDD, `workflow-state.json` e `backend/bootstrap/pom.xml` (único POM autorizado em C-07 por ADR-007/aprovação do owner em 2026-11-25); qualquer outro POM continua proibido.
- **Failure Mode**: IT desativado, gate pulado, migration/frontend/CI alterados sem rastreio.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: gate canônico
  - **Given** BE-01…BE-05 completos
  - **When** `mvn clean install` roda com JDK 21 + Docker
  - **Then** termina verde e o Failsafe contém `OnPremSmokeIT` 0/0/0
- **Scenario 2 (Failure Mode — skip)**: desativação
  - **Given** `@Disabled` em `OnPremSmokeIT` ou `-DskipITs` no gate
  - **When** a varredura roda
  - **Then** falha; nenhum fechamento SDD é permitido
- **Scenario 3 (Edge Case / Idempotência)**: escopo
  - **Given** a whitelist do ciclo
  - **When** `git diff --name-only` contém arquivo de produção diferente de `backend/bootstrap/pom.xml` (ADR-007), migration, frontend, `.github/`, `harness.config.json`, C-05b/C-06/archive ou qualquer outro POM
  - **Then** falha com nome do arquivo; nenhum commit é criado automaticamente

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] Gate canônico executado diretamente após os REDs documentados de BE-01/BE-03/BE-04/BE-05; o teste adicional `canonicalGateIncludesSmokeAndScopeIsClean` **não foi criado** neste ciclo e isso não é reivindicado. A cobertura efetiva é o `OnPremPackageContractTest` (6/0/0/0), o `OnPremSmokeIT` no Failsafe (6/0/0/0) e a varredura de escopo registrada abaixo.
- [x] Depois do gate, revisar relatórios, gerar `VERIFY.md` com Completeness/Correctness/Coherence e atualizar estado.
- [x] Arquivar o ciclo com VERIFY aprovado com ressalva HITL; sem `git commit`.

#### 🏁 Definition of Done (DoD)
- [x] Gate final GREEN após os REDs históricos das correções de empacotamento e do smoke; nenhum teste de contrato de gate adicional foi escrito (declarado acima).
- [x] `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -B clean install` em `backend/` verde com IT incluído e sem skip: `BUILD SUCCESS`, 49 módulos, 07:44 min, Docker 29.8.1/PostgreSQL.
- [x] `git diff --name-only` dentro da whitelist: `docker/`, `docs/`, testes de pacote, artefatos SDD, `workflow-state.json`, `.dockerignore` e `backend/bootstrap/pom.xml` (único POM autorizado por ADR-007); nenhuma migration, frontend, CI, código de produção ou outro POM.
- [x] VERIFY **APROVADO COM RESSALVA HITL** (não 3/3 irrestrito); ponteiros `c07_*` atualizados para o archive; nenhum commit.

**Evidência BE-06 (2026-11-25, sem commit)**
- **Gate canônico**: `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -B clean install` em `backend/` ⇒ exit 0, `BUILD SUCCESS`, 49 módulos, 07:44 min, com Docker 29.8.1 e PostgreSQL/Testcontainers. Sem `-DskipTests`, sem `-DskipITs`, sem `-Pintegration` e sem `@Disabled` no smoke.
- **Suíte completa**: Surefire **1389** testes + Failsafe **912** completados = **2301**, `0 falhas / 0 erros / 0 skips` nos relatórios e no log do gate.
- **Smoke real**: `OnPremSmokeIT` **6/0/0/0**, `180,1 s`; compose real com 39 migrations até `v20261123001`, registro/login/pasta/upload reais, 401 sem `Authorization`, dois tenants com sufixo UUID sem conflito e cleanup `down -v` idempotente.
- **Contrato estático**: `OnPremPackageContractTest` **6/0/0/0** — Dockerfile multi-stage API-only e JAR thin, compose de 2 serviços com healthchecks/segredos `:?`/volumes, `.dockerignore`, logging runtime e Tomcat runtime (ADR-007), runbook sem segredos reais.
- **Reviews**: BE-01 ✅, BE-02 ✅ (`curl` verificado na imagem runtime), BE-03 🟠 corrigido (ADR-007: logging e Tomcat em `runtime`), BE-04 🟠 corrigido (CRLF no corpo multipart do teste), BE-05 🔴 corrigido (`loginToken` não tratado como vazamento) e smoke revalidado. Nenhum 🔴 técnico remanescente.
- **HITL pendente**: `docs/onprem.md` não foi executado literalmente por operador humano com cronômetro; o critério (i) permanece aberto. O green do smoke automatizado prova o fluxo, não a bancada.
- **Escopo e higiene**: `backend/.flattened-pom.xml` e `backend/bootstrap/.flattened-pom.xml` restaurados ao conteúdo exato de `HEAD` (`git diff --quiet` ⇒ 0 em ambos); `git diff --check` limpo; `python3 -m json.tool workflow-state.json` OK; nenhum commit.

---

## 5. Coverage Validation

### 5.1 RF → Task (espelho de PLAN §10.1)
| RF/RNF | Task | Coberto? |
|---|---|---|
| RF-C07-01 | BE-01 | ✅ |
| RF-C07-02 | BE-02 | ✅ |
| RF-C07-03 | BE-03 | ✅ |
| RF-C07-04 | BE-04 | ✅ |
| RF-C07-05 | BE-04 | ✅ |
| RF-C07-06 | BE-03, BE-04 | ✅ |
| RF-C07-07 | BE-05 | ✅ |
| RF-C07-08 | BE-06 | ✅ |
| RNF-C07-01 | BE-01, BE-02, BE-03 | ✅ |
| RNF-C07-02 | BE-05 | ✅ |
| RNF-C07-03 | BE-06 | ✅ |
| RNF-C07-04 | BE-03, BE-04, BE-06 | ✅ |
| RNF-C07-05 | BE-06 | ✅ |

### 5.2 Critérios de pronto do roadmap → Task
| Critério (PRD:407 / roadmap:405) | Task | Casos |
|---|---|---|
| Dockerfile + compose (app+PostgreSQL) sobem do zero em single-tenant | BE-01, BE-02, BE-03 | (a), (b), (c) |
| `OnPremSmokeIT`: Flyway, admin autentica, cria pasta, sobe documento | BE-03, BE-04 | (c), (d), (e), (f), (g), (h) |
| Documentação executada literalmente por humano na bancada | BE-05 | (i) |
| `mvn clean install` verde (critério comum) | BE-06 | (j) |

### 5.3 Decisões de empacotamento registradas (role do revisor)
| Decisão | Onde está registrada |
|---|---|
| API-only sem frontend/license/quota | PROPOSAL §2/§3, SPEC ADR-001, PLAN §2.2, TASKS BE-01 |
| JAR thin + classpath explícito, sem POM | PROPOSAL §1/§6, SPEC ADR-002, PLAN §3, TASKS BE-01 |
| `-DskipTests` apenas no builder; gate sem skip | PROPOSAL §3, SPEC ADR-002/§7.2, PLAN §2.3, TASKS BE-01/BE-06 |
| Secrets por env `:?`, sem literal | SPEC ADR-003/§4, PLAN §3, TASKS BE-02 |
| Projeto isolado + porta efêmera + `down -v` | SPEC ADR-004/§7, PLAN §3, TASKS BE-03 |
| Upload exige pasta (raiz não aceita documento) | SPEC §5.2, PLAN §3, TASKS BE-04 |
| Air-gap exige imagens pré-carregadas | SPEC ADR-005/§8.5, PLAN §3, TASKS BE-05 |
| Sem domínio/migration/RBAC/evento | SPEC ADR-006, PLAN §9, TASKS BE-06 |

### 5.4 Checklist
- [x] Todas as tasks do PLAN convertidas.
- [x] Todos os RF/RNF e critérios de pronto mapeados.
- [x] Cada task tem cenário de sucesso, falha e borda/idempotência.
- [x] Cada task lista teste antes da implementação.
- [x] Grafo sem ciclos e sem órfãs.
- [x] Nenhuma macro-tarefa inventada além das 6 do PLAN.

## 6. Plan Feedback

- **Sem contradição bloqueante**: a janela vigente é `2026-11-27 → 2026-12-02` (`REBASELINE-2026-11-18.md:15,56`). Datas `11-25→11-30` em PRD/roadmap §6.1.2 estão explicitamente rotuladas como registro histórico superado; não foram usadas.
- **Ponto sensível descoberto no código**: JAR `bootstrap` é thin. Registrado como decisão de empacotamento (ADR-002); não houve invento de `fat JAR` nem alteração de POM.
- **Ponto sensível descoberto no código**: `requireParentFolder` rejeita `null` e raiz. O smoke cria pasta antes do upload (SPEC §5.2 / BE-04).
- **Não verificado nesta fase**: nenhum build, teste, Docker, compose, migration ou execução de bancada foi realizado. Apenas artefatos SDD e estado foram escritos.
- **Ambiente**: Docker indisponível no sandbox (`permission denied` em `/var/run/docker.sock`); execução fica condicionada ao daemon autorizado na fase de execução.
- **Selo do harness**: ausente conforme `AGENTS.md`; não afeta este planejamento, mas permanece pendente para contraprova do gate.
