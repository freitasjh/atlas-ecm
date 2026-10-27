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

## Bounded Context Identity — Rich User Multi-Tenant (delta identity-rich-user 20260904)

- **Módulos**: `identity/api` (User + UserStatus, CompanyUser + CompanyUserStatus, Role + RoleType + CompanyUserRole, AuthenticationProvider interface, UserService/CompanyUserService/AuthService/RoleService, UserConverter/CompanyUserConverter, UserSpecification/CompanyUserSpecification, exceptions), `identity/impl` (UserEntity/CompanyUserEntity/RoleEntity/CompanyUserRoleEntity, UserRepository/CompanyUserRepository/RoleRepository, UserServiceImpl/CompanyUserServiceImpl/AuthServiceImpl, JwtProvider RS256, infra/auth LocalAuthenticationProvider BCrypt, infra/security LoginAttemptService + RateLimiter + CompanyUserInviteService, context/CompanyContext ThreadLocal + CompanyContextFilter), `identity/dbupdate` (Flyway V20260903002__create_identity.sql: app_user, company_user, role, company_user_role, FK company.id, lower(email) unique, invite_token SHA256 unique, TIMESTAMPTZ), `identity/web/internal` (UserController, CompanyUserController, AuthController sem versionamento, DTOs UserSave/UserUpdate/Response, Invite/InviteAccept, Block, Login/Response, CompanyUserResponse, UserWebMapper, paginação cap 100 default 20).
- **Isolation**: Shared-schema row-level (ADR-001); app_user global, company_user company_id FK company.id; CompanyContext ThreadLocal + JWT company_id claim RS256; toda query CompanyUser filtra companyId; PLATFORM_ADMIN bypass.
- **Auth**: AuthenticationProvider interface em api, Local BCrypt v1 em impl, OAuth2 futuro; JwtProvider RS256 company_id claim; BCrypt strength 10.

## Flyway Identity

- `spring.flyway.locations` inclui `classpath:db/migration/identity`; migration `V20260903002__create_identity.sql` (pgcrypto, app_user + `uq_app_user_lower_email ON LOWER(email)`, role seed 4 rows, company_user FK company.id RESTRICT + `UNIQUE(company_id,user_id)` + invite_token 64hex CHECK + partial unique, company_user_role PK).

## ADRs 001-006 (identity-rich-user)

Ver SPEC `.spec/archive/20260904-identity-rich-user/SPEC.md` sec 1. Resumo: shared-schema row-level, app_user global + company_user membership, invite token opaco SHA256 TTL 72h, block duplo per-tenant vs global, AuthenticationProvider abstração, BaseEntity ghost via @AttributeOverrides.


## Bounded Context Registration — extração fase 1 (delta 20260907)

- **Módulos**: `registration/api` (RegistrationService interface, RegistrationResult, RegistrationDefaults timezone/locale fonte única + porta `TokenIssuer` em identity-api), `registration/impl` (RegistrationServiceImpl injeta TokenIssuer, RegistrationRateLimiter 5-min/IP), `registration/web` jar único (4 DTOs + RegistrationAddressDTO cópia local, controller `/internal/registrations` path inalterado, mapper sem `company.web.internal`).
- **Contrato inalterado**: 201 + Location + JWT RS256 (iss/aud/exp, company_id) / 400 / 409 / 429 + Retry-After: 60.
- **ADR TokenIssuer A**: alternativa B (depender de identity-impl) rejeitada — acoplaria BCs via impl, quebra `api→api`. `JwtProvider` adapta porta; `JwtAuthenticationFilter` (security-impl) consome `validate(): TokenClaims` neutro.
- **Colateral**: `HasPermission` → `security.api.permission`; `AuthenticatedPrincipal` em security-api.

## Bounded Context Security — extração fase 2 (delta 20260907)

- **Módulos**: `security/api` (contratos zero-deps: `@HasPermission`, `AuthenticatedPrincipal`; pacote `...atlas.ecm.security.api.*` divergente mantido — D5), `security/impl` (SecurityConfig/WebMvcConfig/JwtAuthenticationFilter/PermissionInterceptor intactos + `web/advice/GlobalExceptionHandler` movido do bootstrap; testes `GlobalExceptionHandlerTest` + `PermissionInterceptorTest` rodando no módulo dono).
- **Bootstrap thin (alvo)**: main = `AtlasEcmApplication` (scan `br.com.fusionlf.ecm` + `br.com.fusionlf.atlas.ecm`) + `application.properties`; test = `schema/SchemaAlignmentTest`. `JwtPrincipal` deletado (órfão; stub local em teste commons permanece). Security sem persistência (sem Flyway).
- **ADRs D1-D6**: advice em security-impl (não commons — aciclicidade com identity); sem security-web (KISS); rename teste → classe; `service/` vazio sem ação. Backlog 🟡: pacote divergente + Jackson 2.x em teste.

