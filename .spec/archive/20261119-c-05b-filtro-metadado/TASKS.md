# Execution Backlog — C-05b: filtro por metadado pesquisável

## 1. Traceability Context

- **Source SPEC**: `./.spec/archive/20261119-c-05b-filtro-metadado/SPEC.md` (v1.0, 2026-11-19)
- **Source PLAN**: `./.spec/archive/20261119-c-05b-filtro-metadado/PLAN.md`
- **Goal**: executar o contrato congelado do ADR-003 em TDD, com os casos (a)…(l) de `MetadataFilterIT` rastreados até o arquivo físico.
- **Janela**: 2026-11-19 → 2026-11-20 (rebaseline 2026-11-18). Sem commit automático.

## 2. Sprint Summary

| Phase | Task ID | Type | Priority | Risk | Complexity | Status |
|-------|---------|------|----------|------|------------|--------|
| Phase 1 — Contrato | BE-01 | API | P0 | Medium | 1 point | Done (IT (a) verde; ver evidência) |
| Phase 1 — Resolução | BE-02 | Domain/API | P0 | High | 2 points | Done (IT verde; ver evidência) |
| Phase 1 — Data | BE-03 | Infra | P0 | High | 2 points | Done (IT verde; ver evidência) |
| Phase 2 — Aplicação | BE-04 | Application/Integration | P0 | High | 2 points | Done (review aprovado; IT 11/11 verde; ver evidência) |
| Phase 3 — Verificação | BE-05 | Test | P0 | Medium | 1 point | Done (suíte completa verde; ver evidência) |

## 3. Dependency Graph

```mermaid
graph TD
    BE-01 --> BE-02
    BE-02 --> BE-03
    BE-03 --> BE-04
    BE-04 --> BE-05
    BE-01 --> BE-05
```

Sem ciclos; nenhuma tarefa órfã (BE-05 recebe também a aresta direta de BE-01 para o caso k/não-regressão).

---

## 4. Task Backlog

### Task `BE-01`: Adicionar `metadataField`/`metadataValue` ao contrato e provar os 400 do caso (a)

*Mapped directly from PLAN.md §8 — BE-01*

- **Constraint Ref**: ADR-003 §3.5.1/§3.6; RF-C05b-01, RF-C05b-02, IT-a, RNF-C05b-01
- **Depends on (PLAN)**: None
- **Dependency Type**: Hard
- **Layer**: Interface + API
- **Task Type**: API
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: No
- **Artifact**: `DocumentFilterDTO`, `DocumentFilter`, `DocumentWebMapper`, primeira fatia de `MetadataFilterIT`
- **Framework Detail**: Bean Validation (`@AssertTrue`, `@Pattern`, `@Size`) → `MethodArgumentNotValidException` → `handleValidation` → **400** `{message,status}`

#### 📝 Context & Domain Impact
- **Description**: o cliente passa a enviar o par opcional acoplado na rota existente; nenhuma rota nova, nenhuma assinatura de controller alterada.
- **Domain Impact**: `DocumentFilter` passa a transportar `metadataField`/`metadataValue`; o caminho sem metadado permanece bytecode-equivalente.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: ambos ou nenhum; par sem `documentTypeId` ⇒ 400; `^[A-Z0-9_]{2,80}$`; `metadataValue` ≤ 512; `@HasPermission("DOCUMENT_READ")`, `@Valid` e cap 100 intactos.
- **Failure Mode**: par incompleto vira filtro silencioso (vazamento de semântica) ou erro 422/406 indevido.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: par completo + `documentTypeId` válido.
  - **Given** `metadataField=CPF`, `metadataValue=ALVO`, `documentTypeId` do tenant
  - **When** `GET /internal/documents/filter`
  - **Then** a requisição chega ao serviço sem erro de validação (o resultado depende de BE-02…BE-04)
- **Scenario 2 (Failure Mode — par incompleto)**: só `metadataField`, só `metadataValue` ou par sem `documentTypeId`.
  - **Given** DTO incompleto
  - **When** `@Valid` é aplicado
  - **Then** **400** `{message,status}`, sem `code`, sem `content`, sem `total`
