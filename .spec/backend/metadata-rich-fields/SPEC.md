# SPEC — `metadata-rich-fields` (C-03, onda 1)

> **PRD**: `.spec/prd/prd-metadados-ricos/PRD.md` — **aprovado** 2026-10-26 (§16, Q-01 = **406**).
> **ADR governante**: `.spec/prd/prd-metadados-ricos/ADRs/ADR-001-modelo-de-campo-e-validacao/ADR.md`
> — `accepted` (merge local `2ba6ec7`). **Esta SPEC não recria decisão**: transcreve a interface
> congelada (§3) e só decide o que o ADR delegou explicitamente ao ciclo (envelope do DTO, §7.3 do ADR;
> DDL em statements, §9 do ADR).
> **Domínio**: `metadata` (schema do tipo) + `document` (validação do valor no write). Dois módulos,
> um contrato.
>
> **RETRATAÇÃO (2026-10-27, orquestrador).** Uma correção anterior deste documento afirmava que a
> citação ao "ADR-001 §8, linha g" era **fabricada** e retirava a `Q-01`. **Isso estava errado, e o
> erro foi meu:** o `g` **não é** uma linha da tabela — é o **sub-item (g)** dentro da linha do
> `MetadataFieldTypeIT`, em `ADR.md:441`: *"`updateField` recusa `field_key`/`field_type`/`is_multi`/
> `lookup_type_id` (409 `FIELD_IMMUTABLE`)"*. Eu li o ADR com a linha **truncada** (`cut -c1-200`) e
> concluí que o sub-item não existia. **A `Q-01` é uma divergência real** e está reaberta em §13.
> **Status**: `draft` — aguardando revisão de terceiro (`spec-review`) e portão humano.
> **Base de verificação**: fatos medidos em **2026-10-27** por comando, com saída colada em §0. Onde a
> delegação ou o PRD citavam linha divergente, a divergência está declarada (§0.1) — número de linha
> de prosa não é fato até ser conferido.
> **Escopo de leitura**: ~1 sentada. DDL e assinaturas aqui são **contrato**, não implementação.

---

## 0. Base de verificação (fatos medidos, não copiados)

| # | Fato | Comando / evidência | `arquivo:linha` |
|---|---|---|---|
| F1 | `MetadataFieldType` tem **4** literais: `TEXT, NUMBER, DATE, ENUM` | `cat` do enum | `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/domain/MetadataFieldType.java:3-8` |
| F2 | `metadata_definition` = `id, document_type_id, field_key, label, field_type, is_required, options, created_at, updated_at`; **sem** `company_id`, ordem, grupo, pesquisa, lookup ou regras | `sed -n '28,39p'` da migration | `backend/metadata/dbupdate/src/main/resources/db/migration/metadata/V20260910002__create_metadata.sql:28-39` |
| F3 | O conjunto de tipos é **`CHECK` inline** com os 4 literais — incluir `BOOLEAN` exige DDL | idem, `:33` | `V20260910002__create_metadata.sql:33` |
| F4 | `document_type` é a raiz do isolamento: `company_id NOT NULL REFERENCES company(id)` + `UNIQUE (company_id, code)` + índice | idem | `V20260910002__create_metadata.sql:10,18,21` |
| F5 | Não há ordem de campo: `findByType` ordena por `d.key ASC` | `grep -n 'ORDER BY'` | `backend/metadata/impl/.../repository/MetadataDefinitionRepository.java:22` |
| F6 | `removeField` faz **DELETE físico** (sem tombstone) | leitura do serviço | `backend/metadata/impl/.../service/DocumentTypeServiceImpl.java:269-286` (delete em `:277`) |
| F7 | O validador **não valida valor**: só presença de chave obrigatória; erro é literal sem lista | `cat` do adapter | `backend/document/impl/.../adapter/MetadataDocumentTypeValidator.java:43-49` (parse em `:52-62`) |
| F8 | **3** chamadas de validação no write, em **2** serviços | `grep -n 'typeValidator'` | `DocumentServiceImpl.java:168`; `DocumentVersionServiceImpl.java:115` e `:170` |
| F9 | O erro de metadado é **422** | `cat` da exceção | `backend/document/api/.../exception/MetadataInvalidException.java:14` |
| F10 | `handleBase` devolve `{message,status}` e só acrescenta chave a exceção conhecida (`UserInactiveException.code`, `RootRepairRequiredException.code/reason`, `CountedConflict`); nenhum handler devolve 406 | leitura | `backend/security/impl/.../web/advice/GlobalExceptionHandler.java:203-222` (`body`: `:339-344`; `code`: `:347-351`; `resolveStatus`: `:326-337`) |
| F11 | `SchemaAlignmentTest` compara **coluna de entidade ⊆ coluna de migration**; parseia `CREATE TABLE` e `ALTER TABLE ... ADD COLUMN` **uma coluna por `ALTER TABLE`** | leitura + simulação (saída abaixo) | `backend/bootstrap/src/test/.../schema/SchemaAlignmentTest.java:126-152` (direção), `:546-547` (regex), `:628-634` (parse); entidades em `:75-76`; pino em `:99` |
| F12 | `updateField` **não existe**; as rotas de campo são `POST /{id}/fields` e `DELETE /{id}/fields/{key}` | leitura | `backend/metadata/api/.../service/DocumentTypeService.java:27,29`; `.../web/internal/.../controller/DocumentTypeController.java:182,201` |
| F13 | `metadata_json` é `JSONB NOT NULL DEFAULT '{}'` e `document_versions` **não tem** `company_id` | leitura | `backend/document/dbupdate/.../document/V20260910003__create_document.sql:57` |
| F14 | Alvo do lookup mora em `documents`: `company_id NOT NULL`, `document_type_id REFERENCES document_type ON DELETE RESTRICT`, `deleted_at TIMESTAMPTZ NULL` | leitura | `V20260910003__create_document.sql:25-38` (`:27`, `:28`, `:34`) |
| F15 | `document/api` **já depende** de `atlas-ecm-metadata-api` | `grep -n metadata` no pom | `backend/document/api/pom.xml:41` |
| F16 | `options` é `TEXT` **opaco**: só se exige "não vazio em ENUM" e "vazio fora de ENUM" | leitura | `backend/metadata/impl/.../validation/MetadataSchemaValidator.java:46-52` |
| F17 | `DocumentControllerIT` espera **422** para metadado inválido (mock de serviço; assere só o status) | leitura | `backend/bootstrap/src/test/.../it/document/DocumentControllerIT.java:119-127` |
| F18 | `TYPE_WRITE` = `{PLATFORM_ADMIN, COMPANY_ADMIN}`; `TYPE_READ` = `{PLATFORM_ADMIN, PLATFORM_SUPPORT, COMPANY_ADMIN, COMPANY_MEMBER}` | leitura do catálogo | `backend/security/impl/.../permission/PermissionCatalog.java:130-131` |
| F19 | `DocumentTypeSecurityIT` fixa método→permissão num `Map` explícito — rota nova sem linha lá **não** é pega, rota listada sem anotação é | leitura | `backend/metadata/web/internal/src/test/.../DocumentTypeSecurityIT.java:25-33,36-48` |
| F20 | `generate_statistics=true` **já** está ligado no perfil de IT (há precedente de contagem de statements) | leitura | `backend/bootstrap/src/test/resources/application-it.properties:3`; precedentes `it/accesscontrol/AclNPlusOneIT.java`, `AclPerformanceIT.java:672` |
| F21 | `schemaHash` do `TypeChanged` deriva de `key:type:required` — **ignora** as 6 colunas novas | leitura | `DocumentTypeServiceImpl.java:308-316` |
| F22 | `V20261029001` (nome congelado do ADR §9) **não existe** no disco; a maior versão é `V20261014004`; há **34** migrations em `src/main/resources` | `find … | wc -l` ⇒ 34; `sort | tail -1` ⇒ `V20261014004` | — |
| F23 | `MetadataDefinition` (domínio) e `MetadataDefinitionEntity` **não** têm nenhum dos 6 campos novos | leitura | `.../api/domain/MetadataDefinition.java:14-20`; `.../impl/entity/MetadataDefinitionEntity.java:21-38` |
| F24 | UI×API diverge: o front envia `schema.fields` com `type`, o back devolve `fields` com `fieldType`; o tipo do front não conhece `BOOLEAN` | leitura | `frontend/src/modules/types/components/TypeFormModal.vue:123`; `frontend/src/modules/documents/components/DocumentFormModal.vue:50`; `frontend/src/modules/types/model/documentType.ts:3,13-15,23`; `.../dto/DocumentTypeResponseDTO.java:23` |
| F25 | `metadata/web/internal` **não** declara Failsafe (só Surefire com include inócuo) ⇒ `DocumentTypeSecurityIT` só roda com `-Pintegration` | leitura | `backend/metadata/web/internal/pom.xml:80-90`; regra em `.agents/rules/backend-integration-tests.md` §"Exceção medida (1 classe)" |

**Saída da simulação de F11** (o regex do gate aplicado ao DDL *como o ADR §3.1 o escreve*, em um único
`ALTER TABLE` com 6 `ADD COLUMN` separados por vírgula):

```
$ perl -0777 -ne 'while (/(?:ALTER\s+TABLE\s+(?:IF\s+EXISTS\s+)?(\w+)\s+ADD\s+COLUMN\s+(?:IF\s+NOT\s+EXISTS\s+)?(\w+))/gis) { print lc($1).".".lc($2)."\n" }' /tmp/opencode/adr001-ddl.sql
metadata_definition.is_multi
```

