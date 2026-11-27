# Execution Backlog — C-08: Plataforma assíncrona confiável (outbox + relay)

## 1. Traceability Context
- **Source SPEC**: `.spec/archive/20261125-c-08-async-outbox/SPEC.md`
- **Source PLAN**: `.spec/archive/20261125-c-08-async-outbox/PLAN.md`
- **Approved design**: `.spec/archive/20261125-c-08-async-outbox/PROPOSAL.md` (Opção 1).
- **Goal**: converter as 6 tasks atômicas do PLAN em tickets TDD-ready, com caminhos físicos, cenários BDD e DoD verificável.
- **Escopo fixo**: `platform/{api,impl,dbupdate}`, migration `V20261203001`, relay + RabbitMQ/DLQ e testes. Fora: migração de eventos de domínio, webhooks, OCR, captura, Quartz, endpoint de reprocessamento, `docker/`, `docs/onprem.md` e C-07 archive.

## 2. Sprint Summary
| Phase | Task ID | Type | Priority | Risk | Complexity | Status |
|---|---|---|---|---|---|---|
| 1 — Fundação/API | BE-01 | Infra + API | P0 | High | 2h | Todo |
| 2 — Schema/Produtor | BE-02 | Infra + Domain | P0 | High | 2h | Todo |
| 3 — Relay | BE-03 | Infra + Event | P0 | High | 2h | Todo |
| 4 — Broker/DLQ | BE-04 | Event | P0 | High | 2h | Todo |
| 5 — Integração | BE-05 | Test | P0 | High | 2h | Todo |
| 6 — Gate | BE-06 | Test | P0 | Medium | 2h | Todo |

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

### Task `BE-01`: Fundação `platform` e contratos puros
*Mapped directly from PLAN.md*

- **Constraint Ref**: ADR-C08-01, ADR-C08-02, ADR-C08-05, RF-C08-01, RF-C08-03, RF-C08-12, RNF-C08-01, RNF-C08-09
- **Depends on (PLAN)**: none
- **Dependency Type**: Hard
- **Layer**: Infrastructure + Domain contract
- **Task Type**: Infra + API
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: POMs `platform/*`, `backend/pom.xml`, `backend/bootstrap/pom.xml`, `application.properties`, API types em `platform/api`
- **Framework Detail**: Maven reactor `${revision}`, Spring Boot 4.1.1, AMQP gerenciado em `backend/dependencies/pom.xml`

#### 📝 Context & Domain Impact
- **Description**: provar por teste estático que os módulos e as chaves de configuração existem antes de criar qualquer implementação. Nenhuma classe de domínio de negócio é tocada.
- **Domain Impact**: nenhum agregado de negócio muda; criada apenas a fronteira de mensageria (`platform/messaging`).

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: `platform/api` sem Spring/Jackson/JPA/Amqp; sem `platform/web`; `backend/dependencies/pom.xml` inalterado; `@Scheduled` em vez de Quartz.
- **Failure Mode**: acoplamento do contrato ao broker, novo starter Quartz ou dependência de `platform/impl` em listener de domínio.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: fundação completa
  - **Given** o reactor sem módulo `platform`
  - **When** `mvn -q -pl platform/api,platform/impl,platform/dbupdate -am -DskipTests package` é executado
  - **Then** BUILD SUCCESS, `backend/platform/web` não existe e `PlatformConfigTest` encontra `atlas.outbox.enabled`, `poll-interval-ms`, `batch-size`, `max-attempts`, `dlq-retry-delay-ms` e as chaves `spring.rabbitmq.*`
- **Scenario 2 (Failure Mode — pureza)**: import indevido
  - **Given** um `import org.springframework...` ou `import com.rabbitmq...` em `platform/api`
  - **When** `PlatformApiPurityTest` roda
  - **Then** falha nomeando o arquivo e o import proibido
