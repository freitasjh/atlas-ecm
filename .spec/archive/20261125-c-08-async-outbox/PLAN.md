# Implementation Plan — C-08: Plataforma assíncrona confiável (outbox + relay)

## 1. Context & SPEC Traceability

- **Target Specification**: `.spec/archive/20261125-c-08-async-outbox/SPEC.md`
- **Approved source**: `.spec/archive/20261125-c-08-async-outbox/PROPOSAL.md` — Opção 1 (outbox + relay RabbitMQ), sem migração de eventos síncronos.
- **Goal**: transformar os 13 RF/9 RNF em seis tarefas atômicas, TDD-first, sem tocar domínio existente, C-07, Quartz, webhooks, OCR, captura ou endpoint de reprocessamento.
- **Janela**: imediatamente após C-07; este artefato fixa a ordem de execução, não datas.

### 1.1 SPEC Validation Report
- **Status**: **Validated** — SPEC-GATE 11/11 (100%), 0 gaps 🔴/🟠; `spec-review` 100% dos aplicáveis, Frontend N/A justificado.
- **Gaps/Warnings**: nenhum bloqueante. Dois pontos foram convertidos em decisão registrada, não em suposição silenciosa:
  1. a numeração provisória ADR-025/026 da proposta colide com ADR-025 global existente → SPEC usa `ADR-C08-01…ADR-C08-06` com mapa A1…A11;
  2. o evento de C-08 é um fixture de teste, não um evento de domínio → `Consumer = N/A` justificado no §9.
- **Assumptions Made**: RabbitMQ Testcontainers estará disponível no daemon Docker do gate; `spring-boot-starter-amqp` já é gerenciado em `backend/dependencies/pom.xml:65`, então nenhuma versão nova é inventada. Nenhum produtor assíncrono de produção existe nesta fase, logo a fila fica vazia no pacote on-prem C-07 e nenhum broker é exigido no startup.

## 2. Technical Strategy

### 2.1 Backend Strategy
- Java 21 + Spring Boot 4.1.1, monólito modular. Contexto novo `platform/{api,impl,dbupdate}`, sem `web`.
- `platform/api` contém somente contrato e valor imutável: `AsyncDomainEventPublisher`, `OutboundEvent`, `EventSink`, `EventDeliveryException`. Sem Spring, Jackson, JPA ou Amqp.
- `platform/impl` contém `OutboxWriter`, `OutboxRelayScheduler`, `OutboxRelayService`, `DeadLetterPublisher`, `RabbitMqEventSink` e a entidade JPA do outbox. Claim nativo `FOR UPDATE SKIP LOCKED`; transação do relay aberta até o `send` (timeout 3 s).
- `platform/dbupdate` contém apenas `V20261203001__create_domain_event_outbox.sql` em `db/migration/platform`. `ddl-auto=none` permanece.
- Nenhum listener, evento ou publicador existente é alterado. `DomainEventPublisher` in-process permanece intacto.

### 2.2 Frontend Strategy
- **N/A justificado**: nenhuma tela, componente Vue, store Pinia ou endpoint HTTP novo. Nenhuma tarefa FE foi criada nem omitida por acidente.

### 2.3 Infrastructure Strategy
- `backend/pom.xml` ganha `<module>platform</module>` antes de `bootstrap`; `bootstrap/pom.xml` agrega `atlas-ecm-platform-impl` e `atlas-ecm-platform-dbupdate`. `dependencies/pom.xml` não muda.
- `spring.flyway.locations` ganha `classpath:db/migration/platform`. `atlas.outbox.*` e `spring.rabbitmq.*` entram em `application.properties` com override por env.
- Topologia declarada pelo sink: `atlas.events` (topic), `atlas.events.capture-all` (durável, `#`), `atlas.events.dlx` (topic), `atlas.events.dlq` (`#`). Sem `@RabbitListener`.
- CI inalterado; gate canônico continua `mvn clean install` em `backend/` com JDK 21 e Docker. Nenhuma alteração em `docker/`, `docs/onprem.md` ou capacidades arquivadas.

## 3. Architecture Realization & Constraint Mapping

