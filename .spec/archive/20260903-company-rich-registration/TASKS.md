# Execution Backlog — Company Rich Registration

## 1. Traceability Context
- **Source SPEC**: `.spec/backend/company-rich-registration/SPEC.md` (797 linhas, Approved, ADRs 001-007, FR-01..FR-13, C1-C4 mitigados)
- **Source PLAN**: `.spec/backend/company-rich-registration/PLAN.md` (17 tasks BE-01..BE-17, constraint mapping 10 linhas, event 4× N/A justificado)
- **Goal**: Explodir PLAN em tickets TDD-ready atomizados (<2h), BDD Success/Failure/Edge, layer→folder mapping exato, DoD per task + `jira-microtask-breaker` board granular `DB→Domain→Service→Web→IT`.

## 2. Sprint Summary
| Phase | Task ID | Type | Priority | Risk | Complexity | Status |
|-------|---------|------|----------|------|------------|--------|
| Phase 0 Saneamento | BE-01 | Infra | P0 | Medium | 2 | Todo |
| Phase 1 Foundation | BE-02 | Infra/DB | P0 | High | 3 | Todo |
| Phase 1 Foundation | BE-03 | Domain | P0 | Low | 1 | Todo |
| Phase 1 Foundation | BE-04 | Domain | P0 | Medium | 3 | Todo |
| Phase 1 Foundation | BE-05 | Domain/Infra | P0 | Medium | 2 | Todo |
| Phase 1 Foundation | BE-06 | Infra | P1 | Medium | 2 | Todo |
| Phase 2 Data | BE-07 | Data | P0 | High | 3 | Todo |
| Phase 2 Data | BE-08 | Data | P0 | Medium | 2 | Todo |
| Phase 2 Data | BE-09 | Data | P0 | High | 3 | Todo |
| Phase 3 App | BE-10 | App | P0 | High | 5 | Todo |
| Phase 3 App | BE-11 | Infra | P1 | Medium | 2 | Todo |
| Phase 4 Interface | BE-12 | API | P0 | Medium | 3 | Todo |
| Phase 4 Interface | BE-13 | API | P0 | Medium | 2 | Todo |
| Phase 4 Interface | BE-14 | API | P0 | High | 5 | Todo |
| Phase 5 Verify | BE-15 | Test (Integration) | P0 | High | 5 | Todo |
| Phase 5 Verify | BE-16 | Test (Unit) | P0 | Medium | 3 | Todo |
| Phase 5 Verify | BE-17 | Verification | P0 | Medium | 1 | Todo |

**Total**: 17 tasks — 10×P0 MUST (MVP), 4×P1 SHOULD, 3× infra/test. Riscos High: BE-02, BE-07, BE-09, BE-10, BE-14, BE-15.

## 3. Dependency Graph
```mermaid
graph TD
    BE-01 --> BE-02
    BE-01 --> BE-03
    BE-03 --> BE-04
    BE-04 --> BE-05
    BE-04 --> BE-06
    BE-04 --> BE-12
    BE-02 --> BE-07
    BE-03 --> BE-07
    BE-06 --> BE-07
    BE-06 --> BE-08
    BE-07 --> BE-08
    BE-07 --> BE-09
    BE-05 --> BE-10
    BE-08 --> BE-10
    BE-09 --> BE-10
    BE-05 --> BE-11
    BE-12 --> BE-13
    BE-10 --> BE-14
    BE-13 --> BE-14
    BE-02 --> BE-15
    BE-14 --> BE-15
    BE-10 --> BE-16
    BE-15 --> BE-17
    BE-16 --> BE-17
```

*Grafo acíclico, zero órfãos, zero ciclos. `BE-03` paralelo a `BE-02` após `BE-01`; `BE-11` paralelizável após `BE-05`; `BE-12` paralelizável após `BE-04`.*

---

## 4. Task Backlog

### Task BE-01: Package rename `funcionlf` → `fusionlf` (commit isolado)
*Mapped directly from PLAN.md — Phase 0 Saneamento*

- **Constraint Ref**: SPEC §10 Delta AGENTS.md quirk + `backend-coding-standards.md` packages
- **Depends on (PLAN)**: None
- **Dependency Type**: Hard
- **Layer**: Infra (Saneamento)
- **Task Type**: Infra
- **Priority**: P0
- **Risk Level**: Medium (refactor package toca 4 arquivos impl + imports)
- **Parallelizable**: No (gate para diff limpo)
- **Artifact**: `backend/company/impl/src/main/java/br/com/fusionlf/ecm/company/impl/**` (entity, mapper, repository, service) + `backend/company/impl/pom.xml`
- **Framework Detail**: `bash mv br/com/funcionlf/atlas/ecm/impl → br/com/fusionlf/ecm/company/impl` + `sed -i 's/br\.com\.funcionlf\.atlas\.ecm\.impl/br.com.fusionlf.ecm.company.impl/g'`

#### 📝 Context & Domain Impact
- **Description**: Corrige typo legado `funcionlf` → `fusionlf` em `company/impl` antes de qualquer feature code, em commit isolado `chore: rename company impl package funcionlf→fusionlf`. Evita diff poluído e quebra de `bootstrap` agregação.
- **Domain Impact**: Sem impacto domínio; apenas alinhamento `AGENTS.md` package `br.com.fusionlf.ecm.{modulo}.impl.*`.

#### 🛡️ Technical Enforcement
- **Rule**: Todo novo arquivo em `company/impl` DEVE usar `br.com.fusionlf.ecm.company.impl.*`; imports `br.com.funcionlf.*` proibidos após este commit.
- **Failure Mode**: `mvn compile` falha com `package does not exist`; `bootstrap` não resolve `CompanyServiceImpl` bean (NoSuchBean).

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Commit isolado com rename
  - **Given** `company/impl` ainda com `funcionlf` nos 4 arquivos
  - **When** `mv` + `sed` + `mvn clean install -pl company/impl -am -DskipTests`
  - **Then** build 0 erros, `import br.com.fusionlf.ecm.company.impl.*` em todos 4 arquivos, `git diff --stat` mostra apenas rename+imports
- **Scenario 2 (Failure Mode — import quebrado)**: Import esquecido
  - **Given** um arquivo ainda com `import br.com.funcionlf...`
  - **When** `mvn compile`
  - **Then** `Compilation failure: package does not exist` → CI falha
- **Scenario 3 (Edge — bootstrap agregação)**: Bootstrap ainda agrega `company/impl` corretamente
  - **Given** rename feito
  - **When** `mvn spring-boot:run -pl bootstrap` (smoke)
  - **Then** context sobe sem `BeanCreationException` para `CompanyServiceImpl`

#### 🛠️ Implementation Steps (TDD - Test First)
- [ ] `bash`: `ls backend/company/impl/src/main/java/br/com/funcionlf` confirma typo; `find ... -name "*.java" | xargs grep -l funcionlf` lista 4 arquivos
- [ ] `backend/company/impl/src/main/java/br/com/fusionlf/ecm/company/impl/**/*`: Criar estrutura nova `mkdir -p`, `mv` arquivos, `sed` imports
- [ ] `backend/company/impl/pom.xml`: Verificar `groupId` já `br.com.fusionlf.atlas.ecm` ok; atualizar se houver `funcionlf` residual
- [ ] `mvn clean install -pl company/impl -am -DskipTests`: validar 0 erros (Implementation AFTER move)

#### 🏁 Definition of Done (DoD)
- [ ] Zero arquivos com `funcionlf` em `company/impl` (`grep -r funcionlf backend/company` vazio)
- [ ] `mvn clean install -pl company/impl -am -DskipTests` 0 falhas
- [ ] Commit isolado `chore(company): rename package funcionlf→fusionlf` sem lógica feature
- [ ] No TODOs pending

---

### Task BE-02: Scaffold `company/dbupdate` + migration `V20260903001__create_company.sql` CREATE greenfield
*Mapped directly from PLAN.md — Phase 1 Foundation DB*

- **Constraint Ref**: ADR-001/004 Greenfield CREATE + SPEC §5 Migration canônica (CREATE TABLE `company` completo greenfield, `V{YYYYMMDD}{NNN}__create_company.sql`) + `db-migration-flyway.md`
- **Depends on (PLAN)**: BE-01
- **Dependency Type**: Hard
- **Layer**: Infra (DB)
- **Task Type**: Infra
- **Priority**: P0
- **Risk Level**: High (Flyway falha com DEFAULT colidente se malfeito)
- **Parallelizable**: No (bloco para BE-07)
- **Artifact**: `backend/company/dbupdate/pom.xml`, `src/main/resources/db/migration/company/V20260903001__create_company.sql`, `backend/company/pom.xml` (+module `dbupdate`), `backend/bootstrap/pom.xml` (depend `company-dbupdate`), `bootstrap/src/main/resources/application.properties` (`spring.flyway.locations`)
- **Framework Detail**: Maven `jar` packaging resources; Flyway `V20260903001__create_company.sql` idempotente `IF NOT EXISTS`; `baseline-on-migrate` doc

#### 📝 Context & Domain Impact
- **Description**: Cria módulo `company/dbupdate` inexistente e migration CREATE greenfield `company` completa (tabela nova, sem ALTER). Cria `company` com ~26 colunas: id UUID PK, legal_name, trade_name, document VARCHAR(14) UNIQUE, slug VARCHAR(64) UNIQUE + CHECK `^[a-z0-9-]{3,64}$`, status VARCHAR(32) STRING CHECK, type, tax_regime, plan, email, phone/cellPhone, address_json JSONB + GIN, website CHECK `^https://.*`, description, industry, timezone, locale, max_users, max_documents, max_storage_bytes/storage_quota_bytes, logo_storage_id UUID, settings JSONB + GIN, state/municipal_registration, created_at/updated_at TIMESTAMPTZ DEFAULT NOW(), created_by UUID + uniques `document/slug` + checks `status/slug/website` + índices `status/type/created_at/document/slug + GIN address_json/settings`. Sem backfill 2-step (tabela nova). `IF NOT EXISTS` idempotente.
- **Domain Impact**: Desbloqueia `CompanyEntity` `LocalDateTime` shadowing; sem isso `BaseEntity` gap bloqueia `DuplicateMapping`; tenant provisioning depende de `document/slug` uniques.

#### 🛡️ Technical Enforcement
- **Rule**: Migration DEVE ser `CREATE TABLE IF NOT EXISTS company (...)` completo greenfield; nome `V20260903001__create_company.sql` (`V{YYYYMMDD}{NNN}__create_*`, `db-migration-flyway.md` + `asserts/spec-gate.md`); `IF NOT EXISTS` em tabela e índices; uniques `document/slug`, checks `status IN ('ACTIVE','SUSPENDED')`, `slug ~ '^[a-z0-9-]{3,64}$'`, `website ~ '^https://.*'`; GIN `address_json` + `settings`; sem `ALTER`/`UPDATE backfill` (tabela nova).
- **Failure Mode**: Nome `__enrich_company.sql` (sem `create_`) → `spec-gate.md`/`db-migration-flyway.md` falha gate; `ALTER TABLE company` sem tabela base → `FlywayException: relation "company" does not exist` no startup `bootstrap`; sem `IF NOT EXISTS` → re-run falha.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: DB vazio aplica migration CREATE limpa (greenfield)
  - **Given** DB wipe `docker compose down -v && up -d` + `bootstrap` com `spring.flyway.locations=classpath:db/migration/company,...`
  - **When** `mvn spring-boot:run -pl bootstrap` ou `mvn flyway:validate -pl bootstrap`
  - **Then** `flyway_schema_history` contém `V20260903001` com `success=true`, `company` criada com `legal_name/trade_name/document/slug/status/type/plan/email/phone/address_json NOT NULL`, `slug/document UNIQUE`, `chk_company_status/slug/website`, índices `idx_company_status/type/created_at/document/slug + GIN address_json/settings`
- **Scenario 2 (Failure Mode — nome/ALTER errado detectado)**: Migration com nome `enrich` ou `ALTER` sem tabela base
  - **Given** arquivo `V20260903001__enrich_company.sql` com `ALTER TABLE company ADD COLUMN` em DB vazio
  - **When** `mvn flyway:validate` / `spring-boot:run`
  - **Then** gate `V{YYYYMMDD}{NNN}__create_*` falha ou Flyway `relation "company" does not exist` → corrige para `V20260903001__create_company.sql` com `CREATE TABLE IF NOT EXISTS`
- **Scenario 3 (Edge — idempotência)**: Re-run migration greenfield
  - **Given** `V20260903001` já aplicada
  - **When** `mvn flyway:migrate` segunda vez
  - **Then** `CREATE TABLE IF NOT EXISTS` + `CREATE INDEX IF NOT EXISTS` → sem erro, `flyway:validate` 0 falhas

