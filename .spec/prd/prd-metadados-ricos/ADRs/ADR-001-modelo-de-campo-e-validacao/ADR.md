# ADR-001 — Modelo de campo rico e validação de metadado (C-03)

> Unidade de decisão: 1 ADR = 1 branch = 1 PR (merge humano).
> **Aviso de realidade deste repositório**: `git remote -v` é **vazio** nesta rodada — não há
> remote, logo push, PR e URL de compare **não são operáveis**. A coluna `branch` do
> `ADR-INDEX.md` registra o nome **planejado**; **nenhuma linha do ledger afirma que a branch
> existe**. O rito volta a valer quando houver remote.

- **Decisão**: o schema de um tipo de documento passa a descrever o campo rico por **colunas
  dedicadas** em `metadata_definition` (`is_multi`, `ordinal`, `group_key`, `searchable`,
  `lookup_type_id`) mais **uma** JSONB dependente de tipo (`value_rules`, com `default`/`regex`/
  `min`/`max`); a validação do **valor** acontece **só na aplicação**, num único ponto de entrada
  (`DocumentTypeValidator.validate`), com `CHECK` de banco limitado ao que **não** depende de outra
  linha; multi-valor é **array JSONB sob a chave** com `is_multi` como modificador de
  cardinalidade; lookup é **flag** (`lookup_type_id` FK `ON DELETE RESTRICT` para `document_type`),
  não um quinto tipo; `metadata_definition` **permanece sem `company_id`** (EX-01); e metadado
  inválido responde **406** com `violations: [{campo, motivo}]`.
- **Motivo**: hoje o servidor **não valida valor** de metadado (F7) — só confere se a chave
  obrigatória existe e se o JSON é bem formado. A regra que falta é **dado de outra linha**
  (`metadata_definition`), então nem `CHECK` nem coluna podem expressá-la; e o erro que existe é
  um literal `METADATA_INVALID` sem lista de campos (F7/F9). Sem essa decisão, C-03 não entrega
  RF-01/RF-03/RF-06 e C-04/C-05 ficam sem base (o índice de C-05 consome `searchable`, criado aqui).
- **Alternativas descartadas**: `definition_json` total (A1-ii), tabela filha de opções/regras
  (A1-iii), validação por trigger ou por `pg_jsonschema` (A2-ii/A2-iii), chave repetida para
  multi-valor (A3-ii), tabela filha de valores (A3-iii), lookup sem FK (A4-ii), lookup apontando
  para outra definição (A4-iii) e `company_id` em `metadata_definition` (A5-ii). Uma linha de
  motivo cada em **§5**; base no `RESEARCH.md` §2.
- **depende-de**: **nenhum ADR**. Depende do PRD `prd-metadados-ricos` (aprovado 2026-10-26, §16)
  e do `RESEARCH.md` deste PRD (2026-10-27 — recomendações **A1..A5**, §2). **Este ADR é
  pré-requisito do ADR (c)**: o índice GIN do ADR (c) só tem allowlist porque a coluna
  `searchable` é criada aqui.
- **Interface congelada**: **§3** (DDL das colunas novas, shape de `value_rules`, shape do valor
  no `metadata_json`, contrato de lookup, shape do 406, assinatura de `updateField` e o ponto
  único de validação).
- **Fora desta decisão**: **§7** (versionamento de schema e herança = ADR (b); índice GIN e filtro
  = ADR (c); reescrita de `metadata_json`; UI; permissões).
- **Status**: `accepted` (merge local em 2026-10-27, commit 2ba6ec7)

---

## 1. Contexto e evidência verificada

Fatos conferidos por leitura direta do repositório em **2026-10-27** (independente de o
`RESEARCH.md` já os citar — aqui são a base literal da decisão):

