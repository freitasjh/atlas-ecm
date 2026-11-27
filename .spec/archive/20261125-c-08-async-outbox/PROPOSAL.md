# Change Proposal: C-08 — Plataforma assíncrona confiável (outbox + relay)

> **ID**: `c-08-async-outbox`
> **Status**: `Aguardando aprovação do desenho`
> **Author**: architect (Principal Engineer)
> **Date**: 2026-11-25
> **Source**: `.spec/prd/atlas-ecm-beta/PRD.md:408`, `.doc/roadmap-produto.md:406`, re-baseline C-07 (`workflow-state.json`)

---

## 1. Problem Statement

- **Contexto**: C-07 entregou o pacote on-premise API-only e fechou a capacidade anterior. O próximo bloco do roadmap é C-08, que precisa destravar captura, OCR e webhooks sem perder evento quando o destino externo falha.
- **Estado observado**: `DomainEventPublisher` (`backend/commons/api/.../DomainEventPublisher.java`) tem uma única implementação, `SpringDomainEventPublisher` (`backend/commons/impl/.../SpringDomainEventPublisher.java`), que publica `ApplicationEvent` em memória. Não há tabela de outbox, não há relay e não há wiring de RabbitMQ em runtime (`spring-boot-starter-amqp` aparece apenas como dependência gerenciada em `backend/dependencies/pom.xml:65`).
- **Restrição crítica**: os únicos listeners de domínio em produção são síncronos e transacionais — `TenantAdminRootGrantListener` e `TenantMembershipActivatedPersonalFolderListener` usam `MANDATORY`; `MembershipGrantRevocationListener` usa `REQUIRED`. Eles sustentam a invariante “admin ativo ⇒ raiz utilizável” e não podem ser movidos para depois do commit.
- **Impacto**: sem outbox, qualquer publicação para broker feita dentro da transação do produtor é um dual write; se o broker estiver fora ou o commit falhar, o evento some ou é publicado sem estado correspondente.

## 2. Proposed Solution

**Resumo**: criar um contexto `platform` mínimo (`api/impl/dbupdate`, sem `web`) com tabela `domain_event_outbox`, uma porta `AsyncDomainEventPublisher` separada do `DomainEventPublisher` atual, relay com `FOR UPDATE SKIP LOCKED`, sink RabbitMQ e DLQ. Os eventos síncronos atuais **não** são migrados nesta fase.

### Approaches considerados

| Opção | Forma | Trade-off | Veredito |
|---|---|---|---|
| 1 | Outbox + relay RabbitMQ, eventos atuais intactos | Entrega durável, retry, idempotência e DLQ reais; adiciona config de broker ao runtime, mas não obriga broker no pacote C-07 porque nenhum produtor assíncrono existe ainda | **Escolhida** |
| 2 | Outbox + relay local, sem broker | Menor diff e sem dependência nova, mas “broker indisponível não perde evento” seria provado com destino falso e a topologia/DLQ ficaria para C-25 | Rejeitada: não fecha o contrato C-08 |
| 3 | Migrar todos os eventos atuais para o outbox | Uniformidade aparente, mas transforma listeners `MANDATORY` em assíncronos e quebra `TenantAdminRootGrantTransactionIT` | Rejeitada: risco de segurança e consistência |

### Decisões (propostas do autor, marcadas como tal)

