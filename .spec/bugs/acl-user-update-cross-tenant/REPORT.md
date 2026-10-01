# Relatório de Harness — `acl-user-update-cross-tenant` (BugFix, P0) · achado **A-1**

Ciclo: `acl-user-update-cross-tenant`, filho de `acl-block-global-tenant-boundary`
(`acl-secure-by-default`). Fase: **BugFix**.

Escopo tocado: **1 guarda de posse** em `identity/impl` + **1 collaborator de repositório**
+ a **segunda dimensão** da matriz L1. Testes: 1 unitário novo (10 casos), 1 IT novo
(12 casos), matriz L1 estendida (+2), 1 unitário pré-existente ajustado ao novo contrato.
**Nada** em A-2, A-3, `block-global`/`unblock-global`, cascata, `suspension_source`, porta
de recovery, `RootWriteGuard`, `RootAccessStateReaderImpl`, `node_grant`, migrations, SPEC,
ADR, `.agents/rules/`, `workflow-state.json`. Nenhuma migration criada. Nenhum Lombok.

---

## 0. A forma escolhida — e por que não precisei parar para perguntar

O briefing trazia três opções e avisava que, se alguma **mudasse o que um `COMPANY_ADMIN`
legítimo conseguia**, eu deveria parar. Investiguei antes de decidir, e a opção escolhida
**não move nada** — mas isso não é óbvio e precisa de prova, não de afirmação.

### A opção (b) — código novo `USER_WRITE_GLOBAL` platform-only — **estreitaria**

Seguindo o precedente de `d4da214` (`USER_BLOCK_GLOBAL → {PLATFORM_ADMIN}`), a correção
"óbvia" seria um código mais estreito. Eu **descartaria** ela, por evidência:

```
$ grep -rn "USER_WRITE" backend --include=*.java | grep -v /test/
CompanyUserController.java:122:    @HasPermission("USER_WRITE")   -> POST /internal/company-users
CompanyUserController.java:167:    @HasPermission("USER_WRITE")   -> PUT  /internal/company-users/{id}
CompanyUserController.java:260:    @HasPermission("USER_WRITE")   -> DELETE /internal/company-users/{id}
UserController.java:54:            @HasPermission("USER_WRITE")   -> POST /internal/users      (A-3)
UserController.java:84:            @HasPermission("USER_WRITE")   -> PUT  /internal/users/{id}  (A-1)
```

`CompanyUserServiceImpl.update:356-375` **também** grava `app_user.name` — para um membro do
próprio tenant, com `loadWithTenantCheck`. Ou seja: a renomeação legítima de `name` por
`COMPANY_ADMIN` **já tem** caminho tenant-scoped. **Mas `username` não.**

`UserUpdateDTO` tem `name` **e** `username`, e `username` é gravável **só** por
`PUT /internal/users/{id}` — `CompanyUserController.update` não o toca (o próprio
`@Operation` diz *"never password, status or tenant"*). Um código platform-only deixaria o
admin de tenant **sem** nenhum caminho para `username`: uma perda real de capacidade
legítima. Isso **é** decisão de produto, e teria exigido parar e perguntar.

### A opção escolhida — (a) guarda de posse no serviço

`CompanyUserRepository.existsByCompanyIdAndUserId` **já existia**
(`CompanyUserRepository.java:23-34`, JPQL parametrizado). Nenhuma consulta nova foi
inventada; nenhuma migration.

```java
private void requireTargetWithinCallerTenant(UUID userId) {
    if (CompanyContext.isPlatformAdmin()) {
        return;
    }
    UUID currentCompanyId = CompanyContext.getCurrentCompanyId();
    if (currentCompanyId != null
            && companyUserRepository.existsByCompanyIdAndUserId(currentCompanyId, userId)) {
        return;
    }
    throw new UserNotFoundException("User not found");
}
```

Chamada em `UserServiceImpl.update:192`, **depois** da checagem de existência e **antes** da
primeira mutação.

**O que isso não move:**

