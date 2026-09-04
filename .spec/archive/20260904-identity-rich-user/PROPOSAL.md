# Change Proposal: Identity Rich User

> **ID**: `identity-rich-user`
> **Status**: `Approved`
> **Author**: architect (sdd-architecture-board + sdd-compiler generate-proposal)
> **Date**: 2026-09-03
> **Source**: Escopo MUST aprovado P0→P1 + ADRs 001-006 validados + Company rica concluída + User atual pobre (identity/api only, companyId String)

---

## 1. Problem Statement

- **Contexto**: Bounded Context `identity` é o IAM do Atlas ECM multi-tenant. Hoje existe apenas `identity/api/domain/User.java` pobre (`String id/email/password/username/name/companyId`) sem VOs, sem distinção `USER global vs TENANT_USER membership`, sem `Role/TenantUserRole`, sem `AuthenticationProvider`, sem `invite_token`, sem `tenant_id FK company.id`, sem status. `Company` rica concluída exige contraparte Identity rica para provisionar membros, convites, bloqueios e login com `tenant_id` claim. Sem isso, não há `Multi-tenancy isolation`, nem `RBAC` por tenant, nem `invite flow`, nem `JWT tenant_id`.
- **Impacto atual**: (1) User sem `email unique lower` → duplicidade cross-tenant não controlada. (2) Sem `TenantUser` → impossível invite/accept com TTL 72h, nem block per-tenant vs global. (3) Sem `Role` PLATFORM/TENANT → `TENANT_ADMIN` não distinguível de `PLATFORM_ADMIN`. (4) Sem `AuthenticationProvider` → auth acoplado, futuro OAuth2 bloqueado (viola `AGENTS.md: AuthenticationProvider interface`). (5) Login sem `tenantId→JWT RS256 tenant_id claim` → isolation falha (API1 Broken Object Level Authorization). (6) Listagem sem paginação + isolation → leak cross-tenant (OWASP A01/API1). Custo: bloqueia `organization`, `document`, `search`, `workflow`, `audit` dependentes de tenancy; risco LGPD.
- **Evidência**: Código `identity/api/domain/User.java:9-30` (`String companyId`, sem `UUID`, sem `PasswordHash`, sem `globalStatus`); `company/impl` já usa `UUID company.id` + `CompanyContext`; stack exige `PostgreSQL + Flyway + JWT RS256/ES256` (`AGENTS.md`, `security-standard.md` A01/A07).

---

## 2. Proposed Solution

**Resumo**: Enriquecer `identity` para User rico multi-tenant no monolito modular (api/impl/dbupdate/web/internal sem versionamento) com `app_user` global + `tenant_user` membership + `role`/`tenant_user_role` + `AuthenticationProvider` (Local BCrypt v1) + fluxos invite/accept/block-per-tenant/block-global + login `tenantId→JWT RS256 tenant_id claim` + listagem paginada isolation.

