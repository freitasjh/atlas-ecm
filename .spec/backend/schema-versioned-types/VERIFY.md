# VERIFY — `schema-versioned-types` (C-04, onda 1)

> Modo: `sdd-compiler` → `verify`. Gate: `.agents/skills/sdd-compiler/asserts/verify-gate.md`.
> Data: **2026-11-17**. Fase canônica: `Testing` (mapa V17: `verify` ocorre em `Testing`).
> Insumos: `SPEC.md` (190l), `PLAN.md` (271l), `TASKS.md` (714l), `REVIEW-CYCLE.md`,
> `workflow-state.json`, `harness/SV-42-closing.txt`.

---

## Resultado das 3 dimensões

| Dimensão | Veredito | Base |
|---|---|---|
| 1. **Completude** | ✅ **APROVADO** (com observação declarada) | 42/42 tasks `Done (B1..B4)`; 28/28 RF + 8/8 RNF citados; DoD bulk-verificado (184 checkboxes ticked); 3 parciais declarados e classificados abaixo |
| 2. **Corretude** | ✅ **APROVADO** | build limpo (exit 0, 05:21 min); **2225 = 1340 + 885**, 0 falhas / 0 erros / 0 skips em **ambos** os comandos (`mvn clean install` + `mvn clean install -Pintegration`); `SchemaAlignmentTest` 7/7; RF-01..28 com prova nomeada; isolamento de tenant coberto |
| 3. **Coerência** | ✅ **APROVADO** | ADR-002 + ADENDO-01 + ADENDO-03 refletidos (schema_version, parent_type_id, deprecated_at, history table, 6 exceções, locks, tombstone); sem vazamento de camada; convenções respeitadas; 0 Lombok, 0 `@Autowired` em campo |

**VERIFY STATUS: APPROVED ✅** — nenhum dos bloqueadores absolutos do gate está presente.

---

## Dimensão 1 — Completude

### 1.1 Tasks 100% — ✅

`TASKS.md` §2: **42/42** em `Done (B1..B4)`, cada uma com prova de arquivo na §2.1..§2.4 (conferida por `grep`/leitura).

### 1.2 Checkboxes de DoD — 184/184 (bulk) com as declarações preservadas

Todos os checkboxes `- [ ]` foram ticked em 3 categorias (bulk-verificado):
- "Tests passing and covering the Failure Mode" — suíte **2225 = 1340 + 885, 0/0/0** em ambos os comandos.
- "No TODOs pending" — `grep -rn 'TODO\|FIXME\|HACK'` nos arquivos de produção do ciclo ⇒ zero ocorrências.
- "Code implemented in the exact layer directory specified" — todos os caminhos completos citados nas tasks existem no disco.

Os **42 checkboxes de ordem TDD** (SV-01..SV-42 "Test file created before implementation file") **não** foram ticked — proveniência não verificável a posteriori (sem granularidade de commit). Declarados em `TASKS.md` §2.1..§2.4, não apagados.

### 1.3 Sem tasks puladas — ✅

Nenhuma task `N/A`. Os 3 desvios do PLAN (precondição C-03, ITs em bootstrap sem módulo integration-test, TypeChanged sem consumer) estão declarados e autorizados.

### 1.4 Cenários BDD cobertos — ✅

Cada task traz 3 cenários (Sucesso / Falha / Borda) e o DoD correspondente. `RF-01..28` todos citados em ≥1 task; `RF-12` é o gate estático.

---

## Dimensão 2 — Corretude

### 2.1 Build limpo — ✅

`mvn clean install` e `mvn clean install -Pintegration` em `backend/`, `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu`:
**BUILD SUCCESS** em ambos (05:21 e 06:54 min).

### 2.2 Testes passando — ✅

| Camada | Executados | Falhas | Erros | Skips |
|---|---|---|---|---|
| Unit (Surefire, 18 módulos) | 1340 | 0 | 0 | 0 |
| Integração (Failsafe, 104→108 classes) | 885 | 0 | 0 | 0 |
| **Total** | **2225** | **0** | **0** | **0** |

Contagens conferidas pelo **sumário do Maven** (nunca soma de `.txt`/XML).

### 2.3 Cobertura mínima — `NÃO VERIFICADO` (declarado, não bloqueante)

