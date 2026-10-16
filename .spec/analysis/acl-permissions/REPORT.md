# RELATÓRIO — Subsistema de permissão de pastas e documentos (Atlas ECM)

**Data:** 2026-10-14 · **Natureza:** análise read-only (nenhum código/migration/config/frontend alterado).
**Escopo:** bounded contexts `access-control`, `document`, `identity`, `company`, `commons` — ACL de nó (pasta/documento) com herança e break-inheritance.
**Método:** leitura de código + migrations + SPECs/ADRs/bugs/tech-debts + `workflow-state.json`. Toda causa-raiz tem `arquivo:linha`. Itens sem `file:line` estão rotulados **[hipótese]**.

> **Convenção de tipo:** (a) **defeito** = bug observável; (b) **gap de design** = requisito que não existe no código; (c) **dívida** = item já registrado em `.spec/tech-debts` ou bug doc.

---

## 1. Mapa do subsistema

### 1.1 Grafo de componentes (permissão de nó)

```
HTTP @HasPermission (L1 — capability de papel)
  security/impl/.../permission/PermissionCatalog.java:87,117   FOLDER_READ = {PLATFORM_ADMIN, PLATFORM_SUPPORT, COMPANY_ADMIN, COMPANY_MEMBER}
  security/impl/.../permission/PermissionInterceptor.java       (interceptor L1)
  FolderControllerV1.java:79,96,112,177                         @HasPermission("FOLDER_READ")
  NodePermissionController.java:52,66,84,100                    P1..P4 (FOLDER_READ/FOLDER_WRITE)

  document/impl
  FolderServiceImpl.filter/children/tree/documentsInFolder      (projeção multi-window, REPEATABLE_READ)
  DocumentServiceImpl.filter/findById
    └─ requireReadableRoot / requireReadableRootEntity  →  RootAccessStateReader (readiness do tenant)
    └─ requireFolder / requireDocument  →  AclGate.require
    └─ AclContextAssembler.currentSubject / folderChain / documentChain   (path → ancestrais)
  DocumentNodeInheritanceReader   implementa NodeInheritanceReader (access-control/api)
  DocumentRootNodeAwareness       implementa RootNodeAwareness (access-control/api)

  access-control/impl
  AclGateImpl (AclGate)  ── load/require/resolvePage/filter
    ├─ AclChainBuilder.of(repository)   cadeia inclusiva nearest-first + orçamento
    ├─ NodePermissionResolver.resolve   fold max() + appliesTo(EVERYONE|user|grupo)
    ├─ AclMembershipStatusProvider.isActive   (cu ACTIVE + app_user ACTIVE)
    └─ NodeInheritanceReader            (implementado por document/impl)
  AclManageGuard.requireManage  (404 anti-oracle / 403)
  RootWriteGuard  (política da raiz: replace/delete + inheritance)
  PermissionApplicationServiceImpl  (pipeline único de escrita P2/P4)
  RootGrantSeederImpl → RootFolderWriter  (único caminho de escrita da raiz)
  TenantAdminRootGrantListener   (@EventListener MANDATORY do evento TenantAdminAssigned)
  RootAccessStateReaderImpl      (readiness: existe MANAGE de sujeito identificável ACTIVE?)
  MembershipGrantRevocationListener  (GroupDeleted → revoga grants de grupo)
```

### 1.2 Fluxo de decisão (L1 → L2 → membership → herança → projeção)

1. **L1 — capability de papel** (`PermissionCatalog.java:87,117`): `FOLDER_READ`/`FOLDER_WRITE` são concedidos a `COMPANY_MEMBER` também. **L1 nunca é o que barra um membro comum** — ele barra apenas papéis fora do conjunto (ex.: `PLATFORM_*` sem membership).
2. **Prontidão da raiz (por TENANT, não por usuário)** — `FolderServiceImpl.requireReadableRoot` (`FolderServiceImpl.java:588-595`) e `DocumentServiceImpl.requireReadableRootEntity` (`DocumentServiceImpl.java:384-392`): carrega a raiz (`code='ROOT'`), exige `inherit_permissions=FALSE` e chama `RootAccessStateReader.read`. Se `noValidManage()` ⇒ `RootRepairRequiredException` **503 para todo o tenant** (`FolderServiceImpl.java:627-629`, `DocumentServiceImpl.java:413-415`).
3. **L2 — ACL de nó** — `AclGateImpl.require` (`AclGateImpl.java:77-94`): exige membership **ACTIVE** (`:85`), resolve o nível efetivo e distingue:
   - nível ausente/null/< READ ⇒ `notFound()` = `TenantResourceNotFoundException` **404** (`AclGateImpl.java:87-90`, `commons/impl/.../TenantResourceNotFoundException.java:17-23`);
   - READ confirmado mas < mínimo ⇒ `NodeAccessDeniedException` **403** (`AclGateImpl.java:91-93`).
