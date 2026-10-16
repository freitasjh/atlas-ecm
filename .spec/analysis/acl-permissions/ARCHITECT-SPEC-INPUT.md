# ARCHITECT-SPEC-INPUT — `acl-member-root-personal` (Fase 1 · Análise)

**Data:** 2026-10-14 · **Papel:** architect · **Natureza:** read-only de código/migration (nenhum artefato de produção editado; único arquivo criado/atualizado é este).
**Insumo para:** SPEC do `sdd-compiler` (P1). **Não é** a SPEC final.
**Base:** `.spec/analysis/acl-permissions/{REPORT.md,PRODUCT-REQS.md,ARCHITECT-IMPACT.md}` + decisões confirmadas (2026-10-14, brain `arquitetura/projetos/atlas-ecm/acl-member-root-personal/decisoes-2026-10-14`).
**Convenção:** toda afirmação com `arquivo:linha`; item sem evidência marcado **[hipótese]**.

> **Delta vs Fase 0:** a decisão mudou o baseline de **READ (1)** para **WRITE (2)** e fixou **exposição B (não propaga)**. A Fase 0 assumia READ **propagante** (R1 declarado). Este documento substitui o desenho de A1 e o risco R1 por um mecanismo **não-propagante explícito**. O resto (B1, fronteiras, sequência) é confirmado/ajustado.

---

## 1. O ponto central — como o baseline da raiz (WRITE, não-propagante) é implementado

### 1.1 Por que uma linha `EVERYONE` na raiz **propagaria** (o problema)

A raiz é um nó da cadeia e **participa** dela. `AclChainBuilder.assemble` monta a cadeia nearest-first e **inclui** o primeiro ancestral com `inherit=false` antes de parar (`AclChainBuilder.java:100-119`; o `add` precede o `break` em `:107-110`). A raiz nasce `inherit_permissions=FALSE` (`RootFolderWriter.java:34-40,58-62`). Logo, para qualquer descendente cuja cadeia chegue à raiz, o grant da raiz entra na cadeia e o fold `max()` o considera (`NodePermissionResolver.resolve:46-60`; `maxFor:82-105`). Com `inherit_permissions DEFAULT TRUE` nos filhos (`V20260912002:5`), o `EVERYONE` da raiz seria herdado por **todo o conteúdo corporativo** — exatamente a "exposição A" descartada.

**Conclusão:** um `node_grant` `EVERYONE` comum na raiz **não** pode ser a implementação de B. É preciso que o baseline seja **avaliado apenas quando o alvo resolvido é o próprio nó raiz**.

### 1.2 Mecanismo escolhido — discriminador por `grant_origin='ROOT_BASELINE'` (nó-local)

O baseline é um `node_grant` real (auditável, consultável, aparece em `GET /permissions`) com:
- `subject_everyone = TRUE`, `subject_user_id/subject_group_id = NULL` (CHECK `chk_node_grant_subject_type`, `V20260912001:23-26`);
- `level = 2` (`WRITE`);
- `granted_by = NULL` (origem sistema);
- `grant_origin = 'ROOT_BASELINE'` (**novo valor**);
- `resource_type='FOLDER'`, `resource_id = id da raiz`.

O discriminador de **não-propagação** é o `grant_origin`. A regra de avaliação, num **único ponto** (`NodePermissionResolver`), é:

> um grant com `grant_origin = ROOT_BASELINE` só é considerado quando o nó avaliado **é** o alvo (`node.id() == chain.targetId()`); se o nó é um ancestral, o grant é **ignorado**.

Mudança exata (2 pontos, mesmo arquivo):
- `NodePermissionResolver.resolve` (`:48-54`): passar `chain.targetId()` ao fold — hoje chama `maxFor(node.id(), subject, grants.get(node.id()))`.
- `NodePermissionResolver.maxFor` (`:82-105`): nova condição antes de `appliesTo` — `if (grant.getGrantOrigin() == GrantOrigin.ROOT_BASELINE && !nodeId.equals(targetId)) continue;`.

