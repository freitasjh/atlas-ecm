# TASKS — Bug: apagar, bloquear ou remover o portador de `MANAGE` da pasta raiz tranca o tenant inteiro

> Origem: achado no H4 do loop 3 do ciclo `acl-root-everyone-permissao-perdida`
> (`.spec/bugs/acl-root-everyone-permissao-perdida/TASKS.md`, seção "Invariante reescrita"), elevado a
> ciclo próprio em 2026-09-30 por `developer-engineer`.
> Batch de **somente análise**. **Nenhuma correção de produção, nenhuma migration, nenhum G-06 novo.**
> Severidade **P0 de produto**: `503 ROOT_REPAIR_REQUIRED` para **todo** usuário do tenant,
> por **uma** operação de administration rotineira, sem aviso.

---

## Bug

O leitor de prontidão da raiz, `RootAccessStateReaderImpl`
(`access-control/impl`), exige que sobre `MANAGE` da pasta raiz exista um sujeito **identificável e
ATIVO** — `g.subject_everyone = FALSE` (`:48`) mais os dois ramos `= 'ACTIVE'` (`:52-53` usuário,
`:56` grupo). Se nenhum sobra, `RootAccessState.noValidManage()` e o chamador
(`FolderServiceImpl:617-628`, `DocumentServiceImpl:403-...`) lança
`503 ROOT_REPAIR_REQUIRED` **por tenant**, antes de qualquer decisão de ACL.

A invariante do ciclo anterior — *"todo escritor de `node_grant` passa pelo `RootWriteGuard`"* — cobre
quem **escreve** a tabela. Este ciclo é o que ela **não** cobre: **o writers está fora de
`access-control`.** Apagar ou desativar o *sujeito* de um grant existente não escreve em
`node_grant` — o subject sai do alcance por **cascade do Postgres** (`V20260912001:10-11`) ou por
**filtro de status** na própria query do leitor. Nenhum dos dois passa por `RootWriteGuard`, e
`organization` e `identity` **não dependem de `access-control`** (verificado nos `pom.xml`), então
não poderiam consultá-lo mesmo.

### Escopo real: 5 vetores, não 1

O pedido original cobria só "apagar grupo". A leitura do SQL e do código widened o mapa:

| # | Vetor | Mecanismo | Veredito |
|---|---|---|---|
| 1 | **apagar grupo** | hard delete + `ON DELETE CASCADE` remove a linha de `node_grant` | ✅ **REPRODUZIDO** (2×) |
| 2 | **desativar / bloquear grupo** | filtro `og.status='ACTIVE'` (`:56`) — **sem cascade nenhum** | ✅ **REPRODUZIDO** |
| 3 | **remover `company_user`** | delete **lógico** → `REMOVED`; filtro `cu.status='ACTIVE'` (`:52`) | ✅ **REPRODUZIDO** |
| 4 | **bloquear `company_user` / `app_user`** | filtro `cu.status`/`u.status` (`:52-53`) | ✅ **REPRODUZIDO** (4a e 4b) |
| 5 | **apagar company** | `company_id` cascade (`:7`) | ⛔ **INALCANÇÁVEL** — nenhum caminho de escrita |

**Nenhum vetor passa pelo `RootWriteGuard`.** **Nenhum é novo**: os quatro reproduzidos são
**pré-existentes** ao ciclo `acl-root-everyone-permissao-perdida` (que só protegeu o caminho de
escrita em `access-control`), e a invariante registrada naquele ciclo já previa isso — o próprio
allowlist do G-06 nomeia o vetor 1 e o remete para cá.

---

## Ambiente

Postgres **`:5434`** (container descartável `atlas-bug-rgdl-pg`, banco `atlas_ecm_rgdl`, **isolado**),
backend **`:8081`**, frontend `dist` de produção em **`:5176`** com proxy `/api` → `:8081`.
**`:8080`/`:5173`/`:5432`/`:5433` não foram tocados** (pertencem a outros projetos, `~/wsProjeto/hive`).
O container `atlas-ecm-postgres` (o real do projeto) **não foi tocado**; `docker-compose-postgresql.yml`
não foi editado.

Tenant de teste: `companyId=b65103df-4960-44da-ad5d-f9766752c89c`, raiz
`2eda467e-7f24-49dd-82b4-0029f524188e`, admin `companyUserId=2ea8b7af-46f3-4dbe-aaf1-8a1dde2ea967`
(`a91c726d-77d1-4571-a8c8-02f8544a9358`).

---

## Passos de reprodução

### Preparo comum (o cenário que torna os vetores disparáveis)

A raiz nasce com **um** `MANAGE` do admin (`grant_origin=ROOT_SEEDER`). Para tornar um **grupo** o
portador exclusivo:

```bash
POST /internal/groups {"code":"G_CARRIER","name":"Grupo Portador"}                → 201
POST /internal/groups/{G}/members {"companyUserId":"<admin>"}                      → 201
PUT  /internal/folders/{raiz}/permissions
     {"grants":[{"subjectType":"GROUP","subjectGroupId":"<G>",
                 "permissions":["READ","WRITE","DELETE","MANAGE"]}]}               → 200

# baseline — 4/4 = 200
GET /internal/folders/{raiz}/children  → 200
GET /internal/folders/tree?depth=1     → 200
GET /internal/documents/filter         → 200
GET /internal/folders/{raiz}/permissions → 200
```

