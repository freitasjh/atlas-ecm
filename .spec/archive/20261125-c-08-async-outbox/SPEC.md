# Architecture & Software Specification — C-08: Plataforma assíncrona confiável (outbox + relay)

> **Versão**: v1.0 — 2026-11-25 (congelada a partir do `PROPOSAL.md` aprovado)
> **ID**: `c-08-async-outbox`
> **Fonte de verdade**: `.spec/archive/20261125-c-08-async-outbox/PROPOSAL.md` (aprovação humana do desenho; com emendas finais de implementação registradas na §11)
> **Escopo aprovado**: **Opção 1** — outbox transacional + relay RabbitMQ, eventos síncronos atuais intactos. Sem webhooks, OCR, captura, Quartz, reprocessamento ou mudança no runbook C-07.

## 1. Architecture Decision Records (ADRs)

> **Numeração**: o `PROPOSAL.md` chama provisoriamente as duas decisões centrais de ADR-025/ADR-026, mas a numeração global do repositório já usa ADR-025 para outro tema. Para não colidir, usa-se aqui `ADR-C08-01…ADR-C08-06`; o mapeamento com a proposta é explícito em cada registro. Nenhuma decisão foi reaberta.

### ADR-C08-01 — Outbox transacional + relay (proposta ADR-025; A1/A2/A7)
- **Decisão**: criar o contexto `platform` (`api/impl/dbupdate`, **sem `web`**) com a tabela `domain_event_outbox`. `DomainEventPublisher` continua in-process; a entrega durável passa pela porta nova `AsyncDomainEventPublisher`. O relay roda em transação própria, reclama linhas com `SELECT ... FOR UPDATE SKIP LOCKED` e mantém a transação aberta até `EventSink.send` + atualização de status.
- **Contexto**: `DomainEventPublisher` tem uma única implementação (`SpringDomainEventPublisher`), que publica `ApplicationEvent` em memória. Não há tabela de outbox, relay ou wiring de RabbitMQ em runtime; publicar no broker dentro da transação do produtor seria dual write.
- **Trade-offs**: durabilidade, retry e idempotência reais vs. uma tabela nova, um poller e I/O de rede dentro da transação do relay. Aceito: o lock é curto (timeout de 3 s no `send`, lote máximo de 50) e nenhum listener existente é tocado.
- **Alternativas rejeitadas**: relay local sem broker (não fecha o contrato C-08) e migração dos eventos atuais para o outbox (transforma listeners `MANDATORY` em assíncronos e quebra a invariante “admin ativo ⇒ raiz utilizável”).

### ADR-C08-02 — Topologia RabbitMQ, idempotência e DLQ (proposta ADR-026; A4/A6/A9/A10/A11)
- **Decisão**: transporte RabbitMQ com exchange `atlas.events` (topic), routing key derivada de `eventType`, fila durável `atlas.events.capture-all` ligada a `#`, exchange `atlas.events.dlx` (topic) e fila `atlas.events.dlq` ligada a `#`. Unicidade `(company_id, idempotency_key)`. Entrega **at-least-once**; consumidor deduplica por `x-atlas-idempotency-key`. Publisher confirm é obrigatório para sucesso.
- **Contexto**: o stack já define RabbitMQ, mas `spring-boot-starter-amqp` hoje é apenas dependência gerenciada em `backend/dependencies/pom.xml:65`. Não existe fila de domínio nesta fase.
- **Trade-offs**: `capture-all` evita drop silencioso de mensagem não roteada, mas retém mensagens sem consumidor de negócio; DLQ evita perda, mas exige operação manual (sem auto-reprocesso nesta capacidade).
- **Regra de falha da DLQ**: se publicar na DLQ falhar, a linha **continua `PENDING`**, com `attempts` no teto, `next_attempt_at = now() + 1 h` e `last_error` preenchido. Nunca `DEAD` por falha da DLQ, nunca descarte.

### ADR-C08-03 — Nenhuma migração dos listeners síncronos atuais (proposta A5)
- **Decisão**: `TenantAdminAssigned`, `TenantMembershipActivated`, ACL e pasta pessoal permanecem síncronos e transacionais. Nenhum listener, evento ou publicador de domínio existente é reescrito.
- **Contexto**: `TenantAdminRootGrantListener` e `TenantMembershipActivatedPersonalFolderListener` usam `@Transactional(propagation = MANDATORY)`; `MembershipGrantRevocationListener` usa `REQUIRED`. Eles sustentam a invariante de provisionamento de raiz e já têm cobertura por IT (`TenantAdminRootGrantTransactionIT`, `CompanyRootProvisioningIT`).
- **Trade-offs**: dois caminhos de publicação coexistem nesta fase vs. risco de segurança e consistência ao assincronizar a raiz. Aceito: C-08 é plataforma, não migração de domínio.

### ADR-C08-04 — Produtor fail-closed (proposta A8/A9)
- **Decisão**: `AsyncDomainEventPublisher.publish(OutboundEvent)` exige transação ativa e `companyId` não nulo; falha rápido nos dois casos. `platform` não lê `CompanyContext`: o produtor informa o tenant explicitamente. Publicação com chave já existente é no-op silencioso.
- **Contexto**: sem essas guardas, uma linha poderia ser gravada fora da transação do agregado ou com tenant ambíguo, abrindo janela de entrega sem estado e risco cross-tenant.
- **Trade-offs**: produtores precisam passar `companyId` e abrir transação vs. consistência garantida no limite de confiança. Aceito; o único produtor de C-08 é o fixture de teste controlado.

