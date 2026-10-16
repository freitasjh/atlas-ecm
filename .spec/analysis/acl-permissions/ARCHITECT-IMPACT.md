# ARCHITECT-IMPACT — feature `acl-member-root-personal` (A1 + B1) — Fase 0 (Discovery)

**Data:** 2026-10-14 · **Papel:** architect · **Natureza:** read-only de código/migration/config (nenhum artefato de produção editado; único arquivo criado é este).
**Escopo confirmado pelo usuário:** A1 (raiz legível por todos, MANAGE só admin) + B1 ("Meus Documentos" materializado, provisão na tx do onboarding, veto `shareable=false`).
**Base:** `.spec/analysis/acl-permissions/REPORT.md` (mapa e causa-raiz com file:line), `workflow-state.json`, SPECs/ADRs citados. Toda afirmação com `arquivo:linha`; itens sem evidência marcados **[hipótese]**.

> **Entrega:** mapa de impacto + desenho de A1 e B1 + ADRs/SPECs a criar/alterar + riscos/sequência + perguntas ao PO. **Sem implementar.**

---

## 0. O conflito a reconciliar (obrigatório antes de qualquer código)

Duas fontes **ativas** dizem o contrário sobre o mesmo grant:

| Fonte | Afirmação | Efeito no código |
|---|---|---|
| `.spec/backend/access-control/SPEC.md:232,663,720,794` | `RootGrantSeederImpl` semeia **`EVERYONE→READ` + `COMPANY_ADMIN→MANAGE` + fallback criador**; "bloco 1: EVERYONE → READ na root (acesso básico de membro)"; "nenhum tenant fica sem EVERYONE→READ" | é o **requisito** que o código abandonou |
| `.spec/archive/20261014-acl-secure-by-default/SPEC.md:325-326` | **"Nunca `EVERYONE` automático"**; EVERYONE só via `PUT permissions` explícito com `confirmPublicExposure=true` | é o **comportamento** que o código segue |
| `EveryOneOptInIT.java:138-149` | `whenNoSeederNorMigrationCreatedEveryoneGrant_thenNoEveryoneRowExists` — assere **zero** linha `subject_everyone=TRUE` em toda a tabela e zero `grant_origin IN ('ROOT_SEEDER','LEGACY_SEED')` | **fossiliza** o segundo lado |

**Decisão de reconciliação (arquitetural, não de produto):** A1 é uma **exceção nominal e escopada** ao "EVERYONE opt-in", não uma reversão. O correto não é apagar o segundo requisito, e sim **estreitá-lo**:

- A exceção vale **apenas** para o nó **raiz** (`folders.code='ROOT'`), **apenas** nível **`READ`**, e **apenas** com proveniência **de sistema** (nova origem, §3.4).
- `MANAGE` nunca é `EVERYONE`; `EVERYONE` nunca em nó não-raiz via seeder/migration.
- Todo `EVERYONE` **manual** (em qualquer nó) continua opt-in com `confirmPublicExposure` (`PermissionApplicationServiceImpl.java:335-338`).

**Como a asserção deve mudar sem fossilizar** (o ponto central da constraint 3):

`EveryOneOptInIT.java:138-149` deve parar de assertar o **snapshot** ("contagem global zero") e passar a assertar a **propriedade por classe de nó**. A forma recomendada:

```sql
-- zero linhas EVERYONE que NÃO sejam baseline de raiz (root + nível READ + origem de sistema)
SELECT COUNT(*) FROM node_grant g
JOIN folders f ON f.id = g.resource_id AND f.company_id = g.company_id
WHERE g.subject_everyone = TRUE
  AND NOT (f.code = 'ROOT' AND g.level = 1);
```

e, no fixture tenant, `COUNT(*) = 1` com `f.code='ROOT'`. A asserção mantém `:161-167` (`everyoneRows()` escopada em `FIXTURE_FOLDER`, nó **não-raiz**) intacta — ela já expressa a propriedade certa ("sem EVERYONE em nó comum"). A global `:142-143` é a que fossiliza e deve ser substituída. O `:146-148` (`grant_origin IN ('ROOT_SEEDER','LEGACY_SEED')`) só quebra se A1 **reusar** `ROOT_SEEDER`; se usar origem nova (§3.4), permanece verdadeiro e útil — e passa a significar "a exceção não é o seeder legado".

**Regra anti-fossilização (a registrar no ADR):** testes de ACL afirmam **propriedades sobre classe de nó + nível + origem**, nunca contagens globais de uma tabela. Foi o padrão de `RootAccessStateReaderImplTest` (afirmava que o SQL *contém* `subject_everyone = FALSE`, REPORT §5.6) e do `EveryOneOptInIT` que transformou cada decisão em muro.

---

## 1. Mapa de impacto

### 1.1 A1 — `EVERYONE→READ` na raiz

