# SPEC B — fechar o produtor: cascata `GLOBAL_BLOCK` + proveniência + batch

**Ciclo:** `acl-root-admin-carrier-invariant` · **Fase:** Planning → BugReview · **Data:** 2026-10-10
**Origem:** desenho do `architect` (registrado em `workflow-state.json` → `unificar_admin_ativo.arquitetura_camada_de_recovery` e `.reabertura_do_po`)
**Estado:** implementação entregue, review **DEVOLVIDO** (3 🔴). Este documento é o contrato que faltava — o review usou o resumo do estado e marcou onde a divergência dependia do texto.

## 1. Decisões de produto que este contrato codifica (não reabrir)

| # | Decisão | Efeito |
|---|---|---|
| D1 | `app_user.status <> ACTIVE` ⇒ **nenhuma** membership desse usuário pode estar `ACTIVE`, em nenhum tenant | a cascata toca **todas** as memberships, não só as de admin |
| D2 | A invariante é `I := \|AdminCarrier(c)\| ≥ 1` e **o admin é sempre um deles** | `blockGlobal` nunca é recusado; o tenant entra em blackout até a porta de recovery agir |
| D3 | Valor alvo é `SUSPENDED` — nunca `BLOCKED` (reservado ao tenant), nunca `REMOVED` (destrutivo) | reversível e não-destrutivo |
| D4 | A cascata escreve `GLOBAL_BLOCK` **só** em transição efetiva `ACTIVE → SUSPENDED`; já-`SUSPENDED` **não** é remarcada nem auditada | idempotência e proibição de fabricar proveniência |
| D5 | `unblockGlobal` restaura **só a conta**; nunca a membership | a elevação é caminho separado (porta de recovery) |
| D6 | Ausência/desconhecido de proveniência ⇒ **fail-closed** | `SUSPENDED` sem causa provada não é reinstalável |

## 2. Runs decorrentes de D1..D6

- **R1** A coluna `company_user.suspension_source` existe, com proveniência obrigatória quando `status = SUSPENDED`.
- **R2** **Choke point único**: toda escrita que produza `SUSPENDED` passa por um só lugar, e um segundo escritor **falha o build**.
- **R3** O CHECK do banco implementa a **conjuntiva** `status ↔ proveniência` — não apenas a restrição de valor.
- **R4** A cascata é atômica por chunk de empresa; cursor só avança sobre empresa commitada.
- **R5** O backfill é idempotente e resumível; replay é no-op.
- **R6** O backfill **não fabrica** proveniência: só transita `ACTIVE` cujo `app_user <> ACTIVE`.
- **R7** Auditoria identifica origem (`IDENTITY_GLOBAL_BLOCK`) e tenant; sem PII; `acted_by` nulo no backfill (sem ator inventado).
- **R8** O batch expõe **dry-run** com relatório lido antes do apply.

## 3. Requisitos negativos (caminhos que reintroduziriam o defeito)

| # | Proibido | Teste que prova |
|---|---|---|
| N1 | `SUSPENDED` com proveniência nula entrar no banco | `SuspensionProvenanceConstraintIT` — 23514 |
| N2 | `ACTIVE` (ou qualquer não-`SUSPENDED`) com proveniência preenchida | `SuspensionProvenanceConstraintIT` — 23514 |
| N3 | `setStatus(SUSPENDED)` fora do choke point | `SuspensionSourceChokePointTest` — build vermelho, com caso de auto-teste |
| N4 | `unblockGlobal` restaurando membership | `UserServiceImplCascadeTest` — `verifyNoInteractions` |
| N5 | Remarcar/auditar membership já `SUSPENDED` | `GlobalBlockCascadeIT` — replay no-op |
| N6 | Chunk que falha deixando a empresa meio-suspensa | IT de rollback (atenção A-4 — **pendente**) |

## 4. Débito herdado deste review

- **C-1** contagem da suíte: método declarado + log versionado (o número é auditável ou não é).
- **A-1** H3: harness com artefato de Network/Console quando o batch altera auth.
- **A-2** `occurred_at` deve ser `Instant` sobre `TIMESTAMPTZ` — o projeto já corrigiu isso no `b6_3` e o evento irmão usa `Instant`.

## 5. Fora de escopo

Controller da porta de recovery · UX · migração de convergência dos tenants já apagados · `RootAccessStateReaderImpl` · `RootWriteGuard` · escritores de `node_grant` · ADR-024 completo.
