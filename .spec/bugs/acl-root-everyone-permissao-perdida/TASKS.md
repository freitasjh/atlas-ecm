# TASKS — Bug: conceder EVERYONE na pasta RAIZ tira o acesso de TODO o tenant

> Origem: relatório do usuário na sessão de 2026-09-27, analisado em 2026-09-29 por
> `developer-engineer` (batch de **somente análise**, sem correção de produção).
> Severidade **P0 de produto**: reproduz por HTTP em qualquer tenant, com perda total do Drive
> para **todos** os usuários do tenant — inclusive quem executou a operação.
> **Nenhuma correção foi aplicada neste batch.** A decisão de corrigir volta ao usuário no portão B1→B2.

---

## Bug

Em um tenant saudável, um `COMPANY_ADMIN` concede o sujeito `EVERYONE` na **pasta raiz** pelo
endpoint de replace-all (P2, `PUT /internal/folders/{id}/permissions`) com `permissions` cumulados
até `MANAGE`. O write é **aceito com HTTP 200** e persiste uma única linha em `node_grant` com
`subject_everyone = TRUE`, `subject_user_id IS NULL`, `level = 4`.

A partir daí, **todo** endpoint de conteúdo do tenant responde **HTTP 503**:

```
{"message":"ROOT_REPAIR_REQUIRED: root has no valid MANAGE grant; authorized human repair and audit are required","status":503}
```

Isso atinge **os dois papéis**:

- o `COMPANY_MEMBER` que **não participou** da operação — não consegue nem `tree`, nem `children`,
  nem `filter`, nem ler uma pasta filha por id direto;
- o próprio `COMPANY_ADMIN` que **executou** a operação — a tela `/drive` inteira cai.

Não há perda de dado: as pastas e os documentos continuam no banco. É um **bloqueio de leitura
do tenant inteiro**, e a mensagem que o usuário lê na tela é enganosa (ver *H4 / Telas*).

### Escopo real: **não** é só "conceder EVERYONE"

A classe do erro é mais larga que o relato. **Dois** caminhos de escrita independentes produzem o
mesmo `503 ROOT_REPAIR_REQUIRED` global, e ambos estão na raiz:

| # | Caminho de escrita | Endpoint | Reproduzido |
|---|---|---|---|
| **A** | replace-all que deixa `EVERYONE MANAGE` como **único** sujeito na raiz | `PUT /internal/folders/{id}/permissions` | ✅ sim |
| **B** | set-inheritance com `inherit=true` na **raiz** | `PUT /internal/folders/{id}/permissions/inheritance` | ✅ sim |

O caminho **B** não tem nada a ver com `EVERYONE` e trava o tenant do mesmo jeito.

---

## Passos de reprodução (ambiente real)

Ambiente: Postgres **`:5434`** (container `atlas-ecm-postgres-uxb`, 27 migrations), backend
**`:8081`**, frontend build de produção em **`:5176`** (proxy `/api` → `:8081`).
Portas `:8080`/`:5173`/`:5432`/`:5433` **não foram tocadas** (pertencem a outros projetos).

```bash
# 0. Tenant com 2 usuários (1 COMPANY_ADMIN + 1 COMPANY_MEMBER)
POST /internal/registrations  {"company":{"legalName":"ACL Iso Ltda","tradeName":"ACL Iso",
  "document":"33344455566683","mainEmail":"contato@acliso.test"},
  "admin":{"name":"Admin Iso","email":"admin@acliso.test","password":"SenhaForte123"}}
→ 201, companyId=e97cf444-b5a2-49fd-8f1f-add5d0099622

POST /internal/company-users {"name":"Membro Iso","email":"membro@acliso.test",
  "roleIds":["COMPANY_MEMBER"]}          # senha default Atlas@123, must_change_password=true
→ 201, companyUserId=88e98510-dbc3-4ce8-b92c-ab62e071a1f8

# 1. BASELINE — estado saudável
GET  /internal/folders/de8fa474-.../children        (admin) → 200, 1 item
node_grant na raiz: 1 linha, subject_user_id=<admin>, level=4, grant_origin=ROOT_SEEDER

# 2. OPERAÇÃO (o que o painel de permissões faz)
PUT  /internal/folders/de8fa474-.../permissions
     {"idempotencyKey":"browser-repro-everyonly-001","confirmPublicExposure":true,
      "grants":[{"subjectType":"EVERYONE",
                 "permissions":["READ","WRITE","DELETE","MANAGE"]}]}
→ 200  {"grants":[{"subjectType":"EVERYONE","subjectUserId":null,"level":"MANAGE"}],
        "warnings":[{"code":"EVERYONE_PUBLIC_EXPOSURE","subjectType":"EVERYONE"}]}

# 3. DEFEITO OBSERVADO
node_grant na raiz: 1 linha, subject_everyone=t, subject_user_id=NULL, level=4

GET /internal/folders/{root}/children   (ADMIN, quem executou)      → 503 ROOT_REPAIR_REQUIRED
GET /internal/folders/{root}/children   (MEMBRO, que NÃO executou) → 503 ROOT_REPAIR_REQUIRED
GET /internal/folders/tree                                        → 503 ROOT_REPAIR_REQUIRED
GET /internal/documents/filter                                    → 503 ROOT_REPAIR_REQUIRED
GET /internal/folders/{subpasta}        (MEMBRO, id direto)       → 404 (anti-oracle: `requireReadableRoot` roda antes)
```