`NodeGrant` já carrega `grantOrigin` (`NodeGrant.java:115-121`) e o mapper já o propaga (`NodeGrantDomainMapper.toDomain(... entity.getGrantOrigin() ...)`), então **não há mudança de entidade nem de mapper** — só enum + resolver + DDL do CHECK. `GrantOrigin` ganha `ROOT_BASELINE` (`GrantOrigin.java:3-7`).

**Por que `grant_origin` e não coluna `scope`:** o discriminador é semântico e mínimo (KISS); e distingue o **baseline de sistema** (nó-local) de um `EVERYONE` **manual** opt-in (origem `MANUAL`, que continua `SUBTREE` e propaga, como hoje). Alternativa considerada — coluna `node_grant.scope ('SUBTREE'|'SELF')` — é mais explícita mas exige coluna+entidade+mapper+`SchemaAlignmentTest`; rejeitada por ora (§7 R-08).

### 1.3 Efeito por caso (prova de que nada quebra)

| Caso | Alvo resolvido | Cadeia | Resultado |
|---|---|---|---|
| Membro lê a **raiz** | raiz | `[raiz]` (raiz é `inherit=false` → fechada) | baseline (nó==alvo) → `WRITE` ≥ `READ` → **200** (`AclGateImpl.require:86-93`) |
| Membro **cria pasta na raiz** | raiz (parent) | `[raiz]` | `WRITE` satisfaz `requireFolder(..., WRITE)` (`FolderServiceImpl.create:171-172`) → **201** |
| Membro lê um **filho** da raiz sem grant próprio | filho | `[filho, ..., raiz]` | baseline é ancestral → **ignorado** → `null` → **404** anti-oracle (`AclGateImpl.require:87-90`) — **não propaga** |
| Membro tenta **DELETE** na raiz | raiz | `[raiz]` | nível 2 < `DELETE`(3) → **403** `NodeAccessDeniedException` (`:91-93`) |
| **Admin** MANAGE na raiz | raiz/qualquer descendente | inclui raiz | `grant_origin='ROOT_SEEDER'` (não baseline) → **propaga** normalmente; admin administra a empresa |
| Prontidão do tenant | — (SQL própria) | — | `RootAccessStateReaderImpl` filtra `subject_everyone = FALSE` (`:48`) → baseline **não** conta → `admin ativo ⇒ raiz utilizável` **preservado** |
| Área pessoal (B1) | pasta pessoal | `[pastaPessoal]` (`inherit=false`, `V20260928001`) | raiz fora da cadeia → baseline não alcança; só o dono tem MANAGE |

### 1.4 Onde o baseline é escrito (3 pontos, mesma instrução)

Upsert idempotente (não `INSERT` puro — ver §1.5):

```sql
INSERT INTO node_grant (company_id, resource_type, resource_id, subject_everyone, level, granted_by, grant_origin)
SELECT f.company_id, 'FOLDER', f.id, TRUE, 2, NULL, 'ROOT_BASELINE'
FROM folders f WHERE f.company_id = :companyId AND f.id = :rootId AND f.code = 'ROOT'
ON CONFLICT (resource_type, resource_id) WHERE subject_everyone
DO UPDATE SET level = 2, grant_origin = 'ROOT_BASELINE', granted_by = NULL;
```

1. **Provisionamento de raiz (tenant create)** — `TenantRootProvisionerImpl.provisionRoot` (`:45-63`) chama a nova operação `RootGrantSeeder.seedRootBaseline(companyId, rootId)` **após** `closeRoot` (`:54`). Cobre o tenant que nasce **sem membership** (o baseline não precisa de sujeito, ao contrário do MANAGE). A classe hoje não escreve grant nenhum (doc `:20-23`).
2. **Seeder de raiz (onboarding/fallback)** — `RootGrantSeederImpl.seedRootInternal` (`:44-68`) chama `grantEveryoneBaseline(companyId, rootId)` **antes** de `grantActiveAdmins` (`:59`), **independente** de `countActiveAdmins` (`:48-51` só governa o MANAGE). Cobre os caminhos que criam raiz via `seedRoot` (`FolderServiceImpl.ensureRoot:149`).
3. **Convergência (dado, tenants pré-existentes)** — migration nova em `access-control/dbupdate` com o mesmo upsert para toda raiz + contrato de convergência (§4.2).