### ADR-C08-05 — Relay por `@Scheduled`, não Quartz (proposta A3/A7)
- **Decisão**: `OutboxRelayScheduler` dispara `OutboxRelayService` por `@Scheduled(fixedDelayString = "${atlas.outbox.poll-interval-ms:5000}")`. Sem Quartz, sem tabela de scheduler e sem nova dependência.
- **Contexto**: Quartz está no stack, mas não está wired no runtime atual; adicioná-lo para um poller de uma tabela seria custo sem ganho.
- **Trade-offs**: simplicidade e previsibilidade vs. coordenação multi-instância. A coordenação é feita pelo banco (`SKIP LOCKED` + chave única); ordem global **não** é contrato C-08. Ordem por agregado é preservada dentro de lote/instância; garantia multi-instância entra em C-18 se necessária.

### ADR-C08-06 — At-least-once, observabilidade e retenção (proposta A6/A10/A11; §6 da proposta)
- **Decisão**: o mesmo evento pode chegar mais de uma vez ao broker; a chave de idempotência é o contrato do consumidor. Logs registram apenas `eventType`, `eventId`, `attempt` e classe da exceção — nunca `payloadJson`, headers de auth ou segredo. Linhas `DELIVERED`/`DEAD` ficam para auditoria operacional; purge/endpoint de reprocessamento ficam para C-11/decisão futura.
- **Contexto**: publisher confirm cobre o envio, mas um commit falho após `send` ainda pode reenviar. Métricas nomeadas: `outbox_rows_written`, `outbox_delivery_success`, `outbox_delivery_failed`, `outbox_dead_letters`.
- **Trade-offs**: duplicatas possíveis vs. nenhum evento perdido. Aceito e documentado; nenhuma promessa de exactly-once.

### Mapa das decisões da proposta
| Proposta | ADR / seção desta SPEC |
|---|---|
| A1 (contexto `platform` sem `web`) | ADR-C08-01, §2, §4 |
| A2 (porta separada) | ADR-C08-01, §5.2 |
| A3 (`@Scheduled`, não Quartz) | ADR-C08-05 |
| A4 (RabbitMQ + pacote C-07 sem broker) | ADR-C08-02, §2, §11 |
| A5 (nenhum evento existente migrado) | ADR-C08-03, §6 |
| A6 (at-least-once) | ADR-C08-06, §7 |
| A7 (claim com lock até `send`) | ADR-C08-01, ADR-C08-05, §5.3 |
| A8 (fail-closed) | ADR-C08-04, §3 |
| A9 (`(company_id, idempotency_key)`) | ADR-C08-02, §5.1 |
| A10 (confirm + `capture-all`) | ADR-C08-02, §5.2 |
| A11 (DLQ + fallback 1 h) | ADR-C08-02, §7.2 |

## 2. Domain Context, Tenant Strategy & Provisioning

- **Bounded Context**: `platform/messaging` — infraestrutura de entrega de eventos, sem agregado de negócio. Único kernel compartilhado permitido é `commons`; `platform/api` não depende de `commons/impl`, storage, Solr, Quartz ou broker.
- **System Type**: produtor durável + worker de relay dentro do monólito modular Atlas ECM. Nenhum endpoint HTTP novo.
- **Tenant Strategy**: isolamento por linha (`company_id UUID NOT NULL`). O tenant é informado explicitamente pelo produtor no `OutboundEvent`; não há leitura de `CompanyContext` dentro de `platform` e não há API de consulta do outbox.
- **Tenant Provisioning**: **N/A justificado** — nenhum tenant novo é criado por C-08; o outbox não altera o provisioning existente (`CompanyServiceImpl.create` + `TenantAdminAssigned`, ADR-024). A tabela nova é criada vazia e não precisa de backfill.
- **Tenant Lifecycle**: inalterado. Não há suspend/offboard/purge nesta capacidade; linhas entregues são retidas (ADR-C08-06).
- **Migrations**: uma nova, `V20261203001__create_domain_event_outbox.sql` em `backend/platform/dbupdate/src/main/resources/db/migration/platform/`. Total passa de 39 para 40 scripts; nenhum script aplicado é editado; `spring.jpa.hibernate.ddl-auto=none` permanece.

## 3. Identity & Access Management (IAM)

- **Identity Provider (IdP)**: inalterado — `AuthenticationProvider` local (BCrypt) por trás da porta existente. Nenhum login, JWT ou RBAC novo.
- **Protocol**: JWT RS256 existente. Nenhum token entra no envelope AMQP ou nos headers.
- **MFA Strategy**: **N/A justificado** — fora de escopo (C-20) e nenhuma nova superfície de autenticação é criada aqui.
- **Session & Token Management**: inalterado (token de 900 s, sem refresh novo).
- **Autenticação do destino (RabbitMQ)**: `spring.rabbitmq.host/port/username/password/virtual-host` configuráveis por env; credenciais nunca hardcoded e nunca logadas. `publisher-confirm-type=correlated` + `publisher-returns=true` são exigidos para declarar sucesso de entrega.
- **RBAC Matrix**: **N/A justificado** — C-08 não cria endpoint HTTP, logo não há rota para `@HasPermission`. A autorização de leitura é estrutural: não existe rota de consulta/reprocessamento do outbox; a segregação por tenant é o `company_id` gravado pelo produtor.

| Superfície | Controle | Escopo |
|---|---|---|
| Porta `AsyncDomainEventPublisher` (chamada em código, sem HTTP) | transação ativa + `companyId` não nulo | tenant informado pelo produtor |
| Exchange `atlas.events` / `atlas.events.dlx` | credenciais RabbitMQ por env; TLS fora do escopo deste ciclo | mensagens carregam `companyId` no envelope e no header |
| Fila `atlas.events.capture-all` | retenção durável; sem consumidor de domínio | não é superfície de leitura multi-tenant |

