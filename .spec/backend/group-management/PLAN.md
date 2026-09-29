# Implementation Plan: Group Management

## 1. Context & SPEC Traceability
- **Target Specification**: `.spec/backend/group-management/SPEC.md` (401l, 96%)
- **Source Proposal**: `.spec/backend/group-management/PROPOSAL.md` (122l)
- **Goal**: Compilar SPEC em plano executável TDD-first, sem código src nesta fase. Bounded context novo `organization/{api,impl,dbupdate,web/internal}` + frontend `src/modules/groups/`.

### 1.1 SPEC Validation Report
- **Status**: Validated with Warnings (2 divergências PROPOSAL→SPEC registradas, ambas intencionais)
- **Identified Gaps/Warnings**:
  - W1 — PROPOSAL lista 8 BDDs, SPEC traz 12 (BDD9 memberCount, BDD10 G7 1-query, BDD11 G10 paginado, BDD12 seed concorrente — adições ALTA-002/003/004, aprovadas Fase 1).
  - W2 — G10 `GET /company-users/{id}/groups` (reverse lookup paginado + H5 ownership não-admin=só próprios) não detalhado no PROPOSAL; incorporado via ALTA-004, sem conflito.
  - W3 — `CompanyUserLookup` port: SPEC §9 diz "impl no PLAN (identity/impl ou via CompanyUserService existente)" — decisão abaixo: estender `CompanyUserService` existente em `identity/impl`, sem novo repository (ver BE-05).
  - W4 — Rate limiter: SPEC H1 manda herdar `RateLimiterPort` InMemory de identity; se identity não expuser port reutilizável, fallback = guard simples no service (decisão em S-01).
- **Assumptions Made**:
  - A1: `CompanyContext` (ThreadLocal + Filter) existe em `commons/impl` reutilizável (padrão company). S-01 confirma; se ausente, BE-01 cria em `commons/impl`.
  - A2: `GlobalExceptionHandler` vive em `security/impl` (SPEC §9) — S-01 confirma path real; BE-10 só adiciona mappings.
  - A3: `UserListView` existe no frontend como base de clone (FE-01 confirma; se ausente, usar `company` list como base).
  - A4: Eventos V1 síncronos via `DomainEventPublisher` noop/log — sem outbox/broker/consumer (ORG-004 justifica N/A na §9).

## 2. Technical Strategy
### 2.1 Backend Strategy
- **Framework**: Java 21 + Spring Boot 4.1.1, `AbstractRepository` + Spring Data JPA, Bean Validation, `@HasPermission` (security), MockMvc standalone `*IT`.
- **Architectural Pattern**: Monólito modular DDD. `api/` puro (zero infra: sem Quartz/Redis/Solr/AMQP/JPA); `impl/` JPA + services; `dbupdate/` Flyway; `web/internal` controllers + DTOs + mappers.

### 2.2 Frontend Strategy
- **Framework**: Vue 3.5 + TS + shadcn-vue + Tailwind; `<script setup>`, PascalCase.
- **State Management**: Pinia `useGroupStore` (Setup API) + `GroupService` axios `/api/internal/v1/groups`; Vue Query opcional.

### 2.3 Infrastructure Strategy
- **Deployment Model**: Monólito, Flyway no boot (`locations` += `classpath:db/migration/organization`), `ddl-auto=none`.
- **CI/CD**: `mvn clean install -Dintegration.test.skip=false -Pintegration` + `fullstack-code-reviewer` zero 🔴 + `SchemaAlignmentTest` gate antes de IT/boot.