| SPEC Reference | Constraint | Enforcement Point | Failure Mode | Implementation Strategy |
|---|---|---|---|---|
| ADR-C08-01 | Outbox na mesma transação do produtor | `OutboxWriter` + `OutboxRollbackIT` | evento publicado sem estado / linha órfã | insert via repositório na tx do chamador; rollback remove linha |
| ADR-C08-01 | Claim `FOR UPDATE SKIP LOCKED`, lock até `send` | query nativa em `OutboxRelayService` | duas instâncias processam a mesma linha | `ORDER BY next_attempt_at, created_at LIMIT :batch`; tx até update de status |
| ADR-C08-02 | Exchange/fila/DLQ e confirm | `RabbitMqEventSink`, `DeadLetterPublisher` | mensagem perdida ou drop silencioso | `capture-all`, publisher confirm, DLQ em falha final |
| ADR-C08-02 | Unicidade `(company_id, idempotency_key)` | constraint + `OutboxWriter` | duplicata gera segunda entrega | insert idempotente/no-op + header `x-atlas-idempotency-key` |
| ADR-C08-03 | Listeners síncronos intactos | varredura de diff + `TenantAdminRootGrantTransactionIT` | `MANDATORY` virar assíncrono e quebrar raiz | nenhum arquivo de listener de domínio no diff |
| ADR-C08-04 | Fail-closed no produtor | `OutboxWriter.publish` | linha sem tx ou sem tenant | `IllegalStateException` nos dois casos, antes do insert |
| ADR-C08-05 | `@Scheduled`, não Quartz | `OutboxRelayScheduler` + varredura de POMs | nova dependência/scheduler desnecessário | `fixedDelayString` e nenhum starter Quartz |
| ADR-C08-06 | At-least-once + logs sanitizados | `OutboxRelayService` + testes | duplicata sem chave / vazamento de payload | header de idempotência; log só `eventType`, `eventId`, `attempt`, classe da exceção |
| SPEC §5.1 / RF-C08-02 | Migration versionada e location | `V20261203001...sql` + `application.properties` | schema divergente da entidade | 40 scripts no total; `SchemaAlignmentTest` verde |
| SPEC §7.2 / RF-C08-09 | DLQ falha ⇒ `PENDING` 1 h | `OutboxRelayService` + `DeadLetterPublisherTest` | loop curto ou descarte | `attempts` no teto, `next_attempt_at=now()+1h`, `last_error` preenchido |
| RNF-C08-07 | C-07 inalterado, startup sem broker | whitelist de diff + IT sem `@RabbitListener` | runbook/package quebrado por AMQP | nenhuma conexão obrigatória no boot; fila vazia não dispara send |

## 4. Module & Code Structure

```text
backend/
├── pom.xml                                             # + <module>platform</module>
├── dependencies/pom.xml                                # INALTERADO (AMQP já gerenciado)
├── platform/
│   ├── pom.xml                                         # aggregator: api, impl, dbupdate
│   ├── api/
│   │   ├── pom.xml                                     # atlas-ecm-platform-api
│   │   └── src/main/java/br/com/fusionlf/ecm/platform/api/
│   │       ├── AsyncDomainEventPublisher.java
│   │       ├── OutboundEvent.java
│   │       ├── EventSink.java
│   │       └── EventDeliveryException.java
│   ├── impl/
│   │   ├── pom.xml                                     # atlas-ecm-platform-impl
│   │   ├── src/main/java/br/com/fusionlf/ecm/platform/impl/
│   │   │   ├── entity/OutboxEventEntity.java
│   │   │   ├── repository/OutboxEventRepository.java
│   │   │   ├── OutboxWriter.java
│   │   │   ├── OutboxRelayScheduler.java
│   │   │   ├── OutboxRelayService.java
│   │   │   ├── DeadLetterPublisher.java
│   │   │   └── RabbitMqEventSink.java
│   │   └── src/test/java/br/com/fusionlf/ecm/platform/impl/
│   │       ├── OutboxWriterTest.java
│   │       ├── OutboxRelayServiceTest.java
│   │       ├── DeadLetterPublisherTest.java
│   │       └── RabbitMqEventSinkTest.java
│   └── dbupdate/
│       ├── pom.xml                                     # atlas-ecm-platform-dbupdate
│       └── src/main/resources/db/migration/platform/
│           └── V20261203001__create_domain_event_outbox.sql
└── bootstrap/
    ├── pom.xml                                         # + platform-impl + platform-dbupdate
    └── src/main/resources/application.properties       # Flyway + atlas.outbox.* + spring.rabbitmq.*
```

