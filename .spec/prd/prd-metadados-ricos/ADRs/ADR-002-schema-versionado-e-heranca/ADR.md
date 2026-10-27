# ADR-002 — Schema versionado, herança entre tipos e tombstone de campo (C-04)

> Unidade de decisão: 1 ADR = 1 branch = 1 PR (merge humano).
> **Aviso de realidade deste repositório**: `git remote -v` é **vazio** nesta rodada — não há
> remote, logo push, PR e URL de compare **não são operáveis**. A coluna `branch` do
> `ADR-INDEX.md` registra o nome **planejado**; **nenhuma linha do ledger afirma que a branch
> existe**. O rito volta a valer quando houver remote.

- **Decisão**: a versão do schema mora em **`document_type.schema_version`** (inteiro, `DEFAULT 1`),
  cada versão é congelada em **`document_type_schema_history`** (append-only, PK
  `(document_type_id, schema_version)`, snapshot **JSONB do schema efetivo materializado** + hash),
  e a versão usada na gravação é estampada em **`document_versions.schema_version`**; a herança é
  **parent único** (`document_type.parent_type_id`, FK `ON DELETE RESTRICT`), **profundidade ≤ 3
  tipos contando o próprio**, ciclo **recusado na escrita (422 `SCHEMA_PARENT_CYCLE`) e tolerado na
  leitura** (CTE com `CYCLE`), o filho vence por `field_key` **sem coluna `override_of`**, e o
  override **não pode mudar `field_type`/`is_multi`/`lookup_type_id`**; campo removido passa a
  **tombstone (`metadata_definition.deprecated_at`)** com chave **não reutilizável** e
  `searchable = false` forçado — o que **substitui** a cláusula §3.6 do ADR-001 (que delegou
  B3 a este ADR).
- **Motivo**: hoje não existe versão de schema nem herança (F1/F2, `grep` ⇒ 0) e o schema de um
  tipo é **somente as linhas vivas** de `metadata_definition` (F9/F10); portanto remover um campo
  (`DELETE` físico, F5) **libera a chave** e recriá-la com outro tipo reinterpreta em silêncio todo
  `metadata_json` já gravado — exatamente a dor que o PRD §1 nomeia. Sem versão estampada e sem
  snapshot, o dado antigo **não é explicável** (PRD §6 decisão 2), e sem herança o RF-08 não existe.
- **Alternativas descartadas**: versão **dentro do `metadata_json`** (B1-ii), histórico **sem**
  coluna de versão no tipo (B1-iii), **múltiplos pais / mixins** (B2-ii), **composição sem
  override** (B2-iii), **remoção física + histórico** (B3-ii), **remoção bloqueada por uso**
  (B3-iii), snapshot por **diff**, variante **materialized view/cache**, **coluna `override_of`** e
  **503/reconstrução** para versão ausente do histórico. Uma linha de motivo cada em **§5**; base no
  `RESEARCH.md` §3.
- **depende-de**: **ADR-001** (`accepted`, commit `2ba6ec7`), porque este ADR lê a definição de
  campo **congelada** lá (`is_multi`, `ordinal`, `group_key`, `searchable`, `lookup_type_id`,
  `value_rules`, o 406 de §3.5, a imutabilidade de `updateField` de §3.6 e o ponto único de
  validação de §3.7) e **substitui** uma cláusula delegada explicitamente por ele (§3.6,
  `removeField`). **O ADR (c) dependerá deste** — o índice GIN e o filtro consomem a definição
  **vigente** (efetiva), que só existe depois desta decisão. Direção completa em **§4**.
- **Interface congelada**: **§3** (DDL das colunas/tabela novas nos dois módulos, formato do
  snapshot, regras de herança e de ciclo, semântica do tombstone, assinaturas novas, rotas, códigos
  de erro, mecanismo de lock e substituição declarada da cláusula do ADR-001).
- **Fora desta decisão**: **§9** (A\* — modelo de campo/validação; C\* — índice GIN, `jsonb_ops` ×
  `jsonb_path_ops`, filtro e semântica de "versão corrente"; reescrita de `metadata_json`; UI;
  permissões; datas do roadmap).
- **Status**: `accepted` (merge local em 2026-10-27, commit 9e9a24f)

---

## 1. Contexto e evidência verificada

Fatos conferidos por leitura direta do repositório em **2026-10-27** (independente de o
`RESEARCH.md` já os citar — aqui são a base literal da decisão):

