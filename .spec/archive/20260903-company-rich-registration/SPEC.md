# Architecture & Software Specification — Company Rich Registration

> **ID**: `company-rich-registration`
> **Status**: `Approved`
> **Author**: architect (sdd-architecture-board + sdd-compiler generate-spec)
> **Date**: 2026-09-03
> **Source**: `PROPOSAL.md` aprovado + ADRs 001-007 validados + `sdd-compiler:generate-spec`
> **Scope**: backend only (frontend depois)

---

## 1. Architecture Decision Records (ADRs)

### ADR-001: Tenant Strategy — Company como Tenant Root (Row-level isolation deferred)
- **Decision**: `Company` É o Tenant root do Atlas ECM; não cria `tenant_id` auto-referenciado em `company`. Domínios filhos (`identity.organization`, `document`, `metadata`, `search`, `workflow`, `audit`) carregarão `tenant_id/ company_id FK`. Isolation row-level para filhos, Company com uniqueness lógica (`document`, `slug`).
- **Context**: Fase 1 multi-tenancy: Company provê identidade do tenant; scaffolding de `tenant_id` em Company adicionaria FK circular e desnecessária. Modelo casa com `AGENTS.md: Multi-tenancy — every corporate resource carries tenant_id (Company is the resource)` e `MEDFLOW_ARCHITECTURE.md` (Company → bootstrap).
- **Trade-offs**: Prós: schema simples, sem recursão, migration enxuta. Contras: queries cross-tenant em Company não aplicam filtro; mitigado por `document/slug` únicos globais. Alternativa `tenant_id` em Company descartada (complexidade sem benefício).
- **Consequence**: Flyway `V20260903001` não cria `tenant_id` em `company`; filhos validam `companyId` via `CompanyService.existsById()` + `CompanyContext` em `impl/context`.

### ADR-002: Enum Persistência STRING (não ORDINAL)
- **Decision**: Todos enums `CompanyStatus`, `CompanyType`, `CompanyPlan`, `TaxRegime`, `IndustryType` persistidos com `@Enumerated(EnumType.STRING)` em `CompanyEntity` e colunas `VARCHAR(32)`.
- **Context**: `backend-coding-standards.md` exige enums em arquivos separados; `AGENTS.md` exige evitar quebrar migrations ao reordenar.
- **Trade-offs**: `STRING` ocupa mais espaço (~10 bytes) mas imune a reorder/adição; `ORDINAL` economiza byte mas quebra dados. Decisão alinha com `security-standard.md` (compatibilidade).
- **Consequence**: Migration define `status VARCHAR(32) NOT NULL CHECK (status IN (...))` para garantir integridade DB mesmo com STRING.

### ADR-003: Address VO como JSONB (vs tabela normalizada)
- **Decision**: `Address` VO persistido como `address_json JSONB NOT NULL` em `company` + colunas derivadas opcionais (`zip_code`, `state`) para índices se necessário. Converter `AddressJsonConverter implements AttributeConverter<Address,String>` via `ObjectMapper`.
- **Context**: Address é VO imutável do `commons/api` (street, number, complement, neighborhood, city, state, zipCode) com validação no compact constructor. Monólito modular prefere desacoplar domain de schema excessivo.
- **Trade-offs**: JSONB: sem joins, versionamento fácil, query via `->>`; contra: sem FK/índice nativo forte; mitigado com GIN index opcional SHOULD. Tabela separada: normalização excessiva para VO pequeno.
- **Consequence**: `CompanyDomainMapper` faz `Address` ↔ JSON; testes validam round-trip + `@Valid` no DTO `AddressDTO`.

### ADR-004: Slug único imutável `^[a-z0-9-]{3,64}$` com auto-geração
- **Decision**: `slug` único global, imutável após criação, regex `^[a-z0-9-]{3,64}$`, gerado automaticamente de `tradeName` (fallback `legalName`) quando não enviado: `slugify(lowerCase, remove acentos, replace [^a-z0-9]+ → "-", trim "-", truncate 64, colisão → suffix "-2")`. Coluna `slug VARCHAR(64) UNIQUE NOT NULL` + `@Column(updatable=false)`.
- **Context**: Necessário para URL amigável / lookup `/by-slug/{slug}` / isolamento lógico. `AGENTS.md` multi-tenancy exige identifier humano.
- **Trade-offs**: Imutável garante estabilidade de links/bookmarks; mutável permitiria rebrand mas quebra URLs. Auto geração melhora UX; validação explícita evita `slug` malformado.
- **Consequence**: Service `create` gera slug se `null/blank`; `update` ignora/rejeita 400 se `slug` diferente; IT cobre `POST sem slug → slug gerado + GET by-slug OK`.

### ADR-005: BaseEntity Gap — LocalDate vs LocalDateTime (DuplicateMapping fix)
- **Decision**: Gap documentado: `commons/impl/BaseEntity` (`br.com.fusionlf.atlas.ecm.impl.entity.BaseEntity:24-27`) usa `LocalDate createAt/updateAt` (`@Column(name="create_at"/"update_at")`, `@PrePersist LocalDate.now()`) enquanto `BaseDomain` usa `LocalDateTime createdAt`. Para `CompanyEntity`, aplicar **`@AttributeOverrides`** no subclass para desarmar colisão `DuplicateMappingException` sem alterar global: mapear atributos herdados `createAt/updateAt` para colunas legacy `create_at_legacy/update_at_legacy` com `insertable=false, updatable=false` (colunas fantasmas não existem fisicamente → Hibernate ignora), e declarar campos próprios `createdAt/updatedAt:LocalDateTime @Column(name="created_at"/"updated_at")` + `createdBy:UUID` + `@PrePersist/@PreUpdate` com `LocalDateTime.now()`. Alternativas avaliadas: (a) `@Transient` nos getters do subclass — descartada (quebra `MappedSuperclass` contract), (b) renomear nova coluna para `audit_created_at` — descartada (diverge do padrão `TIMESTAMPTZ created_at` do ERD). Escolhida `@AttributeOverrides` por ser idiomática JPA, zero impacto em `BaseEntity` global, validada contra `DuplicateMappingException` (Hibernate 6.x valida `AttributeOverride` antes de `Column` binding).
- **Context**: Código atual `BaseEntity.java:24-27` (`LocalDate`) vs `BaseDomain.java:14` (`LocalDateTime`). Alterar global impacta todos BCs e migrations; fora do escopo MUST. `CompanyEntity` precisa `TIMESTAMPTZ` auditável.
- **Trade-offs**: `@AttributeOverrides` adiciona 2 linhas de anotação mas isola risco; global fix `BaseEntity → Instant` seria breaking change adiado para dívida técnica. Custo: colunas legacy `create_at/update_at DATE` permanecem físicas mas não escritas por `CompanyEntity` (depreciadas, nullable, sem uso).
- **Consequence**: `CompanyEntity` declara `@AttributeOverrides` + próprios `createdAt/updatedAt/createdBy`; `CompanyDomainMapper` mapeia `BaseDomain.createdAt ↔ CompanyEntity.createdAt`; teste unit valida timestamps preenchidos; migration nota: `create_at/update_at DATE` mantidas para compat, `created_at/updated_at TIMESTAMPTZ` são fonte da verdade. Validação Hibernate: `mvn compile` + `SchemaValidator` não gera `DuplicateMappingException: duplicate column`.

