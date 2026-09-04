# TASKS — Identity Rich User (TDD, BDD 3× por task, 80/90 coverage)

> **ID**: `identity-rich-user`
> **Source**: `SPEC.md` (774l) + `PLAN.md` (18 tasks, 6 fases)
> **Method**: TDD — teste antes da impl; cada task BDD 3 cenários (Given/When/Then); microtasks <2h; estimates wall 26.5h
> **Gates**: tasks-gate 10/10 + harness `mvn clean install -Dintegration.test.skip=false -Pintegration`

---

## Legenda

- `BDD-01..03`: cenários Given/When/Then por task (happy + erro + edge/borda)
- `MT-`: microtasks jira-breaker (<2h, 1 arquivo ou 1 concern)
- `AC`: acceptance criteria (checkbox)
- `Tests`: o que testar (unit vs IT)
- `Share`: shared kernel / dep

---

### T-01 — Infra scaffold + BaseEntity ghost remediation

**Objective**: Criar esqueleto `identity` 4 módulos e curar `BaseEntity` LocalDate ghost sem quebrar `company`.

**BDD**
- **BDD-01** Given `identity` só tem `api`, When scaffold `impl/dbupdate/web` + `bootstrap` agrega, Then `mvn compile -pl identity/impl -am` succeeds sem `ClassNotFound`.
- **BDD-02** Given `BaseEntity` com `LocalDate createAt`, When `UserEntity extends BaseEntity` + `@AttributeOverrides(ghost)`, Then `SchemaValidator` não lança `DuplicateMappingException`.
- **BDD-03** Given `bootstrap/application.properties` `spring.flyway.locations=classpath:db/migration/company,classpath:db/migration/identity`, When `mvn spring-boot:run -pl bootstrap` dry, Then Flyway valida duas locations.

**Microtasks (jira-breaker)**
- MT-01.1 Criar `identity/impl/pom.xml` + `identity/dbupdate/pom.xml` + `identity/web/pom.xml` (deps `commons-api/impl`, `spring-boot-starter-data-jpa`, `spring-security-crypto`, `nimbus-jose-jwt`, `data-redis` optional) — 30m
- MT-01.2 Criar `identity/impl/src/main/java/.../impl/.gitkeep` + `identity/web/src/main/java/.../web/internal/.gitkeep` + `identity/dbupdate/src/main/resources/db/migration/.gitkeep` — 15m
- MT-01.3 Atualizar `identity/pom.xml` `<modules>api,impl,dbupdate,web</modules>` + `backend/pom.xml` nada (already `identity`) + `bootstrap/pom.xml` add `identity-impl,dbupdate,web` — 20m
- MT-01.4 Verificar `CompanyEntity` ghost pattern compila + copiar doc para `identity` README interno — 20m
- MT-01.5 `mvn clean install -pl identity/impl -am -DskipTests` gate — 15m

**AC**
- [ ] `identity/{impl,dbupdate,web}/pom.xml` existem
- [ ] `bootstrap` agrega 3 novos arts
- [ ] `mvn compile -pl identity/impl -am` 0 erros
- [ ] Ghost pattern documentado em `impl/entity/README.md` stub

**Tests**: compile gate (não unit ainda).

---

### T-02 — Migration `V20260903002__create_identity.sql`

**Objective**: Flyway greenfield idempotente com `pgcrypto`, `app_user LOWER(email)`, `role` seed 4, `company_user` FK + uniques, `company_user_role` PK.

**BDD**
- **BDD-01** Given DB vazio com `company` migrada, When apply `V20260903002`, Then 4 tabelas criadas + índices + FK `company_user.company_id → company.id RESTRICT`.
- **BDD-02** Given tabela legada `"user" (String id)` existe (dev), When migration roda, Then `DO $$ DROP TABLE "user"` executa + `app_user` cria sem erro.
- **BDD-03** Given `role` seed já existe, When re-apply (dev `clean`), Then `ON CONFLICT (code) DO NOTHING` idempotente, `pgcrypto` `IF NOT EXISTS`.

**Microtasks**
- MT-02.1 Criar `identity/dbupdate/src/main/resources/db/migration/V20260903002__create_identity.sql` a partir do SPEC §5 canônico (§5 ERD) — 45m
- MT-02.2 Validar `IF NOT EXISTS` em todas `CREATE TABLE/INDEX` + `WHERE invite_token_hash IS NOT NULL` partial unique + `CHECK` constraints — 20m
- MT-02.3 `mvn flyway:validate -pl bootstrap -am` + `docker compose up -d postgresql` + `mvn spring-boot:run -pl bootstrap` smoke (log Flyway 2 migrations) — 30m
- MT-02.4 `psql \d app_user` + `\d company_user` + `SELECT * FROM role` 4 rows — 20m

**AC**
- [ ] `V20260903002` existe em `identity/dbupdate`
- [ ] `app_user` com `uq_app_user_lower_email ON LOWER(email)`, `global_status CHECK`
- [ ] `company_user` com `UNIQUE(company_id,userId)`, `invite_token 64 UNIQUE`, FK
- [ ] `role` 4 rows seed, `company_user_role PK`
- [ ] `mvn flyway:validate` pass

**Tests**: Flyway smoke (integração futura valida via `AbstractIT`).

---

### T-03 — Enums separados (4 arquivos, nunca inline)

**Objective**: Cada enum arquivo próprio (`api/domain`), `EnumType.STRING`.

**BDD**
- **BDD-01** Given `UserGlobalStatus.java`, When `UserGlobalStatus.valueOf("ACTIVE")`, Then returns `ACTIVE` (3 vals).
- **BDD-02** Given `CompanyUserStatus.java` 4 vals, When `CompanyUserStatus.valueOf("PENDING_INVITE")`, Then ok.
- **BDD-03** Given `RoleType.java` + role codes const, When `RoleType.PLATFORM` vs `COMPANY`, Then distinct.

