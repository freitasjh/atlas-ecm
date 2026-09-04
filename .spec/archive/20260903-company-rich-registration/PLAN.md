# Implementation Plan — Company Rich Registration

## 1. Context & SPEC Traceability
- **Target Specification**: `.spec/backend/company-rich-registration/SPEC.md` (797 linhas, Approved 2026-09-03)
- **Goal**: Traduzir SPEC aprovada (5 🔴 corrigidos: BaseEntity AttributeOverrides, IDOR CompanyContext, DTO projeção Public/Admin, @Max(100)+RateLimiter, migration 2-step) em plano executável determinístico, risk-aware e validável contra `asserts/plan-gate.md`.
- **Source**: `PROPOSAL.md` aprovado + ADRs 001-007 validados + `sdd-compiler:generate-spec` + `security-review` C1-C4 mitigados.
- **Scope**: backend only — Company Tenant rico + endpoints `internal/v1` + `company/dbupdate` novo + fix package `funcionlf→fusionlf`. Frontend deferido.

### 1.1 SPEC Validation Report
- **Status**: Strictly Validated — 10/10 gates PASS, security C1-C4 mitigados, Delta Specs rastreáveis.
- **Gaps corrigidos na SPEC**:
  - 🔴 C1 IDOR CompanyContext ownership check (findById/findBySlug/filter/update/patchStatus) + `CompanyContext` em `impl/context` + `CompanySpecification.createFilter(filter, ctx)` + IT cross-tenant 403.
  - 🔴 C2 DTO projeção Public/Admin (`CompanyPublicResponseDTO` sem PII vs `CompanyAdminResponseDTO` full) + `CompanyWebMapper.toPublic/toAdmin` + seleção por role.
  - 🔴 C3 @Max(100)+RateLimiter Redis `atlas:rate:company:create:{ip}` 10/min IP + 3/min user → 429, paginação cap 100 default 20.
  - 🔴 C4 Migration 2-step sem DEFAULT colidente (ADD nullable → backfill único → SET NOT NULL + UNIQUE), removidos `DEFAULT '00000000000000'/'legacy'`.
  - 🔴 C5 BaseEntity `DuplicateMappingException` via `@AttributeOverrides` ghost columns `create_at_legacy/update_at_legacy` + `LocalDateTime createdAt/updatedAt`.
- **Warnings residuais**: Nenhum bloqueante. `BaseEntity` global `LocalDate→Instant` adiado para dívida técnica (ADR-005 isola risco).
- **Assumptions explícitas**:
  - `CompanyContext` (`impl/context` ThreadLocal) resolvido por `CompanyContextFilter` a partir de JWT `companyId` claim ou `X-Company-Id` header validado; `isPlatformAdmin()` via `ROLE_PLATFORM_ADMIN`; sem tenant DB routing.
  - `company/api` sem ports (`StoragePort`/`CompanyQuotaPort`/`DomainEventPublisher` removidos — ADR-006); `logoStorageId` UUID puro sem validação de port; `CompanyContext` em `impl/context` ThreadLocal + `CompanyContextFilter` resolve JWT/header; tenant DB routing adiado como BC `tenant-routing` futuro (ADR-007); `company_branch` futuro.
  - `AddressJsonConverter` usa `ObjectMapper` singleton + `HtmlUtils.htmlEscape` antes de serializar JSONB.
  - Flyway `V20260903001__create_company.sql` idempotente `IF NOT EXISTS`; baseline dev limpa `flyway_schema_history` se `V1` legada existente.
  - `CompanyController` estende `AbstractController` (helpers `buildSuccessResponseCreated/Response/NoContent`) e `@HasPermission` já provido por `commons`.

## 2. Technical Strategy
### 2.1 Backend Strategy
- **Framework**: Java 21 + Spring Boot 4.1.1 (parent BOM `dependencies/pom.xml`, `flatten-maven-plugin` `${revision}`), Tomcat, `spring.jpa.hibernate.ddl-auto=none` (Flyway owns schema).
- **Architectural Pattern**: Monólito Modular TaskFlow — `api` puro (pure Java, zero infra, sem `port/*`) → `impl` (JPA + `context/CompanyContext` ThreadLocal + `CompanyContextFilter`) → `web` (REST) → `bootstrap` (wiring). Domain isolado via `CompanyContext` sem tenant DB routing; storage/search/broker TODO BCs futuros.
- **Módulos**: `commons/api+impl` (BaseDomain/BaseEntity, VOs), `company/api` puro (domain + `CompanyService` + `CompanyConverter` + `CompanySpecification` + `CompanyException`; sem `port/*`), `company/impl` (entity/repository/mapper/service + `context/CompanyContext` + `CompanyContextFilter`), `company/dbupdate` (NOVO Flyway), `company/web/internal` (controller+DTOs+mappers), `bootstrap` (DataSource/Flyway/Security/JWT). `logoStorageId` UUID puro sem port; Branch `company_branch` futuro.
- **Validação**: Bean Validation `@Valid` em todos DTOs + VOs `Document/Email/Phone/Address` com factories `of()` + `DomainException`.
- **Segurança**: JWT RS256/ES256 `iss/aud/exp/alg` via `AuthenticationProvider`; `@HasPermission("COMPANY_READ|WRITE|SUSPEND")` em todos endpoints; ownership IDOR guard via `CompanyContext` (`impl/context`) + `CompanyContextFilter`.

### 2.2 Frontend Strategy
- **N/A** — feature backend only. Frontend futuro consumirá `internal/v1/companies` após estabilização.

