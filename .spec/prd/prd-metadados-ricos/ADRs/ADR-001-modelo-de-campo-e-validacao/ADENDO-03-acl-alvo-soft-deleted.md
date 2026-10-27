# ADENDO 03 — autorização de leitura para alvo soft-deleted no lookup (ADR-001)

> **Status**: `accepted` — decisão do owner em 2026-10-27 ("implementar: avaliar ACL sem ler o alvo") — decisão do owner em **2026-10-27** ("implementar: avaliar READ sem passar o
> alvo pela leitura que filtra `deleted_at`"), no fechamento do bloqueador `N1` da SPEC
> `.spec/backend/metadata-rich-fields/SPEC.md`.
> **Natureza**: adendo **sem reescrita** do corpo do ADR-001. Este arquivo é a fonte única do caminho de
> autorização de alvo deletado; a remissão em §3.4 do ADR-001 é a emenda **proposta** em §7 — enquanto ela
> não for aplicada, o corpo do ADR-001 **não** cita este adendo.
> **Não** altera `RF-MR-03` no que ele já dizia (alvo soft-deleted ⇒ aceito): **torna o RF alcançável**.

---

## 1. O conflito — três textos verdadeiros e incompatíveis

| Lado | Texto | Consequência |
|---|---|---|
| **ADR-001 §3.4** (`ADR.md:224-225`) | "`deleted_at` não participa do predicado: alvo soft-deleted continua referência válida (histórico)" | exige aceitar |
| **ADR-001 §8, sub-item (c)** (`ADR.md:441`) | "alvo soft-deleted ⇒ **aceito**" | exige aceitar |
| **Código (caminho de hoje)** | `AclGate.load` (`AclGateImpl.java:63-64`) resolve o flag de herança do **alvo** por `targetInherits` (`:194-196`) → `DocumentNodeInheritanceReader.inheritPermissions` (`:52-53`) → `AclContextAssembler.documentInherit` (`:96-100`), que lê por **`findActiveByIdAndCompany`** (`:97`, filtro `deletedAt IS NULL` em `DocumentRepository.java:21`) e lança `TenantResourceNotFoundException` (`404`) em `:99` | alvo deletado ⇒ `404` ⇒ a SPEC converte em `false` ⇒ **`406 LOOKUP_NOT_FOUND` para todo alvo deletado** |

Nenhum dos três está errado isoladamente — e é por isso que o `N1` **não** se resolve corrigindo a
fórmula da cadeia: ela já está correta (`[PathNode(pasta)] + folderChain(pasta.id)` reproduz
`AclContextAssembler.java:84-86`). O que falta é **de onde vem o flag de herança e os grants do alvo**.

**Dois pontos leem o alvo, não um.** `documentChain` (`:76-78`) e `AclGate.load` (`:63-64` → `:194-196`
→ `:97`). Corrigir só o primeiro deixa o `404` vivo; o `201` de `RF-MR-03` continua inalcançável.

---

## 2. Decisão — semântica **(ii)**: cadeia + grants node-local do alvo, lidos incluindo a linha deletada

### 2.1 O que foi escolhido

A avaliação de READ do alvo **é a mesma** da leitura de documento (`ADR.md:235`), com **uma única**
diferença: a linha do alvo é lida **sem** o predicado `deleted_at IS NULL`. Cadeia, ordem, parada por
`inherit_permissions = FALSE`, fold e desempate ficam intactos (`AclChainBuilder.java:100-118`;
`NodePermissionResolver.java:49-60`).

### 2.2 Por que (ii) e não (i)

**(i), para ser mecanicamente expressável sem um fold novo, só pode significar "avaliar READ no nó da
pasta-pai"** (`AclGate.load(subject, FOLDER, parentFolderId, folderChain(parentFolderId))`): o fold de
`NodePermissionResolver` sempre avalia os grants do nó-alvo (`NodePermissionResolver.java:49-55`), e o
builder **sempre** prepende o alvo (`AclChainBuilder.java:102`) — "ignorar os grants do alvo" não é uma
operação que exista hoje. É essa a leitura comparada abaixo.

| | (i) somente pela cadeia | (ii) cadeia + grants do alvo (escolhida) |
|---|---|---|
| Documento **herdando** (default `inherit_permissions = true`) com READ node-local no alvo | nega referência legítima — **defeito funcional**, o mesmo do `N1` por outra porta | aceita; idêntico ao que o ator podia antes da deleção |
| Documento **fechado** (`inherit_permissions = false`) | **expansão de privilégio**: o grant do pai é avaliado numa cadeia que aquele nó nunca teve — quem nunca pôde ler o documento passa a referenciá-lo | nega (só o grant explícito no alvo entra) |
| (i) com leitura do flag para evitar a expansão | passa a **negar todo** alvo fechado — deleção apaga a referência de quem tinha grant direto | não nega ninguém que não tivesse READ antes |
| Contradição com `ADR.md:223` ("o ator tem READ (L2) **no documento alvo**") | **contradiz**: avalia o pai, não o alvo | cumpre |

(i) erra nas **duas** direções (estreita demais no caso herdado, larga demais no caso fechado) e só evita
a segunda se degradar para (ii) pela metade. (ii) é a única que preserva a frase do ADR e não move a
fronteira de quem lê o quê.

### 2.3 Por que o mecanismo é possível (e barato)

- A linha do documento **continua existindo** com o flag: a deleção é soft (`DocumentServiceImpl.java:320`,
  `setDeletedAt`), e a coluna é `deleted_at TIMESTAMPTZ NULL` (`V20260910003:34`).
- Os grants **sobrevivem** à deleção: `node_grant.resource_id` é polimórfico e **sem FK**
  (`V20260912001:1-4`, `:9`) — o comentário da migration diz explicitamente que a existência do alvo é
  validada pelo chamador, não pelo banco. `DocumentServiceImpl.delete` não toca `node_grant`.
- Pastas **não** têm soft-delete (`V20260910005:11-25`, sem `deleted_at`) ⇒ para `FOLDER` a variante é a
  mesma leitura de hoje.

### 2.4 Efeito de segurança declarado

**Quem tinha grant direto no documento deletado continua referenciável — e isso é desejado.** O ator
podia ler o documento antes da deleção; a deleção não revoga grant (nunca revogou) e o ADR trata a
referência como histórica. Nenhuma parte **nova** ganha conhecimento — mas o invariante correto **não** é
"o conjunto é o de antes da deleção": é **"o conjunto é o que valeria se o documento estivesse vivo
agora"**. A diferença importa: um grant concedido **na pasta-pai depois** da deleção passa a valer para o
alvo deletado (comportamento correto e desejado, mas diferente da frase anterior). E o documento **não**
passa a ser legível: nenhuma rota serve conteúdo de documento deletado (`DocumentServiceImpl` carrega
ativo antes de qualquer ACL). **Correção de 2026-10-27** (apontada pela revisão de segurança).

**O que a deleção passa a significar:** ela remove o documento da navegação/leitura, **não** invalida
referências já gravadas nem revoga grants. Quem quiser cortar a referência remove o grant; deletar não é
revogação (declarado, não inferido).

**Risco residual (declarado):** o `201` confirma, para quem já tem READ no alvo, que aquele UUID é daquele
tipo e daquele tenant. É o mesmo oráculo que existe para documento **vivo** — não é uma quarta causa de
oráculo; é a causa "existe e eu leio" aplicada a uma linha que o ator já podia ler.

---

## 3. Interface congelada (3 elementos, todos aditivos)

| # | Elemento | Módulo | Assinatura |
|---|---|---|---|
| **1** | `AclGate.loadIncludingDeletedTarget` | `access-control/api` (impl `AclGateImpl`, `access-control/impl`) | `EffectivePermission loadIncludingDeletedTarget(NodeSubject subject, ResourceType type, UUID resourceId, List<PathNode> ancestors);` |
| **2** | `NodeInheritanceReader.inheritPermissionsIncludingDeleted` | `access-control/api` (impl `DocumentNodeInheritanceReader`, `document/impl`) | `boolean inheritPermissionsIncludingDeleted(UUID companyId, ResourceType type, UUID resourceId);` — **`default` que lança** |
| **3** | `AclContextAssembler.documentChainIncludingDeleted` | `document/impl` | `List<PathNode> documentChainIncludingDeleted(UUID documentId, UUID companyId);` |

**Chamador único:** `DocumentLookupResolver` (`document/impl`, impl da porta já congelada
`metadata/api` · `MetadataLookupResolver`). Ordem vinculante:

```java
List<PathNode> chain = aclContextAssembler.documentChainIncludingDeleted(targetId, companyId); // (3)
EffectivePermission p = aclGate.loadIncludingDeletedTarget(subject, ResourceType.DOCUMENT, targetId, chain); // (1)(2)
boolean canReference = p != null && p.level() != null && p.level().isAtLeast(PermissionLevel.READ);
```

### 3.1 Contratos exatos

1. **`loadIncludingDeletedTarget` é `load` com um único supplier trocado.** Mesmo
   `@Transactional(SUPPORTS, readOnly = true)`, mesmos `requireEnforcementAvailable`/`requireTenantScope`/
   `requireTarget` (`AclGateImpl.java:146-178`), mesmo `AclChainBuilder.assemble`, mesmo
   `NodePermissionResolver.resolve`, mesmo mapa de `503`. A diferença é `targetInherits` chamar (2).
   **Não** existe variante de `require(...)`: o lookup nunca quer `403`.
2. **`inheritPermissionsIncludingDeleted` é `default` que lança** (`UnsupportedOperationException`).
   **Nunca** delega para `inheritPermissions`: um leitor que não honra a leitura inclusive-deleted cairia
   silenciosamente na leitura filtrada — que é exatamente o defeito que este adendo fecha. `default` (e
   não método abstrato) porque `NodePermissionIT.TestReader` (`:92`) implementa a porta com 3 métodos;
   o `catch (Exception)` de `AclGateImpl.targetInherits` (`:199-201`) transforma o lançamento em `503`.
   **Fail-closed, nunca permissivo.** Para `FOLDER` a impl delega ao método atual (não há soft-delete).
3. **`documentChainIncludingDeleted` é `documentChain` (`AclContextAssembler.java:76-88`) com a leitura
   do documento trocada** por `findByIdAndCompanyIncludingDeleted` (mesmo método já congelado no passo 1
   da SPEC). Mantém, byte por byte: `parentFolderId == null` ⇒ `503` (`:79-81`); pasta-pai ausente ⇒
   `503` (`:82-83`); cadeia `[PathNode(pai.id, pai.depth, pai.isInheritPermissions())] +
   chainFromPath(pai.path, pai.id, companyId)` (`:84-86`). **Não** chama `folderChain` — ele responde
   `404` para pasta ausente (`:72`), e aqui ausência de pasta é **snapshot inconsistente**, não
   "não existe" (§4).
4. **`DocumentNodeInheritanceReader` (impl de 2):** para `DOCUMENT`, `findByIdAndCompanyIncludingDeleted`
   (mesmo `DocumentRepository` method) e `404` se a linha não existir **no tenant** — cross-tenant
   continua indistinguível de inexistente; para os demais tipos, delega a `inheritPermissions`.
5. **Uma leitura, dois consumidores:** o passo 1 (resolver) e a impl de (2) usam o **mesmo** método de
   repositório. `AbstractRepository.findByIdIncludingDeleted` (`:207-220`) **não** serve: é query nativa
   por `id` **sem** `company_id` e vazaria tenant.

---

## 4. Fail-closed — matriz congelada

| Estado | Resposta | Onde nasce |
|---|---|---|
| alvo não existe / outro tenant / tipo divergente / **sem READ** | `406` `LOOKUP_NOT_FOUND`, corpo byte-idêntico | passo 1 (`false`) e passo 4 (`level < READ` ou `null` ⇒ `false`) |
| ACL indisponível: enforcement desligado, `permissionService`/`acl` nulos, snapshot de grupos nulo, cadeia inválida (`path` nulo/ilegível, ancestral fora do snapshot), qualquer `RuntimeException` | **`503` neutro** (`MetadataLookupUnavailableException`, corpo de §3.8 da SPEC) | O1..O3 + O4 (`AclGateImpl.java:146-151`, `:190-192`, `:67-72`, `:199-201`) |
| **inconsistência de cadeia** com o documento já lido: `parentFolderId` nulo, pasta-pai ausente, ancestral ausente | **`503` neutro** — é snapshot inconsistente, **não** negativa | (3), `:79-83` e `chainFromPath` (`:181`) |
| leitor que **não** implementa (2) (`default` que lança) | **`503` neutro** — nunca cai para a leitura filtrada | `targetInherits` `catch (Exception)` |
| `404` de `AclContextAssembler`/`AclGate` que sobreviva ao passo 1 — **estado inalcançável pela API** porque `parent_folder_id` é `NOT NULL` (`V20260910003:37`) e as duas FKs de pasta são `ON DELETE RESTRICT` (`V20260910006:31-32`, `V20260910005:14`); sobra só sujeito sem escopo de tenant | `false` (deny) — **não** relança | bloco único de §3.4.1 da SPEC |

| **O0** — falha de infraestrutura na **leitura do passo 1** (`findByIdAndCompanyIncludingDeleted`), fora do bloco congelado de `§3.4.1` da SPEC | hoje cairia no `catch-all` ⇒ **`500`** (`GlobalExceptionHandler:312-319`), **contra** a regra abaixo | o passo 1 tem de ser **envolvido** pelo mesmo bloco que converte em `503` neutro; sem isso a matriz fica incompleta |

**Regra em uma linha:** negativa ⇒ `406` mascarado; **qualquer dúvida do servidor ⇒ `503` neutro**; nunca
`403`; nunca `404` de recurso; nunca `false` por estado inconsistente.

---

## 5. Provas obrigatórias (vinculantes para o ciclo `metadata-rich-fields`)

### 5.1 Unidade

**`DocumentLookupResolverTest` (novo, `document/impl`):**

1. `ArgumentCaptor<List<PathNode>>` sobre **`AclGate.loadIncludingDeletedTarget`** —
   `ancestors.get(0).id()` = `parentFolderId`; `ancestors.get(0).inheritPermissions()` =
   `pasta.isInheritPermissions()`; `ancestors.get(0).depth()` = `pasta.getDepth()`. **É a asserção que
   falha de forma determinística com a cadeia errada** (`folderChain` puro descarta a pasta-pai —
   `AclContextAssembler.parseAncestorIds` remove o próprio nó, `:236`), sem depender da topologia de grants.
2. `verify(aclContextAssembler).documentChainIncludingDeleted(targetId, companyId)` +
   `verify(aclContextAssembler, never()).documentChain(...)`.
3. `verify(aclGate, never()).load(...)` — o caminho do lookup **não** usa `load`.
4. `level = READ` ⇒ `true`; `level = null` ou `< READ` ⇒ `false` (nunca `503`).
5. `503` de (1) ⇒ `MetadataLookupUnavailableException` (O4).

**`DocumentNodeInheritanceReaderTest` (novo, se ainda não existir):**
`inheritPermissionsIncludingDeleted(DOCUMENT, …)` usa `findByIdAndCompanyIncludingDeleted` e **nunca**
`findActiveByIdAndCompany`; linha ausente ⇒ `404`; tipo `FOLDER` ⇒ delega a `inheritPermissions`.

### 5.2 Integração — `MetadataFieldTypeIT`, bloco `(c3)` reescrito

**Atores e topologia (todos obrigatórios; faltar um invalida a prova):**

- **Ator = segundo membro ativo** da empresa (`AbstractIT` já oferece `FIXTURE_MEMBER_USER`/
  `FIXTURE_MEMBER_MEMBERSHIP` e `bearerForCompany(...)`). **Não** o criador do documento — ele recebe
  `MANAGE` node-local no próprio documento (`DocumentServiceImpl.java:513-514`) e o nó-alvo é sempre
  prependado (`AclChainBuilder.java:102`) ⇒ `201` com **qualquer** cadeia.
- **Não** `COMPANY_ADMIN` — o seeder lhe dá nível **4** na raiz (`RootGrantSeederImpl.java:167-187`,
  origem `ROOT_SEEDER`, que propaga) e a raiz está nas **duas** cadeias ⇒ `201` com qualquer cadeia.
- **Grant:** `READ` (`COMPANY_USER`) para o membro **só na pasta-pai imediata** do alvo. **Nada** para ele
  no documento, na raiz ou em qualquer outro ancestral. O baseline `EVERYONE` da raiz é **node-local**
  (`NodePermissionResolver.java:104-107`; seed em `RootGrantSeederImpl.java:154-165`) e não mascara.
- O membro **sobe o documento que referencia** numa pasta onde tem `WRITE` (a avaliação é do **alvo**, não
  da pasta de destino).

**Casos:**

| # | Caso | Esperado |
|---|---|---|
| c3-i | alvo **vivo**, membro com READ só na pasta-pai ⇒ upload referenciando | **`201`** |
| c3-ii | alvo **soft-deleted** (`DELETE` do documento; `deleted_at` gravado), mesmo ator | **`201`** — o caso que hoje responde `406` |
| c3-iii | **controle negativo:** grant do membro movido da pasta-pai para a **pasta irmã** (mesma profundidade, fora da cadeia) ⇒ mesmo upload | **`406`** `code=METADATA_INVALID` + `motivo=LOOKUP_NOT_FOUND`, corpo **byte-idêntico** ao de UUID inexistente |
| c3-iv | alvo deletado **e sem READ** (controle do c3-ii) | **`406`** — prova que a aceitação vem do READ, não da deleção |

c3-ii sem c3-iii passa com a cadeia errada; c3-iii sem c3-ii passa sem o caminho novo. **Os dois são
obrigatórios.**

### 5.3 `MetadataLookupUnavailableIT` — correção obrigatória

O spy de `503` passa a ser sobre **`loadIncludingDeletedTarget`**, não sobre `load`. Espiar `load`
tornaria o caso **vácuo**: o caminho do lookup não chama mais `load`, o spy nunca é atingido e o `201`
passaria sem exercitar nada. Controle "mesmo payload sem lookup ⇒ `201`" mantido.

---

## 6. O que **não** muda

| Elemento | Estado |
|---|---|
| `AclGate.load` / `require` / `resolvePage` / `filter` (`AclGate.java:16-28`) | **intocados**, assinatura e semântica. `load` continua respondendo `404` para `DOCUMENT` soft-deleted via `targetInherits` — mudar isso alteraria **todas** as rotas de documento e a gestão de grants (`NodeGrantServiceImpl.java:169`) |
| `AclContextAssembler.documentChain` / `folderChain` | intocados; `documentChain` continua sendo o caminho de leitura de documento vivo (`DocumentServiceImpl.java:719-725`) |
| `NodeInheritanceReader.inheritPermissions` (leitura filtrada) | intocado; segue sendo o caminho de todo chamador que não é o lookup |
| `NodePermissionResolver`, `AclChainBuilder` | intocados (nenhum caminho de autorização novo, nenhum fold novo) |
| `DocumentTypeValidator.validate(...)` | **único** ponto de validação preservado; nenhum quinto ponto nasce |
| `@HasPermission`, catálogo L1, papéis, `MetadataLookupResolver.canReference(...)` | intocados |
| As outras 3 causas de `LOOKUP_NOT_FOUND` e o `503` de §3.8 | intocados |
| DDL / migrations | **nenhuma**: nada neste adendo cria coluna, índice ou FK |

---

## 7. Contradição residual com o ADR-001 (declarada, não silenciada)

`ADR.md:235-236` diz: "Mecanismo: o mesmo L2 já usado na leitura de documento (**nenhum caminho de
autorização novo**); sem READ ⇒ `false`, sem exceção."

