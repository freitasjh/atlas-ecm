# VERIFY — C-09: Check-in / check-out com `document_lock`

- **Data**: 2026-11-25
- **Feature**: `c-09-document-lock`
- **Veredito**: **3/3 APPROVED** (com ressalva herdada do C-07, não desta capacidade)
- **Observação**: a pendência HITL do C-07 (execução literal de `docs/onprem.md` por operador humano) permanece em `workflow-state.json`. Ela não é critério de pronto do C-09 e não é reivindicada aqui.

## 1. Completeness

| Item | Resultado |
|---|---|
| Tasks TDD BE-01…BE-07 | **7/7 concluídas**; 74 checkboxes aplicáveis fechados em `TASKS.md` |
| RF-C09-01…RF-C09-15 | **15/15** rastreados em PROPOSAL → SPEC → PLAN → TASKS → execução |
| RNF-C09-01…RNF-C09-08 | **8/8** rastreados e fechados |
| Casos canônicos (a)…(l) | **12/12** verificados por teste nomeado, gate ou varredura estática |
| Critérios de pronto do roadmap | **5/5**: migration `document_lock`, `DocumentLockIT`, `ConcurrencyIT`, `TenantAdminRootGrantTransactionIT`, pins de 41 migrations |
| Revisões por batch | BE-01..BE-04: 1 🔴 + 3 🟠 corrigidos/re-revisados; BE-05..BE-07: 1 🔴 + 2 🟠 corrigidos/re-revisados; revisão final **PASSED, 0 findings** |

## 2. Correctness

- **Gate canônico**: `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -B clean install` em `backend/` ⇒ exit 0, **BUILD SUCCESS**, 53 módulos, 06:22 min, JDK 21 + Docker/Testcontainers PostgreSQL. Sem `-DskipTests`, `-DskipITs` ou bypass.
- **Contagem verificada nos relatórios**: **2293 testes = 1386 Surefire + 907 Failsafe, 0 falhas / 0 erros / 0 skips**.
- **`DocumentLockIT`**: **23/0/0/0** — aquisição atômica com perdedor `409`, check-in com versão + remoção do lock na mesma transação, comentário 10..1000, `base_version_id`/`comment` persistidos, takeover por `expires_at` com token novo e perdedor `409`, cancelamento pelo holder, force-unlock por `MANAGE` com evento no outbox, guard em `POST /versions`/metadata-only/restore inclusive para o holder, cross-tenant `404`, rollback sem versão/lock/evento e quatro eventos com wire congelado.
- **Regressões**: `TenantAdminRootGrantTransactionIT` **1/0/0/0**, `ConcurrencyIT` **5/0/0/0**, `VersionKindIT` **8/0/0/0**, `OnPremSmokeIT` **6/0/0/0** com 41 migrations até `v20261216001`. `AclSnapshotConsistencyIT` **12/0/0/0**.
- **Concorrência e transação**: `INSERT ... ON CONFLICT DO NOTHING` + CAS por `lock_token`; check-in usa `DocumentVersionCheckInWriter` resolvido por `ObjectProvider`, cria a versão pelo caminho interno sem guard, remove o lock e publica `DocumentCheckedIn` na mesma transação. Rollback provado nos três lados.
- **Erros e privacidade**: `409 DOCUMENT_LOCKED` expõe somente `holderCompanyUserId`; `409 DOCUMENT_LOCK_CONFLICT`, `403 LOCK_MANAGE_REQUIRED`, `403 LOCK_HOLDER_REQUIRED`, `422 DOCUMENT_CHECKIN_COMMENT_REQUIRED`. Logs sem comentário longo, `reason`, conteúdo, JWT ou e-mail.
- **Correções runtime validadas**: ObjectMapper estático no publisher (contexto Spring), fixture `expireLock` backdatando `acquired_at` e `expires_at`, chave do evento de discard no token correto, allowlist dos quatro pinos de migration no scope test e injeção lazy do writer para ITs com `@MockitoBean DocumentVersionService`.

## 3. Coherence

- **ADRs refletidos**: ADR-C09-01 (tabela separada), ADR-C09-02 (guard central), ADR-C09-03 (check-in atômico), ADR-C09-04 (WRITE/MANAGE sem EDIT), ADR-C09-05 (TTL 8 h sem heartbeat), ADR-C09-06 (wire congelado), ADR-C09-07 (FK composta do holder). ADR-009 foi honrado: `base_version_id`, `comment`, cancelamento pelo holder e force-unlock auditado.
- **Contrato de eventos**: `DocumentCheckedOut`, `DocumentCheckedIn`, `DocumentLockDiscarded`, `DocumentLockForceReleased`, todos com `aggregateType=DOCUMENT`, `aggregateId=documentId`, payload e `idempotencyKey` da SPEC §6. C-10 consumirá sem retrabalho do domínio.
- **Fora do escopo, sem alteração de domínio**: nenhuma coluna em `documents`, nenhum `audit_event`, Quartz, frontend, webhook/OCR/captura, reprocessamento de lock, `docker/` ou runbook C-07 alterados por esta capacidade (o runbook teve apenas o pino de migrations atualizado). Nenhum listener existente foi modificado.
- **Varredura de escopo manual**: `git diff --name-only` revisado; mudanças de código restritas a `document/{api,impl,dbupdate,web/internal}`, testes C-09 em `bootstrap`, `application.properties`, `SchemaAlignmentTest`, quatro ITs de pin, `docs/onprem.md` (pino), `AGENTS.md` (notas) e artefatos SDD. Nenhuma alteração em `.github/`, frontend, migration aplicada ou PACOTE C-07.
- **Estado e arquivamento**: `workflow-state.json` registra C-09 como `Completed`, `previous_phase=Testing`, `next_phase=C-10 ...`, `code_review_status=passed`, `harness_status=passed`; `spec-developed.md` registra a entrega; artefatos movidos para `.spec/archive/20261125-c-09-document-lock/`. Nenhum commit foi criado.

## Veredito final

**3/3 APPROVED.** C-09 está completa e verificada. A ressalva HITL do C-07 permanece visível e não é reivindicada por esta capacidade.