### Evidência de tela (Chrome DevTools, browser real)

| Arquivo | Estado |
|---|---|
| `harness/screenshots/01-drive-saudavel-antes.png` | Drive com 1 item, botões ativos |
| `harness/screenshots/02-drive-503-root-repair-depois.png` | **Drive morto**: `0 item(ns)`, "Nova pasta" e "Enviar arquivo" desabilitados, alerta "A pasta raiz desta empresa não foi criada…" |
| `harness/screenshots/03-drive-recuperado.png` | Após o reparo, Drive volta a 1 item |

- **Network:** `GET /api/internal/folders/tree?depth=1 → 503`
  (body: `{"message":"ROOT_REPAIR_REQUIRED: root has no valid MANAGE grant; …","status":503}`).
  `GET /internal/users/me → 200` e `GET /internal/types/filter → 200` no mesmo load — ou seja,
  **só o Drive morre**; o resto do tenant continua de pé, o que confirma o gate como sendo de raiz.
- **Console:** 1 erro — `Failed to load resource: the server responded with a status of 503`.

### Recuperação (importante para o blast radius)

O tenant **não fica irrecuperável**, e o caminho é o mesmo endpoint P2:

```
PUT /internal/folders/{root}/permissions
    {"idempotencyKey":"browser-recovery-001","confirmPublicExposure":false,
     "grants":[{"subjectType":"USER","subjectUserId":"<admin company_user>",
                "permissions":["READ","WRITE","DELETE","MANAGE"]}]}
→ 200   e  GET .../children volta a 200
```

Isto é possível porque `requireLastManage` (o guarda que deveria ter barrado a operação) roda
**antes** da mutação, sobre o payload **novo** — e um payload novo que contenha `MANAGE` passa,
mesmo que o `MANAGE` estivesse apenas no `EVERYONE` que se está removendo. Por isso o write
invalido é aceito; e por isso a recuperação funciona (o admin tem MANAGE efetivo **via** o próprio
`EVERYONE` quebrado, que ainda o autoriza a escrever).

O caminho **B** (`inherit=true` na raiz) é recuperado por `PUT .../inheritance {"inherit":false}`
com o mesmo 200 — **não** por P2.

---

## Causa raiz (arquivo:linha, ancorada na reprodução)

### Causa 1 — o write aceita um estado que o reader considera tenant morto

`backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/service/PermissionApplicationServiceImpl.java:357-368`

```java
private void requireLastManage(PermissionReplaceCommand command, List<GrantCommand> requested) {
    boolean inherit = inheritanceReader.inheritPermissions(...);
    if (inherit) {
        return;                                        // ← 357-360: raiz tem inherit=false, então NÃO retorna aqui
    }
    boolean keepsManage = requested.stream()
            .anyMatch(grant -> grant.capabilities().level() == PermissionLevel.MANAGE);   // ← 363-364
    if (!keepsManage) {
        throw new LastManageRequiredException();
    }
}
```

O predicado olha **o nível do payload novo**, sem distinguir **o sujeito**. Um `EVERYONE` com
`MANAGE` satisfaz `keepsManage == true`. Não há nenhuma noção de "raiz" nesta classe — a hipótese
registrada na sessão de 2026-09-27 acertou **esse** ponto — então o estado `root = {EVERYONE MANAGE}`
é aceito e commitado.

### Causa 2 — o reader de prontidão da raiz exclui `EVERYONE` por construção

`backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/service/RootAccessStateReaderImpl.java:28-58`

```sql
AND g.level = 4
AND g.subject_everyone = FALSE        -- ← linha 48: EVERYONE NUNCA conta como MANAGE válido
AND ( (g.subject_user_id IS NOT NULL AND … cu.status='ACTIVE' AND u.status='ACTIVE')
   OR (g.subject_user_id IS NULL     AND … og.status='ACTIVE') )
```

`RootAccessState.read` retorna `RootAccessState.noValidManage()` (linha 78) quando a contagem é 0.

### Causa 3 — todo endpoint de conteúdo consulta essa prontidão **antes** de qualquer decisão de ACL

`backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/FolderServiceImpl.java:582-596`
`backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/DocumentServiceImpl.java:378-393`

```java
RootAccessState state = rootAccessStateReader.read(companyId, root.getId());
if (state == null || !state.isReady()) {
    throw rootRepairRequired("root has no valid MANAGE grant");   // → 503, para TODO usuário do tenant
}
```

Chamadores (todos por tenant, não por usuário): `FolderServiceImpl` linhas **244, 261, 285, 310,
312, 353, 387** e `DocumentServiceImpl` linhas **213, 237**. Como `requireReadableRoot` roda antes
de `requireFolder`/`aclGate.require`, o `503` vence o `404` anti-oracle e a grants list — **ninguém
no tenant consegue nem tentar** se reparar. O único caminho de recuperação é o `MANAGE` residual
do `EVERYONE` quebrado, o que é acidental.

### Por que a hipótese da sessão de 2026-09-27 estava **errada**

