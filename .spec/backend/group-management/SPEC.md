# Architecture & Software Specification — Group Management

> **ID**: `group-management`
> **Status**: `Draft`
> **Author**: architect (Principal Engineer)
> **Date**: 2026-09-09
> **Source**: `.spec/backend/group-management/PROPOSAL.md` + Fase 0 Architect/Product/UX
> **Stack**: Java 21 + Spring Boot 4.1.1, PostgreSQL LTS + Flyway, Vue 3 + shadcn-vue + Pinia + i18n

---

## 1. Architecture Decision Records (ADRs)

### ORG-001: Novo bounded context `organization`
- **Decision**: Criar `organization/{api,impl,dbupdate,web/internal}` separado de `identity` e `company`.
- **Context**: `identity` = quem é (User global + CompanyUser membership + Role); `company` = tenant. Grupos são agrupamento funcional por tenant (ex: Financeiro, RH) — conceito organizacional, não identitário. Reuso futuro: departments, teams, hierarchy.
- **Trade-offs**: + coesão, + extração futura p/ microservice sem arrastar auth; − 1 contexto a mais no reactor (custo aceitável, segue padrão company/identity).
- **Consequência**: `organization/api` depende SOMENTE de `commons/api` + `identity/api` via port novo `CompanyUserLookup::findActiveInCompany(companyUserId, companyId)` (a criar no PLAN; sem `impl→impl`; sem import de `company/api` — `company/api` puro sem ports). `CompanyContext` (ThreadLocal + Filter, dono `commons/impl`) consumido SOMENTE em `organization/impl` (service/ensurer) e `organization/web` (filter chain global) — NUNCA em `api/`; controllers sem lógica tenant (só `@HasPermission` + `@Valid`, tenant sai do contexto no service). `bootstrap` agrega `organization-{api,impl,dbupdate,web}` + Flyway location `classpath:db/migration/organization`.

### ORG-002: `group_member → company_user` (membership, não `app_user`)
- **Decision**: FK `group_members.company_user_id → company_user.id` (singular real, V20260903002).
- **Context**: Membro é vínculo tenant-específico; usuário global sem membership não tem existência no tenant.
- **Trade-offs**: + isolamento natural (join já carrega `company_id` p/ validação); + remoção de membro ao desativar vínculo; − lookup extra `company_user` por id a cada add (1 SELECT, aceitável 1/call V1).
- **Regra**: `add` valida `companyUser.companyId == ctx.companyId` e `status == ACTIVE`, senão 404 (cross-tenant uniforme) ou 422 `MEMBER_INACTIVE`.

### ORG-003: Seed SYSTEM `Administradores` lazy, não Flyway estático
- **Decision**: `SystemGroupEnsurer.ensure(companyId)` chamado no início de create/filter/add — `SELECT ... WHERE type=SYSTEM AND code='ADMINISTRADORES'`; se ausente, `INSERT`.
- **Context**: Flyway roda no boot sem conhecer tenants criados em runtime; seed estático só cobriria tenants do migrate.
- **Trade-offs**: + 1 SYSTEM por tenant garantido sob demanda, idempotente, concorrência via `UNIQUE` + catch; − 1 SELECT extra por operação (cacheável futuro via `CachePort atlas:{tenant}:sysgroup`).
- **Regra**: SYSTEM: `name=Administradores`, `code=ADMINISTRADORES`, `type=SYSTEM`, `status=ACTIVE`, imutável (edit/delete/block → 422 `SYSTEM_IMMUTABLE`); remoção último membro ativo → 409 `LAST_ADMIN`.

### ORG-004: Sem bulk V1 + eventos sem broker
- **Decision**: 1 membro por call; `GroupCreated/MemberAdded/MemberRemoved` como domain events síncronos via interface `DomainEventPublisher` (noop/log V1), sem RabbitMQ.
- **Context**: Bulk exige semântica partial-failure + auditoria por item; broker exige outbox + consumer idempotente — ambos over-engineering p/ V1.
- **Trade-offs**: + simplicidade, + auditoria 1:1; − N calls p/ N membros (aceitável V1, bulk vira RF futuro).
- **Contrato futuro**: payload + `idempotencyKey=groupId:memberId:eventVersion` já definidos (§6) p/ plugar RabbitMQ sem mudar `api/`.

---

## 2. Domain Context, Tenant Strategy & Provisioning

