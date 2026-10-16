# SPEC — `acl-member-root-personal`

**Data:** 2026-10-14 · **Fase:** Planning (P1) · **Tipo:** Feature fullstack (backend + frontend)
**Fonte dos insumos:** `.spec/analysis/acl-permissions/{REPORT,ARCHITECT-IMPACT,ARCHITECT-SPEC-INPUT,PRODUCT-REQS}.md` · `.spec/frontend/acl-member-root-personal/UX-PARECER.md`

## 1. Objetivo e Escopo

**Objetivo:** (A1) a raiz de documentos da empresa passa a ser **legível e criável (WRITE) por todos os membros**, sem expor o conteúdo; (B1) criar usuário **provisiona a pasta pessoal "Meus Documentos"** — exclusiva do dono, não-compartilhável.

**1.1 Dentro do escopo**
- A1: `EVERYONE` nível WRITE na raiz, escopado ao nó-alvo (`ROOT_BASELINE`), não-propagante; MANAGE da raiz inalterado (só admin); reconciliação das 2 SPECs e do `EveryOneOptInIT`.
- B1: provisionamento transacional da pasta pessoal no onboarding; `owner_company_user_id`; veto server-side (usuário≠dono negado; grupo/EVERYONE negados); backfill; imutabilidade (rename/delete/move da pasta pessoal negados).
- Frontend: seção fixada "Meus Documentos", ocultar "Permissões" na área pessoal, cabeçalho de seção da raiz; interfaces de DTO (`personal`,`displayName`,`canManage`).

**1.2 Fora do escopo**
Raiz implícita/virtual (A3) · árvore física em disco / `ContentStorage` com `folderId` · controller do recovery port · SMTP real · `BaseDataTable`/UX-B83-P1-01 · dedup de conteúdo.

## 2. Limites e Ownership

| Módulo | Owner nesta feature | Não pode |
|---|---|---|
| `access-control/api` | porta **`PersonalNodeAwareness`** (contrato; `companyUserId` dono ou vazio) | importar `document/impl` |
| `access-control/impl` | `NodePermissionResolver` (baseline node-local), veto em `PermissionApplicationServiceImpl.replaceAll`, `RootGrantSeederImpl` (baseline raiz) | alterar DDL de `folders` |
| `document/api` | contratos Folder (`ownerCompanyUserId`, `displayName`, `personal`) | regra ACL em controller |
| `document/impl` | `DocumentPersonalNodeAwareness` (impl da porta), provisioner da pasta pessoal, listener do evento, `owner_company_user_id` | acoplar `access-control/impl` |
| `document/dbupdate` | migrations de `folders` (backfill pastas + `chk_root_parent`) | migration de `node_grant` |
| `access-control/dbupdate` | migrations de `node_grant` (CHECK origem + convergência baseline) | migration de `folders` |
| `identity/impl` | evento de ativação de membership (generalização do helper) | escrita de pasta |
| `identity/api` | contrato do evento `TenantMembershipActivated` | — |

Toda query de ACL inclui `company_id`. `resource_id` permanece lógico.

## 3. Decisões e ADRs

### ADR-024 — Baseline de raiz legível/criável por todos (exceção nominal escopada)
**Decisão:** a raiz recebe um grant `EVERYONE` de nível **WRITE (2)** com `grant_origin='ROOT_BASELINE'`, avaliado **apenas quando o nó avaliado é o próprio alvo** — não entra no fold de ancestrais. Nível ≤ WRITE; **nunca** DELETE/MANAGE.
**Consequências:** membro lê/navega a raiz e cria pasta nela; o **conteúdo não herda** o baseline (READ de conteúdo continua por grant explícito); MANAGE da raiz permanece só admin; `RootAccessStateReader` intacto (filtra `subject_everyone=FALSE`) ⇒ invariante "admin ativo ⇒ raiz utilizável" preservada. **Baseline imutável:** removê-lo/rebaixá-lo ⇒ **409** (R-02).
**Reconciliação:** supersede a leitura literal de `access-control/SPEC.md:232,663,720,794` (que descrevia `EVERYONE→READ` propagante). `EveryOneOptInIT` deixa de assertar **contagem global** e passa a assertar **propriedade por nó** (`root` + `EVERYONE` + origem `ROOT_BASELINE`). **Regra anti-fossilização:** teste de ACL asserta propriedade, nunca contagem global.