| Camada | Arquivo | Impacto |
|---|---|---|
| Seeder (grant) | `access-control/impl/.../seed/RootGrantSeederImpl.java:44-68` | novo passo `grantEveryoneRead(companyId, rootId)` em `seedRootInternal`; **não** depende de `activeAdminCount` (`:48-51` mantém-se para o MANAGE) |
| Seeder (api) | `access-control/api/.../service/RootGrantSeeder.java:7-12` | nova operação `seedRootBaseline(companyId, rootId)` (baseline sem pré-requisito de admin) |
| Provisionamento de raiz | `access-control/impl/.../seed/TenantRootProvisionerImpl.java` (`provisionRoot`) | chama `seedRootBaseline` após `closeRoot` — garante baseline no **caminho de criação do tenant** (hoje não escreve grant) |
| Caminho de registro | `registration/impl/.../RegistrationServiceImpl.java:106` | já chama `seedRoot`; herda o baseline |
| Listener de admin | `access-control/impl/.../listener/TenantAdminRootGrantListener.java:68` | idem (chama `seedRoot`) |
| Caminho de fallback | `document/impl/.../service/FolderServiceImpl.java:149` | `seedRoot` no fallback de `ensureRoot`; herda baseline |
| Convergência | `document/dbupdate/.../V20260927001__converge_tenant_roots.sql:54-65` + nova migration | bloco 3 hoje só MANAGE; nova migration replica o INSERT `EVERYONE` (idempotente) |
| Reversal | `access-control/dbupdate/.../V20260924004__acl_seed_reversal.sql:58-80` | apaga só `LEGACY_SEED`; a baseline nova **não** é atingida (origem nova) |
| Proveniência | `access-control/dbupdate/.../V20260924001__acl_provenance_manifest.sql:16-18` | `CHECK ... IN ('MANUAL','ROOT_SEEDER','LEGACY_SEED')` — origem nova exige **migration** de CHECK (ou reuso de `ROOT_SEEDER`, §3.4) |
| Readiness | `access-control/impl/.../service/RootAccessStateReaderImpl.java:28-58` (`:48 subject_everyone=FALSE`) | **inalterado** por construção — A1 não afeta `admin ativo ⇒ raiz utilizável` |
| Gate de escrita da raiz | `access-control/impl/.../service/RootWriteGuard.java:93-192` | **não** precisa mudar para "MANAGE só admin" (já vale). Ver §5 risco "replaceAll apaga o baseline" |
| Projeção | `document/impl/.../service/FolderServiceImpl.java:588-595,708-712`; `HiddenStructuralRow.java:40-42` | **inalterado** — raiz continua oculta; o membro passa a ver os **filhos** da raiz |
| Resolução | `AclChainBuilder.java:100-119` + `NodePermissionResolver.java:107-116` | `EVERYONE` já é tratado (`appliesTo` retorna `true`); nenhum código novo de resolução |
| IT fossilizado | `bootstrap/src/test/.../it/accesscontrol/EveryOneOptInIT.java:138-149` | reescrita (§0) |
| SPEC divergente | `.spec/backend/access-control/SPEC.md:232,663,720,794` | atualizar para apontar ao ADR novo (não deletar o requisito) |

### 1.2 B1 — "Meus Documentos"