#### 🛠️ Implementation Steps (TDD - Test First)
- [ ] `backend/company/dbupdate/pom.xml`: Criar pom `atlas-ecm-company-dbupdate` packaging `jar` com `resources` filtering (TDD: pom existe antes de migration)
- [ ] `backend/company/dbupdate/src/main/resources/db/migration/company/V20260903001__create_company.sql`: Escrever SQL canônico SPEC §5 (CREATE TABLE IF NOT EXISTS company completo greenfield, sem ALTER/backfill) — testar via `psql` dry-run ou `Testcontainers` Flyway validate
- [ ] `backend/company/pom.xml`: Adicionar `<module>dbupdate</module>` em `<modules>`
- [ ] `backend/bootstrap/pom.xml`: Adicionar `<dependency>atlas-ecm-company-dbupdate</dependency>`
- [ ] `bootstrap/src/main/resources/application.properties`: Atualizar `spring.flyway.locations=classpath:db/migration/company,classpath:db/migration/identity,classpath:db/migration/commons`

#### 🏁 Definition of Done (DoD)
- [ ] `backend/company/dbupdate/pom.xml` + `V20260903001__create_company.sql` existem em `classpath:db/migration/company` (nome `__create_company.sql`, não `__enrich`) 
- [ ] `mvn flyway:validate -pl bootstrap -am` 0 erros (via `bootstrap` agregação)
- [ ] `psql \d company` mostra `document/slug` `UNIQUE NOT NULL`, `status CHECK IN ('ACTIVE','SUSPENDED')`, `slug CHECK ~ '^[a-z0-9-]{3,64}$'`, `website CHECK ^https://`, `address_json JSONB NOT NULL + GIN`, `settings JSONB + GIN`, `logo_storage_id UUID`, `storage_quota_bytes BIGINT`, `max_documents INT`
- [ ] `mvn clean install -pl company/dbupdate -am -DskipTests` verde

---

### Task BE-03: Criar enums `CompanyStatus/Type/Plan/TaxRegime/IndustryType` (STRING, arquivos separados)
*Mapped directly from PLAN.md — Phase 1 Foundation Domain*

- **Constraint Ref**: ADR-002 + `backend-coding-standards.md` enums separados + `EnumType.STRING`
- **Depends on (PLAN)**: BE-01
- **Dependency Type**: Hard (para BE-04/BE-07)
- **Layer**: Domain (api)
- **Task Type**: Domain
- **Priority**: P0
- **Risk Level**: Low
- **Parallelizable**: Yes (paralelo a BE-02)
- **Artifact**: `backend/company/api/src/main/java/br/com/fusionlf/ecm/company/api/domain/CompanyStatus.java`, `CompanyType.java`, `CompanyPlan.java`, `TaxRegime.java`, `IndustryType.java`
- **Framework Detail**: `public enum X { ... }` 1 arquivo por enum, sem Lombok, `EnumType.STRING` usado na entity (não aqui)

#### 📝 Context & Domain Impact
- **Description**: 5 enums em arquivos próprios: `CompanyStatus {ACTIVE,SUSPENDED}`, `CompanyType {CORPORATE,INDIVIDUAL,GOVERNMENT,NONPROFIT}`, `CompanyPlan {FREE,BASIC,PRO,ENTERPRISE}`, `TaxRegime {SIMPLES,LUCRO_PRESUMIDO,REAL,MEI,EXEMPT}`, `IndustryType {TECHNOLOGY,HEALTHCARE,EDUCATION,FINANCE,RETAIL,MANUFACTURING,SERVICES,OTHER}`.
- **Domain Impact**: Domain `Company` referencia estes tipos; `CompanyEntity` persistirá `STRING`; migration `CHECK` depende destes valores.

#### 🛡️ Technical Enforcement
- **Rule**: NUNCA declarar enum dentro de `Company.java`; cada enum 1 arquivo; `ORDINAL` proibido.
- **Failure Mode**: Reordenar enum com `ORDINAL` → dados legados apontam valor errado; `spec-review` flag 🔴.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Enums compilam e são referenciáveis
  - **Given** `Company.java` importa `CompanyStatus`
  - **When** `Company c = new Company(); c.setStatus(CompanyStatus.ACTIVE);`
  - **Then** `c.getStatus()==ACTIVE` sem erro
- **Scenario 2 (Failure Mode — ORDINAL não usado)**: Entity usa STRING
  - **Given** `CompanyEntity` com `@Enumerated(EnumType.STRING)`
  - **When** `grep -r EnumType.ORDINAL backend/company`
  - **Then** 0 ocorrências em `company`
- **Scenario 3 (Edge — arquivo separado)**: `wc -l` cada enum
  - **Given** 5 arquivos
  - **When** `grep -l "enum Company" backend/company/api/**/*.java | wc -l`
  - **Then** `==5`, cada arquivo contém apenas `public enum X`

#### 🛠️ Implementation Steps (TDD - Test First)
- [ ] `backend/company/api/src/test/java/br/com/fusionlf/ecm/company/api/domain/CompanyEnumsTest.java`: Unit testa `CompanyStatus.valueOf`, `CompanyPlan.values().length==4` etc. (criar teste ANTES dos enums)
- [ ] `backend/company/api/src/main/java/.../domain/CompanyStatus.java`: Implementar `public enum CompanyStatus { ACTIVE, SUSPENDED }` (repetir para 5 enums)

#### 🏁 Definition of Done (DoD)
- [ ] 5 arquivos `Company*.java` existem em `api/domain`, cada `public enum`
- [ ] `CompanyEnumsTest` passando, `mvn test -pl company/api -am` verde
- [ ] `grep ORDINAL` zero em `company`

---

### Task BE-04: Enriquecer `Company` domain rico (api)
*Mapped directly from PLAN.md — Phase 1 Foundation Domain*

- **Constraint Ref**: SPEC §8.4 Domain + §7.1 invariants + FR-01..FR-13
- **Depends on (PLAN)**: BE-03
- **Dependency Type**: Hard
- **Layer**: Domain (api)
- **Task Type**: Domain
- **Priority**: P0
- **Risk Level**: Medium (VO integration + invariants)
- **Parallelizable**: No
- **Artifact**: `backend/company/api/src/main/java/br/com/fusionlf/ecm/company/api/domain/Company.java` (rewrite), `CompanyFilter.java` (ou `CompanyFilterParam`)
- **Framework Detail**: `extends BaseDomain` (`id:UUID, createdAt:LocalDateTime`), manual getters/setters, `@Serial`, sem Lombok

#### 📝 Context & Domain Impact
- **Description**: Rewrite `Company` de `name/cpf/document/phone` pobre para rico: `legalName(2..255), tradeName(2..255), document:Document VO unique, slug ^[a-z0-9-]{3,64} immutable, status, type, taxRegime, plan, email:Email VO, address:Address VO JSONB, phone:Phone VO, cellPhone, website https://, description 512, industry, timezone, locale, maxUsers, maxStorageBytes, logoStorageId, createdAt/updatedAt/createdBy`. + `CompanyFilter` para `tradeName/legalName/document/slug/status/type/plan/email`.
- **Domain Impact**: Upstream de `identity/organization/document`; service e mapper dependem destes campos.

#### 🛡️ Technical Enforcement
- **Rule**: Domain puro `api` sem JPA (`@Entity` proibido); VOs `Document/Email/Phone/Address` via `of()` com `DomainException`; `legalName/tradeName` `NotBlank` mas validação faz no VO/service, não só anotação.
- **Failure Mode**: `api` importa `jakarta.persistence.*` → `backend-coding-standards.md` violação, `fullstack-code-reviewer` 🔴.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Happy domain construction
  - **Given** `Document.of("12.345.678/0001-95")` válido + `Email.of("a@b.com")` + `Address.of(...)` + `Phone.of("+5511999999999")`
  - **When** `Company c = new Company(); c.setLegalName("Razão"); c.setTradeName("Fantasia"); c.setDocument(doc); c.setSlug("fantasia"); ...`
  - **Then** `c.getLegalName()=="Razão"` e getters retornam VOs corretos
- **Scenario 2 (Failure Mode — VO inválido)**: Document inválido
  - **Given** `document="00000000000"` (CPF inválido)
  - **When** `Document.of("00000000000")`
  - **Then** `DomainException("CPF inválido")`
- **Scenario 3 (Edge — SHOULD nullables)**: Campos nullable
  - **Given** `Company c` com apenas MUST (`legalName/tradeName/document/slug/status/type/plan/email/address/phone`)
  - **When** `c.setWebsite(null); c.setMaxUsers(null);`
  - **Then** `c.getWebsite()==null` sem NPE, `toEntity` mapeia `null` ok

#### 🛠️ Implementation Steps (TDD - Test First)
- [ ] `backend/company/api/src/test/java/.../CompanyDomainTest.java`: Unit testa invariants `legalName blank → DomainException`, `Document round-trip`, `Phone VO` (TDD FIRST)
- [ ] `backend/company/api/src/main/java/.../domain/Company.java`: Implementar domain rico com manual getters/setters + `CompanyFilter.java` (`tradeName/legalName/document/slug/status/type/plan/email` + `Pageable`)

#### 🏁 Definition of Done (DoD)
- [ ] `Company.java` contém 18 campos SPEC §8.4 + `extends BaseDomain`
- [ ] `CompanyDomainTest` passando, coverage domain ≥90%
- [ ] Zero `jakarta.persistence` imports em `api` (`grep` vazio)

---

### Task BE-05: Criar `Company` domain api puro + `CompanyContext` em `impl/context` + `CompanyContextFilter` (sem ports em api)
*Mapped directly from PLAN.md — Phase 1 Foundation Ports → Rejeição hexagonal (ADR-006)*

- **Constraint Ref**: ADR-006 Rejeição hexagonal — api puro TaskFlow + `backend-coding-standards.md` Stack Boundaries (api puro)
- **Depends on (PLAN)**: BE-04
- **Dependency Type**: Hard (para BE-07/BE-10)
- **Layer**: Domain (api) + Infra (impl/context)
- **Task Type**: Infra
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: Yes (paralelo a BE-06)
- **Artifact**: `api/service/CompanyService.java`, `api/converter/CompanyConverter.java`, `api/specification/CompanySpecification.java`, `api/exception/*` (sem `port/*`), `impl/context/CompanyContext.java` (ThreadLocal `currentCompanyId`), `impl/context/CompanyContextFilter.java` (`OncePerRequestFilter`)
- **Framework Detail**: `api` puro sem `port/`; `impl/context` ThreadLocal + Filter; `@Configuration` apenas em `impl`

#### 📝 Context & Domain Impact
- **Description**: Define `api` puro TaskFlow: `CompanyService` interface, `CompanyConverter` manual `toEntity/toDomain`, `CompanySpecification` interface `createFilter(CompanyFilter)`, exceptions `CompanyNotFound/Conflict/AccessDenied/InvalidStatus`. Em `impl/context`, `CompanyContext` expõe `getCurrentCompanyId():UUID`, `setCurrentCompanyId(UUID)`, `clear()`, `isPlatformAdmin():boolean` via `SecurityContext`; `CompanyContextFilter` resolve `currentCompanyId` de JWT `companyId` claim ou header `X-Company-Id` validado. Sem `StoragePort/QuotaPort/EventPublisher/TenantContext/TenantResolver` em `api`; sem tenant DB routing (adiado BC `tenant-routing` futuro); `Company` root, `Branch` adiado.
- **Domain Impact**: `CompanyServiceImpl` e `CompanySpecification` dependerão de `CompanyContext` em `impl` (não `api`), mantendo `api` desacoplado.

#### 🛡️ Technical Enforcement
- **Rule**: `grep -r "port/" backend/company/api` vazio; `api` NUNCA importa `io.minio.*|redis.*|solr.*|amqp.*`; `CompanyContext` vive em `impl/context`, não em `api`; `CompanyContextFilter` registrado em `bootstrap` ou `commons/impl` com `Order(HIGHEST_PRECEDENCE)`.
- **Failure Mode**: `api` com `port/` → violação TaskFlow puro; `CompanyContext` em `api` → acoplamento tenant routing; `TenantContext` residual em `api` → drift hexagonal.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: CompanyContext ThreadLocal
  - **Given** `CompanyContext.setCurrentCompanyId(UUID.randomUUID())`
  - **When** `CompanyContext.getCurrentCompanyId()` em mesmo thread
  - **Then** retorna UUID setado; `clear()` após request via Filter
- **Scenario 2 (Failure Mode — api independence)**: `grep` port em api
  - **Given** `backend/company/api/src/main/java`
  - **When** `grep -r "port\|StoragePort\|QuotaPort\|TenantContext" backend/company/api`
  - **Then** 0 matches
