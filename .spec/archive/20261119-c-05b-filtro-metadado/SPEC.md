# Architecture & Software Specification — C-05b: filtro por metadado pesquisável

> **Versão**: v1.0 · **Data**: 2026-11-19 · **Feature ID**: `c-05b-filtro-metadado`
> **Contrato congelado**: ADR-003 (`accepted`, `1de1bc0`) §3.5, §3.6, §3.7, §7.2, §8, §9 e "Resolução da escalação ESC-C05-JANELA".
> **Calendário**: `REBASELINE-2026-11-18.md` — C-05b em **2026-11-19 → 2026-11-20**; este documento não altera datas, escopo, dependências ou esforços.
> **Precondições já entregues**: C-03 (ADR-001/002), C-04 (incluindo RF-12) e C-05a (`V20261117001__create_gin_index_metadata.sql` + `MetadataIndexPlanIT`).

---

## 1. Architecture Decision Records (ADRs)

| ADR | Status | Papel nesta especificação |
|-----|--------|---------------------------|
| ADR-001 — modelo de campo e validação | `accepted` | fornece `searchable`, o shape escalar × array de escalares, `DATE="YYYY-MM-DD"`, `BOOLEAN` JSON e o 406 de **escrita** (que aqui **não** é estendido) |
| ADR-002 — schema versionado e herança | `accepted` | fornece a definição **efetiva** via `DocumentTypeService.findById` → `getFields()` (herdados achatados, filho vencendo, tumbas fora) e `deprecated_at` com `searchable=false` forçado |
| ADR-003 — índice GIN e consumidor | `accepted` | congela os nomes dos parâmetros, os códigos 422, o SQL, as assinaturas de repositório, o anti-oracle e os 12 casos de `MetadataFilterIT` |

**Decisão de escopo (congelada, não reaberta aqui)**: C-05 foi fatiado em C-05a (índice + prova de plano) e C-05b (consumidor + anti-oracle). Este ciclo é **somente C-05b**; `MetadataIndexPlanIT` permanece como prova de C-05a e não é reescrito.

## 2. Domain Context, Tenant Strategy & Provisioning

- **Bounded context principal**: `document`. **Contexto consumido**: `metadata` (somente `metadata-api`: `DocumentTypeService`, `DocumentType`, `MetadataDefinition`, `MetadataFieldType`). **Contexto de apoio**: `security` (handler de exceções) e `bootstrap` (ITs).
- **System type**: monólito modular, API interna versionada (`/internal`), Spring Boot 4.1.1 / Java 21.
- **Tenant strategy**: row-level; `documents.company_id` é o corte load-bearing da query nativa. O `documentTypeId` já é escopado por tenant, logo o corte é **duplo por construção**; `d.company_id = :companyId` é defesa em profundidade contra fixture corrompido (ADR-003 §3.4.4).
- **Tenant provisioning**: inalterado. `requireCompanyId()` continua derivando o tenant do token via `CompanyContext`; nenhum parâmetro de requisição passa a controlar o tenant.
- **Tenant lifecycle**: inalterado. Nenhuma criação, suspensão ou remoção de tenant neste ciclo.

## 3. Identity & Access Management (IAM)

- **Autenticação**: JWT Bearer existente; `company_id` vem do claim, nunca de query/path/body.
- **Protocolo/MFA/Revogação**: inalterados — responsabilidade dos contextos `identity`/`security`, fora deste ciclo.
- **RBAC**: **nenhuma permissão nova**. O método `filter` de `DocumentControllerV1` mantém `@HasPermission("DOCUMENT_READ")`; `searchable` **não** é permissão e não entra no `PermissionCatalog`.
- **Regra de resposta**: `403` continua reservado à negação dentro de escopo já resolvido. Este filtro não nega nó: documento sem READ é **descartado** e responde `200` idêntico a "não casou" (ADR-003 §3.7; régua `security-standard.md` §3.2 item 4).

## 4. Security, Key Management & Disaster Recovery