| Ator | Antes | Depois |
|---|---|---|
| `COMPANY_ADMIN(X)` → membro de X | 200 | **200** (mesmo) |
| `COMPANY_ADMIN(X)` → pessoa em X **e** Y | 200 | **200** (mesmo) |
| `COMPANY_ADMIN(X)` → `username` de membro de X | 200 | **200** (mesmo) |
| `PLATFORM_ADMIN` → qualquer `app_user` | 200 | **200** (mesmo) |
| `COMPANY_ADMIN(X)` → usuário de Y | **200** | 404 (**a brecha**) |
| `COMPANY_ADMIN(X)` → usuário sem membership | **200** | 404 (**a brecha**) |

As quatro primeiras linhas são o motivo de não ter parado: **nenhuma capacidade legítima
mudou**. As duas últimas são exatamente a brecha, e fechar a brecha *é* o pedido.

### `PLATFORM_ADMIN` mantém alcance global — e isso **não** é ampliação

Antes ele já alcançava qualquer `app_user` (tem `USER_WRITE`). O guard só o isenta, logo:
zero mudança. E `d4da214` já reservou ao plataforma exatamente esse escopo com
`USER_BLOCK_GLOBAL`. Sem a isenção, a plataforma perderia o **único** caminho para corrigir
um usuário sem tenant — `PUT /internal/company-users/{id}` exige `company_user.id` e não
serve.

**Achado colateral real e desejável:** o `PLATFORM_ADMIN` que o produto emite *sem*
`companyId` sai com `company_id = null` (`AuthServiceImpl.resolveLoginWithoutCompany:276-278`
devolve `companyUser = null`), e `@TenantScoped` barra **toda** rota. Como o guard consulta
`CompanyContext.getCurrentRoles()`, esse token fica sujeito a escopo quando o alvo tem
tenant, e passa direto quando o alvo é global. É o comportamento certo, e documentado no
Brain.

### Anti-oracle: `404`, e sem o id

`UserNotFoundException("User not found")` — **mesma classe, mesmo corpo** do caminho "não
existe", e **sem ecoar o id**. Isso levou a uma correção real: a mensagem original era
`"User not found: " + id`. Eu escrevi o teste de anti-oracle comparando duas sondas com ids
diferentes, e ele **nunca passaria** — porque o id ecoado é justamente o oráculo. Um tenant
que compara duas sondas descobre qual id existe. `checkTenantAccess` (o equivalente de
`company_user`) jádrops o id pelo motivo certo; `app_user` não, e a incoerência estava
exatamente na fronteira. Removi o id dos **dois** caminhos.

Não usei `403`: `TenantResourceNotFoundException` e `UserNotFoundException` são ambos 404, e
usar a mesma classe do "não encontrado" é o que torna a indistinibilidade garantida em vez de
acidental.

---

## 1. RED — reprodução ANTES da correção

Ambiente: container descartável `atlas-usrupdate-pg` em `127.0.0.1:5434` (banco
`atlas_repro` do zero, 27 migrations) + backend real `AtlasEcmApplication` em
`127.0.0.1:8081`. **Dois tenants disjuntos**, semeados em SQL. Token do `COMPANY_ADMIN`
emitido **pelo próprio produto**, via `POST /internal/auth/login` público (bcrypt real +
carga real de `company_user_role`). Script: `harness/repro-user-update.sh`.

Ids **fixos** de propósito, para o par red/green ser comparável linha a linha:

```
tenant X (attacker) company=a1000000-…-0001 user=a1000000-…-0011 membership=…-0021
tenant Y (victim)   company=a1000000-…-0002 user=a1000000-…-0012 membership=…-0022
multi-tenant person user=a1000000-…-0014 memberships=…-0024 (X) + …-0025 (Y)
no-membership person user=a1000000-…-0015   (0 memberships, de propósito)

COMPANY_ADMIN(X) token: roles=['COMPANY_ADMIN'] company_id=a1000000-…-0001 sub=a1000000-…-0011
```

Prova de posse, lida do banco:

```
victim ACTIVE memberships in tenant X: 0
victim ACTIVE memberships total:       1
multi  memberships:  a1000000-…-0001, a1000000-…-0002
orphan memberships:  0
```

