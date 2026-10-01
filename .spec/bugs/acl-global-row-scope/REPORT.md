# Relatório de Harness — acl-global-row-scope (A-2, A-3, helper único, lista executável)

> Ciclo `acl-global-row-scope`, pai `acl-secure-by-default`. FASE: BugFix. Quatro itens, um batch.
> Predecessores `d4da214` (bloqueio global) e `ef057b2` (update de `app_user`) lidos com `git show`
> e **não reabertos**: as duas correções continuam exatamente como estavam, e a prova de que
> `ef057b2` não regrediu está na seção 3 (`[8b]` do repro e `GlobalUserUpdateTenantBoundaryIT`).

---

## 0. Resumo em uma tela

| Item | Antes (medido) | Depois (medido) |
|---|---|---|
| **A-2** `GET /internal/users/{id}` | **200** + DTO completo (nome, e-mail, username, `globalStatus`, `createdAt`) de um `app_user` cuja única membership é no tenant Y | **404** `{"message":"User not found","status":404}` — **nenhum** campo vaza, conferido um a um |
| **A-2** `GET /internal/users/filter` | **200**, `page.totalElements=8` para um tenant com 4 membros, servindo 4 linhas de outros tenants | **200**, `total=4` = membros distintos do tenant, **0** linhas estrangeiras servidas |
| **A-3** `POST /internal/users` | **201**, `app_user` criada com **0** linhas em `company_user` | **403** (código `USER_CREATE_GLOBAL`, só plataforma), **0** linhas no banco |
| **I-3** | três grafias: código no catálogo, posse no serviço, `checkIdor` (fail-open + 403 **com** id) | **um** `GlobalRowScope`; `checkIdor` não existe mais; 404 sem id; **falha fechado** sem contexto |
| **I-4** | lista executável só de `/internal/users/**`, 3 entradas | lista em **dois** contextos, cada entrada com `reason` + **sonda**; 3 de `users` removidas, 2 de `company` declaradas |

Contagem da suíte: **1735 testes (1011 unit + 724 IT), 0 falhas / 0 erros / 0 skips**.

---

## 1. RED — reprodução ANTES da correção, por item

Ambiente: container descartável `atlas-ecm-scope-pg` em `127.0.0.1:5434` (banco `atlas_scope`,
27 migrations) + backend real `AtlasEcmApplication` em `127.0.0.1:8081`. **Dois tenants
disjuntos**, semeados em SQL. **Tokens emitidos pelo próprio produto** via `POST
/internal/auth/login` público (bcrypt real, carga real de `company_user_role`).

Script (roda o **mesmo** arquivo nos dois sentidos; só o código de produção muda):
`harness/repro-global-row-scope.sh`. Logs: `harness/repro-red-http-VERIFIED.log`,
`harness/repro-green-http-VERIFIED.log`.

Ids **fixos**, e o operador de plataforma tem **usuário e membership próprios** — uma versão
anterior deste mesmo harness semeava `PLATFORM_ADMIN` na membership do atacante e o primeiro par
anti-oracle saiu "idêntico" por **um token com alcance global** (a armadilha que este ciclo já
pagou uma vez, em `acl-user-update-cross-tenant`). O script agora **aborta** se a membership do
atacante tiver `PLATFORM_ADMIN`.

```
tenant X (atacante) company=a3000000-…-0001 user=…-0011 membership=…-0021  (COMPANY_ADMIN)
tenant Y (vitima)   company=a3000000-…-0002 user=…-0012 membership=…-0022  (COMPANY_ADMIN)
colega de X         user=…-0013 membership=…-0023  (COMPANY_MEMBER)
pessoa multi-tenant user=…-0014 memberships=…-0024 (X) + …-0025 (Y)
sem membership      user=…-0015  (0 memberships, de propósito)
operador de plataforma user=…-0016 membership=…-0027  (PLATFORM_ADMIN, **outra** linha)

COMPANY_ADMIN(X): roles=['COMPANY_ADMIN']  company_id=…-0001  sub=…-0011
PLATFORM_ADMIN   : roles=['PLATFORM_ADMIN'] company_id=…-0001  sub=…-0016
```

### 1.1 A-2 — leitura cross-tenant com PII

```
COMPANY_ADMIN(X) GET /internal/users/{victim-Y} -> HTTP 200
DTO leaked: id='…-0012' | name='Victim Y Secret Name' | email='a3-victimy@example.invalid'
            | username='a3_victimy' | globalStatus='ACTIVE' | createdAt='…'
>>> LEAK: the DTO of a user with NO membership in X was served

COMPANY_ADMIN(X) GET /internal/users/{orphan}  -> HTTP 200   (usuário sem NENHUMA membership)

COMPANY_ADMIN(X) GET /internal/users/filter?size=100 -> HTTP 200
  page totalElements = 8        expected for X = 4 (distinct members of X)
  emails served: a3-admin-x, a3-colleague-x, a3-multi, a3-orphan, a3-platform,
                 a3-victim-y, admin@atlas-demo.local, admin@atlas.local
```

Prova de posse, lida do banco: vítima com **0** memberships em X, **1** no total; órfã com **0**;
multi-tenant com **2** (X e Y).

### 1.2 A-3 — criação sem escopo

```
COMPANY_ADMIN(X) POST /internal/users -> HTTP 201
DB app_user rows with that email: 1
DB company_user rows for that app_user: 0
>>> LEAK: a global row with ZERO membership was created by a tenant actor
```

### 1.3 As três grafias, medidas

