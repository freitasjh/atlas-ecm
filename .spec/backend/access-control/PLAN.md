# Implementation Plan — E1 `access-control` (ACL de nó + enforcement L1)

> **ID**: `ecm-acl-access-control` · **Épico**: E1
> **Fonte**: `.spec/backend/access-control/SPEC.md` (913l, **fonte da verdade**; §13 fases, §10 migrations, §11 testes) + `.spec/backend/access-control/PROPOSAL.md` + ratificações `R6/R7/D-S1..D-S5` (2026-09-16, SPEC §15)
> **Status**: `Fase 2 — PLAN` (sem código `src` nesta fase)
> **Releases**: **A = L1** (corrige G-19; MEMBER read-only) · **B = L2** atrás de `atlas.acl.enforcement.enabled` (default `false`)
> **Convenções**: sem Lombok · sem field `@Autowired` · sem MapStruct · sem `@WebMvcTest` · sem H2 · sem `standaloneSetup` (ITs migrados) · sem `deleteAll()` (`DatabaseCleaner.reset()`) · sem Vuetify/PrimeVue · services usam `http` de `@/lib/axios` (nunca axios direto em componente) · i18n zero literal · `maxPageSize=100`

---

## 1. Sumário executivo

### 1.1 Objetivo

Entregar o BC **`access-control`** com ACL de nó (`node_grant`: USER → `company_user`, GROUP → `organization_group`, EVERYONE escopado ao tenant), níveis cumulativos 1..4 (`READ<WRITE<DELETE<MANAGE`), resolução por maior privilégio com herança e break-inheritance, e **enforcement real em 2 camadas**:

- **L1** — `@HasPermission` confrontado contra as roles do principal via `PermissionCatalog` (corrige **G-19**: hoje `PermissionInterceptor` só checa `isAuthenticated()`).
- **L2** — node gate `require(subject, node, minimum)` + resolução por `folders.path`; **sem bypass de plataforma (ADR-015)**: `PLATFORM_*` **não** acessa conteúdo de empresa cliente (404 uniforme) e opera em `atlas-platform` por ACL normal (vínculo + L1 + L2); fail-closed em code desconhecido.

### 1.2 Escopo (entra)

| # | Entrega |
|---|---------|
| 1 | BC `access-control/{api,impl,dbupdate,web}` + tabela `node_grant` (`V20260912001`) |
| 2 | Resolução pura (`NodePermissionResolver`) + `NodePermissionService` (`resolve`/`resolveBatch`/`effective`/`effectiveBatch`/`has`/`require`) |
| 3 | APIs internas de grants (P1–P8: GET/PUT/DELETE permissions + PUT inheritance) para folders e documents |
| 4 | `inherit_permissions` em `folders`/`documents` (`V20260912002`) + break-inheritance com dupla validação |
| 5 | **L1 real**: `PermissionCatalog` (25 codes × 4 roles, 2 estágios A/B) + avaliador no `PermissionInterceptor` |
| 6 | Integração `document`: `require`, auto-grant do criador, move-reset anti-TOCTOU, `effectiveBatch` nas listagens, RF14 |
| 7 | Backfill na root (`V20260912006`: EVERYONE→READ + COMPANY_ADMIN→MANAGE + fallback criador) + `RootGrantSeeder` |
| 8 | Revogação em massa por evento (`MemberRemoved` existente — publicado por **`GroupMemberServiceImpl`** — + `GroupDeleted` **novo**) |
| 9 | Frontend: `AclPanel`, `UserRoleModal`, `AccessDeniedView`, `RequestAccessModal`, `usePermissionGate`, i18n `acl.*`/`roles.*`/`accessDenied.*` |
| 10 | Migração dos **14** ITs legados de `MockMvcBuilders.standaloneSetup` → `@SpringBootTest` (pré-requisito da cobertura L1) |
| 11 | **Entrega de eventos in-process** (`ApplicationEventPublisher` + `@EventListener`) substituindo os `Noop*EventPublisher` de organization/document/metadata (A2) |
| 12 | **Idempotência persistida** de consumidores de evento via `processed_event` (`V20260912007`) — reentrega = no-op (A3) |
| 13 | **Hardening do Swagger/OpenAPI** fora de `dev` (fecha **TD-ACL-P1-01**/G-01 no E1) e **purga de `node_grant` órfão** (contrato para o E8) |
| 14 | **Isolamento da plataforma (ADR-015 / BE-42..BE-45)**: remoção dos 9 bypasses de conteúdo (document+organization) + 3 pontos correlatos (metadata/identity) + guard central de tenancy (`@TenantScoped`) + seed de demo corrigido (`V20260912008`) |

### 1.3 Não-objetivos (fora)

DENY explícito (pós-Beta) · ABAC/property-level (Beta+1) · audit trail em tabela (**E9**) · cache de ACL (sem cache no MVP) · lixeira restore/purge (**E8** consome o gate) · check-out/lock (**E4**) · quota/CORS/headers (**E10**) · departamento como sujeito (BC inexistente) · `/me/permissions` dedicado (rejeitado — D10/R2).

### 1.4 Releases

