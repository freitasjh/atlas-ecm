# P9 / B9.3 — Rollback & Compensation Plan (pré/pós-tráfego)

> ⚠️ **NOTA DE LOCALIZAÇÃO (conflito de gate declarado).** O contrato do batch
> pediu `.spec/backend/acl-secure-by-default/evidence/p9/rollback-compensation-plan.md`.
> O gate nega escrita de `qa-engineer` fora de `harness/`
> (`.opencode/plugins/gate.js:447` → `qa-scope-violation`). Escrito no caminho
> permitido `harness/`. Ver §10 de `production-readiness.md`.

> Feature: `acl-secure-by-default` · Batch: **B9.3** (Release/Readiness) ·
> Owner: **qa-engineer** · Date: 2026-10-14 · HEAD `35281d8`.
> Microtask: `MT-B9.3-03` (snapshot/restore/compensação + no-flag-removal).
>
> **Documento de plano. ZERO execução.** Nenhum snapshot foi tirado, nenhuma
> migration aplicada/revertida, nenhuma flag tocada. Rollback de produção só
> ocorre em D0–D4, com aprovação humana explícita.

---

## 0. Fonte normativa

| Fonte | Regra |
|---|---|
| SPEC ADR-016 (linhas 99-103) | "Kill-switch fail-closed": `enabled=false` **não** libera L2 — falha readiness/nega acesso. **Rollback antes de tráfego usa snapshot testado; depois de tráfego usa migration compensatória aprovada. A flag não é mecanismo normal de operação nem rollback.** |
| SPEC §6 (RNF-15, linha 619) | "Rollback: Snapshot antes de tráfego; compensação depois; sem flag bypass." |
| SPEC §13 (linha 521) | "Compensação é nova migration baseada no manifest… Snapshot é rollback preferencial antes de tráfego." |
| SPEC §8 D4 (linha 670) | "depois de tráfego, rollback por compensação, nunca flag false." |
| `evidence/p3/flag-lifecycle.md` §4 | Remoção da flag = PR separado pós-D4; anti-removal guard. |
| `evidence/p2/migration-rollback-report.md` §3 | Estados de manifest e prova de delete/restore/compensação/idempotência. |
| B0.3 (`workflow-state.json` `freeze_readiness.rollback`) | "Before traffic use tested snapshot restore; after traffic use approved compensation only; never use enforcement=false as rollback." |

---

## 1. Definições

- **Pré-tráfego:** período em que a instância/ingress **ainda não** atende
  usuários reais com a ACL nova (freeze ativo, tráfego fechado). Estado reversível
  por **restauração de snapshot**.
- **Pós-tráfego:** período em que usuários reais já são atendidos com a ACL nova
  (D4 reabriu). Snapshot **não** é assumido disponível para sempre; reversão é por
  **compensação aprovada** (nova migration baseada no manifest).
- **Compensação:** migration/procedimento **novo** que reverte o efeito do bundle
  a partir do `node_grant_seed_manifest` (não uma reversão in-place do arquivo de
  migration aplicado).

---

## 2. Rollback PRÉ-TRÁFEGO = snapshot/restore testado

### 2.1 Princípio
Rollback preferencial antes de tráfego é a **restauração do snapshot**. Nunca se
"desfaz" uma migration editando o arquivo aplicado (proibido por
`db-migration-flyway.md`: migrations aplicadas não são alteradas).

### 2.2 Procedimento (executado só em D1, com owner/DBA)
1. **Freeze ativo + drain** (bloqueio de escrita ACL — D0) **antes** do snapshot.
2. **Snapshot** `pg_dump --format=custom --file <snapshot> <approved-target-db-url>`
   (owner/operador de backup). Sem PII exportada.
3. **Restore testado em DB isolado** (`postgres:16-alpine`) — comparação de
   contagens/checksums **antes** de qualquer DDL/DML no alvo (RNF-15; prova
   `AclMigrationReversalIT`/`DocumentRootMigrationIT`, `evidence/p2/…` §3.3).