**Abordagem**:
- **Domain (api)**: `User extends BaseDomain` (`UUID id`, `email lower unique`, `name 2..120`, `passwordHash BCrypt 60`, `globalStatus:UserGlobalStatus ACTIVE/INVITED/BLOCKED_GLOBAL`, `createdAt/updatedAt TIMESTAMPTZ`). `TenantUser` (não extends BaseDomain: `UUID id PK`, `tenantId UUID FK company.id updatable=false`, `userId UUID FK app_user.id`, `status:TenantUserStatus PENDING_INVITE/ACTIVE/BLOCKED/REMOVED`, `inviteTokenHash SHA256 64hex unique`, `inviteExpiresAt TIMESTAMPTZ`, `createdAt/updatedAt`). `Role` (`UUID id`, `code TENANT_ADMIN/TENANT_MEMBER/PLATFORM_ADMIN etc`, `type:RoleType PLATFORM/TENANT`, `description`). `TenantUserRole` (PK `tenantUserId+roleId`). `AuthenticationProvider` interface em `api` (`authenticate(email,password):AuthResult`, `supports(type)`, `hash(password)`, `matches(raw,hash)`), impl `LocalAuthenticationProvider` em `impl/infra/auth` com BCrypt (strength 10-12). VOs: `Email` (commons), `PasswordHash` VO interno (`value BCrypt`).
- **Persistência (impl/dbupdate)**: Migration `V20260903002__create_identity.sql` cria `app_user`, `tenant_user`, `role`, `tenant_user_role`; FK `tenant_user.tenant_id → company.id` (UUID, `ON DELETE RESTRICT`), `tenant_user.user_id → app_user.id`, `tenant_user_role → tenant_user/role`; constraints: `UNIQUE lower(email)` via `UNIQUE (lower_email)` com coluna gerada ou índice `UNIQUE (LOWER(email))` (PostgreSQL expression index), `UNIQUE invite_token_hash` where not null, `CHECK status IN (...)`, `CHECK length(name) 2..120`. Seed `role` (PLATFORM_ADMIN, TENANT_ADMIN, TENANT_MEMBER). `BaseEntity` fix via `@AttributeOverrides` ghost columns para `app_user/tenant_user/role` (ver ADR-006).
- **Web (web/internal sem versionamento)**: DTOs separados `UserSaveDTO` (email, name, password), `UserResponseDTO` (id,email,name,globalStatus,createdAt), `InviteDTO` (email,name,tenantId,roleCodes[]), `InviteAcceptDTO` (token, password), `BlockDTO` (reason), `LoginDTO` (email,password,tenantId), `LoginResponseDTO` (accessToken RS256 com `tenant_id` claim, expiresIn), `TenantUserResponseDTO`. Mapper manual `UserWebMapper`. Controller `UserController @RequestMapping("/internal/users")`, `TenantUserController @RequestMapping("/internal/tenant-users")`, `AuthController @RequestMapping("/internal/auth")` com `@HasPermission` + `@Valid`.
- **Fluxos**: invite: `POST /internal/tenant-users/invite` (TENANT_ADMIN) → cria `app_user INVITED` se não existe + `tenant_user PENDING_INVITE` com `inviteToken SHA256 64hex` TTL 72h → retorna token dev (prod envia email async via event). accept: `POST /internal/tenant-users/accept` (public, sem auth, valida token SHA256, não expirado, `PENDING_INVITE` → `ACTIVE`, define `passwordHash`). block-per-tenant: `POST /internal/tenant-users/{id}/block` → `ACTIVE/PENDING_INVITE → BLOCKED`. block-global: `POST /internal/users/{id}/block-global` (PLATFORM_ADMIN) → `BLOCKED_GLOBAL`. login: `POST /internal/auth/login` com `email+password+tenantId` → `AuthenticationProvider` valida BCrypt + checa `globalStatus != BLOCKED_GLOBAL` + `tenant_user.status == ACTIVE` + `tenantId` membership → JWT RS256 `tenant_id` claim + `roles`.
- **Alternativas descartadas**: (1) `user.tenant_id` coluna direta — descartado: um user pode pertencer a N tenants (multi-tenant user); separar `app_user` global + `tenant_user` membership é canônico (ADR-002). (2) Token JWT no invite — descartado: token opaco SHA256 64hex é revogável, TTL 72h, não vaza claims (ADR-003). (3) Block único global — descartado: precisa block per-tenant (tenant isolation) + global (LGPD/offboard) separados (ADR-004). (4) `tenant_id` como enum/string — descartado: FK `UUID company.id` garante integridade referencial.

---

## 3. Scope

### In Scope (MUST)
- [ ] Domain `User` global: `UUID id`, `email lower unique 255`, `name 2..120`, `passwordHash BCrypt`, `globalStatus ACTIVE/INVITED/BLOCKED_GLOBAL`, `createdAt/updatedAt TIMESTAMPTZ`
- [ ] Domain `TenantUser`: `UUID id`, `tenantId UUID FK company.id updatable=false`, `userId UUID FK app_user.id`, `status PENDING_INVITE/ACTIVE/BLOCKED/REMOVED`, `inviteTokenHash SHA256 64hex unique`, `inviteExpiresAt TIMESTAMPTZ TTL 72h`, `createdAt/updatedAt`
- [ ] Domain `Role` + `TenantUserRole`: `Role.code TENANT_ADMIN/TENANT_MEMBER/PLATFORM_ADMIN/PLATFORM_SUPPORT`, `type PLATFORM/TENANT`, seed
- [ ] `AuthenticationProvider` interface em `api` + `Local BCrypt` impl v1 em `impl/infra/auth` (OAuth2 futuro)
- [ ] Operations: `invite (create PENDING_INVITE + token 72h)`, `accept (token→ACTIVE + passwordHash)`, `block-per-tenant (ACTIVE→BLOCKED)`, `block-global (→BLOCKED_GLOBAL PLATFORM_ADMIN)`, `login tenantId→JWT RS256 tenant_id claim`, `listagem paginada isolation`
- [ ] Migration `V20260903002__create_identity.sql` (app_user, tenant_user, role, tenant_user_role, FK company.id, lower(email) unique, invite_token unique)
- [ ] DTOs: `UserSaveDTO`/`UserResponseDTO`/`InviteDTO`/`InviteAcceptDTO`/`BlockDTO`/`LoginDTO`/`LoginResponseDTO` + `TenantUserResponseDTO`
- [ ] Controllers `internal` sem versionamento: `UserController`, `TenantUserController`, `AuthController` com `@HasPermission`/`@Valid` + paginação cap 100 default 20
- [ ] BaseEntity fix `@AttributeOverrides` ghost columns

