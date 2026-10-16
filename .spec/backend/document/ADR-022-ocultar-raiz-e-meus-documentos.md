# ADR-022 — Ocultar a raiz física e introduzir "Meus Documentos" (área pessoal por usuário)

**Data**: 2026-09-28 · **Revisão**: **2** · **Status**: aceito (papel apenas — nenhum código, migration ou teste muda neste batch)
**Escopo**: bounded context `document` (árvore de pastas) + `access-control` (portas de raiz, escrita de herança) + `identity` (evento de onboarding)
**Batch**: documentação. D2 abaixo é explícito: **zero código**.

## Histórico de revisões

| Rev | Data | Origem | O que mudou |
|---|---|---|---|
| 1 | 2026-09-28 | Escrita inicial a partir das decisões D1–D6 | Alternativa P-3 afirmava que `chk_root_parent` **garante** a exclusividade de `parent_id IS NULL`; a exclusividade aparecia como consequência de schema, e o gate de estado era o que fechava o resto |
| **2** | 2026-09-28 | **`SECURITY-REVIEW-022` (achado C-4) e `SECURITY-REVIEW-022-ADDENDUM-rev3.md` / `-CONFIRMATION-rev4.md`**, à luz da `SPEC-022` **revisão 4** | **Correção 1 — a premissa de exclusividade da raiz é removida.** A revisão 1 afirmava, como fato dado, que `chk_root_parent` impede `parent_id IS NULL` fora da raiz. **Não impede**: a forma vigente é `CHECK ((code = 'ROOT' AND parent_id IS NULL) OR (code = 'CUSTOM'))` (`V20260910005__create_folders.sql:23`) e a segunda disjunta é satisfeita **independentemente de `parent_id`**. Uma "segunda raiz" é, portanto, representável. **Correção 2 — a garantia volta, por migration e não por constraint**, conforme a decisão do responsável técnico (Q-8=(a)): nova **RF-13 / INV-19** na SPEC, com comportamento **fail-closed sobre dado violador**. Reclassificação de todas as colisões com a numeração do parecer (**B-1, B-2, C-4, C-5, C-6, R-2**), acréscimo das colisões não vistas na revisão 1, atualização de §3.1, §3.2, §8 e §9, e registro de que a decisão de projeção e o contrato da área pessoal foram **revalidados** pelo parecer |

> ### 🔴 A revisão 1 deste documento **não deve ser lida** para a garantia de exclusividade da raiz
>
> Onde a revisão 1 afirmava que a exclusividade de `parent_id IS NULL` **já** era garantida por
> `chk_root_parent` — em especial na alternativa **P-3** e nas consequências correspondentes —, a
> afirmação é **tecnicamente falsa** e está substituída por **§5.5** e pela colisão **C-4** desta
> revisão. Concretamente: a segunda disjunta da restrição vigente é satisfeita
> **independentemente de `parent_id`**, logo uma pasta `CUSTOM` com pai nulo **passa** a
> restrição, e uma "segunda raiz" é representável. A garantia passa a ser **estabelecida por
> migration** (RF-13/INV-19, §5.5.3) — o que a torna **mais forte**, e o que torna a migration
> **pré-requisito** em vez de melhoria.

**Por que a correção é pré-requisito, e não melhoria de redação:** a revisão 1 da SPEC aceitou a frase
deste ADR como premissa, e a `SPEC-022` §0.3 fixou a regra decorrente — *nenhuma invariante pode ser
justificada por uma frase do ADR; quando a invariante for sustentada por restrição de banco, é preciso
citar a **forma** da restrição e a **migration** que a estabelece*. Um ADR que continua atribuindo a
garantia a `chk_root_parent` induz o leitor a concluir que a invariante já é respeitada e a **pular a
migration**. Por isso a correção é pré-requisito de implementação de RF-13 e não cabe como ajuste de
redação.


> **Nota de escopo (H3.6 / Delta Specs).** O projeto mantém ADRs como seções `### ADR-0NN` dentro das
> SPECs (`.spec/backend/<contexto>/SPEC.md`). Este arquivo é um documento autônomo em
> `.spec/backend/document/` e **precisa ser mesclado na SPEC do contexto `document` pelo
> `sdd-compiler` na Fase 5 (Archive)**. A entrada correspondente de Delta Specs deve ser criada em
> `TASKS.md` do batch de implementação.

---

## 1. Contexto

O tenant tem hoje uma **linha física de raiz** por empresa em `folders`:

- `code = 'ROOT'`, `parent_id IS NULL`, `depth = 0`, `name = 'Raiz'`, `path = '/<rootId>/'`,
  `inherit_permissions = FALSE`;
- unicidade garantida por `uq_folders_root ON folders(company_id) WHERE code = 'ROOT'`;
- `chk_root_parent` exige `(code='ROOT' AND parent_id IS NULL) OR code='CUSTOM'`.

> ⚠️ **Correção 2 (revisão 2 deste ADR).** A terceira linha descreve a **forma** da restrição, e a forma
> é fiel — mas ela **não** produz o efeito que a revisão 1 deste ADR lhe atribuía. A segunda disjunta
> (`code = 'CUSTOM'`) é satisfeita **independentemente de `parent_id`**, logo uma pasta `CUSTOM` com
> `parent_id IS NULL` **passa** a restrição. Ou seja: hoje **`parent_id IS NULL` não é exclusivo da raiz**
> e uma "segunda raiz" é representável. Isto não é uma leitura especulativa: é a colisão **C-4** desta
> revisão, verificada contra `V20260910005__create_folders.sql:23`. A garantia volta a ser verdadeira —
> **por migration, e não por restrição já existente** (decisão do responsável técnico, §5.5).

Essa linha **não é UI**. Ela é a âncora de três contratos internos já produtores e testados:

1. **Herança de ACL** — `AclChainBuilder`/`AclContextAssembler` montam a cadeia de ancestrais a
   partir de `folders.path` + `inherit_permissions` reais; a raiz é o último elo e, fechada
   (`inherit=false`), trunca a caminhada.
2. **Readiness** — `requireReadableRoot` em `FolderServiceImpl` e `DocumentServiceImpl` valida,
   em toda leitura, que a raiz existe, está fechada e tem um grant `MANAGE` válido
   (`RootAccessStateReaderImpl` → `RootAccessState.noValidManage()`). Falha = `503
   ROOT_REPAIR_REQUIRED`.
3. **Orçamento de escrita** — `ROOT_CANNOT_CONTAIN_DOCUMENTS` (`DocumentServiceImpl.requireParentFolder`)
   impede documento direto na raiz, e `RootImmutableException` impede renomear/mover/excluir a raiz.

Essa infraestrutura foi custosa: o P0 `acl-seed-tenant-no-root` custou a porta
`TenantRootProvisioner` (`company/api` + `access-control/impl` sobre o `RootFolderWriter`), o
listener `TenantAdminRootGrantListener` (`Propagation.MANDATORY`, idempotente por
`processed_event`), a migration `V20260927001__converge_tenant_roots.sql`, o gate
`TenantRootProvisioningGateIT`, a convergência pós-seed e a imutabilidade (`RootClosedIT`).

**O problema de produto** é que essa linha aparece na UI como uma pasta comum chamada "Raiz", o que
não comunica nada ao usuário e ocupa o primeiro item de toda listagem/árvore. E falta o conceito de
**área pessoal**: cada usuário do tenant deveria ter uma pasta "Meus Documentos" onde só ele enxerga.

**Restrição herdada do P0**: qualquer provisionamento de pasta por tenant **tem de ser transacional e
anterior à tela**, nunca lazily no primeiro acesso — foi exatamente a classe de falha que gerou o P0
(tela mostrava 503 sem caminho de recuperação).

---

## 2. Decisões do usuário (2026-09-28) — não reabertas, apenas justificadas

| # | Decisão | Justificativa (por que ela fecha bem com o código real) |
|---|---------|-------------------------------------------------------|
| **D1** | A raiz **continua sendo linha física**, mas **oculta**: nunca aparece em listagem/árvore. Contrato interno de ACL, herança e readiness **não muda**. | É a única opção que preserva `AclChainBuilder` (cadeia termina na raiz), `requireReadableRoot` (readiness por `RootAccessStateReaderImpl`) e `RootClosedIT` sem uma única alteração. Se a raiz sumisse fisicamente, a cadeia de herança perderia o elo de truncamento e o readiness perderia o único ponto de interrogação do tenant — e o gate `TenantRootProvisioningGateIT` (que exige `folders.code='ROOT'` para **toda** empresa) passaria a falhar em 100% dos tenants. |
| **D2** | Entrega atual = **só documentação**. Zero código. | Mantém o ADR reversível: nenhuma escolha de schema já foi aplicada, e o time de implementação decide com o diff real na mão. |
| **D3** | "Meus Documentos" nasce **no mesmo caminho transacional do onboarding** do usuário. **Nunca** lazily no primeiro acesso à tela. | O onboarding já tem **um único helper** (`CompanyUserServiceImpl.publishTenantAdminAssignedIfNeeded`) acionado por **4** produtores, e o consumidor é síncrono + `MANDATORY` + idempotente por `processed_event`. Reaproveitar essa malha dá transação, fail-closed (falha do consumidor rola a membership) e idempotência **de graça** — e é literalmente a lição do P0. |
| **D4** | Na UI o usuário cadastra pastas **escolhendo a pasta de destino**; a raiz pode não existir visualmente. | `FolderServiceImpl.create(name, parentId)` já aceita `parentId` explícito e resolve `null → loadRoot(companyId)`. Escolher destino na UI é o caminho que **não** exige o id da raiz, que o cliente não deve conhecer. |
| **D5** | "Meus Documentos": rótulo **exibido** fixo, mas a detecção é por **`owner`/`company_user_id`**, **nunca por nome**. | `folders` já tem `created_by UUID REFERENCES app_user(id)` — mas `created_by` é `app_user`, não `company_user`, e `ON DELETE SET NULL`: **não serve** como identidade estável do dono (colide quando o usuário é removido e a linha perde o vínculo). Detecção por nome é frágil e colide com `uq_folders_company_parent_name` (ver §7, colisão C-2). Detecção por `company_user_id` em coluna própria é estável, indexável e imune a renomeação. |
| **D6** | Visibilidade: **só o dono**. Admin **não** vê por padrão. `shareable=false` é o **único** enforcement desse tipo na plataforma: a API de compartilhamento recusa grant com sujeito ≠ dono, e **herança de cima NÃO entra**. | A cadeia atual (`AclChainBuilder.assemble`) já resolve "cadeia fecha no primeiro `inherit=false`": uma pasta pessoal com `inherit_permissions = FALSE` **não recebe nada** de `node_grant` do admin na raiz. O `NodePermissionResolver` só faz `max()` sobre os nós que participam da cadeia. Então "isolamento total" é **um booleano**, não um motor novo. Falta apenas a recusa no caminho de escrita de grant — e esse caminho (`PermissionApplicationServiceImpl.replaceAll` → `AclManageGuard.requireManage`) é o **único** que writes `node_grant` para subjects externos. |

---

## 3. Decisão detalhada

### 3.1 Onde mora o filtro de ocultar a raiz — **Ponto único: a projeção de service layer**

**Escolha: (a) — filtro no service layer, dentro da projeção, nunca no repositório cru e nunca só no mapper web.**

> **Revalidado na revisão 2 (confirmação do `security-engineer`, `SECURITY-REVIEW-022-CONFIRMATION-rev4.md`).**
> A decisão de projeção **se manteve integralmente**: a SPEC rev. 4 mantém `ProjectionStep` como ponto
> único do filtro, e o parecer não pediu revisão dela. O que fica **revalidado e escrito** é o custo
> honesto que o ponto impõe: excluir a raiz do conjunto de candidatos **depois** da ACL mantém a contagem
> exata (o `visible` já a exclui, logo `total` já está certo) e mantém `consumed`/orçamento intacto, ao
> preço de **gastar 1 dos 1.000 candidatos** do orçamento B7.1 com uma linha que sempre morre. Isso é
> **1/1000**, é preferível a mexer na ordem total `(depth, name, id)` — que é a garantia anti-duplicata
> — e é o preço correto: um tenant pesado estoura o orçamento com 1 candidato a **mais** do que hoje,
> nunca a menos. A revalidação **não** muda a decisão, ela a **confirma e a precifica**.

#### Por que não (b) — coluna nova `visibility` / `hidden` / `is_system` em `folders`

Rejeição explícita, em quatro pontos:

1. **Estado que ninguém consulta diverge.** A raiz já é identificável por um fato que **todo** o
   código respeita: `code = FolderCode.ROOT`. Um predicado derivado desse valor tem **zero** chance
   de divergir. Uma coluna adiciona uma **segunda fonte de verdade** para o mesmo fato, e as duas
   divergem no primeiro `UPDATE` manual, no primeiro seed novo e no primeiro restore de dump — e o
   custo de um bug desse é a raiz **aparecendo na UI** de novo, que é exatamente o defeito que o ADR
   elimina.
2. **A coluna é inútil para o único outro caso que existe.** Não há hoje nenhuma outra pasta
   sistêmica. Uma coluna booleana com um único `TRUE` no mundo é `code = 'ROOT'` reescrito.
3. **Custa gate de schema sem retorno.** `SchemaAlignmentTest` (Surefire, TD-01) compara cada
   `@Column` de `*Entity` com as migrations. Adicionar coluna = migration nova + entity + gate, para
   codificar um predicado que já é confiável.
4. **Destrai a mutabilidade futura.** Com coluna, "tornar a raiz visível" passa a ser um
   `UPDATE folders SET hidden=FALSE WHERE code='ROOT'` — um caminho de escrita de verdade, do tipo
   que a regra "convergência é dado, nunca self-heal em runtime" (`RootClosedIT`) existe para
   proibir. Com predicado, é uma mudança de leitura, revertível e auditável no diff.

