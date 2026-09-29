# Execution Backlog: Group Management

## 1. Traceability Context
- **Source SPEC**: `.spec/backend/group-management/SPEC.md` (RF1-12, RN1-9, BDD1-12, ADRs ORG-001..004)
- **Source PLAN**: `.spec/backend/group-management/PLAN.md` (S-01..VAL-02, 21 tasks)
- **Goal**: Backlog TDD-ready, atômico (<2h/ticket), sem código src nesta fase. Divergências W1/W2 (G10/BDD9-12 extras vs PROPOSAL 8 BDDs) incorporadas como tickets BE-12/BE-13/FE-02.

## 2. Sprint Summary
| Phase | Task ID | Type | Priority | Risk | Complexity | Status |
|---|---|---|---|---|---|---|
| S | S-01 | Infra | P0 | Low | 1 | Todo |
| S | S-02 | Infra | P0 | Low | 1 | Todo |
| BE-01 | BE-01 | Infra | P0 | Med | 3 | Todo |
| BE-02 | BE-02 | Data | P0 | Med | 2 | Todo |
| BE-02 | BE-03 | Test | P0 | Med | 2 | Todo |
| BE-03 | BE-04 | Domain | P0 | Med | 3 | Todo |
| BE-03 | BE-05 | API | P0 | High | 3 | Todo |
| BE-03 | BE-06 | Domain | P0 | High | 5 | Todo |
| BE-03 | BE-07 | Infra | P1 | Med | 2 | Todo |
| BE-04 | BE-08 | API | P0 | Med | 3 | Todo |
| BE-04 | BE-09 | API | P0 | Med | 3 | Todo |
| BE-04 | BE-10 | API | P1 | Low | 2 | Todo |
| BE-05 | BE-11 | Test | P0 | Low | 3 | Todo |
| BE-06 | BE-12 | Test | P0 | High | 5 | Todo |
| BE-06 | BE-13 | Test | P0 | High | 5 | Todo |
| FE | FE-01 | Frontend | P1 | Low | 2 | Todo |
| FE | FE-02 | Frontend | P1 | Med | 3 | Todo |
| FE | FE-03 | Frontend | P1 | Med | 5 | Todo |
| FE | FE-04 | Frontend | P2 | Low | 3 | Todo |
| VAL | VAL-01 | Test | P0 | Med | 2 | Todo |
| VAL | VAL-02 | Test | P1 | Med | 3 | Todo |

**Totais: 21 tasks / 46 microtasks. T0 = S-01 + S-02 bloqueiam T1+ (BE-01 e tudo após).**

## 3. Dependency Graph
```mermaid
graph TD
    S-01 --> BE-01
    S-02 --> BE-01
    BE-01 --> BE-02
    BE-02 --> BE-03
    BE-03 --> BE-04
    BE-04 --> BE-05
    BE-05 --> BE-06
    BE-06 --> BE-07
    BE-07 --> BE-08
    BE-08 --> BE-09
    BE-09 --> BE-10
    BE-09 --> FE-01
    BE-10 --> BE-11
    BE-10 --> BE-12
    BE-12 --> BE-13
    FE-01 --> FE-02
    FE-02 --> FE-03
    FE-03 --> FE-04
    BE-11 --> VAL-01
    BE-13 --> VAL-01
    FE-04 --> VAL-01
    VAL-01 --> VAL-02
```

---

## 4. Task Backlog

### Task S-01: Spike catálogo roles + RateLimiterPort + handler + CompanyContext
- **Constraint Ref**: §4 H1/H2, ALTA-005, W3/W4/A1/A2 — **Depends on (PLAN)**: None — **Dependency Type**: Hard
- **Layer**: Infrastructure — **Task Type**: Infra — **Priority**: P0 — **Risk Level**: Low — **Parallelizable**: Yes (com S-02)
- **Artifact**: `.spec/backend/group-management/SPIKE-S01.md` — **Framework Detail**: grep identity/security/commons
#### 📝 Context & Domain Impact
- **Description**: Confirmar reuse: `GROUP_*` convenção grants, `RateLimiterPort` herdável, `GlobalExceptionHandler` path, `CompanyContext` ThreadLocal+Filter.
- **Domain Impact**: Decide BE-05/BE-07/BE-10 wiring; sem este spike, risco de reinventar infra.
#### 🛡️ Technical Enforcement
- **Rule**: Reuse antes de criar; documentar fallback se port ausente (guard simples).
- **Failure Mode**: Duplicação de infra / rate-limit incompatível com identity.
#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given codebase atual; When spike executado; Then `SPIKE-S01.md` com 4 respostas (roles/limiter/handler/context) + fallback W4.
- **Scenario 2 (Failure Mode — infra ausente)**: Given `RateLimiterPort` inexistente; When spike conclui; Then fallback documentado (guard service-level) sem bloquear BE-01.
- **Scenario 3 (Edge — CompanyContext)**: Given ThreadLocal em `commons/impl`; When verificado; Then confirmado consumo só impl/web, nunca api.
#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `m1`: grep `RateLimiterPort|GlobalExceptionHandler|CompanyContext|HasPermission` + ler 4 arquivos (recon, sem teste — spike).
- [x] `m2`: escrever `SPIKE-S01.md` (decisões + fallbacks).
#### 🏁 Definition of Done (DoD)
- [x] 4 questões respondidas; fallbacks W3/W4 registrados; BE-01 desbloqueado.

