# Relatório de Harness — `acl-block-global-tenant-boundary` (BugFix, P0)

Ciclo: `acl-block-global-tenant-boundary` (filho de `acl-secure-by-default`). Fase: **BugFix**.

Escopo tocado: **1 linha acrescentada** em `security/impl` (catálogo) + **2 anotações
trocadas** em `identity/web/internal`. Testes: 1 unitário novo, 1 IT novo, matriz L1
estendida, 1 IT pré-existente corrigido, 1 unitário pré-existente atualizado.
Nada tocado em cascata de memberships, `suspension_source`, porta de recovery,
`RootWriteGuard`, `RootAccessStateReaderImpl`, `node_grant`, migrations, SPEC, ADR,
`.agents/rules/`, `workflow-state.json`. Nenhuma migration criada. Nenhum Lombok.

---

## 0. O que era a brecha, e uma correção honesta ao briefing

`PermissionCatalog.java:95` concedia `USER_BLOCK` a `all = {PLATFORM_ADMIN, COMPANY_ADMIN}`.
Os dois endpoints de bloqueio global usavam `@HasPermission("USER_BLOCK")`.
`UserServiceImpl.blockGlobal:198-220` não checava papel nenhum — lia
`CompanyContext.getCurrentUserId()` **apenas** para montar a chave do rate limiter.

**Correção ao briefing:** o briefing diz que os dois endpoints "não são `@TenantScoped`".
Isso é **incompleto**. `UserController.java:38` tem `@TenantScoped` **na classe**, o que
cobre `block-global` e `unblock-global` (e o gate `TenantScopedRouteSweepIT` passa). O que
falta não é a anotação: é que `TenantContextInterceptor` só exige um `company_id`
*resolvido* — ele **não** verifica que o recurso alvo pertence a esse tenant. Então o
veredito do briefing (brecha real) fica de pé; a causa mecânica é "nenhum guard de posse do
recurso nesses dois handlers", não "faltava @TenantScoped".

Isso não muda a correção pedida — o código platform-only é a defesa certa, porque aqui a
falha é de **escopo de recurso**, e o único ponto que decide o escopo é o catálogo.

**Portão de herança (pedido antes de escrever teste com Mockito):**
`UserServiceImpl implements UserService` (interface, sem superclasse), **sem** subclasse,
**sem** decorador, **sem** `@Primary`. Nenhum `extends UserServiceImpl` no repositório.
Por isso a prova de "recusa antes de qualquer escrita" foi feita por **leitura do banco**
(`updated_at` + contagem de `processed_event`), não por `verify(repository, never())`:
a recusa acontece no `PermissionInterceptor`, um filtro HTTP, e portanto **acima** do
serviço — um `never()` no repositório passaria mesmo com o serviço vulnerável.

---

## RED — Reprodução ANTES da correção

### Por execução, com token real, endpoint real e leitura direta do banco

Ambiente: container descartável `atlas-blockglobal-pg` em `127.0.0.1:5434` (banco
`atlas_repro`, criado do zero, 27 migrations do Flyway aplicadas) + backend real
`AtlasEcmApplication` em `127.0.0.1:8081`. Dois tenants **disjuntos** semeados em SQL, cada
um com seu `COMPANY_ADMIN`.

O token do `COMPANY_ADMIN` é emitido **pelo próprio produto**, via o endpoint público
`POST /internal/auth/login` (bcrypt real + carga real de roles de `company_user_role`).
Log: `harness/repro-red-http-VERIFIED.log`.

**Prova de posse antes de atacar** (o alvo é de verdade cross-tenant):

```
tenant X (attacker) company=bbfc4d34-… user=0d968a37-… membership=d9caedb1-…
tenant Y (victim)   company=838893b9-… user=1c6c1eff-… membership=bac40a63-…
COMPANY_ADMIN(X) token: roles=["COMPANY_ADMIN"] company_id=bbfc4d34-… sub=0d968a37-…
PLATFORM_ADMIN    token: roles=["PLATFORM_ADMIN"] company_id=bbfc4d34-… sub=0d968a37-…

victim app_user 1c6c1eff-… global_status=ACTIVE | ACTIVE memberships: 838893b9-…
victim COMPANY_ADMIN memberships in tenant X: 0        <- não pertence a X
attacker app_user has memberships in: bbfc4d34-…     <- X não é o tenant do alvo
```

**O RED:**