4. **Cadeia + herança** — `AclChainBuilder.assemble` (`AclChainBuilder.java:100-119`): alvo + ancestrais nearest-first; **a caminhada para no primeiro nó com `inherit=false`** e os avós além do corte são excluídos. `NodePermissionResolver.resolve` (`NodePermissionResolver.java:36-60`) faz `max()` sobre os nós da cadeia; `appliesTo` (`:107-116`) honra `EVERYONE`, `subject_user_id == companyUserId` e grupos ativos.
5. **Projeção** — `FolderServiceImpl.scanProjected` (`:758-812`) varre candidatos em janelas de 100 (budget 10 janelas/1.000 candidatos), resolve READ por batch (`resolveInChunks :934-960`) e remove a raiz física da listagem (`HiddenStructuralRow.java:40-42`, aplicado em `projectFolderWindow :708-712`).

### 1.3 Modelo de dados relevante
- `node_grant`: sujeito único (`company_user` | `organization_group` | `EVERYONE`), `level 1..4` cumulativo (`V20260912001__create_access_control.sql:5-27`). FKs de sujeito com `ON DELETE CASCADE` (`:10-11`) e `company_id` cascade (`:7`).
- `folders`: raiz por tenant `code='ROOT'`, `parent_id NULL`, `inherit_permissions` (`V20260910005__create_folders.sql:11-28`); raiz única por tenant (`uq_folders_root :28`).
- `folders.owner_company_user_id` + FK composta de mesmo tenant + índice único parcial por dono (`V20260928001__folder_personal_owner.sql:96-128`).
- `RootAccessStateReaderImpl` considera MANAGE "válido" na raiz apenas se `subject_everyone = FALSE` **e** sujeito identificável ACTIVE (`RootAccessStateReaderImpl.java:28-58`, linha 48).

---

## 2. DEFEITO 1 — raiz sem acesso para usuário novo

### 2.1 Resposta objetiva: quem recebe grant na raiz quando um usuário comum é criado?

**Ninguém.** O grant da raiz é escrito por exatamente dois caminhos, e ambos concedem apenas a **administradores**:

- `RootGrantSeederImpl.grantActiveAdmins` (`RootGrantSeederImpl.java:125-145`): `INSERT … SELECT … JOIN company_user_role … JOIN role r ON r.code = :adminRole` com `ADMIN_ROLE="COMPANY_ADMIN"` (`:22`) — só admin.
- `RootGrantSeederImpl.grantCreator` (`RootGrantSeederImpl.java:147-166`): concede ao `creatorCompanyUserId` (o criador/onboarding) — nunca a membership comum.
- A convergência de migrations replica o mesmo (`V20260927001__converge_tenant_roots.sql:54-65`): só `COMPANY_ADMIN` ativo.

O gatilho do seeder é o evento `TenantAdminAssigned`, publicado **somente** quando a membership é `ACTIVE` **e** detém `COMPANY_ADMIN` (`CompanyUserServiceImpl.publishTenantAdminAssignedIfNeeded` `:718-733`). Criar um `COMPANY_MEMBER` (`CompanyUserServiceImpl.createDirectMember` `:283-353`) **não publica** o evento e **não escreve grant algum**.

Além disso, a raiz é **fechada**: `RootFolderWriter.CLOSE_ROOT` grava `inherit_permissions=FALSE` e `path='/<rootId>/'` (`RootFolderWriter.java:58-62`), e `RootFolderWriter.INSERT_ROOT` já nasce com `inherit_permissions=FALSE` (`:34-40`).

### 2.2 Onde a decisão falha (causa-raiz)

**A raiz do tenant não tem grant `EVERYONE`; seus únicos grants são `COMPANY_ADMIN`+criador. Um usuário comum não é portador de nenhum grant na raiz, e a raiz é `inherit=false`, então não há de onde herdar.** Resultado: `AclGateImpl.require(root, READ)` devolve `EffectivePermission(null)` → `notFound()`.

