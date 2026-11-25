# Implementation Plan — C-05b: filtro por metadado pesquisável

> **Fonte**: `.spec/archive/20261119-c-05b-filtro-metadado/SPEC.md` v1.0 + ADR-003 §3.5/§3.6/§3.7/§7.2.
> **Janela rebaselineada**: 2026-11-19 → 2026-11-20 (`.spec/prd/atlas-ecm-beta/REBASELINE-2026-11-18.md`).
> **Execução**: backend-only; JDK 21, Docker para Testcontainers; `mvn clean install` no reactor `backend/`.

---

## 1. Context & SPEC Traceability

- **Target Specification**: `.spec/archive/20261119-c-05b-filtro-metadado/SPEC.md`
- **Goal**: transformar o contrato congelado do ADR-003 em tarefas TDD, sem tocar o caminho sem metadado, sem migration nova e sem inventar parâmetro/status/code/assinatura.

### 1.1 SPEC Validation Report

- **Status**: **Strictly Validated** — 8 RF + 12 casos de IT + 5 RNF rastreados; 0 lacunas; 0 🔴/🟠 no scorecard `spec-review` (SPEC §10.2).
- **Identified Gaps/Warnings**: nenhum. Itens do checklist legado marcados N/A com base em código/ADR: Liquibase → Flyway; módulo `integration-test/` → `bootstrap`; `ObjectNotFoundException` → 404; bean validation → 400; 406 restrito à escrita.
- **Assumptions Made**: nenhuma. Onde o ADR não nomeia um método auxiliar (ex.: nome do `@AssertTrue`), o plano não o inventa — a tarefa usa apenas a anotação e o comportamento congelados.
- **Infra bootstrap**: **N/A justificado** — `V20261117001` (C-05a), C-03 e C-04 já estão entregues; não há TenantContext, datasource, fila ou índice novo para semear. A primeira tarefa é a camada de Interface (DTO), respeitando Interface → API/Domain → Data → Application → Integration.

## 2. Technical Strategy

### 2.1 Backend Strategy

- **Framework**: Spring Boot 4.1.1 / Java 21; monólito modular; JPA + `EntityManager` para a query nativa.
- **Padrão**: Janela irmã `CompanyDocumentMetadataWindow` implementando `CandidateWindow<DocumentEntity>`; `scanProjected`, `projectDocumentWindow`, `resolveInChunks` e `toPage` **inalterados**.
- **Serviço externo**: `metadata-api` via `DocumentTypeService.findById` — nenhuma dependência `impl → impl`; nenhum quarto caminho de leitura de definição.

### 2.2 Frontend Strategy

- **N/A** — nenhum componente, store, service ou rota frontend muda; contrato HTTP-only (SPEC §11).

### 2.3 Infrastructure Strategy

- **Deployment**: inalterado. **CI**: `.github/workflows/ci.yml` existente (frontend + backend `mvn clean install`) permanece; nenhum segredo/deploy novo.
- **DB**: nenhuma migration; Flyway locations e `ddl-auto=none` intactos. **Testes**: Testcontainers PostgreSQL 16 via `AbstractIT`.

## 3. Architecture Realization & Constraint Mapping

