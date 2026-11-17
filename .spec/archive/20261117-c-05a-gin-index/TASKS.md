# TASKS — `c-05a-gin-index` (C-05a)

> Derivado de: `.spec/backend/c-05a-gin-index/PLAN.md` + `SPEC.md`.
> Escopo: migration com 2 índices + `MetadataIndexPlanIT`.

---

## T1 — Migration V20261117001 (índices GIN + current_version_id)

**Módulo:** `document/dbupdate`
**Arquivo:** `backend/document/dbupdate/src/main/resources/db/migration/document/V20261117001__create_gin_index_metadata.sql`

### Cenários

- **Sucesso**: migration roda limpa, 2 índices criados, `SchemaAlignmentTest` verde.
- **Falha**: nome de índice diverge do contrato → IT falha (nome é o contrato).
- **Borda**: `IF NOT EXISTS` garante idempotência em re-run.

### DoD

- [ ] Arquivo criado com DDL congelado (ADR-003 §3.1)
- [ ] `CREATE INDEX IF NOT EXISTS idx_document_versions_metadata_json ON document_versions USING GIN (metadata_json jsonb_path_ops);`
- [ ] `CREATE INDEX IF NOT EXISTS idx_documents_current_version_id ON documents (current_version_id);`
- [ ] Sem backfill, sem UPDATE, sem alteração de coluna
- [ ] Sem `CONCURRENTLY`
- [ ] `mvn test -pl bootstrap -Dtest=SchemaAlignmentTest` verde

---

## T2 — Query nativa de teste (repositório document)

**Módulo:** `document/impl`
**Arquivo:** `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/repository/DocumentRepository.java` (ou novo método)

### Cenários

- **Sucesso**: query nativa com `@>` retorna resultados filtrados por metadado.
- **Falha**: query sem índice (seq scan) → IT detecta ausência do nome no EXPLAIN.
- **Borda**: fixture 20k com distribuição uniforme de metadados.

### DoD

- [ ] Método nativo adicionado (ou uso de EntityManager no IT)
- [ ] Query usa `@>` (jsonb containment) joinando `documents.current_version_id = document_versions.id`
- [ ] Filtro por `company_id` na cláusula WHERE (isolamento de tenant)
- [ ] Nenhuma alteração de entidade ou DTO

---

## T3 — MetadataIndexPlanIT

**Módulo:** `bootstrap (test)`
**Arquivo:** `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/MetadataIndexPlanIT.java`

### Cenários

- **Sucesso**: EXPLAIN contém `idx_document_versions_metadata_json` para query com predicado de metadado.
- **Falha**: discriminador — EXPLAIN sem predicado NÃO contém o nome do índice.
- **Borda**: mutação por DROP INDEX → EXPLAIN não contém o nome (prova que o assert distingue).

### DoD

- [ ] Fixture 20k gerada programaticamente em < 30s
- [ ] `ANALYZE document_versions;` executado antes do EXPLAIN
- [ ] EXPLAIN parseado contém `idx_document_versions_metadata_json`
- [ ] Discriminador: query sem `@>` não contém o nome
- [ ] Mutação: após DROP INDEX, EXPLAIN não contém o nome
- [ ] Índice recriado após mutação (cleanup)
- [ ] Testcontainers PostgreSQL 16

---

## T4 — Suíte completa

**Módulo:** reactor

### DoD

- [ ] `mvn clean install` → 0 falhas, 0 erros, 0 skips
- [ ] `mvn clean install -Pintegration` → 0 falhas
- [ ] `SchemaAlignmentTest` 7/7
- [ ] Nenhum código de produção alterado além da migration e da query de teste

---

## Rastreabilidade

| RF | Task | Prova |
|----|------|-------|
| RF-C05a-01 | T1 | Migration + IT (EXPLAIN contém nome) |
| RF-C05a-02 | T1 | Migration + IT (probe por índice) |
| RF-C05a-03 | T3 | IT verde |
| RF-C05a-04 | T3 | IT verde (fixture < 30s) |
| RF-C05a-05 | T3 | IT verde (ANALYZE antes de EXPLAIN) |
| RNF-C05a-01..04 | T1, T3, T4 | Migration + IT + suíte |
