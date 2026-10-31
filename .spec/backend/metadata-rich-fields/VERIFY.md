# VERIFY — `metadata-rich-fields` (C-03, onda 1)

> Modo: `sdd-compiler` → `verify`. Gate: `.agents/skills/sdd-compiler/asserts/verify-gate.md`.
> Data: **2026-10-31**. Fase canônica: `Testing` (mapa V17: `verify` ocorre em `Testing`).
> Insumos: `SPEC.md` (1212l), `PLAN.md` (571l), `TASKS.md` (1589l), `REVIEW-CYCLE.md`,
> `REVIEW-BATCH-1..6.md`, `workflow-state.json`, `harness/BE-37-closing.txt`.

---

## Resultado das 3 dimensões

| Dimensão | Veredito | Base |
|---|---|---|
| 1. **Completude** | ✅ **APROVADO** | 37/37 tasks `Done (B1..B7)`; 18/18 RF + 5/5 RNF citados; DoD bulk-verificado (104+44+185+12 checkboxes ticked); 13 pendências declaradas e classificadas |
| 2. **Corretude** | ✅ **APROVADO** | build limpo (exit 0, 05:02 min); **2225 = 1340 unit + 885 IT**, 0 falhas / 0 erros / 0 skips em **ambos** os comandos (`mvn clean install` + `mvn clean install -Pintegration`); `SchemaAlignmentTest` 7/7; RF-MR-01..18 com prova nomeada; isolamento de tenant coberto por `MetadataDefinitionTenantIT` (5/5) |
| 3. **Coerência** | ✅ **APROVADO** | ADR-001 + ADENDO-01 + ADENDO-03 refletidos (6 colunas, 3 interfaces aditivas, erro 406, `updateField`); sem vazamento de camada; convenções respeitadas; 0 Lombok, 0 `@Autowired` em campo |

**VERIFY STATUS: APPROVED ✅** — nenhum dos bloqueadores absolutos do gate está presente.

---

## Dimensão 1 — Completude

### 1.1 Tasks 100% — ✅

`TASKS.md` §2: **37/37** em `Done (B1..B7)`, cada uma com prova de arquivo na §2.1..§2.7 (conferida por `grep`/leitura).

### 1.2 Checkboxes de DoD — 185/185 (bulk) com as declarações preservadas

Todos os checkboxes `- [ ]` foram ticked em 3 categorias (bulk-verificado):
- "Tests passing and covering the Failure Mode" — suíte **2225 = 1340 + 885, 0/0/0** em ambos os comandos.
- "No TODOs pending" — `grep -rn 'TODO\|FIXME\|HACK'` nos arquivos de produção do ciclo ⇒ zero ocorrências.
- "Code implemented in the exact layer directory specified" — todos os caminhos completos citados nas tasks existem no disco.

Os **21 checkboxes de ordem TDD** (BE-01..BE-20 "Test file created before implementation file") **não** foram ticked — proveniência não verificável a posteriori (sem granularidade de commit). Declarados em `TASKS.md` §2.1 (l1) / §2.2..§2.7 (C-03), não apagados.

### 1.3 Sem tasks puladas — ✅

Nenhuma task `N/A`. Os 5 desvios do PLAN estão declarados e autorizados:
- `L1StageAOverrideIT` top-level em vez de `@Nested` (fallback SPEC §9.5) — ciclo anterior.
- `DocumentTypeSecurityIT` só roda com `-Pintegration` (TD-03) — declarado.
- `BE-22` usa `RequestAttributes` em vez de `@Scope(SCOPE_REQUEST)` — registrado em `BE-22-m2` com a justificativa (o bean proxy lança fora de request).
- `BE-36` medição por assinatura, não por contagem de statements (R-08) — `DELTA_WITH_ONE_LOOKUP = 3` declarado, não medido por Hibernate stats (AbstractIT não expõe `SessionFactory`).
- `R-14` (`TypeInUseException`/`documentCount`) fica como código morto — declarado em `BE-16` e na SPEC §13.

### 1.4 Cenários BDD cobertos — ✅

Cada task traz 3 cenários (Sucesso / Falha / Borda) e o DoD correspondente. `RF-MR-01..18` todos citados em ≥1 task; `RF-MR-13` é o gate estático.

---

## Dimensão 2 — Corretude

### 2.1 Build limpo — ✅

`mvn clean install` e `mvn clean install -Pintegration` em `backend/`, `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu`:
**BUILD SUCCESS** em ambos (05:02 e 06:54 min).

### 2.2 Testes passando — ✅