## 4. Security, Key Management & Disaster Recovery

- **Key Management**: nenhuma chave nova. Credenciais RabbitMQ e demais segredos continuam por variáveis de ambiente; defaults locais de `spring.rabbitmq.*` são apenas para desenvolvimento e devem ser sobrepostos fora dele.
- **Key Lifecycle**: **N/A justificado** — C-08 não gera, roda nem rotaciona chave; a rotação de JWT/perfis permanece com a plataforma existente.
- **Backup/DR**: inalterado. Linhas `PENDING`/`DELIVERED`/`DEAD` são dado de auditoria operacional no próprio banco e seguem o BDR do PostgreSQL existente; retenção/purge entra com C-11. RTO/PITR fora desta capacidade.
- **Logs**: `OutboxRelayService` e `RabbitMqEventSink` registram apenas `eventType`, `eventId`, `attempt` e classe da exceção. `payloadJson`, `last_error` bruto e credenciais nunca são ecoados. `last_error VARCHAR(500)` é diagnóstico interno em banco, não log.
- **Envelope/headers**: sem segredo, token ou PII além do `payload` estritamente necessário; os headers são `x-atlas-idempotency-key`, `x-atlas-event-id`, `x-atlas-attempt` e, na DLQ, `x-atlas-failure`.

## 5. Data Model & Topology

### 5.1 ERD

```mermaid
erDiagram
    COMPANY ||--o{ DOMAIN_EVENT_OUTBOX : "company_id (isolation logico; sem FK fisica nova)"
    DOMAIN_EVENT_OUTBOX {
        UUID id PK
        UUID company_id
        VARCHAR event_type
        VARCHAR aggregate_type
        VARCHAR aggregate_id
        VARCHAR idempotency_key
        JSONB payload_json
        VARCHAR status
        INT attempts
        TIMESTAMPTZ next_attempt_at
        TIMESTAMPTZ created_at
        TIMESTAMPTZ occurred_at
        TIMESTAMPTZ delivered_at
        VARCHAR last_error
    }
```

DDL exato planejado (proposta §4): `id UUID PK`, `company_id UUID NOT NULL`, `event_type VARCHAR(120) NOT NULL`, `aggregate_type VARCHAR(80) NOT NULL`, `aggregate_id VARCHAR(255) NOT NULL`, `idempotency_key VARCHAR(255) NOT NULL`, `payload_json JSONB NOT NULL`, `status VARCHAR(20) NOT NULL DEFAULT 'PENDING'` com `CHECK (status IN ('PENDING','DELIVERED','DEAD'))`, `attempts INT NOT NULL DEFAULT 0`, `next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now()`, `created_at TIMESTAMPTZ NOT NULL DEFAULT now()`, `occurred_at TIMESTAMPTZ NOT NULL` (instante do produtor), `delivered_at TIMESTAMPTZ NULL`, `last_error VARCHAR(500) NULL`, `UNIQUE (company_id, idempotency_key)`. Índice `idx_domain_event_outbox_claim (status, next_attempt_at, created_at)`.

### 5.2 Contratos (nenhum HTTP novo)

Contrato HTTP: **N/A justificado** — C-08 não cria controller, DTO nem rota. Contrato da porta interna:

| Operação | Assinatura | Resultado |
|---|---|---|
| Publicar | `AsyncDomainEventPublisher.publish(OutboundEvent)` | grava `PENDING` na transação do chamador; duplicata é no-op |
| Enviar | `EventSink.send(OutboundEvent, int attempt)` | `void`; lança `EventDeliveryException` se confirm falhar ou expirar; `attempt` alimenta `x-atlas-attempt` |
| Agendar | `OutboxRelayScheduler` → `OutboxRelayService.relayBatch()` | processa no máximo `atlas.outbox.batch-size` linhas por execução |

Envelope AMQP: `eventId`, `eventType`, `companyId`, `aggregateType`, `aggregateId`, `occurredAt` (lido de `occurred_at`, nunca de `created_at`), `payload`. Routing key derivada de `eventType`. Headers: `x-atlas-idempotency-key`, `x-atlas-event-id`, `x-atlas-attempt`; DLQ acrescenta `x-atlas-failure`.

Topologia:

```mermaid
flowchart LR
    P[Produtor / OutboxWriter] -->|INSERT PENDING na tx| DB[(domain_event_outbox)]
    DB -->|FOR UPDATE SKIP LOCKED| R[OutboxRelayService]
    R -->|send + confirm| E[(atlas.events topic)]
    E -->|#| C[(atlas.events.capture-all duravel)]
    R -->|falha final| X[(atlas.events.dlx topic)]
    X -->|#| D[(atlas.events.dlq)]
```

### 5.3 Concorrência e consistência

| Entity | Operation | Strategy (Pessimistic / Optimistic Lock) | Rationale |
|---|---|---|---|
| `OutboundEvent` (linha do outbox) | claim do relay | Pessimista: `SELECT ... FOR UPDATE SKIP LOCKED`, `ORDER BY next_attempt_at, created_at`, `LIMIT :batch` | múltiplas instâncias não reclamam a mesma linha; sem estado `IN_PROGRESS`/lease |
| `OutboundEvent` | publicação duplicada | Unique constraint `(company_id, idempotency_key)` + insert idempotente | no-op determinístico, sem segunda entrega |
| `OutboundEvent` | transição de status | Update na mesma transação do claim/`send` | sem janela entre claiming e marcação |

