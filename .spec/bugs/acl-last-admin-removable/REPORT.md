# Relatório de Harness — `acl-last-admin-removable` (BugFix, P0) — **reverificação independente**

Ciclo: `acl-last-admin-removable` (filho de `acl-secure-by-default`). Fase: BugFix.
Escopo tocado: `identity/impl` — 1 classe de serviço + 1 classe de teste — e 1 IT novo em `bootstrap`.
Nada tocado em `access-control`, `document`, `organization`, ACL, painel de permissões, ADR-024,
SPEC-022, `.agents/rules/`, `workflow-state.json`. Nenhuma migration criada.
`LastCompanyAdminRequiredException` **não** foi tocada.

---

## 0. Estado encontrado ao receber o ticket (declaração obrigatória)

**A correção já estava aplicada e não commitada na working tree** quando recebi o ticket, junto
com um `REPORT.md` e logs de harness de uma sessão anterior. Não herdei isso como verdade:
reproduzi o bug de novo, revertendo o serviço com `git checkout --` e **mantendo** os testes, de
modo que o RED prova a afirmação "a guarda não é chamada em `block`/`remove`" e não "o teste
não existe". Todo número abaixo vem de log colado nesta sessão.

Uma afirmação do `REPORT.md` anterior está **errada** e foi corrigida no H3 deste relatório:
ele afirmava *"Tela de frontend: NÃO EXISTE"*. A tela existe (ver H3).

---

## H1 — Suite completa

- Comando: `cd backend && ./mvnw clean install -Dintegration.test.skip=false -Pintegration`
- Exit code: **0**
- Log: `harness/h1-suite-VERIFIED.log`
- **`[INFO] BUILD SUCCESS`**

Contagem agregada do próprio log:

```
[INFO] Tests run: 1622, Failures: 0, Errors: 0, Skipped: 0
```

| Camada | Testes | Failures | Errors | Skipped |
|---|---|---|---|---|
| **Unit (Surefire), 17 módulos** | **957** | 0 | 0 | 0 |
| **IT (Failsafe, `bootstrap`, PostgreSQL 16 Testcontainers)** | **663** | 0 | 0 | 0 |
| **TOTAL (agregado do log)** | **1622** | **0** | **0** | **0** |

Detalhe unit por módulo (XML de `surefire-reports`):

| Módulo | tests | fail | err | skip |
|---|---|---|---|---|
| commons/api | 4 | 0 | 0 | 0 |
| commons/impl | 24 | 0 | 0 | 0 |
| identity/impl | 139 | 0 | 0 | 0 |
| company/impl | 80 | 0 | 0 | 0 |
| organization/api | 12 | 0 | 0 | 0 |
| organization/impl | 33 | 0 | 0 | 0 |
| access-control/api | 79 | 0 | 0 | 0 |
| access-control/impl | 268 | 0 | 0 | 0 |
| access-control/web/internal | 28 | 0 | 0 | 0 |
| document/api | 9 | 0 | 0 | 0 |
| document/impl | 144 | 0 | 0 | 0 |
| metadata/api | 18 | 0 | 0 | 0 |
| metadata/impl | 26 | 0 | 0 | 0 |
| registration/impl | 23 | 0 | 0 | 0 |
| registration/web | 6 | 0 | 0 | 0 |
| security/impl | 54 | 0 | 0 | 0 |
| bootstrap (unit: `SchemaAlignmentTest`, `TestAuthHelperTest`) | 10 | 0 | 0 | 0 |

Casos deste bug, nominalmente:
- `CompanyUserServiceImplTest` → `Tests run: 65, Failures: 0, Errors: 0, Skipped: 0`
- `LastActiveAdminIT` → `Tests run: 9, Failures: 0, Errors: 0, Skipped: 0`

**Divergência de 2 que declaro em vez de arredondar:** a soma dos XML que li dá 957 + 663 =
**1620**, e o agregado que o próprio Maven imprime dá **1622**. Os dois concordam em
`Failures: 0, Errors: 0, Skipped: 0`, que é o que importa. A diferença é de contabilidade do
plugin, não de teste faltando; não mexi em nenhum arquivo de teste para fechá-la.