> Por que os três: criação de tenant → provisioner; onboarding → seeder; base existente → migration. É a lição do P0 (`acl-seed-tenant-no-root`): backfill **e** convergência **e** runtime.

`RootGrantSeeder` (api) ganha a operação; `RootGrantSeederImpl` ganha o método. `RootGrantSeederImplTest` e `TenantRootProvisionerImpl` (nova dependência de `RootGrantSeeder`, sem ciclo) são os pontos de teste.

### 1.5 Normalização do legado (crítico — `uq_node_grant_everyone`)

`uq_node_grant_everyone` é `(resource_type, resource_id) WHERE subject_everyone` (`V20260912001:33-34`) — **no máximo uma** linha `EVERYONE` por recurso. Tenants antigos podem ter a linha do bloco 1 de `V20260912006:8-12` (`EVERYONE` **READ**, `level=1`, `grant_origin` **NULL** — não apagada por `V20260924004`, que só remove `LEGACY_SEED`). Um `INSERT ... ON CONFLICT DO NOTHING` **não** normalizaria essa linha e o baseline ficaria **READ propagante** (violando B). Por isso o upsert é `DO UPDATE SET level=2, grant_origin='ROOT_BASELINE'`: converte qualquer `EVERYONE` pré-existente na raiz para o baseline nó-local. É a escolha determinística (a raiz tem exatamente um `EVERYONE` de sistema). Efeito colateral declarado: um `EVERYONE` **manual** (origem `MANUAL`) na raiz também é normalizado — ver R-05.

---

## 2. DDL / migrations

Versões globais únicas e ordenadas (últimas hoje: access-control `V20260926001`; document `V20260928001`; identity `V20261012001`).

| # | Módulo | Arquivo | Conteúdo |
|---|---|---|---|
| M1 | access-control | `V20261014001__node_grant_root_baseline.sql` | `DROP CONSTRAINT IF EXISTS chk_node_grant_origin; ADD CONSTRAINT chk_node_grant_origin CHECK (grant_origin IS NULL OR grant_origin IN ('MANUAL','ROOT_SEEDER','LEGACY_SEED','ROOT_BASELINE'));` (origem de `V20260924001:16-19`). **Sem coluna nova.** |
| M2 | access-control | `V20261014002__root_baseline_grants.sql` | Upsert §1.4 para toda `folders.code='ROOT'` + **convergência**: DO block que falha nomeando o tenant se alguma raiz ficar sem baseline `ROOT_BASELINE` nível 2 (espelha `V20260927001:76-113`). |
| M3 | document | `V20261014003__personal_folders_backfill.sql` | Backfill §3.5 (pasta pessoal + grant do dono para cada `company_user ACTIVE`) + **convergência**: `ACTIVE` sem exatamente 1 pasta pessoal falha nomeando tenant (espelha `V20260927001:76-113`). |
| M4 | document | `V20261014004__chk_root_parent_hardening.sql` | *(secundária — RF-13/M-31)* endurece `chk_root_parent` (`V20260910005:23`) para `parent_id IS NULL ⇔ code='ROOT'`; pre-check DO block nomeia tenant com `CUSTOM` de `parent_id NULL` antes do `ADD CONSTRAINT`. |

**Ordem:** M1 → M2 → M3 → M4 (Flyway ordena por versão global). M1 **obriga** preceder qualquer escrita `ROOT_BASELINE` (M2 e runtime). M3 não depende de M2. M4 é independente.

