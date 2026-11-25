# Architecture & Software Specification — C-06: Versionamento MAJOR/MINOR

> **Versão**: v1.0 · **Data**: 2026-11-19 · **Feature ID**: `c-06-versionamento-major-minor`
> **Contrato congelado**: `.spec/prd/atlas-ecm-beta/PRD.md` §9.2 (linha C-06) — migration `document_versions.version_kind`; novo `it/document/VersionKindIT` (bump MAJOR/MINOR, restore de MAJOR, densidade de `version_number` preservada, default `MINOR`); `DocumentVersionControllerIT` e `ConcurrencyIT` verdes.
> **Regras de negócio**: `.doc/especificacao-sistema.md:97-101` (`VARCHAR(8) NOT NULL`, `CHECK (MAJOR|MINOR)`, `DEFAULT MINOR`, exemplo `v1.3 → v1.4` / `v2.0`); `.doc/especificacao-requisitos-ecm.md` RF13 (`:62`) e BDD 7 (`:256`).
> **Calendário**: `REBASELINE-2026-11-18.md` — C-06 em **2026-11-23 → 2026-11-26**; este documento não altera datas, dependências ou esforços.
> **Estado real do código (medido em 2026-11-19)**: `document_versions` tem `version_number INTEGER NOT NULL CHECK >= 1` e `UNIQUE(document_id, version_number)` (`V20260910003`); 0 ocorrências de `version_kind|versionKind|VersionKind` em `backend/`; `VersionCreated` é `record(UUID documentId, int version, String hash, String mime, long size, UUID by, Instant at)`; `VersionResponseDTO.version` é `int`.

---

## 1. Architecture Decision Records (ADRs)

| ADR | Status | Papel nesta especificação |
|-----|--------|---------------------------|
| D-01 — Nome da migration | `accepted nesta SPEC` | `.doc/especificacao-sistema.md:97` chama a coluna de `V20260912003`, mas (i) não existe `V20260912003` em `backend/document/dbupdate/.../document/`, (ii) o mesmo número é atribuído em `:103` à tabela `document_lock` (fora de escopo de C-06) e (iii) a última migration do domínio é `V20261117001`. Decisão: criar **`V20261123001__document_version_kind.sql`**, monotônica após a última aplicada, sem editar `.doc/`, migrations aplicadas, rebaseline ou CI. A prosa antiga é histórico, não fonte de nome de arquivo. |
| D-02 — Identidade vs rótulo | `accepted nesta SPEC` | `version_number` permanece **denso, imutável e chave de identidade**; nunca há colunas `major`/`minor` e a `UNIQUE(document_id, version_number)` não é alterada. O rótulo `MAJOR.MINOR` é **derivado** do histórico ordenado de `version_kind`. |
| D-03 — Derivação do rótulo | `accepted nesta SPEC` | Para a sequência ordenada por `version_number` crescente: a **primeira** versão tem rótulo `1.0` (independentemente do `kind` da primeira linha); para `i > 1`, `MINOR` ⇒ mesmo `major`, `minor + 1`; `MAJOR` ⇒ `major + 1`, `minor = 0`. Exemplo contratual: v1,v2,v3,v4 todos `MINOR` ⇒ `1.0, 1.1, 1.2, 1.3`; o próximo `MINOR` ⇒ `1.4`; o próximo `MAJOR` ⇒ `2.0`. Helper puro `VersionLabel.of(List<VersionKind>)` implementa exatamente esta regra; o rótulo não é persistido nem exposto em HTTP nesta fatia. |
| D-04 — Compatibilidade de contrato | `accepted nesta SPEC` | As três assinaturas atuais de `DocumentVersionService` e o record `VersionCreated` (7 componentes) permanecem. Novas sobrecargas recebem `VersionKind` como último parâmetro; `versionKind` omitido ou `null` ⇒ `MINOR`. `VersionResponseDTO` ganha apenas o campo aditivo `versionKind`; `version` continua `int`. O controller chama a assinatura antiga quando o parâmetro é omitido, preservando os stubs de `DocumentVersionControllerIT`. |
| D-05 — Pino de migrations | `accepted nesta SPEC` | `AclSnapshotConsistencyIT:379` afirma `applied == 38` (C-05a). Toda migration nova torna esse número 39. Decisão: atualizar o pino para **39** e o comentário de proveniência na mesma task da migration, com precedente literal em C-05a (`37 → 38`, registrado em `.spec/archive/20261117-c-05a-gin-index/VERIFY.md:94`). Esta é a **única** edição permitida em teste pré-existente; todos os demais testes existentes ficam intocados. |