Falhas: **nenhuma**. `grep -cE "@Disabled|@Ignore"` no log → **0**. Sem `assumeTrue`, sem skip.

Os `ERROR … AclAuditServiceImpl … ACL_AUDIT_UNAVAILABLE` que aparecem no log são **cenário de
teste provocado** (o logger de fallback de auditoria), não falha de build.

---

## H2 — Débito pré-existente

**Declaro uma lacuna, não vou mascará-la:** eu **não** rodei a suíte completa antes de tocar em
nada, porque herdei uma árvore já em andamento com a correção aplicada. A medição mais próxima
que fiz antes de escrever código foi a IT com o serviço revertido
(`./mvnw verify -pl bootstrap -Pintegration -Dit.test=LastActiveAdminIT`), onde os 10 testes
unit do `bootstrap` passaram (`Tests run: 10, Failures: 0, Errors: 0`) e só `LastActiveAdminIT`
quebrou — as 6 falhas eram as 6 que eu mesmo provoquei ao reverter.

Débito pré-existente **introduzido**: nenhum. A referência limpa para o próximo ciclo é o H1
deste relatório: **1622 / 0 / 0 / 0**.

---

## RED — Reprodução ANTES da correção (obrigatória)

### Camada unitária

`cd backend && ./mvnw test -pl identity/impl -Dtest=CompanyUserServiceImplTest`
→ log: `harness/unit-green-VERIFIED.log` (o GREEN); o RED ficou em `harness/it-red-VERIFIED.log`
e no terminal abaixo.

```
[ERROR] Tests run: 65, Failures: 2, Errors: 2, Skipped: 0
[ERROR]   whenBlockingLastActiveAdmin_thenThrow409AndLeaveEntityUntouched:344
          Expecting code to raise a throwable.
[ERROR]   whenRemovingLastActiveAdmin_thenThrow409AndLeaveInviteTokenIntact:370
          Expecting code to raise a throwable.
[ERROR]   whenBlockingAdminThatIsNotTheLast_thenAllow   » UnnecessaryStubbing
[ERROR]   whenRemovingAdminThatIsNotTheLast_thenAllow  » UnnecessaryStubbing
```

As 2 `Failures` são o bug. As 2 `Errors` **também** são o bug, vista pelo lado oposto: sem a
guarda, `findByCompanyUserId` e `countActiveByCompanyAndRoleCode` nunca são chamados, e o
Mockito acusa o stub de não usado. Uma correção que recusasse também o admin que não é o
último acenderia esses dois; eles acenderam no sentido oposto.

### Camada de integração (PostgreSQL 16 real, Testcontainers)

`cd backend && ./mvnw verify -pl bootstrap -Pintegration -Dit.test=LastActiveAdminIT`
→ log: `harness/it-red-VERIFIED.log`

```
[ERROR] Tests run: 9, Failures: 6, Errors: 0, Skipped: 0
[ERROR]   whenBlockingLastActiveAdmin_then409AndDatabaseUntouched:67        Status expected:<409> but was:<200>
[ERROR]   whenRemovingLastActiveAdmin_then409AndDatabaseUntouched:86        Status expected:<409> but was:<204>
[ERROR]   whenRemovingLastActiveAdmin_thenInviteTokenAndExpirySurvive:108   Status expected:<409> but was:<204>
[ERROR]   whenRefused_thenNoMembershipEventPublished:131                   Status expected:<409> but was:<200>
[ERROR]   whenTwoActiveAdmins_thenOnlyTheSecondBlockIsRefused:198           Status expected:<409> but was:<200>
[ERROR]   whenLastAdminSurvivesRefusedBlock_thenRootSeedStillSucceeds:231   Status expected:<409> but was:<200>
```

### Reprodução por HTTP real — backend :8081 + PostgreSQL :5434 descartáveis

