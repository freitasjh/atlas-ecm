# Implementation Plan — C-06: Versionamento MAJOR/MINOR

> **Fonte**: `.spec/archive/20261119-c-06-versionamento-major-minor/SPEC.md` v1.0 (2026-11-19) + PRD §9.2 (C-06) + REBASELINE-2026-11-18.
> **Janela**: 2026-11-23 → 2026-11-26. **Execução**: backend-only; JDK 21, Docker para Testcontainers; `mvn clean install` no reactor `backend/`.

---

## 1. Context & SPEC Traceability

- **Target Specification**: `.spec/archive/20261119-c-06-versionamento-major-minor/SPEC.md`
- **Goal**: persistir `version_kind`, derivar o rótulo semântico sem secundarizar a identidade de `version_number`, e provar tudo em TDD sem abrir C-09/C-08/C-10 nem tocar frontend.

### 1.1 SPEC Validation Report

- **Status**: **Strictly Validated** — 10 RF + 5 RNF + 8 casos (a)…(h) rastreados; 0 lacunas; 0 🔴/🟠 no scorecard `spec-review` (SPEC §10.2).
- **Identified Gaps/Warnings**: nenhum no contrato. Dois pontos foram convertidos em decisões explícitas, não em lacunas: D-01 (nome da migration) e D-05 (pino 38 → 39).
- **Assumptions Made**: nenhuma fora da SPEC. Onde a prosa antiga diverge (`V20260912003`, `v0.1`), a SPEC decide e o plano não reabre.
- **Infra bootstrap first**: **BE-01 é a migration e o pino de contagem**, antes de qualquer enum/serviço/controller. `AbstractIT`, Flyway locations, `ddl-auto=none` e datasource já existem; não há datasource/fila/tenant novo a semear.

## 2. Technical Strategy

### 2.1 Backend Strategy

- **Framework**: Spring Boot 4.1.1 / Java 21; monólito modular; JPA com `AbstractRepository`, sem entidade derivada.
- **Padrão**: adição estritamente aditiva. As assinaturas antigas de `DocumentVersionService` continuam existindo e delegando com `MINOR`; controller chama a assinatura antiga quando `versionKind` é omitido, preservando os stubs de `DocumentVersionControllerIT`.
- **Regra de rótulo**: helper puro `VersionLabel.of(List<VersionKind>)`, sem dependência de banco/web; o teste afirma literais `1.0…1.4, 2.0` (anti-tautologia).

### 2.2 Frontend Strategy

- **N/A justificado** — nenhum componente, store, service ou rota Vue entra no escopo (SPEC RNF-01).

### 2.3 Infrastructure Strategy

- **DB**: uma migration em `document/dbupdate` (`V20261123001`), `IF NOT EXISTS` na coluna, `DEFAULT MINOR`, CHECK; pino de contagem 38 → 39 em `AclSnapshotConsistencyIT`.
- **CI**: `.github/workflows/ci.yml` existente permanece; nenhum segredo/deploy/matrix novo. O comando canônico `mvn clean install` já cobre Surefire + Failsafe.
- **Testes**: Testcontainers PostgreSQL 16 via `AbstractIT`; nenhum H2, nenhum `@SpringBootTest` em unitário.

## 3. Architecture Realization & Constraint Mapping