| # | Fato | Onde |
|---|---|---|
| F1 | `MetadataFieldType` tem **4** valores: `TEXT`, `NUMBER`, `DATE`, `ENUM` — sem `BOOLEAN`, sem cardinalidade, sem lookup | `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/domain/MetadataFieldType.java:3-8` |
| F2 | `metadata_definition` = `id, document_type_id, field_key, label, field_type, is_required, options, created_at, updated_at`; **não tem `company_id`** nem qualquer coluna de ordem/grupo/pesquisa/lookup/regras | `backend/metadata/dbupdate/src/main/resources/db/migration/metadata/V20260910002__create_metadata.sql:28-39` |
| F3 | O conjunto de tipos está **pinado por `CHECK` inline** com os 4 literais — incluir `BOOLEAN` exige DDL | `V20260910002__create_metadata.sql:33` |
| F4 | `document_type` é a raiz do isolamento: `company_id NOT NULL REFERENCES company(id)` + `UNIQUE (company_id, code)` + índice | `V20260910002__create_metadata.sql:10,18,21` |
| F5 | Não existe ordem de campo: `findByType` ordena por `d.key ASC`; `addField`/`removeField` são as **únicas** mutações de campo | `backend/metadata/impl/.../repository/MetadataDefinitionRepository.java:20-24`; `DocumentTypeServiceImpl.java:241-286` |
| F6 | `removeField` faz **DELETE físico** (sem tombstone) | `backend/metadata/impl/.../service/DocumentTypeServiceImpl.java:269-278` |
| F7 | A validação do **valor** não existe: o validador só confere JSON bem formado e presença de chave obrigatória, e o erro é um literal sem lista de campos | `backend/document/impl/.../adapter/MetadataDocumentTypeValidator.java:43-49` |
| F8 | São **3** chamadas de validação no write, em **2** serviços: upload, nova versão e versão só-metadado | `DocumentServiceImpl.java:168`; `DocumentVersionServiceImpl.java:115,170` |
| F9 | O erro de metadado é **422**, não 406 | `backend/document/api/.../exception/MetadataInvalidException.java:14` |
| F10 | Nenhum handler do repo devolve 406; `handleBase` devolve `{message, status}` e só acrescenta chave extra para exceções conhecidas | `backend/security/impl/.../web/advice/GlobalExceptionHandler.java:205,339-344` |
| F11 | `SchemaAlignmentTest` compara coluna de entidade × coluna de migration e **parseia `CREATE TABLE` e `ALTER TABLE ... ADD COLUMN`**; fixa `metadata_definition(field_key, field_type, is_required)` como pino de regressão | `backend/bootstrap/src/test/.../schema/SchemaAlignmentTest.java:98,441-452,544-545` |
| F12 | `updateField` **não existe** nem no serviço nem na rota: as rotas de campo são `POST /{id}/fields` e `DELETE /{id}/fields/{key}` | `backend/metadata/api/.../service/DocumentTypeService.java:27,29`; `backend/metadata/web/internal/.../controller/DocumentTypeController.java:182,201` |
| F13 | `metadata_json` é `JSONB NOT NULL DEFAULT '{}'` em `document_versions`, que **não tem `company_id`** | `backend/document/dbupdate/.../document/V20260910003__create_document.sql:57` |
| F14 | O alvo do lookup mora em `documents`: `company_id NOT NULL`, `document_type_id REFERENCES document_type ON DELETE RESTRICT`, `deleted_at TIMESTAMPTZ NULL` | `V20260910003__create_document.sql:27-28,35` |
| F15 | `document/api` **já depende** de `atlas-ecm-metadata-api` — vocabulário de metadado pode viver em `metadata/api` sem criar dependência nova | `backend/document/api/pom.xml:41` |
| F16 | `options` é `TEXT` **opaco**: o validador de schema só exige "não vazio em ENUM" e "vazio fora de ENUM"; **nenhum** formato é congelado em lugar nenhum | `backend/metadata/impl/.../validation/MetadataSchemaValidator.java:46-52` |

---

## 2. Decisão

| # | Pergunta | Decisão (congelada) |
|---|---|---|
| D1 (A1) | Como o schema descreve o campo rico | **Colunas dedicadas** para o que é predicado/ordem/invariante + **uma** JSONB (`value_rules`) para o payload dependente de tipo (§3.1/§3.2). **Sem** `definition_json` total e **sem** tabela filha. |
| D2 (A2) | Onde valida em runtime | **Só na aplicação**, nos **3** pontos de escrita que já chamam a porta (F8) — a porta é o **único** ponto de entrada e não muda de assinatura. `CHECK` de banco só para invariantes de **linha única** (§3.1); o que depende de outra linha ou de payload **fica fora** do `CHECK` (§3.1.1). |
| D3 (A3) | Multi-valor | **Array JSONB sob a chave** + `is_multi BOOLEAN`. Valor escalar em campo multi ⇒ **recusa 406 `SHAPE_INVALID`** (sem coerção); array em campo simples ⇒ mesma recusa (§3.3). |
| D4 (A4) | Lookup entre tipos | `lookup_type_id UUID NULL REFERENCES document_type(id) ON DELETE RESTRICT` **na definição** + **UUID como string** no JSONB, validado no write. Lookup é **flag** (`lookup_type_id IS NOT NULL`), **não** valor de `MetadataFieldType` (§3.4). |
| D5 (A5) | Isolamento de `metadata_definition` | **Sem `company_id`** (exceção EX-01, **§4**). Toda leitura/escrita de definição atravessa `document_type` carregando `company_id`; provado por `MetadataDefinitionTenantIT`. |
| D6 | Status e forma do erro | Metadado inválido ⇒ **406** com `violations: [{campo, motivo}]`, `motivo` de enum fechado de **7** valores (§3.5). `422` **permanece** para erro de **definição** (`MetadataSchemaException`) — Q-01 mudou só o erro de valor. |
| D7 | `searchable` | Coluna `BOOLEAN NOT NULL DEFAULT FALSE` na definição. **Consumidor é do ADR (c)** — aqui só se congela a coluna, o default e o fato de ela ser mutável por `updateField`. |
| D8 | `updateField` | Passa a existir e é a **única** via de alteração de campo; `addField`/`removeField` permanecem. `field_key` é **imutável**; `field_type`, `is_multi` e `lookup_type_id` também (§3.6). |
| D9 | `default` materializado? | **Não**: o servidor **não** injeta default no `metadata_json` nesta onda. O default é pré-preenchimento de UI + base do formulário. Materializar é **decisão nova** (§7). |

---

## 3. Interface congelada

Alterar qualquer item abaixo é **nova decisão** (novo ADR), não ajuste de implementação.

### 3.1 DDL das colunas novas — `metadata_definition`