- **Scenario 3 (Edge Case — limites)**: `metadataField` fora do regex e `metadataValue` com 513 caracteres.
  - **Given** valores nos limites proibidos
  - **When** a requisição é feita
  - **Then** **400**; 512 caracteres é aceito na validação

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/MetadataFilterIT.java`: **TEST FIRST** — escrever os 5 pedidos HTTP / 4 categorias de (a) e confirmar vermelho no unitário; o RED da IT por Docker ausente foi superado pelo gate final com Testcontainers (ver evidência).
- [x] **IMPLEMENT** — `backend/document/web/internal/src/main/java/br/com/fusionlf/ecm/document/web/internal/dto/DocumentFilterDTO.java`: implementar `@AssertTrue`, `@Pattern`, `@Size` e os dois getters/setters (sem Lombok).
- [x] `backend/document/api/src/main/java/br/com/fusionlf/ecm/document/api/domain/DocumentFilter.java`: acrescentar os dois campos `String` com getters/setters manuais.
- [x] `backend/document/web/internal/src/main/java/br/com/fusionlf/ecm/document/web/internal/mapper/DocumentWebMapper.java`: copiar os dois campos em `toFilter`.
- [x] **NÃO** editar `DocumentControllerV1.java` — assinatura, anotações e `cap()` ficam como estão.

#### 🏁 Definition of Done (DoD)
- [x] Teste (a) escrito antes dos arquivos de produção.
- [x] 5 pedidos HTTP / 4 categorias de (a) com 400 e corpo sem `content`/`total`/`code` assertados; prova verde no unitário e na IT (a) com Docker/Testcontainers, confirmada na suíte completa.
- [x] Controller sem diff; cap 100 preservado.
- [x] Sem Lombok e sem `@Autowired` de campo.

#### Evidência de execução BE-01 (2026-11-19)

- **RED antes da implementação** (unitário, sem Docker): `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q test -pl document/web/internal -am -Dtest=DocumentFilterDTOValidationTest -Dsurefire.failIfNoSpecifiedTests=false` ⇒ `Tests run: 5, Errors: 4` (`NotWritablePropertyException: metadataField`); o quinto teste (sem metadado) já passava.
- **RED da IT antes da implementação**: `JAVA_HOME=... ./mvnw -q -Pintegration verify -pl bootstrap -am -Dtest=NoSuchUnitTest -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=MetadataFilterIT -Dfailsafe.failIfNoSpecifiedTests=false` ⇒ compilou; `Tests run: 1, Errors: 1` por `IllegalStateException: Could not find a valid Docker environment` em `AbstractIT.<clinit>` — **não** foi uma falha de asserção.
- **GREEN após a implementação**: mesmo comando unitário ⇒ exit 0. Suite completa `JAVA_HOME=... ./mvnw -q test` em `backend/` ⇒ exit 0.
- **Verificado posteriormente**: os 5 pedidos HTTP do caso (a) em PostgreSQL/Testcontainers; `MetadataFilterIT` fechou 12/0/0/0 no gate final e na suíte completa de 2253 testes (registro em BE-05).

---

### Task `BE-02`: Implementar `MetadataPredicateResolver` + exceções 422 e provar os casos (b), (h), (i)

*Mapped directly from PLAN.md §8 — BE-02*

- **Constraint Ref**: ADR-003 §3.5.2/§3.5.3/§3.6/§3.7; RF-C05b-03, RF-C05b-04, RF-C05b-05, RF-C05b-08, IT-b, IT-h, IT-i, RNF-C05b-05
- **Depends on (PLAN)**: BE-01
- **Dependency Type**: Hard
- **Layer**: API + Application
- **Task Type**: Domain/API
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `MetadataPredicateResolver`, 2 exceções, `GlobalExceptionHandler`, `MetadataPredicateResolverTest`, fatia de `MetadataFilterIT`
- **Framework Detail**: construtor injection; `DocumentTypeService.findById` (`metadata-api`); Jackson para o predicado; JUnit 5 + Mockito + AssertJ
- **Frozen signature**: `String resolve(UUID companyId, UUID documentTypeId, String fieldKey, String rawValue)`

#### 📝 Context & Domain Impact
- **Description**: resolve a allowlist e tipa o valor no servidor, produzindo o JSON de containment; é o único leitor de definição no caminho do filtro.
- **Domain Impact**: nenhuma regra de negócio de documento muda; apenas a interpretação do critério de consulta.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: assinatura `resolve(UUID companyId, UUID documentTypeId, String fieldKey, String rawValue)`; `findById` + confronto `companyId`; `getFields()` efetivo; 404 uniforme; 422 com `CODE` estático; sem eco do valor; ENUM/lookup sem validação de vocabulário/UUID; recusa antes da janela.
- **Failure Mode**: quarto caminho de leitura revive campo deprecado; corpo de 422 distingue as três causas; valor vazado em log/corpo.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: campo `searchable` e valor compatível.
  - **Given** tipo do tenant A com `CPF` (`TEXT`, `searchable=true`)
  - **When** `resolve(A, typeId, "CPF", "ALVO")`
  - **Then** devolve `{"CPF":"ALVO"}` (ou `{"CPF":["ALVO"]}` se `multi`)
- **Scenario 2 (Failure Mode — 404 uniforme)**: tipo de outro tenant × UUID inexistente.
  - **Given** **o mesmo UUID** existe no tenant B e depois não existe
  - **When** resolver é chamado a partir de A com o par de metadado
  - **Then** `404` `{message:"Document type not found: <id>", status:404}` byte-idêntico nos dois cenários
- **Scenario 3 (Edge Case — 422 e não-validação)**: campo não elegível, valor inválido, ENUM fora de `options`, lookup inexistente.
  - **Given** `NAO_PESQUISAVEL`/`NAO_EXISTE`/campo deprecado, `NUMBER="abc"`, `BOOLEAN="TRUE"`, ENUM fora de options, lookup UUID inexistente
  - **When** resolver/typings são executados
  - **Then** 422 `METADATA_FIELD_NOT_SEARCHABLE` ou `METADATA_VALUE_TYPE_MISMATCH` sem `content`/`total` e sem eco do valor; ENUM e lookup seguem como texto e casam/não casam sem erro

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/document/impl/src/test/java/br/com/fusionlf/ecm/document/impl/filter/MetadataPredicateResolverTest.java`: **TEST FIRST** — allowlist/tipagem/404/422 com mocks de `DocumentTypeService`.
- [x] `MetadataFilterIT.java`: **TEST FIRST** — caso (b) com o mesmo UUID nos dois cenários; caso (h) com tipos válidos/inválidos e ENUM fora de options; caso (i) com deprecado + `searchable` religado por JDBC.
- [x] **IMPLEMENT** — `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/filter/MetadataPredicateResolver.java`: implementar a assinatura congelada e o único ponto de leitura da allowlist.
- [x] `backend/document/api/src/main/java/br/com/fusionlf/ecm/document/api/exception/MetadataFilterFieldNotSearchableException.java` e `MetadataFilterValueTypeMismatchException.java`: `extends BaseException(CODE, HttpStatus.UNPROCESSABLE_ENTITY)` com `CODE` estático; **sem** `CodedException` (evita duplo `code`).
- [x] `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/web/advice/GlobalExceptionHandler.java`: dois ramos `instanceof` em `handleBase` acrescentando `code`; nada mais.
- [x] Log: uma linha `WARN` com `code` e `fieldKey`; **nunca** `rawValue`.