**O RED** (`harness/repro-red-http-VERIFIED.log`, código de produção intacto):

```
--- [4] BREACH: COMPANY_ADMIN of tenant X renames the app_user of tenant Y ---
  COMPANY_ADMIN(X) PUT /internal/users/{victim}    -> HTTP 200
  DB app_user …-0012 name=HIJACKED-BY-TENANT-X   <<< o banco mudou

--- [5] app_user with NO membership in any tenant ---
  COMPANY_ADMIN(X) PUT /internal/users/{orphan}    -> HTTP 200
  DB app_user …-0015 name=HIJACKED-ORPHAN
```

### RED por teste

**Unit** — `./mvnw test -pl identity/impl -Dtest='UserUpdateTenantBoundaryTest,UserServiceImplTest'`
→ `Tests run: 19, Failures: 4, Errors: 4` (log `harness/red-unit.log`).

Detalhe que vale mais que as falhas: **quatro** desses erros são
`UnnecessaryStubbingException` em `existsByCompanyIdAndUserId` — o Mockito prova,
independentemente, que hoje **aquela consulta nunca é feita**.

**IT** — `./mvnw verify -pl bootstrap -Pintegration -Dit.test=GlobalUserUpdateTenantBoundaryIT`
→ `Tests run: 12, Failures: 5`, todas `Status expected:<404> but was:<200>`:

```
whenCompanyAdminRenamesVictimOfOtherTenant_then404AndDatabaseUntouched
whenTargetHasNoMembershipAtAll_thenRefused
whenCrossTenantRenameRefused_thenNoWriteAtAll
whenCrossTenant_thenResponseIndistinguishableFromMissing
whenCrossTenantRenameRefused_thenNoCrossTenantSideEffectOnMembership
```

Os **7 controles já passavam antes** — e é isso que os torna valiosos: os mesmos testes que
exigem 404 cross-tenant exigem 200 + mudança no banco para o caso legítimo. Não são
trivialmente verdadeiros.

---

## 2. GREEN — depois da correção

Diff de produção: `UserServiceImpl.java`, **+61/−3**. Um campo, uma assinatura, uma
chamada, um método privado, e a mensagem de "não encontrado" sem id.

**GREEN por execução real, mesmo script, mesmo fixture**
(`harness/repro-green-http-VERIFIED.log`):

```
[4] COMPANY_ADMIN(X) PUT /internal/users/{victim}    -> HTTP 404
    DB name=Victim Admin                              (recusado ANTES de escrever)
[5] COMPANY_ADMIN(X) PUT /internal/users/{orphan}    -> HTTP 404
    DB name=No Membership Person
[6] COMPANY_ADMIN(X) PUT /internal/users/{colleague} -> HTTP 200   DB name=Colleague Renamed By X
[7] COMPANY_ADMIN(X) PUT /internal/users/{multi}     -> HTTP 200   DB name=Renamed By Tenant X
    COMPANY_ADMIN(Y) PUT /internal/users/{multi}     -> HTTP 200   DB name=Renamed By Tenant Y
[8] PLATFORM_ADMIN  PUT /internal/users/{victim}     -> HTTP 200   DB name=Renamed By Platform
    PLATFORM_ADMIN  PUT /internal/users/{orphan}     -> HTTP 200   DB name=Renamed Orphan By Platform
[9] victim of another tenant  -> {"message":"User not found","status":404}
    id that does not exist    -> {"message":"User not found","status":404}
    IDENTICAL
[10] DB updated_at: ... (was: ...) -> UNCHANGED, o UPDATE nunca rodou
[11] COMPANY_ADMIN(Y) PUT /internal/users/{victim}   -> HTTP 200   (a vítima é membro de Y)
```

**Par red/green comparável linha a linha** com o guard desligado
(`harness/repro-red-http-SAME-FIXTURE.log`), para nenhuma duda de que é o guard que fecha:

| Cenário | guard off | guard on |
|---|---|---|
| `[4]` cross-tenant | **200**, `HIJACKED-BY-TENANT-X` | **404**, `Victim Admin` |
| `[5]` sem membership | **200**, `HIJACKED-ORPHAN` | **404**, inalterado |
| `[6]` membro do próprio tenant | 200 | 200 |
| `[7]` multi-tenant, de X e de Y | 200 / 200 | 200 / 200 |
| `[8]` plataforma | 200 / 200 | 200 / 200 |
| `[9]` anti-oracle | **DIFFERENT** | **IDENTICAL** |
| `[10]` `updated_at` | **MOVED** | **UNCHANGED** |

### "A recusa acontece antes de qualquer escrita" — qual prova, e por quê

**Mockito — e é a prova correta aqui**, o oposto do caso irmão. Em `d4da214` a recusa
acontecia no `PermissionInterceptor` (filtro HTTP, **acima** do serviço), então
`verify(never())` passaria mesmo com o serviço vulnerável — e o relatório anterior disse
exatamente isso. Aqui a recusa está **no serviço**, na mesma chamada, **antes** de
`repository.update(...)`:

```java
verify(userRepository, never()).update(any(UserEntity.class));
```

Um `never()` no repositório, com o guard presente, **não** pode ser satisfazido por
short-circuit de interceptor: o serviço é chamado. E o IT confirma por banco, com
`updated_at` **intocado** — um `UPDATE` executado, mesmo gravando o mesmo valor, moveria a
coluna.

### GREEN por teste

| Alvo | Antes | Depois |
|---|---|---|
| `UserUpdateTenantBoundaryTest` (novo, unit) | 4 falhas + 4 erros | **10/10** |
| `GlobalUserUpdateTenantBoundaryIT` (novo, IT) | 5 falhas / 12 | **12/12** |
| `L1EnforcementIT` | 35/35 | **37/37** |
| `UserServiceImplTest` (pré-existente, ajustado) | 9/9 | **9/9** |

`UserServiceImplTest.whenUpdate_thenReturnSuccess` **afirmava a brecha implicitamente** —
passava com `update` evitando `CompanyContext` inteiro. Corrigi o ** ator** (contexto + tenant
+ membership), não a asserção.

---

## 3. A causa raiz: a matriz L1 tinha uma dimensão só

`L1EnforcementIT.matrix25` afirmava *"papel **sem** o código → 403"*. `COMPANY_ADMIN`
**tem** `USER_WRITE` e `USER_READ` (`PermissionCatalog:94` e `:93`, conjunto `all`/`read`),
então a matriz **não tinha como** acusar A-1, A-2 nem A-3. Um código de permissão concede um
**papel**; não diz **quais linhas** o titular pode tocar.

Adicionei a **segunda dimensão**, `globalScopeMatrix`, onde uma linha significa: *o papel
**tem** o código, logo a recusa **tem** de vir do escopo do recurso*. Só endpoint **fechado**
entra — os furos abertos ficam **declarados** em `KNOWN_OPEN_GLOBAL_ROW_HOLES`
(`GET /internal/users/{id}`, `GET /internal/users/filter`, `POST /internal/users`), e
`whenGlobalRowMatrix_thenOpenHolesAreDeclaredAndUnclaimed` **falha** se um endpoint for ao
mesmo tempo fechado e declarado aberto. A dívida não sobrevive em silêncio dentro do código:
fechar A-2 ou A-3 quebra o teste e força a lista a encolher.

A matriz de 26 linhas ficou **intocada** — nenhuma aserção relaxada, nenhuma linha trocada
por caso mais frouxo.

### Um verde falso meu, e o que ele me ensinou

Minha primeira versão da linha de escopo mandava corpo **vazio** e afirmava
`is4xxClientError()`. **Passou.** Desliguei o guard de produção para testar se o gate tinha
dentes — e **continuou passando**. Causa: `UserUpdateDTO.name` é `@NotBlank`, então `@Valid`
recusava com 4xx **antes do serviço rodar**. O gate provava "a requisição falha", não "o
escopo recusa".

Corrigi para corpo válido + `isNotFound()` exato, e **reprovado sob mutação**:

```
L1EnforcementIT.whenRoleHoldsCodeButActsOutOfScope_thenRefusedAndNothingWritten
   Status expected:<404> but was:<200>          (guard desligado)
```

O mesmo modo de falha contaminou a **primeira** medição de H3: `legit_same_tenant` deu 404
porque o token de tenant tinha `company_id = null`, e o par anti-oracle saiu "IDENTICAL" por
dois 404 **errados**. Refiz com um `COMPANY_ADMIN` **puro** do tenant X (nenhum role
`PLATFORM_*`). Registrei como regra global no Brain: *um gate que passa com a correção
desligada não é gate.*

---

## 4. Varredura — outros caminhos sem escopo de tenant em `UserServiceImpl`

Portão de herança **antes** de escrever teste com Mockito: `UserServiceImpl implements
UserService` (só interface) — **sem** subclasse, **sem** decorador, **sem** `@Primary`,
nenhum `extends UserServiceImpl` no repositório. `update` tem **um** chamador de produção:
`UserController:91`. `registration` usa `userService.create`, nunca `update`. Logo a guarda
não quebra fluxo interno nenhum.

Leitura global de `app_user` dentro de `UserServiceImpl`, por arquivo:linha:

| # | Método | Linha | Estado |
|---|---|---|---|
| 1 | `create` | `:61` → `repository.existsByEmailLower` `:77`, `save` `:94` | **A-3 ABERTO** |
| 2 | `findById` | `:110` → `findById` `:115` | **A-2 ABERTO** |
| 3 | `findByEmail` | `:129` → `findByEmailLower` `:134` | **sem chamador** (ver abaixo) |
| 4 | `findAll` | `:148` → `findAll` `:151` | **A-2 ABERTO** |
| 5 | `update` | `:173` → `findById` `:179`, `update` `:203` | **FECHADO** (guarda `:192`) |
| 6 | `blockGlobal` | `:253` → `findById` `:261`, `update` `:268` | fechado em `d4da214` (código platform-only) |
| 7 | `unblockGlobal` | `:279` → `findById` `:281`, `update` `:288` | fechado em `d4da214` |

`findByEmail` (`:129`) é a única leitura global **sem** rota HTTP: `grep` em todo o backend
não achou chamador fora da própria interface e da implementação. Não é superfície
alcançável hoje — registro mesmo assim.

### Confirmação explícita: A-2 e A-3 continuam abertos

```
$ grep -n "HasPermission" .../controller/UserController.java
 54:    @HasPermission("USER_WRITE")   -> POST /internal/users        (A-3, aberto)
 72:    @HasPermission("USER_READ")    -> GET  /internal/users/{id}   (A-2, aberto)
 84:    @HasPermission("USER_WRITE")   -> PUT  /internal/users/{id}   (A-1, fechado)
 96:    @HasPermission("USER_BLOCK_GLOBAL")
109:    @HasPermission("USER_BLOCK_GLOBAL")
121:    @HasPermission("USER_READ")    -> GET  /internal/users/filter (A-2, aberto)
```

Não toquei em A-2 nem A-3, não os "resolvi" por acidente, e não os escondi: estão no
registro executável do L1 e no Brain.

---

## H1 — Suite completa

- Comando: `cd backend && ./mvnw clean install -Dintegration.test.skip=false -Pintegration`
- **Exit code: 0** · **`[INFO] BUILD SUCCESS`** · log `harness/h1-suite.log` (sem o sufixo `-VERIFIED` que D-1 usa — dívida de registro)

| Camada | Testes | Fail | Err | Skip |
|---|---|---|---|---|
| Unit (Surefire, 16 módulos) | 948 | 0 | 0 | 0 |
| IT (Failsafe, `bootstrap`, PostgreSQL 16 Testcontainers) | 699 | 0 | 0 | 0 |
| **TOTAL DECLARADO** | **1647** | **0** | **0** | **0** |

