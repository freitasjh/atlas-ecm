# REVIEW — Batch 3 · `metadata-rich-fields` (C-03)

> **Ciclo**: `.spec/backend/metadata-rich-fields/` · **Onda**: C-03 · **Batch**: 3 (`BE-11`..`BE-16`, F3)
> **Autor do código**: `developer-engineer` · **Revisor**: `code-reviewer` (somente leitura — nenhum arquivo de código, teste ou artefato de produção tocado)
> **Data**: 2026-10-28 · **Base**: `git diff` + untracked sobre `HEAD@050b263` (`feat(metadata): batch 2 de C-03`)
> **Regra aplicada**: achado só vale com `arquivo:linha` dos dois lados; linha lida inteira.

---

## 1. Veredito

**APROVADO COM RESSALVAS** — **0 🔴**, **4 🟠**, **9 🟢**.

O batch entrega `BE-11`..`BE-16` no lugar certo e com a ordem vinculante de `SPEC.md:617-631` transcrita **na sequência certa**: escopo → campo → `422 FIELD_KEY_IMMUTABLE` → `409 FIELD_IMMUTABLE` → schema `422` → lookup `404` → mutáveis + persist, **sem** evento. O par oposto do `ADENDO-01` está respeitado e provado nos dois sentidos. O `delete` faz `deleteByType` **antes** de `existsByLookupTypeId` e o `flush()` está **dentro** do `try`. O `catch` discriminado usa a API correta do Hibernate do reactor e a contraprova por mutação é **verificável na asserção**, não só na prosa.

Nenhuma ressalva é de forma: três são **prova/evidência** (o argumento "escopado" de `RF-MR-11(b)` é tautológico no fixture; a linha `SPEC.md:808-809` pede uma chamada que a própria §3.10 não lista; os totais de suíte declarados não se reproduzem) e uma é **comportamento latente** (o `catch` de corrida do `addField` está fora do caminho do `flush`, então a corrida de `uq` continua virando `500`).

---

## 2. Método — o que foi reexecutado (não herdado)

| Prova | Comando / artefato | Resultado |
|---|---|---|
| Suíte canônica completa | `JAVA_HOME=…/21.0.8-zulu ./mvnw clean install` (workdir `backend/`) | **BUILD SUCCESS**, `0` falhas / `0` erros / `0` skips · `Total time: 03:20 min` |
| Contagem real — unit (Surefire) | soma de `*/target/surefire-reports/*.txt` (124 arquivos, 1 por classe de teste existente) | **1189** |
| Contagem real — integração (Failsafe) | soma de `bootstrap/target/failsafe-reports/*.txt` (**105** arquivos) | **808** |
| Total medido | 1189 + 808 | **1997**, não 2126 (ver 🟠 F-4) |
| Delta do batch | `metadata/impl` antes `HEAD` = 17 + 9 = **26** (`git show HEAD:…`) → agora **80** (39 + 36 + 5) | **+54** unit ✅ |
| Delta do batch — IT | relatórios Failsafe: 104 → **105** classes; classe nova com 4 testes | **+4** IT ✅ |
| IT novo isolado | `./mvnw verify -pl bootstrap -am -Dit.test=MetadataFieldTypeIT` | `Tests run: 4, Failures: 0, Errors: 0, Skipped: 0` ✅ |
| Unidade do batch | `./mvnw test -pl metadata/impl -am` | 39 / 36 / 5 — `0/0/0` ✅ |
| API do `catch` | `javap -v` sobre `hibernate-core-7.4.5.Final.jar` | `getConstraintName()` **existe** e **não é** `@Deprecated`; `getKind()` também existe (ver 🟢 F-13) |
| Tradução de exceção | `DocumentTypeRepository` é `@Repository` (`:16`) sobre `AbstractRepository` (`@NoRepositoryBean`) | `PersistenceExceptionTranslation` aplica ⇒ `flush()`/`save()` entregam `DataIntegrityViolationException` ✅ |
| `save()` faz flush? | `AbstractRepository.java:38-46` (`savePrivate` → `entityManager.persist`) + `BaseEntity.java:23` (`GenerationType.UUID`) | **não** — o INSERT vai no flush (base do 🟠 F-1) |
| Regressão do validador | `grep -rn 'MetadataSchemaValidator.validateField('` em `src/main` | **2** chamadores (`DocumentTypeServiceImpl:277,337`) ⇒ nenhum fluxo existente é alcançado pelas regras novas ✅ |
| Escopo | `git status --short` | 5 `src/main` + 2 testes estendidos + 2 novos, todos em `metadata/{api,impl}` e `bootstrap/src/test` ✅ |

**Não reexecutei**: mutação de código (o protocolo proíbe editar). A verificabilidade da contraprova por mutação foi feita **por leitura da asserção** — §5(d).

---

## 3. Questão 1 — `catch` discriminado

### (a) A API existe na versão do reactor? **SIM.**

- `org.hibernate.exception.ConstraintViolationException#getConstraintName()` — confirmado por `javap` no jar do reactor (**Hibernate ORM 7.4.5.Final**), `public java.lang.String getConstraintName()`, **sem** `Deprecated`.
- O construtor de 3 argumentos usado pelo teste (`String, SQLException, String`) também existe (`:300-303` de `DocumentTypeServiceImplTest.java`).
- A cadeia de causas é a correta: `HibernateJpaDialect` traduz `ConstraintViolationException` → `DataIntegrityViolationException` **com a exceção do Hibernate como `cause`**, então o walk em `DocumentTypeServiceImpl.java:431-448` a encontra. O `instanceof` é checado **antes** do scan de mensagem em cada nó (`:433` vs `:439`) — ordem certa.

