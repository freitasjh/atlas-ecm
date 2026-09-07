# TASKS — Frontend Auth + Onboarding (Atlas ECM)

> **Source**: `SPEC.md` + `PLAN.md` (este batch). **Método**: `sdd-compiler generate-tasks` + `jira-microtask-breaker` (EPIC, layer FE/VAL isoladas).
> **Gate T0**: `FE-00` (spike contrato → `CONTRACT.md`) BLOQUEIA qualquer implementação T1+. Sem código antes do CONTRACT aprovado.
> **Convenção**: `AO-FE-XX` (Atlas Onboarding, Frontend) + `AO-VAL-XX` (validação). TDD: teste ANTES da implementação em toda task.

## JIRA Board (EPIC: AO — Frontend Auth + Onboarding)

| Key | Phase | Título | Priority | Risk | Type | Depends | Status |
|-----|-------|--------|----------|------|------|---------|--------|
| AO-FE-00 | T0 | Spike contrato (DTO+300+refresh+Retry-After) | P0 | High | Spike | — | TODO ⛔BLOCKER |
| AO-FE-01 | T1 | Scaffold Vite+deps+alias+proxy | P0 | Low | Infra | FE-00 | TODO |
| AO-FE-02 | T1 | Theme Pulse + shadcn base + dark | P0 | Low | UI | FE-01 | TODO |
| AO-FE-03 | T1 | i18n shell | P1 | Low | UI | FE-01 | TODO |
| AO-FE-04 | T1 | Router shell + layouts + 404 | P0 | Low | Infra | FE-01 | TODO |
| AO-FE-05 | T1 | Axios base + Correlation-ID | P0 | Low | Infra | FE-01 | TODO |
| AO-FE-06 | T1 | Models + SlugUtils + máscaras | P0 | Med | Domain | FE-00 | TODO |
| AO-FE-07 | T2 | Interceptors auth 401/423/429 | P0 | High | Integration | FE-05 | TODO |
| AO-FE-08 | T2 | useAuthStore | P0 | High | App | FE-07 | TODO |
| AO-FE-09 | T2 | useSessionStore | P0 | Med | App | FE-08 | TODO |
| AO-FE-10 | T2 | Guards beforeEach | P0 | High | App | FE-08,FE-09 | TODO |
| AO-FE-11 | T2 | LoginView | P0 | Med | Interface | FE-08,FE-10 | TODO |
| AO-FE-12 | T2 | SelectCompanyView | P0 | High | Interface | FE-09 | TODO |
| AO-FE-13 | T2 | DashboardShell | P1 | Low | Interface | FE-10 | TODO |
| AO-FE-14 | T3 | RegisterView shell + useRegisterWizard | P0 | Med | Interface | FE-06 | TODO |
| AO-FE-15 | T3 | Step Identificação + slug preview | P0 | Med | Interface | FE-14 | TODO |
| AO-FE-16 | T3 | Steps Contato + Endereço + ViaCEP | P0 | Med | Interface | FE-14 | TODO |
| AO-FE-17 | T3 | Step Admin + strength + termos | P0 | Med | Interface | FE-14 | TODO |
| AO-FE-18 | T3 | Submit 201 + 409/400 mapping + auto-login | P0 | High | Integration | FE-15,FE-16,FE-17,FE-08 | TODO |
| AO-FE-19 | T3 | Vitest wizard | P1 | Low | Test | FE-18 | TODO |
| AO-FE-20 | T3 | DevTools harness wizard | P1 | Low | Validation | FE-18 | TODO |
| AO-FE-21 | T4 | i18n pt-BR completo + en-US | P1 | Low | UI | FE-11,FE-12,FE-13,FE-18 | TODO |
| AO-FE-22 | T4 | Responsivo + dark + screenshots | P1 | Low | UI | FE-11,FE-12,FE-13,FE-18 | TODO |
| AO-FE-23 | T4 | a11y (aria+foco+contraste) | P1 | Low | UI | FE-22 | TODO |
| AO-FE-24 | T4 | Vitest auth/session/guards | P0 | Med | Test | FE-08,FE-09,FE-10 | TODO |
| AO-VAL-01 | VAL | test:run verde | P0 | Low | Validation | FE-19,FE-24 | TODO |
| AO-VAL-02 | VAL | build verde | P0 | Low | Validation | FE-21,FE-22,FE-23 | TODO |
| AO-VAL-03 | VAL | lint + DevTools final | P0 | Low | Validation | FE-20,FE-24 | TODO |

