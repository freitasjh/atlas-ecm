# REVIEW — Batch 6 · `metadata-rich-fields` (C-03)

> **Ciclo**: `.spec/backend/metadata-rich-fields/` · **Onda**: C-03 · **Batch**: 6 (`BE-24`..`BE-29` + restauração dos 4 ITs do `BE-13`)
> **Autor do código**: `developer-engineer` · **Revisor**: `code-reviewer` (somente leitura — a única escrita é este parecer)
> **Data**: 2026-10-28 · **Base**: `git diff` sobre `HEAD` = `bd3d289` (12 arquivos modificados + 3 untracked de código: 2 diretórios de teste e `FieldSaveGroups.java` — mais 2 artefatos de harness)
> **Escopo**: **8** arquivos de produção (`document/api` ×1, `document/impl` ×1, `security/impl` ×1, `metadata/web/internal` ×5 — `FieldSaveGroups` novo) + **7** de teste
> **Régua**: `SPEC.md` §3.5/§3.6/§3.6.1/§3.7/§3.8/§4.1-§4.5/§8 · `ADENDO-01` · `TASKS.md` BE-24..BE-29 · `security-standard.md` §3.1/§3.1.9/§3.2.4 · `backend-coding-standards.md`

---

## 1. Veredito

**APROVADO COM RESSALVAS** — **0 🔴**, **1 🟠**, **6 🟢**.

O batch entrega exatamente o que o `BE-24..BE-29` congela: a exceção `406` com lista imutável, o adapter no ponto único (3 call sites, sem um quarto), o ramo **aditivo e posterior** de `CodedException` no `handleBase`, os *validation groups* com wrappers (nunca primitivo), a rota `PUT` com `@HasPermission("TYPE_WRITE")` e DTO na resposta, e o `422 → 406` provado com status + `code` + `violations` de duas chaves. A restauração dos 4 ITs perdidos é **fiel ao `BE-13`** (nomes, fixtures e asserções idênticos ao `HEAD`) e o bloco `(j)` ficou intacto em 5.

A única ressalva 🟠 é de **contrato publicado, não de comportamento**: a anotação OpenAPI da rota de upload continua anunciando `422` para metadado inválido (`DocumentControllerV1.java:83`) enquanto o corpo agora é `406` (§4.1 `E7`/§4.4).

| Prova | Resultado medido |
|---|---|
| Suíte canônica (`./mvnw clean install`, `JAVA_HOME=…/21.0.8-zulu`, workdir `backend/`) | **BUILD SUCCESS** — ver §2.1 |
| Contagem (sumário do Maven, nunca soma de `.txt`/XML) | **2191 = 1340 unit + 851 IT**, `0/0/0` |
| `MetadataFieldTypeIT` | **9** testes, `0` falhas (`Tests run: 9 …` no Failsafe desta execução) |
| `grep -rn 'typeValidator\.validate' backend --include='*.java'` | **3** linhas, idênticas ao arquivo de evidência |
| `grep -rn 'implements CodedException' backend --include='*.java'` | **4** (3 em `metadata/api` + `MetadataInvalidException`) |
| `grep -rn 'new MetadataInvalidException("' backend --include='*.java'` | **0** — nenhum consumidor do ctor removido sobrou |

---

## 2. Método — o que foi reexecutado (não herdado)

### 2.1 Suíte completa, medida aqui

`cd backend && JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw clean install` nesta árvore (sem `-Pintegration`).
Resultado: **BUILD SUCCESS**, `Total time: 05:35 min`, exit `0`.

Contagem pelo **sumário do Maven**: 18 blocos `Results:` de Surefire por módulo + 1 bloco do Failsafe no `bootstrap`.

- **Unit (Surefire, 18 módulos): 1340** — `4, 38, 207, 87, 12, 33, 83, 89, 12, 127, 82, 204, 7, 288, 28, 23, 6, 10`; `0` falhas / `0` erros / `0` skips.
- **IT (Failsafe, `bootstrap`): 851** — `Tests run: 851, Failures: 0, Errors: 0, Skipped: 0`.
- **Total: 2191**, idêntico ao declarado pelo orquestrador.
- Classes deste batch, medidas nesta execução: `MetadataInvalidExceptionTest` **3**, `MetadataDocumentTypeValidatorTest` **7**, `GlobalExceptionHandlerTest` **32**, `MetadataFieldTypeIT` **9** (4 restaurados + 5 do bloco `j`), `DocumentTypeControllerIT` **22**, `DocumentControllerIT` **26**, `DocumentServiceImplTest` **26**.
- Sem `@Disabled`, sem skip: nenhum `Skipped > 0` em nenhum bloco.

