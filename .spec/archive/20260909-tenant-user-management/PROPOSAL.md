# Change Proposal: Tenant User Management (Atlas ECM)

> **ID**: `tenant-user-management`
> **Status**: `Under Review`
> **Author**: architect (Principal Engineer)
> **Date**: 2026-09-07
> **Source**: Triagem P0 `sessoes/atlas-ecm/2026-09-07-p0-tenant-user-management` + parecer ux-designer vinculante `sessoes/atlas-ecm/2026-09-07-ux-tenant-user-management` + Blueprint P0 (flag company_user, JWT mcp, interceptor 403+code, endpoints, migração, RF1-RF12, 8 BDD, MoSCoW)

---

## 1. Problem Statement

- **Contexto**: `identity` tem invite/accept (token SHA256 TTL 72h), block/unblock/remove e login com lockout 423 + rate 429, mas NÃO tem gestão de usuários por tenant via UI: sem criação direta com senha padrão + troca obrigatória, sem listagem com nome do user (filter só por CompanyUser), sem edição, sem change-password autenticado, sem enforcement server-side de troca pendente. TENANT_ADMIN opera via curl/MockMvc.
- **Impacto atual**: Onboarding de membros trava no invite por e-mail (sem fallback senha padrão); usuário com senha provisória navega livre sem trocar; sem tela de gestão, RBAC `USER_*` não exercitado ponta-a-ponta; risco de contrato frontend↔backend divergir quando gestão nascer sem SPEC.
- **Evidência**: `workflow-state.json` — `p0_usermgmt` (architect: flag + JWT mcp + interceptor 403 + endpoints + migração; product: RF1-RF12, 8 BDD, MoSCoW, RICE 12) + `ux_usermgmt` (UserListView clone company + modais + i18n + harness 15 passos); `CompanyUserController` atual sem POST direto/PUT/change-password; `CompanyUser{,Entity}` sem flag troca.

---

## 2. Proposed Solution

**Resumo**: Gestão tenant-scoped de membros (CompanyUser + app_user) com senha padrão + troca obrigatória enforcement via JWT claim `mcp` + interceptor 403, CRUD internal/v1 e UI clone Company (lista + modal form + modal global bloqueante).

**Abordagem**:
- Backend `identity`: coluna `company_user.must_change_password BOOLEAN NOT NULL DEFAULT FALSE` (flag por vínculo); claim JWT `mcp=true` quando flag ativa no vínculo do login; `MustChangePasswordInterceptor` (ou filtro) bloqueia toda API autenticada exceto allowlist com `403 + code PASSWORD_CHANGE_REQUIRED`; garante `USER_INACTIVE` (BLOCKED/REMOVED/SUSPENDED) → 403; PLATFORM_ADMIN global isento do mcp.
- Endpoints `CompanyUserController` (`/internal/company-users`): `POST /` direto (cria app_user + vínculo ACTIVE + senha padrão `Atlas@123` + flag=true, sem `companyId` no body — resolve do `CompanyContext`, DTO com tenantId → 400 vínculo implícito); `GET /filter` com join nome/email (search atravessa `app_user`); `GET /{id}`; `PUT /{id}` (nome + roles); `POST /{id}/block|unblock`; `DELETE /{id}` soft (REMOVED, sem DELETE físico); `AuthController POST /internal/auth/change-password` (autenticado, old+new, zera flag + reemite JWT `mcp=false`). `GET /internal/users/me` expõe `mustChangePassword` p/ UI (bootstrap modal sem decode JWT no client).
- Migração Flyway `identity/V{YYYYMMDD}NNN__add_must_change_password.sql` (ADD COLUMN IF NOT EXISTS + backfill FALSE + índice parcial WHERE true). Sem breaking: flag default FALSE, JWT sem `mcp` = legível como false.
- Frontend `frontend/src/modules/users/`: `UserListView` clone `CompanyListView` (BaseSearchFilter+BaseDataTable, colunas nome/email/status/ações, paginação), `UserFormModal` (Dialog criar/editar, sem seletor company), `MustChangePasswordModal` global bloqueante (sem X/ESC, montada App/DefaultLayout, persiste F5/rotas, strength debounce 300ms, fallback logout), i18n `users.*` + `auth.passwordChange.*`.
- Nenhum código neste batch — só PROPOSAL + SPEC.

**Alternativas descartadas**:
- Flag em `app_user` global (descartado — troca é por vínculo tenant; user multi-tenant precisa flag independente por company_user; decisão P0 vinculante).
- Bloqueio só no frontend via guard (descartado — burlável; enforcement server-side obrigatório, interceptor 403).
- `401` p/ troca pendente (descartado — 401 = credencial inválida/logout; `403 + code` preserva sessão e permite allowlist change-password/me).
- DELETE físico (descartado — auditoria + FK + re-invite; REMOVED soft, P0 vinculante).
- Invite-only sem senha padrão (descartado — UX decide invite com senha padrão p/ CRUD leve; accept por token mantido p/ fluxo e-mail).

---

## 3. Scope

### In Scope
- [ ] Migração `must_change_password` + domínio (`CompanyUser`/`CompanyUserEntity`/converter/mapper) + JWT `mcp` + interceptor + `GET /me` + endpoints CRUD/change-password + `@HasPermission` (`USER_WRITE` create/update, `USER_READ` list/get/me, `USER_BLOCK` block/unblock, `USER_WRITE` remove, change-password autenticado sem permissão extra)
- [ ] SPEC de contratos (status codes 200/201/204/400/401/403+code/404/409/423/429), ERD, invariantes, test strategy (unit 80/90 + IT por endpoint + SchemaAlignmentTest gate)
- [ ] SPEC frontend (lista + modal form + modal global + fluxos 3.1-3.5 + i18n keys + harness E2E 15 passos, espelho do parecer ux-designer)
- [ ] ADRs (flag company_user, JWT mcp, interceptor 403, vínculo implícito, senha padrão) + Delta Specs + proposta TASKS próximo batch