### Task S-02: Spike reactor/pom + NNN livre + base clone FE
- **Constraint Ref**: §5 DDL pin, §10, A3 — **Depends on (PLAN)**: None — **Dependency Type**: Hard
- **Layer**: Infrastructure — **Task Type**: Infra — **Priority**: P0 — **Risk Level**: Low — **Parallelizable**: Yes (com S-01)
- **Artifact**: `.spec/backend/group-management/SPIKE-S02.md` — **Framework Detail**: `company/pom.xml`, `bootstrap/pom.xml`, `frontend/src`
#### 📝 Context & Domain Impact
- **Description**: Mapear pom padrão 4-módulos, confirmar `V20260909001` livre, confirmar `UserListView` (ou fallback) como base clone.
- **Domain Impact**: Fixa scaffold BE-01 e base FE-02; evita colisão Flyway.
#### 🛡️ Technical Enforcement
- **Rule**: Pin sem colisão (>20260903002); base FE existente.
- **Failure Mode**: Flyway `outOfOrder`/colisão; clone de componente inexistente.
#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given reactor atual; When spike executado; Then pom template + NNN livre + base FE confirmada.
- **Scenario 2 (Failure Mode — NNN colidido)**: Given `V20260909001` ocupado; When detectado; Then próximo NNN livre documentado.
- **Scenario 3 (Edge — sem UserListView)**: Given ausente; When verificado; Then fallback (`company` list) registrado.
#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `m1`: ler `company/{api,impl,dbupdate,web}/pom.xml` + `bootstrap` aggregate + listar `frontend/src/modules|pages`.
- [x] `m2`: escrever `SPIKE-S02.md`.
#### 🏁 Definition of Done (DoD)
- [x] Template scaffold + NNN + base FE decididos; BE-01 desbloqueado.

### Task BE-01: Scaffold organization 4 módulos + bootstrap
- **Constraint Ref**: ORG-001 — **Depends on (PLAN)**: S-01, S-02 — **Dependency Type**: Hard
- **Layer**: Infrastructure — **Task Type**: Infra — **Priority**: P0 — **Risk Level**: Medium — **Parallelizable**: No
- **Artifact**: `backend/organization/{api,impl,dbupdate,web}/pom.xml` + packages + bootstrap aggregate + flyway location — **Framework Detail**: Maven reactor `${revision}` + flatten
#### 📝 Context & Domain Impact
- **Description**: Criar 4 módulos, poms no padrão company/identity, agregar em `bootstrap`, adicionar `classpath:db/migration/organization` (3→4 locations).
- **Domain Impact**: Base física de todo o contexto; erro aqui propaga p/ todas as tasks.
#### 🛡️ Technical Enforcement
- **Rule**: `api/` sem deps infra; ordem `dependencies→commons→api→impl→dbupdate→web→bootstrap`.
- **Failure Mode**: Dependência cíclica / `api` contaminado / bootstrap sem aggregate (404 como R4 legado).
#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given spikes ok; When `mvn compile -pl organization/web -am`; Then build verde, 4 jars no reactor.
- **Scenario 2 (Failure Mode — aggregate ausente)**: Given bootstrap sem organization-web; When boot; Then endpoints 404 (detectado por BE-12).
- **Scenario 3 (Edge — api puro)**: Given `organization/api/pom.xml`; When auditado; Then zero deps `quartz/redis/solr/amqp/jpa`.
#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `m1`: teste de fumaça = `mvn compile -pl organization/web -am` (contrato de scaffold).
- [x] `m2`: criar poms + packages `br.com.fusionlf.ecm.organization.{api,impl,dbupdate,web}` + bootstrap aggregate + location.
#### 🏁 Definition of Done (DoD)
- [x] Reactor compila; `api` puro auditado; `mvn clean install -pl organization/web -am -DskipTests` verde.

### Task BE-02: Migration V20260909001
- **Constraint Ref**: §5 DDL — **Depends on (PLAN)**: BE-01 — **Dependency Type**: Hard
- **Layer**: Data — **Task Type**: Infra — **Priority**: P0 — **Risk Level**: Medium — **Parallelizable**: No
- **Artifact**: `backend/organization/dbupdate/src/main/resources/db/migration/organization/V20260909001__create_organization.sql` — **Framework Detail**: Flyway, PG LTS
#### 📝 Context & Domain Impact
- **Description**: `groups` + `group_members` + `UNIQUE(company_id,code)` + CHECKs + índices + CASCADE offboard; `IF NOT EXISTS`.
- **Domain Impact**: Schema de todo o contexto; aplicada uma vez, nunca editada depois.
#### 🛡️ Technical Enforcement
- **Rule**: `company_id NOT NULL` + FK + índice; PK composta members; `TIMESTAMPTZ NOW()`.
- **Failure Mode**: Colisão version / CASCADE ausente (offboard órfão) / `company_user.company_id` sem RESTRICT quebrado.
#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given DB limpo; When migrate; Then `groups` + `group_members` criadas com constraints.
- **Scenario 2 (Failure Mode — duplicata code)**: Given mesmo `(company_id,code)`; When segundo INSERT; Then violação UNIQUE.
- **Scenario 3 (Edge — offboard)**: Given company com grupos; When delete company; Then grupos + members em cascata.
#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `m1`: teste = `SchemaAlignmentTest` esqueleto (BE-03) define colunas esperadas antes do SQL final.
- [x] `m2`: escrever `V20260909001__create_organization.sql` + validar `flyway:validate -pl bootstrap -am`.
#### 🏁 Definition of Done (DoD)
- [x] Validate verde; idempotente (`IF NOT EXISTS`); nunca editar após aplicada.

