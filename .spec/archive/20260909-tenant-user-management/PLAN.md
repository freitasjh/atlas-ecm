# Implementation Plan: tenant-user-management

## 1. Context & SPEC Traceability
- **Target**: `.spec/backend/tenant-user-management/SPEC.md` (256l, ADRs 000-005, score 9.4/10, security Fase 1 pass)
- **Goal**: CRUD leve tenant-scoped + enforcement `must_change_password` server-side + UI gestão.
- **Base existente**: `CompanyUserServiceImpl.createDirect` + `grantPlatformRole` (guard PLATFORM via `findByCode`), `JwtProvider` RS256 sem `mcp`, sem interceptor, sem change-password, sem flag.
- **SPEC Validation**: Strictly Validated. Gaps §12 viram T0 spike (não bloqueiam PLAN, bloqueiam T1+).
- **Assumptions**: (a) NNN migration = próximo livre após `V20260906001` no dia do batch; (b) catálogo atribuível = roles `type=TENANT`, `PLATFORM_*` nunca via CRUD (reusa guard existente); (c) Retry-After só se spike confirmar header (senão corpo `{retryAfter}`); (d) sem eventos async → §9 N/A justificado.

## 2. Technical Strategy
### 2.1 Backend
- Monólito modular, DDD: `identity/api` puro → `identity/impl` (JPA+JWT+interceptor) → `identity/web/internal` (DTO+mapper) → `identity/dbupdate` (Flyway). Constructor injection, sem Lombok, `@HasPermission`, `@Valid`, JPQL parametrizada.
### 2.2 Frontend
- Vue 3.5 + shadcn-vue + Pinia setup + axios `http` + zod/vee-validate + vue-i18n. Clone `CompanyListView`. `me.mustChangePassword` bootstrapa modal (sem decode JWT no client).
### 2.3 Infra
- PG16 + Flyway (`ddl-auto=none`), Testcontainers p/ IT, `DatabaseCleaner.reset()`. Sem infra nova (reusa JWT/CompanyContext/RateLimiter).

## 3. Constraint Mapping
| SPEC | Constraint | Enforcement | Failure | Strategy |
|------|-----------|-------------|---------|----------|
| ADR-001 | mcp por vínculo | col `company_user.must_change_password` + domínio+converter | vazamento cross-tenant | migration + backfill FALSE + índice parcial |
| ADR-002 | claim hint, verdade banco | `JwtProvider` emite `mcp`, login relê flag | claim forjado | RS256 + `iss/aud/exp/alg` + re-emissão pós-troca |
| ADR-003 | enforcement server-side | `MustChangePasswordInterceptor` 403+code + allowlist | burla via API direta | filtro pós-auth, IT por item allowlist |
| ADR-004 | vínculo implícito | `CompanyContext` resolve tenant; body com `companyId`→400 | IDOR/spoof | controller valida + service revalida |
| ADR-005 | senha padrão + troca | BCrypt `Atlas@123`, PUT nunca senha, score≥3 server | janela senha conhecida | interceptor bloqueia tudo até troca |
| §6 | invariantes PBT | unicidade `(company_id,user_id)`, mcp⟹ACTIVE, REMOVED terminal | duplicata / reativação | constraints + checks service + IT |

## 4. Modules
| Module | Resp | Boundary |
|--------|------|----------|
| `identity/api` | `CompanyUser.mustChangePassword`, `CompanyUserService` ext, `TokenClaims.mcp`, exceptions | zero JPA/Spring-web/Quartz/Redis/Solr/AMQP |
| `identity/impl` | Entity+converter, JWT, interceptor, services, score senha | só impl toca infra |
| `identity/dbupdate` | `V{YYYYMMDD}NNN__add_must_change_password.sql` | nunca edita aplicada |
| `identity/web/internal` | CRUD controller, `ChangePasswordDTO`, `MeResponseDTO`, mappers, 403 envelope `{code,message}` | sem regra negócio |
| `frontend users` | ListView/FormModal/McpModal/store/service/i18n | sem decode JWT |

## 5. Risks
- 🔥 Cross-tenant leak → IT cross 403 por endpoint + service revalida tenant.
- 🔥 Auto-escalada `PLATFORM_ADMIN` via `roleIds` → T0 cataloga, T3 reusa guard `findByCode` + teste dedicado.
- 🟠 Enumeração e-mail via 409 → 409 exige `USER_WRITE`, sem hash/expiry em DTO.
- 🟠 Filter N+1 / in-memory (débito B4-d) → JPQL fetch join paginado no banco, `size≤100`.
- 🟡 Brute change-password → rate 429 herdado + Retry-After (T0 decide formato).

## 6. Phases & Dependencies
- **T0 Spike (bloqueador T1+)**: S-01 RF integral | S-02 catálogo roles | S-03 Retry-After | S-04 NNN+SaveDTO real. Dep: nada. Saída: adendo SPEC.
- **T1 Domain+Data**: BE-01 migration+SchemaAlignment | BE-02 domínio+converter/mapper. Dep: T0.
- **T2 Auth enforcement**: BE-03 JWT mcp | BE-04 interceptor | BE-05 change-password | BE-06 me. Dep: BE-01/02.
- **T3 CRUD+tests**: BE-07 POST direto | BE-08 filter/detalhe/PUT | BE-09 block/unblock/remove | BE-10 unit 80/90 | BE-11 IT endpoints. Dep: T2.
- **T4 Frontend**: FE-01 lista | FE-02 form modal | FE-03 modal global mcp | FE-04 i18n/a11y. Dep: BE-11 (contrato congelado).
- **T5 Verify/archive**: VAL-01 suite | VAL-02 harness 15 passos. Dep: tudo.

## 7. Critical Path (MVP sem UI)
S-01 → S-02 → S-04 → BE-01 → BE-02 → BE-03 → BE-04 → BE-05 → BE-07 → BE-11 → VAL-01

## 8. Atomic Tasks & Graph
Infra→Domain→Data→App→Interface→Integration. 21 tasks: S-01..S-04, BE-01..BE-11, FE-01..FE-04, VAL-01..VAL-02. Grafo em TASKS.md (sem ciclos, sem órfãos).

## 9. Events
N/A justificado — feature síncrona, sem outbox/broker. Nenhum evento SPEC §1-14. (Se audit futuro, vira epic separada.)

## 10. Readiness
- [x] deps sem ciclo, T0 bloqueador explícito; [x] eventos N/A justificado; [x] IT isolamento + failure-mode explícitos; [x] infra-first (migration antes domínio); [x] critical path só core.
