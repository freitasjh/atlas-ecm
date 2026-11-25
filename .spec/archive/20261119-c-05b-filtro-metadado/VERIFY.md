# VERIFY — `c-05b-filtro-metadado` (onda 1, fatia B do C-05)

> Data: **2026-11-19**. Fase canônica: `Testing` → `Completed`.
> Insumos: `PROPOSAL.md`, `SPEC.md`, `PLAN.md`, `TASKS.md`, `workflow-state.json`, relatórios Surefire/Failsafe e review final.
> Proveniência do contrato: `ADR-003` §3.5 (interface/SQL/tipagem), §3.6 (códigos), §3.7 (anti-oráculo) e §7.2 (matriz (a)…(l)).
> Arquivo do ciclo: `.spec/archive/20261119-c-05b-filtro-metadado/`.

---

## Resultado das 3 dimensões

| Dimensão | Veredito | Base resumida |
|---|---|---|
| 1. **Completude** | ✅ **APROVADO** | 5/5 tasks `Done`; 12/12 casos (a)…(l) rastreados em SPEC/PLAN/TASKS/IT; DoD sem TODOs |
| 2. **Corretude** | ✅ **APROVADO** | `2253 = 1355 + 898`, 0 falhas / 0 erros / 0 skips; resolver antes da ACL; SQL parametrizada com corte de tenant; allowlist efetiva; tipagem; anti-oráculo; `total` = visíveis; legacy intacto |
| 3. **Coerência** | ✅ **APROVADO** | ADR-003 §3.5/§3.6/§3.7/§7.2 refletido; sem migration/frontend/rota nova; `DocumentControllerV1` sem diff; 0 Lombok e 0 `@Autowired` de campo em produção |

**VERIFY STATUS: APPROVED ✅** — 3/3 dimensões aprovadas, 0 🔴 técnico no review final.

---

## Dimensão 1 — Completude

### 1.1 Tasks — 5/5 ✅

| Task | Entrega | Status |
|---|---|---|
| BE-01 | Contrato `metadataField`/`metadataValue` + validação 400 | `Done` |
| BE-02 | `MetadataPredicateResolver`, 422s e allowlist | `Done` |
| BE-03 | Duas assinaturas nativas + corte de tenant | `Done` |
| BE-04 | Janela `CompanyDocumentMetadataWindow` + ACL/total/multi | `Done` |
| BE-05 | Consolidação (a)…(l), não-regressão (k) e suíte completa | `Done` |

Todos os checkboxes do backlog foram fechados; nenhum `N/A` foi inventado. Varredura `TODO|FIXME|HACK` no ciclo: **zero ocorrências**. Os arquivos físicos citados nas tasks existem no disco.

### 1.2 Rastreabilidade dos 12 casos — 12/12 ✅

Mesmas letras, mesmo significado e mesma tarefa dona em `SPEC.md` §9.2, `PLAN.md` §10.1, `TASKS.md` §5.1 e `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/MetadataFilterIT.java`:

| Caso | Prova | Caso | Prova |
|---|---|---|---|
| (a) par incompleto / limites → 400 | BE-01 | (b) tipo fora do escopo → 404 byte-idêntico | BE-02 |
| (c) casamento feliz → `total=1` | BE-04 | (d) tenant B não aparece | BE-04 |
| (e) sem READ ≡ sem casamento | BE-04 | (f) DRAFT de terceiro invisível | BE-04 |
| (g) `multi` por containment | BE-04 | (h) tipagem `NUMBER/DATE/BOOLEAN/ENUM` | BE-02 |
| (i) tumba fora da allowlist | BE-02 | (j) fixture corrompido + corte de tenant | BE-03 |
| (k) caminho legacy sem metadado | BE-05 | (l) 200 casados / 3 visíveis → `total=3` | BE-04 |

`MetadataFilterIT`: **12 testes, 0/0/0**. `DocumentControllerIT`: **26/0/0/0** (inclui D2 de filtro/cap). `MetadataIndexPlanIT`: **1/0/0/0**.

