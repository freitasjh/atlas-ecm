# Change Proposal: C-05a — Índice GIN + Prova de Plano (Metadata-Driven Search)

> **ID**: `c-05a-gin-index`
> **Status**: `Draft`
> **Author**: orchestrator
> **Date**: 2026-11-17
> **Source**: ADR-003 (`prd-metadados-ricos/ADRs/ADR-003-indice-gin-e-consumidor/ADR.md`), seção "Resolução da escalação ESC-C05-JANELA"

---

## 1. Problem Statement

- **Contexto**: O filtro por metadado pesquisável (`metadataField` + `metadataValue` + `documentTypeId`) exige um índice GIN em `document_versions.metadata_json` para performance aceitável. Sem o índice, cada query faz seq scan sobre o JSONB.
- **Impacto atual**: A C-05b (filtro + anti-oracle) depende do índice existir e do plano de execução provado. Sem C-05a, a C-05b não tem fundação de performance.
- **Evidência**: ADR-003 §7.1 — `MetadataIndexPlanIT` (fixture 20k, ANALYZE, EXPLAIN, discriminador, mutação por DROP INDEX). C-05 completo excede a janela em 2 dias úteis; fatiado em C-05a (dentro da janela) + C-05b (data nova).

---

## 2. Proposed Solution

**Resumo**: Criar o índice GIN `jsonb_path_ops` em `document_versions.metadata_json`, o índice auxiliar `idx_documents_current_version_id`, e provar via `MetadataIndexPlanIT` que o plano de execução usa o índice (com discriminador e mutação por DROP INDEX).

**Abordagem**:
- Migration SQL com `CREATE INDEX ... USING GIN (metadata_json jsonb_path_ops)` na tabela `document_versions` (módulo `document/dbupdate`).
- Índice auxiliar `idx_documents_current_version_id` em `documents(current_version_id)` para o join.
- `MetadataIndexPlanIT`: fixture 20k registros, `ANALYZE`, `EXPLAIN` parseado, discriminador (query sem predicado de metadado não contém o nome do índice), mutação por `DROP INDEX` (prova que o assert distingue).
- Query de repositório (não de produção) — a prova é sobre o plano, não sobre o endpoint HTTP.

**Alternativas descartadas**:
- `jsonb_ops` (índice mais pesado, cobre mais operadores — recusado em ADR-003 §3.1.5).
- Índice por campo ou índice parcial de metadado — recusados em ADR-003 §10.3.
- `CONCURRENTLY` — fora desta onda (operação/infra).

---

## 3. Scope

### In Scope
- [ ] Migration: índice GIN `jsonb_path_ops` em `document_versions.metadata_json`
- [ ] Migration: índice `idx_documents_current_version_id` em `documents(current_version_id)`
- [ ] `MetadataIndexPlanIT` com fixture 20k, ANALYZE, EXPLAIN parseado, discriminador, mutação por DROP INDEX
- [ ] Verificação de `SchemaAlignmentTest` (sem alteração de entidade — só índice)

### Out of Scope
- Filtro HTTP `metadataField`+`metadataValue`+`documentTypeId` → C-05b
- Allowlist `searchable`, anti-oracle, `MetadataFilterIT` → C-05b
- Busca full-text, ranking, facetas → C-13 (onda 3)
- Múltiplos critérios (AND/OR), operadores de faixa → fora do escopo (ADR-003 §10.3)
- UI do filtro → C-05b / frontend
- `CONCURRENTLY`, partição → operação/infra

---

## 4. Architecture Impact

| Aspecto | Impacto | ADR Necessário? |
|---------|---------|-----------------|
| Backend (módulos afetados) | `document/dbupdate` (migration), `document/impl` (repository query de teste) | Não — ADR-003 já aceito |
| Frontend (componentes/stores) | Nenhum | Não |
| Banco de dados (migrations) | Nova migration V20261117xxx — 2 índices | Sim (migration nova) |
| Multi-tenancy | Índice não altera isolamento; join por `current_version_id` já escopado por tenant na query | Não |
| Segurança / RBAC | Nenhuma mudança — `DOCUMENT_READ` já cobre a rota (F8) | Não |
| Eventos (Kafka/async) | Nenhum | Não |

---

## 5. Delta Preview

| Documento Alvo | Tipo de Mudança | Seção Afetada |
|----------------|-----------------|---------------|
| `.agents/rules/db-migration-flyway.md` | MODIFIED | Adicionar nota sobre índice GIN jsonb_path_ops |
| `AGENTS.md` | NENHUM | — |

---

## 6. Risk Assessment

| Risco | Probabilidade | Impacto | Mitigação |
|-------|---------------|---------|-----------|
| Índice não usado pelo planner (seq scan) | Média | Alto | `MetadataIndexPlanIT` com EXPLAIN parseado + discriminador + mutação por DROP INDEX |
| Fixture 20k lenta em CI | Baixa | Médio | Fixture gerada programaticamente, não via migration |
| Índice bloqueia writes (lock) | Baixa | Médio | `CREATE INDEX` (não CONCURRENTLY) em janela de manutenção; aceito (ADR-003 §3.1.5) |
| Migration quebra SchemaAlignmentTest | Baixa | Alto | Índice não altera coluna/entidade — teste não afetado |

---

## 7. Success Criteria

- [ ] Migration V20261117xxx criada com 2 índices (GIN + current_version_id)
- [ ] `MetadataIndexPlanIT` verde: EXPLAIN parseado contém o nome do índice GIN
- [ ] Discriminador: query sem predicado de metadado NÃO contém o nome do índice
- [ ] Mutação: após DROP INDEX, EXPLAIN não contém o nome do índice (prova que o assert distingue)
- [ ] Fixture 20k gerada programaticamente em < 30s
- [ ] `ANALYZE` executado antes do EXPLAIN
- [ ] Suíte completa 0 falhas
- [ ] Nenhum código de produção alterado além da migration e da query de teste

---

## 8. Dependências

- **ADR-003** (accepted, merged) — governa o escopo
- **C-04** (completed, archived) — fornece `metadata_json` em `document_versions`, `schema_version`, `searchable` em `metadata_definition`
- **C-03** (completed, archived) — fornece `metadata_definition` com `searchable` e `document_type_id`
- **EX-01** — vigente (metadata_definition sem company_id, isolamento derivado)