⇒ o gate registraria **1** das 6 colunas e reprovaria as outras 5 (`:126-152` compara
entidade ⊆ migration). **Consequência de projeto, não de implementação**: a migration deste ciclo é
escrita em **6 statements `ALTER TABLE`**, um por coluna (§2.1). O ADR §9 já diz "`ADD COLUMN IF NOT
EXISTS` × 6" — a mudança é de forma, não de contrato.

### 0.1 Divergências de linha encontradas ao conferir (declaradas, sem ação)

| Alegação de origem | Medido | Efeito |
|---|---|---|
| PRD fato 11 e a delegação citam `DocumentFormModal.vue:57` | `selectedType.value?.schema.fields` está em **`:50`** | nenhum; a divergência UI×API é real (F24) |
| ADR-001 F14 cita `deleted_at` em `:35` | está em **`:34`** | nenhum |
| ADR-001 **§8**, sub-item **(g)** da linha `MetadataFieldTypeIT` (`ADR.md:441`): "recusa `field_key`/`field_type`/`is_multi`/`lookup_type_id` (**409** `FIELD_IMMUTABLE`)" | ADR-001 **§3.6** (`ADR.md:287-289`): `key` do corpo divergente do path ⇒ **422** `FIELD_KEY_IMMUTABLE` | **bloqueante** — Q-01 (§13). A mesma chave tem dois códigos. Citado como "linha g" por engano: é sub-item (g) |

---

## 1. Integridade arquitetural

### 1.1 ADR governante (citado, não recriado)

| Decisão do ADR-001 | Onde está congelada | O que esta SPEC faz |
|---|---|---|
| D1 — colunas dedicadas + 1 JSONB dependente de tipo | ADR §2, §3.1, §3.2 | transcreve o DDL (§2.1) e o shape de `value_rules` (§3.3) |
| D2 — valida **só** na aplicação, nos 3 pontos | ADR §2, §3.7 | fixa o ponto único e proíbe o 4º (§7 F1) |
| D3 — multi = array JSONB sob a chave, sem coerção | ADR §3.3 | transcreve o shape e a recusa `SHAPE_INVALID` (§3.3) |
| D4 — lookup é flag + FK `RESTRICT` + UUID como string | ADR §3.4 | transcreve a porta e as 4 causas colapsadas (§3.4) |
| D5 / EX-01 — `metadata_definition` sem `company_id` | ADR §4; `.agents/rules/security-standard.md` §5.2 | exige `MetadataDefinitionTenantIT` (RF-MR-11) |
| D6 / Q-01 — 406 com `violations[{campo,motivo}]`, 7 motivos | ADR §3.5 | transcreve o corpo e a tabela de erros (§4.3/§4.4) |
| D7 — `searchable` default `false`, mutável | ADR §3.1, §3.6 | coluna + mutação por `updateField`; **sem consumidor** (§12) |
| D8 — `updateField` é a única via de alteração | ADR §3.6 | assinatura, rota, imutáveis e mutáveis (§3.6) |
| D9 — `default` **não** materializado | ADR §2, §3.2.6 | nenhum caminho de escrita injeta default (§7 F6) |

Regra de leitura: se este documento divergir do ADR em qualquer item de §3 do ADR, **o ADR vence** e
esta SPEC está errada.

### 1.2 Camadas (`api` / `impl` / `web`)

| Artefato | Módulo | Por quê |
|---|---|---|
| `MetadataFieldType` (+`BOOLEAN`), `MetadataDefinition` (6 campos novos), `FieldViolation`, `MetadataViolationReason`, `MetadataValueValidator` | `metadata/api` | vocabulário e validador **puro** (sem JPA, sem Spring, sem Jackson obrigatório); congelado no ADR §3.7 |
| `MetadataLookupResolver` (porta) | `metadata/api/port` | FQN congelado no ADR §3.4; padrão invertido igual a `PersonalNodeAwareness` |
| `MetadataDefinitionEntity`, mapeamento, `MetadataSchemaValidator` (extensão), `DocumentTypeServiceImpl` (`addField`/`updateField`) | `metadata/impl` | JPA + regra de definição |
| `DocumentLookupResolver` (implementa a porta), `MetadataDocumentTypeValidator` (adapter) | `document/impl` | único lugar que já conhece `documents` e o resolvedor de ACL (ADR §3.4 "Onde") |
| `DocumentTypeValidator` (porta), `MetadataInvalidException` | `document/api` | já existem lá (F15 garante a dependência de `metadata-api`) |
| `DocumentTypeController`, `FieldSaveDTO`, `FieldResponseDTO`, `DocumentTypeWebMapper` | `metadata/web/internal` | HTTP + DTO |
| `MetadataValueValidator` **não** importa nada de `impl` nem de `document` | — | a inversão é a porta, não a dependência |

Sem dependência nova entre módulos: `document/api → metadata/api` já existe (F15) e
`document/impl → metadata/api` vem por transitividade (`document/impl → document/api`).

### 1.3 Autorização — `@HasPermission` por rota

| Rota | Permissão | Papéis que a possuem hoje | Base |
|---|---|---|---|
| `PUT /internal/types/{id}/fields/{key}` (**novo**) | `TYPE_WRITE` | `PLATFORM_ADMIN`, `COMPANY_ADMIN` | ADR §3.6; catálogo em `PermissionCatalog.java:131` (`catalog.put("TYPE_WRITE", all)` com `all = Set.of(PLATFORM_ADMIN, COMPANY_ADMIN)` em `:90`) |
| `POST /internal/types/{id}/fields` (alterado: aceita os 6 campos) | `TYPE_WRITE` | idem | `DocumentTypeController.java:182-183` |
| `DELETE /internal/types/{id}/fields/{key}` (inalterado) | `TYPE_WRITE` | idem | `DocumentTypeController.java:201-202` |
| `GET /internal/types/{id}` (resposta ganha chaves novas) | `TYPE_READ` | `PLATFORM_ADMIN`, `PLATFORM_SUPPORT`, `COMPANY_ADMIN`, `COMPANY_MEMBER` | `PermissionCatalog.java:130`; `DocumentTypeController.java:104-105` |
| Write de documento (`POST /internal/documents`, `POST /internal/documents/{documentId}/versions`) | `DOCUMENT_WRITE` (inalterado) | — | `DocumentControllerV1.java:73`, `DocumentVersionControllerV1.java:54-55` |

- **Nenhum código novo** no catálogo: `searchable` **não** é permissão (ADR §7.3) e o filtro é C-05.
- L2 (ACL de nó) entra **uma** vez neste ciclo: a checagem de READ no documento alvo de lookup
  (ADR §3.4), dentro do resolvedor, como **booleano** — nunca `403`.
- `DocumentTypeSecurityIT.EXPECTED` (F19) ganha `"updateField" -> "TYPE_WRITE"`; sem isso a rota nova
  não é coberta pela matriz de RBAC (o teste só itera o `Map`, não varre o controller).

### 1.4 Arestas de entrada de C-04 / C-05 (o que este ciclo deixa pronto)

| Aresta | Entregue aqui | Quem consome |
|---|---|---|
| `searchable` existe como coluna (`NOT NULL DEFAULT FALSE`) e é mutável por `updateField` | §2.1, §3.6 | ADR-003 (allowlist do filtro) — C-05 |
| `ordinal` existe e a leitura passa a ordenar `(ordinal, field_key)` | §2.1, §3.6 | ADR-002 (§3.5: `findEffectiveByType` na mesma ordem) |
| Validação de valor continua num **ponto só** (`DocumentTypeValidator.validate`), assinatura intacta | §3.6, §7 F1 | ADR-002 B2-b: herança muda a **definição lida**, não o ponto de entrada |
| `value_rules` e `options` são lidos como dado da definição (não hardcoded) | §3.3 | ADR-003 §3.5.3 (tipagem do valor no filtro) |
| Nome/caminho da migration abaixo de `V20261117001` | `V20261029001` (F22) | ADR-003 §8 ("migration adicional de C-03/C-04 precisa de versão < 20261117001") |
| `typeValidator.validate(...)` chamado **antes** de gravar bytes | já é o caso hoje (F8; `DocumentServiceImpl:168` precede `storage.store`) | idem — nada a mudar |

**Não** entregues, por serem de C-04/C-05 (declarado em §12): `schema_version`, histórico de schema,
`document_versions.schema_version`, herança/`parent_type_id`, `deprecated_at` (tombstone), índice GIN,
filtro por metadado. Em particular, `removeField` **mantém o DELETE físico** (ADR §3.6, último item) —
a linha do ADR-002 que introduz tombstone **substitui** essa semântica quando C-04 entrar, e esta SPEC
não pode ser citada como proibição de C-04.

---

## 2. Modelo de dados

### 2.1 DDL — `metadata_definition` (6 colunas, 4 `CHECK`, 1 FK, 2 índices)

Migration **nova** em `backend/metadata/dbupdate/src/main/resources/db/migration/metadata/`.
Forma **prescrita** (6 statements de coluna, por causa de F11):

```sql
-- V20261029001__metadata_rich_fields.sql  (metadata/dbupdate)

ALTER TABLE metadata_definition ADD COLUMN IF NOT EXISTS is_multi       BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE metadata_definition ADD COLUMN IF NOT EXISTS ordinal        INTEGER NOT NULL DEFAULT 0;
ALTER TABLE metadata_definition ADD COLUMN IF NOT EXISTS group_key      VARCHAR(60);
ALTER TABLE metadata_definition ADD COLUMN IF NOT EXISTS searchable     BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE metadata_definition ADD COLUMN IF NOT EXISTS lookup_type_id UUID;
ALTER TABLE metadata_definition ADD COLUMN IF NOT EXISTS value_rules    JSONB NOT NULL DEFAULT '{}'::jsonb;

