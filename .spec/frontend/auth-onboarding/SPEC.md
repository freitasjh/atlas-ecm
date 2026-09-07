# SPEC — Frontend Auth + Onboarding (Atlas ECM)

> **ID**: `frontend-auth-onboarding`
> **Status**: `Under Review`
> **Author**: architect
> **Date**: 2026-09-04
> **Source**: PROPOSAL.md + parecer ux-designer `sessoes/atlas-ecm/2026-09-04-ux-login-cadastro.md` (fonte da verdade visual)
> **Backend**: IMUTÁVEL neste batch (company + identity prontos, suite 146 verde)
> **Código**: NENHUM — batch SPEC-only, sem `frontend/`

---

## 1. Architecture Decision Records (ADRs)

### ADR-001: Stack frontend greenfield
- **Decision**: Vue 3.5 + `<script setup lang="ts">` + shadcn-vue (Radix+Tailwind) + Pinia Setup API + vue-router `createWebHistory` + `vue-i18n` (`legacy:false`, pt-BR default) + axios + vee-validate+zod + lucide-vue-next + Vite (`@`→`src/`, proxy `/api`→`:8080`).
- **Context**: AGENTS.md stack definitiva; sem `frontend/` existente; Vuetify proibido.
- **Trade-offs**: shadcn-vue exige composição manual (custo) vs consistência Pulse + tree-shaking (ganho). Pinia Setup API vs Options — Setup alinha com `<script setup>` e testabilidade Vitest.

### ADR-002: Design System Pulse (vinculante ux-designer)
- **Decision**: Adotar Pulse integralmente: acento âmbar `#f97316`, fontes DM Sans (display) + Inter (body), sidebar `240px/64px colapsada`, topbar `56px`, linha âmbar `2px` como assinatura, dark mode zinc.
- **Context**: Parecer ux-designer 2026-09-04 D1–D10.
- **Trade-offs**: Identidade própria vs custo de tokens/temas dark; aceito — diferenciação onboarding compensa.

### ADR-003: Token storage localStorage
- **Decision**: `accessToken` em `localStorage("accessToken")`; memória Pinia como leitura ativa; logout limpa + redirect `/login`.
- **Context**: Backend emite JWT Bearer sem cookie HttpOnly; `security-standard.md` (Frontend Boas Práticas) aceita localStorage para access token neste projeto. `references/security.md` genérico prefere HttpOnly — **overridden pela fonte da verdade do projeto**.
- **Trade-offs**: XSS vaza token (risco) vs sem backend cookie (restrição real); mitigação: CSP `script-src 'self'`, zero `v-html`, sanitização total, expiração curta assumida.

### ADR-004: Contexto tenant via JWT claim (nunca header)
- **Decision**: `company_id` vem do claim JWT RS256; frontend NUNCA envia `X-Tenant-ID`; troca de empresa = re-login (ou re-emissão token via login com `companyId`).
- **Context**: Contratos backend: login aceita `companyId` opcional; 300 exige seleção; demais endpoints autenticados leem contexto do token.
- **Trade-offs**: Simplicidade + anti-spoofing (ganho) vs sem troca silenciosa de tenant (custo aceito v1).

### ADR-005: Wizard 4 steps vs formulário monolítico
- **Decision**: Wizard (D1 ux-designer) por progressive disclosure dos 30+ campos CompanySaveDTO.
- **Context**: Abandono e 409 por campo.
- **Trade-offs**: Mais estado de navegação (custo) vs conversão + validação incremental (ganho).

---

## 2. Domain Context & Bounded Context

- **Bounded Contexts tocados (read-only)**: `company` (registro/consulta), `identity` (auth/sessão). Sem escrita backend.
- **System Type**: SPA pública de onboarding + shell autenticada (`/dashboard` vazio com slot futuro).
- **Tenant lifecycle (frontend view)**: `register (POST /internal/companies → 201) → auto-login → dashboard tenant-scoped`. Suspensão/offboard fora de escopo.

---

## 3. Rotas & Guards

