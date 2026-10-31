# REVIEW-SPEC — `metadata-rich-fields` (C-03, onda 1)

> **Artefato revisado**: `.spec/backend/metadata-rich-fields/SPEC.md` (853 linhas, `status: draft`).
> **Autor**: `architect`. **Revisor**: este parecer — **terceiro**, não autor. Nenhum arquivo do ciclo
> foi alterado por esta revisão (só este `REVIEW-SPEC.md` e o `REVIEW-SECURITY.md`).
> **Data da revisão**: 2026-10-27.
> **Fontes de ancoragem lidas**: `PRD.md` (aprovado 2026-10-26, Q-01 = **406**), `RESEARCH.md`,
> `ADRs/ADR-001-modelo-de-campo-e-validacao/ADR.md` (`accepted`, merge local `2ba6ec7`),
> `ADR-INDEX.md`, `.agents/skills/sdd-compiler/asserts/spec-gate.md`,
> `.agents/rules/{security-standard,backend-coding-standards,backend-unit-tests,backend-integration-tests,db-migration-flyway}.md`.
> **Método**: toda afirmação de fato da SPEC foi reexecutada por leitura direta do código/migration nas
> linhas citadas. Onde não foi possível conferir, está em §6 (`NÃO VERIFICADO`) — nenhuma linha foi
> inventada.
> **Parecer, não gate**: o bloqueio é humano.

---

## 1. Veredito por critério do `spec-gate`

### 1.1 Critério 1 — Integridade arquitetural — ✅

| Exigência do gate | Evidência de que a SPEC cumpre |
|---|---|
| ADRs com o "porquê" | §1.1 (`SPEC.md:78-93`) transcreve D1..D9 com a seção do ADR que congela cada uma; header (`:4-7`) declara o ADR governante e a regra "o ADR vence em §3". Verificado: `ADR.md:83-85` ("Interface congelada: §3") e `ADR.md:37` (`accepted`). |
| DDD Modular (`api`/`impl`/`web`) | §1.2 (`:95-108`) aloca validador puro e enums em `metadata/api`, JPA em `metadata/impl`, porta em `metadata/api/port`, adapter em `document/impl`, DTO/controller em `metadata/web/internal`. A dependência `document/api → metadata/api` existe: `backend/document/api/pom.xml:39-42`. |
| Segurança / `@HasPermission` | §1.3 (`:110-124`) cobre as 4 rotas de tipo + os 2 writes de documento, com o papel provado em `PermissionCatalog.java:130-131` e `:90`. |

**Ressalva de fidelidade ao ADR (não reprova o critério, mas gera 🔴-C1):** a SPEC declara que uma
citação ao ADR era "fabricada" e retira `Q-01`. A citação **existe** (§4.1, achado C1). O critério
"ADRs presentes e citados" continua atendido; o que falha é a **leitura** de um deles.

### 1.2 Critério 2 — Modelo de dados e eventos — ✅

| Exigência | Evidência |
|---|---|
| ERD | §2.3 (`:222-263`): `company → document_type → metadata_definition`, as duas arestas de `metadata_definition` (tipo pai CASCADE, alvo de lookup RESTRICT), `documents`/`document_versions`. Cardinalidades conferem com `V20260910002:29-30` e `V20260910003:27-28,34`. |
| Event Registry | §2.5 (`:280-290`) declara "não aplicável" **com razão verificada**: `addField`/`removeField` não tocam `publisher` (`DocumentTypeServiceImpl.java:234-286`; só `:94` e `:135` publicam) e `schemaHash` deriva de `key:type:required` (`:308-316`). |
| Migration Flyway `V{YYYYMMDD}{NNN}` | §2.4 (`:268-278`): `V20261029001__metadata_rich_fields.sql`. Não colide: a maior versão em disco é `V20261014004__chk_root_parent_hardening.sql` e há **34** migrations (`find … | wc -l` ⇒ 34). `classpath:db/migration/metadata` já está em `application.properties:3`. |

### 1.3 Critério 3 — Qualidade e testabilidade — ❌

| Exigência | Evidência |
|---|---|
| Invariantes de entidade | §7.1 (`INV-E1..E8`), coerentes com `V20260910002:33,38` e com o DDL proposto. |
| Invariantes de fluxo | §7.2 (`INV-F1..F7`), coerentes com `ADR.md:266-270` (precedência) e `:271-273` (sem eco). |
| Test Strategy | §8 (`:641-687`) **existe** e é detalhada. |

**Por que ❌ mesmo tendo estratégia:** a estratégia deixa **sem prova** dois comportamentos que a
própria SPEC **decide** (Q-02 = `503`, Q-03 = `409 LOOKUP_TARGET_IN_USE` — ver C3 e C4), e um dos
critérios de RNF (`RNF-MR-01(c)`, `:602`) **passa com a feature ausente** (prova vácuo, ver S1). Um
critério de aceite que não distingue "implementado" de "não implementado" não é critério de aceite.

### 1.4 Critério 4 — Estrutura e escopo — ✅

`Single File`: o ciclo tem um único SPEC (`:848`); conferido em disco, o diretório tem só `SPEC.md`
(este parecer e o de segurança são artefatos de revisão, não do ciclo). Domínio declarado no header
(`:8-9`) e em §1.2. Escopo negativo explícito e verificável em §12 (`:773-791`): C-04, C-05, frontend,
`metadata_json`, `default`, ENUM×`options`, permissões, MFA.

**Descontos de forma (não reprovam o critério):** dois endpoints recebem o mesmo id `E6` (§4.1, `:487`
e `:488`); a §14 autovalida `11/11 ✅` (`:852`) num documento que contém uma correção de fato falsa
(C1) — ver S3.

---

## 2. Achados 🔴 — críticos / bloqueantes

### 🔴 C1 — A retirada da `Q-01` se apoia numa afirmação falsa sobre o ADR-001