| Release | Conteúdo | Flag | Critério de saída |
|---------|----------|------|-------------------|
| **A — L1** | F0, F1, F2 + F5 (contrato: FE-01/FE-02 mockados + **FE-03** entregue) | `atlas.acl.enforcement.enabled=false` (L2 compilado, desligado) | `L1EnforcementIT` verde (25 codes + varredura estática), `node_grant` migrado, Swagger fechado (`SwaggerAccessIT`) e **FE-03 em produção** (papéis + 403 com UX); **MEMBER sem nenhum code de escrita** (§7.1 estágio A) → **incremento I1** |
| **B — L2** | F3, F4, F6 + F5 (integração real FE-01/FE-02/FE-04) | `atlas.acl.enforcement.enabled=true` | backfill + `RootGrantSeeder` + auto-grant + helper IT verdes; `NodePermissionIT`/**`DocumentPermissionIT` (BE-36)** verdes; E2E H3 verde |

---

## 2. Fases F0–F6 (herdadas da SPEC §13, com entregáveis de execução)

### F0 — Scaffold + Plumbing (Release A)

- **Objetivo**: existir o BC compilável, a tabela `node_grant`, o `company_user_id` no contexto, os eventos/query de `organization` **entregues de fato**, e o **harness de IT real** (pré-requisito de L1).
- **Entregáveis**:
  - 4 poms `backend/access-control/{api,impl,dbupdate,web}/pom.xml`; `backend/pom.xml` += `<module>access-control</module>`; `bootstrap/pom.xml` += 4 deps (`atlas-ecm-access-control-{api,impl,dbupdate,web-internal}`).
  - `application.properties` += 6ª location `classpath:db/migration/access-control` (após `document` — o backfill de F3 lê `folders`).
  - `V20260912001__create_access_control.sql` (§4.3 da SPEC: tabela + 2 CHECKs + 4 FKs + 3 índices únicos parciais + 3 índices de consulta) em `access-control/dbupdate/src/main/resources/db/migration/access-control/`.
  - `access-control/api` base de persistência: `ResourceType`, `SubjectType`, `PermissionLevel`, `NodeGrant` (+ `NodeGrantConverter.of()`).
  - `access-control/impl`: `NodeGrantEntity` + `NodeGrantRepository` (`AbstractRepository`).
  - `CompanyContext` += `CURRENT_COMPANY_USER_ID` (+ sobrecarga `set(companyId,userId,companyUserId,roles)` retrocompatível) + `CompanyContextFilter` lendo `company_user_id` (claim já presente em `AuthenticatedPrincipal.getClaim("company_user_id")`); **estender** os testes já existentes `CompanyContextTest`/`CompanyContextFilterTest` (não criar novos) + teste anti-vazamento `clear()` (RR-06/TD-ACL-P3-01).
  - **Entrega de eventos (A2)**: `BE-37` substitui os `Noop*EventPublisher` (organization/document/metadata) por adapters `ApplicationEventPublisher` + `@EventListener`; contrato cobre `GroupDeleted`, `MemberRemoved`/`MemberAdded` (`GroupMemberServiceImpl`) e `NodeGrantsReset` (access-control). Sem isso a revogação por evento é decorativa.
  - **Harness sem Docker no `mvn test` (A7)**: `BE-38` remove `**/*IT.java` do Surefire do `bootstrap` e move os ITs para Failsafe/`-Pintegration`.
  - `organization/api`: evento `GroupDeleted` + publish em `GroupServiceImpl.delete`; `GroupMembershipQuery` (só status `ACTIVE`) + impl em `organization/impl` (query nova em `GroupMemberRepository`).
  - `SchemaAlignmentTest` += `NodeGrantEntity`/`node_grant` (`BE-07`; pins de `inherit_permissions` vão com a migration em F3 — ver §9).
  - Harness de IT: `bootstrap/src/test/.../it/{AbstractIT,DatabaseCleaner,TestAuthHelper/TestJwtHelper,JwtTestHelper}` + `application-it.properties` + `testcontainers` (PostgreSQL 16-alpine) no `bootstrap/pom.xml` (`BE-08a` deps/profile/`AbstractIT`/`HarnessSmokeIT` — absorve o antigo spike **S-01**; `BE-08b` cleaner/auth helper).
  - Migração dos **14** ITs `standaloneSetup` → `@SpringBootTest` + `DatabaseCleaner.reset()` + `TestAuthHelper` (paths exatos em TASKS).
- **Arquivos/módulos**: `access-control/*` (novo), `commons/impl`, `organization/{api,impl}`, `document/impl`/`metadata/impl` (event adapters), `backend/pom.xml`, `bootstrap/pom.xml`, `bootstrap/src/main/resources/application.properties`, `bootstrap/src/test/**`, 14 arquivos `*IT.java` (origem em TASKS).
- **Dependências**: — (sem spikes; a incerteza de Testcontainers foi absorvida em BE-08a).
- **Risco**: 🔴 (harness de IT + 14 migrações podem quebrar a suíte em bloco; entrega de evento muda beans). **Mitigação**: harness + 1 IT piloto antes de migrar os 13 restantes; suíte completa ao fim de cada grupo de domínio; `BE-37` com teste de listener.
- **Paralelismo**: BE-03/BE-04 (api+entity) ∥ BE-05/BE-06 (context/eventos) ∥ BE-37/BE-38 (plumbing) ∥ BE-08a (harness) — todos bloqueados por BE-01.
- **Critério de saída (DoD)**: `mvn clean install -Dintegration.test.skip=false -Pintegration` verde com o harness novo; `mvn test` verde **sem Docker**; `SchemaAlignmentTest` verde; `node_grant` presente; `companyUserId` populado no request; nenhum IT em `standaloneSetup`; evento de teste entregue ao `@EventListener`.

### ISO — Isolamento da plataforma (ADR-015, Release A) — **antes de F1∥F2**

- **Objetivo**: fechar o **furo cross-tenant real 🔴** (token de `atlas-platform` + role `PLATFORM_ADMIN` + `findById`/`load` **sem filtro de empresa** → leitura/escrita de conteúdo de cliente) e criar o guard central que impede regressão por rota nova. Revoga a cláusula de bypass do ADR-012/ADR-013 (RN-07 reescrita).
- **Entregáveis**:
  - **BE-42** — remover 5 bypasses de conteúdo em `document`: `DocumentServiceImpl:310` (`loadActive`), `:388` (`requireParentFolder`), `DocumentVersionServiceImpl:318`, `FolderServiceImpl:345` (`doMove`), `:446` (`loadFolder`) → consulta **sempre** filtrada por `companyId` → **404 uniforme**.
  - **BE-43** — remover 4 pontos em `organization`: `GroupServiceImpl:301` (`loadScoped`), `:325` (`enforceOwnership`), **`:330`** (remove o papel morto `TENANT_ADMIN` **e** o `PLATFORM_ADMIN`; manter `COMPANY_ADMIN`), `GroupMemberServiceImpl:184` → 404 uniforme.
  - **BE-44** — `metadata` + `identity`: `DocumentTypeServiceImpl:292`; `CompanyUserServiceImpl:565` (`checkTenantAccess`) e `:575` (`resolveEffectiveCompanyId`) sem early-return de plataforma; `CompanyUserController:143` → **exigir `companyId` sempre** (sem contexto → 404) + **primeiro `COMPANY_ADMIN`** de empresa sem admin (onboarding) e negar o resto; `AuthServiceImpl` (login global) → sem `company_id`, carregar **somente papéis `PLATFORM_*`**; **seed de demo** (migration idempotente `V20260912008`, ver §4).
  - **BE-45** — guard central: `@TenantScoped` (`commons/api`), `TenantResolver`/`CompanyContextTenantResolver` (`commons/impl`), `TenantContextInterceptor` (`security/impl`, registrado **após** `PermissionInterceptor` no `WebMvcConfig`, rota marcada sem contexto → **404**, `return false`), `TenantResourceNotFoundException` (404, `commons/impl`), `TenantScopedRouteSweepIT` (toda rota `/internal/**` `@TenantScoped` ou em allowlist explícita — senão **falha o build**).
- **Arquivos**: `document/impl/.../service/{Document,DocumentVersion,Folder}ServiceImpl.java`; `organization/impl/.../service/{GroupServiceImpl,GroupMemberServiceImpl}.java`; `metadata/impl/.../service/DocumentTypeServiceImpl.java`; `identity/impl/.../service/{CompanyUserServiceImpl,AuthServiceImpl}.java` + `identity/web/internal/.../controller/CompanyUserController.java`; `identity/dbupdate/.../V20260912008__strict_platform_isolation_demo_seed.sql`; `commons/api/.../commons/api/tenant/{TenantScoped,TenantResolver}.java`; `commons/impl/.../impl/{context/CompanyContextTenantResolver,exception/TenantResourceNotFoundException}.java`; `security/impl/.../interceptor/TenantContextInterceptor.java` + `.../config/WebMvcConfig.java`; `bootstrap/src/test/.../it/{PlatformAdminContentAccessIT,TenantContextInterceptorIT,TenantScopedRouteSweepIT}.java`.
- **Dependências**: F0 (**BE-05** contexto `companyUserId`, **BE-08b** harness, **BE-38** Failsafe) — nenhuma dependência de F1/F2/F3.
- **Risco**: 🔴 (furo de segurança real; remover bypass altera asserções de units/ITs que logavam como `PLATFORM_ADMIN`; seed de demo). **Mitigação**: `TestAuthHelper` com contexto de empresa; asserções ajustadas para 404 (BE-15b/BE-21); seed idempotente; sweep de rotas no build.
- **Paralelismo**: **BE-42 ∥ BE-43 ∥ BE-44** (BCs distintos) ∥ **BE-45** (guard central, depende só de BE-38); todos bloqueados por `BE-08b`.
- **DoD (gate de saída)**: suite verde (`mvn clean install -Dintegration.test.skip=false -Pintegration`) + `TenantScopedRouteSweepIT` + `PlatformAdminContentAccessIT` (negação em documento/pasta/versão/tipo/grupo/usuário de cliente; 200 na empresa da plataforma com grant; 403 sem grant na própria empresa) + `TenantContextInterceptorIT` (sem contexto → 404) + `AuthServiceImplTest.whenGlobalLogin_thenOnlyPlatformRoles` + `CompanyUserControllerIT` (404 sem contexto; 1º admin permitido; 2º negado) + seed demo migrado; **zero bypass de conteúdo remanescente**.

### F1 — Resolução pura (Release A/B) — **paralelo com F2**

- **Objetivo**: resolução de permissão correta e testável sem ThreadLocal/infra.
- **Entregáveis**: records `PathNode`, `NodeRef`, `NodeSubject`, `EffectivePermission`, `PermissionQuery`/`PermissionBatchQuery`; `NodePermissionResolver` (fold puro: own + ancestrais, parada **inclusive** no primeiro `inherit_permissions=false`, `max(level)`, `inherited`/`sourceResourceId`); `NodePermissionService`/`Impl` — **BE-15a** (`resolve`, `effective`, `has`, `require` + exceções de ACL) e **BE-15b** (**no-op da flag** + `resolveBatch`/`effectiveLevels` 1 SQL/página — **sem bypass de plataforma**, ADR-015; o resolver nunca recebe role de plataforma para ignorar L2). A exceção `LastCompanyAdminRequiredException` **não** é criada em `access-control/api` — existe **uma única vez** em `identity/api/exception/` (criada em F2 pelo BE-20); `access-control` importa `identity/api` (A1).
- **Arquivos**: `access-control/api/.../domain`, `access-control/impl/.../resolver`, `access-control/impl/.../service`, `access-control/impl/src/test`.
- **Dependências**: F0 (BE-03/BE-04).
- **Risco**: 🟡 (fold incorreto = escalada). **Mitigação**: BDD de herança + `NodePermissionResolverTest` exaustivo + tabela de casos.
- **Paralelismo**: com F2 (só depende de F0).
- **DoD**: `NodePermissionResolverTest`/`NodePermissionServiceImplTest`/`PermissionLevelTest` verdes; coverage ≥90% domínio, ≥80% service.

### F2 — L1 (Release A)

- **Objetivo**: `@HasPermission` deixa de ser decorativo.
- **Entregáveis**: `PermissionCatalog` em `security/impl` (`br.com.fusionlf.ecm.security.impl.permission`) com 25 codes × 4 roles e **2 estágios** (A/B por propriedade de rollout); `PermissionEvaluator` + atualização do `PermissionInterceptor` (403 uniforme, **fail-closed** + `log.error` em code desconhecido); guarda `LAST_COMPANY_ADMIN_REQUIRED` (409) + não-editabilidade de papel `PLATFORM` (400) no `CompanyUserServiceImpl.update` (**BE-20**, `depends_on` = `BE-11b` + `BE-18`); `L1EnforcementIT` — **BE-19a** (matriz 25 codes × roles) + **BE-19b** (varredura estática de `@HasPermission` em `/internal/**`); **`BE-40`** desabilita/protege Swagger fora de `dev` (fecha **TD-ACL-P1-01**); `TestAuthHelper.loginAs(role)`.
- **Arquivos**: `security/impl/.../permission/**`, `security/impl/.../interceptor/PermissionInterceptor.java` (+ teste), `security/impl/.../config/SecurityConfig.java`, `identity/impl/.../service/CompanyUserServiceImpl.java` + `identity/api/.../exception/LastCompanyAdminRequiredException.java` (classe única — A1), `bootstrap/src/main/resources/application.properties`, `bootstrap/src/test/.../it/security/**`.
- **Dependências**: F0 (BE-08b harness, BE-11b). **Não** depende de F1. **F2 → F3**: o interceptor fail-closed entra **antes** de expor os endpoints P1–P8 (`BE-18 → BE-27a`).
- **Risco**: 🔴 (lockout de ADMIN e excesso de 403). **Mitigação**: catálogo testado 25/25; login por role no IT; estágio A read-only para MEMBER; `RequestAccessModal` (F5).
- **Paralelismo**: com F1.
- **DoD**: `PermissionCatalogTest` + `PermissionInterceptorTest` + `L1EnforcementIT` verdes; varredura estática falha se um endpoint `/internal/**` nascer sem `@HasPermission`.

### F3 — Escrita de grants (Release B)

- **Objetivo**: CRUD de grants + herança + seed/backfill + revogação em massa.
- **Entregáveis**: `V20260912002__inherit_permissions.sql` (`folders`/`documents`) + colunas nas entities + pins `SchemaAlignmentTest`; `NodeGrantService`/`Impl` — **BE-23a** (`list`, `replace` com advisory lock e 409 idempotente, tenancy do sujeito) e **BE-23b** (`setInheritance` dupla validação, `deleteAllForResources`, cap 200, log S3, `NodeGrantsReset`); **`BE-39`** = `V20260912007__processed_event.sql` + `ProcessedEventStore` (idempotência persistida); `RootGrantSeeder` + hook de criação de tenant; `MembershipGrantRevocationListener` (**`MemberRemoved` NÃO apaga grants diretos** — só os grants do grupo deixam de ser efetivos; **apenas `GroupDeleted` revoga em massa os grants do grupo** — decisão PM-P1 resolvida); `V20260912006__backfill_root_grants.sql` (3 blocos + `RAISE WARNING`); controllers **P1–P8** — **BE-27a** (DTOs/mapper/`@Valid`) + **BE-27b** (controllers/`@HasPermission`/error codes/log S3).
- **Arquivos**: `access-control/{api,impl,dbupdate,web}`, `document/{impl,dbupdate}` (colunas), `registration/impl` **ou** ponto de criação de tenant (hook do seeder), `bootstrap/src/test`.
- **Dependências**: F0, F1; F2 (fail-closed **antes** de expor endpoints — aresta `BE-18 → BE-27a`); BE-39 antes de BE-25 (idempotência).
- **Risco**: 🔴 (corrupção parcial no PUT concorrente; lockout por backfill). **Mitigação**: RN-18 (advisory lock + reverificação de `LAST_MANAGE_REQUIRED` dentro do lock), `ON CONFLICT DO NOTHING` no backfill, BDD concorrência.
- **Paralelismo**: BE-23/BE-24/BE-25 ∥ BE-22/BE-26; BE-27 (contratos) congela para F5.
- **DoD**: `NodeGrantServiceImplTest` + `NodePermissionIT` (matriz P1–P8 + casos de segurança 1–20) verdes; backfill visível/editável (harness).

### F4 — Integração `document` (Release B)

- **Objetivo**: L2 efetivo nos serviços de conteúdo.
- **Entregáveis**: `require` em `FolderServiceImpl`/`DocumentServiceImpl`/`DocumentVersionServiceImpl` (ordem RN-08) — **BE-30a** (assembler) + **BE-30b** (folders), **BE-31a** (document core) + **BE-31b** (RF14/versões), **BE-32a** (CTE recursiva + lock) + **BE-32b** (delete + `inherit=true` + eventos + log), **BE-33a** (`effectiveBatch`/`effectivePermission`/filtro) + **BE-33b** (clamp 100 + N+1); montagem de `NodeSubject` 1×/request + `Map<UUID,List<PathNode>>`; auto-grant MANAGE ao criador; **move-reset** (`lockForUpdate` → recompute path → lock subtree → `deleteAllForResources` → `inherit=true` → `NodeGrantsReset` + `FolderMoved` + log `MOVE_RESET`); RF14 (draft+só READ → 404); flag `atlas.acl.enforcement.enabled` (default `false` — **BE-34**, consolidada com o no-op de BE-15b); **BE-41** (purga de `node_grant` órfão — contrato para o E8, débito `TD-ACL-P2-05`).
- **Arquivos**: `document/impl/.../service/*`, `document/impl/.../repository/{Folder,Document}Repository.java`, `document/web/internal/.../dto/{FolderResponseDTO,DocumentResponseDTO,DocumentSummaryDTO}.java` (**nome correto do DTO — A13**), `document/web/internal/.../controller/{FolderControllerV1,DocumentControllerV1}.java`, `document/web/.../mapper/*`, `access-control/impl/.../cleanup/**`, `bootstrap/src/main/resources/application.properties`.
- **Dependências**: F3 (contratos P1–P8 + `NodeGrantService`); F2 (L1).
- **Risco**: 🔴 (move-reset destrutivo; N+1; regressão de listagem). **Mitigação**: recursive CTE + lock antes do delete (ADR-014), medição de queries (`datasource-proxy`/Hibernate Statistics), flag para desligar.
- **Paralelismo**: BE-30b/BE-31a/BE-32a/BE-33a ∥ BE-31b/BE-32b/BE-33b/BE-41; F5 inicia integração real quando BE-27b congelar.
- **DoD**: `FolderServiceImplTest`/`DocumentServiceImplTest`/`DocumentVersionServiceImplTest` atualizados; **`DocumentPermissionIT` (BE-36 — dono)** verde (draft, move concorrente, N+1, cross-tenant, flag); `OrphanGrantCleanerTest` verde.

### F5 — Frontend (A/B)

- **Objetivo**: gestão de ACL e papéis com i18n e a11y AA; **Release A entrega valor visível** (papéis + 403 com UX).
- **Entregáveis**: `modules/acl` (`model`, `service/aclService.ts` sobre `http`, `store`, `composables/usePermissionGate`, **i18n `acl.*` — FE-01, A6c**); `AclPanel` — **FE-02a** (Sheet/drawer, lista de grants, níveis em badge, cadeia de ancestrais via `sourceResourceId`, 375px = 5 grants + bottom sheet) + **FE-02b** (`InheritanceSwitch` com checkbox de reconhecimento + `RequestAccessModal`); **FE-03** = `UserRoleModal` + coluna "Papel" em `frontend/src/modules/users/pages/UserListView.vue` (COMPANY em radio; PLATFORM read-only) + `AccessDeniedView` (`/access-denied`) + rota/guard + tooltip de ação bloqueada + i18n `roles.*`/`accessDenied.*` — **movida para o Release A, desacoplada de BE-27** (só usa `PUT /internal/company-users/{id}`, já existente — A6a); **FE-04** = aviso de recálculo no `frontend/src/modules/folders/components/FolderMoveDrawer.vue` + gating **real** integrado em `frontend/src/modules/drive/pages/BrowseView.vue` (o `DriveView` **não existe** — A5), `frontend/src/modules/folders/pages/FolderListView.vue`, `frontend/src/modules/documents/pages/DocListView.vue`, `frontend/src/modules/documents/pages/DocumentDetailView.vue` + i18n `folders.move.aclWarning`; **FE-05** specs vitest.
- **Arquivos**: `frontend/src/modules/acl/**`, `frontend/src/modules/users/**`, `frontend/src/modules/auth/pages/AccessDeniedView.vue`, `frontend/src/modules/{drive,folders,documents}/pages/*.vue`, `frontend/src/modules/folders/components/FolderMoveDrawer.vue`, `frontend/src/router/{index,guards}.ts`, `frontend/src/i18n/messages/{pt-BR,en-US}.ts`.
- **Dependências (A6b)**: **Release A** — FE-01/FE-02 são **contrato mockado** e **não** dependem de BE-27; FE-03 depende apenas de `BE-20` (contrato 409/400). **Release B** — integração real via `BE-27b → FE-04`. A aresta `BE-27 → FE-01/FE-03` foi **removida**.
- **Risco**: 🟡 (375px, i18n literal, confusão papel×permissão). **Mitigação**: checklist H4, review de i18n, harness mobile, release notes (P7).
- **DoD**: `npm run test:run` verde (coverage ≥70% no novo), `npm run build` 0 erros, zero literal fora de locale.

### F6 — Ligar L2 + harness (Release B)

- **Objetivo**: ativar o gate de nó e provar funcionamento ponta-a-ponta.
- **Entregáveis**: `atlas.acl.enforcement.enabled=true`; E2E greenfield (**VAL-03a** stack+wipe+backfill verificado; **VAL-03b** 12 passos + fluxo ACL de 8 passos da SPEC §12 + **2 passos adicionais P5** [doc sem grant ausente + `GET` 403/404; revogação efetiva na requisição seguinte] + **2 passos ADR-015** [plataforma tentando conteúdo de cliente → 404; request sem contexto → 404]); verificação do backfill; regressão L1 estágio B; review; brain.
- **Dependências**: F3 + F4 completos (backfill + seeder + auto-grant + helper IT verdes) + **BE-40** (Swagger/TD-ACL-P1-01) resolvido em F2 (**antes** de ligar).
- **Risco**: 🔴 (lockout em produção se qualquer pré-requisito faltar). **Mitigação**: gate explícito na ordem `backfill → seeder → auto-grant → helper → flag`; rollback = desligar a flag.
- **DoD**: H6 (7 itens) + aceite de negócio PM-P4 (a..f) completos; `VAL-01..VAL-04` verdes.

### 2.4 Incrementos demonstráveis (A6d)

| Incremento | Composição | O que o tester vê |
|------------|------------|-------------------|
| **I1** | Fim de **F2** + **FE-03** | Tester atribui/revoga **papel** (COMPANY editável, PLATFORM read-only) e vê **403 tratado** (AccessDenied + tooltip); L1 ativo; L2 desligado |
| **I2** | Fim de **F3** + **FE-02** | Tester **vê e edita grants na raiz**, `EVERYONE→READ` **visível**, **break-inheritance com confirmação**; L2 ainda desligado (flag `false`) |

---

## 3. Critical path

```
F0 (BE-01 → BE-02 → {BE-03,BE-04,BE-05,BE-06} → BE-37/BE-38 → BE-07/BE-08a/BE-08b → BE-09..BE-12)
      → ISO (BE-42 ∥ BE-43 ∥ BE-44 ∥ BE-45) — ADR-015, bloqueia F1∥F2
      → F1 (BE-13 → BE-14 → BE-15a → BE-15b → BE-16)  ──┐
      → F2 (BE-17 → BE-18 → {BE-19a,BE-20,BE-40} → BE-19b → BE-21) ──┤→ F3 (BE-22 → BE-23a → BE-23b → {BE-24,BE-25,BE-27a} → BE-39 → BE-26 → BE-27b → BE-28/BE-29a → BE-29b)
                                                                       → F4 (BE-30a → BE-30b → {BE-31a,BE-32a,BE-33a} → {BE-31b,BE-32b,BE-33b,BE-41} → BE-34 → BE-35/BE-36a → BE-36b)
                                                                         → F6 (VAL-01 → VAL-02 → VAL-03a → VAL-03b → VAL-04)
      └ F5 (FE-01 → FE-02a → FE-02b, FE-03) — Release A: contrato mockado; integração real em FE-04 após BE-27b
```

- **ISO (ADR-015) — antes de F1∥F2**: o isolamento da plataforma é pré-requisito do enforcement de conteúdo; sem ele, ligar L1/L2 manteria o branch de bypass cross-tenant. Aresta explícita **F0 → ISO → F1∥F2**. Sem dependência de F1/F2/F3 (só de F0: contexto + harness + Failsafe).
- **Trade-off ratificado (ADR-015)**: `PLATFORM_SUPPORT` perde a **leitura de conteúdo** de cliente; a evolução para investigar incidentes é **impersonation auditada com consentimento + TTL** (E9+). Bypasses que permanecem: apenas `CompanyServiceImpl` (cadastro — linhas 266/283) e `AuthServiceImpl` (login global — linha 272).

- **Sem spikes**: `S-02` foi eliminado (os 25 codes já existem e conferem; `getHandlerMethods()` é Spring padrão) e `S-01` foi **absorvido em BE-08a** (a única incerteza real era Testcontainers ausente nos poms, ~1h) — A11.
- **Release A** fecha em **F2** (L1 ligado, L2 `false`) — F0 + F1 + F2 + FE-01/FE-02 (contrato mockado) + **FE-03** = **I1**.
- **Release B** fecha em **F6** — F3 + F4 + FE-01/FE-02/FE-04 (integração real) + F6; **I2** = fim de F3 + FE-02.
- **Aresta F2 → F3**: o `PermissionInterceptor` fail-closed (`BE-18`) entra **antes** de expor os endpoints P1–P8 (`BE-18 → BE-27a`) — A4.
- **C11 explícito**: L2 (F6) só liga **após** backfill (`V20260912006`) + `RootGrantSeeder` + auto-grant do criador + helper de IT (`grantRootManage()`) + migração dos 14 ITs legados + `processed_event` (`V20260912007`) entregue.
- **FE-03** entrega valor no Release A (papéis + 403 com UX); **FE-01/FE-02** são contrato mockado até o Release B (A6).

---

## 4. Ordem de migrations Flyway (sem colisão)

- **Maior migration já existente no repo**: `V20260911001__seed_demo_tenant.sql` (identity) → **próximo livre = `V20260912001`** (verificado 2026-09-16).
- **Reserva explícita**: `V20260912003` (**E4** versionamento/check-out), `V20260912004` (**E5** renditions/preview), `V20260912005` (**E8** lixeira/soft-delete). **Não reutilizar** no E1.

| # | Migration | Módulo | Fase | Observação |
|---|-----------|--------|------|------------|
| 1 | `V20260912001__create_access_control.sql` | `access-control/dbupdate` | F0 | FK → `company`, `company_user`, `organization_group`, `app_user`; `resource_id` **sem FK** (fronteira BC) |
| 2 | `V20260912002__inherit_permissions.sql` | `document/dbupdate` | F3 | `ALTER TABLE folders/documents ADD COLUMN IF NOT EXISTS inherit_permissions … DEFAULT TRUE` |
| 3 | `V20260912006__backfill_root_grants.sql` | `access-control/dbupdate` | F3 | **Lê `folders` (BC `document`)** — por isso a location `access-control` entra **depois** de `document` |
| 4 | `V20260912007__processed_event.sql` | `access-control/dbupdate` | F3 | Store de idempotência (`processed_event`: `event_id`/`idempotency_key` PK, `consumer`, `processed_at`) — A3 |
| 5 | `V20260912008__strict_platform_isolation_demo_seed.sql` | `identity/dbupdate` | **ISO** | **ADR-015/RF-SEC-PLAT-07**: revoga (idempotente) o vínculo `COMPANY_ADMIN` do `admin@atlas.local` no tenant `atlas-demo` e cria um admin próprio do tenant de demo (`admin@atlas-demo.local` / `Atlas@123`, **dev-only**; mesmo padrão/BCrypt do seed `V20260906001`). **NNN confirmado**: próximo livre após `V20260912007` = `V20260912008` (verificado no repo 2026-09-17) |

> **Reserva preservada**: `V20260912003` (E4), `V20260912004` (E5), `V20260912005` (E8) **não** são usados no E1. O `V20260912007` entra após o `006`; o `V20260912008` (seed demo, ISO) é o próximo livre e não colide com as reservas.

> A migration de access-control **referencia `folders`** apenas no backfill (SELECT/INSERT de `node_grant`); não há FK cross-BC (decisão ADR-012). Flyway ordena globalmente por versão, e `V20260910005` (folders) < `V20260912006`, então a leitura é válida. As locations ficam: `company, identity, organization, metadata, document, access-control` (6).

---

## 5. Matriz de risco por fase

| Fase | Risco | Nível | Mitigação | Gate de saída que valida |
|------|-------|:-----:|-----------|--------------------------|
| F0 | Harness de IT novo + 14 migrações quebram a suíte | 🔴 | Harness + 1 IT piloto antes dos 13; suíte completa por grupo de domínio; `SchemaAlignmentTest` primeiro | `mvn clean install -Dintegration.test.skip=false -Pintegration` 0 falhas; zero `standaloneSetup` |
| F0 | Cross-tenant / vazamento de contexto entre threads | 🔴 | `CompanyContext.clear()` em `finally` + teste anti-vazamento (RR-06) | teste de 2 requests/tenants no mesmo thread |
| F0 | Eventos não entregues (Noop só loga) → revogação decorativa | 🔴 | `BE-37` substitui Noop por adapter `ApplicationEventPublisher` + teste de `@EventListener` | `SpringDomainEventPublisherTest` + `NoopPublisherBeanNameTest` |
| F0 | `mvn test` no `bootstrap` passa a exigir Docker (H2.2) | 🔴 | `BE-38` remove `*IT.java` do Surefire e move para Failsafe/`-Pintegration` | `mvn test` verde sem Docker |
| **ISO** | **Cross-tenant leak via branch `PLATFORM_ADMIN` + `findById` sem filtro de empresa** (furo real 🔴) | 🔴 | BE-42/BE-43/BE-44 removem os 9 bypasses de conteúdo + 3 pontos correlatos; consulta sempre filtrada por `companyId` → 404 | `PlatformAdminContentAccessIT` (negação em documento/pasta/versão/tipo/grupo/usuário de cliente) |
| **ISO** | **Remoção de bypass quebra o seed de demo / asserções dos units que usavam `PLATFORM_ADMIN`** | 🔴 | Seed corrigido por `V20260912008` (BE-44); asserções dos units/ITs ajustadas para 404/negação (BE-15b/BE-21/BE-42..45); `TestAuthHelper` com contexto de empresa | suite verde; `AuthServiceImplTest.whenGlobalLogin_thenOnlyPlatformRoles`; `CompanyUserControllerIT` |
| **ISO** | Rota nova `/internal/**` sem classificação de tenancy (regressão silenciosa) | 🟡 | `TenantScopedRouteSweepIT` (BE-45) falha o build para rota sem `@TenantScoped`/allowlist; `TenantContextInterceptorIT` cobre sem-contexto → 404 | `TenantScopedRouteSweepIT` + `TenantContextInterceptorIT` |
| F1 | Fold de herança errado → escalada | 🟡 | Casos BDD de herança + `NodePermissionResolverTest` exaustivo (parada inclusive) | unit ≥90% domínio |
| F2 | Lockout de `COMPANY_ADMIN` ao ligar L1 | 🔴 | Catálogo 25/25 testado; `PLATFORM_ADMIN`/`COMPANY_ADMIN` com todos os codes; estágio A read-only para MEMBER | `L1EnforcementIT` + `PermissionCatalogTest` |
| F2 | Code desconhecido liberado (fail-open) | 🔴 | `log.error` + 403; teste dedicado | `PermissionInterceptorTest` fail-closed |
| F2 | Swagger exposto em prod (TD-ACL-P1-01) | 🔴 | `BE-40` desabilita/protege fora de `dev` | `SwaggerAccessIT` (401/403/404) |
| F3 | `PUT permissions` concorrente corrompe estado | 🔴 | `pg_advisory_xact_lock` (ou `FOR UPDATE`) + 409 idempotente + `LAST_MANAGE_REQUIRED` dentro do lock | `NodePermissionIT` S6#15 |
| F3 | Reentrega de evento aplica revogação 2× / efeito colateral | 🟡 | Store de idempotência `processed_event` (`BE-39`) → chave duplicada = no-op | `ProcessedEventStoreTest` + reentrega no IT |
| F3 | `inherit=false` órfão (ninguém acessa) | 🟡 | ≥1 grant próprio obrigatório (422) + checkbox UI | `NodePermissionServiceImplTest` + harness |
| F3 | Backfill deixa tenant sem MANAGE | 🔴 | 3 blocos + fallback criador + `RAISE WARNING` (`EVERYONE→READ` sempre mantido) | verificação SQL do backfill (F6) |
| F4 | Move-reset TOCTOU | 🔴 | Lock de subtree **antes** do delete + transação `REQUIRED` (ADR-014 §2) | IT move concorrente |
| F4 | N+1 nas listagens | 🟡 | `resolveBatch` 1 SQL/página + `maxPageSize=100` | IT contagem de queries (C19) |
| F4 | RF14 vaza rascunho (200/403 em vez de 404) | 🟡 | Ordem RN-08 + 404 uniforme | `DocumentPermissionIT` draft+READ (BE-36) |
| F4 | Regressão de listagem ao filtrar sem READ | 🟡 | `totalElements` estimado **aceito** (C20); flag desliga L2 | review + harness |
| F4 | Grant órfão no hard-delete (E8) | 🟡 | `BE-41` detector + contrato de purga; débito `TD-ACL-P2-05` | `OrphanGrantCleanerTest` |
| F5 | 375px / i18n literal / confusão papel×permissão | 🟡 | Checklist H4 + harness mobile + review de locale + release notes (P7) | `npm run build` + harness |
| F6 | Ligar L2 antes dos pré-requisitos → lockout | 🔴 | Ordem de ativação + flag default `false` + rollback por flag | E2E greenfield (wipe + 12 passos) |

---

## 6. Estratégia de testes por fase

| Camada | Onde | Regra | Fases |
|--------|------|-------|-------|
| **Unit** | `access-control/impl/src/test`, `security/impl/src/test`, `organization/impl/src/test`, `document/impl/src/test` | JUnit 5 + Mockito + AssertJ; `@ExtendWith(MockitoExtension.class)`; padrão `when{Action}_then{Expected}`; fakes em `.../fake/`; **coverage ≥80% service / ≥90% domain**; sem Spring/H2 | F0, F1, F2, F3, F4 |
| **IT** | **`bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/**`** | `@SpringBootTest(RANDOM_PORT)` + `@AutoConfigureMockMvc` + Testcontainers PostgreSQL **16-alpine** + `DatabaseCleaner.reset()` (nunca `deleteAll()`); **justificativa**: `bootstrap` é o único ponto do reactor que sobe a filter chain real (`JwtAuthenticationFilter` ⭢ `CompanyContextFilter` ⭢ `PermissionInterceptor`) com as 6 locations Flyway; `integration-test/` não existe | F0 (harness+migração), F2 (L1), F3 (P1–P8), F4 (document) |
| **N+1 (C19)** | IT de listagem | `datasource-proxy` (conta SQL) com fallback `SessionFactory.getStatistics().getPrepareStatementCount()`; assert = **1 query de `node_grant` por página**; perfil de teste com `hibernate.generate_statistics=true` | F4 |
| **Segurança (26 casos)** | IT (SPEC §11.3) | IDOR 404 uniforme, herança barrada por `inherit=false`, break sem MANAGE, `EVERYONE` cross-tenant, revogação por evento, escalada por grupo, draft+READ, sem N+1, GET sem MANAGE→403, 201 grants→422, DELETE grant de outro nó→404, `inherit=false` sem grant→422, break sem MANAGE no pai→403, PUT concorrente, `MemberRemoved`/`GroupDeleted` efeito imediato, **`PLATFORM_ADMIN` em conteúdo de cliente → 404 (ADR-015)**, **`PLATFORM_SUPPORT` conteúdo de cliente → 404**, **plataforma na própria empresa 200/403 por grant**, **sem contexto → 404**, **rota não classificada falha o build**, **login global só `PLATFORM_*`**, **1º admin onboarding permitido / 2º negado**, MEMBER+`FOLDER_WRITE` com L2 off (regressão transitória do estágio A) | ISO, F2, F3, F4 |
| **Harness E2E (H3/H4)** | Chrome DevTools, DB wipe + re-cadastro | 12 passos + fluxo ACL de 8 passos (SPEC §12) + **2 passos P5** (doc sem grant → ausente + `GET` 403/404; revogação efetiva na requisição seguinte) + **2 passos ADR-015** (plataforma → conteúdo de cliente dá 404; request sem contexto → 404); Network sem `/api/api/` e 0 4xx/5xx inesperados; Console 0 erro/warn; i18n pt-BR/en-US; 1280×800 e 375×800; screenshots em `.spec/backend/access-control/harness/`; encerrar `:8080`/`:5173` | F6 |
| **Entrega de evento (A2)** | `organization/impl`, `document/impl`, `access-control/impl` | adapter `ApplicationEventPublisher` + teste de `@EventListener` (fan-out, sem listener, ausência de Noop) | F0, F3 |
| **Idempotência (A3)** | `access-control/impl` + IT | `processed_event` (`ON CONFLICT DO NOTHING`); reentrega do mesmo `idempotencyKey` = no-op | F3 |
| **Gate estático** | `bootstrap/src/test` (Surefire nas de unidade; Failsafe nos IT) | `SchemaAlignmentTest` (coluna×migration) + `L1EnforcementIT` varredura de `@HasPermission` em `/internal/**` | F0, F2 |

> **Comandos canônicos por camada (A7)**: unidade `mvn test` (**sem Docker**); IT `mvn verify -pl bootstrap -Pintegration` (**Docker/Testcontainers**); suite completa `mvn clean install -Dintegration.test.skip=false -Pintegration`. Detalhe no `TASKS §5`.

---

## 7. Estimativas relativas

| Fase | Escopo | Estimativa | Tasks | Release |
|------|--------|:----------:|:-----:|---------|
| F0 | Scaffold + migration + context/eventos + entrega de eventos + surefire + harness + 14 ITs | **XL** | 16 | A |
| **ISO** | **Isolamento da plataforma (ADR-015): 9 bypasses removidos + guard central + seed demo** | **L** | **4** | A |
| F1 | Resolução pura + unit | **M** | 5 | A/B |
| F2 | L1 + catálogo + IT estático + guard papel + Swagger | **L** | 7 | A |
| F3 | Grants + idempotência + seeder + backfill + controllers + IT | **XL** | 12 | B |
| F4 | Integração document + move-reset + batch + flag + limpeza + IT | **XL** | 13 | B |
| F5 | Frontend ACL/papéis/403 + i18n + specs | **L** | 6 | A/B |
| F6 | Liga L2 + E2E + review | **M** | 5 | B |
| **Total Release A** | F0 + ISO + F1 + F2 + F5(contrato: FE-01/FE-02a/FE-02b mockados + FE-03 entregue) | **XL** | **36** | A |
| **Total Release B** | F3 + F4 + F5(integração real: FE-04/FE-05) + F6 | **XL** | 32 | B |

Legenda: S ≤ 0,5 dia · M ≤ 1,5 dia · L ≤ 3 dias · XL > 3 dias (equipe de 1 dev; paralelismo F1∥F2 e F5∥F4 reduz o caminho crítico).
**Unidade de estimativa (A8)**: pontos em bandas de 1h — `1 = ≤1h` (teto de microtask), `2 = ≤2h`, `3 = ≤3h`, `4 = ≤4h` (teto de task atômica), `5 = >4h` (**fatieado**). As 14 tasks de estimativa `5` foram fatieadas em folhas `a/b` (BE-08, BE-11, BE-15, BE-19, BE-23, BE-27, BE-29, BE-30, BE-31, BE-32, BE-33, BE-36, FE-02, VAL-03). Total: **68 tasks / 187 microtasks** (pós-ADR-015: +4 tasks ISO `BE-42..BE-45` / +15 microtasks).

---

## 8. Rollout / rollback

| Aspecto | Release A (L1) | Release B (L2) |
|---------|----------------|----------------|
| **O que liga** | `PermissionInterceptor` consultando o `PermissionCatalog` (estágio A) | `atlas.acl.enforcement.enabled=true` + P1–P8 + `require` no `document` |
| **O que NÃO pode ir junto** | `FOLDER_WRITE`/`FOLDER_MOVE`/`DOCUMENT_WRITE` para `COMPANY_MEMBER` (escrita global sem gate) e `atlas.acl.enforcement.enabled=true` | Ligar a flag **antes** de backfill + `RootGrantSeeder` + auto-grant + helper de IT; ligar antes de **BE-40** (Swagger) — **resolvido no próprio E1 (F2)** |
| **Como desligar (rollback)** | Reverter o deploy de `security/impl` (L1 não tem flag — o catálogo é fonte única) | `atlas.acl.enforcement.enabled=false` → `require` vira no-op; grants permanecem (não destrutivo) |
| **Rollback do L2 sem perda** | — | Grants e `inherit_permissions` são preservados; re-ligar a flag restaura o gate |
| **Ordem de ativação (C11)** | — | 1) `V20260912006` aplicado · 2) `V20260912007` (`processed_event`) aplicado · 3) `RootGrantSeeder` para tenants novos · 4) auto-grant do criador validado · 5) helper `grantRootManage()` nos ITs · 6) `grantCreatorManage` para raízes existentes sem admin · 7) flag `true` |
| **Critério de "não pode avançar"** | Qualquer code de escrita concedido a MEMBER no catálogo estágio A = **build falha** (`PermissionCatalogTest`) | Qualquer tenant sem `EVERYONE→READ` ou sem `MANAGE` resolvível = **WARN** no backfill + bloqueio do F6 |

### 8.1 Release notes / copy para o tester (P7)

Avisos que **devem** acompanhar os incrementos (I1/I2) e o Release B:

- **Papel × permissão**: **papel** = "o que você pode fazer no sistema" (L1, `@HasPermission`); **permissão** = "neste item" (L2, grant no nó). A UI separa as duas coisas.
- **`EVERYONE→READ` na raiz** é **permissão padrão do espaço** — **não** significa que alguém concedeu acesso nominalmente.
- **Sem notificação de compartilhamento neste MVP**: o "pedido de acesso" é **copiar a mensagem** e enviar ao administrador (RF-E1-04).
- **Janela do Release A**: `COMPANY_MEMBER` é **read-only** (estágio A do catálogo); escrita (`FOLDER_WRITE`/`FOLDER_MOVE`/`DOCUMENT_WRITE`) só no Release B, junto com o L2.

**Riscos aceitos (registrados)**:

| Risco aceito | Nota | Fecha em |
|--------------|------|----------|
| ~~`PLATFORM_ADMIN` **bypassa L2** (acessa item restrito) **sem auditoria**~~ — **REMOVIDO por ADR-015** | risco **extinto**: a cláusula de bypass foi revogada (RN-07 reescrita); `PLATFORM_*` não acessa conteúdo de cliente | — (não se aplica) |
| **Trade-off ADR-015 — suporte perde leitura de conteúdo de cliente** | aceito no E1; evolução = **impersonation auditada com consentimento + TTL** (E9+) | E9+ |
| **Remoção de bypass quebra o seed de demo / asserções dos units que usavam `PLATFORM_ADMIN`** | seed corrigido por `V20260912008` (BE-44); asserções dos units/ITs ajustadas para 404/negação (BE-15b/BE-21/BE-42..45); `TestAuthHelper` passa a fornecer contexto de empresa | ISO (BE-42..BE-45) |
| `EVERYONE→READ` na raiz preserva o comportamento atual | risco declarado e aceito (D-S3); não é débito aberto | — |
| `totalElements` **estimado** nas listagens filtradas por ACL | aceito (C20) — evita contagem exata com filtro em memória | MVP |
| `GROUP_MANAGE_MEMBERS` permite escalada controlada | code restrito a `COMPANY_ADMIN` (D-S5) | MVP |
| `node_grant.resource_id` **sem FK** → grants órfãos no hard-delete | `BE-41` + débito `TD-ACL-P2-05` para o E8 | E8 |

---

## 9. Divergências/ajustes registrados por este PLAN

| # | Divergência | Justificativa |
|---|-------------|---------------|
| **P-D1** | A SPEC §13 coloca `PermissionLevel`/enums em F1, mas `NodeGrantEntity` (F0) **compila contra eles** | F0 carrega a base de persistência (`ResourceType`, `SubjectType`, `PermissionLevel`, `NodeGrant`, `NodeGrantConverter`); F1 carrega apenas os **records de resolução** (`PathNode`, `NodeRef`, `NodeSubject`, `EffectivePermission`, `PermissionQuery`/`PermissionBatchQuery`) + algoritmos. Sem isso o reactor não compila em F0 |
| **P-D2** | Pins de `inherit_permissions` no `SchemaAlignmentTest` foram movidos de F0 para **F3** (junto de `V20260912002`) | Pinar uma coluna **antes** da migration existir faz o próprio gate falhar. F0 estende o gate apenas com `NodeGrantEntity`/`node_grant` |
| **P-D3** | ITs legados **migrados fisicamente** para `bootstrap/src/test/.../it/<dominio>/` | `@SpringBootTest` precisa do contexto completo (6 locations + filter chain), que só existe agregado no `bootstrap`; mantê-los nos módulos exigiria dependência circular de teste |
| **P-D4** | Harness de IT exige `testcontainers` novo no `bootstrap/pom.xml` (não há nenhum Testcontainers hoje) | Sem isso, `@SpringBootTest` apontaria para PG local e violaria a regra de IT (PostgreSQL real via Testcontainers) |
| **P-D5** | `CompanyContextFilter` já expõe `company_user_id` via `getClaim("company_user_id")` — a extensão é **plumbing**, não novo claim (D9 confirmado) | O `AuthenticatedPrincipal` já retorna o claim; falta apenas persistir no ThreadLocal |
| **P-D6** | `LastCompanyAdminRequiredException` vive **uma única vez** em `identity/api/exception/` (criada por BE-20); `access-control` **não** a duplica (A1) | `identity/impl` não pode importar `access-control/api`; manter duas classes geraria duas identidades de erro. `access-control/api` já depende de `identity/api` |
| **P-D7** | Entrega de eventos passa a ser **in-process** via `ApplicationEventPublisher` + `@EventListener`; `Noop*EventPublisher` são removidos (A2) | Hoje os Noop só logam → a revogação por `MemberRemoved`/`GroupDeleted` não acontece. Não há broker no MVP; in-process é o mecanismo V1 |
| **P-D8** | Idempotência de consumidor é **persistida** em `processed_event` (`V20260912007`), não in-memory (A3) | Sobrevive a restart e a múltiplas instâncias; reentrega = no-op. Alternativa in-memory foi rejeitada |
| **P-D9** | IDs de task são **estáveis**; novos itens são append-only (`BE-37+`) e fatias usam sufixo `a/b` (A8/A11) | Renumerar tudo invalidaria a matriz RF/RN→task e as referências cruzadas PLAN/SPEC/TASKS. `S-01` absorvido em `BE-08a`; `S-02` eliminado |
| **P-D10** | `MemberRemoved` **não** apaga grants diretos do usuário; só os grants do grupo deixam de ser efetivos; `GroupDeleted` revoga os grants do grupo (PM-P1) | Pergunta aberta do PLAN original resolvida com o product-manager: preservar grants diretos é o comportamento correto; a remoção do grupo já corta a efetividade |
| **P-D11** | Batch **ISO** (`BE-42..BE-45`) inserido **antes** de F1∥F2 (ADR-015); o **seed de demo** entra **dentro de BE-44** (não em BE-46) | Decisão documentada: a migration de seed é ~1h e cabe no orçamento de BE-44 (≤4h / 4 microtasks); abrir `BE-46` fragmentaria uma entrega de 1 SQL e divergiria de `adr_015.new_tasks`. `V20260912008` confirmado como próximo livre |

---

## 10. Readiness

- [x] Dependências sem ciclo (matriz C7 respeitada; `security` **não** depende de `access-control`); grafo sem órfãos (entradas/terminais marcados; aresta **F2→F3** presente).
- [x] Eventos mapeados (Producer/Consumer; Outbox/Broker N/A no MVP — V1 **in-process** via `ApplicationEventPublisher`); produtor de `MemberRemoved` = `GroupMemberServiceImpl`.
- [x] Estágios A/B ratificados (R6/R7); incrementos demonstráveis **I1**/**I2** definidos (§2.4).
- [x] Infra-first: migration antes de domínio/serviço em cada fase; `processed_event` (idempotência) antes do listener.
- [x] Critical path explícito (§3) e releases A/B com escopo fechado; **Release A entrega valor visível** (FE-03).
- [x] Ordem de migrations sem colisão + reservas E4/E5/E8 (§4).
- [x] Riscos com mitigação e gate por fase (§5); testes por fase (§6); comandos canônicos por camada (unidade sem Docker).
- [x] Rastreabilidade RF/RN/RF-SEC → tasks em `TASKS.md` §6 (completa, inclui RF-SEC-E1-02).
- [x] **Sem código `src` nesta fase** (artefatos = PLAN.md + TASKS.md).
- [x] **Correção pós plan-gate (8/9), tasks-gate (6/9) e validação do PM** — A1..A15 + P1..P7 aplicados (2026-09-16).
- [x] **ADR-015 (2026-09-17)** — isolamento da plataforma: batch **ISO (BE-42..BE-45)** no critical path antes de F1∥F2; bypass removido do escopo; trade-off do suporte/impersonation registrado; seed de demo em `V20260912008`.
