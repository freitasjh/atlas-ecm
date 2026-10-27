# ADR-003 — Índice GIN do metadado e consumidor do filtro (C-05)

> Unidade de decisão: 1 ADR = 1 branch = 1 PR (merge humano).
> **Aviso de realidade deste repositório**: `git remote -v` é **vazio** nesta rodada — não há
> remote, logo push, PR e URL de compare **não são operáveis**. A coluna `branch` do
> `ADR-INDEX.md` registra o nome **planejado**; **nenhuma linha do ledger afirma que a branch
> existe**. O rito volta a valer quando houver remote.

- **Decisão**: o índice é **GIN `jsonb_path_ops` em `document_versions.metadata_json`**
  (`idx_document_versions_metadata_json`), cobrindo **todas** as versões; "versão corrente" é
  resolvida **na consulta** por `documents.current_version_id = document_versions.id`, e este ADR
  **cria** `idx_documents_current_version_id` (hoje inexistente) porque sem ele o plano
  GIN-primeiro — o único que exercita o índice — é impossível. O corte de tenant é **join
  obrigatório** em `documents.company_id` (sem duplicar `company_id`, sem `search_path`). O
  consumidor é **um filtro mínimo `chave=valor`** em `GET /internal/documents/filter` com
  `documentTypeId` **obrigatório**, allowlist derivada da **definição efetiva** do ADR-002, recusa
  **422** para campo fora da allowlist e **422** para valor de tipo errado, e o corte de ACL no
  **mesmo caminho de hoje** (`projectDocumentWindow`), com `200` idêntico ao "não casou" para
  documento sem READ.
- **Motivo**: hoje não existe índice, nem consumidor, nem prova de nada: `metadata_json` é JSONB
  em `document_versions` (F1), `grep` por `metadataJson` nos repositórios de documento ⇒ **0**
  (F6), o filtro só tem `q/status/documentTypeId` (F8) e JPQL não tem `@>` (F4). Sem este ADR,
  RF-10/RF-11 ficam sem prova e o critério C-05 do roadmap ("`EXPLAIN` afirma uso do índice")
  vira prosa.
- **Alternativas descartadas**: coluna derivada `documents.current_metadata_json` (C1-ii),
  índice por campo pesquisável (C1-iii), `jsonb_ops` (C2), duplicar `company_id` em
  `document_versions` (C3-ii), `search_path` como fronteira (C3-iii), adiar para C-13 (C4-ii),
  emendar o critério sem consumidor (C4-iii), `MetadataControllerIT` novo mantendo o mock
  (Q-02-iii). Uma linha de motivo cada em **§5**; base no `RESEARCH.md` §4.
- **depende-de**: **ADR-001** (`accepted`, `2ba6ec7`) e **ADR-002** (`accepted`, `9e9a24f`) —
  direção, o que cada um congela e o que é consumido aqui em **§4**.
- **Interface congelada**: **§3** (DDL dos dois índices, semântica de versão corrente, classe de
  operadores, corte de tenant, contrato do filtro com nomes exatos de parâmetro, tabela de
  conversão de valor, SQL congelado, assinaturas de repositório e shape de erro).
- **Fora desta decisão**: **§10** (A\* — modelo de campo/validação; B\* — schema versionado e
  herança; busca full-text, facetas, múltiplos critérios, busca em versão histórica, UI).
- **Status**: `accepted` (merge local em 2026-10-27, commit 1de1bc0)

---

## 1. Contexto e evidência verificada

Fatos conferidos por leitura direta do repositório em **2026-10-27** (independente de o
`RESEARCH.md` já os citar — aqui são a base literal da decisão):

| # | Fato | Onde |
|---|---|---|
| F1 | `document_versions` = `id, document_id, version_number, content_hash, size_bytes, mime_type, storage_key, metadata_json, created_by, created_at, updated_at` + `UNIQUE (document_id, version_number)`; `metadata_json` é `JSONB NOT NULL DEFAULT '{}'`; a tabela **não tem `company_id`** | `backend/document/dbupdate/src/main/resources/db/migration/document/V20260910003__create_document.sql:49-62` (`metadata_json` em `:57`) |
| F2 | `documents` = `id, company_id NOT NULL, document_type_id (nullable, ON DELETE RESTRICT), title, description, status, current_version_id, deleted_at, created_by, created_at, updated_at` | `V20260910003__create_document.sql:25-37` (`current_version_id` em `:33`, `document_type_id` em `:28`) |
| F3 | Índices de `documents`: `company_id`, `(company_id,status)`, `document_type_id`, `deleted_at`, `created_at` — **não existe** índice em `current_version_id`; `document_versions` tem só `document_id` e `created_at` | `V20260910003__create_document.sql:40-44,64-65` |
| F4 | `metadata_json` é mapeado como `String` + `@JdbcTypeCode(SqlTypes.JSON)` — **JPQL não tem operador JSONB**; filtro por metadado exige query nativa | `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/entity/DocumentVersionEntity.java:38-39` |
| F5 | O filtro roda por **janelas** sobre JPQL em `documents`, com ordem total `createdAt DESC, id ASC`, e cada janela é uma `IN` list de no máximo 100 ids | `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/repository/DocumentRepository.java:48-70,75-78`; `DocumentServiceImpl.java:91-94,599-660` |
| F6 | O corte de ACL acontece **na projeção da janela**, não no repositório: `READ`-or-above sobrevive, `DRAFT` só com grant próprio, e o total é o **visível** | `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/DocumentServiceImpl.java:559-590` (`resolveInChunks` em `:692`) |
| F7 | Falha de projeção (orçamento de 10 janelas/1.000 candidatos, deadline, query ruim) responde **503 genérico**, sem página e sem total parciais | `DocumentServiceImpl.java:688-690`; `:626-646` |
| F8 | `GET /internal/documents/filter` exige `DOCUMENT_READ`; `DocumentFilterDTO`/`DocumentFilter` têm **só** `q`, `status`, `documentTypeId`; `size` é capado em 100 | `backend/document/web/internal/src/main/java/br/com/fusionlf/ecm/document/web/internal/controller/DocumentControllerV1.java:108-121,290-293`; `.../dto/DocumentFilterDTO.java:8-11`; `backend/document/api/.../domain/DocumentFilter.java:7-9` |
| F9 | Nenhuma query toca `metadataJson` hoje (`grep -rn metadataJson document/impl/.../repository/` ⇒ **0**) | `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/repository/` |
| F10 | GIN sobre JSONB já é padrão da casa (2 índices, ambos em `company`) | `backend/company/dbupdate/src/main/resources/db/migration/company/V20260903001__create_company.sql:39-40` |
| F11 | A definição efetiva é lida por **um** caminho: `DocumentTypeService.findById` → `attachFields` → `findEffectiveByType`; `loadScoped` escopa por `company_id` e ausência ⇒ `ObjectNotFoundException` | `backend/metadata/impl/.../service/DocumentTypeServiceImpl.java:148-159,288-306`; ADR-002 §3.4.5 |
| F12 | `handleBase` devolve `{message,status}` e só acrescenta `code` para exceções **conhecidas**; `ObjectNotFoundException` ⇒ **404**; bean validation ⇒ **400** | `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/web/advice/GlobalExceptionHandler.java:202-205,224-231,326-337` |
| F13 | `MetadataControllerIT` **não existe**; o IT de tipo é **mock-only** (`@MockitoBean DocumentTypeService`) e é o **único** arquivo de `it/metadata/` | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/DocumentTypeControllerIT.java:46` |
| F14 | `SchemaAlignmentTest` compara **coluna** de entidade × coluna de migration; ele **não** olha índice (o único padrão de índice no arquivo é o pino de `folders`) ⇒ nenhum gate estático prova que um índice existe | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/schema/SchemaAlignmentTest.java:66-87,271,574-575` |
| F15 | `classpath:db/migration/metadata` **e** `classpath:db/migration/document` já estão nas locations; `ddl-auto=none` | `backend/bootstrap/src/main/resources/application.properties:2-5` |
| F16 | As migrations do ADR-001 (`V20261029001`) e do ADR-002 (`V20261111001`, `V20261111002`) **ainda não existem** no disco — C-05 depende das colunas de C-03 (`searchable`) e da definição efetiva de C-04 | `ls backend/metadata/dbupdate/.../metadata/` ⇒ só `V20260910002`; `ls backend/document/dbupdate/.../document/` ⇒ última `V20261014004` |
| F17 | O roadmap nomeia o IT como `it/metadata/MetadataIndexPlanIT` e exige "uso do índice via `EXPLAIN` **e** ausência do campo fora do filtro em campo não pesquisável" | `.spec/prd/atlas-ecm-beta/PRD.md:399-400` |
| F18 | A régua de segurança exige corpo **byte-idêntico** para "outro tenant" × "inexistente" × "sem READ", e `403` só dentro do escopo já resolvido | `.agents/rules/security-standard.md` §3.2 item 4 |
| F19 | `document/impl` **já** depende de `metadata-api` e **já** lê a definição por `DocumentTypeService.findById`, convertendo "tipo de outro tenant" e "tipo inexistente" no **mesmo** `ObjectNotFoundException("Document type not found: <id>")` — é o precedente literal do 404 uniforme que §3.5.1/§3.6 congelam | `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/adapter/MetadataDocumentTypeValidator.java:8,34-42`; `backend/document/impl/pom.xml:55` |