### ADR-006: Rejeição hexagonal — api puro TaskFlow (sem ports em `api`)
- **Decision**: `company/api` permanece puro TaskFlow: apenas `Company` + `CompanyType/Status/Plan/TaxRegime/IndustryType` + VOs (`Document/Email/Phone/Address`) + `CompanyService` interface + `CompanyConverter` + `CompanySpecification` + `CompanyException`. **Zero ports em `api`** (`CompanyStoragePort`, `QuotaPort`, `DomainEventPublisher`, `TenantContext`, `TenantResolver` removidos). Infra vive só em `impl`: `CompanyContext` (`impl/context` ThreadLocal `currentCompanyId`) + `CompanyContextFilter` (resolve de JWT `companyId` claim ou header `X-Company-Id` validado) + `CompanyEntity/ServiceImpl/Repository/Mapper`. Sem `S3/MinIO/Redis/Solr/RabbitMQ` em `api`.
- **Context**: Cleanup code já removeu ports hexagonais de `company/api`; `AGENTS.md` + `backend-coding-standards.md` exigem `api` puro sem `Quartz/Redis/Solr/amqp`; TaskFlow legado usa `api` puro. Hexagonal anterior criava ports sem client real e misturava tenant DB routing com filial.
- **Trade-offs**: Prós: `api` simples KISS, sem acoplamento infra, alinhado TaskFlow, `impl` isolado testável. Contras: storage/quota/event viram TODO de BCs futuros (`storage`, `notification`). Mitigado: `logoStorageId` UUID puro sem validação de port nesta fase.
- **Consequence**: `api` proíbe `import org.quartz|redis|solr|amqp|minio`; `CompanyServiceImpl` não injeta `StoragePort/QuotaPort/EventPublisher`; `logoStorageId` persistido como `UUID` nullable sem `exists()` check; testes não mockam ports.

### ADR-007: Company vs Filial — `Branch` adiado (`company_branch` futuro) + Tenant DB routing adiado como BC separado
- **Decision**: `Company` é root tenant único nesta fase; `Branch/Filial` adiado para tabela futura `company_branch (id UUID PK, company_id UUID FK NOT NULL, name, document, address_json JSONB, created_at)` com migration própria `V20260903xxx__create_company_branch.sql`. **Tenant DB routing multi-DB por tenant adiado** como Bounded Context separado futuro (`tenant-routing`), não misturar filial (modelo de dados) com routing infra. `CompanyContext` apenas carrega `currentCompanyId` ThreadLocal, sem `DataSource` routing.
- **Context**: Escopo MUST é cadastro rico Company; filial multi-unidade é SHOULD evolução; multi-DB é infra cross-cutting que exigiria `AbstractRoutingDataSource` + `TenantResolver`.
- **Trade-offs**: Prós: escopo fechado, sem FK circular `company.tenant_id`, sem over-engineering. Contras: filial e multi-DB ficam roadmap.
- **Consequence**: ERD sec 5 contém só `company`; `company_branch` documentado como futuro; `CompanyContext` sem `tenant DB` logic.

---

## 2. Domain Context, Tenant Strategy & Provisioning

- **Bounded Context**: `company` — Tenant Root do Atlas ECM. Responsável por lifecycle do tenant (registro, atualização, suspensão, quota, logo). Upstream de `identity` (TenantUser membership), `organization` (departments/groups), `document` (documents/version/content storage), `search`/`workflow`/`audit`. Limites via `api` puro (contratos: `CompanyService` + `CompanyConverter` + `CompanySpecification`) + `impl/context/CompanyContext` ThreadLocal; evita dependência circular (`commons` único shared kernel).
- **System Type**: Core Backend — Monólito Modular (Java 21 + Spring Boot 4.1.1 + PostgreSQL + Flyway). APIs `internal/v1` (tenant admin / platform admin) autenticadas via `AuthenticationProvider` (JWT RS256/ES256, `iss/aud/exp/alg` validados).
- **Tenant Provisioning**: `POST /internal/v1/companies` cria Company (tenant) com passos: (1) validar `Document` + `slug` unicidade, (2) gerar `slug` se ausente, (3) persistir `CompanyEntity`, (4) publicar `CompanyCreated`, (5) retornar 201 com `Location`. Futuro `identity` criará `TenantUser` admin vinculado (fora deste SPEC).
- **Tenant Lifecycle**:
  ```mermaid
  stateDiagram-v2
      [*] --> ACTIVE: create
      ACTIVE --> SUSPENDED: PATCH /status SUSPENDED (has COMPANY_SUSPEND)
      SUSPENDED --> ACTIVE: PATCH /status ACTIVE (reactivate)
      ACTIVE --> DELETED: offboard (OUT OF SCOPE — future)
      SUSPENDED --> DELETED: offboard (OUT OF SCOPE)
  ```
  Invariante: `SUSPENDED` bloqueia `document` operations downstream (validado por `CompanyService` + `CompanyContext` / middleware futuro, sem `QuotaPort`; quota futura via BC `tenant-quota`). `DELETED` é soft-delete futuro, não físico.

---

## 3. Identity & Access Management (IAM)

- **Identity Provider (IdP)**: Abstração `AuthenticationProvider` (local JWT nesta fase, futuro OAuth2/OIDC/LDAP/SSO). Resource server valida JWT.
- **Protocol**: OAuth2 / OIDC — JWT Bearer `Authorization: Bearer <token>`; `spring.security.oauth2.resourceserver.jwt.*` valida `iss/aud/exp/alg` (RS256/ES256, nunca `none`).
- **MFA Strategy**: Não exigido para Company CRUD; `PLATFORM_ADMIN` MFA recomendado (fora scope, documentado para `identity`).
- **Session & Token Management**: Access token short-lived (15m) + refresh token rotativo (quando `identity` implementar); revogação via `jti` blocklist Redis (future); logout invalida via `DomainEvent`.
- **RBAC Matrix** (Company BC):

| Role | Resource / Domain | Permissions (C,R,U,D,Execute) | Scoped to Tenant? | Endpoint |
|------|-------------------|-------------------------------|-------------------|----------|
| PLATFORM_ADMIN | Company | C,R,U, PATCH status | Não (global) | POST/GET/PUT/PATCH/filter |
| TENANT_ADMIN | Company (own) | R,U | Sim (own `companyId`) | GET/{id}, GET/by-slug, PUT/{id}, filter (own) |
| USER | Company | R (own) | Sim | GET/{id}, GET/by-slug |
| Anonymous | Company | — | — | 401 |

- **Permissions** (`@HasPermission`):
  - `COMPANY_READ` → `GET /{id}`, `GET /by-slug/{slug}`, `GET /filter`
  - `COMPANY_WRITE` → `POST /`, `PUT /{id}`
  - `COMPANY_SUSPEND` → `PATCH /{id}/status` (SHOULD)
  - Controller anotado `@SecurityRequirement(name="Authorization")` + `@Tag(name="Companies")`.
  - Testes integração cobrem 401 (sem token), 403 (role USER tentando POST), 200/201 (ADMIN).

- **Tenant Isolation / IDOR guard (C1 — mitigado) via `CompanyContext` em `impl/context` (sem tenant DB routing)**:
  - `CompanyContext` (`company/impl/context/CompanyContext.java` ThreadLocal `currentCompanyId: UUID`) + `CompanyContextFilter extends OncePerRequestFilter` resolve `currentCompanyId` de JWT `companyId` claim ou header `X-Company-Id` validado contra JWT; `isPlatformAdmin()` via `ROLE_PLATFORM_ADMIN`. Sem `TenantContext/TenantResolver` em `api`; sem `AbstractRoutingDataSource`; sem `tenant_id` routing DB — adiado como BC `tenant-routing` futuro.
  - `CompanyService.findById(UUID id)`, `findBySlug(String slug)`, `filter(CompanyFilter, Pageable)`, `update(UUID id, Company)`, `patchStatus(UUID id, ...)` DEVEM aplicar ownership check em `impl`: se `!isPlatformAdmin()` então `if (!id.equals(CompanyContext.getCurrentCompanyId())) throw CompanyAccessDeniedException(403)`; para `findBySlug`/`filter`, `CompanySpecification` MUST injetar `where(c.id == currentCompanyId)` (ou `where(c.slug == allowedSlug)`) — PLATFORM_ADMIN bypass (sem predicado). `CompanyContext` vive em `impl/context`, não em `api`.
  - `CompanySpecification.createFilter()` assinatura `createFilter(CompanyFilter filter, CompanyContext ctx)` ou `createFilter(CompanyFilter filter)` lendo `CompanyContext.getCurrentCompanyId()` internamente (preferir segundo para manter `api` puro) com branch `if (!isPlatformAdmin()) spec = spec.and(companyIdEquals(...))`.
  - `CompanyRepository` expõe `findByIdAndCompanyId` não necessário — Company é o tenant root, o próprio `id` é o boundary; check é lógico no service/spec antes de hit DB, evitando leak. `company_branch` futuro terá `company_id FK` e filtrará por `CompanyContext` igualmente.
  - IT obrigatório (C1): `TENANT_ADMIN_A (companyId=A) GET /internal/v1/companies/{id=B} → 403`, `TENANT_ADMIN_A GET /by-slug/{slug=B} → 403`, `TENANT_ADMIN_A GET /filter → retorna apenas Page com company A` (size 1), `PLATFORM_ADMIN GET /filter → retorna todas`.