| Camada | Arquivo | Impacto |
|---|---|---|
| Schema (coluna) | `document/dbupdate/.../V20260928001__folder_personal_owner.sql:96-128` | **já aplicada** (coluna + FK composta + `uq_folders_personal_owner`) — nada a mudar |
| Modelo | `document/api/.../domain/Folder.java:36-45` (`isPersonalFolder`), `FolderEntity.java:48-49` | já existe; base do predicado `shareable=false` (sem coluna) |
| Porta de provisão | **nova** `document/api/.../service/PersonalFolderProvisioner` | espelha `TenantRootProvisioner` (`company/api/.../service/TenantRootProvisioner.java`) |
| Impl da porta | **novo** `document/impl/.../service/PersonalFolderProvisionerImpl` | cria linha `folders` (dono, `inherit=false`, `parent_id`=raiz, `depth=1`, `path`); **não** cria raiz (INV-15) |
| Evento (identity) | `identity/api/.../events/TenantAdminAssigned.java` (modelo) | **novo** `TenantMembershipActivated` — dispara para **qualquer** `ACTIVE`, não só admin |
| Helper único (identity) | `identity/impl/.../service/CompanyUserServiceImpl.java:718-733` (`publishTenantAdminAssignedIfNeeded`) | **generalizar** para emitir os **dois** eventos (SPEC-022 M-15); 4 produtores: `createDirect`, `createDirectMember:283-353`, `accept:166`, `update` |
| Listener (document) | **novo** `document/impl/.../listener/PersonalFolderMembershipListener` | consome o evento, `Propagation.MANDATORY`, `processOnce` (chave por membership, `ProcessedEventStore.java:46-54`) |
| Grant do dono | `access-control/api/.../service/NodeGrantService.java:33` (`ensureCreatorManage`) | já existe e é o caminho correto (grant aditivo no nó recém-criado, allowlist `NodeGrantWriteGuardArchitectureTest:205-206`) — reusar, **zero SQL de ACL novo** (SPEC-022 M-11) |
| Porta de dono (access-control↔document) | **nova** `access-control/api/.../service/PersonalNodeAwareness` | espelha `RootNodeAwareness.java` / `DocumentRootNodeAwareness.java` (fronteira invertida) |
| Impl da porta | **novo** `document/impl/.../acl/DocumentPersonalNodeAwareness` | lê `folders.owner_company_user_id` tenant-scoped; devolve o **dono** (não booleano puro, §4.3) |
| Veto RF-07/INV-04 | `access-control/impl/.../service/PermissionApplicationServiceImpl.java:136-187` (`replaceAll`) | **novo guard** `PersonalNodeWriteGuard` chamado antes de `requireLastManage`; recusa "sujeito ≠ dono" **por tipo de sujeito** |
| Veto VETO-1 | `access-control/impl/.../service/NodeGrantServiceImpl.java:132-170` (`setInheritance`) | recusa `inherit=true` sobre área pessoal, após `requireManage`, antes da escrita |
| Veto VETO-2 | `document/impl/.../service/FolderServiceImpl.java` (`move`, antes de `resetSubtreeGrants:867-873`) | recusa reparent de área pessoal — `document` lê `Folder.isPersonalFolder()` direto (mesmo módulo) |
| Bypass a fechar | `NodeGrantServiceImpl.java:174-190` (`deleteAllForResources`) | chamado pelo `move`; VETO-2 precisa cobrir o par |
| Backfill (dado) | **nova** `document/dbupdate/.../V{...}__personal_folders_backfill.sql` | cria pastas dos `ACTIVE` + escreve grant do dono (precedente: `V20260927001` já escreve `node_grant`) |
| Convergência (dado) | **nova** `document/dbupdate/.../V{...}` | invariante "ACTIVE ⇒ pasta pessoal" + falha nomeando tenant (espelha `V20260927001:75+`) |
| Endurecimento estrutural | **nova** `document/dbupdate/.../V{...}` | RF-13/M-31: `chk_root_parent` endurecido (`V20260910005:23`) para `parent_id IS NULL ⇔ code='ROOT'` |
| Gate de CI | `bootstrap/src/test/.../it/document/PersonalFolderGateIT.java` (IT-53 só) | ampliar IT-42/49/50 + `PersonalFolderConvergenceMigrationIT` |

### 1.3 Grafo de dependências do desenho (fronteiras respeitadas)

```
tenant create ──TenantRootProvisioner──▶ RootFolderWriter ──▶ folders(ROOT)  [access-control/impl.seed]
                                          └─▶ RootGrantSeeder.seedRootBaseline ──▶ node_grant(EVERYONE,READ)   [A1]

onboarding (identity) ──event──▶ CompanyUserServiceImpl helper ──▶ TenantAdminAssigned    [identity]
                                        │                          └─▶ TenantMembershipActivated [NOVO]
                                        ▼
                     document/impl PersonalFolderMembershipListener ──▶ PersonalFolderProvisionerImpl
                                        │                                   └─▶ folders(personal, inherit=false)
                                        └─▶ NodeGrantService.ensureCreatorManage ──▶ node_grant(owner,MANAGE)  [access-control/api]

grant write (access-control/impl) ──▶ PersonalNodeWriteGuard ──▶ PersonalNodeAwareness  ◀── DocumentPersonalNodeAwareness (document/impl)
                                              (access-control/api)                            lê folders.owner_company_user_id
```

- `access-control/impl` **não** importa `document/impl` — só a porta declarada em `access-control/api` (precedente `RootNodeAwareness`/`DocumentRootNodeAwareness`).
- `document/impl` depende de `access-control/api` (já depende: `FolderServiceImpl:872` usa `NodeGrantService`) e de `identity/api` (eventos).
- `identity` **não** depende de `document` nem de `access-control` — só publica evento (mesma disciplina de `TenantAdminAssigned`).

---

## 2. Invariantes preservadas (constraint 4)

| Invariante | Como A1/B1 a preservam |
|---|---|
| raiz imutável | `RootWriteGuard.requireRootInheritanceClosed:127-137` inalterado; A1 não escreve em `folders` |
| convergência é dado, nunca self-heal em runtime | baseline de A1 entra em seeder + **migration de convergência** + `TenantRootProvisionerImpl`; pasta pessoal entra em provisioner + backfill; **nenhum** `ensureRoot` em GET (`SPEC §6.1` proíbe `loadOrCreateRootRead`) |
| admin ativo ⇒ raiz utilizável | `RootAccessStateReaderImpl:48` continua exigindo MANAGE identificável ACTIVE; `EVERYONE` não conta (por design) |
| anti-oracle 404 | `AclGateImpl.java:87-90` inalterado; a área pessoal alheia continua 404 (cadeia fecha em `inherit=false`, ADR-022 §5.3) |
| `DOCUMENT ≠ VERSION ≠ CONTENT` | nenhum impacto (não se toca conteúdo/versão) |
| `EVERYONE` não-manual não é MANAGE | `RootGrantSeederImpl` concede nível 1 (`READ`) ao `EVERYONE`; `RootWriteGuard:201-207` já trata `EVERYONE` como não-carrier |