Evidência direta:
- `NodePermissionResolver.resolve` retorna `new EffectivePermission(null, false, null)` quando nenhum nó da cadeia tem grant aplicável (`:55-57`); `maxFor` filtra por `appliesTo` (`:82-105`).
- `AclGateImpl.require` transforma nível ausente/< READ em **404** anti-oracle (`:87-90`).

**Os três suspeitos foram descartados:**
- **membership ACTIVE?** Não é a falha — a membership criada por `createDirectMember` nasce `ACTIVE` (`CompanyUserServiceImpl.java:323`) e `AclMembershipStatusProvider.isActive` exige `cu.status='ACTIVE' AND u.status='ACTIVE'` (`AclMembershipStatusProvider.java:19-27`), que é satisfeito.
- **filtro de query por `company_id`?** Não — o escopo é correto: `AclChainBuilder.loadGrants` sempre filtra por `companyId` (`AclChainBuilder.java:166-192`) e `maxFor` recheca `grant.getCompanyId()` (`NodePermissionResolver.java:91-93`).
- **herança root→filho?** Esta é justamente a lacuna: a raiz fecha a herança (`inherit=false`), mas **quem não tem grant próprio na raiz não pode nem ler a raiz** para navegar até um filho.

**Como o `EVERYONE` foi perdido (histórico verificável):**
- `V20260912006__backfill_root_grants.sql:8-12` semeou **`EVERYONE → READ` na raiz de todo tenant** como "acesso básico de membro" (bloco 1).
- A SPEC E1 ativa ainda declara esse requisito: `.spec/backend/access-control/SPEC.md:232` ("`RootGrantSeederImpl` — EVERYONE→READ + COMPANY_ADMIN→MANAGE + fallback criador"), `:663` ("bloco 1: EVERYONE → READ na root (acesso básico de membro)"), `:720` ("nenhum tenant fica sem EVERYONE→READ"), `:794` ("Grant EVERYONE=READ na root").
- O refactor de endurecimento **inverteu** esse requisito: `.spec/archive/20261014-acl-secure-by-default/SPEC.md:325-326` ("Nunca `EVERYONE` automático") e `EveryOneOptInIT.whenNoSeederNorMigrationCreatedEveryoneGrant_thenNoEveryoneRowExists` (`EveryOneOptInIT.java:138-149`) agora **afirmam que nenhum seeder/migration cria `EVERYONE`**.
- `V20260924004__acl_seed_reversal.sql:58-80` apaga os grants `EVERYONE` de origem legada (`grant_origin='LEGACY_SEED'`). O caminho de reversão está implementado (`NodeGrantSeedLifecycleService.revokeCapturedLegacySeeds :68-108`).
- **Nenhum caminho atual re-semeia `EVERYONE` na raiz**: nem `RootGrantSeederImpl`, nem `RootFolderWriter`, nem `V20260927001__converge_tenant_roots.sql`. Logo a raiz de um tenant criado depois da virada nasce **só com MANAGE de admin**.

### 2.3 Status HTTP observado e classe produtora

| Requisição (usuário comum, admin ativo existe) | Resultado | Classe / linha |
|---|---|---|
| `GET /internal/folders/{rootId}` ou `/children(rootId)` ou `/tree` | **404** | `AclGateImpl.require` → `notFound()` = `TenantResourceNotFoundException` (`AclGateImpl.java:87-90`; `TenantResourceNotFoundException.java:17-23`) |
| `GET /internal/folders` (filter) | **200 com lista vazia** | `filter` passa em `requireReadableRoot` (prontidão é por tenant) e a projeção filtra por READ (`FolderServiceImpl.java:264-283, 918-932`) |
| `GET /internal/documents/filter` | **200 vazio** | idem (`DocumentServiceImpl.java:238-265`) |
| L1 (`@HasPermission("FOLDER_READ")`) | **passa** para `COMPANY_MEMBER` | `PermissionCatalog.java:87,117` |
| Tenant **sem** MANAGE válido na raiz | **503** `ROOT_REPAIR_REQUIRED` | `RootRepairRequiredException.java:28,55-71`; emitido em `FolderServiceImpl.java:627-629` e `DocumentServiceImpl.java:413-415` |