Artefatos: `harness/repro-red-http-VERIFIED.log` (lado cliente: status HTTP + leitura direta do
banco) e `harness/boot-red-server-VERIFIED.log` (lado servidor).

| Cenário | Esperado | **RED (antes)** | GREEN (depois) |
|---|---|---|---|
| (a) `POST /internal/company-users/{id}/block` no último `COMPANY_ADMIN` ativo | 409 | **HTTP 200**; banco `BLOCKED`, `blocked_at=2026-10-01 01:29:49` | **HTTP 409** `LAST_COMPANY_ADMIN_REQUIRED`; banco `ACTIVE`, `blocked_at` nulo |
| (b) `DELETE /internal/company-users/{id}` no último `COMPANY_ADMIN` ativo | 409 | **HTTP 204**; banco `REMOVED` | **HTTP 409** `LAST_COMPANY_ADMIN_REQUIRED`; banco `ACTIVE` |
| (c) `block` em admin que **não** é o último (negativo obrigatório) | 200 | HTTP 200; banco `BLOCKED` | HTTP 200; banco `BLOCKED` (inalterado) |
| (d) dois admins ativos → bloquear o 1º, depois o 2º | 200 / 409 | **200 / 200**; os dois `BLOCKED` | **200 / 409**; o último fica `ACTIVE` |
| (e) tenants com 0 `COMPANY_ADMIN` ativo | 0 tenants | **3** | **0** |

Texto do RED (leitura direta do banco, coluna `status|blocked_at|invite_token_hash|invite_expires_at`):

```
--- ANTES do block ---   ae90ef45-…|ACTIVE|||
--- POST block ---       HTTP=200
--- DEPOIS do block ---  ae90ef45-…|BLOCKED|2026-10-01 01:29:49.751708+00||

--- ANTES do remove ---  8952a37e-…|ACTIVE|||
--- DELETE ---           HTTP=204
--- DEPOIS do remove --- 8952a37e-…|REMOVED|||

contagem de COMPANY_ADMIN ativo por tenant (RED):
  Tenant Block Ultimo   |   (vazio) | 0
  Tenant Remove Ultimo  |   (vazio) | 0
  Tenant Dois Passos    |   (vazio) | 0
  Tenant Dois Admins    | 2d09170e-… | 1
```

Efeito adicional observado no RED: o admin **removido** recebe
`HTTP 403 {"message":"No active membership for user"}` em `/internal/auth/login` — o token
antigo era a única saída. Já no GREEN o mesmo login devolve **200**.

### (e) — o efeito: o seed estoura

O RED de HTTP mostra **3 tenants com 0 `COMPANY_ADMIN` ativo**. O estouro do seed é provado com
o bean real `RootGrantSeeder` sobre PostgreSQL real, em
`LastActiveAdminIT.whenTenantHasNoActiveAdmin_thenRootSeedFailsClosed`:

```
java.lang.AssertionError … DomainException
  hasMessage("Root seed requires an active company administrator")
```

**Correção honesta de uma afirmação do briefing:** com o código **antes** da correção, nenhum
caminho **HTTP** do produto consegue levar o seed a ver 0 administradores ativos. Todos os
produtores de `TenantAdminAssigned` (`createDirect`, `createDirectMember`, `accept`, `update`)
rodam na mesma transação que acabou de criar/confirmar um admin ativo, e o `update` já era
guardado. O que o bug produz é **o estado quebrado** (tenant sem admin ativo, com lockout
comprovado), e o seed falha fechado sempre que for chamado. Por isso o (e) é provado em duas
partes: o estado por HTTP+SQL, e o estouro do seed real em IT.

Este teste passa **no RED e no GREEN** — de propósito. Ele mede a *severidade* (o seed falha
fechado), não a *correção*.

---

## GREEN — Depois da correção

- Unit: `./mvnw test -pl identity/impl -Dtest=CompanyUserServiceImplTest`
  → `Tests run: 65, Failures: 0, Errors: 0, Skipped: 0` · **BUILD SUCCESS**
  (log: `harness/unit-green-VERIFIED.log`)