```
--- [3] BEFORE ---
  DB app_user 1c6c1eff-… global_status=ACTIVE

--- [4] BREACH: COMPANY_ADMIN of tenant X blocks GLOBALLY the app_user of tenant Y ---
  COMPANY_ADMIN(X) POST /internal/users/{victim}/block-global      -> HTTP 204  body=
  DB app_user 1c6c1eff-… global_status=BLOCKED_GLOBAL              <- O BANCO MUDOU

--- [5] BREACH: COMPANY_ADMIN of tenant X unblocks GLOBALLY that same app_user ---
  COMPANY_ADMIN(X) POST /internal/users/{victim}/unblock-global    -> HTTP 204  body=
  DB app_user 1c6c1eff-… global_status=ACTIVE                      <- O BANCO MUDOU
```

Os **dois** endpoints estavam abertos. Status real é **204** (o controller usa
`buildSuccessResponseNoContent()`), não 200.

### RED por teste

**Unit** — `./mvnw test -pl security/impl -Dtest='PermissionCatalogTest,GlobalBlockPermissionTest'`

```
[INFO] Tests run: 7, Failures: 0  -- PermissionCatalogTest
[ERROR] Tests run: 9, Failures: 6 -- GlobalBlockPermissionTest
   whenGlobalBlockCode_thenIsKnown:33
   whenGlobalBlockCode_thenGrantedToPlatformAdminOnly:41
   whenGlobalBlockCode_thenDistinctFromUserBlock:86
   whenGlobalBlockCode_thenExactGrantSetInEveryStage:71
   whenAddingGlobalBlockCode_thenEveryOtherGrantIsUnchanged:122
   whenAddingGlobalBlockCode_thenCatalogGrewByOne:136
```

**IT** (PostgreSQL 16 real via Testcontainers, cadeia de filtros real) —
`./mvnw verify -pl bootstrap -Pintegration -Dit.test=GlobalBlockTenantBoundaryIT`

```
[ERROR] Tests run: 10, Failures: 4, Errors: 0, Skipped: 0
   whenCompanyAdminBlocksGlobal_then403AndDatabaseUntouched:116    Status expected:<403> but was:<204>
   whenCompanyAdminUnblocksGlobal_then403AndDatabaseUntouched:133  Status expected:<403> but was:<204>
   whenCompanyAdminBlocked_thenNoWriteAndNoEventPublished:152      Status expected:<403> but was:<204>
   whenGlobalBlockRefused_thenNoCrossTenantSideEffectOnMembership:270 Status expected:<403> but was:<204>
```

Os outros **6 já passavam antes** — os controles. Eles não são trivialmente verdadeiros:
os mesmos testes que exigem 403 para `COMPANY_ADMIN` exigem 204 e mudança no banco para
`PLATFORM_ADMIN`, e 200 + mudança no banco para `USER_BLOCK` no par tenant-scoped.

> Uma armadilha registrada: na primeira execução o `-pl bootstrap` resolveu os irmãos do
> **repositório local** (jars velhos) e o GREEN não veio. Instalei `security/impl` e
> `identity/web/internal` com `-am` antes de reavaliar. Um "GREEN" sem `./mvnw install`
> dos módulos tocados nesse fluxo é **falso** — e é exatamente o tipo de coisa que faria
> alguém declarar a brecha fechada sem estar.

---

## GREEN — Depois da correção

### Diff de produção: 1 linha acrescentada, 2 anotações trocadas

```diff
--- a/backend/security/impl/.../PermissionCatalog.java
+++ b/backend/security/impl/.../PermissionCatalog.java
@@ -93,6 +93,12 @@
         catalog.put("USER_READ", read);
         catalog.put("USER_WRITE", all);
         catalog.put("USER_BLOCK", all);
+        // app_user is a GLOBAL row (tenancy lives in company_user), so a global block reaches
+        // every tenant the person belongs to. A COMPANY_ADMIN must not hold this: granting it
+        // to `all` let a tenant admin block globally an app_user that only had a membership in
+        // another tenant. USER_BLOCK above keeps its grant for the tenant-scoped
+        // company-users block/unblock pair.
+        catalog.put("USER_BLOCK_GLOBAL", adminOnly);
         catalog.put("USER_INVITE", all);
```

