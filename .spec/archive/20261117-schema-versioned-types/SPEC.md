# SPEC — schema-versioned-types (C-04, onda 1)

> **Fonte congelada:** ADR-002 `accepted` (`.spec/prd/prd-metadados-ricos/ADRs/ADR-002-schema-versionado-e-heranca/ADR.md`), commit `9e9a24f`, e ADR-001 `accepted`. PRD aprovado 2026-10-26 (Q-01 = 406). Este SPEC **transcreve** a interface; não a reabre. EX-01 (`.agents/rules/security-standard.md` §5) permanece vigente e não é tocada.

## 1. Integridade arquitetural

### 1.1 ADRs e dependências

| ADR | Relação | Efeito sobre este ciclo |
|---|---|---|
| ADR-001 `accepted` (`2ba6ec7`) | dependência | colunas de `metadata_definition` copiadas no snapshot; 406 de §3.5; imutabilidade de `updateField`; ponto único `DocumentTypeService.findById` |
| ADR-002 `accepted` (`9e9a24f`) | especificação congelada | toda decisão de B1–B6 |
| ADR (c) (pendente) | dependente deste | consome a definição **efetiva** como allowlist; nenhum índice criado aqui |

### 1.2 Bounded contexts afetados

- `metadata` (owner): `document_type`, `metadata_definition`, `document_type_schema_history`, serviço, controller, DTOs, exceções, repositório.
- `document` (consumer, coluna estampada): `document_versions.schema_version`; **único** ponto de chamada `schemaVersionForWrite`.
- `commons`: sem mudança.
- `security`: sem mudança de permissão (`TYPE_READ`/`TYPE_WRITE`/etc. intocados).

### 1.3 Regras DDD e segurança

- `metadata/api` permanece puro: sem JPA, Quartz, Redis, Solr, RabbitMQ. Novos records/exceções em `metadata/api`.
- `metadata/impl` detém CTE nativa, locks, mappers, entidades.
- `metadata/web/internal` detém controller + DTOs + mappers.
- Multi-tenancy: `company_id` em `document_type_schema_history` (tabela nova, sem exceção nova); toda leitura filtra `company_id` em **cada nível** da CTE; tipo de outro tenant ⇒ 404 byte-idêntico (anti-oráculo).
- Autorização: `@HasPermission("TYPE_READ"|"TYPE_WRITE")` em rotas novas; `TYPE_WRITE` = `{PLATFORM_ADMIN, COMPANY_ADMIN}` (PermissionCatalog linhas 130-133).
- `@TenantScoped` no controller já aplicado; nenhuma rota pública nova.

### 1.4 RF — requisitos funcionais

