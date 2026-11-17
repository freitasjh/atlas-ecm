# SPEC — `c-05a-gin-index` (C-05a, onda 1)

> Fonte: ADR-003 (accepted, `1de1bc0`), seção "Resolução da escalação ESC-C05-JANELA".
> PRD: `prd-metadados-ricos` (aprovado). RESEARCH: §4 (ADR c).
> Escopo: **índice GIN `jsonb_path_ops` + `idx_documents_current_version_id` + `MetadataIndexPlanIT`** (prova de plano por EXPLAIN parseado, com discriminador e mutação por DROP INDEX).
> Fora de escopo: filtro HTTP, allowlist, anti-oracle, `MetadataFilterIT` → C-05b.

---

## 1. Integridade arquitetural

### 1.1 ADRs e dependências

| ADR | Status | Papel neste ciclo |
|-----|--------|-------------------|
| ADR-001 (modelo de campo e validação) | accepted | fornece `searchable` em `metadata_definition` (coluna lida, não criada) |
| ADR-002 (schema versionado e herança) | accepted | fornece definição efetiva (`findEffectiveByType`), `deprecated_at`, `schema_version` |
| ADR-003 (índice GIN e consumidor) | accepted | governa o escopo do C-05a: DDL dos 2 índices, semântica de versão corrente, classe de operadores |

### 1.2 Bounded contexts afetados

- **document** (dbupdate: migration nova; impl: repository query de teste)
- **metadata** (consumidor indireto — `searchable` lido, não alterado)
- Nenhum bounded context novo.

### 1.3 Regras DDD e segurança

- Índice não altera isolamento de tenant: join obrigatório em `documents.company_id` (ADR-003 §3.4).
- Nenhuma permissão nova: `DOCUMENT_READ` já cobre a rota (ADR-003 F8).
- `searchable` não é permissão — nenhum código do catálogo criado/alterado.
- EX-01 vigente: `metadata_definition` sem `company_id` (isolamento derivado) — não reaberta.

---

## 2. Modelo de dados e eventos

### 2.1 ERD (alterações)

Nenhuma alteração de tabela/coluna. Apenas **índices**:

| Objeto | DDL congelado | Tabela | Papel |
|--------|---------------|--------|-------|
| `idx_document_versions_metadata_json` | `CREATE INDEX IF NOT EXISTS idx_document_versions_metadata_json ON document_versions USING GIN (metadata_json jsonb_path_ops);` | `document_versions` | fonte de candidatos por `chave=valor` |
| `idx_documents_current_version_id` | `CREATE INDEX IF NOT EXISTS idx_documents_current_version_id ON documents (current_version_id);` | `documents` | resolve cada hit do GIN para o documento dono sem seq scan |

### 2.2 Event Registry

Nenhum evento novo. C-05a não publica nem consome eventos.

### 2.3 Migrations (B4)

- **Nova migration**: `V20261117001__create_gin_index_metadata.sql` no módulo `document/dbupdate`.
- Localização: `backend/document/dbupdate/src/main/resources/db/migration/document/`
- `ddl-auto=none` — Flyway owns schema.
- Sem backfill, sem UPDATE, sem alteração de coluna.
- `CREATE INDEX IF NOT EXISTS` (idempotente).

### 2.4 Contrato HTTP

Nenhuma rota nova. C-05a não altera o contrato HTTP (o filtro é C-05b).

---

## 3. Qualidade e testabilidade

### 3.1 Invariantes de entidade

Nenhuma entidade alterada. `SchemaAlignmentTest` não é afetado (índice não é coluna).

### 3.2 Invariantes de workflow

N/A — C-05a é infraestrutura (índice) + teste de plano.

### 3.3 Estratégia de testes

