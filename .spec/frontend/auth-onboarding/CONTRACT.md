# CONTRACT — Frontend Auth + Onboarding (AO-FE-00 spike)

> **Source**: leitura direta do backend (nenhum curl; sem `frontend/` criado).
> **Status**: VALIDADO contra código. Substitui SPEC §8 / PLAN A1–A4 onde divergir.
> **Gate**: BLOQUEIA T1+. T1 só inicia após orchestrator aprovar este arquivo.

---

## 1. Respostas SPEC §15 Q1–Q4 (com evidência arquivo:linha)

### Q1 — Payload exato do 300 multi-tenant (lista companhias?)

**Resposta: NÃO há lista. 300 = `{message, status}` sem `companies`, sem token parcial.**

- `AuthServiceImpl.resolveCompanyUser` (`backend/identity/impl/.../service/AuthServiceImpl.java:132-141`):
  `companyId != null` → lookup membership, senão `throw new TenantRequiredException()`.
  Qualquer login **sem** `companyId` → 300, independente de 1 ou N memberships.
- `TenantRequiredException` (`backend/identity/api/.../exception/TenantRequiredException.java:8-19`):
  `BaseException("Multiple tenants available, companyId required", HttpStatus.MULTIPLE_CHOICES)`.
  Sem campo `companies`, sem token.
- Corpo serializado pelo handler padrão (evidência de forma: `AuthControllerIT.java:54-72`,
  `CompanyControllerIT.java:68-109` — ambos `Map.of("message", ex.getMessage(), "status", status.value())`):
  ```json
  { "message": "Multiple tenants available, companyId required", "status": 300 }
  ```
- **Consequência T1 (decisão D1)**: SPEC §8.2 `{companies:[...]}` NÃO EXISTE.
  `useSessionStore.companies` **não pode** ser preenchido pelo 300.
  Opções (ordenadas): (a) `GET /internal/companies/filter` autenticado pós-login parcial —
  impossível sem token, logo descartado; (b) frontend guarda par `email→companyIds`
  conhecidos localmente (login anterior bem-sucedido) — best-effort v1;
  (c) UX `/select-company` vira **input manual de companyId/UUID** + botão "entrar"
  (re-chama login com `companyId`), com lista apenas como histórico local;
  (d) follow-up backend: endpoint `GET /internal/auth/memberships` ou incluir
  `companies` no 300 (fora deste batch, backend imutável).
  **Adotado v1: (c) + (b).** `selectCompany(id)` = `loginAs({email,password,companyId})`
  com credenciais da etapa login (memória session, nunca storage).

### Q2 — CompanySaveDTO campo-a-campo (30+ nomes/tipos/required)

**Fonte**: `backend/company/web/.../dto/CompanySaveDTO.java` + `AddressDTO.java` +
`CompanyWebMapper.java` + `CompanyServiceImpl.java`. Tabela §2 abaixo é a verdade.

**Divergências críticas vs SPEC §8.1** (decisão D2):
- (a) **NÃO existe bloco `admin`** (`{name,email,password}`) no DTO real.
  Registro de companhia NÃO cria usuário root. Fluxo `201 → auto-login` da SPEC §5
  é **inviável v1** sem endpoint de invite/registro de usuário
  (existe `UserSaveDTO`/`InviteDTO` em identity, mas fora do fluxo company).
  **Adotado v1**: pós-201 → redirect `/login` com `mainEmail` pré-preenchido
  + toast `company.created` (sem auto-login; remove `loginAs(admin)` de FE-18).
- (b) **NÃO existem** `personType`, `fullName`, `contactName`, `email/phone` genéricos,
  `cep/street/district` planos. Nomes reais: `type` (enum), `mainEmail`, `phone`,
  `cellPhone`, `address{street,number,complement,neighborhood,city,state,zipCode,country}`.
- (c) Wizard steps remapeados em §2 (4 steps mantidos, campos reais).
- (d) `document` aceita qualquer string no DTO (`@NotBlank` apenas,
  `CompanySaveDTO.java:33-34`); validação CPF/CNPJ real está nos VOs
  (`Document.of` via `CompanyWebMapper.java:36-38` → `DomainException` → 400).
  Frontend mantém validação dv client (UX), server é fonte da verdade.
