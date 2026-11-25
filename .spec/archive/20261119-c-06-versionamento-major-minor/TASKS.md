# Execution Backlog — C-06: Versionamento MAJOR/MINOR

## 1. Traceability Context

- **Source SPEC**: `.spec/archive/20261119-c-06-versionamento-major-minor/SPEC.md` (v1.0, 2026-11-19)
- **Source PLAN**: `.spec/archive/20261119-c-06-versionamento-major-minor/PLAN.md`
- **Goal**: executar o contrato C-06 em TDD, com `version_number` denso como identidade e rótulo derivado de `version_kind`.
- **Janela**: 2026-11-23 → 2026-11-26 (REBASELINE-2026-11-18). Sem commit automático.
- **Estado das tarefas**: BE-01…BE-05 `Done` (2026-11-19); BE-06 `Done` (2026-11-19, fechamento SDD com `VERIFY.md` 3/3 `APPROVED`).

## 2. Sprint Summary

| Phase | Task ID | Type | Priority | Risk | Complexity | Status |
|---|---|---|---|---|---|---|
| Phase 1 — Infra | BE-01 | Infra/Data | P0 | High | 1 point | Done |
| Phase 2 — Contrato | BE-02 | Domain/API | P0 | Medium | 2 points | Done (IT-b fechada em BE-03) |
| Phase 3 — Serviço/criação | BE-03 | Application | P0 | High | 2 points | Done |
| Phase 4 — Serviço/restore | BE-04 | Application | P0 | High | 2 points | Done |
| Phase 5 — Interface | BE-05 | API | P0 | Medium | 1 point | Done |
| Phase 6 — Verificação | BE-06 | Test | P0 | Medium | 1 point | Done |

## 3. Dependency Graph

```mermaid
graph TD
    BE-01 --> BE-02
    BE-02 --> BE-03
    BE-03 --> BE-04
    BE-04 --> BE-05
    BE-05 --> BE-06
```

Sem ciclos; 6 nós, 5 arestas, raiz única `BE-01`, sorvedouro único `BE-06`; nenhuma tarefa órfã. BE-03 e BE-04 separam criação de restore para manter cada task executável em < 2h.

---

## 4. Task Backlog

### Task `BE-01`: Criar migration `version_kind` e fechar o pino de 39 migrations

*Mapped directly from PLAN.md §8 — BE-01*

- **Constraint Ref**: D-01, D-05, RF-C06-01, INV-C06-01, INV-C06-02, INV-C06-04, IT-a, RNF-C06-01, RNF-C06-04
- **Depends on (PLAN)**: None
- **Dependency Type**: Hard
- **Layer**: Infrastructure + Data
- **Task Type**: Infra
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `V20261123001__document_version_kind.sql`, `AclSnapshotConsistencyIT` (pino), primeira fatia de `VersionKindIT`
- **Framework Detail**: Flyway em `document/dbupdate`; `ddl-auto=none`; PostgreSQL 16 via `AbstractIT`; `JdbcTemplate`/`information_schema`

#### 📝 Context & Domain Impact
- **Description**: tornar `version_kind` um dado obrigatório, com default `MINOR`, sem criar colunas derivadas e sem tocar a UNIQUE de `version_number`.
- **Domain Impact**: nenhuma regra de domínio muda ainda; esta task só cria o suporte persistente e ajusta o pino de contagem que toda migration nova torna obrigatório.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: `VARCHAR(8) NOT NULL DEFAULT 'MINOR'`; `CHECK (version_kind IN ('MAJOR','MINOR'))`; `UNIQUE(document_id, version_number)` preservada; sem `major`/`minor`; `applied == 39` com versão nomeada no comentário.
- **Failure Mode**: reutilizar `V20260912003` (colide com `document_lock` na prosa antiga) ou esquecer o pino (o build falha em `AclSnapshotConsistencyIT`).

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: coluna criada com default.
  - **Given** banco migrado até `V20261117001` (38 migrations)
  - **When** Flyway aplica `V20261123001`
  - **Then** `document_versions.version_kind` existe, é `NOT NULL`, aceita só `MAJOR|MINOR`, linhas preexistentes valem `MINOR` e `applied == 39`
- **Scenario 2 (Failure Mode — CHECK)**: valor fora do domínio.
  - **Given** uma linha de `document_versions`
  - **When** `UPDATE ... SET version_kind = 'PATCH'`
  - **Then** PostgreSQL rejeita com violação de `chk_document_versions_version_kind`; nenhuma linha muda
- **Scenario 3 (Edge Case — identidade)**: catálogo.
  - **Given** tabela migrada
  - **When** consulto `information_schema.columns`
  - **Then** existem `version_kind` e `version_number`, não existem colunas `major`/`minor`, e `uq_document_versions_doc_number` continua presente

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/document/VersionKindIT.java`: **TEST FIRST — IT-a**. Escrever `whenVersionKindColumnMigrated_thenDefaultMinorAndCheckEnforced`: estende `AbstractIT`, usa `DatabaseCleaner.reset()`/`seedSecureAclFixture()`, lê `information_schema`, executa um INSERT/UPDATE inválido via `JdbcTemplate` e afirma default em linha criada sem `kind`. Antes da migration, falha por coluna inexistente.
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclSnapshotConsistencyIT.java`: **TEST FIRST — pino**. Ajustar `assertThat(applied).isEqualTo(38)` para `39` e o comentário para nomear `V20261123001` (C-06); precedente literal: C-05a fez `37 → 38` (`.spec/archive/20261117-c-05a-gin-index/VERIFY.md:94`). É a única edição autorizada em teste pré-existente.
- [x] **IMPLEMENT** — `backend/document/dbupdate/src/main/resources/db/migration/document/V20261123001__document_version_kind.sql`: `ALTER TABLE ... ADD COLUMN IF NOT EXISTS version_kind VARCHAR(8) NOT NULL DEFAULT 'MINOR'` + `ADD CONSTRAINT chk_document_versions_version_kind CHECK (version_kind IN ('MAJOR','MINOR'))`.
- [x] **NÃO** editar `V20260910003`, `V20261117001`, `.doc/`, `AGENTS.md`, `.github/` nem qualquer migration aplicada.