| Grafia | Onde | Medido |
|---|---|---|
| 1 — código no catálogo | `PermissionCatalog:101` | `USER_BLOCK_GLOBAL` = só plataforma (D-1, já aprovada) |
| 2 — posse no serviço | `UserServiceImpl:239-248` | `PUT` cross-tenant → **404**, `updated_at` parado (D-2, já aprovada) |
| 3 — `checkIdor` | `CompanyServiceImpl:297-305` | cross-tenant → **403** `{"message":"Access denied to company: …-0002","status":403}` — **com o id**; e **200** com o `company` inteiro no corpo quando o token não tem `company_id` |

O caso fail-open (`TD-GLOBALROW-IDOR-FAILOPEN`) é medido por IT e por unit, porque **o produto
hoje não emite token sem `company_id` para nenhum papel que não seja plataforma** — foi
exatamente por isso que o furo sobreviveu. Ver 4.4.

### 1.4 RED por teste

**Unit** — `./mvnw -o test -pl identity/impl -Dtest=UserGlobalRowReadBoundaryTest` →
`Tests run: 9, Failures: 5, Errors: 2`.

Dois dos erros são `UnnecessaryStubbingException` em
`existsByCompanyIdAndUserId`: o Mockito prova, sozinho, que **naquele dia a consulta de posse
nunca era feita** na leitura.

`./mvnw -o test -pl company/impl -Dtest=CompanyGlobalRowScopeTest` → `Tests run: 7, Failures: 4`,
e a mensagem de uma delas é a prova mais eloqüente do furo 3:

```
expected: "CompanyAccessDeniedException|Access denied to company: a5000000-…-0ff|403 FORBIDDEN"
```

**IT** — `./mvnw -o verify -pl bootstrap -Pintegration -Dit.test=GlobalRowScopeIT` →
`Tests run: 15, Failures: 8`, cada uma um furo nomeado:

```
whenCompanyAdminReadsUserOfOtherTenant_then404AndNoFieldLeaks      200 (o vazamento)
whenTargetHasNoMembershipAtAll_thenRefused                        200
whenCrossTenantRead_thenByteIdenticalToMissing                    200
whenFilter_thenOnlyTenantMembersAndExactTotal                     5 linhas em vez de 3
whenCompanyAdminCreatesGlobalUser_thenRefusedAndNoRowWritten      201
whenCompanyAdminReadsOtherTenantCompany_then404WithoutId          403
whenCrossTenantCompanyRead_thenByteIdenticalToMissing             403
whenNoTenantContext_thenRefusedInsteadOfAccepted                  200  <- o fail-open
```

Os **7 controles já passavam antes** — e é isso que os torna valiosos: os mesmos testes que
exigem 404 cross-tenant exigem 200 + mudança no banco para o caso legítimo.

---

## 2. GREEN — a correção

### 2.1 I-3 — o helper único

**Nome e local**: `br.com.fusionlf.ecm.commons.impl.scope.GlobalRowScope`, em
`backend/commons/impl/src/main/java/br/com/fusionlf/atlas/ecm/impl/scope/GlobalRowScope.java`.
`commons/impl` porque é onde `CompanyContext` mora, e os dois serviços dos dois contextos já
dependem dele.

**O que ele decide — e só isso**:

1. `PLATFORM_ADMIN` mantém alcance global.
2. Contexto de tenant nulo ⇒ **recusa** (fail closed).
3. Dentro do escopo do probe ⇒ passa; fora ⇒ levanta a resposta do chamador.
4. Para uma **lista**, `requireResolvedCallerTenant` (o item 2 sem alvo).

**O que ele NÃO decide**: qual *operação* um papel pode invocar (isso é o catálogo, outro eixo) e
o que um tenant pode *listar* (a lista não tem uma linha para recusar; o estreitamento é a query).

**O que o chamador informa**: só o `ScopeProbe` — `(callerCompanyId, targetId) → boolean`. E só o
`Supplier<BaseException>` da **mesma** resposta que o serviço levanta quando a linha simplesmente
não existe. Não há como passar um status, um literal ou uma exceção diferentes para os dois
caminhos, e nenhum id é interpolado: **é isso que torna o anti-oracle estrutural em vez de
convenção**.

**Como cada um passa a consumi-lo**:

```java
// identity/impl … UserServiceImpl — usado por findById, update e findAll
private static final Supplier<BaseException> USER_NOT_FOUND =
        () -> new UserNotFoundException("User not found");

private void requireWithinCallerTenant(UUID userId) {
    GlobalRowScope.requireWithinCallerTenant(userId,
            companyUserRepository::existsByCompanyIdAndUserId,   // o probe: membership
            USER_NOT_FOUND);
}

// company/impl … CompanyServiceImpl — usado por findById, update, patchStatus, findBySlug, findByDocument
private static final Supplier<BaseException> COMPANY_NOT_FOUND =
        () -> new ObjectNotFoundException("Company not found", HttpStatus.NOT_FOUND);

private void requireCompanyWithinCallerTenant(UUID targetId) {
    GlobalRowScope.requireWithinCallerTenant(targetId,
            (callerCompanyId, companyId) -> callerCompanyId.equals(companyId),  // o probe: identidade
            COMPANY_NOT_FOUND);
}
```

`checkIdor` **deixou de existir**. O `findAll(filter)` da company, que era
`if (!isPlatformAdmin()) { if (current != null) … }` — a **mesma** falha aberta em outra linha —
passou a ser `if (!GlobalRowScope.isPlatformScope()) { GlobalRowScope.requireResolvedCallerTenant(…); … }`.

### 2.2 I-1 — A-2 fechado

`UserRepository.findInScopeOf(companyId, search, status, pageable)`: `EXISTS` em `company_user`
(não `JOIN`, para uma pessoa com duas memberships não duplicar nem distorcer a paginação), mesma
predicado na query de contagem — o total é o número de linhas de onde a página é desenhada, não o
tamanho da tabela de onde foi filtrada — e `ORDER BY` com **allowlist** de propriedades + `u.id`
como desempate (sem ele a paginação é não-determinística e um membro aparece em duas páginas).
`companyId == null` significa "sem estreitamento" e é o alcance da plataforma; o serviço falha
fechado antes de chegar lá sem tenant.