```diff
--- a/backend/identity/web/internal/.../UserController.java
+++ b/backend/identity/web/internal/.../UserController.java
@@ -93,7 +93,7 @@
     @PostMapping("/{id}/block-global")
-    @HasPermission("USER_BLOCK")
+    @HasPermission("USER_BLOCK_GLOBAL")
@@ -106,7 +106,7 @@
     @PostMapping("/{id}/unblock-global")
-    @HasPermission("USER_BLOCK")
+    @HasPermission("USER_BLOCK_GLOBAL")
```

**As concessões existentes ficaram intactas — nenhum sinal de `-` numa linha
`catalog.put(...)` de concessão.** O único `-` do diff está nos dois `@HasPermission`, que
é a troca de código nos dois endpoints exigida. `USER_BLOCK` continua
`catalog.put("USER_BLOCK", all);`.

### GREEN por execução real (mesmo script, mesmo ambiente)

`harness/repro-green-http-VERIFIED.log`:

```
--- [4] COMPANY_ADMIN of tenant X blocks GLOBALLY the app_user of tenant Y ---
  COMPANY_ADMIN(X) POST /internal/users/{victim}/block-global    -> HTTP 403
  DB app_user 1d2839f6-… global_status=ACTIVE        <- recusado ANTES de escrever
--- [5] COMPANY_ADMIN of tenant X unblocks GLOBALLY that same app_user ---
  COMPANY_ADMIN(X) POST /internal/users/{victim}/unblock-global  -> HTTP 403
  DB app_user 1d2839f6-… global_status=ACTIVE
--- [6] CONTROL: PLATFORM_ADMIN must keep working on both endpoints ---
  PLATFORM_ADMIN POST /internal/users/{victim}/block-global     -> HTTP 204
  DB app_user 1d2839f6-… global_status=BLOCKED_GLOBAL
  PLATFORM_ADMIN POST /internal/users/{victim}/unblock-global   -> HTTP 204
  DB app_user 1d2839f6-… global_status=ACTIVE
--- [7] NEIGHBOURING TENANT-SCOPED OPERATION not narrowed ---
  COMPANY_ADMIN(X) POST /internal/company-users/{own-colleague}/block   -> HTTP 200  status=BLOCKED
  COMPANY_ADMIN(X) POST /internal/company-users/{own-colleague}/unblock -> HTTP 200  status=ACTIVE
  COMPANY_ADMIN(X) POST /internal/company-users/{victim-cu}/block      -> HTTP 404  status=ACTIVE
```

### GREEN por teste

| Alvo | Antes | Depois |
|---|---|---|
| `GlobalBlockPermissionTest` (novo, unit) | 6 falhas | **9/9** · `Tests run: 9, Failures: 0, Errors: 0, Skipped: 0` |
| `PermissionCatalogTest` | 7/7 (25 códigos) | **7/7** (26 códigos) |
| `GlobalBlockTenantBoundaryIT` (novo, IT) | 4 falhas / 10 | **10/10** · `Tests run: 10, Failures: 0, Errors: 0, Skipped: 0` |
| `UserControllerIT` | 1 falha | **14/14** |
| `L1EnforcementIT` | 34/34 | **35/35** |

### Refusal happens before any write — como foi provado

Em `GlobalBlockTenantBoundaryIT.whenCompanyAdminBlocked_thenNoWriteAndNoEventPublished`,
com a vítima em `BLOCKED_GLOBAL`:

| Sinal | Antes da chamada | Depois das duas chamadas recusadas (403) |
|---|---|---|
| `app_user.status` | `BLOCKED_GLOBAL` | `BLOCKED_GLOBAL` |
| `app_user.updated_at` | `t0` | **`t0`** — o `UPDATE` nunca rodou |
| `processed_event` linhas `acl-revocation` | `n` | **`n`** — nenhum evento publicado |

`updated_at` intocado é a prova forte: um `UPDATE` executado, mesmo com o mesmo valor,
mudaria a coluna. Nenhum evento novo apareceu.

O log do servidor confirma o **local** da recusa (`harness/boot-green-server-VERIFIED.log`):

```
WARN PermissionInterceptor : Forbidden: access to /internal/users/24366f25-…/block-global
                             required permission=USER_BLOCK_GLOBAL
WARN PermissionInterceptor : Forbidden: access to /internal/users/24366f25-…/unblock-global
                             required permission=USER_BLOCK_GLOBAL
INFO UserServiceImpl       : User blocked globally id=24366f25-… reason=h3 evidence
INFO UserServiceImpl       : User unblocked globally id=24366f25-…
```

