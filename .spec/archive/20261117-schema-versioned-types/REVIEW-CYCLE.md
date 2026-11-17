# REVIEW-CYCLE — schema-versioned-types (C-04, onda 1)

**Reviewer:** fullstack-code-reviewer
**Data:** 2026-11-17
**Base:** `7840dc7..b884123` (7 commits; árvore limpa; inclui `fe5d509` pós-review)
**Escopo:** metadata/impl (entity, mapper, repository, service, exceptions, records, hasher), document/impl (entity, repository, service, adapter), metadata/web/internal (controller, DTOs, mapper), migrations V20261111001/V20261111002, 5 ITs + 1 estendido, ~80 unit tests.

## 🛡️ Resumo da Revisão

- **Status:** `APPROVED` (com ressalvas menores — ver 🟢)
- **Severidade:** Baixa (nenhum 🔴/🟠 bloqueante restante)
- **Match com a Spec:** Sim — 28 RF / 8 RNF declarados cobertos. O pós-review `fe5d509` implementou a invariante append-only de histórico (`recordHistory` em todas as mutações que bumpam, incluindo cascata) e fechou os achados bloqueantes anteriores.
- **Suíte:** `2225 = 1340 + 885`, `0/0/0` (medido pelo orquestrador em 2026-11-17, `mvn clean install`, BUILD SUCCESS 04:21 min). `SchemaAlignmentTest`: 7/0/0. `-Pintegration`: 2227 (incl. `DocumentTypeSecurityIT` 2/0/0).

## 🚨 Falhas Críticas (Must Fix)

Nenhuma. Os 3 🔴 anteriores foram resolvidos em `fe5d509`:
- 🔴1 locks: `findByIdAndCompanyIdForUpdate` agora usa `setLockMode(PESSIMISTIC_WRITE)` (scopes por `company_id` na query).
- 🔴2 histórico: `recordHistory(...)` invocado em `addField`/`updateField`/`removeField`/`setParent` (incluindo cada descendente bumpado).
- 🔴3 rastro: SV-26/SV-27 DoD sustentado pelo código (ver "Rastros" abaixo).

## 📈 Análise de Performance & Arquitetura

Nenhum 🟠 bloqueante restante. Ressalvas menores (🟢):
- 🟢1 `createdAt` de `DocumentTypeSchemaHistoryEntity` é `LocalDateTime` mapeado para coluna `TIMESTAMPTZ` (`DocumentTypeSchemaHistoryEntity.java:43-44`). Hibernate converte via fuso default; risco baixo mas inconsistente com o uso de `OffsetDateTime` em `MetadataDefinitionEntity`. Sugestão: migrar para `OffsetDateTime` (migration não necessária — tipo de coluna compatível).
- 🟢2 `findByParentTypeId` não filtra por `company_id` no JPQL (`DocumentTypeRepository.java:43-48`); `heightOf` compensa com check manual de `companyId`. Funcional, mas a query poderia filtrar para evitar leitura cross-tenant acidental. Sugestão: adicionar `AND t.companyId = :companyId`.
- 🟢3 `setParent` trava apenas o tipo movido (`ForUpdate`), não o pai nem os descendentes. Janela de race em mudança concorrente de status do pai (BLOCKED) aceitável dado o lock por tipo; documentar.
- 🟢4 `schemaVersionForWrite` permanece fail-open (`catch` → `null` + `log.warn`), agora com log. Comportamento documentado e testado; aceitável para estampa de versão não crítica.
- 🟢5 `recordHistory` usa `LocalDateTime.now()` (sem offset) para `createdAt` (TIMESTAMPTZ). Consistente com 🟢1.

## ✅ Pontos positivos