| SPEC Reference | Constraint | Enforcement Point | Failure Mode | Implementation Strategy |
|---|---|---|---|---|
| ADR-003 §3.5.1 / RF-02 | par acoplado, regex `[A-Z0-9_]{2,80}`, `Size(max=512)` | `DocumentFilterDTO` + `@Valid` no controller | 400 vira 200 ou 422 | `@AssertTrue`, `@Pattern`, `@Size`; controller assinatura intacta |
| ADR-003 §3.5.2 / RF-03 | lookup escopado; outro tenant ≡ inexistente | `MetadataPredicateResolver` | 404 divergente por tenant | `findById` + confronto `companyId` → `ObjectNotFoundException("Document type not found: <id>")` |
| ADR-003 §3.5.2 / RF-04 | allowlist = `getFields()` efetivo e `searchable` | `MetadataPredicateResolver` | campo deprecado filtrável; oráculo de schema | único ponto de leitura; 422 única para 3 causas |
| ADR-003 §3.5.3 / RF-05 | tipagem no servidor; `multi` define forma | `MetadataPredicateResolver` | BCE/eco de valor; `options` validado | `BigDecimal`, `LocalDate.parse`, literais booleanos; ENUM/lookup como texto |
| ADR-003 §3.5.4 / RF-06 | `d.company_id`, `deleted_at IS NULL`, `document_type_id`, join corrente, ordem total | `DocumentRepository` (query nativa) | vazamento cross-tenant; duplicata entre janelas | SQL parametrizado + `CAST(:metadataPredicate AS jsonb)`; `hasBeyond` reusa a mesma query |
| ADR-003 §3.7 / RF-07 | janela irmã; projeção/budget intactos | `DocumentServiceImpl.filter` | caminho sem metadado reescrito | escolha condicional da janela; `scanProjected`/`toPage` sem diff |
| ADR-003 §3.7 / RF-08 | recusa antes da janela, sem `content`/`total` | resolver + `filter` + handler | 403/404 vaza existência; recusa com contagem | resolver antes de `requireReadableRoot`; corpos mínimos; sem READ ≡ sem casamento |
| ADR-003 §3.6 / RNF-01 | sem 406, sem rota/migration nova, sem múltiplos pares | diff + IT-k | escopo estendido por acidente | nenhum arquivo de rota/migration tocado |
| AGENTS.md / RNF-02 | sem Lombok, sem `@Autowired` campo | todos os arquivos Java | quebra de padrão | construtor injection; getters/setters manuais |
| AGENTS.md / RNF-03 | IT em `bootstrap`, `AbstractIT`, MockMvc, `DatabaseCleaner.reset()` | `MetadataFilterIT` | IT fora do Failsafe | localização canônica; PostgreSQL 16 |
| AGENTS.md / RNF-04 | JDK 21 + Docker, 0 falhas | `mvn clean install` | build vermelho | verificação final BE-05 |
| ADR-003 §3.6 / RNF-05 | sem valor/PII em log; WARN com `code`+`fieldKey` | resolver + handler | valor vazado em erro/log | corpo só `CODE`/status; log sem `rawValue` |

## 4. Module & Code Structure

| Module Name | Responsibilities | Boundaries & Communication |
|---|---|---|
| `document/api` | `DocumentFilter` + 2 exceções 422 | contrato puro; sem JPA/web |
| `document/impl` | `MetadataPredicateResolver`, 2 métodos em `DocumentRepository`, `CompanyDocumentMetadataWindow`, escolha em `DocumentServiceImpl.filter` | usa `metadata-api`; nunca `metadata/impl` |
| `document/web/internal` | `DocumentFilterDTO` (@AssertTrue/@Pattern/@Size) e `DocumentWebMapper.toFilter` | mantém controller `@HasPermission/@Valid/cap` |
| `security/impl` | `GlobalExceptionHandler.handleBase` — 2 ramos `instanceof` | não depende de `document/api` por nome de domínio além das classes já importadas pelo handler; usa `CODE` estático |
| `bootstrap/src/test` | `MetadataFilterIT` (casos a-l) + `MetadataPredicateResolverTest` | `AbstractIT`, MockMvc, JDBC para fixtures corrompidos/tumba |

## 5. Risks & Complexity Analysis

- **🔥 CRITICAL — tenant predicate ausente**: `document_type_id` já é escopado, então dois tenants "normais" não detectam o bug. Mitigação obrigatória: BE-03 com caso (j) e consulta de controle sem o predicado.
- **🔥 CRITICAL — oráculo por recusa**: 422/404 com `total` ou corpo divergente vaza existência/contagem. Mitigação: resolver antes da janela (BE-02) + comparação byte a byte (IT-b/IT-e).
- **Alto — regressão do caminho sem metadado**: janela irmã e IT-k (BE-04/BE-05); nenhuma linha de `findActiveByCompanyWindow`/`scanProjected` alterada.
- **Médio — `searchable` lido por quarto caminho**: BE-02 usa apenas `findById`+`getFields()`; IT-i religa `searchable` por JDBC e continua 422.
- **Médio — budget/planner**: IT-l com 200 casados/3 visíveis; se o orçamento estourar, o comportamento correto é `503` genérico, não página parcial.