### 2.3 Infrastructure Strategy
- **DB**: PostgreSQL LTS 16-alpine + Flyway `classpath:db/migration/company`; migration 2-step + GIN index `address_json`.
- **Cache/RateLimiter**: Redis `atlas:rate:company:create:{ip}` TTL 60s (stub `ConcurrentHashMap` TTL nesta fase, interface pronta para `RedisTemplate`).
- **Search/Queue**: Solr/RabbitMQ deferidos; `CompanyCreated/Updated/Suspended` via `DomainEventPublisher` NoOp síncrono (log correlation `requestId`).
- **CI/CD**: `mvn clean install -Dintegration.test.skip=false -Pintegration` (Harness H1) + Testcontainers PG16 para IT; `fullstack-code-reviewer` zero 🔴.
- **Deployment**: `bootstrap` agrega `company-dbupdate` + `company-web`; `spring.flyway.locations=classpath:db/migration/company,classpath:db/migration/identity,...`.

## 3. Architecture Realization & Constraint Mapping
| SPEC Reference | Constraint | Enforcement Point | Failure Mode | Implementation Strategy |
|----------------|------------|-------------------|--------------|-------------------------|
| ADR-001 Tenant Root | Company É tenant, sem `tenant_id` auto-ref; filhos validam `companyId` | Domain + Service + Specification | Cross-tenant leak, FK circular | `Company` sem `tenant_id`; `CompanyContext.getCurrentCompanyId()` (`impl/context` ThreadLocal) + `CompanySpecification` predicado tenant; `CompanyService` ownership check; IT cross-tenant 403 |
| ADR-002 Enum STRING | Enums separados, `EnumType.STRING` | Entity `CompanyEntity` + Migration | Reorder quebra dados (ORDINAL) | Cada enum arquivo próprio `CompanyStatus.java` etc.; `@Enumerated(STRING)` + `VARCHAR(32) CHECK IN (...)`; migration checks |
| ADR-003 Address JSONB | Address VO JSONB `address_json` | Converter + Entity + Migration | Schema excessivo, FK desnecessária | `AddressJsonConverter implements AttributeConverter<Address,String>` via `ObjectMapper` + `HtmlUtils.htmlEscape`; `columnDefinition="jsonb"` + GIN index; domain puro sem JPA em `api` |
| ADR-004 Slug imutável | `slug ^[a-z0-9-]{3,64}$` unique `updatable=false` + auto slugify | Service + Entity + Migration + DTO | URL quebra, slug malformado, colisão | `slugify(tradeName→ Normalizer NFD, [^a-z0-9]+→"-", trim, lower, truncate 64, suffix "-2")`; `@Pattern` DTO + DB `CHECK slug ~ '^[a-z0-9-]{3,64}$'` + `UNIQUE`; `update` 400 se slug diferente |
| ADR-005 BaseEntity Gap | `BaseEntity LocalDate createAt/updateAt` vs `Company LocalDateTime` DuplicateMapping | Entity `CompanyEntity` | `DuplicateMappingException: duplicate column` Hibernate | `@AttributeOverrides({@AttributeOverride(name="createAt", column=@Column(name="create_at_legacy", insertable=false,updatable=false)), @AttributeOverride(name="updateAt", ...))})` + próprios `createdAt/updatedAt TIMESTAMPTZ` + `createdBy UUID` + `@PrePersist/@PreUpdate LocalDateTime.now()`; teste `EntityManagerFactory` bootstrap |
| ADR-006 Rejeição hexagonal — api puro | `StoragePort/QuotaPort/EventPublisher` removidos de `api` | `company/api` puro + `impl/context/CompanyContext` | Acoplamento domínio→infra via ports desnecessários | `api` sem `port/*`; `impl/context/CompanyContext` ThreadLocal + `CompanyContextFilter`; `CompanyServiceImpl` sem `StoragePort/QuotaPort`; `logoStorageId` UUID puro sem `exists()` check; TODO BC `storage` futuro |
| ADR-007 Branch adiado + Tenant routing adiado | `Company` root, `company_branch` futuro + multi-DB routing adiado | `company/impl/context` + `company_branch` futuro | Misturar filial com tenant routing | `Company` sem `company_branch` nesta migration; `CompanyContext` apenas `currentCompanyId` sem `AbstractRoutingDataSource`; `company_branch (company_id FK)` + BC `tenant-routing` roadmap |
| SPEC §8.5 C1 IDOR | Ownership check + Specification tenant predicate via `CompanyContext` | Service + Specification(`impl/context`) + Controller | IDOR cross-tenant read/update | `CompanyContext` ThreadLocal + `CompanyContextFilter` + `CompanySpecification.createFilter(filter)` lendo `CompanyContext.getCurrentCompanyId()` com branch `if(!isPlatformAdmin()) spec.and(companyIdEquals(...))`; service `if(!isPlatformAdmin() && !id.equals(CompanyContext.getCurrentCompanyId())) throw 403`; IT obrigatório 403 |
| SPEC §8.5 C2 Projeção | Public vs Admin DTO | WebMapper + Controller | API3 Broken Object Property Level Auth (PII leak document/phone) | `CompanyPublicResponseDTO` (id,legalName,tradeName,slug,status,type,plan) vs `CompanyAdminResponseDTO` (full); `CompanyWebMapper.toPublic/toAdmin` + controller `if(isPlatformAdmin()||isTenantAdminOwn) admin else public`; IT assert ausência `document/phone` em public |
| SPEC §8.5 C3 RateLimiter | 10/min IP + 3/min user + pagination cap 100 | Infra `CompanyCreateRateLimiter` + Controller | API4 Unrestricted Resource Consumption (DoS) | `CompanyCreateRateLimiter.check(ip,userId)` via Redis `SETNX atlas:rate:company:create:{ip} EX 60` (stub ConcurrentHashMap TTL); `POST /` → 429 se excedido; `filter` `@Max(100) default 20` via `PageableCustomizer` + service cap |
| SPEC §8.5 C4 Migration CREATE | Tabela nova greenfield, sem ALTER/backfill, nome `create_company` | Migration SQL | Nome errado `enrich` ou `ALTER` sem tabela base, Flyway falha | `CREATE TABLE IF NOT EXISTS company (...)` completo + `UNIQUE document/slug` + `CHECK status/slug/website` + `GIN address_json/settings` + `IF NOT EXISTS` índices |
| SPEC FR-03 Uniqueness | `document/slug` global unique + imutáveis | Service + Repository + DB | Race `existsBy*` → duplicidade | `existsByDocument Slug` service pre-check 409 + `catch DataIntegrityViolationException → 409` DB fonte verdade; `PUT` 400 se document/slug diferente; `@Column(updatable=false)` |
| SPEC FR-07 Pagination | `Specification` + `@EntityGraph` + `distinct` | Repository + Specification | N+1, full-scan, performance | `CompanySpecification implements Specification<CompanyEntity>` JPQL parametrizada; paginação `Page<Company>` com `Pageable` + `countQuery` distinta; `distinct` se `JOIN FETCH` futuro |
| SPEC FR-08 Validation | `@Valid` + VO + `@Max(100)` + htmlEscape | DTO + VO + Mapper | Injection, XSS JSONB | `@NotBlank @Size @Pattern @Email @Min` nos DTOs; `Document/Phone/Email/Address` VOs validam; `CompanyDomainMapper` `HtmlUtils.htmlEscape(addressJson)` antes persistir |
| SPEC FR-10 Auditoria | `createdAt/updatedAt/createdBy` server-side | Entity + Service | Timestamp client spoof | `@PrePersist/@PreUpdate LocalDateTime.now()` + `CompanyContext.getCurrentUserId()` (`impl/context`) → `createdBy`; DTO nunca expõe `createdAt` input; mapper ignora |