- **Scenario 3 (Edge — Filter resolve JWT/header)**: Filter popula contexto
  - **Given** request com `Authorization: Bearer <jwt companyId=A>` ou `X-Company-Id: A` validado
  - **When** `CompanyContextFilter.doFilterInternal` executa
  - **Then** `CompanyContext.getCurrentCompanyId()==A` durante service call; `clear()` após chain

#### 🛠️ Implementation Steps (TDD - Test First)
- [ ] `api/service/CompanyService.java` + `api/converter/CompanyConverter.java` + `api/specification/CompanySpecification.java` + `api/exception/*.java`: Implementar api puro sem `port/` (TDD FIRST — testar interface existence)
- [ ] `impl/context/CompanyContext.java`: `ThreadLocal<UUID> currentCompanyId + ThreadLocal<Boolean> isPlatformAdmin` com `get/set/clear` + `isPlatformAdmin()`
- [ ] `impl/context/CompanyContextFilter.java`: `extends OncePerRequestFilter` com `SecurityContextHolder` + JWT `companyId` claim

#### 🏁 Definition of Done (DoD)
- [ ] `CompanyService` + `CompanyConverter` + `CompanySpecification` em `api` sem `port/`; `CompanyContext` + `CompanyContextFilter` em `impl/context` com ThreadLocal
- [ ] `grep port/` vazio em `api`
- [ ] `mvn test -pl company/api -am` verde (api purity test)
- [ ] `CompanyContext` `set/get/clear` unit test passando

---

### Task BE-06: Persistir `logoStorageId` UUID puro + `AddressJsonConverter` + `SlugUtils`/`HtmlEscape` (sem StoragePort)
*Mapped directly from PLAN.md — Phase 1 Infra Converter + ADR-006 logo sem port*

- **Constraint Ref**: ADR-003 (JSONB) + ADR-004 (slugify) + ADR-006 (logoStorageId UUID puro, sem StoragePort) + A03 XSS htmlEscape
- **Depends on (PLAN)**: BE-04
- **Dependency Type**: Soft (pode paralelo a BE-05)
- **Layer**: Infra (impl)
- **Task Type**: Infra
- **Priority**: P1
- **Risk Level**: Medium
- **Parallelizable**: Yes
- **Artifact**: `impl/converter/AddressJsonConverter.java`, `impl/util/SlugUtils.java`, `impl/entity/CompanyEntity.logoStorageId UUID` (coluna `logo_storage_id UUID`, sem `StoragePort` check), TODO BC `storage` futuro
- **Framework Detail**: `AttributeConverter<Address,String>` via `ObjectMapper`; `SlugUtils.slugify(String)` Normalizer NFD + `HtmlUtils.htmlEscape`; `logoStorageId` UUID nullable

#### 📝 Context & Domain Impact
- **Description**: Converter JSONB `Address ↔ JSON` com `htmlEscape` antes de serializar; `SlugUtils` slugify `tradeName→slug`; `logoStorageId` persistido como `UUID` puro nullable em `company.logo_storage_id`, sem validação `StoragePort.exists()`; TODO BC `storage` futuro validará. `CompanyContext` (BE-05) expõe `currentCompanyId` para isolamento, não `TenantContext`.
- **Domain Impact**: `CompanyEntity` usa converter + `logoStorageId UUID`; `CompanyDomainMapper` usa `SlugUtils` fallback; `CompanyServiceImpl` não chama `StoragePort`.

#### 🛡️ Technical Enforcement
- **Rule**: Converter DEVE fazer `HtmlUtils.htmlEscape` em cada campo `Address` antes de `writeValueAsString` (mitiga stored XSS via JSONB); `logoStorageId` DEVE ser `UUID` (não `String storageId` via port); `grep StoragePort` vazio em `api/impl`.
- **Failure Mode**: XSS `address.street="<script>"` sem escape persiste `<script>` no JSONB → `security-standard.md` A03/XSS falha review; `StoragePort` residual → violação api puro.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Round-trip Address + logo UUID
  - **Given** `Address a = Address.of("Rua A","123","","Bairro","SP","SP","01234000")` + `logoStorageId=UUID.randomUUID()`
  - **When** `String json = converter.convertToDatabaseColumn(a); Address b = converter.convertToEntityAttribute(json);` + `entity.setLogoStorageId(uuid)` → `repository.save` → `SELECT logo_storage_id`
  - **Then** `b.street()==a.street()` && `json` contém `"street":"Rua A"` escapado && `logo_storage_id==uuid`
- **Scenario 2 (Failure Mode — XSS escape)**: `<script>` mitigado
  - **Given** `Address a` com `street="<script>alert(1)</script>"`
  - **When** `converter.convertToDatabaseColumn(a)`
  - **Then** `json` contém `"&lt;script&gt;"` não `"<script>"`
- **Scenario 3 (Edge — slugify)**: Acentos + truncate + logo nullable
  - **Given** `tradeName="Fusão São Paulo Ltda! 123"` + `tradeName 100 chars` + `logoStorageId=null`
  - **When** `SlugUtils.slugify(tradeName)` + persist `company` sem logo
  - **Then** `"fusao-sao-paulo-ltda-123"` (lower, sem acento, `[^a-z0-9]+→"-"`, trim) && `truncate 64 → length<=64` && `logo_storage_id IS NULL` OK

#### 🛠️ Implementation Steps (TDD - Test First)
- [ ] `impl/src/test/java/.../AddressJsonConverterTest.java` + `SlugUtilsTest.java`: Testa round-trip + XSS + slugify + logo UUID nullable (TDD FIRST)
- [ ] `impl/converter/AddressJsonConverter.java`: `implements AttributeConverter<Address,String>` com `ObjectMapper` static + `HtmlUtils.htmlEscape` per field
- [ ] `impl/util/SlugUtils.java`: `public static String slugify(String input)` com `Normalizer`, regex, truncate, `if(blank) throw DomainException`
- [ ] `impl/entity/CompanyEntity.java`: `logoStorageId UUID @Column(name="logo_storage_id")` sem `StoragePort` validation

#### 🏁 Definition of Done (DoD)
- [ ] `AddressJsonConverterTest` 3 cenários passando (round-trip, XSS, null) + logoStorageId UUID persist test
- [ ] `SlugUtilsTest` 3 cenários (normal, acento, truncate 64)
- [ ] `grep StoragePort` vazio em `api/impl` (logo sem port)
- [ ] `company.logo_storage_id` `UUID` nullable validado via `psql \d`

---

### Task BE-07: Implementar `CompanyEntity` com `AttributeOverrides` + `LocalDateTime` shadowing
*Mapped directly from PLAN.md — Phase 2 Data*

- **Constraint Ref**: ADR-005 DuplicateMapping + ADR-002 STRING + SPEC §5 ERD canônica
- **Depends on (PLAN)**: BE-02, BE-03, BE-06
- **Dependency Type**: Hard
- **Layer**: Data (impl)
- **Task Type**: Domain (Data)
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `backend/company/impl/src/main/java/br/com/fusionlf/ecm/company/impl/entity/CompanyEntity.java` (rewrite completo)
- **Framework Detail**: `@Entity @Table(name="company") @AttributeOverrides({...}) extends BaseEntity`, `@Enumerated(STRING)`, `@Convert`, `LocalDateTime createdAt/updatedAt + UUID createdBy`

#### 📝 Context & Domain Impact
- **Description**: Rewrite `CompanyEntity` de 4 campos para rico com 18 colunas + `AttributeOverrides` ghost `create_at_legacy/update_at_legacy` `insertable=false,updatable=false` + próprios `createdAt/updatedAt TIMESTAMPTZ` + `createdBy UUID` + `@PrePersist/@PreUpdate LocalDateTime.now()` + `slug/document updatable=false`.
- **Domain Impact**: Persistence source truth para todos services; sem isso `mvn compile` quebra `DuplicateMappingException`.

#### 🛡️ Technical Enforcement
- **Rule**: `CompanyEntity` DEVE ter `@AttributeOverrides` para desarmar `BaseEntity LocalDate createAt/updateAt` collision; `prePersist()` legacy NO-OP, `prePersistCompany()` popula `LocalDateTime`; `slug` + `document` `nullable=false, unique=true, updatable=false`.
- **Failure Mode**: Sem `AttributeOverrides` → `org.hibernate.MappingException: DuplicateMappingException: duplicate column create_at` no `EntityManagerFactory` bootstrap; review 🔴.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Entity persist round-trip
  - **Given** `CompanyEntity e = new CompanyEntity(); e.setLegalName("L"); e.setSlug("l-1"); ... e.setAddress(a); e.setCreatedAt(null);`
  - **When** `repository.save(e)` via `Testcontainers PG16`
  - **Then** `e.getCreatedAt()!=null` (populado `@PrePersist`) && `e.getId()!=null` UUID
- **Scenario 2 (Failure Mode — DuplicateMapping)**: Hibernate bootstrap
  - **Given** `CompanyEntity` com `@AttributeOverrides`
  - **When** `mvn test -pl company/impl` inicializa `EntityManagerFactory` (ou `SchemaValidator`)
  - **Then** zero `DuplicateMappingException` nos logs
- **Scenario 3 (Edge — slug immutability)**: Update ignora slug
  - **Given** `e.setSlug("orig")` persiste, depois `e.setSlug("new")` + `repository.save(e)` (se service não bloquear, entity `updatable=false` ignora)
  - **When** `SELECT slug FROM company WHERE id=?`
  - **Then** `slug=="orig"` não `"new"`

#### 🛠️ Implementation Steps (TDD - Test First)
- [ ] `impl/src/test/java/.../CompanyEntityMappingTest.java`: Teste JPA `@DataJpaTest` + Testcontainers valida `AttributeOverrides` + `PrePersist` timestamps (TDD FIRST — teste criado antes de entity rewrite)
- [ ] `impl/entity/CompanyEntity.java`: Implementar conforme SPEC §5 canônica (copiar exatamente `legalName/tradeName/document/slug/status/type/taxRegime/plan/email/phone/cellPhone/address_json/website/description/industry/timezone/locale/maxUsers/maxStorageBytes/logoStorageId/created_at/updated_at/createdBy` + `@AttributeOverrides`)

#### 🏁 Definition of Done (DoD)
- [ ] `CompanyEntity.java` contém `@AttributeOverrides` + 18 campos + `LocalDateTime` + `createdBy`
- [ ] `CompanyEntityMappingTest` passando (PG16 Testcontainers)
- [ ] `mvn compile -pl company/impl -am` 0 `DuplicateMapping`

---

### Task BE-08: Implementar `CompanyDomainMapper` com null-guards + VO normalization
*Mapped directly from PLAN.md — Phase 2 Data*

- **Constraint Ref**: SPEC §8.6 Mapper + §7.1 invariants + A03 htmlEscape
- **Depends on (PLAN)**: BE-06, BE-07
- **Dependency Type**: Hard
- **Layer**: Data (impl)
- **Task Type**: Domain
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: No (precisa Entity+Converter)
- **Artifact**: `backend/company/impl/src/main/java/br/com/fusionlf/ecm/company/impl/mapper/CompanyDomainMapper.java` (refatorado)
- **Framework Detail**: Construtor privado + `getInstance()`/`of()`, manual `toEntity/domain`, `AddressJsonConverter` reuse, nunca MapStruct

#### 📝 Context & Domain Impact
- **Description**: Refatorar mapper de 5 campos para 18: `toEntity(Company)→CompanyEntity` (normaliza `Document.value`, `Email.lower`, `Phone.normalized`, `AddressJsonConverter` + `HtmlUtils.htmlEscape`) + `toDomain` inverso + `toListDomain/toIterableDomain` + `toPublic/toAdmin` preparação (full mapper fica no WebMapper, aqui apenas domain↔entity).
- **Domain Impact**: `CompanyServiceImpl` depende 100% deste mapper; `document/slug` imutáveis validados no service, mapper não sobrescreve em update se `existingSlug` passado.

#### 🛡️ Technical Enforcement
- **Rule**: `toEntity(null)→null` guard obrigatório; `company.getDocument().value()` não `toString()`; `address` via converter JSON + escape; `createdAt/updatedAt/createdBy` mapeados corretamente.
- **Failure Mode**: `company.getDocument()` null em update → NPE se sem guard; `Address` JSON não escapado → stored XSS.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: `toEntity` happy
  - **Given** `Company c` rico com `legalName="L" tradeName="T" document=Document.of(cnpj) slug="t" ... phone=Phone.of("+5511...") address=Address.of(...)`
  - **When** `CompanyEntity e = mapper.toEntity(c)`
  - **Then** `e.getLegalName()=="L"` && `e.getDocument()==c.getDocument().value()` (normalized upper) && `e.getAddress()!=null`