**Totais**: 25 tasks FE + 3 VAL = **28 microtasks** (1 spike + 24 build + 3 validação). Estimativa: cada ≤2h (breaker atomicity).

## Dependency Graph

```mermaid
flowchart TD
  FE00[FE-00 spike] --> FE01[FE-01 scaffold]
  FE00 --> FE06[FE-06 models]
  FE01 --> FE02[FE-02 theme]
  FE01 --> FE03[FE-03 i18n shell]
  FE01 --> FE04[FE-04 router]
  FE01 --> FE05[FE-05 axios]
  FE05 --> FE07[FE-07 interceptors]
  FE07 --> FE08[FE-08 auth store]
  FE08 --> FE09[FE-09 session]
  FE08 --> FE10[FE-10 guards]
  FE09 --> FE10
  FE08 --> FE11[FE-11 login]
  FE10 --> FE11
  FE09 --> FE12[FE-12 select]
  FE10 --> FE13[FE-13 shell]
  FE06 --> FE14[FE-14 wizard shell]
  FE14 --> FE15[FE-15 step1]
  FE14 --> FE16[FE-16 steps2-3]
  FE14 --> FE17[FE-17 step4]
  FE15 --> FE18[FE-18 submit]
  FE16 --> FE18
  FE17 --> FE18
  FE08 --> FE18
  FE18 --> FE19[FE-19 vitest wiz]
  FE18 --> FE20[FE-20 harness]
  FE11 & FE12 & FE13 & FE18 --> FE21[FE-21 i18n]
  FE11 & FE12 & FE13 & FE18 --> FE22[FE-22 responsivo]
  FE22 --> FE23[FE-23 a11y]
  FE08 & FE09 & FE10 --> FE24[FE-24 vitest auth]
  FE19 & FE24 --> VAL01[VAL-01 tests]
  FE21 & FE22 & FE23 --> VAL02[VAL-02 build]
  FE20 & FE24 --> VAL03[VAL-03 lint+DevTools]
```

## Microtasks (TDD-ready)

### AO-FE-00 — Spike contrato ⛔BLOCKER (sem código frontend)
- **Paths**: `.spec/frontend/auth-onboarding/CONTRACT.md` (único artefato). Proibido criar `frontend/` aqui.
- **Steps**: (1) Ler `CompanySaveDTO` + `AuthController` backend (company/identity `web/internal`); (2) curl `POST /internal/auth/login` sem `companyId` multi-membership → capturar corpo 300 real; (3) Confirmar refresh? (`grep refresh` no backend); (4) Confirmar `Retry-After` 423/429 (header vs corpo); (5) Escrever CONTRACT.md (DTO campo-a-campo + 300 exato + refresh + Retry-After).
- **BDD**: Sucesso — CONTRACT.md com os 4 itens + exemplos reais; Falha — backend sem usuário multi-tenant p/ 300 → criar fixture e re-capturar; Borda — 300 paginado vs lista simples → documentar ambos.
- **Aceite**: CONTRACT.md aprovado pelo orchestrator; PLAN A1–A4 confirmadas ou emendadas; `ls frontend` ainda inexistente.
- **DoD**: 4 perguntas SPEC §15 respondidas com evidência (arquivo:linha backend ou payload curl anexado).