| SPEC Reference | Constraint | Enforcement Point | Failure Mode | Implementation Strategy |
|---|---|---|---|---|
| D-01 / RF-01 | migration nova `V20261123001`, nunca `V20260912003` | arquivo em `document/dbupdate` + comentário em `AclSnapshotConsistencyIT` | colisão com `document_lock`; Flyway fora de ordem | BE-01 cria arquivo monotônico; nenhuma migration aplicada editada |
| D-05 / RF-01 | pino `applied == 39` | `AclSnapshotConsistencyIT:379` | `mvn clean install` falha por contagem | BE-01 atualiza número e comentário com precedente C-05a |
| D-02 / INV-C06-04 | sem `major`/`minor`, UNIQUE intacta | `information_schema` no IT + diff | segunda fonte de verdade para rótulo | BE-01/BE-04 não criam coluna nova além de `version_kind` |
| D-03 / RF-03 | rótulo derivado: 1.0; MINOR +1; MAJOR sobe e zera | `VersionLabel.of` + literais no teste | helper devolve `0.x` ou reutiliza número denso | BE-02 escreve `VersionLabelTest` antes do helper |
| D-04 / RF-04, RF-05 | assinaturas antigas + sobrecargas; `null → MINOR` | `DocumentVersionService` e `DocumentVersionServiceImpl` | 500 por NOT NULL; quebra de `DocumentVersionControllerIT` | BE-03/BE-04 implementam 6 métodos; antigos delegam; controller condicional em BE-05 |
| D-04 / RF-06 | `VersionCreated` 7 componentes | classe inalterada + teste de contrato | evento ganha 8º componente e muda consumidor | nenhuma edição em `VersionCreated.java` |
| §4 / RF-07 | inválido ⇒ 400 antes da escrita | conversão Spring + `GlobalExceptionHandler:274-277` | 500 ou versão órfã | BE-05 envia enum; IT-g afirma contagem inalterada |
| §2/§3 / RF-08 | tenant e RBAC inalterados | ordem `requireCompanyId → loadActive → requireDocument` | vazamento/elevação | diff + ITs existentes; nenhuma anotação de permissão tocada |
| RNF-02 | sem Lombok, sem `@Autowired` de campo | todos os arquivos Java | quebra de padrão | construtor atual do serviço permanece; getters/setters manuais |
| RNF-03/04 | IT em `bootstrap`, JDK 21 + Docker | `VersionKindIT` + `mvn clean install` | IT fora do Failsafe; build vermelho | BE-06 roda gate direcionado e suíte completa |

## 4. Module & Code Structure

| Module Name | Responsibilities | Boundaries & Communication |
|---|---|---|
| `document/dbupdate` | migration `V20261123001` | único dono de `document_versions` |
| `document/api` | `VersionKind`, `VersionLabel`, `DocumentVersion.versionKind`, 3 sobrecargas no serviço | puro; sem JPA/web/broker |
| `document/impl` | `DocumentVersionEntity.versionKind`, `DocumentDomainMapper`, sobrecargas no serviço com retry preservado | usa apenas `document/api`; nenhum `impl → impl` novo |
| `document/web/internal` | `VersionResponseDTO.versionKind`, `DocumentWebMapper`, parâmetro opcional no controller | mantém `@HasPermission`, `@TenantScoped`, `Location` e cap |
| `bootstrap/src/test` | `VersionKindIT` + pino de migrations | `AbstractIT`, `JdbcTemplate`, `DatabaseCleaner.reset()` |
| `security/impl` | **nenhuma alteração** | handler de `TypeMismatchException` já existente |

## 5. Risks & Complexity Analysis

- **🔥 CRITICAL — pino de migrations**: sem 38 → 39, `AclSnapshotConsistencyIT` falha e nenhum gate fecha. Mitigação: BE-01 inclui a edição com proveniência C-05a.
- **🔥 CRITICAL — contrato antigo**: mudar assinaturas sem manter as antigas quebra `DocumentVersionControllerIT`. Mitigação: seis métodos no serviço; controller chama o antigo na ausência do parâmetro.
- **Alto — rótulo como segunda fonte**: criar colunas `major`/`minor` transformaria a derivação em estado duplicado. Mitigação: INV-C06-04 + consulta de catálogo em IT-f.
- **Médio — retry de corrida**: `kind=MAJOR` pode ser perdido no segundo `save`. Mitigação: mesmo construtor nos dois ramos + teste unitário dedicado.
- **Médio — conversão de enum**: aceitar lowercase por acidente criaria contrato ambíguo. Mitigação: enum Spring direto; IT-g cobre `major`, vazio e valor desconhecido.
- **Baixo — prosa antiga**: `V20260912003` pode ser reintroduzida em revisit. Mitigação: D-01 na SPEC e nenhuma edição de `.doc/`.

## 6. Implementation Phases & Dependencies

