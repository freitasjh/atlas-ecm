# PLAN — `metadata-rich-fields` (C-03, onda 1)

> **SPEC**: `.spec/backend/metadata-rich-fields/SPEC.md` (1210 linhas) — **fonte única**. Todo item
> deste plano cita `RF-MR-xx` / `RNF-MR-xx` / `INV-*` / `C1..C8` da SPEC. Onde a SPEC não cobre, o
> item vai para **§11 Lacunas do SPEC** em vez de ser decidido aqui.
> **ADRs `accepted`**: `ADR-001` + `ADENDO-01` (par 422/409) + `ADENDO-03` (ACL de alvo soft-deleted).
> Regra de precedência da SPEC §1.1 vale para este plano: **se o ADR divergir, o ADR vence** —
> é o que sustenta a decisão de §11/L-1.
> **Pareceres**: `REVIEW-SPEC.md` (rodada 3 + verificação estreita da errata) e `REVIEW-SECURITY.md`
> (rodada 3 + revisão do `ADENDO-03`). Os residuais **declarados abertos** nesses pareceres
> (`S-2` nível superior, `R-12`, `R-14`, `Q-04`, `Q-05`) **não** são fechados por este plano (§9).
> **Natureza**: plano de execução. Não contém DDL real, assinatura nova nem decisão de contrato —
> DDL e assinaturas aparecem só como **referência à SPEC** (`§2.1`, `§3.4`, `§3.6`, `§3.8`).
> **Status**: `draft` — aguardando portão humano P2 → P3.

---

## 0. Pré-condições e fatos de partida

| # | Pré-condição | Como se verifica | Bloqueia |
|---|---|---|---|
| P-0.1 | **JDK 21** (enforcer `[21,22)`) | `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu backend/mvnw -v` | tudo |
| P-0.2 | **Docker** de pé (Testcontainers PostgreSQL 16) | `docker info >/dev/null && echo OK` | toda a camada de IT (Failsafe roda dentro de `mvn clean install`) |
| P-0.3 | Suite completa **verde antes** de qualquer mudança (H2) | `cd backend && ./mvnw clean install` ⇒ 0 falhas/0 erros | F1 |
| P-0.4 | `SchemaAlignmentTest` verde no estado atual | `./mvnw test -pl bootstrap -Dtest=SchemaAlignmentTest` | F1 |
| P-0.5 | `V20261029001` **livre** (SPEC F22: 34 migrations, maior `V20261014004`) | `find backend -path '*/db/migration/*' -name 'V*.sql' \| wc -l` e `sort \| tail -1` | F1 |
| P-0.6 | Nenhum dos 3 elementos do `ADENDO-03` existe | `grep -rn 'loadIncludingDeletedTarget\|inheritPermissionsIncludingDeleted\|documentChainIncludingDeleted\|findByIdAndCompanyIncludingDeleted' backend --include='*.java'` ⇒ **0** | F4 |

**Estado de partida medido (2026-10-27), usado pelo plano:** `MetadataFieldType` tem 4 literais;
`metadata_definition` tem 9 colunas e nenhuma das 6 novas; `MetadataDefinitionEntity` e
`MetadataDefinition` também não; `updateField` não existe; `DocumentTypeSecurityIT` só roda com
`-Pintegration` (o módulo `metadata/web/internal` não declara Failsafe — S-8, declarado).

---

## 1. Estratégia e eixo das fases

### 1.1 Eixo escolhido (e o ajuste declarado)

A sugestão da delegação era `(a) DDL+gate → (b) domínio → (c) ACL → (d) endpoints → (e) 3 caminhos
de escrita → (f) ITs`. **Ajustei em dois pontos**, pelo que a SPEC diz:

1. **`(e)` não é uma fase.** A SPEC §3.6 (fecho) e `INV-F1` fixam que os **3 call sites** de
   `DocumentTypeValidator` (`DocumentServiceImpl:168`, `DocumentVersionServiceImpl:115` e `:170`)
   **não mudam** — o que muda é o **conteúdo** do adapter (`MetadataDocumentTypeValidator`) e a
   assinatura da exceção (`MetadataInvalidException` passa a carregar `violations`). Não existe
   "delegar nos 3 caminhos" como trabalho novo: existe **um** adapter alterado (F5) e **três**
   provas (F7). Criar uma fase `(e)` produziria tarefas sem arquivo.
2. **`(c)` vem antes de `(e)`/`(d)`, mas depois de `(b)`** — não por conveniência: `DocumentLookupResolver`
   (F5) só compila contra a porta `MetadataLookupResolver` (F2) e contra
   `AclGate.loadIncludingDeletedTarget` (F4). E F4 é **independente** de F1..F3 (mexe em
   `access-control`/`document.acl`, não em `metadata`), logo é o único ramo paralelizável.

Ajuste 3 (menor): o DDL **não** pode ser a primeira task. `SchemaAlignmentTest` compara
**coluna de entidade ⊆ coluna de migration**: uma migration sozinha passa verde sem provar nada.
A ordem TDD real é **entidade primeiro (gate vermelho) → migration (verde)** — é a única forma de
provar que o gate enxerga as 6 colunas (SPEC R-01; F11).

### 1.2 Regra TDD deste plano

- Cada task nomeia **um teste** e o arquivo dele. Quando o único teste válido é de integração
  (repositório, rota, ACL com banco), a task traz **o bloco de IT** e a execução fica na fase de
  fechamento (F7) — está marcado como `[IT-red na task, verde na F7]`, nunca escondido.
- Regra da casa respeitada: repositório e controller **não** têm teste unitário
  (`.agents/rules/backend-unit-tests.md`); nesses casos o vermelho é o IT, não um unit fabricado.

---

## 2. Constraint mapping (Constraint → Enforcement → Failure Mode)

| Constraint (SPEC) | Enforcement (onde) | Failure mode se o enforcement falhar |
|---|---|---|
| **C1/C2/C3/C4/C6/C7** (`CHECK`s + `UNIQUE`) — §2.2 | Migration `V20261029001` (6 `ADD COLUMN` + 4 `CHECK` + 1 `FK` + 2 índices) | `INSERT` grava linha inválida; só é detectado se o caso de IT que deveria ser recusado passar a aceitar (R-02: garantia **comportamental**, não textual) |
| **C5** — FK `lookup_type_id ON DELETE RESTRICT` | §3.6.3 passos 4-6 (`existsByLookupTypeId` + `flush()` + catch discriminado) | `DELETE /types/{id}` vira **500** em vez de `409 LOOKUP_TARGET_IN_USE`; `TypeInUseException` morto (R-14) |
| **C8 / INV-E10** — FK de lookup é **tenant-cega** (🟠) | §3.4 `S-4`: `DocumentTypeRepository.findByIdAndCompany(lookupTypeId, companyId)` ⇒ `404` anti-oráculo | referência cross-tenant gravada por bug de app; **não** fechável aqui (Q-04) |
| **INV-E1..E10** | migration (E1..E4, E7) + `MetadataSchemaValidator` (E5, E6, E8, E9) + §3.6.1/§3.6.2 (E5) | definição inconsistente chega ao banco; `INV-E9` exige que violação de `CHECK` seja **bug**, nunca erro de cliente |
| **INV-F1** — validação só no write, 1 ponto | `DocumentTypeValidator.validate` (assinatura intacta) — §7 F1 | 4º caminho de validação nasce e as provas de paridade dos 3 viram mentira |
| **INV-F2/F3** — ≤1 violação por campo, ordem `(ordinal, field_key)` | `MetadataValueValidator` (precedência congelada §3.5) | `violations` não determinístico; RNF-MR-04 quebra |
| **INV-F4** — 4 causas ⇒ mesmo `406 LOOKUP_NOT_FOUND` | `DocumentLookupResolver` passos 1-4 + bloco §3.4.1 | oráculo de existência/tenant (security-standard §3.2.4) |
| **INV-F5** — sem eco de valor; log sem metadado | `MetadataInvalidException` (só `campo`+`motivo`) + `MetadataLookupUnavailableException` (corpo fixo) | vazamento de PII/valor no corpo de erro |
| **INV-F8** — toda dúvida do servidor ⇒ `503` neutro; `null`/`< READ` ⇒ deny | bloco único de §3.4.1 **+ O0 do `ADENDO-03` §4** (ver L-1) | `500` vaza stack; `406` mascara falha de infra |
| **INV-F9** — todo `code` declarado tem mecanismo | `CodedException` (`commons/api`) + **um** ramo em `handleBase` (§3.8) | `code` combinado em prosa e ausente no corpo |
| **INV-F10** — `DELETE` nunca `409` cross-tenant / auto-referente | §3.6.3: escopo no passo 1; `deleteByType` **antes** de `existsByLookupTypeId` | `409` falso para tipo de outro tenant ou auto-referente |
| **RNF-MR-05** (tetos) | `MetadataRegexGuard` (200 chars, 4 camadas) + `MetadataSchemaValidator` (4 chaves, 4096 bytes, 100 elementos/1000 chars) | DoS persistente por definição de cliente (`COMPANY_ADMIN` tem `TYPE_WRITE`) |
| **S-8** (`DocumentTypeSecurityIT` só com `-Pintegration`) | evidência do ciclo inclui **uma** execução `-Pintegration` | rota nova sem cobertura de matriz L1 no build padrão — débito **declarado** |