### (b) O fallback por literal na mensagem é seguro? **NÃO INTEIRAMENTE — 🟠 F-2.**

`DocumentTypeServiceImpl.java:439-446` faz `message.contains(known)` para cada nome de `KNOWN_CONSTRAINTS` (`:56-64`), em **todos** os nós da cadeia, inclusive no nó de topo (`DataIntegrityViolationException`) cuja mensagem o Spring monta com o texto do `ServerErrorMessage` do PostgreSQL — que traz `DETAIL:` com **os valores da linha**. `label` (2..120 chars, `MetadataSchemaValidator.java:71-74`) e `options` são texto livre controlado pelo cliente.

Consequência: se `getConstraintName()` vier nulo/vazio (driver, pool com proxy, `SQLException` já traduzida por outro delegate) **e** o valor gravado contiver, por exemplo, `uq_metadata_definition_type_key`, uma violação de `ck_metadata_definition_ordinal` passa a responder **`409` "field key already exists"** — exatamente a mentira de contrato que `SPEC.md:608-615` mandou eliminar. Não é vazamento cross-tenant (o `409` é do próprio request), é **motivo errado**.

Sugestões, em ordem de custo:
1. Ancorar o fallback na forma que o PostgreSQL emite, em vez de substring crua: `Pattern.compile("constraint \"([a-z0-9_]+)\"")` sobre a mensagem **folha** (`SQLException`), não sobre todos os nós.
2. Ou usar `ConstraintViolationException#getKind()` (`ConstraintKind.UNIQUE/FOREIGN_KEY/CHECK`, existe em 7.4.5 — ver 🟢 F-13) e só então casar o nome.
3. Mínimo aceitável: restringir o scan de mensagem ao **último** nó (o `SQLException`), reduzindo a superfície ao texto do servidor.

Nenhum teste cobre o caminho do fallback: `integrityFailure(...)` (`:299-305`) **sempre** preenche o nome, então `getConstraintName()` nunca devolve branco e `:439-446` não é exercitado. Um teste com `new org.hibernate.exception.ConstraintViolationException(msg, sqlEx, null)` fecharia a lacuna.

### (c) A prova `whenConstraintNotTypeKey_thenRethrows` cobre `ck_*` **e** `fk_documents_document_type_id_fkey`? **NÃO — e não precisa.**

- `DocumentTypeServiceImplTest.java:365-377` usa **um** literal: `ck_metadata_definition_ordinal` (`:369`). Cobre a família `ck_*` por amostragem.
- `documents_document_type_id_fkey` está em `KNOWN_CONSTRAINTS` (`:64`) mas é provado **noutro** caminho: `whenOtherFkViolation_thenRethrows` (`:775-788`), que é do `delete` — e ali é o caso certo, porque essa FK só pode estourar no `delete` do tipo.
- `fk_metadata_definition_lookup_type` é provado nos dois sentidos: relança no `addField` (implicitamente, pelo mesmo predicado) e vira `409` no `delete` (`:761-773`).
- Resíduo: `ck_metadata_definition_group_key`, `ck_metadata_definition_lookup_type`, `ck_metadata_definition_value_rules` e `ck_metadata_definition_field_type` existem em `:58-62` **sem nenhum teste que os nomeie**. O helper é o mesmo, então a cobertura por equivalência é razoável — registro como 🟢 F-12, não como defeito.

### (d) A contraprova por mutação é verificável no teste? **SIM.**

- Mutação "`catch` genérico" (voltar a `throw new FieldKeyExistsException(...)` para todo `DataIntegrityViolationException`): `DocumentTypeServiceImplTest.java:373-376` assere `isInstanceOf(BaseException.class)` **e** `isNotInstanceOf(FieldKeyExistsException.class)` **e** `hasCause(checkViolation)`. Com o `catch` genérico o tipo vira `FieldKeyExistsException` ⇒ **vermelho**. A afirmação é falsa-ificável pela asserção, não só pela prosa. ✅
- Mutação simétrica no `delete` (mapear tudo para `LookupTargetInUseException`): `:784-787` assere `isNotInstanceOf(LookupTargetInUseException.class)` + `hasCause(documentsFk)` ⇒ **vermelho**. ✅
- **Porém**: a mutação "`constraintName` devolve o literal errado" **não** é detectável — nenhum teste exercita dois nomes concorrentes na mesma mensagem (ver 🟠 F-2).

---

## 4. Questão 2 — `BE-15`, ordem dos 7 passos

| Pergunta | Resposta | Evidência |
|---|---|---|
| `InOrder` está de fato assertado? | **Sim, para os 4 passos observáveis** | `DocumentTypeServiceImplTest.java:704-708` — `findByIdAndCompany(tipo)` → `findByTypeAndKey` → `findByIdAndCompany(lookup)` → `update` |
| `409` antes do `422` de schema? | **Sim** | `DocumentTypeServiceImpl.java:328-334` (imutáveis) antes de `:337` (`validateField`); prova em `DocumentTypeServiceImplTest.java:609-629` |
| `422 FIELD_KEY_IMMUTABLE` antes do `409` de tipo? | **Sim** | `DocumentTypeServiceImpl.java:325-327` antes de `:328-334`; prova em `DocumentTypeServiceImplTest.java:631-650` |
| Estado intacto (`update never`) em toda recusa? | **Parcial** | assertado em 4 de 8 recusas: `:493, :515, :537, :561`. **Ausente** em `:609-629`, `:631-650`, `:652-675`, `:595-607` — 🟢 F-8 |