## 6. Implementation Phases & Dependencies

### Phase 1 — Contrato e resolução (Interface/API/Data)
- **Dependências**: C-03 + C-04 + C-05a (já entregues).
- **Escopo**: BE-01 (DTO/domínio/mapper), BE-02 (resolver + exceções + handler), BE-03 (repositório nativo).

### Phase 2 — Janela, projeção e ITs (Application/Integration)
- **Dependências**: Phase 1.
- **Escopo**: BE-04 (`CompanyDocumentMetadataWindow`, `filter`, casos c–g/l) e BE-05 (consolidação a–l + regressão).

### Phase 3 — Verificação
- **Dependências**: Phase 2.
- **Escopo**: `mvn clean install` com JDK 21/Docker; zero falhas; delta specs preparados para o `archive`.

## 7. Critical Execution Path

`BE-01` (contrato 400) → `BE-02` (resolver 404/422) → `BE-03` (query nativa + caso j) → `BE-04` (janela + ACL + casos c–g/l) → `BE-05` (suíte a–l + regressão k + build).

Caminho mínimo sem ramificação secundária; nenhum FE, nenhum evento, nenhuma migration.

## 8. Atomic Task Breakdown & Execution Graph

### Backend Tasks

- **[BE-01]** [ ] `Adicionar metadataField/metadataValue ao contrato e provar os 400 do caso (a)`
  - **Depends on**: None
  - **Layer**: Interface + API
  - **Artifact**: `DocumentFilterDTO`, `DocumentFilter`, `DocumentWebMapper`, `MetadataFilterIT` (caso a)
  - **Enforcement**: `@AssertTrue` (ambos ou nenhum; par exige `documentTypeId`), `@Pattern`, `@Size`; controller continua `@HasPermission/@Valid` e cap 100
  - **Constraint Ref**: ADR-003 §3.5.1/§3.6; RF-01, RF-02, IT-a, RNF-01
  - **Framework Detail**: Bean Validation → `MethodArgumentNotValidException` → `handleValidation` → 400 `{message,status}`
  - **TEST FIRST**: escrever em `MetadataFilterIT` os 5 pedidos HTTP / 4 categorias de (a) — só `metadataField`, só `metadataValue`, par sem `documentTypeId`, regex inválida, 513 chars — e vê-los vermelhos.
  - **IMPLEMENT**: acrescentar os dois `String` ao DTO/domínio, copiá-los no mapper. **Não** alterar assinatura nem anotações do controller.

- **[BE-02]** [ ] `Implementar MetadataPredicateResolver + exceções 422 + provar 404/422 (casos b,h,i)`
  - **Depends on**: BE-01
  - **Layer**: API + Application
  - **Artifact**: `MetadataPredicateResolver`, `MetadataFilterFieldNotSearchableException`, `MetadataFilterValueTypeMismatchException`, `GlobalExceptionHandler`, `MetadataPredicateResolverTest`, `MetadataFilterIT` (casos b,h,i)
  - **Frozen signature**: `String resolve(UUID companyId, UUID documentTypeId, String fieldKey, String rawValue)`
  - **Enforcement**: `resolve(UUID,UUID,String,String)` congelado; `findById` + `companyId`; `getFields()` efetivo; 404 uniforme com o **mesmo UUID**; 422 sem `content`/`total` e sem eco do valor; `ENUM`/lookup sem validação de vocabulário/UUID
  - **Constraint Ref**: ADR-003 §3.5.2/§3.5.3/§3.6; RF-03, RF-04, RF-05, RF-08, IT-b, IT-h, IT-i, RNF-05
  - **Framework Detail**: JUnit 5 + Mockito + AssertJ no unitário; Jackson para serializar o predicado; handler com dois ramos `instanceof` e `CODE` estático
  - **TEST FIRST**: unitário para allowlist/tipagem/404/422 e IT (b) com o mesmo UUID nos dois cenários, (h) tipos válidos/inválidos/ENUM fora de options, (i) tumba + `searchable` religado por JDBC.
  - **IMPLEMENT**: resolver (único leitor da allowlist), duas exceções `extends BaseException` com `CODE`, dois ramos no `handleBase`; log `WARN` com `code`+`fieldKey` apenas.