#### 🏁 Definition of Done (DoD)
- [x] IT-a escrita antes da migration e vermelha por coluna inexistente; verde após a migration.
- [x] Pino 38 → 39 com a versão nomeada; `SchemaAlignmentTest` e `AclSnapshotConsistencyIT` verdes.
- [x] Nenhuma coluna `major`/`minor`; UNIQUE e FK inalteradas; diff de produção contém apenas a SQL nova e o pino do teste pré-existente (mais o novo IT e o registro SDD).
- [x] Nenhum commit.

#### Evidência de execução (2026-11-19)

- **RED (antes da migration)**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q -Pintegration verify -pl bootstrap -am -Dit.test=VersionKindIT -Dtest=NoSuchUnitTest -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false` em `backend/`, Docker 29.8.1 + PostgreSQL 16.9 ⇒ exit 1; `VersionKindIT` `Tests run: 1, Failures: 1, Errors: 0`, `AssertionError: [V20261123001 must add document_versions.version_kind] Expected size: 1 but was: 0`. Flyway havia aplicado 38 migrations e o log confirmava `v20261117001`.
- **GREEN direcionado**: o mesmo comando com `-Dit.test=VersionKindIT,AclSnapshotConsistencyIT`, após a migration e o pino ⇒ exit 0. Flyway: `Successfully applied 39 migrations ... now at version v20261123001`. `VersionKindIT` `1/0/0/0`; `AclSnapshotConsistencyIT` `12/0/0/0`. Relatórios em `backend/bootstrap/target/failsafe-reports/`.
- **Unitário**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q test` em `backend/`, sem `-DargLine` manual ⇒ exit 0; 1355 testes Surefire, `0/0/0`. `SchemaAlignmentTest` `7/0/0/0`.
- **Escopo**: nenhuma migration aplicada alterada; nenhuma coluna `major`/`minor`; `uq_document_versions_doc_number` e a FK para `documents` afirmadas no catálogo pela IT; nenhum Java de produção, frontend, `.doc/`, `AGENTS.md`, `.github/`, controller, service ou domínio tocado. `backend/.flattened-pom.xml` restaurado ao conteúdo de `HEAD`. Nenhum commit.

---

### Task `BE-02`: Criar `VersionKind`, `VersionLabel` e transporte aditivo do `kind`

*Mapped directly from PLAN.md §8 — BE-02*

- **Constraint Ref**: D-02, D-03, D-04, RF-C06-02, RF-C06-03, INV-C06-03, INV-C06-05, IT-b, RNF-C06-02, RNF-C06-05
- **Depends on (PLAN)**: BE-01
- **Dependency Type**: Hard
- **Layer**: API + Interface
- **Task Type**: Domain/API
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: No
- **Artifact**: `VersionKind.java`, `VersionLabel.java`, `DocumentVersion`, `DocumentVersionEntity`, `DocumentDomainMapper`, `VersionResponseDTO`, `DocumentWebMapper`, `VersionLabelTest`, `DocumentVersionKindMapperTest`, fatia IT-b. `DocumentVersionKindMapperTest` fica em `bootstrap/src/test` porque é o único módulo com `document/impl` e `document/web/internal` simultaneamente no classpath de teste; é teste unitário puro, sem Spring/Docker.
- **Framework Detail**: enum em arquivo próprio; getters/setters manuais; AssertJ com rótulos literais; sem Lombok/`@Autowired`

#### 📝 Context & Domain Impact
- **Description**: criar a regra de rótulo como função pura e permitir que o `kind` trafegue do banco até a resposta HTTP sem virar estado derivado.
- **Domain Impact**: `DocumentVersion` passa a transportar `VersionKind`; `version_number` e `VersionCreated` permanecem exatamente como hoje.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: `VersionLabel.of(List<VersionKind>)` — primeira `1.0` mesmo se a primeira entrada for `MAJOR`; `i > 1`: MINOR ⇒ `minor+1`, MAJOR ⇒ `major+1; minor=0`. `VersionResponseDTO.version` continua `int`; `versionKind` é aditivo.
- **Failure Mode**: helper produzir `0.1` na primeira versão, gravar o rótulo em coluna nova ou trocar a assinatura de `VersionCreated`.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: sequência contratual.
  - **Given** os prefixos de `[MINOR, MINOR, MINOR, MINOR]`
  - **When** `VersionLabel.of(prefixo)` é chamado com cada prefixo, em ordem
  - **Then** devolve um único `String` por chamada: `[MINOR]` ⇒ `1.0`; `[MINOR, MINOR]` ⇒ `1.1`; `[MINOR, MINOR, MINOR, MINOR]` ⇒ `1.3`; acrescentar MINOR ⇒ `1.4`; acrescentar MAJOR ⇒ `2.0`
- **Scenario 2 (Failure Mode — primeira MAJOR)**: nenhuma versão `0.x`.
  - **Given** `[MAJOR]` como histórico de uma única versão
  - **When** o rótulo é derivado
  - **Then** é `1.0`, nunca `2.0` ou `0.1`
