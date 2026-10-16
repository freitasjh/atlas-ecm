# Architecture & Software Specification — E1 `access-control` (ACL de nó)

> **ID**: `ecm-acl-access-control`
> **Status**: `Ratified` — R6/R7/D-S1..D-S5 ratificados 2026-09-16; **ADR-015 (isolamento estrito da plataforma) aceito 2026-09-17 — revoga o bypass de conteúdo do ADR-012/ADR-013 e reescreve a RN-07**; portão P1→P2 satisfeito; PLAN/TASKS em `.spec/backend/access-control/{PLAN,TASKS}.md`
> **Author**: developer-engineer (compilador de spec, Fase 1; revisão ADR-015 2026-09-17)
> **Date**: 2026-09-16 (rev. 2026-09-17)
> **Source**: `.spec/backend/access-control/PROPOSAL.md` + `.doc/especificacao-requisitos-ecm.md` + `.doc/roadmap-mvp-beta.md` + `.doc/arquitetura-backend.md` (delta) + `.doc/especificacao-sistema.md` (delta) + código verificado 2026-09-16
> **Stack**: Java 21 + Spring Boot 4.1.1, PostgreSQL LTS + Flyway, Vue 3 + shadcn-vue + Tailwind + Pinia + i18n
> **Release A** = L1 (baixo risco, corrige G-19) — **Release B** = L2 atrás de `atlas.acl.enforcement.enabled` (default `false`)

---

## 1. Architecture Decision Records (ADRs)

### ADR-012: BC `access-control` + modelo `node_grant` + resolução por query

- **Status**: Aceito.
- **Contexto**: ACL governa **todo nó** (folder/document) e será consumida por `search`, `trash`, `workflow`; precisa de fronteira própria. `resource_id` pode ser folder **ou** documento (BCs distintos); `access-control/impl` não pode importar `document` (aciclicidade). Níveis dependem do **sujeito**, não do nó — materializar o nível no nó explode combinatória.
- **Decisão**:
  - Criar `access-control/{api,impl,dbupdate,web/internal}` (4 módulos Maven, padrão do projeto).
  - Tabela `node_grant`: `resource_type ∈ {FOLDER,DOCUMENT}`, `resource_id` polimórfico lógico (sem FK), **exatamente 1** sujeito entre `subject_user_id → company_user`, `subject_group_id → organization_group`, `subject_everyone`, `level ∈ 1..4`, `granted_by → app_user`.
  - Resolução **por query** (`MAX(level) GROUP BY resource_id`) sobre o nó + ancestrais extraídos de `folders.path`; fold de herança em memória.
  - Publicar `api` puro: `NodePermissionService`/`NodeGrantService` (domain `NodeGrant`, `ResourceType`, `SubjectType`, `PermissionLevel`, `GrantRequest`, `GrantView`, `EffectivePermission`).
  - Revogação em massa por **evento** (`MemberRemoved`, `GroupDeleted`), nunca chamada direta entre BCs.
- **Consequências**:
  - (+) Isolamento e extração futura; integridade referencial nos sujeitos; sem drift de nível; 1 SQL extra por página.
  - (−) `resource_id` sem FK → tenancy do nó é validada pelo chamador (`document`) **antes** do gate; o resolver nunca confirma existência.
  - (−) Sem cache no MVP → 1 query por operação/página.
- **Alternativas rejeitadas**: subpacote em `document` (acoplamento e extração ruim); `subject_type`+`subject_id` polimórfico (sem FK/cascade); materializar nível no nó (combinatória sujeito×nó); Redis (sem cache no MVP).

### ADR-013: Enforcement L1 e rollout em 2 releases com feature flag

- **Status**: Aceito (rollout ⏳ R7 pendente ratificação).
- **Contexto**: `@HasPermission` é decorativo hoje (**G-19**) — `PermissionInterceptor` só checa `isAuthenticated()` (`PermissionInterceptor.java:40-42`). Há **25 codes** distintos em uso. Ligar L2 sem L1 não corrige o gap de role; ligar L2 junto com L1 no mesmo release aumenta o risco de lockout.
- **Decisão**:
  - Criar `PermissionCatalog` (code → conjunto de roles) **fonte única**; o interceptor resolve as roles do `AuthenticatedPrincipal`/`CompanyContext` e confronta com o catálogo; sem permissão → **403 uniforme** (mesmo corpo atual).
  - **Release A**: L1 ligado (corrige G-19); L2 compilado porém atrás de `atlas.acl.enforcement.enabled=false` (default).
  - **Release B**: L2 ligado após backfill + `RootGrantSeeder` + auto-grant + helper de IT.
  - ~~`PLATFORM_ADMIN` ignora **L2** (não L1: continua tendo todos os codes por catálogo).~~
  - ~~`PLATFORM_SUPPORT` ignora L2 apenas em READ.~~
  - **⛔ REVOGADO por ADR-015 (2026-09-17)**: as duas cláusulas acima (bypass de L2 para `PLATFORM_ADMIN`/`PLATFORM_SUPPORT`) **não valem mais**. `PLATFORM_*` **não** ignora L2; todo acesso a conteúdo é filtrado pelo `company_id` do contexto e ausência de contexto/empresa divergente → **404 uniforme**. Ver ADR-015 (§1) e RN-07 reescrita (§3).
  - Fail-closed: se o catálogo não conhecer o code exigido → **nega** + `log.error` (nunca libera).
- **Consequências**: (+) G-19 corrigido sem reescrever controllers; rollback de L2 = desligar flag. (−) Dois deploys; MEMBER ganha codes de escrita cujo gate real é L2 (mitigado por R6/R7).
- **Alternativas rejeitadas**: `@PreAuthorize`/`@EnableMethodSecurity` (migração de 25 codes + perde catálogo); L2+L1 no mesmo release (risco de lockout alto); manter decorativo (inaceitável).

### ADR-014: `inherit_permissions` e semântica de move-reset

- **Status**: Aceito.
- **Contexto**: RF08 exige herança com recálculo no move; RF-SEC-04/05 exigem break-inheritance com dupla validação e recálculo atômico. `folders` já tem `path` materialized — a cadeia de ancestrais é derivável em O(1) por nó.
- **Decisão**:
  - Coluna `inherit_permissions BOOLEAN NOT NULL DEFAULT TRUE` em **`folders`** e **`documents`** (`V20260912002__inherit_permissions.sql`).
  - Resolução: `effective = max(grants do nó ∪ grants dos ancestrais)`; se `node.inherit_permissions=false` → considera **apenas** o próprio nó; ao subir a cadeia, a primeira ancestral com `inherit_permissions=false` **é incluída** e a subida **para** (não vê avós).
  - **Break** (`PUT .../permissions/inheritance {inherit:false}`) exige `MANAGE` no nó **E** na pasta-mãe (ou nó raiz) — dupla validação; exige ≥1 grant próprio (evita nó órfão); confirmação na UI (DEC-UX-21).
  - **Move-reset (anti-TOCTOU real)**: mover pasta apaga todos os grants **da subtree movida** (folder + documentos descendentes), força `inherit_permissions=true` em cada nó da subtree e publica auditoria/evento `MOVE_RESET`. O acesso resultante passa a ser o do **destino** (herança). Mecanismo **vinculante** dentro da transação do move:
    1. `FolderServiceImpl.move` já cria a transação (`@Transactional(REQUIRED)`) e retenta o lock até `MAX_LOCK_RETRIES=3` (`FolderServiceImpl.java:322-333,59`).
    2. **Lock da subtree antes do delete**: o lock atual (`repository.lockForUpdate(id)`, `FolderServiceImpl.java:343`) trava **1 linha** — insuficiente. O `doMove` DEVE travar todas as linhas da subtree (`folders` e `documents` descendentes) com `SELECT ... FOR UPDATE` **antes** do delete de grants. Alternativa documentada (mesma garantia, menos locks): `SELECT pg_advisory_xact_lock(hashtext(:companyId || ':' || :resourceType || ':' || :resourceId))` por nó da subtree, adquirido em ordem determinística (`id` ascendente) para evitar deadlock.
    3. Só então `nodeGrantService.deleteAllForResources(companyId, FOLDER|DOCUMENT, idsDaSubtree)` + `inherit=true` em cada nó.
    4. Publicar `NodeGrantsReset` (payload §4.8) + `FolderMoved` + log de auditoria `MOVE_RESET` na mesma transação (outbox/evento após commit).
    5. **Falha de lock após 3 retries** → `BaseException("lock contention")` — comportamento **atual** do `move` (`FolderServiceImpl.java:328-329`). Mapeamento HTTP: hoje `BaseException(String)` cai como erro 500 no handler; se o épico decidir 409, mapear explicitamente em `FolderException`. Não deixar ambiguidade: **o status será o mesmo do `move` vigente (não introduzir novo código sem ADR)**.
  - **Garantia explícita**: não se afirma "atômico" sem citar o lock — a atomicidade é dada por (i) transação `REQUIRED`, (ii) lock de subtree (`FOR UPDATE` ou advisory) adquirido **antes** do delete. Sem o passo 2 a operação é TOCTOU-vulnerável e o ADR não é cumprido.
- **Consequências**: (+) Consistência e anti-TOCTOU **com mecanismo citado**; move não recalcula níveis (só apaga). (−) Move é destrutivo para grants próprios — exige **aviso na UI** e **auditoria** (DEC-UX + log). (−) Lock de subtree custa N locks na transação (mitigado por ordem determinística / advisory lock).
- **Alternativas rejeitadas**: recalcular nível materializado (ADR-012); preservar grants próprios no move (viola "assume ACL do destino" e permite escalada cross-subtree); herança implícita sem coluna (não atende break-inheritance).

### ADR-015: Isolamento estrito da plataforma — `PLATFORM_*` não acessa conteúdo de cliente

- **Status**: **Aceito (ratificado pelo usuário em 2026-09-17).**
- **Contexto**:
  - Hoje (código 2026-09-16) `PLATFORM_ADMIN`/`PLATFORM_SUPPORT` têm **bypass de conteúdo** espalhado por 4 BCs: `document` (5 pontos), `organization` (4), `metadata` (1) e `identity` (2). Em geral o bypass ocorre num `findById`/`load` **sem filtro de `company_id`** seguido de early-return por role de plataforma.
  - **Furo real 🔴 confirmado**: um token emitido com `company_id = atlas-platform` e role `PLATFORM_ADMIN` + `findById` sem filtro de empresa permite **leitura/escrita cross-tenant** de documentos/pastas/versões/tipos/grupos/usuários de qualquer empresa cliente. É a mesma classe de falha do `CompanyServiceImpl.checkIdor` (bugfix anterior), mas em conteúdo.
  - O bypass **não tem auditoria**: o E9 (audit trail em tabela) não existe; hoje só há `log`. "Bypass auditado" não é garantia disponível no MVP.
  - `PLATFORM_SUPPORT` lendo conteúdo de cliente viola **least privilege** (suporte existe para operar a plataforma, não os dados dos tenants).
- **Decisão** (isolamento estrito):
  1. **`PLATFORM_ADMIN` NÃO acessa conteúdo de empresa cliente.** Só gerencia o **cadastro de empresa** (criar/editar/listar/buscar/suspender/reativar) e opera na **empresa da plataforma** (`atlas-platform`) pelo caminho normal (vínculo `company_user` + L1 + ACL do nó).
  2. **`PLATFORM_SUPPORT` idem** — não existe mais "READ cross-tenant"; perde qualquer acesso a conteúdo de cliente.
  3. Acesso a item/empresa de cliente → **404 uniforme** (nunca 403, que confirma existência). **404 também quando falta contexto de empresa** (`companyId` nulo).
  4. Na empresa da plataforma (`atlas-platform`): **sem atalho** — ACL normal (vínculo + grant). `PLATFORM_ADMIN` com `MANAGE`/grant acessa; sem grant → **403** (é a própria empresa).
  5. **Guard central de tenancy**: `@TenantScoped` (commons/api) + `TenantResolver`/`CompanyContextTenantResolver` (commons) + `TenantContextInterceptor` (security/impl, registrado **após** o `PermissionInterceptor`): rota marcada sem contexto de empresa → **404** uniforme. `TenantScopedRouteSweepIT` exige que toda rota `/internal/**` seja `@TenantScoped` **ou** esteja em allowlist explícita (cadastro de empresa, auth/login/registrations/accept, actuator/health) — rota nova sem classificação **falha o build**.
  6. **Membership de cliente**: `PLATFORM_ADMIN` só pode atribuir o **primeiro `COMPANY_ADMIN`** de uma empresa que ainda não tem nenhum (onboarding); depois disso não lista/navega/gerencia usuários de cliente.
  7. **Papel de plataforma permanece por vínculo** no E1 (papel global = débito **P2**).
  8. **Login global** (sem `company_id`): carregar apenas papéis `PLATFORM_*`, nunca `COMPANY_*`.
  9. **Bypasses que permanecem** (fora de conteúdo): `CompanyServiceImpl` (cadastro — linhas 266/283) e `AuthServiceImpl` (login global — linha 272).
  10. **`@HasPermission` (L1) não concede conteúdo**: os codes `PLATFORM_*` no catálogo servem à **gerência de cadastro**; a autorização de conteúdo é sempre L2 (ACL do nó) filtrada por contexto.
- **Consequências**:
  - (+) Furo cross-tenant 🔴 fechado; suporte sem acesso a dado de cliente; comportamento uniforme (404) e testável; guard central impede regressão por rota nova.
  - (−) **Suporte perde a leitura de conteúdo** (trade-off explícito): investigar incidente passa a exigir vínculo/grant explícito do tenant ou impersonation auditada (futuro, E9+). Roadmap: **impersonation auditada com consentimento + TTL** (fora do escopo do E1).
  - (−) Seed de demo (`V20260911001`) precisa de ajuste: remover o vínculo `COMPANY_ADMIN` do `admin@atlas.local` no tenant cliente `atlas-demo` e criar um admin próprio do tenant de demo (migration idempotente `V20260912008`).
  - (−) Bypasses que "funcionavam" quebram asserções de testes existentes que logavam como `PLATFORM_ADMIN` para acessar nó de tenant → testes passam a esperar 404/negação (BE-21/§11).
- **Alternativas rejeitadas**:
  - **Manter bypass + auditoria (E9)**: rejeitada — E9 não existe; "bypass sem auditoria" é exatamente o risco aceito que este ADR elimina.
  - **Impersonation auditada agora**: rejeitada no E1 (escopo); registrada como evolução E9+ (consentimento + TTL + trilha).
  - **Remover os papéis de plataforma**: rejeitada — perde-se a gerência de cadastro de empresa, que é legítima.
  - **Bloquear por 403 em vez de 404**: rejeitada — 403 confirma a existência do recurso de cliente (anti-IDOR exige 404 uniforme).

---

## 2. Requisitos funcionais

### 2.1 Herdados do `.doc/` (reescritos como requisitos do épico)

