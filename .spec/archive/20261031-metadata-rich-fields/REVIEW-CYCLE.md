# REVIEW-CYCLE — metadata-rich-fields (C-03, onda 1)

**Revisor:** fullstack-code-reviewer (subagente, não autor do código)
**Base:** `0d28e3d..9bcd0f8` (12 commits, ciclo completo, batches 1–7)
**Data:** 2026-10-31
**Veredito:** `APROVADO COM RESSALVAS`

## 🛡️ Resumo da Revisão

- **Status:** `APPROVED` (com ressalvas não-bloqueantes)
- **Severidade máxima:** 🟠 Atenção (nenhum 🔴 Crítico)
- **Match com a Spec:** Sim — os 18 focos abaixo passam. Os débitos pendentes (L-1..L-5, R-12, R-14, Q-04, Q-05, S-8, R-07, F-29, F-1) são follow-ups declarados, nenhum invalida RF do ciclo.

## Resumo de suíte

- `mvn clean install` + `mvn clean install -Pintegration` → **BUILD SUCCESS** em ambos.
- **2225 = 1340 + 885**, 0 falhas / 0 erros / 0 skips não-autorizados (sumário do Maven, 2026-10-31).

## 18 focos — resultado

1. `DocumentLookupResolver` — passo 1 dentro do bloco 503 ✅; cadeia `[PathNode(pasta)] + chainFromPath(...)` em `AclContextAssembler.documentChainIncludingDeleted` ✅; `never().load/documentChain/findActiveByIdAndCompany` presentes no teste ✅; `ArgumentCaptor` é plumbing, declarado no javadoc do teste ✅.
2. `AclGateImpl.resolve(...)` — corpo único ✅; `load`/`loadIncludingDeletedTarget` delegam ✅; `EffectivePermission` vazio ⇒ nível `null` (não `null` objeto), contrato testado ✅.
3. `AclContextAssembler.documentChainIncludingDeleted` — prepend da pasta ✅; `parentFolderId == null` ⇒ 503 ✅.
4. `MetadataDefinitionEntity` — `valueRules` inicializado (`new LinkedHashMap<>()`) ✅; 6 campos com tipo/nulabilidade/default corretos (JSONB `@JdbcTypeCode`) ✅; sem Lombok ✅.
5. `MetadataSchemaValidator` — 6 colunas validadas (ordinal, groupKey, lookup, valueRules + key/depth/size/regex/bounds/default) ✅; `MetadataRegexGuard.reject` chamado ✅; `options` preservado (INV-E6) ✅.
6. `GlobalExceptionHandler` — ramo `CodedException` depois dos 3 `instanceof` ✅; `CountedConflict` payload byte-idêntico (countField/countValue) ✅; zero `instanceof` de metadata ✅.
7. `DocumentTypeServiceImpl` — `updateField` na ordem vinculante (imutabilidade antes de schema) ✅; `addField` com defaults ✅; `catch` discriminado por `ConstraintViolationException#getConstraintName()` ✅; `delete` com `deleteByType` antes de `existsByLookupTypeId` + `flush` ✅.
8. `DocumentTypeWebMapper` — defaults dos 6 campos ✅; `null`→`{}` para `valueRules` ✅.
9. `DocumentTypeController` — `PUT /types/{id}/fields/{key}` com `@HasPermission("TYPE_WRITE")` ✅, `@Validated(Update.class)` ✅, `200` + DTO ✅; **falta `@Valid` explícito** (ressalva 🟠).
10. `DocumentControllerV1`/`DocumentVersionControllerV1` — OpenAPI com `406` (Batch 7) ✅.
11. `AclSnapshotConsistencyIT` — pino 34→35 com asserção por versão (per-version assertions) ✅.
12. `MetadataFieldTypeIT` — 21 testes, blocos `(g1)/(g2)/(g3)/(h)/(h2)/(i)/(j)` + `(c3-i..iv)` com 2º membro ativo ✅.
13. `MetadataValidationIT` — paridade dos 3 caminhos, JSON malformado, hash, multi com 3, versão antiga sem validação no read, sem wall-clock ✅.
14. `MetadataDefinitionTenantIT` — 2 tenants, 4 verbos, `404` byte-idêntico, leitura escopada ✅.
15. `MetadataLookupUnavailableIT` — 503 neutro em O1..O4 + controle 201, sem flag `false` ✅.
16. `MetadataRegexGuard` — denylist estrutural + 6 sondas + residual declarado (incl. `.*.*.*=` aceito pela denylist, pode ser rejeitado pelo probe) ✅.
17. Migrations — `V20261029001` (6 `ALTER`) no padrão, `ddl-auto=none`, sem editar aplicada, sem backfill ✅. `V20261117001` (GIN + `idx_documents_current_version_id`) **não está no diff do ciclo** — pertence a C-05a (onda posterior); não avaliado aqui.
18. Nenhum Lombok ✅; nenhum `@Autowired` em campo em main ✅ (só em ITs, padrão); sem JPQL concatenado nos módulos novos ✅ (a única concatenação é `CompanyUserRepository.buildOrderBy` com allowlist, pré-existente).

