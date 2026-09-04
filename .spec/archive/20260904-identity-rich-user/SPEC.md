# Architecture & Software Specification — Identity Rich User

> **ID**: `identity-rich-user`
> **Status**: `Approved`
> **Author**: architect (sdd-architecture-board + sdd-compiler generate-spec)
> **Date**: 2026-09-03
> **Source**: `PROPOSAL.md` aprovado + ADRs 001-006 validados + `sdd-compiler:generate-spec` + Company rica concluída
> **Scope**: backend only (frontend depois)

---

## 1. Architecture Decision Records (ADRs)

### ADR-001: Shared-Schema Multi-Tenancy (Row-Level Isolation)
- **Decision**: Atlas ECM usa **shared-schema row-level isolation** com `company` como Tenant root. Nenhum `database-per-tenant` nem `schema-per-tenant`. Todo recurso corporativo (`company_user`, futuro `document`, `folder`, etc.) carrega `company_id UUID FK company.id`. `app_user` é global (sem company_id) para suportar multi-tenant user (um humano em N tenants). Isolation via `CompanyContext` ThreadLocal + `WHERE company_id = :currentCompanyId` + JWT `company_id` claim.
- **Context**: Fase 1 SaaS high-density, custo/operacionalidade baixa, LGPD via filtro lógico + índices. Alternativa `database-per-tenant` descartada: custo RDS + complexidade Flyway por tenant, offboard difícil. `Row-level` alinhado a `MEDFLOW_ARCHITECTURE.md` e `AGENTS.md: every corporate resource carries company_id`.
- **Trade-offs**: Prós: 1 DB, 1 migration set, provisionamento instantâneo, backup único, PITR simples. Contras: risco leak se filtro ausente → mitigado por `CompanyContext` + `Specification` obrigatória + IT IDOR 403 + `CompanyContextFilter` resolve do JWT. Vazamento impossível se code review exige `companyId` em toda query CompanyUser.
- **Consequence**: Migration `V20260903002` cria `company_user.company_id UUID NOT NULL FK company.id ON DELETE RESTRICT`; `app_user` sem `company_id`; todo `CompanyUserService.filter()` injeta `companyId` predicate; `PLATFORM_ADMIN` bypass com audit.

### ADR-002: Multi-Tenant User — `app_user` Global + `company_user` Membership
- **Decision**: Separar **User global** (`app_user`) de **Membership per-tenant** (`company_user`). `app_user`: identidade humana global (`email lower unique`, `name`, `passwordHash`, `globalStatus`). `company_user`: membership de um user em um tenant (`company_id`, `user_id`, `status`, `invite_token`, `invite_expires_at`, `roles` via `company_user_role`). Um `Email` → um `app_user` → N `company_user` rows (um por tenant).
- **Context**: Requisito MUST: user pode ser convidado para múltiplos tenants, com status independente por tenant (ACTIVE em tenant A, BLOCKED em B, PENDING_INVITE em C). Modelo `user.company_id` coluna única quebraria N:1 e duplicaria email. Padrão SaaS canônico (Auth0 organization membership, GitHub org membership).
- **Trade-offs**: Prós: normalizado, sem duplicação, block/invite per-tenant isolado, login escolhe `companyId`. Contras: join `app_user ↔ company_user` para listar membros; mitigado com `@EntityGraph` + índice `idx_company_user_company_id` + `idx_company_user_user_id`.
- **Consequence**: `UserService.create()` cria `app_user`; `CompanyUserService.invite()` cria ou reutiliza `app_user INVITED` + cria `company_user PENDING_INVITE`; `AuthService.login(email,password,companyId)` valida ambos `globalStatus` e `company_user.status`.

