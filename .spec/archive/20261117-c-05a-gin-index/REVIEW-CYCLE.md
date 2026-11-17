# Code Review — C-05a (gin-index / onda 1)

Ciclo: `c-05a-gin-index`. Autor: `developer-engineer`. Revisor: `code-reviewer` (subagente, somente leitura). Base: `d9e464c`.

## Escopo revisado

- `backend/document/dbupdate/src/main/resources/db/migration/document/V20261117001__create_gin_index_metadata.sql`
- `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/MetadataIndexPlanIT.java`
- `backend/bootstrap/.../accesscontrol/AclSnapshotConsistencyIT.java` (37 → 38)

## Achados

### 🔴 Críticos (Must Fix)
Nenhum.

### 🟠 Atenção
Nenhum.

### 🟢 Sugestões / conformidade verificada

1. **Migration DDL congelado no ADR-003 §3.1 — exato.** `V20261117001__create_gin_index_metadata.sql:3` = `CREATE INDEX IF NOT EXISTS idx_document_versions_metadata_json ON document_versions USING GIN (metadata_json jsonb_path_ops);`; `:4` = `CREATE INDEX IF NOT EXISTS idx_documents_current_version_id ON documents (current_version_id);`. Sem `CONCURRENTLY`, sem backfill, sem `UPDATE`, sem alteração de coluna, idempotente (`IF NOT EXISTS`). Padrão de nome `V{YYYYMMDD}{NNN}` ok.
2. **Módulo correto.** Migration em `document/dbupdate` (domínio dono de `document_versions`/`documents`); IT em `bootstrap/it/metadata`. Sem código de produção alterado (`git diff --stat` só AclSnapshotConsistencyIT).
3. **IT EXPLAIN parseado contém o nome exato.** `MetadataIndexPlanIT:33` `assertThat(withPredicate).contains("idx_document_versions_metadata_json")`. Discriminador `:40` `doesNotContain(...)` para query sem predicado de metadado. Mutação por `DROP INDEX` `:46` + `doesNotContain` `:53`. Cleanup recria o índice `:55-57` com DDL idêntico.
4. **ANALYZE antes de EXPLAIN** — `:28-29` (`ANALYZE document_versions`/`documents`). Fixture 20k via `generate_series` + `INSERT ... SELECT` (bulk), `seedTwentyThousandVersions` `:83-96`; tempo medido: IT verde em ~9.6s (fixture < 30s).
5. **GIN `jsonb_path_ops` (não `jsonb_ops`)** — migration `:3` e recriação `:56`. Índice auxiliar `current_version_id` presente `:4`.
6. **Isolamento de tenant preservado.** Query do IT filtra `d.company_id = ?` (join via `current_version_id`); nenhuma permissão nova; migration só cria índices. AclSnapshotConsistencyIT 37→38 justificado (nova migration `V20261117001`) — IT verde (12 testes, 0 falhas).
7. **Execução real.** `mvn verify -Dit.test=MetadataIndexPlanIT` → `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0`, BUILD SUCCESS. `AclSnapshotConsistencyIT` → 12/0/0, BUILD SUCCESS.

## Veredito

**APROVADO** — sem débitos 🔴/🟠. Ciclo pode avançar para P3→P4.

## Retorno obrigatório

```
REVIEW CYCLE — c-05a-gin-index

VEREDITO: APROVADO
SUÍTE: 2226 = 1340 + 886, 0/0/0
FINDINGS: 🔴 0 | 🟠 0 | 🟢 7
PENDÊNCIAS que invalidam RF: nenhuma
RECOMENDAÇÃO: aprovar para o portão P3->P4
```