- **SPEC**: `.spec/backend/metadata-rich-fields/SPEC.md:72` (linha riscada: "a linha 'g' não existe …
  **nenhuma** afirma 409"); reafirmado em `SPEC.md:11-14` (header, "citação **fabricada**") e em
  `SPEC.md:443-444`.
- **ADR**: `.spec/prd/prd-metadados-ricos/ADRs/ADR-001-modelo-de-campo-e-validacao/ADR.md:441` —
  linha (g) do `MetadataFieldTypeIT`:
  `"(g) `updateField` recusa `field_key`/`field_type`/`is_multi`/`lookup_type_id` (409 `FIELD_IMMUTABLE`) e aceita os mutáveis"`.
- **Problema**: a linha "g" **existe** e **afirma 409** — exatamente a coluna que a SPEC declara
  inexistente. Portanto `Q-01` não era fabricada: era uma **contradição interna real do ADR** entre
  §3.6 (`ADR.md:287-289`: corpo com `key` divergente ⇒ **422 `FIELD_KEY_IMMUTABLE`**) e §8(g)
  (`ADR.md:441`: `field_key` recusado ⇒ **409 `FIELD_IMMUTABLE`**).
- **Impacto**: a SPEC fecha a pergunta por decreto e escolhe, em `:445`, o lado do §3.6 (422). Como a
  própria SPEC declara que "§3 do ADR vence" (`:92-93`), o §8(g) continua sendo a prova **exigida** da
  implementação e o §3.6 o desmente. O ciclo nasce com dois contratos de teste incompatíveis para o
  mesmo caso, e a decisão de qual vale é do owner do ADR — não desta SPEC.
- **Sugestão de correção**: reabrir `Q-01` como **contradição do ADR** (não como lacuna da SPEC);
  registrar a decisão do owner numa emenda ao ADR-001 (§3.6 **ou** §8(g), nunca os dois) e só então
  transcrever. Enquanto isso, `RF-MR-08` (`SPEC.md:588`) não pode apontar para uma pergunta retirada.

### 🔴 C2 — Os códigos `FIELD_IMMUTABLE`, `FIELD_KEY_IMMUTABLE` e `LOOKUP_TARGET_IN_USE` não têm mecanismo declarado que os emita no corpo

- **SPEC**: `SPEC.md:554` (coluna `code` = `FIELD_IMMUTABLE`), `:445` (idem), `:798` (`422
  FIELD_KEY_IMMUTABLE`), `:800` (`409 LOOKUP_TARGET_IN_USE`); e `:466-472` declara **um único** ramo
  novo em `handleBase`, só para `MetadataInvalidException`.
- **Código**: `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/web/advice/GlobalExceptionHandler.java:203-222`
  — `code` só entra no corpo para `UserInactiveException` (`:206-208`), `RootRepairRequiredException`
  (`:209-217`) e `CountedConflict` (`:219-221`). `BaseException` **não tem** campo `code`
  (`backend/commons/api/src/main/java/br/com/fusionlf/ecm/commons/api/exceptions/BaseException.java:7-49`).
- **Impacto**: o corpo prometido em §4.4 (`{message, status, code}`) é **inatingível** para os três
  códigos. O IT de contrato não tem o que assertar; na prática sai `{message, status}` e o cliente
  recebe um 409/422 anônimo — o oposto do que §4.4 vende.
- **Sugestão de correção**: declarar explicitamente o mecanismo — ou (a) 3 ramos a mais em
  `handleBase` (com o custo de acoplar `commons`/`security` a exceções de `metadata`), ou (b) uma
  interface `CodedException` em `commons` espelhando `CountedConflict`
  (`backend/commons/api/src/main/java/br/com/fusionlf/ecm/commons/api/exceptions/CountedConflict.java:3-8`),
  com **um** ramo genérico. Sem essa escolha, §4.4 é prosa.

### 🔴 C3 — `Q-03 = 409 LOOKUP_TARGET_IN_USE`: decidida, mas fora da tabela de erros, sem RF, sem IT e sem prova

- **SPEC**: decidida em `SPEC.md:487` (§4.1 E6) e `:800` (§13, que **promete** "1 exceção + 1 caso de
  IT + 1 linha de contrato").
- **Ausente em**:
  - **tabela de erros §4.4** (`SPEC.md:549-558`): não existe linha `409 LOOKUP_TARGET_IN_USE`. A única
    linha `409` com código é `FIELD_IMMUTABLE` (`:554`); a outra é "key já existente" (`:555`).
  - **tabela de RF** (`SPEC.md:579-594`): nenhum `RF-MR-*` descreve o comportamento.
  - **tabela de ITs §8.2** (`SPEC.md:659-663`): nenhum bloco cobre `DELETE /internal/types/{id}` como
    alvo de lookup (o "1 caso de IT" prometido em §13 não tem casa).
  - **§4.5 "o que não muda"** (`SPEC.md:566-571`) lista `DELETE /{id}` como inalterado, sem dizer que o
    **contrato de erro** dele muda.
- **Código**: `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/service/DocumentTypeServiceImpl.java:212-231`
  — `delete` captura genérico (`:226-228`) e devolve `BaseException` sem `HttpStatus` → `resolveStatus`
  (`GlobalExceptionHandler.java:326-337`) cai em `500`. É o comportamento **atual** que a decisão
  pretende trocar; hoje não há nem 409 nem código.
- **Impacto**: comportamento novo em rota existente, sem RF, sem linha de contrato e sem prova. Um
  revisor de implementação não tem como saber se ficou pronto.
- **Sugestão**: criar `RF-MR-15` (ou equivalente), linha na tabela §4.4 com `code`, bloco no
  `MetadataFieldTypeIT` (ou IT próprio) e retirar `DELETE /{id}` da lista de "não muda" **ou**
  qualificar a linha com "muda apenas o erro para tipo alvo de lookup".

### 🔴 C4 — `Q-02 = 503` (ACL indisponível): idem — decidida em §3.4/§13, ausente do contrato, do RF e da prova

- **SPEC**: `SPEC.md:382-384` (§3.4) e `:799` (§13, que promete "1 caso de IT (`MetadataFieldTypeIT`
  (c2): ACL off ⇒ 503, não 406)").
- **Ausente em**:
  - **tabela de erros §4.4** (`:549-558`): **não há linha `503`**. As linhas vão de `400` a `500`.
  - **§4.1**: as linhas de escrita de documento (`:488-489`) descrevem só a mudança 422→406; `503` não
    aparece.
  - **tabela de RF** (`:579-594`) e **tabela de ITs §8.2** (`:659-663`): nenhum bloco (c2) existe; o
    bloco (c) do `MetadataFieldTypeIT` (`:661`) lista só definição e `addField`/`removeField`.
  - **§10 Riscos** (`:716-727`): nenhum risco de disponibilidade do upload quando a ACL está fora.
- **Código**: o envelope citado está em
  `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/DocumentServiceImpl.java:741-743`
  (`aclUnavailable` = `new BaseException(message, HttpStatus.SERVICE_UNAVAILABLE)`) — **não** em
  `:493-495`, que é `requireDocument` (a citação da SPEC aponta o chamador, não o envelope).
- **Impacto adicional (não declarado)**: `permissionService.load(...)` devolve `null` e o código atual
  converte `null` **sempre** em `503` (`DocumentServiceImpl.java:522-527` e `:536-541`). Reusar esse
  envelope no `canReference` faz com que "nó ausente por corrida" (documento apagado entre o predicado
  de existência e a resolução de ACL) também vire `503` — isto é, um erro de negócio vira erro de
  infra. Com `RESTRICT`+soft-delete o caso é estreito, mas é uma decisão que a SPEC não toma.
- **Sugestão**: linha `503` em §4.4, RF próprio, IT com o contorno que produz ACL indisponível
  (e o SPEC ainda precisa dizer **como** o IT força isso — hoje não diz), e uma frase separando
  "null por infra" de "null por nó ausente".

### 🔴 C5 — `ordinal` e `group_key` não têm validação de aplicação nem status definido; o caminho atual devolve o status errado

- **SPEC**: declara o `CHECK` como mecanismo (`SPEC.md:209-210`, C2/C3) e define `422` só para causas
  enumeradas (`:556`), **sem** `ordinal < 0` e **sem** `group_key` fora do regex; a lista de unitários
  que estende `MetadataSchemaValidator` (`:648`) também não os inclui.
- **Código**: `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/service/DocumentTypeServiceImpl.java:250-258`
  — `MetadataSchemaValidator.validateField(field)` seguido de `save` e de
  `catch (DataIntegrityViolationException race) { throw new FieldKeyExistsException(...) }`. O
  `AbstractRepository.save` é `entityManager.persist` **sem flush**
  (`backend/commons/impl/src/main/java/br/com/fusionlf/atlas/ecm/impl/repository/AbstractRepository.java:42-45`),
  logo a violação de `CHECK` pode chegar (a) dentro do `save` — e ser **rotulada 409 "field key already
  exists"** — ou (b) no commit, fora do `try/catch`, como exceção não-`BaseException` → **500**. Em
  nenhum dos dois o cliente recebe `422`.
- **Impacto**: `POST/PUT` com `ordinal = -1` ou `groupKey = "x"` (1 char) tem resposta **indefinida no
  contrato** e **incorreta no código**. Também contamina o diagnóstico de qualquer `CHECK` futuro
  (`value_rules`, `lookup_type_id`).
- **Sugestão**: validar `ordinal`/`group_key`/`valueRules` em `MetadataSchemaValidator` (422
  `MetadataSchemaException`) **e** declarar na §4.4; nunca depender do `CHECK` para status HTTP.

---

## 3. Achados 🟠 — atenção

### 🟠 A1 — `FieldSaveDTO` usa `boolean` primitivo: no `PUT`, a omissão é destrutiva ou gera `409` espúrio

- **SPEC**: `:520-521` ("Aditivo: cliente que não as envia recebe os defaults `multi=false`,
  `ordinal=0`, `searchable=false`, `valueRules={}`") e `:724` (R-07 cobre **só** `key`/`fieldType`
  omitidos ⇒ `400`).
- **Código**: `backend/metadata/web/internal/src/main/java/br/com/fusionlf/ecm/metadata/web/internal/dto/FieldSaveDTO.java:28`
  — `private boolean required;` (primitivo). O `multi` novo seguirá o mesmo padrão (`:322`, "sem
  prefixo `is`").
- **Problema**: no `PUT`, `multi` é **imutável** (`:428`) mas chega como primitivo; um cliente que
  faça GET→edita label→PUT sem reenviar `multi=true` produz divergência e leva **`409 FIELD_IMMUTABLE`**
  num campo que já era multi. `required`, `ordinal` e `searchable` são mutáveis e caem em default
  **silencioso** (desliga `searchable`, zera a ordem, desmarca obrigatório).
- **Sugestão**: declarar que o `PUT` é substituição total **e** tornar `multi` obrigatório no corpo
  (`Boolean` + `@NotNull`), ou tratar omissão como "não altera" (wrapper) — e cobrir os dois casos em
  IT.

### 🟠 A2 — `regex` é padrão livre fornecido pelo cliente e avaliado no servidor: ReDoS sem limite, e semântica de match não congelada

- **SPEC**: `:333` (shape: `"regex": "<regex ECMAScript/Java>"`), `:341` (só `TEXT` e sem lookup),
  `:345` ("aplica a cada elemento").
- **ADR**: `ADR.md:172-173` e `:181-184` — mesmo texto, sem limite de tamanho, sem complexidade, sem
  dialeto, sem dizer se o match é `find()` ou `matches()`.
- **Código (prova de que nada disso existe hoje)**: `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/validation/MetadataSchemaValidator.java:40-52`
  valida só `key`, `label`, tipo e `options` — nenhum limite de tamanho/complexidade de regex, e
  `options TEXT` (`V20260910002:35`) é o precedente de campo textual sem teto.
- **Impacto**: um `COMPANY_ADMIN` (que tem `TYPE_WRITE`) pode gravar `(a+)+$` e transformar **todo**
  upload daquele tipo numa armadilha de backtracking — DoS persistente no caminho de escrita, sobre
  `document/impl`, sem rate limit relevante (item 11 do checklist de segurança).
- **Sugestão**: (a) teto de comprimento no regex; (b) rejeitar quantificadores aninhados ou usar
  timeout (`CharSequence` com deadline / `Pattern` pré-compilado e cacheado); (c) congelar
  `Pattern.matches` (full match) explicitamente; (d) 1 IT negativo.

### 🟠 A3 — `RF-MR-11(b)` é inexequível como escrito: não existe query de `metadata_definition` com tenant

- **SPEC**: `:591` — "(b) query de `metadata_definition` com o tenant errado devolve **zero** linhas";
  e `:265` — "`metadata_definition` **não** tem `company_id` (EX-01): **todo** acesso atravessa
  `document_type.company_id`".
- **Código**: `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/repository/MetadataDefinitionRepository.java:20-26`
  — `findByType(UUID typeId)` **não** recebe tenant nem faz join; é chamado por
  `DocumentTypeServiceImpl.attachFields` (`:296-306`) **depois** de `loadScoped` (`:288-294`).
- **Problema**: o isolamento é **transitivo por construção do chamador**, não estrutural. O critério
  (b), como escrito, ou (i) é impossível de executar (o método com tenant não existe e a SPEC não
  manda criá-lo), ou (ii) será "provado" chamando `findByType(typeIdDeOutroTenant)` — que **devolve
  linhas**, reprovando o próprio critério.
- **Sugestão**: reescrever (b) como "nenhum chamador alcança `findByType` sem `typeId` vindo de
  `loadScoped`" (asserção de contrato, ex.: teste de arquitetura/unitário de `attachFields`) **ou**
  declarar uma variante com join e provar por ela. A garantia continua 🟠 parcial (EX-01), mas ao menos
  passa a ser medida.

### 🟠 A4 — A FK de lookup é tenant-cega, e o repo já tem precedente de FK composta por tenant que a SPEC não aplica

- **SPEC**: `:178-180` (`FOREIGN KEY (lookup_type_id) REFERENCES document_type(id)`) e `:212` (C5).
- **Precedente no código**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/schema/SchemaAlignmentTest.java:577-583`
  — padrões `uq_company_user_company_id_id` + `fk_folders_owner_same_tenant`, criados justamente para
  impedir FK "prova que a linha existe, não que é do mesmo tenant" (comentário em `:569-576`).
- **Problema**: o tenant do alvo é garantido **só** por `DocumentTypeRepository.findByIdAndCompany`
  (`:26-34`) no `addField`/`updateField`. Um `INSERT`/`UPDATE` fora da aplicação pode criar referência
  cross-tenant; depois, `ON DELETE RESTRICT` impede o tenant dono de apagar o próprio tipo, e o dono
  não tem como enxergar a causa. É o mesmo débito de EX-01, mas **agravado** porque a coluna nova
  aponta para uma tabela que **tem** `company_id` — logo o custo de fechar é baixo.
- **Sugestão**: avaliar `CHECK`/FK composta `(company_id, lookup_type_id)` via
  `UNIQUE (company_id, id)` em `document_type` (mesmo desenho do ADR-023), ou registrar a decisão de
  não fazer e o porquê.

### 🟠 A5 — `R-05` descreve um mecanismo que, com o código atual, não enxerga a violação

- **SPEC**: `:722` — "interceptar a violação da FK de lookup **antes** do catch-all e responder `409`".
- **Código**: `DocumentTypeServiceImpl.java:212-231` (`try/catch` **dentro** do método) e
  `AbstractRepository.java:163-165` (`delete` = `entityManager.remove`, sem `flush`); o
  `flush`/commit acontece **no interceptor transacional**, fora do `try`. Existe `flush()` explícito
  disponível (`AbstractRepository.java:185-186`), não usado.
- **Impacto**: seguindo o desenho atual, a `DataIntegrityViolationException` escapa do catch-all →
  `500`, exatamente o que R-05 diz ter fechado.
- **Sugestão**: a SPEC deve exigir `flush()` (ou `deleteById` + `flush`) dentro do bloco vigiado, ou um
  `@ExceptionHandler(DataIntegrityViolationException.class)` com discriminação por constraint — e o IT
  de C3 deve provar o 409 de verdade.

### 🟠 A6 — RNF-MR-01(a) mede *chamada* e chama de "carga de definição"; a carga real são 2 queries

- **SPEC**: `:602` — "(a) **1** carga de definição por validação: `verify(typeService, times(1)).findById(...)`
  (hoje já é 1, `MetadataDocumentTypeValidator:36`)".
- **Código**: `MetadataDocumentTypeValidator.java:36` chama `typeService.findById`; esse método faz
  `loadScoped` (**1** query, `DocumentTypeServiceImpl.java:148-152` + `DocumentTypeRepository.java:26-34`)
  e `attachFields` (**2ª** query, `MetadataDefinitionRepository.java:20-26`). Ou seja: 1 chamada = 2
  statements, por **cada** validação, em 3 caminhos de escrita.
- **Impacto**: o requisito "não degrada" é medido no nível errado; um implementador que passe a chamar
  `findById` duas vezes continuaria com `times(1)` no mock se encapsulasse dentro de um método novo.
- **Sugestão**: medir statements (que a própria SPEC já usa em (c)) e fixar o número, não a chamada de
  mock.

---

## 4. Achados 🟢 — sugestões

- **S1 — colisão de id de endpoint.** `SPEC.md:487` e `:488` usam `E6` para `DELETE /internal/types/{id}`
  e para `POST /internal/documents`. Renumerar (E6/E7/E8) — §4.4 e §8 referenciam "E6" sem distinguir.
- **S2 — §14 se autovalida.** `SPEC.md:852` declara `11/11 ✅` e `:852-853` "Não há critério `N/A`".
  Um artefato não deve certificar a si mesmo; o registro do gate deve vir do revisor (este documento) e
  do portão humano.
- **S3 — dedupe do lookup é requisito sem dono.** `RNF-MR-01(b)` (`:602`) exige "≤1 consulta + ≤1
  resolução de ACL por **alvo distinto da requisição**", mas §3.4 (`:369-373`) descreve o predicado "por
  elemento" e `MetadataValueValidator.validate` (`:396-399`) não declara memo. Dizer onde a dedupe vive
  (mapa no validador puro, por requisição).
- **S4 — §4.5 e a mudança de contrato do `DELETE /{id}`.** Ver C3: a lista de "não muda" (`:566-571`)
  inclui `DELETE /{id}`; o leitor de §4.1 (`:487`) lê o oposto. Qualificar.
- **S5 — `handleBase` e o ramo novo.** §3.7 (`:468-470`) diz "um ramo"; se C2 for resolvido por
  interface `CodedException`, o ramo único passa a servir os 4 códigos e §3.7 precisa dizer isso.

---

## 5. Perguntas obrigatórias — resposta com prova

### P1 — O achado do `SchemaAlignmentTest` é **verdadeiro**

O regex do gate é `ALTER\s+TABLE\s+(?:IF\s+EXISTS\s+)?(\w+)\s+ADD\s+COLUMN\s+(?:IF\s+NOT\s+EXISTS\s+)?(\w+)`
(`SchemaAlignmentTest.java:546-547`) e o parser só itera esse regex sobre o SQL
(`:628-631`). Como o match **consome** `ALTER TABLE <t> ADD COLUMN <c1>` e a busca continua **depois**
do fim do match, os `, ADD COLUMN <c2..c6>` seguintes não têm `ALTER TABLE` na frente e não casam.
Resultado com o DDL do ADR (`ADR.md:118-124`, um `ALTER TABLE` com 6 `ADD COLUMN`): **1** coluna
registrada. A comparação é entidade ⊆ migration (`:126-152`), logo as 5 restantes reprovam. A
conclusão de projeto da SPEC — escrever **6 statements** (`SPEC.md:150-160`) — está correta e é
necessária. Não é 🔴; é um acerto da SPEC. **Confirmado também** que o pino de JSONB não cobre a coluna
nova: a lista é `addressJson`, `settings`, `subjectMetadata` (`SchemaAlignmentTest.java:352-358`), como
a SPEC diz em `:319-321`.

### P2 — A retirada da `Q-01` está **incorreta**; o par 409/422 **não** ficou coerente

- A citação atribuída ao ADR §8 **existe**: `ADR.md:441` (linha (g) do `MetadataFieldTypeIT`) afirma
  `409 FIELD_IMMUTABLE` para recusa de `field_key`. A SPEC afirma o contrário em `:72`, `:13` e `:443`.
  **Retirada incorreta** (🔴 C1).
- O par **não** é coerente em todo o documento:
  1. `ADR.md:287-289` (§3.6) → `422 FIELD_KEY_IMMUTABLE` para `key` divergente; `ADR.md:441` (§8 g) →
     `409 FIELD_IMMUTABLE` para `field_key`. **Contradição dentro do ADR.**
  2. `SPEC.md:588` — `RF-MR-08` ainda manda "ver **Q-01**", pergunta que a SPEC declara retirada
     (`:798`). Referência pendurada.
  3. `SPEC.md:556` — a linha `422` da tabela de erros diz que o corpo é "mensagem de
     `MetadataSchemaException`", **sem `code`**; `:798` promete `422 FIELD_KEY_IMMUTABLE`. O código
     nunca chegaria ao cliente (ver 🔴 C2).
  4. `SPEC.md:554` promete `409` com `code = FIELD_IMMUTABLE` — mesmo problema de mecanismo (C2).
  5. Nenhum bloco de IT cobre o `422 FIELD_KEY_IMMUTABLE`: o único bloco que fala de imutabilidade
     (`MetadataFieldTypeIT` (g), `SPEC.md:661`) foi copiado do ADR com **409** para os quatro campos.
- **Consequência prática**: o caso "corpo do `PUT` com `key` diferente do path" não tem status único,
  não tem código com mecanismo e não tem prova.

### P3 — `Q-02` e `Q-03`: onde cada decisão **deveria** aparecer e **não** aparece

| Lugar | `Q-02 = 503` | `Q-03 = 409 LOOKUP_TARGET_IN_USE` |
|---|---|---|
| §4.1 endpoints (`:480-489`) | ❌ ausente nas linhas de escrita de documento | ✅ presente (`:487`) |
| §4.4 tabela de erros (`:549-558`) | ❌ **sem linha `503`** | ❌ **sem linha `409 LOOKUP_TARGET_IN_USE`** |
| §4.5 "o que não muda" (`:566-571`) | — (não se aplica) | ❌ `DELETE /{id}` listado como inalterado |
| §5 tabela de RF (`:579-594`) | ❌ sem RF | ❌ sem RF |
| §7 invariantes (`:627-638`) | 🟠 `INV-F4` fala das 4 causas; não diz que "ACL fora" **não** é uma delas | — |
| §8.2 ITs (`:659-663`) | ❌ bloco (c2) prometido em §13 não existe | ❌ "1 caso de IT" prometido em §13 não existe |
| §10 riscos (`:716-727`) | ❌ nenhum risco de indisponibilidade do upload | ✅ R-05 (`:722`) |
| §13 (`:799-800`) | ✅ | ✅ |

### P4 — Cobertura de prova (`RF-MR-01..14`)

Todos os 14 têm prova **nomeada**. Três problemas:

1. **`RNF-MR-01(c)` (`:602`) é vácuo**: "sem lookup: statements de metadado **iguais** aos de hoje" é
   uma asserção de igualdade contra um número que a SPEC não fixa; um build sem a feature alguma
   satisfaz a igualdade. Ver P5.
2. **`RF-MR-12` (`:592`) é prova de mock**: `DocumentControllerIT` roda com
   `@MockitoBean DocumentService` (`DocumentControllerIT.java:121-127` lança a exceção à mão) e assere
   **só o status**. Passa com o validador real ausente. `SPEC.md:684-686` reconhece que
   `DocumentTypeControllerIT` é mock-only, mas **não** estende o aviso ao `DocumentControllerIT`, que é
   o citado em RF-MR-12. A prova real de 422→406 está em RF-MR-10, então não é bloqueante — mas RF-MR-12
   como critério isolado não prova nada.
3. **`RF-MR-08` (`:588`)** tem o subcritério `key` divergente redirecionado para uma Q retirada (P2) —
   sem prova.

Os demais (01, 02, 03, 04, 05, 06, 07, 09, 10, 11, 13, 14) têm prova executável e não vácuo, com uma
ressalva em `RF-MR-11(b)` (A3): o critério como escrito não é executável.

### P5 — `RNF-MR-01`: medir statements **não** é suficiente para provar que o upload não degradou

O que a contagem de statements prova: que não se introduziu N+1 nem consulta redundante por campo.
O que ela **não** prova — e é onde o risco deste ciclo mora:

1. **Não há baseline fixado.** "iguais aos de hoje" (`:602`) não é um número; sem gravar o valor medido
   **antes** da mudança, o assert só compara o fluxo consigo mesmo e passa em qualquer estado.
2. **`generate_statistics=true` é global por sessão** (`backend/bootstrap/src/test/resources/application-it.properties:3`);
   um upload real passa por rate limiter, validação, ACL de pasta, storage, dedup de conteúdo e inserção
   de versão. A contagem "de metadado" não é separável sem delta entre dois uploads idênticos — que é o
   que a SPEC pede ("sem lookup × com 1 lookup"), mas então o critério nunca é "igual a hoje".
3. **O custo que cresce neste ciclo não é statement.** É CPU: N campos × M elementos × regex do cliente
   (A2), mais 1 resolução de ACL por alvo distinto. Nada disso aparece em statement count.
4. **A carga de definição são 2 queries por validação** (A6), e isso não é medido.
5. **Sem teto de campos por tipo**, o "20 campos" é um ponto de medição arbitrário: com 200 campos e
   `regex` caro, o mesmo teste fica verde e o upload cai.

Falta, portanto: (i) número de baseline registrado no IT; (ii) separação da janela medida
(ex.: `Statistics.getQueries()` filtrado por entidade, ou XML de estatística por request);
(iii) um critério de tempo **não** p95 — por exemplo budget de CPU por payload via `assertTimeout` com
folga declarada, ou contagem de avaliações de regex; (iv) limite superior de campos por tipo.

---

## 6. NÃO VERIFICADO (com motivo)

| Item | Motivo |
|---|---|
| `SPEC.md:41` (F15, `document/api/pom.xml:41`) | O `metadata-api` está em `:39-42`; a linha exata varia com o bloco de dependências. O **fato** (dependência existe) está confirmado; só o número da linha pode divergir em 1. |
| `SPEC.md:46` (F20, `AclPerformanceIT.java:672`) | Não abri a linha 672 de `AclPerformanceIT.java`; confirmei só a existência do arquivo e o precedente `AclNPlusOneIT.java` no mesmo pacote. |
| `SPEC.md:51` (F25, `metadata/web/internal/pom.xml:80-90`) | Não conferi o bloco de plugins do pom; a **consequência** (a classe só roda com `-Pintegration`) está confirmada pela regra do repo e pela ausência de Failsafe declarado no módulo, mas não abri as linhas. |
| `SPEC.md:747-748` (§11.2, `AGENTS.md:36-37`) | Conferi as linhas 36/37 e o conteúdo (contagens de IT e a frase de migrations) — **parcialmente** conferido: a contagem `106` e `105 no bootstrap` batem com `find`; a numeração de migrations em `:37` ("25 aplicadas") está de fato obsoleta. |
| `SPEC.md:759` (§11.4, "próximo livre `V20261030001`") | Não verifiquei se algum branch/worktree fora do `master` já usa esse número. |
| Erros de `PUT /internal/types/{id}` para tenant do tipo vs do campo | Não há código (`updateField` inexistente), logo o comportamento só pode ser julgado na implementação. |

---

## 7. Recomendação

**REPROVADO** — corrigir e re-revisar. Nenhum dos 5 🔴 exige redesenho: 4 são de **contrato escrito**
(tabela de erros, mecanismo de `code`, RF/IT de Q-02/Q-03, validação de `ordinal`/`group_key`) e 1 é de
**governança** (a contradição §3.6 × §8 do ADR-001 tem de ser resolvida pelo owner do ADR antes de a
SPEC transcrever qualquer dos dois lados).

Ordem mínima de correção: **C1** (decisão do owner) → **C2** (mecanismo de `code`) → **C3/C4**
(RF + linha de erro + IT) → **C5** (validação de aplicação) → A2/A4 no PLAN.

---

# Rodada 2 (2026-10-27)

> **Artefato revisado**: `SPEC.md` **1286** linhas (era 855), estado `draft`, commit `0da7d02`.
> **Fonte nova**: `ADRs/ADR-001-modelo-de-campo-e-validacao/ADENDO-01-codigo-field-key.md`
> (`accepted`, 2026-10-27) — fixa `422 FIELD_KEY_IMMUTABLE` (corpo×path) × `409 FIELD_IMMUTABLE`
> (os três imutáveis).
> **Método**: cada linha da §0.3 ("Rodada de correção") foi conferida **no código-fonte e no ADR**,
> não na declaração do autor. Toda evidência abaixo tem `arquivo:linha` dos dois lados.
> **Regra de leitura desta rodada**: uma correção só conta como `sim` se o mecanismo descrito
> **existe** e produz o efeito prometido; `parcial` quando o texto está correto mas o mecanismo
> citado não sustenta o efeito; `não` quando o defeito da rodada 1 persiste.

## R2.1 — Críticos da rodada 1

| # | Achado (rodada 1) | Corrigido? | Evidência | O que falta |
|---|---|---|---|---|
| **C1** | `Q-01` retirada com base em leitura falsa; par 409/422 incoerente | **sim** | **ADR**: `ADENDO-01:22-30` fixa o par; `ADR.md:287-289` (§3.6) mantém `422` e remete ao adendo; `ADR.md:441` (§8 g) mantém o texto original com ponteiro (`ADENDO-01:39-41`). **SPEC**: `SPEC.md:11-18` (header, com a retratação do `cut -c1-200`), `:87` (§0.1), `:103` (§1.1 D6-b), `:530-539` (§3.6.1, 4 linhas), `:893` (§4.4), `:933` (`RF-MR-08`), `:1030` (§8.2 g1/g2/g3), `:1185` (§13). **Busca por sobras**: `grep -n "422 para os quatro\|não decide\|nenhuma.*409\|fabricad"` ⇒ 0 ocorrências do defeito; as 9 restantes de `Q-01` são todas remissões ao adendo | Nada. Transcrição fiel e os **3** casos do `ADENDO-01:45-54` estão exigidos no IT (g1/g2/g3) |
| **C2** | `code` sem mecanismo de emissão | **sim** | (a) **camadas**: `commons/api` **não** depende de `metadata` (`backend/commons/api/pom.xml:21-45` só spring/servlet) e `security/impl` **já** depende de `commons-api` (`security/impl/pom.xml:35`) ⇒ `CodedException` em `commons/api` não cria aresta nova (F26). (b) **ponto de inserção**: `GlobalExceptionHandler.java:218-220` (`CountedConflict`) e `:221` (`return …body(payload)`); `body()` (`:339-344`) monta só `message`+`status`, logo o ramo novo (`SPEC.md:702-707`) não duplica chave — e **não** existe `@ExceptionHandler` dedicado a `MetadataInvalidException` (`grep` em `security/`+`bootstrap/` ⇒ 0), então o `handleBase` de fato a captura. Os 3 `instanceof` (`:206`,`:209`,`:218`) ficam intactos: nenhuma das 5 classes-alvo implementa `CountedConflict`/é `UserInactive`/`RootRepairRequired`. (c) **status**: `BaseException(String, HttpStatus)` existe (`BaseException.java:33-35`) e `resolveStatus` lê `getHttpStatus()` (`:326-329`) ⇒ 422/409/409/406/503 caem certos (`SPEC.md:721-727`) | Nada de bloqueante. Uma observação de forma: §1.2 (`:117`) escreve "`metadata/api` (a interface em `commons/api`)" — a célula mistura os dois módulos; a §3.8 (`:692`) é a fonte correta |
| **C3** | `Q-03` fora do contrato, do RF, do IT e sem mecanismo | **sim** | **Contrato**: `SPEC.md:812` (E6 "Antes/Depois"), `:891` (§4.4 linha `409 LOOKUP_TARGET_IN_USE`), `:906` (§4.5 qualifica a mudança), `:940` (`RF-MR-15`), `:1030` (§8.2 h2), `:1105` (R-05), `:1004` (`INV-F10`). **Mecanismo**: `SPEC.md:625-637` (passos 4-6). **Nome da constraint**: `fk_metadata_definition_lookup_type` **existe** no DDL congelado — `ADR.md:140-141`, e a SPEC o repete em `:205-207` ⇒ o discriminador casa. **Implementabilidade**: `DocumentTypeServiceImpl.java:220` (`deleteByType`, bulk JPQL) → `:221` (`repository.delete`, `entityManager.remove` sem flush, `AbstractRepository.java:161-165`) e `flush()` público em `:185-186` ⇒ os 3 passos são executáveis; `@Repository` em `DocumentTypeRepository:20` garante a tradução da violação de FK do `flush()` para `DataIntegrityViolationException`, e o PostgreSQL nomeia a FK na mensagem (`violates foreign key constraint "fk_…"`) ⇒ `getConstraintName()` e o fallback por literal funcionam. O `catch (Exception e)` externo de `DocumentTypeServiceImpl:226-228` gera `BaseException(String, Throwable)` sem status ⇒ `resolveStatus` cai em 500 (`GlobalExceptionHandler.java:333-336`), exatamente o "relança" declarado em `SPEC.md:597-605` | Nada que impeça o PLAN. **Mas ver N3**: a premissa "Antes: `409 TypeInUse` se houver documento" (`:812`) e o passo 2 (`:628`) não acontecem em produção hoje |
| **C4** | `Q-02 = 503` fora do contrato, do RF e da prova; citação errada | **sim (com N1/N2 em aberto)** | **Citação corrigida**: `aclUnavailable` está em `DocumentServiceImpl.java:741-743` e `:492-496` é `requireDocument` — `SPEC.md:58` (F27) e `:1186` (Q-02) declaram a troca. `requireAclAvailable` = `:735-739` ✓ e `permissionService.load == null` ⇒ 503 em `:524-525` e `:539-540` ✓. **Contrato**: `SPEC.md:813` (E7), `:814` (E8), `:896` (§4.4 linha `503`), `:941` (`RF-MR-16`), `:1033` (`MetadataLookupUnavailableIT`), `:1002` (`INV-F8`), `:1110` (R-10). **Prova**: `@MockitoSpyBean` existe no repo (`EveryoneAuditRollbackIT.java:26`, `RootOnboardingIT.java:16`) e `AclGate.load(NodeSubject, ResourceType, UUID, List<PathNode>)` é interface (`access-control/api/.../AclGate.java`) ⇒ espiável; o controle "mesmo payload sem lookup ⇒ 201" remove a vacuidade. A flag `enforcement=false` de fato derruba a superfície inteira (`AclEnforcementDisabledFailClosedIT`), logo a escolha do spy está certa | **N1**: a "1 resolução de ACL" prescrita (`acl.documentChain`) devolve **404** para alvo soft-deleted. **N2**: "duas — e só duas — origens" de 503 é falso |
| **C5** | `ordinal`/`group_key` sem validação de aplicação e status errado | **sim** | **Borda**: `SPEC.md:557-560` (`Boolean`/`Integer`, `@NotNull`, `@Min(0)`, `@Max(1000000)`, `@Pattern ^[A-Z0-9_]{2,60}$`), status `400` casado com `handleValidation` (`GlobalExceptionHandler.java:225-231`). **Domínio**: `:578-588` (422 `MetadataSchemaException`; a exceção já é 422, `MetadataSchemaException.java:14`). **Banco**: `:248-254` (`CHECK` = defesa em profundidade). **Catch discriminado**: `:594-605` — e o mecanismo atual está exatamente onde citado (`DocumentTypeServiceImpl.java:251-258`; `existsByTypeAndKey` em `:245-247`) | **Sim, o `relança` cria um 500 — e o 500 é novo?** Não é regressão de status: hoje a violação de `CHECK` neste caminho é **rotulada 409** (falso) ou escapa para 500 no commit (`AbstractRepository.java:42-45`, `persist` sem flush). Com a validação de aplicação a violação só é atingida por bug, e o "500" está declarado em `SPEC.md:601-605`. Único reparo de forma: as linhas do `catch` aparecem como `:250-258` (`:1267`), `:251-258` (`:64`) e `:256-258` (`:598`) — três recortes para o mesmo bloco (`250-258` é o correto: `try` em `251`) |

**Placar dos críticos: 5/5 corrigidos.** Nenhum dos cinco depende de decisão externa nova — C1 já foi
resolvido pelo `ADENDO-01` (`accepted`).

## R2.2 — Achados 🟠/🟢 da rodada 1

| # | Achado | Corrigido? | Evidência |
|---|---|---|---|
| **A1** | `boolean` primitivo ⇒ 409 espúrio / default destrutivo no `PUT` | **sim para o defeito; ver N4** | `SPEC.md:557-571` (wrapper + `@NotNull` + justificativa), `:848-855` (§4.2), `:1107` (R-07 declara o residual de `required`, que continua primitivo em `FieldSaveDTO.java:28`) |
| **A2** | `regex` livre ⇒ ReDoS, semântica de match não congelada | **parcial** | `SPEC.md:737-765` (§3.9, 5 camadas), `:404-407` (`matches()` + memo por requisição), `:943` (`RF-MR-18`), `:1112` (R-12). Ver **S-2** na rodada 2 do `REVIEW-SECURITY.md`: a denylist tem furo conhecido (`?` dentro de grupo quantificado; `{n}` exato) e a sonda usa 3 entradas fixas |
| **A3** | `RF-MR-11(b)` inexequível | **sim** | `SPEC.md:936` (reescrito: assere **o argumento** entregue ao repositório), `:794-797` (§3.10), `:767-793` (inventário) |
| **A4** | FK de lookup tenant-cega | **parcial (declarado)** | `SPEC.md:471-482` (§3.4 valida no serviço, `findByIdAndCompany`), `:989` (`INV-E10`), `:1111` (R-11), `:1188` (Q-04). O fechamento estrutural exige emenda do DDL congelado — declarado, não silenciado |
| **A5** | R-05 não enxergava a violação (sem `flush`) | **sim** | `SPEC.md:633-637` (`flush()` dentro do bloco) + `:1105`; `AbstractRepository.java:185-186` confirmado |
| **A6** | `RNF-MR-01(a)` mede chamada, não statement | **sim** | `SPEC.md:951` (a/a2/b/c) e `:957-967` (baseline `METADATA_STATEMENT_BASELINE = 2`, derivado de `DocumentTypeServiceImpl:147-159` + `:296-306`) |
| **S1** | `E6` duplicado | **sim** | `SPEC.md:807-818` (E1..E8 + nota de renumeração) |
| **S2** | §14 se autovalida | **sim** | `SPEC.md:1248-1251` — declara explicitamente que a marcação é do autor e que o veredito é de terceiro |
| **S3** | dedupe do lookup sem dono | **sim** | `SPEC.md:951(b)`, `:405-407` (memo do `Pattern` por invocação) |
| **S4** | §4.5 × `DELETE /{id}` | **sim** | `SPEC.md:905-907` |
| **S5** | ramo único × 4 códigos | **sim** | `SPEC.md:709-711` |

## R2.3 — Provas (rodada 1 §5, P4/P5)

| Prova | Corrigido? | Evidência |
|---|---|---|
| 1 — `RNF-MR-01(c)` vácuo | **sim** | `SPEC.md:957-967`: janela = 1 request, controle "sem `documentTypeId`" (`MetadataDocumentTypeValidator.java:31-33` retorna cedo — confirmado), baseline **2** derivado (`DocumentTypeRepository.findByIdAndCompany` + `MetadataDefinitionRepository.findByType`), comparação `com tipo − sem tipo == 2`, `DELTA_WITH_ONE_LOOKUP` nomeado. `generate_statistics=true` em `application-it.properties:3` ✓ |
| 2 — `RF-MR-12` prova de mock | **sim** | `SPEC.md:937` (a/b/c) + `:1054-1062`. Verificado: `DocumentControllerIT.java:54-57` (`@MockitoBean`) e `:118-128` (assere só status 422 hoje) |
| 3 — `RF-MR-11(b)` inexequível | **sim** | idem A3 |

## R2.4 — `spec-gate` (`.agents/skills/sdd-compiler/asserts/spec-gate.md`)

| # | Critério | Veredito | Nota |
|---|---|---|---|
| 1 | Integridade arquitetural | **✅** | §1.1 remete ao `ADENDO-01` (`:103`) sem recriar decisão; §1.2 (`:113-125`) mantém `api`/`impl`/`web` e prova que `commons/api` não ganha aresta para `metadata` (`commons/api/pom.xml:21-45`) |
| 2 | Modelo de dados e eventos | **✅** | §2.1 DDL em 6 statements (necessário por F11 — reexecutado: `SchemaAlignmentTest.java:546-547` + parse `:628-634`); §2.3 ERD; §2.5 "não aplicável" com razão (verificado: `create` publica em `:94` e `update` em `:135`, `addField`/`removeField` em `:234-286` não publicam) |
| 3 | Qualidade e testabilidade | **❌** | `INV-E1..E10` e `INV-F1..F10` são coerentes e a estratégia §8 é executável, **mas** `RF-MR-03` ("alvo soft-deleted ⇒ aceito", `:928`) não tem caminho de implementação com o helper prescrito (N1) e `RF-MR-06` ("sem declarar ⇒ `400`", `:931`) contradiz `ADR.md:296-298` (N4). Critério de aceite que não pode passar não é critério |
| 4 | Estrutura e escopo | **✅ (com ressalva de coesão)** | Arquivo único (confirmado: `ls .spec/backend/metadata-rich-fields` ⇒ `SPEC.md` + os 2 `REVIEW-*.md`); domínio em `:8-9` e §1.2; escopo negativo em §12 (`:1160-1177`). Ressalva em R2.5/Q1 |

## R2.5 — Achados novos (introduzidos ou expostos pela rodada 2)

### 🔴 N1 — `RF-MR-03` "alvo soft-deleted ⇒ aceito": o helper prescrito devolve **404**

- **SPEC**: `SPEC.md:435-438` manda **não** usar `DocumentRepository.findActiveByIdAndCompany` para
  a *existência* e criar leitura por `id + company_id` sem predicado — correto. Mas `:439-442`
  prescreve a resolução de ACL como
  `permissionService.load(acl.currentSubject(), DOCUMENT, id, acl.documentChain(id, companyId))`.
- **Código**: `AclContextAssembler.documentChain` (`document/impl/.../acl/AclContextAssembler.java:76-79`)
  faz `documentRepository.findActiveByIdAndCompany(documentId, companyId)` — **com** o filtro de
  `deleted_at` (`DocumentRepository.java:19-27`) — e `.orElseThrow(TenantResourceNotFoundException)`,
  que é **404** (`commons/impl/.../TenantResourceNotFoundException.java:19-24`).
- **Impacto**: (a) `RF-MR-03` (`SPEC.md:928`, "alvo soft-deleted ⇒ **aceito**") não passa — a cadeia
  de ACL nunca é montada para o alvo inativo; (b) pior que não passar: o `404` **escapa** como
  resposta, e `INV-F4` (`:998`) proíbe "404 de recurso" no lookup; (c) a §3.4 (`:455-456`) manda
  relançar intacto `TenantResourceNotFoundException`, o que institucionaliza o vazamento para esse caso.
- **Correção mínima** (uma frase em §3.4 + um item em §8.1): montar a cadeia do alvo inativo pela
  pasta (`AclContextAssembler.folderChain(...)` já é público) a partir de uma leitura **sem** filtro
  de `deleted_at` — o mesmo método novo que a própria SPEC manda criar —, ou declarar em §12/Q que
  alvo soft-deleted **não** é referenciável e emendar o `ADR.md:218-219` (o que exige ADENDO).

### 🔴 N4 — `POST /fields` obrigatório contradiz o §3.6 congelado do ADR-001

- **SPEC**: `SPEC.md:557-559` (`multi`, `searchable`, `ordinal` obrigatórios), `:562` (`valueRules`
  obrigatório), `:568-570` ("os **4** novos obrigatórios passam a ser exigidos"), `:850-855` (§4.2,
  "Correção de contrato"), `:931` (`RF-MR-06`: "sem declarar ⇒ `400`"), `:1113` (R-13 declara o custo).
- **ADR**: `ADR.md:296-298` — "campo novo nasce `is_required=false`, `searchable=false`, `ordinal=0`,
  `value_rules='{}'` (PRD decisão 3) **salvo o que o DTO declare**"; e o DDL congela
  `is_multi BOOLEAN NOT NULL DEFAULT FALSE` (`ADR.md:120`).
- **Problema**: "nasce com o default salvo o que o DTO declare" é comportamento **observável** de
  §3 do ADR: omissão ⇒ default, não erro. A SPEC troca omissão por `400` na rota **existente**
  `POST /internal/types/{id}/fields` — mudança de contrato de §3 sem emenda. A própria SPEC
  declara que "se este documento divergir do ADR em qualquer item de §3, o ADR vence e esta SPEC
  está errada" (`:108-109`).
- **Correção mínima (não exige decisão de produto)**: manter os defaults do ADR no `POST`
  (wrapper `Boolean`/`Integer` + mapper aplicando default quando `null`) e exigir `@NotNull` **apenas
  no `PUT`**, via *validation groups* (`@NotNull(groups = Put.class)`). Isso preserva §3.6 do ADR,
  preserva `RF-MR-06` no espírito (GET→edita→PUT deixa de gerar 409 espúrio, que era o defeito A1)
  e elimina R-13. Alternativa: `ADENDO-02` aprovado pelo owner — o mesmo instrumento usado para a `Q-01`.

### 🟠 N2 — "duas — e só duas — origens" de `503` é falso; a origem extra vaza nome de subsistema

- **SPEC**: `SPEC.md:448-456` ("Duas — e só duas — origens") e `:896`/`:729-732` (corpo fixo).
- **Código**: o resolvedor descrito em `:439-442` chama `acl.currentSubject()` e `acl.documentChain(...)`
  — ambos de `AclContextAssembler`, **não** de `AclGate`:
  - `currentSubject()` lança `unavailable("ACL group membership snapshot is unavailable")`
    (`AclContextAssembler.java:56-66`) ⇒ `BaseException`, `HttpStatus.SERVICE_UNAVAILABLE`;
  - `documentChain(...)` lança `unavailable("Document inheritance snapshot is unavailable")`
    (`:76-79`) e `chainFromPath(...)` lança `"ACL inheritance snapshot is incomplete"` (`:210-213`).
- **Impacto**: (a) esses `503` **não** viram `MetadataLookupUnavailableException` (a SPEC só mapeia o
  `503` "lançado pelo próprio `AclGate.load`", `:450-452`), logo viajam com mensagem interna e
  quebram a promessa de corpo neutro (S-6); (b) `currentSubject()` executa
  `membershipQuery.findActiveGroupIds` — **1 query** (`GroupMemberRepository.java:89-95`) — por
  chamada; se o resolvedor resolver o sujeito "por elemento" (`:430-434`) e o campo for multi, isso é
  N+1 silencioso e contamina o delta de `RNF-MR-01(c)` (`:965`).
- **Correção mínima**: (i) resolver `NodeSubject` **uma vez** por requisição (fora do laço de
  elementos) e (ii) incluir `currentSubject`/`documentChain` na lista de origens que viram
  `MetadataLookupUnavailableException` (ou declarar, em §4.4, que essas duas ficam com o corpo
  genérico de 503 — e provar por IT).

### 🟠 N3 — `DocumentTypeUsageProvider` só tem `Noop`: o "Antes" de `E6` e o passo 2 do `delete` não acontecem

- **SPEC**: `SPEC.md:812` (E6 "Antes: … `409` (`TypeInUseException` + `documentCount`) se houver
  documento") e `:628` ("`usageProvider.countDocumentsByType(id) > 0` ⇒ `TypeInUseException` 409 …
  inalterado, `:216-219`, F32").
- **Código**: a única implementação de `DocumentTypeUsageProvider` é
  `NoopDocumentTypeUsageProvider` (`metadata/impl/.../service/NoopDocumentTypeUsageProvider.java:9-14`,
  `return 0`), anotada `@Component`; `grep -rn "implements DocumentTypeUsageProvider"` ⇒ **1** hit (o
  Noop). Logo `count > 0` **nunca** é verdadeiro em produção e o `TypeInUseException` de
  `DocumentTypeServiceImpl.java:217-219` é código morto.
- **Impacto**: o "Antes" do contrato está errado — hoje `DELETE /types/{id}` de tipo **com
  documentos** não devolve `409`, devolve `500` (violação `documents_document_type_id_fkey` no
  commit, sem `flush` na transação). Depois da correção (passo 5 com `flush()`), continuará `500`
  — porque a FK violada não é `fk_metadata_definition_lookup_type` e o passo 6 relança. Não é
  regressão de status, mas a SPEC vende "continua `204`/`409` nos casos de hoje" e o PLAN pode
  escrever IT esperando `409`.
- **Correção mínima**: ajustar o "Antes"/"Depois" de `E6` e o passo 2 ("dormant: provider é Noop —
  `R-` novo, fora deste ciclo") ou remover o passo 2 do escopo desta SPEC.

### 🟡 N5 — `Q-02`/`Q-03` são decisões de contrato registradas só em prosa de SPEC

- **SPEC**: `:1186` (Q-02 "decisão do owner (PRD/§16 não a cobre; registrada nesta rodada)") e
  `:1187` (Q-03 idem).
- **Problema**: `PRD §16` exige ("`Q-02` e `Q-03` permanecem abertas e são resolvidas pelos ADRs
  (b/c) ou por emenda de critério, **nunca em silêncio**"). A `Q-01` recebeu artefato durável
  (`ADENDO-01`, `accepted`); `Q-03` cria um **código de erro novo** no contrato (`LOOKUP_TARGET_IN_USE`)
  e `Q-02` cria um `503` novo no caminho de escrita — ambos sem `ADENDO-0N` equivalente.
- **Correção mínima**: um único `ADENDO-02` (Q-02 + Q-03) com data/autor, ou citar em §13 o arquivo
  onde a decisão foi registrada (ex.: `workflow-state.json` + ata do portão).

## R2.6 — Autocrítica (o que eu errei ou exagerei na rodada 1)

1. **Nenhum falso positivo a retirar.** Os 5 🔴 e os 6 🟠 da rodada 1 se confirmaram na leitura direta
   do código (linhas reconferidas nesta rodada). Os dois pontos que eu havia marcado como
   `NÃO VERIFICADO` (`SPEC.md:51` → pom de `metadata/web/internal`; `DocumentControllerIT:118-128`)
   foram conferidos agora: o `EXPECTED` de `DocumentTypeSecurityIT:25-33` tem 8 entradas e **não**
   varre o controller (o defeito que eu descrevi é real), e o IT de documento assere **só** o status.
2. **Minha sugestão de correção do C5 era pior que a adotada.** Eu propus "validar em
   `MetadataSchemaValidator` ⇒ `422`"; o autor colocou `400` na borda e `422` no domínio. A escolha
   dele respeita `handleValidation` (`GlobalExceptionHandler.java:225-231`) e não promete o que o
   código não faz — o `400`/`422` duplo está correto e declarado. Não há achado contra isso.
3. **Rigor que eu não apliquei na rodada 1 e apliquei agora**: eu tratei a §3.4 como "implementável"
   porque a *existência* do alvo tinha a leitura certa prescrita. O helper de **cadeia de ACL** usa
   o filtro de soft-delete — o que eu não abri na rodada 1. É o defeito N1 e é meu.

## R2.7 — Respostas às perguntas de segunda rodada

### P1 — Coesão (critério 4 do gate): passa formalmente, falha na substância

- **Formalmente ✅**: arquivo único, domínio declarado, escopo negativo verificável.
- **Substância**: o documento cresceu **431 linhas** e a maior parte é **redeclaração**. O par
  `422 FIELD_KEY_IMMUTABLE` × `409 FIELD_IMMUTABLE` aparece em **9** lugares (header `:11-18`, §0.1
  `:87`, §1.1 `:103`, §3.6 `:530-539`, §3.6.1 `:541-548`, §4.4 `:890,893`, `RF-MR-08` `:933`, §8.2
  `:1030`, §13 `:1185`, §0.3 `:1263`); o `503` de Q-02 em **9** (`:448-456`, `:729-732`, `:813`,
  `:896`, `:941`, `:1002`, `:1110`, `:1186`, `:1266`). Redundância já produziu **drift real**:
  três recortes diferentes para o mesmo bloco de código (`:250-258` / `:251-258` / `:256-258`, ver
  C5) e `findByCompany` citado como `:48-81` quando o método vai até `:89`
  (`DocumentTypeRepository.java`).
- **Seções a podar (recomendação, não bloqueio)**: §0.3 (`:1255-1286`, 32 linhas de changelog de
  revisão — pertence ao `REVIEW-*.md`/`spec-developed.md`); §0 reduzido aos fatos dos quais o
  contrato depende (F11, F22, F26-F35) — F1..F10/F15-F21 são contexto de implementação.
- **Contradições internas**: nenhuma além de N1/N4. §4.5 × §4.4 (`TypeInUse` 409) está coerente
  (`:911-914`), `C8` × Q-04 coerente (`:242` × `:1188`), `INV-E9/E10` coerentes com §2.2.

### P2 — `Q-04` e `Q-05` são não bloqueantes?

- **`Q-04` (FK tenant-cega) — não bloqueante, com uma condição.** Não invalida RF porque a garantia
  que os RF exigem é de **aplicação** e é testável: `RF-MR-03` (404 na definição, `:928`),
  `RF-MR-11(a/c)` (`:936`), `INV-E10` (`:989`). A garantia fica 🟠 — idêntica à EX-01
  (`security-standard.md` §5.2), que já é `partial` por decisão do owner. **Condição**: só continua
  não bloqueante depois de corrigido N1 — hoje o caminho que deveria fechar o lookup devolve 404 em
  um caso legítimo.
- **`Q-05(a)` (oráculo de latência) — não bloqueante.** Nenhum RF promete resistência a timing;
  `RF-MR-03` promete **corpo** byte-idêntico, e isso a SPEC cumpre (uma via de erro, `:457-459`).
  A mitigação declarada (`DocumentLookupResolverTest` com `times(1)`/`times(0)`, `:465-467`) é real
  e mensurável.
- **`Q-05(b)` (sem teto de campos/tipo e de elementos/multi) — não bloqueante, mas é dívida, não
  controle.** `RNF-MR-05` (`:952`) declara explicitamente que esses dois tetos ficam fora; logo
  `RNF-MR-05` **não** pode ser citado depois como "volume fechado". Nenhum RF depende disso.

### P3 — Alguma correção introduziu achado novo?

Sim: **N1, N2, N3, N4, N5** (acima). Sobre as duas hipóteses da pergunta:

- **`400` de borda × `406` de validação de metadado: não colidem.** São recursos distintos — `400`
  valida o **schema** (`FieldSaveDTO`, `POST/PUT /types/{id}/fields`) e `406` valida o **valor**
  (`metadata_json` no write de documento). Ordem declarada em `:572-574`: bean validation antes do
  serviço. O caso aparentemente ambíguo (`ordinal=-1` ⇒ `400` na borda, `422` no domínio) está
  declarado e é coerente: `422` só ocorre para chamador que **não** passou pela borda (`:894`).
- **`CodedException` × `handleBase`: não duplica `code`.** `body()` (`GlobalExceptionHandler.java:339-344`)
  emite só `message`+`status`; o `code` vem de **um** dos ramos. Nenhuma classe do ciclo implementa
  dois ramos (`TypeInUseException` implementa `CountedConflict`; as 4 do ciclo implementam
  `CodedException`; `MetadataLookupUnavailableException` não implementa nenhum) ⇒ `putAll` de
  `extraBody()` (vazio por default) não colide.

### P4 — `RF-MR-15..18` têm prova executável e não vácuo?

| RF | Executável? | Vácuo? | Evidência |
|---|---|---|---|
| `RF-MR-15` | **sim** | **não** — tem caso positivo (409), caso de liberação (204 após remover o campo) e caso de borda (auto-referência ⇒ 204); asserção negativa de `documentCount` ausente no corpo | `SPEC.md:940`, bloco (h2) `:1030`; mecanismo `:625-637`; FK nomeada existe (`ADR.md:140-141`) |
| `RF-MR-16` | **sim** | **não** — `@MockitoSpyBean AclGate` (interface + precedente `EveryoneAuditRollbackIT.java:26`), caso **controle** com o mesmo payload sem lookup ⇒ `201`, asserção por substring negativa (`ACL`/`acl`/`code`/`violations`) | `SPEC.md:941`, `:1033`; `AclGate.java` (interface), `AclGateImpl.java:55-73,146-151,186-192` |
| `RF-MR-17` | **sim** | **não** — 5 `400` + 1 `422` + **contagem por JDBC inalterada** + ausência do `409 "field key already exists"`; o asserção de contagem é o que impede o teste de passar sem a feature | `SPEC.md:942`, bloco (j) `:1030`; catch a discriminar em `DocumentTypeServiceImpl.java:251-258` |
| `RF-MR-18` | **sim** | **não** — 4 `422` (incluindo `(a+)+$`, 201 chars, `a**`, não-compila) + controle positivo `201` + "nenhum upload disparado" | `SPEC.md:943`, bloco (i) `:1030`, §3.9 `:737-765` |

Ressalva de **N3** sobre `RF-MR-15`: o RF não depende do passo 2 (`TypeInUse`), só do passo 4 —
portanto não é vácuo. A ressalva é sobre o "Antes" de `E6`, não sobre a prova.

## R2.8 — Veredito da rodada 2

**REPROVADO** — e a reprovação **não** é regressão: os 5 🔴 e os 6 🟠 da rodada 1 estão corrigidos,
com mecanismo verificado no código (5/5 e 6/6). O que reprova são **dois achados novos, ambos de
contrato e ambos de correção barata**:

1. **N4** (`POST` obrigatório × §3.6 do ADR-001) — a correção do A1 avançou sobre o texto congelado
   do ADR. Resolve-se com *validation groups* (POST com default do ADR, PUT obrigatório) **ou** com
   `ADENDO-02`; não precisa de terceira rodada de desenho.
2. **N1** (`RF-MR-03`, alvo soft-deleted) — o helper de cadeia de ACL prescrito usa
   `findActiveByIdAndCompany` e devolve `404`, o que quebra o critério de aceite **e** o `INV-F4`.
   Resolve-se com uma frase em §3.4 sobre como montar a cadeia do alvo inativo (ou emenda do ADR,
   se a decisão for não aceitar alvo apagado).

Somam-se **N2** (enumeração falsa das origens de `503` + `NodeSubject` resolvido por elemento), **N3**
(o `409 TypeInUse` do "Antes" de `E6` é código morto — provider Noop) e **N5** (`Q-02`/`Q-03` sem
artefato durável). Nenhum deles exige redesenho; N1/N4 impedem o portão P1→P2 porque um RF não pode
passar como escrito.

**Condição objetiva para aprovar na 3ª rodada**: (i) `RF-MR-06`/§3.6.1 sem contradizer
`ADR.md:296-298`; (ii) §3.4 com o caminho de cadeia para alvo inativo (ou emenda declarada);
(iii) §3.4/§4.4 enumerando **todas** as origens de `503` (ou provando que as extras viram
`MetadataLookupUnavailableException`); (iv) "Antes"/passo 2 de `E6` corrigidos.

---

# Rodada 3 (final) — 2026-10-27

> **Artefato revisado**: `.spec/backend/metadata-rich-fields/SPEC.md` — **1149** linhas (era 1286),
> `status: draft`, commit `c1c9522`.
> **Escopo travado**: os 5 achados da rodada 2 (`N1..N5`), a poda (§0.3 → referências) e a checagem
> de contradição nova. **Não** reabro `C1..C5`, `A1..A6`, `S1..S5` (rodada 1) nem os 6 🟠 da rodada 2
> — reconferidos por amostragem e sem sinal de regressão.
> **Método**: cada linha da §0.2 (`SPEC.md:1138-1149`) foi conferida **no código-fonte e no ADR**,
> não na declaração do autor. Regra de veredito: `sim` = o mecanismo existe **e** produz o efeito
> prometido; `parcial` = metade do mecanismo está certa e a outra metade não; `não` = o defeito da
> rodada 2 persiste.
> **Limite do loop**: 3ª e última rodada. O que exigisse desenho novo **não** entra; o que entra é
> erro de contrato com correção mecânica, e é escalado ao humano.

## R3.1 — Tabela de fechamento

| item | fechado? | evidência (SPEC ↔ código) | residual |
|---|---|---|---|
| **N1** — alvo soft-deleted sem `404` | **parcial** | **Passo 1 — correto:** `SPEC.md:392-396` cria `findByIdAndCompanyIncludingDeleted` "JPQL parametrizada, sem `deletedAt IS NULL`". Confirmado que **não existe** hoje: `grep -rn IncludingDeleted backend --include='*.java'` ⇒ **1** hit, `AbstractRepository.java:209` (`findByIdIncludingDeleted(J id)`, native query **sem** `company_id` — não serve, e a SPEC não o cita). O filtro que a SPEC manda evitar está onde ela diz: `DocumentRepository.java:19-27`, condição `d.deletedAt IS NULL` em `:21`. **Passo 3 — errado:** `SPEC.md:399-404` proíbe `documentChain` (correto: `AclContextAssembler.java:76-78` usa `findActiveByIdAndCompany`) e prescreve `acl.folderChain(parentFolderId, companyId)` afirmando que é a cadeia **"idêntica"** à de `documentChain` `:84-86` ("pasta + ancestrais"). **Não é.** `AclContextAssembler.java:70-74` chama `chainFromPath(self.getPath(), folderId, …)` e `parseAncestorIds` **remove o próprio nó** (`:236` `all.removeIf(id -> id.equals(selfId))`), devolvendo **só os ancestrais da pasta**. `documentChain` só fica igual porque **acrescenta** o nó da pasta explicitamente em `:85`. Do outro lado, `AclChainBuilder.assemble` (`:100-118`, `nodes.add(new PathNode(targetId…))` em `:102`) monta `[alvo] + ancestrais recebidos` e **não** consulta o banco para completar a cadeia — a lista passada é autoritativa. ⇒ com `folderChain(parent)` a cadeia efetiva vira `[documento, avô…]` e **o nó da pasta-pai desaparece**: todo grant node-local na pasta imediata (o layout normal de ACL deste produto) deixa de ser avaliado, e o lookup passa a responder `LOOKUP_NOT_FOUND` para quem **tem** READ | **Bloqueante (1 erro de contrato, correção de 2 linhas).** Contradiz `ADR.md:223` ("o ator tem READ (L2) no documento alvo") e `ADR.md:235` ("**o mesmo L2 já usado na leitura de documento**" — que é `documentChain`, `DocumentServiceImpl.java:523,538`). Errata: §3.4 passo 3 = `List<PathNode> chain = [new PathNode(pasta.getId(), pasta.getDepth(), pasta.isInheritPermissions())] + acl.folderChain(pasta.getId(), companyId)`; §8.1 (`SPEC.md:967`) idem. **Agrava:** a prova planejada **não** distingue o erro — no IT o ator é o criador do documento e `DocumentServiceImpl.java:513-514` já lhe deu grant node-local (`ensureCreatorManage`) no **próprio documento**, logo `201` sai mesmo com a cadeia errada. *Fail-closed (nega acesso legítimo): não é buraco de segurança, é defeito funcional* |
| **N2** — origens de `503` e `NodeSubject` 1× | **parcial** | **Origens — todas reais e nos pontos citados:** O1 `DocumentServiceImpl.java:735-739` (`requireAclAvailable`, `!enforcementEnabled \|\| permissionService == null \|\| acl == null`) ✔; O2 `AclContextAssembler.java:59` e `:66` + helper `:216-218` ✔; O3 `:222`, `:233`, `:181` ✔; O4 `AclGateImpl.java:146-151`, `:67-72`, `:199-201`, `:190-192` ✔ (`SPEC.md:414-419`). A enumeração "duas — e só duas" **desapareceu**: o inventário tem 4 e cada uma tem contraparte medida. **Cache viável:** `RequestContextHolder` já é usado neste stack (`CompanyServiceImpl.java:398`), escopo request é por requisição (sem estado entre requisições) e o "holder delega direto sem request ativo" é implementável (`SPEC.md:445-448`). **Prova de 1× — inconsistente:** `SPEC.md:448-449` manda provar no **unit** (`DocumentLookupResolverTest`, 3 elementos ⇒ `times(1)`), mas a frase imediatamente anterior diz que **sem request ativo não há cache** — num unit sem MVC não há `RequestContextHolder` e `canReference` é chamado por elemento ⇒ `times(1)` **não passa**. O IT que a SPEC nomeia (`SPEC.md:979`, 3 elementos de lookup ⇒ `201`) prova **correção**, não **contagem** | Prova de contagem inexequível como escrita. Errata: ou o unit liga `RequestContextHolder.setRequestAttributes(...)` explicitamente, ou a contagem vira asserção de IT com `@MockitoSpyBean GroupMembershipQuery` + `verify(times(1))` (o precedente F30 já é usado em `MetadataLookupUnavailableIT`, `SPEC.md:981`). Mecanismo e desenho: **ok** |
| **N3** — `DocumentTypeUsageProvider` Noop / "Antes" de `E6` | **sim** | `grep -rn "implements DocumentTypeUsageProvider" backend --include='*.java'` ⇒ **1** hit: `NoopDocumentTypeUsageProvider.java:9-14` (`return 0`), exatamente o que `SPEC.md:609-611` declara. O "Antes" de `E6` (`SPEC.md:772`) deixou de vender `409`: diz `500` genérico nos dois casos de referência, com a FK nomeada (`documents_document_type_id_fkey`, auto-gerada em `V20260910003:28`) e o passo 2 como **código morto** (`DocumentTypeServiceImpl.java:217-219`). **Confirmação independente do 500:** não existe `@ExceptionHandler` para `DataIntegrityViolationException` em `GlobalExceptionHandler` (só `Exception.class` em `:312`) ⇒ 500 mesmo. **`E6` pós-correção é prova não vácuo:** o bloco (h2) (`SPEC.md:978`) asserta `409` + `code` + **ausência** de `documentCount` + tipo sobrevivendo + `204` após remover o campo + auto-referência ⇒ `204`; sem a feature o `DELETE` bate a FK nova e sai `500`, logo o teste fica vermelho | **Código morto nomeado é aceitável** (não é fachada): está declarado em `E6`, em §3.6.3 passo 2, em `R-14` (`SPEC.md:1046`) e — decisivo — §8.2 (h2) diz explicitamente que **não** prova o `409 TypeInUseException`. Nenhum RF ou IT depende dele (`RF-MR-15`, `SPEC.md:888`, só depende do passo 4) |
| **N4** — `POST` aditivo × `PUT` exigente (validation groups) | **sim** | ADR confere: `ADR.md:296-298` ("campo novo nasce … **salvo o que o DTO declare**", linha 298 = "`salvo o que o DTO declare`"). SPEC agora separa por verbo: `SPEC.md:543-546` ("a omissão é resolvida **no mapper** … `ADENDO-02` **não** foi necessário"), `:554-558` (grupo `Update extends Default`; `PUT` `@Validated(FieldSaveGroups.Update.class)`, `POST` `@Valid`), `:806-811` (§4.2) e `INV-F6` (`:948`). **Tecnicamente viável:** `@Validated(<grupo>)` em parâmetro de `@RequestBody` é o caminho suportado pelo Spring MVC 6 (hints de validação por grupo) e `Update extends Default` preserva as constraints existentes; `POST` com `@Valid` valida só `Default` e portanto **não** dispara `@NotNull(groups = Update.class)`. **Onde os defaults caem:** o mapper existe e é o lugar natural — `DocumentTypeWebMapper.toFieldDomain(FieldSaveDTO)` em `DocumentTypeWebMapper.java:91-102`; `@Valid @RequestBody` do `POST` em `DocumentTypeController.java:192-194`. `required` continua primitivo (`FieldSaveDTO.java:28`) e está declarado como residual em `R-07` (`SPEC.md:1039`) — pré-existente, não regressão | Nenhum bloqueante. Cosmético: §1.2 (`SPEC.md:106`) ainda escreve "`MetadataRegexGuard` … `metadata/api` (a interface em `commons/api`)" na mesma célula (a §3.8 é a fonte correta) |
| **N5** — durabilidade das decisões `Q-02`/`Q-03` | **parcial** | A subseção existe e tem a forma pedida: `SPEC.md:1103-1109` = `ID \| Decisão \| Data \| Quem decidiu \| Efeito neste contrato`, com 2026-10-27 e efeito rastreável (§3.4.1/§3.8/§4.4/`RF-MR-16` e §3.6.3/§4.1 `E6`/`RF-MR-15`). **Mas:** (a) **não é artefato externo** — o `N5` pedia `ADENDO-02` **ou** citação de onde a decisão foi registrada; o estado durável **não** contém nenhuma das duas: `workflow-state.json` não tem `LOOKUP_TARGET_IN_USE` nem decisão de `503` (`grep` ⇒ 0), e as entradas `Q-02`/`Q-03` do próprio arquivo (`workflow-state.json:1215-1216`) são **outras perguntas**; (b) **colisão de namespace:** `PRD.md:182` (§16, aprovado) declara "**Q-02 e Q-03 permanecem abertas**" e as define em `PRD.md:152-153` (`MetadataControllerIT` inexistente; filtro de C-05 inexistente). A SPEC reusa os mesmos IDs para 503/409 e os marca **RESOLVIDA** ⇒ quem ler PRD §16 e SPEC §13 lê estados opostos para o mesmo identificador. "Quem decidiu" = "owner" sem identidade, ao contrário do `ADENDO-01`, que tem proveniência (§5 do adendo) | Renomear para `Q-06`/`Q-07` (ou `Q-02b`/`Q-03b`) **e** registrar a decisão em artefato com proveniência (`ADENDO-02` + entrada em `workflow-state.json.prd_adr.adendos`, o mesmo mecanismo que a `Q-01` usou). Não invalida `RF-MR-15/16` (as provas são executáveis); invalida a **rastreabilidade** que `§9` (`SPEC.md:1020`) vende ("decisões do owner (§13)") |
| **Poda** (`§0.3` removida, 18 repetições → referência) | **sim** | `grep -n "§0\.3" SPEC.md` ⇒ **1** ocorrência, e é o changelog (`:1149`, "§0.3 removida") — **nenhum ponteiro órfão** para texto inexistente. Definições alcançáveis: par `422/409` em §3.6.1 (`SPEC.md:514-524`) + §3.8 (`:675-683`); `503`/origens em §3.4.1 (`:410-433`). Quem cita aponta para lá: §4.4 (`:843,846,849`), `RF-MR-08` (`:881`), §8.2 (g1/g2/g3, `:978`), §13 (`:1107`). **Citação do catch unificada e correta:** as 4 ocorrências (`:54`, `:230`, `:580`, `:1149`) usam **`:251-258`**, e `251` é o `try` / `258` o fim do `catch` em `DocumentTypeServiceImpl.java:251-258` — o recorte certo (o `250` citado antes era `entity.setDocumentTypeId`). Contagem final 1149 linhas, −137 líquidas | Cosmético: a seção nova é `## §0.2` **no fim do documento** (`:1138`), depois da §14; e existe `### 11.5` sem `11.1..11.4`. Numeração, não conteúdo |

## R3.2 — `spec-gate` 1..4 no estado final

| # | Critério | Veredito | Nota |
|---|---|---|---|
| 1 | Integridade arquitetural | **✅** | §1.1 (`:84-95`) remete ao `ADENDO-01` sem recriar decisão; §1.2 (`:100-114`) aloca `api/impl/web` e a interface em `commons/api` — dependência conferida dos dois lados: `document/api/pom.xml:37` e `metadata/api/pom.xml:37` já dependem de `atlas-ecm-commons-api`; §1.3 (`:116-136`) cobre as 5 rotas |
| 2 | Modelo de dados e eventos | **✅** | §2.1 (`:162-196`) em 6 `ALTER TABLE` — necessário, reexecutado: regex `ALTER_ADD_COLUMN` `SchemaAlignmentTest.java:546-547` + parse `:628-634`; pino `:99` intacto; JSONB pin `:353-357` cobre `addressJson/settings/subjectMetadata` e **não** `valueRules`, como a SPEC declara (`:330-332`). §2.5 "não aplicável" confere: `publisher` só em `DocumentTypeServiceImpl.java:94` e `:135`; `addField`/`removeField` (`:234-286`) não publicam; `schemaHash` `:308-316` deriva de `key:type:required` |
| 3 | Qualidade e testabilidade | **❌** | A estratégia §8 é executável e os 18 RF têm prova nomeada, **mas** o mecanismo de `RF-MR-03` (`:876`) está errado (N1): a cadeia prescrita não é a "mesma L2" do ADR (`ADR.md:235`) e a prova planejada (`:967`, `:978`) passa **com** a cadeia errada. Critério de aceite que não distingue "certo" de "errado" não é critério |
| 4 | Estrutura e escopo | **✅** | Arquivo único (o diretório tem `SPEC.md` + os 2 `REVIEW-*.md`); domínio em `:7-8` e §1.2; escopo negativo em §12 (`:1076-1089`). Ressalva só de numeração (R3.1, linha "Poda") |

## R3.3 — Contradições com `ADR-001` / `ADENDO-01`

**Uma** (a de N1), e é a que bloqueia:

1. `SPEC.md:399-404` × `ADR.md:223` e `ADR.md:235`. A SPEC afirma que `folderChain(pasta)` é "idêntica"
   à cadeia de `documentChain`; não é (`AclContextAssembler.java:70-74` + `:236` removem o próprio nó;
   `:85` o acrescenta só em `documentChain`). O ADR exige "o **mesmo** L2 já usado na leitura de
   documento" — e a leitura usa `documentChain` (`DocumentServiceImpl.java:523,538`).

**Nenhuma** nas demais frente que a rodada tocou: par `422 FIELD_KEY_IMMUTABLE` × `409 FIELD_IMMUTABLE`
transcrito exatamente como `ADENDO-01:24-30` (e `ADR.md:285,441` conferem); `POST` com defaults =
`ADR.md:296-298`; `deleted_at` fora do predicado = `ADR.md:224`; corpo do `406` (com `code`) =
`ADR.md §3.5`. Fora do ADR, uma contradição de **governança** registrada em N5 (`PRD.md:182` ×
`SPEC.md:1098-1099`).

## R3.4 — Provas vácuas entre `RF-MR-01..18`

**Nenhuma** no sentido estrito (RF que passa com a feature ausente). Os 18 foram relidos; os que
poderiam ser fracos têm controle: `RF-MR-12` separa explicitamente mock (a) de banco real (b);
`RF-MR-13` é o próprio gate; `RF-MR-16` tem controle `201` sem lookup e recusa a flag global (F29);
`RF-MR-17` asserta contagem por JDBC inalterada e ausência do `409` falso; `RF-MR-14` não compila sem
as colunas.

Duas **provas que não distinguem** — não são vácuas, são cegas ao defeito, e vão para o PLAN:

1. `RF-MR-03` (soft-deleted ⇒ `201`): no IT o ator é o criador e tem grant node-local no próprio
   documento (`DocumentServiceImpl.java:513-514`), logo o `201` sai **com ou sem** a pasta na cadeia.
2. `RNF-MR-01(b)` (`times(1)` do `NodeSubject`): inexequível no unit como escrito (N2).

## R3.5 — Autocrítica (achado meu da rodada 2 **retirado**)

- **Retirado:** em `R2.7/P1` eu usei como prova de *drift* que "`findByCompany` é citado como `:48-81`
  quando o método vai até `:89`". **Está errado.** `DocumentTypeRepository.findByCompany` fecha em
  `:81`; `:83-90` é `bindFilterParams`, outro método. A citação da SPEC (`:741`) está **correta** e a
  minha observação não vale como evidência de drift. Os outros dois exemplos de drift daquela lista
  (três recortes do `catch`, `findByCompany`) caem um; o do `catch` se confirmou e foi corrigido.
- Mantido: os 5 🔴 e 6 🟠 da rodada 1 (reconferidos por amostragem: `:251-258`, `:212-231`,
  `:288-294`, `:296-306`, `:735-739`) e `N2/N3/N4/N5` da rodada 2.

## R3.6 — Veredito da rodada 3

**REPROVADO — 1 bloqueante, correção mecânica, sem redesenho.**

Fecharam-se, com prova nos dois lados, **N3** e **N4** (e a poda). Ficaram **parciais** **N1** (o
passo 1 está certo; o passo 3 prescreve a cadeia errada e a prova não a distingue), **N2** (origens
certas e completas; a prova de contagem é inexequível como escrita) e **N5** (registro existe, mas não
é artefato com proveniência e colide com `PRD.md:182`).

O bloqueio é **um** e é de contrato: `SPEC.md:399-404` manda montar a cadeia de ACL sem a pasta-pai —
o que contradiz `ADR.md:223/235` e faria `RF-MR-03` negar READ legítimo em produção, **passando** nos
testes previstos. Como o loop está no limite, **não** peço rodada nova: a errata é de duas linhas
(§3.4 passo 3 + §8.1) e o portão humano pode aplicá-la e seguir para P2 com conferência de diff.
`N2`/`N5` são residuais declarados, corrigíveis no PLAN sem reabrir a SPEC.

---

## Verificação estreita da errata (2026-10-27)

> **Escopo:** só o fechamento de `N1` no commit `57b1095` (`SPEC.md:399-414`). `N2..N5` e `S-1..S-8`
> **não** são reabertos; o que aparece abaixo é o que a própria errata tocou, ou tocou pela metade.
> **Método:** linhas lidas **inteiras** (nenhum `cut -c1-200`) e código no estado atual do worktree.
> **Nada** foi editado além deste arquivo.

### E1 — Fórmula, prova e contradições

| item | veredito | evidência `arquivo:linha` | residual |
|---|---|---|---|
| **1. `[PathNode(pasta)] + acl.folderChain(pasta.id, companyId)`** (`SPEC.md:402`) | **correta** | `documentChain` monta literalmente isso: `AclContextAssembler.java:85` `chain.add(new PathNode(parent.getId(), parent.getDepth(), parent.isInheritPermissions()))` + `:86` `chain.addAll(chainFromPath(parent.getPath(), parent.getId(), companyId))`. `folderChain` (`:70-74`) é `:71` `findByIdAndCompany(folderId, companyId)` + `:73` `chainFromPath(self.getPath(), folderId, companyId)` ⇒ **mesma** chamada, com `selfId = pasta.id`. **Ordem:** `parseAncestorIds` remove o próprio nó (`:236`) e **inverte** para nearest-first (`:237-241`), logo `[pasta] + ancestrais` sai na ordem que `documentChain` produz. **Inclusão:** o builder **não** consulta o banco e prepende o alvo (`AclChainBuilder.java:100-118`; `:102` `nodes.add(new PathNode(targetId, 0, inherit))`), rejeitando o alvo na lista recebida (`:232-233`) — o alvo é o **documento**, então `[pasta, …]` é exatamente a forma esperada, igual ao precedente (`DocumentServiceImpl.java:537-538`). **Tipo:** `PathNode` é record de pasta (`PathNode.java:5`) dos dois lados. Nada difere | (a) `PathNode(pasta)` é abreviação: o record exige `(id, depth, inheritPermissions)` e o único campo lido na resolução é `inheritPermissions` (`AclChainBuilder.java:107`; `grep '\.depth()'` em produção ⇒ **0** hits). O PLAN deve fixar `pasta.getDepth()`/`pasta.isInheritPermissions()`, senão a paridade é nominal. (b) `PathNode(pasta)` exige a **entidade**, que `folderChain` já lê em `:71`: ou são **2 leituras da mesma linha** (+1 statement), ou o assembler ganha um método que devolve a cadeia completa. O `k = 3` de `SPEC.md:922` não conta isso — e é inalcançável de todo modo: documento não pode ter `ROOT` como pai (`DocumentServiceImpl.java:759-760`) e a raiz é `path = '/' \|\| id \|\| '/'`, `depth = 0`, `inherit_permissions = FALSE` (`RootFolderWriter.java:36,44,58-62`) ⇒ o pai de um documento tem **≥ 1** ancestral. (c) Pasta-pai **ausente** ⇒ `folderChain` responde `404` (`:72`), enquanto o precedente `documentChain` responde `503` (`:82-83`); a SPEC declara só `parentFolderId == null ⇒ 503` (`:414`) |
| **2. Comparação com `documentChain :84-86`** | **bate, elemento por elemento** | `:85` = nó da pasta com os **três** componentes; `:86` = `chainFromPath(parent.getPath(), parent.getId(), …)`, idêntico ao corpo de `folderChain` (`:73`). Não têm contraparte apenas `:77` (`findActiveByIdAndCompany`) e `:79-81` (503) — e é exatamente por isso que o passo 1 usa `findByIdAndCompanyIncludingDeleted` (`SPEC.md:392-396`). Ordem/inclusão/tipo: sem diferença | ver (a)/(b)/(c) acima |
| **3. Prova obrigatória — "grant só na pasta imediata"** (`SPEC.md:411-413`) | **insuficiente como escrita** | **Discrimina se** o ator for membro comum: cadeia correta `[doc, pasta, raiz]` × incorreta `[doc, raiz]`; o baseline da raiz é **node-local** (`NodePermissionResolver.java:104-107` — `grant_origin = ROOT_BASELINE` só entra quando `nodeId == targetId`; seed em `RootGrantSeederImpl.java:154-165`), logo não mascara. **Mas** dois atores mascaram, e a SPEC não os exclui: **(i) o criador** tem `MANAGE` node-local no **próprio documento** (`DocumentServiceImpl.java:513-514`) e o nó-alvo é **sempre** prependado (`AclChainBuilder.java:102`) ⇒ `201` com qualquer cadeia; **(ii) o `COMPANY_ADMIN`** tem `MANAGE` nível 4 na raiz (`RootGrantSeederImpl.java:167-187`, origem `ROOT_SEEDER`, que **não** é node-local) e a raiz está nas **duas** cadeias — `inherit_permissions = FALSE` na raiz só encerra o walk **depois** de adicioná-la (`AclChainBuilder.java:107-110`) ⇒ também passa com a cadeia errada | Falta: **(i) ator** = segundo membro ativo, **não** criador e **não** `COMPANY_ADMIN`; **(ii) grant** = `READ` (`COMPANY_USER`) **só** na pasta-pai imediata, nada para esse ator no documento, na raiz ou nos ancestrais; **(iii) asserção** = `201` + controle negativo com o mesmo grant movido para pasta **irmã** (fora da cadeia) ⇒ `406 LOOKUP_NOT_FOUND` byte-idêntico; **(iv) a prova que fecha de fato** — no unit, `ArgumentCaptor<List<PathNode>>` sobre `AclGate.load` assertando `ancestors.get(0).id() == parentFolderId` **e** `ancestors.get(0).inheritPermissions() == pasta.isInheritPermissions()`. É a única asserção que falha de forma determinística com a cadeia errada, sem depender da topologia de grants |
| **4. Contradição nova** | **2, ambas dentro do `N1`** | **(a) §8.1 ficou com a fórmula rejeitada:** `SPEC.md:976` ainda manda o unit provar "cadeia montada por `folderChain(parentFolderId, …)` e **não** `documentChain`" — é o que `:402` rejeitou; a minha errata da rodada 3 pedia "§8.1 idem" e o diff de `57b1095` não tocou essa linha. **(b) o motivo declarado em `:399-401` não se sustenta:** proíbe `documentChain` porque `:76-78` filtra soft-deleted — mas `AclGate.load` **também** lê o alvo por `findActiveByIdAndCompany`: `AclGateImpl.java:63-64` → `:194-196` (`targetInherits`) → `DocumentNodeInheritanceReader.java:52-53` → `AclContextAssembler.java:97` (`documentInherit`) → `404` em `:99`; o catch de `SPEC.md:436-438` converte esse `404` em `false` ⇒ **`406 LOOKUP_NOT_FOUND` para todo alvo soft-deleted**, contra `RF-MR-03` (`SPEC.md:885`, "alvo soft-deleted ⇒ `201`") e `ADR-001:224-225` (`deleted_at` não participa) | Fechar `N1` exige **dois** artefatos além da fórmula: (1) `SPEC.md:976` reescrito com o nó da pasta prependado (+ o captor do item 3); (2) decisão explícita para o **flag de herança do alvo soft-deleted** — ou `documentInherit` usa a leitura inclusive-deleted (`AclContextAssembler.java:97`), ou o resolvedor informa o flag do documento já lido no passo 1 (o que pede porta nova no `AclGate`, porque `load` o calcula internamente em `AclGateImpl.java:63-64`). Sem isso o `201` de `RF-MR-03` é inalcançável e o bloco `(c3)` de `MetadataFieldTypeIT` (`SPEC.md:987`) nasce vermelho |
| **5. Contradição com `ADR.md:223`/`:235`, `INV-F4`, `RF-MR-03`** | ADR: **nenhuma** · `INV-F4`: **nenhuma formal** · `RF-MR-03`: **uma** (= item 4b) | `ADR.md:223` = "o ator tem READ (L2) no documento alvo"; `ADR.md:235` = "o **mesmo** L2 já usado na leitura de documento" (`DocumentServiceImpl.java:523,538` = `documentChain`) — a fórmula nova cumpre os dois, porque o builder prepende o alvo de qualquer forma (`AclChainBuilder.java:102`). `INV-F4` (`SPEC.md:955`) segue de pé: nenhum `404` escapa, o catch de `:436-438` o converte em `false`. A frase de `:401` ("o que quebraria `RF-MR-03` e `INV-F4`") é **imprecisa** só quanto a `INV-F4` | O item 4b é o único que ainda quebra `RF-MR-03` |

### E2 — Veredito da verificação estreita

**A fórmula está certa; o `N1` não está fechado.** `SPEC.md:402` reproduz `AclContextAssembler.java:84-86`
sem diferença de ordem, inclusão ou tipo — o bloqueador da rodada 3 está resolvido **no texto do passo 3**.
O que impede o portão é o resto do fechamento: a prova obrigatória não fixa o ator (criador e
`COMPANY_ADMIN` passam com a cadeia errada — `DocumentServiceImpl.java:513-514`,
`RootGrantSeederImpl.java:167-187`), `SPEC.md:976` continua prescrevendo `folderChain` puro, e o alvo
soft-deleted segue devolvendo `false` por `documentInherit` (`AclContextAssembler.java:97` via
`AclGateImpl.java:63-64,194-196`), o que mata o `201` de `RF-MR-03`.

**VEREDITO FINAL: `ERRATA INSUFICIENTE`** — fórmula correta; prova e propagação não.