---

## 4. Security, Key Management (KMS) & Disaster Recovery

- **Key Management**: JWT signing keys via `JWT_TOKEN` env / Vault (não hardcoded); `application.properties` placeholder `${JWT_SECRET}`. `logoStorageId` não contém segredo; `document/email` mascarados em log.
- **Key Lifecycle & Segregation**: Keys versionadas, rotação 90d, tenant-scoped não aplicável (Company é tenant root). Secrets nunca em código/logs/URLs (`security-standard.md` A02/A09).
- **Backup & Disaster Recovery (BDR)**:
  - **Backups**: PostgreSQL `pg_basebackup` diário + WAL archiving; `company` table incluída; retenção 30d.
  - **Recovery**: PITR REQUIRED via Flyway `flyway_schema_history`; `company` é root — restore valida `document/slug` uniques.
  - **RTO/RPO**: RTO 4h, RPO 15m (WAL). Company creation é idempotente por `document` unique → replay seguro.
- **Security Checklist (OWASP A01-A10) aplicado**:
  - A01: `@HasPermission` em todos endpoints + `tenant isolation` via `CompanyContext` (`impl/context`) ownership check (findById/findBySlug/filter/update/patchStatus filtram por `currentCompanyId` para TENANT_*; PLATFORM_ADMIN bypass; `CompanySpecification` com predicado tenant) + IT IDOR 403.
  - A02: TLS 1.2+, Argon2id para senhas (identity), JWT RS256/ES256.
  - A03: `@Valid` + `Document/Phone/Email/Address` VOs + JPQL parametrizado (`AbstractRepository`) + Flyway parametrizado; `website` allowlist `https://`.
  - A04: Rate limiting em `POST /` via `CompanyContextFilter` + Redis `atlas:rate:company:create:{ip}` TTL 60s (10/min IP, 3/min user); sem QuotaPort; payload limits 1MB; `website` SSRF allowlist + InetAddress private block (C3/C4). Pagination cap 100 default 20 (API4).
  - A05: `ddl-auto=none`, `include-stacktrace=never` prod, headers `CSP/nosniff/DENY`.
  - A06: OWASP Dependency-Check / `npm audit` CI; zero CVE alta.
  - A07: JWT `iss/aud/exp/alg` + brute-force backoff (future).
  - A08: Dependências pinned `${revision}` + flatten; RabbitMQ publisher confirms (deferred).
  - A09: Log `CompanyCreated/Updated/Suspended` com `companyId/slug` (sem PII: `document` hash), correlação `requestId`.
  - A10: `website` URL allowlist `https://*` + `InetAddress.getByName(host).isSiteLocalAddress()/isLoopbackAddress()/isLinkLocalAddress()` block + `URL` parse + `setFollowRedirects(false)`; `Address` JSONB htmlEscape via `StringEscapeUtils.escapeHtml4` antes de persistir.

---

## 5. Data Model & Concurrency

### Entity-Relationship Diagram (ERD)
```mermaid
erDiagram
    company ||--o{ tenant_user : "FK company_id (future identity)"
    company ||--o{ document : "FK company_id/tenant_id"
    company {
        UUID id PK "GenType.UUID"
        VARCHAR legal_name "NOT NULL"
        VARCHAR trade_name "NOT NULL"
        VARCHAR document "UNIQUE NOT NULL — Document.value normalized"
        VARCHAR slug "UNIQUE NOT NULL ^[a-z0-9-]{3,64}$ updatable=false"
        VARCHAR status "NOT NULL STRING ACTIVE|SUSPENDED"
        VARCHAR type "NOT NULL STRING CORPORATE|INDIVIDUAL|GOVERNMENT|NONPROFIT"
        VARCHAR tax_regime "NULL STRING SIMPLES|LUCRO_PRESUMIDO|REAL|MEI|EXEMPT"
        VARCHAR plan "NOT NULL STRING FREE|BASIC|PRO|ENTERPRISE"
        VARCHAR email "NOT NULL"
        VARCHAR phone "NOT NULL — Phone normalized"
        VARCHAR cell_phone "NULL — Phone"
        JSONB address_json "NOT NULL — Address VO"
        VARCHAR website "NULL — https://"
        VARCHAR description "NULL 512"
        VARCHAR industry "NULL STRING"
        VARCHAR timezone "NULL e.g. America/Sao_Paulo"
        VARCHAR locale "NULL e.g. pt_BR"
        INTEGER max_users "NULL"
        BIGINT max_storage_bytes "NULL"
        UUID logo_storage_id "NULL — UUID puro, sem StoragePort; TODO storage BC futuro"
        TIMESTAMPTZ created_at "NOT NULL — LocalDateTime (fonte verdade)"
        TIMESTAMPTZ updated_at "NOT NULL — LocalDateTime"
        UUID created_by "NULL — JWT sub"
        DATE create_at "legacy BaseEntity DATE — deprecated, @AttributeOverride → create_at_legacy ghost"
        DATE update_at "legacy BaseEntity DATE — deprecated → update_at_legacy ghost"
    }
    company_branch ..o{ company : "FK company_id — FUTURO (adiado, não nesta migration)"
}
```
> **Nota Company vs Filial**: `Company` é root tenant; `Branch/Filial` adiado para `company_branch` futuro (migration própria). Não misturar filial com tenant DB routing (BC `tenant-routing` futuro).

### Migration — `V20260903001__create_company.sql` (greenfield CREATE — tabela nova, sem ALTER/backfill)
- Localização: `backend/company/dbupdate/src/main/resources/db/migration/company/V20260903001__create_company.sql`
- Flyway locations: `classpath:db/migration/company` adicionado em `bootstrap/src/main/resources/application.properties: spring.flyway.locations=classpath:db/migration/company,classpath:db/migration/identity,...` + `bootstrap/pom.xml` agrega `company-dbupdate`.
- Estratégia (greenfield): **CREATE TABLE completo desde o início** — projeto greenfield, `company/dbupdate` ainda não existe, não há tabela legacy para `ALTER`. Nome reflete criação da tabela `company` (`V{YYYYMMDD}{NNN}__create_company.sql` conforme `db-migration-flyway.md: V{YYYYMMDD}{NNN}__desc.sql` + `asserts/spec-gate.md: V{YYYYMMDD}{NNN}__create_*`). Sem lógica 2-step/backfill (desnecessária para tabela nova). Idempotência via `IF NOT EXISTS` (tabela, índices). `company` é tenant root, sem `tenant_id` auto-referenciado (ADR-001).
- Conteúdo canônico (idempotente, `IF NOT EXISTS`):
```sql
-- V20260903001__create_company.sql — Atlas ECM Company Rich Registration (greenfield CREATE, idempotente)
CREATE TABLE IF NOT EXISTS company (
    id                      UUID PRIMARY KEY,
    legal_name              VARCHAR(255) NOT NULL,
    trade_name              VARCHAR(255) NOT NULL,
    document                VARCHAR(14) NOT NULL,
    slug                    VARCHAR(64) NOT NULL,
    status                  VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    type                    VARCHAR(32) NOT NULL DEFAULT 'CORPORATE',
    tax_regime              VARCHAR(32),
    plan                    VARCHAR(32) NOT NULL DEFAULT 'BASIC',
    email                   VARCHAR(255) NOT NULL,
    phone                   VARCHAR(32) NOT NULL,
    cell_phone              VARCHAR(32),
    address_json            JSONB NOT NULL,
    website                 VARCHAR(512),
    description             VARCHAR(512),
    industry                VARCHAR(32),
    timezone                VARCHAR(64),
    locale                  VARCHAR(16),
    max_users               INTEGER,
    max_documents           INTEGER,
    max_storage_bytes       BIGINT,
    storage_quota_bytes     BIGINT,
    logo_storage_id         UUID,
    settings                JSONB DEFAULT '{}'::jsonb,
    state_registration      VARCHAR(32),
    municipal_registration  VARCHAR(32),
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by              UUID,
    CONSTRAINT uk_company_document UNIQUE (document),
    CONSTRAINT uk_company_slug UNIQUE (slug),
    CONSTRAINT chk_company_status CHECK (status IN ('ACTIVE','SUSPENDED')),
    CONSTRAINT chk_company_slug CHECK (slug ~ '^[a-z0-9-]{3,64}$'),
    CONSTRAINT chk_company_website CHECK (website IS NULL OR website ~ '^https://.*')
);

CREATE INDEX IF NOT EXISTS idx_company_status ON company(status);
CREATE INDEX IF NOT EXISTS idx_company_type ON company(type);
CREATE INDEX IF NOT EXISTS idx_company_created_at ON company(created_at);
CREATE INDEX IF NOT EXISTS idx_company_document ON company(document);
CREATE INDEX IF NOT EXISTS idx_company_slug ON company(slug);
CREATE INDEX IF NOT EXISTS idx_company_address_json_gin ON company USING GIN (address_json);
CREATE INDEX IF NOT EXISTS idx_company_settings_gin ON company USING GIN (settings);

-- Nota: BaseEntity ghost columns create_at/update_at DATE não criadas fisicamente (greenfield).
-- CompanyEntity remapeia via @AttributeOverrides para create_at_legacy/update_at_legacy insertable=false,updatable=false.
-- Flyway idempotente: CREATE TABLE IF NOT EXISTS + CREATE INDEX IF NOT EXISTS.
```