---

## 2. Decisão

| # | Pergunta | Decisão (congelada) |
|---|---|---|
| C1 | Coluna alvo do GIN | `document_versions.metadata_json`, **todas** as versões; "corrente" por join em `documents.current_version_id` (§3.1/§3.2). **Sem** coluna derivada em `documents` (C1-ii recusada em §5). |
| C1-a | `idx_documents_current_version_id` | **Criado por este ADR** (§3.1). Motivo: o plano GIN-primeiro resolve cada hit com uma probe em `documents.current_version_id`; sem índice, essa probe é seq scan de `documents` e o planner **não** escolhe o GIN — RF-10 ficaria sem plano para provar. O outro lado do join (`document_versions.id`) já é PK. |
| C1-b | "Versão corrente" | O filtro enxerga **somente** `d.current_version_id`. Documento cuja versão corrente não casa **não** aparece, mesmo que uma versão antiga casasse. Documento sem versão corrente (`current_version_id IS NULL`) **não** é candidato (INNER JOIN) — e continua aparecendo na listagem sem filtro, que não muda (§3.2). |
| C2 | Classe de operadores | `jsonb_path_ops`. Suporta `@>`/`@?`/`@@` e **não** suporta `?`, `?|`, `?&` (existência de chave). É menor e mais específico — e o único predicado do produto é `chave=valor` (§3.3). |
| C3 | Corte de tenant | **Join obrigatório** em `documents.company_id` (e `deleted_at IS NULL`). **Não** duplicar `company_id` em `document_versions`; **nunca** tratar `search_path` como fronteira. O `document_type_id` já é escopado por tenant ⇒ o corte é **duplo** por construção, e a prova do predicado de empresa é feita onde ele é load-bearing (§3.4/§7). |
| C4 (Q-03) | Consumidor do índice | **Filtro mínimo `chave=valor` nesta onda** (C4-i): dois parâmetros opcionais e acoplados em `GET /internal/documents/filter`, `documentTypeId` obrigatório quando o par existe, allowlist = campos `searchable` da **definição efetiva** (§3.5). Um par por requisição; sem `AND` de múltiplos critérios. |
| C4-a | Recusa de campo não pesquisável | **422 `METADATA_FIELD_NOT_SEARCHABLE`**, **um** corpo para três causas indistinguíveis (chave inexistente, campo `searchable=false`, campo deprecado). **Não** estende o 406 de Q-01 (§3.7). |
| C4-b | Recusa de valor de tipo errado | **422 `METADATA_VALUE_TYPE_MISMATCH`**, corpo sem eco do valor submetido (§3.7). |
| C4-c | Tipo fora do escopo | **404** com corpo **byte-idêntico** ao de tipo inexistente, pelo `ObjectNotFoundException` de `loadScoped` (F11/F12) — mesmo precedente do lookup do ADR-001 §3.4. O lookup escopado só acontece quando o par de metadado está presente; **sem** o par, `documentTypeId` preserva o comportamento atual. |
| Q-02 | IT mock-only × critério | **Reescrever `DocumentTypeControllerIT` para banco real** (Q-02-i) **e** corrigir a **citação** do critério de C-04 (`MetadataControllerIT` → `DocumentTypeControllerIT`), emenda de citação feita pelo dono do roadmap, **não** de escopo. Consequência no ledger em §7.3. |
| Q-03 (agenda) | Cabe em C-05? | **Não.** Executado como especificado, C-05 excede a janela: **é 4u contra 2 dias úteis ⇒ excede em 2 dias úteis; decisão humana necessária** (§9). Este ADR **não** inventa data. |

---

## 3. Interface congelada

Alterar qualquer item abaixo é **nova decisão** (novo ADR), não ajuste de implementação.

### 3.1 DDL dos índices (módulo `document`)

| Objeto | DDL congelado | Papel |
|---|---|---|
| GIN do metadado | `CREATE INDEX IF NOT EXISTS idx_document_versions_metadata_json ON document_versions USING GIN (metadata_json jsonb_path_ops);` | fonte de candidatos por `chave=valor` |
| Ponteiro corrente | `CREATE INDEX IF NOT EXISTS idx_documents_current_version_id ON documents (current_version_id);` | resolve cada hit do GIN para o documento dono **sem** seq scan |

Regras congeladas:

1. **Nome do índice é o contrato.** `MetadataIndexPlanIT` afirma o **nome**, não "algum índice"
   (§7). Renomear exige ADR novo porque o teste e o critério C-05 citam o nome.
2. **Nenhum índice é composto com `company_id`**: sem `btree_gin` (extensão opcional) não existe
   classe GIN para escalar ao lado de `jsonb` — a coluna sozinha não entregaria o ganho prometido
   (`gin.html` §65.4.2/Table 65.3, `RESEARCH` C3-ii).