- **Scenario 3 (Edge Case / Idempotência)**: config sobreponível
  - **Given** `ATLAS_OUTBOX_BATCH_SIZE=10` no ambiente
  - **When** `PlatformConfigTest` resolve a propriedade
  - **Then** o valor efetivo é `10`, sem editar `application.properties`

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/platform/api/src/test/java/br/com/fusionlf/ecm/platform/api/OutboundEventTest.java`: **primeiro**, escrever teste do valor imutável e de seus campos obrigatórios (RED — tipo ainda não existe).
- [x] `backend/platform/api/src/test/java/br/com/fusionlf/ecm/platform/api/PlatformApiPurityTest.java`: **primeiro**, escrever varredura de imports proibidos em `platform/api` (RED).
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/config/PlatformConfigTest.java`: **primeiro**, escrever asserção das chaves `atlas.outbox.*`/`spring.rabbitmq.*` e do override por env (RED).
- [x] `backend/platform/pom.xml`, `backend/platform/api/pom.xml`, `backend/platform/impl/pom.xml`, `backend/platform/dbupdate/pom.xml`: criar agregador e três módulos, sem `web`.
- [x] `backend/pom.xml`: inserir `<module>platform</module>` após `<module>registration</module>` e antes de `<module>bootstrap</module>`.
- [x] `backend/bootstrap/pom.xml`: adicionar dependências `atlas-ecm-platform-impl` e `atlas-ecm-platform-dbupdate`.
- [x] `backend/platform/api/src/main/java/br/com/fusionlf/ecm/platform/api/OutboundEvent.java`: criar valor imutável com `id`, `companyId`, `eventType`, `aggregateType`, `aggregateId`, `idempotencyKey`, `payloadJson`, `occurredAt`.
- [x] `backend/platform/api/src/main/java/br/com/fusionlf/ecm/platform/api/AsyncDomainEventPublisher.java`: declarar `publish(OutboundEvent)`.
- [x] `backend/platform/api/src/main/java/br/com/fusionlf/ecm/platform/api/EventSink.java` e `EventDeliveryException.java`: declarar fronteira externa e exceção de entrega.
- [x] `backend/bootstrap/src/main/resources/application.properties`: estender `spring.flyway.locations` com `classpath:db/migration/platform` e acrescentar `atlas.outbox.*`/`spring.rabbitmq.*` por env.
- [x] Reexecutar os três testes direcionados (GREEN) e o build dos módulos; registrar comandos no fechamento do ciclo.

#### 🏁 Definition of Done (DoD)
- [x] Arquivos de teste criados antes dos POMs e das classes de API; RED observado.
- [x] `platform/api` compila sem dependências de framework; nenhum `platform/web`.
- [x] Reactor e bootstrap enxergam os três módulos; `backend/dependencies/pom.xml` sem alteração.
- [x] `spring.flyway.locations` termina com `classpath:db/migration/platform`.
- [x] Nenhum starter Quartz, nenhuma alteração em `docker/`, `docs/onprem.md` ou domínio existente.

---

### Task `BE-02`: Migration e produtor durável fail-closed
*Mapped directly from PLAN.md*

- **Constraint Ref**: ADR-C08-01, ADR-C08-02, ADR-C08-04, RF-C08-02, RF-C08-04, RF-C08-05, RNF-C08-02
- **Depends on (PLAN)**: BE-01
- **Dependency Type**: Hard
- **Layer**: Data + Application
- **Task Type**: Infra + Domain
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `V20261203001__create_domain_event_outbox.sql`, `OutboxEventEntity`, `OutboxEventRepository`, `OutboxWriter`
- **Framework Detail**: JPA/Flyway; insert idempotente na transação do chamador

#### 📝 Context & Domain Impact
- **Description**: criar o schema da fila durável e a implementação da porta que grava na transação do produtor, com fail-closed e deduplicação.
- **Domain Impact**: nenhum agregado de negócio muda; a linha do outbox é dado de infraestrutura com `company_id` explícito.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: transação ativa e `companyId` não nulo antes do insert; `UNIQUE (company_id, idempotency_key)`; nenhuma migration aplicada editada.
- **Failure Mode**: linha gravada fora da tx do agregado, tenant nulo, duplicata gerando duas entregas ou drift entre entidade e SQL.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: publicação durável
  - **Given** uma transação ativa e `companyId` não nulo
  - **When** `publish(OutboundEvent)` é chamado
  - **Then** uma linha `PENDING` com `attempts=0` e `next_attempt_at <= now()` existe na mesma transação
- **Scenario 2 (Failure Mode — fail-closed)**: sem transação ou sem tenant
  - **Given** nenhuma transação ativa, ou `companyId == null`
  - **When** `publish` é chamado
  - **Then** lança `IllegalStateException` antes do insert e `COUNT(*)` permanece inalterado