Os passos 3, 4 e 5 são computação pura (sem colaborador), então não há o que ordenar por `InOrder`; a ordem que carrega contrato (escopo → campo → schema → lookup → persist) está coberta. O nome `whenSevenSteps_thenInOrder` promete 7 e assere 4 — 🟢 F-7.

Terceiro par oposto (schema `422` antes do lookup `404`) também está provado: `:652-675`, inclusive com `verify(repository, never()).findByIdAndCompany(foreign)` em `:675` — o lookup **não** é tocado quando o schema já falhou. ✅

**Não há mutação de estado na recusa**: `applyMutableChanges` (`:409-421`) muta um `candidate` **desacoplado** (`mapper.toDomain(current)` devolve objeto novo e copia `valueRules` em `DocumentTypeDomainMapper.java:54-56`), e `current` só recebe `set*` em `DocumentTypeServiceImpl.java:340-346`, **depois** das duas validações. A entidade gerenciada não é sujada em request recusada. ✅

---

## 5. Questão 3 — `BE-16` (`delete`)

| Pergunta | Resposta | Evidência |
|---|---|---|
| Ordem `deleteByType` → `existsByLookupTypeId` → `delete` → `flush`? | **Sim**, e assertada | `DocumentTypeServiceImpl.java:240-248`; `InOrder` em `DocumentTypeServiceImplTest.java:724-728` |
| `flush()` **dentro** do `try`? | **Sim** | `DocumentTypeServiceImpl.java:245-254` — `try` abre em `:245`, `flush()` em `:248`, `catch` em `:249` |
| Auto-referência devolve `204` (não `409` falso)? | **Sim no código, prova fraca no unit** | código: passo 3 (`:240`) apaga os campos do próprio tipo antes do passo 4 (`:241`) ⇒ `existsByLookupTypeId` não conta a auto-referência. Teste `whenSelfReferencing_thenDeleted` (`:746-758`) **não modela** auto-referência: `existsByLookupTypeId` é stub `false` (`:751`) e não existe campo apontando para si — 🟢 F-6 |
| FK de documentos relança (não vira `LOOKUP_TARGET_IN_USE`)? | **Sim** | `DocumentTypeServiceImpl.java:250-253` (`LOOKUP_FK.equals(...)` senão `throw residual`); prova `:775-788` |

Extras verificados:

- `existsByLookupTypeId` **antes** de `deleteByType` produziria `409` falso — a ordem está correta e o comentário `:238-239` registra o porquê.
- `deleteByType` é bulk JPQL (`MetadataDefinitionRepository.java:87-92`): `executeUpdate()` roda imediatamente, então o `COUNT` do passo 4 já vê o estado pós-delete ✅.
- `deleteByType` antes de um `409` **não** deixa resíduo: `LookupTargetInUseException` é `BaseException` → `RuntimeException` (`BaseException.java:8`) ⇒ rollback desfaz o bulk delete, e `whenLookupReferenceExists_thenLookupTargetInUse` (`:732-742`) assere `delete`/`flush` `never()`.
- `repository.delete(existing)` (`:244`) fica **fora** do `try` vigiado: se a remoção em si estourar (não o flush), vira `500`. É o mesmo desenho de `SPEC.md:645-651` (que só vigia o flush) — não é desvio.
- `TypeInUseException` e o passo 2 estão intactos (`:234-237`) ✅.

---

## 6. Questão 4 — `BE-14` (`addField`)

| Pergunta | Resposta | Evidência |
|---|---|---|
| Defaults do `POST` capturados por `ArgumentCaptor`? | **Sim** (`multi=false`, `searchable=false`, `ordinal=0`, `valueRules` declarado) | `DocumentTypeServiceImplTest.java:338-346` |
| O `typeId` passado ao repositório é o **escopado**? | **Assertado, porém tautológico** | `:347` — 🟠 F-3 |
| O `L-3` guard assere `status ∈ {422,404}` **e** `save never`? | **Sim** | `:418-440` — `isInstanceOfAny(MetadataSchemaException, ObjectNotFoundException)` (`:435-437`) + `never()).save` (`:439`) |

Observações que sustentam o "sim" e as que sustentam o "tautológico":

- **Defaults**: `applyCreationDefaults` (`DocumentTypeServiceImpl.java:393-395`) só copia `valueRules`; `multi`/`ordinal`/`searchable` são **primitivos do domínio** (`MetadataDefinition.java:21-24`) e já nascem `false/0/false` — o javadoc `:388-392` declara exatamente isso. O captor prova o efeito (`:343-346`). `_INV-F6` atendido: omissão no `POST` não é erro.
- **`L-3`**: `isInstanceOfAny` falha se a implementação devolver `BaseException` puro (`500`) — o conjunto é de fato fechado. O `lenient()` de `:425-431` é justificado no comentário e **não** congela ordem. ✅
- **Lookup escopado**: `whenLookupTypeFromOtherTenant_thenNotFound` (`:379-393`) + `whenLookupTypeScoped_thenSaved` (`:396-415`, verifica `companyId` no `:413`) provam `validateLookupScoped` (`DocumentTypeServiceImpl.java:401-407`) com o tenant corrente — **aqui** a prova é real (o `companyId` não é tautológico).
- **Tautologia do argumento**: ver 🟠 F-3.

---

## 7. Questão 5 — nenhum evento publicado

**Sim, nos dois caminhos.** `verify(publisher, never()).publish(any())` em:

- sucesso: `DocumentTypeServiceImplTest.java:471` (dentro de `whenUpdateFieldMutables_thenPersistedWithoutEvent`, `:447-472`);
- no-op: `:591` (dentro de `whenLookupOmitted_thenNoOp`, `:565-592`).