- **Scenario 3 (Edge Case — transporte)**: domínio/entidade/DTO.
  - **Given** uma entidade com `versionKind=MAJOR`
  - **When** mapeada para domínio e para `VersionResponseDTO`
  - **Then** ambos expõem `MAJOR`; `version` permanece o inteiro original e `VersionCreated` continua com 7 componentes

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/document/api/src/test/java/br/com/fusionlf/ecm/document/api/domain/VersionLabelTest.java`: **TEST FIRST — IT-b meios unitários**. Afirmar literais `1.0…1.3`, `1.4`, `2.0`, primeiro `MAJOR` ⇒ `1.0` e lista vazia/nula ⇒ `IllegalArgumentException`.
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/mapper/DocumentVersionKindMapperTest.java`: **TEST FIRST** — entidade → domínio → DTO com `MAJOR` e `MINOR`, `version` inteiro intacto, fallback `MINOR` para `null` e evento com 7 componentes; sem Spring.
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/document/VersionKindIT.java`: **TEST FIRST — IT-b**. Na entrega BE-02 a fatia foi escrita com quatro criações via `DEFAULT` e a quinta com `MINOR` explícito, rótulos literais lidos do banco via `VersionLabel.of` e pino por reflexão da sobrecarga `createMetadataOnlyVersion(..., VersionKind)`; ficou **RED** até BE-03 entregar as sobrecargas, sem `@Disabled`. O pino foi substituído por chamadas reais em BE-03.
- [x] **IMPLEMENT** — `backend/document/api/src/main/java/br/com/fusionlf/ecm/document/api/domain/VersionKind.java`: enum `MINOR, MAJOR` em arquivo próprio.
- [x] **IMPLEMENT** — `backend/document/api/src/main/java/br/com/fusionlf/ecm/document/api/domain/VersionLabel.java`: `public static String of(List<VersionKind> kindsInVersionOrder)` implementando D-03 e devolvendo **um único `String`** — o rótulo da última versão do histórico.
- [x] **IMPLEMENT** — `backend/document/api/.../DocumentVersion.java`, `backend/document/impl/.../entity/DocumentVersionEntity.java`, `backend/document/impl/.../mapper/DocumentDomainMapper.java`, `backend/document/web/internal/.../dto/VersionResponseDTO.java` e `.../mapper/DocumentWebMapper.java`: campo `versionKind` com getters/setters manuais e mapeamento nulo-seguro; entidade e domínio inicializam com `MINOR`.
- [x] **NÃO** editar `VersionCreated.java`, `DocumentVersionControllerV1.java`, service, repository, migrations nem qualquer regra de ACL.

#### 🏁 Definition of Done (DoD)
- [x] Testes escritos antes dos arquivos de produção; RED confirmado por compilação (`VersionKind`/`VersionLabel`/`setVersionKind` ausentes).
- [x] Rótulos literais provados; nenhuma coluna derivada criada; `version` segue `int`.
- [x] 0 Lombok, 0 `@Autowired` de campo, enum em arquivo próprio.
- [x] Nenhum commit.
- [x] IT-b verde — sobrecargas entregues em BE-03; rótulos `1.0…1.4` provados em PostgreSQL/Testcontainers (evidência no bloco BE-03).

#### 📌 Evidência BE-02 (2026-11-19)
- **RED (antes da implementação)**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q test -pl bootstrap -am -Dtest=VersionLabelTest,DocumentVersionKindMapperTest -Dsurefire.failIfNoSpecifiedTests=false` em `backend/` ⇒ falha de `test-compile`: `cannot find symbol VersionKind`, `VersionLabel` e `setVersionKind`. Os dois testes foram gravados antes dos quatro arquivos de produção.
- **GREEN unitário**: o mesmo comando após a implementação ⇒ exit 0. `VersionLabelTest` `5/0/0/0` (sequência `1.0, 1.1, 1.3, 1.4, 2.0`, primeiro MAJOR `1.0`, MAJOR→MINOR `2.1`, vazio/nulo ⇒ `IllegalArgumentException`); `DocumentVersionKindMapperTest` `5/0/0/0` (MAJOR e MINOR entidade→domínio→DTO, `version=7` inteiro, fallback `MINOR`, 7 componentes de `VersionCreated`).
- **IT-b RED por contrato pendente (histórico, fechado em BE-03)**: a fatia compila e afirma a existência de `createMetadataOnlyVersion(UUID, String, VersionKind)`. O comando `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q -Pintegration verify -pl bootstrap -am -Dit.test=VersionKindIT -Dtest=NoSuchUnitTest -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false` foi tentado, mas parou em `AbstractIT.<clinit>` com `Could not find a valid Docker environment` (`docker info` ⇒ `permission denied`); as duas fatias (a) e (b) errorizaram por infraestrutura, não por asserção. BE-03 substituiu o pino por chamada real à sobrecarga e fechou `1.0…1.4` em PostgreSQL/Testcontainers; o gate canônico de BE-06 confirma o mesmo resultado.
- **Escopo**: controller, service, repository, migrations, `VersionCreated`, frontend, `.doc/`, `AGENTS.md`, `.github/` e C-05b/archive intactos; `backend/.flattened-pom.xml` restaurado ao conteúdo de `HEAD`; nenhum commit.

---

### Task `BE-03`: Persistir `kind` nos caminhos de criação e provar o bump MAJOR

*Mapped directly from PLAN.md §8 — BE-03*

- **Constraint Ref**: D-04, RF-C06-04, INV-C06-01, INV-C06-05, INV-C06-06, INV-C06-08, IT-b, IT-c, RNF-C06-05
- **Depends on (PLAN)**: BE-02
- **Dependency Type**: Hard
- **Layer**: API + Application + Integration
- **Task Type**: Application
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `DocumentVersionService`, `DocumentVersionServiceImpl` (criação), `DocumentVersionKindServiceTest`, fatias IT-b/IT-c de `VersionKindIT`
- **Framework Detail**: JUnit 5 + Mockito + AssertJ com `ArgumentCaptor<DocumentVersionEntity>`; MockMvc + JDBC no IT; PostgreSQL 16 via `AbstractIT`
- **Frozen signatures**: `createVersion(UUID, InputStream, String, String, String, VersionKind)` e `createMetadataOnlyVersion(UUID, String, VersionKind)`; assinaturas antigas permanecem e delegam com `MINOR`

