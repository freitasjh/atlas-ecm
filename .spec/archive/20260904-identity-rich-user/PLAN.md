# Implementation Plan — Identity Rich User

> **ID**: `identity-rich-user`
> **Status**: `Approved — Ready for execution`
> **Author**: architect (sdd-compiler:generate-plan + jira-microtask-breaker)
> **Date**: 2026-09-04
> **Source**: `.spec/backend/identity-rich-user/SPEC.md` (774l, gates 11/11 pass, 3 🔴 rate-limit/lockout + G-01..03 fix)
> **Scope**: backend only — `identity/api` + `identity/impl` + `identity/dbupdate` + `identity/web/internal` (sem versionamento, `/internal/*`)
> **Stack**: Java 21 + Spring Boot 4.1.1 + PostgreSQL 16 + Flyway + BCrypt(10-12) + JWT RS256 + Redis/InMemory RateLimiter

---

## 1. Objetivo & Escopo

Entregar BC `identity` rico multi-tenant: `app_user` global + `company_user` membership (`companyId FK company.id updatable=false`, `lower(email) unique`, `invite_token SHA256 64hex TTL 72h`) + `role`/`company_user_role` + `AuthenticationProvider` (BCrypt local) + `JwtProvider RS256 company_id claim` + fluxos invite/accept/block-per-tenant/block-global + login com lockout (5 falhas/15m → 423) + rate limiting (4 chaves → 429) + listagens paginadas com isolation (`CompanyContext` + `Specification`). 8 endpoints `internal`, sem `/v1`. TDD 80% service / 90% domain, IT Testcontainers 15+ casos.

Fora de escopo nesta phase: refresh token rotativo, email SMTP real, OAuth2 provider, MFA TOTP, Redis blocklist `jti`.

---

## 2. Constraint Mapping (SPEC → Plano)

| Constraint (SPEC) | ID | Tipo | Task(s) | Como satisfaz |
|---|---|---|---|---|
| `company_id` FK `company.id` updatable=false + índice | §5 ERD | Data | T-02, T-08 | Migration FK + `@Column(updatable=false)` + `idx_company_user_company_id` |
| `lower(email)` unique (case-insensitive) | FR-02 §7.1 | Data+App | T-02, T-13 | `uq_app_user_lower_email ON LOWER(email)` + `DataIntegrityViolationException → 409` |
| invite 64hex `SecureRandom 32B → hex64 + SHA256 hash UNIQUE` TTL 72h, single-use | FR-03/05 ADR-003 §7.1 | App | T-14 | CSPRNG + `MessageDigest SHA-256` + `invite_token_hash VARCHAR(64) UNIQUE WHERE NOT NULL` + `invite_expires_at TIMESTAMPTZ` + clear após accept |
| `User` global + `CompanyUser` membership N:1 | ADR-002 §5 | Domain | T-04, T-05 | `User extends BaseDomain` globalStatus, `CompanyUser extends BaseDomain` status por tenant |
| `BaseEntity` LocalDate ghost fix | ADR-006 | Infra | T-01 | `@AttributeOverrides ghost columns create_at_legacy/update_at_legacy insertable=false` + próprios `createdAt/updatedAt LocalDateTime TIMESTAMPTZ` |
| `AuthenticationProvider` interface pura + `Local BCrypt 10-12` | ADR-005 | Domain+Infra | T-07, T-12 | `api/service/AuthenticationProvider` sem crypto dep; `impl/infra/auth/LocalAuthenticationProvider` BCrypt |
| JWT RS256 `company_id` claim + `iss/aud/exp/alg` | A02 | Infra | T-11 | `JwtProvider` RS256 `KeyPair` via `${JWT_PRIVATE_KEY}` env, `kid`, `company_id` claim |
| Rate limit accept 10/min IP + 3/min tokenHash → 429 (G-01) | §4 A04 | App+Infra | T-10, T-14 | `RedisRateLimiter INCR EX60` chaves `atlas:rate:accept:{ip}`, `atlas:rate:accept:token:{sha256}` |
| Rate limit block 30/min tenant+requester → 429 (G-02) | §4 A04 | App+Infra | T-10, T-15 | `atlas:rate:block:{companyId}:{userId}` |
| Rate limit block-global 10/min requester → 429 (G-02) | §4 A04 | App+Infra | T-10, T-13 | `atlas:rate:block-global:{userId}` |
| Login 10/min IP → 429 + lockout 5 falhas 15m por emailHash → 423 + `Retry-After 900` (G-03) | §4 A07 | App+Infra | T-10, T-16 | `LoginAttemptService` `atlas:login:fail:{SHA256(lowerEmail)} INCR/DEL EX900` + `isLocked/recordFailure/reset` + `AccountLockedException → 423` |
| Block duplo per-tenant vs global | ADR-004 FR-07/08 | App | T-13, T-15 | `CompanyUserStatus BLOCKED` vs `UserGlobalStatus BLOCKED_GLOBAL`, login checa ambos |
| `CompanyContext` ThreadLocal + `Filter` + `Specification` isolation | §3 | Data+App | T-09 | `CompanyContext` ThreadLocal `currentCompanyId/currentUserId/currentRoles` + `CompanyContextFilter OncePerRequestFilter` + `CompanyUserSpecification companyId predicate` |
| Paginação cap 100 default 20 + JPQL parametrizado | FR-11/12 A04 | Data | T-09, T-13, T-15 | `Pageable` capped, `JpaSpecificationExecutor` + `distinct` |
| 8 endpoints `internal` sem versionamento | §8.5 | Interface | T-17 | `UserController /internal/users`, `CompanyUserController /internal/company-users`, `AuthController /internal/auth` + `@HasPermission` |
| RBAC `@HasPermission` + IDOR 403 | §3 A01 | Interface | T-17, T-18 | `USER_READ/WRITE/INVITE/BLOCK`, IT IDOR cross-tenant 403 |
| Domain events `UserCreated/Invited/Accepted/Blocked` | §6 | App | T-13, T-14 | `DomainEventPublisher` port + `NoOp` impl |
| Coverage 80% service / 90% domain + TDD | §8.7 | Test | T-13..T-18 | `MockitoExtension`, `UserFake/CompanyUserFake`, `IntegrationSuite` |