> O 503 **não** é o sintoma deste defeito quando existe um admin ativo — é o sintoma do bug irmão (`acl-root-everyone-permissao-perdida`, ver §4). O sintoma do "usuário novo sem acesso" é **404 no nó raiz** / lista vazia.

---

## 3. DEFEITO 2 — "Meus Documentos" pessoal por usuário

### 3.1 Existe a pasta? É provisionada no create de usuário? O `shareable=false` está imposto no servidor?

| Pergunta | Resposta | Evidência |
|---|---|---|
| Existe estrutura de dados para a área pessoal? | **Sim (parcial)** | coluna `folders.owner_company_user_id` + FK composta de mesmo tenant + `uq_folders_personal_owner` (`V20260928001__folder_personal_owner.sql:96-128`); mapeamento `FolderEntity.ownerCompanyUserId` (`FolderEntity.java:48-49`), `Folder.isPersonalFolder()` (`Folder.java:43-45`), `FolderDomainMapper` (`:28,42`) |
| É provisionada no create de usuário? | **NÃO** | nenhum produtor chama `setOwnerCompanyUserId`; `grep` retorna apenas mapper/converter e testes. Não existe porta `PersonalFolder`/`PersonalArea` nem método em `FolderService` (`FolderService.java:14-37`). Os 4 caminhos de criação (`createDirect :218`, `createDirectMember :283`, `accept :166`, `update :357`) só publicam `TenantAdminAssigned` quando admin — nenhuma provisão de pasta pessoal |
| `shareable=false` imposto no servidor? | **NÃO** (o atributo nem existe como coluna) | decisão D-B: o "não-compartilhável" é o **predicado derivado** `owner_company_user_id IS NOT NULL` (`Folder.java:36-45`, `FolderEntity.java:43-49`); `SchemaAlignmentTest` proíbe uma coluna `shareable` (`SchemaAlignmentTest.java:239-241`) |
| Existe veto "sujeito ≠ dono" na escrita de grant? | **NÃO** | `PermissionApplicationServiceImpl.replaceAll` (`:136-187`) não tem noção de dono/owner; `AclManageGuard.requireManage` (`:63-75`) só decide MANAGE. Nenhuma recusa por tipo de sujeito/owner existe |

### 3.2 Estado de implementação da feature ADR-022/SPEC-022

- **ADR-022** (`ADR-022-ocultar-raiz-e-meus-documentos.md:3`): "aceito (papel apenas — nenhum código, migration ou teste muda neste batch)".
- **SPEC-022** (`SPEC-022-ocultar-raiz-e-meus-documentos.md:1-3`): "pronta para PLAN/TASKS (revisão 4) · Batch: implementação (SPEC apenas, nenhum código)".
- O que **existe**: a mitigação de banco (L0) + o gate de dono cross-tenant `PersonalFolderGateIT` (`:45-289`) + a ocultação da raiz na projeção (`HiddenStructuralRow.java:29-78`) + a porta invertida `RootNodeAwareness` via `DocumentRootNodeAwareness` (`:30-61`).
- O que **não existe**: a provisão transacional (D3 do ADR `:93`, M-11 da SPEC `:521`), o veto de escrita (RF-07/INV-04, M-17/M-18/M-26/M-27 da SPEC `:527-537`), o evento de onboarding de membro e o `displayName`/`parentVisible` no DTO (RF-06/Q-3).
- **Declaração explícita:** "Meus Documentos" **não existe em runtime**. A coluna nasce vazia e o comentário da própria migration confirma: "Nenhum backfill aqui — o backfill dos membros ACTIVE é V{B} (M-14, lote L2), e a criação em runtime é o caminho de escrita da pasta pessoal (L3)" (`V20260928001__folder_personal_owner.sql:90-93`). L2/L3 **não foram entregues**.

### 3.3 Caminho que permitiria dar permissão a terceiros hoje (se a pasta existisse)

Como a feature não existe, não há explorável "em produção" hoje — mas o desenho planejado **não tem enforcement**, e o caminho que o permitiria é:

```
PUT /internal/folders/{id}/permissions
  → NodePermissionController.replace            (NodePermissionController.java:78)
  → PermissionEndpointSupport.replace           (access-control/web/internal)
  → NodeGrantServiceImpl.replace                (NodeGrantServiceImpl.java:102-116)
  → PermissionApplicationServiceImpl.replaceAll (PermissionApplicationServiceImpl.java:136-187)
      · requireManage(...)  — só exige MANAGE no nó        (:149)
      · NENHUMA recusa "sujeito ≠ dono"                     (ausente)
```