#### 📝 Context & Domain Impact
- **Description**: fazer o `kind` escolhido chegar à linha salva em criação de conteúdo e criação só de metadado, inclusive no retry por corrida, sem mexer na numeração nem na ACL.
- **Domain Impact**: nenhuma transição de estado muda; `version_number` continua `max + 1` e a ACL permanece na mesma ordem.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: `null → MINOR`; `maxVersionNumber(documentId) + 1` inalterado nos dois ramos; mesmo `kind` no retry; `VersionCreated` com 7 componentes; `requireCompanyId → loadActive → requireDocument` na mesma ordem; `ARCHIVED_IMMUTABLE` continua 422.
- **Failure Mode**: versão recuperada no retry perde `MAJOR`; evento ganha campo; `kind=null` vira violação de NOT NULL.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success — MAJOR)**: éxito explícito.
  - **Given** documento em rótulo `1.3` (`version_number=4`)
  - **When** `createVersion(..., MAJOR)` é chamado
  - **Then** cria `version_number=5`, `version_kind='MAJOR'` e rótulo derivado `2.0`
- **Scenario 2 (Failure Mode — retry)**: corrida no UNIQUE.
  - **Given** `maxVersionNumber` retorna 1 e o primeiro `save` lança `DataIntegrityViolationException`
  - **When** o retry recalcula para 2 e salva
  - **Then** o segundo `DocumentVersionEntity` capturado tem `versionKind=MAJOR`, `versionNumber=2`, e `VersionCreated` continua com 7 componentes
- **Scenario 3 (Edge Case — default e metadata-only)**: omissão do parâmetro.
  - **Given** documento com versão corrente e storage íntegro
  - **When** executo upload sem `kind` e metadata-only sem `kind`
  - **Then** ambas as linhas gravam `MINOR`; `version_number` permanece contíguo; IT-b fecha com rótulos `1.0…1.4`

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/document/impl/src/test/java/br/com/fusionlf/ecm/document/impl/service/DocumentVersionKindServiceTest.java`: **TEST FIRST** — default `null`, upload, metadata-only, retry com `MAJOR`, evento 7 componentes e ordem de guardas de tenant. RED por compilação das sobrecargas.
- [x] `VersionKindIT.java`: **TEST FIRST — IT-c**. Escrita antes do serviço: MAJOR após `1.3` e fechamento de IT-b com a quinta criação MINOR, ambos por chamadas reais ao serviço e leitura de `version_kind` por `JdbcTemplate`.
- [x] **IMPLEMENT** — `backend/document/api/.../service/DocumentVersionService.java`: acrescentar as duas sobrecargas de criação; mantidas as assinaturas antigas (5 e 2 parâmetros).
- [x] **IMPLEMENT** — `backend/document/impl/.../service/DocumentVersionServiceImpl.java`: corpos movidos para as sobrecargas; assinaturas antigas delegam com `VersionKind.MINOR`; `null` normalizado para `MINOR`; construtor, constantes, ordem de validações e `kind` no retry preservados nos dois caminhos.
- [x] **NÃO** alterar `DocumentRepository`, `DocumentServiceImpl`, `DocumentControllerV1`, `VersionCreated.java` nem migrations aplicadas.

#### 🏁 Definition of Done (DoD)
- [x] Testes escritos antes das sobrecargas; RED capturado por `test-compile`; todos os casos verdes com PostgreSQL/Testcontainers.
- [x] `kind` no retry provado nos dois caminhos de criação; IT-b/IT-c verdes; evento inalterado.
- [x] Construtor do serviço sem mudança; nenhum teste unitário pré-existente editado.
- [x] Nenhum commit.

#### Evidência de execução BE-03 (2026-11-19)

- **TEST FIRST / RED**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q test -pl document/impl -am -Dtest=DocumentVersionKindServiceTest -Dsurefire.failIfNoSpecifiedTests=false` em `backend/` ⇒ exit 1 por `test-compile`: `method createVersion ... cannot be applied to given types` e `method createMetadataOnlyVersion ... cannot be applied to given types`. O `./mvnw -q -pl bootstrap -am test-compile` também falhou antes da implementação, provando que a fatia IT-c e o fechamento de IT-b dependiam das sobrecargas.
- **GREEN unitário direcionado**: o mesmo comando após a implementação ⇒ exit 0; `DocumentVersionKindServiceTest` `Tests run: 12, Failures: 0, Errors: 0, Skipped: 0`. Cobre `null ⇒ MINOR` nos dois caminhos, assinaturas legacy, `MAJOR` explícito nos dois caminhos, retry com `MAJOR` nos dois ramos de `DataIntegrityViolationException`, ordem tenant→documento→ACL→validação→storage→save e `VersionCreated` com 7 componentes e `idempotencyKey` `doc:<id>:v<n>`.
- **Suíte unitária**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q test` em `backend/`, sem `-DargLine` manual ⇒ exit 0; 136 XML Surefire somando **1377 testes, 0 falhas, 0 erros, 0 skips** (1365 anteriores + 12 novos).
- **GREEN IT com Docker**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q -Pintegration verify -pl bootstrap -am -Dit.test=VersionKindIT -Dtest=NoSuchUnitTest -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false` em `backend/`, com daemon Docker autorizado ⇒ exit 0. `VersionKindIT` `Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 11.06 s` (valor do relatório Failsafe conferido no review); Flyway aplicou 39 migrations até `v20261123001`; PostgreSQL 16.9 via Testcontainers. IT-b fecha `1.0, 1.1, 1.2, 1.3, 1.4` com numeração 1..5; IT-c fecha `1.3 → 2.0` com `version_number=5` e `version_kind='MAJOR'`.
- **Histórico de fixture (resolvido)**: a primeira tentativa com Docker falhou por `document_versions_created_by_fkey` porque o ator aleatório da IT não existia em `app_user`; a correção foi apenas da fixture da própria `VersionKindIT` (ator real por teste, `company_user` e grant direto de WRITE), sem tocar produção. A reexecução final e a suíte canônica estão verdes.
- **Gate de regressão da interface**: o mesmo comando com `-Dit.test=VersionKindIT,DocumentVersionControllerIT` ⇒ exit 0; `VersionKindIT` `3/0/0/0` e `DocumentVersionControllerIT` `10/0/0/0` (stubs das assinaturas antigas continuam válidos, sem alteração de controller). Flyway validou 39 migrations em `v20261123001`.
- **Escopo**: nenhum controller, repository, migration, `VersionCreated`, domínio/DTO/mapper, frontend, C-05b/archive ou CI alterado neste lote. `backend/.flattened-pom.xml` restaurado ao conteúdo de `HEAD`. Nenhum commit.