### ADR-022 rev.3 — "Meus Documentos" (owner + provisão + veto)
**Decisão:** "Meus Documentos" é pasta materializada por usuário, `owner_company_user_id` preenchido, `inherit=false`; `shareable=false` = **predicado derivado** (`owner_company_user_id IS NOT NULL`), sem coluna nova. **Provisionada na mesma transação do onboarding** (nunca lazy). **Veto server-side:** nenhum grant cujo sujeito ≠ dono é aceito (cobre usuário e grupo; `EVERYONE` negado). Pasta imutável (rename/delete/move ⇒ recusa).
**Fronteira:** a noção de "dono" é exposta a `access-control` por **porta invertida** `PersonalNodeAwareness` (`access-control/api`), implementada em `document/impl` — precedente `RootNodeAwareness`/`DocumentRootNodeAwareness`. Zero dependência `access-control → document`.

### ADR-025 — DTO de pasta expõe `personal`/`displayName`/`canManage`
`access-control`/`document` web: DTO de pasta (listagem/tree/por-id) expõe `personal: boolean` (**walk-upp**: `true` se o nó é a pasta pessoal **ou** descendente dela — ver §12.1; **não** é `owner_company_user_id IS NOT NULL` no nó), `displayName: string` (API resolve "Meus Documentos"; físico pode variar) e `canManage: boolean` **explícito**. O frontend **não** assume `canManage=true` na ausência.

## 4. Regras Canônicas
- **C1 — Baseline node-local.** O grant `ROOT_BASELINE` só se aplica quando `node.id == chain.targetId()`. Não participa do `max()` de ancestrais. (WRITE na raiz não concede WRITE em filhos.)
- **C2 — MANAGE da raiz é só de admin.** Baseline nunca MANAGE/DELETE. Invariante "admin ativo ⇒ raiz utilizável" intacta.
- **C3 — Área pessoal é exclusiva do dono.** `personal=true` ⇒ READ/WRITE exclusivos do `company_user` dono; grupos e `EVERYONE` **negados**; herança de cima **não** entra (`inherit=false`).
- **C4 — Veto server-side.** Em `replaceAll` de nó pessoal, sujeito ≠ dono ⇒ recusa (não-dono ⇒ **404** anti-oracle; dono tentando conceder a terceiro ⇒ **403** `PERSONAL_FOLDER_NOT_SHAREABLE`).
- **C5 — Imutabilidade.** `PERSONAL_FOLDER_IMMUTABLE` (rename/delete) e `PERSONAL_FOLDER_MOVE_FORBIDDEN` (move) na pasta pessoal; baseline da raiz imutável (409).
- **C6 — Anti-oracle.** Ausência/cross-tenant continuam **404** genérico e byte-idêntico.
- **C7 — Criação na raiz.** `POST /internal/folders` com `parentId=null` (raiz) ⇒ **201** para membro com WRITE na raiz; criador recebe MANAGE da pasta criada. Raiz continua oculta na projeção.

## 5. Dados, Migrations e Rollback

| # | Módulo | Versão | Conteúdo |
|---|---|---|---|
| M1 | access-control | `V20261014001` | CHECK de `grant_origin` recebe `ROOT_BASELINE` (drop+add do CHECK nomeado; nunca editar aplicada) |
| M2 | access-control | `V20261014002` | **convergência** do baseline da raiz: **upsert** de `EVERYONE`/WRITE/`ROOT_BASELINE` por tenant (respeita `uq_node_grant_everyone`); idempotente |
| M3 | document | `V20261014003` | **backfill** de "Meus Documentos" para `company_user` ACTIVE sem pasta pessoal + grant do dono + convergência |
| M4 | document | `V20261014004` | `chk_root_parent` (secundária): pasta com `owner` só pode ter `parent_id` nulo ou dentro do subtree do dono |

