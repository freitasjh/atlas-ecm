# Execution Backlog — `acl-member-root-personal`

**Data:** 2026-10-14 · **Deriva de:** `PLAN.md` (P2) · **Batches P0..P6** · Owners: `developer-engineer` (BE/FE), `qa-engineer` (QA)

## 1. Sprint Summary

| Batch | Tasks | Prioridade | Risco | Owner | Estado |
|---|---|---|---|---|---|
| P0 | BE-00 | P0 | Low | developer-engineer | Unchecked |
| P1 | BE-01,02,03,04,05,17,20 | P0 | High | developer-engineer | Unchecked |
| P2 | BE-06,07,08,09,10,11,13,14,15,16 | P0 | High | developer-engineer | Unchecked |
| P3 | BE-18,19 | P0 | Medium | developer-engineer | Unchecked |
| P4 | FE-01,02,03,04 | P0 | Medium | developer-engineer | Unchecked |
| P5 | QA-01,02,03,04 | P0 | High | qa-engineer | Unchecked |
| P6 | — | P0 | High | orchestrator | Unchecked |

## 2. Dependency Graph

```mermaid
graph TD
  BE00-->BE01; BE00-->BE02; BE01-->BE03; BE01-->BE04; BE02-->BE05; BE02-->BE17; BE03-->BE20
  BE02-->BE06; BE06-->BE07; BE07-->BE08; BE07-->BE09; BE09-->BE10; BE09-->BE11; BE10-->BE13
  BE08-->BE14; BE01-->BE15; BE14-->BE16; BE07-->BE18; BE18-->BE19; BE19-->FE01; FE01-->FE02
  FE02-->FE03; FE03-->FE04; FE04-->QA01; QA01-->QA02; QA02-->QA03; QA03-->QA04; QA04-->P6
```
Sem ciclos; sem órfãos. Critical path: BE-00→BE-02→BE-06→BE-07→BE-09→BE-18→FE-02→QA-03.

## 3. Task Backlog

### BE-00 — Preflight e baseline de suíte
- Layer: Test/Infra · Priority P0 · Risk Low · Deps: —
- TDD: rodar suíte ANTES (0 falhas) e registrar log. DoD: baseline verde versionado.
- BDD — Sucesso: suíte 0/0/0. Falha: N falhas ⇒ parar e saneamento. Borda: falha pré-existente ⇒ classificar P1/P2/P3.
- Microtasks: MT-00-01 `mvn clean install -Pintegration` baseline + log; MT-00-02 inventariar deps/flyway atual.

### BE-01 — M1: CHECK de `grant_origin` + `ROOT_BASELINE`
- Layer: Data (access-control/dbupdate) · P0 · High · Deps BE-00
- TDD: `GrantOriginCheckIT` (RED: insert `ROOT_BASELINE` rejeitado) → migration `V20261014001` (drop+add `chk_node_grant_origin`).
- BDD — Sucesso: `ROOT_BASELINE` admitido. Falha: valor fora do CHECK ⇒ 23514. Borda: migration sobre dado vivo sem violação.
- DoD: M1 aplica e reverte (compensação); IT nomeia o constraint.

### BE-02 — Resolver node-local (`ROOT_BASELINE` não propaga)
- Layer: Domain (access-control/impl) · P0 · **High** · Deps BE-00 — **pré-requisito #1**
- TDD: `NodePermissionResolverBaselineTest` (RED: membro lê filho) → filtrar `grant_origin=ROOT_BASELINE` em `maxFor` só quando `node.id==targetId`.
- BDD — Sucesso: membro lê a raiz; **não** lê o filho. Falha: sem filtro ⇒ filho 200 (RED). Borda: filho com grant próprio ⇒ 200 só pelo grant próprio.
- DoD: unit + IT (BE-05) verdes.

### BE-03 — Seeder escreve baseline
- Layer: Domain (access-control/impl) · P0 · High · Deps BE-01
- TDD: `RootGrantSeederBaselineTest` (RED) → `seedRootBaseline` (`ON CONFLICT DO NOTHING`, origem `ROOT_BASELINE`, nível WRITE).
- BDD — Sucesso: raiz ganha baseline. Falha: seeder sem admin não quebra (prosa §12.10). Borda: idempotente (2 chamadas = 1 linha).
- DoD: unit verde; sem N+1.

### BE-04 — M2: convergência do baseline (upsert)
- Layer: Data (access-control/dbupdate) · P0 · High · Deps BE-01
- TDD: `RootBaselineConvergenceIT` (RED) → migration `V20261014002` (upsert respeitando `uq_node_grant_everyone`; normaliza `EVERYONE MANUAL` legado → `ROOT_BASELINE` WRITE + log).
- BDD — Sucesso: todo tenant existente ganha baseline. Falha: linha duplicada ⇒ violação (upsert evita). Borda: replay = no-op.
- DoD: idempotente; idempotência provada.