---

## 3. Fases

### F0 — Baseline e travas de ambiente

**Objetivo:** não herdar falha pré-existente (H2) e congelar os números de partida.
**RF:** nenhum (processo). **Estado verificável:** `mvn clean install` verde; contagens registradas.

| Task | Teste (vermelho/controle) | Implementação / artefato |
|---|---|---|
| **T0.1** | `./mvnw clean install` (de `backend/`, JDK 21, Docker) — **é** a contraprova; registra unit/IT counts | nada é alterado; saída anexada ao retorno do batch |
| **T0.2** | re-medir P-0.5 (34 migrations, última `V20261014004`) e P-0.6 (0 ocorrências) | nada é alterado; números anexados |

**Pronto:** suíte verde + os dois conjuntos de números registrados. Falha pré-existente ⇒ **parar** e
abrir saneamento (`.spec/tech-debts/`) antes de F1.

---

### F1 — Schema: entidade → migration → gate

**Objetivo:** as 6 colunas existem no banco **e** na entidade, provado pelo gate.
**Cobre:** `RF-MR-13`, `RNF-MR-02(a)`, `INV-E1..E4`, `INV-E7`, `C1..C4`, `C6`, `C7`.

| Task | Teste primeiro | Implementação |
|---|---|---|
| **T1.1** (red) | `SchemaAlignmentTest` — **vermelho** com exatamente **6** colunas ausentes na migration (`is_multi`, `ordinal`, `group_key`, `searchable`, `lookup_type_id`, `value_rules`); saída capturada como prova de que o gate enxerga as 6 | `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/entity/MetadataDefinitionEntity.java` — 6 campos + getters/setters manuais (sem Lombok); `valueRules` com `@JdbcTypeCode(SqlTypes.JSON)` (§3.2) |
| **T1.2** (green) | `SchemaAlignmentTest` — verde | `backend/metadata/dbupdate/src/main/resources/db/migration/metadata/V20261029001__metadata_rich_fields.sql` — **6 statements `ALTER TABLE`** (um por coluna, F11/R-01), `DROP CONSTRAINT IF EXISTS` + `ADD CONSTRAINT ck_metadata_definition_field_type`, 4 `CHECK` nomeadas, `fk_metadata_definition_lookup_type`, 2 índices (§2.1, transcrição literal) |
| **T1.3** | `SchemaAlignmentTest` — mutação de controle: remover `@JdbcTypeCode` de `valueRules` ⇒ **vermelho** no pino de JSONB; restaurar ⇒ verde | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/schema/SchemaAlignmentTest.java` — acrescentar `valueRules` ao pin de JSONB (`:353-358`; §3.2 "permitido e recomendado") |

**Pronto:** `cd backend && ./mvnw test -pl bootstrap -Dtest=SchemaAlignmentTest` verde **e**
`grep -c 'ADD COLUMN IF NOT EXISTS' <migration>` = **6**.

> **Nota de risco (não é task):** o nome real do `CHECK` inline de `field_type` é gerado pelo
> PostgreSQL. Se `DROP ... metadata_definition_field_type_check` não o remover, o `BOOLEAN` estoura o
> `CHECK` antigo. O gate **não** pega isso (compara coluna). Quem pega é `MetadataFieldTypeIT`
> (F7, RF-MR-01) — declarado em R-06, não silenciado.

---

### F2 — Vocabulário e validação pura (`commons/api` + `metadata/api`)

**Objetivo:** o domínio sabe o que é um campo rico e recusa valor inválido, sem Spring/JPA/DB.
**Cobre:** `RF-MR-01` (enum), `RF-MR-02`, `RF-MR-04` (lado valor), `RF-MR-07`, `RF-MR-17` (semântica),
`RF-MR-18`, `RNF-MR-05`, `INV-F2`, `INV-F3`, `INV-E5`, `INV-E8`.

| Task | Teste primeiro | Implementação |
|---|---|---|
| **T2.1** | sem teste próprio (interface sem comportamento) — a prova é **T6.1**: `GlobalExceptionHandlerTest.whenCodedException_thenAddsCodeAndExtraBody` | `backend/commons/api/src/main/java/br/com/fusionlf/ecm/commons/api/exceptions/CodedException.java` — `code()` + `default Map<String,Object> extraBody()` (§3.8, forma do precedente `CountedConflict`) |
| **T2.2** | `metadata/api/src/test/java/br/com/fusionlf/ecm/metadata/api/domain/MetadataDefinitionTest.java` — defaults (`multi=false`, `ordinal=0`, `searchable=false`), `valueRules` **nunca** `null` (`{}` quando ausente), `groupKey`/`lookupTypeId` anuláveis | `.../metadata/api/domain/MetadataFieldType.java` (+`BOOLEAN`, 5 literais — §3.1) e `.../domain/MetadataDefinition.java` (6 campos; `getValueRules()` normaliza `null`) |
| **T2.3** | `.../metadata/api/validation/MetadataValueValidatorTest.java` — 7 motivos; **cada par adjacente** da precedência (§3.5); escalar×array nos dois sentidos; multi com lista vazia; `null` ≡ ausente; chave fora do schema ignorada; ordem `(ordinal, field_key)` com JSON em ordem inversa | `.../api/validation/FieldViolation.java` (`record(String campo, MetadataViolationReason motivo)`), `.../MetadataViolationReason.java` (7 literais, **fechado**), `.../MetadataValueValidator.java` (`validate(defs, values, lookup, companyId)`; memoização de `Pattern` por invocação) |
| **T2.4** | `.../metadata/api/validation/MetadataRegexGuardTest.java` — 200/201 chars; `PatternSyntaxException`; as 5 formas (`(a+)+$`, `(a|aa)*`, `a**`, `(a?)+$`, `(a{2})+$`); **1 sonda por forma** (`PROBE_INPUTS`, `PROBE_DEADLINE_MS = 50`); **residual exposto**: `.*.*.*=` **aceito** | `.../api/validation/MetadataRegexGuard.java` (`reject(String)`, puro) — §3.9 camadas 1-3 |
| **T2.5** | sem teste próprio; contrato congelado em §3.4/§3.8; prova em **T5.2** (`MetadataLookupUnavailableException`) e **T7.1** (g1/g2/h2) | `.../metadata/api/port/MetadataLookupResolver.java` (`boolean canReference(UUID, UUID, UUID)` — FQN congelado) + `.../api/exception/{FieldKeyImmutableException, FieldImmutableException, LookupTargetInUseException, MetadataLookupUnavailableException}.java` (§3.8: status, mensagem literal, `code()`, `extraBody()`; a de `503` **não** implementa `CodedException`) |

**Pronto:** `cd backend && ./mvnw test -pl commons/api,metadata/api` verde; as **3** classes de teste
novas citadas acima presentes e verdes.

---

### F3 — Definição e serviços (`metadata/impl`)

**Objetivo:** a definição é validada antes do banco; `addField`/`updateField`/`delete` cumprem a
ordem vinculante.
**Cobre:** `RF-MR-04` (definição), `RF-MR-05`, `RF-MR-06`, `RF-MR-08` (serviço), `RF-MR-11(b)`,
`RF-MR-15` (serviço), `RF-MR-17` (`422`), `INV-E5`, `INV-E6`, `INV-E9`, `INV-F7`, `INV-F10`.

| Task | Teste primeiro | Implementação |
|---|---|---|
| **T3.1** | `metadata/impl/src/test/java/.../impl/validation/MetadataSchemaValidatorTest.java` (estender o existente) — `value_rules`: chave desconhecida, `null`≡ausente, `regex` fora de `TEXT`/com lookup, `min`/`max` por tipo, `min > max`, `default` por tipo e array em multi, teto de **4 chaves**/`4096 bytes`, `default` array ≤100/string ≤1000; `lookup` em não-`TEXT`; `ordinal` negativo e `> 1000000`; `group_key` fora do regex; encaminhamento à guarda | `.../impl/validation/MetadataSchemaValidator.java` — extensão de `validateField` (§3.3 + §3.6.1, `C5`) |
| **T3.2** | `metadata/impl/src/test/java/.../impl/mapper/DocumentTypeDomainMapperTest.java` (novo) — 6 campos nos dois sentidos; `valueRules` `Map`↔JSONB; `null` do domínio nunca vira `null` no banco | `.../impl/mapper/DocumentTypeDomainMapper.java` |
| **T3.3** `[IT-red na task, verde na F7]` | `MetadataFieldTypeIT` (RF-MR-05: ordem `(ordinal, field_key)`) e **T7.1 (h2)** (`existsByLookupTypeId`) — a task **não** tem unit (regra: repositório → integração) | `.../impl/repository/MetadataDefinitionRepository.java` — `findByType` passa a `ORDER BY d.ordinal ASC, d.key ASC`; novo `boolean existsByLookupTypeId(UUID typeId)` (JPQL parametrizada) |
| **T3.4** | `.../impl/service/DocumentTypeServiceImplTest.java` (estender) — defaults do `POST` aplicados no domínio (`multi=false`, `searchable=false`, `ordinal=0`, `valueRules={}` — `INV-F6`); `catch (DataIntegrityViolationException)` só mapeia `uq_metadata_definition_type_key` ⇒ `409`, **qualquer outra** relança (§3.6.1 `C5`); lookup de outro tenant ⇒ `404` (`S-4`); **argumento** entregue ao repositório é o `id` do tipo escopado (`RF-MR-11(b)`) | `.../impl/service/DocumentTypeServiceImpl.java` — `addField` |
| **T3.5** | `.../impl/service/DocumentTypeServiceImplTest.java` — passos 1..7 de §3.6.2 **na ordem** (escopo → campo → `422 FIELD_KEY_IMMUTABLE` → `409 FIELD_IMMUTABLE` → schema `422` → lookup `404` → aplicar); `lookup_type_id` nulo/ausente é **no-op**; mutáveis aplicados; **sem** `publisher`; campo inexistente ⇒ `404`; falha ⇒ campo **inalterado** | `.../impl/service/DocumentTypeServiceImpl.java` + `.../metadata/api/service/DocumentTypeService.java` (`updateField(UUID,String,MetadataDefinition)`) |
| **T3.6** | `.../impl/service/DocumentTypeServiceImplTest.java` — ordem de §3.6.3: `deleteByType` **antes** de `existsByLookupTypeId` (auto-referência não gera `409` falso); `flush()` chamado **dentro** do bloco; `catch` só para `fk_metadata_definition_lookup_type`; demais violações relançam; `TypeInUseException` intocado | `.../impl/service/DocumentTypeServiceImpl.java` — `delete` (+ uso de `AbstractRepository.flush()`) |

**Pronto:** `cd backend && ./mvnw test -pl metadata/impl` verde (unit); `DocumentTypeServiceImplTest`
cobre os 3 métodos.

---

### F4 — ACL aditivo (`access-control` + `document/impl.acl` + `document/impl.repository`)

**Objetivo:** existem os **3** elementos congelados do `ADENDO-03`, **sem** tocar `AclGate.load`.
**Cobre:** `RF-MR-03` (mecanismo), `RF-MR-16` (origens O4/O5), `INV-F8` (parte), §3.4 passos 1 e 3.

| Task | Teste primeiro | Implementação |
|---|---|---|
| **T4.1** | `access-control/api/src/test/java/br/com/fusionlf/ecm/accesscontrol/api/service/NodeInheritanceReaderDefaultTest.java` (novo, co-localizado com a interface; o módulo `access-control/api` já tem `src/test` com 13 classes) — uma impl anônima com os **3** métodos abstratos **não** sobrescreve o novo método ⇒ `UnsupportedOperationException`; e o `default` **não** delega a `inheritPermissions` | `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/service/NodeInheritanceReader.java` — `boolean inheritPermissionsIncludingDeleted(UUID, ResourceType, UUID)` como **`default` que lança** (`ADENDO-03` §3.1(2)) |
| **T4.2** | `access-control/impl/src/test/java/.../impl/service/AclGateImplTest.java` (estender) — a variante chama `inheritPermissionsIncludingDeleted` e **nunca** `inheritPermissions`; `load` mantém `inheritPermissions` (paridade); guardas e mapa de `503` idênticos nos dois; `EffectivePermission` vazio ⇒ `null` (nunca `503`) | `.../accesscontrol/api/service/AclGate.java` (+`loadIncludingDeletedTarget`) e `.../impl/service/AclGateImpl.java` — **um** `private resolve(NodeSubject, ResourceType, UUID, List<PathNode>, BooleanSupplier)` compartilhado (`ADENDO-03` §8/`REVIEW-SECURITY` A.3) |
| **T4.3** | `document/impl/src/test/java/.../impl/acl/AclContextAssemblerTest.java` (estender) — `documentChainIncludingDeleted` lê o documento por `findByIdAndCompanyIncludingDeleted` e **nunca** `findActiveByIdAndCompany`; `parentFolderId == null` ⇒ `503`; pasta-pai ausente ⇒ **`503`** (não `404`); cadeia = `[PathNode(pai.id, pai.depth, pai.isInheritPermissions())]` + ancestrais | `.../document/impl/acl/AclContextAssembler.java` (`ADENDO-03` §3.1(3)) |
| **T4.4** | `document/impl/src/test/java/.../impl/acl/DocumentNodeInheritanceReaderTest.java` (novo) — `DOCUMENT` ⇒ `findByIdAndCompanyIncludingDeleted` e **nunca** `findActiveByIdAndCompany`; linha ausente ⇒ `404`; `FOLDER` ⇒ delega a `inheritPermissions` | `.../document/impl/acl/DocumentNodeInheritanceReader.java` (`ADENDO-03` §3.1(4)) |
| **T4.5** `[IT-red na task, verde na F7]` | `DocumentLookupResolverTest` (F5/T5.2) fixa `never().findActiveByIdAndCompany` e `times(3)` do novo método; sem unit (repositório) | `.../document/impl/repository/DocumentRepository.java` — `Optional<DocumentEntity> findByIdAndCompanyIncludingDeleted(UUID id, UUID companyId)` (JPQL parametrizada, **sem** `deletedAt IS NULL`, `setMaxResults(1)`) — proibido `AbstractRepository.findByIdIncludingDeleted` (nativo, sem `company_id`) |

**Pronto:** `cd backend && ./mvnw test -pl access-control/api,access-control/impl,document/impl` verde;
`grep -rn 'loadIncludingDeletedTarget' backend --include='*.java'` = **1** interface + **1** impl;
`grep -c 'inheritPermissions(' AclGateImpl.java` não aumenta.

---

### F5 — Resolvedor de lookup, cache de sujeito e adapter de valor (`document/impl`)

**Objetivo:** o valor de lookup é validado com 1 resolução de sujeito por requisição, ACL reusada do
caminho de leitura e **3** leituras do alvo por referência (medidas na F7).
**Cobre:** `RF-MR-03` (valor), `RF-MR-07`, `RF-MR-10`, `RF-MR-16`, `RNF-MR-01(a)`/`RNF-MR-01(b)`,
`INV-F1`, `INV-F4`, `INV-F8`.

| Task | Teste primeiro | Implementação |
|---|---|---|
| **T5.1** | `document/impl/src/test/java/.../impl/lookup/AclSubjectRequestCacheTest.java` (novo) — chave `atlas.acl.subject:{companyId}`; sem request ativo o holder **delega** ao supplier (não inventa escopo); duas chamadas na mesma requisição ⇒ **1** execução do supplier | `.../document/impl/lookup/AclSubjectRequestCache.java` (`SCOPE_REQUEST` + `RequestContextHolder`, §3.4.2) |
| **T5.2** | `.../impl/lookup/DocumentLookupResolverTest.java` (novo) — ⇒ **§7 Obligação 1** (captor da cadeia) + passo 1 por `findByIdAndCompanyIncludingDeleted` (alvo deletado ⇒ `true`); tipo divergente ⇒ `false` **sem** ACL (`times(0)`); READ ⇒ `true`; sem READ/`null` ⇒ `false` (**não** `503`); O1..O5 ⇒ `MetadataLookupUnavailableException`; `404` de assembler/gate ⇒ `false`; sujeito resolvido 1× | `.../document/impl/lookup/DocumentLookupResolver.java` — passos 1-4 de §3.4 + bloco único de §3.4.1, com **passo 1 dentro do bloco** (`ADENDO-03` §4/O0 — ver L-1) |
| **T5.3** | `.../impl/adapter/MetadataDocumentTypeValidatorTest.java` (novo) — JSON malformado ⇒ `406` com `violations` **vazio**; **1** `findById` por validação (RNF-MR-01a); delegação à `MetadataValueValidator`; tipo de outro tenant ⇒ `404`; lista não vazia ⇒ `MetadataInvalidException` com cópia imutável | `backend/document/api/src/main/java/.../api/exception/MetadataInvalidException.java` (`List<FieldViolation>`, `406`, `code`/`extraBody` — §3.7) e `.../document/impl/adapter/MetadataDocumentTypeValidator.java` (§3.6 "ponto único"; assinatura da porta **intacta**) |
| **T5.4** | gate estático: `grep -rn 'typeValidator\.validate' backend --include='*.java'` ⇒ **exatamente 3** (`DocumentServiceImpl:168`, `DocumentVersionServiceImpl:115`, `:170`) — nenhum 4º (`INV-F1`) | nenhum arquivo novo; se a contagem mudar, a task **falha** |

**Pronto:** `cd backend && ./mvnw test -pl document/impl` verde; os 3 testes novos presentes;
contagem de call sites = 3.

---

### F6 — HTTP e corpo de erro (`metadata/web/internal` + `security/impl`)

**Objetivo:** rota `PUT /internal/types/{id}/fields/{key}`, envelope aditivo, `code` no corpo e
borda (`400`) com *validation groups*.
**Cobre:** `RF-MR-05/06` (resposta), `RF-MR-08` (rota), `RF-MR-12(a)`, `RF-MR-12(c)`, `RF-MR-15` (code),
`RF-MR-17` (borda), `RNF-MR-02(b)`, `RNF-MR-03(d)`, `INV-F9`.

| Task | Teste primeiro | Implementação |
|---|---|---|
| **T6.1** | `security/impl/src/test/java/.../impl/web/advice/GlobalExceptionHandlerTest.java` (estender) — `whenCodedException_thenAddsCodeAndExtraBody`; **e** os 3 `instanceof` existentes mantêm payload **idêntico** (`whenCountedConflict_thenPayloadUnchanged`, `whenUserInactive…`, `whenRootRepairRequired…`) | `.../security/impl/web/advice/GlobalExceptionHandler.java` — ramo único de `CodedException` entre o fim do bloco `CountedConflict` (`:220`) e o `return` (`:221`) (§3.8, literal) |
| **T6.2** | os casos **(j)** de `MetadataFieldTypeIT` são escritos **aqui** como especificação vermelha (`400` esperado × comportamento atual `201`/`409`) — `[IT-red na task, verde na F7]` | `.../metadata/web/internal/dto/FieldSaveGroups.java` (interface `Update extends Default`), `FieldSaveDTO.java` (6 campos: `multi`/`searchable` `Boolean`, `ordinal` `Integer` com `@Min(0)`/`@Max(1000000)`, `groupKey` `@Pattern`+`@Size`, `lookupTypeId` `UUID`, `valueRules` `Map`; `@NotNull(groups = Update.class)` só nos 4 exigidos no `PUT`), `FieldResponseDTO.java` (6 chaves novas), `DocumentTypeResponseDTO.java` |
| **T6.3** | `DocumentTypeControllerIT` — caso de contrato: `GET /{id}` devolve as 6 chaves em cada item de `fields[]` (aditivo, nada removido — `RNF-MR-02(b)`) `[IT-red na task, verde na F7]` | `.../mapper/DocumentTypeWebMapper.java` (defaults do `POST` no mapper: `null` ⇒ `false`/`0`/`{}` — `INV-F6`, `N4`), `.../controller/DocumentTypeController.java` (`PUT /{id}/fields/{key}` com `@HasPermission("TYPE_WRITE")`, `@Validated(FieldSaveGroups.Update.class)`, `200` + `FieldResponseDTO`) |
| **T6.4** | `bootstrap/src/test/java/.../it/document/DocumentControllerIT.java` — `422` → **`406`**, assert de `code` + `violations` (lista vazia **e** 2 itens), método e `@DisplayName` renomeados (§8.4; `RF-MR-12(a)`) | nada além do teste: o status vem de `resolveStatus` (`406` da exceção) — **nenhum** ramo novo no handler para `406` |
| **T6.5** | `metadata/web/internal/src/test/java/.../controller/DocumentTypeSecurityIT.java` — `EXPECTED` ganha `"updateField" -> "TYPE_WRITE"` (`RF-MR-12(c)`) | só o teste; executa **apenas** com `-Pintegration` (S-8, declarado) |
| **T6.6** | `DocumentTypeControllerIT` — rota nova (`PUT`) responde `200`/`400`/`404`/`409`/`422` conforme §4.4, com `@MockitoBean DocumentTypeService` (mock-only, declarado: não prova banco — §8.4) | só o teste |

**Pronto:** `cd backend && ./mvnw clean install` verde (unit + Failsafe) **e**
`./mvnw clean install -Pintegration` verde para `DocumentTypeSecurityIT`. `grep` de `@HasPermission`
em `DocumentTypeController` = **1** por rota (§4 checklist item 1).

---

### F7 — Provas de integração e medição

**Objetivo:** o `406`/`409`/`422`/`503` são provados em banco real; os números de `RNF-MR-01(c)`
são **medidos** e congelados.
**Cobre:** `RF-MR-01..18` (lado IT), `RNF-MR-01(c)`, `RNF-MR-03`, `RNF-MR-04`, `RF-MR-12(b)`.

| Task | Teste (é o artefato) | Conteúdo mínimo |
|---|---|---|
| **T7.1** | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/MetadataFieldTypeIT.java` (novo) | RF-MR-01, 02, 03 (definição **e** bloco **(c3)** ⇒ **§7 Obligação 2**), 04 (definição), 05, 06, 08 (**g1**, **g2**, **g3** — os 3 são obrigatórios, `ADENO-01` §4), 14(a), 15 (**h2**: `409`+`code`+sem `documentCount`+tipo sobrevive+`204` após remover o campo+auto-referente `204`), 17 (**j**: nenhuma linha nova — contagem por JDBC — e nenhum `409` falso), 18 (**i**: `(a+)+$`, 201 chars, `a**`, `(a?)+$`, `(a{2})+$`, não-compila, controle `^[0-9]{11}$` ⇒ `201`), bloco (h) (`addField`/`removeField` com DELETE físico) |
| **T7.2** | `.../it/metadata/MetadataValidationIT.java` (novo) | RF-MR-02 (valor), 03 (valor), 04 (valor), 07, 09 (SHA-256 do `metadata_json` antes/depois = **0 byte**), 10 (**paridade dos 3 caminhos** + JSON malformado `violations: []`), 14(b), RNF-MR-03(a) (sem eco por substring), RNF-MR-04 (chaves em ordem alfabética inversa ⇒ ordem da definição), multi com **3** elementos de lookup ⇒ `201` |
| **T7.3** | `.../it/metadata/MetadataDefinitionTenantIT.java` (novo) | RF-MR-11(a) e (c): `addField`/`updateField`/`removeField`/`DELETE` em tipo de outro tenant ⇒ `404` **byte-idêntico** ao de tipo inexistente; leitura do tipo devolve só os campos do tenant corrente; **2 tenants** (`AbstractIT.bearerForCompany` + `seedAclFixtureRows`; 2º tenant por JDBC) |
| **T7.4** | `.../it/metadata/MetadataLookupUnavailableIT.java` (novo) | RF-MR-16: `@MockitoSpyBean AclGate` com **`loadIncludingDeletedTarget`** forçado a `503` (espiar `load` seria **vácuo** — `ADENDO-03` §5.3); `@MockitoSpyBean GroupMembershipQuery` com `findActiveGroupIds` ⇒ `null` (**O2**); cadeia indisponível (**O3**); leitor **sem** o método (**O5**, ver R-08); corpo **exato** `{"message":"Service temporarily unavailable","status":503}`, sem `code`/`violations`/`ACL`/nome de exceção; controle em cada caso: mesmo payload **sem** lookup ⇒ `201`. **Não** usar `atlas.acl.enforcement.enabled=false` (F29) |
| **T7.5** | constantes + asserções de medição dentro de `MetadataValidationIT` | **§7 Obligação 3** — `METADATA_STATEMENT_BASELINE = 2`, `TARGET_READS_PER_REFERENCE = 3`, `DELTA_WITH_ONE_LOOKUP` medido e congelado |
| **T7.6** | fechamento | `cd backend && ./mvnw clean install` (unit + Failsafe) **e** `./mvnw clean install -Pintegration`; `ls bootstrap/target/failsafe-reports/*.txt \| wc -l` = 104 + 4 novos; `grep -rn 'typeValidator\.validate'` = 3; contagem de `@HasPermission` × mapeamentos justificada (checklist item 1) |