> ### ⚠️ Correção de registro (2026-10-01, code review) — o TOTAL de 1647 **não reconcilia** com o log
>
> O número **1647** acima **não é reproduzível** do log `harness/h1-suite.log` (sem o sufixo `-VERIFIED` que D-1 usa — dívida de registro) por nenhum método
> de contagem. Em Maven multi-módulo o total depende do método, e o método não estava declarado:
>
> | Método | D-1 (`h1-suite-VERIFIED.log`) | D-2 (`h1-suite.log`) | Delta |
> |---|---|---|---|
> | soma das linhas por **classe** | 1550 | **1574** | **+24** |
> | soma das linhas por **módulo** | — | 1775 | — |
> | **declarado no report** | 1651 | **1647** | **−4** ❌ |
>
> **O que é sólido e verificado duas vezes, de forma independente:** o conjunto de classes de teste
> **não perdeu nada**. `comm -23` do conjunto de classes de teste de D-1 contra o de D-2 é
> **VAZIO** — zero classes removidas, nada absorvido, nada reestruturado. As duas únicas diferenças
> são **adições**:
>
> ```
> br.com.fusionlf.ecm.bootstrap.it.security.GlobalUserUpdateTenantBoundaryIT
> br.com.fusionlf.ecm.identity.impl.service.UserUpdateTenantBoundaryTest
> ```
>
> 182 classes → 184 classes, **delta +24 por dois métodos independentes** (o do review, 1651→1675, e
> o deste documento, 1550→1574 — ambos +24). `L1EnforcementIT` já existia e ganhou casos, então não
> aparece como classe nova.
>
> **Conclusão: a suíte CRESCEU. Nenhuma cobertura foi perdida.** O que estava errado era o **número
> absoluto transcrito**, e ele afirmava uma regressão que não existe — o que levou o orquestrador a
> investigar uma regressão inexistente e o code-reviewer a gastar o achado 🟡 1 inteiro nisso.
>
> **Lição, que vale mais que o número:** em reactor multi-módulo, **todo número de suíte precisa do
> método com que foi medido**. Sem o método, o número não é auditável — e um número não auditável é
> pior que nenhum, porque afirma uma verdade que ninguém pode conferir.

Casos deste bug: `UserUpdateTenantBoundaryTest` 10/0/0/0 · `GlobalUserUpdateTenantBoundaryIT`
12/0/0/0 · `L1EnforcementIT` 37/0/0/0 · `UserServiceImplTest` 9/0/0/0.

`grep -cE "@Disabled|@Ignore"` → **0**. `grep -cE "assumeTrue|Assumptions\."` → **0**.
**Falhas: nenhuma.**

Reactor **inteiro**, nunca `-pl bootstrap` sozinho: instalei `identity/impl` e
`identity/web/internal` com `-am` antes de cada avaliação `-pl bootstrap`, porque o verde
stale já enganou uma vez neste ciclo.

## H2 — Débito pré-existente

**0.** Medido antes de tocar produção: na árvore virgem, `./mvnw verify -pl bootstrap
-Pintegration` verde; as únicas falhas foram as que **eu** provoquei ao escrever os testes
novos. Débito que introduzi: 1 — a linha de escopo do L1 com verde falso (seção 3),
corrigida e provada sob mutação.

## H3 — E2E / navegador real

Postgres descartável `:5434` + backend real `:8081` + Chrome DevTools (MCP declarado em
`mcp.required`).

- `new_page http://127.0.0.1:8081/actuator/health` → snapshot
  `{"groups":["liveness","readiness"],"status":"UP"}`.
- `evaluate_script` — `fetch` **same-origin**, tokens emitidos por `POST /internal/auth/login`:

```json
{"tokens":{"adminX":"COMPANY_ADMIN @ a1000000-…-0001",
           "platform":"PLATFORM_ADMIN,COMPANY_ADMIN @ a1000000-…-0001"},
 "breach_cross_tenant":     {"status":404,"body":"{\"message\":\"User not found\",\"status\":404}"},
 "no_membership_target":   {"status":404,"body":"{\"message\":\"User not found\",\"status\":404}"},
 "legit_same_tenant":      {"status":200},
 "multi_tenant_from_X":    {"status":200},
 "multi_tenant_from_Y":    {"status":200},
 "platform_other_tenant":  {"status":200},
 "platform_no_membership": {"status":200},
 "anti_oracle_cross":      {"status":404,"body":"{\"message\":\"User not found\",\"status\":404}"},
 "anti_oracle_missing":    {"status":404,"body":"{\"message\":\"User not found\",\"status\":404}"}}
```