| Coluna | Tipo SQL | Nulabilidade | Default | Invariante |
|---|---|---|---|---|
| `is_multi` | `BOOLEAN` | `NOT NULL` | `FALSE` | modificador de **cardinalidade**; não é valor de `field_type` |
| `ordinal` | `INTEGER` | `NOT NULL` | `0` | `CHECK (ordinal >= 0)`; ordem = `(ordinal ASC, field_key ASC)` |
| `group_key` | `VARCHAR(60)` | `NULL` | — | `CHECK (group_key IS NULL OR group_key ~ '^[A-Z0-9_]{2,60}$')` |
| `searchable` | `BOOLEAN` | `NOT NULL` | `FALSE` | elegibilidade de filtro (consumidor: ADR (c)) |
| `lookup_type_id` | `UUID` | `NULL` | — | `REFERENCES document_type(id) ON DELETE RESTRICT` + `CHECK (lookup_type_id IS NULL OR field_type = 'TEXT')` |
| `value_rules` | `JSONB` | `NOT NULL` | `'{}'` | `CHECK (jsonb_typeof(value_rules) = 'object')` |

Consequências congeladas do DDL:

- `field_type` passa a aceitar **5** literais: `TEXT`, `NUMBER`, `DATE`, `ENUM`, `BOOLEAN`. O
  `CHECK` inline de F3 (`metadata_definition_field_type_check`) é **substituído**, não editado.
- `ordinal` é **por tipo** e **não é único**: empate é desfeito por `field_key` — o que preserva
  exatamente o comportamento atual de F5 (`ORDER BY key ASC`) nas linhas existentes, que recebem
  `0`, sem backfill ambíguo. Unicidade de `ordinal` é **proibida** (drag-and-drop geraria
  duplicata transitória).
- `options` **não muda** de forma nem de tipo (F16): continua `TEXT` opaco e só é exigido em
  `ENUM`. Validação de pertinência ao vocabulário do ENUM **não** entra nesta onda (§7).
- Lookup só é declarável em campo `TEXT` — é o tipo em que o valor é o UUID **como string**.
- Nenhuma constraint nova usa `NOT VALID`: todas são satisfeitas pelos defaults nas linhas
  existentes (`ordinal=0`, `group_key=NULL`, `lookup_type_id=NULL`, `value_rules='{}'`,
  `field_type` antigo ⊂ conjunto novo), logo não há revalidação retroativa a temer. `NOT VALID`
  fica como mecanismo registrado para o caso de uma constraint futura que linhas antigas não
  satisfaçam (`RESEARCH` §2 A2-ii).

**Migração correspondente** (nome congelado em §9):

```sql
ALTER TABLE metadata_definition
    ADD COLUMN IF NOT EXISTS is_multi       BOOLEAN      NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS ordinal        INTEGER      NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS group_key      VARCHAR(60),
    ADD COLUMN IF NOT EXISTS searchable     BOOLEAN      NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS lookup_type_id UUID,
    ADD COLUMN IF NOT EXISTS value_rules    JSONB        NOT NULL DEFAULT '{}'::jsonb;

ALTER TABLE metadata_definition
    DROP CONSTRAINT IF EXISTS metadata_definition_field_type_check;
ALTER TABLE metadata_definition
    ADD CONSTRAINT ck_metadata_definition_field_type
    CHECK (field_type IN ('TEXT','NUMBER','DATE','ENUM','BOOLEAN'));

ALTER TABLE metadata_definition
    ADD CONSTRAINT ck_metadata_definition_ordinal   CHECK (ordinal >= 0),
    ADD CONSTRAINT ck_metadata_definition_group_key
        CHECK (group_key IS NULL OR group_key ~ '^[A-Z0-9_]{2,60}$'),
    ADD CONSTRAINT ck_metadata_definition_lookup_type
        CHECK (lookup_type_id IS NULL OR field_type = 'TEXT'),
    ADD CONSTRAINT ck_metadata_definition_value_rules
        CHECK (jsonb_typeof(value_rules) = 'object'),
    ADD CONSTRAINT fk_metadata_definition_lookup_type
        FOREIGN KEY (lookup_type_id) REFERENCES document_type(id) ON DELETE RESTRICT;

CREATE INDEX IF NOT EXISTS idx_metadata_definition_type_ordinal
    ON metadata_definition(document_type_id, ordinal, field_key);
CREATE INDEX IF NOT EXISTS idx_metadata_definition_lookup_type_id
    ON metadata_definition(lookup_type_id);
```

#### 3.1.1 O que fica **fora** do `CHECK` (e por quê)

`CHECK` no PostgreSQL é **imutável** e **não enxerga outra linha nem outra tabela**
(`ddl-constraints.html`, verificado no `RESEARCH` §2/A2). Ficam fora, por decisão:

| Regra | Por que não cabe em `CHECK` |
|---|---|
| obrigatório ausente, tipo do valor, `regex`, `min`/`max`, forma escalar × array | o **valor** mora em `document_versions.metadata_json` (F13) — outra tabela; o `CHECK` de `metadata_definition` não a alcança |
| existência/tenant/READ do documento alvo de lookup | cross-row (`documents`, F14) **e** depende de estado de ACL — não é condição imutável |
| `min <= max` quando ambos existem em `value_rules` | comparação tipada por `field_type`: `->>'min'` é texto e o cast muda por tipo (`numeric` × `date`); expressá-la exigiria `CAST` que estoura em tempo de DDL. Fica na aplicação, no write da **definição** |
| pertinência de valor ENUM a `options` | `options` é opaco (F16); sem formato congelado não há regra determinística (§7) |

Defesa declarada: um `INSERT`/`UPDATE` **fora da aplicação** (script, migração, integração futura)
pode gravar valor inválido. É o preço nomeado de D2 — o que o banco garante é o **formato da
definição** (linha única), nunca o do valor.

### 3.2 Shape do JSONB `value_rules`

Objeto JSON; `{}` é o estado vazio. Chaves permitidas — **exatamente** estas, nenhuma outra:

```json
{
  "default": <escalar do tipo declarado, ou array dele quando is_multi=true>,
  "regex": "<regex ECMAScript/Java>",
  "min": <número quando field_type=NUMBER | "YYYY-MM-DD" quando field_type=DATE>,
  "max": <número quando field_type=NUMBER | "YYYY-MM-DD" quando field_type=DATE>
}
```

Regras congeladas (validadas no **write da definição**, erro `422`/`MetadataSchemaException`):

1. Chave desconhecida ⇒ recusa. `null` como valor de chave ⇒ chave **ausente** (não é regra).
2. `regex` só em `field_type='TEXT'` **e** `lookup_type_id IS NULL`.
3. `min`/`max` só em `NUMBER` (número) ou `DATE` (`YYYY-MM-DD`); `min <= max` quando ambos.
4. `default` do mesmo tipo JSON do campo: `TEXT`/`DATE`/`ENUM` ⇒ string (`DATE` = `YYYY-MM-DD`); `NUMBER` ⇒ número; `BOOLEAN` ⇒ booleano JSON (`true`/`false`, **não** `"true"`); em `is_multi=true` ⇒ **array** desses escalares.
5. `is_multi=true` aplica `regex`/`min`/`max` **a cada elemento**; a lista vazia é válida
   (satisfaz campo não obrigatório).
6. `default` **não** é materializado pelo servidor (D9).

### 3.3 Shape do valor no `metadata_json` (A3)

Duas formas, e **só** duas — a cardinalidade da definição decide qual é legal:

| `is_multi` | Forma congelada | Exemplo |
|---|---|---|
| `false` | `{"<field_key>": <escalar do tipo>}` | `{"CPF":"12345678901"}`, `{"ATIVO":true}`, `{"VALOR":10.5}`, `{"EMISSAO":"2026-10-29"}` |
| `true` | `{"<field_key>": [<escalar>, ...]}` | `{"TAGS":["a","b"]}`, `{"ANEXOS":[]}` |

Regras congeladas:

- **Escalar em campo multi ⇒ recusa** (`406`, `motivo = SHAPE_INVALID`). **Não há coerção**
  (`"v"` → `["v"]` é proibido): coerção esconderia erro de cliente e tornaria ambíguo o shape do
  predicado `@>` que o ADR (c) vai congelar; o ECM tem de gravar o que foi enviado.
- **Array em campo simples ⇒ recusa**, mesmo motivo. Simetria explícita, para que a validação não
  dependa de qual lado o cliente errou.
- `null` como **valor da chave** equivale a **chave ausente**: obrigatório ⇒ `REQUIRED_MISSING`;
  opcional ⇒ ignorado sem violação.
- Ordem e duplicatas do array são **preservadas** no armazenamento; o servidor não ordena nem
  deduplica. Consequência declarada para o ADR (c): `@>` é semântica de conjunto (ordem e
  repetição não significam nada no filtro) — o dado guarda mais do que o índice consulta.
- `field_key` segue normalizado por `^[A-Z0-9_]{2,80}$` (F: `FieldKey.java:16`) — nenhuma chave de
  controle é introduzida no `metadata_json` nesta onda (isso é B1-ii, recusado no ADR (b)).

### 3.4 Lookup — definição, valor e ACL (A4)

- **Definição**: `lookup_type_id` = tipo **alvo** do lookup (o tipo do documento referenciado).
  Sem coluna nova em `documents`; a FK protege o **schema** (`ON DELETE RESTRICT` impede apagar
  um tipo que é alvo de lookup — F14 já usa `RESTRICT` para `documents.document_type_id`).
- **Valor**: UUID **como string** no `metadata_json`, sob as mesmas duas formas de §3.3
  (`{"K":"<uuid>"}` ou `{"K":["<uuid>", ...]}`).
- **Validação no write** (nos 3 pontos de F8), por elemento:
  1. parse como `UUID` — falha ⇒ `motivo = TYPE_MISMATCH`;
  2. existe linha em `documents` com `id = :alvo` **e** `company_id = :tenantCorrente` **e**
     `document_type_id = lookup_type_id` — falha ⇒ `motivo = LOOKUP_NOT_FOUND`;
  3. o **ator tem READ (L2) no documento alvo** — falha ⇒ **mesmo** `motivo = LOOKUP_NOT_FOUND`.
- **`deleted_at` não participa do predicado**: alvo soft-deleted continua referência válida
  (histórico) e um documento restaurado não invalida valor já gravado. Declarado, não inferido.
- **ACL — decisão explícita (a pergunta da delegação)**: **sim, o write valida READ no alvo.**
  Motivo: sem isso, um ator que adivinha um UUID descobre, pela diferença entre "aceito" e
  "recusado", se aquele documento existe no seu tenant e é daquele tipo — oráculo de existência,
  proibido por `.agents/rules/security-standard.md` §3.2.4. Com a checagem de READ, os três
  fracassos (não existe × outro tenant × tipo errado × sem READ) **colapsam no mesmo**
  `LOOKUP_NOT_FOUND`, `406`, corpo byte-idêntico — nada distingue "não é seu" de "não existe".
  Nunca `403`, nunca `404` de recurso.
  - **Onde**: dentro do validador de valor, no adapter `document/impl` (que já conhece
    `documents` e o resolvedor de ACL de nó) — **não** em controller, **não** em `metadata`.
  - **Mecanismo**: o mesmo L2 já usado na leitura de documento — **com a remissão do
    [ADENDO-03](ADENDO-03-acl-alvo-soft-deleted.md)**: para alvo **soft-deleted** existe **um** caminho
    aditivo (`AclGate.loadIncludingDeletedTarget` + `documentChainIncludingDeleted`), porque a leitura
    padrão do alvo filtra `deleted_at` e devolveria `404`. A política não muda (mesmo gate, mesmo
    builder, mesma matriz de `503`); "nenhum caminho novo" passa a significar "nenhuma **política**
    nova". Sem READ ⇒ `false`, sem exceção.