E o código não tem `publisher` em `updateField` (`DocumentTypeServiceImpl.java:314-357`), em `addField` (`:267-305`) nem em `delete` (`:230-263`) — `SPEC.md:535`/`§2.5` cumprido. `removeField` também não publica (pré-existente). ✅

---

## 8. Questão 6 — pendência 1 do autor: `RF-MR-11(b)`

### 8.1 O que a SPEC pede, literalmente

| Fonte | Texto | Consequência |
|---|---|---|
| `SPEC.md:936` (`RF-MR-11(b)`) | "unit que assere **o argumento** (`verify(definitionRepository).findByType(idDoTipoCarregado)`, idem `findByTypeAndKey`/`existsByTypeAndKey`/`deleteByType`/`existsByLookupTypeId`) nos caminhos `findById`/`addField`/`updateField`/`removeField`/`delete`" | leitura natural = **matriz** (cada método de repositório no caminho que o usa) |
| `SPEC.md:808-809` (§3.10, "Prova") | "`verify(definitionRepository).findByType(idDoTipoCarregado)`) em `addField`/`updateField`/`removeField`/`findById`" | leitura literal = `findByType` em **4** caminhos |
| `SPEC.md:795-803` (§3.10, inventário) | `findByType` tem chamador em `attachFields`/`schemaHash` (`findById`, `update`, `patchStatus`); `addField` → **`existsByTypeAndKey`** | **contradiz** `:808-809` |

O autor **não inventou** a chamada (`DocumentTypeServiceImpl.java:267-305` não tem `findByType`), e não deveria: criá-la custaria um `SELECT` a mais por `addField` e quebraria o inventário de §3.10 e o baseline de `RNF-MR-01(c)` (`SPEC.md:963`). Provar o argumento em `existsByTypeAndKey` é o que a **matriz** pede.

### 8.2 Veredito explícito sobre a pendência 1

> **`RF-MR-11(b)` NÃO está plenamente satisfeito — exige emenda da SPEC *e* duas asserções que faltam.** A pendência do autor está corretamente diagnosticada, mas a conclusão dele ("provado em `existsByTypeAndKey`, logo satisfeito") cobre só **1 dos 5** pontos da matriz.

Estado medido do argumento escopado, caminho por caminho:

| Caminho | Método | Asserção de argumento hoje | Situação |
|---|---|---|---|
| `findById` | `findByType` | **nenhuma** — stub `any()` em `:158` e `:288`, nunca `verify` | 🟠 **falta** |
| `addField` | `existsByTypeAndKey` | `:347` (`eq(existing.getId())`) | ✅ presente, mas tautológica (F-3) |
| `updateField` | `findByTypeAndKey` | `:706` + todos os stubs `eq(...)` | ✅ presente |
| `removeField` | `findByTypeAndKey` | `:276` — `any(), any()`, **sem** `verify` de argumento | 🟠 **falta** |
| `delete` | `deleteByType` / `existsByLookupTypeId` | `:725-726` | ✅ presente, mas tautológica (F-3) |

As duas asserções que faltam **não exigem código de produção novo** (as chamadas já existem em `attachFields:456` e `removeField:366-368`) — são 2 linhas de `verify`.

**Emenda da SPEC necessária** (não é opcional): `SPEC.md:808-809` nomeia `findByType` em `addField`/`updateField`/`removeField`, o que é falso pelo próprio inventário de `:795-803`. A linha deve passar a dizer: *"unit assere o argumento em cada consulta do inventário de §3.10 — `findByType` em `findById`/`update`/`patchStatus`, `findByTypeAndKey` em `updateField`/`removeField`, `existsByTypeAndKey` em `addField`, `deleteByType`/`existsByLookupTypeId` em `delete`"*. Sem isso, o próximo revisor cobra uma chamada que não deve existir.

---

## 9. Questão 7 — `MetadataFieldTypeIT` (novo, 100 linhas)

**Blocos futuros ficam reservados sem conflito, e não há duplicação com `BE-32`.**

- Reserva **declarada na classe**: `MetadataFieldTypeIT.java:24-26` nomeia os blocos que **não** entram (`definição`, `ADENDO-01`, guarda de regex, validação de entrada, `DELETE` com lookup) e diz que entram em `BE-27`/`BE-32`. ✅
- Conteúdo atual = exatamente `BE-13`: ordem `(ordinal, key)` (`:66-78`), lista vazia (`:80-84`), `existsByLookupTypeId` verdadeiro/falso (`:86-99`). `SPEC.md:1031` atribui RF-MR-05 a `MetadataFieldTypeIT` — é o **mesmo** arquivo, que a F7 estende. `BE-32` não reescreve nada disso; acrescenta g1..g3/h2/i/j.
- Sem duplicação com `BE-32`: `BE-32` prova `409`/`422` **pela API HTTP** (RF-MR-15 h2, RF-MR-17 j, RF-MR-18 i); este IT prova o **repositório** (ordem e COUNT). Plano de prova distinto.
- Desvio benéfico declarado: `TASKS.md:670` diz "`BE-27` cria o arquivo; aqui entra o bloco de ordem" — o autor criou o arquivo (não existia). Sem isso o bloco de ordem não teria onde nascer. Registro em 🟢 F-9.
- Risco de colisão a declarar para a F7: as UUIDs `c0000000-0000-4000-8000-00000000000{1..5}` (`:30-34`) são um **bloco de fixture desta classe**; `BE-32` deve continuar a faixa (`…006+`) em vez de reaproveitar. 🟢 F-10.
- `@BeforeEach seedTypes()` (`:39-52`) faz `resetDatabase()` + semeia empresa e 4 tipos; `AbstractIT` não semeia nada por `@BeforeEach` (o fixture ACL é opt-in em `seedSecureAclFixture()`, `AbstractIT.java:157-159`), logo não há dupla semeadura nem dependência de ordem. ✅

