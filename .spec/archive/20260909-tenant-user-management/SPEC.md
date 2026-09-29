# SPEC — Tenant User Management (Atlas ECM)

> **ID**: `tenant-user-management`
> **Status**: `Under Review`
> **Author**: architect
> **Date**: 2026-09-07
> **Source**: PROPOSAL.md + triagem P0 `sessoes/atlas-ecm/2026-09-07-p0-tenant-user-management` + parecer ux-designer vinculante `sessoes/atlas-ecm/2026-09-07-ux-tenant-user-management`
> **Código**: NENHUM — batch SPEC-only (sem `backend/*/src`, sem `frontend/src/modules/users`)

---

## 0. ADR-000: Fonte única fullstack (decisão de arquivo)

- **Decision**: SPEC fullstack em arquivo único `.spec/backend/tenant-user-management/SPEC.md` (§10 frontend espelho do parecer); sem espelho em `.spec/frontend/`.
- **Context**: `spec-gate` exige Single File coeso; `proposal-gate` exige escopo único. Duplicar ADRs/contratos em 2 pastas quebra rastreabilidade 1:1 (regra sdd-compiler).
- **Trade-offs**: Backend pasta abriga § frontend (custo organizacional) vs fonte única sem drift (ganho — prevalece).

---

## 1. Architecture Decision Records (ADRs)

### ADR-001: Flag `must_change_password` em `company_user` (por vínculo)
- **Decision**: `company_user.must_change_password BOOLEAN NOT NULL DEFAULT FALSE`; domínio `CompanyUser` + `CompanyUserEntity` + converter/mapper; `GET /internal/users/me` expõe `mustChangePassword`.
- **Context**: User multi-tenant precisa troca independente por vínculo; flag global em `app_user` vaza estado entre tenants. P0 vinculante.
- **Trade-offs**: Coluna + backfill (custo) vs isolamento por tenant (ganho). Default FALSE = sem breaking.

### ADR-002: Claim JWT `mcp` (hint stateless, verdade no banco)
- **Decision**: Login emite `mcp=true` quando `company_user.must_change_password=true` no vínculo autenticado; ausente/legado lê como false; banco é fonte da verdade (login relê flag; interceptor pode revalidar em allowlist). PLATFORM_ADMIN global (sem vínculo) sempre `mcp=false`.
- **Context**: Interceptor stateless precisa decidir sem hit DB por request; mas claim é forjável se só client — assinatura RS256 + validação `iss/aud/exp/alg` + re-emissão pós-troca.
- **Trade-offs**: Claim + revalidação (custo) vs bloqueio sem query por request (ganho).

### ADR-003: `MustChangePasswordInterceptor` 403 + code (enforcement server-side)
- **Decision**: Interceptor/filtro pós-auth bloqueia toda API autenticada quando `mcp=true`, exceto allowlist `POST /internal/auth/login`, `POST /internal/auth/change-password`, `GET /internal/users/me`, `POST /internal/auth/logout`; resposta `403 {code: PASSWORD_CHANGE_REQUIRED}`; vínculo inativo (`BLOCKED/REMOVED/SUSPENDED`) → `403 {code: USER_INACTIVE}`; PLATFORM_ADMIN isento mcp (não de auth).
- **Context**: Guard só-frontend burlável (P0). 401 significaria credencial inválida + logout; 403 preserva sessão e permite concluir a troca.
- **Trade-offs**: Allowlist mantida à mão (custo) vs garantia anti-burla (ganho). Teste IT por item da allowlist.

### ADR-004: Vínculo implícito via `CompanyContext` (DTO com tenantId → 400)
- **Decision**: `POST /internal/company-users` (direto, sem `/invite`) NÃO aceita `companyId` no body — resolve do `CompanyContext` (JWT `company_id`); se body contiver `companyId`, retorna 400 (contrato explícito anti-spoof). `GET /filter` idem (escopa; `PLATFORM_ADMIN` pode filtrar cross via query — único bypass documentado).
- **Context**: Evita IDOR/spoof de tenant; alinha com `invite()` atual que já faz fallback `dto.companyId ?? context`.
- **Trade-offs**: Sem criação cross-tenant em 1 call (custo) vs zero spoof (ganho).