- **Leitura**: a resolução do **rótulo** do alvo só acontece se o leitor tiver READ no alvo; sem
  READ, devolve o **id opaco** — nunca `404`/`403` (mesma regra anti-oráculo). Referência
  histórica não é revalidada (PRD decisão 2).
- **Porta congelada** (invertida, mesmo padrão de `PersonalNodeAwareness`):
  `br.com.fusionlf.ecm.metadata.api.port.MetadataLookupResolver`
  `boolean canReference(UUID targetDocumentId, UUID lookupTypeId, UUID companyId);`
  implementação `DocumentLookupResolver` em `document/impl`. `false` ⇒ `LOOKUP_NOT_FOUND`.

### 3.5 Erro de metadado inválido — 406 congelado

```json
{
  "message": "METADATA_INVALID",
  "status": 406,
  "code": "METADATA_INVALID",
  "violations": [
    { "campo": "CPF",   "motivo": "REQUIRED_MISSING" },
    { "campo": "VALOR", "motivo": "BELOW_MIN" }
  ]
}
```

- **Status HTTP**: `406 Not Acceptable` (Q-01, §16 do PRD). A mudança é de
  `MetadataInvalidException` (F9: `422`) + um ramo em `handleBase` (F10: `code` + `violations`,
  como `UserInactiveException` já faz com `code`). `baseException` genérica **não** ganha lista.
- **Chaves do objeto de violação**: **exatamente** `campo` e `motivo` — sem terceira chave (nem
  índice de elemento) nesta onda. `campo` = `field_key`; `motivo` = literal do enum fechado.
- **Enum `motivo`** (7 valores, fechado): `REQUIRED_MISSING` · `SHAPE_INVALID` · `TYPE_MISMATCH` ·
  `LOOKUP_NOT_FOUND` · `REGEX_MISMATCH` · `BELOW_MIN` · `ABOVE_MAX`.
- **Cardinalidade**: **no máximo uma** violação por `campo`, aplicando a **primeira** regra que
  falha nesta precedência: `REQUIRED_MISSING` → `SHAPE_INVALID` → `TYPE_MISMATCH` →
  `LOOKUP_NOT_FOUND` → `REGEX_MISMATCH` → `BELOW_MIN` → `ABOVE_MAX`.
- **Ordem da lista**: `(ordinal ASC, field_key ASC)` da definição — determinística, sem depender
  da ordem das chaves no JSON enviado.
- **Sem eco de dado**: o corpo **nunca** repete o valor submetido (nem o que falhou), só a chave e
  o motivo. Sem PII no log e sem refletir payload (`.agents/rules/security-standard.md` §3.1.9 e
  §3.1.16).
- **`422` permanece** para erro de **schema/definição** (`MetadataSchemaException` — F: `:14`) e
  para as recusas de arquivo `FIELD_*` de §3.6. `406` é **só** metadado de documento.

### 3.6 `updateField` — assinatura, rota e imutabilidade (D8)

```java
MetadataDefinition updateField(UUID typeId, String key, MetadataDefinition field) throws BaseException;
```

- **Rota**: `PUT /internal/types/{id}/fields/{key}` · `@HasPermission("TYPE_WRITE")` · corpo
  `FieldSaveDTO` · `200` + `FieldResponseDTO`. Violação de imutabilidade ⇒ **`409`** com
  `code = "FIELD_IMMUTABLE"` (conflito entre pedido e estado atual, como `FieldKeyExistsException`
  já usa `409`); definição inválida ⇒ **`422`**; tipo/campo inelegível ⇒ **`404`** anti-oráculo.
- **Imutável** (nunca por `updateField`, nem por `addField` depois de criado): `field_key`
  (identidade — é o path; corpo com `key` divergente, após `FieldKey.normalize`, ⇒ `422`
  `FIELD_KEY_IMMUTABLE` — par de códigos fixado no [ADENDO-01](ADENDO-01-codigo-field-key.md)), `field_type`, `is_multi`, `lookup_type_id` (⇒ **409**). Motivo comum: cada um deles
  **reinterpreta valor já gravado** sob outra regra (é a corrupção que o PRD §6 decisão 2 proíbe);
  mudá-los é criar campo novo com outra chave.
- **Mutável**: `label`, `is_required`, `options`, `value_rules`, `ordinal`, `group_key`,
  `searchable`. `searchable` pode ser ligado **retroativamente** em tipo com documentos: a flag
  não reescreve valor nenhum, só passa a autorizar o filtro do ADR (c); não há bloqueio nem aviso.
- `updateField` **não** revalida `metadata_json` de versão alguma (PRD decisão 2).
- `addField` mantém `field_key` normalizada e o `UNIQUE (document_type_id, field_key)` de F2;
  campo novo nasce `is_required=false`, `searchable=false`, `ordinal=0`, `value_rules='{}'`
  (PRD decisão 3) salvo o que o DTO declare.