| # | Fato | Onde |
|---|---|---|
| F1 | `document_type` = `id, company_id, code, name, description, status, created_at, updated_at, created_by` + `UNIQUE (company_id, code)`; **não tem** `schema_version` nem `parent_type_id` | `backend/metadata/dbupdate/src/main/resources/db/migration/metadata/V20260910002__create_metadata.sql:8-19` |
| F2 | `status` é `CHECK IN ('ACTIVE','BLOCKED')` e **nenhum código de produção consome `BLOCKED`** (o único uso é `patchStatus` e testes) | `V20260910002__create_metadata.sql:14`; `grep -rn "DocumentTypeStatus.BLOCKED" backend/*/*/src/main` ⇒ só `DocumentTypeServiceImpl.java:189-208` |
| F3 | `metadata_definition` = `id, document_type_id, field_key, label, field_type, is_required, options, created_at, updated_at` + `UNIQUE (document_type_id, field_key)`; sem coluna de tumba | `V20260910002__create_metadata.sql:28-39` (`UNIQUE` em `:38`) |
| F4 | `document_versions` = `id, document_id, version_number, content_hash, size_bytes, mime_type, storage_key, metadata_json, created_by, created_at, updated_at` + `UNIQUE (document_id, version_number)`; **sem `company_id`** e **sem** versão de schema | `backend/document/dbupdate/src/main/resources/db/migration/document/V20260910003__create_document.sql:49-62` (`metadata_json` em `:57`) |
| F5 | `documents.document_type_id` é **nullable** e `REFERENCES document_type(id) ON DELETE RESTRICT` — logo existem documentos **sem** tipo, e apagar tipo em uso já esbarra na FK | `V20260910003__create_document.sql:28` |
| F6 | `removeField` faz **`DELETE` físico** da linha (sem tombstone) | `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/service/DocumentTypeServiceImpl.java:269-286` (`delete` em `:277`) |
| F7 | `addField` recusa chave repetida **apenas** contra as linhas **próprias** do tipo (`existsByTypeAndKey`) | `DocumentTypeServiceImpl.java:245`; `MetadataDefinitionRepository.java:39-48` |
| F8 | `delete(type)` apaga todas as definições em massa e depois a linha do tipo; o guarda de uso é um **no-op** (`countDocumentsByType` ⇒ `0`) | `DocumentTypeServiceImpl.java:212-230`; `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/service/NoopDocumentTypeUsageProvider.java:11-14` |
| F9 | O schema de um tipo é lido **só** pelas linhas próprias: `attachFields` → `findByType` | `DocumentTypeServiceImpl.java:296-306` |
| F10 | `findByType` ordena por **`d.key ASC`** (a ordem por `ordinal` do ADR-001 ainda não existe no código) | `MetadataDefinitionRepository.java:19-26` |
| F11 | O validador de metadado lê a definição **exclusivamente** por `typeService.findById` e usa `type.getFields()` — é o único ponto de entrada do valor | `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/adapter/MetadataDocumentTypeValidator.java:34-49` |
| F12 | `TypeChanged` carrega `schemaHash` (`String`) e **não tem nenhum consumidor** — só declaração e publicação | `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/events/TypeChanged.java:6-26`; `grep -rn "TypeChanged" backend --include='*.java'` ⇒ 2 hits (declaração + `DocumentTypeServiceImpl.java:135`) |
| F13 | O `schemaHash` de hoje deriva de `key:type:required` — **ignora** `options`, `ordinal`, `group_key`, `searchable`, `is_multi`, `lookup_type_id` e `value_rules` | `DocumentTypeServiceImpl.java:308-316` |
| F14 | O gate `SchemaAlignmentTest` itera uma **lista explícita** de entidades (`DocumentTypeEntity`, `MetadataDefinitionEntity`, `DocumentVersionEntity` incluídas) e compara coluna×migration; fixa pinos para `document_type` e `metadata_definition` | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/schema/SchemaAlignmentTest.java:66-87,98-99,104,124-152` |
| F15 | O erro de **definição** é `422` (`MetadataSchemaException`); `handleBase` devolve `{message, status}` e só acrescenta `code` para exceções conhecidas | `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/exception/MetadataSchemaException.java:12-14`; `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/web/advice/GlobalExceptionHandler.java:205` |
| F16 | O controller de tipos expõe `POST /`, `GET /filter`, `GET /{id}`, `PUT /{id}`, `PATCH /{id}/status`, `DELETE /{id}`, `POST /{id}/fields`, `DELETE /{id}/fields/{key}` — **não existe** rota de pai nem de histórico | `backend/metadata/web/internal/src/main/java/br/com/fusionlf/ecm/metadata/web/internal/controller/DocumentTypeController.java:53,70,87,104,117,154,169,182,201` |
| F17 | `classpath:db/migration/metadata` **e** `classpath:db/migration/document` já estão nas locations do Flyway; `ddl-auto=none` | `backend/bootstrap/src/main/resources/application.properties:3-4` |
| F18 | A migration do ADR-001 (`V20261029001__metadata_rich_fields.sql`) **ainda não existe** no disco (C-03 em curso) — este ADR depende das colunas dela | `find backend -name 'V20261029001*'` ⇒ vazio; ADR-001 §9 |
| F19 | `MetadataDefinition` e `DocumentType` (domínio) não expõem versão de schema, pai, nem marca de herança/tumba | `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/domain/MetadataDefinition.java:9-80`; `.../DocumentType.java:9-98` |

---

## 2. Decisão

| # | Pergunta | Decisão (congelada) |
|---|---|---|
| B1 | Onde mora a versão do schema | `document_type.schema_version` (**inteiro**, `NOT NULL DEFAULT 1`) + **histórico append-only** `document_type_schema_history` (snapshot JSONB **completo e efetivo** por versão) + **estampa** `document_versions.schema_version` (`INTEGER NULL`). **Nada** dentro do `metadata_json` (§3.1–§3.3). |
| B1-a | Quando a versão sobe | `create` grava **v1**; `addField`, `updateField`, `removeField`, `setParent` (e `null` que limpa) sobem **+1**; mudança no **pai** sobe também **todos os descendentes** (cascata, §3.4.6). `patchStatus` e `update` (nome/descrição/status) **não** sobem. |
| B1-b | Quando a versão é estampada | Em **todo** write de versão de documento, com `document_type_id` não nulo, na **mesma transação** do write, sob o lock de §3.7. Sem tipo ⇒ `NULL`. Documento anterior a C-04 ⇒ `NULL`. |
| B1-c | Versão ausente do histórico | **Fail-closed sem reconstrução e sem 503**: o recurso de snapshot responde **404** com corpo **idêntico** ao de tipo inexistente/de outro tenant (anti-oráculo), **nunca** substitui pela definição vigente, e registra log `WARN` `schema_action=snapshot_missing`. `schema_version NULL` **não** é ausência — é "anterior a C-04" e responde 200 com `schemaVersion: null` (§3.3.3). |
| B2 | Herança entre tipos | **Parent único** em `document_type.parent_type_id` (FK `ON DELETE RESTRICT`), **profundidade ≤ 3 tipos contando o próprio**, ciclo **recusado na escrita** e **tolerado na leitura**, filho vence pela `field_key`, **sem** coluna `override_of`; a definição efetiva é resolvida por **consulta** (§3.4). |
| B2-a | Override | Permitido só na **mesma `field_key`** e **sem** mudar `field_type`, `is_multi` ou `lookup_type_id` (`422 SCHEMA_OVERRIDE_TYPE_CHANGE`). Mutáveis no override: `label`, `is_required`, `options`, `value_rules`, `ordinal`, `group_key`, `searchable` — a mesma lista mutável do ADR-001 §3.6. |
| B2-b | Onde o validador lê a definição efetiva | **No mesmo ponto de sempre**: `DocumentTypeService.findById` → `DocumentType.fields`, que passa a ser a **lista efetiva** (herdados + próprios, filho vencendo). A porta `DocumentTypeValidator.validate(UUID, String, UUID)` **não muda de assinatura** (§3.4.5) e os **3** pontos de escrita continuam intactos. |
| B2-c | Pai `BLOCKED` | Herança **continua valendo** (campos seguem herdados; filho lê e escreve). **Novo** vínculo com pai `BLOCKED` é recusado `422 SCHEMA_PARENT_BLOCKED`. Bloquear um tipo **não** cascateia remoção de campo em filho (isso seria mudança silenciosa de schema — proibida por C-04). |
| B2-d | Pai apagado | FK `ON DELETE RESTRICT` **mais** guarda na aplicação: `delete` de tipo que é pai responde **409 `TYPE_HAS_CHILDREN`** (nunca `500` de violação de FK). Apagar **filho** é livre. |
| B3 | Campo removido | **Tombstone**: `removeField` para de apagar e passa a marcar `metadata_definition.deprecated_at = NOW()` **e** forçar `searchable = false`, mantendo o `204`. A chave **não** é reutilizável (o `UNIQUE (document_type_id, field_key)` permanece e `addField` da mesma chave responde **409 `FIELD_KEY_RETIRED`**). |
| B3-a | O que a UI recebe ao ler documento antigo com o campo preenchido | O valor **continua** em `metadata_json` e é **devolvido como está** (nunca apagado, nunca escondido). O schema **vigente** não traz o campo; o **snapshot da versão estampada** traz (label e tipo vigentes à época) — é isso que permite renderizar o dado antigo (§3.5.4). |

---

## 3. Interface congelada

Alterar qualquer item abaixo é **nova decisão** (novo ADR), não ajuste de implementação.

### 3.1 DDL — `document_type` (metadata)

| Coluna | Tipo SQL | Nulabilidade | Default | Invariante |
|---|---|---|---|---|
| `schema_version` | `INTEGER` | `NOT NULL` | `1` | `CHECK (schema_version >= 1)` — versão **corrente** do schema efetivo |
| `parent_type_id` | `UUID` | `NULL` | — | `REFERENCES document_type(id) ON DELETE RESTRICT` + `CHECK (parent_type_id IS NULL OR parent_type_id <> id)` |

- Índice obrigatório: `idx_document_type_parent_type_id ON document_type(parent_type_id)`.
- `schema_version` **não** é `DEFAULT 1` por conveniência de backfill apenas: é o valor semântico de
  um tipo recém-criado (schema vazio ⇒ v1) e a base do snapshot de criação (§3.3.2).
- Profundidade **não** é coluna: é derivada da cadeia (§3.4.2). Materializar `depth` é proibido —
  vira segunda fonte de verdade que precisa ser remendada em todo re-parent.

### 3.2 DDL — `metadata_definition` (metadata)

| Coluna | Tipo SQL | Nulabilidade | Default | Invariante |
|---|---|---|---|---|
| `deprecated_at` | `TIMESTAMPTZ` | `NULL` | — | `NULL` = campo **vivo** (no schema efetivo); preenchido = **tumba** (fora do schema efetivo, chave ocupada) |

- **Nenhum** índice novo: `idx_metadata_definition_type_ordinal` (criado pelo ADR-001) já serve o
  scan por tipo; linhas deprecadas são minoria e o filtro `deprecated_at IS NULL` é aplicado no
  predicado.
- **Nenhuma** constraint nova: o `UNIQUE (document_type_id, field_key)` de F3 é o mecanismo que
  torna a chave **não reutilizável** — é justamente por isso que a alternativa B3-ii foi recusada.

### 3.3 Tabela nova — `document_type_schema_history` (metadata)

| Coluna | Tipo SQL | Nulabilidade | Default | Invariante |
|---|---|---|---|---|
| `document_type_id` | `UUID` | `NOT NULL` | — | `REFERENCES document_type(id) ON DELETE CASCADE` |
| `schema_version` | `INTEGER` | `NOT NULL` | — | `CHECK (schema_version >= 1)` |
| `company_id` | `UUID` | `NOT NULL` | — | `REFERENCES company(id) ON DELETE RESTRICT` + índice |
| `snapshot` | `JSONB` | `NOT NULL` | — | `CHECK (jsonb_typeof(snapshot) = 'object')` |
| `schema_hash` | `CHAR(64)` | `NOT NULL` | — | `CHECK (schema_hash ~ '^[a-f0-9]{64}$')` |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL` | `NOW()` | — |
| `created_by` | `UUID` | `NULL` | — | `REFERENCES app_user(id) ON DELETE SET NULL` |

