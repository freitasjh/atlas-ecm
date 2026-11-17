# PLAN — schema-versioned-types (C-04, onda 1)

> SPEC: `.spec/backend/schema-versioned-types/SPEC.md` (fonte única). ADR-002 `accepted` (`9e9a24f`) + ADR-001 `accepted` congelados. EX-01 vigente, intocada. Nenhum código/migration real neste artefato.

## 0. Convenções e contagem

- `Tn` = task (TDD: teste antes de impl, exceto DDL/migration). Camadas: Infra → Domain → Data → App → Interface → Integration.
- Paths absolutos a partir de `backend/` (ex.: `backend/metadata/api/...`).
- Task count total: **42** (F0 4 + F1 6 + F2 6 + F3 5 + F4 8 + F5 5 + F6 5 + F7 3).

## 1. Fases e dependências

| Fase | Objetivo | Depende de | Estado pronto (comando) |
|---|---|---|---|
| F0 | Baseline/travas | — | `./mvnw clean install` verde + `SchemaAlignmentTest` verde |
| F1 | Schema/migrations | F0 | `mvn test -pl bootstrap -Dtest=SchemaAlignmentTest` verde; `V20261111001`/`002` aplicadas em Testcontainers |
| F2 | Domínio puro | F1 | `mvn test -pl metadata/impl` verde (records/hash/validadores) |
| F3 | Repositório | F2 | IT `MetadataSchemaHistoryIT` effective query verde |
| F4 | Serviço | F3 | `DocumentTypeServiceImplTest` verde |
| F5 | HTTP | F4 | `DocumentTypeControllerIT` rotas novas verdes |
| F6 | ITs (5) | F5 | `mvn verify -Dit.test=MetadataSchemaVersionIT,MetadataInheritanceIT,MetadataSchemaHistoryIT,DocumentTypeControllerIT,MetadataFieldTypeIT` verde |
| F7 | Fechamento | F6 | `./mvnw clean install` verde + contagens + gates estáticos |

Caminho crítico: **F0 → F1 → F2 → F3 → F4 → F5 → F6 → F7** (sem paralelismo útil: F4 depende da CTE de F3; F5 depende do serviço; ITs dependem das rotas).

Paralelismo permitido: F2 (records/hash) pode avançar em paralelo a F1 *após* leitura das colunas, mas não pode ser validado até F1 landar (gate vermelho primeiro — ver §2).

## 2. F0 — Baseline/travas

| ID | Task | RF/RNF/Inv | Caminho |
|---|---|---|---|
| T01 | Rodar suite completa; registrar baseline 0 falhas (H2) | RNF (gate) | `./mvnw clean install` |
| T02 | Confirmar JDK 21 + Docker (Testcontainers) | RNF (gate) | `java -version`, `docker ps` |
| T03 | Verificar C-03 landado (colunas `value_rules`, `searchable`, `ordinal`, `group_key`, `lookup_type_id`, `is_multi` em `metadata_definition`) — precondição dura M1 | RF-01..03 | `grep` migration `V20261029001` |
| T04 | Adicionar pinos `CRITICAL_COLUMNS` no `SchemaAlignmentTest` para as 4 colunas novas + entidade nova (gate vermelho antes de M1) | RNF-08 | `backend/bootstrap/.../schema/SchemaAlignmentTest.java` |

Critério de pronto F0: suite verde + T04 falhando (vermelho) provando o gate.

## 3. F1 — Schema/migrations

