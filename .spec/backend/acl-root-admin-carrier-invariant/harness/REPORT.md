# REPORT — SPEC B loop 2 (C-1, C-2, C-3, A-1, A-2, A-4)

**Demand:** `acl-root-admin-carrier-invariant` (SPEC B) · **Phase:** BugFix → BugReview
**Agent:** developer-engineer · **Date:** 2026-10-12 · **gitSha:** `35281d8`
**Contract:** `.spec/backend/acl-root-admin-carrier-invariant/SPEC-B.md` (D1..D6, R1..R8, N1..N6)

## What was fixed

| # | Finding | Fix |
|---|---|---|
| **C-2** | CHECK was value-only; admitted `SUSPENDED`+NULL and `ACTIVE`+`GLOBAL_BLOCK` | New migration `V20261012001` replaces `chk_company_user_suspension_source` with the **conjunctive** invariant (same name), keeping the value restriction. `SuspensionProvenanceConstraintIT` proves 23514 in both directions **and names the constraint**. Also fixed the production consequence: tenant `remove` on a suspended membership now clears provenance (else the tighter CHECK would turn it into a 400). |
| **C-3** | choke point verified by a one-time hand search | `SuspensionSourceChokePointTest` — scans `backend/**/src/main/java`, live allowlist (bare reason fails, stale entry fails, missing root fails), and a **self-test** that runs the same scanner over a synthetic tree with an illicit `setStatus(SUSPENDED)` and asserts the build-check is RED. |
| **C-1** | declared 1707, irreproducible | Full suite counted by the XML method (sum of `tests` attribute of every TEST-*.xml): **1810 = 1050 surefire + 760 failsafe**, 0/0/0. Log `harness/h1-suite-VERIFIED.log` + `harness/h1-count-VERIFIED.md`. Delta vs SPEC A = **+38** — **atribuição reconstruída, não artefato**: o total do SPEC A (1772 = 1025 + 747) foi medido num run cujo log **não está versionado** neste repositório. O número auditável é **1810**, re-executável pelos XML em disco (método em `h1-count-VERIFIED.md`). O delta interno deste loop (+14 = 4+2+5+1+2 testes) fecha contra a medição pré-loop do review (1796), que também é reconstruída. Registrado como **dívida de registro**: de agora em diante o log de cada run entra versionado junto do número. |
| **A-1** | H3 without Network/Console artefact | Real backend :8081 + disposable Postgres + Chrome DevTools: `victim login before = 200`, `block-global = 204`, `victim login after = 403`. `harness/h3-network-console-VERIFIED.log` + `.png`. |
| **A-2** | `occurred_at` `LocalDateTime` over `TIMESTAMPTZ` | `IdentityGlobalBlockAuditEntity.occurredAt` is now `Instant`; cascader writes `Instant.now()`; unit assertion + `information_schema` pin (`timestamp with time zone`). |
| **A-4** | no negative atomicity proof | `GlobalBlockBackfillRollbackIT` injects a DB trigger that fails the 2nd audit insert, asserts the whole company rolled back, and proves **two inserts were attempted** (non-transactional sequence) plus a converge-control. |

## H1 — Suite Completa
- Command: `mvn clean install -Dintegration.test.skip=false -Pintegration` (JDK 21.0.8-zulu)
- Result: ✅ **BUILD SUCCESS**, exit 0, 3:58 min, whole reactor
- Unit: 1050 passed / 0 failed / 0 skipped (112 XML) · IT: 760 passed / 0 failed / 0 skipped (88 XML)
- Method: sum of the `tests` attribute of every JUnit XML (Surefire + Failsafe)
- Log: `harness/h1-suite-VERIFIED.log`

## H2 — Débito Pré-existente
- Antes do dev: 0 falhas.
- The first full run (16:29) surfaced **one** failure, `CompanyUserOnboardingIT.whenSecondCompanyAdmin_then404` (expected 404, got 201). Root cause: the class never seeds the `role` table and depends on a sibling IT having done so; the new IT set shifted execution order and exposed it. **Test-only isolation fix** (seed roles in `@BeforeEach`), not an assertion change. Second full run: 0 failures.

