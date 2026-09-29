# BUGFIX B1 — login-company-selection (Análise, sem código)

> Fase: BugAnalysis (B1) — portão B1→B2. Nenhum código alterado.

## 1. Bug

Após cadastrar empresa+usuário (registrations), login sem `companyId` cai em
`/select-company` mas **nada é listado**: tela só tem input manual UUID +
histórico local vazio (`atlas-known-companies` vazio em fresh-DB / outro
browser). Usuário comum fica sem saída — não sabe o UUID, `GET
/internal/companies/filter` exige JWT (inalcançável sem token).

Regra desejada:
- 2+ empresas (memberships ACTIVE) → mostra seleção com **lista real**.
- 1 empresa (1 membership ACTIVE) → entra **direto** na página da empresa,
  sem passar pela seleção.

## 2. Causa raiz (arquivo:linha confirmados)

| # | Arquivo:linha | Evidência |
|---|---|---|
| C1 | `backend/identity/impl/.../service/AuthServiceImpl.java:133-142` (`resolveCompanyUser`) + `:163-191` (`resolveGlobalAdminRoles`) | Login sem `companyId` só emite JWT global p/ PLATFORM_ADMIN (herdado do fix first-access-superadmin). Não-PLATFORM_ADMIN cai em `throw new TenantRequiredException()` (`:181`, `:188`) — sem distinguir 0 / 1 / N memberships. Caso "1 vínculo" nunca vira 200 direto. |
| C2 | `backend/identity/api/.../exception/TenantRequiredException.java:8-19` | Exceção carrega só `message + HttpStatus.MULTIPLE_CHOICES`. Sem campo `companies[]`. |
| C3 | `backend/security/impl/.../web/advice/GlobalExceptionHandler.java:37-42,96-101` (`handleBase` + `body`) | 300 serializa só `{message, status}`. Frontend não tem de onde listar — causa direta da tela vazia. (Nos `*IT` locais o advice é stub duplicado — ver `identity/web/internal/.../controller/AuthControllerIT.java:54-72`; o contrato real é o do `security/impl`.) |
| C4 | `frontend/src/modules/auth/service/authService.ts:85` | `if (status === 300) throw new TenantRequiredError(response?.data?.message)` — **descarta** qualquer `companies[]` mesmo se backend passar a enviar. Tipo `TenantRequiredError` sem payload de lista. |
| C5 | `frontend/src/modules/auth/store/useAuthStore.ts:76-81` (`catch TenantRequiredError`) | Vira `status='partial'` + guarda só `pendingCredentials`. Não guarda lista de empresas; não implementa "1 vínculo → direto" (nem teria como — backend não informa contagem). |
| C6 | `frontend/src/modules/auth/pages/LoginView.vue:58-73` (`onSubmit`) | `partial` → push incondicional p/ `select-company`. Sem branch de auto-login. |
| C7 | `frontend/src/modules/auth/pages/SelectCompanyView.vue:31-35,93-135` | Lista renderizada só de `session.knownCompanies` (histórico localStorage) + `ensureCompanyName` que chama `CompanyService.findById` — exige token que o usuário `partial` não tem. Em fresh-DB → lista vazia + `empty` hint. Input manual UUID é o único caminho. |
| C8 | `frontend/src/modules/auth/store/useSessionStore.ts:20-58` | `knownCompanies` = histórico local, nunca populado pelo 300. `setCompanies()` existe mas ninguém chama no fluxo de login. |

Excluídos como causa: `GET /internal/companies/filter` exigir JWT é **correto**
(protege enumeração); o erro é esperar que o frontend use esse endpoint sem
token. `TenantAccessDeniedException` (403 p/ companyId alheio) e bypass global
PLATFORM_ADMIN estão preservados e não são tocados pelo bug.

## 3. Solução proposta

### 3.1 Backend (BE)

**BE-01 — `TenantRequiredException` carrega `companies[]`.**
Adicionar campo `List<CompanyOption>` (`id, tradeName, slug, status`) na
exceção (ou DTO dedicado `MultipleTenantsDTO` tratado em handler próprio).
Payload 300 passa a ser:
`{message, status:300, companies:[{id, tradeName, slug, status}]}`.
Só vínculos **ACTIVE** do próprio `userId` (nunca de outros — anti-enumeração).
`tradeName/slug` vêm de lookup company por id (reuso `CompanyRepository` /
client interno; sem vazar dados de tenants alheios).

**BE-02 — `AuthServiceImpl.login` sem `companyId`: branch por contagem ACTIVE.**
Após `resolveGlobalAdminRoles` (PLATFORM_ADMIN → 200 global, preservado):
- 1 membership ACTIVE → resolve direto (`companyUser` + `loadRoles`) → **200**
  com JWT tenant (nunca chega em select-company).
- N>1 ACTIVE → `throw new TenantRequiredException(companies)` (lista real).
- 0 ACTIVE → semântico atual? **Decidir em B2**: `403 TenantAccessDenied`
  ("sem vínculo ativo") parece mais correto que 300/404; 404 vaza menos mas
  confunde UX pós-registro. Recomendação: 403 com mensagem genérica
  (anti-enumeração: mesma resposta p/ "sem vínculo" e "só vínculos inativos").