| ID | Task | RF/RNF | Caminho |
|---|---|---|---|
| T05 | Criar M1 `V20261111001__metadata_schema_version_and_inheritance.sql` (DDL §3.1–§3.3 + backfill v1 idempotente): `document_type (+schema_version DEFAULT 1 CHECK>=1, +parent_type_id FK ON DELETE RESTRICT, CHECK parent<>id, idx parent)`, `metadata_definition (+deprecated_at)`, nova `document_type_schema_history` (PK composta, `company_id NOT NULL`, `snapshot JSONB`, `schema_hash CHAR(64)`, FK CASCADE, índice company), backfill v1 para tipos existentes | RF-01, RF-02, RF-03, RF-27, RNF-01 | `backend/metadata/dbupdate/src/main/resources/db/migration/metadata/V20261111001__metadata_schema_version_and_inheritance.sql` |
| T06 | Criar M2 `V20261111002__document_version_schema_version.sql` (coluna `schema_version INTEGER NULL CHECK (NULL OR >=1)`, sem backfill) | RF-04, RNF-03 | `backend/document/dbupdate/src/main/resources/db/migration/document/V20261111002__document_version_schema_version.sql` |
| T07 | Atualizar Flyway locations em `bootstrap/application.properties` (se domínio document ainda não registrado) | RF-04 | `backend/bootstrap/src/main/resources/application.properties` |
| T08 | `SchemaAlignmentTest` verde após M1/M2 (4 colunas + entidade nova) | RNF-08 | `backend/bootstrap/.../schema/SchemaAlignmentTest.java` |
| T09 | Entidade `DocumentTypeEntity`: `schemaVersion`, `parentTypeId` (+ `@Column`) | RF-01, RF-19 | `backend/metadata/impl/.../entity/DocumentTypeEntity.java` |
| T10 | Entidade `MetadataDefinitionEntity`: `deprecatedAt` | RF-02, RF-13, RF-19 | `backend/metadata/impl/.../entity/MetadataDefinitionEntity.java` |
| T11 | Entidade nova `DocumentTypeSchemaHistoryEntity` (PK composta `typeId+schemaVersion`, `companyId`, `snapshot` JSONB via `@JdbcTypeCode(SqlTypes.JSON)`, `schemaHash`, `createdAt`) | RF-03, RF-26, RNF-01 | `backend/metadata/impl/.../entity/DocumentTypeSchemaHistoryEntity.java` |
| T12 | Entidade `DocumentVersionEntity` (módulo document): `schemaVersion` Integer | RF-04, RF-20 | `backend/document/impl/.../entity/DocumentVersionEntity.java` |

Critério F1: M1/M2 aplicam em Testcontainers; `SchemaAlignmentTest` verde; entidades compilam.

## 4. F2 — Domínio puro (metadata/api)

| ID | Task | RF/RNF/Inv | Caminho |
|---|---|---|---|
| T13 | Records `SchemaSnapshot` e `SchemaFieldSnapshot` (chaves exatas §3.3.1) em `metadata/api` | RF-19, RF-26, Inv (chaves) | `backend/metadata/api/.../domain/SchemaSnapshot.java`, `.../SchemaFieldSnapshot.java` |
| T14 | `SchemaHasher` (SHA-256 canônico, regra 7 do §3.3.1) — unitário, determinístico | RF-26, Inv (hash) | `backend/metadata/api/.../domain/SchemaHasher.java` (impl em `metadata/impl/.../domain/`) |
| T15 | Validadores de profundidade/ciclo: `SchemaParentCycleException` (422 `SCHEMA_PARENT_CYCLE`), `SchemaDepthExceededException` (422 `SCHEMA_DEPTH_EXCEEDED`), `SchemaParentBlockedException` (422 `SCHEMA_PARENT_BLOCKED`), `SchemaOverrideTypeChangeException` (422 `SCHEMA_OVERRIDE_TYPE_CHANGE`), `FieldKeyRetiredException` (409 `FIELD_KEY_RETIRED`), `TypeHasChildrenException` (409 `TYPE_HAS_CHILDREN`) em `metadata/api/exceptions` | RF-22 | `backend/metadata/api/.../exceptions/*.java` |
| T16 | `DocumentType` domain: `schemaVersion`, `parentTypeId`; `MetadataDefinition` domain: `deprecatedAt`, `inherited`, `originTypeId` (derivados) | RF-19 | `backend/metadata/api/.../domain/DocumentType.java`, `.../MetadataDefinition.java` |
| T17 | `DocumentVersion` domain: `schemaVersion` Integer | RF-20 | `backend/document/api/.../domain/DocumentVersion.java` |
| T18 | `TypeChanged` evento: adiciona `schemaVersion` + `schemaHash`; `idempotencyKey()` = `"type:" + typeId + ":schema:v" + schemaVersion` | RF-23 | `backend/metadata/api/.../event/TypeChanged.java` |