### 2.2 Contagens estáticas (reexecutadas, não copiadas)

| Comando | Saída |
|---|---|
| `grep -rn 'typeValidator\.validate' backend --include='*.java'` | exatamente `DocumentServiceImpl:168`, `DocumentVersionServiceImpl:115`, `DocumentVersionServiceImpl:170` — igual ao `BE-25-callsites.txt` |
| `grep -rn 'implements CodedException' backend --include='*.java'` | 4: `MetadataInvalidException:22`, `FieldKeyImmutableException:13`, `LookupTargetInUseException:15`, `FieldImmutableException:13` |
| `grep -rn 'metadata' GlobalExceptionHandler.java` | só **comentário** (`:223,225`) — nenhum import/`instanceof` de exceção de `metadata` |
| `grep -n 'isUnprocessableEntity' DocumentControllerIT.java` | **5** — todas legítimas e não-metadado: `D4 update ARCHIVED` (`:249`), `D6 PUBLISHED→DRAFT` (`:283`), `B-004 sem parentFolderId` (`:381`), `POST root` (`:424`), `PUT move to root` (`:438`). Nenhum `422` de metadado sobrou |

### 2.3 O que **não** foi reexecutado, e por quê

A **mutação** do `ORDER BY` (`d.ordinal ASC, d.key ASC` → `d.key ASC`) registrada em `harness/BATCH-6-suite-after.txt:53-58` **não** foi reproduzida nesta revisão: a árvore é somente-leitura e a cópia em `/tmp` exigiria um reactor completo para um único IT. O que fiz foi **re-derivar a discriminação** com a fixture real: campos `B_VALOR(10)`, `A_VALOR(10)`, `Z_PRIMEIRO(0)`; a ordem correta produz `[Z_PRIMEIRO, A_VALOR, B_VALOR]` e a mutação `ORDER BY d.key ASC` produz `[A_VALOR, B_VALOR, Z_PRIMEIRO]` — `containsExactly` falha. A asserção **discrimina**, e a remoção do desempate por `key` (mantendo só `ordinal`) também muda a sequência. Está declarado como derivação estática, não como execução minha.

---

## 3. As nove perguntas

### 3.1 `BE-26` — o ramo é aditivo e posterior? `CountedConflict` intacto?

**Sim nas três.** Em `GlobalExceptionHandler.handleBase` (`GlobalExceptionHandler.java:203-232`) a ordem é:

```
:205  HttpStatus status = resolveStatus(ex);          ← sem diff
:207  if (ex instanceof UserInactiveException …)
:210  if (ex instanceof RootRepairRequiredException …)
:219  if (ex instanceof CountedConflict counted) …    ← fim dos 3 existentes
:228  if (ex instanceof CodedException coded) {       ← ramo novo, DEPOIS
:229      payload.put("code", coded.code());
:230      payload.putAll(coded.extraBody());
:231  }
```

- `resolveStatus` **não** mudou (hoje em `:337-348`; era `:326-337` antes das 11 linhas inseridas — fora do diff): o `406` vem do `getHttpStatus()` da própria exceção (`MetadataInvalidException.java:32`).
- **`CountedConflict` continua byte-idêntico**: a interface (`commons/api/exceptions/CountedConflict.java:3-8`) **não** estende `CodedException`, e o teste é *strict* — `content().json("{\"message\":\"Group not empty\",\"status\":409,\"memberCount\":4}", true)` (`GlobalExceptionHandlerTest.java:516-521`). Sem chave `code`. ✔
- **Nenhum `instanceof` de `metadata`**: o handler importa `CodedException` de `commons/api` e nada de `metadata` (`grep` = só comentário); `security/impl/pom.xml` **não** ganhou `metadata-api`. ✔
- Os outros dois pré-existentes também não migraram e ganharam prova: `RootRepairRequired` já tinha (`:414,426`), `UserInactive` ganhou (`:524-531`, corpo strict `{message,status,code}`). ✔

### 3.2 Remoção do ctor `MetadataInvalidException(String)`