- **Bounded Context**: `organization` — agrupamento funcional de memberships por tenant. Owner de `Group` + `GroupMember`. Consumido futuro por `access-control` (grants) e `document` (ACL).
- **System Type**: Core Backend CRUD + membership + UI gestão; sem worker/async V1.
- **Tenant Provisioning**: criar tenant (`company`) não cria grupos; primeiro acesso ao contexto (`ensureSystemGroup`) cria `SYSTEM Administradores`. Nenhum DDL por tenant (row-level).
- **Tenant Lifecycle**: Create → lazy SYSTEM; Suspend (`company BLOCKED`) → grupos legíveis mas `add` bloqueado (member validation falha); Delete/Offboard → cascade `groups + members` por `company_id` (migration FK `ON DELETE CASCADE`).
- **Tenant Strategy**: row-level isolation (`groups.company_id NOT NULL`, FK `company.id`, índice). Resolução central via `CompanyContext` de `commons/impl` (ThreadLocal + `CompanyContextFilter` global), lido SOMENTE na camada impl/web; `api/` recebe `companyId` como parâmetro explícito vindo do service (testável sem ThreadLocal). Nenhum `companyId` em DTO/URL — vem do contexto. Controllers sem `if companyId`. Paginação cap 100 clamp (lição D1: `size>100 → 100`, nunca 400).

---

## 3. Identity & Access Management (IAM)

- **Identity Provider**: Local `AuthenticationProvider` (BCrypt) + `JwtProvider` RS256 com claim `company_id` (herdado identity). Sem mudança.
- **Protocol**: OAuth2-style Bearer JWT; `Authorization: Bearer {token}` obrigatório em todos os 10 endpoints.
- **MFA Strategy**: fora de escopo V1.
- **Session & Token Management**: herdado identity (access curto + refresh rotativo). 401 sem token, 403 sem permissão.
- **RBAC Matrix** (`@HasPermission` por método, tenant-scoped):

| Permissão | Endpoints | Quem tem (seed) |
|-----------|-----------|-----------------|
| `GROUP_READ` | G2 filter, G3 get, G7 list members, G10 groups-by-user | Administradores SYSTEM, TENANT_ADMIN, roles com leitura |
| `GROUP_WRITE` | G1 create, G4 update | Administradores SYSTEM, TENANT_ADMIN |
| `GROUP_DELETE` | G5 delete ?force | Administradores SYSTEM, TENANT_ADMIN |
| `GROUP_BLOCK` | G6 patch status | Administradores SYSTEM, TENANT_ADMIN |
| `GROUP_MANAGE_MEMBERS` | G8 add, G9 remove | Administradores SYSTEM, TENANT_ADMIN |
> **Seed RBAC (ALTA-005)**: `GROUP_*` são catálogo lógico aplicado via `@HasPermission` (enforcement só anotação V1); sem migration de seed V1 — roles existentes `COMPANY_ADMIN/MEMBER` ganham grants por convenção documentada no PLAN; tabela grant/catalog em migration futura ou `access-control`. IT cobre 403 por endpoint.

---

## 4. Security, Key Management (KMS) & Disaster Recovery

- **Threat model (STRIDE leve Fase 0)**:
  - Spoofing: JWT `company_id` falsificado → mitigado por assinatura RS256 + validação `iss/aud/exp/alg` server-side.
  - Tampering: `code`/`type` via PUT → 400 `IMMUTABLE_FIELD`; `company_id` via body → ignorado (contexto manda).
  - Repudiation: `created_by/added_by` do JWT em toda escrita; log segurança em block/delete/force.
  - Info disclosure: cross-tenant → 404 uniforme (não 403); DTOs projeção explícita (sem entidade JPA); `inviteExpiresAt`-like sensível não exposto.
  - DoS: paginação cap 100 clamp + `name/description` Bean Validation + rate limit login herdado; `GET filter` paginado obrigatório.
  - EoP: `@HasPermission` em todos os 10 (inclusive GETs); teste 403 por endpoint no IT.