### 1.3 DoD da suíte ✅

Comando canônico do orchestrator em `backend/`:

```bash
env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -B clean install
```

Exit 0, **BUILD SUCCESS**, 49 módulos, 07:04 min, JDK 21 e Docker/Testcontainers PostgreSQL 16.9.

| Camada | Executados | Falhas | Erros | Skips |
|---|---:|---:|---:|---:|
| Surefire (unitário) | 1355 | 0 | 0 | 0 |
| Failsafe (`failsafe-summary.xml`) | 898 | 0 | 0 | 0 |
| **Total** | **2253 = 1355 + 898** | **0** | **0** | **0** |

---

## Dimensão 2 — Corretude

### 2.1 Contrato e resolução (ADR-003 §3.5.1–§3.5.3 / §3.6) ✅

- Par `metadataField`+`metadataValue` é acoplado; par incompleto, par sem `documentTypeId`, regex inválida e 513 caracteres respondem **400** `{message,status}`, sem `code`/`content`/`total`.
- `MetadataPredicateResolver.resolve(UUID, UUID, String, String)` usa apenas `DocumentTypeService.findById` com confronto de `companyId` e a lista **efetiva** (`getFields()`, herança achatada e tumbas fora). Não há quarto caminho de leitura de `metadata_definition`.
- Tipo de outro tenant e UUID inexistente produzem **404 byte-idêntico**. Chave fora da allowlist, deprecada ou `searchable=false` colapsam em **422 `METADATA_FIELD_NOT_SEARCHABLE`**; valor incompatível com `NUMBER`/`DATE`/`BOOLEAN` gera **422 `METADATA_VALUE_TYPE_MISMATCH`**. ENUM/lookup seguem como texto, sem oráculo de vocabulário.
- WARN de recusa registra `code` e `fieldKey`, nunca `rawValue`; corpos de erro não ecoam o valor submetido.

### 2.2 SQL e isolamento (ADR-003 §3.5.4 / §6.1 / §6.4) ✅

- Janela nativa parametrizada: `d.company_id = :companyId`, `d.deleted_at IS NULL`, `d.document_type_id = :documentTypeId`, `v.metadata_json @> CAST(:metadataPredicate AS jsonb)`, `ORDER BY d.created_at DESC, d.id ASC`; `q`/`status` opcionais e paginação por `setFirstResult`/`setMaxResults`.
- `hasBeyond` reutiliza a mesma janela com `limit 1`. Nenhum valor de cliente é concatenado na SQL.
- Caso (j) insere por JDBC um documento com `company_id=B` e `document_type_id` de A: a consulta com `companyId=A` retorna **0 linhas**, a consulta de controle sem `d.company_id` retorna **1 linha** e o controle com `companyId=B` retorna **1 linha**. A prova é sensível ao predicado de tenant, não apenas ao tipo já escopado.

### 2.3 Anti-oráculo, total e legacy (ADR-003 §3.7 / §7.2) ✅

- Resolver é chamado após `requireCompanyId()` e **antes** de `requireReadableRoot()`/`scanProjected()`; qualquer 404/422 propaga antes de existir janela ou contagem.
- ACL de nó, DRAFT e biblioteca de projeção permanecem no código existente: sem READ ≡ sem casamento, com corpos **byte-idênticos**; nenhum 403/404 por existência de documento.
- `total` é o conjunto **visível**: caso (l) com 200 casados e 3 grants retorna `total=3` e `content` com 3, sem página parcial; 503 genérico permanece em falha/budget/deadline.
- Caso (k) compara `content`, `page.totalElements` e `page.totalPages` da rota legacy com `DocumentRepository.findActiveByCompanyWindow` (JPQL intacto) no mesmo fixture. A janela sem nenhum parâmetro de metadado é idêntica à anterior; o predicado GIN só entra quando o par completo está presente.

### 2.4 Escopo e TDD ✅