Com a pasta pessoal `inherit=false` e o dono sendo o único com MANAGE, o dono (e somente ele) conseguiria escrever; mas **ele poderia adicionar um colega/`EVERYONE` READ**, violando "só ele terá acesso". O admin **não** conseguiria (não tem MANAGE no nó fechado) — o furo é o **próprio dono compartilhar**, exatamente o que RF-07/M-17 deveriam bloquear e não bloqueiam porque não foram implementados.

---

## 4. Inventário de gaps de permissionamento

| ID | Sev | arquivo:linha | Mecanismo | Tipo |
|---|---|---|---|---|
| **GAP-RAIZ-EVERYONE** (Defeito 1) | 🔴 P0 produto | `RootGrantSeederImpl.java:125-166`; `V20260927001__converge_tenant_roots.sql:54-65`; `RootAccessStateReaderImpl.java:48`; `FolderServiceImpl.java:588-595` | raiz nasce só com MANAGE de admin; sem `EVERYONE`; usuario comum → 404 no nó raiz | **defeito + conflito de requisito** |
| **GAP-MEUS-DOCS** (Defeito 2) | 🔴 P0 feature | `V20260928001__folder_personal_owner.sql:90-93`; `FolderService.java:14-37`; `CompanyUserServiceImpl.java:283-353` | área pessoal não é provisionada; nenhum código seta owner | **gap de design** |
| **GAP-SHAREABLE-VETO** | 🔴 segurança (quando GAP-MEUS-DOCS existir) | `PermissionApplicationServiceImpl.java:136-187` | sem recusa "sujeito ≠ dono" em `shareable=false` | **gap de design** |
| **bug_root_everyone** (BE-01/BE-02/FE-01/FE-02) | P0 (mitigado) | `PermissionApplicationServiceImpl.java:362-378`; `RootWriteGuard.java:93-192`; `NodeGrantServiceImpl.java:142`; `frontend/.../driveErrors.ts:1-40` | writer/reader divergiam sobre "MANAGE válido na raiz"; **BE-01/BE-02 já implementados** (`RootWriteGuard` em uso em `PermissionApplicationServiceImpl:367` e `NodeGrantServiceImpl:142`); FE-01 implementada (chaves por causa) | **defeito (corrigido) / estado documental stale** |
| **bug_root_group_delete** | P1 (não reproduzido) | `MembershipGrantRevocationListener.java:108-118`; `V20260912001__create_access_control.sql:11` | `DELETE`/desativar grupo portador de MANAGE da raiz → `ON DELETE CASCADE` remove grant → 503 global; `RootWriteGuard` não vê (organização, não `node_grant`) | **defeito (mapeado)** |
| **bug_last_admin** | P1 | `CompanyUserServiceImpl.java` (block/remove) | `block`/`remove` não chamavam `requireNotLastActiveAdmin` | **defeito (CORRIGIDO 2026-09-30)** |
| **TD-ACL-ROOT-UNBLOCK-EDGE** | P2 | `CompanyUserServiceImpl.java:614-624`; `UserServiceImpl.java:222-236` | `unblock`/`unblockGlobal` restauram admin ativo sem anunciar (só afeta linhas pré-fix) | **dívida** |
| **TD-ACL-ROOT-PENDING-COMPANY-4XX** | P2 | `TenantAdminAssigned` + seeder + `CompanyUserServiceImpl.accept` | tenant `PENDING_APPROVAL` → onboarding de admin falha 4xx (mudança de contrato) | **dívida (decisão de produto)** |
| **unificar_admin_ativo (3 definições)** | P2 | `RootGrantSeederImpl.java:92-99`; `CompanyUserServiceImpl.java:432-450`; `RootWriteGuard.java:227-245`; `RootAccessStateReaderImpl.java:52-53`; `AclMembershipStatusProvider.java:25-26`; `RootFolderWriter.java:49-50` | "administrador ativo" em 3 semânticas → `unblockGlobal` grava `app_user BLOCKED_GLOBAL` sem tocar `company_user`, e o seeder devolve 0 | **dívida (dívida-mãe / caminho crítico do ADR-024)** |
| **acl-root-admin-carrier-invariant** | P0 ciclo | `.spec/backend/acl-root-admin-carrier-invariant/SPEC-B.md:1-4` | cascata `GLOBAL_BLOCK` + proveniência + recovery port; **review DEVOLVIDO (3 🔴)**; implementação entregue | **defeito/em andamento** |
| **TD-GLOBALROW-*** (4 itens) | P1..P3 | `.spec/tech-debts/acl-secure-by-default/TASKS.md:195-213` | eixo de escopo com 3 grafias de guarda (código no catálogo / posse fail-closed / `checkIdor` fail-open) | **dívida** |
| **TD-ACL-B81-01** | P3 | `V20260912001__create_access_control.sql:33-34` | `uq_node_grant_everyone` sem `company_id` | **dívida** |
| **TD-ACL-B81-02 / TD-ACL-CAUSE-CHANNEL / TD-ACL-EXISTS-PROJECTION / TD-ACL-REJECTED-EVENTS-HOIST** | P2/P3 | `.spec/tech-debts/access-control/TASKS.md:37,48,49,54` | canal de causa de auditoria, projeção EXISTS, hoist de rejected-events, log SQL | **dívida** |
| **G-06 (check estático de writer)** | P2 | `NodeGrantWriteGuardArchitectureTest.java` | existe, mas `node_grant` tem 2 writers com guard + 4 fora (`ensureCreatorManage`, `deleteAllForResources`, `revokeCapturedLegacySeeds`, 2 INSERTs do seeder) | **dívida (mitigada por teste)** |
| **acl-ancestor-chain** | P2 | `.spec/bugs/acl-ancestor-chain/TASKS.md` | re-resolve MANAGE no documento fechado → 404 anti-oracle | **defeito (mapeado)** |
| **acl-list-leak / acl-group-list / company-create-lock / document-harness / folder-harness / first-access-superadmin / login-company-selection / onboarding-public / acl-escape-nested-trap** | P1..P3 | `.spec/bugs/<nome>/TASKS.md` | itens de ACL/UX/governança ainda abertos | **defeito/dívida** |
| **decisões pendentes (workflow-state)** | — | `workflow-state.json` → `open_items_2026_09_27.decisoes_pendentes` | raiz implícita vs linha oculta; volume root por deploy vs por empresa; ordem SPEC/ADR; TD-ACL-UX-01/02 | **decisão pendente** |