---

## 3. Desenho de A1

### 3.1 Onde semear

Três pontos, uma única instrução SQL (o padrão que o P0 `acl-seed-tenant-no-root` ensinou):

1. **Seeder (grant):** novo `grantEveryoneRead(companyId, rootId)` em `RootGrantSeederImpl.seedRootInternal:44-68`, executado **antes** de `grantActiveAdmins` (independente de `activeAdminCount`). SQL:
   ```sql
   INSERT INTO node_grant (company_id, resource_type, resource_id, subject_everyone, level, granted_by, grant_origin)
   SELECT f.company_id, 'FOLDER', f.id, TRUE, 1, NULL, :origin
   FROM folders f
   WHERE f.company_id = :companyId AND f.id = :rootId AND f.code = 'ROOT'
   ON CONFLICT DO NOTHING;
   ```
   (`ON CONFLICT DO NOTHING` sem target — `uq_node_grant_everyone` é `(resource_type, resource_id) WHERE subject_everyone`, `V20260912001:33-34`; reusa o padrão do bloco 1 de `V20260912006:8-12`.)
2. **Provisionamento de raiz:** `TenantRootProvisionerImpl.provisionRoot` chama `seedRootBaseline` após `closeRoot` — cobre o tenant que nasce **sem membership** (hoje nenhum grant é escrito, `TenantRootProvisionerImpl` doc).
3. **Convergência (dado):** nova migration em `access-control/dbupdate` (dono de `node_grant`) com o mesmo INSERT para todos os tenants (idempotente), espelhando `V20260927001:54-65`.

> Por que nos três: um caminho só cobre um subconjunto. Criação de tenant → provisioner; onboarding de admin → seeder; registro → seeder; tenants pré-existentes → migration. A lição do P0 é “backfill **e** convergência **e** runtime”.

### 3.2 Assinatura do grant

| Campo | Valor | Fonte |
|---|---|---|
| `subject_everyone` | `TRUE` | `V20260912006:9` |
| `subject_user_id` / `subject_group_id` | `NULL` / `NULL` | `chk_node_grant_subject_type` (`V20260912001:23-26`) |
| `level` | `1` (`READ`) | `PermissionLevel.READ` |
| `granted_by` | `NULL` (sistema) | `V20260912006:9` |
| `grant_origin` | **`ROOT_BASELINE`** (ver §3.4) | — |
| `resource_type`/`resource_id` | `'FOLDER'` / id da raiz | — |

**MANAGE só admin:** inalterado — `grantActiveAdmins:125-145` (nível 4, `subject_everyone=FALSE`) + `RootAccessStateReaderImpl:48` (readiness ignora `EVERYONE`). A1 **não** toca `grantActiveAdmins` nem `grantCreator`.

### 3.3 Efeito em readiness e projeção

- `RootAccessStateReaderImpl.read` (`:28-58`): query filtra `g.subject_everyone = FALSE` (`:48`) → baseline **não** conta como MANAGE válido. `admin ativo ⇒ raiz utilizável` **preservado**.
- `FolderServiceImpl.requireReadableRoot:588-595` e `DocumentServiceImpl.requireReadableRootEntity:384-392`: inalterados. Continuam exigindo `inherit_permissions=FALSE` na raiz (`RootFolderWriter.CLOSE_ROOT:58-62`) e readiness.
- **Sobe a leitura da raiz:** `AclGateImpl.require(root, READ)` (`:77-94`) passa a encontrar `EVERYONE READ` em `NodePermissionResolver.appliesTo:107-116` → membro comum **lê a raiz** e, por consequência, `children(rootId)`/`filter`/`tree` deixam de devolver 404/vazio (REPORT §2.3).
- **Raiz continua oculta:** `HiddenStructuralRow.isHiddenStructuralRow(folder) → code==ROOT` (`:40-42`) inalterado; o membro vê os **filhos**, não a raiz (ADR-022 §3.1).

### 3.4 Risco de exposição — declarado (não é bug, é a decisão)

`folders.inherit_permissions` nasce **`DEFAULT TRUE`** (`V20260912002:5`). A cadeia é inclusiva e para no primeiro `inherit=false` **participando dele** (`AclChainBuilder.assemble:100-119`); a raiz é `inherit=false` e **participa** (`RootFolderWriter:34-40,58-62`). Logo o `EVERYONE→READ` da raiz é **herdado por toda pasta corporativa com `inherit=true`** (e pelos documentos que chegam à raiz por pastas abertas) via `NodePermissionResolver.resolve:48-59`.

**Consequência:** A1 não é "todo mundo lê a raiz"; é "**todo `ACTIVE` do tenant lê o conteúdo corporativo que herda da raiz**". É exatamente o "acesso básico de membro" da SPEC E1 (`access-control/SPEC.md:663`), mas precisa ser afirmado como decisão de produto. **Pergunta ao PO — §7 Q2.** A área pessoal **não** é afetada (`inherit=false`, ADR-022 D6 — "herança de cima NÃO entra").