### ADR-005: Senha padrão `Atlas@123` + troca forçada (CRUD leve)
- **Decision**: POST direto cria `app_user` (se e-mail inédito global) + vínculo `ACTIVE` + senha BCrypt de `Atlas@123` + `must_change_password=true`; e-mail existente ganha novo vínculo (sem alterar senha alheia); `PUT` nunca toca senha; troca só via `change-password` (old+new, score ≥3).
- **Context**: UX decide invite com senha padrão p/ CRUD leve (modal sem e-mail round-trip); accept-token por e-mail mantido. P0 vinculante. Seed `admin@atlas.local / Atlas@123` é DEV-only e separada.
- **Trade-offs**: Janela senha conhecida (risco) vs interceptor bloqueia tudo até troca (mitigação ADR-003).

---

## 2. Domain Context & Bounded Context

- **Bounded Context**: `identity` (escrita); `company` read-only (existência do tenant via contexto). DDD: `api/` domínio puro (sem `org.quartz/redis/solr/amqp`, sem JPA); `impl/` entidade+serviço+JWT/interceptor; `web/internal` controller+DTOs+mappers; `dbupdate` Flyway.
- **System Type**: API internal tenant-scoped + SPA gestão.
- **Tenant lifecycle**: membro `PENDING_INVITE → ACTIVE ⇄ BLOCKED → ACTIVE | REMOVED (soft, terminal)`; `SUSPENDED` reservado (fora CRUD v1, só leitura). Sem DELETE físico.

---

## 3. IAM & RBAC Matrix

| Role / Permissão | Recurso | Escopo tenant? |
|------------------|---------|----------------|
| `USER_WRITE` | `POST /internal/company-users`, `PUT /{id}` | Sim (vínculo implícito) |
| `USER_READ` | `GET /filter`, `GET /{id}`, `GET /internal/users/me` | Sim (`me` = próprio vínculo) |
| `USER_BLOCK` | `POST /{id}/block`, `POST /{id}/unblock` | Sim |
| `USER_WRITE` | `DELETE /{id}` (soft REMOVED) | Sim |
| (autenticado) | `POST /internal/auth/change-password` | Próprio vínculo (sem permissão extra; interceptor permite sob mcp) |
| públicas justificadas | `POST /internal/auth/login`, `POST /internal/company-users/accept` | Não (login/accept existentes) |

---

## 4. Data Model & Migration

### ERD
```mermaid
erDiagram
  APP_USER ||--o{ COMPANY_USER : "1:N memberships"
  COMPANY_USER ||--o{ COMPANY_USER_ROLE : "roles"
  APP_USER {
    uuid id PK
    string email UK
    string name
    string password_hash
  }
  COMPANY_USER {
    uuid id PK
    uuid company_id FK
    uuid user_id FK
    string status
    boolean must_change_password
    string invite_token_hash
    timestamptz invite_expires_at
    timestamptz blocked_at
    uuid invited_by
  }
```

### Migration (Flyway `identity/`)
`V{YYYYMMDD}NNN__add_must_change_password.sql` (data do batch de implementação, NNN próximo livre após `V20260906001`):
```sql
ALTER TABLE company_user ADD COLUMN IF NOT EXISTS must_change_password BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE company_user SET must_change_password = FALSE WHERE must_change_password IS NULL;
CREATE INDEX IF NOT EXISTS idx_company_user_mcp ON company_user (company_id) WHERE must_change_password = TRUE;
```
Gate: `SchemaAlignmentTest` (coluna×entidade) verde antes de qualquer IT/boot (regra `db-migration-flyway.md` TD-01).

---

## 5. API Contracts (`/internal`, Bearer, sem `X-Tenant-ID`)