4. **Inventário pré** (roots/grants/memberships/groups/users, redacted).
5. Aplicar bundle (D2) apenas se 1–4 verdes; tráfego permanece fechado.
6. **Falha em qualquer passo → restaurar o snapshot** e manter tráfego fechado;
   nenhum deploy parcial.

### 2.3 Invariantes
- Snapshot testado **antes** de migrar; nunca se assume o snapshot válido sem
  prova de restore.
- Banco principal nunca recebe DDL/DML fora do caminho aprovado.
- Rollback pré-tráfego **não** usa a flag.

---

## 3. Rollback PÓS-TRÁFEGO = compensação aprovada

### 3.1 Princípio
Depois que usuários reais são atendidos, o snapshot pode não estar mais
disponível/coerente (dados novos). A reversão é uma **migration compensatória
nova**, aprovada, baseada no `node_grant_seed_manifest` (SPEC §13 linha 521).

### 3.2 Máquina de estados do manifest (de `evidence/p2/…` §3.1)
| Estado | Significado | Replay |
|---|---|---|
| `CAPTURED` | linha legada capturada antes do delete | idempotente |
| `REVOKED` | grant removido, manifest mantido | no-op |
| `RESTORED` | grant restaurado por compensação | no-op |
| `COMPENSATED` | compensação concluída e auditada | no-op |
| `RETENTION` | retida (não purgada por ACL-REV) | no-op |
| `CONFLICT` | estado conflitante | **reparo humano**; nunca sobrescrito pela migration |
| `AMBIGUOUS` | origem de seed ambígua | **aborta tudo** (rollback total da TX) |

Estados protegidos `MANUAL`/`ROOT_SEEDER`/`null` são preservados (nunca
removidos pela compensação).

### 3.3 Procedimento (executado só em D4, com aprovação)
1. Detectar a necessidade (monitor: deny inesperado, lockout, 404 cross-tenant,
   409/500, query/window/grants/memberships — D4 `MT-D4-02`).
2. **Escolher compensação vs snapshot ANTES/DEPOIS do tráfego** (`MT-D4-03`):
   pós-tráfego ⇒ **compensação aprovada**.
3. Escrever nova migration de compensação baseada no manifest; **não** editar a
   migration aplicada.
4. Rodar em DB isolado (delete/restore/conflito/ambiguidade/retenção/compensação
   + replay no-op) — prova `AclMigrationReversalIT`.
5. Aplicar com auditoria imutável (7 anos) e revalidar readiness/smoke.
6. `CONFLICT`/`AMBIGUOUS` ⇒ **parar** e escalar para reparo humano autorizado;
   nunca automatizar.

### 3.4 Invariantes
- Compensação é **nova** migration (nunca reversão in-place).
- `CONFLICT`/`AMBIGUOUS` nunca são sobrescritos automaticamente.
- Toda compensação é auditada e idempotente (replay no-op).

---

## 4. PROIBIÇÃO: flag como rollback (ADR-016)

> **`atlas.acl.enforcement.enabled=false` NUNCA é rollback — nem pré, nem
> pós-tráfego.**

- `false` é **fail-closed** (SPEC ADR-016, `evidence/p3/flag-lifecycle.md` §1):
  readiness DOWN; `require()` nega / 503; todo acesso ACL negado.
- Ligar `false` para "soltar" o sistema **não** reverte a ACL — **derruba** o
  sistema. É o oposto de um rollback.
- A flag não é mecanismo normal de operação nem de reversão (ADR-016, linha 103).
- Nenhum bypass emergencial silencioso existe (ADR-016, linha 101).
- Enforcement de não-uso: `AclEnforcementDisabledFailClosedIT` +
  `AclReadinessHealthIndicatorTest` (false/missing/invalid/divergência → DOWN) +
  `AclRolloutReadinessIT`.