**Pronto:** as 4 classes de IT verdes no Failsafe; `DELTA_WITH_ONE_LOOKUP` e
`TARGET_READS_PER_REFERENCE` congelados no código; suíte completa 0 falhas.

---

## 4. Mapa físico

### 4.1 Produção

| Arquivo | Fase/Task |
|---|---|
| `backend/metadata/dbupdate/src/main/resources/db/migration/metadata/V20261029001__metadata_rich_fields.sql` | F1/T1.2 |
| `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/entity/MetadataDefinitionEntity.java` | F1/T1.1 |
| `backend/commons/api/src/main/java/br/com/fusionlf/ecm/commons/api/exceptions/CodedException.java` | F2/T2.1 |
| `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/domain/MetadataFieldType.java` | F2/T2.2 |
| `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/domain/MetadataDefinition.java` | F2/T2.2 |
| `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/validation/FieldViolation.java` | F2/T2.3 |
| `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/validation/MetadataViolationReason.java` | F2/T2.3 |
| `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/validation/MetadataValueValidator.java` | F2/T2.3 |
| `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/validation/MetadataRegexGuard.java` | F2/T2.4 |
| `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/port/MetadataLookupResolver.java` | F2/T2.5 |
| `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/exception/FieldKeyImmutableException.java` | F2/T2.5 |
| `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/exception/FieldImmutableException.java` | F2/T2.5 |
| `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/exception/LookupTargetInUseException.java` | F2/T2.5 |
| `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/exception/MetadataLookupUnavailableException.java` | F2/T2.5 |
| `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/service/DocumentTypeService.java` | F3/T3.5 |
| `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/validation/MetadataSchemaValidator.java` | F3/T3.1 |
| `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/mapper/DocumentTypeDomainMapper.java` | F3/T3.2 |
| `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/repository/MetadataDefinitionRepository.java` | F3/T3.3 |
| `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/service/DocumentTypeServiceImpl.java` | F3/T3.4-T3.6 |
| `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/service/NodeInheritanceReader.java` | F4/T4.1 |
| `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/service/AclGate.java` | F4/T4.2 |
| `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/service/AclGateImpl.java` | F4/T4.2 |
| `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/acl/AclContextAssembler.java` | F4/T4.3 |
| `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/acl/DocumentNodeInheritanceReader.java` | F4/T4.4 |
| `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/repository/DocumentRepository.java` | F4/T4.5 |
| `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/lookup/AclSubjectRequestCache.java` | F5/T5.1 |
| `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/lookup/DocumentLookupResolver.java` | F5/T5.2 |
| `backend/document/api/src/main/java/br/com/fusionlf/ecm/document/api/exception/MetadataInvalidException.java` | F5/T5.3 |
| `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/adapter/MetadataDocumentTypeValidator.java` | F5/T5.3 |
| `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/web/advice/GlobalExceptionHandler.java` | F6/T6.1 |
| `backend/metadata/web/internal/src/main/java/br/com/fusionlf/ecm/metadata/web/internal/dto/FieldSaveGroups.java` | F6/T6.2 |
| `backend/metadata/web/internal/src/main/java/br/com/fusionlf/ecm/metadata/web/internal/dto/FieldSaveDTO.java` | F6/T6.2 |
| `backend/metadata/web/internal/src/main/java/br/com/fusionlf/ecm/metadata/web/internal/dto/FieldResponseDTO.java` | F6/T6.2 |
| `backend/metadata/web/internal/src/main/java/br/com/fusionlf/ecm/metadata/web/internal/dto/DocumentTypeResponseDTO.java` | F6/T6.2 |
| `backend/metadata/web/internal/src/main/java/br/com/fusionlf/ecm/metadata/web/internal/mapper/DocumentTypeWebMapper.java` | F6/T6.3 |
| `backend/metadata/web/internal/src/main/java/br/com/fusionlf/ecm/metadata/web/internal/controller/DocumentTypeController.java` | F6/T6.3 |

