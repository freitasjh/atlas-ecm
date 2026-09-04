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