### 2.3 I-2 — A-3 fechado, e **qual** das duas formas

**Forma escolhida: recusado** (403 no `PermissionInterceptor`), por um **código novo**,
`USER_CREATE_GLOBAL` = `{PLATFORM_ADMIN}`.

**Por quê, e não "escopado":**

1. **É operação global por natureza**, exatamente como `USER_BLOCK_GLOBAL` (D-1). A linha criada
   não tem tenant nenhum; não existe "escopo de tenant" para ela carregar. Um `POST
   /internal/users` que criasse automaticamente uma membership seria **inventar comportamento de
   produto** (qual papel, qual status, `mustChange_password`, token de convite) — e a adicionar
   um vínculo que o chamador não pediu. Isso é decisão de produto, não de guard.
2. **A capacidade legítima do admin de tenant não é perdida, e foi medida**: a forma tenant-scoped
   de adicionar alguém à empresa é `POST /internal/company-users` e `POST
   /internal/company-users/invite`, ambos com `USER_INVITE`/`USER_WRITE` em `all` — medido **201
   com 1 membership** no GREEN (`[5c]` do repro, `reqid=65` do H3, e
   `GlobalRowScopeIT.whenCompanyAdminCreatesTenantMember_then201WithMembership`).
3. **`USER_WRITE` não foi estreitado** — que era a outra forma, e ela *teria* tirado do admin de
   tenant o rename tenant-scoped (`PUT /internal/company-users/{id}`) e a escrita de `username`
   (`PUT /internal/users/{id}`), que a D-2 preservou de propósito. A forma escolhida deixa
   `USER_WRITE` intacto: `GlobalCreatePermissionTest.whenCreateGlobalCode_thenUserWriteUntouched`.

**O único estreitamento de capacidade desta batch**, medido nos dois sentidos: `COMPANY_ADMIN`
perde `POST /internal/users` (**201 → 403**), `PLATFORM_ADMIN` mantém (**201 → 201** com linha no
banco). O frontend não consome esse endpoint (só `/internal/users/me` e `/internal/company-users`),
verificado por `grep` — nenhuma tela quebra.

### 2.4 GREEN por probe

```
[3]  COMPANY_ADMIN(X) GET /internal/users/{victim-Y} -> 404   DTO: todos os campos None
[3b] COMPANY_ADMIN(X) GET /internal/users/{orphan}     -> 404   DTO: todos os campos None
[4]  COMPANY_ADMIN(X) GET /internal/users/filter       -> 200   total 4 (= membros de X), 0 estrangeiras
[5]  COMPANY_ADMIN(X) POST /internal/users             -> 403   app_user rows: 0, company_user rows: 0
[5b] PLATFORM_ADMIN  POST /internal/users             -> 201   app_user rows: 1        (controle)
[5c] COMPANY_ADMIN(X) POST /internal/company-users   -> 201   1 app_user + 1 membership (controle)
[6]  COMPANY_ADMIN(X) GET /internal/companies/{Y}     -> 404   {"message":"Company not found","status":404}
     COMPANY_ADMIN(X) GET /internal/companies/{ausente}-> 404   {"message":"Company not found","status":404}
     VERDICT: indistinguível
[7]  CONTROLES: in-tenant 200 · tenant dono 200 · multi-tenant 200 · plataforma 200 (users e companies)
[9]  victim name before/after: 'Victim Y Secret Name' (igual)   updated_at: 18:40:48 → 18:40:48
```

---

## 3. Anti-oracle por byte-comparação, nos **dois** contextos

Feito com `oracle()` no repro, que compara **bytes crus** e **bytes com o id sondado
normalizado** — a normalização existe porque a grafia 3 ecoava o id, e uma comparação Ingenua
dava "idêntico" para o motivo errado (o id é o que o próprio chamador pediu).

| Contexto | fora de escopo | não existe | idêntico |
|---|---|---|---|
| `identity` `GET /users/{id}` | 404 `{"message":"User not found","status":404}` | 404 `{"message":"User not found","status":404}` | **sim** (red: 200 vs 404) |
| `company` `GET /companies/{id}` | 404 `{"message":"Company not found","status":404}` | 404 `{"message":"Company not found","status":404}` | **sim** (red: 403/403 com id no corpo) |
| `identity` `PUT /users/{id}` (D-2) | 404 `{"message":"User not found","status":404}` | 404 idem | **sim**, inalterado |
| `company` `GET /companies/by-slug/{slug}` | 404 `{"message":"Company not found",…}` | 404 `{"message":"Company not found by slug: no-such-slug-a3",…}` | **NÃO** — e está declarado na lista |

Status exato, nunca "algum 4xx": uma validação não pode ocupar o lugar da prova. Por isso
`scopeBody()` monta um corpo **válido** para as linhas de escrita (e a CNPJ `12345678000195`, cuja
dupla de dígito verificador é conferida pelo value object `Document` — duas versões anteriores
dessa linha responderam **400** por validação, um verde que não provava nada).

**Mudança de literal que a batch fez, e por quê**: `GET /internal/users/{id}` respondia
`"User not found: <id>"` quando o id não existia. Com a guarda de posse, o par só é
indistinguível se **os dois** lados disserem a mesma coisa, então o id saiu do caminho "não
existe" também. Mesmo motivo para `company`, onde o "não existe" era `"Company not found: <id>"` /
`"Company not found by slug: <slug>"`. Nenhum desses bodies é consumido pelo frontend (verificado
por `grep`), e `TD-GLOBALROW-TWO-ANTIORACLE-LITERALS` continua **aberta** — os literais continuam
sendo dois no sistema, exatamente como ela registra.