---

## Delta ECM MVP/Beta (2026-09-16)

> Fonte: Fase 0 do épico ECM MVP/Beta (architect + product-manager + security-engineer + ux-designer). Requisitos: `.doc/especificacao-requisitos-ecm.md`. Roadmap e migrations: `.doc/roadmap-mvp-beta.md`. Campos/tabelas/endpoints: `.doc/especificacao-sistema.md`.

### 1. Novo BC `access-control`

- **Módulos**: `access-control/api`, `access-control/impl`, `access-control/dbupdate`, `access-control/web/internal`.
- **Tabela**: `node_grant` — `company_id UUID NOT NULL`, `resource_type VARCHAR` (`FOLDER|DOCUMENT`), `resource_id UUID`, exatamente 1 sujeito entre `subject_user_id` (→ `company_user`), `subject_group_id` (→ `organization_group`), `subject_everyone BOOLEAN`, `level SMALLINT` (1-4), `granted_by UUID`, `created_at/updated_at`; índices únicos parciais por (recurso, sujeito) e índice de lookup por recurso/tenant. Nível: `1=READ`, `2=WRITE`, `3=DELETE`, `4=MANAGE` (cumulativos).
- **Contratos (`api`)**: `NodePermissionService` com `require(subject, resourceType, resourceId, minimumLevel, ancestorPath)` (lança 404/403 uniforme) e `resolve(subject, resourceType, resourceId, ancestorPath)` → nível efetivo.
- **Endpoints (`web/internal`)**: `GET /internal/v1/{folders|documents}/{id}/permissions` (listar grants), `PUT /internal/v1/{folders|documents}/{id}/permissions` (substituir/gravar grants — exige MANAGE).
- **Resolução**: **1 query** com `max(level)` sobre o nó + ancestrais extraídos do materialized path (`folders.path`); grupos do sujeito resolvidos 1× por request; **sem cache no MVP**.
- **Políticas**: allow-only (sem negação concedida); herança booleana (`inherit_permissions`); no move assume ACL do destino; auto-grant `MANAGE` ao criador; backfill na root (`EVERYONE→READ` + `COMPANY_ADMIN→MANAGE`).
- **Avaliação em 2 camadas**: L1 `@HasPermission` (role coarse-grained) **AND** L2 node gate (ACL). `PLATFORM_ADMIN` ignora L2; `PLATFORM_SUPPORT` ignora L2 apenas para READ.

### 2. Grafo de dependências (mermaid)

```mermaid
graph TD
    accApi[access-control/api] --> commonsApi[commons/api]
    accImpl[access-control/impl] --> accApi
    accImpl --> identityApi[identity/api]
    accImpl --> orgApi[organization/api]
    accImpl --> companyApi[company/api]
    accImpl --> commonsImpl[commons/impl]
    docImpl[document/impl] --> docApi[document/api]
    docImpl --> metadataApi[metadata/api]
    docImpl --> accApi
    docImpl --> commonsImpl
    secImpl[security/impl] --> identityApi
    secImpl --> commonsImpl
```

**Regra de aciclicidade:**
- `access-control/impl` **NÃO** depende de `document/*` nem `metadata/*` (avaliador puro; recebe a cadeia de ancestrais como argumento).
- Revogação em massa por **evento** (`GroupDeleted`, `MemberRemoved`) em vez de chamada direta entre BCs.
- `security/impl` **não** depende de `access-control`.

### 3. Lock (ADR-009)

| Aspecto | Decisão |
|---------|---------|
| Mecânica de aquisição | `INSERT INTO document_lock (document_id, ...)` com PK `document_id` → unique violation = já bloqueado → **409** |
| Colunas | `document_id` (PK, FK documents), `lock_token`, `locked_by` (company_user), `base_version_id`, `expires_at` (default 8h), `comment`, `created_at` |
| Concorrência | Sem `SELECT FOR UPDATE` em `documents`; atomicidade via PK |
| Stale takeover | Permitido quando `expires_at < now()` |
| Force unlock | Exige MANAGE no nó + registro de auditoria |
| Máquina de estados | `FREE → LOCKED → CHECKED_IN \| DISCARDED`; TTL default 8h (configurável) |
| `version_kind` | Nova coluna em `document_versions` (`MAJOR`/`MINOR`, default `MINOR`) define bump no check-in |