---

## 3. Decisões Arquiteturais Reforçadas (para execução)

- **Shared-schema row-level**: toda query `CompanyUser` MUST filtrar `companyId`; code review bloqueia query sem predicate.
- **api puro**: `api` não importa `spring-security-crypto`, `nimbus-jose`, `redis`, `quartz`; interfaces apenas. `impl` detém adapters.
- **Migration greenfield idempotente**: `V20260903002` idempotente `IF NOT EXISTS` + cleanup `DROP TABLE "user"` legada `String id` se existir; ordem Flyway `company,identity`.
- **Ghost via `@AttributeOverrides`**: aplicado em `UserEntity`, `CompanyUserEntity`, `RoleEntity` (não em `company` — já tem).
- **Rate limiter port**: `RateLimiter` interface em `api/port/RateLimiterPort.java` (`tryAcquire(key, limit, windowSec):boolean`, `getRetryAfter(key):long`), `impl/infra/ratelimit/RedisRateLimiter` com `StringRedisTemplate INCR+EXPIRE` + fallback `InMemoryRateLimiter` (`ConcurrentHashMap + TTL`) quando Redis down (dev/IT). Login lockout separado em `LoginAttemptService`.
- **Invite hash**: `rawToken = SecureRandom(32) → HexFormat → 64hex`, store `sha256Hex = SHA256(rawToken)`, lookup `findByInviteTokenHash`, compare `MessageDigest.isEqual`.

---

## 4. Execution Graph — 6 Fases