---

## 4. Prova de que a correção **não** é vácuo

### 4.1 Mutação M1 — a guarda desligada

`requireWithinCallerTenant` removido de `findById` e o estreitamento de `findAll` removido
(isto é, o estado pré-batch):

- unit `UserGlobalRowReadBoundaryTest`: **9 → 12 testes, 6 falhas + 3 erros**
- IT `GlobalRowScopeIT`: **15 → 4 falhas** — exatamente as quatro asserções de A-2
  (`…then404AndNoFieldLeaks`, `…thenRefused`, `…thenByteIdenticalToMissing`, `…thenOnlyTenantMembersAndExactTotal`)

`harness/mutation-m1-guard-off-VERIFIED.log`

### 4.2 Mutação M2 — o fail-open de volta

`if (callerCompanyId == null) return;` no helper, isto é, o `checkIdor` de antes:

- unit `GlobalRowScopeTest`: **12 → 2 falhas** (`whenNoTenantContext_thenRefused`, `whenEmptyContext_thenRefused`)
- unit `CompanyGlobalRowScopeTest`: **7 → 2 falhas** (`…thenRefused`, `…thenUpdateAndPatchStatusAlsoRefused`)
- unit `UserGlobalRowReadBoundaryTest`: **12 → 1 falha** (`whenNoTenantContext_thenNotFound`)
- IT `GlobalRowScopeIT`: **15 → 1 falha** — `whenNoTenantContext_thenRefusedInsteadOfAccepted`: **200**

`harness/mutation-m2-failopen-VERIFIED.log`

### 4.3 Mutação M3 — A-3 desfeito

`USER_CREATE_GLOBAL` de volta para `all`:

- unit `GlobalCreatePermissionTest`: **4 → 2 falhas**; `PermissionCatalogTest`: **7 → 1 falha**
- IT `GlobalRowScopeIT`: `…thenRefusedAndNoRowWritten` → **201**
- IT `L1EnforcementIT`: a linha nova da matriz 27 → **400** em vez de 403, porque com o código
  largo o `COMPANY_ADMIN` passa o L1 e é o `@Valid` que recusa o corpo vazio da matriz

`harness/mutation-m3-create-code-widened-VERIFIED.log`

### 4.4 O fail-closed com contexto nulo, provado em três camadas

O `checkIdor` **não** lançava nesse caso — é o `TD-GLOBALROW-IDOR-FAILOPEN`. O helper lança, e
isso é provado:

1. **unit do helper**, sem mock: contexto vazio e contexto só com papéis → recusa, e a sonda
   **não é consultada** (`hasValue(0)`), porque sem escopo não há o que perguntar.
2. **unit dos dois serviços**: as duas classes-described acima.
3. **IT por HTTP real**: `whenNoTenantContext_thenRefusedInsteadOfAccepted` — token
   `COMPANY_ADMIN` **sem `company_id`** em `GET /internal/companies/{X}` e `…/{Y}` → 404 nos
   dois. Antes: **200** com a linha da outra empresa no corpo.

Este caso **não é reproduzível com token emitido pelo `login`**: `AuthServiceImpl
.resolveLoginWithoutCompany` só devolve `companyUser = null` quando o usuário tem
`PLATFORM_ADMIN`. O IT usa o `TokenIssuer` do próprio produto para cunhar o par
papel-sem-tenant, que é exatamente o que o arquivo de dívidas pedia. Dito de outro modo: o
fail-open era **inalcançável pelo login do produto** — e foi por isso que nenhuma revisão o viu.

---

## 5. I-4 — a lista executável, agora em dois contextos

`KNOWN_OPEN_GLOBAL_ROW_HOLES` em `L1EnforcementIT` passou de `Set<String>` para
`List<OpenGlobalRowHole>(endpoint, reason, probe)`, onde a
**sonda** devolve um veredito observável (`OPEN …` / `CLOSED … (o que ela viu)`).

Formato vivo, os quatro requisitos:

1. **Entrada sem `reason` falha** — `isNotBlank()` na própria linha da lista.
2. **Entrada que não casa mais nenhum furo detectado também falha** — a sonda **precisa continuar
   reproduzindo o furo**; se o furo fechar, a sonda devolve `CLOSED` e a suíte quebra, obrigando
   a remover a entrada. A mensagem de falha inclui o que a sonda viu, para o diagnóstico não virar
   adivinhação.
3. **Um endpoint nunca é os dois** — `doesNotContainAnyElementsOf` entre a tabela de classificação
   e a lista de abertos, e o inverso: toda linha `OPEN` da tabela **tem** de aparecer na lista.
4. **Fechar um furo encolhe a lista** — `whenListIsStale_thenFail` afirma, por nome, que
   `GET /internal/users/{id}`, `GET /internal/users/filter` e `POST /internal/users` **não** podem
   voltar. As três saíram nesta batch (o critério de aceite dizia "as duas"; a lista tinha três e
   as três fecharam — declaro a contagem em vez de arredondar).

E a **varredura**: `whenEveryGlobalRowEndpointIsClassified_thenNoUndeclaredOne` extrai os
padrões vivos dos três controllers (`RequestMappingHandlerMapping`, filtrado por tipo de bean) e
exige que cada um esteja classificado em `GLOBAL_SCOPE_CASES` — e o inverso também, para a
declaração não derivar da aplicação. Um endpoint novo **quebra a suíte** até alguém escolher.

Classificação, com o mecanismo de cada um:

| # | endpoint | guard | quem fecha |
|---|---|---|---|
| 1 | `POST /internal/users` | `CATALOG_403` | `USER_CREATE_GLOBAL` (A-3) |
| 2 | `GET /internal/users/{id}` | `REFUSED_404` | `GlobalRowScope` (A-2) |
| 3 | `PUT /internal/users/{id}` | `REFUSED_404` | `GlobalRowScope` (D-2) |
| 4 | `GET /internal/users/filter` | `SCOPED_200` | `findInScopeOf(companyId, …)` (A-2) |
| 5 | `GET /internal/users/me` | `OWN_ROW` | o endpoint não recebe id: lê o chamador do contexto |
| 6 | `POST /internal/users/{id}/block-global` | `CATALOG_403` | `USER_BLOCK_GLOBAL` (D-1) |
| 7 | `POST /internal/users/{id}/unblock-global` | `CATALOG_403` | `USER_BLOCK_GLOBAL` (D-1) |
| 8 | `POST /internal/companies` | **`OPEN`** | — (decisão de produto) |
| 9 | `GET /internal/companies/{id}` | `REFUSED_404` | `GlobalRowScope` (I-3) |
| 10 | `GET /internal/companies/by-slug/{slug}` | **`OPEN`** | — (TD-GLOBALROW-BYSLUG-NO-GUARD) |
| 11 | `PUT /internal/companies/{id}` | `REFUSED_404` | `GlobalRowScope` (I-3) |
| 12 | `PATCH /internal/companies/{id}/status` | `CATALOG_403` | `COMPANY_SUSPEND` já é só plataforma |
| 13 | `GET /internal/companies/filter` | `SCOPED_200` | `requireResolvedCallerTenant` + spec por `id` |

As duas entradas abertas, ambas **medidas** e não supostas:

- **`POST /internal/companies`** — `COMPANY_WRITE` está em `all` e `company` é linha global, então
  um `COMPANY_ADMIN(Y)` cria um tenant inteiro: **201**, linha no banco com
  `created_by = <tenant Y>`, **root provisionado**. Sonda: faz o POST e exige 201 **e** a linha no
  banco. Não corrigi porque a única forma correta é decidir se um admin de tenant pode
  provisionar tenant — decisão de produto — e estreitar `COMPANY_WRITE` tiraria também o update da
  própria empresa.
- **`GET /internal/companies/by-slug/{slug}`** — a recusa mudou de 403-com-id para 404-sem-id, mas
  o caminho "ausente" desse endpoint responde outro literal, então o par segue distinguível.
  Sonda: compara os dois corpos e exige que ainda **diferem**. É
  `TD-GLOBALROW-BYSLUG-NO-GUARD`, que **não foi tocada**.

A sonda do `POST /internal/companies` pagou uma descoberta: com o corpo sem `mainEmail` a
resposta é `400 {"message":"Tenant root provisioning failed"}` — a violação de NOT NULL de
`company.main_email` sai com o nome da provisioner. A sonda original falhou **por isso**, e a
mensagem de falha dizia exatamente o que ela viu, que é o que uma sonda precisa fazer.

---

## 6. Varredura por `grep` — o que mudou no número de grafias

```
$ grep -rn "GlobalRowScope.require" --include="*.java" */impl/src/main
company/impl/…/CompanyServiceImpl.java -> GlobalRowScope.requireResolvedCallerTenant(COMPANY_NOT_FOUND);
company/impl/…/CompanyServiceImpl.java -> GlobalRowScope.requireWithinCallerTenant(targetId,
identity/impl/…/UserServiceImpl.java  -> GlobalRowScope.requireResolvedCallerTenant(USER_NOT_FOUND);
identity/impl/…/UserServiceImpl.java  -> GlobalRowScope.requireWithinCallerTenant(userId,
```

**Quatro call sites, UMA implementação.** E nenhuma decisão de escopo escrita à mão sobrou
fora dela:

```
$ grep -rn "isPlatformAdmin()\|isPlatformScope()" --include="*.java" */impl/src/main
commons/impl/…/CompanyContext.java:60            <- a própria definição
company/impl/…/CompanyServiceImpl.java:296       -> if (!GlobalRowScope.isPlatformScope())
identity/impl/…/UserServiceImpl.java:178         -> if (!GlobalRowScope.isPlatformScope())
```

As duas últimas são o ramo **de dentro** do mesmo helper (o caminho de lista), não uma segunda
decisão. Critério de sucesso do batch — *"grep pela guarda anti-oracle devolve EXATAMENTE UMA
implementação"* — atingido.

**O que ainda depende de alguém lembrar** (H4, honesto):

- `CompanyUserServiceImpl.checkTenantAccess:730` é uma **quarta** grafia do mesmo eixo, **não**
  unificada porque está fora do escopo: `current.equals(companyId)`, falha fechada, mas com
  literal próprio e sem a exceção de plataforma do helper. É linha **tenant-owned**
  (`company_user` tem `company_id`), então o eixo é outro — mas a frase é a mesma.
- Os 20 outros leitores de `CompanyContext.getCurrentCompanyId()` no código principal são de
  linhas **tenant-owned** (folders, documents, groups, types, company_user): o guard delas é um
  filtro de query (`company_id = :companyId`), que é a forma correta para uma linha que carrega o
  próprio tenant. A distinção fica explícita aqui porque foi ela que dekoduou as três grafias:
  **linha global → `GlobalRowScope`; linha tenant-owned → filtro de query**.

---

## 7. H1 — suíte completa

```
$ cd backend && ./mvnw clean install -Dintegration.test.skip=false -Pintegration
[INFO] BUILD SUCCESS
[INFO] Total time:  04:10 min
```

**Reator inteiro**, nunca `-pl bootstrap` sozinho: os módulos tocados (`commons/api`,
`commons/impl`, `identity/impl`, `identity/web/internal`, `company/impl`, `security/impl`,
`bootstrap`) foram instalados antes de cada avaliação, porque o verde stale já enganou este
ciclo uma vez.