A transação do relay fica aberta durante `EventSink.send`, cujo timeout é 3 s. O lote máximo é 50 para limitar a duração da transação. Ordem global não é contrato; ordem por agregado é preservada dentro de lote/instância (C-18 para garantia multi-instância).

## 6. Event Model, Integrations & Messaging Isolation

- **Messaging Isolation**: `company_id` é obrigatório e viaja no envelope e na chave de unicidade. Não há leitura HTTP do outbox, logo não há superfície cross-tenant. As filas são compartilhadas fisicamente, mas cada mensagem carrega o tenant; consumidores futuros devem validar `companyId` contra seu contexto.
- **Delivery Guarantee**: outbox obrigatório para qualquer produtor assíncrono que venha a usar a porta. C-08 não converte eventos síncronos existentes (ADR-C08-03).
- **Event Registry**:

| Event Name | Producer | Consumer(s) | Payload Structure | Idempotency Key |
|---|---|---|---|---|
| `atlas.platform.test.probe.v1` (evento de teste/probe, **somente IT**) | fixture em `OutboxRelayIT` chamando `AsyncDomainEventPublisher.publish` | **N/A justificado** — nenhum consumidor de domínio é migrado; `atlas.events.capture-all` apenas retém a mensagem | `{"eventId","eventType","companyId","aggregateType","aggregateId","occurredAt","payload"}` | `probe-<UUID>`, reutilizado na publicação duplicada |

Eventos de domínio existentes (`TenantAdminAssigned`, `TenantMembershipActivated`, ACL, pasta pessoal) permanecem na registry in-process atual; **N/A justificado** para inclusão nesta tabela porque nenhum deles passa pelo outbox neste ciclo (ADR-C08-03). A regra de 4 tarefas do `plan-gate` é aplicada ao evento de teste no PLAN §9, com `Consumer = N/A` justificado.

## 7. Invariants & Property-Based Testing (PBT)

### 7.1 Invariantes de entidade

| Entity | Property (Invariant) | Verificação executável |
|---|---|---|
| `OutboundEvent` | `companyId != null` e transação ativa no `publish` | `OutboxWriterTest.publishRejectsMissingTransaction` e `publishRejectsMissingCompanyId` |
| `OutboundEvent` | `(companyId, idempotencyKey)` único; duplicata é no-op sem nova linha e sem novo `send` | `OutboxWriterTest.duplicateKeyIsNoOp` + `OutboxRelayIT.duplicatePublishDeliversOnce` |
| `OutboundEvent` | linha gravada na transação do produtor; rollback ⇒ zero linhas e zero chamadas ao sink | `OutboxRollbackIT.rollbackRemovesRowAndSkipsSink` |
| `OutboundEvent` | status ∈ `PENDING`, `DELIVERED`, `DEAD`; `delivered_at` preenchido só em `DELIVERED` | constraint CHECK + `SchemaAlignmentTest` + `OutboxRelayServiceTest.statusTransitions` |
| `OutboundEvent` | falha do broker incrementa `attempts` e nunca apaga a linha | `OutboxRelayServiceTest.brokerFailureKeepsRowPending` + `OutboxRelayIT.sinkUnavailableThenRecovers` |
| `OutboundEvent` | sucesso exige publisher confirm | `RabbitMqEventSinkTest.confirmFailureThrowsEventDeliveryException` + `OutboxRelayIT.realBrokerConfirm` |
| `OutboundEvent` | sem segredo/PII indevido no envelope e nos headers | `RabbitMqEventSinkTest.envelopeHasNoSecrets` |

### 7.2 Invariantes de workflow

- **Entrega**: `PENDING → DELIVERED` (terminal) após confirm bem-sucedido; `PENDING → DEAD` somente após falha final **com DLQ publicada com sucesso**.
- **DLQ**: falha na publicação da DLQ mantém `PENDING`, `attempts = max`, `next_attempt_at = now() + 1 h`, `last_error` preenchido. Nunca `DEAD` nesse caso e nunca loop apertado.
- **Backoff**: tentativas 1..5 usam `1 s, 2 s, 4 s, 8 s, 16 s`, limitadas por `atlas.outbox.max-attempts`; tentativa 6 não acontece automaticamente.
- **Reprocessamento**: `DEAD` não tem reprocessamento automático nem endpoint; operação manual exige ADR futuro.
- **Listeners**: `TenantAdminRootGrantTransactionIT` continua verde; nenhum arquivo de listener existente entra no diff do ciclo.
- **Startup sem broker**: nenhum `@RabbitListener` é criado; fila vazia ⇒ nenhuma conexão necessária para subir (C-07 permanece funcional sem broker).

### 7.3 Geradores de teste (restrições de configuração)

| Field | Type | Range / Regex / Constraint | PBT Goal |
|---|---|---|---|
| `companyId` | UUID | não nulo; UUID v4 por tenant do fixture | nenhuma linha sem tenant |
| `idempotencyKey` | String | `^[A-Za-z0-9._:-]{1,255}$`, sufixo UUID no fixture | unicidade estável entre tentativas |
| `eventType` | String | `^[a-z0-9._-]{1,120}$` | routing key previsível |
| `attempts` | int | `0..5` (`atlas.outbox.max-attempts=5`) | nenhum retry infinito |
| `status` | enum | `PENDING`, `DELIVERED`, `DEAD` | sem estado inválido |
| `batch-size` | int | `1..50` (`atlas.outbox.batch-size=50`) | transação do relay limitada |
| `poll-interval-ms` | int | `> 0` (`atlas.outbox.poll-interval-ms=5000`) | nenhum loop busy |