#### Por que não (c) — só na camada web (mapper/DTO)

1. **Contagem fica errada.** `FolderServiceImpl.toPage` usa `items.size()` como total — o total é o
   tamanho **exato** do conjunto visível depois da projeção ACL, por invariante B7.1. Filtrar a raiz
   só no DTO devolve `totalElements` = N+1 com N itens no `content`. O `DataTable` do frontend
   paginaria com um total fantasma e a página final apareceria vazia.
2. **Vaza por qualquer outro consumidor.** `FolderTreeNode` (F3), `breadcrumb` (F9) e
   `documentsInFolder` (F10) têm contratos próprios. Um filtro só no `FolderResponseDTO` não cobre
   `FolderTreeNodeDTO` — a árvore continuaria **com a raiz como nó raiz**, que é a pior das formas
   do defeito (a raiz não é um item de lista que o usuário ignora, é o **ancestral sintético** de
   toda a hierarquia).
3. **Não é fail-closed.** A regra do projeto é que a ausência de snapshot responde 503, nunca
   parcial. Um filtro cosmético no mapper é o oposto: esconde a linha mas mantém a contagem e a
   paginação inconsistentes — um estado parcial, que é justamente o que a projeção prefere falhar.

#### Onde EXATAMENTE aplicar (o "ponto único")

O filtro entra em **um único lugar por projeção**, como passo do `ProjectionStep` já existente —
o mesmo objeto que hoje faz `filterByLevels` / `resolveFolderLevels`. Concretamente, a mudança é
um predicado `isHiddenStructuralRow(entity)` aplicado:

- em **`FolderServiceImpl`** → `folders.filter` (F2), `folders.children` (F8), `folders.tree` (F3),
  `folders.breadcrumb` (F9);
- em **`DocumentServiceImpl`** → apenas onde a raiz poderia aparecer como linha, o que hoje **não
  ocorre** (`documents` não tem linha raiz; `ROOT_CANNOT_CONTAIN_DOCUMENTS` impede). Ainda assim, o
  predicado é o mesmo para que a lista de documentos nunca exiba um documento cuja única âncora
  estrutural seja a raiz.

**Por que todo chamador passa por ele:** o filtro **não** é aplicado no `FolderRepository`. O
repositório tem hoje **dois-Tráfego** de dados com requisitos opostos:

- **Projeção (paginado, orçado, ACL):** `findCompanyWindow`, `findChildrenWindow`,
  `findSubtreeWindow` + os probes `has*CandidateBeyond` — a resposta entra em `scanProjected`, que
  consome janelas de 100, fecha em 10 janelas / 1.000 candidatos, tem deadline, e exige ordem total
  (`depth, name, id`) para não duplicar nem omitir.
- **Cascata (não é projeção):** `findSubtree`, `findSubtreeIdsRecursive`, `updateSubtreePaths`,
  `resetInheritInFolders`, `lockOrderedForUpdate` — usadas por `move` e `delete`.

Se o filtro entrasse no repositório, `findSubtree` perderia a raiz da cascata e `move`/`delete`
passariam a operar em=subárvore órfã. Filtrar no repositório **quebra o move**. Por isso o filtro é
**pós-candidato, pós-ACL, dentro do `ProjectionStep`** — o mesmo lugar onde a visibilidade por
permissão já é decidida, e onde a raiz, tendo `MANAGE` só para o admin, já sobrevive hoje.

**Custo honesto que este ponto impõe:** excluir a raiz do conjunto de candidatos **depois** da ACL
mantém a contagem exata (o `visible` já a exclui, logo `total` já está certo) e mantém o
`consumed`/orçamento intacto — mas **gasta 1 dos 1.000 candidatos** do orçamento com uma linha que
sempre morre. Isso é aceitável (1/1000) e é preferível a mexer na ordem total da janela, que é a
garantia anti-duplicata. Se a lista de um tenant pesado estourar o orçamento, o orçamento estourará
com 1 candidato a mais do que hoje — **não** com menos.

**Regra derivada, para a SPEC:** `FolderRepository` **não** ganha nenhum método novo de listagem e
**nenhuma** query nova de raiz. `findRootByCompany` continua sendo **a única** leitura de `code='ROOT'`
por id, e ela é usada exclusivamente pelos caminhos **estruturais** (`loadRoot`,
`requireReadableRoot`, `requireParentFolder`, cascade), nunca por projeção.

**Contrato interno preservado, explicitamente:** `requireReadableRoot` continua chamando
`loadRoot` + `rootAccessStateReader.read(...)` em **todas** as leituras, inclusive as projeções que
agora escondem a raiz. Ou seja: o gate continua respondendo `503 ROOT_REPAIR_REQUIRED` para um tenant
quebrado, **mesmo que** a raiz não seja mais exibida. Esconder a linha **não** desliga o readiness —
se desligasse, o `TenantRootProvisioningGateIT` perderia o único alarme que ele tem.

---

### 3.2 Contrato de "Meus Documentos"

#### 3.2.1 Estado da pasta pessoal — três fatos, e apenas três

> **Revalidado na revisão 2.** O contrato de **três fatos** — `owner` (dono), `shareable` (não
> compartilhável) e `inherit` (sem herança de cima) — **se manteve**, e o parecer o confirmou item a item
> (a disjunção de dono em `company_user`, `shareable` como enforcement único, `inherit_permissions = FALSE`
> fechando a cadeia). O que mudou de status é a **forma** do atributo de não-compartilhável: ele
> **não existe no schema** e a escolha entre coluna e predicado derivado está **aberta** — ver colisão
> **C-5** desta revisão. A porta de escrita da área pessoal continua em `document/api`
> (`PersonalFolderProvisioner`), com a mesma justificativa de fronteira de módulo.

Uma pasta é "Meus Documentos" de `company_user` U quando, e **somente** quando:

| Fato | Expressão | Justificativa |
|------|-----------|---------------|
| **Dono** | `folders.owner_company_user_id = U.id` (`company_user.id`, **não** `app_user.id`) | `company_user` é a identidade **de tenant**; `app_user` é global. Um usuário em dois tenants tem **um** `app_user` e **dois** `company_user`. `created_by` já existente é `app_user.id` com `ON DELETE SET NULL` — perde o vínculo e não serve (D5). |
| **Não compartilhável** | `folders.shareable = FALSE` | Enforcement único de D6. Falso por default para linhas sistêmicas; o default **verdadeiro** para o resto da árvore é o que mantém o comportamento atual de todo o tenant. |
| **Sem herança de cima** | `folders.inherit_permissions = FALSE` | Esta é a linha que **implementa** "herança de cima NÃO entra", sem código novo: `AclChainBuilder.assemble` com `closed = true` encerra a cadeia no próprio nó. Admin com `MANAGE` na raiz **não** alcança a pasta pessoal. |

**`code` da pasta pessoal: `CUSTOM`.** Um valor novo (`PERSONAL`) no enum `FolderCode` **quebraria**
`chk_root_parent`, que só admite `('ROOT','CUSTOM')`, e exigiria `ALTER TABLE ... DROP/ADD
CONSTRAINT` em migration — sem ganho: a distinção já está em `owner_company_user_id IS NOT NULL`.
**Rejeitado.**

**`parent_id` = a raiz física do tenant.** É a única forma de a pasta pessoal estar dentro do
materialized path (`/rootId/personalId/`) sem duplicar a árvore, e é o que permite que
`path`, `depth=1`, `AclContextAssembler.chainFromPath` e `findSubtree` funcionem **sem nenhum código
novo**. Custo: a pasta pessoal é filha de uma linha invisível — ver colisão **C-5** (breadcrumb, revisão 1) e,
para a fragilidade estrutural dessa âncora, a colisão **C-4** da revisão 2.

#### 3.2.2 Unicidade — **índice único parcial**, e por que não só por transação

Comparação explícita das três opções:

| Opção | Veredito |
|-------|----------|
| **Só por transação** (SELECT-then-INSERT dentro da tx) | **Rejeitada.** `SELECT` sem `FOR UPDATE` sobre um índice que ainda não existe não serializa nada: duas memberships ativadas concorrentemente (o mesmo `accept` em dois dispositivos, um retry de HTTP, dois admins clicando "criar") leem "não existe" e as duas inserem. O `uq_folders_company_parent_name (company_id, parent_id, name)` segura o **mesmo nome**, mas **não** impede duas linhas de dono diferente com o **mesmo nome** se o nome for derivado do usuário (§7, C-2). Resultado silencioso: dois "Meus Documentos" para a mesma pessoa, e o `filter` da UI mostrando os dois. **A constraint de banco é a única barreira que sobrevive a retry, a concorrência e a Future Race com o próximo batch.** |
| **`CHECK` (ex.: `CHECK (owner_company_user_id IS NULL OR parent_id = <raiz>)`)** | **Rejeitada como mecanismo de unicidade** — `CHECK` não expressa "no máximo uma linha"; ele valida **cada** linha. Serve para invariantes de **linha** (o `parent_id` tem de ser a raiz do mesmo tenant), não de **conjunto**. Manter como invariante complementar, se desejado. |
| **Índice único parcial** | **Escolhida.** `UNIQUE (company_id, owner_company_user_id) WHERE owner_company_user_id IS NOT NULL`. É a mesma técnica que **já está em produção** na plataforma: `uq_folders_root ON folders(company_id) WHERE code='ROOT'` e `uq_node_grant_user/group/everyone`. Coerência com o padrão existente vale mais que a novidade. |

**VIÁVEL sem tocar o contrato de ACL? SIM, integralmente.** A escolha é **aditiva e ortogonal**:

- `node_grant`, `AclChainBuilder`, `AclGateImpl`, `NodePermissionResolver`, `RootAccessStateReaderImpl`,
  `AclManageGuard` — **nenhuma linha muda**. Nenhum desses componentes consulta `folders` exceto
  `AclContextAssembler` (via `FolderEntity`, para `path` + `inherit_permissions`, ambos já
  existentes) e `RootAccessStateReaderImpl` (que lê `f.code='ROOT'` — continua verdadeiro).
- `folders.owner_company_user_id` é lida por **um** componente novo de escrita/provisão e por
  **um** predicado de leitura (a área pessoal). Nenhum componente de ACL precisa conhecê-la.
- Nenhuma query ACL muda de forma, de índice ou de plano. O `AclChainBuilder` continua montando a
  mesma cadeia; o que muda é **o valor** de `inherit_permissions` na linha nova.

**O que precisa ser declarado para o time, porque é a parte não-óbvia:** `inherit_permissions =
FALSE` numa pasta pessoal **ativa `requireLastManage`** em `PermissionApplicationServiceImpl` — toda
substituição de grants num nó fechado precisa **reter** um `MANAGE`, e
`requireAnotherManageOnClosedNode` impede remover o último `MANAGE` sem outro. Ou seja: `shareable =
false` e "só o dono" são **duas regras diferentes** e ambas precisam ser implemented:
a primeira no `replaceAll` (recusar sujeito ≠ dono), a segunda é consequência do
`inherit=false` + um único grant `MANAGE` para o dono. **A segunda sai de graça; a primeira exige
mudança no `PermissionApplicationServiceImpl`.**

#### 3.2.3 Detecção por `owner`, e o que isso implica para o `filter` da UI

`FolderServiceImpl.filter` (F2) hoje devolve **todas** as pastas do tenant que o sujeito consegue ler.
Com a área pessoal criada, um usuário passa a ver **a própria** pasta pessoal nessa lista — o que é
correto (é o conteúdo dele) mas **é uma decisão de produto, não de ACL**: a pasta pessoal do usuário
é conteúdo pessoal e não debería se misturar ao grid "todas as pastas da empresa".

Recomendação para a SPEC: o filtro de listagem **não** muda (a pasta pessoal continua sendo uma
pasta, e o dono a enxerga); o que a UI faz é oferecer o atalho "Meus Documentos" como **entrada de
primeiro nível**, e o grid geral mostra a pasta pessoal ** renamed com o rótulo fixo** quando ela for
a única com aquele dono. Isso é comportamiento de UI, não de API — e por isso é item de §3.5, não
desta seção.

---

### 3.3 Provisão transacional de "Meus Documentos"

#### 3.3.1 Interface, implementação e ponto exato

**Porta nova: `PersonalFolderProvisioner`, declarada em `document/api`**, implementada em
`document/impl`. Motivo da localização: `TenantRootProvisioner` está em `company/api` porque o
**consumidor** é a criação de tenant; aqui o consumidor é o onboarding de **membership**, e a
**escrita** é uma pasta — que pertence a `document`. `access-control` não escreve essa pasta
(ele escreve **grant**); `document` não deve escrever `node_grant` diretamente (ele já usa
`NodeGrantService`, que é a porta correta). Divisão de responsabilidade:

- `document/impl` → cria a **linha** `folders` (dono, `shareable=false`, `inherit=false`,
  `parent_id` = raiz, `depth=1`, `path=/rootId/personalId/`), **idempotente**;
- `document/impl` → pede o **grant** via `NodeGrantService.ensureCreatorManage(companyId, FOLDER,
  folderId, companyUserId, grantedByAppUserId)` — **a porta que já existe e já é usada** por
  `autoGrantCreator`. Zero SQL de ACL novo.

**Contrato da porta (mesmo formato de `TenantRootProvisioner`, que é o precedente a espelhar):**

- **Idempotente**: reexecutar é no-op; nunca duplica, nunca lança "já existe".
- **Fail-closed**: falha de infraestrutura propaga e **rola a transação do onboarding** — nunca um
  tenant com membership ativa e sem "Meus Documentos".