### Phase 1 — Infra e dado (BE-01)
- **Dependências**: nenhuma.
- **Escopo**: migration, pino 39, IT-a (schema/default). Nenhum Java de produção além do SQL.

### Phase 2 — Contrato puro e regra (BE-02)
- **Dependências**: BE-01 (para a IT compilar contra a coluna).
- **Escopo**: enum, helper, domínio/entidade/mappers/DTO, testes unitários + IT-b.

### Phase 3 — Serviço: criação (BE-03)
- **Dependências**: BE-02.
- **Escopo**: sobrecargas de criação (upload e metadata-only), retry com `kind`, IT-c; IT-b é fechada aqui.

### Phase 4 — Serviço: restore e densidade (BE-04)
- **Dependências**: BE-03.
- **Escopo**: sobrecarga de restore, default nos três caminhos, densidade/UNIQUE/catálogo, IT-d/e/f.

### Phase 5 — Interface e falha (BE-05)
- **Dependências**: BE-04.
- **Escopo**: parâmetro HTTP opcional, chamada condicional, IT-g.

### Phase 6 — Verificação (BE-06)
- **Dependências**: BE-05.
- **Escopo**: consolidação (a)…(h), gates de regressão e suíte completa. Nenhuma implementação de produção.

## 7. Critical Execution Path

`BE-01` (migration + pino) → `BE-02` (enum/rótulo/contrato) → `BE-03` (criação + retry) → `BE-04` (restore + densidade) → `BE-05` (HTTP + 400) → `BE-06` (regressão + suíte).

Caminho mínimo sem ramificação: nenhum FE, nenhum evento, nenhuma tabela adicional. BE-03 e BE-04 existem separadamente para manter cada task abaixo de 2h (gate `tasks-gate`).

## 8. Atomic Task Breakdown & Execution Graph

### Backend Tasks

- **[BE-01]** [ ] `Criar migration version_kind e fechar o pino de 39 migrations`
  - **Depends on**: None
  - **Layer**: Infrastructure / Data
  - **Artifact**: `V20261123001__document_version_kind.sql`, `AclSnapshotConsistencyIT` (pino), primeira fatia de `VersionKindIT` (IT-a)
  - **Enforcement**: `VARCHAR(8) NOT NULL DEFAULT 'MINOR'` + `CHECK (MAJOR, MINOR)`; nenhuma coluna `major`/`minor`; UNIQUE existente intacta; `applied == 39`
  - **Constraint Ref**: D-01, D-05, RF-C06-01, INV-C06-01/02/04, IT-a, RNF-C06-01/04
  - **Framework Detail**: Flyway em `document/dbupdate`; `ddl-auto=none`; `JdbcTemplate` + `information_schema` no IT
  - **TEST FIRST**: escrever IT-a afirmando coluna/CHECK/DEFAULT e o INSERT inválido rejeitado; antes da migration ele falha. Registrar a atualização do pino 38 → 39 como parte do mesmo gate (precedente C-05a).
  - **IMPLEMENT**: criar apenas a migration e ajustar o pino/comentário. Nenhuma entidade ainda.

- **[BE-02]** [ ] `Criar VersionKind, VersionLabel e transporte aditivo do kind`
  - **Depends on**: BE-01
  - **Layer**: API + Interface
  - **Artifact**: `VersionKind.java`, `VersionLabel.java`, `DocumentVersion`, `DocumentVersionEntity`, `DocumentDomainMapper`, `VersionResponseDTO`, `DocumentWebMapper`, `VersionLabelTest`, `DocumentVersionKindMapperTest`, fatia IT-b
  - **Enforcement**: enum em arquivo próprio; `VersionLabel.of(List<VersionKind>)` com primeira `1.0` e regra D-03; `version` continua `int`; 0 Lombok/0 `@Autowired` de campo
  - **Constraint Ref**: D-02, D-03, D-04, RF-C06-02/03, INV-C06-03/05, IT-b, RNF-C06-02
  - **Framework Detail**: getters/setters manuais; `name()` do enum no DTO; AssertJ com literais
  - **TEST FIRST**: `VersionLabelTest` com `[MINOR,MINOR,MINOR,MINOR]` ⇒ `1.0…1.3`, quinto MINOR ⇒ `1.4`, MAJOR ⇒ `2.0`, e primeiro `MAJOR` isolado ⇒ `1.0`; mapper test antes dos setters; IT-b escrito antes do helper.
  - **IMPLEMENT**: criar os dois arquivos novos de `document/api` e acrescentar o campo nos quatro pontos de transporte. Não tocar `VersionCreated`.