| ID | Requisito | Âncora ADR-002 |
|---|---|---|
| RF-01 | `document_type` ganha `schema_version INTEGER NOT NULL DEFAULT 1 CHECK (>=1)` e `parent_type_id UUID NULL` (FK `ON DELETE RESTRICT`, CHECK não-auto-pai) + índice `idx_document_type_parent_type_id` | §3.1 |
| RF-02 | `metadata_definition` ganha `deprecated_at TIMESTAMPTZ NULL` | §3.2 |
| RF-03 | Nova tabela `document_type_schema_history` (PK `(document_type_id, schema_version)`, `company_id NOT NULL`, `snapshot JSONB`, `schema_hash CHAR(64)`, FK CASCADE no tipo, retenção permanente, índice por company) | §3.3 |
| RF-04 | `document_versions` ganha `schema_version INTEGER NULL CHECK (NULL OR >=1)` (módulo `document`) | §3.3.4 |
| RF-05 | `create` de tipo grava v1 (`fields: []`) na transação de criação; `addField`, `updateField`, `removeField`, `setParent` (incluindo `null`) sobem +1; `patchStatus` e `update` (nome/descrição/status) **não** sobem; mudança no pai sobe todos os descendentes (cascata) | §2 B1-a, §3.4.6 |
| RF-06 | Toda versão de documento com `document_type_id` não nulo estampa `schema_version` na **mesma transação** do write, sob lock §3.7; sem tipo ⇒ `NULL`; documento pré-C-04 ⇒ `NULL` (sem backfill) | §2 B1-b, §3.3.4 |
| RF-07 | Versão estampada sem linha no histórico ⇒ recurso de snapshot responde **404** corpo igual ao de tipo inexistente/de outro tenant (anti-oráculo), log `WARN schema_action=snapshot_missing`; **nunca** 503, **nunca** fallback ao schema vigente, **nunca** reconstrução. `schema_version NULL` ⇒ 200 com `schemaVersion: null` | §2 B1-c, §3.3.3 |
| RF-08 | Herança parent único; profundidade ≤ 3 tipos contando o próprio (≤ 2 ancestrais); ciclo recusado na escrita (422 `SCHEMA_PARENT_CYCLE`) e tolerado na leitura (CTE com `CYCLE` + corte de profundidade) | §2 B2, §3.4.2, §3.4.3 |
| RF-09 | Override implícito por `field_key`: mesmo `field_type`/`is_multi`/`lookup_type_id` aceito; qualquer um diferente ⇒ 422 `SCHEMA_OVERRIDE_TYPE_CHANGE`; mutáveis no override = mesma lista do ADR-001 §3.6 | §2 B2-a, §3.4.4 |
| RF-10 | Pai de outro tenant ⇒ 404 byte-idêntico; pai `BLOCKED` ⇒ 422 `SCHEMA_PARENT_BLOCKED` (herança existente continua valendo); auto-pai ⇒ 422 `SCHEMA_PARENT_CYCLE` | §3.4.1, §2 B2-c |
| RF-11 | Profundidade checada na subárvore: `depth(novoPai)+1+altura(descendentes)` ≤ 3; estourar ⇒ 422 `SCHEMA_DEPTH_EXCEEDED` | §3.4.2 |
| RF-12 | `delete` de tipo que é pai ⇒ 409 `TYPE_HAS_CHILDREN`; FK `ON DELETE RESTRICT` como segunda barreira; apagar filho livre | §2 B2-d |
| RF-13 | `removeField` deixa de ser DELETE físico: marca `deprecated_at = NOW()` + força `searchable = false`, mantém 204; chave não reutilizável (UNIQUE permanece); `addField` da mesma chave ⇒ 409 `FIELD_KEY_RETIRED`; remover duas vezes ou chave inexistente ⇒ 404 | §2 B3, §3.5.1, §3.5.2 |
| RF-14 | `removeField` sobre chave herdada (só existe em ancestral) ⇒ 404; remover no filho exige remover no pai (sem supressão nesta onda) | §3.4.4 |
| RF-15 | Definição efetiva via `MetadataDefinitionRepository.findEffectiveByType(UUID typeId, UUID companyId)` (CTE recursiva, `company_id` em cada nível, ordem `(ordinal, field_key)`), consumida **apenas** por `DocumentTypeServiceImpl.attachFields` (único ponto de leitura de definição); `findByType` (próprias) permanece para mutações/UI | §3.4.5 |
| RF-16 | `DocumentType.fields` passa a ser a lista **efetiva** em todas as leituras (`findById`, `create`, `update`); `filter` não carrega fields; validador (`MetadataDocumentTypeValidator`) **não muda** — continua `typeService.findById` + `getFields()` | §3.4.5 |
| RF-17 | Campos deprecados **não** entram no schema efetivo nem no snapshot novo; valor antigo fica em `metadata_json` e é devolvido sem filtro; snapshot da versão estampada traz o campo com label/tipo da época | §3.5.3, §3.5.4 |
| RF-18 | `DocumentTypeService` ganha `setParent(UUID, UUID)`, `findSchemaSnapshot(UUID, int)`, `schemaVersionForWrite(UUID)` (§3.6.1) | §3.6.1 |
| RF-19 | `DocumentType` ganha `schemaVersion`, `parentTypeId`; `MetadataDefinition` ganha `deprecatedAt`, `inherited`, `originTypeId` (derivados, sem coluna extra); records `SchemaSnapshot`/`SchemaFieldSnapshot` (chaves de §3.3.1) | §3.6.2 |
| RF-20 | `DocumentVersion` (domínio + entidade) ganha `schemaVersion` (Integer) | §3.6.3 |
| RF-21 | Rotas novas: `PUT /internal/types/{id}/parent` (`TYPE_WRITE`, 200/404/422) e `GET /internal/types/{id}/schema-history/{version}` (`TYPE_READ`, 200/404); `DocumentTypeResponseDTO` expõe `schemaVersion`, `parentTypeId`; `FieldResponseDTO` expõe `deprecatedAt`, `inherited`, `originTypeId` | §3.6.4 |
| RF-22 | Exceções novas: `SchemaParentCycleException` (422 `SCHEMA_PARENT_CYCLE`), `SchemaDepthExceededException` (422 `SCHEMA_DEPTH_EXCEEDED`), `SchemaParentBlockedException` (422 `SCHEMA_PARENT_BLOCKED`), `SchemaOverrideTypeChangeException` (422 `SCHEMA_OVERRIDE_TYPE_CHANGE`), `FieldKeyRetiredException` (409 `FIELD_KEY_RETIRED`), `TypeHasChildrenException` (409 `TYPE_HAS_CHILDREN`); `handleBase` acrescenta `code` para elas | §3.6.5 |
| RF-23 | `TypeChanged` passa a carregar `schemaVersion` e `schemaHash` derivado do snapshot (§3.3.1 regra 7); `idempotencyKey()` = `"type:" + typeId + ":schema:v" + schemaVersion` | §3.6.6 |
| RF-24 | Locks: `PESSIMISTIC_WRITE` (`FOR UPDATE`) em mutação de schema; `PESSIMISTIC_READ` (`FOR SHARE`) em `schemaVersionForWrite`, sempre escopado por `company_id` (tipo de outro tenant ⇒ 404) | §3.7 |
| RF-25 | Cascata de bump: mutação em `T` bumpa `T` + descendentes, gravando uma linha de histórico por tipo bumpado com o seu snapshot efetivo, mesma transação | §3.4.6 |
| RF-26 | Snapshot JSONB com chaves exatas de §3.3.1 (`schemaVersion, documentTypeId, parentTypeId, capturedAt, fields[]`; por campo `fieldKey,label,fieldType,isRequired,isMulti,ordinal,groupKey,searchable,lookupTypeId,options,valueRules,originTypeId,overridden`); = schema efetivo achatado, ordem `(ordinal, fieldKey)`, deprecados fora; `schema_hash` = SHA-256 canônico (regra 7) em coluna; `capturedAt` ISO-8601 UTC ms = `created_at` | §3.3.1 |
| RF-27 | Histórico append-only: `UPDATE`/`DELETE` pela aplicação proibidos (sem método de serviço); `ON DELETE CASCADE` no tipo; retenção permanente enquanto o tipo existir | §3.3 |
| RF-28 | `MetadataFieldTypeIT` muda expectativa: `removeField` deixa tumba (`deprecated_at` preenchido, `searchable=false`), campo sai do efetivo, `addField` da mesma chave ⇒ 409 `FIELD_KEY_RETIRED` | §3.8.3 |

