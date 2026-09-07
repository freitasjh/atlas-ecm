# BUG — Onboarding público bloqueado (registro anônimo 403/404, sem admin root, sem auto-login)

> Fase B1 (análise, sem código). Portão B1→B2 aguarda aprovação do orchestrator.
> Spike origem: `.spec/frontend/auth-onboarding/CONTRACT.md` (312l, §3.2 bloqueador T1).

---

## 1. Bug

Demanda exige onboarding atômico público: `POST` único cria companhia + admin root,
retorna `201` + auto-login (JWT imediato). Realidade:

- `POST /internal/companies` exige `@HasPermission("COMPANY_WRITE")`
  (`backend/company/web/internal/.../controller/CompanyController.java:53-54`) → anônimo recebe 403.
- DTO sem bloco admin (`CompanySaveDTO.java` — sem `name/email/password` de usuário);
  registro nunca cria usuário root (`CONTRACT.md` Q2).
- Sem auto-login: login sem `companyId` retorna 300 sem token
  (`AuthServiceImpl.java:132-141` + `TenantRequiredException.java`).
- Agravantes achados nesta análise (fora do spike):
  - **BLOQUEADOR-2**: `backend/bootstrap/pom.xml:17-60` NÃO declara `company-impl`,
    `company-web-internal` nem `commons-impl` → `CompanyController`/`CompanyServiceImpl`/
    `CompanyContextFilter` nem sobem no app; `POST /internal/companies` hoje dá **404**, não 403.
  - **BLOQUEADOR-3**: nenhum `SecurityFilterChain`/`*Config*.java` em `backend/**/main`
    (glob confirma ausência); `spring-boot-starter-security` está no classpath
    (`dependencies/pom.xml:58`, `identity/impl/pom.xml:27`, `company/impl/pom.xml:27`,
    `commons/impl/pom.xml:32`, `*/web/internal/pom.xml:28`) → segurança efetiva é o
    default do Spring (deny), sem `permitAll` para login/accept/registro e sem
    enforcement real de `@HasPermission` (anotação sem aspect/interceptor = no-op).
  - **BLOQUEADOR-4**: nenhum `RestControllerAdvice` em produção
    (só stubs nos `*IT.java`, ex. `CompanyControllerIT.java:68-109` forma `{message,status}`);
    `retryAfterSeconds` de `TooManyRequestsException.java:13-27` /
    `AccountLockedException.java:13-27` nunca vira header `Retry-After` (Q4 do spike).

---

## 2. Causa raiz (arquivo:linha)

| # | Causa | Evidência |
|---|-------|-----------|
| R1 | `create` protegido por `COMPANY_WRITE`, sem rota pública de registro | `CompanyController.java:53-54` |
| R2 | DTO company-only, sem admin; nenhum fluxo cria company+user juntos | `CompanySaveDTO.java:18-90`; `CompanyServiceImpl.create:54-106` só persiste company; `UserServiceImpl.create:55-100` e `CompanyUserServiceImpl.invite:84-146` / `accept:150-194` são fluxos separados, todos exigindo permissão ou token de invite |
| R3 | Login exige `companyId` (300 sem lista/token) | `AuthServiceImpl.java:77-141`, `resolveCompanyUser:132-141` |
| R4 | Bootstrap não agrega company-impl/web nem commons-impl | `backend/bootstrap/pom.xml:17-60` (só `commons-api`, `identity-api`, `company-api`, `company-dbupdate`, `identity-dbupdate`, `identity-impl`, `identity-web-internal`) |
| R5 | Sem `SecurityConfig`: sem `permitAll` público, sem JWT resource-server, `@HasPermission` sem enforcement | ausência em `backend/**/main` (glob `*Config*`/`*Security*` vazio); `CompanyContextFilter.java:26-48` (JWT-only, `@Component` mas fora do scan do bootstrap sem `commons-impl`); `JwtProvider.java:56-60,96-120` valida `iss/aud/exp/alg=RS256` mas nada o pluga no filter chain |
| R6 | Sem handler global → 400 forma Spring default, sem `Retry-After` | `TooManyRequestsException.java:20-23`, `AccountLockedException.java:20-23` (só campo Java); `AuthServiceImpl.java:46,88,91` (60s rate / 900s lock); `CompanyUserServiceImpl.java:160,250`, `UserServiceImpl.java:203` (60s) |