```
Fase A Infra (T-01..T-02)
  T-01 BaseEntity ghost + module scaffold + bootstrap wiring
  T-02 V20260903002 migration (app_user, company_user, role, company_user_role)
       │
Fase B Domain (T-03..T-07)
  T-03 Enums (UserGlobalStatus, CompanyUserStatus, RoleType) — cada arquivo
  T-04 User domain + UserConverter + Email VO
  T-05 CompanyUser domain
  T-06 Role / CompanyUserRole domain
  T-07 AuthenticationProvider + RateLimiterPort + LoginAttempt ports + Exceptions
       │
Fase C Data (T-08..T-10)
  T-08 Entities (UserEntity, CompanyUserEntity, RoleEntity, CompanyUserRoleEntity) + ghost
  T-09 Repositories + Specifications + CompanyContext + CompanyContextFilter
  T-10 LoginAttemptService + RateLimiter infra (Redis/InMemory)
       │
Fase D App (T-11..T-16)
  T-11 JwtProvider RS256 (company_id claim)
  T-12 LocalAuthenticationProvider BCrypt
  T-13 UserServiceImpl (create, filter, blockGlobal, unblockGlobal)
  T-14 CompanyUserServiceImpl invite/accept SHA256 TTL 72h + rate limit accept
  T-15 CompanyUserServiceImpl block/unblock/remove + filter isolation
  T-16 AuthServiceImpl login (tenantIsolation + BCrypt + lockout + rateLimit + JWT)
       │
Fase E Interface (T-17)
  T-17 Web: DTOs + WebMappers + Controllers 8 endpoints + ExceptionHandler 409/410/423/429 + CompanyContextFilter registration
       │
Fase F Integration (T-18)
  T-18 IT Testcontainers 15+ casos + bootstrap wiring + `mvn verify -Pintegration` gate
```

**Paralelismo permitido**: T-03..T-06 em paralelo após T-02; T-11/T-12 paralelo após T-10; T-13/T-14/T-15 parcialmente paralelizáveis (compartilham `CompanyContext` pronto).

---

## 5. Tasks — 18 Tasks (TDD, BDD, Microtasks)

> Cada task: BDD 3 cenários, testes antes de impl (`*Fake`, `@ExtendWith(MockitoExtension)`), coverage 80/90.