#### 🏁 Definition of Done (DoD)
- [x] Testes escritos antes do resolver e das exceções.
- [x] Casos (b), (h), (i) verdes; corpos byte-comparados onde exigido. ✅ Gate final com Docker e Testcontainers registrado abaixo.
- [x] `OPTIONS`/`lookup` não validados; nenhum valor submetido em corpo/log.
- [x] Nenhum quarto caminho de leitura de `metadata_definition`.

#### Evidência de execução BE-02 (2026-11-19)

- **RED antes da implementação**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q test -pl document/impl -am -Dtest=MetadataPredicateResolverTest -Dsurefire.failIfNoSpecifiedTests=false` ⇒ falha de compilação (`MetadataPredicateResolver` e as duas exceções ainda não existiam); `./mvnw -q -pl bootstrap -am test-compile` ⇒ mesma falha na fatia de teste.
- **GREEN unitário**: o mesmo comando direcionado terminou com exit 0; 10 cenários cobrindo allowlist efetiva, 404 uniforme com o mesmo UUID, cinco `field_type`, `multi`, as duas 422 e ausência de eco do valor.
- **Compilação da IT**: `JAVA_HOME=... ./mvnw -q -pl bootstrap -am test-compile` ⇒ exit 0 após a implementação.
- **Primeira execução da IT (histórico)**: `JAVA_HOME=... ./mvnw -q -Pintegration verify -pl bootstrap -am -Dtest=NoSuchUnitTest -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=MetadataFilterIT -Dfailsafe.failIfNoSpecifiedTests=false` ⇒ `Tests run: 4, Errors: 4`, todos em `AbstractIT.<clinit>` por `Could not find a valid Docker environment` (`unix:///var/run/docker.sock` com `Operação não permitida`); nenhuma falha de asserção.
- **Bloqueante do review BE-02 e correção 1 (histórico)**: em execução posterior com Docker disponível, o Failsafe reportou `Tests run: 4, Failures: 3`, causadas por `No mapping for GET /probe/resolve` (`ResolverProbe` sem `@Controller`/handler Spring); aplicado `@RestController` no probe, preservando `@GetMapping`, comportamento e asserts.
- **Segundo bloqueante do review BE-02 e correção 2 (histórico)**: com o probe corrigido, a execução com Docker disponível expôs `whenTypeOutOfScope_thenUniform404AndLegacyPathUnchanged:122`: a perna legacy esperou `200`, mas recebeu `503` `ROOT_REPAIR_REQUIRED` (`reason=ROOT_MISSING`). Diagnóstico confirmado na segunda reexecução: `CompanyContext.clear()` não bastou. O bearer padrão de `AbstractIT.AuthenticatedRequests` é gerado por `TestAuthHelper.token(String... roles)` com `companyId=UUID.randomUUID()`, enquanto `seedSecureAclFixture()` cria a raiz apenas para `FIXTURE_COMPANY` / `FIXTURE_ADMIN_USER` / `FIXTURE_ADMIN_MEMBERSHIP`. A requisição legacy chegou, portanto, com um tenant aleatório sem raiz. Correção aplicada: manter o `CompanyContext.clear()` e acrescentar `.header("Authorization", bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN"))` à requisição `/internal/documents/filter` da perna legacy, alinhando o bearer à fixture com raiz determinística. Nenhum assert de status/body, probe ou fatia (a)/(h)/(i) foi alterado.
- **Terceira reexecução com Docker e correção 3 (histórico)**: a perna legacy retornou `200` com o corpo real `{"content":[],"page":{"size":20,"number":0,"totalElements":0,"totalPages":0}}`; a única falha foi o assert `jsonPath("$.total").value(0)` em `MetadataFilterIT.java:127`, que procurava o total no top level. Correção aplicada somente na perna legacy do caso (b): `$.total` → `$.page.totalElements`, conforme o contrato atual da rota. Nenhum outro assert, fatia, produção, probe ou bearer foi alterado.
- **Gate final BE-02 — IT verde**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q -Pintegration verify -pl bootstrap -am -Dit.test=MetadataFilterIT -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false`, executado em `backend/` com Docker autorizado ⇒ exit 0. Relatório `backend/bootstrap/target/failsafe-reports/br.com.fusionlf.ecm.bootstrap.it.metadata.MetadataFilterIT.txt`: `Tests run: 4, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 14.20 s`. Ambiente: Docker Server 29.8.1 e PostgreSQL 16.9 via Testcontainers. Resultado obtido após as três correções históricas acima; (b), (h) e (i) estão verdes.
- **Escopo preservado**: `DocumentControllerV1.java`, `DocumentServiceImpl.java`, `DocumentRepository.java`, migrations e frontend sem diff neste lote.

---

### Task `BE-03`: Implementar as duas assinaturas nativas e provar o corte de tenant (caso j)

*Mapped directly from PLAN.md §8 — BE-03*

- **Constraint Ref**: ADR-003 §3.5.4/§6.1/§6.4; RF-C05b-06, IT-j
- **Depends on (PLAN)**: BE-02
- **Dependency Type**: Hard
- **Layer**: Data
- **Task Type**: Infra
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `DocumentRepository`, fatia de `MetadataFilterIT` (caso j)
- **Framework Detail**: `entityManager.createNativeQuery(sql, DocumentEntity.class)`; PostgreSQL 16 via `AbstractIT`
- **Frozen signatures**: `List<DocumentEntity> findActiveByCompanyWindowWithMetadata(UUID companyId, String q, DocumentStatus status, UUID documentTypeId, String metadataPredicateJson, int offset, int limit)` e `boolean hasActiveByCompanyCandidateBeyondWithMetadata(UUID companyId, String q, DocumentStatus status, UUID documentTypeId, String metadataPredicateJson, int offset)`

#### 📝 Context & Domain Impact
- **Description**: janela irmã de candidatos com o predicado JSONB parametrizado; não substitui a query JPQL atual.
- **Domain Impact**: nenhuma entidade nova; `document_versions` é lida somente pelo join com `current_version_id`.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: assinaturas congeladas; `d.company_id = :companyId`, `deleted_at IS NULL`, `document_type_id`, `join v.id = d.current_version_id`, `v.metadata_json @> CAST(:metadataPredicate AS jsonb)`, `ORDER BY d.created_at DESC, d.id ASC`; `hasBeyond` reusa a mesma query com limite 1.
- **Failure Mode**: remover o predicado de tenant não muda nada em fixtures normais (tipo já escopado) e abre vazamento no corrompido.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: chamada direta ao repositório com company A e tipo de A.
  - **Given** documento de A com versão corrente e `metadata_json={"CPF":"ALVO"}`
  - **When** `findActiveByCompanyWindowWithMetadata(A, null, null, typeA, {"CPF":"ALVO"}, 0, 100)`
  - **Then** devolve exatamente o documento de A
- **Scenario 2 (Failure Mode — tenant)**: fixture corrompido por JDBC.
  - **Given** documento com `company_id=B` e `document_type_id=<tipo de A>`
  - **When** a mesma chamada com `companyId=A`
  - **Then** **0 linhas**; a consulta de controle sem `d.company_id` devolve **1 linha** (prova de que o caso ficaria vermelho sem o predicado)
- **Scenario 3 (Edge Case — ordem/probe)**: 2 candidatos com mesmo `created_at`.
  - **Given** ordem total exige `id ASC` como desempate
  - **When** duas janelas são carregadas e `hasActive...` é consultado
  - **Then** sem duplicata/omissão e `hasBeyond` coerente com a mesma SQL

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `MetadataFilterIT.java`: **TEST FIRST** — caso (j) com INSERTs por JDBC + consulta de controle sem o predicado de empresa.
- [x] **IMPLEMENT** — `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/repository/DocumentRepository.java`: implementar as duas assinaturas congeladas com SQL parametrizada; `setFirstResult`/`setMaxResults`.
- [x] Nenhuma migration, nenhuma entidade, nenhuma alteração em `findActiveByCompanyWindow`/`hasActiveByCompanyCandidateBeyond`.

#### 🏁 Definition of Done (DoD)
- [x] Teste (j) escrito antes dos métodos de repositório.
- [x] 0 linhas com predicado e 1 linha na consulta de controle.
- [x] SQL contém os quatro cortes e a ordem total; nenhuma concatenação de valor.
- [x] Caminho JPQL sem metadado sem diff.

#### Evidência de execução BE-03 (2026-11-19) — Done

- **RED antes da implementação**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q -pl bootstrap -am test-compile` em `backend/` ⇒ exit 1 com `cannot find symbol` para `findActiveByCompanyWindowWithMetadata` e `hasActiveByCompanyCandidateBeyondWithMetadata` (11 referências no caso j). Nenhum método de repositório existia ainda.
- **GREEN unitário**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q test` em `backend/`, sem `-DargLine` manual ⇒ exit 0.
- **Gate da IT com Docker**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q -Pintegration verify -pl bootstrap -am -Dit.test=MetadataFilterIT -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false` em `backend/`, com daemon Docker autorizado ⇒ exit 0. Relatório `backend/bootstrap/target/failsafe-reports/br.com.fusionlf.ecm.bootstrap.it.metadata.MetadataFilterIT.txt`: `Tests run: 5, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 12.88 s` (PostgreSQL 16.9 via Testcontainers). As fatias (a), (b), (h), (i) e a nova (j) estão verdes.
- **Caso (j)**: fixture corrompida por JDBC (`company_id=B` + `document_type_id=<tipo de A>`) ⇒ 0 linhas para `companyId=A`; consulta de controle sem `d.company_id` ⇒ 1 linha; controle positivo com `companyId=B` ⇒ 1 linha. Dois documentos B com o mesmo `created_at` provam o desempate `id ASC` em duas janelas e a coerência de `hasActive...` nos offsets 1 e 2.
- **SQL**: `SELECT d.* FROM documents d JOIN document_versions v ON v.id = d.current_version_id WHERE d.company_id = :companyId AND d.deleted_at IS NULL AND d.document_type_id = :documentTypeId AND v.metadata_json @> CAST(:metadataPredicate AS jsonb)` + `AND LOWER(d.title) LIKE :q` / `AND d.status = :status` opcionais + `ORDER BY d.created_at DESC, d.id ASC`; todos os valores vinculados por `setParameter`, com `setFirstResult`/`setMaxResults`.
- **Escopo**: único arquivo de produção alterado foi `DocumentRepository.java` (adição dos dois métodos e de um helper de bind); `findActiveByCompanyWindow`, `hasActiveByCompanyCandidateBeyond`, controller, service, migrations e frontend sem diff neste lote.
- **Confirmação do orchestrator**: IT verde com Docker autorizado e relatório Failsafe `Tests run: 5, Failures: 0, Errors: 0, Skipped: 0` (PostgreSQL 16.9 via Testcontainers); checkboxes marcados e estado registrado como `done`.

