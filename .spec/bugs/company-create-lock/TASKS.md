# Bugfix TASKS — company-create-lock (Fase B1 Análise, sem código)

## Bug

Operador superusuário (`PLATFORM_ADMIN`, ator primário do onboarding, inclusive produção)
bloqueado de **gerenciar companhias**: `update`, `findById`, `findBySlug`, `findByDocument`
e `patchStatus` de qualquer companhia diferente da sua retornam **403**
(`CompanyAccessDeniedException`). `create` (service) não tem `checkIdor` e passa;
`filter` não tem escopo de tenant (retorna tudo para qualquer perfil — vazamento inverso).
Frontend **não** é a causa: rotas `/companies` exigem `PLATFORM_ADMIN` e liberam o perfil;
botões só desabilitam por `isLoading`/`isSubmitting`.

## Causa raiz (arquivo:linha)

- `backend/company/impl/src/main/java/br/com/fusionlf/ecm/company/impl/service/CompanyServiceImpl.java:269-275`
  `checkIdor(UUID)` lança `CompanyAccessDeniedException` em qualquer mismatch
  `current != target`, com comentário literal `"No platform admin flag yet - treat mismatch as forbidden"`.
  Callers: `update:116`, `findById:187`, `findBySlug:205`, `findByDocument:222`, `patchStatus:239`.
- Flag de plataforma **chega ao request mas não é consumido**: JWT carrega `roles[]`
  (`identity/.../infra/jwt/JwtProvider.java:92-94` `withArrayClaim("roles", ...)` + `company_id`),
  `CompanyContextFilter` (`commons/impl/.../filter/CompanyContextFilter.java:92-108`) popula
  `CompanyContext` com `roles`, e `CompanyContext.isPlatformAdmin()`
  (`commons/impl/.../context/CompanyContext.java:46-48`) existe — mas `checkIdor` só lê
  `getCurrentCompanyId()` e ignora `isPlatformAdmin()`.
- Padrão correto já existe no mesmo codebase e não foi replicado:
  `identity/.../service/CompanyUserServiceImpl.java:422-430` (`checkTenantAccess` com
  `if (CompanyContext.isPlatformAdmin()) return;`) e `:432-441` (`resolveEffectiveCompanyId`).
- `HasPermissionInterceptor` (`bootstrap/.../config/HasPermissionInterceptor.java:36-37`) só exige
  autenticação, sem granularidade por permissão/role (débito conhecido) — bloqueio real 403 vem
  do **service**, não do interceptor.
- `CompanyContext` **sem duplicata**: único em
  `backend/commons/impl/.../context/CompanyContext.java` (package `br.com.fusionlf.atlas.ecm.impl.context`);
  import em `CompanyServiceImpl.java:14` e `CompanySpecification.java:4` resolve para o consolidado.
  Nada a unificar; apenas dívida cosmética de nome de pacote (`atlas` vs `ecm`) — fora deste bugfix.
- `CompanySpecification.createFilter` (`company/impl/.../specification/CompanySpecification.java:17-80`)
  ignora tenant por completo (parâmetro `ctx` nunca usado; `findAll(filter, pageable)` em
  `CompanyServiceImpl.java:256-267` chama overload sem `ctx`) — TENANT_* hoje lista todas as companhias.
- Frontend verificado e **inocente**: `frontend/src/router/index.ts:22-63` (`requiresRole: PLATFORM_ADMIN`
  em `/companies*`), `guards.ts:35-43` (admin sem `requiresTenant` → `null` = permite),
  `useAuthStore.ts:38` (`isPlatformAdmin = roles.includes('PLATFORM_ADMIN')`, `roles` do claim `roles`
  via `authService.ts:55-56`), `CompanyListView.vue` / `CompanyFormView.vue` (`:disabled` só por
  `isLoading`/`isSubmitting`). Nenhum botão desabilitado por perfil.

## Solução proposta (arquivos a alterar, impacto)

1. `CompanyServiceImpl.checkIdor` — bypass plataforma (replicar `CompanyUserServiceImpl.checkTenantAccess`):
   ```java
   private void checkIdor(UUID targetId) {
       if (CompanyContext.isPlatformAdmin()) return;
       UUID current = CompanyContext.getCurrentCompanyId();
       if (current != null && !current.equals(targetId)) throw new CompanyAccessDeniedException(...);
   }
   ```
   Impacto: `update`/`findById`/`findBySlug`/`findByDocument`/`patchStatus` liberados para
   `PLATFORM_ADMIN` em dev/homolog/prod; TENANT_* cross-company continua 403; contexto nulo
   mantém comportamento atual (permissivo — sem regressão em fluxos sem tenant).
2. `CompanySpecification` + `CompanyServiceImpl.findAll(filter, pageable)` — escopo no `filter`:
   `PLATFORM_ADMIN` sem predicado extra (vê tudo); não-admin com `companyId` no contexto recebe
   predicado `id = current`; sem contexto mantém tudo (não quebrar seed/harness). Impacto: fecha
   vazamento de listagem para TENANT_*; sem mudança para admin.
3. Sem mudança em: `create` (já livre de `checkIdor`), erros funcionais 409 (`CompanyAlreadyExistsException`)
   / 400 (`DomainException`, imutáveis slug/document), `HasPermissionInterceptor` (débito granularidade
   segue fora deste bug), `CompanyContext` (sem duplicata — nenhuma unificação), frontend (nenhuma trava).
