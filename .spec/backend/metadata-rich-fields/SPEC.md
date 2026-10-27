# SPEC — `metadata-rich-fields` (C-03, onda 1)

> **PRD**: `.spec/prd/prd-metadados-ricos/PRD.md` — **aprovado** 2026-10-26 (§16, Q-01 = **406**).
> **ADR governante**: `.spec/prd/prd-metadados-ricos/ADRs/ADR-001-modelo-de-campo-e-validacao/ADR.md`
> — `accepted` (merge local `2ba6ec7`). **Esta SPEC não recria decisão**: transcreve a interface
> congelada (§3) e só decide o que o ADR delegou explicitamente ao ciclo (envelope do DTO, §7.3 do ADR;
> DDL em statements, §9 do ADR).
> **Domínio**: `metadata` (schema do tipo) + `document` (validação do valor no write). Dois módulos,
> um contrato.
>
> **`Q-01` — RESOLVIDA pelo ADENDO-01 (2026-10-27).** A divergência §3.6 × §8(g) do ADR-001 era real
> e foi decidida pelo owner no adendo
> `.spec/prd/prd-metadados-ricos/ADRs/ADR-001-modelo-de-campo-e-validacao/ADENDO-01-codigo-field-key.md`
> (`accepted`): **`422 FIELD_KEY_IMMUTABLE`** para `key` do corpo divergente do path e **`409
> FIELD_IMMUTABLE`** para `field_type`/`is_multi`/`lookup_type_id`. Este documento **transcreve** o
> adendo em §3.6, no `RF-MR-08` e nos blocos (g1)/(g2)/(g3) do `MetadataFieldTypeIT` — e **não** decide
> nada sobre ele. A leitura que retirou a `Q-01` (linha do ADR truncada por `cut -c1-200`) fica
> retratada, não reparada por reinterpretação: quem resolveu foi o adendo, não esta SPEC.
> **Status**: `draft` — **rodada de correção de 2026-10-27 aplicada** (§0.3); aguardando re-revisão de
> terceiro (`spec-review` / `security-review`) e portão humano.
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
| F17 | `DocumentControllerIT` espera **422** para metadado inválido (mock de serviço; assere só o status) | leitura | `backend/bootstrap/src/test/.../it/document/DocumentControllerIT.java:118-128` |
| F18 | `TYPE_WRITE` = `{PLATFORM_ADMIN, COMPANY_ADMIN}`; `TYPE_READ` = `{PLATFORM_ADMIN, PLATFORM_SUPPORT, COMPANY_ADMIN, COMPANY_MEMBER}` | leitura do catálogo | `backend/security/impl/.../permission/PermissionCatalog.java:130-131` |
| F19 | `DocumentTypeSecurityIT` fixa método→permissão num `Map` explícito — rota nova sem linha lá **não** é pega, rota listada sem anotação é | leitura | `backend/metadata/web/internal/src/test/.../DocumentTypeSecurityIT.java:25-33,36-48` |
| F20 | `generate_statistics=true` **já** está ligado no perfil de IT (há precedente de contagem de statements) | leitura | `backend/bootstrap/src/test/resources/application-it.properties:3`; precedentes `it/accesscontrol/AclNPlusOneIT.java`, `AclPerformanceIT.java:672` |
| F21 | `schemaHash` do `TypeChanged` deriva de `key:type:required` — **ignora** as 6 colunas novas | leitura | `DocumentTypeServiceImpl.java:308-316` |
| F22 | `V20261029001` (nome congelado do ADR §9) **não existe** no disco; a maior versão é `V20261014004`; há **34** migrations em `src/main/resources` | `find … | wc -l` ⇒ 34; `sort | tail -1` ⇒ `V20261014004` | — |
| F23 | `MetadataDefinition` (domínio) e `MetadataDefinitionEntity` **não** têm nenhum dos 6 campos novos | leitura | `.../api/domain/MetadataDefinition.java:14-20`; `.../impl/entity/MetadataDefinitionEntity.java:21-38` |
| F24 | UI×API diverge: o front envia `schema.fields` com `type`, o back devolve `fields` com `fieldType`; o tipo do front não conhece `BOOLEAN` | leitura | `frontend/src/modules/types/components/TypeFormModal.vue:123`; `frontend/src/modules/documents/components/DocumentFormModal.vue:50`; `frontend/src/modules/types/model/documentType.ts:3,13-15,23`; `.../dto/DocumentTypeResponseDTO.java:23` |
| F25 | `metadata/web/internal` **não** declara Failsafe (só Surefire com include inócuo) ⇒ `DocumentTypeSecurityIT` só roda com `-Pintegration` | leitura | `backend/metadata/web/internal/pom.xml:80-90`; regra em `.agents/rules/backend-integration-tests.md` §"Exceção medida (1 classe)" |
| F26 | `handleBase` só acrescenta `code` para **3** tipos (`UserInactiveException` `:206-208`, `RootRepairRequiredException` `:209-217`, `CountedConflict` `:218-220`) e `BaseException` **não tem** campo `code`; o precedente de "interface em `commons/api` reconhecida pelo handler" é `CountedConflict` | leitura | `backend/security/impl/.../web/advice/GlobalExceptionHandler.java:202-222`; `backend/commons/api/.../exceptions/BaseException.java:7-49`; `.../exceptions/CountedConflict.java:3-8` |
| F27 | O envelope `aclUnavailable` está em `:741-743`; `:492-496` é `requireDocument` (**chamador**, não envelope); o predicado estrutural "ACL indisponível" é `requireAclAvailable` | leitura | `backend/document/impl/.../service/DocumentServiceImpl.java:741-743`, `:735-739`, `:492-496` |
| F28 | `AclGate.load` **lança** `BaseException(…, 503)` em falha de infra (enforcement off `:146-151`; factory `:190-192`; catch de dependência `:67-72`) e **não** devolve `null` no caminho normal (devolve `NodePermissionResolver.resolve(...)` em `:65-66`) | leitura | `backend/access-control/impl/.../service/AclGateImpl.java:55-73,146-151,190-192` |
| F29 | Com `atlas.acl.enforcement.enabled=false` **toda** a superfície de conteúdo responde `503` (não só o lookup) ⇒ essa flag **não** serve para forçar "ACL indisponível só no lookup" | leitura | `backend/bootstrap/src/main/resources/application.properties:27`; `backend/bootstrap/src/test/.../it/accesscontrol/AclEnforcementDisabledFailClosedIT.java:35,85-94` |
| F30 | `@MockitoSpyBean` já é usado neste repo (spy que delega ao bean real por padrão) | leitura | `backend/bootstrap/src/test/.../it/accesscontrol/EveryoneAuditRollbackIT.java:26,48`; `.../it/registration/RootOnboardingIT.java:16,30` |
| F31 | `documents` é **soft-delete** (`setDeletedAt`) e `document_type_id` é **anulável** ⇒ existe documento sem tipo (controle de medição de statements) | leitura | `DocumentServiceImpl.java:320`; `backend/document/dbupdate/.../V20260910003__create_document.sql:28` |
| F32 | `TypeInUseException` é **409** (`CONFLICT`) e carrega `documentCount` — a frase de §4.5 que a chamava de `422` estava **errada** | leitura | `backend/metadata/api/.../exception/TypeInUseException.java:17,26-27` |
| F33 | `addField` converte **qualquer** `DataIntegrityViolationException` do `save` em `FieldKeyExistsException` (409 "field key already exists") | leitura | `DocumentTypeServiceImpl.java:251-258` |
| F34 | `AbstractRepository.delete` = `entityManager.remove` **sem flush**; existe `flush()` público | leitura | `backend/commons/impl/.../repository/AbstractRepository.java:161-165`, `:185-186` |
| F35 | `MetadataSchemaValidator.validateField` valida **só** `key`, `label`, tipo e `options` — nenhum dos 6 campos novos, nenhum limite de regex | leitura | `backend/metadata/impl/.../validation/MetadataSchemaValidator.java:34-53` |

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
| ADR-001 **§8**, sub-item **(g)** da linha `MetadataFieldTypeIT` (`ADR.md:441`): "recusa `field_key`/`field_type`/`is_multi`/`lookup_type_id` (**409** `FIELD_IMMUTABLE`)" | ADR-001 **§3.6** (`ADR.md:287-289`): `key` do corpo divergente do path ⇒ **422** `FIELD_KEY_IMMUTABLE` | **resolvido pelo ADENDO-01** (`accepted`, 2026-10-27): o par é 422 para o corpo×path e 409 para os três imutáveis; §3.6 fica intacto e §8(g) recebeu ponteiro. Transcrito em §3.6/§5/§8.2 — **não** é mais pergunta (§13). Citado como "linha g" por engano: é sub-item (g) |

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
| D6-b / Q-01 — imutabilidade: **422** `FIELD_KEY_IMMUTABLE` (corpo×path) e **409** `FIELD_IMMUTABLE` (os três imutáveis) | `ADENDO-01-codigo-field-key.md` §2–§4 (`accepted`; ADR §3.6 intacto, §8(g) com ponteiro) | transcreve o par e exige os **3 casos** do adendo §4 no `MetadataFieldTypeIT` (§3.6, RF-MR-08, §8.2) — **sem** decidir nada |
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
| `CodedException` (interface), `FieldImmutableException`, `FieldKeyImmutableException`, `LookupTargetInUseException`, `MetadataLookupUnavailableException`, `MetadataRegexGuard` | `metadata/api` (a interface em `commons/api`) | o `code` do corpo é dado de contrato (§3.8); `commons/api` é o shared kernel e **não** pode depender de `metadata/api` — por isso a interface mora lá e as exceções moram aqui |
| `MetadataDefinitionEntity`, mapeamento, `MetadataSchemaValidator` (extensão), `DocumentTypeServiceImpl` (`addField`/`updateField`/`delete`) | `metadata/impl` | JPA + regra de definição |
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
- **S-8 (declarado, não corrigido):** esse IT vive em `metadata/web/internal`, que **não** declara
  `maven-failsafe-plugin` (F25) ⇒ roda **só** com `-Pintegration`; no build padrão (`mvn clean install`,
  `commands.suiteFull`) a rota nova fica **sem cobertura de matriz L1**. Isso **não** bloqueia a prova
  deste ciclo por dois motivos, ambos verificáveis: (a) o portão L1 da rota é a **anotação**
  `@HasPermission("TYPE_WRITE")` no handler, contada estaticamente pelo item 1 do checklist de
  segurança (`security-standard.md` §4) sem depender do IT; (b) a evidência do ciclo inclui **uma**
  execução de `mvn clean install -Pintegration` (o profile existe no reactor), registrada no harness do
  ciclo. O débito de a classe não rodar no build padrão é **pré-existente** e está em
  `.spec/tech-debts/integration-test-skip-switch/TASKS.md` (TD-03) — este ciclo não o resolve nem o
  agrava.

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
| C8 | **nada** amarra `lookup_type_id` ao tenant do tipo dono — a FK é global (`fk_metadata_definition_lookup_type`) | **não garantido** — ver Q-04 |

**O que o banco NÃO garante** (declarado, é o preço de D2 no ADR §3.1.1): valor em `metadata_json`
(está em **outra tabela**, F13), `min <= max`, pertinência de ENUM a `options` e existência/ACL do
alvo de lookup. Um `INSERT`/`UPDATE` fora da aplicação pode gravar valor inválido.