**Microtasks**
- MT-03.1 Criar `identity/api/src/main/java/br/com/fusionlf/ecm/identity/api/domain/UserGlobalStatus.java` (`ACTIVE,INVITED,BLOCKED_GLOBAL`) — 10m
- MT-03.2 Criar `CompanyUserStatus.java` (`PENDING_INVITE,ACTIVE,BLOCKED,REMOVED`) — 10m
- MT-03.3 Criar `RoleType.java` (`PLATFORM,COMPANY`) + `RoleCode` const ou enum `PLATFORM_ADMIN/PLATFORM_SUPPORT/COMPANY_ADMIN/COMPANY_MEMBER` — 15m
- MT-03.4 `mvn test -pl identity/api -am` (ainda sem tests, compile) — 10m

**AC**
- [ ] 3-4 arquivos enum separados, cada `public enum`
- [ ] `EnumType.STRING` uso documentado em entities (T-08)
- [ ] `@Serial` não necessário em enum

**Tests**: compile.

---

### T-04 — `User` domain + `UserConverter`

**Objective**: `User extends BaseDomain` rico, `Email` VO `lower`, `UserConverter` manual.

**BDD**
- **BDD-01** Given `UserFake.fake()` com `email "Test@Example.COM "`, When `UserConverter.toEntity(domain)`, Then `entity.email == "test@example.com"` lower trim.
- **BDD-02** Given `User` com `name "A"` (1 char), When `UserService.create` valida, Then `DomainException` 400 (VO invariant).
- **BDD-03** Given `User` com `passwordHash null`, When `toDomain(entity null hash)`, Then `null` safe (future invite `INVITED` sem password).

**Microtasks**
- MT-04.1 Criar `identity/api/src/main/java/.../domain/User.java extends BaseDomain` (fields: `Email email`, `String name`, `String passwordHash`, `UserGlobalStatus globalStatus`, `LocalDateTime updatedAt`, `UUID createdBy`, getters/setters manuais, `@Serial`) — 40m
- MT-04.2 Criar `identity/api/src/main/java/.../converter/UserConverter.java` (`private ctor`, `static of()`, `toEntity(domain)`, `toDomain(entity)`, `Email.of lower trim`) — 30m
- MT-04.3 Criar `identity/api/src/test/java/.../fake/UserFake.java` (`fake()`, `fakeEntity()`, `fakeSaveDTO()`) — 20m

**AC**
- [ ] `User extends BaseDomain` (id + createdAt herdado)
- [ ] `UserConverter` manual, sem MapStruct
- [ ] `Email` lower invariant
- [ ] Fake helpers para unit

**Tests**: `UserConverterTest` (unit, 90% domain: `whenToDomain_thenLowerEmail`, `whenToEntity_thenBCryptHashPreserved`, `whenName1Char_thenThrow`).

---

### T-05 — `CompanyUser` domain + converter

**Objective**: `CompanyUser extends BaseDomain` ghost, `companyId updatable=false`, `inviteTokenHash 64hex`.

**BDD**
- **BDD-01** Given `CompanyUser` com `companyId=null`, When validate, Then `DomainException` (FK required).
- **BDD-02** Given `CompanyUser` `PENDING_INVITE` com `inviteTokenHash "abc"` (3 chars), When converter valida, Then `InviteToken 64hex` fails 400.
- **BDD-03** Given `CompanyUser` `ACTIVE` após accept, When `inviteTokenHash` still set, Then invariant `ACTIVE → token NULL` violation caught.

**Microtasks**
- MT-05.1 Criar `CompanyUser.java extends BaseDomain` (fields `UUID companyId`, `UUID userId`, `CompanyUserStatus status`, `String inviteTokenHash`, `LocalDateTime inviteExpiresAt`, getters/setters, `@Serial`) — 30m
- MT-05.2 Criar `CompanyUserConverter.java` manual — 20m
- MT-05.3 `CompanyUserFake.fakePendingInvite()` (token 64hex + NOW+72h), `fakeActive()` — 20m

**AC**
- [ ] `CompanyUser` extends `BaseDomain`
- [ ] `companyId` updatable=false anotado em entity (T-08) mas domain doc
- [ ] Converter handles `inviteTokenHash` nullable

**Tests**: `CompanyUserConverterTest` 90%.

---

### T-06 — `Role` / `CompanyUserRole` domain + exceptions

**Objective**: `Role` + `CompanyUserRole` N:N + exception hierarchy 401/403/404/409/410/423/429.

**BDD**
- **BDD-01** Given `Role` code `COMPANY_ADMIN` type `COMPANY`, When `RoleConverter.toDomain`, Then `code` preserved.
- **BDD-02** Given `CompanyUserRole` with `companyUserId==null`, When save, Then `DataIntegrityViolation` (PK).
- **BDD-03** Given `InviteExpiredException`, When `ControllerExceptionHandler` handles, Then 410 `InviteExpired` body.

**Microtasks**
- MT-06.1 Criar `Role.java implements Serializable` (id, code, type, description), `CompanyUserRole.java` (companyUserId, roleId, assignedAt) — 20m
- MT-06.2 Criar `RoleConverter`, `CompanyUserRoleConverter` — 15m
- MT-06.3 Criar exceptions: `UserException extends BaseException`, `UserNotFound (404)`, `UserConflict (409)`, `CompanyUserNotFound (404)`, `CompanyUserConflict (409)`, `InviteNotFound (404)`, `InviteExpired (410)`, `TenantMembershipNotFound (403)`, `TenantBlocked (403)`, `GloballyBlocked (403)`, `AccountLocked (423)`, `TooManyRequests (429)` — 30m
- MT-06.4 Criar `RoleFake` — 10m

**AC**
- [ ] `Role`/`CompanyUserRole` domains + converters
- [ ] Exception hierarchy com `httpStatus` custom via `BaseException`
- [ ] 410/423/429 mapeados no handler (T-17)

**Tests**: `RoleConverterTest` + `ExceptionHttpStatusTest`.

---