Duas recusas: para `COMPANY_ADMIN` o serviço **não aparece** (não foi chamado); para
`PLATFORM_ADMIN` aparece. É a assinatura correta de uma recusa no interceptor.

---

## Item 4 da aceitação — quem mais usa `USER_BLOCK`

```
$ grep -rn "USER_BLOCK" backend --include=*.java | grep -v /test/
identity/web/internal/.../CompanyUserController.java:222:    @HasPermission("USER_BLOCK")   -> POST /internal/company-users/{id}/block
identity/web/internal/.../CompanyUserController.java:237:    @HasPermission("USER_BLOCK")   -> POST /internal/company-users/{id}/unblock
identity/web/internal/.../UserController.java:96:            @HasPermission("USER_BLOCK_GLOBAL")  -> POST /internal/users/{id}/block-global
identity/web/internal/.../UserController.java:109:           @HasPermission("USER_BLOCK_GLOBAL")  -> POST /internal/users/{id}/unblock-global
security/impl/.../PermissionCatalog.java:95:          catalog.put("USER_BLOCK", all);
security/impl/.../PermissionCatalog.java:101(novo):   catalog.put("USER_BLOCK_GLOBAL", adminOnly);
```

**A permissão nova não estreitou nenhuma outra operação.** Os dois consumidores restantes
de `USER_BLOCK` são o par **tenant-scoped** `company-users block/unblock`, ambos
`@TenantScoped` (`:221`, `:236`) — semântica diferente, recurso por tenant. Ficaram com a
concessão `all` de sempre, e a IT o prova com leitura do banco
(`whenCompanyAdminBlocksOwnTenantMember_thenStillAllowed` → `200`, `status=BLOCKED`).

Único outro nome symbolicamente parecido: `COMPANY_SUSPEND` (platform-only, `company` é
linha global). Sem colisão. Nenhum outro código de permissão no catálogo é usado em
recurso global.

---

## H1 — Suite completa

- Comando: `cd backend && ./mvnw clean install -Dintegration.test.skip=false -Pintegration`
- **Exit code: 0**
- **`[INFO] BUILD SUCCESS`**
- Log: `harness/h1-suite-VERIFIED.log`

| Camada | Testes | Failures | Errors | Skipped |
|---|---|---|---|---|
| Unit (Surefire, 16 módulos) | 966 | 0 | 0 | 0 |
| IT (Failsafe, `bootstrap`, PostgreSQL 16 Testcontainers) | 685 | 0 | 0 | 0 |
| **TOTAL** | **1651** | **0** | **0** | **0** |

Unit por módulo (XML de `surefire-reports`):

| Módulo | tests | fail | err | skip |
|---|---|---|---|---|
| access-control | 375 | 0 | 0 | 0 |
| commons | 28 | 0 | 0 | 0 |
| company | 80 | 0 | 0 | 0 |
| document | 153 | 0 | 0 | 0 |
| identity | 139 | 0 | 0 | 0 |
| metadata | 44 | 0 | 0 | 0 |
| organization | 45 | 0 | 0 | 0 |
| registration | 29 | 0 | 0 | 0 |
| security | 63 | 0 | 0 | 0 |
| bootstrap (unit: `SchemaAlignmentTest`, `TestAuthHelperTest`) | 10 | 0 | 0 | 0 |

Casos deste bug, nominalmente:
`GlobalBlockPermissionTest` 9/0/0/0 · `PermissionCatalogTest` 7/0/0/0 ·
`GlobalBlockTenantBoundaryIT` 10/0/0/0 · `UserControllerIT` 14/0/0/0 ·
`L1EnforcementIT` 35/0/0/0.

**Falhas: nenhuma.** `grep -cE "@Disabled|@Ignore"` no log → **0**.
`grep -cE "assumeTrue|Assumptions\."` → **0**. Sem skip, sem gate pulado.

Uma falha **intermediária** que eu introduzi e corrigi, declarada em vez de arredondada:
o H1 na primeira passada acusou `UserControllerIT.whenBlockGlobal_thenReturn204:210
expected:<204> but was:<403>` — um IT pré-existente que **afirmava a brecha como
comportamento esperado**: usava o `COMPANY_ADMIN` padrão de `AbstractIT` e esperava 204.
Corrigi o **ator**, não a asserção (o 204 continua lá) e acrescentei os 3 casos de 403.
Registro como dívida minha, não pré-existente.