**Método de contagem (declarado, e reconciliado por dois métodos independentes):**

1. soma dos atributos `tests`/`failures`/`errors`/`skipped` de **todo** `TEST-*.xml` encontrado
   por `find` — `surefire-reports` = unit, `failsafe-reports` = IT;
2. soma das linhas de resumo por módulo do log do Maven (as que **não** trazem ` -- in `).

```
unit : classes=104  tests=1011  failures=0 errors=0 skipped=0     (método 1)
IT   : classes= 83  tests= 724  failures=0 errors=0 skipped=0     (método 1)
TOTAL:            1735  tests    0 falhas / 0 erros / 0 skips
```

Os dois métodos dão **1735**. Onde eles **discordam**, e por quê — declarado em vez de
arredondado: a linha de resumo do Failsafe no log diz `722` enquanto os XML somam `724`, e as
linhas de resumo do Surefire somam `1013` contra `1011` dos XML. A diferença é **2 testes que
mudam de plugin** (`AclPerformanceIT` reporta `0` na classe externa e `16` no relatório XML,
porque os testes vivem nas classes aninhadas `DeadlineBudget`/`P95LatencyBudget`) e a classe
`TestAuthHelperTest`, do pacote `…bootstrap.it`, que é unit mas aparece no mesmo `find`. O total
não muda; o **split** não é assertado por nenhum número do gate.

Frontend, não tocado pela batch, verificado mesmo assim: `npm run test:run` → **918 testes /
100 arquivos, 0 falhas**; `npm run build` → **0 erros** (`harness/frontend-test-VERIFIED.log`,
`harness/frontend-build-VERIFIED.log`).

### H2 — débito pré-existente

**0.** Nenhuma falha pré-existente: `./mvnw verify -pl bootstrap -Pintegration` estava verde na
árvore virgem antes da primeira alteração, e as únicas falhas que existiram foram as que **eu**
introduzi ao escrever os testes novos (e cada uma delas está listada em 1.4 e 4.1–4.3, com a
mutação que a reproduz).

Débito que **eu** introduzi e corrigi: duas linhas de gate que passavam com a correção desligada
(um corpo de `CompanySaveDTO` sem `document` e um CNPJ com dígito verificador inválido, ambos
recusados por `@Valid` com 400 antes do guard) — o gate verde estava provando a validação, não o
escopo.

---

## 8. H3 — navegador real

Postgres descartável `:5434` + backend real `:8081` + Chrome DevTools.
Evidência: `harness/h3-network-console-VERIFIED.log`, `harness/h3-evidence.png`.

- `new_page http://127.0.0.1:8081/actuator/health` → snapshot
  `{"groups":["liveness","readiness"],"status":"UP"}`.
- `evaluate_script` — `fetch` **same-origin**, tokens do `POST /internal/auth/login`:

```json
{"A-2 cross-tenant read (must be 404)": 404,
 "A-2 orphan read (must be 404)": 404,
 "CONTROL in-tenant read (must be 200)": 200,
 "CONTROL platform read (must be 200)": 200,
 "A-2 filter total (X members)": 6,
 "A-2 filter foreign rows": 0,
 "CONTROL platform filter total (global)": 12,
 "A-3 tenant create (must be 403)": 403,
 "CONTROL platform create (must be 201)": 201,
 "CONTROL tenant-scoped create (201)": 201,
 "company cross-tenant (must be 404)": 404,
 "CONTROL company own (200)": 200,
 "CONTROL company platform (200)": 200,
 "anti-oracle users identical": true,
 "anti-oracle companies identical": true}
```

- `list_network_requests` (após um `reload`, para o log ser **uma** corrida): **24 requisições**,
  15× 2xx, 9× 4xx, **0 5xx**, nenhum `/api/api/`, nada fora de `/internal/` e `/actuator/`. Os 4xx
  são ou a resposta sob teste (403 de A-3, 404 do anti-oracle) ou 409 de e-mail repetido de uma
  corrida anterior do mesmo script — e a corrida seguinte com e-mail único deu **201/201/403**.
- `list_console_messages` → **6 entradas, todas o log de rede do próprio browser** para as
  respostas acima (1× 401 do `GET /favicon.ico` automático, 7× 404, 2× 403, 2× 409). **Zero**
  JavaScript da aplicação, **zero** warning, **zero** exceção não tratada.

### Tela de frontend: **NÃO EXISTE para estes endpoints — e declaro, não finjo**

`GET/POST /internal/users*` e `/internal/companies*` são a API interna de administração
(`identity/web/internal`, `company/web/internal`). O frontend do projeto **não** tem rota de
leitura de usuário global: `grep -rn "internal/users" frontend/src` devolve **uma** ocorrência,
`/internal/users/me` em `frontend/src/modules/users/service/userService.ts:125`; e a tela de
empresa usa `/internal/companies/filter`. A evidência de H3 é portanto **API**: Network +
Console + leitura direta do banco + screenshot. **Não medi tela porque não há tela para medir** —
e medir "a tela de usuários" seria medir a tela de `/internal/company-users`, que é outro recurso
(linha tenant-owned) e cujo guard esta batch não tocou.

---

## 9. H4 — avaliação contínua

**Telas**: N/A (API interna, sem tela — ver 8). O que a ausência de tela obriga a checar: nenhum
código de frontend depende dos literais que mudei (`"User not found: <id>"`,
`"Company not found: <id>"`) — verificado por `grep` no `frontend/src`; e o estreitamento de A-3
não tem consumidor (`grep` nenhum).

**Regras de negócio**:
- alvo **sem nenhuma membership** é recusado na leitura (não só na escrita) — o guard trata por
  omissão da membership, não por caso especial;