- (e) `slug` **opcional** no DTO (sem `@NotBlank`, `CompanySaveDTO.java:36-37`);
  backend gera via `SlugUtils.slugify(tradeName)` + `resolveUniqueSlug`
  (`CompanyServiceImpl.java:67-84`, `CompanyWebMapper.java:40-52`).
  Frontend mantém preview editável (hint), vazio = server gera.
- (f) `type`: `LEGAL_ENTITY | INDIVIDUAL` (== PJ/PF do wizard; `CompanyType.java`).
  `status` default server `PENDING_APPROVAL` quando nulo
  (`CompanyServiceImpl.java:86-88`) — frontend **não envia** `status` no register.
- (g) `website` **deve** começar com `https://` (`@Pattern`, `CompanySaveDTO.java:53`);
  vazio/omitido OK. `phone`/`cellPhone` sem `@Pattern` no DTO, mas `Phone.of`
  no mapper (`CompanyWebMapper.java:63-77`, erro `phone: ...` → 400).

### Q3 — Refresh token existe?

**Resposta: NÃO.**

- Grep `refresh` em `backend/identity` retorna 1 hit: comentário no
  `AuthController.java:53` — `"Logout (jti blacklist handled client-side until refresh)"`.
  Nenhum `POST /internal/auth/refresh`, nenhum `refreshToken` em `LoginResponseDTO`
  (`LoginResponseDTO.java:13-18`: só `accessToken, tokenType, expiresIn, userId, companyId, roles`),
  nenhum `refreshToken` em `LoginToken` record (`LoginToken.java:6-11`).
- JWT expira em 15 min (`JwtProvider.java:37`: `EXPIRATION_MINUTES = 15L`;
  login retorna `expiresIn = 900L`, `AuthServiceImpl.java:124`).
  Logout é client-side + blacklist `jti` em memória (`JwtProvider.java:122-134`);
  `POST /internal/auth/logout` retorna 204 sem corpo (`AuthController.java:52-59`).
- **Decisão D3 (confirma PLAN A3)**: 401 = `logout()` limpo + redirect
  `/login?redirect=`. Sem retry/replay. Interceptor FE-07 NÃO implementa refresh.

### Q4 — `Retry-After` em 423/429 (header ou corpo?)

**Resposta: NEM header NEM corpo hoje. `retryAfterSeconds` vive só na exceção Java,
não é serializado.**

- `TooManyRequestsException` (`.../exception/TooManyRequestsException.java:13-27`)
  e `AccountLockedException` (`.../exception/AccountLockedException.java:13-27`)
  carregam `retryAfterSeconds` (login: 60s rate, 900s lock —
  `AuthServiceImpl.java:46,88,91`), mas **não há `RestControllerAdvice` em código
  de produção** (grep `RestControllerAdvice` em `backend/*/impl|web/main` = vazio;
  handlers existem só como stubs nos `*IT.java` retornando `Map.of("message","status")`).
  Logo: corpo real = container Spring default ou handler futuro; campo
  `retryAfterSeconds` nunca mapeado para header `Retry-After` nem corpo JSON.
- Valores conhecidos para UX: 423 lock = 900s, 429 rate = 60s
  (`AuthServiceImpl.java:46,88,91`; invite/block usam 60s —
  `CompanyUserServiceImpl.java:160,250`, `UserServiceImpl.java:203`).
- **Decisão D4 (emenda PLAN A4)**: interceptor lê `Retry-After` header **se presente**,
  senão usa defaults hardcoded: 423 → 900s countdown, 429 → 60s backoff
  (constantes `AUTH_LOCK_RETRY_SECONDS=900`, `AUTH_RATE_RETRY_SECONDS=60` em FE-07).
  Quando backend passar a serializar, adapter sem mudar UX.

---

## 2. DTOs reais (obrigatório vs opcional)

### 2.1 `CompanySaveDTO` (`company/web/.../dto/CompanySaveDTO.java`)