**Endpoints:** `POST /internal/v1/documents/{id}/lock` (check-out), `DELETE /internal/v1/documents/{id}/lock` (cancelar check-out), `POST /internal/v1/documents/{id}/checkin` (comentário obrigatório ≥10 chars + Major/Minor), `POST /internal/v1/documents/{id}/lock/force` (MANAGE).

### 4. Renditions / OnlyOffice (ADR-010)

- **Ports novos** (em `document/api/port`): `RenditionStorage` (chaves explícitas, sem dedup) e `DocumentConverter` (impl `OnlyOfficeDocumentConverter` em `document/impl`).
- **Layout de chave:** `{base}/{companyId}/renditions/{documentId}/{versionId}.pdf`.
- **Callback OnlyOffice:** `/internal/v1/documents/{id}/versions/{v}/onlyoffice/callback` — `permitAll` na cadeia, porém valida **assinatura JWT/segredo compartilhado + `key` de correlação + status enumerado + idempotência** (RF-SEC-09).
- **Tabela:** `document_rendition` com status `PENDING|READY|FAILED`; chave de cache = `versionId` (imutável).
- **PDF.js:** consome endpoint autenticado por Bearer no MVP; URL assinada de TTL curto fica para o Beta (RF-SEC-10).

### 5. Lixeira (ADR-011)

- **Colunas novas em `documents`**: `deleted_by UUID`, `deleted_reason VARCHAR` (junto de `deleted_at` já existente).
- **Restore**: exige MANAGE; **não** cria versão nova.
- **Purge**: exige `deleted_at != null` + MANAGE + lock livre; hard delete + `ref_count--`.
- **Endpoints**: `POST /internal/v1/documents/{id}/restore`, `DELETE /internal/v1/documents/{id}?purge=true`.
- **Lixeira de pastas**: adiada para Beta.
- **Guards** `FOLDER_NOT_EMPTY`/`FOLDER_HAS_DOCUMENTS`/`TYPE_IN_USE` passam a contar só itens com `deleted_at IS NULL`.

### 6. ✅ Gap crítico de segurança — **FECHADO** (rebaseline 2026-10-22)

`security/impl/.../interceptor/PermissionInterceptor.java:54-64` **confronta** o código de
`@HasPermission` com os papéis do principal: papel sem o código ⇒ 403; código desconhecido ⇒ 403
(`log.error` + deny, fail-closed). A autorização coarse-grained (L1) **é real** — o gap **G-19** está
**fechado** (prova: `L1EnforcementIT`, `AclSecuritySweepIT`, `TenantIsolationACLIT`).
Referência: `.doc/especificacao-requisitos-ecm.md` gap **G-19**.
*Histórico: até 2026-10-22 esta seção afirmava que o `PermissionInterceptor` validava apenas
`isAuthenticated()` e que a autorização L1 era decorativa.*

---

## Delta ADR-015 — Isolamento estrito da plataforma (2026-09-17)

> **Status**: Aceito (ratificado pelo usuário 2026-09-17). **Revoga a cláusula de bypass de conteúdo do ADR-012/ADR-013** — em particular a afirmação do delta acima (§ *Bounded Context Company* / *Avaliação em 2 camadas*): "`PLATFORM_ADMIN` ignora L2; `PLATFORM_SUPPORT` ignora L2 apenas para READ" e a **RN-07** vigente do épico E1.

### Decisão

- **`PLATFORM_ADMIN` não acessa conteúdo de empresa cliente.** Só gerencia o **cadastro de empresa** (criar/editar/listar/buscar/suspender/reativar) e opera na empresa da plataforma (`atlas-platform`) pelo caminho normal (vínculo `company_user` + L1 + ACL do nó).
- **`PLATFORM_SUPPORT` idem** — não existe mais "READ cross-tenant"; perde qualquer acesso a conteúdo de cliente.
- Acesso a item/empresa de cliente → **404 uniforme** (nunca 403). **404 também quando falta contexto de empresa** (`companyId` nulo).
- Na empresa da plataforma: **sem atalho**; ACL normal (com grant → 200; sem grant → 403).
- Bypasses que **permanecem** (fora de conteúdo): `CompanyServiceImpl` (cadastro, linhas 266/283) e `AuthServiceImpl` (login global, linha 272). Removidos no E1: **9 bypasses de conteúdo** (5 em `document`, 4 em `organization`) + 3 pontos correlatos (`metadata`/`identity`).
- **Membership de cliente**: `PLATFORM_ADMIN` só atribui o **primeiro `COMPANY_ADMIN`** de empresa sem admin ativo (onboarding); depois não lista/navega/gerencia usuários de cliente.
- **Papel de plataforma permanece por vínculo** no E1 (papel global = débito P2).
- **Login global** (sem `company_id`) carrega apenas papéis `PLATFORM_*`, nunca `COMPANY_*`.
- **Seed de demo**: migration idempotente `V20260912008` revoga o vínculo `COMPANY_ADMIN` do `admin@atlas.local` no tenant `atlas-demo` e cria admin próprio do tenant.

