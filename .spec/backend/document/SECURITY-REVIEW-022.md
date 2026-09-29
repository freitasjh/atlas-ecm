# SECURITY-REVIEW-022 — Parecer de Segurança sobre a exceção de readiness por owner (Q-1=(a))

**Data**: 2026-09-28 · **Parecerista**: `security-engineer` · **Escopo**: validação da decisão Q-1
(= C-1) da SPEC-022 e dos ramos aditivos INV-03 / INV-10 / M-05 / M-06, mais a suficiência de
Q-4 (`shareable=false` permanente), Q-6 (tela de 503) e dos `[A CONFIRMAR]` de §9.

**Fontes lidas**: `ADR-022-ocultar-raiz-e-meus-documentos.md` (738 linhas), `SPEC-022-...md`
(497 linhas), e o código real de `document/impl`, `access-control/{api,impl}`, `security/impl` e
`commons/impl`. Cada afirmação abaixo com `arquivo:linha` foi lida no código; o que não pôde ser
confirmado está marcado `[A CONFIRMAR]`.

**Veredito**: 🔴 **BLOQUEADO** — por 2 achados que quebram INV-02/D6 e que a SPEC não cobre
(seção 3). R-1, isoladamente, é aceitável (seção 4). A liberação exige as 9 condições objetivas
da seção 10 e as 12 ITs adicionais da seção 11.

---

## 1. Resumo executivo

| # | Achado | Severidade | Bloqueia? |
|---|--------|-----------|-----------|
| **B-1** | `PUT /internal/folders/{id}/inheritance` com `inherit=true` deixa o dono **abrir a própria área pessoal** ao tenant; D6/INV-02 caem em uma chamada | **Crítica** | **Sim** |
| **B-2** | `POST /internal/folders/{id}/move` da própria área pessoal executa `resetSubtreeGrants` → apaga o `MANAGE` do dono e põe `inherit_permissions = TRUE`; INV-02 cai e o dono perde o acesso | **Alta** | **Sim** |
| **C-1** | RF-08 define a exceção por **existência da linha**, enquanto a raiz exige `level = 4` + sujeito `ACTIVE` + não-`EVERYONE`. Assimetria de força cria o elo mais fraco | **Alta** | Sim (condição) |
| **C-2** | M-06 quebra o contrato documentado da porta `RootAccessStateReader` ("**without authorizing the current reader**") | **Média** | Sim (condição) |
| **C-3** | RF-08 não declara que as outras duas pré-condições de `requireReadableRoot` (raiz existe, raiz fechada) continuam duras | **Média** | Sim (condição) |
| **C-4** | Nenhuma restrição de banco amarra `owner_company_user_id` a `parent_id` = raiz do mesmo tenant; e o `chk_root_parent` **não** proíbe `CUSTOM` com `parent_id IS NULL` (P-3 do ADR está tecnicamente errado) | **Média** | Sim (condição) |
| **C-5** | A coluna `shareable` **não existe** no schema e **não está em nenhuma linha de M-12**, embora RF-05/INV-04 dependam dela | **Média** | Sim (condição) |
| **C-6** | A mensagem de 503 concatena motivo interno no texto visível (`FolderServiceImpl:594`); RF-09 exige código por campo — M-19 existe, mas o texto precisa sair do corpo | **Baixa** | Não (condição) |
| **R-1** | Exceção de readiness por owner | **Média** | **Não** — aceitável com condições |

---

## 2. Pergunta 1 — A exceção por owner, como descrita, é segura?

**Resposta: a *semântica pretendida* é segura; a *redação* da SPEC não a torna segura sozinha.**

O que sustenta a decisão, e que verifiquei no código:

1. **Readiness nunca autoriza nada.** Em `FolderServiceImpl`, `requireReadableRoot(companyId)`
   roda **antes** de `requireFolder(..., PermissionLevel.READ)` em `findById:244`, `filter:261`,
   `children:285`, `tree:310/312`, `breadcrumb:351`, `documentsInFolder:382`, e o mesmo padrão
   existe em `DocumentServiceImpl:213/235`. A decisão de acesso é sempre do `AclGateImpl.require`,
   que chama `requireActiveMembership` e `NodePermissionResolver`. Passar no readiness não
   devolve uma linha a mais.
2. **A projeção é filtrada por ACL, não por readiness.** `scanProjected`/`projectFolderWindow`
   devolvem só o que o sujeito resolve com nível ≥ `READ`. Um dono em tenant sem `MANAGE` na raiz
   não tem nenhum grant corporativo, portanto a projeção que ele passa a enxergar é exatamente a
   **própria área pessoal** — nada de conteúdo corporativo é exposto pela exceção.
3. **Escrita nunca dependia de readiness.** `create` usa `loadRoot`, não `requireReadableRoot`
   (colisão C-5 do ADR, confirmada no código). Logo a exceção não abre nenhum caminho de escrita
   que já não existisse.
4. **O alarme não depende do caminho de request.** `TenantRootProvisioningGateIT` e
   `TenantRootConvergenceMigrationIT`探测器am o tenant quebrado por **SQL**, não por readiness.
   É este o argumento que torna R-1 aceitável: a rede de segurança do P0 é o gate de CI, e o gate
   de CI não é afetado por Q-1.

**Onde a redação é insuficiente (C-1,severidade alta).** RF-08 diz: *"desde que o solicitante
corrente seja o **dono de uma área pessoal existente**"*. O leitor da raiz, ao contrário, exige
`g.level = 4 AND g.subject_everyone = FALSE AND cu.status = 'ACTIVE' AND u.status = 'ACTIVE'`
(`RootAccessStateReaderImpl:28-58`). Ou seja, a raiz valida **um grant válido para um sujeito
ativo**, e a cláusula pessoal valida **a existência de uma linha**. A cláusula nova é
qualitativamente mais fraca que a que ela substitui, e é aplicada ao mesmo port que decide se o
tenant é saudável. Um `company_user` `BLOCKED` ou `REMOVED` continua sendo "dono de uma área
pessoal existente" (RF-10 manda a pasta sobreviver), e portanto satisfaria a cláusula como
escrita. O dado sensível não vaza — `AclGateImpl.requireActiveMembership` barra depois —, mas o
readiness passa a reportar "pronto" para quem não tem nada, e o `503` correto vira `404`. Isso é
defeito de sinalização em um gate cuja função é ser o alarme, e a assimetria é exatamente o
padrão que C-3 do ADR descreve como "o erro mais caro disponível nesta entrega".