3. **`idx_documents_current_version_id` não é opcional**: a FK `fk_documents_current_version` é
   `DEFERRABLE INITIALLY DEFERRED` (`V20260910003:68-71`) e **não** cria índice no lado
   referenciante. Sem ele o plano GIN-primeiro paga um seq scan de `documents` por hit.
4. **Partição/índice parcial recusados**: um índice parcial exigiria que a consulta **provasse**
   o predicado do índice (o planner não deriva `metadata_json <> '{}'` de `@>`); isso obrigaria a
   duplicar o predicado em toda query, sem ganho — ver §5.
5. **`CREATE INDEX` comum, não `CONCURRENTLY`**: Flyway roda cada migration em transação e
   `CONCURRENTLY` não pode rodar dentro de bloco de transação; mudar isso alteraria a configuração
   global do Flyway. Volume da onda 1 não justifica. **Gatilho declarado**: quando
   `document_versions` passar de ~1M linhas, a criação passa a ser passo operacional documentado
   (`CONCURRENTLY` fora do Flyway) — decisão nova, não ajuste.
6. **Nenhum backfill, nenhum `UPDATE`**: índice nasce do estado existente. `metadata_json` das
   versões existentes **não** é tocado (PRD §6 decisão 2 / §7).

### 3.2 Semântica de "versão corrente" (congelada)

- O índice cobre **todas** as versões. A restrição à corrente é **da consulta**:
  `JOIN document_versions v ON v.id = d.current_version_id`.
- Consequências declaradas:
  1. Versão histórica **nunca** entra no resultado do filtro, mesmo que case o predicado.
  2. O custo do índice cresce com **versões**, não com documentos. Versões são append-only (F1)
     ⇒ não há churn de índice; o custo é o de **inserção** de versão.
  3. Documento com `current_version_id IS NULL` não é candidato ao filtro (não tem metadado
     corrente a casar). A listagem sem filtro mantém o comportamento de hoje.
- Buscar em qualquer versão é **decisão nova** (§10), não parâmetro deste filtro.

### 3.3 Classe de operadores — `jsonb_path_ops` (C2)

O predicado do produto é **containment** `@>`, que **as duas** classes suportam. A escolha é por
tamanho e especificidade.

| Fonte | Texto que sustenta a decisão |
|---|---|
| https://www.postgresql.org/docs/current/datatype-json.html (§8.14.4) | "the `jsonb_path_ops` operator class supports only queries with the `@>`, `@?` and `@@` operators"; "A `jsonb_path_ops` index is usually much smaller than a `jsonb_ops` index over the same data, and the specificity of searches is better, particularly with queries that use the `@>` operator"; `jsonb_ops` "creates independent index items for each key and value", `jsonb_path_ops` "creates index items only for each value" |
| https://www.postgresql.org/docs/current/gin.html (Table 65.3) | `jsonb_ops` indexa `@>`, `@?`, `@@`, `?`, `?\|`, `?&`; `jsonb_path_ops` só `@>`, `@?`, `@@` |
| https://www.postgresql.org/docs/current/datatype-json.html (§8.14.4) | limitação adicional: `jsonb_path_ops` "produces no index entries for JSON structures not containing any values, such as `{\"a\": {}}`. If a search for documents containing such a structure is requested, it will require a full-index scan" |

**O que o produto perde**: (a) filtro por **existência de chave** (`?`, `?|`, `?&`) com suporte de
índice; (b) indexação de estruturas vazias (objeto/array sem valor escalar).

**Por que não importa aqui**: (a) a pergunta "o tipo tem o campo X?" é respondida pela **definição**
(F11), nunca por sondagem em `metadata_json` — sondar o dado para descobrir o schema seria, além de
errado, um oráculo de existência de documento; (b) o shape do valor é fechado pelo ADR-001 §3.3:
escalar ou **array de escalares**, `null` equivale a chave ausente — logo não existe estrutura vazia
sem valor em dado válido; (c) `@?`/`@@` continuam indexados, então um predicado JSONPath futuro não
exige troca de classe.

### 3.4 Corte por tenant sem `company_id` na coluna indexada (C3)

| Opção | Decisão |
|---|---|
| **Join obrigatório** com `documents` (`company_id = :companyId AND deleted_at IS NULL`) | **escolhida** |
| Duplicar `company_id` em `document_versions` (C3-ii) | **recusada**: backfill de tabela grande, FK composta exigindo `UNIQUE (id, company_id)` em `documents`, mais um ponto de divergência em toda escrita — e a coluna sozinha **não** entra em GIN sem `btree_gin` |
| `search_path` como fronteira (C3-iii) | **recusada**: hoje há **um** schema; `search_path` é resolução de nome, não predicado de segurança (`ddl-schemas.html` §5.10.3) |

Regras congeladas:

1. O predicado de tenant é `d.company_id = :companyId`, **na mesma consulta** do predicado JSONB —
   nunca uma filtragem posterior em memória.
2. `documents.deleted_at IS NULL` acompanha o corte (documento soft-deleted não é candidato).
3. `d.document_type_id = :documentTypeId` também acompanha — e **já é escopado por tenant** (tipo
   pertence a um tenant). Logo o corte é **duplo por construção**; o predicado de empresa é
   **defesa em profundidade** contra dado corrompido, não a única barreira.
4. Por consequência, o IT **não** prova o predicado de empresa com dois tenants "normais": com
   `document_type_id` de A no filtro, nenhum documento de B casaria de todo modo. A prova é feita
   **no repositório**, com fixture corrompido por JDBC (documento de B com `document_type_id` de
   A — vínculo que a API não cria): com o predicado ⇒ **0 linhas**; removido o predicado ⇒ **1
   linha** e o caso fica vermelho (§7, `MetadataFilterIT` (j)).
5. **Proibido**: emitir a consulta do filtro por metadado sem `documents.company_id`; criar índice
   "por tenant"; ler `document_versions` diretamente pelo id de documento vindo do cliente.

### 3.5 Contrato do filtro (C4) — nomes exatos

Rota existente, **sem rota nova**: `GET /internal/documents/filter` · `@HasPermission("DOCUMENT_READ")`
· `@Valid DocumentFilterDTO` · `Page` capada em 100.

#### 3.5.1 Parâmetros novos

| Parâmetro | Tipo | Obrigatório | Regra |
|---|---|---|---|
| `metadataField` | `String` | condicional | `@Pattern("^[A-Z0-9_]{2,80}$")` — a mesma normalização de `FieldKey` |
| `metadataValue` | `String` | condicional | `@Size(max = 512)`; **string crua**, tipada pelo servidor |
| `documentTypeId` | `UUID` | **obrigatório quando o par existe** | resolve a allowlist |

- **Ambos ou nenhum**: um par incompleto é **400** (`@AssertTrue` no DTO →
  `MethodArgumentNotValidException` → `handleValidation`, F12). Não é 406 nem 422.