Critério F2: records/hash/validadores unitários verdes; `metadata/api` sem dependência de infra (grep `org.quartz|redis|solr|amqp|jakarta.persistence` ⇒ 0).

## 5. F3 — Repositório

| ID | Task | RF/RNF | Caminho |
|---|---|---|---|
| T19 | `MetadataDefinitionRepository.findEffectiveByType(UUID typeId, UUID companyId)` — CTE recursiva, `company_id` em cada nível, ordem `(ordinal, field_key)`, deprecados fora | RF-15, RNF-01, RNF-05 | `backend/metadata/impl/.../repository/MetadataDefinitionRepository.java` |
| T20 | `DocumentTypeRepository` métodos: `findByParentTypeId`, `findDescendants` (CTE com `CYCLE` + corte de profundidade), `findByIdAndCompanyId` (lock support) | RF-08, RF-11, RNF-01 | `backend/metadata/impl/.../repository/DocumentTypeRepository.java` |
| T21 | `DocumentTypeSchemaHistoryRepository`: `findByTypeAndVersion`, `save` (append-only, sem update/delete na app) | RF-27, RF-07 | `backend/metadata/impl/.../repository/DocumentTypeSchemaHistoryRepository.java` |
| T22 | Locks: `PESSIMISTIC_WRITE` (`FOR UPDATE`) em mutação de schema; `PESSIMISTIC_READ` (`FOR SHARE`) em `schemaVersionForWrite`, escopado por `company_id` | RF-24, RNF-06 | repositórios acima (anotações `@Lock`) |
| T23 | `DocumentRepository`/`DocumentVersionRepository`: estampa `schema_version` no write (mesma transação) — ponto único de chamada `schemaVersionForWrite` | RF-06, RNF-07 | `backend/document/impl/.../repository/DocumentVersionRepository.java` + service |

Critério F3: IT `MetadataSchemaHistoryIT` effective query + isolamento por company verde.

## 6. F4 — Serviço

| ID | Task | RF/RNF | Caminho |
|---|---|---|---|
| T24 | `DocumentTypeService.setParent(UUID typeId, UUID parentTypeId)` — validações: auto-pai ⇒ `SCHEMA_PARENT_CYCLE`; pai outro tenant ⇒ 404 anti-oráculo; pai BLOCKED ⇒ `SCHEMA_PARENT_BLOCKED`; ciclo ⇒ `SCHEMA_PARENT_CYCLE`; profundidade `depth(novoPai)+1+altura(descendentes) ≤ 3` ⇒ `SCHEMA_DEPTH_EXCEEDED`; override type-change ⇒ `SCHEMA_OVERRIDE_TYPE_CHANGE` | RF-08..RF-11, RF-19 | `backend/metadata/api/.../service/DocumentTypeService.java` + impl |
| T25 | `attachFields` efetivo: `DocumentType.fields` = lista efetiva (CTE) em `findById`, `create`, `update`; `filter` não carrega fields | RF-15, RF-16 | `backend/metadata/impl/.../service/DocumentTypeServiceImpl.java` |
| T26 | Bump + histórico: `addField`/`updateField`/`removeField`/`setParent` (incl. null) sobem +1; `patchStatus`/`update` (nome/desc/status) não sobem; `create` grava v1 (`fields: []`); cada mutação grava linha de histórico na mesma transação REQUIRED | RF-05, RF-25, RF-27, Inv (bump) | `DocumentTypeServiceImpl` |
| T27 | Cascata de bump: mutação em `T` bumpa `T` + descendentes, uma linha de histórico por tipo bumpado com snapshot efetivo, mesma transação, sob lock | RF-25, RF-05, RNF-06 | `DocumentTypeServiceImpl` + `DocumentTypeRepository.findDescendants` |
| T28 | Tombstone `removeField`: `deprecated_at = NOW()` + `searchable = false`, mantém 204; chave não reutilizável; `addField` mesma chave ⇒ 409 `FIELD_KEY_RETIRED`; remover 2x ou chave inexistente ⇒ 404; herdado ⇒ 404 (sem supressão) | RF-13, RF-14, RF-28 | `DocumentTypeServiceImpl` + `MetadataDefinitionRepository` |
| T29 | `schemaVersionForWrite(UUID typeId)` (lock FOR SHARE, tenant-scoped, 404 se outro tenant) | RF-18, RF-24 | `DocumentTypeServiceImpl` |
| T30 | `findSchemaSnapshot(UUID typeId, int version)` — 404 anti-oráculo se ausente/outra empresa; `schemaVersion NULL` ⇒ 200 com `schemaVersion: null` (lado document) | RF-07, RF-18, RNF-04 | `DocumentTypeServiceImpl` |
| T31 | Override implícito por `field_key`: mesmo `field_type`/`is_multi`/`lookup_type_id` aceito; diferente ⇒ 422 `SCHEMA_OVERRIDE_TYPE_CHANGE`; mutáveis no override = lista ADR-001 §3.6 | RF-09 | `DocumentTypeServiceImpl`/`MetadataDefinition` |