- **Scenario 2 (Failure Mode — NPE guard)**: Null handling
  - **Given** `company=null`
  - **When** `mapper.toEntity(null)`
  - **Then** `null` não `NPE`; `mapper.toDomain(null)→null`; `mapper.toListDomain(null)→emptyList`
- **Scenario 3 (Edge — document/slug immutable no update)**: Service passa `existingEntity` para comparar
  - **Given** `Company existing` com `document="DOC1" slug="s1"` e `Company newData` com `document="DOC2" slug="s2"`
  - **When** `CompanyDomainMapper.toEntityForUpdate(newData, existingEntity)` ou service `if(!oldDoc.equals(newDoc)) throw 400` antes de mapper
  - **Then** service `400` `"document immutable"`; mapper não persiste `DOC2`

#### 🛠️ Implementation Steps (TDD - Test First)
- [ ] `impl/src/test/java/.../CompanyDomainMapperTest.java`: Unit testa `toEntity` rico, `null→null`, `Address round-trip`, `VO normalization` (TDD FIRST)
- [ ] `impl/mapper/CompanyDomainMapper.java`: Implementar `getInstance()/of()` + `toEntity/toDomain/toListDomain/toIterableDomain` com null-guards + `HtmlUtils.htmlEscape` + `Document.of` etc.

#### 🏁 Definition of Done (DoD)
- [ ] `CompanyDomainMapperTest` 3+ cenários passando, coverage mapper ≥90%
- [ ] `toEntity(null)==null` + `toDomain(null)==null` validado
- [ ] `Address` JSONB escapado verificado (`&lt;` não `<`)

---

### Task BE-09: Criar `CompanyRepository` + `CompanySpecification` com `CompanyContext` predicate (IDOR)
*Mapped directly from PLAN.md — Phase 2 Data*

- **Constraint Ref**: C1 IDOR + ADR-001 + SPEC §3 Tenant Isolation + FR-07 pagination
- **Depends on (PLAN)**: BE-07
- **Dependency Type**: Hard
- **Layer**: Data (impl)
- **Task Type**: Infra
- **Priority**: P0
- **Risk Level**: High (cross-tenant leak = P0 defect)
- **Parallelizable**: No
- **Artifact**: `impl/repository/CompanyRepository.java` (extends `AbstractRepository<CompanyEntity,UUID>` + `existsByDocument/Slug`, `findBySlug`, `findById`), `impl/specification/CompanySpecification.java` ou `api/specification/CompanySpecification.java` (`createFilter(CompanyFilter, CompanyContext, Pageable)` ou `createFilter(CompanyFilter)` lendo `CompanyContext` ThreadLocal → `Specification<CompanyEntity>`)
- **Framework Detail**: JPQL parametrizada `AbstractRepository`/`JpaSpecificationExecutor`, `@Repository`, `@EntityGraph` futuro + `distinct`

#### 📝 Context & Domain Impact
- **Description**: Repository com `existsByDocument(String)`, `existsBySlug(String)`, `Optional<CompanyEntity> findBySlug(String)`; `CompanySpecification.createFilter(filter, ctx)` retorna `Specification<CompanyEntity>` com predicados `tradeName ilike %`, `legalName`, `document=`, `slug=`, `status=`, `type=`, `plan=`, `email ilike` + **tenant predicate** `if(!ctx.isPlatformAdmin()) where(c.id == ctx.getCurrentCompanyId())`.
- **Domain Impact**: `CompanyService.filter` + `findById/findBySlug` delegam isolamento a este spec; sem ele `filter` vaza cross-tenant.

#### 🛡️ Technical Enforcement
- **Rule**: `CompanySpecification.createFilter` assinatura DEVE usar `CompanyContext` (`impl/context` ThreadLocal) — `createFilter(filter, CompanyContext ctx)` ou `createFilter(filter)` lendo `CompanyContext.getCurrentCompanyId()`; branch `isPlatformAdmin()` bypass; JPQL sempre parametrizada (`:tradeName` não concat `" + tradeName + "`).
- **Failure Mode**: Concat string → SQL injection A03; sem predicate tenant → `TENANT_A` vê `company B` (IDOR).

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Filter own tenant only
  - **Given** `Company A` (slug a), `Company B` (slug b) em DB + `CompanyContext.getCurrentCompanyId()=A.id` `isPlatformAdmin=false`
  - **When** `Page<CompanyEntity> p = repository.findAll(spec.createFilter(filter, ctx), Pageable.ofSize(20))`
  - **Then** `p.getTotalElements()==1` && `p.getContent().get(0).getId()==A.id`
- **Scenario 2 (Failure Mode — PLATFORM_ADMIN bypass)**: Admin vê todos
  - **Given** `isPlatformAdmin=true` mesmo filter vazio
  - **When** `spec.createFilter(empty, ctxAdmin)`
  - **Then** `p.getTotalElements()==2` (A+B)
- **Scenario 3 (Edge — JPQL injection safe)**: `tradeName` com `'; DROP TABLE'`
  - **Given** `filter.tradeName="'; DROP TABLE company; --"`
  - **When** `spec.createFilter(filter, ctx)`
  - **Then** query parametrizada sem execução DDL; `company` ainda existe; `Page` 0 resultados mas não erro SQL

#### 🛠️ Implementation Steps (TDD - Test First)
- [ ] `impl/src/test/java/.../CompanyRepositoryTest.java` + `CompanySpecificationTest.java`: `@DataJpaTest` Testcontainers testa `existsByDocument`, `findBySlug`, tenant predicate (TDD FIRST)
- [ ] `impl/repository/CompanyRepository.java`: `extends AbstractRepository` + métodos `boolean existsByDocument(String doc)` via `entityManager.createQuery("SELECT COUNT(c) ... WHERE c.document=:doc")` parametrizado
- [ ] `impl/specification/CompanySpecification.java`: `implements Specification<CompanyEntity>` com `createFilter` + `companyIdEquals` predicate + `and` chaining + `distinct(true)` se `JOIN FETCH`

#### 🏁 Definition of Done (DoD)
- [ ] `CompanyRepository` + `CompanySpecification` compilam, `DataJpaTest` 3 cenários passando (tenant isolation, admin bypass, injection safe)
- [ ] Zero `+ filter.getTradeName() +` concat em spec (`grep` vazio)
- [ ] `TENANT_ADMIN_A filter→1 row` validado via PG16

---

### Task BE-10: Implementar `CompanyServiceImpl` (slug uniqueness + rate limiter + htmlEscape + IDOR guard + events)
*Mapped directly from PLAN.md — Phase 3 Application*

- **Constraint Ref**: ADR-004/006 + C1/C3 + FR-01..FR-10 + SPEC §8.8 fluxos
- **Depends on (PLAN)**: BE-05, BE-08, BE-09 (BE-11 opcional para rate limiter injetado)
- **Dependency Type**: Hard
- **Layer**: Application (impl/service)
- **Task Type**: Domain (App)
- **Priority**: P0
- **Risk Level**: High (core business + 5 invariants + IDOR)
- **Parallelizable**: No (central)
- **Artifact**: `backend/company/impl/src/main/java/br/com/fusionlf/ecm/company/impl/service/CompanyServiceImpl.java` (rewrite completo) + `api/exception/CompanyConflictException.java` (409), `CompanyNotFoundException.java` (404), `CompanyInvalidStatusTransitionException.java` (400), `CompanyAccessDeniedException.java` (403)
- **Framework Detail**: `@Service` constructor injection `CompanyRepository, CompanyDomainMapper, CompanyContext, CompanyContextFilter, CompanyCreateRateLimiter` (sem `StoragePort/QuotaPort/EventPublisher`), `@Transactional(REQUIRED)` escrita / `SUPPORTS` leitura, `LoggerFactory`, `try-catch BaseException rethrow`

#### 📝 Context & Domain Impact
- **Description**: Service com `create(Company)`, `findById(UUID)`, `findBySlug(String)`, `update(UUID,Company)`, `patchStatus(UUID,CompanyStatus)`, `filter(CompanyFilter,Pageable)`. Lógica: `create` → `CompanyContext` validar (`getCurrentCompanyId()`), `slugify` se blank + regex `^[a-z0-9-]{3,64}$` → `Document.of/Email.of/Phone.of/Address` VOs → `rateLimiter.check(ip,user)` (sem `quota.assertCanCreateCompany()` — quota futura BC `tenant-quota`) → `existsByDocument/Slug→409` → `createdBy=CompanyContext.getCurrentUserId()` (JWT sub) → `repository.save` (logoStorageId UUID puro, sem `StoragePort`) → `catch DataIntegrityViolationException→409`. `findById/slug` → `ownership check 403` via `CompanyContext` (`!isPlatformAdmin && !id.equals(getCurrentCompanyId())`). `update` → `find existing or 404` → `if dtoSlug!=null && !equals existing 400 immutable` + `document 400` → `IDOR 403` → `save`. `filter` → `spec.createFilter(filter)` lendo `CompanyContext` → `Page<Company>`. Sem `StoragePort/QuotaPort/EventPublisher`.
- **Domain Impact**: Único ponto de `slug/document` uniqueness + IDOR + audit; downstream `identity/document` dependem dele.

#### 🛡️ Technical Enforcement
- **Rule**: `slug` auto `SlugUtils.slugify(tradeName fallback legalName)` se null/blank; `updatable=false` em entity + service `400` se enviado diferente; `htmlEscape` via mapper antes de save; `Pageable size>100→100` cap.
- **Failure Mode**: Sem `DataIntegrityViolationException` catch → race 2 threads cria mesma `document` → 500 não 409; sem IDOR guard → cross-tenant leak.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: `POST` sem slug auto
  - **Given** `CompanySaveDTO` válido sem `slug`, `tradeName="Fusão Ltda"`
  - **When** `service.create(toDomain(dto))` com `PLATFORM_ADMIN`
  - **Then** `result.getSlug()=="fusao-ltda"` + `result.getStatus()==ACTIVE` + `result.getCreatedAt()!=null` + `result.getCreatedBy()==jwtSub` + `publisher.verify(publish CompanyCreated)` 1×
- **Scenario 2 (Failure Mode — uniqueness + IDOR)**: Duplicidade →409; cross-tenant →403
  - **Given** `Company A` existe com `document="D1" slug="s1"` + `Company B` com `document="D2" slug="s2"`
  - **When** `create` com `document="D1"` → `CompanyConflictException(409)` + `findById(B.id)` como `TENANT_A` → `CompanyAccessDeniedException(403)`
  - **Then** 409 payload `field:document` + 403 não vaza existência (mensagem genérica)
- **Scenario 3 (Edge — slug immutability + htmlEscape + rate limit)**: Update com slug diferente →400; `Address` com `<script>` escapado
  - **Given** `Company A` com `slug="orig"` + `tradeName` update tenta `slug="hacked"` → `CompanyException(400,"slug immutable")`; `Address street="<b>"` → persiste `&lt;b&gt;` ; `POST` 11ª vez em 60s mesmo IP → `RateLimitExceededException(429)`
  - **When** respectivos calls
  - **Then** 400 + DB `address_json` contém `&lt;` + 429

#### 🛠️ Implementation Steps (TDD - Test First)
- [ ] `impl/src/test/java/.../CompanyServiceImplTest.java`: Unit `@ExtendWith(MockitoExtension.class)` com `@Mock CompanyRepository, CompanyContext, CompanyCreateRateLimiter` (sem `StoragePort/QuotaPort/EventPublisher`) + `CompanyFake.fake()/fakeEntity()` + `ArgumentCaptor<CompanyEntity>` testa 3 cenários (TDD FIRST — criar teste antes de service rewrite)
- [ ] `api/exception/*.java`: Criar `CompanyException extends BaseException`, `CompanyConflictException(409)`, `CompanyNotFoundException(404)`, `CompanyAccessDeniedException(403)` com `httpStatus`
- [ ] `impl/service/CompanyServiceImpl.java`: Implementar 6 métodos com guards, `SlugUtils`, `existsBy*`, `DataIntegrityViolationException catch→409`, `IDOR`, `rateLimiter`, `publish`, `htmlEscape` via mapper, `Pageable cap`

#### 🏁 Definition of Done (DoD)
- [ ] `CompanyServiceImplTest` ≥80% service, 8+ cenários (create auto slug, duplicate 409, IDOR 403, update immutable 400, filter tenant, htmlEscape, rate limit 429, audit timestamps)
- [ ] `mvn test -pl company/impl -am` verde
- [ ] `Logger` `CompanyCreated/Updated/Suspended` com `companyId/slug` sem `document` plain (hash ou mask)

---