### 1.5 RNF — não funcionais

| ID | Requisito |
|---|---|
| RNF-01 | Isolamento multi-tenant: `company_id` em `document_type_schema_history`; CTE filtra `company_id` em cada nível; sem vazamento cross-tenant (provado por IT) |
| RNF-02 | `metadata_json` **nunca** é alterado por mutação de schema (0 byte alterado — prova literal em `MetadataSchemaVersionIT`) |
| RNF-03 | Sem backfill de `document_versions.schema_version` (NULL = pré-C-04) |
| RNF-04 | Sem reconstrução de snapshot ausente e sem 503 (fail-closed sem indisponibilidade transitória) |
| RNF-05 | Profundidade materializada (`depth`) proibida; `override_of` proibido; view materializada/cache proibidos |
| RNF-06 | Concorrência: estampa corresponde às regras aplicadas (lock §3.7) |
| RNF-07 | Compatibilidade: `DocumentTypeValidator.validate(UUID, String, UUID)` não muda de assinatura; 3 pontos de escrita intactos |
| RNF-08 | `SchemaAlignmentTest` verde para 4 colunas novas + entidade nova + pinos `CRITICAL_COLUMNS` |

## 2. Modelo de dados e eventos

### 2.1 ERD (alterações)

```
document_type (+schema_version, +parent_type_id)
  1 ──< metadata_definition (+deprecated_at)
  1 ──< document_type_schema_history (PK type_id, schema_version; company_id)
  1?──  document_type (parent, ON DELETE RESTRICT)
document_versions (+schema_version, NULL)
```

### 2.2 Event Registry

| Evento | Mudança | Consumidor |
|---|---|---|
| `TypeChanged` | adiciona `schemaVersion`; `schemaHash` = hash do snapshot; `idempotencyKey` = `"type:" + typeId + ":schema:v" + schemaVersion` | nenhum hoje (F12); mudança segura |

Nenhum evento novo. Nenhum consumer novo.

### 2.3 Migrations (B4)