### T-07 — Ports: `AuthenticationProvider` + `RateLimiterPort` + events

**Objective**: `api` puro — interfaces sem infra import, eventos in-memory.

**BDD**
- **BDD-01** Given `AuthenticationProvider` mock, When `AuthService.login` calls `hash("secret")`, Then `BCrypt $2a$` returned (mocked).
- **BDD-02** Given `RateLimiterPort.tryAcquire("k",10,60)` returns false (limit hit), When controller checks, Then 429.
- **BDD-03** Given `DomainEventPublisher.publish(UserCreatedEvent)`, When NoOp impl, Then no exception, log only.

**Microtasks**
- MT-07.1 Criar `identity/api/src/main/java/.../service/AuthenticationProvider.java` (methods `hash`, `matches`, `supports`, optional `authenticate`) — 15m
- MT-07.2 Criar `RateLimiterPort.java` (`tryAcquire`, `getRetryAfter`, `reset`) + `DomainEventPublisher.java` (`publish(DomainEvent)`) + event records `UserCreatedEvent`, `UserInvitedEvent`, `UserAcceptedEvent`, `CompanyUserBlockedEvent`, `UserBlockedGlobalEvent`, `UserLoggedInEvent` — 30m
- MT-07.3 Criar `UserService.java`, `CompanyUserService.java` (invite/accept/block/unblock/findById/filter), `AuthService.java` (login), `RoleService.java` — 20m
- MT-07.4 Criar `UserFilter.java`, `CompanyUserFilter.java` (POJOs page param) — 15m

**AC**
- [ ] `api` sem import `org.springframework.security.crypto`, `nimbus`, `redis`
- [ ] `RateLimiterPort` pure, `AuthenticationProvider` pure
- [ ] Events com `DomainEvent` marker + `occurredAt Instant`

**Tests**: compile + interface mock test.

---

### T-08 — Entities JPA ghost (3+1)

**Objective**: `UserEntity`, `CompanyUserEntity`, `RoleEntity`, `CompanyUserRoleEntity` com ghost + TIMESTAMPTZ.

**BDD**
- **BDD-01** Given `UserEntity` with `email "A@B.C"` + `globalStatus ACTIVE`, When `entityManager.persist`, Then row inserted, `createdAt LocalDateTime` not `LocalDate`, ghost `create_at_legacy` `insertable=false` sem `DuplicateMapping`.
- **BDD-02** Given `CompanyUserEntity companyId` update attempt, When `save` with new `companyId`, Then DB `updatable=false` ignores (service should not allow).
- **BDD-03** Given `CompanyUserEntity inviteTokenHash "g!!!nothex"`, When persist, Then `CHECK invite_token_hash ~ ^[a-f0-9]{64}$` fails.

**Microtasks**
- MT-08.1 Criar `UserEntity extends BaseEntity` + `@AttributeOverrides(ghost)` + `@Table(app_user)` + `@Column(email)` + `@Enumerated(STRING) globalStatus` + `@Column(created_at TIMESTAMPTZ)` + `prePersistTimestamps()` + `createdBy UUID` — 40m
- MT-08.2 Criar `CompanyUserEntity` + ghost + `@Table(company_user)` + `companyId @Column(updatable=false) UUID` + `userId FK` + `status STRING` + `inviteTokenHash UNIQUE` + `inviteExpiresAt TIMESTAMPTZ` + `createdAt/updatedAt` — 40m
- MT-08.3 Criar `RoleEntity` + `CompanyUserRoleEntity` (`@IdClass` ou `@EmbeddedId` ou 2 `@Id`) — 20m
- MT-08.4 Criar `UserDomainMapper` (api `UserConverter` bridge em `impl/mapper`) OU atualizar `UserConverter` para entity mapping — 20m

**AC**
- [ ] 4 entities extend `BaseEntity` + ghost
- [ ] `TIMESTAMPTZ` columns + `LocalDateTime.now()` prePersist
- [ ] `@Table` names = migration
- [ ] No `DuplicateMappingException`

**Tests**: `SchemaValidatorTest` (IT smoke: `entityManagerFactory` boots).

---

### T-09 — Repositories + Specifications + CompanyContext + Filter

**Objective**: Isolation data layer + `CompanyContext` ThreadLocal.

**BDD**
- **BDD-01** Given `COMPANY_ADMIN tenant A` JWT, When `CompanyUserRepository.filter` com `CompanyUserSpecification` sem `companyId` param, Then predicate `WHERE company_id = A` injected (não vê tenant B).
- **BDD-02** Given `PLATFORM_ADMIN`, When same filter, Then `WHERE company_id` not injected (vê todos).
- **BDD-03** Given `GET /internal/company-users/{id_B}` with `CompanyContext tenant A`, When `CompanyUserService.findById`, Then 403 `TenantAccessDenied` (IDOR).

**Microtasks**
- MT-09.1 Criar `UserRepository extends JpaRepository<UserEntity,UUID> + JpaSpecificationExecutor` + `findByEmailLower(String lower)`, `existsByEmailLower`, `@Query LOWER(email)` — 30m
- MT-09.2 Criar `CompanyUserRepository` + `findByInviteTokenHash(String hash)`, `findByCompanyIdAndUserId`, `RoleRepository` — 20m
- MT-09.3 Criar `UserSpecification` + `CompanyUserSpecification` (`createFilter` + `companyId predicate` when `!CompanyContext.isPlatformAdmin()`) — 30m
- MT-09.4 Criar `CompanyContext.java` ThreadLocal (`currentCompanyId`, `currentUserId`, `currentRoles`, `isPlatformAdmin()`, `clear()`) + `CompanyContextFilter extends OncePerRequestFilter` (extract JWT `company_id` claim + `Authorization Bearer`, validate header `X-Company-Id` vs JWT) + `SecurityConfig` register filter — 40m

**AC**
- [ ] `CompanyUserSpecification` MUST filter `companyId`
- [ ] `CompanyContextFilter` before `UsernamePasswordAuthenticationFilter`
- [ ] `existsByLowerEmail` case-insensitive