**Regra de uso do `CHECK` (achado `C5` da revisão):** os invariantes `C2`, `C3`, `C4`, `C6` e `C7`
são **defesa em profundidade**, nunca o mecanismo que decide status HTTP. `ordinal`/`group_key`/
`value_rules`/`lookup_type_id` são validados **antes** do banco — na borda (`FieldSaveDTO`, ⇒ `400`) e no
validador de domínio (`MetadataSchemaValidator`, ⇒ `422`), conforme §3.6.1. Violação de `CHECK` que
**atinja** o banco é sinal de bug de aplicação, não erro de cliente: o catch atual que a rotula 409
"field key already exists" (`DocumentTypeServiceImpl:251-258`, F33) passa a discriminar por constraint
(§3.6.1) e **relança** o que não for `uq_metadata_definition_type_key`.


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
- **Domínio primitivo × DTO wrapper:** no domínio, `multi`/`ordinal`/`searchable` são primitivos (nunca
  nulos, defaults acima). No **DTO** (`FieldSaveDTO`, §3.6.1) os mesmos campos são `Boolean`/`Integer`,
  porque só o wrapper distingue "ausente" de "false/0" — e no `PUT` essa distinção é a diferença entre
  um `400` honesto e uma mutação silenciosa. A conversão fica no mapper.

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

**Contrato do payload (`S-1` — chaves, tipos e limites; tudo validado no write da definição):**

| Chave | Tipo JSON aceito | Limite | Proibido |
|---|---|---|---|
| `default` | `string` · `number` · `boolean` · `array` dos três | array ≤ **100** elementos; `string` ≤ **1000** chars | objeto, `null` (≡ ausente), array quando `is_multi=false`, array contendo array/objeto |
| `regex` | `string` | **≤ 200** chars (§3.9); compila em `java.util.regex.Pattern` | `null`/vazio (≡ ausente), expressão que não compila, expressão recusada pela guarda de §3.9, uso fora de `TEXT` ou com `lookup_type_id` preenchido |
| `min` | `number` se `NUMBER`; `string` `YYYY-MM-DD` se `DATE` | inteiro/decimal finito (rejeita `NaN`/`Infinity`) | em `TEXT`/`ENUM`/`BOOLEAN`; data fora do formato `^\d{4}-\d{2}-\d{2}$` |
| `max` | idem `min` | idem `min` | idem `min` |

Limites do **objeto inteiro**: no máximo as **4** chaves acima; profundidade **1** (nenhum valor é
objeto, exceto o array de escalares de `default`); serializado em JSON ≤ **4096 bytes**. Uma chave a
mais, um objeto aninhado ou um payload acima do teto ⇒ `422` (não é truncado nem ignorado).

Regras de **definição** (validadas no write da definição ⇒ `422` `MetadataSchemaException`):

1. chave desconhecida ⇒ recusa; `null` como valor de chave ⇒ chave **ausente**;
2. `regex` só em `TEXT` **e** `lookup_type_id IS NULL`;
3. `min`/`max` só em `NUMBER` (número) ou `DATE` (`YYYY-MM-DD`); `min <= max` quando ambos;
4. `default` do **tipo JSON** do campo (`TEXT`/`DATE`/`ENUM` ⇒ string; `NUMBER` ⇒ número;
   `BOOLEAN` ⇒ `true`/`false` JSON, não `"true"`); em `is_multi=true` ⇒ **array** desses escalares;
5. `is_multi=true` aplica `regex`/`min`/`max` **a cada elemento**; lista vazia é válida;
6. `default` **não** é materializado pelo servidor (D9);
7. `default` de `ENUM` é string mas **não** é checado contra `options` — pertinência é
   declaradamente fora deste ciclo (§12.6, ADR §7.3).

**Semântica de match do `regex` (congelada):** `Pattern.matcher(valor).matches()` — **full match**,
não `find()`. O `Pattern` é compilado **uma vez por (definição, requisição)** e memoizado num
`Map<String, Pattern>` local à chamada de `MetadataValueValidator.validate` (o validador continua
puro: o cache é por invocação, não estado compartilhado). Falha de match ⇒ `REGEX_MISMATCH`.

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
  1. parse `UUID` — falha ⇒ `TYPE_MISMATCH` (sem tocar o banco);
  2. **1 query** — existe `documents` com `id = :alvo` **e** `company_id = :tenantCorrente` **e**
     `document_type_id = lookupTypeId` — falha ⇒ `LOOKUP_NOT_FOUND`;
  3. **1 resolução de ACL** — ator tem READ (L2) no alvo — falha ⇒ **mesmo** `LOOKUP_NOT_FOUND`.
- **`deleted_at` NÃO participa** do predicado — alvo soft-deleted continua referência válida (ADR §3.4,
  declarado). Consequência mecânica: **não** usar `DocumentRepository.findActiveByIdAndCompany`
  (`DocumentRepository.java:19-27` filtra `deleted_at IS NULL`). É necessária uma leitura por
  `id + company_id` **sem** esse predicado (novo método no repositório, JPQL parametrizada).
- **ACL**: `permissionService.load(acl.currentSubject(), DOCUMENT, id, acl.documentChain(id, companyId))`
  e comparar o nível com `PermissionLevel.READ` (precedente de leitura booleana em
  `DocumentServiceImpl:522-523,537-538`, `FolderServiceImpl:788`). **Nunca** `require(...)` aqui: o
  caminho booleano não lança `403`.
- **`permissionService.load` devolvendo `null` ⇒ deny** (`false`), **nunca** `503`. Divergência
  declarada em relação a `DocumentServiceImpl` (`:524-526`, `:539-541`), que converte `null` em 503: lá
  o `null` é tratado como infra porque o nó **já foi** lido pelo chamador; aqui o nó é lido **antes**
  (passo 2) e um snapshot ausente deve **negar**, não transformar corrida de negócio em erro de infra.
  Fail-closed nos dois lados; o que muda é o status do fail-closed.
- **ACL indisponível ⇒ `503` (Q-02), com corpo neutro (S-6).** Duas — e só duas — origens:
  (a) o predicado estrutural `!enforcementEnabled || permissionService == null || acl == null`
  (mesmo de `DocumentServiceImpl:735-739`, F27); (b) `BaseException` **com**
  `getHttpStatus() == SERVICE_UNAVAILABLE` lançada pelo próprio `AclGate.load`
  (`AclGateImpl:146-151`, `:190-192`, F28). Nos dois casos o resolvedor lança
  **`MetadataLookupUnavailableException`** — `message = "Service temporarily unavailable"`,
  `status = 503`, **sem `code`, sem `reason`, sem nome de subsistema, sem detalhe de infra**
  (§3.8). Qualquer outro `BaseException` do `AclGate` (ex.: `TenantResourceNotFoundException`, que é
  `404`) é **relançado intacto** — o resolvedor nunca reescreve status que não seja `503`.
- **As quatro causas colapsam** num único `406` + `LOOKUP_NOT_FOUND`, corpo byte-idêntico: não existe ×
  outro tenant × tipo errado × sem READ. É o fechamento do oráculo de existência
  (`.agents/rules/security-standard.md` §3.2.4).
- **Oráculo de latência (`S-5`) — risco declarado, não fechado.** Corpo igual ≠ custo igual: "não
  existe/outro tenant/tipo errado" pára no passo 2 (**1** query) e "existe sem READ" executa o passo 3
  (**+1** resolução de ACL). Medir latência distingue os dois. **Não** é normalizado neste ciclo —
  normalizar exigiria executar a resolução de ACL para um nó inexistente (mudaria a semântica do gate,
  que não é deste ciclo) ou resolver antes de existir alvo. Mitigações **efetivas** e mensuráveis:
  (i) a contagem de passos é fixada por teste — `DocumentLookupResolverTest` assere
  `verify(aclGate, times(1)).load(...)` no caso "existe" e `times(0)` nos três casos de falha do passo 2,
  então qualquer mudança que **amplie** a assimetria quebra o build; (ii) o caminho de upload já tem
  rate limit por usuário **antes** da validação (`DocumentServiceImpl:167`), o que inviabiliza amostragem
  estatística massiva; (iii) `RNF-MR-01` recusa p95 como critério — esta SPEC **não** afirma que o canal
  está fechado. Registro em R-10 e Q-05.
- **Na definição** (`addField`/`updateField`) — `S-4`: `lookup_type_id` só é aceito se o tipo apontado
  for do **mesmo tenant**. Onde: **no serviço** (`DocumentTypeServiceImpl`, depois de `loadScoped` do
  tipo dono), via `DocumentTypeRepository.findByIdAndCompany(lookupTypeId, companyId)`
  (`DocumentTypeRepository.java:26-34`) — vazio ⇒ `ObjectNotFoundException("Document type not found: "…)`
  ⇒ **`404`**, corpo idêntico ao de tipo inexistente, **nunca `403` e nunca `409`**. **O DTO não valida
  tenant**: `metadata/web` não resolve `CompanyContext` e uma segunda checagem criaria duas fontes de
  verdade para o mesmo fato; o DTO valida apenas a **forma** (UUID). **Ordem vinculante** (a mesma dos
  passos de §3.6): escopo do tipo dono (**404**) → campo existente (**404**) → imutabilidade (**409**,
  que precede a resolução do lookup de propósito: recusar por estado **antes** de consultar o alvo evita
  até o oráculo de ajuste de tempo) → semântica de schema (**422**) → escopo do tipo apontado (**404**).
  No `addField` (sem imutabilidade) vale a mesma ordem, sem o passo 3. A FK do banco **não** fecha isso
  (`C8`, FK global): a garantia é 🟠 parcial, registrada em Q-04.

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
| `addField` | mantém `UNIQUE (document_type_id, field_key)`; o campo novo nasce com os valores **que o corpo declara** (os 4 novos são obrigatórios — §3.6.1); `required=false` e `options=null` quando omitidos |
| `removeField` | mantém **DELETE físico** (F6) nesta onda; tombstone é C-04 (ADR §3.6, último item) |
| Publica evento | **não** (§2.5) |
| `searchable` pode ser ligado em tipo com documentos | sim — a flag não reescreve valor nenhum (ADR §3.6) |

#### 3.6.1 Entrada (`FieldSaveDTO`), imutabilidade e validação por campo

**Imutabilidade — par definitivo transcrito do ADENDO-01** (`accepted`, 2026-10-27; §3.6 do ADR
intacto, §8(g) com ponteiro). Regra em uma linha: divergência **corpo × path** é falha de **forma**
(`422`); tentativa de mudar **estado imutável** é **conflito com o estado** (`409`).

| Situação no `PUT` | Status | `code` | Onde nasce |
|---|---|---|---|
| corpo traz `key` **divergente** do `{key}` do path (após `FieldKey.normalize`) | **`422`** | `FIELD_KEY_IMMUTABLE` | `FieldKeyImmutableException` (§3.8) |
| corpo tenta mudar `field_type` | **`409`** | `FIELD_IMMUTABLE` | `FieldImmutableException` (§3.8) |
| corpo tenta mudar `is_multi` | **`409`** | `FIELD_IMMUTABLE` | idem |
| corpo tenta mudar `lookup_type_id` | **`409`** | `FIELD_IMMUTABLE` | idem |

- Comparação de `field_type`/`is_multi` usa o **valor efetivo do corpo** (ambos são obrigatórios no
  corpo — §3.6.1), então omissão é `400` e nunca um `409` espúrio.
- `lookup_type_id` é **nullable e imutável**: valor **não-nulo divergente** ⇒ `409`; valor `null` ou
  chave ausente ⇒ **no-op** (nada é alterado — e limpar lookup é proibido de qualquer forma, porque o
  campo é imutável). Isso remove o `409` espúrio de cliente que faz GET→edita `label`→PUT sem reenviar
  o lookup.
- **Nenhuma das quatro recusas altera o campo** (asserção do IT: `GET` após o `PUT` recusado devolve o
  estado anterior, byte-idêntico).

**Contrato de entrada por campo — `FieldSaveDTO` (`S-1`; tipo, obrigatoriedade, limite, formato):**