**Não reabertos**: C-09 (lock/check-out/check-in), C-08/C-10 (outbox/audit), frontend, schema-per-tenant, RF11 `v0.1`. O item "5 — `version_kind`" de `.doc/especificacao-requisitos-ecm.md:273` é **confirmado** por esta SPEC, não renegociado.

## 2. Domain Context, Tenant Strategy & Provisioning

- **Bounded context**: `document`. Nenhum outro contexto é dono de dado novo; `metadata` e `identity` não são alterados.
- **Módulos tocados**: `document/api`, `document/impl`, `document/web/internal`, `document/dbupdate` e `bootstrap/src/test`. Nenhuma dependência `impl → impl` nova; `document/api` continua puro (enum/helper/domínio sem JPA, web ou broker).
- **Tenant strategy**: row-level; nenhuma query nova. `requireCompanyId()` → `loadActive(documentId, companyId)` → `requireDocument(companyId, ..., WRITE/READ)` permanece na mesma ordem em criação/restored. Um documento de outro tenant continua 404 uniforme.
- **Tenant provisioning/lifecycle**: inalterados. Nenhum seed, root ou grant é criado por C-06.

## 3. Identity & Access Management (IAM)

- **Autenticação**: JWT Bearer existente; `company_id` continua derivado do token via `CompanyContext`. Nenhum parâmetro de requisição controla tenant.
- **RBAC**: nenhuma permissão nova. `POST /internal/documents/{documentId}/versions` mantém `@HasPermission("DOCUMENT_WRITE")`; `POST /internal/documents/{documentId}/versions/{v}/restore` mantém `@HasPermission("DOCUMENT_VERSION_RESTORE")`; listar/ler continuam `DOCUMENT_READ`. `@TenantScoped` inalterado.
- **`versionKind` não é permissão**: é dado de versão. Qualquer tentativa de usar o parâmetro para elevar escrita é fora de escopo e não altera o `PermissionCatalog`.

## 4. Security, Key Management & Disaster Recovery

- **KMS/BDR**: N/A — nenhuma chave, segredo, backup ou retenção é alterado. `spring.jpa.hibernate.ddl-auto=none` e Flyway permanecem como estão.
- **Validação de entrada**: `versionKind` é enviado como enum Spring; somente `MAJOR` e `MINOR` exatos (maiúsculas) são aceitos. Qualquer outro valor ⇒ **400** com `{message, status}` pelo `@ExceptionHandler(TypeMismatchException.class)` já existente em `GlobalExceptionHandler.java:274-277`. Nenhum `code`, `content` ou `total` é acrescentado; nenhuma linha é escrita.
- **Anti-oracle**: o parâmetro inválido é recusado na conversão, antes do serviço. Não há distinção de resposta entre documento existente/inexistente por causa do `versionKind`.
- **Log**: nenhum valor de cliente é ecoado em log. Mensagens atuais (`doc_action=VERSION/RESTORE`) permanecem; adicionar `kind` ao log é opcional e, se feito, registra apenas o enum, nunca conteúdo.
- **Concorrência**: o retry de `DataIntegrityViolationException` continua recalculando `maxVersionNumber + 1`; o `kind` escolhido deve ser preservado no segundo `save` (INV-C06-06).

## 5. Data Model & Concurrency

### 5.1 ERD (delta único)