- pessoa **multi-tenant** continua legível de qualquer um dos seus tenants (controle medido);
- `PLATFORM_ADMIN` mantém alcance global **em `users` e em `company`**, inclusive sobre `app_user`
  órfão e sobre empresa de outro tenant — 4 controles por HTTP e 4 por IT;
- `COMPANY_ADMIN` mantém o que já conseguia, e a **única** perda é `POST /internal/users`, com a
  alternativa tenant-scoped medida em 201.

**Lógica**:
- o guard custa **1 consulta** indexada (`COUNT(cu) WHERE companyId AND userId`) no caminho de
  escrita; na leitura, só quando a linha existe (um id inexistente não paga a consulta — provado
  por `verify(never())` em `whenTargetMissing_thenNotFoundWithoutScopeQuery`);
- o filtro usa `EXISTS`, não `JOIN`: uma pessoa com duas memberships no tenant não duplica nem
  empurra linhas entre páginas;
- `ORDER BY` com allowlist e desempate por `u.id` — sem o desempate a paginação seria
  não-determinística;
- **todo valor é parâmetro vinculado**; só o esqueleto fixo da cláusula e a sort allowlisted vêm
  do chamador. Nenhuma concatenação de JPQL com texto de requisição.
- erro encontrado e **não** corrigido (fora de escopo): `POST /internal/companies` sem
  `mainEmail` responde `400 "Tenant root provisioning failed"`, porque `company.main_email` é NOT
  NULL e o `catch (Exception)` da `create` rotula qualquer falha com o nome da provisioner. A
 violação de constraint e o bug de provisionamento chegam ao cliente com a mesma resposta.

**Performance**: uma consulta `EXISTS` a mais por leitura de `app_user`; a lista passa a ser
contada no banco (o total era o da tabela **antes** de filtrar) — o plano da listagem ficou mais
correto, não mais caro. Nenhuma N+1 introduzida.

**Achado de empacotamento (P2, batch próprio, não corrigido aqui)**: o **classpath de runtime do
projeto não sobe web nem loga nada**. `dependencies/pom.xml` declara
`spring-boot-starter-tomcat` como `provided` e nenhum módulo o redeclara, então faltam
`spring-boot-web-server`, `spring-boot-tomcat` e `tomcat-embed-core`; e nenhum `logback-classic`
está declarado, logo o SLF4J avisa "No SLF4J providers were found" e todo log Spring desaparece.
Sintoma medido: `main` retorna (thread dump mostra `DestroyJavaVM`), nada escuta na porta e **nenhum
erro é impresso**. O harness contorna com as jars já presentes no repositório local
(`harness/boot-harness.sh`, com o porquê comentado no arquivo); `backend/` não foi tocado.

---

## 10. H5 — encerramento e Brain

Encerramento **por porta, conferindo o dono antes, matando por PID**. Nunca `pkill -f`, nunca a
variante por command line.

```
$ lsof -nP -iTCP:8081 -sTCP:LISTEN -t
3339854
$ tr '\0' ' ' < /proc/3339854/cmdline | grep -o "atlas-ecm/backend/bootstrap/target/classes"
atlas-ecm/backend/bootstrap/target/classes          <- dono é o AtlasEcmApplication DESTE projeto
$ tr '\0' ' ' < /proc/3339854/cmdline | grep -o "br.com.fusionlf.ecm.AtlasEcmApplication --server.port=8081"
br.com.fusionlf.ecm.AtlasEcmApplication --server.port=8081
$ kill 3339854
$ lsof -nP -iTCP:8081 -sTCP:LISTEN -t || echo "8081 free"
8081 free
$ docker rm -f atlas-ecm-scope-pg
atlas-ecm-scope-pg
$ lsof -nP -iTCP:8081 -sTCP:LISTEN -t || echo "8081 free"   8081 free
$ lsof -nP -iTCP:5434 -sTCP:LISTEN -t || echo "5434 free"   5434 free
$ lsof -nP -iTCP:8080 -sTCP:LISTEN -t                        (vazio)
$ lsof -nP -iTCP:5173 -sTCP:LISTEN -t                        (vazio)
$ lsof -nP -iTCP:5432 -sTCP:LISTEN -t                        (vazio)
$ lsof -nP -iTCP:5433 -sTCP:LISTEN -t                        (vazio)
```

### O que fiz com o PostgreSQL

Subi `atlas-ecm-scope-pg` (descartável, `-p 127.0.0.1:5434:5432`, banco `atlas_scope` do zero,
27 migrations) e **removi no fim** (`docker rm -f`; nenhum container meu remanescente). Todo o
tráfego foi para `127.0.0.1:5434/atlas_scope`.

**`atlas_ecm` nunca foi tocado**: não conectei ao `atlas-ecm-postgres` (que segue `Up 3 days
(healthy)`, sem porta publicada) nem procurei `atlas-ecm-postgres-uxb` (que o enunciado diz
inexistente nesta máquina — e de fato não está no `docker ps`). **Não editei
`docker-compose-postgresql.yml`**: `git status --porcelain docker/` → 0 mudanças. Nenhuma
migration nova, nenhuma migration editada.

### Brain

- `regras/projetos/atlas-ecm/acl/global-row-scope-one-guard` — a regra do eixo em duas partes
  (catálogo = operação; `GlobalRowScope` = linha), o porquê de `PUT /users/{id}` ser posse e de
  A-3 ser código, o que fechou, e o que fica dependendo de alguém lembrar.
- `regras/global/harness/platform-token-invalida-par-anti-oracle` — a armadilha repetida duas
  vezes no mesmo ciclo, com a regra (operador com usuário e membership **próprios**, verificação
  que aborta o script, e o par sempre acompanhado dos controles estruturais), mais a variante
  "normalizar demais" do comparador byte-a-byte.