### Task BE-03: SchemaAlignmentTest gate
- **Constraint Ref**: db-migration-flyway TD-01 — **Depends on (PLAN)**: BE-02 — **Dependency Type**: Hard
- **Layer**: Integration — **Task Type**: Test — **Priority**: P0 — **Risk Level**: Medium — **Parallelizable**: No
- **Artifact**: `backend/bootstrap/src/test/.../schema/OrganizationSchemaAlignmentTest` — **Framework Detail**: Surefire, `ddl-auto=none`
#### 📝 Context & Domain Impact
- **Description**: Conferência coluna×migration: toda `@Column` ↔ migration; PK composta `group_id/company_user_id/added_by/added_at`; enums STRING; pinos `created_by`.
- **Domain Impact**: Bloqueia IT/boot se divergir (lição H3).
#### 🛡️ Technical Enforcement
- **Rule**: Gate verde obrigatório antes de BE-12/boot.
- **Failure Mode**: Entidade sem coluna na migration → IT quebra em runtime.
#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given migration + entities; When `mvn test -pl bootstrap -Dtest=OrganizationSchemaAlignmentTest`; Then verde.
- **Scenario 2 (Failure Mode — coluna órfã)**: Given `@Column` sem migration; When gate roda; Then falha apontando coluna.
- **Scenario 3 (Edge — mutação)**: Given coluna removida da migration em cópia; When gate roda; Then falha (prova por mutação).
#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `m1`: escrever gate test primeiro (lista colunas esperadas §5 ERD).
- [x] `m2`: ajustar entities/migration até verde.
#### 🏁 Definition of Done (DoD)
- [x] Gate verde; mutação prova sensibilidade; documentado em `db-migration-flyway.md` se novo pino.

### Task BE-04: Domain api (Group, GroupCode, enums, exceptions, converter, events)
- **Constraint Ref**: RN1-RN4, §6, §7 — **Depends on (PLAN)**: BE-03 — **Dependency Type**: Hard
- **Layer**: Domain — **Task Type**: Domain — **Priority**: P0 — **Risk Level**: Medium — **Parallelizable**: No
- **Artifact**: `organization/api/.../{domain,vo,service(ifaces),port,events,exceptions,converter}` — **Framework Detail**: records + `of()`, sem Lombok
#### 📝 Context & Domain Impact
- **Description**: `Group` (BaseDomain), `GroupCode` VO (NFD→UPPER_SNAKE+regex), `GroupStatus`/`GroupType` arquivos próprios, 8 exceptions, `GroupConverter` manual, `GroupCreated/MemberAdded/MemberRemoved` + `DomainEventPublisher`.
- **Domain Impact**: Coração de regras; coverage alvo 90%.
#### 🛡️ Technical Enforcement
- **Rule**: `api/` zero infra/JPA; enums nunca dentro de entities; converter nunca mockado.
- **Failure Mode**: Acento em code gera duplicata visual; enum ordinal quebra em reorder.
#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given `financeiro q1`; When `GroupCode.of`; Then `FINANCEIRO_Q1`; `FINÂNCEIRO`→`FINANCEIRO`.
- **Scenario 2 (Failure Mode — code inválido)**: Given `code=x` (<2); When `of`; Then `DomainException`.
- **Scenario 3 (Edge — idempotência)**: Given `FINANCEIRO_Q1`; When normalizar de novo; Then mesmo valor.
#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `m1`: `GroupCodeTest` + converter test (TDD FIRST) em `api/src/test`.
- [x] `m2`: implementar domain/VO/enums/exceptions/converter/events + publisher iface.
#### 🏁 Definition of Done (DoD)
- [x] Test-first; `api` puro auditado; BDD normalização cobre H6.

### Task BE-05: Port CompanyUserLookup + adapter
- **Constraint Ref**: ALTA-003, ORG-002 — **Depends on (PLAN)**: BE-04 — **Dependency Type**: Hard
- **Layer**: Application — **Task Type**: API — **Priority**: P0 — **Risk Level**: High — **Parallelizable**: No
- **Artifact**: `identity/api/.../CompanyUserLookup` + impl em `identity/impl` via `CompanyUserService` — **Framework Detail**: `@EntityGraph` + `distinct`, `open-in-view=false`
#### 📝 Context & Domain Impact
- **Description**: `findActiveInCompany(companyUserId, companyId)` + `resolveUsers(ids)` batch; projeção G7 em 1 query JOIN `company_user+app_user`.
- **Domain Impact**: Sem este port, G7/G8/G10 fazem N+1 ou vazam cross-tenant.
#### 🛡️ Technical Enforcement
- **Rule**: 1 query com JOIN ou batch; nunca `size()` lazy em loop.
- **Failure Mode**: N+1 em lista membros; usuário outro tenant resolvido como válido.
#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given membership ativa; When `findActiveInCompany`; Then retorna com user resolvido, 1 query.
- **Scenario 2 (Failure Mode — outro tenant)**: Given `companyUser.companyId != ctx`; When lookup; Then vazio/erro → caller 404.
- **Scenario 3 (Edge — inativo)**: Given membership BLOCKED; When lookup; Then sinaliza inativo → caller 422.
#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `m1`: teste contrato do port (fake `CompanyUserService`) em `organization/impl/src/test`.
- [x] `m2`: implementar iface em `identity/api` + adapter em `identity/impl`.
#### 🏁 Definition of Done (DoD)
- [x] G7/G10 sem N+1 (assert query count em BE-12); `open-in-view=false` respeitado.