Critério F4: `DocumentTypeServiceImplTest` cobre setParent (ciclo, profundidade, tenant), bump/cascata, tombstone; `MetadataDocumentTypeValidator` inalterado (assinatura `validate(UUID, String, UUID)` preservada — RNF-07).

## 7. F5 — HTTP

| ID | Task | RF/RNF | Caminho |
|---|---|---|---|
| T32 | Rota `PUT /internal/types/{id}/parent` (`TYPE_WRITE`, 200/404/422) + DTO `SetParentDTO` | RF-21, RF-24 | `backend/metadata/web/internal/.../controller/DocumentTypeController.java`, `dto/SetParentDTO.java`, mapper |
| T33 | Rota `GET /internal/types/{id}/schema-history/{version}` (`TYPE_READ`, 200/404) + `SchemaSnapshotResponseDTO` (chaves §3.3.1) + mapper | RF-21, RF-26, RF-07 | controller + `dto/SchemaSnapshotResponseDTO.java` + mapper |
| T34 | `DocumentTypeResponseDTO` expõe `schemaVersion`, `parentTypeId` | RF-21, RF-19 | `dto/DocumentTypeResponseDTO.java` |
| T35 | `FieldResponseDTO` expõe `deprecatedAt`, `inherited`, `originTypeId` | RF-21, RF-19 | `dto/FieldResponseDTO.java` |
| T36 | `ControllerExceptionHandler` (`handleBase`) acrescenta `code` para as 6 novas exceções | RF-22 | `backend/commons/.../exception/ControllerExceptionHandler.java` (ou metadata web advice) |

Critério F5: controller compila; `@HasPermission` em rotas novas (contagem L1); DTOs expõem campos.

## 8. F6 — ITs (5)

| ID | Task | IT | Caminho |
|---|---|---|---|
| T37 | `MetadataSchemaVersionIT` (0 byte alterado, estampa, v1, NULL pré-C-04, deprecado devolvido) | RF-05..07, RNF-02..04 | `backend/bootstrap/src/test/java/.../metadata/MetadataSchemaVersionIT.java` |
| T38 | `MetadataInheritanceIT` (efetivo, override, type-change, ciclo, profundidade, tenant, BLOCKED, delete 409, tumba, ordem, 404 herdado, leitura com ciclo) | RF-08..RF-11, RF-14 | `.../metadata/MetadataInheritanceIT.java` |
| T39 | `MetadataSchemaHistoryIT` (chaves exatas, hash canônico, append-only, backfill v1, 404 anti-oráculo + WARN, tenant, cascata, isolamento company_id) | RF-03, RF-07, RF-25..RF-27, RNF-01 | `.../metadata/MetadataSchemaHistoryIT.java` |
| T40 | `DocumentTypeControllerIT` revisado (rotas novas, `@HasPermission`, DTOs) | RF-21, RF-22 | `.../metadata/DocumentTypeControllerIT.java` |
| T41 | `MetadataFieldTypeIT` expectativa revisada (tumba, 409 `FIELD_KEY_RETIRED`) | RF-13, RF-28 | `.../metadata/MetadataFieldTypeIT.java` |