## 8. Functional Requirements & Core Journeys

### 8.1 Requisitos funcionais (RF)

| ID | Requisito | Critério executável |
|---|---|---|
| **RF-C08-01** | Criar `platform/api`, `platform/impl`, `platform/dbupdate` (sem `platform/web`), com entradas no reactor e agregação no bootstrap. | `mvn -q -pl platform/api,platform/impl,platform/dbupdate -am -DskipTests package` BUILD SUCCESS; `test ! -d backend/platform/web`; `grep '<module>platform</module>' backend/pom.xml`. |
| **RF-C08-02** | Criar `V20261203001__create_domain_event_outbox.sql` no local exato e incluir `classpath:db/migration/platform` em `spring.flyway.locations`. | `SELECT count(*) FROM flyway_schema_history WHERE version='20261203001'` = 1 e total = 40; `SchemaAlignmentTest` verde; nenhum script antigo no diff. |
| **RF-C08-03** | Expor `AsyncDomainEventPublisher`, `OutboundEvent`, `EventSink` e `EventDeliveryException` em `platform/api`, sem Spring/Jackson/AMQP. | `PlatformApiPurityTest` varre imports de `platform/api`; compilação do módulo sem dependências externas. |
| **RF-C08-04** | `publish` fail-closed: transação ativa e `companyId` não nulo; duplicata é no-op. | `OutboxWriterTest.publishRejectsMissingTransaction`, `publishRejectsMissingCompanyId`, `duplicateKeyIsNoOp`; `OutboxRelayIT.duplicatePublishDeliversOnce`. |
| **RF-C08-05** | Gravar a linha na transação do produtor; rollback não deixa linha nem chama o sink. | `OutboxRollbackIT.rollbackRemovesRowAndSkipsSink`: `COUNT(*)=0` após rollback e `verifyNoInteractions(sink)`. |
| **RF-C08-06** | Relay com claim `FOR UPDATE SKIP LOCKED`, lote 50 e poll 5000 ms; duas instâncias não reclamam a mesma linha. | `OutboxRelayServiceTest.claimSkipsLockedRows` + `OutboxRelayIT.concurrentClaimsAreDisjoint`. |
| **RF-C08-07** | Retry com backoff `1/2/4/8/16 s`, máximo 5 tentativas, sem perda da linha quando o broker falha. | `OutboxRelayServiceTest.brokerFailureKeepsRowPending` + `OutboxRelayIT.sinkUnavailableThenRecovers` (linha `PENDING` com `attempts` incremental). |
| **RF-C08-08** | `RabbitMqEventSink` com publisher confirm, timeout de 3 s, exchange `atlas.events` e fila durável `atlas.events.capture-all`. | `RabbitMqEventSinkTest.*` + `OutboxRelayIT.realBrokerConfirm`: mensagem presente em `capture-all` com os 3 headers. |
| **RF-C08-09** | DLQ `atlas.events.dlq` via `atlas.events.dlx` após 5 falhas; falha da DLQ mantém `PENDING` com retry em 1 h. | `DeadLetterPublisherTest.dlqFailureKeepsPending` + `OutboxRelayIT.deadLetterOnExhaustion`. |
| **RF-C08-10** | Nenhum listener/evento síncrono existente é migrado; `TenantAdminRootGrantTransactionIT` verde. | `git diff --name-only` sem arquivos de listener/produtor de domínio existente + Failsafe report do IT com 0/0/0. |
| **RF-C08-11** | ITs `OutboxRelayIT` e `OutboxRollbackIT` em `bootstrap`, com PostgreSQL + RabbitMQ via Testcontainers, cobrindo isolamento por tenant e idempotência. | `ls backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/platform/*IT.java` contém os dois; Failsafe lista ambos com 0/0/0. |
| **RF-C08-12** | Configuração `atlas.outbox.*` e `spring.rabbitmq.*` em `application.properties`, sobreponível por env, sem exigir broker no startup. | `PlatformConfigTest` afirma as chaves; `mvn clean install` com RabbitMQ indisponível e fila vazia sobe (prova por IT sem `@RabbitListener`). |
| **RF-C08-13** | Gate canônico `mvn clean install` verde, diff dentro da whitelist C-08 e nota de estado atualizada em `AGENTS.md`. | `BUILD SUCCESS`, zero falhas Failsafe; `git diff --name-only` revisado; `AGENTS.md` contém a nota de estado C-08. |

### 8.2 Requisitos não funcionais (RNF)