| Campo | Tipo | Bean Validation (linha) | Obrigatório envio? |
|---|---|---|---|
| `id` | UUID | — (:23) | NÃO (create ignora; update usa path id) |
| `legalName` | String | `@NotBlank` + `@Size(2..255)` (:25-26) | **SIM** |
| `tradeName` | String | `@NotBlank` + `@Size(2..255)` (:29-30) | **SIM** |
| `document` | String | `@NotBlank` (:33) | **SIM** (dígitos CPF/CNPJ validados no VO → 400 se inválido) |
| `slug` | String | `@Pattern(^[a-z0-9-]{3,64}$)` (:36) | NÃO (server gera+uniciza se vazio; SPEC preview mantido como hint) |
| `status` | `CompanyStatus` | — (:39) | NÃO (server default `PENDING_APPROVAL`; não enviar no register) |
| `type` | `CompanyType` | — (:41) | NÃO, mas wizard envia (`LEGAL_ENTITY`/`INDIVIDUAL`) |
| `mainEmail` | String | `@Email` (:43) | NÃO (mas wizard Step 2 exige — é o login futuro) |
| `phone` / `cellPhone` | String | — (:46,48) | NÃO (`Phone.of` valida formato se enviado → 400 `phone: ...`) |
| `address` | `AddressDTO` | `@Valid` (:50-51) | NÃO (se enviado, parciais vazios são ignorados pelo mapper; `street+city+state+zipCode` completos → cria VO) |
| `website` | String | `@Pattern(^https://.*)` + `@Size(max 512)` (:53-54) | NÃO (se enviado, https obrigatório) |
| `description` | String | `@Size(max 1000)` (:57) | NÃO |
| `industry` | String | `@Size(max 100)` (:60) | NÃO |
| `timezone` | String | `@Size(max 64)` (:63) | NÃO (sugestão wizard: `America/Sao_Paulo`) |
| `locale` | String | `@Size(max 16)` (:66) | NÃO (sugestão: `pt_BR`) |
| `maxUsers` / `maxDocuments` | Integer | — (:69,71) | NÃO (server/quota defaults) |
| `maxStorageBytes` / `storageQuotaBytes` | Long | — (:73,75) | NÃO |
| `logoStorageId` | UUID | — (:77) | NÃO (wizard v1 não envia) |
| `settings` | Map | — (:79) | NÃO |
| `stateRegistration` / `municipalRegistration` | String | `@Size(max 32)` (:81,84) | NÃO |
| `taxRegime` | `TaxRegime` | — (:87) | NÃO |
| `plan` | `CompanyPlan` | — (:89) | NÃO |

Enums: `CompanyStatus{ACTIVE,INACTIVE,SUSPENDED,PENDING_APPROVAL}`,
`CompanyType{LEGAL_ENTITY,INDIVIDUAL}`, `CompanyPlan{FREE,PRO,ENTERPRISE}`,
`TaxRegime{SIMPLES,LUCRO_PRESUMIDO,LUCRO_REAL,ISENTO}`.

### 2.2 `AddressDTO` (`company/web/.../dto/AddressDTO.java`)

| Campo | Validação | Obrigatório? |
|---|---|---|
| `street` | `@NotBlank` + max 255 (:14-15) | SIM **se** `address` enviado |
| `city` | `@NotBlank` + max 128 (:27-28) | SIM **se** `address` enviado |
| `state` | `@NotBlank` + max 64 (:31-32) | SIM **se** `address` enviado |
| `zipCode` | `@NotBlank` + max 16 (:35-36) | SIM **se** `address` enviado |
| `number` (max 32), `complement` (max 255), `neighborhood` (max 255), `country` (max 64) | opcionais | NÃO |

Nomes de wire: `zipCode` (não `cep`), `neighborhood` (não `district`).
ViaCEP preenche `street/neighborhood/city/state/zipCode`; `number/complement` sempre manuais.

### 2.3 `LoginDTO` (`identity/web/.../dto/LoginDTO.java:15-22`)

```json
{ "email": "root@atlas.com", "password": "••••", "companyId": "<uuid|null>" }
```
`email`: `@NotBlank`+`@Email`; `password`: `@NotBlank`; `companyId`: UUID opcional.
Sem `companyId` → 300 (`AuthServiceImpl.java:132-141`).

### 2.4 `LoginResponseDTO` (`identity/web/.../dto/LoginResponseDTO.java:13-18`)