### BE-04b — `RootWriteGuard.requireBaselinePreserved` (409)
- Layer: Domain (access-control/impl) · P0 · High · Deps BE-02
- TDD: `RootBaselinePreservedTest` (RED) → método + wire no `replaceAll` do nó-raiz (preserva grants de sistema; omissão ⇒ `ROOT_BASELINE_REQUIRED` 409).
- BDD — Sucesso: PUT na raiz sem baseline ⇒ 409. Falha: sem guard ⇒ baseline apagado (RED). Borda: PUT com baseline ⇒ preservado `ROOT_BASELINE`.
- DoD: IT nomeia o código; origem preservada.

### BE-17 — `EVERYONE` de cliente na raiz ⇒ 422
- Layer: Domain (access-control/impl) · P0 · High · Deps BE-02
- TDD: `RootEveryoneSystemOwnedTest` (RED) → 422 `ROOT_EVERYONE_IS_SYSTEM_OWNED` no `replaceAll`.
- BDD — Sucesso: PUT com `EVERYONE` na raiz ⇒ 422. Falha: sem guard ⇒ promovido a MANUAL propagante (RED). Borda: `EVERYONE` em nó não-raiz ⇒ comportamento atual.
- DoD: unit + IT.

### BE-05 — IT de propriedade (não-propagação)
- Layer: Test (bootstrap/it) · P0 · **High** · Deps BE-02
- TDD: `RootBaselineScopeIT` — membro: raiz 200, filho **não** lê. Assertiva: `AclGate.load(membro, FOLDER, filho)==null`.
- BDD — Sucesso: raiz 200 / filho 404. Falha: filho 200 (exposição). Borda: documento dentro de pasta ⇒ mesmo veredito.
- DoD: prova por mutação (remover filtro ⇒ RED).

### BE-20 — Quota + rate-limit na criação na raiz
- Layer: App (document/impl) · P0 · High · Deps BE-03
- TDD: `RootFolderQuotaTest`+`RootFolderRateLimitTest` (RED) → contadores `(company_id, created_by)`; 50/membro, 5.000/tenant; 30/min.
- BDD — Sucesso: cria até o limite. Falha: 51ª ⇒ 429 `ROOT_FOLDER_QUOTA_EXCEEDED`; 31ª/min ⇒ 429. Borda: rate-limit não bloqueia leitura.
- DoD: IT nos 2 sentidos.

### BE-06 — Evento `TenantMembershipActivated` (helper único, 6 caminhos)
- Layer: Domain (identity) · P0 · High · Deps BE-02
- TDD: `TenantMembershipActivatedPublisherTest` (RED) → helper único; wire em `createDirect`, `createDirectMember`, `accept`, `update`, `unblock`/`unblockGlobal`, `nominate`.
- BDD — Sucesso: membership ACTIVE publica 1 evento. Falha: caminho não publicado ⇒ membro sem pasta (RED). Borda: `@Transactional` (publica na tx do produtor).
- DoD: 6 caminhos cobertos; F-05 verificado (não há 7º).

### BE-07 — Porta `PersonalNodeAwareness` (walk-up)
- Layer: API (access-control/api) + impl (document/impl) · P0 · High · Deps BE-06
- TDD: `PersonalNodeAwarenessTest` (RED) → `isWithinPersonalArea(companyId,type,id)` (walk-up) + `ownerOf(...): Optional<UUID>`; impl `DocumentPersonalNodeAwareness`.
- BDD — Sucesso: subpasta e documento dentro do subtree ⇒ true. Falha: só a raiz da pasta pessoal ⇒ false (RED). Borda: nó fora ⇒ false.
- DoD: sem `access-control→document`; `Optional` (nunca null).

### BE-08 — Provisioner + listener (same-tx)
- Layer: Domain (document/impl) · P0 · High · Deps BE-07
- TDD: `PersonalFolderProvisionerTest`+`ProvisionListenerIT` (RED) → listener `Propagation.MANDATORY` idempotente (`processed_event`, chave `companyUserId`); cria pasta + grant dono (origem NULL).
- BDD — Sucesso: onboarding ⇒ 1 pasta + 1 grant. Falha: tx do produtor falha ⇒ rollback total. Borda: evento reentregue ⇒ no-op.
- DoD: zero usuário ACTIVE sem pasta.

