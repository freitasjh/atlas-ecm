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
- **Estado atual:** `company` com `api/impl/dbupdate/web/internal` completos após `company-rich-registration` (domain rico, V20260903001, controller internal/v1 com 6 endpoints @HasPermission, `impl/context/CompanyContext` ThreadLocal + `CompanyContextFilter`). `company/impl` package corrigido para `br.com.fusionlf.ecm.company.impl.*` (typo `funcionlf` removido). `company/api` puro sem `port/*`; `address_json` JSONB mantido. `identity` com `api/impl/dbupdate/web/internal` completos após `identity-rich-user` 2026-09-04 (User global + CompanyUser membership + Role/CompanyUserRole, AuthenticationProvider Local BCrypt + JwtProvider RS256 company_id claim, invite/accept SHA256 TTL 72h, block per-tenant + block-global, login lockout 423 + rate 429, V20260903002 — **sem IT no módulo**: `find backend/identity -name '*IT.java' | wc -l` ⇒ **0** (há **23** `*Test.java`). O `<include>**/*IT.java</include>` que os módulos `web/internal` (e `registration/web`) colocam no Surefire **não tem efeito** — o `<excludes>**/*IT.java</excludes>` do reactor (`backend/pom.xml`) vence (confirmado no `effective-pom`: o `<includes>` do módulo é herdado **junto** com o `<excludes>` do reactor), e os ITs rodam pelo **Failsafe** no `bootstrap` (ver § Testing). **Não replicar esse include** em novos `web/internal`). Estado real (re-baseline 2026-10-22, FU-ROADMAP-05): **não existe** módulo `integration-test/` — os testes de integração vivem em `backend/bootstrap/src/test/java/**/*IT.java` (**110** classes) e `backend/metadata/web/internal/src/test/java/**/*IT.java` (**1** classe) — **111** no total (re-baseline 2026-11-18: **110 bootstrap + 1 metadata/web/internal**; proveniência: `.spec/prd/atlas-ecm-beta/REBASELINE-2026-11-18.md`; histórico 2026-10-31: C-03 +4 ITs — MetadataFieldTypeIT, MetadataValidationIT, MetadataDefinitionTenantIT, MetadataLookupUnavailableIT) (base `AbstractIT`, Testcontainers PostgreSQL; **rodam pelo Failsafe dentro de `mvn clean install`** — binding padrão do lifecycle `jar`; o Surefire apenas os **exclui da fase unitária**; **exige Docker**; `-Pintegration` é **no-op**); e o **frontend existe**: `frontend/` com Vue 3 + shadcn-vue (`frontend/src/modules` com **37** arquivos `.vue`; **49** no `frontend/src` inteiro). Contagens conferíveis por `find backend -name '*IT.java' -path '*/src/test/*' | wc -l` e `find frontend/src/modules -name '*.vue' | wc -l`. Run maven from `backend/`. C-08: `platform` com `api/impl/dbupdate` (sem `web`) após C-08; `domain_event_outbox` em `db/migration/platform` (`V20261203001`); `AsyncDomainEventPublisher` é porta separada do `DomainEventPublisher` in-process; nenhum listener síncrono existente foi migrado; ITs de outbox vivem em `bootstrap/src/test/java/**/it/platform/` e rodam no Failsafe dentro de `mvn clean install`.
C-09 adiciona document_lock em db/migration/document
(V20261216001), agregado separado de documents; guard de lock centralizado no
DocumentVersionServiceImpl bloqueia todas as criacoes de versao com lock ativo; check-in
cria versao e remove lock na mesma transacao; force-unlock exige MANAGE e auditoria via
outbox (quatro eventos com aggregateType DOCUMENT); TTL padrao 480 min configuravel por
atlas.document.lock-ttl-minutes; DocumentLockIT vive em bootstrap/src/test/java/**
/it/document/ e roda no Failsafe dentro de mvn clean install. PermissionLevel.WRITE,
nunca EDIT.
C-10 (ADR-001) adiciona o modulo `audit` com `api/impl/dbupdate/web` e a tabela
`audit_event` (migration `V20261217001__create_audit_event.sql`, 8a Flyway location
`classpath:db/migration/audit`): trilha global append-only com imutabilidade em duas
camadas (trigger P0001 + REVOKE 42501), retencao de 7 anos por CHECK e details JSONB
anti-PII. `acl_audit_*` congelada e intocada. Cobertura de escrita/download e consulta
`AUDIT_READ` sao do ADR-002 do mesmo ciclo.
C-10 (ADR-002) fecha a cobertura: porta `AuditRecorder` fail-closed chamada nos servicos
de escrita persistidos (52 endpoints, denominador = operacao persistida; excecoes nomeadas
`logout`/login -> C-20), download 200 auditado em tx curta (304=0, falha nao entrega bytes),
`AUDIT_READ` como 28o codigo do `PermissionCatalog` (tenant-admin concede) e consulta
`GET /internal/audit/events` paginada anti-oraculo. Guard `DocumentLockScopeTest` atualizado
(R3: porta audit/api permitida no document; DDL propria proibida).
C-11 (ADR-001) adiciona retencao por tipo documental com fallback global
(escopos GLOBAL/TENANT/TYPE, precedencia TYPE > TENANT > GLOBAL), legal_hold
e purge auditado em lotes no modulo `audit` (migration
`V20261218001__create_retention_purge.sql`): tabelas `retention_policy`,
`legal_hold` e `retention_purge_run` (run commitado antes da janela, em tx
propria); purge da trilha `audit_event` so pelas funcoes guardadas
`purge_audit_event_batch`/`erase_audit_client_ip_batch` (SECURITY DEFINER,
predicado dentro da funcao, dono DBA via passo obrigatorio de deploy) dentro
da janela auditada por lote (DISABLE/ENABLE TRIGGER; rollback restaura
linhas+trigger e o run e marcado FAILED em tx nova). Piso de 7 anos
inegociavel: politica so bloqueia/estende a trilha e so encurta
documents/lixeira. Ordem binarios -> documents -> acl_audit_* -> audit_event;
`acl_audit_*` segue sem trigger novo (divida DV-4). Codigo novo
`RETENTION_PURGE` (29o do PermissionCatalog) protege o endpoint manual de
confirmacao dupla; scheduler `@Scheduled` dry-run default. Anonimizacao
LGPD/tombstone/`client_ip` e do ADR-002 do mesmo ciclo.
- **Migrations (38 aplicadas, re-baseline 2026-11-18 — proveniência: `.spec/prd/atlas-ecm-beta/REBASELINE-2026-11-18.md`; antes 35 em 2026-10-31):** base `V20260903001` (company) + `V20260903002` (identity) … última `V20261117001__create_gin_index_metadata.sql` (document, índice GIN de metadados — ciclo C-05a; +`V20261111001__metadata_schema_version_and_inheritance.sql` e +`V20261111002__document_version_schema_version.sql` desde o re-baseline de 2026-10-31). Convergência da raiz por tenant (`V20260927001`) permanece; +10 migrations desde o re-baseline de 2026-09-27 (folder-management, access-control, document, metadata). Regra do módulo: **dado derivado por tenant** (raiz `folders.code='ROOT'`, ACL padrão) precisa de backfill **e** de convergência posterior, e o **caminho de criação em runtime** precisa semear o mesmo dado. A raiz física é provida por `CompanyServiceImpl.create` na mesma transação via porta `company/api` · `TenantRootProvisioner` (impl `access-control/impl` · `TenantRootProvisionerImpl` sobre o SQL único de `RootFolderWriter`); a **ACL utilizável** é fechada quando um `COMPANY_ADMIN` do tenant fica **ATIVO** — `identity` publica o evento de domínio `TenantAdminAssigned(companyId, companyUserId, by)` por **um único helper** (`CompanyUserServiceImpl.publishTenantAdminAssignedIfNeeded`, predicado `ACTIVE` + `COMPANY_ADMIN` dentro do helper) acionado pelos **4** caminhos que produzem esse estado: `createDirect`, `createDirectMember`, `accept` (o invite grava o role link, o `accept` ativa a membership) e `update` (promoção; a união roles antigos ∪ novos decide). `access-control/impl` · `TenantAdminRootGrantListener` consome com `Propagation.MANDATORY` (a precondição é a **transação do produtor**; publicar fora de tx falha alto em vez de abrir janela split-brain), de forma síncrona, idempotente por `processed_event` (chave por `companyUserId`, então rebaixar/re-promover não regranta) chamando o `RootGrantSeeder` já existente — sem caminho de escrita de raiz novo. Invariante: **admin ativo ⇒ raiz utilizável**, com IT por caminho (`CompanyRootProvisioningIT.TC-08/11/12` + negativos `TC-10/13/14`) e `TenantAdminRootGrantTransactionIT` para o `MANDATORY`. Gate de CI: `TenantRootProvisioningGateIT` — **cobre** o tenant *depois* do provimento (criado via `CompanyService.create` ou onboardado com admin) e falha nomeando a empresa sem raiz (dump limitado a 50, contagem total exata); **não cobre** o estado pós-seed puro de um banco recém-migrado, porque o `@BeforeEach` trunca tudo — esse caso (o `atlas-demo` de `V20260911001`, vítima original do bug) é coberto por `TenantRootConvergenceMigrationIT`, que executa o **script real** do seed e depois a convergência e afirma a query do gate vazia. A raiz é **imutável** (`RootClosedIT`) — convergência é dado, nunca self-heal em runtime.
- **Atualização C-08 (migrations):** o stmt acima é o re-baseline de 2026-11-18; o estado atual é **44 migrations**, com `V20261123001__document_version_kind.sql` (C-06), `V20261203001__create_domain_event_outbox.sql` (C-08) e `V20261216001__create_document_lock.sql` (C-09) como acréscimos, acrescido de `V20261217001__create_audit_event.sql` (C-10/ADR-001, dominio audit), de `V20261218001__create_retention_purge.sql` (C-11/ADR-001, dominio audit — 3 tabelas de retenção + 2 funções guardadas) e de `V20261218002__app_user_erased_status.sql` (C-11/ADR-002, dominio identity — CHECK `ck_app_user_status` com `ERASED`). A migration terminal em `application.properties`/smoke passa a `v20261218002`.
- **C-11 (ADR-002)** fecha a anonimização LGPD: tombstone in-place de `app_user` (email `erased+<uuid>@removed.invalid`, username NULL, name `[titular removido]`, password_hash NULL, status `ERASED` + enum + guardas anti-ressurreição login/accept/createDirect), trilha `audit_event`/`acl_audit_*` intacta (UUIDs viram pseudônimos órfãos) com `client_ip` zerado só pela segunda função guardada dentro da janela do ADR-001, `USER_ERASE` como 30o codigo do `PermissionCatalog` (`PLATFORM_ADMIN`-only, tenant-admin 403) e confirmação dupla com hash das contagens em `retention_purge_run` (a linha do run é a trilha da operação — zero literais `AuditAction` novos). `LgpdErasureIT` prova contagem idêntica, predicado duplo de IP e anti-ressurreição.
- **Package quirk (RESOLVED 2026-09-03):** `company/impl` corrigido para `br.com.fusionlf.ecm.company.impl.*` em `company-rich-registration` BE-01; typo `funcionlf` removido. Verificar imports usam `fusionlf`.
- **Ordem Maven:** `dependencies → commons → {domain}-api → {domain}-impl → {domain}-dbupdate → {domain}-web → bootstrap` (bootstrap agrega tudo; ver Medflow `dependencies → bootstrap → {domain}-web → {domain}-impl → {domain}-api`).

## Commands (run from `backend/`)
```bash
./mvnw clean install              # full build (flatten + compile) + camada de integração (Failsafe: **/*IT.java, binding padrão do lifecycle jar)
./mvnw test                       # unit tests only (Surefire: **/*Test*.java; exclui **/*IT.java)
./mvnw verify                     # integration via Failsafe (**/*IT.java) — o profile `integration` é NO-OP (o Failsafe já roda no `install`)
./mvnw test -pl commons/api -am   # single module
./mvnw spring-boot:run -pl bootstrap  # run app (spring.application.name=atlas-ecm)
./mvnw clean install -pl company/impl -am -DskipTests  # fast module build
```
- **Java/Maven:** Zulu 21.0.8, Maven 3.9.10. `spring.jpa.hibernate.ddl-auto=none` — Flyway owns schema.
- **DB/Migrations:** `V{YYYYMMDD}{NNN}__desc.sql` in each domain's `dbupdate` (not yet present in all modules) — Flyway config in `bootstrap`. Never edit applied migrations.

## Agent Workflow (non-negotiable)
- `opencode.json` roles: **orchestrator = primary, no write/edit** — never code directly. Delegate to `developer-engineer` via `task` tool. `fullstack-code-reviewer` after every batch.
- **SDD mandatory** for features/bugfixes: `SPEC → PLAN → TASKS → implement (TDD) → review → verify` — see `.agents/rules/workflow-rules.md` + `sdd-workflow-standard.md` (takes precedence; o antigo `harness-continuous.md` foi fundido em `workflow-rules.md` §5).
- **Before coding:** `brain_search` for context; after decisions: `brain_store` (scope `projetos` for project-specific, `global` for stack rules). Check `workflow-state.json` before any dev.
- **Harness gate:** `fullstack-code-reviewer` (zero 🔴) + Brain + process cleanup before declaring phase done. See `.agents/rules/workflow-rules.md` §5 (H1-H7).
  - **Comandos:** o canônico vem de `harness.config.json` (`commands.suiteFull`), **não** de prosa. Estado real: `mvn clean install` no reactor (`backend/`) — o Surefire **exclui** `**/*IT.java` da fase unitária, mas o **Failsafe roda a camada de integração dentro do mesmo comando** (**110** classes `*IT` do `bootstrap`, **886** testes medidos — re-baseline 2026-11-18, proveniência: `.spec/archive/20261117-c-05a-gin-index/VERIFY.md e workflow-state.json:6051`; antes **104** classes/**838** testes — `ls backend/bootstrap/target/failsafe-reports/*.txt | wc -l` e o sumário do Failsafe no log do build; binding padrão do lifecycle `jar`; `bootstrap/pom.xml` declara o plugin e **não** define `<skipITs>`). **Precondições**: **Docker** (Testcontainers PostgreSQL 16 — sem Docker o comando **falha**) e **JDK 21**.
  - **`-Pintegration` / `-Dintegration.test.skip=false` são NO-OP**: a propriedade `integration.test.skip` só é consumida **dentro** do profile `integration`, e o profile fixa `skipITs=false`, que já é o default. **Exceção medida (1 classe):** `DocumentTypeSecurityIT` (`metadata/web/internal`) só roda com `-Pintegration` — aquele módulo não declara o plugin Failsafe. Dívida em `.spec/tech-debts/integration-test-skip-switch/TASKS.md`.
  - **CI versionada em `.github/workflows/ci.yml`** (frontend: 934 testes + build; backend: `mvn clean install` com JDK 21 e Docker): nenhum check de static analysis nem pre-commit roda aqui — o trailer `Harness-Gate-Change` é **convenção**, não mecanismo. **Selo não publicado** (`HARNESS_SEAL_JSON` ausente): a contraprova do gate nega por `empty-seal` até o operador publicar o selo. Detalhe em `.agents/rules/harness-config.md` § "Camada de integração" e § "Estado do selo".
  - **JDK:** o build exige **JDK 21** (`maven-enforcer-plugin` com `requireJavaVersion [21,22)` no reactor + `.sdkmanrc` na raiz). O `java` do PATH nesta máquina é **25** — com ele o build **falha de propósito**. Use `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu` (ou `sdk env`).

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
- **Integration:** Testcontainers PostgreSQL 16-alpine, `*IT.java` sob `backend/bootstrap/src/test/java/` (e `backend/metadata/web/internal/src/test/java/`) — o módulo `integration-test/` **não existe** neste repo; base `AbstractIT`, `DatabaseCleaner.reset()` not `deleteAll()`. **Rodam pelo Failsafe dentro de `mvn clean install`** (binding padrão do lifecycle `jar`; `bootstrap/pom.xml` declara o plugin e **não** define `<skipITs>`) — o Surefire apenas os **exclui da fase unitária** (`backend/pom.xml`). **Exige Docker**; `-Pintegration` / `-Dintegration.test.skip=false` são **no-op** fora do profile `integration` (exceção: `DocumentTypeSecurityIT`, em `metadata/web/internal`, só roda com `-Pintegration`). See `.agents/rules/backend-integration-tests.md`.
- **SDD requires** both layers for every controller/service change.

## Gotchas
- `opencode.json` loads `.agents/rules/*.md` as instructions — edits there affect agent behavior immediately. Plugins `harness-validator.js` + `hitl-guardrail.js` gate completion.
- Parent POM uses `${revision}` (CI-friendly) + flatten-maven-plugin — don't hardcode version.
- `bootstrap` aggregates only `commons`, `identity-api`, `company-api` currently — add new contexts explicitly there.
- Docs vs code drift: trust `pom.xml`/`opencode.json`/source over prose when they conflict.

- **Raiz colaborativa e área pessoal (ADR-024 / ADR-022 rev.3, 2026-10-15):** toda pasta-raiz de tenant tem baseline `EVERYONE` WRITE **node-local** (membro lê e cria pasta na raiz; **nunca** MANAGE, que segue só admin) e **não** propaga ao conteúdo (READ de conteúdo por grant explícito). "Meus Documentos" é a área pessoal por usuário (owner), provisionada na transação do onboarding e **não-compartilhável** (veto server-side cobre usuário, grupo e EVERYONE).
<!-- harness:v2:start -->
## Harness v2 — seção gerenciada

Esta seção é gerada pelo harness. Edições são preservadas: divergência é reportada com WARN, nunca reescrita.
PRÓPRIOS: .agents/rules/project-*.md e tokens/*.json. ANEXADOS: AGENTS.md e DESIGN.md.
<!-- harness:v2:end -->