Critério F6: os 5 ITs verdes; `MetadataDefinitionRepository` effective query provada por IT (SQL nativa não unitária).

## 9. F7 — Fechamento

| ID | Task | — | — |
|---|---|---|---|
| T42 | `./mvnw clean install` verde; contagens (ITs, testes); gates estáticos (V3, sem path hardcoded); `SchemaAlignmentTest` verde; registrar aprendizados no Brain | H1/H2/H6 | `./mvnw clean install` |

## 10. Mapa físico (artefatos novos/alterados)

- **DB**: 2 migrations (M1 metadata, M2 document).
- **metadata/api**: `SchemaSnapshot`, `SchemaFieldSnapshot`, `SchemaHasher`, 6 exceções, `DocumentType`/`MetadataDefinition` (campos), `TypeChanged` (schemaVersion/schemaHash/idempotencyKey), `DocumentTypeService` (+3 métodos).
- **metadata/impl**: 3 entidades novas/alteradas, CTE repository, locks, `DocumentTypeServiceImpl` (setParent, attachFields efetivo, bump, cascata, tombstone, schemaVersionForWrite, findSchemaSnapshot), `SchemaHasher` impl.
- **metadata/web/internal**: controller (+2 rotas), 4 DTOs/mappers, exceções code.
- **document/impl**: `DocumentVersionEntity`/domain (+schemaVersion), estampa no write.
- **bootstrap/test**: 3 ITs novos + 2 revisados + `SchemaAlignmentTest` pinos.
- **commons**: `ControllerExceptionHandler` (code para 6 exceções) — único toque cross-módulo permitido (já existe advice).

## 11. Matriz de dependências (A → B) — resumo

- T04 (gate vermelho) → T05/T06 (migrations) → T08 (gate verde).
- T09/T10/T11/T12 (entidades) → T19/T20/T21 (repositórios) → T24..T31 (serviço).
- T13/T14 (records/hash) → T26/T30 (snapshot) → T33/T38/T39.
- T15 (exceções) → T24/T36.
- T23 (estampa document) depende de T29 (schemaVersionForWrite) e T12.
- T32..T36 (HTTP) depende de T24..T31.
- T37..T41 dependem de T32..T36.

## 12. Riscos e mitigação

| Risco | Mitigação | Task |
|---|---|---|
| FK `ON DELETE RESTRICT` em `parent_type_id` bloqueia delete de tipo pai | `TypeHasChildrenException` 409 antes da FK; FK como segunda barreira; IT `MetadataInheritanceIT` (delete pai 409) | T24, T38 |
| Cascata de bump sob concorrência | lock `PESSIMISTIC_WRITE` em mutação; `PESSIMISTIC_READ` na estampa; mesma transação REQUIRED; RNF-06 | T22, T27, T29, T37 |
| CTE com ciclo na leitura não estoura | CTE com `CYCLE` + corte de profundidade ≤3; tolerado na leitura (RF-08) | T20, T38 |
| `metadata_json` intocável (0 byte) | nenhuma mutation toca a coluna; prova literal em `MetadataSchemaVersionIT` (hash antes/depois) | T26, T37 |
| Compatibilidade retroativa (NULL = pré-C-04) | sem backfill; CHECK `NULL OR >=1`; snapshot ausente ⇒ 404 (nunca 503/fallback) | T06, T30, T37 |
| `TypeChanged` com `schemaVersion` muda `idempotencyKey` | chave = `"type:" + typeId + ":schema:v" + schemaVersion`; nenhum consumer hoje (F12) — seguro | T18, T26 |
| Precondição dura M1 (C-03 não landado) | T03 verifica antes; se ausente, bloquear F1 (dependência declarada) | T03 |
| Override type-change | validação em service + IT | T31, T38 |