**Tests**: `UserRepositoryTest` (DataJpaTest Testcontainers), `CompanyUserSpecificationTest`, `CompanyContextFilterTest` (MockMvc).

---

### T-10 — `LoginAttemptService` + `RateLimiter` infra (dual InMemory/Redis)

**Objective**: `atlas:login:fail:{emailHash}` 5×15m → 423 + 4 rate keys → 429, fallback sem Redis.

**BDD**
- **BDD-01** Given `email "test@example.com"` 5 falhas, When `LoginAttemptService.isLocked(email)` after 5 `recordFailure`, Then true + `getRetryAfter` ≈900.
- **BDD-02** Given `RateLimiterPort.tryAcquire("atlas:rate:accept:{ip}",10,60)` 11º call, When try, Then false → controller 429.
- **BDD-03** Given `login` success after 3 falhas, When `reset(email)` called, Then counter DEL, `isLocked` false.

**Microtasks**
- MT-10.1 Criar `RateLimiterPort` impl `InMemoryRateLimiter` (`ConcurrentHashMap<String, Deque<Instant>>` + `synchronized` + TTL prune) — 40m
- MT-10.2 Criar `RedisRateLimiter implements RateLimiterPort` (`StringRedisTemplate opsForValue INCR + EXPIRE`), conditional `@ConditionalOnProperty(redis.enabled=true)` fallback to InMemory — 30m
- MT-10.3 Criar `LoginAttemptService` (`emailHash = Hex(SHA256(lower(trim(email))))`, `INCR atlas:login:fail:{hash} EX900`, `isLocked count>=5`, `reset DEL`) — 30m
- MT-10.4 Criar `IdentityRateLimitConfig` (`@Configuration` beans, `@Value("${identity.rate.*}")`) — 20m

**AC**
- [ ] `InMemoryRateLimiter` 0 Redis dep for IT
- [ ] `LoginAttemptService` SHA256 emailHash, TTL 900, atomic INCR
- [ ] `RateLimiterPort` dual wiring

**Tests**: `LoginAttemptServiceTest` (InMemory, 5 falhas→locked, reset, retryAfter), `InMemoryRateLimiterTest` (10/min→11th 429).

---

### T-11 — `JwtProvider` RS256 `company_id` claim

**Objective**: Sign/verify JWT `RS256`, `company_id` mandatory claim, `iss/aud/exp`.

**BDD**
- **BDD-01** Given `userId, companyId, roles=[COMPANY_ADMIN]`, When `JwtProvider.generateToken(...)`, Then JWT header `alg RS256 kid`, payload `sub, company_id, roles, iss=atlas-ecm, aud=atlas-ecm-api, exp=NOW+900`, signature RS256 verify ok.
- **BDD-02** Given JWT with `alg none`, When `verify(token)`, Then exception (never `none`).
- **BDD-03** Given JWT expired `exp < NOW`, When verify, Then `TokenException 401` `exp` invalid.

**Microtasks**
- MT-11.1 Criar `impl/infra/auth/JwtProvider.java` (inject `KeyPair` via `@Value("${JWT_PRIVATE_KEY}")` PEM parse `PKCS8`, `PublicKey`, `JWTClaimsSet`, `JWSHeader RS256 kid`, `SignedJWT sign`, `verify` with `RSASSAVerifier`, validate `iss/aud/exp/alg`) — 50m
- MT-11.2 Criar `JwtConfig` (`@Bean KeyPair`, `@Bean JwtProvider`) + `application.properties` placeholders — 15m
- MT-11.3 Criar `JwtFake` test helper — 10m

**AC**
- [ ] `nimbus-jose-jwt` only in `impl`
- [ ] `company_id` claim mandatory
- [ ] `iss/aud/exp/alg` validated, `none` rejected

**Tests**: `JwtProviderTest` (sign+verify, none rejected, exp, iss/aud).

---

### T-12 — `LocalAuthenticationProvider` BCrypt

**Objective**: `BCryptPasswordEncoder strength 10-12` ~120ms, `matches` constant-time.

**BDD**
- **BDD-01** Given raw `Password123!`, When `hash(raw)`, Then `$2a$10$...` 60 chars, `matches(raw, hash)` true.
- **BDD-02** Given `raw` wrong, When `matches`, Then false, timing constant (no early exit on length).
- **BDD-03** Given `supports("LOCAL")` true, When `supports("OAUTH2")`, Then false (future).

**Microtasks**
- MT-12.1 Criar `impl/infra/auth/LocalAuthenticationProvider implements AuthenticationProvider` (`BCryptPasswordEncoder(10)`, `hash`, `matches`) — 20m
- MT-12.2 `AuthenticationConfig` `@Bean AuthenticationProvider` — 10m

**AC**
- [ ] BCrypt strength 10-12 (default 10)
- [ ] No plaintext in logs
- [ ] Interface pure kept

**Tests**: `LocalAuthenticationProviderTest` (hash 60, matches true/false, supports).

---

### T-13 — `UserServiceImpl` (create, filter, blockGlobal, unblockGlobal)

**Objective**: `User` app layer com `lower unique 409`, `blockGlobal PLATFORM_ADMIN`, `filter` paginado isolation.

**BDD**
- **BDD-01** Given `UserSaveDTO {email:"NEW@example.com", name:"Foo", password:"Secret123"}` When `UserService.create`, Then 201 `globalStatus ACTIVE`, `createdAt server-side`, `createdBy sub`, `lower(email) unique` violation → 409.
- **BDD-02** Given `app_user ACTIVE`, When `blockGlobal(userId) PLATFORM_ADMIN` 11th call in 60s, Then 429 `TooManyRequests` via `RateLimiterPort atlas:rate:block-global:{userId}`.
- **BDD-03** Given `COMPANY_ADMIN tenant A` filter `GET /internal/users/filter?size=200`, When service `filter`, Then cap 100 (`PageRequest.of(page,size>100?100:size)`), `CompanyContext` join filter only users with `company_user` in A (PLATFORM_ADMIN sees all).