- **Chaves/KMS**: N/A — nenhuma chave, segredo ou token é criado, lido ou registrado neste ciclo.
- **BDR**: N/A — nenhuma alteração de schema, backup ou retenção; `ddl-auto=none` e Flyway permanecem como estão.
- **Injeção**: query nativa **parametrizada**; `metadataPredicateJson` é vinculado por `setParameter` com `CAST(:metadataPredicate AS jsonb)`. Concatenação de string é proibida (ADR-003 §3.5.3/§6.4).
- **PII/log**: `metadataValue` nunca é ecoado no corpo nem no log. Log de recusa: **uma** linha `WARN` com `code` e `fieldKey`; a chave é schema, não dado (ADR-003 §3.6).
- **Anti-oracle**: recusas de critério ocorrem **antes** de `requireReadableRoot` e `scanProjected`, com corpo sem `content`/`total`. As três causas de "campo não elegível" (chave inexistente, `searchable=false`, deprecado) são indistinguíveis (ADR-003 §3.5.2/§3.7).
- **Fail-closed**: falha/budget/deadline de projeção continua `503` genérico `{message:"ACL projection is unavailable", status:503}`, sem página e sem total parciais (F7).

## 5. Data Model & Concurrency

### 5.1 ERD (sem alteração de tabela/coluna)

```mermaid
erDiagram
    COMPANY ||--o{ DOCUMENTS : "company_id (tenant)"
    DOCUMENTS ||--o{ DOCUMENT_VERSIONS : "current_version_id = id (somente a corrente entra no filtro)"
    DOCUMENTS }o--|| DOCUMENT_TYPE : "document_type_id (escopado por tenant)"
    DOCUMENT_TYPE ||--o{ METADATA_DEFINITION : "definição efetiva (getFields)"
    DOCUMENTS {
        uuid id PK
        uuid company_id "corte de tenant da query nativa"
        uuid document_type_id "obrigatório quando o par de metadado existe"
        uuid current_version_id "join INNER com a versão corrente"
        timestamp deleted_at "IS NULL"
        timestamp created_at "ordem total DESC"
    }
    DOCUMENT_VERSIONS {
        uuid id PK
        jsonb metadata_json "indexado por idx_document_versions_metadata_json"
    }
```

### 5.2 Query nativa congelada (ADR-003 §3.5.4)

```sql
SELECT d.*
  FROM documents d
  JOIN document_versions v ON v.id = d.current_version_id
 WHERE d.company_id = :companyId
   AND d.deleted_at IS NULL
   AND d.document_type_id = :documentTypeId
   AND v.metadata_json @> CAST(:metadataPredicate AS jsonb)
   [AND LOWER(d.title) LIKE :q]
   [AND d.status = :status]
 ORDER BY d.created_at DESC, d.id ASC
```

- Execução: `entityManager.createNativeQuery(sql, DocumentEntity.class)`, `setParameter`, `setFirstResult(offset)`, `setMaxResults(limit)`.
- Versão histórica **nunca** casa: o join é por `d.current_version_id`; documento com `current_version_id IS NULL` não é candidato ao filtro (mas continua na listagem sem filtro, inalterada).
- `q` é vinculado como `"%" + q.trim().toLowerCase() + "%"`, idêntico ao `bind` atual; `status` é `DocumentStatus`; `documentTypeId` é obrigatório neste caminho.
- **Nenhuma** query de metadado é emitida sem `d.company_id`, `d.deleted_at IS NULL` e `d.document_type_id`.

### 5.3 Assinaturas congeladas

```java
List<DocumentEntity> findActiveByCompanyWindowWithMetadata(UUID companyId, String q,
        DocumentStatus status, UUID documentTypeId, String metadataPredicateJson,
        int offset, int limit)

boolean hasActiveByCompanyCandidateBeyondWithMetadata(UUID companyId, String q,
        DocumentStatus status, UUID documentTypeId, String metadataPredicateJson,
        int offset)
```

`hasActive...` DEVE usar a mesma query/window com `limit = 1`; nenhuma segunda SQL divergente é criada.

```java
String resolve(UUID companyId, UUID documentTypeId, String fieldKey, String rawValue)
```

`br.com.fusionlf.ecm.document.impl.filter.MetadataPredicateResolver` — único ponto que lê a allowlist no caminho do filtro.

### 5.4 Migrations

**Nenhuma migration nova neste ciclo.** Precondição: `backend/document/dbupdate/src/main/resources/db/migration/document/V20261117001__create_gin_index_metadata.sql` (C-05a) já aplicada, com `idx_document_versions_metadata_json` e `idx_documents_current_version_id`. C-05b **não edita** migrations aplicadas e não cria `V...` nova.

### 5.5 Concorrência

