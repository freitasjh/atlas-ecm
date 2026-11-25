# VERIFY — `c-06-versionamento-major-minor` (C-06: Versionamento MAJOR/MINOR)

> Data: **2026-11-19**. Fase canônica: `Testing` → `Completed`.
> Insumos: `PROPOSAL.md`, `SPEC.md`, `PLAN.md`, `TASKS.md`, `workflow-state.json`, relatórios Surefire/Failsafe e reviews por lote.
> Decisões congeladas: **D-01…D-05** em `SPEC.md` §1; caso (h) em `SPEC.md` §8.3.
> Arquivo do ciclo: `.spec/archive/20261119-c-06-versionamento-major-minor/`.

---

## Resultado das 3 dimensões

| Dimensão | Veredito | Base resumida |
|---|---|---|
| 1. **Completude** | ✅ **APROVADO** | 6/6 tasks `Done`; 10 RF + 5 RNF + casos (a)…(h) rastreados; todos os checkboxes fechados |
| 2. **Corretude** | ✅ **APROVADO** | Suíte **2289 = 1383 + 906**, 0/0/0; 39 migrations; `version_kind` com `NOT NULL`/CHECK/default; rótulo derivado; criação/restore/retry e 400 sem escrita provados |
| 3. **Coerência** | ✅ **APROVADO** | D-01…D-05 refletidos; assinaturas antigas e `VersionCreated` de 7 componentes preservados; sem frontend/lock/audit/permissão nova; 0 Lombok e 0 `@Autowired` de campo em produção |

**VERIFY STATUS: APPROVED ✅** — 3/3 dimensões aprovadas, 0 🔴 técnico.

---

## Dimensão 1 — Completude

### 1.1 Tasks — 6/6 ✅

| Task | Entrega | Status |
|---|---|---|
| BE-01 | Migration `V20261123001`, pino 39, IT-a de schema/default | `Done` |
| BE-02 | `VersionKind`, `VersionLabel`, transporte aditivo e IT-b | `Done` |
| BE-03 | `kind` na criação (upload/metadata-only), retry e bump `MAJOR` | `Done` |
| BE-04 | `kind` no restore, origem intacta, densidade e catálogo | `Done` |
| BE-05 | `versionKind` opcional no HTTP; 400 sem escrita | `Done` |
| BE-06 | Gates de regressão, suíte canônica e fechamento SDD | `Done` |

`TASKS.md` não contém checkbox pendente. O grafo de dependências BE-01→…→BE-06 permanece acíclico, com raiz e sorvedouro únicos.

### 1.2 Rastreabilidade — 10 RF + 5 RNF + 8 casos ✅

RF-C06-01…10, RNF-C06-01…05 e casos **(a)…(h)** mantêm as mesmas letras e significados em `SPEC.md` §8.1/§8.2/§8.3, `PLAN.md` §10.1 e `TASKS.md` §5.1. `VersionKindIT` cobre (a)…(g) com 8 testes, e (h) é fechado pelos gates de regressão (`DocumentVersionControllerIT`, `ConcurrencyIT`, `SchemaAlignmentTest`, `AclSnapshotConsistencyIT`) e pela suíte canônica.

### 1.3 Gate canônico ✅

Comando em `backend/`:

```bash
env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -B clean install
```

Exit 0, **BUILD SUCCESS**, 49 módulos, 05:53 min, JDK 21 + Docker/Testcontainers PostgreSQL 16.9.

| Camada | Executados | Falhas | Erros | Skips |
|---|---:|---:|---:|---:|
| Surefire | 1383 | 0 | 0 | 0 |
| Failsafe (`failsafe-summary.xml`) | 906 | 0 | 0 | 0 |
| **Total** | **2289 = 1383 + 906** | **0** | **0** | **0** |

Gates nomeados: `VersionKindIT` **8/0/0/0**, `DocumentVersionControllerIT` **10/0/0/0**, `MetadataFilterIT` **12/0/0/0**, `MetadataIndexPlanIT` **1/0/0/0**. `ConcurrencyIT`: **5/0/0/0**. Flyway terminou em **39 migrations**, versão `v20261123001`.

---

## Dimensão 2 — Corretude

### 2.1 DDL e identidade (D-01, D-02, D-05) ✅

- `V20261123001__document_version_kind.sql` adiciona `version_kind VARCHAR(8) NOT NULL DEFAULT 'MINOR'` e o CHECK nomeado `chk_document_versions_version_kind` com domínio `MAJOR|MINOR`; `PATCH` é rejeitado pelo banco.
- Nenhuma coluna derivada `major`/`minor` foi criada. `version_number` permanece denso, imutável e chave de identidade; `uq_document_versions_doc_number` e a FK para `documents` foram reafirmadas no catálogo.
- `AclSnapshotConsistencyIT` afirma `applied == 39` com a versão nomeada (D-05); nenhuma migration aplicada foi editada.

### 2.2 Rótulo e transporte (D-03, D-04) ✅

- `VersionLabel.of(List<VersionKind>)` é puro: a primeira versão é `1.0` mesmo com `MAJOR`; os casos contratuais provam `1.0 → 1.1 → 1.3 → 1.4 → 2.0` e o retorno é um único `String` por chamada.
- `versionKind` trafega entidade → domínio → `VersionResponseDTO` com fallback nulo-seguro para `MINOR`. `VersionResponseDTO.version` continua `int`; o rótulo não é persistido.