### Task BE-06: Services + guards (Group/Member)
- **Constraint Ref**: RF1-RF12, RN1-RN9, §4 H2-H6 — **Depends on (PLAN)**: BE-05 — **Dependency Type**: Hard
- **Layer**: Application — **Task Type**: Domain — **Priority**: P0 — **Risk Level**: High — **Parallelizable**: No
- **Artifact**: `GroupServiceImpl`, `MemberServiceImpl`, `GroupRepository`, `GroupMemberRepository` — **Framework Detail**: `@Transactional` REQUIRED/SUPPORTS, SLF4J audit
#### 📝 Context & Domain Impact
- **Description**: CRUD + `memberCount` COUNT + guards: SYSTEM_IMMUTABLE, IMMUTABLE_FIELD, UNIQUE catch→409, NOT_EMPTY, LAST_ADMIN, MEMBER_INACTIVE, TOO_MANY H4, H5 ownership, clamp 100, audit log H2.
- **Domain Impact**: Maior ticket (dividir em 5 microtasks); toda regra de negócio vive aqui.
#### 🛡️ Technical Enforcement
- **Rule**: Fail-fast antes de persistir; cross-tenant → 404; `companyId` param explícito (sem ThreadLocal no service).
- **Failure Mode**: Último admin removido; SYSTEM editado; force>500 sem trava.
#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given CUSTOM válido; When create; Then 201 persistido + `GroupCreated` publicado + audit log.
- **Scenario 2 (Failure Mode — LAST_ADMIN)**: Given remover último membro SYSTEM; When remove; Then 409 `LAST_ADMIN`, nada persiste.
- **Scenario 3 (Edge — force>500)**: Given `count=501` + force; When delete; Then 422 `TOO_MANY_MEMBERS` + WARN.
#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `m1`: `GroupServiceImplTest` esqueleto (happy + 7 guards) em `impl/src/test + fake/`.
- [x] `m2`: entities (`@IdClass`, STRING enums) + repositories.
- [x] `m3`: `GroupServiceImpl` (CRUD + guards + clamp + H5).
- [x] `m4`: `MemberServiceImpl` (add/remove + RN5/RN6/RN8).
- [x] `m5`: audit SLF4J H2 em 7 escritas.
#### 🏁 Definition of Done (DoD)
- [x] Unit BE-11 cobre happy + 7 guards; sem `deleteAll`; sem ThreadLocal no service.

### Task BE-07: SystemGroupEnsurer + noop publisher + rate-limit wiring
- **Constraint Ref**: ORG-003, ORG-004, §4 H1 — **Depends on (PLAN)**: BE-06 — **Dependency Type**: Hard
- **Layer**: Infrastructure — **Task Type**: Infra — **Priority**: P1 — **Risk Level**: Medium — **Parallelizable**: No
- **Artifact**: `impl/.../context/SystemGroupEnsurer`, `NoopDomainEventPublisher`, wiring limiter — **Framework Detail**: catch `DataIntegrityViolation` → re-SELECT
#### 📝 Context & Domain Impact
- **Description**: Ensure SYSTEM no início create/filter/add; publisher noop/log; ligar `RateLimiterPort` herdado (ou fallback S-01).
- **Domain Impact**: Garante RF11; sem ensure, tenant novo não tem Administradores.
#### 🛡️ Technical Enforcement
- **Rule**: Idempotente sob concorrência; 1 SELECT extra/call aceito V1.
- **Failure Mode**: Race duplo INSERT → duplicata sem catch; escrita sem rate-limit.
#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given tenant sem SYSTEM; When ensure; Then cria `ADMINISTRADORES` ACTIVE.
- **Scenario 2 (Failure Mode — race)**: Given 2 ensures concorrentes; When ambos INSERT; Then 1 grupo (UNIQUE+catch+re-SELECT, BDD12).
- **Scenario 3 (Edge — já existe)**: Given SYSTEM existe; When ensure; Then retorna existente sem INSERT.
#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `m1`: teste ensure (cria/retorna/race via UNIQUE mock) em `impl/src/test`.
- [x] `m2`: implementar ensurer + noop publisher + limiter wiring.
#### 🏁 Definition of Done (DoD)
- [x] BDD12 passa em BE-12; 429 com `Retry-After` em escrita (BE-13).

### Task BE-08: DTOs + mappers + Jackson fail-fast
- **Constraint Ref**: ALTA-001, §9 DTOs, §4 H3 — **Depends on (PLAN)**: BE-07 — **Dependency Type**: Hard
- **Layer**: Interface — **Task Type**: API — **Priority**: P0 — **Risk Level**: Medium — **Parallelizable**: No
- **Artifact**: `web/.../dto/*` + `mapper/*` + ObjectMapper config — **Framework Detail**: Bean Validation, `FAIL_ON_UNKNOWN_PROPERTIES=true`
#### 📝 Context & Domain Impact
- **Description**: `Save/Update(sem code-type)/Status/MemberSave/Response(+memberCount)/MemberResponse`; email mascarado G7; PUT code/type → 400.
- **Domain Impact**: Contrato HTTP; projeção explícita anti-vazamento (nunca entity serializada).
#### 🛡️ Technical Enforcement
- **Rule**: `UpdateDTO` sem `code/type`; mapper manual `of()`; H3 máscara na lista.
- **Failure Mode**: Silent-ignore de campo imutável; email completo vazado na lista.
#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given domain válido; When mapper; Then ResponseDTO com `memberCount` + máscara G7.
- **Scenario 2 (Failure Mode — PUT code)**: Given body com `code`; When desserializa; Then `HttpMessageNotReadable` → 400 `IMMUTABLE_FIELD`.
- **Scenario 3 (Edge — descrição 501)**: Given `description` 501 chars; When valida; Then 400 Bean Validation.
#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `m1`: testes mapper (`toDomain/toResponseDTO`, máscara H3) em `web/src/test`.
- [x] `m2`: implementar DTOs + mappers + Jackson config.
#### 🏁 Definition of Done (DoD)
- [x] BDD3 (PUT imutável) passa em BE-12; zero entity em resposta.