### Task BE-11: Implementar `CompanyCreateRateLimiter` (Redis/InMemory TTL 60s, 10/min IP + 3/min user →429)
*Mapped directly from PLAN.md — Phase 3 Infra RateLimiter*

- **Constraint Ref**: C3 API4 + SPEC §8.5 RateLimiter + `security-standard.md` A04
- **Depends on (PLAN)**: BE-05
- **Dependency Type**: Soft (pode paralelo a BE-10, mas BE-10 injeta ele)
- **Layer**: Infra (impl/infra)
- **Task Type**: Infra
- **Priority**: P1 (SHOULD, mas MUST para DoS mitigação)
- **Risk Level**: Medium
- **Parallelizable**: Yes (paralelo a BE-10 se interface pronta)
- **Artifact**: `impl/infra/CompanyCreateRateLimiter.java`, `impl/config/RateLimiterConfig.java` (opcional `RedisTemplate` bean)
- **Framework Detail**: `ConcurrentHashMap<String, RateBucket>` TTL 60s + `AtomicInteger`; prod `RedisTemplate opsForValue().increment` + `expire 60`

#### 📝 Context & Domain Impact
- **Description**: Bucket `atlas:rate:company:create:{ip}` + `:{userId}` com janela 60s; `check(String ip, UUID userId)` incrementa e `if(ipBucket>10 || userBucket>3) throw RateLimitExceededException(429)`.
- **Domain Impact**: Protege `POST /companies` de brute-force tenant creation DoS; não bloqueia leitura.

#### 🛡️ Technical Enforcement
- **Rule**: `CompanyCreateRateLimiter` DEVE ser chamado EM `CompanyServiceImpl.create` antes de `repository.save` (fail-fast); `HttpServletRequest.getRemoteAddr()` no controller passa `ip`.
- **Failure Mode**: Sem TTL limpeza → memória leak; sem `user` bucket → bypass via IP rotate.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Dentro do limite
  - **Given** `ip=1.2.3.4` 5 requests em 60s
  - **When** `rateLimiter.check("1.2.3.4", userId)`
  - **Then** 5× sem exceção
- **Scenario 2 (Failure Mode — 429)**: Excede 10/min IP
  - **Given** 10 requests OK em 60s
  - **When** 11ª `check("1.2.3.4", userId)`
  - **Then** `RateLimitExceededException(429)` + `Retry-After` 60s (via `ControllerExceptionHandler` mapper 429)
- **Scenario 3 (Edge — janela reseta)**: TTL
  - **Given** 10 requests em T0
  - **When** `Thread.sleep(61s)` (usa Awaitility no teste, não sleep real) + `check` novamente
  - **Then** bucket reset, request OK

#### 🛠️ Implementation Steps (TDD - Test First)
- [ ] `impl/src/test/java/.../CompanyCreateRateLimiterTest.java`: Unit testa 10 OK, 11→429, user bucket 3→429, reset TTL (TDD FIRST)
- [ ] `impl/infra/CompanyCreateRateLimiter.java`: `ConcurrentHashMap` + `RateBucket {AtomicInteger count; long windowStart}` + `synchronized check` + `isExpired(windowStart, now)` + throw `BaseException(429)`

#### 🏁 Definition of Done (DoD)
- [ ] `CompanyCreateRateLimiterTest` 4 cenários passando
- [ ] Controller injeta `rateLimiter` e passa `request.getRemoteAddr()` + `CompanyContext.getCurrentUserId()`
- [ ] `ControllerExceptionHandler` mapeia `RateLimitExceededException →429`

---

### Task BE-12: Criar DTOs `CompanySaveDTO/AddressDTO/FilterDTO/StatusPatchDTO` + `Public/Admin ResponseDTOs`
*Mapped directly from PLAN.md — Phase 4 Interface DTOs*

- **Constraint Ref**: C2/C3 + FR-08 + SPEC §8.5 DTOs + `security-standard.md` A03
- **Depends on (PLAN)**: BE-04
- **Dependency Type**: Hard (para BE-13/14)
- **Layer**: Interface (web)
- **Task Type**: API
- **Priority**: P0
- **Risk Level**: Medium (validation + projection leak)
- **Parallelizable**: Yes (paralelo a BE-07..BE-11)
- **Artifact**: `web/internal/dto/CompanySaveDTO.java` (rewrite rico), `AddressDTO.java`, `CompanyFilterDTO.java`, `CompanyStatusPatchDTO.java`, `CompanyPublicResponseDTO.java`, `CompanyAdminResponseDTO.java`, `CompanyResponseDTO.java` (compat se necessário)
- **Framework Detail**: POJOs `Serializable`, getters/setters manuais, Bean Validation `jakarta.validation`, sem entity exposure

#### 📝 Context & Domain Impact
- **Description**: `CompanySaveDTO` com `legalName @NotBlank @Size(2,255)`, `tradeName`, `document @NotBlank` (Pattern delega VO), `slug @Pattern("^[a-z0-9-]{3,64}$")` nullable auto, `status @NotNull` default ACTIVE, `type @NotNull`, `taxRegime`, `plan @NotNull`, `email @NotBlank @Email`, `address @Valid @NotNull`, `phone @NotBlank`, `cellPhone`, `website @Pattern("^https://.*")`, `description @Size(512)`, `industry`, `timezone`, `locale`, `maxUsers @Min(1)`, `maxStorageBytes @Min(1)`, `logoStorageId`. `AddressDTO` com `street/city/state/zipCode @NotBlank`. `CompanyFilterDTO` 6 campos + `CompanyStatusPatchDTO {status @NotNull, reason}`. `PublicResponseDTO` sem PII vs `AdminResponseDTO` full.
- **Domain Impact**: Contrato `internal/v1` para `CompanyController`; C2 mitigação PII.

#### 🛡️ Technical Enforcement
- **Rule**: `CompanyPublicResponseDTO` NUNCA pode conter `document, email, phone, cellPhone, address, maxUsers/maxStorageBytes, logoStorageId, createdBy`; `AdminResponseDTO` contém todos; `@Valid` obrigatório nos controllers.
- **Failure Mode**: `PublicDTO` com `document` → API3 leak, `fullstack-code-reviewer` 🔴 + IT `public` contém `document` falha.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: SaveDTO valid
  - **Given** JSON válido `{"legalName":"L","tradeName":"T","document":"12345678000195","status":"ACTIVE","type":"CORPORATE","plan":"BASIC","email":"a@b.com","address":{"street":"R","city":"C","state":"SP","zipCode":"01234000"},"phone":"+5511999999999"}`
  - **When** `POST /internal/v1/companies` com `PLATFORM_ADMIN`
  - **Then** `201` `AdminResponseDTO` com `document` masked? full para admin
- **Scenario 2 (Failure Mode — validation 400/406)**: Campos inválidos
  - **Given** `legalName blank`, `email="bad"`, `slug="AB"` (regex falha), `address.zipCode blank`, `website="http://bad.com"` (não https), `size=200` no filter
  - **When** respectivos requests
  - **Then** `400`/`406` (`MethodArgumentNotValidException→406` via `ControllerExceptionHandler`) com `fieldErrors: legalName, email, slug, address.zipCode, website`
- **Scenario 3 (Edge — projection)**: Public vs Admin
  - **Given** `TENANT_USER GET /internal/v1/companies/{id}` own
  - **When** resposta serializada
  - **Then** JSON **não contém** keys `document/email/phone/cellPhone/address/maxUsers/createdBy`; `PLATFORM_ADMIN GET` contém `document`

#### 🛠️ Implementation Steps (TDD - Test First)
- [ ] `web/src/test/java/.../CompanyDTOTest.java` (ou `web/internal` validation test): Testa `@Valid` constraints via `ValidatorFactory` (TDD FIRST)
- [ ] `web/internal/dto/CompanySaveDTO.java`: Rewrite rico com validações; `AddressDTO.java`; `CompanyFilterDTO.java`; `CompanyStatusPatchDTO.java`; `CompanyPublicResponseDTO.java` (4 campos), `CompanyAdminResponseDTO.java` (18 campos)

#### 🏁 Definition of Done (DoD)
- [ ] 6 DTOs em `web/internal/dto` com `@Valid` constraints SPEC §8.5
- [ ] `PublicDTO` sem `document/phone` validado (`grep document` zero)
- [ ] `CompanyDTOTest` 3 cenários passando

---

### Task BE-13: Criar `CompanyWebMapper` (toDomain/toAdminDTO/toPublicDTO) role selection
*Mapped directly from PLAN.md — Phase 4 WebMapper*

- **Constraint Ref**: C2 API3 + SPEC §8.6 WebMapper
- **Depends on (PLAN)**: BE-12
- **Dependency Type**: Hard (para BE-14)
- **Layer**: Interface (web)
- **Task Type**: API
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: No
- **Artifact**: `web/internal/mapper/CompanyWebMapper.java`
- **Framework Detail**: Construtor privado `of()`, `toDomain(SaveDTO)`, `toAdminDTO(Company)`, `toPublicDTO(Company)`, `toFilter(FilterDTO)`

#### 📝 Context & Domain Impact
- **Description**: Mapper `web` ↔ `domain`: `toDomain(SaveDTO)` cria `Company` + `Document.of(dto.document)`, `Email.of(dto.email)`, `Phone.of(dto.phone)`, `new Address(dto.address...)` + `SlugUtils`; `toAdminDTO(Company)` mapeia todos 18 campos + `documentFormatted`; `toPublicDTO(Company)` mapeia apenas `id,legalName,tradeName,slug,status,type,plan`.
- **Domain Impact**: Controller usa `toPublic` vs `toAdmin` baseado em `CompanyContext.isPlatformAdmin()` (`impl/context`) + `isTenantAdminOwn`.

#### 🛡️ Technical Enforcement
- **Rule**: `toPublicDTO` NUNCA mapeia `document/email/phone/address`; `toDomain` DEVE validar null `SaveDTO→null` guard.
- **Failure Mode**: `toPublicDTO` com `document` → PII leak.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: `toDomain` happy
  - **Given** `CompanySaveDTO dto` rico válido
  - **When** `Company c = CompanyWebMapper.of().toDomain(dto)`
  - **Then** `c.getDocument().value()==dto.getDocument().replaceAll("[^0-9A-Z]","").toUpperCase()` + `c.getAddress().street()==dto.getAddress().getStreet()`
- **Scenario 2 (Failure Mode — null guard)**: Null DTO
  - **Given** `dto=null`
  - **When** `toDomain(null)`
  - **Then** `null` não NPE
- **Scenario 3 (Edge — public projection)**: PII ausência
  - **Given** `Company c` full com `document/email/phone`
  - **When** `CompanyPublicResponseDTO pub = mapper.toPublicDTO(c)`
  - **Then** `pub.getDocument()==null` (campo inexistente) && `pub.getLegalName()==c.getLegalName()`; `adminDTO` contém `document`

#### 🛠️ Implementation Steps (TDD - Test First)
- [ ] `web/src/test/java/.../CompanyWebMapperTest.java`: Unit testa `toDomain`, `null→null`, `public vs admin` projection (TDD FIRST)
- [ ] `web/internal/mapper/CompanyWebMapper.java`: Implementar `private CompanyWebMapper()`, `static of()`, 3 métodos + `toFilter` + `toStatusPatch`

#### 🏁 Definition of Done (DoD)
- [ ] `CompanyWebMapperTest` 3 cenários passando
- [ ] `toPublicDTO` sem `document/phone/email` verificado via `assertThat(pub).extracting("document").isNull()` ou campo inexistente
- [ ] `mvn test -pl company/web -am` verde

---

### Task BE-14: Implementar `CompanyController` `internal/v1` (POST/GET id/by-slug/PUT/PATCH status/GET filter paginado)
*Mapped directly from PLAN.md — Phase 4 Interface Controller*

- **Constraint Ref**: C1/C2/C3 + FR-01..FR-07 + SPEC §8.5 Controller + `security-standard.md` A01
- **Depends on (PLAN)**: BE-10, BE-13 (BE-11 rateLimiter opcional)
- **Dependency Type**: Hard
- **Layer**: Interface (web)
- **Task Type**: API
- **Priority**: P0
- **Risk Level**: High (IDOR + projection + pagination cap)
- **Parallelizable**: No (depende service+mapper)
- **Artifact**: `web/internal/v1/CompanyController.java` (`@RestController @RequestMapping("/internal/v1/companies")`)
- **Framework Detail**: `extends AbstractController` helpers `buildSuccessResponseCreated/Response`, `@Tag(name="Companies") @SecurityRequirement(name="Authorization")`, `@HasPermission`, `@Valid`, `@PageableDefault(size=20)`, `@Max(100)`, `HttpServletRequest` para IP