### ADR-003: Invite Token Opaco SHA256 64hex TTL 72h
- **Decision**: Convite usa **token opaco** `CSPRNG 32 bytes → hex 64 + SHA256 hash armazenado** (`invite_token_hash VARCHAR(64) UNIQUE`), nunca plaintext no DB, TTL **72h**. Fluxo: `invite` gera `rawToken = SecureRandom(32) → hex 64`, armazena `sha256(rawToken)` + `invite_expires_at = NOW()+72h`, retorna `rawToken` em dev (prod envia email async via `UserInvited` event). `accept` recebe `rawToken`, compara `sha256(rawToken)` constant-time (`MessageDigest.isEqual`), valida `status=PENDING_INVITE` + `expiresAt > NOW()`, single-use (clear após accept).
- **Context**: Alternativa JWT invite descartada: JWT vaza claims, difícil revogar, expiração embutida mas não single-use. Token opaco é revogável (delete row ou set REMOVED), não vaza `company_id/user_id` no payload, validado server-side.
- **Trade-offs**: Prós: seguro, revogável, TTL server-side, sem crypto de JWT. Contras: requer storage no DB e cleanup job (Quartz futuro). Mitigado: `UNIQUE invite_token_hash` + índice + job `DELETE WHERE invite_expires_at < NOW() AND status=PENDING_INVITE`.
- **Consequence**: `CompanyUserEntity.inviteTokenHash VARCHAR(64) UNIQUE`, `inviteExpiresAt TIMESTAMPTZ`; `CompanyUserService.accept(token, password)` faz `hash(token)` + lookup + constant-time.

### ADR-004: Block Duplo — Per-Tenant (`company_user` BLOCKED) vs Global (`app_user` BLOCKED_GLOBAL)
- **Decision**: Dois níveis de bloqueio: **Per-tenant** (`company_user.status = BLOCKED`) bloqueia login apenas naquele `companyId`; **Global** (`app_user.global_status = BLOCKED_GLOBAL`, só `PLATFORM_ADMIN`) bloqueia login em QUALQUER tenant (LGPD/offboard/abuse). Login checa ambos: `if (user.globalStatus == BLOCKED_GLOBAL) → 403 Globally blocked` else `if (companyUser.status != ACTIVE) → 403 Tenant blocked`. `REMOVED` é soft-delete membership (não apaga `app_user`).
- **Context**: Requisito MUST: admin de tenant pode bloquear membro do seu tenant sem afetar outros tenants onde o mesmo user é ACTIVE. Plataforma precisa ban global. Sem distinção, ban per-tenant vazaria cross-tenant.
- **Trade-offs**: Prós: granularidade, auditoria, reversível (unblock). Contras: dois checks no login → mitigado com single query `JOIN app_user + company_user WHERE emailLower AND companyId`.
- **Consequence**: `UserGlobalStatus: ACTIVE/INVITED/BLOCKED_GLOBAL`, `CompanyUserStatus: PENDING_INVITE/ACTIVE/BLOCKED/REMOVED`; endpoints `POST /internal/company-users/{id}/block` (COMPANY_ADMIN) vs `POST /internal/users/{id}/block-global` (PLATFORM_ADMIN).

### ADR-005: AuthenticationProvider Abstração (Local BCrypt v1, OAuth2 Futuro)
- **Decision**: Domínio `api` expõe `AuthenticationProvider` interface (`authenticate(email,password):AuthResult`, `hash(password):String`, `matches(raw,hash):boolean`, `supports(type):boolean`). `impl` fornece `LocalAuthenticationProvider` v1 com `BCryptPasswordEncoder strength 10-12` (≈120ms) + `JwtProvider` RS256 (`company_id` claim, `roles` claim, `iss/aud/exp/alg` validados). Futuro `OAuth2AuthenticationProvider` implementa mesma interface sem mudar `AuthService`.
- **Context**: `AGENTS.md` exige `AuthenticationProvider interface (start local, future OAuth2/OIDC/LDAP/SSO)`; `security-standard.md` A02 exige JWT RS256/ES256 nunca `none`. Domain não pode importar `spring-security-crypto` em `api` → `api` tem interface pura, `impl` depende de `spring-security-crypto` + `nimbus-jose`.
- **Trade-offs**: Prós: KISS agora, extensível futuro, testável (mock provider). Contras: `JwtProvider` RS256 keys via `JWT_TOKEN` env → rotação 90d, necessidade `JWK` endpoint futuro.
- **Consequence**: `identity/api/service/AuthenticationProvider.java` interface pura; `identity/impl/infra/auth/LocalAuthenticationProvider.java` + `JwtProvider.java` (RS256, `KeyPair` via env/JWK); `AuthServiceImpl` injeta `AuthenticationProvider` + `JwtProvider` + `UserRepository` + `CompanyUserRepository`.

### ADR-006: BaseEntity Fix — `@AttributeOverrides` Ghost Columns (DuplicateMapping)
- **Decision**: Gap documentado `commons/impl/BaseEntity` (`LocalDate createAt/updateAt @Column name="create_at"/"update_at" @PrePersist LocalDate.now()`) vs `BaseDomain` (`LocalDateTime createdAt`). Para `identity` entities (`UserEntity`, `CompanyUserEntity`, `RoleEntity`), aplicar **`@AttributeOverrides`** no subclass para desarmar `DuplicateMappingException`: mapear `createAt/updateAt` herdados para colunas ghost `create_at_legacy/update_at_legacy insertable=false,updatable=false` (inexistentes fisicamente → Hibernate ignora), e declarar campos próprios `createdAt/updatedAt LocalDateTime @Column name="created_at/updated_at" TIMESTAMPTZ NOT NULL` + `@PrePersist/@PreUpdate LocalDateTime.now()` + `createdBy`.
- **Context**: Código `BaseEntity.java:24-27` usa `LocalDate`; alterar global impacta todos BCs + migrations (breaking change). `CompanyEntity` já usa ghost fix; reutilizar padrão para `identity`. Alternativas: `@Transient` no getter (quebra MappedSuperclass), renomear coluna para `audit_created_at` (diverge do ERD `TIMESTAMPTZ created_at`).
- **Trade-offs**: `@AttributeOverrides` 2 linhas, zero impacto global, validado Hibernate 6.x `AttributeOverride` antes de `Column` binding, `SchemaValidator` não gera `DuplicateMappingException: duplicate column`.
- **Consequence**: Todas entities `identity` declaram `@AttributeOverrides` + próprios `createdAt/updatedAt`; `UserDomainMapper` mapeia `BaseDomain.createdAt ↔ UserEntity.createdAt`; colunas legacy `create_at/update_at DATE` permanecem físicas nullable depreciadas em `company`, mas `identity` tabelas greenfield não criam legacy (só `created_at/updated_at`).

---

## 2. Domain Context, Tenant Strategy & Provisioning

- **Bounded Context**: `identity` — IAM do Atlas ECM. Responsável por identidade global (`app_user`), membership per-tenant (`company_user`), RBAC (`role`, `company_user_role`), invite/accept, block, login com `company_id` claim. Upstream de `organization`, `document`, `access-control`. Limites via `api` (UserService, CompanyUserService, AuthService, RoleService, AuthenticationProvider) + `impl/infra` (BCrypt, JwtProvider, CompanyContext); evita circular (`commons` único shared kernel).
- **System Type**: Core Backend — Monólito Modular (Java 21 + Spring Boot 4.1.1 + PostgreSQL + Flyway). APIs `internal` (sem versionamento) autenticadas via `AuthenticationProvider` + JWT RS256; `accept` é public (token opaco), `login` é public (email+password+companyId).
- **Tenant Provisioning**: `Company` já é Tenant root (V20260903001). `identity` não cria tenant, apenas membership: `POST /internal/company-users/invite` valida `companyId` via `CompanyService.existsById()` → cria `app_user INVITED` se email novo + `company_user PENDING_INVITE` com token 72h.
- **Tenant Lifecycle (Identity view)**:
  ```mermaid
  stateDiagram-v2
      [*] --> INVITED: invite (app_user INVITED)
      [*] --> ACTIVE: create direct (PLATFORM_ADMIN)
      INVITED --> PENDING_INVITE: company_user PENDING_INVITE + token 72h
      PENDING_INVITE --> ACTIVE: accept token + set passwordHash
      PENDING_INVITE --> REMOVED: cancel invite / expire (TTL)
      ACTIVE --> BLOCKED: block per-tenant (COMPANY_ADMIN)
      BLOCKED --> ACTIVE: unblock per-tenant
      ACTIVE --> REMOVED: remove membership
      INVITED --> ACTIVE: accept
      ACTIVE --> BLOCKED_GLOBAL: block global (PLATFORM_ADMIN, app_user)
      BLOCKED_GLOBAL --> ACTIVE: unblock global
      PENDING_INVITE --> BLOCKED: block before accept
  ```
  Invariante: `BLOCKED_GLOBAL` bloqueia login em qualquer tenant; `BLOCKED` só naquele tenant; `REMOVED` mantém `app_user` mas remove membership.

---

## 3. Identity & Access Management (IAM)

- **Identity Provider (IdP)**: Abstração `AuthenticationProvider` (Local BCrypt v1, futuro OAuth2/OIDC). Resource server valida JWT RS256/ES256 (`iss/aud/exp/alg`).
- **Protocol**: OAuth2 / OIDC — JWT Bearer `Authorization: Bearer <token>`; `spring.security.oauth2.resourceserver.jwt.*` valida `iss=atlas-ecm`, `aud=atlas-ecm-api`, `exp` 15m, `alg RS256`.
- **MFA Strategy**: Não exigido nesta phase para login; recomendado para `PLATFORM_ADMIN` (futuro TOTP/WebAuthn, documentado no SPEC, não implementado).
- **Session & Token Management**:
  - Token Type: Short-lived JWT RS256 (15m) + futuro refresh token rotativo (quando `identity` phase 2, via `refresh_token` table + Redis blocklist).
  - Revogação: Nesta phase, sem blocklist (stateless 15m); futuro `jti` blocklist Redis `atlas:jwt:blocklist:{jti} TTL 15m` + logout `POST /internal/auth/logout`.
- **RBAC Matrix (Identity BC)**:

| Role | Resource / Domain | Permissions (C,R,U,D,Execute) | Scoped to Tenant? | Endpoint |
|------|-------------------|-------------------------------|-------------------|----------|
| PLATFORM_ADMIN | User (global) | C,R,U, BlockGlobal | Não (global) | POST /internal/users, GET /internal/users/*, POST /internal/users/{id}/block-global |
| PLATFORM_ADMIN | CompanyUser | C,R,U, Block, Invite, Remove | Não (cross-tenant) | POST /internal/company-users/invite, POST /internal/company-users/{id}/block, GET /internal/company-users/filter |
| COMPANY_ADMIN | CompanyUser (own tenant) | C (invite), R,U, Block, Remove (own) | Sim (`companyId == currentCompanyId`) | POST /internal/company-users/invite (own), POST /internal/company-users/{id}/block (own), GET /internal/company-users/filter (own) |
| COMPANY_MEMBER | User (self) | R (self) | Sim | GET /internal/users/{id} (own) |
| Anonymous | Auth/CompanyUser | Execute accept/login | — | POST /internal/company-users/accept, POST /internal/auth/login |
| PLATFORM_SUPPORT | User | R | Não | GET /internal/users/filter |

- **Permissions** (`@HasPermission`):
  - `USER_READ` → `GET /internal/users/{id}`, `GET /internal/users/filter`
  - `USER_WRITE` → `POST /internal/users`, `PUT /internal/users/{id}`
  - `USER_INVITE` → `POST /internal/company-users/invite`
  - `USER_BLOCK` → `POST /internal/company-users/{id}/block`, `POST /internal/users/{id}/block-global`
  - `COMPANY_USER_READ` → `GET /internal/company-users/{id}`, `GET /internal/company-users/filter`
  - `COMPANY_USER_WRITE` → `POST /internal/company-users/invite`, `POST /internal/company-users/{id}/block`
  - `AUTH_LOGIN` → `POST /internal/auth/login` (public, sem @HasPermission, mas rate-limited)
  - `accept` é public (token opaco, sem JWT), mas rate-limited + TTL.
  - Controller anotado `@SecurityRequirement(name="Authorization")` + `@Tag(name="Users/CompanyUsers/Auth")`.
  - Testes integração cobrem 401 (sem token), 403 (COMPANY_MEMBER tentando invite), 200/201 (ADMIN).

- **Tenant Isolation / IDOR guard via `CompanyContext` (`impl/context`)**:
  - `CompanyContext` (`identity/impl/context/CompanyContext.java` ThreadLocal `currentCompanyId: UUID` + `currentUserId: UUID` + `currentRoles: Set<String>`) + `CompanyContextFilter extends OncePerRequestFilter` resolve `currentCompanyId` do JWT `company_id` claim (RS256 validated) ou header `X-Company-Id` validado contra JWT (se JWT tem `company_id`, header deve coincidir ou ser ignorado). `isPlatformAdmin()` via `ROLE_PLATFORM_ADMIN`.
  - `CompanyUserService.findById(UUID id)`, `filter(CompanyUserFilter, Pageable)`, `block(UUID companyUserId)` DEVEM aplicar ownership check: `if (!isPlatformAdmin() && !companyUser.getCompanyId().equals(CompanyContext.getCurrentCompanyId())) throw CompanyUserAccessDeniedException(403)`.
  - `CompanyUserSpecification.createFilter()` MUST injetar `where(companyId == currentCompanyId)` se não PLATFORM_ADMIN.
  - `UserService.filter()` para `app_user` global: `PLATFORM_ADMIN` vê todos; `COMPANY_ADMIN` vê apenas users que têm `company_user` no seu `companyId` (join filter).
  - IT obrigatório (IDOR): `COMPANY_ADMIN_A (tenant=A) GET /internal/company-users/{id_B} → 403`, `COMPANY_ADMIN_A GET /internal/company-users/filter → retorna apenas rows tenant A`, `PLATFORM_ADMIN GET /internal/company-users/filter → retorna todos`, `COMPANY_ADMIN_A POST /internal/auth/login {companyId=B} → 403 Tenant membership not found`.

---

## 4. Security, Key Management (KMS) & Disaster Recovery

- **Key Management**: JWT RS256 signing keys via `JWT_PRIVATE_KEY` / `JWT_PUBLIC_KEY` env (PEM) ou JWK via `jwk.json` (não hardcoded); `application.properties` placeholder `${JWT_PRIVATE_KEY}`; `BCrypt` sem chave externa (salt per-hash); `invite_token_hash` SHA256 sem KMS (hash opaco).
- **Key Lifecycle & Segregation**: RS256 keys versionadas (`kid` header), rotação 90d, tenant-scoped não aplicável (global IdP). Secrets nunca em código/logs/URLs (`security-standard.md` A02/A09). `passwordHash` nunca retorna em DTO; `invite_raw_token` só em resposta dev (prod via event).
- **Backup & Disaster Recovery (BDR)**:
  - **Backups**: PostgreSQL `pg_basebackup` diário + WAL archiving; `app_user`, `company_user`, `role`, `company_user_role` incluídas; retenção 30d.
  - **Recovery**: PITR via Flyway `flyway_schema_history`; `app_user` é root global — restore valida `lower(email) unique`.
  - **RTO/RPO**: RTO 4h, RPO 15m (WAL). Invite flow idempotente por `lower(email)+companyId` unique → replay seguro; token regenerado se expirado.
- **Security Checklist (OWASP A01-A10) aplicado**:
  - A01: `@HasPermission` em todos endpoints exceto `accept/login` public + `CompanyContext` ownership check + IT IDOR 403; `CompanyUserSpecification` filtra `companyId`.
  - A02: TLS 1.2+, BCrypt `strength 10-12` para `passwordHash`, JWT RS256/ES256 validando `iss/aud/exp/alg` nunca `none`; `invite_token` CSPRNG + SHA256.
  - A03: `@Valid` + `Email VO` + `Password` `@Size(8,128)` + JPQL parametrizado (`AbstractRepository`) + Flyway parametrizado; sem concatenação.
  - A04: Rate limiting (Redis `SETNX`/`INCR` + `EX 60`, stub InMemory nesta phase; 429 `Too Many Requests` após limite) — `POST /internal/auth/login` 10/min por IP (`atlas:rate:auth:login:{ip}`) + account lockout (ver A07); `POST /internal/company-users/invite` 20/min por tenant (`atlas:rate:invite:{companyId}`); `POST /internal/company-users/accept` **10/min por IP** (`atlas:rate:accept:{ip} EX 60`) + **3/min por tokenHash** (`atlas:rate:accept:token:{sha256(token)} EX 60`) → 429, evita brute-force de token opaco (GAP-01); `POST /internal/company-users/{id}/block` **30/min por companyId+requester** (`atlas:rate:block:{companyId}:{userId} EX 60`) → 429 (GAP-02 per-tenant); `POST /internal/users/{id}/block-global` **10/min por requester PLATFORM_ADMIN** (`atlas:rate:block-global:{userId} EX 60`) → 429 (GAP-02 global); payload 1MB; `CompanyUser filter` paginado cap 100. Tabela resumo de rate limits ver §8.5 contrato de cada endpoint.
  - A05: `ddl-auto=none`, `include-stacktrace=never` prod, headers `CSP/nosniff/DENY/HSTS`.
  - A06: OWASP Dependency-Check / `npm audit` CI; zero CVE alta. Resource consumption controlado por rate limits A04 (invite 20/min, accept 10/min IP + 3/min tokenHash, block 30/min tenant+requester, block-global 10/min requester) + paginação cap 100; Solr futuro paginado `rows` capped.
  - A07: JWT `iss/aud/exp/alg` + BCrypt + brute-force backoff: **account lockout após 5 falhas consecutivas por `lower(email)`** — contador Redis `atlas:login:fail:{emailHash}` (`emailHash = SHA256(lower(email).trim())`, `INCR` atômico + `EXPIRE 15m`/`TTL 15m`), após 5 falhas bloquear conta 15min → **423 `AccountLocked`** (`AccountLockedException`, `Retry-After: 900`), log `LoginFailed` event (sem PII, `emailHash` + `ip`), incremento atômico por tentativa falha, **reset (`DEL`) no sucesso**; implementado por `LoginAttemptService` em `identity/impl` (`identity/impl/service/LoginAttemptService.java` — `recordFailure(email)`, `isLocked(email)`, `reset(email)`, Redis `StringRedisTemplate`/`SETNX` stub InMemory nesta phase) + rate limit 10/min por IP A04; `AuthService.login()` consulta `LoginAttemptService.isLocked()` antes de BCrypt.
  - A08: Dependências pinned `${revision}` + flatten; RabbitMQ deferred.
  - A09: Log `UserCreated/UserInvited/UserAccepted/Blocked` com `userId/companyId` (sem `email` PII hash + `token` nunca logado), `requestId`.
  - A10: Não há SSRF nesta phase (sem `website` URL server-side fetch); invite email URL allowlist `https://atlas.example.com/accept?token=` quando notification BC existir.