| Rota | Acesso | Comportamento |
|------|--------|---------------|
| `/login` | `public-only` | Card centralizado (email+senha+companyId opcional oculto/avançado); autenticado com tenant válido → redirect `?redirect=` ou `/dashboard` |
| `/register` | `public-only` | Wizard 4 steps; autenticado → `/dashboard` |
| `/select-company` | `auth-partial` (token sem `company_id` OU lista 300 em memória) | Grade de companhias; seleção re-chama login com `companyId`; direto sem contexto → `/login` |
| `/dashboard` | `tenant-required` (token válido + claim `company_id`) | Shell Pulse (sidebar+topbar); sem token → `/login?redirect=/dashboard`; token sem company → `/select-company?redirect=/dashboard` |
| `/:pathMatch(.*)*` | — | Redirect `/login` (não autenticado) ou `/dashboard` (autenticado) |

**Guards** (`router.beforeEach`, ordem): carregar sessão Pinia → `public-only` bloqueia autenticado → `auth-required` exige token válido (expirado = logout + `/login?redirect=`) → `tenant-required` exige `company_id` (ausente = `/select-company?redirect=`) → preservar `query.redirect` em todos os redirects.

```mermaid
flowchart LR
  NAV[Navegação] --> PUB{public-only?}
  PUB -->|sim + authed| DASH[/dashboard]
  PUB -->|sim + anon| ALLOW[render]
  PUB -->|não| AUTH{token válido?}
  AUTH -->|não| LOGIN[/login?redirect=origem]
  AUTH -->|sim| TEN{exige tenant?}
  TEN -->|não| ALLOW
  TEN -->|sim + company_id| ALLOW
  TEN -->|sim sem company| SEL[/select-company?redirect=origem]
```

---

## 4. Stores Pinia & HTTP Layer

### 4.1 `useAuthStore` (auth)
- **State**: `accessToken: string|null` (hydrate `localStorage`), `user: {id,email,name?}|null`, `status: idle|authenticating|authenticated|partial|locked|rateLimited|error`, `lastError: {status,message,fieldErrors?}|null`, `isSubmitting: boolean`.
- **Getters**: `isAuthenticated`, `needsCompanySelection` (status partial OU token sem `company_id`), `authHeader`.
- **Actions**: `login({email,password,companyId?})` (mapeia 200/300/401/423/429 — §7), `loginAs({email,password,companyId})` (pós-201 e seleção), `logout()` (limpa token+user+session + redirect /login), `hydrate()` (startup).
- **Regras**: anti duplo-submit (`isSubmitting` bloqueia + botão spinner); 401 mensagem genérica (sem distinguir email/senha); 300 seta `partial` + delega lista à session; 423/429 toast + mantém credenciais digitadas (nunca senha em log).

### 4.2 `useSessionStore` (session)
- **State**: `companies: [{id,name,slug}]` (payload 300 — `A CONFIRMAR` formato exato), `currentCompany: {id,name,slug}|null` (decode claim `company_id` + liste ou GET by-id — display only), `pendingRedirect: string|null`.
- **Actions**: `setCompanies()`, `selectCompany(id)` (chama `auth.loginAs` com credenciais da etapa login — NÃO pede senha de novo se sessão parcial válida; se backend exigir re-login completo, SPEC fallback: volta a `/login` com `companyId` pré-preenchido), `setCurrentFromToken()`, `clear()`.
- **Invariante**: `currentCompany != null` ⟺ token possui `company_id` válido.

### 4.3 Axios (`src/lib/axios.ts`)
- **Instance** `http`: `baseURL = import.meta.env.VITE_API_URL ?? '/api'`; timeout 15s; `Content-Type: application/json`.
- **Request interceptor**: injeta `Authorization: Bearer <token>` se presente; injeta `X-Correlation-ID: crypto.randomUUID()`; NUNCA `X-Tenant-ID`.
- **Response interceptor**: sucesso passthrough; `401` → `auth.logout()` + redirect `/login?redirect=` (refresh CONDICIONAL: só se backend expuser endpoint — hoje NÃO especificado, logo logout limpo); `423/429` → toast + propaga para store; `409/400` → propaga fieldErrors para formulário (sem toast genérico que esconda campo).
- **Vite proxy dev**: `/api → http://localhost:8080` (`changeOrigin:true`); frontend chama `/api/internal/...`.

