# Change Proposal: Group Management

> **ID**: `group-management`
> **Status**: `Under Review`
> **Author**: architect (Principal Engineer)
> **Date**: 2026-09-09
> **Source**: Fase 0 — Architect + Product + UX pareceres consolidados (delegação SDD Fase 1)

---

## 1. Problem Statement

- **Contexto**: Atlas ECM tem `identity` (User global + CompanyUser membership + Role) e `company` (tenant), mas não tem agrupamento funcional de usuários por tenant. Permissões futuras (ACL documento, workflow) precisam de alvo coletivo além de USER/ROLE/DEPARTMENT.
- **Impacto atual**: sem grupos, todo grant é individual ou via role grosseira; onboarding de departamento/equipe exige N operações manuais; impossível expressar "Financeiro pode ler Doc X" sem criar role nova. Bloqueia access-control e document ACL.
- **Evidência**: Architect Fase 0 (novo contexto `organization` planejado, ERD group + group_member→company_user); Product Fase 0 (RF1-RF12, RN1-RN9, 8 BDDs); UX parecer vinculante (GroupListView clone UserListView + drawer + modal).

---

## 2. Proposed Solution

**Resumo**: Criar bounded context `organization` V1 com entidade `Group` por tenant + membership `GroupMember` → `company_user`, 10 endpoints `GROUP_*` sob RBAC, seed lazy `SYSTEM Administradores`, UI completa (lista + modal + drawer + confirm force).

**Abordagem**:
- Novo contexto `organization/{api,impl,dbupdate,web/internal}` — não estender `identity` (ADR ORG-001). Módulos seguem padrão company/identity: `api` puro (sem infra), `impl` JPA + adapters, `dbupdate` Flyway, `web/internal` controllers + DTOs + mappers.
- Modelo: `groups(id, company_id FK, name, description, code UPPER_SNAKE único por tenant imutável, status ACTIVE/BLOCKED, type SYSTEM/CUSTOM, created_by/at/updated_at)` + `group_members(group_id, company_user_id, added_by/at)` PK composta, FK → `company_user` (ADR ORG-002, membership-level não global user).
- `UNIQUE(company_id, code)` em DB + validação service. `code`/`type` imutáveis após criação — PUT com esses campos → 400 `IMMUTABLE_FIELD` (ajuste V2).
- Seed `SYSTEM Administradores` lazy por tenant no primeiro acesso ao contexto (service ensureSystemGroup), não seed estático Flyway (ADR ORG-003).
- DELETE com `?force=false` default: grupo não-vazio sem force → 409 `GROUP_NOT_EMPTY`; `force=true` remove memberships e deleta (ajuste V1). SYSTEM nunca deleta/bloqueia/edita → 422 `SYSTEM_IMMUTABLE`.
- Sem bulk V1: 1 membro por call (ajuste V3) — simplifica auditoria e evita partial-failure.
- Tenant isolation via `CompanyContext` ThreadLocal + `CompanyContextFilter` (padrão company); todo query escopada por `company_id`; cross-tenant → 404 uniforme (anti-IDOR/leak).
- RBAC: 10 endpoints guardados por `@HasPermission GROUP_*` (`GROUP_READ/WRITE/DELETE/BLOCK/MANAGE_MEMBERS` — ver SPEC §3). STRIDE leve Fase 0 aplicado.
- Frontend espelho (SPEC §10): GroupListView clone UserListView, GroupFormModal, GroupMembersDrawer 480px, ConfirmDialog force, i18n `groups.*` + `members.*` PT-BR, WCAG AA, 375/1280 + dark.
- Eventos `GroupCreated/MemberAdded/MemberRemoved` modelados como domain events síncronos V1, sem broker (RabbitMQ futuro) — interface `DomainEventPublisher` noop/log.

- **Alternativas descartadas e por quê**:
  - Estender `identity` com Group entity — rejeitado: viola bounded context (identity = quem é; organization = como se agrupam); acoplaria role/user a grouping funcional.
  - `group_member → app_user` global — rejeitado: membership é por tenant; usuário global sem vínculo não pode ser membro; quebraria isolamento.
  - Seed Flyway estático do grupo SYSTEM — rejeitado: Flyway não conhece tenants criados em runtime; lazy garante 1 SYSTEM por tenant sob demanda.
  - Bulk add/remove V1 — rejeitado (V3): transação parcial + auditoria por item aumentam complexidade; 1/call suficiente para V1.

---

## 3. Scope

### In Scope
- [ ] Backend `organization` 4 módulos: `api` (Group domain, GroupService, VOs Code/Name, exceptions, specs), `impl` (GroupEntity, GroupMemberEntity, GroupServiceImpl, AbstractRepository, SystemGroupEnsurer), `dbupdate` (V{YYYYMMDD}NNN__create_organization.sql), `web/internal` (GroupControllerV1 + MemberControllerV1 + DTOs + mappers + `*IT` padrão standalone MockMvc)
- [ ] RF Must: RF1 create, RF2 filter/paginado cap 100 clamp (lição D1), RF7 add member, RF8 remove member, RF9 list members, RF10 groups-by-user, RF11 seed SYSTEM lazy, RF12 tenant isolation + audit
- [ ] RF Should V1 (incluídos por completude): RF3 get by id, RF4 update, RF5 delete ?force, RF6 block/unblock
- [ ] RN1-RN9 enforcement + 7 códigos erro (SYSTEM_IMMUTABLE, GROUP_CODE_EXISTS, ALREADY_MEMBER, MEMBER_INACTIVE, GROUP_NOT_EMPTY, LAST_ADMIN, IMMUTABLE_FIELD)
- [ ] Frontend: GroupListView, GroupFormModal, GroupMembersDrawer, ConfirmDialog force, Badge/Sheet novos, rotas `/groups`, nav, i18n PT-BR, a11y AA
- [ ] SchemaAlignmentTest gate (entidade×migration) + paginação cap 100 clamp
- [ ] Delta Specs (SSoT §6 Product): impacto em `.doc/`/regras