## 13. Critério de pronto por fase (verificável)

- F0: `./mvnw clean install` verde; T04 vermelho.
- F1: M1/M2 aplicadas em Testcontainers; `SchemaAlignmentTest` verde; entidades compilam (`mvn compile -pl metadata/impl,document/impl -am`).
- F2: `mvn test -pl metadata/api,metadata/impl` verde; grep infra em `metadata/api` = 0.
- F3: `mvn verify -Dit.test=MetadataSchemaHistoryIT` verde.
- F4: `mvn test -pl metadata/impl -Dtest=DocumentTypeServiceImplTest` verde; `MetadataDocumentTypeValidator` inalterado.
- F5: `mvn compile -pl metadata/web/internal -am` verde; contagem `@HasPermission` × mapeamentos justificada.
- F6: 5 ITs verdes (comando §8).
- F7: `./mvnw clean install` verde; aprendizados no Brain.

## 14. Fora de escopo (§4.2 SPEC)

GIN/filtro (C-05/ADR-003), frontend, reescrever/migrar/revalidar `metadata_json`, supressão de campo herdado por filho, reativação de campo deprecado, versionamento MAJOR/MINOR de documento, UI, permissões, `patchStatus`/`BLOCKED` como bloqueio de escrita, datas/esforços/roadmap, novos bounded contexts, mudança em `commons`/`security`.

## 15. Rollback

- Migrations não são editadas após aplicadas (regra do projeto). Revert = migration nova (amend reverso) em novo ciclo, não edição.
- Ordem de revert: document (M2 — drop coluna) **antes** de metadata (M1 — drop tabela/colunas), respeitando FKs.
- Código: revert por commit; `metadata_json` nunca tocado, então sem perda de dado de negócio.
- Histórico append-only: se revertido, tabela `document_type_schema_history` pode ser dropada; snapshots não são consumidos por nenhum outro módulo hoje (ADR (c) pendente depende deste — não landar (c) antes de confirmar estabilidade).
- `DocumentVersion.schema_version` NULL aceitável (pré-C-04), então drop da coluna não quebra leitura histórica.

## 16. Rastreabilidade (SPEC → PLAN)

### 16.1 RF (28/28)

| RF | Task(s) |
|---|---|
| RF-01 | T05, T09 |
| RF-02 | T05, T10 |
| RF-03 | T05, T11 |
| RF-04 | T06, T12 |
| RF-05 | T26, T27 |
| RF-06 | T23, T29 |
| RF-07 | T30, T39 |
| RF-08 | T20, T24 |
| RF-09 | T31, T38 |
| RF-10 | T24, T38 |
| RF-11 | T20, T24 |
| RF-12 | (FK ON DELETE RESTRICT em T05 + T24 path; IT T38) — sem task de delete novo (já existe) |
| RF-13 | T10, T28, T41 |
| RF-14 | T28, T38 |
| RF-15 | T19, T25 |
| RF-16 | T25, T38 |
| RF-17 | T26, T37 |
| RF-18 | T29, T30, T32, T33 |
| RF-19 | T09, T10, T16, T34, T35 |
| RF-20 | T12, T17 |
| RF-21 | T32, T33, T34, T35 |
| RF-22 | T15, T36 |
| RF-23 | T18, T26 |
| RF-24 | T22, T29, T32 |
| RF-25 | T27, T39 |
| RF-26 | T13, T14, T33, T39 |
| RF-27 | T05, T21, T26 |
| RF-28 | T41 |

### 16.2 RNF (8/8)