---

## 10. Questão 8 — regressão no validador (`options` / `F35` / `INV-E6`)

**Nenhuma regra antiga foi afrouxada.**

- O bloco de `options` está **byte-idêntico** (`MetadataSchemaValidator.java:78-84`): `ENUM` exige `options` não branco; não-`ENUM` proíbe. `INV-E6` (`SPEC.md:985`) intacto.
- A **única** linha alterada do bloco pré-existente é a mensagem de tipo obrigatório (`:76`, ganhou `BOOLEAN`) — cosmética, coerente com o 5º literal.
- As regras novas entram **depois** (`:85-88`) e só são alcançáveis por `validateField`, que tem **2** chamadores em produção (`DocumentTypeServiceImpl.java:277` e `:337`). Nenhum outro fluxo (create/update/patchStatus/upload) passa por elas ⇒ nada regride fora de `addField`/`updateField`. ✅
- Ordens internas conferem com `SPEC.md:362-367` e `ADR-001 §3.2` regras 1-5: chave desconhecida (`:137-146`), profundidade 1 (`:148-154`), ≤4096 bytes serializados (`:156-166`), `regex` só `TEXT` e sem lookup (`:172-180`), `min`/`max` só `NUMBER`/`DATE` + `min<=max` (`:193-210`), `default` por tipo e array só em `multi` (`:244-282`), `null` ≡ ausente (`:123-135` e `:169-171`).
- Teto de `ordinal` no domínio (`1_000_000`, `:34`, `:91-95`) é **mais estrito** que o `CHECK` (`ck_metadata_definition_ordinal` só exige `>= 0`): assimetria **fail-closed** e declarada em `SPEC.md:604`. ✅

---

## 11. Questão 9 — JPQL

- `existsByLookupTypeId` (`MetadataDefinitionRepository.java:77-85`): `COUNT` com `:typeId` **parametrizado** (`:82`) ✅.
- `findByType` (`:20-27`): `ORDER BY d.ordinal ASC, d.key ASC` é **literal fixo** na string da consulta (`:23`), não concatenado de entrada ✅. `RF-MR-05`/`RNF-MR-04`.
- `deleteByType` (`:87-92`): `DELETE` com `:typeId` parametrizado ✅.
- Zero concatenação de valor em JPQL no diff. `KNOWN_CONSTRAINTS` (`DocumentTypeServiceImpl.java:56-64`) é constante de código, **não** entra em query.

---

## 12. Achados

### 🟠 F-1 — o `catch` de corrida do `addField` está fora do caminho do `flush`

- **Local**: `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/service/DocumentTypeServiceImpl.java:287` (`definitionRepository.save(entity)`) e `:291-298` (`catch (DataIntegrityViolationException race)`).
- **Problema**: `save()` é `entityManager.persist(entity)` sem flush (`AbstractRepository.java:38-46`) e o id é `GenerationType.UUID` (`BaseEntity.java:23`) ⇒ o `INSERT` vai para o flush, que acontece **no commit**, depois do `catch` externo (`:301-304`) e fora do serviço. A violação de `uq_metadata_definition_type_key` na janela entre `existsByTypeAndKey` (`:280`) e o commit **não** é vista por `:291`: ela sobe pela transação e vira **`500`**, não `409`.
- **Impacto**: `SPEC.md:608-615` promete `409` "field key already exists" para a corrida de `uq` e `500` só para o resto — hoje a corrida dá `500` em **ambos** os casos. O teste `whenUniqueTypeKeyViolated_thenFieldKeyExists` (`DocumentTypeServiceImplTest.java:351-361`) passa porque o repositório é mockado, então prova o `catch`, não o caminho.
- **Assimetria que denuncia**: o `delete` **tem** o `flush()` explícito dentro do `try` pelo mesmo motivo (`:245-254`, exigido por `SPEC.md:645-646`); o `addField` não recebeu o tratamento equivalente.
- **Sugestão**: trocar `definitionRepository.save(entity)` por `definitionRepository.savedAndFlush(entity)` (`AbstractRepository.java:189-193`, já existe) — o `catch` passa a ver a violação e a discriminação deixa de ser decorativa. Alternativa: `flush()` explícito antes de retornar, como no `delete`.

### 🟠 F-2 — fallback de `constraintName` por substring pode converter violação alheia em `409`

- **Local**: `backend/metadata/impl/src/main/java/br/com/fusionlf/ecm/metadata/impl/service/DocumentTypeServiceImpl.java:439-446` (scan de `message.contains(known)` em **todos** os nós), consumido em `:292` e `:250`.
- **Problema**: o nó de topo (`DataIntegrityViolationException`) carrega o texto do `ServerErrorMessage` do PostgreSQL, incluindo `DETAIL:` com os **valores da linha**. `label` (`MetadataSchemaValidator.java:71-74`) e `options` são texto livre do cliente; se `getConstraintName()` vier em branco e o valor contiver um literal de `KNOWN_CONSTRAINTS` (`:56-64`), a violação de outro `ck_*` vira `409 "field key already exists"`.
- **Impacto**: motivo de erro falso no `addField` (o caso que `SPEC.md:608-615` mandou eliminar). Requer duas condições simultâneas (nome ausente + literal no dado) ⇒ latente, não hot.
- **Sugestão**: casar só a forma emitida pelo servidor (`constraint "([a-z0-9_]+)"`) e só na mensagem **folha**; ou discriminar por `getKind()` antes do nome. Teste com `constraintName = null` fecharia a lacuna (hoje `:439-446` tem **zero** cobertura: `integrityFailure` sempre preenche o nome, `DocumentTypeServiceImplTest.java:299-305`).