- `DocumentServiceImpl.filter` mantém `@Transactional(propagation = REQUIRED, readOnly = true, isolation = REPEATABLE_READ)`.
- Nenhum lock pessimista/otimista novo; consistência entre janelas é garantida pela ordem total `createdAt DESC, id ASC` e pelo `consumed` de `scanProjected`.

## 6. Event Model, Integrations & Messaging Isolation

- **Event Registry**: **vazio** — nenhum evento publicado/consumido neste ciclo.
- **Messaging isolation**: N/A (nenhum tópico, fila ou outbox é tocado).
- Não há ciclo Producer → Outbox → Broker → Consumer a mapear; o gate de eventos do PLAN é marcado `N/A justificado` com esta base.

## 7. Invariants & Property-Based Testing (PBT)

### 7.1 Invariantes de entidade/consulta

| ID | Propriedade | Verificação |
|----|-------------|-------------|
| INV-C05B-01 | Toda janela de metadado contém `d.company_id = :companyId`, `deleted_at IS NULL`, `d.document_type_id = :documentTypeId` e `JOIN ... ON v.id = d.current_version_id` | leitura do SQL + caso (j) |
| INV-C05B-02 | O predicado JSONB é **parâmetro** (`CAST(:metadataPredicate AS jsonb)`), nunca concatenação, e o cliente nunca envia JSON | diff + caso (h) |
| INV-C05B-03 | A allowlist é exatamente `DocumentType.getFields()` efetivo filtrado por `searchable == true`; nenhum quarto caminho de leitura | casos (e)/(i) de §7.1 e (i) de §7.2 |
| INV-C05B-04 | Recusa de critério precede qualquer janela e seu corpo não contém `content` nem `total` | casos (a), (b), (h), (i) |
| INV-C05B-05 | `total = |conjunto visível|`; nunca `|candidatos casados|` | caso (l) |
| INV-C05B-06 | Documento sem READ e "nenhum casamento" produzem o **mesmo** `200` | caso (e) |
| INV-C05B-07 | `is_multi` decide a forma do predicado; escalar em campo multi e array em campo não-multi nunca casam | caso (g) |
| INV-C05B-08 | Sem o par de metadado, `findActiveByCompanyWindow` (JPQL) e a resposta são os de hoje | caso (k) |

### 7.2 Invariantes de workflow

- **Fluxo de recusa**: validação de DTO (400) → resolver (404/422) → janela → projeção → página (200) ou `503`. Nenhuma recusa pode ser emitida depois de `scanProjected` começar.
- **Fluxo de sucesso**: allowlist elegível → JSON tipado → janela nativa → `projectDocumentWindow` (READ-or-above; DRAFT só com grant próprio) → `toPage` → `content`/`total`.
- **Estado**: nenhuma transição de estado de documento é alterada; `ARCHIVED`, `DRAFT` e soft-delete seguem as regras atuais.

### 7.3 Geradores de teste (restrições)

| Campo | Tipo | Restrição | Objetivo |
|-------|------|-----------|----------|
| `metadataField` | String | `^[A-Z0-9_]{2,80}$` | recusar 1 caractere, minúscula, hífen e 81 caracteres (400) |
| `metadataValue` | String | `@Size(max=512)` | 512 aceito, 513 recusado (400) |
| `pageable.size` | int | cap em 100 | preservar cap atual |
| `metadataPredicateJson` | String(JSON) | um par chave→valor escalar ou array de escalares | tipagem determinística por `field_type`/`multi` |
| `companyId` | UUID | claim do token (A) + fixture corrompido com `company_id=B` | provar que o predicado de tenant é load-bearing |

## 8. Functional Requirements & Core Journeys

```mermaid
journey
    title Filtrar documentos por metadado pesquisável
    section Contrato
      Autenticar com DOCUMENT_READ: 5: Usuário
      Enviar metadataField + metadataValue + documentTypeId: 5: Usuário
    section Resolução
      Validar par acoplado e formatos: 5: Servidor
      Resolver tipo escopado e allowlist efetiva: 5: Servidor
      Tipar valor e gerar predicado JSONB: 5: Servidor
    section Consulta
      Abrir janela nativa com company_id + ACL corrente: 5: Servidor
      Projetar somente READ-or-above: 5: Servidor
      Devolver content e total do conjunto visível: 5: Usuário
```

**User story**: como usuário com `DOCUMENT_READ` em um tenant, quero filtrar documentos de um tipo por um campo marcado como pesquisável, para encontrar documentos pelo valor do metadado sem ver documentos de outros tenants nem perder a ACL atual.

