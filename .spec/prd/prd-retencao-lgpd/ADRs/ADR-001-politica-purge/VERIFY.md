# VERIFY — ADR-001 Política de retenção, legal hold e purge auditado (C-11)

> Modo `verify` do sdd-compiler, gate `asserts/verify-gate.md`. Branch
> `adr/prd-retencao-lgpd/01-politica-purge` @ lote RT-001..012 + correções da revisão.
> Nenhum verde absoluto é afirmado além da evidência literal coletada abaixo.

## Evidência literal coletada (gates)

- `commands.suiteFull` = `mvn clean install` em `backend/` (JDK 21 Zulu 21.0.8 +
  Docker, `checkstyle.skip=true`): **BUILD SUCCESS**, **Tests run: 1022, Failures: 0,
  Errors: 0, Skipped: 0** (log `/tmp/c11-adr001-suitefull.log`; Failsafe 126 classes de
  relatório).
- Novos ITs (Failsafe, reports do bootstrap): `RetentionPurgeJobIT` **21/21**,
  `RetentionPolicyIT` **5/5**, `LegalHoldIT` **7/7**, `RetentionScopeTest` **7/7**,
  `TenantScopedRouteSweepIT` **3/3**, `DocumentLockScopeTest` **4/4**.
- Regressão: `AclSnapshotConsistencyIT` **12/12**, `AuditCoverageSweepIT` **12/12**,
  `AclAuditRetentionIT` **4/4**, `AuditAppendOnlyIT` **9/9**, `AuditRollbackIT` **3/3**,
  `OnPremSmokeIT` **6/6**, `SchemaAlignmentTest` **9/9**.
- Ambiente: suíte verde após poda autorizada de redes Docker órfãs
  (33 → 13; exaustão prévia de pools IPAM) e execução com HOME do buildx gravável.
  Este é o primeiro `suiteFull` **absolutamente verde** do C-11 (o C-10 VERIFY
  registrou 5 falhas ambientais no smoke).
- Gate estático: `runPrdChecks ok:true` (PRD-01/ADR-01/ADR-02 PASS),
  `check-prd 27/27`.
- Revisão independente: parecer REPROVADO com 🔴 F1 (sweep de rotas) + 🟠 F2–F5;
  **todos os bloqueantes e altos corrigidos** (F1–F8, F12–F14), com deferrals nomeados
  e aceitos abaixo. Diferença de migrations: **somente** `V20261218001` novo —
  zero toque em `V20261217001`, `V20260924002`, trigger/REVOKE do C-10.

## Dimensão 1 — Completeness ✅

- [x] **Tasks 100%**: zero `- [ ]` restantes em `TASKS.md` deste ADR (RT-001..RT-012).
- [x] **Sem TODOs**: `grep -rn 'TODO|FIXME|HACK'` em `backend/audit`,
  `backend/document/{api,impl}`, `backend/access-control/{api,impl}` = 0 hits
  (fontes Java/SQL, fora de `target/`).
- [x] **Sem tasks puladas**: nenhuma task `N/A`.
- [x] **BDD coberto**: cenários sucesso/falha/borda de RT-001..012 executados
  (`RetentionPurgeJobIT` (a)–(j), `RetentionPolicyIT` (a)(c)(e)+(b)(d),
  `LegalHoldIT` (a)–(d), 8 áreas de falha da review com testes novos).

## Dimensão 2 — Correctness ✅

- [x] **Build limpo**: `mvn clean install` integral BUILD SUCCESS (evidência acima).
- [x] **Testes passando**: 1022/0/0; zero ITs pulados.
- [ ] **Cobertura percentual (≥80% service / ≥90% domain)**: relatório Jacoco
  **não coletado** — repo não configura plugin de cobertura corroborado neste gate;
  gap nomeado, percentual não afirmado (mesma ressalva do C-10 VERIFY).
- [x] **RF/NFR × código** (SPEC §8.1/§8.2, evidências verificáveis):