Grep de consumidores: **1 em produção** (`MetadataDocumentTypeValidator`, migrado para a lista) + **2 em teste** (`DocumentServiceImplTest:193`, `DocumentControllerIT:129,152`), todos atualizados. Zero `new MetadataInvalidException("…")` restante.

**Não é aditivo** — é *source-breaking* na API do módulo, e chamá-lo de aditivo (como faz o comentário/prosa em torno do batch) é impreciso. Parecer detalhado em §5.

### 3.3 `BE-29` — `422 → 406` na mesma task, shape e anti-eco

- **Mesma task**: sim. `DocumentControllerIT.java:127-175` troca status, `@DisplayName`, e passa a construir a exceção na **forma real** (`List.of()` e 2 `FieldViolation`). Nenhum arquivo de produção foi tocado — o `406` vem de `resolveStatus`, como o `BE-29` exige.
- **Shape**: `$.code`, `$.violations` com `hasSize(2)`, `violations[i].campo`/`.motivo` e **`.length() == 2`** por item (`:166` e `:169`) — o `.length()` é o que proíbe a terceira chave. ✔
- **Anti-eco**: existe (`:173` `assertThat(body).doesNotContain(submitted)`). Efetiva? A de `:173` sim (o valor submetido é `valor-sensivel-do-cliente`). A de `:174` (`doesNotContain("12345678901")`) é **inerte** — ver 🟢 F-2.
- **Mock-only honesto**: sim. O javadoc (`:120-124`) declara `RF-MR-12(a)` e diz que o IT prova **só** o mapeamento exceção→status; a prova de que o validador lança está atribuída a `MetadataValidationIT` (`BE-33`). Nenhuma asserção de persistência. ✔

### 3.4 `BE-27` — grupos, wrappers e `Default` nos dois verbos

- `POST` → `@Valid @RequestBody` (`DocumentTypeController.java:195-196`), só `Default`.
- `PUT` → `@Validated(FieldSaveGroups.Update.class) @RequestBody` (`:226`), e `Update extends Default` (`FieldSaveGroups.java:16-17`), logo `key`/`label`/`fieldType` (`@NotBlank`/`@NotNull` sem grupo) continuam valendo.
- Os 4 são **wrappers**: `Boolean multi`, `Boolean searchable`, `Integer ordinal`, `Map<String,Object> valueRules` (`FieldSaveDTO.java:43-61`). `required` segue primitivo — **residual `R-07` declarado** no javadoc (`:19-21`) e na SPEC.
- `@Min(0)`/`@Max(1000000)` e `@Pattern("^[A-Z0-9_]{2,60}$")`/`@Size(60)` ficam em `Default` ⇒ valem no `POST` **e** no `PUT`. ✔
- A recusa acontece **antes** do serviço: `DocumentTypeControllerIT` usa `verifyNoInteractions(typeService)` (`:231`), que é a asserção que discrimina (não o status). ✔

### 3.5 `BE-24` — JSON malformado, lista imutável, 1 `findById`

- Malformado ⇒ `406` com `violations: []`, nunca `500`: `MetadataDocumentTypeValidator.java:89-90` (`catch (Exception e) → new MetadataInvalidException(List.of())`) + `MetadataDocumentTypeValidatorTest.whenMalformedJson_then406WithEmptyViolations` (assere `getHttpStatus() == NOT_ACCEPTABLE`, lista vazia, `code`, `extraBody`, e `verifyNoInteractions(lookup)`).
- Lista **imutável e nunca `null`**: `MetadataInvalidException.java:33` (`violations == null ? List.of() : List.copyOf(violations)`), provado por `null`, lista mutável e `UnsupportedOperationException` no `add` (`MetadataInvalidExceptionTest:26-46`).
- **1 `findById` por validação**: `loadScoped` chama uma vez (`:54`, `:70`) e `whenValidPayload_thenSingleFindById` usa `times(1)`.
- Bônus correto: `companyId == null` agora cai no mesmo `404` (`:74`) em vez de estourar `NPE` em `companyId.equals(...)`.

### 3.6 `BE-25` — grep = 3?

**Exatamente 3**, e o `BE-25-callsites.txt` bate linha a linha (paths e números) com a execução de agora. O arquivo é evidência correta do gate, e o terceiro call site (`DocumentVersionServiceImpl:170`, só-metadado) é justamente o que "paridade dos 3 caminhos" depende.

### 3.7 Segurança da rota nova