- **Key Management**: herdado (JWT RS256 via Vault/env; rotação 90d — fora de escopo detalhar aqui).
- **BDR**: backup PITR PostgreSQL herdado; RTO/RPO herdados infra. `groups`/`group_members` cobertos pelo backup global (sem policy própria).
- **A01/API1/API5**: server-side authz por método; ownership (`company_id` match) em toda operação por ID; `default-deny`.
- **Decisões H1-H6 (security-review)**:
  - H1 rate-limit escrita: herdar padrão identity (InMemory `RateLimiterPort` V1, sem Bucket4j novo): `POST/PUT/PATCH/DELETE /groups` + `POST members` 10/min por IP+user → 429 com `Retry-After` (herdado `GlobalExceptionHandler`); wiring declarado no PLAN.
  - H2 audit: SLF4J estruturado (`log.info group_action={} group_id={} company_id={} by={}`) em create/update/delete/block/force/add/remove V1 (tabela `audit` futura consome eventos §6).
  - H3 PII: lista membros (G7) exibe email mascarado por default (`j***@***`); email completo só no drawer/detalhe autenticado `GROUP_READ` (minimização LGPD; uso interno justificado).
  - H4 force-guard: DELETE `force` com `memberCount > 500` → 422 + WARN audit (anti-apagão acidental; abaixo disso 204).
  - H5 G10 ownership: não-admin (`GROUP_READ` sem `GROUP_MANAGE_MEMBERS`) lista SOMENTE próprios grupos (service força filtro `member=me` via `CompanyContext` userId); admin/TENANT_ADMIN vê todos do tenant.
  - H6 code normalização: `Normalizer.normalize(code, NFD).replaceAll("\\p{M}","")` antes de UPPER_SNAKE (evita `FINÂNCEIRO` → byte lixo; `ç/ã` viram `C/A`).

---

## 5. Data Model & Concurrency

### Entity-Relationship Diagram (ERD)

```mermaid
erDiagram
    company ||--o{ groups : "tenant"
    company ||--o{ company_user : "membership"
    groups ||--o{ group_members : "has"
    company_user ||--o{ group_members : "member"
    groups {
        uuid id PK
        uuid company_id FK
        varchar name
        varchar description
        varchar code
        varchar status
        varchar type
        uuid created_by
        timestamptz created_at
        timestamptz updated_at
    }
    group_members {
        uuid group_id FK
        uuid company_user_id FK
        uuid added_by
        timestamp added_at
    }
```

### DDL (planejado — `V20260909001__create_organization.sql` — pin sem colisão: 20260909 > 20260903002, ordem Flyway por version)

```sql
CREATE TABLE IF NOT EXISTS groups (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(500),
    code VARCHAR(60) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CONSTRAINT chk_groups_status CHECK (status IN ('ACTIVE','BLOCKED')),
    type VARCHAR(20) NOT NULL DEFAULT 'CUSTOM' CONSTRAINT chk_groups_type CHECK (type IN ('SYSTEM','CUSTOM')),
    created_by UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_groups_company_code UNIQUE (company_id, code)
);
CREATE INDEX IF NOT EXISTS idx_groups_company ON groups(company_id);
CREATE TABLE IF NOT EXISTS group_members (
    group_id UUID NOT NULL REFERENCES groups(id) ON DELETE CASCADE,
    company_user_id UUID NOT NULL REFERENCES company_user(id) ON DELETE CASCADE,
    added_by UUID,
    added_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (group_id, company_user_id)
);
CREATE INDEX IF NOT EXISTS idx_gm_group ON group_members(group_id);
CREATE INDEX IF NOT EXISTS idx_gm_user ON group_members(company_user_id);
```

> **Offboard intencional**: `groups.company_id ON DELETE CASCADE` + cascades de `group_members` (`group_id` e `company_user_id`) — delete de `company` remove grupos + memberships; remoção de `company_user` remove seus vínculos (coberto por IT). `company_user.company_id` segue `RESTRICT` (protege tenant com vínculos). `code` normalizado em service (ver abaixo).

`code` normalizado `UPPER_SNAKE` em service (`trim().toUpperCase().replaceAll("[^A-Z0-9]+","_")`, regex `^[A-Z0-9_]{2,60}$`).
`status ∈ {ACTIVE,BLOCKED}`, `type ∈ {SYSTEM,CUSTOM}` — enums em arquivos próprios.

### Concurrency & Consistency

| Entity | Operation | Strategy | Rationale |
|--------|-----------|----------|-----------|
| groups | create | Optimistic via `UNIQUE` + catch `DataIntegrityViolation` → 409 | evita lock; race duplo POST resolvida no DB |
| groups | update | Optimistic (`updated_at` check opcional V1; last-write-wins aceito) | baixa contenção; PUT completo |
| group_members | add | PK composta como guarda idempotência + catch → 409 `ALREADY_MEMBER` | sem lock |
| SYSTEM seed | ensure | `SELECT`-then-`INSERT` + catch UNIQUE → re-`SELECT` | concorrência boot resolvida no DB |