```json
{
  "accessToken": "<JWT RS256>",
  "tokenType": "Bearer",
  "expiresIn": 900,
  "userId": "<uuid>",
  "companyId": "<uuid>",
  "roles": ["COMPANY_ADMIN"]
}
```
JWT claims (`JwtProvider.java:82-93`): `iss=atlas-ecm`, `aud=atlas-ecm-api`,
`sub=userId`, `jti`, `company_id`, `company_user_id`, `roles[]`, exp 15 min.
Frontend decodifica **apenas** `company_id` (display/guard); server é fonte da verdade.

### 2.5 `CompanyResponseDTO` (`company/web/.../dto/CompanyResponseDTO.java:19-46`)

Espelho do save + `createdAt/updatedAt/createdBy`; `document` vem **formatado**
(`CompanyWebMapper.java:131-137`); resposta **não** inclui `maxStorageBytes`.
201 retorna `Location: /internal/companies/{id}` (`CompanyController.java:62-68`).

### 2.6 `StatusPatchDTO` (`company/web/.../dto/StatusPatchDTO.java:15-19`)

`{status: <CompanyStatus> REQUIRED, reason: string max 500 optional}`.
Fora do escopo onboarding (requer `COMPANY_SUSPEND`); listado por completude.

---

## 3. Endpoints (reais, imutáveis)

Base dev: `/api` → `http://localhost:8080` (proxy). Frontend chama paths abaixo
com prefixo `/api`.

| Método + Path | Auth | Permissão | Req | Respostas reais |
|---|---|---|---|---|
| `POST /internal/companies` | Bearer* | `COMPANY_WRITE` (`CompanyController.java:53-54`) | `CompanySaveDTO` | `201` + `CompanyResponseDTO` + `Location`; `400` validação/VO; `409` **só document** (`CompanyAlreadyExistsException.java:13-14` → `CONFLICT`); slug duplicado **NÃO dá 409** — auto-sufixo `-2..-10` (`CompanyServiceImpl.java:67-84`) |
| `POST /internal/auth/login` | pública | — | `LoginDTO` | `200` + `LoginResponseDTO`; `300` `{message,status}` sem lista (Q1); `400` Bean Validation (`@Valid`, `AuthController.java:46`); `401` `InvalidCredentialsException` ("Invalid email or password"); `403` `TenantBlocked/GloballyBlocked/TenantAccessDenied`; `423` lock 900s; `429` rate 60s |
| `POST /internal/auth/logout` | — | — | — | `204` vazio (`AuthController.java:52-59`) |
| `GET /internal/companies/{id}` | Bearer | `COMPANY_READ` (:71) | UUID | `200` / `403` cross-tenant (`CompanyAccessDeniedException`) / `404` |
| `GET /internal/companies/by-slug/{slug}` | Bearer | `COMPANY_READ` (:85) | slug `^[a-z0-9-]{3,64}$` (:92-93) | `200` / `404` |
| `PUT /internal/companies/{id}` | Bearer | `COMPANY_WRITE` (:100) | `CompanySaveDTO` | `200` / `400` (incl. slug imutável `CompanyImmutableFieldException`) / `403` / `404` |
| `PATCH /internal/companies/{id}/status` | Bearer | `COMPANY_SUSPEND` (:117) | `StatusPatchDTO` | `200` / `400` / `404` |
| `GET /internal/companies/filter` | Bearer | `COMPANY_READ` (:132) | query `name,slug,status,type,city,state,document` + `page/size` (max 100, default 20; `:137-139`) | `200` `Page<CompanyResponseDTO>` (`content,totalElements,totalPages,size,number,first,last,numberOfElements,empty`) |

### 3.1 Shapes de erro (reais, não SPEC §8)

- **400 Bean Validation** (`@Valid` em `create(:62)`, `login(:46)`): Spring default;
  forma observada nos stubs IT: `{"message":"<field>: <msg>; ...","status":400}`
  (`CompanyControllerIT.java:91-98`). Frontend parseia `message` por
  `field: msg` + fallback resumo topo. Sem `errors[]` estruturado (SPEC §8
  `{errors:[{field,message}]}` NÃO EXISTE).
- **400 domínio** (`DomainException` ex. `Document`/`Phone`/`slug` inválidos):
  mesma forma `{"message":"...","status":400}`.