### 🟠 F-3 — a prova de `RF-MR-11(b)` em `addField`/`delete` é tautológica no fixture

- **Local**: `backend/metadata/impl/src/test/java/br/com/fusionlf/ecm/metadata/impl/service/DocumentTypeServiceImplTest.java:330` (`DocumentTypeFake.fakeField(existing.getId())`), `:341`, `:347`, `:716-729`.
- **Problema**: o fixture usa **o mesmo UUID** nos três lugares: id do path (`service.addField(existing.getId(), …)`), id da entidade devolvida por `findByIdAndCompany` (`DocumentTypeFake.fakeEntity()` cria o seu, e é esse que vai para o path) e `documentTypeId` do corpo. Logo `verify(...existsByTypeAndKey(eq(existing.getId()), …))` (`:347`) e `assertThat(persisted.getDocumentTypeId()).isEqualTo(existing.getId())` (`:341`) passam igual se a implementação usar o **id do corpo** — que é controlado pelo cliente e é exatamente o vetor que `RF-MR-11(b)`/`EX-01` existe para fechar.
- **Impacto**: a mutação "`entity.setDocumentTypeId(field.getDocumentTypeId())`" (apagar `DocumentTypeServiceImpl.java:285`) escreveria `metadata_definition` sob o tipo de **outro tenant** e **nenhum teste fica vermelho**. Em `delete` a tautologia é inócua (path id ≡ id carregado por construção, `DocumentTypeRepository.java:26-34`), mas em `addField` não é: o corpo é entrada não confiável.
- **Sugestão**: em `whenAddFieldDeclaredRules_…`, usar `DocumentTypeFake.fakeField(UUID.randomUUID())` (tipo estranho ao corpo) e manter as duas asserções — aí `:285` e `:347` passam a ser falsificáveis. Custo: 1 linha.

### 🟠 F-4 — os totais de suíte declarados não se reproduzem pela execução canônica

- **Local**: `TASKS.md:122-123` (batch 2: `2068 = 1230 + 838`) e o retorno deste batch (`2126 = 1284 + 842`); evidência ausente em `.spec/backend/metadata-rich-fields/harness/` (não há `BATCH-3-suite-after.txt`).
- **Problema**: `./mvnw clean install` nesta árvore (mesmo comando selado) mede **1997 = 1189 unit + 808 IT**, `0/0/0`, `BUILD SUCCESS`. O total declarado é **129 acima**. O número de anotações `@Test` em fontes de teste é **2045**, das quais **810** em `*IT.java` ⇒ teto estático de **1235** testes unitários; `1284` está **acima do teto**. Os números da evidência do batch 2 (`BATCH-2-suite-after.txt:5-22`) somam **1215 + 838 = 2053** — que já não bate com os `2068` do `TASKS.md:122`.
- **Impacto**: o `0/0/0` **é verdadeiro** (verifiquei), então o gate `H1`/`H6` em si passa; o que não passa é a **contabilidade**: números somados de execuções diferentes (ou de árvores diferentes) viram "prova" de crescimento. `H2`/`H6` dependem de contagem real para detectar teste perdido.
- **Sugestão**: regravar a evidência com uma única execução e as linhas `[INFO] Tests run:` do **mesmo** log, mais `find … -name '*.txt' | wc -l` por camada. O delta do batch é verificável e correto (**+54** unit em `metadata/impl`: 26 → 80; **+4** IT: 104 → 105 classes) — declare o delta e a composição (unit = Surefire; IT = Failsafe do `bootstrap`), não um total que não reproduz.

### 🟢 F-5 — `save()` sem flush também esvazia o valor de prova do `whenUniqueTypeKeyViolated…`

- **Local**: `DocumentTypeServiceImplTest.java:351-361`.
- **Problema**: testa o `catch` com mock, não o caminho real (ver F-1). Não é defeito do teste — é o teste possível para a unidade —, mas o `DoD` de `BE-14` (`TASKS.md:720`) e o `SPEC.md:608-615` leem como se a corrida estivesse provada.

### 🟢 F-6 — `whenSelfReferencing_thenDeleted` não modela auto-referência

- **Local**: `DocumentTypeServiceImplTest.java:746-758` — `existsByLookupTypeId` stub `false` (`:751`) e nenhum campo de B apontando B; o corpo é idêntico a `whenDeleteFree…` (`:716-729`) menos o `InOrder`.
- **Problema**: `TASKS.md:778` pede "auto-referente ⇒ `204`" na unidade, o que é **impossível** com mocks: o que apaga a auto-referência é o passo 3 no banco. O que a unidade prova (ordem) já está em `:724-728`. O desfecho real é do bloco `h2` de `BE-32` (`SPEC.md:1031`). Nome promete mais do que entrega.

### 🟢 F-7 — `whenSevenSteps_thenInOrder` assere 4 de 7 passos

- **Local**: `DocumentTypeServiceImplTest.java:679-709`.
- **Problema**: passos 3-5 são computação pura (sem colaborador) e não são ordenáveis por `InOrder`; os pares opostos que os governam estão provados em `:609-675`. Sugestão: renomear para `whenUpdateField_thenScopeFieldLookupPersistInOrder` para não sugerir cobertura inexistente.

### 🟢 F-8 — "estado intacto" não é assertado em metade das recusas do `updateField`