| ID | Evidência |
|---|---|
| RF-01/02 | `retention_policy`/`legal_hold`/`retention_purge_run` + 3 entidades em `SchemaAlignmentTest`; precedência `TYPE>TENANT>GLOBAL` em documents e `TENANT>GLOBAL` em trilhas (`RetentionPolicyIT`, `V20261218001`) |
| RF-03/04 | Confirmação dupla `RETENTION_PURGE` (29º) + `RETENTION_PURGE_REJECTED` auditado; idempotência retomável (`RetentionPurgeJobIT` c/e/j) |
| RF-05/06 | Piso de 7 anos intacto no CHECK e nas funções; `AclAuditRetentionIT` 4/4; `AuditAppendOnlyIT` 9/9 |
| RF-07/08 | Ordem binários→documents→ACL→`audit_event` com `dangling_pending` (f) e stop/on-resume; run `FAILED` sobrevive ao rollback (b) |
| RF-09–14 | `RetentionScopeTest` portas estreitas; `RetentionBatchExecutor`; tripé B1 nos dois mundos (a); `docs/onprem.md` §6; `TenantScopedRouteSweepIT` 3/3 |
| NFR-01..06 | `ddl-auto=none`, 8 locations inalteradas, `search_path` fixo, `REVOKE`/GRANT mínimos, `harness.config.json` `suiteFull` verde |

- [x] **RBAC correto**: 4 endpoints `@HasPermission("RETENTION_PURGE")`;
  `PermissionCatalogTest` 29 códigos (ALL_CODES/PLATFORM_ONLY atualizados),
  `GlobalBlockPermissionTest` 29; `TenantScopedRouteSweepIT` classifica as 4 rotas
  na allowlist com escopo decidido na service (platform tenantless preservado).
- [x] **Multi-tenancy**: `RetentionPurgeJobIT` cross-tenant 404, tenant-admin
  restrito, run global sem contexto; `AclAuditRetentionIT`/`AuditQueryIT` verdes.

## Dimensão 3 — Coerência ✅

- [x] **ADRs refletidos**: funções guardadas `purge_audit_event_batch`/
  `erase_audit_client_ip_batch`, janela DISABLE/ENABLE por lote, run commitado
  antes, tripé B1, refcount sem dupla baixa, `run_kind` no JSONB, portas
  `RetentionRunPort`/`DocumentPurgePort`/`AclAuditPurgePort` — nomes congelados
  na SPEC e presentes no código.
- [x] **Sem vazamento de camada**: `audit/impl` só escreve trilha via funções;
  `RetentionScopeTest` varre imports de `document.impl`/`accesscontrol.impl`,
  literais de função e tabela de run; controllers só DTOs; `audit/impl` não
  depende de `identity/*`.
- [x] **Naming**: `RT-*` e classes das SPEC §5.5.
- [x] **Frontend**: N/A — nenhuma mudança frontend neste ADR.

## Resultado Final

```
VERIFY STATUS: APPROVED ✅

Bloqueadores encontrados: nenhum.

Observações (ressalvas aceitas, não bloqueantes):
- Cobertura percentual não coletada (sem plugin Jacoco no gate); evidência é a
  suíte integral + ITs nomeados.
- F9 (flagado na review): completeRun/failRun invertem dry_run=false inclusive
  em runs de scheduler dry — contrato D-A do SPEC §5.5; counts carregam a
  verdade (zero DELETE). Recomendada emenda futura para flip condicional.
- F10: recorder de recusa falha é engolido com log (`recordRefusalQuietly`);
  a linha do run com rejection_reason persiste (RF-08 preservado).
- F11: hash canônico amarra documents/acl/audit (3 famílias), não
  versions/locks/contents/binaries (sem espelhos congelados); registro na
  limitação da dupla confirmação.
- F15: retorno das funções usa cardinality(ids), não ROW_COUNT; sob advisory
  lock e produtores INSERT-only a contagem é exata na prática.
- Corrida residual F4 (upload concorrente de hash idêntico durante o lote):
  DELETE condicional atômico + probe de dangling na retomada mitigam; janela
  documentada no javadoc de DocumentPurgePortImpl.
- Dívida DV-4: `acl_audit_*` permanece sem trigger/REVOKE próprios (decisão
  congelada no ADR, não esquecimento).
```