- **Pré-condição**: a raiz do tenant **tem de existir**. Se não existir, **falha** — a porta **não**
  cria raiz. Motivo: `RootFolderWriter` é o dono único da escrita de raiz, e abrir um segundo
  caminho de criação de raiz seria a regressão exata que o P0 consolidou. Se a raiz faltar, o onboarding
  falha e o gate `TenantRootProvisioningGateIT` aponta o tenant — que é o comportamento **correto**.
- **Aninhamento na transação do produtor**: `Propagation.REQUIRED` explícito, e o **listener** é
  `MANDATORY` (como `TenantAdminRootGrantListener`), porque a precondição é a transação do produtor.
  `REQUIRED` no listener abriria uma transação quando não há nenhuma e criaria a condição
  split-brain que o javadoc do listener existente já descreve.

#### 3.3.2 Onde Exactly no onboarding — **os mesmos 4 produtores, o mesmo helper**

O caminho de onboarding tem hoje **exatamente 4** entradas que produzem "membership `ACTIVE` com
papel efetivo" (`createDirect`, `createDirectMember`, `accept`, `update`) e **um** helper que decide
se o evento sai (`publishTenantAdminAssignedIfNeeded`). O `TenantAdminAssigned` é específico de
`COMPANY_ADMIN`; "Meus Documentos" é para **todo** membro `ACTIVE`, inclusive `COMPANY_MEMBER` sem
nenhum papel.

**Decisão: não criar um quinto helper e não criar um quinto produtor.** Duas opções foram
consideradas:

| Opção | Veredito |
|-------|----------|
| Novo evento `TenantMemberOnboarded` com **novo helper** `publishMemberOnboardedIfNeeded` nos mesmos 4 pontos | Rejeitada: duplica o predicado em dois lugares que precisam ficar em sincronia. O dia que um produtor novo for adicionado e o helper **novo** for esquecido, o usuário fica sem "Meus Documentos" — a mesma classe de P0, com a mesma distância de detecção. |
| **Um** helper, **dois** eventos: `publishTenantAdminAssignedIfNeeded` passa a publicar `TenantAdminAssigned` **e** `TenantMemberActive` (para qualquer `ACTIVE`, sem exigir admin) | **Escolhida.** O predicado novo (`ACTIVE`) é **mais fraco** que o existente (`ACTIVE` + `COMPANY_ADMIN`), então ele **nunca** perde um caso que o outro cobre. Um único ponto de publicação, dois consumidores, cada um com seu `processed_event`. O comentário do javadoc existente ("o helper mais barato é ter exatamente um announcement helper para achar") permanece verdadeiro. |

**Ponto exato:** dentro do mesmo `try`, **depois** do `companyUserRepository.update/save` e **depois**
do laço que grava os `CompanyUserRoleEntity` — ou seja, no mesmo lugar onde o `TenantAdminAssigned`
sai hoje, com a mesma semântica de "a membership e seus papéis já estão gravados nesta transação".

**Ordem entre os dois consumidores** não é orchestrated e **não precisa ser**: os dois são
independentes. O `TenantAdminRootGrantListener` fecha o ACL da **raiz**;
`PersonalFolderListener` cria a pasta pessoal e pede o grant do dono. A única ordem que importa é
**intra-transação**: a pasta pessoal precisa da **raiz existente** (garantida por
`TenantRootProvisioner` na criação do tenant) e precisa do **donu já persistido** (garantido pela
ordem acima).

**Idempotência / chave de reprocessamento:** a mesma malha de `processed_event`, com
`consumer` **novo** e chave **por membership**:
`consumer = 'document-personal-folder'`, `idempotency_key = {companyUserId}:personal-folder:v1`.
Chave por membership, e **não** por tenant, é o que faz o comportamento correto ser óbvio:
promover, rebaixar ou reativar **não** recria nem regranta. Um `INSERT ... ON CONFLICT` no índice
parcial de §3.2.2 é a segunda barreira, e ela é o que protege se o `processed_event` for limpo num
restore de dump.

**A provisão da área pessoal é por membership, não por usuário.** Um `app_user` em duas empresas tem
dois `company_user` e, portanto, **duas** áreas pessoais — uma por tenant. Isso é a consequência
direta de D5 e é o comportamento correto: "Meus Documentos" é um conceito **de tenant**.

#### 3.3.3 Reativar / promover / rebaixar — **mantém, não revoga**

Decisão, com justificativa:

| Transição | Efeito em "Meus Documentos" | Por quê |
|-----------|---------------------------|---------|
| **Promover** a `COMPANY_ADMIN` | **Mantém.** Nenhuma ação. | `update` já emite `TenantAdminAssigned` com a união de papéis; o novo evento `TenantMemberActive` também sai. Os dois consumidores são idempotentes por `companyUserId`. |
| **Rebaixar** (perder `COMPANY_ADMIN`) | **Mantém.** Nenhuma ação. | A área pessoal é do **membro**, não do **papel**. Rebaixar não é um evento de perda de propriedade de conteúdo. |
| **Block** (`ACTIVE → BLOCKED`) | **Mantém, com o conteúdo intocado.** | Precedente `MembershipRevocationIT` (RF-SEC-16/17): o bloqueio **nega o próximo request** por checagem de status e **mantém os grants dormentes** — não há purge automático nesta entrega. A pasta pessoal e seus documentos continuam no disco; só o acesso para. Revogar aqui seria **introduzir um purge** que a plataforma deliberadamente não faz, e pior: um `DELETE` de pasta é `FolderNotEmptyException` / `FOLDER_HAS_DOCUMENTS` por padrão, ou cascata destrutiva com `force=true`. **Destruir conteúdo de um usuário porque o status dele mudou de BLOCKED para ACTIVE e de volta seria o pior tipo de bug que um sistema de ECM pode ter.** |
| **Unblock** (`BLOCKED → ACTIVE`) | **Mantém; nada é recriado.** O grant dormente reativa. | `AclGateImpl.requireActiveMembership` reavalia por request. O `processed_event` já tem a chave marcada, então **não** há segunda escrita. Este é o comportamento **desejado** e é idêntico ao que o time já documentou para o grant da raiz. |
| **Remove** (`→ REMOVED`) | **Mantém.** **Não** apaga. | `remove` é status, não deleção de dado. O usuário removido continua sendo `company_user` referenciado por `folders.owner_company_user_id`; apagar a pasta seria perda de dado sem trilha de auditoria (`acl_audit_*` retém 7 anos por `retention_until`) e sem política de retenção definida. Decisão: **a folder e seus documentos sobrevivem à remoção da membership**, e a política de retenção/purga de pasta de usuário removido é **dívida** (§8), não decisão deste ADR. |

**O custo explícito dessa escolha:** um `company_user` removido deixa uma pasta órfã em disco,
contando para o `Folder.TREE_CAP` (2.000 nós) e para o orçamento de projeção do tenant. É um custo
**medido e limitado** (1 pasta por membership removida), e é preferível à alternativa. Registrado
como dívida §8.

---

### 3.4 Gate de CI

**Espelha `TenantRootProvisioningGateIT`**, com a mesma forma (uma query barata, offenders limitados
a 50, contagem **exata**, mensagem **nomeando o tenant e a membership**).

**O que falha:** um `company_user` com `status = 'ACTIVE'` cujo `company_id` **não** tem nenhuma pasta
com `owner_company_user_id = company_user.id`.

**Query (gate):**

```sql
SELECT c.slug, u.id AS company_user_id, u.user_id
FROM company_user u
JOIN company c ON c.id = u.company_id
WHERE u.status = 'ACTIVE'
  AND NOT EXISTS (
      SELECT 1 FROM folders f
      WHERE f.company_id = u.company_id
        AND f.owner_company_user_id = u.id
  )
ORDER BY c.slug
LIMIT 50;
```

**Contagem exata:** a mesma query sem `LIMIT`, contando com `COUNT(*)`.

**A armadilha do `@BeforeEach` — tratada como o ADR existente a tratou.**
`TenantRootProvisioningGateIT.resetState()` chama `DatabaseCleaner.reset()` em `@BeforeEach`, que
**trunca tudo**. Portanto um gate de "todo `ACTIVE` tem pasta pessoal" **nunca observa** o estado
pós-seed de um banco recém-migrado — que é exatamente o caso do `atlas-demo`
(`V20260911001`), a vítima original do P0. Sem tratar isso, o gate daria **verde falso** sobre uma
migration que não faz backfill.

Decisão, espelhando `TenantRootConvergenceMigrationIT`:

1. **`PersonalFolderGateIT`** (Failsafe, `bootstrap/src/test/.../it/document/`) — cobre o tenant
   **depois** do provisionamento: criado via onboarding normal, onboardado com admin, ou com
   membership criada diretamente. É o espelho de `TC-01..TC-04`. Casos: (a) todo `ACTIVE` tem
   pasta → gate passa; (b) um `ACTIVE` sem pasta → gate falha **nomeando** `slug` +
   `company_user_id`; (c) dois `ACTIVE` sem pasta → nomeia os dois; (d) ofensores além do limite →
   contagem exata, dump limitado; (e) **negativos** — `PENDING_INVITE` e `BLOCKED` **não** são
   offense (a pasta é criada na ativação, não no convite), `REMOVED` **não** é offense (§3.3.3).
2. **`PersonalFolderConvergenceMigrationIT`** (classe **separada**, sem `@BeforeEach` que trunque) —
   executa o **script real** de backfill/convergência e **depois** afirma que a query do gate volta
   vazia, incluindo o caso `atlas-demo`.

Um gate só, no formato do `TenantRootProvisioningGateIT`, **é insuficiente** e o ADR existente já
declara isso por escrito no javadoc daquela classe. Copiar só a primeira metade repete o buraco.

**Um terceiro teste, que o gate não substitui:** a transacionalidade. `TenantAdminRootGrantTransactionIT`
existe para provar o `MANDATORY` do listener da raiz. O mesmo arquivo precisa de um caso irmão para o
listener da pasta pessoal: **uma falha de provisioning deve rolar a membership** (fail-closed), e
**uma publicação fora de transação deve falhar alto**, não abrir janela.

---

### 3.5 Superfície de UI — input para o `ux-designer`

**Estado do contrato de API hoje (para o ux-designer não chutar):** `GET /internal/folders` (F2,
grid), `GET /internal/folders/tree` (F3), `GET /internal/folders/{id}/children` (F8),
`GET /internal/folders/{id}/breadcrumb` (F9), `GET /internal/folders/{id}/documents` (F10).
A raiz é, hoje, a **raiz da árvore** em F3 (`$jsonPath("$[0].id")` = root, provado por
`AclPageProjectionIT`) e o **primeiro item** de F2 (ordenação `depth ASC`).

#### 3.5.1 Árvore / grid com a raiz como pai implícito e invisível

- **A raiz desaparece como nó.** Depois do filtro, F3 devolve os nós de nível superior **sem
  ancestral sintético**: o grid começa nas pastas de primeiro nível, e a árvore começa nas
  subárvores de primeiro nível. Consequência de UX: **não existe mais um clique para "voltar ao
  topo"** — a navegação de topo é a **própria tela** (o grid), não um nó.
- **O nó de topo da árvore continua sendo selecionável para "Nova pasta"?** Não: nada é selecionável
  por clique, porque não há nó. O botão "Nova pasta" (D4) abre um **seletor de destino**, e o destino
  é sempre uma pasta **visível e gravável** pelo usuário.
- **Estado vazio (a raiz é invisível, o usuário não tem nenhuma pasta):** a tela **não pode** mostrar
  "pasta raiz não encontrada" nem spinner. Estados a desenhar, todos a partir de respostas reais:
  1. **Sem nenhuma pasta visível** → empty state com CTA "Criar minha primeira pasta". O destino
     padrão do CTA é **"Meus Documentos"**, que existe (D3) e é do usuário;
  2. **Com "Meus Documentos" e nada mais** → empty state de tenant, com o atalho "Meus Documentos"
     fixo no topo (rótulo D5) e nenhuma pasta corporativa;
  3. **`503 ROOT_REPAIR_REQUIRED`** → este **é** o estado de falha real de um tenant quebrado, e é
     hoje indistinguível de um erro genérico. O ux precisa de um estado **distinguido**, porque a causa
     é "o tenant precisa de reparo autorizado", não "erro de rede". **Esta é a falha de UX mais
     provável desta entrega** e precisa de tela própria, com o texto **não** terminando em reticências
     e **não** oferecendo retry cego (o gate é o que conserta, retry não).
- **Breadcrumb (F9):** hoje devolve `Raiz / A / B`. Com o filtro, devolve `A / B`. O primeiro item
  passa a ser a **entrada "Meus Documentos"** quando o caminho é esse. O breadcrumb **não** pode ter
  um crumb "Raiz" que não navega para lugar nenhum.

#### 3.5.2 Onde o botão "Nova pasta" aparece sem raiz visível

**Decisão de produto, não de layout:** o botão é **global à tela de conteúdo** e **não** fica
"dentro" de um nó. Três variantes, e o ux-designer escolhe uma:

| Variante | Comportamento | Custo |
|----------|---------------|-------|
| **A — botão global + seletor de destino** | "Nova pasta" abre um seletor com as pastas graváveis visíveis. `parentId` explícito no `POST /internal/folders`. | **Recomendada.** É D4 literal, é o que a API já suporta (`create(name, parentId)`), e funciona com a raiz invisível sem o cliente conhecer o id dela. Custo: um passo extra. |
| **B — botão por linha** | "Nova pasta" dentro de cada pasta. Sem nó de topo, o grid de topo **não tem** onde clicar. | Inviável no topo sem um "cartão" que finja ser nó — e recria exatamente o ancestral sintético que estamos removendo. **Rejeitada.** |
| **C — botão com destino implícito** | "Nova pasta" cria direto em "Meus Documentos" do usuário. | Aceitável **apenas** como atalho dentro da área pessoal. Como botão global, é uma escrita silenciosa numa pasta que o usuário não escolheu. **Aceita só como ação dentro de "Meus Documentos"**, que é a variante A com um default. |