---

### Task `BE-04`: Selecionar `CompanyDocumentMetadataWindow` e provar ACL/total/multi (casos c,d,e,f,g,l)

*Mapped directly from PLAN.md §8 — BE-04*

- **Constraint Ref**: ADR-003 §3.5.4/§3.7; RF-C05b-01, RF-C05b-05, RF-C05b-07, RF-C05b-08, IT-c, IT-d, IT-e, IT-f, IT-g, IT-l, RNF-C05b-01
- **Depends on (PLAN)**: BE-03
- **Dependency Type**: Hard
- **Layer**: Application + Integration
- **Task Type**: Application/Integration
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `DocumentServiceImpl` + fatia de `MetadataFilterIT`
- **Framework Detail**: `@Transactional(REQUIRED, readOnly=true, REPEATABLE_READ)`; MockMvc; grants via JDBC

#### 📝 Context & Domain Impact
- **Description**: o serviço escolhe a janela nativa apenas quando o par de metadado está presente e delega toda a projeção de ACL ao código existente.
- **Domain Impact**: `total` passa a ser o conjunto visível do filtro com metadado; sem metadado, nada muda.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: resolver antes de `requireReadableRoot`/`scanProjected`; `scanProjected`, `projectDocumentWindow`, `resolveInChunks`, `toPage` e orçamento 10 janelas/1.000 candidatos **sem uma linha de diff**; sem READ ≡ sem casamento byte a byte; DRAFT de terceiro invisível.
- **Failure Mode**: total conta candidatos em vez de visíveis; 403 vaza existência; página parcial em vez de 503.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success — c)**: `TEXT "ALVO"` casa 1 documento com READ e `documentTypeId` do tenant.
  - **Given** fixture A com 1 documento `CPF=ALVO`
  - **When** filtro com par completo
  - **Then** `200`, `total=1`, `content` com o documento esperado e página capada em 100