Fluxo atual de create (autenticado): rate-limit IP 10/min + user 3/min
(`CompanyCreateRateLimiter.java:13-15,20-36`, chamado em `CompanyServiceImpl.java:56-58`) →
`Document` obrigatório → 409 só por document (`:66-68`) → slug opcional auto-sufixado
(`:70-84`, nunca 409) → default `PENDING_APPROVAL` (`:86-88`) → 201 + `Location`
(`CompanyController.java:62-68`).

---

## 3. Solução proposta

### 3.1 Opções e trade-offs

**Opção (i) — liberar `POST /internal/companies` para anônimo. REJEITADA.**

- Prós: 1 linha (remover/condicionar `@HasPermission`), wizard FE-18 funciona sem mudar.
- Contras (decisivos): viola OWASP A01/A05 — mesmo path com semântica dupla
  (create autenticado com `COMPANY_WRITE` vs registro público); `status/type/plan/quotas`
  do DTO viram input público (privilege/plan escalation); 409 por document + slug
  auto-sufixo viram oráculo de enumeração sem rate dedicado; não resolve admin root
  nem auto-login (continuaria 201 sem token → login 300 → UX quebrada); rate atual
  (10/min IP) é frouxo para endpoint anônimo.
- Veredito: não fazer.

**Opção (ii) — novo `POST /internal/registrations` público (RECOMENDADA).**

- Endpoint dedicado, contrato próprio, rate-limit próprio estrito, cria
  company + `app_user` + `company_user` (role `COMPANY_ADMIN`, seed já existe em
  `V20260903002__create_identity.sql:44-47`) + emite JWT imediato (auto-login).
- Prós: separa BC público de gestão autenticada (A01最小 privilégio); DTO fechado
  (sem `status/type/plan/quotas` — server fixa); 300 contornado (registration conhece
  o `companyId` recém-criado e loga internamente com ele); fecha Q4 de brinde
  (handler global com `Retry-After`); preserva `POST /internal/companies` intacto.
- Contras: módulo/serviço novo + transação cross-BC (mesmo DataSource Postgres →
  `@Transactional` única resolve, sem saga); emissão de JWT em endpoint público
  (aceitável: login já é público e emite JWT; rate estrito mitiga).
- Veredito: **adotar**.

**Opção (iii) — duas chamadas (company pública + accept adaptado). REJEITADA v1.**

- Ideia: tornar só um `POST /internal/companies/public` + reutilizar
  `POST /internal/company-users/accept` (já público, `CompanyUserController.java:70-81`).
- Contras: 2 round-trips, estado intermediário (company sem admin se cliente abortar →
  precisa compensação/job); `accept` exige token Hex64 de invite (`CompanyUserServiceImpl.java:152-154`)
  que o fluxo company não gera; UX e atomicidade piores que (ii) pelo mesmo custo.
- Veredito: não fazer (reaproveitar só o padrão de hash SHA256/TTL 72h do
  `CompanyUserInviteService` como referência, não o endpoint).

### 3.2 Design da opção (ii) — contrato proposto (B2 detalha)