- **Scenario 3 (Edge Case / Idempotência)**: duplicata
  - **Given** uma linha com o mesmo `(companyId, idempotencyKey)`
  - **When** `publish` é chamado novamente
  - **Then** nenhuma linha nova é criada e nenhum `EventSink.send` é disparado

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/platform/impl/src/test/java/br/com/fusionlf/ecm/platform/impl/OutboxWriterTest.java`: **primeiro**, escrever `publishRejectsMissingTransaction`, `publishRejectsMissingCompanyId` e `duplicateKeyIsNoOp` (RED).
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/schema/SchemaAlignmentTest.java`: **primeiro**, estender o gate estático com a entidade `OutboxEventEntity` e a coluna nova (RED).
- [x] `backend/platform/dbupdate/src/main/resources/db/migration/platform/V20261203001__create_domain_event_outbox.sql`: criar tabela, CHECK de status, unique, índice `idx_domain_event_outbox_claim` e `delivered_at`/`last_error`.
- [x] `backend/platform/impl/src/main/java/br/com/fusionlf/ecm/platform/impl/entity/OutboxEventEntity.java`: mapear a tabela com `@MappedSuperclass`/UUID conforme convenção do repo, sem Lombok.
- [x] `backend/platform/impl/src/main/java/br/com/fusionlf/ecm/platform/impl/repository/OutboxEventRepository.java`: consultas de insert/idempotência e leitura de claim.
- [x] `backend/platform/impl/src/main/java/br/com/fusionlf/ecm/platform/impl/OutboxWriter.java`: implementar `AsyncDomainEventPublisher` com as guardas fail-closed e insert idempotente.
- [x] Reexecutar os testes direcionados (GREEN) e conferir que os 39 scripts antigos não foram alterados.

#### 🏁 Definition of Done (DoD)
- [x] Testes escritos antes da migration e da implementação; RED e GREEN registrados.
- [x] Migration no local exato, com `V{YYYYMMDD}{NNN}`; total de scripts passa de 39 para 40.
- [x] `SchemaAlignmentTest` verde para a coluna nova.
- [x] `publish` sem tx/sem tenant falha rápido; duplicata é no-op.
- [x] Nenhum listener/evento de domínio existente alterado.

---

### Task `BE-03`: Relay com claim, backoff e transições de status
*Mapped directly from PLAN.md*

- **Constraint Ref**: ADR-C08-01, ADR-C08-05, ADR-C08-06, RF-C08-06, RF-C08-07, RNF-C08-04, RNF-C08-08
- **Depends on (PLAN)**: BE-02
- **Dependency Type**: Hard
- **Layer**: Application + Infrastructure
- **Task Type**: Infra + Event
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `OutboxRelayScheduler`, `OutboxRelayService`
- **Framework Detail**: `@Scheduled(fixedDelayString)`, native query `FOR UPDATE SKIP LOCKED`, tx até `send`

#### 📝 Context & Domain Impact
- **Description**: escrever o comportamento do relay antes de implementá-lo: claim não sobreposto, retry limitado, transições e métricas/logs sanitizados.
- **Domain Impact**: nenhum; apenas ciclo de vida da linha de infraestrutura.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: `ORDER BY next_attempt_at, created_at`, `LIMIT :batch`, `FOR UPDATE SKIP LOCKED`; lote 50; backoff `1/2/4/8/16 s`; `DEAD` sem retry.
- **Failure Mode**: duas instâncias reclamando a mesma linha, retry infinito, log com payload, ou linha apagada após falha do broker.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: entrega e marcação
  - **Given** uma linha `PENDING` com `next_attempt_at <= now()`
  - **When** `relayBatch()` roda com sink disponível
  - **Then** `EventSink.send` é chamado uma vez e a linha vira `DELIVERED` com `delivered_at` preenchido
- **Scenario 2 (Failure Mode — broker fora)**: linha preservada
  - **Given** `EventSink.send` lança `EventDeliveryException`
  - **When** o relay processa a linha
  - **Then** `attempts` incrementa, `next_attempt_at` recebe o próximo backoff e a linha continua `PENDING`; nunca é deletada