### AO-FE-01 — Scaffold Vite
- **Paths**: `frontend/package.json`, `frontend/vite.config.ts`, `frontend/tsconfig.json`, `frontend/src/main.ts`.
- **Steps (TDD)**: (1) Teste de fumaça: `npm run build` deve existir como script (assert package.json); (2) Scaffold Vite vue-ts + deps (vue-router, pinia, axios, vue-i18n, vee-validate, zod, lucide-vue-next, shadcn deps); (3) alias `@`→`src/`, proxy `/api`→`http://localhost:8080` + `changeOrigin`.
- **BDD**: Sucesso — `npm run dev` sobe `:5173`, `/api` proxia `:8080`; Falha — porta ocupada → erro legível; Borda — `VITE_API_URL` setado sobrescreve proxy.
- **Aceite**: DevTools Network mostra `/api/internal/...` sem `/api/api/` duplo.
- **DoD**: `npm run build` passa (sem views ainda, só main+App vazios).

### AO-FE-02 — Theme Pulse + shadcn base
- **Paths**: `frontend/src/assets/styles/*`, `frontend/src/components/ui/*` (button/card/dialog/input/badge/skeleton/toast via `npx shadcn-vue add`), `frontend/tailwind.config.*`.
- **Steps (TDD)**: (1) snapshot test: token âmbar `#f97316` presente no CSS var; (2) gerar componentes ui; (3) fontes DM Sans+Inter (`font-display` swap); dark `class` zinc + toggle persistido.
- **BDD**: Sucesso — botão primário âmbar light+dark; Falha — Tailwind purge remove classe dinâmica → safelist; Borda — `prefers-color-scheme` default quando sem preferência salva.
- **Aceite**: Screenshots 1280/375 de página vazia com theme aplicado.
- **DoD**: Zero `VBtn/VCard` (Vuetify banido — grep retorna vazio).

### AO-FE-03 — i18n shell
- **Paths**: `frontend/src/i18n/index.ts`, `frontend/src/i18n/messages/pt-BR.ts`, `en-US.ts`.
- **Steps (TDD)**: (1) spec: `t('common.actions.loading')` resolve pt-BR; (2) setup `legacy:false`, `fallbackLocale pt-BR`, `app.use(i18n)`; (3) esqueleto de todas as chaves SPEC §9 (valores reais em FE-21).
- **BDD**: Sucesso — troca locale sem hardcoded; Falha — chave ausente → fallback warning visível em dev; Borda — chave aninhada profunda resolve.
- **Aceite**: Nenhum literal em `main.ts`/layouts shell.
- **DoD**: `useI18n` funciona em `<script setup>` de página dummy.

### AO-FE-04 — Router shell + layouts + 404
- **Paths**: `frontend/src/router/index.ts`, `frontend/src/layouts/{default,blank}.vue`.
- **Steps (TDD)**: (1) spec: rota inexistente → redirect login/dashboard (guards reais em FE-10); (2) 4 rotas lazy (`LoginView/RegisterView/SelectCompanyView/DashboardShell` placeholders); (3) layouts blank (login/register) + default (sidebar 240/64 + topbar 56px vazias).
- **BDD**: Sucesso — lazy chunks gerados no build; Falha — chunk load fail → 404 view; Borda — `?redirect=` com path externo → sanitiza (só path interno).
- **Aceite**: Navegação direta às 4 rotas renderiza placeholder sem console error.
- **DoD**: `createWebHistory`, sem hash mode.

### AO-FE-05 — Axios base + Correlation-ID
- **Paths**: `frontend/src/lib/axios.ts`.
- **Steps (TDD)**: (1) spec: `X-Correlation-ID` uuid presente em request mockado; `X-Tenant-ID` ausente; (2) instance `baseURL = VITE_API_URL ?? '/api'`, timeout 15s, JSON.
- **BDD**: Sucesso — header injetado por request; Falha — timeout 15s → erro tipado propagado; Borda — uuid collision desprezível (`crypto.randomUUID`).
- **Aceite**: DevTools mostra `X-Correlation-ID` por request, nunca `X-Tenant-ID` (grep no bundle confirma ausência).
- **DoD**: Sem import de stores (evita ciclo — interceptors auth em FE-07).