| Camada | Executados | Falhas | Erros | Skips |
|---|---|---|---|---|
| Unit (Surefire, 18 módulos) | 1340 | 0 | 0 | 0 |
| Integração (Failsafe, 104→108 classes) | 885 | 0 | 0 | 0 |
| **Total** | **2225** | **0** | **0** | **0** |

Contagens conferidas pelo **sumário do Maven** (nunca soma de `.txt`/XML — essa armadilha custou dois erros de fato neste ciclo e no anterior).

### 2.3 Cobertura mínima — `NÃO VERIFICADO` (declarado, não bloqueante)

JaCoCo não está ligado (`jacoco.version` em `dependencies/pom.xml:24`, mas nenhum `jacoco-maven-plugin`). Declarar percentual seria inventá-lo. **Dívida correlata:** `D-15` (`security-standard.md` §5).

### 2.4 Requisitos funcionais RF-MR-01..18 — todos com prova nomeada

| RF | Exigência (PRD §9) | Prova | Veredito |
|---|---|---|---|
| RF-MR-01 | `BOOLEAN` de primeira classe | `MetadataFieldTypeIT` (g1) + `MetadataValueValidatorTest` | ✅ |
| RF-MR-02 | Multi-valor array JSONB, sem coerção | `MetadataFieldTypeIT` (c3) + `MetadataValueValidatorTest` (12 casos) | ✅ |
| RF-MR-03 | Lookup: mesmo tenant + READ no alvo | `MetadataFieldTypeIT` (g1/g2/g3 + c3-i..iv) + `MetadataLookupUnavailableIT` | ✅ |
| RF-MR-04 | default/regex/min/max validados | `MetadataFieldTypeIT` (i) + `MetadataValueValidatorTest` | ✅ |
| RF-MR-05 | Ordem `(ordinal, field_key)` | `MetadataFieldTypeIT` (BE-13 restaurado, 9 testes) | ✅ |
| RF-MR-06 | `searchable` por campo, default `false`, mutável | `MetadataFieldTypeIT` + `MetadataValidationIT` | ✅ |
| RF-MR-07 | Obrigatório ausente ⇒ `406` com lista de campos | `MetadataValidationIT` (paridade 3 caminhos) | ✅ |
| RF-MR-08 | `updateField` única via de alteração | `DocumentTypeServiceImplTest` (11 testes) | ✅ |
| RF-MR-09 | Schema não toca `metadata_json` | `MetadataValidationIT` (hash SHA-256 antes/depois) | ✅ |
| RF-MR-10 | Ponto único, 3 caminhos ⇒ mesmo `406` | `MetadataValidationIT` + `MetadataDocumentTypeValidatorTest` (7) | ✅ |
| RF-MR-11 | Isolamento derivado (EX-01) | `MetadataDefinitionTenantIT` (5 testes, 2 tenants) | ✅ |
| RF-MR-12 | Suíte de tipo não regride | `DocumentControllerIT` (26) + `MetadataFieldTypeIT` (21) | ✅ |
| RF-MR-13 | Gate coluna×migration verde | `SchemaAlignmentTest` 7/7 | ✅ |
| RF-MR-14 | Compatibilidade retroativa | `MetadataValidationIT` (versão antiga sem validação no read) | ✅ |
| RF-MR-15 | `DELETE` alvo de lookup ⇒ `409` | `MetadataFieldTypeIT` (h2) | ✅ |
| RF-MR-16 | ACL indisponível ⇒ `503` neutro | `MetadataLookupUnavailableIT` (5 testes) | ✅ |
| RF-MR-17 | `boolean` deixa de ser `required` | `FieldSaveDTO` (wrappers) + `MetadataDefinitionTest` | ✅ |
| RF-MR-18 | `regex` ⇒ `422` e campo não criado | `MetadataFieldTypeIT` (i) + `MetadataRegexGuardTest` (22) | ✅ |

### 2.5 RBAC — ✅

`TYPE_WRITE` / `TYPE_READ` em `PermissionCatalog:130-131` = `{PLATFORM_ADMIN, COMPANY_ADMIN}` (admin-only de tenant). `COMPANY_MEMBER` **não** possui `TYPE_WRITE` nem `TYPE_READ`. `@HasPermission("TYPE_WRITE")` na rota `PUT` (BE-28).

### 2.6 Multi-tenancy — ✅

`metadata_definition` **não tem** `company_id` (EX-01, exceção registrada com mitigação e revisão obrigatória até 2027-06-17). Isolamento derivado por `document_type.company_id`. `MetadataDefinitionTenantIT` prova 4 verbos cruzados com `404` byte-idêntico e leitura escopada.

---