---

### Task `BE-04`: Persistir `kind` no restore e provar densidade/identidade

*Mapped directly from PLAN.md §8 — BE-04*

- **Constraint Ref**: D-02, D-04, RF-C06-05, RF-C06-06, INV-C06-01, INV-C06-04, INV-C06-05, INV-C06-06, INV-C06-08, IT-d, IT-e, IT-f, RNF-C06-05
- **Depends on (PLAN)**: BE-03
- **Dependency Type**: Hard
- **Layer**: API + Application + Integration
- **Task Type**: Application
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `DocumentVersionServiceImpl` (restore), fatias IT-d/e/f de `VersionKindIT`, `DocumentVersionKindServiceTest` (restore)
- **Framework Detail**: mesmo construtor; `JdbcTemplate` para `information_schema`/`pg_constraint`; AssertJ com rótulos literais
- **Frozen signature**: `restore(UUID documentId, int version, VersionKind versionKind)`; assinatura antiga permanece e delega com `MINOR`

#### 📝 Context & Domain Impact
- **Description**: estender o restore para gravar o `kind` escolhido e provar que a identidade densa da versão não foi trocada por um rótulo persistido.
- **Domain Impact**: restore continua criando uma versão N+1; a versão de origem nunca é alterada.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: `restore(v)` ⇒ `MINOR`; `restore(v, MAJOR)` ⇒ linha nova `MAJOR`; origem byte-idêntica; `version_number` 1..N sem gap; sem colunas `major`/`minor`; UNIQUE e FK intactas; evento com 7 componentes.
- **Failure Mode**: restore reescreve a origem; rótulo vira coluna; versão recuperada perde `MAJOR`; contagem salta um número.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success — restore MAJOR)**: 'decisão explícita'.
  - **Given** documento em rótulos `1.0…1.3` e versão 1 íntegra
  - **When** `restore(1, MAJOR)` é chamado
  - **Then** cria `version_number=5`, `version_kind='MAJOR'`, rótulo `2.0`, sem alterar a versão 1
- **Scenario 2 (Failure Mode — default/densidade)**: omissão.
  - **Given** o mesmo documento após o restore MAJOR
  - **When** `restore(1)` é chamado sem parâmetro
  - **Then** cria `version_number=6` com `kind=MINOR` e rótulo `2.1`; sequência 1..6 sem gap
- **Scenario 3 (Edge Case — catálogo)**: identidade.
  - **Given** banco migrado com 39 migrations
  - **When** consulto colunas e constraints de `document_versions`
  - **Then** existem `version_kind`/`version_number` e `uq_document_versions_doc_number`, e não existem `major`/`minor`

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `DocumentVersionKindServiceTest`: **TEST FIRST** — restore default, restore `MAJOR`, origem inalterada e evento 7 componentes.
- [x] `VersionKindIT.java`: **TEST FIRST — IT-d/e/f**. Escritas antes da sobrecarga: restore default × MAJOR, os três caminhos com default `MINOR`, densidade 1..N, UNIQUE e catálogo.
- [x] **IMPLEMENT** — `backend/document/api/.../service/DocumentVersionService.java`: acrescentar `restore(UUID, int, VersionKind)` sem remover a versão de 2 argumentos.
- [x] **IMPLEMENT** — `backend/document/impl/.../service/DocumentVersionServiceImpl.java`: corpo atual de `restore` movido para a sobrecarga; antiga delega com `MINOR`; `null ⇒ MINOR`; `storage.exists`, `incrementRefCount`, guardas de tenant, retry, `doc.setCurrentVersionId`, log e `VersionCreated` preservados.
- [x] **NÃO** criar tabela, coluna derivada, evento novo nem alterar `DocumentControllerV1`.

#### 🏁 Definition of Done (DoD)
- [x] IT-d/e/f verdes em PostgreSQL real; restore não muta origem; rótulos literais provados.
- [x] Densidade/UNIQUE/catálogo provados; nenhuma coluna `major`/`minor`; pino de 39 migrations afirmado por JDBC.
- [x] Evento inalterado; nenhum teste pré-existente fora de `DocumentVersionKindServiceTest`/`VersionKindIT` editado; nenhum commit.

#### Evidência de execução BE-04 (2026-11-19)

