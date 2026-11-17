# TASKS — schema-versioned-types (C-04, onda 1)

> SPEC: `.spec/backend/schema-versioned-types/SPEC.md` · PLAN: `.spec/backend/schema-versioned-types/PLAN.md` · ADR-002 `accepted` (`9e9a24f`) + ADR-001 · EX-01 vigente. Task IDs `SV-01..SV-42` = PLAN `T01..T42`, ordem de execução, agrupados F0..F7.

## 1. Traceability Context

- **SPEC:** `.spec/backend/schema-versioned-types/SPEC.md` (28 RF, 8 RNF, 14 invariantes, 5 ITs obrigatórios).
- **PLAN:** `.spec/backend/schema-versioned-types/PLAN.md` (8 fases F0..F7, 42 tasks).
- **Goal (1 frase):** tornar `document_type` versionado e herdável (schema_version + parent), gravando snapshot append-only por bump e estampando a versão nos `document_versions`, sem tocar `metadata_json`.

## 2. Sprint Summary

| Phase | Task ID | Type | Priority | Risk | Complexity | Status |
|---|---|---|---|---|---|---|
| F0 | SV-01 | Verification | P0 | Low | S | Todo |
| F0 | SV-02 | Verification | P0 | Low | S | Todo |
| F0 | SV-03 | Verification | P0 | Medium | S | Done (B1) |
| F0 | SV-04 | Test | P0 | Medium | M | Done (B1) |
| F1 | SV-05 | Migration | P0 | High | L | Done (B1) |
| F1 | SV-06 | Migration | P0 | Medium | S | Done (B1) |
| F1 | SV-07 | Config | P1 | Low | S | Done (B1) |
| F1 | SV-08 | Test | P0 | Medium | S | Done (B1) |
| F1 | SV-09 | Entity | P0 | Medium | M | Done (B1) |
| F1 | SV-10 | Entity | P0 | Low | S | Done (B1) |
| F1 | SV-11 | Entity | P0 | Medium | M | Done (B1) |
| F1 | SV-12 | Entity | P0 | Low | S | Done (B1) |
| F2 | SV-13 | Domain | P0 | Low | S | Done (B2) |
| F2 | SV-14 | Domain | P0 | Medium | M | Done (B2) |
| F2 | SV-15 | Exception | P0 | Low | S | Done (B2) |
| F2 | SV-16 | Domain | P0 | Low | S | Done (B2) |
| F2 | SV-17 | Domain | P0 | Low | S | Done (B2) |
| F2 | SV-18 | Event | P0 | Medium | S | Done (B2) |
| F3 | SV-19 | Repository | P0 | High | L | Done (B2) |
| F3 | SV-20 | Repository | P0 | High | L | Done (B2) |
| F3 | SV-21 | Repository | P0 | Medium | M | Done (B3) |
| F3 | SV-22 | Repository | P0 | Medium | S | Done (B3) |
| F3 | SV-23 | Repository | P0 | Medium | M | Done (B3) |
| F4 | SV-24 | Service | P0 | High | L | Done (B3) |
| F4 | SV-25 | Service | P0 | Medium | M | Done (B3) |
| F4 | SV-26 | Service | P0 | High | L | Done (B3-fix) |
| F4 | SV-27 | Service | P0 | High | L | Done (B3-fix) |
| F4 | SV-28 | Service | P0 | High | L | Done (B3) |
| F4 | SV-29 | Service | P0 | Medium | M | Done (B3) |
| F4 | SV-30 | Service | P0 | Medium | M | Done (B3) |
| F4 | SV-31 | Service | P0 | Medium | M | Done (B3) |
| F5 | SV-32 | HTTP | P0 | Medium | M | Done (B4) |
| F5 | SV-33 | HTTP | P0 | Medium | M | Done (B4) |
| F5 | SV-34 | DTO | P1 | Low | S | Done (B4) |
| F5 | SV-35 | DTO | P1 | Low | S | Done (B4) |
| F5 | SV-36 | Exception | P0 | Low | S | Done (B4) |
| F6 | SV-37 | IntegrationTest | P0 | High | L | Done (B4) |
| F6 | SV-38 | IntegrationTest | P0 | High | L | Done (B4) |
| F6 | SV-39 | IntegrationTest | P0 | High | L | Done (B4) |
| F6 | SV-40 | IntegrationTest | P0 | Medium | M | Done (B4) |
| F6 | SV-41 | IntegrationTest | P0 | Medium | M | Done (B4) |
| F7 | SV-42 | Verification | P0 | Medium | M | Todo |

## 3. Dependency Graph

```mermaid
graph TD
  SV01[SV-01 baseline] --> SV02[SV-02 env]
  SV02 --> SV03[SV-03 C-03 check]
  SV03 --> SV04[SV-04 gate red]
  SV04 --> SV05[SV-05 M1]
  SV04 --> SV06[SV-06 M2]
  SV05 --> SV07[SV-07 flyway loc]
  SV06 --> SV07
  SV05 --> SV08[SV-08 gate green]
  SV06 --> SV08
  SV05 --> SV09[SV-09 DT entity]
  SV05 --> SV10[SV-10 MD entity]
  SV05 --> SV11[SV-11 history entity]
  SV06 --> SV12[SV-12 DV entity]
  SV13[SV-13 records] --> SV14[SV-14 hasher]
  SV15[SV-15 exceptions]
  SV16[SV-16 domain fields]
  SV17[SV-17 DV domain]
  SV18[SV-18 TypeChanged]
  SV09 --> SV19[SV-19 effective CTE]
  SV10 --> SV19
  SV09 --> SV20[SV-20 DT repo]
  SV11 --> SV21[SV-21 history repo]
  SV22[SV-22 locks] --> SV19
  SV22 --> SV20
  SV22 --> SV21
  SV12 --> SV23[SV-23 DV stamp]
  SV19 --> SV24[SV-24 setParent]
  SV20 --> SV24
  SV15 --> SV24
  SV19 --> SV25[SV-25 attachFields]
  SV09 --> SV26[SV-26 bump+hist]
  SV13 --> SV26
  SV21 --> SV26
  SV20 --> SV27[SV-27 cascade]
  SV26 --> SV27
  SV10 --> SV28[SV-28 tombstone]
  SV26 --> SV28
  SV19 --> SV29[SV-29 schemaVersionForWrite]
  SV22 --> SV29
  SV13 --> SV30[SV-30 findSnapshot]
  SV21 --> SV30
  SV16 --> SV31[SV-31 override]
  SV24 --> SV32[SV-32 PUT parent]
  SV29 --> SV32
  SV30 --> SV33[SV-33 GET snapshot]
  SV13 --> SV33
  SV09 --> SV34[SV-34 DTO DT]
  SV10 --> SV35[SV-35 DTO field]
  SV15 --> SV36[SV-36 handler code]
  SV32 --> SV37[SV-37 SchemaVersionIT]
  SV33 --> SV39[SV-39 HistoryIT]
  SV32 --> SV40[SV-40 ControllerIT]
  SV28 --> SV41[SV-41 FieldTypeIT]
  SV37 --> SV42[SV-42 close]
  SV38[SV-38 InheritanceIT] --> SV42
  SV39 --> SV42
  SV40 --> SV42
  SV41 --> SV42
```