| Método | Endpoint | Permissão | Req | Respostas |
|--------|----------|-----------|-----|-----------|
| POST | `/internal/company-users` | `USER_WRITE` | `{name, email, roleIds[]}` (com `companyId` → 400) | `201` criado (projeção sem hash, com `mustChangePassword:true`) / `400` vínculo explícito ou validação / `401` / `403`+code / `409` já membro ACTIVE / `429` |
| GET | `/internal/company-users/filter?search=&status=&page&size` | `USER_READ` | search casa `app_user.name/email` (join fetch, paginado no banco) | `200` Page / `400` size>100 / `401/403` |
| GET | `/internal/company-users/{id}` | `USER_READ` | — | `200` / `403` cross-tenant / `404` |
| PUT | `/internal/company-users/{id}` | `USER_WRITE` | `{name?, roleIds?}` (nunca senha/status) | `200` / `400/403/404/409` (email imutável aqui) |
| POST | `/internal/company-users/{id}/block` | `USER_BLOCK` | `{reason?}` | `200` BLOCKED / `403/404/409` (já REMOVED) |
| POST | `/internal/company-users/{id}/unblock` | `USER_BLOCK` | — | `200` ACTIVE (mantém flag mcp) / `403/404/409` |
| DELETE | `/internal/company-users/{id}` | `USER_WRITE` | — | `204` REMOVED soft / `403/404` |
| POST | `/internal/auth/change-password` | autenticado | `{oldPassword, newPassword, confirmPassword?}` `@Valid`, score ≥3 | `200` + JWT novo `mcp=false` / `400` fraca/divergente / `401` old errada / `403`+`USER_INACTIVE` |
| GET | `/internal/users/me` | autenticado | — | `200` `{id,email,name,companyId,mustChangePassword,roles[]}` |
| (existentes) | `/invite`, `/accept`, `/login`, `/logout` | — | inalterados | interceptor aplica mcp pós-login (accept sem auth segue livre) |

**Envelope 403**: `{ "code": "PASSWORD_CHANGE_REQUIRED | USER_INACTIVE | FORBIDDEN", "message": "..." }` (frontend intercepta `code`, não só status).

---

## 6. Invariants (PBT)

| Entidade | Propriedade | Descrição |
|----------|-------------|-----------|
| CompanyUser | mcp ⟹ ACTIVE | `must_change_password=true` só em vínculo ACTIVE (block/remove preservam flag mas status nega acesso) |
| CompanyUser | unicidade vínculo | `(company_id, user_id)` único; sem duplicata ACTIVE |
| Auth | mcp ⟺ claim | JWT de vínculo com flag=true carrega `mcp=true`; pós-troca JWT tem `mcp=false` e flag=false no banco (atomicidade) |
| Tenant | escopo | Toda leitura/escrita filtra `company_id = contexto`, exceto `PLATFORM_ADMIN` em filter |
| Senha | nunca exposta | Nenhum ResponseDTO contém hash; `inviteExpiresAt` fora de projeção de lista (débito B4-e) |
| Interceptor | allowlist mínima | Sob mcp, só allowlist responde 2xx; qualquer outra rota → 403+code (propriedade testada por enum de rotas) |

**Workflow**: `REMOVED` terminal (sem unblock/remove duplo); `BLOCKED→ACTIVE` mantém mcp; troca com `old` errada não zera flag.

---

## 7. Functional Requirements (RF1-RF12, produto P0)

RF1 criar membro direto com senha padrão; RF2 listar/filtrar paginado com nome (join); RF3 ver detalhe; RF4 editar nome+papéis; RF5 bloquear (motivo); RF6 desbloquear; RF7 remover soft; RF8 trocar senha (forçada e voluntária); RF9 enforcement mcp global server-side; RF10 bloqueio inativo 403; RF11 vínculo implícito (sem companyId); RF12 `me` p/ bootstrap UI. MoSCoW: Must = RF1,2,5,6,7,8,9,11; Should = RF3,4,10,12; Could = reenvio invite; Won't = DELETE físico, ReBAC recurso, SMTP.