---

## 6. Event Model, Integrations & Messaging Isolation

- **Messaging Isolation**: V1 síncrono, sem tópico/fila. Payloads já tenant-aware (`companyId` em todo evento) p/ futuro sem leak.
- **Delivery Guarantee**: V1 at-most-once in-process (interface `DomainEventPublisher.publish(event)` noop/log). Outbox + RabbitMQ = follow-up (fila `durable`, consumer idempotente por `idempotencyKey`).
- **Event Registry**:

| Event Name | Producer | Consumer(s) | Payload Structure | Idempotency Key |
|------------|----------|-------------|-------------------|-----------------|
| `GroupCreated` | organization/impl | (futuro) audit, notification | `{eventId, v:1, companyId, groupId, code, type, by, at}` | `{groupId}:v1` |
| `MemberAdded` | organization/impl | (futuro) audit | `{eventId, v:1, companyId, groupId, companyUserId, by, at}` | `{groupId}:{userId}:added:v1` |
| `MemberRemoved` | organization/impl | (futuro) audit | `{eventId, v:1, companyId, groupId, companyUserId, by, at}` | `{groupId}:{userId}:removed:v1` |

---

## 7. Invariants & Property-Based Testing (PBT)

### 7.1 Entity Invariants

| Entity | Property (Invariant) | Description |
|--------|----------------------|-------------|
| Group | `code` imutável | `code` após create nunca muda; PUT com `code` ≠ atual → 400 `IMMUTABLE_FIELD` |
| Group | `type` imutável | `type` após create nunca muda; PUT com `type` → 400 |
| Group | `UNIQUE(company_id,code)` | nunca dois grupos mesmo tenant mesmo code (normalizado) |
| Group | SYSTEM imutável | `type==SYSTEM` → update/delete/block → 422 `SYSTEM_IMMUTABLE` |
| Group | `name` 2-120, `description` ≤500 | Bean Validation; violação → 400/406 padrão projeto |
| GroupMember | unicidade par | nunca `(group_id, company_user_id)` duplicado → 409 `ALREADY_MEMBER` |
| GroupMember | membro ativo mesmo tenant | `companyUser.companyId == ctx && status==ACTIVE`, senão 404 / 422 `MEMBER_INACTIVE` |
| Group | LAST_ADMIN | SYSTEM `Administradores` sempre tem ≥1 membro ativo; remover último → 409 `LAST_ADMIN` |
| Group | tenant escopado | toda leitura/escrita filtra `company_id == ctx`; fora → 404 |

### 7.2 Workflow & State Invariants

- **Status**: `ACTIVE ↔ BLOCKED` só via `PATCH status` (`GROUP_BLOCK`) e só CUSTOM; `BLOCKED` não deleta membros.
- **Delete**: CUSTOM vazio → 204; CUSTOM com membros sem `force` → 409 `GROUP_NOT_EMPTY`; com `force=true` → deleta membros + grupo 204 (irreversível, ConfirmDialog).
- **Code/type**: nunca transitam; tentativa = 400, não silently ignored.

### 7.3 Generator Constraints (Testing Data)

| Field | Type | Range / Regex / Constraint | PBT Goal |
|-------|------|---------------------------|----------|
| code | String | `^[A-Z0-9_]{2,60}$`, normalizar de `^[a-zA-Z0-9 \-]{2,120}$` | normalização idempotente + unicidade |
| name | String | 2-120 chars | limites 1/2/120/121 |
| description | String | ≤500 | 499/500/501 |
| page/size | int | `size` clamp 1-100, `page` ≥0 | `size=500 → 100` sem 400 (D1) |
| force | boolean | query opt default false | matriz vazio/não-vazio × force |

---

## 8. Functional Requirements & Core Journeys

### RFs (Product Fase 0; Must = RF1/2/7/8/9/10/11/12)