- `@HasPermission("TYPE_WRITE")` (`DocumentTypeController.java:212`) **e** `@TenantScoped` na classe (`:54`). ✔
- `TYPE_WRITE` é **admin-only de tenant + platform admin**: `PermissionCatalog.java:131` → `catalog.put("TYPE_WRITE", all)` com `all = Set.of(PLATFORM_ADMIN, COMPANY_ADMIN)` (`:90`). Bate com a tabela de §1.3 da SPEC.
- Resposta é `FieldResponseDTO` (`:224`), nunca entidade. ✔
- Controller sem regra de negócio: `typeService.updateField(id, key, mapper.toFieldDomain(dto))` e devolve; imutabilidade/escopo/schema ficam no serviço (`DocumentTypeServiceImpl:308-344`). ✔
- DTO de entrada validado na borda; nenhum payload ecoado.

### 3.8 Restauração dos 4 ITs do `BE-13`

- **Nomes e semântica idênticos ao `HEAD`**: `diff` de `git show HEAD:…MetadataFieldTypeIT.java` contra o arquivo atual mostra, nos 4 testes, **zero** mudança de corpo/assert — só a chamada explícita a `seedTypes()` (`:99,114,121,131`) e a troca do `@BeforeEach` (`:61-65`).
- **Ordem discrimina**: ver §2.3 (re-derivação) + mutação registrada. O teste continua sendo o único que olha o `ORDER BY` da consulta (`MetadataDefinitionRepository.java:20-26`), não o consumidor.
- **Bloco `(j)` intacto**: 5 testes, e o arquivo mede **9** no Failsafe desta execução. ✔
- Ressalva de fixture: os 4 passaram a rodar sob `seedSecureAclFixture()` — ver 🟢 F-5.

### 3.9 Regressão global e legitimidade do `422 → 406`

- **851 ITs verdes**, 1340 unit, `0/0/0` (desta execução). Nenhuma classe caiu de contagem: `MetadataFieldTypeIT` subiu para 9.
- `422 → 406` é **decisão congelada**, não desvio do autor: SPEC §4.1 `E7`/`E8` ("recusa agora `406`"), §4.4 (linha `406`), R-04 na tabela de riscos e `ADENDO`/PRD §16 (mudança visível ao cliente, declarada). O IT mudou de expectativa **legitimamente** e o par status+corpo foi feito na mesma task, como o `BE-29` mandou (rollback não perde metade do par).
- Consumidor de frontend **não** quebra: `documentService.toError` preserva `code`/`status` sem ramificar por status e `DocumentFormModal.vue:198` decide por `code === 'METADATA_INVALID'`. O título do teste `documentService.spec.ts:30` ("maps 422 to METADATA_INVALID") ficou desatualizado, mas o assert é sobre `code` — cosmético.

---

## 4. Achados

### 🔴 Críticos

Nenhum.

### 🟠 Atenção

**F-1 — OpenAPI continua anunciando `422` para metadado inválido**
- **Local**: `backend/document/web/internal/src/main/java/br/com/fusionlf/ecm/document/web/internal/controller/DocumentControllerV1.java:83`
- **Problema**: `@ApiResponse(responseCode = "422", description = "Metadata invalid")` na rota `POST /internal/documents` (E7). O contrato congelado (§4.1 `E7`, §4.4) agora responde **`406`**. A rota de versão (`DocumentVersionControllerV1.java:61-66`, E8) não declara erro de metadado nenhum — nem o antigo `422`, nem o `406`.
- **Impacto**: o artefato OpenAPI é o que cliente/SDK/frontend leem. Quem gerar cliente a partir dele trata `406` como caso não documentado e `422` como caso impossível. Nada de runtime quebra; o contrato publicado mente.
- **Por que passou**: o DoD do `BE-29` diz "nenhum arquivo de produção tocado" — o que *impede* a correção. A frase está certa para `resolveStatus`, mas errada para a anotação de contrato.
- **Sugestão**: 1 linha em `DocumentControllerV1:83` (`"422"` → `"406"`, descrição `"Metadata invalid (METADATA_INVALID + violations)"`) e 1 linha em `DocumentVersionControllerV1` (adicionar `@ApiResponse(responseCode = "406", …)`). Sem tocar em `DocumentServiceImpl`.

### 🟢 Sugestões