### BE-09 — Veto no `replaceAll` (sujeito ≠ dono)
- Layer: Domain (access-control/impl) · P0 · High · Deps BE-07
- TDD: `PersonalNodeWriteGuardReplaceAllTest` (RED) → nó pessoal: sujeito ≠ dono ⇒ recusado (dono a terceiro ⇒ 403 `PERSONAL_FOLDER_NOT_SHAREABLE`; terceiro ⇒ **404** anti-oracle); auditoria com `event_action` aceito (SEC-04).
- BDD — Sucesso: dono lê área. Falha: dono concede a colega ⇒ 403. Borda: concessão ao próprio dono ⇒ 200.
- DoD: IT + IT de auditoria (não 500).

### BE-10 — Veto no `setInheritance` (422)
- Layer: Domain (access-control/impl) · P0 · High · Deps BE-09 — **(F-03)**
- TDD: `PersonalInheritanceVetoTest` (RED) → guard em `NodeGrantServiceImpl.setInheritance`; área pessoal `inherit=true` ⇒ 422 `PERSONAL_FOLDER_INHERITANCE_FORBIDDEN`.
- BDD — Sucesso: 422. Falha: sem guard ⇒ raiz propaga p/ dentro (RED). Borda: `inherit=false` mantém.
- DoD: IT prova que o baseline não entra na área pessoal.

### BE-11 — Veto em `deleteGrant`/`move`
- Layer: Domain (access-control/impl + document) · P0 · High · Deps BE-09
- TDD (RED) → remoção do MANAGE do dono ⇒ 409; `move` da pasta pessoal ⇒ 422 `PERSONAL_FOLDER_MOVE_FORBIDDEN`.
- BDD — Sucesso: recusa correta. Falha: 200 (RED). Borda: mover subpasta dentro da área ⇒ permitido? definir (default: negado).
- DoD: IT nos 2 sentidos.

### BE-13 — Imutabilidade da pasta pessoal (422)
- Layer: Domain (document) · P0 · High · Deps BE-10
- TDD (RED) → rename/delete da pasta pessoal ⇒ 422 `PERSONAL_FOLDER_IMMUTABLE`.
- BDD — Sucesso: 422. Falha: 200 (RED). Borda: subpastas do subtree ⇒ mutáveis (declarar).
- DoD: IT.

### BE-14 — M3: backfill "Meus Documentos"
- Layer: Data (document/dbupdate) · P0 · High · Deps BE-08
- TDD: `PersonalFolderBackfillIT` (RED) → `V20261014003` `INSERT ... WHERE NOT EXISTS` + grant dono (origem NULL) + convergência; fail-high nomeando empresa.
- BDD — Sucesso: membros ACTIVE existentes ganham pasta. Falha: erro nomeia a empresa e aborta. Borda: replay = no-op.
- DoD: idempotente; zero upgrade partido.

### BE-15 — M4: `chk_root_parent` (DROP+ADD)
- Layer: Data (document/dbupdate) · P0 · High · Deps BE-01 — **(F-01)**
- TDD: `RootParentConstraintIT` (RED) → `V20261014004` DO-block `pg_constraint` + `DROP CONSTRAINT IF EXISTS` + `ADD` com `(code='ROOT' AND parent_id IS NULL) OR (code<>'ROOT' AND parent_id IS NOT NULL)`; pré-check fail-high.
- BDD — Sucesso: hardening aplica. Falha: guard por existência pula ⇒ no-op (RED). Borda: dado violador ⇒ aborta nomeando o tenant.
- DoD: constraint presente com predicado novo (provado por `pg_constraint`).

### BE-16 — Gate de invariante (todo ACTIVE tem pasta)
- Layer: Test · P0 · High · Deps BE-14
- TDD: `ActiveMemberHasPersonalFolderGateIT` — falha nomeando empresa sem pasta (espelha `TenantRootProvisioningGateIT`).
- BDD — Sucesso: 0 vazantes. Falha: nomeia empresa. Borda: membro REMOVED/BLOCKED fora do gate.
- DoD: gate no CI (surefire).

### BE-18 — DTO de pasta: `personal`/`displayName`/`canManage`
- Layer: Web (document/web, access-control/web) · P0 · Medium · Deps BE-07
- TDD: `FolderResponseDtoTest` (RED) → adicionar os 3 campos; `personal` = walk-up (via `PersonalNodeAwareness`); `displayName`; `canManage` explícito.
- BDD — Sucesso: payload traz os 3. Falha: `canManage` ausente ⇒ UI assume true (bug). Borda: `personal` em subtree true.
- DoD: contrato estável; sem PII.

