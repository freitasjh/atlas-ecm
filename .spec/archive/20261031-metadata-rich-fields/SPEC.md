# SPEC — `metadata-rich-fields` (C-03, onda 1)

> **PRD**: `.spec/prd/prd-metadados-ricos/PRD.md` — **aprovado** 2026-10-26 (§16, Q-01 = **406**).
> **ADR governante**: `.spec/prd/prd-metadados-ricos/ADRs/ADR-001-modelo-de-campo-e-validacao/ADR.md`
> — `accepted` (merge local `2ba6ec7`). **Esta SPEC não recria decisão**: transcreve a interface
> congelada (§3) e só decide o que o ADR delegou (envelope do DTO, §7.3; DDL em statements, §9).
> **Domínio**: `metadata` (schema do tipo) + `document` (validação do valor no write).
>
> **`Q-01` — RESOLVIDA pelo ADENDO-01** (2026-10-27), fonte única do par `422 FIELD_KEY_IMMUTABLE`
> (corpo × path) × `409 FIELD_IMMUTABLE` (os três imutáveis). Esta SPEC **transcreve** (§3.6.1 e
> blocos (g1)/(g2)/(g3) do `MetadataFieldTypeIT`); **não** decide nada sobre o par. `Q-06`/`Q-07`
> estão em §13 ("Decisões tomadas neste ciclo").
> **`N1` — RESOLVIDO pelo ADENDO-03** (2026-10-27, `proposed`): alvo soft-deleted é avaliado pela
> semântica **(ii)** — cadeia + grants node-local do alvo, cuja linha é lida **sem** o predicado
> `deleted_at` — por variante **aditiva** `AclGate.loadIncludingDeletedTarget`. Esta SPEC **transcreve**
> (§3.4, §3.4.1, `RF-MR-03`, §8.1/§8.2); **não** decide, e **não** toca `AclGate.load`.
> **Status**: `draft` — correções das rodadas 1–4 de 2026-10-27 aplicadas (§0.2/§0.3); aguardando revisão
> de terceiro (`spec-review` / `security-review`) e portão humano.
> **Base de verificação**: fatos medidos em **2026-10-27** por comando (§0); divergências de linha
> declaradas em §0.1 — número de linha de prosa não é fato até ser conferido. DDL e assinaturas aqui
> são **contrato**, não implementação.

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
| F9 | O erro de metadado é **422**, e `DocumentControllerIT` espera esse status (mock de serviço; assere só o status) | `cat` da exceção + IT | `backend/document/api/.../exception/MetadataInvalidException.java:14`; `.../it/document/DocumentControllerIT.java:118-128` |
| F10 | `handleBase` devolve `{message,status}` e só acrescenta chave a exceção conhecida (`UserInactiveException.code`, `RootRepairRequiredException.code/reason`, `CountedConflict`); nenhum handler devolve 406 | leitura | `backend/security/impl/.../web/advice/GlobalExceptionHandler.java:203-222` (`body`: `:339-344`; `code`: `:347-351`; `resolveStatus`: `:326-337`) |
| F11 | `SchemaAlignmentTest` compara **coluna de entidade ⊆ coluna de migration**; parseia `CREATE TABLE` e `ALTER TABLE ... ADD COLUMN` **uma coluna por `ALTER TABLE`** | leitura + simulação (saída abaixo) | `backend/bootstrap/src/test/.../schema/SchemaAlignmentTest.java:126-152` (direção), `:546-547` (regex), `:628-634` (parse); entidades em `:75-76`; pino em `:99` |
| F12 | `updateField` **não existe**; as rotas de campo são `POST /{id}/fields` e `DELETE /{id}/fields/{key}` | leitura | `backend/metadata/api/.../service/DocumentTypeService.java:27,29`; `.../web/internal/.../controller/DocumentTypeController.java:182,201` |
| F13 | `metadata_json` é `JSONB NOT NULL DEFAULT '{}'` e `document_versions` **não tem** `company_id` | leitura | `backend/document/dbupdate/.../document/V20260910003__create_document.sql:57` |
| F14 | Alvo do lookup mora em `documents`: `company_id NOT NULL`, `document_type_id REFERENCES document_type ON DELETE RESTRICT`, `deleted_at TIMESTAMPTZ NULL` | leitura | `V20260910003__create_document.sql:25-38` (`:27`, `:28`, `:34`) |
| F15 | `document/api` **já depende** de `atlas-ecm-metadata-api` | `grep -n metadata` no pom | `backend/document/api/pom.xml:41` |
| F18 | `TYPE_WRITE` = `{PLATFORM_ADMIN, COMPANY_ADMIN}`; `TYPE_READ` = `{PLATFORM_ADMIN, PLATFORM_SUPPORT, COMPANY_ADMIN, COMPANY_MEMBER}` | leitura do catálogo | `backend/security/impl/.../permission/PermissionCatalog.java:130-131` |
| F19 | `DocumentTypeSecurityIT` fixa método→permissão num `Map` explícito — rota nova sem linha lá **não** é pega, rota listada sem anotação é | leitura | `backend/metadata/web/internal/src/test/.../DocumentTypeSecurityIT.java:25-33,36-48` |
| F20 | `generate_statistics=true` **já** está ligado no perfil de IT (há precedente de contagem de statements) | leitura | `backend/bootstrap/src/test/resources/application-it.properties:3`; precedentes `it/accesscontrol/AclNPlusOneIT.java`, `AclPerformanceIT.java:672` |
| F21 | `schemaHash` do `TypeChanged` deriva de `key:type:required` — **ignora** as 6 colunas novas | leitura | `DocumentTypeServiceImpl.java:308-316` |
| F22 | `V20261029001` (nome congelado do ADR §9) **não existe** no disco; a maior versão é `V20261014004`; há **34** migrations em `src/main/resources` | `find … | wc -l` ⇒ 34; `sort | tail -1` ⇒ `V20261014004` | — |
| F23 | `MetadataDefinition` (domínio) e `MetadataDefinitionEntity` **não** têm nenhum dos 6 campos novos | leitura | `.../api/domain/MetadataDefinition.java:14-20`; `.../impl/entity/MetadataDefinitionEntity.java:21-38` |
| F24 | UI×API diverge: o front envia `schema.fields` com `type`, o back devolve `fields` com `fieldType`; o tipo do front não conhece `BOOLEAN` | leitura | `frontend/src/modules/types/components/TypeFormModal.vue:123`; `frontend/src/modules/documents/components/DocumentFormModal.vue:50`; `frontend/src/modules/types/model/documentType.ts:3,13-15,23`; `.../dto/DocumentTypeResponseDTO.java:23` |
| F25 | `metadata/web/internal` **não** declara Failsafe (só Surefire com include inócuo) ⇒ `DocumentTypeSecurityIT` só roda com `-Pintegration` | leitura | `backend/metadata/web/internal/pom.xml:80-90`; regra em `.agents/rules/backend-integration-tests.md` §"Exceção medida (1 classe)" |
| F26 | `handleBase` só acrescenta `code` para **3** tipos (`UserInactiveException` `:206-208`, `RootRepairRequiredException` `:209-217`, `CountedConflict` `:218-220`) e `BaseException` **não tem** campo `code`; o precedente de "interface em `commons/api` reconhecida pelo handler" é `CountedConflict` | leitura | `backend/security/impl/.../web/advice/GlobalExceptionHandler.java:202-222`; `backend/commons/api/.../exceptions/BaseException.java:7-49`; `.../exceptions/CountedConflict.java:3-8` |
| F27 | `aclUnavailable` está em `:741-743`; `:492-496` é `requireDocument` (**chamador**); o predicado estrutural é `requireAclAvailable` (`:735-739`). `AclGate.load` **lança** `BaseException(…, 503)` em falha de infra (enforcement off `:146-151`, factory `:190-192`, catch `:67-72`) e **não** devolve `null` no caminho normal (`:65-66`) | leitura | `DocumentServiceImpl.java:741-743,735-739,492-496`; `AclGateImpl.java:55-73,146-151,190-192` |
| F29 | Com `atlas.acl.enforcement.enabled=false` **toda** a superfície de conteúdo responde `503` (não só o lookup) ⇒ essa flag **não** serve para forçar "ACL indisponível só no lookup" | leitura | `backend/bootstrap/src/main/resources/application.properties:27`; `backend/bootstrap/src/test/.../it/accesscontrol/AclEnforcementDisabledFailClosedIT.java:35,85-94` |
| F30 | `@MockitoSpyBean` já é usado neste repo (spy que delega ao bean real por padrão) | leitura | `backend/bootstrap/src/test/.../it/accesscontrol/EveryoneAuditRollbackIT.java:26,48`; `.../it/registration/RootOnboardingIT.java:16,30` |
| F31 | `documents` é **soft-delete** (`setDeletedAt`) e `document_type_id` é **anulável** ⇒ existe documento sem tipo (controle de medição de statements) | leitura | `DocumentServiceImpl.java:320`; `backend/document/dbupdate/.../V20260910003__create_document.sql:28` |
| F32 | `TypeInUseException` é **409** (`CONFLICT`) e carrega `documentCount` — a frase de §4.5 que a chamava de `422` estava **errada** | leitura | `backend/metadata/api/.../exception/TypeInUseException.java:17,26-27` |
| F33 | `addField` converte **qualquer** `DataIntegrityViolationException` do `save` em `FieldKeyExistsException` (409 "field key already exists") | leitura | `DocumentTypeServiceImpl.java:251-258` |
| F34 | `AbstractRepository.delete` = `entityManager.remove` **sem flush**; existe `flush()` público | leitura | `backend/commons/impl/.../repository/AbstractRepository.java:161-165`, `:185-186` |
| F35 | `MetadataSchemaValidator.validateField` valida **só** `key`, `label`, tipo e `options` (este `TEXT` **opaco**: não vazio em `ENUM`, vazio fora) — nenhum dos 6 campos novos, nenhum limite de regex | leitura | `backend/metadata/impl/.../validation/MetadataSchemaValidator.java:34-53` (`options` em `:46-52`) |

**Saída da simulação de F11** (regex do gate aplicado ao DDL como o ADR §3.1 o escreve, num único
`ALTER TABLE` com 6 `ADD COLUMN`). Numeração fundida para tirar repetição: F16→F35, F17→F9, F28→F27.

```
$ perl -0777 -ne 'while (/(?:ALTER\s+TABLE\s+(?:IF\s+EXISTS\s+)?(\w+)\s+ADD\s+COLUMN\s+(?:IF\s+NOT\s+EXISTS\s+)?(\w+))/gis) { print lc($1).".".lc($2)."\n" }' /tmp/opencode/adr001-ddl.sql
metadata_definition.is_multi
```

⇒ o gate registraria **1** das 6 colunas e reprovaria as outras 5 (`:126-152`). **Consequência de
projeto:** a migration deste ciclo é escrita em **6 statements `ALTER TABLE`** (§2.1) — mudança de forma,
não de contrato (ADR §9 já diz "`ADD COLUMN IF NOT EXISTS` × 6").

### 0.1 Divergências de linha encontradas ao conferir (declaradas, sem ação)

| Alegação de origem | Medido | Efeito |
|---|---|---|
| PRD fato 11 e a delegação citam `DocumentFormModal.vue:57` | `selectedType.value?.schema.fields` está em **`:50`** | nenhum; a divergência UI×API é real (F24) |
| ADR-001 F14 cita `deleted_at` em `:35` | está em **`:34`** | nenhum |
| ADR-001 **§8**, sub-item **(g)** (`ADR.md:441`): `field_key` recusado com **409** | ADR-001 **§3.6** (`ADR.md:287-289`): `key` do corpo divergente ⇒ **422** | **resolvido pelo ADENDO-01** (`accepted`): §3.6 intacto, §8(g) com ponteiro; transcrito em §3.6.1. Não é pergunta |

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
| D6-b / Q-01 — imutabilidade: **422** `FIELD_KEY_IMMUTABLE` (corpo×path) e **409** `FIELD_IMMUTABLE` (os três imutáveis) | `ADENDO-01-codigo-field-key.md` (`accepted`; ADR §3.6 intacto, §8(g) com ponteiro) | transcreve em §3.6.1 + os **3** casos do adendo §4 no `MetadataFieldTypeIT` — **sem** decidir nada |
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
| `DocumentLookupResolver` (porta), `AclSubjectRequestCache`, `MetadataDocumentTypeValidator` (adapter) | `document/impl` | único lugar que já conhece `documents` e o resolvedor de ACL (ADR §3.4 "Onde") |
| `DocumentTypeValidator` (porta), `MetadataInvalidException` | `document/api` | já existem lá (F15 garante a dependência de `metadata-api`) |
| `DocumentTypeController`, `FieldSaveDTO`, `FieldSaveGroups`, `FieldResponseDTO`, `DocumentTypeWebMapper` | `metadata/web/internal` | HTTP + DTO + grupos de validação (§3.6.1) |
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

- **Nenhum código novo** no catálogo: `searchable` **não** é permissão (ADR §7.3); o filtro é C-05.
- L2 (ACL de nó) entra **uma** vez: READ no documento alvo de lookup (ADR §3.4), dentro do resolvedor,
  como **booleano** — nunca `403`.
- `DocumentTypeSecurityIT.EXPECTED` (F19) ganha `"updateField" -> "TYPE_WRITE"`; sem isso a rota nova não
  é coberta pela matriz de RBAC (o teste só itera o `Map`, não varre o controller).
- **S-8 (declarado, não corrigido):** esse IT vive em `metadata/web/internal`, que **não** declara
  `maven-failsafe-plugin` (F25) ⇒ roda **só** com `-Pintegration`; no build padrão a rota nova fica sem
  cobertura de matriz L1. Não bloqueia a prova do ciclo porque (a) o portão L1 é a **anotação**, contada
  estaticamente pelo item 1 do checklist (`security-standard.md` §4), e (b) a evidência inclui **uma**
  execução de `mvn clean install -Pintegration`. Débito pré-existente em TD-03
  (`.spec/tech-debts/integration-test-skip-switch/TASKS.md`) — este ciclo não o resolve nem o agrava.

### 1.4 Arestas de entrada de C-04 / C-05 (o que este ciclo deixa pronto)