Caminho crítico: SV-01 → SV-02 → SV-03 → SV-04 → SV-05/SV-06 → SV-08 → SV-09/SV-10/SV-11/SV-12 → SV-19/SV-20/SV-21 → SV-24/SV-26/SV-29 → SV-32/SV-33 → SV-37/SV-38/SV-39/SV-40/SV-41 → SV-42.

## 4. Task Backlog

### SV-01 — Baseline suite (F0)
- Constraint Ref: RNF (gate) / H2
- Depends on: —
- Layer: Infra
- Type: Verification
- Priority: P0 · Risk: Low · Complexity: S
- Artifact: `./mvnw clean install`
- Context & Domain Impact: estabelece baseline 0 falhas antes de qualquer mudança.
- Technical Enforcement: Rule H1/H2; Failure Mode: falha pré-existente bloqueia F1.
- Acceptance Criteria (BDD):
  - Success: suite verde (0 falhas, 0 erros, 0 skips não-autorizados).
  - Failure Mode: qualquer falha ⇒ registrar débito em `.spec/tech-debts/` e bloquear.
  - Edge Case: Testcontainers indisponível ⇒ abortar.
- Implementation Steps (TDD): executar comando; registrar contagem em workflow-state; sem código.
- Definition of Done:
- [ ] comando executado
- [ ] resultado registrado
- [ ] 0 falhas
- [ ] Docker/JDK ok
- [ ] Brain note (se débito).

### SV-02 — Confirmar JDK 21 + Docker (F0)
- Constraint Ref: RNF (gate)
- Depends on: SV-01
- Layer: Infra
- Type: Verification
- Priority: P0 · Risk: Low · Complexity: S
- Artifact: `java -version`, `docker ps`
- Context: enforcer `requireJavaVersion [21,22)` + Testcontainers PostgreSQL 16.
- Technical Enforcement: Rule backend-coding-standards (JDK); Failure Mode: build falha de propósito com JDK 25.
- Acceptance Criteria: Success: Java 21.0.x + Docker daemon up. Failure: abortar F0. Edge: sdkman env.
- Implementation Steps: verificar `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu`.
- DoD:
- [ ] java 21
- [ ] docker up
- [ ] evidência anexada
- [ ] sem ação de código
- [ ] ok.

### SV-03 — Verificar C-03 landado (F0)
- Constraint Ref: RF-01..RF-03 (precondição dura M1)
- Depends on: SV-02
- Layer: Infra
- Type: Verification
- Priority: P0 · Risk: Medium · Complexity: S
- Artifact: `grep` migration `V20261029001__metadata_rich_fields.sql`
- Context: M1 assume colunas `value_rules, searchable, ordinal, group_key, lookup_type_id, is_multi`.
- Technical Enforcement: Rule db-migration-flyway (precondição); Failure Mode: backfill quebra se ausente ⇒ bloquear F1.
- Acceptance Criteria: Success: migration existe com as 6 colunas. Failure: parar F1. Edge: ausência ⇒ dependência não landada.
- Implementation Steps: `grep -n "value_rules\|searchable\|ordinal\|group_key\|lookup_type_id\|is_multi" .../V20261029001__metadata_rich_fields.sql`.
- DoD:
- [ ] migration presente
- [ ] 6 colunas
- [ ] evidência
- [ ] bloqueio declarado se ausente
- [ ] ok.