- **`documentTypeId` ausente com o par presente** ⇒ **400** (mesmo mecanismo). Motivo: sem o tipo
  não existe allowlist, e "procurar em todos os tipos" exigiria uma varredura de definições por
  documento — custo e superfície desproporcionais a esta onda.
- **Sem o par**, `documentTypeId` mantém **exatamente** o comportamento de hoje (predicado em
  `documents`, `200` vazio se não casar) — nenhuma regressão, nenhum lookup de tipo.
- **Sem `q`/`status`** nada muda; os três se combinam com `AND`.

#### 3.5.2 Allowlist — a definição **efetiva** (ADR-002), não a linha própria

1. O servidor resolve o tipo **escopado**: `DocumentTypeService.findById(documentTypeId)` (F11).
   Ausência no tenant ⇒ `ObjectNotFoundException` ⇒ **404** (F12), corpo idêntico ao de tipo
   inexistente. **Nenhuma dependência nova** e nenhum caminho novo de leitura: é o mesmo par
   import + serviço que o validador de metadado já usa (F19), inclusive no colapso
   "outro tenant ≡ inexistente" no mesmo `ObjectNotFoundException`.
2. A allowlist é `DocumentType.getFields()` — a lista **efetiva** do ADR-002 §3.4.5 (herdados
   achatados, filho vencendo, **tumbas fora**). **Nenhum** quarto caminho de leitura de definição é
   criado (proibição 10 do ADR-002 §6).
3. Critério de elegibilidade: existe campo com `fieldKey` igual **e** `searchable == true`. Campo
   deprecado já vem fora do efetivo **e** tem `searchable=false` forçado pelo ADR-002 §3.5.1 —
   dupla garantia, sem predicado novo.
4. **Não elegível** (chave inexistente × `searchable=false` × deprecado) ⇒ **um único** corpo
   `422 METADATA_FIELD_NOT_SEARCHABLE`. As três causas **não** são distinguidas: distinguir seria
   publicar o schema para quem só tem `DOCUMENT_READ`.

#### 3.5.3 Tipagem do valor (servidor) e shape do predicado

O cliente **nunca** envia JSON: ele envia `metadataValue` como texto e o servidor monta o objeto
de containment. Predicado = `metadata_json @> CAST(:metadataPredicate AS jsonb)`, com o JSON
serializado por Jackson e **vinculado como parâmetro** — jamais concatenado (régua §3.1.6).

| `field_type` | `is_multi=false` | `is_multi=true` | Conversão | Recusa |
|---|---|---|---|---|
| `TEXT` (inclusive **lookup**) | `{"K":"v"}` | `{"K":["v"]}` | string como veio, sem normalização | — |
| `NUMBER` | `{"K":123.45}` | `{"K":[123.45]}` | `new BigDecimal(raw)`; igualdade **numérica** (`1.0` casa `1`) | 422 `METADATA_VALUE_TYPE_MISMATCH` |
| `DATE` | `{"K":"2026-11-17"}` | array | `LocalDate.parse` ISO estrito `yyyy-MM-dd` | 422 idem |
| `BOOLEAN` | `{"K":true}` | array | só `true`/`false` minúsculos (sem `1`/`0`/`TRUE`) | 422 idem |
| `ENUM` | `{"K":"v"}` | array | string; **sem** validação de pertinência a `options` (ADR-001 §7.3 — `options` é opaco) | — (não casa ⇒ `200` vazio) |

Regras congeladas:

1. **Campo `lookup` não valida UUID no filtro**: o valor é `TEXT`; validar o alvo seria uma
   checagem de existência no read — oráculo novo, proibido nesta onda.
2. **`is_multi` decide a forma** do predicado (nunca as duas). Escalar em campo multi ⇒ nunca
   casa; é o preço de não haver coerção (ADR-001 §3.3) e está declarado.
3. **`@>` é semântica de conjunto**: `{"K":["v"]}` casa qualquer array que **contenha** `v`;
   ordem e duplicatas não significam nada — consequência já declarada no ADR-001 §3.3.
4. Um critério por requisição. Múltiplos pares (`AND`) é decisão nova (§10), e o índice já a
   suporta.

#### 3.5.4 SQL congelado e integração com as janelas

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

- **Query nativa parametrizada** (`entityManager.createNativeQuery(sql, DocumentEntity.class)`),
  paginação por `setFirstResult`/`setMaxResults`; `ORDER BY` idêntico ao de F5 para preservar a
  ordem total entre janelas.
- O caminho **sem** metadado continua JPQL e **não é tocado** (F5). O metadado entra por uma
  janela irmã — nunca reescrevendo a consulta existente.
- Assinaturas congeladas em `DocumentRepository`:
  - `List<DocumentEntity> findActiveByCompanyWindowWithMetadata(UUID companyId, String q, DocumentStatus status, UUID documentTypeId, String metadataPredicateJson, int offset, int limit)`
  - `boolean hasActiveByCompanyCandidateBeyondWithMetadata(UUID companyId, String q, DocumentStatus status, UUID documentTypeId, String metadataPredicateJson, int offset)`
- A janela é um `CandidateWindow` novo (`CompanyDocumentMetadataWindow`) escolhido em
  `DocumentServiceImpl.filter` quando o par está presente; **`scanProjected`,
  `projectDocumentWindow` e o orçamento de F5/F7 não mudam uma linha**.
- Domínio/DTL: `DocumentFilter` e `DocumentFilterDTO` ganham `metadataField`/`metadataValue`
  (`String`); o mapper copia. Resolvedor: `br.com.fusionlf.ecm.document.impl.filter.MetadataPredicateResolver`
  com `String resolve(UUID companyId, UUID documentTypeId, String fieldKey, String rawValue)` —
  devolve o JSON já tipado ou lança as duas exceções de §3.7. **Único** ponto que lê allowlist no
  caminho do filtro.

### 3.6 Erros (códigos congelados)

| Situação | HTTP | `code` | Corpo |
|---|---|---|---|
| `metadataField` sem `metadataValue` (ou vice-versa) | `400` | — | `{message, status}` de F12 |
| Par de metadado sem `documentTypeId` | `400` | — | idem |
| `metadataField` fora de `^[A-Z0-9_]{2,80}$` / `metadataValue` > 512 | `400` | — | idem |
| `documentTypeId` inexistente **ou de outro tenant** | `404` | — | `{message:"Document type not found: <id>", status:404}` — **byte-idêntico** nos dois casos |
| Campo fora da allowlist | `422` | `METADATA_FIELD_NOT_SEARCHABLE` | `{message:"METADATA_FIELD_NOT_SEARCHABLE", status:422, code:"METADATA_FIELD_NOT_SEARCHABLE"}` |
| Valor incompatível com `field_type` | `422` | `METADATA_VALUE_TYPE_MISMATCH` | `{message:"METADATA_VALUE_TYPE_MISMATCH", status:422, code:"METADATA_VALUE_TYPE_MISMATCH"}` |
| Falha/budget/timeout de projeção | `503` | — | `{message:"ACL projection is unavailable", status:503}` (F7, inalterado) |

