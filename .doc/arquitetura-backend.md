# Arquitetura Backend — Atlas ECM (delta company-rich-registration)

## Bounded Context Company — Tenant Root (Rich Registration) — api puro TaskFlow

- **Módulos**: `company/api` puro (domain Company + CompanyStatus/Type/Plan/TaxRegime/IndustryType + `CompanyService` + `CompanyConverter` + `CompanySpecification` + `CompanyException`; **sem `port/*`**), `company/impl` (CompanyEntity JSONB, CompanyDomainMapper, CompanyServiceImpl, CompanyRepository, CompanySpecification impl, `context/CompanyContext` ThreadLocal `currentCompanyId` + `filter/CompanyContextFilter`), `company/dbupdate` (NOVO: Flyway V20260903001__create_company.sql), `company/web/internal/v1` (CompanyController, CompanySave/Response/Filter/StatusPatch DTOs, CompanyWebMapper).
- **Domain**: Company extends BaseDomain com legalName/tradeName/document(slug unique immutable ^[a-z0-9-]{3,64}$)/status/type/taxRegime/plan/email(Address/Phone)/cellPhone/website/description/industry/timezone/locale/maxUsers/maxStorageBytes/logoStorageId UUID puro/createdAt/updatedAt/createdBy. Enums cada arquivo próprio, EnumType.STRING. `Branch` adiado para `company_branch` futuro.
- **Ports**: **Nenhum em `api`** — `StoragePort/QuotaPort/EventPublisher` removidos (ADR-006); `logoStorageId` UUID puro sem port; TODO BC `storage` futuro.
- **Tenant**: `CompanyContext` em `impl/context` (ThreadLocal) sem tenant DB routing; routing adiado como BC `tenant-routing` futuro (ADR-007).
- **Gap documentado**: BaseEntity LocalDate vs Company LocalDateTime — Company shadowing com @PrePersist LocalDateTime, ADR-005.

## Flyway Company

- `spring.flyway.locations` inclui `classpath:db/migration/company`; migration `V20260903001__create_company.sql` com uniques document/slug + JSONB address_json + checks status/slug + índices.

## ADRs 001-007 (company-rich-registration)

Ver SPEC `.spec/archive/20260903-company-rich-registration/SPEC.md` sec 1 para decisões completas. Resumo: Tenant root sem tenant_id auto-ref, enums STRING, Address JSONB, slug imutável, AttributeOverrides DuplicateMapping, api puro sem hexagonal, Branch/tenant-routing adiados.

## Bounded Context Identity — Rich User Multi-Tenant (delta identity-rich-user 20260904)

- **Módulos**: `identity/api` (User + UserStatus, CompanyUser + CompanyUserStatus, Role + RoleType + CompanyUserRole, AuthenticationProvider interface, UserService/CompanyUserService/AuthService/RoleService, UserConverter/CompanyUserConverter, UserSpecification/CompanyUserSpecification, exceptions), `identity/impl` (UserEntity/CompanyUserEntity/RoleEntity/CompanyUserRoleEntity, UserRepository/CompanyUserRepository/RoleRepository, UserServiceImpl/CompanyUserServiceImpl/AuthServiceImpl, JwtProvider RS256, infra/auth LocalAuthenticationProvider BCrypt, infra/security LoginAttemptService + RateLimiter + CompanyUserInviteService, context/CompanyContext ThreadLocal + CompanyContextFilter), `identity/dbupdate` (Flyway V20260903002__create_identity.sql: app_user, company_user, role, company_user_role, FK company.id, lower(email) unique, invite_token SHA256 unique, TIMESTAMPTZ), `identity/web/internal` (UserController, CompanyUserController, AuthController sem versionamento, DTOs UserSave/UserUpdate/Response, Invite/InviteAccept, Block, Login/Response, CompanyUserResponse, UserWebMapper, paginação cap 100 default 20).
- **Isolation**: Shared-schema row-level (ADR-001); app_user global, company_user company_id FK company.id; CompanyContext ThreadLocal + JWT company_id claim RS256; toda query CompanyUser filtra companyId; PLATFORM_ADMIN bypass.
- **Auth**: AuthenticationProvider interface em api, Local BCrypt v1 em impl, OAuth2 futuro; JwtProvider RS256 company_id claim; BCrypt strength 10.

## Flyway Identity

- `spring.flyway.locations` inclui `classpath:db/migration/identity`; migration `V20260903002__create_identity.sql` (pgcrypto, app_user + `uq_app_user_lower_email ON LOWER(email)`, role seed 4 rows, company_user FK company.id RESTRICT + `UNIQUE(company_id,user_id)` + invite_token 64hex CHECK + partial unique, company_user_role PK).

## ADRs 001-006 (identity-rich-user)

Ver SPEC `.spec/archive/20260904-identity-rich-user/SPEC.md` sec 1. Resumo: shared-schema row-level, app_user global + company_user membership, invite token opaco SHA256 TTL 72h, block duplo per-tenant vs global, AuthenticationProvider abstração, BaseEntity ghost via @AttributeOverrides.


## Bounded Context Registration — extração fase 1 (delta 20260907)

- **Módulos**: `registration/api` (RegistrationService interface, RegistrationResult, RegistrationDefaults timezone/locale fonte única + porta `TokenIssuer` em identity-api), `registration/impl` (RegistrationServiceImpl injeta TokenIssuer, RegistrationRateLimiter 5-min/IP), `registration/web` jar único (4 DTOs + RegistrationAddressDTO cópia local, controller `/internal/registrations` path inalterado, mapper sem `company.web.internal`).
- **Contrato inalterado**: 201 + Location + JWT RS256 (iss/aud/exp, company_id) / 400 / 409 / 429 + Retry-After: 60.
- **ADR TokenIssuer A**: alternativa B (depender de identity-impl) rejeitada — acoplaria BCs via impl, quebra `api→api`. `JwtProvider` adapta porta; `JwtAuthenticationFilter` (security-impl) consome `validate(): TokenClaims` neutro.
- **Colateral**: `HasPermission` → `security.api.permission`; `AuthenticatedPrincipal` em security-api.

## Bounded Context Security — extração fase 2 (delta 20260907)

- **Módulos**: `security/api` (contratos zero-deps: `@HasPermission`, `AuthenticatedPrincipal`; pacote `...atlas.ecm.security.api.*` divergente mantido — D5), `security/impl` (SecurityConfig/WebMvcConfig/JwtAuthenticationFilter/PermissionInterceptor intactos + `web/advice/GlobalExceptionHandler` movido do bootstrap; testes `GlobalExceptionHandlerTest` + `PermissionInterceptorTest` rodando no módulo dono).
- **Bootstrap thin (alvo)**: main = `AtlasEcmApplication` (scan `br.com.fusionlf.ecm` + `br.com.fusionlf.atlas.ecm`) + `application.properties`; test = `schema/SchemaAlignmentTest`. `JwtPrincipal` deletado (órfão; stub local em teste commons permanece). Security sem persistência (sem Flyway).
- **ADRs D1-D6**: advice em security-impl (não commons — aciclicidade com identity); sem security-web (KISS); rename teste → classe; `service/` vazio sem ação. Backlog 🟡: pacote divergente + Jackson 2.x em teste.