- **PK**: `pk_document_type_schema_history (document_type_id, schema_version)` — uma linha por
  `(tipo, versão)`; nenhuma linha "corrente" (não existe `is_current`).
- **Índice**: `idx_document_type_schema_history_company ON document_type_schema_history(company_id)`.
- **`company_id` existe** (não é derivado): é tabela **nova**, então a régua
  `.agents/rules/security-standard.md` §3.2.1 é cumprida **sem** exceção nova (nada de backfill,
  nada de `NOT NULL` sobre dado existente — o custo que motivou a EX-01 **não** se aplica aqui). O
  valor é copiado do tipo **já escopado** (`loadScoped`) no mesmo `INSERT` e **nunca** é atualizado;
  a leitura filtra `company_id` **e** `document_type_id`.
- **Retenção**: **permanente** enquanto o tipo existir. `ON DELETE CASCADE` só dispara na remoção do
  tipo — que é barrada com `409 TYPE_HAS_CHILDREN` quando há filho e com `TYPE_DELETE`/uso quando há
  documento (F5); logo o histórico de um tipo com documento **não** é apagável por este caminho.
  **Proibido**: `UPDATE` e `DELETE` no histórico pela aplicação (não existe método de serviço para
  isso — §3.6).
- **Backfill de v1** (§8): uma linha por `document_type` existente, com snapshot montado das linhas
  **vivas** de `metadata_definition` (`deprecated_at IS NULL`, que no backfill é todas).

#### 3.3.1 Formato do snapshot (congelado, chaves exatas)

Objeto JSON, **estas chaves e nenhuma outra**:

```json
{
  "schemaVersion": 3,
  "documentTypeId": "b1f0…",
  "parentTypeId": "7c22…",
  "capturedAt": "2026-11-11T14:03:21.114Z",
  "fields": [
    {
      "fieldKey": "CPF",
      "label": "CPF do titular",
      "fieldType": "TEXT",
      "isRequired": true,
      "isMulti": false,
      "ordinal": 0,
      "groupKey": "IDENTIFICACAO",
      "searchable": true,
      "lookupTypeId": null,
      "options": null,
      "valueRules": { "regex": "^[0-9]{11}$" },
      "originTypeId": "b1f0…",
      "overridden": false
    }
  ]
}
```

Regras congeladas:

1. `fields` é o **schema efetivo materializado** no momento da captura — herdados **achatados** com
   o pai vencido pelo filho, sem referência a "consulte o pai". Achatado é o que torna a explicação
   de um documento **uma** consulta, e não uma caminhada de cadeia que muda com o tempo.
2. Ordem de `fields`: `(ordinal ASC, fieldKey ASC)` — a ordem do ADR-001.
3. `fieldKey`, `fieldType`, `options`, `valueRules` são **cópias** do estado da linha naquele
   instante; `valueRules` copia o objeto de `value_rules` **como está** (nenhuma normalização).
4. `originTypeId` = tipo **dono** da linha que venceu (o próprio tipo ou um ancestral);
   `overridden` = `true` **apenas** quando a linha é do próprio tipo **e** existe a mesma `fieldKey`
   em um ancestral. Ambos são **derivados** (não são coluna em `metadata_definition`).
5. Campos com `deprecated_at` preenchido **antes** da captura **não** entram.
6. `capturedAt` é ISO-8601 UTC com milissegundos; é a mesma referência de `created_at`.
7. `schema_hash` **não** está dentro do snapshot (seria circular): ele é coluna (§3.3) e é calculado
   sobre a lista canônica de campos — `sha256` hexadecimal de linhas
   `fieldKey|fieldType|isMulti|isRequired|ordinal|groupKey|searchable|lookupTypeId|options|valueRulesCanonical`,
   ordenadas por `(ordinal, fieldKey)`, `\n` entre linhas e **sem** `\n` final. `null` textual = `""`.

#### 3.3.2 Histórico é escrito **na mesma transação** do bump

Todo bump de `schema_version` grava **a linha de histórico da nova versão** na **mesma transação**
REQUIRED da mutação. `create` do tipo grava a **v1** (snapshot vazio, `fields: []`) na transação de
criação. Não existe bump sem linha — é a invariante que sustenta B1-c.

#### 3.3.3 Leitura de versão antiga

- `document_versions.schema_version` **`NULL`** ⇒ "anterior a C-04". O snapshot **não** existe e
  **não** é reconstruído: a resposta de versão devolve `schemaVersion: null` e a UI trata como
  legado. **Nunca** 503, **nunca** fallback para o schema vigente.
- `schema_version` **preenchido** e linha ausente no histórico ⇒ o **recurso de snapshot** responde
  **404** (corpo igual ao de tipo inexistente — anti-oráculo §3.2.4 da régua) e loga
  `WARN schema_action=snapshot_missing`. O read da **versão do documento** (que devolve
  `metadata_json`) **não** é bloqueado: PRD §6 decisão 2 manda ler o dado como ele está.
- **Sem reconstrução** e **sem 503**: reconstruir seria reinterpretar; 503 sugeriria
  indisponibilidade transitória para um defeito que é de integridade e **não** é retentável.

#### 3.3.4 Estampa — `document_versions.schema_version` (document)

| Coluna | Tipo SQL | Nulabilidade | Default | Invariante |
|---|---|---|---|---|
| `schema_version` | `INTEGER` | `NULL` | — | `CHECK (schema_version IS NULL OR schema_version >= 1)` |

- **Dona da coluna é a migration de `document/dbupdate`**, não a de `metadata`: `document_versions`
  pertence ao módulo `document` (F4), e `SchemaAlignmentTest` já pina a fronteira de dono de
  migration (ADR-001 §9). Duas migrations no mesmo dia, versões globais distintas (§8).
- `NULL` = versão **anterior a C-04** **ou** documento sem tipo (`documents.document_type_id`
  nullable, F5). Os dois casos são indistinguíveis de propósito — ambos significam "não há schema a
  explicar".