> **Único pacote novo:** `br.com.fusionlf.ecm.document.impl.lookup` (2 classes). A SPEC §1.2 aloca
> `DocumentLookupResolver` e `AclSubjectRequestCache` em `document/impl`; o pacote é organização
> interna do módulo, não contrato. Nenhuma dependência nova entre módulos (`F15`).

### 4.2 Testes

| Arquivo | Fase/Task | Novo? |
|---|---|---|
| `backend/bootstrap/src/test/java/.../bootstrap/schema/SchemaAlignmentTest.java` | F1/T1.3 | não (estende pin) |
| `backend/metadata/api/src/test/java/.../api/domain/MetadataDefinitionTest.java` | F2/T2.2 | sim |
| `backend/metadata/api/src/test/java/.../api/validation/MetadataValueValidatorTest.java` | F2/T2.3 | sim |
| `backend/metadata/api/src/test/java/.../api/validation/MetadataRegexGuardTest.java` | F2/T2.4 | sim |
| `backend/metadata/impl/src/test/java/.../impl/validation/MetadataSchemaValidatorTest.java` | F3/T3.1 | não (estende) |
| `backend/metadata/impl/src/test/java/.../impl/mapper/DocumentTypeDomainMapperTest.java` | F3/T3.2 | sim |
| `backend/metadata/impl/src/test/java/.../impl/service/DocumentTypeServiceImplTest.java` | F3/T3.4-T3.6 | não (estende) |
| `backend/access-control/api/src/test/java/.../api/service/NodeInheritanceReaderDefaultTest.java` | F4/T4.1 | sim |
| `backend/access-control/impl/src/test/java/.../impl/service/AclGateImplTest.java` | F4/T4.2 | não (estende) |
| `backend/document/impl/src/test/java/.../impl/acl/AclContextAssemblerTest.java` | F4/T4.3 | não (estende) |
| `backend/document/impl/src/test/java/.../impl/acl/DocumentNodeInheritanceReaderTest.java` | F4/T4.4 | sim |
| `backend/document/impl/src/test/java/.../impl/lookup/AclSubjectRequestCacheTest.java` | F5/T5.1 | sim |
| `backend/document/impl/src/test/java/.../impl/lookup/DocumentLookupResolverTest.java` | F5/T5.2 | sim |
| `backend/document/impl/src/test/java/.../impl/adapter/MetadataDocumentTypeValidatorTest.java` | F5/T5.3 | sim |
| `backend/security/impl/src/test/java/.../impl/web/advice/GlobalExceptionHandlerTest.java` | F6/T6.1 | não (estende) |
| `backend/bootstrap/src/test/java/.../it/metadata/DocumentTypeControllerIT.java` | F6/T6.3, T6.6 | não (estende) |
| `backend/bootstrap/src/test/java/.../it/document/DocumentControllerIT.java` | F6/T6.4 | não (altera 422→406) |
| `backend/metadata/web/internal/src/test/java/.../controller/DocumentTypeSecurityIT.java` | F6/T6.5 | não (estende `EXPECTED`) |
| `backend/bootstrap/src/test/java/.../it/metadata/MetadataFieldTypeIT.java` | F7/T7.1 | sim |
| `backend/bootstrap/src/test/java/.../it/metadata/MetadataValidationIT.java` | F7/T7.2, T7.5 | sim |
| `backend/bootstrap/src/test/java/.../it/metadata/MetadataDefinitionTenantIT.java` | F7/T7.3 | sim |
| `backend/bootstrap/src/test/java/.../it/metadata/MetadataLookupUnavailableIT.java` | F7/T7.4 | sim |

