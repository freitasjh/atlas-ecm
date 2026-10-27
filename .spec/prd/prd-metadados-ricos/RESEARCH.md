# RESEARCH — prd-metadados-ricos

> Insumo do PRD/ADR. ≥2 alternativas com fonte, trade-off e **1** recomendação por pergunta.
> Fonte = URL `https://` verificada por fetch real, com o texto que sustenta o claim lido — 200
> sem o texto não conta (§ "Fontes").
>
> **Estatuto deste documento**: aqui mora **recomendação**, não decisão. A decisão (mecânica
> congelada, dependências, interface) é do **ADR**. Este RESEARCH responde as 13 perguntas
> delegadas — **A1..A5** (ADR a), **B1..B3** (ADR b), **C1..C4** (ADR c) e **Q-02** — e entrega
> ao ADR o custo de cada caminho.
>
> **Escopo de leitura**: o resultado de produto está fixado pelo PRD §16 (aprovado 2026-10-26):
> validação **só no write**, versão de documento **imutável**, campo novo **opcional**,
> `updateField` **passa a existir**, flag `searchable` **decide** elegibilidade de filtro, erro
> devolve `{campo, motivo}` e **Q-01 = 406**. Nenhuma alternativa abaixo reabre nada disso.
>
> **Base de verificação**: fatos medidos em **2026-10-27** por leitura e grep no repositório
> (`arquivo:linha` em §1); fontes externas verificadas por `curl` com inspeção do texto em §7.

## 1. Fatos verificados nesta pesquisa

| # | Fato | Evidência (`arquivo:linha`) |
|---|---|---|
| F1 | `MetadataFieldType` tem **4** valores: `TEXT`, `NUMBER`, `DATE`, `ENUM` | `backend/metadata/api/src/main/java/br/com/fusionlf/ecm/metadata/api/domain/MetadataFieldType.java:3-8` |
| F2 | `metadata_definition` = `id, document_type_id, field_key, label, field_type, is_required, options, created_at, updated_at`; **não tem `company_id`** | `backend/metadata/dbupdate/src/main/resources/db/migration/metadata/V20260910002__create_metadata.sql:28-39` |
| F3 | O tipo é **pinado por `CHECK`** com os 4 literais ⇒ incluir `BOOLEAN` **exige DDL** de qualquer caminho | `V20260910002__create_metadata.sql:33` |
| F4 | `document_type` é a raiz do isolamento: `company_id NOT NULL REFERENCES company(id)` + `UNIQUE (company_id, code)` + índice | `V20260910002__create_metadata.sql:10,18,21` |
| F5 | **Não existe ordem de campo**: `findByType` ordena por `d.key ASC` | `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/repository/MetadataDefinitionRepository.java:20-24` |
| F6 | `removeField` faz **DELETE físico** da linha (sem tombstone); `deleteByType` faz DELETE em massa | `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/service/DocumentTypeServiceImpl.java:269-278` e `:277` |
| F7 | O bloqueio "tipo em uso" **não tem efeito em produção**: o único bean de `DocumentTypeUsageProvider` devolve `0` | `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/service/NoopDocumentTypeUsageProvider.java:12-13`; chamada em `DocumentTypeServiceImpl.java:216` |
| F8 | Validação de valor **não existe**: o validador só confere (a) JSON bem formado e (b) presença de chave obrigatória | `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/adapter/MetadataDocumentTypeValidator.java:43-49` |
| F9 | São **3** chamadas de validação no write, em **2** serviços: upload (`:168`), nova versão (`:115`) e **versão só-metadado** (`:170`) | `DocumentServiceImpl.java:168`; `DocumentVersionServiceImpl.java:115,170` |
| F10 | Erro de metadado é **422** hoje | `backend/document/api/src/main/java/br/com/fusionlf/ecm/document/api/exception/MetadataInvalidException.java:14` |
| F11 | `metadata_json` é `JSONB NOT NULL DEFAULT '{}'` em `document_versions`; a tabela **não tem `company_id`**; índices só em `document_id` e `created_at` | `backend/document/dbupdate/src/main/resources/db/migration/document/V20260910003__create_document.sql:49-65` |
| F12 | `documents` tem `company_id NOT NULL`, `document_type_id` **nullable** (`ON DELETE RESTRICT`) e `current_version_id` com FK **deferível**; **não há índice em `current_version_id`** | `V20260910003__create_document.sql:27-28,33,68-71`; `grep -c idx_documents_current_version *.sql` ⇒ **0** |
| F13 | `metadata_json` é mapeado como `String` + `@JdbcTypeCode(SqlTypes.JSON)` — JPQL não tem operador JSONB | `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/entity/DocumentVersionEntity.java:38-40` |
| F14 | `DocumentFilter` tem só `q`, `status`, `documentTypeId` | `backend/document/api/src/main/java/br/com/fusionlf/ecm/document/api/domain/DocumentFilter.java:7-9` |
| F15 | O filtro de documentos roda em **janelas** sobre JPQL (`scanProjected`, `CompanyDocumentWindow`), com predicado só em `documents` | `DocumentServiceImpl.java:238-265,794`; `DocumentRepository.java:50-63` |
| F16 | **Nenhuma** query toca `metadataJson` hoje (`grep metadataJson` nos repositórios de document ⇒ **0**) | `grep -rn metadataJson document/impl/.../repository/ \| wc -l` ⇒ `0` |
| F17 | GIN em JSONB já é padrão da casa — mas só em `company` | `backend/company/dbupdate/.../V20260903001__create_company.sql:39-40`; `grep -rn "USING GIN" *.sql` ⇒ **2**, ambas ali |
| F18 | Query nativa parametrizada já é padrão da casa (**50** ocorrências em `src/main`) | `FolderRepository.java:304-314` (CTE recursiva com `setParameter`) |
| F19 | O IT de tipo é **mock-only** (`@MockitoBean DocumentTypeService`), e `it/metadata/` tem **1** arquivo; `MetadataControllerIT` **não existe** | `bootstrap/src/test/java/.../it/metadata/DocumentTypeControllerIT.java:46`; `find bootstrap/src/test -path '*it/metadata*' -name '*.java' \| wc -l` ⇒ `1`; `find . -name MetadataControllerIT.java \| wc -l` ⇒ `0` |
| F20 | O contrato UI×API diverge: o front envia `schema.fields` e lê `schema.fields`; o back devolve `fields` e aceita só `code/name/description` | `frontend/src/modules/types/components/TypeFormModal.vue:123`; `frontend/src/modules/documents/components/DocumentFormModal.vue:50`; `metadata/web/internal/.../dto/DocumentTypeResponseDTO.java:23` |
| F21 | `SchemaAlignmentTest` compara **coluna de entidade × coluna de migration** (estático, sem banco) e fixa `metadata_definition(field_key, field_type, is_required)` | `bootstrap/src/test/java/.../schema/SchemaAlignmentTest.java:98-99,137-152` |
| F22 | Não existe nada de `schema_version`, `parent_type_id`, `ordinal`, `searchable` ou `deprecated_at` no domínio | `grep -rni 'schema_version\|parent_type_id\|ordinal\|searchable\|deprecated_at' metadata/ \| wc -l` ⇒ `0` |
| F23 | `updateField` não existe (nem no serviço, nem na rota) | `DocumentTypeService.java:27,29`; `grep -rn updateField backend --include='*.java' \| wc -l` ⇒ `0` |

**Fatos com precisão corrigida contra o briefing (2):**

- **CP-1 — "dois caminhos chamam o validador" são três chamadas.** O PRD §3 fato 5 cita duas
  linhas (`DocumentServiceImpl.java:168`, `DocumentVersionServiceImpl.java:115`); há uma terceira
  em `createMetadataOnlyVersion` (`:170`). A **prosa** do PRD §6 já descreve os três caminhos
  ("inclusive versão só-metadado"), então não há contradição de escopo — só de contagem. O ADR
  deve tratar **três** pontos de chamada, não dois.