**Microtasks**
- MT-13.1 Criar `UserServiceImpl implements UserService` (`create`: `Email.of` lower + `existsByLowerEmail` pre-check + `LocalAuthenticationProvider.hash` + `save` try `DataIntegrityViolation → UserConflict 409` + publish `UserCreated` + `filter`: `UserSpecification` + `Pageable capped 100` + `CompanyContext` isolation join, `@Transactional REQUIRED/SUPPORTS`) — 50m
- MT-13.2 `blockGlobal/unblockGlobal` (check `PLATFORM_ADMIN`, `globalStatus BLOCKED_GLOBAL ↔ ACTIVE`, audit `reason` log, publish) + `RateLimiterPort tryAcquire block-global 10/min` — 20m
- MT-13.3 Create `UserServiceImplTest` (`@ExtendWith(MockitoExtension)`, mocks `UserRepository`, `RoleRepo`, `AuthenticationProvider`, `RateLimiterPort`, `DomainEventPublisher`) — 30m

**AC**
- [ ] `create` 409 on lower duplicate, `DataIntegrityViolation` caught
- [ ] `filter` Pageable cap 100, isolation via `CompanyContext`
- [ ] `blockGlobal` 429 après 10/min
- [ ] `createdBy` from `CompanyContext.currentUserId`

**Tests**: `UserServiceImplTest` 80% (happy, 409, blockGlobal 429, filter isolation).

---

### T-14 — `CompanyUserServiceImpl` invite + accept

**Objective**: Invite CSPRNG 64hex + SHA256 + TTL 72h + rate limit accept dual.

**BDD**
- **BDD-01** Given `InviteDTO {email:"g@e.com", companyId:A, roles:[COMPANY_MEMBER]}` tenant exists + email new, When `invite`, Then `app_user INVITED` + `company_user PENDING_INVITE token 64hex TTL 72h` + `company_user_role` + `UserInvited` event, 201. Second `invite` same `companyId+email` non-expired → 409.
- **BDD-02** Given `PENDING_INVITE` token `raw 64hex` expires `NOW+72h`, When `accept(raw, password 8..128)` with valid SHA256, Then `status ACTIVE`, `inviteTokenHash NULL`, `app_user ACTIVE + passwordHash BCrypt`, 200. Second `accept` same raw → 404.
- **BDD-03** Given `accept` with `inviteExpiresAt < NOW`, When `accept`, Then 410 `InviteExpired`. Given `accept` 4th call with same `sha256(token)` in 60s, When `RateLimiter tryAcquire atlas:rate:accept:token:{hash} 3/min` 4th, Then 429.

**Microtasks**
- MT-14.1 Implement `CompanyUserServiceImpl.invite` (validate `CompanyService.existsById`, `findByLowerEmail` else create `app_user INVITED`, `UNIQUE(companyId,userId)` check → 409, `SecureRandom 32B → HexFormat hex64`, `SHA256 hash`, `save PENDING_INVITE expires NOW+72h`, `company_user_role` insert, publish) + `InviteTokenUtil` (`generateRaw`, `sha256Hex`, `isEqual constant-time`) — 50m
- MT-14.2 Implement `accept(rawToken, password)` (rate-limit `10/min IP` + `3/min tokenHash` via `RateLimiterPort` before lookup, `sha256(raw)` + `MessageDigest.isEqual` + `findByInviteTokenHash` + `status PENDING_INVITE` + `expires > NOW` else 410/404, `hash(password)` BCrypt, update `company_user ACTIVE NULL`, update `app_user ACTIVE`, publish `UserAccepted`) — 50m
- MT-14.3 `CompanyUserServiceImplInviteAcceptTest` (mock repos, rate limiter, auth provider) 80% — 30m

**AC**
- [ ] `inviteToken` CSPRNG 32B, SHA256 stored, raw only returned dev
- [ ] `TTL 72h` + `expiresAt` validation
- [ ] `409 duplicate` + `410 expired` + `429 accept dual` covered
- [ ] `MessageDigest.isEqual` constant-time

**Tests**: `CompanyUserServiceImplInviteTest`, `AcceptTest`.

---

### T-15 — `CompanyUserServiceImpl` block/unblock/remove + filter isolation

**Objective**: Block per-tenant + isolation predicate + IDOR 403.

**BDD**
- **BDD-01** Given `company_user ACTIVE` in tenant A, When `COMPANY_ADMIN A POST /internal/company-users/{id}/block` (4th block in 60s tenant+requester under limit), Then 200 `BLOCKED`, login tenant A → 403 Tenant blocked, tenant B ACTIVE → login OK. 31st → 429.
- **BDD-02** Given `COMPANY_ADMIN A GET /internal/company-users/{id_B_other_tenant}`, When `findById`, Then 403 (IDOR) via `companyId != currentCompanyId && !PLATFORM_ADMIN`.
- **BDD-03** Given `COMPANY_ADMIN A GET /internal/company-users/filter`, When filter paginated, Then `Page<CompanyUser>` only rows `companyId=A` (`Specification` injects), `Pageable cap 100`, `distinct`.

**Microtasks**
- MT-15.1 Implement `block/unblock/remove` (ownership check, status machine `PENDING_INVITE|ACTIVE→BLOCKED`, `BLOCKED→ACTIVE`, `ACTIVE→REMOVED`, `@Version` optional, audit `reason`, publish) + rate `atlas:rate:block:{companyId}:{userId} 30/min` — 30m
- MT-15.2 Implement `findById + filter` isolation (`CompanyUserSpecification` + `Pageable cap 100`, `PLATFORM_ADMIN bypass`) — 20m
- MT-15.3 `CompanyUserServiceImplBlockFilterTest` (IDOR 403, isolation, 429) — 30m