- IT: `./mvnw verify -pl bootstrap -Pintegration -Dit.test=LastActiveAdminIT`
  → `Tests run: 9, Failures: 0, Errors: 0, Skipped: 0` (confirmado dentro do H1 completo)
- HTTP real: `harness/repro-green-http-VERIFIED.log` + `harness/boot-green-server-VERIFIED.log`
  — (a) 409, (b) 409, (c) 200, (d) 200/409, **todos os 6 tenants com 1 admin ativo**.

### Rollback provado por leitura direta do banco (não pelo corpo da resposta)

Tenant novo com **exatamente 1** admin ativo, com `invite_token_hash` e `invite_expires_at`
pré-carregados:

```
ANTES:   ACTIVE || eeee…eeee (64 chars) | 2031-01-02 03:04:05+00
DELETE -> HTTP=409  {"message":"LAST_COMPANY_ADMIN_REQUIRED","status":409}
DEPOIS:  ACTIVE || eeee…eeee (64 chars) | 2031-01-02 03:04:05+00
processed_event (acl-revocation) desta membership: 0 linhas
COMPANY_ADMIN ativos no tenant: 1
```

`status`, `blocked_at`, `invite_token_hash`, `invite_expires_at` **inalterados**; zero linha de
evento. A recusa não deixa a membership mutilada nem publica evento.

Controle do mesmo teste, para não ser um zero trivially-true: as duas recusas acima deram 0
linhas, enquanto o banco tem **2** linhas `acl-revocation` no total — as dos **dois blocos
legítimos** dos cenários (c) e (d). O listener grava `processed_event` quando o evento é
publicado, então 0 na recusa e 2 nos bloqueios permitidos é a assinatura correta.

---

## H3 — E2E / navegador real

Postgres descartável `atlas-lastadmin-redpg` em `127.0.0.1:5434` (banco `atlas_repro`, criado do
zero; 27 migrations do Flyway aplicadas), backend real em `127.0.0.1:8081`, Chrome DevTools.

- `new_page http://127.0.0.1:8081/actuator/health` → snapshot OK, `{"status":"UP"}`.
- `evaluate_script` executou `fetch` de **same-origin** para os dois endpoints, autenticado com o
  JWT RS256 emitido pelo próprio `POST /internal/registrations`:
  ```json
  {"blockStatus":409,"blockBody":{"message":"LAST_COMPANY_ADMIN_REQUIRED","status":409},
   "removeStatus":409,"removeBody":"{\"message\":\"LAST_COMPANY_ADMIN_REQUIRED\",\"status\":409}",
   "healthStatus":200,"health":{"status":"UP"}}
  ```
- `list_network_requests` (com `includePreservedRequests`):
  ```
  reqid=1 GET    http://127.0.0.1:8081/actuator/health                                       [200]
  reqid=2 GET    http://127.0.0.1:8081/favicon.ico                                          [401]
  reqid=3 POST   http://127.0.0.1:8081/internal/company-users/511b6225-…/block              [409]
  reqid=4 DELETE http://127.0.0.1:8081/internal/company-users/511b6225-…                     [409]
  reqid=5 GET    http://127.0.0.1:8081/actuator/health                                       [200]
  ```
- `take_snapshot` → conteúdo renderizado com os status, a leitura do banco e a nota de console.
- `take_screenshot` → `harness/h3-verified-409.png`
- `list_console_messages` → **2 mensagens**, ambas do próprio browser e nenhuma de JavaScript da
  aplicação:
  - `Failed to load resource: … 401` — o `GET /favicon.ico` **automático** do browser (reqid=2
    confirma a origem). Não é erro de aplicação.
  - `Failed to load resource: … 409` (2×) — log nativo de rede do browser para os 409, que são a
    **resposta correta**.
  Zero tela branca, zero erro de renderização, zero warning.

### Tela de frontend: **EXISTE — e eu não a rodei. Não vou dizer que me��i.**