## 4. Module & Code Structure
| Module Name | Responsibilities | Boundaries & Communication | Artefatos Principais |
|-------------|------------------|----------------------------|----------------------|
| `commons/api` | BaseDomain, VOs (Document/Email/Phone/Address), exceptions, specs base | Shared kernel, sem deps domínio | `BaseDomain`, `Document.of()`, `Address` record, `AtlasEcmSpecification` |
| `commons/impl` | BaseEntity (`@MappedSuperclass` UUID), AbstractRepository, Security filter | Infra comum, Flyway config | `BaseEntity`, `AbstractRepository`, `AuthenticationProvider` |
| `company/api` | Domain rico puro TaskFlow (sem ports) + enums + service + converter + spec + exceptions | Puro Java, zero infra (`org.springframework` apenas interfaces, sem `port/*`) | `Company.java`, `CompanyStatus/Type/Plan/TaxRegime/IndustryType.java`, `CompanyService.java`, `converter/CompanyConverter.java`, `specification/CompanySpecification.java`, `exception/*`, `CompanyFilter.java` |
| `company/impl` | Entity JSONB + AttributeOverrides, Repository, Specification impl, ServiceImpl, Mappers, Converters, RateLimiter + `CompanyContext` | Depende `company/api` + `commons/impl`; detém JPA + `context/CompanyContext` + `CompanyContextFilter` (sem `Redis/Solr` em `api`) | `CompanyEntity.java`, `CompanyRepository.java`, `CompanySpecificationImpl.java`, `CompanyServiceImpl.java`, `CompanyDomainMapper.java`, `AddressJsonConverter.java`, `context/CompanyContext.java`, `context/CompanyContextFilter.java`, `infra/CompanyCreateRateLimiter.java` |
| `company/dbupdate` | Flyway migration CREATE greenfield | `classpath:db/migration/company`, agregado em `bootstrap` | `V20260903001__create_company.sql`, `pom.xml` (packaging `jar`, `resources/db/migration/company`) |
| `company/web/internal` | Controller `internal/v1` + DTOs + WebMapper | Depende `company/api`; nunca entity | `CompanyController.java`, `dto/CompanySaveDTO.java`, `dto/CompanyResponseDTOs.java` (Public/Admin), `dto/AddressDTO.java`, `dto/CompanyFilterDTO.java`, `dto/CompanyStatusPatchDTO.java`, `mapper/CompanyWebMapper.java` |
| `bootstrap` | Wiring, DataSource, Flyway locations, Security, JWT, agregação módulos | Agrega `company-dbupdate` + `company-web` | `application.properties` (`spring.flyway.locations`), `AtlasEcmApplication.java`, `FlywayConfig.java` |
| `integration-test` (ou `bootstrap/src/test` interim) | IT harness Testcontainers PG16, MockMvc | Depende `bootstrap` | `CompanyControllerIT.java`, `AbstractIT.java`, `DatabaseCleaner.java`, `JwtTestHelper.java` |

**Package fix**: `company/impl` migrar `br.com.funcionlf.atlas.ecm.impl.*` → `br.com.fusionlf.ecm.company.impl.*` (corrige typo `funcionlf` → `fusionlf`; ver `AGENTS.md` quirk). Renomeio físico de pacote + `import` updates + `pom` `groupId` alinhar; commit isolado `BE-01`.

## 5. Risks & Complexity Analysis
- **🔥 CRITICAL — Multi-Tenant Data Leakage (IDOR)**
  - *Mitigação*: `CompanyContext` (`impl/context`) + `CompanySpecification` predicado + service ownership guard + `@HasPermission` em todos endpoints + IT cross-tenant 403 (`TENANT_ADMIN_A GET {id=B} →403`, `filter` retorna apenas own). Validação `spec-review` C1 mitigado.