- `removeField` **mantém o DELETE físico** de F6 **nesta onda**. O tombstone (`deprecated_at`) é
  **B3 / ADR (b)** e, quando entrar, substitui esta semântica — esta linha **não** pode ser citada
  como proibição de B3.

### 3.7 Ponto único de validação (D2)

- **Porta inalterada**: `DocumentTypeValidator.validate(UUID documentTypeId, String metadataJson,
  UUID companyId)` (`document/api/.../port/DocumentTypeValidator.java:7`). **Único** ponto de
  entrada; os **3** pontos de F8 continuam a chamá-la e **nenhum** quinto ponto pode nascer fora
  dela.
- Implementação `MetadataDocumentTypeValidator` (F7) passa a delegar para o validador puro
  `br.com.fusionlf.ecm.metadata.api.validation.MetadataValueValidator`
  (`List<FieldViolation> validate(List<MetadataDefinition> defs, Map<String,Object> values,
  MetadataLookupResolver lookup, UUID companyId)`), mais o resolvedor de §3.4. Tipos congelados:
  `FieldViolation(String campo, MetadataViolationReason motivo)` e
  `enum MetadataViolationReason` (7 literais de §3.5), ambos em `metadata/api` — sem dependência
  nova, F15.
- `MetadataInvalidException` (permanece em `document/api`) passa a carregar
  `List<FieldViolation>` e `HttpStatus.NOT_ACCEPTABLE`. `message` = `METADATA_INVALID`.
- JSON malformado continua recusado antes de qualquer regra (motivo único: a exceção de parse
  vira `406` com `violations = []` e `message = METADATA_INVALID`).

---

## 4. Exceção EX-01 — `metadata_definition` sem `company_id` (A5/D5)

- **Decisão**: `metadata_definition` **não** recebe `company_id`. Isolamento é **derivado** por
  `document_type_id → document_type.company_id` (F2/F4). Exceção **já registrada e ratificada**
  pelo owner em 2026-10-27 em `.agents/rules/security-standard.md` **§5.2 (EX-01)** — este ADR
  **não** reabre a decisão de adicionar a coluna; ele a **cumpre**.
- **Invariante congelada**: **toda** leitura e **toda** escrita de definição atravessa
  `document_type` **carregando `company_id`**. Nenhuma query de `metadata_definition` pode ser
  emitida sozinha por `document_type_id` vindo de fora do escopo; o caminho é
  `DocumentTypeServiceImpl.loadScoped` (`:288-294`, `findByIdAndCompany`) ou equivalente com
  `company_id` no predicado.
- **Prova exigida**: `MetadataDefinitionTenantIT` (§8) — não é IT "de cortesia": é a mitigação
  compensatória nomeada pela EX-01.
- **Gatilho de revisão** (da EX-01, não deste ADR): revisão **obrigatória** na onda 7
  (`prd-schema-per-tenant`, C-21) — **até 2027-06-17**. Se RLS entrar por decisão nova, o gatilho
  inverte: `company_id` deixa de ser opcional.

---

## 5. Alternativas rejeitadas

| Alternativa (`RESEARCH` §) | Motivo em uma linha |
|---|---|
| **`definition_json` total** (A1-ii) | Perde as invariantes de coluna (`ordinal >= 0`, `searchable NOT NULL`, `CHECK` do tipo), some do gate F11 (que é cego a chave de JSONB) e transforma `ORDER BY ordinal` em ordenação em memória — contra o padrão de F5. |
| **Tabela filha de opções/regras** (A1-iii) | `options` é `TEXT` opaco e **nenhum** código o parseia (F16), logo o backfill é adivinhação; +1 tabela, +1 join e nada disso é exigido por RF-01..RF-05. |
| **Validação por `trigger`** (A2-ii) | Duplica a regra em Java **e** PL/pgSQL (divergência garantida), é invisível ao gate F11, e o erro é **por linha** — a lista `{campo,motivo}` continuaria sendo montada na aplicação, então o trigger só duplica sem substituir. |
| **`pg_jsonschema`** (A2-iii) | Extensão nativa **ausente** de `postgres:16-alpine` (imagem dos ITs) ⇒ dependência nova de provisionamento no CI **e** no on-premise; o schema por tipo continuaria exigindo trigger (o argumento do `CHECK` é imutável); e `text[]` de erro não é `{campo,motivo}`. |
| **`CHECK` amplo no banco** (A2-ii parcial) | A regra do valor vive em **outra tabela** (`document_versions.metadata_json`) e depende de estado de ACL: `CHECK` não referencia outra linha/tabela. Fica o `CHECK` estreito de §3.1.1. |
| **Chave repetida para multi-valor** (A3-ii) | **Impossível** em `jsonb`: chave duplicada é descartada no parse, então "multi-valor" viraria silenciosamente "último valor". |
| **Tabela filha de valores** (A3-iii) | Cria segunda fonte de verdade para o mesmo dado; o PRD §7 proíbe migrar `metadata_json` existente, então a tabela nasceria **vazia** para todo o passado. |
| **Lookup sem FK** (A4-ii) | A definição poderia apontar tipo inexistente/apagado, reabrindo o defeito F7 do research (bloqueio que não bloqueia) — e o padrão da casa já é FK explícita (`documents.document_type_id RESTRICT`, F14). |
| **Lookup para outra definição** (A4-iii) | Exige unicidade de "valor de campo" que não existe, permite ciclo entre definições e o valor deixa de identificar um documento — resolve problema fora de RF-02. |
| **`company_id` em `metadata_definition`** (A5-ii) | Redundância com segunda fonte de verdade a manter coerente; ganho zero sob schema-per-tenant (onda 7 real, C-21); exige backfill + `NOT NULL` em tabela existente. **EX-01** cobre o débito. |

