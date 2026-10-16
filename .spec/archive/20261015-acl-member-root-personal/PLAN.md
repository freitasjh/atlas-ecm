# PLAN — `acl-member-root-personal`

**Data:** 2026-10-14 · **Deriva de:** `SPEC.md` (rev.3) · **Fase:** Planning (P2)
**Batches:** P0..P6 (7) · MVP = P0→P3 (backend A1+B1 fecha RF-01..RF-08)

## 1. Rastreabilidade RF → Tarefas

| RF | Tarefas | Camada |
|---|---|---|
| RF-01 raiz WRITE p/ todos | BE-01 (M1), BE-02 (resolver node-local), BE-03 (seeder baseline), BE-04 (M2 convergência) | access-control |
| RF-02 baseline não propaga | BE-02, BE-05 (IT propriedade) | access-control |
| RF-03 Meus Docs no onboarding (same-tx) | BE-06 (evento), BE-07 (porta), BE-08 (provisioner+listener) | identity + document |
| RF-04 exclusiva do dono (subtree) | BE-07 (walk-up), BE-09 (veto) | access-control + document |
| RF-05 veto server-side | BE-09 (replaceAll), BE-10 (setInheritance), BE-11 (deleteGrant/move) | access-control |
| RF-06 admin não acessa/concede | BE-09, BE-12 (IT) | access-control |
| RF-07 pasta pessoal imutável | BE-13 (immutability 422) | document |
| RF-08 backfill | BE-14 (M3), BE-15 (M4), BE-16 (gate invariante) | document |
| RF-09 rótulo fixo | FE-01 | frontend |
| RF-10 baseline imutável 409 | BE-04b (`RootWriteGuard.requireBaselinePreserved`), BE-17 (M-check origem) | access-control |
| RF-11 DTO personal/displayName/canManage | BE-18 (DTO), BE-19 (mapper) | document/web |
| RF-12 UI oculta "Permissões" + painel bloqueado | FE-02, FE-03 | frontend |

## 2. Constraint Mapping (Constraint → Enforcement → Failure Mode)

| Constraint | Enforcement | Failure Mode |
|---|---|---|
| Baseline da raiz não propaga (C1) | filtro `grant_origin=ROOT_BASELINE` node-local em `NodePermissionResolver.maxFor` + IT de propriedade | exposição total do conteúdo (SEC-01/B) |
| `EVERYONE` de cliente na raiz proibido (SEC-02) | 422 `ROOT_EVERYONE_IS_SYSTEM_OWNED` no `replaceAll` quando `resourceId==root && subject==EVERYONE && origin==MANUAL` | promoção do baseline a MANUAL propagante |
| Baseline imutável (RF-10) | `replaceAll` preserva grants de sistema + `RootWriteGuard.requireBaselinePreserved` (409) | admin apaga o baseline → membro perde a raiz |
| Área pessoal exclusiva (C3) | `PersonalNodeAwareness.isWithinPersonalArea` (walk-up) + veto em `replaceAll`/`setInheritance`/`deleteGrant`/`move` | vazamento da área privada |
| Veto auditável (SEC-04) | `event_action` aceito pelo CHECK por tipo de sujeito | 500 mascara 403 |
| Pasta pessoal imutável (RF-07) | 422 `PERSONAL_FOLDER_IMMUTABLE`/`_MOVE_FORBIDDEN`/`_INHERITANCE_FORBIDDEN` | usuário destrói/move a própria área |
| Backfill idempotente (RF-08) | M3 `INSERT ... WHERE NOT EXISTS` + convergência | pasta duplicada / membro sem pasta |
| Quota/rate-limit na raiz (SEC-07) | contadores `(company_id, created_by)` em `FolderServiceImpl.create` → 429 | degradação do tenant (A04/API4) |
| Sem propagação por `inherit=true` (F-03) | guard em `NodeGrantServiceImpl.setInheritance` | raiz propaga para dentro da área pessoal |

## 3. Batches

