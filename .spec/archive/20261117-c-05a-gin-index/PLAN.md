# PLAN — `c-05a-gin-index` (C-05a)

> Derivado de: `.spec/backend/c-05a-gin-index/SPEC.md` + ADR-003 §3.1/§7.
> Escopo: migration com 2 índices + `MetadataIndexPlanIT` (prova de plano por EXPLAIN).

---

## 1. Restrições técnicas

- **Módulo document/dbupdate**: migration nova (V20261117001). `ddl-auto=none`.
- **Módulo bootstrap**: IT em `backend/bootstrap/src/test/java/.../it/metadata/MetadataIndexPlanIT`.
- **PostgreSQL 16**: GIN com `jsonb_path_ops` suportado. `EXPLAIN` parseável.
- **Fixture 20k**: gerada programaticamente no IT (não via migration). `ANALYZE` antes do EXPLAIN.
- **Sem alteração de entidade**: `SchemaAlignmentTest` não afetado.
- **Sem código de produção** além da migration e da query de teste no repositório.

---

## 2. Mapeamento de tasks

| Task | Módulo | Descrição | Dependência |
|------|--------|-----------|-------------|
| T1 | document/dbupdate | Criar migration V20261117001 com 2 índices (GIN + current_version_id) | — |
| T2 | document/impl | Adicionar query nativa de teste no repositório (ou usar EntityManager direto no IT) | T1 |
| T3 | bootstrap (test) | Criar `MetadataIndexPlanIT` com fixture 20k + ANALYZE + EXPLAIN + discriminador + mutação | T1, T2 |
| T4 | bootstrap (test) | Rodar suíte completa, verificar 0 falhas | T3 |

---

## 3. Modo de falha

- Se o planner não usar o índice (seq scan): a migration pode estar errada ou a fixture insuficiente. Verificar `ANALYZE` e volume de dados.
- Se o discriminador falhar (índice aparece em query sem predicado): o assert está fraco. Revisar o EXPLAIN parseado.
- Se a mutação não detectar ausência: o assert não está checando o nome do índice. Corrigir.

---

## 4. Critérios de aceite

1. Migration V20261117001 criada com `CREATE INDEX IF NOT EXISTS` para ambos os índices.
2. `MetadataIndexPlanIT` verde: EXPLAIN contém `idx_document_versions_metadata_json`.
3. Discriminador: EXPLAIN sem predicado de metadado NÃO contém o nome do índice.
4. Mutação: após DROP INDEX, EXPLAIN não contém o nome.
5. Fixture 20k em < 30s.
6. Suíte completa 0 falhas.
7. Nenhum código de produção alterado além da migration e da query de teste.