Ordem **M1→M2→M3→M4**. Rollback: M4/M3 são dados (reversão por compensação aprovada); M1/M2 alinhados ao padrão de reversão existente (`V20260924004`). Nunca editar migration aplicada.

## 6. Contratos de API

**Sem endpoints novos.** Mudanças:
| Endpoint | Antes | Depois |
|---|---|---|
| `GET /internal/folders/{rootId}` | 404 (membro) | **200** (baseline raiz) |
| `GET /internal/folders` (filter) | 200 vazio | **200** com o 1º nível (conteúdo por grant) |
| `POST /internal/folders` (`parentId=null`) | 404 | **201** (criador = MANAGE) |
| `PUT /internal/folders/{personalId}/permissions` | — | **403** `PERSONAL_FOLDER_NOT_SHAREABLE` (dono) / **404** (terceiro) |
| `PUT .../permissions/inheritance` (pessoal) | — | **422** |
| `PATCH/PUT/DELETE` (rename/delete) de pasta pessoal | — | **422** `PERSONAL_FOLDER_IMMUTABLE` |
| `PUT` move de pasta pessoal | — | **422** `PERSONAL_FOLDER_MOVE_FORBIDDEN` |
| remover MANAGE do dono da pasta pessoal | 409 | **409** (existente) |

DTO de pasta ganha `personal`, `displayName`, `canManage` (ADR-025).

## 7. UX — VINCULANTE (`UX-PARECER.md`)
Seção fixada "Meus Documentos" (pinned-only) · cabeçalho `drive.sections.company` · CTA `drive.actions.createRootFolder` · **"Permissões" oculto na área pessoal** (gate por `personal`, não `canManage`) · `AclPanel` em estado bloqueado em nó pessoal · banner pessoal `role="note"` · ~20 chaves i18n pt-BR + en-US · alvos ≥44px · 375/1280. **Cor de ação (âmbar) nunca marca a área pessoal** (`FolderLock` neutro).

## 8. Requisitos Funcionais (RF) e Não-Funcionais (RNF)

| RF | Descrição | Prioridade |
|---|---|---|
| RF-01 | Todo membro lê/navega a raiz e **cria pasta** nela (WRITE); MANAGE só admin | MUST |
| RF-02 | O baseline da raiz **não** concede acesso ao **conteúdo** (C1) | MUST |
| RF-03 | Criar usuário **provisiona** "Meus Documentos" na **mesma transação** (nunca lazy) | MUST |
| RF-04 | "Meus Documentos" é **exclusiva do dono (usuário)**; grupos e `EVERYONE` negados | MUST |
| RF-05 | **Veto server-side**: grant a sujeito ≠ dono negado (usuário e grupo) | MUST |
| RF-06 | Admin **não** acessa/concede na área pessoal alheia | MUST |
| RF-07 | Pasta pessoal **imutável** (rename/delete/move negados) | MUST |
| RF-08 | **Backfill** de usuários/empresas existentes; falha alto nomeando a empresa | MUST |
| RF-09 | Rótulo **fixo** "Meus Documentos" (RF-09 UX) | SHOULD |
| RF-10 | Baseline da raiz **imutável** (removê-lo ⇒ 409) | SHOULD |
| RF-11 | DTO de pasta expõe `personal`/`displayName`/`canManage` | MUST |
| RF-12 | UI: "Permissões" oculto na área pessoal + painel bloqueado | MUST |

| RNF | Critério |
|---|---|
| RNF-01 | Anti-oracle: 403/404 byte-idênticos e genéricos |
| RNF-02 | Baseline node-local sem N+1 (fold único) |
| RNF-03 | Provisionamento transacional (zero pasta órfã / zero usuário sem pasta) |
| RNF-04 | Migrations idempotentes e reversíveis por compensação |
| RNF-05 | i18n pt-BR/en-US com paridade |