| Aresta | Entregue aqui | Quem consome |
|---|---|---|
| `searchable` existe como coluna (`NOT NULL DEFAULT FALSE`) e é mutável por `updateField` | §2.1, §3.6 | ADR-003 (allowlist do filtro) — C-05 |
| `ordinal` existe e a leitura ordena `(ordinal, field_key)` | §2.1, §3.6 | ADR-002 §3.5 (`findEffectiveByType` na mesma ordem) |
| Validação de valor segue num **ponto só** (`DocumentTypeValidator.validate`), assinatura intacta | §3.6, §7 F1 | ADR-002 B2-b: herança muda a **definição lida**, não o ponto de entrada |
| `value_rules`/`options` lidos como dado da definição (não hardcoded) | §3.3 | ADR-003 §3.5.3 |
| Migration abaixo de `V20261117001` | `V20261029001` (F22) | ADR-003 §8 |
| `typeValidator.validate(...)` chamado **antes** de gravar bytes | já é o caso hoje (F8; `DocumentServiceImpl:168` precede `storage.store`) | nada a mudar |

**Não entregues** (§12): `schema_version`, histórico, `document_versions.schema_version`, herança,
`deprecated_at`, índice GIN, filtro por metadado. `removeField` **mantém o DELETE físico** (ADR §3.6) até
C-04 substituir a semântica — esta SPEC não pode ser citada como proibição de C-04.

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

1. **Nenhuma** constraint usa `NOT VALID` (ADR §3.1): os defaults satisfazem 100% das linhas existentes
   e o `field_type` antigo ⊂ conjunto novo — não há revalidação retroativa a temer.
2. **`ordinal` não é único**; empate desfeito por `field_key` — preserva o comportamento de hoje (F5)
   sem backfill ambíguo.
3. `metadata_definition` **permanece sem `company_id`** (EX-01) e `options` **não muda** (F35).
4. `ddl-auto=none` **preservado**; `classpath:db/migration/metadata` já está em
   `spring.flyway.locations` (`application.properties:3`).
5. O nome real do `CHECK` inline de `field_type` é o gerado pelo PostgreSQL: se `pg_constraint` divergir
   de `metadata_definition_field_type_check`, o `DROP` usa o nome real e o desvio é registrado — o
   **proibido** é o `CHECK` antigo sobreviver (bloquearia `BOOLEAN`).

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

**O que o banco NÃO garante** (preço de D2, ADR §3.1.1): valor em `metadata_json` (outra tabela, F13),
`min <= max`, pertinência de ENUM a `options` e existência/ACL do alvo de lookup.

**Regra de uso do `CHECK` (`C5`):** `C2`, `C3`, `C4`, `C6` e `C7` são **defesa em profundidade**, nunca o
mecanismo que decide status HTTP — a validação vive na borda (`400`) e no domínio (`422`), conforme
§3.6.1. Violação de `CHECK` que **atinja** o banco é bug de aplicação: o catch que hoje a rotula 409
"field key already exists" (`DocumentTypeServiceImpl:251-258`, F33) passa a discriminar por constraint e
**relança** o que não for `uq_metadata_definition_type_key`.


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
        text options "opaco (F35)"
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

**Nenhum evento novo.** `addField` e `removeField` não publicam hoje (`DocumentTypeServiceImpl:234-286`
não chama `publisher`; só `create` `:94` e `update` `:135` publicam) e `updateField` segue a mesma regra —
publicar schema é C-04 (`schema_version`/`schemaHash`, ADR-002 §3.5; hoje `schemaHash` em `:308-316`
deriva de `key:type:required` e ignora as 6 colunas — F21). Até C-04, um `TypeChanged` carrega hash que
**não** distingue schemas que só diferem em `searchable`/`ordinal`/`value_rules`: estado atual, não
regressão (ADR-001 §7.3 proíbe mexer aqui). **Nenhum consumidor, fila ou listener novo.**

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

**`value_rules`** — objeto; `{}` é vazio; **estas chaves e nenhuma outra**: `default`, `regex`, `min`,
`max` — `default` = escalar do tipo (ou array dele quando `is_multi`); `min`/`max` = número se `NUMBER`,
`"YYYY-MM-DD"` se `DATE`.

**Contrato do payload (`S-1` — tipos, limites e proibições; tudo validado no write da definição):**

| Chave | Tipo JSON aceito | Limite | Proibido |
|---|---|---|---|
| `default` | `string` · `number` · `boolean` · `array` dos três | array ≤ **100** elementos; `string` ≤ **1000** chars | objeto, `null` (≡ ausente), array quando `is_multi=false`, array contendo array/objeto |
| `regex` | `string` | **≤ 200** chars (§3.9); compila em `java.util.regex.Pattern` | `null`/vazio (≡ ausente), expressão que não compila ou recusada pela guarda de §3.9, uso fora de `TEXT` ou com `lookup_type_id` preenchido |
| `min` | `number` se `NUMBER`; `string` `YYYY-MM-DD` se `DATE` | finito (rejeita `NaN`/`Infinity`) | em `TEXT`/`ENUM`/`BOOLEAN`; data fora de `^\d{4}-\d{2}-\d{2}$` |
| `max` | idem `min` | idem `min` | idem `min` |

Objeto inteiro: no máximo as **4** chaves; profundidade **1**; serializado ≤ **4096 bytes**. Chave a
mais, objeto aninhado ou payload acima do teto ⇒ `422` (não truncado, não ignorado).

Regras de **definição** (`422` `MetadataSchemaException`): (1) chave desconhecida ⇒ recusa; `null` ⇒ chave
**ausente**; (2) `regex` só em `TEXT` **e** `lookup_type_id IS NULL`; (3) `min`/`max` só em `NUMBER`/`DATE`
e `min <= max`; (4) `default` do **tipo JSON** do campo (`TEXT`/`DATE`/`ENUM` ⇒ string, `NUMBER` ⇒ número,
`BOOLEAN` ⇒ `true`/`false` JSON), e **array** quando `is_multi=true`; (5) em `is_multi`, `regex`/`min`/`max`
aplicam-se **a cada elemento**, lista vazia é válida; (6) `default` **não** é materializado (D9);
(7) `default` de `ENUM` não é checado contra `options` (fora deste ciclo, §12.4).

**Semântica de match do `regex` (congelada):** `Pattern.matcher(valor).matches()` — **full match**, não
`find()`. O `Pattern` é compilado **uma vez por (definição, requisição)** e memoizado num
`Map<String, Pattern>` local à chamada de `MetadataValueValidator.validate` (cache por invocação, sem
estado compartilhado). Falha ⇒ `REGEX_MISMATCH`.

**Valor** no `metadata_json` — duas formas, e só duas (ADR §3.3):

| `is_multi` | Forma | Exemplo |
|---|---|---|
| `false` | `{"<key>": <escalar do tipo>}` | `{"CPF":"12345678901"}`, `{"ATIVO":true}`, `{"VALOR":10.5}` |
| `true` | `{"<key>": [<escalar>, ...]}` | `{"TAGS":["a","b"]}`, `{"ANEXOS":[]}` |

- `null` como valor ≡ chave **ausente** (obrigatório ⇒ `REQUIRED_MISSING`; opcional ⇒ ignorado).
- `field_key` fora do schema: **comportamento preservado** — aceito e ignorado; recusar exigiria um 8º
  motivo, e o enum é fechado por decisão do ADR (§6, proibição 7).
- Array: ordem e duplicatas **preservadas** — o servidor não ordena nem deduplica (ADR §6, proibição 10).

### 3.4 Lookup — porta, valor e ACL

```java
// br.com.fusionlf.ecm.metadata.api.port.MetadataLookupResolver  (FQN e assinatura congelados, ADR §3.4)
boolean canReference(UUID targetDocumentId, UUID lookupTypeId, UUID companyId);
```

**Implementação** `DocumentLookupResolver` (`document/impl`). Por elemento — o parse do `UUID` (passo 1 do
ADR) fica no validador de valor (`TYPE_MISMATCH` sem tocar o banco, §3.5), porque a porta recebe `UUID`:

1. **Leitura que NÃO filtra `deleted_at` (`N1`).** Método **novo** em `DocumentRepository`:
   `findByIdAndCompanyIncludingDeleted(UUID id, UUID companyId)` — JPQL parametrizada,
   `WHERE d.id = :id AND d.companyId = :companyId`, `setMaxResults(1)`, **sem** `deletedAt IS NULL`
   (`findActiveByIdAndCompany` tem esse filtro em `DocumentRepository.java:19-27`, condição na JPQL em `:21`).
   Vazio ⇒ `LOOKUP_NOT_FOUND`. Alvo soft-deleted **é aceito** (ADR §3.4).
2. **Tipo comparado em Java:** `documentTypeId != lookupTypeId` ⇒ **mesma** falha. Comparar fora da
   query garante que "tipo errado" e "não existe" percorram o mesmo caminho.