- **[BE-03]** [ ] `Persistir kind nos caminhos de criação e provar o bump MAJOR`
  - **Depends on**: BE-02
  - **Layer**: API + Application + Integration
  - **Artifact**: `DocumentVersionService`, `DocumentVersionServiceImpl` (criação), `DocumentVersionKindServiceTest`, fatia IT-c de `VersionKindIT`
  - **Frozen signatures**: `createVersion(..., VersionKind)` e `createMetadataOnlyVersion(..., VersionKind)`; assinaturas antigas permanecem delegando com `MINOR`
  - **Enforcement**: `null → MINOR`; mesmo `kind` no retry; `maxVersionNumber + 1` inalterado; evento 7 componentes; nenhuma mudança em ACL/tenant/status
  - **Constraint Ref**: D-04, RF-C06-04, INV-C06-01/05/06/08, IT-b/IT-c, RNF-C06-05
  - **Framework Detail**: JUnit 5 + Mockito + AssertJ; `ArgumentCaptor<DocumentVersionEntity>` para o retry; MockMvc + JDBC no IT
  - **TEST FIRST**: `DocumentVersionKindServiceTest` e IT-c antes das sobrecargas; IT-b (escrita em BE-02) fecha aqui com rótulos `1.0…1.4`.
  - **IMPLEMENT**: adicionar as duas sobrecargas de criação ao contrato e movê-las para o serviço; assinaturas antigas delegam. Construtor permanece o mesmo.

- **[BE-04]** [ ] `Persistir kind no restore e provar densidade/identidade`
  - **Depends on**: BE-03
  - **Layer**: API + Application + Integration
  - **Artifact**: `DocumentVersionServiceImpl` (restore), fatias IT-d/e/f de `VersionKindIT`
  - **Frozen signature**: `restore(UUID documentId, int version, VersionKind versionKind)`; assinatura antiga permanece delegando com `MINOR`
  - **Enforcement**: origem do restore imutável; `restore(v, MAJOR)` cria nova versão `MAJOR`; default nos três caminhos; 1..N sem gap; UNIQUE/catálogo intactos; evento 7 componentes
  - **Constraint Ref**: D-02, D-04, RF-C06-05/06, INV-C06-01/04/05/06/08, IT-d/e/f, RNF-C06-05
  - **Framework Detail**: mesmo construtor; `JdbcTemplate` para `information_schema` e `pg_constraint`; AssertJ com literais de rótulo
  - **TEST FIRST**: IT-d/e/f e caso de restore do `DocumentVersionKindServiceTest` antes da sobrecarga de restore.
  - **IMPLEMENT**: mover o corpo atual de `restore` para a sobrecarga com `kind`; antiga delega com `MINOR`; nenhuma alteração em storage/refcount/ACL.

- **[BE-05]** [ ] `Expor versionKind no HTTP e provar o 400 sem escrita`
  - **Depends on**: BE-04
  - **Layer**: Interface
  - **Artifact**: `DocumentVersionControllerV1`, fatia IT-g
  - **Enforcement**: `@RequestParam(name="versionKind", required=false) VersionKind`; ausente ⇒ assinatura antiga; presente ⇒ sobrecarga; inválido ⇒ 400 `{message,status}` pelo handler existente; `@HasPermission` e `Location` intactos
  - **Constraint Ref**: RF-C06-07, INV-C06-07/08, IT-g, RNF-C06-01
  - **Framework Detail**: conversão automática Spring; `TypeMismatchException` mapeado em `GlobalExceptionHandler.java:274-277`; nenhuma alteração no security/impl
  - **TEST FIRST**: IT-g com `versionKind=major`, `versionKind=PATCH` e vazio; afirmar 400 e `COUNT(*) FROM document_versions` inalterado.
  - **IMPLEMENT**: acrescentar o parâmetro aos dois endpoints e o `if` de escolha da sobrecarga. Nenhuma rota/método HTTP novo.

