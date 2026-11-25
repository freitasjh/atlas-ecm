# Change Proposal: C-05b — filtro por metadado pesquisável

> **ID**: `c-05b-filtro-metadado`
> **Status**: `Approved` (escopo congelado por ADR-003 + rebaseline 2026-11-18; sem aprovação de código novo)
> **Author**: Codex (compilador SDD)
> **Date**: 2026-11-19
> **Source**: `.spec/prd/prd-metadados-ricos/ADRs/ADR-003-indice-gin-e-consumidor/ADR.md` §3.5, §3.6, §3.7, §7.2, §9; `.spec/prd/atlas-ecm-beta/REBASELINE-2026-11-18.md`; `workflow-state.json` (`ESC-C05-JANELA`, `FU-ROADMAP-13`)

---

## 1. Problem Statement

- **Contexto**: `GET /internal/documents/filter` hoje aceita apenas `q`, `status` e `documentTypeId` (ADR-003 F8). Os índices GIN de `document_versions.metadata_json` e `documents.current_version_id` já foram criados por C-05a (`V20261117001`), mas **não existe consumidor**: nenhuma query de produção usa `@>` (F6/F9).
- **Impacto atual**: `searchable` (ADR-001) e a definição efetiva (ADR-002) não têm superfície de consulta; RF-10/RF-11 ficam sem prova de ponta a ponta e o critério C-05 só teria plano de teste, não filtro real (ADR-003 §5, alternativa C4-iii recusada).
- **Evidência**: ADR-003 F4/F6/F8/F9/F11/F19; `MetadataIndexPlanIT` verde em C-05a (`VERIFY.md`, 2026-11-17) sem nenhuma chamada HTTP de filtro; janela rebaselineada **2026-11-19 → 2026-11-20** (REBASELINE §3).

## 2. Proposed Solution

**Resumo**: acrescentar, na rota existente, o par opcional acoplado `metadataField`/`metadataValue`, resolvido por um `MetadataPredicateResolver` que valida a allowlist efetiva e tipa o valor no servidor, com uma janela de candidatos nativa paralela à JPQL atual — sem nova rota, sem migration e sem alterar o caminho sem metadado.

**Abordagem**:
- `DocumentFilterDTO`/`DocumentFilter` ganham `metadataField` e `metadataValue` (`String`); `@AssertTrue` no DTO recusa par incompleto ou par sem `documentTypeId` com **400**; `@Pattern("^[A-Z0-9_]{2,80}$")` e `@Size(max = 512)` preservados (ADR-003 §3.5.1).
- `MetadataPredicateResolver.resolve(UUID companyId, UUID documentTypeId, String fieldKey, String rawValue)` (assinatura congelada) resolve o tipo por `DocumentTypeService.findById` + confronto de `companyId`, lê `DocumentType.getFields()` efetivo e devolve o JSON de containment já tipado; é o **único** ponto de leitura da allowlist no filtro (ADR-003 §3.5.2/§3.5.3).
- `DocumentRepository` ganha as duas assinaturas congeladas `findActiveByCompanyWindowWithMetadata(...)` e `hasActiveByCompanyCandidateBeyondWithMetadata(...)` com query nativa parametrizada `metadata_json @> CAST(:metadataPredicate AS jsonb)`, join por `current_version_id`, `d.company_id = :companyId`, `d.deleted_at IS NULL`, `d.document_type_id = :documentTypeId` e ordem `created_at DESC, id ASC` (ADR-003 §3.5.4).
- `DocumentServiceImpl.filter` escolhe `CompanyDocumentMetadataWindow` quando o par está presente e reusa `scanProjected` → `projectDocumentWindow` → `toPage` sem uma linha de mudança nesses métodos (ADR-003 §3.7).
- Recusas de critério (400/404/422) acontecem **antes** de qualquer janela e seus corpos não contêm `content` nem `total`; documento sem READ e "nenhum casamento" produzem o mesmo `200` (ADR-003 §3.7, régua §3.2 item 4).