**Consequência que a UI precisa absorver:** o `POST /internal/folders` com `parentId = null` continua
**válido no backend** (`loadRoot` cai na raiz) — mas a UI **não deve offers** essa opção depois desta
entrega, porque a raiz é invisível e o usuário não pode prever o resultado. Se a UI mandar `null`, o
backend cria uma pasta de primeiro nível **invisívelmente** sob a raiz. **Isto é uma decisão de
contrato que precisa ser explícita na SPEC: `parentId = null` passa a ser Rejeitado na camada web
para o cliente interno, com erro de validação, e o backend mantém a resolução `null → raiz` para
compatibilidade.**

#### 3.5.3 "Meus Documentos" na UI

- Entrada de **primeiro nível**, rótulo **fixo** e **não editável** (D5 — o usuário pode renomear a
  pasta física, o rótulo exibido continua "Meus Documentos"; a detecção é por `owner`).
- Ícone/lock visual de "privado", porque o comportamento de não-compartilhar é uma **decisão de
  sistema** (`shareable=false`), não uma escolha do usuário. Isso evita o cliente perguntar "por que
  não posso compartilhar?" sem resposta na tela.
- Ao abrir a área pessoal, o breadcrumb mostra **"Meus Documentos"** como primeiro crumb, e **não**
  mostra a raiz.
- A ação "Compartilhar" **não** deve existir na área pessoal, ou deve existir **desabilitada com
  texto explicativo**. O backend já recusa (§3.2.2); a UI deve refletir o backend, não escondê-lo.

---

## 4. Alternativas rejeitadas

### 4.1 Sobre a raiz

| # | Alternativa | Por que rejeitada |
|---|-------------|-------------------|
| R-1 | **Eliminar a linha raiz fisicamente** (D1 invertido) | Quebra `AclChainBuilder` (a cadeia precisa de um elo de truncamento), `requireReadableRoot` (o readiness não tem onde interrogar), `RootAccessStateReaderImpl` (a query exige `f.code='ROOT'`), `RootFolderWriter` (o dono único da escrita) e faz `TenantRootProvisioningGateIT` falhar em 100% dos tenants. **É a maior dívida do backlog** (§8) e exige um desenho de herança que não existe. |
| R-2 | **Coluna `visibility`/`hidden`/`is_system`** | Estado que ninguém consulta diverge do `code` (§3.1). Custa migration + entity + `SchemaAlignmentTest` para codificar um predicado confiável, e cria um caminho de escrita proibido em runtime. |
| R-3 | **Filtro só no mapper/DTO web** | Total de paginação errado (B7.1), `FolderTreeNode` e `breadcrumb` de fora, e é um estado parcial em vez de fail-closed (§3.1). |
| R-4 | **Filtro no `FolderRepository`** | Quebra `move` e `delete`: `findSubtree`, `findSubtreeIdsRecursive` e `updateSubtreePaths` precisam da raiz na cascata. A raiz **é** um filho dela. |
| R-5 | **Raiz invisível mas selecionável por `GET /{id}`** | É o que a decisão mantém: `findById` continua devolvendo a raiz. Um usuário que **descobrir** o id da raiz vê "Raiz" e pode tentar renomear (`ROOT_IMMUTABLE`, `422`) e mover (`ROOT_IMMUTABLE`). Aceitável: o id não é descoberto por nenhum caminho de UI, e a falha é `422` com código explícito, não um estado corrompido. **Rejeitada como alternativa** porque "esconder" que existe e "não existir" divergem; Mantida como **risco aceito e documentado** (§6). |
| R-6 | **Raiz com `shareable=false` + `owner=null`** | Mistura a preocupação de "pasta pessoal" com a de "pasta sistêmica" e cria um segundo significado de `owner IS NULL` que ninguém consulta. Rejeitada. |

### 4.2 Sobre "Meus Documentos"

| # | Alternativa | Por que rejeitada |
|---|-------------|-------------------|
| P-1 | **Detecção por nome** (`name = 'Meus Documentos'`) | D5 já decidido; e tecnicamente quebrado: `uq_folders_company_parent_name (company_id, parent_id, name)` impede **dois** usuários de terem a mesma string sob a mesma raiz (§7 C-2), então o nome **precisa** ser derivado do usuário — e aí a detecção por nome vira detecção por "nome gerado", que quebra com renome. |
| P-2 | **Reusar `folders.created_by`** | É `app_user.id`, com `ON DELETE SET NULL`, e é global. Um usuário em dois tenants não teria como ter duas áreas, e a remoção do `app_user` deixa a pasta sem dono detectável. |
| P-3 | **Pastas pessoais fora da árvore** (tabela separada, ou `parent_id = NULL` com `code` novo) | **⚠️ Correção 2 — a justificativa da revisão 1 era falsa.** A revisão 1 escreveu "`parent_id = NULL` é **exclusivo da raiz** por `chk_root_parent`". **Não é** (colisão **C-4**): a segunda disjunta da restrição é satisfeita independentemente de `parent_id`. A alternativa **continua rejeitada**, mas por outros motivos, e o leitor não pode reaproveitá-la com a premissa antiga: (i) tabela separada duplica materialized path, cascata, herança e `ContentStorage` — e o ADR-020 já impõe a assinatura da porta; (ii) `parent_id = NULL` com `code` novo exigiria `ALTER` de `chk_root_parent` **e** esbarraria em `uq_folders_root` (índice único parcial por tenant sobre `code = 'ROOT'`) se o código novo fosse `'ROOT'`; (iii) a pasta pessoal precisa estar **dentro** do materialized path para que `path`, `depth=1`, `AclContextAssembler.chainFromPath` e `findSubtree` funcionem sem código novo. Note que a garantia de exclusividade passa a ser **estabelecida por migration** (RF-13/INV-19, §5.5), o que **não** muda esta conclusão — muda o preço de manter `parent_id = NULL` fora da raiz, que passa a ser um erro de banco e não uma convenção. |
| P-4 | **`code = 'PERSONAL'` novo** | Exige `ALTER TABLE folders DROP/ADD CONSTRAINT chk_root_parent`, toca o enum `FolderCode`, o `FolderEntity`, os DTOs e os testes. Ganho zero: `owner_company_user_id IS NOT NULL` já é o discriminador. |
| P-5 | **Provisão lazily no primeiro acesso à tela** | D3, e é a **exata** classe do P0 `acl-seed-tenant-no-root`: um caminho de escrita que só existe quando a tela já está aberta, ou seja, quando a falha já é visível ao usuário. |
| P-6 | **Pastas pessoais-materializadas por `app_user` (uma pasta, todos os tenants)** | Viola a regra de multi-tenancy: `folders` é por `company_id`, e a área pessoal é um conceito **de tenant**. |
| P-7 | **Grant de `READ` para o admin na pasta pessoal** (para "administração poder ver") | Contraria D6 explicitamente. Além disso, exigiria um `MANAGE` no nó fechado para o admin, o que reabriria a discussão de `requireLastManage` e tornaria o admin capaz de **remover o `MANAGE` do dono** — o que apaga a única barreira do isolamento. |
| P-8 | **Enforcement de `shareable=false` só na UI** | O usuário real é a API. `NodePermissionController` (`PUT` replace / `DELETE` grant) é alcançável diretamente. Um enforcement de UI é um bypass com um clique de curl. |
| P-9 | **Novo `FolderServiceImpl.ensurePersonalFolder()` idempotente chamado no `GET`** | É P-5 com outro nome. |
| P-10 | **Pasta pessoal criada só para o primeiro admin do tenant** | "Meus Documentos" é por membro, não por papel. Um `COMPANY_MEMBER` sem papel também é um usuário com área pessoal. |
| P-11 | **Gate único só com `@BeforeEach` truncando** | Verde falso sobre migration sem backfill (§3.4). |
| P-12 | **Reativação recria a pasta** | Já existe (o `processed_event` marca) e recriar exigiria lógica de "recriar se ausente" no read — self-heal em runtime, proibido pelo `RootClosedIT`. |

---

## 5. Consequências

### 5.1 Positivas

1. **A UI para de exibir uma pasta que não é negócio.** O grid e a árvore começam no conteúdo.
2. **"Meus Documentos" é garantido pela mesma transação que cria a membership.** Não existe estado
   observável em que um membro `ACTIVE` não tem área pessoal — a menos que o provisionamento tenha
   falhado, e nesse caso a **membership também não foi commitada** (fail-closed).
3. **Isolamento do dono é consequência de um booleano já existente.** `inherit_permissions = FALSE`
   fecha a cadeia; nenhum motor de permissão novo, nenhuma query ACL nova, nenhum plano de índice
   alterado.
4. **Uma única porta de escrita de pasta pessoal** (`PersonalFolderProvisioner`), uma única
   implementação, um único consumidor, um único `processed_event`. Mesmo formato do
   `TenantRootProvisioner` que já existe.
5. **O gate de CI é a mesma mecânica do gate de raiz**, e a armadilha do `@BeforeEach` já tem
   precedente documentado no repositório.
6. **Detecção por `owner` sobrevive a renomeação**, que era o motivo de fundo do D5.

### 5.2 Negativas

1. **A raiz continua sendo uma linha que o código tem de tratar em todo lugar.** Nada é removido; o
   trabalho é de *exibição*. O custo permanente é que `requireReadableRoot` continua sendo chamado em
   todas as leituras **inclusive** das projeções que não a exibem.
2. **Perde-se o "voltar ao topo" por clique** na árvore (§3.5.1). É uma regressão de navegação
  Thumbnail-real, mitigada fazendo do grid a tela de topo.
3. **`parentId = null` vira uma ambiguidade de contrato**: o backend aceita e resolve para a raiz
   invisível; a UI deixa de oferecer. Precisa de decisão explícita na SPEC (§3.5.2), senão a
   inconsistência reaparece como "criei uma pasta e ela apareceu num lugar que não escolhi".
4. **Um `503 ROOT_REPAIR_REQUIRED` continua sendo indistinguível de um erro genérico** para o cliente.
   O filtro **não** melhora isso — e esta entrega até aumenta a chance de o usuário **nunca** ver a
   raiz e, portanto, nunca ter uma pista visual de que o tenant está quebrado. A tela de erro
   distinguida é **obrigatória** (§3.5.1), não opcional.
5. **Pastas de membros removidos ficam em disco** (§3.3.3) e contam para `Folder.TREE_CAP` (2.000) e
   para o orçamento de projeção.
6. **Um branch de escrita a mais** (`PersonalFolderProvisioner` + listener + `processed_event`) para
   manter uma linha a menos na tela. A alternativa (R-2, coluna) custa **mais** e entrega menos.
7. **`replaceAll` ganha uma regra nova** (`shareable=false` recusa sujeito ≠ dono) que precisa conviver
   com `requireLastManage` e com a matriz de auditoria `chk_acl_audit_event_subject_action`: uma
   recusa precisa ser gravada com um `event_action`/`subject_type` **aceito** pelo CHECK. Isso é
   trabalho de SPEC, não detalhe.
8. **A exclusividade da raiz passa a depender de uma migration** (revisão 2, §5.5). A garantia deixa de
   ser "o que o schema já fazia" e passa a ser "o que a migration nova estabeleceu" — o que é mais
   forte, e é exatamente por isso que a migration é **pré-requisito** e não melhoria: enquanto ela não
   roda, o nó estrutural paralelo continua representável e invisível às três defesas existentes
   (colisão **C-4**). Custo operacional: uma migration que pode **abortar** em ambientes já violados,
   exigindo um humano nomeado no processo. É o comportamento escolhido (fail-closed, §5.5.4), e é
   preferível à alternativa, que era converter dado em silêncio.
9. **A área pessoal passa a ter, cada uma, uma barreira própria** de veto de escrita (VETO-1, VETO-2),
   porque `MANAGE` no nó é exatamente a permissão que o solicitante malicioso tem. Isso é custo de
   superfície de código, e é o preço de tratar a área pessoal como o que ela é: um nó estrutural,
   simétrico a `ROOT_IMMUTABLE` (colisões **B-1**, **B-2**).

### 5.3 Riscos