---

## 5. Grafo de dependências e caminho crítico

### 5.1 Dependências entre tasks (`A → B` = B não começa sem A)

```
T0.1 → T0.2 → T1.1 → T1.2 → T1.3
T1.1 → T2.2 → T2.3 → T3.1 → T3.4 → T3.5 → T3.6
T2.1 → T2.5 → T5.2
T2.3 → T5.3
T2.4 → T3.1
T1.2 → T3.2 → T3.4
T3.3 → T3.6
T3.5 → T6.3
T4.1 → T4.2
T4.5 → T4.3 → T5.2
T4.5 → T4.4 → T5.2
T4.2 → T5.2
T5.2 → T7.1, T7.2, T7.4
T5.3 → T7.2
T6.1 → T7.1   (g1/g2/h2 dependem do ramo CodedException)
T6.2 → T6.3 → T7.1
T6.4 → T7.2
T3.6 → T7.1   (h2)
T1.2 → T7.2   (RNF-MR-01c mede statements com as colunas)
```

### 5.2 Grafo de fases

```
F0 ─► F1 ─► F2 ─► F3 ──────────────► F6 ─► F7
                └─► F4 ─► F5 ─────►─────────┘
```

- **Paralelizável:** `F4` (ACL, `access-control`+`document.acl`) não depende de `F1..F3`; pode rodar
  em paralelo com `F1→F2→F3`. `F5` depende de `F2` (porta) **e** `F4` (gate) — é o ponto de junção.