- **CP-2 — a onda 7 é *schema-per-tenant*, não RLS.** O briefing pede o custo "sob RLS futura
  (onda 7, schema-per-tenant)". Medido: **C-21 = "Schema-per-tenant (seleção de schema, mesmo
  PostgreSQL)"** (`.spec/prd/atlas-ecm-beta/PRD.md:372`). RLS **não está no roadmap**. Isso muda
  a análise de A5/C3: sob schema-per-tenant a fronteira é o *schema* (o join por FK continua
  intra-schema); RLS só entraria por decisão nova, e é aí que a coluna `company_id` passaria a
  valer. As duas coisas são analisadas separadamente abaixo.

## 2. ADR (a) — modelos de campo e validação

### A1 — Como o schema do tipo descreve um campo rico

**Alternativa A1-i — colunas dedicadas em `metadata_definition`.**
Acrescentar as colunas do campo rico à própria linha (`is_multi`, `ordinal`, `group_key`,
`searchable`, `deprecated_at`, `lookup_type_id`, `value_rules`), estendendo o `CHECK` de
`field_type` (F3).

- **Fonte**: https://www.postgresql.org/docs/current/datatype-json.html — §8.14.4 documenta que
  o índice/consulta sobre JSONB funciona sobre **valores** e não sobre "campos" com semântica
  própria; §8.14.1 mostra que `jsonb` **não preserva a ordem das chaves** ("does not preserve the
  order of object keys"), o que já obriga a ordem do formulário a viver fora do JSONB. Fonte
  interna: `SchemaAlignmentTest` compara coluna×migration (F21) — é o gate que existe para pegar
  drift, e ele **é cego** para chaves dentro de JSONB.
- **Trade-off**: **ganha** — cada atributo do schema tem invariante de DDL (`NOT NULL DEFAULT
  false`, `CHECK`, `UNIQUE`), entra no gate F21 sem código novo, é predicável e ordenável em SQL
  (`ORDER BY ordinal`), e o custo por atributo novo é `ALTER TABLE ... ADD COLUMN` nullable, que
  não exige backfill. **perde** — cada atributo novo é 1 migration + 1 campo de entidade; e o
  `CHECK` de `field_type` precisa ser recriado (migração que já é obrigatória só por causa de
  BOOLEAN, F3).

**Alternativa A1-ii — `definition_json` JSONB na linha.**
Uma coluna JSONB guarda todo o campo rico (tipo, regras, ordem, grupo, flag) e as colunas atuais
viram "promovidas" por compatibilidade.

- **Fonte**: https://json-schema.org/draft/2020-12/json-schema-core — §8.1.1 define o
  vocabulário padrão (`$schema` como identificador de dialeto/meta-schema), o que sustenta a
  forma "schema como documento" e a evolução sem DDL. Fonte interna: F21 (o gate não enxerga
  chave de JSONB) e F3 (o enum já está pinado em DDL — o ganho "zero DDL" não se realiza).
- **Trade-off**: **ganha** — evoluir o schema não custa migration; é a forma natural se o
  schema for **entregue como documento** para a UI (que já consome um array `fields`, F20).
  **perde** — as invariantes de banco que dependem de **coluna** (`ordinal >= 0`, `searchable
  NOT NULL DEFAULT false`, o `CHECK` do tipo) desaparecem; sobrevive só a
  `UNIQUE (document_type_id, field_key)`, que é da linha e não do documento JSON; some do gate
  F21, e a consulta do formulário passa a exigir parse no app; pior: **ordenação e agrupamento**
  (`ORDER BY ordinal`) viram ordenação em memória, contra o padrão do repositório (F5).

**Alternativa A1-iii — tabela filha para multi-valor/opções.**
`metadata_definition_option(definition_id, value, label, ordinal)` (e/ou
`metadata_definition_constraint`) normaliza opções e regras em linhas.

- **Fonte**: https://www.postgresql.org/docs/current/ddl-constraints.html — a seção de foreign
  keys descreve `ON DELETE CASCADE`/`RESTRICT` como o mecanismo de integridade entre tabelas,
  que é exatamente o que falta hoje em `options TEXT` (F2).
- **Trade-off**: **ganha** — integridade referencial e ordem por opção com `ORDER BY`, e um
  lugar único se as opções de ENUM virarem entidade (rótulo + valor). **perde** — `options` é
  `TEXT` **opaco** hoje: nenhum código o parseia (só valida "não pode ser vazio em ENUM",
  `MetadataSchemaValidator.java:46-51`), logo o backfill de formato é **desconhecido** e a
  migração vira adivinhação; +1 tabela, +1 join, +1 entrada no gate F21 — e nada disso é exigido
  por RF-01..RF-05.

- **Recomendação (A1)**: **A1-i com uma exceção** — colunas dedicadas para o que é predicado,
  ordem ou invariante (`field_type` estendido com `BOOLEAN`, `is_multi`, `ordinal`, `group_key`,
  `searchable`, `deprecated_at`, `lookup_type_id`) e **uma** coluna JSONB (`value_rules`) para o
  payload dependente de tipo (`default`, `regex`, `min`, `max`), porque esses quatro são lidos
  **sempre juntos** pelo validador, nunca são predicado de query, e `min`/`max` não têm um único
  tipo SQL (número, data, booleano). A1-ii fica reservada ao **contrato de saída** (`schema.fields`
  na resposta), que é onde ela é boa; A1-iii só ganha razão se as opções de ENUM virarem entidade
  — declarado como fora desta onda.

### A2 — Onde a validação de metadado acontece

**Alternativa A2-i — só na aplicação (Bean Validation no schema + validador de valor dedicado).**
`MetadataSchemaValidator` (já existe) valida a **definição**; um validador novo valida o **valor**
nos 3 pontos de escrita (F9) e devolve a lista `{campo, motivo}`.

- **Fonte**: https://www.postgresql.org/docs/current/ddl-constraints.html — "PostgreSQL assumes
  that CHECK constraints' conditions are immutable" e a nota de que a restrição "would not be
  checked … do not reference other table data"; o documento indica explicitamente **trigger**
  como o caminho quando a checagem depende de outras linhas. Isto é decisivo: a regra do
  metadado é **por tipo**, isto é, vive em **outra linha** (`metadata_definition`), então `CHECK`
  **não consegue** expressá-la sem trigger.
- **Trade-off**: **ganha** — a regra é dado, e o dado está na aplicação; a mensagem por campo é
  natural; um único caminho de erro (406) para os três pontos de escrita; nada muda no
  provisionamento (Testcontainers `postgres:16-alpine`, `AbstractIT.java:47-48`). **perde** —
  um `INSERT` fora da aplicação (script, migração, integração futura) grava valor inválido; a
  única defesa é invariante genérica de banco.

**Alternativa A2-ii — aplicação + `CHECK`/trigger no banco.**
`CHECK` para as invariantes genéricas (o JSON é objeto, não é `null`) e **trigger** para a regra
por tipo (lendo `metadata_definition`).

- **Fonte**: as mesmas passagens de `ddl-constraints.html` (a nota de imutabilidade e a receita
  do trigger); e https://www.postgresql.org/docs/current/sql-altertable.html — `ADD
  table_constraint [ NOT VALID ]` existe **só** para foreign-key, CHECK e not-null, pula o scan
  da tabela e "will still be applied against subsequent inserts or updates", o que é exatamente
  a semântica "não retroativa" que o PRD §6 exige.
- **Trade-off**: **ganha** — a regra vale mesmo fora da aplicação; `NOT VALID` casa
  literalmente com "versão antiga não é revalidada". **perde** — a lógica passa a existir em
  **dois** lugares (Java e PL/pgSQL), com o risco clássico de divergirem; trigger é invisível ao
  `SchemaAlignmentTest` e exige IT de banco próprio; e o erro do banco é **um por linha**, não
  uma lista por campo — a resposta 406 continuaria sendo montada na aplicação, então o trigger
  **não substitui** o validador, só duplica.

**Alternativa A2-iii — extensão `pg_jsonschema` (JSON Schema validado no banco).**
`CHECK (jsonb_matches_schema(...))` com o schema como argumento, ou trigger chamando a função.

- **Fonte**: https://raw.githubusercontent.com/supabase/pg_jsonschema/master/README.md —
  verificado: expõe `jsonb_matches_schema(schema json, instance jsonb) returns bool` e
  `jsonschema_validation_errors(...) returns text[]`, aceita schema pré-compilado
  (`jsonb_matches_compiled_schema`), é "a (very) thin wrapper around the jsonschema rust crate"
  e **exige `pgrx`** (`cargo pgrx run`) para instalar.
- **Trade-off**: **ganha** — validação declarativa no padrão JSON Schema, com cache de schema
  compilado por callsite. **perde** — é **extensão nativa** que a imagem `postgres:16-alpine`
  (F: `AbstractIT.java:47-48`) **não** traz: passa a ser dependência de provisionamento do CI
  **e** do on-premise (C-07); o `CHECK` do exemplo oficial usa o schema como **literal** —
  imutável (mesma nota de `ddl-constraints`), logo o schema por tipo continua exigindo trigger;
  e a lista de erros por campo (`text[]` de uma função) não é o contrato `{campo, motivo}` sem
  tradução. Paga infraestrutura nova para um ganho que A2-i entrega sem instalar nada.

- **Recomendação (A2)**: **A2-i — validação só na aplicação**, com `CHECK` de banco limitado às
  invariantes que **não** dependem de outra linha (formato de `field_key`, `is_multi`/
  `searchable NOT NULL DEFAULT false`, `ordinal >= 0`), porque a regra do metadado é **dado de
  outra linha** e `CHECK` não a alcança — só trigger ou extensão, e ambos duplicam a regra sem
  melhorar o contrato de erro. O ADR deve declarar explicitamente o que fica sem defesa de
  banco (valor gravado por fora da aplicação) e citar `NOT VALID` como o mecanismo caso ele
  escolha A2-ii no futuro.

### A3 — Multi-valor

**Alternativa A3-i — array JSONB sob a chave (`{"TAGS": ["a","b"]}`) + flag `is_multi` na definição.**

- **Fonte**: https://www.postgresql.org/docs/current/datatype-json.html — §8.14.3: "the order of
  array elements is **not** significant when doing a containment match, and duplicate array
  elements are effectively considered only once"; e a exceção "an array may contain a primitive
  value". §8.14.1: `jsonb` "does not keep duplicate object keys. If duplicate keys are specified
  in the input, only the last value is kept".
- **Trade-off**: **ganha** — preserva ordem e duplicatas **no armazenamento** (é um array), é
  indexável pela mesma GIN do resto (`@>`), não cria tabela nova, e a UI recebe lista na ordem
  gravada. **perde** — o filtro por valor usa `@>`, que é **semântica de conjunto** (ordem e
  duplicata ignoradas) e exige shape diferente por cardinalidade: para campo multi o valor é
  `'["a"]'`/`'"a"'` (a exceção do primitivo vale), para campo simples é `'{"K":"a"}'`. O ADR
  precisa congelar **dois** shapes.

**Alternativa A3-ii — chave repetida (`{"TAG":"a","TAG":"b"}`).**

- **Fonte**: a mesma passagem de §8.14.1 — `jsonb` mantém **só o último** valor de chave
  duplicada. (O tipo `json` preserva duplicatas, mas não tem GIN — §8.14: "`jsonb` also supports
  indexing".)
- **Trade-off**: **ganha** — nada. **perde** — é **impossível** com `jsonb`: o segundo valor
  desaparece no parse, então "multi-valor" viraria silenciosamente "último valor". Descartada
  por impossibilidade, não por gosto.

**Alternativa A3-iii — tabela filha (`document_version_metadata_value(version_id, field_key, idx, value)`).**

- **Fonte**: https://www.postgresql.org/docs/current/ddl-constraints.html (FK e `ON DELETE
  CASCADE` como mecanismo de integridade) + https://www.postgresql.org/docs/current/gin.html —
  §65.4.1 explica que GIN indexa "composite values" e devolve posting lists; uma tabela filha
  dispensaria GIN e usaria B-tree por campo.
- **Trade-off**: **ganha** — ordem (`idx`), duplicata e valor tipado por linha; índice B-tree por
  campo é mais barato e mais específico que GIN. **perde** — cria **segunda fonte de verdade**
  para o mesmo dado (o JSONB continua existindo e é imutável por contrato), com risco de drift
  permanente; o PRD §7 proíbe "reescrever, migrar ou revalidar `metadata_json` de versões
  existentes", então a tabela nasceria **vazia** para todo o passado — dois mundos para a mesma
  consulta.

- **Recomendação (A3)**: **A3-i — array JSONB sob a chave, com `is_multi` como *modificador* de
  cardenalidade e não como valor novo de `MetadataFieldType`**, porque "lista de TEXT" é
  ortogonal a TEXT/NUMBER/DATE/ENUM/BOOLEAN e dobrar o enum por cardenalidade explode o `CHECK`
  (F3); A3-ii é impossível em `jsonb` e A3-iii paga uma segunda fonte de verdade que o próprio
  PRD §7 fecha.

### A4 — Lookup entre tipos

**Alternativa A4-i — FK real para `document` (valor) e FK para `document_type` (definição).**
O **valor** continua no JSONB (não há FK em membro de JSONB — ver A4-ii), mas a **definição**
ganha `lookup_type_id UUID REFERENCES document_type(id) ON DELETE RESTRICT`.

- **Fonte**: https://www.postgresql.org/docs/current/ddl-constraints.html — a foreign key é
  declarada **em coluna** e as ações `RESTRICT`/`CASCADE`/`SET NULL` são o que define "o que
  acontece com o alvo apagado"; `RESTRICT` "prevents deletion of a referenced row" e "does not
  allow the check to be deferred".
- **Trade-off**: **ganha** — a referência do **schema** fica íntegra no banco (não se apaga um
  tipo que é alvo de lookup), o isolamento por tenant vem de graça (o tipo alvo é resolvido por
  `findById` escopado, F4 + `DocumentTypeServiceImpl.loadScoped`), e a recusa de tipo de outro
  tenant pode ser 404 anti-oracle sem consulta extra. **perde** — não dá integridade ao **valor**
  (o documento apontado pode ser apagado/soft-deleted depois).

**Alternativa A4-ii — UUID solto no JSONB, sem FK em lugar nenhum.**
Nem o valor nem a definição têm integridade; tudo é validado na aplicação.

- **Fonte**: https://www.postgresql.org/docs/current/datatype-json.html — §8.14.1 (`jsonb`
  armazena JSON, não relações). Fonte interna: F12 (`documents.document_type_id` já usa
  `ON DELETE RESTRICT` — o padrão da casa é FK explícita onde há coluna).
- **Trade-off**: **ganha** — zero DDL; máxima flexibilidade. **perde** — "referência a tipo
  inexistente" só é pega se a aplicação checar (e ela **precisa** checar para o 404 anti-oracle,
  RF-02); e a definição pode apontar para um tipo que não existe mais, o que reabre exatamente
  o problema que F7 expôs (bloqueio de exclusão sem efeito).

**Alternativa A4-iii — referência a outra *definição* de metadado (não a um tipo).**
O lookup aponta para `metadata_definition` de outro tipo e o valor é um valor daquele campo.

- **Fonte**: sem fonte externa — argumento do próprio repositório (F8/F9: o valor validado é o
  de **um documento**, e não existe hoje índice nem unicidade de "valor de campo" para
  referenciar).
- **Trade-off**: **ganha** — permite vocabulário compartilhado entre tipos. **perde** — precisa
  de ciclo permitido entre definições, de unicidade de valor (que não existe) e o valor deixa de
  identificar um documento; resolve um problema que **não** está em RF-02.

- **Recomendação (A4)**: **A4-i** — `lookup_type_id` com FK `ON DELETE RESTRICT` para
  `document_type` **na definição** e o **valor** como UUID solto no JSONB, validado no write
  (existe, é do mesmo tenant, é do tipo declarado, e o ator tem READ no alvo); na leitura, o
  rótulo do alvo só é resolvido se o leitor tiver READ nele — caso contrário devolve o id opaco,
  **nunca** 404 (404 aqui seria oráculo de existência). Alvo soft-deleted (`documents.deleted_at`)
  mantém o valor válido como referência histórica; o ADR deve dizer isso em uma linha.

### A5 — `metadata_definition` sem `company_id` (isolamento derivado)

Estado medido: `metadata_definition` não tem `company_id` (F2); o isolamento é derivado por
`document_type_id → document_type.company_id` (F4), e todo acesso passa por `loadScoped`
(`DocumentTypeServiceImpl.java:288-294`). Precedente: `document_versions` também não tem
`company_id` (F11).

**Alternativa A5-i — manter derivado e provar por IT de join.**
Nenhuma coluna nova; um IT novo prova que (a) criar campo em tipo de outro tenant é 404 e (b)
nenhuma linha cruza tenant pela cadeia de FK.

- **Fonte**: `.agents/rules/security-standard.md` **§3.2 item 1** ("Toda tabela corporativa
  carrega `company_id UUID NOT NULL` com FK e índice") — a régua **pede** a coluna; manter
  derivado é **exceção** e, por §1.3, exceção exige **registro** (quem decidiu, item afetado,
  motivo, mitigação compensatória, data de revisão). Fonte externa:
  https://www.postgresql.org/docs/current/ddl-rowsecurity.html — sem policy, "a default-deny
  policy is used"; a expressão da policy é avaliada "for each row", o que dimensiona o custo da
  alternativa A5-ii sob RLS.
- **Trade-off**: **ganha** — zero DDL, zero redundância, nenhuma obrigação de manter duas
  colunas coerentes; e sob **schema-per-tenant** (C-21, `.spec/prd/atlas-ecm-beta/PRD.md:372`)
  o isolamento fica **mais forte** (a FK é intra-schema, o schema é a fronteira). **perde** —
  fica fora da letra da régua §3.2.1 e a prova é só de aplicação + IT; sob **RLS** (que não está
  no roadmap, CP-2) a policy teria de ser subquery correlacionada em `document_type` por linha.

**Alternativa A5-ii — adicionar `company_id` + índice + constraint composta.**
`company_id UUID NOT NULL` na linha, `UNIQUE (document_type_id, company_id)` e FK composta
`(document_type_id, company_id) → document_type(id, company_id)` (que exige índice único novo em
`document_type`).

- **Fonte**: as mesmas de A5-i (régua §3.2.1 + RLS default-deny/por linha) e
  https://www.postgresql.org/docs/current/ddl-constraints.html (a FK composta exige que o par
  exista como `UNIQUE`/`PRIMARY KEY` do lado referenciado).
- **Trade-off**: **ganha** — conformidade literal com §3.2.1; sob RLS a policy vira
  `company_id = ...` (uma coluna indexável, sem subquery). **perde** — backfill + `NOT NULL` em
  tabela existente, +1 índice, +1 constraint única em `document_type`, e **toda** escrita passa a
  copiar o `company_id` do pai (mais um ponto de divergência); e sob schema-per-tenant o ganho é
  **zero** — a coluna vira redundância que precisa ser mantida coerente.

- **Recomendação (A5)**: **A5-i** — manter derivado, com IT de join novo (`metadata` isolamento
  cross-tenant: 404 no write/leitura) e **exceção registrada no ADR** citando §3.2.1, o
  precedente de `document_versions` e a condição de gatilho ("se RLS entrar, A5-ii deixa de ser
  opcional"). Sob schema-per-tenant (a onda 7 real) a alternativa A5-ii adiciona coluna sem
  ganho de isolamento.

## 3. ADR (b) — versionamento de schema + herança

### B1 — Onde mora a versão do schema

**Alternativa B1-i — `schema_version` em `document_type` + tabela de histórico + ponteiro na versão do documento.**
`schema_version INT NOT NULL DEFAULT 1` no tipo; `document_type_schema_history(document_type_id,
version, snapshot JSONB, created_at, created_by)` append-only; `document_versions.schema_version
INT NULL` gravado no write.

- **Fonte**: https://avro.apache.org/docs/1.12.0/specification/ — seção *Single-object encoding*:
  "the persistence system will contain records that have been written with different schemas. So
  the need arises to know **which schema was used to write** a record to support schema evolution
  correctly", e o wrapper carrega o *fingerprint* do schema do escritor. É o precedente exato de
  "estampar a versão do schema junto ao dado". Complemento:
  https://docs.confluent.io/platform/current/schema-registry/fundamentals/index.html — o registry
  "allocates IDs to each registered schema … monotonically increasing and unique", e o tutorial
  descreve "check compatibility as schemas evolve".
- **Trade-off**: **ganha** — o documento antigo é **explicável** (versão estampada + snapshot do
  schema daquela versão), a UI de um documento antigo é reconstruível sem heurística, e nada em
  `metadata_json` muda (o teste de "0 byte alterado" do PRD §5 continua trivialmente verde).
  **perde** — +1 tabela, +2 colunas (`document_type.schema_version`, `document_versions.
  schema_version`), +escrita do snapshot a cada alteração de schema; e todo leitor novo precisa
  entender que existem **duas** versões no sistema (a do schema e a do documento).

**Alternativa B1-ii — estampar a versão dentro do `metadata_json`.**
`{"_schema": 3, "CAMPOS": {...}}` na própria versão do documento.

- **Fonte**: https://www.postgresql.org/docs/current/datatype-json.html — §8.14.1 (objeto JSONB é
  livre) + F3/F23: `field_key` é validado por `^[A-Z0-9_]{2,80}$` (`FieldKey.java:16`), e
  `_SCHEMA` **casa** esse padrão — ou seja, a chave de controle pode colidir com chave de usuário.
- **Trade-off**: **ganha** — zero DDL, uma leitura só. **perde** — o dado de controle passa a
  viver dentro do payload imutável, todo leitor tem de descontaminar, e a colisão com `field_key`
  de usuário é possível **por construção**; sem a tabela de histórico, o valor "3" não leva a
  nenhum lugar (não há snapshot da versão 3).

**Alternativa B1-iii — só histórico append-only (sem coluna de versão no tipo).**
"Versão corrente" = última linha do histórico; o documento referencia o *id* da linha.

- **Fonte**: https://www.postgresql.org/docs/current/ddl-constraints.html — `NOT NULL`/`UNIQUE`
  como forma de garantir "exatamente uma corrente" (uma coluna `is_current` com índice único
  parcial) — mecanismo disponível em
  https://www.postgresql.org/docs/current/indexes-partial.html (§11.8: índice sobre subconjunto
  definido por predicado, `CREATE UNIQUE INDEX ... WHERE is_current`).
- **Trade-off**: **ganha** — uma fonte só (`document_type.schema_version` deixa de existir).
  **perde** — toda leitura do "schema vigente" vira `ORDER BY version DESC LIMIT 1` (ou índice
  parcial novo), e continua faltando o **ponteiro** na versão do documento — sem ele, o dado
  antigo não é explicável; a alternativa não elimina a necessidade real, só a coluna.

- **Recomendação (B1)**: **B1-i** — `document_type.schema_version` (inteiro, `DEFAULT 1` para não
  ter backfill) + `document_type_schema_history` (snapshot completo, append-only) +
  `document_versions.schema_version INT NULL` (nulo = versão anterior a esta onda, sem
  reescrita); B1-ii é recusada por colidir com o espaço de `field_key` e B1-iii por não entregar
  o ponteiro que o PRD §6 (decisão 2) exige para "explicar o dado antigo".

### B2 — Semântica da herança entre tipos

**Alternativa B2-i — parent único com override por `field_key`.**
`parent_type_id UUID NULL REFERENCES document_type(id) ON DELETE RESTRICT`; schema efetivo =
linhas do filho ∪ ancestrais, com a linha do filho vencendo na mesma chave.

- **Fonte**: https://www.postgresql.org/docs/current/queries-with.html — §7.8.2, cláusula
  `CYCLE id SET is_cycle USING path` em CTE recursiva: é o mecanismo nativo para **detectar
  ciclo** e limitar profundidade (`WHERE sg.depth < :max`) numa única consulta. Fonte interna:
  `UNIQUE (document_type_id, field_key)` já existe (F2) — logo o filho não pode ter duas linhas
  para a mesma chave, e "override" não precisa de constraint nova.
- **Trade-off**: **ganha** — modelo de árvore simples, ciclo recusado com SQL direto, override
  determinístico (chave igual ⇒ filho vence), e a profundidade é um parâmetro de query. **perde**
  — não expressa "dois pais" (mixins); o override é implícito pela igualdade de chave, então o
  contrato precisa **marcar** o campo como sobrescrito na resposta para o PRD §6 ("é explícito").

**Alternativa B2-ii — múltiplos pais (mixins).**
`document_type_parent(document_type_id, parent_type_id)` N:N.

- **Fonte**: https://www.postgresql.org/docs/current/queries-with.html — a mesma seção mostra que
  uma CTE recursiva com aresta N:N devolve **vários caminhos** para o mesmo nó, e que o `CYCLE`
  só reconhece ciclo **por caminho** — logo a "linha canônica" do campo passa a depender da
  ordem de visita.
- **Trade-off**: **ganha** — combina tipos-base (ex.: "Contrato" = "Jurídico" + "Financeiro").
  **perde** — conflito de duas origens para a mesma chave exige regra de precedência (linearização
  tipo C3, ou erro), e o schema efetivo deixa de ser função do tipo — vira função da **ordem**.
  Custo de erro alto e nenhum RF pede isso.

**Alternativa B2-iii — composição por referência.**
O filho não tem campos próprios; referencia o schema do pai integralmente.

- **Fonte**: sem fonte externa — argumento do próprio repositório (F2: a unicidade é por
  `(document_type_id, field_key)`; não há onde guardar "campo do pai sobrescrito aqui" neste
  desenho).
- **Trade-off**: **ganha** — zero ambiguidade. **perde** — **não** permite override, que é
  metade de RF-08; seria "alias de tipo", não herança.

Regras que a recomendação fixa (o ADR congela os números):

- **Profundidade**: ≤ **3** (base corporativa → família → específico), verificada na CTE
  (`depth < :max`) e recusada com 422/406 na escrita do `parent_type_id` quando estourar.
- **Ciclo**: recusado na escrita (checagem da cadeia do pai antes do `UPDATE`) **e** tolerado na
  leitura pela cláusula `CYCLE` (defesa em profundidade — um ciclo gravado não pode derrubar a
  listagem).
- **Campo removido no pai**: o campo sai do schema **efetivo** do filho; a explicação do dado
  antigo vem do **snapshot** de B1, não do tipo vivo.
- **Override que muda o tipo do campo herdado**: **recusado**. Override pode mudar `label`,
  `is_required`, `value_rules`, `ordinal`, `group_key`, `searchable`; **não** pode mudar
  `field_type`, `is_multi` nem `lookup_type_id` — porque isso reinterpretaria valores já gravados
  sob a regra antiga (é a mesma corrupção que o PRD §6 decisão 2 proíbe).

- **Recomendação (B2)**: **B2-i — parent único, profundidade ≤ 3, ciclo recusado, override
  "filho vence pela `field_key`" com marcação explícita na resposta, e override proibido de mudar
  tipo/cardinalidade/lookup**; B2-ii e B2-iii são recusadas por custo de ambiguidade e por não
  entregarem RF-08, respectivamente.

### B3 — Campo removido

**Alternativa B3-i — tombstone (`deprecated_at`).**
`removeField` passa a marcar `deprecated_at`; a linha permanece, some do schema efetivo de
escrita/validação/UI e a chave **não** pode ser recriada (`UNIQUE` existente, F2, mantido).

- **Fonte**: https://www.postgresql.org/docs/current/sql-altertable.html — o `DROP COLUMN` "does
  not physically remove the column … will not immediately reduce the on-disk size" documenta o
  custo real de remover, mas o argumento decisivo é o **reuso de chave**: com tombstone a
  unicidade impede `X` reaparecer com outro tipo. Complemento:
  https://www.postgresql.org/docs/current/datatype-json.html (§8.14.1: o JSONB antigo não muda —
  logo o risco é **reinterpretação**, não reescrita).
- **Trade-off**: **ganha** — o dado antigo fica explicável **sem** depender do histórico; a chave
  nunca é reinterpretada; a remoção é reversível (desmarcar). **perde** — a tabela só cresce; a
  API de remoção muda de semântica (o 204 continua, mas o recurso deixa de sumir) e o filtro
  precisa excluir campo deprecated (forçando `searchable=false` na deprecação).

**Alternativa B3-ii — remoção física + histórico.**
`removeField` continua `DELETE` (F6); a explicação vem do snapshot de B1.

- **Fonte**: https://www.postgresql.org/docs/current/sql-altertable.html — a nota de `NOT VALID`
  ("the existing problems can be corrected at leisure") mostra que "dado antigo permanece"
  é o estado normal, mas **não** protege contra reuso de chave; nenhuma fonte externa protege.
- **Trade-off**: **ganha** — tabela enxuta; `removeField` não muda de semântica. **perde** — a
  chave fica livre: recriar `X` com outro tipo reinterpreta silenciosamente todo valor `X`
  gravado antes — exatamente o "altera em silêncio o significado de `metadata_json`" que o PRD §1
  descreve como a dor a eliminar; e um campo removido **sem** nenhuma alteração de schema
  posterior não tem snapshot que o explique (a linha do histórico só existe quando alguém bump
  a versão).

**Alternativa B3-iii — remoção bloqueada enquanto existir documento do tipo.**

- **Fonte**: sem fonte externa — argumento do próprio repositório; e a medição mostra que o
  padrão já falhou: F7 (o provider de uso devolve `0`) e F12 (`documents.document_type_id ON
  DELETE RESTRICT`) significam que hoje o "bloqueio" não bloqueia — o `DELETE` do tipo iria
  direto para violação de FK, não para o 409.
- **Trade-off**: **ganha** — nada que o produto queira: o admin nunca conseguiria evoluir um tipo
  em uso (todo tipo em produção tem documento). **perde** — exige varredura de
  `document_versions.metadata_json` por chave (sem índice de chave, F11/F16) para responder "há
  documento com este campo?", e **contradiz** a evolução de schema que é o objetivo do PRD §2.

- **Recomendação (B3)**: **B3-i — tombstone com `deprecated_at`, chave não reutilizável e
  `searchable=false` forçado na deprecação**; a deprecação entra no **snapshot** de B1 como parte
  da nova versão de schema, o que satisfaz C-04 ("alterar o schema não corrompe `metadata_json`
  de versões antigas") e RF-07 sem tocar em dado gravado.

## 4. ADR (c) — índice GIN e consumidor

### C1 — Coluna alvo do GIN

**Alternativa C1-i — GIN em `document_versions.metadata_json`, com corte por join.**
`CREATE INDEX ... USING GIN (metadata_json jsonb_path_ops)`; o filtro junta
`documents.current_version_id = document_versions.id` e corta por `documents.company_id`.

- **Fonte**: https://www.postgresql.org/docs/current/gin.html — §65.4.1 ("GIN is designed for …
  composite values … search for element values that appear within the composite items") e
  §65.4.4.1/§65.4.5 (fastupdate/pending list; em bulk, "drop the GIN index and recreate"):
  o custo de escrita é **por inserção de versão**, e versão é append-only — não há `UPDATE` de
  JSONB, então não há churn de índice. Fonte interna: F11 (a coluna existe e já é escrita),
  F12 (`current_version_id` é ponteiro, versão é imutável), F15 (o filtro já é janela sobre
  `documents`).
- **Trade-off**: **ganha** — **zero** denormalização (PRD §7), uma migração só, nenhuma mudança
  no caminho de escrita (o metadado já é gravado lá), e o índice cresce com **versões**, todas
  imutáveis. **perde** — o índice cobre **todas** as versões (não só a corrente), então a
  semântica "versão corrente" passa a ser responsabilidade da **query**; e o predicado de tenant
  vive em **outra** tabela, logo o plano não consegue combinar os dois por bitmap (ver C1-ii).

**Alternativa C1-ii — coluna derivada em `documents` com o metadado da versão corrente.**
`documents.current_metadata_json JSONB`, mantida na mesma transação que move `current_version_id`.

- **Fonte**: https://www.postgresql.org/docs/current/using-explain.html — o exemplo de `BitmapAnd`
  ("If there are separate indexes on several of the columns referenced in WHERE, the planner
  might choose to use an AND … combination") mostra o ganho real: **tenant** e **metadado** na
  mesma relação podem ser combinados por bitmap; o mesmo documento adverte que "this requires
  visiting both indexes, so it's not necessarily a win". Fonte interna: PRD §7 ("Denormalizar
  metadado em `documents` … se o ADR (c) quiser coluna derivada, ele diz o preço") e F12 (não há
  índice em `current_version_id` — a manutenção da coluna derivada exige tocar 3 caminhos de
  escrita).
- **Trade-off**: **ganha** — índice proporcional a **documentos** (não a versões), plano com
  `BitmapAnd` determinístico, e o corte por tenant ao lado do índice. **perde** — segunda cópia
  de dado (risco de drift), manutenção em **3** pontos (criar documento, nova versão, versão
  só-metadado — F9), backfill de todo o histórico, +1 coluna e +1 índice no gate F21, e
  `restore`/`publish` (C-06) passariam a ter de mexer nela. Em janela de **2 dias úteis**
  (C-05 2026-11-17→11-18) isso é inviável.

**Alternativa C1-iii — índice por campo pesquisável.**
Um índice (GIN de expressão ou B-tree) por `field_key` marcada como `searchable`.

- **Fonte**: https://www.postgresql.org/docs/current/datatype-json.html — §8.14.4 recomenda
  índice de expressão para "particular items" (`CREATE INDEX … USING GIN ((jdoc -> 'tags'))`) e
  diz que ele é "likely to be smaller and faster", mas **para uma chave fixa**.
- **Trade-off**: **ganha** — o índice mais específico e barato por campo. **perde** — exige
  **DDL em runtime** a cada campo marcado como pesquisável (o admin cria campo; a aplicação teria
  de criar índice), o que é operação de schema disparada por escrita de usuário — inaceitável em
  multi-tenant e incompatível com `ddl-auto=none` (Flyway). Descartada.

- **Recomendação (C1)**: **C1-i — GIN em `document_versions.metadata_json` com
  `jsonb_path_ops`**, cortando tenant por join em `documents` e "corrente" por
  `documents.current_version_id = document_versions.id`; o preço de C1-ii (backfill + 3 caminhos
  de escrita + drift) não cabe em 2 dias e o PRD §7 só o admite com preço declarado. **Gatilho
  declarado de revisão**: se `MetadataIndexPlanIT` não conseguir o plano com GIN por causa da
  seletividade do tenant, ou se a contagem de versões por documento tornar o índice grande
  demais, o ADR (c) reabre C1-ii com o `BitmapAnd` como justificativa medida.

### C2 — `jsonb_ops` × `jsonb_path_ops`

- **`chave=valor`** (o filtro de RF-10) se expressa por **containment** `@>`
  (`{"K": "v"}`), que **as duas** classes suportam. A documentação diz textualmente: "the
  `jsonb_path_ops` operator class supports only queries with the `@>`, `@?` and `@@` operators",
  e "A `jsonb_path_ops` index is usually much smaller than a `jsonb_ops` index over the same
  data, and the specificity of searches is better" — porque `jsonb_ops` "creates independent
  index items for each key and value", enquanto `jsonb_path_ops` "creates index items only for
  each value".
  — https://www.postgresql.org/docs/current/datatype-json.html (§8.14.4). A Tabela 65.3 de
  https://www.postgresql.org/docs/current/gin.html confirma o conjunto: `jsonb_ops` indexa
  `@>`, `@?`, `@@`, `?`, `?|`, `?&`; `jsonb_path_ops`, só `@>`, `@?`, `@@`.
- **Existência de chave** (`?`, `?|`, `?&` — "Does the text string exist as a top-level key or
  array element within the JSON value?") **só** `jsonb_ops`: `jsonb_path_ops` não indexa chaves.
  Limitação adicional citada: "`jsonb_path_ops` … produces no index entries for JSON structures
  not containing any values, such as `{"a": {}}`. If a search for documents containing such a
  structure is requested, it will require a full-index scan".
  — https://www.postgresql.org/docs/current/datatype-json.html (§8.14.3 para os operadores,
  §8.14.4 para a limitação).
- **Trade-off**: **`jsonb_ops`** ganha `?`/`?|`/`?&` e perde tamanho/especificidade; **`jsonb_
  path_ops`** ganha tamanho e especificidade e perde existência de chave e estruturas vazias.
- **Recomendação (C2)**: **`jsonb_path_ops`** — o único predicado do produto é `chave=valor`
  (RF-10/RF-11), e "campo não pesquisável não entra no filtro" é decidido pela **allowlist de
  campos do tipo** na aplicação, **não** por operador de existência; se existência de chave for
  necessária algum dia, isso é índice de expressão (C2 na fonte §8.14.4), não troca de classe.

### C3 — Corte por tenant sem `company_id` na coluna indexada

**Alternativa C3-i — join obrigatório com `documents`/`document_type`.**
O filtro sempre parte de `documents.company_id = :c AND deleted_at IS NULL`, e o metadado entra
pela versão corrente.

- **Fonte**: `.agents/rules/security-standard.md` §3.2 itens 1–4 (todo recurso corporativo
  filtrado por `company_id`; 404 anti-oracle; ausência de escopo é recusa). Fonte externa:
  https://www.postgresql.org/docs/current/using-explain.html (o plano mostra o índice escolhido —
  é a prova que `MetadataIndexPlanIT` precisa).
- **Trade-off**: **ganha** — uma única fonte de verdade para o tenant (F4/F12), nenhuma coluna
  redundante, e o "não vaza" é provado por IT de isolamento que já existe em espírito
  (`TenantIsolationACLIT` etc.). **perde** — o predicado de tenant não está na mesma relação do
  índice ⇒ sem `BitmapAnd`; o plano depende da seletividade (pode virar GIN→join ou join→GIN).

**Alternativa C3-ii — duplicar `company_id` na linha indexada (`document_versions`).**
Coluna nova + backfill + FK composta `(document_id, company_id) → documents(id, company_id)`
(exige `UNIQUE (id, company_id)` em `documents`).

- **Fonte**: https://www.postgresql.org/docs/current/ddl-constraints.html — FK composta exige que
  o par seja `UNIQUE`/`PRIMARY KEY` do lado referenciado; e
  https://www.postgresql.org/docs/current/indexes-partial.html — índice parcial só ajuda se o
  predicado for **constante** na definição ("the subset is defined by a conditional expression"),
  o que não permite "um índice por tenant" sem multiplicar índices.
- **Trade-off**: **ganha** — tenant e metadado na **mesma** relação (BitmapAnd), e sob RLS a
  policy vira coluna local. **perde** — backfill de todas as versões, +1 coluna em tabela grande,
  +1 índice único em `documents`, e a obrigação de manter coerência em toda escrita; sem
  `btree_gin` (extensão), um GIN composto `(company_id, metadata_json)` **não** existe — o núcleo
  só traz classes GIN para tipos compostos (`array_ops`, `jsonb_ops`, `jsonb_path_ops`,
  `tsvector_ops`); coluna escalar em GIN vem de módulo opcional
  (https://www.postgresql.org/docs/current/gin.html, §65.4.2/Table 65.3) — a coluna sozinha não
  entrega o ganho prometido.

**Alternativa C3-iii — confiar no `search_path` (onda 7).**
Nenhum predicado de tenant; a fronteira seria o schema selecionado.

- **Fonte**: https://www.postgresql.org/docs/current/ddl-schemas.html — §5.10.3: "adding a schema
  to `search_path` effectively trusts all users having CREATE privilege on that schema"; e "If
  no match in the search path, an error is reported" — isto é, `search_path` **não** é um
  predicado de segurança, é resolução de nome. Fonte interna: CP-2 (hoje há **um** schema;
  `company_id` é o único corte real).
- **Trade-off**: **ganha** — nada hoje. **perde** — hoje não existe schema por tenant, então
  "confiar no search_path" equivale a **não cortar nada**; e mesmo depois de C-21 a boa prática é
  manter `company_id` como defesa em profundidade (é o que o roadmap já exige em
  `SchemaIsolationIT`: "`company_id` permanece como defesa em profundidade — teste prova o
  **duplo** corte", `.spec/prd/atlas-ecm-beta/PRD.md:416`). Descartada.

- **Recomendação (C3)**: **C3-i — join obrigatório, `company_id` nunca duplicado nesta onda e
  `search_path` nunca tratado como fronteira**; o IT do plano deve afirmar **dois** nomes de
  índice (o GIN e um índice de tenant) e o caso negativo (campo não pesquisável recusado antes
  da query).

### C4 / Q-03 — O consumidor do índice não existe

Estado medido: `DocumentFilter` tem `q/status/documentTypeId` (F14); o filtro roda em janelas
JPQL sobre `documents` (F15); **nenhuma** query toca `metadata_json` (F16); JPQL não tem `@>`
(F13) ⇒ o filtro por metadado **exige** query nativa (padrão já existente, F18). C-05 está
datado **2026-11-17 → 11-18** (2 dias úteis, risco **ALTA**).

**Alternativa C4-i — filtro mínimo `chave=valor` nesta onda.**
`documentTypeId` (obrigatório no filtro de metadado) + `field` + `value`; recusa quando o campo
não é `searchable` no tipo.

- **Fonte**: https://www.postgresql.org/docs/current/datatype-json.html — §8.14.3/§8.14.4: o
  shape do predicado muda por cardinalidade (objeto × array, ver A3-i), o que fixa o contrato.
  https://www.postgresql.org/docs/current/using-explain.html — é o documento que define a prova
  exigida por RF-10 (plano contém o índice).
- **Trade-off**: **ganha** — o índice passa a ter consumidor **real**, RF-10/RF-11 ficam
  testáveis ponta a ponta, e a allowlist de `searchable` é o próprio tipo (uma consulta escopada,
  F4). **perde** — C-05 deixa de ser "migração + IT de plano" e passa a incluir DTO + validação +
  query nativa + integração com a **projeção em janelas** (F15) + 2 ITs; em 2 dias isso é
  apertado, e a alternativa que reduz escopo (só `documentTypeId` obrigatório) ainda deixa
  trabalho.

**Alternativa C4-ii — adiar C-05 até C-13 (busca full-text, onda 3).**
Não entregar índice nesta onda; o índice nasce com o motor de busca.

- **Fonte**: `.spec/prd/atlas-ecm-beta/PRD.md:399-400` (os critérios de C-04/C-05 exigem IT de
  plano) e `:364` (C-13 é onda 3, 2027-02-04). Fonte interna: PRD §2 (o objetivo aprovado inclui
  "todo documento passa a ser **localizável por campo pesquisável**").
- **Trade-off**: **ganha** — tira o risco ALTA da onda 1 e concentra índice+busca num só
  desenho. **perde** — **contradiz o resultado de produto aprovado** (PRD §2/§6, C-05) e empurra
  para 2027 algo que o §16 aprovou para novembro/2026; além disso C-13 é XL e não é onde se quer
  a primeira prova de GIN.

**Alternativa C4-iii — emendar o critério de C-05.**
"Existe índice" provado por IT de repositório que roda a query exata, **sem** endpoint de
filtro.

- **Fonte**: https://www.postgresql.org/docs/current/using-explain.html — o plano é observável a
  partir de qualquer query, inclusive nativa de repositório; não exige contrato HTTP.
- **Trade-off**: **ganha** — cabe na janela e prova o que C-05 literalmente promete ("afirma uso
  do índice via `EXPLAIN`"). **perde** — RF-10/RF-11 do PRD falam de **filtro**, e o PRD §5 exige
  "campo não pesquisável **fora do filtro**"; sem endpoint, a prova vira tautologia de teste
  (a query de teste não é a query de produção), e Q-03 continuaria aberta — emendada, não
  resolvida.

- **Recomendação (C4/Q-03)**: **C4-i — filtro mínimo `chave=valor` dentro de C-05**, com o
  contrato `documentTypeId` **obrigatório** + `field` + `value` (o tipo é quem define a allowlist
  de `searchable`), implementado como query nativa parametrizada no caminho de janelas existente
  (F15/F18); e **declarar ao dono do roadmap** que C-05, com consumidor, é maior que 2 dias
  úteis — a alternativa C4-iii é a única que cabe na data, mas entrega um critério que não prova
  o produto, e C4-ii contraria o §16. O RESEARCH **não** altera datas (PRD §7): o custo é
  registrado, a decisão é do dono do roadmap.

### Q-02 — O critério de C-04 cita um IT que não existe

Medido: `MetadataControllerIT` não existe (**0** arquivos); o equivalente `DocumentTypeControllerIT`
é **mock-only** (`@MockitoBean`, F19) e o repositório tem **1** arquivo em `it/metadata/`.
**Sem fonte externa** — a pergunta é sobre o repositório (critério do roadmap × arquivo
existente); o argumento é interno: F19 e `.agents/rules/backend-integration-tests.md`.

**Alternativa Q-02-i — reescrever o IT existente para bater em banco real.**
Trocar `@MockitoBean DocumentTypeService` por HTTP + PostgreSQL real (Testcontainers), mantendo a
classe e os ~18 cenários.

- **Fonte**: `.agents/rules/backend-integration-tests.md` — todo REST controller DEVE ter `*IT`
  com banco real, MockMvc, `DatabaseCleaner.reset()` e proibição de `@WebMvcTest`; o PRD RF-12 já
  exige que o IT "passe a exercitar o contrato real (não mock-only)".
- **Trade-off**: **ganha** — elimina exatamente o defeito que o PRD R4 nomeia; um IT, um
  controlador, sem duplicação; e o contrato UI×API (F20) passa a ser testado no payload real.
  **perde** — fixture nova (tenant + admin + token + tipo + ACL), ~18 cenários reescritos, e os
  casos que hoje são "409 do serviço mockado" viram "409 do serviço real" (ou 500 se o mock
  escondia bug — F7 é justamente um bloqueio que não bloqueia). Custo ~1–1,5u, dentro de C-04 (M).

**Alternativa Q-02-ii — emendar o critério do roadmap.**
Trocar o nome no critério de C-04 (não a exigência).

- **Fonte**: `.spec/prd/atlas-ecm-beta/PRD.md:399` (texto do critério) — emenda de **critério** é
  decisão do dono do roadmap, como já ocorreu em Q-01/§16.
- **Trade-off**: **ganha** — custo ~zero. **perde** — sozinha, **não** resolve: o IT continuaria
  mock-only, e RF-12 (que exige contrato real) ficaria sem prova; a emenda só corrige a **citação**.

**Alternativa Q-02-iii — criar `MetadataControllerIT` novo (banco real) e manter o mock.**
Dois ITs para o mesmo controlador.

- **Fonte**: idem Q-02-i (regra de IT por controller) + F19 (hoje há **1** arquivo).
- **Trade-off**: **ganha** — nenhuma emenda de critério; o nome do critério passa a existir.
  **perde** — cobertura duplicada e divergente (o mock continua verde enquanto o real quebra, que
  é o pior dos dois mundos); mais arquivos para manter.

- **Recomendação (Q-02)**: **Q-02-i — reescrever `DocumentTypeControllerIT` para banco real**,
  com a **citação** do critério corrigida por emenda de uma cláusula (não de escopo); Q-02-iii é
  recusada porque duplica cobertura e perpetua o mock, e Q-02-ii sozinha deixa RF-12 sem prova.

## 5. Fontes

Verificadas por `curl` em 2026-10-27, com leitura do trecho citado (não só o status).

| URL | Verificada por fetch (o que foi lido) | Sustenta o claim? |
|---|---|---|
| https://www.postgresql.org/docs/current/datatype-json.html | §8.14.1 (`json` × `jsonb`; "does not preserve the order of object keys", "does not keep duplicate object keys"); §8.14.3 (containment/existência, ordem de array "not significant", duplicatas "considered only once", exceção do primitivo); §8.14.4 (`jsonb_ops` × `jsonb_path_ops`, itens por chave × por valor, "no index entries for JSON structures not containing any values", índice de expressão) | **sim** — sustenta A1, A3, A4, C2, C4 |
| https://www.postgresql.org/docs/current/gin.html | §65.4.1 (GIN para valores compostos, posting lists); §65.4.2/Table 65.3 (classes embutidas: `array_ops`, `jsonb_ops`, `jsonb_path_ops`, `tsvector_ops`; `jsonb_path_ops` só indexa `@>`,`@?`,`@@`); §65.4.4.1 (fastupdate/pending list); §65.4.5 ("drop the GIN index and recreate" em bulk) | **sim** — sustenta A3-iii, C1-i, C2, C3-ii |
| https://www.postgresql.org/docs/current/ddl-constraints.html | CHECK: "assumes that CHECK constraints' conditions are immutable", não referenciar dados de outra tabela, "a custom trigger can be used"; FK: `RESTRICT` "prevents deletion of a referenced row", `CASCADE`, `SET NULL` | **sim** — sustenta A2-i/ii, A4, A5-ii, B1-iii, C3-ii |
| https://www.postgresql.org/docs/current/sql-altertable.html | `ADD table_constraint [ NOT VALID ]` "currently only allowed for foreign-key, CHECK, and not-null"; scan pulado; "will still be applied against subsequent inserts or updates"; `VALIDATE CONSTRAINT`; `DROP COLUMN` não reclaima espaço | **sim** — sustenta A2-ii, B3-i/ii |
| https://www.postgresql.org/docs/current/queries-with.html | §7.8.2: `CYCLE id SET is_cycle USING path`, reescrita interna, exemplo de profundidade | **sim** — sustenta B2-i/ii |
| https://www.postgresql.org/docs/current/ddl-rowsecurity.html | sem policy ⇒ "a default-deny policy is used"; expressão "evaluated for each row"; exceção de funções `leakproof` | **sim** — sustenta A5 (custo sob RLS) |
| https://www.postgresql.org/docs/current/ddl-schemas.html | §5.10.3: primeiro schema do `search_path` é o corrente; "adding a schema to `search_path` effectively trusts all users having CREATE privilege on that schema" | **sim** — sustenta C3-iii |
| https://www.postgresql.org/docs/current/indexes-partial.html | §11.8: índice sobre subconjunto definido por predicado; query fora do predicado não usa | **sim** — sustenta B1-iii, C3-ii |
| https://www.postgresql.org/docs/current/using-explain.html | exemplo de `BitmapAnd` com dois índices e a ressalva "not necessarily a win"; custos estimados dependem de estatística ("random samples") e da plataforma | **sim** — sustenta C1-ii, C3-i, C4-i/iii |
| https://raw.githubusercontent.com/supabase/pg_jsonschema/master/README.md | `jsonb_matches_schema(schema json, instance jsonb) returns bool`; `jsonschema_validation_errors(...) returns text[]`; schema compilado por callsite; "thin wrapper around the jsonschema rust crate"; "Requires: pgrx", `cargo pgrx run` | **sim** — sustenta A2-iii |
| https://avro.apache.org/docs/1.12.0/specification/ | *Single-object encoding*: "the need arises to know which schema was used to write a record to support schema evolution correctly"; wrapper com "8-byte little-endian CRC-64-AVRO fingerprint of the object's schema" | **sim** — sustenta B1-i |
| https://docs.confluent.io/platform/current/schema-registry/fundamentals/index.html | IDs de schema "monotonically increasing and unique"; "check compatibility as schemas evolve" | **sim** — sustenta B1-i (precedente de registry + versão) |
| https://json-schema.org/draft/2020-12/json-schema-core | §8.1.1: `$schema` é identificador de **dialeto** e identificador de recurso que é ele mesmo um schema; `$id` (§8.2.1) | **sim** — sustenta A1-ii (schema como documento) |

**Fontes descartadas:**

- `https://supabase.github.io/pg_jsonschema/` — **404** ("Site not found"). Descartada; o README
  do repositório foi usado no lugar (mesmo conteúdo, verificado).
- `https://raw.githubusercontent.com/supabase/pg_jsonschema/main/README.md` — **404**: o branch
  real é `master`. Trocada pela URL `master` (200, conteúdo lido) — registrado para não repetir.
- **Sobre JSON Schema como *motor* de validação no banco**: a página oficial da extensão não
  existe (404 acima) e não há fonte que sustente "instalar sem custo de provisionamento"; a
  recomendação A2-i é, portanto, **sem fonte externa para o "não usar"** — o argumento é o
  próprio repositório (`AbstractIT.java:47-48`, `postgres:16-alpine`) + o README da extensão.

## 6. O que fica aberto para os ADRs

Itens que este RESEARCH **não** decide (nem deveria):

1. **ADR (a)** — nome/tipo exato de cada coluna nova (`ordinal` nullable × `NOT NULL` com
   backfill determinístico por `field_key`), o conteúdo de `value_rules`, o shape do erro
   `{campo, motivo}` (nomes de campo JSON), e se `searchable` pode ser ligado retroativamente
   em tipo com documentos (bloquear × avisar × permitir).
2. **ADR (a)** — se `BOOLEAN` entra como valor de `MetadataFieldType` **e** se `LOOKUP` entra como
   tipo ou como flag (`lookup_type_id != null`). O RESEARCH recomenda flag para lookup (A4-i) e
   valor de enum para BOOLEAN; a decisão é do ADR.
3. **ADR (b)** — o número da profundidade (recomendado ≤ 3), o formato do snapshot de
   `document_type_schema_history` (JSONB com o array de definições congeladas) e a política de
   leitura de versão antiga quando o snapshot não existir (documento anterior à onda).
4. **ADR (b)** — se o override de campo herdado exige coluna (`override_of`) ou se "chave igual
   no filho" basta com marcação na resposta (recomendado: sem coluna).
5. **ADR (c)** — o **shape** do filtro por cardinalidade (`{"K":"v"}` × `'["v"]'`), o status de
   recusa para campo não pesquisável e o volume do fixture do `MetadataIndexPlanIT` (R3 do PRD:
   "tabela pequena ⇒ plano é loteria").
6. **ADR (c)** — se `idx_documents_current_version_id` entra junto (hoje **não existe**, F12) —
   o teste de plano decide, mas a migração precisa prever.
7. **Todos** — registro formal da exceção de §3.2.1 em A5-i (quem, item, motivo, mitigação, data
   de revisão), conforme `.agents/rules/security-standard.md` §1.3.

## 7. Recomendação final

| ADR | Pergunta | Recomendação em uma frase |
|---|---|---|
| a | A1 | Colunas dedicadas para predicado/ordem/invariante + **uma** JSONB (`value_rules`) para o payload dependente de tipo; sem `definition_json` total e sem tabela filha nesta onda. |
| a | A2 | Validação **só na aplicação** (3 pontos de escrita, erro por campo), `CHECK` limitado ao que não depende de outra linha; sem `pg_jsonschema` e sem trigger. |
| a | A3 | Array JSONB sob a chave + `is_multi` como modificador de cardenalidade (nunca chave repetida, nunca tabela filha). |
| a | A4 | FK `lookup_type_id → document_type` na **definição** + UUID solto no JSONB para o **valor**, validado no write e resolvido na leitura só com READ no alvo. |
| a | A5 | Manter isolamento derivado, provar por IT de join e registrar a exceção de §3.2.1; `company_id` só se RLS entrar. |
| b | B1 | `document_type.schema_version` + histórico append-only com snapshot + `document_versions.schema_version`; nada dentro do `metadata_json`. |
| b | B2 | Parent único, profundidade ≤ 3, ciclo recusado, filho vence pela `field_key` e override proibido de mudar tipo/cardinalidade/lookup. |
| b | B3 | Tombstone `deprecated_at` com chave não reutilizável e `searchable=false` forçado; sem remoção física e sem bloqueio por uso. |
| c | C1 | GIN `jsonb_path_ops` em `document_versions.metadata_json`, corte por join em `documents`; coluna derivada em `documents` só com preço declarado e gatilho medido. |
| c | C2 | `jsonb_path_ops` (menor e mais específico); `?`/`?\|`/`?&` não são necessários porque a allowlist é do tipo. |
| c | C3 | Join obrigatório com `documents`; `company_id` não duplicado; `search_path` nunca usado como fronteira. |
| c | C4 (Q-03) | Filtro mínimo `chave=valor` com `documentTypeId` obrigatório dentro de C-05, e o custo de agenda declarado ao dono do roadmap. |
| — | Q-02 | Reescrever `DocumentTypeControllerIT` para banco real (a citação do critério é corrigida, o escopo não). |

**Esta é uma recomendação.** Congelar mecânica (nomes de coluna, formato do snapshot, shape do
erro, profundidade de herança, shape do filtro por cardinalidade, volume do fixture do IT de
plano e o registro da exceção de §3.2.1) é trabalho dos **3 ADRs** — que dependem deste RESEARCH
e do `ADR-INDEX.md`; nenhum dos dois é produzido aqui.