## 9. Testes e Harness
- **Unit:** `NodePermissionResolver` (baseline só no alvo; não propaga), `PersonalNodeAwareness`, provisioner, veto.
- **IT:** `GlobalRowScopeIT`-style — raiz 200/201 para membro; conteúdo **não** exposto (A1/B); área pessoal: exclusão do dono, 403 do dono ao conceder, 404 de terceiro; backfill idempotente; imutabilidade 422; **gate "todo `company_user` ACTIVE tem pasta pessoal"**.
- **Anti-fossilização (obrigatório):** reescrever `EveryOneOptInIT:138-149` para assertar **propriedade por nó** (`root`+`EVERYONE`+`ROOT_BASELINE`), nunca contagem global.
- **H3 (browser real):** criar pasta na raiz como membro; seção "Meus Documentos"; "Permissões" ausente na área pessoal; console 0.

## 10. Delta Specs

| Documento | Delta |
|---|---|
| `.spec/backend/access-control/SPEC.md` | anotar supersessão de `:232,663,720,794` por **ADR-024** (baseline node-local, não-propagante) |
| `.spec/backend/document/ADR-022-...md` | aplicar **rev.3** (owner + provisão + veto + imutabilidade) |
| `.spec/backend/document/SPEC-022-...md` | marcar L2/L3 como **entregues** por esta feature |
| `.agents/rules/backend-coding-standards.md` | porta invertida `PersonalNodeAwareness`; baseline node-local |
| `.agents/rules/db-migration-flyway.md` | M1–M4, upsert por `uq_node_grant_everyone`, `chk_root_parent` |
| `.doc/arquitetura-backend.md` | delta ADR-024/ADR-022 rev.3 |
| `AGENTS.md` | invariante "raiz legível/criável por membro; área pessoal exclusiva do dono" |

## 11. Gates desta SPEC
| Critério | Evidência | Resultado |
|---|---|---|
| ADRs | ADR-024 + ADR-022 rev.3 + ADR-025 | PASS |
| Conflito reconciliado | supersessão documentada + IT anti-fossilização | PASS |
| DDD modular | porta invertida sem `access-control→document` | PASS |
| Segurança/IAM | anti-oracle; veto; exclusividade do dono | PASS |
| Migrations | M1–M4 com ordem e idempotência | **PASS condicionado a §13 (F-01)** |
| Testes | unit + IT + gate de invariante + H3 | PASS |

**Spec-gate (a validar por `spec-review` + `security-review`).**

---

## 12. Correções do P1 review (rev.2 — 2026-10-14)

> Fonte: `spec-review` (veredito **fail**, 77%, 1🔴 G1 + 10🟠) e `security-review` (🔴 **FAIL**, 1🔴 SEC-01 + 7🟠). Correções aplicadas abaixo; cada decisão nova está **declarada** (o revisor recomendou a forma; adotei-a).

### 12.1 🔴 G1 / SEC-03 — semântica de `personal` no SUBTREE (não por nó)
**Corrige C3/C4/ADR-022.** `personal` **não** é `owner_company_user_id IS NOT NULL` no nó — é **walk-up**:
> `isPersonal(companyId, type, resourceId) := existe caminho materializado (subindo por `parent_id`, ou pela cadeia de ancestrais do documento) cujo nó é uma pasta com `owner_company_user_id IS NOT NULL`; inclui a própria pasta pessoal.`

- **A porta `PersonalNodeAwareness`** (`access-control/api`) expõe `isWithinPersonalArea(companyId, type, resourceId): boolean` (walk-up) **e** `ownerOf(...) : Optional<UUID>` (dono da área, quando dentro dela). `Optional`, nunca `null`/vazio ambíguo (resolve G14).
- **Veto C4** vale para **qualquer nó** no subtree pessoal (pasta **e documento**): sujeito ≠ dono ⇒ recusado. Logo, o dono **não** compartilha subpasta nem documento da área pessoal.
- **UI (REQ-B-06)** aplica o flag `personal` devolvido pela API (walk-up) — "Permissões" oculto em **todo** o subtree.
- **IT obrigatório:** subpasta de "Meus Documentos" e **documento** dentro dela ⇒ `personal=true`; `PUT` concedendo a terceiro ⇒ recusado.