- RED registrado em BE-01 (unitário), BE-02 (compilação), BE-03 (métodos ausentes) e BE-04 (testes escritos antes da janela). Caso (k) não teve RED por asserção na primeira escrita: a produção já estava correta; a não-tautologia foi provada por mutação temporária do helper da IT (`expected: 2 but was: 1`), revertida antes do gate final.
- Correções históricas da IT de BE-02 (`@RestController` no probe, bearer/tenant da fixture e caminho `$.page.totalElements`) estão registradas e anteriores ao gate verde.
- `git diff --unified=0` de `DocumentServiceImpl` não altera `scanProjected`, `projectDocumentWindow`, `resolveInChunks`, `toPage`, `requireWithinDeadline`, `projectionUnavailable`, budget, `@Transactional` nem `cap()`.

---

## Dimensão 3 — Coerência

### 3.1 ADR refletido ✅

`ADR-003` §3.5 (parâmetros, allowlist efetiva, tipagem, SQL e janela irmã), §3.6 (400/404/422/503 e ausência de 406), §3.7 (tenant, ACL, DRAFT, total, recusas antes da janela) e §7.2 (12 casos) estão refletidos no código e nas ITs. Nenhuma decisão nova foi absorvida silenciosamente: não há validação de vocabulário ENUM/lookup, nem segundo critério de metadado por requisição.

### 3.2 Fronteiras e escopo ✅

- Nenhuma migration nova, nenhum arquivo de `frontend/` alterado, nenhuma rota nova e nenhum código de permissão novo.
- `DocumentControllerV1.java` sem diff (`git diff --exit-code` ⇒ 0); `@Valid`, `@HasPermission("DOCUMENT_READ")` e `cap(pageable)` preservados.
- Produção sem Lombok e sem `@Autowired` de campo; injeção por construtor e getters/setters manuais. Domínio (`document/api`) sem dependência de JPA, web ou infraestrutura.
- `backend/.flattened-pom.xml` restaurado ao conteúdo de HEAD (`git diff --quiet -- backend/.flattened-pom.xml` ⇒ 0); a linha de `argLine` regenerada pelo build não faz parte da entrega.

### 3.3 Rastreabilidade documental ✅

`PROPOSAL/SPEC/PLAN/TASKS/VERIFY` e o estado do workflow apontam para `.spec/archive/20261119-c-05b-filtro-metadado/`. A entrada cronológica em `spec-developed.md` registra a data, as 12 ITs, a suíte de 2253 testes e o veredito 3/3.

---

## Ressalvas honestas (não bloqueantes)

1. **3 `@Autowired` de campo preexistentes** em `MetadataFilterIT.java:82,85,88`, heredados do padrão dos ITs Spring; nenhum foi introduzido por C-05b. A varredura em produção retornou zero ocorrências.
2. **RED do caso (k) por mutação do teste**, não por asserção na primeira escrita; registrado com o comando, a falha e a reversão da mutação em `TASKS.md` e no estado.
3. **Primeiras execuções de IT com falha de infraestrutura** (`Docker indisponível`) e três falhas históricas de fixture/probe em BE-02; todas corrigidas e superadas pelo gate final com Docker e PostgreSQL reais.
4. **Selo do harness ausente** (`HARNESS_SEAL_JSON` não publicado): afeta a contraprova mecanizada do gate, não este veredito técnico.
5. **Nenhum commit foi feito** neste fechamento; a árvore de trabalho concentra as alterações do ciclo e as alterações concorrentes de rebaseline/CI que não pertencem a esta feature.

---

## Veredito

```text
VERIFY STATUS: APPROVED ✅

Dimensões: Completude ✅ | Corretude ✅ | Coerência ✅
Tasks: 5/5 | Casos (a)…(l): 12/12 | Suíte: 2253 = 1355 + 898, 0/0/0
Bloqueadores técnicos: 0
Archive: .spec/archive/20261119-c-05b-filtro-metadado/
Próximo: C-06 — Versionamento MAJOR/MINOR (23/11→26/11); depois C-07 on-premise (27/11→02/12)
```