- **Scenario 2 (Failure Mode — d/e/f)**: documento de B com mesmo valor, documento sem READ e DRAFT de terceiro.
  - **Given** os três no mesmo fixture
  - **When** o mesmo filtro é executado
  - **Then** nenhum aparece; sem READ produz corpo **byte-idêntico** a "nenhum casamento" (`content: []`, `total: 0`), nunca 403/404
- **Scenario 3 (Edge Case — g/l)**: array containment e 200 casados/3 visíveis.
  - **Given** `{"K":["v1","v2"]}`, array sem `v1`, escalar em campo `multi`, e 200 casados com grants para só 3
  - **When** filtros respectivos
  - **Then** só o array que contém `v1` casa; escalar em `multi` nunca casa; `total=3` e `content` com 3, sem página parcial

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `MetadataFilterIT.java`: **TEST FIRST** — casos (c), (d), (e), (f), (g), (l) com o mesmo `pageable` e grants explícitos.
- [x] **IMPLEMENT** — `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/DocumentServiceImpl.java`: acrescentar record `CompanyDocumentMetadataWindow` (implementando `CandidateWindow<DocumentEntity>`) e a escolha condicional no `filter`.
- [x] Na implementação: chamar o resolver **antes** de `requireReadableRoot` e `scanProjected`; passar `metadataPredicateJson` para a janela; manter o mapper de resposta atual.
- [x] **PROIBIDO** editar `scanProjected`, `projectDocumentWindow`, `resolveInChunks`, `toPage`, `requireWithinDeadline` ou `projectionUnavailable` (conferido por diff; nenhuma linha alterada).