- **Scenario 3 (Edge Case / Idempotência)**: claim e `DEAD`
  - **Given** duas conexões reclamando lotes simultaneamente e uma linha `DEAD`
  - **When** ambos os lotes são processados
  - **Then** os lotes são disjuntos (`SKIP LOCKED`) e a linha `DEAD` não é reclimada

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/platform/impl/src/test/java/br/com/fusionlf/ecm/platform/impl/OutboxRelayServiceTest.java`: **primeiro**, escrever `claimSkipsLockedRows`, `brokerFailureKeepsRowPending`, `statusTransitions`, `deadRowsAreNotRetried` e `metricsAndLogsAreSanitized` (RED).
- [x] `backend/platform/impl/src/main/java/br/com/fusionlf/ecm/platform/impl/OutboxRelayScheduler.java`: implementar disparo por `@Scheduled(fixedDelayString = "${atlas.outbox.poll-interval-ms:5000}")` com guarda `atlas.outbox.enabled`.
- [x] `backend/platform/impl/src/main/java/br/com/fusionlf/ecm/platform/impl/OutboxRelayService.java`: implementar claim nativo, backoff limitado, atualização de status e métricas `outbox_rows_written`/`outbox_delivery_success`/`outbox_delivery_failed`/`outbox_dead_letters`.
- [x] Reexecutar o teste direcionado (GREEN) e confirmar que nenhum starter Quartz entrou no reactor.

#### 🏁 Definition of Done (DoD)
- [x] Teste escrito antes do scheduler/serviço; RED e GREEN registrados.
- [x] Claim usa `FOR UPDATE SKIP LOCKED` com ordenação e limite configuráveis.
- [x] Backoff limitado a 5 tentativas; `DEAD` não é reprocessado.
- [x] Logs não contêm `payloadJson`, segredo ou header de auth.
- [x] Timeouts do `send` e lote máximo respeitam a proposta aprovada.

---

### Task `BE-04`: Sink RabbitMQ, topologia e DLQ
*Mapped directly from PLAN.md*

- **Constraint Ref**: ADR-C08-02, ADR-C08-06, RF-C08-07, RF-C08-08, RF-C08-09, RNF-C08-03, RNF-C08-04, RNF-C08-05, RNF-C08-06
- **Depends on (PLAN)**: BE-03
- **Dependency Type**: Hard
- **Layer**: Integration
- **Task Type**: Event
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `RabbitMqEventSink`, `DeadLetterPublisher`
- **Framework Detail**: `RabbitTemplate` com publisher confirm/returns, exchange topic `atlas.events`, DLX `atlas.events.dlx`

#### 📝 Context & Domain Impact
- **Description**: testar envelope, headers, confirm, timeouts e comportamento da DLQ antes de implementar o sink e o publicador de dead-letter.
- **Domain Impact**: nenhum; o sink é a fronteira externa atrás de `EventSink`.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: confirm obrigatório; connect 2 s e publish/confirm 3 s; `capture-all` durável ligada a `#` em `atlas.events`; DLQ `atlas.events.dlq` ligada a `#` em `atlas.events.dlx`; sem `@RabbitListener`.
- **Failure Mode**: mensagem aceita sem confirm, drop silencioso, segredo no envelope/header, DLQ falha e vira loop curto.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: publicação confirmada
  - **Given** exchange `atlas.events` e fila `atlas.events.capture-all` declaradas
  - **When** `EventSink.send` publica o evento probe
  - **Then** publisher confirm chega, a mensagem está em `capture-all` com headers `x-atlas-idempotency-key`, `x-atlas-event-id`, `x-atlas-attempt` e o envelope completo
- **Scenario 2 (Failure Mode — confirm/timeout)**: falha de entrega
  - **Given** o broker não confirma dentro de 3 s
  - **When** `send` é chamado
  - **Then** lança `EventDeliveryException`, o relay mantém a linha `PENDING` e nenhuma mensagem é considerada entregue
- **Scenario 3 (Edge Case / Idempotência)**: DLQ indisponível
  - **Given** 5 falhas de entrega e falha ao publicar na DLQ
  - **When** `DeadLetterPublisher` tenta publicar
  - **Then** a linha permanece `PENDING` com `attempts=5`, `next_attempt_at=now()+1 h` e `last_error`; não vira `DEAD` e não há retry apertado

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/platform/impl/src/test/java/br/com/fusionlf/ecm/platform/impl/RabbitMqEventSinkTest.java`: **primeiro**, escrever `confirmFailureThrowsEventDeliveryException`, `confirmTimeoutIsTreatedAsFailure`, `envelopeHasNoSecrets` e asserção dos headers (RED).
- [x] `backend/platform/impl/src/test/java/br/com/fusionlf/ecm/platform/impl/DeadLetterPublisherTest.java`: **primeiro**, escrever `dlqFailureKeepsPending` e `deadLetterOnExhaustion` (RED).
- [x] `backend/platform/impl/src/main/java/br/com/fusionlf/ecm/platform/impl/RabbitMqEventSink.java`: implementar `EventSink` com envelope, routing key derivada de `eventType`, headers, confirm/returns e timeouts.
- [x] `backend/platform/impl/src/main/java/br/com/fusionlf/ecm/platform/impl/DeadLetterPublisher.java`: declarar/publicar em `atlas.events.dlx` → `atlas.events.dlq` com `x-atlas-failure` e tratar falha conforme ADR-C08-02.
- [x] Configurar os beans de topologia no módulo `impl` (exchange `atlas.events`, fila durável `atlas.events.capture-all` com `#`, exchange `atlas.events.dlx`, fila `atlas.events.dlq` com `#`), sem `@RabbitListener`.
- [x] Reexecutar os testes direcionados (GREEN) e conferir que nenhuma credencial aparece em código ou log.