- **Caminho crítico (7 fases, 14 tasks):**
  `T0.1 → T1.1 → T1.2 → T2.2 → T2.3 → T3.1 → T3.4 → T3.5 → T3.6 → T6.1 → T6.2 → T6.3 → T7.1 → T7.6`.
  É o caminho mais longo; encurtá-lo exige começar `F4` no dia 1 (ramo paralelo), que é o único
  ganho real de calendário.
- **MVP mínimo (se o portão pedir corte):** `F1 + F2 + F3` já entregam `BOOLEAN`, multi, ordem,
  `searchable` e `updateField` **sem** lookup — `RF-MR-03`/`07`/`10`/`16` (dependem de F4/F5) e
  `RF-MR-15` (depende do `409` de lookup) ficariam de fora; **não recomendado**, porque `RF-MR-15`
  é pré-requisito de `DELETE /types` correto (R-05).

---

## 6. Rastreabilidade RF/RNF → tasks

| RF | Tasks | RF | Tasks |
|---|---|---|---|
| RF-MR-01 | T1.2, T2.2, T7.1 | RF-MR-10 | T5.3, T5.4, T7.2 |
| RF-MR-02 | T2.3, T3.1, T7.1, T7.2 | RF-MR-11 | T3.4, T3.5, T7.3 |
| RF-MR-03 | T4.1-T4.5, T5.2, T7.1 (c3), T7.2 | RF-MR-12 | T6.4, T6.5, T7.2 |
| RF-MR-04 | T2.3, T3.1, T7.1, T7.2 | RF-MR-13 | T1.1, T1.2, T1.3 |
| RF-MR-05 | T1.2, T3.3, T6.2, T6.3, T7.1 | RF-MR-14 | T1.2, T7.1, T7.2 |
| RF-MR-06 | T1.2, T3.4, T3.5, T6.2, T7.1 | RF-MR-15 | T2.5, T3.3, T3.6, T6.1, T7.1 (h2) |
| RF-MR-07 | T2.3, T5.3, T7.2 | RF-MR-16 | T2.5, T4.2, T5.2, T7.4 |
| RF-MR-08 | T2.5, T3.5, T6.3, T7.1 (g1/g2/g3) | RF-MR-17 | T2.2, T3.1, T6.2, T7.1 (j) |
| RF-MR-09 | T3.5 (nenhuma revalidação), T7.2 | RF-MR-18 | T2.4, T3.1, T7.1 (i) |

| RNF | Tasks |
|---|---|
| RNF-MR-01 | (a) T5.3 + T5.2; (b) T5.1 + T5.2 + T7.2 (3 elementos); (c) **T7.5** |
| RNF-MR-02 | T1.2 (a), T6.3 (b), T7.2 (c/d) |
| RNF-MR-03 | T6.1 (d), T6.4 (a), T7.2 (a), T7.3 (b) |
| RNF-MR-04 | T2.3 (ordem), T7.2 (payload em ordem inversa) |

**Nenhum RF sem task; nenhum RNF sem task.** `RF-MR-13` não tem linha em F7 porque o gate é a
própria prova (§8.3 da SPEC).

---

## 7. Obrigações criadas pelas revisões (não opcionais)

### 7.1 Obligação 1 — `ArgumentCaptor<List<PathNode>>` (F5 / **T5.2**)

Arquivo: `backend/document/impl/src/test/java/br/com/fusionlf/ecm/document/impl/lookup/DocumentLookupResolverTest.java`.

```java
ArgumentCaptor<List<PathNode>> captor = ArgumentCaptor.forClass(List.class);
verify(aclGate).loadIncludingDeletedTarget(eq(subject), eq(ResourceType.DOCUMENT), eq(targetId), captor.capture());
List<PathNode> chain = captor.getValue();
assertThat(chain.get(0).id()).isEqualTo(parentFolderId);
assertThat(chain.get(0).inheritPermissions()).isEqualTo(parentFolder.isInheritPermissions());
assertThat(chain.get(0).depth()).isEqualTo(parentFolder.getDepth());
verify(aclGate, never()).load(any(), any(), any(), any());
verify(aclContextAssembler).documentChainIncludingDeleted(targetId, companyId);
verify(aclContextAssembler, never()).documentChain(any(), any());
```

- **Por que é a única asserção que falha de forma determinística:** `folderChain(pasta)` puro
  **remove o próprio nó** (`AclContextAssembler.parseAncestorIds`, `:236`); a cadeia entregue ao gate
  perde a pasta-pai e `ancestors.get(0)` passa a ser o **avô** ⇒ `id`/`depth` diferentes. Independente
  da topologia de grants.
- O IT de (c3) **não** substitui esta asserção: o ator do IT tradicional (criador) tem `MANAGE`
  node-local no próprio documento e o `COMPANY_ADMIN` tem nível 4 na raiz (presente nas duas cadeias)
  ⇒ `201` sai com a cadeia errada (`REVIEW-SPEC` R3.1/N1; `ADENO-03` §5.1).
- `verify(aclGate, never()).load(...)` é obrigatório no mesmo teste: o caminho do lookup **não** usa
  `load` (`ADENDO-03` §8.1 proibição 1).

### 7.2 Obligação 2 — grant só na pasta imediata + **segundo membro ativo** (F7 / **T7.1**, bloco `(c3)`)

Arquivo: `.../it/metadata/MetadataFieldTypeIT.java`. Topologia (todas as 4 condições são obrigatórias —
faltar uma invalida a prova):

| # | Condição | Por quê |
|---|---|---|
| 1 | Ator = **segundo membro ativo** da empresa (`AbstractIT.FIXTURE_MEMBER_USER` / `FIXTURE_MEMBER_MEMBERSHIP` + `bearerForCompany`) | o **criador** do documento recebe `MANAGE` node-local no próprio alvo (`DocumentServiceImpl:513-514`) e o alvo é sempre prependado ⇒ `201` com qualquer cadeia |
| 2 | Ator **não** é `COMPANY_ADMIN` | o seeder dá nível 4 na raiz (`RootGrantSeederImpl:167-187`, origem `ROOT_SEEDER`, que propaga) e a raiz está nas duas cadeias |
| 3 | `READ` (`COMPANY_USER`) **só** na pasta-pai imediata; **nada** no documento, na raiz ou em ancestrais | o baseline `EVERYONE` da raiz é node-local (`NodePermissionResolver:104-107`) e não mascara |
| 4 | Membro sobe o documento que referencia numa pasta onde tem `WRITE` (a avaliação é do alvo) | senão o upload falha antes do lookup por outro motivo |

Casos (os 4, `ADENDO-03` §5.2):

| # | Caso | Esperado |
|---|---|---|
| c3-i | alvo **vivo** + READ só na pasta-pai | `201` |
| c3-ii | alvo **soft-deleted** (`DELETE` do documento), mesmo ator | **`201`** (hoje `406` — é o caso que destrava `N1`) |
| c3-iii | **controle negativo**: grant movido para **pasta irmã** (mesma profundidade, fora da cadeia) | **`406`** + `motivo=LOOKUP_NOT_FOUND`, corpo **byte-idêntico** ao de UUID inexistente |
| c3-iv | alvo deletado **sem** READ | `406` (prova que a aceitação vem do READ, não da deleção) |

`c3-ii` sem `c3-iii` passa com a cadeia errada; `c3-iii` sem `c3-ii` passa sem o caminho novo.

### 7.3 Obligação 3 — `RNF-MR-01(c)`: onde o baseline é fixado e como é medido

**Duas constantes distintas, dois lugares distintos — não confundir:**