**AC**
- [ ] `block` 30/min per tenant+requester → 429
- [ ] IDOR 403 for cross-tenant `findById`
- [ ] `filter` injects `companyId` predicate

**Tests**: `CompanyUserServiceImplBlockTest` 80%.

---

### T-16 — `AuthServiceImpl` login com lockout + rate + JWT

**Objective**: Login `email+password+companyId` → JWT `company_id` claim, dual guard `globalStatus` + `tenantStatus`, lockout 423, rate 429.

**BDD**
- **BDD-01** Given `app_user ACTIVE` + `company_user ACTIVE` in A + correct BCrypt, When `login(email,password,A)`, Then 200 `LoginResponseDTO {accessToken RS256 sub=userId company_id=A roles, expiresIn 900}` + `LoginAttemptService.reset` + publish `UserLoggedIn`.
- **BDD-02** Given `app_user ACTIVE` but `company_user BLOCKED` in A, When `login(email,password,A)`, Then 403 `TenantBlocked`, `recordFailure`? *(no — failed for tenant block not password, but should not lock on 403? spec: lockout on 5 consecutive fail — Implement: only `recordFailure` on `BCrypt mismatch` + `Membership not found`? decide: record on 401 only to avoid DOS bloquear legit via 403 spam)* + 5× wrong password → 6th 423 `Retry-After 900` even with correct password within 15m.
- **BDD-03** Given `IP 1.2.3.4` 11 logins in 60s, When `login` 11th, Then 429 `TooManyRequests` via `atlas:rate:auth:login:{ip}` before BCrypt.

**Microtasks**
- MT-16.1 Implement `AuthServiceImpl.login` (rate `10/min IP` → 429, `LoginAttemptService.isLocked(emailHash)` → 423 before DB, `JOIN query findByLowerEmailAndCompanyId` or `UserRepository + CompanyUserRepository` 2 queries + check `globalStatus BLOCKED_GLOBAL → 403 Globally blocked`, `tenantStatus != ACTIVE → 403`, `BCrypt matches else recordFailure → 401`, `reset on success`, `JwtProvider.sign` with `company_id` + `roles from company_user_role`) — 50m
- MT-16.2 Wire `CompanyService`? not needed for login (companyId already membership lookup) — 10m
- MT-16.3 `AuthServiceImplTest` (mock `UserRepository`, `CompanyUserRepository`, `RoleRepo`, `JwtProvider`, `LoginAttemptService`, `RateLimiterPort`) 80% — 30m

**AC**
- [ ] `login` checks both `globalStatus` + `tenantStatus`
- [ ] `lockout 5 falhas/15m → 423` with `Retry-After: 900`
- [ ] `rate 10/min IP → 429`
- [ ] JWT `company_id` claim, `iss/aud/exp` 900s
- [ ] `reset` on success

**Tests**: `AuthServiceImplTest` (success, 401 wrong pwd + record, 403 blocked, 403 membership, 423 locked, 429 IP).

---

### T-17 — Web layer: DTOs + Mappers + Controllers 8 endpoints

**Objective**: `identity/web/internal` 8 endpoints `internal` + `@HasPermission` + `@Valid` + `ExceptionHandler` 410/423/429 + `CompanyContextFilter`.

**Endpoints (8 counted sem versionamento)**:
1 `POST /internal/users` 201 `USER_WRITE`
2 `GET /internal/users/{id}` 200 `USER_READ`
3 `GET /internal/users/filter` 200 paginado `USER_READ`
4 `POST /internal/users/{id}/block-global` 200 `USER_BLOCK` 10/min →429
5 `POST /internal/users/{id}/unblock-global` 200 `USER_BLOCK`
6 `POST /internal/company-users/invite` 201 `USER_INVITE`
7 `POST /internal/company-users/accept` 200 public dual rate →429
8 `POST /internal/auth/login` 200 public dual →423/429
*(extras: `GET /company-users/{id}`, `GET /company-users/filter`, `POST /company-users/{id}/block`, `POST /company-users/{id}/unblock`, `DELETE /company-users/{id}`, `PUT /users/{id}` — total 14, spec says 8 — core MUST são 8 acima; implementar todos 14 mas gate 8)*

**BDD**
- **BDD-01** Given `POST /internal/users` with `email "bad"` (no `@`), When controller `@Valid`, Then 400/406 `fieldErrors email`, `passwordHash` never in response.
- **BDD-02** Given `POST /internal/company-users/accept` 11th in 60s same IP, When `RateLimiterPort tryAcquire` false, Then 429 `TooManyRequests` with `Retry-After`.
- **BDD-03** Given `GET /internal/company-users/{id_B}` with `COMPANY_ADMIN A` token, When `CompanyUserService.findById` IDOR check, Then 403 `TenantAccessDenied`, `PLATFORM_ADMIN` same → 200.

**Microtasks**
- MT-17.1 Criar DTOs `UserSaveDTO (@NotBlank @Email @Size)`, `UserResponseDTO`, `InviteDTO (@NotEmpty roleCodes)`, `InviteAcceptDTO (@Pattern 64hex)`, `BlockDTO`, `LoginDTO`, `LoginResponseDTO`, `CompanyUserResponseDTO`, `UserFilterDTO`, `CompanyUserFilterDTO` + `UserWebMapper`, `CompanyUserWebMapper` (`of()` manual) — 40m
- MT-17.2 Criar `UserController` (6 endpoints: create 201, findById 200, filter 200, block-global 200+429, unblock-global 200, update 200) + `CompanyUserController` (invite 201, accept 200 public, findById 200 403, filter 200 isolation, block 200 429, unblock 200, remove 204) + `AuthController` (login 200 401/403/423/429) — 50m
- MT-17.3 Extend `ControllerExceptionHandler` (`@RestControllerAdvice` in `commons` or `identity/web`) para `InviteExpired → 410`, `AccountLocked → 423 + Retry-After header`, `TooManyRequests → 429 + Retry-After`, `TenantAccessDenied → 403` — 20m
- MT-17.4 `CompanyContextFilter` wiring + `SecurityConfig` (`@Configuration` `SecurityFilterChain`permitAll `/internal/company-users/accept`, `/internal/auth/login`, authenticated others, `JwtAuthenticationFilter` validates RS256 `iss/aud/exp` → `CompanyContext` populate, `HasPermission` via `Auth` aspect or annotation) — 20m
- MT-17.5 `AuthTestConfig` para IT `JwtTestHelper` — 10m