- **M1** `backend/metadata/dbupdate/src/main/resources/db/migration/metadata/V20261111001__metadata_schema_version_and_inheritance.sql` (DDL §3.1–§3.3 + backfill v1 idempotente).
- **M2** `backend/document/dbupdate/src/main/resources/db/migration/document/V20261111002__document_version_schema_version.sql` (coluna + CHECK; sem backfill).
- Ordem de aplicação: metadata **antes** de document. `ddl-auto=none` preservado. Sem editar migration aplicada.
- Precondição dura: M1 assume colunas do ADR-001 (`value_rules`, `searchable`, `ordinal`, `group_key`, `lookup_type_id`, `is_multi`) criadas por `V20261029001__metadata_rich_fields.sql`. Se C-03 não tiver landado, o backfill quebra — dependência declarada, não flexibilidade.

### 2.4 Contrato HTTP (rotas novas + existentes relevantes)

| Verbo | Rota | Permissão | Corpo | Resposta |
|---|---|---|---|---|
| `PUT` | `/internal/types/{id}/parent` | `TYPE_WRITE` | `{"parentTypeId":"<uuid>"\|null}` | 200 `DocumentTypeResponseDTO` |
| `GET` | `/internal/types/{id}/schema-history/{version}` | `TYPE_READ` | — | 200 `SchemaSnapshotResponseDTO` (chaves §3.3.1) / 404 anti-oráculo |
| `GET` | `/internal/types/{id}` | `TYPE_READ` | — | 200 (agora expõe `schemaVersion`, `parentTypeId`) |
| `POST`/`PUT`/`DELETE` | `/internal/types/{id}/fields[/{key}]` | `TYPE_WRITE` | existentes | 201/200/204 (removeField agora tumba) |

`getParent` **não** tem rota dedicada: `parentTypeId` vem em `DocumentTypeResponseDTO` via `findById` (ADR-002 §3.6.4). `attachFields` é método interno (`DocumentTypeServiceImpl`), não endpoint.

## 3. Qualidade e testabilidade

### 3.1 Invariantes de entidade

- `schema_version >= 1` em `document_type` e no histórico; `NULL OR >=1` em `document_versions`.
- `parent_type_id <> id` (CHECK).
- `deprecated_at IS NULL ⇒ campo vivo`; preenchido ⇒ tumba (fora do efetivo, chave ocupada).
- `searchable = false` quando `deprecated_at` preenchido.
- `override` não altera `field_type`/`is_multi`/`lookup_type_id`.
- Profundidade ≤ 3 (validada na escrita, não materializada).
- Snapshot chaves exatas (§3.3.1); `schema_hash` = SHA-256 canônico.

### 3.2 Invariantes de workflow

- Bump grava linha de histórico na **mesma transação** REQUIRED da mutação; `create` grava v1.
- Nenhum bump sem linha de histórico.
- Cascata grava uma linha por tipo bumpado.
- `removeField` não apaga linha; `deleteByType` (exclusão do tipo) permanece apagando tudo.
- Estampa ocorre sob lock §3.7, nunca fora da transação do write.

### 3.3 Estratégia de testes

