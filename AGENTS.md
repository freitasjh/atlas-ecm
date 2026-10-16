# AGENTS.md — Atlas ECM

> ECM Platform — Enterprise Content Management | Monólito Modular | Java 21 + Spring Boot 4.1.1 + PostgreSQL LTS + Flyway + Quartz + Redis + Solr + RabbitMQ + Vue 3 shadcn-vue

## Project Identity
- **Product:** Atlas ECM — multi-tenant content platform (Tenant → Users/Groups/Departments → Document Types/Metadata → Documents/Versions/Content → Search/OCR/Workflow/Audit).
- **Core principle:** `DOCUMENT ≠ VERSION ≠ CONTENT` — version every content change. Keep domain isolated from storage/search/OCR/DB/framework.
- **Architecture decision:** start as `MONÓLITO MODULAR`, extract to services later. Avoid circular deps. External boundaries via interfaces (`ContentStorage`, `AuthenticationProvider`, search/OCR abstractions) + domain events.

## Stack (definitive — overrides any stale doc)
- **Backend:** Java 21 + Spring Boot 4.1.1 (parent BOM in `dependencies/pom.xml`), PostgreSQL LTS + Flyway, Quartz (scheduling), Redis (cache), Solr (document index/search), RabbitMQ (domain events / async processing). Domain must not couple directly to any of these — use interfaces + events.
- **Frontend:** Vue 3 + shadcn-vue + Tailwind + Pinia (see `.agents/rules/frontend-coding-standards.md`).

## Repo Layout — Monólito Modular (Bounded Contexts)

Mesma estrutura de **Medflow/TaskFlow** (consultar brain: `MEDFLOW_ARCHITECTURE.md` + `MEDFLOW_BOUNDED_CONTEXTS.md`). Cada domínio = 4 submódulos `api/impl/dbupdate/web`.