```mermaid
erDiagram
    DOCUMENTS ||--o{ DOCUMENT_VERSIONS : "document_id (version_number denso por documento)"
    DOCUMENTS {
        uuid id PK
        uuid company_id "tenant — intacto"
        uuid current_version_id "aponta para a versão corrente"
    }
    DOCUMENT_VERSIONS {
        uuid id PK
        uuid document_id FK
        int version_number "NOT NULL, >= 1, UNIQUE(document_id, version_number) — imutável"
        varchar version_kind "NOVO: NOT NULL, MAJOR|MINOR, DEFAULT MINOR"
        jsonb metadata_json "inalterado"
        int schema_version "inalterado (C-04)"
    }
```

**Nenhuma coluna `major` ou `minor`.** Nenhuma mudança em `UNIQUE(document_id, version_number)`, `idx_document_versions_document_id`, `idx_document_versions_created_at` ou na FK deferrable `documents.current_version_id`.

### 5.2 Migration exata

Arquivo: `backend/document/dbupdate/src/main/resources/db/migration/document/V20261123001__document_version_kind.sql`

```sql
ALTER TABLE document_versions
    ADD COLUMN IF NOT EXISTS version_kind VARCHAR(8) NOT NULL DEFAULT 'MINOR';

ALTER TABLE document_versions
    ADD CONSTRAINT chk_document_versions_version_kind
    CHECK (version_kind IN ('MAJOR', 'MINOR'));
```

- Filas já existentes recebem `MINOR` pelo `DEFAULT`; não há script de backfill separado.
- Migration é aditiva e idempotente por `IF NOT EXISTS` na coluna; a constraint é criada uma vez pela Flyway.
- `AclSnapshotConsistencyIT` passa a afirmar `applied == 39` (D-05), com comentário nomeando `V20261123001`.

### 5.3 Assinaturas congeladas

```java
// document/api — novo enum em arquivo próprio
public enum VersionKind { MINOR, MAJOR }

// document/api — helper puro, uma única regra de rótulo
String VersionLabel.of(List<VersionKind> kindsInVersionOrder);

// document/api — sobrecargas novas; assinaturas antigas permanecem e delegam com MINOR
DocumentVersion createVersion(UUID documentId, InputStream content, String filename,
        String mimeType, String metadataJson, VersionKind versionKind) throws BaseException;
DocumentVersion createMetadataOnlyVersion(UUID documentId, String metadataJson,
        VersionKind versionKind) throws BaseException;
DocumentVersion restore(UUID documentId, int version, VersionKind versionKind) throws BaseException;
```

- Normalização: `versionKind == null` ⇒ `MINOR` no serviço (defesa em profundidade; banco também tem default).
- `DocumentVersion.versionKind` e `VersionResponseDTO.versionKind` usam o enum serializado como `name()`.
- `VersionCreated` **não muda**: continua `record(UUID, int, String, String, long, UUID, Instant)`; `idempotencyKey()` continua `"doc:" + documentId + ":v" + version`.

### 5.4 Contrato HTTP (aditivo)

| Operação | Parâmetro | Obrigatório | Comportamento |
|---|---|---|---|
| `POST /internal/documents/{documentId}/versions` (com `file`) | `versionKind` | não | `MAJOR`/`MINOR`; omitido ⇒ `MINOR`; inválido ⇒ 400 |
| `POST /internal/documents/{documentId}/versions` (metadata-only) | `versionKind` | não | mesma regra; o ramo sem `file` também persiste o `kind` |
| `POST /internal/documents/{documentId}/versions/{v}/restore` | `versionKind` | não | `MAJOR` ⇒ nova versão com `kind=MAJOR`; omitido/inválido conforme acima |

- `Location` continua apontando para o inteiro `/versions/{versionNumber}`.
- `VersionResponseDTO` acrescenta `"versionKind":"MINOR"|"MAJOR"`; `version`, `contentHash`, `sizeBytes`, `mimeType`, `deduped`, `metadataJson`, `metadata`, `createdBy` e `createdAt` mantêm forma e significado.
- `@HasPermission`, `@TenantScoped`, cap de paginação da listagem e `ARCHIVED_IMMUTABLE → 422` permanecem.

### 5.5 Regra de bump e rótulo (verificável)