### Task BE-09: Controllers G1-G10 + RBAC + clamp
- **Constraint Ref**: §9 API table, §3 RBAC, D1 — **Depends on (PLAN)**: BE-08 — **Dependency Type**: Hard
- **Layer**: Interface — **Task Type**: API — **Priority**: P0 — **Risk Level**: Medium — **Parallelizable**: No
- **Artifact**: `GroupControllerV1` + `GroupMemberControllerV1` (+G10) — **Framework Detail**: `RestPath.V1`, `AbstractController` helpers, OpenAPI
#### 📝 Context & Domain Impact
- **Description**: 10 endpoints, `@HasPermission` por método (matrix §3), paginação `page/size/sort` com clamp, sem lógica tenant no controller.
- **Domain Impact**: Superfície HTTP completa; G10 inclui H5 (service força filtro).
#### 🛡️ Technical Enforcement
- **Rule**: 10/10 com permissão (inclusive GETs); `size>100→100`; `@Valid` em todo input.
- **Failure Mode**: Endpoint sem `@HasPermission`; `size=500` → 400.
#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given JWT + `GROUP_WRITE`; When `POST /groups`; Then 201 ResponseDTO.
- **Scenario 2 (Failure Mode — sem permissão)**: Given JWT sem `GROUP_DELETE`; When DELETE; Then 403.
- **Scenario 3 (Edge — clamp)**: Given `size=500`; When filter; Then 200 com `size=100` efetivo (BDD8).
#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `m1`: `*IT` esqueleto 10 endpoints (BE-12/BE-13) define contrato antes do controller final.
- [x] `m2`: implementar controllers + `@Operation/@ApiResponses`.
- [x] `m3`: wiring H1 rate-limit (de S-01/BE-07) nos POST/PUT/PATCH/DELETE + `POST members`.
#### 🏁 Definition of Done (DoD)
- [x] 10/10 endpoints respondem; sem `if companyId` no controller; OpenAPI gera.

### Task BE-10: Handler mappings 400/404/409/422/429
- **Constraint Ref**: §9 errors — **Depends on (PLAN)**: BE-09 — **Dependency Type**: Hard
- **Layer**: Interface — **Task Type**: API — **Priority**: P1 — **Risk Level**: Low — **Parallelizable**: No
- **Artifact**: `security/impl` `GlobalExceptionHandler` += mappings — **Framework Detail**: `@RestControllerAdvice`
#### 📝 Context & Domain Impact
- **Description**: `BaseException→httpStatus`; Bean/`ConstraintViolation`/`HttpMessageNotReadable`→400 `IMMUTABLE_FIELD`; 429/423 `Retry-After`; `GROUP_NOT_EMPTY` corpo `{message,status,memberCount}`.
- **Domain Impact**: Erro uniforme; sem handler, guards viram 500.
#### 🛡️ Technical Enforcement
- **Rule**: 404 cross-tenant uniforme (não 403); 500 catch-all sem vazar stack.
- **Failure Mode**: `LAST_ADMIN` como 500; validação como 406 (projeto usa 400).
#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given `GroupException(GROUP_CODE_EXISTS)`; When handler; Then 409 corpo `{message,status}`.
- **Scenario 2 (Failure Mode — PUT code)**: Given `HttpMessageNotReadable` (unknown `code`); When handler; Then 400 `IMMUTABLE_FIELD`.
- **Scenario 3 (Edge — NOT_EMPTY)**: Given `GROUP_NOT_EMPTY`; When handler; Then 409 corpo inclui `memberCount`.
#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `m1`: `GlobalExceptionHandlerTest` (+= 8 casos group) primeiro.
- [x] `m2`: implementar mappings + `Retry-After`.
#### 🏁 Definition of Done (DoD)
- [x] 8 códigos §9 mapeados; `server.error.include-stacktrace=never` ok.

### Task BE-11: Unit tests service + domain (80/90)
- **Constraint Ref**: §9 test strategy — **Depends on (PLAN)**: BE-10 — **Dependency Type**: Hard
- **Layer**: Test — **Task Type**: Test — **Priority**: P0 — **Risk Level**: Low — **Parallelizable**: Yes (com BE-12)
- **Artifact**: `impl/src/test` (`GroupServiceImplTest`, `MemberServiceImplTest`, `GroupCodeTest`, converter) — **Framework Detail**: JUnit5 + Mockito + AssertJ, fakes
#### 📝 Context & Domain Impact
- **Description**: Happy + SYSTEM_IMMUTABLE + EXISTS + IMMUTABLE + LAST_ADMIN + MEMBER_INACTIVE + NOT_EMPTY + TOO_MANY; `whenX_thenY`.
- **Domain Impact**: Rede de segurança de refatoração; gate de coverage.
#### 🛡️ Technical Enforcement
- **Rule**: Sem `@SpringBootTest`/H2/`@WebMvcTest`; mocks isolam; `Thread.sleep` proibido.
- **Failure Mode**: Coverage <80/90; teste com Spring (lento/frágil).
#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given `mvn test -pl organization/impl -am`; When roda; Then 0 falhas, coverage 80 service / 90 domain.
- **Scenario 2 (Failure Mode — guard)**: Given SYSTEM edit; When service; Then `GroupException(SYSTEM_IMMUTABLE)` + repo nunca chamado.
- **Scenario 3 (Edge — race catch)**: Given `DataIntegrityViolation` no save; When create; Then `GROUP_CODE_EXISTS`.
#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `m1`: completar tests esqueleto BE-06 (todos os guards).
- [x] `m2`: ajustar impl até verde + medir coverage.
#### 🏁 Definition of Done (DoD)
- [x] `mvn test` verde; coverage 80/90; naming `when_then` ok.