---

## 5. Data Model & Concurrency

### Entity-Relationship Diagram (ERD)
```mermaid
erDiagram
    company ||--o{ company_user : "FK company_id → company.id"
    app_user ||--o{ company_user : "FK user_id → app_user.id"
    app_user ||--o{ company_user_role : "via company_user"
    company_user ||--o{ company_user_role : "PK company_user_id"
    role ||--o{ company_user_role : "PK role_id"

    company {
        UUID id PK
        VARCHAR legal_name
        VARCHAR trade_name
    }
    app_user {
        UUID id PK "gen_random_uuid()"
        VARCHAR email "NOT NULL, lower unique"
        VARCHAR name "NOT NULL 2..120"
        VARCHAR password_hash "NOT NULL BCrypt 60"
        VARCHAR global_status "NOT NULL ACTIVE|INVITED|BLOCKED_GLOBAL"
        TIMESTAMPTZ created_at "NOT NULL"
        TIMESTAMPTZ updated_at "NOT NULL"
        UUID created_by "NULL"
        VARCHAR lower_email "GENERATED LOWER(email) — unique index"
    }
    company_user {
        UUID id PK "gen_random_uuid()"
        UUID company_id FK "NOT NULL → company.id, updatable=false"
        UUID user_id FK "NOT NULL → app_user.id"
        VARCHAR status "NOT NULL PENDING_INVITE|ACTIVE|BLOCKED|REMOVED"
        VARCHAR invite_token_hash "UNIQUE 64hex SHA256, NULL after accept"
        TIMESTAMPTZ invite_expires_at "NULL, TTL 72h"
        TIMESTAMPTZ created_at "NOT NULL"
        TIMESTAMPTZ updated_at "NOT NULL"
    }
    role {
        UUID id PK
        VARCHAR code "UNIQUE NOT NULL COMPANY_ADMIN etc"
        VARCHAR type "NOT NULL PLATFORM|COMPANY"
        VARCHAR description
        TIMESTAMPTZ created_at
    }
    company_user_role {
        UUID company_user_id FK "PK, → company_user.id"
        UUID role_id FK "PK, → role.id"
        TIMESTAMPTZ assigned_at
    }
```

### Migration — `V20260903002__create_identity.sql`
- Localização: `backend/identity/dbupdate/src/main/resources/db/migration/V20260903002__create_identity.sql`
- Flyway locations: `classpath:db/migration/company,classpath:db/migration/identity` (canônico, sem dupla `identity/identity`; já em `bootstrap/application.properties` `spring.flyway.locations=classpath:db/migration/company,classpath:db/migration/identity`) + `bootstrap/pom.xml` agrega `identity-dbupdate`.
- Estratégia: **CREATE TABLE completo greenfield** — `identity/dbupdate` existe mas tabela `app_user` legada `User` (`String id`) é incompatível; esta migration cria tabela canônica `app_user` com `UUID` + `TIMESTAMPTZ`. Se tabela legada existir (dev), migration faz `DROP TABLE IF EXISTS "user"` + `CREATE TABLE app_user` ou `ALTER` condicional (escolhida `CREATE TABLE IF NOT EXISTS app_user` + `DO $$ BEGIN IF EXISTS (SELECT FROM information_schema.tables WHERE table_name='user') THEN DROP TABLE "user" CASCADE; END IF; END $$`). Idempotente via `IF NOT EXISTS`.
- Conteúdo canônico (idempotente):
```sql
-- V20260903002__create_identity.sql — Atlas ECM Identity Rich User (greenfield, idempotente)
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- Cleanup legada incorreta (String id) se existir
DO $$ BEGIN
  IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema='public' AND table_name='user') THEN
    DROP TABLE IF EXISTS "user" CASCADE;
  END IF;
END $$;

-- app_user: identidade global
CREATE TABLE IF NOT EXISTS app_user (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email            VARCHAR(255) NOT NULL,
    name             VARCHAR(120) NOT NULL CHECK (char_length(name) BETWEEN 2 AND 120),
    password_hash    VARCHAR(255) NOT NULL,
    global_status    VARCHAR(32) NOT NULL CHECK (global_status IN ('ACTIVE','INVITED','BLOCKED_GLOBAL')),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by       UUID,
    CONSTRAINT chk_user_name_len CHECK (char_length(name) BETWEEN 2 AND 120)
);
-- lower(email) unique: PostgreSQL expression index (case-insensitive)
CREATE UNIQUE INDEX IF NOT EXISTS uq_app_user_lower_email ON app_user (LOWER(email));
CREATE INDEX IF NOT EXISTS idx_app_user_global_status ON app_user(global_status);
CREATE INDEX IF NOT EXISTS idx_app_user_created_at ON app_user(created_at);

-- role: RBAC seed
CREATE TABLE IF NOT EXISTS role (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code        VARCHAR(64) NOT NULL,
    type        VARCHAR(32) NOT NULL CHECK (type IN ('PLATFORM','COMPANY')),
    description VARCHAR(255),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_role_code UNIQUE (code),
    CONSTRAINT chk_role_type CHECK (type IN ('PLATFORM','COMPANY'))
);
INSERT INTO role (id, code, type, description) VALUES
  (gen_random_uuid(), 'PLATFORM_ADMIN', 'PLATFORM', 'Platform administrator — global'),
  (gen_random_uuid(), 'PLATFORM_SUPPORT', 'PLATFORM', 'Platform support — read-only'),
  (gen_random_uuid(), 'COMPANY_ADMIN', 'COMPANY', 'Tenant administrator — manages members within tenant'),
  (gen_random_uuid(), 'COMPANY_MEMBER', 'COMPANY', 'Tenant member — default role')
ON CONFLICT (code) DO NOTHING;

-- company_user: membership per-tenant
CREATE TABLE IF NOT EXISTS company_user (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id           UUID NOT NULL REFERENCES company(id) ON DELETE RESTRICT,
    user_id             UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    status              VARCHAR(32) NOT NULL CHECK (status IN ('PENDING_INVITE','ACTIVE','BLOCKED','REMOVED')),
    invite_token_hash   VARCHAR(64) UNIQUE,
    invite_expires_at   TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_company_user UNIQUE (company_id, user_id),
    CONSTRAINT chk_company_user_status CHECK (status IN ('PENDING_INVITE','ACTIVE','BLOCKED','REMOVED')),
    CONSTRAINT chk_invite_token_hash CHECK (invite_token_hash IS NULL OR invite_token_hash ~ '^[a-f0-9]{64}$')
);
CREATE INDEX IF NOT EXISTS idx_company_user_company_id ON company_user(company_id);
CREATE INDEX IF NOT EXISTS idx_company_user_user_id ON company_user(user_id);
CREATE INDEX IF NOT EXISTS idx_company_user_status ON company_user(status);
CREATE UNIQUE INDEX IF NOT EXISTS uq_company_user_invite_token ON company_user(invite_token_hash) WHERE invite_token_hash IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_company_user_invite_expires ON company_user(invite_expires_at) WHERE invite_expires_at IS NOT NULL;

-- company_user_role: N:N membership ↔ role
CREATE TABLE IF NOT EXISTS company_user_role (
    company_user_id UUID NOT NULL REFERENCES company_user(id) ON DELETE CASCADE,
    role_id        UUID NOT NULL REFERENCES role(id) ON DELETE RESTRICT,
    assigned_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (company_user_id, role_id)
);
CREATE INDEX IF NOT EXISTS idx_company_user_role_role_id ON company_user_role(role_id);

-- Nota BaseEntity ghost: create_at_legacy/update_at_legacy não criadas (greenfield); entities remapeiam via @AttributeOverrides ghost.
```