- `list_network_requests`: 3 `POST /internal/auth/login` 200; `PUT …/…-0012` 404 (cross-tenant),
  `…-0015` 404 (sem membership), `…-0013` **200** (legítimo), `…-0014` **200** de X e **200**
  de Y (multi-tenant), `…-0012` **200** e `…-0015` **200** pela plataforma, e o par anti-oracle
  404/404.
- `list_console_messages` → **2 entradas**, ambas log nativo de rede do browser: `401` (o
  `GET /favicon.ico` **automático** do browser, confirmado em `list_network_requests` como
  `reqid=2`, única requisição fora de fetch/xhr/document) e `404` ×10 — que são **a resposta
  correta**. Zero JavaScript da aplicação, zero warning.
- Leitura direta do banco depois: só os renomes legítimos; **0** linhas com nome `HIJACKED%`.
- `take_screenshot` → `harness/h3-evidence.png`.

### Tela de frontend: **NÃO EXISTE para este endpoint — e declaro, não finjo**

`PUT /internal/users/{id}` é da API interna de admin (`identity/web/internal`); o frontend do
projeto não tem rota de edição de usuário global. A evidência de H3 é, portanto, **API**:
Network + Console + leitura direta do banco + screenshot. Não medi tela porque não há tela.

## H4 — Avaliação contínua

**Telas**: N/A (API interna, sem frontend).

**Regras de negócio**: o alvo **sem nenhuma membership** é recusado — medido em `[5]` e
`whenTargetHasNoMembershipAtAll_thenRefused`. Era o caso que a constraint apontava como
armadilha, e o guard o trata por omissão da membership, não por caso especial.

**Lógica**: a guarda é uma consulta a mais no caminho de escrita — `SELECT COUNT(cu) … WHERE
companyId = :companyId AND userId = :userId`, indexável, sem N+1. Ela fica **depois** da
checagem de existência, então um id inexistente não paga a consulta (provado por
`verify(companyUserRepository, never())` em `whenTargetMissing_thenNotFoundWithoutScopeQuery`).
A checagem de posse usa **existência de membership**, não o papel — é o que deixa o
multi-tenant funcionar dos dois lados.

**Performance**: nenhuma mudança de plano de execução; uma consulta `COUNT` indexada por
`update`, e apenas no caminho de escrita.

**Achado lateral útil:** `checkTenantAccess` (de `company_user`) dá a **exceção** de
plataforma apenas no `checkInviteAccess` (onboarding, ADR-015) e **não** em
`checkTenantAccess`. `update` dá a **`PLATFORM_ADMIN`**. Não é incoerência: `app_user` é
linha **global**, e um operador de plataforma precisa alcançar linha global. Está
documentado no método.

## H5 — Encerramento e Brain

```
$ lsof -nP -iTCP:8081 -sTCP:LISTEN -t
3182278 java   <- dono conferido: …/atlas-ecm/backend/bootstrap/target/classes … AtlasEcmApplication
$ kill 3182278
$ lsof -nP -iTCP:8081 -sTCP:LISTEN -t || echo "8081 free"
8081 free

port 8081 : free      port 5434 : free
port 8080 : free      port 5173 : free
port 5432 : free      port 5433 : free
```

Usei `lsof -nP -iTCP:$PORT -sTCP:LISTEN -t`, conferi o dono com `ps` **antes** de matar, e
matei por PID. **Nunca `pkill -f`**, nunca a variante por command line.

Uma armadilha real deste ciclo: **o primeiro boot subiu em `:8080`** — porta do `hive` —
porque eu não passei `server.port`. Detectado pelo `lsof`, dono conferido
(`AtlasEcmApplication` **deste** projeto), morto por PID e relançado em `:8081`. O `hive`
não estava no ar e não foi tocado; `:8080` está livre.