### Out of Scope
- Bulk add/remove membros (V3 — 1 por call V1)
- Edição de `code`/`type` após criação (imutáveis — 400)
- Integração ACL documento / workflow grants (consumidores futuros; eventos sem broker V1)
- Departments/teams hierarchy (futuro; só groups V1)
- RabbitMQ/Solr/Redis wiring real (interfaces + noop V1)
- GROUP permission resolution em runtime (RBAC enforcement no endpoint; avaliação de acesso a documento = access-control futuro)

---

## 4. Architecture Impact

| Aspecto | Impacto | ADR Necessário? |
|---------|---------|-----------------|
| Backend (módulos afetados) | NOVO `organization/api,impl,dbupdate,web/internal`; depende `commons/api+impl`, `company/api` (CompanyContext), `identity/api` (CompanyUser lookup); `bootstrap` agrega + Flyway location | Sim (ORG-001..004) |
| Frontend (componentes/stores) | `src/modules/groups/`: GroupListView, GroupFormModal, GroupMembersDrawer, groups store (Pinia) + service; novos `ui/Badge,ui/Sheet,ui/ConfirmDialog` + Button danger | Não (espelho UX parecer) |
| Banco de dados (migrations) | `V{YYYYMMDD}NNN__create_organization.sql`: `groups` + `group_members` + `UNIQUE(company_id,code)` + índices FK; location `classpath:db/migration/organization` | Não |
| Multi-tenancy | Row-level `company_id`; `CompanyContext` escopo obrigatório; cross-tenant 404; `SchemaAlignmentTest` gate | Sim (ORG-001) |
| Segurança / RBAC | 5 permissões `GROUP_READ/WRITE/DELETE/BLOCK/MANAGE_MEMBERS`; `@HasPermission` nos 10 endpoints; STRIDE leve | Sim |
| Eventos (Kafka/async) | `GroupCreated/MemberAdded/MemberRemoved` domain events síncronos V1, sem broker; payload + idempotency key definidos p/ futuro RabbitMQ | Sim (ORG-004) |

---

## 5. Delta Preview

| Documento Alvo | Tipo de Mudança | Seção Afetada |
|----------------|-----------------|---------------|
| `.doc/especificacao-sistema.md` | MODIFIED | §6 SSoT — adicionar contexto organization + RF/RN group |
| `.doc/arquitetura-backend.md` | MODIFIED | bounded contexts — adicionar organization (4 módulos + dependências) |
| `.agents/rules/db-migration-flyway.md` | MODIFIED | ordem migrations — linha organization (003) + location |
| `AGENTS.md` | MODIFIED | Repo Layout — organization + estado atual |
| `.agents/rules/security-standard.md` | ADDED | GROUP_* permissões em A01/API5 (exemplo) |

---

## 6. Risk Assessment

| Risco | Probabilidade | Impacto | Mitigação |
|-------|---------------|---------|-----------|
| Cross-tenant leak via member add (user de outro tenant) | Média | Alto | Validar `company_user.company_id == ctx` em service; 404 uniforme; IT tenant-isolation obrigatório |
| LAST_ADMIN lockout (remover último admin SYSTEM) | Baixa | Alto | Guard `LAST_ADMIN` 409; IT dedicado; ConfirmDialog deixa claro irreversibilidade |
| N+1 em list com memberCount | Média | Médio | `memberCount` via `COUNT GROUP BY` / `@EntityGraph` + paginação cap 100 clamp (lição D1); nunca `size()` lazy em loop |
| `code` race (duplo POST simultâneo) | Baixa | Médio | `UNIQUE(company_id,code)` DB como guarda final + mapear `DataIntegrityViolation` → 409 GROUP_CODE_EXISTS |
| Scope creep (bulk/hierarchy/ACL) | Média | Médio | V3 explícito out-of-scope; SPEC §8 trava invariantes; PLAN deve rejeitar tasks bulk |
| Frontend diverge do padrão UserListView | Baixa | Baixo | SPEC §10 espelho vinculante + screenshots harness; review flagra string fora i18n |

---

## 7. Success Criteria

- [ ] Grupo CUSTOM criado via POST → 201 com `code` normalizado UPPER_SNAKE (funcional)
- [ ] Filtro paginado `size=500` → 200 clampado a 100, sem 400 (lição D1) (funcional)
- [ ] PUT com `code`/`type` → 400 IMMUTABLE_FIELD (funcional)
- [ ] DELETE grupo com membros sem force → 409 GROUP_NOT_EMPTY; com `force=true` → 204 (funcional)
- [ ] Remover último membro SYSTEM Administradores → 409 LAST_ADMIN (funcional)
- [ ] Sistema SYSTEM não edita/deleta/bloqueia → 422 SYSTEM_IMMUTABLE (funcional)
- [ ] Membro inativo (company_user BLOCKED) → 422 MEMBER_INACTIVE (funcional)
- [ ] `mvn test -pl organization/impl -am` + `SchemaAlignmentTest` verdes; coverage service ≥80%, domain ≥90% (técnico)
- [ ] `*IT` 10 endpoints: 2xx + 400/404/409 + 401/403 + tenant-isolation (técnico)
- [ ] Frontend: GroupListView renderiza badges + memberCount link→drawer, drawer add/remove, i18n PT-BR, console 0 erros (qualidade)

---

## 8. Completion Metadata

- **Archived on**: —
- **Duration**: —
- **Archive path**: —
- **Files changed**: —