### Task BE-12: IT happy + validation + clamp + BDD12
- **Constraint Ref**: §8 BDD1-4,8-12 — **Depends on (PLAN)**: BE-10 — **Dependency Type**: Hard
- **Layer**: Integration — **Task Type**: Test — **Priority**: P0 — **Risk Level**: High — **Parallelizable**: Yes (com BE-11)
- **Artifact**: `GroupControllerV1IT`, `GroupMemberControllerV1IT` (standalone MockMvc + advice real) — **Framework Detail**: Testcontainers PG16, `DatabaseCleaner.reset()`
#### 📝 Context & Domain Impact
- **Description**: 10 endpoints × 2xx/400/404/409/422; BDD1-4 (create/dup/PUT/force), BDD8 clamp, BDD9 memberCount, BDD10 1-query, BDD11 G10 paginado, BDD12 seed concorrente.
- **Domain Impact**: Prova funcional ponta-a-ponta backend; padrão `CompanyControllerIT`.
#### 🛡️ Technical Enforcement
- **Rule**: Advice real `GlobalExceptionHandler`; `DatabaseCleaner.reset()` (nunca `deleteAll`); MockMvc (nunca RestAssured).
- **Failure Mode**: IT com H2 (falso-positivo); limpeza com `deleteAll` (lento/flaky).
#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given tenant + JWT; When fluxo create→add→list→remove→delete; Then 201/201/200/204/204.
- **Scenario 2 (Failure Mode — dup code)**: Given grupo `FIN`; When segundo POST `fin`; Then 409 `GROUP_CODE_EXISTS`.
- **Scenario 3 (Edge — seed race)**: Given 2 creates concorrentes; When ambos ensure SYSTEM; Then 1 `ADMINISTRADORES` + 2×201 (BDD12).
#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `m1`: escrever ITs (contrato) antes de ajustes finais controllers.
- [x] `m2`: ajustes + `mvn verify -pl integration-test` (ou bootstrap fallback) verde.
#### 🏁 Definition of Done (DoD)
- [x] BDD1-4,8-12 verdes; `size=500`→200; query count sem N+1.

### Task BE-13: IT RBAC/IDOR + H4/H5 + SYSTEM 422
- **Constraint Ref**: §3 RBAC, §4 STRIDE/H4/H5, BDD5-7 — **Depends on (PLAN)**: BE-12 — **Dependency Type**: Hard
- **Layer**: Integration — **Task Type**: Test — **Priority**: P0 — **Risk Level**: High — **Parallelizable**: No
- **Artifact**: `GroupSecurityIT` (401/403/cross-tenant/H5/H4) — **Framework Detail**: JWT `company_id` real por tenant
#### 📝 Context & Domain Impact
- **Description**: 403 por endpoint (10/10), 401 sem token, cross-tenant 404 uniforme, H5 não-admin G10 só próprios, H4 force>500 422, BDD5-7 SYSTEM/inativo/duplicado.
- **Domain Impact**: Prova A01/API1/API5; sem este ticket, EoP/IDOR passam despercebidos.
#### 🛡️ Technical Enforcement
- **Rule**: Token real por tenant; nunca bypass de auth no teste.
- **Failure Mode**: Cross-tenant retorna 403 (vaza existência) em vez de 404.
#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given JWT outro tenant; When `GET /groups/{id}`; Then 404 (não 403).
- **Scenario 2 (Failure Mode — sem permissão)**: Given JWT sem `GROUP_MANAGE_MEMBERS`; When add membro; Then 403.
- **Scenario 3 (Edge — H5)**: Given não-admin com `GROUP_READ`; When G10; Then só próprios grupos.
#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `m1`: escrever `GroupSecurityIT` (matriz 10 endpoints × 401/403/404).
- [x] `m2`: corrigir guards até verde.
#### 🏁 Definition of Done (DoD)
- [x] 10/10 com 403 testado; cross-tenant 404 uniforme; BDD5-7 verdes.

### Task FE-01: modules/groups model + service + store
- **Constraint Ref**: §10 store/service — **Depends on (PLAN)**: BE-09 — **Dependency Type**: Hard
- **Layer**: Frontend — **Task Type**: Frontend — **Priority**: P1 — **Risk Level**: Low — **Parallelizable**: No
- **Artifact**: `src/modules/groups/{model,service/store}` — **Framework Detail**: axios `http`, Pinia Setup API
#### 📝 Context & Domain Impact
- **Description**: `Group` model defaults, `GroupService` (`/api/internal/v1/groups`), `useGroupStore` (page, current, members).
- **Domain Impact**: Base de FE-02/03; erro de endpoint aqui = `/api/api/` legado.
#### 🛡️ Technical Enforcement
- **Rule**: Sem axios direto em componente; sem Vuetify; `VITE_API_URL` ou proxy `/api`.
- **Failure Mode**: URL duplicada `/api/api/`; token sem interceptor.
#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given store; When `findByFilter`; Then page populada via service.
- **Scenario 2 (Failure Mode — 401)**: Given token expirado; When request; Then refresh + retry ou redirect `/login`.
- **Scenario 3 (Edge — vazio)**: Given page vazia; When lista; Then estado empty (FE-02 consome).
#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `m1`: `__tests__/group.service.spec.ts` (mock http) primeiro.
- [x] `m2`: implementar model/service/store.
#### 🏁 Definition of Done (DoD)
- [x] Specs verdes; endpoint sem duplicação; `npm run typecheck` ok.