**Alternativas descartadas** (todas do ADR-003 §5/§9): rota nova; coluna derivada; `jsonb_ops`; cliente enviar JSON; aceitar múltiplos pares; estender o 406 de escrita; emendar o critério C-05 entregando só o índice; adiar o consumidor para C-13.

## 3. Scope

### In Scope
- [ ] Contrato HTTP de `metadataField`/`metadataValue` na rota existente, mantendo `@HasPermission("DOCUMENT_READ")`, `@Valid`, cap de página 100 e assinatura do controller.
- [ ] `MetadataPredicateResolver` com allowlist da definição efetiva (`searchable=true`), tipagem `TEXT`/`NUMBER`/`DATE`/`BOOLEAN`/`ENUM` e forma escalar × `multi`.
- [ ] Exceções `MetadataFilterFieldNotSearchableException` e `MetadataFilterValueTypeMismatchException` (422, `CODE` estático) e seus corpos congelados no `GlobalExceptionHandler`.
- [ ] Duas assinaturas congeladas no `DocumentRepository` com query nativa parametrizada e `CompanyDocumentMetadataWindow` no `DocumentServiceImpl`.
- [ ] `MetadataFilterIT` em `backend/bootstrap/src/test/java/.../it/metadata/` com os casos **(a)…(l)** do ADR-003 §7.2, incluindo fixture corrompido por JDBC do caso (j) e total exato do caso (l).
- [ ] Regressão de `DocumentControllerIT` (inclui o teste D2 de filtro/cap), `MetadataIndexPlanIT` e da suíte atual (verdes, sem alteração de escopo).

### Out of Scope
- Nova rota, migration nova, coluna nova, backfill ou edição de `V20261117001` (C-05a já entregou os índices).
- Mudança no caminho sem metadado (continua JPQL em `findActiveByCompanyWindow`), no orçamento de 10 janelas/1.000 candidatos, em `projectDocumentWindow`, `resolveInChunks` ou `toPage`.
- `406` (é erro de **escrita** de metadado), validação de pertinência de `ENUM` a `options`, validação de UUID de campo `lookup`, múltiplos pares com `AND`/`OR`, faixas, ordenação por metadado, versão histórica, busca full-text/facetas e UI.
- Permissões novas: `DOCUMENT_READ` já cobre a rota; `searchable` não é permissão; L1/L2 intactos.
- Reescrita de `DocumentTypeControllerIT` para banco real (RF-12/Q-02) — pertence a C-04; aqui só se exige que continue verde.

## 4. Architecture Impact

| Aspecto | Impacto | ADR Necessário? |
|---------|---------|-----------------|
| Backend (`document/api`, `document/impl`, `document/web/internal`, `security/impl`) | 2 campos no domínio/DTO, 1 resolver, 2 métodos de repositório, 1 janela irmã, 2 exceções + 2 ramos de handler; controller mantém assinatura | Não — ADR-003 já cobre |
| Frontend | Nenhum (contrato HTTP-only; UI do filtro fora de escopo) | Não |
| Banco de dados | **Nenhuma migration nova**; consome `V20261117001__create_gin_index_metadata.sql` de C-05a | Não |
| Multi-tenancy | `d.company_id = :companyId` na query nativa + `documentTypeId` escopado no resolver; mesmo corte de ACL da projeção atual | Não — ADR-003 §3.4/§3.7 |
| Segurança / RBAC | `@HasPermission("DOCUMENT_READ")` inalterado; 2 códigos 422 congelados; nenhum `403` no filtro; nenhum eco de valor no corpo/log | Não — ADR-003 §3.6/§3.7 |
| Eventos (RabbitMQ/async) | Nenhum evento publicado ou consumido | Não |

## 5. Delta Preview

| Documento Alvo | Tipo de Mudança | Seção Afetada |
|----------------|-----------------|---------------|
| `.agents/rules/backend-integration-tests.md` | MODIFIED | "Localização"/"Obrigatório" — registrar `MetadataFilterIT` e o padrão de fixture corrompido por JDBC que prova `documents.company_id` (caso j) |
| `.agents/rules/security-standard.md` | MODIFIED | §3.2 item 4 — registrar o filtro como instância concreta: recusa sem `content`/`total` e `200` uniforme para sem READ × sem casamento |
| `AGENTS.md` | MODIFIED | "Estado atual"/"Testing" — atualizar contagem de ITs (111 → 112) e registrar o consumidor do GIN em C-05b |