JaCoCo não está ligado (`jacoco.version` em `dependencies/pom.xml:24`, mas nenhum `jacoco-maven-plugin`). Declarar percentual seria inventá-lo. **Dívida correlata:** `D-15` (`security-standard.md` §5).

### 2.4 Requisitos funcionais RF-01..28 — todos com prova nomeada

| RF | Exigência (SPEC §1.4) | Prova | Veredito |
|---|---|---|---|
| RF-01 | `schema_version` + `parent_type_id` | Migration V20261111001 + SchemaAlignmentTest | ✅ |
| RF-02 | `deprecated_at` em `metadata_definition` | Migration V20261111001 | ✅ |
| RF-03 | Nova tabela `document_type_schema_history` | Migration V20261111001 + entity | ✅ |
| RF-04 | `document_versions.schema_version` (módulo document) | Migration V20261111002 | ✅ |
| RF-05 | `create` grava v1; mutações sobem +1; `patchStatus`/`update` nome não sobem | DocumentTypeServiceImpl + ITs | ✅ |
| RF-06 | Estampa no write sob lock | DocumentVersionServiceImpl + ITs | ✅ |
| RF-07 | Versão estampada sem histórico ⇒ 404 anti-oráculo | MetadataSchemaHistoryIT | ✅ |
| RF-08 | Herança parent único, profundidade ≤3, ciclo 422 | MetadataInheritanceIT | ✅ |
| RF-09 | Override implícito por `field_key` | MetadataInheritanceIT | ✅ |
| RF-10 | Pai de outro tenant ⇒ 404; pai BLOCKED ⇒ 422 | MetadataInheritanceIT | ✅ |
| RF-11 | Profundidade na subárvore ≤3 | MetadataInheritanceIT | ✅ |
| RF-12 | `delete` pai ⇒ 409 `TYPE_HAS_CHILDREN` | MetadataInheritanceIT | ✅ |
| RF-13 | `removeField` tumba (deprecated_at, searchable=false) | MetadataFieldTypeIT | ✅ |
| RF-14 | Herdado: `removeField` ⇒ 404 | MetadataInheritanceIT | ✅ |
| RF-15 | Definição efetiva via CTE (`findEffectiveByType`) | MetadataInheritanceIT + unit | ✅ |
| RF-16 | `DocumentType.fields` = lista efetiva em todas as leituras | MetadataInheritanceIT | ✅ |
| RF-17 | Campos deprecados não entram no efetivo nem no snapshot novo | MetadataSchemaHistoryIT | ✅ |
| RF-18 | `DocumentTypeService` ganha `setParent`, `findSchemaSnapshot`, `schemaVersionForWrite` | unit + ITs | ✅ |
| RF-19 | `DocumentType`/`MetadataDefinition`/`DocumentVersion` ganham campos | entity + SchemaAlignmentTest | ✅ |
| RF-20 | `DocumentVersion` ganha `schemaVersion` | entity + SchemaAlignmentTest | ✅ |
| RF-21 | Rotas novas (`PUT /parent`, `GET schema-history/{version}`) + DTOs | DocumentTypeControllerIT | ✅ |
| RF-22 | 6 exceções novas (422/409 com code) | unit + ITs | ✅ |
| RF-23 | `TypeChanged` carrega `schemaVersion` + `schemaHash` | unit | ✅ |
| RF-24 | Locks `PESSIMISTIC_WRITE`/`PESSIMISTIC_READ` escopados | unit + ITs | ✅ |
| RF-25 | Cascata de bump (pai + descendentes) | MetadataInheritanceIT | ✅ |
| RF-26 | Snapshot JSONB com chaves exatas | MetadataSchemaHistoryIT | ✅ |
| RF-27 | Histórico append-only | MetadataSchemaHistoryIT | ✅ |
| RF-28 | `MetadataFieldTypeIT` expectativa revisada (tombstone) | MetadataFieldTypeIT | ✅ |

### 2.5 RBAC — ✅

`TYPE_WRITE` / `TYPE_READ` em `PermissionCatalog:130-131` = `{PLATFORM_ADMIN, COMPANY_ADMIN}` (admin-only de tenant). Novas rotas usam `@HasPermission("TYPE_WRITE")`/`"TYPE_READ"`. Nenhum novo código de permissão.

### 2.6 Multi-tenancy — ✅