| Risco | Prob. | Impacto | Mitigação registrada |
|-------|-------|---------|----------------------|
| **Alguém reintroduz a raiz na UI** por um caminho novo (relatório, busca, export) que não passe pelo `ProjectionStep` | Média | O defeito original volta, agora em um lugar que ninguém testou | Regra: **toda** listagem de pasta passa por `scanProjected`. Um teste de gate que consulta `GET /internal/folders` e `GET /internal/folders/tree` e afirma que o id da raiz **não** aparece é o detector. Isso precisa entrar na SPEC como critério de aceite, não como teste opcional. |
| **`shareable=false` é aplicado só no `replaceAll` e o `EVERYONE` escapa** | Média | Vazamento de toda a área pessoal para o tenant | O caminho `EVERYONE` é um `subject` como outro qualquer em `replaceAll`; a recusa é "sujeito ≠ dono", o que cobre `EVERYONE` e grupo por construção. **A regra deve ser escrita pelo tipo de sujeito, não pela lista de sujeitos permitidos** — essa é a diferença entre uma regra que sobrevive e uma que enumera os furos de hoje. |
| **Admin descobre a pasta pessoal por `GET /{id}`** com um id adivinhado/vazado | Baixa | Viola D6 | O id é `UUID`; nenhum caminho de UI o expõe; a resposta é `404` genérico (anti-oracle) porque a cadeia do admin não inclui a pasta (`inherit=false` no alvo) e o `AclManageGuard`/`AclGate` tratam ausência como `404`. Comportamento **já correto** pelo mecanismo existente. |
| **`inherit_permissions=FALSE` na pasta pessoal quebra um `move` de subpasta para dentro dela** | Baixa | `FolderMoved` invalida grants de uma subárvore inteira | `doMove` exige `WRITE` no destino — o admin **não** tem, porque a cadeia fecha na pasta pessoal. Logo o admin **não** consegue mover nada para dentro. O dono consegue, e `resetSubtreeGrants` roda como sempre. **Comportamento correto e desejado** — registrado para o revisor não ler como bug. |
| **A área pessoal **é** o primeiro nível, e `Folder.FolderName` exige 2..120 caracteres** | Baixa | — | O rótulo exibido é fixo ("Meus Documentos", 14 caracteres, ok). O `name` **físico** pode ser derivado do usuário; ver C-2. |
| **Gate verde-falso** se só o gate pós-truncate for escrito | **Alta** se o gate 2 for omitido | Migration sem backfill passa | Gate 2 (§3.4) é **obrigatório**, não opcional. Mesmo precedente e mesma justificativa que `TenantRootConvergenceMigrationIT`. |
| **Reconciliação `documents` dentro da área pessoal** | Média | Herança de `documents` é separada (`documents.inherit_permissions`) e o pai é a pasta pessoal fechada → documentos herdam só do dono. Correto. | Mas `enforceDraftVisibility` exige que um `DRAFT` **não** seja herdado: `autoGrantCreator` dá grant direto ao criador no documento, então o `inherited` é `false` e o `DRAFT` aparece para o dono. **Verificar na implementação** — é o caminho mais provável de "subi um documento e ele sumiu". |
| **Volume por empresa** (§8) interagindo com a unicidade de `name` sob a raiz | Baixa agora | C-2 já é oConstraints reale | Endereçado em C-2. |
| **Alguém dispensa a migration de RF-13** por ler a revisão 1 deste ADR (ou a frase original de P-3) e concluir que `chk_root_parent` já garante a exclusividade | **Alta** — é a leitura mais provável, porque a frase antiga parecia um fato de schema e ninguém tem motivo para desconfiar dela | Nó estrutural paralelo **permanece representável e invisível** ao filtro, ao reader e ao gate; nenhum dos três mecanismos existentes o alcança (colisão **C-4**) | Correção 2 deste ADR (a premissa está revogada em §1, §5.5 e P-3) + regra de leitura da `SPEC-022` §0.3: *nenhuma invariante pode ser justificada por uma frase do ADR*; quando sustentada por restrição, citar a **forma** e a **migration**. Custo de adiar: a garantia vira convenção de aplicação no instante em que a migration é pulada. |
| **A migration de RF-13 aborta em ambiente já violado e ninguém sabe o que fazer** | Baixa hoje (o caminho de escrita é recusado em serviço e o gate já detecta) | Parada de migration com dado em estado anômalo | É o comportamento **decidido** (§5.5.4): o erro **nomeia a empresa e a pasta**, com dump limitado no mesmo formato dos gates, para que o humano tenha o que precisa. E o gate de estado (IT-49/IT-50) é justamente o que transforma "a migration abortou" em "a empresa X tem a pasta Y com pai nulo". |

### 5.5 🔴 A garantia de exclusividade da raiz — **corrigida na revisão 2**

Esta seção substitui, termo a termo, o que a revisão 1 afirmava sobre a exclusividade de
`parent_id IS NULL`. **Ela não é uma nota de rodapé: é a correção de uma premissa que a revisão 1 da
`SPEC-022` aceitou como dada e que produziu o achado C-4.**

#### 5.5.1 O que a revisão 1 afirmava (e está revogado)

A revisão 1 afirmava, como **fato de schema já existente**, que "`chk_root_parent` exige
`(code='ROOT' AND parent_id IS NULL) OR code='CUSTOM'`" e, por consequência, que **`parent_id IS NULL` é
exclusivo da raiz** — e tratava a exclusividade como invariante garantida, com o gate de estado apenas
como lembrete.

#### 5.5.2 O que é verdade

A forma da restrição está correta; o **efeito atribuído a ela não existe**. A restrição vigente
(`V20260910005__create_folders.sql:23`) é:

```
CHECK ((code = 'ROOT' AND parent_id IS NULL) OR (code = 'CUSTOM'))
```

A **segunda disjunta** (`code = 'CUSTOM'`) é satisfeita **independentemente de `parent_id`**. Logo:

- uma pasta `CUSTOM` com `parent_id IS NULL` **passa** a restrição;
- portanto uma "segunda raiz" é **representável**;
- e, por consequência, ela é **invisível** aos três mecanismos que hoje dependem de `code = 'ROOT'`:
  o filtro de visibilidade da projeção (que é por `code = 'ROOT'`, §3.1), o reader de prontidão
  (`RootAccessStateReaderImpl`, que exige `f.code = 'ROOT'`) e o gate de estado de raiz
  (`TenantRootProvisioningGateIT`, cuja query verifica empresa + `code = 'ROOT'`).

Isto é, no estado atual, um **nó estrutural paralelo invisível às três defesas que existem**.

#### 5.5.3 O que a revisão 2 decide — a garantia volta **por migration**

**Decisão do responsável técnico (2026-09-28, Q-8 = (a)):** a restrição é **endurecida por migration
nova**, de modo que nenhum `CUSTOM` (ou código não-raiz) possa ter `parent_id IS NULL`, e
`parent_id IS NULL` volta a ser **exclusivo da raiz** como **INV-19** — `parent_id IS NULL ⇔ code = 'ROOT'`.

Três consequências que este ADR precisa registrar, porque a revisão 1 as negava:

1. **A garantia é de banco, verificada no instante de cada escrita, e não uma convenção de aplicação.**
   A diferença é de grau e não de forma: enquanto ela não existiu, foi um **pressuposto**; depois de
   RF-13, é um **fato verificado**.
2. **O gate de estado (IT-49/IT-50, dentro de `G-01`) passa a ser defesa de detecção, não garantia
   primária.** Ele continua obrigatório e continua útil — mas pelo motivo oposto ao da revisão 1: não
   porque "a constraint não cobre", e sim porque **o CHECK impede e não detecta** o que já existia antes
   da migration, e porque o gate é onde a divergência aparece **nomeada por empresa**. Remover a
   checagem do gate perderia a nomeação; remover a constraint reintroduz C-4. A eliminação de uma das
   duas **não** é neutra.
3. **O meio é migration nova, nunca `ALTER` de migration aplicada.** A regra do projeto é dura: *nunca
   editar migration já executada*. A restrição nasce em `V20260910005__create_folders.sql`; portanto o
   endurecimento **não** é um `ALTER` dentro dela nem de qualquer outra já aplicada, e sim uma migration
   nova no padrão `V{YYYYMMDD}{NNN}__...`, no módulo `dbupdate` do contexto `document`. **Nome e versão
   exatos: `[A CONFIRMAR]`** no `PLAN.md` — a data é a da escrita e o número é o sequencial livre do
   módulo na data. O mesmo vale para a coluna de dono e para o índice único parcial de §3.2.2, que também
   são migrations novas. A divergência entre a migration original e o schema atual é **absorvida** pela
   migration nova, que é idempotente quando o endurecimento já estiver em vigor.

#### 5.5.4 Comportamento sobre dado violador — **falhar alto, nomeando a empresa, sem convergir**

Se a migration detectar linha violadora — `parent_id IS NULL` com `code` não-raiz — ela **aborta com
erro**, e o erro **nomeia a empresa e a pasta**, com o mesmo formato de dump limitado usado pelos gates
de CI. Ela **não** reparenta, **não** renomeia código, **não** deleta, **não** desativa linhas.

Por que **não convergir**, em quatro razões, das quais a última é a que amarra este ADR ao precedente
já provado no contexto:

1. **Não existe reparo inequívoco.** Uma linha violadora é, por construção, `CUSTOM` com `parent_id IS NULL`
   — e não pode ser `ROOT`, porque `uq_folders_root` já impede duas raízes por tenant. Reparar exigiria
   escolher entre (a) reparentar para a raiz do tenant, que é **escrita de estrutura** com efeito sobre
   `path`, `depth`, herança e toda a subárvore; (b) deletar, que **destrói dado de usuário**; ou
   (c) reclassificar como `ROOT`, que viola o índice único parcial. Nenhuma das três é correção mecânica,
   e as três têm consequências de produto diferentes. Uma migration que escolhesse por conta própria
   estaria decidindo política de dados dentro de um script.
2. **O silêncio é o pior resultado possível.** Uma convergência bem-sucedida e não comunicada troca
   "o banco recusou" por "o banco reorganizou sua árvore sem dizer a ninguém", e o efeito só aparece
   quando alguém descobrir que uma pasta mudou de pai. Falhar alto é reversível; convergir em silêncio,
   não.
3. **Probabilidade baixa, custo alto.** O caminho de escrita que produz a linha violadora já é recusado em
   serviço, e o gate de CI já a detecta. O estado violador, se existir, é resíduo de escrita fora da
   aplicação — exatamente o caso em que se quer um humano no meio do processo, não um script.
4. **Coerência com o precedente do domínio.** A regra já provada neste contexto (AGENTS.md e a lição de
   `V20260927001__converge_tenant_roots`) é: *dado derivado por tenant precisa de backfill **e** de
   convergência posterior, e a raiz é imutável — convergência é dado, nunca self-heal em runtime*. O mesmo
   espírito se aplica aqui, e é o motivo de esta decisão não ser uma escolha de gosto: a constraint
   endurecida é o **estado desejado**; converter dado que ninguém pediu para converter é decisão de
   produto, não de schema. Note o contraste deliberado com a convergência da raiz: ali o dado **é
   derivado por convenção de domínio** e o backfill é o reparo legítimo; aqui o dado violador é
   **estruturalmente anômalo**, e repará-lo automaticamente seria inventar estrutura que ninguém pediu.

**Nada disto altera o escopo do ADR:** a raiz continua sendo linha física (D1) e continua escondida; o que
muda é **quem garante** a exclusividade, e a resposta passa a ser o banco, verificado a cada escrita.

---

## 6. Decisões explícitas de escopo (o que este ADR NÃO decide)

Registradas para que a SPEC não as trate como pendentes:

1. **A raiz continua legível por `GET /internal/folders/{id}`.** Esconder é de **exibição**, não de
   existência. `findById` na raiz responde `200` (é o que `RootClosedIT` prova hoje).
2. **A raiz não é compartilhável e não é movível**, como já é (`RootImmutableException`).
3. **`parentId = null` continua resolvendo para a raiz no backend**; a UI deixa de oferecer. Rejeição
   explícita na camada web fica para a SPEC.
4. **A política de retenção/purga de uma pasta de membership removida não é decidida aqui** (§8).
5. **A área pessoal não é um tipo de pasta na UI**: é a mesma entidade `folders`, com um atalho. Não
   há "criar pasta pessoal" no produto.

---

## 7. Colisões com o código atual

> Esta seção vale mais que as confirmações. Cada item é uma colisão **verificada no código**.

> ### ⚠️ Aviso de numeração — duas espaços de identificadores convivem nesta seção
>
> A revisão 1 deste ADR numera as colisões como **C-1..C-11**, discovered pelo próprio arquiteto ao ler o
> código. A revisão 2 **acrescenta** as colisões descobertas **depois**, pelo `security-engineer` e pela
> `SPEC-022`, usando **a numeração do parecer** — que é **outro espaço**, e que **reaproveita** rótulos que
> aqui já significavam outra coisa.
>
> | Identificador | Significado na revisão 2 | Onde está |
> |---|---|---|
> | `C-1` | Colisão do **ADR rev. 1** (gate de readiness) | abaixo, sem alteração |
> | `C-4` | Colisão do **parecer** (segunda raiz / `parent_id IS NULL`) | **nova** — ver §7.1 |
> | `C-5` | Colisão do **ADR rev. 1** (criar com pai nulo) **ou** do **parecer** (`shareable`) | as duas, lado a lado, em §7.1 e em C-5 abaixo, com desambiguação explícita |
> | `C-6` | Colisão do **ADR rev. 1** (`NodePermissionResolver` só faz `max()`) **ou** do **parecer** (503 anti-oracle) | as duas, lado a lado, em §7.1 e em C-6 abaixo |
> | `B-1`, `B-2` | Colisões do parecer (bypass de escrita) | **novas** — §7.1 |
> | `R-2` | Ressalva do parecer (pai cross-tenant) | **nova** — §7.1 |
>
> Ao ler, use sempre o qualificador ("colisão C-4 **do parecer**", "colisão C-4 **do ADR**"). A
> numeração **não** foi renumerada nem unificada, porque renumerar quebraria a rastreabilidade com a
> `SPEC-022` e com os pareceres, que já citam os identificadores originais.

### C-1 — 🔴 O gate de readiness e a área pessoal: `requireReadableRoot` não é opcional

`FolderServiceImpl.requireReadableRoot` (chamado em `findById`, `filter`, `children`, `tree`,
`breadcrumb`, `documentsInFolder`) e `DocumentServiceImpl.requireReadableRoot` (em `findById` e
`filter`) exigem que **a raiz do tenant** tenha um `MANAGE` válido, via `RootAccessStateReaderImpl`.

**Colisão:** um `COMPANY_MEMBER` sem nenhum grant na raiz vai ter **todas** as suas leituras
respondem `503 ROOT_REPAIR_REQUIRED` — **inclusive** a leitura da sua própria área pessoal. A área
pessoal é `inherit_permissions=FALSE` com um grant direto para o dono, ou seja, **o dono tem
MANAGE nela e mesmo assim recebe 503**, porque o gate interroga a **raiz**, não a pasta.