### O que fiz com o PostgreSQL

Subi `atlas-usrupdate-pg` (descartável, `-p 127.0.0.1:5434:5432`, banco `atlas_repro` do
zero, 27 migrations) e **removi no fim** (`docker rm -f`; 0 containers remanescentes).

**`atlas_ecm` nunca foi tocado.** Não conectei ao container `atlas-ecm-postgres` (que segue
`Up 2 days (healthy)`, sem porta publicada) nem ao `atlas-ecm-postgres-uxb` (inexistente
nesta máquina). Todo tráfego foi para `127.0.0.1:5434/atlas_repro`. **Não editei
`docker-compose-postgresql.yml`** (`git status --porcelain docker/` → 0 mudanças).

### Brain

- `regras/atlas-ecm/acl/user-update-possession-not-permission-code` — a regra: **código de
  permissão concede papel, não escopo**; `block-global` era caso de código, `PUT /users/{id}`
  é caso de posse; por que (b) estreitaria `username`; o anti-oracle sem id; as duas
  armadilhas de verde falso.
- `regras/atlas-ecm/acl/user-global-row-cross-tenant` — A-1 marcado **fechado**; A-2/A-3
  **abertos** com arquivo:linha; a mesma técnica resolve os três; o registro executável.
- `regras/testing/gate-must-fail-when-fix-disabled` (escopo `global`) — *um gate que passa
  com a correção desligada não é gate*, com o checklist de 4 pontos.

## Conclusão

### A brecha está fechada — provada nos dois sentidos

**Existia:** `COMPANY_ADMIN` do tenant X, token do `POST /internal/auth/login` do produto,
`PUT /internal/users/{victim-Y}` → **200**, e `app_user.name` = `HIJACKED-BY-TENANT-X`
**lido direto do banco**. Idem para um usuário sem membership nenhuma. RED por teste:
4 falhas + 4 erros unit (incluindo `UnnecessaryStubbing` provando que a consulta de escopo
nunca era feita) e 5 `expected:<404> but was:<200>` de IT.

**Fechou:** os mesmos casos dão **404**, com `name` **e** `updated_at` intocados; o alvo sem
membership é recusado; `COMPANY_ADMIN` continua **200** em membro do próprio tenant e em
pessoa de **vários** tenants, **dos dois lados**; `PLATFORM_ADMIN` continua **200** em
qualquer `app_user`, inclusive sem tenant; `PUT /internal/company-users/{id}` — o caminho
tenant-scoped vizinho — continua **200** e continua gravando `app_user.name`.

### O que isso LIBERA

O **A-1** sai da lista: não existe mais endpoint HTTP por onde um ator de tenant escreva
numa `app_user` global. Com A-1 e o `block-global` de `d4da214` fechados, o vetor de
"um `COMPANY_ADMIN` de X altera o estado global de uma pessoa que é de Y" está fechado nas
**duas** escritas que existiam.

### O que CONTINUA bloqueado

1. **A-2** (`GET /internal/users/{id}` e `/filter`, P1, PII cross-tenant) — **aberto**.
   Precisa de decisão de produto sobre o que `filter` deve devolver.
2. **A-3** (`POST /internal/users`, P2, cria `app_user` sem membership) — **aberto**.
   Precisa de decisão: negar criação solta, ou exigir `companyId` do contexto.
3. **Toda a cascata** ainda não existe: `suspension_source`, porta de recovery,
   `RootWriteGuard` / `RootAccessStateReaderImpl` / `node_grant`. Nenhuma migration criada.
4. **A-1 fechado só para `update`.** `UserServiceImpl.create` e os dois `blockGlobal`
   continuam sem guarda de posse **no serviço** — os `blockGlobal` estão protegidos por código
   de permissão, o que é suficiente para eles, mas é um padrão **diferente** do adopted aqui.
   Vale registrar: dois mecanismos de defesa coexistem agora em `identity`, e um endpoint
   novo em `/internal/users/**` precisa saber qual dos dois usar.

`harness_status` e `code_review_status` são campos do `orchestrator` — não editei
`workflow-state.json`.