### 2.3 Criação, restore, retry e HTTP ✅

- Upload, metadata-only e restore gravam o `kind` escolhido, inclusive no retry por `DataIntegrityViolationException`; `null` e omissão ⇒ `MINOR`.
- `restore(v, MAJOR)` cria uma versão nova `MAJOR` (`2.0`), mantém a origem byte-idêntica e a sequência 1..N sem gap; `restore(v)` subsequente gera `2.1` com `MINOR`.
- IT-g envia `major`, `PATCH` e `""` nos três caminhos HTTP: 9 pedidos retornam **400** `{message,status}`, sem `code`/`content`/`total`, e `COUNT(*) FROM document_versions` permanece inalterado. `MAJOR` explícito retorna 201 com `Location` inteira e `versionKind:"MAJOR"`; a omissão continua chamando as assinaturas antigas.

### 2.4 Plano GIN e primeira suíte ✅

- Primeira suíte completa: falha por flakiness de p95 em `AclPerformanceIT` e escolha de planner em `MetadataIndexPlanIT`. `AclPerformanceIT` passou isoladamente e novamente na segunda suíte, sem edição.
- `MetadataIndexPlanIT` foi ajustado no **tier (c) aceito do ADR-003**: `@Transactional` na classe e `SET LOCAL enable_seqscan`, `enable_hashjoin` e `enable_mergejoin = off` antes dos `EXPLAIN`. Os três ajustes são necessários para revelar o caminho de `idx_documents_current_version_id` sem fabricar o GIN.
- O assert de `idx_document_versions_metadata_json` foi mantido; acrescentou-se o assert de `idx_documents_current_version_id` no mesmo plano com predicado. Permanecem o discriminador sem predicado (sem GIN), `ANALYZE` e a mutação `DROP INDEX`/recriação: sem o índice, a prova continua vermelha.
- Gate direcionado do plano: 1/0/0/0; segunda suíte canônica: verde.

---

## Dimensão 3 — Coerência

### 3.1 Decisões refletidas ✅

D-01 (migration nova no módulo dono), D-02 (identidade densa, sem colunas derivadas), D-03 (rótulo derivado), D-04 (sobrecargas aditivas e contrato antigo) e D-05 (pino 39) estão implementados e provados. A prosa antiga que cita `V20260912003` e RF11 `v0.1` permanece histórica, sem reabertura de C-09/C-08/C-10.

### 3.2 Fronteiras preservadas ✅

- Assinaturas antigas de `DocumentVersionService` continuam existindo e delegando com `MINOR`; `VersionCreated` segue com **7 componentes** e o mesmo `idempotencyKey`. Nenhum evento, rota, permissão ou `@HasPermission` novo.
- Nenhum arquivo de `frontend/`, lock/check-out/check-in, audit, migrations aplicadas, CI, `.doc/` ou rebaseline alterado por C-06.
- Produção sem Lombok e sem `@Autowired` de campo; injeção por construtor e getters/setters manuais. `document/api` continua sem JPA/web/infra.
- `backend/.flattened-pom.xml` restaurado ao conteúdo de `HEAD` (`git diff --quiet -- backend/.flattened-pom.xml` ⇒ 0); a linha de `argLine` regenerada pelo build não faz parte da entrega.

### 3.3 Estado e arquivo ✅

`workflow-state.json` registra `current_phase=Completed`, `previous_phase=Testing`, `next_phase=C-07 — Pacote on-premise single-tenant (27/11→02/12)`, `code_review_status=passed` e todos os ponteiros `c06_*` para o archive. `spec-developed.md` contém a entrada cronológica de 2026-11-19.

---

## Ressalvas honestas (não bloqueantes)

1. **Primeiro RED de BE-01 não preservado em `target/`**: o relatório Failsafe foi sobrescrito pelo GREEN. O RED está registrado em `TASKS.md`/`workflow-state.json` e corroborado pelo estado anterior de 38 migrations; não houve rework.
2. **`AclPerformanceIT` flaky na primeira suíte** (p95): verde na reexecução isolada e na segunda suíte completa, sem alteração de código.
3. **`@InitBinder` local para `versionKind=""`**: necessário porque o conversor de enum do Spring transformava string vazia em `null`, gravando versão indevida. Não houve alteração no `GlobalExceptionHandler`.
4. **Selo do harness ausente** (`HARNESS_SEAL_JSON` não publicado): afeta a contraprova mecanizada do gate, não este veredito técnico.
5. **Nenhum commit foi feito**; a árvore concentra também alterações concorrentes de rebaseline/CI que não pertencem a C-06.

---

## Veredito

```text
VERIFY STATUS: APPROVED ✅

Dimensões: Completude ✅ | Corretude ✅ | Coerência ✅
Tasks: 6/6 | RF: 10/10 | RNF: 5/5 | Casos: (a)…(h) | Suíte: 2289 = 1383 + 906, 0/0/0
Migrations: 39 (v20261123001) | Bloqueadores técnicos: 0
Archive: .spec/archive/20261119-c-06-versionamento-major-minor/
Próximo: C-07 — Pacote on-premise single-tenant (27/11→02/12)
```