4. Fora de escopo explícito: renomear pacote `br.com.fusionlf.atlas.ecm.impl.*`, granularidade do
   interceptor, rate-limiter.

## Testes necessários

Unit (`company/impl/.../service/CompanyServiceImplTest.java`, estender; `CompanyContext.clear()` por teste):
- `PLATFORM_ADMIN` (`CompanyContext.set(otherCompany, user, List.of("PLATFORM_ADMIN"))`): `update`,
  `findById`, `patchStatus` de companhia alheia → 200 (sem `CompanyAccessDeniedException`).
- TENANT_* (`List.of("COMPANY_ADMIN")` + `companyB`): `update`/`findById`/`patchStatus` de `companyA` → 403.
- Regressão funcional: slug/document duplicado → 409; slug/document imutável no update → 400;
  website sem `https://` → 400; `filter` com TENANT_* retorna só própria companhia; com
  `PLATFORM_ADMIN` retorna todas.
IT (`company/web/internal/.../controller/CompanyControllerIT.java`, estender):
- Login superusuário (seed `PLATFORM_ADMIN`) → `POST /internal/companies` 201; `PUT /{id}` 200;
  `GET /{id}` 200; `PATCH /{id}/status` 200 em companhia alheia; `GET /filter` 200 com todas.
- Login TENANT_* → mesmos endpoints em companhia alheia → 403; `GET /filter` só própria.
- 409 em `POST` com document duplicado; 400 em update com slug divergente.

## Riscos

- R1: `CompanyContextFilter.resolveRoles` cai para `authorities` se claim `roles` ausente; se provedor
  de auth não mapear `PLATFORM_ADMIN` em authorities, bypass não dispara e admin segue 403.
  Mitigação: IT com JWT real do `JwtProvider` (claim `roles`) cobre; verificar `SecurityConfig` mapeia claim.
- R2: `filter` com predicado tenant pode quebrar harness/suite que conta N companhias como TENANT_*.
  Mitigação: rodar suite completa; teste de filter por perfil desde o início.
- R3: `create` sem `checkIdor` permite qualquer autenticado criar companhia (pré-existente, fora do report).
  Não endurecer neste bugfix (mudaria onboarding); registrar follow-up se desejado.
- R4: `current == null` (sem contexto) permanece permissivo — comportamento herdado, não ampliado.

## Adendo B2 — implementação (2026-09-06, decisão vinculante do usuário)

### Decisão membership: COM vínculo (ancorado em companhia interna, sem poluir tenant)

`AuthServiceImpl.login` exige `companyId` e resolve membership `company_user`
(`TenantRequiredException` se nulo; JWT carrega `company_id`). Admin global sem
membership **não conseguiria logar** sem redesenho do auth — fora do escopo deste
bugfix. Por isso o seed cria a companhia interna dedicada `atlas-platform`
(`settings: {"internal": true, "platform_owned": true}`, CPF válido `11144477735`,
nunca um tenant real) + `app_user admin@atlas.local` (ACTIVE) + `company_user`
ACTIVE + grants `PLATFORM_ADMIN` + `COMPANY_ADMIN`. Login ponta a ponta funciona
sem tocar em interceptor/contexto/login.

### Seed via migration Flyway (fonte única — DevAdminSeeder removido)

- Nova migration `backend/identity/dbupdate/.../identity/V20260906001__seed_platform_admin.sql`
  (roda por último: versão global Flyway > V20260905001/002; locations company→identity).
  Idempotente (`WHERE NOT EXISTS` / `ON CONFLICT DO NOTHING`); `role PLATFORM_ADMIN`
  reusada do seed canônico (sem duplicar).
- **Sem senha plain no SQL**: só hash BCrypt(strength 10). Segredo bootstrap `Atlas@123`
  (mesmo do dev anterior). `grep -r Atlas@123 backend/*/dbupdate` = 0.
- `DevAdminSeeder.java` + `DevAdminSeederTest.java` **removidos** (fonte única = migration;
  seeder era `@Profile("dev")` e nunca alcançaria produção).
- ⚠️ **ROTAÇÃO OBRIGATÓRIA EM PROD**: após primeiro deploy/login, trocar o hash:
  `UPDATE app_user SET password_hash = '<novo-bcrypt-10>' WHERE lower(email) = 'admin@atlas.local';`
  O segredo bootstrap é público do repo — tratá-lo como temporário.

### Código (B2.1)

- `CompanyServiceImpl.checkIdor`: `if (CompanyContext.isPlatformAdmin()) return;`
  (replica `CompanyUserServiceImpl.checkTenantAccess`). 409/400 inalterados.
- `CompanyServiceImpl.findAll(filter, pageable)`: não-admin com `companyId` no contexto
  recebe predicado `id = current`; `PLATFORM_ADMIN` sem predicado (vê tudo); sem
  contexto mantém comportamento (permissivo herdado — permissão `COMPANY_READ` segue no controller).
- Testes novos em `CompanyServiceImplTest` (10): bypass 200 em `findById`/`findBySlug`/
  `update`/`patchStatus` como `PLATFORM_ADMIN` cross-tenant; 403 TENANT_* cross-tenant
  (sem tocar repository); escopo do `filter` (predicado `id = own` só para não-admin).