- **🔥 CRITICAL — DuplicateMapping BaseEntity LocalDate vs LocalDateTime**
  - *Mitigação*: ADR-005 `@AttributeOverrides` ghost columns + próprios `LocalDateTime` + `prePersistCompany()`; teste `EntityManagerFactory` bootstrap + `SchemaValidator`; `mvn compile` verifica `DuplicateMappingException`. Não altera `BaseEntity` global (breaking change adiado).
- **🟠 HIGH — Uniqueness Race (document/slug)**
  - *Mitigação*: DB unique constraint fonte verdade + service pre-check 409 + `catch DataIntegrityViolationException→409`; `slug/document updatable=false`; IT concorrência (2 POST mesmo document → 1×201 1×409).
- **🟢 LOW — Migration CREATE Greenfield**
  - *Mitigação*: `CREATE TABLE IF NOT EXISTS company` completo greenfield, sem `ALTER`/`backfill`; `IF NOT EXISTS` idempotente; `V20260903001__create_company.sql` validado `V{YYYYMMDD}{NNN}__create_*` + `db-migration-flyway.md`; teste `mvn flyway:validate` + bootstrap smoke. Nota: se `company` já existisse legacy, criar `V20260903002` para delta.
- **🟡 MEDIUM — JSONB Converter + htmlEscape**
  - *Mitigação*: `AddressJsonConverter` manual `ObjectMapper` + `HtmlUtils.htmlEscape` antes de `writeValueAsString`; round-trip test; GIN index `address_json`; `columnDefinition="jsonb"`.
- **🟡 MEDIUM — Rate Limiter + Pagination Cap**
  - *Mitigação*: `CompanyCreateRateLimiter` stub `ConcurrentHashMap` TTL 60s (prod Redis `SETNX`); `POST` →429; `filter` `@Max(100)` + `PageableCustomizer setMaxPageSize(100)` + service cap `size>100→100`; IT 429 + page size cap.
- **🟢 LOW — PII Projection Leak (API3)**
  - *Mitigação*: C2 `Public vs Admin DTO` + `CompanyWebMapper` + controller role selection; IT assert `document/phone/email` ausentes em public; nunca serializar entity.

## 6. Implementation Phases & Dependencies
### Phase 0 — Saneamento & Package Fix (Pré-requisito, commit isolado)
- **Dependencies**: None.
- **Scope**: Corrigir typo `funcionlf→fusionlf` em `company/impl` (pacote, imports, pom) + validar `mvn clean install -DskipTests` verde antes de feature.
- **Reason**: Evitar diff poluído; SPEC §5 quirk exige fix ao tocar módulo.

### Phase 1 — Foundation: Infra & Domain Contracts (api + dbupdate)
- **Dependencies**: Phase 0.
- **Scope**: `company/dbupdate` scaffold + migration CREATE greenfield `V20260903001__create_company.sql` + enums `CompanyStatus/Type/Plan/TaxRegime/IndustryType` + `company/api` puro (`Company` + `CompanyFilter` VO + `CompanyService` + `CompanyConverter` + `CompanySpecification`) + `CompanyContext` em `impl/context` + `CompanyContextFilter`.

### Phase 2 — Data Layer: Entity & Persistence (impl)
- **Dependencies**: Phase 1.
- **Scope**: `AddressJsonConverter` + `CompanyEntity` AttributeOverrides + `CompanyRepository` + `CompanySpecification` (tenant predicate) + `CompanyDomainMapper` null-guards.

### Phase 3 — Application Layer: Service & Guards (impl)
- **Dependencies**: Phase 2.
- **Scope**: `CompanyServiceImpl` (slugify+validate regex+uniqueness+rateLimiter+htmlEscape+IDOR guard+events+quota) + `CompanyCreateRateLimiter` + events `CompanyCreated/Updated/Suspended`.

### Phase 4 — Interface Layer: Web & DTOs (web/internal)
- **Dependencies**: Phase 3.
- **Scope**: DTOs `CompanySaveDTO/CompanyAdminResponseDTO/CompanyPublicResponseDTO/AddressDTO/FilterDTO/StatusPatchDTO` + `CompanyWebMapper` (public/admin) + `CompanyController internal/v1` (POST 201, GET id, GET by-slug, PUT, PATCH status, GET filter paginado) + `@Valid @Max(100)` + `@HasPermission`.

### Phase 5 — Verification: Tests & Harness (unit + integration)
- **Dependencies**: Phase 4.
- **Scope**: Unit `CompanyServiceImplTest` + Mapper/Converter/Slug tests + `CompanyControllerIT` (Testcontainers PG16, 201/200/400/409/401/403 + cross-tenant 403 + projection + pagination) + `mvn verify -Pintegration` H1 gate + `fullstack-code-reviewer` zero 🔴.

## 7. Critical Execution Path
*Mínimo para MVP core flow (MUST), ignora SHOULD secundários (PATCH status, quotas, logoStorageId real).*
- `BE-01` (package rename) → `BE-02` (dbupdate + migration CREATE greenfield) → `BE-04` (Company domain rico + enums) → `BE-07` (CompanyEntity AttributeOverrides) → `BE-08` (CompanyDomainMapper) → `BE-10` (CompanyServiceImpl slug+IDOR+rateLimiter) → `BE-12/13/14` (DTOs+WebMapper+Controller) → `BE-15` (CompanyControllerIT 201/IDOR/pagination) → `BE-17` (harness `mvn verify -Pintegration` verde)

*Caminho alternativo SHOULD*: `BE-11` (RateLimiter) e `BE-16` (unit full) paralelizáveis após `BE-10`.