**Condição objective (C-1):** a cláusula pessoal tem de ter a **mesma força** da cláusula da raiz —
exigir `MANAGE` efetivo (nível 4) do **solicitante corrente** sobre a pasta pessoal, com
`company_user.status = 'ACTIVE'` e `app_user.status = 'ACTIVE'`, na **mesma** `company_id`. Provar
por "a linha existe" é proibido.

**Resposta à sub-pergunta (um não-dono, inclusive admin, NÃO entra pela cláusula pessoal?):**
pelo texto da SPEC, **sim** — INV-03, RF-08 ("verifica o vínculo `owner_company_user_id` do
solicitante corrente; ela **não** é 'existe alguma pasta pessoal no tenant'") e a linha 9/13 da
Matriz são explícitos, e IT-10/IT-11/IT-12/IT-19 cobrem exatamente isso. **Mas** essa é uma
propriedade do *critério escolhido*, não do *texto*: enquanto o critério for "a linha existe",
qualquer refatoração futura que troque "dono da linha" por "existe pasta pessoal na empresa" em
uma linha de query reabre o tenant, e nenhuma IT negative o detecta se o tenant sem `MANAGE` na
raiz não tiver outro membro `ACTIVE`. Com C-1 aplicado, o critério passa a exigir um grant
nominal do próprio solicitante, e aí a IT negativa é estável.

---

## 3. Pergunta 2 — Os ramos aditivos preservam `RootAccessStateReaderImpl` exigindo `code='ROOT'`?

**Resposta: sim quanto à query, não quanto ao contrato da porta. INV-10/M-06 preservam o
`f.code = 'ROOT'`, mas M-06 tem um defeito de desenho independente.**

Confirmação no código: `RootAccessStateReaderImpl:35` mantém `AND f.code = 'ROOT'` e
`AND f.id = :rootFolderId`. Além disso a query é duplicadamente tenant-scoped
(`f.company_id = :companyId`, `g.company_id = :companyId`, join `folders` por
`f.company_id = g.company_id AND f.id = g.resource_id`). A pasta pessoal tem `code = 'CUSTOM'`, logo
não satisfaz — C-3 do ADR está correto, e a SPEC não afrouxa isso em nenhum ponto. **Não há, no
texto da SPEC, caminho para o erro caro de C-3.** O reader não "passa a aceitar `CUSTOM` em geral";
ganha um ramo adicional, e INV-10 + IT-19 fixam isso.

**Porém (C-2), M-06 está no lugar errado.** A interface pública
`access-control/api/.../service/RootAccessStateReader.java` declara, em javadoc:

> *"Internal read port for root readiness. It validates a closed root's manager state **without
> authorizing the current reader**."*

É um contrato explícito de **independência do sujeito**. M-06 introduz o solicitante corrente
nessa porta, e o registro `RootAccessState(boolean validManage)` passa a significar "pronto **para
este sujeito**" em um caminho cujo nome e cujo tipo continuam dizendo "estado de readiness do
tenant". Os dois call sites atuais (`FolderServiceImpl.requireReadableRoot:577` e
`DocumentServiceImpl.requireReadableRoot:368`) não têm subject, e ambos chamam
`read(companyId, rootId)` em `M-05` — a SPEC descreve M-05 e M-06 como "ramo adicional" **nos dois
lugares**, o que é duplicação de regra em dois módulos (`document` e `access-control`) para o mesmo
invariante de segurança.

**Condição objetiva (C-2):** a exceção fica em **um** lugar. Ou em um método novo e claramente
nomeado com tipo de retorno distinto (não reutilizar `RootAccessState`), **ou** em
`requireReadableRoot`, com a consulta de exceção feita por um reader separado, com nome e javadoc
que declarem a semântica por sujeito. O método `read(companyId, rootFolderId)` existente **mantém
assinatura e semântica** (tenant, sujeito-independente) — ele é API pública de `access-control/api`
e é o detector de "o tenant está quebrado"; se ele passa a responder por sujeito,
`TenantRootProvisioningGateIT`-style consumers futuros passam a herdar a exceção sem saber.

**Condição objetiva (C-3):** RF-08 declara que a exceção é "a única alteração de semântica do
reader". Confirmo no código que `requireReadableRoot` tem **três** checagens, não uma:
`loadRoot` (raiz ausente ⇒ 503), `root.isInheritPermissions()` (raiz aberta ⇒ 503) e o estado de
`MANAGE` (⇒ 503). A SPEC só menciona a terceira. As duas primeiras são **pré-condições estruturais
do tenant** e não podem ser relaxadas por owner — se a raiz não existe, a pasta pessoal não existe
também (ela é filha da raiz, INV-15), então a exceção cairia sozinha; mas a raiz **aberta**
(`inherit_permissions = TRUE`) é um estado observável e alcançável, e o owner não pode passar por
ele. Declarar explicitamente, e cobrir por IT.

---

## 4. Pergunta 3 — R-1 é aceitável ou blocking?

**Resposta: aceitável, com registro. Não é o bloqueador desta entrega.**

Argumento a favor (verificado):

- O readiness é um **gate de saúde**, não autorização (§2, ponto 1). Ele roda antes do `AclGate`
  em todas as leituras, e a autorização continua sendo do `AclGateImpl.require` +
  `NodePermissionResolver`, que não mudam.
- A **superfície** liberada pela exceção é a do próprio dono, porque a projeção é ACL-filtered e
  ele não tem grant corporativo (§2, ponto 2).