| RNF | Task(s) |
|---|---|
| RNF-01 | T05, T19, T39 |
| RNF-02 | T26, T37 |
| RNF-03 | T06, T37 |
| RNF-04 | T30, T37 |
| RNF-05 | T19, T20 |
| RNF-06 | T22, T27, T29 |
| RNF-07 | T23, T24 (validador inalterado) |
| RNF-08 | T04, T08 |

### 16.3 Invariantes (14 cobertos)

Entidade (§3.1): T05/T09/T10/T11/T26/T28/T31. Workflow (§3.2): T05/T26/T27/T28/T29/T30. Todos os 14 invariantes rastreados às tasks acima (nenhum invariante sem task).

## 17. Constraint mapping (plan-gate §1)

| Constraint | Enforcement | Failure mode |
|---|---|---|
| Multi-tenant por company_id em cada nível | CTE filtra `company_id` em `findEffectiveByType` e `findDescendants`; locks escopados | 404 anti-oráculo |
| Profundidade ≤ 3 | validação em `setParent` (altura descendentes) | 422 `SCHEMA_DEPTH_EXCEEDED` |
| Ciclo | detecção em `setParent` + CTE `CYCLE` na leitura | 422 `SCHEMA_PARENT_CYCLE` |
| Override type-change | comparação em service | 422 `SCHEMA_OVERRIDE_TYPE_CHANGE` |
| Chave retirada não reutilizável | `deprecated_at` + UNIQUE permanente; `addField` checa | 409 `FIELD_KEY_RETIRED` |
| Pai de outro tenant | lookup `id AND company_id` ⇒ vazio | 404 byte-idêntico |
| Pai BLOCKED | status check | 422 `SCHEMA_PARENT_BLOCKED` |
| Delete de pai | contagem de filhos + FK RESTRICT | 409 `TYPE_HAS_CHILDREN` |
| Snapshot ausente | sem fallback/reconstrução | 404 + WARN |
| metadata_json intocável | nenhuma mutation toca coluna | prova literal no IT |
| Histórico append-only | sem método update/delete no service | sem endpoint |

## 18. Event lifecycle (plan-gate §3)

Único evento: `TypeChanged` (já existente, modificado — RF-23). Producer: `DocumentTypeServiceImpl` (bump) — T26/T27. Outbox/Broker/Consumer: **N/A** (nenhum consumer hoje; F12 futuro). Justificado em §2.2 SPEC ("mudança segura"). Sem evento novo.

## 19. PLAN-GATE (asserts/plan-gate.md)

| Critério | Status | Evidência |
|---|---|---|
| Traceability 1:1 (SPEC → task) | ✅ | §16.1 (28/28 RF), §16.2 (8/8 RNF), §16.3 (14 invariantes) |
| Constraint mapping | ✅ | §17 |
| Infra bootstrap first | ✅ | F0 (T01–T04) antes de domínio; migrations (F1) antes de entidades |
| Execution graph (Infra → Domain → Data → App → Interface → Integration) | ✅ | F0/F1 → F2 → F3 → F4 → F5 → F6 |
| Critical execution path | ✅ | §1 (F0→…→F7, sem paralelismo útil) |
| 4-task event lifecycle (ou N/A justificado) | ✅ N/A | §18 (TypeChanged já existe, sem consumer) |
| Mandatory ITs de isolamento multi-tenant | ✅ | T37–T41 (5 ITs, tenant em T38/T39) |
| Failure mode testing | ✅ | §12 (6 riscos + failure modes) + ITs |
| Idempotency validation | ✅ | `idempotencyKey` em T18; `TypeChanged` consumers ausentes hoje (N/A justificado) |

## 20. LACUNAS DO SPEC

Nenhuma. SPEC §"Perguntas abertas" declara nenhuma lacuna; §4.2 fecha fora de escopo. Este PLAN não encontrou requisito sem task (RF-12 tem task implícita na FK + IT, anotado).

## 21. NÃO FEITO (por escopo desta delegação)

TASKS.md, código, migration real, edição de PRD/ADR, commits. Nenhum `git`.