## 8. Atomic Task Breakdown & Execution Graph
*Tasks ordenadas; cada task tem ID, dependências explícitas, layer, artefato, enforcement, constraint ref, framework detail. Sequência respeita Infra→Domain→Data→App→Interface→Integration.*

### Backend Tasks

- **[BE-01]** [ ] `Package rename funcionlf→fusionlf (commit isolado)`
  - **Depends on**: None
  - **Layer**: Infra (Saneamento)
  - **Artifact**: `backend/company/impl/src/main/java/br/com/fusionlf/ecm/company/impl/**/*` + `pom.xml` imports
  - **Enforcement**: Evitar typo legado poluir diff; `AGENTS.md` quirk mitigação
  - **Constraint Ref**: SPEC §10 Delta AGENTS.md + `backend-coding-standards.md` packages
  - **Framework Detail**: `bash mv + sed import` + `mvn clean install -pl company/impl -am -DskipTests`

- **[BE-02]** [ ] `Scaffold company/dbupdate + migration V20260903001 CREATE greenfield`
  - **Depends on**: BE-01
  - **Layer**: Infra (DB)
  - **Artifact**: `backend/company/dbupdate/pom.xml`, `src/main/resources/db/migration/company/V20260903001__create_company.sql`, `backend/company/pom.xml` (add module `dbupdate`), `backend/bootstrap/pom.xml` (agrega `company-dbupdate`), `bootstrap/src/main/resources/application.properties` (`spring.flyway.locations`)
  - **Enforcement**: Migration CREATE greenfield; `IF NOT EXISTS`; uniques `document/slug`; checks `status/slug/website https`; GIN `address_json`+`settings`
  - **Constraint Ref**: ADR-004 C4 + SPEC §5 Migration canônica
  - **Framework Detail**: Flyway `V20260903001__create_company.sql` (CREATE TABLE IF NOT EXISTS company completo greenfield, idempotente)

- **[BE-03]** [ ] `Criar enums CompanyStatus/CompanyType/CompanyPlan/TaxRegime/IndustryType (arquivos separados, STRING)`
  - **Depends on**: BE-01
  - **Layer**: Domain (api)
  - **Artifact**: `backend/company/api/src/main/java/br/com/fusionlf/ecm/company/api/domain/CompanyStatus.java` etc. (5 arquivos)
  - **Enforcement**: Cada enum arquivo próprio; `EnumType.STRING` obrigatório; `VARCHAR(32) CHECK` no DB
  - **Constraint Ref**: ADR-002 + `backend-coding-standards.md` enums separados
  - **Framework Detail**: `public enum CompanyStatus { ACTIVE, SUSPENDED }` etc.; sem Lombok

- **[BE-04]** [ ] `Enriquecer Company domain rico (api)`
  - **Depends on**: BE-03
  - **Layer**: Domain (api)
  - **Artifact**: `backend/company/api/src/main/java/br/com/fusionlf/ecm/company/api/domain/Company.java` (legalName, tradeName, document:Document, slug, status/type/taxRegime/plan, email:Email, address:Address, phone/cellPhone:Phone, website, description, industry, timezone, locale, maxUsers, maxStorageBytes, logoStorageId, createdAt/updatedAt/createdBy + BaseDomain), `CompanyFilter.java`
  - **Enforcement**: Domain extends `BaseDomain`; VOs `Document/Email/Phone/Address` records com `of()` + `DomainException`; sem JPA em `api`
  - **Constraint Ref**: SPEC §8.4 + §7.1 invariants
  - **Framework Detail**: Manual getters/setters, `@Serial`, construtores manuais; `CompanyFilter extends FilterPageParam<Company>`

- **[BE-05]** [ ] `Criar Company domain api puro + CompanyEntity/Repository/ServiceImpl base + CompanyContext em impl/context`
  - **Depends on**: BE-04
  - **Layer**: Domain (api) + Data/Infra (impl)
  - **Artifact**: `api/domain/Company.java` (já BE-04) + `api/service/CompanyService.java`, `api/converter/CompanyConverter.java`, `api/specification/CompanySpecification.java`, `api/exception/*`, `impl/context/CompanyContext.java` (ThreadLocal `currentCompanyId`), `impl/context/CompanyContextFilter.java` (`OncePerRequestFilter` resolve JWT/header)
  - **Enforcement**: `api` puro sem `port/*` (`grep -r "port/" backend/company/api` vazio); `CompanyContext` vive em `impl/context` sem tenant DB routing; `@Configuration` apenas em `impl`
  - **Constraint Ref**: ADR-006 Rejeição hexagonal + `backend-coding-standards.md` Stack Boundaries (api puro TaskFlow)
  - **Framework Detail**: `CompanyContext` `ThreadLocal<UUID>`, `CompanyContextFilter` com `SecurityContextHolder`, `CompanyService` interface pura, `CompanySpecification` sem `TenantContext` param

- **[BE-06]** [ ] `Persistir logoStorageId UUID puro + AddressJsonConverter + util slugify/htmlEscape (sem StoragePort)`
  - **Depends on**: BE-04
  - **Layer**: Infra (impl)
  - **Artifact**: `impl/converter/AddressJsonConverter.java` (`AttributeConverter<Address,String>`), `impl/util/SlugUtils.java` (`slugify()`), `CompanyEntity.logoStorageId UUID` (coluna `logo_storage_id UUID`), sem `StoragePort` validation — TODO BC `storage` futuro
  - **Enforcement**: `Address` VO JSONB round-trip + `HtmlUtils.htmlEscape` antes `ObjectMapper.writeValueAsString`; `logoStorageId` UUID puro nullable, `grep StoragePort` vazio em `api/impl`
  - **Constraint Ref**: ADR-003 + ADR-004 + ADR-006 (logo sem port)
  - **Framework Detail**: `ObjectMapper` singleton, `Normalizer NFD`, `replace [^a-z0-9]+→"-"`, `HtmlUtils.htmlEscape` Spring; `logo_storage_id UUID` sem `exists()` check