---

## 5. Wizard /register (4 steps)

Estrutura: `RegisterView.vue` (stepper + `<KeepAlive>` steps + resumo lateral) + `useRegisterWizard` composable (step atual, draft por step, validação por step via zod, submit final único).

| Step | Campos (CompanySaveDTO progressive disclosure) | Validação client (zod) |
|------|------------------------------------------------|------------------------|
| 1 Identificação | `personType` PJ/PF toggle; `document` (CNPJ/CPF máscara dinâmica, strip pontuação no payload); `legalName`/`tradeName` (PJ) ou `fullName` (PF); `slug` preview editável (derivado `SlugUtils` espelho: lowercase, espaços→`-`, remove acentos; editável com debounce + hint URL `atlas.ecm/c/{slug}`) | document dígitos (14 PJ/11 PF) + dv; slug `^[a-z0-9-]{3,64}$`; nome ≥3 |
| 2 Contato | `email` (admin/contato), `phone`, `website?`, `contactName?` | email RFC, phone E.164-BR dígitos ≥10, website URL opcional |
| 3 Endereço | `cep` (máscara `00000-000`, ViaCEP auto-fill `street,district,city,state` editáveis pós-fill + `number,complement`) | cep 8 dígitos; ViaCEP best-effort (falha = manual, nunca bloqueia); UF 2 letras |
| 4 Admin root | `adminName`, `adminEmail`, `password` + `confirm` (strength meter: comprimento≥10 + maiúscula + número + símbolo; barra 0-4 + labels `auth.password.strength.*`) + aceite termos checkbox | senha score ≥3, confirm igual, termos obrigatório |

**Regras transversais**: validação por step bloqueia avançar; draft persistido em memória (perda ao reload aceita v1 — sem `localStorage` de PII); anti duplo-submit no finish; POST único no finish; sucesso 201 → auto-login (`loginAs` credenciais admin) → `/dashboard`; 409 por campo (slug/document/email) → volta ao step do campo com inline + retenção de todo o draft; 400 → inline por campo + resumo topo com anchor.

---

## 6. Telas /login & /select-company & /dashboard shell

- **/login**: card centralizado Pulse (logo + linha âmbar 2px); campos email/senha + `companyId` em `<details>` avançado (para re-login tenant); submit → store.login; 200 com `company_id` → redirect; 300 → `/select-company`; erros §7; link "Criar companhia → /register".
- **/select-company**: título `auth.selectCompany.title`; grade cards (nome+slug, avatar inicial); clique → `selectCompany(id)` com spinner no card; "usar outra conta" → logout; sem lista e sem token → redirect `/login`.
- **/dashboard (shell)**: sidebar 240/64 + topbar 56px + `<RouterView/>` vazio + placeholder `dashboard.empty`; exibe `currentCompany.name`; botão logout; sem conteúdo de domínio (fora de escopo).
- **Estados**: loading `Skeleton`, empty, error com retry — obrigatórios em select-company e dashboard shell.

---

## 7. Tratamento de Status HTTP (contrato vinculante)

| Status | Origem | UX |
|--------|--------|----|
| 200 login (com `company_id`) | `POST /internal/auth/login` | Salva token+user, session atual, redirect |
| 300 multi-tenant | login sem `companyId` multi-membership | `partial`, salva lista, vai `/select-company` (NÃO erro) |
| 201 | `POST /internal/companies` | Toast `company.created`, auto-login, `/dashboard` |
| 400 validação | ambos POST | Inline por campo + resumo com anchor; retenção total |
| 401 genérico | login | Mensagem única `auth.errors.invalidCredentials`; sem enumeração; sem toast distinto |
| 409 slug/document | register | Inline no campo (`company.errors.slugTaken` / `documentTaken`) + sugestão slug alternativo; foca campo |
| 423 locked | login | Toast `auth.errors.locked` + desabilita submit com countdown se `Retry-After` |
| 429 rate | qualquer | Toast `common.errors.rateLimited` + backoff client (desabilita 30s) |

---

## 8. Contratos API (espelho backend — IMUTÁVEIS)