| Arquivo / diretório | Responsabilidade | Boundaries & Communication |
|---|---|---|
| `backend/platform/api/.../OutboundEvent.java` | valor imutável com `id`, `companyId`, `eventType`, `aggregateType`, `aggregateId`, `idempotencyKey`, `payloadJson`, `occurredAt` | sem framework; `payloadJson` entra como string serializada pelo chamador |
| `backend/platform/api/.../AsyncDomainEventPublisher.java` | porta de publicação durável | separada de `DomainEventPublisher` (in-process) |
| `backend/platform/api/.../EventSink.java` + `EventDeliveryException.java` | fronteira externa de envio | implementação RabbitMQ em `impl`; sem Amqp em `api` |
| `backend/platform/impl/.../OutboxWriter.java` | grava linha `PENDING`, fail-closed e idempotente | usa `EntityManager`/repositório na tx do chamador |
| `backend/platform/impl/.../OutboxRelayService.java` | claim, retry/backoff, transições e DLQ | native query + `EventSink`/`DeadLetterPublisher` por interface |
| `backend/platform/impl/.../RabbitMqEventSink.java` | envelope, headers, confirm, timeouts | `spring-boot-starter-amqp` já gerenciado; nenhum `@RabbitListener` |
| `backend/platform/dbupdate/.../V20261203001__create_domain_event_outbox.sql` | tabela + índice de claim | Flyway lê `classpath:db/migration/platform` |
| `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/platform/OutboxRelayIT.java` | entrega real, retry, DLQ, idempotência, isolamento | `AbstractIT` + RabbitMQ Testcontainers; Failsafe |
| `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/platform/OutboxRollbackIT.java` | rollback do produtor | `AbstractIT`; `verifyNoInteractions(sink)` |
| `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/schema/SchemaAlignmentTest.java` | gate estático de colunas | extensão mínima para a entidade nova |

**Flyway location exata**: `classpath:db/migration/platform` — acrescentada ao final de `spring.flyway.locations` em `backend/bootstrap/src/main/resources/application.properties`. Nenhum `platform/web`, nenhum `frontend/`, nenhum endpoint.

## 5. Risks & Complexity Analysis

- **🔥 CRITICAL RISK: Dual write** — mitigado por `OutboxWriter` na transação do produtor e `OutboxRollbackIT`; `publish` falha fechado sem transação/tenant.
- **🔥 CRITICAL RISK: Perda cross-tenant** — mitigado por `company_id NOT NULL`, unicidade composta, ausência de rota de consulta e `OutboxRelayIT.tenantIsolation`.
- **🔥 CRITICAL RISK: Regressão da raiz colaborativa** — mitigado por ADR-C08-03, varredura de diff e `TenantAdminRootGrantTransactionIT` sem edição.
- **Médio: lock longo durante I/O** — `send` com timeout de 3 s e lote máximo 50; `RabbitMqEventSinkTest.confirmTimeoutIsTreatedAsFailure`.
- **Médio: duplicatas por at-least-once** — chave `x-atlas-idempotency-key` e teste de duplicata; exactly-once não é prometido.
- **Médio: DLQ indisponível gerar loop** — `attempts` no teto e retry em 1 h; nenhum descarte e nenhum `DEAD` nesse caso.
- **Baixo: broker ausente no on-prem** — nenhum `@RabbitListener` e fila vazia; config por env; C-07/runbook não mudam.
- **Baixo: crescimento da tabela** — aceito nesta fase; retenção entra com C-11.

## 6. Implementation Phases & Dependencies

### Phase 1 — Fundação e contratos (BE-01)
- **Dependencies**: nenhuma.
- **Scope**: testes estáticos RED → POMs `platform/*`, reactor/bootstrap, `application.properties` e API pura.

### Phase 2 — Schema e produtor durável (BE-02)
- **Dependencies**: BE-01.
- **Scope**: `SchemaAlignmentTest`/`OutboxWriterTest` RED → migration, entidade, repositório, `OutboxWriter` fail-closed/idempotente.

### Phase 3 — Relay e retry (BE-03)
- **Dependencies**: BE-02.
- **Scope**: `OutboxRelayServiceTest` RED → `OutboxRelayScheduler`, claim `SKIP LOCKED`, backoff, status, métricas.