### BE-19 — Mapper + `displayName`
- Layer: Web (mapper) · P0 · Medium · Deps BE-18
- TDD: `FolderMapperTest` (RED) → `displayName` = "Meus Documentos" p/ pasta pessoal; nome físico = `displayName · companyUserId`.
- BDD — Sucesso: rótulo fixo. Falha: nome físico vaza na UI (RED). Borda: unicidade por `(company,parent)`.
- DoD: `uq_folders_company_parent_name` respeitado.

### FE-01 — Seção fixada "Meus Documentos" + header de seção
- Layer: Frontend · P0 · Medium · Deps BE-19 · Ref `UX-PARECER` REQ-B-01/02, REQ-A-02/03
- TDD: `BrowseView.spec.ts` (RED) → card pinned (FolderLock neutro + badge "Pessoal") + `drive.sections.company` + `drive.actions.createRootFolder`.
- BDD — Sucesso: card visível na home. Falha: sem `personal` ⇒ card não aparece (RED). Borda: 375 empilha.
- DoD: vitest + build 0; alvos ≥44px.

### FE-02 — Ocultar "Permissões" na área pessoal (subtree)
- Layer: Frontend · P0 · High · Deps FE-01 · Ref REQ-B-06
- TDD: `BrowseView.spec.ts` (RED) → gate `acl.canManage && !row.personal`; default `canManage=false` quando o campo vier false.
- BDD — Sucesso: sem "Permissões" no subtree. Falha: aparece (RED). Borda: pasta comum mantém "Permissões".
- DoD: vitest; vinculante.

### FE-03 — `AclPanel` bloqueado em nó pessoal
- Layer: Frontend · P0 · Medium · Deps FE-02 · Ref REQ-B-07/08, §5.4
- TDD: `AclPanel.spec.ts` (RED) → estado bloqueado (sem escrita; sem `GrantFormModal`); erro `acl.errors.personalNotShareable` + `orient` + "Voltar ao Drive".
- BDD — Sucesso: painel read-only. Falha: controles de escrita presentes (RED). Borda: 403 do backend exibe mensagem honesta.
- DoD: vitest + `errorRecovery` atualizado.

### FE-04 — i18n + copy
- Layer: Frontend · P0 · Medium · Deps FE-03 · Ref UX-PARECER §8, REQ-A-09
- TDD: `i18n.spec.ts` (RED) → ~20 chaves pt-BR + en-US (paridade); separar `drive.folderCreated` de `drive.uploaded`.
- BDD — Sucesso: paridade. Falha: chave faltando quebra spec. Borda: plural/underscore ok.
- DoD: 0 literal cru; paridade provada.

### QA-01 — Matriz SEC desta feature
- Layer: Test · P0 · High · Deps FE-04
- TDD: `SEC-MR-01..NN` (RED) — baseline não-propagação, subtree pessoal, veto, 422/409/429, anti-oracle.
- BDD — Sucesso: todas verdes com prova não-vácua. Falha: defeito pinado. Borda: tenant sem admin.
- DoD: matriz verde, 0 skip.

### QA-02 — IT multi-tenant completo
- Layer: Test · P0 · High · Deps QA-01
- TDD: `AclMemberRootPersonalIT` — 2 tenants; raiz/conteúdo/área pessoal/backfill.
- BDD — Sucesso. Falha. Borda: cross-tenant 404.
- DoD: IT verde; isolamento provado.

### QA-03 — H1 + H3 (browser real)
- Layer: Test · P0 · High · Deps QA-02
- TDD: suíte completa + Chrome DevTools (membro cria pasta na raiz; seção Meus Docs; "Permissões" ausente; console 0).
- BDD — Sucesso: 12 passos. Falha: console error ⇒ bloqueia. Borda: 375 + 1280.
- DoD: reload + screenshots; portas livres.

### QA-04 — Anti-fossilização + idempotência
- Layer: Test · P0 · High · Deps QA-03
- TDD: reescrever `EveryOneOptInIT:138-149` p/ **propriedade por nó**; replay M3/evento = no-op.
- BDD — Sucesso: propriedade. Falha: contagem global volta a fossilizar (RED). Borda: 2º tenant.
- DoD: suíte verde; regra anti-fossilização aplicada.

## 4. DoD Global
Build limpo · suíte 0/0/0 · todo RF com teste · IT multi-tenant · `code-reviewer` zero 🔴 · H1/H3 · Brain + `workflow-state` atualizados · processos encerrados.

## 5. Gates
`stop gate G0` (be-00) · `G1` (P1 A1: BE-05 verde + IT propriedade) · `G2` (P2 B1: BE-16 gate invariante) · `G3` (P3/P4) · `G4` (P5: QA-01..04) · `G5` (P6 verify+archive).