| ID | Requisito | Critério executável |
|---|---|---|
| **RNF-C08-01** | Pureza DDD: `platform/api` sem Spring/Jackson/AMQP; nenhum listener de domínio depende de `platform/impl`. | `PlatformApiPurityTest` + `mvn dependency:tree -pl platform/api` sem starters; varredura de imports em `git diff`. |
| **RNF-C08-02** | Isolamento por tenant: `companyId` explícito, sem rota de consulta e sem cross-tenant read. | `OutboxRelayIT.tenantIsolation` consulta linhas por `company_id` e bloqueia o tenant alheio; ausência de controller no diff. |
| **RNF-C08-03** | Segredo algum em código, envelope, headers ou logs; credenciais por env. | `RabbitMqEventSinkTest.envelopeHasNoSecrets` + varredura estática de `application.properties`/testes. |
| **RNF-C08-04** | Observabilidade: métricas `outbox_rows_written`, `outbox_delivery_success`, `outbox_delivery_failed`, `outbox_dead_letters`; logs sanitizados. | `OutboxRelayServiceTest.metricsAndLogsAreSanitized` (assert de nomes e de ausência de payload no log capturado). |
| **RNF-C08-05** | Entrega at-least-once declarada; chave de idempotência disponível para o consumidor. | `OutboxRelayIT.realBrokerConfirm` afirma `x-atlas-idempotency-key` igual ao `idempotencyKey` da linha. |
| **RNF-C08-06** | Timeouts: connect 2 s e publish/confirm 3 s. | `RabbitMqEventSinkTest.confirmTimeoutIsTreatedAsFailure` + assert de configuração do template. |
| **RNF-C08-07** | Pacote/runbook C-07 inalterados; broker não é pré-requisito de startup. | `git diff --name-only` sem `docker/`, `docs/onprem.md`, C-07 archive; IT de startup sem broker. |
| **RNF-C08-08** | Sem reprocessamento automático de `DEAD`, sem endpoint e sem purge nesta fase. | `OutboxRelayServiceTest.deadRowsAreNotRetried` + varredura de controllers no diff. |
| **RNF-C08-09** | Sem Quartz, sem nova dependência fora do managed `spring-boot-starter-amqp` já presente no BOM. | varredura de POMs: nenhum starter Quartz; `dependency:tree` do impl mostra AMQP gerenciado. |

### 8.3 Jornada

```mermaid
journey
    title Publicação durável de um evento (fixture de teste C-08)
    section Produzir
      Produtor abre transacao: 5: Produtor
      publish com companyId explicito: 5: Produtor
      INSERT PENDING no outbox: 5: Sistema
    section Entregar
      Relay reclama lote com SKIP LOCKED: 5: Sistema
      Sink envia com confirm: 5: Broker
      Linha vira DELIVERED: 5: Sistema
    section Falhar
      Broker indisponivel: 3: Broker
      Backoff e tentativas: 5: Sistema
      DLQ apos 5 falhas: 5: Sistema
```

### 8.4 Casos canônicos

| Caso | O que prova | Tipo |
|---|---|---|
| (a) | Módulos `platform/*`, agregação no reactor/bootstrap e ausência de `web` | estático/build |
| (b) | Migration `V20261203001` + 40 scripts + `SchemaAlignmentTest` | integração |
| (c) | Fail-closed e publicação duplicada no-op | unitário + IT |
| (d) | Rollback do produtor: sem linha e sem chamada ao sink | integração |
| (e) | Claim `SKIP LOCKED` e lotes disjuntos entre instâncias | unitário + IT |
| (f) | Broker fora → retry/backoff e linha preservada | unitário + IT |
| (g) | Confirm + exchange `atlas.events` + `capture-all` + headers | integração real |
| (h) | DLQ com sucesso e com falha (mantém `PENDING` em 1 h) | unitário + IT |
| (i) | Isolamento por `company_id` entre dois tenants | integração |
| (j) | Listeners síncronos intactos (`TenantAdminRootGrantTransactionIT`) | regressão |
| (k) | Config por env e startup sem broker/fila vazia | unitário + IT |
| (l) | `mvn clean install` verde, whitelist de diff e nota em `AGENTS.md` | gate |

### 8.5 Matriz de erro

| Condição | Comportamento exigido |
|---|---|
| `publish` sem transação ativa | Falha rápida (`IllegalStateException`), nenhuma linha inserida. |
| `publish` com `companyId` nulo | `OutboundEvent` rejeita na construção com `IllegalArgumentException`; `OutboxWriter.publish` também falha fecha com `IllegalStateException` para evento mock/inválido, sem inserir linha. |
| Mesma `(company_id, idempotency_key)` duas vezes | Segunda chamada é no-op; nenhuma linha nova e nenhum `send` extra. |
| Produtor lança após `publish` | Rollback remove a linha; nenhum `EventSink.send`. |
| Broker fora / confirm timeout (3 s) | `EventDeliveryException`, `attempts++`, `next_attempt_at` com backoff, linha `PENDING`. |
| 5 falhas e DLQ publicada | Linha `DEAD`, `x-atlas-failure` na DLQ. |
| 5 falhas e DLQ falha | Linha permanece `PENDING`, `attempts=5`, `next_attempt_at=now()+1 h`, `last_error` preenchido. |
| Duas instâncias reclamando juntas | `SKIP LOCKED` produz lotes disjuntos; nenhuma linha processada duas vezes no mesmo instante. |
| Broker ausente no startup com fila vazia | App sobe normalmente; nenhum `@RabbitListener`, nenhuma conexão obrigatória. |

## 9. Test Strategy & Rastreabilidade 1:1

### 9.1 RF/RNF → PLAN → TASKS (espelho exato)