| ID | Requisito | MoSCoW | Ajuste |
|----|-----------|--------|--------|
| RF1 | Criar grupo CUSTOM (`name`, `description?`, `code`) → 201 | Must | code normalizado UPPER_SNAKE |
| RF2 | Listar/filtrar grupos paginado (`q`, `status`, `type`, `page/size/sort`) + `memberCount` | Must | cap 100 clamp (D1) |
| RF3 | Buscar grupo por id (+ `memberCount`) → 200 / 404 | Should | — |
| RF4 | Atualizar grupo (`name`, `description`, via PUT; `code`/`type` → 400) | Should | V2 IMMUTABLE_FIELD |
| RF5 | Deletar grupo (`?force=false` default; não-vazio sem force → 409; force → 204 cascade) | Should | V1 force |
| RF6 | Bloquear/desbloquear (`PATCH status`) só CUSTOM | Should | SYSTEM → 422 |
| RF7 | Adicionar membro (`companyUserId`, 1/call) → 201 / 409 / 422 / 404 | Must | V3 sem bulk |
| RF8 | Remover membro → 204 / 404 / 409 LAST_ADMIN | Must | — |
| RF9 | Listar membros do grupo (paginado + search + projeção `company_user+app_user` 1 query sem N+1 via port `CompanyUserLookup`) | Must | ALTA-003 |
| RF10 | Listar grupos de um usuário (`GET /company-users/{id}/groups` paginado `page/size/sort`) | Must | reverse lookup paginado (ALTA-004); não-admin só próprios (H5) |
| RF11 | Seed lazy SYSTEM `Administradores` por tenant | Must | ADR ORG-003 |
| RF12 | Isolamento tenant + audit (`created_by/at`, `added_by/at`) | Must | 404 cross-tenant |

### RNs

RN1 `code` UPPER_SNAKE `^[A-Z0-9_]{2,60}$`, único por `(company_id)`, imutável. RN2 `name` 2-120, `description` ≤500. RN3 `type` SYSTEM imutável total. RN4 `status` ACTIVE/BLOCKED. RN5 membro = `company_user` ACTIVE mesmo tenant. RN6 sem duplicata. RN7 delete guard `GROUP_NOT_EMPTY` sem force. RN8 `LAST_ADMIN`. RN9 isolamento via `CompanyContext`.

### BDDs (12, Product Fase 0 — 8 herdados + 4 ALTA-002)

1. Criar CUSTOM válido → 201 com code normalizado (`financeiro q1` → `FINANCEIRO_Q1`).
2. Criar code duplicado mesmo tenant → 409 `GROUP_CODE_EXISTS`; outro tenant → 201.
3. PUT com `code`/`type` alterados → 400 `IMMUTABLE_FIELD`, nada persiste.
4. DELETE grupo com membros sem force → 409 `GROUP_NOT_EMPTY` com `memberCount`; com `force=true` → 204 e membros zerados.
5. Editar/deletar/bloquear SYSTEM → 422 `SYSTEM_IMMUTABLE` em todos.
6. Add membro inativo → 422 `MEMBER_INACTIVE`; add duplicado → 409 `ALREADY_MEMBER`; add usuário outro tenant → 404.
7. Remover último membro ativo de SYSTEM Administradores → 409 `LAST_ADMIN`.
8. Filtro `size=500` → 200 com `size=100` efetivo; cross-tenant GET → 404.
9. GET grupo por id retorna `memberCount` consistente com `COUNT(group_members)` (RF3 detalhe).
10. GET members paginado (`page/size`, search nome/email) em 1 query com JOIN `company_user+app_user`, sem N+1 (RF9).
11. GET groups-by-user paginado (`page/size` default 20, cap 100 clamp) — só grupos do tenant do contexto (RF10).
12. Seed SYSTEM idempotente: 2 creates concorrentes mesmo tenant → 1 grupo `ADMINISTRADORES` + 2×201, sem duplicata (`UNIQUE` + catch + re-`SELECT`) (RF11).

### Journeys

```mermaid
journey
    title Admin gerencia grupos
    section Descobrir
    Abrir /groups: 5: Admin
    Buscar grupo: 5: Admin
    section Gerir
    Criar grupo: 4: Admin
    Abrir drawer membros: 5: Admin
    Adicionar membro: 4: Admin
    Remover membro: 4: Admin
    section Proteger
    Tentar editar SYSTEM: 3: Admin
    Deletar com force: 3: Admin
```

---

## 9. API Contracts, DTOs & Error Codes

Base: `/internal/v1` (padrão company/identity). `company_id` nunca em URL/body — vem de `CompanyContext`. Paginação: `page ≥0`, `size` clamp 1-100 (D1).

