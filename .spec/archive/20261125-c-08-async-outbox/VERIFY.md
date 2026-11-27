# VERIFY — C-08: Plataforma assíncrona confiável (outbox + relay)

- **Data**: 2026-11-25
- **Feature**: `c-08-async-outbox`
- **Veredito**: **3/3 APPROVED** (com ressalva herdada do C-07, não desta capacidade)
- **Observação**: a pendência HITL do C-07 — execução literal de `docs/onprem.md` por operador humano com cronômetro — permanece registrada em `workflow-state.json`. Ela não é critério de pronto do C-08 e não é reivindicada aqui.

## 1. Completeness

| Item | Resultado |
|---|---|
| Tasks TDD BE-01…BE-06 | **6/6 concluídas**; os 74 checkboxes aplicáveis em `TASKS.md` estão marcados |
| RF-C08-01…RF-C08-13 | **13/13** rastreados em PROPOSAL → SPEC → PLAN → TASKS → execução |
| RNF-C08-01…RNF-C08-09 | **9/9** rastreados e fechados |
| Casos canônicos (a)…(l) | **12/12** verificados por teste nomeado, gate ou varredura estática |
| Critérios de pronto do roadmap | **4/4** automatizados: migration, `OutboxRelayIT`, `OutboxRollbackIT`, `TenantAdminRootGrantTransactionIT` |
| Revisões por batch | BE-01…BE-03: 1 🔴 + 4 🟠 corrigidos e re-revisados; BE-04…BE-06: 3 🟠, 2 corrigidos e 1 justificado como varredura manual; revisão final **PASSED, 0 🔴** |

## 2. Correctness

- **Gate canônico**: `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -B clean install` em `backend/` ⇒ exit 0, **BUILD SUCCESS**, 53 módulos, 06:09 min, JDK 21.1 + Docker/Testcontainers PostgreSQL 16.9 e RabbitMQ 3.13. Sem `-DskipTests`, `-DskipITs` ou `@Disabled` relevante.
- **Contagem verificada nos relatórios**: **2222 testes = 1338 Surefire + 884 Failsafe, 0 falhas / 0 erros / 0 skips**.
- **`OutboxRelayIT`**: **5/0/0/0** — evento gravado na transação do produtor, `PENDING` após commit, entrega após relay, broker indisponível preserva linha, reentrega duplicada por chave é no-op, dois tenants isolados, confirm real com headers e DLQ por exaustão.
- **`OutboxRollbackIT`**: **1/0/0/0** — rollback não deixa linha e não chama o sink.
- **`TenantAdminRootGrantTransactionIT`**: **1/0/0/0** — `Propagation.MANDATORY` e a invariante “admin ativo ⇒ raiz utilizável” intactas.
- **`OnPremSmokeIT`**: **6/0/0/0** — health UP e **40 migrations** até `v20261203001`; o indicador Rabbit é opt-in (`MANAGEMENT_HEALTH_RABBIT_ENABLED`), então a ausência de broker não derruba o pacote C-07.
- **Regressões de pin corrigidas**: `AclSnapshotConsistencyIT` e `VersionKindIT` passaram a esperar 40 migrations; `OnPremPackageContractTest` e `docs/onprem.md` passaram a esperar `40|40|20261203001`. Todos verdes no gate final.
- **Envio ao broker**: publisher confirm obrigatório, `ReturnsCallback` registrado para tratar mensagem não roteada como falha, socket timeout de 3 s, envelopes com `occurred_at` persistido e headers `x-atlas-idempotency-key`, `x-atlas-event-id`, `x-atlas-attempt`; DLQ acrescenta `x-atlas-failure`. Nenhum payload ou segredo em log.

## 3. Coherence

- **ADRs locais refletidos**: ADR-C08-01 (outbox transacional + relay), ADR-C08-02 (topologia, idempotência e DLQ), ADR-C08-03 (nenhum listener existente migrado), ADR-C08-04 (produtor fail-closed), ADR-C08-05 (`@Scheduled`, sem Quartz) e ADR-C08-06 (at-least-once, observabilidade e retenção).
- **Duração e contrato reais**: entrega é at-least-once; consumidores futuros devem deduplicar pela chave. Ordem global não é contrato C-08. `DEAD` não tem reprocessamento automático nem endpoint. O health do Rabbit é desligado por default e pode ser ligado por env.
- **Fora do escopo, sem alteração de domínio**: nenhum listener, evento de domínio, publicador existente, controller, rota, webhook, OCR, captura, Quartz ou endpoint de reprocessamento foi introduzido. `platform/web` não existe.
- **Varredura de escopo manual**: `git diff --name-only` revisado; as únicas mudanças de código são `backend/platform/**`, `backend/pom.xml`, `backend/bootstrap/pom.xml`, `application.properties`, `SchemaAlignmentTest`, ITs de `it/platform`, três ITs de pin/runbook atualizados por causa da 40ª migration e `docs/onprem.md`. Nenhuma alteração em `docker/`, listeners de domínio, capacidades arquivadas, `.github/` ou frontend por esta capacidade.
- **Estado e arquivamento**: `workflow-state.json` registra C-08 como `Completed`, `previous_phase=Testing`, `next_phase=C-09 ...`, `code_review_status=passed`, `harness_status=passed`; `spec-developed.md` registra a entrega; artefatos movidos para `.spec/archive/20261125-c-08-async-outbox/`. Nenhum commit foi criado.

## Veredito final

**3/3 APPROVED.** C-08 está completa e verificada. A ressalva HITL do C-07 permanece visível e não é reivindicada como fechada por esta capacidade.
