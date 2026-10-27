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