**F-2 — asserção anti-eco inerte (valor de outro teste)**
- **Local**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/document/DocumentControllerIT.java:174`
- **Problema**: `assertThat(body).doesNotContain("12345678901")` está no teste cujo payload submetido é `valor-sensivel-do-cliente`; esse número pertence ao teste anterior (`:135`). A linha nunca pode falhar por eco — o valor não está na requisição.
- **Sugestão**: remover a linha 174; a de `:173` já cobre `RNF-MR-03(a)` com o valor realmente submetido.

**F-3 — 2 das 4 obrigatoriedades do `PUT` não têm teste que falhe**
- **Local**: `backend/metadata/web/internal/src/main/java/br/com/fusionlf/ecm/metadata/web/internal/dto/FieldSaveDTO.java:46` (`searchable`) e `:51` (`@Max(1000000)`)
- **Problema**: nenhum corpo de `PUT` em `MetadataFieldTypeIT:262-290` ou `DocumentTypeControllerIT:221-229` omite `searchable`, e nenhum envia `ordinal > 1000000`. Remover o `@NotNull` de `searchable` — ou o `@Max` — deixa a suíte 2191/2191 verde. As outras duas obrigatoriedades (`ordinal`, `valueRules`) e o `@Min(0)` **têm** vermelho.
- **Sugestão**: um `PUT` a mais no `whenPutOmitsRequiredField` (sem `searchable`) e um caso `ordinal=1000001 ⇒ 400`. Custo: 6 linhas.

**F-4 — `extraBody()` entra por último e pode sobrescrever `message`/`status`**
- **Local**: `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/web/advice/GlobalExceptionHandler.java:230`
- **Problema**: `payload.putAll(coded.extraBody())` roda depois de `put("code", …)` e do `body(message, status)`. Hoje nenhum dos 4 implementadores devolve essas chaves; um futuro `extraBody()` com `status` reescreveria o status do **corpo** (não o HTTP) silenciosamente.
- **Sugestão**: uma linha no javadoc de `CodedException.extraBody()` ("must not return `message`/`status`"), sem mudar código.

**F-5 — os 4 ITs restaurados passaram a depender do fixture de ACL**
- **Local**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/MetadataFieldTypeIT.java:61-65`
- **Problema**: `@BeforeEach setUp()` chama `seedSecureAclFixture()`, que além de `resetDatabase()` faz **5 asserções de invariantes de ACL** (`AbstractIT:169-183`). Os 4 testes de `BE-13` só precisam de `company` + `document_type` + `metadata_definition`; se uma invariante de `access-control` quebrar, o vermelho aparece em `metadata` por um motivo alheio.
- **Sugestão**: `@BeforeEach` → `resetDatabase()` (ou manter o fixture) e mover `seedSecureAclFixture()` para dentro dos 5 testes do bloco `(j)`, que são os únicos que precisam de token/ACL. Sem impacto de comportamento hoje.

**F-6 — `BATCH-6-suite-after.txt` se contradiz no próprio arquivo**
- **Local**: `.spec/backend/metadata-rich-fields/harness/BATCH-6-suite-after.txt:22` e `:31` (847 / 2187) × `:51-52,61` (851 / 2191)
- **Problema**: o bloco do topo é a medição **anterior** à restauração e continua escrito como "pos-batch". Quem lê só as primeiras 40 linhas herda o número errado — foi exatamente essa leitura que produziu o "baseline divergente" na primeira rodada.
- **Sugestão**: uma linha no topo (`-- SUPERSEDED: ver RETIFICAÇÃO no fim`) ou cortar `:22-31`. O conteúdo da retificação está correto e completo.

**F-7 — o `404` do validador não é o "literal único" de §4.4 (pré-existente)**
- **Local**: `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/adapter/MetadataDocumentTypeValidator.java:72` e `:75`
- **Problema**: as duas saídas lançam `ObjectNotFoundException("Document type not found: " + documentTypeId)`, e `handleBase` publica `ex.getMessage()` — o corpo é `{"message":"Document type not found: <uuid>","status":404}`, não o literal único da tabela §4.4. **Não é oráculo** (§3.2.4 preservado: "não existe" e "outro tenant" produzem o mesmo corpo, porque o `id` é o do chamador) e **não foi introduzido neste batch** — as duas linhas são idênticas ao `HEAD`.
- **Sugestão**: registrar como débito de §4.4 (o literal `ACL_NOT_FOUND_MESSAGE` já existe no handler, `:54`), não como bloqueio deste batch.