### Out of Scope
- Frontend Vue 3 (shadcn-vue) — backend only nesta delivery
- OAuth2/OIDC/LDAP/SSO real — apenas interface `AuthenticationProvider` + `Local` impl v1; OAuth2 é SHOULD futuro
- Email sending real (SMTP/SendGrid) — invite retorna token em dev; prod publica `UserInvited` event para `notification` BC
- Refresh token rotation / Redis blocklist — futuro `identity` phase 2
- MFA — documentado, não implementado nesta phase
- `company_branch` / tenant DB routing — adiado (ver Company SPEC ADR-007)

---

## 4. Architecture Impact

| Aspecto | Impacto | ADR Necessário? |
|---------|---------|-----------------|
| Backend (módulos afetados) | `identity/api` (User, TenantUser, Role, TenantUserRole, UserGlobalStatus, TenantUserStatus, RoleType, AuthenticationProvider interface, UserService/TenantUserService/AuthService/RoleService, converters/specs/exceptions), `identity/impl` (entities UserEntity/TenantUserEntity/RoleEntity/TenantUserRoleEntity, repositories, mappers, services impl, infra/auth LocalAuthenticationProvider + JwtProvider RS256 + TenantContext), `identity/dbupdate` (NOVO: Flyway V20260903002), `identity/web/internal` (DTOs+mappers+controllers Auth/User/TenantUser sem versionamento), `commons/api` (Email VO, BaseDomain), `bootstrap` (Flyway locations + aggregation + SecurityConfig RS256) | Sim — ADRs 001-006 já validados |
| Frontend (componentes/stores) | Nenhum nesta fase (backend only) — contrato OpenAPI preparado para `modules/identity` futuro | Não |
| Banco de dados (migrations) | `V20260903002__create_identity.sql` CREATE `app_user` + `tenant_user` + `role` + `tenant_user_role` + FK `tenant_user.tenant_id → company.id` + `UNIQUE lower(email)` + `UNIQUE invite_token_hash` + CHECKs + GIN opcional; Flyway locations `classpath:db/migration/identity` já existe em bootstrap | Sim — ADR-001 shared-schema + ordering V20260903002 após V20260903001 |
| Multi-tenancy | Shared-schema row-level (ADR-001); `app_user` global sem tenant_id; `tenant_user` com `tenant_id FK company.id` + isolation via `TenantContext` ThreadLocal + `@HasPermission` + `tenant_id` claim no JWT; todo query `TenantUser` filtra por `tenantId` | Sim — ADR-001/002 |
| Segurança / RBAC | Perms `USER_READ/USER_WRITE/USER_INVITE/USER_BLOCK/TENANT_USER_READ/TENANT_USER_WRITE/AUTH_LOGIN`; `@HasPermission` em todos endpoints exceto `POST /internal/tenant-users/accept` (public token) e `POST /internal/auth/login`; JWT RS256 `tenant_id` claim + `roles`; BCrypt strength 10-12; `@Valid` + JPQL parametrizado; `invite_token` SHA256 opaco 64hex TTL 72h | Sim — ADR-003/004/005 |
| Eventos (async) | `UserCreated/UserInvited/UserAccepted/UserBlockedGlobal/TenantUserBlocked` domain events via `DomainEventPublisher` port (NoOp nesta fase, outbox deferred para RabbitMQ futuro) | Sim — ADR Event Integrity |

---

## 5. Delta Preview

| Documento Alvo | Tipo de Mudança | Seção Afetada |
|----------------|-----------------|---------------|
| `.doc/arquitetura-backend.md` | MODIFIED | Seção Bounded Context Identity + Módulos `identity/dbupdate` + `AuthenticationProvider` |
| `.doc/especificacao-sistema.md` | MODIFIED | Entidades User/TenantUser/Role + fluxos invite→accept + login tenant_id claim |
| `.agents/rules/backend-coding-standards.md` | MODIFIED | Regra `AuthenticationProvider` interface + BCrypt + invite token SHA256 |
| `AGENTS.md` | MODIFIED | Estado atual `identity` (de `api only` para `rich user multi-tenant`) + stack identity |
| `backend/identity/dbupdate/src/main/resources/db/migration/identity/V20260903002__create_identity.sql` | ADDED | Nova migration |
| `backend/identity/api/.../domain/User.java` | MODIFIED | Domain rico User + TenantUser + Role |
| `backend/bootstrap/src/main/resources/application.properties` | MODIFIED | Flyway locations already includes identity (verify) |

---

## 6. Risk Assessment