### 12.2 🔴 SEC-01 — integridade da origem `ROOT_BASELINE` no write path
**Corrige ADR-024/C1.** A não-propagação é decidida por `grant_origin`, e `newGrant` (`PermissionApplicationServiceImpl.java:627`) grava sempre `MANUAL` ⇒ um `PUT` na raiz que inclua o `EVERYONE` **promove o baseline a `MANUAL` propagante**. Correções (todas):
1. **`EVERYONE` de cliente (origem `MANUAL`) na raiz é PROIBIDO** — o `EVERYONE` da raiz é **system-owned**. `PUT /internal/folders/{rootId}/permissions` com sujeito `EVERYONE` ⇒ **422 `ROOT_EVERYONE_IS_SYSTEM_OWNED`** (fecha SEC-02). O baseline só existe por M2/seeder.
2. **`replaceAll` no nó-raiz preserva grants de origem de sistema** (não os inclui no delete+insert) — baseline imutável.
3. **Remover/rebaixar o baseline ⇒ 409 `ROOT_BASELINE_REQUIRED`** (RF-10), via método novo em `RootWriteGuard`.
4. **IT de propriedade obrigatório:** após `PUT` na raiz, `AclGate.load(membro, FOLDER, filho)` == `null` (não propaga) **e** o baseline continua `ROOT_BASELINE`.

### 12.3 🟠 SEC-04 — auditoria da recusa do veto (não mascarar 403 com 500)
A recusa "sujeito ≠ dono" grava `REJECTED` com `event_action` **aceito** pelo CHECK `chk_acl_audit_event_subject_action` por tipo de sujeito (`GRANT_ADDED` p/ USER/GROUP; `EVERYONE_EXPOSE`/`EVERYONE_REVOKE` p/ EVERYONE). **IT:** a recusa responde **403**, não 500.

### 12.4 🟠 G2 / SEC-05 — M4 corrigida (row-local, alinhada ao insumo)
M4 = **`chk_root_parent`: `(code='ROOT' AND parent_id IS NULL) OR (code<>'ROOT' AND parent_id IS NOT NULL)`** — fecha o buraco "segunda raiz" (C-4/INV-19). **Não** expressar "subtree do dono" (não é row-local). **Pré-check fail-high** nomeando o tenant antes do `ADD CONSTRAINT`; `ADD CONSTRAINT` guardado por `IF NOT EXISTS` (idempotente — resolve G7).

### 12.5 🟠 SEC-06 / G7 — M3: idempotência e origem do grant do dono
- **Origem do grant do dono = `NULL`** (NULL = escrito por runtime), consistente com `ensureCreatorManage` (`NodeGrantServiceImpl:211-220`) — **não** usar `PERSONAL_FOLDER_SEEDER` (M1 não o admitiria). Alinhado entre backfill, runtime e convergência.
- M3 idempotente: `INSERT ... WHERE NOT EXISTS (pasta pessoal do membership)` + convergência posterior (espelha `V20260927001`).

### 12.6 🟠 SEC-07 — consumo de recursos na raiz colaborativa
`POST /internal/folders` com `parentId=null`:
- **Quota:** máx **50 pastas de 1º nível por membro** (tenant-wide **5.000/somando membros**); exceder ⇒ **429** `ROOT_FOLDER_QUOTA_EXCEEDED`.
- **Rate-limit:** janela fixa **30 criações/min por `company_user`** ⇒ **429** `RATE_LIMIT_EXCEEDED`. **RECONCILIADO no Lote 3:** implementação usa janela **in-process** (`RootFolderCreationGuard`, shape de `identity.RateLimiter`/`registration`), **não** Redis — `document` não tem runtime Redis. **Consequência declarada:** em multi-instância o teto efetivo é `30 × N/min` (a quota 50/5.000 é DB-backed e permanece correta). Migrar para Redis quando `document` tiver runtime Redis.
- **Ponto de enforcement:** `FolderServiceImpl.create` (antes do insert, dentro da transação), contadores por `(company_id, created_by)`.
- **IT:** quota e rate-limit nos dois sentidos (admite até o limite; recusa acima).