Isto **não** é uma colisão que o ADR possa resolver escondendo a raiz — é estrutural. E é
**diferente** do caso do admin: o `RootAccessStateReader` só pede *existe algum* `MANAGE` válido na
raiz para **algum** sujeito ativo, não o sujeito corrente. Então um tenant **sem** admin ativo (mas
com membros ativos) tem `noValidManage` e **todos** os seus membros recebem 503.

**Consequência para a SPEC:** o gate de readiness é **anterior** e **independente** da área pessoal.
Um usuário com "Meus Documentos" e tenant sem admin ativo é um estado **possível** hoje. A SPEC tem
que decidir se a área pessoal é uma **exceção** ao `requireReadableRoot` (o que **enfraquece** a
propriedade `admin ativo ⇒ raiz utilizável` que o `CompanyRootProvisioningIT` e o
`TenantRootProvisioningGateIT` sustentam) ou se **não** é exceção (e aí a área pessoal de um tenant
sem admin é inalcançável). **Esta é a decisão de maior risco do ADR e está deliberadamente deixada
aberta** (§9, Q-1). A recomendação do arquiteto: **não** criar exceção. O gate é a rede de segurança
do P0; afrouxá-lo para melhorar uma tela reintroduz a classe de bug que ele existe para impedir.

### C-2 — 🔴 `uq_folders_company_parent_name` torna "Meus Documentos" **impossível** para o 2º usuário

`V20260910005__create_folders.sql` cria
`CONSTRAINT uq_folders_company_parent_name UNIQUE (company_id, parent_id, name)`.

A pasta pessoal tem `parent_id` = **a raiz** (mesma para todos os usuários do tenant). Se o `name`
físico for a string fixa "Meus Documentos", o **segundo** usuário do tenant recebe
`FOLDER_NAME_CONFLICT` na criação.

**Isto é uma colisão dura com D5-read**, não com D5-detect: o rótulo **exibido** é fixo (D5), mas
o `name` **físico** **precisa** ser distinto por dono enquanto as duas coisas forem a mesma coluna.

Três saídas, e a SPEC tem que escolher uma:
- **(i)** `name` físico derivado do usuário (ex.: nome do `app_user`), com o rótulo fixo aplicado
  **na API/UI** a partir de `owner_company_user_id IS NOT NULL`. **Custo:** um campo novo no
  `FolderResponseDTO` (`displayName`) ou um i18n key por rótulo. **Benefício:** zero migration no
  índice, e D5 fica **literalmente** satisfeito (a detecção é por `owner`, o nome é irrelevante).
- **(ii)** Manter o nome fixo e **relaxar** `uq_folders_company_parent_name` para um índice
  **parcial** (`WHERE owner_company_user_id IS NULL`), deixando a unicidade de nome valendo só para
  pastas corporativas. **Custo:** `DROP CONSTRAINT` + `CREATE UNIQUE INDEX` parcial — ou seja,
  **uma migration que enfraquece uma garantia existente** para todas as pastas do produto.
- **(iii)** Aninhar a pasta pessoal em um nível intermediário por usuário. Rejeitada: duplica a
  árvore e aumenta `depth` sem ganho.

**Recomendação: (i).** É a única que não toca em schema e é a que **implementa D5** (rótulo exibido
≠ nome físico). A (ii) é a que o time escolheria por preguiça de campo, e é a que cria a próxima
colisão: com o índice relaxado, **duas** pastas corporativas do mesmo tenant sob a mesma raiz com o
mesmo nome passam a existir, e `existsByCompanyAndParentAndName` (a checagem da aplicação) passa a
divergir do banco.

### C-3 — 🔴 `RootAccessStateReaderImpl` exige `f.code = 'ROOT'` — a pasta pessoal **não** satisfaz, e isso está certo

A query do reader junta `node_grant` com `folders` exigindo `f.code = 'ROOT'`, `level = 4`, e um
sujeito `company_user`/`organization_group` **ATIVO**.

**Colisão:** a pasta pessoal tem um `MANAGE` direto para o dono, mas `code = 'CUSTOM'`, então
**não** satisfaz a query. Isso é **desejado** — a pasta pessoal não deve abrir o tenant. Mas significa
que o dono de "Meus Documentos" **não tem** readiness: ele tem acesso à sua pasta e ainda assim o
`requireReadableRoot` pergunta pela raiz (C-1). As duas coisas precisam ser ditas na SPEC, senão
alguém "conserta" o reader para aceitar a pasta pessoal e **abre o tenant inteiro** para qualquer
membro. **Esse é o erro mais caro disponível nesta entrega**, e é por isso que C-1 é 🔴 e C-3 é 🔴:
a mesma mudança de uma linha (aceitar `CUSTOM`) tem efeitos opostos nos dois lugares.

### C-4 — 🟠 Breadcrumb com a raiz invisível: contrato de API muda

`FolderServiceImpl.breadcrumb` monta a trilha a partir de `path`, e `path` **inclui a raiz**
(`/rootId/childId/`). O serviço hoje devolve `Raiz / Filho` e a UI mostra "Raiz" como primeiro crumb.

Com o filtro, `Raiz` sai da trilha. `FolderControllerIT` (BDD-12) fixa o formato com um
`breadcrumb` de dois itens, e `AclPageProjectionIT` fixa `$[0].id` = root em `/tree`. Ambos **vão
quebrar** — e **devem** quebrar: são o teste do comportamento antigo.

**Contrapartida:** `FolderResponseDTO.parentId` de uma pasta de primeiro nível aponta para a **raiz
invisível**. A UI que renderiza "pai" a partir de `parentId` vai tentar navegar para um id que a
própria API de listagem nunca devolve. Ou a UI **ignora** `parentId` e usa o breadcrumb, ou o backend
precisa de um campo `parentVisible: false`. **Isto é uma mudança de contrato de DTO e precisa de
decisão na SPEC** — e o `ux-designer` precisa saber, senão desenha um breadcrumb quequebra.

### C-5 (ADR rev. 1) — 🟠 `FolderServiceImpl.create(name, null)` cria pasta de 1º nível **sem o usuário escolher**

> **Desambiguação:** esta é a colisão **C-5 do ADR rev. 1**. A colisão **C-5 do parecer** — atributo de
> não-compartilhável `shareable` — é outra coisa e está em §7.1.

`create` resolve `parentId == null` para `loadRoot(companyId)` e — **nota** — usa `loadRoot`, **não**
`requireReadableRoot`. Ou seja: `create` com pai nulo **não** exige readiness da raiz; ele exige
apenas `WRITE` no pai. Com a raiz fechada e o admin tendo `MANAGE` nela, o admin **cria** uma pasta
sob a raiz invisível sem que a tela tenha qualquer elemento que explique onde a pasta foi parar.

**Colisão com D4:** D4 diz que o usuário **escolhe** o destino. O backend continua aceitando
"sem destino" e produz um resultado invisível. **Decisão necessária na SPEC** (§6, item 3).

### C-6 (ADR rev. 1) — 🟠 `NodePermissionResolver` só faz `max()` — não há "negação"

> **Desambiguação:** esta é a colisão **C-6 do ADR rev. 1** (mecânica de permissão). A colisão **C-6 do
> parecer** — 503 que concatena motivo interno no corpo — é outra coisa e está em §7.1.

A resolução é um `max` estrito sobre os nós que participam da cadeia, com desempate pelo nó mais
próximo. **Não existe** conceito de "grant negativo" ou "excluir sujeito" em `node_grant`
(`chk_node_grant_single_subject` exige exatamente um sujeito, e o nível é `SMALLINT 1..4`).

**Consequência:** "o admin não vê a área pessoal" **não pode** ser expresso como "o admin tem um grant
menor". Só pode ser expressado como **"o admin não está na cadeia"** — que é o que
`inherit_permissions = FALSE` faz. Isso valida D6 na mecânica existente, mas significa que
**qualquer futuro `shareable=true`** (o compartilhamento de uma pasta pessoal) vai exigir **mecânica nova**
(negação explícita ou escopo de sujeito), não uma coluna. Registrado porque é a dívida que D6
**compra**: hoje `shareable=false` é o único enforcement, e essa frase é uma **promessa sobre o
futuro**, não só sobre o presente.

### C-7 — 🟡 `FolderCode` e `chk_root_parent` limitam a expressão do estado

`FolderCode` tem exatamente `ROOT` e `CUSTOM`; o CHECK só admite esses dois. A pasta pessoal **tem**
de ser `CUSTOM` (P-4). Isso é **sem colisão** — mas significa que a resposta à pergunta "é uma pasta
pessoal?" está em `owner_company_user_id`, e **qualquer** código novo que leia `code` para inferir
"pessoal" está errado. Registrar para a revisão.

### C-8 — 🟡 `Folder.FolderName` (2..120, sem `/`) e o rótulo fixo

O rótulo fixo "Meus Documentos" satisfaz o VO. Mas se o `name` **físico** for derivado do usuário
(C-2, opção i), ele **herda** essa validação — e um nome de usuário com 120+ caracteres, ou o
`uq_folders_company_parent_name`, entram no caminho. A derivação do `name` físico precisa de uma
regra de truncamento/normalização explícita na SPEC, ou o 2º usuário volta a falhar.

### C-9 — 🟡 Os 2 produtores que **não** publicam `TenantAdminAssigned` (`unblock` / `unblockGlobal`)

`CompanyUserServiceImpl.unblock` e `UserServiceImpl.unblockGlobal` mudam status para `ACTIVE` **sem
publicar nada**. São 2 arestas conhecidas que não passam pelo helper.

**Colisão direta com §3.3.2:** se o novo `TenantMemberActive` for publicado **no mesmo helper**, um
usuário que é `BLOCKED` e depois `UNBLOCK` **não** emite o evento. neste ADR isso é **inofensivo** —
a pasta já existe (foi criada quando ele ficou `ACTIVE` pela primeira vez) e o `processed_event`
garante que nem seria recriada. **Mas**: a dívida §8 continua, e se alguém "consertar" `unblock`
para emitir o evento depois, o `processed_event` vai **ignorar** (chave já marcada) — o que é
correto, e é a prova de que a chave por membership é a escolha certa.

O risco real é o oposto: um **convidado** (`PENDING_INVITE`) que **nunca** faz `accept` e é
`BLOCKED`/`REMOVED` — nunca foi `ACTIVE`, nunca teve pasta, e **não é offense** do gate (§3.4,
caso e). Correto, mas a SPEC precisa dizer isso para o gate não virar falso-positivo.

### C-10 — 🟡 `enforceDraftVisibility` + documentos dentro da área pessoal

`DocumentServiceImpl.projectDocumentWindow` e `enforceDraftVisibility` **descartam** um documento
`DRAFT` cujo nível efetivo é `inherited`. Dentro da área pessoal: o documento é criado por
`autoGrantCreator` (grant **direto** no documento), então `sourceResourceId == documentId` e
`inherited == false` — o `DRAFT` **aparece** para o dono. Correto.

Mas o `parent_folder_id` do documento é a pasta pessoal, e a **cadeia do documento** é
`[documento, pastaPessoal]` — a pasta fecha a caminhada, então **nada** de cima entra. Consistente
com D6. **Registrado para a implementação verificar**, porque é o ponto onde "subi um documento e ele
sumiu" apareceria, e a causa seria uma suposição errada sobre herança, não um bug de ACL.

### C-11 — 🟡 `documents` não pode ter a raiz como pai, e isso **não** muda

`ROOT_CANNOT_CONTAIN_DOCUMENTS` (`requireParentFolder`). A área pessoal tem `parent_id` = raiz, mas
ela **não é** a raiz, então **aceita** documentos. Nenhuma colisão. Registrado porque
"a pasta pessoal é filha da raiz" **parece** violar a regra e não viola — uma leitura apressada do
código pode "consertar" isso e quebrar a criação de documento.

---

## 7.1 Colisões descobertas **depois** da revisão 1 (parecer + SPEC rev. 4)

Acrescentadas na revisão 2. **Nenhuma apaga as colisões C-1..C-11 acima** — todas continuam válidas e
continuam válidas em simultâneo. A numeração é a do parecer; ver o aviso de numeração no topo de §7.

### B-1 — 🔴 `PUT /internal/folders/{id}/inheritance` com `inherit = true` **abre a área ao admin**

**Caminho real, verificado no código:**

```
access-control/web/internal  NodePermissionController:83-97    PUT /{id}/inheritance   @HasPermission("FOLDER_WRITE")
  → PermissionEndpointSupport:76-79                             setInheritance(FOLDER, id, inherit)
    → access-control/impl     NodeGrantServiceImpl:129-158    setInheritance   (guard único: requireManage, linha 133)
      → NodeInheritanceReader.setInheritPermissions:153
        → document/impl       DocumentNodeInheritanceReader:99-111    ÚLTIMA ESCRITA EFETIVA
```

**A falha, em três fatos que se combinam:**

1. `NodeGrantServiceImpl.setInheritance` (linha 129) **só valida o ramo `inherit == false`** (linhas
   135-152). Todo o bloco de proteção — "o nó não pode quebrar a herança sem `MANAGE` no nó **e** no
   pai" — executa **apenas** nesse ramo. O ramo `inherit == true` **não tem check nenhum**.
2. O guard do caminho é **só** `requireManage` (linha 133), e o guard disponível nesse caminho é
   exatamente `MANAGE` — que o **próprio dono** tem sobre a sua área pessoal, por `INV-02`. Nenhum veto
   por papel, permissão ou flag de UI sobrevive a isso: o solicitante malicioso satisfaz todos eles.
3. O endpoint carrega `@HasPermission("FOLDER_WRITE")`, concedido a `COMPANY_MEMBER` no **stage B**.
   Logo o vetor é alcançável por **qualquer membro puro**, não apenas por admin.