```http
POST /internal/registrations
429 estrito por IP + captcha pós-MVP
{
  "company": { "legalName": "...", "tradeName": "...", "document": "....",
               "slug?": "...", "type?": "LEGAL_ENTITY|INDIVIDUAL",
               "mainEmail?": "...", "phone?": "...", "cellPhone?": "...",
               "address?": { ...AddressDTO }, "website?": "https://..." },
  "admin": { "name": "...", "email": "...", "password": "8..128" }
}
→ 201 + Location: /internal/registrations/{companyId}
{
  "company": { "id": "<uuid>", "slug": "<final>", "status": "ACTIVE" },
  "userId": "<uuid>", "companyUserId": "<uuid>",
  "accessToken": "<JWT RS256>", "tokenType": "Bearer",
  "expiresIn": 900, "companyId": "<uuid>", "roles": ["COMPANY_ADMIN"]
}
```

Decisões embutidas (para aprovação no portão):

| # | Decisão | Justificativa |
|---|---------|---------------|
| D-A | **Com auto-login (JWT no 201)** | Demanda exige; evita 300; `JwtProvider.generateToken(user, companyUser, roles)` (`JwtProvider.java:73-94`) já emite com `company_id` — registration chama o mesmo caminho do login com `companyId` conhecido |
| D-B | **Company nasce `ACTIVE`** (não `PENDING_APPROVAL`) | Login só checa membership `ACTIVE` (`AuthServiceImpl.java:108-110`), mas `PENDING_APPROVAL` sem job de aprovação = tenant zumbi; registro auto-atendido equivale à aprovação; auditoria via `createdBy`/`reason` |
| D-C | **409 específico por campo** (`document`/`email`), forma `{message,status}` | Wizard precisa mapear Step 1 (document) vs Step 4 (email); risco de enumeração aceito e mitigado por rate estrito (10/min→ sugerir 5/min/hora p/ registro) — registrar exceção de anti-enumeração no Brain |
| D-D | **Handler global fecha Q4**: `Retry-After` header em 429/423 + corpo `{message,status,retryAfterSeconds?}` | Valores: registro 60s; login 60s/900s (`AuthServiceImpl.java:46,88,91`); sem quebrar parsers FE atuais (`message` preservado, D7 do CONTRACT) |
| D-E | **Orquestrador no mesmo DataSource** (`@Transactional` única), sem saga/evento | company+identity no mesmo Postgres; rollback natural resolve atomicidade; eventos RabbitMQ futuros, não agora (KISS) |
| D-F | **Pré-checagem + catch `DataIntegrityViolationException`** (padrão `UserServiceImpl.java:87-91`) | Corrida document/email concorrente → 409 genérico, sem 500 |
| D-G | **Role fixa `COMPANY_ADMIN`** (ignora `roleCodes` do client) | Evita self-grant de `PLATFORM_ADMIN`; `RoleType{PLATFORM,COMPANY}` (`RoleType.java`) |
| D-H | **Password `8..128`** (`UserSaveDTO.java:26-28`, `accept:155-157`), hash BCrypt via `AuthenticationProvider` (`UserServiceImpl.java:75`) | Reuso de validador existente |
| D-I | **Slug**: reusar `SlugUtils.slugify + resolveUniqueSlug` (`CompanyServiceImpl.java:70-84`) | Sem 409 de slug, 201 com slug final no corpo |

### 3.3 Arquivos a alterar/criar (impacto)