- **[BE-07]** [ ] `Implementar CompanyEntity com AttributeOverrides + LocalDateTime shadowing`
  - **Depends on**: BE-02, BE-03, BE-06
  - **Layer**: Data (impl)
  - **Artifact**: `backend/company/impl/src/main/java/br/com/fusionlf/ecm/company/impl/entity/CompanyEntity.java`
  - **Enforcement**: `@AttributeOverrides` ghost `create_at_legacy/update_at_legacy` `insertable=false,updatable=false` + próprios `createdAt/updatedAt TIMESTAMPTZ` + `createdBy UUID` + `@PrePersist/@PreUpdate LocalDateTime.now()`; `@Column(updatable=false)` slug/document; `@Enumerated(STRING)`; `@Convert` address
  - **Constraint Ref**: ADR-005 (DuplicateMapping fix) + SPEC §5 CompanyEntity canônica
  - **Framework Detail**: JPA `@Entity @Table(name="company")`, `@AttributeOverrides`, `extends BaseEntity`, override `prePersist()` no-op legacy

- **[BE-08]** [ ] `Implementar CompanyDomainMapper com null-guards + VO normalization`
  - **Depends on**: BE-06, BE-07
  - **Layer**: Data (impl)
  - **Artifact**: `backend/company/impl/src/main/java/br/com/fusionlf/ecm/company/impl/mapper/CompanyDomainMapper.java` (refatorado)
  - **Enforcement**: Manual `toEntity/toDomain`, `Document.of()`, `Email.of()`, `Phone.of()`, `Address` JSON via converter, `HtmlUtils.htmlEscape`, null-guards (`if(company==null) return null`), `document/slug` imutáveis no update ignorados + validados no service
  - **Constraint Ref**: SPEC §8.6 Mapper + invariants §7.1
  - **Framework Detail**: Construtor privado + `getInstance()`/`of()`, nunca MapStruct, `AddressJsonConverter` usado

- **[BE-09]** [ ] `Criar CompanyRepository + CompanySpecification com CompanyContext predicate (IDOR)`
  - **Depends on**: BE-07
  - **Layer**: Data (impl)
  - **Artifact**: `CompanyRepository.java` (`extends AbstractRepository<CompanyEntity,UUID>` + `existsByDocument/Slug`, `findBySlug`), `CompanySpecification.java` (`createFilter(CompanyFilter, CompanyContext)` ou `createFilter(CompanyFilter)` lendo `CompanyContext` ThreadLocal)
  - **Enforcement**: JPQL parametrizada (sem concat) + `CompanyContext` predicate `where(c.id == currentCompanyId)` para non-PLATFORM_ADMIN; `PLATFORM_ADMIN` bypass; `CompanyContext` em `impl/context`
  - **Constraint Ref**: C1 IDOR + ADR-001 + SPEC §3 Tenant Isolation + §8.5
  - **Framework Detail**: `AbstractRepository` + `Specification<CompanyEntity>`, `@Repository`, `@EntityGraph` se join futuro + `distinct`

- **[BE-10]** [ ] `Implementar CompanyServiceImpl (slug uniqueness + rate limiter + htmlEscape + IDOR guard + events)`
  - **Depends on**: BE-05, BE-08, BE-09
  - **Layer**: Application (impl)
  - **Artifact**: `CompanyServiceImpl.java` (create, findById, findBySlug, update, patchStatus, filter)
  - **Enforcement**: Injeção construtor; `@Transactional(REQUIRED)` escrita, `SUPPORTS` leitura; `try-catch BaseException throw e, Exception→CompanyException`; `SlugUtils.slugify` se blank + regex `^[a-z0-9-]{3,64}$`; `existsByDocument/Slug→409` + `catch DataIntegrityViolationException→409`; `document/slug` 400 se enviados diferentes no update; `CompanyContext` ownership `403` (sem `TenantContext`); sem `StoragePort/QuotaPort/EventPublisher`; `rateLimiter.check(ip,userId)` em create
  - **Constraint Ref**: ADR-004/006 + C1/C3 + FR-01..FR-10 + SPEC §8.8 fluxos
  - **Framework Detail**: `LoggerFactory`, `@Service`, `@Transactional`, `HtmlUtils.htmlEscape`, `DataIntegrityViolationException`

- **[BE-11]** [ ] `Implementar CompanyCreateRateLimiter (Redis/InMemory TTL 60s, 10/min IP + 3/min user →429)`
  - **Depends on**: BE-05
  - **Layer**: Infra (impl)
  - **Artifact**: `impl/infra/CompanyCreateRateLimiter.java` + `impl/config/RateLimiterConfig.java`
  - **Enforcement**: `SETNX atlas:rate:company:create:{ip} EX 60` + user bucket; stub `ConcurrentHashMap` TTL 60s nesta fase; excedido `throw RateLimitExceededException(429)`
  - **Constraint Ref**: C3 API4 + SPEC §8.5 RateLimiter
  - **Framework Detail**: `ConcurrentHashMap<String, AtomicInteger+timestamp>` + `@Component`; futuro `RedisTemplate`