### SV-04 — Pinos CRITICAL_COLUMNS no SchemaAlignmentTest (gate vermelho) (F0)
- Constraint Ref: RNF-08
- Depends on: SV-03
- Layer: Test (bootstrap)
- Type: Test
- Priority: P0 · Risk: Medium · Complexity: M
- Artifact: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/schema/SchemaAlignmentTest.java`
- Context: gate vermelho antes de M1 prova o alinhamento.
- Technical Enforcement: Rule db-migration-flyway (gate entidade×migration); Failure Mode: sem pino ⇒ gate não falha.
- Acceptance Criteria: Success: pino para 4 colunas novas + entidade nova adicionado; teste falha (vermelho). Failure: pino errado ⇒ falso verde. Edge: JSONB `@JdbcTypeCode(SqlTypes.JSON)`.
- Implementation Steps (TDD): adicionar pinos `document_type.schema_version`, `document_type.parent_type_id`, `metadata_definition.deprecated_at`, `document_versions.schema_version`, `document_type_schema_history` (entidade nova) + `CRITICAL_COLUMNS`; rodar ⇒ vermelho.
- DoD:
- [ ] pinos adicionados
- [ ] teste vermelho
- [ ] commit local (sem git push)
- [ ] evidência
- [ ] ok.

### SV-05 — M1 migration (metadata) (F1)
- Constraint Ref: RF-01, RF-02, RF-03, RF-27, RNF-01
- Depends on: SV-04
- Layer: Infra
- Type: Migration
- Priority: P0 · Risk: High · Complexity: L
- Artifact: `backend/metadata/dbupdate/src/main/resources/db/migration/metadata/V20261111001__metadata_schema_version_and_inheritance.sql`
- Context: DDL §3.1–§3.3 + backfill v1 idempotente.
- Technical Enforcement: Rule db-migration-flyway (naming, idempotência, tenant_id); Failure Mode: migration não idempotente ⇒ re-run falha.
- Acceptance Criteria (BDD):
  - Success: `document_type (+schema_version DEFAULT 1 CHECK>=1, +parent_type_id FK ON DELETE RESTRICT, CHECK parent<>id, idx parent)`, `metadata_definition (+deprecated_at)`, `document_type_schema_history` (PK composta, company_id NOT NULL, snapshot JSONB, schema_hash CHAR(64), FK CASCADE, idx company), backfill v1.
  - Failure Mode: CHECK violado ⇒ migration falha.
  - Edge Case: re-run idempotente (`IF NOT EXISTS`).
- Implementation Steps: criar SQL com `--` comments; aplicar em Testcontainers; nunca editar migration aplicada.
- DoD:
- [ ] arquivo criado
- [ ] aplicado em TC
- [ ] idempotente
- [ ] FKs/índices
- [ ] ok.

### SV-06 — M2 migration (document) (F1)
- Constraint Ref: RF-04, RNF-03
- Depends on: SV-04
- Layer: Infra
- Type: Migration
- Priority: P0 · Risk: Medium · Complexity: S
- Artifact: `backend/document/dbupdate/src/main/resources/db/migration/document/V20261111002__document_version_schema_version.sql`
- Context: coluna `schema_version INTEGER NULL CHECK (NULL OR >=1)`, sem backfill.
- Technical Enforcement: Rule db-migration-flyway; Failure Mode: CHECK `>=1` violado.
- Acceptance Criteria: Success: coluna + CHECK. Failure: backfill indevido (proibido). Edge: NULL aceito (pré-C-04).
- Implementation Steps: `ALTER TABLE document_versions ADD COLUMN IF NOT EXISTS schema_version INTEGER CHECK (schema_version IS NULL OR schema_version >= 1);`.
- DoD:
- [ ] arquivo
- [ ] aplicado
- [ ] sem backfill
- [ ] CHECK
- [ ] ok.

### SV-07 — Flyway locations (bootstrap) (F1)
- Constraint Ref: RF-04
- Depends on: SV-05, SV-06
- Layer: Config
- Type: Config
- Priority: P1 · Risk: Low · Complexity: S
- Artifact: `backend/bootstrap/src/main/resources/application.properties`
- Context: registrar domínio document se ausente.
- Technical Enforcement: Rule db-migration-flyway (locations); Failure Mode: migration não roda.
- Acceptance Criteria: Success: `spring.flyway.locations` inclui `db/migration/document`. Failure: ausente ⇒ M2 não aplica. Edge: idempotente.
- Implementation Steps: editar locations (se necessário) + verificar.
- DoD:
- [ ] locations ok
- [ ] app sobe
- [ ] migrations aplicadas
- [ ] evidência
- [ ] ok.

### SV-08 — SchemaAlignmentTest verde (F1)
- Constraint Ref: RNF-08
- Depends on: SV-05, SV-06
- Layer: Test (bootstrap)
- Type: Test
- Priority: P0 · Risk: Medium · Complexity: S
- Artifact: `backend/bootstrap/.../schema/SchemaAlignmentTest.java`
- Context: 4 colunas + entidade nova alinhadas à migration.
- Technical Enforcement: Rule db-migration-flyway (gate); Failure Mode: desalinhamento ⇒ vermelho.
- Acceptance Criteria: Success: teste verde. Failure: coluna faltando ⇒ vermelho. Edge: JSONB `@JdbcTypeCode`.
- Implementation Steps: rodar `mvn test -pl bootstrap -Dtest=SchemaAlignmentTest`.
- DoD:
- [ ] verde
- [ ] evidência
- [ ] pinos intactos
- [ ] sem edição de migration
- [ ] ok.

### SV-09 — Entidade DocumentTypeEntity (F1)
- Constraint Ref: RF-01, RF-19
- Depends on: SV-05
- Layer: Data
- Type: Entity
- Priority: P0 · Risk: Medium · Complexity: M
- Artifact: `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/entity/DocumentTypeEntity.java`
- Context: `schemaVersion` (Integer, default 1, check), `parentTypeId` (UUID, FK).
- Technical Enforcement: Rule backend-coding-standards (BaseEntity, @Column); Failure Mode: coluna ausente ⇒ SchemaAlignmentTest vermelho.
- Acceptance Criteria: Success: campos mapeados com `@Column(name=...)`. Failure: tipo errado. Edge: null parent aceito.
- Implementation Steps (TDD): adicionar `@Column(name="schema_version") Integer schemaVersion` e `@Column(name="parent_type_id") UUID parentTypeId`.
- DoD:
- [ ] campos
- [ ] compila
- [ ] alignment verde
- [ ] unit ok
- [ ] ok.

### SV-10 — Entidade MetadataDefinitionEntity (F1)
- Constraint Ref: RF-02, RF-13, RF-19
- Depends on: SV-05
- Layer: Data
- Type: Entity
- Priority: P0 · Risk: Low · Complexity: S
- Artifact: `backend/metadata/impl/.../entity/MetadataDefinitionEntity.java`
- Context: `deprecatedAt` (Timestamp).
- Technical Enforcement: Rule backend-coding-standards; Failure Mode: coluna ausente.
- Acceptance Criteria: Success: `@Column(name="deprecated_at") OffsetDateTime/Timestamp deprecatedAt`. Failure: tipo incompatível. Edge: null = vivo.
- Implementation Steps: adicionar campo.
- DoD:
- [ ] campo
- [ ] compila
- [ ] alignment
- [ ] ok.

### SV-11 — Entidade DocumentTypeSchemaHistoryEntity (F1)
- Constraint Ref: RF-03, RF-26, RNF-01
- Depends on: SV-05
- Layer: Data
- Type: Entity
- Priority: P0 · Risk: Medium · Complexity: M
- Artifact: `backend/metadata/impl/.../entity/DocumentTypeSchemaHistoryEntity.java`
- Context: PK composta `typeId+schemaVersion`, `companyId`, `snapshot` JSONB via `@JdbcTypeCode(SqlTypes.JSON)`, `schemaHash`, `createdAt`.
- Technical Enforcement: Rule db-migration-flyway (JSONB exige @JdbcTypeCode); Failure Mode: sem anotação ⇒ falha de binding.
- Acceptance Criteria: Success: entidade + PK composta + JSONB. Failure: snapshot não persiste. Edge: retenção permanente.
- Implementation Steps: criar entity com `@IdClass`/`@EmbeddedId`, `@JdbcTypeCode(SqlTypes.JSON)`.
- DoD:
- [ ] entity
- [ ] compila
- [ ] JSONB ok
- [ ] ok.

### SV-12 — Entidade DocumentVersionEntity (document) (F1)
- Constraint Ref: RF-04, RF-20
- Depends on: SV-06
- Layer: Data
- Type: Entity
- Priority: P0 · Risk: Low · Complexity: S
- Artifact: `backend/document/impl/.../entity/DocumentVersionEntity.java`
- Context: `schemaVersion` Integer (nullable).
- Technical Enforcement: Rule backend-coding-standards; Failure Mode: coluna ausente.
- Acceptance Criteria: Success: campo mapeado. Failure: tipo errado. Edge: null aceito.
- Implementation Steps: adicionar `@Column(name="schema_version") Integer schemaVersion`.
- DoD:
- [ ] campo
- [ ] compila
- [ ] ok.

### SV-13 — Records SchemaSnapshot / SchemaFieldSnapshot (F2)
- Constraint Ref: RF-19, RF-26
- Depends on: SV-09 (leitura colunas)
- Layer: Domain (metadata/api)
- Type: Domain
- Priority: P0 · Risk: Low · Complexity: S
- Artifact: `backend/metadata/api/src/main/java/.../domain/SchemaSnapshot.java`, `.../SchemaFieldSnapshot.java`
- Context: chaves exatas §3.3.1.
- Technical Enforcement: Rule backend-coding-standards (VOs/records); Failure Mode: chave faltando ⇒ snapshot inválido.
- Acceptance Criteria: Success: records com chaves exatas (`schemaVersion, documentTypeId, parentTypeId, capturedAt, fields[]`; por campo `fieldKey,label,fieldType,isRequired,isMulti,ordinal,groupKey,searchable,lookupTypeId,options,valueRules,originTypeId,overridden`). Failure: chave divergente. Edge: ordem `(ordinal, field_key)`.
- Implementation Steps (TDD): criar records; unit test de chaves.
- DoD:
- [ ] records
- [ ] chaves exatas
- [ ] unit
- [ ] metadata/api puro
- [ ] ok.

### SV-14 — SchemaHasher (F2)
- Constraint Ref: RF-26
- Depends on: SV-13
- Layer: Domain
- Type: Domain
- Priority: P0 · Risk: Medium · Complexity: M
- Artifact: `backend/metadata/impl/src/main/java/.../domain/SchemaHasher.java` (+ interface em api se necessário)
- Context: SHA-256 canônico (regra 7 §3.3.1); determinístico.
- Technical Enforcement: Rule (hash canônico); Failure Mode: não determinístico ⇒ hash muda sem mudança de schema.
- Acceptance Criteria: Success: hash determinístico para mesmo snapshot. Failure: ordem não canônica. Edge: mudança em `searchable`/`ordinal`/`value_rules` muda hash.
- Implementation Steps (TDD): unit test determinismo + sensibilidade.
- DoD:
- [ ] impl
- [ ] unit
- [ ] determinístico
- [ ] sensível
- [ ] ok.

### SV-15 — Exceções (6) (F2)
- Constraint Ref: RF-22
- Depends on: —
- Layer: Domain (metadata/api)
- Type: Exception
- Priority: P0 · Risk: Low · Complexity: S
- Artifact: `backend/metadata/api/.../exceptions/{SchemaParentCycle,SchemaDepthExceeded,SchemaParentBlocked,SchemaOverrideTypeChange,FieldKeyRetired,TypeHasChildren}Exception.java`
- Context: códigos `SCHEMA_PARENT_CYCLE` (422), `SCHEMA_DEPTH_EXCEEDED` (422), `SCHEMA_PARENT_BLOCKED` (422), `SCHEMA_OVERRIDE_TYPE_CHANGE` (422), `FIELD_KEY_RETIRED` (409), `TYPE_HAS_CHILDREN` (409).
- Technical Enforcement: Rule backend-coding-standards (BaseException com httpStatus); Failure Mode: código errado ⇒ status errado.
- Acceptance Criteria: Success: 6 exceções com httpStatus correto. Failure: status divergente. Edge: code string exata.
- Implementation Steps (TDD): criar classes extendendo BaseException.
- DoD:
- [ ] 6 classes
- [ ] status
- [ ] code
- [ ] unit
- [ ] ok.

### SV-16 — DocumentType / MetadataDefinition domain fields (F2)
- Constraint Ref: RF-19
- Depends on: SV-09, SV-10
- Layer: Domain (metadata/api)
- Type: Domain
- Priority: P0 · Risk: Low · Complexity: S
- Artifact: `backend/metadata/api/.../domain/DocumentType.java`, `.../MetadataDefinition.java`
- Context: `DocumentType`: `schemaVersion`, `parentTypeId`; `MetadataDefinition`: `deprecatedAt`, `inherited`, `originTypeId` (derivados).
- Technical Enforcement: Rule backend-coding-standards (BaseDomain); Failure Mode: campo não exposto ⇒ DTO incompleto.
- Acceptance Criteria: Success: campos presentes. Failure: ausente. Edge: derivados sem coluna extra.
- Implementation Steps: adicionar campos + getters/setters manuais.
- DoD:
- [ ] campos
- [ ] getters/setters
- [ ] compila
- [ ] ok.

### SV-17 — DocumentVersion domain schemaVersion (F2)
- Constraint Ref: RF-20
- Depends on: SV-12
- Layer: Domain (document/api)
- Type: Domain
- Priority: P0 · Risk: Low · Complexity: S
- Artifact: `backend/document/api/.../domain/DocumentVersion.java`
- Context: `schemaVersion` Integer.
- Technical Enforcement: Rule backend-coding-standards; Failure Mode: ausente.
- Acceptance Criteria: Success: campo presente. Failure: ausente. Edge: null aceito.
- Implementation Steps: adicionar campo.
- DoD:
- [ ] campo
- [ ] compila
- [ ] ok.

### SV-18 — TypeChanged event (F2)
- Constraint Ref: RF-23
- Depends on: SV-13, SV-14
- Layer: Domain (metadata/api)
- Type: Event
- Priority: P0 · Risk: Medium · Complexity: S
- Artifact: `backend/metadata/api/.../event/TypeChanged.java`
- Context: adiciona `schemaVersion`, `schemaHash`; `idempotencyKey()` = `"type:" + typeId + ":schema:v" + schemaVersion`.
- Technical Enforcement: Rule (evento); Failure Mode: idempotencyKey divergente ⇒ reprocessamento.
- Acceptance Criteria: Success: campos + idempotencyKey. Failure: chave errada. Edge: nenhum consumer hoje (N/A justificado).
- Implementation Steps (TDD): unit test idempotencyKey.
- DoD:
- [ ] campos
- [ ] idempotencyKey
- [ ] unit
- [ ] ok.

### SV-19 — findEffectiveByType CTE (F3)
- Constraint Ref: RF-15, RNF-01, RNF-05
- Depends on: SV-09, SV-10, SV-22
- Layer: Data
- Type: Repository
- Priority: P0 · Risk: High · Complexity: L
- Artifact: `backend/metadata/impl/.../repository/MetadataDefinitionRepository.java`
- Context: CTE recursiva, `company_id` em cada nível, ordem `(ordinal, field_key)`, deprecados fora.
- Technical Enforcement: Rule backend-coding-standards (JPQL parametrizado); Failure Mode: company_id ausente em nível ⇒ leak cross-tenant.
- Acceptance Criteria (BDD):
  - Success: efetivo inclui herdado, override vence, ordem correta, deprecados fora.
  - Failure Mode: outro tenant ⇒ vazio/404.
  - Edge Case: ciclo na leitura não estoura (tolerado).
- Implementation Steps (TDD): native query CTE; IT prova.
- DoD:
- [ ] método
- [ ] company_id em cada nível
- [ ] ordem
- [ ] IT verde
- [ ] ok.

### SV-20 — DocumentTypeRepository (F3)
- Constraint Ref: RF-08, RF-11, RNF-01
- Depends on: SV-09, SV-22
- Layer: Data
- Type: Repository
- Priority: P0 · Risk: High · Complexity: L
- Artifact: `backend/metadata/impl/.../repository/DocumentTypeRepository.java`
- Context: `findByParentTypeId`, `findDescendants` (CTE com CYCLE + corte profundidade), `findByIdAndCompanyId` (lock support).
- Technical Enforcement: Rule; Failure Mode: descendentes não incluem todos.
- Acceptance Criteria: Success: métodos presentes. Failure: tenant leak. Edge: profundidade 4 cortada.
- Implementation Steps: adicionar métodos + CTE.
- DoD:
- [ ] métodos
- [ ] CTE CYCLE
- [ ] tenant ok
- [ ] ok.

### SV-21 — DocumentTypeSchemaHistoryRepository (F3)
- Constraint Ref: RF-27, RF-07
- Depends on: SV-11
- Layer: Data
- Type: Repository
- Priority: P0 · Risk: Medium · Complexity: M
- Artifact: `backend/metadata/impl/.../repository/DocumentTypeSchemaHistoryRepository.java`
- Context: `findByTypeAndVersion`, `save` (append-only, sem update/delete na app).
- Technical Enforcement: Rule (append-only); Failure Mode: update/delete exposto ⇒ viola RNF.
- Acceptance Criteria: Success: apenas save + find. Failure: método update/delete. Edge: ausente ⇒ 404.
- Implementation Steps: criar repository Spring Data JPA.
- DoD:
- [ ] repo
- [ ] sem update/delete
- [ ] ok.

### SV-22 — Locks (F3)
- Constraint Ref: RF-24, RNF-06
- Depends on: —
- Layer: Data
- Type: Repository
- Priority: P0 · Risk: Medium · Complexity: S
- Artifact: repositórios acima (`@Lock` annotations)
- Context: `PESSIMISTIC_WRITE` (`FOR UPDATE`) em mutação; `PESSIMISTIC_READ` (`FOR SHARE`) em `schemaVersionForWrite`, escopado por company_id.
- Technical Enforcement: Rule RF-24; Failure Mode: sem lock ⇒ race.
- Acceptance Criteria: Success: anotações presentes. Failure: ausente. Edge: tenant scope.
- Implementation Steps: adicionar `@Lock(LockModeType.PESSIMISTIC_WRITE/READ)` + `@Query` com company_id.
- DoD:
- [ ] locks
- [ ] tenant scope
- [ ] ok.

### SV-23 — DocumentVersion estampa no write (document) (F3)
- Constraint Ref: RF-06, RNF-07
- Depends on: SV-12, SV-29
- Layer: Data/App
- Type: Repository/Service
- Priority: P0 · Risk: Medium · Complexity: M
- Artifact: `backend/document/impl/.../repository/DocumentVersionRepository.java` + service
- Context: ponto único de chamada `schemaVersionForWrite`; mesma transação do write; sem tipo ⇒ NULL.
- Technical Enforcement: Rule RNF-07 (3 pontos de escrita intactos); Failure Mode: estampa fora da transação.
- Acceptance Criteria: Success: estampa sob lock; NULL quando sem tipo. Failure: fora de tx. Edge: pré-C-04 ⇒ NULL (sem backfill).
- Implementation Steps: integrar `schemaVersionForWrite` nos 3 pontos de escrita.
- DoD:
- [ ] integração
- [ ] tx
- [ ] null ok
- [ ] ok.

### SV-24 — setParent (F4)
- Constraint Ref: RF-08..RF-11, RF-19
- Depends on: SV-19, SV-20, SV-15
- Layer: App
- Type: Service
- Priority: P0 · Risk: High · Complexity: L
- Artifact: `backend/metadata/api/.../service/DocumentTypeService.java` + impl
- Context: validações auto-pai (CYCLE), outro tenant (404), BLOCKED (422), ciclo (422), profundidade (422), override type-change (422).
- Technical Enforcement: Rule RF-24 locks; Failure Mode: validação ausente ⇒ corrupção de grafo.
- Acceptance Criteria (BDD):
  - Success: setParent válido ⇒ 200 + bump + cascata.
  - Failure Mode: auto-pai ⇒ 422 CYCLE; outro tenant ⇒ 404; BLOCKED ⇒ 422; ciclo ⇒ 422; profundidade ⇒ 422; type-change ⇒ 422.
  - Edge Case: setParent null ⇒ desvincula + bump.
- Implementation Steps (TDD): testes em `DocumentTypeServiceImplTest` antes.
- DoD:
- [ ] método
- [ ] validações
- [ ] unit
- [ ] locks
- [ ] ok.

### SV-25 — attachFields efetivo (F4)
- Constraint Ref: RF-15, RF-16
- Depends on: SV-19
- Layer: App
- Type: Service
- Priority: P0 · Risk: Medium · Complexity: M
- Artifact: `backend/metadata/impl/.../service/DocumentTypeServiceImpl.java`
- Context: `DocumentType.fields` = lista efetiva em `findById`, `create`, `update`; `filter` não carrega fields.
- Technical Enforcement: Rule RF-16; Failure Mode: filter carrega fields ⇒ N+1.
- Acceptance Criteria: Success: fields efetivos. Failure: próprias apenas. Edge: filter sem fields.
- Implementation Steps: modificar attachFields.
- DoD:
- [ ] attachFields
- [ ] filter ok
- [ ] unit
- [ ] ok.

### SV-26 — Bump + histórico (F4)
- Constraint Ref: RF-05, RF-25, RF-27, Inv (bump)
- Depends on: SV-09, SV-13, SV-21
- Layer: App
- Type: Service
- Priority: P0 · Risk: High · Complexity: L
- Artifact: `DocumentTypeServiceImpl`
- Context: `addField`/`updateField`/`removeField`/`setParent` (incl. null) sobem +1; `patchStatus`/`update` (nome/desc/status) não sobem; `create` grava v1 (`fields: []`); cada mutação grava linha de histórico na mesma transação REQUIRED.
- Technical Enforcement: Rule RF-05/RF-25; Failure Mode: bump sem linha de histórico ⇒ viola invariante.
- Acceptance Criteria (BDD):
  - Success: mutação ⇒ +1 + linha de histórico.
  - Failure Mode: patchStatus/update ⇒ sem bump.
  - Edge Case: create ⇒ v1 com `fields: []`.
- Implementation Steps (TDD): unit test bump/cascata/hash/estampa.
- DoD:
- [ ] bump
- [ ] histórico
- [ ] tx
- [ ] unit
- [ ] ok.

### SV-27 — Cascata de bump (F4)
- Constraint Ref: RF-25, RF-05, RNF-06
- Depends on: SV-20, SV-26
- Layer: App
- Type: Service
- Priority: P0 · Risk: High · Complexity: L
- Artifact: `DocumentTypeServiceImpl` + `DocumentTypeRepository.findDescendants`
- Context: mutação em T bumpa T + descendentes, uma linha de histórico por tipo bumpado com snapshot efetivo, mesma transação, sob lock.
- Technical Enforcement: Rule RF-25; Failure Mode: descendente não bumpado ⇒ inconsistência.
- Acceptance Criteria: Success: cascata grava N linhas. Failure: parcial. Edge: concorrência sob lock.
- Implementation Steps: implementar cascata + IT.
- DoD:
- [ ] cascata
- [ ] N linhas
- [ ] lock
- [ ] unit/IT
- [ ] ok.

### SV-28 — Tombstone removeField (F4)
- Constraint Ref: RF-13, RF-14, RF-28
- Depends on: SV-10, SV-26
- Layer: App
- Type: Service
- Priority: P0 · Risk: High · Complexity: L
- Artifact: `DocumentTypeServiceImpl` + `MetadataDefinitionRepository`
- Context: `removeField` marca `deprecated_at = NOW()` + `searchable = false`, mantém 204; chave não reutilizável; `addField` mesma chave ⇒ 409 `FIELD_KEY_RETIRED`; remover 2x ou chave inexistente ⇒ 404; herdado ⇒ 404 (sem supressão).
- Technical Enforcement: Rule RF-13/RF-14; Failure Mode: DELETE físico ⇒ perde histórico.
- Acceptance Criteria (BDD):
  - Success: removeField ⇒ tumba + 204.
  - Failure Mode: addField mesma chave ⇒ 409; 2x ⇒ 404; inexistente ⇒ 404; herdado ⇒ 404.
  - Edge Case: `searchable=false` forçado.
- Implementation Steps (TDD): unit test tombstone.
- DoD:
- [ ] tombstone
- [ ] 409/404
- [ ] unit
- [ ] ok.

### SV-29 — schemaVersionForWrite (F4)
- Constraint Ref: RF-18, RF-24
- Depends on: SV-22
- Layer: App
- Type: Service
- Priority: P0 · Risk: Medium · Complexity: M
- Artifact: `DocumentTypeServiceImpl`
- Context: lock FOR SHARE, tenant-scoped, 404 se outro tenant.
- Technical Enforcement: Rule RF-24; Failure Mode: sem lock ⇒ estampa inconsistente.
- Acceptance Criteria: Success: retorna versão sob lock. Failure: outro tenant ⇒ 404. Edge: tipo inexistente ⇒ 404.
- Implementation Steps: implementar + unit.
- DoD:
- [ ] método
- [ ] lock
- [ ] tenant
- [ ] unit
- [ ] ok.

### SV-30 — findSchemaSnapshot (F4)
- Constraint Ref: RF-07, RF-18, RNF-04
- Depends on: SV-13, SV-21
- Layer: App
- Type: Service
- Priority: P0 · Risk: Medium · Complexity: M
- Artifact: `DocumentTypeServiceImpl`
- Context: 404 anti-oráculo se ausente/outra empresa; `schemaVersion NULL` ⇒ 200 com `schemaVersion: null` (lado document).
- Technical Enforcement: Rule RF-07 (nunca 503/fallback/reconstrução); Failure Mode: fallback ao vigente ⇒ viola RNF-04.
- Acceptance Criteria: Success: snapshot presente ⇒ 200. Failure: ausente ⇒ 404 + WARN `schema_action=snapshot_missing`. Edge: anti-oráculo byte-idêntico.
- Implementation Steps: implementar + unit.
- DoD:
- [ ] método
- [ ] 404
- [ ] WARN
- [ ] sem fallback
- [ ] ok.

### SV-31 — Override implícito (F4)
- Constraint Ref: RF-09
- Depends on: SV-16
- Layer: App
- Type: Service
- Priority: P0 · Risk: Medium · Complexity: M
- Artifact: `DocumentTypeServiceImpl`/`MetadataDefinition`
- Context: mesmo `field_type`/`is_multi`/`lookup_type_id` aceito; diferente ⇒ 422 `SCHEMA_OVERRIDE_TYPE_CHANGE`; mutáveis no override = lista ADR-001 §3.6.
- Technical Enforcement: Rule RF-09; Failure Mode: type-change aceito ⇒ corrupção.
- Acceptance Criteria: Success: override válido. Failure: type-change ⇒ 422. Edge: mutáveis apenas.
- Implementation Steps: validação em service + unit.
- DoD:
- [ ] validação
- [ ] 422
- [ ] unit
- [ ] ok.

### SV-32 — PUT /parent (F5)
- Constraint Ref: RF-21, RF-24
- Depends on: SV-24, SV-29
- Layer: Interface
- Type: HTTP
- Priority: P0 · Risk: Medium · Complexity: M
- Artifact: `backend/metadata/web/internal/.../controller/DocumentTypeController.java`, `dto/SetParentDTO.java`, mapper
- Context: `TYPE_WRITE`, 200/404/422.
- Technical Enforcement: Rule security-standard (@HasPermission, @Valid); Failure Mode: sem @HasPermission ⇒ L1 gap.
- Acceptance Criteria: Success: 200 + DTO. Failure: 404/422. Edge: @HasPermission presente.
- Implementation Steps: adicionar rota + DTO + mapper + @HasPermission("TYPE_WRITE").
- DoD:
- [ ] rota
- [ ] @HasPermission
- [ ] DTO
- [ ] compila
- [ ] ok.

### SV-33 — GET schema-history/{version} (F5)
- Constraint Ref: RF-21, RF-26, RF-07
- Depends on: SV-30, SV-13
- Layer: Interface
- Type: HTTP
- Priority: P0 · Risk: Medium · Complexity: M
- Artifact: controller + `dto/SchemaSnapshotResponseDTO.java` + mapper
- Context: `TYPE_READ`, 200/404; chaves §3.3.1.
- Technical Enforcement: Rule security-standard; Failure Mode: chaves divergentes.
- Acceptance Criteria: Success: 200 + snapshot. Failure: 404 anti-oráculo. Edge: @HasPermission("TYPE_READ").
- Implementation Steps: adicionar rota + DTO + mapper.
- DoD:
- [ ] rota
- [ ] @HasPermission
- [ ] DTO chaves
- [ ] compila
- [ ] ok.

### SV-34 — DocumentTypeResponseDTO expõe schemaVersion/parentTypeId (F5)
- Constraint Ref: RF-21, RF-19
- Depends on: SV-09
- Layer: Interface
- Type: DTO
- Priority: P1 · Risk: Low · Complexity: S
- Artifact: `backend/metadata/web/internal/.../dto/DocumentTypeResponseDTO.java`
- Context: expor novos campos.
- Technical Enforcement: Rule backend-coding-standards (DTOs separados); Failure Mode: campo ausente ⇒ cliente não vê.
- Acceptance Criteria: Success: campos presentes. Failure: ausente. Edge: null parent.
- Implementation Steps: adicionar campos + getters/setters.
- DoD:
- [ ] campos
- [ ] getters/setters
- [ ] ok.

### SV-35 — FieldResponseDTO expõe deprecatedAt/inherited/originTypeId (F5)
- Constraint Ref: RF-21, RF-19
- Depends on: SV-10
- Layer: Interface
- Type: DTO
- Priority: P1 · Risk: Low · Complexity: S
- Artifact: `backend/metadata/web/internal/.../dto/FieldResponseDTO.java`
- Context: expor novos campos.
- Technical Enforcement: Rule backend-coding-standards; Failure Mode: ausente.
- Acceptance Criteria: Success: campos presentes. Failure: ausente. Edge: null.
- Implementation Steps: adicionar campos.
- DoD:
- [ ] campos
- [ ] ok.

### SV-36 — ControllerExceptionHandler code para 6 exceções (F5)
- Constraint Ref: RF-22
- Depends on: SV-15
- Layer: Interface
- Type: Exception
- Priority: P0 · Risk: Low · Complexity: S
- Artifact: `backend/commons/.../exception/ControllerExceptionHandler.java` (ou metadata web advice)
- Context: `handleBase` acrescenta `code` para as 6 novas exceções.
- Technical Enforcement: Rule security-standard (erros genéricos); Failure Mode: sem code ⇒ cliente não distingue.
- Acceptance Criteria: Success: code presente na resposta. Failure: ausente. Edge: 404 anti-oráculo mantido.
- Implementation Steps: mapear 6 exceções em advice.
- DoD:
- [ ] mapping
- [ ] code
- [ ] compila
- [ ] ok.

### SV-37 — MetadataSchemaVersionIT (F6)
- Constraint Ref: RF-05..RF-07, RNF-02..RNF-04
- Depends on: SV-32, SV-33 (rotas), SV-26
- Layer: IntegrationTest
- Type: IntegrationTest
- Priority: P0 · Risk: High · Complexity: L
- Artifact: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/MetadataSchemaVersionIT.java`
- Context: 0 byte alterado (hash/estampa/contagem idênticos antes/depois de add/update/remove/setParent); 0 UPDATE em `metadata_json`; versão nova recebe schema novo, antiga mantém antigo; create grava v1; primeiro addField produz v2; patchStatus/update nome não bumpa; doc sem tipo ⇒ NULL; fixture pré-C-04 lido com `schemaVersion: null` sem 503/fallback; valor de campo deprecado preenchido devolvido.
- Technical Enforcement: Rule backend-integration-tests (PostgreSQL real, MockMvc); Failure Mode: 0 byte não provado ⇒ gate falha.
- Acceptance Criteria (BDD): todos os cenários acima verdes.
- Implementation Steps: criar IT estendendo AbstractIT; hash antes/depois; contagem.
- DoD:
- [ ] IT
- [ ] cenários verdes
- [ ] 0 byte provado
- [ ] ok.