### Concurrency & Consistency
| Entity | Operation | Strategy | Rationale |
|--------|-----------|----------|-----------|
| app_user | create (lower(email) unique) | Pessimistic DB unique `LOWER(email)` + `DataIntegrityViolationException → 409` | Corrida `existsByEmailLower` não garante; DB fonte da verdade |
| company_user | invite (company_id+user_id unique, invite_token unique) | Pessimistic unique constraints + `SELECT FOR UPDATE` opcional em `findByCompanyIdAndUserId` | Evita invite duplicado concorrente |
| company_user | accept (token single-use) | Optimistic + `invite_token_hash` unique + `UPDATE ... WHERE status=PENDING_INVITE AND invite_expires_at > NOW()` | Evita double-accept race; token clear após update |
| company_user | block per-tenant | Optimistic `@Version` SHOULD ou `updatedAt` check | Lost update guard |
| app_user | block global | Pessimistic + `global_status` CHECK | Global ban é P1, sem corrida tolerada |
| role | seed | `ON CONFLICT DO NOTHING` | Idempotente |

---

## 6. Event Model, Integrations & Messaging Isolation

- **Messaging Isolation**: Futuro RabbitMQ exchange `atlas.identity` com routingKey `user.{globalStatus}.created` + header `companyId`; consumer filtra por `companyId`. Nesta phase, events in-memory NoOp via `DomainEventPublisher` port.
- **Delivery Guarantee**: Outbox deferred; nesta phase `publisher.publish()` dentro de `@Transactional` com log; futuro `identity_outbox` table + Quartz polling + `RabbitTemplate` confirms.
- **Event Registry**:

| Event Name | Producer | Consumer(s) | Payload Structure | Idempotency Key | Quando |
|------------|----------|-------------|-------------------|-----------------|--------|
| UserCreated | `UserService.create()` | `audit` | `{ userId:UUID, email:String lower, name:String, globalStatus:ACTIVE|INVITED, occurredAt:Instant }` | `userId` | Pós `app_user` save |
| UserInvited | `CompanyUserService.invite()` | `notification` (email), `audit` | `{ userId, companyId, email, inviteTokenHash, inviteExpiresAt, invitedBy:UUID, occurredAt }` (rawToken só via email, não no event payload persisted) | `companyId+userId+inviteTokenHash` | Pós `company_user PENDING_INVITE` |
| UserAccepted | `CompanyUserService.accept()` | `audit`, `notification` | `{ userId, companyId, occurredAt }` | `companyId+userId` | Pós status `ACTIVE` |
| CompanyUserBlocked | `CompanyUserService.block()` | `audit` | `{ companyUserId, companyId, userId, previousStatus, newStatus:BLOCKED, reason, occurredAt }` | `companyUserId+updatedAt` | `ACTIVE→BLOCKED` |
| CompanyUserUnblocked | `unblock()` | `audit` | `{ companyUserId, newStatus:ACTIVE, occurredAt }` | `companyUserId+updatedAt` | `BLOCKED→ACTIVE` |
| UserBlockedGlobal | `UserService.blockGlobal()` | `audit`, `identity` (invalidar JWTs) | `{ userId, previousStatus, newStatus:BLOCKED_GLOBAL, reason, occurredAt }` | `userId` | `*→BLOCKED_GLOBAL` |
| UserLoggedIn | `AuthService.login()` | `audit` | `{ userId, companyId, occurredAt, ip }` | `userId+companyId+occurredAt` | Pós JWT gerado |

- **api contracts (events)**: `api/event/UserCreatedEvent.java` etc. (record/POJO) com `DomainEvent` marker.
- **impl**: `impl/event/DomainEventPublisher` interface em `api`, `NoOpDomainEventPublisher` em `impl`.

---

## 7. Invariants & Property-Based Testing (PBT)

### 7.1 Entity Invariants
| Entity | Property (Invariant) | Description | Validação |
|--------|----------------------|-------------|-----------|
| User | `email` lower unique 2..255, RFC5321 + lower trim | `Email.of(email)` normaliza `toLowerCase().trim()` + regex + `UNIQUE LOWER(email)` DB | `@Email @NotBlank @Size(2,255)` DTO + VO + 409 |
| User | `name` 2..120, NotBlank trim | Nome humano, sem blank, `char_length 2..120` | `@NotBlank @Size(2,120)` + DB CHECK |
| User | `passwordHash` BCrypt 60, nunca plaintext | `BCryptPasswordEncoder.encode(raw)` → `$2a$10$...` 60 chars; `matches` constant-time | `LocalAuthenticationProvider.hash()` |
| User | `globalStatus ∈ {ACTIVE,INVITED,BLOCKED_GLOBAL}` | `EnumType.STRING` + CHECK | `@NotNull` + DB |
| CompanyUser | `companyId` FK company.id, updatable=false | `UUID` FK `company(id)`, `@Column(updatable=false)` | `CompanyService.existsById()` + FK |
| CompanyUser | `userId` FK app_user.id, unique per tenant | `UNIQUE (company_id, user_id)` | DB unique + service 409 |
| CompanyUser | `status ∈ {PENDING_INVITE,ACTIVE,BLOCKED,REMOVED}` | `EnumType.STRING` + CHECK | `@NotNull` + DB |
| CompanyUser | `inviteTokenHash` SHA256 64hex unique, NULL após accept | `^[a-f0-9]{64}$` + `UNIQUE WHERE NOT NULL` + TTL 72h | `SecureRandom` + `MessageDigest SHA-256` |
| CompanyUser | `inviteExpiresAt = createdAt + 72h` quando PENDING_INVITE | `TIMESTAMPTZ`, `expiresAt > NOW()` para accept válido | Service check |
| CompanyUser | `createdAt/updatedAt` NOT NULL & `updatedAt >= createdAt` | Auditoria server-side | `@PrePersist/@PreUpdate` |
| Role | `code` unique, `type ∈ {PLATFORM,COMPANY}` | Seed 4 roles, `UNIQUE code` | DB + `RoleService` |
| CompanyUserRole | PK `(companyUserId, roleId)` | N:N | DB PK |

### 7.2 Workflow & State Invariants
- **User globalStatus machine**: `INVITED → ACTIVE` (via accept ou direct create), `ACTIVE → BLOCKED_GLOBAL` (PLATFORM_ADMIN), `BLOCKED_GLOBAL → ACTIVE` (unblock), `INVITED → ACTIVE` (accept). `BLOCKED_GLOBAL` bloqueia login em qualquer tenant.
- **CompanyUser machine**: `PENDING_INVITE → ACTIVE` (accept + password), `PENDING_INVITE → BLOCKED` (block before accept), `PENDING_INVITE → REMOVED` (cancel), `ACTIVE → BLOCKED` (block per-tenant), `BLOCKED → ACTIVE` (unblock), `ACTIVE → REMOVED` (remove). `REMOVED` é terminal para membership (re-invite cria novo).
- **Invite single-use**: `inviteTokenHash` não nulo apenas quando `PENDING_INVITE`; após `accept` → `NULL` + `status=ACTIVE`. Segundo `accept` com mesmo token → 404/410.
- **TTL 72h**: `accept` com `inviteExpiresAt < NOW()` → 410 `InviteExpiredException`; `invite` regenera token se já `PENDING_INVITE` mas expirado.
- **Email immutability**: `email` único global lower; `PUT /internal/users/{id}` não altera `email` sem verificação adicional (SHOULD requer re-confirmação; nesta phase `email updatable=false` ou exige PLATFORM_ADMIN).
- **Tenant isolation**: `∄ companyUser A != B com A.companyId != currentCompanyId ∧ visível para COMPANY_ADMIN_A` (IDOR guard).
- **Login**: `login(email,password,companyId)` succeed IFF `app_user.globalStatus != BLOCKED_GLOBAL` ∧ `company_user.status == ACTIVE` ∧ `BCrypt matches` ∧ `companyId` membership exists.