### Phase 4 — Broker e DLQ (BE-04)
- **Dependencies**: BE-03.
- **Scope**: `RabbitMqEventSinkTest`/`DeadLetterPublisherTest` RED → sink com confirm/timeouts, topologia, DLQ com fallback 1 h.

### Phase 5 — Integração e isolation (BE-05)
- **Dependencies**: BE-04.
- **Scope**: `OutboxRelayIT`/`OutboxRollbackIT` RED → fixture do evento probe, cenários de rollback, broker real, DLQ, duplicata e dois tenants.

### Phase 6 — Gate, regressão e fechamento (BE-06)
- **Dependencies**: BE-05.
- **Scope**: teste de whitelist RED → varredura de escopo, `TenantAdminRootGrantTransactionIT`, `mvn clean install`, nota de estado em `AGENTS.md`.

## 7. Critical Execution Path

`BE-01` → `BE-02` → `BE-03` → `BE-04` → `BE-05` → `BE-06`

Caminho mínimo: módulos/API → migration/produtor → relay → sink/DLQ → ITs → gate. Não há tarefa frontend, Quartz, webhook, OCR, captura ou reprocessamento no caminho.

## 8. Atomic Task Breakdown & Execution Graph

### Backend Tasks (Phase 1–6 — `platform/*` e `bootstrap`)

- **[BE-01]** [ ] `PlatformApiPurityTest`/`PlatformConfigTest` RED; criar módulos `platform/api`, `platform/impl`, `platform/dbupdate`, entradas no reactor/bootstrap e config `atlas.outbox.*`/`spring.rabbitmq.*`
  - **Depends on**: none
  - **Layer**: Infrastructure + Domain contract
  - **Artifact**: `backend/platform/pom.xml`, `backend/platform/{api,impl,dbupdate}/pom.xml`, `backend/pom.xml`, `backend/bootstrap/pom.xml`, `backend/bootstrap/src/main/resources/application.properties`, API types em `platform/api`
  - **Enforcement**: sem `platform/web`, sem framework em `platform/api`, sem alteração em `dependencies/pom.xml`
  - **Constraint Ref**: ADR-C08-01/02/05, RF-C08-01, RF-C08-03, RF-C08-12, RNF-C08-01, RNF-C08-09
  - **Framework Detail**: Maven reactor `${revision}`, Spring Boot 4.1.1, AMQP gerenciado no BOM

- **[BE-02]** [ ] `SchemaAlignmentTest`/`OutboxWriterTest` RED; criar migration `V20261203001` e `OutboxWriter` fail-closed/idempotente
  - **Depends on**: BE-01
  - **Layer**: Data + Application
  - **Artifact**: `V20261203001__create_domain_event_outbox.sql`, `OutboxEventEntity`, `OutboxEventRepository`, `OutboxWriter`
  - **Enforcement**: transação ativa + `companyId` não nulo; unique `(company_id, idempotency_key)`; rollback sem linha
  - **Constraint Ref**: ADR-C08-01/02/04, RF-C08-02, RF-C08-04, RF-C08-05, RNF-C08-02
  - **Framework Detail**: JPA + Flyway; insert idempotente na tx do chamador

- **[BE-03]** [ ] `OutboxRelayServiceTest` RED; implementar `OutboxRelayScheduler` e `OutboxRelayService` com claim/backoff/status
  - **Depends on**: BE-02
  - **Layer**: Application + Infrastructure
  - **Artifact**: `OutboxRelayScheduler`, `OutboxRelayService`
  - **Enforcement**: `FOR UPDATE SKIP LOCKED`, lote 50, backoff 1/2/4/8/16 s, `DEAD` sem retry, métricas nomeadas
  - **Constraint Ref**: ADR-C08-01/05/06, RF-C08-06, RF-C08-07, RNF-C08-04, RNF-C08-08
  - **Framework Detail**: `@Scheduled(fixedDelayString)`, native query, transação até `send`