### SV-38 — MetadataInheritanceIT (F6)
- Constraint Ref: RF-08..RF-11, RF-14
- Depends on: SV-32
- Layer: IntegrationTest
- Type: IntegrationTest
- Priority: P0 · Risk: High · Complexity: L
- Artifact: `backend/bootstrap/.../it/metadata/MetadataInheritanceIT.java`
- Context: herança no efetivo + validador exige herdado; override vence marcado sem duplicata; type-change 422; ciclo 422 + banco sem vínculo; profundidade 3 aceita / 4ª 422 incluindo re-parent; pai outro tenant 404 byte-idêntico; pai BLOCKED 422 sem cascata; delete pai 409; tumba do pai sai do filho + bump; ordem `(ordinal, field_key)`; update/remove de herdado 404; leitura com ciclo não estoura.
- Technical Enforcement: Rule backend-integration-tests; Failure Mode: cenário faltando ⇒ gate falha.
- Acceptance Criteria: todos os cenários verdes.
- Implementation Steps: criar IT.
- DoD:
- [ ] IT
- [ ] cenários verdes
- [ ] anti-oráculo
- [ ] ok.

### SV-39 — MetadataSchemaHistoryIT (F6)
- Constraint Ref: RF-03, RF-07, RF-25..RF-27, RNF-01
- Depends on: SV-33
- Layer: IntegrationTest
- Type: IntegrationTest
- Priority: P0 · Risk: High · Complexity: L
- Artifact: `backend/bootstrap/.../it/metadata/MetadataSchemaHistoryIT.java`
- Context: chaves exatas do snapshot + ordem; hash canônico muda com searchable/ordinal/value_rules; append-only; backfill v1; versão estampada sem linha ⇒ 404 sem fallback + WARN + anti-oráculo; tipo outro tenant 404; cascata cria linha para pai e filho; isolamento por company_id.
- Technical Enforcement: Rule backend-integration-tests; Failure Mode: append-only violado.
- Acceptance Criteria: todos os cenários verdes.
- Implementation Steps: criar IT.
- DoD:
- [ ] IT
- [ ] cenários verdes
- [ ] ok.