A hipótese registrada era: *"sobrando apenas a linha EVERYONE (subject_user_id IS NULL), a projeção
de nível efetivo descarta a linha e todos os usuários caem para nível zero."*

**Refutada por reprodução.** `NodePermissionResolver.appliesTo`
(`backend/access-control/impl/.../resolver/NodePermissionResolver.java:107-116`) trata
`EVERYONE` explicitamente:

```java
if (grant.isSubjectEveryone()) {
    return true;
}
```

Prova direta — no tenant `55ea3e03` da primeira passagem, com `EVERYONE READ` **junto** do MANAGE
do admin, o membro que nunca teve grant nenhum recebeu acesso:

```
GET /internal/folders/{root}/children  (MEMBRO)
→ 200  [{"name":"Pasta Visivel", …, "effectivePermission":"READ"}]
```

Ou seja: a projeção de nível efetivo **honra** `EVERYONE`. A perda de acesso não vem de projeção
que descarta a linha — vem do **gate de prontidão da raiz** (Causa 2/3) que trata
`subject_everyone = TRUE` como "sem MANAGE válido" e transforma isso em `503` global. A hipótese
apontava a camada errada (`resolver`) quando o defeito está em `RootAccessStateReaderImpl` +
`PermissionApplicationServiceImpl.requireLastManage`.

### Causa 4 (segundo caminho, classe mais larga) — P3 não protege a raiz

`backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/service/NodeGrantServiceImpl.java:128-161`

`setInheritance` valida grant próprio e MANAGE no pai, e **não tem** nenhum caso para "este nó é a
raiz do tenant". `PUT .../inheritance {"inherit":true}` na raiz é aceito com **200** e grava
`folders.inherit_permissions = TRUE`, que é exatamente a condição que `requireReadableRoot`
rejeita em `FolderServiceImpl.java:584-586` (`"root inheritance must be closed"`).

Reproduzido no tenant `55ea3e03`:

```
PUT /internal/folders/{root}/permissions/inheritance {"inherit":true}   → 200
GET /internal/folders/{root}/children                                   → 503
     "ROOT_REPAIR_REQUIRED: root inheritance must be closed; …"
```

Sem `EVERYONE` envolvido. Mesmo sintoma, mesma classe, gate de escrita diferente.

---

## Mapa da classe (resposta à pergunta do usuário)

> *"essa classe de erro pode ocorrer em outro ponto do sistema?"* — **Sim, e há 4 vetores. Três são
> alcançáveis; um é estruturalmente inalcançável.**

### Vetor 1 — replace-all que remove o último grant efetivo de um nó

**VEREDITO: PARCIALMENTE ALCANÇÁVEL — e é o vetor do relato, mas só com `MANAGE` no payload.**

O guarda existe (`requireLastManage`, `PermissionApplicationServiceImpl.java:357`) e **funciona**
para o caso óbvio:

```
PUT .../permissions {"grants":[{"subjectType":"EVERYONE","permissions":["READ"]}]}
→ 409 {"code":"LAST_MANAGE_REQUIRED"}
```

Fura **exatamente** quando o payload novo traz `MANAGE` de um sujeito que não sobrevive como
`MANAGE` válido para a raiz — isto é, `EVERYONE MANAGE` (Causa 1). O guarda verifica *"existe
MANAGE no payload?"*, e a pergunta que o sistema precisa fazer é *"sobra MANAGE **de um sujeito
identificável e ativo** na raiz?"*. Em nó **não-raiz** o buraco é benigno: `EVERYONE MANAGE`
ali é exposição pública (grave por si), não lockout.

`requireAnotherManageOnClosedNode` (linhas 370-383) cobre o endpoint P4 (`DELETE`) com a mesma
lacuna estrutural: ele só conta **outro** grant `MANAGE` na tabela, sem exigir sujeito
identificável — mas como é um grant já persistido e o `EVERYONE` é `subject_everyone = TRUE`, o
mesmo estado é aceito por P4. **Não reproduzido por P4 nesta batch** (o `EVERYONE` remanescente já
daria MANAGE, então o guarda passa por construção) — registrado como **risco a cobrir em teste**.

