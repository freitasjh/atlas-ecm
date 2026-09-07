# Implementation Plan: Frontend Auth + Onboarding (Atlas ECM)

## 1. Context & SPEC Traceability
- **Target Specification**: `.spec/frontend/auth-onboarding/SPEC.md` (317 linhas, score 9.2/10, security Fase 1 pass)
- **Proposal**: `.spec/frontend/auth-onboarding/PROPOSAL.md`
- **Goal**: Traduzir a SPEC em plano executável frontend-only, sem tocar backend. Backend IMUTÁVEL (company + identity, suite 146 verde).
- **Código neste batch**: NENHUM — apenas PLAN + TASKS.

### 1.1 SPEC Validation Report
- **Status**: Validated with Warnings (1 warning herdado da SPEC §13: payload 300 exato `A CONFIRMAR`).
- **Identified Gaps/Warnings**:
  - W1: Formato exato corpo 300 (chave `companies`? paginado? token parcial incluído?) — SPEC §8.2 + §15-Q1.
  - W2: CompanySaveDTO campo-a-campo (30+ nomes/tipos/required) — SPEC §15-Q2.
  - W3: Endpoint refresh existe? (assumido NÃO) — SPEC §15-Q3.
  - W4: `Retry-After` em 423/429 (header ou corpo?) — SPEC §15-Q4.
- **Assumptions Made** (todas CONDICIONAIS, validadas no T0 spike; se falsas, SPEC §4.3/§8.2 é emendada sem re-SPEC):
  - A1: 300 retorna `{ companies: [{id,name,slug}] }` + token parcial OU sem token (spike confirma).
  - A2: CompanySaveDTO espelho SPEC §8.1 (personType/document/legalName/tradeName/slug/email/phone/address/admin) — spike extrai nomes reais.
  - A3: Sem endpoint refresh → 401 = logout limpo + redirect (SPEC §4.3 fallback).
  - A4: 423/429 trazem `Retry-After` header (se corpo, adapter no interceptor).

## 2. Technical Strategy
### 2.1 Backend Strategy
- **N/A — backend imutável.** Consumo read-only: `POST /api/internal/companies`, `POST /api/internal/auth/login`. Sem migration, sem endpoint novo, sem mudança de contrato.

### 2.2 Frontend Strategy
- **Framework**: Vue 3.5 + `<script setup lang="ts">` + Vite (alias `@`→`src/`, proxy `/api`→`:8080`).
- **UI**: shadcn-vue (Radix + Tailwind) + lucide-vue-next; tema Pulse (âmbar `#f97316`, DM Sans + Inter, sidebar 240/64, topbar 56px, linha 2px, dark zinc `class`).
- **State Management**: Pinia Setup API — `useAuthStore` (SPEC §4.1) + `useSessionStore` (SPEC §4.2).
- **HTTP**: axios instance `http` (baseURL `VITE_API_URL ?? '/api'`, timeout 15s, Bearer + `X-Correlation-ID`, nunca `X-Tenant-ID`).
- **Forms**: vee-validate + zod (schemas por step do wizard); máscaras manuais (CPF/CNPJ dinâmica, CEP, telefone).
- **i18n**: vue-i18n `legacy:false`, pt-BR completo + en-US esqueleto; zero literal (SPEC §9).
- **Router**: vue-router `createWebHistory` + `beforeEach` (public-only → auth-required → tenant-required, `?redirect=` preservado).
- **Testes**: Vitest + happy-dom (`*.spec.ts`, ≥70% novo código) + Chrome DevTools harness por fluxo.

### 2.3 Infrastructure Strategy
- **Deployment Model**: SPA estática (Vite build) servida pelo mesmo host do backend em dev via proxy; prod fora de escopo.
- **CI/CD**: `npm run test:run` + `npm run build` (`vue-tsc --noEmit && vite build`) + `npm run lint` verdes por fase.