**Escolha da origem `grant_origin`:**
- **Opção recomendada — `ROOT_BASELINE`:** auditável e distinguível de `LEGACY_SEED`/`MANUAL`. Custo: migration de CHECK em `V20260924001:16-18` (`IN ('MANUAL','ROOT_SEEDER','LEGACY_SEED')`) para incluir `'ROOT_BASELINE'`. Mantém `EveryOneOptInIT:146-148` verdadeiro e significativo.
- Alternativa — reusar `ROOT_SEEDER`: zero schema, mas (i) colide com a asserção `:146-148` e (ii) mistura "baseline estrutural" com "seed do MANAGE de admin", dificultando auditoria. **Não recomendada.**

### 3.5 Risco novo: `replaceAll` na raiz pode apagar o baseline

`replaceAll` faz `deleteByResource` + reinserção (`PermissionApplicationServiceImpl.java:166-175`). Um `PUT permissions` na raiz que **omita** o `EVERYONE READ` **apaga o baseline** e reintroduz o 404 silenciosamente (nenhum guard exige que ele persista: `RootWriteGuard.requireRootKeepsIdentifiableManage:93-115` só exige MANAGE identificável). **Decisão de produto necessária** (§7 Q3):
- (a) baseline **imutável**: `RootWriteGuard` ganha regra "a raiz mantém `EVERYONE READ`" (recusa replace que o remova); ou
- (b) baseline **removível por ação explícita** do admin (é um default, não garantia) — e o ADR deve dizê-lo.

---

## 4. Desenho de B1

### 4.1 Provisão na MESMA transação do onboarding

**Reuso da malha existente, não criação de caminho paralelo.** Generalizar o helper único de `identity`:

- `CompanyUserServiceImpl.java:718-733` (`publishTenantAdminAssignedIfNeeded`) passa a **emitir dois eventos** (SPEC-022 M-15): o existente `TenantAdminAssigned` (só admin) e o **novo `TenantMembershipActivated`** (qualquer `ACTIVE`, sem exigir admin). Os **4** produtores (`createDirect`, `createDirectMember:283-353`, `accept:166`, `update`) já passam por esse helper — nenhum produtor novo.
- `TenantMembershipActivated` segue o contrato de `TenantAdminAssigned.java`: ids only (PII-free), `idempotencyKey = {companyUserId}:membership:v1`, `version=1`.
- Listener em `document/impl`: `PersonalFolderMembershipListener`, `@EventListener` + `@Transactional(Propagation.MANDATORY)`, `ProcessedEventStore.processOnce(consumer, key, eventId, action)` (`ProcessedEventStore.java:46-54`) — transação, fail-closed e idempotência **de graça**, idêntico a `TenantAdminRootGrantListener.java`.
- `action`: `PersonalFolderProvisionerImpl.provision(companyId, companyUserId, by)`.

**Pré-condição (INV-15):** a raiz **tem de existir**; a porta **não** cria raiz — falha fechado (espelha `TenantRootProvisioner` doc e IT-25). Quem garante a raiz é `TenantRootProvisioner` (tenant create) / `ensureRoot` fallback.

**Ordem intra-tx:** para um admin, ambos os listeners rodam na mesma tx; como a raiz é provisionada no create do tenant, não há dependência de ordem pessoal↔raiz. **[hipótese]** a ordem `TenantAdminAssigned` vs `TenantMembershipActivated` é irrelevante (nenhum depende do grant do outro).

### 4.2 Onde mora a noção de dono (fronteira)

- **Dado:** `folders.owner_company_user_id` (`V20260928001:96-128`) — propriedade de **`document`** (`Folder.java:36-45`, `FolderEntity.java:48-49`). `shareable=false` é o **predicado derivado** `owner_company_user_id IS NOT NULL`, **sem coluna** (`SchemaAlignmentTest` proíbe coluna `shareable`, REPORT §3.1).
- **Consumo por `access-control`:** **porta invertida**, mesmo padrão de `RootNodeAwareness` (doc: "deliberately narrow... does NOT answer the personal area of ADR-022" → logo **porta separada**):
  - Declarada em `access-control/api/.../service/PersonalNodeAwareness`.
  - Implementada em `document/impl/.../acl/DocumentPersonalNodeAwareness` (sibling de `DocumentRootNodeAwareness`), tenant-scoped por `findByIdAndCompany`.
  - **Contrato:** `Optional<UUID> ownerOf(UUID companyId, ResourceType type, UUID resourceId)` — devolve o `companyUserId` do dono, ou vazio se não é área pessoal; **fail-closed** (503) quando a coordenada não puder ser lida, nunca "vazio" por falha. Devolve o dono (não booleano puro) porque o veto de RF-07 precisa **comparar sujeito ≠ dono**; um booleano obrigaria `access-control` a descobrir o dono por outra via (segunda fonte de verdade).
  - `access-control/impl` **não** importa `document`; `document/impl` implementa a interface do `access-control/api` (mesma direção de `DocumentRootNodeAwareness`).

