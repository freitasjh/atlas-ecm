# Especificação Sistema — Atlas ECM (delta company-rich-registration)

## Entidade Company (Tenant Rich)

| Campo | Tipo | Obrigatório | Notas |
|-------|------|-------------|-------|
| id | UUID | Sim | @GeneratedValue UUID |
| legalName | String 2..255 | Sim MUST | razão social |
| tradeName | String 2..255 | Sim MUST | nome fantasia, fonte slug auto |
| document | Document VO | Sim MUST unique | CPF/CNPJ validado, normalized, unique |
| slug | String ^[a-z0-9-]{3,64}$ | Sim MUST unique immutable | auto de tradeName se ausente, updatable=false |
| status | CompanyStatus ACTIVE/SUSPENDED | Sim MUST | STRING, default ACTIVE, transições controladas |
| type | CompanyType | Sim MUST | CORPORATE/INDIVIDUAL/GOVERNMENT/NONPROFIT |
| taxRegime | TaxRegime | Não | SIMPLES/.../EXEMPT |
| plan | CompanyPlan | Sim MUST | FREE/BASIC/PRO/ENTERPRISE default BASIC |
| email | Email VO | Sim MUST | lower, valid |
| address | Address VO JSONB | Sim MUST | street/city/state/zip mandatory |
| phone | Phone VO | Sim MUST | normalized |
| cellPhone | Phone VO | Não SHOULD |  |
| website | String https:// | Não SHOULD | SSRF allowlist |
| description | String 512 | Não SHOULD |  |
| industry | IndustryType | Não SHOULD |  |
| timezone/locale | String | Não SHOULD |  |
| maxUsers | Integer | Não SHOULD |  |
| maxStorageBytes | Long | Não SHOULD |  |
| logoStorageId | UUID | Não SHOULD | UUID puro, sem port; TODO BC `storage` |
| createdAt/updatedAt | LocalDateTime | Sim MUST | server-side |
| createdBy | UUID | Sim MUST | JWT sub |

**Endpoints** `internal/v1/companies`: `POST / →201`, `GET /{id} →200`, `GET /by-slug/{slug} →200`, `PUT /{id} →200`, `GET /filter →200 paginado`, `PATCH /{id}/status →200 SHOULD` todos com `@HasPermission` + `@Valid`.

## Entidade User — global (delta identity-rich-user 20260904)

| Campo | Tipo | Obrigatório | Notas |
|-------|------|-------------|-------|
| id | UUID | Sim | @GeneratedValue UUID |
| email | String 2..255 | Sim MUST | lower trim, RFC, `UNIQUE LOWER(email)` |
| name | String 2..120 | Sim MUST | NotBlank |
| passwordHash | String BCrypt 60 | Sim MUST | strength 10, nunca retorna em DTO |
| globalStatus | UserStatus | Sim MUST | ACTIVE/INVITED/BLOCKED_GLOBAL, STRING |
| createdAt/updatedAt | LocalDateTime | Sim MUST | TIMESTAMPTZ server-side |
| createdBy | UUID | Sim MUST | JWT sub |

## Entidade CompanyUser — membership per-tenant (delta identity-rich-user 20260904)

| Campo | Tipo | Obrigatório | Notas |
|-------|------|-------------|-------|
| id | UUID | Sim | @GeneratedValue UUID |
| companyId | UUID FK company.id | Sim MUST | updatable=false, RESTRICT |
| userId | UUID FK app_user.id | Sim MUST | CASCADE, `UNIQUE(company_id,user_id)` |
| status | CompanyUserStatus | Sim MUST | PENDING_INVITE/ACTIVE/BLOCKED/REMOVED, STRING |
| inviteTokenHash | String 64hex SHA256 | Não | UNIQUE partial, NULL após accept |
| inviteExpiresAt | TIMESTAMPTZ | Não | TTL 72h |
| createdAt/updatedAt | LocalDateTime | Sim MUST | server-side |

**Role**: code UNIQUE (PLATFORM_ADMIN/PLATFORM_SUPPORT/COMPANY_ADMIN/COMPANY_MEMBER), type PLATFORM/COMPANY, seed 4. **CompanyUserRole**: PK (companyUserId, roleId).

**Endpoints** `internal` (sem versão): `POST /internal/users →201`, `GET /internal/users/{id} →200`, `GET /internal/users/filter →200 paginado`, `PUT /internal/users/{id} →200` (UserUpdateDTO, email imutável), `POST /internal/users/{id}/block-global →204`, `POST /internal/users/{id}/unblock-global →204`, `POST /internal/company-users/invite →201`, `POST /internal/company-users/accept →200` (public), `GET /internal/company-users/{id} →200` (IDOR 403), `GET /internal/company-users/filter →200` (isolation), `POST /internal/company-users/{id}/block|unblock →200`, `DELETE /internal/company-users/{id} →204`, `POST /internal/auth/login →200` (public, JWT RS256 company_id claim). `@HasPermission` exceto accept/login; `@Valid`; 400/404/409/401/403/410/423/429.