A reduzão ao portador exclusivo **não viola** o `RootWriteGuard`: `requireRootKeepsIdentifiableManage`
pergunta se o payload novo contém `MANAGE` de sujeito ativo e identificável, e o grupo **é** um. O
guard está certo; o que falta é ele olhar para o que está do **outro** lado.

---

### Vetor 1 — apagar grupo · **REPRODUZIDO**

Via UI (Chrome DevTools), `/groups` → botão **"Excluir: Grupo Portador"** → checkbox → **Excluir**.

```
DELETE /internal/groups/{G}?force=true  → 204
```

**Prova do cascade — leitura direta de `node_grant`:**

```
ANTES:   count(node_grant WHERE subject_group_id=G) = 1
         id=3398c9c4… resource_id=2eda467e… level=4
DEPOIS:  count(node_grant WHERE subject_group_id=G) = 0     ← linha sumiu
         organization_group WHERE id=G → 0 rows
         count(node_grant WHERE resource_id=2eda467e…) = 0   ← raiz sem NENHUM carrier
```

Repetido uma segunda vez com `G_FINAL`: **1 → 0** de novo.

**Efeito:** `children` / `tree` / `documents.filter` → **503 `ROOT_REPAIR_REQUIRED`
(`reason=ROOT_MANAGE_MISSING`)**; `/permissions` → **404**.

**Log:** `GroupServiceImpl` grava `group_action=delete` (`:264`) **antes** do
`MembershipGrantRevocationListener.onGroupDeleted`, que reporta
`acl_action=GROUP_DELETED … action=revoked:0` — **`0`**, porque o cascade já consumiu a linha. O
listener de ACL é `@EventListener`, roda **depois** do delete, e é inócuo aqui.

**Recuperação: IMPOSSÍVEL pela aplicação.** O endpoint de ACL que o ciclo anterior documentou como
caminho de reparo responde **404** (`AclManageGuard.requireManage:63-71` → anti-oracle: o ator não
tem `MANAGE` porque não há mais carrier), e o grupo **não existe mais** para desbloquear. **Só via
SQL.** Este é o vetor mais grave do mapa.

---

### Vetor 2 — bloquear/desativar grupo · **REPRODUZIDO** (o mais barato)

Via UI, `/groups` → botão **"Bloquear: Grupo Portador"**. **Um clique.**

```
PATCH /internal/groups/{G}/status {"status":"BLOCKED"}  → 200
```

**Prova — a linha de `node_grant` CONTINUA; quem muda é a query:**

```
ANTES:   subject_group_id=G  level=4  group_status=ACTIVE
DEPOIS:  subject_group_id=G  level=4  group_status=BLOCKED   ← grant intacto
reader_count (query real do RootAccessStateReaderImpl) = 0   ← mas o leitor não conta
```

**Sem cascade nenhum.** Nenhum dado de ACL muda. O que muda é o predicado `og.status='ACTIVE'` (`:56`).

**Efeito:** 3× **503** + `/permissions` **404** (mesma assinatura do vetor 1).

**Controle negativo (2º portador ACTIVE):**

```
PUT .../permissions com GRUPO + USER admin  → 200
PATCH /internal/groups/{G}/status BLOCKED   → 200
node_grant: 2 linhas — G(BLOCKED) + admin(ACTIVE)
children / tree / documents.filter / permissions → 200 / 200 / 200 / 200
```

✅ O defeito é exclusivamente **"último portador"**, não "grupo bloqueado".

**Recuperação: SIM**, `PATCH /internal/groups/{G}/status {"status":"ACTIVE"}` → 200 → 4/4 = 200.
Esse endpoint é de `organization` e **não** passa por ACL, então sobrevive ao lockout. É a
diferença de blast radius entre o vetor 1 e o vetor 2.

---

### Vetor 3 — remover `company_user` · **REPRODUZIDO** (mecanismo ≠ o esperado)

```
DELETE /internal/company-users/{membro}  → 204
```

**Prova — o cascade NÃO dispara:**

```
company_user WHERE id=… → status = REMOVED          ← delete é LÓGICO, a linha fica
node_grant WHERE subject_user_id=… → 1 row           ← grant intacto, cascade não ocorreu
app_user  WHERE id=… → status = ACTIVE               ← não é u.status
reader_count = 0                                     ← mas o leitor não conta
```

`CompanyUserServiceImpl.remove:640` faz `setStatus(REMOVED)` + `update`, **não** `delete`. Logo o
`ON DELETE CASCADE` de `subject_user_id` (`V20260912001:10`) é **inalcançável por este caminho** — o
efeito vem do filtro `cu.status='ACTIVE'` (`:52`), não do cascade. **Isto refuta a hipótese original
do pedido** (que esperava cascade aqui).

**Efeito:** 3× **503**. Recuperação só via SQL (`PENDING_INVITE`→`ACTIVE` não existe para `REMOVED`).

---

### Vetor 4 — bloquear `company_user` / `app_user` · **REPRODUZIDO** (4a e 4b)

**4a — `POST /internal/company-users/{id}/block` → 200:**

```
cu.status = BLOCKED, u.status = ACTIVE
node_grant na raiz: 1 linha (intacta)
children / tree / documents.filter → 503 / 503 / 503 ; /permissions → 404
```