- **[BE-06]** [ ] `Consolidar VersionKindIT, rodar gates de regressão e a suíte completa`
  - **Depends on**: BE-05
  - **Layer**: Integration + Verification
  - **Artifact**: `VersionKindIT` revisado (a)…(g), relatórios Failsafe/Surefire
  - **Enforcement**: `DocumentVersionControllerIT` e `ConcurrencyIT` verdes sem edição; `SchemaAlignmentTest` verde; `AclSnapshotConsistencyIT` com pino 39; 0 falhas/erros/skips
  - **Constraint Ref**: RF-C06-09/10, IT-h, RNF-C06-03/04, SPEC §9
  - **Framework Detail**: gate direcionado e `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -B clean install` em `backend/`
  - **TEST FIRST**: rodar `VersionKindIT` inteiro; qualquer falha volta para a task de origem. Nenhuma implementação de produção nesta task.
  - **IMPLEMENT**: nenhum arquivo de produção; registrar evidência e preparar `VERIFY.md` na fase seguinte.

### Frontend Tasks

**N/A justificado** — contrato HTTP-only; SPEC RNF-01 e PROPOSAL Out of Scope.

## 9. Event Implementation Mapping

| Event Name | Producer Task ID | Outbox Task ID | Broker Task ID | Consumer Task ID |
|---|---|---|---|---|
| **Nenhum novo** | N/A | N/A | N/A | N/A |

**Justificativa**: `VersionCreated` já existe e permanece com 7 componentes; nenhum campo de evento muda e nenhum consumidor é adicionado. Outbox/broker são de C-08. A idempotência relevante é a de `version_number` (`doc:<id>:v<int>`), preservada e verificada em IT-f/teste unitário.

## 10. Execution Readiness Checklist

- [x] Tasks com dependências válidas (`BE-01 → BE-02 → BE-03 → BE-04 → BE-05 → BE-06`; sem ciclos).
- [x] Nenhum evento novo — tabela N/A com justificativa (§9).
- [x] Infra first (BE-01 migration + pino) antes de domínio/serviço/interface.
- [x] Testes de failure mode (IT-a CHECK, IT-g 400, retry em service test) presentes.
- [x] Testes de multi-tenancy/ACL são os existentes, preservados por diff; nenhum caminho novo de consulta.
- [x] Idempotência de eventos N/A; identidade de `version_number` coberta por IT-f.
- [x] Critical path contém só o core (§7).
- [x] Cada RF/RNF/caso da SPEC aparece em pelo menos uma task (tabela §10.1).
- [x] Nenhum teste pré-existente é editado exceto o pino de contagem em BE-01 (D-05).

### 10.1 RF → Task e Caso → Task (cobertura 1:1)

| Requisito | Task(s) | Caso / RNF | Task(s) |
|---|---|---|---|
| RF-C06-01 | BE-01 | IT-a | BE-01 |
| RF-C06-02 | BE-02 | IT-b | BE-02 + BE-03 |
| RF-C06-03 | BE-02 | IT-c | BE-03 |
| RF-C06-04 | BE-03 | IT-d | BE-04 |
| RF-C06-05 | BE-04 | IT-e | BE-04 |
| RF-C06-06 | BE-04 | IT-f | BE-04 |
| RF-C06-07 | BE-05 | IT-g | BE-05 |
| RF-C06-08 | BE-01…BE-05 (diff) | IT-h | BE-06 |
| RF-C06-09 | BE-06 | RNF-C06-01 | BE-01…BE-06 |
| RF-C06-10 | BE-06 | RNF-C06-02 | BE-02…BE-05 |
| D-01 | BE-01 | RNF-C06-03 | BE-01…BE-06 |
| D-02 | BE-01, BE-04 | RNF-C06-04 | BE-06 |
| D-03 | BE-02 | RNF-C06-05 | BE-02…BE-04 |
| D-04 | BE-02…BE-05 | | |
| D-05 | BE-01 | | |