**Efeito:** com `inherit_permissions = TRUE` na área pessoal, a montagem da cadeia deixa de fechar no
nó, a cadeia passa a incluir o pai corporativo e a raiz, o `MANAGE` do admin entra no *fold* e o admin
lê a área pessoal. **Um único `PUT` fura D6**, que é requisito duro.

**Decidido: veto no serviço, no caminho real — e `FolderServiceImpl` é proibido nominalmente.** O veto
tem de morar **no caminho de escrita da herança** — ou na decisão (`NodeGrantServiceImpl:129`) ou na
última escrita efetiva (`DocumentNodeInheritanceReader:99`) — e **não** em `FolderServiceImpl`, porque
`FolderServiceImpl` **não participa** deste caminho: um veto ali satisfaz a leitura da SPEC e deixa a
escrita de herança aberta, que é exatamente o bypass de B-1. Isso é **proibição nominal**, nomeada, e não
omissão (ver `SPEC-022` M-26/M-27).

**A restrição de módulo que força a escolha (verificada nos `pom.xml`):**

| Módulo | Dependências declaradas | Consequência |
|---|---|---|
| `access-control/impl` | `commons-api`, `commons-impl`, `access-control-api`, `identity-api`, `organization-api`, `company-api` | **Não** tem `document-api`. Não pode consultar domínio de pasta. |
| `document/api` | `commons-api`, `metadata-api` | Não tem `access-control-api`. |
| `document/impl` | `document-api`, `metadata-api`, `identity-api`, `access-control-api`, `organization-api` | **Único** lugar com os dois lados. |

Logo o veto só cabe em **dois** lugares, e ambos precisam estar explícitos porque a escolha é **forçada
pela fronteira de módulos**, não por preferência:

1. **Guard no reader** — `document/impl` · `DocumentNodeInheritanceReader.setInheritPermissions`, a
   última escrita efetiva antes do banco. É o único ponto que é estrangulamento **de fato**: cobre o
   endpoint de hoje e qualquer chamador futuro, inclusive de script, sem depender de quem decide acima.
   **Recomendada** pelo parecer, não imposta.
2. **Porta invertida** — `access-control/impl` · `NodeGrantServiceImpl.setInheritance` decide e, para
   saber se o alvo é área pessoal, precisa de uma **porta nova declarada em `access-control/api` e
   implementada em `document/impl`**. Custo: reintroduz a dependência de que *todo chamador lembre de
   consultar o guard*.

**A escolha concreta é `[A CONFIRMAR]` no `PLAN.md`** (§9, Q-7 abaixo) e é decisão de arquitetura — este
ADR fixa o **efeito** e a **proibição**, não a forma.

**Veto em advice/controller é PROIBIDO, e por um motivo específico (não estilístico):** as ITs de
ponta a ponta (`IT-33`, `IT-34`, `IT-44`) **passariam** com um veto em advice ou controller, porque o
endpoint devolveria a recusa — e a mutação continuaria aberta para qualquer outro chamador do serviço ou
da porta. A única prova que pega essa classe é uma IT que **chame o serviço/porta sem `MockMvc`** e leia o
estado **fora** do caminho exercitado (`IT-48`, bloqueante de release). Proibir o veto na camada web é a
**razão** de essa IT existir.

### B-2 — 🔴 `POST /internal/folders/{id}/move` da própria área — **destrói isolamento e acesso do dono**

**Caminho real, verificado no código:**

```
document/web  POST /internal/folders/{id}/move
  → FolderServiceImpl:431   doMove
      → FolderServiceImpl:462  resetSubtreeGrants
          → deleteAllForResources      (apaga TODOS os grants do recurso — inclusive o MANAGE do dono)
          → FolderServiceImpl:506  resetInheritInFolders  →  FolderRepository:218 (JPQL, inherit = TRUE)
      → reparent
```

**A falha:** o caminho de `move` valida `WRITE` no próprio nó — que o dono tem — e então executa, nesta
ordem, a **limpeza de grants da subárvore**, que apaga o `MANAGE` do próprio dono; a **re-herança da
subárvore**, que força `inherit_permissions = TRUE` em toda a subárvore; e só então o reparent. Efeito
combinado: a área sai de baixo da raiz fechada, fica com herança aberta e perde o único grant que a
fechava. `INV-02` passa a ser falsificável por uma chamada do **próprio dono**, e o dono pode **perder o
acesso aos próprios documentos** — quebra de disponibilidade auto-infligida e silenciosa, que independe
do destino.

**Decidido: veto no serviço, e aqui ele fica no serviço de pasta — `FolderServiceImpl`, antes de
`resetSubtreeGrants` e antes do reparent. Sem ressalva.** A razão de este veto ser estrangulamento
completo, ao contrário do de B-1, é estrutural e verificável: **`resetInheritInFolders` tem um único
chamador** no repositório de pastas (`FolderServiceImpl:506`, dentro de `resetSubtreeGrants`, alcançável
só por `doMove:462`), e a limpeza de grants (`deleteAllForResources`) só é alcançável pela mesma chamada.
**Não existe segundo chamador**, portanto um veto antes dela cobre todo o caminho.

**Não criar veto para subpasta interna (VETO-3):** mover uma subpasta interna da área pessoal continua
**permitido**, quando o destino é gravável. O veto é sobre a **estrutura da área pessoal** (a pasta que a
define), não sobre a organização do conteúdo dentro dela; sem VETO-3 o produto perderia o fluxo normal de
organização sem qualquer ganho de segurança. Note que a de *re-herança* da subárvore interna, feita por
`resetInheritInFolders`, é inofensiva aqui: a cadeia continua fechada no nó pai, então o dono mantém
`MANAGE` efetivo e o admin continua em `404`.

### C-4 (parecer) — 🔴 Premissa falsa: `parent_id IS NULL` **não** é exclusivo da raiz

Este é o achado que motivou a revisão 2 deste ADR, e está detalhado em **§5.5**. Resumo
normativo: a forma vigente de `chk_root_parent` é
`CHECK ((code = 'ROOT' AND parent_id IS NULL) OR (code = 'CUSTOM'))` e a **segunda disjunta é satisfeita
independentemente de `parent_id`**, logo `CUSTOM` com pai nulo **passa**. Uma "segunda raiz" é
**representável** e é **invisível** a três mecanismos que dependem de `code = 'ROOT'`: o filtro de
visibilidade da projeção (§3.1), o reader de prontidão (`RootAccessStateReaderImpl`) e o gate de estado
de raiz.

**Decisão (responsável técnico, Q-8 = (a)):** **endurecer o CHECK por migration nova** (RF-13/INV-19 na
SPEC), de modo que `parent_id IS NULL ⇔ code = 'ROOT'`; migration nova no `dbupdate` do contexto
`document`, nome/versão `[A CONFIRMAR]`; **nunca** `ALTER` de migration aplicada; e, sobre dado violador
já existente, **falhar alto nomeando a empresa, sem convergir** (§5.5.4). O gate de estado
(`IT-49`/`IT-50`) permanece e é **defesa de detecção, não garantia primária**.

### C-5 (parecer) — 🟠 O atributo de não-compartilhável (`shareable`) **não existe no schema** — **NÃO DECIDIDO**

§3.2.1 fixa o **fato** "não compartilhável" como um dos três fatos que definem a área pessoal, e
`INV-04` fixa que ele é **recusado por tipo de sujeito** e que nenhum caminho o leva a `true`. O que **não
existe** é o atributo em si: `folders` não tem coluna `shareable`, e o mapa de mudança da revisão 1 da
SPEC nem a listava. Ou seja: **RF-05 e INV-04 dependem hoje de uma coluna que não foi criada.**

**As duas formas, e o custo de cada uma:**

| Forma | Como fica | Custo | Garante em banco? |
|---|---|---|---|
| **(a) Coluna** `shareable` com restrição de banco amarra `owner_company_user_id IS NOT NULL ⇒ shareable = FALSE` | migration nova no `dbupdate` de `document` + coluna na `FolderEntity` + `SchemaAlignmentTest` (gate TD-01) + atualização de `G-05` | migration + entity + gate de schema; e um segundo atributo booleano que precisa ser Sembrado no caminho de runtime, senão a provisão cria pasta com valor default divergente | **Sim**, para o atributo |
| **(b) Predicado derivado** de `owner_company_user_id IS NOT NULL`, sem coluna | "não compartilhável" deixa de ser estado e passa a ser **derivação**; nada a criar nem a semear | `G-01` e `IT-42` precisam ser **reescritos** para afirmar a derivação (e não uma coluna que não existe), sob pena de o gate consultar coluna inexistente | **Sim**, por construção — a derivação é tautológica |

**Custo comum às duas, e é o que a torna dívida:** na forma (a) sem restrição, um `UPDATE` de coluna — seed
novo, restore de dump, script de convergência — levaria o atributo a `true` e **nenhuma** IT de grant
acusaria, porque elas cobrem `replaceAll`, **não** o estado da coluna. Na forma (b) esse vetor não existe.

**Status: NÃO DECIDIDO. Decidir no `PLAN.md` antes de implementar RF-05/INV-04**, e o parecer classificou
isso explicitamente como **decisão de schema, não de implementação** — logo não é falha de segurança, mas
adiar é o pior caminho, porque significa implementar RF-05/INV-04 como se a coluna existisse. Registrado
como dívida (§8, item 8).

### C-6 (parecer) — 🟡 O `503` concatena o motivo interno no corpo — anti-oracle

