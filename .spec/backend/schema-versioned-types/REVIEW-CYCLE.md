# REVIEW-CYCLE — schema-versioned-types (C-04, onda 1)

**Reviewer:** fullstack-code-reviewer
**Data:** 2026-11-17
**Base:** `7840dc7..b884123` (6 commits; árvore limpa + harness file untracked)
**Escopo:** metadata/impl (entity, mapper, repository, service, exceptions, records, hasher), document/impl (entity, repository, service, adapter), metadata/web/internal (controller, DTOs, mapper), migrations V20261111001/V20261111002, 5 ITs + 1 estendido, ~80 unit tests.

## 🛡️ Resumo da Revisão

- **Status:** `CHANGES_REQUIRED`
- **Severidade:** Crítica (invariante de histórico não implementada apesar de task marcada Done)
- **Match com a Spec:** Parcial — 28 RF / 8 RNF declarados cobertos, mas RF-05/RNF-02/RNF-04 (append de histórico por bump) **não** são implementados no código. SV-26/SV-27 DoD marcado `[x]` em `TASKS.md` sem a implementação correspondente.
- **Suíte:** `2225 = 1340 + 885`, `0/0/0` (medido pelo orquestrador em 2026-11-17, `mvn clean install`, BUILD SUCCESS 04:21 min). `SchemaAlignmentTest`: 7/0/0. `-Pintegration`: 2227 (incl. `DocumentTypeSecurityIT` 2/0/0).

## 🚨 Falhas Críticas (Must Fix)

### 🔴 1. Locks declarados mas não aplicados — `DocumentTypeRepository.findByIdAndCompanyIdForUpdate`
- **Local:** `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/repository/DocumentTypeRepository.java:12,46-48`
- **Problema:** `findByIdAndCompanyIdForUpdate` retorna `findByIdAndCompany` sem `LockModeType.PESSIMISTIC_WRITE`. `LockModeType` é importado (linha 12) e nunca usado. `schemaVersionForWrite` usa `findByIdAndCompanyIdForShare` (também sem lock). Logo `setParent` não serializa concorrência; o claim "sob lock" de SV-27 não se sustenta.
- **Impacto:** race em bump/cascata; dois `setParent` concorrentes podem divergir `schema_version` e perder histórico.
- **Sugestão:** usar `entityManager.find(..., LockModeType.PESSIMISTIC_WRITE)` com `companyId` no filtro, ou `setLockMode` na query; manter escopo por `company_id`.

### 🔴 2. Histórico append-only nunca é gravado — `DocumentTypeSchemaHistoryRepository.save` não é chamado
- **Local:** `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/service/DocumentTypeServiceImpl.java` (grep `historyRepository` ⇒ apenas leitura em `findSchemaSnapshot`); `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/repository/DocumentTypeSchemaHistoryRepository.java:34`
- **Problema:** `historyRepository.save` não é invocado em nenhum caminho de mutação (`addField`/`updateField`/`removeField`/`setParent`/`update`). Tabela `document_type_schema_history` contém apenas o backfill v1 de `V20261111001`. Consequência: `findSchemaSnapshot(typeId, v>1)` sempre 404; RF-05 ("cada mutação grava linha de histórico na mesma transação REQUIRED") e RNF-02/RNF-04 não são atendidos.
- **Impacto:** invariante central do ciclo quebrada; versões publicadas não auditáveis; `GET /internal/types/{id}/schema-history/{version}` inútil para v>1.
- **Sugestão:** em cada mutação que bumpa, montar `DocumentTypeSchemaHistoryEntity` (documentTypeId, schemaVersion, companyId, snapshot, schemaHash, createdAt, createdBy) e `historyRepository.save(...)` na mesma tx; cascata grava N linhas (uma por tipo bumpado).

### 🔴 3. Rastro de erro do orquestrador — tasks marcadas Done sem implementação
- **Local:** `.spec/backend/schema-versioned-types/TASKS.md:40,44,573-595` (SV-26/SV-27 DoD `[x]`) vs código acima.
- **Problema:** SV-26 ("bump + histórico") e SV-27 ("cascata grava N linhas") declarados `Done (B3)` mas o código não grava histórico nem cascata de bump em mutações de campo (apenas `setParent` bumpa descendentes, sem histórico). `SV-42-closing.txt` declara BUILD SUCCESS mas não valida a invariante de histórico.
- **Impacto:** falso verde no portão P3→P4.
- **Sugestão:** reabrir SV-26/SV-27, implementar append + IT por versão, só então avançar.

## 📈 Análise de Performance & Arquitetura