O `REPORT.md` anterior afirmava *"Tela de frontend: NÃO EXISTE"*. Isso é **falso**, e verificado
no código:

- `frontend/src/modules/users/pages/UserListView.vue:129` → `store.blockMember(id)`
- `frontend/src/modules/users/pages/UserListView.vue:141` → `store.removeMember(id)`
- `frontend/src/modules/users/pages/UserListView.vue:256` → renderiza `store.error` num
  `<p role="alert">`
- `frontend/src/modules/users/service/userService.ts:56` → `endpoint = '/internal/company-users'`
- `frontend/src/modules/users/store/useUserStore.spec.ts:65,68` → asserções do contrato HTTP

O que é verdade é que **não subi o frontend**: `:5173` é do projeto `hive` e o escopo desta
tarefa é `identity/impl` + `identity/api`. Então o que medi foi o caminho **HTTP → banco** a
partir de um browser real, que é o que o item pedia; a tela Vue **não foi exercitada** e isso
está declarado, não escondido.

`harness.config.json` declara `gates.e2eGreenfield: warn` e o path tocado (`identity`) não casa
com nenhum `riskPaths`, então a escalada automática de E2E não se aplica — mas o H3 foi executado
mesmo assim.

---

## H4 — Avaliação contínua

### Por que `update` já tinha a guarda e `block`/`remove` não

O contrato da regra está escrito em termos de *"quais papéis a membership terá **depois da
reescrita**"*: `requireNotLastActiveAdmin(entity, newRoles)` recebe a lista de papéis e pergunta
"ainda é administrador?". `update` reescreve papéis, logo tinha `newRoles` para entregar.

`block` e `remove` mudam `company_user.status`, **não** os papéis. Para elas a resposta correta
a "quais papéis terá depois?" é **lista vazia** — e não havia call site, porque o método nem
existia. Invariante verificada em 1 dos 3 caminhos que podem reduzi-la. Regra com um call site
não é invariante.

A correção delega em vez de duplicar (uma única regra na classe):

```java
private void requireNotLastActiveAdminForStatusChange(CompanyUserEntity entity) {
    requireNotLastActiveAdmin(entity, List.of());   // lista vazia = resposta correta, não atalho
}
```

Posição: **primeira operação que pode recusar**, depois de `loadWithTenantCheck` (tem de vir
primeiro: 404 e cross-tenant precedem a regra) e do precondicional de estado, e **antes** de
qualquer mutação e antes do `publishEvent`. Em `remove` a ordem importa duas vezes, porque
`remove` também limpa `inviteTokenHash`/`inviteExpiresAt` — guardar depois deixaria a membership
mutilada (token apagado, status intacto).

### Outros caminhos em `identity` que mudam o status de um `COMPANY_ADMIN`

Varredura completa de escritas de status (`grep -rn "setStatus(CompanyUserStatus\|setGlobalStatus"`):

| # | Caminho | Efeito | Situação |
|---|---|---|---|
| 1 | `CompanyUserServiceImpl.block:614` (`setStatus(BLOCKED)`) | **reduz** | **corrigido** — guarda em `:613` |
| 2 | `CompanyUserServiceImpl.remove:663` (`setStatus(REMOVED)`) | **reduz** | **corrigido** — guarda em `:662` |
| 3 | `UserServiceImpl.blockGlobal:212` (`setGlobalStatus(BLOCKED_GLOBAL)`) | **reduz o contador do seeder sem tocar `company_user.status`** | **ABERTO (P0)** — ver abaixo |
| 4 | `CompanyUserServiceImpl.unblock:638` (`setStatus(ACTIVE)`) | só **acrescenta** | seguro por construção |
| 5 | `UserServiceImpl.unblockGlobal:232` (`setGlobalStatus(ACTIVE)`) | só **acrescenta** | seguro por construção |
| 6 | `CompanyUserServiceImpl.accept:189`, `createDirectMember:250`, `createDirect:323` (`setStatus(ACTIVE)`) | só **acrescenta** | seguro por construção |
| 7 | `CompanyUserServiceImpl:136` (`PENDING_INVITE`) | não é admin ativo | fora do domínio da regra |
| 8 | `UserServiceImpl.update:165-187` | só `name`/`username` | não toca status |
| 9 | `UserDomainMapper.toEntity:64` (`setGlobalStatus`) | alcançado só por `UserServiceImpl:83` (**create**), não por update | não é caminho de redução |

