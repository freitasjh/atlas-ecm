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