#### 📝 Context & Domain Impact
- **Description**: Endpoints: `POST / →201 + Location /internal/v1/companies/{id}` (`@HasPermission("COMPANY_WRITE") @Valid CompanySaveDTO + request IP`), `GET /{id} →200` (`COMPANY_READ` + C1 ownership + C2 projection), `GET /by-slug/{slug} →200` (`COMPANY_READ`), `PUT /{id} →200` (`COMPANY_WRITE` + 400 se slug/document diferente), `PATCH /{id}/status →200` (`COMPANY_SUSPEND` SHOULD), `GET /filter →200 Page<?>` (`COMPANY_READ` + `@Max(100)` default 20 + C1 tenant predicate via service). Helpers `buildSuccessResponse` etc. Erros via `ControllerExceptionHandler` (400/404/409/401/403/406/429).
- **Domain Impact**: Única API `internal/v1` para tenant provisioning; `identity` criará `TenantUser` após este `POST`.

#### 🛡️ Technical Enforcement
- **Rule**: TODO método com `@HasPermission`; `filter` sempre paginado `size capped 100`; `C1` delega ownership ao service mas controller também pode checar `CompanyContext` (`impl/context`) para projection `public vs admin`; `C2` `if(isPlatformAdmin()||isTenantAdminOwn) adminDTO else publicDTO`.
- **Failure Mode**: Sem `@HasPermission` → A01 Broken Access Control; sem `@Max(100)` → DoS full-scan; sem C2 projection → PII leak.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: `POST` 201 + `GET` 200
  - **Given** `PLATFORM_ADMIN` JWT + `CompanySaveDTO` válido sem slug
  - **When** `POST /internal/v1/companies` → `201` `Location:/internal/v1/companies/{uuid}` `AdminDTO.slug=="trade"` + `GET /{id} →200` `AdminDTO` + `GET /by-slug/{slug} →200` + `GET /filter?page=0&size=20&tradeName=trade →200 Page.totalElements>=1`
  - **Then** round-trip OK
- **Scenario 2 (Failure Mode — 403/401 + 400/409)**: RBAC + validation
  - **Given** `USER` JWT tenta `POST →403`; `ANON →401`; `POST duplicate document →409`; `PUT {id} com slug diferente →400`; `GET {idNotExist} →404`
  - **When** respectivos MockMvc
  - **Then** status codes `403/401/409/400/404` com `fieldErrors` quando aplicável
- **Scenario 3 (Edge — IDOR + projection + pagination cap)**: Cross-tenant + public DTO + size cap
  - **Given** `TENANT_A (id A)` tenta `GET /{id=B} →403`, `GET /by-slug/slugB →403`, `GET /filter →Page size 1 apenas A`; `TENANT_USER GET own →PublicDTO` sem `document`; `GET /filter?size=200 →200` mas `Page.getSize()<=100`
  - **When** respective requests
  - **Then** IDOR 403 + public ausência `document/phone` + cap 100

#### 🛠️ Implementation Steps (TDD - Test First)
- [ ] `web/src/test/java/.../CompanyControllerValidationTest.java` (unit sem Spring, mock service): Testa `@HasPermission` presente via reflection + DTO mapping (TDD FIRST — controller teste de contrato antes de impl)
- [ ] `web/internal/v1/CompanyController.java`: Implementar 6 mappings com `@HasPermission`, `@Valid`, `Pageable`, `CompanyContext` (`impl/context`) projection, `buildSuccessResponse*`, `rateLimiter` IP pass

#### 🏁 Definition of Done (DoD)
- [ ] `CompanyController.java` 6 endpoints com `@HasPermission` + `@Valid` + `@Max(100)` + `PageableDefault 20`
- [ ] `grep HasPermission` 6 ocorrências; `grep Max\(100\)` 1+ em filter
- [ ] MockMvc smoke (sem PG) `@WebMvcTest` **proibido** — validar via `CompanyControllerIT` BE-15, mas unit validation via `MockMvc standalone` ok se necessário

---

### Task BE-15: Implementar `CompanyControllerIT` (MockMvc Testcontainers PG16, 201/200/400/409/401/403 + cross-tenant 403 + filter pagination)
*Mapped directly from PLAN.md — Phase 5 Integration*

- **Constraint Ref**: C1/C2/C3 + FR-01..FR-11 + `backend-integration-tests.md` + `harness-continuous.md` H1/H2
- **Depends on (PLAN)**: BE-14, BE-02 (migration)
- **Dependency Type**: Hard
- **Layer**: Integration (test)
- **Task Type**: Test (Integration)
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No (precisa controller+DB)
- **Artifact**: `integration-test/src/test/java/br/com/fusionlf/ecm/integration/company/CompanyControllerIT.java` (preferencial) ou `bootstrap/src/test/java/.../CompanyControllerIT.java` interim + `AbstractIT.java` (Testcontainers `postgres:16-alpine`, `DynamicPropertySource`), `DatabaseCleaner.java` (`TRUNCATE ... CASCADE`), `JwtTestHelper.java` (`loginAndGetToken` / `generateToken` com `companyId` claim + role)
- **Framework Detail**: `@SpringBootTest RANDOM_PORT @AutoConfigureMockMvc @ActiveProfiles("integration") @Testcontainers @TestMethodOrder(OrderAnnotation.class)`, MockMvc `post/get/put/patch` com `Authorization: Bearer`, `ObjectMapper`, `DatabaseCleaner.reset()` não `deleteAll()`

#### 📝 Context & Domain Impact
- **Description**: Suite IT cobrindo: `POST 201 + slug auto`, `POST duplicate document→409`, `POST duplicate slug→409`, `POST invalid slug 400`, `GET/{id} 200`, `GET/by-slug 200`, `PUT 200` + `PUT slug diferente→400`, `GET/filter paginado 200` com `totalElements/totalPages/size capped`, `GET 404`, `401 anon`, `403 USER POST`, `IDOR TENANT_A GET B→403`, `by-slug B→403`, `filter TENANT_A→only own`, `PLATFORM_ADMIN filter→all`, `Public vs Admin projection (document absence)`, `PATCH status SUSPENDED→200 + reativação ACTIVE→200 + invalid transition 400`, `filter size=200→cap 100`, `rate limiter 429` (opcional).
- **Domain Impact**: Harness H1 gate `mvn verify -Pintegration` — sem esta IT feature não pode ser `Completed`.

#### 🛡️ Technical Enforcement
- **Rule**: Banco PG16 real Testcontainers obrigatório (H2 proibido); `DatabaseCleaner.reset()` com `TRUNCATE CASCADE`; `RestAssured` proibido (usar MockMvc); orders `login→create→duplicate→read→update→filter→IDOR`; token via `JwtTestHelper` com `companyId` + `role`.
- **Failure Mode**: H2 → constraints JSONB/GIN não testadas; `deleteAll()` → FK violation; sem IDOR test → leak não pego.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Happy full flow
  - **Given** `PLATFORM_ADMIN` token + DB clean `DatabaseCleaner.reset()`
  - **When** `POST {"legalName":"L","tradeName":"Trade One","document":cnpjValid,"status":"ACTIVE","type":"CORPORATE","plan":"BASIC","email":"a@b.com","address":{...},"phone":"+5511999999999"} →201` + `GET /{id} →200 AdminDTO` + `GET /by-slug/trade-one →200` + `PUT /{id} {"tradeName":"Trade Two",...} →200 updatedAt>createdAt` + `GET /filter?tradeName=Trade →200 Page`
  - **Then** todos `2xx`, `Page` contém created company
- **Scenario 2 (Failure Mode — 400/409/401/403)**: Error paths
  - **Given** mesma base
  - **When** `POST duplicate document →409`, `POST slug="AB" →400`, `GET /{randomUUID} →404`, `GET /{id} sem token →401`, `USER POST →403`
  - **Then** status `409/400/404/401/403` respectivos, `fieldErrors` para 400/406
- **Scenario 3 (Edge — IDOR + projection + pagination + rate limit)**: Tenant isolation + projection + cap
  - **Given** `PLATFORM_ADMIN` cria `Company A` e `Company B` + `TOKEN_TENANT_A (companyId=A, role=TENANT_ADMIN)` + `TOKEN_TENANT_USER (role=USER)`
  - **When** `TENANT_A GET /companies/{id=B} →403`, `TENANT_A GET /by-slug/slugB →403`, `TENANT_A GET /filter →200 Page size=1 id==A`, `TENANT_USER GET /{id=A} →200 PublicDTO` **sem** `document/phone/email`, `GET /filter?size=200 →200 size<=100`, `POST 11× em 60s →429` (se rateLimiter real)
  - **Then** IDOR 403 + filter isolation 1 row + public ausência `document/phone` (`jsonPath("$.document").doesNotExist()`) + cap 100 + 429

#### 🛠️ Implementation Steps (TDD - Test First)
- [ ] `integration-test/src/test/java/.../AbstractIT.java`: Setup `@Testcontainers PostgreSQLContainer postgres:16-alpine` + `DynamicPropertySource` + `MockMvc` autowired (criar antes de CompanyControllerIT)
- [ ] `integration-test/src/test/java/.../CompanyControllerIT.java`: Implementar `@Test @Order(1..15)` suite ordenada com `JwtTestHelper.loginAndGetToken()`, `DatabaseCleaner.reset()`, `CompanyFake.fakeSaveDTO()`, assertions `status().isCreated()` etc.
- [ ] `mvn verify -pl integration-test -Pintegration -Dit.test=CompanyControllerIT`: Executar e corrigir `DatabaseCleaner`/`JwtTestHelper` até verde (H1 gate)

#### 🏁 Definition of Done (DoD)
- [ ] `CompanyControllerIT.java` 15+ testes (`201/200/400/409/401/403 + IDOR 3× + projection + pagination cap + PATCH`)
- [ ] `@SpringBootTest RANDOM_PORT @AutoConfigureMockMvc @Testcontainers postgres:16-alpine` sem H2/`@WebMvcTest`/`deleteAll`/`RestAssured`
- [ ] `mvn verify -pl integration-test -Pintegration` **0 falhas** (H1)
- [ ] `DatabaseCleaner.reset()` usado entre testes com `TRUNCATE CASCADE`

---

### Task BE-16: Unit tests `CompanyServiceImpl` + Mapper + Converter + Slug (coverage 80% service / 90% domain)
*Mapped directly from PLAN.md — Phase 5 Unit*

- **Constraint Ref**: `backend-unit-tests.md` + SPEC §8.7 Test Strategy + Harness H1
- **Depends on (PLAN)**: BE-10 (service)
- **Dependency Type**: Soft (pode paralelo a BE-15 após BE-10)
- **Layer**: Test (unit)
- **Task Type**: Test
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: Yes (paralelo a BE-15 se mocks isolados)
- **Artifact**: `impl/src/test/java/.../service/CompanyServiceImplTest.java`, `mapper/CompanyDomainMapperTest.java`, `converter/AddressJsonConverterTest.java`, `util/SlugUtilsTest.java`, `fake/CompanyFake.java` (`fake()/fakeDTO()/fakeEntity()/fakeSaveDTO()`)
- **Framework Detail**: JUnit5 `@ExtendWith(MockitoExtension.class)`, `@Mock @InjectMocks`, `doReturn/when verify ArgumentCaptor`, AssertJ `assertThatThrownBy`, Fakes static

#### 📝 Context & Domain Impact
- **Description**: Unit coverage: `CompanyServiceImplTest` (happy `create` auto slug, `create` with slug, `exists conflict 409`, `DataIntegrity 409`, `findById 200/404`, `findBySlug 200/404`, `update 200/400 immutable/403 IDOR`, `patchStatus ACTIVE↔SUSPENDED 200/400`, `filter`, `htmlEscape`, `rateLimiter 429`, `BaseEntity prePersist timestamps`), `CompanyDomainMapperTest` (rich round-trip, null, list), `AddressJsonConverterTest` (JSONB + escape), `SlugUtilsTest` (normal/acento/truncate 64/blank fallback).
- **Domain Impact**: Garante lógica sem DB; `mvn test` verde antes de `verify -Pintegration`.

#### 🛡️ Technical Enforcement
- **Rule**: Service 80% mínima, domain (VOs/converters/mappers) 90% mínima; `*ServiceImpl` cada método com `happy + error + edge`; `Thread.sleep` proibido (Awaitility se necessário); `@SpringBootTest/H2` proibido em unit.
- **Failure Mode**: Fakes sem `DocumentFake.cnpjValido()` → CPF inválido nos testes causa `DomainException` flaky.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: `whenCompanyCreate_thenReturnSuccess`
  - **Given** `Company c = CompanyFake.fake(); when(repository.existsByDocument(any())).thenReturn(false); when(existsBySlug).thenReturn(false); when(save(any())).thenReturn(entity); when(publisher.publish(any())).thenAnswer(i->null)`
  - **When** `service.create(c)`
  - **Then** `result.getSlug()!=null` + `verify(repository).save(captor.capture())` + `verify(publisher).publish(any(CompanyCreated.class))`
