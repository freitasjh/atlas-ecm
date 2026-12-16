# VERIFY — ADR-002 LGPD: tombstone de app_user, trilha intacta e client_ip guardado (C-11)

> Modo `verify` do sdd-compiler, gate `asserts/verify-gate.md`. Branch
> `adr/prd-retencao-lgpd/02-anonimizacao-lgpd` @ LG-001..009 + correções da revisão.
> Nenhum verde absoluto é afirmado além da evidência literal coletada abaixo.

## Evidência literal coletada (gates)

- `commands.suiteFull` = `mvn clean install` em `backend/` (JDK 21 Zulu 21.0.8 +
  Docker, `checkstyle.skip=true`): **BUILD SUCCESS**, **Tests run: 1028, Failures: 0,
  Errors: 0, Skipped: 0** (log `/tmp/c11-final-suitefull.log`). Sandbox amplo apenas
  para o cache buildx do `OnPremSmokeIT` (6/6).
- `LgpdErasureIT` **6/6** (a)–(g) — relatório Failsafe do bootstrap.
- Regressão: `RetentionPurgeJobIT` **21/21**, `RetentionPolicyIT` **5/5**,
  `LegalHoldIT` **7/7**, `RetentionScopeTest` **8/8**,
  `TenantScopedRouteSweepIT` **3/3**, `AuditCoverageSweepIT` **12/12**,
  `AclSnapshotConsistencyIT` **12/12**, `OnPremSmokeIT` **6/6**.
- Gate estático: `runPrdChecks ok:true` (PRD-01/ADR-01/ADR-02 PASS),
  `check-prd 27/27`; 44 migrations reais, terminal `v20261218002` nos pins.
- Revisão independente: parecer REPROVADO com 3 🟠 (F1 TOCTOU, F2 hash do 2º
  admin ignorado, F3 pins) + 🟡 contenção de lock. **F1/F2/🟡 corrigidos** com
  `ErasureLockHandle`, `eraseClientIpLocked`, CAS em `RetentionRunPortImpl`,
  exceção 409 e comparação do hash enviado; F3 corrigido nos pins LG-009.
- Zero toque em `AuditAction`/`AuditActionTest` (D-G); zero literals `USER_ERASURE_*`.

## Dimensão 1 — Completeness ✅

- [x] **Tasks 100%**: zero `- [ ]` restantes em `TASKS.md` deste ADR (LG-001..009).
- [x] **Sem TODOs**: `grep -rn 'TODO|FIXME|HACK'` em `backend/{identity,audit,document,access-control}` = 0 hits.
- [x] **Sem tasks puladas**: nenhuma task `N/A`.
- [x] **BDD coberto**: `LgpdErasureIT` (a)–(g) + unit tests por guarda, hash, tombstone, D-D e lock.

## Dimensão 2 — Correctness ✅

- [x] **Build limpo**: `mvn clean install` integral BUILD SUCCESS (1028/0/0).
- [x] **Testes passando**: zero falhas; zero ITs pulados.
- [ ] **Cobertura percentual (≥80% service / ≥90% domain)**: relatório Jacoco
  **não coletado** — mesmo gap nomeado do ADR-001/C-10; percentual não afirmado.
- [x] **RF/NFR × código** (SPEC §8.1/§8.2):

| ID | Evidência |
|---|---|
| RF-01 | `UserStatus.ERASED` + `V20261218002` (`ck_app_user_status`), `UserStatusTest`; CHECK textual em `LgpdErasureIT` (b) |
| RF-02/03 | `UserErasureServiceImpl` (hash canônico, run via `RetentionRunPort`) + `AuditErasurePort` (COUNT DISTINCT, predicado duplo) |
| RF-04 | Tombstone 6 campos em `UserTombstoneWriter` (tx própria) + confirmação dupla com hash enviado + 409/403/422/404/502 mapeados (`LgpdErasureIT` f) |
| RF-05 | `AuditErasurePortImpl` — UPDATE `client_ip` só na janela, advisory lock em conexão dedicada, unlock/close em `finally` (IT d) |
| RF-06 | Guardas anti-ressurreição login×2/accept/invite/createDirect/grantPlatformRole/update/block/unblock (IT e + unit), 403 para invite per SPEC §7.3 |
| RF-07 | `USER_ERASE` 30º `adminOnly` (PLATFORM_ADMIN), `PermissionCatalogTest`/`GlobalBlockPermissionTest` 30 códigos |
| RF-08 | Documento autoral preservado; soft-delete ≠ erasure; purge físico ADR-001 encerra conteúdo (IT g) |
| RF-09/10 | Run `ERASURE` (`company_id=NULL`, `run_kind` no JSONB) é a trilha; zero literais `AuditAction`; DTOs sem PII; `@HasPermission("USER_ERASE")` |

- [x] **RBAC correto**: 2 endpoints `@HasPermission("USER_ERASE")`, platform-only;
  tenant-admin 403 antes do lookup provado no IT; `@TenantScoped` ausente + allowlist
  no `TenantScopedRouteSweepIT` (JWT global sem company claim funciona).
- [x] **Multi-tenancy**: `app_user` global com titular multi-tenant; `company_id=NULL`
  discriminado por `run_kind=ERASURE`; nenhum cross-tenant 404 vazamento de existência.

## Dimensão 3 — Coerência ✅

- [x] **ADRs refletidos**: tombstone in-place, trilha intacta (UUIDs órfãos, nunca
  NULL retroativo), `client_ip` só via função guardada, confirmação dupla com hash,
  porta `identity/api`, zero `DELETE app_user`, zero reuso de `BLOCKED_GLOBAL`.
- [x] **Sem vazamento de camada**: `identity/impl` não chama SQL de auditoria direto
  (`RetentionScopeTest` estendido); `audit/impl` nunca escreve `app_user`;
  `identity/web → audit/api` acíclico; controllers só DTOs.
- [x] **Naming**: `LG-*`, `UserErasureService`, `AuditErasurePort`, `ErasureLockHandle`.
- [x] **Frontend**: N/A — nenhuma mudança frontend neste ADR.

## Resultado Final

```
VERIFY STATUS: APPROVED ✅

Bloqueadores encontrados: nenhum.

Observações (ressalvas aceitas, não bloqueantes):
- Cobertura percentual não coletada (sem plugin Jacoco no gate).
- confirmed_snapshot segue booleano em runs ERASURE (SPEC-002 §6.3) enquanto
  ADR-001 SPEC §5.4 o define como objeto|null em runs PURGE; contratos por
  run_kind, sem colisão observada nos ITs.
- §6.4.1 passo 2 (path userId ≠ subject) é aplicado no controller via
  RetentionRunPort.findRun, não no service (execute não recebe userId por contrato).
- Re-registro com email original cria nova app_user (UUID distinto) — decisão
  D-H explicitamente aceita; tombstone intacto, sem ressurreição.
- Mid-window rollback de erase perde todos os slices (uma REQUIRES_NEW para a
  janela inteira); progresso persistido é 0 e a aritmética D-D de retomada casa.
- Qualificação jurídica (art. 16, I vs art. 18, VI) segue pendência DPO do §16/Q-02,
  não bloqueante por decisão do owner.
```