---

## 5. Parecer explícito — a remoção do construtor `MetadataInvalidException(String)`

**Aceitável, e preferível a deprecar.** Três razões, na ordem que importa:

1. **Não há consumidor a proteger.** `document-api` não é artefato publicado (sem `git remote`, sem CI, sem repositório de artefatos) e o grep mostra **1** chamador de produção — o próprio adapter, migrado na mesma task — e **2** de teste, migrados. Um ctor `@Deprecated` protegeria zero código e sobreviveria por um ciclo inteiro.
2. **A forma antiga não é neutra: ela é uma porta para violar o §4.3.** O corpo congelado exige `violations` sempre presente (lista vazia no JSON malformado). Um ctor que aceita mensagem livre permite construir `MetadataInvalidException("METADATA_INVALID: required field missing: CPF")` sem lista; `extraBody()` devolveria `violations: []` (a lista `null` viraria vazio) e o cliente receberia `406` **sem** a informação que o contrato promete — pior: com o campo concatenado na `message`, exatamente o que `INV-F5`/`RNF-MR-03(a)` proíbem. Deprecar mantém essa porta aberta por um ciclo, com um aviso que ninguém lê.
3. **A mudança de `message` é parte da decisão, não um efeito colateral.** Antes a `message` carregava `required field missing: CPF`; agora é **literal** `METADATA_INVALID` (§3.7). Sem remover o ctor, a mensagem livre voltaria a ser possível e a literalidade deixaria de ser garantida por construção.

**O que está errado na comunicação, não no código:** classificar a remoção como "aditivo". Ela é *breaking* no módulo `document/api` (assinatura pública removida) e *breaking* na `message` de uma exceção que já foi publicada em resposta HTTP. O registro honesto é "**breaking change com zero consumidores externos**, justificada por `INV-F5` e pelo §4.3", não "aditivo". Se `document-api` ganhar consumidor externo no futuro, esta é a linha que precisa constar no changelog da versão — junto com o `422 → 406`.

**Onde discordo do enquadramento da `TASKS.md`:** o `BE-24` fala em "adapter no ponto único" e o `BE-29` em "nenhum arquivo de produção tocado". As duas frases, juntas, produziram o 🟠 F-1: o segundo impediu que a anotação de contrato acompanhasse a mudança de status. O DoD deveria dizer "nenhum arquivo de produção **de comportamento** tocado" e listar as anotações OpenAPI como parte do contrato a atualizar.

---

## 6. Retorno ao orquestrador

```
REVIEW BATCH 6 — metadata-rich-fields

VEREDITO: APROVADO COM RESSALVAS
1 ramo aditivo depois dos 3? SIM (:228 apos :207/:210/:219) | CountedConflict intacto? SIM (nao implementa CodedException; teste strict) | instanceof de metadata? NAO (so comentario)
2 remocao do ctor: ACEITAVEL (0 consumidores externos, 1 prod migrado) | deveria deprecar? NAO (deprecar preservaria a porta para violar §4.3/INV-F5) | consumidores em producao: 1 (o proprio adapter)
3 422->406 mesma task SIM | code+violations shape SIM (.length()==2 por item) | anti-eco: :173 efetiva, :174 inerte (F-2) | mock-only honesto SIM (javadoc :120-124)
4 POST=@Valid(Default), PUT=@Validated(Update extends Default) SIM | wrappers Boolean/Boolean/Integer/Map SIM | Default vale nos dois SIM
5 malformado => 406 vazio SIM | lista imutavel/nunca null SIM (:33) | 1 findById SIM (times(1))
6 grep = 3 SIM | evidencia correta SIM (bate linha a linha)
7 @HasPermission TYPE_WRITE SIM (:212) | admin-only SIM (catalog :131 + all :90) | DTO na resposta SIM | sem regra no controller SIM
8 restauracao: nomes/semantica identicos ao HEAD SIM | ordem discrimina SIM (re-derivada; mutacao registrada nao reexecutada) | bloco (j) 5/5 SIM (arquivo mede 9)
9 851 ITs verdes SIM (2191 = 1340 + 851, 0/0/0) | 422->406 legitimo SIM (SPEC §4.1 E7/E8, §4.4, R-04)
FINDINGS: 🔴 0 | 🟠 1 (F-1 OpenAPI anuncia 422) | 🟢 6 (F-2..F-7)
```