3. **ACL pela cadeia da PASTA, e o ALVO lido sem o filtro de soft-delete (`ADENDO-03`).** Dois pontos
   leem o alvo, **não um**: (a) `acl.documentChain(id, companyId)` — `AclContextAssembler.java:76-78`;
   (b) o `AclGate` relê o alvo para o **flag de herança** — `AclGateImpl.java:63-64` → `:194-196`
   (`targetInherits`) → `DocumentNodeInheritanceReader.java:52-53` → `AclContextAssembler.java:96-100`
   (`findActiveByIdAndCompany` em `:97`, `404` em `:99`). **Os dois filtram `deleted_at`**; corrigir só
   (a) mantém `406` para todo alvo deletado (§3.4.1 converte o `404` em `false`). Por isso o caminho
   congelado é **`AclContextAssembler.documentChainIncludingDeleted`** + **`AclGate.loadIncludingDeletedTarget`**
   (interface no `ADENDO-03` §3); `documentChain` e `AclGate.load` ficam **proibidos aqui** e **intocados**
   para todos os outros chamadores.
   A cadeia é **`[PathNode(pasta)] + chainFromPath(pasta.path, pasta.id)`** — e **não** apenas
   `folderChain(pasta)` nem `folderChain(pasta.id)`: o primeiro (materializado por
   `documentChainIncludingDeleted`) prependa o nó da pasta e delega ao **mesmo** `chainFromPath` que o
   `folderChain` usa, sem passar pelo `folderChain` (que re-leria a pasta). *Correção de 2026-10-28*: a
   redação anterior escrevia `folderChain(pasta.id)`, que não é o que o `ADENDO-03` §3.1(3) congelou. A **forma não muda**; quem a materializa é `documentChainIncludingDeleted`
   (`ADENO-03` §3.1(3)), que é `documentChain` (`AclContextAssembler.java:84-86`) com **a única** troca
   da leitura do documento — e assim a pasta-pai é lida **uma** vez, não duas.
   **ERRATA 2026-10-27 (rodada 3 da revisão):** a versão anterior deste passo
   dizia que `folderChain(pasta)` era "idêntica" à cadeia que `documentChain` monta. **É falso:**
   `chainFromPath` → `parseAncestorIds` **remove o próprio nó** (`AclContextAssembler.java:236`,
   `removeIf(selfId)`), devolvendo **só os ancestrais**; `documentChain` só fica completo porque
   **readiciona** a pasta em `:85`. Usar `folderChain(pasta)` puro **descarta a pasta-pai** da cadeia e
   os grants **node-local na pasta imediata deixam de ser avaliados** — negacão indevida (fail-closed,
   não vazamento), mas contradiz `ADR.md:223` e `ADR.md:235` ("o mesmo L2 já usado na leitura de
   documento" = `documentChain`, `DocumentServiceImpl:523,538`). Por isso o nó da pasta é prependado
   explicitamente. **A prova do IT não distingue sozinha** (o ator do caso é o criador e já tem grant
   node-local no próprio documento, `DocumentServiceImpl:513-514`; o `COMPANY_ADMIN` tem nível 4 na raiz,
   `RootGrantSeederImpl:167-187`, presente nas duas cadeias) ⇒ ator, controle negativo e `ArgumentCaptor`
   são congelados no `ADENDO-03` §5 e transcritos em `RF-MR-03`/§8.1/§8.2.
   `parentFolderId == null` **ou** pasta-pai ausente ⇒ `503` (mesma semântica de
   `AclContextAssembler.java:79-83`; `documentChainIncludingDeleted` **não** usa `folderChain`, que
   responde `404` em `:72`).
4. **`acl.loadIncludingDeletedTarget(subject, DOCUMENT, id, chain)`** e nível `>= READ` (mesmo fold do
   precedente `DocumentServiceImpl.java:522-523,537-538`). `null` ⇒ **deny** (`false`), **nunca** `503`
   (o alvo já foi lido no passo 1); **nunca** `require(...)` (não há `403`); **nunca** `load(...)` (relê o
   alvo com filtro, `:194-196`).

#### 3.4.1 As origens reais de `503` (`N2a` / `S-6`)

O texto anterior ("duas — e só duas") era **falso**. Inventário medido, todo alcançável no lookup:

| # | Origem | `arquivo:linha` | Como nasce |
|---|---|---|---|
| **O0** | **`§3.4` L-1** — falha de infraestrutura na **leitura do passo 1** (`findByIdAndCompanyIncludingDeleted`), fora do bloco que converte em `503` | hoje cairia no catch-all (`GlobalExceptionHandler:312-319`) ⇒ **`500`** | o passo 1 é **envolvido** pelo mesmo bloco de `§3.4.1`; sem isso a matriz fica incompleta (achado da revisão de segurança do `ADENDO-03`, ressalva 4) |
| O1 | predicado estrutural `!enforcementEnabled \|\| permissionService == null \|\| acl == null` | copiado de `DocumentServiceImpl.java:735-739` | o resolvedor lança `MetadataLookupUnavailableException` |
| O2 | `currentSubject()`: snapshot de grupos nulo / dependência fora | `AclContextAssembler.java:59` e `:66` | `BaseException(503)` via helper `:216-218` |
| O3 | `folderChain` → `chainFromPath` → `parseAncestorIds`: `path` nulo (`:222`), inválido (`:233`), ancestral fora do snapshot (`:181`) | idem | idem |
| — | **estado "pasta órfã" é inalcançável pela API**: `parent_folder_id` é `NOT NULL` (`V20260910003:37`) e as duas FKs de pasta são `ON DELETE RESTRICT` (`V20260910006:31-32`, `V20260910005:14`) | — | não é origem de `503`; declarado para o `PLAN` não fabricar fixture impossível |
| O4 | `AclGate.loadIncludingDeletedTarget`: dependências ausentes (`:146-151`), catch de dependência (`:67-72`), `targetInherits` (`:199-201`), helper (`:190-192`) | `AclGateImpl.java` | `BaseException(503)` |
| O5 | `inheritPermissionsIncludingDeleted` não honrado pelo leitor (`default` lança) | `NodeInheritanceReader` (`access-control/api`), `ADENDO-03` §3.1(2) | `UnsupportedOperationException` → `catch (Exception)` de `targetInherits` (`:199-201`) ⇒ `503` |

**Decisão congelada:** **todas** as origens O1..O5 viram `MetadataLookupUnavailableException`
(`"Service temporarily unavailable"`, `503`, corpo neutro de §3.8) — é isso que faz `S-6` valer para o
caminho inteiro, e não só para a variante do gate. Um bloco, cobrindo os passos 3-4:

```java
try { /* passos 3 e 4 */ }
catch (BaseException e) {
    if (e.getHttpStatus() == HttpStatus.SERVICE_UNAVAILABLE) throw new MetadataLookupUnavailableException();
    return false;                                     // 404 de snapshot / qualquer outro ⇒ deny
} catch (RuntimeException e) {
    throw new MetadataLookupUnavailableException();   // falha de infra ⇒ 503 neutro
}
```

- **Por que `TenantResourceNotFoundException` (404) vira `false`:** ele nasce de
  `AclContextAssembler`/`AclGate` quando o **snapshot do servidor** está incompleto, nunca de "o alvo do
  cliente não existe" (decidido no passo 1). Relançar `404` institucionalizaria o oráculo proibido por
  `INV-F4`. Log `WARN` sem valor submetido.

#### 3.4.2 `NodeSubject` — 1 resolução por requisição (`N2b`)

`currentSubject()` executa `GroupMembershipQuery.findActiveGroupIds` = **1 statement**
(`GroupMembershipQueryImpl.java:30-34` → `GroupMemberRepository.java:89-95`) e **não** é memoizado
(`AclContextAssembler.java:50-68`). Resolvê-lo por elemento é N+1 num campo multi — e multi **não** tem
teto de elementos neste ciclo (`RNF-MR-05`). Mecanismo congelado: `DocumentLookupResolver` resolve o
sujeito **uma vez por requisição** e o guarda em `AclSubjectRequestCache` (`document/impl`; backing
`RequestContextHolder`, `SCOPE_REQUEST`, chave `atlas.acl.subject:{companyId}`). Sem request ativo (unit
sem MVC) não há cache — o holder delega direto, não inventa escopo. Prova:
`DocumentLookupResolverTest` com 3 elementos ⇒ `verify(membershipQuery, times(1)).findActiveGroupIds(...)`.

- **As quatro causas colapsam** num único `406` + `LOOKUP_NOT_FOUND`, corpo byte-idêntico: não existe ×
  outro tenant × tipo errado × sem READ (`.agents/rules/security-standard.md` §3.2.4).
- **Oráculo de latência (`S-5`) — risco declarado, não fechado.** "Não existe/outro tenant/tipo errado"
  pára no passo 1 (**1** query); "existe sem READ" executa o passo 3 (**+1** resolução). Mitigações
  mensuráveis: `DocumentLookupResolverTest` fixa `times(1)`/`times(0)` de `loadIncludingDeletedTarget`
  (e `never()` de `load`); o upload tem
  rate limit antes da validação (`DocumentServiceImpl:167`); `RNF-MR-01` recusa p95. Registro em R-10/Q-05.
- **Na definição** (`addField`/`updateField`) — `S-4`: `lookup_type_id` só é aceito se o tipo apontado
  for do **mesmo tenant**, validado **no serviço** via
  `DocumentTypeRepository.findByIdAndCompany(lookupTypeId, companyId)`
  (`DocumentTypeRepository.java:26-34`) — vazio ⇒ `404` idêntico ao de tipo inexistente, **nunca `403` e
  nunca `409`**. O DTO valida só a **forma** (UUID); `metadata/web` não resolve `CompanyContext`.
  **Ordem vinculante** (§3.6.2): escopo do tipo dono → campo → imutabilidade (`409`, antes do lookup de
  propósito) → schema (`422`) → escopo do tipo apontado. A FK é global (`C8`): garantia 🟠, Q-04.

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

- **Puro**: sem Spring, sem JPA, sem I/O além da porta `lookup`. **Precedência** (primeira que falha
  vence, ≤1 violação por campo): `REQUIRED_MISSING` → `SHAPE_INVALID` → `TYPE_MISMATCH` →
  `LOOKUP_NOT_FOUND` → `REGEX_MISMATCH` → `BELOW_MIN` → `ABOVE_MAX`.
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
| Corpo | `FieldSaveDTO` (o mesmo do `POST`; a obrigatoriedade difere por verbo — §3.6.1) |
| Sucesso | `200` + `FieldResponseDTO` |
| **Imutável** | `field_key` (identidade, é o path), `field_type`, `is_multi`, `lookup_type_id` |
| **Mutável** | `label`, `is_required`, `options`, `value_rules`, `ordinal`, `group_key`, `searchable` |
| Revalida `metadata_json` | **não**, de versão alguma (PRD decisão 2) |
| `addField` | mantém `UNIQUE (document_type_id, field_key)`; o campo novo nasce com os defaults do ADR §3.6 (`is_required=false`, `searchable=false`, `ordinal=0`, `value_rules='{}'`, `is_multi=false`) **salvo o que o corpo declare** (§3.6.1) |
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
| corpo tenta mudar `field_type`, `is_multi` ou `lookup_type_id` | **`409`** | `FIELD_IMMUTABLE` | `FieldImmutableException` (§3.8) |

- Comparação de `field_type`/`is_multi` usa o **valor efetivo do corpo** (obrigatórios no `PUT`), então
  omissão é `400` e nunca um `409` espúrio.
- `lookup_type_id` é **nullable e imutável**: valor **não-nulo divergente** ⇒ `409`; valor `null` ou
  chave ausente ⇒ **no-op** (nada é alterado — e limpar lookup é proibido de qualquer forma, porque o
  campo é imutável). Isso remove o `409` espúrio de cliente que faz GET→edita `label`→PUT sem reenviar
  o lookup.
- **Nenhuma das recusas altera o campo** (asserção do IT: `GET` após o `PUT` recusado devolve o
  estado anterior, byte-idêntico).

**Contrato de entrada por campo — `FieldSaveDTO` (`S-1`; tipo, obrigatoriedade, limite, formato):**

| Campo | Tipo no DTO | `POST` | `PUT` | Limite / formato | Recusa |
|---|---|---|---|---|---|
| `key` | `String` | obrigatório | obrigatório | `@NotBlank @Size(2,120)` (existente, `:17-19`); normalizado por `FieldKey` | `400` |
| `label` | `String` | obrigatório | obrigatório | `@NotBlank @Size(2,120)` (existente, `:21-23`) | `400` |
| `fieldType` | enum | obrigatório | obrigatório | `@NotNull` (existente, `:25-26`); 5 literais | `400` |
| `multi` | **`Boolean`** | opcional (default `false`) | **obrigatório** | `@NotNull(groups = Update.class)`; `false`/`true` | `400` (só no `PUT`) |
| `searchable` | **`Boolean`** | opcional (default `false`) | **obrigatório** | `@NotNull(groups = Update.class)` | `400` (só no `PUT`) |
| `ordinal` | **`Integer`** | opcional (default `0`) | **obrigatório** | `@NotNull(groups = Update.class)` + `@Min(0)`; teto `@Max(1000000)` (valor absurdo é entrada inválida, não `500`) | `400` (só no `PUT`) |
| `groupKey` | `String` | opcional | opcional | `@Pattern("^[A-Z0-9_]{2,60}$")` + `@Size(max=60)`; ausente ≡ `null` ≡ sem grupo | `400` |
| `lookupTypeId` | `UUID` | opcional | opcional | UUID válido (Jackson); sem checagem de tenant no DTO (§3.4); ausente/`null` ≡ no-op no `PUT` | `400` (não-UUID) · `404` (sem escopo) · `409` (divergente) |
| `valueRules` | `Map<String,Object>` | opcional (default `{}`) | **obrigatório** | `@NotNull(groups = Update.class)`; payload de §3.3 (≤ 4 chaves, ≤ 4096 bytes, `regex` ≤ 200) | `400` (ausente no `PUT`) · `422` (conteúdo) |
| `required` | `boolean` (existente) | opcional | opcional | **inalterado** — ver R-07 (residual declarado) | — |

- **Defaults do `POST` — ADR §3.6 intacto (`N4`).** `ADR.md:296-298`: campo novo nasce `is_required=false`,
  `searchable=false`, `ordinal=0`, `value_rules='{}'` (e `is_multi=false`, DDL `ADR.md:120`) **salvo o que
  o DTO declare**. A omissão é resolvida **no mapper** (`null` ⇒ default), nunca por `400`. `ADENDO-02`
  **não** foi necessário: a exigência dos 4 campos existe **só** no `PUT`, por *validation groups*.
- **Validation groups (assinatura congelada):**
  ```java
  // br.com.fusionlf.ecm.metadata.web.internal.dto.FieldSaveGroups
  public interface FieldSaveGroups {
      interface Update extends jakarta.validation.groups.Default {}
  }
  ```
  `FieldSaveDTO`: `@NotNull(groups = FieldSaveGroups.Update.class)` em `multi`, `searchable`, `ordinal`,
  `valueRules`; as constraints existentes (`key`/`label`/`fieldType`, `@Min`/`@Max`/`@Pattern`/`@Size`)
  ficam no grupo `Default` e valem nos dois verbos. `POST` → `@Valid @RequestBody FieldSaveDTO` (só
  `Default`); `PUT` → `@Validated(FieldSaveGroups.Update.class) @RequestBody FieldSaveDTO` (o grupo
  `Update` **herda** `Default`, então nada se perde). Violação ⇒ `400` de `handleValidation`
  (`GlobalExceptionHandler:224-231`).
- **Por que wrapper e não primitivo:** primitivo não distingue "ausente" de "false"; no `PUT` isso vira
  default destrutivo (desliga `searchable`, zera `ordinal`) ou `409` espúrio (`multi`). Como o `PUT` é
  substituição total, omissão ali é erro de cliente explícito (`400`). `required` **não** entra nesta
  rodada (R-07).
- **Ordem de avaliação na borda:** bean validation (`400`, `handleValidation`
  `GlobalExceptionHandler:224-231`) **antes** de qualquer chamada ao serviço. Depois: escopo (**404**),
  imutabilidade (**409**), semântica de schema (**422**).

**Validação de `ordinal`, `group_key` e `lookup_type_id` — `C5`.** `400` na borda é o que o código
cumpre (`handleValidation`, `GlobalExceptionHandler:224-231`); `422` fica para a semântica que o DTO
**não** decide (`min <= max`, `regex` × tipo, `default` × tipo, teto de `valueRules`, guarda de regex).

| Regra | Borda (`FieldSaveDTO`) | Domínio (`MetadataSchemaValidator`) | Banco (defesa em profundidade) |
|---|---|---|---|
| `ordinal >= 0` (e ≤ 1.000.000) | `@Min(0)`/`@Max` ⇒ **`400`** | ⇒ **`422`** | `ck_metadata_definition_ordinal` |
| `group_key` `^[A-Z0-9_]{2,60}$` ou `null` | `@Pattern`+`@Size` ⇒ **`400`** | ⇒ **`422`** | `ck_metadata_definition_group_key` |
| `lookup_type_id` só com `TEXT` | não | ⇒ **`422`** | `ck_metadata_definition_lookup_type` |

**Discriminação do catch de integridade (`C5`).** `addField` mantém `existsByTypeAndKey` como caminho
primário (`:245-247`). O `catch (DataIntegrityViolationException)` deixa de mapear **tudo** para
`FieldKeyExistsException` (`:251-258`) e passa a olhar o **nome da constraint**: só
`uq_metadata_definition_type_key` ⇒ `409` "field key already exists"; qualquer outra
(`ck_metadata_definition_*`, `fk_metadata_definition_lookup_type`) ⇒ **relança** (`500` via catch
externo), porque significa que a validação de aplicação não rodou. Mecanismo:
`ConstraintViolationException` do Hibernate como causa + `getConstraintName()`, com fallback pelo literal
da mensagem. `500` aqui é sinal de **bug** — o IT de `C5` prova que nenhum `ordinal=-1` chega ao banco.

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

#### 3.6.3 `DELETE /internal/types/{id}` quando o tipo é alvo de lookup — `Q-07 = 409 LOOKUP_TARGET_IN_USE` (`C3`)

Contrato do serviço (`DocumentTypeServiceImpl.delete`, ordem vinculante):

1. `loadScoped(id, companyId)` ⇒ `404` (inalterado, `:215`);
2. `usageProvider.countDocumentsByType(id) > 0` ⇒ `TypeInUseException` **409** com `documentCount`
   (`:216-219`, F32) — **inalterado e hoje inalcançável**: a única implementação é
   `NoopDocumentTypeUsageProvider` (`:9-14`, `return 0`; `grep -rn 'implements DocumentTypeUsageProvider'`
   ⇒ **1** hit), então o `TypeInUseException` é **código morto** — R-14;
3. `definitionRepository.deleteByType(id)` (inalterado, `:220`) — apaga os campos **do próprio** tipo;
4. **novo** `definitionRepository.existsByLookupTypeId(id)` (JPQL parametrizada, `typeId` já escopado no
   passo 1) ⇒ `true` ⇒ `LookupTargetInUseException` (`409`, `code = LOOKUP_TARGET_IN_USE`);
5. `repository.delete(existing)` (`:221`) + **`repository.flush()`** (`AbstractRepository:185-186`) — o
   flush faz a violação residual acontecer **dentro** do bloco vigiado;
6. `catch (DataIntegrityViolationException)` **só** no flush e **só** para
   `fk_metadata_definition_lookup_type` (corrida: outro `addField` criou a referência entre 4 e 5) ⇒
   `LookupTargetInUseException`; qualquer outra **relança** — em particular
   `documents_document_type_id_fkey` (`V20260910003:28`) ⇒ `500`, o mesmo status de hoje, agora
   determinístico e declarado.

- **Passo 4 depois do 3:** o tipo pode ter campo que aponta para si mesmo; o passo 3 apaga esse campo e o
  passo 4 **não** conta a auto-referência já removida (checar antes produziria `409` falso).
- **Não reusar `TypeInUseException`:** carrega `documentCount: long` (`:14`) e o handler a publica
  (`CountedConflict`, F26) — usá-la com `0` **mente no contrato**. `LOOKUP_TARGET_IN_USE` não tem chave de
  contagem (asserção negativa do IT).
- **Anti-oráculo:** o `409` só é produzido após o passo 1 ⇒ só para tipo **do tenant corrente**.

**Ponto único (D2 / §3.7 do ADR)** — inalterado e obrigatório:
`void validate(UUID documentTypeId, String metadataJson, UUID companyId)`
(`document/api/.../port/DocumentTypeValidator.java:7`), chamado em `DocumentServiceImpl.java:168`
(upload), `DocumentVersionServiceImpl.java:115` (versão com `file`) e `:170` (só-metadado).
`MetadataDocumentTypeValidator` passa a: parsear o JSON (falha ⇒ `406` com `violations = []`), delegar a
`MetadataValueValidator` e, se a lista não for vazia, lançar `MetadataInvalidException`. **Nenhum quarto
caminho** nasce fora da porta (ADR §6, proibição 9).

### 3.7 `MetadataInvalidException` — 406 com lista

Permanece em `document/api`; passa a carregar `List<FieldViolation>` (cópia imutável, **nunca** `null` —
lista vazia é o caso de JSON malformado) e `HttpStatus.NOT_ACCEPTABLE`. `message` = literal
`METADATA_INVALID` (não concatena campo, motivo nem valor). Implementa `CodedException` (§3.8):
`code() = "METADATA_INVALID"`, `extraBody() = Map.of("violations", violations)` — **sem** ramo dedicado no
handler; o `406` vem de `resolveStatus` (`GlobalExceptionHandler:326-329`).

### 3.8 Mecanismo do `code` no corpo — `C2` / `S-7` (congelado)

`handleBase` só acrescenta `code` para três tipos conhecidos (`GlobalExceptionHandler:206-221`) e
`BaseException` **não tem** campo `code` (`BaseException.java:7-49`, F26). **Opção escolhida: interface em
`commons/api` + um ramo genérico no handler** — a forma do precedente `CountedConflict`
(`CountedConflict.java:3-8`). Rejeitado: `instanceof` de exceções de `metadata` no handler, que acoplaria
`security/impl` a `metadata/api` (dependência nova que §1.2 proíbe).

```java
// br.com.fusionlf.ecm.commons.api.exceptions.CodedException
public interface CodedException {
    String code();
    default Map<String, Object> extraBody() { return Map.of(); }
}
```

**Ponto exato no handler:** entre o fim do bloco `CountedConflict` (`:220`) e o `return` de `:221`:

```java
if (ex instanceof CodedException coded) {
    payload.put("code", coded.code());
    payload.putAll(coded.extraBody());
}
```

- Um ramo serve os **4** códigos (`FIELD_KEY_IMMUTABLE`, `FIELD_IMMUTABLE`, `LOOKUP_TARGET_IN_USE`,
  `METADATA_INVALID`). Os três `instanceof` existentes **não** migram e mantêm payload idêntico (nenhum
  deles implementa `CodedException`). `resolveStatus` **não muda** (`:326-329`).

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
  dependência. **Vale para todas as origens O1..O5 de §3.4.1** — é o motivo de as extras serem mapeadas,
  e não herdadas. Alinhado ao comentário do handler (`:210-214`: "a plain infrastructure 503 stays
  anonymous").
- **Anti-eco:** nenhuma das 5 mensagens concatena valor, chave ou id submetidos (§4.3).
- **`S-7` = `C2`:** a emissão de `FIELD_IMMUTABLE`/`FIELD_KEY_IMMUTABLE`/`LOOKUP_TARGET_IN_USE` está
  coberta por esta seção; não há mecanismo pendente.

### 3.9 Guarda anti-ReDoS do `regex` — `S-2` (congelado)

O `regex` é **entrada do cliente** (`COMPANY_ADMIN` tem `TYPE_WRITE`) e é **executado no upload** de todo
documento daquele tipo; hoje não há teto herdado (F35, `MetadataSchemaValidator:34-53`). Camadas, todas
no **write da definição** (`422`, nunca no upload):

1. **Tamanho:** ≤ **200** caracteres (`String.length()`, depois de `trim`); acima ⇒ `422`.
2. **Compilação:** `Pattern.compile` em `try/catch PatternSyntaxException` ⇒ `422`.
3. **Recusa estrutural** — `MetadataRegexGuard.reject(String)` (`metadata/api`, puro, sem I/O). Recusa
   quando um **grupo** (`(`…`)`, incluindo `(?:` e `(?<nome>`) é **imediatamente seguido de quantificador**
   — `*`, `+`, `?` ou `{…}` (**faixa ou exato**) — **e** o corpo do grupo contém **qualquer** quantificador
   (`*`, `+`, `?`, `{…}`) ou alternância (`|`):

   | Forma | Exemplo recusado | Estado |
   |---|---|---|
   | corpo com `*`/`+` + quantificador externo | `(a+)+$`, `(a\|aa)*`, `(\d*)*` | já coberto |
   | corpo com `?` + quantificador externo | `(a?)+$`, `(a?){25}a{25}` | **fechado** pela regra congelada |
   | quantificador **exato** como gatilho externo | `(a{2})+$` **fechado** · `(?:ab){3,}` **NÃO fechado** (corpo sem quantificador/alternância; seguro, mas a prosa anterior dizia "fechado") | parcial |
   | quantificador sobre quantificador | `a**`, `a+?+` | recusado pela **compilação** (`PatternSyntaxException`), **não** pela denylist |
   | backreference dentro de grupo quantificado | `(a)\1+` | **NÃO fechado** (seguro na prática; declarado) |

4. **Sonda com deadline — uma entrada por forma da tabela.** O padrão aceito é exercitado contra
   `PROBE_INPUTS` (constantes nomeadas; `PROBE_DEADLINE_MS = 50`; `CharSequence` que lança ao estourar):
   `REPEATED_A` = `"a".repeat(64)` · `REPEATED_A_MISS` = `"a".repeat(64)+"!"` · `ALTERNATION` =
   `"ab".repeat(32)` · `OPTIONAL_MISS` = `"a".repeat(24)+"b"` · `EXACT_QUANTIFIER_MISS` =
   `"a".repeat(31)+"b"` · `OVERLAP_CHAIN` = `"a".repeat(200)+"!"` (quantificadores sobrepostos de nível
   superior). Estouro ⇒ `422`. **Não** são 3 entradas fixas: `MetadataRegexGuardTest` assere **uma sonda
   por forma** (mapa forma → sonda) — 6 entradas, 5 formas estruturais + a do residual abaixo.
5. **Semântica de match:** `matches()` (full match) — §3.3. `find()` não é usado.

- **Residual declarado — com o teste que o expõe.** A guarda **não** é analisador de complexidade. Passa
  por ela um **encadeamento de quantificadores sobrepostos no nível superior** (ex. `.*.*.*=`), que é
  custoso sem ser "grupo quantificado": `MetadataRegexGuardTest
  .whenChainOfTopLevelQuantifiers_thenGuardAccepts_documentedResidual()` asserta que
  `structuralReject(".*.*.*=") == false` — i.e. a denylist **não** o pega. O método público
  `reject()` pode devolver `true` por estouro do probe de 50 ms (medido: 36–49 ms a frio, 7–10 ms
  aquecido) — esse é o **contrato de produto**, não um bug, e é por isso que a afirmação "aceito"
  vale para a **camada estrutural**, não para o método público. Quem tenta pegá-lo é a sonda
  `OVERLAP_CHAIN`. **Residual dependente do alfabeto (declarado em 2026-10-28, achado do review do Batch 2):**
  as sondas de `PROBE_INPUTS` não contêm **dígitos**, então cadeias do tipo `\d*\d*\d*=` e
  `[0-9]*[0-9]*[0-9]*=` **passam** pela guarda (aceitas, `reject=false`) embora custem 16–24 ms por
  200 chars no upload. Fechar isso exigiria uma 7ª sonda ou trocar o conjunto congelado — **decisão
  de contrato**, não de implementação. Fica declarado, com teste que o expõe
  (`whenDigitChain_thenGuardAccepts_documentedAlphabetDependentResidual`) e com o custo nomeado em
  `RNF-MR-05` (que não tem teto de valor de regex). R-12.
**Correção de 2026-10-28 (duas vezes — a primeira correção estava errada):** o texto
  original citava `(\+)+` e `[+]+` como falsos positivos **aceitos**; eu "corrigi" dizendo que eram
  **recusados**; **a medição mostra que são aceitos** (`MetadataRegexGuardTest:74-77` pina
  `reject == false`), e isso está **certo**: o corpo do grupo (`\+`, `[+]`) **não** contém
  quantificador nem `|`, logo não é sobreposição estrutural — `(\+)+` sobre uma string de `+` é
  linear, não catastrófico. Portanto **não são falso positivo nenhum**.
  **Falsos positivos reais** (regras legítimas que a guarda recusa) são as que têm
  **corpo quantificado dentro de grupo quantificado**: `^(\d+)?(\.\d+)?$`, `(\d+\.)+\d+`,
  IPv4 com grupos opcionais. Elas **DEVEM** ser evitadas pelo usuário e o `422` é a resposta certa —
  mas isso **precisa estar escrito** para não ser lido como bug. R-12.
- **Aquecimento de JVM (declarado em 2026-10-28, achado do review do Batch 2):** a sonda é
  calibrada para **50 ms** e o JIT interpretado faz o residual `.*.*.*=` custar **36–49 ms a frio**
  (73–97% do orçamento) contra **7–10 ms** aquecido. Sem aquecimento o veredito sobre o residual
  passaria a depender do hardware. A implementação faz um **init idempotente** (não `static`
  bloqueante: falha de init estático inutilizaria a classe para sempre) que aquece o motor com
  literais fixos, **uma vez por JVM** (~80–110 ms). Isso é **load-bearing** e, pela regra de
  `RNF-MR-04`, **não** é asserível por tempo — está declarado, não escondido.
- **Como o IT prova (na definição, não no upload):** `MetadataFieldTypeIT` (i) — `regex="(a+)+$"` ⇒ `422`
  e campo **não** criado (`GET` não o lista; `count` inalterado); `201` chars ⇒ `422`; `a**` ⇒ `422`;
  `(a?)+$` ⇒ `422`; `(a{2})+$` ⇒ `422`; controle `"^[0-9]{11}$"` ⇒ **`201`**. Nenhum upload é disparado.

### 3.10 Isolamento transitivo de `metadata_definition` — `S-3` / EX-01

`metadata_definition` **não tem** `company_id` (EX-01): o isolamento é **transitivo pelo chamador**, não
estrutural. Regra congelada:

> **Nenhuma consulta a `metadata_definition` pode nascer sem um `typeId` que já tenha passado por
> `DocumentTypeServiceImpl.loadScoped` (`:288-294` → `DocumentTypeRepository.findByIdAndCompany`, `:26-34`)
> ou por `DocumentTypeRepository.findByCompany` (`:48-81`, que filtra `company_id`).**

| Consulta (todas em `MetadataDefinitionRepository`) | Chamador | Origem do `typeId` |
|---|---|---|
| `findByType` (`:20-26`) | `attachFields` (`DocumentTypeServiceImpl:296-306`) ← `findById` (`:152`), `update` (`:137`), `patchStatus` (`:201`) — **3** caminhos; `create` não anexa | `entity.getId()` do tipo de `loadScoped` |
| `findByType` (`:20-26`) | `schemaHash` (`:308-316`) ← `update` (`:136`) | `updated.getId()` (`:116`) |
| `findByTypeAndKey` (`:28-37`) | `removeField` (`:274-276`) e **novo** `updateField` | `loadScoped` (`:272`) |
| `existsByTypeAndKey` (`:39-48`) | `addField` (`:245-247`) | `loadScoped` (`:237`) |
| `deleteByType` (`:76-81`) | `delete` (`:220`) | `loadScoped` (`:215`) |
| **novo** `existsByLookupTypeId` | `delete` (passo 4, §3.6.3) | `id` do path, escopado no passo 1 |
| `countByTypeIds` (`:60-74`) | `filter` (`:171-172`) | `ids` de `findByCompany` (`:170`) |

- `countByType` (`:50-58`) **não tem chamador de produção** hoje; se ganhar um, entra na mesma regra.
- **Garantia: 🟠 parcial** (idêntica à EX-01) — processo + teste, não `NOT NULL company_id`; a garantia
  estrutural (FK/UNIQUE composta) está em **Q-04**.
- **Prova:** `RF-MR-11(b)` — unit assere **o argumento escopado** nas consultas que **de fato existem**
  no caminho de cada método, conforme o inventário acima. **Emenda de 2026-10-28 (achado do review do
  Batch 3):** a redação anterior exigia `verify(...).findByType(idDoTipoCarregado)` **também em
  `addField`**, onde `findByType` **não é chamado** (o caminho usa `existsByTypeAndKey`, ver a tabela).
  A exigência era inexequível e o implementador corretamente **não** inventou a chamada. Prova por
  método: `addField` ⇒ `verify(existsByTypeAndKey(eq(<id escopado>), any()))` **+** `ArgumentCaptor`
  na entidade persistida asserindo `getDocumentTypeId() == <id do path>` **e**
  `never()).existsByTypeAndKey(eq(<id do corpo>), any())` quando corpo e path divergem (é a asserção
  que discrimina: um `typeId` do corpo escapa o escopo); `updateField`/`removeField` ⇒
  `verify(findByTypeAndKey(eq(<id escopado>), …))`; `findById`/`update`/`patchStatus` ⇒
  `verify(findByType(eq(<id escopado>)))`. `MetadataDefinitionTenantIT` cobre a API.

---

## 4. Contrato HTTP

### 4.1 Endpoints novos e alterados

| # | Método + path | Antes | Depois |
|---|---|---|---|
| E1 | `PUT /internal/types/{id}/fields/{key}` | **não existe** | **novo** — `200` `FieldResponseDTO`; `@HasPermission("TYPE_WRITE")`; `400`/`404`/`409`/`422` em §4.4 |
| E2 | `GET /internal/types/{id}` | `fields[]` sem os 6 campos | **mesma rota e status**; cada item de `fields[]` ganha `multi`, `ordinal`, `groupKey`, `searchable`, `lookupTypeId`, `valueRules`; a lista passa a vir ordenada `(ordinal, field_key)` |
| E3 | `GET /internal/types/filter` | `fieldCount` apenas | **inalterado** (não anexa `fields`; `DocumentTypeServiceImpl:170-178`) |
| E4 | `POST /internal/types/{id}/fields` | aceita `key/label/fieldType/required/options` | aceita os 6 campos; os 4 novos são **opcionais** e caem no default do ADR §3.6 (`multi=false`, `searchable=false`, `ordinal=0`, `valueRules={}` — §3.6.1) ⇒ `201`; `422` para `value_rules`/lookup inválidos; `404` para lookup de outro tenant |
| E5 | `DELETE /internal/types/{id}/fields/{key}` | `204` | **inalterado** |
| E6 | `DELETE /internal/types/{id}` | `204` sem referências; **`500`** genérico nos dois casos de referência — documento (`documents_document_type_id_fkey`, `V20260910003:28`) e alvo de lookup (`fk_metadata_definition_lookup_type`) — porque a violação estoura no commit, fora do `try`. O `409 TypeInUseException` de `:216-219` **nunca** dispara: o provider é `Noop` (`N3`, R-14) | **`204`** sem referências; **`409` + `code = LOOKUP_TARGET_IN_USE`** (sem `documentCount`) quando for alvo de lookup — C3/Q-07 (§3.6.3); tipo **com documentos** continua **`500`** (passo 2 é código morto — R-14) |
| E7 | `POST /internal/documents` | metadado validado por presença; recusa `422` | validação completa; recusa agora **`406`** (`METADATA_INVALID` + `violations`); **`503`** neutro se a ACL estiver indisponível no lookup (todas as origens de §3.4.1) — C4/Q-06 |
| E8 | `POST /internal/documents/{documentId}/versions` | idem | idem (2 call sites: com e sem `file`), inclusive `406` e `503` |

> `E1..E8` seguem a renumeração da rodada 2 (o `E6` estava duplicado). §4.4 e §8 citam `E6`/`E7`/`E8`.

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
  (`FieldResponseDTO.java:19`). `valueRules` **sempre objeto** (`{}` quando vazio, nunca `null`); `groupKey`
  e `lookupTypeId` são `null` quando ausentes.
- Entrada (`FieldSaveDTO`): mesmas 6 chaves. **Obrigatoriedade por verbo (`N4`):** `multi`, `searchable`,
  `ordinal` e `valueRules` são obrigatórios **só no `PUT`** (`FieldSaveGroups.Update`); no `POST` a omissão
  cai no default do ADR §3.6, aplicado pelo mapper. Motivo: com primitivo, o `PUT` de quem não reenvia
  `multi` gera `409` espúrio e a omissão de `searchable`/`ordinal` desligaria/reordenaria o campo sem
  pedido (A1). `groupKey`/`lookupTypeId` são anuláveis nos dois verbos; `lookupTypeId` ausente no `PUT` é
  **no-op** (imutável — §3.6).
- **Nada de envelope `schema`/`fields` novo**: a resposta continua achatada em `fields[]`
  (`DocumentTypeResponseDTO.java:23`). Reconciliação com o front é ciclo de frontend — R-03.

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

- Objeto de violação tem **exatamente** `campo` e `motivo` (sem terceira chave, sem índice de elemento
  nesta onda); `campo` = `field_key`, `motivo` ∈ 7 literais, ≤1 por campo, ordem `(ordinal, field_key)`.
- JSON malformado ⇒ `406` com `violations: []` e `message = METADATA_INVALID`.
- **Sem eco**: o corpo nunca repete valor submetido; log nunca recebe valor de metadado (RNF-MR-03).

### 4.4 Erros e códigos

| Status | `code` no corpo | Quando | Anti-vazamento |
|---|---|---|---|
| `400` | — (msg de bean validation) | `key`/`label`/`fieldType` ausentes (nos dois verbos); `multi`/`searchable`/`ordinal`/`valueRules` ausentes **no `PUT`** (§3.6.1); `ordinal < 0` ou `> 1000000`; `groupKey` fora de `^[A-Z0-9_]{2,60}$`; `lookupTypeId` não-UUID | não ecoa valor de metadado |
| `401` | — | sem token | inalterado |
| `403` | — | papel sem o código exigido (`TYPE_WRITE`/`TYPE_READ`/`DOCUMENT_WRITE`) | inalterado |
| `404` | — (literal único) | tipo inexistente **ou de outro tenant**; campo inexistente **ou de outro tenant**; `lookup_type_id` inexistente **ou de outro tenant** | corpo **byte-idêntico** nos dois casos (`.agents/rules/security-standard.md` §3.2.4) |
| `406` | `METADATA_INVALID` | valor de metadado inválido (7 motivos); JSON de metadado malformado (`violations: []`) | só `campo` + `motivo`; sem valor |
| `409` | `FIELD_IMMUTABLE` | `field_type`/`is_multi`/`lookup_type_id` divergentes no `PUT` (§3.6.1, ADENDO-01) | não revela existência cross-tenant (o escopo já falhou em `404` antes) |
| `409` | `LOOKUP_TARGET_IN_USE` | `DELETE /internal/types/{id}` de tipo que é **alvo de lookup** (`E6`, §3.6.3) — **sem** chave `documentCount` no corpo | só é emitido após o escopo passar, logo só para tipo do tenant corrente |
| `409` | — (mensagem literal, como hoje) | `key` já existente em `addField` (`FieldKeyExistsException:14`, `CONFLICT`, sem `code` no corpo) | idem |
| `422` | `FIELD_KEY_IMMUTABLE` | `key` do corpo do `PUT` divergente do `{key}` do path, após `FieldKey.normalize` (§3.6.1) | não ecoa a chave submetida |
| `422` | — (mensagem de `MetadataSchemaException`) | erro de **definição**: chave desconhecida em `value_rules`, `min > max`, `regex` fora de `TEXT`/com lookup, `regex` recusada por §3.9, `default` de tipo errado, lookup declarado em não-`TEXT`, `options` fora de `ENUM`, ENUM sem `options`, `ordinal`/`group_key` inválidos para chamador que não passou pela borda | não revela dado de valor |
| `500` | — | não mapeado (inclui tipo **com documentos** cujo `DELETE` bate a FK — R-14) | genérico (`security-standard.md` §3.1.11) |
| `503` | — (**nenhum** `code`) | ACL indisponível durante a resolução de lookup no upload/versão (`E7`/`E8`) — **todas** as origens O1..O5 de §3.4.1 | corpo fixo `{"message":"Service temporarily unavailable","status":503}`; **não** nomeia subsistema, exceção, tabela ou dependência (§3.8, S-6) |

Critério de não-vazamento (verificável): o corpo de `404` de "não existe" e de "é de outro tenant" é
**literalmente igual** no mesmo verbo; o de `406` não contém nenhum valor submetido (assert por substring).

### 4.5 O que **não** muda

- Rotas, verbos e permissões de `POST`/`DELETE` de campo, `PATCH /{id}/status` e `PUT /{id}`.
- `DELETE /internal/types/{id}`: **rota, verbo e permissão** (`TYPE_DELETE`) não mudam; o **contrato de
  erro muda** — acrescenta `409 LOOKUP_TARGET_IN_USE` (§3.6.3, `E6`).
- `GET`/escrita de documento: rotas, mídia e permissões. Mudam o **status de recusa de metadado**
  (422 → 406), a riqueza do corpo (`code` + `violations`) e o `503` novo no lookup (`E7`/`E8`, §3.4.1).
- `TypeInUseException` (409, `documentCount`; `:17,26-27`), `TypeImmutableFieldException` e o `422` de
  `MetadataSchemaException`: **intocados**.
- Nenhum código novo no catálogo de permissões (27 permanecem). `LOOKUP_TARGET_IN_USE` é `code` de
  **corpo de erro**, não código de permissão.

---

## 5. Requisitos funcionais

Formato: **ID — enunciado — critério de aceite verificável — arquivo de prova**.

| ID | Requisito | Critério de aceite | Prova |
|---|---|---|---|
| **RF-MR-01** | `BOOLEAN` é tipo de campo de primeira classe (PRD RF-01; ADR D1) | `POST /fields` com `fieldType=BOOLEAN` ⇒ `201`; valor `{"ATIVO":"sim"}` (string) no write ⇒ `406 TYPE_MISMATCH`; `{"ATIVO":true}` ⇒ aceito | `MetadataFieldTypeIT` |
| **RF-MR-02** | Multi-valor é array JSONB sob a chave, **sem coerção** (ADR D3/§3.3) | campo `multi=true`: `{"TAGS":["a","b"]}` aceito, `{"TAGS":"a"}` ⇒ `406 SHAPE_INVALID`; campo simples + array ⇒ mesmo `406 SHAPE_INVALID`; lista vazia em campo não obrigatório aceita | `MetadataFieldTypeIT` |
| **RF-MR-03** | Lookup: definição aponta tipo do **mesmo tenant**; valor é UUID do documento alvo com READ (PRD RF-02; ADR §3.4; `ADENDO-03`) | `lookup_type_id` de outro tenant ⇒ `404`; valor não-UUID ⇒ `TYPE_MISMATCH`; alvo inexistente/de tipo errado/sem READ ⇒ `406 LOOKUP_NOT_FOUND` com **corpo byte-idêntico** nos três; **alvo soft-deleted ⇒ `201` (aceito)** — nenhuma das **três** leituras do alvo filtra `deleted_at` (§3.4 passos 1 e 3; a terceira é a flag de herança em `AclGateImpl:194-196`, conforme correção abaixo). **Como o IT distingue (`ADENDO-03` §5.2):** ator = **segundo membro ativo** (não criador, não `COMPANY_ADMIN`) com `READ` **só na pasta-pai imediata**; `(c3-i)` alvo vivo ⇒ `201`; `(c3-ii)` alvo deletado, mesmo ator ⇒ `201`; `(c3-iii)` **controle negativo** com o grant movido para **pasta irmã** ⇒ `406` `motivo=LOOKUP_NOT_FOUND` byte-idêntico ao de UUID inexistente; `(c3-iv)` alvo deletado **sem** READ ⇒ `406`. **A asserção que fecha de fato** é de unidade: `ArgumentCaptor<List<PathNode>>` em `loadIncludingDeletedTarget` (§8.1) — o IT sozinho passa com a cadeia errada | `MetadataFieldTypeIT` + `MetadataDefinitionTenantIT` + `DocumentLookupResolverTest` + `DocumentNodeInheritanceReaderTest` |
| **RF-MR-04** | `default`/`regex`/`min`/`max` são validados na definição e aplicados ao valor (PRD RF-03; ADR §3.2) | definição com chave desconhecida ou `min > max` ⇒ `422`; `default` de tipo errado ⇒ `422`; valor fora de `regex` ⇒ `REGEX_MISMATCH`; abaixo/acima ⇒ `BELOW_MIN`/`ABOVE_MAX`; `regex` em multi aplica a **cada** elemento | `MetadataFieldTypeIT` + `MetadataValidationIT` |
| **RF-MR-05** | Ordem e agrupamento declarados são devolvidos na ordem declarada (PRD RF-04; ADR §3.1) | `GET /internal/types/{id}` devolve `fields[]` em `(ordinal, field_key)` e `groupKey` por campo; empate de `ordinal` desfeito por `field_key` (mesmo resultado de hoje) | `MetadataFieldTypeIT` |
| **RF-MR-06** | `searchable` existe por campo, default `false`, mutável (PRD RF-05; ADR D7) | `addField` **sem** `searchable` ⇒ **`201`** e nasce `false` (default do ADR §3.6, não `400`); `addField` com `searchable=false` ⇒ idem; `updateField` liga ⇒ `200` e passa a ler `true`; `PUT` **sem** `searchable` ⇒ `400` (§3.6.1); **não** filtra nada nesta onda | `MetadataFieldTypeIT` |
| **RF-MR-07** | Obrigatório ausente ⇒ `406` com a lista de campos (PRD RF-06; ADR §3.5) | 2 obrigatórios ausentes ⇒ `406`, `violations` com 2 entradas, uma por campo, na ordem `(ordinal, field_key)`; `message`/`code` = `METADATA_INVALID` | `MetadataValidationIT` |
| **RF-MR-08** | `updateField` existe e é a única via de alteração (ADR D8/§3.6 + **ADENDO-01**) | mutáveis (`label`, `is_required`, `options`, `value_rules`, `ordinal`, `group_key`, `searchable`) ⇒ `200`; `field_type`/`is_multi`/`lookup_type_id` **divergentes** ⇒ `409` + `code = FIELD_IMMUTABLE`; `key` do corpo **divergente do path** (após `FieldKey.normalize`) ⇒ `422` + `code = FIELD_KEY_IMMUTABLE`; nos casos recusados o campo **não** muda (GET após o PUT = estado anterior); bomba de fumaça: `{"message":…,"status":…,"code":…}` presente nos dois corpos | `MetadataFieldTypeIT` (blocos **g1**, **g2**, **g3** do ADENDO-01 §4) |
| **RF-MR-09** | Alterar o schema **não** toca `metadata_json` de versão existente (PRD decisão 2; ADR §3.6) | hash SHA-256 do `metadata_json` da versão N medido antes e depois de `updateField` (inclusive tornando um campo obrigatório) ⇒ **0 byte alterado**; `GET` da versão continua `200` | `MetadataValidationIT` |
| **RF-MR-10** | Ponto único de validação, os **3** caminhos produzem o mesmo `406` (ADR D2/§3.7) | upload, nova versão com arquivo e versão só-metadado ⇒ mesmo status e **mesmo shape**; JSON malformado ⇒ `406` com `violations: []`; teste unitário prova **1** chamada a `findById` por validação | `MetadataValidationIT` + `MetadataDocumentTypeValidatorTest` |
| **RF-MR-11** | Isolamento derivado por `document_type.company_id` (EX-01; ADR §4) | (a) `addField`/`updateField`/`removeField`/`DELETE` em tipo de outro tenant ⇒ `404` com corpo **byte-idêntico** ao de tipo inexistente; (b) **reescrito (era inexequível):** nenhum chamador alcança `MetadataDefinitionRepository` sem um `typeId` vindo de `loadScoped`/`findByCompany` — provado por unit de `DocumentTypeServiceImpl` que assere **o argumento** (`verify(definitionRepository).findByType(idDoTipoCarregado)`, idem `findByTypeAndKey`/`existsByTypeAndKey`/`deleteByType`/`existsByLookupTypeId`) nos caminhos `findById`/`addField`/`updateField`/`removeField`/`delete`; (c) leitura do tipo devolve só os campos do tenant corrente. **Não** se promete "query com tenant errado devolve zero linhas": essa query não existe e, se chamada com o `typeId` de outro tenant, **devolveria** linhas (é a verdade estrutural da EX-01, §3.10) | `MetadataDefinitionTenantIT` (a, c) + `DocumentTypeServiceImplTest` (b) |
| **RF-MR-12** | Suíte de tipo não regride e passa a exercitar o contrato real (PRD RF-12) | **dividido (era prova de mock vendida como real):** (a) **o que o mock prova** — `DocumentControllerIT:118-128` (mock de `DocumentService` em `:54-57`) assere **apenas** o mapeamento exceção→status e, com o corpo enriquecido, `code`+`violations`; atualizado de `422` para **`406`** e com `MetadataInvalidException` construída na **forma real** (lista vazia ou 2 violações); (b) **o que o mock NÃO prova** — que o validador lança, que o corpo tem `violations` reais, e que os 3 caminhos concordam; isso é prova **de banco real** em `MetadataValidationIT` (RF-MR-10); (c) `DocumentTypeSecurityIT.EXPECTED` ganha `updateField -> TYPE_WRITE` e roda em `-Pintegration` (S-8, §1.3) | `DocumentControllerIT` (a) + `MetadataValidationIT` (b) + `DocumentTypeSecurityIT` (c) |
| **RF-MR-13** | Gate coluna×migration verde para as 6 colunas, pino preservado (PRD RF-09; ADR §8) | `SchemaAlignmentTest` verde; pino `metadata_definition(field_key, field_type, is_required)` (`:99`) intacto; nenhuma migration aplicada editada | o próprio gate |
| **RF-MR-14** | Compatibilidade retroativa do schema e da leitura (PRD decisão 2/3) | definição existente lida após a migration ⇒ `multi=false`, `ordinal=0`, `groupKey=null`, `searchable=false`, `lookupTypeId=null`, `valueRules={}`; versão antiga lida com os mesmos bytes e **nenhuma** validação no read | `MetadataFieldTypeIT` + `MetadataValidationIT` |
| **RF-MR-15** | `DELETE /internal/types/{id}` de tipo **alvo de lookup** responde `409` com `code` preciso (Q-07; C3) | `DELETE` de tipo B referenciado por campo de A ⇒ **`409`** + `code = LOOKUP_TARGET_IN_USE` + **ausência** da chave `documentCount` no corpo + tipo B **continua existindo** (`GET` = `200`); depois de `DELETE /types/A/fields/{key}`, o mesmo `DELETE /types/B` ⇒ **`204`**; caso auto-referente (campo de B aponta B) ⇒ `204` (a auto-referência é apagada no passo 3 de §3.6.3) | `MetadataFieldTypeIT` (bloco **h2**) |
| **RF-MR-16** | ACL indisponível no lookup ⇒ `503` **neutro**, nunca `406` (Q-06; C4; S-6) | com `AclGate.loadIncludingDeletedTarget` forçado a `503` **só para o documento alvo** (`@MockitoSpyBean`, F30): `POST /internal/documents` com valor de lookup ⇒ **`503`**, corpo **exatamente** `{"message":"Service temporarily unavailable","status":503}` (sem `code`, sem `violations`, sem `ACL`/`acl`/nome de exceção por substring); controle na mesma classe, mesmo payload **sem** valor de lookup ⇒ **`201`**. Cobre **todas** as origens de §3.4.1: o mesmo corpo é assertado para O2 (grupos indisponíveis: spy em `GroupMembershipQuery` devolvendo `null`), O3/O4 (cadeia/gate indisponíveis) e O5 (leitor sem `inheritPermissionsIncludingDeleted`) | `MetadataLookupUnavailableIT` (novo, §8.2) |
| **RF-MR-17** | Os 6 campos novos têm validação **antes** do banco, com status definido (C5; S-1; N4) | `POST`/`PUT` com `ordinal=-1` ⇒ **`400`**; `ordinal` ausente **no `PUT`** ⇒ **`400`**; `groupKey="X"` ⇒ **`400`**; `groupKey` de 61 chars ⇒ **`400`**; `valueRules` ausente **no `PUT`** ⇒ **`400`**; `valueRules` com chave desconhecida ⇒ **`422`**; `multi` ausente **no `PUT`** ⇒ **`400`** e **no `POST`** ⇒ **`201`** com `multi=false`; em **nenhum** caso chega linha nova em `metadata_definition` (contagem por JDBC inalterada) e **nenhum** caso responde `409 "field key already exists"` | `MetadataFieldTypeIT` (bloco **j**) + `DocumentTypeServiceImplTest` (§3.6.1) |
| **RF-MR-18** | `regex` do cliente não pode ser arma de DoS persistente (S-2) | definição com `regex="(a+)+$"` ⇒ **`422`** e campo **não** criado; `201` chars ⇒ `422`; `a**` ⇒ `422`; **`(a?)+$` ⇒ `422`** e **`(a{2})+$` ⇒ `422`** (formas fechadas da denylist, §3.9); `regex` que não compila ⇒ `422`; controle `"^[0-9]{11}$"` ⇒ `201`; a recusa acontece **na definição** (nenhum upload nos casos negativos) | `MetadataFieldTypeIT` (bloco **i**) + `MetadataRegexGuardTest` (4 camadas + 1 sonda por forma de §3.9 + residual exposto) |

---

## 6. Requisitos não funcionais

| ID | Requisito | O que é **medido** e **onde** |
|---|---|---|
| **RNF-MR-01** | **Performance da validação** — o upload não degrada | (a) **1** carga de definição por validação: `verify(typeService, times(1)).findById(...)` em `MetadataDocumentTypeValidatorTest` (`MetadataDocumentTypeValidator:36`) — insuficiente sozinha (1 chamada = **2** statements), então vale (a2): `verify(aclGate, times(1)).loadIncludingDeletedTarget(...)` no caso "existe" e `times(0)` nos três casos de falha do passo 1 (`DocumentLookupResolverTest`), mais `verify(aclGate, never()).load(...)` — a variante é o único caminho de ACL do lookup (`ADENDO-03` §3); (b) ≤ **1** consulta de existência + ≤ **1** resolução de ACL por **alvo distinto** da requisição (contador no fake da porta, unit) **e `NodeSubject` resolvido 1× por requisição** — `verify(membershipQuery, times(1)).findActiveGroupIds(...)` com 3 elementos multi (§3.4.2); (c) **baseline fixado e comparado**, bloco abaixo. |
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
| **Com 1 campo de lookup** | o mesmo delta passa a `2 + 1 + k` e o IT assere `verify(aclGate, times(1)).loadIncludingDeletedTarget(...)` (1 chamada por alvo distinto, não por elemento), com o **valor exato** gravado em `DELTA_WITH_ONE_LOOKUP` na primeira execução verde; divergência futura, para mais **ou para menos**, quebra o IT. `k` = statements da resolução de ACL **medidos**, não estimados: `currentSubject` (1, `GroupMemberRepository:89-95`) + `documentChainIncludingDeleted` (1 linha do alvo inclusive-deleted + 1 da pasta-pai + N dos ancestrais) + a variante do gate (1 linha do alvo para o flag + ≥1 de grants). **O `k = 3` anterior não vale** (subestimava o flag de herança): o valor é medido na primeira execução verde, com pasta-pai **raiz** (0 ancestrais) | **CORREÇÃO (rodada 3):** o `times(1)` do `NodeSubject` **não** é provável no teste **unitário**: sem request ativo não existe cache (`RequestContextHolder` vazio) e a contagem não se aplica. A prova de resolução única é de **IT** (uma requisição, 3 elementos, `verify(membershipQuery, times(1))`); o unit prova só que o resolver **não** re-resolve quando recebe o `NodeSubject` no argumento. **Rodada 4 (`ADENDO-03`):** o alvo é lido **duas** vezes por desenho (passo 1 + flag no gate, +1 `SELECT`) — custo aceito e declarado no `ADENDO-03` §8.2 |
| **Custo que NÃO é medido aqui** | CPU: N campos × M elementos × `regex` do cliente (S-2). O teto desse custo é de `RNF-MR-05` + §3.9, não de contagem de statements — declarado, não silenciado |
| **Wall-clock** | **p95 não é critério** (flaky em CI). Nenhuma asserção de tempo de parede entra na suíte |

**Não é RNF deste ciclo** (declarado, para não virar promessa vazia): latência absoluta de upload,
throughput, memória, plano de execução do filtro (C-05) e métricas de índice.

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
| **INV-F6** | Campo novo nasce com os defaults do ADR §3.6 (`multi=false`, `searchable=false`, `ordinal=0`, `value_rules='{}'`, `is_required=false`, `options=null`) **salvo o que o corpo declare** — no `POST`, omitir não é erro; no `PUT`, os 4 campos são exigidos (`400`) porque o `PUT` é substituição total. `default` **não** é materializado (D9) |
| **INV-F7** | `removeField` continua sendo DELETE físico nesta onda (C-04 substitui) |
| **INV-F8** | Qualquer origem de `503` do caminho de lookup (O1..O5, §3.4.1) ⇒ `MetadataLookupUnavailableException` com o corpo fixo de §3.8 — **nunca** `406 LOOKUP_NOT_FOUND` e **nunca** `403`. `loadIncludingDeletedTarget` devolvendo `null`/`< READ` ⇒ **deny** (`LOOKUP_NOT_FOUND`), nunca `503` |
| **INV-F9** | Todo erro com código declarado em §4.4 carrega `code` no corpo, emitido pelo ramo único `CodedException` de `handleBase` (§3.8) — nenhum código é "combinado" sem mecanismo |
| **INV-F10** | `DELETE /internal/types/{id}` **nunca** devolve `409` para tipo de outro tenant (`404` antes) e **nunca** devolve `409` para tipo auto-referente sem outra referência (a auto-referência é apagada no passo 3 de §3.6.3) |

---

## 8. Estratégia de testes

### 8.1 Unitário (Surefire, `mvn test`)

| Alvo | Classes | Cobertura exigida |
|---|---|---|
| `MetadataValueValidator` | `MetadataValueValidatorTest` (`metadata/api`) | os 7 motivos, a precedência (cada par adjacente), shape escalar×array, multi com lista vazia, `null` ≡ ausente, campo fora do schema ignorado, ordem determinística |
| `MetadataSchemaValidator` (extensão) | `MetadataSchemaValidatorTest` (existente, `metadata/impl`) | `value_rules`: chave desconhecida, `null` como ausência, `regex` fora de `TEXT`/com lookup, `min`/`max` por tipo, `min > max`, `default` de tipo errado, `default` array em multi, `is_multi`; lookup em não-`TEXT`; **`ordinal` negativo/acima do teto**, **`group_key` fora do regex**, **teto de 4 chaves/4096 bytes** de `value_rules`; encaminhamento à guarda de §3.9 |
| `MetadataDocumentTypeValidator` | `MetadataDocumentTypeValidatorTest` (novo, `document/impl`) | JSON malformado ⇒ 406 com lista vazia; 1 `findById` por validação (RNF-MR-01a); delegação à `MetadataValueValidator`; tipo de outro tenant ⇒ 404 |
| `DocumentTypeServiceImpl.updateField` | `DocumentTypeServiceImplTest` (existente) | imutáveis recusados; mutáveis aplicados; `lookup_type_id` de outro tenant ⇒ 404; campo inexistente ⇒ 404; nada de `publisher`; **ordem** dos passos de §3.6; **argumento** entregue ao `definitionRepository` é o `id` do tipo escopado (RF-MR-11b); discriminação do `catch` de integridade (só `uq_metadata_definition_type_key` ⇒ 409; demais ⇒ relança) |
| `MetadataRegexGuard` (`metadata/api`, novo) | `MetadataRegexGuardTest` (novo) | camadas de §3.9: 200/201 chars, `PatternSyntaxException`, as **5 formas** da denylist (`(a+)+$`, `(a\|aa)*`, `a**`, **`(a?)+$`**, **`(a{2})+$`**), 1 sonda por forma (`PROBE_INPUTS`, `PROBE_DEADLINE_MS`) e **a asserção do residual**: `.*.*.*=` é aceito (teste que expõe o furo declarado) |
| `DocumentLookupResolver` (`document/impl`, novo) | `DocumentLookupResolverTest` (novo) | passo 1 lê por `findByIdAndCompanyIncludingDeleted` e **nunca** `findActiveByIdAndCompany` (soft-deleted ⇒ `true`); tipo divergente ⇒ `false` **sem** ACL (`times(0)`); READ ⇒ `true`; sem READ / `null` ⇒ `false` (**não** 503); **`ArgumentCaptor<List<PathNode>>` sobre `AclGate.loadIncludingDeletedTarget`**: `ancestors.get(0).id()` = `parentFolderId`, `ancestors.get(0).inheritPermissions()` = `pasta.isInheritPermissions()` e `ancestors.get(0).depth()` = `pasta.getDepth()` — **única** asserção que falha de forma determinística com a cadeia sem a pasta (ADENDO-03 §5.1); `verify(aclContextAssembler).documentChainIncludingDeleted(...)` + `never().documentChain(...)` + `verify(aclGate, never()).load(...)`; **O1..O5** ⇒ `MetadataLookupUnavailableException`; **404** de `AclContextAssembler`/`AclGate` ⇒ `false` (nunca relançado); `NodeSubject` resolvido 1× em 3 elementos (`AclSubjectRequestCache`) |

> **Correção de 2026-10-28 (achado do review do Batch 5 — a frase era falsa):** o `ArgumentCaptor` do
> `DocumentLookupResolverTest` **não** é a prova determinística da cadeia, porque ali o
> `AclContextAssembler` é **`@Mock`** — o captor observa a fixture do próprio teste e prova apenas que o
> resolver **encaminha** a cadeia sem alterá-la (e que usa as variantes, não `load`/`documentChain`).
> Remover o *prepend* deixa aquele teste **16/16 verde**. A prova determinística do *prepend* é o
> **`AclContextAssemblerTest`**, que exercita o assembler **real** (`:160,:181`). As duas provas são
> necessárias e **nenhuma substitui a outra**: uma pina o encaminhamento, a outra a construção.
| `DocumentNodeInheritanceReader` (`document/impl`) | `DocumentNodeInheritanceReaderTest` (novo, ADENDO-03 §5.1) | `inheritPermissionsIncludingDeleted(DOCUMENT, …)` usa `findByIdAndCompanyIncludingDeleted` e **nunca** `findActiveByIdAndCompany`; linha ausente ⇒ `404`; `FOLDER` ⇒ delega a `inheritPermissions` |

Proibido no unitário (regra da casa): `@SpringBootTest`, `@WebMvcTest`, H2, `Thread.sleep`.

### 8.2 Integração (Failsafe, dentro de `mvn clean install`; `AbstractIT` + Testcontainers PostgreSQL 16)

Local: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/` (hoje com **1**
arquivo, `DocumentTypeControllerIT`).

| IT (novo) | Blocos mínimos |
|---|---|
| `MetadataFieldTypeIT` | RF-MR-01, 02, 03 (definição **e** `(c3-i..iv)` conforme `ADENDO-03` §5.2: ator = segundo membro ativo, `READ` só na pasta-pai, controle negativo em pasta irmã, alvo deletado sem READ), 04 (definição), 05, 06, 08, 14(a), **15**, **17**, **18**; bloco (h) do ADR §8: `addField`/`removeField` seguem funcionando com DELETE físico. Blocos nomeados: **(g1)** `PUT` com `key` divergente do path ⇒ `422` + `code=FIELD_KEY_IMMUTABLE` + campo inalterado; **(g2)** `PUT` com `fieldType` alterado ⇒ `409` + `code=FIELD_IMMUTABLE` + campo inalterado; **(g3)** `PUT` com `isMulti` e depois com `lookupTypeId` alterados ⇒ `409` + **mesmo corpo** de (g2). Os três são obrigatórios (ADENDO-01 §4: "um IT que prove só um dos códigos **não** satisfaz este adendo"); **(h2)** `DELETE /types/{id}` alvo de lookup ⇒ `409` + `code=LOOKUP_TARGET_IN_USE` + sem `documentCount` + tipo sobrevive, e `204` depois de remover o campo (RF-MR-15) — **não** prova o `409 TypeInUseException` (código morto, R-14); **(i)** guarda de regex (RF-MR-18); **(j)** validação de entrada dos 6 campos (RF-MR-17) |
| `MetadataValidationIT` | RF-MR-02 (valor), 03 (valor), 04 (valor), 07, 09, 10, 14(b); bloco (h) do ADR §8: `422` de definição continua `422`; **RNF-MR-01(c)** (janela, controle "sem tipo", `DELTA_WITH_ONE_LOOKUP` **medido** — o `k = 3` de §6.1 não vale mais, ver a correção lá); RNF-MR-03(a) sem eco; RNF-MR-04 determinismo; caso multi com **3** elementos de lookup no mesmo payload ⇒ `201` (prova que o `NodeSubject` é 1× por requisição **e** que o caminho novo escala por elemento). **Este é o IT que prova o `406` de ponta a ponta em banco real** (RF-MR-12b) |
| `MetadataDefinitionTenantIT` | RF-MR-11 (a/c) — **mitigação compensatória nomeada pela EX-01**, não IT de cortesia; `S-3` (§3.10): leitura/escrita de tipo de outro tenant ⇒ `404` byte-idêntico |
| `MetadataLookupUnavailableIT` (**novo, `C4`/`RF-MR-16`**) | `@MockitoSpyBean AclGate` e `@MockitoSpyBean GroupMembershipQuery` (precedente F30): (a) **`loadIncludingDeletedTarget(...)`** forçado a `BaseException(…, 503)` ⇒ upload com lookup ⇒ `503` corpo **exato** de §3.8 (espiar `load` tornaria o caso **vácuo**: o lookup não chama mais `load`); (b) `findActiveGroupIds` devolvendo `null` (origem **O2**) ⇒ **mesmo** corpo; (c) cadeia indisponível (**O3**) ⇒ idem; (d) leitor sem `inheritPermissionsIncludingDeleted` (**O5**) ⇒ idem. Controle em cada caso: mesmo payload **sem** lookup ⇒ `201`. **Por que não `atlas.acl.enforcement.enabled=false`:** com a flag false **toda** rota de conteúdo responde `503` (F29), então a asserção seria vácuo — o `503` viria de qualquer lugar |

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

**Dois ITs são mock-only e nenhum dos dois prova persistência:** `DocumentTypeControllerIT`
(`@MockitoBean DocumentTypeService`, `:46-47`) não prova banco, migration nem JSONB; `DocumentControllerIT`
(`@MockitoBean DocumentService`/`DocumentVersionService`, `:54-57`) prova **só** o mapeamento
exceção→status do `@RestControllerAdvice` — não prova que o validador lança, nem `violations` reais, nem a
paridade dos 3 caminhos (isso é do `MetadataValidationIT`, RF-MR-12b).

---

## 9. Rastreabilidade RF → ADR-001 → prova

| RF (prova) | Âncora |
|---|---|
| 01, 04, 05 (D1: 5 literais, `value_rules`, `ordinal`/`group_key`) | ADR §2, §3.1, §3.2 — `MetadataFieldTypeIT`, `MetadataValidationIT` |
| 02, 03, 14 (D3, D4, D9) | ADR §3.3, §3.4, §3.6 — `MetadataFieldTypeIT`, `MetadataValidationIT`, `MetadataDefinitionTenantIT` |
| 06, 08, 09 (D7, D8 + **ADENDO-01**) | ADR §3.1, §3.6 — `MetadataFieldTypeIT` (g1/g2/g3), `MetadataValidationIT` |
| 07, 10 (D2, D6) | ADR §3.5, §3.7 — `MetadataValidationIT`, `MetadataDocumentTypeValidatorTest` |
| 11 (D5 / EX-01) | ADR §4 + §3.10 — `MetadataDefinitionTenantIT`, `DocumentTypeServiceImplTest` |
| 12, 13 (consequências declaradas) | ADR §6, §9 — `DocumentControllerIT`, `MetadataValidationIT`, `DocumentTypeSecurityIT`, `SchemaAlignmentTest` |
| 15 (**Q-07**), 16 (**Q-06**) | decisões do owner (§13) — `MetadataFieldTypeIT` (h2), `MetadataLookupUnavailableIT` |
| 17, 18 (travas de entrada) | `security-standard.md` §3.1.9/§3.1.8, aplicadas a campo do ADR — `MetadataFieldTypeIT` (i, j), `DocumentTypeServiceImplTest`, `MetadataRegexGuardTest` |

**Nenhum RF sem âncora.** 12/13 são consequências que o próprio ADR declara; 15/16 são decisões do owner
registradas fora do corpo do ADR (§13); 17/18 são as travas de entrada exigidas pela régua de segurança
para os campos que o ADR criou — nenhuma delas cria decisão de contrato nova.

---

## 10. Riscos e mitigação

| # | Risco | Mitigação |
|---|---|---|
| **R-01** | O gate `SchemaAlignmentTest` só registra **1** coluna por `ALTER TABLE` (F11, simulação em §0) ⇒ 5 colunas "sem migration" e build vermelho | DDL em **6 statements** (§2.1). Provado pela simulação antes da escrita do código |
| **R-02** | O gate compara **coluna**, não `CHECK`/FK/índice ⇒ DDL divergente do ADR (`CHECK` errado, FK ausente, índice trocado) passaria **verde** | `MetadataFieldTypeIT` exercita `BOOLEAN`, multi e lookup **em runtime** — se um `CHECK`/FK não existir, o caso que deveria ser recusado pelo banco é o que falha. Nenhuma constraint é assertada por texto: a garantia é comportamental, e está declarada como tal |
| **R-03** | **Divergência UI×API medida** (F24): `TypeFormModal.vue:123` envia `schema`, `DocumentFormModal.vue:50` lê `schema.fields`, o DTO expõe `fields`, e `documentType.ts:3` não conhece `BOOLEAN`/multi/lookup | Frontend **fora de escopo** (§12). Envelope de §4.2 é backend-only; as chaves novas são aditivas na resposta, mas o front não envia os campos novos — reconciliação (`schema` × `fields`, `type` × `fieldType`) é do ciclo de frontend. **RF-MR-05 não está completo para o usuário** até lá — API verde ≠ tela pronta |
| **R-04** | Mudança 422 → 406 quebra expectativa de teste verde e muda contrato de erro de cliente | Declarada no PRD §16 e no ADR §6; `DocumentControllerIT:118-128` atualizado na **mesma** task (RF-MR-12a) |
| **R-05** | FK `ON DELETE RESTRICT` nova: `DELETE /internal/types/{id}` de um tipo alvo de lookup estoura `DataIntegrityViolationException` — e `AbstractRepository.delete` **não faz flush** (`:161-165`), então hoje a violação escapa do `try/catch` (`DocumentTypeServiceImpl:224-229`) e vira **500** | **Fechado por Q-07 com mecanismo explícito (§3.6.3):** `existsByLookupTypeId` **depois** de `deleteByType` ⇒ `409 LOOKUP_TARGET_IN_USE`; `flush()` **dentro** do bloco vigiado; catch discriminado por `fk_metadata_definition_lookup_type`. `TypeInUseException` não é reusada (carrega `documentCount`, `:14`, e mentiria com `0`) |
| **R-06** | Lookup consome READ do ator ⇒ usuário não referencia documento que não pode ler (restrição de produto aceita) | Declarado no ADR §6 (negativas). Nenhuma mitigação de código; a alternativa reabre o oráculo |
| **R-07** | Corpo do `PUT` é `FieldSaveDTO` (full replacement) ⇒ o cliente **precisa** reenviar `key`, `fieldType`, `multi`, `searchable`, `ordinal`, `valueRules`; omissão dá `400`, nunca mutação silenciosa nem `409` espúrio | Declarado em §3.6.1/§4.2 e coberto por RF-MR-17 (IT). **Residual declarado:** `required` continua `boolean` primitivo (`FieldSaveDTO:28`) — omiti-lo no `PUT` desmarca obrigatoriedade; corrigir muda a borda já existente de `POST` e sai do escopo desta rodada (seria uma quinta decisão de contrato sem PRD) |
| **R-08** | `schemaHash` (`DocumentTypeServiceImpl:308-316`) ignora as 6 colunas ⇒ dois schemas diferentes produzem o mesmo hash no `TypeChanged` | **Não** corrigir aqui: ADR §7.3 diz que ajustar `schemaHash` é do ADR-002. Declarado como estado real, consumido por C-04 |
| **R-09** | `value_rules` malformado (não-objeto) gravado por fora da aplicação derruba o parse na leitura | `CHECK (jsonb_typeof = 'object')` no banco + validação na aplicação; violação fora da app é risco aceito (ADR §3.1.1) |
| **R-10** | **Oráculo de latência** entre as 4 causas de `LOOKUP_NOT_FOUND` (S-5): "existe sem READ" custa +1 resolução de ACL | **Declarado, não normalizado.** Normalizar exigiria resolver ACL para nó inexistente ou inverter a ordem, mudando a semântica do gate — fora deste contrato. Mitigação real: contagem de passos fixada em teste (`DocumentLookupResolverTest` quebra se a assimetria crescer), rate limit de upload antes da validação (`DocumentServiceImpl:167`) e `RNF-MR-01` que **recusa** p95 como critério. Q-05 registra a dívida |
| **R-11** | **FK de lookup é tenant-cega** (`C8`): um `INSERT` fora da aplicação cria referência cross-tenant; a partir daí o tenant dono não consegue apagar o próprio tipo e o `409` deixa de significar "no meu tenant" | Garantia de aplicação (§3.4, `404` anti-oráculo) e `INV-E10`; **fechamento estrutural** (UNIQUE `(company_id, id)` em `document_type` + FK composta, padrão já usado em `folders` — `SchemaAlignmentTest:569-583`) exigiria **emendar o DDL congelado do ADR-001 §3.1** ⇒ **Q-04**, fora deste ciclo. Garantia permanece 🟠 |
| **R-12** | `regex` do cliente ainda pode ser caro depois da guarda (§3.9 é denylist + sonda, não análise de complexidade) e **não** há teto de campos por tipo nem de elementos por `multi` no valor | Teto de 200 chars, recusa estrutural das 5 formas, 6 sondas com deadline de 50 ms (§3.9, `RNF-MR-05`). **Residual nomeado, com teste que o expõe:** cadeia de quantificadores de nível superior (`.*.*.*=`) passa na denylist. Tetos de campos/tipo e elementos/valor são mudança de contrato de produto — Q-05 |
| **R-13** | `PUT` deixa de ser aditivo: `multi`/`searchable`/`ordinal`/`valueRules` são exigidos (§3.6.1) ⇒ cliente que faz GET→edita→PUT sem reenviar recebe `400` | Escolha deliberada contra o default silencioso (A1), que desliga `searchable`, zera `ordinal` e produz `409` espúrio em `multi`. O `POST` **permanece aditivo** (defaults do ADR §3.6 — `N4`); o front não consome o `PUT` hoje (R-03) |
| **R-14** | `DocumentTypeUsageProvider` tem **1** implementação, `NoopDocumentTypeUsageProvider` (`:9-14`, `return 0`) ⇒ o `409 TypeInUseException` de `:217-219` é **código morto** e `DELETE` de tipo **com documentos** responde `500` (`documents_document_type_id_fkey`) antes e depois deste ciclo | **Não corrigido neste ciclo:** implementar o provider exige que `metadata/impl` consulte `documents` (adapter em `document/impl` sobre a porta já existente) — trabalho de C-02/C-05, não de C-03. Declarado no `E6` (§4.1) e no passo 2 de §3.6.3. **Não provado neste ciclo:** o `409` de tipo em uso por documento |

---

## 11. Delta Specs (aplicado no `archive`; nada é aplicado agora)

Alvos conferidos por leitura. Linhas citadas são as reais.

| Alvo | Linha hoje | Depois |
|---|---|---|
| `.agents/rules/security-standard.md` §5.2, EX-01 "Mitigação compensatória" (`:645`) | `(2) IT de isolamento dedicado … a ser criado … MetadataDefinitionTenantIT` | `MetadataDefinitionTenantIT` **existe** e roda em `backend/bootstrap/src/test/.../it/metadata/`; gatilho de revisão da EX-01 (onda 7, até 2027-06-17) **intacto**; garantia **permanece** 🟠 — o IT não muda o nível da exceção |
| `AGENTS.md:36` | ITs: **105** em `bootstrap` (104 concretas) + **1** em `metadata/web/internal` = **106** | recontar após o ciclo (entram 3 ITs em `bootstrap`) e ajustar a frase |
| `AGENTS.md:37` | "Migrations (25 aplicadas, 2026-09-27) … última `V20260927001__converge_tenant_roots.sql`" | **34** migrations (F22), última `V20261014004__chk_root_parent_hardening.sql`, passando a incluir `V20261029001__metadata_rich_fields.sql`. A linha já estava obsoleta antes deste ciclo |
| `.doc/roadmap-produto.md:52` | catálogo "**Raso**": `field_type ∈ {TEXT,NUMBER,DATE,ENUM}`, `options TEXT` | estado real (5 literais, 6 colunas novas); referência à migration original mantida como **histórico** |
| `.doc/roadmap-mvp-beta.md:30` | "Próximo `NNN` livre: **`V20260912001`**" (obsoleto) | próximo livre após este ciclo: `V20261030001` (ou o primeiro não usado) |

Nenhuma outra linha de `.agents/rules/**` afirma coisa que este ciclo torne falsa (`grep -rn "metadata"
.agents/rules/*.md` ⇒ só EX-01 e as contagens de IT acima).

### 11.5 Conferidos e **não** alterados (com razão)

| Alvo | Razão |
|---|---|
| `.doc/especificacao-requisitos-ecm.md:40,179` ("índice GIN ausente") | é **C-05**; a afirmação continua verdadeira — nenhum GIN nasce aqui |
| `.doc/arquitetura-backend.md` (`:74,82,139,164`) | descrevem dependências de módulo; nada muda |
| `.agents/rules/{backend-coding-standards,backend-unit-tests,backend-integration-tests,db-migration-flyway}.md` | regras genéricas — este ciclo **cumpre**, não altera |
| `spec-developed.md` | append de entrada (processo, sem linha a corrigir) |

---

## 12. Fora de escopo (declarado, não implicado)

1. **C-04 / ADR-002** (aceito): `schema_version`, histórico append-only, `document_versions.schema_version`,
   herança/`parent_type_id`, profundidade, ciclo, override, **tombstone `deprecated_at`** e a mudança de
   semântica de `removeField`; inclui **não** corrigir `schemaHash` (ADR §7.3).
2. **C-05 / ADR-003** (aceito): índice GIN, coluna alvo, operador, filtro `metadataField`/`metadataValue`,
   recusa de campo não pesquisável. `searchable` é entregue **como coluna**; nenhum consumidor nasce aqui.
3. **Frontend**: nenhum `.vue`, store, service ou i18n; a divergência `schema` × `fields` × `type` (F24)
   permanece (R-03).
4. **Reescrever/migrar/revalidar `metadata_json`** de versão existente (PRD §7); **materializar `default`**
   (D9); **pertinência de valor `ENUM` a `options`** (exige formato congelado e motivo novo no enum).
5. **Permissões**: catálogo, L1/L2 e os 27 códigos intocados; `searchable` não é permissão.
6. **MFA/segurança de autenticação**, busca full-text, taxonomia, versionamento MAJOR/MINOR de documento,
   OCR/preview (C-04+ do roadmap).

---

## 13. Perguntas abertas (o que esta SPEC **não** decide)

| # | Situação | Onde está a decisão | Efeito neste documento |
|---|---|---|---|
| **Q-01** | ~~aberta~~ **RESOLVIDA pelo ADENDO-01** (2026-10-27) | `.spec/prd/prd-metadados-ricos/ADRs/ADR-001-modelo-de-campo-e-validacao/ADENDO-01-codigo-field-key.md` (`accepted`) — **fonte única** do par. ADR-001 §3.6 **intacto**; §8(g) recebeu ponteiro | transcrito em §3.6 (tabela), no `RF-MR-08` e no bloco (g1/g2/g3) do `MetadataFieldTypeIT`. **Nada** é decidido aqui; a SPEC apenas cumpre |
| **Q-06** | ~~aberta~~ **RESOLVIDA (2026-10-27, owner)** — ACL indisponível no `canReference` ⇒ **`503`**, `false` só para "sem READ"/"não existe"/"tipo errado"/"outro tenant" | decisão do owner — registrada na subseção "Decisões tomadas neste ciclo" abaixo (`N5`) | §3.4.1 (origens O1..O5), §3.8 (`MetadataLookupUnavailableException`, corpo neutro), §4.4 (linha `503`), `RF-MR-16` e o IT próprio |
| **Q-07** | ~~aberta~~ **RESOLVIDA (2026-10-27, owner)** — tipo alvo de lookup ⇒ `DELETE` responde **`409 LOOKUP_TARGET_IN_USE`**, código novo, **sem** `documentCount` | idem subseção abaixo | §3.6.3 (passos do `delete`), §4.1 `E6`, §4.4 (linha `409`), `RF-MR-15`, `MetadataFieldTypeIT` (h2), R-05 |
| **Q-04** (nova, **não bloqueante**) | `lookup_type_id` tem FK **global** (`C8`) ⇒ o banco não amarra o alvo ao mesmo tenant; fechar exige `UNIQUE (company_id, id)` em `document_type` + FK composta — **mudança do DDL congelado no ADR-001 §3.1** | **não decido**: é emenda de ADR (§1.1, "o ADR vence") | garantia fica 🟠 como EX-01; validação de aplicação com `404` anti-oráculo (§3.4, `INV-E10`); risco R-11 |
| **Q-05** (nova, **não bloqueante** — dívida declarada) | (a) normalizar o oráculo de latência de `S-5`; (b) teto de campos por tipo e de elementos por `multi` no valor | **não decido**: (a) muda a semântica do `AclGate`; (b) é limite de produto não previsto no PRD | declarado em R-10/R-12 e `RNF-MR-05`; nenhuma promessa de fechamento neste ciclo |

#### Decisões tomadas neste ciclo

> **Nota de namespace (rodada 3 da revisão) — as siglas colidiam.** As perguntas **deste SPEC** eram
> rotuladas `Q-02`/`Q-03`, **as mesmas siglas** de perguntas **diferentes** do PRD
> (`.spec/prd/prd-metadados-ricos/PRD.md:152-153`, que tratam de `MetadataControllerIT` inexistente e do
> consumidor do índice). Para eliminar a colisão, as perguntas desta SPEC passaram a ser **`Q-06`** (ACL
> indisponível no lookup ⇒ `503`) e **`Q-07`** (tipo alvo de lookup ⇒ `409 LOOKUP_TARGET_IN_USE`),
> decididas em **2026-10-27** pelo owner. Registro durável:
> `workflow-state.json` → `prd_adr.decisoes_do_ciclo` + esta subseção.
>
> **Correção de um erro meu:** a primeira versão desta nota afirmou que as duas siglas eram "as mesmas
> perguntas do PRD". **Não eram** — eu não abri o PRD §14 antes de escrever. A colisão era real e é o
> que a revisão apontou. (`N5` — sobrevivem a reescrita do documento)

| ID | Decisão | Data | Quem decidiu | Efeito neste contrato |
|---|---|---|---|---|
| **Q-01** | `422 FIELD_KEY_IMMUTABLE` (corpo × path) × `409 FIELD_IMMUTABLE` (`field_type`/`is_multi`/`lookup_type_id`) | 2026-10-27 | owner, via `ADENDO-01-codigo-field-key.md` (`accepted`) — artefato durável | §3.6.1 (tabela do par), `RF-MR-08`, `MetadataFieldTypeIT` (g1/g2/g3) |
| **Q-06** | ACL indisponível no lookup ⇒ `503` **neutro** (`MetadataLookupUnavailableException`), nunca `406`; `loadIncludingDeletedTarget` `null`/`< READ` ⇒ deny | 2026-10-27 | owner (aprovou a recomendação do `architect` no portão da rodada 1; PRD §16 não a cobre) | §3.4.1 (todas as origens), §3.8 (corpo fixo), §4.4, `RF-MR-16`, `MetadataLookupUnavailableIT` |
| **Q-07** | tipo alvo de lookup ⇒ `DELETE` responde `409 LOOKUP_TARGET_IN_USE`, **sem** `documentCount` | 2026-10-27 | owner (mesma sessão; rejeitou reusar `TypeInUseException` com contagem falsa) | §3.6.3, §4.1 `E6`, §4.4, `RF-MR-15`, `MetadataFieldTypeIT` (h2), R-05 |

**Decisão declarada, não-lacuna** (para o PLAN não reabrir): campo fora do schema no `metadata_json` é
**aceito e ignorado** (§3.3) — recusar exigiria um 8º motivo, e o enum é fechado por decisão do ADR.

---

## 14. Validação contra `asserts/spec-gate.md`

| Bloco | Critério | Evidência |
|---|---|---|
| 1 | ADRs citados, não recriados | §1.1; `ADR.md:32-34,37`; `ADENDO-01` transcrito em §3.6.1 |
| 1 | DDD Modular (`api`/`impl`/`web`) | §1.2; nenhuma dependência nova entre módulos (F15) |
| 1 | `@HasPermission` por rota + papéis | §1.3; `PermissionCatalog.java:130-131` |
| 2 | ERD | §2.3 |
| 2 | Event Registry "não aplicável" com razão | §2.5 (`DocumentTypeServiceImpl:234-286`, F21) |
| 2 | Migration `V{YYYYMMDD}{NNN}` | §2.4 (`V20261029001` < `V20261117001`) |
| 3 | Invariantes de entidade | §7.1 `INV-E1..E10` |
| 3 | Invariantes de fluxo | §7.2 `INV-F1..F10` |
| 3 | Test Strategy | §8 (unit, IT, baseline de §6, mudanças de §8.4) |
| 4 | Single File | só este `SPEC.md` no diretório do ciclo |
| 4 | Domínio claro | cabeçalho + §1.2 |

**Resultado:** 11/11 com evidência citada; nenhum critério `N/A` (o ciclo tem DDL, HTTP e validação).
**Isto não é autovalidação:** a marcação é declaração do autor; o veredito é dos pareceres de terceiro
(`REVIEW-SPEC.md`, `REVIEW-SECURITY.md`) e do portão humano.

---

## §0.2 Rodada 3 (2026-10-27)

| Achado | Onde corrigi |
|---|---|
| **N1** alvo soft-deleted virava `404` | §3.4 passos 1 e 3 (`findByIdAndCompanyIncludingDeleted` + `folderChain`), `RF-MR-03`, §8.1/§8.2 |
| **N2** origens de `503` / `NodeSubject` N+1 | §3.4.1 (O1..O4) + §3.4.2 (`AclSubjectRequestCache`), §3.8, §4.4, `RF-MR-16`, §8.2 |
| **N3** "Antes" de `E6` falso (provider Noop) | §3.6.3 passo 2, §4.1 `E6`, R-14, §8.2 (h2) |
| **N4** `POST` obrigatório × ADR §3.6 | §3.6.1 (*validation groups*, `FieldSaveGroups.Update`), §4.1 `E4`, §4.2, `RF-MR-06/17`, `INV-F6`, R-13 |
| **N5** Q-06/Q-07 sem artefato durável | §13, subseção "Decisões tomadas neste ciclo" |
| **S-2** furo da denylist (`?`-em-grupo, `{n}` exato) | §3.9 (5 formas, 6 sondas, residual com teste), `RF-MR-18` |
| **S-6** corpo neutro só em parte das origens | §3.8 ("vale para O1..O5"), §4.4 |
| **Poda** | §0.3 removida; par `422/409` e `503` passam a referenciar §3.6.1/§3.4.1; citação do catch unificada em `:251-258` |

---

## §0.3 Rodada 4 (2026-10-27) — fechamento do `N1` pelo `ADENDO-03`

O `N1` **não** se fechava corrigindo a fórmula da cadeia (ela já estava certa): **dois** pontos leem o
alvo e **ambos** filtram `deleted_at`. Fontes: `ADENDO-03` (`proposed`), §3.4, §3.4.1, `RF-MR-03`, §8.1.

| Achado da rodada 3 | Onde corrigi |
|---|---|
| **4a** `§8.1` mandava unit provar `folderChain(parentFolderId, …)` — fórmula que `§3.4` rejeitou | §8.1: `ArgumentCaptor<List<PathNode>>` sobre `loadIncludingDeletedTarget` (id/inherit/depth da pasta) + `never().load(...)` |
| **4b** `§3.4:399-401` dizia que só `documentChain` lê o alvo; `AclGate.load` **também** lê (`:194-196` → `:97`) | §3.4 passo 3 reescrito com os **dois** pontos (`arquivo:linha`) e a variante aditiva; passo 4 = `loadIncludingDeletedTarget` |
| Flag de herança do alvo deletado — sem decisão explícita | `ADENDO-03` §2 (semântica (ii)) + §3 (três elementos aditivos) + §4 (fail-closed) |
| Prova que o IT passa com a cadeia errada (criador com `MANAGE` local; admin com nível 4 na raiz) | `ADENDO-03` §5.2 + `RF-MR-03`: ator = segundo membro ativo, grant só na pasta-pai, controle negativo em pasta irmã, 4 casos `(c3-i..iv)` |
| `MetadataLookupUnavailableIT` espiaria `load` — caminho que o lookup não usa mais | §8.2: spy em `loadIncludingDeletedTarget` (senão o caso é vácuo) + origem **O5** |
| `k = 3` (RNF-MR-01c) contava o caminho antigo | §6.1/§8.2: valor **medido** na primeira execução verde; o `3` não vale |

**Fora de escopo nesta rodada (declarado):** emenda de uma linha no `ADR.md:236` (ponteiro para o
`ADENDO-03` §7) — o corpo do ADR está congelado; o adendo fica `proposed` até o portão humano.