- Nenhum backfill: preencher retroativamente seria inventar versão (proibido por PRD §6 decisão 2).

### 3.4 Herança entre tipos (B2)

#### 3.4.1 Herança — escrita do vínculo

- **Rota**: `PUT /internal/types/{id}/parent` · `@HasPermission("TYPE_WRITE")` · corpo
  `{"parentTypeId": "<uuid>|null"}` (`null` limpa o vínculo) · `200` + `DocumentTypeResponseDTO`.
- `create` **não** aceita pai: todo tipo nasce `parent_type_id = NULL` (v1). Herdar é ato
  subsequente e bumpa a versão.
- **Pai de outro tenant** ⇒ **404** com corpo byte-idêntico ao de tipo inexistente (anti-oráculo;
  nunca `403`, nunca `422` que revele existência). O lookup do pai é sempre
  `findByIdAndCompany` (`:25-34` de `DocumentTypeRepository`).
- **Pai `BLOCKED`** ⇒ `422 SCHEMA_PARENT_BLOCKED` (§2 B2-c).
- **Auto-pai** ⇒ `422 SCHEMA_PARENT_CYCLE` (e o `CHECK` do banco é a segunda barreira).

#### 3.4.2 Profundidade

- **Definição congelada**: `depth` de um tipo = **quantidade de tipos na sua cadeia, contando ele
  mesmo**. Sem pai ⇒ `depth = 1`. **Máximo: 3** (base → família → específico, como no `RESEARCH`
  §3/B2).
- Consequência: **no máximo 2 ancestrais**.
- A checagem na escrita considera a **subárvore**: `depth(novoPai) + 1 + altura(descendentes do
  tipo)` não pode passar de **3**; estourar ⇒ `422 SCHEMA_DEPTH_EXCEEDED`. Re-parent de um nó com
  filhos é, portanto, validado — não só o nó.

#### 3.4.3 Ciclo — duas barreiras

| Barreira | Onde | Quando | Efeito |
|---|---|---|---|
| **Escrita** | `DocumentTypeServiceImpl.setParent` | antes do `UPDATE`, **sob o lock `FOR UPDATE`** do tipo e do novo pai (§3.7) | `422 SCHEMA_PARENT_CYCLE` |
| **Leitura** | consulta de definição efetiva (§3.4.5) | em toda leitura | CTE recursiva com `CYCLE` + corte de profundidade: ciclo **não derruba** a listagem (violação de invariante não pode virar `500` de leitura) |

A barreira de leitura é **defesa em profundidade**, não licença: um ciclo gravado por fora da
aplicação continua sendo defeito, e a escrita **sempre** o recusa.

#### 3.4.4 Vínculo de override

- **Sem coluna `override_of`** (recusada em §5): o override é **implícito** pela igualdade de
  `field_key` — o `UNIQUE (document_type_id, field_key)` de F3 garante **uma** linha por chave por
  tipo, então "o filho tem a mesma chave" é a definição completa de override.
- `addField` no filho com chave existente em **ancestral**:
  - mesmo `field_type`, `is_multi` e `lookup_type_id` ⇒ **aceito**, é override;
  - qualquer um dos três diferente ⇒ **422 `SCHEMA_OVERRIDE_TYPE_CHANGE`** (reinterpretaria valor
    herdado já gravado — a corrupção que o PRD §6 decisão 2 proíbe);
  - chave existente **no próprio tipo**: `409 FIELD_KEY_EXISTS` (comportamento de hoje) se viva, e
    **`409 FIELD_KEY_RETIRED`** se for tumba (§3.5.2).
- `updateField`/`removeField` sobre chave que só existe em **ancestral** ⇒ **404** (não é campo
  deste tipo). **Não há supressão por filho** nesta onda: remover o herdado é remover no pai (vale
  para todos os filhos) — declarado em §9, não é bug.

#### 3.4.5 Definição efetiva — consulta, não view, não cache

- **Mecanismo**: consulta **nativa parametrizada** (padrão da casa: CTE recursiva com
  `setParameter` **e `company_id` em cada nível**, `FolderRepository.java:303-317` — `findSubtreeIdsRecursive`), em
  `MetadataDefinitionRepository.findEffectiveByType(UUID typeId, UUID companyId)`, retornando
  `List<EffectiveDefinitionRow>` (projeção em `metadata/impl` — **não** é contrato de `api`).
- **Por que consulta e não view materializada/cache**: profundidade ≤ 3 e fan-out baixo tornam o
  custo desprezível; view/cache exigiria invalidação em toda mutação de schema (4 caminhos + cascata)
  e criaria a segunda fonte de verdade que o ADR-001 já recusou para `definition_json`.
- **Isolamento**: **todo** nível da CTE filtra `company_id = :companyId` — um `parent_type_id` de
  outro tenant gravado por fora **não** vaza campo de outro tenant (a FK não carrega tenant). Esta é
  a mitigação estrutural de F5/F1 e é provada por `MetadataInheritanceIT`.
- **Ordem**: `(ordinal ASC, field_key ASC)` do ADR-001; empate desfeito por `field_key`.
- **Ponto único**: `DocumentTypeServiceImpl.attachFields` (`:296-306`) passa a chamar
  `findEffectiveByType` — e **só ele**. Consequência congelada: `DocumentType.fields` é a lista
  **efetiva** em **todas** as leituras (`findById`, `filter` não carrega fields, `create`/`update`
  devolvem lista). O validador (F11) **não muda uma linha**: continua chamando
  `typeService.findById` e usando `getFields()`. **Nenhum quarto ponto de leitura de definição
  pode nascer** (mesma regra do ADR-001 §3.7).
- `findByType` (linhas **próprias**) continua existindo para as mutações e para a UI de edição; a
  resposta marca `inherited`/`originTypeId` e o cliente filtra se quiser (§3.6.2).

#### 3.4.6 Cascata de bump

Mutação em tipo `T` (add/update/remove/setParent) bumpa `T` **e todos os descendentes** (profundidade
≤ 3 ⇒ fan-out limitado). Motivo: o snapshot de cada tipo é o **efetivo**; mudar o pai muda o efetivo
do filho, e sem o bump o filho teria documentos novos estampados com uma versão cujo snapshot já não
descreve as regras aplicadas. A cascata grava **uma linha de histórico por tipo bumpado**, cada uma
com o seu próprio snapshot efetivo, na mesma transação.

### 3.5 Tombstone (B3)

#### 3.5.1 `removeField` — nova semântica

| Antes (ADR-001 §3.6 / F6) | Depois (este ADR) |
|---|---|
| `DELETE` físico da linha | `UPDATE metadata_definition SET deprecated_at = NOW(), searchable = false` |
| chave **fica livre** | chave **fica ocupada** (o `UNIQUE` de F3 permanece) |
| resposta `204` | resposta **`204`** (contrato preservado) |
| campo sai da UI | campo sai do **schema efetivo** (inclusive do snapshot novo) |

- O `UPDATE` é **server-side**: `searchable = false` **não** é um `updateField` e não fere a D6 do
  ADR-001 (que trata de mutabilidade por `updateField`).
- `removeField` sobre chave **já deprecada** ou **inexistente** ⇒ **404** (idempotência explícita:
  remover duas vezes é "não está lá").
- **Reativação não existe nesta onda**: a linha permanece para que um ADR futuro possa reviver o
  campo **sem perda de dado**; expor a volta é decisão nova (§9).

#### 3.5.2 Chave não reutilizável

- `addField` com `field_key` de linha **deprecada** ⇒ **409 `FIELD_KEY_RETIRED`** (distinto de
  `FIELD_KEY_EXISTS`): o cliente precisa saber que não é corrida de criação, é aposentadoria.