### 8.1 POST /internal/companies → 201 / 409 / 400
```http
POST /api/internal/companies
Content-Type: application/json
X-Correlation-ID: <uuid>

{
  "personType": "PJ", "document": "12345678000195",
  "legalName": "Atlas Ltda", "tradeName": "Atlas",
  "slug": "atlas-ltda",
  "email": "contato@atlas.com", "phone": "+5511999999999",
  "address": { "cep": "01310100", "street": "Av. Paulista", "number": "1000",
               "district": "Bela Vista", "city": "São Paulo", "state": "SP" },
  "admin": { "name": "Root", "email": "root@atlas.com", "password": "••••" }
}
```
```http
201 Created
{ "id": "<uuid>", "slug": "atlas-ltda", "...": "projeção backend" }

409 Conflict
{ "field": "slug|document|email", "message": "..." }

400 Bad Request
{ "errors": [{ "field": "document", "message": "..." }] }
```

### 8.2 POST /internal/auth/login → 200 / 300 / 401 / 423 / 429
```http
POST /api/internal/auth/login
{ "email": "root@atlas.com", "password": "••••", "companyId": "<uuid|opcional>" }
```
```http
200 OK
{ "accessToken": "<JWT RS256 com claim company_id>", "user": { "id": "...", "email": "..." } }

300 Multiple Choices  — A CONFIRMAR formato exato com backend
{ "companies": [{ "id": "<uuid>", "name": "...", "slug": "..." }] }

401 Unauthorized — corpo genérico, sem indicar email vs senha
423 Locked — conta bloqueada | 429 Too Many Requests (+ Retry-After)
```

### 8.3 GET autenticados (uso futuro shell/debug — fora do fluxo crítico)
`GET /internal/companies/by-slug/{slug}`, `GET /internal/companies/{id}`, `PUT /internal/companies/{id}`, `PATCH /internal/companies/{id}/status`, `GET /internal/companies/filter` — todos Bearer, sem header tenant. Wizard v1 NÃO os consome (display pós-login vem do claim+l0cal lista).

---

## 9. i18n Keys (pt-BR obrigatório, en-US esqueleto)

```
auth.login.title|email|password|companyId.advanced|submit|loggingIn
auth.errors.invalidCredentials|locked|rateLimited|sessionExpired
auth.selectCompany.title|empty|useAnotherAccount
auth.password.strength.0..4 (muito fraca→excelente)|hint
auth.register.steps.identification|contact|address|admin
auth.register.next|back|finish|submitting|slugHint|viacepFailed
company.fields.* (30+ espelho DTO) | company.created
company.errors.slugTaken|documentTaken|emailTaken|invalidDocument
common.actions.retry|cancel|save|loading|empty|error|rateLimited
validation.required|email|cpf|cpnj|min|max|match|terms
dashboard.empty.title|empty.body|company.current|logout
```

Regra: zero literal em template/script/placeholder/aria-label/tooltip; `*_META` guardam `labelKey`.

---

## 10. UX / Visual — Parecer ux-designer (VINCULANTE)

Pulse: acento `#f97316` (CTAs, foco, stepper ativo, linha assinatura 2px sob logo/topo card); DM Sans títulos + Inter corpo (Google Fonts, `font-display` swap); sidebar `240px` (`64px` colapsada, ícones lucide) + topbar `56px` (company switcher display-only + logout); cards `radius 12-16px`, sombra suave, fundo light `#fafafa`/dark `zinc-950`; dark mode zinc via `class` toggle persistido (default sistema).
Responsivo `1280×800` (wizard 2 colunas + resumo) e `375×800` (stepper compacto, 1 coluna); foco visível âmbar `:focus-visible`; aria-labels em todos inputs/botões/stepper; contraste AA; spinner no botão (não overlay global) + `aria-busy`; toasts `sonner`/shadcn `toast` (sucesso/423/429 apenas — 400/401/409 são inline).
Máscara dinâmica: CPF `000.000.000-00` ↔ CNPJ `00.000.000/0000-00` ao trocar PJ/PF (preserva dígitos); CEP `00000-000` + trigger ViaCEP com debounce 500ms; telefone `(00) 00000-0000`.