- Classes novas (em `backend/document/api/src/main/java/br/com/fusionlf/ecm/document/api/exception/`):
  `MetadataFilterFieldNotSearchableException`, `MetadataFilterValueTypeMismatchException` — ambas
  `extends BaseException(message, HttpStatus.UNPROCESSABLE_ENTITY)` com `CODE` estático;
  `handleBase` (F12) ganha os dois ramos `instanceof` que acrescentam `code`, mesmo precedente de
  `UserInactiveException`.
- **`406` não é usado aqui e Q-01 não é estendido.** O 406 do PRD §16 é a resposta de
  **validação de metadado no write do documento**; um critério de **consulta** inválido é erro
  semântico de pedido, a mesma família de `MetadataSchemaException` e `AclSemanticException`
  (422). Estender o 406 exigiria veredito do owner — este ADR **declara** a distinção em vez de
  absorvê-la.
- **Sem eco de valor**: nem `metadataValue`, nem PII, no corpo e no log. Log de recusa: uma linha
  `WARN` com `code` e `fieldKey` (a chave é schema, não dado).

### 3.7 Anti-oráculo (§3.2.4 da régua) — onde cada corte acontece

| Corte | Onde | Efeito |
|---|---|---|
| **Tenant** | `documents.company_id` na consulta nativa (§3.5.4) **+** `document_type_id` (já escopado) | documento de outro tenant jamais entra na janela de candidatos |
| **ACL de nó** | **o mesmo caminho de hoje**: `projectDocumentWindow` → `acl.documentAncestorsFor` → `resolveInChunks` → sobrevive só `READ`-or-above (F6) | documento sem READ é **descartado**, não recusado |
| **DRAFT** | idem (F6) | `DRAFT` de terceiro continua invisível |
| **Total** | `toPage` (F5) | `total` = tamanho do conjunto **visível**; nunca soma de casados |
| **Recusas de critério** | `MetadataPredicateResolver`, **antes** de qualquer janela | corpo **sem** `content`/`total`: a recusa não pode codificar existência nem quantidade de documento |
| **Falha** | `projectionUnavailable` (F7) | `503` genérico, sem página/total parciais |

Corpo uniforme congelado: documento **sem READ** e "nenhum documento casou" produzem **o mesmo**
`200` (`content: []`, `total: 0`) — nunca `403`, nunca `404`. `403` continua reservado a negação
**dentro** do escopo resolvido (régua §3.2 item 4), e este filtro não tem escopo de nó a negar.

---

## 4. `depende-de` — direção declarada

| ADR | Relação | O que fica congelado pela dependência e é consumido aqui |
|---|---|---|
| **ADR-001** (`accepted`, `2ba6ec7`) | **este depende daquele** | a coluna **`searchable`** (`BOOLEAN NOT NULL DEFAULT FALSE`, mutável por `updateField`) que é a **allowlist** do filtro (D7/§3.1/§3.6); o **shape do valor** em `metadata_json` (§3.3: escalar × array, sem `null` como valor, `DATE` = `"YYYY-MM-DD"`, `BOOLEAN` booleano JSON) — é o que a tabela de tipagem de §3.5.3 converte; o **406** de §3.5 (que este ADR **não** estende a consulta, §3.6); o **ponto único** `DocumentTypeValidator.validate` (que continua sem saber que existe filtro) |
| **ADR-002** (`accepted`, `9e9a24f`) | **este depende daquele** | a **definição efetiva** (`findEffectiveByType` via `DocumentTypeService.findById`) — sem herança resolvida e sem exclusão de tumba, a allowlist indexaria campo que o tipo não tem mais (§3.4.5, §3.5.1/§3.5.2); a marca de **tumba** (`deprecated_at` + `searchable=false` forçado) que o filtro consome como "fora da allowlist" (§3.5.3 de lá); a **propriedade de migration** por módulo (§3.3.4) que fixa o dono do arquivo em §8 |

- **Nenhuma aresta em sentido inverso**: este ADR **não** cria coluna em `document_type` nem em
  `metadata_definition`, não muda o snapshot, não muda o validador e não acrescenta código de
  permissão. A única entrega para trás é o **consumidor** que faltava ao `searchable`.
- **Ordem de merge** (ledger): ADR-001 `merged` → ADR-002 `merged` → ADR-003 `in-progress`. O
  `order` 3 do índice é o mecanismo do checker `ADR-02`; nada aqui reordena 1 e 2.

---

## 5. Alternativas rejeitadas

| Alternativa (`RESEARCH` §) | Motivo em uma linha |
|---|---|
| **Coluna derivada `documents.current_metadata_json` com GIN próprio** (C1-ii) | Segunda cópia de dado imutável (risco de drift), manutenção em **3** caminhos de escrita, backfill de todo o histórico e `restore`/`publish` (C-06) passariam a mexer nela — inviável em 2 dias e sem ganho que a medição de §7 não possa reivindicar depois. |
| **Índice por campo pesquisável (expressão, criado em runtime)** (C1-iii) | DDL disparado por escrita de usuário, incompatível com `ddl-auto=none`/Flyway e inaceitável em multi-tenant. |
| **`jsonb_ops`** (C2) | Paga tamanho e perde especificidade em `@>` para indexar `?`/`?\|`/`?&`, que o produto não usa — a existência de campo é respondida pelo schema, não pelo dado. |
| **Índice GIN parcial (`WHERE metadata_json <> '{}'`)** | O planner não deriva `<> '{}'` de `@>`; o predicado teria de ser duplicado em toda consulta e o ganho não paga a duplicação. |
| **Duplicar `company_id` em `document_versions`** (C3-ii) | Backfill de tabela grande + FK composta exigindo `UNIQUE (id, company_id)` em `documents` + um ponto de divergência por escrita — e, sem `btree_gin`, a coluna nem entra no GIN. |
| **`search_path` como fronteira de tenant** (C3-iii) | Hoje há um schema: equivaleria a **não cortar nada**; e `search_path` é resolução de nome, não predicado de segurança. |
| **Adiar o consumidor para C-13 (busca)** (C4-ii) | Contradiz o resultado de produto aprovado (PRD §2/§6, C-05) e empurra para 2027 o que o §16 aprovou para novembro/2026. |
| **Emendar o critério de C-05 e entregar só o índice** (C4-iii) | Cabe na janela, mas a query do teste não é a query de produção: "afirma uso do índice" viraria tautologia e RF-11 (recusa de campo não pesquisável) ficaria sem superfície. |
| **Cliente envia o predicado como JSON** (`meta={"K":"v"}`) | Duplica a tipagem no cliente, abre superfície de JSON livre no caminho da query e permite shape divergente do gravado — o servidor é quem tipa (ADR-001 §3.3). |
| **`CONCURRENTLY` no Flyway** | Não roda em bloco de transação; exigiria mudar a configuração global para um volume que a onda 1 não tem (§3.1.5). |
| **Criar `MetadataControllerIT` mantendo o mock** (Q-02-iii) | Cobertura duplicada e divergente: o mock continua verde enquanto o real quebra — o pior dos dois mundos, e RF-12 continua sem prova. |
| **Só emendar a citação do critério** (Q-02-ii) | Corrige o nome e deixa o defeito: `DocumentTypeControllerIT` seguiria mock-only. |
| **Filtro por múltiplos pares nesta onda** | Custo de parser, de erro e de teste sem nenhum RF que o peça; o índice suporta quando a decisão existir. |