| Batch | Escopo | Tasks | Deps |
|---|---|---|---|
| **P0** | Preflight + baseline de suíte (0 falhas antes) | BE-00 | — |
| **P1** | A1: M1, resolver node-local, seeder, M2, guards 422/409, quota | BE-01..BE-05, BE-17, BE-20 | P0 |
| **P2** | B1 domínio: evento (identity), porta, provisioner+listener, veto (4 pontos), immutability, M3, M4 | BE-06..BE-16 | P1 |
| **P3** | Contratos web: DTO/mapper `personal`/`displayName`/`canManage` | BE-18, BE-19 | P2 |
| **P4** | Frontend: seção fixada, ocultar "Permissões", painel bloqueado, i18n, copy | FE-01..FE-04 | P3 |
| **P5** | Testes/harness: SEC matrix, IT multi-tenant, H1/H3, anti-fossilização | QA-01..QA-04 | P4 |
| **P6** | Verify + Archive prep | — | P5 |

## 4. Execution Graph (PLAN)

```mermaid
graph TD
  BE00[P0 BE-00 preflight] --> BE01[P1 M1 CHECK origem]
  BE00 --> BE02[P1 resolver node-local]
  BE01 --> BE03[P1 seeder baseline]
  BE01 --> BE04[P1 M2 convergencia]
  BE02 --> BE05[P1 IT propriedade]
  BE02 --> BE17[P1 RootWriteGuard 409]
  BE03 --> BE20[P1 quota/rate-limit]
  BE02 --> BE06[P2 evento membership]
  BE06 --> BE07[P2 porta PersonalNodeAwareness]
  BE07 --> BE08[P2 provisioner+listener]
  BE07 --> BE09[P2 veto replaceAll]
  BE09 --> BE10[P2 veto setInheritance]
  BE09 --> BE11[P2 veto deleteGrant/move]
  BE10 --> BE13[P2 immutability 422]
  BE08 --> BE14[P2 M3 backfill]
  BE01 --> BE15[P2 M4 chk_root_parent]
  BE14 --> BE16[P2 gate invariante]
  BE07 --> BE18[P3 DTO]
  BE18 --> BE19[P3 mapper]
  BE19 --> FE01[P4 secao fixada]
  FE01 --> FE02[P4 ocultar Permissoes]
  FE02 --> FE03[P4 painel bloqueado]
  FE03 --> FE04[P4 i18n]
  FE04 --> QA01[P5 SEC matrix]
  QA01 --> QA02[P5 IT multi-tenant]
  QA02 --> QA03[P5 H1/H3]
  QA03 --> QA04[P5 anti-fossilizacao]
  QA04 --> P6[P6 verify+archive]
```

- **Critical path:** BE-00 → BE-02 → BE-06 → BE-07 → BE-09 → BE-18 → FE-02 → QA-03.
- **Parallel:** P1 (BE-01∥BE-02∥BE-17) e P2 (BE-10∥BE-11∥BE-13).
- **Orphans:** nenhum; todos terminam em P6.

## 5. Event Lifecycle — `TenantMembershipActivated`
| Etapa | Task | Nota |
|---|---|---|
| Producer | **BE-06** | helper único em `identity` (6 caminhos) |
| Outbox | N/A justificado | evento **in-process** `@EventListener` (padrão `TenantAdminAssigned`); broker (RabbitMQ) fora do escopo desta feature |
| Broker | N/A justificado | idem |
| Consumer | **BE-08** | listener `document/impl` `Propagation.MANDATORY` + idempotência `processed_event` (chave `companyUserId`) |

## 6. Testing Tasks (mandatórias)
- **IT multi-tenant (BE-05, BE-12, QA-02):** raiz 200/201 membro; conteúdo **não** propaga; área pessoal: dono lê, terceiro 404, grupo negado; isolamento entre 2 tenants.
- **Failure mode (BE-13, BE-11, QA-01):** rename/delete/move/inheritance na área pessoal ⇒ 422; quota ⇒ 429; baseline omitido ⇒ 409; `EVERYONE` cliente na raiz ⇒ 422.
- **Idempotência (BE-14, BE-08, QA-04):** M3 replay no-op; evento reentregue no-op; `EveryOneOptInIT` reescrita (propriedade por nó, não contagem global).

## 7. Plan-gate self-check
Traceability 1:1 ✅ · Constraint mapping ✅ · Infra-first ✅ (P0/P1 antes de domínio) · Execution graph ✅ · Critical path ✅ · Event lifecycle (com N/A justificado) ✅ · IT multi-tenant ✅ · Failure mode ✅ · Idempotência ✅.