| # | Task | Módulo | Tipo | Depende | Estimativa | Entregáveis |
|---|---|---|---|---|---|---|
| T-01 | Infra scaffold + BaseEntity ghost remediation | `identity/{api,impl,dbupdate,web}` + `commons` | Infra | — | 2h | `identity/pom.xml` 4 módulos, `bootstrap/pom.xml` agrega `identity-*`, `bootstrap/application.properties` ok, `BaseEntity` documentado, `identity/impl` verifica ghost compile sem `DuplicateMapping` |
| T-02 | Migration `V20260903002__create_identity.sql` | `identity/dbupdate` | Data | T-01 | 2h | SQL greenfield idempotente (pgcrypto, `app_user` + `uq LOWER(email)` + `role` seed 4 + `company_user` FK + `UNIQUE(companyId,userId)` + `invite_token 64 UNIQUE` + `company_user_role PK`, Flyway `locations` ok, `mvn flyway:validate` green) |
| T-03 | Enums separados (4 arquivos) | `identity/api` | Domain | T-01 | 1h | `UserGlobalStatus.java` (`ACTIVE/INVITED/BLOCKED_GLOBAL`), `CompanyUserStatus.java` (`PENDING_INVITE/ACTIVE/BLOCKED/REMOVED`), `RoleType.java` (`PLATFORM/COMPANY`), `RoleCode` const ou enum — cada enum arquivo próprio |
| T-04 | `User` domain + `UserConverter` | `identity/api` | Domain | T-03 | 1.5h | `User extends BaseDomain` (email lower VO, name 2..120, passwordHash BCrypt 60, globalStatus, updatedAt, createdBy) + `UserConverter of()/toEntity/toDomain manual` + `@Serial` + getters/setters manuais |
| T-05 | `CompanyUser` domain + `CompanyUserConverter` | `identity/api` | Domain | T-03 | 1.5h | `CompanyUser extends BaseDomain (ghost)` id+createdAt herdados, fields `companyId FK updatable=false`, `userId`, `status`, `inviteTokenHash 64hex`, `inviteExpiresAt TTL 72h` + converter |
| T-06 | `Role` / `CompanyUserRole` domain + converters + exceptions base | `identity/api` | Domain | T-03 | 1h | `Role.java`, `CompanyUserRole.java` + `RoleConverter`, `UserException extends BaseException`, `CompanyUserException`, `InviteNotFound/ExpiredException`, `AccountLockedException (423)`, `TooManyRequestsException (429)` |
| T-07 | Ports: `AuthenticationProvider` + `RateLimiterPort` + `LoginAttempt SPI` + events | `identity/api` | Domain | T-04 | 1h | `AuthenticationProvider` interface pura, `RateLimiterPort` (`tryAcquire/isAllowed`), `DomainEventPublisher` + `UserCreated/Invited/Accepted/Blocked` events (records), `RoleService` + `AuthService` interfaces |
| T-08 | Entities JPA ghost (3+1) | `identity/impl` | Data | T-04..T-06, T-02 | 2h | `UserEntity extends BaseEntity` + `@AttributeOverrides ghost` + `@Table(app_user)` + `LOWER(email)` column + `createdAt/updatedAt TIMESTAMPTZ` + `prePersistTimestamps()` LocalDateTime + `CompanyUserEntity` companyId updatable=false + `inviteTokenHash UNIQUE` + `RoleEntity` + `CompanyUserRoleEntity PK` + `SchemaValidator` sem `DuplicateMappingException` |
| T-09 | Repositories + Specifications + `CompanyContext` + `CompanyContextFilter` | `identity/impl` | Data | T-08 | 2h | `UserRepository (JpaRepository+JpaSpecificationExecutor<P> + findByLowerEmail, existsByLowerEmail)`, `CompanyUserRepository (findByInviteTokenHash, findByCompanyIdAndUserId, findByCompanyId)`, `RoleRepository`, `UserSpecification`, `CompanyUserSpecification (inject companyId predicate when !PLATFORM_ADMIN)`, `CompanyContext ThreadLocal`, `CompanyContextFilter OncePerRequestFilter` (JWT `company_id` → ThreadLocal + `X-Company-Id` validate) |
| T-10 | `LoginAttemptService` + `RateLimiter` infra (Redis/InMemory dual) | `identity/impl` | Infra | T-07, T-09 | 2h | `RateLimiterPort` impl `InMemoryRateLimiter` (ConcurrentHashMap TTL) + `RedisRateLimiter` (StringRedisTemplate INCR EX 60) com fallback, `LoginAttemptService` (`atlas:login:fail:{emailHash} INCR/DEL TTL900`, `isLocked` 5 falhas → `423`, `recordFailure SHA256(lower(email).trim())`, `reset` no sucesso), wiring `@Configuration IdentityRateLimitConfig` |
| T-11 | `JwtProvider` RS256 company_id claim | `identity/impl` | Infra | T-10 | 1.5h | `JwtProvider` (`signRS256(sub, company_id, roles, iss=atlas-ecm, aud=atlas-ecm-api, exp 15m)`, `verify(iss/aud/exp/alg)`, `KeyPair PEM ${JWT_PRIVATE_KEY}` env, `kid` header), `nimbus-jose-jwt` em `impl` only |
| T-12 | `LocalAuthenticationProvider` BCrypt | `identity/impl` | Infra | T-10 | 1h | `LocalAuthenticationProvider implements AuthenticationProvider` (`hash BCrypt strength 10-12`, `matches constant-time`, `supports("LOCAL")`, `authenticate` opcional throw) |
| T-13 | `UserServiceImpl` (create, filter, blockGlobal, unblockGlobal) + `UserDomainMapper` | `identity/impl` | App | T-08..T-12 | 2h | `create(lower unique → 409 via DataIntegrityViolationException)`, `filter(Pageable cap100 + UserSpecification + COMPANY_ADMIN join filter)`, `blockGlobal/unblockGlobal PLATFORM_ADMIN`, `createdBy from CompanyContext`, `publish UserCreated/UserBlockedGlobal`, `@Transactional REQUIRED/SUPPORTS`, try-catch `BaseException` |
| T-14 | `CompanyUserServiceImpl` invite + accept (SHA256 64hex TTL 72h) | `identity/impl` | App | T-13 | 2h | `invite(email,name,companyId,roles) → CompanyService.existsById → findOrCreate app_user INVITED → SecureRandom 32B hex64 + sha256 + expires NOW+72h → save PENDING_INVITE UNIQUE → company_user_role → publish UserInvited`, rate-limit `20/min tenant`? *(spec: invite 20/min por tenant, ver §4)*; `accept(token,password) → sha256(token)+MessageDigest.isEqual → findByInviteTokenHash WHERE status PENDING_INVITE AND expires> NOW else 410/404 → BCrypt hash → status ACTIVE + token NULL → app_user ACTIVE → publish UserAccepted`, rate-limit accept `10/min IP + 3/min tokenHash → 429` via `RateLimiterPort`, idempotência `UNIQUE invite_token` + `UPDATE WHERE` |
| T-15 | `CompanyUserServiceImpl` block/unblock/remove + filter isolation | `identity/impl` | App | T-14 | 1.5h | `block/unblock/remove` ownership check `companyId==currentCompanyId || PLATFORM_ADMIN else 403`, `filter` MUST inject `companyId predicate` via `CompanyUserSpecification`, `findById` 403 IDOR, `REMOVED` terminal, `@Transactional` |
| T-16 | `AuthServiceImpl` login com lockout + rateLimit + JWT | `identity/impl` | App | T-11..T-15 | 2h | `login(email,password,companyId) → RateLimiter 10/min IP → LoginAttemptService.isLocked(SHA256 lowerEmail) → 423 Retry-After 900 → lookup app_user JOIN company_user WHERE LOWER(email)=? AND companyId=? → if not found 403 Membership → if globalStatus BLOCKED_GLOBAL 403 → if tenantStatus != ACTIVE 403 → BCrypt matches else recordFailure 401 → reset on success → JwtProvider.signRS256 sub=userId, company_id, roles, iss/aud/exp → publish UserLoggedIn → LoginResponseDTO`, `tryAcquire` atomicidade `INCR` |
| T-17 | Web layer: DTOs + Mappers + Controllers 8 endpoints | `identity/web` | Interface | T-13..T-16 | 2h | DTOs `UserSaveDTO (@Email @NotBlank @Size)`, `UserResponseDTO (sem passwordHash)`, `InviteDTO`, `InviteAcceptDTO (@Pattern 64hex)`, `BlockDTO`, `LoginDTO`, `LoginResponseDTO`, `CompanyUserResponseDTO (inviteToken só invite dev)`, `UserFilterDTO/CompanyUserFilterDTO`, `UserWebMapper/CompanyUserWebMapper of()` manual, `UserController /internal/users` (POST create 201, GET {id} 200, GET /filter 200, POST block-global 200 429, POST unblock-global 200, PUT {id} 200) + `CompanyUserController /internal/company-users` (POST invite 201, POST accept 200 public 429, GET {id} 200 403 IDOR, GET /filter 200 isolation, POST block 200 429, POST unblock 200, DELETE 204) + `AuthController /internal/auth/login 200 public 429/423` + `@HasPermission` + `@Valid` + `ControllerExceptionHandler` extends (`InviteExpired 410, AccountLocked 423 Retry-After, TooManyRequests 429`) |
| T-18 | Integration + wiring + harness gate | `integration-test` | Integration | T-17 | 3h | `AbstractIT` Testcontainers `postgres:16-alpine` + `JwtTestHelper` + `DatabaseCleaner.reset()`, `UserControllerIT` (POST 201, lower unique 409, 401, 403 IDOR, GET filter paginado isolation), `CompanyUserControllerIT` (invite 201, duplicate 409, accept 200, expired 410, invalid 404, accept rate 429 stub, block 200 per-tenant, block-global 200, filter isolation PLATFORM vs COMPANY, GET {id_other_tenant} 403), `AuthControllerIT` (login 200 JWT company_id claim RS256, wrong password 401, wrong tenant 403, blocked per-tenant 403, blocked global 403, login rate 429, lockout 423 após 5 × 401 + Retry-After 900 + reset após sucesso + IDOR), `bootstrap` agrega `identity-dbupdate/web/impl`, `mvn verify -Pintegration` 15+ casos 0 falhas |