- **Proposta A1**: novo bounded context `platform/{api,impl,dbupdate}` seguindo o padrão do repo. `platform/web` não existe nesta fase — não há endpoint novo.
- **Proposta A2**: `DomainEventPublisher` permanece in-process. O outbox é acionado por uma porta nova, `AsyncDomainEventPublisher`, usada apenas por produtores que explicitamente optarem por entrega durável.
- **Proposta A3**: o relay roda por `@Scheduled` com intervalo configurável, não por Quartz. Quartz está previsto no stack, mas não está wired hoje; adicioná-lo agora seria custo sem ganho para um poller de uma tabela.
- **Proposta A4**: RabbitMQ é o transporte (stack definido em AGENTS.md). Exchange `atlas.events` (topic) + DLQ `atlas.events.dlq`. O pacote on-prem C-07 continua funcional sem broker porque a fila `domain_event_outbox` fica vazia até o primeiro produtor assíncrono.
- **Proposta A5**: nenhum evento de domínio existente é reescrito. O primeiro produtor real virá em C-13/C-15/C-25; C-08 entrega a plataforma e a prova com eventos de teste controlados.
- **Proposta A6**: entrega é **at-least-once**. O broker pode ver o mesmo evento mais de uma vez; a chave de idempotência é o contrato para o consumidor deduplicar. C-08 não promete exactly-once.
- **Proposta A7**: o claim usa `FOR UPDATE SKIP LOCKED` com a transação aberta durante o `EventSink.send`, que tem timeout de 3 s. Isso evita estado `IN_PROGRESS`/lease e mantém o lock curto e determinístico; o custo aceito é I/O de rede dentro da transação do relay.
- **Proposta A8**: `AsyncDomainEventPublisher.publish` exige transação ativa e `companyId` não nulo; falha rápido nos dois casos. Não há leitura de `CompanyContext` dentro de `platform` — o produtor informa o tenant explicitamente.
- **Proposta A9**: a unicidade é `(company_id, idempotency_key)`. Publicação duplicada é no-op silencioso, sem nova linha e sem nova entrega.
- **Proposta A10**: sucesso de envio exige publisher confirm; a exchange `atlas.events` tem uma fila durável `atlas.events.capture-all` ligada a `#` para impedir drop silencioso de mensagem não roteada. Essa fila é retenção intermediária, não fila de domínio.
- **Proposta A11**: DLQ é `atlas.events.dlq`, ligada à exchange `atlas.events.dlx`. Se a publicação na DLQ falhar, a linha continua `PENDING` com `attempts` no teto e `next_attempt_at` em 1 h; não vira `DEAD` e não é descartada.

## 3. Domain Model, Invariants e Transições

### Aggregate `OutboundEvent` (imutável)

| Campo | Tipo | Regra |
|---|---|---|
| `id` | UUID | gerado no produtor |
| `companyId` | UUID | obrigatório; vem de `CompanyContext`, nunca de DTO |
| `eventType` | String | nome estável do evento |
| `aggregateType` / `aggregateId` | String | identificação do agregado de origem |
| `idempotencyKey` | String | única no banco; chave de dedup de ponta a ponta |
| `payloadJson` | JSONB | envelope serializado; sem segredo e sem PII além do necessário |
| `occurredAt` | timestamp | gerado no produtor |

### Estados

`PENDING → DELIVERED` (terminal) e `PENDING → DEAD` (após `atlas.outbox.max-attempts`). `DEAD` não tem reprocessamento automático nem endpoint; reprocessamento é operacional e exige ADR.

### Invariantes

1. A linha do outbox é gravada **na mesma transação** do produtor. Rollback ⇒ nenhuma linha e nenhuma entrega.
2. `(company_id, idempotency_key)` é único. Publicar o mesmo evento duas vezes não cria duas linhas nem duas entregas.
3. O relay só entrega depois do commit: `PENDING` com `next_attempt_at <= now()`.
4. Falha do broker não apaga a linha: `attempts` incrementa, `next_attempt_at` sobe com backoff limitado e a linha permanece `PENDING`.
5. `TenantAdminAssigned`, `TenantMembershipActivated`, eventos de ACL e eventos de pasta pessoal continuam síncronos. Nenhum listener existente é tocado.
6. Entrega é at-least-once: se o commit falhar depois do `send`, o evento pode ser reenviado; o consumidor deduplica pela chave.
7. `publish` falha se não houver transação ativa ou se `companyId` estiver ausente.

### Concorrência

Claim de lote com `SELECT ... FOR UPDATE SKIP LOCKED LIMIT :batch`, ordenado por `next_attempt_at, created_at`, com a transação mantida até a atualização de status. Múltiplas instâncias não reclamam a mesma linha ao mesmo tempo. A ordem global **não** é contrato C-08; a ordem por agregado é preservada dentro de um lote e de uma instância. Garantia multi-instância de ordem por agregado entra com C-18 se necessária.

## 4. Persistence e Migration

- Migration nova: `backend/platform/dbupdate/src/main/resources/db/migration/platform/V20261203001__create_domain_event_outbox.sql`.
- `spring.flyway.locations` em `backend/bootstrap/src/main/resources/application.properties` ganha `classpath:db/migration/platform`.
- DDL: `domain_event_outbox` com `id UUID PK`, `company_id UUID NOT NULL`, `event_type VARCHAR(120) NOT NULL`, `aggregate_type VARCHAR(80) NOT NULL`, `aggregate_id VARCHAR(255) NOT NULL`, `idempotency_key VARCHAR(255) NOT NULL`, `payload_json JSONB NOT NULL`, `status VARCHAR(20) NOT NULL DEFAULT 'PENDING'` com CHECK em `('PENDING','DELIVERED','DEAD')`, `attempts INT NOT NULL DEFAULT 0`, `next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now()`, `created_at TIMESTAMPTZ NOT NULL DEFAULT now()`, `delivered_at TIMESTAMPTZ NULL`, `last_error VARCHAR(500) NULL`, `UNIQUE (company_id, idempotency_key)`.
- Índice de claim: `CREATE INDEX idx_domain_event_outbox_claim ON domain_event_outbox (status, next_attempt_at, created_at)`, alinhado ao predicado `status = 'PENDING' AND next_attempt_at <= now() ORDER BY next_attempt_at, created_at`.
- Sem backfill: tabela nova e vazia. Nenhuma migration aplicada é editada. `ddl-auto=none` permanece.
- Retenção: linhas `DELIVERED`/`DEAD` ficam para auditoria operacional nesta fase. Política de purge entra com retenção global (C-11), não aqui.