---

## H2 — Débito pré-existente

Medido antes de tocar em qualquer arquivo de produção: `./mvnw verify -pl bootstrap
-Pintegration -Dit.test=GlobalBlockTenantBoundaryIT` na árvore **virgem** — os 10 testes de
unit do `bootstrap` passaram e as únicas falhas foram as 4 que **eu mesmo provoquei** ao
escrever os testes novos. Débito pré-existente: **0**.

Débito que **introduzi** durante o ciclo: 1 (o `UserControllerIT` acima), corrigido e
verde no H1 final.

## H3 — E2E / navegador real

Postgres descartável em `127.0.0.1:5434` + backend real em `127.0.0.1:8081` + Chrome
DevTools (MCP `chrome-devtools`, declarado em `mcp.required`).

- `new_page http://127.0.0.1:8081/actuator/health` → snapshot `{"groups":["liveness","readiness"],"status":"UP"}`.
- `evaluate_script` — `fetch` **same-origin** dos 4 casos, token `COMPANY_ADMIN` emitido por
  `POST /internal/auth/login`:

```json
{"companyAdminBlockGlobal":  {"status":403,"body":"{\"message\":\"Forbidden: authentication required\",\"status\":403}"},
 "companyAdminUnblockGlobal":{"status":403,"body":"{\"message\":\"Forbidden: authentication required\",\"status\":403}"},
 "platformAdminBlockGlobal": {"status":204,"body":""},
 "platformAdminUnblockGlobal":{"status":204,"body":""},
 "health":"UP"}
```

- `list_network_requests`:

```
reqid=1 GET  http://127.0.0.1:8081/actuator/health                                   [200]
reqid=2 GET  http://127.0.0.1:8081/favicon.ico                                      [401]
reqid=3 POST http://127.0.0.1:8081/internal/users/24366f25-…/block-global            [403]
reqid=4 POST http://127.0.0.1:8081/internal/users/24366f25-…/unblock-global          [403]
reqid=5 POST http://127.0.0.1:8081/internal/users/24366f25-…/block-global            [204]
reqid=6 POST http://127.0.0.1:8081/internal/users/24366f25-…/unblock-global          [204]
reqid=7 GET  http://127.0.0.1:8081/actuator/health                                   [200]
```

- Leitura direta do banco depois dos 4 fetches: `global_status=ACTIVE`, `1 membership
  ativa, tenant victim-1790867022` — ou seja, os 204 do `PLATFORM_ADMIN` escreveram e os
  403 do `COMPANY_ADMIN` não escreveram.
- `list_console_messages` → **2 mensagens**, ambas log nativo de rede do browser:
  `401` (reqid=2, o `GET /favicon.ico` automático do browser) e `403` ×2 (reqid=3,4 — que
  são **a resposta correta**). Zero JavaScript da aplicação, zero tela branca, zero warning.
- `take_snapshot` → conteúdo renderizado com o veredito por cenário.
- `take_screenshot` → `harness/h3-green-403.png`.

### Tela de frontend: **NÃO EXISTE para estes endpoints — e eu declaro isso, não finjo que medi.**

Verifiquei no código: os dois endpoints são de `identity/web/internal`
(`UserController`), a API interna de ADMIN, e o frontend do projeto não tem rota de
bloqueio global de usuário. A evidência de H3 é, portanto, **API**: Network + Console +
leitura direta do banco + screenshot da tabela de veredito. Não medi tela porque não há
tela; dizer o contrário seria inventar medição.

---

## H4 — Avaliação contínua

### 4.1 Quem mais usa `USER_BLOCK` → ver item 4 acima. Nada estreitado.

### 4.2 Existe OUTRO caminho em `identity` que deixa um ator de tenant afetar uma `app_user` global?

**Sim. Três. Medi por execução, não por leitura de código.**
Log: `harness/h4-sweep-open-holes.log`. Mesmo ambiente, mesmo ator `COMPANY_ADMIN(X)`,
mesmo alvo cuja única membership é no tenant Y.