### 7.3 Generator Constraints (Testing Data — PBT)
| Field | Type | Range / Regex / Constraint | PBT Goal |
|-------|------|---------------------------|----------|
| email | String | `faker.internet().emailAddress().toLowerCase()` + `Email.of` | lower unique + Email VO |
| name | String | `faker.name().fullName()` 2..120 | name invariant |
| password raw | String | `8..128` chars, `@Size(8,128)` | BCrypt happy path |
| passwordHash | String | `BCrypt 60` `$2a$10$...` | hash invariant |
| globalStatus | UserGlobalStatus | `ACTIVE` default, `INVITED` para invite flow | status PBT |
| companyId | UUID | `CompanyFake.fake().getId()` | FK exists |
| inviteToken raw | String | `SecureRandom 32 bytes → hex 64` `^[a-f0-9]{64}$` | SHA256 token |
| inviteTokenHash | String | `SHA256(raw) hex 64` | hash storage |
| inviteExpiresAt | Instant | `NOW()+72h` | TTL 72h |
| role code | RoleCode | `COMPANY_ADMIN/COMPANY_MEMBER` random | RBAC PBT |

---

## 8. Functional Requirements & Core Journeys

### 8.1 Requisitos Funcionais (MUST)

| ID | Requisito | Critério Aceitação (Given/When/Then) |
|----|-----------|--------------------------------------|
| FR-01 | Criar User global (PLATFORM_ADMIN) | Given `UserSaveDTO` válido `{email,name,password}`, When `POST /internal/users`, Then 201 `UserResponseDTO` com `id UUID`, `email lower`, `globalStatus ACTIVE`, `createdAt` server-side; `passwordHash` nunca retorna |
| FR-02 | Email lower unique | Given `email lower` já existe, When create, Then 409 `UserConflictException` |
| FR-03 | Invite per-tenant | Given `InviteDTO {email,name,companyId,roleCodes:[COMPANY_MEMBER]}`, tenant exists, When `POST /internal/company-users/invite` (COMPANY_ADMIN), Then 201 `CompanyUserResponseDTO` com `status PENDING_INVITE`, `inviteToken 64hex` (dev) + `inviteExpiresAt NOW+72h`, `app_user INVITED` se email novo senão reutiliza |
| FR-04 | Invite duplicado per-tenant | Given `companyId+userId` já `PENDING_INVITE` não expirado, When invite again, Then 409 `CompanyUserConflictException` |
| FR-05 | Accept invite | Given `InviteAcceptDTO {token 64hex, password 8..128}`, token SHA256 matches + `PENDING_INVITE` + `expiresAt> NOW()`, When `POST /internal/company-users/accept` (public), Then 200 `CompanyUser ACTIVE`, `app_user globalStatus ACTIVE` (se era INVITED), `passwordHash BCrypt` set, `inviteTokenHash NULL` |
| FR-06 | Accept expirado/inválido | Given token não existe / expirado / já usado, When accept, Then 404/410 `InviteNotFound/InviteExpiredException` |
| FR-07 | Block per-tenant | Given `company_user ACTIVE|PENDING_INVITE`, When `POST /internal/company-users/{id}/block {reason}` (COMPANY_ADMIN own tenant), Then 200 `status BLOCKED`; login naquele tenant → 403; outros tenants se ACTIVE → login OK |
| FR-08 | Block global | Given `app_user ACTIVE|INVITED`, When `POST /internal/users/{id}/block-global {reason}` (PLATFORM_ADMIN), Then 200 `globalStatus BLOCKED_GLOBAL`; login em QUALQUER tenant → 403 Globally blocked |
| FR-09 | Login companyId→JWT RS256 | Given `LoginDTO {email,password,companyId}`, BCrypt matches + `globalStatus!=BLOCKED_GLOBAL` + `company_user.status==ACTIVE` para aquele tenant, When `POST /internal/auth/login`, Then 200 `LoginResponseDTO {accessToken JWT RS256, expiresIn 900}` com claims `sub=userId, company_id=companyId, roles=[...], iss/aud/exp/alg RS256`; senão 401/403 |
| FR-10 | Login sem membership | Given `companyId` sem `company_user ACTIVE`, When login, Then 403 `TenantMembershipNotFound` |
| FR-11 | Listagem User paginada isolation | Given N users, When `GET /internal/users/filter?page=0&size=20&name=foo&email=bar&globalStatus=ACTIVE` (PLATFORM_ADMIN → todos; COMPANY_ADMIN → apenas users com company_user em seu tenant via join), Then 200 `Page<UserResponseDTO>` JPQL parametrizada + `@EntityGraph` distinct; PLATFORM_SUPPORT read-only |
| FR-12 | Listagem CompanyUser paginada isolation | Given N company_users, When `GET /internal/company-users/filter?page=0&size=20&status=ACTIVE&companyId=X` (COMPANY_ADMIN own → só own tenant; PLATFORM_ADMIN → filtra por companyId param ou todos), Then 200 `Page<CompanyUserResponseDTO>` com `WHERE company_id = currentCompanyId` se não platform; IDOR `GET /internal/company-users/{id_other_tenant} → 403` |
| FR-13 | Validação | Given DTO com `email inválido`, `name 1 char`, `password 7 chars`, When POST, Then 400/406 `MethodArgumentNotValidException` com `fieldErrors` |
| FR-14 | RBAC | Given JWT sem `USER_WRITE/USER_INVITE/COMPANY_USER_WRITE`, When POST invite/block, Then 403; sem token 401; `accept/login` public 200 |
| FR-15 | Auditoria | Given JWT `sub`, When create/invite/block, Then `createdBy = sub` + `createdAt/updatedAt` server-side |

### 8.2 Requisitos SHOULD (fora MUST, nullable)
| ID | Requisito | Critério |
|----|-----------|----------|
| FR-16 | Unblock per-tenant | `POST /internal/company-users/{id}/unblock` (COMPANY_ADMIN) `BLOCKED→ACTIVE` 200 |
| FR-17 | Unblock global | `POST /internal/users/{id}/unblock-global` (PLATFORM_ADMIN) `BLOCKED_GLOBAL→ACTIVE` 200 |
| FR-18 | Remove membership | `DELETE /internal/company-users/{id}` (COMPANY_ADMIN) `→ REMOVED` 204 |
| FR-19 | Re-invite após REMOVED/expired | Invite após `REMOVED` ou `expiresAt< NOW()` cria novo `PENDING_INVITE` com novo token 72h |

### 8.3 Core Journeys

```mermaid
journey
    title Tenant Admin — Convidar e Ativar Membro
    section Invite
      COMPANY_ADMIN POST /internal/company-users/invite email+companyId: 5: Admin
      Sistema cria app_user INVITED + company_user PENDING_INVITE 72h: 5: System
      Retorna token 64hex (dev) / envia email (prod): 5: System
    section Accept
      Convidado POST /internal/company-users/accept token+password: 5: Guest
      Sistema valida SHA256 + TTL + ACTIVE: 5: System
      Login POST /internal/auth/login companyId → JWT company_id: 5: Guest
    section Block
      COMPANY_ADMIN block per-tenant: 5: Admin
      Login bloqueado naquele tenant: 5: Guest
      PLATFORM_ADMIN block global: 5: Platform
      Login bloqueado em todos tenants: 5: Guest
```

```mermaid
sequenceDiagram
    participant C as Client (internal)
    participant W as CompanyUserController
    participant F as CompanyContextFilter
    participant S as CompanyUserService
    participant U as UserService
    participant A as AuthenticationProvider
    participant R as CompanyUserRepository
    participant DB as PostgreSQL
    participant E as DomainEventPublisher
    C->>W: POST /internal/company-users/invite {email,name,companyId,roles}
    F->>F: resolve CompanyContext.currentCompanyId from JWT company_id claim
    W->>W: @HasPermission(USER_INVITE) + @Valid
    W->>S: invite(dto)
    S->>U: findOrCreate app_user by lower(email) → INVITED if new
    S->>S: generate rawToken CSPRNG 32B hex64 + sha256 + expiresAt NOW+72h
    S->>R: save(company_user PENDING_INVITE, inviteTokenHash, expiresAt)
    R->>DB: INSERT company_user (company_id FK company.id, user_id, status, invite_token_hash UNIQUE, invite_expires_at) 
    S->>E: publish(UserInvited)
    S-->>W: CompanyUser + rawToken
    W-->>C: 201 Created + CompanyUserResponseDTO + inviteToken (dev)
    Note over C,E: Accept flow
    C->>W: POST /internal/company-users/accept {token, password}
    W->>S: accept(token, password)
    S->>R: findByInviteTokenHash(sha256(token))
    R->>DB: SELECT WHERE invite_token_hash = sha256 AND status=PENDING_INVITE AND invite_expires_at > NOW()
    S->>A: hash(password) → BCrypt
    S->>R: update company_user ACTIVE, inviteTokenHash=NULL, user ACTIVE, passwordHash
    S->>E: publish(UserAccepted)
    S-->>C: 200 CompanyUser ACTIVE
    Note over C,E: Login flow
    C->>W: POST /internal/auth/login {email,password,companyId}
    W->>A: authenticate(email,password,companyId)
    A->>DB: SELECT app_user JOIN company_user WHERE LOWER(email)=? AND company_id=? FOR isolation
    A->>A: BCrypt matches? + globalStatus != BLOCKED_GLOBAL? + tenantStatus == ACTIVE?
    A->>A: JwtProvider RS256 sign {sub, company_id, roles, iss/aud/exp}
    A-->>C: 200 LoginResponseDTO {accessToken, expiresIn}
```

### 8.4 Contratos `api` — Domain