> **Emenda aprovada na implementação (BE-02, revisão de código):** a DDL passa a incluir `occurred_at TIMESTAMPTZ NOT NULL`, preservando o instante do produtor no envelope AMQP. Nenhuma migration aplicada foi editada.

## 5. API e Event Contracts

- `platform/api`: `AsyncDomainEventPublisher.publish(OutboundEvent)`, `OutboundEvent` (record/construtor imutável), `EventSink.send(OutboundEvent, int attempt)` (fronteira externa) e exceção `EventDeliveryException`. Nenhuma dependência de Spring, Jackson ou Amqp nesse módulo. `publish` valida transação ativa e `companyId`.
- `platform/impl`: `OutboxWriter` (implementação da porta, escreve via `EntityManager`/repositório na tx do chamador), `OutboxRelayScheduler`, `OutboxRelayService`, `RabbitMqEventSink` e `DeadLetterPublisher`.
- Envelope JSON publicado: `eventId`, `eventType`, `companyId`, `aggregateType`, `aggregateId`, `occurredAt`, `payload`. Headers AMQP: `x-atlas-idempotency-key`, `x-atlas-event-id`, `x-atlas-attempt`.
- Topology: exchange `atlas.events` (topic), routing key derivada de `eventType`; fila durável `atlas.events.capture-all` ligada a `#` para reter mensagens enquanto não há filas de domínio; exchange `atlas.events.dlx` (topic) com fila `atlas.events.dlq` ligada a `#`. Consumers futuros declaram suas próprias filas; C-08 não cria fila de domínio.
- Retry: backoff exponencial curto (`1s, 2s, 4s, 8s, 16s`, teto configurável), máximo 5 tentativas. Após a última falha, publica no `atlas.events.dlx` com headers originais + `x-atlas-failure` e marca `DEAD`. Se a DLQ falhar, mantém `PENDING`, `attempts = max`, `next_attempt_at = now() + 1h` e `last_error` preenchido — nunca descarta.
- Timeouts: connect 2 s, publish/confirm 3 s. Estouro é tratado como falha de entrega, com retry/backoff.
- Configuração proposta: `atlas.outbox.enabled=true`, `atlas.outbox.poll-interval-ms=5000`, `atlas.outbox.batch-size=50`, `atlas.outbox.max-attempts=5`; `spring.rabbitmq.*` com defaults locais overridáveis por env.

> **Emenda aprovada na implementação (BE-03, revisão de código):** o parâmetro `attempt` foi adicionado ao `EventSink` para produzir o header `x-atlas-attempt` sem mudar o contrato do produtor.

## 6. Segurança, Ciclo de Vida e Observabilidade

- `company_id` é sempre preenchido a partir de `CompanyContext`; não existe leitura HTTP do outbox, então não há superfície de consulta cross-tenant.
- Logs do relay registram apenas `eventType`, `eventId`, `attempt` e classe da exceção — nunca `payloadJson`, header de auth ou segredo.
- Nenhuma chave, senha ou token entra no envelope ou nos headers AMQP.
- Métricas: `outbox_rows_written`, `outbox_delivery_success`, `outbox_delivery_failed`, `outbox_dead_letters`. Health/readiness não muda: broker indisponível não derruba a aplicação, apenas mantém eventos pendentes.
- Auditoria de operação: `created_at`, `delivered_at`, `attempts` e `last_error` na própria linha.

## 7. Scope

### In Scope