**Regra código×migration (H2 do harness):** M2 entra **com** o runtime de A1 (§1.4 passos 1-2); M3 entra **com** o listener de B1 (§3.4), senão membros novos nascem sem pasta / tenants antigos ficam sem baseline. Nunca migration antes do código que mantém a invariante.

---

## 3. Contratos de API

### 3.1 Endpoints existentes com comportamento alterado (A1)

Nenhum endpoint novo. Mudanças observáveis:

| Endpoint | Antes (membro comum) | Depois | Classe |
|---|---|---|---|
| `POST /internal/folders` (`FolderControllerV1:59-76`) com `parentId=root` | 404 | **201** + criador recebe MANAGE da pasta nova (`FolderServiceImpl.autoGrantCreator:863-874` → `ensureCreatorManage`) | `FolderService.create` |
| `GET /internal/folders/{rootId}` (`:111-122`) | 404 | **200** | `AclGateImpl.require` |
| `GET /internal/folders/{rootId}/children` (`:177-191`) | 404 | **200** com os filhos que o membro pode LER (sem grant → lista vazia; **não** propaga) | projeção |
| `GET /internal/folders/{rootId}/permissions` (`NodePermissionController:51-63`) | só admin | admin vê também o baseline `EVERYONE WRITE` | RF-11 (COULD) |

### 3.2 DTOs alterados (B1)

`FolderResponseDTO` e `FolderTreeNodeDTO` (document/web/internal) ganham:
- `personal: boolean` (derivado de `Folder.isPersonalFolder()`, `Folder.java:43-45`) — a UI esconde compartilhar (RF-04).
- `displayName: string` — `"Meus Documentos"` quando `personal=true`, senão `= name`. **[hipótese]** nomes exatos dos campos; o contrato é "o rótulo exibido é fixo mesmo com nome físico único" (PRODUCT-REQS RF-02).

Nenhum endpoint novo de "Meus Documentos": a pasta é um nó comum da árvore. O mapeamento de `displayName` fica no mapper web.

### 3.3 Códigos de erro dos vetos (B1)

| Ação | Rota | Código | HTTP | Onde |
|---|---|---|---|---|
| Não-dono lê/escreve a pasta pessoal alheia | qualquer | **404** anti-oracle | `TenantResourceNotFoundException` | `AclManageGuard.requireManage:58-70` (já existe; `inherit=false` fecha a cadeia) |
| Dono concede a **usuário ≠ dono** | `PUT /internal/folders/{id}/permissions` | **403** `PERSONAL_FOLDER_NOT_SHAREABLE` | novo `PersonalFolderNotShareableException` | guard em `PermissionApplicationServiceImpl.replaceAll` |
| Dono concede a **grupo** | idem | **403** idem | idem | idem |
| Dono concede a **EVERYONE** | idem | **403** idem | idem | idem |
| Dono reabre herança | `PUT /internal/folders/{id}/inheritance` | **422** `PERSONAL_FOLDER_INHERITANCE_FORBIDDEN` | novo exception | `NodeGrantServiceImpl.setInheritance:132-170` |
| Dono move a pasta pessoal | `POST /internal/folders/{id}/move` | **422** `PERSONAL_FOLDER_IMMUTABLE` | novo exception (document) | `FolderServiceImpl.doMove` antes de `resetSubtreeGrants:473` |
| Dono remove o próprio MANAGE | `DELETE .../permissions/{grantId}` | **409** `LAST_MANAGE_REQUIRED` | **já existe** (`requireAnotherManageOnClosedNode:391-414`, nó `inherit=false`) | — |

**Decisão 403 vs 422 (justificada):** 403 para o veto de **compartilhamento** — o chamador tem MANAGE (não é 404) e a recusa é de **política de alvo**, distinta da família 422 (payload/semântica). O 404 do não-dono é o anti-oracle já produzido por `requireManage`. Alternativa (422, alinhado a `RootImmutableInheritanceException`): aceitável, mas colidiria com a leitura "422 = shape/semântica de payload". **[decisão pendente do PO — R-07]**