---

## 6. Consequências

**Positivas**

- O **schema** passa a ter invariantes de banco (`NOT NULL`, `CHECK`, FK, índices) cobertas pelo
  gate F11 — que já parseia `ALTER TABLE ... ADD COLUMN` (`:441-452,544-545`).
- Ordem e agrupamento viram predicado SQL (`ORDER BY ordinal, field_key`), não ordenação em
  memória; `BOOLEAN`, multi-valor e lookup entram **sem** tabela nova nem reescrita de dado.
- Erro de metadado deixa de ser um literal opaco: 406 com lista por campo, `motivo` de enum
  fechado, ordem determinística e **sem eco** de valor.
- `field_key`/`field_type`/`is_multi`/`lookup_type_id` ficam **imutáveis** por construção de API —
  a reinterpretação silenciosa de `metadata_json` (a dor do PRD §1) perde o caminho mais curto.

**Negativas (declaradas, não escondidas)**

- O **valor** gravado por fora da aplicação não tem defesa de banco. É o preço de D2; mitigação é
  o ponto único de §3.7, não uma constraint.
- Cada regra nova (`value_rules` ou `motivo` novo) custa código Java + teste — não é DDL.
- `searchable` ligado retroativamente **não** revalida nem indexa nada por si: ele só autoriza o
  filtro do ADR (c); a ausência do índice até C-05 é estado real, não bug.
- A validação de lookup **consome** READ do ator: um usuário não pode referenciar documento que
  não pode ler — restrição de produto aceita em troca de fechar o oráculo de existência.
- O 406 muda expectativa de teste existente (`DocumentControllerIT:119-127`, hoje 422): é mudança
  declarada no PRD §16, não teste afrouxado.

**Passa a ser proibido**

1. `definition_json` total e tabela filha de opções/regras nesta onda.
2. `company_id` em `metadata_definition` (EX-01; só revisão na onda 7).
3. `pg_jsonschema`, trigger de validação de valor e `CHECK` que dependa de outra linha.
4. Alterar `field_key`, `field_type`, `is_multi` ou `lookup_type_id` por `updateField`.
5. Coerção escalar ↔ array em qualquer direção.
6. Materializar `default` no `metadata_json` (D9 — decisão nova, não ajuste).
7. Mudar o shape do 406 (`violations[{campo,motivo}]`, 7 motivos, uma violação por campo) ou
   acrescentar chave ao objeto de violação.
8. Ecoar valor submetido no corpo de erro ou no log.
9. Criar um quarto caminho de validação de valor fora de `DocumentTypeValidator.validate`.
10. Ordenar/deduplicar array do usuário no servidor.

---

## 7. Fora desta decisão

### 7.1 Versionamento de schema e herança — **ADR (b)** (B1, B2, B3)

Não decididos aqui, e nomeados: `schema_version` em `document_type`, histórico append-only com
snapshot, `document_versions.schema_version`, `parent_type_id`, profundidade de herança, recusa de
ciclo, semântica de override, **tombstone `deprecated_at`** e o que acontece com campo removido.
Em particular: **`deprecated_at` não é criado por este ADR** — `removeField` mantém o DELETE
físico (§3.6) e B3 substitui essa semântica quando entrar.

### 7.2 Índice e filtro — **ADR (c)** (C1..C4)

Não decididos aqui: coluna alvo do GIN, `jsonb_ops` × `jsonb_path_ops`, corte por tenant, semântica
"versão corrente", shape do filtro por cardinalidade e status da recusa de campo não pesquisável.
Este ADR entrega a **coluna** `searchable` que o ADR (c) consome — é a única aresta entre os dois.

### 7.3 Outros não-escopos

- **Reescrever, migrar ou revalidar `metadata_json`** de versão existente (PRD §6 decisão 2/§7).
- **Materialização de `default`** no `metadata_json` (D9 — questão citada no PRD §6 decisão 3;
  vira decisão própria).
- **Pertinência de valor ENUM a `options`**: `options` é opaco (F16) e nenhum RF exige a regra;
  quando entrar, exige formato congelado **e** um motivo novo no enum de §3.5 — não é ajuste.
- **Contrato de UI** (`fields` × `schema.fields`, F20 do research) e qualquer tela: pertence ao
  SPEC/PLAN de C-03, não a este ADR. O DTO de resposta deve expor as colunas novas, mas o
  envelope é decisão do ciclo.
- **Permissões** (`TYPE_READ`/`TYPE_WRITE`/`TYPE_DELETE`/`TYPE_BLOCK`) e L1/L2: intocados;
  `searchable` **não** é permissão.
- **Rastrear `schemaHash`** de `DocumentTypeServiceImpl:308-316` (hoje deriva de
  `key:type:required`): ajustá-lo ou não é do ADR (b), que define a versão de schema.
- **Datas, esforços e ordem de ondas** do roadmap.

---

## 8. Provas exigidas na implementação

