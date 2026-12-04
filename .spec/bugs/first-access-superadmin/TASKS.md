# TASKS — Bug first-access superadmin (beco sem saída /select-company)

## Bug
Login como superadmin (`PLATFORM_ADMIN`, `admin@atlas.local`) sem `companyId` → 300 `{message,status}` sem lista e sem token → frontend empurra para `/select-company` (input manual UUID + histórico local, CONTRACT D1) → com zero empresas cadastradas, sem saída. Seed `atlas-platform` (V20260906001) não resolve: exige UUID decorado e não cobre DBs anteriores ao seed.

## Causa raiz (arquivo:linha)
- `backend/identity/impl/.../service/AuthServiceImpl.java:132-141` — `resolveCompanyUser` lança `TenantRequiredException()` sempre que `companyId==null`, sem exceção para `PLATFORM_ADMIN`.
- `backend/identity/api/.../exception/TenantRequiredException.java:8-19` — 300 serializa só `{message:"Multiple tenants available, companyId required",status:300}`, sem `companies`, sem token.
- `frontend/src/modules/auth/store/useAuthStore.ts:73-77,50-57` — 300 vira `partial` sem token/roles; `authenticated` exige `company_id` decodificado.
- `frontend/src/modules/auth/pages/LoginView.vue:69-72` — `partial` → `push select-company` incondicional.
- `backend/company/web/.../controller/CompanyController.java:131-132` — `GET /internal/companies/filter` exige `Bearer + COMPANY_READ`; sem token (estado partial) é inalcançável. `CompanyServiceImpl.java:260-265` + `CompanyContext.java:46-48` + `JwtProvider.java:95` provam que JWT global listaria tudo — o bloqueio é só no login.
- `V20260906001__seed_platform_admin.sql:8-13` admite o workaround (membership ancorada em `atlas-platform`, `platform_owned=true`).

## Solução proposta
### Backend
- [x] BE-01 `AuthServiceImpl.resolveCompanyUser`: se user possui `PLATFORM_ADMIN` em qualquer membership ACTIVE → permitir login sem `companyId`; emitir JWT global (`company_id=null`, `company_user_id=null`, `roles` reais) via `JwtProvider.generateToken(user,null,roles)`; `LoginToken(...,companyId=null,...)`. Não-admin sem `companyId` → 300 inalterado.
- [x] BE-02 Auditar `JwtAuthenticationFilter` + `CompanyContextFilter` + `PermissionInterceptor`: aceitar `company_id` nulo quando `roles` contém `PLATFORM_ADMIN`; `HasPermission(COMPANY_READ/WRITE)` passa com JWT global.
- [x] BE-03 Auditar `CompanyServiceImpl.create/update` (`:91,382` `ctxCompanyId`): criar empresa com ctx nulo + admin não deve falhar nem herdar tenant.
- [x] BE-04 `findAll`: admin global lista tenants reais; excluir `atlas-platform` por default (`settings.platform_owned`), opt-in `?includeInternal`.
- [x] BE-05 `LoginResponseDTO.companyId` nullable documentado (já é `string|null` no FE `dtos.ts:42`).

### Frontend
- [x] FE-01 `useAuthStore.applyToken/login/hydrate`: `companyId==null && isPlatformAdmin` → `authenticated`, `defaultLanding='/companies'`; `needsCompanySelection` falso p/ admin global.
- [x] FE-02 `LoginView`: admin global autenticado → redirect direto `/companies` (lista + empty state + criar); `/select-company` só em 300 real (TENANT_*).
- [x] FE-03 `guards.ts`: `resolveSession` mapeia `authenticated+admin+companyId null` sem `needsCompany`; `/companies` (`requiresRole`, sem `requiresTenant`) acessível.
- [x] FE-04 `CompanyListView`: empty state fresh-DB ("Nenhuma empresa" + CTA "Nova companhia") + i18n; remover hint UUID obrigatório p/ admin.
- [x] FE-05 `SelectCompanyView`: manter input manual + histórico só p/ TENANT_*; admin global vê "entrar direto" / "trocar contexto" opt-in.

## Testes necessários
- [x] BE unit: `AuthServiceImplTest` — admin sem companyId → 200 global; tenant sem companyId → 300; tenant com companyId alheio → 403; roles propagadas.
- [ ] BE IT: login admin global → `GET /filter` 200 (sem `atlas-platform` por default, com `?includeInternal` aparece); `POST /companies` 201 com JWT global; tenant sem companyId continua 300; tenant A não lista B.
- [x] FE unit: `useAuthStore` (admin null-company → authenticated), `guards` (admin global em `/companies` → null; tenant partial → select-company).
- [ ] Harness H3: wipe + migrate (com seed) → login admin sem UUID → `/companies` vazia + criar + editar; segundo tenant aparece; logout/login tenant continua exigindo seleção.

## Prova do saneamento — 2026-12-04

Comandos executados nesta data (saída literal resumida abaixo; exit codes registrados):