- Não há "renomear chave": `field_key` é imutável (ADR-001 §3.6). Campo novo = chave nova.

#### 3.5.3 Efeito sobre `searchable` e sobre o filtro

- `deprecated_at` preenchido ⇒ `searchable` **obrigatoriamente** `false` (escrito no mesmo `UPDATE`).
- O filtro do **ADR (c)** lê a allowlist da definição **efetiva**, que exclui deprecados: campo
  deprecado **não** entra no filtro nem que alguém tente religar `searchable` (religar exige
  `updateField`, que responde 404 para deprecado).

#### 3.5.4 Documento antigo com o campo preenchido

- O valor **fica** em `metadata_json` e é **devolvido sem filtro** na leitura da versão (nada de
  remoção, nada de mascaramento).
- O schema **vigente** não contém o campo ⇒ o formulário de escrita não o mostra e não o exige.
- O **snapshot da versão estampada** contém o campo com o `label`/`fieldType` da época ⇒ a UI
  renderiza o dado antigo com rótulo e tipo corretos **sem** inventar regra.
- Consequência declarada: um mesmo documento pode exibir campos que não existem mais no tipo — é o
  comportamento **correto** de C-04, não divergência de contrato.

### 3.6 Contrato de código (nomes exatos)

#### 3.6.1 `metadata/api` — serviço (adições a `DocumentTypeService`)

```java
DocumentType setParent(UUID typeId, UUID parentTypeId) throws BaseException;
SchemaSnapshot findSchemaSnapshot(UUID typeId, int schemaVersion) throws BaseException;
int schemaVersionForWrite(UUID typeId) throws BaseException;
```

- `setParent`: `null` limpa; valida tenant do pai (404), `BLOCKED` (422), ciclo (422), profundidade
  (422); bumpa +1 com cascata.
- `findSchemaSnapshot`: devolve o snapshot da versão; ausência ⇒ `404` (§3.3.3).
- `schemaVersionForWrite`: **único** método que o módulo `document` chama para estampar (F20 abaixo);
  adquire o lock de leitura de §3.7 e devolve a versão corrente; tipo de outro tenant ⇒ `404`.

#### 3.6.2 `metadata/api` — domínio (campos derivados, **sem** coluna)

| Tipo | Campo novo | Origem |
|---|---|---|
| `DocumentType` | `int schemaVersion`, `UUID parentTypeId` | colunas de `document_type` |
| `MetadataDefinition` | `LocalDateTime deprecatedAt`, `boolean inherited`, `UUID originTypeId` | coluna `deprecated_at` + resolução da CTE (`inherited`/`originTypeId` **derivados**) |

Records novos em `br.com.fusionlf.ecm.metadata.api.domain`:

```java
public record SchemaSnapshot(UUID documentTypeId, int schemaVersion, UUID parentTypeId,
                             Instant capturedAt, UUID createdBy, String schemaHash,
                             List<SchemaFieldSnapshot> fields) {}

public record SchemaFieldSnapshot(String fieldKey, String label, MetadataFieldType fieldType,
                                  boolean required, boolean multi, int ordinal, String groupKey,
                                  boolean searchable, UUID lookupTypeId, String options,
                                  Map<String, Object> valueRules, UUID originTypeId,
                                  boolean overridden) {}
```

#### 3.6.3 `document/api` — domínio

| Tipo | Campo novo |
|---|---|
| `DocumentVersion` | `Integer schemaVersion` (getter/setter) |

`DocumentVersionEntity` ganha `@Column(name = "schema_version") private Integer schemaVersion;`
(gate F14).

#### 3.6.4 Rotas novas (`DocumentTypeController`)

| Verbo | Rota | Permissão | Corpo | Resposta |
|---|---|---|---|---|
| `PUT` | `/internal/types/{id}/parent` | `TYPE_WRITE` | `{"parentTypeId":"<uuid>"\|null}` | `200` `DocumentTypeResponseDTO` |
| `GET` | `/internal/types/{id}/schema-history/{version}` | `TYPE_READ` | — | `200` `SchemaSnapshotResponseDTO` (chaves de §3.3.1) |

`DocumentTypeResponseDTO` passa a expor `schemaVersion` e `parentTypeId`; `FieldResponseDTO` passa a
expor `deprecatedAt`, `inherited` e `originTypeId`. Envelope dos DTOs é do ciclo (ADR-001 §7.3); as
**chaves do snapshot** são congeladas aqui.

#### 3.6.5 Erros (códigos congelados)

| Classe nova (`metadata/api/exception`) | HTTP | `code` |
|---|---|---|
| `SchemaParentCycleException` | `422` | `SCHEMA_PARENT_CYCLE` |
| `SchemaDepthExceededException` | `422` | `SCHEMA_DEPTH_EXCEEDED` |
| `SchemaParentBlockedException` | `422` | `SCHEMA_PARENT_BLOCKED` |
| `SchemaOverrideTypeChangeException` | `422` | `SCHEMA_OVERRIDE_TYPE_CHANGE` |
| `FieldKeyRetiredException` | `409` | `FIELD_KEY_RETIRED` |
| `TypeHasChildrenException` | `409` | `TYPE_HAS_CHILDREN` |

Todas estendem `BaseException(message, HttpStatus)` com `public static final String CODE`; o
`handleBase` (F15) passa a acrescentar `code` para elas — mesmo precedente já usado para exceções
conhecidas. **Nada aqui toca o 406 de metadado** (ADR-001 §3.5): o shape `violations[{campo,motivo}]`
segue intocado.

#### 3.6.6 `TypeChanged` (F12/F13)

```java
public TypeChanged(UUID companyId, UUID typeId, String code, String schemaHash,
                   int schemaVersion, UUID by)
```

- `schemaHash` passa a ser o `schema_hash` do snapshot (§3.3.1, regra 7) e **não** mais
  `key:type:required` — hoje dois schemas diferentes (ex.: `searchable` ligado) produzem o **mesmo**
  hash, o que é um defeito declarado.
- `idempotencyKey()` passa a `"type:" + typeId + ":schema:v" + schemaVersion` (a versão é monótona e
  única; o hash pode repetir entre versões semanticamente iguais).
- Sem consumidor hoje (F12), logo a mudança de shape é segura e **fechada** aqui — o ADR-001 §7.3
  delegou este item a B1.

### 3.7 Concorrência — a estampa corresponde às regras aplicadas

Problema congelado: se a versão fosse lida **depois** da validação, um bump concorrente poderia
commitar entre as duas leituras e o documento seria estampado com uma versão cujas regras **não**
foram as aplicadas — a explicabilidade de B1 viraria mentira.

| Caminho | Lock | Método |
|---|---|---|
| Mutação de schema (`addField`/`updateField`/`removeField`/`setParent`/`delete`) | **`PESSIMISTIC_WRITE`** (`FOR UPDATE`) na linha de `document_type` (`WHERE id = :id AND company_id = :companyId`) | `DocumentTypeRepository.lockForSchemaChange(UUID typeId, UUID companyId)` |
| Write de versão de documento (os **3** de F11/ADR-001) | **`PESSIMISTIC_READ`** (`FOR SHARE`) na mesma linha, mantido até o commit | `schemaVersionForWrite` (§3.6.1) |

- Efeito: um bump **não** commita no meio de um write de documento (o `FOR UPDATE` espera os
  `FOR SHARE` vivos), e a definição lida pelo validador é a da versão estampada.