#### 🏁 Definition of Done (DoD)
- [x] Testes escritos antes da janela e do branch no serviço.
- [x] Casos c/d/e/f/g/l verdes; (e) por byte-comparação; (l) com `total=3`.
- [x] Diff de `DocumentServiceImpl` contém **apenas** o record + a escolha da janela + a chamada do resolver.
- [x] 503 genérico preservado em falha/budget/deadline.

#### Evidência de execução BE-04 (2026-11-19) — confirmada pelo review e pelo orchestrator

- **RED**: `MetadataFilterIT` com as seis novas fatias foi escrita primeiro e `./mvnw -q -pl bootstrap -am test-compile` terminou com exit 0. Não foi possível capturar RED por asserção: a execução no sandbox falhou em `AbstractIT.<clinit>` (`Could not find a valid Docker environment`), antes de qualquer pedido HTTP. A implementação de produção começou somente depois que os seis testes estavam no arquivo.
- **GREEN unitário**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q test` em `backend/`, sem `-DargLine` manual ⇒ exit 0.
- **Gate da IT com Docker**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q -Pintegration verify -pl bootstrap -am -Dit.test=MetadataFilterIT -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false` em `backend/`, com daemon Docker autorizado ⇒ exit 0. Relatório `backend/bootstrap/target/failsafe-reports/br.com.fusionlf.ecm.bootstrap.it.metadata.MetadataFilterIT.txt`: `Tests run: 11, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 16.76 s` (PostgreSQL 16.9 via Testcontainers).
- **Fatias verificadas**: (c) casamento com `total=1` e página 100; (d) mesmo valor em B não contado; (e) sem READ e sem casamento com corpos byte-idênticos; (f) DRAFT herdado invisível e irmão PUBLISHED visível; (g) `TAGS` multi por containment e campo escalar com array gravado sem casamento; (l) 200 casados, 3 visíveis, `total=3`, `content.length=3`, `page.size=10`.
- **Ordem do resolver**: `filter` resolve o critério depois de `requireCompanyId()` e antes de `requireReadableRoot()`/`scanProjected`; sem par, `CompanyDocumentWindow` e o caminho JPQL permanecem os mesmos.
- **Diff congelado**: `git diff --unified=0` de `DocumentServiceImpl.java` não toca `scanProjected`, `projectDocumentWindow`, `resolveInChunks`, `toPage`, `requireWithinDeadline`, `projectionUnavailable`, constantes de budget, `@Transactional` nem `cap()`; o único hunk em `filter` é a escolha da janela.
- **Confirmação**: o review de BE-04 aprovou o lote com 0 🔴 e confirmou o relatório Failsafe `Tests run: 11, Failures: 0, Errors: 0, Skipped: 0`; os checkboxes acima e o status em `workflow-state.json` foram fechados neste lote BE-05.

---

### Task `BE-05`: Consolidar os 12 casos, registrar não-regressão (k) e rodar a suíte completa

*Mapped directly from PLAN.md §8 — BE-05*