### Task FE-02: GroupListView clone
- **Constraint Ref**: §10 lista — **Depends on (PLAN)**: FE-01 — **Dependency Type**: Hard
- **Layer**: Frontend — **Task Type**: Frontend — **Priority**: P1 — **Risk Level**: Medium — **Parallelizable**: No
- **Artifact**: `pages/GroupListView.vue` — **Framework Detail**: BaseSearchFilter + BaseDataTable, Skeleton
#### 📝 Context & Domain Impact
- **Description**: Clone UserListView: filtro q+status+type, colunas nome/code mono/type badge/status badge/memberCount link→drawer, ações, paginação server cap 100, loading/empty/error.
- **Domain Impact**: Tela principal; badges SYSTEM/CUSTOM/ACTIVE/BLOCKED.
#### 🛡️ Technical Enforcement
- **Rule**: Server-side pagination; debounce search 300ms; `t()` em todo texto.
- **Failure Mode**: Full-scan sem paginação; string hardcoded.
#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given grupos; When abre `/groups`; Then tabela + badges + memberCount link abre drawer.
- **Scenario 2 (Failure Mode — erro API)**: Given 500; When lista; Then estado error (sem tela branca).
- **Scenario 3 (Edge — vazio)**: Given 0 grupos; When lista; Then estado empty com CTA criar.
#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `m1`: `__tests__/GroupListView.spec.ts` (render + paginação + estados).
- [x] `m2`: implementar view + rota + nav `Organização > Grupos`.
#### 🏁 Definition of Done (DoD)
- [x] Render + filtros + paginação; i18n sem literal; 1280/375 sem quebra.

### Task FE-03: Modal + Drawer + ConfirmDialog + ui novos
- **Constraint Ref**: §10 modal/drawer/dialog — **Depends on (PLAN)**: FE-02 — **Dependency Type**: Hard
- **Layer**: Frontend — **Task Type**: Frontend — **Priority**: P1 — **Risk Level**: Medium — **Parallelizable**: No
- **Artifact**: `GroupFormModal`, `GroupMembersDrawer` (Sheet 480px), `ConfirmDialog`, `ui/{Badge,Sheet,ConfirmDialog}`, Button danger — **Framework Detail**: vee-validate+zod, shadcn-vue CLI
#### 📝 Context & Domain Impact
- **Description**: Form nome/desc/code(create só, hint UPPER_SNAKE; edit readonly+tooltip); drawer busca client + add 1/call + remove confirm; delete mostra count + checkbox force; SYSTEM desabilitado+tooltip.
- **Domain Impact**: Fluxos RF1/4/5/7/8 na UI; erros `IMMUTABLE/GROUP_CODE_EXISTS/LAST_ADMIN` → toast + field error.
#### 🛡️ Technical Enforcement
- **Rule**: Esc fecha; focus trap; aria-labels; 409 `LAST_ADMIN` → toast específico.
- **Failure Mode**: Delete sem confirm em grupo com membros; code editável.
#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given admin; When cria grupo + adiciona membro via drawer; Then toasts sucesso + lista atualiza.
- **Scenario 2 (Failure Mode — LAST_ADMIN)**: Given remover último SYSTEM; When confirma; Then toast `LAST_ADMIN`, membro permanece.
- **Scenario 3 (Edge — SYSTEM delete)**: Given grupo SYSTEM; When abre confirm; Then botão desabilitado + tooltip.
#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `m1`: specs modal (validação) + drawer (add/remove) + dialog (force gate).
- [x] `m2`: gerar ui via CLI + implementar 3 componentes.
- [x] `m3`: wiring erros backend → toast + field error.
#### 🏁 Definition of Done (DoD)
- [x] Fluxos RF1/4/5/7/8 operam; SYSTEM travado na UI; a11y básico ok.

### Task FE-04: i18n + router guards + vitest + a11y
- **Constraint Ref**: §10 i18n/a11y — **Depends on (PLAN)**: FE-03 — **Dependency Type**: Hard
- **Layer**: Frontend — **Task Type**: Frontend — **Priority**: P2 — **Risk Level**: Low — **Parallelizable**: No
- **Artifact**: `src/i18n/messages/{pt-BR,en-US}.ts` (`groups.*`, `members.*`), router, specs — **Framework Detail**: vue-i18n `legacy:false`, happy-dom
#### 📝 Context & Domain Impact
- **Description**: Chaves §10 completas PT-BR+en-US; guard `GROUP_READ`→403 view; lazy route; vitest cobertura 70% novo; WCAG AA + dark + responsive.
- **Domain Impact**: Fecha padrão frontend; review flagra literal fora locale.
#### 🛡️ Technical Enforcement
- **Rule**: Zero literal em template/script/placeholder/aria/tooltip; `labelKey` + `t()` em `*_META`.
- **Failure Mode**: Chave ausente → fallback cru; sem guard → rota direta sem permissão.
#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given locale pt-BR; When navega grupos; Then 100% traduzido, sem literal.
- **Scenario 2 (Failure Mode — sem permissão)**: Given sem `GROUP_READ`; When acessa `/groups`; Then view 403.
- **Scenario 3 (Edge — mobile/dark)**: Given 375×800 + dark; When usa lista+drawer; Then sem quebra, contraste AA.
#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `m1`: specs i18n (chaves usadas existem) + guard redirect.
- [x] `m2`: locales + router + nav + polish a11y/dark/responsive.
#### 🏁 Definition of Done (DoD)
- [x] `npm run test:run` + `npm run build` verdes; zero literal; console 0 erros.