- Custo declarado: mutação de schema espera os writes em voo do **mesmo tipo** — curto e local
  (transações de write de documento são por documento, não por tenant).
- O lock é **sempre** escopado por `company_id`: tentar lockar tipo de outro tenant responde `404`
  (anti-oráculo), nunca bloqueia nem revela.

### 3.8 Substituição declarada da cláusula §3.6 do ADR-001

O ADR-001 §3.6 escreveu: *"`removeField` **mantém o DELETE físico** de F6 **nesta onda**. O tombstone
(`deprecated_at`) é **B3 / ADR (b)** e, quando entrar, **substitui esta semântica** — esta linha
**não** pode ser citada como proibição de B3."* (mesma cláusula em §7.1).

Este ADR **exerce** essa substituição, e ela é **literal**:

1. A partir da migração de §8, `removeField` **não** apaga linha: marca `deprecated_at` e força
   `searchable = false` (§3.5.1). O `DELETE` físico de F6 **deixa de existir** para campo.
2. `deleteByType` (F8, remoção em massa na exclusão do **tipo**) **permanece** — é outra operação, e
   apagar o tipo apaga o schema inteiro, tumbas incluídas.
3. A prova `MetadataFieldTypeIT` do ADR-001 (§8, item (h) "`addField`/`removeField` seguem
   funcionando (DELETE físico)") **muda de expectativa**: a asserção passa a ser "o campo sai do
   schema efetivo e a linha continua com `deprecated_at` preenchido". Mudança **declarada**, não
   teste afrouxado.
4. **Não é emenda**: nada da interface congelada do ADR-001 é reescrito. As colunas de §3.1 do
   ADR-001 (`is_multi`, `ordinal`, `group_key`, `searchable`, `lookup_type_id`, `value_rules`), o 406
   de §3.5, a imutabilidade de §3.6 e o ponto único de §3.7 permanecem **byte-idênticos**. Este ADR
   **acrescenta** `deprecated_at` (que o ADR-001 explicitamente não criou) e **lê** o resto.

---

## 4. `depende-de` — direção declarada

| ADR | Relação | O que fica congelado pela dependência |
|---|---|---|
| **ADR-001** (`accepted`, `2ba6ec7`) | **este depende daquele** | as colunas de `metadata_definition` que o snapshot copia (`is_multi`, `ordinal`, `group_key`, `searchable`, `lookup_type_id`, `value_rules`); o shape do valor em `metadata_json` (§3.3 do ADR-001); o 406 com 7 motivos; a imutabilidade de `field_key`/`field_type`/`is_multi`/`lookup_type_id`; o ponto único `DocumentTypeValidator.validate` |
| **ADR-002** (este) | **o ADR (c) dependerá deste** | a noção de **definição vigente** (efetiva) que o índice consome: a allowlist de `searchable` do filtro é a definição **efetiva** — sem herança resolvida e sem exclusão de tumba, o ADR (c) indexaria campo que não existe mais no tipo |

- **Nenhuma aresta com o ADR (c) em sentido inverso**: este ADR **não** cria índice, não escolhe
  coluna alvo de GIN, não define filtro. A única entrega para (c) é a definição efetiva e o
  `searchable` já existente.
- **Ordem de merge** (ledger): ADR-001 `merged` → ADR-002 `in-progress` → ADR (c) `todo`. O índice já
  registra isso; a sequência de `order` (1 → 2 → 3) é o mecanismo do checker `ADR-02`.

---

## 5. Alternativas rejeitadas

| Alternativa (`RESEARCH` §) | Motivo em uma linha |
|---|---|
| **Versão dentro do `metadata_json`** (B1-ii) | `_SCHEMA` **casa** a allowlist `^[A-Z0-9_]{2,80}$` de `FieldKey` ⇒ colisão com chave de usuário **por construção**, e o dado de controle passaria a morar dentro do payload imutável que todo leitor teria de descontaminar. |
| **Só histórico, sem `schema_version` no tipo** (B1-iii) | Toda leitura do "vigente" vira `ORDER BY version DESC LIMIT 1` e continua faltando o **ponteiro** na versão do documento — a alternativa não elimina a necessidade real, só a coluna. |
| **Snapshot por diff** | Reconstruir a versão N exigiria aplicar N−1 diffs; um diff corrompido inviabiliza **todas** as versões seguintes, e o custo de leitura cresce com a idade do dado — o oposto do que C-04 quer explicar. |
| **Sem snapshot; reconstruir do schema vivo** | É exatamente o defeito atual: o schema vivo muda e o dado antigo passa a ser explicado por regra que nunca o validou (PRD §1). |
| **View materializada / cache da definição efetiva** | Invalidação em 4 caminhos de mutação + cascata; B-tree/CTE com profundidade ≤ 3 é mais barato que o risco de drift. `RESEARCH` A1-i. |
| **Múltiplos pais / mixins** (B2-ii) | Conflito de duas origens para a mesma chave exige linearização tipo C3; o schema efetivo deixa de ser **função do tipo** e passa a ser função da **ordem de visita** — custo de erro alto e nenhum RF pede. |
| **Composição sem override** (B2-iii) | Não entrega metade de RF-08; seria alias de tipo, não herança. |
| **Coluna `override_of`** | O `UNIQUE (document_type_id, field_key)` de F3 já torna override uma relação **1:1 por chave**; a coluna seria segunda fonte de verdade que pode divergir da chave. `RESEARCH` §6 item 4 recomenda sem coluna. |
| **Rastrear override só no cliente** | Sem `inherited`/`originTypeId` na resposta o PRD §6 ("override **explícito**") não é observável — por isso a marcação vem no DTO, derivada, sem coluna. |
| **Remoção física + histórico** (B3-ii) | A chave fica livre; recriar `X` com outro tipo reinterpreta todo valor `X` já gravado, e um campo removido **sem** bump posterior não tem snapshot que o explique. |
| **Remoção bloqueada por uso** (B3-iii) | Exige varredura de `metadata_json` por chave (sem índice de chave) e **contradiz** a evolução de schema; todo tipo em produção tem documento, logo o admin nunca evoluiria. |
| **Profundidade ilimitada / `depth` em coluna** | Ilimitada reabre R6 do PRD; `depth` materializado vira dado a remendar em todo re-parent. |
| **`503` ou reconstrução para versão ausente do histórico** | `503` sugere falha transitória para um defeito de integridade **não retentável**; reconstruir reinterpreta. `404` anti-oráculo + log `WARN` é o único caminho que não mente. |
| **Sync do snapshot por trigger de banco** | Duplica a regra em Java **e** PL/pgSQL (divergência garantida) e é invisível ao `SchemaAlignmentTest` — mesmo argumento que o ADR-001 usou contra trigger de validação (A2-ii). |

---

## 6. Consequências

**Positivas**

- Todo documento passa a ser **explicável**: `schema_version` estampado + snapshot imutável dão
  **uma** consulta por "quais regras valiam quando este dado foi gravado", mesmo que o tipo tenha
  mudado dez vezes depois.
- `metadata_json` **não é tocado** por nenhuma mutação de schema (nenhum `UPDATE` na coluna em §8) —
  o critério C-04 ("0 byte alterado") é estrutural, não disciplina de código.
- A chave **nunca** é reinterpretada: tumba + `UNIQUE` fecham o caminho mais curto de corrupção
  silenciosa (F3/F6).
- Herança entra **sem** tabela de junção e **sem** coluna de override: uma coluna, uma consulta,
  profundidade ≤ 3 — e o validador do ADR-001 continua com **uma** linha de leitura.
- `company_id` na tabela nova cumpre a régua §3.2.1 **sem exceção nova** (é tabela nova, sem
  backfill) — nada a registrar, nada a revisar na onda 7 por causa dela.

**Negativas (declaradas, não escondidas)**

- +1 tabela append-only e +1 linha por bump por tipo afetado: mutação de schema custa gravação
  proporcional à subárvore (≤ 3 níveis).
- Mutação de schema passa a **esperar** writes em voo do mesmo tipo (§3.7) — latência trocada por
  correção da estampa.
- `removeField` deixa de liberar a chave: o catálogo de chaves só cresce; a UI precisa oferecer
  "chave aposentada" em vez de "livre".
- Não há **supressão** de campo herdado por filho (§3.4.4): remover no filho exige remover no pai.
- Versões anteriores a C-04 ficam **sem** explicação de schema (`schemaVersion: null`) — dívida de
  dado aceita por PRD §6 decisão 2.
- Toda leitura de tipo carrega a definição efetiva: com herança a consulta deixa de ser um
  `SELECT ... WHERE document_type_id = ?` e passa a CTE — custo real, mitigado pela profundidade ≤ 3
  e pelo índice por tipo.

**Passa a ser proibido**

1. `UPDATE`/`DELETE` em `document_type_schema_history` pela aplicação (append-only; não existe
   método de serviço para isso).
2. Estampar `document_versions.schema_version` sem o lock de §3.7, ou fora da transação do write.
3. Reescrever `metadata_json` de qualquer versão ao mudar schema (continua proibido pelo PRD §7).
4. Recriar `field_key` deprecada — nem com o mesmo tipo, nem com outro.
5. Alterar `field_type`, `is_multi` ou `lookup_type_id` por override.
6. Remover fisicamente linha de `metadata_definition` no `removeField`.
7. Materializar `depth`/`is_current`/`override_of`, criar view materializada ou cache da definição
   efetiva.
8. Devolver `503` ou cair para o **schema vigente** quando a versão estampada não tem snapshot.
9. Deixar `searchable = true` em campo deprecado, ou religá-lo.
10. Criar um quarto caminho de leitura de definição fora de `DocumentTypeService.findById` /
    `attachFields`.

---

## 7. Provas exigidas na implementação

Todos em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/`, estendendo
`AbstractIT` (PostgreSQL real via Testcontainers):

| IT | O que **precisa** provar |
|---|---|
| **`MetadataSchemaVersionIT`** (obrigatório — PRD §5, RF-07, C-04) | **(a) 0 byte alterado**: capturar `sha256(metadata_json)`, `schema_version`, `updated_at` e a contagem de linhas de `document_versions` do documento **antes** de `addField` + `updateField` + `removeField` + `setParent`, e afirmar **hash/estampa/contagem idênticos depois** (é a prova literal de C-04); **(b) 0 `UPDATE` em `metadata_json`**: a coluna não muda nem por cascata de bump; **(c)** versão nova gravada **após** a mudança recebe `schema_version` **novo**, e a antiga mantém o **antigo**; **(d)** `create` de tipo grava histórico **v1** (`fields: []`) e o primeiro `addField` produz v2 com o campo no snapshot; **(e)** `patchStatus`/`update` de nome **não** bumpa; **(f)** documento **sem** tipo ⇒ `schema_version NULL`; fixture pré-C-04 (`NULL` via JDBC) lido com `schemaVersion: null`, **sem** 503 e **sem** fallback; **(g)** a leitura do `metadata_json` antigo devolve **o valor de campo deprecado preenchido** (§3.5.4). |
| **`MetadataInheritanceIT`** (obrigatório — PRD §5, RF-08, R6) | **(a)** filho herda campo do pai no `schema efetivo` e o validador **o exige** (obrigatório herdado ausente ⇒ 406 do ADR-001); **(b)** override da mesma chave vence e vem marcado (`inherited=false`, `overridden=true`, `originTypeId` do filho), sem duplicata; **(c)** override que muda `field_type`/`is_multi`/`lookup_type_id` ⇒ **422 `SCHEMA_OVERRIDE_TYPE_CHANGE`**; **(d)** ciclo (`A→B→A`) ⇒ **422 `SCHEMA_PARENT_CYCLE`** e o banco **não** tem o vínculo; **(e)** profundidade: cadeia de 3 aceita, a 4ª ⇒ **422 `SCHEMA_DEPTH_EXCEEDED`**, inclusive no re-parent de nó com filhos; **(f)** pai de **outro tenant** ⇒ **404** com corpo **byte-idêntico** ao de tipo inexistente; **(g)** pai `BLOCKED` ⇒ novo vínculo **422 `SCHEMA_PARENT_BLOCKED`**, e herança **existente** continua valendo; **(h)** `delete` de pai com filho ⇒ **409 `TYPE_HAS_CHILDREN`** (nunca 500); **(i)** campo removido (tumba) no pai **sai** do efetivo do filho, e o filho bumpa de versão; **(j)** ordem efetiva = `(ordinal, field_key)`; **(k)** `updateField`/`removeField` de chave que só existe no pai ⇒ **404**; **(l)** leitura com ciclo gravado por JDBC **não** estoura (`CYCLE`/corte de profundidade). |
| **`MetadataSchemaHistoryIT`** (novo — B1/b do §2) | **(a)** shape do snapshot com **exatamente** as chaves de §3.3.1 (asserção de conjunto de chaves, não só presença) e ordem de `fields`; **(b)** `schema_hash` = `sha256` canônico (§3.3.1, regra 7) e muda quando `searchable`/`ordinal`/`value_rules` mudam — o hash de F13 **não** mudava; **(c)** append-only: `PUT`/`DELETE` do histórico **não** existem na API e as linhas permanecem byte-idênticas após bumps; **(d)** backfill: tipo existente tem v1 após a migração, com os campos vivos da época; **(e)** versão estampada **sem** linha no histórico (linha apagada por JDBC) ⇒ `GET /schema-history/{v}` **404**, corpo igual ao de tipo inexistente, **sem** cair para o schema vigente, e log `WARN schema_action=snapshot_missing`; **(f)** tipo de **outro tenant** ⇒ 404 anti-oráculo; **(g)** cascata: mudar o pai cria linha de histórico para **o pai e para o filho**, cada uma com o seu snapshot; **(h)** nenhuma linha de outro tenant é devolvida (todas as leituras filtram `company_id`). |
| **`DocumentTypeControllerIT`** (revisado — PRD RF-12) | As **duas** rotas novas com contrato real (não mock-only): `PUT /{id}/parent` (200/404/422), `GET /{id}/schema-history/{version}` (200/404), `@HasPermission` presente, e os DTOs de tipo/campo expondo `schemaVersion`/`parentTypeId` e `deprecatedAt`/`inherited`/`originTypeId`. |
| **`MetadataFieldTypeIT`** (ADR-001, item (h) revisado) | `removeField` agora deixa a linha com `deprecated_at` preenchido e `searchable=false`, o campo some do efetivo, e `addField` da mesma chave ⇒ **409 `FIELD_KEY_RETIRED`**. Mudança de expectativa **declarada** em §3.8.3. |

Gate estático obrigatório, sem IT novo: **`SchemaAlignmentTest`** verde para as **4** colunas novas
(`document_type.schema_version`, `document_type.parent_type_id`, `metadata_definition.deprecated_at`,
`document_versions.schema_version`) e para a entidade nova do histórico, **com** os pinos de
`CRITICAL_COLUMNS` acrescentados na mesma rodada (`:98-99,104`). `metadata_json` **não** entra em
nenhum teste de escrita deste ADR — nenhum caminho aqui o altera.

---

## 8. Migração

Duas migrations no mesmo dia (**2026-11-11**, início de C-04), porque a coluna nova vive na tabela de
outro módulo (§3.3.4). Versões globais distintas, ordem obrigatória de aplicar: metadata **antes** de
document.

### 8.1 `backend/metadata/dbupdate/src/main/resources/db/migration/metadata/V20261111001__metadata_schema_version_and_inheritance.sql`

Objetos (DDL de §3.1–§3.3):

1. `ALTER TABLE document_type ADD COLUMN IF NOT EXISTS schema_version INTEGER NOT NULL DEFAULT 1;`
2. `ALTER TABLE document_type ADD COLUMN IF NOT EXISTS parent_type_id UUID;`
3. Constraints nomeadas (nunca as geradas): `ck_document_type_schema_version`,
   `ck_document_type_parent_not_self`, `fk_document_type_parent`
   (`FOREIGN KEY (parent_type_id) REFERENCES document_type(id) ON DELETE RESTRICT`).
4. `CREATE INDEX IF NOT EXISTS idx_document_type_parent_type_id ON document_type(parent_type_id);`
5. `ALTER TABLE metadata_definition ADD COLUMN IF NOT EXISTS deprecated_at TIMESTAMPTZ;`
6. `CREATE TABLE IF NOT EXISTS document_type_schema_history (...)` com PK
   `pk_document_type_schema_history`, FKs `fk_document_type_schema_history_type`
   (`ON DELETE CASCADE`) e `fk_document_type_schema_history_company`
   (`REFERENCES company(id) ON DELETE RESTRICT`), `ck_document_type_schema_history_version`,
   `ck_document_type_schema_history_snapshot` (`jsonb_typeof(snapshot) = 'object'`),
   `ck_document_type_schema_history_hash`.
7. `CREATE INDEX IF NOT EXISTS idx_document_type_schema_history_company ON document_type_schema_history(company_id);`
8. **Backfill v1** (dado derivado, idempotente):
   `INSERT INTO document_type_schema_history (document_type_id, schema_version, company_id, snapshot, schema_hash, created_at, created_by) SELECT ... FROM document_type dt LEFT JOIN metadata_definition md ON md.document_type_id = dt.id AND md.deprecated_at IS NULL ... ON CONFLICT (document_type_id, schema_version) DO NOTHING;`
   — snapshot = `jsonb_build_object('schemaVersion', 1, 'documentTypeId', dt.id, 'parentTypeId',
   NULL, 'capturedAt', <ISO do `NOW()`>, 'fields', <agregação ordenada por `(ordinal, field_key)`
   dos campos vivos com **todas** as chaves de §3.3.1>)`; `created_by = NULL`; tipo sem campo gera
   `fields: []`. O `schema_hash` do backfill segue a regra 7 de §3.3.1 (calculado sobre a mesma
   lista canônica) — se a expressão SQL não reproduzir o hash do Java **exatamente**, o backfill
   grava o hash calculado em SQL e o IT (b) de `MetadataSchemaHistoryIT` falha alto: divergência não
   silenciosa.
9. **Nenhum** `UPDATE` em `metadata_definition` (as linhas existentes já são vivas, `deprecated_at`
   nasce `NULL`) e **nenhum** `UPDATE` em `document_versions`.

### 8.2 `backend/document/dbupdate/src/main/resources/db/migration/document/V20261111002__document_version_schema_version.sql`

1. `ALTER TABLE document_versions ADD COLUMN IF NOT EXISTS schema_version INTEGER;`
2. `ALTER TABLE document_versions ADD CONSTRAINT ck_document_versions_schema_version
   CHECK (schema_version IS NULL OR schema_version >= 1);`
3. **Nenhum** backfill (`NULL` = anterior a C-04, §3.3.4).

### 8.3 Regras respeitadas

- `spring.jpa.hibernate.ddl-auto=none` **preservado**; `classpath:db/migration/metadata` e
  `classpath:db/migration/document` já estão em `spring.flyway.locations`
  (`application.properties:3-4`).
- **Nunca** editar `V20260910002__create_metadata.sql` nem `V20260910003__create_document.sql`
  (aplicadas): tudo entra como `ALTER TABLE ... ADD COLUMN IF NOT EXISTS` / `CREATE TABLE IF NOT
  EXISTS` em arquivo novo.
- **Precondição dura (F18)**: `V20261111001` **assume** as colunas do ADR-001 (`value_rules`,
  `searchable`, `ordinal`, `group_key`, `lookup_type_id`, `is_multi`) criadas por
  `V20261029001__metadata_rich_fields.sql`. Se C-03 ainda não tiver landado, o backfill **quebra na
  hora** — é dependência declarada da aresta C-04→C-03, não flexibilidade a improvisar.
- **Numeração**: qualquer migration adicional de C-03 precisa de versão **< 20261111001**; a de
  documento aqui é `20261111002` (versões Flyway são globais, não por módulo).
- **Gate**: `SchemaAlignmentTest` verde (`mvn test`) **antes** de qualquer IT ou boot — regra do
  `.agents/rules/db-migration-flyway.md`.
- **`ON DELETE CASCADE`** no histórico só é seguro porque a remoção de tipo é barrada por
  `TYPE_HAS_CHILDREN` (filho) e pela FK/uso (documento). Declarado, não presumido.

---

## 9. Não-escopo

### 9.1 Do ADR (a) — A\* (modelo de campo e validação)

Nada de `MetadataFieldType`, `value_rules`, `is_multi`, `ordinal`, `group_key`, `lookup_type_id`,
`searchable` (coluna), shape do 406 ou `updateField` é alterado aqui. Este ADR **lê** a interface do
ADR-001 e acrescenta **uma** coluna (`deprecated_at`), exatamente como o ADR-001 delegou.

### 9.2 Do ADR (c) — C\* (índice e filtro)

Fora: coluna alvo do GIN, `jsonb_ops` × `jsonb_path_ops`, corte por tenant no índice, semântica de
"versão corrente" no filtro, shape do filtro por cardinalidade e status da recusa de campo não
pesquisável. A única aresta entregue é a **definição efetiva** (com tumba excluída) que o ADR (c)
consome como allowlist — nenhum índice é criado aqui.

### 9.3 Outros não-escopos

- **Reescrever, migrar ou revalidar `metadata_json`** de qualquer versão (PRD §6 decisão 2 e §7).
- **Supressão de campo herdado por filho** (§3.4.4): remover no filho ≠ esconder o do pai.
- **Reativação de campo deprecado**: a linha fica para um ADR futuro; expor a volta é decisão nova.
- **Versionamento MAJOR/MINOR de documento** (C-06): aqui versiona-se o **schema do tipo**.
- **UI**: editor de tipo com árvore de herança, marca de "herdado/sobrescrito", lista de versões e
  diff entre snapshots — pertence ao SPEC/PLAN de C-04; este ADR congela apenas as chaves do
  snapshot e os campos derivados do DTO.
- **Permissões** (`TYPE_READ`/`TYPE_WRITE`/`TYPE_DELETE`/`TYPE_BLOCK`) e L1/L2: intocados; herança e
  versão **não** são permissão.
- **`patchStatus`/`BLOCKED` como bloqueio de escrita de documento**: F2 mostra que `BLOCKED` é inerte
  hoje; dar-lhe efeito no write é decisão própria (não desta).
- **Datas, esforços, confiança e ordem de ondas** do roadmap: nenhuma janela é alterada.
- **Rastrear `schemaHash` fora do `TypeChanged`** (ex.: expor em DTO/endpoint): decidido só o que
  §3.6.6 congelou.