- **Constraint Ref**: ADR-003 §7.2(k)/§7.3; IT-a…IT-l, RF-C05b-01, RNF-C05b-02, RNF-C05b-03, RNF-C05b-04
- **Depends on (PLAN)**: BE-04 (e BE-01 para a aresta de não-regressão)
- **Dependency Type**: Hard
- **Layer**: Integration + Verification
- **Task Type**: Test
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: No
- **Artifact**: `MetadataFilterIT` (revisão final), log de `mvn clean install`
- **Framework Detail**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw clean install` em `backend/`; Docker/Testcontainers; Failsafe roda `*IT.java`

#### 📝 Context & Domain Impact
- **Description**: fecha a prova de que o consumidor do GIN não alterou a listagem existente e que toda a suíte permanece verde.
- **Domain Impact**: nenhuma mudança de domínio; verificação de invariantes.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: caso (k) compara `content`/`total` sem parâmetros de metadado com o comportamento atual; `DocumentControllerIT` (filtro/cap) e `MetadataIndexPlanIT` verdes; nenhum `rawValue` em log/corpo; 0 falhas/erros/skips.
- **Failure Mode**: regressão silenciosa do caminho sem metadado ou IT novo fora do Failsafe.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: suíte completa.
  - **Given** JDK 21 + Docker
  - **When** `mvn clean install` roda no reactor
  - **Then** 0 falhas, 0 erros, 0 skips; `MetadataFilterIT` com 12 casos verdes
- **Scenario 2 (Failure Mode — regressão)**: requisição sem parâmetros de metadado.
  - **Given** o mesmo fixture do caso (c)
  - **When** filtro sem `metadataField`/`metadataValue`
  - **Then** `content`/`total` idênticos ao comportamento atual; `DocumentControllerIT` (teste D2 de filtro/cap) verde
- **Scenario 3 (Edge Case — rastreabilidade)**: auditoria dos 12 casos.
  - **Given** SPEC §9.2, PLAN §10.1 e este arquivo
  - **When** cada letra (a)…(l) é conferida
  - **Then** as 12 letras aparecem nos três documentos com o mesmo significado e a mesma tarefa dona

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] **TEST FIRST**: rodar `MetadataFilterIT` inteiro (a–l) antes da suíte; qualquer falha volta para BE-01…BE-04.
- [x] `MetadataFilterIT.java`: revisar caso (k) com comparação literal de `content`/`total` e confirmar que `DocumentControllerIT`/`MetadataIndexPlanIT` não foram alterados (`git diff --exit-code` ⇒ 0 nos dois arquivos).
- [x] Executar `mvn clean install`; registrar contagens de Surefire/Failsafe e o comando exato (ver gate final do orchestrator abaixo).
- [x] Varredura final: `rg -n 'Lombok|@Autowired'` nos arquivos alterados ⇒ **0 ocorrências em produção**; 3 `@Autowired` de campo preexistentes em `MetadataFilterIT.java:82,85,88` (padrão heredado dos ITs, não introduzidos neste lote). Nenhum commit realizado.
- [x] **NENHUM arquivo de produção é implementado nesta tarefa**; divergência corrige na tarefa de origem.

#### 🏁 Definition of Done (DoD)
- [x] 12/12 casos verdes e rastreados.
- [x] Caso (k) com prova literal de não-regressão.
- [x] Suíte completa 0/0/0; JDK 21 e Docker/Testcontainers PostgreSQL 16.9 declarados no log do gate final.
- [x] Nenhum commit; nenhum arquivo fora do escopo alterado (a linha regenerada de `backend/.flattened-pom.xml` foi restaurada).

#### Evidência de execução BE-05 (2026-11-19) — suíte completa executada pelo orchestrator

- **Caso (k) escrito antes de qualquer edição de documento/estado.** `MetadataFilterIT.java`: com o mesmo `seedFilterBase()` do caso (c), o fixture começa com um documento casável (`ALVO`) e grant READ; a janela HTTP é comparada com `DocumentRepository.findActiveByCompanyWindow` (método JPQL intacto) em `ids`, `page.totalElements` e `page.totalPages`. Um segundo documento legível com metadado `OUTRO` é acrescentado: a requisição legacy devolve os dois (`total=2`), a requisição sem nenhum parâmetro devolve `content` e `page.totalElements` idênticos, e a requisição com o par completa devolve só o casável (`total=1`). Nenhum assert novo usa `$.total`.
- **RED por mutação do teste (não por produção)**: com `metadataField`/`metadataValue` injetados temporariamente no helper `legacyFilterRequest`, o Failsafe direcionado terminou `Tests run: 1, Failures: 1, Errors: 0` com `AssertionFailedError: expected: 2 but was: 1` em `MetadataFilterIT.assertLegacyWindowMatchesRepository`. A mutação foi revertida antes do gate final. Não houve RED por asserção na primeira escrita porque o caso (k) não existia e a produção já estava correta desde BE-04; a mutação prova que o assert detecta a aplicação indevida do predicado GIN no caminho legacy.
- **GREEN final**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q -Pintegration verify -pl bootstrap -am -Dit.test=MetadataFilterIT,DocumentControllerIT,MetadataIndexPlanIT -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false` em `backend/`, com daemon Docker autorizado ⇒ exit 0. Relatórios Failsafe: `MetadataFilterIT` `Tests run: 12, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 13.47 s`; `DocumentControllerIT` `Tests run: 26, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 23.39 s` (inclui D2/cap); `MetadataIndexPlanIT` `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 1.876 s`. Docker Server 29.8.1 e PostgreSQL 16.9 via Testcontainers.
- **Escopo**: nenhum arquivo de produção, migration ou frontend tocado; `DocumentControllerIT` e `MetadataIndexPlanIT` sem diff; 11 fatias anteriores preservadas. `git diff --check` limpo e `python3 -m json.tool workflow-state.json` válido.
- **Gate final do orchestrator — suíte completa**: `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -B clean install` em `backend/` ⇒ exit 0, **BUILD SUCCESS**, 49 módulos, 07:04 min (JDK 21 + Docker/Testcontainers PostgreSQL 16.9). Surefire: **1355** testes, 0 falhas / 0 erros / 0 skips. Failsafe: **898** completados em `failsafe-summary.xml`, 0 falhas / 0 erros / 0 skips. Total: **2253 = 1355 + 898**. `MetadataFilterIT`: **12/0/0/0**; `DocumentControllerIT`: **26/0/0/0** (D2/cap); `MetadataIndexPlanIT`: **1/0/0/0**. Os 12 casos **(a)…(l)** estão verdes com o mesmo significado de SPEC §9.2, PLAN §10.1 e desta matriz §5.1.
- **Pendência**: nenhuma. Review final com 0 🔴 técnicos; `VERIFY.md` aprovado nas três dimensões; nenhum commit realizado.