| ID | PLAN | TASKS | Casos |
|---|---|---|---|
| RF-C08-01 | BE-01 | BE-01 | (a) |
| RF-C08-02 | BE-02 | BE-02 | (b) |
| RF-C08-03 | BE-01 | BE-01 | (a) |
| RF-C08-04 | BE-02 | BE-02 | (c) |
| RF-C08-05 | BE-02, BE-05 | BE-02, BE-05 | (d) |
| RF-C08-06 | BE-03, BE-05 | BE-03, BE-05 | (e) |
| RF-C08-07 | BE-03, BE-04, BE-05 | BE-03, BE-04, BE-05 | (f) |
| RF-C08-08 | BE-04, BE-05 | BE-04, BE-05 | (g) |
| RF-C08-09 | BE-04, BE-05 | BE-04, BE-05 | (h) |
| RF-C08-10 | BE-06 | BE-06 | (j) |
| RF-C08-11 | BE-05 | BE-05 | (c), (d), (e), (f), (g), (h), (i) |
| RF-C08-12 | BE-01, BE-06 | BE-01, BE-06 | (k) |
| RF-C08-13 | BE-06 | BE-06 | (l) |
| RNF-C08-01 | BE-01, BE-06 | BE-01, BE-06 | (a), (l) |
| RNF-C08-02 | BE-02, BE-05 | BE-02, BE-05 | (c), (i) |
| RNF-C08-03 | BE-04, BE-06 | BE-04, BE-06 | (g), (l) |
| RNF-C08-04 | BE-03, BE-04 | BE-03, BE-04 | (f), (g) |
| RNF-C08-05 | BE-04, BE-05 | BE-04, BE-05 | (g) |
| RNF-C08-06 | BE-04 | BE-04 | (f), (g) |
| RNF-C08-07 | BE-06 | BE-06 | (k), (l) |
| RNF-C08-08 | BE-03, BE-06 | BE-03, BE-06 | (h), (l) |
| RNF-C08-09 | BE-01, BE-06 | BE-01, BE-06 | (a), (l) |

Nenhum RF/RNF fica sem task; nenhuma task do PLAN fica sem RF/RNF. Nenhum critério de pronto do `PROPOSAL.md` §7/§8 fica sem caso.

### 9.2 Estratégia

