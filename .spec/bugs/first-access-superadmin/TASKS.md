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
- [ ] BE-01 `AuthServiceImpl.resolveCompanyUser`: se user possui `PLATFORM_ADMIN` em qualquer membership ACTIVE → permitir login sem `companyId`; emitir JWT global (`company_id=null`, `company_user_id=null`, `roles` reais) via `JwtProvider.generateToken(user,null,roles)`; `LoginToken(...,companyId=null,...)`. Não-admin sem `companyId` → 300 inalterado.
- [ ] BE-02 Auditar `JwtAuthenticationFilter` + `CompanyContextFilter` + `PermissionInterceptor`: aceitar `company_id` nulo quando `roles` contém `PLATFORM_ADMIN`; `HasPermission(COMPANY_READ/WRITE)` passa com JWT global.
- [ ] BE-03 Auditar `CompanyServiceImpl.create/update` (`:91,382` `ctxCompanyId`): criar empresa com ctx nulo + admin não deve falhar nem herdar tenant.
- [ ] BE-04 `findAll`: admin global lista tenants reais; excluir `atlas-platform` por default (`settings.platform_owned`), opt-in `?includeInternal`.
- [ ] BE-05 `LoginResponseDTO.companyId` nullable documentado (já é `string|null` no FE `dtos.ts:42`).

### Frontend
- [ ] FE-01 `useAuthStore.applyToken/login/hydrate`: `companyId==null && isPlatformAdmin` → `authenticated`, `defaultLanding='/companies'`; `needsCompanySelection` falso p/ admin global.
- [ ] FE-02 `LoginView`: admin global autenticado → redirect direto `/companies` (lista + empty state + criar); `/select-company` só em 300 real (TENANT_*).
- [ ] FE-03 `guards.ts`: `resolveSession` mapeia `authenticated+admin+companyId null` sem `needsCompany`; `/companies` (`requiresRole`, sem `requiresTenant`) acessível.
- [ ] FE-04 `CompanyListView`: empty state fresh-DB ("Nenhuma empresa" + CTA "Nova companhia") + i18n; remover hint UUID obrigatório p/ admin.
- [ ] FE-05 `SelectCompanyView`: manter input manual + histórico só p/ TENANT_*; admin global vê "entrar direto" / "trocar contexto" opt-in.

## Testes necessários
- [ ] BE unit: `AuthServiceImplTest` — admin sem companyId → 200 global; tenant sem companyId → 300; tenant com companyId alheio → 403; roles propagadas.
- [ ] BE IT: login admin global → `GET /filter` 200 (sem `atlas-platform` por default, com `?includeInternal` aparece); `POST /companies` 201 com JWT global; tenant sem companyId continua 300; tenant A não lista B.
- [ ] FE unit: `useAuthStore` (admin null-company → authenticated), `guards` (admin global em `/companies` → null; tenant partial → select-company).
- [ ] Harness H3: wipe + migrate (com seed) → login admin sem UUID → `/companies` vazia + criar + editar; segundo tenant aparece; logout/login tenant continua exigindo seleção.

## Riscos
- **Segurança (elevação):** lookup de `PLATFORM_ADMIN` precisa considerar só memberships ACTIVE + roles válidas; nunca inferir por email. Bypass restrito a role, nunca a ausência de companyId por si.
- **Compatibilidade JWT:** consumidores que assumem `company_id` não-nulo (filtros, auditoria `createdBy`, interceptors) podem NPE — auditar todos os `getCurrentCompanyId()` + `TokenClaims.company_id`.
- **Vazamento `atlas-platform`:** se BE-04 não filtrar, company interna aparece na lista de tenants — cosmético mas confunde billing/suporte.
- **Seed legado:** DBs anteriores a V20260906001 sem `atlas-platform` passam a funcionar via JWT global (desejado), mas memberships órfãs precisam de saneamento doc.
- **Guards:** mudar `needsCompany` pode abrir `/dashboard` tenant-required p/ admin global sem contexto — garantir redirect p/ `/companies` nesses casos.