### SV-40 — DocumentTypeControllerIT revisado (F6)
- Constraint Ref: RF-21, RF-22
- Depends on: SV-32, SV-33, SV-34, SV-35, SV-36
- Layer: IntegrationTest
- Type: IntegrationTest
- Priority: P0 · Risk: Medium · Complexity: M
- Artifact: `backend/bootstrap/.../it/metadata/DocumentTypeControllerIT.java`
- Context: rotas novas com contrato real, `@HasPermission`, DTOs expondo novos campos.
- Technical Enforcement: Rule security-standard (L1 contagem); Failure Mode: rota sem @HasPermission.
- Acceptance Criteria: rotas novas verdes + contagem L1 justificada.
- Implementation Steps: revisar IT existente.
- DoD:
- [ ] IT
- [ ] rotas
- [ ] @HasPermission
- [ ] ok.

### SV-41 — MetadataFieldTypeIT expectativa revisada (F6)
- Constraint Ref: RF-13, RF-28
- Depends on: SV-28
- Layer: IntegrationTest
- Type: IntegrationTest
- Priority: P0 · Risk: Medium · Complexity: M
- Artifact: `backend/bootstrap/.../it/metadata/MetadataFieldTypeIT.java`
- Context: removeField deixa tumba (`deprecated_at` preenchido, `searchable=false`), campo some do efetivo, addField da mesma chave ⇒ 409 `FIELD_KEY_RETIRED`.
- Technical Enforcement: Rule backend-integration-tests; Failure Mode: expectativa antiga (DELETE físico).
- Acceptance Criteria: cenários verdes.
- Implementation Steps: revisar IT existente.
- DoD:
- [ ] IT
- [ ] tumba
- [ ] 409
- [ ] ok.

