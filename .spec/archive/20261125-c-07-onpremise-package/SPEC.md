# Architecture & Software Specification — C-07: Pacote on-premise single-tenant (API-only)

> **Versão**: v1.1 — 2026-11-25 (ADR-007: runtime explícito do bootstrap)
> **ID**: `c-07-onpremise-package`
> **Janela**: 2026-11-27 → 2026-12-02 (proveniência: `REBASELINE-2026-11-18.md:15,56`)
> **Escopo aprovado**: **Opção A — pacote API-only**. Frontend embutido, OnlyOffice, license server, quota, RBAC novo e mudanças de domínio/controller/migration estão **fora**.

## 1. Architecture Decision Records (ADRs)

### ADR-001 — Pacote API-only, sem frontend
- **Decisão**: a imagem contém somente a API Spring Boot e suas dependências. Não há Nginx, SPA, OnlyOffice nem license server nesta capacidade.
- **Contexto**: C-07 é uma capacidade de **embalagem** (M, Onda 1), não uma feature de produto. O cliente on-premise piloto consome a API; a interface virá em capacidade futura.
- **Trade-offs**: entrega rápida e verificável vs. experiência de usuário final incompleta. Aceito porque o critério de pronto fala em subida do zero + fluxo API de registro/login/pasta/upload.

### ADR-002 — Build multi-stage com JAR thin e classpath explícito
- **Decisão**: `docker/Dockerfile` usa builder `maven:3.9-eclipse-temurin-21` e runtime `eclipse-temurin:21-jre`. O builder executa `mvn -B -DskipTests clean install` e `mvn -B -pl bootstrap dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory=/build/deps`. O runtime copia `backend/bootstrap/target/atlas-ecm-bootstrap-*.jar` para `/app/app.jar`, copia `/build/deps` para `/app/deps` e inicia com `java -cp "/app/app.jar:/app/deps/*" br.com.fusionlf.ecm.AtlasEcmApplication`.
- **Contexto**: evidência no repositório — `unzip -p backend/bootstrap/target/atlas-ecm-bootstrap-1.0.0-SNAPSHOT.jar META-INF/MANIFEST.MF` não contém `Main-Class`/`Start-Class`, e não há `spring-boot-maven-plugin` em nenhum POM. O JAR do bootstrap é **thin**.
- **Trade-offs**: evita mudança de POM (fora de escopo) ao custo de um classpath longo e de copiar dependências. `-DskipTests` no builder é **somente empacotamento**; o gate canônico `mvn clean install` continua sem skip e com `OnPremSmokeIT`.
- **Alternativa rejeitada (registro histórico, anterior à ADR-007)**: adicionar repackage plugin ao `bootstrap/pom.xml` para gerar fat JAR — violaria a constraint original de não alterar POMs neste ciclo; a ADR-007 autorizou depois uma alteração pontual e explícita no POM do bootstrap.

### ADR-003 — Compose com healthchecks, volumes e segredos por env
- **Decisão**: `docker/docker-compose.onprem.yml` define `postgres` (`postgres:16`) e `app`. Banco com `POSTGRES_DB`/`POSTGRES_USER`/`POSTGRES_PASSWORD` obrigatórios via `${VAR:?...}`, volume nomeado e healthcheck `pg_isready`. App com `depends_on: postgres: condition: service_healthy`, env de datasource/JWT/storage, healthcheck em `GET /actuator/health`, volume nomeado em `/var/lib/atlas/storage` e porta `${ATLAS_HTTP_PORT:-8080}:8080`.
- **Contexto**: `application.properties` já consome `SPRING_DATASOURCE_URL/USERNAME/PASSWORD`, `JWT_PRIVATE_KEY/JWT_PUBLIC_KEY`, `ATLAS_STORAGE_PATH` e `atlas.acl.*`; `management.endpoint.health.group.readiness.include=readinessState,aclReadiness`.
- **Trade-offs**: configuração explícita e fail-fast (variáveis ausentes impedem `up`) vs. conveniência de defaults. Defaults de credencial são proibidos; apenas nomes de DB/usuario e porta podem ter default não secreto.
- **Isolamento**: o compose não fixa `container_name` nem `project name`; o chamador define `--project-name` (ou `COMPOSE_PROJECT_NAME`). O IT usa sufixo UUID e porta efêmera.