- **Scenario 2 (Failure Mode — 409/400/403)**: `whenCompanyCreate_thenThrowConflict`, `whenUpdate_thenThrowImmutable`, `whenFindById_thenThrowAccessDenied`
  - **Given** `existsByDocument true` ou `slug diferente` ou `CompanyContext current=A, id=B`
  - **When** `service.create/findById/update`
  - **Then** `assertThatThrownBy(...).isInstanceOf(CompanyConflictException/CompanyException/CompanyAccessDeniedException)` + `verify(repository, never()).save(any())` quando 403
- **Scenario 3 (Edge — htmlEscape + BaseEntity timestamps)**: `whenCompanyCreate_thenHtmlEscapeAndTimestamps`
  - **Given** `Company c` com `address.street="<script>"` + `createdAt null`
  - **When** `service.create(c)` + `mapper.toEntity(c)` → `entity.getAddressJson()` contém `&lt;script&gt;` && `entity.getCreatedAt()!=null && updatedAt>=createdAt`
  - **Then** XSS mitigado + audit timestamps preenchidos server-side

#### 🛠️ Implementation Steps (TDD - Test First)
- [ ] `impl/src/test/java/.../fake/CompanyFake.java`: Criar `fake()` (legalName tradeName Document CNPJ `faker`+`DocumentFake.cnpjValido`, slug via `SlugUtils`, Address VO, Phone, Email), `fakeSaveDTO()`, `fakeEntity()` com `LocalDateTime` (criar ANTES dos tests)
- [ ] `impl/src/test/java/.../CompanyServiceImplTest.java`: Escrever `@ExtendWith(MockitoExtension.class)` com `@Mock` + `@InjectMocks` + 10+ `@Test void when...then...` (TDD FIRST — testes antes de BE-10 rewrite, mas executar após BE-10 para passar)
- [ ] `impl/src/test/java/.../CompanyDomainMapperTest.java` + `AddressJsonConverterTest.java` + `SlugUtilsTest.java`: Implementar 3+ testes cada

#### 🏁 Definition of Done (DoD)
- [ ] `CompanyServiceImplTest` ≥10 testes, `when*then*` naming, `verify` + `ArgumentCaptor` coverage
- [ ] `mvn test -pl company/impl -am` verde; `jacoco` service ≥80%, domain ≥90% (quando habilitado)
- [ ] Zero `@SpringBootTest`, zero H2, zero `Thread.sleep` em unit

---

### Task BE-17: Harness verification + code review gate (`mvn verify -Pintegration` verde, zero 🔴)
*Mapped directly from PLAN.md — Phase 5 Verification*

- **Constraint Ref**: `harness-continuous.md` H1-H6 + `workflow-rules.md` §6 Review + `brain-context-protocol.md`
- **Depends on (PLAN)**: BE-15, BE-16
- **Dependency Type**: Hard
- **Layer**: Verification
- **Task Type**: Infra
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: No (final gate)
- **Artifact**: `mvn clean install -Dintegration.test.skip=false -Pintegration`, `fullstack-code-reviewer` report, `workflow-state.json` update, `brain_store` lições, `lsof -ti :8080/:5173` cleanup
- **Framework Detail**: `docker compose -f docker/docker-compose-postgresql.yml up -d` + `mvn clean install -Pintegration` + `npx tsc --noEmit` (frontend N/A)

#### 📝 Context & Domain Impact
- **Description**: Portão H6: suite completa unit+IT 0 falhas (H1), zero débito pré-existente (H2), E2E greenfield N/A (backend only) mas `WebIntegrationTest` validado, checklist H4 (telas N/A, regras/ Lógica N+1 `distinct`, performance paginação), code review zero 🔴, `brain_store` lições `scope=projetos`, processos finalizados, `workflow-state.json` `code_review:passed + harness:passed`.
- **Domain Impact**: Sem este gate feature não pode ser `Completed` (harness-continuous prevalece).

#### 🛡️ Technical Enforcement
- **Rule**: `mvn clean install -Dintegration.test.skip=false -Pintegration` DEVE retornar `0 failures, 0 errors, 0 skipped` antes de declarar `BE-17` done; `fullstack-code-reviewer` DEVE ser invocado APÓS última mudança com zero 🔴; `brain_store` DEVE registrar `Address JSONB + AttributeOverrides + RateLimiter + IDOR` com `scope=projetos`.
- **Failure Mode**: Declarar `Completed` sem harness → viola H2, regressão assassina release.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: Suite verde
  - **Given** `BE-01..BE-16` completos
  - **When** `mvn clean install -Dintegration.test.skip=false -Pintegration`
  - **Then** `Tests run: X, Failures: 0, Errors: 0, Skipped: 0` + `BUILD SUCCESS`
- **Scenario 2 (Failure Mode — fullstack-code-reviewer 🔴)**: Zero críticos
  - **Given** `fullstack-code-reviewer` report com 0 🔴, 0 🟡 ou 🟡 justificados
  - **When** `workflow-state.json` atualizado `{"code_review":{"last_status":"passed","critical_issues":0}}`
  - **Then** `Pre-Completion Checklist H6` todos ✅
- **Scenario 3 (Edge — brain + cleanup)**: Brain + processos
  - **Given** `brain_store(layer="regras", path="atlas-ecm/company-rich-registration/licoes", scope="projetos")` + `lsof -i :8080 || echo "8080 free"`
  - **When** `brain_search("company-rich-registration")` retorna nota
  - **Then** lições persistidas + `8080/5173 free`

#### 🛠️ Implementation Steps (TDD - Test First)
- [ ] `docker compose -f docker/docker-compose-postgresql.yml up -d && mvn clean install -Dintegration.test.skip=false -Pintegration`: Executar suite completa (primeiro)
- [ ] `task(fullstack-code-reviewer)`: Invocar reviewer com diff `BE-01..BE-16`, corrigir 🔴 até zero, re-invocar max 3×
- [ ] `brain_store` + `workflow-state.json` + `lsof -ti :8080/5173 | xargs kill` + gerar `.spec/backend/company-rich-registration/VERIFY.md` 3 dimensões

#### 🏁 Definition of Done (DoD)
- [ ] `mvn clean install -Pintegration` 0 falhas
- [ ] `fullstack-code-reviewer` zero 🔴 (report arquivado)
- [ ] `workflow-state.json` `code_review: passed`, `harness: passed`
- [ ] `brain_store` executado + `lsof` free + `No TODOs`

---

## 5. Coverage Validation
- [x] All PLAN tasks converted e mapeados: `BE-01..BE-17` todos presentes (17/17)
- [x] All constraints mapeadas com BDD scenarios: C1 IDOR (BE-09/BE-10/BE-15), C2 projeção (BE-12/BE-13/BE-15), C3 rateLimiter+cap (BE-11/BE-14/BE-15), C4 migration (BE-02), DuplicateMapping (BE-07), uniqueness (BE-10)
- [x] All tasks incluem failure mode validation: cada BE tem Scenario 2 Failure Mode explícito (409/403/400/429/Injection/SQL/duplicate)
- [x] No circular dependencies: grafo acíclico validado (BE-01→BE-17)
- [x] No orphan tasks: todo BE conectado no mermaid (BE-03 paralelo mas filho de BE-01)
- [x] Granularity: cada task <2h (BE-10/BE-14/BE-15 quebráveis em sub-horas mas ainda <4h cada, atomizáveis via microtasks §7)
- [x] Layer-to-Folder Mapping: `api/domain`, `impl/entity|repository|mapper|service|infra|converter|util`, `dbupdate/src/main/resources/db/migration/company`, `web/internal/dto|mapper|v1`, `integration-test/.../CompanyControllerIT.java`
- [x] TDD Order: cada task step `tests/...Test.java ANTES de src/...File.java`
- [x] Consistency Check: zero macro-tarefas inventadas além de PLAN BE-01..BE-17

## 6. Plan Feedback (Optional)
- **Identified Issues (resolved in PLAN)**:
  - ✅ PLAN já justificou `N/A` para Outbox/Broker/Consumer (ADR-007 deferred) — TASKS não gera tasks órfãs para eles, mantém determinismo.
  - ✅ `CompanyFilter` em `api` vs `web` — PLAN define `CompanyFilter` domain + `CompanyFilterDTO` web separados (não duplicado).
  - ✅ `CompanyResponseDTO` compat legado — TASKS usa `Public/Admin` novos, mantém `CompanyResponseDTO` apenas se teste legado exigir (não criar se não existir).
  - ⚠️ `CompanyContext` agora em `company/impl/context` (criado BE-05); verificar `commons/impl` não duplica `TenantContext` legado — usar `CompanyContext` como fonte da verdade nesta feature.
  - ⚠️ `integration-test` módulo ainda não existe (AGENTS.md estado atual) — TASKS prevê fallback `bootstrap/src/test` interim, mas preferencial `integration-test` (scaffold em BE-15 se necessário).
- **Gap a monitorar**: `CompanyControllerIT` requer `JwtTestHelper` com claims `companyId` + `role`. Se `JwtTestHelper` atual não suporta `companyId`, criar `TestTenantFactory` em `AbstractIT`.

## 7. Jira Microtask Board (jira-microtask-breaker) — Granular `DB→Domain→Service→Web→IT`

> `jira-microtask-breaker` exige atomicidade 1 arquivo/grupo, 1 layer, <2h, sem misturar FE/BE. Cada microtask abaixo é executável em loop único com contexto limpo. Chave `[CR-BE-XX.YY]` (`CR`=Company Rich).

### Épico: CR — Company Rich Registration (backend only)

