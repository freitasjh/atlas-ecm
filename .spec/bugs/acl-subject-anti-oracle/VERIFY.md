# VERIFY — acl-subject-anti-oracle (BUG-ACL-01/02/03 + Y-1..Y-5 + OBR-1..4)

**Data:** 2026-10-14 · **Fase:** Verify (P5) · **Origem:** B8.1-fix (2026-09-26) + fechamento OBR (2026-10-14)
**Escopo:** anti-oracle de subject cross-tenant na ACL + 500 em rota interna inexistente.

> **Caveat de evidência (honesto):** a evidência de build/teste abaixo é a **registrada em B8.1-fix (2026-09-26)**.
> Nenhuma re-execução fresca da suíte foi feita neste batch de fechamento. O código do bug **não mudou** desde
> 2026-09-26; recomenda-se um `mvn clean install -Dintegration.test.skip=false -Pintegration` fresco antes do
> `git mv` para `.spec/archive/` se o gate H6 exigir evidência do dia.

## 1. Completude — ✅

| Item | Estado |
|---|---|
| BUG-ACL-01 (`404` USER cross-tenant com literal divergente) | RESOLVIDO (B8.1-fix) |
| BUG-ACL-02 | RESOLVIDO (B8.1-fix) |
| BUG-ACL-03 (negação não auditada) | RESOLVIDO (B8.1-fix) |
| BUG-ACL-04 / BUG-ACL-05 | movidos para `.spec/tech-debts/acl-secure-by-default/TASKS.md` (P3/P2) — declarados |
| Y-1 normalização-por-exceção eliminada | ✅ `PermissionApplicationServiceImpl#firstAbsentSubject`; `findByIdAndCompanyId`/`findByIdAndCompany` |
| Y-2 negação fail-open / mutação fail-closed 503 | ✅ `assertSubjectsSameTenantAudited` |
| Y-3 `EVERYONE_EXPOSE`+`REJECTED` não conta como exposição | ✅ IT + javadoc `rejectedEvents` |
| Y-4 retenção cross-tenant registrada | ✅ ADR-021 mesclada na SPEC §2 |
| Y-5 `unmapped_route` path truncado (120) | ✅ `GlobalExceptionHandler#loggablePath` + `InternalRouteNotFoundIT` |
| MUT-1 reexecutada / atribuição corrigida | ✅ `EVIDENCE.md` §3 |
| TODOs pendentes | zero |

## 2. Corretude — ✅

| Requisito | Evidência |
|---|---|
| Build limpo | `mvn clean install -Dintegration.test.skip=false -Pintegration` → **BUILD SUCCESS** (B8.1-fix) |
| Suíte | `1379 → 1389` (+10, todos novos; nenhum removido, nenhum assert relaxado), 0 falhas / 0 erros / 0 skips |
| Surefire | 845 → **850** (+5 `PermissionApplicationServiceImplTest`) |
| Failsafe | 534 → **539** (+2 `SubjectTenantIT`, +1 `InternalRouteNotFoundIT`, +2 `RejectionAuditUnavailableIT`) |
| Flyway | 24/24 |
| SchemaAlignment | 5/5 |
| `AclMigrationReversalIT` | 16/16 (main DB untouched) |
| Nenhum `@Disabled`/`assumeTrue`/`deleteAll()` | ✅ |
| Anti-oracle por **bytes** | `SubjectTenantIT.whenForeignAndUnknownSubject_thenBodiesAreByteIdentical` |

## 3. Coerência — ✅

| ADR / regra | Reflexo no código |
|---|---|
| ADR-018 (anti-oracle HTTP) | literal único `Resource not found`; normalização-por-exceção eliminada |
| ADR-021 (retenção cross-tenant) | `subject_user_id` pseudonimizado; consumo exige `outcome='SUCCESS'` |
| ADR-015 (isolamento de plataforma) | rotas ACL `@TenantScoped`; interceptor responde antes do serviço |
| A09 (negação auditada) | negação fail-open (log `acl_audit_rejection_unavailable` + 404); mutação fail-closed 503 |
| Sem vazamento de camada | `findByIdAndCompanyId`/`findByIdAndCompany` em `identity/api` (contrato), sem `CompanyContext`, sem `try/catch` |

## 4. OBR de closure (checklist do Archive) — ITENS 1..4

- [x] **OBR-1** — ADR-021 mesclado na SPEC §2 (conteúdo de `.spec/bugs/acl-subject-anti-oracle/ADR-021-retencao-identificador-cross-tenant.md`: retenção/pseudonimização, base legal, 7 anos, proibição de consumidores sem `outcome='SUCCESS'`).
- [x] **OBR-2** — demais linhas do Delta Specs: `SPEC.md` §2 ADR-018 (anti-oracle + envelope 503) ✅; `.agents/rules/backend-coding-standards.md` (findByIdAndCompanyId/findByIdAndCompany = `Optional`, sem contexto/try-catch) ✅; `.doc/arquitetura-backend.md` (delta auditoria ACL) ✅; `.agents/rules/security-standard.md` — **DESCARTAVEL**: o arquivo foi **removido** da árvore de regras ativa (`.agents/rules/security-standard.md` deletado; cópia em `.agents/bkp/rules/`). Conteúdo A09 (negação nunca 503 por indisponibilidade da auditoria) absorvido na SPEC ADR-018; a parte `unmapped_route` (path truncado 120) vive no `GlobalExceptionHandler` + `InternalRouteNotFoundIT`. **PENDENTE DE ROTEAMENTO** (onde a regra A09 deve morar agora).
- [x] **OBR-3** — `TD-ACL-CAUSE-CHANNEL`, `TD-ACL-REJECTED-EVENTS-HOIST`, `TD-ACL-EXISTS-PROJECTION` registrados em `.spec/tech-debts/access-control/TASKS.md` (linhas 37/48/49) e referenciados nesta VERIFY.
- [x] **OBR-4** — envelope `503 "ACL audit transaction failed"` declarado como **contrato** na SPEC §2 / ADR-018, com proibição explícita de "corrigi-lo" para o `404` anti-oracle.

## Veredito

**✅ APROVADO** — 3/3 dimensões. **OBR-1..4 completos** (1 item de OBR-2 descartado com justificativa e roteamento pendente).
O move `.spec/bugs/acl-subject-anti-oracle/` → `.spec/archive/` está **desbloqueado** pelo OBR.