Todos em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/`, estendendo `AbstractIT` (PostgreSQL real via Testcontainers):

| IT | Prova obrigatória |
|---|---|
| `MetadataSchemaVersionIT` | 0 byte alterado (hash/estampa/contagem idênticos antes/depois de add/update/remove/setParent); 0 UPDATE em `metadata_json`; versão nova recebe schema novo, antiga mantém antigo; create grava v1; primeiro addField produz v2; patchStatus/update nome não bumpa; doc sem tipo ⇒ NULL; fixture pré-C-04 lido com `schemaVersion: null` sem 503/fallback; valor de campo deprecado preenchido devolvido |
| `MetadataInheritanceIT` | herança no efetivo + validador exige herdado; override vence marcado sem duplicata; type-change 422; ciclo 422 + banco sem vínculo; profundidade 3 aceita / 4ª 422 incluindo re-parent; pai outro tenant 404 byte-idêntico; pai BLOCKED 422 sem cascata; delete pai 409; tumba do pai sai do filho + bump; ordem `(ordinal, field_key)`; update/remove de herdado 404; leitura com ciclo não estoura |
| `MetadataSchemaHistoryIT` | chaves exatas do snapshot + ordem; hash canônico muda com searchable/ordinal/value_rules; append-only; backfill v1; versão estampada sem linha ⇒ 404 sem fallback + WARN + anti-oráculo; tipo outro tenant 404; cascata cria linha para pai e filho; isolamento por company_id |
| `DocumentTypeControllerIT` (revisado) | rotas novas com contrato real, `@HasPermission`, DTOs expondo novos campos |
| `MetadataFieldTypeIT` (ADR-001, expectativa revisada) | removeField deixa tumba (`deprecated_at` preenchido, `searchable=false`), campo some do efetivo, addField da mesma chave ⇒ 409 `FIELD_KEY_RETIRED` |

Gate estático: `SchemaAlignmentTest` verde para 4 colunas novas + entidade nova + pinos `CRITICAL_COLUMNS`.

Unitários: `DocumentTypeServiceImplTest` cobre setParent (ciclo, profundidade, tenant), bump/cascata, tombstone; `MetadataDefinitionRepository` effective query testada via IT (SQL nativa não unitária).

## 4. Estrutura e escopo

### 4.1 Domínio claro

- Módulo owner: `metadata`. Módulo consumidor (coluna): `document`.
- Sem novo bounded context. Sem mudança em `commons`.

### 4.2 Fora de escopo (declarado)

Tudo de C-05 (ADR-003: GIN, filtro), frontend, e residuais declarados (`S-2`, `R-12`, `R-14`, `Q-04`, `Q-05`, `R-07`, `S-8`, `F-1`). Além disso, explicitamente fora: reescrever/migrar/revalidar `metadata_json`; supressão de campo herdado por filho; reativação de campo deprecado; versionamento MAJOR/MINOR de documento; UI; permissões; `patchStatus`/`BLOCKED` como bloqueio de escrita; datas/esforços/roadmap.

### 4.3 Single file

Este SPEC é o único artefato de especificação deste ciclo. PLAN/TASKS não foram gerados.

## Perguntas abertas

Nenhuma lacuna do ADR-002 foi encontrada que exija decisão adicional para escrever este SPEC. Itens não cobertos pelo ADR estão listados em §4.2 (fora de escopo), não em aberto.

## Fatos verificados (comando + arquivo:linha)

1. `document_type` não tem `schema_version`/`parent_type_id` — grep `schema_version` em `backend` ⇒ 0; entity `DocumentTypeEntity` colunas confirmadas (`backend/metadata/impl/.../entity/DocumentTypeEntity.java:15-37`).
2. `document_type_schema_history` não existe — `find backend -name '*schema*history*'` ⇒ vazio.
3. `document_versions.schema_version` não existe — grep `schema_version` em `backend/document` ⇒ 0.
4. `MetadataDefinitionRepository` assinaturas confirmadas (`findByType`, `existsByTypeAndKey`, `existsByLookupTypeId`, `deleteByType`) — `backend/metadata/impl/.../repository/MetadataDefinitionRepository.java:20,30,41,78,88`.
5. `DocumentTypeService` não tem `setParent`/`getParent`/`attachFields` — grep ⇒ 0 (`backend/metadata/api/.../service/DocumentTypeService.java`).
6. `SchemaAlignmentTest` cobre `document_type` e `metadata_definition` — `backend/bootstrap/.../schema/SchemaAlignmentTest.java:98-99`.
7. `DocumentTypeController` expõe 10 rotas (create, filter, findById, update, patchStatus, delete, addField, updateField, removeField) sem pai/histórico — `backend/metadata/web/internal/.../controller/DocumentTypeController.java:72,89,106,119,157,171,184,211,231`.
8. `PermissionCatalog`: `TYPE_READ`/`TYPE_WRITE`/`TYPE_BLOCK`/`TYPE_DELETE` existem; `TYPE_WRITE` = `all` (inclui COMPANY_ADMIN) — `backend/security/impl/.../permission/PermissionCatalog.java:130-133`.

## SPEC-GATE

- Critério 1 (integridade arquitetural): ✅ ADRs citados, DDD respeitado, segurança/IAM preservados, multi-tenancy mantido.
- Critério 2 (modelo de dados e eventos): ✅ ERD, Event Registry (`TypeChanged`), migrations (2 arquivos), contrato HTTP.
- Critério 3 (qualidade e testabilidade): ✅ invariantes de entidade/workflow, estratégia de testes com 5 ITs nomeados.
- Critério 4 (estrutura e escopo): ✅ single file, domínio claro, fora de escopo declarado.

## Não feito (por escopo desta delegação)

PLAN, TASKS, código, migration real, edição de PRD/ADR. Nenhum commit.