```
atlas-ecm/
├── backend/                 # Maven reactor root (pom: atlas-ecm)
│   ├── dependencies/        # BOM — Spring Boot 4.1.1 parent, Java 21
│   ├── bootstrap/           # Entrypoint: AtlasEcmApplication + application.properties + Flyway/DataSource config
│   ├── commons/
│   │   ├── api/             # BaseDomain, VOs (Document/Email/Phone/Address), exceptions, specs
│   │   └── impl/            # BaseEntity (@MappedSuperclass UUID), AbstractRepository, infra comum
│   └── {domain}/            # Bounded Context (company, identity, document, metadata, search, workflow, audit...)
│       ├── api/             # Contratos: domain, service interfaces, VOs, events, exceptions
│       ├── impl/            # JPA entities, services, repositories, adapters (Quartz/Redis/Solr/RabbitMQ)
│       ├── dbupdate/        # Flyway V{YYYYMMDD}{NNN}__desc.sql (um jar por domínio, classpath db/migration/{domain})
│       └── web/             # Controllers + DTOs + mappers
│           ├── internal/v1/ # APIs internas versionadas (atual: company/web/internal)
│           └── public/v1/   # APIs públicas quando necessário
├── .agents/rules/           # Source of truth (loaded via opencode.json `instructions`)
└── opencode.json            # Agent/plugin config
```
- **Estado atual:** `company` com `api/impl/dbupdate/web/internal` completos após `company-rich-registration` (domain rico, V20260903001, controller internal/v1 com 6 endpoints @HasPermission, `impl/context/CompanyContext` ThreadLocal + `CompanyContextFilter`). `company/impl` package corrigido para `br.com.fusionlf.ecm.company.impl.*` (typo `funcionlf` removido). `company/api` puro sem `port/*`; `address_json` JSONB mantido. `identity` com `api/impl/dbupdate/web/internal` completos após `identity-rich-user` 2026-09-04 (User global + CompanyUser membership + Role/CompanyUserRole, AuthenticationProvider Local BCrypt + JwtProvider RS256 company_id claim, invite/accept SHA256 TTL 72h, block per-tenant + block-global, login lockout 423 + rate 429, V20260903002, `*IT` MockMvc standalone 25 cobertos pelo surefire via include `**/*IT.java` no pom do módulo — replicar padrão em novos web/internal). Sem `integration-test` e sem `frontend` ainda. Run maven from `backend/`.
- **Migrations (25 aplicadas, 2026-09-27):** base `V20260903001` (company) + `V20260903002` (identity) … última `V20260927001__converge_tenant_roots.sql` (document, convergência da raiz por tenant — bug `acl-seed-tenant-no-root`). Regra do módulo: **dado derivado por tenant** (raiz `folders.code='ROOT'`, ACL padrão) precisa de backfill **e** de convergência posterior, e o **caminho de criação em runtime** precisa semear o mesmo dado. A raiz física é provida por `CompanyServiceImpl.create` na mesma transação via porta `company/api` · `TenantRootProvisioner` (impl `access-control/impl` · `TenantRootProvisionerImpl` sobre o SQL único de `RootFolderWriter`); a **ACL utilizável** é fechada quando um `COMPANY_ADMIN` do tenant fica **ATIVO** — `identity` publica o evento de domínio `TenantAdminAssigned(companyId, companyUserId, by)` por **um único helper** (`CompanyUserServiceImpl.publishTenantAdminAssignedIfNeeded`, predicado `ACTIVE` + `COMPANY_ADMIN` dentro do helper) acionado pelos **4** caminhos que produzem esse estado: `createDirect`, `createDirectMember`, `accept` (o invite grava o role link, o `accept` ativa a membership) e `update` (promoção; a união roles antigos ∪ novos decide). `access-control/impl` · `TenantAdminRootGrantListener` consome com `Propagation.MANDATORY` (a precondição é a **transação do produtor**; publicar fora de tx falha alto em vez de abrir janela split-brain), de forma síncrona, idempotente por `processed_event` (chave por `companyUserId`, então rebaixar/re-promover não regranta) chamando o `RootGrantSeeder` já existente — sem caminho de escrita de raiz novo. Invariante: **admin ativo ⇒ raiz utilizável**, com IT por caminho (`CompanyRootProvisioningIT.TC-08/11/12` + negativos `TC-10/13/14`) e `TenantAdminRootGrantTransactionIT` para o `MANDATORY`. Gate de CI: `TenantRootProvisioningGateIT` — **cobre** o tenant *depois* do provimento (criado via `CompanyService.create` ou onboardado com admin) e falha nomeando a empresa sem raiz (dump limitado a 50, contagem total exata); **não cobre** o estado pós-seed puro de um banco recém-migrado, porque o `@BeforeEach` trunca tudo — esse caso (o `atlas-demo` de `V20260911001`, vítima original do bug) é coberto por `TenantRootConvergenceMigrationIT`, que executa o **script real** do seed e depois a convergência e afirma a query do gate vazia. A raiz é **imutável** (`RootClosedIT`) — convergência é dado, nunca self-heal em runtime.
- **Package quirk (RESOLVED 2026-09-03):** `company/impl` corrigido para `br.com.fusionlf.ecm.company.impl.*` em `company-rich-registration` BE-01; typo `funcionlf` removido. Verificar imports usam `fusionlf`.
- **Ordem Maven:** `dependencies → commons → {domain}-api → {domain}-impl → {domain}-dbupdate → {domain}-web → bootstrap` (bootstrap agrega tudo; ver Medflow `dependencies → bootstrap → {domain}-web → {domain}-impl → {domain}-api`).

## Commands (run from `backend/`)
```bash
./mvnw clean install              # full build (flatten + compile)
./mvnw test                       # unit tests only (Surefire: **/*Test*.java)
./mvnw verify -Pintegration       # integration via Failsafe (includes **/IntegrationSuite.java, excludes **/*IT.java directly)
./mvnw test -pl commons/api -am   # single module
./mvnw spring-boot:run -pl bootstrap  # run app (spring.application.name=atlas-ecm)
./mvnw clean install -pl company/impl -am -DskipTests  # fast module build
```
- **Java/Maven:** Zulu 21.0.8, Maven 3.9.10. `spring.jpa.hibernate.ddl-auto=none` — Flyway owns schema.
- **DB/Migrations:** `V{YYYYMMDD}{NNN}__desc.sql` in each domain's `dbupdate` (not yet present in all modules) — Flyway config in `bootstrap`. Never edit applied migrations.

## Agent Workflow (non-negotiable)
- `opencode.json` roles: **orchestrator = primary, no write/edit** — never code directly. Delegate to `developer-engineer` via `task` tool. `fullstack-code-reviewer` after every batch.
- **SDD mandatory** for features/bugfixes: `SPEC → PLAN → TASKS → implement (TDD) → review → verify` — see `.agents/rules/workflow-rules.md` + `sdd-workflow-standard.md` + `harness-continuous.md` (takes precedence).
- **Before coding:** `brain_search` for context; after decisions: `brain_store` (scope `projetos` for project-specific, `global` for stack rules). Check `workflow-state.json` before any dev.
- **Harness gate:** `mvn clean install -Dintegration.test.skip=false -Pintegration` + `fullstack-code-reviewer` (zero 🔴) + Brain + process cleanup before declaring phase done. See `.agents/rules/harness-continuous.md` H1-H6.