## 3. Architecture Realization & Constraint Mapping
| SPEC Reference | Constraint | Enforcement Point | Failure Mode | Implementation Strategy |
|---|---|---|---|---|
| ORG-001 / RN9 | Multi-tenancy row-level | `impl` service + `web` filter | Cross-tenant leak | `CompanyContext` ThreadLocal+Filter (`commons/impl`); todo query filtra `company_id`; `api/` recebe `companyId` explícito |
| ORG-002 / RN5 | Membro = membership ativa mesmo tenant | `MemberServiceImpl.add` | Usuário outro tenant vira membro | `CompanyUserLookup.findActiveInCompany` + `companyId==ctx` + `ACTIVE`, senão 404 / 422 `MEMBER_INACTIVE` |
| ORG-003 / RF11 | Seed SYSTEM lazy idempotente | `SystemGroupEnsurer.ensure` no início create/filter/add | Tenant sem Administradores / duplicata em race | `SELECT`-then-`INSERT` + catch UNIQUE → re-`SELECT` |
| §4 H5 / G10 | Ownership não-admin | `GroupServiceImpl.groupsByUser` | Não-admin lista grupos alheios | Sem `GROUP_MANAGE_MEMBERS` → forçar filtro `member=me` (userId do contexto) |
| §4 H4 | Force-guard anti-apagão | `GroupServiceImpl.delete` | Delete acidental >500 membros | `force && count>500` → 422 `TOO_MANY_MEMBERS` + WARN audit |
| §4 H6 / RN1 | Code UPPER_SNAKE + NFD | `GroupCode` VO + service | `FINÂNCEIRO` vira byte lixo / duplicata visual | `Normalizer NFD` + strip `\p{M}` + `toUpperCase` + `[^A-Z0-9]+→_` + regex `^[A-Z0-9_]{2,60}$` |
| §4 H3 | PII mascarada na lista | `GroupMemberMapper` | Email vazado em lista | G7 mascara `j***@***`; email completo só detalhe `GROUP_READ` |
| §4 H1 | Rate-limit escrita 10/min IP+user | `web` filter/interceptor herdado identity | Brute-force create/add | `RateLimiterPort` InMemory herdado → 429 + `Retry-After` |
| Invariantes §7 | SYSTEM imutável / LAST_ADMIN / NOT_EMPTY / IMMUTABLE_FIELD | services | Estado inválido persiste | Guards fail-fast antes de persistir; `UNIQUE`/`PK` como guarda DB + catch → 409 |
| D1 / RF2 | Paginação cap 100 clamp | controllers/services | 400 em `size=500` | `size>100→100`, `page≥0`; nunca 400 por tamanho |
| ALTA-001 | Jackson fail-fast PUT | `web` ObjectMapper + handler | Silent-ignore `code/type` | `FAIL_ON_UNKNOWN_PROPERTIES=true` + `HttpMessageNotReadable→400 IMMUTABLE_FIELD`; service dupla-checagem |

## 4. Module & Code Structure
| Module Name | Responsibilities | Boundaries & Communication |
|---|---|---|
| `organization/api` | `domain/Group`, `vo/GroupCode`, `service/GroupService+MemberService`, `port/CompanyUserLookup` (interface), `events/*`, `exceptions/*`, `converter/GroupConverter` | Depende só `commons/api` + `identity/api` (tipos). Zero infra/JPA/web |
| `organization/impl` | `entity/GroupEntity+GroupMemberEntity(@IdClass, sem BaseEntity)`, `repository/*`, `service/*Impl`, `context/SystemGroupEnsurer`, `events/NoopDomainEventPublisher` | Consome `CompanyContext` (`commons/impl`), `CompanyUserService` (identity/impl). Nunca expõe entity p/ web |
| `organization/dbupdate` | `V20260909001__create_organization.sql` (pin, sem colisão >20260903002) | `classpath:db/migration/organization` |
| `organization/web` | `internal/v1`: `GroupControllerV1` (G1-G6,G10?) + `GroupMemberControllerV1` (G7-G9), `dto/*`, `mapper/*` | `@HasPermission` + `@Valid` só; sem lógica tenant |
| `identity/api` (port) | `CompanyUserLookup` interface nova (`findActiveInCompany`, `resolveUsers`) | Implementada em `identity/impl` via `CompanyUserService` existente |
| `bootstrap` | Agrega `organization-{api,impl,dbupdate,web}` + flyway location | Sem lógica domínio |
| `frontend src/modules/groups/` | `model/`, `service/`, `store/`, `pages/GroupListView`, `components/{GroupFormModal,GroupMembersDrawer,ConfirmDialog}` + `ui/{Badge,Sheet,ConfirmDialog}` | Axios `/api/internal/v1/groups`; i18n `groups.*`/`members.*` |

## 5. Risks & Complexity Analysis
- **🔥 CRITICAL RISK: Multi-Tenant Data Leakage** (member add cross-tenant, G10 sem filtro)
  - **Mitigation**: IT isolamento por endpoint + 404 uniforme; H5 ownership testado como não-admin.