- **[BE-03]** [ ] `Implementar as duas assinaturas nativas e provar o corte de tenant (caso j)`
  - **Depends on**: BE-02
  - **Layer**: Data
  - **Artifact**: `DocumentRepository`, `MetadataFilterIT` (caso j)
  - **Frozen signatures**: `List<DocumentEntity> findActiveByCompanyWindowWithMetadata(UUID companyId, String q, DocumentStatus status, UUID documentTypeId, String metadataPredicateJson, int offset, int limit)` e `boolean hasActiveByCompanyCandidateBeyondWithMetadata(UUID companyId, String q, DocumentStatus status, UUID documentTypeId, String metadataPredicateJson, int offset)`
  - **Enforcement**: SQL exato de §3.5.4 com `d.company_id = :companyId`, `deleted_at IS NULL`, `document_type_id`, `v.id = d.current_version_id`, `v.metadata_json @> CAST(:metadataPredicate AS jsonb)`, ordem total; `hasBeyond` reusa a window com `limit=1`
  - **Constraint Ref**: ADR-003 §3.5.4/§6.1/§6.4; RF-06, IT-j
  - **Framework Detail**: `entityManager.createNativeQuery(sql, DocumentEntity.class)` + `setParameter`/`setFirstResult`/`setMaxResults`; PostgreSQL 16 via `AbstractIT`
  - **TEST FIRST**: escrever (j) com documento de B e `document_type_id` de A inseridos por JDBC; afirmar 0 linhas na chamada direta ao repositório e 1 linha na consulta de controle sem `d.company_id`.
  - **IMPLEMENT**: adicionar as duas assinaturas congeladas; nenhuma entidade, DTO ou migration nova.

- **[BE-04]** [ ] `Selecionar CompanyDocumentMetadataWindow no filter e provar ACL/total/multi (casos c,d,e,f,g,l)`
  - **Depends on**: BE-03
  - **Layer**: Application + Integration
  - **Artifact**: `DocumentServiceImpl` (record `CompanyDocumentMetadataWindow` + branch no `filter`), `MetadataFilterIT` (casos c,d,e,f,g,l)
  - **Enforcement**: resolver chamado **antes** de `requireReadableRoot`/`scanProjected`; `scanProjected`, `projectDocumentWindow`, `toPage`, budget 10/1000 intactos; `total=|visíveis|`; sem READ ≡ sem casamento byte a byte; DRAFT de terceiro invisível
  - **Constraint Ref**: ADR-003 §3.5.4/§3.7; RF-01, RF-05, RF-07, RF-08, IT-c, IT-d, IT-e, IT-f, IT-g, IT-l, RNF-01
  - **Framework Detail**: `@Transactional(REQUIRED, readOnly=true, REPEATABLE_READ)` preservado; MockMvc + JDBC para grants
  - **TEST FIRST**: escrever os 6 casos com mesmo `pageable`/fixture; (e) compara corpo de sem READ com o de nenhum casamento; (l) 200 casados/3 visíveis; (g) array containment e escalar em `multi`.
  - **IMPLEMENT**: adicionar record janela irmã e a escolha condicional no `filter`. Se `scanProjected`/`projectDocumentWindow`/`toPage` precisarem de diff, a tarefa está errada — parar e revisar.