| # | Método + Path | Permissão | 2xx | Erros |
|---|---------------|-----------|-----|-------|
| G1 | `POST /internal/v1/groups` | `GROUP_WRITE` | 201 GroupResponseDTO | 400 validation/IMMUTABLE n/a, 409 GROUP_CODE_EXISTS, 401/403 |
| G2 | `GET /internal/v1/groups/filter?q=&status=&type=&page=&size=&sort=` | `GROUP_READ` | 200 Page<GroupResponseDTO+memberCount> | 401/403 |
| G3 | `GET /internal/v1/groups/{id}` | `GROUP_READ` | 200 GroupResponseDTO | 404, 401/403 |
| G4 | `PUT /internal/v1/groups/{id}` | `GROUP_WRITE` | 200 GroupResponseDTO | 400 IMMUTABLE_FIELD/validation, 404, 422 SYSTEM_IMMUTABLE |
| G5 | `DELETE /internal/v1/groups/{id}?force=false` | `GROUP_DELETE` | 204 | 404, 409 GROUP_NOT_EMPTY, 422 SYSTEM_IMMUTABLE |
| G6 | `PATCH /internal/v1/groups/{id}/status` `{status}` | `GROUP_BLOCK` | 200 GroupResponseDTO | 404, 422 SYSTEM_IMMUTABLE |
| G7 | `GET /internal/v1/groups/{id}/members?page=&size=` | `GROUP_READ` | 200 Page<MemberResponseDTO> | 404 |
| G8 | `POST /internal/v1/groups/{id}/members` `{companyUserId}` | `GROUP_MANAGE_MEMBERS` | 201 MemberResponseDTO | 404 group/user cross, 409 ALREADY_MEMBER, 422 MEMBER_INACTIVE |
| G9 | `DELETE /internal/v1/groups/{id}/members/{companyUserId}` | `GROUP_MANAGE_MEMBERS` | 204 | 404, 409 LAST_ADMIN |
| G10 | `GET /internal/v1/company-users/{companyUserId}/groups?page=&size=&sort=` | `GROUP_READ` | 200 Page<GroupResponseDTO> | 404 cross-tenant |

### DTOs

```java
// Input
GroupSaveDTO { @Size(2,120) String name; @Size(max=500) String description; @Pattern(UPPER_SNAKE) String code; }
GroupUpdateDTO { @Size(2,120) String name; @Size(max=500) String description; /* SEM code/type — Jackson FAIL_ON_UNKNOWN_PROPERTIES=true → body com code/type → 400 IMMUTABLE_FIELD fail-fast, nunca silent-ignore */ }
GroupStatusDTO { @Pattern(ACTIVE|BLOCKED) String status; }
MemberSaveDTO { @NotNull UUID companyUserId; }
// Response
GroupResponseDTO { UUID id; String name; String description; String code; String status; String type; long memberCount; UUID createdBy; LocalDateTime createdAt/updatedAt; }
MemberResponseDTO { UUID companyUserId; String userName; String userEmail(mascarado na lista, completo no detalhe — H3); String membershipStatus; UUID addedBy; LocalDateTime addedAt; }
> **ALTA-003**: port novo `CompanyUserLookup` em `identity/api/service` (`findActiveInCompany(companyUserId, companyId): CompanyUser` + `resolveUsers`) — impl no PLAN (identity/impl ou via `CompanyUserService` existente); projeção resolvida em 1 query com JOIN `company_user+app_user` (ou `resolveUsersByIds` batch), sem N+1; `open-in-view=false` respeitado. `GroupMemberEntity` usa `@IdClass`/`@EmbeddedId` (PK composta, sem herdar id único de `BaseEntity`) — `SchemaAlignmentTest` cobre `group_id/company_user_id/added_by/added_at`.
```

### Jackson fail-fast (ALTA-001)
- Mapper web com `FAIL_ON_UNKNOWN_PROPERTIES=true`; `HttpMessageNotReadable` (unknown `code`/`type` no PUT) mapeado no PLAN para 400 `IMMUTABLE_FIELD` via handler dedicado (projeto usa 400 validação, não 406). Service mantém dupla-checagem quando payload bruto presente.

### Error codes (HTTP + `errorCode` corpo)