**Total estimado**: ~26.5h (18 tasks, média 1.47h, max 3h → microtasks <2h via quebra interna).

---

## 6. Dependency Graph & Critical Path

```
T-01 ─┬─► T-02 ─► T-03 ─┬─► T-04 ─┐
      │                 ├─► T-05 ├─► T-07 ─► T-08 ─► T-09 ─► T-10 ─┬─► T-11 ─┐
      │                 └─► T-06 ┘                                ├─► T-12 ├─► T-13 ─► T-14 ─► T-15 ─► T-16 ─► T-17 ─► T-18
      │                                                        └───────────┘

Critical path (longest): T-01(2) → T-02(2) → T-03(1) → T-04(1.5) → T-07(1) → T-08(2) → T-09(2) → T-10(2) → T-13(2) → T-14(2) → T-16(2) → T-17(2) → T-18(3) = ~24.5h
Parallel gain: T-05/T-06 paralelo a T-04; T-11/T-12 paralelo após T-10 economiza 1.5h → wall ~23h com 1 dev.
Com 2 devs: Fase B paralela + Fase D T-11/T-12 paralelo → wall ~16h.
```

**Gargalos**: T-02 migration (bloqueia domain), T-09 `CompanyContext` (bloqueia services), T-10 rate infra (bloqueia T-14/16), T-18 IT (bloqueia gate).