#### 🏁 Definition of Done (DoD)
- [x] Testes escritos antes de `RabbitMqEventSink` e `DeadLetterPublisher`; RED e GREEN registrados.
- [x] Publisher confirm é condição de sucesso; timeout é falha de entrega.
- [x] Envelope e headers contêm só os campos aprovados; nenhum segredo/token.
- [x] DLQ publicada com sucesso ⇒ `DEAD`; falha da DLQ ⇒ `PENDING` em 1 h.
- [x] Nenhum consumidor de domínio, fila de domínio ou `@RabbitListener` criado.

---

### Task `BE-05`: ITs de outbox, rollback, broker real e isolamento
*Mapped directly from PLAN.md*

- **Constraint Ref**: RF-C08-05, RF-C08-06, RF-C08-07, RF-C08-08, RF-C08-09, RF-C08-11, RNF-C08-02, RNF-C08-05
- **Depends on (PLAN)**: BE-04
- **Dependency Type**: Hard
- **Layer**: Integration / Test
- **Task Type**: Test
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `OutboxRelayIT.java`, `OutboxRollbackIT.java`, `OutboxProbeFixture.java`
- **Framework Detail**: JUnit 5 + Failsafe + `AbstractIT` (PostgreSQL 16) + RabbitMQ Testcontainers

#### 📝 Context & Domain Impact
- **Description**: escrever primeiro os ITs que provam o ciclo completo do evento probe, incluindo rollback, broker fora, DLQ, duplicata e dois tenants; só depois criar o fixture de apoio.
- **Domain Impact**: nenhum; o evento é de teste e não existe produtor de domínio nesta fase.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: usar `AbstractIT`, `DatabaseCleaner.reset()`, PostgreSQL + RabbitMQ via Testcontainers; sem `@Disabled`, sem `@SpringBootTest` novo e sem H2.
- **Failure Mode**: IT verde com sink falso quando o contrato exige broker real; vazamento entre tenants; duplicata entregue duas vezes.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: evento probe entregue
  - **Given** um tenant fixture e `AsyncDomainEventPublisher` disponível
  - **When** o fixture publica `atlas.platform.test.probe.v1` e o relay roda
  - **Then** a linha vira `DELIVERED`, a mensagem chega a `atlas.events.capture-all` com `x-atlas-idempotency-key = probe-<UUID>` e `delivered_at` é preenchido
- **Scenario 2 (Failure Mode — rollback e broker)**: nada vaza, nada some
  - **Given** uma transação que lança após `publish`, e depois um sink alternando indisponível/disponível
  - **When** os cenários são executados
  - **Then** no rollback `COUNT(*)=0` e `verifyNoInteractions(sink)`; na indisponibilidade a linha sobrevive `PENDING` e é entregue quando o sink volta