**Ordem no pipeline de `replaceAll` (ADR-018):** `requireStructuralGrants`(400) → `requireManage`(404/403) → `assertSubjectsSameTenantAudited`(404 cross-tenant) → **veto pessoal (403)** → `rejectSemanticViolations`(422) → replay → `requireLastManage`(409). O veto roda **antes** do semantic e do last-manage, e **depois** do anti-oracle — preserva "404 domina" para não-donos.

---

## 4. ADR-024 — texto-base

> **ADR-024 — Baseline `EVERYONE WRITE` na raiz do tenant (exceção nominal escopada ao `EVERYONE` opt-in)**
> **Status:** proposto · **Data:** 2026-10-14 · **Bounded contexts:** `access-control` (dono), `document` (raiz/Meus Documentos), `identity` (onboarding)

### Contexto
Duas fontes ativas dizem o contrário sobre o mesmo grant:
- `.spec/backend/access-control/SPEC.md:232,663,720,794` **exige** `EVERYONE→READ` na raiz ("acesso básico de membro"; "nenhum tenant fica sem `EVERYONE→READ`").
- `.spec/archive/20261014-acl-secure-by-default/SPEC.md:325-326` **proíbe** `EVERYONE` automático; `EveryOneOptInIT.java:138-149` **fossiliza** a proibição com uma contagem **global** (`COUNT(*) WHERE subject_everyone=TRUE` = 0).

O código seguiu a segunda (`RootGrantSeederImpl:125-166` só grava MANAGE; nenhum `EVERYONE`). Consequência: a raiz nasce só com MANAGE de admin; um membro comum resolve `null` na raiz e recebe **404** anti-oracle (`AclGateImpl.require:87-90`). O produto exige que o membro **navegue a raiz e crie pasta nela**, sem expor o conteúdo corporativo.

### Decisão
1. A raiz recebe um **baseline de sistema** `EVERYONE`, nível **`WRITE` (2)**, `grant_origin='ROOT_BASELINE'`, semeado em runtime (provisioner + seeder) e por convergência.
2. **Nunca** `DELETE`/`MANAGE` para `EVERYONE` na raiz. MANAGE continua exclusivo de sujeito identificável ativo; `RootAccessStateReaderImpl:48` (`subject_everyone = FALSE`) **não muda** — `admin ativo ⇒ raiz utilizável` preservado.
3. **Exposição não-propagante (B):** o baseline é **nó-local** — avaliado apenas quando o alvo resolvido é a raiz. Mecanismo: discriminador `grant_origin=ROOT_BASELINE` no fold (`NodePermissionResolver`), que ignora o grant quando o nó é ancestral (§1.2). O conteúdo mantém READ por grant explícito.
4. É uma **exceção nominal escopada** (raiz + nível ≤ WRITE + origem de sistema), **não** reversão do endurecimento. Todo `EVERYONE` manual (qualquer nó) permanece opt-in com `confirmPublicExposure` (`PermissionApplicationServiceImpl:335-338`).
5. **Regra anti-fossilização:** testes de ACL afirmam **propriedade por classe de nó + nível + origem**, nunca **contagem global** de uma tabela. `EveryOneOptInIT:138-149` passa a assertar "zero `EVERYONE` fora da classe baseline (raiz + nível∈{1,2} + origem `ROOT_BASELINE`)".

### Consequências
- **+** Membro usa o Drive desde o 1º acesso; cria pastas na raiz (vira MANAGE da pasta criada, não da raiz).
- **+** Conteúdo corporativo **não** é exposto por herança (B).
- **−** A raiz passa a ter um grant de sistema mutável por `PUT /permissions` (R-02); requer guarda de imutabilidade (§6 R-02).
- **−** `access-control/SPEC.md:232,663,720,794` precisa ser **anotada** (não deletada) como "satisfeita por A1 conforme ADR-024". A frase arquivada "Nunca `EVERYONE` automático" passa a ter **uma exceção nominal** (registrada aqui; arquivo arquivado **não** é editado).
- **−** Exige migration de convergência que normaliza `EVERYONE` pré-existente na raiz (§1.5).