| Conceito | Valor | Onde é fixado | Onde é medido |
|---|---|---|---|
| **Custo de carregar a definição** | `METADATA_STATEMENT_BASELINE = 2` (SPEC §6.1: `findByIdAndCompany` + `findByType`) | constante de `MetadataValidationIT` (T7.5) | delta `statements(com tipo) − statements(sem tipo)` na **mesma** requisição multipart (§6.1) |
| **Leituras do alvo por referência** | `TARGET_READS_PER_REFERENCE = 3` (**passo 1** + `AclContextAssembler:77` dentro de `documentChainIncludingDeleted` + flag em `AclGateImpl:194-196`) — `ADENDO-03` §8.2 risco 3 e `REVIEW-SECURITY` A.9 | constante de `MetadataValidationIT` (T7.5) | `@MockitoSpyBean DocumentRepository` + `verify(documentRepository, times(3 * alvosDistintos)).findByIdAndCompanyIncludingDeleted(targetId, companyId)` **e** `verify(documentRepository, never()).findActiveByIdAndCompany(targetId, companyId)` |
| **Delta com 1 campo de lookup** | `DELTA_WITH_ONE_LOOKUP` — **medido na primeira execução verde** e congelado (`2 + 1 + k`, com `k` medido, não estimado) | constante de `MetadataValidationIT` (T7.5) | mesmo delta de `getPrepareStatementCount()` |

**Por que não vira loteria:**

1. As três leituras do alvo passam **pelo mesmo método de repositório** — é o único ponto de leitura do
   documento no caminho novo (`ADENDO-03` §3.1(5): "uma leitura, dois consumidores"; §3.1(3) troca a
   leitura do `documentChain` pelo mesmo método). Logo a contagem é **exata e por assinatura**, não por
   amostragem.
2. `AclChainBuilder.chain(...)` **sempre** chama `inheritFlag.getAsBoolean()` (`:89`) antes de montar a
   cadeia ⇒ a 3ª leitura não depende do valor de `inherit_permissions` do alvo. Sem essa checagem a
   contagem oscilaria com o fixture.
3. O delta de statements **cancela o ruído fixo** com o request de controle sem `documentTypeId`
   (`documents.document_type_id` é anulável — F31) — rate limit, magic bytes, storage, dedup, ACL de
   pasta e inserção de versão somem na subtração.
4. **Zero** asserção de tempo de parede (SPEC §6.1 proíbe p95). O único deadline é o da sonda de regex,
   dentro do `MetadataRegexGuardTest` (unit).
5. Divergência futura **para mais ou para menos** quebra o IT — é o objetivo (o custo é contrato).

**Onde `3` é citado como dívida de texto:** `ADENDO-03:262` e `SPEC.md:904` ainda dizem "duas
leituras do alvo" (`REVIEW-SECURITY` A.9). O valor **correto** é **3** e é o que este plano fixa; a
prosa do adendo/SPEC precisa de errata de uma palavra (**não** é decisão deste plano — §11/L-4).

---

## 8. Riscos de execução

| # | Risco | Mitigação | Onde se vê |
|---|---|---|---|
| **R-01** | Gate só registra **1** coluna por `ALTER TABLE` (F11) ⇒ 5 colunas "sem migration" | migration em **6 statements** (T1.2); provado pela simulação da SPEC §0 antes de escrever | T1.1 vermelho com exatamente 6 ausentes |
| **R-02** | Gate compara **coluna**, não `CHECK`/FK/índice ⇒ DDL errado passa verde | garantia **comportamental**: RF-MR-01 (`BOOLEAN`), RF-MR-02 (multi), RF-MR-15 (FK `RESTRICT`) exercitam o banco; nenhuma constraint é assertada por texto | T7.1 |
| **R-03** | **FK nova `ON DELETE RESTRICT`** muda `DELETE /types`: hoje a violação estoura **fora** do `try` (sem `flush`) ⇒ **500**; e `TypeInUseException` é código morto (R-14) | §3.6.3: `existsByLookupTypeId` **depois** de `deleteByType`, `flush()` **dentro** do bloco, `catch` **discriminado** por `fk_metadata_definition_lookup_type`; `TypeInUseException` **não** reusada (mentiria `documentCount=0`) | T3.3, T3.6, T7.1 (h2) |
| **R-04** | **`CodedException` novo em `commons/api`**: quem mais implementa? se alguém migrar, o payload muda | ninguém migra: os **3** `instanceof` existentes (`UserInactiveException`, `RootRepairRequiredException`, `CountedConflict`) **não** implementam a interface; o ramo é **aditivo** depois deles; teste de não-regressão `whenCountedConflict_thenPayloadUnchanged`; gate por contagem: `grep -rn 'implements CodedException' backend` = **4** (as 4 exceções do §3.8) | T6.1 |
| **R-05** | **`default` que lança** em `NodeInheritanceReader` × **mock Mockito devolve `false`** ⇒ o caso O5 passaria **vácuo** (nunca nasce `503`) | o caso (d) de `MetadataLookupUnavailableIT` **não** usa mock da interface: registra um `@TestConfiguration` com `@Bean @Primary NodeInheritanceReader` cuja impl **não sobrescreve** o `default` (3 métodos abstratos apenas) ⇒ `UnsupportedOperationException` ⇒ `503`; **e** `NodeInheritanceReaderDefaultTest` prova que o `default` lança e **não** delega | T4.1, T7.4 (d) |
| **R-06** | Nome real do `CHECK` inline de `field_type` pode divergir de `metadata_definition_field_type_check` ⇒ `DROP` inócuo e `BOOLEAN` bloqueado | nome é o previsível do PostgreSQL (`<tabela>_<coluna>_check`); a prova é comportamental (RF-MR-01 falha se o `CHECK` antigo sobreviver); desvio registrado, **nunca** silenciado (SPEC §2.1 nota 5) | T1.2, T7.1 |
| **R-07** | Migração **`422` → `406`** quebra `DocumentControllerIT:119-127` | a atualização é a **mesma task** que o corpo enriquecido (T6.4): `isNotAcceptable()`, `code`+`violations`, exceção na **forma real**, método e `@DisplayName` renomeados | T6.4 |
| **R-08** | `DELTA_WITH_ONE_LOOKUP` "descoberto" na primeira execução pode não bater com a estimativa `2+1+k` | a SPEC §6.1 diz: **o valor medido vence** e é congelado; `k` deixa de ser estimado. A contagem de leituras (3) é exata por assinatura e não depende do `k` | T7.5 |
| **R-09** | `S-8`: `DocumentTypeSecurityIT` só roda com `-Pintegration` (módulo sem Failsafe) | evidência do ciclo inclui **uma** execução `-Pintegration` (T6.5, T7.6); débito pré-existente TD-03, **não** agravado | T6.5 |
| **R-10** | `addField` e `updateField` divergem na ordem de validação (ver **L-3**) | a ordem de §3.6.2 é transcrita literalmente em `updateField` (T3.5); em `addField` a ordem é provisória e a IT só cobre casos de **erro único** (sem ambiguidade) até o dono decidir | T3.4, T7.1 |
| **R-11** | `metadata/web/internal` **não** declara Failsafe; um `*Test.java` novo ali roda no Surefire (o módulo inclui `**/*Test*.java`) | este plano **não** cria `*Test.java` nesse módulo: as provas de DTO/rota são ITs em `bootstrap` (T6.3/T6.6/T7.1) e a de `@Validated` é a rota real. Evita mexer em `pom.xml` de módulo | T6.2 |

---

## 9. Fora de escopo (declarado — **não** prometido por este plano)

1. **C-04 / ADR-002**: `schema_version`, histórico append-only, `document_versions.schema_version`,
   herança/`parent_type_id`, profundidade, ciclo, override, tombstone `deprecated_at`, mudança de
   semântica de `removeField` e **correção de `schemaHash`** (`R-08` da SPEC).
2. **C-05a / ADR-003**: índice GIN, coluna alvo, operador, filtro `metadataField`/`metadataValue`,
   recusa de campo não pesquisável. `searchable` nasce **como coluna, sem consumidor**.
3. **Frontend**: nenhum `.vue`/store/service/i18n; a divergência `schema` × `fields` × `type` (F24/R-03)
   permanece — `RF-MR-05` **não** está completo para o usuário até o ciclo de frontend.
4. **Residuais declarados abertos** (não fechados aqui): `S-2` no nível superior (cadeia de
   quantificadores `.*.*.*=` passa na denylist, com teste que **expõe** o furo), `R-12` (sem teto de
   campos por tipo nem de elementos por `multi` no valor), `R-14` (`DocumentTypeUsageProvider` Noop ⇒
   `409 TypeInUseException` morto; tipo **com documentos** continua `500`), `Q-04` (FK de lookup
   tenant-cega: garantia 🟠), `Q-05` (oráculo de latência e tetos de produto).
