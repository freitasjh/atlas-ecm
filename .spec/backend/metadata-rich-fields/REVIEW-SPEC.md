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