| # | Comando (cwd) | exit | Saída-chave |
|---|---|---|---|
| 1a | `npm run test:run -- --run src/router/guards.spec.ts src/modules/auth/store/useAuthStore.spec.ts src/modules/auth/pages/LoginView.spec.ts` (`frontend/`) | 1 | `Error: Expected a single value for option "--run", received [true, true]` — o script `test:run` já contém `--run`; flag duplicada. Não é falha de teste. |
| 1b | `npm run test:run -- src/router/guards.spec.ts src/modules/auth/store/useAuthStore.spec.ts src/modules/auth/pages/LoginView.spec.ts` (`frontend/`) | 0 | `Test Files 3 passed (3)` / `Tests 40 passed (40)`; `guards.spec.ts (22)`, `useAuthStore.spec.ts (12)`, `LoginView.spec.ts (6)` — inclui `global admin authenticated lands directly on companies`. |
| 1c | `npm run test:run -- src/modules/company/pages/CompanyListView.spec.ts src/modules/auth/pages/SelectCompanyView.spec.ts` (`frontend/`) | 0 | `Test Files 2 passed (2)` / `Tests 17 passed (17)` — inclui `shows fresh empty state with create CTA` e `global admin with token sees direct entry without manual input requirement`. |
| 2 | `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -pl identity/impl -am test` (`backend/`) | 0 | `Tests run: 207, Failures: 0, Errors: 0, Skipped: 0` (identity/impl) + `38` (commons/impl) + `4` (commons/api); `BUILD SUCCESS`. `AuthServiceImplTest` 17/17, com `whenLoginWithoutCompanyId_asPlatformAdmin_thenReturnGlobalToken` (:259), `...WithTenantRoles_thenOnlyPlatformRoles` (:289), `...WithTwoMemberships_thenReturnGlobalToken` (:422). |
| 3a | `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -pl security/impl -am test` (`backend/`) | 0 | `Tests run: 127, Failures: 0, Errors: 0, Skipped: 0`; `BUILD SUCCESS`. |
| 3b | `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -pl company/impl -am test` (`backend/`) | 0 | `Tests run: 87, Failures: 0, Errors: 0, Skipped: 0`; `BUILD SUCCESS`; `CompanyServiceImplTest` 41/41. |
| 4 | `grep -n` em `AuthServiceImpl.java`, `useAuthStore.ts`, `guards.ts` | 0 | `AuthServiceImpl.java:128` chama `resolveLoginWithoutCompany`; `:283` método; `:292-295` ramo `PLATFORM_ADMIN` → `new GlobalLoginResolution(null, platformRoles)`; `:133-137` JWT + `LoginToken` com `companyId=null`. `useAuthStore.ts:40-46` `isPlatformAdmin`/`defaultLanding`/`needsCompanySelection`; `:58-62` `authenticated` com roles; `:152` `loginAs` idem. `guards.ts:31-33` landing admin; `:44` `/companies` sem `requiresTenant`; `:54-58` tenant com contexto nulo → `/companies` ou `select-company`. |
| 5 | `grep -n` em filtros/DTO/controller | 0 | `CompanyContextFilter.java:41` aceita contexto com `companyId=null` quando `roles` não vazio; `JwtAuthenticationFilter.java:44-56` propaga `claims.companyId()` nulo + roles para authorities; `PermissionInterceptor.java:70-85` lê roles do contexto/authentication; `CompanyServiceImpl.java:106-108` só seta `createdBy` se `ctxCompanyId != null`; `CompanyFilterDTO.java:35,106-113` + `CompanyController.java:140-145` `includeInternal` default `false`; `LoginResponseDTO.java:18-21` documenta `companyId` nulo para admin global. |
| 6 | `find .spec/bugs/first-access-superadmin/harness -type f` + `stat` | 0 | 4 screenshots de 2026-09-06 (`step-1-companies-empty`, `step-2-companies-created`, `step-3-companies-edited`, `step-4-tenant-select-company`) e `workflow-state.json:harness_first_access` registrando wipe+migrate, console 0. Evidência histórica; não re-executada neste saneamento. |

### Lacunas registradas (checkboxes permanecem abertos)
- **BE IT**: não existe IT nomeado para first-access e nenhum IT foi executado neste saneamento. Cobertura fresca é unitária (BE 207 + security 127 + company 87) e estrutural; não reivindica `GET /filter` real com JWT de login global, `POST /companies` 201 nem isolamento tenant A/B em banco real.
- **H3**: não re-executado (sem wipe/migrate e sem browser nesta sessão; porta 8080 sem backend, 5173 ocupado por outro projeto). Evidência disponível é histórica de 2026-09-06, insuficiente para declarar H3 fresco.
- **access-control**: os 17 checks finais de `.spec/backend/access-control/TASKS.md` permanecem abertos — sem H1/H3 frescos; fora do escopo desta delegação.
- **Comando 1a**: a forma literal pedida no aceite falha por `--run` duplicado; a forma correta (1b) passa. Nenhum teste foi alterado para esconder a falha.
- Nenhuma correção de código foi necessária: as três provas (1b/1c, 2, 4) passaram; nenhum arquivo de produto foi editado neste saneamento.

## Riscos
- **Segurança (elevação):** lookup de `PLATFORM_ADMIN` precisa considerar só memberships ACTIVE + roles válidas; nunca inferir por email. Bypass restrito a role, nunca a ausência de companyId por si.
- **Compatibilidade JWT:** consumidores que assumem `company_id` não-nulo (filtros, auditoria `createdBy`, interceptors) podem NPE — auditar todos os `getCurrentCompanyId()` + `TokenClaims.company_id`.
- **Vazamento `atlas-platform`:** se BE-04 não filtrar, company interna aparece na lista de tenants — cosmético mas confunde billing/suporte.
- **Seed legado:** DBs anteriores a V20260906001 sem `atlas-platform` passam a funcionar via JWT global (desejado), mas memberships órfãs precisam de saneamento doc.
- **Guards:** mudar `needsCompany` pode abrir `/dashboard` tenant-required p/ admin global sem contexto — garantir redirect p/ `/companies` nesses casos.