| ID | Requisito | MoSCoW | Testável por |
|----|-----------|--------|--------------|
| **RF04** | ACL com 3 sujeitos: `USER` (→ `company_user`), `GROUP` (→ `organization_group`), `EVERYONE` (escopo tenant). Grant sobre qualquer nó (FOLDER/DOCUMENT) | Must | `NodePermissionIT`, unit `NodeGrantServiceImpl` |
| **RF05** | Níveis cumulativos: `1=READ`, `2=WRITE`, `3=DELETE`, `4=MANAGE`; `level` inteiro 1..4 | Must | unit `PermissionLevel` + CHECK da migration |
| **RF06** | Resolução por **maior privilégio**: `effective = max(level)` entre todos os grants aplicáveis (nó + herança) | Must | unit `NodePermissionServiceImpl` (BDD#2) |
| **RF07** | Política **allow-only**: ausência de grant = sem acesso; não existe negação concedida | Must | unit + IT (sem linha = 403) |
| **RF08** | Herança booleana + recálculo/preservação no move (ADR-014) | Must | unit fold + `FolderServiceImpl` move-reset + IT |
| **RF14** | Visibilidade condicional: usuário com apenas READ em documento `DRAFT` → **404 uniforme** (não 403/200) | Must | `DocumentControllerIT` draft+READ |
| **RF32** | Permissão de restore/purge consumida pela lixeira: exige **MANAGE no nó** (E8 consome; E1 fornece o gate) | Must | it do épico E8 + unit `NodePermissionService.require` |
| **RF-SEC-01** | ACL de nó com 4 níveis cumulativos, maior privilégio, allow-only, herança com flag | P0 | RF04–RF08 |
| **RF-SEC-02** | `companyId` verificado em **toda** query de ACL/CRUD | P0 | IT cross-tenant 404 uniforme |
| **RF-SEC-03** | 3 tipos de sujeito (USER/GROUP/EVERYONE escopo company) | P0 | RF04 + teste `EVERYONE` cross-tenant |
| **RF-SEC-04** | break-inheritance exige MANAGE no nó **e** na pasta-mãe + registro de auditoria | P1 | unit + IT `NodePermissionIT` |
| **RF-SEC-05** | recálculo de ACL em transação atômica no move (anti-TOCTOU, lock na subtree) | P0 | unit + IT move concorrente |

### 2.2 Novos (específicos do épico)

| ID | Requisito | MoSCoW | Testável por |
|----|-----------|--------|--------------|
| **RF-E1-01** | **Gestão de papel / L1**: `PUT /internal/company-users/{id}` (`@HasPermission("USER_WRITE")`, campo `roleIds` → `CompanyUserService.update`) permite a `COMPANY_ADMIN` atribuir papéis de tipo **COMPANY** (`COMPANY_ADMIN`/`COMPANY_MEMBER`) a um membership; papéis de tipo **PLATFORM** (`PLATFORM_ADMIN`/`PLATFORM_SUPPORT`) **não** são atribuíveis/removíveis por admin de tenant → rejeição (a role `PLATFORM_*` é imutável por `COMPANY_ADMIN`; DEC-UX-16). `PLATFORM_ADMIN` possui `USER_WRITE` no catálogo (L1) e segue podendo editar papéis. Enforcement L1 real via `PermissionCatalog` (C7) | Must | `PermissionCatalogTest`, `L1EnforcementIT`, `UserRoleModal` |
| **RF-E1-02** | **Projeção `effectivePermission` em listas sem N+1**: listas de folders/documentos retornam `effectivePermission` por item resolvido em **1 SQL por página** (`resolveBatch`) | Must | unit `resolveBatch` + IT (contagem de queries) |
| **RF-E1-03** | **Preservação de acesso no move com aviso e auditoria**: mover pasta exibe aviso de recálculo; grants próprios da subtree são apagados + `inherit=true` + registro `MOVE_RESET` | Must | unit + IT + harness UI |
| **RF-E1-04** | **Pedido de acesso por cópia de mensagem**: em 403 de ACL, UI oferece copiar mensagem pronta ao administrador (sem notificação no MVP) | Should | unit (composable) + harness UI |
| **RF-E1-05** | **Break-inheritance com dupla validação e confirmação**: exige MANAGE no nó e no pai + ≥1 grant próprio + checkbox de reconhecimento | Must | unit + IT + harness UI |
| **RF-SEC-PLAT-01** | **ADR-015**: `PLATFORM_ADMIN` **não** acessa conteúdo de empresa cliente; só gerencia **cadastro de empresa** e opera em `atlas-platform` pelo caminho normal (vínculo + L1 + ACL) | Must | `PlatformAdminContentAccessIT` |
| **RF-SEC-PLAT-02** | **ADR-015**: `PLATFORM_SUPPORT` **não** acessa conteúdo de cliente (não existe `READ` cross-tenant); write também negado por L1 | Must | `PlatformAdminContentAccessIT`, `L1EnforcementIT` |
| **RF-SEC-PLAT-03** | **ADR-015**: acesso a item/empresa de cliente **ou ausência de contexto de empresa** → **404 uniforme** (nunca 403) | Must | `PlatformAdminContentAccessIT`, `TenantContextInterceptorIT` |
| **RF-SEC-PLAT-04** | **ADR-015**: guard central de tenancy — `@TenantScoped` + `TenantContextInterceptor` (após `PermissionInterceptor`); toda rota `/internal/**` é `@TenantScoped` ou está em allowlist explícita; rota nova sem classificação **falha o build** | Must | `TenantScopedRouteSweepIT`, `TenantContextInterceptorIT` |
| **RF-SEC-PLAT-05** | **ADR-015**: `PLATFORM_ADMIN` só atribui o **primeiro `COMPANY_ADMIN`** de empresa sem nenhum admin ativo (onboarding); depois disso não lista/navega/gerencia usuários de cliente | Must | `CompanyUserControllerIT` |
| **RF-SEC-PLAT-06** | **ADR-015**: **login global** (sem `company_id`) carrega **somente papéis `PLATFORM_*`**, nunca `COMPANY_*` | Must | `AuthServiceImplTest.whenGlobalLogin_thenOnlyPlatformRoles` |
| **RF-SEC-PLAT-07** | **ADR-015**: seed de demo sem vínculo `COMPANY_ADMIN` de plataforma no tenant cliente `atlas-demo` + admin próprio do tenant (migration idempotente `V20260912008`) | Must | verificação SQL + `PlatformAdminContentAccessIT` |

> **Nota de revogação (ADR-015, 2026-09-17)**: os requisitos `RF-SEC-PLAT-01..07` **revogam** a cláusula "`PLATFORM_ADMIN` ignora L2; `PLATFORM_SUPPORT` ignora L2 só em READ" do **ADR-012/ADR-013** e a **RN-07** então vigente (§3). A partir desta revisão, `PLATFORM_*` **não** ignora L2 e **não** lê conteúdo de cliente.

### 2.3 BDD vincentes (do `.doc` §11, adaptados)

| # | Given | When | Then |
|---|-------|------|------|
| 1 | Pasta A com grant GROUP G=READ; doc D em A | Move D para B (sem grant próprio) | Resolução de D considera D + ancestrais de B; grants próprios de D apagados; auditoria |
| 2 | U em G1=READ e G2=MANAGE no nó N | U acessa N | Efetivo = MANAGE |
| 3 | Doc D DRAFT; U só READ | `GET /internal/documents/{id}` | 404 uniforme |
| 11 | Doc D do tenant A | Usuário do tenant B consulta D | 404 uniforme |

---

## 3. Regras de negócio (RN)

| ID | Regra |
|----|-------|
| **RN-01** | Níveis **cumulativos 1..4** (`READ<WRITE<DELETE<MANAGE`); comparação `effective >= required` |
| **RN-02** | Resolução = **`max(level)`** entre nó e ancestrais aplicáveis (maior privilégio) |
| **RN-03** | Sem grant aplicável → nível `NULL` → **403** em operação de gate |
| **RN-04** | **Allow-only**: nunca há negação; só allow concede |
| **RN-05** | Herança só quando `inherit_permissions=true`; parada (inclusive) no primeiro ancestral com `false` |
| **RN-06** | `EVERYONE` escopado ao **tenant** (`company_id` da linha); nunca vale cross-tenant |
| **RN-07** | **Isolamento estrito da plataforma (ADR-015, rev. 2026-09-17)**: `PLATFORM_*` **NÃO** ignora L2. Todo acesso a conteúdo é filtrado pelo `company_id` do **contexto**; ausência de contexto de empresa ou empresa diferente → **404 uniforme**. `PLATFORM_ADMIN`/`PLATFORM_SUPPORT` não leem/escrevem conteúdo de cliente; só gerem **cadastro de empresa** (codes `COMPANY_*` do catálogo L1) e operam em `atlas-platform` pelo caminho normal (vínculo + L1 + ACL). Papel de plataforma permanece **por vínculo** (papel global = débito P2). Na própria empresa da plataforma, sem grant → **403** |
| **RN-08** | Ordem de avaliação obrigatória: **load (404 tenancy) → require (403) → RF14 (draft+READ → 404)** |
| **RN-09** | `LAST_MANAGE_REQUIRED`: remover o último MANAGE direto de um nó com `inherit_permissions=false` → **409** |
| **RN-10** | Só grupos **`ACTIVE`** contam na resolução (INACTIVE/BLOCKED ignorados) |
| **RN-11** | Sujeito validado no **mesmo tenant**: `company_user.companyId == ctx.companyId` e `group.companyId == ctx.companyId`; senão 404 uniforme |
| **RN-12** | `resource_type`/`resource_id` determinam o nó; o chamador valida existência+tenancy → nó inexistente/cross-tenant = **404** antes do gate |
| **RN-13** | Igualdade de sujeito: `(resource_type, resource_id, subject_*)` única — PUT é **substituição idempotente** do conjunto próprio do nó |
| **RN-14** | Cap de **200 grants** por PUT → 422 `TOO_MANY_GRANTS` |
| **RN-15** | Break-inheritance exige MANAGE no nó **e** no pai + ≥1 grant próprio (R6 do PROPOSAL) |
| **RN-16** | **`LAST_COMPANY_ADMIN_REQUIRED`**: `PUT /internal/company-users/{id}` **não pode** deixar o tenant sem nenhum `COMPANY_ADMIN` ativo → **409** (hoje `CompanyUserServiceImpl.update:363` faz `deleteByCompanyUserId` + reinsert **sem** guarda → lockout administrativo irreversível no MVP) |
| **RN-17** | **Papel de plataforma não é editável por admin de tenant**: `roleIds` contendo role `RoleType.PLATFORM` em `PUT /internal/company-users/{id}` → **400** (hoje `CompanyUserServiceImpl.resolveCompanyRoles:392-394` já lança `DomainException`; a SPEC fixa o comportamento e o código HTTP) (DEC-UX-16) |
| **RN-18** | **`PUT permissions` (replace-all) serializado**: advisory lock por `(companyId, resourceType, resourceId)` (`pg_advisory_xact_lock`) **ou** `SELECT ... FOR UPDATE` no nó como primeira instrução; violação de `uq_node_grant_*` mapeada para **409** idempotente (nunca 500); `LAST_MANAGE_REQUIRED` **reverificado dentro do lock** |
| **RN-19** | **Listar grants exige MANAGE (L2)**: `GET /.../permissions` com apenas READ → **403**; a "minha permissão efetiva" de não-MANAGE vem do campo `effectivePermission` do DTO do recurso (respeita R2 — sem endpoint dedicado) |
| **RN-20** | **Risco residual aceito**: `subject.company_id == node.company_id` é garantido **somente na aplicação** (FK composta impossível com `resource_id` polimórfico). Mitigação: validação em `GrantRequest`/`NodeGrantServiceImpl` + índice `(company_id, ...)` em toda query |
| **RN-21** | **`maxPageSize = 100`** nas listagens de folders/documents que usam `resolveBatch` (evita IN clause gigante: 50 itens/página × ~21 ancestrais ≈ 1.050 ids; com `size=1000` seriam ~21.000) |

---

## 4. Design do BC

### 4.1 Módulos Maven e pacotes

```
backend/access-control/
├── api/          br.com.fusionlf.ecm.accesscontrol.api
│   ├── domain/       NodeGrant, ResourceType, SubjectType, PermissionLevel, GrantRequest, SubjectRef, GrantView, EffectivePermission, PathNode, NodeSubject, NodeRef
│   ├── service/      NodePermissionService, NodeGrantService
│   ├── events/       NodeGrantsReset, GrantRevokedByMembership
│   ├── exception/    NodeAccessDeniedException, GrantNotFoundException, TooManyGrantsException, LastManageRequiredException, LastCompanyAdminRequiredException
│   └── converter/    NodeGrantConverter
├── impl/         br.com.fusionlf.ecm.accesscontrol.impl
│   ├── entity/       NodeGrantEntity
│   ├── repository/   NodeGrantRepository (AbstractRepository)
│   ├── service/      NodePermissionServiceImpl, NodeGrantServiceImpl
│   ├── resolver/     NodePermissionResolver (puro, sem bypass)
│   ├── seed/         RootGrantSeederImpl
│   └── listener/     MembershipGrantRevocationListener
├── dbupdate/     V20260912001__create_access_control.sql, V20260912006__backfill_root_grants.sql
└── web/internal/ br.com.fusionlf.ecm.accesscontrol.web.internal
    ├── controller/   NodePermissionController (folders), DocumentPermissionController (documents)
    ├── dto/          GrantSaveItemDTO, GrantListResponseDTO, InheritancePatchDTO
    └── mapper/       NodePermissionWebMapper
```

**Matriz de dependências (C7)** — nenhum ciclo:

| Módulo | Depende de | **Não** depende de | Observação |
|--------|------------|--------------------|------------|
| `access-control/api` | `commons/api` | qualquer `impl`, `document` | puro |
| `access-control/impl` | `access-control/api` + `identity/api` + `organization/api` + `company/api` + `commons/impl` | **`document`** | nó chega como `PathNode`/`NodeRef` (parâmetro) |
| `access-control/web/internal` | `access-control/api` | `access-control/impl` (só via service) | controllers ACL |
| **`security/impl`** | `security/api` + `commons/api` | **`access-control/*`** | `PermissionCatalog` vive **aqui** (C7) — evita `security → access-control` |
| **`security/api`** | `commons/api` | qualquer impl | `HasPermission` permanece |

- **`PermissionCatalog` (C7)**: bean Spring em **`security/impl`**, pacote **`br.com.fusionlf.ecm.security.impl.permission`** (`PermissionCatalog.java`, `PermissionCatalogEntry` se necessário). **Justificativa**: o `PermissionInterceptor` (que vive em `security/impl`) precisa do catálogo; colocar o catálogo em `access-control` forçaria `security → access-control` (dependência nova e desnecessária para L1). `HasPermission` **permanece** em `security/api` (`br.com.fusionlf.atlas.ecm.security.api.permission.HasPermission` — quirk de pacote vigente 2026-09-16).
- `impl` ✗ `document`: a subtree/ancestralidade é **montada pelo chamador** (`document/impl` lê `folders.path`/`parent_folder_id`) e entregue como `List<PathNode>`/`Map<UUID, List<PathNode>>`.

### 4.2 Classes, enums e records

| Artefato | Módulo | Notas |
|----------|--------|-------|
| `enum ResourceType { FOLDER, DOCUMENT }` | api | arquivo próprio |
| `enum SubjectType { USER, GROUP, EVERYONE }` | api | arquivo próprio |
| `enum PermissionLevel { READ(1), WRITE(2), DELETE(3), MANAGE(4) }` | api | `int value`; `isAtLeast(PermissionLevel)`; arquivo próprio |
| `record SubjectRef(SubjectType type, UUID companyUserId, UUID groupId)` | api | `ofUser`, `ofGroup`, `everyone()`; invariante exatamente 1 |
| `record GrantRequest(ResourceType resourceType, UUID resourceId, SubjectRef subject, PermissionLevel level)` | api | entrada do PUT |
| `record GrantView(UUID id, SubjectType subjectType, UUID subjectUserId, UUID subjectGroupId, String subjectLabel, PermissionLevel level, UUID grantedBy, Instant createdAt)` | api | saída GET |
| `record EffectivePermission(PermissionLevel level, boolean inherited, UUID sourceResourceId)` | api | `null level` = sem acesso; `sourceResourceId` = nó que originou o nível (C24 — cadeia de ancestrais no `AclPanel`) |
| `record PathNode(UUID id, int depth, boolean inheritPermissions)` | api | **(C6)** nó da cadeia; **quem monta**: `document/impl` lê `folders.path` (ou `parent_folder_id`) + `inherit_permissions` por id; **ordenação**: mais próximo → mais distante |
| `record NodeRef(ResourceType type, UUID id)` | api | identifica nó na resolução em lote |
| `record NodeSubject(UUID companyId, UUID companyUserId, List<UUID> activeGroupIds)` | api | **(C14)** sujeito resolvido **1× por request no chamador** (`document/impl`); sem bean request-scoped, sem `@Cacheable` |
| `class NodeGrant` (domain, extends BaseDomain) | api | espelho rico |
| `NodePermissionService` | api | `require`, `resolve`, `resolveBatch`, `effectiveLevels` |
| `NodeGrantService` | api | `list`, `replace`, `deleteGrant`, `setInheritance`, **`deleteAllForResources`** (C2) |
| `NodeGrantEntity` | impl | `@Table(name="node_grant")`, `@Enumerated(STRING)` |
| `NodeGrantRepository extends AbstractRepository<NodeGrantEntity, UUID>` | impl | JPQL parametrizado |
| `NodePermissionResolver` (puro) | impl | recebe `(companyId, companyUserId, groupIds, nodes, grantRows)`; **sem bypass** |
| `RootGrantSeederImpl` | impl | implementa `RootGrantSeeder` (api) — EVERYONE→READ + COMPANY_ADMIN→MANAGE + fallback criador |
| `MembershipGrantRevocationListener` | impl | consome `MemberRemoved`/`GroupDeleted` (revoga grants em massa de nó e grupos) |
| `PermissionCatalog` | **security/impl** | `br.com.fusionlf.ecm.security.impl.permission` (C7) — code → set de roles |
| `NodeGrantConverter.of()` | api | construtor privado + estático |
| `NodePermissionController` / `DocumentPermissionController` | web | `/internal/folders/{id}/permissions`, `/internal/documents/{id}/permissions` |
| DTOs `GrantSaveItemDTO`, `GrantListResponseDTO`, `InheritancePatchDTO` | web | `@Valid`; grants como lista (substituição) |
| Exceções | api | estendem `BaseException`; `NodeAccessDeniedException` → 403; `LastManageRequiredException`/`TooManyGrantsException` → 409/422 |

### 4.3 DDL conceitual final — `node_grant` (`V20260912001__create_access_control.sql`)

```sql
CREATE TABLE IF NOT EXISTS node_grant (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    resource_type VARCHAR(16) NOT NULL,
    resource_id UUID NOT NULL,
    subject_user_id UUID REFERENCES company_user(id) ON DELETE CASCADE,
    subject_group_id UUID REFERENCES organization_group(id) ON DELETE CASCADE,
    subject_everyone BOOLEAN NOT NULL DEFAULT FALSE,
    level SMALLINT NOT NULL,
    granted_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_node_grant_resource_type CHECK (resource_type IN ('FOLDER','DOCUMENT')),
    CONSTRAINT chk_node_grant_level CHECK (level BETWEEN 1 AND 4),
    CONSTRAINT chk_node_grant_single_subject CHECK (
        (CASE WHEN subject_user_id IS NOT NULL THEN 1 ELSE 0 END)
      + (CASE WHEN subject_group_id IS NOT NULL THEN 1 ELSE 0 END)
      + (CASE WHEN subject_everyone THEN 1 ELSE 0 END) = 1),
    CONSTRAINT chk_node_grant_subject_type CHECK (
        (subject_user_id IS NOT NULL AND subject_group_id IS NULL AND NOT subject_everyone)
     OR (subject_group_id IS NOT NULL AND subject_user_id IS NULL AND NOT subject_everyone)
     OR (subject_everyone AND subject_user_id IS NULL AND subject_group_id IS NULL))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_node_grant_user
    ON node_grant (resource_type, resource_id, subject_user_id) WHERE subject_user_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_node_grant_group
    ON node_grant (resource_type, resource_id, subject_group_id) WHERE subject_group_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_node_grant_everyone
    ON node_grant (resource_type, resource_id) WHERE subject_everyone;
CREATE INDEX IF NOT EXISTS idx_node_grant_lookup ON node_grant (company_id, resource_type, resource_id);
CREATE INDEX IF NOT EXISTS idx_node_grant_group_lookup ON node_grant (company_id, subject_group_id);
CREATE INDEX IF NOT EXISTS idx_node_grant_user_lookup ON node_grant (company_id, subject_user_id);
```

**Decisão C22 — CHECKs mantidos**: manter **ambos** `chk_node_grant_single_subject` **e** `chk_node_grant_subject_type`. Motivo: não são redundantes na mensagem — `single_subject` garante a invariante "exatamente 1 sujeito" (soma = 1) e `subject_type` garante a coerência qualitativa (nenhum cruzamento de coluna com `subject_everyone`). O custo (uma expressão booleana extra por INSERT/UPDATE) é desprezível; o benefício é mensagem de erro/index mais precisa e defesa em profundidade. Persistir ambos é decisão **explícita** (não manter por inércia).

### 4.4 `V20260912002__inherit_permissions.sql` (módulo `document`)

```sql
ALTER TABLE folders   ADD COLUMN IF NOT EXISTS inherit_permissions BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE documents ADD COLUMN IF NOT EXISTS inherit_permissions BOOLEAN NOT NULL DEFAULT TRUE;
```

> `FolderEntity`/`DocumentEntity` ganham `@Column(name="inherit_permissions", nullable=false)`; `SchemaAlignmentTest` pinna as 2 colunas.

### 4.5 Extensão de `CompanyContext` (`commons/impl`)

- Novo ThreadLocal `CURRENT_COMPANY_USER_ID`. `set(companyId, userId, companyUserId, roles)` (sobrecarga retrocompatível com o `set` atual de 3 args) + `getCurrentCompanyUserId()` + `clear()`.
- `CompanyContextFilter` passa a extrair `company_user_id` do principal (`AuthenticatedPrincipal.getCompanyUserId()`), **já populado** em `JwtAuthenticationFilter.java:46` — D4/D5 do architect confirmam que o claim existe; só não era guardado no contexto.

### 4.6 `organization/api` — extensões

- **`GroupMembershipQuery`** (interface, `organization/api/service`): `List<UUID> findActiveGroupIds(companyUserId)` / `boolean isMember(companyUserId, groupId)` — somente grupos `status='ACTIVE'`. Implementação em `organization/impl`. Consumida por `access-control/impl` (resolver de grupos do sujeito).
- **Evento `GroupDeleted`** (novo, `organization/api/events`): `{eventId, v:1, companyId, groupId, by, at}` + `idempotencyKey {groupId}:deleted:v1`; **publicar** em `GroupServiceImpl.delete` (hoje não publica — D3).

### 4.7 Assinaturas dos serviços

```java
public interface NodePermissionService {
    EffectivePermission resolve(NodeSubject subject, ResourceType type, UUID resourceId,
                                List<PathNode> ancestors);       // sem bypass; activeGroupIds já resolvido 1×/request
    void require(NodeSubject subject, ResourceType type, UUID resourceId,
                 List<PathNode> ancestors, PermissionLevel minimum); // 403 se < mínimo
    Map<UUID, EffectivePermission> resolveBatch(NodeSubject subject, ResourceType type,
                 List<NodeRef> nodes, Map<UUID, List<PathNode>> ancestorsByNode,
                 int pageSize); // 1 SQL/página; pageSize ≤ 100 (RN-21/S2)
    Map<UUID, PermissionLevel> effectiveLevels(NodeSubject subject, ResourceType type, List<NodeRef> nodes);
}
public interface NodeGrantService {
    List<GrantView> list(UUID companyId, ResourceType type, UUID resourceId, UUID actor);
    List<GrantView> replace(UUID companyId, ResourceType type, UUID resourceId, List<GrantRequest> grants, UUID actor); // advisory lock (RN-18)
    void deleteGrant(UUID companyId, ResourceType type, UUID resourceId, UUID grantId, UUID actor);
    void setInheritance(UUID companyId, ResourceType type, UUID resourceId, boolean inherit, UUID actor);
    void deleteAllForResources(UUID companyId, ResourceType type, Collection<UUID> resourceIds); // C2 (NodeResourceType == ResourceType)
}
public interface RootGrantSeeder { void seedRoot(UUID companyId, UUID rootFolderId, UUID creatorCompanyUserId); }
```

> **`NodeSubject` (C14)**: montado **no chamador** (`document/impl`) **1× por request** — `companyId`, `companyUserId`, `activeGroupIds` (query única via `GroupMembershipQuery`). Sem bean `request-scoped`, sem `@Cacheable`; a query extra por request é **explicitamente aceita** no MVP.
>
> **`PathNode` (C6)**: `record PathNode(UUID id, int depth, boolean inheritPermissions)` — `document/impl` monta lendo `folders.path` (`V20260910005`) + `inherit_permissions` por id; lista ordenada **mais próximo → mais distante** (a raiz é o último elemento). `resolve`/`require` recebem a lista já ordenada; o fold para no primeiro ancestral com `inherit_permissions=false` (inclusive).

### 4.8 Event Registry (C8)

| Evento | Produtor (módulo) | Consumidor | Payload | `idempotencyKey` |
|--------|-------------------|------------|---------|------------------|
| **`GroupDeleted`** (novo) | `organization/api` — publicar em `GroupServiceImpl.delete` (hoje só `log`, `GroupServiceImpl.java:226-246`) | `access-control/impl` `MembershipGrantRevocationListener` | `{eventId, version=1, companyId, groupId, by, at}` | `{groupId}:deleted:v1` |
| `MemberRemoved` (existente) | `organization/api` — **`GroupMemberServiceImpl`** (hoje `GroupMemberServiceImpl.java:120`; **não** `GroupServiceImpl`) | `MembershipGrantRevocationListener` (o grant **do grupo** deixa de ser efetivo; **grants diretos do `companyUserId` são preservados**) | `{eventId, version=1, companyId, groupId, companyUserId, by, at}` | `{groupId}:{companyUserId}:removed:v1` |
| `MemberAdded` (existente) | `organization/api` — **`GroupMemberServiceImpl`** | **auditoria** (E9) + futuro cache de grupos | `{eventId, version=1, companyId, groupId, companyUserId, by, at}` | `{groupId}:{companyUserId}:added:v1` |
| **`NodeGrantsReset`** (novo) | `access-control/impl` — `NodeGrantServiceImpl.deleteAllForResources` chamado por `FolderServiceImpl.doMove` (e pelo purge do E8) | auditoria E9 + `search`/`trash` (futuro) | `{eventId, version=1, companyId, resourceType ∈ {FOLDER,DOCUMENT}, resourceIds: [UUID], actor: UUID (app_user), action: "MOVE_RESET", at}` | `{companyId}:grants-reset:{resourceType}:{hash ordenado dos resourceIds}` |
| `FolderMoved` (existente) | `document/api` — `FolderServiceImpl.doMove` | auditoria / `search` (futuro) | `{folderId, companyId, oldParentId, newParentId, oldPath, newPath, by, at}` | `folder:{folderId}:move:{at}` |

> `NodeGrantsReset` é publicado **após o commit** (ou via outbox) e é **idempotente** por `idempotencyKey` — consumidor pode receber 2× sem efeito. `resourceIds` são os ids da subtree afetada (folders + documents) já apagados.

### 4.9 ERD mínimo — `node_grant` (C9)

```mermaid
erDiagram
    company ||--o{ node_grant : "company_id (FK, ON DELETE CASCADE)"
    company_user ||--o{ node_grant : "subject_user_id (FK, ON DELETE CASCADE)"
    organization_group ||--o{ node_grant : "subject_group_id (FK, ON DELETE CASCADE)"
    app_user ||--o{ node_grant : "granted_by (FK, ON DELETE SET NULL)"

    node_grant {
        uuid id PK
        uuid company_id FK
        varchar resource_type
        uuid resource_id
        uuid subject_user_id FK
        uuid subject_group_id FK
        boolean subject_everyone
        smallint level
        uuid granted_by FK
        timestamptz created_at
        timestamptz updated_at
    }

    %% FRONTEIRA DE BC (sem FK — resource_id polimórfico lógico):
    %% resource_id --> folders.id      quando resource_type = 'FOLDER'
    %% resource_id --> documents.id    quando resource_type = 'DOCUMENT'
    %% Ambos vivem em document/*; access-control/impl NAO importa document.
```

> Arestas para `folders`/`documents` são **lógicas** (sem constraint) — a validação de existência e tenancy é do chamador (`document`) antes do gate (RN-12/R10). Fronteira anotada para deixar explícito o corte de BC.

> **ADR-015 (rev. 2026-09-17)**: **não existe bypass de plataforma** em `NodePermissionServiceImpl` nem no `NodePermissionResolver` puro. A resolução/`require` recebe o `companyId` do contexto e o filtro de empresa é **obrigatório** em toda query (RN-07/RN-12); ausência de contexto → **404** pelo `TenantContextInterceptor` antes do gate. O resolver permanece puro (sem ThreadLocal).

---

## 5. SQL de resolução (1 query) e fold de herança

### 5.1 Query de resolução (C1)

```sql
SELECT g.resource_type, g.resource_id, MAX(g.level) AS effective_level
FROM node_grant g
WHERE g.company_id = :companyId
  AND g.resource_id IN (:allNodeIds)
  AND (
        g.subject_everyone = TRUE
     OR g.subject_user_id = :companyUserId
     OR g.subject_group_id IN (:activeGroupIds)
      )
GROUP BY g.resource_type, g.resource_id;
```

- **`:allNodeIds` (C1)** = `distinct(folderIdsDaPágina ∪ ancestorIds ∪ documentIdsDaPágina)` — **um único IN** cobre os N nós da página (folders + documents) e seus ancestrais. A montagem acontece **1× por página** no chamador (`document/impl`) e é documentada no §8. Esta é a correção do G-01: o SQL anterior usava `:documentId` singular e não resolvia N nós.
- **`GROUP BY g.resource_type, g.resource_id` (C1)** — evita colisão de UUID entre tipos: um folder e um documento podem teoricamente compartilhar o mesmo UUID; agrupar só por `resource_id` misturaria níveis.
- **`:activeGroupIds` (C14)** = grupos `ACTIVE` do `companyUserId`, resolvidos **1× por request** no `NodeSubject` montado pelo chamador (`document/impl`) via `GroupMembershipQuery.findActiveGroupIds`. Sem bean request-scoped, sem `@Cacheable`; a query extra por request é explicitamente aceita. Lista vazia é válida (`IN ()` expandido pelo provider; usar `IN (:activeGroupIds)` e nunca interpolar string).
- **Fold de herança**: para cada `(resource_type, resource_id)` com nível, montar `own`/`ancestors`; se `node.inherit_permissions=false` → efetivo = `own`; senão subir a cadeia do **mais próximo ao mais distante**, acumulando `max`, **parando inclusive** no primeiro ancestral com `inherit_permissions=false`. `inherited=true` quando o vencedor não é o próprio nó.
- **Sem N+1**: `resolveBatch` = **1 query** por página (todos os ids de todos os nós da página em `:allNodeIds`). `pageSize ≤ 100` (RN-21/S2).

### 5.2 Subtree de documentos no move (C15)

`documents` **não têm `path`** — só `parent_folder_id` (`V20260910006`). A subtree movida é obtida por **recursive CTE sobre `folders.parent_id`** a partir da pasta movida, seguida do `IN` dos documentos:

```sql
WITH RECURSIVE folder_subtree AS (
    SELECT f.id, f.path FROM folders f
     WHERE f.company_id = :companyId AND f.id = :movedFolderId
    UNION ALL
    SELECT f.id, f.path FROM folders f
     JOIN folder_subtree fs ON f.parent_id = fs.id
     WHERE f.company_id = :companyId
)
SELECT fs.id AS folder_id,
       (SELECT array_agg(d.id) FROM documents d
         WHERE d.company_id = :companyId AND d.parent_folder_id = fs.id) AS document_ids
FROM folder_subtree fs;
```

**Escolha justificada**: recursão sobre `folders.parent_id` (a alternativa "listar docs com `parent_folder_id IN (ids)`" só funciona **depois** de a subtree de folders ser conhecida — exige a mesma recursão). Usar `folders.path LIKE :prefix || '%'` seria mais rápido, mas depende do prefixo já recomputado; a recursão por `parent_id` é independente de `path` e correta mesmo se o `path` estiver sendo atualizado na mesma transação. `folderIds` + `documentIds` resultantes alimentam `deleteAllForResources` (C2) e o evento `NodeGrantsReset` (C8).

---

## 6. Contratos de API

Base: `/internal/folders/{id}/permissions` e `/internal/documents/{id}/permissions` (paths reais, **sem `/v1`** — R1/D1). Auth: `Bearer` JWT; tenant via `CompanyContext`. `PUT` = **substituição idempotente** do conjunto próprio do nó.

| # | Método & Path | `@HasPermission` (L1) | L2 | 2xx | Erros |
|---|---------------|----------------------|----|-----|-------|
| P1 | `GET /internal/folders/{id}/permissions` | `FOLDER_READ` | **MANAGE** | 200 `GrantListResponseDTO` | 401/403, 404 (node/tenant), **403 (sem MANAGE L2)** |
| P2 | `PUT /internal/folders/{id}/permissions` | `FOLDER_WRITE` | MANAGE | 200 `GrantListResponseDTO` | 400 validation, 401/403, 404, 422 `TOO_MANY_GRANTS`, 409 `LAST_MANAGE_REQUIRED`, **409 idempotente (concorrência)** |
| P3 | `PUT /internal/folders/{id}/permissions/inheritance` `{inherit}` | `FOLDER_WRITE` | MANAGE | 200 `GrantListResponseDTO` | 401/403, 404, 409 `LAST_MANAGE_REQUIRED`, 422 sem grant próprio |
| P4 | `DELETE /internal/folders/{id}/permissions/{grantId}` | `FOLDER_WRITE` | MANAGE | 204 | 401/403, 404 `GRANT_NOT_FOUND`, 409 `LAST_MANAGE_REQUIRED` |
| P5 | `GET /internal/documents/{id}/permissions` | `DOCUMENT_READ` | **MANAGE** | 200 `GrantListResponseDTO` | 401/403, 404, **403 (sem MANAGE L2)** |
| P6 | `PUT /internal/documents/{id}/permissions` | `DOCUMENT_WRITE` | MANAGE | 200 `GrantListResponseDTO` | igual P2 |
| P7 | `PUT /internal/documents/{id}/permissions/inheritance` `{inherit}` | `DOCUMENT_WRITE` | MANAGE | 200 `GrantListResponseDTO` | igual P3 |
| P8 | `DELETE /internal/documents/{id}/permissions/{grantId}` | `DOCUMENT_WRITE` | MANAGE | 204 | igual P4 |

**C5 — `GET permissions` exige MANAGE (não READ)**: um usuário com apenas READ **não** recebe lista vazia — recebe **403** (L2). A "minha permissão efetiva" para não-MANAGE vem do campo `effectivePermission` do DTO do recurso (R2; §8), sem endpoint dedicado. **S9**: `subjectLabel`/`subjectUserId`/`subjectGroupId` só são retornados **com MANAGE** — coerente com C5.

**S2/RN-21 — `maxPageSize = 100`**: as listagens de folders/documents que usam `resolveBatch` capam `size` em **100** (hoje `CompanyUserController.filter` já usa `Math.min(..., 100)` como precedente). Evita IN clause gigante (100 itens × ~21 ancestrais ≈ 2.100 ids).

**S3 — log estruturado obrigatório** em toda mutação de grant (`PUT permissions`, `DELETE grant`, `setInheritance`, break-inheritance):
```
acl_action={PUT_GRANTS|DELETE_GRANT|SET_INHERITANCE|BREAK_INHERITANCE}
actorCompanyId={} actorCompanyUserId={} resourceType={} resourceId={} action={}
```
(o E9 substitui por tabela de auditoria). **Nunca** logar tokens/senhas; PII mascarada.

**S5/RN-18/C13 — `PUT permissions` idempotente e serializado**: substituição **transacional** do conjunto próprio do nó; dois PUTs simultâneos → último writer vence, **sem corrupção parcial**. Serialização por `pg_advisory_xact_lock(hashtext(companyId || ':' || resourceType || ':' || resourceId))` **ou** `SELECT ... FOR UPDATE` no nó; colisão de `uq_node_grant_*` → **409** idempotente (nunca 500); `LAST_MANAGE_REQUIRED` **reverificado dentro do lock**.

### 6.1 Gestão de papéis do membership (C4) — contrato existente

| Aspecto | Detalhe (código real 2026-09-16) |
|---------|----------------------------------|
| Endpoint canônico | **`PUT /internal/company-users/{id}`** — `CompanyUserController.update` (`CompanyUserController.java`) |
| L1 | `@HasPermission("USER_WRITE")` |
| Campo de papéis | `roleIds: List<String>` (`CompanyUserUpdateDTO`) → `CompanyUserService.update(id, name, roleIds)` |
| Implementação | `CompanyUserServiceImpl.update:340-380` — `deleteByCompanyUserId` + reinsert |
| Equivalente em `users` | `PUT /internal/users/{id}` (`UserController.update`, `@HasPermission("USER_WRITE")`) atualiza **nome/username** (`UserUpdateDTO`) — **não** gerencia papéis de membership. **Canônico para papéis = `/internal/company-users/{id}`** |
| **RN-16 (novo)** | Se a operação deixaria o tenant **sem nenhum `COMPANY_ADMIN` ativo** → **409 `LAST_COMPANY_ADMIN_REQUIRED`** (guarda obrigatória **antes** do `deleteByCompanyUserId`, dentro da transação) |
| **RN-17 (existente, fixado)** | `roleIds` com role `RoleType.PLATFORM` → **400** (`resolveCompanyRoles:392-394` já lança `DomainException`); papel de plataforma **não** é editável por admin de tenant (DEC-UX-16) |
| Estados | `ACTIVE` conta para a guarda; `INACTIVE`/`BLOCKED`/`REMOVED` **não** contam como admin ativo |
| IT obrigatório | `CompanyUserControllerIT` (migrado para `@SpringBootTest` em F0): remover/alterar o **último** `COMPANY_ADMIN` → 409; tentar atribuir `PLATFORM_ADMIN` → 400 |

### Payloads de exemplo

`GET /internal/folders/{id}/permissions` → 200:
```json
{
  "resourceType": "FOLDER", "resourceId": "…", "inheritPermissions": true,
  "grants": [
    { "id": "…", "subjectType": "USER", "subjectUserId": "…", "subjectLabel": "Maria Silva", "level": "MANAGE", "grantedBy": "…", "createdAt": "2026-09-16T12:00:00Z" },
    { "id": "…", "subjectType": "GROUP", "subjectGroupId": "…", "subjectLabel": "Financeiro", "level": "READ", "grantedBy": "…", "createdAt": "…" },
    { "id": "…", "subjectType": "EVERYONE", "subjectLabel": "Todos", "level": "READ", "grantedBy": null, "createdAt": "…" }
  ]
}
```

`PUT /internal/folders/{id}/permissions` (body):
```json
{ "grants": [
  { "subjectType": "USER", "subjectUserId": "…", "level": "MANAGE" },
  { "subjectType": "EVERYONE", "level": "READ" }
] }
```
→ 200 com o estado final; lista vazia `{"grants":[]}` remove todos os grants próprios (422 `LAST_MANAGE_REQUIRED` quando nó `inherit=false` ficaria sem MANAGE).

`PUT /internal/folders/{id}/permissions/inheritance` → `{ "inherit": false }` → 200; valida MANAGE no nó **e** no pai, exige ≥1 grant próprio.

`DELETE /internal/folders/{id}/permissions/{grantId}` → 204; 404 se grant não pertence ao nó; 409 se seria o último MANAGE em nó `inherit=false`.

### DTOs

```java
record GrantSaveItemDTO(@NotNull SubjectType subjectType, UUID subjectUserId, UUID subjectGroupId,
                        @NotNull PermissionLevel level) {
    // C21: valida coerência sujeito↔tipo↔nível ANTES do banco (400/406, nunca 500 do CHECK)
    @AssertTrue(message = "subjectType must match exactly one of subjectUserId/subjectGroupId/EVERYONE")
    public boolean isSubjectConsistent() {
        if (subjectType == null) return true; // @NotNull cobre
        return switch (subjectType) {
            case USER    -> subjectUserId != null && subjectGroupId == null;
            case GROUP   -> subjectGroupId != null && subjectUserId == null;
            case EVERYONE -> subjectUserId == null && subjectGroupId == null;
        };
    }
}
record GrantSaveRequestDTO(@NotNull @Size(max = 200) List<@Valid GrantSaveItemDTO> grants) {}
record InheritancePatchDTO(@NotNull Boolean inherit) {}
record GrantViewDTO(UUID id, SubjectType subjectType, UUID subjectUserId, UUID subjectGroupId,
                    String subjectLabel, PermissionLevel level, UUID grantedBy, Instant createdAt) {}
record GrantListResponseDTO(ResourceType resourceType, UUID resourceId, boolean inheritPermissions,
                            List<GrantViewDTO> grants) {}
```

> **C21**: a validação Bean é a primeira barreira (400/406); os dois CHECKs do banco (`chk_node_grant_single_subject`, `chk_node_grant_subject_type`) permanecem como defesa em profundidade (C22) e nunca devem ser a mensagem vista pelo cliente.

### Error codes novos

| Code | HTTP | Quando |
|------|------|--------|
| `NODE_ACCESS_DENIED` | 403 | nível efetivo < requerido (corpo uniforme, sem revelar existência) — inclui **GET permissions sem MANAGE (C5)** |
| `GRANT_NOT_FOUND` | 404 | grantId não pertence ao nó/tenant |
| `TOO_MANY_GRANTS` | 422 | > 200 grants no PUT |
| `LAST_MANAGE_REQUIRED` | 409 | remover último MANAGE em nó `inherit=false` |
| **`LAST_COMPANY_ADMIN_REQUIRED`** | **409** | **C4/RN-16**: `PUT /internal/company-users/{id}` deixaria o tenant sem `COMPANY_ADMIN` ativo |
| `INHERITANCE_REQUIRES_MANAGE_BOTH` | 403 | break sem MANAGE no nó ou no pai |
| `INHERITANCE_REQUIRES_OWN_GRANT` | 422 | break sem grant próprio (anti-nó-órfão) |

---

## 7. Enforcement L1 — `PermissionCatalog`

- **Fontes de role**: `AuthenticatedPrincipal.getRoles()` / `CompanyContext.getCurrentRoles()` (já populados pelo `JwtAuthenticationFilter` + `CompanyContextFilter`).
- **Onde validar**: `PermissionInterceptor.preHandle` (após `required != null`), comparando `required.value()` contra o conjunto de roles do principal via `PermissionCatalog` (`security/impl`, pacote `br.com.fusionlf.ecm.security.impl.permission`, C7). Sem `HandlerMethod` → pass-through; `OPTIONS` → pass-through; endpoints públicos (login, registrations, accept, actuator) não têm `@HasPermission` → intocados.
- **Comportamento de falha (S4/RNF-SEC-E1-01)**: sem interseção role×code → **403 uniforme** (mesmo corpo JSON atual); **code desconhecido no catálogo → fail-closed** (nega + `log.error`). **Não existe bypass por exceção nem por propriedade de configuração** — se o code não é catalogado, a resposta é sempre 403.
- **Sem L1**: a requisição chega ao controller (nenhuma mudança de fluxo além do gate).

### 7.1 Tabela completa dos 25 codes × 4 roles

> `✅` concedido · `❌` negado · **`A:❌ / B:✅`** = concessão em **2 estágios** (R6/R7). **Estágio A (Release A/L1)**: `COMPANY_MEMBER` recebe **somente os `*_READ`**. **Estágio B (Release B/L2)**: `FOLDER_WRITE`, `FOLDER_MOVE` e `DOCUMENT_WRITE` são liberados **junto com a ativação do L2** — nunca antes. Motivo: eliminar a janela em que qualquer membro autenticado escreveria em qualquer nó (a matriz tem 2 estágios; não existe estado intermediário com escrita sem gate).
>
> **Ratificado em 2026-09-16** (R6 + R7) — ver §15.

| # | Code | PLATFORM_ADMIN | PLATFORM_SUPPORT | COMPANY_ADMIN | COMPANY_MEMBER | Endpoints |
|---|------|:--:|:--:|:--:|:--:|-----------|
| 1 | `COMPANY_READ` | ✅ | ✅ | ✅ | ✅ | `GET /internal/companies/**` |
| 2 | `COMPANY_WRITE` | ✅ | ❌ | ✅ | ❌ | `POST/PUT /internal/companies` |
| 3 | `COMPANY_SUSPEND` | ✅ | ❌ | ❌ | ❌ | `PATCH /internal/companies/{id}/status` |
| 4 | `USER_READ` | ✅ | ✅ | ✅ | ✅ | `GET /internal/users/**`, `/internal/company-users/**` |
| 5 | `USER_WRITE` | ✅ | ❌ | ✅ | ❌ | `POST/PUT /internal/users`, `company-users` |
| 6 | `USER_BLOCK` | ✅ | ❌ | ✅ | ❌ | `POST /internal/users/{id}/block*`, company-users block |
| 7 | `USER_INVITE` | ✅ | ❌ | ✅ | ❌ | `POST /internal/company-users/invite` |
| 8 | `GROUP_READ` | ✅ | ✅ | ✅ | ✅ | `GET /internal/groups/**` |
| 9 | `GROUP_WRITE` | ✅ | ❌ | ✅ | ❌ | `POST/PUT /internal/groups` |
| 10 | `GROUP_DELETE` | ✅ | ❌ | ✅ | ❌ | `DELETE /internal/groups/{id}` |
| 11 | `GROUP_BLOCK` | ✅ | ❌ | ✅ | ❌ | `PATCH /internal/groups/{id}/status` |
| 12 | `GROUP_MANAGE_MEMBERS` | ✅ | ❌ | ✅ | ❌ | `POST/DELETE /internal/groups/{id}/members` |
| 13 | `FOLDER_READ` | ✅ | ✅ | ✅ | ✅ | `GET /internal/folders/**` |
| 14 | `FOLDER_WRITE` | ✅ | ❌ | ✅ | A:❌ / B:✅ | `POST/PUT /internal/folders` |
| 15 | `FOLDER_MOVE` | ✅ | ❌ | ✅ | A:❌ / B:✅ | `POST /internal/folders/{id}/move` |
| 16 | `FOLDER_DELETE` | ✅ | ❌ | ✅ | ❌ | `DELETE /internal/folders/{id}` |
| 17 | `DOCUMENT_READ` | ✅ | ✅ | ✅ | ✅ | `GET /internal/documents/**` |
| 18 | `DOCUMENT_WRITE` | ✅ | ❌ | ✅ | A:❌ / B:✅ | `POST/PUT /internal/documents`, versions |
| 19 | `DOCUMENT_DELETE` | ✅ | ❌ | ✅ | ❌ | `DELETE /internal/documents/{id}` |
| 20 | `DOCUMENT_PUBLISH` | ✅ | ❌ | ✅ | ❌ | `PATCH /internal/documents/{id}/status` |
| 21 | `DOCUMENT_VERSION_RESTORE` | ✅ | ❌ | ✅ | ❌ | `POST /internal/documents/{id}/versions/{v}/restore` |
| 22 | `TYPE_READ` | ✅ | ✅ | ✅ | ✅ | `GET /internal/types/**` |
| 23 | `TYPE_WRITE` | ✅ | ❌ | ✅ | ❌ | `POST/PUT /internal/types` |
| 24 | `TYPE_BLOCK` | ✅ | ❌ | ✅ | ❌ | `PATCH /internal/types/{id}/status` |
| 25 | `TYPE_DELETE` | ✅ | ❌ | ✅ | ❌ | `DELETE /internal/types/{id}` |

> **Nota de rollout (ADR-013) — ratificada (R6/R7)**: a **matriz de L1 tem 2 estágios**.
> - **Estágio A (Release A — L1 ligado, L2 desligado)**: `COMPANY_MEMBER` = `COMPANY_READ`, `USER_READ`, `GROUP_READ`, `FOLDER_READ`, `DOCUMENT_READ`, `TYPE_READ` (somente leitura). `FOLDER_WRITE`/`FOLDER_MOVE`/`DOCUMENT_WRITE` **negados** (`❌`) — sem L2 não há gate de nó; conceder escrita aqui criaria escrita global.
> - **Estágio B (Release B — L2 ligado atrás de `atlas.acl.enforcement.enabled=true`)**: `FOLDER_WRITE`/`FOLDER_MOVE`/`DOCUMENT_WRITE` passam a `✅` **no mesmo deploy** que liga o gate de nó (`require` no `document`). O gate real dessas operações é o L2 (WRITE/MANAGE no nó) — a concessão de L1 é apenas o pré-requisito coarse-grained.
> - `PLATFORM_ADMIN`/`COMPANY_ADMIN` seguem `✅` nos 3 codes em ambos os estágios; `PLATFORM_SUPPORT` segue `❌` (write) em ambos.
> - **Sem estado intermediário com escrita sem gate** — é exatamente essa regra que dá o critério de saída do Release A.
>
> **S8 — semântica de "PLATFORM read-only" (correção da contradição)**: a expressão **não** significa que `PLATFORM_ADMIN` é read-only. Significa que **`COMPANY_ADMIN` não pode atribuir/remover papéis de tipo `PLATFORM`** (DEC-UX-16) — a role `PLATFORM_*` é imutável a partir do tenant. `PLATFORM_ADMIN` **possui** `USER_WRITE` no catálogo (linha 5 ✅) e segue podendo editar papéis; a restrição é sobre o **tipo de papel editável por admin de tenant**, não sobre quem tem `USER_WRITE`.

> **P8 — L1 de plataforma NÃO concede conteúdo (ADR-015, rev. 2026-09-17)**: os codes de plataforma no catálogo acima continuam existindo para a **gerência de cadastro** (`COMPANY_*`) e para a operação na **empresa da plataforma** (`atlas-platform`) pelo caminho normal. Eles **não** concedem leitura/escrita de conteúdo de **empresa cliente**: a autorização de conteúdo é sempre **L2 (ACL do nó)** com filtro obrigatório de `company_id` do contexto (RN-07/RN-12). Um `PLATFORM_ADMIN` com `FOLDER_READ` no catálogo continua recebendo **404** ao tentar um nó de cliente sem contexto/grant. Os codes de escrita de conteúdo (`FOLDER_WRITE`/`DOCUMENT_WRITE` etc.) permanecem no catálogo por simetria de role, mas o gate efetivo é o L2 + tenancy.

### 7.2 Matriz de avaliação efetiva (L1 × L2)

| Operação | L1 | L2 | `PLATFORM_*` em conteúdo de cliente (ADR-015) |
|----------|----|----|-----------------------------------------------|
| Ler nó | `*_READ` | READ | `PLATFORM_ADMIN`/`PLATFORM_SUPPORT`: **negado** — sem contexto/grant → **404 uniforme** |
| Criar/editar nó | `*_WRITE` | WRITE (ou MANAGE para ACL) | **negado** (404); na empresa da plataforma, ACL normal (403 sem grant) |
| Mover/selecionar | `FOLDER_MOVE`/`*_WRITE` | WRITE no nó **e** no destino | **negado** (404) |
| Excluir | `*_DELETE` | DELETE | **negado** (404) |
| Gerir grants/herança | `*_WRITE` | MANAGE | **negado** (404) |
| Restore/purge (E8) | `DOCUMENT_DELETE` | MANAGE | **negado** (404) |

> **Sem coluna de bypass (ADR-015)**: a antiga coluna "Bypass" foi **removida**. `PLATFORM_*` não ignora L2 em nenhuma operação de conteúdo. `PLATFORM_ADMIN` continua com os codes de **cadastro** (`COMPANY_READ`/`COMPANY_WRITE`/`COMPANY_SUSPEND`) e opera em `atlas-platform` pelo caminho normal (vínculo + L1 + ACL).

---

## 8. Integração com `document`

| Ponto | Onde | Comportamento |
|-------|------|---------------|
| `require` | `FolderServiceImpl` (findById, filter, children, tree, breadcrumb, documentsInFolder, rename, move, delete), `DocumentServiceImpl` (findById, filter, update, delete, changeStatus, download), `DocumentVersionServiceImpl` (createVersion, listVersions, findVersion, restore, openContent) | ordem **RN-08**: load **com `companyId`** (404 tenancy) → `require(minLevel)` (403). Recebe `NodeSubject` (C14) + `List<PathNode>` (C6). **Sem ramo de bypass de plataforma (ADR-015/RN-07)** — o load filtra sempre pela empresa do contexto; ausência de contexto → 404 pelo `TenantContextInterceptor` antes do `require` |
| **Montagem do batch (C1)** | `FolderServiceImpl.filter` / `DocumentServiceImpl.filter` | **1× por página**: coletar `folderIdsDaPágina`, `documentIdsDaPágina`, expandir `ancestorIds` (de `folders.path`) e montar `:allNodeIds = distinct(∪)`; montar `Map<UUID, List<PathNode>> ancestorsByNode`; `activeGroupIds` 1× no `NodeSubject` (C14). Nada disso é feito por item |
| Auto-grant do criador | `FolderServiceImpl.create` / `DocumentServiceImpl.create` | concede `MANAGE` ao `companyUserId` do criador no nó recém-criado (mesma transação) |
| `effectiveBatch` | listagens de folders/documentos | `effectivePermission` no DTO; 1 SQL/página; itens sem READ **filtrados** da resposta; `size ≤ 100` (RN-21/S2) |
| `effectivePermission` **(C18)** | `FolderResponseDTO`, `DocumentResponseDTO`, `DocumentSummaryDTO` | novo campo `PermissionLevel` com **`@JsonInclude(JsonInclude.Include.NON_NULL)`** (aplicar no `@JsonInclude` do DTO ou no campo). Semântica: **ausente ⇒ item não deve ser exibido (sem READ)**; nos DTOs de **lista** o item sem READ é **filtrado** antes de montar a resposta, então para todo item **retornado** o campo é **sempre presente** |
| Move-reset **(C2/C3/C15)** | `FolderServiceImpl.doMove` | ordem vinculante: `lockForUpdate(nó)` → recompute path → **`SELECT ... FOR UPDATE` (ou `pg_advisory_xact_lock`) da subtree** → `NodeGrantService.deleteAllForResources(companyId, FOLDER, folderIds)` + `(..., DOCUMENT, documentIds)` (subtree via recursive CTE, §5.2) → `inherit=true` em cada nó → publica `NodeGrantsReset` + `FolderMoved` + log `MOVE_RESET` (mesma transação). Falha de lock após 3 retries → comportamento atual do `move` |
| RF14 | `DocumentServiceImpl.findById`/`download` | se status `DRAFT` e usuário só tem READ → **404 uniforme** |
| Flag L2 | `NodePermissionServiceImpl.require` | `atlas.acl.enforcement.enabled=false` → no-op (L2 desligado no Release A); ligado (Release B) → gate ativo **sem** bypass de plataforma (ADR-015) |
| **Guard central (ADR-015)** | `TenantContextInterceptor` (security/impl) após `PermissionInterceptor` | Rota `@TenantScoped` sem `companyId` no contexto → **404 uniforme** (`return false`); `TenantScopedRouteSweepIT` garante a classificação de toda rota `/internal/**` |

> **C20 — limitação conhecida de `totalElements`**: ao filtrar itens sem READ, `Page.totalElements` fica **estimado** (pode incluir itens filtrados). **Aceito no aceite do MVP Release B** ("paginação pode variar; aceito no MVP"); corrigir com projeção SQL no Release B **se** o produto priorizar. Documentado como decisão de aceite, não como débito aberto.
>
> **S3 — log estruturado**: as mutações de grant feitas por `document/impl` (via `NodeGrantService`) herdam o log do §6; o `doMove` emite `MOVE_RESET` adicionalmente.

---

## 9. Frontend

| Componente | Local | Especificação |
|------------|-------|---------------|
| `AclPanel` | drawer (`Sheet` direita) | lista grants do nó; agrupado por sujeito; nível em badge; add/remove; toggle de herança; estados loading/empty/error; em **375px** limita a 5 grants + "ver todos" e formulário em **bottom sheet** (DEC-UX-01/21). **(C5)** só é acessível com **MANAGE** — READ recebe 403 do endpoint de lista; exibe a permissão efetiva do item via `effectivePermission`. **(C24)** exibe a **cadeia de ancestrais** usando `sourceResourceId` de `EffectivePermission` (nó que originou o nível) |
| `UserRoleModal` | `/users` — coluna "Papel" + ação "Gerenciar papel" | radio exclusivo para COMPANY; PLATFORM read-only (DEC-UX-15/16/17) |
| `AccessDeniedView` | rota `/access-denied` | 403 de sistema/navegação; 403 de ACL = tooltip inline (DEC-UX-18) |
| `RequestAccessModal` | a partir do tooltip de 403 | gera mensagem pronta e **copia** para área de transferência (DEC-UX-19) |
| `usePermissionGate` (composable) | `modules/acl/composables` | gating L1 derivado de `useAuthStore.roles` (roles do JWT); gating de item via `effectivePermission` do DTO — **sem** endpoint `/me/permissions` |
| Aviso de move | `FolderMoveDrawer` | texto "permissões próprias serão substituídas pelas do destino" + confirmação |
| `Switch` de herança | `AclPanel` | checkbox de reconhecimento obrigatório (DEC-UX-21) |
| Service `aclService.ts` | `modules/acl/service` | `http` de `@/lib/axios`; endpoint `/internal/folders/{id}/permissions` (e documents) — **padrão dos services atuais** |
| Badges de papel | `ui/Badge` | variantes existentes (DEC-UX-22) |

### 9.1 Matriz papel × ação (UI)

| Ação na UI | PLATFORM_ADMIN | PLATFORM_SUPPORT | COMPANY_ADMIN | COMPANY_MEMBER |
|------------|:--:|:--:|:--:|:--:|
| Ver `AclPanel` | ❌ em conteúdo de cliente (**404**); ✅ na empresa da plataforma, se MANAGE | ❌ | ✅ (com MANAGE) | só se MANAGE |
| Editar grants | ❌ em cliente; ✅ na empresa da plataforma, se MANAGE | ❌ | ✅ | só se MANAGE |
| Gerenciar papel de usuário | só o **1º `COMPANY_ADMIN`** de empresa sem admin (onboarding); depois ❌ | ❌ | ✅ | ❌ |
| Ver `AccessDeniedView` | — | ✅ p/ escrita | — | ✅ p/ escrita L1 |

> **ADR-015**: o aviso "acesso de plataforma ignora permissões" foi **removido**. `PLATFORM_ADMIN` não vê conteúdo de empresa cliente; a tela de conteúdo de cliente retorna **404** (sem revelar existência).

### 9.2 i18n (pt-BR + en-US, zero literal)

`acl.panel.title/empty/loading/error`, `acl.subject.{USER,GROUP,EVERYONE}`, `acl.level.{READ,WRITE,DELETE,MANAGE}`, `acl.actions.{addGrant,removeGrant,save,cancel}`, `acl.inheritance.{on,off,confirmCheckbox,warning}`, `acl.errors.{LAST_MANAGE_REQUIRED,TOO_MANY_GRANTS,INHERITANCE_REQUIRES_MANAGE_BOTH,INHERITANCE_REQUIRES_OWN_GRANT}`, `roles.title/actions.manage/fields.role/errors.platformReadOnly`, `accessDenied.title/message/back`, `accessDenied.requestAccess.copy`, `folders.move.aclWarning`.

---

## 10. Migrations Flyway

| Migration | Módulo | Conteúdo | Fase (C17) |
|-----------|--------|----------|------------|
| `V20260912001__create_access_control.sql` | `access-control/dbupdate` | tabela `node_grant` + CHECKs + FKs + 3 índices únicos parciais + 3 índices de consulta | F0 |
| `V20260912002__inherit_permissions.sql` | `document/dbupdate` | `inherit_permissions BOOLEAN NOT NULL DEFAULT TRUE` em `folders` e `documents` | **F3** |
| `V20260912006__backfill_root_grants.sql` | `access-control/dbupdate` | 3 blocos de backfill (abaixo) | F3 |
| `V20260912008__strict_platform_isolation_demo_seed.sql` | `identity/dbupdate` | **ADR-015/RF-SEC-PLAT-07**: revoga (idempotente) o vínculo `COMPANY_ADMIN` do `admin@atlas.local` no tenant `atlas-demo` + cria admin próprio do tenant (`admin@atlas-demo.local` / `Atlas@123` — **dev-only**, BCrypt padrão do seed `V20260906001`) | **ISO** |

> **C17 — titularidade de fase das migrations**: `V20260912002` (document) pertence a **F3**, **não** a F4 (F4 apenas **consome** a coluna). Os números **`V20260912003..V20260912005` ficam reservados** a migrations de outros épicos — `V20260912003` (E4 versionamento/check-out), `V20260912004` (E5 renditions/preview), `V20260912005` (E8 lixeira/soft-delete). Não reutilizar esses números no E1; reserva explícita para evitar colisão de versão Flyway quando os épicos rodarem em paralelo. Após `V20260912007` (F3, `access-control`), o **próximo livre confirmado é `V20260912008`** (ADR-015/ISO, `identity`) — verificado no repo em 2026-09-17.

`bootstrap/src/main/resources/application.properties`:
```properties
spring.flyway.locations=classpath:db/migration/company,classpath:db/migration/identity,classpath:db/migration/organization,classpath:db/migration/metadata,classpath:db/migration/document,classpath:db/migration/access-control
```

### 10.1 `V20260912006__backfill_root_grants.sql` — 3 blocos

```sql
-- Bloco 1: EVERYONE → READ na root de cada tenant (acesso básico de membro, R4)
INSERT INTO node_grant (company_id, resource_type, resource_id, subject_everyone, level, granted_by)
SELECT f.company_id, 'FOLDER', f.id, TRUE, 1, NULL
FROM folders f WHERE f.code = 'ROOT'
ON CONFLICT DO NOTHING;

-- Bloco 2: COMPANY_ADMIN → MANAGE na root (por membership com role COMPANY_ADMIN)
INSERT INTO node_grant (company_id, resource_type, resource_id, subject_user_id, level, granted_by)
SELECT f.company_id, 'FOLDER', f.id, cu.id, 4, NULL
FROM folders f
JOIN company_user cu ON cu.company_id = f.company_id AND cu.status = 'ACTIVE'
JOIN company_user_role cur ON cur.company_user_id = cu.id
JOIN role r ON r.id = cur.role_id AND r.code = 'COMPANY_ADMIN'
WHERE f.code = 'ROOT'
ON CONFLICT DO NOTHING;

-- Bloco 3 (C10): fallback executável — tenant sem COMPANY_ADMIN ativo concede MANAGE ao
-- criador da root (company.created_by = app_user.id → company_user ACTIVE do mesmo tenant).
INSERT INTO node_grant (company_id, resource_type, resource_id, subject_user_id, level, granted_by)
SELECT f.company_id, 'FOLDER', f.id, cu.id, 4, NULL
FROM folders f
JOIN company c  ON c.id = f.company_id AND c.created_by IS NOT NULL
JOIN company_user cu ON cu.company_id = c.id
                    AND cu.user_id = c.created_by
                    AND cu.status = 'ACTIVE'
WHERE f.code = 'ROOT'
  AND NOT EXISTS (
      SELECT 1 FROM node_grant g
      WHERE g.company_id = f.company_id
        AND g.resource_type = 'FOLDER'
        AND g.resource_id = f.id
        AND g.level = 4
  )
ON CONFLICT DO NOTHING;

-- Bloco 3b (C10): WARN para tenant sem COMPANY_ADMIN E sem criador ativo resolvível.
-- Resultado definido: mantém ONLY o EVERYONE→READ do bloco 1 (nenhum MANAGE é criado).
DO $$
DECLARE r RECORD;
BEGIN
    FOR r IN
        SELECT f.company_id, f.id AS root_id
        FROM folders f
        WHERE f.code = 'ROOT'
          AND NOT EXISTS (
              SELECT 1 FROM node_grant g
              WHERE g.company_id = f.company_id
                AND g.resource_type = 'FOLDER'
                AND g.resource_id = f.id
                AND g.level = 4
          )
    LOOP
        RAISE WARNING 'acl_seed=NO_ADMIN company_id=% root_id=% — tenant sem COMPANY_ADMIN ativo e sem criador resolvível; mantido EVERYONE->READ', r.company_id, r.root_id;
    END LOOP;
END $$;
```

> **C10 — resultado definido para "tenant sem admin/criador"**: mantém `EVERYONE→READ` (bloco 1) e **nenhum** `MANAGE`, e emite `RAISE WARNING ... acl_seed=NO_ADMIN`. Regra: **nenhum** tenant fica sem `EVERYONE→READ`; o caso "tenant sem admin" emite `WARN` e mantém o READ (R1 do PROPOSAL). `folders.created_by` é `app_user.id` → o JOIN usa `company_user.user_id = company.created_by` (não `company_user.id`).

---

## 11. Plano de testes

### 11.1 Unitários (`impl/src/test`, JUnit 5 + Mockito + AssertJ; padrão `when{Action}_then{Expected}`)

| Classe | Cenários |
|--------|----------|
| `NodePermissionServiceImplTest` | `whenResolveWithOwnAndAncestorGrants_thenReturnMaxLevel`; `whenNodeBreakInheritance_thenIgnoreAncestors`; `whenAncestorBreak_thenStopAtAncestor`; `whenNoGrant_thenReturnNull`; **`whenForeignCompany_then404`** (ADR-015 — load filtrado por `companyId`); **`whenPlatformAdminContentAccess_then404`** (sem bypass — revoga `whenPlatformAdmin_thenBypassL2`); **`whenPlatformSupportContentRead_then404`** (revoga `whenPlatformSupportRead_thenBypass`); `whenPlatformSupportWrite_thenForbidden`; `whenFlagDisabled_thenNoOp`; `whenBatch_thenSingleQueryCall` |
| **`AuthServiceImplTest`** (identity/impl) | **`whenGlobalLogin_thenOnlyPlatformRoles`** (ADR-015/RF-SEC-PLAT-06): login sem `company_id` carrega apenas papéis `PLATFORM_*`; `whenCompanyLogin_thenCompanyRoles` (regressão) |
| `NodeGrantServiceImplTest` | `whenReplace_thenIdempotent`; `whenReplaceOver200_thenThrow`; `whenDeleteLastManageOnBreak_thenThrow`; `whenSubjectOtherTenant_thenNotFound`; `whenSetInheritanceWithoutManageBoth_thenForbidden`; **`whenDeleteAllForResources_thenRemoveAllTypesInOneCall`** (C2); **`whenReplaceConcurrent_thenUniqueViolationMapsTo409`** (C13); **`whenLastCompanyAdminRemoved_thenThrow409`** (C4/RN-16) |
| `NodePermissionResolverTest` | fold puro (independente de ThreadLocal) |
| `RootGrantSeederImplTest` | `whenSeedRoot_thenEveryoneReadAndAdminManage`; `whenTenantWithoutAdmin_thenCreatorFallback`; `whenExistingGrants_thenNoDuplicates` |
| `NodePermissionWebMapperTest` / `NodeGrantConverterTest` | via instância real (`of()`), nunca mock |
| `PermissionCatalogTest` | 25 codes presentes; `PLATFORM_SUPPORT` só READ; code desconhecido → fail-closed; `COMPANY_MEMBER` conforme R6 |
| `GroupMembershipQueryTest` (organization/impl) | só grupos `ACTIVE` |

Coverage: ≥80% service, ≥90% domain.

### 11.2 Integração

- Módulo: **`bootstrap/src/test`** — justificativa: é o único ponto do reactor que sobe **filter chain real** (`JwtAuthenticationFilter` + `CompanyContextFilter` + `PermissionInterceptor`) com Testcontainers PostgreSQL e as 6 Flyway locations. `integration-test/` ainda não existe.
- `L1EnforcementIT` (novo): para cada um dos 25 codes, requisição autenticada com role sem o code → 403; com role → passa; code desconhecido → 403 fail-closed.
- **S1 — `L1EnforcementIT` verificação estática (RF-SEC-E1-01)**: além do teste por requisição, um caso **estático** varre todos os `HandlerMethod` com path `/internal/**` (`RequestMappingHandlerMapping.getHandlerMethods()`) e assere que **todo** método carrega `@HasPermission` (método ou classe). Endpoint novo sem anotação = **sem gate** → falha o teste. Exceções explícitas (login/accept/actuator) listadas por allowlist no próprio teste.
- `NodePermissionIT` (novo): P1–P8 happy + 400/401/403/404/409/422 + cross-tenant 404 uniforme + `EVERYONE` cross-tenant + revogação por `MemberRemoved`/`GroupDeleted` + escalada via grupo + draft+READ→404 + sem N+1.
- **`PlatformAdminContentAccessIT` (novo — ADR-015)**: `PLATFORM_ADMIN` com token de `atlas-platform` nega acesso (404) a **documento/pasta/versão/tipo documental/grupo/usuário** de empresa cliente; `200` na **empresa da plataforma** com grant (vínculo + ACL normal); **403 sem grant na própria empresa** (`atlas-platform`).
- **`TenantContextInterceptorIT` (novo — ADR-015/RF-SEC-PLAT-04)**: requisição autenticada **sem contexto de empresa** para rota `@TenantScoped` → **404 uniforme** (interceptor `return false`); rota em allowlist (login/registrations/accept/actuator) passa sem contexto.
- **`TenantScopedRouteSweepIT` (novo — ADR-015/RF-SEC-PLAT-04)**: varredura de `RequestMappingHandlerMapping.getHandlerMethods()` exigindo que **toda** rota `/internal/**` seja `@TenantScoped` **ou** esteja em allowlist explícita (cadastro de empresa, auth/login/registrations/accept, actuator/health) — rota nova sem classificação **falha o build**.
- **`CompanyUserControllerIT` (estendido — ADR-015/RF-SEC-PLAT-05)**: sem contexto → **404**; `PLATFORM_ADMIN` atribui o **primeiro `COMPANY_ADMIN`** de empresa sem nenhum admin ativo → permitido (onboarding); segunda atribuição/gestão de usuário de cliente → **negada**; listagem de `company-users` de cliente sem contexto → **404**.
- **Migração dos ITs legados (C12 — 14 arquivos, não 16)**: hoje há **14 arquivos** com `MockMvcBuilders.standaloneSetup` (confirmado por grep em 2026-09-16): `FolderControllerIT`, `DocumentControllerIT`, `DocumentVersionControllerIT` (document); `GroupSecurityIT`, `GroupControllerV1IT`, `GroupMemberControllerV1IT` (organization); `AuthControllerIT`, `UserControllerIT`, `MeControllerIT`, `ChangePasswordControllerIT`, `CompanyUserControllerIT` (identity); `CompanyControllerIT` (company); `DocumentTypeControllerIT` (metadata); `RegistrationControllerIT` (registration). Todos migram para `@SpringBootTest` + `DatabaseCleaner.reset()` + `grantRootManage()` em F0.
  - **`DocumentTypeSecurityIT` NÃO está na lista de migração**: o arquivo existe (`metadata/web/internal/.../controller/DocumentTypeSecurityIT.java`) mas **não** usa `standaloneSetup` — é um teste de reflexão que assere a presença de `@HasPermission` no `DocumentTypeController`. O IT de `standaloneSetup` do módulo `metadata` é o **`DocumentTypeControllerIT`**. (Divergência registrada: o claim "DocumentTypeSecurityIT não existe" é **falso**; o correto é "existe, porém fora do conjunto `standaloneSetup`".)
  - **Justificativa reforçada**: ITs em `standaloneSetup` **não exercitam** `JwtAuthenticationFilter` + `CompanyContextFilter` + `PermissionInterceptor` → **não validam L1**. Migrar é pré-requisito para a cobertura de L1.
- **C19 — medição de N+1 no IT**: habilitar estatísticas via `SessionFactory.getStatistics()` (`hibernate.generate_statistics=true` no profile de teste) **ou** `datasource-proxy`; o assert é "**1 query de ACL por página**" (delimitar o intervalo entre o início da listagem e o fim, contando queries que tocam `node_grant`). Preferir `datasource-proxy` (conta por SQL) e fallback `getStatistics().getPrepareStatementCount()`.
- `SchemaAlignmentTest` **(C16)**: hoje cobre company + identity + `FolderEntity`/`DocumentEntity`/`ContentEntity`/`DocumentVersionEntity` + organization + metadata. **F0 estende** com `NodeGrantEntity` (`node_grant.*`) e os pins `folders.inherit_permissions` + `documents.inherit_permissions`. Atualizar também o gate documentado em `.agents/rules/db-migration-flyway.md` (**item de F0**; como este arquivo não está no escopo autorizado desta correção, fica registrado como pendência explícita — ver §16).

### 11.3 Casos de segurança obrigatórios

1. IDOR cross-tenant → 404 uniforme (nunca 403 que confirma existência).
2. Bypass de herança: `inherit=false` no pai impede herança dos avós.
3. Break-inheritance sem MANAGE (no nó ou no pai) → 403.
4. `EVERYONE` de outro tenant não concede nada.
5. Revogação por `MemberRemoved` → usuário perde acesso imediatamente; por `GroupDeleted` → idem.
6. Escalada por grupo: MEMBER sem `GROUP_MANAGE_MEMBERS` não se auto-adiciona.
7. Doc `DRAFT` + só READ → 404 (não 200/403).
8. Sem N+1: 20 itens/página → 1 query de ACL.
9. **`GET .../permissions` com apenas READ → 403** (C5/RN-19).
10. **Sujeito de outro tenant em `PUT` → 404 uniforme** (RN-11).
11. **201 grants no `PUT` → 422 `TOO_MANY_GRANTS`** (RN-14).
12. **`DELETE` de grant de outro nó → 404 `GRANT_NOT_FOUND`**.
13. **`inherit=false` sem grant próprio → 422 `INHERITANCE_REQUIRES_OWN_GRANT`**.
14. **Break-inheritance sem MANAGE no pai → 403** (`INHERITANCE_REQUIRES_MANAGE_BOTH`).
15. **Dois `PUT permissions` concorrentes → estado final consistente** (último writer vence, sem grants parciais; C13/RN-18).
16. **`MemberRemoved` → requests subsequentes 403** (efeito imediato, sem cache).
17. **`GroupDeleted` → requests subsequentes 403** (revogação em massa idempotente).
18. **`PLATFORM_ADMIN` em conteúdo de empresa cliente → 404 uniforme** (ADR-015 — sem bypass L2; revoga o antigo "sem grant → 200").
19. **`PLATFORM_SUPPORT` em conteúdo de cliente → 404 (READ); 403 em operação de WRITE** (L1 estágio — revoga "ignora L2 só em READ").
20. **MEMBER com `FOLDER_WRITE` e L2 desligado passa** — **regressão transitória documentada** (motivo do rollout L1→L2; R6/R7).
21. **`PLATFORM_ADMIN` na empresa da plataforma (`atlas-platform`): 200 com grant; 403 sem grant** (ACL normal, sem atalho — ADR-015).
22. **Requisição autenticada sem contexto de empresa em rota `@TenantScoped` → 404 uniforme** (`TenantContextInterceptor`).
23. **Rota `/internal/**` sem `@TenantScoped` e fora da allowlist → falha o build** (`TenantScopedRouteSweepIT`).
24. **Login global (sem `company_id`) carrega apenas papéis `PLATFORM_*`** — nunca `COMPANY_*` (RF-SEC-PLAT-06).
25. **`PLATFORM_ADMIN` só atribui o primeiro `COMPANY_ADMIN`** de empresa sem admin ativo (onboarding); a segunda atribuição/gestão é negada (RF-SEC-PLAT-05).
26. **Seed de demo**: `admin@atlas.local` **não** tem vínculo `COMPANY_ADMIN` no tenant `atlas-demo`; existe um admin próprio do tenant (RF-SEC-PLAT-07).

---

## 12. Harness E2E (H3)

Passos (Chrome DevTools, DB wipe + re-cadastro):

1. Criar pasta A e pasta B.
2. `AclPanel(A)`: grant USER=`READ` a membro M; grant GROUP=`MANAGE` a G.
3. Grant `EVERYONE=READ` na root (backfill visível/editável — DEC-UX-20).
4. Desligar `inherit_permissions` em A (checkbox de reconhecimento) → doc em A deixa de herdar da root.
5. Mover A → B com aviso de recálculo; conferir grants da subtree apagados e herança ligada.
6. Login como M em **modo leitura**: `AclPanel` sem edição; 403 de ACL como tooltip inline.
7. Remover M do grupo G → acesso cai (revogação em massa).
8. Validar: Network 0 `/api/api/`, 0 4xx/5xx inesperados; Console 0 erro/warn; i18n pt-BR/en-US; 1280×800 e 375×800; screenshots em `.spec/backend/access-control/harness/`.
9. **Isolamento da plataforma (ADR-015)**: logar como `admin@atlas.local` (token de `atlas-platform`, `PLATFORM_ADMIN`) e tentar abrir um **documento de empresa cliente** → **negado** (404 na Network), sem revelar existência; a listagem de conteúdo de cliente não aparece.
10. **Operação normal na empresa da plataforma**: `PLATFORM_ADMIN` opera em `atlas-platform` pelo caminho normal (vínculo + L1 + ACL) — com grant acessa; sem grant → 403 (mensagem inline).
11. **Requisição sem contexto de empresa**: chamada a rota `@TenantScoped` sem `companyId` no contexto → **404 uniforme** (validar na Network; a UI não deve disparar a rota sem contexto).

---

## 13. Fases internas F0–F6

| Fase | Conteúdo | Release |
|------|----------|---------|
| **F0 — Scaffold** | BC 4 módulos + `node_grant` + `CompanyContext.companyUserId` + evento `GroupDeleted` (+publish) + **entrega de eventos in-process** (`ApplicationEventPublisher`+`@EventListener`, substitui os `Noop*EventPublisher`) + separação Surefire/Failsafe no `bootstrap` + `GroupMembershipQuery` + poms/Flyway locations + migração dos ITs legados (14) + `SchemaAlignmentTest` estendido (`NodeGrantEntity` + `inherit_permissions`) + atualizar gate em `.agents/rules/db-migration-flyway.md` (C16) | A |
| **ISO — Isolamento da plataforma (ADR-015)** | **BE-42** (remove 5 bypasses de `document`) + **BE-43** (remove 4 bypasses de `organization`, inclui `TENANT_ADMIN` morto) + **BE-44** (`metadata` + `identity`: `DocumentTypeServiceImpl`, `CompanyUserServiceImpl`, `CompanyUserController` contexto obrigatório + primeiro admin onboarding, `AuthServiceImpl` login global só `PLATFORM_*`, **seed demo `V20260912008`**) + **BE-45** (guard central `@TenantScoped`/`TenantResolver`/`TenantContextInterceptor`/`TenantResourceNotFoundException` + `TenantScopedRouteSweepIT`) | A |
| **F1 — Resolução pura** | `NodePermissionResolver` + fold + `PermissionLevel` (paralelo com F2) | A/B |
| **F2 — L1** | `PermissionCatalog` (`security/impl`, C7) + avaliador no `PermissionInterceptor` + `L1EnforcementIT` com verificação estática (S1) + Swagger fechado fora de `dev` (TD-ACL-P1-01) | A |
| **F3 — Escrita de grants** | `NodeGrantServiceImpl` + controllers P1–P8 + `RootGrantSeeder` + `V20260912002` + `V20260912006` + `V20260912007` (`processed_event` — idempotência) | B |
| **F4 — Integração `document`** | `require`, auto-grant, move-reset, `effectiveBatch`, flag L2, purga de grants órfãos (contrato E8) | B |
| **F5 — Frontend** | `AclPanel`, `UserRoleModal`, `AccessDeniedView`, `RequestAccessModal`, composable, i18n | A/B |
| **F6 — Ligar L2 + harness** | `atlas.acl.enforcement.enabled=true` + E2E + backfill verificado | B |

**Critical path (C11)**: `F0 → ISO (BE-42..BE-45, ADR-015) → F1 ∥ F2 (bloqueado por R6) → F3 → F4 → F6`.

- **ISO (ADR-015)** — **antes de F1∥F2**: o isolamento da plataforma é pré-requisito do enforcement de conteúdo; sem ele, ligar L2/F1 manteria o branch de bypass cross-tenant. Gate de saída: suite verde + `TenantScopedRouteSweepIT` + testes de negação (`PlatformAdminContentAccessIT`/`TenantContextInterceptorIT`) + `AuthServiceImplTest.whenGlobalLogin_thenOnlyPlatformRoles` + seed de demo corrigido.
- **F0** entrega a **entrega de eventos in-process** (`ApplicationEventPublisher` + `@EventListener`, substituindo os `Noop*EventPublisher` — A2), o `processed_event` de idempotência entra em **F3** (A3) e o `bootstrap` separa Surefire (unidade, sem Docker) de Failsafe/IT (A7).
- **F2 (L1)** depende da ratificação de **R6**; a aresta **F2 → F3** é explícita (fail-closed antes de expor os endpoints P1–P8).
- **F5 (Frontend)**: **FE-03** (papéis + 403 com UX) entra no **Release A** = incremento **I1**; `AclPanel` (**FE-02**) fecha o incremento **I2** ao fim de F3; a **integração real** dos endpoints só após F3 (contrato P1–P8).
- **(C11 explícito) L2 (Release B, F6) só depois de**: backfill (`V20260912006`) + `RootGrantSeeder` + auto-grant do criador + helper de IT (`grantRootManage()`) + migração dos 14 ITs legados. Essa é a ordem que evita lockout (R1/R7).

---

## 14. Matriz de rastreabilidade

> Task IDs são **placeholders** — detalhados no PLAN/TASKS (Fase 2).

| RF/RN | ADR | Task (placeholder) | Teste |
|-------|-----|--------------------|-------|
| RF04/RF-SEC-03 (`node_grant`, 3 sujeitos) | ADR-012 | F0-DB-01, F3-SVC-01 | `NodeGrantServiceImplTest`, `NodePermissionIT` |
| RF05 (níveis 1..4) | ADR-012 | F1-DOM-01 | `PermissionLevelTest`, CHECK migration |
| RF06/RN-02 (`max`) | ADR-012 | F1-RES-01 | `NodePermissionResolverTest` |
| RF07/RN-04 (allow-only) | ADR-012 | F1-RES-01 | unit + IT |
| RF08/RF-SEC-05/ADR-014 | ADR-014 | F4-DOC-01 | `FolderServiceImpl` move-reset + IT |
| RF14/RN-08 | ADR-013 | F4-DOC-02 | `DocumentControllerIT` draft+READ |
| RF32 | ADR-012 | F4-DOC-03 | IT E8 |
| RF-SEC-01..03 | ADR-012 | F0..F3 | IT cross-tenant |
| RF-SEC-04/RN-15 | ADR-014 | F3-SVC-02 | `NodePermissionIT` dupla validação |
| RF-E1-01/ADR-013 | ADR-013 | F2-L1-01 | `PermissionCatalogTest`, `L1EnforcementIT` |
| RF-E1-02/RN-02 (batch) | ADR-012 | F4-PROJ-01 | IT sem N+1 |
| RF-E1-03 | ADR-014 | F4-MOVE-01 | IT + harness |
| RF-E1-04 | ADR-013 | F5-FE-02 | unit composable + harness |
| RF-E1-05 | ADR-014 | F3-SVC-02, F5-FE-01 | IT + harness |
| RN-09 (`LAST_MANAGE_REQUIRED`) | ADR-014 | F3-SVC-02 | unit + IT |
| RN-10 (grupo ACTIVE) | ADR-012 | F3-QUERY-01 | `GroupMembershipQueryTest` |
| RN-11/RN-12 (tenancy) | ADR-012 | F3-SVC-03 | IT 404 uniforme |
| RN-13/RN-18 (PUT idempotente/serializado, C13) | ADR-012 | F3-SVC-01 | unit concorrência + `NodePermissionIT` |
| RN-16/RN-17 (último admin + plataforma, C4) | — | F0-IT-02 | `CompanyUserControllerIT` |
| RF-E1-02/C5 (GET permissions MANAGE) | ADR-013 | F3-CTRL-01 | `NodePermissionIT` S6#9 |
| S1 (estático `@HasPermission`) | ADR-013 | F2-L1-01 | `L1EnforcementIT` |
| S2 (maxPageSize 100) | ADR-012 | F4-PROJ-01 | IT batch |
| RF-SEC-PLAT-01..07 / RN-07 (isolamento da plataforma) | **ADR-015** | BE-42, BE-43, BE-44, BE-45 | `PlatformAdminContentAccessIT`, `TenantContextInterceptorIT`, `TenantScopedRouteSweepIT`, `AuthServiceImplTest.whenGlobalLogin_thenOnlyPlatformRoles`, `CompanyUserControllerIT` |

---

## 15. Decisões de ratificação — **RESOLVIDAS em 2026-09-16**

> **Status do §15: FECHADO.** R6, R7 e D-S1..D-S5 foram **ratificados pelo usuário em 2026-09-16** (não reabrir sem novo ADR). A matriz L1 do §7.1 já reflete a ratificação. Nenhuma decisão de ratificação permanece pendente; os itens abertos remanescentes são débitos/gates de execução (§15.5), não decisões.

| Ref | Decisão | Ratificação (2026-09-16) | Efeito no PLAN/TASKS | Bloqueava |
|-----|---------|--------------------------|----------------------|-----------|
| **R6** | **RESOLVIDO** — mapa L1 do `COMPANY_MEMBER` em **2 ondas**. Release A: **somente os `*_READ`** (`COMPANY_READ`, `USER_READ`, `GROUP_READ`, `FOLDER_READ`, `DOCUMENT_READ`, `TYPE_READ`). Release B: `FOLDER_WRITE` + `FOLDER_MOVE` + `DOCUMENT_WRITE` concedidos **apenas junto com a ativação do L2**. Motivo: eliminar a janela em que qualquer membro autenticado escreveria em qualquer nó | Ratificado — elimina os `🤔` do §7.1, substituídos por `A:❌ / B:✅` | F2 fecha o catálogo em 2 estágios (`PermissionCatalog` com estágio A/B); TASKS F2/F3/F6 carregam os estágios | F2 ✅ desbloqueado |
| **R7** | **CONFIRMADO** — rollout em 2 releases: **Release A = L1** (corrige G-19); **Release B = L2** atrás de `atlas.acl.enforcement.enabled` (**default `false`**), ligado **somente após** backfill (`V20260912006`) + `RootGrantSeeder` + auto-grant do criador + helper de IT (`grantRootManage()`) + migração dos 14 ITs legados | Ratificado | PLAN com releases A/B e critical path explícitos; flag default `false`; F6 só liga a flag após todos os pré-requisitos | F6 ✅ desbloqueado |
| **D-S1** | **ACEITO** — `GET /{folders\|documents}/{id}/permissions` exige L2 **`MANAGE`**; READ → **403**; permissão efetiva via `effectivePermission` do DTO | Aceito (L2 MANAGE) | P1/P5 + C5/RN-19; testes S6#9 | F3 ✅ |
| **D-S2** | **ACEITO** — dois `PUT permissions` concorrentes: **último writer vence**, **sem corrupção parcial** | Aceito | C13/RN-18 (advisory lock + 409 idempotente); teste concorrência S6#15 | F3 ✅ |
| **D-S3** | **ACEITO** — `EVERYONE→READ` na root é **preservação do comportamento atual** (acesso básico de membro) — **risco declarado e aceito** | Aceito (risco declarado) | C10 (§10.1 bloco 1); não é débito aberto | F3 ✅ |
| **D-S4** | **ACEITO** — `maxPageSize = 100` nas listagens que usam `resolveBatch`/`effectiveBatch` | Aceito | S2/RN-21; clamp no controller; teste IT batch | F3 ✅ |
| **D-S5** | **ACEITO** — escalada via `GROUP_MANAGE_MEMBERS` é **risco aceito no MVP** (code concedido somente a `COMPANY_ADMIN`, **não** a `COMPANY_MEMBER`) | Aceito (risco MVP) | `PermissionCatalog` estágio A/B mantém `GROUP_MANAGE_MEMBERS` fora do MEMBER; teste S6#6 | — ✅ |

### 15.1 Perguntas do architect — resolvidas pelo orquestrador (registro)

| Ref | Pergunta | Resolução |
|-----|----------|-----------|
| R2 | `effectivePermission` em DTO dedicado ou batch? | Campo no DTO de lista/detalhe; sem `/me/permissions`; gating L1 deriva das roles já no JWT/login (`useAuthStore.roles`) |
| R4 | `EVERYONE` implícito ou explícito? | Sempre **explícito** (allow-only); acesso básico garantido pelo grant `EVERYONE→READ` na root |
| R3 | Grupo `BLOCKED` concede? | Não — somente `ACTIVE`; `INACTIVE`/`BLOCKED` ignorados |
| R5 | ITs legados em `standaloneSetup` | Migrar para contexto Spring no épico (F0) — débito herdado |
| R1 | `/internal` vs `/internal/v1` | Usar **`/internal/...`** (real, sem `/v1`), seguindo os controllers existentes e os services do frontend |

### 15.2 Divergências D1–D14 (verificadas no código)

| # | Divergência | Nota |
|---|-------------|------|
| D1 | Path `/internal` sem `/v1` | Confirmado (`FolderControllerV1` `@RequestMapping("/internal/folders")`; `folderService.ts:46` usa `/internal/folders`) |
| D2 | Não existe `RoleService` para gestão de papéis | RF-E1-01 usa `CompanyUserService.update`/`grantPlatformRole` existentes; UI monta sobre `/internal/company-users` |
| D3 | Não existe evento `GroupDeleted` | Criar em `organization/api` + publicar em `GroupServiceImpl.delete` (F0) |
| D4 | `CompanyContext` sem `company_user.id` | Estender com `CURRENT_COMPANY_USER_ID`; claim já existe no principal (`JwtAuthenticationFilter.java:46`) |
| D5 | ITs em `standaloneSetup` (não exercitam filter chain) | Migrar (F0) — senão L1 sem cobertura |
| D6 | `granted_by → app_user` (não `company_user`) | Mantido: ator do grant é o usuário global |
| D7 | `subject_everyone NOT NULL DEFAULT FALSE` | Mantido + CHECKs `single_subject`/`subject_type` |
| **D8** | *Nova:* `GroupStatus` tem **3** valores (`ACTIVE/INACTIVE/BLOCKED`), não 2 | RN-10 considera **somente `ACTIVE`** (cobre INACTIVE e BLOCKED) |
| **D9** | *Nova:* `AuthenticatedPrincipal` já expõe `companyUserId` mas o `CompanyContextFilter` não o lê | Extensão de `CompanyContext` é apenas plumbing (sem novo claim) |
| **D10** | *Nova:* `document` usa Axios (`@/lib/axios`) e paths `/internal/...` — não `native fetch` | SPEC segue o padrão vigente do projeto para `aclService.ts` |
| **D11** | *Nova (corrige C12):* `DocumentTypeSecurityIT` **existe** (`metadata/web/internal/.../DocumentTypeSecurityIT.java`) mas **não** usa `standaloneSetup` (teste de reflexão de `@HasPermission`) | O conjunto de ITs legados a migrar tem **14** arquivos `standaloneSetup`; `DocumentTypeControllerIT` é o do módulo metadata |
| **D12** | *Nova (corrige C4):* `CompanyUserServiceImpl.resolveCompanyRoles:392-394` **já rejeita** role `RoleType.PLATFORM` (`DomainException`) | C4(b) é fixação de contrato/HTTP + IT, não implementação nova |
| **D13** | *Nova (corrige C16):* `SchemaAlignmentTest` **já cobre** company + identity + document (`FolderEntity`/`DocumentEntity`/`ContentEntity`/`DocumentVersionEntity`) + organization + metadata | F0 só precisa adicionar `NodeGrantEntity` + pins `inherit_permissions` |
| **D14** | *Nova:* quirk de pacote — `CompanyContext`/`CompanyContextFilter` vivem em `br.com.fusionlf.atlas.ecm.impl.*` (commons/impl); `HasPermission` em `br.com.fusionlf.atlas.ecm.security.api.permission` | SPEC aponta os paths reais; `PermissionCatalog` fica em `br.com.fusionlf.ecm.security.impl.permission` (C7) |

### 15.3 Portão P1→P2 — **SATISFEITO em 2026-09-16**

Avançar para **Fase 2 — PLAN + TASKS (E1)** exigia: (a) ratificação de **R6** e **R7** (+ confirmação D-S1..D-S5) — ✅ **concedida em 2026-09-16**; (b) `spec-review` Fase 1 — ✅ PASS COM RESSALVAS (score 7.6/10); (c) `security-review` Fase 1 — ✅ pass com ressalvas; (d) resolução do débito P1 do Swagger (**RR-02**) antes do Release B — ⏳ rastreado (não bloqueia o PLAN). Os gaps C1–C24 + S1–S9 desta correção estão aplicados/registrados no **§16**.

### 15.4 Riscos residuais aceitos (MVP)

| Ref | Risco residual | Mitigação / aceite |
|-----|----------------|--------------------|
| **RR-01 (C23)** | `subject.company_id == node.company_id` garantido **apenas na aplicação** (FK composta impossível com `resource_id` polimórfico) | Validação em `NodeGrantServiceImpl`/`GrantRequest` + filtro `company_id` em toda query; teste cross-tenant (S6#10) |
| **RR-02 (S7)** | Swagger `permitAll` (G-01) — **P1**, corrigir antes do Release B | Rastreado em `.spec/tech-debts/access-control/TASKS.md` |
| **RR-03 (S7)** | `LoginAttemptService` in-memory (single-instance) | Débito P2 rastreado |
| **RR-04 (S7)** | Sem CORS / sem security headers (G-09/G-10) | Débito P1/P2 (E10) |
| **RR-05 (S7)** | Denylist de JWT não exercitada pelo logout | Débito P2 (ecm-jwt-hardening) |
| **RR-06 (S7)** | `CompanyContext.clear()` em `finally` — verificar cobertura | Item de verificação F0 |
| **RR-07 (S7)** | `NodeGrantEntity` sem `@Version` (last-writer-wins otimista ausente) | **Aceito no MVP** (C13 serializa por advisory lock) |

### 15.5 Itens abertos remanescentes (débitos/gates — **não** são decisões de ratificação)

| Ref | Item aberto | Natureza | Quando fecha |
|-----|-------------|----------|--------------|
| **RR-02 / TD-ACL-P1-01** | Swagger `permitAll` exposto em produção (G-01) | **Débito P1** — rastreado em `.spec/tech-debts/access-control/TASKS.md` | **antes do Release B** |
| **C16 / TD-ACL-P3-02** | Atualizar o gate documentado em `.agents/rules/db-migration-flyway.md` (`NodeGrantEntity` + `node_grant` + `inherit_permissions`) | Item de execução **F0** (arquivo de regra fora do escopo desta SPEC) | F0 |
| **RR-06 / TD-ACL-P3-01** | Verificar `CompanyContext.clear()` em `finally` (teste anti-vazamento entre requests/threads) | Item de verificação **F0** | F0 |
| **TD-ACL-P2-06** | `CompanyContextFilter.resolveCompanyUserId` nulo → NPE silencioso nos fluxos de ACL | **Débito P2** — critério atualizado: a **ausência de contexto** é barrada pelo **guard central** (`TenantContextInterceptor`) com **404 uniforme** (não mais 403) | ISO (BE-45) / rastreado em `.spec/tech-debts/access-control/TASKS.md` |
| **TD-ACL-P2-08** | Papel de plataforma armazenado **por vínculo** (`company_user_role`), não global | **Débito P2** (ADR-015 §Decisão-7) — no E1 permanece por vínculo; papel global é evolução | P2 (sprint de saneamento) |
| **`CompanyUserController:143`** | Gestão de membership de cliente sem contexto obrigatório | **Resolvido nesta rodada (ADR-015/BE-44)**: `companyId` **sempre exigido**; sem contexto → **404** | ISO (BE-44) |
| **Seed de demo** | `admin@atlas.local` com vínculo `COMPANY_ADMIN` no tenant `atlas-demo` violava o isolamento | **Resolvido nesta rodada (ADR-015/BE-44)**: migration idempotente `V20260912008` revoga o vínculo e cria admin próprio do tenant de demo | ISO (BE-44) |

> **Nenhuma decisão de arquitetura/produto permanece aberta.** Os itens acima são débito rastreado, atualização de regra ou teste de verificação — com fase e gate já atribuídos no PLAN/TASKS. `RR-03`..`RR-05`/`RR-07` (§15.4) seguem como risco residual aceito no MVP.
>
> **ADR-015 (2026-09-17)**: o item `RR-XX` "bypass de plataforma sem auditoria (E9)" do §15.4 foi **removido** — a cláusula de bypass foi **revogada**; o risco deixa de existir no escopo do E1. Trade-off registrado: **suporte perde leitura de conteúdo**; evolução = impersonation auditada com consentimento + TTL (E9+). Furo cross-tenant 🔴 (token `atlas-platform` + `PLATFORM_ADMIN` + `findById` sem filtro de empresa) **corrigido por este épico** (BE-42..BE-45).

---

## 16. Registro de revisões

### 16.1 Histórico

| Data | Revisão | Veredito | Artefato |
|------|---------|----------|----------|
| 2026-09-16 | `spec-review` (`skill spec-review` + `spec-gate`) | **PASS COM RESSALVAS** — score **7.6/10** | este §16 |
| 2026-09-16 | `security-review` (Fase 1) | **pass com ressalvas** — zero-tolerance **11/14** | `.spec/tech-debts/access-control/TASKS.md` + RF-SEC/RNF-SEC abaixo |
| 2026-09-16 | Loop de correção (24 gaps C + 9 S) | aplicado (1 parcial por escopo) | este §16 |
| **2026-09-17** | **ADR-015 — isolamento da plataforma** | **ACEITO (ratificado pelo usuário)** — **RN-07 reescrita**, bypass removido do escopo, **4 tasks novas (BE-42..BE-45)**, artefatos atualizados (SPEC/PLAN/TASKS/tech-debts/arquitetura-backend) | este §16 + §1 ADR-015 |

### 16.2 Gaps do spec-review (C1–C24)

| ID | Gap (origem) | Status | Onde |
|----|--------------|--------|------|
| C1 | G-01 — SQL `resolveBatch` com `:documentId` singular | **resolvido** | §5.1, §8 |
| C2 | G-02 — API de reset em massa | **resolvido** | §4.2, §4.7, §8, §11.1 |
| C3 | G-03 — move-reset anti-TOCTOU | **resolvido** | ADR-014, §5.2, §8 |
| C4 | G-04 — contrato de papéis + último admin | **resolvido** | §6.1, §3 (RN-16/17), §11 |
| C5 | D-S1/RF-SEC-E1-02 — GET permissions READ→MANAGE | **resolvido** | §6 (P1/P5), §7.2, §9 |
| C6 | G-05 — `PathNode` | **resolvido** | §4.2, §4.7 |
| C7 | G-06 — `PermissionCatalog` módulo/pacote | **resolvido** | §4.1, §4.2, §7 |
| C8 | spec-gate — Event Registry | **resolvido** | §4.8 |
| C9 | spec-gate — ERD mínimo | **resolvido** | §4.9 |
| C10 | G-09 — backfill SQL executável | **resolvido** | §10.1 |
| C11 | G-10 — critical path | **resolvido** | §13 |
| C12 | G-11 — ITs legados (14, nomes) | **resolvido** (divergência D11) | §11.2, §15.2 |
| C13 | G-12 — corrida no PUT replace-all | **resolvido** | §3 (RN-18), §6, §11.1 |
| C14 | G-13 — cache de grupos ativos | **resolvido** | §4.2, §4.7, §5.1 |
| C15 | G-14 — subtree de documentos | **resolvido** | §5.2 |
| C16 | G-15 — SchemaAlignmentTest + gate | **parcial** — extensão registrada como F0 (§11.2, §13); atualização de `.agents/rules/db-migration-flyway.md` **pendente** (arquivo fora do escopo autorizado desta correção) | §11.2 |
| C17 | G-16 — titularidade de fase das migrations | **resolvido** | §10 |
| C18 | G-17 — nulabilidade de `effectivePermission` | **resolvido** | §8 |
| C19 | G-18 — medição de N+1 | **resolvido** | §11.2 |
| C20 | G-19 — `totalElements` | **resolvido** | §8 |
| C21 | G-20 — validação bean do `GrantSaveItemDTO` | **resolvido** | §6 (DTOs) |
| C22 | G-21 — CHECKs single_subject/subject_type | **resolvido** | §4.3 |
| C23 | G-22 — risco residual tenancy do sujeito | **resolvido** | §3 (RN-20), §15.4 (RR-01) |
| C24 | G-23 — cadeia de ancestrais no `AclPanel` | **resolvido** | §9 |

### 16.3 Itens do security-review (S1–S9)

| ID | Requisito | Status | Onde |
|----|-----------|--------|------|
| S1 | RF-SEC-E1-01 — verificação estática `@HasPermission` em `/internal/**` | **resolvido** | §11.2 |
| S2 | RF-SEC-E1-03 — `maxPageSize=100` | **resolvido** | §6, §3 (RN-21) |
| S3 | RF-SEC-E1-04 — log estruturado em mutação de grant | **resolvido** | §6, §8 |
| S4 | RNF-SEC-E1-01 — `PermissionInterceptor` fail-closed | **resolvido** | §7 |
| S5 | RNF-SEC-E1-02 — PUT idempotente/transacional | **resolvido** | §6 |
| S6 | Casos de teste 9..20 | **resolvido** | §11.3 |
| S7 | Débitos rastreados (Swagger P1 etc.) | **resolvido** | `.spec/tech-debts/access-control/TASKS.md` (criado) |
| S8 | Contradição textual `PLATFORM_*` read-only | **resolvido** | §2.2 (RF-E1-01), §7.1 |
| S9 | Sensibilidade do `GET permissions` | **resolvido** | §6 |

### 16.4 Pendências de ratificação (não marcar como resolvido)

| Ref | Pendência |
|-----|-----------|
| R6 | Mapa L1 do `COMPANY_MEMBER` (§7.1 linhas 🤔) |
| R7 | Rollout em 2 releases + feature flag |
| D-S1 | Confirmar L2 MANAGE no `GET permissions` (aplicado em C5) |
| D-S2 | Confirmar último-writer no `PUT` (aplicado em C13) |
| D-S3 | Confirmar `EVERYONE→READ` no backfill (aplicado em C10) |
| D-S4 | Confirmar `maxPageSize=100` (aplicado em S2) |
| D-S5 | Confirmar escalada via `GROUP_MANAGE_MEMBERS` como risco aceito |
| C16 | Atualização de `.agents/rules/db-migration-flyway.md` (fora do escopo autorizado; item de F0) |
| RR-02 | Débito P1 do Swagger `permitAll` — corrigir antes do Release B |

### 16.5 ADR-015 — Isolamento estrito da plataforma (revisão 2026-09-17)

| Aspecto | Antes (ADR-012/ADR-013 + RN-07) | Depois (ADR-015) |
|---------|----------------------------------|------------------|
| `PLATFORM_ADMIN` em conteúdo de cliente | bypass L2 (todos os níveis) | **404 uniforme** (sem bypass) |
| `PLATFORM_SUPPORT` em conteúdo de cliente | bypass L2 em READ | **404** (READ) / 403 (WRITE por L1) |
| `PLATFORM_ADMIN` na empresa da plataforma | bypass | ACL normal (vínculo + L1 + L2); sem grant → 403 |
| Ausência de contexto de empresa | indefinido (risco de NPE) | **404 uniforme** (`TenantContextInterceptor`) |
| Guard de tenancy por rota | inexistente | `@TenantScoped` + sweep de `/internal/**` (falha o build) |
| Membership de cliente por `PLATFORM_ADMIN` | livre | só o **1º `COMPANY_ADMIN`** de empresa sem admin (onboarding) |
| Login global | papéis mistos | somente `PLATFORM_*` |
| Seed de demo | `admin@atlas.local` = `COMPANY_ADMIN` em `atlas-demo` | vínculo revogado + admin próprio do tenant (`V20260912008`) |
| Bypasses de conteúdo removidos | 12 pontos (5+4+1+2) | **9 bypasses de conteúdo (BE-42:5 + BE-43:4)** + 3 pontos correlatos em `metadata`/`identity` (BE-44) |
| Furo cross-tenant 🔴 | presente | **corrigido por BE-42..BE-45** |
| Auditoria/trade-off | "bypass sem auditoria (E9)" | suporte perde leitura de conteúdo; futuro = impersonation auditada (consentimento + TTL, E9+) |

> **SUPERSEDIDA (ADR-024, 2026-10-15):** o requisito `EVERYONE→READ` propagante na raiz descrito nesta SPEC foi substituído. Vigente: baseline `EVERYONE` **WRITE node-local** (não propaga ao conteúdo) — ver `.spec/archive/20261015-acl-member-root-personal/SPEC.md` ADR-024.