## H3 — E2E (A-1)
- Disposable Postgres `atlas-ecm-specb-pg` :5434 (`atlas_specb`), backend real :8081 (`h3-boot-harness.sh`, 30 migrations incl. `V20261012001`).
- Verdicts: `victim login before = 200` → `block-global = 204` → `victim login after = 403`.
- Network: 7 req, 5x 2xx, 2x 4xx (favicon 401 + the 403 under test), **0 5xx**, 0 `/api/api/`.
- Console: 2 entries, both the browser's own network log (favicon **401** + the **403** under test); **0 application JS error, 0 warning**.
- **Exceção declarada ao critério literal do H3** ("Console zero `[ERROR]`"): este repositório **não tem frontend** (`AGENTS.md`: *"Sem `integration-test` e sem `frontend` ainda"*), então o harness é API-through-browser. Os 2 `[error]` são logs de rede do próprio browser sobre respostas HTTP corretas — **inevitáveis e semanticamente corretos** para um endpoint de API. O critério é atendido no que ele existe para proteger (zero erro de aplicação); a exceção fica registrada em vez de o número ser maquiado.
- DB: victim `app_user=BLOCKED_GLOBAL`, membership `SUSPENDED`+`GLOBAL_BLOCK`, audit `IDENTITY_GLOBAL_BLOCK/RUNTIME`; `occurred_at` = `timestamp with time zone`; the conjunctive CHECK visible in `pg_constraint`.
- Artefacts: `h3-network-console-VERIFIED.log`, `h3-network-console-VERIFIED.png`, `h3-boot-harness.sh`.

## H4 — Avaliação Contínua
- Telas: N/A (no product screen for `/internal/users/**`). Declared.
- Negócio: cascade suspends all ACTIVE memberships with provenance; already-SUSPENDED untouched; unblock restores account only; tenant remove clears provenance.
- Lógica: DB-enforced conjunctive invariant; per-company rollback atomic (DB aborts the tx); no N+1 introduced.
- Performance: N/A (no hot path changed).

## H5 — Encerramento + Brain
- Cleanup: backend killed by PID from `lsof :8081` (owner confirmed `AtlasEcmApplication` of this project); container `atlas-ecm-specb-pg` removed; **:8081 free, :5434 free**; **:8080/:5173 belong to another project and were NOT killed** (owner confirmed by `ps`).
- No `pkill -f` used.
- `brain_store` executed (see `brainStore` in `acl-root-admin-carrier-invariant-loop2.json`).

## Mutation / RED proofs (all reverted; logs versioned)

| Proof | Mutation | Result |
|---|---|---|
| A-2 | `occurredAt` reverted to `LocalDateTime` | `GlobalBlockCascaderTest` RED (`but was instance of LocalDateTime`) — `harness/mutation-a2-localdatetime-RED.log` |
| C-3 | injected `setStatus(SUSPENDED)` in `GlobalBlockCascader` | `SuspensionSourceChokePointTest` RED (`Expecting empty but was: ["GlobalBlockCascader#mutationProbe"]`) — `harness/mutation-c3-illicit-writer-RED.log` |
| C-2 | CHECK reverted to value-only | `SuspensionProvenanceConstraintIT` RED (3 negatives accepted) — `harness/mutation-c2-value-only-check-RED.log` |
| A-4 | (propagation mutations did not flip the test because PostgreSQL aborts the transaction on the injected error, so a single-tx company always rolls back) | replaced by a deterministic in-test proof: the sequence `last_value = 2` proves two audit inserts were attempted before the rollback, plus a converge-control |

## Conclusion
- C-1, C-2, C-3, A-1, A-2, A-4 closed with proof. Suite 0 failures. H1/H3/H4/H5 present.
- Blockers: none.