### Alinhamento documental
- `.spec/backend/access-control/SPEC.md:232,663,720,794` → anotar; corrigir a descrição divergente de `RootGrantSeederImpl` (que hoje descreve um seeder que grava `EVERYONE`, fato que não corresponde ao código — REPORT §5.7).
- `ADR-022 rev.3` (dono de D1/D3/D6): incorporar as decisões de fronteira de B1 (porta `PersonalNodeAwareness`, guard único de veto, split de migrations).
- `.spec/archive/20261014-acl-secure-by-default/SPEC.md:325-326` → **não editar**; a exceção vive neste ADR.

---

## 5. Invariantes e testes de propriedade

### 5.1 Invariantes (o que NÃO pode mudar)

| ID | Invariante | Garantida por |
|---|---|---|
| INV-A1-1 | `admin ativo ⇒ raiz utilizável` | `RootAccessStateReaderImpl:48` (`subject_everyone=FALSE`) intacto |
| INV-A1-2 | `EVERYONE` na raiz ≤ WRITE; nunca DELETE/MANAGE | seed/M2 gravam `level=2`; `RootWriteGuard:201-207` trata EVERYONE como não-carrier |
| INV-A1-3 | baseline **não propaga** | discriminador `ROOT_BASELINE` no `NodePermissionResolver` (§1.2) |
| INV-A1-4 | raiz `inherit=false`, oculta e imutável | `RootFolderWriter:58-62`; `HiddenStructuralRow:40-42`; `RootImmutableException` |
| INV-A1-5 | `EVERYONE` manual continua opt-in e propagante | origem `MANUAL`; `:335-338` |
| INV-B1-1 | pasta pessoal só do dono; admin também 404 | `inherit=false` + único MANAGE + `AclManageGuard:58-70` |
| INV-B1-2 | nenhum grant com sujeito ≠ dono na pasta pessoal | veto `PersonalNodeWriteGuard` (usuário/grupo/EVERYONE) |
| INV-B1-3 | `ACTIVE ⇒ exatamente 1 pasta pessoal` por tenant | `uq_folders_personal_owner` (`V20260928001:126-128`) + provisioner idempotente + gate |
| INV-B1-4 | pasta pessoal sobrevive `BLOCKED`/`REMOVED` | `fk_folders_owner_same_tenant ON DELETE RESTRICT` (`V20260928001:113-118`); `block/remove` só UPDATE |
| INV-B1-5 | provisão na **mesma transação** do onboarding; nunca lazy | listener `MANDATORY` + `processOnce` |
| INV-B1-6 | **sem coluna `shareable`** | `SchemaAlignmentTest:239-241` |
| INV-B1-7 | `parent_id IS NULL ⇔ code='ROOT'` *(se M4)* | `chk_root_parent` endurecido |

### 5.2 Testes de propriedade (anti-fossilização) a criar/reescrever