| Escopo | Arquivos | Impacto |
|--------|----------|---------|
| NOVO `registration` (ou `identity/web` + service em `bootstrap`) | `RegistrationController` (`POST /internal/registrations`, público, `@Valid`), `RegistrationRequestDTO` (company+admin aninhados), `RegistrationResponseDTO`, `RegistrationService` (`@Transactional(REQUIRED)` orquestra `CompanyService` + `UserService` + `CompanyUserService` + `JwtProvider`), `RegistrationRateLimiter` (5/min IP, `Retry-After`) | Novo código; depende de `company-api`, `identity-api`; **NÃO** toca `CompanyController`/`AuthController` |
| bootstrap | `pom.xml` (+ `company-impl`, `company-web-internal`, `commons-impl`), `SecurityConfig` (NOVO: `permitAll` em `/internal/registrations`, `/internal/auth/login`, `/internal/company-users/accept`, actuator health; resto `authenticated` + JWT resource-server plugando `JwtProvider` + `CompanyContextFilter`), `GlobalExceptionHandler` (NOVO `@RestControllerAdvice`: `{message,status}` + `Retry-After` em 429/423) | **Sem isso nada funciona** (BLOQUEADOR-2/3/4); risco regressão auth global → ITs 401/403 existentes cobrem |
| company | nenhum em v1 (se DTO fechado no registration copiar validações; alternativa: reusar `CompanySaveDTO` e forçar `status=null`) | zero regressão no BC |
| identity | nenhum em v1 (reuso `UserService.create`, `CompanyUserService` membership direto `ACTIVE` + link `COMPANY_ADMIN`, `JwtProvider.generateToken`) | zero regressão |
| frontend T1 | desbloqueia FE-18 (payload real + auto-login; remove redirect `/login` D2) | fora deste bugfix |
| migrations | nenhuma (usa tabelas `V20260903001` + `V20260903002`); seed `COMPANY_ADMIN` já existe | zero Flyway |

Onde morar: preferido **novo módulo `registration`** (`api/impl/web`) — Bounded Context limpo,
depende de `company-api`+`identity-api`, sem ciclo; aceitável v1: controller+service no
`bootstrap` (agregador) se scaffold de módulo pesar. B2 decide (ADR curto).

### 3.4 Segurança (security-review leitura, OWASP)

- A01: endpoint público com DTO mínimo fixo + role fixa; gestão segue com `@HasPermission`
  (quando enforcement existir — B2 deve implementar `HasPermission` aspect/interceptor ou
  migrar para `@PreAuthorize`, hoje no-op).
- A02: BCrypt existente; JWT RS256 `iss/aud/exp` (`JwtProvider.java:56-60,110-114`); TLS fora do código.
- A03: `@Valid` + VOs (`Document`/`Phone`/`Email`) + JPQL parametrizada; sem concat SQL.
- A04: rate 5/min IP no registro + 10/min login existentes; `Retry-After`; captcha pós-MVP
  (registrar em roadmap, não bloqueia).
- A07: 401 genérico mantido (`InvalidCredentialsException`); 409 específico = exceção
  documentada D-C; lockout 423/login existentes intactos.
- A09: logar `registration success/failure` sem PII/segredo (ids + ip, nunca password/token).
- SSRF: `website https://` + bloqueio IP privado já em `CompanyServiceImpl.validateWebsite:277-302` — reusar.

---

## 4. Testes necessários

### 4.1 Unit (JUnit 5 + Mockito + AssertJ, padrão `backend-unit-tests.md`)

- `RegistrationServiceTest`: happy (company+user+membership+JWT, role `COMPANY_ADMIN`,
  company `ACTIVE`, slug gerado); dup document → 409; dup email → 409;
  slug explícito duplicado → auto-sufixo 201; password `<8`/`>128` → 400;
  rate excedido → 429; `DataIntegrityViolationException` corrida → 409;
  `PLATFORM_ADMIN` nunca atribuído.
- `RegistrationRateLimiterTest`: janela 5/min IP, reset, `Retry-After` 60s.
- `GlobalExceptionHandlerTest`: 429/423 com header `Retry-After` + corpo `{message,status}`;
  400 `{message}` preservado (D7 CONTRACT).

### 4.2 Integração (`*IT.java` MockMvc standalone, padrão `web/internal` — 25 tests identity /
21 company existentes como modelo; Testcontainers Postgres quando harness integral)

- `POST /internal/registrations` → **201** + `Location` + corpo com `accessToken` decodificável
  (`company_id` claim = company criada); token subsequente acessa
  `GET /internal/companies/{id}` → 200 (auto-login prova ponta-a-ponta).
- **400**: `legalName` ausente, `document` inválido (VO), `password` 7 chars, `website` sem
  `https://`, `slug` fora do pattern.