- **[BE-04]** [ ] `RabbitMqEventSinkTest`/`DeadLetterPublisherTest` RED; implementar sink, topologia e DLQ com fallback 1 h
  - **Depends on**: BE-03
  - **Layer**: Integration
  - **Artifact**: `RabbitMqEventSink`, `DeadLetterPublisher`
  - **Enforcement**: confirm obrigatório, connect 2 s/send 3 s, `capture-all`, `atlas.events.dlq`, falha da DLQ ⇒ `PENDING` em 1 h
  - **Constraint Ref**: ADR-C08-02/06, RF-C08-07, RF-C08-08, RF-C08-09, RNF-C08-03, RNF-C08-04, RNF-C08-05, RNF-C08-06
  - **Framework Detail**: `RabbitTemplate` com confirm/returns; sem `@RabbitListener`

- **[BE-05]** [ ] `OutboxRelayIT`/`OutboxRollbackIT` RED; provar publicação probe, rollback, confirm real, DLQ, duplicata e isolamento por tenant
  - **Depends on**: BE-04
  - **Layer**: Integration / Test
  - **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/platform/OutboxRelayIT.java`, `OutboxRollbackIT.java`
  - **Enforcement**: PostgreSQL + RabbitMQ via Testcontainers, `DatabaseCleaner.reset()`, dois tenants, zero duplicata
  - **Constraint Ref**: RF-C08-05, RF-C08-06, RF-C08-07, RF-C08-08, RF-C08-09, RF-C08-11, RNF-C08-02, RNF-C08-05
  - **Framework Detail**: JUnit 5 + Failsafe + `AbstractIT` + RabbitMQ Testcontainers

- **[BE-06]** [ ] `PlatformOutboxScopeTest` RED; varredura de escopo, regressão dos listeners, gate canônico e nota de estado
  - **Depends on**: BE-05
  - **Layer**: Integration / Gate
  - **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/platform/PlatformOutboxScopeTest.java`, `AGENTS.md`, relatórios do gate
  - **Enforcement**: nenhum listener/domínio/C-07/quartz/endpoint no diff; `TenantAdminRootGrantTransactionIT` verde; `mvn clean install` sem skip
  - **Constraint Ref**: RF-C08-10, RF-C08-13, RNF-C08-01, RNF-C08-03, RNF-C08-07, RNF-C08-08, RNF-C08-09
  - **Framework Detail**: JDK 21 + Docker; `git diff --name-only`; Surefire/Failsafe

### Frontend Tasks
**N/A justificado** — nenhuma tela, Pinia ou endpoint novo (SPEC §3/§11). Nenhuma task FE foi criada nem omitida por acidente.

## 9. Event Implementation Mapping (MANDATORY)

| Event Name | Producer Task ID | Outbox Task ID | Broker Task ID | Consumer Task ID |
|---|---|---|---|---|
| `atlas.platform.test.probe.v1` (probe somente IT) | BE-05 — fixture chama `AsyncDomainEventPublisher.publish` | BE-02 — `OutboxWriter` grava `PENDING` na tx do produtor | BE-04 — `RabbitMqEventSink` publica em `atlas.events` com confirm | **N/A justificado** — nenhum consumidor de domínio é migrado em C-08 (ADR-C08-03); `atlas.events.capture-all` só retém a mensagem |

Eventos síncronos existentes (`TenantAdminAssigned`, `TenantMembershipActivated`, ACL, pasta pessoal) não são eventos do registry C-08 e não entram nesta tabela; permanecem in-process conforme ADR-C08-03. Nenhuma tarefa BE é órfã: as seis aparecem em §8, no grafo de `TASKS.md` e na cadeia `BE-01 → ... → BE-06`.

## 10. Execution Readiness Checklist

- [ ] Todas as tasks têm dependências válidas (grafo linear, sem ciclo).
- [ ] Evento da SPEC gerou as 4 tarefas do ciclo de vida, com `Consumer = N/A` justificado.
- [ ] Testes obrigatórios de isolamento por tenant e idempotência criados (BE-02, BE-05).
- [ ] Testes de falha criados (BE-02 fail-closed/rollback, BE-03 broker fora, BE-04 DLQ, BE-06 escopo/gate).
- [ ] Infra base vem antes da lógica (BE-01 → BE-02 → BE-03 → BE-04).
- [ ] Caminho crítico contém apenas o necessário para a plataforma C-08.