| # | Endpoint | Código | Resultado medido | Gravidade |
|---|---|---|---|---|
| **A-1** | `PUT /internal/users/{id}` | `USER_WRITE` (`all`) | **HTTP 200**, e o banco mudou: `name=Victim Admin` → `name=HIJACKED-BY-TENANT-X` | **P0 — escrita cross-tenant** |
| **A-2** | `GET /internal/users/{id}` e `GET /internal/users/filter` | `USER_READ` (`read`) | **HTTP 200** com o DTO completo da vítima; `filter` pagina a tabela **global** (5 `app_user`, 4 tenants) | **P1 — leitura cross-tenant / PII** |
| **A-3** | `POST /internal/users` | `USER_WRITE` (`all`) | **HTTP 201**, cria `app_user` global sem membership nenhuma | P2 |

Arquivo:linha de cada um:

- **A-1** `UserController.java:83-93` (`@PutMapping` + `@HasPermission("USER_WRITE")`)
  → `UserServiceImpl.update:167-194`, que resolve o alvo por
  `repository.findById(id)` — **sem filtro de company** — e grava `name`/`username`.
- **A-2** `UserController.java:71-81` (`@GetMapping("/{id}")`) e
  `UserController.java:120-134` (`@GetMapping("/filter")`)
  → `UserServiceImpl.findById:104-119` e `UserServiceImpl.findAll:142-163`.
  Ambos com `@HasPermission("USER_READ")`, e `USER_READ = read` **inclui**
  `COMPANY_ADMIN` (`PermissionCatalog.java:87`).
- **A-3** `UserController.java:53-69` → `UserServiceImpl.create:55-100`.

**Por que os três existiram em silêncio:** o único gate era a matriz L1, que testa
"papel **sem** o código → 403". `COMPANY_ADMIN` **tem** `USER_WRITE` e `USER_READ`, então
a matriz não tinha como acusar. Falta o gate que testa "papel **com** o código, sobre
recurso de outro tenant → recusado".

**Por que não corrigi aqui:** o escopo desta batch é, por instrução, **apenas o catálogo e
o uso dele nos dois endpoints de bloqueio global**. A-1 e A-2 não são uma linha de
catálogo — são uma checagem de posse do recurso dentro do `identity`, com decisão sobre o
que `findById`/`filter` devem devolver (o filtro de tenant já existe para
`company_user`; falta para `app_user`). Isso é SPEC própria. Registrei no Brain.

**Achado lateral honesto:** `@TenantScoped` na classe de `UserController` dá uma falsa
sensação de proteção — ele só exige `company_id` resolvido. Qualquer rota futura em
`/internal/users/**` nasce com essa mesma lacuna se não ganhar um guard de posse.

### 4.3 Demais eixos

- **Telas**: N/A — API interna, sem frontend (ver H3).
- **Regras de negócio**: o refusal é 403 uniforme via `PermissionInterceptor`, sem
  revelar existência do recurso — consistente com o anti-oracle do projeto.
- **Lógica**: a recusa ocorre em interceptador HTTP, acima do serviço; nenhum
  `@Transactional` é aberto no caminho recusado. `updated_at` intocado confirma que
  nada foi escrito. Sem N+1 introduzido (a mudança não toca repositório).
- **Performance**: nenhuma consulta nova. O rate limiter de `blockGlobal`
  (`10/min` por requester) fica **depois** do 403 agora — o ator sem permissão não
  consome cota de ninguém, o que é o comportamento correto.

---

## H5 — Encerramento e Brain

### Processos finalizados

```
$ lsof -nP -iTCP:8081 -sTCP:LISTEN -t
3065319 /home/joao/.sdkman/candidates/java/21.0.8-zulu/bin/java -XX:Ti…   <- dono conferido: AtlasEcmApplication deste projeto
$ xargs -r kill < /tmp/opencode/bg-pids-8081.txt

$ lsof -nP -iTCP:8081 -sTCP:LISTEN -t || echo "8081 free"
8081 free
$ lsof -nP -iTCP:5434 -sTCP:LISTEN -t || echo "5434 free"
5434 free
```

Usei `lsof -nP -iTCP:$PORT -sTCP:LISTEN -t` (com `-sTCP:LISTEN`), conferi o dono com
`ps -o pid,command` **antes** de matar, e matei por PID. **Nunca `pkill -f`.**

### O que fiz com o PostgreSQL

Subi `atlas-blockglobal-pg` (descartável, `-p 127.0.0.1:5434:5432`, banco `atlas_repro`
criado do zero, 27 migrations aplicadas) e **removi no fim**: `docker rm -f`. Container
ausente confirmado.

