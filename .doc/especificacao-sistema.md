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

---

## Delta ECM MVP/Beta (2026-09-16)

> Estruturas **propostas** pela Fase 0 do épico ECM MVP/Beta (ainda não implementadas). Requisitos: `.doc/especificacao-requisitos-ecm.md`. Arquitetura/ADRs: `.doc/arquitetura-backend.md`. Migrations: `.doc/roadmap-mvp-beta.md`.

### Tabela `node_grant` (BC `access-control`) — migration `V20260912001`

| Campo | Tipo | Obrigatório | Notas |
|-------|------|-------------|-------|
| id | UUID | Sim | PK, `gen_random_uuid()` |
| company_id | UUID FK company.id | Sim MUST | tenant; ON DELETE CASCADE; toda query filtra por tenant |
| resource_type | VARCHAR(16) | Sim MUST | CHECK `FOLDER\|DOCUMENT` |
| resource_id | UUID | Sim MUST | referência lógica (polimórfica) ao nó |
| subject_user_id | UUID FK company_user.id | Condicional | **exatamente 1** sujeito por linha |
| subject_group_id | UUID FK organization_group.id | Condicional | **exatamente 1** sujeito por linha |
| subject_everyone | BOOLEAN | Condicional | escopo company; **exatamente 1** sujeito por linha |
| level | SMALLINT | Sim MUST | CHECK 1-4 (READ/WRITE/DELETE/MANAGE, cumulativos) |
| granted_by | UUID FK app_user.id | Sim MUST | ator do grant |
| created_at / updated_at | TIMESTAMPTZ | Sim MUST | server-side |

Invariante: `CHECK` (soma dos 3 sujeitos = 1). **Sem coluna de negação** (política allow-only). Índices únicos parciais por (recurso, sujeito) + índice de lookup (company_id, resource_type, resource_id).

### Coluna nova `folders.inherit_permissions` — migration `V20260912002`

| Campo | Tipo | Obrigatório | Notas |
|-------|------|-------------|-------|
| inherit_permissions | BOOLEAN | Sim MUST | DEFAULT TRUE; `false` = break-inheritance (exige MANAGE no nó e na pasta-mãe) |

### Colunas novas `documents` — migrations `V20260912002` / `V20260912004`

| Campo | Tipo | Obrigatório | Notas |
|-------|------|-------------|-------|
| inherit_permissions | BOOLEAN | Sim MUST | DEFAULT TRUE (herança de ACL) |
| deleted_by | UUID FK app_user.id | Não | ator do soft-delete (lixeira) |
| deleted_reason | VARCHAR(500) | Não | motivo do soft-delete |

### Coluna nova `document_versions.version_kind` — migration `V20260912003`

| Campo | Tipo | Obrigatório | Notas |
|-------|------|-------------|-------|
| version_kind | VARCHAR(8) | Sim MUST | CHECK `MAJOR\|MINOR`, DEFAULT `MINOR`; define bump no check-in (v1.3 → v1.4 minor / v2.0 major) |

### Tabela `document_lock` (BC `document`) — migration `V20260912003`

| Campo | Tipo | Obrigatório | Notas |
|-------|------|-------------|-------|
| document_id | UUID FK documents.id | Sim | **PK** → aquisição atômica (unique violation → 409) |
| lock_token | UUID | Sim MUST | token opaco do check-out |
| locked_by | UUID FK company_user.id | Sim MUST | dono do lock |
| base_version_id | UUID FK document_versions.id | Sim MUST | versão base do check-out |
| comment | VARCHAR(1000) | Não | comentário do check-out |
| expires_at | TIMESTAMPTZ | Sim MUST | TTL default 8h; stale takeover após expirar |
| created_at | TIMESTAMPTZ | Sim MUST | server-side |

Estado (lógico): `FREE → LOCKED → CHECKED_IN \| DISCARDED`.

### Tabela `document_rendition` (BC `document`) — migration `V20260912005`

| Campo | Tipo | Obrigatório | Notas |
|-------|------|-------------|-------|
| id | UUID | Sim | PK |
| company_id | UUID FK company.id | Sim MUST | tenant |
| document_id | UUID FK documents.id | Sim MUST | documento |
| version_id | UUID FK document_versions.id | Sim MUST | chave de cache (imutável) |
| rendition_type | VARCHAR(16) | Sim MUST | ex. `PDF` |
| storage_key | VARCHAR(512) | Condicional | `{base}/{companyId}/renditions/{documentId}/{versionId}.pdf` |
| status | VARCHAR(16) | Sim MUST | CHECK `PENDING\|READY\|FAILED` |
| error_message | VARCHAR(500) | Não | quando `FAILED` |
| created_at / updated_at | TIMESTAMPTZ | Sim MUST | server-side |

Índice único por (`document_id`, `version_id`, `rendition_type`).

### Endpoints novos (propostos)

| Endpoint | Método | Permissão | Descrição |
|----------|--------|-----------|-----------|
| `/internal/v1/folders/{id}/permissions` | GET | `FOLDER_READ` + L2 | listar grants do nó |
| `/internal/v1/folders/{id}/permissions` | PUT | `FOLDER_WRITE` + MANAGE L2 | gravar/substituir grants |
| `/internal/v1/documents/{id}/permissions` | GET | `DOCUMENT_READ` + L2 | listar grants do nó |
| `/internal/v1/documents/{id}/permissions` | PUT | `DOCUMENT_WRITE` + MANAGE L2 | gravar/substituir grants |
| `/internal/v1/documents/{id}/lock` | POST | `DOCUMENT_WRITE` + L2 | check-out (409 se bloqueado) |
| `/internal/v1/documents/{id}/lock` | DELETE | `DOCUMENT_WRITE` + L2 | cancelar check-out (dono) |
| `/internal/v1/documents/{id}/lock/force` | POST | `DOCUMENT_WRITE` + MANAGE L2 | destravamento forçado + auditoria |
| `/internal/v1/documents/{id}/checkin` | POST | `DOCUMENT_WRITE` + L2 | check-in (comentário ≥10 chars + Major/Minor) |
| `/internal/v1/documents/{id}/restore` | POST | `DOCUMENT_DELETE` + MANAGE L2 | restaurar da lixeira (sem nova versão) |
| `/internal/v1/documents/{id}?purge=true` | DELETE | `DOCUMENT_DELETE` + MANAGE L2 | purge físico + `ref_count--` |
| `/internal/v1/documents/{id}/versions/{v}/preview` | GET | `DOCUMENT_READ` + L2 | servir rendition PDF (auth obrigatória) |
| `/internal/v1/documents/{id}/versions/{v}/onlyoffice/callback` | POST | `permitAll` + assinatura/key/status/idempotência | callback do Document Server |

### Referências cruzadas

- Requisitos, gaps, MoSCoW e BDD: `.doc/especificacao-requisitos-ecm.md`.
- ADRs (008 ACL dual, 009 lock PG, 010 renditions/OnlyOffice, 011 lixeira): `.doc/roadmap-mvp-beta.md` §3 e `.doc/arquitetura-backend.md` delta.