---

## 6. Consequências

**Positivas**

- RF-10/RF-11 passam a ter **prova executável**: nome de índice afirmado no plano, caso negativo
  de campo não pesquisável e discriminador que impede o teste de ser tautológico (§7).
- Zero denormalização: nenhuma coluna nova, nenhum `UPDATE` em `metadata_json`, nenhuma mudança no
  caminho de **escrita** de documento. O PRD §7 ("denormalizar metadado em `documents`") é
  cumprido por construção.
- O consumidor reusa **o mesmo** corte de ACL e o **mesmo** orçamento fail-closed do filtro atual
  (F5/F6/F7): nenhum caminho de autorização novo, nenhuma nova semântica de 403/404.
- A allowlist é lida pelo **único** caminho de definição (F11), herdando de graça a herança e a
  exclusão de tumba do ADR-002.
- O índice é `append-only` como a tabela: sem churn, sem `VACUUM` de update, sem drift.

**Negativas (declaradas, não escondidas)**

- O índice cresce com **versões**, não com documentos: um tipo com 50 versões por documento paga
  50× o índice para filtrar 1× (a corrente). O gatilho medido de reabertura de C1-ii está em §7.
- Existe um **segundo** caminho de janela no repositório (JPQL e nativo com metadado). É
  duplicação de SQL **deliberada** para não reescrever o caminho que hoje tem ITs verdes; a
  duplicação é protegida por dois testes que afirmam a mesma ordem total.
- Campo `lookup` não é validado no filtro: filtrar por um UUID inexistente devolve `200` vazio, e
  o cliente não distingue "não existe" de "não casou" — é o preço de não criar oráculo no read.
- O 422 de critério inválido **não** é o 406 de Q-01: um cliente que trate "erro de metadado" como
  um único status precisa conhecer as duas famílias.
- Recusa de campo não pesquisável é **observável**: quem tem `DOCUMENT_READ` e conhece um tipo
  aprende que a chave existe. Mitigado por não haver distinção entre as três causas e por a
  recusa nunca carregar `total`/`content`.
- A janela de C-05 **não cabe** (§9): entregar como especificado custa ~2 dias úteis a mais.

**Passa a ser proibido**

1. Emitir a consulta do filtro por metadado sem `d.company_id`, sem `deleted_at IS NULL` ou sem
   `d.document_type_id`.
2. Filtrar por metadado de **versão histórica** nesta onda (o join é `current_version_id`).
3. Ler `document_versions` diretamente por `documentId` vindo do cliente (sem passar pela janela).
4. Construir o predicado JSONB por concatenação de string, ou aceitar JSON do cliente.
5. Distinguir, na resposta ou no log, "chave inexistente" de "campo `searchable=false`" de "campo
   deprecado".
6. Usar `406` ou `403` no caminho do filtro; devolver `total`/`content` em corpo de recusa.
7. Criar índice GIN sem `jsonb_path_ops`, índice por campo, índice parcial de metadado, ou índice
   de metadado **fora** do módulo `document`.
8. Ler a allowlist por caminho diferente de `DocumentTypeService.findById` (quarto caminho).
9. Duplicar `company_id` em `document_versions` sem decisão nova (e, sob RLS futura, sem revisão
   explícita da EX-01/ADR-001 §4).
10. Renomear `idx_document_versions_metadata_json` ou `idx_documents_current_version_id` sem ADR
    novo — o nome é o contrato do teste e do critério C-05.

---

## 7. Provas exigidas na implementação