### 4.3 Onde o veto "sujeito ≠ dono" é imposto

**Guard único, dois pontos de invocação** (mesma razão de `RootWriteGuard`: uma regra, dois agregados; evita drift):

| Ponto | Classe/linha | Veto |
|---|---|---|
| **(a) replace de grants** | `PermissionApplicationServiceImpl.replaceAll:136-187` — guard chamado **antes** de `requireLastManage` (`:159`) e antes de qualquer decisão semântica | se `PersonalNodeAwareness.ownerOf(...)` presente, **todo** `GrantCommand.subject()` tem de ser `USER` com `companyUserId == dono`; senão `403` (SPEC-022 §, linha 487). Escrito **por tipo de sujeito** (cobre `EVERYONE`, `GROUP` e `USER` externo por construção — ADR-022 §5.3) |
| **(b) `DELETE` de grant** | `PermissionApplicationServiceImpl.deleteGrant:191-239` → `requireAnotherManageOnClosedNode:391-414` | remover o `MANAGE` do dono em nó pessoal ⇒ recusa (`403`), INV-04 |
| **(c) `setInheritance` (VETO-1)** | `NodeGrantServiceImpl.setInheritance:132-170` — após `requireManage` (`:136`), antes de `inheritanceReader.setInheritPermissions` (`:162`) | `inherit=true` sobre área pessoal ⇒ recusa; `inherit=false` no-op (não é veto). **Não** em `FolderServiceImpl` (não está nesse caminho — SPEC-022 M-27 §) |
| **(d) `move` (VETO-2)** | `document/impl FolderServiceImpl.move` — antes de `resetSubtreeGrants:867-873` | reparent de área pessoal ⇒ recusa; `document` lê `Folder.isPersonalFolder()` direto |

**Guard proposto:** `access-control/impl/.../service/PersonalNodeWriteGuard` (novo), injetado em `PermissionApplicationServiceImpl` e `NodeGrantServiceImpl`, resolvendo o dono via `PersonalNodeAwareness`. Métodos: `requireShareableTarget(command, requested)` e `requireInheritanceAllowed(companyId, type, resourceId, inherit)`. Documentado com a mesma disciplina de `RootWriteGuard` (o static check G-06/`NodeGrantWriteGuardArchitectureTest` deve reconhecer o novo ponto).

> **Nota:** o veto de RF-07 **precisa** da porta (é em `access-control/impl`), independentemente da escolha M-26/M-32 para VETO-1. Como a porta já existe para RF-07, usar a mesma porta para VETO-1 (forma 2) é a coerência natural; a "forma 1" (guard no reader) também é válida para VETO-1 e reduz superfície, mas duplicaria a decisão em dois donos. **Recomendação:** forma 2 com `PersonalNodeAwareness` compartilhada — uma porta, uma regra, dois pontos de escrita.

### 4.4 Backfill/convergência e nome físico (C-2)

- Nova migration em `document/dbupdate` cria a pasta para cada `company_user ACTIVE` (precedente `V20260927001:37` cria `folders` e bloco 3 escreve `node_grant`):
  `code='CUSTOM'`, `parent_id`=raiz, `depth=1`, `path`=`rootPath||id||'/'`, `inherit_permissions=FALSE`, `owner_company_user_id=cu.id`; + `INSERT node_grant(... level=4, subject_user_id=cu.id, granted_by=<app_user do dono>, grant_origin='ROOT_SEEDER' ou 'PERSONAL_FOLDER_SEEDER')`.
- **`uq_folders_company_parent_name` (`V20260910005:22`)** obriga `name` físico **único** por `(company, parent=raiz)` (C-2): o nome **não** pode ser "Meus Documentos" fixo. Derivar do dono de forma **única** (ex.: email/`app_user.name` + `companyUserId`); o rótulo "Meus Documentos" é **`displayName`** resolvido na API/UI (SPEC-022 §, `displayName`).
- Convergence: invariante "`ACTIVE` ⇒ exatamente uma pasta pessoal" verificada no fim do script, falhando nomeando tenant (espelha `V20260927001:75+`).
- **Gate:** `PersonalFolderGateIT` ampliado (IT-42/49/50) + `PersonalFolderConvergenceMigrationIT` (sem `@BeforeEach` troncante, script real).

---

## 5. Riscos e sequência

### 5.1 Sequência obrigatória (o que vem antes do quê)