- **🟠 HIGH: LAST_ADMIN lockout** — guard 409 + IT dedicado + ConfirmDialog explícito.
- **🟠 HIGH: N+1 memberCount/members** — `COUNT GROUP BY` / JOIN `company_user+app_user` 1 query; IT assert query count; cap 100.
- **🟡 MEDIUM: code race duplo POST** — `UNIQUE(company_id,code)` + catch → 409; BDD12 teste concorrente.
- **🟡 MEDIUM: scope creep bulk/hierarchy/ACL** — rejeitar tasks fora de §8 In Scope; bulk = RF futuro.

## 6. Implementation Phases & Dependencies
### Phase S: Spikes (bloqueiam tudo — T0)
- **Dependencies**: None. **Scope**: S-01 catálogo roles `GROUP_*` + `RateLimiterPort` + `GlobalExceptionHandler` + `CompanyContext` reuse; S-02 reactor/pom padrão company/identity + `UserListView` base clone + NNN migration livre.
### Phase BE-01: Scaffold (T0 após spikes)
- **Dependencies**: S-01, S-02. **Scope**: 4 módulos, poms, `bootstrap` + flyway location, packages `br.com.fusionlf.ecm.organization.*`.
### Phase BE-02: Data (migration + gate)
- **Dependencies**: BE-01. **Scope**: `V20260909001` + `SchemaAlignmentTest` verde (pinos `created_by`, PK composta, enums STRING).
### Phase BE-03: Domain + Services + Guards
- **Dependencies**: BE-02. **Scope**: `api` domain/VO/enums/exceptions/converter/events + port `CompanyUserLookup`; `impl` entities/repositories/services/ensurer/publisher noop; guards SYSTEM/LAST_ADMIN/NOT_EMPTY/IMMUTABLE/force>500/H5.
### Phase BE-04: Interface (controllers + DTOs + mappers + handler)
- **Dependencies**: BE-03. **Scope**: 10 endpoints G1-G10, `UpdateDTO` sem code/type + Jackson fail-fast, `@HasPermission` RBAC matrix, H1 wiring, handler mappings 400/404/409/422/429.
### Phase BE-05: Unit tests
- **Dependencies**: BE-04 (testa BE-03/BE-04). **Scope**: `GroupServiceImplTest`, `GroupCodeTest`, converters; coverage 80 service / 90 domain; mocks, sem Spring/DB.
### Phase BE-06: Integration tests (RBAC/IDOR)
- **Dependencies**: BE-04. **Scope**: `*IT` MockMvc standalone 10 endpoints × (2xx + 400/404/409/422 + 401/403 + cross-tenant 404 + H5 + H4 + BDD12 + clamp).
### Phase FE: Frontend (após BE-04 contrato congelado)
- **Dependencies**: BE-04. **Scope**: FE-01 service/store/model; FE-02 ListView clone; FE-03 modal+drawer+dialog+ui; FE-04 i18n+router+nav+a11y; (testes vitest em FE-04/FE-05).
### Phase VAL: Validation
- **Dependencies**: tudo. **Scope**: VAL-01 suite completa + review zero 🔴; VAL-02 E2E 12 passos harness greenfield.

## 7. Critical Execution Path
*MVP: criar grupo + seed SYSTEM + add/remove membro com guards, sem UI.*
- `S-01` → `S-02` → `BE-01` → `BE-02` → `BE-03` → `BE-04` → `BE-06` → `BE-05` → `BE-03` → `BE-06` → `BE-11` → `BE-12` → `BE-13` → `VAL-01`
- (IDs legíveis: spikes → scaffold → migration → SchemaAlignment → domain → port → services → ensurer → DTOs → controllers → handler → unit → IT → VAL)

## 8. Atomic Task Breakdown & Execution Graph
### Spikes (Phase S)
- **[S-01]** [ ] Spike catálogo roles `GROUP_*` + `RateLimiterPort` + `GlobalExceptionHandler` + `CompanyContext` reuse
  - **Depends on**: None — **Layer**: Infrastructure — **Artifact**: `SPIKE-REPORT.md` — **Enforcement**: W3/W4/A1/A2 resolvidos — **Constraint Ref**: §4 H1/H2, ALTA-005 — **Framework Detail**: grep `identity/impl`, `security/impl`, `commons/impl`