| Passo | Operação | `kind` gravado | `version_number` | Rótulo derivado |
|---|---|---|---|---|
| 1 | primeira versão | `MINOR` (default) | 1 | `1.0` |
| 2 | criação MINOR | `MINOR` | 2 | `1.1` |
| 3 | criação MINOR | `MINOR` | 3 | `1.2` |
| 4 | criação MINOR | `MINOR` | 4 | `1.3` |
| 5 | criação MINOR explícito | `MINOR` | 5 | `1.4` |
| 6 | criação MAJOR explícito | `MAJOR` | 6 | `2.0` |

Restore segue a mesma tabela: `restore(v, MAJOR)` cria a próxima linha com `kind=MAJOR` e rótulo calculado pelo histórico; **não** reescreve a versão de origem e **não** reutiliza seu número. Exemplo isolado: documento em `1.0…1.3`, `restore(1, MAJOR)` ⇒ linha 5 `MAJOR`, rótulo `2.0`; `restore(1)` sem parâmetro ⇒ linha 6 `MINOR`, rótulo `2.1`.

## 6. Event Model, Integrations & Messaging Isolation

- **Event Registry**: nenhum evento novo. `VersionCreated` é publicado hoje pelos três caminhos e permanece com 7 componentes; nenhum consumidor muda.
- **4-task lifecycle (Producer → Outbox → Broker → Consumer)**: **N/A justificado** — C-06 é escrita local em `document_versions`; outbox/broker pertencem a C-08 e não são introduzidos aqui.
- **Isolamento**: nenhuma mensagem transporta `versionKind`; logo não há novo vetor de vazamento entre tenants.

## 7. Invariants & Property-Based Testing (PBT)

### 7.1 Invariantes de entidade

| ID | Propriedade | Prova |
|---|---|---|
| INV-C06-01 | `version_number` é denso, `>= 1`, imutável e `UNIQUE(document_id, version_number)`; criação/restored/race sempre usam `max + 1` | IT-f + `DocumentVersionKindServiceTest` (retry) |
| INV-C06-02 | Toda linha de `document_versions` tem `version_kind NOT NULL ∈ {MAJOR, MINOR}`; linhas antigas e caminhos sem parâmetro ⇒ `MINOR` | IT-a, IT-e + DDL |
| INV-C06-03 | Rótulo = derivação determinística de D-03; nunca persistido; primeira versão sempre `1.0` | `VersionLabelTest` + IT-b/IT-c/IT-d com literais |
| INV-C06-04 | Não existem colunas `major`/`minor`; nenhuma coluna derivada; UNIQUE e FK inalteradas | IT-f (consulta `information_schema`) + diff |
| INV-C06-05 | `VersionCreated` tem 7 componentes e `idempotencyKey()` usa apenas `documentId` + `version` inteiro | teste unitário de contrato + diff da classe |
| INV-C06-06 | `kind` escolhido sobrevive ao retry por corrida; nenhuma versão recuperada volta a `MINOR` por acidente | `DocumentVersionKindServiceTest` |
| INV-C06-07 | `versionKind` inválido não produz escrita nem muda contagem de versões | IT-g |
| INV-C06-08 | Nenhuma mudança em `requireCompanyId`/`loadActive`/`requireDocument`; cross-tenant continua 404 | diff + ITs existentes |

### 7.2 Invariantes de workflow

- `DRAFT → PUBLICADO → ARCHIVED` e `ARCHIVED_IMMUTABLE` inalterados; `kind` não altera estado do documento.
- Restore sempre cria uma versão nova; nunca atualiza `version_number`, `content_hash`, `storage_key` ou `metadata_json` da versão de origem.
- `contentRepository.incrementRefCount`, `storage.exists` e `typeValidator.validate` continuam na mesma ordem e com os mesmos argumentos; `kind` é apenas um campo da entidade salva.
- Se a conversão de `versionKind` falha, a requisição termina antes de qualquer chamada ao serviço.

### 7.3 Geradores de teste