`FolderServiceImpl.rootRepairRequired` (linha 593) monta a mensagem assim: `"ROOT_REPAIR_REQUIRED: " +
reason + "; authorized human repair and audit are required"` — o **motivo interno** ("root has no valid
MANAGE grant", e análogos) vai **para o corpo visível**.

**Colisão:** §3.5.1 e o risco 4 de §5.2 tratam o `503 ROOT_REPAIR_REQUIRED` como estado de produto
distinguido, e a SPEC rev. 4 (RF-09, §4.2) exige corpo com **código distinguível por campo** e mensagem
neutra **fixa**, que **não** distingue "raiz ausente" / "raiz aberta" / "raiz sem `MANAGE`". Distinguir as
causas no corpo transforma o 503 em **oráculo de estado interno da infraestrutura** para qualquer cliente
que receba o erro — antidirigido pelo próprio objetivo desta entrega, que é esconder a raiz. E há uma
tensão real a registrar: esconder a raiz tira a pista visual de que o tenant está quebrado, então o
diagnóstico tem de vir por outro caminho (o log, com request id e `company_id`).

**Decidido e corrigido na SPEC (não neste ADR):** código por campo + mensagem neutra fixa, **sem** motivo
interno; o motivo vai para o **log**. Prova: `IT-41`, com o contraste com um 503 genérico **sem** o
código. A tela de 503 continua sendo exigência de **diagnóstico**, não de autorização. Registrado aqui
porque a correção é **dentro do envelope de erro do readiness**, que é o contrato de C-1 (§5.5 não muda
isto) e de §3.5.1.

### R-2 — 🟡 `parent_id` de outra empresa é representável; órfã-por-deleção é **impossível por FK**

Verificado no schema (`V20260910005__create_folders.sql`):

| Caso | Status | Quem impede / como |
|---|---|---|
| Pasta `CUSTOM` órfã por **deleção** do pai | **Impossível** | **`ON DELETE RESTRICT`** na referência `parent_id` (linha 14) — **não** é o `chk_root_parent` que impede. Convém registrá-lo porque a revisão 1 atribuía a exclusividade estrutural ao CHECK, e um leitor pode supor que o CHECK é o que impede órfã |
| Pasta `CUSTOM` com `parent_id` apontando para nó de **outra `company_id`** | **Representável, e não impedido em banco** | Nada amarra o par: `chk_root_parent` é de uma linha só; `uq_folders_company_parent_name` inclui `company_id` mas **não** valida o pai; `uq_folders_root` é por tenant. Uma `CHECK` não expressa referência a outra linha, então nem a disjunção de dono de RF-13 resolveria; o meio em banco seria **FK composta** `(company_id, parent_id) → folders(company_id, id)` ou trigger |

**Gravidade e decisão: baixa, não bloqueante.** A projeção é escopada por `company_id` e a construção da
cadeia filtra por empresa do sujeito, então o vetor **não** foi encontrado como caminho de vazamento de
dados entre empresas. O que ele quebra é a **promessa de unicidade estrutural** — a premissa de que a
árvore tem uma âncora por tenant, que é a premissa de §3.2.1 — e propaga `path`/`depth` herdados de um pai
alienígena. **Defesa nesta entrega: gate de estado** (`IT-49`, dentro de `G-01`), que **detecta e nomeia** a
empresa, **não** uma constraint. É a mesma família de dívida de "detectado, não impedido" (C-5-parecer e
veto por modelagem). Registrado como dívida (§8, item 9).

**Nota de leitura, que importa mais do que parece:** as duas linhas desta tabela **não** se defendem pelo
mesmo mecanismo, e por isso `INV-19` (`parent_id IS NULL ⇔ code = 'ROOT'`, RF-13) **não** fecha este
caso — ele trata exclusividade do pai nulo, não coincidência de empresa entre pai e filho. A exclusividade
estrutural de `folders` é atributo de **duas** constraints (o CHECK e a FK), e as duas precisam ser
citadas separadamente quando uma invariante depende delas.

---

## 8. Dívidas registradas (NÃO decididas neste ADR)

1. **Eliminar de verdade a linha raiz.** Requer desenho de herança sem elo de truncamento, um
   readiness sem ponto de interrogação, e a retirada do `TenantRootProvisioningGateIT`. É a dívida
   que **mais** rende se algum dia for paga, e a que **mais** destrói se for atacada por partes.
2. **Árvore física no storage + mudança da assinatura da porta `ContentStorage`.** A área pessoal
   herda do mesmo problema: `path` é materialized path no banco, não no storage. Enquanto for assim,
   "mover" é `UPDATE` em massa de prefixo (`updateSubtreePaths`) e a área pessoal não é diferente
   da raiz nesse aspecto.
3. **`unblock` / `unblockGlobal`** — 2 arestas que não publicam o evento de membership. Ver C-9.
4. **Volume por empresa em tabela.** Relevante para C-2: enquanto o volume não for uma entidade, a
   raiz é a **única** referência estrutural compartilhada, e é por isso que a área pessoal depende
   dela.
5. **Retenção / purga da área pessoal de uma membership `REMOVED`.** Decidido aqui: **mantém**.
   A política de purga, com trilha de auditoria e janela de retenção, é dívida.
6. **Mecânica de "não compartilhavel" para o caso `shareable=true`.** Ver C-6: hoje existe apenas
   `false`; `true` exigiria negação explícita ou escopo de sujeito, que **não** existe.
7. **`parentId = null` na API web.** Decidido: rejeitar na web, manter no backend (§6, item 3). A
   remoção do fallback no backend é dívida.

### 8.1 Dívidas acrescentadas na revisão 2

As sete acima são da revisão 1 e **continuam válidas**. Estas seis entram na revisão 2:

8. **Atributo de não-compartilhável (`shareable`) como coluna de primeira classe** — colisão **C-5
   (parecer)**. O atributo não existe no schema e RF-05/INV-04 dependem dele. As duas formas (coluna com
   restrição, ou predicado derivado de `owner_company_user_id IS NOT NULL`) e o custo de cada uma estão
   em C-5; nenhuma está decidida. Encargo: `access-control` + `document`. Impacto se nunca paga: Q-4
   "permanente" fica sendo regra **aplicacional**, e um `UPDATE` de coluna — seed novo, restore de dump,
   script de convergência — levaria o atributo a `true` sem que nenhuma IT de grant acuse, porque elas
   cobrem `replaceAll`, não o estado da coluna. **Detectado** por `G-01`/`IT-42`, **não impedido**.
   Correspondente à dívida 10 da `SPEC-022`.
9. **`parent_id` apontando para pasta de outra empresa** — colisão/ressalva **R-2** (dívida 13 da SPEC).
   Representável, não impedido em banco, **baixa** gravidade, **não bloqueante**: quebra a promessa de
   unicidade estrutural e propaga `path`/`depth` de um pai alienígena, e não foi encontrado como caminho de
   vazamento entre empresas. **Detectado** por `G-01`/`IT-49`, **não impedido**. Encargo, se for paga: FK
   composta `(company_id, parent_id) → folders(company_id, id)`, o que exige índice único correspondente e,
   por coerência com `INV-19`, um teste de banco no formato de `IT-45`.
10. **Correção do ADR-022** — pré-requisito de implementação de RF-13, não dívida de produto. Registrada
    aqui apenas para rastreabilidade: **esta revisão 2 é o fulfilmento** do item. O que fica devendo é a
    regra derivada de leitura ("nenhuma invariante pode ser justificada por uma frase do ADR"), que é
    norma de SPEC e não dívida.
11. **Nome da coluna de dono em `folders`** — `[A CONFIRMAR]`. Este ADR escreve
    `folders.owner_company_user_id` por coerência com o nome da entidade; o nome exato e a entidade que a
    hospeda dependem da nomenclatura de `FolderEntity`/VO já adotada em `document/impl` e **não** devem
    ser inventados. Encargo: `document`. Correspondente ao item 1 de §9 da SPEC.
12. **DONO DE PRODUTO nomeado para a retenção de `REMOVED`** — 🔴 **bloqueante de produção**. A decisão
    técnica ("mantém") está registrada em §3.3.3 e Q-5; o que falta é o **nome**. A área pessoal de uma
    membership removida sobrevive, e isso é decisão de **retenção de dado de usuário**, não de arquitetura.
    Sem nome, a entrega não vai a produção — mas **merge** não é bloqueado por isto. Encargo: produto.
    Correspondente ao item 5 de §9 da SPEC e à dívida 5 (revisão 1) acima.
13. **Proteção da área pessoal por modelagem, não por veto** (B-1 e B-2, espelhando a dívida 1). Os vetos
    VETO-1 e VETO-2 são fail-closed e testados, mas continuam sendo **negação em código**: protegem
    enquanto ninguém escrever um caminho novo que os contorne. O detector `G-06` e a `IT-48` fecham a
    janela de hoje; **detectores não substituem invariante em banco**. Esta é a dívida mais próxima de C-4
    em forma, e o registro é proposital: C-4 era exatamente o caso em que um nó estrutural ficou sem
    restrição, e a área pessoal nasce com o mesmo perfil — agora com a mitigação explícita.

---

## 9. Perguntas abertas (para o `product-manager` / `security-engineer`)

> **Revisão 2 — o que mudou nesta seção.** As perguntas Q-1 a Q-6 da revisão 1 foram **respondidas** por
> decisões de produto/arquitetura já registradas, e **não** devem voltar a aparecer como abertas. Elas
> foram convertidas em registro (§9.1) e o que realmente continua aberto está em **§9.2**. A numeração
> original é preservada na §9.1 para que nenhum leitor possa reler a revisão 1 e achar algo pendente que já
> foi decidido.

### 9.1 Perguntas da revisão 1 — respondidas (não reabertas)

| # | Pergunta original | Status | Decisão |
|---|---|---|---|
| **Q-1** | A área pessoal é **exceção** ao `requireReadableRoot`? (a mais importante, colisão C-1) | ✅ **Respondida — (a), exceção por owner** | O readiness aceita `MANAGE` na área pessoal **somente** quando o solicitante corrente é o **dono**, `ACTIVE`, na mesma empresa, e **não** por simples existência da linha. Admin **não** passa. **A recomendação do arquiteto (de não criar exceção) foi rejeitada** e é **decisão de produto com risco aceito** — não deve ser re-sugerida como se fosse pendência. A consequência é a propriedade mais fraca "nenhum membro que não seja dono de área pessoal consegue ler em um tenant sem `MANAGE` válido na raiz", registrada em forma normativa na SPEC §0.2, com rollback nomeado. Ver colisão **C-1** acima: o gate é anterior e independente da área pessoal |
| **Q-2** | O `name` **físico** da área pessoal é derivado do usuário ou o índice é relaxado? (colisão C-2) | ✅ **Respondida — (i), `name` derivado** | `uq_folders_company_parent_name` **não** é tocada; slug + sufixo desambiguador determinístico; rótulo exibido separado do nome físico. D5 fica **literalmente** satisfeito. Colisão C-2 resolvida |
| **Q-3** | `FolderResponseDTO` ganha `displayName`/`parentVisible`, ou a UI ignora `parentId`? (colisão C-4 do ADR) | ✅ **Respondida — ganha os dois campos** | Contrato de DTO muda; a UI **não** precisa adivinhar se o pai é navegável. Colisão C-4 do ADR resolvida |
| **Q-4** | `shareable` é flag **permanente** ou atributo **editável**? (colisão C-6 do ADR) | ✅ **Respondida quanto ao comportamento / ⬜ aberta quanto à forma** | **Permanente**: não implementar `shareable = true` nesta entrega; a dívida de mecânica de negação (item 6 de §8) fica inteira. **Mas a forma — coluna com CHECK ou predicado derivado — segue NÃO decidida**: ver colisão **C-5 (parecer)** e §9.2, Q-3 |
| **Q-5** | Confirmar com produto que a área pessoal **sobrevive** a `REMOVED` | ⚠️ **Decisão técnica tomada; falta o dono** | A decisão técnica é "**mantém**", registrada em §3.3.3. O que permanece aberto **não é técnica**: é o **DONO DE PRODUTO nomeado** para a retenção. Ver §9.2, Q-4 |
| **Q-6** | A tela de `503 ROOT_REPAIR_REQUIRED` distinguida entra **nesta** entrega ou é dívida? | ✅ **Respondida — SIM, entra** | Obrigatória, e a ausência é falha de aceite, não dívida: esconder a raiz **aumenta** a chance de o usuário ver um erro que não consegue actionar, porque a raiz era a pista visual. Ver §3.5.1 e §5.2 item 4 |

### 9.2 O que continua aberto (revisão 2)

Ordenado por quem consegue responder. As duas primeiras são decisões de **arquitetura** e fecham no
`PLAN.md`; a terceira é de **produto** e é a única que bloqueia produção.

1. **Ponto de entrada do veto de VETO-1 — forma 1 vs forma 2.** Colisão **B-1**. Escolher **uma** das
   duas, e declarar a escolha **antes** de implementar:
   - **Forma 1 — guard no reader:** a recusa mora em `document/impl` · `DocumentNodeInheritanceReader.setInheritPermissions` (a última escrita efetiva). **Recomendada** pelo parecer, por ser o único ponto que sobrevive a um caminho de escrita novo. Não exige porta nova.
   - **Forma 2 — porta invertida:** a recusa mora em `access-control/impl` · `NodeGrantServiceImpl.setInheritance` (a decisão), apoiada em porta nova declarada em `access-control/api` e implementada em `document/impl`. Custo: reintroduz a dependência de que *todo chamador lembre de consultar o guard*.

   **O que já está fechado e não é escolha:** o veto **não** pode ser implementado em `FolderServiceImpl`
   (não está no caminho de escrita da herança), a restrição de módulo é `access-control/impl` **não**
   depende de `document-api`, e o veto de **VETO-2 permanece** em `FolderServiceImpl` (B-2 fechado sem
   ressalva). Enquanto não for escolhida, M-26/M-27 estão especificados **por efeito** — nenhum caminho
   de escrita de herança consegue levar a área pessoal a `inherit_permissions = TRUE` —, e é isso que a
   `IT-48` testa.
2. **Nome e versão da migration de RF-13, e nome da coluna de dono.** §5.5.3 e dívida 11. O padrão é
   `V{YYYYMMDD}{NNN}__...` no `dbupdate` do contexto `document`; a data é a da escrita e o número é o
   sequencial livre do módulo na data. **Nunca** editar migration aplicada. O **nome da coluna de dono**
   (`owner_company_user_id` neste ADR) é `[A CONFIRMAR]` contra `FolderEntity`/VO reais.
3. **Atributo de não-compartilhável: coluna ou predicado derivado.** Colisão **C-5 (parecer)**. Decidir
   **antes** de implementar RF-05/INV-04. As duas formas e o custo de cada uma estão em C-5; o ponto
   operacional é que, na forma (b), `G-01` e `IT-42` precisam ser reescritos para afirmar a derivação.
4. **🔴 DONO DE PRODUTO para a retenção de `REMOVED`.** Dívida 12, e o único item desta lista que é
   **bloqueante de produção** (não bloqueia merge). A decisão técnica está tomada; falta o nome.
5. **Coerência de envelope de erro com C-6 (parecer).** Colisão **C-6 (parecer)**: o `503` hoje
   concatena o motivo interno no corpo. O comportamento desejado está decidido na SPEC (código por campo,
   mensagem neutra fixa, motivo no log), mas **qual componente materializa o envelope** — `document/web`
   e/ou advice global — é `[A CONFIRMAR]`, e o registro de erro atual transportar apenas status significa
   que o campo de código pode exigir **extensão do contrato de erro**, e não apenas do advice.
6. **Coerência do gate com a forma escolhida em (1).** Se a forma escolhida for a 2, o gate de bypass
   (`G-06`) precisa ancorar no ponto da decisão **e** no leitor; se for a 1, a `IT-48(c)` deixa de ser
   condicional. Não é uma decisão independente — é consequência de (1), e está registrada para que ninguém
   a trate como fechada.

- **Q-1 (a mais importante, C-1):** a área pessoal é **exceção** ao `requireReadableRoot`? A
  recomendação do arquiteto é **não** — mas isso significa que um tenant **sem admin ativo** tem
  membros `ACTIVE` com "Meus Documentos" **inalcançável**. Aceitável? Ou o gate de readiness deve
  ser estendido para aceitar um `MANAGE` em **qualquer** pasta do tenant (o que muda a semântica de
  `noValidManage` e exige reavaliar `RootAccessStateReaderImpl` e `RootClosedIT`)?
- **Q-2 (C-2):** o `name` **físico** da área pessoal é derivado do usuário (recomendado) ou o
  índice de unicidade de nome é relaxado? A escolha define se a área pessoal tem um rótulo em dois
  níveis ou se a plataforma aceita nomes duplicados.
- **Q-3 (C-4):** `FolderResponseDTO` ganha `displayName`/`parentVisible`, ou a UI passa a ignorar
  `parentId` e usar só o breadcrumb?
- **Q-4 (C-6):** `shareable` é uma flag **permanente** (área pessoal sempre `false`, corporate
  sempre `true`), ou é um atributo **editável** de qualquer pasta? A segunda opção exige a mecânica
  de dívida 6 **agora**, não depois.
- **Q-5 (§3.3.3):** confirmar com produto que a área pessoal **sobrevive** a `REMOVED`. A decisão
  técnica é "mantém", mas ela é uma decisão de **retenção de dado do usuário** e precisa de dono de
  produto, não só de arquitetura.
- **Q-6 (§3.5):** a tela de `503 ROOT_REPAIR_REQUIRED` distinguido entra **nesta** entrega ou é
  dívida? Sem ela, esta entrega **aumenta** a chance de o usuário ver um erro que não consegue
  actionar, porque a raiz — que era a pista visual — sumiu.

> **rev.3 (2026-10-15):** implementado em `acl-member-root-personal` — owner + provisão same-tx + veto + imutabilidade. Ver `.spec/archive/20261015-acl-member-root-personal/`.