Todos em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/` (PRD §12),
estendendo `AbstractIT` (PostgreSQL real via Testcontainers):

| IT | O que **precisa** provar |
|---|---|
| **`MetadataFieldTypeIT`** | (a) `BOOLEAN` aceito e valor não booleano recusado; (b) multi-valor: array aceito, **escalar recusado 406 `SHAPE_INVALID`**, array em campo simples recusado; (c) lookup: `lookup_type_id` de outro tenant ⇒ 404 anti-oráculo; valor não-UUID ⇒ `TYPE_MISMATCH`; alvo de tipo errado/inexistente ⇒ `LOOKUP_NOT_FOUND`; alvo existente **sem READ** ⇒ **mesmo** `LOOKUP_NOT_FOUND` (corpo byte-idêntico); alvo soft-deleted ⇒ **aceito**; (d) `regex`/`min`/`max`/`default` aceitos na definição e devolvidos em `value_rules`; chave desconhecida e `min > max` ⇒ 422; (e) ordem/agrupamento devolvidos em `ordinal, field_key` e `group_key`; (f) `searchable` **default `false`** e mutável por `updateField`; (g) `updateField` recusa `field_key`/`field_type`/`is_multi`/`lookup_type_id` e aceita os mutáveis — **códigos conforme o [ADENDO-01](ADENDO-01-codigo-field-key.md)**: `key` do corpo divergente do path ⇒ **422 `FIELD_KEY_IMMUTABLE`**; `field_type`/`is_multi`/`lookup_type_id` ⇒ **409 `FIELD_IMMUTABLE`**; (h) `addField`/`removeField` seguem funcionando (DELETE físico). |
| **`MetadataValidationIT`** | (a) os **3** caminhos de escrita (upload, nova versão, versão só-metadado) produzem **406** com o shape exato de §3.5; (b) obrigatório ausente ⇒ `REQUIRED_MISSING` **daquele** campo, uma entrada por campo faltante, na ordem `ordinal, field_key`; (c) uma violação por campo, respeitando a precedência de §3.5; (d) `regex`/`BELOW_MIN`/`ABOVE_MAX`/`TYPE_MISMATCH` com o motivo correto; (e) corpo **sem** eco do valor submetido e sem PII; (f) `null` em campo opcional não vira violação; (g) erro de **definição** continua 422 (não 406); (h) `DocumentControllerIT:119-127` atualizado de 422 para 406 — mudança de expectativa declarada. |
| **`MetadataDefinitionTenantIT`** | EX-01/§4: (a) `addField`/`updateField`/`removeField` em tipo de **outro tenant** ⇒ **404** com corpo **byte-idêntico** ao de tipo inexistente (anti-oráculo §3.2.4); (b) nenhuma linha de `metadata_definition` é alcançável sem atravessar `document_type.company_id` — a consulta com o tenant errado devolve **zero** linhas; (c) `lookup_type_id` apontando tipo de outro tenant é recusado como inexistente (404), nunca 403; (d) o caminho de leitura (`findById` do tipo) devolve exatamente os campos do tenant corrente. |

Gate estático obrigatório, sem IT novo: **`SchemaAlignmentTest`** verde para as 6 colunas novas
(F11), inclusive o pino `metadata_definition(field_key, field_type, is_required)`.

---

## 9. Migração

- **Arquivo** (nome congelado, um único arquivo para esta decisão):
  `backend/metadata/dbupdate/src/main/resources/db/migration/metadata/V20261029001__metadata_rich_fields.sql`
  — `V` + `2026-10-29` (início de C-03) + `001`.
- **Conteúdo**: o DDL de §3.1 (`ALTER TABLE ... ADD COLUMN IF NOT EXISTS` × 6, troca do `CHECK`
  de `field_type` para 5 literais, `CHECK`/FK novos, 2 índices). **Nenhum** `UPDATE`/backfill de
  `metadata_json`.
- **Regras respeitadas**:
  - `spring.jpa.hibernate.ddl-auto=none` **preservado** — Flyway é dono do schema
    (`.agents/rules/db-migration-flyway.md`).
  - `classpath:db/migration/metadata` **já** está em `spring.flyway.locations`
    (`backend/bootstrap/src/main/resources/application.properties:3`).
  - **Nunca** editar `V20260910002__create_metadata.sql` (aplicada): o `CHECK` de `field_type` é
    **substituído** por `DROP CONSTRAINT IF EXISTS` + `ADD CONSTRAINT` no arquivo novo. O nome
    `metadata_definition_field_type_check` é o gerado pelo PostgreSQL para `CHECK` inline na
    coluna; se a verificação em `pg_constraint` divergir, o drop usa o nome real e o ADR registra
    o desvio — o que **não** é permitido é deixar o `CHECK` antigo vivo (bloquearia `BOOLEAN`).
  - Idempotência: `IF NOT EXISTS` em colunas/índices; constraints novas têm nome próprio
    (`ck_*`/`fk_*`), nunca o gerado.
  - Linhas existentes: `ordinal=0`, `group_key=NULL`, `searchable=false`, `is_multi=false`,
    `lookup_type_id=NULL`, `value_rules='{}'` — determinístico, sem backfill por `field_key`.
- **Gate**: `SchemaAlignmentTest` (`mvn test`/`mvn install`, Surefire) verde **antes** de qualquer
  IT ou boot (regra do `db-migration-flyway.md`).

---

## 10. Rito de branch/PR — intenção declarada

O template diz "1 ADR = 1 branch = 1 PR (merge humano)". **Este repositório não tem remote**
(`git remote -v` vazio), então push/PR/URL de compare **não são operáveis**. O `ADR-INDEX.md`
registra `branch = adr/prd-metadados-ricos/01-modelo-de-campo-e-validacao` e `merge` vazio porque
**nenhum merge ocorreu** — o ledger não afirma artefato que não existe. O merge é, e permanece,
**humano**.