| Campo | Tipo | Restrição | Objetivo |
|---|---|---|---|
| `versionKind` (HTTP) | String → enum | exatamente `MAJOR` ou `MINOR`; `""`, `major`, `PATCH`, `null` ⇒ 400 | falha de conversão antes da escrita |
| `versionKind` (serviço) | enum/null | `null` ⇒ `MINOR` | default em chamadores diretos |
| `version_number` | int | sequência 1..N sem buraco; N ≤ 8 nas fatias | densidade e identidade |
| `kindsInVersionOrder` | `List<VersionKind>` | tamanho ≥ 1; ordem crescente por `version_number` | rótulos literais de D-03 |

## 8. Functional Requirements & Core Journeys

```mermaid
journey
    title Versionar documento com MAJOR/MINOR
    section Contrato
      Autenticar com DOCUMENT_WRITE: 5: Usuário
      Enviar arquivo/metadado opcionalmente com versionKind: 5: Usuário
    section Serviço
      Normalizar kind omitido para MINOR: 5: Servidor
      Calcular próximo version_number: 5: Servidor
      Persistir kind na nova versão: 5: Servidor
    section Prova
      Derivar rótulo do histórico: 5: Servidor
      Afirmar rótulos 1.4 e 2.0: 5: Teste
```

**User story**: como usuário com permissão de escrita em um documento do meu tenant, quero registrar se uma nova versão é MINOR ou MAJOR, para que o histórico permita derivar rótulos `1.4`/`2.0` sem perder a numeração densa que já uso como identidade.

### 8.1 Requisitos funcionais

| ID | Requisito | Prova obrigatória |
|---|---|---|
| RF-C06-01 | Migration `V20261123001` cria `version_kind VARCHAR(8) NOT NULL DEFAULT 'MINOR'` + CHECK; pino 38 → 39; sem colunas derivadas | IT-a + `AclSnapshotConsistencyIT` |
| RF-C06-02 | `VersionKind` em arquivo próprio; domínio/entidade/mappers/DTO transportam o valor de forma aditiva | `DocumentVersionKindMapperTest` + diff |
| RF-C06-03 | `VersionLabel.of` implementa D-03 com literais `1.0…1.4, 2.0` | `VersionLabelTest` + IT-b/c/d |
| RF-C06-04 | `createVersion` e `createMetadataOnlyVersion` persistem `MINOR` por omissão e `MAJOR` quando pedido, inclusive no retry | `DocumentVersionKindServiceTest` + IT-b/c/e |
| RF-C06-05 | `restore` persiste `MINOR` por omissão e `MAJOR` quando pedido, sem alterar a origem | `DocumentVersionKindServiceTest` + IT-d |
| RF-C06-06 | `version_number` e `VersionCreated` (7 componentes) intactos; densidade e UNIQUE preservadas | IT-f + contrato do evento |
| RF-C06-07 | Parâmetro HTTP opcional nos dois endpoints; inválido ⇒ 400 sem escrita | IT-g |
| RF-C06-08 | Isolamento de tenant, ACL, status e permissões inalterados | ITs existentes + diff |
| RF-C06-09 | `VersionKindIT` novo cobre (a)…(g) em PostgreSQL/Testcontainers com `AbstractIT` | arquivo do IT + relatório Failsafe |
| RF-C06-10 | Gates `DocumentVersionControllerIT` e `ConcurrencyIT` verdes, além de `mvn clean install` | relatórios + log do build |

### 8.2 Requisitos não funcionais

| ID | Requisito |
|---|---|
| RNF-C06-01 | Somente módulos `document/api`, `document/impl`, `document/web/internal`, `document/dbupdate` e ITs em `bootstrap`; sem frontend, lock, audit, permissões, rebaseline/CI ou doc fora do ciclo |
| RNF-C06-02 | Sem Lombok, sem `@Autowired` de campo, construtor injection, getters/setters manuais, enum em arquivo próprio |
| RNF-C06-03 | Unitários JUnit 5 + Mockito + AssertJ sem Spring/H2; IT `extends AbstractIT`, `DatabaseCleaner.reset()`, PostgreSQL 16 |
| RNF-C06-04 | Build com JDK 21 e Docker, `mvn clean install` com 0 falhas/erros/skips |
| RNF-C06-05 | Nenhum evento/outbox/broker novo; nenhum valor de cliente em log; `VersionCreated` continua com 7 componentes |