```
0. ADR-024 (A1) + revisão do ADR-022 (B1) + atualização de access-control/SPEC.md   ← documental, destrava o resto
1. A1-a: RootGrantSeeder.seedRootBaseline + TenantRootProvisionerImpl
2. A1-b: migration de convergência (EVERYONE READ) + migration do CHECK grant_origin (se ROOT_BASELINE)
3. A1-c: reescrever EveryOneOptInIT:138-149 (mesmo batch de A1 — sem isto o CI fica vermelho)
4. A1-d: SPEC access-control:232,663,720,794 alinhada ao ADR
   ─────────── A1 entregue, independente de B1 ───────────
5. B1-a: identity — evento TenantMembershipActivated + helper generalizado (M-15)
6. B1-b: access-control/api — PersonalNodeAwareness (porta) ; document/impl — DocumentPersonalNodeAwareness
7. B1-c: document/api — PersonalFolderProvisioner ; document/impl — impl + listener
8. B1-d: access-control/impl — PersonalNodeWriteGuard + invocação em replaceAll/deleteGrant/setInheritance
9. B1-e: FolderServiceImpl.move — VETO-2
10. B1-f: migrations document — backfill pastas + grant do dono + convergência ; chk_root_parent (RF-13/M-31)
11. B1-g: ITs (IT-13/14/15/25/26/27/28/33/34/35/42/45/46/47/48/49/50) + gate
12. review (code-reviewer) + harness (H3) + brain
```

**Ordem de migration×código:** o backfill de A1 (passo 2) deve entrar **com** o `seedRootBaseline` (passo 1) no mesmo deploy, ou tenants existentes ficam sem baseline até a migration. O backfill de pastas pessoais (passo 10) deve entrar **com** o listener (passo 7), ou membros novos nascem sem pasta. Nunca migration antes do código que mantém a invariante.

### 5.2 Riscos

| # | Risco | Sev | Mitigação |
|---|---|---|---|
| R1 | A1 expõe **todo o conteúdo corporativo herdado** (não só a raiz) por `inherit=true DEFAULT` | 🔴 produto | declarar no ADR; **Q2 ao PO** |
| R2 | `replaceAll` na raiz apaga o baseline silenciosamente | 🔴 | guard "raiz mantém EVERYONE READ" (Q3) ou semântica de default documentada |
| R3 | A1 não resolve tenant **sem admin ativo** (503 de readiness para todos) | 🟠 | decisão Q1 (não criar exceção — recomendação do ADR-022 C-1) |
| R4 | Origem nova `ROOT_BASELINE` exige migration de CHECK | 🟡 | migration explícita ou reuso de `ROOT_SEEDER` (§3.4) |
| R5 | Evento de membership +2 e helper generalizado mexem no caminho crítico do onboarding | 🟠 | `MANDATORY` + `processOnce`; IT-27/28; mesmo padrão do listener de admin já provado |
| R6 | Veto posto na camada errada (advice/controller/FolderService para VETO-1) | 🔴 | IT-48 (bloqueante, sem MockMvc) + G-06 + guard único |
| R7 | Colisão de nome físico das pastas pessoais (C-2) | 🟠 | nome derivado único + `uq_folders_company_parent_name` já barra; IT |
| R8 | VETO excessivo bloqueia o próprio onboarding (R-14 da SPEC-022) | 🟠 | exclusão explícita do caminho de provisionamento no guard |
| R9 | Detecção de dono via porta a cada `replaceAll` = query extra | 🟡 | leitura tenant-scoped por id, 1 query; cache não necessário (caminho de escrita é raro) |
| R10 | Backfill em base grande (1 pasta/usuário) | 🟡 | idempotente, `ON CONFLICT DO NOTHING`, convergência posterior |

---

## 6. ADRs e SPECs

### 6.1 ADRs a criar/alterar

- **ADR-024 (NOVO, obrigatório) — "`EVERYONE→READ` na raiz como baseline estrutural do tenant (exceção ao EVERYONE opt-in)."**
  - Declara a **exceção** ao `acl-secure-by-default` (§6.1/§6.2 do arquivado): escopo = **raiz**, nível = **READ**, proveniência = sistema, `grant_origin` = `ROOT_BASELINE`.
  - Fixa que `MANAGE` continua só para admin e que `RootAccessStateReaderImpl` **não** muda.
  - Fixa a **regra anti-fossilização** (§0) e a nova asserção de `EveryOneOptInIT`.
  - Resolve R1/R2 (exposição herdada; mutabilidade do baseline) conforme decisões do PO.
- **ADR-022 (ALTERAR, rev. 3)** — é o ADR dono de D1/D3/D6 e já tem histórico de revisões. Incorporar as decisões que ele **delegou ao PLAN** e que são arquiteturalmente vinculantes: (i) generalização do helper/evento (M-15); (ii) contrato da porta `PersonalNodeAwareness` (lado `access-control`); (iii) local dos vetos (guard único, dois pontos de escrita) — fecha M-26/M-27/M-32; (iv) split de migrations (backfill em `document`, grant no mesmo script por precedente `V20260927001`).
- **Alternativa considerada:** um **ADR-025** separado só para as decisões de fronteira de `access-control` (porta + guard). **Rejeitada por ora** — evita *ADR sprawl*; o dono do desenho de "Meus Documentos" é o ADR-022. Reavaliar se o time preferir separar por bounded context.

### 6.2 SPECs a alterar/criar