- Novos módulos `platform/api`, `platform/impl`, `platform/dbupdate` e suas entradas no reactor Maven.
- Migration `V20261203001__create_domain_event_outbox.sql` + atualização de `spring.flyway.locations`.
- Porta `AsyncDomainEventPublisher`, `EventSink`, `RabbitMqEventSink`, relay com claim `FOR UPDATE SKIP LOCKED`, retry/backoff e DLQ.
- Configuração `atlas.outbox.*` e `spring.rabbitmq.*`.
- 2 ADRs: ADR-025 (outbox transacional + relay) e ADR-026 (topologia, idempotência e DLQ).
- Testes unitários dos serviços `OutboxWriter`/`OutboxRelayService` e ITs `OutboxRelayIT` + `OutboxRollbackIT` em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/platform/`.
- `TenantAdminRootGrantTransactionIT` verde, sem alteração em listeners existentes.

### Out of Scope

- Migrar eventos de domínio atuais para o outbox.
- Fila de consumo de domínio, handlers de OCR/captura/webhook e assinatura de webhook (C-13/C-15/C-25).
- Console administrativo, endpoint de consulta/reprocessamento do outbox e exclusão de linhas.
- Quartz, múltiplos brokers e particionamento por tenant.
- Alteração no pacote on-prem C-07 ou no runbook `docs/onprem.md`.

## 8. Test Strategy e Critério de Pronto

- `OutboxRelayIT`: evento escrito na transação do produtor; linha `PENDING` logo após commit; entrega após o relay rodar; `EventSink` de teste alterna entre indisponível e disponível e a linha sobrevive; reentrega com a mesma `idempotencyKey` não duplica efeito; tentativa duplicada com mesma chave é no-op; `publish` sem transação e sem `companyId` falha; caso de entrega real usa RabbitMQ via Testcontainers com publisher confirm e fila `capture-all`.
- `OutboxRollbackIT`: produtor lança exceção dentro da transação; nenhuma linha e nenhuma chamada ao sink.
- `TenantAdminRootGrantTransactionIT`: continua verde, provando que `Propagation.MANDATORY` não regrediu.
- Canônico: `mvn clean install` em `backend/` com JDK 21 e Docker, BUILD SUCCESS, zero falhas nos ITs.
- `SchemaAlignmentTest` verde para a coluna nova.

## 9. Riscos e Mitigações

| Risco | Mitigação |
|---|---|
| Relay virar ponto de escrita duplicada com múltiplas instâncias | `FOR UPDATE SKIP LOCKED` + `idempotency_key` única + sink idempotente por chave |
| Broker fora derruba startup | Sink é lazy/fail-soft; falha de conexão vira retry e log limitado, não crash |
| Lock de linha preso durante I/O do broker | Timeout de 3 s no `send` e lote máximo de 50; se o sink travar, o relay falha rápido e libera a transação |
| Mensagem chega ao broker mas commit falha | At-least-once declarado; consumidor deduplica por `x-atlas-idempotency-key` |
| Falha na publicação da DLQ gera loop curto | `attempts` fica no teto e `next_attempt_at` vai para 1 h; sem descarte e sem retry apertado |
| Evento grande vira linha gigante | Payload é envelope pequeno; conteúdo binário continua no `ContentStorage` (fora do escopo) |
| Tabela crescer sem limite nesta fase | Aceito temporariamente; retenção entra em C-11 |
| On-prem sem broker acumular pendências | Nenhum produtor assíncrono existe ainda; quando existir, C-08 exigirá documentar broker no compose |

## 10. Completion Metadata

- **Archived on**: —
- **Duration**: —
- **Archive path**: —
- **Files changed**: —

---

## 11. Emendas finais de implementação (registradas, não reabertas)

- `management.health.rabbit.enabled=${MANAGEMENT_HEALTH_RABBIT_ENABLED:false}` foi acrescentado ao `application.properties`: o starter AMQP em runtime cria o `RabbitHealthIndicator`, e sem essa chave o healthcheck on-prem do C-07 ficava DOWN sem broker. Operadores com broker podem ligar por env.
- `@ConditionalOnMissingBean` foi removido de `RabbitMqEventSink` e `RabbitMqDeadLetterPublisher`: em classes component-scanned, a condição deixou o bean de DLQ ausente no contexto dos ITs. Ambos permanecem `@Component`, sem ambiguidade observada no gate.
- Os pinos de migrations em `OnPremSmokeIT`, `OnPremPackageContractTest`, `AclSnapshotConsistencyIT`, `VersionKindIT` e `docs/onprem.md` passaram de 39/`v20261123001` para 40/`v20261203001`, consequência direta da migration `V20261203001` do próprio C-08.
- `OutboxRelayIT` constrói seu `ObjectMapper` localmente; o contexto Spring não expõe esse bean e nenhum bean novo foi adicionado só para o teste.