### 8.3 Casos canônicos de `VersionKindIT`

| Caso | Obrigação de prova | RF | Task |
|---|---|---|---|
| **(a)** | Coluna, CHECK, DEFAULT e linha antiga/sem parâmetro com `MINOR`; INSERT direto com valor inválido falha | RF-01 | BE-01 |
| **(b)** | Quatro criações MINOR ⇒ rótulos `1.0…1.3`; quinto MINOR explícito ⇒ `1.4`; numeração 1..5 | RF-03, RF-04 | BE-02 |
| **(c)** | MAJOR explícito após `1.3` ⇒ próxima versão com `kind=MAJOR`, rótulo `2.0` | RF-03, RF-04 | BE-03 |
| **(d)** | `restore(v)` ⇒ `MINOR`; `restore(v, MAJOR)` ⇒ nova versão `MAJOR` e rótulo seguinte; origem inalterada | RF-05 | BE-04 |
| **(e)** | Default `MINOR` nos três caminhos: upload, metadata-only e restore | RF-02, RF-04, RF-05 | BE-03 + BE-04 |
| **(f)** | Densidade 1..N, UNIQUE intacta, ausência de colunas `major`/`minor`, evento inalterado | RF-01, RF-06 | BE-04 |
| **(g)** | `versionKind` inválido ⇒ 400 `{message,status}`, contagem de versões inalterada | RF-07 | BE-05 |
| **(h)** | Gates de regressão `DocumentVersionControllerIT` e `ConcurrencyIT` verdes | RF-10 | BE-06 |

### 8.4 Matriz de erro

| Situação | HTTP | Corpo | Escrita? |
|---|---|---|---|
| `versionKind` ausente | 201/200 conforme operação | `versionKind:"MINOR"` | sim, `MINOR` |
| `versionKind=MAJOR` | 201 | `versionKind:"MAJOR"` | sim, `MAJOR` |
| `versionKind` inválido | 400 | `{message,status}` | **não** |
| Documento ARCHIVED | 422 | mensagem atual `ARCHIVED_IMMUTABLE` | não |
| Outro tenant / versão inexistente | 404 | uniforme atual | não |

## 9. Test Strategy & Rastreabilidade 1:1