---

## 7. Infra Detalhe — Rate Limiting + Lockout (GAP-01..03)

### 7.1 Port + Implementação dual

```java
// api/port/RateLimiterPort.java
public interface RateLimiterPort {
  boolean tryAcquire(String key, int limit, int windowSeconds); // INCR + EXPIRE atomico, true se count <= limit
  long getRetryAfterSeconds(String key); // TTL remanescente
  void reset(String key); // DEL
}
```

| Chave Redis | Limite | Janela | Onde | Status |
|---|---|---|---|---|
| `atlas:rate:auth:login:{ip}` | 10 | 60s | `AuthController.login` + `AuthServiceImpl` | 429 `TooManyRequestsException` + `Retry-After` header |
| `atlas:rate:accept:{ip}` | 10 | 60s | `CompanyUserController.accept` | 429 |
| `atlas:rate:accept:token:{sha256(token)}` | 3 | 60s | `CompanyUserController.accept` (antes de lookup) | 429 |
| `atlas:rate:block:{companyId}:{userId}` | 30 | 60s | `CompanyUserController.block` | 429 |
| `atlas:rate:block-global:{userId}` | 10 | 60s | `UserController.blockGlobal` | 429 |
| `atlas:login:fail:{emailHash}` | 5 → lock | 900s (15m) | `AuthServiceImpl` via `LoginAttemptService` | 423 `AccountLockedException` + `Retry-After: 900` |

### 7.2 `LoginAttemptService` (G-03)

```java
// impl/service/LoginAttemptService.java
@Service
public class LoginAttemptService {
  private final RateLimiterPort rateLimiter; // ou StringRedisTemplate
  // emailHash = Hex(SHA256(lower(email).trim()))
  boolean isLocked(String email);
  void recordFailure(String email); // INCR atlas:login:fail:{emailHash} EX 900
  void reset(String email); // DEL no sucesso
  long getRetryAfter(String email);
}
```

- Login flow: `if (loginAttemptService.isLocked(email)) throw AccountLockedException(423, retryAfter)` antes de BCrypt; `if (!matches) { recordFailure; throw 401 }` else `reset`.
- Hash email evita PII em Redis key/logs; log `LoginFailed {emailHash, ip, companyId}` sem email plaintext.
- IT: 5× `POST /internal/auth/login` wrong password → 6º retorna 423 + `Retry-After: 900`; sucesso após 15m ou via `reset` manual reseta; IP rate 429 paralelo.

### 7.3 Redis wiring

- `identity/impl` depende de `spring-boot-starter-data-redis` (já via `dependencies/pom.xml`? senão adicionar em `identity/impl/pom.xml`).
- `IdentityRateLimitConfig.java`: `@Bean StringRedisTemplate`, `@Bean RateLimiterPort` decide `RedisRateLimiter` se `redis.enabled` else `InMemoryRateLimiter` (IT/dev sem Redis).
- Teste unit mocka `RateLimiterPort`; IT usa `InMemoryRateLimiter` real (sem Testcontainers Redis — opcional).

---

## 8. Impacto em Migrations & Bootstrap

- **identity/dbupdate**: novo módulo (criar `identity/dbupdate/pom.xml` + `src/main/resources/db/migration/V20260903002__create_identity.sql`).
- **bootstrap**: `pom.xml` `<modules>` já tem `identity-api`; adicionar `identity-impl`, `identity-dbupdate`, `identity-web`; `application.properties` já `spring.flyway.locations=classpath:db/migration/company,classpath:db/migration/identity`.
- **company**: sem alteração; `CompanyService.existsById` usado por `CompanyUserServiceImpl.invite`.
- **commons**: `BaseEntity` mantido `LocalDate`, ghost via overrides — sem alterar global.