Isolado o fator: `cu.status` (não `u.status`) é o que zera o reader — é a **mesma** coluna do vetor 3,
mesmo mecanismo, mas por uma operação que **deve** poder bloquear. O problema nunca é bloquear; é
**bloquear o último carrier**.

**Controle negativo:** com admin como 2º portador ACTIVE, `block` no Membro V2 → **4/4 = 200**.

**4b — `POST /internal/users/{id}/block-global` → 204:**

```
cu.status = ACTIVE, u.status = BLOCKED_GLOBAL
node_grant: 1 linha, portador exclusivo
children / tree / documents.filter → 503 / 503 / 503
reader_count = 0
```

**Recuperação: SIM** — `POST /internal/users/{id}/unblock-global` → 204 → tenant volta (o residual
404 do admin é anti-oracle correto: ele não é carrier).

---

### Vetor 5 — apagar `company` · **INALCANÇÁVEL**

`CompanyController` (`company/web/internal`) **não tem `@DeleteMapping`** — só `POST`, `GET`,
`PUT`, `PATCH /{id}/status`. E `CompanyServiceImpl.delete:171-174` é um corpo que **lança**:

```java
public Company delete(Company entity) throws BaseException {
    throw new IllegalArgumentException("Company cannot be deleted, only deactivated");
}
```

Tentativa direta: `DELETE /internal/companies/{id}` → **500**
(`HttpRequestMethodNotSupportedException`, log `GlobalExceptionHandler: Unexpected error type=…`).
`grep` por `companyRepository.delete` em `company`/`bootstrap`: **zero hits**. O `ON DELETE CASCADE`
de `company_id` (`V20260912001:7`) existe, mas **nenhum caminho de escrita o alcança** — e se
alcançasse, o tenant morreria junto, o que é o comportamento correto. **Fechado.**

---

## Evidência

### Screenshots (`.spec/bugs/acl-root-group-delete-lockout/harness/screenshots/`)

| Arquivo | Estado |
|---|---|
| `01-drive-saudavel-antes-vectors.png` | Drive saudável, "Nova pasta" **ativo** (gate de raiz OK) |
| `02-vetor2-bloquear-grupo-drive-503.png` | **Vetor 2**: Drive morto, botões desabilitados, alerta vermelho |
| `03-vetor1-dialogo-excluir-grupo-sem-aviso-de-raiz.png` | Diálogo de exclusão: só pede irreversibilidade — **nenhum aviso** de que o grupo carrega a raiz |
| `04-vetor1-apagar-grupo-drive-503.png` | **Vetor 1**: Drive morto |
| `05-vetor1-final-drive-503-screenshot.png` | **Vetor 1** 2ª execução (CASCADE 1 → 0 de novo) |

### Rede (Chrome DevTools, proxy real)

```
Vetor 2:  PATCH /api/internal/groups/{G}/status  [200]   ← 1 clique, sem warning
          GET   /api/internal/folders/tree?depth=1 [503]  ← {"code":"ROOT_REPAIR_REQUIRED","reason":"ROOT_MANAGE_MISSING"}
Vetor 1:  DELETE /api/internal/groups/{G}?force=true [204]
          GET   /api/internal/folders/tree?depth=1 [503]
          (no mesmo load) GET /api/internal/users/me [200], GET /api/internal/types/filter [200]
```

O `/users/me` e o `/types/filter` em **200** no mesmo load confirmam que **só o Drive morre** —
o gate é de raiz, não de sessão.

### Console

`1 error` por navegação: `Failed to load resource: the server responded with a status of 503`. **0 warns.**

### Banco (leitura direta, nunca pelo corpo da resposta)

| Vetor | `node_grant` antes | `node_grant` depois | reader_count |
|---|---|---|---|
| 1 | 1 linha (grupo) | **0** | 0 |
| 2 | 1 linha (grupo, ACTIVE) | 1 linha (grupo, **BLOCKED**) | 0 |
| 3 | 1 linha (user, ACTIVE) | 1 linha (user, **REMOVED**) | 0 |
| 4a | 1 linha (user, ACTIVE) | 1 linha (user, **BLOCKED**) | 0 |
| 4b | 1 linha (user ACTIVE, u ACTIVE) | 1 linha (user ACTIVE, u **BLOCKED_GLOBAL**) | 0 |

Sem perda de dado: `folders` do tenant continua com suas linhas.

---

## Causa-raiz (ancorada na reprodução)

**O `RootWriteGuard` protege a *forma* do conjunto de carriers; ninguém protege o conjunto *quando o
carrier sai de cena* — e há dois caminhos para isso que nenhum deles enxerga.**

1. **Cascade (vetor 1).** `node_grant.subject_group_id` tem `ON DELETE CASCADE`
   (`V20260912001:11`). `GroupServiceImpl.delete:263` faz hard delete sem consultar nada sobre a raiz.
   A aresta de conhecimento que hoje existe (`RootNodeAwareness`, ADR-023) fica dentro de
   `access-control`/`document`, e `organization` não tem e não pode ter essa dependência.