- **409**: `{"message":"Company with document already exists: <doc>","status":409}`
  (`CompanyControllerIT.java:88`, `:228-249`). **Sem campo `field`.**
  Frontend infere campo por substring: `slug` / `document` / fallback genérico
  (util `inferConflictField(message)` — FE-18; coberto por teste unitário).
  Slug duplicado nunca chega aqui (auto-sufixo §3) — manter branch por segurança.
- **300**: §1 Q1. NÃO é erro — vai para `/select-company`.
- **401**: `{"message":"Invalid email or password","status":401}` — genérica,
  sem distinguir email/senha (anti-enumeração; `InvalidCredentialsException.java`).
- **423/429**: `{"message":"...","status":423|429}`, sem `Retry-After` (Q4).
  Valores: lock 900s (`AuthServiceImpl.java:46,91`), rate 60s (`:88`).
- **403 company**: `CompanyAccessDeniedException` → `FORBIDDEN`
  (`CompanyControllerIT.java:80-81`); **403 identity**: `TenantBlocked`
  ("User blocked in this tenant"), `TenantAccessDenied`, `GloballyBlocked`.

### 3.2 ⚠️ BLOQUEADOR T1: `POST /internal/companies` exige `COMPANY_WRITE`

`CompanyController.create` tem `@HasPermission("COMPANY_WRITE")`
(`CompanyController.java:53-54`). Chamador anônimo do wizard **não possui**
essa permissão → 403 esperado em produção até backend liberar rota de registro
público ou prover fluxo invite. **Ações para T1** (decisão D5):
1. FE-18 implementa normalmente (contrato válido para usuário autenticado);
2. Harness FE-20 registra o 403 anônimo como evidência se ocorrer;
3. Orchestrator abre issue backend (tornar `POST /internal/companies` pública
   para create inicial OU criar `POST /internal/registrations`) — fora deste batch.
   Wizard NÃO é descartado: funciona para usuário autenticado e fica pronto
   para quando a permissão for ajustada. Rate-limit de create existe
   (`CompanyCreateRateLimiter`, `CompanyServiceImpl.java:55-58`) — respeitar 429.

---

## 4. Guards (confirmados, sem mudança SPEC §3)

- Claim `company_id` (`JwtProvider.java:90`) — frontend nunca envia `X-Tenant-ID`.
- `public-only` (`/login`, `/register`), `auth-partial` (`/select-company`
  com credenciais em memória — NÃO token parcial, pois 300 não retorna token),
  `tenant-required` (`/dashboard` exige `company_id` decodificado).
- Ordem `public-only → auth → tenant`, `?redirect=` preservado (SPEC §3).
- Expirado (15 min, `JwtProvider.java:37`) = logout + `/login?redirect=`.

---

## 5. i18n keys (delta vs SPEC §9 — campos reais)

Manter todas as chaves SPEC §9, **renomear** `company.fields.*` para os nomes
reais do DTO (wire names):

```
company.fields.legalName|tradeName|document|slug|type|status
company.fields.mainEmail|phone|cellPhone
company.fields.address.street|number|complement|neighborhood|city|state|zipCode|country
company.fields.website|description|industry|timezone|locale
company.fields.maxUsers|maxDocuments|maxStorageBytes|storageQuotaBytes
company.fields.stateRegistration|municipalRegistration|taxRegime|plan
company.errors.documentTaken|invalidDocument|slugTaken(defensivo)|emailInvalid|phoneInvalid
company.errors.websiteHttps|fieldRequired|tooShort|tooLong
```

Novas chaves exigidas pelos achados:
```
auth.selectCompany.companyIdManual (label input UUID manual)
auth.selectCompany.noListHint (explica 300 sem lista)
auth.register.noAutoLogin (aviso pós-201: "faça login")
auth.errors.lockedCountdown|rateLimitedCountdown (com segundos)
```

---

## 6. Decisões para T1 (consolidadas D1–D5)