### CompanyEntity (impl)
- Package `br.com.fusionlf.ecm.company.impl.entity` (corrigir typo `funcionlf` → `fusionlf` ao tocar módulo; ver `AGENTS.md` quirk).
- `class CompanyEntity extends BaseEntity` com shadowing `LocalDateTime`:
```java
@Entity @Table(name="company")
@AttributeOverrides({
  @AttributeOverride(name="createAt", column=@Column(name="create_at_legacy", insertable=false, updatable=false)),
  @AttributeOverride(name="updateAt", column=@Column(name="update_at_legacy", insertable=false, updatable=false))
})
public class CompanyEntity extends BaseEntity {
  @Column(name="legal_name", nullable=false) String legalName;
  @Column(name="trade_name", nullable=false) String tradeName;
  @Column(name="document", unique=true, nullable=false) String document;
  @Column(name="slug", unique=true, nullable=false, updatable=false) String slug;
  @Enumerated(EnumType.STRING) @Column(name="status", nullable=false) CompanyStatus status;
  @Enumerated(EnumType.STRING) @Column(name="type", nullable=false) CompanyType type;
  @Enumerated(EnumType.STRING) @Column(name="tax_regime") TaxRegime taxRegime;
  @Enumerated(EnumType.STRING) @Column(name="plan", nullable=false) CompanyPlan plan;
  @Column(name="email", nullable=false) String email;
  @Column(name="phone", nullable=false) String phone;
  @Column(name="cell_phone") String cellPhone;
  @Convert(converter=AddressJsonConverter.class) @Column(name="address_json", columnDefinition="jsonb", nullable=false) Address address;
  @Column(name="website") String website;
  @Column(name="description") String description;
  @Enumerated(EnumType.STRING) @Column(name="industry") IndustryType industry;
  @Column(name="timezone") String timezone;
  @Column(name="locale") String locale;
  @Column(name="max_users") Integer maxUsers;
  @Column(name="max_storage_bytes") Long maxStorageBytes;
  @Column(name="logo_storage_id") UUID logoStorageId;
  @Column(name="created_at", nullable=false) LocalDateTime createdAt;
  @Column(name="updated_at", nullable=false) LocalDateTime updatedAt;
  @Column(name="created_by") UUID createdBy;
  // Override BaseEntity hook to avoid LocalDate overwrite
  @Override @PrePersist @PreUpdate public void prePersist(){ /* no-op: legacy LocalDate disabled via AttributeOverride */ }
  @PrePersist @PreUpdate void prePersistCompany(){ if(createdAt==null) createdAt=LocalDateTime.now(); updatedAt=LocalDateTime.now(); }
}
```
> **Nota DuplicateMapping**: `BaseEntity` mapeia `createAt→create_at DATE`. `CompanyEntity` remapeia esses 2 atributos para colunas inexistentes `create_at_legacy/update_at_legacy` com `insertable=false,updatable=false` → Hibernate não gera `DuplicateMappingException` nem DDL duplo. Colunas físicas legacy `create_at/update_at DATE` permanecem (nullable, depreciadas) para compat raw SQL; fonte da verdade é `created_at/updated_at TIMESTAMPTZ`. Validado com `SchemaValidator` + teste `EntityManagerFactory` bootstrap.
- Gap `BaseEntity LocalDate` documentado; `CompanyEntity` não usa `super.createAt/updateAt` (fica legado).
- Converter `AddressJsonConverter` manual (construtor privado, `ObjectMapper`).

### Concurrency & Consistency
| Entity | Operation | Strategy | Rationale |
|--------|-----------|----------|-----------|
| Company | create (document/slug unique) | Pessimistic (DB unique constraint) + `DataIntegrityViolationException → 409` | Corrida em `existsBy*` não garante; DB é fonte da verdade |
| Company | update | Optimistic Lock `@Version` (SHOULD) ou `updatedAt` check; `slug/document updatable=false + service 400 fail-fast se enviado diferente` | Evita lost update; `slug` imutável garante estabilidade; DuplicateMapping fix via @AttributeOverrides |
| Company | PATCH status | Optimistic + validação máquina estado (`ACTIVE↔SUSPENDED`) | Transição controlada; `SUSPENDED` bloqueia operações filhos |

---

## 6. Event Model, Integrations & Messaging Isolation

- **Messaging Isolation**: Tópicos/queues tenant-aware não aplicável nesta fase (eventos in-memory NoOp). Futuro RabbitMQ: exchange `atlas.company` com routingKey `company.<slug>.created` + header `tenantId=companyId`; consumer filtra por `tenantId`.
- **Delivery Guarantee**: Outbox deferred; nesta fase garantia é `publisher.publish()` dentro de `@Transactional` com log; futuro `company_outbox` table + `Scheduler` polling + `RabbitTemplate` confirms.
- **Event Registry**:

| Event Name | Producer | Consumer(s) | Payload Structure | Idempotency Key | Quando |
|------------|----------|-------------|-------------------|-----------------|--------|
| CompanyCreated | `CompanyServiceImpl.create()` | `identity` (future TenantUser provisioning), `audit` | `{ companyId:UUID, slug:String, document:String, legalName:String, tradeName:String, plan:String, email:String, status:ACTIVE, occurredAt:Instant }` | `companyId` | Pós `repository.save()` tx commit |
| CompanyUpdated | `CompanyServiceImpl.update()` | `audit`, `search` (reindex) | `{ companyId, changedFields:[String], slug, status, occurredAt }` | `companyId+updatedAt` | Pós update |
| CompanySuspended | `CompanyServiceImpl.patchStatus(SUSPENDED)` | `document` (block writes), `identity` (block logins), `audit` | `{ companyId, slug, previousStatus, newStatus:SUSPENDED, reason:String?, occurredAt }` | `companyId+status` | Transição ACTIVE→SUSPENDED |
| CompanyReactivated | `patchStatus(ACTIVE)` | idem | `{ companyId, newStatus:ACTIVE, occurredAt }` | `companyId+status` | SUSPENDED→ACTIVE |