- **409**: document repetido (2º registro) → Step 1; email repetido → Step 4; corpo sem
  vazar dados alheios.
- **429**: 6º registro mesmo IP <60s → 429 + header `Retry-After: 60`.
- **401/403 preservados**: `POST /internal/companies` anônimo segue 401/403;
  `GET /internal/companies/{otherId}` com token A → 403 cross-tenant
  (`CompanyAccessDeniedException`); `POST /internal/auth/login` fluxos 200/300/401/423/429 intactos.
- **Cross-tenant**: admin A não lê/bloqueia membership de B; `PLATFORM_ADMIN` fora do alcance.
- **Atomicidade**: falha no membership (simular role ausente) → rollback, company não persiste.

### 4.3 Contrato/forma (regressão Q2–Q4)

- 400 forma `{message}` com `field: msg` (parser FE D7 intacto); 409 `{message,status:409}`;
  300 login sem `companyId` inalterado; `expiresIn: 900`.

---

## 5. Riscos

| # | Risco | Severidade | Mitigação |
|---|-------|------------|-----------|
| R-1 | Transação cross-BC (company+identity) acopla módulos | Média | Mesmo DataSource → `@Transactional` única; dependência só em `api`s; sem import de `impl` cruzado; ADR registra exceção temporária até saga/evento |
| R-2 | Enumeração document/email via 409 específico | Média-baixa | Rate 5/min IP + `Retry-After`; sem listar dados; exceção anti-enumeração documentada; captcha pós-MVP |
| R-3 | Spam de tenants (lote massivo) | Média | Rate IP estrito; `PENDING→ACTIVE` imediato aceito v1; monitoramento/log + alerta spike 201; captcha pós-MVP |
| R-4 | JWT em endpoint público | Baixa | Mesmo perfil do login público; expiração 15 min; sem refresh (D3 CONTRACT); blacklist `jti` existente |
| R-5 | `SecurityConfig` nova quebra auth existente | Alta | `permitAll` mínimo; suite IT 401/403/423/429 existente como rede; `mvn clean install -Pintegration` gate |
| R-6 | Bootstrap +3 módulos: ciclo de dependência / bean duplicado | Média | Ordem `commons→api→impl→dbupdate→web→bootstrap`; `CompanyContextFilter` único; build `mvn clean install` por módulo antes do agregado |
| R-7 | `@HasPermission` hoje no-op → falsa sensação de proteção | Alta | B2 implementa enforcement (aspect ou `@PreAuthorize`) ou documenta default-deny; teste 403 anônimo em `POST /internal/companies` no harness |
| R-8 | Corrida document/email duplicado concorrente | Baixa | Unique constraints (migrations) + catch → 409; teste concorrência unit |
| R-9 | Frontend T1 replanejado (auto-login muda D2) | Baixa | CONTRACT D2 substituída; FE-18 usa token do 201; `/select-company` inalterado p/ logins multi-tenant |

---

## 6. Fora de escopo (explicitamente NÃO fazer em B2)

- Refresh token (D3 CONTRACT — sem refresh v1).
- Captcha (pós-MVP, virar item roadmap).
- `GET /internal/auth/memberships` ou `companies` no 300 (D1 — follow-up separado).
- Email de verificação / aprovação manual (`PENDING_APPROVAL` flow futuro).
- Frontend (T1 roda em paralelo após este backend).

---

## 7. Critério de pronto B2 (para o implementador)

- `POST /internal/registrations` 201 + `Location` + JWT válido (happy cobre).
- Suite `mvn clean install -Dintegration.test.skip=false -Pintegration` 0 falhas.
- `fullstack-code-reviewer` zero 🔴; security checklist A01–A10 sem 🔴.
- Brain: `brain_store` decisão (ii) + exceção D-C; `workflow-state.json` atualizado.
- Processos `:8080` encerrados pós-harness.