- `.spec/backend/access-control/SPEC.md:232,663,720,794` — **não deletar** o requisito `EVERYONE→READ`; **anotá-lo** como "satisfeito por A1 conforme ADR-024" e remover a descrição de um `RootGrantSeederImpl` que também semeia MANAGE do criador sem a ressalva de proveniência. Corrigir a divergência documental (REPORT §5.7).
- **Nova SPEC** `acl-member-root-personal` em `.spec/backend/access-control/` **ou** `.spec/backend/document/`, conforme o dono primário (o desenho toca os dois; **sugiro `document`**, que é o dono de `folders`/`Meus Documentos`, com delta para access-control). Deve consolidar A1 + B1 com RF/INV/M/IT rastreáveis (o REPORT já tem 20+ gaps como base) e as referências a ADR-024/ADR-022-rev3.
- **SPEC-022**: promover/absorver em `DELTA-SPEC-022` os M-11/M-14/M-15/M-17/M-18/M-26/M-27/M-31/M-32 que ficaram `[A CONFIRMAR]`, agora decididos.
- **`.spec/archive/20261014-acl-secure-by-default/SPEC.md:325-326`** — arquivado; **não** editar migration/spec arquivada. Registrar no ADR-024 que a frase "Nunca EVERYONE automático" passa a ter **uma exceção nominal**.

---

## 7. Perguntas abertas ao PO (não escolho por conta própria)

- **Q1 — Readiness vs. membro sem admin.** A1 resolve o **404** de um membro em tenant **com** admin ativo. Em tenant **sem** admin ativo, `requireReadableRoot` (`FolderServiceImpl:618-629`, `DocumentServiceImpl:404-415`) responde **503** para **todos** — inclusive para o dono acessando a própria "Meus Documentos" (ADR-022 C-1). Mantemos o invariante (recomendação do ADR-022: **não** criar exceção) ou abrimos exceção para a área pessoal? **Impacto:** sem exceção, "Meus Documentos" fica inalcançável em tenant sem admin.
- **Q2 — Escopo de exposição do `EVERYONE READ`.** Por `inherit_permissions DEFAULT TRUE` (`V20260912002:5`), o READ da raiz é **herdado por todo o conteúdo corporativo** que herda (não só a raiz). É esse o intento ("acesso básico de membro") ou o intento é **só** permitir **navegar** a raiz sem expor o conteúdo dos filhos? (Se for só navegar, exige desenho diferente — o `EVERYONE` não pode herdar.)
- **Q3 — Baseline removível?** Um `PUT permissions` na raiz pode remover o `EVERYONE READ` (hoje sim, sem guard — §3.5)? Se o requisito é "raiz **sempre** legível por todos", o `RootWriteGuard` precisa de nova regra.
- **Q4 — Raiz implícita vs linha oculta.** Decisão pendente em `workflow-state.json` (`open_items_2026_09_27.decisoes_pendentes`). A1 **pressupõe a linha física**. Hoje a projeção já oculta a linha (`HiddenStructuralRow`), isto é, o comportamento é "linha oculta"; confirmar que a linha **permanece** (a alternativa "implícita sem linha" inviabiliza A1 e o `RootAccessStateReader`).
- **Q5 — Escopo do backfill de B1.** Só `company_user ACTIVE` de tenants existentes? `PENDING_INVITE`/`BLOCKED` são criados on-demand na ativação (correto). Confirmar volume/ordem e que tenants já em produção entram.
- **Q6 — Nome físico da pasta pessoal (C-2).** O `name` físico precisa ser único por `(company, parent=raiz)`; derivar de email? de `app_user.name`? do `companyUserId`? O rótulo "Meus Documentos" é `displayName` na API/UI.
- **Q7 — Origem de proveniência** (`ROOT_BASELINE` vs reuso de `ROOT_SEEDER`) — §3.4.
- **Q8 — `root_everyone` / `root_everyone=0`.** Identificador citado no contexto da tarefa mas **não localizado** no código/SPECs (REPORT §7.2). É flag de config, coluna ou rótulo informal do "grant EVERYONE na raiz"? Se for flag, muda o desenho de A1.

---

## 8. Divergências/inconsistências observadas (para não propagar)

1. `.spec/backend/access-control/SPEC.md:232` descreve `RootGrantSeederImpl` como "EVERYONE→READ + COMPANY_ADMIN→MANAGE + fallback criador", **fato que não corresponde ao código** (`RootGrantSeederImpl:125-166` só grava MANAGE; nenhum `EVERYONE`). Documento divergente = próximo agente implementa sobre premissa falsa (REPORT §5.7).
2. `EveryOneOptInIT.java:138-149` mistura asserção **escopada** (correta) e **global** (fossilizante) no mesmo teste.
3. O README do módulo `document` (`ADR-022`) declara D3 (provisão transacional) como decisão **tomada**, mas `V20260928001:90-93` registra explicitamente que L2/L3 **não foram entregues** — a feature existe só no papel.
4. `NodeGrantWriteGuardArchitectureTest:205-206` mantém `ensureCreatorManage` em allowlist (não passa pelo `RootWriteGuard`) — é o caminho que B1 reusará; registrar que o **novo** `PersonalNodeWriteGuard` também precisa cobrir esse ponto se o guard exigir.

> **Nota de integridade:** análise read-only; nenhum código, migration, config ou frontend alterado. Único arquivo criado: este.