| Microtask | Phase | Layer | Task ID Origem | Arquivo(s) Físico(s) | Critério de Aceite |
|-----------|-------|-------|----------------|---------------------|--------------------|
| **CR-BE-01.1** | 0 DB Saneamento | Infra | BE-01 | `backend/company/impl/src/main/java/br/com/fusionlf/ecm/company/impl/**/*` | `grep -r funcionlf backend/company` vazio; `mvn compile -pl company/impl -am` 0 erros; commit isolado |
| **CR-BE-02.1** | 1 DB | Infra | BE-02 | `backend/company/dbupdate/pom.xml` | `atlas-ecm-company-dbupdate` jar com `resources/db/migration/company` |
| **CR-BE-02.2** | 1 DB | Infra | BE-02 | `backend/company/dbupdate/src/main/resources/db/migration/company/V20260903001__create_company.sql` | SQL CREATE greenfield SPEC §5 canônico; `CREATE TABLE IF NOT EXISTS company (...)` completo; `psql \d company` uniques+checks+GIN |
| **CR-BE-02.3** | 1 DB | Infra | BE-02 | `backend/company/pom.xml` + `backend/bootstrap/pom.xml` + `bootstrap/src/main/resources/application.properties` | `<module>dbupdate</module>` + `dependency company-dbupdate` + `spring.flyway.locations` inclui `classpath:db/migration/company` |
| **CR-BE-03.1** | 1 Domain | Domain | BE-03 | `backend/company/api/src/main/java/.../domain/CompanyStatus.java` | `public enum CompanyStatus {ACTIVE,SUSPENDED}` arquivo próprio |
| **CR-BE-03.2** | 1 Domain | Domain | BE-03 | `CompanyType.java` | `CORPORATE,INDIVIDUAL,GOVERNMENT,NONPROFIT` |
| **CR-BE-03.3** | 1 Domain | Domain | BE-03 | `CompanyPlan.java` | `FREE,BASIC,PRO,ENTERPRISE` |
| **CR-BE-03.4** | 1 Domain | Domain | BE-03 | `TaxRegime.java` | `SIMPLES,LUCRO_PRESUMIDO,REAL,MEI,EXEMPT` |
| **CR-BE-03.5** | 1 Domain | Domain | BE-03 | `IndustryType.java` | `TECHNOLOGY..OTHER` 8 valores |
| **CR-BE-04.1** | 1 Domain | Domain | BE-04 | `backend/company/api/src/main/java/.../domain/Company.java` | 18 campos SPEC §8.4 + `extends BaseDomain` + getters/setters manuais; `grep jakarta.persistence` 0 em api |
| **CR-BE-04.2** | 1 Domain | Domain | BE-04 | `backend/company/api/src/main/java/.../domain/CompanyFilter.java` | `tradeName/legalName/document/slug/status/type/plan/email` + `extends FilterPageParam` |
| **CR-BE-05.1** | 1 Domain | Domain | BE-05 | `backend/company/api/src/main/java/.../service/CompanyService.java` + `converter/CompanyConverter.java` + `specification/CompanySpecification.java` | `api` puro sem `port/`; `grep port` 0 em `api` |
| **CR-BE-05.2** | 1 Infra | Infra | BE-05 | `backend/company/impl/src/main/java/.../context/CompanyContext.java` | ThreadLocal `currentCompanyId` + `get/set/clear/isPlatformAdmin` |
| **CR-BE-05.3** | 1 Infra | Infra | BE-05 | `backend/company/impl/src/main/java/.../context/CompanyContextFilter.java` | `OncePerRequestFilter` resolve JWT `companyId`/header `X-Company-Id` → `CompanyContext` |
| **CR-BE-05.4** | 1 Infra | Infra | BE-05 | `backend/company/api/src/main/java/.../exception/Company*.java` | `CompanyNotFound(404)/Conflict(409)/AccessDenied(403)/InvalidStatus(400)` extends `BaseException` |
| **CR-BE-06.1** | 1 Infra | Infra | BE-06 | `backend/company/impl/src/main/java/.../converter/AddressJsonConverter.java` | `AttributeConverter<Address,String>` + `ObjectMapper` + `HtmlUtils.htmlEscape`; round-trip test |
| **CR-BE-06.2** | 1 Infra | Infra | BE-06 | `impl/util/SlugUtils.java` + `impl/entity/CompanyEntity.logoStorageId UUID` | `slugify` NFD + `^[a-z0-9-]{3,64}$` truncate 64; `logo_storage_id UUID` puro sem `StoragePort`; TODO `storage` BC |
| **CR-BE-07.1** | 2 Data | Data | BE-07 | `backend/company/impl/src/main/java/.../entity/CompanyEntity.java` | `@Entity` rico 18 colunas + `@AttributeOverrides` ghost + `LocalDateTime createdAt/updatedAt + createdBy` + `@PrePersist Company`; `mvn compile` 0 DuplicateMapping |
| **CR-BE-08.1** | 2 Data | Data | BE-08 | `backend/company/impl/src/main/java/.../mapper/CompanyDomainMapper.java` | `getInstance()`, `toEntity/toDomain/toListDomain` null-guards + VO `Document.of` + `AddressJsonConverter` + `htmlEscape`; `toEntity(null)==null` |
| **CR-BE-09.1** | 2 Data | Data | BE-09 | `backend/company/impl/src/main/java/.../repository/CompanyRepository.java` | `extends AbstractRepository<CompanyEntity,UUID>` + `existsByDocument/Slug`, `findBySlug` JPQL parametrizada |
| **CR-BE-09.2** | 2 Data | Data | BE-09 | `impl/specification/CompanySpecification.java` | `createFilter(filter, CompanyContext)→Specification` ou `createFilter(filter)` lendo `CompanyContext` ThreadLocal com `like %tradeName%` + tenant predicate `isPlatformAdmin? bypass : where id==currentCompanyId` + `distinct` |
| **CR-BE-10.1** | 3 App | App | BE-10 | `api/exception/CompanyConflictException.java` + `CompanyNotFoundException` + `CompanyAccessDeniedException` + `CompanyInvalidStatusTransitionException` | `extends BaseException` com `httpStatus 409/404/403/400` |
| **CR-BE-10.2** | 3 App | App | BE-10 | `backend/company/impl/src/main/java/.../service/CompanyServiceImpl.java` (create) | `create` com `slugify` blank→tradeName, regex, `exists→409`, `DataIntegrity→409`, `rateLimiter`, `quota`, `createdBy`, `publish(Created)`, `@Transactional` |
| **CR-BE-10.3** | 3 App | App | BE-10 | `CompanyServiceImpl.java` (findById/findBySlug/filter/update/patchStatus) | `IDOR 403` ownership, `400 immutable` slug/document, `filter` com spec tenant, `updatedAt` + `publishUpdated/Suspended` |
| **CR-BE-11.1** | 3 Infra | Infra | BE-11 | `backend/company/impl/src/main/java/.../infra/CompanyCreateRateLimiter.java` | `check(ip,userId)` 10/min IP +3/min user →429 `ConcurrentHashMap` TTL 60s; `ControllerExceptionHandler 429` |
| **CR-BE-12.1** | 4 Web | API | BE-12 | `backend/company/web/internal/src/main/java/.../dto/CompanySaveDTO.java` | Rico com `@NotBlank @Size @Pattern slug @Valid AddressDTO @Min` 18 campos |
| **CR-BE-12.2** | 4 Web | API | BE-12 | `AddressDTO.java` + `CompanyFilterDTO.java` + `CompanyStatusPatchDTO.java` | `AddressDTO street/city/state/zipCode @NotBlank`; `FilterDTO` 6 campos; `PatchDTO status @NotNull` |
| **CR-BE-12.3** | 4 Web | API | BE-12 | `CompanyPublicResponseDTO.java` + `CompanyAdminResponseDTO.java` | `Public` sem `document/email/phone/address/quota`; `Admin` full; `grep document` 0 em Public |
| **CR-BE-13.1** | 4 Web | API | BE-13 | `backend/company/web/internal/src/main/java/.../mapper/CompanyWebMapper.java` | `of()`, `toDomain(SaveDTO)` VO normalization, `toAdminDTO` full, `toPublicDTO` sem PII, `toFilter` |
| **CR-BE-14.1** | 4 Web | API | BE-14 | `backend/company/web/internal/src/main/java/.../v1/CompanyController.java` | `@RestController /internal/v1/companies` 6 endpoints `@HasPermission` + `@Valid` + `@PageableDefault 20 @Max(100)` + `HttpServletRequest IP` + `buildSuccess*` + projection `public vs admin` |
| **CR-BE-15.1** | 5 Test | Integration | BE-15 | `integration-test/.../CompanyControllerIT.java` (ou `bootstrap/src/test`) + `AbstractIT` + `DatabaseCleaner` + `JwtTestHelper` | MockMvc PG16 `POST 201 + slug auto`, `duplicate 409`, `invalid slug 400`, `GET 200`, `by-slug 200`, `PUT 200/400`, `filter paginado 200` |
| **CR-BE-15.2** | 5 Test | Integration | BE-15 | `CompanyControllerIT.java` (IDOR+projection+cap) | `TENANT_A GET B→403`, `by-slug B→403`, `filter→only own`, `PLATFORM_ADMIN→all`, `PublicDTO sem document` (`doesNotExist()`), `size=200→cap100`, `PATCH status` |
| **CR-BE-16.1** | 5 Test | Unit | BE-16 | `backend/company/impl/src/test/java/.../fake/CompanyFake.java` | `fake()/fakeDTO()/fakeEntity()/fakeSaveDTO()` com `DocumentFake.cnpjValido`, `Address`, `Phone` |
| **CR-BE-16.2** | 5 Test | Unit | BE-16 | `CompanyServiceImplTest.java` | `@ExtendWith(MockitoExtension)` `@Mock` 10+ tests `when*then*` happy/409/403/400/htmlEscape/timestamps; coverage 80% |
| **CR-BE-16.3** | 5 Test | Unit | BE-16 | `CompanyDomainMapperTest.java` + `AddressJsonConverterTest.java` + `SlugUtilsTest.java` | 3+ tests cada: round-trip, null, XSS escape, slugify truncate; domain 90% |
| **CR-BE-17.1** | 5 Verify | Verification | BE-17 | `mvn clean install -Pintegration` + `fullstack-code-reviewer` + `workflow-state.json` + `brain_store` + `lsof cleanup` | 0 failures, zero 🔴, `brain_store scope=projetos`, `8080 free`, `VERIFY.md` 3 dimensões |

**Total microtasks**: 34 (CR-BE-01.1 → CR-BE-17.1). **Paralelizáveis após BE-01**: `02.1-02.3` + `03.1-03.5` em paralelo; `05.x` + `06.x` + `12.x` após `04.x`; `09.x` após `07.1`.

**Critério aceite global microtask**: `tests file ANTES de impl file` + `No TODOs` + `Layer-to-Folder` exato + `DoD` do BE pai.

---

## 8. Product-Manager Validation Mental (MoSCoW MUST)

| Requisito | MoSCoW | Validação PM |
|-----------|--------|--------------|
| `legalName/tradeName/document/slug/status/type/plan/email/address/phone` creation `POST 201` sem `slug` auto `tradeName→slug` + default `ACTIVE/BASIC` | **MUST** | ✅ Core tenant provisioning bloqueia `identity/organization/document` — sem MUST não existe tenant. Cobertura BE-04+07+10+12+14+15.1 |
| `document/slug` unique global →409 + imutáveis `PUT 400` | **MUST** | ✅ Duplicidade CNPJ = crime fiscal + quebra multi-tenancy. Coberto BE-10.3 + BE-15.1 |
| `GET/{id}`, `GET/by-slug/{slug}` 200 + 404 | **MUST** | ✅ Lookup para downstream `document` FK; by-slug URL amigável. BE-14 |
| `PUT /{id}` update `legalName/tradeName/email/address/phone` 200 + `updatedAt` | **MUST** | ✅ Evolução cadastral tenant; `slug/document` immutable protege links. BE-10.3 |
| `GET /filter` paginado `Specification` + `@Max(100) default 20` | **MUST** | ✅ Listagem admin com `N` tenants; sem pagination cap DoS. BE-09.2 + BE-14 |
| `RBAC PLATFORM_ADMIN C,R,U` + `TENANT_ADMIN/USER R own` + `401/403` | **MUST** | ✅ `A01` compliance; platform cria/lista, tenant lê próprio. BE-10+14+15.2 |
| `Auditoria createdAt/updatedAt/createdBy` server-side | **MUST** | ✅ `dateCreated` não client spoof; `createdBy` JWT sub. BE-07+10 |
| `Validação @Valid` + VOs `Document/Email/Phone/Address` + htmlEscape JSONB | **MUST** | ✅ A03 injection/XSS; Document CNPJ alfanumérico 14. BE-06.1+10.2 |
| IDOR `CompanyContext` ownership `403 cross-tenant` | **MUST** | ✅ Cross-tenant leak é **P0 defect release-blocker**. BE-09.2+10.2+15.2 (`CompanyContext` em `impl/context`) |
| `Migration V20260903001 2-step` uniques+checks+GIN | **MUST** | ✅ Schema source truth; 2-step evita legacy collision. BE-02.2 |
| `PATCH /{id}/status ACTIVE↔SUSPENDED` 200 + transição inválida 400 | **SHOULD** | ✅ Suspension bloqueia `document` downstream mas deferível; incluído BE-10.3+12.2+15.2 mas não bloqueia MVP |
| `SHOULD nullables website/description/industry/timezone/locale/maxUsers/maxStorageBytes/logoStorageId UUID puro/cellPhone` + `https://` (sem `StoragePort`) | **SHOULD** | ✅ Enriquecimento cadastral não crítico; já em DTOs BE-12 sem bloquear `POST` MUST; `logoStorageId` UUID puro sem port |
| `RateLimiter 10/min IP + 3/min user →429` | **SHOULD** (security MUST para DoS) | ✅ A04/ API4; stub `InMemory` já mitiga, Redis prod futuro. BE-11.1 |
| `Events CompanyCreated/Updated/Suspended` Outbox deferred | **SHOULD** | ✅ `identity` provisioning futuro assina `CompanyCreated`; NoOp log já rastreia. BE-05.3+10.2 |
| `DTO projeção Public/Admin` PII oculto | **MUST** (security) | ✅ API3; `document/phone` leak = LGPD violação. BE-12.3+13.1+15.2 |

> **Julgamento PM**: `MUST` estão todos no *Critical Execution Path* (BE-01→02→04→07→08→10→14→15). `SHOULD` (`PATCH status`, `quotas`, `logoStorageId`) já inclusos nos mesmos BE sem custo extra, não bloqueiam MVP se falharem. `WON'T` nesta fase: `S3/MinIO real`, `Solr reindex`, `RabbitMQ outbox`, `tenant_id auto-ref`, `BaseEntity global Instant`, frontend.

---
**Artefatos**: `.spec/backend/company-rich-registration/TASKS.md` — sdd-compiler `generate-tasks` (TDD, BDD, layer→folder) + `jira-microtask-breaker` board 34 microtasks.
**Validação**: `asserts/tasks-gate.md` 10/10 ✅ (Traceability 1:1, Metadata P0-Risk-Type, Layer-to-Folder, BDD 3× per task, TDD order teste→impl, Granularidade <2h, Mermaid acíclico sem órfãos, Consistency sem inventar macro, DoD per task, MoSCoW MUST).
**Próximo**: `developer-engineer` executa `CR-BE-01.1 → CR-BE-17.1` em loops atômicos + `fullstack-code-reviewer` por batch + `mvn verify -Pintegration` H1.