---

## 5. Coverage Validation

### 5.1 Matriz RF / Caso → Task → Arquivo de prova

| Requisito | Task(s) | Arquivo de prova |
|---|---|---|
| RF-C05b-01 | BE-01, BE-04, BE-05 | `DocumentControllerV1.java` (sem diff), `MetadataFilterIT` (c/k) |
| RF-C05b-02 | BE-01 | `DocumentFilterDTO.java`, `DocumentFilter.java`, `DocumentWebMapper.java`, IT (a) |
| RF-C05b-03 | BE-02 | `MetadataPredicateResolver.java`, `MetadataPredicateResolverTest.java`, IT (b) |
| RF-C05b-04 | BE-02 | `MetadataPredicateResolver.java`, IT (i) |
| RF-C05b-05 | BE-02, BE-04 | `MetadataPredicateResolverTest.java`, IT (g/h) |
| RF-C05b-06 | BE-03 | `DocumentRepository.java`, IT (j) |
| RF-C05b-07 | BE-04 | `DocumentServiceImpl.java`, IT (f/l) |
| RF-C05b-08 | BE-02, BE-04 | `GlobalExceptionHandler.java`, IT (e) |
| IT-a | BE-01 | `MetadataFilterIT.java` |
| IT-b | BE-02 | `MetadataFilterIT.java` |
| IT-c | BE-04 | `MetadataFilterIT.java` |
| IT-d | BE-04 | `MetadataFilterIT.java` |
| IT-e | BE-04 | `MetadataFilterIT.java` |
| IT-f | BE-04 | `MetadataFilterIT.java` |
| IT-g | BE-04 | `MetadataFilterIT.java` |
| IT-h | BE-02, BE-04 | `MetadataFilterIT.java` |
| IT-i | BE-02 | `MetadataFilterIT.java` |
| IT-j | BE-03 | `MetadataFilterIT.java` |
| IT-k | BE-05 | `MetadataFilterIT.java` + `DocumentControllerIT.java` |
| IT-l | BE-04 | `MetadataFilterIT.java` |
| RNF-C05b-01 | BE-01, BE-04, BE-05 | diff + IT (k) |
| RNF-C05b-02 | BE-01…BE-05 | varredura de diff |
| RNF-C05b-03 | BE-05 | `MetadataFilterIT.java` |
| RNF-C05b-04 | BE-05 | log de `mvn clean install` |
| RNF-C05b-05 | BE-02 | `MetadataPredicateResolver.java` + IT (h) |

### 5.2 Auditoria do gate `tasks-gate.md`

- [x] **Fidelidade**: todos os Task IDs do PLAN (BE-01…BE-05) presentes nas TASKS.
- [x] **Metadata Enrichment**: priority, risk, type, dependência, layer e artifact preenchidos em todas.
- [x] **Layer-to-Folder**: paths físicos seguem `api/impl/web/internal/security/impl/bootstrap`.
- [x] **BDD**: sucesso, falha e borda/edge em todas as tarefas.
- [x] **TDD Order**: arquivo de teste listado antes do arquivo de implementação em BE-01…BE-04; BE-05 é test-only.
- [x] **Granularidade**: cada tarefa toca no máximo 4 arquivos de produção e é executável em < 2h.
- [x] **Grafo**: Mermaid sem ciclos e sem órfãos.
- [x] **Consistência**: nenhuma macro-tarefa inventada; nenhum Task ID novo além dos do PLAN.
- [x] **DoD**: critérios explícitos por ticket.
- [x] **Eventos**: N/A justificado no PLAN §9; nenhuma tarefa de evento fabricada.

## 6. Plan Feedback

- **Identified Issues**: nenhum. PLAN e SPEC estão alinhados; os itens legados do checklist `spec-review` (Liquibase, `integration-test/`, 400/406) foram resolvidos como N/A justificado na SPEC §10.2 e refletidos no PLAN §1.1.
- **Não verificado na fase de planejamento**: nenhum teste foi executado — este backlog é anterior à implementação. Atualização BE-05: ITs direcionadas (12/26/1 verdes), suíte completa `2253 = 1355 + 898` 0/0/0 e `VERIFY.md` aprovado 3/3; ciclo arquivado em `.spec/archive/20261119-c-05b-filtro-metadado/`.