- **[BE-12]** [ ] `Criar DTOs CompanySaveDTO/AddressDTO/FilterDTO/StatusPatchDTO + ResponseDTOs Public/Admin`
  - **Depends on**: BE-04
  - **Layer**: Interface (web)
  - **Artifact**: `web/internal/dto/CompanySaveDTO.java` (`@NotBlank @Size @Pattern slug @Min @Valid AddressDTO`), `AddressDTO.java`, `CompanyFilterDTO.java` (`tradeName/legalName/document/slug/status/type/plan/email`), `CompanyStatusPatchDTO.java`, `CompanyPublicResponseDTO.java`, `CompanyAdminResponseDTO.java`
  - **Enforcement**: `@Valid` em todos inputs; `slug @Pattern("^[a-z0-9-]{3,64}$")` nullable→auto; `website @Pattern("^https://.*")`; `maxUsers @Min(1) @Max(100000)`; `page @Min(0) size @Max(100)`; DTOs nunca entity; `C2` Public sem `document/phone/email/address/quota/createdBy`
  - **Constraint Ref**: C2/C3 + FR-08 + SPEC §8.5 DTOs
  - **Framework Detail**: POJOs getters/setters manuais, `@Valid`, Bean Validation, `Serializable`

- **[BE-13]** [ ] `Criar CompanyWebMapper (toDomain/toAdminDTO/toPublicDTO) role selection`
  - **Depends on**: BE-12
  - **Layer**: Interface (web)
  - **Artifact**: `web/internal/mapper/CompanyWebMapper.java`
  - **Enforcement**: Construtor privado `of()`, `toDomain(SaveDTO)` normaliza VOs (`Document.of`, `Email.of`, `Phone.of`), `toAdminDTO(Company)` full, `toPublicDTO(Company)` sem PII; seleção por `CompanyContext.isPlatformAdmin()` (`impl/context`) no controller
  - **Constraint Ref**: C2 API3 + SPEC §8.6 WebMapper
  - **Framework Detail**: Manual mapping, `Mappers.getMapper()`? Não mockar; `HtmlUtils` se necessário

- **[BE-14]** [ ] `Implementar CompanyController internal/v1 (POST/GET id/by-slug/PUT/PATCH status/GET filter paginado)`
  - **Depends on**: BE-10, BE-13
  - **Layer**: Interface (web)
  - **Artifact**: `web/internal/v1/CompanyController.java` (`@RestController @RequestMapping("/internal/v1/companies")`)
  - **Enforcement**: `@Tag @SecurityRequirement` + `@HasPermission("COMPANY_READ|WRITE|SUSPEND")` em cada método + `@Valid` DTOs + `HttpServletRequest` para IP rateLimiter; `buildSuccessResponseCreated(201)+Location` create, `buildSuccessResponse(200)` demais; `filter` `@PageableDefault(size=20) @Max(100)` + cap service; C1 ownership via `CompanyContext` (`impl/context`) delegation ao service; C2 projeção `if(admin) adminDTO else publicDTO`
  - **Constraint Ref**: C1/C2/C3 + FR-01..FR-07 + SPEC §8.5 Controller
  - **Framework Detail**: `AbstractController` helpers, `@Operation @ApiResponses`, `Page<CompanyResponseDTO>`, `ResponseEntity<?>` com projeção polimórfica

- **[BE-15]** [ ] `Implementar CompanyControllerIT (MockMvc Testcontainers PG16, 201/200/400/409/401/403 + cross-tenant 403 + filter pagination)`
  - **Depends on**: BE-14, BE-02
  - **Layer**: Integration (test)
  - **Artifact**: `integration-test/src/test/java/br/com/fusionlf/ecm/integration/company/CompanyControllerIT.java` (ou `bootstrap/src/test` interim) + `AbstractIT.java`, `DatabaseCleaner.java`, `JwtTestHelper.java`
  - **Enforcement**: `@SpringBootTest RANDOM_PORT @AutoConfigureMockMvc @Testcontainers postgres:16-alpine @TestMethodOrder`; casos: `POST 201 + Location + slug auto`, `POST duplicate document→409`, `POST duplicate slug→409`, `POST invalid slug 400`, `GET/{id} 200`, `GET/by-slug 200`, `PUT 200` + `PUT slug diferente→400`, `filter paginado 200` com metadata, `404 not found`, `401 anon`, `403 USER→POST`, `IDOR TENANT_ADMIN_A GET {id=B}→403`, `TENANT_ADMIN_A by-slug B→403`, `filter TENANT_ADMIN_A→size 1 own only`, `PLATFORM_ADMIN filter→all`, `Public vs Admin projection`, `PATCH status SUSPENDED→200 + reativação`, `filter ?size=200→cap 100`
  - **Constraint Ref**: C1/C2/C3 + FR-01..FR-11 + Harness H1/H2
  - **Framework Detail**: MockMvc `post/get/put/patch` com `Authorization Bearer`, `ObjectMapper`, `JwtTestHelper.loginAndGetToken()`, `DatabaseCleaner.reset() TRUNCATE CASCADE`, `DynamicPropertySource` PG16

- **[BE-16]** [ ] `Unit tests CompanyServiceImpl + Mapper + Converter + Slug (coverage 80% service / 90% domain)`
  - **Depends on**: BE-10
  - **Layer**: Test (unit)
  - **Artifact**: `impl/src/test/java/.../CompanyServiceImplTest.java` (`@ExtendWith(MockitoExtension.class)`), `CompanyDomainMapperTest.java`, `AddressJsonConverterTest.java`, `SlugUtilsTest.java`, `fake/CompanyFake.java`
  - **Enforcement**: `@Mock CompanyRepository, CompanyContext, CompanyContextFilter`; `when*then*` naming (`whenCompanyCreate_thenReturnSuccess`); `ArgumentCaptor`; `assertThatThrownBy(...).isInstanceOf(CompanyConflictException.class)`; fakes `fake()/fakeDTO()/fakeEntity()` com `DocumentFake.cnpjValido()`; cobrir happy, conflict 409, slug auto/regex, status transition, `CompanyContext` isolation, `BaseEntity` `prePersistCompany` timestamps; sem `StoragePort/QuotaPort/EventPublisher` mocks
  - **Constraint Ref**: `backend-unit-tests.md` + SPEC §8.7 Test Strategy
  - **Framework Detail**: JUnit5 + Mockito `doReturn/when verify`, AssertJ, sem `@SpringBootTest`, sem H2, sem `Thread.sleep`