- A **detecção** do tenant quebrado (o propósito real do gate do P0) é feita por
  `TenantRootProvisioningGateIT` e `TenantRootConvergenceMigrationIT`, por SQL, **fora** do caminho
  de request. Q-1 não os toca, e RF-08 explicita que `TenantRootProvisioningGateIT`,
  `CompanyRootProvisioningIT` e `RootClosedIT` seguem verdes sem mudança de expectativa — coerente
  com o código, já que nenhum dos três consulta o reader por sujeito.
- O rollback existe e é named (SPEC §10.2 Degrau 3: "reverter custa um 503 para um grupo pequeno,
  deixar vaza custa um tenant aberto"). Isso é a mitigação correta para um sinal weaken de
  disponibilidade, que é a natureza de R-1.

Contra (o que precisa ser registrado como aceito): perde-se a propriedade de que *"nenhum membro
consegue ler em um tenant sem admin ativo"*. Ela deixa de ser uma invariante e vira uma
propriedade mais fraca: *"nenhum membro que não seja dono de área pessoal lê"*. Isso precisa
aparecer como frase normativa na SPEC, e não implícita, porque é a que a IT-10/IT-11 vai fixar.

**A recomendação do arquiteto (não criar exceção) foi rejeitada por decisão do usuário.** Registro
isso como decisão de produto com risco aceito, com a mitigação de C-1/C-3 e o Degrau 3 de
rollback. **R-1 não é blocking** desde que a exceção sign grant + sujeito `ACTIVE` (C-1), preserve
as pré-condições estruturais (C-3) e não entre na porta de readiness (C-2).

---

## 5. Pergunta 4 — A tela de 503 e o `shareable=false` fecham alguma brecha? O `max()` sem grant negativo é seguro?

**Resposta: `max()` sem grant negativo é seguro para o isolamento *de leitura* neste escopo — e
irrelevante como defesa, porque existem dois caminhos de escrita de **estado** que nenhum dos dois
mecanismos cobre. A tela de 503 não fecha nenhuma brecha de autorização; é uma exigência de UX e de
observabilidade, e está bem especificada.**

### 5.1 `max()` sem grant negativo — seguro, e mais forte do que a SPEC presume

`NodePermissionResolver.resolve` (linhas 46-59) faz `max()` estrito sobre `chain.nodes()`, e
`AclChainBuilder.assemble` (linhas 100-119) com `inherit=false` no alvo produz `closed = true` e
**não adiciona nenhum ancestral**: `chain = [self]`. Portanto, para a pasta pessoal, os grants do
admin na raiz **nunca entram no fold**. Não há bypass de leitura: não existe caminho em que o
`max()` do admin vença, porque o admin não está no conjunto que o `max()` percorre. O ADR está
correto (C-6) e INV-02 é verdade **no estado em que a pasta é criada**.

Reforço não registrado: a recusa "sujeito ≠ dono" de RF-07 é a **terceira** camada, não a
primeira. `PermissionApplicationServiceImpl` chama `manageGuard.requireManage` antes de
`replaceAll` (linha 144) e de `deleteGrant` (linha 199), e `requireManage` devolve **404** para quem
não tem `MANAGE` efetivo — o admin não tem, porque a cadeia fecha. Ou seja, **o admin não consegue
chegar** a `replaceAll` de uma pasta alheia. R-3 (`EVERYONE` escapa) é, no estado atual, defended
por `requireManage` antes de qualquer regra nova. A regra nova é defesa em profundidade, e é
desejável, mas a SPEC deveria parar de apresentar R-3 como Prob. Média/Impacto "vazamento de toda a
área pessoal" — essa gravidade não existe no código atual.

### 5.2 B-1 — 🔴 BLOQUEADOR: o endpoint de herança reabre a área pessoal

Existe `PUT /internal/folders/{id}/inheritance`
(`NodePermissionController:83-97`, `@HasPermission("FOLDER_WRITE")`) →
`NodeGrantServiceImpl.setInheritance` (linhas 129-158). O fluxo real:

- `requireManage(subject, FOLDER, resourceId)` — **o dono tem `MANAGE` na sua área pessoal, então
  passa**;
- todo o bloco de proteção (`own.isEmpty()`, "break requires MANAGE on node **and** parent") só
  executa quando `inherit == false` — o caso perigoso, `inherit == true`, **não tem nenhuma
  verificação**;
- `inheritanceReader.setInheritPermissions(companyId, type, resourceId, true)`.

Resultado: `inherit_permissions = TRUE` na pasta pessoal ⇒ `assemble` deixa de fechar a cadeia ⇒ a
cadeia passa a incluir o pai corporativo e a raiz ⇒ o `MANAGE` do admin entra no fold ⇒ **o admin
lê a área pessoal**. `@HasPermission("FOLDER_WRITE")` é concedido a `COMPANY_MEMBER` no stage B
(`PermissionCatalog.buildCatalog`, `FOLDER_WRITE = stageB ? withMember(all) : all`).

Isto é:
- um caminho **real** e alcançável por qualquer membro, no stage B, com um `PUT` e o `Idempotency-Key`
  que a plataforma já exige nos outros writes de ACL;
- uma **violação direta de D6, INV-02 e da Matriz linha 5/6**, por um caminho que o ADR nunca
  menciona: a tabela de riscos §5.3 discute `move`, e C-6 discute o *futuro* `shareable=true`, mas
  **nenhum dos dois menciona a editabilidade de `inherit`**;
- invisível para as ITs previstas: IT-05/IT-06 verificam o admin lendo a pasta alheia, mas não
  verificam o estado (`inherit_permissions`) nem o caminho que muda o estado.

`shareable=false` **não** cobre isto: `shareable` (Q-4) é um atributo de *grant*, e o toggle de
herança não é uma escrita de grant. `NodePermissionResolver` continua sem grant negativo, então não
existe camada que compense.

### 5.3 B-2 — 🔴 BLOQUEADOR: `move` da própria área pessoal destrói o isolamento e o acesso do dono

`POST /internal/folders/{id}/move` (`FolderControllerV1:142`, `@HasPermission("FOLDER_MOVE")`,
concedido a `COMPANY_MEMBER` no stage B) → `doMove` (linha 431):

- `requireFolder(..., WRITE)` no próprio nó: o dono tem `MANAGE`, então passa;
- `resetSubtreeGrants(companyId, locked.getId())` (linha 462) →
  `grantService.deleteAllForResources(companyId, FOLDER, lockedIds)` **apaga todos os grants da
  subárvore, incluindo o `MANAGE` do dono** → `repository.resetInheritInFolders` (linha 506)
  executa `SET f.inheritPermissions = true` **em toda a subárvore**;
- em seguida a pasta é reparentada sob o destino.

Efeito combinado: a área pessoal sai de baixo da raiz fechada, vira `inherit=true` e perde o único
grant que a fechava. O dono passa a depender da cadeia do novo pai (e, se o novo pai não lhe
conceda nada, **perde o acesso aos próprios documentos** — `deleteAllForResources` já levou o
`MANAGE`), e quem tem `MANAGE` no novo pai passa a ler o conteúdo. INV-02 ("inalcançável por
qualquer sujeito que não seja o dono") é **falsificável por uma chamada do próprio dono**, e
INV-01/RF-04 protegem apenas a **deleção** (`RF-04`: "A área pessoal não pode ser deletada pelo
próprio dono"), nunca o **movimento**. A Matriz §3 não tem linha para "dono move a própria área
pessoal". O ADR §5.3 tem a linha oposta ("mover subpasta para dentro" — que o admin não consegue) e
nada sobre mover a área para fora.

O fato de o `move` exigir `WRITE` no **destino** reduz a reachability (o membro puro normalmente
não tem pasta corporativa gravável), mas não a elimina: o destino pode ser uma pasta corporativa
com `WRITE` concedida por outro admin, por grupo, ou o próprio usuário quando é
`COMPANY_ADMIN` + dono. E a consequência de disponibilidade (dono perde o acesso aos próprios
documentos após um `move` que ele mismo autorizou) **não depende do destino**.

### 5.4 C-5 — a coluna `shareable` não existe e não está no mapa de mudança

`folders` (migration `V20260910005__create_folders.sql`) tem `id, company_id, parent_id, code,
name, path, depth, created_by, created_at, updated_at` — **não tem `shareable` nem coluna de dono**.
M-12 descreve "coluna de dono, índice único parcial de unicidade por dono, e seed de transição", e
**não menciona `shareable`**, embora RF-05 ("`shareable = FALSE` no momento da criação"), INV-04 e
o mapa "sem mudança" dependam dela. Como `G-05`/`SchemaAlignmentTest` compara `@Column` com
migration, a omissão falha no build — mas isso é um sintoma; a consequência de segurança é que
Q-4 "permanente" é, hoje, uma regra **aplicacional** sem nenhuma restrição de banco. Se algum dia
um `UPDATE` de coluna (seed novo, restore de dump, script de convergência) rodar, o `shareable`
vira `true` e **nenhuma** IT negativa de grant vai acusar, porque elas cobrem `replaceAll`, não o
estado da coluna. `[A CONFIRMAR]`: se a SPEC pretende `shareable` como coluna, ela precisa de uma
restrição em banco que amarre `owner_company_user_id IS NOT NULL ⇒ shareable = FALSE`, ou de um
`CHECK` equivalente; se `shareable` for derivável de `owner_company_user_id IS NOT NULL` (o que é
mais limpo e evita a coluna), Q-4 vira trivialmente permanente e a dívida 6 continua valendo.

### 5.5 C-4 — a "segunda raiz" é representável

`chk_root_parent` é `CHECK ((code = 'ROOT' AND parent_id IS NULL) OR code = 'CUSTOM')`. A segunda
disjunta satisfaz a linha **independentemente de `parent_id`** — logo `code = 'CUSTOM'` com
`parent_id IS NULL` **passa** o CHECK. A alternativa P-3 do ADR ("`parent_id = NULL` é exclusivo da
raiz por `chk_root_parent`") está **tecnicamente errada**. Consequência: uma pasta pessoal criada
com `parent_id IS NULL` e `depth = 0` seria (a) invisível para o filtro de exibição, que é
`code = 'ROOT'`; (b) invisível para o reader de readiness, que exige `f.code = 'ROOT'`; (c) um nó
estrutural paralelo que quebra a premissa de "a raiz é a única âncora" de `AclContextAssembler` e
`findSubtree`; e (d) **não detectada** por G-01, cuja query só verifica `company_id` +
`owner_company_user_id`. O ADR chegou a apontar um CHECK complementar ("manter como invariante
complementar, se desejado") e a SPEC nunca o transformou em decisão. Nenhum `M-xx` cobre.

### 5.6 C-6 / Q-6 — a tela de 503

`FolderServiceImpl.rootRepairRequired` (linha 594) monta a mensagem concatenando o motivo interno
(`"ROOT_REPAIR_REQUIRED: " + reason + "; authorized human repair and audit are required"`), com
`reason` ∈ {"root is missing", "root inheritance must be closed", "root has no valid MANAGE grant",
"root access state is unavailable"}. Isso **é informação de infraestrutura no corpo**, ainda que
baixa. RF-09 e M-19 já exigem envelope estruturado com código por campo, sem parsing de texto —
a exigência está correta e é a mais bem especificada da SPEC. Ressalva: (i) o `reason` deve ir
para o log com correlação de request e `company_id`, e **não** para o corpo; (ii) o
`GlobalExceptionHandler` é o ponto real de materialização do envelope
(`security/impl/.../web/advice/GlobalExceptionHandler.java`), e M-19 não o nomeia — `[A CONFIRMAR]`
no `PLAN.md` qual componente emite o campo de código, porque `BaseException` hoje só carrega
`HttpStatus`; (iii) a tela **não** fecha nenhuma brecha de autorização, e a SPEC não deve ser lida
como se fechasse. Ela fecha um problema de **diagnóstico** de um tenant quebrado, o que tem
consequência de segurança real (o operador não descobre o tenant quebrado) mas é outra coisa.

---

## 6. Pergunta 5 — Cross-tenant

**Resposta: não encontrei caminho de vazamento de dados entre tenants pela exceção por owner. A
isolamento atual já é forte, e a exceção não a enfraquece — mas ela precisa de duas garantias
explícitas e de IT, porque `CompanyContextFilter` não valida o par de claims.**

O que verifiquei:

1. `CompanyContextFilter:47-55` monta `CompanyContext` a partir dos claims `company_id` e
   `company_user_id` do token, **sem nenhuma verificação de que o `company_user_id` pertence ao
   `company_id`**. A validação acontece **depois**, em `AclGateImpl.requireActiveMembership` →
   `membershipStatusProvider.isActive(companyId, companyUserId)`.
2. `NodePermissionResolver.maxFor` (linhas 91-93) descarta qualquer grant cujo `companyId` não
   seja o do sujeito; e `AclChainBuilder.loadGrants` (linha 166) busca por
   `findByResourceIdsInAndCompany(companyId, window)`. Um par de claims inconsistente produz
   `companyId` de um tenant e `companyUserId` de outro: a **empresa** é B, o **sujeito** é a
   membership de A. Nenhum grant de B pertence a essa membership ⇒ `EffectivePermission(null,…)`
   ⇒ `notFound()` 404. Fails-closed.
3. A exceção por owner, para causar vazamento, precisaria que a pasta pessoal consultada estivesse
   no tenant errado. Como o vínculo é `folders.owner_company_user_id = company_user.id` e
   `company_user.id` é **PK global**, um `company_user` de A não é dono de nada em B. Ainda assim,
   isso só fecha por acaso de modelagem, não por invariante: a consulta nova **precisa** de
   `f.company_id = :companyId`, e a SPEC não escreve isso em nenhum ponto de M-06. Sem esse
   predicado, uma consulta escrita como "existe pasta pessoal do solicitante" (o que o texto de
   RF-08 naturalmente sugere) é cross-tenant **por construção** no nível da prontidão — não de
   dados, mas de sinal: um usuário com pasta em A receberia "pronto" num tenant B quebrado, e o
   `AclGate` o deixaria passar então a ler os documentos de B aos quais tenha direito. Isso é
   vazamento de dados, e é por isso que o predicado de empresa é condição de liberação, não
  adowa.
4. Não há caminho de **escrita** cross-tenant pela exceção: a exceção só é avaliada em leituras, e
   toda escrita é tenant-scoped por `findByIdAndCompany` / `lockForUpdate` +
   `companyId.equals(entity.getCompanyId())` (`doMove:432-435`).

**Condições objetivas (cross-tenant):** a consulta de exceção carrega `company_id` no `WHERE` **e**
no `JOIN`, com o mesmo par de parâmetros da consulta da raiz; e a implementação **não** aceita um
`companyUserId` vindo de parâmetro de request — vem de `CompanyContext.getCurrentCompanyUserId()`,
que é o portador do token, nunca de corpo/header/query.

---

## 7. Pergunta 6 — Threat model STRIDE (recorte: área pessoal)

| Categoria | Vetor plausível neste recorte | Avaliação |
|---|---|---|
| **Spoofing** | Usar o `company_user_id` de outra membership (claim adulterado/emissor errado) para virar "dono" e ganhar readiness | Contido por `NodePermissionResolver.maxFor` (filtra por `companyId` do sujeito) + `requireActiveMembership`. **Exige** IT com par de claims inconsistente. C-2: a exceção não pode ser o único ponto que valida o par |
| **Tampering** | (a) `PUT /inheritance {inherit:true}` na própria área — **B-1**; (b) `POST /{id}/move` da própria área — **B-2**; (c) `PUT` de grants com sujeito externo na área alheia | (a) e (b) **abertos e críticos**; (c) bloqueado por `requireManage` (§5.1) + regra nova |
| **Repudiation** | Recusa de `shareable=false` não registrada, ou registrada com combinação recusada por `chk_acl_audit_event_subject_action` (R-4) → 403 mascarado por 500, falha silenciosa | Especificado (M-17, IT-13). Manter. Falta: o **toggle de herança** e o **move** de B-1/B-2 também são eventos de mutação de ACL e precisam de `acl_audit` — hoje `setInheritance` loga (`SET_INHERITANCE`) e `deleteAllForResources` publica `NodeGrantsReset(ACTION_MOVE_RESET)`, mas a negação de B-1/B-2 precisa de rastro |
| **Information Disclosure** | Admin descobre a área alheia por `GET /{id}` com id adivinhado/vazado; área reaberta por B-1/B-2; `displayName`/breadcrumb vazando `parentId` da raiz | `GET /{id}` anti-oracle: coberto (cadeia fechada ⇒ `notFound()` 404). **B-1/B-2 abrem o vetor real.** `parentVisible` neutraliza a navegação para a raiz |
| **Denial of Service** | Dono move a própria área (B-2) e **perde o acesso aos próprios documentos**; área órfã de membership `REMOVED` consumindo `TREE_CAP` (2.000) e orçamento de projeção; `TREE_CAP` estourado fecha a projeção do tenant inteiro em 503 | B-2 é DoS **auto-infligido e silencioso** — e é o item mais subestimado da SPEC. Dívida 5 (retenção) sem dono de produto é pendência bloqueante de produção, como a própria SPEC reconhece |
| **Elevation of Privilege** | Sujeito não-dono obtém acesso à área alheia | **não encontrei caminho no estado provisionado.** `max()` sem negativo é seguro *dado* `inherit=false`; admin não tem `MANAGE` no nó e não entra na cadeia. O risco é **B-1/B-2 degradarem o predicado**, e a SPEC não tem IT que detecte essa degradação |

---

## 8. Pergunta 7 — Cobertura ASVS L2 exigida em IT, além de IT-10/IT-11

Além das ITs negativas de readiness já previstas, a SPEC precisa provar em IT (não em UT, não em
code review) os requisitos de autenticação/autorização abaixo. Os quatro primeiros são **ASVS L2
obrigatórios** para qualquer superfície nova de autorização; os demais são derivados de B-1/B-2/C-1..C-5.

| # | Requisito ASVS L2 / CWE | O que a IT precisa provar | CWE |
|---|---|---|---|
| 1 | **V4 Access Control** — negação por padrão no lado servidor para todo caminho de escrita que altera estado de autorização | `inherit=true` na área pessoal é recusado; `inherit=false` continua disponível onde aplicável; a recusa é 403/422 conforme contrato, **não** 404 e **não** 200 | CWE-862 |
| 2 | **V4 Access Control** — invariantes de objeto não mutáveis fora de escopo (o "structural node" da área pessoal é análogo ao nó ROOT) | `move` da área pessoal é recusado; `parent_id`, `path`, `depth`, `inherit_permissions` inalterados; o `MANAGE` do dono sobrevive; área de subpastas internas continua movível | CWE-862 |
| 3 | **V2 Authentication** — sessão/membership reavaliada por request, não por cache do gate | Dono `BLOCKED` e `REMOVED` **não** obtêm readiness pela cláusula; resposta é negação (404/403), nunca 200 nem "pronto"; `app_user` bloqueado globalmente idem | CWE-613 |
| 4 | **V4 / V2** — isolamento de tenant no novo ramo | Par de claims inconsistente (`company_id` de B + `company_user_id` de A) ⇒ negação, sem dado de B; dono com pasta em A não ganha readiness em B quebrado | CWE-863 |
| 5 | **V4** — a exceção é por **grant nominal do solicitante**, não por existência de linha | Dono cujo `MANAGE` foi removido (ou nunca criado) em tenant sem `MANAGE` na raiz ⇒ **503** | CWE-863 |
| 6 | **V4** — pré-condições estruturais do tenant não são relaxadas | Raiz ausente ⇒ 503 mesmo para dono; raiz com `inherit_permissions = TRUE` ⇒ 503 mesmo para dono (a área nem existiria, mas o estado é observável) | CWE-862 |
| 7 | **V5 Validation** — a pasta pessoal é sempre filha da raiz do **mesmo** tenant | `owner_company_user_id IS NOT NULL ⇒ parent_id` = raiz da mesma empresa, garantido no banco e no serviço; `CUSTOM` com `parent_id NULL` é rejeitado; tentativa de criar área pessoal fora da raiz é negada | CWE-20 |
| 8 | **V4** — o reader continua exigindo `code='ROOT'` (INV-10) | Tenant cujo **único** `MANAGE` está numa pasta pessoal ⇒ `noValidManage` para não-dono **e** para o dono de uma área de **outro** membro; o reader não passa a aceitar `CUSTOM` | CWE-863 |
| 9 | **V2 / V8** — o 503 estruturado não carrega detalhe de infraestrutura | Corpo tem o campo de código; não contém motivo interno, nome de tabela, id de tenant, stack trace; um 503 de outra causa não carrega o código; o motivo vai para o log com request id e `company_id` | CWE-209 |
| 10 | **V7 Error handling / V2** — nenhuma recusa vira 500 por violação de CHECK | Recusa de `shareable=false` e recusa de `inherit=true` gravam auditoria com `event_action`/`subject_type` aceitos por `chk_acl_audit_event_subject_action` | CWE-755 |
| 11 | **V4** — negação de compartilhamento por **tipo de sujeito** | `EVERYONE`, `organization_group` e `company_user` externo todos recusados, cada um por IT explícita; nada gravado em `node_grant`; `MANAGE` do dono não removível | CWE-863 |
| 12 | **V4 / V8** — gate de CI é detector de **estado**, não só de existência | G-01 afirma, para cada área pessoal: `inherit_permissions = FALSE`, `shareable = FALSE`, exatamente um grant `MANAGE` cujo sujeito é o dono, e `parent_id` = raiz da mesma empresa. Isto é o que detecta a deriva de B-1/B-2 em produção | CWE-693 |

Observação de processo: IT-10/IT-11 provam que a exceção **não vaza para o tenant**. Eles **não**
provam que a área pessoal **continua isolada depois** de o dono mexer nela. A IT-08 (dono cria
subpasta/documento) e a IT-22 (cross-tenant) não cobrem essa janela. É a lacuna que B-1 e B-2
exploram.

---

## 9. Pergunta 8 — Veredito

🔴 **BLOQUEADO.**

A **decisão de projeto** (exceção por owner, Q-1=(a)) é defensável e, isolada, eu a aprovaria: ela
não concede acesso, não amplia a superfície de leitura do solicitante além da própria área, não
toca o gate de CI que é o alarme real do P0, e tem rollback nomeado. O que bloqueia não é a
decisão — é o **conjunto de invariantes que a SPEC promete provar e que o código não sustenta**:

- **B-1** — `PUT /internal/folders/{id}/inheritance {inherit: true}` na própria área pessoal
  (guardado apenas por `MANAGE`, que o dono tem; sem verificação no ramo `inherit == true`;
  `@HasPermission("FOLDER_WRITE")` concedido a `COMPANY_MEMBER` no stage B) derruba D6, INV-02 e
  as linhas 5/6/10 da Matriz em **uma** chamada. Nenhuma IT da SPEC detecta.
- **B-2** — `POST /internal/folders/{id}/move` da própria área pessoal executa
  `resetSubtreeGrants` ⇒ apaga o `MANAGE` do dono, põe `inherit_permissions = TRUE` em toda a
  subárvore e reparenta. Derruba INV-02 (por um terceiro não-dono, quando o destino lhe concede
  `WRITE`) **e** causa perda de acesso do dono aos próprios documentos. RF-04 protege a deleção e
  não protege o movimento; a Matriz §3 não tem linha para esse caso.

Ambos decorrem da mesma escolha de fundo — usar dois booleanos (`shareable`, `inherit_permissions`)
como **único** enforcement, sem restrição de banco e sem veto de domínio — e ambos são *mutações de
estado*, não escritas de grant, o que significa que **nenhuma** das defesas projetadas (recusa de
sujeito em `replaceAll`, `requireLastManage`, anti-oracle 404) as cobre. Um parecer que aprovasse
esta entrega com base em "o `max()` não tem bypass" estaria respondendo à pergunta errada: não há
bypass no `max()`, há bypass **antes** dele, no caminho que decide com que conjunto o `max()` trabalha.

R-1 não é o bloqueador e não deve ser revertido. A recomendação do arquiteto (não criar exceção) foi
rejeitada por decisão do usuário; registro-a como decisão de produto com risco aceito, mitigada
por C-1/C-2/C-3 e pelo Degrau 3 de rollback, e exijo que a SPEC registre a propriedade nova de forma
normativa: *"nenhum membro que não seja dono de área pessoal lê em tenant sem `MANAGE` válido na
raiz"*, em vez da anterior.

---

## 10. Condições objetivas para liberar

1. **C-1** — A cláusula pessoal tem a mesma força da cláusula da raiz: exigir `MANAGE` efetivo
   (nível 4) do **solicitante corrente** (`CompanyContext.getCurrentCompanyUserId()`) sobre a pasta
   pessoal, com `company_user.status = 'ACTIVE'` **e** `app_user.status = 'ACTIVE'`, na mesma
   `company_id`. **Proibido** justificar a exceção por existência da linha. RF-08 e INV-03
   reescritas com esse texto; M-06 reescrito.
2. **C-2** — A exceção vive em **um** lugar, e **não** dentro de `RootAccessStateReader.read(...)`,
   cujo javadoc declara independence do leitor. Ou método novo com nome e tipo distintos, ou em
   `requireReadableRoot` com reader separado. `read(companyId, rootFolderId)` mantém assinatura e
   semântica. Nenhuma duplicação da regra em `document` e `access-control` (hoje M-05 e M-06 a
   descrevem nos dois).
3. **C-3** — RF-08 declara explicitamente que as **duas** outras pré-condições de
   `requireReadableRoot` (raiz existente, raiz com `inherit_permissions = FALSE`) continuam duras e
   não são relaxadas por owner.
4. **B-1** — `PUT /internal/folders/{id}/inheritance` **não** pode levar a área pessoal a
   `inherit = true`. O veto é de **domínio** (não de UI, não de `@HasPermission`, não de config de
   papel), porque o dono tem `MANAGE` e `FOLDER_WRITE` no stage B. Simétrico a
   `RootImmutableException`. Novo RF + invariante própria + IT negativa.
5. **B-2** — `POST /internal/folders/{id}/move` **não** pode reparentar a área pessoal. Veto de
   domínio, simétrico a `ROOT_IMMUTABLE`. Novo RF + invariante própria + IT negativa, incluindo a
   asserção de que `inherit_permissions = FALSE` e o `MANAGE` do dono sobrevivem. RF-04 hoje protege
   só a deleção.
6. **C-4** — Restrição de banco amarra a área pessoal à estrutura: `owner_company_user_id IS NOT
   NULL ⇒ parent_id` = a raiz da mesma empresa, e `owner_company_user_id IS NOT NULL ⇒
   code = 'CUSTOM'`. Corrigir no ADR a afirmação de P-3 (`chk_root_parent` **não** proíbe `CUSTOM`
   com `parent_id IS NULL`) e cobrir o caso "segunda raiz" com IT de serviço **e** de gate.
7. **C-5** — `shareable` aparece no mapa de mudança com coluna/derivação decidida. Se for coluna:
   restrição de banco amarra `owner_company_user_id IS NOT NULL ⇒ shareable = FALSE`, para que
   Q-4 "permanente" não dependa de disciplina de aplicação. Se for derivado de
   `owner_company_user_id IS NOT NULL`, registrar que a coluna **não** existe e que a dívida 6
   permanece. `SchemaAlignmentTest`/`G-05`.
8. **R-1 aceita, com registro normativo** — a SPEC registra a propriedade enfraquecida por
   Q-1 na forma da seção 4, mantém IT-10/IT-11 como bloqueantes de release, e mantém o Degrau 3 de
   rollback como primeira resposta a qualquer suspeita de vazamento de readiness.
9. **C-6** — RF-09 executado no componente que de fato materializa o envelope de erro
   (`[A CONFIRMAR]` no `PLAN.md`: `GlobalExceptionHandler` vs `BaseException`), com o motivo
   interno no log e **fora** do corpo, e com IT de regressão para "outro 503 não carrega o código".

---

## 11. ITs adicionais que eu exijo para liberar

Além de IT-09/IT-10/IT-11/IT-12/IT-19 (readiness) e IT-05/IT-06/IT-07/IT-13/IT-14/IT-15
(isolamento). Nomes são propostas; o critério é o que importa.

| ID | Cenário | Veredito exigido |
|---|---|---|
| **IT-33** | Dono faz `PUT /internal/folders/{id}/inheritance` com `inherit = true` na **própria** área pessoal | **Recusado**; `inherit_permissions` continua `FALSE`; admin continua 404 na área; nada gravado em auditoria fora da combinação aceita pelo CHECK |
| **IT-34** | Dono faz `POST /internal/folders/{id}/move` da **própria** área pessoal para uma pasta corporativa onde ele tem `WRITE` | **Recusado**; `parent_id`/`path`/`depth` inalterados; `inherit_permissions = FALSE`; o `MANAGE` do dono **continua existindo** (prova contra `deleteAllForResources`) |
| **IT-35** | Dono move uma **subpasta dentro** da própria área pessoal (destino gravável) | **Permitido**; o dono mantém `MANAGE` efetivo pela cadeia fechada; admin continua 404 (não-regressão do `resetInheritInFolders` em cadeia fechada) |
| **IT-36** | Dono `BLOCKED` e, separadamente, `REMOVED`, em tenant sem `MANAGE` na raiz | **Negação** (404/403 conforme contrato) — nunca 200, nunca "pronto"; a pasta e os documentos continuam intactos |
| **IT-37** | Dono cujo grant `MANAGE` na área pessoal foi removido (ou nunca existiu), em tenant sem `MANAGE` na raiz | **503 `ROOT_REPAIR_REQUIRED`** — prova de que a exceção é por grant, não por existência da linha (C-1) |
| **IT-38** | Cross-tenant de readiness: `company_user` dono em A pede leitura em B quebrado; e token com `company_id` = B + `company_user_id` de A | **503** no primeiro caso; **404 sem dado de B** no segundo; nenhuma linha de A aparece |
| **IT-39** | Pré-condições estruturais sob a exceção: (a) tenant sem raiz; (b) raiz com `inherit_permissions = TRUE` | **503** nos dois, mesmo para o dono |
| **IT-40** | Integridade estrutural: criação de pasta com `owner_company_user_id` fora da raiz do mesmo tenant; e `CUSTOM` com `parent_id = NULL` | Ambas **negadas** no serviço **e** barradas por restrição de banco; nenhum nó `depth = 0` extra aparece na projeção |
| **IT-41** | Envelope de 503: corpo, campos e contraste com outro 503 | Código por campo presente; sem motivo interno, nome de tabela, id de tenant, stack trace; 503 genérico **sem** o código; motivo presente no log com request id e `company_id` |
| **IT-42** | Drift de estado em CI (G-01 ampliado) | Para **toda** área pessoal: `inherit_permissions = FALSE`, `shareable = FALSE`, exatamente um grant `MANAGE` cujo sujeito é o dono, `parent_id` = raiz da mesma empresa. Falha nomeando tenant + `company_user_id` |
| **IT-43** | `INV-10` ampliado: tenant cujo único `MANAGE` está numa área pessoal | `noValidManage` para não-dono **e** para o dono de outra área; o reader **não** aceita `code = 'CUSTOM'`; raiz com `MANAGE` continua sendo a única condição que satisfaz o caminho legacy |
| **IT-44** | Recusa de `shareable = false` e de herança em `shareable = false`, com `EVERYONE`, `organization_group` e `company_user` externo | Todas recusadas, cada uma por caso explícito; `node_grant` inalterado; `MANAGE` do dono não removível; auditoria aceita pelo CHECK (sem 500) |

IT-33, IT-34 e IT-42 são as três que faltavam e que fecham B-1, B-2 e a detecção de deriva. Sem as
três, a SPEC entrega uma promessa de isolamento que o dono pode desativar com duas chamadas.

---

## 12. Itens `[A CONFIRMAR]` registrados por este parecer

1. Qual componente materializa o envelope estruturado do 503 — `BaseException` hoje só carrega
   `HttpStatus`, e `GlobalExceptionHandler` (`security/impl`) é o candidato. M-19 não nomeia.
2. Se `FOLDER_WRITE`/`FOLDER_MOVE` para `COMPANY_MEMBER` (stage B, `ATLAS_ACL_L1_STAGE=B`) é a
   configuração do ambiente alvo. Em stage A os dois são `COMPANY_ADMIN`-only e B-1/B-2 ficam
   inalcançáveis por membro puro — **o que torna a correção obrigatória em vez de desejável**, já
   que stage B existe como propriedade do código.
3. Se o `CompanyContextFilter` valida em algum lugar (não encontrei) o par
   `company_id`/`company_user_id`. Se sim, citar o ponto; se não, manter a IT-38 como prova de que
   o deny vem do `AclGate` e não do filtro.
4. Nome definitivo da coluna de dono (já `[A CONFIRMAR]` 1 da SPEC §9) e se `shareable` vira coluna
   ou predicado derivado (C-5).

---

## Handoff Report

**Status**: partial (parecer emitido; 2 achados bloqueadores impedem "aprovado")

**Objective Achieved**: validei a decisão Q-1=(a) e os ramos INV-03/INV-10/M-05/M-06 contra o
código real, e respondi às 8 perguntas; o veredito é **bloqueado** por dois caminhos de escrita de
estado (`/inheritance` e `/move`) que quebram INV-02/D6 e que a SPEC não cobre.

**Files Created**: `.spec/backend/document/SECURITY-REVIEW-022.md` — parecer de segurança,
achados B-1/B-2, condições de liberação e ITs exigidas.

**Files Modified**: nenhum. Nenhum código, migration, teste, `.agents/rules/` ou
`workflow-state.json` tocado.

**Validation**: pass — leitura de `RootAccessStateReaderImpl`, `RootAccessStateReader` (javadoc),
`FolderServiceImpl`, `DocumentServiceImpl`, `AclChainBuilder`, `AclContextAssembler`,
`NodePermissionResolver`, `AclGateImpl`, `AclManageGuard`, `NodeGrantServiceImpl`,
`PermissionApplicationServiceImpl`, `FolderControllerV1`, `NodePermissionController`,
`CompanyContext(Filter)`, `PermissionCatalog`, migration `V20260910005__create_folders.sql`.

**Errors**: nenhum.

**Scope Deviations**: não escrevi código, migration nem teste, conforme instrução. As ITs
adicionais são especificadas por cenário e veredito exigido, sem implementação.

**Key Interfaces Introduced**: nenhum (parecer).

**Patterns Established**: para qualquer nó estrutural análogo à raiz (área pessoal), o veto de
mutação de estado (`inherit`, `parent_id`) tem de ser de **domínio** e por **tipo de nó**, nunca
por papel/permissão/UI — porque o próprio dono tem `MANAGE` e `FOLDER_WRITE`, e qualquer veto
baseado em papel cai quando o stage B liga `COMPANY_MEMBER`.

**Assumptions**: ambiente alvo pode ser `ATLAS_ACL_L1_STAGE=B`; isso torna B-1/B-2 alcançáveis por
membro puro. Downstream deve confirmar.

**Warnings**: as IT-05/IT-06 (admin não vê a área alheia) **passam hoje e continuariam passando
depois de B-1 e B-2**. Ou seja, a suíte prevista da SPEC dá verde sobre um INV-02 quebrado. Isso é
o risco de Processo mais grave deste batch: uma falsa sensação de cobertura de segurança.