**AC**
- [ ] 8+ endpoints `internal` sem `/v1` (company stays `/v1` — identity diverges per SPEC G-03 canônico)
- [ ] `@HasPermission` em todos exceto `accept/login` public
- [ ] `@Valid` + 400/406, `passwordHash` never returned
- [ ] `ControllerExceptionHandler` 410/423/429 + `Retry-After`
- [ ] `CompanyContextFilter` resolves `company_id` claim

**Tests**: `UserControllerTest` unit slice? Na verdade controller testado via IT; unit `WebMapperTest`.

---

### T-18 — Integration + wiring + harness gate (15+ casos)

**Objective**: Testcontainers `postgres:16-alpine` + 15+ IT casos 201/400/409/401/403/410/423/429 + IDOR + gate `mvn verify -Pintegration`.

**BDD (fora unit, mas cases como BDD)**
- **BDD-01** Given `POST /internal/users` valid, When IT calls, Then 201. Second `POST same lower` → 409. `POST invalid email` → 400.
- **BDD-02** Given `POST /internal/company-users/invite` valid `COMPANY_ADMIN A`, When IT, Then 201 `PENDING_INVITE` + token 64hex. Duplicate → 409. `POST /internal/company-users/accept` valid → 200 `ACTIVE`; `accept expired` → 410; `accept invalid` → 404; `accept` 4th same tokenHash in 60s → 429 (InMemory).
- **BDD-03** Given `POST /internal/auth/login` correct `companyId A`, When IT, Then 200 JWT `company_id==A` verified RS256 `iss/aud`. Wrong password → 401. 5× wrong + 6th correct → 423 `Retry-After 900`. 11× in 60s → 429. Wrong tenant → 403. `company_user BLOCKED` → 403. `app_user BLOCKED_GLOBAL` → 403 any tenant. `GET /internal/company-users/{id_B}` with A → 403 IDOR.

**Microtasks**
- MT-18.1 Criar `backend/integration-test/pom.xml` se não existe OU `bootstrap/src/test/java/.../integration/identity/` suite: `AbstractIT` (Testcontainers `postgres:16-alpine`, `DynamicPropertySource` url/user/pass, `@AutoConfigureMockMvc`) + `DatabaseCleaner.reset(TRUNCATE CASCADE)` + `JwtTestHelper.loginAndGetToken` + `TestCompanyFactory` (insert company) — 40m
- MT-18.2 Criar `UserControllerIT.java` (6 cases: `create 201`, `lower 409`, `invalid 400`, `401 no token`, `403 IDOR COMPANY_ADMIN`, `filter paginado PLATFORM vs COMPANY`) — 40m
- MT-18.3 Criar `CompanyUserControllerIT.java` (7 cases: `invite 201`, `duplicate 409`, `accept 200`, `accept expired 410`, `accept invalid 404`, `filter isolation 200`, `block 200 per-tenant 403 IDOR`, `accept rate 429`) — 40m
- MT-18.4 Criar `AuthControllerIT.java` (6 cases: `login 200 JWT company_id`, `wrong pwd 401`, `wrong tenant 403`, `blocked per-tenant 403`, `blocked global 403`, `lockout 5×401→423 + Retry-After 900`, `login rate 429`, `IDOR cross-tenant 403`) — 40m
- MT-18.5 Wire `bootstrap` aggregates + `mvn clean install -Dintegration.test.skip=false -Pintegration` gate 0 falhas — 30m

**Casos checklist (15+ obrigatórios)**
| # | Endpoint | Input | Expect |
|---|---|---|---|
| 1 | POST /internal/users | valid UserSaveDTO | 201 |
| 2 | POST /internal/users | lower duplicate | 409 |
| 3 | POST /internal/users | invalid email/name | 400/406 |
| 4 | GET /internal/users/filter | COMPANY_ADMIN cap | 200 paginado + capped 100 |
| 5 | POST /internal/company-users/invite | valid COMPANY_ADMIN | 201 PENDING_INVITE token 64hex |
| 6 | POST /internal/company-users/invite | duplicate | 409 |
| 7 | POST /internal/company-users/accept | valid token | 200 ACTIVE |
| 8 | POST /internal/company-users/accept | expired (mock expires < NOW) | 410 |
| 9 | POST /internal/company-users/accept | invalid hash | 404 |
| 10 | POST /internal/company-users/accept | 4th same tokenHash 60s | 429 |
| 11 | POST /internal/auth/login | correct companyId | 200 JWT company_id |
| 12 | POST /internal/auth/login | wrong pwd 5× → 6th | 423 Retry-After 900 |
| 13 | POST /internal/auth/login | wrong tenant | 403 Membership |
| 14 | POST /internal/company-users/{id_other} | COMPANY_ADMIN A GET B | 403 IDOR |
| 15 | GET /internal/company-users/filter | A vs PLATFORM | 200 isolation |
| 16 | POST /internal/auth/login | 11/min IP | 429 |
| 17 | POST /internal/users/{id}/block-global | PLATFORM_ADMIN | 200 global, login any →403 |
| 18 | POST /internal/company-users/{id}/block | COMPANY_ADMIN | 200 per-tenant, other tenant OK |

**AC**
- [ ] 15+ casos 201/400/409/401/403/410/423/429 + IDOR pass
- [ ] Testcontainers `postgres:16-alpine`, `MockMvc Bearer`, `DatabaseCleaner.reset`
- [ ] `mvn verify -Pintegration` 0 falhas, coverage gate

**Tests**: Failsafe IT.

---