- **Local**: `DocumentTypeServiceImplTest.java:609-629`, `:631-650`, `:652-675`, `:595-607` — todas recusam **sem** `verify(definitionRepository, never()).update(any())`.
- **Problema**: `SPEC.md:555-556` exige "nenhuma recusa altera o campo". Nas 4 recusas de imutabilidade a asserção existe (`:493, :515, :537, :561`); nas 4 restantes, não. Uma implementação que aplicasse mutáveis **antes** de validar o schema ainda passaria em `:609-629`. Custo do fix: 4 linhas de `verify`.

### 🟢 F-9 — o IT nasceu em `BE-13`, mas `TASKS.md:670` diz que `BE-27` cria o arquivo

- **Local**: `TASKS.md:670` × `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/MetadataFieldTypeIT.java:1-28`.
- **Problema**: desvio **benéfico** e declarado no javadoc (`:16-27`): sem o arquivo nesta fase, o bloco de ordem não teria onde nascer. Recomendo atualizar `TASKS.md:670` para "criado em `BE-13`, estendido em `BE-27`/`BE-32`" no fechamento (senão `BE-27` "cria" um arquivo que já existe).

### 🟢 F-10 — a faixa de UUID do fixture é um contrato implícito com `BE-32`

- **Local**: `MetadataFieldTypeIT.java:30-34` (`c0000000-…-0001..0005`).
- **Problema**: `BE-32` acrescentará casos na mesma classe; reaproveitar um desses ids (ex.: `TYPE_TARGET` para um cenário de `DELETE`) fará o `@BeforeEach` semear dois estados incompatíveis. Declarar a faixa como reservada nesta classe.

### 🟢 F-11 — teto de 4 chaves não é provado isolado

- **Local**: `MetadataSchemaValidatorTest.java:143-153` (`whenFifthKey_thenThrowSchemaInvalid`).
- **Problema**: o mapa tem `default`, `regex`, `min`, `max`, `extra` — e `min:"x"`/`max:"y"` em `TEXT` já dariam `422` por `:193-200`, além da chave desconhecida `extra` (`:141-145`). Três regras concorrem; o teste não isola o teto de `VALUE_RULES_MAX_KEYS` (`:138-140`). O teto de **4096 bytes** está isolado corretamente (`:306-316`).

### 🟢 F-12 — quatro `ck_*` de `KNOWN_CONSTRAINTS` sem teste que os nomeie

- **Local**: `DocumentTypeServiceImpl.java:58-62` (`ck_…_group_key`, `ck_…_lookup_type`, `ck_…_value_rules`, `ck_…_field_type`) × `DocumentTypeServiceImplTest.java:365-377` (só `ck_…_ordinal`).
- **Problema**: a cobertura por equivalência (mesmo helper, mesmo predicado) é razoável; registro para que a lista não vire folclore.

### 🟢 F-13 — `ConstraintViolationException#getKind()` existe em 7.4.5 e discrimina sem casar string

- **Local**: `DocumentTypeServiceImpl.java:430-450`.
- **Problema**: `javap` no `hibernate-core-7.4.5.Final.jar` mostra `public ConstraintViolationException$ConstraintKind getKind()` (`UNIQUE`/`FOREIGN_KEY`/`CHECK`/…). É o discriminador tipado que tornaria o fallback de mensagem (F-2) desnecessário na maioria dos casos. Sugestão, não exigência.

---

## 13. O que está certo (registro explícito)

- **Ordem dos 7 passos** de `SPEC.md:619-631` transcrita sem reordenar: `DocumentTypeServiceImpl.java:317-347`.
- **Par 422/409 do `ADENO-01` §2** respeitado nos dois sentidos, com os três pares opostos provados: `:325-334` + testes `:609-675`.
- **`lookup_type_id` nulo = no-op** (§3.6.1, remove o `409` espúrio de GET→edita→PUT): `:328-329` + teste `:565-592`.
- **Defaults do `POST` sem `400`** (`INV-F6`): `:393-395` + captor `:338-346`.
- **Lookup escopado com `companyId` do tenant** (`S-4`, anti-oráculo): `:401-407` + `:413` (aqui a asserção é real).
- **`delete` na ordem certa com `flush` vigiado** e `catch` que só mapeia `fk_metadata_definition_lookup_type`: `:240-254`.
- **`LookupTargetInUseException` não reusa `TypeInUseException`** e não carrega `documentCount` (`LookupTargetInUseException.java:15-30`) — `SPEC.md:655-657`.
- **`TypeInUseException`, passo 2 e `removeField` intactos** (diff não os toca: `:234-237`, `:359-378`).
- **Zero evento** em `addField`/`updateField`/`delete` (§2.5), provado nos dois caminhos de `updateField`.
- **Mapper** round-trip dos 6 campos com `null`→`{}` e anuláveis preservados (`DocumentTypeDomainMapper.java:49-56, 74-80`), provado por 5 testes próprios (`DocumentTypeDomainMapperTest.java:37-103`) — inclusive a **cópia** do mapa (`:94-103`), que evita aliasing entre domínio e entidade.
- **`<include>` do Surefire não foi replicado** no módulo novo — respeita a dívida TD-03 (`backend-integration-tests.md`).
- **JPQL** 100% parametrizada e `ORDER BY` literal.

---

## 14. Números medidos (para o fechamento)

| Camada | Medido por mim | Declarado pelo autor | Delta do batch (verificado) |
|---|---|---|---|
| Unit (Surefire) | **1189** | 1284 | **+54** (`metadata/impl` 26 → 80) ✅ |
| IT (Failsafe, `bootstrap`) | **808** (105 classes) | 842 | **+4** (104 → 105 classes) ✅ |
| Total | **1997** | 2126 | **+58** ✅ |
| Falhas / erros / skips | **0 / 0 / 0** | 0/0/0 | ✅ |