### 12.7 🟠 G5/G6 — Event Registry + 6 produtores
**Evento `TenantMembershipActivated(companyId, companyUserId, by)`** (identity), publicado por **um helper único** acionado pelos **6** caminhos que produzem membership ACTIVE: `createDirect`, `createDirectMember`, `accept`, `update` (promoção), `unblock`/`unblockGlobal`, `TenantAdminRecoveryServiceImpl.nominate`. Consumidor: `document/impl` (listener `Propagation.MANDATORY`, idempotente por `processed_event`, chave = `companyUserId`) → `PersonalFolderProvisioner` (pré-condição: raiz existe). **Consequência:** nenhum membro reativado nasce sem pasta (INV-B1-3).

### 12.8 🟠 G4 — contrato do baseline imutável (RECONCILIADO no code-review P1)
**Decisão (revisa o texto anterior):** o baseline é **preservado silenciosamente** nos `PUT` da raiz (o grant de origem de sistema **não** entra no delete+insert) ⇒ **200**, baseline intacto. O **409 `ROOT_BASELINE_REQUIRED`** aplica-se à **remoção explícita** (`DELETE .../permissions/{grantId}` do baseline) via `RootWriteGuard.requireBaselineNotRemoved`. **Remover o parâmetro morto `wouldDropBaseline`** da implementação (não deixar promessa de 409 que não existe).

### 12.9 🟠 G3/G8/G9/G10/G11
- **G3** — código do 422 de inheritance = `PERSONAL_FOLDER_INHERITANCE_FORBIDDEN` + chave i18n `folders.errors.PERSONAL_FOLDER_INHERITANCE_FORBIDDEN`.
- **G8** — nome físico da pasta pessoal = **único por `(company, parent=raiz)`**; derivação: `name = displayName + ' · ' + companyUserId` (respeita `uq_folders_company_parent_name`); a UI/API sempre exibem `displayName` = "Meus Documentos".
- **G9** — `@HasPermission`/JWT: **N/A** (nenhum endpoint novo; todos os existentes mantêm o guard). Declarado.
- **G10** — M2 converte `EVERYONE MANUAL` legado da raiz em baseline e **rebaixa nível para WRITE**; **logar** a normalização (mudança em dado vivo, declarada).
- **G11** — §11 deixa de auto-declarar "Migrations PASS"; passa a **"PASS condicionado às correções §12"**.

### 12.10 Risco residual declarado (SEC-08/SEC-09/SEC-10/SEC-11)
`seedRootBaseline` no `RootGrantSeederImpl` só roda quando há admin (throw em `:48-51` antes) — baseline em tenant sem admin vem de M2/provisioner, não do seeder (prosa ajustada). Readiness (503) permanece por tenant (Q-1 descartada). Oráculo 403/404 pré-existente; `ensureCreatorManage` sem proveniência (débitos declarados).

### 12.11 Veredito pós-correção
Corrigidos: 1🔴 G1↔SEC-03 · 1🔴 SEC-01 · 🟠 SEC-02/04/05/06/07 · 🟠 G2/G3/G4/G5/G6/G7/G8/G9/G10/G11. **Pendente: re-review** (`spec-review` + `security-review`) para confirmar zero 🔴.


## 13. Correções do re-review (rev.3 — 2026-10-14)

> Fonte: `spec-review` rev.2 (pass-com-ressalvas 90%, F-1/F-2) e `security re-review` (PASS, F-01..F-06). Correções abaixo.