### SV-42 — Fechamento (F7)
- Constraint Ref: H1/H2/H6
- Depends on: SV-37, SV-38, SV-39, SV-40, SV-41
- Layer: Verification
- Type: Verification
- Priority: P0 · Risk: Medium · Complexity: M
- Artifact: `./mvnw clean install`
- Context: suite verde + contagens + gates estáticos + SchemaAlignmentTest verde + aprendizados no Brain.
- Technical Enforcement: Rule workflow-rules (H6 portão); Failure Mode: qualquer ❌ ⇒ não completa.
- Acceptance Criteria: Success: `./mvnw clean install` verde. Failure: falha ⇒ voltar. Edge: Docker/JDK ok.
- Implementation Steps: rodar suite; registrar contagens; `brain_store` aprendizados; atualizar workflow-state.json.
- DoD:
- [ ] suite verde
- [ ] contagens
- [ ] gates estáticos
- [ ] SchemaAlignmentTest
- [ ] brain_store
- [ ] workflow-state
- [ ] processos finalizados
- [ ] ok.

## 5. Coverage Validation

| tasks-gate critério | Evidência |
|---|---|
| Traceability 1:1 (PLAN → tasks) | SV-01..SV-42 = T01..T42 (42 tasks); §16 PLAN cobre 28/28 RF, 8/8 RNF, 14 invariantes |
| Metadata Enrichment (Priority/Risk/Type/dep) | §2 tabela preenchida para todas |
| Layer-to-Folder Mapping | Artifact paths absolutos `backend/...` em cada task |
| BDD Scenarios (Success/Failure/Edge) | §4 cada task tem os 3 |
| TDD Order (teste antes) | Implementation Steps listam teste antes de impl (exceto DDL/migration) |
| Granularidade (<2h) | tasks atômicas; ITs L mas escopo fechado |
| Mermaid Graph sem ciclos/órfãs | §3; caminho crítico declarado |
| Consistency (sem macro-tarefas inventadas) | 1:1 com PLAN §2..§9 |
| DoD Per Task | 4 checkboxes padrão + 1 específico em cada task |