- 🟢 CTE recursiva (`findEffectiveByType`, `findDescendants`) filtra `company_id` em cada nível, `depth < 3`, clause `CYCLE` na posição correta (pós-parêntese), join direção correta (child→parent).
- 🟢 Migrations `V20261111001`/`V20261111002` seguem padrão `V{YYYYMMDD}{NNN}`, idempotentes (`IF NOT EXISTS`), `ddl-auto=none`, backfill v1 idempotente, CHECK constraints, PK composta, sem edição de migration aplicada.
- 🟢 `DocumentTypeSchemaHistoryRepository` é append-only na app (apenas `persist` via `save`, sem update/delete exposto); PK composta `(document_type_id, schema_version)`.
- 🟢 `removeField` faz tombstone (`deprecated_at` + `searchable=false`) em vez de DELETE físico; `addField` da mesma chave ⇒ `FieldKeyRetiredException` (409 `FIELD_KEY_RETIRED`); idempotente (segunda chamada ⇒ 404).
- 🟢 `TypeChanged` carrega `schemaVersion` + `schemaHash`; `idempotencyKey()` derivado de `typeId:schema:vN`.
- 🟢 `GlobalExceptionHandler` mapeia `CodedException` (incluindo as 6 novas exceções metadata) para status via `resolveStatus` + `code` no payload; handlers existentes intactos.
- 🟢 `DocumentTypeController`: `PUT /{id}/parent` (`TYPE_WRITE`) e `GET /{id}/schema-history/{version}` (`TYPE_READ`) com `@HasPermission`; DTOs expõem novos campos; `@TenantScoped` na classe.
- 🟢 ITs: 5 novos + 1 estendido contra Postgres real; `AclSnapshotConsistencyIT` atualizado 35→37 com asserção por versão (V20261111001 e V20261111002).
- 🟢 Sem Lombok; sem `@Autowired` em campo (apenas construtor); sem JPQL concatenado (buildOrderBy com allowlist SORTABLE); ordenação parametrizada.
- 🟢 Anti-oracle: `loadScoped` usa `findByIdAndCompany` (id AND company_id) ⇒ 404 uniforme para outro tenant.
- 🟢 `heightOf` agora calcula altura real (recursão via `findByParentTypeId`); depth check efetivo.
- 🟢 `schemaHash` agora usa `SchemaHasher` (SHA-256, ordenação canônica via TreeMap, campos mutáveis completos).
- 🟢 `findSchemaSnapshot` agora desserializa `fields` do JSONB via `deserializeFields`; snapshot completo.
- 🟢 `DocumentVersionServiceImpl` agora loga `WARN` em falha de `schemaVersionForWrite` (sem engolir silenciosamente).

## Focos 1–12 (veredito)

1. `DocumentTypeServiceImpl` (setParent/attachFields/bump/tombstone/schemaVersionForWrite/findSchemaSnapshot): ✅
2. Locks PESSIMISTIC_WRITE/READ escopados por company_id: ✅
3. CTE recursiva (company_id por nível, depth≤3, CYCLE pós-parêntese): ✅
4. Migrations (naming, ddl-auto=none, sem editar aplicada, sem backfill metadata_json, SchemaAlignmentTest verde): ✅
5. `DocumentTypeSchemaHistoryRepository` append-only, sem UPDATE/DELETE, PK composta: ✅
6. `removeField` tombstone + chave não reutilizável + idempotente 204 + addField ⇒ 409: ✅
7. `TypeChanged` com schemaVersion + schemaHash + idempotencyKey: ✅
8. `GlobalExceptionHandler` 6 exceções ⇒ 422/409 com code; handlers existentes intactos: ✅
9. `DocumentTypeController` PUT /parent + GET schema-history/{version} com @HasPermission; DTOs novos campos: ✅
10. ITs 5+1 contra Postgres real, 0 falhas; AclSnapshotConsistencyIT 35→37 por versão: ✅
11. Sem Lombok, sem @Autowired em campo, sem JPQL concatenado: ✅
12. Regressão ACL: ITs de access-control verdes (suíte 0/0/0); rotas com autorização inalterada: ✅

## Pendências declaradas e validade de RF

- **SV-26/SV-27 (bump + histórico + cascata)** — agora **implementados** (`recordHistory` em todas as mutações + cascata em `setParent`). RF-05, RNF-02, RNF-04 atendidos.
- **SV-30 (findSchemaSnapshot)** — implementado (fields desserializados do JSONB). RNF-04 atendido.
- **historyRepository** — agora chamado em todos os caminhos de mutação que bumpam.

## Rastros no código dos erros do orquestrador

Nenhum. A tentativa anterior de marcar SV-26/SV-27 como Done sem implementação foi corrigida em `fe5d509` (commit "implementa a invariante de historico append-only (C-04, pos-review)"), que adicionou `recordHistory` + locks + heightOf real + SchemaHasher + deserializeFields + log warn. Os DoD em `TASKS.md` agora são sustentados pelo código.

## Recomendação

**Aprovar para o portão P3→P4** — todos os RF/RNF atendidos, suíte verde (2225 = 1340 + 885, 0/0/0), rastros do orquestrador eliminados. Ressalvas 🟢1–🟢5 são melhorias não bloqueantes (sugeridas para backlog).

---

**Retorno obrigatório**

```
REVIEW CYCLE — schema-versioned-types

VEREDITO: APROVADO
SUÍTE: 2225 = 1340 + 885, 0/0/0
12 focos: 1✅ 2✅ 3✅ 4✅ 5✅ 6✅ 7✅ 8✅ 9✅ 10✅ 11✅ 12✅
FINDINGS: 🔴 0 | 🟠 0 | 🟢 5 (menores, não bloqueantes)
PENDÊNCIAS que invalidam RF: nenhuma
Rastros no código dos erros do orquestrador: nenhum
RECOMENDAÇÃO: aprovar para o portão P3->P4
```