### ADR-004 — Smoke test como código, com cleanup obrigatório
- **Decisão**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/ops/OnPremSmokeIT.java` é um `*IT.java` do Failsafe que orquestra `docker compose` por `ProcessBuilder`, usa `java.net.http.HttpClient` para chamadas HTTP reais, gera segredos efêmeros e executa `docker compose --project-name <único> down -v` em `finally`/`@AfterEach`.
- **Contexto**: `mvn clean install` já roda Failsafe em `bootstrap`; o comando canônico deve conter o IT sem `@Disabled` e sem `-DskipITs`.
- **Trade-offs**: a dependência de Docker já é pré-condição do repositório; o IT não usa `AbstractIT`/Testcontainers porque o alvo é o compose real, não um container gerenciado pelo JUnit.
- **Regra de ouro**: se o cleanup falhar, o teste falha — nunca silencia resíduo de volume/contêiner.

### ADR-005 — Runbook air-gap e verificação humana
- **Decisão**: `docs/onprem.md` lista as imagens a pré-carregar (`maven:3.9-eclipse-temurin-21`, `eclipse-temurin:21-jre`, `postgres:16`), um `.env` de exemplo **sem valores reais**, comandos `up`/`down`, verificação passo a passo e critério ≤30 min.
- **Contexto**: o roadmap promete "instala numa VM sem internet"; o PRD exige documentação executada literalmente por humano na bancada.
- **Trade-offs**: documentação mais longa vs. instalador guiado. Sem instalador gráfico nesta capacidade.

### ADR-006 — Nenhuma mudança de domínio, migration, RBAC ou eventos
- **Decisão**: C-07 não cria migration, não altera tabelas, não adiciona permissão, não publica/consome evento e não toca controllers/services. Reutiliza os 39 scripts Flyway existentes e os endpoints já versionados.
- **Contexto**: as fronteiras de C-07 são de distribuição; any mudança de domínio inflaria o escopo e invalidaria a rastreabilidade da Onda 1.
- **Trade-offs**: nenhum ganho de funcionalidade nova; risco de desvio de escopo é mitigado por teste de varredura em BE-06.

### ADR-007 — Runtime logging explícito no bootstrap
- **Decisão**: `backend/bootstrap/pom.xml` declara explicitamente `org.springframework.boot:spring-boot-starter-logging` e `org.springframework.boot:spring-boot-starter-tomcat` com `<scope>runtime</scope>`. O starter Tomcat usa `${spring.boot.version}` porque o `dependencyManagement` do reactor fixa apenas o escopo `provided` desse artefato, sem versão. Dockerfile, compose, BOM (`dependencies/pom.xml`), lógica de produção Java e migrations permanecem inalterados.
- **Contexto**: o JAR do bootstrap é thin e o builder copia somente dependências de runtime para `/app/deps`. O gate real de BE-03 em 2026-11-24/25 mostrou duas causas encadeadas: (1) sem `logback-classic`/`logback-core`, a thread `main` terminava silenciosamente e nenhuma migration era aplicada; (2) após incluir logback, a app iniciava e aplicava as 39 migrations, mas `spring-boot-starter-tomcat` continuava `provided`, então não havia servlet container, a porta 8080 não abria e o healthcheck permanecia `unhealthy`. O diagnóstico foi confirmado por `dependency:tree`, `dependency:copy-dependencies`, logs reais do container e execução de `curl` dentro/fora dele.
- **Trade-offs**: aceita-se uma alteração pontual no POM do bootstrap — antes considerada fora de escopo — para que o pacote entregue seja executável. Mantém-se o JAR thin e o classpath explícito; o custo é declarar no consumidor final dependências que o BOM marcou como `provided`. Alternativas rejeitadas: fat JAR (mudaria o contrato de empacotamento), copiar jars manualmente no Dockerfile (duplicaria a gestão de dependências) e desligar o healthcheck (mascararia a falha).
- **Aprovação do owner**: 2026-11-25 — Opção 1 autorizada para alterar `backend/bootstrap/pom.xml`, incluindo `spring-boot-starter-logging` e `spring-boot-starter-tomcat` em `runtime`, além de artefatos SDD, `workflow-state.json` e testes de contrato/smoke. Registrada nesta ADR após a redescoberta do segundo componente do classpath de runtime.
- **Verificação**: `OnPremPackageContractTest` exige os dois starters com escopo `runtime`; `OnPremSmokeIT` confirma `logback-classic`/`logback-core` dentro de `/app/deps` e exige `/actuator/health` UP com 39 migrations até `v20261123001`.

## 2. Domain Context, Tenant Strategy & Provisioning

- **Bounded Context**: `ops/packaging` (infraestrutura de entrega). Não é um bounded context de domínio; não possui agregados próprios.
- **System Type**: API-only distribution do monólito modular Atlas ECM.
- **Tenant Provisioning**: **single-tenant por instalação** (N=1). O tenant é criado em runtime por `POST /internal/registrations`, que já cria empresa + admin + membro ativo + raiz utilizável (`rootGrantSeeder.seedRoot`) e emite JWT. Nenhum código novo de provisioning.
- **Tenant Lifecycle (do pacote)**: `imagem construída` → `compose up (DB healthy → app healthy)` → `registro do tenant` → `operação` → `compose down -v` (destruição do volume, sem recuperação). Não há suspend/offboard nesta capacidade.
- **Migrations**: 39 scripts aplicados por Flyway no banco vazio; último `V20261123001__document_version_kind.sql` (`v20261123001`). Nenhum script novo e nenhum script existente editado.

## 3. Identity & Access Management (IAM)

- **Identity Provider (IdP)**: o projeto usa `AuthenticationProvider` local (BCrypt) por trás de uma porta; C-07 não troca o provedor.
- **Protocol**: JWT RS256 já implementado. Chaves PEM vêm de `JWT_PRIVATE_KEY`/`JWT_PUBLIC_KEY`; quando vazias, o app gera par efêmero com WARN — **no pacote on-premise os env são obrigatórios**, para não depender de chave volátil.
- **MFA Strategy**: fora de escopo (C-20).
- **Session & Token Management**: token de 900s retornado por registro/login; sem refresh novo. Nenhuma revogação distribuída nova.
- **RBAC Matrix (inalterado)**:
| Rota/comando | Papel | Permissão existente | Escopo |
|---|---|---|---|
| `POST /internal/registrations` | anônimo | `permitAll` | criação do único tenant |
| `POST /internal/auth/login` | anônimo | `permitAll` | autenticação real |
| `POST /internal/folders` | `COMPANY_ADMIN` | `FOLDER_WRITE` | tenant corrente |
| `POST /internal/documents` (multipart) | `COMPANY_ADMIN` | `DOCUMENT_WRITE` | tenant corrente, pasta obrigatória |
| `GET /actuator/health/**` | anônimo | `permitAll` | healthcheck |

## 4. Security, Key Management & Disaster Recovery

- **Key Management**: chaves JWT e senha do PostgreSQL são exclusivamente env/arquivo de ambiente do operador. Compose usa `${JWT_PRIVATE_KEY:?...}`, `${JWT_PUBLIC_KEY:?...}`, `${POSTGRES_PASSWORD:?...}`; nenhum literal, nenhum default secreto, nenhuma chave no Dockerfile.
- **Key Lifecycle**: rotação chave ainda não é capacidade C-07; o runbook recomenda gerar par RSA-2048 por instalação e guardar o `.env` fora da imagem.
- **Backup/DR**: volumes nomeados são persistentes enquanto o projeto Compose existir. `down -v` **apaga** o banco e o storage; o runbook alerta. RTO/PITR ficam fora do escopo (plataforma ainda não define BDR).
- **Logs**: IT não imprime tokens, senhas ou PEM; falhas de `ProcessBuilder` registram apenas código de saída e linhas sanitizadas.

## 5. Data Model & Topology

### 5.1 ERD
**N/A justificado**: C-07 não cria, altera ou remove entidade/coluna. ERD de domínio permanece o da Onda 1. Topologia de deployment relevante:

```mermaid
flowchart LR
    H[Operador / OnPremSmokeIT] -->|HTTP 8080| A[app: Atlas ECM API]
    A -->|JDBC| P[(postgres:16)]
    A -->|files| V[(volume atlas storage)]
    P -->|Flyway 39 migrations| D[(banco atlas_ecm)]
```

### 5.2 Contratos HTTP consumidos (não alterados)
| Método | Path | Corpo/parâmetros | Resultado esperado |
|---|---|---|---|
| `GET` | `/actuator/health` | — | `200`, `status=UP` (readiness inclui ACL) |
| `POST` | `/internal/registrations` | `{ company: { legalName, tradeName, document, slug? }, admin: { name, email, password } }` | `201`, `companyId`, `accessToken`, `roles` contém `COMPANY_ADMIN` |
| `POST` | `/internal/auth/login` | `{ email, password, companyId }` | `200`, `accessToken`, `companyId` |
| `POST` | `/internal/folders` | `{ name, parentId: null }` | `201`, `id` da pasta criada sob a raiz |
| `POST` | `/internal/documents` | multipart: `title`, `parentFolderId=<id da pasta>`, `file`, `documentTypeId` ausente, `metadataJson` ausente | `201`, `id`, `currentVersion=1` |

**Restrição descoberta no código (não é mudança)**: `DocumentServiceImpl.requireParentFolder` rejeita `parentFolderId == null` (`PARENT_FOLDER_REQUIRED`) e rejeita a raiz (`ROOT_CANNOT_CONTAIN_DOCUMENTS`). O smoke **deve** criar uma pasta e usar seu `id` no upload. `documentTypeId`/`metadataJson` omitidos são aceitos (`MetadataDocumentTypeValidator` retorna cedo).

### 5.3 Concorrência
Não há escrita concorrente nova. O IT usa projeto Compose e porta únicos; nenhuma tabela é alterada manualmente.

## 6. Event Model, Integrations & Messaging Isolation

- **Messaging Isolation**: sem novo tópico/fila. Eventos de domínio existentes permanecem no mesmo processo (sem RabbitMQ nesta capacidade).
- **Delivery Guarantee**: nenhum evento novo; portanto não há Outbox novo.
- **Event Registry**: **N/A justificado** — C-07 é embalagem e não produz nem consome evento. A regra de 4 tarefas por evento do `plan-gate` não se aplica; o PLAN registra N/A explicitamente.

## 7. Invariants & Property-Based Testing (PBT)

### 7.1 Invariantes de empacotamento
| Alvo | Propriedade | Verificação |
|---|---|---|
| `docker/Dockerfile` | multi-stage, não-root, porta 8080, volume de storage, sem frontend/Nginx/OnlyOffice | `OnPremPackageContractTest` (estático) |
| `docker/docker-compose.onprem.yml` | exatamente 2 serviços; healthchecks; `depends_on` saudável; volumes nomeados; nenhum segredo literal | `OnPremPackageContractTest` (estático) |
| Runtime | `java -cp` contém `app.jar` e `deps/*`; classe principal `br.com.fusionlf.ecm.AtlasEcmApplication` | `OnPremPackageContractTest` + smoke health |
| Banco | 39 migrations aplicadas, terminal `v20261123001` | consulta `flyway_schema_history` no smoke |
| Segurança | nenhuma credencial/chave no arquivo; variáveis usam `:?` | varredura estática + compose config sem env ⇒ falha |
| Escopo | nenhum arquivo de produção/domínio/migration/frontend/CI/archive alterado | varredura `git diff --name-only` no gate BE-06 |

### 7.2 Invariantes de workflow
- `compose up` só é considerado pronto quando **ambos** healthchecks estão `healthy`; app não inicia operação antes do banco saudável.
- Todo `up` do IT tem `down -v` correspondente, inclusive em exceção; resíduo é falha.
- O tenant do smoke é o único tenant da instalação; nenhum dado de outro tenant é semeado.
- `mvn clean install` não usa `@Disabled`, `-DskipITs` ou `-DskipTests` no gate; o único `-DskipTests` permitido é o interno ao builder da imagem, registrado como empacotamento.

### 7.3 Geradores de teste
| Campo | Tipo | Restrição |
|---|---|---|
| `ATLAS_HTTP_PORT` | int | porta livre obtida por `ServerSocket(0)`, nunca fixa 8080 no IT |
| `COMPOSE_PROJECT_NAME` | string | `atlas-ecm-onprem-<UUID>` |
| `POSTGRES_PASSWORD` | string | aleatório por execução, nunca ecoado |
| `JWT_PRIVATE_KEY` / `JWT_PUBLIC_KEY` | PEM | par RSA-2048 gerado no IT, nunca gravado no repo |
| `company.slug` / `admin.email` | string | sufixo UUID para evitar colisão |

## 8. Functional Requirements & Core Journeys

### 8.1 Requisitos funcionais
| ID | Requisito |
|---|---|
| **RF-C07-01** | Construir imagem API-only multi-stage a partir do repo, com JDK 21 no builder e JRE 21 no runtime, usuário não-root, porta 8080 e volume de storage. |
| **RF-C07-02** | Subir app + PostgreSQL do zero com `docker compose`, em perfil single-tenant, com healthchecks e volumes nomeados. |
| **RF-C07-03** | Aplicar as 39 migrations Flyway no banco vazio, terminando em `v20261123001`. |
| **RF-C07-04** | Registrar o admin inicial por `POST /internal/registrations` e autenticar por `POST /internal/auth/login` com JWT real. |
| **RF-C07-05** | Criar pasta e enviar documento autenticados, com `parentFolderId` da pasta criada. |
| **RF-C07-06** | `OnPremSmokeIT` cobrir (a)…(j), usar projeto isolado e fazer cleanup `down -v`. |
| **RF-C07-07** | `docs/onprem.md` conter pré-requisitos, imagens pré-carregadas para air-gap, env, comandos up/down e verificação literal ≤30 min. |
| **RF-C07-08** | `mvn clean install` ser o gate canônico, com o IT incluído e sem desativação. |

### 8.2 Requisitos não funcionais
| ID | Requisito |
|---|---|
| **RNF-C07-01** | Nenhuma credencial/chave hardcoded no Dockerfile, compose, docs ou testes committed; secrets por env obrigatório. |
| **RNF-C07-02** | Nenhuma dependência de rede externa no runtime; instalação air-gap documentada com imagens pré-carregadas. |
| **RNF-C07-03** | Nenhuma alteração em domínio, controller, migration, frontend, CI, harness ou capacidades arquivadas. |
| **RNF-C07-04** | Falha de health, de compose ou de cleanup produz falha explícita do teste, nunca passivo silencioso. |
| **RNF-C07-05** | O pacote não expõe novas rotas, permissões ou eventos; reutiliza contratos já versionados. |

### 8.3 Jornada
```mermaid
journey
    title Instalação on-premise API-only
    section Preparar
      Pré-carregar imagens: 5: Operador
      Preencher .env sem segredos no repo: 5: Operador
    section Subir
      docker compose up -d: 5: Operador
      Flyway aplica 39 migrations: 5: Sistema
      Health UP: 5: Sistema
    section Provar
      Registrar tenant e admin: 5: Operador
      Login real: 5: Operador
      Criar pasta e enviar documento: 5: Operador
      OnPremSmokeIT verde: 5: Sistema
```

### 8.4 Casos canônicos do smoke / contrato
| Caso | O que prova | Tipo |
|---|---|---|
| (a) | Dockerfile multi-stage, não-root, classpath thin, porta e volume | estático |
| (b) | Compose: 2 serviços, healthchecks, volumes, env obrigatórios, sem segredo literal | estático |
| (c) | Banco vazio → 39 migrations → `v20261123001` | integração |
| (d) | Registro 201 com `companyId`/JWT e login 200 com token real | integração |
| (e) | Criação de pasta 201 sob a raiz | integração |
| (f) | Upload 201 com `parentFolderId` da pasta, sem tipo/metadado | integração |
| (g) | Falha: `docker compose config` sem segredos falha (fail-fast) | falha |
| (h) | Isolamento/cleanup: projeto único, porta livre, `down -v` sem resíduo | borda/idempotência |
| (i) | Runbook executado literalmente por humano ≤30 min, com air-gap | HITL |
| (j) | Gate canônico verde com IT incluído, sem `@Disabled`/skip | gate |

### 8.5 Matriz de erro
| Condição | Comportamento exigido |
|---|---|
| Env secreto ausente | `docker compose config/up` falha com mensagem nomeando a variável; nenhum default secreto. |
| Porta ocupada | IT escolhe outra porta efêmera; compose nunca usa 8080 fixo no IT. |
| Postgres não fica healthy | `up` falha; app não é considerado pronto; smoke falha com código de saída. |
| health do app não fica UP | smoke falha; nenhum registro é tentado. |
| Falha em qualquer etapa HTTP | `finally` executa `down -v`; relatório indica etapa, sem ecoar segredo. |
| Imagem ausente em air-gap | runbook exige `docker load` prévio; sem isso, instalação não é "do zero". |

## 9. Test Strategy & Rastreabilidade 1:1

### 9.1 Critérios de pronto do roadmap → RF → PLAN → TASKS
| Critério de pronto C-07 (PRD:407 / roadmap:405) | RF | Task do PLAN | Task das TASKS | Casos |
|---|---|---|---|---|
| `docker/Dockerfile` multi-stage + `docker/docker-compose.onprem.yml` (app + PostgreSQL) sobem do zero em perfil single-tenant | RF-C07-01, RF-C07-02 | BE-01, BE-02 | BE-01, BE-02 | (a), (b), (c) |
| `OnPremSmokeIT`: Flyway aplica, admin inicial autentica, cria pasta, sobe documento | RF-C07-03, RF-C07-04, RF-C07-05, RF-C07-06 | BE-03, BE-04 | BE-03, BE-04 | (c), (d), (e), (f), (g), (h) |
| Documentação de instalação executada literalmente por humano na bancada | RF-C07-07 | BE-05 | BE-05 | (i) |
| `mvn clean install` verde (critério comum a toda capacidade) | RF-C07-08 | BE-06 | BE-06 | (j) |

Nenhum critério de pronto fica sem RF, task e caso. Nenhuma RF fica sem task.

### 9.2 RF/RNF → tarefa (espelho exato)
| ID | PLAN | TASKS |
|---|---|---|
| RF-C07-01 | BE-01 | BE-01 |
| RF-C07-02 | BE-02 | BE-02 |
| RF-C07-03 | BE-03 | BE-03 |
| RF-C07-04 | BE-04 | BE-04 |
| RF-C07-05 | BE-04 | BE-04 |
| RF-C07-06 | BE-03, BE-04 | BE-03, BE-04 |
| RF-C07-07 | BE-05 | BE-05 |
| RF-C07-08 | BE-06 | BE-06 |
| RNF-C07-01 | BE-01, BE-02, BE-03 | BE-01, BE-02, BE-03 |
| RNF-C07-02 | BE-05 | BE-05 |
| RNF-C07-03 | BE-06 | BE-06 |
| RNF-C07-04 | BE-03, BE-04, BE-06 | BE-03, BE-04, BE-06 |
| RNF-C07-05 | BE-06 | BE-06 |

### 9.3 Estratégia
- **Unitário puro**: `OnPremPackageContractTest` (JUnit 5 + AssertJ, sem Spring/Docker) lê os arquivos do pacote e afirma os contratos estáticos.
- **Integração**: `OnPremSmokeIT` (Failsafe, nome `*IT.java`) usa Docker Compose real e HTTP real; não estende `AbstractIT`.
- **Humano (HITL)**: execução literal de `docs/onprem.md` em bancada, com cronômetro ≤30 min.
- **Gate**: `mvn clean install` com JDK 21 e Docker; `OnPremSmokeIT` listado no relatório Failsafe, sem skip.

## 10. SPEC-GATE e revisão automática da SPEC

### 10.1 SPEC-GATE (`sdd-compiler`)
- [x] **ADRs**: ADR-001…ADR-007 com decisão, contexto e trade-offs.
- [x] **DDD Modular**: nenhuma camada de domínio alterada; pacote é externo ao monólito e consome apenas HTTP/JDBC.
- [x] **Segurança/IAM**: JWT RS256, `@HasPermission` existente, registro/login públicos já versionados; secrets por env.
- [x] **ERD**: N/A justificado (§5.1) — sem mudança de dados; topologia fornecida.
- [x] **Event Registry**: N/A justificado (§6) — nenhum evento novo.
- [x] **Migrations**: nenhuma nova; pino 39 registrado.
- [x] **Invariantes**: §7.1/§7.2/§7.3 com verificação nomeada.
- [x] **Test Strategy**: unitário estático + IT real + HITL + gate canônico.
- [x] **Single File / domínio claro**: este único SPEC cobre `ops/packaging`.

### 10.2 Scorecard `spec-review` (autoaplicada em 2026-11-24)
| Categoria | Resultado | Observação |
|---|---|---|
| Estrutura da Spec | 100% conforme | título, visão, escopo, domínio, camadas, dependências, RNF, riscos, data |
| Requisitos Funcionais | 100% conforme | 8 RF + 5 RNF + 10 casos + matriz de erro + jornada |
| DDD Modular | 100% N/A justificado | nenhum módulo api/impl/web alterado; pacote não introduz dependência impl→impl |
| Flyway | 100% N/A justificado | nenhuma migration nova; 39 existentes preservadas |
| Frontend | 100% N/A justificado | API-only, sem Vue/spa |
| Testes Backend | 100% conforme | unitário + IT nomeado + HITL; TDD-first em TASKS |
| Segurança | 100% conforme | secrets obrigatórios, JWT, permissões existentes, sem log de segredo |
| Performance | 100% N/A justificado | não há hot path novo; healthchecks com intervalo curto apenas no compose |
| Convenções | 100% conforme | `*Test`/`*IT`, sem Lombok/`@Autowired` de campo em produção |

**Score geral**: 100% dos itens aplicáveis; **0 🔴 / 0 🟠**. Categorias N/A: DDD Modular, Flyway, Frontend, Performance (justificadas acima).

## 11. Delta Specs

### Delta: `docs/onprem.md`
### ADDED
```
# Atlas ECM — instalação on-premise (API-only)
## Pré-requisitos (Docker 24+, compose v2, JDK 21 apenas no builder, 2 vCPU/4 GB)
## Imagens pré-carregadas para air-gap: maven:3.9-eclipse-temurin-21, eclipse-temurin:21-jre, postgres:16
## .env: POSTGRES_DB, POSTGRES_USER, POSTGRES_PASSWORD, JWT_PRIVATE_KEY, JWT_PUBLIC_KEY, ATLAS_HTTP_PORT
## Subida: docker compose --env-file .env -f docker/docker-compose.onprem.yml up -d --build --wait
## Verificação: health, registro, login, pasta, upload, migrations
## Descida: docker compose --project-name <proj> -f docker/docker-compose.onprem.yml down -v
```
> **Inserir após**: criação do diretório `docs/` (arquivo novo).

### Delta: `AGENTS.md`
### MODIFIED
> **Seção alvo**: `## Commands` e `## Testing` (somente no `archive` de C-07)
```
Incluir `docker compose -f docker/docker-compose.onprem.yml up -d --build --wait` como comando de pacote e registrar que `OnPremSmokeIT` roda no Failsafe dentro de `mvn clean install`, com projeto isolado e `down -v`.
```

### Delta: `.agents/rules/backend-integration-tests.md`
### ADDED
> **Inserir após**: convenção atual de `*IT.java` (somente no `archive` de C-07)
```
ITs que orquestram `docker compose` devem usar `--project-name` único, porta efêmera, segredos gerados por execução e `down -v` em `finally`/`@AfterEach`; falha de cleanup falha o teste.
```

### Resumo do Impacto
| Documento | ADDED | MODIFIED | REMOVED |
|---|---:|---:|---:|
| `docs/onprem.md` | 1 | 0 | 0 |
| `AGENTS.md` | 0 | 1 | 0 |
| `.agents/rules/backend-integration-tests.md` | 1 | 0 | 0 |