-- field_type: 4 → 5 literais (o CHECK inline da migration aplicada é SUBSTITUÍDO, nunca editado)
ALTER TABLE metadata_definition DROP CONSTRAINT IF EXISTS metadata_definition_field_type_check;
ALTER TABLE metadata_definition
    ADD CONSTRAINT ck_metadata_definition_field_type
    CHECK (field_type IN ('TEXT', 'NUMBER', 'DATE', 'ENUM', 'BOOLEAN'));

ALTER TABLE metadata_definition
    ADD CONSTRAINT ck_metadata_definition_ordinal
        CHECK (ordinal >= 0),
    ADD CONSTRAINT ck_metadata_definition_group_key
        CHECK (group_key IS NULL OR group_key ~ '^[A-Z0-9_]{2,60}$'),
    ADD CONSTRAINT ck_metadata_definition_lookup_type
        CHECK (lookup_type_id IS NULL OR field_type = 'TEXT'),
    ADD CONSTRAINT ck_metadata_definition_value_rules
        CHECK (jsonb_typeof(value_rules) = 'object');

ALTER TABLE metadata_definition
    ADD CONSTRAINT fk_metadata_definition_lookup_type
    FOREIGN KEY (lookup_type_id) REFERENCES document_type(id) ON DELETE RESTRICT;

CREATE INDEX IF NOT EXISTS idx_metadata_definition_type_ordinal
    ON metadata_definition(document_type_id, ordinal, field_key);
CREATE INDEX IF NOT EXISTS idx_metadata_definition_lookup_type_id
    ON metadata_definition(lookup_type_id);