### 8.1 Contrato HTTP (nomes exatos, ADR-003 §3.5.1)

| Parâmetro | Tipo | Obrigatório | Regra |
|-----------|------|-------------|-------|
| `metadataField` | `String` | condicional | `@Pattern("^[A-Z0-9_]{2,80}$")` |
| `metadataValue` | `String` | condicional | `@Size(max = 512)`; string crua, tipada pelo servidor |
| `documentTypeId` | `UUID` | **obrigatório quando o par existe** | resolve a allowlist; sem o par, comportamento atual |

- Ambos ou nenhum: par incompleto ⇒ **400** (`@AssertTrue` → `MethodArgumentNotValidException` → `handleValidation`).
- Par sem `documentTypeId` ⇒ **400** (mesmo mecanismo). Não é 406 nem 422.
- Sem `q`/`status` nada muda; os três predicados se combinam com `AND`.
- Rota, `@HasPermission("DOCUMENT_READ")`, `@Valid DocumentFilterDTO`, assinatura do controller e cap 100 **inalterados**.

### 8.2 Allowlist e tipagem (ADR-003 §3.5.2/§3.5.3)

1. `DocumentTypeService.findById(documentTypeId)` + confronto `companyId` (o mesmo colapso do `MetadataDocumentTypeValidator`): ausente no tenant **ou** inexistente ⇒ `ObjectNotFoundException("Document type not found: <id>")` ⇒ **404**, corpo byte-idêntico quando o mesmo UUID é usado nos dois cenários.
2. Elegível = campo em `DocumentType.getFields()` com `fieldKey` igual e `searchable == true`. Tumbas já estão fora do efetivo e têm `searchable=false` forçado — dupla garantia, sem predicado novo.
3. Não elegível (chave inexistente × `searchable=false` × deprecado) ⇒ **um único** corpo `422 METADATA_FIELD_NOT_SEARCHABLE`.
4. Conversão: `TEXT` (inclusive `lookup`) string crua; `NUMBER` `new BigDecimal(raw)` (igualdade numérica); `DATE` `LocalDate.parse` ISO estrito; `BOOLEAN` só `true`/`false` minúsculos; `ENUM` string sem validar `options`.
5. `multi=true` ⇒ `{"K":["v"]}`; `multi=false` ⇒ `{"K":"v"}`. `@>` é containment de conjunto: array que contém `v` casa; ordem/duplicatas irrelevantes.
6. Incompatibilidade de tipo ⇒ **422 `METADATA_VALUE_TYPE_MISMATCH`**, corpo sem o valor submetido. Nenhum UUID de `lookup` é validado no filtro; nenhum `options` é consultado.

### 8.3 Erros congelados (ADR-003 §3.6)

| Situação | HTTP | `code` | Corpo |
|---|---|---|---|
| Par incompleto / par sem `documentTypeId` / regex ou tamanho inválidos | 400 | — | `{message, status}` |
| Tipo inexistente ou de outro tenant (com par) | 404 | — | `{message:"Document type not found: <id>", status:404}` — byte-idêntico |
| Campo fora da allowlist | 422 | `METADATA_FIELD_NOT_SEARCHABLE` | `{message:"METADATA_FIELD_NOT_SEARCHABLE", status:422, code:"METADATA_FIELD_NOT_SEARCHABLE"}` |
| Valor incompatível | 422 | `METADATA_VALUE_TYPE_MISMATCH` | `{message:"METADATA_VALUE_TYPE_MISMATCH", status:422, code:"METADATA_VALUE_TYPE_MISMATCH"}` |
| Falha/budget/timeout de projeção | 503 | — | `{message:"ACL projection is unavailable", status:503}` |

- Classes novas em `document/api/.../exception/`: `MetadataFilterFieldNotSearchableException` e `MetadataFilterValueTypeMismatchException`, ambas `extends BaseException(message, HttpStatus.UNPROCESSABLE_ENTITY)` com `CODE` estático.
- `GlobalExceptionHandler.handleBase` ganha os dois ramos `instanceof` que acrescentam `code`, mesmo precedente de `UserInactiveException`. As novas classes **não** implementam `CodedException`, para não duplicar o `code` no ramo genérico já existente; nenhum status ou code novo é inventado.
- `406` **não é usado**; Q-01 não é estendido. `403` não aparece neste caminho.

### 8.4 Anti-oracle (ADR-003 §3.7 + `security-standard.md` §3.2 item 4)