### 10.1 RF/RNF → Task (cobertura 1:1)
| RF / RNF | Task | Arquivo de evidência |
|---|---|---|
| RF-C08-01 / (a) | BE-01 | `PlatformApiPurityTest`, POMs `platform/*`, `backend/pom.xml` |
| RF-C08-02 / (b) | BE-02 | `V20261203001`, `SchemaAlignmentTest`, `flyway_schema_history` |
| RF-C08-03 / (a) | BE-01 | `PlatformApiPurityTest`, `platform/api` |
| RF-C08-04 / (c) | BE-02, BE-05 | `OutboxWriterTest`, `OutboxRelayIT` |
| RF-C08-05 / (d) | BE-02, BE-05 | `OutboxRollbackIT` |
| RF-C08-06 / (e) | BE-03, BE-05 | `OutboxRelayServiceTest`, `OutboxRelayIT` |
| RF-C08-07 / (f) | BE-03, BE-04, BE-05 | `OutboxRelayServiceTest`, `OutboxRelayIT` |
| RF-C08-08 / (g) | BE-04, BE-05 | `RabbitMqEventSinkTest`, `OutboxRelayIT` |
| RF-C08-09 / (h) | BE-04, BE-05 | `DeadLetterPublisherTest`, `OutboxRelayIT` |
| RF-C08-10 / (j) | BE-06 | `PlatformOutboxScopeTest`, `TenantAdminRootGrantTransactionIT` |
| RF-C08-11 / (c)-(i) | BE-05 | `OutboxRelayIT`, `OutboxRollbackIT`, Failsafe reports |
| RF-C08-12 / (k) | BE-01, BE-06 | `PlatformConfigTest`, gate sem broker |
| RF-C08-13 / (l) | BE-06 | `mvn clean install`, `git diff --name-only`, `AGENTS.md` |
| RNF-C08-01 / (a), (l) | BE-01, BE-06 | `PlatformApiPurityTest`, varredura de imports |
| RNF-C08-02 / (c), (i) | BE-02, BE-05 | `OutboxWriterTest`, `OutboxRelayIT.tenantIsolation` |
| RNF-C08-03 / (g), (l) | BE-04, BE-06 | `RabbitMqEventSinkTest.envelopeHasNoSecrets`, varredura estática |
| RNF-C08-04 / (f), (g) | BE-03, BE-04 | `OutboxRelayServiceTest.metricsAndLogsAreSanitized` |
| RNF-C08-05 / (g) | BE-04, BE-05 | header `x-atlas-idempotency-key` no IT |
| RNF-C08-06 / (f), (g) | BE-04 | `RabbitMqEventSinkTest.confirmTimeoutIsTreatedAsFailure` |
| RNF-C08-07 / (k), (l) | BE-06 | whitelist de diff, IT sem `@RabbitListener` |
| RNF-C08-08 / (h), (l) | BE-03, BE-06 | `OutboxRelayServiceTest.deadRowsAreNotRetried`, varredura de controllers |
| RNF-C08-09 / (a), (l) | BE-01, BE-06 | varredura de POMs e `dependency:tree` |

### 10.2 PLAN-GATE scorecard (autoaplicado)
| Item do gate | Resultado | Evidência |
|---|---|---|
| Traceability 1:1 | ✅ | 13 RF + 9 RNF mapeados em §10.1; cada task tem RF/RNF. |
| Constraint Mapping | ✅ | §3 com Constraint → Enforcement → Failure Mode → Strategy. |
| Infra Bootstrap First | ✅ | BE-01 cria módulos/config antes de BE-02 gravar dados. |
| Execution Graph | ✅ | BE-01 → BE-02 → BE-03 → BE-04 → BE-05 → BE-06 (Infra → Data → App → Integration → Gate). |
| Critical Execution Path | ✅ | §7 contém só o caminho mínimo da plataforma. |
| 4-Task Event Lifecycle | ✅ | §9 com Producer/Outbox/Broker e Consumer N/A justificado. |
| Mandatory Testing Tasks | ✅ | BE-05 cobre isolamento multi-tenant. |
| Failure Mode Testing | ✅ | BE-02/BE-03/BE-04/BE-05/BE-06. |
| Idempotency Validation | ✅ | BE-02 `duplicateKeyIsNoOp` + BE-05 `duplicatePublishDeliversOnce`. |

**Score PLAN-GATE**: 9 atendidos / 9 aplicáveis = **100%**; 0 N/A; 0 gaps 🔴/🟠. Pontuação autoaplicada neste artefato; nenhuma execução de build é reivindicada.