**BE-03 — `GlobalExceptionHandler`: handler dedicado p/ 300 com lista.**
`@ExceptionHandler(TenantRequiredException.class)` serializa
`{message, status, companies}`. Manter `handleBase` p/ demais. Atualizar
stubs de advice nos `*IT` locais ou extrair advice compartilhado (débito
conhecido: advice duplicado em 4 ITs).

**Preservar (não regressar):** JWT global só p/ PLATFORM_ADMIN;
`resolveCompanyUser` com `companyId` alheio → 403; credenciais inválidas → 401
genérico (sem distinguir "email existe"); lockout 423 / rate 429 intactos.

### 3.2 Frontend (FE)

**FE-01 — `authService.ts`: `TenantRequiredError` carrega `companies`.**
Parse `response.data.companies[]` no branch 300; novo tipo
`CompanyOption {id, tradeName?, slug?, status?}`. Fallback: 300 sem lista
(compat retro) → comportamento atual (manual + histórico).

**FE-02 — `useAuthStore.login`: guarda `availableCompanies` + auto-direto.**
Novo estado `availableCompanies: CompanyOption[]`. Em `partial`, preencher do
erro. Caso "1 vínculo" é resolvido no BE (200 direto) — FE não precisa
re-login automático; mas se 300 vier com lista de 1 (defesa), FE pode
`loginAs` direto sem exibir seleção.

**FE-03 — `SelectCompanyView`: renderiza lista do 300.**
Fonte primária: `auth.availableCompanies`; fallback: `session.knownCompanies`.
`select(id)` re-login com `pendingCredentials + companyId` (fluxo já existe,
`:42-67` — reusar). Após 200, `rememberCompany({id, name: tradeName, slug})`
para hidratar histórico. i18n: chaves novas sob `auth.selectCompany.*`
(sem hardcoded).

**FE-04 — `LoginView`: sem mudança estrutural.**
`partial` → select-company permanece; caso 1 agora retorna `authenticated`
→ `targetAfterAuth()` direto. (Opcional B2: esconder `<details>` companyId
manual quando 300-com-lista cobre o caso — não obrigatório.)

### 3.3 Contratos

```
POST /internal/auth/login {email, password} (sem companyId)
→ 200 {accessToken (company_id=<único>), companyId, roles}   [1 ACTIVE]
→ 300 {message, status:300, companies:[{id, tradeName, slug, status}]} [N>1]
→ 403 {message, status:403}                                   [0 ACTIVE] (proposta)
→ 200 {accessToken (company_id=null), roles:[PLATFORM_ADMIN,...]} [admin global]
```

## 4. Testes necessários

| ID | Camada | Caso |
|---|---|---|
| T-BE-01 | unit `AuthServiceImplTest` | login sem companyId + 1 ACTIVE → 200 JWT com `companyId` correto |
| T-BE-02 | unit | login sem companyId + 2 ACTIVE → `TenantRequiredException` com `companies[]` (ids + tradeName/slug, só próprios) |
| T-BE-03 | unit | login sem companyId + 0 ACTIVE → 403 (ou decisão B2) |
| T-BE-04 | unit | PLATFORM_ADMIN sem companyId → 200 global (regressão first-access) |
| T-BE-05 | unit | companyId alheio → 403 (regressão anti-IDOR) |
| T-BE-06 | IT `AuthControllerIT` | 300 real serializa `companies[]`; 200-caso-1 contém `companyId` |
| T-FE-01 | `authService.spec` | 300 com `companies[]` → `TenantRequiredError.companies` parseado; 300 legado sem lista → `[]` |
| T-FE-02 | `useAuthStore.spec` | `partial` preenche `availableCompanies`; `authenticated` caso-1 sem `partial` |
| T-FE-03 | `SelectCompanyView.spec` | renderiza lista do store; click → `loginAs` com id; sucesso → redirect |
| T-E2E | harness H3 | fresh-DB: registro → login cai direto (1 empresa); 2º vínculo → seleção lista 2 nomes reais; PLATFORM_ADMIN → `/companies` |

## 5. Riscos

| Risco | Mitigação |
|---|---|
| Enumeração de tenants via 300 (atacante testa emails e lê empresas) | Lista só após **senha válida** + só vínculos ACTIVE do próprio user; 401 genérico p/ senha errada; rate/lockout já existentes intactos |
| Lookup company N+1 no branch 300 | N pequeno (vínculos por user); batch `findAllById` único |
| Quebra de contrato p/ clientes que tratam 300 como `{message,status}` | Campo aditivo `companies`; fallback FE p/ ausente; versionamento internal já é `/internal` |
| Advice duplicado nos ITs esconder regressão do handler real | T-BE-06 cobre serialização via `security/impl` advice; débito: unificar advice (fora do escopo, registrar tech-debt) |
| Usuário com 1 vínculo INATIVO (expirado) cair em 403 confuso | Mensagem genérica + link "solicitar acesso"; não distinguir ativo/inativo no payload |

## 6. Fora de escopo

- Unificar `GlobalExceptionHandler` dos ITs; paginação da lista (N de vínculos
  por user é pequeno); SSO/OAuth; convite/aceite.