- **[S-02]** [ ] Spike reactor/pom padrão + NNN migration livre + `UserListView` base clone
  - **Depends on**: None — **Layer**: Infrastructure — **Artifact**: `SPIKE-REPORT.md` — **Enforcement**: pin V20260909001 livre; base FE confirmada (A3) — **Constraint Ref**: §5 DDL, §10 — **Framework Detail**: `company/pom.xml`, `frontend/src`
### Backend Tasks (Phase BE-01 — Scaffold)
- **[BE-01]** [ ] Scaffold `organization/{api,impl,dbupdate,web}` + poms + bootstrap + flyway location
  - **Depends on**: S-01, S-02 — **Layer**: Infrastructure — **Artifact**: 4 módulos + `bootstrap` aggregate — **Enforcement**: `api` sem infra deps — **Constraint Ref**: ORG-001 — **Framework Detail**: Maven reactor, `dependencies` BOM
### Backend Tasks (Phase BE-02 — Data)
- **[BE-02]** [ ] Migration `V20260909001__create_organization.sql` (groups + group_members + UNIQUE + CHECKs + índices + CASCADE)
  - **Depends on**: BE-01 — **Layer**: Data — **Artifact**: migration SQL — **Enforcement**: offboard CASCADE; `company_user.company_id` RESTRICT intacto — **Constraint Ref**: §5 DDL — **Framework Detail**: Flyway, `TIMESTAMPTZ`, `gen_random_uuid()`
- **[BE-03]** [ ] `SchemaAlignmentTest` gate verde (coluna×migration, PK composta, enums STRING, pinos `created_by`)
  - **Depends on**: BE-02 — **Layer**: Integration — **Artifact**: gate test — **Enforcement**: bloqueia IT/boot se divergir — **Constraint Ref**: db-migration-flyway TD-01 — **Framework Detail**: Surefire, `bootstrap/src/test`
### Backend Tasks (Phase BE-03 — Domain + Services)
- **[BE-04]** [ ] Domain `api/`: Group, GroupCode (NFD), GroupStatus/GroupType (arquivos próprios), exceptions 7+1, GroupConverter, events + `DomainEventPublisher`
  - **Depends on**: BE-03 — **Layer**: Domain — **Artifact**: `organization/api` — **Enforcement**: `api/` zero import infra/JPA — **Constraint Ref**: RN1-RN4, §6, §7 — **Framework Detail**: Java records + validation, `of()` factories
- **[BE-05]** [ ] Port `CompanyUserLookup` (`identity/api`) + impl via `CompanyUserService` existente (1 query JOIN, sem N+1)
  - **Depends on**: BE-04 — **Layer**: Application — **Artifact**: port + adapter — **Enforcement**: `findActiveInCompany` + `resolveUsers` batch; `open-in-view=false` — **Constraint Ref**: ALTA-003, ORG-002 — **Framework Detail**: `@EntityGraph` + `distinct` em paginação
- **[BE-06]** [ ] `GroupServiceImpl` + `MemberServiceImpl`: CRUD + guards (SYSTEM_IMMUTABLE, IMMUTABLE_FIELD, GROUP_CODE_EXISTS catch, GROUP_NOT_EMPTY, LAST_ADMIN, MEMBER_INACTIVE, TOO_MANY_MEMBERS H4, H5 ownership, cap 100 clamp, audit SLF4J H2)
  - **Depends on**: BE-05 — **Layer**: Application — **Artifact**: `*ServiceImpl` — **Enforcement**: fail-fast antes de persistir; cross-tenant 404 — **Constraint Ref**: RF1-RF12, RN1-RN9, §4 H2-H6 — **Framework Detail**: `@Transactional` REQUIRED escrita / SUPPORTS leitura
- **[BE-07]** [ ] `SystemGroupEnsurer` lazy + `NoopDomainEventPublisher` + H1 rate-limit wiring
  - **Depends on**: BE-06 — **Layer**: Infrastructure — **Artifact**: ensurer + publisher — **Enforcement**: ensure no início create/filter/add; UNIQUE+catch idempotente — **Constraint Ref**: ORG-003, ORG-004, §4 H1 — **Framework Detail**: `DataIntegrityViolationException` catch → re-SELECT