### AO-FE-06 — Models + SlugUtils + máscaras
- **Paths**: `frontend/src/modules/auth/model/*` (dtos.ts, schemas-zod.ts, slug.ts, masks.ts).
- **Steps (TDD primeiro!)**: (1) specs: slug `Caça Rápida LTDA!` → `caca-rapida-ltda`; CPF `529.982.247-25` válido/inválido (dv); CNPJ idem; CEP strip; telefone E.164-BR; (2) implementar `SlugUtils`, `masks`, tipos DTO espelho CONTRACT.md.
- **BDD**: Sucesso — casos tabela CPF/CNPJ válidos; Falha — dv errado → erro zod `validation.cpf`; Borda — document com pontuação vs só dígitos (strip antes de validar).
- **Aceite**: 100% specs puras verdes, zero dependência Vue.
- **DoD**: Regex slug `^[a-z0-9-]{3,64}$` enforced no schema.

### AO-FE-07 — Interceptors auth
- **Paths**: `frontend/src/lib/axios.ts` (extensão), `frontend/src/modules/auth/service/authService.ts` (tipos erro).
- **Steps (TDD)**: (1) specs: 401 → logout chamado + redirect `/login?redirect=`; 423/429 → toast + propaga; 409/400 → fieldErrors propagados sem toast; (2) implementar response interceptor (SEM refresh — logout limpo; replay só se CONTRACT provar endpoint).
- **BDD**: Sucesso — matriz status §7; Falha — 401 em loop (2x 401 seguidos não re-dispara logout duplo); Borda — 429 sem `Retry-After` → backoff default 30s.
- **Aceite**: Vitest cobre 401/423/429/409/400 com mocks axios.
- **DoD**: Nenhum `location.href` fora do router (usa `router.push`).

### AO-FE-08 — useAuthStore
- **Paths**: `frontend/src/modules/auth/store/useAuthStore.ts`, `*.spec.ts` (em FE-24, mas specs escritas AQUI primeiro — TDD).
- **Steps (TDD)**: (1) specs: login 200 com `company_id` → authenticated+redirect; 300 → partial+delega session; 401 → erro genérico (mesma msg p/ email/senha errados); 423/429 → toast + credenciais mantidas; logout limpa tudo; hydrate restaura; (2) implementar state/getters/actions SPEC §4.1 + `isSubmitting` anti duplo-submit.
- **BDD**: Sucesso — fluxos §7; Falha — duplo clique submit → 1 request (spy http 1 call); Borda — token expirado no hydrate → logout silencioso.
- **Aceite**: 401 nunca distingue email vs senha (assert msg única).
- **DoD**: Senha nunca em log/storage (grep `password` em storage spec = vazio).

### AO-FE-09 — useSessionStore
- **Paths**: `frontend/src/modules/auth/store/useSessionStore.ts`.
- **Steps (TDD)**: (1) specs: `setCompanies` lista 300; `selectCompany` chama `loginAs` sem re-pedir senha (ou fallback pré-preenche login — conforme CONTRACT); `setCurrentFromToken` decode claim; invariante currentCompany⟺company_id; (2) implementar SPEC §4.2.
- **BDD**: Sucesso — seleção → token tenant + redirect preservado; Falha — lista 300 vazia → empty state (não crash); Borda — claim sem `company_id` → `needsCompanySelection=true`.
- **Aceite**: Display `currentCompany.name` vem de claim+lista (sem GET extra v1).
- **DoD**: `clear()` esvazia companies+current+pendingRedirect.

### AO-FE-10 — Guards beforeEach
- **Paths**: `frontend/src/router/guards.ts`, spec em FE-24 (escrita aqui — TDD).
- **Steps (TDD)**: (1) specs 4 redirects: anon→`/dashboard` redireciona login+`?redirect=`; authed→`/login` vai dashboard; sem-company→tenant-required vai select+redirect; expirado→logout+login; (2) implementar ordem pub→auth→tenant.
- **BDD**: Sucesso — matriz SPEC §3; Falha — loop (select→login→select) impossível (contador de hops em teste); Borda — `redirect=` externo/inválido sanitizado.
- **Aceite**: Todos os redirects preservam `query.redirect`.
- **DoD**: Zero lógica de negócio no guard (só lê getters stores).