---

## 5. Por que a feature trava (diagnóstico dos padrões recorrentes)

1. **Conflito de requisito não reconciliado — a raiz "de todos" virou "opt-in".** A SPEC E1 ativa ainda exige `EVERYONE→READ` na raiz (`.spec/backend/access-control/SPEC.md:232,663,720,794`), enquanto a SPEC de endurecimento a proíbe (`.spec/archive/20261014-acl-secure-by-default/SPEC.md:325-326`) e um IT a fossiliza (`EveryOneOptInIT.java:138-149`). **Duas SPECs ativas dizem o contrário sobre o mesmo grant**, e o código seguiu a segunda. Enquanto isso não for decidido, cada tentativa de "dar acesso ao novo usuário" bate no IT de opt-in ou reabre o P0.

2. **Raiz imutável vs conveniência.** A raiz é fechada (`RootFolderWriter.java:58-62`) e a prontidão do tenant exige MANAGE de sujeito identificável (`RootAccessStateReaderImpl.java:48`) — decisão correta de segurança, mas **sem um "EVERYONE READ" separado do MANAGE**, ela transforma "dar acesso de leitura a todos" em "criar uma exceção à invariante". Não há hoje uma forma de expressar "todos podem LER a raiz, poucos podem GERENCIAR" via seed.

3. **Provisão fora do caminho transacional.** O ADR-022 D3 (`:93`) exige que "Meus Documentos" nasça na mesma transação do onboarding e alerta que "criar se não existir" é a classe de falha do P0. A lição foi escrita — mas **a implementação L3 nunca chegou**, então a coluna `owner_company_user_id` existe sem nenhum escritor de runtime. O gap é de execução, não de análise.

4. **Enforcement parcial (writer/reader) e três grafias da mesma guarda.** O `acl-root-everyone` original era writer aceitando o que o reader rejeitava; hoje `RootWriteGuard` fecha 2 writers, mas `node_grant` tem 4 escritas fora do guard (`RootGrantSeederImpl` ×2, `ensureCreatorManage`, `deleteAllForResources`) e o cascade de grupo (`V20260912001:11` + `MembershipGrantRevocationListener:108-118`) atravessa o agregado sem passar por guard. O eixo de escopo tem 3 grafias (`TD-GLOBALROW-*`).