2. **Filtro de status (vetores 2, 3, 4).** O leitor filtra `cu.status`/`u.status`/`og.status = 'ACTIVE'`.
   O `RootWriteGuard` **também** exige ACTIVE do lado do escritor
   (`isActiveMembership:227-245`, `isActiveGroup:247-250`) — mas só **no instante do write**. Um status
   que muda **depois** não passa por lá. A regra está escrita em dois lugares que não se encontram:
   o escritor verifica no momento da concessão, o leitor verifica a cada leitura, e **ninguém verifica
   na transição de status**.

**Por que o ciclo anterior não pegou:** ele protegeu a *divergência escritor↔leitor no payload*. Esta
é a divergência escritor↔leitor **no tempo** — o mesmo par de perguntas, separadas por uma transição
de estado que nenhum dos dois lados observa.

---

## Mapa da classe

| # | Vetor | Mecanismo | `arquivo:linha` | Quem pode acionar | O que acontece com a raiz | Blast radius | Veredito | Origem |
|---|---|---|---|---|---|---|---|---|
| 1 | apagar grupo | hard delete + `ON DELETE CASCADE` | `GroupServiceImpl.java:263` (+ `:266` `GroupDeleted`); `V20260912001__create_access_control.sql:11` | `GROUP_DELETE` → `PLATFORM_ADMIN`, `COMPANY_ADMIN` (`PermissionCatalog:99` `all`) | **vira 503 para o tenant inteiro** | **total, IRRECUPERÁVEL pela aplicação** (só SQL) | REPRODUZIDO 2× | pré-existente |
| 2 | bloquear grupo | filtro `og.status='ACTIVE'` | `RootAccessStateReaderImpl.java:56`; `GroupServiceImpl.patchStatus:217-240` | `GROUP_BLOCK` → `all` (`PermissionCatalog:100`) | **vira 503 para o tenant inteiro** | total, **recuperável** (`PATCH status=ACTIVE`) | REPRODUZIDO | pré-existente |
| 3 | remover `company_user` | delete **lógico** → `REMOVED`; filtro `cu.status='ACTIVE'` | `CompanyUserServiceImpl.remove:640`; `RootAccessStateReaderImpl.java:52` | `USER_WRITE` → `all` (`PermissionCatalog:94`) | **vira 503 para o tenant inteiro** | total, **só SQL** (`REMOVED` é terminal) | REPRODUZIDO | pré-existente |
| 4a | bloquear `company_user` | filtro `cu.status='ACTIVE'` | `CompanyUserServiceImpl.block:581-608`; `RootAccessStateReaderImpl.java:52` | `USER_BLOCK` → `all` (`PermissionCatalog:95`) | **vira 503 para o tenant inteiro** | total, **recuperável** (`POST /unblock`) | REPRODUZIDO | pré-existente |
| 4b | bloquear `app_user` (global) | filtro `u.status='ACTIVE'` | `UserServiceImpl.blockGlobal:197-222`; `RootAccessStateReaderImpl.java:53` | `USER_BLOCK` → `all` | **vira 503 para o tenant inteiro** | total, **recuperável** (`POST /unblock-global`) | REPRODUZIDO | pré-existente |
| 5 | apagar company | `company_id` cascade | `CompanyServiceImpl.delete:172-173` (lança); sem `@DeleteMapping` em `CompanyController` | — | (o tenant morreria junto) | — | **INALCANÇÁVEL** | pré-existente |

**Membros inativos do mapa — verificados, não supostos:**

- *Não existe* nenhuma política/guarda/`@HasPermission` que impeça os vetores 1-4.
  `grep -rn "RootNodeAwareness\|RootAccessStateReader\|RootWriteGuard" backend/organization backend/identity`
  → **vazio**. `organization/impl/pom.xml` e `identity/impl/pom.xml` **não** declaram
  `atlas-ecm-access-control-*`: a dependência que faria o guard ser consultável **não existe**, e
  criá-la seria um ciclo de bounded context.
- *Não existe* veto em `organization` sobre carrier da raiz: `grep -rni "node_grant\|root"
  backend/organization/impl/src/main/java` → **vazio**.
- O endpoint de **criação** de tenant não é vetor: `CompanyServiceImpl.create` provisiona a raiz e
  `TenantAdminRootGrantListener` semeia via `RootGrantSeeder` **na mesma transação** (log:
  `Tenant root provisioned` → `Root seed completed activeAdminCount=1` → `TENANT_ADMIN_ASSIGNED`).

### Perguntas respondidas

**1. O `ON DELETE CASCADE` realmente remove a linha?** **Sim — para `subject_group_id`.**
`count` em `node_grant WHERE subject_group_id=G`: `1` → `0`, duas vezes, com `organization_group` em
0 linhas. **Para `subject_user_id`, não**: `CompanyUserServiceImpl.remove:640` é lógico, a linha
`node_grant` **permanece** (1 row) e só o `cu.status` muda para `REMOVED`. O cascade de
`subject_user_id` é **inalcançável pelo endpoint de remoção**.

**2. Existe política que impeça?** **Não.** Verificado por `grep` nos três eixos (código, `pom.xml`,
policies). O único veto existente é `RootWriteGuard`, que vive dentro do fluxo de escrita de
`node_grant` e, por construção, não vê um `DELETE` em `organization_group`.

