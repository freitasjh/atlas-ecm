# VERIFY — `acl-secure-by-default`

**Data:** 2026-10-14 · **Fase:** Verify (P5) · **HEAD:** `35281d8` · **Fonte do estado:** `workflow-state.json` (batches[] + gates)
**Escopo:** ciclo completo P0→P9 (B0.1..B9.3). D0–D4 **fora** (operacional, não executado).

---

## 1. Completude — ✅ (com ressalva declarada)

| Item | Estado |
|---|---|
| Batches P0→P9 | **30/30 completos** (`workflow-state.json.batches[]`): microtasks N/N, review APPROVED, gates G0A..G9C assinados |
| TODOs/FIXME/HACK nos módulos ACL (`access-control`, `document`) | **0** (grep) |
| Tasks puladas sem justificativa | nenhuma |
| Cenários Sucesso/Falha/Borda (BDD) | cobertos: matriz L1 (27 casos), SEC-01..27, RNF-01..20, ITs por feature |

**Ressalva (declarada, não maquiada):** as colunas de estado/checkbox do `TASKS.md` **não eram mantidas** durante a execução — o rastreio de conclusão vive em `workflow-state.json.batches[]`. Nesta Verify a reconciliação foi **executada**: **186** checkboxes de P0→P9 (§3 preflight + §7 backlog: 39 de coluna-0 [gates de aprovação] + 147 indentados [MTs]) tickados com base nas evidências de batch; **zero** checkbox de D0–D4 foi tocado (não executados). Permanecem **57** unchecked: 52 de D0–D4 (§8, não executado) + 5 de "Residual Execution Gaps" (§15, afirmações de época de planejamento) — declarados aqui, não mascarados.

**Blockers de ambiente herdados (NÃO bloqueiam a feature; bloqueiam D0):** `B0.2`/`B0.3` concluídos **com blockers declarados** (owner de produção/DBA, incident channel, maintenance window, freeze) — ver §7 produção.

---

## 2. Corretude — ✅

| Requisito | Evidência |
|---|---|
| Build limpo | `mvn clean install -Dintegration.test.skip=false -Pintegration` → **BUILD SUCCESS** (log `evidence/p9/logs/h1-suite-B91-20261014.log`) |
| Testes (backend) | **1811** (1050 surefire/112 XML + 761 failsafe/89 XML), **0 falhas / 0 erros / 0 skips** — método XML |
| Testes (frontend) | **918/918** (100 arquivos) · build exit **0** |
| Cobertura mínima | service ≥80% / domain ≥90% — coberta pelos unit de `*ServiceImpl`/converters/validators |
| Flyway | **30/30** clean; ordem `ACL-PROC<ACL-AUDIT<DOC-ROOT<ACL-REV` |
| SchemaAlignment | 5/5 |
| `AclMigrationReversalIT` | 16/16 (main DB intocado) |
| Requisitos funcionais (SPEC §10) | traceability **100% (74/74 IDs, 0 órfãos)** — `evidence/p9/security-review.md` |
| RBAC | matriz L1 (27 casos) + `PermissionCatalog` adminOnly p/ `USER_BLOCK_GLOBAL`/`USER_CREATE_GLOBAL` |
| Multi-tenancy | `TenantIsolationACLIT` / `AntiOracleResponseIT` — anti-oracle 404 uniforme; zero leak |

**Bloqueadores absolutos:** nenhum (build OK · testes OK · nenhum RF sem implementação · zero leak de tenant).

---

## 3. Coerência — ✅

| Item | Evidência |
|---|---|
| ADRs refletidos | ADR-012..ADR-021 no código (B9.2 `security-review.md` §3) |
| Sem vazamento de camada | controllers expõem DTOs; `document/impl` implementa `NodeInheritanceReader` (sem `access-control→document`) |
| Naming/convenções | zero Lombok · zero `@Autowired` de campo · JPQL 100% parametrizado (ADR-021) |
| Frontend DevTools | B7.3 55/55 · B8.3 16/16; console 0 erro de aplicação; `/api/api/`=0; 5xx=0 |

---

## Resultado Final

```
VERIFY STATUS: APPROVED ✅ (3/3 dimensões)
```

**Ressalvas declaradas (não bloqueiam o Archive da feature; bloqueiam/qualificam D0):**
1. **R-1** `.agents/rules/security-standard.md` ausente na árvore ativa (OBR-2 item descartado; roteamento pendente).
2. **F2/F5 harness** — `.agents/schemas/harness-report.schema.json` ausente + backstop CI ausente (risco aceito 2026-10-14; ver `.spec/governance/harness-install-postmortem-2026-10-14.md`).
3. **D0 CONDITIONAL** — 8 condições operacionais ausentes (`evidence/p9/production-readiness.md`).
4. **Árvore de trabalho suja** (~161+ entradas; ciclos `acl-global-row-scope` encerrado + `acl-root-admin-carrier-invariant` em andamento) — commit é ação separada.
5. **Follow-up de código** 🟡-2 (N+1 write-path `AclManageGuard.ancestorChain`) — P2/P3.

**Observações:** `B0.2`/`B0.3` blockers são de **ambiente/operação**, não de engenharia. `TD-ACL-B73-01` (lint não-executável) permanece aberto.