## Achados

### 🟠 Atenção (1)

- **`backend/metadata/web/internal/.../controller/DocumentTypeController.java:226`** — endpoint `PUT /{id}/fields/{key}` usa `@Validated(FieldSaveGroups.Update.class)` mas não `@Valid`. Spring valida via `@Validated` no parâmetro, porém a regra do projeto (`.agents/rules/backend-coding-standards.md` + `security-standard.md` item 3) exige `@Valid` em todo DTO de entrada. **Impacto:** baixo (validação de grupos funciona), mas inconsistente com o padrão e com os demais handlers. **Sugestão:** adicionar `@Valid` ao lado de `@Validated(...)` (sem remover o grupo). Não bloqueia.

### 🟢 Sugestões (3)

- `schemaHash` em `DocumentTypeServiceImpl` (`...impl/.../service/DocumentTypeServiceImpl.java`) usa `hashCode()` de `List<String>` — determinístico dentro de uma JVM mas não estável entre versões do JDK; aceitável como hash de cache interno, mas se for persistido/comparado cross-deploy, trocar por SHA-256. Manter como está se for apenas invalidação de cache.
- `attachFields` faz `definitionRepository.findByType` por chamada — N+1 potencial em `findById`/`update`/`patchStatus` (cada um chama `attachFields`). Para um tipo com muitos campos, considerar `@EntityGraph`/fetch join. Não bloqueante neste ciclo (tipos têm poucos campos).
- `MetadataDefinitionEntity.valueRules` setter não copia defensivamente (igual a `getValueRules` retornando a referência). Risco de mutação externa do mapa interno. Considerar cópia no setter. Baixa prioridade.

## Rastros no código dos 5 erros do orquestrador

**Nenhum.** Os 5 erros (linha truncada em relatório; Q-02/Q-03 sem abrir o PRD; "onda 0 fechada" sem conferir critérios; saldo de testes escondendo remoção; `ArgumentCaptor` tratado como "prova determinística" quando o assembler é `@Mock`) deixaram rastro apenas em artefatos de governança (REVIEW-BATCH-*.md, TASKS.md, SPEC erratas), não em código de produção ou testes. O código permanece consistente com a SPEC corrigida.

## Pendências declaradas que invalidam RF?

**Nenhuma.** L-1..L-5, R-12, R-14, Q-04, Q-05, S-8, R-07, F-29 e F-1 são follow-ups declarados (performance, cobertura adicional, hardening) que não invalidam nenhum RF do ciclo C-03. O item mais próximo de um RF é o residual dependente de alfabeto do `MetadataRegexGuard` (documentado no próprio javadoc e exposto por teste), que é **contrato declarado**, não violação.

## FINDINGS (resumo)

- 🔴 0
- 🟠 1 (`@Valid` ausente em `DocumentTypeController.updateField`)
- 🟢 3 (schemaHash, attachFields N+1, setter defensivo de valueRules)

## Recomendação

`APROVADO COM RESSALVAS` — aprovar para o portão P3→P4. A ressalva 🟠 pode ser endereçada em um micro-fix de 1 linha sem re-abrir o ciclo; se o orquestrador preferir, registrar como follow-up e fechar o ciclo.

---

REVIEW CYCLE — metadata-rich-fields

VEREDITO: APROVADO COM RESSALVAS
SUÍTE: 2225 = 1340 + 885, 0/0/0 (ambos os comandos)
18 focos: 1✅ 2✅ 3✅ 4✅ 5✅ 6✅ 7✅ 8✅ 9✅ (ressalva @Valid) 10✅ 11✅ 12✅ 13✅ 14✅ 15✅ 16✅ 17✅ (V20261117001 fora do escopo) 18✅
FINDINGS: 🔴 0 | 🟠 1 | 🟢 3
Rastros no código dos 5 erros do orquestrador: nenhum
RESSALVAS declaradas que invalidam RF: nenhuma
RECOMENDAÇÃO: aprovar para o portão P3->P4