| Campo | Tipo no DTO | `POST` | `PUT` | Limite / formato | Recusa |
|---|---|---|---|---|---|
| `key` | `String` | obrigatório | obrigatório | `@NotBlank @Size(2,120)` (existente, `:17-19`); normalizado por `FieldKey` | `400` |
| `label` | `String` | obrigatório | obrigatório | `@NotBlank @Size(2,120)` (existente, `:21-23`) | `400` |
| `fieldType` | enum | obrigatório | obrigatório | `@NotNull` (existente, `:25-26`); 5 literais | `400` |
| `multi` | **`Boolean`** | **obrigatório** | **obrigatório** | `@NotNull`; `false`/`true` | `400` |
| `searchable` | **`Boolean`** | **obrigatório** | **obrigatório** | `@NotNull` | `400` |
| `ordinal` | **`Integer`** | **obrigatório** | **obrigatório** | `@NotNull` + `@Min(0)`; teto `@Max(1000000)` (valor absurdo é entrada inválida, não `500`) | `400` |
| `groupKey` | `String` | opcional | opcional | `@Pattern("^[A-Z0-9_]{2,60}$")` + `@Size(max=60)`; ausente ≡ `null` ≡ sem grupo | `400` |
| `lookupTypeId` | `UUID` | opcional | opcional | UUID válido (Jackson); sem checagem de tenant no DTO (§3.4); ausente/`null` ≡ no-op no `PUT` | `400` (não-UUID) · `404` (sem escopo) · `409` (divergente) |
| `valueRules` | `Map<String,Object>` | **obrigatório** | **obrigatório** | `@NotNull`; payload de §3.3 (≤ 4 chaves, ≤ 4096 bytes, `regex` ≤ 200) | `400` (ausente) · `422` (conteúdo) |
| `required` | `boolean` (existente) | opcional | opcional | **inalterado** — ver R-07 (residual declarado) | — |

- **Por que `Boolean`/`Integer` e não primitivo:** primitivo não distingue "ausente" de
  "false"; no `PUT` isso vira default destrutivo (desliga `searchable`, zera `ordinal`) ou `409`
  espúrio (`multi`). Com wrapper + `@NotNull`, a omissão é **erro de cliente explícito** (`400`), nunca
  mutação silenciosa. Custo declarado: `POST /fields` deixa de ser 100% aditivo — os **4** novos
  obrigatórios (`multi`, `searchable`, `ordinal`, `valueRules`) passam a ser exigidos no corpo
  (§4.2 corrigido). `required` **não** entra nesta rodada: mudá-lo quebraria a borda já existente
  (R-07).
- **Ordem de avaliação na borda:** bean validation (`400`, `handleValidation`
  `GlobalExceptionHandler:224-231`) **antes** de qualquer chamada ao serviço. Depois: escopo (**404**),
  imutabilidade (**409**), semântica de schema (**422**).

**Validação de `ordinal` e `group_key` — `C5` (onde, e por que o status é esse):**

| Regra | Borda (`FieldSaveDTO`) | Domínio (`MetadataSchemaValidator.validateField`) | Banco |
|---|---|---|---|
| `ordinal >= 0` (e ≤ 1.000.000) | `@Min(0)`/`@Max` ⇒ **`400`** | mesmo check ⇒ `MetadataSchemaException` **`422`** | `ck_metadata_definition_ordinal` (defesa em profundidade) |
| `group_key` `^[A-Z0-9_]{2,60}$` ou `null` | `@Pattern`+`@Size` ⇒ **`400`** | mesmo check ⇒ **`422`** | `ck_metadata_definition_group_key` (idem) |
| `lookup_type_id` só com `TEXT` | não | check ⇒ **`422`** (`ck_metadata_definition_lookup_type` é a rede) | idem |

- **Por que `400` e não `422`:** `handleValidation` já responde `400` para violação de bean validation
  (`GlobalExceptionHandler:224-231`) e o DTO é o primeiro ponto alcançado pela request. Prometer `422`
  para `ordinal=-1` seria contrato que o código não cumpre. O `422` fica reservado ao que o DTO **não
  consegue** decidir (semântica entre campos: `min <= max`, `regex` × tipo, `default` × tipo, teto de
  `valueRules`, guarda de regex).
- **Por que o `CHECK` deixa de ser o mecanismo:** hoje a violação chega ao `save`, é **rotulada** 409
  "field key already exists" (F33) ou escapa do `try` e vira `500` (`AbstractRepository.save` sem flush,
  `:42-45`). Com a validação de aplicação, o `CHECK` só é atingido por **bug**, e o catch passa a
  discriminar (abaixo).

**Discriminação do catch de integridade (corrige o rótulo falso do `C5`):**

- `DocumentTypeServiceImpl.addField` mantém `existsByTypeAndKey` como caminho primário (`:245-247`).
- O `catch (DataIntegrityViolationException)` deixa de mapear **tudo** para `FieldKeyExistsException`
  (`:256-258`) e passa a olhar o **nome da constraint**: só `uq_metadata_definition_type_key` ⇒ `409`
  "field key already exists"; qualquer outra (`ck_metadata_definition_ordinal`,
  `ck_metadata_definition_group_key`, `ck_metadata_definition_value_rules`,
  `fk_metadata_definition_lookup_type`) ⇒ **relança** (vira `500` genérico via catch externo), porque
  significa que a validação de aplicação não rodou. Mecanismo: `ConstraintViolationException`
  (Hibernate) exposta como causa, com `getConstraintName()`; quando o nome não está disponível, a
  mensagem é inspecionada pelo mesmo literal. Um `500` aqui é **sinal de bug**, não erro de cliente — e
  é isso que o IT de `C5` prova (nenhum `ordinal=-1` chega ao banco).

#### 3.6.2 Passos de `updateField` (ordem vinculante)

1. `loadScoped(typeId, companyId)` (`DocumentTypeServiceImpl:288-294`) ⇒ `404` se o tipo não for do
   tenant corrente;
2. `findByTypeAndKey(typeId, keyNormalizada)` ⇒ `404` se o campo não existir (mesma mensagem de campo
   inexistente);
3. comparar `key` do corpo (**normalizada**) com o `{key}` do path ⇒ divergência ⇒ `422`
   `FIELD_KEY_IMMUTABLE`;
4. comparar `field_type`, `is_multi` e `lookup_type_id` com o estado ⇒ divergência ⇒ `409`
   `FIELD_IMMUTABLE` (`lookup_type_id` só quando o corpo traz valor não-nulo — §3.6);
5. `MetadataSchemaValidator.validateField(campoAtualizado)` ⇒ `422` (semântica de §3.3 e §3.6.1);
6. `lookup_type_id` (quando não-nulo) ⇒ `DocumentTypeRepository.findByIdAndCompany(lookupTypeId,
   companyId)` ⇒ `404` anti-oráculo (`S-4`);
7. aplicar mutáveis (`label`, `is_required`, `options`, `value_rules`, `ordinal`, `group_key`,
   `searchable`), persistir, **não** publicar evento (§2.5), devolver o domínio.

#### 3.6.3 `DELETE /internal/types/{id}` quando o tipo é alvo de lookup — `Q-03 = 409 LOOKUP_TARGET_IN_USE` (`C3`)

Contrato do serviço (`DocumentTypeServiceImpl.delete`, ordem vinculante):

1. `loadScoped(id, companyId)` ⇒ `404` (inalterado, `:215`);
2. `usageProvider.countDocumentsByType(id) > 0` ⇒ `TypeInUseException` **409** com `documentCount`
   (inalterado, `:216-219`, F32);
3. `definitionRepository.deleteByType(id)` (inalterado, `:220`) — apaga os campos **do próprio** tipo;
4. **novo** `definitionRepository.existsByLookupTypeId(id)` (JPQL parametrizada, `typeId` já escopado
   pelo passo 1) ⇒ `true` ⇒ `LookupTargetInUseException` (`409`, `code = LOOKUP_TARGET_IN_USE`);
5. `repository.delete(existing)` (`:221`) + **`repository.flush()`** (`AbstractRepository:185-186`,
   F34) — o flush é o que faz uma violação residual acontecer **dentro** do bloco vigiado;
6. `catch (DataIntegrityViolationException)` **só** no flush do passo 5 e **só** quando a constraint for
   `fk_metadata_definition_lookup_type` (corrida: outro `addField` criou a referência entre 4 e 5) ⇒
   `LookupTargetInUseException`; qualquer outra violação **relança** (nunca vira 409 mentiroso).

- **Por que o passo 4 vem depois do 3:** o tipo pode ter um campo que aponta para si mesmo; o passo 3
  apaga esse campo, e o passo 4 então **não** conta a auto-referência já removida. Fazer a checagem
  antes produziria um `409` falso para um tipo auto-referente.
- **Por que não reusar `TypeInUseException`:** ela carrega `documentCount: long` (`TypeInUseException:14`)
  e o handler a publica como `documentCount` no corpo (`CountedConflict`, F26). Usá-la com `0` para
  outra causa **mente no contrato**. O `409 LOOKUP_TARGET_IN_USE` **não** tem chave de contagem no corpo
  (asserção negativa do IT: `documentCount` ausente).
- **Nota anti-oráculo:** o `409` só é produzido após o passo 1, logo só para tipo **do tenant corrente**;
  tipo de outro tenant continua `404` byte-idêntico ao inexistente.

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

- Permanece em `document/api`; passa a carregar `List<FieldViolation>` (cópia imutável, **nunca**
  `null` — lista vazia é o caso de JSON malformado) e `HttpStatus.NOT_ACCEPTABLE`.
- `message` = literal `METADATA_INVALID` (não concatena campo, motivo nem valor).
- Implementa `CodedException` (§3.8): `code() = "METADATA_INVALID"` e
  `extraBody() = Map.of("violations", violations)`. **Não** há ramo dedicado a ela no handler.
- Nenhum handler dedicado novo: o 406 vem de `resolveStatus` lendo `ex.getHttpStatus()`
  (`GlobalExceptionHandler:326-329`).

### 3.8 Mecanismo do `code` no corpo — `C2` / `S-7` (congelado)

**Problema medido:** `handleBase` só acrescenta `code` para três tipos conhecidos
(`GlobalExceptionHandler:206-221`) e `BaseException` **não tem** campo `code`
(`BaseException.java:7-49`, F26). Sem mecanismo, **nenhum** dos quatro códigos chega ao cliente e §4.4
seria promessa sem lastro.

**Opção escolhida: (ii) interface em `commons/api` + um ramo genérico no handler** — a mesma forma do
precedente `CountedConflict` (`commons/api/.../CountedConflict.java:3-8`, F26). Não se optou por (i)
(três/quatro `instanceof` de exceções de `metadata` no handler) porque isso acoplaria
`security/impl` a `metadata/api` — dependência nova que §1.2 proíbe — e porque cada código novo exigiria
editar o handler outra vez.

**Interface (assinatura congelada):**

```java
// br.com.fusionlf.ecm.commons.api.exceptions.CodedException
public interface CodedException {
    String code();
    default Map<String, Object> extraBody() { return Map.of(); }
}
```

**Onde o handler muda (ponto exato):** `GlobalExceptionHandler.java` — inserir **um** bloco entre o fim
do bloco `CountedConflict` (`:220`) e o `return` de `:221`:

```java
if (ex instanceof CodedException coded) {
    payload.put("code", coded.code());
    payload.putAll(coded.extraBody());
}
```

- O ramo é **um só** e serve os **4** códigos (`FIELD_KEY_IMMUTABLE`, `FIELD_IMMUTABLE`,
  `LOOKUP_TARGET_IN_USE`, `METADATA_INVALID`) — substitui a promessa anterior de "ramo só para
  `MetadataInvalidException`".
- Fica **depois** dos três `instanceof` existentes, que **não** são migrados para a interface neste
  ciclo: `UserInactiveException`, `RootRepairRequiredException` e `CountedConflict` mantêm payload
  idêntico ao de hoje (`putAll` posterior não pode colidir com eles — e nenhum deles implementa
  `CodedException`).
- `resolveStatus` **não muda**: cada exceção declara o próprio `httpStatus` no construtor e o handler
  o lê em `:326-329`.

**Exceções congeladas (pacote `br.com.fusionlf.ecm.metadata.api.exception`, salvo indicação):**