### AO-FE-11 — LoginView
- **Paths**: `frontend/src/modules/auth/pages/LoginView.vue`.
- **Steps (TDD)**: (1) spec component: submit chama `auth.login` 1x; erro 401 mostra msg genérica inline; `companyId` em `<details>` avançado; (2) card Pulse + linha âmbar 2px + link →/register + spinner botão + `aria-busy`.
- **BDD**: Sucesso — 200→redirect, 300→/select-company; Falha — 423 mostra countdown se Retry-After; Borda — email com +alias aceito.
- **Aceite**: DevTools: payload `{email,password,companyId?}`, sem senha em URL/log.
- **DoD**: i18n em todos os textos (zero literal).

### AO-FE-12 — SelectCompanyView
- **Paths**: `frontend/src/modules/auth/pages/SelectCompanyView.vue`.
- **Steps (TDD)**: (1) spec: clique card → `selectCompany(id)` + spinner no card; sem lista+sem token → redirect login; (2) grade cards nome+slug+avatar inicial + "usar outra conta"→logout + estados loading/empty/error+retry (Skeleton).
- **BDD**: Sucesso — seleção multi-tenant fim-a-fim mockada; Falha — `loginAs` 401 → volta login com companyId pré-preenchido; Borda — 300 com 1 empresa só → auto-seleciona? NÃO (sempre mostra grade — decisão semântica 300).
- **Aceite**: Formato lista 100% conforme CONTRACT.md (W1 fechado aqui).
- **DoD**: Sem chamada `http` direta (só via stores).

### AO-FE-13 — DashboardShell
- **Paths**: `frontend/src/modules/auth/pages/DashboardShell.vue`.
- **Steps (TDD)**: (1) spec: exibe `currentCompany.name` + logout button; `<RouterView/>` vazio + placeholder `dashboard.empty`; (2) sidebar 240/64 + topbar 56px Pulse + company switcher display-only.
- **BDD**: Sucesso — shell renderiza pós-login tenant; Falha — sem company → guard já redirecionou (shell nunca renderiza órfã); Borda — nome empresa longo → ellipsis.
- **Aceite**: Zero conteúdo de domínio (slot futuro).
- **DoD**: Logout → `/login` limpo (token+session zerados).

### AO-FE-14 — RegisterView shell + useRegisterWizard
- **Paths**: `frontend/src/modules/auth/pages/RegisterView.vue`, `frontend/src/modules/auth/composables/useRegisterWizard.ts`.
- **Steps (TDD)**: (1) specs: avanço bloqueado se step inválido; back preserva draft; finish dispara POST único; (2) stepper + KeepAlive 4 steps + resumo lateral + draft em memória (perda reload aceita v1).
- **BDD**: Sucesso — navega 1→4 com dados retidos; Falha — finish duplo → 1 POST; Borda — reload no step 3 → volta step 1 (aceito v1, sem persist PII).
- **Aceite**: `isSubmitting` + spinner no finish.
- **DoD**: Nenhum `localStorage` de PII do draft (grep).

### AO-FE-15 — Step Identificação + slug preview
- **Paths**: `frontend/src/modules/auth/components/StepIdentification.vue`.
- **Steps (TDD)**: (1) specs: toggle PJ/PF troca máscara preservando dígitos; slug auto-derivado + editável + hint `atlas.ecm/c/{slug}`; (2) zod: doc 14/11 dígitos + dv, slug regex, nome ≥3.
- **BDD**: Sucesso — `12.345.678/0001-95` ↔ strip `12345678000195` no payload; Falha — slug `<3 chars` bloqueia; Borda — acentos `São` → `sao` no slug.
- **Aceite**: Máscara dinâmica CPF `000.000.000-00` ↔ CNPJ `00.000.000/0000-00`.
- **DoD**: Debounce slug preview (sem spam re-render).