### BDD (8, rastreabilidade)
1. Criar direto → 201 + flag + login novo exige troca (RF1+RF9). 2. Filter search nome parcial paginado (RF2). 3. PUT nome/roles sem tocar senha (RF4). 4. Block→ login 403 USER_INACTIVE; unblock restaura com mcp preservado (RF5/6/10). 5. Remove→ GET 404 / filter exclui; re-invite permite (RF7). 6. POST com `companyId` → 400 (RF11). 7. change-password happy (old ok, score≥3) → JWT mcp=false + desbloqueio APIs (RF8/9). 8. PLATFORM_ADMIN sem vínculo opera sem mcp (isenção).

---

## 8. Test Strategy (80 service / 90 domain + IT por endpoint)

- **Unit** (`impl/src/test`, JUnit5+Mockito+AssertJ, sem Spring/H2): `CompanyUserServiceImpl` (criar direto 201/409/400-companyId, filter delega com join, PUT, block/unblock/remove, change-password score/old/flag, mcp claim), `MustChangePasswordInterceptor` (allowlist × bloqueio × isento admin × inativo), converters/mappers via `of()` (sem mock), VOs; fakes `fake()/fakeDomain()`.
- **Integration** (`*IT.java` MockMvc + Testcontainers PG16, `DatabaseCleaner.reset()`): cada linha §5 (201/200/204 + 400/401/403+code/404/409/423/429 onde aplicável), tenant isolation cross (403), allowlist sob mcp, `me`, SchemaAlignmentTest gate prévio.
- **Comandos**: `mvn test` → `mvn verify -pl integration-test -Pintegration` → `mvn clean install -Dintegration.test.skip=false -Pintegration`.

---

## 9. UX / Visual — Parecer ux-designer (VINCULANTE, espelho)

Clone `CompanyListView`: `UserListView` (BaseSearchFilter+BaseDataTable, colunas nome/email/status/ações, paginação, loading Skeleton/empty/error); `UserFormModal` (Dialog responsiva criar/editar: nome+email(só criar)+papéis multi, sem seletor company, validação zod, 409 inline com retenção); `MustChangePasswordModal` global bloqueante (sem X/ESC/backdrop-click, montada `App/DefaultLayout`, visível quando `me.mustChangePassword`, persiste F5/rotas, campos nova+confirm + strength debounce 300ms, submit → novo token, fallback logout); fluxos 3.1 criar-direto, 3.2 editar, 3.3 block/unblock/remove com confirm, 3.4 troca forçada, 3.5 troca voluntária (perfil); i18n `users.*` (title/fields/actions/status/errors) + `auth.passwordChange.*` (title/hint/strength/mismatch/success), pt-BR completo + en-US esqueleto, zero hardcoded; a11y (aria-labels, foco visível, contraste AA) + responsivo 1280/375 + dark zinc; harness E2E 15 passos (login admin → lista → criar → troca forçada nova conta → filter nome → editar → block→login 403→unblock → remove → F5 persiste modal → logout).

---

## 10. spec-review (scorecard)

| Categoria | Status | Nota |
|-----------|--------|------|
| Estrutura/Escopo/Domínio/Dependências/Riscos | ✅ | ID, in/out, identity DOMÍNIO claro, api→impl→web, riscos PROPOSAL §6 |
| ADRs (porquê crítico) | ✅ | ADR-000..005 com trade-offs |
| DDD Modular | ✅ | api puro, JPA/interceptor/JWT só impl, DTOs só web |
| ERD + Migration `V{YYYYMMDD}NNN` | ✅ | §4 + índice parcial + SchemaAlignmentTest |
| Invariantes + BDD | ✅ | §6 + 8 BDD rastreados RF |
| Test Strategy | ✅ | §8 com 80/90 + IT por endpoint |
| UX incorporada | ✅ | §9 espelho parecer |
| Segurança SPEC-level | ✅ | §11 cobre A01/A07, senha padrão, enumeração |