### Out of Scope
- Implementação (service/controller/migration/frontend) — próximo batch `developer-engineer` via TASKS.
- Refresh-token rotation / revoke real (logout segue noop client-side; não tocado).
- Papéis/ACL granular por recurso (só `roleIds` no PUT/POST; ReBAC futuro fora).
- Self-registration pública de membros; convite e-mail SMTP (accept por token já existe, sem reenvio).
- E2E greenfield H3 (roda no batch de implementação).

---

## 4. Architecture Impact

| Aspecto | Impacto | ADR Necessário? |
|---------|---------|-----------------|
| Backend (módulos afetados) | `identity/api` (domínio+converter+service iface), `identity/impl` (entity+service+invite+JWT/interceptor), `identity/dbupdate` (migração), `identity/web/internal` (controller+DTOs+mappers) | Sim (5 ADRs na SPEC) |
| Frontend (componentes/stores) | Novo `modules/users/`: UserListView, UserFormModal, MustChangePasswordModal global, userService/store, guards reuse | Não (padrão clone company, parecer vinculante) |
| Banco de dados (migrations) | `ALTER TABLE company_user ADD must_change_password` + índice parcial | Não (padrão Flyway) |
| Multi-tenancy | Vínculo implícito CompanyContext; filter escopado; PLATFORM_ADMIN isento mcp; sem `X-Tenant-ID` | Sim (ADR vínculo implícito) |
| Segurança / RBAC | Novas checagens mcp/inactive; `USER_*` existentes reutilizadas; senha padrão + troca forçada | Sim (ADR senha padrão + interceptor) |
| Eventos (Kafka/async) | Nenhum (sem RabbitMQ neste batch) | Não |

---

## 5. Delta Preview

| Documento Alvo | Tipo de Mudança | Seção Afetada |
|----------------|-----------------|---------------|
| `AGENTS.md` | MODIFIED | Estado atual — adicionar tenant-user-management SPEC aprovada sem código |
| `.agents/rules/backend-coding-standards.md` | ADDED | Seção `MustChangePassword enforcement (Atlas ECM)` — flag, JWT mcp, interceptor allowlist |
| `.agents/rules/frontend-coding-standards.md` | ADDED | Seção `Users (Atlas ECM)` — lista clone company, modais, i18n keys |
| `spec-developed.md` (raiz, se existir) | ADDED | Entrada `tenant-user-management — SPEC (sem código)` |

---

## 6. Risk Assessment

| Risco | Probabilidade | Impacto | Mitigação |
|-------|---------------|---------|-----------|
| Senha padrão `Atlas@123` vaza/permanece sem troca | Média | Alto | Flag default + JWT mcp + interceptor 403 bloqueia tudo exceto allowlist; glicemia: change-password zera flag; doc DEV-only seed separada |
| Interceptor quebra login/change-password/me (lockout) | Média | Alto | Allowlist explícita (`/internal/auth/login`, `/change-password`, `/users/me`, `/logout`); PLATFORM_ADMIN isento; IT cobre allowlist |
| Filter join nome N+1 / in-memory (débito B4-d) | Média | Médio | Query JPQL fetch join + paginação no banco (proíbe `stream().filter` pós-página); IT com >1 página |
| JWT sem `mcp` (tokens antigos) tratado como bypass | Baixa | Alto | Ausência = false SOMENTE se flag no banco false (fonte verdade é banco no login; claim é hint p/ interceptor stateless + revalidação); login sempre relê flag |
| Enumeração email via POST direto 409 | Média | Médio | 409 genérico sem distinguir existente-vs-membro quando chamador sem USER_READ? Não — endpoint exige USER_WRITE; resposta 409 com campo sem vazar hash; rate-limit herdado |

---

## 7. Success Criteria

- [ ] PROPOSAL + SPEC salvos em `.spec/backend/tenant-user-management/` (decisão arquivo único §8)
- [ ] Parecer ux-designer incorporado (lista/modal global/fluxos/i18n/harness 15 passos) na SPEC
- [ ] Zero 🔴 spec-review/security-review Fase 1 pendente (ou listados com plano)
- [ ] Nenhum código escrito (sem alteração `backend/*/src`, sem `frontend/src/modules/users`)
- [ ] Endpoints + status + migração + ADRs + invariantes + test strategy 80/90 na SPEC
- [ ] RF1-RF12 + 8 cenários BDD rastreados na SPEC

---

## 8. Decisão de arquivo (fullstack × gates)

- `proposal-gate` exige escopo único (não nº de arquivos); `spec-gate` exige **Single File** coeso + domínio claro. Feature fullstack em 2 pastas (`backend/` + `frontend/`) duplicaria ADRs/contratos e quebraria rastreabilidade 1:1.
- **Decisão**: fonte única em `.spec/backend/tenant-user-management/` (PROPOSAL.md + SPEC.md com § frontend espelho do parecer). Sem espelho em `.spec/frontend/` neste batch; TASKS do próximo batch cria `frontend` tasks a partir desta SPEC. Registrada como ADR-000 na SPEC.

---

## 9. Completion Metadata

- **Archived on**: —
- **Duration**: —
- **Archive path**: —
- **Files changed**: —