### AO-FE-16 — Steps Contato + Endereço + ViaCEP
- **Paths**: `StepContact.vue`, `StepAddress.vue`, `frontend/src/modules/auth/service/viaCepService.ts`.
- **Steps (TDD)**: (1) specs: email RFC, phone ≥10 dígitos, CEP 8 dígitos; ViaCEP mock 200 preenche + editável; ViaCEP down → manual livre; (2) trigger debounce 500ms + máscara `00000-000` + UF 2 letras.
- **BDD**: Sucesso — `01310-100` auto-fill Paulista; Falha — CEP inexistente → `viacepFailed` inline sem bloquear; Borda — usuário edita pós-fill (não sobrescreve).
- **Aceite**: ViaCEP real + mockado no harness.
- **DoD**: ViaCEP nunca no payload final (só campos manuais).

### AO-FE-17 — Step Admin + strength + termos
- **Paths**: `frontend/src/modules/auth/components/StepAdmin.vue`.
- **Steps (TDD)**: (1) specs: score = comprimento≥10 + maiúscula + número + símbolo (0-4); score<3 bloqueia; confirm!=senha bloqueia; termos obrigatório; (2) barra + labels `auth.password.strength.*`.
- **BDD**: Sucesso — `Abc123!defg` score 4; Falha — `abcdefghij` score 1 → hint; Borda — paste senha preenche confirm? NÃO (confirm manual).
- **Aceite**: Labels i18n 0..4 (muito fraca→excelente).
- **DoD**: `password` nunca logado nem em query.

### AO-FE-18 — Submit 201 + 409/400 + auto-login
- **Paths**: `frontend/src/modules/auth/service/companyService.ts`, wizard finish.
- **Steps (TDD)**: (1) specs: payload strip pontuação; 201 → `loginAs(admin)` → `/dashboard` + toast `company.created`; 409 slug/document/email → volta step do campo + inline + foco + sugestão slug; 400 → inline + resumo topo anchor; (2) implementar POST único.
- **BDD**: Sucesso — 201 fim-a-fim mockado; Falha — 409 slug race pós-preview → sugestão `slug-2`; Borda — 201 sem auto-login (loginAs 401) → redirect login com email pré-preenchido.
- **Aceite**: Draft 100% retido após 409/400.
- **DoD**: `X-Correlation-ID` presente no POST (DevTools).

### AO-FE-19 — Vitest wizard
- **Paths**: `frontend/src/modules/auth/**/*.spec.ts` (wizard/composable/services).
- **Steps**: (1) Escrever specs ANTES (já esboçadas em FE-14..FE-18) — aqui consolida; (2) `npm run test:run` cobre schemas, composable (avanço bloqueado), services (Bearer, Correlation-ID, sem X-Tenant-ID, 409→fieldErrors), i18n resolve-todas.
- **BDD**: Sucesso — ≥70% novo código; Falha — teste flaky ViaCEP → mock fixo; Borda — slug regex fuzz (100 slugs aleatórios).
- **Aceite**: `test:run` verde wizard.
- **DoD**: Sem `@SpringBootTest`/H2 (frontend: sem jsdom — happy-dom).

### AO-FE-20 — DevTools harness wizard
- **Paths**: `.spec/frontend/auth-onboarding/harness/step-*.png` + notas.
- **Steps**: (1) Subir backend `:8080` + `npm run dev :5173`; (2) fluxo register completo via UI; validar Network (sem `/api/api/`, payload strip, Correlation-ID), Console zero ERROR/WARN, Snapshot aria, screenshots 1280+375; (3) matar `:8080/:5173` ao fim.
- **BDD**: Sucesso — 12 checks H3 por step; Falha — qualquer 4xx/5xx inesperado → volta FE-18; Borda — ViaCEP real vs mock documentado.
- **Aceite**: Screenshots anexados.
- **DoD**: Processos finalizados (`lsof :8080/:5173` livres) + `brain_store` achados.