```java
// backend/identity/api/src/main/java/br/com/fusionlf/ecm/identity/api/domain/User.java
package br.com.fusionlf.ecm.identity.api.domain;
import br.com.fusionlf.ecm.commons.api.domain.BaseDomain;
import br.com.fusionlf.ecm.commons.api.vo.Email;
import java.time.LocalDateTime; import java.util.UUID;
public class User extends BaseDomain {
  private Email email; // lower unique, NotNull
  private String name; // 2..120
  private String passwordHash; // BCrypt 60, NotNull
  private UserGlobalStatus globalStatus; // ACTIVE/INVITED/BLOCKED_GLOBAL
  private LocalDateTime updatedAt;
  private UUID createdBy;
  // getters/setters manuais, serialVersionUID
}
public enum UserGlobalStatus { ACTIVE, INVITED, BLOCKED_GLOBAL }
public enum CompanyUserStatus { PENDING_INVITE, ACTIVE, BLOCKED, REMOVED }
public enum RoleType { PLATFORM, COMPANY }

// backend/identity/api/src/main/java/br/com/fusionlf/ecm/identity/api/domain/CompanyUser.java
// G-01 FIX: padronizado para BaseDomain (ghost via BaseEntity @AttributeOverrides — ver ADR-006); id + createdAt/updatedAt herdados
public class CompanyUser extends BaseDomain {
  private UUID companyId; // FK company.id updatable=false
  private UUID userId; // FK app_user.id
  private CompanyUserStatus status;
  private String inviteTokenHash; // SHA256 64hex nullable
  private LocalDateTime inviteExpiresAt; // TTL 72h
  // id:UUID, createdAt:LocalDateTime, updatedAt:LocalDateTime, createdBy:UUID herdados de BaseDomain/BaseEntity ghost
  // getters/setters manuais, serialVersionUID
}

// backend/identity/api/src/main/java/br/com/fusionlf/ecm/identity/api/domain/Role.java
public class Role implements Serializable {
  private UUID id;
  private String code; // COMPANY_ADMIN etc
  private RoleType type;
  private String description;
  // getters/setters
}
public class CompanyUserRole implements Serializable {
  private UUID companyUserId;
  private UUID roleId;
}

// backend/identity/api/src/main/java/br/com/fusionlf/ecm/identity/api/service/AuthenticationProvider.java
public interface AuthenticationProvider {
  AuthResult authenticate(String email, String password, UUID companyId);
  String hash(String rawPassword);
  boolean matches(String rawPassword, String hash);
  boolean supports(String type); // "LOCAL" v1
  record AuthResult(UUID userId, UUID companyId, Set<String> roles, String token) {}
}
// backend/identity/api/src/main/java/br/com/fusionlf/ecm/identity/api/service/UserService.java
public interface UserService {
  User create(User user);
  User findById(UUID id);
  User blockGlobal(UUID userId, String reason);
  User unblockGlobal(UUID userId);
  Page<User> filter(UserFilter filter, Pageable pageable);
}
// backend/identity/api/src/main/java/br/com/fusionlf/ecm/identity/api/service/CompanyUserService.java
public interface CompanyUserService {
  CompanyUser invite(InviteCommand cmd); // email,name,companyId,roleCodes
  CompanyUser accept(String rawToken, String password);
  CompanyUser block(UUID companyUserId, String reason);
  CompanyUser unblock(UUID companyUserId);
  CompanyUser findById(UUID id);
  Page<CompanyUser> filter(CompanyUserFilter filter, Pageable pageable);
}
// backend/identity/api/src/main/java/br/com/fusionlf/ecm/identity/api/service/AuthService.java
public interface AuthService {
  LoginResponse login(String email, String password, UUID companyId);
}
// backend/identity/api/src/main/java/br/com/fusionlf/ecm/identity/api/service/RoleService.java
public interface RoleService { Role findByCode(String code); List<Role> findAll(); }
// Exceptions: UserException extends BaseException, UserNotFound(404), UserConflict(409), InviteNotFound(404), InviteExpired(410), TenantMembershipNotFound(403), GloballyBlocked(403), TenantBlocked(403)
// Converters: UserConverter toEntity/toDomain manual, CompanyUserConverter, RoleConverter
// Specifications: UserSpecification createFilter(UserFilter), CompanyUserSpecification createFilter(CompanyUserFilter) + tenant isolation predicate
```

### 8.5 Contratos `web` — DTOs + Controllers (`internal` sem versionamento)

```java
// UserSaveDTO — input
public class UserSaveDTO implements Serializable {
  @NotBlank @Email @Size(max=255) String email;
  @NotBlank @Size(min=2,max=120) String name;
  @NotBlank @Size(min=8,max=128) String password;
}
// UserResponseDTO — projeção explícita, nunca entity
public class UserResponseDTO implements Serializable {
  UUID id; String email; String name; UserGlobalStatus globalStatus;
  LocalDateTime createdAt; LocalDateTime updatedAt; UUID createdBy;
}
// InviteDTO
public class InviteDTO implements Serializable {
  @NotBlank @Email String email;
  @NotBlank @Size(min=2,max=120) String name;
  @NotNull UUID companyId;
  @NotEmpty List<String> roleCodes; // COMPANY_MEMBER etc
}
// InviteAcceptDTO (public)
public class InviteAcceptDTO implements Serializable {
  @NotBlank @Pattern(regexp="^[a-f0-9]{64}$") String token;
  @NotBlank @Size(min=8,max=128) String password;
}
// BlockDTO
public class BlockDTO implements Serializable {
  @Size(max=512) String reason;
}
// LoginDTO (public)
public class LoginDTO implements Serializable {
  @NotBlank @Email String email;
  @NotBlank String password;
  @NotNull UUID companyId;
}
// LoginResponseDTO
public class LoginResponseDTO implements Serializable {
  String accessToken; // JWT RS256
  long expiresIn; // 900
  String tokenType; // Bearer
}
// CompanyUserResponseDTO
public class CompanyUserResponseDTO implements Serializable {
  UUID id; UUID companyId; UUID userId; CompanyUserStatus status;
  String inviteToken; // só em dev invite response, null em list
  LocalDateTime inviteExpiresAt; LocalDateTime createdAt; LocalDateTime updatedAt;
  List<String> roles;
}
// Filter DTOs
public class UserFilterDTO { String name; String email; UserGlobalStatus globalStatus; }
public class CompanyUserFilterDTO { UUID companyId; CompanyUserStatus status; UUID userId; }
// Pageable: ?page=0&size=20 cap 100 default 20

// --- Controllers internal sem versionamento ---
@RestController @RequestMapping("/internal/users")
@Tag(name="Users") @SecurityRequirement(name="Authorization")
public class UserController extends AbstractController {
  @PostMapping @HasPermission("USER_WRITE") ResponseEntity<UserResponseDTO> create(@Valid @RequestBody UserSaveDTO dto);
  @GetMapping("/{id}") @HasPermission("USER_READ") ResponseEntity<UserResponseDTO> findById(@PathVariable UUID id);
  @GetMapping("/filter") @HasPermission("USER_READ") ResponseEntity<Page<UserResponseDTO>> filter(@Valid UserFilterDTO filter, @PageableDefault(size=20) Pageable pageable);
  @PostMapping("/{id}/block-global") @HasPermission("USER_BLOCK") ResponseEntity<UserResponseDTO> blockGlobal(@PathVariable UUID id, @Valid @RequestBody BlockDTO dto); // GAP-02: rate limit 10/min por requester PLATFORM_ADMIN (atlas:rate:block-global:{userId} EX 60) → 429
  @PostMapping("/{id}/unblock-global") @HasPermission("USER_BLOCK") ResponseEntity<UserResponseDTO> unblockGlobal(@PathVariable UUID id);
  @PutMapping("/{id}") @HasPermission("USER_WRITE") ResponseEntity<UserResponseDTO> update(@PathVariable UUID id, @Valid @RequestBody UserSaveDTO dto);
}

@RestController @RequestMapping("/internal/company-users")
@Tag(name="CompanyUsers") @SecurityRequirement(name="Authorization")
public class CompanyUserController extends AbstractController {
  @PostMapping("/invite") @HasPermission("USER_INVITE") ResponseEntity<CompanyUserResponseDTO> invite(@Valid @RequestBody InviteDTO dto);
  @PostMapping("/accept") ResponseEntity<CompanyUserResponseDTO> accept(@Valid @RequestBody InviteAcceptDTO dto); // public, sem @HasPermission — GAP-01: rate limit 10/min por IP (atlas:rate:accept:{ip} EX 60) + 3/min por tokenHash (atlas:rate:accept:token:{sha256(token)} EX 60) → 429
  @GetMapping("/{id}") @HasPermission("COMPANY_USER_READ") ResponseEntity<CompanyUserResponseDTO> findById(@PathVariable UUID id);
  @GetMapping("/filter") @HasPermission("COMPANY_USER_READ") ResponseEntity<Page<CompanyUserResponseDTO>> filter(@Valid CompanyUserFilterDTO filter, @PageableDefault(size=20) Pageable pageable);
  @PostMapping("/{id}/block") @HasPermission("COMPANY_USER_WRITE") ResponseEntity<CompanyUserResponseDTO> block(@PathVariable UUID id, @Valid @RequestBody BlockDTO dto); // GAP-02: rate limit 30/min por companyId+requester (atlas:rate:block:{companyId}:{userId} EX 60) → 429
  @PostMapping("/{id}/unblock") @HasPermission("COMPANY_USER_WRITE") ResponseEntity<CompanyUserResponseDTO> unblock(@PathVariable UUID id);
  @DeleteMapping("/{id}") @HasPermission("COMPANY_USER_WRITE") ResponseEntity<Void> remove(@PathVariable UUID id);
}

@RestController @RequestMapping("/internal/auth")
@Tag(name="Auth")
public class AuthController {
  @PostMapping("/login") ResponseEntity<LoginResponseDTO> login(@Valid @RequestBody LoginDTO dto); // public, rate-limited 10/min por IP (atlas:rate:auth:login:{ip} EX 60) → 429 + GAP-03: account lockout 5 falhas consecutivas por lower(email) (atlas:login:fail:{emailHash} TTL 15m, LoginAttemptService) → 423 AccountLocked (Retry-After 900), reset no sucesso
  @PostMapping("/logout") @HasPermission("AUTH_LOGIN") ResponseEntity<Void> logout(); // SHOULD
}
// Helpers: buildSuccessResponseCreated(201), buildSuccessResponse(200). Erros: 400/404/409/401/403/410/423/429 via ControllerExceptionHandler (ValidationError 406, ObjectNotFound 400, Auth 403, token 401, conflict 409, expired 410, AccountLocked 423, TooManyRequests 429).
// Rate limiting & lockout (GAP-01/02/03) — tabela resumo:
// | Endpoint | Limite | Chave Redis | Status | Impl |
// |----------|--------|-----------|--------|------|
// | POST /internal/company-users/accept | 10/min por IP + 3/min por tokenHash | atlas:rate:accept:{ip} + atlas:rate:accept:token:{sha256} EX 60 | 429 | CompanyUserController + RedisRateLimiter (SETNX) stub InMemory |
// | POST /internal/company-users/{id}/block | 30/min por companyId+requester | atlas:rate:block:{companyId}:{userId} EX 60 | 429 | CompanyUserController + RedisRateLimiter |
// | POST /internal/users/{id}/block-global | 10/min por requester PLATFORM_ADMIN | atlas:rate:block-global:{userId} EX 60 | 429 | UserController + RedisRateLimiter |
// | POST /internal/auth/login | 10/min por IP + lockout 5 falhas/15m por email | atlas:rate:auth:login:{ip} EX 60 + atlas:login:fail:{emailHash} TTL 15m (INCR/DEL) | 429 / 423 | AuthController + LoginAttemptService (isLocked/recordFailure/reset) em identity/impl/service/LoginAttemptService.java |
```