### Backend Tasks (Phase BE-04 — Interface)
- **[BE-08]** [ ] DTOs (`Save/Update sem code-type/Status/MemberSave/Response+memberCount`) + mappers + Jackson `FAIL_ON_UNKNOWN_PROPERTIES`
  - **Depends on**: BE-07 — **Layer**: Interface — **Artifact**: `web/.../dto`, `mapper` — **Enforcement**: PUT com code/type → 400, nunca silent-ignore; email mascarado G7 (H3) — **Constraint Ref**: ALTA-001, §9 DTOs — **Framework Detail**: Bean Validation, manual mappers `of()`
- **[BE-09]** [ ] Controllers G1-G10 + `@HasPermission` RBAC matrix + paginação clamp
  - **Depends on**: BE-08 — **Layer**: Interface — **Artifact**: `GroupControllerV1`, `GroupMemberControllerV1` (+ G10) — **Enforcement**: sem lógica tenant no controller; 10/10 com permissão — **Constraint Ref**: §9 API table, §3 RBAC — **Framework Detail**: `AbstractController` helpers 200/201/204
- **[BE-10]** [ ] Handler mappings (`IMMUTABLE 400`, `NOT_FOUND 404`, `EXISTS/ALREADY/NOT_EMPTY/LAST_ADMIN 409`, `SYSTEM/MEMBER_INACTIVE/TOO_MANY 422`, Bean/Jackson 400, 429 `Retry-After`)
  - **Depends on**: BE-09 — **Layer**: Interface — **Artifact**: `GlobalExceptionHandler` += mappings — **Enforcement**: corpo `{message,status[,memberCount]}` — **Constraint Ref**: §9 errors — **Framework Detail**: `@RestControllerAdvice` em `security/impl`
### Backend Tasks (Phase BE-05/BE-06 — Tests)
- **[BE-11]** [ ] Unit: `GroupServiceImplTest` + `GroupCodeTest` + converters (coverage 80/90)
  - **Depends on**: BE-10 — **Layer**: Test — **Artifact**: `impl/src/test` — **Enforcement**: TDD-first; sem Spring/DB; fakes `fake/` — **Constraint Ref**: §9 test strategy — **Framework Detail**: JUnit5 + Mockito + AssertJ
- **[BE-12]** [ ] IT happy + validation + clamp + memberCount + seed BDD12
  - **Depends on**: BE-10 — **Layer**: Integration — **Artifact**: `*IT` standalone MockMvc + advice real — **Enforcement**: 2xx/400/404/409/422; `size=500→100`; BDD1-4,8-12 — **Constraint Ref**: §8 BDDs — **Framework Detail**: Testcontainers PG16, `DatabaseCleaner.reset()`
- **[BE-13]** [ ] IT RBAC/IDOR: 403 por endpoint + cross-tenant 404 + H5 + H4 force>500 + SYSTEM 422
  - **Depends on**: BE-12 — **Layer**: Integration — **Artifact**: `*IT` security — **Enforcement**: `@HasPermission` 10/10; BDD5-7 — **Constraint Ref**: §3 RBAC, §4 STRIDE — **Framework Detail**: JWT `company_id` real por tenant
### Frontend Tasks (Phase FE)
- **[FE-01]** [ ] `modules/groups`: model + `GroupService` axios + `useGroupStore` Pinia
  - **Depends on**: BE-09 — **Layer**: Frontend — **Artifact**: `src/modules/groups/{model,service,store}` — **Enforcement**: sem axios direto em componente; baseURL `/api` — **Constraint Ref**: §10 store/service — **Framework Detail**: axios `http` de `@/lib/axios`
- **[FE-02]** [ ] `GroupListView` clone UserListView: BaseSearchFilter + BaseDataTable + badges + memberCount→drawer + paginação cap 100 + loading/empty/error
  - **Depends on**: FE-01 — **Layer**: Frontend — **Artifact**: `pages/GroupListView.vue` — **Enforcement**: server-side pagination; debounce 300ms — **Constraint Ref**: §10 — **Framework Detail**: shadcn-vue Table + Skeleton
- **[FE-03]** [ ] `GroupFormModal` + `GroupMembersDrawer` 480px Sheet + `ConfirmDialog` force + `ui/Badge,Sheet,ConfirmDialog` + Button danger
  - **Depends on**: FE-02 — **Layer**: Frontend — **Artifact**: components — **Enforcement**: code readonly no edit + tooltip; force checkbox habilita confirm; SYSTEM desabilitado — **Constraint Ref**: §10 — **Framework Detail**: vee-validate+zod espelho Bean Validation; Esc fecha; focus trap