| Corte | Onde | Efeito |
|---|---|---|
| Tenant | `documents.company_id` na query nativa + `documentTypeId` escopado no resolver | documento de outro tenant nunca entra na janela |
| ACL de nó | `projectDocumentWindow` → `acl.documentAncestorsFor` → `resolveInChunks` (inalterados) | sem READ é descartado; DRAFT de terceiro invisível |
| Total | `toPage` | `total = |visíveis|`, nunca casados |
| Recusa | resolver, antes de `requireReadableRoot`/`scanProjected` | corpo sem `content`/`total` |
| Falha | `projectionUnavailable` | `503` genérico, sem parciais |

## 9. Test Strategy & Rastreabilidade 1:1

### 9.1 Estratégia

- **Unitário**: `MetadataPredicateResolverTest` (JUnit 5 + Mockito + AssertJ) cobre allowlist efetiva, 404 uniforme, os cinco `field_type`, `multi`, 422s e ausência de eco do valor. Sem `@SpringBootTest`, sem H2, sem Lombok.
- **Integração**: `MetadataFilterIT extends AbstractIT` em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/`, PostgreSQL 16/Testcontainers, MockMvc, `DatabaseCleaner.reset()` (nunca `deleteAll()`), casos **(a)…(l)** abaixo.
- **Regressão**: `DocumentControllerIT` (inclui o teste D2 `whenFilterOversize_thenClamp100`) e `MetadataIndexPlanIT` permanecem verdes; suíte completa via `mvn clean install` (JDK 21 + Docker). O ADR-003 §7.3 cita `DocumentFilterIT`, mas esse arquivo **não existe** no repo; a prova de não-regressão é feita no arquivo existente, sem criar um IT duplicado.

### 9.2 Casos do ADR-003 §7.2 — matriz de rastreabilidade

| Caso | Obrigação de prova | RF | Entrega no plano | Tarefa |
|---|---|---|---|---|
| **(a)** | par incompleto, par sem `documentTypeId`, regex inválida, 513 chars ⇒ 400 | RF-C05b-02 / IT-a | BE-01 | BE-01 |
| **(b)** | tipo de outro tenant ≡ UUID inexistente ⇒ 404 byte-idêntico (**mesmo UUID**); sem par ⇒ 200 vazio | RF-C05b-03 / IT-b | BE-02 | BE-02 |
| **(c)** | `TEXT "ALVO"` ⇒ `total=1`, documento esperado, página capada | RF-C05b-01 / IT-c | BE-04 | BE-04 |
| **(d)** | documento do tenant B com mesmo valor nunca aparece e não entra no `total` | RF-C05b-06 / IT-d | BE-04 | BE-04 |
| **(e)** | sem READ ⇒ `200`, `content: []`, `total: 0`, byte-idêntico a "nenhum casamento"; nunca 403/404 | RF-C05b-08 / IT-e | BE-04 | BE-04 |
| **(f)** | DRAFT de terceiro continua invisível | RF-C05b-07 / IT-f | BE-04 | BE-04 |
| **(g)** | `{"K":["v"]}` casa array que contém `v`; não casa array sem `v`; escalar em `multi` nunca casa | RF-C05b-05 / IT-g | BE-04 | BE-04 |
| **(h)** | `NUMBER`/`DATE`/`BOOLEAN` válidos casam; inválidos ⇒ 422 sem eco; `ENUM` fora de `options` ⇒ 200 vazio | RF-C05b-05 / IT-h | BE-02 + BE-04 | BE-02 + BE-04 |
| **(i)** | campo deprecado ⇒ mesmo 422; religar `searchable` por JDBC não o reinclui | RF-C05b-04 / IT-i | BE-02 | BE-02 |
| **(j)** | repositório direto com fixture corrompido (B + tipo de A) ⇒ 0 linhas; sem `d.company_id` ⇒ 1 linha | RF-C05b-06 / IT-j | BE-03 | BE-03 |
| **(k)** | sem parâmetros de metadado ⇒ `content`/`total` idênticos ao atual; `DocumentControllerIT` verde | RF-C05b-01 / IT-k | BE-05 | BE-05 |
| **(l)** | 200 casados, 3 visíveis por ACL ⇒ `total=3`, `content` com 3, sem página parcial | RF-C05b-07 / IT-l | BE-04 | BE-04 |

### 9.3 Requisitos (RF/RNF) e sua prova

| ID | Requisito | Prova |
|---|---|---|
| RF-C05b-01 | Rota/permissão/`@Valid`/cap 100 preservados; caminho sem metadado intacto | IT-c, IT-k, `DocumentControllerIT` |
| RF-C05b-02 | `metadataField`/`metadataValue` no DTO/domínio/mapper; pares acoplados e formatos ⇒ 400 | IT-a |
| RF-C05b-03 | `MetadataPredicateResolver` com assinatura congelada; lookup escopado; 404 uniforme | IT-b + `MetadataPredicateResolverTest` |
| RF-C05b-04 | Allowlist efetiva `searchable`; 422 `METADATA_FIELD_NOT_SEARCHABLE`; sem quarto caminho | IT-i + teste unitário |
| RF-C05b-05 | Tipagem no servidor, forma `multi`, sem validação de `options`/lookup; 422 sem eco | IT-g, IT-h + teste unitário |
| RF-C05b-06 | Query nativa parametrizada com as duas assinaturas congeladas e todos os cortes | IT-j + leitura do SQL |
| RF-C05b-07 | Janela irmã escolhida no `filter`; `scanProjected`/`projectDocumentWindow`/`toPage` inalterados; total visível | IT-f, IT-l |
| RF-C05b-08 | Recusas antes da janela e sem `content`/`total`; sem READ ≡ sem casamento; 503 genérico | IT-e + inspeção do handler |
| RNF-C05b-01 | Sem rota/migration nova, sem mudança no caminho sem metadado, sem 406, sem validação de `ENUM`, sem múltiplos pares | diff + IT-k |
| RNF-C05b-02 | Sem Lombok, sem `@Autowired` em campo, construtor injection | varredura de diff |
| RNF-C05b-03 | IT em `bootstrap`, `AbstractIT`, PostgreSQL 16, MockMvc, `DatabaseCleaner.reset()` | arquivo do IT |
| RNF-C05b-04 | Build JDK 21/Docker com 0 falhas; `mvn clean install` | log do build |
| RNF-C05b-05 | Sem valor/PII em log ou corpo; WARN com `code` + `fieldKey` | IT-h + revisão de log |

## 10. SPEC-GATE e revisão automática da SPEC

### 10.1 SPEC-GATE (skill `sdd-compiler`)

- [x] **ADRs** presentes e com o "porquê" (§1)
- [x] **DDD Modular**: `api` (domínio/exceções), `impl` (resolver/repositório/serviço), `web/internal` (DTO/mapper/controller), `security/impl` (handler), `bootstrap` (IT) — sem `impl → impl`
- [x] **IAM**: JWT + `@HasPermission("DOCUMENT_READ")` definidos e inalterados (§3)
- [x] **ERD** incluído com `company_id` (§5.1)
- [x] **Event Registry**: vazio, justificado (§6)
- [x] **Migrations**: nenhuma nova; precondição `V20261117001` nomeada (§5.4)
- [x] **Invariantes de entidade/workflow** (§7)
- [x] **Test Strategy** unitária + integração + suíte (§9)
- [x] **Single file** e domínio claro (`document`) (§0/§2)
- [x] **Rastreabilidade 1:1** dos casos (a)…(l) em SPEC → PLAN → TASKS (§9.2)

### 10.2 Scorecard — skill `spec-review` (autoaplicada em 2026-11-19)

| Categoria | Conformidade (itens aplicáveis) | Status | Evidência / ressalva |
|---|---:|---|---|
| Estrutura da Spec | 100% (9/9) | Conforme | título, overview, inclusão/exclusão, domínio, camadas, dependências, RNF, riscos, data/versão |
| Requisitos Funcionais | 100% (8/8) | Conforme | user story, 12 critérios rastreáveis, regras de negócio, erros e edge cases em §8/§9 |
| DDD Modular | 100% (9/9) | Conforme | `document/impl → metadata/api` apenas; DTO na web; repositório via `EntityManager`; serviço na impl |
| Flyway (checklist legado diz Liquibase) | N/A justificado | N/A | repo usa Flyway SQL (`AGENTS.md`, ADR-003 §8); nenhuma migration nova; `V20261117001` é precondição |
| Frontend (Vue 3) | N/A justificado | N/A | backend-only; nenhum `.vue`, store ou service alterado |
| Testes Backend | 100% (7/7) | Conforme | IT em `bootstrap` (localização real do repo), MockMvc, PostgreSQL 16, `DatabaseCleaner.reset()`, unários com Mockito; cobertura alvo 80%/90% |
| Segurança | 100% (7/7) | Conforme | `@HasPermission`, `@Valid`, query parametrizada, 404/422/200 anti-oracle, sem PII em log |
| Performance | 100% (3/3) | Conforme | coleções pré-dimensionadas em `scanProjected`/`toPage`, mapper manual, sem Streams no caminho crítico |
| Convenções | 100% (6/6) | Conforme | nomes ingleses, `*IT.java`, sem Lombok, sem `@Autowired` de campo, injeção por construtor |

**Média sobre itens aplicáveis: 100%. Itens N/A justificados: 2 categorias (Flyway-legado, Frontend).**

**Bloqueadores: 🔴 0 · 🟠 0.** As quatro divergências do checklist legado foram tratadas como **N/A justificado**, não como gap: (1) Liquibase XML → Flyway SQL; (2) módulo `integration-test/` → `bootstrap/src/test/java`; (3) `ObjectNotFoundException` → **404** (ADR-003 F12), não 400; (4) bean validation → **400** (F12), e o 406 pertence somente à escrita de metadado (ADR-003 §3.6).

**Pontos positivos registrados**: contrato totalmente congelado no ADR; 12 casos com dono de tarefa; nenhuma migration nova; nenhuma permissão nova; anti-oracle com prova de mutação no caso (j).

**Plano de ação do review**: nenhuma correção necessária antes do PLAN; itens N/A ficam registrados para o `archive`, não reabertos neste ciclo.

## 11. Delta Specs

> **Feature ID**: `c-05b-filtro-metadado`
> **SPEC Source**: `.spec/archive/20261119-c-05b-filtro-metadado/SPEC.md`
> **Purpose**: rastrear exatamente o que muda em documentos existentes quando esta feature for arquivada. Nenhum arquivo abaixo é alterado nesta fase.

### Delta: `.agents/rules/backend-integration-tests.md`

### ADDED
```
## Padrão C-05b — filtro por metadado e corte de tenant load-bearing