### Guard central de tenancy

- `@TenantScoped` (`commons/api`) + `TenantResolver`/`CompanyContextTenantResolver` (`commons`) + `TenantContextInterceptor` (`security/impl`, registrado **após** `PermissionInterceptor`): rota marcada sem contexto de empresa → **404 uniforme** (`return false`).
- `TenantScopedRouteSweepIT`: toda rota `/internal/**` deve ser `@TenantScoped` **ou** estar em allowlist explícita (cadastro de empresa, auth/login/registrations/accept, actuator/health) — rota nova sem classificação **falha o build**.

### Status codes (contrato)

| Situação | HTTP |
|----------|------|
| `PLATFORM_*` tentando conteúdo de cliente | **404** (uniforme) |
| Ausência de contexto de empresa em rota `@TenantScoped` | **404** |
| `PLATFORM_ADMIN` na própria empresa da plataforma **sem grant** | **403** |
| `PLATFORM_ADMIN` na própria empresa da plataforma **com grant** | **200** |
| Rota `/internal/**` sem `@TenantScoped`/allowlist | **falha o build** |

### Trade-off e evolução

- **Suporte perde a leitura de conteúdo de cliente** (trade-off explícito ratificado). Investigar incidente passa a exigir vínculo/grant do tenant ou **impersonation auditada**.
- **Futuro (E9+)**: impersonation com **consentimento + TTL** e trilha de auditoria (substitui o antigo "bypass sem auditoria").
- **Furo real corrigido por este ADR/épico**: token de `atlas-platform` com `PLATFORM_ADMIN` + `findById` sem filtro de empresa permitia leitura/escrita **cross-tenant** (`document`/`organization`/`metadata`/`identity`).
- Tasks: **BE-42..BE-45** (batch **ISO**, antes de F1∥F2 no critical path do E1). Migration nova: **`V20260912008`** (`identity/dbupdate`).


## Delta ADR-021 — Retenção do identificador cross-tenant na auditoria ACL (2026-10-14)

O anti-oracle de sujeito (`acl_audit_event`, `error_code = ACL_SUBJECT_CROSS_TENANT`) retém, de forma **declarada**, o identificador do tenant sondado, pseudonimizado (`subject_user_id` = `company_user.id`), por 7 anos, com finalidade única de rastreabilidade de eventos de segurança (OWASP A09 / LGPD art. 7º IX e art. 46). A linha não é usada para autorização, não é exposta em API e não é copiada para outra tabela. Consumidores **devem** filtrar por `outcome = 'SUCCESS'` (a mesma linha carrega `EVERYONE_EXPOSE` com `outcome = 'REJECTED'`). Reutilizar/retê-lo além disso exige ADR nova. `SubjectTenantIT` é a prova. Detalhe na SPEC §2 ADR-021.


## Delta ADR-024 / ADR-022 rev.3 — ACLL raiz colaborativa + "Meus Documentos" (2026-10-15)

**ADR-024:** a raiz do tenant recebe um grant `EVERYONE` nível **WRITE** com `grant_origin='ROOT_BASELINE'`, avaliado **apenas quando o nó avaliado é o alvo** (`NodePermissionResolver.maxFor`) ⇒ **não propaga** ao conteúdo (todo membro lê/**cria pasta** na raiz; **nunca** DELETE/MANAGE; MANAGE da raiz segue só admin — readiness intacta). Exceção **nominal escopada** ao endurecimento `acl-secure-by-default` (supersede a leitura propagante de `access-control/SPEC.md`). `EVERYONE` de cliente na raiz ⇒ **422**; baseline **imutável** (`PUT` preserva; `DELETE` ⇒ **409**).
**ADR-022 rev.3:** "Meus Documentos" = pasta materializada por usuário, `owner_company_user_id`, provisionada **na mesma transação** do onboarding (evento `TenantMembershipActivated`, listener `MANDATORY` idempotente); **exclusiva do dono** — grupos e `EVERYONE` **negados**; veto server-side walk-up (`PersonalNodeAwareness`) em `replaceAll`/`setInheritance`/`delete`/`move`; pasta **imutável** (422). Backfill M3; hardening M4 `chk_root_parent`.