| Risco | Probabilidade | Impacto | Mitigação |
|-------|---------------|---------|-----------|
| Email duplicado case-sensitive leak | Média | Alto | Índice `UNIQUE (LOWER(email))` + normalização `email.toLowerCase().trim()` no service + `existsByEmailLower`; IT com `Test@Example.com` vs `test@example.com` → 409 |
| FK `tenant_user.tenant_id → company.id` viola se company não existe | Média | Alto | Service valida `CompanyService.existsById(tenantId)` antes de criar TenantUser; 404 se company inexistente; IT cobre |
| Invite token timing attack / brute force | Média | Alto | Token 64hex CSPRNG 32 bytes SHA256, constant-time compare (`MessageDigest.isEqual`), TTL 72h, single-use (clear after accept), rate limit 10/min IP |
| Cross-tenant leak em listagem | Alta | Alto | Todo `filter` TenantUser aplica `where tenantId = currentTenantId` via `TenantContext` (PLATFORM_ADMIN bypass); `TenantUserSpecification` + `@EntityGraph distinct`; IT IDOR 403 |
| JWT sem `tenant_id` claim → downstream sem isolation | Alta | Alto | `JwtProvider` RS256 inclui `tenant_id` claim obrigatório quando `tenantId` presente; `TenantContextFilter` resolve do JWT; teste unit valida claim |
| Block global vs per-tenant confuso → user bloqueado global mas ainda ACTIVE em tenant | Média | Médio | Invariante: `globalStatus BLOCKED_GLOBAL` bloqueia login em QUALQUER tenant; `TenantUser BLOCKED` só naquele tenant; login checa ambos; doc em ADR-004 |
| BaseEntity `LocalDate` vs `LocalDateTime` DuplicateMapping | Alta | Médio | `@AttributeOverrides` ghost columns `create_at_legacy/update_at_legacy insertable=false,updatable=false` + próprios `createdAt/updatedAt TIMESTAMPTZ` (ADR-006); validado SchemaValidator |
| BCrypt cost alto degrada login latency | Baixa | Médio | Strength 10-12 benchmark <200ms; teste performance login; OAuth2 futuro não bloqueado |

---

## 7. Success Criteria

- [ ] `User` domain contém `UUID id`, `email lower unique 2..255`, `name 2..120`, `passwordHash BCrypt 60`, `globalStatus ACTIVE/INVITED/BLOCKED_GLOBAL`, `createdAt/updatedAt TIMESTAMPTZ` (binário: fields existem + compilam)
- [ ] `TenantUser` contém `tenantId UUID FK company.id updatable=false`, `userId UUID`, `status PENDING_INVITE/ACTIVE/BLOCKED/REMOVED`, `inviteTokenHash SHA256 64hex unique`, `inviteExpiresAt TTL 72h` (binário: fields + FK)
- [ ] `Role` + `TenantUserRole` com `code TENANT_ADMIN/PLATFORM_ADMIN`, `type PLATFORM/TENANT`, seed 4 roles (binário: migration seed)
- [ ] `AuthenticationProvider` interface em `api` + `LocalAuthenticationProvider` BCrypt v1 em `impl` (binário: `grep AuthenticationProvider` + `BCryptPasswordEncoder` exists)
- [ ] `V20260903002__create_identity.sql` existe em `identity/dbupdate` com `app_user/tenant_user/role/tenant_user_role`, FK `company.id`, `lower(email) unique`, `invite_token unique`, `TIMESTAMPTZ` (binário: `ls` + `cat` + `flyway:validate`)
- [ ] DTOs `UserSaveDTO/ResponseDTO`, `InviteDTO`, `BlockDTO`, `LoginDTO` com `@Valid` + Bean Validation e controllers `internal` sem versionamento expõem `POST /internal/users →201`, `POST /internal/tenant-users/invite →201`, `POST /internal/tenant-users/accept →200`, `POST /internal/tenant-users/{id}/block →200`, `POST /internal/users/{id}/block-global →200`, `POST /internal/auth/login →200 JWT tenant_id`, `GET /internal/users/filter` + `GET /internal/tenant-users/filter` paginados todos com `@HasPermission` exceto accept/login (binário: `grep @HasPermission` + contrato)
- [ ] Fluxo invite→accept: `invite` cria `PENDING_INVITE` + token 64hex TTL 72h, `accept` valida token não expirado + set `passwordHash` + `ACTIVE`; `login` com `tenantId` retorna JWT RS256 com `tenant_id` claim (binário: IT sequence)
- [ ] `mvn clean install -pl identity/api -am -DskipTests` + `mvn compile -pl identity/impl -am` sem erros; `mvn clean install -DskipTests` na raiz passa (técnico)
- [ ] `security-standard.md` checklist A01/A03/A05/A07: `@Valid`, JPQL parametrizado, `@HasPermission`, `ddl-auto=none`, `include-stacktrace=never`, JWT RS256 `iss/aud/exp/alg`, BCrypt, SHA256 (binário: checklist anexado)

---

## 8. Completion Metadata

- **Archived on**: —
- **Duration**: —
- **Archive path**: —
- **Files changed**: —