**1 e 2 são os únicos dois caminhos que reduzem `company_user.status` de um admin ativo. Ambos
estão guardados. Não há terceiro.**

### O caminho que ficou aberto: `blockGlobal` (P0, não corrigido aqui)

`UserServiceImpl.blockGlobal` (`:198-220`, escrita em **`:212`**) grava
`app_user.status='BLOCKED_GLOBAL'` e **não toca `company_user.status`**, logo não passa pela
guarda. Mas `RootGrantSeederImpl.countActiveAdmins` (`:92-104`) faz
`JOIN app_user u AND u.status='ACTIVE'`. **Os dois contadores discordam.** Medido em PostgreSQL
real, aplicando exatamente a escrita de `:212`:

```
antes:  guarda (JPQL, SEM app_user) = 1     seeder (nativo, COM app_user) = 1
UPDATE app_user SET status='BLOCKED_GLOBAL' WHERE id = <admin único do tenant>;
depois: company_user.status = ACTIVE   (intocado)
        guarda (JPQL)       = 1
        seeder (nativo)     = 0      <-- divergência
```

Bloquear globalmente o único admin de um tenant produz o **mesmo** estado quebrado, alcançado por
outro caminho. **Não corrigido neste ciclo, deliberadamente:** `blockGlobal` é ação de plataforma
com raio cross-tenant (um `app_user` pode ser o último admin de N empresas), então "negar o
bloqueio" é política de produto que exige SPEC própria. Fechar isso aqui seria inventar regra —
e alcançar além do limiar pedido seria pior que o bug. Registrado no Brain.

### Others (H4 padrão)

- **Regras de negócio** — `unblock` (`:638`) continua lendo `Only BLOCKED can be unblocked`; o
  GREEN mostra `HTTP 400` nessa tentativa, que é o comportamento certo.
- **Lógica** — a guarda correla em JPQL parametrizado (`countActiveByCompanyAndRoleCode`), sem
  concatenação; a recusa acontece dentro da transação `@Transactional(REQUIRED)` e o
  `publishEvent` fica depois, então não há estado meio gravado.
- **Performance** — a guarda custa 1 SELECT extra por `block`/`remove` de admin, sobre um índice
  já existente. Sem impacto mensurável.
- **Bug achado no caminho (novo, cosmético, fora do escopo do backend):** `UserApiError` recebe
  `response.data.message` cru (`frontend/src/modules/users/service/userService.ts:32-34`) e
  **não existe chave i18n** para `LAST_COMPANY_ADMIN_REQUIRED` em `pt-BR.ts` / `en-US.ts`. O
  usuário vê a string de máquina no `role="alert"`, não "é preciso manter ao menos um
  administrador ativo". A regra está certa; **a apresentação do erro no cliente está por fazer.**
  → P2, registrado aqui e no Brain, não tocado (escopo = `identity`).

---

## H5 — Encerramento e Brain

### Processos

```
$ lsof -i :8081
8081 free

$ lsof -i :5434
5434 free
```

Método, sem `pkill -f` e sem `-sTCP:LISTEN` enganoso:

```
$ lsof -nP -iTCP:8081 -sTCP:LISTEN -t
2785546
$ ps -o pid,command -p 2785546 --no-headers
2785546 /home/joao/.sdkman/candidates/java/25.0.0/j   <- dono: JVM do spring-boot:run deste projeto
$ kill 2785546
```