> **SUPERADO (loop 2, 2026-09-30)** — o "não reproduzido" e o "risco a cobrir" valiam para a
> `requireAnotherManageOnClosedNode`, que foi **removida do caminho da raiz**: a contagem de LINHAS
> deu lugar a `RootWriteGuard.requireRootKeepsIdentifiableManageAfterRemoval`, que conta PORTADORES
> (ver [Invariante reescrita — loop 2](#invariante-reescrita--loop-2-de-revisão-2026-09-30), linha
> 511). O vetor **foi reproduzido** e é coberto hoje por
> `RootEveryoneLockoutIT.whenRootDeleteLeavesEveryoneAsOnlyManage_then409AndTheSameStateStillReads`
> (o mesmo estado, metade writer em 409 e metade reader em 200 para admin e membro) e por
> `RootWriteGuardTest` no unitário. O texto acima é a análise original, preservada.

### Vetor 2 — `EVERYONE` como único sujeito sobrevivente em um nó

**VEREDITO: ALCANÇÁVEL, REPRODUZIDO, P0.** É a linha de causa-raiz do relato.
Evidência: bloco "Passos de reprodução" acima, caminho **A**; screenshot
`02-drive-503-root-repair-depois.png`; `GET /api/internal/folders/tree?depth=1 → 503`.

Complemento de isolamento (tenant limpo `e97cf444`, `G1`–`G6`):
- `MANAGE` só em `COMPANY_MEMBER` (sujeito `USER` ACTIVE) → **não trava** (o gate conta
  `company_user.status='ACTIVE'`);
- `MANAGE` do admin + `EVERYONE READ` → **não trava**;
- `EVERYONE MANAGE` sozinho → **trava**.

Ou seja, o gatilho não é "existir `EVERYONE`", é **`EVERYONE` ser o único portador de `MANAGE`**.

### Vetor 3 — herança quebrada (break-inheritance) combinada com remoção de grant

**VEREDITO: ALCANÇÁVEL, REPRODUZIDO, P0 — por um caminho que a hipótese não previu.**

Duas metades, ambas confirmadas:

1. **`inherit=true` na raiz via P3** (Causa 4) — reproduzido, `503` "root inheritance must be
   closed". Não envolve `EVERYONE` nem remoção de grant: só o P3.
2. **`inherit=true` na raiz combinado com replace-all** — `requireLastManage` tem
   `if (inherit) return;` (linhas 358-360). Se a raiz está com `inherit=true`, o guarda de
   last-MANAGE **não roda**. Combinado com um replace-all que esvazie a raiz, o estado
   `raiz sem MANAGE nenhum + herança aberta` é doubly inválido e nenhum dos dois guards cobre.

O break-inheritance **em nó não-raiz** está correto (`InheritanceRequiresOwnGrantException` = 422
sem grant próprio; `NodeAccessDeniedException` sem MANAGE no pai) — reproduzido, `V1b` retornou
`422 INHERITANCE_REQUIRES_OWN_GRANT`.

### Vetor 4 — snapshot/revision inconsistente (`acl_resolution_snapshot`, `acl_grant_revision`, `grantRevision`)

**VEREDITO: NÃO ALCANÇÁVEL como causa desta classe — por ausência de consumidor de produção.**

Evidência por `grep`, não por suposição:

```
$ grep -rn "AclSnapshotStore\|AclResolutionSnapshotService" backend --include=*.java \
    | grep -v "/test/" | grep -v "access-control/api" | grep -v "access-control/impl/src/main"
(sem resultados)
```

`AclResolutionSnapshotService` só é exercitado por `AclSnapshotConsistencyIT`. **Nenhum
`FolderServiceImpl`, `DocumentServiceImpl`, `DocumentVersionServiceImpl` ou controller o consome.**
As mensagens `"ACL … snapshot is unavailable"` que aparecem nesses serviços (ex.
`FolderServiceImpl.java:685, 815, 852, 870, 901, 905, 912`) são o **reader de herança** chamando
`inheritPermissions`/`resolvePage` em janela `REPEATABLE_READ` — não o store de snapshot.

O `acl_grant_revision` **é** corretamente advances em toda escrita
(`PermissionApplicationServiceImpl.java:168` no replace, `:224` no delete, dentro da mesma
transação da mutação — `PersistentGrantRevisionAdvancer.java:36-40`), e a auditoria confirmou
`revision` 0 → 5 no tenant de teste, sem drift. Mesmo que houvesse inconsistência, ela não poderia
produzir este `503`: o texto `ROOT_REPAIR_REQUIRED` **só** é emitido por
`FolderServiceImpl.rootRepairRequired` / `DocumentServiceImpl.rootRepairRequired`, e nenhum dos dois
lê snapshot ou revision.

Registrado como **débito de projeto** (P3): o mecanismo de snapshot está construído, testado por IT
e **não plugged em nenhum caminho de leitura** — infraestrutura ociosa, não fonte do defeito.

---

## Solução proposta (NÃO implementada — decisão volta ao usuário)

Quatro frentes, independentes. Recomendo tratar como **uma** mudança de posture de segurança
(invariante da raiz), não como quatro hotfixes.

### BE-01 — o guarda de escrita precisa da mesma pergunta que o reader de prontidão

`PermissionApplicationServiceImpl.requireLastManage` deve exigir, para o nó-raiz, que o payload
novo preserve `MANAGE` **de um sujeito identificável** (`subject_user_id` ou `subject_group_id`),
não apenas `MANAGE` de qualquer tipo. Ou, se a exposição pública de `MANAGE` for realmente
desejada, **`EVERYONE` nunca pode ser o único portador** — o `409 LAST_MANAGE_REQUIRED` é a
resposta coerente com o resto do sistema.

Isso fecha o vetor 1 e o vetor 2 na origem. Nota: `PermissionApplicationServiceImpl` hoje **não
tem conceito de raiz**; a informação vem de `NodeInheritanceReader` (o `code='ROOT'` é lido por
`RootAccessStateReaderImpl`, no módulo `document`, via `RootFolderWriter`). Precisa-se decidir
**onde** mora a noção de raiz para `access-control` não depender de `document` — ver ADR-022
("Ocultar a raiz física e introduzir Meus Documentos"), que já antecipa o tema.

### BE-02 — P3 precisa da mesma proteção de raiz

`NodeGrantServiceImpl.setInheritance` precisa rejeitar `inherit=true` em `code='ROOT'` com o mesmo
`409`/`422` que `requireLastRootImmutableException` já aplica a rename/move/delete
(`FolderServiceImpl:214, 439, 519`). **Não duplicar a regra em dois lugares**: extrair a condição
para o mesmo leitor que já sabe qual é a raiz.

### BE-03 — o gate de prontidão precisa ser coerente com o que o writer aceita (decisão de produto)

Hoje `RootAccessStateReaderImpl` diz `subject_everyone = FALSE` e `requireReadableRoot` transforma
em `503` **para o tenant inteiro**. Três saídas, e a escolha é do usuário:

- **(a) Manter o `503` e bloquear o write** (BE-01 + BE-02 fecham a porta de entrada). É a
  postura consistente com `RootClosedIT`: fail-closed, reparo humano. **Recomendada.**
- **(b) Tornar o `503` recuperável**: `requireReadableRoot` não pode ser a **primeira** checagem;
  um usuário com `MANAGE` efetivo (mesmo que via `EVERYONE`) tem de conseguir reescrever os
  próprios grants. Hoje ele consegue por acidente (`requireLastManage` roda antes), não por
  desenho — isso deve ser explícito ou removido.
- **(c) Aceitar `EVERYONE` como MANAGE válido na raiz.** Isso **não** é recomendado: transforma o
  `ROOT_REPAIR_REQUIRED` em decorativo e reabre a porta de auto-exposição total do tenant.

### FE-01 — a mensagem na tela está errada

`frontend/src/modules/drive/model/driveErrors.ts:48-60` mapeia **todo** `ROOT_REPAIR_REQUIRED`
para `browse.errors.rootRepair` ("A pasta raiz desta empresa não foi criada"). Isso é factualmente
falso neste bug: a raiz **existe**, tem `inherit=false`, e o que falta é um `MANAGE` de sujeito
identificável. O usuário é mandado a "verificar com o administrador da empresa" sem nenhuma pista
de que a causa foi **uma mudança de permissão que ele mesmo acabou de fazer**.

- Distinguir os três motivos já emitidos no backend (`root is missing` / `root inheritance must be
  closed` / `root has no valid MANAGE grant`) em chaves i18n distintas.
- O caso "root has no valid MANAGE grant" é **auto-causado e recuperável**: o painel de permissões
  deve conseguir reabrir a escrita justamente quando essa é a causa, ou ao menos instruir o caminho
  exato de recuperação.

### FE-02 — o painel deve avisar antes do replace

`useAclPanel.ts:252-266` (`toInputs`) monta o replace a partir do estado carregado; nada impede um
payload cujo único `MANAGE` é `EVERYONE`. A UI é a **única** superfície que o usuário tem para
operações de ACL hoje (a raiz física é ocultada por ADR-022), então o aviso pertence a ela.

---

## Arquivos afetados

**Produção — escrita (origem do estado inválido):**

| Arquivo | Linha | Papel |
|---|---|---|
| `backend/access-control/impl/.../service/PermissionApplicationServiceImpl.java` | 357-368 | `requireLastManage` não distingue sujeito nem raiz — **causa 1** |
| `backend/access-control/impl/.../service/NodeGrantServiceImpl.java` | 128-161 | `setInheritance` não protege a raiz — **causa 4** |

**Produção — leitura (transforma o estado em lockout global):**

| Arquivo | Linha | Papel |
|---|---|---|
| `backend/access-control/impl/.../service/RootAccessStateReaderImpl.java` | 28-58 (48) | `subject_everyone = FALSE` exclui `EVERYONE` do MANAGE válido — **causa 2** |
| `backend/document/impl/.../service/FolderServiceImpl.java` | 582-596; chamadores 244, 261, 285, 310, 312, 353, 387 | `requireReadableRoot` → `503` por tenant — **causa 3** |
| `backend/document/impl/.../service/DocumentServiceImpl.java` | 378-393; chamadores 213, 237 | idem — **causa 3** |

**Referência (verificado, NÃO é causa):**

| Arquivo | Linha | Por que não é a causa |
|---|---|---|
| `backend/access-control/impl/.../resolver/NodePermissionResolver.java` | 107-116 | `appliesTo` honra `EVERYONE` corretamente — **hipótese da sessão refutada** |
| `backend/access-control/impl/.../service/AclResolutionSnapshotService.java` | (todo) | sem consumidor de produção — vetor 4 inalcançável |

**Frontend:**

| Arquivo | Linha | Papel |
|---|---|---|
| `frontend/src/modules/drive/model/driveErrors.ts` | 26-60 | mapeia os 3 motivos para uma mensagem só, factualmente errada |
| `frontend/src/modules/acl/composables/useAclPanel.ts` | 252-266, 293-330 | monta/envia o replace sem trava sobre "MANAGE só do EVERYONE" |

**Testes que já existem e precisam continuar verdes:**
`LastManageGuardIT` (6 testes, `backend/bootstrap/src/test/.../accesscontrol/LastManageGuardIT.java`),
`RootClosedIT`, `EveryOneOptInIT`, `AclSnapshotConsistencyIT`,
`RootAccessStateReaderImplTest` (`backend/access-control/impl/src/test/...`).

---

## Testes necessários (nenhum escrito nesta batch)

- [ ] **IT `RootEveryoneLockoutIT` (novo, `bootstrap/src/test/.../accesscontrol/`)** — RED obrigatório:
      1. tenant com admin + membro ACTIVE, raiz saudável;
      2. `PUT .../permissions` com `EVERYONE MANAGE` como único sujeito;
      3. **esperado**: `409` (LAST_MANAGE_REQUIRED) — falha hoje com 200;
      4. negativo: admin + `EVERYONE READ` → 200 e membro ganha READ (preserva o que já funciona);
      5. `GET /children` do **membro** continua 200 em ambos os casos.
- [ ] **IT `RootInheritanceImmutabilityIT` (novo)** — RED:
      `PUT .../inheritance {"inherit":true}` na raiz → `409`/`422`; falha hoje com 200.
      Combinado: `inherit=true` + replace-all esvaziando a raiz → também rejeitado
      (cobre a segunda metade do vetor 3, o `if (inherit) return;` de `requireLastManage`).
- [ ] **Unit `PermissionApplicationServiceImplTest`** — `whenReplaceRootWithOnlyEveryoneManage_then409`:
      com a árvore de herança já varrida (`PermissionApplicationServiceImpl` **não** estende
      classe abstrata — collaborator final, injeção por construtor; `NodeGrantRepository` **estende**
      `AbstractRepository<T,J> implements CrudRepository` de `commons/impl`, o que exige `@Mock` +
      `ReflectionTestUtils`/`Mockito.mock` para os métodos de `CrudRepository` em vez de `@InjectMocks`
      direto; `NodeGrantEntity` **estende** `BaseEntity` `@MappedSuperclass`, com `id`/`createdAt`/
      `updatedAt` protegidos — usar setters públicos do domínio, não reflexão).
- [ ] **Unit `RootAccessStateReaderImplTest`** — cobrir a decisão "EVERYONE conta ou não como MANAGE
      válido na raiz" explicitamente, para que a resposta fique **coerente com o writer**:
      hoje o teste só afirma que o SQL **contém** `subject_everyone = FALSE`, o que fossiliza o bug.
- [ ] **IT de recuperação** — o caminho de reparo documentado (P2 com MANAGE de sujeito
      identificável) precisa ser coberto por teste, para que a mudança de BE-03(b) não o quebre.
- [ ] **IT de blast radius** — `GET /folders/{id}` por id direto, `filter`, `children`, `tree`,
      `/documents/filter`, `/folders/{id}/documents`, `DocumentVersionServiceImpl`: nenhum pode
      devolver `503` por motivo de raiz **sem** que o painel de permissões esteja acessível.
- [ ] **Regressão** — `LastManageGuardIT`, `RootClosedIT`, `EveryOneOptInIT`, `RootClosedIT`
      continuam verdes: a raiz continua imutável e `EVERYONE` continua exigindo confirmação.
- [ ] **Frontend (Vitest)** — `driveErrors` distingue os três motivos; `useAclPanel` recusa
      localmente o payload cujo único `MANAGE` é `EVERYONE` (cobertura ≥70% no novo).
- [ ] **H3** — repetir o fluxo no browser real com o backend corrigido: os 12 passos, zero
      `4xx/5xx`, zero `[ERROR]`/`[WARN]` no console.

---

## Riscos

- **BE-01 é mudança de contrato, não bugfix.** Fechar `EVERYONE MANAGE` na raiz é uma decisão de
  produto: alguém pode depender de "expor a raiz a todos com MANAGE" como fluxo legítimo. Se for
  caso de uso, precisa de ADR, não de hotfix — e aí o `RootAccessStateReaderImpl` tem de mudar
  junto (hoje a **duas** perguntas diferentes: writer aceita, reader recusa).
- **Onde mora a noção de raiz.** `access-control` hoje **não** sabe qual pasta é a raiz; quem sabe
  é `document` (`RootFolderWriter`/`RootAccessStateReaderImpl` cruza `folders.code='ROOT'`).
  Implementar BE-01 sem resolver essa fronteira cria dependência `access-control → document`
  (ciclo proibido pelas regras do projeto) ou duplica a regra em dois bounded contexts.
- **Cuidado com BE-03(b).** Tornar o `503` "recuperável" e mover `requireReadableRoot` para depois
  da decisão de ACL **reabre superfície de oracle**: um usuário sem acesso passa a distinguir
  "recurso existe" de "recurso não existe" pelo caminho da raiz. Se for por esse caminho, tem de
  ser com o mesmo `404` genérico.
- **ADR-022 caminha na mesma direção** (ocultar a raiz física, introduzir "Meus Documentos"). Se
  aquele ADR for implementado, parte de BE-01/BE-02 pode ser absorvida por ele. Ler antes de
  decidir.
- **Não regarar com `@Disabled`/`@Ignore`/`assumeTrue`.** A suíte está verde com 907 unit + 633 IT
  (ver H1 no relatório); os testes acima são **RED** legítimos e só fecham com a correção real.
- **Vetor 1 via P4** (`requireAnotherManageOnClosedNode`) não foi reproduzido nesta batch — está
  mapeado por leitura de código com o mesmo defeito estrutural. Não tratar como "não existe";
  incluir no `RootEveryoneLockoutIT`.

> **SUPERADO (loop 2, 2026-09-30)** — o pedido de "incluir no `RootEveryoneLockoutIT`" foi cumprido:
> o vetor **é** reproduzido hoje por `RootEveryoneLockoutIT.whenRootDeleteLeavesEveryoneAsOnlyManage_then409AndTheSameStateStillReads`
> (EVERYONE MANAGE + admin MANAGE, `DELETE` do grant identificável → **409**, e o MESMO estado ainda
> responde 200 nos 4 endpoints para admin e membro). O `requireAnotherManageOnClosedNode` original foi
> substituído por `RootWriteGuard.requireRootKeepsIdentifiableManageAfterRemoval`. Ver
> [Invariante reescrita — loop 2](#invariante-reescrita--loop-2-de-revisão-2026-09-30), linha 520. O
> texto acima é a análise original, preservada.

---

## Blast radius

| Dimensão | Alcance |
|---|---|
| **Escopo do dado** | Nenhum dado perdido. Pastas, documentos, versões e `node_grant` intactos; só a **leitura** do tenant é bloqueada. |
| **Escopo do tenant** | **Todo** o tenant, **todos** os papéis, **incluindo quem executou** (503 para o `COMPANY_ADMIN`). Não é cross-tenant: `company_id` continua escopado corretamente. |
| **Endpoints afetados** | `GET /internal/folders` (filter), `/tree`, `/{id}`, `/{id}/children`, `/{id}/breadcrumb`, `/{id}/documents`, `POST /internal/folders`, `/internal/documents/filter` e versões. Fora do Drive: `GET /internal/users/me`, `/internal/types/filter` continuam **200** (verificado na evidência de rede). |
| **Superfície de escrita** | `PUT /internal/folders/{id}/permissions` (P2) e `PUT /internal/folders/{id}/permissions/inheritance` (P3). P4 (`DELETE`) mapeado por leitura, não reproduzido. |

> **SUPERADO (loop 2, 2026-09-30)** — a linha acima superestimava a superfície em um item e
> subestimava em outro. **P4 (`DELETE`) está coberto** — é o segundo writer de `node_grant`, não uma
> hipótese: `RootEveryoneLockoutIT.whenRootDeleteLeavesEveryoneAsOnlyManage_then409AndTheSameStateStillReads`
> e `…whenRootDeleteKeepsAnActiveIdentifiableManage_then204` (o caminho de recuperação, 204). A
> superfície **real** é maior que a tabela: existem **dois** writers de `node_grant` com política
> (`replaceAll` e `deleteGrant`, ambos via `RootWriteGuard`) e mais **quatro** escritas de
> `node_grant` que o guard não consulta (`ensureCreatorManage`, `deleteAllForResources`,
> `revokeCapturedLegacySeeds` e os dois `INSERT` de `RootGrantSeederImpl`) — inventário e
> justificativa por escrito em `NodeGrantWriteGuardArchitectureTest` (check estático **G-06**, que roda
> no `mvn test` e falha a build para qualquer writer novo sem o guard). Ver
> [Invariante reescrita — loop 2](#invariante-reescrita--loop-2-de-revisão-2026-09-30), linha 528. O
> texto acima é a análise original, preservada.
| **Recuperação** | Existe, mas **por acidente** (o `MANAGE` residual do `EVERYONE` quebrado). Documentada acima. Se BE-03(b) for implementado errado, essa saída fecha. |
| **Detecção** | O tenant **nasce quebrado para o cliente real**, sem sinal no console do operador além do `EVERYONE_EXPOSE` no audit. O `acl_audit_event` registra `EVERYONE_EXPOSE outcome=SUCCESS previous_level=1 new_level=4` — a linha está lá, ninguém a lê. |
| **Portas tocadas** | Backend `:8081`, Postgres `:5434` (container `atlas-ecm-postgres-uxb`), frontend `:5176`. `:8080`/`:5173`/`:5432`/`:5433` **não tocados** (outros projetos). |

---

## Registro no Brain

- `regras/projetos/atlas-ecm/acl/root-everyone-lockout` — a lição (escrita e leitor discordam
  sobre o que é MANAGE válido na raiz) + por que a hipótese "projeção descarta EVERYONE" está errada.
- `sessoes/projetos/atlas-ecm/2026-09-29-acl-root-everyone-analise` — a sessão de análise, com
  tenant de repro, screenshots e a nota de que `acl_resolution_snapshot` não tem consumidor.

---

## Portão B1→B2

**Nada foi corrigido.** As soluções acima são propostas. A decisão de aprovar/rejeitar cada uma
(BE-01 a BE-03, FE-01, FE-02) volta ao usuário neste portão.

---

## Invariante reescrita — loop 2 de revisão (2026-09-30)

> Seção **nova**. As seções acima são a análise e as decisões do usuário como estavam; nenhuma foi
> reescrita. O que muda aqui é a **forma** da invariante, e ela só pôde mudar porque a revisão
> provou que a primeira escrita estava incompleta — não "por precaução".

### O que a primeira escrita afirmava (e o que a revisão provou)

A invariante foi registrada como *"o writer nunca produz o estado que o reader rejeita"*, com **um**
writer. Essa frase é verdadeira e **insuficiente**: `node_grant` tem **dois** escritores, e cada um
tinha a sua própria resposta para a pergunta. Um invariante que cita um caminho só descreve metade
do agregado — e a metade omitida era o caminho que o 🔴 do P4 ocupa.

| | `replaceAll` (BE-01) | `deleteGrant` (P4) |
|---|---|---|
| Pergunta anterior | "o payload novo traz `MANAGE`?" | "existe **outra linha** `MANAGE` além desta?" |
| `EVERYONE MANAGE` ao lado | contado → aceito | contado → aceito |
| Resultado | `EVERYONE` como único portador era gravado | `EVERYONE` como único portador era gravado |
| Defeito | coberto por BE-01 | **aberto** (🔴 do P4) |

A segunda pergunta é a que produzia o estado morto: `EVERYONE MANAGE` **é** uma linha, então
`requireAnotherManageOnClosedNode` dava o resultado "ainda existe um MANAGE" para a remoção do
`MANAGE` do admin — e `204` é uma resposta verdadeira para uma escrita que tranca o tenant, incluindo
quem a fez.

### A invariante, na forma que os DOIS escritores têm de satisfazer

> **Para os DOIS escritores do agregado `node_grant` — e para qualquer terceiro que aparecer —:**
> depois de qualquer escrita, a raiz do tenant carrega `MANAGE` de **pelo menos um sujeito
> identificável E ativo** (membership `ACTIVE` + usuário global `ACTIVE`, ou grupo `ACTIVE`).
> `EVERYONE` pode portar `MANAGE` na raiz; **nunca como único portador**.

Três clauses, e cada uma existe porque removê-la reabre um vetor já observado:

1. **identificável** — sem ela, `EVERYONE` volta a ser aceito como único portador (o defeito P0).
2. **ativo, dos dois lados** — sem ela, um `MANAGE` cujo único portador é uma membership `BLOCKED`
   (ou um `app_user` `BLOCKED_GLOBAL`) passa, e para o reader é indistinguível de nenhum `MANAGE`.
   Foi o `409` do `whenRootReplaceKeepsOnlyBlockedMembershipManageAndNoEveryone_then409` — que antes
   desta batch era **200**.
3. **nos DOIS escritores** — sem o item 3, o invariante continua verdadeiro na replace e falso na
   remoção. Um invariante que só um caminho satisfaz não é invariante; é uma anotação.

O predicado mora em **um** lugar (`RootWriteGuard`, `access-control/impl`), é o mesmo nos dois
writers, e é o espelho literal do predicado de prontidão do reader (`subject_everyone = FALSE` +
as duas cláusulas `= 'ACTIVE'`). `RootAccessStateReaderImpl` continua **intocado**: quem responde é
o writer, sobre o mesmo estado que o reader leria.

### O par é exercitado, não afirmado

`node_grant` é escrito por `replaceAll` e por `deleteGrant`; lido por
`RootAccessStateReaderImpl`. Os pinos agora cobrem os três lados, e o **par** é explícito:

| Pino | O que morre se o outro lado ceder |
|---|---|
| `RootEveryoneLockoutIT.whenWriterAndReaderAreBothExercisedOnTheSameState_thenWriterRedAndReaderRed` | abrir o reader, fechar o writer |
| `RootEveryoneLockoutIT.whenRootDeleteLeavesEveryoneAsOnlyManage_then409AndTheSameStateStillReads` | **o par no caminho DELETE**: o writer recusa no estado S, e o reader confirma que S lê — admin e membro, sem reconstruir fixture entre as metades |
| `RootEveryoneLockoutIT.whenRootOnlyEveryoneManagePersisted_thenEveryContentEndpoint503` | afrouxar `subject_everyone = FALSE` no reader |
| `RootWriteGuardTest` (BE-01 + P4) | duplicar o predicado em vez de reusá-lo |

### Dívida nomeada nesta rodada (fora do escopo do loop)

- **G-06 — check estático que obrigue qualquer escrita em `node_grant` a passar pelo
  `RootWriteGuard`.** A porta `RootNodeAwareness` sozinha **não** impede alguém de escrever
  `node_grant` sem consultar o guard; o que impede é o check, que ainda não existe. Registrado como
  dívida: sem ele, um terceiro escritor nasce livre.
- **P1-09 — violado por desenho.** Enquanto o gate do `EVERYONE` único estiver aberto, o DOM tem
  **dois** `aria-modal="true"` (o gate e o formulário de permissão, que fica aberto de propósito:
  o rascunho é do usuário e é o que levou ao gate). Fechar o formulário perderia a edição; escondê-lo
  da árvore de acessibilidade faria o leitor de tela descrever um diálogo que não está lá. O
  `hasOpenOverlay` garante o que ele sempre quiz dizer — **o painel sai de cena** (`acl-body`
  responde `aria-modal="false"`) — e não o número de `aria-modal` no DOM. Uma versão anterior deste
  código afirmava o segundo; a afirmação era falsa e está corrigida no próprio comentário, com o
  teste que a contradizia (`AclPanelLayering.spec.ts:398-400`) como evidência.