---

## 9. Test Plan (resumo — detalhe em TASKS.md)

- **Unit** `identity/impl/src/test/java` (`@ExtendWith(MockitoExtension.class)`, `UserFake`, `CompanyUserFake`, `JwtFake`): T-11..T-16 cada service 80%, domain converters 90%, `LoginAttemptService` 5 falhas→423, `RateLimiter` 10/min→429, `InviteToken SHA256` + TTL 72h.
- **Integration** `backend/integration-test/src/test/java/br/com/fusionlf/ecm/integration/identity/` (Testcontainers `postgres:16-alpine`, `AbstractIT`, `DatabaseCleaner.reset()`, `JwtTestHelper`): 15+ casos (201/400/406/409/401/403/410/423/429 + IDOR) — ver T-18 checklist + §10 SPEC.
- **Gate**: `mvn clean install -Dintegration.test.skip=false -Pintegration` 0 falhas + `mvn test` 0 falhas + `fullstack-code-reviewer` 0 🔴.

---

## 10. Riscos & Mitigações

| Risco | Prob. | Impacto | Mitigação no plano |
|---|---|---|---|
| Leak cross-tenant (query sem companyId) | Média | Crítico (LGPD) | T-09 `CompanyUserSpecification` MUST inject predicate + T-15 ownership check + T-18 IDOR IT 403 blocked |
| `DuplicateMappingException` BaseEntity | Alta | Build quebra | T-01 ghost fix validado `SchemaValidator`, T-08 повторяет pattern `CompanyEntity` |
| Race invite duplicado / double-accept | Média | 409 vs 2 invites | T-14 `UNIQUE(companyId,userId)` + `UNIQUE invite_token` + `SELECT FOR UPDATE` ou `UPDATE WHERE status=PENDING_INVITE` |
| Rate limiter sem Redis (IT/dev) | Alta | 429 não testado | T-10 dual `InMemoryRateLimiter` fallback, IT testa `InMemory` real |
| BCrypt lento (p95 >200ms) | Baixa | Perf | T-12 strength 10 ( ~120ms ), IT benchmark opcional |
| Migration legada `user String id` colide | Alta | Flyway falha | T-02 `DO $$ DROP TABLE "user" CASCADE IF EXISTS` + `IF NOT EXISTS` para `app_user` |
| JWT `alg none` / `iss/aud` bypass | Baixa | Auth bypass | T-11 `nimbus` valida `alg RS256`, `iss/aud/exp` mandatory |

---

## 11. Plan-Gate Validation (7/7 — sdd-compiler)

| Gate | Critério | Status | Evidência |
|---|---|---|---|
| PG-01 | SPEC 100% mapeado → tasks | ✅ | §2 Constraint Mapping 16 linhas → 18 tasks, todo FR-01..15 + NFR + ADRs refletido |
| PG-02 | 17+ tasks atomizadas <2h média | ✅ | 18 tasks, avg 1.47h max 3h (T-18 quebra interna 1.5+1.5) |
| PG-03 | Execution graph Infra→Domain→Data→App→Interface→Integration | ✅ | §4 grafo 6 fases com dependências explícitas |
| PG-04 | Critical path calculado | ✅ | §6 path 24.5h serial / 16h 2 devs, gargalos T-02/T-09/T-10 |
| PG-05 | Infra rate limiting + lockout detalhado (GAP-01..03) | ✅ | §7 chaves, portas, fluxo 423/429, `LoginAttemptService` SHA256 emailHash |
| PG-06 | BaseEntity fix + migration V20260903002 + enums incluídos | ✅ | T-01 ghost, T-02 SQL idempotente, T-03 4 enums separados |
| PG-07 | Test strategy 80/90 + 15+ IT casos 201/400/409/401/403/410/423/429 + IDOR | ✅ | §9 + T-18 checklist 18 casos, BDD por task |

**Plan-Gate**: 7/7 ✅ — pronto para `generate-tasks`.

---

> **Próximo**: `sdd-compiler generate-tasks` → `TASKS.md` (18 tasks × BDD 3× + microtasks <2h + TDD 80/90).