```

Notas vinculantes:

1. **Nenhuma** constraint usa `NOT VALID` (ADR §3.1): os defaults satisfazem 100% das linhas
   existentes (`is_multi=false`, `ordinal=0`, `group_key=NULL`, `searchable=false`,
   `lookup_type_id=NULL`, `value_rules='{}'`), e o `field_type` antigo ⊂ conjunto novo. Não há
   revalidação retroativa a temer.
2. **`ordinal` não é único** e o empate é desfeito por `field_key` — preserva o comportamento de hoje
   (F5) sem backfill ambíguo.
3. `metadata_definition` **permanece sem `company_id`** (EX-01). Nenhuma coluna nova é `company_id`.
4. `options` **não muda** de forma nem de tipo (F16).
5. `ddl-auto=none` **preservado** (`.agents/rules/db-migration-flyway.md`); `classpath:db/migration/metadata`
   já está em `spring.flyway.locations` (`application.properties:3`).
6. O nome real do `CHECK` inline de `field_type` é o gerado pelo PostgreSQL. Se
   `pg_constraint` divergir de `metadata_definition_field_type_check`, o `DROP` usa o nome real e o
   desvio é registrado — o **proibido** é o `CHECK` antigo sobreviver (bloquearia `BOOLEAN`).

### 2.2 Invariantes de coluna (o que o banco garante)

| # | Invariante | Mecanismo |
|---|---|---|
| C1 | `field_key` única por tipo | `uq_metadata_definition_type_key` já existente (`V20260910002:38`) — **preservada** |
| C2 | `ordinal >= 0` | `ck_metadata_definition_ordinal` |
| C3 | `group_key` casa `^[A-Z0-9_]{2,60}$` quando não nulo | `ck_metadata_definition_group_key` |
| C4 | lookup só em `TEXT` | `ck_metadata_definition_lookup_type` |
| C5 | `lookup_type_id` aponta tipo existente e impede apagá-lo | `fk_metadata_definition_lookup_type` (`ON DELETE RESTRICT`) |
| C6 | `value_rules` é sempre objeto JSONB (nunca `null`, nunca array) | `NOT NULL DEFAULT '{}'` + `ck_metadata_definition_value_rules` |
| C7 | `field_type` ∈ 5 literais | `ck_metadata_definition_field_type` |

**O que o banco NÃO garante** (declarado, é o preço de D2 no ADR §3.1.1): valor em `metadata_json`
(está em **outra tabela**, F13), `min <= max`, pertinência de ENUM a `options` e existência/ACL do
alvo de lookup. Um `INSERT`/`UPDATE` fora da aplicação pode gravar valor inválido.

### 2.3 ERD

```mermaid
erDiagram
    company ||--o{ document_type : "company_id NOT NULL"
    document_type ||--o{ metadata_definition : "document_type_id (CASCADE)"
    document_type ||--o{ metadata_definition : "lookup_type_id (RESTRICT, só TEXT)"
    document_type ||--o{ documents : "document_type_id (RESTRICT)"
    documents ||--o{ document_versions : "document_id (CASCADE)"
    documents ||--o| document_versions : "current_version_id (RESTRICT)"

    document_type {
        uuid id PK
        uuid company_id FK "raiz do isolamento (F4)"
        varchar code
        varchar status
    }
    metadata_definition {
        uuid id PK
        uuid document_type_id FK
        varchar field_key "UNIQUE por tipo"
        varchar field_type "TEXT|NUMBER|DATE|ENUM|BOOLEAN"
        boolean is_required
        text options "opaco (F16)"
        boolean is_multi "novo"
        integer ordinal "novo"
        varchar group_key "novo"
        boolean searchable "novo"
        uuid lookup_type_id FK "novo"
        jsonb value_rules "novo"
    }
    documents {
        uuid id PK
        uuid company_id
        uuid document_type_id FK
        timestamptz deleted_at "não participa do lookup (ADR §3.4)"
    }
    document_versions {
        uuid id PK
        uuid document_id FK
        int version_number
        jsonb metadata_json "valor validado no write"
    }
```

`metadata_definition` **não** tem `company_id` (EX-01): todo acesso atravessa
`document_type.company_id`.

### 2.4 Migration

| Item | Valor |
|---|---|
| Arquivo (nome congelado, ADR §9) | `backend/metadata/dbupdate/src/main/resources/db/migration/metadata/V20261029001__metadata_rich_fields.sql` |
| Objetos | 6 colunas · 1 `DROP CONSTRAINT IF EXISTS` + 1 `ADD CONSTRAINT` (`field_type`) · 4 `CHECK` nomeadas · 1 FK nomeada · 2 índices |
| Backfill | **nenhum** — só defaults (ADR §9) |
| `metadata_json` reescrito | **nunca** (PRD decisão 2; ADR §9) |
| Idempotência | `IF NOT EXISTS` em colunas/índices; constraints com nome próprio (`ck_*`/`fk_*`) |
| Gate **antes** de qualquer IT/boot | `mvn test -pl bootstrap -Dtest=SchemaAlignmentTest` verde (`.agents/rules/db-migration-flyway.md` §"Gate entidade×migration") |
| Versão livre | `20261029001 < 20261117001` (ADR-003 §8) — F22 confirma que nada ocupa esse número |

### 2.5 Eventos de domínio — **não aplicável** (com razão)

- **Nenhum evento novo** neste ciclo. A razão não é omissão: `addField` e `removeField` **não**
  publicam nada hoje (`DocumentTypeServiceImpl:234-286` não chama `publisher`; só `create` `:94` e
  `update` `:135` publicam). `updateField` segue a mesma regra — publicar schema em evento é C-04,
  que define `schema_version` e o `schemaHash` (`ADR-002` §3.5; hoje `schemaHash` em
  `DocumentTypeServiceImpl:308-316` deriva de `key:type:required` e **ignora** as 6 colunas — F21).
- Consequência declarada: até C-04, um `TypeChanged` de `update` do tipo carrega hash que **não**
  distingue dois schemas que só diferem em `searchable`/`ordinal`/`value_rules`. É o estado atual,
  não regressão deste ciclo (ADR-001 §7.3 proíbe mexer nisso aqui).
- **Nenhum consumidor novo, nenhuma fila, nenhum listener.** Nada a registrar em Event Registry.

---

## 3. Contratos de domínio

### 3.1 `MetadataFieldType` — 5 literais

```java
public enum MetadataFieldType { TEXT, NUMBER, DATE, ENUM, BOOLEAN }
```

`is_multi` é **modificador de cardinalidade**, não sexto tipo; lookup é **flag**
(`lookup_type_id IS NOT NULL`), não sexto tipo (ADR §2 D3/D4).

### 3.2 `MetadataDefinition` (domínio) — 6 campos

| Campo Java | Coluna | Tipo Java | Nulidade no domínio |
|---|---|---|---|
| `multi` | `is_multi` | `boolean` | nunca nulo (default `false`) |
| `ordinal` | `ordinal` | `int` | nunca nulo (default `0`) |
| `groupKey` | `group_key` | `String` | anulável |
| `searchable` | `searchable` | `boolean` | nunca nulo (default `false`) |
| `lookupTypeId` | `lookup_type_id` | `UUID` | anulável |
| `valueRules` | `value_rules` | `Map<String, Object>` | **nunca nulo**; `{}` é o vazio |

- `Map<String,Object>` (e não `JsonNode`) mantém `metadata/api` livre de tipo de biblioteca de JSON no
  contrato, embora o módulo já dependa de Jackson.
- Entidade: `@JdbcTypeCode(SqlTypes.JSON)` em `valueRules` (precedente `CompanyEntity:56`, `:87`;
  `DocumentVersionEntity:38`). **O gate atual não cobre esta coluna** — o pin de JSONB em
  `SchemaAlignmentTest:353-358` lista `addressJson`, `settings`, `subjectMetadata`. Adicionar
  `valueRules` a esse pin é permitido e recomendado (§8), sem alterar contrato.
- `boolean required` continua sendo o nome do domínio para `is_required` (precedente); `multi` segue o
  mesmo padrão (sem prefixo `is`).

### 3.3 Shape de `value_rules` (JSONB) e do valor

**`value_rules`** — objeto; `{}` é vazio; **estas chaves e nenhuma outra**:

```json
{
  "default": <escalar do tipo, ou array dele quando is_multi>,
  "regex": "<regex ECMAScript/Java>",
  "min": <número se NUMBER | "YYYY-MM-DD" se DATE>,
  "max": <número se NUMBER | "YYYY-MM-DD" se DATE>
}
```

Regras de **definição** (validadas no write da definição ⇒ `422` `MetadataSchemaException`):

1. chave desconhecida ⇒ recusa; `null` como valor de chave ⇒ chave **ausente**;
2. `regex` só em `TEXT` **e** `lookup_type_id IS NULL`;
3. `min`/`max` só em `NUMBER` (número) ou `DATE` (`YYYY-MM-DD`); `min <= max` quando ambos;
4. `default` do **tipo JSON** do campo (`TEXT`/`DATE`/`ENUM` ⇒ string; `NUMBER` ⇒ número;
   `BOOLEAN` ⇒ `true`/`false` JSON, não `"true"`); em `is_multi=true` ⇒ **array** desses escalares;
5. `is_multi=true` aplica `regex`/`min`/`max` **a cada elemento**; lista vazia é válida;
6. `default` **não** é materializado pelo servidor (D9).

**Valor** no `metadata_json` — duas formas, e só duas (ADR §3.3):

| `is_multi` | Forma | Exemplo |
|---|---|---|
| `false` | `{"<key>": <escalar do tipo>}` | `{"CPF":"12345678901"}`, `{"ATIVO":true}`, `{"VALOR":10.5}`, `{"EMISSAO":"2026-10-29"}` |
| `true` | `{"<key>": [<escalar>, ...]}` | `{"TAGS":["a","b"]}`, `{"ANEXOS":[]}` |

- `null` como valor da chave ≡ chave **ausente** (obrigatório ⇒ `REQUIRED_MISSING`; opcional ⇒
  ignorado).
- `field_key` **não** presente no schema: **comportamento preservado** — o valor é aceito e ignorado.
  Não há `motivo` para recusá-lo no enum fechado de 7 valores, e acrescentar um **exige novo ADR**
  (ADR §6, proibição 7). Declarado, não silenciado.
- Array: ordem e duplicatas **preservadas**; o servidor não ordena nem deduplica (ADR §6, proibição 10).

### 3.4 Lookup — porta, valor e ACL

```java
// br.com.fusionlf.ecm.metadata.api.port.MetadataLookupResolver  (FQN congelado, ADR §3.4)
boolean canReference(UUID targetDocumentId, UUID lookupTypeId, UUID companyId);
```

- **Implementação**: `DocumentLookupResolver` em `document/impl`. Predicado, por elemento:
  1. parse `UUID` — falha ⇒ `TYPE_MISMATCH`;
  2. existe `documents` com `id = :alvo` **e** `company_id = :tenantCorrente` **e**
     `document_type_id = lookupTypeId` — falha ⇒ `LOOKUP_NOT_FOUND`;
  3. ator tem READ (L2) no alvo — falha ⇒ **mesmo** `LOOKUP_NOT_FOUND`.
- **`deleted_at` NÃO participa** do predicado — alvo soft-deleted continua referência válida (ADR §3.4,
  declarado). Consequência mecânica: **não** usar `DocumentRepository.findActiveByIdAndCompany`
  (`DocumentRepository.java:19-27` filtra `deleted_at IS NULL`). É necessária uma leitura por
  `id + company_id` **sem** esse predicado (novo método no repositório, JPQL parametrizada).
- **ACL**: `permissionService.load(acl.currentSubject(), DOCUMENT, id, acl.documentChain(id, companyId))`
  e comparar o nível com `PermissionLevel.READ` (precedente de leitura booleana em
  `DocumentServiceImpl:522,537`, `FolderServiceImpl:788`). **Nunca** `require(...)` aqui: o caminho
  booleano não lança e não vira `403`.
- **ACL indisponível** (Q-02, decidida em 2026-10-27) **não** colapsa em `LOOKUP_NOT_FOUND`: propaga
  **`503`** pelo mesmo envelope de `aclUnavailable` do caminho de leitura. `false` fica reservado a
  "sem READ" e às causas de negócio.
- **As quatro causas colapsam** num único `406` + `LOOKUP_NOT_FOUND`, corpo byte-idêntico: não existe ×
  outro tenant × tipo errado × sem READ. É o fechamento do oráculo de existência
  (`.agents/rules/security-standard.md` §3.2.4).
- **Na definição** (`addField`/`updateField`), `lookup_type_id` de **outro tenant** ou inexistente ⇒
  `404` anti-oráculo, via `DocumentTypeRepository.findByIdAndCompany(lookupTypeId, companyId)`
  (`DocumentTypeRepository.java:26`) — mesma mensagem do tipo inexistente; nunca `403`.

### 3.5 Validador puro e tipos de violação (`metadata/api`)

```java
// br.com.fusionlf.ecm.metadata.api.validation.MetadataValueValidator   (ADR §3.7)
List<FieldViolation> validate(List<MetadataDefinition> defs,
                              Map<String, Object> values,
                              MetadataLookupResolver lookup,
                              UUID companyId);

// br.com.fusionlf.ecm.metadata.api.validation.FieldViolation
record FieldViolation(String campo, MetadataViolationReason motivo) {}

// enum MetadataViolationReason — 7 literais, fechado
REQUIRED_MISSING, SHAPE_INVALID, TYPE_MISMATCH, LOOKUP_NOT_FOUND,
REGEX_MISMATCH, BELOW_MIN, ABOVE_MAX
```

- **Puro**: sem Spring, sem JPA, sem I/O além da porta `lookup`. Testável com fakes em memória.
- **Precedência** (primeira que falha vence, ≤1 violação por campo):
  `REQUIRED_MISSING` → `SHAPE_INVALID` → `TYPE_MISMATCH` → `LOOKUP_NOT_FOUND` → `REGEX_MISMATCH` →
  `BELOW_MIN` → `ABOVE_MAX`.
- **Ordem da lista**: `(ordinal ASC, field_key ASC)` da definição — não depende da ordem das chaves no
  JSON recebido.

### 3.6 `updateField` e o ponto único de validação

```java
// br.com.fusionlf.ecm.metadata.api.service.DocumentTypeService  (novo método; addField/removeField permanecem)
MetadataDefinition updateField(UUID typeId, String key, MetadataDefinition field) throws BaseException;
```

| Aspecto | Contrato |
|---|---|
| Rota | `PUT /internal/types/{id}/fields/{key}` |
| Corpo | `FieldSaveDTO` (o mesmo do `POST`, congelado no ADR §3.6) |
| Sucesso | `200` + `FieldResponseDTO` |
| **Imutável** | `field_key` (identidade, é o path), `field_type`, `is_multi`, `lookup_type_id` |
| **Mutável** | `label`, `is_required`, `options`, `value_rules`, `ordinal`, `group_key`, `searchable` |
| Revalida `metadata_json` | **não**, de versão alguma (PRD decisão 2) |
| `addField` | mantém `UNIQUE (document_type_id, field_key)`; campo novo nasce `required=false`, `searchable=false`, `ordinal=0`, `value_rules={}` salvo o que o DTO declare |
| `removeField` | mantém **DELETE físico** (F6) nesta onda; tombstone é C-04 (ADR §3.6, último item) |
| Publica evento | **não** (§2.5) |
| `searchable` pode ser ligado em tipo com documentos | sim — a flag não reescreve valor nenhum (ADR §3.6) |

**Consequências declaradas do corpo `FieldSaveDTO`** (bean validation, `FieldSaveDTO.java:17-30`):

- `key` (`@NotBlank`) e `fieldType` (`@NotNull`) são **obrigatórios no corpo do PUT**, mesmo sendo
  imutáveis: o cliente **reenvia** os valores atuais. Cliente novo que omita ⇒ `400` do
  `handleValidation` (`GlobalExceptionHandler:224-231`), não `409`/`422`.
- `key` do corpo é normalizado por `FieldKey.normalize` e comparado ao `{key}` do path. Divergência ⇒
  **`422 FIELD_KEY_IMMUTABLE`** (§3.6, `ADR.md:287-289`) **ou** **`409 FIELD_IMMUTABLE`** (§8 sub-item
  **(g)**, `ADR.md:441`)? **Q-01 está ABERTA** (§13) — esta SPEC **não** decide. Mudança de
  `field_type`, `is_multi` ou `lookup_type_id` ⇒ **`409`** nos dois textos (não há divergência nesses
  três).

**Ponto único (D2 / §3.7 do ADR)** — inalterado e obrigatório:

```java
void validate(UUID documentTypeId, String metadataJson, UUID companyId);   // document/api/.../port/DocumentTypeValidator.java:7
```

| Call site | Caminho HTTP |
|---|---|
| `DocumentServiceImpl.java:168` | `POST /internal/documents` (multipart, `metadataJson`) |
| `DocumentVersionServiceImpl.java:115` | `POST /internal/documents/{documentId}/versions` **com** `file` |
| `DocumentVersionServiceImpl.java:170` | `POST /internal/documents/{documentId}/versions` **sem** `file` (só-metadado) |

`MetadataDocumentTypeValidator` (document/impl) passa a: parsear o JSON (falha de parse ⇒ `406` com
`violations = []`), delegar a `MetadataValueValidator` e, se a lista não for vazia, lançar
`MetadataInvalidException` com a lista. **Nenhum quarto caminho** pode nascer fora da porta
(ADR §6, proibição 9).

### 3.7 `MetadataInvalidException` — 406 com lista

- Permanece em `document/api`; passa a carregar `List<FieldViolation>` e `HttpStatus.NOT_ACCEPTABLE`.
- `message` = literal `METADATA_INVALID` (não concatena campo nem valor).
- `handleBase` (`GlobalExceptionHandler:203-222`) ganha **um** ramo `instanceof MetadataInvalidException`
  que acrescenta `code` e `violations` — mesmo padrão de `UserInactiveException` (`:206-208`) e
  `RootRepairRequiredException` (`:209-217`). `BaseException` genérica **não** ganha lista.
- Nenhum handler dedicado novo: o 406 vem de `resolveStatus` lendo `ex.getHttpStatus()`
  (`:326-329`).

---

## 4. Contrato HTTP

### 4.1 Endpoints novos e alterados

| # | Método + path | Antes | Depois |
|---|---|---|---|
| E1 | `PUT /internal/types/{id}/fields/{key}` | **não existe** | **novo** — `200` `FieldResponseDTO`; `@HasPermission("TYPE_WRITE")`; erros em §4.4 |
| E2 | `GET /internal/types/{id}` | `fields[]` sem os 6 campos | **mesma rota e status**; cada item de `fields[]` ganha `multi`, `ordinal`, `groupKey`, `searchable`, `lookupTypeId`, `valueRules`; a lista passa a vir ordenada `(ordinal, field_key)` |
| E3 | `GET /internal/types/filter` | `fieldCount` apenas | **inalterado** (não anexa `fields`; `DocumentTypeServiceImpl:170-178`) |
| E4 | `POST /internal/types/{id}/fields` | aceita `key/label/fieldType/required/options` | aceita **também** os 6 campos; `201`; `422` para `value_rules`/lookup inválidos |
| E5 | `DELETE /internal/types/{id}/fields/{key}` | `204` | **inalterado** |
| E6 | `DELETE /internal/types/{id}` (tipo **alvo de lookup**) | `409` + `code=LOOKUP_TARGET_IN_USE` | **novo** — Q-03 decidida 2026-10-27; `TypeInUseException`/`documentCount` **não** se aplica |
| E6 | `POST /internal/documents` | metadado validado por presença | validação completa; recusa agora **406** (era 422) |
| E7 | `POST /internal/documents/{documentId}/versions` | idem | idem (2 call sites: com e sem `file`) |

### 4.2 Envelope do campo na resposta (decisão do ciclo — ADR §7.3 delegou)

`FieldResponseDTO` (e o item de `fields[]` em `DocumentTypeResponseDTO`):

```json
{
  "id": "…uuid…",
  "key": "CPF",
  "label": "CPF do titular",
  "fieldType": "TEXT",
  "required": true,
  "options": null,
  "multi": false,
  "ordinal": 10,
  "groupKey": "IDENTIFICACAO",
  "searchable": true,
  "lookupTypeId": null,
  "valueRules": { "regex": "^[0-9]{11}$", "default": "00000000000" },
  "createdAt": "2026-10-29T10:00:00",
  "updatedAt": "2026-10-29T10:00:00"
}
```

Regras:

- Nomes em **camelCase**, sem prefixo `is` — precedente: `required` para `is_required`
  (`FieldResponseDTO.java:19`).
- `valueRules` **sempre objeto** (`{}` quando vazio), nunca `null` — espelha a coluna `NOT NULL`.
- `groupKey` e `lookupTypeId` são `null` quando ausentes.
- Entrada (`FieldSaveDTO`) aceita exatamente as mesmas 6 chaves. **Aditivo**: cliente que não as envia
  recebe os defaults (`multi=false`, `ordinal=0`, `searchable=false`, `valueRules={}`).
- **Nada de `schema`/`fields` envelope novo**: a resposta continua achatada em `fields[]`
  (`DocumentTypeResponseDTO.java:23`). Reconciliação com o front (`schema.fields`, `type`) é ciclo de
  frontend — R-03.

### 4.3 Corpo do `406` (congelado no ADR §3.5)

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

- Objeto de violação tem **exatamente** `campo` e `motivo` — sem terceira chave, **sem índice de
  elemento** nesta onda.
- `campo` = `field_key`; `motivo` = um dos **7** literais.
- ≤1 violação por campo; ordem `(ordinal, field_key)`.
- JSON malformado ⇒ `406` com `violations: []` e `message = METADATA_INVALID`.
- **Sem eco**: o corpo nunca repete valor submetido; log nunca recebe valor de metadado (RNF-MR-03).

### 4.4 Erros e códigos

| Status | `code` no corpo | Quando | Anti-vazamento |
|---|---|---|---|
| `400` | — (msg de bean validation) | corpo do `PUT`/`POST` sem `key`/`label`/`fieldType`; JSON de `value_rules` não é objeto | não ecoa valor de metadado |
| `404` | — (literal único) | tipo inexistente **ou de outro tenant**; campo inexistente **ou de outro tenant**; `lookup_type_id` inexistente **ou de outro tenant** | corpo **byte-idêntico** nos dois casos (`.agents/rules/security-standard.md` §3.2.4) |
| `406` | `METADATA_INVALID` | valor de metadado inválido (7 motivos) | só `campo` + `motivo`; sem valor |
| `409` | `FIELD_IMMUTABLE` | `field_type`/`is_multi`/`lookup_type_id` divergentes no `PUT` (§3.6) | não revela existência cross-tenant (o escopo já falhou em `404` antes) |
| `409` | — (mensagem literal, como hoje) | `key` já existente em `addField` (`FieldKeyExistsException:14`, `CONFLICT` sem `code`) | idem |
| `422` | — (mensagem de `MetadataSchemaException`) | erro de **definição**: chave desconhecida em `value_rules`, `min > max`, `regex` fora de `TEXT`/com lookup, `default` de tipo errado, lookup declarado em não-`TEXT`, `options` fora de `ENUM`, ENUM sem `options` | não revela dado de valor |
| `401`/`403` | — | sem token / papel sem `TYPE_WRITE` | inalterado |
| `500` | — | não mapeado | genérico (`security-standard.md` §3.1.11) |

Critério de não-vazamento (verificável): para o mesmo verbo, o corpo de `404` de "não existe" e de
"é de outro tenant" é **literalmente igual**; e o corpo de `406` não contém nenhum dos valores
submetidos (assert por substring no IT).

### 4.5 O que **não** muda

- Rotas, verbos e permissões de `POST/DELETE` de campo, `PATCH /{id}/status`, `PUT /{id}`, `DELETE /{id}`.
- `GET`/escrita de documento: rotas, mídia e permissões. Muda **só** o status de recusa de metadado
  (422 → 406) e a riqueza do corpo.
- O `422` de **tipo** (`TypeInUseException`, `TypeImmutableFieldException`, `MetadataSchemaException`)
  e o `422` de arquivo (`FIELD_*`): intocados.
- Nenhum código novo no catálogo de permissões (27 permanecem).

---

## 5. Requisitos funcionais

Formato: **ID — enunciado — critério de aceite verificável — arquivo de prova**.

| ID | Requisito | Critério de aceite | Prova |
|---|---|---|---|
| **RF-MR-01** | `BOOLEAN` é tipo de campo de primeira classe (PRD RF-01; ADR D1) | `POST /fields` com `fieldType=BOOLEAN` ⇒ `201`; valor `{"ATIVO":"sim"}` (string) no write ⇒ `406 TYPE_MISMATCH`; `{"ATIVO":true}` ⇒ aceito | `MetadataFieldTypeIT` |
| **RF-MR-02** | Multi-valor é array JSONB sob a chave, **sem coerção** (ADR D3/§3.3) | campo `multi=true`: `{"TAGS":["a","b"]}` aceito, `{"TAGS":"a"}` ⇒ `406 SHAPE_INVALID`; campo simples + array ⇒ mesmo `406 SHAPE_INVALID`; lista vazia em campo não obrigatório aceita | `MetadataFieldTypeIT` |
| **RF-MR-03** | Lookup: definição aponta tipo do **mesmo tenant**; valor é UUID do documento alvo com READ (PRD RF-02; ADR §3.4) | `lookup_type_id` de outro tenant ⇒ `404`; valor não-UUID ⇒ `TYPE_MISMATCH`; alvo inexistente/de tipo errado/sem READ ⇒ `406 LOOKUP_NOT_FOUND` com **corpo byte-idêntico** nos três; alvo soft-deleted ⇒ **aceito** | `MetadataFieldTypeIT` + `MetadataDefinitionTenantIT` |
| **RF-MR-04** | `default`/`regex`/`min`/`max` são validados na definição e aplicados ao valor (PRD RF-03; ADR §3.2) | definição com chave desconhecida ou `min > max` ⇒ `422`; `default` de tipo errado ⇒ `422`; valor fora de `regex` ⇒ `REGEX_MISMATCH`; abaixo/acima ⇒ `BELOW_MIN`/`ABOVE_MAX`; `regex` em multi aplica a **cada** elemento | `MetadataFieldTypeIT` + `MetadataValidationIT` |
| **RF-MR-05** | Ordem e agrupamento declarados são devolvidos na ordem declarada (PRD RF-04; ADR §3.1) | `GET /internal/types/{id}` devolve `fields[]` em `(ordinal, field_key)` e `groupKey` por campo; empate de `ordinal` desfeito por `field_key` (mesmo resultado de hoje) | `MetadataFieldTypeIT` |
| **RF-MR-06** | `searchable` existe por campo, default `false`, mutável (PRD RF-05; ADR D7) | `addField` sem declarar ⇒ `searchable=false`; `updateField` liga ⇒ `200` e passa a ler `true`; **não** filtra nada nesta onda | `MetadataFieldTypeIT` |
| **RF-MR-07** | Obrigatório ausente ⇒ `406` com a lista de campos (PRD RF-06; ADR §3.5) | 2 obrigatórios ausentes ⇒ `406`, `violations` com 2 entradas, uma por campo, na ordem `(ordinal, field_key)`; `message`/`code` = `METADATA_INVALID` | `MetadataValidationIT` |
| **RF-MR-08** | `updateField` existe e é a única via de alteração (ADR D8/§3.6) | mutáveis (`label`, `is_required`, `options`, `value_rules`, `ordinal`, `group_key`, `searchable`) ⇒ `200`; `field_type`/`is_multi`/`lookup_type_id` divergentes ⇒ `409 FIELD_IMMUTABLE`; `key` (path) divergente ⇒ ver **Q-01** | `MetadataFieldTypeIT` |
| **RF-MR-09** | Alterar o schema **não** toca `metadata_json` de versão existente (PRD decisão 2; ADR §3.6) | hash SHA-256 do `metadata_json` da versão N medido antes e depois de `updateField` (inclusive tornando um campo obrigatório) ⇒ **0 byte alterado**; `GET` da versão continua `200` | `MetadataValidationIT` |
| **RF-MR-10** | Ponto único de validação, os **3** caminhos produzem o mesmo `406` (ADR D2/§3.7) | upload, nova versão com arquivo e versão só-metadado ⇒ mesmo status e **mesmo shape**; JSON malformado ⇒ `406` com `violations: []`; teste unitário prova **1** chamada a `findById` por validação | `MetadataValidationIT` + `MetadataDocumentTypeValidatorTest` |
| **RF-MR-11** | Isolamento derivado por `document_type.company_id` (EX-01; ADR §4) | `addField`/`updateField`/`removeField` em tipo de outro tenant ⇒ `404` com corpo **byte-idêntico** ao de tipo inexistente; query de `metadata_definition` com o tenant errado devolve **zero** linhas; leitura do tipo devolve só os campos do tenant corrente | `MetadataDefinitionTenantIT` |
| **RF-MR-12** | Suíte de tipo não regride e passa a exercitar o contrato real (PRD RF-12) | `DocumentControllerIT:119-127` atualizado de `422` para `406`; `DocumentTypeSecurityIT.EXPECTED` ganha `updateField -> TYPE_WRITE`; verde | os dois ITs |
| **RF-MR-13** | Gate coluna×migration verde para as 6 colunas, pino preservado (PRD RF-09; ADR §8) | `SchemaAlignmentTest` verde; pino `metadata_definition(field_key, field_type, is_required)` (`:99`) intacto; nenhuma migration aplicada editada | o próprio gate |
| **RF-MR-14** | Compatibilidade retroativa do schema e da leitura (PRD decisão 2/3) | definição existente lida após a migration ⇒ `multi=false`, `ordinal=0`, `groupKey=null`, `searchable=false`, `lookupTypeId=null`, `valueRules={}`; versão antiga lida com os mesmos bytes e **nenhuma** validação no read | `MetadataFieldTypeIT` + `MetadataValidationIT` |

---

## 6. Requisitos não funcionais

| ID | Requisito | O que é **medido** e **onde** |
|---|---|---|
| **RNF-MR-01** | **Performance da validação** — o upload não degrada | (a) **1** carga de definição por validação: `verify(typeService, times(1)).findById(...)` em `MetadataDocumentTypeValidatorTest` (hoje já é 1, `MetadataDocumentTypeValidator:36`); (b) o custo cresce com o número de **campos de lookup**, não com o total de campos: ≤ **1** consulta de existência + ≤ **1** resolução de ACL por **alvo distinto** da requisição (contador no fake de `MetadataLookupResolver`, unit); (c) no IT, contagem de statements Hibernate (`application-it.properties:3`, precedente `AclNPlusOneIT`) para upload com 20 campos — **sem** lookup: statements de metadado **iguais** aos de hoje; com 1 lookup: **+2 no máximo**. **Wall-clock p95 não é critério** (flaky em CI; não é medida, é ruído). Local: `MetadataValidationIT` §"statement budget". |
| **RNF-MR-02** | **Compatibilidade retroativa** | (a) migration só adiciona e usa defaults ⇒ nenhuma linha existente viola `CHECK` (ADR §3.1, declarado); (b) `GET /internal/types/{id}` é **aditivo** (chaves novas; nenhuma removida/renomeada) — verificado por teste de contrato em `DocumentTypeControllerIT`; (c) documento existente: leitura não valida (RF-MR-14); (d) 5 literais ⊃ 4 antigos ⇒ nenhum valor de `field_type` existente fica órfão. |
| **RNF-MR-03** | **Segurança do contrato de erro** | (a) `406` nunca contém valor submetido (assert por substring negativa com o valor enviado) nem PII; (b) `404` byte-idêntico entre "não existe" e "outro tenant" (`MetadataDefinitionTenantIT`); (c) nenhum valor de metadado em log (`grep` no caminho + revisão de `security-review` §4 item 10); (d) `@HasPermission` em toda rota (item 1 do checklist). |
| **RNF-MR-04** | **Determinismo** | Duas execuções com o mesmo payload produzem `violations` na **mesma ordem** e com o **mesmo conjunto** (ordem derivada de `(ordinal, field_key)`, não da ordem das chaves do JSON). Assert: o IT envia as chaves em ordem alfabética inversa e espera a ordem da definição. |

**Não é RNF deste ciclo** (declarado para não virar promessa vazia): latência absoluta de upload,
throughput, uso de memória, plano de execução do filtro (C-05) e qualquer métrica de índice.

---

## 7. Invariantes

### 7.1 Entidade (`metadata_definition`)

| ID | Invariante |
|---|---|
| **INV-E1** | `(document_type_id, field_key)` é única — `uq_metadata_definition_type_key` **preservada** (F2) |
| **INV-E2** | `ordinal >= 0`; `ordinal` **não** é único (empate desfeito por `field_key`) |
| **INV-E3** | `lookup_type_id` só existe com `field_type = 'TEXT'` |
| **INV-E4** | `value_rules` é sempre **objeto** JSONB, nunca `null`, nunca array |
| **INV-E5** | `field_key`, `field_type`, `is_multi` e `lookup_type_id` **não** mudam depois de criados (nem por `updateField`, nem por `addField` de chave existente) |
| **INV-E6** | `options` só em `ENUM` e obrigatório em `ENUM` (regra existente, `MetadataSchemaValidator:46-52`); `multi=true` **não** relaxa isso |
| **INV-E7** | `group_key` casa `^[A-Z0-9_]{2,60}$` quando não nulo |
| **INV-E8** | `default` em `value_rules` tem o tipo JSON do campo; em `multi=true` é **array** desses escalares |

### 7.2 Fluxo

| ID | Invariante |
|---|---|
| **INV-F1** | Validação de valor acontece **só** no write, nos **3** call sites da porta; **zero** validação no read; **zero** validação retroativa |
| **INV-F2** | ≤ **1** violação por `campo`, aplicando a **primeira** regra que falha na precedência de §3.5 |
| **INV-F3** | `violations` ordenadas por `(ordinal ASC, field_key ASC)` da definição |
| **INV-F4** | As 4 causas de lookup falho produzem **o mesmo** `406 LOOKUP_NOT_FOUND`, corpo byte-idêntico; nunca `403`, nunca `404` de recurso |
| **INV-F5** | `406` não ecoa valor submetido; log não recebe valor de metadado |
| **INV-F6** | Campo novo nasce `required=false`, `searchable=false`, `ordinal=0`, `value_rules={}` (PRD decisão 3) e `default` **não** é materializado (D9) |
| **INV-F7** | `removeField` continua sendo DELETE físico nesta onda (C-04 substitui) |

---

## 8. Estratégia de testes

### 8.1 Unitário (Surefire, `mvn test`)

| Alvo | Classes | Cobertura exigida |
|---|---|---|
| `MetadataValueValidator` | `MetadataValueValidatorTest` (`metadata/api`) | os 7 motivos, a precedência (cada par adjacente), shape escalar×array, multi com lista vazia, `null` ≡ ausente, campo fora do schema ignorado, ordem determinística |
| `MetadataSchemaValidator` (extensão) | `MetadataSchemaValidatorTest` (existente, `metadata/impl`) | `value_rules`: chave desconhecida, `null` como ausência, `regex` fora de `TEXT`/com lookup, `min`/`max` por tipo, `min > max`, `default` de tipo errado, `default` array em multi, `is_multi`; lookup em não-`TEXT` |
| `MetadataDocumentTypeValidator` | `MetadataDocumentTypeValidatorTest` (novo, `document/impl`) | JSON malformado ⇒ 406 com lista vazia; 1 `findById` por validação (RNF-MR-01a); delegação à `MetadataValueValidator`; tipo de outro tenant ⇒ 404 |
| `DocumentTypeServiceImpl.updateField` | `DocumentTypeServiceImplTest` (existente) | imutáveis recusados; mutáveis aplicados; `lookup_type_id` de outro tenant ⇒ 404; campo inexistente ⇒ 404; nada de `publisher` |

Proibido no unitário (regra da casa): `@SpringBootTest`, `@WebMvcTest`, H2, `Thread.sleep`.

### 8.2 Integração (Failsafe, dentro de `mvn clean install`; `AbstractIT` + Testcontainers PostgreSQL 16)

Local: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/` (hoje com **1**
arquivo, `DocumentTypeControllerIT`).

| IT (novo) | Blocos mínimos |
|---|---|
| `MetadataFieldTypeIT` | RF-MR-01, 02, 03 (definição), 04 (definição), 05, 06, 08, 14(a); bloco (h) do ADR §8: `addField`/`removeField` seguem funcionando com DELETE físico |
| `MetadataValidationIT` | RF-MR-02 (valor), 03 (valor), 04 (valor), 07, 09, 10, 14(b); bloco (h) do ADR §8: `422` de definição continua `422`; RNF-MR-01(c) contagem de statements; RNF-MR-03(a) sem eco; RNF-MR-04 determinismo |
| `MetadataDefinitionTenantIT` | RF-MR-11 (a/b/c/d) — **mitigação compensatória nomeada pela EX-01**, não IT de cortesia |

`MetadataDefinitionTenantIT` precisa de **dois** tenants: `AbstractIT` já oferece
`bearerForCompany(...)`/`bearerForCompany(userId, companyId, companyUser, roles)` e
`seedAclFixtureRows()`; o segundo tenant é semeado por JDBC no próprio IT.

### 8.3 Gates estáticos (obrigatórios, sem IT novo)

| Gate | Uso |
|---|---|
| `SchemaAlignmentTest` (`mvn test -pl bootstrap`) | 6 colunas novas de `MetadataDefinitionEntity` com contraparte na migration; pino `:99` preservado; `ddl-auto=none` e `flyway.locations` (cobertos pelo próprio teste) |
| Recomendado (não obrigatório) | acrescentar `valueRules` ao pin de JSONB (`SchemaAlignmentTest:353-358`) — fecha a lacuna declarada em §3.2 |

### 8.4 Mudanças em testes existentes (declaradas, não "afrouxadas")

| Arquivo | Mudança | Razão |
|---|---|---|
| `DocumentControllerIT.java:119-127` | `isUnprocessableEntity()` → `isNotAcceptable()`; renomear `whenCreateInvalidMetadata_thenReturn422` e o `@DisplayName` | PRD §16, Q-01 |
| `DocumentTypeSecurityIT.java:25-33` | `EXPECTED` ganha `"updateField" -> "TYPE_WRITE"` | rota nova (§1.3) |
| `DocumentTypeControllerIT` | casos de contrato para os 6 campos novos na resposta (aditivo) | RNF-MR-02(b) |

`DocumentTypeControllerIT` é **mock-only** (`@MockitoBean DocumentTypeService`,
`DocumentTypeControllerIT.java:46-47`): ele **não** prova banco, migration nem JSONB. A prova de
persistência/ordenação é dos 3 ITs de §8.2 — não se declara "coberto" por ele.

---

## 9. Rastreabilidade RF → ADR-001 → prova

| RF | Decisão do ADR-001 | Seção do ADR | IT / gate |
|---|---|---|---|
| RF-MR-01 | D1 (5 literais via DDL) | §2, §3.1 | `MetadataFieldTypeIT` |
| RF-MR-02 | D3 | §3.3 | `MetadataFieldTypeIT`, `MetadataValidationIT` |
| RF-MR-03 | D4 | §3.4 | `MetadataFieldTypeIT`, `MetadataDefinitionTenantIT` |
| RF-MR-04 | D1 (`value_rules`) | §3.2 | `MetadataFieldTypeIT`, `MetadataValidationIT` |
| RF-MR-05 | D1 (`ordinal`, `group_key`) | §3.1 | `MetadataFieldTypeIT` |
| RF-MR-06 | D7 | §3.1, §3.6 | `MetadataFieldTypeIT` |
| RF-MR-07 | D6 | §3.5 | `MetadataValidationIT` |
| RF-MR-08 | D8 | §3.6 | `MetadataFieldTypeIT` |
| RF-MR-09 | D8 (última linha) + PRD decisão 2 | §3.6 | `MetadataValidationIT` |
| RF-MR-10 | D2 | §3.7 | `MetadataValidationIT`, `MetadataDocumentTypeValidatorTest` |
| RF-MR-11 | D5 / EX-01 | §4 | `MetadataDefinitionTenantIT` |
| RF-MR-12 | consequência declarada | §6 ("O 406 muda expectativa de teste existente") | `DocumentControllerIT`, `DocumentTypeSecurityIT` |
| RF-MR-13 | consequência declarada | §6, §9 | `SchemaAlignmentTest` |
| RF-MR-14 | D9 + PRD decisões 2/3 | §2, §3.6 | `MetadataFieldTypeIT`, `MetadataValidationIT` |

**Nenhum RF sem âncora** em ADR-001. Os dois RF que não são decisão literal do ADR (RF-MR-12,
RF-MR-13) derivam de consequências que o próprio ADR declara (§6 e §9).

---

## 10. Riscos e mitigação

| # | Risco | Mitigação |
|---|---|---|
| **R-01** | O gate `SchemaAlignmentTest` só registra **1** coluna por `ALTER TABLE` (F11, simulação em §0) ⇒ 5 colunas "sem migration" e build vermelho | DDL em **6 statements** (§2.1). Provado pela simulação antes da escrita do código |
| **R-02** | O gate compara **coluna**, não `CHECK`/FK/índice ⇒ DDL divergente do ADR (`CHECK` errado, FK ausente, índice trocado) passaria **verde** | `MetadataFieldTypeIT` exercita `BOOLEAN`, multi e lookup **em runtime** — se um `CHECK`/FK não existir, o caso que deveria ser recusado pelo banco é o que falha. Nenhuma constraint é assertada por texto: a garantia é comportamental, e está declarada como tal |
| **R-03** | **Divergência UI×API medida** (F24): `TypeFormModal.vue:123` envia `schema`, `DocumentFormModal.vue:50` lê `schema.fields`, o DTO expõe `fields`, e `documentType.ts:3` não conhece `BOOLEAN`/multi/lookup | Frontend **fora de escopo** (§12). O envelope de §4.2 é backend-only e **aditivo**; a reconciliação (`schema` × `fields`, `type` × `fieldType`) é ciclo de frontend. Declarar que **RF-MR-05 não está completo para o usuário** até lá — API verde ≠ tela pronta |
| **R-04** | Mudança 422 → 406 quebra expectativa de teste verde e muda contrato de erro de cliente | Declarada no PRD §16 e no ADR §6; `DocumentControllerIT:119-127` atualizado na **mesma** task (RF-MR-12) |
| **R-05** | FK `ON DELETE RESTRICT` nova: `DELETE /internal/types/{id}` de um tipo que é alvo de lookup passa a estourar `DataIntegrityViolationException` ⇒ hoje cairia no catch-all e viraria **500** (`DocumentTypeServiceImpl:226-228`) | **Fechado por Q-03 (2026-10-27):** interceptar a violação da FK de lookup **antes** do catch-all e responder **`409 LOOKUP_TARGET_IN_USE`** (exceção nova). `TypeInUseException` (`:216-219`) **não** é reusada: ela carrega `documentCount`, que mentiria com `0` |
| **R-06** | Lookup consome READ do ator ⇒ usuário não referencia documento que não pode ler (restrição de produto aceita) | Declarado no ADR §6 (negativas). Nenhuma mitigação de código; a alternativa reabre o oráculo |
| **R-07** | Corpo do `PUT` é `FieldSaveDTO` ⇒ cliente **precisa** reenviar `key` e `fieldType` (bean validation); omissão dá `400`, não `409` | Declarado em §3.6; coberto por caso de IT; evita "campo imutável" virar `400` surpresa |
| **R-08** | `schemaHash` (`DocumentTypeServiceImpl:308-316`) ignora as 6 colunas ⇒ dois schemas diferentes produzem o mesmo hash no `TypeChanged` | **Não** corrigir aqui: ADR §7.3 diz que ajustar `schemaHash` é do ADR-002. Declarado como estado real, consumido por C-04 |
| **R-09** | `value_rules` malformado (não-objeto) gravado por fora da aplicação derruba o parse na leitura | `CHECK (jsonb_typeof = 'object')` no banco + validação na aplicação; violação fora da app é risco aceito (ADR §3.1.1) |

---

## 11. Delta Specs (aplicado no `archive`; nada é aplicado agora)

Alvos conferidos por leitura. Linhas citadas são as reais.

### 11.1 `Delta: .agents/rules/security-standard.md` — **MODIFIED**

Local: §5.2, tabela **EX-01**, linha "Mitigação compensatória" (hoje `:645`):

- **Antes**: `(2) IT de isolamento dedicado provando que tipo de outro tenant não expõe definições — a ser criado no ADR (a) como MetadataDefinitionTenantIT`
- **Depois**: citar que `MetadataDefinitionTenantIT` **existe** e onde roda (`backend/bootstrap/src/test/.../it/metadata/`), mantendo o gatilho de revisão da EX-01 (onda 7, até 2027-06-17) **intacto**. A garantia **permanece** 🟠 parcial — a exceção não muda de nível por o IT existir.

Nenhuma outra linha de `.agents/rules/**` afirma coisa que este ciclo torne falsa: `grep -rn "metadata" .agents/rules/*.md` → só as duas ocorrências acima em `security-standard.md` e as contagens de IT em `backend-integration-tests.md`/`harness-config.md` (tratadas em 11.2).

### 11.2 `Delta: AGENTS.md` — **MODIFIED**

| Linha | Hoje | Depois |
|---|---|---|
| `:36` | contagens de IT: **105** em `bootstrap` (104 concretas) + **1** em `metadata/web/internal` = **106** | recontar após o ciclo (entram 3 ITs em `bootstrap` ⇒ **108/107/109** pela mesma regra) e ajustar a frase |
| `:37` | "**Migrations (25 aplicadas, 2026-09-27)** … última `V20260927001__converge_tenant_roots.sql`" | fato medido hoje: **34** migrations em `src/main/resources` (F22) e última `V20261014004__chk_root_parent_hardening.sql`; passa a incluir `V20261029001__metadata_rich_fields.sql`. **A frase de `:37` já estava obsoleta antes deste ciclo** — a correção é a mesma linha |

### 11.3 `Delta: .doc/roadmap-produto.md` — **MODIFIED**

Linha `:52` descreve o catálogo "**Raso**" como `field_type ∈ {TEXT,NUMBER,DATE,ENUM}` e `options TEXT`.
Depois de C-03 o estado deixa de ser "raso". Substituir a célula pelo estado real (5 literais, 6 colunas
novas) e manter a referência à migration original como **histórico**.

### 11.4 `Delta: .doc/roadmap-mvp-beta.md` — **MODIFIED**

Linha `:30`: "Próximo `NNN` livre: **`V20260912001`**" — já obsoleto (maior versão é `V20261014004`,
F22). Após este ciclo, o próximo livre é `V20261030001` (ou o primeiro não usado); atualizar a linha.

### 11.5 Conferidos e **não** alterados (com razão)

| Alvo | Razão |
|---|---|
| `.doc/especificacao-requisitos-ecm.md:40,179` ("índice GIN ausente") | É **C-05**, não C-03. A afirmação continua **verdadeira** depois deste ciclo — índice GIN nenhum é criado aqui |
| `.doc/arquitetura-backend.md` (menções a `metadata` em `:74,82,139,164`) | Descrevem dependências de módulo e bypass de ACL removido; nada muda |
| `.agents/rules/backend-coding-standards.md` | Não afirma nada sobre tipos de metadado, `updateField` ou 422/406 de metadado |
| `.agents/rules/db-migration-flyway.md` | Regras genéricas (naming, idempotência, gate) — este ciclo **cumpre**, não altera |
| `spec-developed.md` | Append de entrada (processo, sem linha a corrigir) |

---

## 12. Fora de escopo (declarado, não implicado)

1. **C-04 / ADR-002** (aceito, `9e9a24f`): `schema_version` em `document_type`, histórico
   append-only, `document_versions.schema_version`, herança/`parent_type_id`, profundidade, recusa de
   ciclo, override, **tombstone `deprecated_at`** e a mudança de semântica de `removeField`. Inclui
   **não** corrigir `schemaHash` (ADR §7.3).
2. **C-05 / ADR-003** (aceito, `1de1bc0`): índice GIN, coluna alvo, operador, filtro
   `metadataField`/`metadataValue`, recusa de campo não pesquisável. `searchable` é entregue **como
   coluna**; nenhum consumidor nasce aqui.
3. **Frontend**: nenhum `.vue`, store, service ou i18n deste ciclo. A divergência `schema` × `fields` ×
   `type` (F24) permanece e está declarada em R-03.
4. **Reescrever/migrar/revalidar `metadata_json`** de versão existente (PRD §7).
5. **Materializar `default`** no `metadata_json` (D9 — decisão nova, não ajuste).
6. **Pertinência de valor `ENUM` a `options`** (exige formato congelado **e** motivo novo no enum —
   ADR §7.3).
7. **Permissões**: catálogo, L1/L2 e os 27 códigos intocados; `searchable` não é permissão.
8. **MFA/segurança de autenticação**, busca full-text, taxonomia, versionamento MAJOR/MINOR de
   documento, OCR/preview (C-04+ do roadmap).

---

## 13. Perguntas abertas (lacunas do ADR-001 que esta SPEC não decide)

| # | Lacuna | Por que não decido | Custo de cada opção |
|---|---|---|---|
| **Q-01** (bloqueante para RF-MR-08) — **REABERTA em 2026-10-27** | `field_key` divergente no `PUT` (após `FieldKey.normalize`) ⇒ **`422 FIELD_KEY_IMMUTABLE`** (§3.6, `ADR.md:287-289`) ou **`409 FIELD_IMMUTABLE`** (§8 sub-item (g), `ADR.md:441`)? | Duas passagens do **mesmo** ADR `accepted` dão códigos diferentes para a **mesma** chave. Nenhuma das leituras é absurda: 422 trata divergência corpo×path como validação de forma; 409 trata como conflito de estado. Escolher **emenda** o ADR-001 (ou o §3.6, ou o §8(g)) — e emenda de ADR `accepted` não é do autor da SPEC | **(a) 422**: emenda só a redação de §8(g), preserva a interface congelada · **(b) 409**: unifica com os outros 3 imutáveis, exige emendar §3.6 (interface congelada) · **(c) emendar o ADR-001 com um adendo datado** que declare o par definitivo e mande os dois textos apontarem para ele. Qualquer opção custa 1 caso de IT |
| ~~**Q-02**~~ **RESOLVIDA (2026-10-27 — decisão do owner)** | ACL **indisponível** no `canReference` ⇒ propaga **`503`** (`aclUnavailable`, o mesmo envelope da leitura, `DocumentServiceImpl:493-495`); `false` **só** para "sem READ" e para "não existe / tipo errado / outro tenant". Base: falha de infraestrutura **não** é resposta negativa de negócio — devolver `406 LOOKUP_NOT_FOUND` para todo valor de lookup tornaria o upload impossível e esconderia a causa | Decidido: infra ≠ negócio. Fail-closed nas duas opções, mas só o `503` é diagnosticável e consistente com o caminho de leitura | 1 caso de IT (`MetadataFieldTypeIT` (c2): ACL off ⇒ 503, não 406) |
| ~~**Q-03**~~ **RESOLVIDA (2026-10-27 — decisão do owner)** | Tipo alvo de lookup ⇒ `DELETE` responde **`409 LOOKUP_TARGET_IN_USE`** (código **novo**), **não** `TYPE_IN_USE`. Base: `TYPE_IN_USE` carrega `documentCount` (`long`), que existe para dizer "tem documentos"; usá-lo com `0` para outra causa **mente no contrato** | Decidido: código preciso > reúso que engana. Custo aceito | 1 exceção + 1 caso de IT + 1 linha de contrato |

**Decisão declarada, não-lacuna** (para o PLAN não reabrir): campo fora do schema no `metadata_json` é
**aceito e ignorado** (§3.3) — recusar exigiria um 8º motivo, e o enum é fechado por decisão do ADR.

---

## 14. Validação contra `asserts/spec-gate.md`

### 1. Integridade arquitetural

- [x] **ADRs — governante citado, não recriado.** ADR-001 `accepted` na abertura e tabela de
      transposição em §1.1; nenhuma decisão nova de contrato. Evidência: `ADR.md:32-34` (interface
      congelada = §3), `:37` (status `accepted`, `2ba6ec7`), `ADR-INDEX.md:13` (`merged`).
- [x] **DDD Modular — camadas `api`/`impl`/`web` respeitadas.** Tabela §1.2: validador puro e tipos de
      violação em `metadata/api` (ADR §3.7), porta `DocumentTypeValidator` em `document/api`
      (`:7`), adapter + `DocumentLookupResolver` em `document/impl`. Nenhum import de `impl` em `api`;
      nenhuma dependência nova entre módulos (F15).
- [x] **Segurança/IAM — `@HasPermission` por rota + papéis.** §1.3 com a linha do catálogo
      (`PermissionCatalog.java:131` → `TYPE_WRITE = {PLATFORM_ADMIN, COMPANY_ADMIN}`; `:130` →
      `TYPE_READ` inclui `COMPANY_MEMBER`). JWT/autenticação **não muda** (nenhuma rota pública nova;
      nenhuma rota entra em `SecurityConfig`).

### 2. Modelo de dados e eventos

- [x] **ERD incluído.** §2.3 (mermaid), com `document_type` / `metadata_definition` /
      `documents` / `document_versions` e as duas arestas de `metadata_definition` (tipo pai e alvo de
      lookup).
- [x] **Event Registry — declarado "não aplicável" com razão.** §2.5: nenhum evento novo; `addField`
      e `removeField` não publicam hoje (`DocumentTypeServiceImpl:234-286`), `updateField` segue a
      mesma regra, e `schemaHash`/`TypeChanged` são de C-04 (ADR-001 §7.3; F21).
- [x] **Migration Flyway planejada com `V{YYYYMMDD}{NNN}`.** §2.4:
      `V20261029001__metadata_rich_fields.sql` (nome congelado no ADR §9), `ddl-auto=none` preservado,
      nenhuma migration aplicada editada, `20261029001 < 20261117001` (ADR-003 §8).

### 3. Qualidade e testabilidade

- [x] **Invariantes de entidade.** §7.1, `INV-E1..E8` — inclui os exigidos: unicidade
      `(document_type_id, field_key)` (E1), `ordinal >= 0` (E2), `lookup_type_id` só em `TEXT` (E3),
      `value_rules` sempre objeto (E4), imutabilidade dos 4 campos (E5).
- [x] **Invariantes de fluxo.** §7.2, `INV-F1..F7` — validação no write nos 3 pontos (F1), erro por
      campo (F2), sem eco de valor (F5).
- [x] **Test Strategy.** §8: unit para o validador puro e para o adapter (com `times(1)` de
      performance), IT para os **3** caminhos + definição + tenant, e os gates estáticos. §8.4 declara
      as mudanças em testes existentes (422→406, `EXPECTED`).

### 4. Estrutura e escopo

- [x] **Single File.** Este documento é o único artefato do ciclo; nenhum anexo externo.
- [x] **Domínio claro.** `metadata` (schema do tipo) + `document` (validação do valor), declarado no
      cabeçalho e em §1.2. `document` só aparece onde o ADR manda: porta e adapter.

**Resultado**: 11/11 critérios ✅ (3 + 3 + 3 + 2 checkboxes do gate). **Não** há critério `N/A` — o ciclo
tem DDL, HTTP e validação, logo todos os blocos do gate se aplicam.