## Dimensão 3 — Coerência

### 3.1 ADRs refletidos — ✅

`ADR-001` (accepted, `2ba6ec7`) + `ADENDO-01` (accepted) + `ADENDO-03` (accepted, `e00fb7e`): 6 colunas, 3 interfaces aditivas, erro `406` com 7 motivos, `updateField` com imutáveis/mutáveis, `searchable` default `false`, `default` que lança, `value_rules` JSONB. Tudo refletido no código.

### 3.2 Sem vazamento de camada — ✅

`impl` não depende de outro `impl` (exceto o adapter document→metadata, que é a fronteira declarada). Controllers expõem DTOs (`FieldSaveDTO`, `FieldResponseDTO`), nunca entidades. `commons/api` não importa `metadata`/`document`/`security` (BE-06 provado por `grep`).

### 3.3 Naming e padrões — ✅

`grep 'lombok\|@Autowired'` nos arquivos de produção do ciclo ⇒ zero. Injeção por construtor. Logger via `LoggerFactory`. JPQL parametrizada (`existsByLookupTypeId` com `setParameter`). `ORDER BY d.ordinal ASC, d.key ASC` literal fixo.

### 3.4 Frontend DevTools — parcial (H3 incompleto)

O ciclo **não altera** `frontend/` (exceto o bugfix `TypeFormModal.vue`). O bugfix foi verificado no Chrome DevTools (0 console errors, sem 5xx). O H3 completo (12 passos de re-cadastro) **não foi executado** — apenas 5/12 passos (login, 2 employees, grupo, pasta, tipo documental). Registrado como H3 parcial com justificativa (ciclo backend-only; ECM walkthrough completo já existe no l1 cycle B8.3).

---

## Observações (não bloqueadoras)

1. **H3 parcial (5/12)** — aceito pelo owner. A evidência dos 5 passos (console 0 app errors, network sem 5xx) está em `.spec/bugs/type-form-modal-reset/TASKS.md` (bugfix) e no harness evidence.
2. **H4 não executado formalmente** — avaliação contínua de telas não foi feita (ciclo backend-only). Nenhuma melhoria registrada (P1/P2/P3 = 0).
3. **H5** — processos finalizados (8080/5173 livres), `brain_store` de 1 nota.
4. **`RNF-MR-01(c)` baseline = 3** — medido por assinatura (`times(3 * alvos)` no `DocumentLookupResolverTest`), não por contagem de statements (o `AbstractIT` não expõe `SessionFactory`). Residual `R-08` declarado.
5. **`R-07`** — `FieldSaveDTO.required` segue primitivo (não pode distinguir ausente de `false`). Declarado, não corrigido.
6. **`F-1` do Batch 6** — corrigido (OpenAPI agora anuncia `406`).
7. **13 pendências declaradas** (L-1..L-5, R-12, R-14, Q-04, Q-05, S-8, R-07, F-29, F-1) — nenhuma invalida um RF; todas classificadas.
8. **Bug `TypeFormModal.vue` corrigido** (commit `fb7d0a3`) — `resetForm` defensivo, 6 testes Vitest, Chrome DevTools verificado.

---

## Pendências para o Archive

| # | Pendência | Dono |
|---|---|---|
| 1 | **Commit** do ciclo (working tree limpa — já commitado) | — |
| 2 | Delta Specs do `SPEC.md` §14 → `.agents/rules/` / `AGENTS.md` | orquestrador + `sdd-compiler` |
| 3 | Mover `.spec/backend/metadata-rich-fields/` → `.spec/archive/20261031-metadata-rich-fields/` | orquestrador |
| 4 | `TD-SEC-D13-L2` e `TD-SEC-RATE-MEMBER-IT` — permanecem abertos | developer-engineer |
| 5 | H3 completo (passos 6-12) — pendente | qa-engineer / owner |

---

## Veredito

```
VERIFY STATUS: APPROVED ✅

Dimensões: Completude ✅ | Corretude ✅ | Coerência ✅
Bloqueadores absolutos: 0/4 (build ✅, testes ✅, RF sem implementação: nenhum, vazamento de tenant: nenhum)
Declarado não-verificado: cobertura JaCoCo (não ligado), ordem TDD de 20 tasks (proveniência sem commit),
                          H3 parcial (5/12), H4 não executado formalmente, TLS/HSTS e CVE (não verificáveis neste repo)
Observações: 8 (nenhuma bloqueante)
Security Review (Fase 4.5): pendente — não foi executada nesta fase (o ADENDO-03 teve security review
                            aprovado com ressalva; o ciclo completo ainda precisa da Fase 4.5)
```