| Classe | `super(...)` | `code()` | `extraBody()` |
|---|---|---|---|
| `FieldKeyImmutableException` | `("FIELD_KEY_IMMUTABLE", HttpStatus.UNPROCESSABLE_ENTITY)` | `"FIELD_KEY_IMMUTABLE"` | `Map.of()` (default) |
| `FieldImmutableException` | `("FIELD_IMMUTABLE", HttpStatus.CONFLICT)` | `"FIELD_IMMUTABLE"` | `Map.of()` |
| `LookupTargetInUseException` | `("LOOKUP_TARGET_IN_USE", HttpStatus.CONFLICT)` | `"LOOKUP_TARGET_IN_USE"` | `Map.of()` |
| `MetadataInvalidException` (**`document/api`**, existente) | `("METADATA_INVALID", HttpStatus.NOT_ACCEPTABLE)` | `"METADATA_INVALID"` | `Map.of("violations", violations)` |
| `MetadataLookupUnavailableException` | `("Service temporarily unavailable", HttpStatus.SERVICE_UNAVAILABLE)` | **não implementa** `CodedException` | — |

- **`S-6` — corpo do `503` congelado:** `{"message":"Service temporarily unavailable","status":503}`
  e **nada mais**. Sem nome de exceção, sem `reason`, sem subsistema (`ACL…`), sem nome de tabela ou
  dependência. Está alinhado com o comentário do próprio handler (`:210-214`: "a plain infrastructure
  503 stays anonymous").
- **Anti-eco:** nenhuma das 5 mensagens concatena valor, chave ou id submetidos (§4.3).
- **`S-7` = `C2`:** a emissão de `FIELD_IMMUTABLE`/`FIELD_KEY_IMMUTABLE`/`LOOKUP_TARGET_IN_USE` está
  coberta por esta seção; não há mecanismo pendente.

### 3.9 Guarda anti-ReDoS do `regex` — `S-2` (congelado)

O `regex` é **entrada do cliente** (`COMPANY_ADMIN` tem `TYPE_WRITE`) e é **executado no upload** de
todo documento daquele tipo; hoje não há teto nenhum herdado (F35, `MetadataSchemaValidator:34-53`).
Camadas, todas no **write da definição** (`422`, nunca no upload):

1. **Tamanho:** `regex` ≤ **200 caracteres** (contados em `String.length()`, depois de `trim`);
   acima ⇒ `422`.
2. **Compilação:** `Pattern.compile(regex)` dentro de `try/catch PatternSyntaxException` ⇒ `422`
   (expressão que não compila nunca é persistida).
3. **Recusa estrutural de backtracking catastrófico** — `MetadataRegexGuard.reject(String)` em
   `metadata/api` (puro, sem I/O). Recusa quando o padrão contém **quantificador ou alternância dentro
   de grupo quantificado**, nas formas: `(...)` cujo corpo tem `*`, `+`, `{m,}` ou `|` **e** é seguido
   por `*`, `+` ou `{m,}` (ex.: `(a+)+$`, `(a|aa)*`, `(\d*)*`), ou quantificador aplicado a
   quantificador (`a**`, `a+?+`). Backreference dentro de grupo quantificado também é recusado.
4. **Sonda com deadline:** o padrão recusado não é avaliado; o aceito é **exercitado** na definição
   contra 3 strings adversariais (`"a".repeat(64)`, `"a".repeat(64) + "!"`, `"ab".repeat(32)`) com um
   `CharSequence` que lança ao estourar **50 ms** por avaliação; estouro ⇒ `422`. As 3 strings e o
   deadline são constantes nomeadas (`PROBE_INPUTS`, `PROBE_DEADLINE_MS = 50`).
5. **Semântica de match:** `matches()` (full match) — §3.3. `find()` não é usado.

- **O que a guarda NÃO promete:** não é um analisador de complexidade — é denylist estrutural + sonda
  com deadline. Um padrão que passe nas 4 camadas ainda pode ser caro; o risco residual está em R-12,
  com o teto de 200 chars e o rate limit de upload como limites.
- **Como o IT prova (no IT, não no upload):** `MetadataFieldTypeIT` bloco (i) —
  `POST /internal/types/{id}/fields` com `valueRules.regex = "(a+)+$"` ⇒ **`422`** e o campo **não**
  existe depois (`GET /internal/types/{id}` não o lista; `count` inalterado); `regex` de **201** chars ⇒
  `422`; `regex = "a**"` ⇒ `422`; controle positivo `regex = "^[0-9]{11}$"` ⇒ **`201`**. Nenhum upload é
  disparado nesses casos — a prova é que a recusa acontece **na definição**.

### 3.10 Isolamento transitivo de `metadata_definition` — `S-3` / EX-01

`metadata_definition` **não tem** `company_id` (EX-01). O isolamento é **transitivo pelo chamador**, não
estrutural — e o texto anterior ("todo acesso atravessa `document_type.company_id`") era verdadeiro para
o serviço e **falso para a query**. Regra congelada:

> **Nenhuma consulta a `metadata_definition` pode nascer sem um `typeId` que já tenha passado por
> `DocumentTypeServiceImpl.loadScoped` (`:288-294`, que usa `DocumentTypeRepository.findByIdAndCompany`,
> `:26-34`) ou por `DocumentTypeRepository.findByCompany` (`:48-81`), que já filtra `company_id`.**

Inventário das consultas que esta SPEC implica (todas em `MetadataDefinitionRepository`):

| Consulta | Chamador | De onde vem o `typeId` | Guarda |
|---|---|---|---|
| `findByType(typeId)` (`:20-26`) | `attachFields` (`DocumentTypeServiceImpl:296-306`), chamado por `findById` (`:152`), `update` (`:137`) e `patchStatus` (`:201`) — **3** caminhos; `create` **não** anexa campos | `entity.getId()` do tipo carregado por `loadScoped` nos 3 | tenant do tipo |
| `findByType(typeId)` (`:20-26`) | `schemaHash` (`:308-316`) ← `update` (`:136`) | `updated.getId()`, cujo `existing` veio de `loadScoped` (`:116`) | tenant do tipo |
| `findByTypeAndKey(typeId, key)` (`:28-37`) | `removeField` (`:274-276`) | `existing.getId()` de `loadScoped` (`:272`) | tenant do tipo |
| `findByTypeAndKey(typeId, key)` (`:28-37`) | **novo** `updateField` | idem | tenant do tipo |
| `existsByTypeAndKey(typeId, key)` (`:39-48`) | `addField` (`:245-247`) | `existing.getId()` de `loadScoped` (`:237`) | tenant do tipo |
| `deleteByType(typeId)` (`:76-81`) | `delete` (`:220`) | `existing.getId()` de `loadScoped` (`:215`) | tenant do tipo |
| **novo** `existsByLookupTypeId(typeId)` | `delete` (passo 4, §3.6) | `id` do path, já escopado pelo passo 1 | tenant do tipo |
| `countByTypeIds(ids)` (`:60-74`) | `filter` (`:171-172`) | `ids` extraídos de `repository.findByCompany(companyId, …)` (`:170`) | `company_id` na origem |

- `countByType(typeId)` (`:50-58`) **não tem chamador de produção** hoje (medido por `grep`); se ganhar
  um, entra na mesma regra.
- **Garantia declarada: 🟠 parcial** (idêntica à EX-01) — é processo + teste, não `NOT NULL company_id`.
  A garantia estrutural (FK/UNIQUE composta por tenant) **não** é adotada aqui e está em **Q-04**.
- **Como se prova:** `RF-MR-11(b)` reescrito (§5) — teste unitário de `DocumentTypeServiceImpl` que
  assere **o argumento** entregue ao repositório (`verify(definitionRepository).findByType(idDoTipoCarregado)`)
  em `addField`/`updateField`/`removeField`/`findById`, mais os casos de API do
  `MetadataDefinitionTenantIT` (tipo de outro tenant ⇒ `404` em leitura e escrita).

---

## 4. Contrato HTTP

### 4.1 Endpoints novos e alterados

| # | Método + path | Antes | Depois |
|---|---|---|---|
| E1 | `PUT /internal/types/{id}/fields/{key}` | **não existe** | **novo** — `200` `FieldResponseDTO`; `@HasPermission("TYPE_WRITE")`; `400`/`404`/`409`/`422` em §4.4 |
| E2 | `GET /internal/types/{id}` | `fields[]` sem os 6 campos | **mesma rota e status**; cada item de `fields[]` ganha `multi`, `ordinal`, `groupKey`, `searchable`, `lookupTypeId`, `valueRules`; a lista passa a vir ordenada `(ordinal, field_key)` |
| E3 | `GET /internal/types/filter` | `fieldCount` apenas | **inalterado** (não anexa `fields`; `DocumentTypeServiceImpl:170-178`) |
| E4 | `POST /internal/types/{id}/fields` | aceita `key/label/fieldType/required/options` | aceita os 6 campos e **exige 4 deles** (`multi`, `searchable`, `ordinal`, `valueRules` — §3.6.1) ⇒ `400` se omitidos; `201`; `422` para `value_rules`/lookup inválidos; `404` para lookup de outro tenant |
| E5 | `DELETE /internal/types/{id}/fields/{key}` | `204` | **inalterado** |
| E6 | `DELETE /internal/types/{id}` | `204`; `409` (`TypeInUseException` + `documentCount`) se houver documento; `500` se o tipo for **alvo de lookup** (a FK estoura no commit) | **muda o contrato de erro:** continua `204`/`409` nos casos de hoje e passa a responder **`409` + `code = LOOKUP_TARGET_IN_USE`** (sem `documentCount`) quando o tipo for alvo de lookup — C3/Q-03 (§3.6) |
| E7 | `POST /internal/documents` | metadado validado por presença; recusa `422` | validação completa; recusa agora **`406`** (`METADATA_INVALID` + `violations`); **`503`** (`Service temporarily unavailable`) se a ACL estiver indisponível durante a resolução de lookup — C4/Q-02 |
| E8 | `POST /internal/documents/{documentId}/versions` | idem | idem (2 call sites: com e sem `file`), inclusive `406` e `503` |

> IDs `E7`/`E8` foram renumerados: o `E6` estava duplicado (`DELETE /types/{id}` e
> `POST /documents`) na versão anterior deste documento. §4.4 e §8 passam a citar `E6`/`E7`/`E8`
> sem ambiguidade.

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
- Entrada (`FieldSaveDTO`) aceita exatamente as mesmas 6 chaves, com as obrigatoriedades de §3.6.1.
  **Correção de contrato (era "aditivo" na versão anterior):** `multi`, `searchable`, `ordinal` e
  `valueRules` são **obrigatórios** no corpo — ausência é `400`, nunca default silencioso. Motivo
  medido: com primitivo, o `PUT` de um cliente que não reenvia `multi` produz divergência e leva `409`
  espúrio, e a omissão de `searchable`/`ordinal` desligaria/reordenaria o campo sem o cliente pedir
  (A1 do `REVIEW-SPEC.md`). Os demais (`groupKey`, `lookupTypeId`) são anuláveis: ausente ≡ `null`, e
  em `lookupTypeId` isso é **no-op** (campo imutável — §3.6).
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
| `400` | — (msg de bean validation) | corpo do `PUT`/`POST` sem `key`/`label`/`fieldType`/`multi`/`searchable`/`ordinal`/`valueRules`; `ordinal < 0` ou `> 1000000`; `groupKey` fora de `^[A-Z0-9_]{2,60}$`; `lookupTypeId` não-UUID | não ecoa valor de metadado |
| `401` | — | sem token | inalterado |
| `403` | — | papel sem o código exigido (`TYPE_WRITE`/`TYPE_READ`/`DOCUMENT_WRITE`) | inalterado |
| `404` | — (literal único) | tipo inexistente **ou de outro tenant**; campo inexistente **ou de outro tenant**; `lookup_type_id` inexistente **ou de outro tenant** | corpo **byte-idêntico** nos dois casos (`.agents/rules/security-standard.md` §3.2.4) |
| `406` | `METADATA_INVALID` | valor de metadado inválido (7 motivos); JSON de metadado malformado (`violations: []`) | só `campo` + `motivo`; sem valor |
| `409` | `FIELD_IMMUTABLE` | `field_type`/`is_multi`/`lookup_type_id` divergentes no `PUT` (§3.6, ADENDO-01) | não revela existência cross-tenant (o escopo já falhou em `404` antes) |
| `409` | `LOOKUP_TARGET_IN_USE` | `DELETE /internal/types/{id}` de tipo que é **alvo de lookup** (`E6`, §3.6) — **sem** chave `documentCount` no corpo | só é emitido após o escopo passar, logo só para tipo do tenant corrente |
| `409` | — (mensagem literal, como hoje) | `key` já existente em `addField` (`FieldKeyExistsException:14`, `CONFLICT`, sem `code` no corpo) | idem |
| `422` | `FIELD_KEY_IMMUTABLE` | `key` do corpo do `PUT` divergente do `{key}` do path, após `FieldKey.normalize` (§3.6, ADENDO-01 §2) | não ecoa a chave submetida |
| `422` | — (mensagem de `MetadataSchemaException`) | erro de **definição**: chave desconhecida em `value_rules`, `min > max`, `regex` fora de `TEXT`/com lookup, `regex` recusada por §3.9, `default` de tipo errado, lookup declarado em não-`TEXT`, `options` fora de `ENUM`, ENUM sem `options`, `ordinal`/`group_key` inválidos para chamador que não passou pela borda | não revela dado de valor |
| `500` | — | não mapeado | genérico (`security-standard.md` §3.1.11) |
| `503` | — (**nenhum** `code`) | ACL indisponível durante a resolução de lookup no upload/versão (`E7`/`E8`) — predicado estrutural `DocumentServiceImpl:735-739` ou `BaseException(503)` do próprio `AclGate.load` (`AclGateImpl:146-151,190-192`) | corpo fixo `{"message":"Service temporarily unavailable","status":503}`; **não** nomeia subsistema, exceção, tabela ou dependência (§3.8, S-6) |

Critério de não-vazamento (verificável): para o mesmo verbo, o corpo de `404` de "não existe" e de
"é de outro tenant" é **literalmente igual**; e o corpo de `406` não contém nenhum dos valores
submetidos (assert por substring no IT).

### 4.5 O que **não** muda

- Rotas, verbos e permissões de `POST/DELETE` de campo, `PATCH /{id}/status`, `PUT /{id}`.
- `DELETE /internal/types/{id}`: **rota, verbo e permissão** (`TYPE_DELETE`) **não** mudam; o
  **contrato de erro muda** — acrescenta `409 LOOKUP_TARGET_IN_USE` (§3.6, `E6`). A versão anterior
  deste documento listava esse endpoint como inalterado, o que contradizia a `Q-03`; corrigido.
- `GET`/escrita de documento: rotas, mídia e permissões. Mudam **o status de recusa de metadado**
  (422 → 406), **a riqueza do corpo** (`code` + `violations`) e **o `503` novo** quando a ACL estiver
  indisponível no lookup (`E7`/`E8`).
- Os `409` de **tipo** que já existem — `TypeInUseException` (409, com `documentCount`;
  `TypeInUseException:17,26-27`, F32) e `TypeImmutableFieldException` — e o `422` de
  `MetadataSchemaException`: **intocados**. A frase anterior que chamava `TypeInUseException` de `422`
  estava errada (F32).
- Nenhum código novo no catálogo de permissões (27 permanecem). `LOOKUP_TARGET_IN_USE` é `code` de
  **corpo de erro**, não código de permissão.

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
| **RF-MR-06** | `searchable` existe por campo, default `false`, mutável (PRD RF-05; ADR D7) | `addField` com `searchable=false` declarado ⇒ nasce `false`; sem declarar ⇒ `400` (§3.6.1); `updateField` liga ⇒ `200` e passa a ler `true`; **não** filtra nada nesta onda | `MetadataFieldTypeIT` |
| **RF-MR-07** | Obrigatório ausente ⇒ `406` com a lista de campos (PRD RF-06; ADR §3.5) | 2 obrigatórios ausentes ⇒ `406`, `violations` com 2 entradas, uma por campo, na ordem `(ordinal, field_key)`; `message`/`code` = `METADATA_INVALID` | `MetadataValidationIT` |
| **RF-MR-08** | `updateField` existe e é a única via de alteração (ADR D8/§3.6 + **ADENDO-01**) | mutáveis (`label`, `is_required`, `options`, `value_rules`, `ordinal`, `group_key`, `searchable`) ⇒ `200`; `field_type`/`is_multi`/`lookup_type_id` **divergentes** ⇒ `409` + `code = FIELD_IMMUTABLE`; `key` do corpo **divergente do path** (após `FieldKey.normalize`) ⇒ `422` + `code = FIELD_KEY_IMMUTABLE`; nos casos recusados o campo **não** muda (GET após o PUT = estado anterior); bomba de fumaça: `{"message":…,"status":…,"code":…}` presente nos dois corpos | `MetadataFieldTypeIT` (blocos **g1**, **g2**, **g3** do ADENDO-01 §4) |
| **RF-MR-09** | Alterar o schema **não** toca `metadata_json` de versão existente (PRD decisão 2; ADR §3.6) | hash SHA-256 do `metadata_json` da versão N medido antes e depois de `updateField` (inclusive tornando um campo obrigatório) ⇒ **0 byte alterado**; `GET` da versão continua `200` | `MetadataValidationIT` |
| **RF-MR-10** | Ponto único de validação, os **3** caminhos produzem o mesmo `406` (ADR D2/§3.7) | upload, nova versão com arquivo e versão só-metadado ⇒ mesmo status e **mesmo shape**; JSON malformado ⇒ `406` com `violations: []`; teste unitário prova **1** chamada a `findById` por validação | `MetadataValidationIT` + `MetadataDocumentTypeValidatorTest` |
| **RF-MR-11** | Isolamento derivado por `document_type.company_id` (EX-01; ADR §4) | (a) `addField`/`updateField`/`removeField`/`DELETE` em tipo de outro tenant ⇒ `404` com corpo **byte-idêntico** ao de tipo inexistente; (b) **reescrito (era inexequível):** nenhum chamador alcança `MetadataDefinitionRepository` sem um `typeId` vindo de `loadScoped`/`findByCompany` — provado por unit de `DocumentTypeServiceImpl` que assere **o argumento** (`verify(definitionRepository).findByType(idDoTipoCarregado)`, idem `findByTypeAndKey`/`existsByTypeAndKey`/`deleteByType`/`existsByLookupTypeId`) nos caminhos `findById`/`addField`/`updateField`/`removeField`/`delete`; (c) leitura do tipo devolve só os campos do tenant corrente. **Não** se promete "query com tenant errado devolve zero linhas": essa query não existe e, se chamada com o `typeId` de outro tenant, **devolveria** linhas (é a verdade estrutural da EX-01, §3.10) | `MetadataDefinitionTenantIT` (a, c) + `DocumentTypeServiceImplTest` (b) |
| **RF-MR-12** | Suíte de tipo não regride e passa a exercitar o contrato real (PRD RF-12) | **dividido (era prova de mock vendida como real):** (a) **o que o mock prova** — `DocumentControllerIT:118-128` (mock de `DocumentService` em `:54-57`) assere **apenas** o mapeamento exceção→status e, com o corpo enriquecido, `code`+`violations`; atualizado de `422` para **`406`** e com `MetadataInvalidException` construída na **forma real** (lista vazia ou 2 violações); (b) **o que o mock NÃO prova** — que o validador lança, que o corpo tem `violations` reais, e que os 3 caminhos concordam; isso é prova **de banco real** em `MetadataValidationIT` (RF-MR-10); (c) `DocumentTypeSecurityIT.EXPECTED` ganha `updateField -> TYPE_WRITE` e roda em `-Pintegration` (S-8, §1.3) | `DocumentControllerIT` (a) + `MetadataValidationIT` (b) + `DocumentTypeSecurityIT` (c) |
| **RF-MR-13** | Gate coluna×migration verde para as 6 colunas, pino preservado (PRD RF-09; ADR §8) | `SchemaAlignmentTest` verde; pino `metadata_definition(field_key, field_type, is_required)` (`:99`) intacto; nenhuma migration aplicada editada | o próprio gate |
| **RF-MR-14** | Compatibilidade retroativa do schema e da leitura (PRD decisão 2/3) | definição existente lida após a migration ⇒ `multi=false`, `ordinal=0`, `groupKey=null`, `searchable=false`, `lookupTypeId=null`, `valueRules={}`; versão antiga lida com os mesmos bytes e **nenhuma** validação no read | `MetadataFieldTypeIT` + `MetadataValidationIT` |
| **RF-MR-15** | `DELETE /internal/types/{id}` de tipo **alvo de lookup** responde `409` com `code` preciso (Q-03; C3) | `DELETE` de tipo B referenciado por campo de A ⇒ **`409`** + `code = LOOKUP_TARGET_IN_USE` + **ausência** da chave `documentCount` no corpo + tipo B **continua existindo** (`GET` = `200`); depois de `DELETE /types/A/fields/{key}`, o mesmo `DELETE /types/B` ⇒ **`204`**; caso auto-referente (campo de B aponta B) ⇒ `204` (a auto-referência é apagada no passo 3 de §3.6) | `MetadataFieldTypeIT` (bloco **h2**) |
| **RF-MR-16** | ACL indisponível no lookup ⇒ `503` **neutro**, nunca `406` (Q-02; C4; S-6) | com `AclGate.load` forçado a `503` **só para o documento alvo** (`@MockitoSpyBean`, F30): `POST /internal/documents` com valor de lookup ⇒ **`503`**, corpo **exatamente** `{"message":"Service temporarily unavailable","status":503}` (sem `code`, sem `violations`, sem `ACL`/`acl`/nome de exceção por substring); controle na mesma classe, mesmo payload **sem** valor de lookup ⇒ **`201`**, provando que o `503` é atribuível ao lookup | `MetadataLookupUnavailableIT` (novo, §8.2) |
| **RF-MR-17** | Os 6 campos novos têm validação **antes** do banco, com status definido (C5; S-1) | `POST`/`PUT` com `ordinal=-1` ⇒ **`400`**; `ordinal` ausente no `PUT` ⇒ **`400`**; `groupKey="X"` ⇒ **`400`**; `groupKey` de 61 chars ⇒ **`400`**; `valueRules` ausente ⇒ **`400`**; `valueRules` com chave desconhecida ⇒ **`422`**; `multi` ausente ⇒ **`400`**; em **nenhum** caso chega linha nova em `metadata_definition` (contagem por JDBC inalterada) e **nenhum** caso responde `409 "field key already exists"` | `MetadataFieldTypeIT` (bloco **j**) + `DocumentTypeServiceImplTest` (discriminação do catch, §3.6.1) |
| **RF-MR-18** | `regex` do cliente não pode ser arma de DoS persistente (S-2) | definição com `regex="(a+)+$"` ⇒ **`422`** e campo **não** criado; `regex` de 201 chars ⇒ `422`; `regex="a**"` ⇒ `422`; `regex` que não compila ⇒ `422`; controle `"^[0-9]{11}$"` ⇒ `201`; a recusa acontece **na definição** (nenhum upload é executado nos casos negativos) | `MetadataFieldTypeIT` (bloco **i**) + `MetadataSchemaValidatorTest` (4 camadas de §3.9) |

---

## 6. Requisitos não funcionais

| ID | Requisito | O que é **medido** e **onde** |
|---|---|---|
| **RNF-MR-01** | **Performance da validação** — o upload não degrada | (a) **1** carga de definição por validação: `verify(typeService, times(1)).findById(...)` em `MetadataDocumentTypeValidatorTest` (hoje já é 1, `MetadataDocumentTypeValidator:36`) — mas essa medida **não basta** (1 chamada = **2** statements: `findByIdAndCompany` + `findByType`), então vale também (a2): `verify(aclGate, times(1)).load(...)` no caso "existe" e `times(0)` nos três casos de falha do passo 2 (`DocumentLookupResolverTest`); (b) ≤ **1** consulta de existência + ≤ **1** resolução de ACL por **alvo distinto** da requisição (contador no fake da porta, unit); (c) **reescrito — baseline agora fixado e comparado**, ver bloco abaixo. |
| **RNF-MR-05** | **Teto de volume da definição** (fecha o item 11 do checklist no eixo "trabalho por requisição") | Ficam congelados e testados: `regex` ≤ **200** chars com as 4 camadas de §3.9; `value_rules` ≤ **4** chaves, profundidade 1, ≤ **4096 bytes** serializados, `default` array ≤ **100** elementos e string ≤ **1000** chars (§3.3); `lookup_type_id` exige tipo do tenant (§3.4). **Fora deste ciclo** (declarado): teto de **campos por tipo** e de **elementos por multi no valor** — não há limite hoje e criá-lo é mudança de contrato de produto (registrado em R-12). |
| **RNF-MR-02** | **Compatibilidade retroativa** | (a) migration só adiciona e usa defaults ⇒ nenhuma linha existente viola `CHECK` (ADR §3.1, declarado); (b) `GET /internal/types/{id}` é **aditivo** (chaves novas; nenhuma removida/renomeada) — verificado por teste de contrato em `DocumentTypeControllerIT`; (c) documento existente: leitura não valida (RF-MR-14); (d) 5 literais ⊃ 4 antigos ⇒ nenhum valor de `field_type` existente fica órfão. |
| **RNF-MR-03** | **Segurança do contrato de erro** | (a) `406` nunca contém valor submetido (assert por substring negativa com o valor enviado) nem PII; (b) `404` byte-idêntico entre "não existe" e "outro tenant" (`MetadataDefinitionTenantIT`); (c) nenhum valor de metadado em log (`grep` no caminho + revisão de `security-review` §4 item 10); (d) `@HasPermission` em toda rota (item 1 do checklist). |
| **RNF-MR-04** | **Determinismo** | Duas execuções com o mesmo payload produzem `violations` na **mesma ordem** e com o **mesmo conjunto** (ordem derivada de `(ordinal, field_key)`, não da ordem das chaves do JSON). Assert: o IT envia as chaves em ordem alfabética inversa e espera a ordem da definição. |

### 6.1 `RNF-MR-01(c)` — baseline congelado (corrige o critério vácuo "igual a hoje")

| Item | Valor congelado |
|---|---|
| **Janela medida** | **uma** request, `POST /internal/documents` (multipart, PDF fixo), delta de `Statistics.getPrepareStatementCount()` lido antes/depois — `spring.jpa.properties.hibernate.generate_statistics=true` (`application-it.properties:3`, F20, precedente `AclNPlusOneIT`) |
| **Fixture** | tipo com **20** campos, todos `searchable=false`, nenhum lookup, nenhuma regra cara; segundo request idêntico **sem** `documentTypeId` (permitido: `documents.document_type_id` é anulável, `V20260910003:28`; e `typeValidator` retorna cedo, `MetadataDocumentTypeValidator:31-33`) |
| **Baseline** | `METADATA_STATEMENT_BASELINE = 2` — **derivado e citado**, não estimado: `DocumentTypeRepository.findByIdAndCompany` (1) + `MetadataDefinitionRepository.findByType` (1), exatamente o que `findById` executa hoje (`DocumentTypeServiceImpl:147-159` + `:296-306`) |
| **O que é comparado** | `statements(com tipo) − statements(sem tipo) == 2`. O controle "sem tipo" remove o ruído fixo (rate limit, magic bytes, storage, dedup de conteúdo, ACL de pasta, inserção de versão) — é isso que torna a igualdade **falsificável** e não tautológica |
| **Com 1 campo de lookup** | o mesmo delta passa a `2 + 1 + k` (`k` = statements da resolução de ACL) e o IT assere: `verify(aclGate, times(1)).load(...)` (1 chamada por alvo distinto, não por elemento) e `delta ∈ [3,5]`, com o **valor exato** gravado em `DELTA_WITH_ONE_LOOKUP` na primeira execução verde; divergência futura, para mais **ou para menos**, quebra o IT |
| **Custo que NÃO é medido aqui** | CPU: N campos × M elementos × `regex` do cliente (S-2) e 1 resolução de ACL por alvo. O teto desse custo é de `RNF-MR-05` + §3.9, não de contagem de statements — declarado, não silenciado |
| **Wall-clock** | **p95 não é critério** (flaky em CI). Nenhuma asserção de tempo de parede entra na suíte |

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
| **INV-E9** | Todo campo que chega ao banco já passou por validação de aplicação: `ordinal >= 0`, `group_key` no regex, `value_rules` dentro dos tetos de §3.3, `lookup_type_id` de tipo do mesmo tenant. Violação de `CHECK`/FK que atinja o banco é **bug**, nunca erro de cliente |
| **INV-E10** | `lookup_type_id` só referencia `document_type` do **mesmo** `company_id` — garantido **só** pela aplicação (§3.4); a FK é global (C8, Q-04) |

### 7.2 Fluxo

| ID | Invariante |
|---|---|
| **INV-F1** | Validação de valor acontece **só** no write, nos **3** call sites da porta; **zero** validação no read; **zero** validação retroativa |
| **INV-F2** | ≤ **1** violação por `campo`, aplicando a **primeira** regra que falha na precedência de §3.5 |
| **INV-F3** | `violations` ordenadas por `(ordinal ASC, field_key ASC)` da definição |
| **INV-F4** | As 4 causas de lookup falho produzem **o mesmo** `406 LOOKUP_NOT_FOUND`, corpo byte-idêntico; nunca `403`, nunca `404` de recurso |
| **INV-F5** | `406` não ecoa valor submetido; log não recebe valor de metadado |
| **INV-F6** | Campo novo recebe `multi`, `searchable`, `ordinal` e `value_rules` **exatamente como o corpo os declara** (são obrigatórios na borda — §3.6.1), com `required=false` e `options=null` quando omitidos. Os defaults de produto do PRD decisão 3 (`false`/`0`/`{}`) continuam sendo os valores padrão — passam a ser **declarados pelo cliente**, não aplicados em silêncio pelo servidor. `default` **não** é materializado (D9) |
| **INV-F7** | `removeField` continua sendo DELETE físico nesta onda (C-04 substitui) |
| **INV-F8** | ACL **estruturalmente** indisponível (`!enforcementEnabled \|\| permissionService == null \|\| acl == null`, `DocumentServiceImpl:735-739`) **ou** `503` lançado pelo `AclGate` ⇒ `503` com o corpo fixo de §3.8 — **nunca** `406 LOOKUP_NOT_FOUND` e **nunca** `403`. `permissionService.load` devolvendo `null` ⇒ **deny** (`LOOKUP_NOT_FOUND`), nunca `503` |
| **INV-F9** | Todo erro com código declarado em §4.4 carrega `code` no corpo, emitido pelo ramo único `CodedException` de `handleBase` (§3.8) — nenhum código é "combinado" sem mecanismo |
| **INV-F10** | `DELETE /internal/types/{id}` **nunca** devolve `409` para tipo de outro tenant (`404` antes) e **nunca** devolve `409` para tipo auto-referente sem outra referência (a auto-referência é apagada no passo 3 de §3.6) |

---

## 8. Estratégia de testes

### 8.1 Unitário (Surefire, `mvn test`)

| Alvo | Classes | Cobertura exigida |
|---|---|---|
| `MetadataValueValidator` | `MetadataValueValidatorTest` (`metadata/api`) | os 7 motivos, a precedência (cada par adjacente), shape escalar×array, multi com lista vazia, `null` ≡ ausente, campo fora do schema ignorado, ordem determinística |
| `MetadataSchemaValidator` (extensão) | `MetadataSchemaValidatorTest` (existente, `metadata/impl`) | `value_rules`: chave desconhecida, `null` como ausência, `regex` fora de `TEXT`/com lookup, `min`/`max` por tipo, `min > max`, `default` de tipo errado, `default` array em multi, `is_multi`; lookup em não-`TEXT`; **`ordinal` negativo/acima do teto**, **`group_key` fora do regex**, **teto de 4 chaves/4096 bytes** de `value_rules`; encaminhamento à guarda de §3.9 |
| `MetadataDocumentTypeValidator` | `MetadataDocumentTypeValidatorTest` (novo, `document/impl`) | JSON malformado ⇒ 406 com lista vazia; 1 `findById` por validação (RNF-MR-01a); delegação à `MetadataValueValidator`; tipo de outro tenant ⇒ 404 |
| `DocumentTypeServiceImpl.updateField` | `DocumentTypeServiceImplTest` (existente) | imutáveis recusados; mutáveis aplicados; `lookup_type_id` de outro tenant ⇒ 404; campo inexistente ⇒ 404; nada de `publisher`; **ordem** dos passos de §3.6; **argumento** entregue ao `definitionRepository` é o `id` do tipo escopado (RF-MR-11b); discriminação do `catch` de integridade (só `uq_metadata_definition_type_key` ⇒ 409; demais ⇒ relança) |
| `MetadataRegexGuard` (`metadata/api`, novo) | `MetadataRegexGuardTest` (novo) | as 4 camadas de §3.9: 200/201 chars, `PatternSyntaxException`, as formas estruturais (`(a+)+$`, `(a\|aa)*`, `a**`), sonda com deadline (`PROBE_DEADLINE_MS`) e controle positivo |
| `DocumentLookupResolver` (`document/impl`, novo) | `DocumentLookupResolverTest` (novo) | passo 1 (UUID inválido ⇒ sem banco); passo 2 (miss ⇒ `false` **sem** ACL — `verify(aclGate, times(0))`); passo 3 (hit + READ ⇒ `true`, `times(1)`); hit sem READ ⇒ `false`; `permissionService.load == null` ⇒ `false` (**não** 503); `BaseException(503)` do gate ⇒ `MetadataLookupUnavailableException`; `TenantResourceNotFoundException` do gate ⇒ relançado intacto |

Proibido no unitário (regra da casa): `@SpringBootTest`, `@WebMvcTest`, H2, `Thread.sleep`.

### 8.2 Integração (Failsafe, dentro de `mvn clean install`; `AbstractIT` + Testcontainers PostgreSQL 16)

Local: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/` (hoje com **1**
arquivo, `DocumentTypeControllerIT`).

| IT (novo) | Blocos mínimos |
|---|---|
| `MetadataFieldTypeIT` | RF-MR-01, 02, 03 (definição), 04 (definição), 05, 06, 08, 14(a), **15**, **17**, **18**; bloco (h) do ADR §8: `addField`/`removeField` seguem funcionando com DELETE físico. Blocos nomeados: **(g1)** `PUT` com `key` divergente do path ⇒ `422` + `code=FIELD_KEY_IMMUTABLE` + campo inalterado; **(g2)** `PUT` com `fieldType` alterado ⇒ `409` + `code=FIELD_IMMUTABLE` + campo inalterado; **(g3)** `PUT` com `isMulti` e depois com `lookupTypeId` alterados ⇒ `409` + **mesmo corpo** de (g2). Os três são obrigatórios (ADENDO-01 §4: "um IT que prove só um dos códigos **não** satisfaz este adendo"); **(h2)** `DELETE /types/{id}` alvo de lookup ⇒ `409` + `code=LOOKUP_TARGET_IN_USE` + sem `documentCount` + tipo sobrevive, e `204` depois de remover o campo (RF-MR-15); **(i)** guarda de regex (RF-MR-18); **(j)** validação de entrada dos 6 campos (RF-MR-17) |
| `MetadataValidationIT` | RF-MR-02 (valor), 03 (valor), 04 (valor), 07, 09, 10, 14(b); bloco (h) do ADR §8: `422` de definição continua `422`; **RNF-MR-01(c) com o baseline de §6** (janela, controle "sem tipo" e `DELTA_WITH_ONE_LOOKUP`); RNF-MR-03(a) sem eco; RNF-MR-04 determinismo. **Este é o IT que prova o `406` de ponta a ponta em banco real** (RF-MR-12b) |
| `MetadataDefinitionTenantIT` | RF-MR-11 (a/c) — **mitigação compensatória nomeada pela EX-01**, não IT de cortesia; `S-3` (§3.10): leitura/escrita de tipo de outro tenant ⇒ `404` byte-idêntico |
| `MetadataLookupUnavailableIT` (**novo, `C4`/`RF-MR-16`**) | `@MockitoSpyBean AclGate` (precedente F30): `load(...)` do alvo forçado a `BaseException(…, 503)`; upload com valor de lookup ⇒ `503` com o corpo **exato** de §3.8 (sem `code`/`violations`/`ACL`); controle com o mesmo payload sem lookup ⇒ `201`. **Por que não `atlas.acl.enforcement.enabled=false`:** com a flag false **toda** rota de conteúdo responde `503` (F29), então a asserção seria vácuo — o `503` viria de qualquer lugar |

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
| `DocumentControllerIT.java:118-128` | `isUnprocessableEntity()` → `isNotAcceptable()`; renomear `whenCreateInvalidMetadata_thenReturn422` e o `@DisplayName`; a exceção passa a ser construída na **forma real** (`violations` vazio/2 itens) e o assert passa a incluir `code`/`violations` | PRD §16, Q-01; RF-MR-12(a) |
| `DocumentTypeSecurityIT.java:25-33` | `EXPECTED` ganha `"updateField" -> "TYPE_WRITE"` | rota nova (§1.3); roda só com `-Pintegration` (S-8) |
| `DocumentTypeControllerIT` | casos de contrato para os 6 campos novos na resposta | RNF-MR-02(b) |

**Dois ITs são mock-only e nenhum dos dois é prova de persistência** — a frase anterior aplicava o
aviso só ao `DocumentTypeControllerIT`:

- `DocumentTypeControllerIT` (`@MockitoBean DocumentTypeService`, `:46-47`): não prova banco, migration
  nem JSONB.
- `DocumentControllerIT` (`@MockitoBean DocumentService`/`DocumentVersionService`, `:54-57`): prova
  **só** o mapeamento exceção→status do `@RestControllerAdvice`; **não** prova que o validador lança,
  nem o conteúdo real de `violations`, nem a paridade dos 3 caminhos. Essa prova é do
  `MetadataValidationIT` (banco real) — ver RF-MR-12(b).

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
| RF-MR-08 | D8 + **ADENDO-01 §2–§4** | §3.6 | `MetadataFieldTypeIT` (g1/g2/g3) |
| RF-MR-09 | D8 (última linha) + PRD decisão 2 | §3.6 | `MetadataValidationIT` |
| RF-MR-10 | D2 | §3.7 | `MetadataValidationIT`, `MetadataDocumentTypeValidatorTest` |
| RF-MR-11 | D5 / EX-01 | §4, §3.10 | `MetadataDefinitionTenantIT`, `DocumentTypeServiceImplTest` |
| RF-MR-12 | consequência declarada | §6 ("O 406 muda expectativa de teste existente") | `DocumentControllerIT` (a), `MetadataValidationIT` (b), `DocumentTypeSecurityIT` (c) |
| RF-MR-13 | consequência declarada | §6, §9 | `SchemaAlignmentTest` |
| RF-MR-14 | D9 + PRD decisões 2/3 | §2, §3.6 | `MetadataFieldTypeIT`, `MetadataValidationIT` |
| RF-MR-15 | **Q-03** (decisão do owner, 2026-10-27) — sem texto no ADR-001 | §3.6 (`delete`) | `MetadataFieldTypeIT` (h2) |
| RF-MR-16 | **Q-02** (decisão do owner, 2026-10-27) + `security-standard.md` §3.1.11 | §3.4, §3.8 | `MetadataLookupUnavailableIT` |
| RF-MR-17 | consequência de D2 (§3.7 do ADR) + `security-standard.md` §3.1.9 | §3.6.1 | `MetadataFieldTypeIT` (j), `DocumentTypeServiceImplTest` |
| RF-MR-18 | consequência de D1 (`value_rules`, §3.2 do ADR) + `security-standard.md` §3.1.8 | §3.9 | `MetadataFieldTypeIT` (i), `MetadataSchemaValidatorTest` |

**Nenhum RF sem âncora.** Os RF que não são decisão literal do ADR-001 se ancoram em: consequências que
o próprio ADR declara (RF-MR-12, 13), decisões do owner registradas fora do corpo do ADR (RF-MR-15 =
Q-03, RF-MR-16 = Q-02 — §13) ou exigência da régua de segurança aplicada a um campo que o ADR criou
(RF-MR-17, 18). Nenhum deles cria decisão de contrato nova: 17 e 18 são as travas de entrada que o
`security-standard.md` §4 itens 3 e 11 exige para os campos que o ADR define.

---

## 10. Riscos e mitigação

| # | Risco | Mitigação |
|---|---|---|
| **R-01** | O gate `SchemaAlignmentTest` só registra **1** coluna por `ALTER TABLE` (F11, simulação em §0) ⇒ 5 colunas "sem migration" e build vermelho | DDL em **6 statements** (§2.1). Provado pela simulação antes da escrita do código |
| **R-02** | O gate compara **coluna**, não `CHECK`/FK/índice ⇒ DDL divergente do ADR (`CHECK` errado, FK ausente, índice trocado) passaria **verde** | `MetadataFieldTypeIT` exercita `BOOLEAN`, multi e lookup **em runtime** — se um `CHECK`/FK não existir, o caso que deveria ser recusado pelo banco é o que falha. Nenhuma constraint é assertada por texto: a garantia é comportamental, e está declarada como tal |
| **R-03** | **Divergência UI×API medida** (F24): `TypeFormModal.vue:123` envia `schema`, `DocumentFormModal.vue:50` lê `schema.fields`, o DTO expõe `fields`, e `documentType.ts:3` não conhece `BOOLEAN`/multi/lookup | Frontend **fora de escopo** (§12). O envelope de §4.2 é backend-only; as chaves novas são aditivas na **resposta**, mas a **entrada** passa a exigir 4 campos (R-13), então o front atual não conversa com o `POST`/`PUT` até o ciclo de frontend. Reconciliação (`schema` × `fields`, `type` × `fieldType`) é do ciclo de frontend. Declarar que **RF-MR-05 não está completo para o usuário** até lá — API verde ≠ tela pronta |
| **R-04** | Mudança 422 → 406 quebra expectativa de teste verde e muda contrato de erro de cliente | Declarada no PRD §16 e no ADR §6; `DocumentControllerIT:118-128` atualizado na **mesma** task (RF-MR-12a) |
| **R-05** | FK `ON DELETE RESTRICT` nova: `DELETE /internal/types/{id}` de um tipo alvo de lookup passa a estourar `DataIntegrityViolationException` — e `AbstractRepository.delete` **não faz flush** (`:161-165`), então hoje a violação escapa do `try/catch` (`DocumentTypeServiceImpl:224-229`) e vira **500** | **Fechado por Q-03 (2026-10-27) com mecanismo explícito (§3.6):** (i) checagem determinística `existsByLookupTypeId(id)` **depois** de `deleteByType` (para não contar auto-referência) ⇒ `409 LOOKUP_TARGET_IN_USE`; (ii) `repository.flush()` **dentro** do bloco vigiado, para a corrida estourar onde há catch; (iii) catch de `DataIntegrityViolationException` **discriminado** por `fk_metadata_definition_lookup_type` — só ela vira `409`, o resto relança. `TypeInUseException` não é reusada: carrega `documentCount` (`:14`) e mentiria com `0` |
| **R-06** | Lookup consome READ do ator ⇒ usuário não referencia documento que não pode ler (restrição de produto aceita) | Declarado no ADR §6 (negativas). Nenhuma mitigação de código; a alternativa reabre o oráculo |
| **R-07** | Corpo do `PUT` é `FieldSaveDTO` (full replacement) ⇒ o cliente **precisa** reenviar `key`, `fieldType`, `multi`, `searchable`, `ordinal`, `valueRules`; omissão dá `400`, nunca mutação silenciosa nem `409` espúrio | Declarado em §3.6.1/§4.2 e coberto por RF-MR-17 (IT). **Residual declarado:** `required` continua `boolean` primitivo (`FieldSaveDTO:28`) — omiti-lo no `PUT` desmarca obrigatoriedade; corrigir muda a borda já existente de `POST` e sai do escopo desta rodada (seria uma quinta decisão de contrato sem PRD) |
| **R-08** | `schemaHash` (`DocumentTypeServiceImpl:308-316`) ignora as 6 colunas ⇒ dois schemas diferentes produzem o mesmo hash no `TypeChanged` | **Não** corrigir aqui: ADR §7.3 diz que ajustar `schemaHash` é do ADR-002. Declarado como estado real, consumido por C-04 |
| **R-09** | `value_rules` malformado (não-objeto) gravado por fora da aplicação derruba o parse na leitura | `CHECK (jsonb_typeof = 'object')` no banco + validação na aplicação; violação fora da app é risco aceito (ADR §3.1.1) |
| **R-10** | **Oráculo de latência** entre as 4 causas de `LOOKUP_NOT_FOUND` (S-5): "existe sem READ" custa +1 resolução de ACL | **Declarado, não normalizado.** Normalizar exigiria resolver ACL para nó inexistente ou inverter a ordem, mudando a semântica do gate — fora deste contrato. Mitigação real: contagem de passos fixada em teste (`DocumentLookupResolverTest` quebra se a assimetria crescer), rate limit de upload antes da validação (`DocumentServiceImpl:167`) e `RNF-MR-01` que **recusa** p95 como critério. Q-05 registra a dívida |
| **R-11** | **FK de lookup é tenant-cega** (`C8`): um `INSERT` fora da aplicação cria referência cross-tenant; a partir daí o tenant dono não consegue apagar o próprio tipo e o `409` deixa de significar "no meu tenant" | Garantia de aplicação (§3.4, `404` anti-oráculo) e `INV-E10`; **fechamento estrutural** (UNIQUE `(company_id, id)` em `document_type` + FK composta, padrão já usado em `folders` — `SchemaAlignmentTest:569-583`) exigiria **emendar o DDL congelado do ADR-001 §3.1** ⇒ **Q-04**, fora deste ciclo. Garantia permanece 🟠 |
| **R-12** | `regex` do cliente ainda pode ser caro depois de passar nas 4 camadas de §3.9 (a guarda é denylist + sonda, não análise de complexidade); e **não** há teto de campos por tipo nem de elementos por `multi` no valor | Teto de 200 chars, recusa estrutural, sonda com deadline de 50 ms (§3.9, `RNF-MR-05`); limites de campos/tipo e de elementos/valor são **mudança de contrato de produto** — declarados fora deste ciclo e registrados em Q-05 |
| **R-13** | `E4` deixa de ser 100% aditivo: `multi`/`searchable`/`ordinal`/`valueRules` passam a ser exigidos no corpo ⇒ cliente antigo recebe `400` | Escolha deliberada contra default silencioso (A1): o default silencioso no `PUT` desliga `searchable`, zera `ordinal` e produz `409` espúrio em `multi`. Declarado em §4.2; o front não consome esse contrato hoje (R-03) |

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

## 13. Perguntas abertas (o que esta SPEC **não** decide)

| # | Situação | Onde está a decisão | Efeito neste documento |
|---|---|---|---|
| **Q-01** | ~~aberta~~ **RESOLVIDA pelo ADENDO-01** (2026-10-27) | `.spec/prd/prd-metadados-ricos/ADRs/ADR-001-modelo-de-campo-e-validacao/ADENDO-01-codigo-field-key.md` (`accepted`) — **fonte única** do par. ADR-001 §3.6 **intacto**; §8(g) recebeu ponteiro | transcrito em §3.6 (tabela), no `RF-MR-08` e no bloco (g1/g2/g3) do `MetadataFieldTypeIT`. **Nada** é decidido aqui; a SPEC apenas cumpre |
| **Q-02** | ~~aberta~~ **RESOLVIDA (2026-10-27, owner)** — ACL indisponível no `canReference` ⇒ **`503`**, `false` só para "sem READ"/"não existe"/"tipo errado"/"outro tenant" | decisão do owner (PRD/§16 não a cobre; registrada nesta rodada) | §3.4 (origens do 503), §3.8 (`MetadataLookupUnavailableException`, corpo neutro), §4.4 (linha `503`), `RF-MR-16` e o IT próprio. **Correção de fato:** o envelope `aclUnavailable` está em `DocumentServiceImpl:741-743` (F27) — a citação anterior (`:493-495`) apontava `requireDocument`, não o envelope |
| **Q-03** | ~~aberta~~ **RESOLVIDA (2026-10-27, owner)** — tipo alvo de lookup ⇒ `DELETE` responde **`409 LOOKUP_TARGET_IN_USE`**, código novo, **sem** `documentCount` | decisão do owner; base: `TYPE_IN_USE`/`TypeInUseException` carrega `documentCount` (`:14`) e mentiria com `0` | §3.6 (passos do `delete`), §4.1 `E6`, §4.4 (linha `409`), `RF-MR-15`, `MetadataFieldTypeIT` (h2), R-05 |
| **Q-04** (nova, **não bloqueante**) | `lookup_type_id` tem FK **global** (`C8`) ⇒ o banco não amarra o alvo ao mesmo tenant; fechar exige `UNIQUE (company_id, id)` em `document_type` + FK composta — **mudança do DDL congelado no ADR-001 §3.1** | **não decido**: é emenda de ADR (§1.1, "o ADR vence") | garantia fica 🟠 como EX-01; validação de aplicação com `404` anti-oráculo (§3.4, `INV-E10`); risco R-11. Fechar sem ADR seria contradizer a interface congelada |
| **Q-05** (nova, **não bloqueante** — dívida declarada) | (a) normalizar o oráculo de latência de `S-5`; (b) teto de campos por tipo e de elementos por `multi` no valor | **não decido**: (a) muda a semântica do `AclGate`; (b) é limite de produto não previsto no PRD | declarado em R-10/R-12 e `RNF-MR-05`; nenhuma promessa de fechamento neste ciclo |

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

- [x] **Invariantes de entidade.** §7.1, `INV-E1..E10` — inclui os exigidos: unicidade
      `(document_type_id, field_key)` (E1), `ordinal >= 0` (E2), `lookup_type_id` só em `TEXT` (E3),
      `value_rules` sempre objeto (E4), imutabilidade dos 4 campos (E5), validação antes do banco (E9)
      e lookup do mesmo tenant (E10).
- [x] **Invariantes de fluxo.** §7.2, `INV-F1..F10` — validação no write nos 3 pontos (F1), erro por
      campo (F2), sem eco de valor (F5), `503` que não colapsa em `406` (F8), `code` com mecanismo
      único (F9), `DELETE` de tipo alvo de lookup (F10).
- [x] **Test Strategy.** §8: unit para o validador puro, a guarda de regex, o resolvedor de lookup e o
      adapter; IT para os **3** caminhos + definição + tenant + `503` + `DELETE` em uso; baseline de
      statements **fixado** (§6) no lugar da igualdade vácuo. §8.4 declara as mudanças em testes
      existentes (422→406, `EXPECTED`) e o que cada mock **não** prova.

### 4. Estrutura e escopo

- [x] **Single File.** Este documento é o único artefato do ciclo; nenhum anexo externo.
- [x] **Domínio claro.** `metadata` (schema do tipo) + `document` (validação do valor), declarado no
      cabeçalho e em §1.2. `document` só aparece onde o ADR manda: porta e adapter.

**Resultado**: os 11 checkboxes (3 + 3 + 3 + 2 do gate) estão marcados acima, cada um com a evidência
citada. **Não** há critério `N/A` — o ciclo tem DDL, HTTP e validação, logo todos os blocos do gate se
aplicam.

**Isto não é autovalidação.** A marcação acima é a *declaração do autor*; o veredito é dos pareceres de
terceiro (`.spec/backend/metadata-rich-fields/REVIEW-SPEC.md` e `REVIEW-SECURITY.md`) e do portão humano.
A rodada anterior deste documento marcava `11/11 ✅` enquanto continha uma correção de fato falsa (C1) —
motivo pelo qual a marcação aqui **não** substitui revisão, e o histórico de correções está em §0.3.

---

## §0.3 Rodada de correção (2026-10-27)

Correções aplicadas **neste** arquivo, a partir de `REVIEW-SPEC.md` (5 🔴 + 6 🟠 + 4 questões de prova) e
`REVIEW-SECURITY.md` (S-1..S-8). Nenhum outro arquivo do ciclo foi tocado; nenhuma decisão de ADR foi
alterada.

| # | Achado (origem) | Onde foi corrigido | O que ficou congelado |
|---|---|---|---|
| **C1** | `Q-01` retirada com base em leitura errada do ADR (`REVIEW-SPEC` §2) | header (bloco `Q-01`), §0.1 (linha do ADR-001 §8(g)), §1.1 (linha D6-b), §3.6 (tabela do par), `RF-MR-08`, §8.2 (g1/g2/g3), §13 (Q-01) | par do **ADENDO-01**: `422 FIELD_KEY_IMMUTABLE` (corpo×path) e `409 FIELD_IMMUTABLE` (`field_type`/`is_multi`/`lookup_type_id`); os **3** casos do adendo §4 exigidos no `MetadataFieldTypeIT`; removido o texto "esta SPEC não decide" |
| **C2** | `code` sem mecanismo de emissão | §3.8 (novo, mecanismo completo), §1.2 (camadas), §3.7 (`MetadataInvalidException`), §7 `INV-F9`, §4.4 | `CodedException` (`commons/api`) com `String code()` + `default Map<String,Object> extraBody()`; **um** ramo em `handleBase` inserido entre `GlobalExceptionHandler:220` e `:221`; 5 exceções com construtor congelado |
| **C3** | `Q-03` fora do contrato/RF/IT | §3.6 (passos do `delete`), §4.1 (`E6`), §4.4 (linha `409`), `RF-MR-15`, §8.2 (h2), R-05, `INV-F10`, §4.5 | `409 LOOKUP_TARGET_IN_USE` sem `documentCount`; pré-checagem **depois** de `deleteByType` (auto-referência), `flush()` dentro do `try` e catch discriminado por `fk_metadata_definition_lookup_type` |
| **C4** | `Q-02` fora do contrato/RF/IT + citação errada | §3.4, §3.8, §4.1 (`E7`/`E8`), §4.4 (linha `503`), `RF-MR-16`, §8.2 (`MetadataLookupUnavailableIT`), R-10 | `503` com **corpo neutro** fixo; citação corrigida para `DocumentServiceImpl:741-743` (o `:492-496` é `requireDocument`); prova por `@MockitoSpyBean` porque a flag `enforcement=false` derruba toda a superfície (F29) |
| **C5** | `ordinal`/`group_key` sem validação de aplicação e status errado | §2.2 (regra de uso do `CHECK`), §3.6.1 (tabela de validação + discriminação do catch), `RF-MR-17`, §8.2 (j) | `400` na borda (`@Min`/`@Max`/`@Pattern`), `422` no domínio; `CHECK` = defesa em profundidade; catch só rotula `uq_metadata_definition_type_key` |
| **S-1** 🔴 | 6 campos sem constraint | §3.6.1 (tabela por campo: tipo, obrigatoriedade por verbo, limite, formato, status) + §3.3 (payload de `value_rules`: chaves, tipos, tetos) | `multi`/`searchable`/`ordinal`/`valueRules` **obrigatórios** (`Boolean`/`Integer`/`Map`); `groupKey` `^[A-Z0-9_]{2,60}$`; `lookupTypeId` UUID; `value_rules` ≤ 4 chaves / ≤ 4096 bytes / `default` array ≤ 100 / string ≤ 1000 |
| **S-2** 🟠 | ReDoS pelo `regex` | §3.9 (novo), §3.3 (`matches()` full match + memo por requisição), `RNF-MR-05`, `RF-MR-18`, §8.2 (i), R-12 | teto **200 chars**; `Pattern.compile` obrigatório; denylist estrutural (grupo quantificado com quantificador/alternância dentro, quantificador sobre quantificador, backreference); sonda com deadline de **50 ms**; prova **na definição** (`422`), não no upload |
| **S-3** 🟠 | isolamento transitivo não medido | §3.10 (novo: inventário de **todas** as consultas e o guarda de cada uma), `RF-MR-11(b)` reescrito, §8.2 | regra "nenhum `typeId` sem `loadScoped`/`findByCompany`"; garantia declarada 🟠 (EX-01) |
| **S-4** 🟠 | FK de lookup cega ao tenant | §3.4 (validação no **serviço**, `findByIdAndCompany`), §3.6.1 (ordem), `INV-E10`, R-11, §2.2 (`C8`), Q-04 | valida **no serviço** (DTO não resolve `CompanyContext`); status **`404`** anti-oráculo, nunca `403`/`409`; fechamento estrutural exigiria emenda do DDL ⇒ **Q-04** |
| **S-5** 🟠 | oráculo por latência | §3.4 (bloco "risco declarado"), R-10, Q-05, `RNF-MR-01(a2)`, `DocumentLookupResolverTest` | **não** normalizado: risco declarado + contagem de passos fixada em teste (`times(1)`/`times(0)`) + rate limit + recusa de p95; dívida em Q-05 |
| **S-6** 🟠 | `503` com mensagem interna | §3.4, §3.8 (corpo fixo), §4.4 (linha), `RF-MR-16` | `{"message":"Service temporarily unavailable","status":503}` — sem `code`, `reason`, subsistema, exceção ou tabela |
| **S-7** 🟠 | `code` sem mecanismo | coberto por **C2**/§3.8 | — |
| **S-8** 🟢 | `DocumentTypeSecurityIT` só roda com `-Pintegration` | §1.3 (bloco S-8), §8.4 | declarado, **não** corrigido: a prova do ciclo inclui **uma** execução `mvn clean install -Pintegration`; o portão L1 da rota é a anotação, contada estaticamente; débito pré-existente em TD-03 |
| **Prova 1** | `RNF-MR-01(c)` vácuo | §6 (bloco "baseline congelado") | baseline `METADATA_STATEMENT_BASELINE = 2` derivado e citado; comparação contra o controle "documento sem tipo"; `DELTA_WITH_ONE_LOOKUP` nomeado |
| **Prova 2** | `RF-MR-12` prova de mock | `RF-MR-12` (a/b/c), §8.4 | separado o que o mock prova do que só banco real prova; `MetadataValidationIT` é a prova de 406 ponta a ponta |
| **Prova 3** | `RF-MR-11(b)` inexequível | `RF-MR-11(b)`, §3.10 | provado pelo **argumento** entregue ao repositório + casos de API do IT de tenant; removida a promessa "query com tenant errado devolve zero linhas" |
| **Forma** | `E6` duplicado; §4.5 dizia `422` para `TypeInUseException`; §14 se autovalida | §4.1 (E6/E7/E8), §4.5 (F32), §14 (fecho) | renumerado; `TypeInUseException` é **409**; §14 não certifica a si mesmo |

**Não corrigido de propósito (declarado):**

- `required` continua `boolean` primitivo no DTO — R-07 (mudaria a borda de `POST` sem decisão de produto).
- Teto de campos por tipo e de elementos por `multi` — R-12/Q-05 (limite de produto não previsto no PRD).
- FK composta `(company_id, lookup_type_id)` — Q-04 (emenda do DDL congelado no ADR-001 §3.1).
- Normalização do oráculo de latência — R-10/Q-05 (muda a semântica do `AclGate`).