- **[BE-05]** [ ] `Consolidar os 12 casos, registrar não-regressão (k) e rodar a suíte completa`
  - **Depends on**: BE-04
  - **Layer**: Integration + Verification
  - **Artifact**: `MetadataFilterIT` (revisão final dos casos a–l), relatório de `mvn clean install`
  - **Enforcement**: caso (k) com `content`/`total` idênticos ao comportamento atual; `DocumentControllerIT` (filtro/cap) e `MetadataIndexPlanIT` verdes; nenhum valor em log/corpo; 0 falhas/erros/skips
  - **Constraint Ref**: ADR-003 §7.2(k)/§7.3; IT-a…IT-l, RF-01, RNF-02, RNF-03, RNF-04
  - **Framework Detail**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw clean install` em `backend/` (Docker obrigatório)
  - **TEST FIRST**: rodar `MetadataFilterIT` inteiro primeiro; só depois a suíte completa. Nenhuma implementação de produção nesta tarefa — divergência volta para BE-01…BE-04.
  - **IMPLEMENT**: **nenhum arquivo de produção**; se houver falha, corrigir na tarefa de origem e reexecutar.

### Frontend Tasks

**N/A justificado** — nenhum arquivo frontend entra no escopo (ADR-003 §10.3; SPEC §2/§11).

## 9. Event Implementation Mapping

| Event Name | Producer Task ID | Outbox Task ID | Broker Task ID | Consumer Task ID |
|---|---|---|---|---|
| **Nenhum** | N/A | N/A | N/A | N/A |

**Justificativa**: C-05b é filtração síncrona sobre `documents`/`document_versions` e leitura de definição via `metadata-api`. Nenhum evento de domínio é publicado ou consumido; logo não há ciclo de 4 tarefas a gerar, e nenhum teste de idempotência de eventos é aplicável. A idempotência relevante é a de janela (ordem total + `consumed` em `scanProjected`), já preservada e verificada por IT-k.

## 10. Execution Readiness Checklist

- [x] Todas as tasks have valid dependencies (`BE-01 → BE-02 → BE-03 → BE-04 → BE-05`; sem ciclos).
- [x] Nenhum evento na SPEC — tabela de eventos marcada N/A com justificativa (§9).
- [x] Testes obrigatórios de isolamento multi-tenant presentes (BE-03/caso j) e de anti-oracle (BE-02/BE-04).
- [x] Testes de failure mode presentes (400/404/422/503 em BE-01/BE-02/BE-04).
- [x] Idempotência de eventos N/A; idempotência de janela coberta por IT-k.
- [x] Infra bootstrap N/A justificado (C-03/C-04/C-05a entregues); nenhuma migration nova.
- [x] Critical Execution Path contém só o core (§7).
- [x] Cada RF/Caso/RNF da SPEC aparece em pelo menos uma task (tabela abaixo).

### 10.1 RF → Task (cobertura 1:1)

**Casos canônicos do ADR-003 §7.2 rastreados neste plano**: **(a)** par incompleto/400 · **(b)** 404 uniforme · **(c)** casamento feliz · **(d)** isolamento HTTP · **(e)** sem READ · **(f)** DRAFT de terceiro · **(g)** multi-valor · **(h)** tipagem · **(i)** tumba · **(j)** corte de tenant load-bearing · **(k)** não-regressão · **(l)** total exato. Cada letra corresponde a `IT-<letra>` na tabela abaixo e à mesma letra em `TASKS.md` §5.1.

| Requisito | Task(s) | Requisito | Task(s) |
|---|---|---|---|
| RF-C05b-01 | BE-01, BE-04, BE-05 | IT-a | BE-01 |
| RF-C05b-02 | BE-01 | IT-b | BE-02 |
| RF-C05b-03 | BE-02 | IT-c | BE-04 |
| RF-C05b-04 | BE-02 | IT-d | BE-04 |
| RF-C05b-05 | BE-02, BE-04 | IT-e | BE-04 |
| RF-C05b-06 | BE-03 | IT-f | BE-04 |
| RF-C05b-07 | BE-04 | IT-g | BE-04 |
| RF-C05b-08 | BE-02, BE-04 | IT-h | BE-02, BE-04 |
| RNF-C05b-01 | BE-01, BE-04, BE-05 | IT-i | BE-02 |
| RNF-C05b-02 | BE-01…BE-05 | IT-j | BE-03 |
| RNF-C05b-03 | BE-05 | IT-k | BE-05 |
| RNF-C05b-04 | BE-05 | IT-l | BE-04 |
| RNF-C05b-05 | BE-02 | | |