**Gaps corrigidos**: (a) arquivo duplo backend+frontend → ADR-000 fonte única; (b) `inviteExpiresAt` em lista → proibido projeção (§6); (c) filter in-memory → JPQL fetch join obrigatório (§5/§8). **Zero 🔴 pendente. Score: 9.4/10** (−0.6: RFs produto resumidos do P0 sem texto integral no vault; revalidar com product no TASKS T0).

---

## 11. security-review Fase 1 (STRIDE + OWASP)

### Threat Model
| Threat | Fluxo | Risco | Mitigação SPEC |
|--------|-------|-------|----------------|
| Spoofing | POST direto com `companyId` alheio | Alto | 400 vínculo implícito (ADR-004) + CompanyContext |
| Tampering | claim `mcp=false` forjado | Alto | RS256 + `iss/aud/exp/alg`; banco fonte verdade; re-emissão só pós-troca |
| Repudiation | block/remove sem rastro | Médio | `blockedAt/invitedBy` + audit futuro; 403 com code logado sem PII |
| Information Disclosure | enumeração email (409), hash em resposta | Alto | 409 exige USER_WRITE + sem hash em DTO; `inviteExpiresAt` fora da lista; 401 login genérico herdado |
| DoS | criação em massa / brute change-password | Médio | Rate 429 herdado + backoff client; score server-side (não só client) |
| Elevation | membro edita role própria / acessa cross-tenant | Alto | `@HasPermission` em tudo + check ownership/revalidação tenant no service; PUT sem senha/status |

### OWASP A01/A07 + checklist
- A01: `@HasPermission` por endpoint §3; allowlist documentada; sem endpoint público novo (change-password autenticado). ✅
- A07: BCrypt senha padrão e nova; score ≥3 server; old obrigatória; JWT expiração herdada; sem credencial em URL/log. ✅
- Senha padrão: aceita com enforcement total (ADR-005+ADR-003); documentar rotação operacional (troca no 1º login, nunca reutilizar). ✅ com nota operacional.
- **Gaps**: 🔴 0 | 🟠 0 | 🟡 1 (captcha/anti-bot criação em massa — follow-up, não bloqueador). **Verdict: pass (Fase 1).**

---

## 12. Perguntas Abertas (TASKS T0, sem bloquear)

1. Texto integral RF1-RF12 produto (vault tem resumo) — revalidar redação antes do PLAN.
2. `roleIds` catálogo válido p/ TENANT_ADMIN atribuir (existe `PLATFORM_ADMIN` guard? impedir auto-escalada).
3. `Retry-After` em 423/429 change-password (header vs corpo) p/ countdown UX.
4. NNN exato da migration (próximo livre no dia da implementação).

---

## 13. Delta Specs

## Delta: `AGENTS.md`
### MODIFIED
> **Seção alvo**: `Estado atual`
```
... `identity` ... + tenant-user-management SPEC aprovada 2026-09-07 (`.spec/backend/tenant-user-management/` — PROPOSAL+SPEC sem código; flag company_user + JWT mcp + interceptor 403 + CRUD/change-password + UI clone company; implementação delegada ao próximo batch via TASKS). ...
```

## Delta: `.agents/rules/backend-coding-standards.md`
### ADDED
```
## MustChangePassword enforcement (Atlas ECM — SPEC 2026-09-07)

Flag `company_user.must_change_password` (por vínculo) + claim JWT `mcp` + `MustChangePasswordInterceptor` (403 `{code: PASSWORD_CHANGE_REQUIRED|USER_INACTIVE}`, allowlist login/change-password/me/logout, PLATFORM_ADMIN isento mcp). POST direto sem `companyId` (com → 400). Nenhum DTO expõe hash; `inviteExpiresAt` fora de lista.
```
> **Inserir após**: `### DTOs`

## Delta: `.agents/rules/frontend-coding-standards.md`
### ADDED
```
## Users (Atlas ECM — SPEC 2026-09-07)

`UserListView` clone CompanyListView + `UserFormModal` (sem seletor) + `MustChangePasswordModal` global bloqueante (App/DefaultLayout, persiste F5, strength 300ms, fallback logout). i18n `users.*` + `auth.passwordChange.*`, zero hardcoded. `me.mustChangePassword` bootstrapa modal (sem decode JWT no client); interceptor 403+code → abre modal.
```
> **Inserir após**: `## Internationalization (MANDATORY)`

