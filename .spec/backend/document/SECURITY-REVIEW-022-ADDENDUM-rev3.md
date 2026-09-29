# SECURITY-REVIEW-022 — ADDENDUM (revisão 3 da SPEC-022)

**Data**: 2026-09-28 · **Parecerista**: `security-engineer` · **Escopo**: revalidação da SPEC-022
revisão 3 (761 linhas) após a rodada de correções. **Não** substitui nem edita
`SECURITY-REVIEW-022.md`.

**Fontes lidas**: `SPEC-022-...md` (rev. 3) e o código real de `access-control/{web,impl,api}`,
`document/impl` e a migration `V20260910005__create_folders.sql`. Toda afirmação com
`arquivo:linha` foi lida no código.

## Veredito

🟡 **APROVADO COM RESSALVAS.**

B-1 e B-2 **estão fechados pelo contrato** de RF-12, e as 12 ITs que exigi estão presentes com
critério de aceite que prova o bypass. C-1, C-2, C-3, C-4 e C-6 estão resolvidos ou declarados de
forma satisfatória. Não há nenhum achado restante que seja falha de segurança.

As ressalvas são **4 condições objetivas** (seção 6) e **1 IT adicional obrigatória** (IT-48), mais
**2 ITs de gate** (IT-49/IT-50). Nenhuma delas é bloqueante para merge; IT-48 é bloqueante de
release, como IT-33/IT-34.

---

## 1. B-1 e B-2: o veto no serviço é o enforcement certo — com uma ressalva de ponto de entrada

### 1.1 B-2 (`move` da área pessoal) — **fechado, sem ressalva**

Verifiquei o caminho real:

- `POST /internal/folders/{id}/move` → `FolderServiceImpl.doMove` (`FolderServiceImpl:431`).
- `resetInheritInFolders` — a única chamada no repositório de pastas é
  `FolderServiceImpl:506`, dentro de `resetSubtreeGrants` (`FolderServiceImpl:481-510`), chamada
  **apenas** por `doMove` (`FolderServiceImpl:462`).
- `deleteAllForResources` (que apaga o `MANAGE` do dono) também só é alcançado por
  `resetSubtreeGrants`.

Logo, um veto nomeado em `FolderServiceImpl`, **antes** de `resetSubtreeGrants`, é um **ponto de
estrangulamento completo** para B-2: não existe segundo chamador. M-28 diz exatamente isso
("antes da limpeza de grants da subárvore e antes do reparent"). **B-2 fechado.**

### 1.2 B-1 (`inherit = true` na área pessoal) — **fechado pelo contrato, com ponto de entrada mal especificado**

Este é o achado desta revalidação. O caminho real de B-1 **não passa por `FolderServiceImpl`**:

```
access-control/web/internal  NodePermissionController:83-97   PUT /{id}/inheritance  @HasPermission("FOLDER_WRITE")
  → PermissionEndpointSupport:76-79                            setInheritance(FOLDER, id, inherit)
    → access-control/impl     NodeGrantServiceImpl:129-158     setInheritance  (guard: requireManage)
      → NodeInheritanceReader.setInheritPermissions:153
        → document/impl       DocumentNodeInheritanceReader:99-111   ÚLTIMA ESCRITAEFETIVA
```

Verifiquei ainda que `DocumentNodeInheritanceReader.setInheritPermissions` é o **único** escritor de
`folders.inherit_permissions` por caminho de aplicação (o outro é o JPQL
`FolderRepository.resetInheritInFolders:218`, já tratado em 1.1).