> Estes deltas serão aplicados somente no `archive`, conforme `.agents/rules/sdd-workflow-standard.md`; nenhum arquivo acima é tocado nesta fase.

## 6. Risk Assessment

| Risco | Probabilidade | Impacto | Mitigação |
|-------|---------------|---------|-----------|
| Predicado de tenant removido da query nativa (tipo já escopado esconderia o bug) | Média | Alto — vazamento cross-tenant | Caso (j): fixture corrompido por JDBC com `company_id=B` e `document_type_id` de A; 0 linhas com predicado, 1 linha na consulta de controle sem predicado |
| Allowlist lida por quarto caminho (ex.: `metadata_definition` direto) | Média | Alto — campo deprecado reaparece e quebra EX-01 | Resolver usa apenas `DocumentTypeService.findById` + `getFields()` efetivo; caso (i) religa `searchable` por JDBC e continua 422 |
| Regressão do caminho sem metadado | Média | Alto — listagem existente muda | Janela irmã; `findActiveByCompanyWindow` e `scanProjected` intactos; caso (k) compara `content`/`total` com o comportamento atual e `DocumentControllerIT` continua verde |
| Oráculo por corpo de recusa com `total`/`content` | Baixa | Alto — vaza existência/contagem | Resolver executado antes de `requireReadableRoot`/`scanProjected`; corpos 400/404/422 só `{message,status[,code]}`; caso (e) compara byte a byte com "sem casamento" |
| Divergência de ordem entre janelas | Baixa | Médio — duplicata/omissão na paginação | `ORDER BY d.created_at DESC, d.id ASC` idêntico ao JPQL; `hasBeyond` usa a mesma query com limite 1 |
| Planner/budget com 200 casados | Média | Médio — 503 inesperado | Caso (l) com 200 casados e 3 visíveis prova que o orçamento (1.000 candidatos) não é estourado e que `total=3` |

## 7. Success Criteria

- [ ] Os 12 casos **(a)…(l)** de `MetadataFilterIT` (ADR-003 §7.2) existem e passam com PostgreSQL 16/Testcontainers.
- [ ] Requisição com `metadataField=ALVO` e `metadataValue` válido devolve `200`, `total=1` e o documento esperado (caso c); com valor inexistente devolve `content: []`, `total: 0` (caso f de §7.1).
- [ ] `metadataField=NAO_PESQUISAVEL`, `NAO_EXISTE` e campo deprecado produzem **o mesmo** corpo `422 METADATA_FIELD_NOT_SEARCHABLE`, sem `content`/`total` (§7.1 e, caso i, §7.2).
- [ ] Valor incompatível com `field_type` produz `422 METADATA_VALUE_TYPE_MISMATCH` sem eco do valor; `ENUM` fora de `options` produz `200` vazio (caso h).
- [ ] Tipo de outro tenant e UUID inexistente, com o par de metadado presente e o **mesmo UUID**, produzem corpo `404` byte-idêntico; sem o par, tipo de outro tenant mantém `200` vazio (caso b).
- [ ] Documento sem READ e documento de outro tenant nunca aparecem; sem READ ≡ sem casamento, byte a byte (casos d/e); DRAFT de terceiro invisível (caso f).
- [ ] Caso (j) falha se `d.company_id = :companyId` for removido; caso (l) prova `total=3` com 200 casados e 3 visíveis.
- [ ] Requisição sem os parâmetros de metadado é idêntica à atual; `DocumentControllerIT` (filtro/cap) e `MetadataIndexPlanIT` permanecem verdes (caso k).
- [ ] `mvn clean install` (backend, JDK 21, Docker) termina com 0 falhas/erros/skips; nenhuma migration nova; 0 Lombok; 0 `@Autowired` em campo.

## 8. Completion Metadata

- **Archived on**: —
- **Duration**: —
- **Archive path**: —
- **Files changed**: —