---

## 11. Critérios de Aceite (7 itens do batch)

1. PROPOSAL + SPEC salvos em `.spec/frontend/auth-onboarding/` ✅ (este arquivo + PROPOSAL.md)
2. Parecer ux-designer incorporado em §10 + D1–D10 refletidos (§2 ADR-002/005, §5, §7) ✅
3. Zero 🔴 spec-review/security-review pendente (§13–14) ✅
4. Nenhum código frontend escrito (`ls frontend` inexistente) ✅
5. Rotas/guards/stores/interceptors/wizard/máscaras/ViaCEP/strength especificados (§3–6) ✅
6. Status 200/300/400/401/409/423/429 + i18n + contratos (§7–9) ✅
7. Plano de testes Vitest + DevTools (§12) ✅

---

## 12. Plano de Testes (próximo batch implementa; SPEC define)

**Vitest (happy-dom, `*.spec.ts`, ≥70% novo código)**: stores auth/session (login 200/300/401/423/429, seleção, logout limpa, hydrate); guards (4 redirects + preservação `?redirect=`); composable wizard (avanço bloqueado inválido, slug regex, CPF/CNPJ dv, ViaCEP fallback, strength score); services (Bearer injetado, Correlation-ID presente, sem `X-Tenant-ID`, 409→fieldErrors); i18n (todas as chaves pt-BR resolvidas, zero literal via lint custom).
**Chrome DevTools (harness por fluxo)**: Network sem `/api/api/`, sem 4xx/5xx inesperado, payload strip pontuação + `X-Correlation-ID`; Console zero `[ERROR]/[WARN]`; Snapshot elementos+aria; Screenshot `1280×800` + `375×800`; i18n troca locale sem hardcoded; ViaCEP mockado + real.
**Comandos**: `npm run test:run`, `npm run build` (`vue-tsc --noEmit && vite build`), `npm run lint`.

---

## 13. spec-review (auto-revisão — scorecard)

| Categoria | Status | Nota |
|-----------|--------|------|
| Estrutura/Título/Escopo/Camada/Dependências/Riscos | ✅ | ID, in/out, bounded contexts, riscos §6 PROPOSAL |
| Requisitos funcionais (stories+aceite+erros+edge) | ✅ | Jornadas §3/5/6, aceite §11, erros §7, edges (ViaCEP down, slug race, 300 sem lista, token expirado) |
| Frontend standards (setup/Pinia/service/i18n/icons/guards) | ✅ | `<script setup>`, Pinia Setup, services class, i18n mandatório, lucide, guards preservados |
| Segurança SPEC-level | ✅ | §14 cobre A01/A07, anti-enumeração, sem segredo versionado |
| Testabilidade | ✅ | §12 com casos por camada |

**Gaps corrigidos nesta revisão**: (a) 🔴 refresh assumido → marcado CONDICIONAL + fallback logout (§4.3); (b) 🟠 payload 300 exato desconhecido → `A CONFIRMAR` + spike task proposta (§8.2 + TASKS proposta T0); (c) 🟠 CompanySaveDTO campo-a-campo ausente → progressive disclosure + task levantamento DTO (TASKS T0); (d) 🟡 `references/frontend.md` sugere cookie HttpOnly/Options API — overridden com justificativa ADR-003/nota. **Zero 🔴 pendente.**
**Score: 9.2/10** (perde 0.8 pela confirmação pendente do payload 300 — fora do controle deste batch backend-imutável).

---

## 14. security-review Fase 1 (STRIDE + OWASP)

### Threat Model (STRIDE)

