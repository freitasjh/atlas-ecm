# REVIEW-SECURITY — `metadata-rich-fields` (C-03, onda 1)

> **Artefato revisado**: `.spec/backend/metadata-rich-fields/SPEC.md` (`draft`).
> **Régua**: `.agents/rules/security-standard.md` — §4 (checklist dos 14 itens), §3.1.x/§3.2.x, §5
> (desvios: D-08, D-11, D-13, D-15), §5.2 (**EX-01**).
> **Escopo**: o checklist é aplicado **contra esta SPEC**, não contra o repositório inteiro. Itens cujo
> fluxo a SPEC não toca são contados com a evidência de que **não são afetados** — não são omitidos.
> **Revisor**: terceiro, não autor. Nenhum arquivo do ciclo foi alterado; este parecer é
> **parecer** — o gate é humano.

---

## 1. Checklist de 14 itens

| # | Item | Veredito | Evidência |
|---|---|---|---|
| 1 | Autorização server-side por endpoint | **pass** | §2.1 |
| 2 | Isolamento multi-tenant + 404 anti-oracle | **partial** | §2.2 |
| 3 | Validação de entrada server-side | **partial** (falha bloqueante declarada) | §2.3 |
| 4 | Consultas parametrizadas | **pass** | §2.4 |
| 5 | Hash de senha + política | **pass** (não afetado) | §2.5 |
| 6 | Ciclo de vida do token | **pass** (não afetado) | §2.6 |
| 7 | Transporte TLS 1.2+ e HSTS | **not verifiable** | §2.7 |
| 8 | Headers de segurança | **pass** (não afetado) | §2.8 |
| 9 | Frontend sem HTML não sanitizado | **pass** (não afetado) | §2.9 |
| 10 | Segredos fora de código/log/URL/resposta | **pass** (com nota) | §2.10 |
| 11 | Volume: rate limiting e quota | **partial** | §2.11 |
| 12 | Dependências auditadas | **not verifiable** | §2.12 |
| 13 | Actuator/Swagger restritos | **pass** (não afetado) | §2.13 |
| 14 | Mobile MASVS 2.x | **N/A** — não há cliente mobile neste repositório | §2.14 |

**Contagem**: 14/14 itens contados individualmente. Itens `partial`: **2, 3, 11**. Itens
`not verifiable`: **7, 12**. `N/A`: **14**.

---

## 2. Evidência por item

### 2.1 Item 1 — autorização por endpoint — **pass**

Rota por rota, com o papel provado no catálogo:

| Rota | Anotação na SPEC | Papel que possui o código | Prova no código |
|---|---|---|---|
| `PUT /internal/types/{id}/fields/{key}` (**nova**) | `TYPE_WRITE` (`SPEC.md:114`, `:482`) | `PLATFORM_ADMIN`, `COMPANY_ADMIN` | `PermissionCatalog.java:90` (`all = Set.of(PLATFORM_ADMIN, COMPANY_ADMIN)`) + `:131` (`catalog.put("TYPE_WRITE", all)`) |
| `POST /internal/types/{id}/fields` (alterada) | `TYPE_WRITE` (`SPEC.md:115`) | idem | `DocumentTypeController.java:182-183` |
| `DELETE /internal/types/{id}/fields/{key}` | `TYPE_WRITE` (`SPEC.md:116`) | idem | `DocumentTypeController.java:201-202` |
| `GET /internal/types/{id}` | `TYPE_READ` (`SPEC.md:117`) | `PLATFORM_ADMIN`, `PLATFORM_SUPPORT`, `COMPANY_ADMIN`, `COMPANY_MEMBER` | `PermissionCatalog.java:91` (`read = …COMPANY_MEMBER`) + `:130`; `DocumentTypeController.java:104-105` |
| writes de documento | `DOCUMENT_WRITE` (inalterado) | — | `SPEC.md:118` |

**`COMPANY_MEMBER` pode chamar o `PUT`? NÃO.** `COMPANY_MEMBER` só aparece no conjunto `read`
(`PermissionCatalog.java:91`) e em `withMember(...)` (`:137-141`), e `withMember` é aplicado
**exatamente** a três códigos — `FOLDER_WRITE` (`:122`), `FOLDER_MOVE` (`:123`) e `DOCUMENT_WRITE`
(`:126`). `TYPE_WRITE`, `TYPE_BLOCK` e `TYPE_DELETE` usam `all` (admin-only) em qualquer estágio de L1.
Verificado também que o catálogo tem **27** códigos (`grep -c 'catalog.put'` ⇒ 27), o que casa com
"nenhum código novo" (`SPEC.md:571`).

**Coerência com L2:** a SPEC autoriza L2 **uma** vez e como booleano (`SPEC.md:121-122`), sem `403` —
o que evita a confusão proibida por `.agents/rules/security-standard.md` §3.2.4.

**Ressalva (não rebaixa):** a rota nova sem entrada em `DocumentTypeSecurityIT.EXPECTED` **não** seria
pega pelo IT (`backend/metadata/web/internal/src/test/java/.../DocumentTypeSecurityIT.java:25-33`
itera o `Map`; não varre o controller). A SPEC manda acrescentá-la (`SPEC.md:681`) — correto. Note-se
que esse IT só roda com `-Pintegration` (regra do repo, `.agents/rules/backend-integration-tests.md`
§"Exceção medida") — a cobertura de L1 da rota nova, no build padrão, **não** existe.

### 2.2 Item 2 — isolamento por tenant sob EX-01 — **partial**

O que a SPEC **garante corretamente**:

- valor de lookup: o predicado carrega o tenant — `id = :alvo` **e** `company_id = :tenantCorrente` **e**
  `document_type_id = lookupTypeId` (`SPEC.md:371-372`);
- `lookup_type_id` na **definição**: resolvido por `DocumentTypeRepository.findByIdAndCompany`
  (`SPEC.md:389-390` → `backend/metadata/impl/.../repository/DocumentTypeRepository.java:26-34`), com
  `404` idêntico ao de tipo inexistente;
- o adapter de validação resolve o tipo por `typeService.findById`, que é escopado
  (`backend/document/impl/.../adapter/MetadataDocumentTypeValidator.java:36` →
  `DocumentTypeServiceImpl.java:147-158` + `loadScoped` `:288-294`).

O que **rebaixa** o item:

1. **Nenhum caminho do SPEC lê `metadata_definition` sem o join** — mas o isolamento é **transitivo pelo
   chamador**, não estrutural. `MetadataDefinitionRepository.java:20-26` (`findByType(UUID typeId)`) não
   recebe tenant e não faz join; é chamado por `DocumentTypeServiceImpl.attachFields` (`:296-306`)
   **depois** de `loadScoped`. A afirmação de `SPEC.md:265` ("**todo** acesso atravessa
   `document_type.company_id`") é verdadeira para o caminho do serviço e **falsa para a query em si**.
2. **`RF-MR-11(b)`** (`SPEC.md:591`, "query de `metadata_definition` com o tenant errado devolve zero
   linhas") **não é executável** contra esse repositório: o método com tenant não existe e a SPEC não
   manda criá-lo. É a mitigação compensatória da EX-01 (`.agents/rules/security-standard.md:645`) escrita
   de um jeito que não pode falhar de forma útil.
3. **FK tenant-cega**: `lookup_type_id REFERENCES document_type(id)` (`SPEC.md:179-180`) não amarra o
   tenant. Todo guarda é de aplicação. O repositório já tem o padrão correto em uso para outro caso
   (`SchemaAlignmentTest.java:577-583`: `uq_company_user_company_id_id` + `fk_folders_owner_same_tenant`,
   justamente "prova que a linha existe, não que é do mesmo tenant"), e a SPEC não o aplica nem registra
   por que não.
4. **Oráculo de tempo (novo, não exigido pela régua, mas aberto):** as 4 causas colapsam no **corpo**,
   não no **custo**. "não existe" resolve em 1 consulta; "sem READ" resolve em 2 (existência + resolução
   de ACL, `DocumentServiceImpl.java:519-527`). Um atacante que mede latência distingue "existe no meu
   tenant" de "não existe" — que é exatamente o que `§3.2.4` fecha no corpo. Declarar o risco e decidir
   (aceitar, ou normalizar com uma consulta única/ruído).

**Conclusão do item**: a SPEC **não** deixa nenhum caminho consultando `metadata_definition` sem passar
por `document_type` no nível de serviço — mas a garantia é 🟠 **parcial** (processo + teste), igual à
EX-01, e o teste prometido é inexequível como escrito.

### 2.3 Item 3 — validação de entrada server-side — **partial** (falha bloqueante declarada)

- **Presente**: `@Valid` + `FieldSaveDTO` com `@NotBlank @Size(2..120)` em `key`, `@NotBlank @Size(2..120)`
  em `label`, `@NotNull` em `fieldType` (`backend/metadata/web/internal/.../dto/FieldSaveDTO.java:17-30`;
  SPEC `:436-440`); violação ⇒ `400` (`GlobalExceptionHandler.java:225-231`), declarado em `SPEC.md:551`;
  saída por DTO explícito (`FieldResponseDTO`), nunca entidade.
- **Ausente (falha bloqueante pela leitura estrita da régua)**: os **6 campos novos** não têm nenhuma
  constraint. `groupKey` (`VARCHAR(60)`, regex `^[A-Z0-9_]{2,60}$`, `SPEC.md:157,172`), `ordinal`
  (`>= 0`, `:170`), `valueRules` (JSONB objeto, `:160,176`) e `lookupTypeId` (UUID) dependem **só** do
  `CHECK` do banco. E o `CHECK` não chega ao cliente como `422`: em
  `DocumentTypeServiceImpl.java:250-258` a violação de integridade é convertida em
  `FieldKeyExistsException` (**409 "Field key already exists"**) quando ocorre no `save`, ou escapa como
  exceção não-`BaseException` (**500**) quando o flush cai no commit — `AbstractRepository.java:42-45`
  (`persist` sem flush) e `:163-165` (`remove` sem flush).
- **Sem teto de tamanho**: `valueRules` é `Map<String,Object>` (`SPEC.md:314`) — nenhuma profundidade,
  nenhuma contagem de chaves, nenhum limite de bytes; `regex` é string livre (`SPEC.md:333`) aceita e
  **executada** sobre valores (`:345`). Um `COMPANY_ADMIN` grava `(a+)+$` e o upload de todo documento
  daquele tipo passa a sofrer backtracking catastrófico (DoS persistente). Nenhum item da SPEC trata
  isso; a régua exige controle de volume justamente para o caminho de upload (`§3.1.8`).

**Conclusão**: validação existe e é server-side, mas cobre 3 de 9 campos de entrada e delega os 6 novos
a um mecanismo que devolve o status errado. Item **partial**, com falha bloqueante nomeada.

### 2.4 Item 4 — consultas parametrizadas — **pass**

Toda query nova descrita na SPEC é JPQL parametrizada e explícita: `SPEC.md:376-377` ("novo método no
repositório, JPQL parametrizada" para `id + company_id` sem `deleted_at`) e `SPEC.md:389-390`
(`findByIdAndCompany`, que já existe com `setParameter` em `DocumentTypeRepository.java:27-33`).
O predicado de lookup é descrito com bind (`:371-372`). **Nenhuma** das seções especifica concatenação
de entrada em query, `ORDER BY` vindo do cliente ou `LIKE` montado por string; a mudança de ordenação
(`ordinal, field_key`, `:413`) é constante no lado do servidor, não vem do request. Também não há
`size` livre novo: as rotas tocadas não recebem paginação.

### 2.5 Item 5 — hash de senha + política — **pass** (não afetado)

A SPEC não altera autenticação, credenciais nem `LocalAuthenticationProvider`; §12.7-8 fecham
"permissões" e "MFA/segurança de autenticação" fora de escopo (`SPEC.md:788-790`). Nada no contrato
(`:476-572`) toca senha ou login. O desvio D-05 (ausência de MFA) permanece como estado do repo, **não**
como consequência desta SPEC.

### 2.6 Item 6 — ciclo de vida do token — **pass** (não afetado)

Nenhuma rota nova entra em `SecurityConfig` (`SPEC.md:820-821`), nenhum claim novo, nenhum token em URL
ou query. A única superfície de autenticação tocada é a **presença** de principal autenticado, que
continua exigida por `anyRequest().authenticated()`. Os desvios D-03 (logout sem revogação), D-04 (sem
refresh) e D-06 (deny-list em memória) seguem abertos e **não** são agravados aqui.

### 2.7 Item 7 — TLS/HSTS — **not verifiable**

Não existe perfil de produção neste repositório (é o veredito que a própria régua registra para o item
7). A SPEC não altera transporte, porta nem terminador (`§4.1`, `§4.5`). Declarar este item verde a
partir da SPEC seria atestado falso.

### 2.8 Item 8 — headers de segurança — **pass** (não afetado)

A SPEC não cria rota fora de `/internal/**`, não altera `SecurityConfig`, CORS nem `headers()`. As
respostas novas (`406`, `503`, `409`) usam o mesmo pipeline de `@RestControllerAdvice`
(`GlobalExceptionHandler.java:203-222`), logo herdam o que existe hoje — inclusive a **ausência** de CSP
(D-09) e de CORS explícito (D-10), que seguem como desvios do repo, não desta SPEC. Nenhuma resposta
nova serve bytes, então `nosniff` não muda de criticidade.

### 2.9 Item 9 — frontend sem HTML não sanitizado — **pass** (não afetado)

O ciclo não toca `.vue`, store, service ou i18n (`SPEC.md:782-783`), e o envelope novo (`:495-512`) é
JSON, sem HTML. Não há `v-html`/`innerHTML` introduzido por este contrato. Observação registrada em
R-03: o front atual **não** entende as chaves novas (`TypeFormModal.vue:123`, `DocumentFormModal.vue:50`,
`documentType.ts:3`) — é divergência de contrato, não de sanitização.

### 2.10 Item 10 — segredos — **pass**, com nota

- Nenhum segredo, chave ou credencial é introduzido pelo contrato. O corpo de erro é restrito a
  `campo` + `motivo` (`SPEC.md:540-545`) e a `RNF-MR-03` proíbe eco de valor e de PII (`:604`).
- **Nota (não é segredo, é higiene de erro):** o `503` de Q-02 reusa `aclUnavailable`, cujo corpo é
  `{message:"ACL … is unavailable", status:503}` (`DocumentServiceImpl.java:741-743`, com textos em
  `:525`, `:540`). Isso **expõe o subsistema interno** que falhou e é alcançável **agora também no
  caminho de escrita** — que antes não o expunha. A régua (`§3.1.11`) aceita 503 genérico; a SPEC não
  decide o texto. Recomendação: mensagem neutra ou reuso consciente declarado.

### 2.11 Item 11 — rate limiting e quota — **partial**

- **Rate limit**: a SPEC **não** cria fluxo da lista fechada de `§3.1.8` (login, troca de senha,
  auto-cadastro, registro público, upload/criação de documento, criação de pasta de primeiro nível). Os
  uploads que passam a validar mais **continuam** com o limiter existente
  (`DocumentServiceImpl.java:167` — `rateLimiter.check` **antes** de `typeValidator.validate`).
  **`PUT /fields/{key}` é escrita de schema e não está na lista** — não exigir limiter ali é `N/A`
  **com razão**, e a autorização é admin-only.
- **Por que `partial`**: a lacuna real de volume neste ciclo **não** é o número de requisições, é o
  **custo por requisição**. `regex` do cliente (`SPEC.md:333,345`) + `valueRules` sem teto (`:314`)
  podem transformar **um** upload legítimo em CPU ilimitada, sem limiter que ajude (o limiter conta
  requisições, não trabalho). Nenhum cap de campos por tipo, de elementos por multi, de tamanho de regex
  ou de `valueRules`. Isso é exatamente o que `§3.1.8` chama de "métrica declarada sem enforcement".
- **Quota de armazenamento**: a SPEC não toca `storage_quota_bytes` (D-02, aberto). Nenhuma regressão,
  nenhuma melhoria.

### 2.12 Item 12 — dependências auditadas — **not verifiable**

A SPEC **não** adiciona dependência: §1.2 (`:107-108`) prova que `document/api → metadata/api` já
existe (`backend/document/api/pom.xml:39-42`), e nenhum `pom.xml` é alterado pelo contrato. Mas a régua
diz que "auditoria não executada **não** é item verde", e o repositório não tem o tooling (D-15):
`org.owasp:dependency-check-maven` não está em nenhum `pom.xml` e não há script `audit` no frontend.
Não executei auditoria nesta revisão. **not verifiable**.

### 2.13 Item 13 — actuator/Swagger — **pass** (não afetado)

A SPEC não mexe em `application.properties` de actuator (`management.endpoints`), não adiciona rota
pública e mantém tudo sob `/internal/**` autenticado. O desvio D-08 (docs de API acessíveis a qualquer
autenticado, sem chave de desligamento por perfil) permanece **aberto** e não é agravado: nenhuma
operação nova é exposta por `@Operation` sem estar atrás de `@HasPermission`.

### 2.14 Item 14 — mobile — **N/A**

Não existe cliente mobile neste repositório. O veredito de segurança **não** declara cobertura MASVS.

---

## 3. Anti-oracle — as 4 causas de `LOOKUP_NOT_FOUND` produzem o mesmo corpo?

**Sim, no corpo — com uma ressalva de tempo (item 2, §2.2-4).**

As quatro causas estão enumeradas em `SPEC.md:369-373` e `:385-387`: não existe × outro tenant × tipo
errado × sem READ. O corpo é montado por uma única via (`MetadataInvalidException` → ramo novo de
`handleBase`, `SPEC.md:466-472`) com `code` fixo `METADATA_INVALID` e `violations:[{campo,motivo}]`
(`:528-544`); `campo` é o `field_key` **da requisição** (igual nas 4 causas) e `motivo` é o mesmo
`LOOKUP_NOT_FOUND`. Não há caminho que devolva `403` (proibido por `§3.2.4`) nem `404` de recurso:
`INV-F4` (`SPEC.md:634`) fixa isso como invariante.

O que **não** está fechado:

1. **Tempo**: "não existe" = 1 consulta; "sem READ" = 2 (existência + `permissionService.load`). Oráculo
   residual por latência. `SPEC.md:602` recusa p95 como critério de RNF — logo esse canal **não** é
   medido nem mitigado.
2. **Corrida**: se o alvo existir no passo 2 e sumir antes do passo 3, `load` devolve `null` e o código
   de leitura converte `null` em `503` (`DocumentServiceImpl.java:540-541`). A SPEC reusa esse envelope
   (`:382-384`) sem distinguir "null por infra" de "null por nó ausente" — o que troca `LOOKUP_NOT_FOUND`
   por `503` e, por definição, **distingue** o caso.

**`Q-02 = 503` vaza estado interno?** Vaza **um** estado: o nome do subsistema e o fato de a ACL não
estar operacional (`aclUnavailable`, mensagem literal em `DocumentServiceImpl.java:741-743`). Não vaza
tenant, existência de documento nem conteúdo. É mais ruído operacional que oráculo — mas é decisão que a
SPEC não toma (§2.10, nota).

---

## 4. Deny-by-default — `Q-03 = 409 LOOKUP_TARGET_IN_USE` revela lookup cross-tenant?

**Não revela — desde que a FK só seja escrita pela aplicação. E o SPEC, como está, não garante esse
"desde que".**

- O `delete` é escopado **antes** de qualquer decisão: `loadScoped(id, companyId)` →
  `ObjectNotFoundException` ⇒ `404` (`DocumentTypeServiceImpl.java:215`, `:288-294`). Logo o `409` só é
  produzido para um tipo **do tenant corrente**.
- Portanto um `409` significa "alguém **no meu tenant** referencia este tipo" — e, como
  `lookup_type_id` só é gravado por `addField`/`updateField` com `findByIdAndCompany`
  (`SPEC.md:389-390`), a referência é necessariamente do mesmo tenant. Não há vazamento cross-tenant.
- **A premissa é frágil**: a FK é **global** (`SPEC.md:179-180`). Um `INSERT` fora da aplicação cria
  referência cross-tenant; a partir daí (a) o tenant dono **não consegue apagar** o próprio tipo
  (`ON DELETE RESTRICT`) e (b) o `409` deixa de significar "no meu tenant". É exatamente o tipo de
  garantia que o repo já fechou para `folders` com FK composta (`SchemaAlignmentTest.java:577-583`) e
  que a SPEC não fecha aqui.
- **Deny-by-default do código novo**: os três códigos novos (`FIELD_IMMUTABLE`,
  `FIELD_KEY_IMMUTABLE`, `LOOKUP_TARGET_IN_USE`) **não têm mecanismo** para chegar ao corpo —
  `GlobalExceptionHandler.java:203-222` só emite `code` para 3 tipos conhecidos e `BaseException`
  (`commons/api/.../exceptions/BaseException.java:7-49`) não tem campo `code`. Na prática o cliente
  recebe `409/422` **anônimo**: fecha por status, mas não pelo código que o contrato promete.

---

## 5. Achados de segurança (com os dois lados)

| # | Sev. | Achado | SPEC | Código |
|---|---|---|---|---|
| S-1 | 🔴 | `ordinal`/`group_key`/`value_rules`/`lookup_type_id` sem constraint de entrada; violação de `CHECK` vira `409 "Field key already exists"` ou `500` | `SPEC.md:551`, `:556`, `:648` | `DocumentTypeServiceImpl.java:250-258`; `AbstractRepository.java:42-45`, `:163-165` |
| S-2 | 🟠 | `regex` fornecido pelo cliente, sem teto/complexidade, avaliado no upload ⇒ ReDoS persistente (DoS no caminho de escrita) | `SPEC.md:333`, `:341`, `:345` | `MetadataSchemaValidator.java:40-52` (nenhum limite herdado); `V20260910002:35` |
| S-3 | 🟠 | Isolamento de `metadata_definition` é transitivo; a query não carrega tenant e o critério de prova prometido não é executável | `SPEC.md:265`, `:591` | `MetadataDefinitionRepository.java:20-26`; `DocumentTypeServiceImpl.java:296-306` |
| S-4 | 🟠 | FK de lookup tenant-cega; o padrão de FK composta por tenant já existe no repo e não é aplicado | `SPEC.md:178-180`, `:212` | `SchemaAlignmentTest.java:569-583` |
| S-5 | 🟠 | Oráculo por latência entre as 4 causas de `LOOKUP_NOT_FOUND` (corpo igual, custo diferente) | `SPEC.md:369-373`, `:385-387` | `DocumentServiceImpl.java:519-527` |
| S-6 | 🟠 | `503` de Q-02 reusa envelope com mensagem interna e confunde "ACL fora" com "nó ausente por corrida" | `SPEC.md:382-384`, `:799` | `DocumentServiceImpl.java:741-743`, `:540-541` |
| S-7 | 🟠 | `code` de `FIELD_IMMUTABLE`/`FIELD_KEY_IMMUTABLE`/`LOOKUP_TARGET_IN_USE` sem mecanismo de emissão | `SPEC.md:554`, `:798`, `:800` | `GlobalExceptionHandler.java:203-222`; `BaseException.java:7-49` |
| S-8 | 🟢 | `DocumentTypeSecurityIT` (única matriz de RBAC do módulo) só roda com `-Pintegration`; a rota nova fica sem cobertura de L1 no build padrão | `SPEC.md:681` | `metadata/web/internal/pom.xml` (sem Failsafe); regra do repo |

---

## 6. Veredito

**`partial`** — 14/14 itens contados; nenhum `pass` global porque:

- **item 3** tem **falha bloqueante** pela leitura estrita da régua ("endpoint sem validação de entrada"):
  6 dos 9 campos de entrada não têm validação de aplicação e o status resultante é o errado;
- **item 2** depende de uma mitigação (EX-01) cuja prova prometida não é executável e cuja garantia
  estrutural (FK por tenant) não foi adotada;
- **item 11** tem lacuna real de controle de volume: o custo por requisição (regex/`valueRules`) não tem
  teto algum;
- **itens 7 e 12** são `not verifiable` nesta revisão (sem perfil de produção; sem tooling de auditoria —
  D-15) e a régua não os converte em verde por ausência de execução.

**Nenhum item falha por ausência de `@HasPermission`, por query concatenada ou por segredo** — os três
eixos onde este ciclo poderia ter sido pior estão limpos.

---

# Rodada 2 (2026-10-27)

> **Artefato revisado**: `SPEC.md` **1286** linhas (`draft`, commit `0da7d02`), contra a régua
> `.agents/rules/security-standard.md` (§3.1.x, §3.2.x, §4, §5.2/EX-01).
> **Método**: cada `S-n` foi conferido no código-fonte citado **e** na SPEC; correção declarada sem
> mecanismo verificável conta como `parcial`. Nenhum item foi aceito por declaração do autor.
> **Escopo**: idêntico ao da rodada 1 — o checklist é aplicado **contra esta SPEC**, não contra o
> repositório inteiro.

## R2.1 — Achados de segurança da rodada 1

| # | Achado | Corrigido? | Evidência (SPEC + código) | O que falta |
|---|---|---|---|---|
| **S-1** | 6 campos sem constraint; `CHECK` virava `409` falso ou `500` | **sim** | **SPEC**: `:550-563` (tabela por campo: tipo, obrigatoriedade por verbo, limite, formato e status de recusa para `key`/`label`/`fieldType`/`multi`/`searchable`/`ordinal`/`groupKey`/`lookupTypeId`/`valueRules`/`required`), `:379-390` (payload de `value_rules`: ≤4 chaves, profundidade 1, `default` array ≤100 / string ≤1000, serializado ≤4096 bytes, `regex` ≤200), `:578-588` (borda `400` × domínio `422`), `:942` (`RF-MR-17`). **Código**: `handleValidation` de fato responde `400` (`GlobalExceptionHandler.java:225-231`); `MetadataSchemaException` já é `422` (`MetadataSchemaException.java:14`); o catch a discriminar foi localizado exatamente (`DocumentTypeServiceImpl.java:251-258`) | **N4** (agora em `REVIEW-SPEC.md`): os 4 campos viraram **obrigatórios** no `POST`, contra `ADR.md:296-298` ("nasce …, salvo o que o DTO declare"). Não é falha de validação — é de contrato, e afeta a borda |
| **S-2** | `regex` do cliente ⇒ ReDoS persistente | **parcial** | **SPEC**: `:737-765` (§3.9: teto 200, `Pattern.compile` com `PatternSyntaxException`, denylist estrutural, sonda com `CharSequence` e deadline 50 ms, `matches()` full match), `:404-407` (memo por requisição), `:943` (`RF-MR-18`), `:1112` (R-12 declara o residual). **Código**: nada herdado hoje (`MetadataSchemaValidator.java:34-53` só valida key/label/tipo/options) — a SPEC sabe disso (F35). **Verificação da denylist**: `(a+)+$` ✔ (corpo do grupo tem `+`, seguido de `+`), `(a\|aa)+$` ✔ (`\|` + `+`), `a**` ✔ (quantificador sobre quantificador) | **Furo conhecido fora da denylist**: a regra exige `*`, `+`, `{m,}` ou `\|` **dentro** do grupo, seguido de `*`, `+` ou `{m,}` — não cobre (i) `?` dentro do grupo (`(a?)+$`, `(a?){25}a{25}` — este último é o caso clássico exponencial em `java.util.regex`), nem (ii) quantificador **exato** como gatilho (`{25}` em vez de `{m,}`). A sonda mitiga parte (3 entradas fixas de 64/65/64 chars: `(a?){25}a{25}` com 64 chars de `"a"` chega a ~2²⁵ passos e estoura os 50 ms; com `N` menor — `(a?){10}a{10}` — não estoura), mas **não** é análise. Declarar o furo nomeadamente em §3.9/R-12 (o texto atual diz "não é analisador de complexidade", o que é honesto, porém não lista o caso `?`-em-grupo). Recomendação: adicionar `?` e `{n}` ao gatilho do grupo quantificado — custo de uma linha |
| **S-3** | `metadata_definition` sem tenant na query; critério de prova inexequível | **sim** | **SPEC**: `:767-797` (§3.10: regra congelada + inventário de **8** linhas de consulta com chamador, origem do `typeId` e guarda) e `RF-MR-11(b)` reescrito (`:936`). **Verificação do inventário** (todas em `MetadataDefinitionRepository.java`): `findByType` `:20-26` ✔; `findByTypeAndKey` `:28-37` ✔; `existsByTypeAndKey` `:39-48` ✔; `countByType` `:50-58` ✔ (sem chamador de produção — `grep "countByType("` fora de teste ⇒ só a definição); `countByTypeIds` `:60-74` ✔; `deleteByType` `:76-81` ✔; **nova** `existsByLookupTypeId` (não existe hoje, declarada como nova) ✔. **Chamadores**: `:172`, `:220`, `:245`, `:252`(`save`), `:277`(`delete`), `:300`, `:309` — todos com `typeId` vindo de `loadScoped`/`findByCompany`; `create` **não** anexa campos (`DocumentTypeServiceImpl.java:97-99` seta `fields = List.of()`), como a SPEC afirma | Nada faltando no repositório. `save`/`delete` são herdados de `AbstractRepository` e não carregam `typeId` — fora do escopo da regra, corretamente |
| **S-4** | FK de lookup tenant-cega | **sim (garantia 🟠 declarada)** | **SPEC**: valida **no serviço** por `DocumentTypeRepository.findByIdAndCompany(lookupTypeId, companyId)` (`:471-482`), com `404` anti-oráculo e ordem vinculante; `INV-E10` (`:989`); R-11 (`:1111`); Q-04 (`:1188`). **Código**: o método existe com **essa assinatura** — `DocumentTypeRepository.java:26-34`, JPQL com `:id` + `:companyId` e `setMaxResults(1)` | Fechamento estrutural (FK composta) segue fora, por emenda de DDL do ADR ⇒ `partial` **declarado**, não maquiado. **Mas** ver N-3 abaixo: o caminho que fecha a garantia em runtime devolve `404` para alvo soft-deleted |
| **S-5** | Oráculo por latência | **sim (aberto, honesto)** | `SPEC.md:460-470` ("risco declarado, não fechado"; "esta SPEC **não** afirma que o canal está fechado"), `:1110` (R-10), `:1189` (Q-05), mitigação mensurável `:465-467` (`verify(aclGate, times(1))` no caso "existe", `times(0)` nos três casos do passo 2) + rate limit `DocumentServiceImpl.java:167` antes da validação (confirmado) + recusa de p95 `:967` | Nada. O risco continua **aberto** e está escrito como aberto — é o que a régua pede |
| **S-6** | `503` com mensagem interna | **parcial** | **SPEC**: `:729-732` e `:896` congelam `{"message":"Service temporarily unavailable","status":503}` — sem `code`, `reason`, subsistema, exceção ou tabela; `MetadataLookupUnavailableException` **não** implementa `CodedException` (`:727`) e a mensagem não concatena valor submetido (`:733`). Está alinhado ao comentário do próprio handler (`GlobalExceptionHandler.java:210-214`, verificado) | **N-4 abaixo**: a enumeração "duas — e só duas — origens" (`:448-456`) é **falsa**. `AclContextAssembler.currentSubject()` lança `BaseException("ACL group membership snapshot is unavailable", 503)` (`AclContextAssembler.java:56-66`) e `documentChain()` lança `"Document inheritance snapshot is unavailable"` (`:76-79`) — nenhuma das duas vira `MetadataLookupUnavailableException`, então o corpo neutro **não** é garantido em todo o caminho do lookup |
| **S-7** | `code` sem mecanismo | **sim** (= `C2` do `REVIEW-SPEC`) | `SPEC.md:676-735` (§3.8: `CodedException` em `commons/api`, um ramo entre `GlobalExceptionHandler` `:220` e `:221`, 5 exceções congeladas). Verificação de camadas: `commons/api` não depende de `metadata` (`commons/api/pom.xml:21-45`); `security/impl` depende de `commons-api` (`security/impl/pom.xml:35`); `body()` monta só `message`+`status` (`:339-344`) ⇒ sem chave duplicada | Nada. `handleBase` está em `:203-222` e o ramo novo entra depois de `CountedConflict` (`:218-220`) — os 3 `instanceof` não mudam |
| **S-8** | `DocumentTypeSecurityIT` só roda com `-Pintegration` | **sim (declarado, não corrigido)** | `SPEC.md:142-151` (§1.3, bloco S-8 com os dois motivos e o débito TD-03), `:937(c)` (`RF-MR-12c`), `:1051` (§8.4). Código: `DocumentTypeSecurityIT:25-33` tem `Map.of(...)` com 8 entradas e o teste itera o `Map` (`:36-48`) — a rota nova **não** seria pega sem a linha `updateField` | Nada a corrigir aqui; o débito é pré-existente e está nomeado |

## R2.2 — Achados novos de segurança (introduzidos ou expostos pela rodada 2)

### 🟠 N-3 — `RF-MR-03` "alvo soft-deleted ⇒ aceito" produz **404** anti-oráculo com o helper prescrito

- **SPEC**: `SPEC.md:435-438` (não usar `findActiveByIdAndCompany` **para a existência**; criar leitura
  por `id + company_id` sem o predicado) e `:439-442` (ACL por
  `acl.documentChain(id, companyId)`); `:455-456` ("`TenantResourceNotFoundException`, que é `404`, é
  relançado intacto"); `:928` (`RF-MR-03`: "alvo soft-deleted ⇒ **aceito**"); `:998` (`INV-F4`:
  "nunca `403`, nunca `404` de recurso").
- **Código**: `AclContextAssembler.documentChain` (`document/impl/.../acl/AclContextAssembler.java:76-79`)
  resolve o alvo por `documentRepository.findActiveByIdAndCompany(documentId, companyId)` — com
  `deletedAt IS NULL` (`DocumentRepository.java:19-27`) — e o `orElseThrow` lança
  `TenantResourceNotFoundException` (`commons/impl/.../TenantResourceNotFoundException.java:19-24`,
  **404**).
- **Impacto (segurança)**: violação direta de `security-standard.md` §3.2.4. Um atacante distingue
  "documento existe e foi apagado" de "não existe" pela **classe de status** (`404` × `406`), o que é
  exatamente o oráculo que as 4 causas colapsadas existem para fechar. É mais grave que o oráculo de
  latência (`S-5`), porque é determinístico e independe de medição.
- **Correção mínima**: montar a cadeia do alvo inativo pela pasta (`AclContextAssembler.folderChain`
  já é público) a partir da leitura sem filtro que a própria SPEC exige, e cobrir com 1 caso no
  `MetadataValidationIT` ("alvo soft-deleted ⇒ aceito"). Alternativa: declarar em §12 que alvo
  soft-deleted **não** é referenciável e emendar o ADR (`ADR.md:218-219`).

### 🟠 N-4 — a origem extra de `503` não é neutralizada e vaza nome de subsistema interno

- **SPEC**: `SPEC.md:448-456` ("Duas — e só duas — origens") e `:729-732` (corpo neutro).
- **Código**: `AclContextAssembler.java:56-66` (`"ACL group membership snapshot is unavailable"`) e
  `:76-79` / `:210-213` (`"Document inheritance snapshot is unavailable"`, `"ACL inheritance snapshot
  is incomplete"`) — todas `BaseException` com `HttpStatus.SERVICE_UNAVAILABLE`
  (`AclContextAssembler.java:246-248`), nenhuma delas é `AclGate.load`.
- **Impacto**: o corpo prometido em S-6 só vale para `MetadataLookupUnavailableException`; um `503`
  que nasça na montagem do contexto leva a mensagem interna para o cliente — o oposto de
  `security-standard.md` §3.1.11 e do próprio comentário do handler
  (`GlobalExceptionHandler.java:210-214`). Além disso, `currentSubject()` executa
  `membershipQuery.findActiveGroupIds` — 1 query (`GroupMemberRepository.java:89-95`) — e o resolvedor
  é descrito "por elemento" (`SPEC.md:430-434`): com campo multi, isso é N+1 e contamina o delta de
  `RNF-MR-01(c)` (`:965`).
- **Correção mínima**: (i) resolver `NodeSubject` **uma** vez por requisição; (ii) incluir
  `currentSubject`/`documentChain` na lista de origens que viram `MetadataLookupUnavailableException`
  (ou declarar que essas duas respondem o 503 genérico e provar por IT).

### 🟡 N-6 — `S-2`: o furo `?`-em-grupo / `{n}` exato deve ser nomeado

Detalhado em S-2 acima. O texto atual de R-12 (`:1112`) declara "denylist + sonda, não análise de
complexidade" — honesto, mas genérico. Nomear o padrão que **passa** na denylist (`(a?){25}a{25}`)
evita que um leitor futuro trate a guarda como fechada. Custo: uma linha em §3.9.

## R2.3 — Checklist dos 14 itens (recontagem)

| # | Item | Rodada 1 | Rodada 2 | Motivo da mudança |
|---|---|---|---|---|
| 1 | Autorização por endpoint | pass | **pass** | §1.3 (`:127-151`) cobre as 5 rotas; `PermissionCatalog.java:130-131` reconferido; `DocumentTypeController:182-183,201-202` confirmados; a rota nova nasce com `@HasPermission("TYPE_WRITE")` |
| 2 | Isolamento multi-tenant + 404 anti-oracle | partial | **partial** | Mitigação agora **executável** (`RF-MR-11(b)`, `:936`) e inventário real (§3.10), mas: EX-01 segue 🟠, FK global segue (Q-04) e **N-3** introduz `404` determinístico para alvo soft-deleted |
| 3 | Validação de entrada server-side | partial (falha bloqueante) | **pass (com N4)** | Os 9 campos têm tipo/limite/status (`:550-563`) e `value_rules` tem tetos numéricos (`:379-390`); a falha bloqueante da rodada 1 (6 campos delegados ao `CHECK`) está fechada. `required` primitivo permanece — declarado em R-07 (`:1107`), **pré-existente** |
| 4 | Consultas parametrizadas | pass | **pass** | Inventário §3.10 mostra JPQL com `:typeId`/`:companyId`; a leitura nova do alvo é "JPQL parametrizada" (`:438`); `buildOrderBy` por allowlist continua em `DocumentTypeRepository:92-108` |
| 5 | Hash de senha + política | pass | **pass** | não afetado (§12.7-8, `:1175-1176`) |
| 6 | Ciclo de vida do token | pass | **pass** | nenhuma rota nova em `SecurityConfig`; nenhum claim novo |
| 7 | TLS/HSTS | not verifiable | **not verifiable** | não existe perfil de produção neste repo — declarar verde seria atestado falso |
| 8 | Headers de segurança | pass | **pass** | `@RestControllerAdvice` único; nenhuma resposta serve bytes; D-09/D-10 seguem do repo |
| 9 | Frontend sem HTML não sanitizado | pass | **pass** | ciclo não toca `.vue`/store (`:1169-1170`) |
| 10 | Segredos fora de código/log/URL/resposta | pass (nota) | **partial** | A nota da rodada 1 foi **atendida** (corpo neutro, `:729-732`), mas **N-4** mostra que o neutro não cobre todas as origens do `503` — vaza nome de subsistema |
| 11 | Volume: rate limiting e quota | partial | **partial** | `RNF-MR-05` (`:952`) congela tetos reais (200 chars, 4096 bytes, 4 chaves, 100/1000) — avanço concreto; mas (a) não há teto de campos/tipo nem de elementos/valor (declarado fora, Q-05), (b) a guarda de regex tem furo nomeado (S-2/N-6), (c) o custo por requisição segue parcialmente aberto |
| 12 | Dependências auditadas | not verifiable | **not verifiable** | sem plugin OWASP (D-15); nenhuma dependência nova entra (`commons/api/pom.xml` inalterado, `security/impl` já tinha `commons-api`) |
| 13 | Actuator/Swagger | pass | **pass** | não afetado |
| 14 | Mobile MASVS 2.x | N/A | **N/A** | sem cliente mobile neste repositório |

**Contagem**: 14/14 itens contados. `pass` = **8** (1, 3, 4, 5, 6, 8, 9, 13) · `partial` = **3**
(2, 10, 11) · `not verifiable` = **2** (7, 12) · `N/A` = **1** (14).
Na rodada 1 eram 5 `pass`; subiram **item 3** (validação de entrada) e **item 10** — este último
**caiu de volta para `partial`** com N-4, depois de ter sido corrigido no corpo de erro.

## R2.4 — Veredito da rodada 2

**`partial`** — 14/14 contados; a nota **subiu** em relação à rodada 1 (8 `pass` contra 5), mas os
itens que sustentam o veredito continuam abertos:

1. **item 2** — a mitigação da EX-01 agora é executável (avanço real), porém **N-3** cria um oráculo
   **determinístico** (`404` × `406`) para alvo soft-deleted, que é a classe de defeito que `§3.2.4`
   proíbe. É o achado de segurança mais forte desta rodada.
2. **item 10** — o corpo do `503` está neutro **na exceção desenhada**, mas a enumeração das origens
   está incompleta (**N-4**): dois caminhos de `AclContextAssembler` ainda emitem a mensagem interna.
3. **item 11** — os tetos de `RNF-MR-05` são um avanço concreto; o furo da denylist (`?`-em-grupo /
   `{n}` exato, **N-6**) e a ausência de teto de campos/tipo mantêm o item em `partial`, como a
   própria SPEC declara.
4. **itens 7 e 12** — `not verifiable` nesta revisão (sem perfil de produção; sem tooling de
   auditoria — D-15). A régua não os converte em verde por ausência de execução.

**Nenhum item falha por**: `@HasPermission` ausente, query concatenada, segredo em código/log/URL,
entrada sem validação nos 9 campos, ou corpo de erro com eco de valor. Os eixos onde o ciclo poderia
falhar de forma grave estão fechados; o que resta é **um** vazamento de status (N-3), **um** vazamento
de mensagem (N-4) e **um** furo de guarda (N-6) — todos com correção localizada na SPEC.

---

# Rodada 3 (final) — 2026-10-27

> **Artefato revisado**: `SPEC.md` **1149** linhas (`draft`, commit `c1c9522`), contra a régua
> `.agents/rules/security-standard.md` (§3.1.x, §3.2.4, §3.1.11, §4, §5.2/EX-01).
> **Escopo travado**: só o que a rodada 3 mexeu — `S-2` (§3.9), `S-6` (§3.4.1/§3.8/§4.4), o efeito
> disso nos itens 2, 10 e 11 do checklist, e as duas perguntas que a rodada 2 deixou (`N-3`, `N-4`).
> Nada de escopo novo: 3ª e última rodada.
> **Método**: cada afirmação foi conferida no código. Onde o comportamento de regex estava em jogo,
> o padrão foi **compilado em JDK 21** (`Pattern.compile`) além da leitura da regra — a denylist é
> prosa até alguém medir.

## R3.1 — Tabela de fechamento

| item | fechado? | evidência (SPEC ↔ código) | residual |
|---|---|---|---|
| **S-2** — `regex` do cliente como arma de DoS persistente | **parcial** | §3.9 (`SPEC.md:694-732`) congelou **4 camadas** (200 chars · `Pattern.compile` · `MetadataRegexGuard.reject` · sonda com deadline de 50 ms) e a denylist passou a ter gatilho **e** corpo, ambos aceitando `?` e `{…}` (`:702-705`) — era exatamente o furo `N6`. **Conferência padrão a padrão (regra × JDK 21):** `(a?)+$` ⇒ corpo com `?` + `+` externo ⇒ **recusa** ✔ · `(a{2})+$` ⇒ corpo com `{2}` + `+` externo ⇒ **recusa** ✔ · `(a?){25}a{25}` ⇒ corpo com `?` + `{25}` externo (o `{…}` **exato** agora é gatilho) ⇒ **recusa** ✔. Medido: os três compilam, logo dependem mesmo da guarda. O residual foi **exposto, não escondido**: `.*.*.*=` compila, **passa** na denylist, e há teste que asserta que passa (`whenChainOfTopLevelQuantifiers_thenGuardAccepts_documentedResidual`, `SPEC.md:726-728`) + sonda `OVERLAP_CHAIN` (200×`a` + `!`) tentando pegá-lo (`:718-719`) | **Duas linhas da tabela de `SPEC.md:709-713` não são verdadeiras com a regra congelada.** (i) `(?:ab){3,}` (`:711`): o corpo `ab` não tem quantificador nem `\|`, então a guarda **aceita** — a linha diz "fechado (`N6`)". (ii) `(a)\1+` (`:713`): o grupo `(a)` não é seguido de quantificador ⇒ **aceita**, e a linha diz "já coberto". Ambos são **seguros** (lineares), então é erro de prosa, não buraco. Por outro lado `a**`/`a+?+` (`:712`) **são** recusados, mas pela camada 2 e não pela denylist (`PatternSyntaxException: Dangling meta character`, medido) — "já coberto" é verdade por outra via. (iii) "6 entradas, 5 formas, uma sonda por forma" (`:720-721`) não tem mapa forma→sonda declarado e, das 6 constantes (`:716-719`), nenhuma é identificável para as formas 4 e 5. Nada disso reabre o risco real: o que **é** perigoso está fechado e o que não está está declarado com teste que o expõe |
| **S-6** — corpo neutro para **todas** as origens de `503` | **sim** | O corpo fixo está em §3.8 (`SPEC.md:685-689`: `{"message":"Service temporarily unavailable","status":503}`, sem `code`/`reason`/subsistema) e a decisão de §3.4.1 (`:421-423`) manda **todas** as origens O1..O4 virarem `MetadataLookupUnavailableException`. **O bloco faz isso:** `catch (BaseException e) { if (e.getHttpStatus() == SERVICE_UNAVAILABLE) throw new MetadataLookupUnavailableException(); return false; } catch (RuntimeException e) { throw new …; }` (`:425-433`) — cobre O2/O3/O4, que nascem como `BaseException(…, 503)` em `AclContextAssembler.java:216-218` / `AclGateImpl.java:190-192`; O1 lança direto. **Fim do caminho conferido:** a exceção **não** implementa `CodedException` (`SPEC.md:683`), então o ramo novo de §3.8 não a toca; `resolveStatus` devolve `getHttpStatus()` (`GlobalExceptionHandler.java:326-329`) e `body()` monta **só** `message`+`status` (`:339-344`) ⇒ o corpo é literalmente o prometido ✔ | Nenhum material. Nota de desenho (declarada, `SPEC.md:435-438`): o `catch` converte **qualquer** `BaseException` que não seja `503` (inclusive o `404` de snapshot) em `false` (deny) — é a escolha certa para `INV-F4` e está escrita |
| **N-3** (segurança, rodada 2) — `404` determinístico para alvo soft-deleted | **sim** | A causa desapareceu por construção: `SPEC.md:399-401` **proíbe** `documentChain` (que resolve o alvo por `findActiveByIdAndCompany`, `AclContextAssembler.java:76-78`) e manda ler sem filtro (`:392-396`). O único `404` que sobra no caminho é `folderChain` com pasta-pai ausente (`AclContextAssembler.java:71-72`) — e ele é capturado e vira `false` (`:427-429`) ⇒ `406 LOOKUP_NOT_FOUND`, **nunca** `404` de recurso. `INV-F4` (`:946`) e §4.4 (`:841`) ficam coerentes | Nenhum **de segurança**. Registro para o outro parecer: a cadeia prescrita está funcionalmente errada (`REVIEW-SPEC.md` R3.1/N1) — e o erro **nega acesso**, não concede: não há oráculo nem escalada |
| **N-4** (segurança, rodada 2) — origem extra de `503` fora do corpo neutro | **fechado por S-6** | Ver a linha `S-6`: as duas origens que a rodada 2 nomeou (`currentSubject` `AclContextAssembler.java:59,66`; cadeia `:76-79,181,222,233`) estão no inventário O2/O3 (`SPEC.md:417-418`) **e** no `catch` que as converte. Nenhuma leva mais a mensagem interna ao cliente | — |

## R3.2 — Checklist dos 14 itens (recontagem final)

| # | Item | R1 | R2 | **R3** | Motivo |
|---|---|---|---|---|---|
| 1 | Autorização por endpoint | pass | pass | **pass** | inalterado; as 5 rotas e o catálogo não mudaram nesta rodada |
| 2 | Isolamento multi-tenant + 404 anti-oracle | partial | partial | **partial** | `N-3` fechado (sem `404`), mas EX-01 segue 🟠, a FK é global (Q-04) e a cadeia de ACL prescrita está errada — **fail-closed**, sem vazamento |
| 3 | Validação de entrada server-side | partial | pass | **pass** | inalterado (9 campos com tipo/limite/status) |
| 4 | Consultas parametrizadas | pass | pass | **pass** | a leitura nova é JPQL com bind (`SPEC.md:393-394`); nenhuma interpolação |
| 5 | Hash de senha + política | pass | pass | **pass** | não afetado |
| 6 | Ciclo de vida do token | pass | pass | **pass** | não afetado |
| 7 | TLS/HSTS | n/v | n/v | **not verifiable** | não existe perfil de produção neste repositório |
| 8 | Headers de segurança | pass | pass | **pass** | não afetado (mesmo `@RestControllerAdvice`) |
| 9 | Frontend sem HTML não sanitizado | pass | pass | **pass** | ciclo não toca `.vue`/store |
| 10 | Segredos fora de código/log/URL/resposta | pass | partial | **pass** | `S-6` fechado: **todas** as origens de `503` caem no corpo neutro; nenhuma mensagem de subsistema chega ao cliente |
| 11 | Volume: rate limiting e quota | partial | partial | **partial** | avanço real (§3.9 com 4 camadas + residual exposto), mas a guarda tem duas linhas de prosa falsas (`(?:ab){3,}`, `(a)\1+`) e seguem sem teto campos/tipo e elementos/`multi` (Q-05) |
| 12 | Dependências auditadas | n/v | n/v | **not verifiable** | sem plugin OWASP (D-15); nenhuma dependência nova entra nesta rodada |
| 13 | Actuator/Swagger | pass | pass | **pass** | não afetado |
| 14 | Mobile MASVS 2.x | N/A | N/A | **N/A** | sem cliente mobile neste repositório |

**Contagem**: **14/14** itens contados individualmente. `pass` = **9** (1, 3, 4, 5, 6, 8, 9, 10, 13)
· `partial` = **2** (2, 11) · `not verifiable` = **2** (7, 12) · `N/A` = **1** (14).
R1 → 5 `pass`; R2 → 8; R3 → **9** (o item 10 volta a `pass`, que era exatamente a dívida de `N-4`).

**Veredito de segurança: `partial`** — pela régua, qualquer `partial`/`not verifiable` rebaixa `pass`
e nomeia o motivo. Os dois `partial` são: (2) garantia 🟠 herdada da EX-01 + FK global declarada em
Q-04; (11) volume por requisição sem teto de campos/elementos e com duas afirmações imprecisas na
tabela da denylist — **não** um furo alcançável: os padrões perigosos conhecidos são recusados e o
residual verdadeiro (`.*.*.*=`) está declarado **com teste que o expõe**, que é o oposto de escondido.

**Nenhum item falha por**: `@HasPermission` ausente, query concatenada, segredo em código/log/URL,
entrada sem validação, corpo de erro com eco, `403` onde a régua exige `404`/`406`, ou mensagem interna
em `503`. Os eixos que a rodada 2 deixou abertos — `S-6`/`N-4` (mensagem) e `N-3` (status) — estão
fechados com mecanismo verificado.

---

# Revisão de segurança do ADENDO-03 (2026-10-27)

> **Objeto**: `.spec/prd/prd-metadados-ricos/ADRs/ADR-001-modelo-de-campo-e-validacao/ADENDO-03-acl-alvo-soft-deleted.md`
> (**275** linhas, `accepted` em 2026-10-27) + o que ele alterou na `SPEC.md` — §3.4 passo 3
> (`SPEC.md:403-434`), `RF-MR-03` (`:904`), §3.4.1 (`:436-465`), §8.1 (`:995-996`), §8.2 (`:1007-1010`).
> **Escopo estreito, declarado**: este parecer **não** reabre a decisão (semântica **(ii)**) e **não** refaz
> os 14 itens do ciclo — os **9/14** da rodada 3 são pressuposto. Audita **uma** coisa: o caminho de
> autorização **novo** que o adendo abre. Nenhum arquivo do ciclo foi editado; este parecer é
> **parecer** — o gate é humano.
> **Método**: leitura **integral** dos arquivos citados dos dois lados (`AclGate.java`,
> `AclGateImpl.java`, `NodeInheritanceReader.java`, `DocumentNodeInheritanceReader.java`,
> `AclContextAssembler.java`, `AclChainBuilder.java`, `NodePermissionResolver.java`,
> `DocumentRepository.java`, `AbstractRepository.java`, `FolderServiceImpl.java`,
> `DocumentServiceImpl.java`, `GlobalExceptionHandler.java`, `V20260912001`, `V20260910005`,
> `V20260910006`). As afirmações que dependem de **medição** foram medidas por `grep`, não inferidas:
> implementações de `NodeInheritanceReader` (**2**), implementações de `AclGate` (**1**) e ausência de FK
> em `node_grant.resource_id`.
> **Estado do código**: **nenhum** dos três elementos do adendo existe ainda —
> `grep -rn 'loadIncludingDeletedTarget\|inheritPermissionsIncludingDeleted\|documentChainIncludingDeleted\|findByIdAndCompanyIncludingDeleted' backend --include='*.java'`
> ⇒ **0** ocorrências. Todo veredito que dependa da implementação futura está marcado como tal, com o
> que provaria depois.

## A.1 — Os 8 pontos auditados

| # | item | veredito | evidência (ADENDO ↔ código) | residual |
|---|---|---|---|---|
| **1** | reproduz **exatamente** `load`, mudando só a leitura? | **sim** | Guardas idênticas: `AclGateImpl.java:146-151` (`requireEnforcementAvailable`), `:168-172` (`requireTenantScope`), `:174-178` (`requireTarget`). Mesmo builder/fold: `AclChainBuilder.java:80-90` (supplier) → `:100-119` (`assemble`) → `NodePermissionResolver.java:37-61`; grants `AclChainBuilder.java:166-192`. Mesmo `try/catch` `AclGateImpl.java:62-72` (`BaseException` relança, resto → `503` `:190-192`). A única troca é o supplier (`ADENO:105-108`). `AclGate` tem **1** implementação (`grep` ⇒ `AclGateImpl.java:34`) | Sem falha hoje. **Invariante que impede divergência é mista** (§A.3) |
| **2** | `default` que lança ⇒ risco de `500`? | **não no caminho prescrito** | `UnsupportedOperationException` é `RuntimeException` ⇒ morre em `AclGateImpl.java:199-201` (`catch (Exception)`) ⇒ `503` (`:190-192`). Compilação das 2 implementações preservada: `DocumentNodeInheritanceReader.java:31` e `NodePermissionIT.java:92` não são forçadas a sobrescrever (`NodeInheritanceReader.java:11-48`) | **Mock Mockito devolve `false`** em vez de lançar (§A.4) |
| **3** | `company_id` em **todas** as leituras? alvo de outro tenant? | **sim** | Passo 1 com tenant (`SPEC.md:396-399`); pasta/ancestrais `AclContextAssembler.java:82` e `:174` (`findByIdAndCompany`/`findByIds(companyId, …)`); grants `AclChainBuilder.java:179`; fold filtra `grant.getCompanyId()` (`NodePermissionResolver.java:108-110`); sujeito de `CompanyContext` (`AclContextAssembler.java:51-52`) | Alvo deletado de outro tenant ⇒ passo 1 vazio ⇒ **`406` pelo mesmo caminho** do inexistente, **1** statement, sem `403`/`404` |
| **4** | causa única? `7º` motivo? timing novo? | **sim / não / declarado (S-5)** | 4 causas colapsam (`SPEC.md:478-479`); enum fechado em 7 (`:505-507`). Timing: o ramo deleted passa a custar **~6 statements** (passo 1 + `AclContextAssembler.java:77` + `:174` + `AclGateImpl.java:194-196` + `AclChainBuilder.java:179`) contra **1** do inexistente — é o `S-5`/`R-10` (`SPEC.md:480-484`) | **Não é causa nova**, mas o `S-5` passa a cobrir população nova (soft-deleted sem READ): não está dito no adendo (§A.5) |
| **5** | deleção não revoga grant — confirmado? | **sim (grep)** | `node_grant.resource_id` **sem FK**: `V20260912001:2-4` ("no FK … validated by the caller"), `:9`; `DocumentServiceImpl.java:311-327` só grava `deletedAt` e não toca `node_grant` | Seguro. Risco LGPD = **encadeamento condicional** (§A.6) |
| **6** | matriz fail-closed completa? | **não — falta 1 origem** | O bloco congelado vigia **só** passos 3-4 (`SPEC.md:452-460`, comentário `:453`). Falha de JDBC no **passo 1** não é `BaseException` e está fora do `try` ⇒ `GlobalExceptionHandler.java:312-319` ⇒ `500 "Internal server error"` | Falha global de infra, **não** induzível por alvo e sem eco ⇒ não bloqueante, mas contradiz `ADENO:142-143` |
| **7** | toca `metadata_definition`? atravessa `document_type`? | **não / não** | Passo 1 lê `documents`; passo 2 compara `documentTypeId` **em Java** (`SPEC.md:401-402`); passos 3-4 são ACL/folders. `lookup_type_id` vem do `MetadataDefinition` já lido fora deste caminho | EX-01 segue 🟠 e **intocada** (`V20260910002:28-39` sem `company_id`; só `document_type.company_id` `:8-10`) |
| **8** | a remissão em `ADR.md:236` é honesta? | **sim, com 2 imprecisões** | `ADR.md:236-240` nomeia o caminho aditivo e diz "a política não muda"; `ADENO:224-227` declara a divergência em vez de lê-la como compatível | (a) a emenda **já está aplicada** — o adendo diz que não; (b) "política não muda" ≠ "conjunto avaliado não muda" (§A.7) |

## A.2 — O que muda e o que **não** muda no caminho novo

**Não muda** (verificado no código, não na prosa): a cadeia é montada no **único** ponto
(`AclChainBuilder.java:100-119`, classe `final`); o vencedor é escolhido no **único** fold estático
(`NodePermissionResolver.java:37-61`); grants são lidos por `company_id` numa janela
(`AclChainBuilder.java:166-192`); o filtro `ROOT_BASELINE` node-local continua no fold
(`NodePermissionResolver.java:104-107`) — logo o baseline da raiz **não** passa a valer para o alvo
deletado por via de ancestral. Nenhuma dessas quatro decisões ganha variante.

**Muda** (e é o que o adendo declara): para o par *(sujeito, alvo deletado)* a decisão passa de
**negada por `404` do snapshot** para **a mesma que valeria se o documento estivesse vivo agora** — o que
é exatamente o que `ADR.md:223` pede ("READ (L2) no documento alvo") e o que `(i)` não entregava
(`ADENO:47-56`). A tabela de `ADENO:49-52` confere com `NodePermissionResolver.java:49-55` +
`AclChainBuilder.java:102`: o fold **sempre** avalia o nó-alvo e o builder **sempre** o prepende, então
"ignorar os grants do alvo" não é expressável hoje — a premissa de `(i)` está correta.

**A decisão está correta; as ressalvas — todas de texto, medição ou manutenção — estão em §A.3–§A.9.**

## A.3 — item 1: qual invariante impede divergência (e o que não impede)

Impedem, **estruturalmente**:

1. o flag de herança é lido **dentro** do gate — a proibição 5 (`ADENO:250-251`) fecha o caminho
   "flag vindo do chamador", que permitiria `inherit=true` para acrescentar ancestrais por parâmetro;
2. `AclChainBuilder` é `final` e o fold é `static`: os dois pontos onde "quem ganha" é decidido não têm
   porta alternativa;
3. `AclGate` tem **1** implementação (medido), então não há variante concorrente do port.

**Não** impedem: as guardas `AclGateImpl.java:146-178` e o mapa de `catch` `:62-72`/`:194-203` vão ser
**copiados** para o método novo. Nada — nem teste — impede que `load` receba amanhã uma guarda que a
variante não receba (ex.: `requireActiveMembership`, que hoje só existe em `require` `:85` e
`resolvePage` `:104`, **não** em `load` `:59-66`). A variante herda a **ausência** dessa guarda — o que é
igual a `load` (portanto correto para este adendo), mas torna a duplicação um risco de manutenção real.

**Recomendação para o `coder` (não bloqueante):** `load` e `loadIncludingDeletedTarget` delegarem a um
`private EffectivePermission resolve(NodeSubject, ResourceType, UUID, List<PathNode>, BooleanSupplier)`.
Com isso a invariante vira estrutural e o diff entre os dois caminhos passa a ser **um** supplier — não
duas cópias de 15 linhas.

## A.4 — item 2: `default` que lança, `mock` que não lança

`UnsupportedOperationException` é `RuntimeException`; o `catch (Exception)` de
`AclGateImpl.java:199-201` a converte em `503` neutro (`:190-192`). **Não há caminho para `500`** no
desenho prescrito (`ADENO:110-114`; `SPEC.md:446`, `:1010`).

Duas ressalvas medidas:

1. **Mockito não executa `default`.** Um mock de `NodeInheritanceReader` devolve `false` (default de
   `boolean`) em vez de lançar. Fail-closed (⇒ `406`, nunca `201`), mas **falha o objetivo da prova**:
   o caso `(d)` de `MetadataLookupUnavailableIT` (`SPEC.md:1010`) precisa de um leitor **real/anônimo**
   que não sobrescreva o método; com mock, o `503` nunca nasce e o teste passa vácuo.
2. **No caminho de alvo único não existe checagem de flag ausente.** O `batch` rejeita flag faltante
   (`AclChainBuilder.java:145-148`), mas `chain(..., BooleanSupplier)` só chama
   `inheritFlag.getAsBoolean()` (`:89`) — um `boolean` não tem "ausente". Logo o **único** guarda contra
   "unknown ⇒ herda" é o `404` da impl (`ADENO:123-125` → `AclContextAssembler.java:97-99`). É carga
   estrutural, não decoração: uma impl futura que devolvesse `true` para id desconhecido abriria
   herança para um alvo que ninguém provou existir. O texto do adendo está correto; a prova de unidade
   de `DocumentNodeInheritanceReaderTest` (`SPEC.md:996`) é o que impede essa regressão.

## A.5 — item 4: o `503` de cadeia e o timing — o que é refutado e o que fica

**Refutado (por estrutura, não por prosa):** as três origens do `503` de "inconsistência de cadeia"
(`ADENO:138`) são **inalcançáveis** hoje, e não por causa do adendo:
`documents.parent_folder_id` é `NOT NULL` (`V20260910006:37`), a FK é `ON DELETE RESTRICT`
(`V20260910006:31-32`) e `folders.parent_id` também é `ON DELETE RESTRICT` (`V20260910005:14`). Uma
pasta com documento (vivo **ou** soft-deleted) **não pode** ser apagada — a tentativa estoura a FK.
Consequência: o `503` "alvo deletado + pasta órfã" **não** é um terceiro status observável; é fail-closed
de corrupção fora-de-banda. O adendo acerta em tratá-lo como `503`, mas **não cita** a FK que sustenta a
afirmação — quem mudar aquela FK (onda de retenção, limpeza de tenant) reabre a discussão sem aviso.
→ **Registrar a FK como dependência nomeada do `503` de cadeia.**

**Fica (declarado, aceito, não novo em espécie):** o alvo soft-deleted **sem READ** passa a custar
~6 statements em vez de 1 (inexistente) / ~2 (deletado sob o desenho pré-adendo, que morria em
`documentChain`). Isso **não** é causa nova: é o `S-5`/`R-10` (`SPEC.md:480-484`) alcançando população
nova. O ganho é real: o `404` determinístico (`N-3`) **desaparece** — status passa a ser uniforme.
→ **Registrar no `S-5` que o soft-deleted entra na população do oráculo de latência**; senão a primeira
medição de `RNF-MR-01(c)` "descobre" uma assimetria que ninguém declarou.

**7º motivo: não.** O enum continua com 7 literais (`SPEC.md:505-507`) e o corpo do `406` continua um só.

## A.6 — item 5: revogação × deleção, e o encadeamento com a onda 2

Confirmado por `grep` (não por prosa): `node_grant` **não** tem FK para `documents` — `resource_id` é
polimórfico e o comentário da migration diz que a existência é validada pelo chamador
(`V20260912001:2-4`, `:9`). `DocumentServiceImpl.delete` (`:311-327`) grava `deletedAt` e **não** toca
`node_grant`. **É seguro**: grant de recurso inexistente é inerte (o fold só o consulta pelo `id` do nó —
`NodePermissionResolver.java:50`, `:111-113`), e a leitura de conteúdo/gestão de grant continua `404`
porque `AclGate.load` está intocado (`ADENO:208`; consumidor real `NodeGrantServiceImpl.java:169`).

**Risco de encadeamento (registrado, não refutável hoje):** o mecanismo só revive linha **soft**-deleted
— com `company_id`, hard delete ⇒ passo 1 vazio ⇒ `406`. Logo a onda 2 **não** ganha caminho novo por
aqui. O risco é o inverso: **se** `prd-retencao-lgpd` implementar erasure como *soft delete*, "deletado"
deixa de significar "não referenciável" (título, `node_grant` e `metadata_json` seguem no banco). O
adendo declara isso (`ADENO:76-78`), mas o PRD da onda 2 **não existe** neste repo
(`ls .spec/prd` ⇒ `atlas-ecm-beta`, `prd-habilitacao-acl-l1`, `prd-metadados-ricos`) ⇒ **registro para a
abertura daquela onda**, com uma pergunta obrigatória: *erasure é soft ou hard delete?* Segundo efeito a
levar para lá: hard delete + `metadata_json` histórico ⇒ se o payload de uma nova versão reenviar o
metadata histórico, a revalidação do valor cai em `LOOKUP_NOT_FOUND` (`ADR.md:220-221` — validação "nos 3
pontos de F8", precedência em `SPEC.md:510-512`) e a versão nova é recusada — landmine **funcional**,
não de segurança.

## A.7 — item 8: a remissão é honesta? (sim, com duas imprecisões de fato)

(a) **A emenda já está aplicada.** `ADR.md:236-240` contém a remissão, no mesmo commit do adendo
(`git log -- ADR.md` ⇒ `e00fb7e docs(adr): ADENDO-03 autoriza leitura de alvo soft-deleted no lookup`),
enquanto `ADENO:229-230` diz "**não** aplicada" e `:236-237` diz "enquanto a emenda não for aplicada,
este adendo é `proposed`" — contra o header `accepted` (`:3`). Contradição **interna do artefato**;
corrigir a prosa (§7 do adendo), porque hoje o leitor não sabe se o ADR está congelado ou emendado.

(b) **"A política não muda" é verdadeiro para *quem lê*, incompleto para *o que muda*.** O gate, o
builder, o fold e a matriz de `503` são os mesmos (verificado em §A.2). O que muda é o **conjunto
avaliado**: `ADENO:72-73` diz "o conjunto de avaliados é exatamente o de antes da deleção" — **falso**
quando um grant é criado na **pasta-pai depois** da deleção (grant novo em nó vivo; a gestão de grant no
documento deletado continua `404`). O invariante verdadeiro é: *"a avaliação é a mesma que valeria se o
documento estivesse vivo agora"*. Não é escalada — é a mesma semântica do vivo —, mas o argumento usado
para justificar a decisão precisa dessa correção. O adendo **não esconde** a mudança
(`:70-78`, `:256-264`); a remissão do ADR é honesta e aponta para cá. **Veredito: honesta, com as duas
correções acima.**

## A.8 — item 6: a origem que falta na matriz

`ADENO:132-143` fecha O1..O5 + inconsistência + `404` residual. **Falta** a leitura do **passo 1**
(`findByIdAndCompanyIncludingDeleted`): o bloco congelado envolve **só** "passos 3 e 4"
(`SPEC.md:452-460`). Falha de banco ali não é `BaseException`, não está no `try`, e cai em
`@ExceptionHandler(Exception.class)` ⇒ `500` (`GlobalExceptionHandler.java:312-319`), não no `503` neutro
que `ADENO:142-143` promete ("qualquer dúvida do servidor ⇒ `503`"). **Não** vaza dado, **não** é
induzível por alvo (é falha global) e **não** cria oráculo ⇒ **não bloqueante**; mas a matriz está
incompleta. Correção de uma linha: incluir o passo 1 no mesmo bloco, ou declarar `500` como resposta
aceita para falha de infra da leitura do alvo.

## A.9 — erro de **contagem** que precisa ser corrigido antes do PLAN

`ADENO:262` (risco 3) diz "*duas* leituras do mesmo documento por alvo (passo 1 + flag no gate)", e
`SPEC.md:904` fala em "nenhuma das **duas** leituras do alvo". O desenho congelado custa **três**:

1. passo 1 — `findByIdAndCompanyIncludingDeleted` (`SPEC.md:396-399`);
2. passo 3 — `documentChainIncludingDeleted` é `documentChain` com a leitura trocada (`ADENO:116-118`),
   e `documentChain` **lê o documento** em `AclContextAssembler.java:77-78`;
3. passo 4 — o gate relê a linha para o flag (`AclGateImpl.java:194-196` → `ADENO:123-125`).

Não é possível baixar para 2 sem mover a decisão de ACL para fora do gate — que é a proibição 5
(`ADENO:250-251`) —, logo o custo é o preço certo; o **número declarado** é que está errado, e ele
alimenta `RNF-MR-01(c)`/`DELTA_WITH_ONE_LOOKUP`, que são **medidos**. Corrigir `ADENO:262` e `SPEC.md:904`
de "duas" para "três", e registrar que a 3ª é deliberada (flag dentro do gate).

## A.10 — Checklist dos 14 itens, recontado **só no escopo do ADENDO**

| # | Item | Veredito (escopo ADENDO) | Evidência | Residual |
|---|---|---|---|---|
| 1 | Autorização server-side por endpoint | **pass** | Nenhuma rota nova; `AclGate.java:14-28` inalterado; o port novo não é HTTP e tem chamador único por contrato (`ADENO:253-254`) | O conjunto de chamadores é fechado por **prosa**, não por compilação — não há checagem que impeça um 2º chamador |
| 2 | Isolamento multi-tenant + anti-oracle | **partial** | Tenant correto em todas as leituras (§A.1/#3); `406` uniforme mantido; `N-3` (404) **fechado** | Herdados: EX-01 🟠 + FK de lookup global (Q-04); `S-5` passa a cobrir soft-deleted sem declaração (§A.5) |
| 3 | Validação de entrada | **pass** | Nenhuma entrada nova; `UUID` já tipado na porta (`SPEC.md:389-390`) | — |
| 4 | Consultas parametrizadas | **pass** | Método novo prescrito como JPQL com bind (`SPEC.md:396-399`); o adendo **proíbe** `AbstractRepository.findByIdIncludingDeleted` (nativo, sem `company_id`, `AbstractRepository.java:209-220`) — controle real contra vazamento de tenant (`ADENO:126-128`) | — |
| 5 | Hash de senha + política | **pass** | não afetado | — |
| 6 | Ciclo de vida do token | **pass** | não afetado | `load` não checa membership ativa (`:59-66` vs `:85`/`:104`) — herdado, **não** introduzido aqui |
| 7 | TLS/HSTS | **not verifiable** | não existe perfil de produção neste repo | — |
| 8 | Headers | **pass** | não afetado (mesmo `@RestControllerAdvice`) | — |
| 9 | Frontend sem HTML não sanitizado | **pass** | não afetado | — |
| 10 | Segredos fora de código/log/URL/resposta | **pass** | Os `catch` novos reusam log sem valor (`AclGateImpl.java:70`, `:200`) e o `503` neutro (`:190-192`) | — |
| 11 | Volume: rate limiting e quota | **partial** | Rate limit antes da validação (`DocumentServiceImpl.java:167`); sem amplificação **nova** por alvo (vivo já custava o mesmo) | (a) custo declarado errado: **3** leituras, não 2 (§A.9); (b) sem teto de elementos por `multi` (Q-05, herdado) |
| 12 | Dependências auditadas | **not verifiable** | nenhuma dependência nova (métodos em módulos existentes); sem plugin OWASP (D-15) | — |
| 13 | Actuator/Swagger | **pass** | não afetado | — |
| 14 | Mobile MASVS 2.x | **N/A** | sem cliente mobile neste repositório | — |

**Contagem (escopo ADENDO): 14/14 contados · `pass` = 9 (1, 3, 4, 5, 6, 8, 9, 10, 13) · `partial` = 2
(2, 11) · `not verifiable` = 2 (7, 12) · `N/A` = 1 (14).** Igual à rodada 3 em **número**, por motivos
**diferentes**: o item 2 continua `partial` por dívida herdada (EX-01/Q-04) + o `S-5` ampliado, e o item
11 por um **erro de contagem introduzido por este adendo** (§A.9), não pelo furo de regex do ciclo.

## A.11 — Veredito e condições de acompanhamento

**Nenhuma falha bloqueante** no caminho novo: não há expansão de privilégio (o modo (ii) é
**extensionalmente** igual a `load` sobre a mesma linha; `ADENO:49-52` confere com o código), não há
leitura cross-tenant, não há `403`, não há 7º motivo, e o `default` que lança **não** vira `500` no
desenho prescrito. O adendo **fecha** o `N1` sem mover a fronteira de quem lê o quê.

**Ressalvas nomeadas** (nenhuma exige mudar a decisão; todas exigem mudar **texto/medição** antes do
`verify`):

1. **`ADENO:262` / `SPEC.md:904`** — "duas leituras do alvo" ⇒ são **três** (§A.9). Afeta
   `RNF-MR-01(c)`, que é medido.
2. **`ADENO:229-237`** — diz que a emenda do ADR **não** foi aplicada; ela está (`ADR.md:236-240`,
   commit `e00fb7e`). Corrigir, senão o adendo se declara `proposed` estando `accepted`.
3. **`ADENO:72-73`** — "conjunto de avaliados exatamente o de antes da deleção" ⇒ o invariante correto é
   "igual ao que valeria se o documento estivesse **vivo agora**" (grant novo em pasta-pai após a
   deleção; §A.7b).
4. **`ADENO:132-143` / `SPEC.md:452-460`** — matriz sem a origem **O0** (falha de leitura do passo 1 ⇒
   `500`, não `503`).
5. **`ADENO:138`** — o `503` de cadeia é seguro **porque** `fk_documents_parent_folder` é
   `ON DELETE RESTRICT` (`V20260910006:31-32`); citar a FK como dependência e levá-la ao handoff da onda
   2 (`prd-retencao-lgpd`, que **não existe** ainda — §A.6).
6. **`coder`** — `load` e `loadIncludingDeletedTarget` devem compartilhar um `private resolve(…,
   BooleanSupplier)`; sem isso, a única invariante contra divergência de guardas é disciplina (§A.3).

**Parecer final: `APROVADO COM RESSALVA`** — ressalva principal: o caminho novo é correto e
fail-closed, mas o **custo declarado** (2 leituras) e o **estado da emenda** (§7) estão factualmente
errados, e a matriz de `503` omite a origem do passo 1; nada disso concede acesso, e nenhum item exige
redesenho antes do PLAN.