- **Unitário**: `VersionLabelTest` (D-03 com literais, primeiro `MINOR` e primeiro `MAJOR`), `DocumentVersionKindServiceTest` (default `null`, persistência nos 3 caminhos, retry com `MAJOR`, evento 7 componentes) e `DocumentVersionKindMapperTest` (domínio ↔ entidade ↔ DTO). Sem `@SpringBootTest`, H2 ou Lombok.
- **Integração**: `VersionKindIT extends AbstractIT` em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/document/`, MockMvc + `JdbcTemplate`, `DatabaseCleaner.reset()`, PostgreSQL 16/Testcontainers. Casos (a)…(g) com a mesma letra em PLAN e TASKS.
- **Regressão**: `DocumentVersionControllerIT`, `ConcurrencyIT`, `SchemaAlignmentTest` e `AclSnapshotConsistencyIT` (pino 39) verdes. Suíte canônica `mvn clean install` em `backend/` com JDK 21 e Docker.
- **Comando direcionado**: `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -q -Pintegration verify -pl bootstrap -am -Dit.test=VersionKindIT,DocumentVersionControllerIT,ConcurrencyIT -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false`.
- **Não verificado nesta fase**: nenhum teste ou build foi executado; este documento é apenas planejamento. O selo do harness continua ausente (afeta a contraprova, não esta especificação).

## 10. SPEC-GATE e revisão automática da SPEC

### 10.1 SPEC-GATE (skill `sdd-compiler`)

- [x] **ADRs** — D-01…D-05 com "porquê" e proveniência (§1)
- [x] **DDD Modular** — `api` puro, `impl` com JPA/serviço, `web/internal` com DTO/controller, `dbupdate` dono da migration, `bootstrap` só IT (§2/§5)
- [x] **IAM** — JWT, tenant do token, `@HasPermission` existentes listados (§3)
- [x] **ERD** — inclui `company_id` e a coluna nova (§5.1)
- [x] **Event Registry** — vazio de novo; `VersionCreated` congelado em 7 componentes; 4-tasks N/A justificado (§6)
- [x] **Migrations** — `V20261123001` nomeada e justificada contra a prosa antiga (§1/§5.2)
- [x] **Invariantes de entidade/workflow** — INV-C06-01…08 (§7)
- [x] **Test Strategy** — unitário + IT + gates + suíte (§9)
- [x] **Single file** e domínio claro (`document`) — este arquivo
- [x] **Rastreabilidade 1:1** — RF-C06-01…10 + RNF-01…05 + casos (a)…(h) em SPEC → PLAN → TASKS

### 10.2 Scorecard `spec-review` (autoaplicada em 2026-11-19)

| Categoria | Resultado | Evidência / ressalva |
|---|---|---|
| Estrutura da spec | ✅ conforme | Título, escopo inclusivo/exclusivo, módulos, dependências e riscos no PROPOSAL e em §1/§2/§8 aqui |
| Requisitos funcionais | ✅ conforme | 10 RF verificáveis com prova nomeada; BDD 7 preservado (`1.4`/`2.0`) |
| DDD modular | ✅ conforme | Nenhuma dependência `impl → impl`; `api` sem infra; controller sem regra de negócio |
| Segurança | ✅ conforme | JWT/RBAC inalterados; 400 antes da escrita; sem segredo/valor em log |
| Performance | ⬜ N/A justificado | Nenhuma query, agregação ou collection nova em caminho crítico; helper puro sobre lista pequena do histórico |
| Flyway | ✅ conforme | Migration nova no módulo dono, nunca edita aplicada; D-01 registra a divergência de número da prosa antiga |
| Testes | ✅ conforme | Unitário sem Spring; IT em `bootstrap` com `AbstractIT`; gates explícitos |
| Frontend | ⬜ N/A | Fora de escopo por contrato |

**Score**: 100% dos itens aplicáveis; **0 🔴**, **0 🟠**; 2 categorias N/A justificadas (performance, frontend).

## 11. Delta Specs

### Delta: `AGENTS.md`

### MODIFIED
> **Seção alvo**: "Estado atual" / "Migrations" / "Testing"
```
Migrations (39 aplicadas, C-06): última V20261117001 + V20261123001__document_version_kind.sql
(document). version_number permanece denso e imutável; version_kind é gravado por versão,
DEFAULT MINOR, e o rótulo MAJOR.MINOR é derivado do histórico ordenado — nunca colunas major/minor.
VersionKindIT em bootstrap/it/document/ prova bump, restore MAJOR, densidade e default.
```

### Delta: `.agents/rules/db-migration-flyway.md`

### ADDED
> **Inserir após**: convenção `V{YYYYMMDD}{NNN}__desc.sql`
```
Versionamento semântico de documento: a coluna document_versions.version_kind (MAJOR|MINOR,
DEFAULT MINOR) é a única fonte persistida. Rótulos MAJOR.MINOR são derivados; não crie colunas
major/minor nem altere UNIQUE(document_id, version_number) para implementar bump.
```

### Delta: `.agents/rules/backend-integration-tests.md`

### ADDED
> **Inserir após**: lista de ITs por domínio
```
it/document/VersionKindIT — estende AbstractIT; cobre default MINOR, bump MINOR/MAJOR,
restore MAJOR, densidade de version_number e 400 para versionKind inválido.
```

### Resumo do Impacto

| Documento | ADDED | MODIFIED | REMOVED |
|---|---|---|---|
| `AGENTS.md` | 0 | 1 | 0 |
| `.agents/rules/db-migration-flyway.md` | 1 | 0 | 0 |
| `.agents/rules/backend-integration-tests.md` | 1 | 0 | 0 |

> Aplicar somente no `archive`, com `VERIFY.md` aprovado. Nenhum delta é aplicado nesta fase.