RF coverage: RF-01 SV-05/SV-09 · RF-02 SV-05/SV-10 · RF-03 SV-05/SV-11 · RF-04 SV-06/SV-12 · RF-05 SV-26/SV-27 · RF-06 SV-23/SV-29 · RF-07 SV-30/SV-39 · RF-08 SV-20/SV-24 · RF-09 SV-31/SV-38 · RF-10 SV-24/SV-38 · RF-11 SV-20/SV-24 · RF-12 T05 FK + SV-38 · RF-13 SV-10/SV-28/SV-41 · RF-14 SV-28/SV-38 · RF-15 SV-19/SV-25 · RF-16 SV-25/SV-38 · RF-17 SV-26/SV-37 · RF-18 SV-29/SV-30/SV-32/SV-33 · RF-19 SV-09/SV-10/SV-16/SV-34/SV-35 · RF-20 SV-12/SV-17 · RF-21 SV-32/SV-33/SV-34/SV-35 · RF-22 SV-15/SV-36 · RF-23 SV-18/SV-26 · RF-24 SV-22/SV-29/SV-32 · RF-25 SV-27/SV-39 · RF-26 SV-13/SV-14/SV-33/SV-39 · RF-27 SV-05/SV-21/SV-26 · RF-28 SV-41. (28/28)
RNF coverage: RNF-01 SV-05/SV-19/SV-39 · RNF-02 SV-26/SV-37 · RNF-03 SV-06/SV-37 · RNF-04 SV-30/SV-37 · RNF-05 SV-19/SV-20 · RNF-06 SV-22/SV-27/SV-29 · RNF-07 SV-23/SV-24 · RNF-08 SV-04/SV-08. (8/8)

## Pendências

- Nenhuma lacuna do SPEC/PLAN. Precondição dura: C-03 landado (verificado em SV-03) — se ausente, F1 bloqueado.
- ITs em `backend/bootstrap/src/test/...` (não existe módulo `integration-test/` neste repo) — conforme AGENTS.md real.
- `TypeChanged` sem consumer hoje (F12 futuro) — N/A justificado em PLAN §18.

## Não feito (por escopo desta delegação)

Código, migration real, edição de PRD/ADR, git. Nenhum commit. Apenas TASKS.md.