## Architecture & Multi-tenancy Rules
- **Bounded contexts (planned):** identity, tenant/company, organization, access-control, document, metadata, storage, search, processing/OCR, workflow, audit, notification. Keep deps acyclic; `commons` is the only shared kernel.
- **Multi-tenancy:** every corporate resource carries `tenant_id` (Company/Document/Folder/Group/etc.). Tenant context resolved centrally — do not scatter `tenant_id` logic in controllers. Data of one tenant never accessible by another.
- **Identity model:** `USER` (global) ↔ `TENANT_USER` (membership) + `TENANT_USER_ROLE` → `ROLE`. Distinguish `PLATFORM_ADMIN` vs `TENANT_ADMIN`. Support future multi-tenant user, invite/block flows.
- **Auth:** abstract `AuthenticationProvider` (start local, future OAuth2/OIDC/LDAP/SSO). JWT RS256/ES256, validate `iss/aud/exp/alg`.
- **Access control:** separate `ROLE` (platform capability) from `RESOURCE PERMISSION` (READ/DOWNLOAD/EDIT/DELETE/etc. on document). Support assignment to USER/GROUP/DEPARTMENT/ROLE + inheritance with break-inheritance — avoid N+1/per-request full recomputation.
- **Flow guards:** every file operation checks `Authenticated User → Current Tenant → Resource Permission → Allow/Deny`.

## Coding Standards (enforced)
- **No Lombok, no field `@Autowired`, no Undertow** — constructor injection, manual getters/setters/constructors, Tomcat only. See `.agents/rules/backend-coding-standards.md`.
- **Modules:** `api/` = domain (BaseDomain extends, VOs, services, converters, specs, exceptions); `impl/` = JPA (`BaseEntity` with `@MappedSuperclass`, UUID `@GeneratedValue`, `createAt/updateAt`) + `AbstractRepository` + `*ServiceImpl`; `web/` = `@RestController` + DTOs/mappers. Each enum in its own file.
- **Domain purity:** no business rules in controllers, no domain coupling to DB/web/storage/search/broker. Interfaces at external boundaries; domain events for decoupling (future RabbitMQ/Kafka). Quartz/Redis/Solr/RabbitMQ behind interfaces — never import client libs in `api/` modules.
- **Security:** `@HasPermission` on endpoints, `@Valid` on all input DTOs, JPQL parameterized (no string concat), no secrets in code/logs/URLs, `server.error.include-stacktrace=never` prod. Full checklist in `.agents/rules/security-standard.md`.
- **Frontend:** Vue 3 + shadcn-vue + TypeScript, i18n mandatory. See `.agents/rules/frontend-coding-standards.md`.

## Testing
- **Unit:** JUnit 5 + Mockito + AssertJ, `*ServiceImpl` coverage target 80% service / 90% domain, fakes in `fake/`, no `@SpringBootTest`/`@WebMvcTest`/H2. See `.agents/rules/backend-unit-tests.md`.
- **Integration:** Testcontainers PostgreSQL 16-alpine, `*IT.java` in `integration-test/` (when created), `WebIntegrationTest` base, `DatabaseCleaner.reset()` not `deleteAll()`. See `.agents/rules/backend-integration-tests.md`.
- **SDD requires** both layers for every controller/service change.

## Gotchas
- `opencode.json` loads `.agents/rules/*.md` as instructions — edits there affect agent behavior immediately. Plugins `harness-validator.js` + `hitl-guardrail.js` gate completion.
- Parent POM uses `${revision}` (CI-friendly) + flatten-maven-plugin — don't hardcode version.
- `bootstrap` aggregates only `commons`, `identity-api`, `company-api` currently — add new contexts explicitly there.
- Docs vs code drift: trust `pom.xml`/`opencode.json`/source over prose when they conflict.

- **Raiz colaborativa e área pessoal (ADR-024 / ADR-022 rev.3, 2026-10-15):** toda pasta-raiz de tenant tem baseline `EVERYONE` WRITE **node-local** (membro lê e cria pasta na raiz; **nunca** MANAGE, que segue só admin) e **não** propaga ao conteúdo (READ de conteúdo por grant explícito). "Meus Documentos" é a área pessoal por usuário (owner), provisionada na transação do onboarding e **não-compartilhável** (veto server-side cobre usuário, grupo e EVERYONE).