5. **Reescrever/migrar/revalidar `metadata_json`** de versão existente; **materializar `default`** (D9);
   pertinência de valor `ENUM` a `options`.
6. **Permissões**: catálogo, L1/L2 e os 27 códigos intocados; `searchable` **não** é permissão.
7. **MFA, busca full-text, taxonomia, OCR/preview, versionamento MAJOR/MINOR** de documento.

---

## 10. Rollback

O ciclo **não tem feature flag**: não existe propriedade de configuração que ligue a onda (ao
contrário de `atlas.acl.l1.stage`). O rollback é de **deploy + migration**, na ordem abaixo.

| Ordem | Passo | Por que nesta ordem |
|---|---|---|
| 1 | **Verificar se existe linha `field_type='BOOLEAN'`**: `SELECT count(*) FROM metadata_definition WHERE field_type='BOOLEAN'` | o enum Java volta a **4** literais no revert; uma linha `BOOLEAN` faz o parse explodir na leitura do tipo (`GET /types/{id}` e `attachFields`) — é o **único** estado que impede o revert de código puro |
| 2a | Se **não** houver `BOOLEAN` (e nenhum `lookup_type_id` em uso): **reverter só o código** | as 6 colunas são aditivas e `NOT NULL` com default; o código antigo simplesmente não as mapeia (`ddl-auto=none`, `INSERT` sem elas usa os defaults) ⇒ **deploy anterior funciona com a migration aplicada** |
| 2b | Se houver `BOOLEAN`: remover/recusar esses campos **antes** do revert (nenhuma migração de dado é feita por este ciclo) | evita `500` na leitura de qualquer tipo que tenha o campo |
| 3 | Reverter os **testes** do contrato no mesmo commit-set: `DocumentControllerIT` volta a `422`, `DocumentTypeSecurityIT.EXPECTED` perde `updateField` | o `422`→`406` é mudança de contrato **visível ao cliente**; teste revertido em separado deixaria a suíte vermelha |
| 4 | **Opcional, só se o DDL precisar sair**: script manual reverso (drop dos 2 índices → drop da FK → drop das 4 `CHECK` → reconstruir o `CHECK` de `field_type` com 4 literais → drop das 6 colunas) | **Flyway Community não tem undo** e migration aplicada **nunca** é editada (`.agents/rules/db-migration-flyway.md`); o reverso é script versionado à parte, executado manualmente |
| 5 | **Não** reverter `commons/api` · `CodedException` isoladamente | é aditivo; se as 4 exceções forem revertidas junto, o ramo do handler fica inerte e os 3 `instanceof` existentes seguem com payload idêntico |

**Ponto de não-retorno:** depois de existir `metadata_definition.lookup_type_id` preenchido, o revert
de código **não** é suficiente para remover a FK (passo 4 exige apagar os campos que a usam). Declarado,
não escondido.

---

## 11. Lacunas do SPEC (o plano **não** decide)

| # | Lacuna | Por que importa | O que este plano faz enquanto não há decisão |
|---|---|---|---|
| **L-1** | **O0 (falha de leitura do passo 1) ⇒ `503` ou `500`?** `ADENDO-03` §4 (linha O0) diz que "o passo 1 **tem de ser envolvido** pelo mesmo bloco que converte em `503`"; a SPEC §3.4.1 congela o bloco só para os **passos 3-4** (`:452-460`). `REVIEW-SECURITY` A.8 confirma a omissão e a chama de não bloqueante | muda a matriz fail-closed (`INV-F8`) e o número de casos de `MetadataLookupUnavailableIT` | **Segue o adendo** (passo 1 dentro do bloco ⇒ `503`), pela regra de precedência da SPEC §1.1 ("o ADR vence"). O caso O0 fica **fora** de T7.4 até a SPEC alinhar §3.4.1 — registrado, não testado |
| **L-2** | **`AclSubjectRequestCache` memoiza só o sujeito ou também o par (alvo, decisão)?** `RNF-MR-01(b)` fala em "≤ 1 consulta de existência + ≤ 1 resolução de ACL por **alvo distinto**", mas o único mecanismo congelado (§3.4.2) é o **sujeito**; não há cache de resultado por alvo | com 3 elementos apontando para o **mesmo** alvo, o custo seria 9 leituras (3×3) em vez de 3 — e o IT de T7.5 fixaria um número que o dono pode não querer | T5.2 implementa **só** o cache de sujeito (congelado); `TARGET_READS_PER_REFERENCE = 3` é fixado **por referência**, e T7.5 mede com **1** elemento para não congelar um número que L-2 pode mudar |
| **L-3** | **Ordem de validação no `addField`.** A ordem vinculante de §3.6.2 existe só para `updateField`; `addField` não tem ordem (escopo → schema → lookup?) | observável quando dois erros coexistem (ex.: `value_rules` inválido **e** `lookup_type_id` de outro tenant ⇒ `422` ou `404`?) | ordem provisória espelhando §3.6.2 (escopo → schema → lookup); os casos de IT só exercitam **erro único**, então nenhuma prova depende da ordem |
| **L-4** | **Errata de contagem "duas" ⇒ "três" leituras do alvo** em `ADENDO-03:262` e `SPEC.md:904` (`REVIEW-SECURITY` A.9) | é texto de artefato `accepted` que contradiz o desenho | o PLAN fixa **3** (§7.3) e não edita os artefatos (fora do escopo desta delegação) |
| **L-5** | **`REVIEW-SECURITY` A.5/ressalva 5:** o `503` de cadeia é seguro **porque** `fk_documents_parent_folder` é `ON DELETE RESTRICT` (`V20260910006:31-32`); a SPEC não cita essa dependência | quem mudar a FK (onda de retenção/LGPD) reabre a discussão sem aviso | nenhuma task depende disso; registrado para a abertura de `prd-retencao-lgpd` (que ainda **não existe**) |

---

## 12. Validação contra `asserts/plan-gate.md`

| Bloco | Critério | Evidência |
|---|---|---|
| 1 | **Traceability 1:1** | §6: os **18** RF têm task; os **4** RNF têm task. Nenhum RF órfão |
| 1 | **Constraint Mapping** | §2: 12 linhas `Constraint → Enforcement → Failure Mode`, cada uma com `arquivo`/task |
| 2 | **Infra Bootstrap First** | F0 (ambiente) → F1 (DDL + gate) antes de qualquer lógica; tenant/segurança não mudam (§9.6) |
| 2 | **Execution Graph** | §5.2: `Infra (F1) → Domain (F2) → Data/App (F3,F4,F5) → Interface (F6) → Integration (F7)` |
| 2 | **Critical Execution Path** | §5.2: 7 fases / 13 tasks; ramo paralelo F4 identificado; MVP mínimo declarado |
| 3 | **4-Task Event Lifecycle** | **N/A justificado**: a SPEC §2.5 fixa "nenhum evento novo" (`addField`/`removeField` não publicam; `updateField` segue a mesma regra; `schemaHash` é C-04). Sem producer/outbox/broker/consumer |
| 4 | **Mandatory Testing Tasks (isolamento multi-tenant)** | **T7.3** `MetadataDefinitionTenantIT` (2 tenants, `404` byte-idêntico) — mitigação compensatória **nomeada pela EX-01**, não IT de cortesia |
| 4 | **Failure Mode Testing** | T7.4 (`503` neutro em O2/O3/O4/O5 + controle `201`), T7.1 (g1/g2/g3/h2/i/j), T7.2 (`406` sem eco, JSON malformado), T4.1 (default que lança), T3.4 (`catch` discriminado), T3.6 (violação de FK na corrida) |
| 4 | **Idempotency Validation** | **N/A justificado**: não há evento, consumer, fila nem listener (§2.5 da SPEC). A única repetição relevante é a **migration** (colunas/índices `IF NOT EXISTS`, constraints nomeadas) — verificada por T1.2 (reaplicar em banco limpo pelo Failsafe a cada execução) |

**Nenhum critério `N/A` sem justificativa; nenhum critério marcado ✅ sem evidência citada.**
Esta tabela é declaração do autor — o veredito é do portão humano P2 → P3.

---

## 13. Ordem de execução em uma linha

`F0 → F1 → F2 → {F3 ‖ F4} → F5 → F6 → F7` — com `F4` podendo começar no primeiro dia, porque é o
único ramo que não toca `metadata` e o único que exige o `ADENDO-03`.