**Leitura estrita:** existe **um método novo** (`loadIncludingDeletedTarget`, elemento 1). O *policy* não
muda — mesmo gate, mesmo `AclChainBuilder`, mesmo `NodePermissionResolver`, mesma matriz de falha —, mas a
frase "nenhum caminho de autorização novo" **não previu** uma entrada adicional no port. Declaro a
divergência em vez de lê-la como compatível.

**Emenda mínima proposta — APLICADA em 2026-10-27 (commit `e00fb7e`), na forma de remissão, sem reescrever o corpo congelado:** acrescentar ao fim de
`ADR.md:236` a remissão

> "(para alvo **soft-deleted**, a variante aditiva `AclGate.loadIncludingDeletedTarget` é o caminho: ver
> [ADENDO-03](ADENDO-03-acl-alvo-soft-deleted.md); o policy é o mesmo, só o filtro `deleted_at` do alvo
> sai)."

A remissão **foi aplicada** (`ADR.md:236-240`), e é por isso que este adendo está `accepted` com a decisão
do owner de 2026-10-27. **Correção de 2026-10-27:** a versão anterior desta seção dizia "não aplicada" e
"`proposed`" — ficou desatualizada no mesmo dia em que a remissão entrou. Nenhum código nasce antes do
portão humano.