### Task VAL-01: Suite completa + review + Brain
- **Constraint Ref**: H1/H2/H6 — **Depends on (PLAN)**: BE-11, BE-13, FE-04 — **Dependency Type**: Hard
- **Layer**: Integration — **Task Type**: Test — **Priority**: P0 — **Risk Level**: Medium — **Parallelizable**: No
- **Artifact**: harness report + `workflow-state.json` — **Framework Detail**: `fullstack-code-reviewer`, `brain_store`
#### 📝 Context & Domain Impact
- **Description**: `mvn clean install -Dintegration.test.skip=false -Pintegration` 0 falhas + frontend test/build + review zero 🔴 + Brain lições + processos encerrados.
- **Domain Impact**: Portão de conclusão; sem VAL-01, fase não fecha.
#### 🛡️ Technical Enforcement
- **Rule**: Zero tolerância pré-existente (H2); loop review até zero 🔴 (máx 3 iterações).
- **Failure Mode**: Declarar done com 🔴 aberto ou suite vermelha.
#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given tudo implementado; When suite + review; Then 0 falhas + zero 🔴 + `code_review: passed`.
- **Scenario 2 (Failure Mode — falha)**: Given N falhas; When detectado; Then `.spec/tech-debts/` + fix antes de VAL-02.
- **Scenario 3 (Edge — processos)**: Given :8080/:5173 usados; When encerra; Then `lsof` free + `brain_store` executado.
#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `m1`: rodar suite completa (unit + IT + frontend) e catalogar falhas.
- [x] `m2`: invocar `fullstack-code-reviewer` + corrigir 🔴/🟡 + re-rodar + Brain + `workflow-state.json`.
#### 🏁 Definition of Done (DoD)
- [x] H6 itens build/review/brain/processos ✅; VAL-02 liberado.

### Task VAL-02: E2E greenfield 12 passos
- **Constraint Ref**: H3/H4 — **Depends on (PLAN)**: VAL-01 — **Dependency Type**: Hard
- **Layer**: Integration — **Task Type**: Test — **Priority**: P1 — **Risk Level**: Medium — **Parallelizable**: No
- **Artifact**: screenshots `.spec/backend/group-management/harness/` — **Framework Detail**: Chrome DevTools, wipe + Flyway recreate
#### 📝 Context & Domain Impact
- **Description**: DB wipe → backend :8080 + frontend :5173 → login → criar grupo → add/remove membros → guards SYSTEM/LAST_ADMIN/force → i18n toggle → logout; Network/Console/Snapshot por passo + H4 checklist.
- **Domain Impact**: Único harness que pega tela branca/rota duplicada/i18n faltante.
#### 🛡️ Technical Enforcement
- **Rule**: Fluxo via UI (não API); encerrar :8080/:5173 ao fim.
- **Failure Mode**: Qualquer 4xx/5xx, `[ERROR]` console, ou literal sem i18n → volta p/ Fase 2.
#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Given DB zerado; When 12 passos UI; Then todos OK, Network 0 erros, Console 0 errors/warns.
- **Scenario 2 (Failure Mode — guard UI)**: Given SYSTEM; When tenta editar; Then 422 toast + tela estável.
- **Scenario 3 (Edge — H4)**: Given entrega; When checklist Telas/Regras/Lógica/Performance; Then P1→bugs, P2/P3→tech-debts/roadmap.
#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `m1`: wipe + subir + executar 12 passos com snapshots/screenshots.
- [x] `m2`: H4 checklist + registrar melhorias + encerrar processos + Brain.
#### 🏁 Definition of Done (DoD)
- [x] 12/12 OK; screenshots anexados; processos free; fase completa.

---

## 5. Coverage Validation
- [x] All PLAN tasks converted and mapped (S-01..VAL-02, 21/21).
- [x] All constraints mapped to explicit BDD scenarios (tabela PLAN §3 → BDD por ticket).
- [x] All tasks include failure mode validation (Scenario 2 em 21/21).
- [x] No circular dependencies in the graph (§3 mermaid acíclico; T0 = S-01/S-02 bloqueiam T1+ via BE-01).
- [x] No orphan tasks (todas conectadas; VAL-01 converge BE-11/BE-13/FE-04).
- [x] Sem código src (artefatos = PLAN + TASKS + spikes futuros; implementação delegada pós-aprovação).

## 6. Plan Feedback
- **Identified Issues**:
  - PLAN BE-05 assume extensão de `CompanyUserService` existente — se S-01 provar ausência, criar `CompanyUserLookupAdapter` com repository próprio (fallback registrado em SPIKE-S01).
  - PLAN §9 marca Outbox/Broker/Consumer N/A (ORG-004) — TASKS não gera tickets bulk/broker; qualquer pedido bulk vira RF futuro, não escopo V1.
  - G10 controller placement (Group vs Member controller) decidido em BE-09 durante implementação; contrato G10 congelado p/ FE-01.

## Tasks Gate (asserts/tasks-gate.md — 12/12)
- [x] Traceability 1:1 (21/21 PLAN→TASKS).
- [x] Metadata Enrichment (P0-P2 + Risk + Type + Depends em 21/21).
- [x] Layer-to-Folder Mapping (paths `organization/{api,impl,dbupdate,web/internal}` + `modules/groups` + `bootstrap`).
- [x] BDD Scenarios (Success + Failure + Edge em 21/21).
- [x] TDD Order (teste/impl esqueleto ANTES em 21/21).
- [x] Granularidade (<2h; BE-06 dividido em 5 microtasks).
- [x] Mermaid Graph (acíclico, sem órfãs).
- [x] Consistency Check (zero macro-tarefas inventadas; eventos N/A justificados).
- [x] DoD Per Task (21/21 com DoD explícita).
- [x] T0 bloqueia T1+ (S-01/S-02 → BE-01 → cadeia).
- [x] Caminho crítico (§7 PLAN refletido: spikes→scaffold→data→domain→interface→tests→VAL).
- [x] Sem código src / sem commit (docs-only).