---

## Resumo do Impacto

| Documento | ADDED | MODIFIED | REMOVED |
|-----------|-------|----------|---------|
| `AGENTS.md` | 0 | 1 | 0 |
| `.agents/rules/backend-coding-standards.md` | 1 | 0 | 0 |
| `.agents/rules/frontend-coding-standards.md` | 1 | 0 | 0 |

---

## 14. Proposta de TASKS (próximo batch — NÃO executar aqui)

- T0 Spike: texto RF integral + catálogo roles + Retry-After + NNN migration + CompanyUserSaveDTO real.
- T1 Backend domínio+migração (flag, converter/mapper, SchemaAlignmentTest verde).
- T2 JWT mcp + interceptor + `me` + change-password + IT allowlist/403.
- T3 CRUD endpoints (POST direto/filter join/PUT/block/unblock/remove) + unit 80/90 + IT.
- T4 Frontend users (lista+modal+modal global+i18n) + Vitest + harness 15 passos DevTools.
- T5 Verify + archive (Delta merge + Brain).

---

## Adendo T0 — Spike S-01..S-04 (2026-09-07, developer-engineer)

> Saída do T0 bloqueador (TASKS.md S-01..S-04). Nada fora de `.spec/` alterado. T1+ desbloqueado; bloqueios residuais: nenhum (2 notas follow-up não-bloqueadoras em S-03/S-04).

### S-01 — Texto integral RF1-RF12 (produto P0)

**Resposta: texto integral NÃO existe no vault. SPEC §7 é a fonte autoritativa.**