5. **`shareable=false` planejado como predicado de *dado*, mas enforcement no *caminho de escrita* ficou pendente.** A decisão D-B evita a coluna duplicada (bom), porém o veto "sujeito ≠ dono" em `replaceAll` (M-17) não existe — a segurança dependeria de `inherit=false` + o dono ser o único com MANAGE, sem regra explícita.

6. **Testes que mascararam / fossilizaram.** `EveryOneOptInIT.java:138-149` afirma ausência de `EVERYONE` e, feito isso, **qualquer** tentativa de reintroduzir o requisito da raiz para todos quebra a suíte. `RootAccessStateReaderImplTest` (citado em `.spec/bugs/acl-root-everyone-permissao-perdida/TASKS.md:448-450`) afirmava que o SQL *contém* `subject_everyone = FALSE`, fossilizando o comportamento. As contagens de suite foram recontadas várias vezes (`workflow-state.json` → `reconciliacao_de_registro`), indicando fragilidade de medição.

7. **Divergência documental.** `.spec/backend/access-control/SPEC.md:232` descreve um `RootGrantSeederImpl` que semeia `EVERYONE→READ` — fato que **não** corresponde ao código atual. Estado documental divergente = próximo agente implementa sobre premissa falsa.

---

## 6. Opções de solução (sem escolher)

### Defeito 1 — dar acesso de leitura da raiz a todos os usuários

| Opção | O que exige | Trade-off |
|---|---|---|
| **A1 — Re-seed `EVERYONE → READ` na raiz** no `RootGrantSeederImpl` (e na convergência), mantendo MANAGE só para admin | migration de convergência (backfill dos tenants existentes) + alterar/derrubar a asserção `EveryOneOptInIT:138-149` + reconciliar a SPEC de endurecimento | restaura o requisito literal da SPEC E1 e o `root_everyone`; **reabre** a discussão de exposição pública (mas READ-only, não MANAGE) e contradiz "EVERYONE nunca automático" ⇒ exige ADR |
| **A2 — Manter `EVERYONE` opt-in e mudar o produto**: a raiz não é acessível a membro; o membro vive em "Meus Documentos" (ADR-022) | implementar L2+L3 (provisão) e o veto; sem migration de grant de raiz | alinha com a postura `acl-secure-by-default`; **mas** só funciona quando "Meus Documentos" existir — hoje deixa o membro sem nada |
| **A3 — Raiz implícita/virtual** (Sem linha física; ou linha oculta com `EVERYONE READ` só para navegação) | decisão de schema (decisão pendente `workflow-state`), migration, reescrita de `requireReadableRoot` e da projeção | resolve de raiz o paradoxo "raiz é nó, mas não deve ser gate de conteúdo"; custo alto e toca invariante central |
| **A4 — Exceção de prontidão por presença de qualquer grant READ na raiz** (análoga à Q-1 owner do ADR-022) | alterar `RootAccessStateReader` e o `RootWriteGuard` em par | menor; mas muda o significado de "prontidão" (de MANAGE para READ) e pode mascarar lockout real |

### Defeito 2 — "Meus Documentos" pessoal

| Opção | O que exige | Trade-off |
|---|---|---|
| **B1 — Implementar ADR-022/SPEC-022 L2+L3**: backfill dos membros ACTIVE + provisão no onboarding (mesma malha de evento/helper) + rótulo | migration de backfill (L2) + provisor (L3) + ITs (IT-01..IT-25) | entrega o requisito; custo alto; exige reconciliar a premissa do ADR §5.5 (RF-13/INV-19) e o `chk_root_parent` |
| **B2 — Provisão sob demanda ("criar se não existir") no primeiro acesso** | porta de leitura + escrita idempotente | contraria o ADR-022 D3 (`:93`) e reintroduz a classe do P0 (provisão fora da transação) |
| **B3 — Área pessoal fora da árvore de pastas** (tabela/escopo separado) | ADR novo; novo modelo | evita a colisão de nome e a herança, mas duplica materialized path, cascata e `ContentStorage` (ADR-022 P-3 `:504` já rejeitou) |
| **B4 — Implementar já o veto "sujeito ≠ dono" (M-17/M-18) mesmo antes da provisão** | recusa em `PermissionApplicationServiceImpl.replaceAll` decidida por tipo de nó/sujeito | fecha GAP-SHAREABLE-VETO; **não** entrega a feature, mas remove o furo que a acompanha; precisa decidir onde mora a noção de "área pessoal" sem `access-control → document` (porta invertida M-32) |