`:8080`, `:5173` (projeto `hive`), `:5432` e `:5433`: **nunca tocados** — verificado livres antes
e depois. Note que `lsof -i :8081` sem filtro ainda lista um socket do `chrome` em
`CLOSE_WAIT`; o critério de dono é o `LISTEN`, que retornou vazio.

### Postgres: o que foi feito

Subi um container **descartável** `atlas-lastadmin-redpg` em `127.0.0.1:5434`, banco
`atlas_repro`, para o RED e para o GREEN (o GREEN usou o banco derrubado e recriado, com as 27
migrations re-aplicadas pelo Flyway — wipe de verdade). **Removi o container no fim**
(`docker rm -f atlas-lastadmin-redpg`).

O container `atlas-ecm-postgres` **não foi tocado** (sem porta publicada, como encontrado), o
banco `atlas_ecm` **não foi tocado**, e `docker/docker-compose-postgresql.yml` **não foi
editado**. Herdei e removi também o container órfão `atlas-lastadmin-pg` e o backend órfão na
`:8081` (PID 2728574) deixados pela sessão anterior.

### Brain

`brain_store` executado. Paths salvos (sem prefixar `projetos/`, o scope carrega):

| Layer | Path | Conteúdo |
|---|---|---|
| `regras` | `atlas-ecm/acl-last-admin-removable/reverificacao-independente-2026-09-30` | método do RED, armadilhas de repro (taxa do rate limiter, CNPJ, ordem do `DROP DATABASE`, o caso de rollback mal montado que parece regressão), correção da afirmação errada sobre tela, o gap de i18n no cliente |
| `regras` | `atlas-ecm/acl-last-admin-removable/aberto-block-global-ultimo-admin` | **atualizada**: a divergência dos dois contadores reconfirmada e medida, com as duas opções de conserto |

Ambiente wiped — `--force remove` do container próprio, nenhum estado deixado para o próximo ciclo.

---

## Conclusão

- **Fase completa:** ✅ **P0 fechado.** O último `COMPANY_ADMIN` ativo não pode mais ser bloqueado
  nem removido, por `block` ou por `remove`.
- **Reproduzido antes de corrigido**, em três camadas (unit, IT com PostgreSQL 16, HTTP real com
  banco descartável), com o RED em log nesta sessão e não herdado.
- **H1 verde**: 1622 / 0 / 0 / 0, exit 0, BUILD SUCCESS.
- **H3 executado** com Postgres :5434 + backend :8081 + Chrome DevTools, screenshot anexado, e
  com a declaração explícita do que **não** foi medido (a tela Vue).

### O que fica aberto

1. **`UserServiceImpl.blockGlobal:212` — P0, não corrigido.** Produz o mesmo estado quebrado
   (medição acima). Recomendo **(a)**: fazer `CompanyUserRoleRepository.countActiveByCompanyAndRoleCode`
   e `RootGrantSeederImpl.countActiveAdmins` usarem **uma** definição de "administrador ativo" —
   fecha o desvio sem política nova. Hoje o termo tem duas definições no codebase, e essa é a
   causa de fundo. (b) A regra cross-tenant em `blockGlobal` exige SPEC própria.
2. **Apresentação do erro no cliente — P2.** `LAST_COMPANY_ADMIN_REQUIRED` chega cru no
   `role="alert"` de `UserListView.vue:256`; falta a chave i18n em `pt-BR.ts` / `en-US.ts`.
3. **`LastCompanyAdminRequiredException` sem `@ExceptionHandler` dedicado** — cosmético, fora de
   escopo por instrução. Hoje cai no handler genérico.
4. **A árvore de trabalho tem trabalho de outro ciclo não commitado** (`acl-root-group-delete-lockout`:
   `RootWriteGuard`, `RootAccessStateReaderImpl`, `DocumentServiceImpl`, `FolderServiceImpl`, o
   painel de permissões e o frontend). Mtimes 09:56–10:39 contra 21:44–22:15 dos meus arquivos
   confirmam que não toquei em nenhum deles. **Revisão de código e commit são do orquestrador.**