- Busca `brain_search("tenant user management RF1 RF12")` retorna só resumos: `sessoes/atlas-ecm/2026-09-07-p0-tenant-user-management.md` ("product: RF1-RF12, 8 BDD, MoSCoW, RICE 12" — sem redação), `sessoes/atlas-ecm/2026-09-07-ux-tenant-user-management.md` (só UX), `sessoes/atlas-ecm/2026-09-07-spec-tenant-user-management.md` (só artefatos). Grep `RF1|...|RF12` no repo acerta só `SPEC.md:141-146`, `PROPOSAL.md:7,15,99`, `TASKS.md:17`, `workflow-state.json:90` (`p0_usermgmt`), `JIRA_BOARD.md:125` — todos resumos, nenhuma redação integral produto.
- **Divergências: zero contradição** — todos os resumos convergem para o mesmo escopo que o §7 expande. MoSCoW herdado do P0 (Must = RF1,2,5,6,7,8,9,11; Should = RF3,4,10,12; Could = reenvio invite; Won't = DELETE físico, ReBAC, SMTP) sem contestação em nenhum artefato.
- **Mapeamento RF → tasks (fonte §7:143 + BDD §7:146 + TASKS.md:17-37):**

| RF | Enunciado (§7) | Tasks |
|----|----------------|-------|
| RF1 | criar membro direto com senha padrão | BE-07 (POST direto 201 + `Atlas@123` + flag) |
| RF2 | listar/filtrar paginado com nome (join) | BE-08 (JPQL fetch join, `size≤100`) |
| RF3 | ver detalhe | BE-08 (`GET /{id}`) |
| RF4 | editar nome+papéis | BE-08 (PUT sem senha/status) |
| RF5 | bloquear (motivo) | BE-09 (`POST /{id}/block`) |
| RF6 | desbloquear | BE-09 (`POST /{id}/unblock`, mcp preservado) |
| RF7 | remover soft | BE-09 (DELETE → REMOVED terminal) |
| RF8 | trocar senha (forçada e voluntária) | BE-05 (score≥3, re-emissão JWT `mcp=false`) |
| RF9 | enforcement mcp global server-side | BE-03 (JWT `mcp`) + BE-04 (interceptor 403+code) + BE-11 (IT allowlist) |
| RF10 | bloqueio inativo 403 | BE-04 + BE-09 (`USER_INACTIVE`, BDD 4) |
| RF11 | vínculo implícito (sem companyId) | BE-07 (body com `companyId` → 400, ADR-004) |
| RF12 | `me` p/ bootstrap UI | BE-06 (`GET /internal/users/me`) |

### S-02 — Catálogo `role` TENANT×PLATFORM + anti auto-escalada

**Resposta: 4 roles seed; CRUD direto só `COMPANY_*`; `PLATFORM_*` só via `grantPlatformRole`. Reusar guard `findByCode` + check `RoleType`.**

- Seed canônico em `backend/identity/dbupdate/src/main/resources/db/migration/identity/V20260903002__create_identity.sql:28-48`: tabela `role(code UNIQUE, type CHECK PLATFORM/COMPANY)` + 4 rows idempotentes (`ON CONFLICT (code) DO NOTHING`): `PLATFORM_ADMIN/PLATFORM_SUPPORT` → `PLATFORM`; `COMPANY_ADMIN/COMPANY_MEMBER` → `COMPANY`. Enum em `backend/identity/api/.../domain/RoleType.java:3-5` (`PLATFORM, COMPANY`); domínio `Role.java:7-31` (`code` + `type`).
- Guard anti-escalada existente em `backend/identity/impl/.../service/CompanyUserServiceImpl.java:199-219` (`createDirect`): default `COMPANY_MEMBER` quando `roleCodes` vazio (:207); loop `roleRepository.findByCode(code)` (:212) → `DomainException("Role not found")` (:214); **`RoleType.PLATFORM` → `DomainException("PLATFORM roles cannot be granted via direct membership")` (:216-218)**. Único caminho PLATFORM é `grantPlatformRole` (:262-298): exige `type == PLATFORM` (:279-281), idempotente via `existsById` (:283-285), log `WARN` (:292). Seed prod usa esse caminho indireto: `V20260906001__seed_platform_admin.sql:46-56` granta `PLATFORM_ADMIN + COMPANY_ADMIN` via SQL direto (fora do service).
- **Regra de atribuição p/ BE-07 (vinculante):** POST direto aceita só `COMPANY_ADMIN/COMPANY_MEMBER` (reusar loop :208-219 verbatim); qualquer `PLATFORM_*` em `roleIds` → 400 (`DomainException`); teste dedicado `whenCreateDirect_thenThrowWhenPlatformRole` já existe como modelo em `CompanyUserServiceImplTest.java:305-309`. `grantPlatformRole` NÃO entra no CRUD — reservado a bootstrap/seeder.
- Divergência nomenclatura (não-bloqueadora): SPEC/TASKS falam `TENANT_ADMIN` genérico; DB usa `COMPANY_ADMIN/COMPANY_MEMBER` (`type=COMPANY`). Tratar `TENANT_*` ≡ `COMPANY_*` em BE-02/07.

### S-03 — Retry-After 423/429: header vs corpo + countdown UX

**Resposta: AMBOS — header `Retry-After` + corpo `{message, status, retryAfterSeconds}`. Countdown lê header, fallback corpo, fallback defaults.**

- Handler atual em `backend/security/impl/.../web/advice/GlobalExceptionHandler.java:28-36,93-99`: `handleTooManyRequests` (429) e `handleAccountLocked` (423) delegam a `rateLimited()`, que monta corpo `{message, status}` (:114-119) + `payload.put("retryAfterSeconds", ...)` (:95) **e** `.header("Retry-After", ...)` (:97). Demais erros (`handleBase` :55-60, validação :62-84) NÃO têm Retry-After — correto.
- Valores: login rate 60s (`AuthServiceImpl.java:90` → `TooManyRequestsException("Too many login attempts", 60)`), lock 900s (`AuthServiceImpl.java:48` `LOCK_RETRY_AFTER_SECONDS = 900L` + :93 `new AccountLockedException(900)`); invite/block 60s (`CompanyUserServiceImpl.java:161,354`, `UserServiceImpl.java:203`). Exceções carregam campo em `TooManyRequestsException.java:13-27` / `AccountLockedException.java:13-27` (`getRetryAfterSeconds()`). ITs confirmam: `AuthControllerIT.java:179-191` (423 `isLocked`, 429 + Retry-After), `GlobalExceptionHandlerTest` 5/5 no módulo dono (VERIFY security-extraction:16).
- **Countdown UX (FE-03/BE-05):** `retryAfter = parseInt(header Retry-After) ?? body.retryAfterSeconds ?? (423 ? 900 : 60)`. `MustChangePasswordModal`/toasts usam esse valor; sem campo, defaults 423=900s / 429=60s.
- **Nota (não-bloqueadora):** `.spec/frontend/auth-onboarding/CONTRACT.md:85-104` (Q4 "NEM header NEM corpo") está **obsoleto** — valia antes do batch `security-extraction` que moveu o handler p/ `security/impl` e adicionou `rateLimited()` com header+corpo. Não reabrir Q4; BE-05/FE-03 seguem o handler atual.

### S-04 — Próximo NNN Flyway + `CompanyUserSaveDTO` real

**Resposta: NNN = `V20260907001__add_must_change_password.sql` (data do batch); `CompanyUserSaveDTO` NÃO existe — criar em BE-07 espelhando `InviteDTO` sem `companyId`.**

- Migrations existentes (disco): `company`: `V20260903001__create_company.sql` + `V20260905001__add_plan_column.sql`; `identity`: `V20260903002__create_identity.sql` + `V20260905002__add_missing_columns.sql` (amend-modelo: `ALTER TABLE ... ADD COLUMN IF NOT EXISTS ...`, 3 linhas) + `V20260906001__seed_platform_admin.sql` (maior versão = **V20260906001**). Padrão `V{YYYYMMDD}{NNN}` (`db-migration-flyway.md:14`): data do batch 2026-09-07 → **`V20260907001__add_must_change_password.sql`** em `backend/identity/dbupdate/src/main/resources/db/migration/identity/` (fallback aceitável: `V20260906002` se implementação cair ainda em 06 — preferir data real do `mvn` day). SQL canônico já no SPEC §4:98-102 (ADD COLUMN IF NOT EXISTS + backfill + índice parcial `idx_company_user_mcp`).
- `CompanyUserSaveDTO{name,email,roleIds}` **inexistente**: `backend/identity/web/internal/.../dto/` tem 11 arquivos (`BlockDTO`, `CompanyUserFilterDTO`, `CompanyUserResponseDTO`, `InviteAcceptDTO`, `InviteDTO`, `LoginDTO`, `LoginResponseDTO`, `UserFilterDTO`, `UserResponseDTO`, `UserSaveDTO`, `UserUpdateDTO`) — nenhum `CompanyUserSaveDTO` (grep `CompanyUserSaveDTO` acerta só SPEC/TASKS). Referência real é `InviteDTO.java:12-62`: `companyId UUID` (opcional, sem Bean Validation), `email @NotBlank @Email`, `name` plain, `roleIds List<String> @NotEmpty`. BE-07 cria `CompanyUserSaveDTO` = `InviteDTO` **menos** `companyId` (`{name, email @NotBlank @Email, roleIds @NotEmpty List<String>}` + getters/setters manuais + `serialVersionUID`); controller rejeita body com `companyId` via DTO sem o campo + teste de desserialização (unknown-field → 400; ver ADR-004). `InviteDTO` mantido intacto p/ fluxo invite.
- **Nota gate (não-bloqueadora):** `SchemaAlignmentTest.java:196-237` lê migrations do disco (`migrationDirs()`), então a nova migration entra automaticamente; mas o fallback `List.of(...)` (:211-215) lista só 4 arquivos (sem `V20260906001` e sem a futura `V20260907001`). BE-01 atualiza o fallback ou remove a lista estática — sem isso o gate passa no workspace e falha em checkout limpo.