| Code | HTTP | Quando |
|------|------|--------|
| `SYSTEM_IMMUTABLE` | 422 | edit/delete/block em `type==SYSTEM` |
| `GROUP_CODE_EXISTS` | 409 | `UNIQUE(company_id,code)` violado (inclui race) |
| `ALREADY_MEMBER` | 409 | par `(group,user)` duplicado |
| `MEMBER_INACTIVE` | 422 | `company_user` BLOCKED ou sem vínculo ativo |
| `GROUP_NOT_EMPTY` | 409 | DELETE sem force com `memberCount>0` (corpo inclui `memberCount`) |
| `LAST_ADMIN` | 409 | remover último membro ativo do SYSTEM |
| `IMMUTABLE_FIELD` | 400 | PUT com `code`/`type` divergentes |
| padrão | 400/401/403/404/409/422 | validation/authz/not-found/conflict/unprocessable (404 cross-tenant uniforme; validação Bean → 400 neste projeto, não 406) |
| `TOO_MANY_MEMBERS` | 422 | DELETE `force` com `memberCount > 500` (H4 anti-apagão; corpo `{message,status,memberCount}`) |
> **Handler**: erros via `security/impl GlobalExceptionHandler` (`BaseException→httpStatus`: 404/409/422 do ex; `ObjectNotFound→404`; `Domain→400`; Bean/`ConstraintViolation`/`HttpMessageNotReadable`→400; 429/423 com `Retry-After`; catch-all 500). `GROUP_NOT_EMPTY` corpo `{message,status,memberCount}`.
> **Enums**: `GroupStatus{ACTIVE,BLOCKED}` + `GroupType{SYSTEM,CUSTOM}` em arquivos próprios, `@Enumerated(STRING)` (nunca ordinal).

### Módulos físicos (4, padrão)

```
backend/organization/{api,impl,dbupdate,web}  // web/internal/v1 controllers
api: domain/Group, vo/GroupCode, service/GroupService + MemberService, exceptions/*, converter/GroupConverter
impl: entity/GroupEntity + GroupMemberEntity, repository/GroupRepository (AbstractRepository) + GroupMemberRepository, service/*Impl, context/SystemGroupEnsurer
dbupdate: src/main/resources/db/migration/organization/V20260909001__create_organization.sql (pin sem colisão; locations += classpath:db/migration/organization)
web/internal: controller/GroupControllerV1 + GroupMemberControllerV1, dto/*, mapper/*
bootstrap: + `organization-api/impl/dbupdate/web` + flyway location `classpath:db/migration/organization` (application.properties 3→4 locations)
```