**O problema:** M-26 fixa o guard de veto em `FolderServiceImpl` ("serviço de pasta, ... por meio
de um guard dedicado de acesso à área pessoal"), e UT-10 afirma que esse guard recusa
`inherit = true`. Mas `FolderServiceImpl` **não está no caminho de escrita da herança**. Um
implementador que siga M-26 ao pé da letra implementa o guard no lugar errado e satisfaz M-26 sem
fechar B-1. O texto do RF-12 ("o guard é consultado por **todo** caminho de escrita cujo alvo possa
ser a área pessoal, e não apenas pelo endpoint que hoje expõe a operação") é o que salva a
correção, e UT-10 é o que a detecta — mas a SPEC se contradiz entre M-26 e UT-10/M-27, e a
contradição é exatamente do tipo que produz o erro.

**Restrição de módulo, verificada nos poms, que torna a escolha obrigatória (não estilística):**

| Módulo | Dependências declaradas | Consequência |
|---|---|---|
| `access-control/impl` | `commons-api`, `commons-impl`, `access-control-api`, `identity-api`, `organization-api`, `company-api` | **Não** tem `document-api`. Não pode consultar domínio de pasta. |
| `document/api` | `commons-api`, `metadata-api` | Não tem `access-control-api`. |
| `document/impl` | `document-api`, `metadata-api`, `identity-api`, `access-control-api`, `organization-api` | Único lugar com os dois lados. |

Ou seja: o veto de VETO-1 só pode ser implementado em **dois** lugares, e ambos precisam ser
explicitados na SPEC:

1. `access-control/impl` · `NodeGrantServiceImpl.setInheritance` — exige **porta invertida nova**
   declarada em `access-control/api` e implementada em `document/impl` (o `document/impl` já
   implementa `NodeInheritanceReader`, ou seja, o padrão já existe neste repositório); **ou**
2. `document/impl` · `DocumentNodeInheritanceReader.setInheritPermissions` — a **última escrita
   efetiva** antes do banco. É o único ponto que é ponto de estrangulamento de fato: cobre o
   endpoint de hoje e qualquer chamador futuro, inclusive de script, sem depender de quem decisiona
   acima.

**Recomendação (não imposta):** opção 2, porque é o único ponto que sobrevive a um caminho de escrita
novo — que é exatamente a classe de defeito que R-12 e G-06 reconhecem. A opção 1 reintroduz a
dependência de "todo chamador lembrar de consultar o guard".

**Veredito sobre bypass:** com o contrato do RF-12 corretamente implementado, **não há bypass** — não
existe endpoint de `web` que escreva herança de pasta fora de `NodePermissionController`, nem
escrita de herança fora de `NodeGrantServiceImpl`/`DocumentNodeInheritanceReader`. E o veto na
serviço é o enforcement certo: não por papel, permissão, `@HasPermission` ou stage, que o dono
satisfaz (INV-02), e sim por **tipo de nó**, fail-closed. A escolha de veto no serviço está correta.

## 2. C-1 a C-6

| Condição | Status | Verificação |
|---|---|---|
| **C-1** (cláusula mais fraca que a da raiz) | ✅ **Resolvida** | RF-08 reescrito: `MANAGE` **nominal** do solicitante corrente, `company_user` e `app_user` `ACTIVE`, mesma empresa; "existência da linha" **proibido** textualmente; `companyUserId` vem de `CompanyContext`, nunca de request. INV-03 replica. Provada por **IT-37**. §0.2 registra a propriedade enfraquecida em forma normativa, como exigi. |
| **C-2** (porta de readiness) | ✅ **Resolvida** | M-06: `RootAccessStateReader.read(companyId, rootFolderId)` **não muda** — assinatura e semântica preservadas; reader novo, com nome e tipo próprios, para a interrogação por sujeito. M-05: **uma única** ocorrência da regra, sem duplicação entre `document` e `access-control` — elimina a duplicação que apontei. Provado por **IT-43** (o reader não aceita `CUSTOM`; `MANAGE` na raiz continua sendo a única condição do caminho legado). |
| **C-3** (as outras duas checagens) | ✅ **Resolvida** | RF-08 traz tabela com as três checagens: raiz-existe **DURA**, raiz-fechada **DURA**, `MANAGE` **RELAXADA** (só para o dono). INV-03b fixa. Provado por **IT-39** (ambos os casos, **mesmo para o dono**). |
| **C-4** (segunda raiz) | ✅ **Resolvido** | RF-13 + INV-19 + M-31 + IT-45/46/47 + IT-40 sem condicionalidade + G-01 como dupla defesa + dívida 12. Detalhe na seção 4. |
| **C-5** (`shareable` não existe) | 🟡 **Declarado satisfatoriamente, decisão ainda aberta** | M-12 declara as duas formas e exige decisão **antes** da implementação; dívida 10 registra que a dívida 6 permanece. Não é falha de segurança enquanto a decisão não for tomada — mas é decisão de schema, não de implementação, e precisa ser fechada no `PLAN.md` antes de RF-05/INV-04. Ver ressalva **R-4**. |
| **C-6** (motivo interno no corpo do 503) | ✅ **Resolvida** | RF-09 + §4.2: corpo com **código por campo** e mensagem neutra **fixa**, que não distingue "raiz ausente" / "raiz aberta" / "raiz sem `MANAGE`"; motivo vai para o **log** com request id e `company_id`. M-19 nomeia o componente (ainda `[A CONFIRMAR]` quanto ao advice). Provado por **IT-41**, com o contraste com um 503 genérico **sem** o código. A tela de 503 continua sendo exigência de **diagnóstico**, não de autorização — a SPEC não afirma o contrário. |

Nenhum dos seis permanece como falha de segurança.

## 3. As ITs que exigi — presença e força do critério

As **12** estão presentes em §6.2.1 (IT-33..IT-44). Verificação do critério, caso a caso:

| ID | Veredito exigido por mim | Na SPEC | Força |
|---|---|---|---|
| **IT-33** | recusa + `inherit_permissions` `FALSE` + admin 404 | ✅ idêntico | ✅ Prova o bypass: é a **única** IT que mede o estado **depois** da mutação pelo dono. |
| **IT-34** | recusa + `parent_id`/`path`/`depth` inalterados + `inherit=FALSE` + `MANAGE` do dono **continua existindo** | ✅ idêntico | ✅ A asserção "`MANAGE` continua existindo" é a que prova que `resetSubtreeGrants` não rodou — é a prova literal de B-2. |
| IT-35 | subpasta interna movível, dono mantém `MANAGE`, admin 404 | ✅ | ✅ Não-regressão de VETO-3 e de `resetInheritInFolders` em cadeia fechada. |
| IT-36 | `BLOCKED` / `REMOVED` / bloqueado global **não** obtêm readiness | ✅ + "pasta e documentos intactos" | ✅ |
| **IT-37** | grant removido (ou nunca criado) ⇒ **503** | ✅ | ✅ É a que distingue **grant nominal** de **existência da linha**. Sem ela, C-1 é uma afirmação sem prova. Ver ressalva **R-1** (falta o caso "rebaixado a `READ`"). |
| IT-38 | cross-tenant de readiness, par de claims inconsistente | ✅ (a) e (b) | ✅ Cobre o spoofing por `company_user_id` de outra empresa. |
| **IT-39** | (a) tenant sem raiz; (b) raiz aberta ⇒ **503** mesmo para o dono | ✅ | ✅ É a prova de C-3. Sem ela, INV-03b é decorativo. |
| **IT-40** | negada no serviço **e** barrada em banco | ✅ **não-condicional** na rev. 3 | ✅ Correto. A SPEC tem o cuidado de dizer que a prova da camada de banco é IT-45/IT-47, **não** IT-40 — está impedindo que uma IT de aplicação seja creditada como prova de invariante de banco. |
| IT-41 | código por campo; sem motivo interno; 503 genérico **sem** o código; motivo no log | ✅ | ✅ |
| **IT-42** | drift de estado: `inherit=FALSE`, não-compartilhável efetivo, **exatamente um** `MANAGE` cujo sujeito é o dono, `parent_id` = raiz da mesma empresa | ✅ | ✅ Detecta deriva de VETO-1/VETO-2 em produção. |
| IT-43 | reader não aceita `CUSTOM`; `noValidManage` para não-dono e para dono de outra área | ✅ | ✅ Prova de não-regressão de C-2/C-3 do ADR. |
| IT-44 | `EVERYONE` / `organization_group` / `company_user` externo, cada um explícito; `node_grant` inalterado; auditoria sem 500 | ✅ | ✅ |

**As quatro que eu destaco estão todas presentes e todas provam o que devem provar.** A advertência
de gate em §6.3 ("IT-05/IT-06 **não** são evidência de INV-02; o par obrigatório é
IT-05/06 + IT-33/34 + IT-42") é exatamente a correção de R-11 e está bem escrita.

**IT-45/46/47** (rev. 3) têm a propriedade certa: IT-45 escreve **direto no banco**, sem serviço,
"nenhum `catch` de aplicação pode converter a violação em sucesso, e nenhum caminho de aplicação
pode ser creditado por esta prova". IT-46 impede que a correção de C-4 quebre a provisão de raiz
(o pior resultado possível). IT-47 fixa o comportamento **não convergente** dos dois lados.

## 4. C-4 fechado pela migration — e o que o CHECK ainda deixa passar

**Sim, a decisão fecha o bloqueio de produção.** Verifiquei a forma vigente e o efeito:
`chk_root_parent` é `CHECK ((code = 'ROOT' AND parent_id IS NULL) OR (code = 'CUSTOM'))`
(`V20260910005__create_folders.sql:23`) — a segunda disjunta é satisfeita independentemente de
`parent_id`, como apontei. INV-19 inverte isso corretamente, e a escolha de **falhar alto nomeando a
empresa, sem convergir**, é a decisão certa: as três alternativas de reparo que a SPEC enumera
(reparentar, deletar, reclassificar) são todas escrita de estrutura com consequência de produto
diferente, e uma migration que escolhe por conta própria decide política de dados dentro de um
script. O G-01 permanece como dupla defesa, e a dívida 12 registra corretamente **por que** ela
permanece (detectar banco já violado e nomear a empresa), em vez de usar a existência do gate como
justificativa para adiar endurecimento — isso é a lição certa.

**O que o CHECK por si só ainda deixa passar — respondendo à sua pergunta diretamente:**

1. **Pasta `CUSTOM` órfã cujo pai foi deletado: impossível, e não é o CHECK que impede.** Verifiquei:
   `parent_id UUID REFERENCES folders(id) ON DELETE RESTRICT`
   (`V20260910005__create_folders.sql:14`). `RESTRICT` impede a órfã por deleção. Este item está
   fechado por outra_constraint que já existe — vale registrá-lo, porque a SPEC atribui a exclusividade
   estrutural ao CHECK e o leitor pode supor que o CHECK é o que impede órfã.
2. **Pai de outra empresa:representável, e o CHECK não cobre.** Uma pasta de `company_id = B` pode
   ter `parent_id` apontando para a raiz de `company_id = A`. Nada no schema amarra o par
   (`chk_root_parent` é de uma linha só; `uq_folders_company_parent_name` inclui `company_id` mas
   **não** valida o pai; `uq_folders_root` é por tenant). INV-19, como redigido, é
   `parent_id IS NULL ⇔ code = 'ROOT'` e **não diz nada sobre o pai ser do mesmo tenant**. A SPEC
   menciona a disjunção de dono (`owner_company_user_id IS NOT NULL ⇒ parent_id` = raiz da mesma
   empresa) como `[A CONFIRMAR]` **opcional** em RF-13 — e mesmo ela, se existisse, seria
  cross-table (um `CHECK` não expressa referência a outra linha), portanto exigiria FK composta
   `(company_id, parent_id) → folders(company_id, id)` ou trigger.
   **Gravidade: média.** A projeção é escopada por `company_id` e o `AclChainBuilder` busca
   (`companyId`, ids) e filtra por empresa do sujeito, então não encontrei caminho de vazamento de
   dados por esse vetor. O que ele quebra é a **promessa de unicidade estrutural** — a premissa de
   que a árvore tem uma âncora por tenant — e o `path`/`depth` herdados de um pai de outra empresa.
   Hoje a defesa é **só de gate** (G-01/IT-42 exigem `parent_id` = raiz da mesma empresa para a área
   pessoal), que é a mesma família de dívida 10 (`shareable`) e dívida 11. **Não é bloqueante**;
   é a mesma classe de achado que eu classifiquei como "detectado, não impedido", e o registro
   honesto é exigível. Ver ressalva **R-2**.

## 5. ITs adicionais que eu exigiria

**Obrigatória, bloqueante de release — IT-48.** A lacuna real que resta na matriz: **todas** as ITs
de veto (IT-33, IT-34, IT-35, IT-44) são **de ponta a ponta**, pelo `MockMvc`. Nenhuma prova que o
veto mora no **domínio** e não na camada web. Um veto implementado no advice/controller — que é
exatamente o que RF-12 proíbe ("não em componente de web") — **passaria** IT-33/IT-34, porque o
endpoint devolveria 403. E as UT-10/UT-11 testam a *classe do guard* em isolamento, o que **não**
prova que o caminho de produção a invoca. Como o bypass de VETO-1 está em outro módulo
(`access-control`), e §1.2 mostra que o ponto de entrada é uma decisão não forçada pela SPEC, a
classe de bypass "veto na camada errada" está **descoberta por nenhum teste**.

> **IT-48** — Chamar o serviço/porta **diretamente**, sem `MockMvc` e sem camada web:
> (a) `NodeGrantService.setInheritance(companyId, FOLDER, areaId, true, actor)` ⇒ recusado e
> `folders.inherit_permissions` continua `FALSE`; (b) `FolderService.move(areaId, destinoGravavel)` ⇒
> recusado, `parent_id`/`path`/`depth` inalterados, `MANAGE` do dono presente;
> (c) `NodeInheritanceReader.setInheritPermissions(companyId, FOLDER, areaId, true)` — a última
> escrita, se for o ponto escolhido ⇒ recusado.
> As asserções de estado **por leitura direta no banco** (ou por repositório fora do serviço sob
> teste), nunca pelo corpo da resposta.

A mesma exigência vale para as asserções de estado de **IT-33/IT-34**: `inherit_permissions`,
`parent_id`, `path`, `depth` e a existência do `MANAGE` do dono precisam ser lidos **fora** do
caminho exercitado, para que uma resposta mentirosa não produza verde.

**Exigência de caso, não de IT nova — IT-37 ganha um terceiro caso:** `MANAGE` do dono **rebaixado
para `READ`** (em vez de removido) ⇒ **503**. É a variante mais provável de um bug de implementação
da cláusula de C-1 (comparar `!= null` em vez de `isAtLeast(MANAGE)`) e nenhuma IT atual a pega.
Ver ressalva **R-1**.

**Gate, não IT de comportamento — IT-49:** em G-01, acrescer a verificação de que **nenhum nó de
`folders`, de qualquer tipo**, tem `parent_id` apontando para nó de outra `company_id`. A query é
barata, a contagem é exata, e é a única forma de nomear a empresa quando esse estado já existir em
ambiente degradado — que é a mesma justificativa que a dívida 12 dá para a checagem de
`parent_id IS NULL`. Cobre a lacuna 4.2 acima.

**Gate, não IT de comportamento — IT-50:** o gate G-01 passa a afirmar a exclusividade de
`parent_id IS NULL` **globalmente** (qualquer `code` não-raiz, em qualquer tenant), e não apenas
para linhas com `owner_company_user_id`. A SPEC já escreve isso em G-01 rev. 3; registro apenas que
é **gate**, não IT de aplicação — a prova de aplicação é IT-45. Sem essa separação, um gate é
creditado como prova de invariante de banco, que é a mesma confusão que R-11 registrou.

## 6. Ressalvas objetivas

| # | Ressalva | Condição |
|---|---|---|
| **R-1** | **IT-37 tem dois casos; falta o rebaixamento de `MANAGE` para `READ`.** | IT-37 passa a ter **três** casos explícitos: (a) sem grant; (b) grant removido; (c) `MANAGE` rebaixado para `READ`. Todos ⇒ **503 `ROOT_REPAIR_REQUIRED`**. Sem (c), a C-1 pode ser implementada como "existe grant" e passar. |
| **R-2** | **`parent_id` de outra empresa continua representável**, e INV-19 não o cobre; a defesa é só de gate. | Registrar na SPEC que essa lacuna é **detectada e nomeada por G-01 (IT-49)** e **não impedida em banco**, na mesma forma da dívida 10 e da dívida 11. Se o `PLAN.md` quiser fechá-la em banco, o meio é FK composta `(company_id, parent_id) → folders(company_id, id)` (exige índice único em `(company_id, id)`) — e, nesse caso, um teste de banco no formato de IT-45. **Não** bloquear por isto. |
| **R-3** | **M-26 contradiz UT-10/M-27 e §1.2:** o guard é indicado em `FolderServiceImpl`, que **não** está no caminho de escrita da herança. | M-26 (ou M-27) **tem de nomear o ponto de entrada de VETO-1** explicitamente, com uma das duas formas da seção 1.2, e declarar a restrição de módulo que a força (`access-control/impl` não depende de `document-api`; o veto ou vira porta invertida, ou vai para `DocumentNodeInheritanceReader.setInheritPermissions`). Sem isso, a implementação literal de M-26 satisfaz a SPEC e **não fecha B-1**. Não é falha de segurança da SPEC (o contrato de RF-12 e UT-10 a cobrem); é contradição interna que precisa ser desfeita antes do `PLAN.md`. |
| **R-4** | **C-5 continua decisão aberta**, e a dívida 10 descreve corretamente que o atributo de não-compartilhável é *detectado por G-01, não impedido*. | Fechar a decisão coluna-vs-derivado no `PLAN.md` **antes** de implementar RF-05/INV-04. Se for **coluna**, a restrição de banco amarra `owner_company_user_id IS NOT NULL ⇒ shareable = FALSE`. Se for **derivado**, G-01 e IT-42 precisam ser reescritos para afirmar a **derivação** (e não uma coluna que não existe), sob pena de o gate consultar coluna inexistente. |
| **R-5** | **As ITs de veto não provam o estágio de permissão em que rodam.** | §9 item 10 está aberto (estágio do ambiente alvo). Registrar no `PLAN.md` **qual estágio** o perfil de IT usa, e rodar IT-33/IT-34 explicitamente com `ATLAS_ACL_L1_STAGE=B` (o estágio em que `FOLDER_WRITE`/`FOLDER_MOVE` chegam a `COMPANY_MEMBER`). Não é para provar reachability — é para a IT provar que o veto **não** depende do estágio, que é o que UT-11 afirma. |

**Observação menor, não é ressalva de segurança:** o **Degrau 4** do rollback (§10.2) descreve a
remoção da coluna de dono e do índice, e fala em perda de dado. Isso é correto para M-12, mas a
**reversão de M-31 é independente e sem perda** (relaxar o CHECK endurecido; se não houver linha
violadora — e após a migration não pode haver — é reversão limpa). Nenhum degrau de rollback nomeia a
reversão do endurecimento do CHECK. Convém nomear, porque R-16 é o risco de maior impacto da rev. 3
(uma restrição que rejeite a própria raiz) e o operador precisa saber como desfazê-la.

## 7. O que este addendum **não** reabre

- **R-1** (exceção de readiness por owner) permanece **aceitável**, com o registro normativo de §0.2
  e o Degrau 3 como primeira resposta. **A recomendação do arquiteto não é ressuscitada** — é decisão
  de produto com risco aceito, e minha assinatura nesta rev. 3 é a mesma da rev. 1: a decisão é
  defensável.
- **R-3** permanece rebaixado a **Baixa** (o guard de escrita exige `MANAGE` efetivo antes de
  `replaceAll`, e o admin não o tem porque a cadeia fecha no nó). A SPEC parou de apresentar
  "vazamento de toda a área pessoal" como Prob. Média — está correto.
- **Dívida 5** (retenção/purga de membership `REMOVED`) continua sendo **pendência bloqueante de
  produção** por falta de dono de produto nomeado. Não é falha de segurança e não afeta o veredito
  técnico; afeta o go-live.
- **Correção do ADR-022** (§9 item 11) permanece **pré-requisito de implementação** de RF-13, e
  concordo com o motivo: RF-13 existe porque a rev. 1 aceitou a frase do ADR como premissa, e um
  ADR que continua afirmando a garantia induz o leitor a dispensar a migration. A regra de §0.3
  ("nenhuma invariante desta SPEC pode ser justificada por uma frase do ADR") é a lição correta e
  deve ser generalizada.

## Handoff Report

**Status**: success

**Objective Achieved**: revalidei a SPEC-022 rev. 3 contra o código real e respondi às 6 perguntas;
veredito **aprovado com ressalvas**; B-1 e B-2 confirmados fechados pelo contrato de veto, com uma
contradição interna de ponto de entrada a desfazer antes do `PLAN.md`.

**Files Created**: `.spec/backend/document/SECURITY-REVIEW-022-ADDENDUM-rev3.md` — este addendum.

**Files Modified**: nenhum. Nenhum código, migration, teste, SPEC, ADR, parecer anterior,
`.agents/rules/` ou `workflow-state.json` tocado.

**Validation**: pass — leitura de `NodePermissionController:83-97`,
`PermissionEndpointSupport:76-79`, `NodeGrantServiceImpl:129-158`,
`NodeInheritanceReader` (`access-control/api`), `DocumentNodeInheritanceReader:48-111`,
`FolderServiceImpl:431-510` (`doMove`, `resetSubtreeGrants`),
`FolderRepository:218-223` (`resetInheritInFolders`, único chamador em `FolderServiceImpl:506`),
`DocumentEntity`/`FolderEntity` (campo `inheritPermissions`), poms de `access-control/{api,impl}`,
`document/{api,impl}`, e `V20260910005__create_folders.sql` (linhas 14, 23, 28).

**Errors**: a ferramenta `write` não está disponível nesta sessão; o arquivo foi gravado por heredoc
via shell. Conteúdo idêntico ao pretendido.

**Scope Deviations**: não escrevi código, migration nem teste, conforme instrução. A IT-48 é
especificada por cenário e veredito exigido, sem implementação.

**Key Interfaces Introduced**: nenhum (parecer). As duas formas possíveis de ponto de entrada para
VETO-1 estão descritas na seção 1.2 para decisão do `PLAN.md`.

**Patterns Established**: (a) **o ponto de estrangulamento de uma escrita é a última escrita efetiva,
não o serviço que parece dono do agregado** — `setInheritance` é decidido em `access-control/impl`
e gravado em `document/impl`, e o serviço "de pastas" não está no caminho; (b) **veto de nó
estrutural é fail-closed e por tipo de nó**, e sua prova de residence é uma IT que chama o serviço
**sem** a camada web, porque veto em advice/controller passa em toda IT de ponta a ponta.

**Assumptions**: que o perfil de IT roda com o estágio de permissão mais permissivo; a SPEC deixa
aberto (§9 item 10) e a resposta não muda a arquitetura da correção, só a força da prova.

**Warnings**: R-3 é a de maior risco de execução desta revisão — a implementação literal de M-26
satisfaz a SPEC e não fecha B-1. As ITs de ponta a ponta pegam, mas só se **rodarem**; o gate de
release §6.3 já as lista como obrigatórias, e é isso que deve ser preservado. A de maior risco
silencioso é R-2: pai cross-tenant é representável e não é impedido em banco.

