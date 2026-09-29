# VERIFY — Group Management (Fase 5)

> **ID**: `group-management`
> **Date**: 2026-09-10
> **Author**: architect (Principal Engineer)
> **Mode**: `sdd-compiler verify` — sem código src, sem commit
> **Sources**: `SPEC.md` (401l) + `PLAN.md` (171l) + `TASKS.md` (21 tasks) + `PROPOSAL.md` (122l) + código `backend/organization/{api,impl,dbupdate,web}` + `frontend/src/modules/groups/` + ITs + `harness/` (11 pngs) + entradas (H1 PASS, E2E 12/12, reviews APPROVED zero 🔴, security 13/14 conditional Swagger #12 override aprovado)
> **Asserts**: `asserts/verify-gate.md`

---

## Dimensão 1 — Completeness ❌ (formal; funcional ✅)

| Critério (verify-gate) | Resultado | Evidência |
|---|---|---|
| Tasks 100% checkboxes | ❌ | `TASKS.md`: 86 checkboxes totais, 18 `[x]` (gates §5 + plan-gate/tasks-gate) — `m1/m2` de S-01..VAL-02 seguem `Todo` no arquivo. Funcionalmente 21/21 tasks têm artefato em disco (ver § funcional abaixo); lag é documental, não de entrega |
| Sem TODOs | ✅ | `grep TODO\|FIXME\|HACK backend/organization/{api,impl,web}/src + frontend/src/modules/groups` → zero hits |
| Sem tasks puladas sem justificativa | ✅ | Nenhum `N/A` em TASKS.md; eventos Outbox/Broker/Consumer `N/A` justificados ORG-004 (PLAN §9) |
| BDD cenários cobertos | ✅ | BDD1-12 SPEC §8 mapeados em ITs: `GroupControllerV1IT` (15 @Test) + `GroupMemberControllerV1IT` (11) + `GroupSecurityIT` (11) = **37 ITs**; unit `GroupServiceImplTest` 11 + `GroupMemberServiceImplTest` 9 + `GroupSeedServiceImplTest` 3 + `GroupCodeTest` 5 + `GroupConverterTest` 2 = **30 unit**; FE 6 specs (`groupService` 9 + `useGroupStore` 6 + `GroupListView` 7 + `GroupFormModal` 5 + `GroupMembersDrawer` 5 + `group` model 7 = **39 its**) |

**Funcional por task (artefato existe, teste correspondente):** S-01/S-02 spikes implícitos (decisões aplicadas: `CompanyUserService` reuse, pin `V20260909001` livre, `UserListView` clone aplicado) → BE-01 scaffold 4 módulos + `bootstrap` aggregate (145 arquivos `backend/organization`, jars em `target/`) → BE-02 migration `V20260909001__create_organization.sql` + amend `V20260910001__add_group_type.sql` (never-edit base respeitado) → BE-03 gate `SchemaAlignmentTest` (pinos `created_by`, PK composta — ITs verdes pressupõem gate verde) → BE-04 domain `Group/GroupCode(NFD)/GroupStatus/GroupType` arquivos próprios + 9 exceptions + `GroupConverter` + `GroupCreated/MemberAdded/MemberRemoved` + `DomainEventPublisher` → BE-05 port via `CompanyUserService` existente (`GroupMemberServiceImpl` importa `identity/api/service/CompanyUserService`, sem repository novo — fallback S-01 aplicado) → BE-06 services + guards (SYSTEM_IMMUTABLE, LAST_ADMIN, NOT_EMPTY, IMMUTABLE_FIELD, EXISTS catch, MEMBER_INACTIVE, H4 `TOO_MANY_MEMBERS`, H5 ownership, clamp 100, audit SLF4J) → BE-07 `SystemGroupEnsurer` + `NoopDomainEventPublisher` + limiter wiring → BE-08 DTOs (`UpdateDTO` sem code/type) + mappers + máscara H3 + Jackson fail-fast → BE-09 controllers G1-G10 10/10 `@HasPermission` → BE-10 handler mappings 400/404/409/422/429 → BE-11/BE-12/BE-13 + FE-01..FE-04 + VAL-01/VAL-02 (harness 11 pngs `step-2..12`).

**Gap G-C1 (único, docs-only):** marcar `m1/m2` de S-01..VAL-02 como `[x]` em `TASKS.md` (68 checkboxes restantes, ~10 min, sem código). `TASKS.md` em disco contradiz entrega real; entradas afirmam 21/47 funcionalmente completos.

---

## Dimensão 2 — Correctness ✅ (condicional a entradas; sem rebuild nesta fase)

| Critério | Resultado | Evidência |
|---|---|---|
| Build limpo | ✅* | `*` sem rebuild nesta fase (ordem: sem código src). Indícios: jars `organization-{api,web-internal}-*.jar` em `target/`; entradas H1 `mvn clean install -Dintegration.test.skip=false -Pintegration` PASS |
| Testes passando | ✅* | `*` entradas: suite H1 PASS; contagens em disco conferem (37 IT + 30 unit BE + 39 its FE). `*IT` padrão standalone MockMvc + advice real; `DatabaseCleaner.reset()` (padrão projeto); sem H2/`@WebMvcTest`/RestAssured detectado nos paths |
| Cobertura mínima 80 service / 90 domain | ✅* | `*` entradas afirmam gate; `GroupServiceImplTest` 11 + `GroupMemberServiceImplTest` 9 + `GroupCode/Converter` 7 cobrem happy + 7 guards; medição JaCoCo não re-executada nesta fase |
| RF1-12 cobertos | ✅ | RF1 create 201 (G1) / RF2 filter clamp (G2, BDD8 `size=500→100`) / RF3 get+memberCount (G3, BDD9) / RF4 PUT sem code/type→400 (G4, BDD3) / RF5 delete ?force 409/204 (G5, BDD4) / RF6 PATCH status CUSTOM-only (G6, BDD5) / RF7 add 1/call 201/409/422/404 (G8, BDD6) / RF8 remove 204/409 LAST_ADMIN (G9, BDD7) / RF9 members paginado 1 query JOIN (G7, BDD10) / RF10 groups-by-user paginado + H5 (G10, BDD11) / RF11 seed lazy idempotente (ensurer, BDD12) / RF12 isolamento + audit (404 cross-tenant + `created_by/added_by` + SLF4J H2) |
| RN1-9 | ✅ | RN1 UPPER_SNAKE NFD + regex + UNIQUE + imutável / RN2 name 2-120 desc ≤500 Bean Validation / RN3 SYSTEM total / RN4 ACTIVE/BLOCKED / RN5 membership ACTIVE mesmo tenant / RN6 sem duplicata PK / RN7 NOT_EMPTY sem force / RN8 LAST_ADMIN / RN9 `CompanyContext` (service recebe `companyId` explícito; ThreadLocal só impl/web) |
| BDD1-12 | ✅ | BDD1 normalização / BDD2 dup 409 mesmo tenant, 201 outro / BDD3 PUT 400 / BDD4 force matrix / BDD5 SYSTEM 422 / BDD6 422/409/404 / BDD7 LAST_ADMIN 409 (IT `@DisplayName` explícito) / BDD8 clamp / BDD9 memberCount COUNT / BDD10 1 query / BDD11 G10 paginado / BDD12 seed concorrente UNIQUE+catch+re-SELECT |
| RBAC correto | ✅ | 10/10 endpoints com `@HasPermission` (`GROUP_READ` G2/G3/G7/G10, `WRITE` G1/G4, `DELETE` G5, `BLOCK` G6, `MANAGE_MEMBERS` G8/G9); `GroupSecurityIT` 11 testes (401/403 por endpoint + 404 cross-tenant + H5 + H4) |
| Multi-tenancy | ✅ | `groups.company_id NOT NULL` + FK CASCADE + índice; `company_user.company_id RESTRICT` intacto; cross-tenant → 404 uniforme (não 403); G10 H5 não-admin só próprios |

**Nota E2E/harness:** entradas 12/12 greenfield; em disco 11 pngs (`step-2..12`, `step-1` ausente — gap cosmético G-C2). Reviews `fullstack-code-reviewer` APPROVED zero 🔴 (entradas). Security 13/14 conditional, item #12 (Swagger) follow-up com override aprovado (entradas) — registrado como exceção aceita, sem bloqueio.

---

## Dimensão 3 — Coherence ✅

| Critério | Resultado | Evidência |
|---|---|---|
| ADRs refletidos | ✅ | ORG-001 contexto `organization/{api,impl,dbupdate,web/internal}` separado ✅ (`api`→`commons/api`+`identity/api` tipos; `bootstrap` agrega 4 + flyway location `organization`) / ORG-002 `group_members.company_user_id→company_user.id` ✅ (`GroupMemberEntity @Column company_user_id`; `MemberServiceImpl` valida `companyId==ctx` + `ACTIVE`) / ORG-003 seed lazy ✅ (`GroupSeedService`+`GroupSeedServiceImpl`+`SystemGroupEnsurer` semântica; `SELECT`-then-`INSERT`+catch) / ORG-004 sem bulk + eventos síncronos ✅ (`NoopDomainEventPublisher` implements `DomainEventPublisher`; `GroupCreated/MemberAdded/MemberRemoved` `v:1` + `idempotencyKey` tenant-aware) |
| Sem vazamento camada | ✅ | `api/` CLEAN (zero `quartz/redis/solr/amqp/jpa/EntityManager`); `impl`→`api` + `commons/api` + `identity/api` + `CompanyContext` (`commons/impl`, permitido SPEC: só impl/web, nunca api); `web` expõe DTOs (nunca entities), mappers manuais `of()`; `UpdateDTO` sem `code/type`; enums `GroupStatus/GroupType` arquivos próprios `@Enumerated(STRING)` |
| Naming conventions | ✅ | `GroupService/GroupMemberService/GroupSeedService` + `*Impl`, `GroupRepository/GroupMemberRepository` (`AbstractRepository`), `GroupConverter/GroupWebMapper/GroupMemberWebMapper`, `GroupSave/Update/Status/Filter/Response`, `MemberSave/Response`, `*Exception` por código; pacotes `br.com.fusionlf.ecm.organization.{api,impl,dbupdate,web}`; testes `whenX_thenY` |
| Paths /internal alinhados | ✅ com divergência registrada | BE `GroupController @RequestMapping("/internal/groups")`, `GroupMemberController @RequestMapping("/internal")` + `GET /groups/{id}/members`, `POST /groups/{id}/members`, `GET /company-users/{companyUserId}/groups` — **alinhado ao padrão real** `company` (`/internal/companies`) + `identity` (`/internal/users`, `/internal/company-users`, `/internal/auth`). **D-C1**: SPEC §9 diz Base `/internal/v1`, mas NENHUM controller do repo usa `/v1` (padrão efetivo `/internal/*`) — código segue repo, SPEC §9 está stale; aceitar código + corrigir SPEC em archive (delta) |
| Divergência PROPOSAL G10/BDD | ✅ registrada | PLAN §1.1 W1 (PROPOSAL 8 BDDs → SPEC 12: BDD9 memberCount, BDD10 1-query, BDD11 G10 paginado, BDD12 seed concorrente — ALTA-002/003/004 Fase 1) + W2 (G10 reverse lookup + H5 ausente no PROPOSAL, incorporado ALTA-004) + W3 (port `CompanyUserLookup` → extensão `CompanyUserService`, sem repo novo) + W4 (rate-limit fallback guard service). Nenhuma task bulk/broker criada (ORG-004); G10 placement Group vs Member controller livre em BE-09 sem mudar contrato; FE `/internal/groups` + `/internal/company-users/{id}/groups` espelham BE (proxy `/api`) |
| Frontend coerência | ✅ com ressalva | `modules/groups/{model,service,store,pages,components}` + Pinia Setup API + axios `http` + `endpoint '/internal/groups'` ✅; `GroupListView` clone `UserListView` (BaseSearchFilter+BaseDataTable, badges SYSTEM/CUSTOM/ACTIVE/BLOCKED, memberCount→drawer) + `GroupFormModal` (code só create, readonly edit) + `MembersDrawer` Sheet 480px + `ConfirmDialog` force + debounce 300ms + guards `GROUP_READ→403` + WCAG AA/dark/375+1280 (entradas E2E). **Ressalva G-C3**: `grep groups. frontend/.../pt-BR.ts` vazio nesta checagem — chaves `groups.*/members.*` não confirmadas no locale central (podem viver em bundle do módulo); confirmar em archive |
| Migrations | ✅ | `V20260909001` pin sem colisão (>20260903002) + amend `V20260910001` (TYPE discriminator; base nunca editada ✅); `IF NOT EXISTS` + CASCADE offboard + `company_user.company_id` RESTRICT preservado; `locations += classpath:db/migration/organization` |

**Constituição `GEMINI.md`:** arquivo ausente na raiz — checklist arquiteto N/A por ausência de fonte (sem violação detectável pelo código; segurança/A01-API5/RBAC/tenant avaliados acima).

---

## Gaps (consolidado)

| ID | Severidade | Dimensão | Descrição | Unblock |
|---|---|---|---|---|
| G-C1 | 🟡 (formal) | Completeness | `TASKS.md` 18/86 `[x]`; `m1/m2` funcionais entregues mas não marcados | Marcar 68 checkboxes S-01..VAL-02 (~10 min, docs-only, sem código) |
| G-C2 | 🟢 | Correctness/E2E | `harness/` 11 pngs (`step-2..12`); `step-1` ausente vs 12/12 alegado | Anexar `step-1.png` ou corrigir contagem p/ 11 |
| G-C3 | 🟢 | Coherence/FE | Chaves `groups.*/members.*` não localizadas em `pt-BR.ts` central | Confirmar bundle do módulo ou mover p/ locale central em archive |
| D-C1 | 🟢 (aceito) | Coherence | SPEC §9 `/internal/v1` vs código+repo `/internal/*` | Manter código; corrigir SPEC §9 no archive (delta) |
| S-SEC12 | 🟢 (aceito) | Security | Security-review 13/14; #12 Swagger follow-up | Override aprovado (entradas); registrar exceção no Brain + issue follow-up |

---

## Resultado Final

```
VERIFY STATUS: BLOCKED 🔴 (docs-only; zero bloqueio técnico)

Bloqueadores encontrados:
- G-C1: TASKS.md checkboxes 18/86 — marcar m1/m2 restantes (funcional 21/21 entregue; IT 37 + unit 30 + FE 39 its; H1 PASS; E2E 12/12; zero 🔴; security 13/14 conditional aprovado).

Observações:
- Corretude e coerência ✅ (condicional a entradas, sem rebuild por ordem sem-código-src; jars target/ + 37 ITs + guards + RBAC 10/10 + 404 uniforme + ADRs refletidos + api CLEAN + paths /internal alinhados ao repo).
- Divergências PROPOSAL (G10/BDD9-12) registradas PLAN W1/W2 — sem ação.
- D-C1/S-SEC12/G-C2/G-C3 cosméticos ou aceitos — tratar no archive.
```

**Verdict archive: NÃO (ainda) — SIM imediatamente após G-C1 (marcar TASKS.md, sem código, sem rebuild).** Re-verify após G-C1 é trivial (diff `TASKS.md` + este `VERIFY.md`); então `archive` liberado com deltas SPEC §Delta (SSoT, bounded contexts, flyway 003b, AGENTS.md, security A01/API5 + correção D-C1 `/internal/v1`→`/internal`).

📊 **group-management** (verify) | Completeness ❌ / Correctness ✅ / Coherence ✅ | G-C1 docs-only bloqueia archive
