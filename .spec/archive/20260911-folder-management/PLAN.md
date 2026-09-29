# PLAN — Folder Management Fase 1

> ID `folder-management` | Source SPEC 2026-09-10 + PROPOSAL + ADR-007 | Sem `src`, sem commit
> Stack Java 21 + Spring Boot 4.1.1 + PG Flyway / Vue 3 shadcn-vue Pinia i18n
> Exclusões vinculantes: sem publisher/autor/expira, sem closure, sem N-N, sem ACL granular

## 0. Gates
- proposal-gate 11/11 + spec-gate 10/10 (pré-condição, já pass)
- plan-gate 10/10 + tasks-gate 12/12 antes Fase 2
- SchemaAlignmentTest verde antes/depois migration (TD-01)
- verify-gate 3 dimensões antes archive
- `api/` zero import infra (`quartz/redis/solr/amqp/jpa`); review barra drift coluna

## 1. Fases (7) + Tasks (17) — resumo
| Fase | Tasks | Micros | Gate saída |
|------|-------|--------|------------|
| F0 Foundations & migration 2-step | T0,T1 | FM-BE-01..04 | SchemaAlignment + `api/` puro |
| F1 CRUD core (create/rename/get/filter) | T2,T3,T4 | FM-BE-05..10 | unit service + mapper real |
| F2 Move anti-ciclo + tree/breadcrumb/children | T5,T6,T7 | FM-BE-11..16 | IT ciclo/noop/depth |
| F3 Delete guard + documents.parent_folder + DocForm backend | T8,T9 | FM-BE-17..20 | IT 409/422 + NOT NULL 2-step |
| F4 RBAC + tenant/error matrix | T10,T11 | FM-VAL-01..04 | IT 403×10 + 404 uniforme + clamp |
| F5 Frontend §10 espelho | T12,T13,T14,T15 | FM-FE-01..08 | console/network zero + i18n |
| F6 Verify + harness + deltas | T16 | FM-VAL-05..06 | verify-gate + deltas aplicados |

## 2. T0 + cadeia crítica
- **T0 FM-BE-01** (migration `V20260910NNN__folders` + partial UNIQUE root + backfill ensureRoot) **bloqueia T1+** (sem tabela nada compila/testa).
- Cadeia crítica: T0 → T5 (move, path/depth recompute) → T8 (delete guard) → T9 (doc parent NOT NULL + root-nunca-dona) → T10/T11 (RBAC/tenant) → T16 (verify). Atraso em qualquer nó atrasa done.
- Paralelizável após T0: T2/T3/T4 (CRUD) com T5 esqueleto; F5 frontend m Massage após F1 contratos DTO congelados.

## 3. Decisões que PLAN congela
- FLD-001..007 sem reabrir; root física `code ROOT parent NULL depth 0 path /<rootId>/`; path/depth server-computed.
- DDL §5 SPEC + **partial UNIQUE root**: `CREATE UNIQUE INDEX uq_folders_root ON folders(company_id) WHERE code='ROOT'` (Postgres NULL-semântica exige; app guard duplo).
- **RN08 contagem corrigida**: SPEC §8 lista RN-01..RN-08 = 8 regras (tenant isolation + clamp 100 é RN-08 única; errata anterior contava 9 por duplicar clamp como RN-09 — corrigido aqui, sem RN-09).
- **DocForm mover validação**: edição doc permite trocar `parentFolderId` (PUT valida mesma regra create: NOT NULL + não-root + mesmo tenant; 422 `PARENT_FOLDER_REQUIRED`/`ROOT_CANNOT_CONTAIN_DOCUMENTS`).
- Tenant: escrita com company SUSPENDED → 422 `TENANT_SUSPENDED`, leitura ok. Cross-tenant → 404. `size>100→100`.
- Eventos noop/log V1 `afterCommit`, nunca bloqueiam escrita.

## 4. 6 BDDs borda product (vinculantes, viram IT/FE)
| ID | Caso | Esperado |
|----|------|----------|
| BDD-E01 | rename root | 422 `ROOT_IMMUTABLE` |
| BDD-E02 | move root | 422 `ROOT_IMMUTABLE` |
| BDD-E03 | delete root (mesmo `?force=true`) | 422 `ROOT_IMMUTABLE` |
| BDD-E04 | move p/ mesmo parent | 200 noop idempotente (path/depth inalterados + evento opcional) |
| BDD-E05 | create/move gerando depth 21 | 422 `DEPTH_EXCEEDED` |
| BDD-E06 | create/rename/move/delete com `TENANT_SUSPENDED` | 422 `TENANT_SUSPENDED` (leituras F2/F3/F4/F8/F9/F10 seguem 200) |

## 5. Riscos residuais
Ciclo (guard path LIKE + lock) · drift concorrente (FOR UPDATE 1 txn) · backfill lock (batch por company) · force apaga docs (nunca cascade docs) · creep colunas (review barra).

## 6. Done
BDD-01..12 + E01..E06 verdes · 10 endpoints happy + 400/403/404/409/422 · unit ≥80/90 · SchemaAlignment · frontend §10 · deltas §12 SPEC · processos :8080/:5173 free.