### Test Strategy
- Unit (`impl/src/test`): `GroupServiceImplTest` (happy + SYSTEM_IMMUTABLE + GROUP_CODE_EXISTS + IMMUTABLE_FIELD + LAST_ADMIN + MEMBER_INACTIVE + GROUP_NOT_EMPTY), `GroupCodeTest` (normalização/regex), converters via `of()` nunca mock; coverage service ≥80%, domain ≥90%.
- Integration (`*IT` MockMvc standalone com advice real `security/impl GlobalExceptionHandler`, padrão `CompanyControllerIT` + `GlobalExceptionHandlerTest` 5/5 — evoluindo p/ suite completa `integration-test/` quando scaffoldado): 10 endpoints × (2xx + 400/404/409/422 + 401/403 + cross-tenant 404 + G10 ownership H5 + force>500 H4 + seed concorrente BDD#12); `memberCount` COUNT sem N+1; `size=500` clamp 200.
- Gate: `SchemaAlignmentTest` (toda `@Column` ↔ migration, pinos `created_by`, JSONB n/a) verde antes de IT/boot.

---

## 10. Frontend (espelho vinculante do parecer UX)

- **Rotas/nav**: `/groups` (lista, `GROUP_READ`), drawer/modal sem rota; nav `Organização > Grupos` após Usuários; guard `GROUP_READ`, sem permissão → 403 view.
- **GroupListView** (clone UserListView): `BaseSearchFilter` (q + status + type) + `BaseDataTable` (colunas nome, code mono, type badge, status badge, memberCount link→drawer, ações editar/membros/bloquear/excluir); paginação server-side cap 100; estados loading (`Skeleton`) / empty / error; badges: SYSTEM green, CUSTOM cyan, ACTIVE green, BLOCKED red.
- **GroupFormModal**: campos nome (2-120, contador) + descrição (≤500, contador) + code (só create, hint UPPER_SNAKE auto, edit mostra readonly + tooltip imutável); vee-validate+zod espelhando Bean Validation; erro `IMMUTABLE_FIELD`/`GROUP_CODE_EXISTS` → toast + field error.
- **GroupMembersDrawer** (480px `Sheet` direita): header grupo + badges; busca client; lista membros (avatar inicial, nome, email, status chip, botão remover com confirm); footer add (select usuário ativo tenant + botão, 1/call); remover último SYSTEM → 409 toast `LAST_ADMIN`.
- **ConfirmDialog delete**: mostra `memberCount`; checkbox `force` ("Entendo, irreversível") habilita confirmar quando `count>0`; SYSTEM → botão desabilitado + tooltip.
- **Componentes novos**: `ui/Badge`, `ui/Sheet`, `ui/ConfirmDialog` (shadcn-vue CLI) + `Button` variant `danger`.
- **Store/service**: `src/modules/groups/{model,service/store,pages,components}`; Pinia `useGroupStore` (page, current, members) + `GroupService` axios `/api/internal/v1/groups`; Vue Query opcional cache.
- **i18n keys** (`groups.*`, `members.*`, PT-BR completo + en-US): `groups.title/list/search/status/type/actions/create/edit/delete/members/block/unblock`, `groups.fields.{name,description,code}`, `groups.badges.{SYSTEM,CUSTOM,ACTIVE,BLOCKED}`, `groups.errors.{SYSTEM_IMMUTABLE,GROUP_CODE_EXISTS,GROUP_NOT_EMPTY,LAST_ADMIN,IMMUTABLE_FIELD}`, `members.{title,search,add,remove,empty,added,removed}`, `members.errors.{ALREADY_MEMBER,MEMBER_INACTIVE}`. Zero literal fora locale (review flagra).
- **a11y/vis**: WCAG AA (focus visível, aria-labels inputs/botões/drawer/modal, contraste, teclado Esc fecha, focus trap modal/drawer); 1280×800 + 375×800 sem quebra; dark mode; debounce search 300ms; lazy route.

---

## Delta Specs

> **Feature ID**: `group-management`
> **SPEC Source**: `.spec/backend/group-management/SPEC.md`

### Delta: `.doc/especificacao-sistema.md`
#### MODIFIED
> **Seção alvo**: `§6 SSoT`
```
Adicionar contexto organization: Group (RF1-RF6, RN1-RN4) + GroupMember (RF7-RF10, RN5-RN8) + seed SYSTEM (RF11) + isolamento (RF12/RN9); ajustes V1 DELETE ?force, V2 IMMUTABLE_FIELD, V3 sem bulk; 7 error codes.
```

### Delta: `.doc/arquitetura-backend.md`
#### MODIFIED
> **Seção alvo**: `bounded contexts`
```
Adicionar organization/{api,impl,dbupdate,web/internal}; api→commons/api + identity/api (port CompanyUserLookup, sem company/api); impl→commons/impl (CompanyContext ThreadLocal+Filter, só impl/web, nunca api); web→security (@HasPermission); bootstrap agrega 4 + flyway location organization; eventos GroupCreated/MemberAdded sem broker V1.
```

### Delta: `.agents/rules/db-migration-flyway.md`
#### MODIFIED
> **Seção alvo**: `Ordem das Migrations`
```
Linha 003b organization (V20260909001, posterior a 20260903002, sem renumeração de aplicadas; groups + group_members, UNIQUE(company_id,code), CHECKs status/type, TIMESTAMPTZ+NOWNOW()) entre identity(002) e access-control(004); locations += classpath:db/migration/organization.
```

### Delta: `AGENTS.md`
#### MODIFIED
> **Seção alvo**: `Repo Layout / Estado atual`
```
 organization/ api/impl/dbupdate/web/internal (group-management SDD Fase 1: PROPOSAL+SPEC, sem src); bootstrap passa a agregar organization-* (quando PLAN/TASKS implementar).
```

### Delta: `.agents/rules/security-standard.md`
#### ADDED
```
Exemplo A01/API5: GROUP_READ/WRITE/DELETE/BLOCK/MANAGE_MEMBERS com @HasPermission nos 10 endpoints; cross-tenant → 404 uniforme; PUT code/type → 400 IMMUTABLE_FIELD.
```
> **Inserir após**: `seção A01 — Broken Access Control`

### Resumo do Impacto

| Documento | ADDED | MODIFIED | REMOVED |
|-----------|-------|----------|---------|
| `.doc/especificacao-sistema.md` | 0 | 1 | 0 |
| `.doc/arquitetura-backend.md` | 0 | 1 | 0 |
| `.agents/rules/db-migration-flyway.md` | 0 | 1 | 0 |
| `AGENTS.md` | 0 | 1 | 0 |
| `.agents/rules/security-standard.md` | 1 | 0 | 0 |