| # | Decisão | Ref |
|---|---|---|
| D1 | 300 sem lista → `/select-company` = input manual `companyId` + histórico local; `selectCompany` = re-login com credenciais em memória | Q1 |
| D2 | Sem bloco `admin` no DTO → pós-201 vai a `/login` (email pré-preenchido), sem auto-login; wizard steps usam nomes reais §2 | Q2 |
| D3 | Sem refresh → 401 = logout + redirect; `expiresIn: 900` exibido como sessão 15 min | Q3 |
| D4 | Sem `Retry-After` → countdowns hardcoded 423=900s / 429=60s, com adapter se header aparecer | Q4 |
| D5 | `POST /internal/companies` exige `COMPANY_WRITE` → implementar FE-18 igual, harness documenta 403 anônimo, issue backend em paralelo | §3.2 |
| D6 | 409 só por `document` (slug auto-sufixa) → mapear 409→Step 1 campo document; manter branch slug defensiva | §3 |
| D7 | Erros 400/409 forma `{message,status}` (não `errors[]`) → parser `field: msg` + `inferConflictField` substring | §3.1 |

---

## 8. Superusuário padrão DEV (dev-only, NUNCA prod)

> **Batch 2026-09-06** — `DevAdminSeeder` (`backend/bootstrap/.../seed/DevAdminSeeder.java`):
> `@Component @Profile("dev")`, `ApplicationRunner`, idempotente (skip se email existe).

| Item | Valor |
|---|---|
| Email | `admin@atlas.local` (override: `ATLAS_DEV_ADMIN_EMAIL` / `atlas.dev.admin-email`) |
| Senha | `Atlas@123` (override: `ATLAS_DEV_ADMIN_PASSWORD` / `atlas.dev.admin-password`; hash BCrypt em runtime, nunca plain no repo fora deste doc + seeder dev) |
| Company demo | slug `atlas-demo` ("Atlas Demo Ltda", ACTIVE) |
| Usuário | nome "Atlas Admin", status ACTIVE |
| Membership | ACTIVE + `COMPANY_ADMIN` via `createDirect` + grant `PLATFORM_ADMIN` via `CompanyUserRoleRepository` (`createDirect` rejeita roles PLATFORM por design) |
| Login | `POST /internal/auth/login {email, companyId?}` → sem `companyId` retorna 300 (Q1); com `companyId` da demo → 200 JWT com role `PLATFORM_ADMIN` → `/companies` liberado (UI `isPlatformAdmin`) |
| Prod | profile `prod` NÃO carrega o seeder (`@Profile("dev")` exclusivo; teste `whenProfileAnnotation_thenDevOnly`) |

---

## 7. Wizard × DTO real (mapeamento final p/ FE-14..FE-18)

| Step | Campos wire enviados | Validação client (zod) | Server (fonte verdade) |
|---|---|---|---|
| 1 Identificação | `tradeName`, `legalName`, `document` (strip pontuação), `slug?` (vazio OK), `type` | dv CPF/CNPJ; slug `^[a-z0-9-]{3,64}$`; nomes ≥2 (server: `Size(2..255)`) | `Document.of` → 400; slug inválido → 400; duplicado → auto-sufixo 201 |
| 2 Contato | `mainEmail`, `phone?`, `cellPhone?`, `website?` | email RFC; phone dígitos ≥10; website `^https://` ou vazio | `@Email` → 400; `Phone.of` → 400 `phone: ...`; website sem https → 400 |
| 3 Endereço | `address{street,number?,complement?,neighborhood?,city,state,zipCode,country?}` ou omitido | `zipCode` 8 dígitos; ViaCEP best-effort debounce 500ms, nunca bloqueia | `@NotBlank street/city/state/zipCode` se address presente → 400 |
| 4 Admin root | **NÃO ENVIADO** (sem campo no DTO) — coletar `contactName` como `description`? NÃO. **Remover step 4 do payload**; manter `adminName/adminEmail/password` apenas como credenciais de login pós-registro (UX), com strength meter + termos | — | — |

> Step 4 vira "Acesso" (email+senha que o usuário usará no `/login` após criar a
> companhia + aceite termos). Password **nunca** vai no payload company.
> Registro do usuário root depende de fluxo identity futuro (fora do batch).

---

*Fim CONTRACT.md — AO-FE-00. Nenhum arquivo fora de `.spec/` tocado; `frontend/` inexistente (verificado `ls frontend` → `NO_FRONTEND_DIR`).*