- **Unitário puro** (Surefire): `OutboundEventTest`, `PlatformApiPurityTest`, `PlatformConfigTest`, `OutboxWriterTest`, `OutboxRelayServiceTest`, `RabbitMqEventSinkTest`, `DeadLetterPublisherTest`. JUnit 5 + Mockito + AssertJ, sem Spring context, sem Docker.
- **Integração** (Failsafe): `OutboxRelayIT` e `OutboxRollbackIT` em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/platform/`, com `AbstractIT` (PostgreSQL 16) + RabbitMQ Testcontainers para o caso real; `DatabaseCleaner.reset()` em vez de `deleteAll()`.
- **Regressão**: `TenantAdminRootGrantTransactionIT` e `SchemaAlignmentTest` permanecem no mesmo local e devem continuar verdes sem edição de listeners.
- **Gate**: `mvn clean install` em `backend/` com JDK 21 e Docker, sem `-DskipTests`, sem `-DskipITs` e sem `@Disabled`.
- **TDD**: todo teste é escrito antes do arquivo de implementação correspondente; os caminhos físicos estão em `PLAN.md` §4 e `TASKS.md`.

### 9.3 Critérios de pronto da proposta → RF → task

| Critério (`PROPOSAL.md` §7/§8) | RF | Task | Casos |
|---|---|---|---|
| Módulos `platform/{api,impl,dbupdate}` + reactor | RF-C08-01, RF-C08-03 | BE-01 | (a) |
| Migration + Flyway location + schema alignment | RF-C08-02 | BE-02 | (b) |
| Porta durável, fail-closed, idempotência e rollback | RF-C08-04, RF-C08-05 | BE-02, BE-05 | (c), (d) |
| Relay com `SKIP LOCKED`, retry/backoff e DLQ | RF-C08-06, RF-C08-07, RF-C08-09 | BE-03, BE-04, BE-05 | (e), (f), (h) |
| Sink RabbitMQ com confirm e `capture-all` | RF-C08-08 | BE-04, BE-05 | (g) |
| ITs + isolamento por tenant + listeners intactos | RF-C08-10, RF-C08-11 | BE-05, BE-06 | (i), (j) |
| Config, gate canônico e Estado do repo | RF-C08-12, RF-C08-13 | BE-01, BE-06 | (k), (l) |

## 10. SPEC-GATE e revisão automática da SPEC

### 10.1 SPEC-GATE (`sdd-compiler`, 11 itens das seções 1–4 do gate)

| Item do gate | Resultado | Evidência nesta SPEC |
|---|---|---|
| ADRs | ✅ | ADR-C08-01…ADR-C08-06, com decisão/contexto/trade-off e mapa A1…A11. |
| DDD Modular | ✅ | `platform/api` sem frameworks; `platform/impl` isolado; nenhum `web`; fronteira `EventSink`. |
| Segurança/IAM | ✅ | Autenticação do destino definida por `spring.rabbitmq.*`; `@HasPermission` N/A — nenhum endpoint HTTP criado (§3). |
| ERD | ✅ | §5.1 com `domain_event_outbox` e DDL/índice nomeados. |
| Event Registry | ✅ | §6 com produtor, payload, routing/key e consumidor N/A justificado. |
| Migrations | ✅ | `V20261203001` no local exato; nenhuma migration aplicada editada. |
| Invariantes de Entidade | ✅ | §7.1 com verificação executável por teste nomeado. |
| Invariantes de Workflow | ✅ | §7.2 com transições, backoff, DLQ e regras de não-reprocesso. |
| Test Strategy | ✅ | §9.2 com unitário/Failsafe/regressão/gate e TDD-first. |
| Single File | ✅ | Este único arquivo cobre toda a capacidade C-08, layout legado 4 artefatos. |
| Domínio claro | ✅ | `platform/messaging` (infraestrutura de mensageria), sem ambiguidade com domínios de negócio. |

**Score SPEC-GATE**: 11 atendidos / 11 aplicáveis = **100%**; **0 N/A no gate**; 0 🔴, 0 🟠. Nenhum item "(se aplicável)" foi dispensado sem motivo.

### 10.2 Scorecard `spec-review` (autoaplicada neste rascunho de planejamento)

| Categoria | Resultado | Observação |
|---|---|---|
| Estrutura da Spec | 100% conforme | 11 seções, escopo e fonte (`PROPOSAL.md`) explícitos. |
| Requisitos Funcionais | 100% conforme | 13 RF + 9 RNF, cada um com critério executável e caso canônico. |
| DDD Modular | 100% conforme | `api/impl/dbupdate`, sem `web`; `EventSink` como fronteira externa. |
| Flyway | 100% conforme | migration nova versionada, location declarada, sem edição de scripts aplicados. |
| Frontend | 100% N/A justificado | nenhuma tela, endpoint ou estado Pinia neste ciclo. |
| Testes Backend | 100% conforme | unitário puro + 2 ITs nomeados + regressão + gate canônico. |
| Segurança | 100% conforme | fail-closed, tenant explícito, segredos por env, logs sanitizados. |
| Performance | 100% conforme | lote 50, lock com timeout de 3 s, poll 5000 ms e backoff limitado. |
| Convenções | 100% conforme | Java 21, sem Lombok/`@Autowired` de campo, `*Test`/`*IT`, Flyway `V{YYYYMMDD}{NNN}`. |

**Score geral**: 100% dos itens aplicáveis (Frontend N/A justificado); 0 🔴 / 0 🟠. Este score é autoaplicado no artefato; não substitui o gate do harness nem alega execução de build.

## 11. Delta Specs

### Delta: `backend/bootstrap/src/main/resources/application.properties`
### MODIFIED
> **Seção alvo**: `spring.flyway.locations` (linha 3)
```
spring.flyway.locations=classpath:db/migration/company,classpath:db/migration/identity,classpath:db/migration/organization,classpath:db/migration/metadata,classpath:db/migration/document,classpath:db/migration/access-control,classpath:db/migration/platform
```
### ADDED
> **Inserir após**: bloco `atlas.acl.*`
```
atlas.outbox.enabled=${ATLAS_OUTBOX_ENABLED:true}
atlas.outbox.poll-interval-ms=${ATLAS_OUTBOX_POLL_INTERVAL_MS:5000}
atlas.outbox.batch-size=${ATLAS_OUTBOX_BATCH_SIZE:50}
atlas.outbox.max-attempts=${ATLAS_OUTBOX_MAX_ATTEMPTS:5}
atlas.outbox.dlq-retry-delay-ms=${ATLAS_OUTBOX_DLQ_RETRY_DELAY_MS:3600000}
spring.rabbitmq.host=${RABBITMQ_HOST:localhost}
spring.rabbitmq.port=${RABBITMQ_PORT:5672}
spring.rabbitmq.username=${RABBITMQ_USERNAME:guest}
spring.rabbitmq.password=${RABBITMQ_PASSWORD:guest}
spring.rabbitmq.virtual-host=${RABBITMQ_VHOST:/}
spring.rabbitmq.publisher-confirm-type=correlated
spring.rabbitmq.publisher-returns=true
```
> Defaults `guest` são **somente locais**; em implantação devem ser sobrepostos por env. Nenhum valor é impresso em log.

### Delta: `backend/pom.xml` e POMs do reactor
### MODIFIED
> **Seção alvo**: `<modules>` (após `<module>registration</module>`, antes de `<module>bootstrap</module>`)
```
<module>platform</module>
```
### ADDED
```
backend/platform/pom.xml                  (packaging=pom; módulos api, impl, dbupdate)
backend/platform/api/pom.xml              (atlas-ecm-platform-api; sem dependências de framework)
backend/platform/impl/pom.xml             (atlas-ecm-platform-impl; platform-api + JPA/AMQP gerenciados)
backend/platform/dbupdate/pom.xml         (atlas-ecm-platform-dbupdate; jar com SQL de migration)
backend/bootstrap/pom.xml                 (dependências atlas-ecm-platform-impl e atlas-ecm-platform-dbupdate)
```
> **Nota**: `backend/dependencies/pom.xml` **não é alterado** — `spring-boot-starter-amqp` já está gerenciado na linha 65. Nenhum `platform/web`.

### Delta: `AGENTS.md`
### MODIFIED
> **Seção alvo**: `## Repo Layout — Monólito Modular`, item **Estado atual** (apenas a nota de estado; demais parágrafos intactos)
```
Acrescentar nota de estado: platform com api/impl/dbupdate (sem web) após C-08; domain_event_outbox
em db/migration/platform (V20261203001); AsyncDomainEventPublisher é porta separada do
DomainEventPublisher in-process; nenhum listener síncrono existente foi migrado; ITs de outbox vivem
em bootstrap/src/test/java/**/it/platform/ e rodam no Failsafe dentro de mvn clean install.
```
> Fora desta nota: nenhuma outra linha de `AGENTS.md`, nenhum `.agents/rules/*`, nenhum `workflow-state.json` e nenhuma alteração em `docs/onprem.md` ou `docker/` (C-07 permanece intacto).

### Resumo do Impacto
| Documento | ADDED | MODIFIED | REMOVED |
|---|---:|---:|---:|
| `backend/bootstrap/src/main/resources/application.properties` | 12 linhas | 1 | 0 |
| `backend/pom.xml` | 0 | 1 | 0 |
| `backend/platform/{pom.xml,api,impl,dbupdate}` | 4 POMs | 0 | 0 |
| `backend/bootstrap/pom.xml` | 0 | 1 | 0 |
| `AGENTS.md` | 0 | 1 | 0 |
| `docs/onprem.md` / `docker/` / C-07 archive | 0 | 0 | 0 |