**3. Apagar/desativar portador **fora** da raiz é seguro?** **Sim — confirmado, e é o comportamento
certo.** Reproduzido: grupo `G_SUB` como portador exclusivo de uma **subpasta**
(`bb4576d6-…`), bloqueado → `children` da subpasta **200**, `tree` **200**, `documents.filter` **200**.
Nenhum 503. O leitor só cuida da raiz, por desenho (`RootAccessStateReaderImpl:28-58` filtra
`f.code='ROOT'`). Fora da raiz, o efeito é **exposição/perda de acesso naquele nó** — um problema real
com um reparo diferente, como o próprio `RootWriteGuard:88-91` já registra. **Não é a mesma classe
de defeito e não deve ser vigiado junto.**

**4. Controle negativo.** Todos os vetores reproduzidos têm negativo verde: com um **segundo portador
ACTIVE**, os 4 endpoints de conteúdo voltam a **200/200/200/200**.
Evidência: vetor 2 → `PUT` com GRUPO+USER, `PATCH BLOCKED`, 4/4 = 200; vetor 4a → admin ACTIVE +
membro BLOCKED, 4/4 = 200. Isso isola a causa: **não é "grupo/usuário bloqueado" nem "cascade", é
"nenhum carrier válido sobra"**.

**5. Qual é o vetor mais barato de acionar por um usuário comum?**
**Vetor 2 (bloquear grupo).** Motivos, todos verificados:

- **1 clique** na UI (`/groups` → "Bloquear"), contra **3 interações** do vetor 1
  (Excluir → checkbox → Excluir);
- **sem confirmação, sem irreversibilidade, sem `force`** — o vetor 1 exige `force=true` e checkbox;
- **nenhum aviso**: o diálogo do vetor 1 pergunta só "entendo, é irreversível", sem mencionar a raiz;
- é **acionável por engano**: bloquear um grupo é uma tarefa de rotina da tela de Grupos, e nada na
  tela diz que aquele grupo pode estar segurando a raiz;
- o estado resultante (**`BLOCKED`**) é **visualmente reversível** — o usuário tende a tentar
  "resolver" o Drive primeiro, e o botão **Desbloquear** está na mesma tela, o que mascarou o
  incidente no primeiro teste.

As permissões exigidas (`GROUP_DELETE`, `GROUP_BLOCK`, `USER_WRITE`, `USER_BLOCK`) são todas `all`
= `{PLATFORM_ADMIN, COMPANY_ADMIN}` (`PermissionCatalog:86,94,95,99,100`), **não** `COMPANY_MEMBER`.
**Isto define a severidade**: o vetor exige privilégio de tenant, o que **não** é mitigação suficiente
para um P0 — o ator é justamente quem tem poder para trancar o tenant inteiro por acidente, e tem
**nenhum caminho dentro do produto para desfazer** (exceto o vetor 2, e mesmo assim precisa saber que a
causa é o grupo). Um `COMPANY_ADMIN` não é um atacante aqui; é o operador de confianza.

**6. O `G-06` pega algum deles?** **Nenhum.** Três razões independentes, todas verificadas:

1. **Escopo de arquivo.** `NodeGrantWriteGuardArchitectureTest:66` resolve
   `SOURCE_ROOT` = `src/main/java` **do módulo `access-control/impl`** (`resolveSourceRoot:427-437`
   sobe a árvore até achar `…/accesscontrol/impl/service/RootWriteGuard.java`). Os vetores vivem em
   `organization/impl` e `identity/impl` — **fora da árvore varrida**.
2. **Forma detectada.** O detector casa três padrões: mutação em `NodeGrantRepository`
   (`REPO_MUTATION:274-277`), mutação na porta `NodeGrantService` (`PORT_MUTATION:279-281`) e DML
   crua nomeando `node_grant` (`RAW_DML:283-284`). `GroupServiceImpl.delete:263` escreve em
   `organization_group` (`GroupRepository.delete`), **não** em `node_grant` — **nenhum dos três casa**.
   `patchStatus:228` é `setStatus` numa entidade de grupo: idem. `CompanyUserServiceImpl.block:581`:
   idem.
3. **Natureza do dano.** Mesmo que o G-06 varresse `organization`, a unidade de escrita de
   `node_grant` **não existe** nesses caminhos — o dano é um **efeito colateral de cascade e de filtro
   de status**, não uma escrita. Um detector de "quem escreve `node_grant`" não tem o que casar.