### 8.6 Mapper

- `UserDomainMapper` (api) `of()` + `toEntity(domain)/toDomain(entity)` — manual, nunca MapStruct; `Email` normalizado `lower`; `PasswordHash` não mapeado para DTO (never return).
- `CompanyUserDomainMapper` + `RoleMapper`
- `UserWebMapper` (web) `of()` + `toDomain(SaveDTO)/toResponseDTO(domain)` + `toDTO`; `CompanyUserWebMapper` com `inviteToken` só em invite dev.

### 8.7 Test Strategy

- **Unit** (`identity/impl/src/test/java`): `UserServiceImplTest`, `CompanyUserServiceImplTest`, `AuthServiceImplTest` (`@ExtendWith(MockitoExtension.class)`) com `Fake` (`UserFake.fake()/fakeDTO()/fakeEntity()`, `CompanyUserFake`), mock `UserRepository`, `CompanyUserRepository`, `CompanyService` (tenant exists), `AuthenticationProvider`, `JwtProvider`; cobrir happy, `existsByEmailLower` conflict → `UserConflictException`, invite token SHA256 64hex TTL 72h, accept expired/invalid, block per-tenant vs global, login company_id isolation, `BaseEntity` ghost `prePersistCompany`.
- **Integration** (`integration-test` ou `bootstrap/src/test`): `UserControllerIT`, `CompanyUserControllerIT`, `AuthControllerIT extends AbstractIT` (Testcontainers `postgres:16-alpine`), `POST /internal/users 201`, `POST /internal/company-users/invite 201`, `POST /internal/company-users/accept 200`, `POST /internal/users/{id}/block-global 200`, `POST /internal/company-users/{id}/block 200`, `POST /internal/auth/login 200 JWT company_id claim`, `GET /internal/users/filter 200 paginado`, `GET /internal/company-users/filter 200 isolation`, `POST duplicate lower(email) 409`, `POST invite duplicate 409`, `accept expired 410`, `login wrong tenant 403`, `401/403` via `JwtTestHelper`/`DatabaseCleaner.reset()`.
- **Coverage**: service 80%, domain (VOs/converters) 90%; `mvn test` + `mvn verify -Pintegration` no harness gate.

### 8.8 Fluxos Detalhados

**Invite → Accept → Login**:
1. `COMPANY_ADMIN` (JWT com `company_id=A`+`COMPANY_ADMIN`) → `POST /internal/company-users/invite {email:test@example.com, name: Foo, companyId:A, roleCodes:[COMPANY_MEMBER]}` → `@HasPermission(USER_INVITE)` + `@Valid` → `CompanyUserService.invite()` → `CompanyService.existsById(A)` → `UserRepository.findByLowerEmail(lower)` → se não existe cria `app_user INVITED` + `passwordHash dummy BCrypt`; se existe reutiliza → gera `rawToken CSPRNG 32B hex64` + `tokenHash SHA256` + `expiresAt NOW+72h` → `company_userRepository.save(PENDING_INVITE, tokenHash, expiresAt)` + `company_user_role` insert → publish `UserInvited` → retorna `201` + `CompanyUserResponseDTO` com `inviteToken raw` (dev).
2. Convidado → `POST /internal/company-users/accept {token:64hex, password: 8..128}` (public, sem JWT) → `CompanyUserService.accept()` → `sha256(token)` + `findByInviteTokenHash` → valida `status PENDING_INVITE` + `expiresAt > NOW()` else `410` → `AuthenticationProvider.hash(password)` BCrypt → `company_user status ACTIVE, inviteTokenHash NULL` + `app_user globalStatus ACTIVE, passwordHash` → publish `UserAccepted` → `200`.
3. Convidado → `POST /internal/auth/login {email, password, companyId:A}` (public) → `AuthService.login()` → `AuthenticationProvider.authenticate()` → lookup `app_user JOIN company_user WHERE lower(email)=? AND company_id=A` → `if not found 403 Membership not found` → `if globalStatus BLOCKED_GLOBAL 403` → `if tenantStatus != ACTIVE 403 Tenant blocked` → `BCrypt matches? else 401` → `JwtProvider.signRS256({sub:userId, company_id:companyId, roles, iss, aud, exp 15m})` → `200 {accessToken, expiresIn 900}`.
4. Client usa `Authorization: Bearer <JWT>` com `company_id` claim → `CompanyContextFilter` resolve `currentCompanyId` → `GET /internal/company-users/filter` filtra `WHERE company_id = currentCompanyId` (PLATFORM_ADMIN bypass).

**Block per-tenant vs global**:
- `COMPANY_ADMIN tenant A POST /internal/company-users/{id_B_of_tenant_A}/block` → `CompanyUserService.block()` ownership check `companyId == currentCompanyId` → `PENDING_INVITE|ACTIVE → BLOCKED` → login tenant A `403 Tenant blocked`, tenant B se ACTIVE ainda `200`.
- `PLATFORM_ADMIN POST /internal/users/{userId}/block-global` → `UserService.blockGlobal()` → `globalStatus BLOCKED_GLOBAL` → login qualquer tenant `403 Globally blocked`.

---

## 9. Test Strategy (Cross-reference)

Ver 8.7. Gates: `mvn clean install -Dintegration.test.skip=false -Pintegration` → 0 falhas (H1 harness-continuous); `fullstack-code-reviewer` zero 🔴; `spec-review` gaps 🔴 corrigidos antes de `generate-plan`.

---

## 10. Non-Functional Requirements

| NFR | Target | Como validar |
|-----|--------|--------------|
| Performance login | <200ms p95 (BCrypt 10-12 + 1 SELECT JOIN) | `JMH` + IT benchmark |
| Availability | 99.9% (monólito modular) | Health `/actuator/health` |
| Security | OWASP ASVS L2, zero CVE alta | `security-review` + `fullstack-code-reviewer` |
| Scalability | 10x tenants (100k users, 500k company_user) | Pagination cap 100, índices `LOWER(email)`, `company_id`, `invite_token` |
| Observability | Logs `UserCreated/Invited/Accepted/Blocked` + `requestId` | SLF4J + MDC |

---

## 11. Risks & Mitigations (Resumo)

Ver PROPOSAL §6 + ADR trade-offs. Risco crítico `cross-tenant leak` mitigado por `CompanyContext` + `Specification` + IT IDOR.

---

## 12. Open Issues / Questions

- Refresh token rotation + Redis blocklist — phase 2 (não bloqueia MUST).
- Email sending real (SMTP) — phase 2 via `notification` BC (invite dev retorna token).
- OAuth2 provider — phase 2, interface pronta.
- MFA TOTP — roadmap.

---

## 13. Delta Specs

> **Feature ID**: `identity-rich-user`
> **SPEC Source**: `.spec/backend/identity-rich-user/SPEC.md`

### Delta: `.doc/arquitetura-backend.md`