Todos em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/` (F17),
estendendo `AbstractIT` (PostgreSQL 16 real via Testcontainers).

### 7.1 `MetadataIndexPlanIT` (obrigatório — RF-10/RF-11, C-05)

**Fixture congelado** (inserido por `JdbcTemplate`/`INSERT ... SELECT generate_series`, nunca pela
API — 20k uploads são inviáveis):

| Elemento | Volume |
|---|---|
| tenant A, tipo `T_A` com `CPF` (`TEXT`, `searchable=true`) e `NAO_PESQUISAVEL` (`TEXT`, `searchable=false`) | 1 tipo, 2 campos |
| documentos de A do tipo `T_A`, cada um com exatamente 1 versão corrente | **20.000** |
| dos quais com `metadata_json = {"CPF":"ALVO"}` (~1%) | **200** |
| documentos de A de **outro** tipo (fora do filtro) | 500 |
| tenant B com 1 documento de mesmo valor (isolamento — ver §7.2) | 1 |

Depois do fixture: `ANALYZE documents; ANALYZE document_versions;` — **obrigatório**. Sem
estatística o planner é cego e o caso vira loteria (risco R3 do PRD §5).

| Caso | O que prova |
|---|---|
| **(a) plano livre** | `EXPLAIN (FORMAT JSON)` da consulta de §3.5.4 ⇒ a árvore de plano contém nó com `"Node Type" ∈ {Bitmap Index Scan, Index Scan}`, `"Relation Name" = "document_versions"` e **`"Index Name" = "idx_document_versions_metadata_json"`**, **sem nenhum `SET`**; e a execução devolve exatamente **200** linhas (o resultado casa com o plano) |
| **(b) discriminador (anti-tautologia)** | a **mesma** consulta **sem** o predicado de metadado ⇒ a árvore **não** contém o nome do índice GIN. Prova que o assert distingue e que o nome não "aparece por acaso" |
| **(c) `enable_seqscan = off`** | `SET LOCAL enable_seqscan = off` **é aceitável e declarado com o limite**: ele **não fabrica** plano com GIN (sem o índice, o planner cai no caminho `documents` → PK de `document_versions` e o assert continua falhando); ele só elimina a alternativa de seq scan para revelar se **existe** caminho de índice. Neste tier, o plano também precisa citar **`idx_documents_current_version_id`** sobre `documents` — é a justificativa de existência do índice (§3.1.3); se ele não aparecer em nenhum tier, o índice não se justifica e o gatilho abaixo dispara |
| **(d) mutação declarada** | `DROP INDEX idx_document_versions_metadata_json;` no banco de teste ⇒ **(a) e (c) ficam vermelhos**; recriar ⇒ verde. Registrado no próprio IT como comentário com os dois comandos. **Não** automatizado (deixar o fixture sem índice ao falhar no meio é pior que a prova manual declarada) — é o que separa "afirma uso do índice" de "afirma nada" |
| **(e) RF-11 — campo não pesquisável** | `metadataField=NAO_PESQUISAVEL` ⇒ **422 `METADATA_FIELD_NOT_SEARCHABLE`**; `metadataField=NAO_EXISTE` ⇒ corpo **byte-idêntico**; corpo **sem** `content`/`total` |
| **(f) valor sem casamento** | `metadataValue` válido e inexistente ⇒ `200` com `content: []` e `total: 0` — **byte-idêntico** ao caso (e) do §7.2 sem READ |

**Assert de plano — implementação congelada**: parse do JSON de `EXPLAIN (FORMAT JSON)` (array de
um objeto, `Plan`), caminhada recursiva por `Plans[]` coletando `(Node Type, Relation Name, Index
Name)`; o helper `planUsesIndex(plan, relation, indexName)` é **compartilhado** por (a), (b) e (c).
Proibido assertar a **string** inteira do plano (quebra por custo/versão do PG).

**Gatilho medido de reabertura de C1-ii** (declarado, não opcional): se (a) não fechar com o
volume acima em **nenhuma** combinação de fixture razoável, ou se (c) mostrar que
`idx_documents_current_version_id` não é usado, este ADR é **reaberto** para a alternativa
`documents.current_metadata_json` (§5, C1-ii) com o `BitmapAnd` medido como justificativa — não se
"conserta" o teste afrouxando o assert.

### 7.2 `MetadataFilterIT` (novo — contrato, anti-oráculo, §3.4/§3.7)

| Caso | O que prova |
|---|---|
| **(a) par incompleto** | só `metadataField` (e só `metadataValue`) ⇒ **400**; par sem `documentTypeId` ⇒ **400**; `metadataField` fora de `^[A-Z0-9_]{2,80}$` ⇒ **400**; `metadataValue` com 513 chars ⇒ **400** |
| **(b) tipo fora do escopo** | `documentTypeId` de **outro tenant** ⇒ **404**, corpo **byte-idêntico** ao de UUID inexistente; sem o par, `documentTypeId` de outro tenant mantém o comportamento antigo (`200` vazio) — mudança de expectativa **declarada** e restrita ao par |
| **(c) casamento feliz** | `TEXT "ALVO"` ⇒ `total = 1`, conteúdo com o documento esperado, página capada |
| **(d) isolamento por HTTP** | documento do tenant B com o mesmo valor **nunca** aparece e `total` não o conta |
| **(e) sem READ** | usuário autenticado sem grant no documento ⇒ `200`, `content: []`, `total: 0` — **byte-idêntico** a "nenhum casamento"; **nunca** 403/404 |
| **(f) DRAFT de terceiro** | continua invisível (regra de `projectDocumentWindow` preservada) |
| **(g) multi-valor** | `{"K":["v"]}` casa array que **contém** `v`; não casa array sem `v`; `is_multi=false` com array gravado nunca casa |
| **(h) tipagem** | `NUMBER`/`DATE`/`BOOLEAN` válidos casam; inválidos ⇒ **422 `METADATA_VALUE_TYPE_MISMATCH`**, corpo **sem** o valor submetido; `ENUM` fora de `options` ⇒ `200` vazio (sem validação de vocabulário) |
| **(i) tumba** | campo deprecado (ADR-002) ⇒ **mesmo** 422 de campo não pesquisável; religar `searchable` por JDBC **não** o reinclui (o efetivo o exclui) |
| **(j) corte de tenant que falha se o predicado sair** | chamada **direta ao repositório** `findActiveByCompanyWindowWithMetadata(companyId = A, …)` sobre fixture **corrompido por JDBC**: documento com `company_id = B` e `document_type_id = <tipo de A>` (vínculo que a API não cria) ⇒ **0 linhas**; removendo `d.company_id = :companyId` da consulta ⇒ **1 linha**, caso vermelho. **Este** é o caso que prova o predicado de tenant, porque `document_type_id` sozinho já é escopado (§3.4.4) |
| **(k) não-regressão** | requisição **sem** os params de metadado ⇒ `content`/`total` idênticos ao comportamento atual no mesmo fixture; `DocumentControllerIT` continua verde |
| **(l) total exato** | com 200 casados e apenas 3 visíveis por ACL ⇒ `total = 3` (nunca 200), `content` com 3, e nenhuma página parcial |

### 7.3 Ledger de provas e a consequência de Q-02

| Critério / RF | Prova depois deste ADR |
|---|---|
| **C-05** ("migration com índice GIN; `MetadataIndexPlanIT` afirma uso via `EXPLAIN` e ausência do campo fora do filtro") | `MetadataIndexPlanIT` (§7.1) + `MetadataFilterIT` (§7.2) + a migration de §8. **Fecha** com consumidor real. |
| **RF-10** (filtro pesquisável usa o índice) | §7.1 (a)+(c), com (b)+(d) provando que o assert não é tautológico |
| **RF-11** (campo não pesquisável fora do filtro) | §7.1 (e) + §7.2 (i) |
| **RF-12** (IT de tipo com contrato real) | **deixa de ser promessa**: `DocumentTypeControllerIT` é **reescrito para banco real** (Q-02-i), eliminando `@MockitoBean` (F13). O critério de C-04 passa a citar esse arquivo — **emenda de citação**, pelo dono do roadmap, **não** de escopo. `DocumentTypeSecurityIT` (único `*IT` de `metadata/web/internal`, que só roda com `-Pintegration`) precisa continuar verde. |
| **Custo de Q-02** | ~1–1,5u, **dentro da janela de C-04**, declarado — **não** absorvido em C-05 (§9). |
| **Gate estático** | **nenhum novo**: não há coluna nova, logo `SchemaAlignmentTest` não muda (F14, que **não** inspeciona índices). Consequência declarada: **nenhum gate estático prova a existência do índice**; a prova é o IT + a mutação (d). |
| **Regressão de contrato** | `DocumentControllerIT` e `DocumentFilterIT` existentes verdes; nenhuma rota nova, nenhum código de permissão novo. |

---

## 8. Migração

**Arquivo** (nome congelado):

`backend/document/dbupdate/src/main/resources/db/migration/document/V20261117001__document_metadata_index.sql`

`V` + **2026-11-17** (início de C-05) + `001`.

**Dono justificado — é `document/dbupdate`, não `metadata/dbupdate`.** As duas tabelas
(`document_versions`, `documents`) pertencem ao módulo `document`: `metadata/dbupdate` só possui
`document_type`/`metadata_definition` (F1/F2/F16). O ADR-002 §3.3.4 fixou exatamente esse
critério ao pôr `document_versions.schema_version` na migration de `document` — e essa fronteira é
a que `SchemaAlignmentTest` pina. Criar índice de tabela alheia no módulo `metadata` seria uma
segunda fonte de verdade de propriedade, ainda que as versões Flyway sejam globais (o que **não**
autoriza trocar de dono).

**Conteúdo** (os dois objetos de §3.1, nesta ordem):

```sql
-- C-05 / ADR-003: índice GIN para o filtro por metadado pesquisável.
CREATE INDEX IF NOT EXISTS idx_document_versions_metadata_json
    ON document_versions USING GIN (metadata_json jsonb_path_ops);

-- ADR-003 §3.1.3: resolve o hit do GIN para o documento dono sem seq scan de documents.
CREATE INDEX IF NOT EXISTS idx_documents_current_version_id
    ON documents (current_version_id);