| Teste | Propriedade afirmada (não contagem global) |
|---|---|
| **Reescrever** `EveryOneOptInIT:138-149` | "zero `EVERYONE` **fora** da classe baseline (`f.code='ROOT' AND level∈{1,2} AND grant_origin='ROOT_BASELINE'`)". Manter `everyoneRows()` escopada em `FIXTURE_FOLDER` (nó não-raiz, `:161-167`) **intacta**. A asserção de origem `:146-148` (`ROOT_SEEDER`/`LEGACY_SEED`) permanece verdadeira e útil (baseline usa origem própria) |
| **Novo** `RootBaselineIT` | membro lê raiz → 200; cria pasta na raiz → 201 + MANAGE do criador; `DELETE` na raiz → 403; baseline é `level=2, everyone, ROOT_BASELINE`; tenant sem admin → 503 (inalterado) |
| **Novo** `RootBaselineNonPropagationIT` | filho com `inherit=true` e sem grant → `aclGate.load(membro, FOLDER, filho, [raiz])` == `null` (**não propaga**); admin (origem `ROOT_SEEDER`) resolve MANAGE no descendente (**propaga**) |
| **Novo** `PersonalFolderVetoIT` | dono→usuário 403; dono→grupo 403; dono→EVERYONE 403; `setInheritance(true)` 422; `move` 422; remover MANAGE do dono 409; terceiro 404; admin 404; pasta comum compartilha 200 (não-regressão) |
| **Novo** `PersonalFolderProvisioningIT` | create/accept/update(ACTIVE)/unblock → exatamente 1 pasta; falha injetada → rollback (sem estado parcial); reprocesso → sem duplicata |
| **Novo** `PersonalFolderConvergenceMigrationIT` | script real de M3 em base suja → query do gate vazia (sem `@BeforeEach` troncante) |
| **Estender** `NodePermissionResolverTest` | unit: grant `ROOT_BASELINE` no **ancestral** é ignorado; no **alvo** é aplicado. Propriedade, nunca contagem |

---

## 6. Sequência de execução e riscos residuais

### 6.1 Sequência (o que vem antes)

```
0. ADR-024 + anotação access-control/SPEC.md:232,663,720,794 + ADR-022 rev.3   ← documental, destrava
1. A1-runtime: GrantOrigin.ROOT_BASELINE + NodePermissionResolver (nó-local) + RootGrantSeeder.seedRootBaseline
              + TenantRootProvisionerImpl (chama) + RootGrantSeederImpl (chama) + testes unit
2. A1-migrations: M1 (CHECK origem) + M2 (convergência baseline)  ── mesmo deploy de (1)
3. A1-tests: reescrever EveryOneOptInIT:138-149 + RootBaselineIT + RootBaselineNonPropagationIT
4. A1-doc: SPEC access-control alinhada ao ADR-024
   ─────────────── A1 entregue, independente de B1 ───────────────
5. B1-events: identity — TenantMembershipActivated + helper generalizado + produtores (accept, createDirect,
              createDirectMember, update-ACTIVE, unblock, TenantAdminRecovery)
6. B1-ports: access-control/api PersonalNodeAwareness ; document/impl DocumentPersonalNodeAwareness
7. B1-provisioner: document/api PersonalFolderProvisioner ; document/impl impl + listener (MANDATORY/processOnce)
8. B1-veto: access-control/impl PersonalNodeWriteGuard (replaceAll + setInheritance) ; document/impl move veto
9. B1-migrations: M3 (backfill + convergência) + M4 (chk_root_parent)  ── M3 com (7)
10. B1-tests: PersonalFolderVetoIT + PersonalFolderProvisioningIT + PersonalFolderConvergenceMigrationIT
11. review (code-reviewer) + harness (H3) + brain
```

### 6.2 Riscos residuais