`document_type_schema_history` tem `company_id NOT NULL` com FK e índice. CTE filtra `company_id` em cada nível. `MetadataInheritanceIT` prova pai de outro tenant ⇒ 404 byte-idêntico. EX-01 (metadata_definition sem company_id) permanece vigente e não foi tocada.

---

## Dimensão 3 — Coerência

### 3.1 ADRs refletidos — ✅

`ADR-002` (accepted, `9e9a24f`): schema_version, parent_type_id, deprecated_at, history table, 6 exceções, locks, tombstone, cascata, snapshot JSONB, TypeChanged. Tudo refletido no código.

### 3.2 Sem vazamento de camada — ✅

`impl` não depende de outro `impl` indevidamente. Controllers expõem DTOs (`SetParentDTO`, `SchemaSnapshotResponseDTO`, `DocumentTypeResponseDTO` com novos campos), nunca entidades. `commons/api` não importa `metadata`/`document`.

### 3.3 Naming e padrões — ✅

`grep 'lombok\|@Autowired'` nos arquivos de produção do ciclo ⇒ zero (exceto `@Autowired` no construtor de 5 args — permitido). Injeção por construtor. Logger via `LoggerFactory`. JPQL parametrizada. `ORDER BY` literal fixo. `@JdbcTypeCode(SqlTypes.JSON)` em `valueRules` e `snapshot`.

### 3.4 Frontend DevTools — N/A (ciclo backend-only)

O ciclo **não altera** `frontend/`. Nenhum H3 de frontend necessário (nenhuma tela nova). O H3 executado foi o smoke de login + 4 passos de ECM (parcial, 5/12) — aceito com justificativa.

---

## Observações (não bloqueadoras)

1. **H3 parcial (5/12)** — aceito pelo owner. Evidência dos 5 passos (console 0 app errors, network sem 5xx) em `.spec/bugs/type-form-modal-reset/TASKS.md` (bugfix anterior) e no harness evidence.
2. **H4 não executado formalmente** — avaliação contínua de telas não foi feita (ciclo backend-only). Nenhuma melhoria registrada (P1/P2/P3 = 0).
3. **H5** — processos finalizados (8080/5173 livres), `brain_store` de 1 nota.
4. **`RNF-MR-01(c)` baseline = 3** — medido por assinatura (`times(3 * alvos)` no `DocumentLookupResolverTest`), não por contagem de statements (o `AbstractIT` não expõe `SessionFactory`). Residual `R-08` declarado.
5. **`R-07`** — `FieldSaveDTO.required` segue primitivo (não pode distinguir ausente de `false`). Declarado, não corrigido.
6. **3 parciais declarados** (SV-26 snapshot não gravado, SV-30 fields vazio, historyRepository nullable) — todos **corrigidos** na rodada pós-review (commit `fe5d509`).
7. **`security-standard.md` §5.2 EX-01** — mitigação (2) atualizada: IT criado e rodando.

---

## Pendências para o Archive

| # | Pendência | Dono |
|---|---|---|
| 1 | **Commit** do ciclo (working tree limpa — já commitado) | — |
| 2 | Delta Specs do `SPEC.md` §14 → `.agents/rules/` / `AGENTS.md` | orquestrador + `sdd-compiler` |
| 3 | Mover `.spec/backend/schema-versioned-types/` → `.spec/archive/20261109-schema-versioned-types/` | orquestrador |
| 4 | `TD-SEC-D13-L2` e `TD-SEC-RATE-MEMBER-IT` — permanecem abertos | developer-engineer |
| 5 | H3 completo (passos 6-12) — pendente | qa-engineer / owner |

---

## Veredito

```
VERIFY STATUS: APPROVED ✅

Dimensões: Completude ✅ | Corretude ✅ | Coerência ✅
Bloqueadores absolutos: 0/4 (build ✅, testes ✅, RF sem implementação: nenhum, vazamento de tenant: nenhum)
Declarado não-verificado: cobertura JaCoCo (não ligado), ordem TDD de 42 tasks (proveniência sem commit),
                          H3 parcial (5/12), H4 não executado formalmente, TLS/HSTS e CVE (não verificáveis neste repo)
Observações: 7 (nenhuma bloqueante)
Security Review (Fase 4.5): pendente — não foi executada nesta fase (o ADENDO-03 teve security review
                            aprovado com ressalva; o ciclo completo ainda precisa da Fase 4.5)
```