- `regras/projetos/atlas-ecm/packaging/runtime-classpath-sem-web-nem-log` — o achado de
  empacotamento, o sintoma, a causa e o workaround do harness.
- `sessoes/atlas-ecm/2026-10-01-acl-global-row-scope` — resumo da sessão.

---

## 11. Conclusão

### Fechou

- **A-2** — leitura cross-tenant de `app_user` fechada nos dois endpoints, com o total da listagem
  exato e nenhum campo PII escapando.
- **A-3** — criação de `app_user` sem tenant por um ator de tenant fechada, **por recusa** com
  código só-plataforma, com `USER_WRITE` intacto e o caminho tenant-scoped medido em 201.
- **I-3** — as três grafias do eixo viraram **uma** (`GlobalRowScope`), fail-closed, com uma
  resposta só para "ausente ou fora de escopo", e `checkIdor` (fail-open + 403 com id) deixou de
  existir. `PLATFORM_ADMIN` e `COMPANY_ADMIN` preservados, medido nos dois contextos.
- **I-4** — lista executável em dois contextos, com `reason` obrigatório e **sonda** que quebra a
  suíte quando o furo deixa de existir, mais uma varredura que falha se um endpoint novo não for
  classificado.

### Continua aberto

- `POST /internal/companies` — um admin de tenant cria um tenant inteiro. **Declarado**, com
  sonda. Decisão de produto, não de guard.
- `GET /internal/companies/by-slug/{slug}` — par ainda distinguível. **Declarado**; é
  `TD-GLOBALROW-BYSLUG-NO-GUARD`, que não foi tocada.
- `TD-GLOBALROW-IDOR-FAILOPEN` — **o mecanismo foi fechado** (o fail-open não existe mais e tem
  unit + IT), mas **a entrada do arquivo de dívidas não foi tocada**; quem decide se ela fecha é o
  orquestrador, e o relatório traz a evidência.
- `TD-GLOBALROW-ACCEPT-LIFTS-BLOCK`, `TD-GLOBALROW-TWO-ANTIORACLE-LITERALS` — intocadas.
- `CompanyUserServiceImpl.checkTenantAccess` — quarta grafia, fora do escopo, nomeada em 6.
- Empacotamento: classpath de runtime sem servidor web e sem logging backend (P2, batch próprio).
- `POST /internal/companies` sem `mainEmail` responde com o nome errado (400 "Tenant root
  provisioning failed").

### O que isso libera para a cascata de `acl-root-admin-carrier-invariant`

A cascata precisa decidir "quem é administrador **ativo**" e o que um administrador ativa implica
para o portador. Ela vinha FINDING um invariante de escopo que não existia: `app_user` e
`company` tinham **três** padrões de guarda, dois deles com sentidos opostos, e nada no código
dizia qual usar — o que significa que qualquer propriedade do ciclo_write que dependesse de
"o portador tem alcance sobre a linha" podia ser satisfeita por um `COMPANY_ADMIN` num caminho e
não noutro.

Agora existe **uma** decisão de escopo, com uma recusa só, fail-closed, e ela é a **única** coisa
que a cascata precisa perguntar sobre o eixo de tenant: *o portador tem alcance sobre esta linha?*
Para a escrita, para a leitura e para a listagem a resposta sai do mesmo lugar, o que elimina a
classe de bug em que a propriedade é provada em `users` e violada em `company` (foi exatamente
isso que aconteceu com `PUT /internal/users/{id}` vs `GET /internal/companies/{id}`: o primeiro foi
corrigido em `ef057b2` e o segundo continuava lendo cross-tenant com 403 **e** o id no corpo até
ontem).

O que a cascata **ainda** tem de decidir, e que esta batch não decideu: se criar uma empresa e se
aceitar um convite são operações globais por natureza (hoje `POST /internal/companies` está
aberto para admin de tenant e `accept` levanta bloqueio global — ambos declarados, nenhum
corrigido), porque a resposta certa para as duas é o catálogo, e o catálogo é eixo
de **operação**, exatamente onde `USER_CREATE_GLOBAL` e `USER_BLOCK_GLOBAL` já vivem.

---

## ⚠️ Correção de FQCN (2026-10-01, commit `5271ee3`)

`GlobalRowScope` foi criado em `br.com.fusionlf.atlas.ecm.impl.scope` — o **pacote legado**, exatamente o débito `TD-ACL-P3-04` (66+ arquivos na fila de renomeação). Por decisão do responsável técnico, foi movido para `br.com.fusionlf.ecm.commons.impl.scope`.

O move é de **4 arquivos, 4 inserções, 4 remoções**: 2 linhas `package` + 2 linhas `import`. `git diff -M` com `similarity index 99%`. Nenhum símbolo renomeado, reformatado ou reimplementado. H1 **idêntico nos dois lados** (1735 = 1011 + 724, exit 0 duas vezes), com o método de contagem declarado e reconciliado com o log.

**Por que importa:** codigo novo não deve entrar num pacote que será renomeado — ele carregaria o rename junto e o diff dele seria um dos 66+. **Depender de um pacote legado é diferente de morar nele**: o helper precisa de `CompanyContext`, que vive ali, mas não tinha por que ficar. Sem ciclo: o pacote novo importa o legado, nenhum legado importa o novo, e a direção pré-existente `atlas.impl.* → ecm.*` segue intacta.

**Logs em `harness/`** (`h1-suite-VERIFIED.log`, `h1-unit-only-VERIFIED.log`) ainda contêm o FQCN antigo: são **evidência histórica do run anterior ao move** e foram mantidos intactos de propósito. Alterá-los destruiria a prova.