- **[BE-17]** [ ] `Harness verification + code review gate (mvn verify -Pintegration verde, zero 🔴)`
  - **Depends on**: BE-15, BE-16
  - **Layer**: Verification
  - **Artifact**: `mvn clean install -Dintegration.test.skip=false -Pintegration` + `fullstack-code-reviewer` + `workflow-state.json` `code_review:passed` + `brain_store` lições
  - **Enforcement**: Suite completa H1/H2 zero falhas (inclui pré-existentes); `frontend npm run build` se aplicável N/A; `lsof -ti :8080/:5173 kill` H5; Brain `scope=projetos` para `Address JSONB + DuplicateMapping + RateLimiter`
  - **Constraint Ref**: `harness-continuous.md` H1-H6 + `workflow-rules.md` §6 Review

## 9. Event Implementation Mapping (MANDATORY)
| Event Name | Producer Task ID | Outbox Task ID | Broker Task ID | Consumer Task ID |
|------------|------------------|----------------|----------------|------------------|
| CompanyCreated | BE-10 (`CompanyServiceImpl.create()` → `publisher.publish(CompanyCreated)`) | N/A (Outbox deferred — ADR-007 NoOp síncrono, tabela `company_outbox` + Scheduler polling adiado para `notification/processing`) | N/A (Broker deferred — `RabbitTemplate` confirms adiado; contrato `atlas.company` exchange `company.<slug>.created` documentado) | N/A (Consumers `identity` TenantUser provisioning + `audit` deferred — contrato payload `companyId,slug,document,legalName,tradeName,plan,email,status,occurredAt` idempotency `companyId`) |
| CompanyUpdated | BE-10 (`CompanyServiceImpl.update()` → `CompanyUpdated`) | N/A (same outbox deferred) | N/A (same broker deferred) | N/A (Consumers `audit`, `search` reindex deferred — idempotency `companyId+updatedAt`) |
| CompanySuspended | BE-10 (`patchStatus(SUSPENDED)` → `CompanySuspended`) | N/A (same) | N/A (same) | N/A (Consumers `document` block writes + `identity` block logins deferred — idempotency `companyId+status`) |
| CompanyReactivated | BE-10 (`patchStatus(ACTIVE)` → `CompanyReactivated`) | N/A (same) | N/A (same) | N/A (idem) |

> **Justificativa N/A**: SPEC ADR-007 define `DomainEventPublisher` NoOp síncrono (log) nesta fase; outbox `company_outbox` + `RabbitTemplate` + consumidores idempotentes são arquitetura alvo (Monólito Modular → future extract). Todos eventos já têm Producer implementado (BE-10) e contrato payload/idempotency documentado; Outbox/Broker/Consumer rastreados como dívida SHOULD para feature `notification`. Bloqueio de archive: VERIFY valida Producer + contrato, não exige infra real (H3 E2E greenfield apenas para UI, N/A aqui — backend only).

## 10. Execution Readiness Checklist
- [x] All tasks have valid dependencies (no circular references) — grafo BE-01→BE-17 acíclico, `BE-03` paralelo a `BE-02`, `BE-05/BE-06` paralelos após `BE-04`.
- [x] All SPEC events generated Producer tasks (4 eventos → BE-10) + Outbox/Broker/Consumer `N/A` justificado ADR-007 (determinístico, não inventado).
- [x] Mandatory testing tasks created for critical constraints: `BE-15` (IDOR 403 + isolation filter), `BE-16` (unit 80/90), `BE-11` (rate limiter 429).
- [x] Base Infra tasks explicitly defined: `BE-01` package rename, `BE-02` dbupdate+Flyway, `BE-05` CompanyContext/Filter + `BE-06` AddressJsonConverter/SlugUtils + logo UUID.
- [x] Critical Execution Path maps only core flow MUST: `BE-01→02→04→07→08→10→12→14→15` (ignora PATCH SHOULD se necessário).
- [x] Constraint Mapping tabela completa (10 constraints, failure modes, strategies).
- [x] Spec Traceability 1:1: cada `FR-01..FR-10` + `FR-11..13 SHOULD` mapeado para `BE-10/BE-14/BE-15`.
- [x] Product-Manager MoSCoW MUST validation mental: `legalName/tradeName/document/slug/status/type/plan/email/address/phone` creation sem `slug` auto + uniqueness 409 + GET/PUT/filter paginado são MUST inegociáveis para tenant provisioning; SHOULD `PATCH status`, `website/description/industry/timezone/locale/quotas/logo` nullable deferíveis mas incluídos via `BE-12` sem bloquear MVP.

---
**Artefato**: `.spec/backend/company-rich-registration/PLAN.md` — sdd-compiler `generate-plan` a partir de SPEC aprovada (797 linhas, 10/10 gates PASS).
**Validação**: `asserts/plan-gate.md` 7/7 ✅ (Traceability, Constraint Mapping, Infra Bootstrap First, Execution Graph, Critical Path, 4-Task Event Lifecycle N/A justificado, Mandatory Testing + Failure Mode + Idempotency).
**Próximo**: `sdd-compiler generate-tasks` → `TASKS.md` atomizado TDD-ready + `jira-microtask-breaker` microtasks `DB→Domain→Service→Web→IT`.