**O que precisaria mudar para pegar:** não é "amplicar o G-06" — é um detector de **outra classe**.
O `G-06` responde *"quem escreve a tabela?"*; este bug é *"quem tira o **sujeito** de cena?"*. Um
`G-07` teria de varrer, em `organization/impl` + `identity/impl`, os métodos que **(a)** mutam o
status ou removem a linha de `organization_group`/`company_user`/`app_user` e **(b)** são alcançáveis
por um endpoint `@HasPermission` de escrita, e exigir que cada um consulte uma porta de
prontidão da raiz — a **porta invertida** do ADR-023, mas com o contrato de **consulta** ("este
sujeito é carrier do MANAGE da raiz?") e não de coordenadas. Alternativa mais barata e mais
estrutural: um **trigger** `BEFORE DELETE`/`BEFORE UPDATE OF status` nas três tabelas de sujeito,
que recusa a operação quando a linha removida for o último `MANAGE` válido da raiz — o que **fecha a
classe inteira**, e não suas instâncias conhecidas, inclusive as rotas futuras.

---

## H4 — Avaliação contínua

**Telas**

- 🔴 **P1 (segurança/UX)** — A mensagem do Drive para `ROOT_MANAGE_MISSING` é **factualmente falsa**
  neste ciclo. Ela diz *"A única permissão de Gestão da pasta raiz desta empresa passou a ser de Toda
  a empresa"* (screenshot `02`). Nenhum `EVERYONE` foi concedido: o portador era um **grupo** que foi
  **bloqueado**. O usuário é apontado para a causa errada — e a causa que o texto nomeia
  (`EVERYONE`) é justamente a que **não** pode consertar sozinho. Era o defeito de UX já registrado
  no ciclo anterior (`driveErrors.ts:48-60` mapeia os motivos para 1 mensagem), e este ciclo mostra
  que o problema é **pior do que se pensava**: não é só "a raiz não foi criada", é **"alguém concedeu
  acesso público"**, que é falso em 4 dos 5 vetores.
- 🔴 **P1** — O diálogo de exclusão de grupo (`03`) **não menciona** que o grupo pode estar segurando
  a raiz. Um aviso de "este grupo concede Gestão na pasta raiz desta empresa" seria a defesa de
  primeiro nível mais barata.
- ✅ AUI em si funciona: estados de loading/empty/error presentes, i18n aplicado, snapshot renderiza,
  sem tela branca, sem rota duplicada.

**Regras de negócio**

- ✅ **Isolamento multi-tenant**: os 4 endpoints com 503 são do tenant **só**; `/users/me` e
  `/types/filter` em 200 no mesmo load. A falha é de raiz, não de sessão nem de tenant.
- 🔴 **Ordem dos gates**: prontidão (503) **domina** ACL (404). Quem não é carrier vê **404**, quem é
  vê **503** — a mesma causa, duas respostas. Verificado: admin sem carrier próprio recebeu 404 em
  `tree` enquanto o tenant estava quebrado. Isso é **anti-oracle funcionando** (o 404 não revela o
  503), mas significa que o operador não consegue distinguir "perdi acesso" de "o tenant está quebrado"
  — e a tela **não diz qual dos dois**.
- ⚠️ `AUDIT`: `MembershipGrantRevocationListener` reporta `revoked:0` no vetor 1 — a trilha de ACL
  registra que "revogou 0 grants", o que é **verdade mas enganoso**: nada foi revogado porque a
  cascade já tinha comido tudo. Um incidente de auditoria lido por essa linha subestima o que houve.

**Lógica**

- ⚠️ `403` vs `404`: correto e desirable (anti-oracle). Sem ação.
- ✅ Fora da raiz o comportamento é o correto (pergunta 3) — nenhuma mudança necessária lá.

**Performance**

- ✅ Nenhum achado novo. A query do leitor é tenant-scoped e indexada
  (`idx_node_grant_lookup`, `V20260912001:33`); roda 1× por requisição de conteúdo.

---

## Soluções propostas — **NENHUMA implementada**

### S-1 — Trigger no banco sobre as tabelas de sujeito

`BEFORE DELETE` em `organization_group`/`company_user`/`app_user` e `BEFORE UPDATE OF status`,
recusando (`RAISE EXCEPTION`) quando a linha removida/alterada for o último `MANAGE` válido da raiz
do tenant — usando a **mesma** predicado do leitor.

- **Prós:** fecha a **classe inteira**, inclusive rotas futuras e as que ninguém mapeou; não exige
  mudar 4 bounded contexts; fail-closed por construção; independe de `@HasPermission` e de
  `@HasPermission` do chamador.
- **Contras:** DDL → migration (fora do escopo deste batch); o predicado do leitor ficaria **duplicado**
  em SQL, e as duas cópias podem divergir — exatamente a classe de defeito do ciclo anterior; a
  violação aparece como erro de banco (500/23514), exigindo tradução para um código de domínio
  consistente; `platform`/`document` também escrevem status e teriam de ser incluídos.

### S-2 — Porta de consulta invertida + guarda em `organization` e `identity`

Estender a porta do ADR-023 (`RootNodeAwareness`) com uma **segunda** pergunta —
*"este sujeito é carrier do `MANAGE` da raiz?"* — implementada em `document/impl`, e fazer
`GroupServiceImpl.delete`/`patchStatus` e `CompanyUserServiceImpl.block`/`remove`/`blockGlobal`
consultá-la antes de agir. `409 LAST_MANAGE_REQUIRED` (irmão do que o `RootWriteGuard` já emite).

- **Prós:** erro de domínio com status e código corretos; segue o padrão já aceito no ADR-023
  (porta invertida, `organization` não depende de `access-control`); testável com Mockito sem
  container; mensagem útil.
- **Contras:** **reintroduz "todo chamador precisa lembrar de consultar o guard"** — que é
  literalmente a classe de defeito que o R-12 do ADR-022 e o G-06 do ciclo anterior reconhecem;
  5 call sites em 2 contextos; e a consulta é **um `COUNT` a cada write de status**, o que é
  desperdício na esmagadora maioria dos casos (o grupo nem é carrier). Precisa do detector
  complementar para não reincidir.

### S-3 — Evento de domínio + consumidor no `access-control`

`organization` publica `GroupDeleted`/`GroupStatusChanged` **antes** do write; `access-control`
consome, checa a prontidão e **recusa** (`409`) se a operação=strarvaria a raiz.

- **Prós:** o conhecimento de ACL fica em `access-control`; reaproveita o `processed_event` já
  existente para idempotência; `GroupDeleted` **já existe** (`GroupServiceImpl:266`).
- **Contras:** evento síncrono que **recusa** é contrato novo (o listener hoje é
  `REQUIRED` e fail-closed, mas **já roda depois do delete** — ordem teria de inverter, o que muda
  semântica de domínio); `CompanyUserServiceImpl` precisaria de 3 eventos novos; 5 call sites de
  novo, com o mesmo custo de "lembrar de publicar" que a S-2.

### S-4 — Escolha de produto: **o admin não pode ficar sem `MANAGE` próprio da raiz**

Seed sempre dá `MANAGE` ao admin, e um **veto de escrita** impede que o último `MANAGE` pessoal do
admin na raiz saia (seja por replace, seja por remoção do sujeito). Os grupos passam a ser
*complementares*, nunca a única fonte.

- **Prós:** mata a **premissa** dos 5 vetores de uma vez, em vez de proteger cada transição; é
  uma regra **de negócio** ("o tenant sempre tem um administrador com gestão") e não um remendo
  técnico; barato — cabe no `RootWriteGuard`/seeder já existentes.
- **Contras:** é uma **decisão de produto**, não de engenharia (ver pergunta abaixo); muda o que o
  painel de permissões pode expressar na raiz; exige migration se a garantia virar invariante de
  banco; pode frustrar o modelo "grupos são a unidade de permissão".

### Recomendação

**S-4 como direção** (a invariante que torna a classe impossível) **+ S-2 como defesa de curto prazo**
(para os tenants já expostos e para o que a S-4 ainda não cobrir, ex.: grupo externo), **+ G-07** na
forma de detector de *transição de sujeito* (não de escrita de tabela), porque S-2 sozinha é
"todo chamador lembra" e o ciclo anterior provou que essa classe volta.

---

## Arquivos afetados (por uma futura batch de correção — **nada alterado aqui**)

| Contexto | Arquivo | Mudança hipotética |
|---|---|---|
| `organization/impl` | `service/GroupServiceImpl.java` (`delete` :244-273, `patchStatus` :217-240) | consultar a guarda antes do write |
| `identity/impl` | `service/CompanyUserServiceImpl.java` (`remove` :633-652, `block` :580-611) | idem |
| `identity/impl` | `service/UserServiceImpl.java` (`blockGlobal` :197-222) | idem |
| `access-control/api` | `service/RootNodeAwareness.java` (novo método) | pergunta "este sujeito é carrier da raiz?" |
| `document/impl` | `acl/DocumentRootNodeAwareness.java` | implementar o novo método (mesmo padrão ADR-023) |
| `access-control/impl` | novo `RootCarrierGuard.java` | a **decisão**, em 1 classe (como `RootWriteGuard`) |
| `access-control/impl` | `RootAccessStateReaderImpl.java` | ⚠️ **hoje é a trava do P0 anterior — não tocar sem SPEC nova** |
| `access-control/impl` | `test/…/NodeGrantWriteGuardArchitectureTest.java` | G-07 (novo, classe distinta) |
| `frontend` | `lib/errorRecovery.ts` / `modules/drive` | 1 mensagem por `reason` real (o `EVERYONE` é falso em 4/5 vetores) |
| `frontend` | `modules/groups` (diálogo de exclusão) | aviso "este grupo concede Gestão na raiz" |
| `dbupdate` | nova migration | **só se** S-1 ou S-4 forem escolhidas |

**Nenhum desses arquivos foi tocado neste batch.**

## Testes necessários (futuros, não escritos aqui)

- **UT** `GroupServiceImplTest` / `CompanyUserServiceImplTest` / `UserServiceImplTest`: com o grupo /
  usuário como **único** carrier → `409`; com **2º** carrier ACTIVE → sucesso (o **controle
  negativo**, que é o que impede o guard de ser inútil); carrier **não** da raiz → sucesso.
  *(Portão de herança: varrer a árvore de herança de `GroupServiceImpl` **antes** de escrever com
  Mockito — ela injeta `GroupRepository`, `GroupMemberRepository`, `CompanyUserService`,
  `GroupSeedService`, `DomainEventPublisher`, `GroupDomainMapper`, e depende de `CompanyContext`
  estático.)*
- **IT** de integração por vetor (5 vetores × [repro +negativo]), em `integration-test/`, com
  PostgreSQL real via Testcontainers: cada uma prova `503` nos 4 endpoints **e** o retorno a `200`
  com o 2º carrier.
- **IT do cascade**: asserção explícita de `count(node_grant WHERE subject_group_id=…)` antes/depois
  do delete — hoje **nenhum teste prova isso**.
- **Detector estático** da classe "transição de sujeito" (G-07), com o mesmo formato de allowlist
  viva do G-06.
- **IT do gate negativo**: adicionar um segundo carrier **não** pode ser barrado.

## Riscos

- **R-1 — Sobre-proteção.** Se o guard recusar demais, um tenanthealthy fica sem poder gerenciar
  um grupo que ele legitimamente quer remover. Mitigação: o **controle negativo** por vetor, e a
  recusa deve ser `409` (retry após criar outro carrier), nunca um veto silencioso.
- **R-2 — Nova dependência indevida.** A S-2/S-3 pode tempted a adicionar
  `atlas-ecm-access-control-api` em `organization/impl`, criando um ciclo de bounded context. A porta
  invertida do ADR-023 existe **precisamente** para evitar isso.
- **R-3 — Divergência entre a predicado do leitor e o do writer.** É o defeito do ciclo anterior. A
  S-2/S-3 repetem a pergunta em outro lugar → precisa do G-07, ou nasce a mesma classe.
- **R-4 — Regressão em tenants já quebrados.** Um guard novo que recusa a **transição** não pode
  impedir a **transição que repara** (desbloquear, reativar). O `RootWriteGuard` já tem esse
  cuidado (`inherit=false` é no-op, `:127-129`); o novo precisa do mesmo.
- **R-5 — Regra de produto impostada.** S-4 muda o que o cliente pode expressar. Se for escolhida sem
  resposta à pergunta abaixo, é uma decisão de engenharia tomando um papel de produto.

## Blast radius

- **Alcance:** 1 tenant por incidente (o gate é por `companyId`); **todos** os usuários do tenant,
  exceto quem Happens de ter carrier próprio (esses veem 404 em vez de 503).
- **Dados:** **nenhuma perda**. `folders`/`documents` intactos. É bloqueio de **leitura**.
- **Duração:** até reparo humano. Vetores 2/4a/4b: reparo por API, **se** o operador souber a causa.
  Vetores 1 e 3: **só por SQL**.
- **Detecção:** nenhuma. Nenhum aviso, nenhuma confirmação, nenhum log de severidade — o único sinal
  é o 503 no Drive.
- **Classe:** 4 vetores de **6** medidos são reproduzidos; o 5º é inalcançável. **Todos pré-existentes.**
  Nenhum introduzido por este batch — este batch **não escreveu código de produção**.

## Pergunta de produto — precisa de resposta antes da B2

**Um `COMPANY_ADMIN` deve poder ficar sem `MANAGE` próprio na pasta raiz, se isso for feito
através de um grupo — e, se não puder, o sistema deve recusar a operação (S-4) ou avisar apenas?**

A pergunta não é técnica porque as duas respostas são defensáveis e mudam o escopo inteiro:

- **"Não pode"** → S-4 é a correção: garante por invariante que nenhum dos 4 vetores reproduzidos
  consegue formar, inclusive os caminhos futuros. O `RootWriteGuard` vira a **segunda** defesa, não a
  primeira.
- **"Pode, mas com aviso"** → S-2/S-3 + aviso de UI: o operador **pode** trancar o tenant por engano e
  **não há reparo dentro do produto** para os vetores 1 e 3. Isso é uma decisão consciente de produto
  com custo operacional (suporte precisa de runbook de SQL) — precisa ser escrita e aceita, não
  assumida.

Enquanto isso não for respondido, **os vetores 1 e 3 permanecem sem caminho de recuperação dentro do
produto**, e essa é a decisão de risco que o ciclo pai precisa registrar.

---

## H1 — Suite completa

```bash
cd backend && ./mvnw -o clean install -Dintegration.test.skip=false -Pintegration
```

**Exit code 0 · BUILD SUCCESS** · log `/tmp/opencode/rgdl-h1.log`

| Camada | Testes | Falhas | Erros | Skips |
|---|---|---|---|---|
| **unit** (surefire) | **951** | 0 | 0 | 0 |
| **IT** (failsafe, Testcontainers) | **656** | 0 | 0 | 0 |
| **TOTAL** | **1607** | **0** | **0** | **0** |

17 blocos de unit (maiores: `access-control/impl` 268, `document/impl` 144, `identity/impl` 133,
`company/impl` 80) e 2 de IT (`bootstrap` 654, `metadata/web/internal` 2). **Débito pré-existente:
zero** — nada a sanear.

*(Frontend não foi re-testado neste batch: nenhum arquivo de `frontend/` foi tocado.)*

## H3 — Harness (Chrome DevTools, browser real)

- **Backend `:8081`:** UP · **Frontend `:5176`:** UP (build de produção + proxy `/api`)
- **Wipe:** banco novo `atlas_ecm_rgdl` em container descartável; **27 migrations** aplicadas
  (`Successfully applied 27 migrations … now at version v20260928001`)
- **Console:** **1 error** por navegação quebrada (`Failed to load resource: … 503`) · **0 warns**
- **Network:** `/users/me` **200**, `/types/filter` **200**, `folders/tree` **503** — *só* o Drive morre
- **Screenshots:** os 5 listados em *Evidência*
- **Responsivo / a11y:** não reavaliados (o defeito não é de layout); o snapshot confirma `aria-label`
  nos botões e diálogo `modal` presente

## H5 — Encerramento

```
$ lsof -i :8081 || echo "8081 free"
$ lsof -i :5176 || echo "5176 free"
$ lsof -i :5434 || echo "5434 free"
```

**Postgres:** container `atlas-bug-rgdl-pg` **removido** ao fim. `atlas-ecm-postgres` (o do projeto)
**nunca foi parado, reiniciado ou consultado**; `docker-compose-postgresql.yml` **não foi editado**.
Nenhuma migration criada, nenhuma aplicada ao banco do projeto.

**Brain:** gravado em `regras/atlas-ecm/acl/*` e `estudos/atlas-ecm/acl/*` (scope `projetos`, **sem**
prefixar `projetos/` no path).