- **[FE-04]** [ ] i18n `groups.*`/`members.*` PT-BR+en-US + rotas `/groups` + nav + guards + vitest specs + a11y AA + dark/responsive
  - **Depends on**: FE-03 — **Layer**: Frontend — **Artifact**: locales, router, `__tests__/*.spec.ts` — **Enforcement**: zero literal fora locale; guard `GROUP_READ`→403 view — **Constraint Ref**: §10 — **Framework Detail**: vue-i18n `legacy:false`; happy-dom; 1280×800 + 375×800
### Validation Tasks (Phase VAL)
- **[VAL-01]** [ ] Suite completa + review zero 🔴 + Brain
  - **Depends on**: BE-11, BE-13, FE-04 — **Layer**: Integration — **Artifact**: harness report — **Enforcement**: `mvn clean install -Pintegration` 0 falhas + `npm run test:run` + `npm run build` — **Constraint Ref**: H1/H2/H6 — **Framework Detail**: `fullstack-code-reviewer`, `brain_store`
- **[VAL-02]** [ ] E2E greenfield 12 passos (harness H3/H4)
  - **Depends on**: VAL-01 — **Layer**: Integration — **Artifact**: screenshots `.spec/backend/group-management/harness/` — **Enforcement**: Network 0 4xx/5xx, Console 0 errors, H4 checklist — **Constraint Ref**: H3/H4 — **Framework Detail**: Chrome DevTools; encerrar :8080/:5173

## 9. Event Implementation Mapping (MANDATORY)
*V1 síncrono sem broker (ORG-004) — Outbox/Broker/Consumer N/A justificado; payload + `idempotencyKey` já tenant-aware p/ futuro RabbitMQ sem mudar `api/`.*

| Event Name | Producer Task ID | Outbox Task ID | Broker Task ID | Consumer Task ID |
|---|---|---|---|---|
| `GroupCreated` | BE-04 (event + publish no create) | N/A (V1 in-process, ORG-004) | N/A (RabbitMQ follow-up) | N/A (futuro audit consome; `idempotencyKey={groupId}:v1`) |
| `MemberAdded` | BE-06 (publish no add) | N/A (idem) | N/A (idem) | N/A (futuro audit; `idempotencyKey={groupId}:{userId}:added:v1`) |
| `MemberRemoved` | BE-06 (publish no remove) | N/A (idem) | N/A (futuro; fila `durable`, consumer idempotente) | N/A (futuro audit; `idempotencyKey={groupId}:{userId}:removed:v1`) |

## 10. Execution Readiness Checklist
- [x] All tasks have valid dependencies (no circular references).
- [x] All SPEC events generated tasks (Producer BE-04/BE-06; Outbox/Broker/Consumer N/A justificado ORG-004).
- [x] Mandatory testing tasks created (BE-03 gate, BE-11 unit, BE-12/BE-13 IT tenant-isolation + failure modes + BDD12 idempotency-concorrente).
- [x] Base Infra tasks explicitly defined (S-01/S-02 spikes, BE-01 scaffold, BE-07 ensurer/ratelimit).
- [x] Critical Execution Path maps only the core flow (§7, sem UI).

## Plan Gate (asserts/plan-gate.md — 10/10)
- [x] Traceability 1:1 (RF1-12/RN1-9/BDD1-12 → BE/FE tasks; tabela §3 + §8).
- [x] Constraint Mapping (§3 completa).
- [x] Infra Bootstrap First (S → BE-01 → BE-02 antes de domínio).
- [x] Execution Graph (Infra → Domain → Data → App → Interface → Integration → Frontend).
- [x] Critical Execution Path (§7, MVP sem UI).
- [x] 4-Task Event Lifecycle (§9, N/A justificado ORG-004).
- [x] Mandatory Testing Tasks (BE-03/BE-12/BE-13 isolamento multi-tenant).
- [x] Failure Mode Testing (BE-12/BE-13: 400/404/409/422/403/429 + H4/H5).
- [x] Idempotency Validation (BDD12 seed concorrente BE-12; PK composta add BE-06/BE-12).
- [x] Sem código src nesta fase (artefatos = PLAN + TASKS + spikes report futuros).