---

## 8. Consequências

### 8.1 Proibido a partir deste adendo

1. Chamar `AclGate.load` no caminho de lookup (é o `404` do `N1`).
2. Chamar `DocumentNodeInheritanceReader.inheritPermissions` para o **alvo** no caminho de lookup.
3. Chamar `AclContextAssembler.documentChain` no caminho de lookup (filtra `deleted_at`, `:77`).
4. Implementar `inheritPermissionsIncludingDeleted` **delegando** ao método filtrado (o `default` existe
   para lançar, não para tolerar).
5. Receber o flag de herança **do chamador** (`load(..., boolean targetInherits)`): moveria uma decisão de
   ACL para fora do gate e permitiria expansão por parâmetro (`inherit=true` acrescenta ancestrais).
6. Usar `AclGate.require(...)` no lookup (`403`/`404` institucional — `INV-F4`).
7. Chamar `loadIncludingDeletedTarget` de qualquer outro ponto: a lista de chamadores é **fechada** em
   `DocumentLookupResolver`.

### 8.2 Risco residual declarado

| # | Risco | Estado |
|---|---|---|
| 1 | Grant sobrevive à deleção: documento deletado continua referenciável por quem tinha READ | **desejado** (§2.4); cortar exige remover o grant, não deletar |
| 2 | **+1 `SELECT`** por alvo distinto (o gate relê a linha do alvo para o flag) | custo aceito; a alternativa (flag vindo do chamador) é a proibição 5 |
| 3 | **Três** leituras do mesmo documento por alvo — não duas: passo 1, `AclContextAssembler:77` (dentro de `documentChainIncludingDeleted`) e a flag em `AclGateImpl:194-196`. **Correção de 2026-10-27** (a revisão de segurança mediu 3) | aceito e **medido** no `DELTA_WITH_ONE_LOOKUP` (`RNF-MR-01c`) — o baseline tem de contar **3**, não 2 |
| 4 | O `201` confirma existência/tipo para quem já tem READ | oráculo **pré-existente** do documento vivo; nenhuma causa nova |
| 5 | **`DRAFT` não é considerado**: o lookup usa L2 puro e **não** aplica a regra de visibilidade de rascunho (`DocumentServiceImpl.java:517-530`, `:580`), que é do caminho de leitura | **pré-existente ao `N1` e igual para documento vivo** (RF-MR-03 congelou "READ (L2)"); declarado, não corrigido aqui — corrigir é mudança de contrato do RF |

---

## 9. Proveniência

- Achado: `REVIEW-SPEC.md` §críticos **N1** (rodadas 2 e 3 — "o `N1` não está fechado": item 4b da
  rodada 3).
- Portão humano: **2026-10-27** — owner decidiu **implementar** (avaliar READ sem passar o alvo pela
  leitura que filtra `deleted_at`), e não adiar o RF.
- Fatos de código conferidos em **2026-10-27** por leitura integral dos arquivos citados (nenhuma linha
  citada aqui veio de saída truncada).


## 8. Nota de implementação (não vinculante ao contrato, mas pedida pela revisão de segurança)

`load` e `loadIncludingDeletedTarget` **não devem duplicar** as guardas de tenant (`AclGateImpl:146-178`)
nem o `try/catch` que converte falha em `503` (`:62-72`, `:190-192`). A forma recomendada é um único
`private EffectivePermission resolve(NodeSubject, ResourceType, UUID, List<PathNode>, BooleanSupplier)` com
a diferença reduzida ao `BooleanSupplier` da flag de herança — cópia das guardas é onde os dois caminhos
divergem com o tempo. É recomendação de implementação; o contrato não depende dela.