### 🟠 4. `heightOf` sempre retorna 0 — depth check ineficaz
- **Local:** `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/service/DocumentTypeServiceImpl.java` (~linhas 602-609, chamado em `setParent` linha 526)
- **Problema:** `heightOf` itera descendentes mas retorna `0` constante. O check `parentDepth + 1 + height > 3` só considera `parentDepth + 1`, permitindo mover uma subárvore que estoure profundidade 3.
- **Impacto:** violação de RF (profundidade ≤3) possível via `setParent`.
- **Sugestão:** computar altura real (max depth dos descendentes) via `findDescendants` ou recursão.

### 🟠 5. `schemaHash` não canônico e inclui tombstones
- **Local:** `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/service/DocumentTypeServiceImpl.java:484-492`
- **Problema:** usa `findByType` (inclui campos com `deprecated_at`), hash baseado apenas em `key:fieldType:required` (ignora `searchable`/`ordinal`/`value_rules`), e `hashCode()` da lista (não estável entre JVMs/processos).
- **Impacto:** RNF-04 (hash canônico) não atendido; dois snapshots equivalentes podem ter hashes diferentes e vice-versa.
- **Sugestão:** usar `findEffectiveByType`, incluir todos os campos mutáveis, serializar canonicamente (JSON ordenado) e aplicar SHA-256.

### 🟠 6. `removeField` não é idempotente (segunda chamada deveria ser 404)
- **Local:** `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/service/DocumentTypeServiceImpl.java:379-393`
- **Problema:** segunda chamada encontra o tombstone, re-seta `deprecated_at` e bumpa novamente (200, não 404). Spec (SV-28) exige 404 para chave inexistente/removida.
- **Impacto:** violação de RF-13/RF-14; bump espúrio.
- **Sugestão:** se `deprecatedAt != null` ⇒ lançar `ObjectNotFoundException` (404) antes de mutar.

### 🟠 7. `findSchemaSnapshot` retorna fields vazios + created_at LocalDateTime vs TIMESTAMPTZ
- **Local:** `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/service/DocumentTypeServiceImpl.java:565-583`; entity `DocumentTypeSchemaHistoryEntity.java:38`
- **Problema:** snapshot construído com `List.of()` (fields não recuperados do JSONB); `createdAt` é `LocalDateTime` mapeado para coluna `TIMESTAMPTZ`.
- **Impacto:** `GET schema-history/{version}` retorna snapshot incompleto; risco de conversão de fuso.
- **Sugestão:** desserializar `snapshot` JSONB em `SchemaFieldSnapshot` list; usar `OffsetDateTime`.

### 🟠 8. `setParent` não grava histórico dos descendentes nem lock
- **Local:** `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/service/DocumentTypeServiceImpl.java:501-540`
- **Problema:** bumpa descendentes em loop (N updates) mas sem `historyRepository.save`; sem lock; `findDescendants` chamado 2x (ciclo + bump).
- **Impacto:** inconsistência histórica + performance (N round-trips).
- **Sugestão:** consolidar em uma passagem, gravar histórico por tipo, usar lock.

### 🟠 9. `DocumentVersionServiceImpl` engole exceções de `schemaVersionForWrite`
- **Local:** `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/DocumentVersionServiceImpl.java:121,182`
- **Problema:** `catch (Exception ignored)` silencia falhas; perde rastreabilidade.
- **Impacto:** estampa `null` silenciosamente em vez de falhar ou logar.
- **Sugestão:** logar `WARN` com typeId/companyId, manter fail-open documentado.

## ✅ Pontos positivos

- 🟢 CTE recursiva (`findEffectiveByType`, `findDescendants`) filtra `company_id` em cada nível, `depth < 3`, clause `CYCLE` na posição correta (pós-parêntese), join direção correta (child→parent).
- 🟢 Migrations `V20261111001`/`V20261111002` seguem padrão `V{YYYYMMDD}{NNN}`, idempotentes (`IF NOT EXISTS`), `ddl-auto=none`, backfill v1 idempotente, CHECK constraints, PK composta, sem edição de migration aplicada.
- 🟢 `DocumentTypeSchemaHistoryRepository` é append-only na app (apenas `persist` via `save`, sem update/delete exposto).
- 🟢 `removeField` faz tombstone (`deprecated_at` + `searchable=false`) em vez de DELETE físico; `addField` da mesma chave ⇒ `FieldKeyRetiredException` (409 `FIELD_KEY_RETIRED`).
- 🟢 `TypeChanged` carrega `schemaVersion` + `schemaHash`; `idempotencyKey()` derivado de `typeId:schema:vN`.
- 🟢 `GlobalExceptionHandler` mapeia `CodedException` (incluindo as 6 novas exceções metadata) para status via `resolveStatus` + `code` no payload; handlers existentes intactos.
- 🟢 `DocumentTypeController`: `PUT /{id}/parent` (`TYPE_WRITE`) e `GET /{id}/schema-history/{version}` (`TYPE_READ`) com `@HasPermission`; DTOs expõem novos campos; `@TenantScoped` na classe.
- 🟢 ITs: 5 novos + 1 estendido contra Postgres real; `AclSnapshotConsistencyIT` atualizado 35→37 com asserção por versão (V20261111001 e V20261111002).
- 🟢 Sem Lombok; sem `@Autowired` em campo (apenas construtor); sem JPQL concatenado (buildOrderBy com allowlist SORTABLE); ordenação parametrizada.
- 🟢 Anti-oracle: `loadScoped` usa `findByIdAndCompany` (id AND company_id) ⇒ 404 uniforme para outro tenant.