## Jira Microtask Breakdown (granular <2h)

| Epic | Story | Microtask | Owner | Est | Phase |
|---|---|---|---|---|---|
| E-01 Infra | S-01 Scaffold | MT-01.1..01.5 | BE | 1.5h | A |
| E-01 Infra | S-02 Migration | MT-02.1..02.4 | BE | 2h | A |
| E-02 Domain | S-03 Enums | MT-03.1..03.4 | BE | 1h | B |
| E-02 Domain | S-04 User | MT-04.1..04.3 | BE | 1.5h | B |
| E-02 Domain | S-05 CompanyUser | MT-05.1..05.3 | BE | 1.5h | B |
| E-02 Domain | S-06 Role+Exc | MT-06.1..06.4 | BE | 1h | B |
| E-02 Domain | S-07 Ports | MT-07.1..07.4 | BE | 1h | B |
| E-03 Data | S-08 Entities | MT-08.1..08.4 | BE | 2h | C |
| E-03 Data | S-09 Repo+Spec+Ctxt | MT-09.1..09.4 | BE | 2h | C |
| E-03 Infra | S-10 Rate+Lockout | MT-10.1..10.4 | BE | 2h | C |
| E-04 App | S-11 JWT | MT-11.1..11.3 | BE | 1.5h | D |
| E-04 App | S-12 BCrypt | MT-12.1..12.2 | BE | 1h | D |
| E-04 App | S-13 UserSvc | MT-13.1..13.3 | BE | 2h | D |
| E-04 App | S-14 Invite/Accept | MT-14.1..14.3 | BE | 2h | D |
| E-04 App | S-15 Block/Filter | MT-15.1..15.3 | BE | 1.5h | D |
| E-04 App | S-16 Auth Login | MT-16.1..16.3 | BE | 2h | D |
| E-05 Web | S-17 Controllers | MT-17.1..17.5 | BE | 2h | E |
| E-06 QA | S-18 IT 15+ casos | MT-18.1..18.5 | BE/QA | 3h | F |

**Total microtasks**: **54** microtasks (MT-01.1 → MT-18.5), média 0.49h, max 50m; wall 26.5h serial, 16h com 2 devs paralelos.

---

## Execution Order & Handoff

1. Developer-engineer executa T-01→T-18 sequencial TDD (teste antes); cada T commit `mvn test -pl identity/impl -am` + `mvn verify -Pintegration` incremental quando T-18.
2. Após cada batch (B: T-03..07, C: T-08..10, D: T-11..16, E+F: T-17..18) invocar `fullstack-code-reviewer` (zero 🔴).
3. Final `mvn clean install -Dintegration.test.skip=false -Pintegration` + `DatabaseCleaner` + `JwtTestHelper` + `fullstack-code-reviewer` + brain_store.

---

## Tasks-Gate Validation (10/10 — sdd-compiler)

| Gate | Critério | Status | Evidência |
|---|---|---|---|
| TG-01 | Todos FR-01..15 MUST → task(s) | ✅ | § Tasks T-04..T-18 mapeia 15 FRs (tabela trace SPEC §14) |
| TG-02 | BDD 3× por task (Given/When/Then) | ✅ | 18 tasks × 3 BDD = 54 cenários, happy+erro+edge |
| TG-03 | TDD + 80% service / 90% domain | ✅ | T-13..16 `MockitoExtension` + `Fake` + coverage notes, gates `mvn test` |
| TG-04 | 17+ tasks atomizadas <2h | ✅ | 18 tasks avg 1.47h, 54 microtasks max 50m |
| TG-05 | Infra→Domain→Data→App→Interface→Integration ordem | ✅ | 6 fases grafo § PLAN §4 |
| TG-06 | BaseEntity ghost remediation incluída | ✅ | T-01 + T-08 `@AttributeOverrides` ghost |
| TG-07 | Migration V20260903002 idempotente + seed | ✅ | T-02 SQL 4 tabelas + índices + seed 4 roles + `pgcrypto` |
| TG-08 | Enums separados + Invite SHA256 TTL 72h + Jwt RS256 company_id + BCrypt 10-12 | ✅ | T-03, T-14 SHA256 64hex, T-11 RS256, T-12 BCrypt |
| TG-09 | Rate limiting dual (accept 10/IP+3/token, block 30, block-global 10) + lockout 5/15m 423 | ✅ | T-10 + T-13/14/16 + `RateLimiterPort` + `LoginAttemptService` + `TooManyRequests 429`/`AccountLocked 423` |
| TG-10 | 15+ IT casos 201/400/409/401/403/410/423/429 + IDOR 403 + Testcontainers | ✅ | T-18 18 casos checklist + `postgres:16-alpine` + `AbstractIT` |

**Tasks-Gate**: 10/10 ✅ — pronto para delegar `developer-engineer`.

---

## Traceability (FR → Task → IT)

| FR | Task | IT case |
|---|---|---|
| FR-01 create | T-13 | #1 |
| FR-02 lower unique 409 | T-13 | #2 |
| FR-03 invite | T-14 | #5 |
| FR-04 duplicate 409 | T-14 | #6 |
| FR-05 accept | T-14 | #7 |
| FR-06 expired 410 | T-14 | #8, #9 |
| FR-07 block per-tenant | T-15 | #18 per-tenant |
| FR-08 block global | T-13 | #17 global |
| FR-09 login JWT RS256 | T-16 | #11 JWT claim |
| FR-10 membership 403 | T-16 | #13 |
| FR-11 list User paginado | T-13 | #4 |
| FR-12 list CompanyUser isolation | T-15 | #14 IDOR, #15 isolation |
| FR-13 valid 400 | T-17 | #3 |
| FR-14 RBAC 401/403 | T-17 | #14, #18 |
| FR-15 audit createdBy | T-13 | #1 createdBy |

> **Next**: `developer-engineer` implementa T-01→T-18 TDD → `fullstack-code-reviewer` → `mvn verify -Pintegration` → `brain_store`.