#### MODIFIED
> **Seção alvo**: `## Bounded Context Identity` / `## Módulos`
```
### BC Identity — Rich User Multi-Tenant (api puro + AuthenticationProvider)
- **Módulos**: `identity/api` (User + UserGlobalStatus, CompanyUser + CompanyUserStatus, Role + RoleType + CompanyUserRole, AuthenticationProvider interface, UserService/CompanyUserService/AuthService/RoleService, UserConverter/CompanyUserConverter, UserSpecification/CompanyUserSpecification, exceptions), `identity/impl` (UserEntity/CompanyUserEntity/RoleEntity/CompanyUserRoleEntity, UserRepository/CompanyUserRepository/RoleRepository, UserDomainMapper, UserServiceImpl/CompanyUserServiceImpl/AuthServiceImpl/JwtProvider RS256, infra/auth LocalAuthenticationProvider BCrypt, context/CompanyContext ThreadLocal + CompanyContextFilter), `identity/dbupdate` (Flyway V20260903002__create_identity.sql: app_user, company_user, role, company_user_role, FK company.id, lower(email) unique, invite_token SHA256 unique, TIMESTAMPTZ), `identity/web/internal` (UserController, CompanyUserController, AuthController sem versionamento, DTOs UserSave/Response, Invite/InviteAccept, Block, Login/Response, CompanyUserResponse, UserWebMapper, paginação cap 100 default 20).
- **Isolation**: Shared-schema row-level (ADR-001); app_user global, company_user company_id FK company.id; CompanyContext ThreadLocal + JWT company_id claim RS256; toda query CompanyUser filtra companyId; PLATFORM_ADMIN bypass.
- **Auth**: AuthenticationProvider interface em api, Local BCrypt v1 em impl, OAuth2 futuro; JwtProvider RS256 company_id claim; BCrypt strength 10-12.
```

### Delta: `.doc/especificacao-sistema.md`

#### MODIFIED
> **Seção alvo**: `## Entidade User` / `## Entidade CompanyUser` / `## Fluxos IAM`
```
### Entidade User (global)
- **Atributos MUST**: id UUID PK, email VARCHAR(255) lower unique, name VARCHAR(120) 2..120, passwordHash VARCHAR(255) BCrypt 60, globalStatus ACTIVE/INVITED/BLOCKED_GLOBAL, createdAt TIMESTAMPTZ, updatedAt TIMESTAMPTZ, createdBy UUID.
- **Invariantes**: email lower trim + regex, name 2..120, passwordHash BCrypt, globalStatus STRING.
### Entidade CompanyUser (membership per-tenant)
- **Atributos MUST**: id UUID PK, companyId UUID FK company.id updatable=false, userId UUID FK app_user.id, status PENDING_INVITE/ACTIVE/BLOCKED/REMOVED, inviteTokenHash VARCHAR(64) SHA256 unique nullable, inviteExpiresAt TIMESTAMPTZ TTL 72h, createdAt/updatedAt TIMESTAMPTZ, UNIQUE(companyId,userId).
- **Invariantes**: status STRING, token 64hex SHA256 single-use, TTL 72h, REMOVED terminal.
### Entidade Role / CompanyUserRole
- **Role**: id UUID PK, code UNIQUE (PLATFORM_ADMIN/PLATFORM_SUPPORT/COMPANY_ADMIN/COMPANY_MEMBER), type PLATFORM/COMPANY, seed 4.
- **CompanyUserRole**: PK (companyUserId, roleId).
### Fluxos MUST
- **Invite**: POST /internal/company-users/invite (USER_INVITE) → app_user INVITED + company_user PENDING_INVITE + token 64hex TTL 72h.
- **Accept**: POST /internal/company-users/accept (public) token+password → ACTIVE, BCrypt, clear token.
- **Block per-tenant**: POST /internal/company-users/{id}/block (COMPANY_USER_WRITE) → BLOCKED (só tenant).
- **Block global**: POST /internal/users/{id}/block-global (USER_BLOCK PLATFORM_ADMIN) → BLOCKED_GLOBAL (todos tenants).
- **Login**: POST /internal/auth/login (public) email+password+companyId → JWT RS256 company_id claim (checa global + tenant status + BCrypt).
- **Listagem**: GET /internal/users/filter + GET /internal/company-users/filter paginados (cap 100 default 20) com isolation companyId.
```

### Delta: `.agents/rules/backend-coding-standards.md`

#### MODIFIED
> **Seção alvo**: `## Domain Module (api)` / `## Infra Adapters` / `## Pacotes` / `## Controller (web)`
```
- **Identity BC**: api contém User/CompanyUser/Role + enums separados cada arquivo (CompanyUser extends BaseDomain — id + createdAt/updatedAt via BaseEntity ghost ADR-006, G-01), AuthenticationProvider interface pura (sem spring-security-crypto), UserService/CompanyUserService/AuthService + LoginAttemptService (GAP-03), converters, specs.
- **Auth**: AuthenticationProvider.hash/matches com BCrypt strength 10-12 em impl/infra/auth; JwtProvider RS256 com company_id claim obrigatório; invite token SHA256 64hex opaco TTL 72h via SecureRandom.
- **Rate limiting & lockout (GAP-01/02/03)**: Redis SETNX/INCR EX 60 com chaves atlas:rate:accept:{ip}, atlas:rate:accept:token:{hash}, atlas:rate:block:{companyId}:{userId}, atlas:rate:block-global:{userId}, atlas:login:fail:{emailHash} TTL 15m + LoginAttemptService em identity/impl; 429/423 via ControllerExceptionHandler.
- **Persistência**: @AttributeOverrides ghost columns para identity entities (ADR-006); TIMESTAMPTZ para createdAt/updatedAt; lower(email) via LOWER(email) unique index.
- **Web**: identity/web sem versionamento — controllers em web/internal (sem /v1) — @RequestMapping("/internal/...") (G-03 canônico para identity; company migrar de versionado para internal sem versão em tech-debt futuro).
```

### Delta: `AGENTS.md`

#### MODIFIED
> **Seção alvo**: `## Project Identity` / `## Repo Layout` / `## Estado atual`
```
- **BC identity**: antes `identity ainda só api (falta impl/dbupdate/web)` → agora `identity rico multi-tenant: app_user global + company_user membership + role/company_user_role + AuthenticationProvider Local BCrypt + invite/accept/block-per-tenant/block-global + login companyId→JWT RS256 company_id claim + listagem paginada isolation; api/impl/dbupdate/web/internal completos (sem versionamento internal), V20260903002, FK company.id, lower(email) unique, invite_token unique, BaseEntity fix`.
```

### Delta: `.doc/stacks.md` / `.agents/rules/security-standard.md` (informativo)

#### MODIFIED
> **Seção alvo**: `## Stack` / `## A02 Cryptographic Failures`
```
- **Identity**: BCrypt 10-12 para passwordHash, SHA256 para invite token, RS256 para JWT company_id, Rate limiting login/invite.
```

---

## 14. Traceability Matrix

| Requisito MUST | SPEC Section | Migration | API Contract | Web Contract | Teste |
|----------------|--------------|-----------|--------------|--------------|-------|
| User global UUID email lower unique name 2..120 passwordHash BCrypt globalStatus | §5 ERD + §7.1 + §8.4 | app_user LOWER(email) unique | User + UserGlobalStatus | UserSaveDTO/ResponseDTO | Unit + IT 409 lower |
| CompanyUser companyId FK company.id userId status PENDING_INVITE/ACTIVE/BLOCKED/REMOVED invite_token SHA256 64 TTL 72h | §5 + §7.1/7.2 | company_user FK + UNIQUE + CHECK | CompanyUser + CompanyUserStatus | InviteDTO/AcceptDTO | IT invite→accept |
| Role code COMPANY_ADMIN type PLATFORM/COMPANY + CompanyUserRole | §5 + §8.4 | role + company_user_role | Role + RoleType | roleCodes[] | IT seed |
| AuthenticationProvider interface Local BCrypt v1 OAuth2 futuro | ADR-005 + §8.4 | — | AuthenticationProvider | — | Unit mock |
| invite/accept | §8.1 FR-03/05 + §8.8 | invite_token_hash | CompanyUserService.invite/accept | POST /internal/company-users/invite /accept | IT sequence |
| block-per-tenant | FR-07 | status BLOCKED | CompanyUserService.block | POST /internal/company-users/{id}/block | IT |
| block-global | FR-08 | global_status BLOCKED_GLOBAL | UserService.blockGlobal | POST /internal/users/{id}/block-global | IT |
| login companyId→JWT RS256 company_id claim | FR-09 + ADR-005 | — | AuthService.login | POST /internal/auth/login → LoginResponseDTO | IT JWT claim |
| listagem paginada isolation | FR-11/12 + §3 IDOR | idx_company_user_company_id | filter(Pageable cap100) | GET /internal/users/filter, GET /internal/company-users/filter | IT IDOR 403 |
| TIMESTAMPTZ | §5 | created_at/updated_at TIMESTAMPTZ | — | — | — |
| BaseEntity fix | ADR-006 | ghost columns | — | — | SchemaValidator |

---

## 15. References

- `AGENTS.md` (Atlas ECM, monolito modular, bounded contexts, multi-tenancy)
- `.agents/rules/backend-coding-standards.md` (api/impl/dbupdate/web, BaseEntity, AbstractRepository)
- `.agents/rules/security-standard.md` (A01-A10, OWASP ASVS, JWT RS256, BCrypt)
- `.agents/rules/db-migration-flyway.md` (V{YYYYMMDD}{NNN})
- `backend/commons/api/domain/BaseDomain.java` (UUID, LocalDateTime)
- `backend/commons/impl/entity/BaseEntity.java` (LocalDate gap)
- `backend/company/dbupdate/.../V20260903001__create_company.sql` (greenfield, FK target)
- `.spec/archive/20260903-company-rich-registration/SPEC.md` (padrão SPEC rico + ADRs + @AttributeOverrides)

---

> **Spec ready for `sdd-compiler generate-plan` + `generate-tasks` (TDD, 80% service / 90% domain).**