- **Scenario 3 (Edge Case / Idempotência)**: duplicata e tenants
  - **Given** a mesma `idempotencyKey` publicada duas vezes e dois `companyId` distintos
  - **When** o relay processa ambos
  - **Then** há uma única linha/entrega para a chave repetida e cada tenant vê somente suas próprias linhas

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/platform/OutboxRelayIT.java`: **primeiro**, escrever `duplicatePublishDeliversOnce`, `sinkUnavailableThenRecovers`, `concurrentClaimsAreDisjoint`, `realBrokerConfirm`, `deadLetterOnExhaustion` e `tenantIsolation` (RED).
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/platform/OutboxRollbackIT.java`: **primeiro**, escrever `rollbackRemovesRowAndSkipsSink` (RED).
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/platform/OutboxProbeFixture.java`: criar somente depois dos ITs, com o evento `atlas.platform.test.probe.v1`, `companyId` explícito e chave `probe-<UUID>`.
- [x] Registrar RabbitMQ via Testcontainers no IT (sem alterar `AbstractIT` de forma permanente); usar `DatabaseCleaner.reset()` entre casos.
- [x] Reexecutar os ITs direcionados (GREEN) e conferir os relatórios Failsafe com ambos os nomes.

#### 🏁 Definition of Done (DoD)
- [x] ITs escritos antes do fixture; RED e GREEN registrados.
- [x] Caso de entrega real usa broker Testcontainers com publisher confirm.
- [x] Rollback prova zero linha e zero chamada ao sink.
- [x] Duplicata e isolamento por `company_id` provados por assert de banco e de mensagem.
- [x] Fila vazia e broker ausente no startup não derrubam a aplicação.

---

### Task `BE-06`: Gate canônico, regressão dos listeners e fechamento
*Mapped directly from PLAN.md*

- **Constraint Ref**: RF-C08-10, RF-C08-13, RNF-C08-01, RNF-C08-03, RNF-C08-07, RNF-C08-08, RNF-C08-09
- **Depends on (PLAN)**: BE-05
- **Dependency Type**: Hard
- **Layer**: Integration / Gate
- **Task Type**: Test
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: No
- **Artifact**: `PlatformOutboxScopeTest.java`, `AGENTS.md` (nota de estado), relatórios Surefire/Failsafe
- **Framework Detail**: `mvn clean install`, JDK 21, Docker, `git diff --name-only`

#### 📝 Context & Domain Impact
- **Description**: testar a whitelist de escopo antes de alterar a nota de estado, confirmar que listeners síncronos não regrediram e rodar o gate canônico sem skip.
- **Domain Impact**: nenhuma alteração de domínio é permitida; o teste falha se um listener ou produtor existente entrar no diff.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: whitelist C-08 = `backend/platform/**`, POMs do reactor/bootstrap, `application.properties`, testes de outbox, `AGENTS.md` (nota de estado) e artefatos SDD do ciclo. Fora: listeners/produtores de domínio, `docker/`, `docs/onprem.md`, C-07 archive, Quartz, webhooks/OCR/captura, endpoint de reprocessamento.
- **Failure Mode**: escopo inflado, `TenantAdminRootGrantTransactionIT` vermelho, `-DskipTests`/`-DskipITs` no gate ou C-07 alterado sem rastreio.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: gate canônico
  - **Given** BE-01…BE-05 completos
  - **When** `mvn clean install` roda em `backend/` com JDK 21 e Docker
  - **Then** termina `BUILD SUCCESS`, zero falhas nos relatórios Surefire/Failsafe, `TenantAdminRootGrantTransactionIT` verde e `OutboxRelayIT`/`OutboxRollbackIT` listados
- **Scenario 2 (Failure Mode — escopo)**: arquivo proibido
  - **Given** `git diff --name-only` contém listener de domínio, migration antiga, `docker/`, `docs/onprem.md`, frontend, `.github/` ou outro POM fora da whitelist
  - **When** `PlatformOutboxScopeTest` roda
  - **Then** falha nomeando o arquivo e nenhum fechamento é permitido
- **Scenario 3 (Edge Case / Idempotência)**: reexecução
  - **Given** o gate já rodou uma vez
  - **When** `mvn clean install` é repetido sem mudança de código
  - **Then** a migration `20261203001` continua com uma única linha em `flyway_schema_history` e a whitelist continua estável

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/platform/PlatformOutboxScopeTest.java`: **primeiro**, escrever o teste estático da whitelist e da ausência de `@RabbitListener`/Quartz/endpoint de outbox (RED).
- [x] `AGENTS.md`: **depois do teste**, acrescentar somente a nota de estado C-08 no item **Estado atual** de `## Repo Layout — Monólito Modular`.
- [x] Executar `TenantAdminRootGrantTransactionIT` e `SchemaAlignmentTest` sem editá-los.
- [x] Executar `mvn clean install` em `backend/` com `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu`, sem `-DskipTests`, sem `-DskipITs`, sem `@Disabled`.
- [x] Revisar relatórios Surefire/Failsafe, `git diff --name-only` e registrar VERIFY/estado no fechamento do ciclo; sem commit automático.

#### 🏁 Definition of Done (DoD)
- [x] Teste de escopo escrito antes da edição de `AGENTS.md`; RED e GREEN registrados.
- [x] `mvn clean install` verde, sem skip, com os ITs de outbox no Failsafe.
- [x] `TenantAdminRootGrantTransactionIT` verde e nenhum listener existente no diff.
- [x] Nenhuma alteração em `docker/`, `docs/onprem.md`, C-07 archive, Quartz, OCR/captura/webhook ou reprocessamento.
- [x] Nota de estado em `AGENTS.md` limitada ao texto aprovado na SPEC §11.

---

## 5. Coverage Validation

### 5.1 RF/RNF → Task (espelho de PLAN §10.1)
| RF/RNF | Task | Coberto? |
|---|---|---|
| RF-C08-01 | BE-01 | ✅ |
| RF-C08-02 | BE-02 | ✅ |
| RF-C08-03 | BE-01 | ✅ |
| RF-C08-04 | BE-02 | ✅ |
| RF-C08-05 | BE-02, BE-05 | ✅ |
| RF-C08-06 | BE-03, BE-05 | ✅ |
| RF-C08-07 | BE-03, BE-04, BE-05 | ✅ |
| RF-C08-08 | BE-04, BE-05 | ✅ |
| RF-C08-09 | BE-04, BE-05 | ✅ |
| RF-C08-10 | BE-06 | ✅ |
| RF-C08-11 | BE-05 | ✅ |
| RF-C08-12 | BE-01, BE-06 | ✅ |
| RF-C08-13 | BE-06 | ✅ |
| RNF-C08-01 | BE-01, BE-06 | ✅ |
| RNF-C08-02 | BE-02, BE-05 | ✅ |
| RNF-C08-03 | BE-04, BE-06 | ✅ |
| RNF-C08-04 | BE-03, BE-04 | ✅ |
| RNF-C08-05 | BE-04, BE-05 | ✅ |
| RNF-C08-06 | BE-04 | ✅ |
| RNF-C08-07 | BE-06 | ✅ |
| RNF-C08-08 | BE-03, BE-06 | ✅ |
| RNF-C08-09 | BE-01, BE-06 | ✅ |

### 5.2 Critérios de pronto da proposta → Task
| Critério (`PROPOSAL.md` §7/§8) | Task | Casos |
|---|---|---|
| Módulos `platform/{api,impl,dbupdate}` + reactor | BE-01 | (a) |
| Migration + Flyway location + schema alignment | BE-02 | (b) |
| Porta durável, fail-closed, idempotência e rollback | BE-02, BE-05 | (c), (d) |
| Relay com `SKIP LOCKED`, retry/backoff e DLQ | BE-03, BE-04, BE-05 | (e), (f), (h) |
| Sink RabbitMQ com confirm e `capture-all` | BE-04, BE-05 | (g) |
| ITs + isolamento por tenant + listeners intactos | BE-05, BE-06 | (i), (j) |
| Config, gate canônico e estado do repo | BE-01, BE-06 | (k), (l) |

### 5.3 Decisões registradas (role do revisor)
| Decisão | Onde está registrada |
|---|---|
| Outbox transacional + relay, porta separada | PROPOSAL §2/A1/A2/A7, SPEC ADR-C08-01, PLAN §2.1, TASKS BE-01/BE-02/BE-03 |
| RabbitMQ `atlas.events`, `capture-all`, DLQ e fallback 1 h | PROPOSAL §2/A4/A10/A11, SPEC ADR-C08-02, PLAN §2.3, TASKS BE-04 |
| Nenhuma migração de listeners síncronos | PROPOSAL §1/§2/A5, SPEC ADR-C08-03, PLAN §3, TASKS BE-06 |
| Produtor fail-closed + tenant explícito | PROPOSAL §2/A8/A9, SPEC ADR-C08-04, PLAN §3, TASKS BE-02 |
| `@Scheduled` em vez de Quartz | PROPOSAL §2/A3, SPEC ADR-C08-05, PLAN §2.1, TASKS BE-03 |
| At-least-once, logs sanitizados e retenção | PROPOSAL §2/A6/§6, SPEC ADR-C08-06, PLAN §5, TASKS BE-03/BE-04 |

### 5.4 Checklist
- [x] Todas as tasks do PLAN convertidas (BE-01…BE-06).
- [x] Todos os RF/RNF e critérios de pronto mapeados.
- [x] Cada task tem cenário de sucesso, falha e borda/idempotência.
- [x] Cada task lista arquivo de teste antes do arquivo de implementação.
- [x] Grafo sem ciclos e sem órfãs (todas as seis tasks conectadas).
- [x] Nenhuma macro-tarefa inventada além das seis do PLAN.

## 6. Plan Feedback

- **Sem contradição bloqueante**: a proposta aprovada é a fonte de verdade; este backlog não reabre decisões.
- **Numeração de ADR**: `PROPOSAL.md` sugere ADR-025/026, mas ADR-025 global já existe; a SPEC usa `ADR-C08-01…ADR-C08-06` com mapa explícito A1…A11. Nenhuma tarefa depende da numeração global.
- **Consumer N/A**: o evento `atlas.platform.test.probe.v1` não tem consumidor de domínio por desenho (ADR-C08-03); `capture-all` é retenção, não consumo. Registrado no PLAN §9.
- **Não verificado nesta fase**: nenhum build, teste, Docker, migration ou edição de código foi executado. Apenas os três artefatos de planejamento foram escritos.
- **Ambiente para execução**: JDK 21 via `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu` e daemon Docker disponível para os ITs; `-Pintegration` é no-op fora da exceção conhecida, então o gate é `mvn clean install`.
- **Selo do harness**: não publicado conforme `AGENTS.md`; não afeta este planejamento e permanece pendente na contraprova do gate.

### 6.1 TASKS-GATE scorecard (autoaplicado)
| Item do gate | Resultado | Evidência |
|---|---|---|
| Traceability 1:1 | ✅ | IDs do PLAN e das TASKS são exatamente BE-01…BE-06 (§5.1). |
| Metadata Enrichment | ✅ | Prioridade, risco, tipo e dependência preenchidos em cada task. |
| Layer-to-Folder Mapping | ✅ | Caminhos físicos completos em cada bloco TDD. |
| BDD Scenarios | ✅ | Sucesso, falha e borda/idempotência em cada task. |
| TDD Order | ✅ | Teste listado antes da implementação em cada task. |
| Granularidade | ✅ | Seis tasks atômicas, uma responsabilidade central cada. |
| Mermaid Graph | ✅ | Grafo linear, sem ciclo e sem órfãs. |
| Consistency Check | ✅ | Nenhuma macro-tarefa fora do PLAN. |
| DoD Per Task | ✅ | DoD explícito em cada task. |

**Score TASKS-GATE**: 9 atendidos / 9 aplicáveis = **100%**; 0 N/A; 0 gaps 🔴/🟠. Pontuação autoaplicada no artefato; nenhuma execução é reivindicada e todos os checkboxes permanecem desmarcados.

---

## 7. Evidência de execução (2026-11-25)

- **BE-01** ✅ — módulos `platform/{api,impl,dbupdate}`, reactor/bootstrap, `application.properties` e API pura. `PlatformApiPurityTest` e `PlatformConfigTest` verdes.
- **BE-02** ✅ — `V20261203001__create_domain_event_outbox.sql`, `occurred_at`, entidade/repositório e `OutboxWriter` fail-closed/idempotente. `OutboxWriterTest`, `OutboxEventRepositoryTest` e `SchemaAlignmentTest` verdes.
- **BE-03** ✅ — `OutboxRelayScheduler`/`OutboxRelayService`, claim `FOR UPDATE SKIP LOCKED`, backoff 1/2/4/8/16 s, DLQ fallback e métricas. `OutboxRelayServiceTest` e `OutboxRelayConfigurationTest` verdes.
- **BE-04** ✅ — `RabbitMqEventSink` e `RabbitMqDeadLetterPublisher` com confirm, returns callback, timeout real de 3 s, topologia `atlas.events`/`capture-all`/`dlx`/`dlq`. `RabbitMqEventSinkTest` e `RabbitMqDeadLetterPublisherTest` verdes.
- **BE-05** ✅ — `OutboxRelayIT` **5/0/0/0** e `OutboxRollbackIT` **1/0/0/0** com PostgreSQL + RabbitMQ reais, idempotência, rollback, isolamento e DLQ.
- **BE-06** ✅ — `PlatformOutboxScopeTest` verde; `TenantAdminRootGrantTransactionIT` **1/0/0/0**; gate canônico `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -B clean install` em `backend/` → **BUILD SUCCESS**.

**Gate canônico final**: **2222 testes = 1338 Surefire + 884 Failsafe, 0 falhas / 0 erros / 0 skips**. `OnPremSmokeIT` **6/0/0/0** com 40 migrations até `v20261203001`. Revisões: BE-01..BE-03 com 1 🔴 + 4 🟠 corrigidos e re-revisados (passed); BE-04..BE-06 com 3 🟠, 2 runtime corrigidos e 1 justificado como varredura manual; revisão final **PASSED, 0 🔴**. Sem commit automático.