### 13.1 🟠 F-01 / SEC-05 — M4 por **DROP+ADD** (o nome já existe)
`chk_root_parent` **já existe** (`V20260910005__create_folders.sql:23`, predicado frouxo `... OR code='CUSTOM'`). PostgreSQL **não** suporta `ADD CONSTRAINT IF NOT EXISTS` para CHECK. Forma correta (padrão do repo, `V20260924001:10-23`):
```sql
DO $$ BEGIN
  IF EXISTS (SELECT 1 FROM pg_constraint WHERE conname='chk_root_parent') THEN
    ALTER TABLE folders DROP CONSTRAINT chk_root_parent;
  END IF;
END $$;
ALTER TABLE folders ADD CONSTRAINT chk_root_parent
  CHECK ((code='ROOT' AND parent_id IS NULL) OR (code<>'ROOT' AND parent_id IS NOT NULL));
```
Pré-check fail-high nomeando o tenant antes do `ADD`. Sem o DROP+ADD, a guarda por existência **pula** e a hardening vira no-op (INV-19 não fecha).

### 13.2 🟠 F-03 — ponto de veto do 422 de inheritance nomeado
`PUT .../permissions/inheritance` **não** passa por `replaceAll` — vai por `PermissionEndpointSupport.setInheritance` → `NodeGrantServiceImpl.setInheritance` (`:130-170`). **Declarar `NodeGrantServiceImpl.setInheritance` como ponto de veto** da área pessoal (guard `PersonalNodeWriteGuard`): setar `inherit=true` na pasta pessoal ⇒ **422 `PERSONAL_FOLDER_INHERITANCE_FORBIDDEN`**. **IT:** dono tenta `inherit=true` na pasta pessoal ⇒ 422; e a raiz **não** passa a propagar para dentro dela. Atualiza a tabela de ownership §2 (linha `access-control/impl`).

### 13.3 🟠 F-02 — `personal` = **walk-up** (ADR-025 e UX-PARECER alinhados)
`personal` é **walk-up** (§12.1). O `UX-PARECER.md` (REQ-B-06/B-03) descrevia a forma node-local — a UI **deve** usar o flag `personal` **devolvido pela API** (walk-up), ocultando "Permissões" em **todo** o subtree (subpastas **e** documentos), não só na raiz da pasta pessoal.

### 13.4 🟠 Pré-requisito #1 — filtro `ROOT_BASELINE` node-local no resolver
`NodePermissionResolver.maxFor` (`:82-105`) **hoje ignora `grant_origin`**; `AclChainBuilder` faz a raiz fechada participar do fold de ancestrais. **Sem** o filtro node-local, o baseline `EVERYONE` WRITE da raiz **propaga** (exposição B). É o **pré-requisito #1 de implementação** — a mudança está no escopo §2 (`NodePermissionResolver`).

### 13.5 🟡 F-04/F-05/F-06 — virar tasks de verificação no PLAN
- **F-05:** verificar que **não há 7º caminho** de ativação de membership (seed de migração/registration) que deixe membro ACTIVE sem pasta (INV-B1-3).
- **F-06:** tenant **criado após M2** depende do provisioner de runtime — verificar que ele semeia `ROOT_BASELINE` (senão membro não lê a raiz; fail-closed, disponibilidade).
- **F-04:** quota/rate-limit (§12.6) cobertos por IT.

### 13.6 Contratos §6 — completar
Adicionar à tabela §6: `PUT .../permissions/inheritance` (área pessoal) ⇒ **422 `PERSONAL_FOLDER_INHERITANCE_FORBIDDEN`**; subtree pessoal (subpasta/documento) ⇒ `PUT` a terceiro ⇒ **404** anti-oracle (não-dono). *(`.spec/frontend/.../UX-PARECER.md` §13.3 deve ser lido conjunto.)*

### 13.7 Veredito pós-rev.3
🔴 G1/SEC-01 fechados (rev.2). 🟠 F-01/F-02/F-03 endereçados aqui; F-04/F-05/F-06 como tasks de verificação no PLAN. **Gate P1 satifeito (zero 🔴).**