| Threat | Fluxo | Risco | Mitigação SPEC |
|--------|-------|-------|----------------|
| Spoofing | login credential stuffing | Alto | Mensagem 401 genérica; 429 backoff; sem enumeração; senha nunca logada |
| Tampering | register MITM / slug hijack | Médio | HTTPS prod (infra); slug validado server (fonte verdade); preview client é hint |
| Repudiation | disputas de cadastro | Baixo | `X-Correlation-ID` por request; backend audita (fora SPEC) |
| Information Disclosure | 401/400 revelam usuário existente; token em storage | Alto | 401 genérico; 409 só pós-autorização implícita de registro (campo público slug/document — aceito); zero `v-html`; CSP; sem PII em `localStorage` além do token |
| DoS | brute-force login/register spam | Médio | Respeita 429/423 backend; backoff client; captcha previsto como follow-up (não neste batch) |
| Elevation | acesso dashboard sem tenant; troca company manual | Alto | Guard `tenant-required`; sem header tenant spoofável; troca só via re-login |

### OWASP A01/A07 + checklist Fase 1
- A01: rotas públicas justificadas (login/register); resto `tenant-required`; sem IDOR client (IDs só via token/lista 300). ✅
- A07: 401 genérico, lockout 423 + rate 429 UX, expiração→logout, sem credencial em URL/log/código. ✅
- Rate limiting: server (backend) + backoff client. ✅ parcial (captcha futuro documentado).
- **Gaps**: 🔴 0 | 🟠 0 | 🟡 1 (captcha/anti-bot pós-MVP — registrado como follow-up, não bloqueador). **Verdict: pass (Fase 1).**

---

## 15. Perguntas Abertas (para TASKS T0 — sem bloquear SPEC)

1. Formato exato do corpo 300 (chave `companies`? paginado? token parcial incluído?) — confirmar no backend `identity` antes de codar SelectCompany.
2. CompanySaveDTO campo-a-campo (30+ nomes/tipos/required) — extrair do backend para zod schemas.
3. Endpoint refresh existe? (assumido NÃO — confirmar; se existir, SPEC §4.3 vira refresh+replay).
4. `Retry-After` em 423/429 (header ou corpo?) — define countdown UX.

---

## 16. Delta Specs

## Delta: `AGENTS.md`

### MODIFIED
> **Seção alvo**: `Estado atual` (parágrafo company/identity)
```
... `identity` com `api/impl/dbupdate/web/internal` completos após `identity-rich-user` 2026-09-04 (...). Frontend Auth+Onboarding SPEC aprovada 2026-09-04 (`.spec/frontend/auth-onboarding/` — PROPOSAL+SPEC, sem código; implementação delegada ao próximo batch via TASKS). ...
```

## Delta: `.agents/rules/frontend-coding-standards.md`

### ADDED
```
## Auth + Onboarding (Atlas ECM — SPEC 2026-09-04)

Rotas `/login /register /select-company /dashboard` (shell). Guards `public-only|auth-required|tenant-required` com `?redirect=` preservado. Stores `useAuthStore` (token/user/status) + `useSessionStore` (companies/currentCompany). Axios `http`: Bearer + `X-Correlation-ID`, nunca `X-Tenant-ID`; 401→logout+redirect (refresh condicional). Wizard 4 steps + slug preview editável + máscara CPF/CNPJ dinâmica + ViaCEP best-effort + strength meter. Erros: 300→select-company, 409/400 inline por campo com retenção, 401 genérico, 423/429 toast+backoff. i18n `auth.*|company.*|common.*` pt-BR, zero hardcoded. Token `localStorage("accessToken")` (exceção documentada ADR-003).
```
> **Inserir após**: `## Internationalization (MANDATORY)`

---

## Resumo do Impacto

| Documento | ADDED | MODIFIED | REMOVED |
|-----------|-------|----------|---------|
| `AGENTS.md` | 0 | 1 | 0 |
| `.agents/rules/frontend-coding-standards.md` | 1 | 0 | 0 |

---

## 17. Proposta de TASKS (próximo batch — NÃO executar aqui)

- T0 Spike contrato: extrair CompanySaveDTO real + payload 300 + refresh? + Retry-After (bloqueia T1–T3).
- T1 Scaffold frontend (Vite+deps+alias+proxy+i18n+router shell+axios+theme Pulse).
- T2 Auth core (stores+guards+interceptors+Login+SelectCompany+Dashboard shell) + Vitest.
- T3 Register wizard (4 steps+máscaras+ViaCEP+strength+slug) + Vitest + DevTools harness.
- T4 i18n completo + responsivo + a11y + `npm run build` verde.