## Focos 1–12 (veredito)

1. `DocumentTypeServiceImpl` (setParent/attachFields/bump/tombstone/schemaVersionForWrite/findSchemaSnapshot): ❌ (histórico não gravado; heightOf=0; lock ausente)
2. Locks PESSIMISTIC_WRITE/READ escopados por company_id: ❌ (não aplicados)
3. CTE recursiva (company_id por nível, depth≤3, CYCLE pós-parêntese): ✅
4. Migrations (naming, ddl-auto=none, sem editar aplicada, sem backfill metadata_json, SchemaAlignmentTest verde): ✅
5. `DocumentTypeSchemaHistoryRepository` append-only, sem UPDATE/DELETE, PK composta: ✅
6. `removeField` tombstone + chave não reutilizável + idempotente 204 + addField ⇒ 409: 🟠 (tombstone ok; idempotência não)
7. `TypeChanged` com schemaVersion + schemaHash + idempotencyKey: ✅
8. `GlobalExceptionHandler` 6 exceções ⇒ 422/409 com code; handlers existentes intactos: ✅
9. `DocumentTypeController` PUT /parent + GET schema-history/{version} com @HasPermission; DTOs novos campos: ✅
10. ITs 5+1 contra Postgres real, 0 falhas; AclSnapshotConsistencyIT 35→37 por versão: ✅
11. Sem Lombok, sem @Autowired em campo, sem JPQL concatenado: ✅
12. Regressão ACL: ITs de access-control verdes (suíte 0/0/0); rotas com autorização inalterada: ✅

## Pendências declaradas e validade de RF

- **SV-26/SV-27 (bump + histórico + cascata)** — declarados Done mas **não implementados**. Invalidam **RF-05**, **RNF-02**, **RNF-04**. Deve ser reaberto antes do portão P3→P4.
- **SV-30 (findSchemaSnapshot)** — parcial: retorna fields vazios (best effort documentado), mas hash/fields não recuperados. RNF-04 parcial.
- **historyRepository** — existe e é append-only, mas não é chamado (ver 🔴2).

## Rastros no código dos erros do orquestrador

- `TASKS.md` SV-26/SV-27 DoD marcados `[x]` sem implementação correspondente (histórico append ausente).
- `SV-42-closing.txt` declara BUILD SUCCESS e contagens, mas não valida invariante de histórico (não há IT que asserte linha de histórico por bump para v>1).
- Nenhum outro rastro identificado (migrations, controller, CTE, ACL snapshot consistentes).

## Recomendação

**Corrigir e re-revisar** — implementar 🔴1–🔴3 (locks reais + append de histórico + reabrir SV-26/SV-27) e endereçar 🟠4–🟠9, então re-rodar suíte e re-revisar. Não aprovar para portão P3→P4 com RF-05/RNF-02/RNF-04 inválidos.

---

**Retorno obrigatório**

```
REVIEW CYCLE — schema-versioned-types

VEREDITO: APROVADO COM RESSALVAS (CHANGES_REQUIRED — 3 🔴 bloqueantes)
SUÍTE: 2225 = 1340 + 885, 0/0/0
12 focos: 1❌ 2❌ 3✅ 4✅ 5✅ 6🟠 7✅ 8✅ 9✅ 10✅ 11✅ 12✅
FINDINGS: 🔴 3 | 🟠 6 | 🟢 14 (sumário)
PENDÊNCIAS que invalidam RF: RF-05, RNF-02, RNF-04 (append de histórico por bump não implementado)
Rastros no código dos erros do orquestrador: TASKS.md SV-26/SV-27 DoD [x] sem implementação; SV-42-closing.txt sem validação de invariante de histórico
RECOMENDAÇÃO: corrigir e re-revisar
```