**`atlas_ecm` nunca foi tocado.** Não conectei ao container `atlas-ecm-postgres` (que
continua `Up 2 days`, sem porta publicada) nem ao `atlas-ecm-postgres-uxb` (exited há 43h,
também sem porta). Todo o tráfego foi para `127.0.0.1:5434/atlas_repro`.
**Não editei `docker-compose-postgresql.yml`.**

Portas declaradas de outro projeto (`:8080`, `:5173`) e `:5432`/`:5433`: **não tocadas** —
verificado que nada meu está escutando nelas.

### Brain

- `regras/projetos/atlas-ecm/acl/user-block-global-platform-only` — a regra: código de
  permissão segue o **escopo do recurso**, não a semântica da ação; `app_user`/`company`
  são globais.
- `regras/projetos/atlas-ecm/acl/user-global-row-cross-tenant` — os três furos **abertos**
  (A-1, A-2, A-3), com arquivo:linha e por que a matriz L1 não os pegava.

---

## Conclusão

### A brecha está fechada — e eu provei nos dois sentidos

**Existia:** `COMPANY_ADMIN` do tenant X, token emitido pelo `POST /internal/auth/login`
do próprio produto, `POST /internal/users/{id}/block-global` → **204**, e
`app_user.global_status = BLOCKED_GLOBAL` **lido direto no banco** de uma `app_user` cuja
única membership era no tenant Y. Idem `unblock-global` → 204 → `ACTIVE`. RED por teste:
6 falhas unit + 4 falhas de IT (`expected:<403> but was:<204>`).

**Fechou:** os mesmos 4 casos agora dão **403**, com `app_user.status` e
`app_user.updated_at` **inalterados** e **zero** eventos publicados; `PLATFORM_ADMIN`
continua com **204** e o banco mudando nos **dois** endpoints; `USER_BLOCK` no par
tenant-scoped continua `200` para `COMPANY_ADMIN` com o banco mudando.

### O que isso LIBERA

A cascata do ciclo `acl-root-admin-carrier-invariant` pode entrar. A razão está registrada
em `workflow-state.json`: sem cascade, cada tenant perde só aquele administrador; com
cascade (fazer `app_user.status <> ACTIVE` implicar nenhuma membership `ACTIVE` em nenhum
tenant), o mesmo ato de um `COMPANY_ADMIN` zeria o portador de raiz da pasta em **N tenants
de uma vez**. Esse vetor agora está fechado na origem — não há mais endpoint HTTP por onde
um ator de tenant produza `app_user.status <> ACTIVE`.

Com isso, a decisão de design da camada de recovery fica **sem a ambiguidade do ator**: o
`unblockGlobal` só tem quem é `PLATFORM_ADMIN`, o que casa com a sequência
`unblockGlobal → reinstate` ser fluxo de plataforma.

### O que CONTINUA bloqueado

1. **A-1 (`PUT /internal/users/{id}`, P0)** — escrita cross-tenant numa `app_user` global,
   **medida em 200 com o banco alterado**. Fora do escopo desta batch; precisa de SPEC.
2. **A-2 (`GET /internal/users/{id}` e `/filter`, P1)** — leitura cross-tenant / PII,
   **medida em 200**. Fora do escopo.
3. **A-3 (`POST /internal/users`, P2)** — criação de `app_user` global sem membership.
4. **Toda a cascata ainda não existe**: nada foi implementado em
   `suspension_source`, na porta de recovery, nem em `RootWriteGuard` /
   `RootAccessStateReaderImpl` / `node_grant`. Nenhuma migration criada.
5. **A decisão de restringir `unblock-global` continua sendo do responsável técnico.**
   Restringi os **dois** endpoints, como instruído. Se a decisão for afrouxar
   `unblock-global` para `USER_BLOCK`, é **uma linha** em `UserController.java:109` — mas
   registro o custo: devolver o desbloqueio a `COMPANY_ADMIN` reabre o mesmo overreach que
   este ciclo fecha, e quebraria
   `GlobalBlockPermissionTest.whenGlobalBlockCode_thenDistinctFromUserBlock` e
   `UserControllerIT.whenUnblockGlobalAsCompanyAdmin_thenForbidden`, que existem para
   travar exatamente isso.

### Estado

`harness_status` e `code_review_status` são campos do `orchestrator` — não editei
`workflow-state.json`.