- **TEST FIRST / RED**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q test -pl document/impl -am -Dtest=DocumentVersionKindServiceTest -Dsurefire.failIfNoSpecifiedTests=false` em `backend/`, antes da sobrecarga ⇒ exit 1 por `test-compile`: cinco chamadas a `restore(UUID,int,VersionKind)`/`restore(UUID,int,null)` com `method restore ... cannot be applied to given types; required: java.util.UUID,int`. Os testes unitários e as três fatias IT foram escritos antes de qualquer edição de produção.
- **GREEN unitário direcionado**: o mesmo comando após a implementação ⇒ exit 0; `DocumentVersionKindServiceTest` `Tests run: 18, Failures: 0, Errors: 0, Skipped: 0` (12 casos BE-03 + 6 casos de restore: legacy `MINOR`, `null ⇒ MINOR`, `MAJOR` com evento de 7 componentes e origem íntegra, retry com `MAJOR`, ordem das guardas e tenant ausente sem efeitos colaterais).
- **Suíte unitária completa**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q test` em `backend/`, sem `-DargLine` manual ⇒ exit 0; 136 arquivos Surefire somando **1383 testes, 0 falhas, 0 erros, 0 skips** (1377 anteriores + 6 novos).
- **GREEN IT com Docker**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q -Pintegration verify -pl bootstrap -am -Dit.test=VersionKindIT -Dtest=NoSuchUnitTest -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false` em `backend/`, com daemon Docker autorizado ⇒ exit 0. Relatório `backend/bootstrap/target/failsafe-reports/br.com.fusionlf.ecm.bootstrap.it.document.VersionKindIT.txt`: `Tests run: 6, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 10.20 s`; Flyway validou/aplicou 39 migrations até `v20261123001`; Docker 29.8.1 e PostgreSQL 16.9 via Testcontainers.
- **Fatias fechadas**: (d) `restore(1, MAJOR)` cria v5 `MAJOR`, rótulo `2.0`, origem v1 byte-idêntica por `JdbcTemplate`; (e) upload/metadata-only/restore com default gravam `MINOR`, `restore(1)` após o `MAJOR` cria v6 `MINOR` com rótulo `2.1`; (f) sequência 1..N sem gap, INSERT duplicado rejeitado por `uq_document_versions_doc_number`, catálogo sem `major`/`minor`, UNIQUE/FK intactas e `flyway_schema_history` com 39 linhas bem-sucedidas incluindo `20261123001`.
- **Correção do review BE-03**: o registro histórico de tempo da IT no BE-03 foi corrigido para `11.06 s` neste arquivo e em `workflow-state.json`; o valor `10.20 s` acima é o relatório real desta execução BE-04, que sobrescreveu o arquivo Failsafe.
- **Escopo**: nenhum controller, repository, migration, domínio/DTO/mapper, frontend, C-05b/archive ou CI alterado neste lote. Construtor, guardas `requireCompanyId → loadActive → requireDocument`, `ARCHIVED_IMMUTABLE`, `storage.exists`, `incrementRefCount`, `maxVersionNumber + 1`, `doc.setCurrentVersionId`, log, retry e `VersionCreated` (7 componentes) permanecem. `backend/.flattened-pom.xml` restaurado ao conteúdo de `HEAD`. Nenhum commit.

---

### Task `BE-05`: Expor `versionKind` no HTTP e provar o 400 sem escrita

*Mapped directly from PLAN.md §8 — BE-05*

- **Constraint Ref**: RF-C06-07, INV-C06-07, INV-C06-08, IT-g, RNF-C06-01
- **Depends on (PLAN)**: BE-04
- **Dependency Type**: Hard
- **Layer**: Interface
- **Task Type**: API
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: No
- **Artifact**: `DocumentVersionControllerV1`, fatia IT-g de `VersionKindIT`
- **Framework Detail**: `@RequestParam(name="versionKind", required=false) VersionKind`; conversão Spring; `TypeMismatchException` ⇒ 400 em `GlobalExceptionHandler.java:274-277`

#### 📝 Context & Domain Impact
- **Description**: permitir que o cliente escolha `MAJOR` de forma explícita nos dois endpoints existentes, sem criar rota, DTO de entrada ou permissão nova.
- **Domain Impact**: nenhuma. O parâmetro apenas seleciona qual sobrecarga do serviço será chamada.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: ausente ⇒ chamar assinatura antiga (MINOR); `MAJOR`/`MINOR` ⇒ sobrecarga; inválido ⇒ 400 antes do serviço; `@HasPermission`, `@TenantScoped`, `Location` com o inteiro e `cap()` intactos.
- **Failure Mode**: controller passa `null` para a sobrecarga e grava `NULL`; valor lowercase aceito; `DocumentVersionControllerIT` quebra por stub de 5 argumentos.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: `versionKind=MAJOR`.
  - **Given** documento com permissão `DOCUMENT_WRITE`
  - **When** `POST /internal/documents/{id}/versions?versionKind=MAJOR`
  - **Then** 201, `$.version` inteiro, `$.versionKind == "MAJOR"`, `Location` com o inteiro
- **Scenario 2 (Failure Mode — conversão)**: valores inválidos.
  - **Given** `versionKind=major`, `PATCH` ou vazio
  - **When** a requisição é feita
  - **Then** 400 `{message,status}`, sem `code`/`content`/`total`, e `COUNT(*) FROM document_versions` inalterado
- **Scenario 3 (Edge Case — compatibilidade)**: parâmetro omitido.
  - **Given** os stubs atuais de `DocumentVersionControllerIT`
  - **When** `POST .../versions` sem `versionKind` e `POST .../{v}/restore` sem `versionKind`
  - **Then** as assinaturas antigas são chamadas; os 26 testes existentes permanecem verdes sem edição

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `VersionKindIT.java`: **TEST FIRST — IT-g**. Escrever os três valores inválidos, afirmar 400 e contagem inalterada antes de tocar no controller; RED por parâmetro ignorado (201).
- [x] **IMPLEMENT** — `backend/document/web/internal/src/main/java/br/com/fusionlf/ecm/document/web/internal/controller/DocumentVersionControllerV1.java`: acrescentar `@RequestParam(value="versionKind", required=false) VersionKind versionKind` ao `createVersion` e ao `restore`; `if (versionKind == null)` chama assinatura antiga, senão a sobrecarga. Aplicar também ao ramo metadata-only.
- [x] **NÃO** editar `GlobalExceptionHandler`, `DocumentVersionControllerIT`, rotas, `@HasPermission` ou `cap()`.

#### 🏁 Definition of Done (DoD)
- [x] IT-g escrita antes do controller; 400 sem escrita provado com PostgreSQL.
- [x] `DocumentVersionControllerIT` verde sem diff; parâmetro ausente usa assinatura antiga.
- [x] Nenhuma rota/permissão/migration nova; nenhum commit.

#### Evidência de execução BE-05 (2026-11-19)

- **TEST FIRST / RED**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q -Pintegration verify -pl bootstrap -am -Dit.test=VersionKindIT -Dtest=NoSuchUnitTest -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false` em `backend/`, com daemon Docker autorizado e controller ainda intacto ⇒ exit 1; `VersionKindIT` `Tests run: 8, Failures: 2, Errors: 0, Skipped: 0`. As duas falhas eram exatamente IT-g: `major` produziu 201 em vez de 400 e `MAJOR` explícito devolveu `versionKind:"MINOR"`.
- **GREEN direcionado**: o mesmo comando com `-Dit.test=VersionKindIT,DocumentVersionControllerIT` após a implementação ⇒ exit 0; `VersionKindIT` `Tests run: 8, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 30.49 s` e `DocumentVersionControllerIT` `Tests run: 10, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 10.27 s`. Docker 29.8.1, PostgreSQL 16.9/Testcontainers, Flyway com 39 migrations até `v20261123001`.
- **Caso (g) — zero escrita**: os três valores inválidos (`major`, `PATCH`, `""`) foram enviados nos dois ramos de criação e no restore; os nove pedidos retornaram 400 com `{message,status}`, sem `code`/`content`/`total`, e `COUNT(*) FROM document_versions` permaneceu igual ao valor inicial. A perna com `MAJOR` explícito retornou 201, `Location` com o inteiro e `versionKind:"MAJOR"` nos dois ramos de criação e no restore; a perna sem parâmetro continuou gravando `MINOR`.
- **Ajuste de conversão**: `major` e `PATCH` já eram recusados pelo conversor de enum do Spring via `TypeMismatchException`; `versionKind=""` era convertido para `null` e criava uma versão. O controller registrou um `@InitBinder` local para `VersionKind` que rejeita texto vazio como type mismatch, preservando a omissão do parâmetro como `MINOR`. Nenhum handler global foi alterado.
- **Suíte unitária**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q test` em `backend/`, sem `-DargLine` manual ⇒ exit 0; 136 arquivos Surefire somando **1383 testes, 0 falhas, 0 erros, 0 skips**.
- **Correções de rastreabilidade do review BE-04**: o Javadoc de `VersionKindIT` cobre `IT-a…IT-g` e o cabeçalho de `DocumentVersionKindServiceTest` declara `BE-03 and BE-04`; ambos foram verificados antes do gate final.
- **Escopo**: único arquivo de produção alterado neste lote foi `DocumentVersionControllerV1`. Service, repository, domínio, DTO, mapper, migration, `GlobalExceptionHandler`, `DocumentVersionControllerIT`, migrations aplicadas, frontend, C-05b/archive e CI permaneceram sem diff de BE-05. `backend/.flattened-pom.xml` restaurado ao conteúdo de `HEAD`; nenhum commit.

---

### Task `BE-06`: Consolidar `VersionKindIT`, gates de regressão e suíte completa

*Mapped directly from PLAN.md §8 — BE-06*

- **Constraint Ref**: RF-C06-08, RF-C06-09, RF-C06-10, IT-h, RNF-C06-03, RNF-C06-04, SPEC §9
- **Depends on (PLAN)**: BE-05
- **Dependency Type**: Hard
- **Layer**: Integration + Verification
- **Task Type**: Test
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: No
- **Artifact**: `VersionKindIT` final (a)…(g), relatórios Failsafe/Surefire
- **Framework Detail**: JDK 21 (`JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu`), Docker/Testcontainers PostgreSQL 16, comando canônico `./mvnw -B clean install` em `backend/`

#### 📝 Context & Domain Impact
- **Description**: fechar a evidência de que C-06 não regrediu versionamento nem concorrência, e que o gate canônico continua verde com a 39ª migration.
- **Domain Impact**: nenhuma. Esta task não escreve produção.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: `VersionKindIT` (a)…(g) verde; `DocumentVersionControllerIT` e `ConcurrencyIT` verdes **sem edição**; `SchemaAlignmentTest` verde; `AclSnapshotConsistencyIT` com pino 39; 0 falhas/erros/skips.
- **Failure Mode**: contagem de migrations divergente; teste pré-existente reescrito para esconder regressão; IT verde apenas por mock.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: gate direcionado.
  - **Given** JDK 21 e Docker disponíveis
  - **When** executar `./mvnw -q -Pintegration verify -pl bootstrap -am -Dit.test=VersionKindIT,DocumentVersionControllerIT,ConcurrencyIT -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false`
  - **Then** Failsafe reporta 0 falhas/erros/skips para as três classes
- **Scenario 2 (Failure Mode — suíte)**: gate canônico.
  - **Given** árvore limpa de artefatos gerados
  - **When** executar `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -B clean install` em `backend/`
  - **Then** BUILD SUCCESS; Surefire + Failsafe com 0/0/0; pino 39 satisfeito
- **Scenario 3 (Edge Case — escopo)**: diff.
  - **Given** diff final do ciclo
  - **When** revisar `git status --short`
  - **Then** somente os arquivos previstos em BE-01…BE-05 aparecem; nenhum frontend, lock, audit, permissão, rebaseline, CI ou `.doc/` alterado

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] **TEST FIRST**: `VersionKindIT` inteiro executado no gate canônico com 8/0/0/0; nenhuma divergência foi "corrigida" no teste. O único ajuste de teste foi o gate de planner de `MetadataIndexPlanIT`, registrado em §6.1.
- [x] **IMPLEMENT**: nenhum arquivo de produção nesta task; casos (a)…(g) preservados com as letras e os significados de SPEC/PLAN.
- [x] **GATE**: comando canônico `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -B clean install` em `backend/`, exit 0, 49 módulos, 05:53 min; relatório `VersionKindIT` 8/0/0/0 e suíte 2289 = 1383 + 906, 0/0/0.
- [x] **EVIDÊNCIA**: `VERIFY.md` preenchido no archive com Completude/Corretude/Coerência e as ressalvas honestas.

#### 🏁 Definition of Done (DoD)
- [x] `VersionKindIT` (a)…(g) verdes em PostgreSQL real; relatório anexado no `VERIFY.md`.
- [x] Suíte completa verde com JDK 21 + Docker; nenhum teste pré-existente alterado além do pino de BE-01.
- [x] Diff dentro do escopo; nenhum commit.

#### Evidência de execução BE-06 (2026-11-19)

- **Gate canônico**: `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -B clean install` em `backend/` ⇒ exit 0, **BUILD SUCCESS**, 49 módulos, 05:53 min, JDK 21 + Docker/Testcontainers PostgreSQL 16.9.
- **Suíte completa**: Surefire **1383** testes (0 falhas / 0 erros / 0 skips); Failsafe **906** completados em `backend/bootstrap/target/failsafe-reports/failsafe-summary.xml` (0/0/0); **total 2289 = 1383 + 906**.
- **Gates nomeados**: `VersionKindIT` **8/0/0/0**, `DocumentVersionControllerIT` **10/0/0/0**, `MetadataFilterIT` **12/0/0/0**, `MetadataIndexPlanIT` **1/0/0/0**. Flyway validou **39 migrations** até `v20261123001`.
- **Primeira suíte e ajuste de plano**: a primeira execução completa falhou por flakiness de p95 em `AclPerformanceIT` e pelo planner em `MetadataIndexPlanIT`. `AclPerformanceIT` passou isoladamente e novamente na segunda suíte, sem edição. O plano foi ajustado no **tier (c) aceito do ADR-003** com `SET LOCAL enable_seqscan/enable_hashjoin/enable_mergejoin = off` em transação; o assert do GIN foi mantido, o de `idx_documents_current_version_id` foi acrescentado e a mutação `DROP INDEX`/recriação continua provando o índice. Registro detalhado em §6.1.
- **Fechamento SDD**: `VERIFY.md` aprovado nas três dimensões (Completude/Corretude/Coerência); ciclo arquivado em `.spec/archive/20261119-c-06-versionamento-major-minor/`; `workflow-state.json` aponta `Completed` e `C-07 — Pacote on-premise single-tenant (27/11→02/12)`. `backend/.flattened-pom.xml` restaurado ao conteúdo de `HEAD`; nenhum commit.

---

## 5. Coverage Validation

- [x] BE-01…BE-06 do PLAN convertidos, sem macro-tarefa inventada.
- [x] 10 RF + 5 RNF + 8 casos (a)…(h) mapeados em SPEC §8.1/§8.2/§8.3, PLAN §10.1 e neste backlog.
- [x] Toda task tem Success, Failure Mode e Edge Case/Idempotência.
- [x] Toda task com código de produção lista teste **antes** da implementação; BE-06 não tem produção.
- [x] Grafo sem ciclo e sem órfão (§3).
- [x] Não foi usado `@Disabled` como atalho para RED pendente.
- [x] Edições de testes pré-existentes: pino 38 → 39 em BE-01 (precedente C-05a) e correção de gate em `MetadataIndexPlanIT` (§6.1); nenhuma outra.

### 5.1 RF → Task (espelho de PLAN §10.1)

| RF | Task(s) | RF | Task(s) |
|---|---|---|---|
| RF-C06-01 | BE-01 | RF-C06-06 | BE-04 |
| RF-C06-02 | BE-02 | RF-C06-07 | BE-05 |
| RF-C06-03 | BE-02 | RF-C06-08 | BE-01…BE-06 (diff) |
| RF-C06-04 | BE-03 | RF-C06-09 | BE-06 |
| RF-C06-05 | BE-04 | RF-C06-10 | BE-06 |

RNF-C06-01…05 são verificados por varredura de diff/escopo em BE-01…BE-06; os casos (a)…(h) mantêm as mesmas letras e significados de SPEC §8.3 e PLAN §10.1.

## 6. Plan Feedback

- **Identified Issues**: nenhum bloqueante. A divergência `V20260912003` vs. `V20261123001` (D-01) e o pino de migrations (D-05) foram convertidos em decisões rastreáveis; nenhuma inventada fora da SPEC.
- **Registro histórico de planejamento**: o RED da IT por asserção dependia de Docker; quando o daemon não estava disponível, a falha de infraestrutura foi registrada separadamente, nunca como falha de comportamento. O gate final e a suíte canônica rodaram com Docker autorizado.
- **Próxima fase após execução**: `VERIFY` → `archive` com delta specs da SPEC §11, sempre com `VERIFY.md` aprovado.

### 6.1 Correção de gate — `MetadataIndexPlanIT` (2026-11-19)

- **Falha observada**: na suíte C-06 o planner do PostgreSQL escolheu Seq Scan e o `EXPLAIN` não citava `idx_document_versions_metadata_json`. A falha era de escolha de plano, não de ausência do índice nem de regressão de produção. `AclPerformanceIT` passou isoladamente (flakiness de carga) e não foi alterado.
- **Tier aplicado**: ADR-003 §7.1 tier (c), explicitamente aceito — `SET LOCAL enable_seqscan = off` declarado dentro de transação Spring (`@Transactional` na classe). O gatilho de reabertura não é acionado. Como apenas `enable_seqscan = off` ainda permitia hash/merge join por `idx_documents_company_id`, também foram declarados `SET LOCAL enable_hashjoin = off` e `SET LOCAL enable_mergejoin = off` para revelar o caminho de `idx_documents_current_version_id`; nenhum desses ajustes fabrica um plano com GIN.
- **Assert não afrouxado**: mantido o assert de `idx_document_versions_metadata_json`, acrescentado o assert de `idx_documents_current_version_id` no mesmo plano com predicado, preservados o discriminador sem predicado (sem GIN), a mutação `DROP INDEX`/recriação e o `ANALYZE` obrigatório. Sem o índice GIN a mutação continua vermelha, provando que o ajuste de planner não cria o plano.
- **Validação**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q -Pintegration verify -pl bootstrap -am -Dit.test=MetadataIndexPlanIT -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false` em `backend/`, com Docker autorizado (Docker 29.8.1, PostgreSQL 16.9/Testcontainers): `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 13.51 s`; `git diff --check` limpo.
- **Escopo**: apenas `MetadataIndexPlanIT.java` e este `TASKS.md`. Nenhuma produção, migration, outro teste, C-05b/archive, rebaseline ou CI foi tocado; nenhum commit foi criado.