```

Regras respeitadas:

- **Nenhuma** coluna, `CHECK`, FK ou `UPDATE`; **nenhum** backfill. `metadata_json` não é tocado
  (PRD §6 decisão 2 / §7).
- **Nunca** editar `V20260910003__create_document.sql` (aplicada): índices entram em arquivo novo
  com `IF NOT EXISTS`.
- `spring.jpa.hibernate.ddl-auto=none` **preservado**; `classpath:db/migration/document` já está em
  `spring.flyway.locations` (F15).
- **Numeração**: `20261117001` é maior que `20261111002` (ADR-002) ⇒ ordem respeitada. Qualquer
  migration adicional de C-03/C-04 precisa de versão **< 20261117001** (versões Flyway são globais).
- **Ordem de aplicação**: a migration do ADR-001 (C-03) é **precondição dura** — a coluna
  `searchable` que a allowlist lê não existe no disco hoje (F16). Sem C-03 aplicado, a **query do
  filtro** quebra na hora; é dependência declarada, não flexibilidade a improvisar.
- **Gate**: `SchemaAlignmentTest` verde (`mvn test`) antes de qualquer IT ou boot
  (`.agents/rules/db-migration-flyway.md`) — ele **não** valida índice (F14), logo o IT de §7.1 é
  a única prova de existência do objeto.

---

## 9. Custo de agenda e escalação (Q-03)

**Janela de C-05: 2026-11-17 → 2026-11-18 = 2 dias úteis** (`.spec/prd/atlas-ecm-beta/PRD.md:399`,
PRD §0/§6).

| Item | Estimativa |
|---|---|
| Migration + verificação de plano/DDL no banco | 0,5u |
| Query nativa + janela irmã + `hasBeyond` + escolha no serviço | 1,0u |
| DTO/validação/mapper + `MetadataPredicateResolver` (allowlist + tipagem) | 0,5u |
| `MetadataIndexPlanIT` (fixture 20k, `ANALYZE`, `EXPLAIN`, discriminador, mutação) | 1,0u |
| `MetadataFilterIT` (contrato + anti-oráculo + total exato + fixture corrompido) | 0,5u |
| Review + correções | 0,5u |
| **Total** | **4,0u** |

> **Escalação explícita**: executado como especificado, C-05 **excede a janela em 2 dias úteis;
> decisão humana necessária** (dono do roadmap). Este ADR **não** altera datas (PRD §7) e **não**
> absorve o custo em silêncio.

Opções apresentadas (a escolha é do dono do roadmap, não deste ADR):

1. **Fatiar**: C-05a = migration + `idx_documents_current_version_id` + `MetadataIndexPlanIT`
   provando o plano numa **query de repositório** (≈1,5u, **cabe** na janela); C-05b = contrato do
   filtro + `MetadataFilterIT` (≈2,5u, data nova). Custo: RF-11 fica sem prova até C-05b — a
   emenda de critério é **declarada**, não silenciosa.
2. **Mover a janela** para 4 dias úteis e entregar C4-i inteiro (é o caminho que fecha C-05 sem
   emenda).
3. **Emendar o critério** (C4-iii): cabe na data, mas entrega um assert sobre a query de teste, não
   sobre a de produção — recusado tecnicamente em §5.

**Custo de Q-02 (fora desta janela)**: a reescrita de `DocumentTypeControllerIT` (~1–1,5u) pertence
à janela de **C-04** (2026-11-11 → 11-16), declarada em §7.3 e **não** embutida nos 4,0u acima.

---

## 10. Não-escopo

### 10.1 Do ADR-001 — A\* (modelo de campo e validação)

Nada de `MetadataFieldType`, `value_rules`, `is_multi`, `ordinal`, `group_key`, `lookup_type_id`,
`searchable` (**coluna**), shape do 406 ou `updateField` é alterado aqui. Este ADR **lê**
`searchable` e o shape do valor; não cria coluna nem muda validação de escrita.

### 10.2 Do ADR-002 — B\* (schema versionado e herança)

Nada de `schema_version`, `document_type_schema_history`, `parent_type_id`, profundidade, ciclo,
override, `deprecated_at` ou snapshot é alterado aqui. Este ADR **consome** a definição efetiva e
a marca de tumba; não muda o histórico nem a cascata de bump.

### 10.3 Outros não-escopos

- **Busca full-text, ranking, facetas** (C-13, onda 3) e **taxonomia** (C-12).
- **Múltiplos critérios** (`AND`/`OR` de pares), operadores de faixa (`>`, `<`, `BETWEEN`) e
  ordenação por metadado — a tabela de tipagem de §3.5.3 cobre **igualdade** e nada mais.
- **Buscar em versão histórica**: o join é `current_version_id` (§3.2).
- **Denormalizar metadado em `documents`** (C1-ii): admitido só com gatilho medido (§7.1) e ADR
  novo; o PRD §7 exige o preço declarado, que está em §6.
- **UI** do filtro (chips, facets, "salvar busca") — pertence ao SPEC/PLAN de C-05; aqui só se
  congela o contrato HTTP.
- **Permissões**: `DOCUMENT_READ` já cobre a rota (F8); `searchable` **não** é permissão; nenhum
  código do catálogo é criado ou alterado. L1/L2 intocados.
- **`CONCURRENTLY`, partição, `btree_gin`, `pg_trgm`**: operação/infra fora desta onda (§3.1.5).
- **EX-01** (`metadata_definition` sem `company_id`) permanece como ratificada; este ADR não a
  reabre e não a estende a `document_versions` (que também segue sem `company_id`, F1).
- **Datas, esforços, confiança e ordem de ondas** do roadmap: nenhuma janela é alterada aqui (§9
  apenas **escala**).


---

## Resolução da escalação `ESC-C05-JANELA` (2026-10-27)

O owner decidiu **fatiar C-05** em duas entregas, em vez de mover a janela ou emendar o critério:

| Capacidade | Escopo | Custo declarado |
|---|---|---|
| **C-05a** | índice `GIN (metadata_json jsonb_path_ops)` + `idx_documents_current_version_id` + `MetadataIndexPlanIT` (a prova de plano por `EXPLAIN` parseado, com mutação por `DROP INDEX`) | dentro do que cabe na janela original |
| **C-05b** | filtro `metadataField`+`metadataValue`+`documentTypeId`, allowlist `searchable`, anti-oracle e os ITs de recusa | excedente dos 2 dias úteis |

**O que fica pendente — e não foi inventado aqui:** as **janelas** de C-05a e C-05b e a
**recascata** das ondas seguintes (C-06 em diante). O roadmap §6.1/§12.3 tem aritmética auditada
(`1u = 1 dia útil`, encadeamento serial, 5 feriados nomeados) e mexer em uma data sem recalcular
todas as arestas reabriria a auditoria de 24 arestas. Registrado como `FU-ROADMAP-13`, dono
`product-manager`, antes do início de C-05.

**O que esta resolução NÃO muda:** o escopo de C-03 (ADRs 001/002) e o de C-04 (ADR-002). Nada do
que está planejado para outubro e a primeira quinzena de novembro depende desta data.