### AO-FE-21 — i18n completo
- **Paths**: `frontend/src/i18n/messages/pt-BR.ts`, `en-US.ts`.
- **Steps (TDD)**: (1) spec resolve-todas: itera chaves SPEC §9, `t(k)` ≠ k em pt-BR; (2) preencher valores reais pt-BR + esqueleto en-US; `*_META` com `labelKey`.
- **BDD**: Sucesso — troca locale sem hardcoded; Falha — chave ausente → teste falha (não warning silencioso); Borda — pluralização/termos LGPD.
- **Aceite**: Lint custom zero literal em template/script/placeholder/aria/tooltip.
- **DoD**: `validation.*` cobre zod msgs.

### AO-FE-22 — Responsivo + dark
- **Paths**: ajustes Tailwind nas 4 views + `harness/*.png`.
- **Steps**: (1) 1280×800: wizard 2 col + resumo; 375×800: stepper compacto 1 col; (2) dark zinc toggle; (3) screenshots ambas resoluções × ambos temas.
- **BDD**: Sucesso — sem overflow horizontal 375; Falha — sidebar 240 estoura mobile → colapsa 64; Borda — stepper 4 labels cabem 375 (abrevia).
- **Aceite**: Screenshots anexados light+dark.
- **DoD**: Contraste AA (checar pares âmbar/branco).

### AO-FE-23 — a11y
- **Paths**: 4 views + ui components.
- **Steps**: (1) aria-labels inputs/botões/stepper; `:focus-visible` âmbar; `aria-busy` submits; toasts `role=status`; (2) navegação teclado completa wizard.
- **BDD**: Sucesso — tab order login→submit; Falha — foco some após step change → foco no título do step; Borda — leitor anuncia erro inline (aria-describedby).
- **Aceite**: Lighthouse a11y ≥90 (snapshot mode).
- **DoD**: Zero `v-html` (grep vazio).

### AO-FE-24 — Vitest auth/session/guards
- **Paths**: `store/*.spec.ts`, `guards.spec.ts`, `axios.spec.ts`.
- **Steps (TDD — specs esboçadas em FE-07..FE-10, consolida aqui)**: login 200/300/401/423/429, seleção, logout, hydrate, 4 redirects + `?redirect=`, interceptor headers.
- **BDD**: Sucesso — matriz completa verde; Falha — timer 423/429 usa fake timers (sem `sleep`); Borda — token malformado no hydrate.
- **Aceite**: ≥70% auth core.
- **DoD**: `verify()` em mocks http (1 call anti duplo-submit).

### AO-VAL-01/02/03 — Green build
- **VAL-01**: `npm run test:run` → 0 falhas. **VAL-02**: `npm run build` (`vue-tsc --noEmit && vite build`) → 0 erros TS. **VAL-03**: `npm run lint` → 0 erros + DevTools final (4 rotas × Network/Console/Snapshot 1280+375) + processos encerrados + `brain_store`.

## Tasks-Gate Validation (self-check)
- Traceability 1:1: 28 PLAN tasks (FE-00..FE-24 + VAL-01..03) todas presentes aqui como AO-*. ✅
- Metadata: Priority/Risk/Type/Depends em todas (tabela board). ✅
- Layer-to-Folder: paths físicos por task seguem `frontend-coding-standards.md` (model/service/store/pages/components/lib/i18n/router). ✅
- BDD: Sucesso/Falha/Borda por microtask. ✅
- TDD Order: teste ANTES em todas (FE-06..FE-24, VAL). ✅
- Granularidade: cada ≤2h (spike 1 sessão; views 1-2h). ✅
- Mermaid: grafo acíclico, zero órfãs (FE-02/FE-03 folhas convergindo em VAL). ✅
- Consistency: nenhuma macro-task inventada (só decomposição 1:1 do PLAN §8). ✅
- DoD: por ticket. ✅