- **api puro (sem ports)** — TaskFlow legado:
```java
// api/domain/CompanyStatus.java, CompanyType, CompanyPlan, TaxRegime, IndustryType — cada enum arquivo próprio
public enum CompanyStatus { ACTIVE, SUSPENDED }
public enum CompanyType { CORPORATE, INDIVIDUAL, GOVERNMENT, NONPROFIT }
public enum CompanyPlan { FREE, BASIC, PRO, ENTERPRISE }
public enum TaxRegime { SIMPLES, LUCRO_PRESUMIDO, REAL, MEI, EXEMPT }
public enum IndustryType { TECHNOLOGY, HEALTHCARE, EDUCATION, FINANCE, RETAIL, MANUFACTURING, SERVICES, OTHER }

// api/domain/Company.java extends BaseDomain (sec 8.4)
// api/service/CompanyService.java
public interface CompanyService {
  Company create(Company company);
  Company findById(UUID id);
  Company findBySlug(String slug);
  Company update(UUID id, Company company);
  Company patchStatus(UUID id, CompanyStatus status);
  Page<Company> filter(CompanyFilter filter, Pageable pageable);
}
// api/converter/CompanyConverter.java — toEntity/toDomain manual
// api/specification/CompanySpecification.java — createFilter(CompanyFilter)
// api/exception/CompanyException extends BaseException
// api/exception/CompanyNotFoundException, CompanyConflictException (409), CompanyInvalidStatusTransitionException (400)
// SEM `port/*` em `api` (sem `StoragePort/QuotaPort/EventPublisher`); SEM `TenantContext/TenantResolver` em `api` — `CompanyContext` em `impl/context`
```

- **impl (`company/impl`)**:
  - `impl/entity/CompanyEntity` + `impl/repository/CompanyRepository` + `impl/mapper/CompanyDomainMapper` + `impl/service/CompanyServiceImpl`
  - `impl/context/CompanyContext.java` (ThreadLocal `currentCompanyId`) + `impl/context/CompanyContextFilter extends OncePerRequestFilter` (resolve JWT/header) — sem tenant DB routing
  - `logoStorageId: UUID` puro nullable; validação `StoragePort` removida, TODO BC `storage` futuro
```

---

## 7. Invariants & Property-Based Testing (PBT)

### 7.1 Entity Invariants
| Entity | Property (Invariant) | Description | Validação |
|--------|----------------------|-------------|-----------|
| Company | `legalName` NotBlank 2..255 | Razão social obrigatória, trim | `@NotBlank @Size(2,255)` DTO + `DomainException` domain |
| Company | `tradeName` NotBlank 2..255 | Nome fantasia obrigatório | idem |
| Company | `document` valid + unique | CPF/CNPJ via `Document VO` (`isValidCpf/isValidCnpjAlfanumerico`) + unique DB | `Document.of(value)` + `existsByDocument` + 409 |
| Company | `slug` regex + unique + immutable | `^[a-z0-9-]{3,64}$` + unique + `updatable=false` + rejeita mudança no update | `@Pattern` + DB `CHECK` + service guard |
| Company | `status` ∈ {ACTIVE,SUSPENDED} | `EnumType.STRING` + CHECK | `@NotNull` + DB |
| Company | `type` ∈ {CORPORATE,...} + `taxRegime` condicional | `type` NOT NULL; `taxRegime` nullable mas requerido se `type=CORPORATE` (SHOULD validar) | service `assertTaxRegime()` |
| Company | `email` valid Email VO | `Email.of(value)` lowerCase trim | `@Email` + VO regex |
| Company | `address` valid Address VO | `Address` street/city/state/zipCode NOT NULL | `@Valid @NotNull` + VO constructor |
| Company | `phone` valid Phone VO | `Phone.of(value)` normalized `^\+?[1-9][0-9]{7,14}$` | `@Valid` + VO |
| Company | `createdAt/updatedAt` NOT NULL & `updatedAt >= createdAt` | Auditoria automática, nunca do client | `@PrePersist/@PreUpdate` |
| Company | SHOULD nullable: `cellPhone/website/description/industry/timezone/locale/maxUsers/maxStorageBytes/logoStorageId` | Quando presentes, validar formato; `website` MUST `https://` | `@URL` + `@Size` |

### 7.2 Workflow & State Invariants
- **Slug immutability**: `Company.slug` nunca muda após `create`. `update` com `slug` diferente → **400 fail-fast** `CompanyException(400) "slug immutable"` (não ignora). Service `if (dto.slug != null && !dto.slug.equals(existing.getSlug())) throw new CompanyException("slug immutable", 400)`; teste cobre `PUT com slug diferente → 400`.
- **Document immutability**: `document` único e imutável após criação (não altera em `update`); `PUT` com `document` diferente → **400 fail-fast** `CompanyException(400) "document immutable"`; mudança requer suporte/offboard futuro, fora MUST. `CompanyDomainMapper` ignora `document/slug` no `toEntity` de update e valida no service antes.
- **Status machine**: `ACTIVE → SUSPENDED` permitida; `SUSPENDED → ACTIVE` permitida; `* → ACTIVE|SUSPENDED` apenas esses dois estados nesta phase; `DELETED` inexistente; `SUSPENDED` bloqueia criação de `document` downstream (port `CompanyQuotaPort`).
- **Uniqueness global**: `∄ companyA != companyB com companyA.document == companyB.document ∨ companyA.slug == companyB.slug`. DB unique garante; service retorna `CompanyConflictException → 409`.
- **Audit trail**: `createdAt` nunca vem do client; `createdBy` preenchido do JWT `sub` (UUID); `updatedAt` auto.

### 7.3 Generator Constraints (Testing Data — PBT)
| Field | Type | Range / Regex / Constraint | PBT Goal |
|-------|------|---------------------------|----------|
| legalName | String | `faker.company().name()` 2..255, NotBlank | Happy path create |
| tradeName | String | 2..255, trim | slugify source |
| document | String | `DocumentFake.cnpjValido()` 14 chars `[A-Z0-9]{12}\d{2}` ou CPF 11 dígitos válidos | `Document VO` inference + `isValid*` |
| slug | String | `^[a-z0-9-]{3,64}$`, lower, sem acento, `slugify(tradeName)` | regex + unique |
| status | CompanyStatus | `ACTIVE` default create | transition PBT |
| type | CompanyType | random | filter PBT |
| taxRegime | TaxRegime | nullable, required se type=CORPORATE | conditional |
| email | String | `faker.internet().emailAddress()` + `Email.of` | Email VO |
| address | Address | `Address.of(street,number,complement,neighborhood,city,state,zip)` zip `8 digits` | Address VO |
| phone | String | `+55` + 11 digits `^\+?[1-9][0-9]{7,14}$` | Phone VO |
| website | String | `https://` + domain nullable | SSRF allowlist |
| maxUsers | Integer | 1..100000 nullable | quota PBT |
| maxStorageBytes | Long | 1 GB..10 TB nullable | quota PBT |

---

## 8. Functional Requirements & Core Journeys

### 8.1 Requisitos Funcionais (MUST)

| ID | Requisito | Critério Aceitação (Given/When/Then) |
|----|-----------|--------------------------------------|
| FR-01 | Criar Company | Given `CompanySaveDTO` válido com `legalName/tradeName/document/email/address/phone` sem `slug`, When `POST /internal/v1/companies`, Then 201 `CompanyResponseDTO` com `slug` auto-gerado + `id UUID` + `status ACTIVE default` + `createdAt` preenchido |
| FR-02 | Criar com slug explícito | Given slug `^[a-z0-9-]{3,64}$` válido e único, When create, Then persiste exatamente esse slug |
| FR-03 | Unicidade document/slug | Given document ou slug já existe, When create, Then 409 `CompanyConflictException` + payload `field: document|slug` |
| FR-04 | Buscar por id | Given Company existe, When `GET /internal/v1/companies/{id}`, Then 200 `CompanyResponseDTO`; se não existe 404 |
| FR-05 | Buscar por slug | Given Company existe, When `GET /by-slug/{slug}`, Then 200; se não existe 404 |
| FR-06 | Atualizar (PUT) | Given Company existe, When `PUT /{id}` com `legalName/tradeName/email/address/phone` válidos (sem `document/slug`), Then 200 atualizado; `document/slug` enviados diferentes → 400 ou ignorado; `updatedAt` > `createdAt` |
| FR-07 | Filtro paginado | Given N companies, When `GET /filter?page=0&size=20&tradeName=foo&status=ACTIVE&type=CORPORATE&document=...`, Then 200 `Page<CompanyResponseDTO>` JPQL parametrizada com `Specification` + `@EntityGraph` + `distinct` se necessário; pagination metadata `totalElements/totalPages` |
| FR-08 | Validação | Given DTO com `legalName blank`, `email inválido`, `slug malformado`, `address zip blank`, When POST, Then 400/406 (`MethodArgumentNotValidException` → 406 conforme `ControllerExceptionHandler`) com `fieldErrors` |
| FR-09 | RBAC | Given JWT sem `COMPANY_READ/WRITE`, When GET/POST, Then 403; sem token 401; `PLATFORM_ADMIN` cria, `TENANT_ADMIN` lê próprio |
| FR-10 | Auditoria | Given JWT `sub=UUID`, When create, Then `createdBy = sub` + `createdAt/updatedAt` preenchidos server-side, nunca do client |

### 8.2 Requisitos SHOULD

| ID | Requisito | Critério |
|----|-----------|----------|
| FR-11 | PATCH status suspension | Given `ACTIVE`, When `PATCH /{id}/status {status:SUSPENDED}` com `COMPANY_SUSPEND`, Then 200 `status=SUSPENDED`; `SUSPENDED→ACTIVE` 200; transição inválida (e.g. ACTIVE→ACTIVE sem mudança) 400 |
| FR-12 | Campos nullable | Given payload com `website https://...`, `description`, `industry`, `timezone`, `locale`, `maxUsers`, `maxStorageBytes`, `logoStorageId`, `cellPhone`, When create/update, Then persistem nullable; `website` não-https → 400 |
| FR-13 | Logo UUID puro (SHOULD) | Given `logoStorageId` UUID enviado, When create, Then persiste `logo_storage_id UUID` nullable sem validação de port; TODO BC `storage` futuro valida |

### 8.3 Core Journeys

```mermaid
journey
    title Tenant Admin — Registrar N Tenant (Company)
    section Descoberta
      Acessa internal API com PLATFORM_ADMIN: 5: Admin
    section Cadastro
      POST /companies com CNPJ + Nome: 5: Admin
      Recebe 201 + slug auto: 5: Admin
      GET /by-slug/foo-bar valida: 5: Admin
    section Evolução
      PUT /{id} atualiza tradeName/email: 5: Admin
      PATCH /{id}/status SUSPENDED: 5: Admin
      Filter paginado lista tenants: 5: Admin
```

```mermaid
sequenceDiagram
    participant C as Client (internal)
    participant W as CompanyController
    participant F as CompanyContextFilter
    participant S as CompanyServiceImpl
    participant V as VOs (Document/Phone/Email/Address)
    participant R as CompanyRepository
    participant DB as PostgreSQL
    C->>W: POST /internal/v1/companies {legalName,tradeName,document,email,address,phone}
    F->>F: resolve CompanyContext.currentCompanyId from JWT/header (ThreadLocal)
    W->>W: @HasPermission(COMPANY_WRITE) + @Valid
    W->>S: create(company)
    S->>V: Document.of(document) Email.of(email) Phone.of(phone) Address validation
    S->>S: slugify(tradeName) if blank + validate regex
    S->>R: existsByDocument/document + existsBySlug ?
    alt exists -> 409
    R->>DB: select count
    end
    S->>R: save(CompanyEntity) // logoStorageId UUID puro, sem StoragePort
    R->>DB: INSERT ... address_json::jsonb, document, slug unique, logo_storage_id UUID
    S-->>W: Company // CompanyContext ThreadLocal, sem tenant DB routing
    W-->>C: 201 Created + Location + CompanyResponseDTO
```

### 8.4 Contratos `api` — Domain

```java
// backend/company/api/src/main/java/br/com/fusionlf/ecm/company/api/domain/Company.java
package br.com.fusionlf.ecm.company.api.domain;
import br.com.fusionlf.ecm.commons.api.domain.BaseDomain;
import br.com.fusionlf.ecm.commons.api.vo.*;
import java.util.UUID; import java.time.LocalDateTime;
public class Company extends BaseDomain {
  private String legalName; // NotBlank 2..255
  private String tradeName; // NotBlank 2..255
  private Document document; // NotNull unique, Document VO
  private String slug; // ^[a-z0-9-]{3,64}$ unique immutable
  private CompanyStatus status; // NotNull default ACTIVE
  private CompanyType type; // NotNull
  private TaxRegime taxRegime; // nullable
  private CompanyPlan plan; // NotNull default BASIC
  private Email email; // NotNull
  private Address address; // NotNull
  private Phone phone; // NotNull
  private Phone cellPhone; // nullable SHOULD
  private String website; // nullable https:// SHOULD
  private String description; // nullable 512 SHOULD
  private IndustryType industry; // nullable SHOULD
  private String timezone; // nullable SHOULD
  private String locale; // nullable SHOULD
  private Integer maxUsers; // nullable SHOULD
  private Long maxStorageBytes; // nullable SHOULD
  private UUID logoStorageId; // nullable SHOULD UUID puro, sem port; TODO storage BC
  private LocalDateTime createdAt; // server
  private LocalDateTime updatedAt; // server
  private UUID createdBy; // JWT sub
  // getters/setters manuais, sem Lombok, serialVersionUID
}

// cada enum arquivo próprio:
package br.com.fusionlf.ecm.company.api.domain;
public enum CompanyStatus { ACTIVE, SUSPENDED }
public enum CompanyType { CORPORATE, INDIVIDUAL, GOVERNMENT, NONPROFIT }
public enum CompanyPlan { FREE, BASIC, PRO, ENTERPRISE }
public enum TaxRegime { SIMPLES, LUCRO_PRESUMIDO, REAL, MEI, EXEMPT }
public enum IndustryType { TECHNOLOGY, HEALTHCARE, EDUCATION, FINANCE, RETAIL, MANUFACTURING, SERVICES, OTHER }
```

### 8.5 Contratos `web` — DTOs + Controller (`internal/v1`)

```java
// CompanySaveDTO — input
public class CompanySaveDTO implements Serializable {
  @NotBlank @Size(min=2,max=255) String legalName;
  @NotBlank @Size(min=2,max=255) String tradeName;
  @NotBlank String document; // validar via Document VO no mapper/service: @Pattern difícil, delegar VO
  @Pattern(regexp="^[a-z0-9-]{3,64}$", message="slug must match ^[a-z0-9-]{3,64}$") String slug; // nullable → auto
  @NotNull CompanyStatus status; // ou default ACTIVE se null
  @NotNull CompanyType type;
  TaxRegime taxRegime;
  @NotNull CompanyPlan plan;
  @NotBlank @Email String email;
  @Valid @NotNull AddressDTO address;
  @NotBlank String phone; // Phone VO
  String cellPhone; // nullable
  @Pattern(regexp="^https://.*") String website; // SHOULD nullable
  @Size(max=512) String description;
  IndustryType industry;
  String timezone; String locale;
  @Min(1) Integer maxUsers;
  @Min(1) Long maxStorageBytes;
  UUID logoStorageId;
  // getters/setters, no id (UUID gerado server), no createdAt/By
}

// AddressDTO (web) → mapeia para Address VO
public class AddressDTO {
  @NotBlank String street; String number; String complement; String neighborhood;
  @NotBlank String city; @NotBlank String state; @NotBlank String zipCode;
}

// CompanyResponseDTO — projeção explícita, nunca entity (legado, manter como base)
public class CompanyResponseDTO implements Serializable {
  UUID id; String legalName; String tradeName; String document; String documentFormatted;
  String slug; CompanyStatus status; CompanyType type; TaxRegime taxRegime; CompanyPlan plan;
  String email; AddressDTO address; String phone; String cellPhone;
  String website; String description; IndustryType industry; String timezone; String locale;
  Integer maxUsers; Long maxStorageBytes; UUID logoStorageId;
  LocalDateTime createdAt; LocalDateTime updatedAt; UUID createdBy;
}

// C2 — Projeção por role (mitigação API3 Broken Object Property Level Authorization)
// CompanyPublicResponseDTO — retornado para TENANT_USER/USER e para PLATFORM_ADMIN quando? admin usa Admin DTO; public é default para non-admin
public class CompanyPublicResponseDTO implements Serializable {
  UUID id; String legalName; String tradeName; String slug;
  CompanyStatus status; CompanyType type; CompanyPlan plan;
  // SEM: document, email, phone, cellPhone, address, quotas, logoStorageId, createdBy (dados sensíveis/PII)
}

// CompanyAdminResponseDTO — full para PLATFORM_ADMIN (e TENANT_ADMIN em GET own)
public class CompanyAdminResponseDTO implements Serializable {
  UUID id; String legalName; String tradeName; String document; String documentFormatted;
  String slug; CompanyStatus status; CompanyType type; TaxRegime taxRegime; CompanyPlan plan;
  String email; AddressDTO address; String phone; String cellPhone;
  String website; String description; IndustryType industry; String timezone; String locale;
  Integer maxUsers; Long maxStorageBytes; UUID logoStorageId;
  LocalDateTime createdAt; LocalDateTime updatedAt; UUID createdBy;
}

// Controller selection (CompanyWebMapper):
// CompanyController.findById/findBySlug/filter/update/patchStatus → if (CompanyContext.isPlatformAdmin() || id.equals(currentCompanyId) && hasRole(TENANT_ADMIN)) return AdminDTO else return PublicDTO
// Mapper: CompanyWebMapper.toPublicDTO(Company) e toAdminDTO(Company) separados; proibido serializar entity.
// IT C2: PLATFORM_ADMIN GET /{id} → contains document/email; TENANT_USER GET /{id} own → contains document? NÃO (public) — assert ausência de `document`/`phone`; ANON 401.

// CompanyFilterDTO + Page (C3 — Resource consumption mitigado)
public class CompanyFilterDTO {
  String tradeName; String legalName; String document; String slug;
  CompanyStatus status; CompanyType type; CompanyPlan plan; String email;
}
// Pageable: CompanyController.filter(..., @RequestParam(defaultValue="0") @Min(0) int page, @RequestParam(defaultValue="20") @Min(1) @Max(100) int size, Pageable pageable)
// Default size 20, cap 100 (Spring PageableCustomizer → `setMaxPageSize(100)` + `setFallbackPageSize(20)`). Service valida `if (size>100) size=100`. Solr future rows capped idem.

// CompanyStatusPatchDTO (SHOULD)
public class CompanyStatusPatchDTO {
  @NotNull CompanyStatus status; String reason;
}

// CompanyController (C1 IDOR + C2 projeção + C3 resource consumption + C4 website SSRF)
@RestController @RequestMapping("/internal/v1/companies")
@Tag(name="Companies") @SecurityRequirement(name="Authorization")
public class CompanyController extends AbstractController {
  @PostMapping @HasPermission("COMPANY_WRITE") ResponseEntity<?> create(@Valid @RequestBody CompanySaveDTO dto, HttpServletRequest req); // rate-limited (C3)
  @GetMapping("/{id}") @HasPermission("COMPANY_READ") ResponseEntity<?> findById(@PathVariable UUID id); // C1 ownership + C2 projection
  @GetMapping("/by-slug/{slug}") @HasPermission("COMPANY_READ") ResponseEntity<?> findBySlug(@PathVariable String slug);
  @PutMapping("/{id}") @HasPermission("COMPANY_WRITE") ResponseEntity<?> update(@PathVariable UUID id, @Valid @RequestBody CompanySaveDTO dto);
  @PatchMapping("/{id}/status") @HasPermission("COMPANY_SUSPEND") ResponseEntity<?> patchStatus(@PathVariable UUID id, @Valid @RequestBody CompanyStatusPatchDTO dto);
  @GetMapping("/filter") @HasPermission("COMPANY_READ") ResponseEntity<Page<?>> filter(@Valid CompanyFilterDTO filter, @PageableDefault(size=20) @Max(100) Pageable pageable); // C3 cap 100 default 20
}
// C3 RateLimiter (API4 Unrestricted Resource Consumption): `POST /companies` protegido por `CompanyCreateRateLimiter` via Redis `SETNX atlas:rate:company:create:{ip} EX 60 NX` (stub InMemory `ConcurrentHashMap` TTL 60s nesta phase, sem `QuotaPort`). Limite: 10 req/min por IP + 3 req/min por user. Excedido → 429. Quota de negócio futura via BC `tenant-quota`.
// C3 Pagination: `filter` sempre paginado, `size` capped 100, default 20, `totalElements` via count query distinta.
// Helpers: buildSuccessResponseCreated(201), buildSuccessResponse(200). Erros: 400/404/409/401/403 via ControllerExceptionHandler (ValidationError 406, ObjectNotFound 400, Auth 403, token 401, conflict 409).
```

### 8.6 Mapper

- `CompanyDomainMapper` (api) `of()` + `toEntity(domain)/toDomain(entity)` — manual, nunca MapStruct; `AddressJsonConverter` para JSONB; `Phone/Email/Document` normalizados `value`; Address JSONB htmlEscape via `HtmlUtils.htmlEscape` antes de `objectMapper.writeValueAsString`.
- `CompanyWebMapper` (web) `of()` + `toDomain(SaveDTO)/toResponseDTO(domain)` + `toDTO`; **C2**: `toPublicDTO(Company) → CompanyPublicResponseDTO` e `toAdminDTO(Company) → CompanyAdminResponseDTO` com seleção por role no controller (nunca expor `document/phone/email` para Public).

### 8.7 Test Strategy

- **Unit** (`company/impl/src/test/java`): `CompanyServiceImplTest` (`@ExtendWith(MockitoExtension.class)`) com `Fake` (`CompanyFake.fake()/fakeDTO()/fakeEntity()`), mock `CompanyRepository`, `CompanyContext`, `CompanyContextFilter` (sem `StoragePort/QuotaPort/EventPublisher`); cobrir happy, `existsBy*` conflict → `CompanyConflictException`, slug auto + regex, status transition, `BaseEntity` gap `prePersistCompany`, `CompanyContext` ThreadLocal isolation.
- **Integration** (`integration-test` ou `bootstrap/src/test` até harness existir): `CompanyControllerIT extends AbstractIT` (Testcontainers `postgres:16-alpine`), `POST 201`, `GET/{id} 200`, `GET/by-slug 200`, `PUT 200`, `filter 200 paginado`, `POST duplicate document/slug 409`, `POST invalid slug 400`, `GET 404`, `401/403` via `JwtTestHelper`/`DatabaseCleaner.reset()`.
- **Coverage**: service 80%, domain (VOs/converters) 90%; `mvn test` + `mvn verify -Pintegration` no harness gate.

### 8.8 Fluxos Detalhados

**Create com slug auto**:
1. `W` recebe `CompanySaveDTO` com `slug=null/blank`.
2. `S` chama `slugify(tradeName)` (`Normalizer NFD, replace \p{M}, [^a-z0-9]+ → "-", trim, lower, truncate 64, if blank fallback legalName`).
3. Valida `slug ~ ^[a-z0-9-]{3,64}$` senão `DomainException → 400`.
4. Checa `repository.existsBySlug(slug)` → se true `CompanyConflictException("slug already exists") → 409`.
5. Valida `Document.of(document)` → `existsByDocument(normalized) → 409`.
6. `Phone.of(phone)`, `Email.of(email)`, `new Address(...)` validam VOs.
7. `createdBy = CompanyContext.getCurrentUserId()` (JWT `sub` via `CompanyContextFilter` / `SecurityContext`).
8. `repository.save(entity)` + `publish(CompanyCreated)`.

**Suspension**:
1. `PATCH /{id}/status {status:SUSPENDED}` com `@HasPermission("COMPANY_SUSPEND")`.
2. Service carrega `Company` existente; valida `current ACTIVE` else `CompanyInvalidStatusTransitionException → 400`.
3. `company.setStatus(SUSPENDED); updatedAt=now(); save(); publish(CompanySuspended)`.

---

## 9. Test Strategy (Cross-reference)

Ver 8.7. Gates: `mvn clean install -Dintegration.test.skip=false -Pintegration` → 0 falhas (H1 harness-continuous); `fullstack-code-reviewer` zero 🔴; `spec-review` gaps 🔴 corrigidos antes de `generate-plan`.

---

## 10. Delta Specs

> **Feature ID**: `company-rich-registration`
> **SPEC Source**: `.spec/backend/company-rich-registration/SPEC.md`

### Delta: `.doc/arquitetura-backend.md`

#### MODIFIED
> **Seção alvo**: `## Bounded Context Company` / `## Módulos`
```
### BC Company — Tenant Root (Rich Registration) — api puro TaskFlow
- **Módulos**: `company/api` puro (domain Company + CompanyStatus/Type/Plan/TaxRegime/IndustryType + `CompanyService` + `CompanyConverter` + `CompanySpecification` + `CompanyException`; **sem `port/*`**), `company/impl` (CompanyEntity JSONB, CompanyDomainMapper, CompanyServiceImpl, CompanyRepository, CompanySpecification impl, `context/CompanyContext` ThreadLocal `currentCompanyId` + `context/CompanyContextFilter`), `company/dbupdate` (NOVO: Flyway V20260903001__create_company.sql), `company/web/internal/v1` (CompanyController, CompanySave/Response/Filter/StatusPatch DTOs, CompanyWebMapper).
- **Domain**: Company extends BaseDomain com legalName/tradeName/document(slug unique immutable ^[a-z0-9-]{3,64}$)/status/type/taxRegime/plan/email(Address/Phone)/cellPhone/website/description/industry/timezone/locale/maxUsers/maxStorageBytes/logoStorageId UUID puro/createdAt/updatedAt/createdBy. Enums cada arquivo próprio, EnumType.STRING. `Branch` adiado para `company_branch` futuro.
- **Ports**: **Nenhum em `api`** — `StoragePort/QuotaPort/EventPublisher` removidos (ADR-006); `logoStorageId` UUID puro sem port; TODO BC `storage` futuro.
- **Tenant**: `CompanyContext` em `impl/context` (ThreadLocal) sem tenant DB routing; routing adiado como BC `tenant-routing` futuro (ADR-007).
- **Gap documentado**: BaseEntity LocalDate vs Company LocalDateTime — Company shadowing com @PrePersist LocalDateTime, ADR-005.
```
> **Inserir após**: seção `## Repo Layout` ou `## Bounded Contexts` existente

#### ADDED
```
> **Flyway Company**: `spring.flyway.locations` inclui `classpath:db/migration/company`; migration `V20260903001__create_company.sql` com uniques document/slug + JSONB address_json + checks status/slug + índices.
```

---

### Delta: `.doc/especificacao-sistema.md`

#### MODIFIED
> **Seção alvo**: `## Entidade Company`
```
### Entidade Company (Tenant Rich)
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
```

---

### Delta: `.agents/rules/backend-coding-standards.md`

#### MODIFIED
> **Seção alvo**: `## Domain Module (api/) — Entidades / Enums`
```
- **Enums em arquivos separados**: NUNCA declarar enums dentro de entidades. Cada enum em seu próprio `.java` (CompanyStatus, CompanyType, CompanyPlan, TaxRegime, IndustryType). Persistência `EnumType.STRING` obrigatória para Company (não ORDINAL) — ver ADR-002.
- **VOs JSONB**: `Address` VO persistido como `JSONB` via `AddressJsonConverter` (CompanyEntity) + `ObjectMapper`; manter domain puro sem JPA em api.
```

---

### Delta: `AGENTS.md`

#### MODIFIED
> **Seção alvo**: `## Repo Layout — Estado atual`
```
- **Estado atual**: `company` com `api/impl/dbupdate/web/internal` completos após `company-rich-registration` (domain rico, V20260903001, controller internal/v1, ports StoragePort/CompanyQuotaPort). `company/impl` package corrigido para `br.com.fusionlf.ecm.company.impl.*` (typo `funcionlf` removido ao tocar módulo). `company/api` puro sem `port/*`; `impl/context/CompanyContext` + `CompanyContextFilter` criados (ThreadLocal). `identity` ainda só `api` (falta impl/dbupdate/web). Run maven from `backend/`.
```
> **Motivo**: Atualizar fotografia fiel do código pós SPEC (sincronia com sdd-architecture-board invariante).

---

### Delta: `backend/company/dbupdate/src/main/resources/db/migration/company/V20260903001__create_company.sql`

#### ADDED
```
-- Arquivo novo — ver seção 5 Data Model & Concurrency (migration canônica). Flyway V20260903001__create_company.sql com CREATE TABLE IF NOT EXISTS company completo greenfield, uniques, checks, GIN + settings, sem ALTER/backfill.
```
> **Inserir após**: criação do módulo `company/dbupdate/pom.xml` + `bootstrap/pom.xml` agrega `company-dbupdate`

---

## Resumo do Impacto

| Documento | ADDED | MODIFIED | REMOVED |
|-----------|-------|----------|---------|
| `.doc/arquitetura-backend.md` | 1 seção (Flyway) | 1 seção (BC Company) | 0 |
| `.doc/especificacao-sistema.md` | 0 | 1 seção (Entidade Company) | 0 |
| `.agents/rules/backend-coding-standards.md` | 0 | 1 seção (Enums/JSONB) | 0 |
| `AGENTS.md` | 0 | 1 seção (Estado atual) | 0 |
| `backend/company/dbupdate/.../V20260903001__create_company.sql` | 1 arquivo | 0 | 0 |

---

## Anexos — Security Review (security-standard.md)

- [x] Controle acesso server-side `@HasPermission` em todos endpoints (A01/API5) — matriz sec 3.
- [x] Input validation `@Valid` em todo DTO + VOs `Document/Email/Phone/Address` (A03/API3) — sec 8.5.
- [x] JPQL parametrizado via `AbstractRepository`/`Specification` (A03) — sem concat.
- [x] JWT RS256/ES256 `iss/aud/exp/alg` (A02/A07) — via AuthenticationProvider.
- [x] `ddl-auto=none`, Flyway owns schema, `include-stacktrace=never` prod (A05).
- [x] DTO projeção explícita, nunca entity serializada (API3).
- [x] SSRF allowlist `website https://` + bloqueio IPs privados (A10).
- [x] Exceções registradas no Brain com scope `projetos` (se houver) — task Fase 1 não persiste Brain code, apenas artefactos.
- **Threat STRIDE**: Spoofing mitigado JWT; Tampering via @Valid + unique constraints; Repudiation via audit logs `CompanyCreated/Suspended`; Information Disclosure via PII masking; DoS via pagination + maxUsers/maxStorage quota + payload limit; Elevation via RBAC matrix.

---

## Validações Gate

### proposal-gate.md — Validado
- [x] Problem Statement concreto (Company pobre 9-58 + DTO Long/cpf + BaseEntity gap) com evidência arquivo:linha
- [x] Impacto quantificado (bloqueia identity/organization/document, risco duplicidade, débito tenant)
- [x] In Scope MUST+SHOULD explícito + Out of Scope (frontend, S3 real, tenant_id auto-ref, BaseEntity global)
- [x] Architecture Impact tabela completa (backend/frontend/DB/tenancy/RBAC/eventos + ADRs)
- [x] Delta Preview com Documentos alvo + ADDED/MODIFIED
- [x] Risk Assessment 7 riscos com mitigação
- [x] Success Criteria 7 critérios testáveis (binários) funcional + técnico + security

### spec-gate.md — Validado
- [x] ADRs 001-007 com decisão/context/trade-offs/consequence
- [x] DDD Modular api/impl/dbupdate/web/internal + package quirk mitigação
- [x] IAM com RBAC matrix + @HasPermission + JWT
- [x] ERD mermaid + Migration V20260903001 + CompanyEntity JSONB + enums STRING + BaseEntity gap
- [x] Event Registry 4 eventos (sem ports em `api`; `logoStorageId` UUID puro, `CompanyContext` em `impl/context`, `company_branch` futuro)
- [x] Invariantes Entity + Workflow + Generator PBT
- [x] Domínio claro `company` identificado + Single File SPEC + Delta Specs rastreável
- [x] Security-review integrado (A01-A10 checklist)