- `MetadataFilterIT` vive em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/`
  e estende `AbstractIT`. Os casos (a)…(l) do ADR-003 §7.2 são obrigatórios.
- O caso (j) usa fixture corrompido por JDBC (documento de B com `document_type_id` de A) e chama
  `findActiveByCompanyWindowWithMetadata` diretamente: 0 linhas com `d.company_id = :companyId`
  e 1 linha na consulta de controle sem esse predicado. A prova não pode ser feita só por HTTP,
  porque `document_type_id` já é escopado por tenant.
- Recusa de critério é asserting de corpo sem `content`/`total`, antes de qualquer janela.
```
> **Inserir após**: seção "Localização"

### Delta: `.agents/rules/security-standard.md`

### MODIFIED
> **Seção alvo**: `### 3.2 Multi-tenancy (crítico)` — item 4
```
4. **404 anti-oracle é a regra de resposta para ausência de escopo.** Recurso de outro tenant,
   recurso inexistente e recurso sem READ **DEVEM** produzir corpos **byte-idênticos**. `403`
   fica reservado à negação de permissão dentro do escopo já resolvido. Responder `403` para
   "não é seu" é **falha bloqueante**. Instância concreta (C-05b): o filtro por metadado recusa
   critério inválido com 400/404/422 **antes** da janela e sem `content`/`total`; documento sem
   READ e "nenhum casamento" devolvem o mesmo `200` (`content: []`, `total: 0`), nunca 403/404.
```

### Delta: `AGENTS.md`

### MODIFIED
> **Seção alvo**: `## Repo Layout — Monólito Modular (Bounded Contexts)` — bullet "Estado atual"
```
... ITs: 112 no total (110 bootstrap ... + 1 metadata/web/internal + 1 MetadataFilterIT de C-05b);
consumidor do GIN em GET /internal/documents/filter com metadataField/metadataValue,
allowlist efetiva searchable e anti-oracle (ADR-003 §3.5/§3.6/§3.7).
```

## Resumo do Impacto

| Documento | ADDED | MODIFIED | REMOVED |
|-----------|------:|---------:|--------:|
| `.agents/rules/backend-integration-tests.md` | 1 seção | 0 | 0 |
| `.agents/rules/security-standard.md` | 0 | 1 item | 0 |
| `AGENTS.md` | 0 | 1 bullet | 0 |