| # | Risco | Sev | Mitigação / estado |
|---|---|---|---|
| R-01 | **RF-01 literal × exposição B.** PRODUCT-REQS RF-01 promete "vê o conteúdo de primeiro nível"; B garante 200 na raiz mas conteúdo exige grant. **Reconciliar o texto do RF-01** ("raiz acessível + conteúdo por grant explícito") | 🔴 produto | Documental: ajustar PRODUCT-REQS/RF-01 na SPEC. Não é quebra de invariante |
| R-02 | `PUT /permissions` na raiz que **omita** o baseline apaga-o (replaceAll = delete+insert, `:166-175`); nenhum guard exige persistir (só MANAGE, `RootWriteGuard:93-115`) → 404 silencioso | 🔴 | Recomendo guard `RootWriteGuard.requireRootKeepsBaseline` → **409 `ROOT_BASELINE_REQUIRED`** (espelha `LAST_MANAGE_REQUIRED`). **Decisão do PO pendente (ex-Q3)** |
| R-03 | Tenant **sem admin ativo**: `requireReadableRoot` responde 503 para todos, inclusive o dono na própria pasta (Q1 não respondida) | 🟠 | Manter invariante (recomendação ADR-022 C-1); declarar "Meus Documentos" inalcançável em tenant sem admin |
| R-04 | Baseline normaliza `EVERYONE` **manual** pré-existente na raiz (origem `MANUAL`→`ROOT_BASELINE`, §1.5) | 🟡 | Declarado; determinístico (uma linha `EVERYONE` por recurso). Alternativa: só normalizar origem NULL/LEGACY_SEED — mas deixaria READ propagante |
| R-05 | Nome físico único (C-2): `uq_folders_company_parent_name` (`V20260910005:22`) proíbe "Meus Documentos" fixo | 🟠 | Derivar `name = "Meus Documentos " + companyUserId` (≤120, único); `displayName` fixo na API. **Derivação exata pendente** |
| R-06 | Origem do grant do dono da pasta pessoal: `ensureCreatorManage` não grava `grant_origin` (fica NULL) | 🟡 | Reusar `ensureCreatorManage` (allowlist G-06 `NodeGrantWriteGuardArchitectureTest:84-89`) e backfill com o **mesmo shape** (origem NULL) — o dono é o discriminador. Dívida de auditoria declarada |
| R-07 | Código do veto de compartilhamento: 403 (proposto) vs 422 (família imutabilidade) | 🟡 | Decisão do PO; default 403 |
| R-08 | Discriminar não-propagação por `grant_origin` acopla semântica à proveniência | 🟡 | Aceito (KISS); alternativa coluna `scope` registrada (§1.2) |
| R-09 | Produtores de ativação: `unblock:632-648` e `TenantAdminRecoveryServiceImpl:108` hoje **não** anunciam ativação → membro reativado/recuperado sem pasta | 🟠 | Incluir os 6 produtores no helper; coberto por `PersonalFolderProvisioningIT` |
| R-10 | Veto posto na camada errada (advice/controller) | 🔴 | Guard único + `NodeGrantWriteGuardArchitectureTest` (G-06) reconhecendo o novo ponto; IT bloqueante sem MockMvc |

### 6.3 Veredito da constraint 5 (baseline WRITE × invariantes)

**É implementável sem quebrar invariante.** O `WRITE` nó-local preserva INV-A1-1/2/3/4/5 e não toca B1. O único conflito é **documental** (R-01): a redação do RF-01 não descreve o comportamento escolhido (B) — corrigir o texto, não o desenho. Se o PO quiser o RF-01 **literal** ("ver o 1º nível"), a alternativa mais próxima é **exposição A** (baseline propagante) ou grants por filho — ambas rejeitadas pela decisão. Não forço.

---

## 7. Delta de fronteira (constraints 3)

- `access-control/impl` **não** importa `document` (pom: só `company-api`, `identity-api`, `organization-api`). A porta `PersonalNodeAwareness` é declarada em `access-control/api` e implementada em `document/impl` (`DocumentPersonalNodeAwareness`, sibling de `DocumentRootNodeAwareness`), espelhando `RootNodeAwareness:31-34`. `document/impl` já depende de `access-control-api` e `identity-api` (pom).
- `identity` **não** depende de `document`/`access-control` — só publica `TenantMembershipActivated` (mesma disciplina de `TenantAdminAssigned:28-73`).
- **Ambiguidade a não propagar:** na decisão, "criador vira **dono + MANAGE da pasta**" — **não** gravar `owner_company_user_id` na pasta colaborativa criada na raiz. `owner ≠ NULL` faz `Folder.isPersonalFolder()` (`Folder.java:43-45`) verdadeiro → pasta **não-compartilhável** (contradiz "pode convidar membros/grupos"). O "dono" aqui é o MANAGE de `ensureCreatorManage` (`FolderServiceImpl.create:194`), já existente. Só a "Meus Documentos" leva `owner_company_user_id`.

---

> **Nota de integridade:** análise read-only; nenhum código, migration, config, SPEC ou frontend alterado. Único arquivo criado: este. Não commitado.