**IT obrigatório**: `MetadataIndexPlanIT` em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/`.

Cenários:
1. **Prova de plano (índice usado)**: query com predicado de metadado (`@>`) → EXPLAIN parseado contém `idx_document_versions_metadata_json`.
2. **Discriminador**: query sem predicado de metadado → EXPLAIN NÃO contém o nome do índice (prova que o assert distingue).
3. **Mutação**: após `DROP INDEX idx_document_versions_metadata_json`, EXPLAIN não contém o nome do índice (prova que o assert detecta ausência).
4. **Fixture 20k**: gerada programaticamente, `ANALYZE` executado antes do EXPLAIN.
5. **Join por current_version_id**: o plano resolve cada hit do GIN com probe em `documents.current_version_id` via `idx_documents_current_version_id`.

**Unit**: nenhum (C-05a não altera código de produção além da migration).

**Cobertura**: N/A (infraestrutura + IT).

---

## 4. Estrutura e escopo

### 4.1 Domínio claro

- Módulo `document` (dbupdate: migration; impl: repository query de teste).
- IT em `bootstrap/src/test/java/.../it/metadata/MetadataIndexPlanIT`.

### 4.2 Fora de escopo (declarado)

- Filtro HTTP `metadataField`+`metadataValue`+`documentTypeId` → C-05b
- Allowlist `searchable`, anti-oracle, `MetadataFilterIT` → C-05b
- Busca full-text, ranking, facetas → C-13 (onda 3)
- Múltiplos critérios (AND/OR), operadores de faixa → fora do escopo (ADR-003 §10.3)
- UI do filtro → C-05b / frontend
- `CONCURRENTLY`, partição → operação/infra
- RF-11 (filtro por metadado) fica sem prova até C-05b — emenda declarada

### 4.3 Single file

N/A (migration + IT).

---

## 5. Delta Specs

| Documento Alvo | Tipo de Mudança | Seção Afetada |
|----------------|-----------------|---------------|
| `.agents/rules/db-migration-flyway.md` | MODIFIED | Adicionar nota sobre índice GIN jsonb_path_ops (padrão da casa) |
| `AGENTS.md` | NENHUM | — |

---

## 6. RF — requisitos funcionais

| RF | Descrição | Prova |
|----|-----------|-------|
| RF-C05a-01 | Índice GIN `jsonb_path_ops` criado em `document_versions.metadata_json` | Migration + `MetadataIndexPlanIT` (EXPLAIN contém nome) |
| RF-C05a-02 | Índice `idx_documents_current_version_id` criado em `documents(current_version_id)` | Migration + EXPLAIN (probe por índice) |
| RF-C05a-03 | `MetadataIndexPlanIT` prova que o plano usa o índice (com discriminador e mutação) | IT verde |
| RF-C05a-04 | Fixture 20k gerada programaticamente em < 30s | IT verde |
| RF-C05a-05 | `ANALYZE` executado antes do EXPLAIN | IT verde |

---

## 7. RNF — não funcionais

| RNF | Descrição | Prova |
|-----|-----------|-------|
| RNF-C05a-01 | Migration idempotente (`CREATE INDEX IF NOT EXISTS`) | Migration |
| RNF-C05a-02 | Sem backfill, sem UPDATE, sem alteração de coluna | Migration (só CREATE INDEX) |
| RNF-C05a-03 | Suíte completa 0 falhas | `mvn clean install` |
| RNF-C05a-04 | Nenhum código de produção alterado além da migration e da query de teste | diff review |

---

## 8. Perguntas abertas

Nenhuma. Escopo congelado pelo ADR-003.

---

## 9. Fatos verificados

- ADR-003 accepted (`1de1bc0`), seção "Resolução da escalação" define C-05a.
- `document_versions.metadata_json` é JSONB NOT NULL DEFAULT '{}' (F1 do ADR-003).
- `documents` não tem índice em `current_version_id` (F3 do ADR-003).
- `classpath:db/migration/document` já está nas locations (F15 do ADR-003).
- `ddl-auto=none` (F15).
- GIN sobre JSONB já é padrão da casa (2 índices em `company`) (F10).

---

## 10. SPEC-GATE

- [x] Escopo claro (índice + IT de plano)
- [x] Fora de escopo declarado (filtro, allowlist, anti-oracle → C-05b)
- [x] ADR referenciado (ADR-003 accepted)
- [x] Dependências identificadas (C-03, C-04 completed)
- [x] Estratégia de testes definida (MetadataIndexPlanIT)
- [x] Delta Specs listados
- [x] Sem ambiguidade sobre o que NÃO será feito

---

## 11. Não feito (por escopo desta delegação)

- Migration (B2)
- IT (B3)
- Review (B4)
- Verify (B5)
- Archive (B6)