---

## 7. Perguntas abertas / incertezas

1. **Requisito de produto vs SPEC:** a raiz **deve** ser legível por todos (`EVERYONE READ`) ou o "acesso para todos" estava satisfeito por "Meus Documentos"? As duas SPECs ativas divergem (§5.1). **[hipótese]** de que a intenção atual do usuário é A1 (EVERYONE READ na raiz), mas isso contradiz `acl-secure-by-default`.
2. **`root_everyone` / `root_everyone=0`:** o contexto da tarefa cita `root_everyone`; **não localizei esse identificador no código nem nas SPECs** (apenas em material de análise). É flag de config? coluna? rótulo de decisão? **[hipótese]** é o nome informal do "grant EVERYONE na raiz".
3. **Estado real do ciclo `acl-root-admin-carrier-invariant`:** `SPEC-B.md` diz "review DEVOLVIDO (3 🔴)" e a árvore está suja (`workflow-state.json` → `p9_progress.B9.1.git`: "working tree DIRTY 161 entradas"). Não há `VERIFY.md` final / archive — a feature está em andamento. Não determinei se algum dos 3 🔴 foi corrigido depois.
4. **`EVERYONE READ` na raiz de tenants antigos:** não consegui medir, sem banco, se algum tenant de dev ainda possui o grant do bloco 1 de `V20260912006` (não apagado por `V20260924004` porque `grant_origin` é NULL, não `LEGACY_SEED`). Isso muda o blast radius do Defeito 1 entre "todos os tenants" e "tenants novos".
5. **`create_direct`/`invite` para membro comum:** confirmei que **não** provisiona pasta pessoal e **não** dá grant de raiz. Não há endpoint público para "Meus Documentos" — não localizei contrato de API.
6. **`PersonalFolderGateIT` cobre apenas IT-53** (dono cross-tenant); IT-42/IT-49/IT-50 (estado da área pessoal, pai alienígena, exclusividade de pai nulo) seguem no L7 por declaração do próprio arquivo (`PersonalFolderGateIT.java:35-38`) — não implementados.
7. **Oráculo de tempo / dois literais anti-oracle** (`"Resource not found"` vs `"User not found"`) — `TD-GLOBALROW-TWO-ANTIORACLE-LITERALS`; não revalidei byte a byte.
8. **Não executei a suíte nem subi o sistema** (análise read-only). Todas as afirmações de status HTTP são derivadas do código (`BaseException`/`HttpStatus`) e dos ITs existentes, não de reprodução nesta sessão.

---

## 8. Referências de leitura (obrigatórias, consultadas)

- `.spec/archive/20261014-acl-secure-by-default/SPEC.md` (§2 ADR-012..021, §4, §5, §6 roots/EVERYONE).
- `.spec/backend/access-control/SPEC.md:232,663,720,794` (**requisito `EVERYONE→READ` ainda ativo — divergente do código**).
- `.spec/backend/document/ADR-022-ocultar-raiz-e-meus-documentos.md` (D1–D6, §3.2/§3.3, Q-1..Q-8).
- `.spec/backend/document/SPEC-022-...md` (RF-01..13, INV-01..19, M-01..M-32).
- `.spec/backend/document/ADR-023-owner-cross-tenant.md`; `.spec/backend/document/REVIEW-ADR-023-022.md`.
- `.spec/bugs/acl-root-everyone-permissao-perdida/TASKS.md`; `.spec/bugs/acl-seed-tenant-no-root/TASKS.md`.
- `.spec/tech-debts/access-control/TASKS.md`; `.spec/tech-debts/acl-secure-by-default/TASKS.md`; `.spec/tech-debts/document-management/TASKS.md`.
- `.spec/backend/acl-root-admin-carrier-invariant/SPEC-B.md`, `VERIFY.md`.
- `workflow-state.json` (`bug_root_everyone`, `open_items_2026_09_27.decisoes_pendentes`, `unificar_admin_ativo`, `harness`, `archive_folder_management`).

> **Nota de integridade:** relatório gerado em análise read-only; nenhum artefato de código, migration, config ou frontend foi alterado. O único arquivo criado é este relatório.