---

## 5. Política de NÃO-remoção de flag (no-flag-removal)

- A remoção de `atlas.acl.enforcement.enabled` é **PR separado de próximo
  release**, **somente após D4 verde** (SPEC §8 D4 `MT-D4-04`).
- **Nunca** no mesmo release do rollout; **nunca** automática; **nunca** por
  cron/CI (`evidence/p3/flag-lifecycle.md` §4.3).
- Pré-requisitos de remoção (checklist D4-green, `flag-lifecycle.md` §4.1):
  suíte 0 falhas · `AclRolloutReadinessIT`/`AclDefaultDenyIT`/`NodePermissionIT`/
  `DocumentPermissionIT`/`AclMigrationReversalIT`/`DocumentRootMigrationIT` verdes ·
  Flyway limpo · E2E H3 greenfield · security review sem fail · code review
  APPROVED · remoção de todas as referências de código (4 `@Value`,
  `AclEnforcementProperties`, `AclReadinessHealthIndicator`, linha em
  `application.properties`, `aclReadiness` do health).
- **Anti-removal guard:** `AclRolloutReadinessIT.TC-06` (falha se a flag for
  removida prematuramente) + code review + security review.
- **Neste batch (B9.3): NADA disso é executado.** A flag permanece intacta.

---

## 6. Matriz de decisão de rollback

| Momento | Mecanismo permitido | Mecanismo proibido |
|---|---|---|
| Pré-tráfego (freeze ativo, sem usuários reais) | **Snapshot/restore testado** | flag `false`; editar migration aplicada |
| Pós-tráfego (D4 reabriu) | **Compensação aprovada** (nova migration baseada no manifest) | flag `false`; snapshot assumido sempre disponível; reversão in-place |
| Estado `CONFLICT`/`AMBIGUOUS` | **Reparo humano autorizado** | sobrescrita automática |
| Qualquer momento | — | `atlas.acl.enforcement.enabled=false` como rollback |

---

## 7. Evidências que sustentam este plano (já existentes)

| Evidência | O que prova |
|---|---|
| `evidence/p2/migration-rollback-report.md` | estados de manifest, delete/restore/compensação/replay/idempotência, isolamento por company, ordem ACL-PROC<AUDIT<DOC-ROOT<REV |
| `evidence/p3/flag-lifecycle.md` | semântica fail-closed da flag; remoção pós-D4; anti-removal guard |
| `evidence/p9/bundle-manifest.md` | ordem/checksums das 4 migrations do bundle |
| `evidence/p9/version-and-order.md` | ordem lógica×física; ownership `folders`; sem placeholder |
| B0.3 (`workflow-state.json`) | política de rollback documentada; freeze `DOCUMENTED_NOT_ACTIVATED` |
| `AclMigrationReversalIT` (16/16), `DocumentRootMigrationIT` (5/5), `AclEnforcementDisabledFailClosedIT`, `AclRolloutReadinessIT` (5/5) | provas de máquina (suíte B9.1, 0/0/0) |

---

## 8. O que este batch NÃO fez (declarado)

- **Não** tirou snapshot nem restaurou (D1 é futuro).
- **Não** escreveu/aplicou migration de compensação (D4 é futuro).
- **Não** ativou freeze nem reabriu tráfego (D0/D4 são futuros).
- **Não** tocou a flag `atlas.acl.enforcement.enabled` (permanece intacta).
- **Não** executou D0–D4.

## 9. Handoff

- **orquestrador:** anexar este plano ao handoff de readiness; D0–D4 exigem
  aprovação explícita separada.
- **owner de produção/DBA:** operar snapshot/restore (pré-tráfego) e compensação
  (pós-tráfego) conforme §2/§3.
- **`developer-engineer`:** implementar a migration compensatória só em D4, após
  aprovação, baseada no manifest.