## 3. Architecture Realization & Constraint Mapping
| SPEC Reference | Constraint | Enforcement Point | Failure Mode | Implementation Strategy |
|----------------|------------|-------------------|--------------|-------------------------|
| ADR-003 + security §14 | Token em `localStorage("accessToken")` (exceção documentada) | `useAuthStore.hydrate/login/logout` + axios interceptor | XSS vaza token; PII em storage | Só token em storage (nunca senha/PII); CSP `script-src 'self'`; zero `v-html`; logout limpa tudo |
| ADR-004 + §14 Elevation | Tenant via claim `company_id`; NUNCA header `X-Tenant-ID` | Guards `tenant-required` + axios (ausência de header) + teste de interceptor | Spoofing tenant; IDOR cross-tenant | Decode claim client (display) + server é fonte da verdade; troca = re-login com `companyId` |
| §3 Guards | `public-only/auth-required/tenant-required` + `?redirect=` | `router.beforeEach` (ordem SPEC §3) | Loop redirect; rota protegida exposta | Ordem fixa pub→auth→tenant; teste dos 4 redirects + preservação query |
| §7 Status map | 200/300/400/401/409/423/429 mapeados sem enumeração | Stores + interceptors + forms inline | 401 distingue usuário; 409 perde draft; 300 tratado como erro | 401 genérico; 409/400 inline por campo + retenção; 300→select-company; 423/429 toast+backoff |
| ADR-005 + §5 | Wizard 4 steps, validação por step, POST único | `useRegisterWizard` + zod schemas + KeepAlive | Avanço inválido; perda draft; duplo-submit | Bloqueia avanço inválido; draft em memória; `isSubmitting` + spinner; 409 volta ao step do campo |
| §9 i18n | Zero literal; `*_META` com `labelKey` | Lint custom + spec i18n | String hardcoded; chave ausente | Todas as chaves SPEC §9 em pt-BR; en-US esqueleto; teste resolve-todas |
| §10 Pulse | Tema + responsivo 1280/375 + a11y AA | Tailwind theme + componentes ui/* | Quebra mobile; foco invisível; sem aria | Tokens Pulse; stepper compacto mobile; `:focus-visible` âmbar; aria em inputs/stepper |
| §4.3 refresh | Refresh CONDICIONAL (assumido inexistente) | Response interceptor 401 | Loop retry infinito; sessão fantasma | 401 = logout + redirect (sem retry); se T0 achar endpoint, emenda SPEC + replay único |

## 4. Module & Code Structure
| Module Name | Responsibilities | Boundaries & Communication |
|-------------|------------------|----------------------------|
| `src/lib/axios.ts` | Instance `http` + interceptors | Lido por services; nunca importa stores diretamente (injeção via callback ou import Pinia fora de ciclo) |
| `src/modules/auth/service/` | `AuthService`, `CompanyService`, `ViaCepService` (class-based, `http` de `@/lib/axios`) | Chamados por stores/composables; retornam DTOs tipados; mapeiam fieldErrors |
| `src/modules/auth/store/` | `useAuthStore`, `useSessionStore` | Únicos donos de token/companies; router guards leem getters |
| `src/router/` | Rotas + `beforeEach` + lazy views | Depende de stores (getters) — nunca de services |
| `src/modules/auth/pages/` | `LoginView`, `RegisterView`, `SelectCompanyView`, `DashboardShell` | Usam stores + composables; sem chamada `http` direta |
| `src/modules/auth/components/` | Steps wizard + slug preview + strength meter | Props/emits; validação via zod schemas em `model/` |
| `src/modules/auth/model/` | DTOs, zod schemas, `SlugUtils`, máscaras | Puro TS, zero dependência Vue |
| `src/i18n/messages/` | `pt-BR.ts` completo + `en-US.ts` esqueleto | Consumido via `useI18n().t()`; `*_META` com `labelKey` |
| `src/components/ui/` | shadcn-vue gerados (button/card/dialog/input/table/badge/skeleton/toast) | Base visual; sem regra de negócio |

## 5. Risks & Complexity Analysis
- **🔥 CRITICAL RISK: Contrato 300/DTO divergente (W1/W2)** — Mitigação: T0 spike BLOQUEADOR; nada de T1–T3 começa sem `CONTRACT.md` validado contra backend real (MockMvc + leitura `CompanySaveDTO` + teste login 300).
- **🟠 HIGH: Refresh inexistente vs interceptor com retry** — Mitigação: default logout limpo; replay só se T0 provar endpoint.
- **🟠 HIGH: Slug race 409 pós-preview** — Mitigação: preview é hint; 409 inline + sugestão alternativa + foco no campo + draft retido.
- **🟡 MEDIUM: ViaCEP fora do ar** — Mitigação: best-effort + debounce 500ms; falha nunca bloqueia; campos editáveis pós-fill.
- **🟡 MEDIUM: XSS via token localStorage** — Mitigação: CSP, zero `v-html`, sanitização, sem PII em storage (aceito ADR-003).
- **🟢 LOW: i18n incompleto / dark-mode drift** — Mitigação: teste resolve-todas + screenshots 1280/375 + toggle dark.

## 6. Implementation Phases & Dependencies
### Phase T0: Spike Contrato (BLOQUEADOR — 1 task, sem código frontend)
- **Dependencies**: None. **Blocks**: T1, T2, T3, T4.
- **Scope**: Extrair CompanySaveDTO real (30+ campos), capturar payload 300 real, confirmar refresh? e Retry-After. Saída: `.spec/frontend/auth-onboarding/CONTRACT.md` (contrato validado). Sem `frontend/` ainda.

### Phase T1: Scaffold (infra bootstrap — 6 tasks)
- **Dependencies**: T0 (CONTRACT.md aprovado).
- **Scope**: Vite + deps + alias + proxy + theme Pulse + i18n shell + router shell + axios base + ui shadcn. Sem regra de negócio.

### Phase T2: Auth Core (7 tasks)
- **Dependencies**: T1.
- **Scope**: Services + stores + guards + interceptors + Login + SelectCompany + Dashboard shell + Vitest auth.

### Phase T3: Register Wizard (7 tasks)
- **Dependencies**: T1 (scaffold) + T0 (DTO); compõe com T2 (loginAs pós-201).
- **Scope**: 4 steps + máscaras + ViaCEP + strength + slug + submit 201 + auto-login + Vitest wizard + DevTools harness.

### Phase T4: i18n Completo + Responsivo + a11y + Build Verde (4 tasks + 3 VAL)
- **Dependencies**: T2 + T3.
- **Scope**: pt-BR total + en-US esqueleto + 1280/375 + dark + foco/aria + `test:run` + `build` + `lint` verdes + harness DevTools final.

## 7. Critical Execution Path
*Fluxo mínimo do MVP: cadastro → login → tenant → shell.*
- `FE-00 (spike contrato)` → `FE-01 (scaffold)` → `FE-07 (axios+interceptors)` → `FE-08 (auth store)` → `FE-10 (guards)` → `FE-11 (login)` → `FE-14 (wizard steps)` → `FE-18 (submit 201 + auto-login)` → `VAL-01 (build+testes verdes)`

## 8. Atomic Task Breakdown & Execution Graph
### Spike (T0 — sem código)
- **[FE-00]** [ ] Spike contrato backend (DTO real + payload 300 + refresh? + Retry-After) → `CONTRACT.md`
  - **Depends on**: None (BLOQUEADOR de tudo)
  - **Layer**: Contract/Discovery
  - **Artifact**: `.spec/frontend/auth-onboarding/CONTRACT.md`
  - **Enforcement**: Nenhum código T1+ sem CONTRACT aprovado
  - **Constraint Ref**: SPEC §8 + §15-Q1..Q4
  - **Framework Detail**: Leitura `CompanySaveDTO` + `AuthController` backend + curl login 300 real

### Frontend Tasks (T1 — Scaffold)
- **[FE-01]** [ ] Scaffold Vite + deps + alias + proxy
  - **Depends on**: FE-00 — **Layer**: Frontend/Infra — **Artifact**: `frontend/` + `vite.config.ts` + `package.json` — **Enforcement**: `/api`→`:8080`, `@`→`src/` — **Constraint Ref**: ADR-001 — **Framework Detail**: Vite + vue-tsc
- **[FE-02]** [ ] Theme Pulse + shadcn-vue base + dark mode
  - **Depends on**: FE-01 — **Layer**: Frontend — **Artifact**: `src/assets/styles/*` + `src/components/ui/*` — **Enforcement**: âmbar `#f97316`, DM Sans+Inter, zinc dark — **Constraint Ref**: ADR-002 + SPEC §10
- **[FE-03]** [ ] i18n shell (infra + esqueleto chaves)
  - **Depends on**: FE-01 — **Layer**: Frontend — **Artifact**: `src/i18n/*` — **Enforcement**: `legacy:false`, pt-BR default — **Constraint Ref**: SPEC §9
- **[FE-04]** [ ] Router shell + layouts (blank/default) + 404
  - **Depends on**: FE-01 — **Layer**: Frontend — **Artifact**: `src/router/index.ts` — **Enforcement**: `createWebHistory`, lazy views — **Constraint Ref**: SPEC §3
- **[FE-05]** [ ] Axios base + Correlation-ID (sem auth ainda)
  - **Depends on**: FE-01 — **Layer**: Frontend — **Artifact**: `src/lib/axios.ts` — **Enforcement**: baseURL, timeout 15s, `X-Correlation-ID`, nunca `X-Tenant-ID` — **Constraint Ref**: SPEC §4.3
- **[FE-06]** [ ] Models + SlugUtils + máscaras puras (sem Vue)
  - **Depends on**: FE-00 — **Layer**: Frontend — **Artifact**: `src/modules/auth/model/*` — **Enforcement**: slug regex `^[a-z0-9-]{3,64}$`, CPF/CNPJ dv — **Constraint Ref**: SPEC §5

### Frontend Tasks (T2 — Auth Core)
- **[FE-07]** [ ] Interceptors auth (Bearer + 401/423/429 mapping)
  - **Depends on**: FE-05 — **Layer**: Frontend — **Artifact**: interceptors em `src/lib/axios.ts` — **Enforcement**: 401→logout+redirect; 423/429→toast+propaga — **Constraint Ref**: SPEC §4.3 + §7
- **[FE-08]** [ ] `useAuthStore` (login/loginAs/logout/hydrate)
  - **Depends on**: FE-07 — **Layer**: Frontend — **Artifact**: `src/modules/auth/store/useAuthStore.ts` — **Enforcement**: anti duplo-submit, 401 genérico, 300→partial — **Constraint Ref**: SPEC §4.1 + §7
- **[FE-09]** [ ] `useSessionStore` (companies/currentCompany/selectCompany)
  - **Depends on**: FE-08 — **Layer**: Frontend — **Artifact**: `src/modules/auth/store/useSessionStore.ts` — **Enforcement**: invariante `currentCompany ⟺ company_id` — **Constraint Ref**: SPEC §4.2
- **[FE-10]** [ ] Guards `beforeEach` (ordem + `?redirect=`)
  - **Depends on**: FE-08, FE-09 — **Layer**: Frontend — **Artifact**: `src/router/guards.ts` — **Enforcement**: pub→auth→tenant, preserva redirect — **Constraint Ref**: SPEC §3
- **[FE-11]** [ ] `LoginView` (card Pulse + companyId avançado)
  - **Depends on**: FE-08, FE-10 — **Layer**: Frontend — **Artifact**: `src/modules/auth/pages/LoginView.vue` — **Enforcement**: link →/register; 200→redirect, 300→/select-company — **Constraint Ref**: SPEC §6
- **[FE-12]** [ ] `SelectCompanyView` (grade + spinner por card)
  - **Depends on**: FE-09 — **Layer**: Frontend — **Artifact**: `src/modules/auth/pages/SelectCompanyView.vue` — **Enforcement**: estados loading/empty/error + retry — **Constraint Ref**: SPEC §6 + W1
- **[FE-13]** [ ] `DashboardShell` (sidebar/topbar Pulse + slot vazio)
  - **Depends on**: FE-10 — **Layer**: Frontend — **Artifact**: `src/modules/auth/pages/DashboardShell.vue` — **Enforcement**: exibe currentCompany, logout — **Constraint Ref**: SPEC §6

### Frontend Tasks (T3 — Wizard)
- **[FE-14]** [ ] `RegisterView` shell + `useRegisterWizard` + stepper
  - **Depends on**: FE-06 — **Layer**: Frontend — **Artifact**: `RegisterView.vue` + composable — **Enforcement**: KeepAlive, validação por step bloqueia avanço — **Constraint Ref**: ADR-005 + SPEC §5
- **[FE-15]** [ ] Step 1 Identificação (PJ/PF + máscara dinâmica + slug preview)
  - **Depends on**: FE-14 — **Layer**: Frontend — **Artifact**: `StepIdentification.vue` — **Enforcement**: zod dv + slug hint `atlas.ecm/c/{slug}` — **Constraint Ref**: SPEC §5
- **[FE-16]** [ ] Step 2 Contato + Step 3 Endereço + ViaCEP
  - **Depends on**: FE-14 — **Layer**: Frontend — **Artifact**: `StepContact.vue` + `StepAddress.vue` + `ViaCepService` — **Enforcement**: ViaCEP best-effort debounce 500ms, nunca bloqueia — **Constraint Ref**: SPEC §5
- **[FE-17]** [ ] Step 4 Admin root + strength meter + termos
  - **Depends on**: FE-14 — **Layer**: Frontend — **Artifact**: `StepAdmin.vue` — **Enforcement**: score ≥3, confirm igual, termos obrigatório — **Constraint Ref**: SPEC §5
- **[FE-18]** [ ] Submit 201 + error mapping 409/400 + auto-login
  - **Depends on**: FE-15, FE-16, FE-17, FE-08 — **Layer**: Frontend — **Artifact**: `CompanyService.register` + wizard finish — **Enforcement**: inline por campo + retenção draft; 201→loginAs→/dashboard — **Constraint Ref**: SPEC §5 + §7
- **[FE-19]** [ ] Vitest wizard (schemas + composable + services)
  - **Depends on**: FE-18 — **Layer**: Frontend/Test — **Artifact**: `*.spec.ts` wizard — **Enforcement**: ≥70% novo código — **Constraint Ref**: SPEC §12
- **[FE-20]** [ ] DevTools harness wizard (Network/Console/Snapshot)
  - **Depends on**: FE-18 — **Layer**: Frontend/Validation — **Artifact**: `.spec/frontend/auth-onboarding/harness/` — **Enforcement**: sem `/api/api/`, zero ERROR/WARN — **Constraint Ref**: SPEC §12

### Frontend Tasks (T4 — Polish + Green Build)
- **[FE-21]** [ ] i18n pt-BR completo + en-US esqueleto (todas as chaves §9)
  - **Depends on**: FE-11, FE-12, FE-13, FE-18 — **Layer**: Frontend — **Artifact**: `src/i18n/messages/*.ts` — **Enforcement**: zero literal (lint) — **Constraint Ref**: SPEC §9
- **[FE-22]** [ ] Responsivo 1280/375 + dark mode + screenshots
  - **Depends on**: FE-11, FE-12, FE-13, FE-18 — **Layer**: Frontend — **Artifact**: ajustes Tailwind + screenshots harness — **Enforcement**: stepper compacto mobile — **Constraint Ref**: SPEC §10
- **[FE-23]** [ ] a11y (aria + foco âmbar + contraste AA)
  - **Depends on**: FE-22 — **Layer**: Frontend — **Artifact**: aria-labels + `:focus-visible` — **Enforcement**: AA, `aria-busy` em submits — **Constraint Ref**: SPEC §10
- **[FE-24]** [ ] Vitest auth/session/guards + lint i18n
  - **Depends on**: FE-08, FE-09, FE-10 — **Layer**: Frontend/Test — **Artifact**: `*.spec.ts` auth — **Enforcement**: login 200/300/401/423/429, 4 redirects — **Constraint Ref**: SPEC §12

### Validation (VAL — green build)
- **[VAL-01]** [ ] `npm run test:run` verde (≥70% novo código)
- **[VAL-02]** [ ] `npm run build` verde (`vue-tsc --noEmit && vite build`)
- **[VAL-03]** [ ] `npm run lint` verde + DevTools final (Network/Console/Snapshot 1280+375)

## 9. Event Implementation Mapping (MANDATORY)
*SPEC sem eventos de domínio (frontend-only, sem broker/outbox). N/A justificado.*

| Event Name | Producer Task ID | Outbox Task ID | Broker Task ID | Consumer Task ID |
|------------|------------------|----------------|----------------|------------------|
| N/A — sem eventos (SPA consome REST síncrono; futuros `DocumentCreated` etc. fora de escopo PROPOSAL §3) | N/A | N/A | N/A | N/A |

## 10. Execution Readiness Checklist
- [x] All tasks have valid dependencies (no circular references — T0→T1→T2/T3→T4→VAL).
- [x] All SPEC events generated the 4 mandatory tasks (N/A justificado — sem eventos, §9).
- [x] Mandatory testing tasks created (FE-19, FE-20, FE-24, VAL-01/02/03; multi-tenant via guards 300/claim — tenant isolation server-side é backend, já coberto pela suite 146).
- [x] Base Infra tasks explicitly defined (FE-01 scaffold, FE-05 axios base, FE-04 router shell precedem domínio).
- [x] Critical Execution Path maps only the core flow (§7).

## Appendix — Plan-Gate Validation (self-check)
- Traceability 1:1: SPEC §3→FE-04/FE-10; §4.1→FE-08; §4.2→FE-09; §4.3→FE-05/FE-07; §5→FE-06/FE-14..FE-18; §6→FE-11/FE-12/FE-13; §7→FE-07/FE-08/FE-18; §9→FE-03/FE-21; §10→FE-02/FE-22/FE-23; §12→FE-19/FE-20/FE-24/VAL. ✅
- Constraint Mapping: §3 tabela. ✅
- Infra Bootstrap First: T1 (FE-01..FE-06) antes de T2/T3. ✅
- Execution Graph: Infra→Domain(model)→App(stores)→Interface(views)→Integration(services/interceptors)→Validation. ✅
- Critical Path: §7. ✅
- 4-Task Event Lifecycle: N/A justificado (§9). ✅
- Mandatory Testing: FE-19/FE-24/VAL-01 (unit) + FE-20/VAL-03 (harness); Failure Mode: 401/409/423/429/ViaCEP-down cobertos. ✅
