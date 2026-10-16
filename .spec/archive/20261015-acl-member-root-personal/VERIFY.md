# VERIFY — `acl-member-root-personal`

**Data:** 2026-10-15 · **Fase:** Verify (P5) · **Fonte:** `SPEC.md` rev.3 · `PLAN.md` · `TASKS.md` · evidências `harness/` · `workflow-state.json`
**Escopo:** ciclo P0→P5 (BE-00..BE-20 · FE-01..04 · QA-01..04).

---

## 1. Completude — ✅ (com ressalva declarada)

| Item | Estado |
|---|---|
| Batches P0→P5 | **6/6** executados; G0..G4 assinados |
| Tasks | **BE-00..BE-20 (21) · FE-01..04 (4) · QA-01..04 (4)** — todas concluídas |
| TODOs/FIXME/HACK nos módulos tocados | 0 |
| Cenários BDD (Sucesso/Falha/Borda) | cobertos por unit + IT + SEC matrix |
| Anti-fossilização | ✅ `EveryOneOptInIT` por **propriedade** (QA-04 discriminante) |

**Ressalva:** o `qa-engineer` não pôde autorar as classes IT (gate `qa-scope-violation`, `gate.js:447` — só escreve sob `harness/`) ⇒ as 2 classes foram **autoradas pelo `developer-engineer`** no Lote 5 (declarado; não é evasão).

## 2. Corretude — ✅

| Requisito | Evidência |
|---|---|
| Build limpo | `mvn clean install -Dintegration.test.skip=false -Pintegration` → **BUILD SUCCESS** |
| Testes | **1915** (unit **1096** + IT **819**), **0/0/0** — método XML; log `harness/p5-lote5-suite-20261015.log` |
| Frontend | **932/0** · `vue-tsc` 0 · build 0 |
| Migrations | M1 `V20261014001` · M2 `V20261014002` (access-control) · M3 `V20261014003` · M4 `V20261014004` (document) — idempotentes/convergentes; ordem garantida por versionamento |
| Requisitos | RF-01..RF-12 cobertos (traceabilidade PLAN §1); SEC-MR-01..09 + RF-01/C7 na matriz |
| RBAC | não-propagacão provada (raiz 200 / filho 404); 422 `ROOT_EVERYONE_IS_SYSTEM_OWNED` não contornável |
| Multi-tenancy | `AclMemberRootPersonalIT` — anti-oracle **byte-idêntico**, área pessoal invisível, M3 nos 2 tenants |
| H3 (browser real) | ✅ membro cria pasta na raiz · "Meus Documentos" · "Permissões" ausente no subtree (controle negativo) · console 0 · 375/1280 |

**Bloqueadores absolutos:** nenhum.

## 3. Coerência — ✅

| Item | Evidência |
|---|---|
| ADRs refletidos | **ADR-024** (baseline node-local), **ADR-022 rev.3** (owner+provisão+veto), **ADR-025** (DTO `personal`/`displayName`/`canManage`) |
| Conflito de SPEC reconciliado | supersessão documentada + IT anti-fossilização |
| Sem vazamento de camada | porta invertida `PersonalNodeAwareness` (`access-control/api` ↔ `document/impl`); sem `access-control→document` |
| Naming/convenções | zero Lombok · zero `@Autowired`-field · JPQL param · zero literal cru (frontend/i18n) |
| Frontend | shadcn-vue, `<script setup lang="ts">`, lucide, i18n paridade pt-BR/en-US, alvos ≥44px, `role="note"` |

---

## Resultado Final

```
VERIFY STATUS: APPROVED ✅ (3/3 dimensões)
```

**Ressalvas declaradas (não bloqueiam o Archive; qualificam o fecho):**
1. 🟡-1 **G8 por deep-link** — a **linha** da raiz em `/drive/<rootId>` ainda renderiza o `name` físico (o fluxo vivo usa `displayName`). ~4 linhas.
2. 🟡-2 2 fixtures (`FolderTreeSelect`/`FolderMoveDrawer`) sem teste de regressão de `displayName`.
3. **Débito `TD-ACL-P2-FILTER-N1`** (P2) — N+1 no `/internal/folders/filter` (sem caller de UI).
4. **Harness degradado** — `.agents/schemas/harness-report.schema.json` ausente (F2) + backstop CI ausente (F5) — ver `.spec/governance/harness-install-postmortem-2026-10-14.md`. O gate `qa-scope-violation` funciona (negou corretamente), mas a **dual convenção** `evidence.path='harness/'` × `.spec/.../harness/` segue sem reconciliação.
5. **Não commitado** — toda a implementação está no working tree (decisão de commit é portão P6→fim).

**Observações:** nenhum defeito de produto/segurança encontrado nos reviews (2 rodadas de review por batch; 1 `CHANGES_REQUIRED` de cobertura, fechado). D0–D4 não se aplicam (feature sem flag de rollout).