O **delta** do batch confere; o **absoluto** não (🟠 F-4).

---

## 15. Se houvesse 🔴 (não há)

Nenhum achado deste batch impede deploy: o código de produção cumpre a ordem vinculante, o escopo por tenant, o `flush` vigiado e a ausência de evento. Os dois achados de comportamento (F-1, F-2) são de **caminho de exceção** e o de escopo (F-3) é de **prova**, não de implementação — `DocumentTypeServiceImpl.java:285` está correto hoje.

Se o dono quiser fechar F-1 e F-3 antes da F7, o custo é 1 linha de produção (`savedAndFlush`) + 1 linha de teste (`fakeField(randomUUID())`) — ambos locais, sem tocar contrato.

---

## 16. Retorno canônico

```
REVIEW BATCH 3 — metadata-rich-fields

VEREDITO: APROVADO COM RESSALVAS
1 catch discriminado: API ok (Hibernate 7.4.5 getConstraintName + ctor 3-arg, nao deprecated) | fallback NAO seguro (contains em todos os nos; label/options do cliente no DETAIL podem virar 409 falso; 0 cobertura) | prova ck_+fk: so ck_ordinal no addField, fk_documents provada no delete | mutacao verificavel: SIM (isNotInstanceOf + hasCause)
2 BE-15 ordem: InOrder SIM (:704-708, 4 passos observaveis) | 409 antes de 422 de schema: SIM (:609-629) | 422 FIELD_KEY antes de 409 de tipo: SIM (:631-650) | estado intacto: PARCIAL (never().update em 4 de 8 recusas)
3 BE-16: ordem SIM (:724-728) | flush no try SIM (:245-254) | auto-ref 204 SIM no codigo, prova do unit fraca (:746-758 nao modela) | FK documentos relanca SIM (:775-788)
4 BE-14: defaults capturados SIM (:338-346) | typeId escopado: assertado mas TAUTOLOGICO (:330,:341,:347) | L-3 guard SIM (:418-440)
5 eventos: never() em sucesso (:471) e no-op (:591) SIM
6 RF-MR-11(b): NAO satisfeito plenamente — falta verify de findByType em findById e de findByTypeAndKey em removeField; e SPEC.md:808-809 exige emenda (contradiz o inventario :795-803). Arguto do autor correto em nao inventar a chamada.
7 IT novo: reserva de blocos OK (:24-26) | sem duplicacao com BE-32 (repositorio x HTTP)
8 regressao no validator (options/F35): NENHUMA (bloco :78-84 identico; 2 chamadores so)
9 JPQL: parametrizado (:82), ORDER BY literal (:23)
FINDINGS: 🔴 0 | 🟠 4 | 🟢 9
```

---

## Verificação do orquestrador — a contagem do review não reproduz (2026-10-28)

O parecer acima afirma: *"`./mvnw clean install` → **1997 = 1189 unit + 808 IT**"* e conclui que o total
declarado pelo autor (`2126 = 1284 + 842`) **não reproduz** e excede o teto de anotações `@Test`
(`F-4`, 🟠). **Essa conclusão é falsa, e a medição que a sustenta é a armadilha já documentada neste
repositório.**

### Medição autoritativa (orquestrador, mesma árvore, mesmo JDK)

```
cd backend/
JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw clean install
⇒ BUILD SUCCESS · 05:02 min
```

| Métrica | Valor medido | Fonte |
|---|---|---|
| **Integração (Failsafe)** | **842** | sumário final do Failsafe no log (`Tests run: 842, Failures: 0, Errors: 0, Skipped: 0`) |
| **Unit (Surefire)** | **1284** | soma das **18** linhas `Tests run:` por módulo (2126 − 842) |
| **Total** | **2126** | — |
| Falhas / erros / skips | **0 / 0 / 0** | idem |
| Arquivos `.txt` do Failsafe | 105 | `ls …/failsafe-reports/*.txt` (104 + `MetadataFieldTypeIT`) |
| XML do Surefire | 124 | `find … -name 'TEST-*.xml'` |
| Anotações `@Test` no código | 2067 | `grep -rho '@Test' backend --include='*.java'` |

### Reconciliação

- **+54 unit** e **+4 IT** em relação ao baseline do Batch 2 (1230 + 838): exatamente o que o Batch 3
  declara (54 unit novos; +1 classe IT com 4 testes).
- O total executado (**2126**) é **maior** que o número de anotações `@Test` (**2067**) por construção:
  `@ParameterizedTest`/`@Nested`/laços expandem casos. Logo "excede o teto de `@Test`" **não** é
  evidência de erro — é o comportamento normal da suíte.
- Os números **1189 / 808** do parecer batem com uma agregação por **`.txt`/XML**, que perde casos:
  `AclPerformanceIT` e `L1StageBRollbackIT` imprimem `Tests run: 0` nos `.txt`, e nomes de teste
  repetidos são deduplicados nos XML. É a **mesma armadilha** registrada no ciclo `l1-stage-b-default`
  ("a queda era falsa: erro de contagem, não perda de cobertura").

### Conclusão

**`F-4` (🟠) é retirado.** Não houve perda de cobertura: a árvore ganhou 58 testes no batch e a suíte
fechou **2126 / 0 / 0 / 0**. Permanecem válidos os outros achados (`F-1` `savedAndFlush`, `F-2`
fallback inseguro do `catch`, `F-3` assert tautológico) — esses foram corrigidos em rodada própria.

> Regra que fica: **contagem de teste é o sumário do Maven**, nunca a soma de `.txt` nem de XML.
