# SPEC-022 — Ocultar a raiz física e introduzir "Meus Documentos"

**Data**: 2026-09-28 · **Revisão**: **4** · **Status**: pronta para PLAN/TASKS (revisão 4) · **Batch**: implementação (SPEC apenas, nenhum código)
**Origem**: `ADR-022-ocultar-raiz-e-meus-documentos.md` (mesmo diretório)
**Parecer de segurança**: `SECURITY-REVIEW-022.md` (mesmo diretório) · **Addendum de revalidação**: `SECURITY-REVIEW-022-ADDENDUM-rev3.md` (mesmo diretório, veredito **🟡 aprovado com ressalvas**)
**Escopo**: bounded context `document` (árvore de pastas) + `access-control` (porta de raiz, `replaceAll`, veto de escrita) + `identity` (evento de onboarding)
**Natureza desta SPEC**: prescritiva. As decisões D1–D6, as alternativas rejeitadas (R-1..R-6, P-1..P-12) e as colisões C-1..C-11 **não são re-explicadas aqui** — são referenciadas por identificador do ADR. O que esta SPEC acrescenta são os requisitos funcionais, as invariantes formais, o contrato de API, o mapa de mudança, a matriz de testes e as dívidas.

## Histórico de revisões

| Rev | Data | Origem | O que mudou |
|---|---|---|---|
| 1 | 2026-09-28 | Escrita inicial a partir do ADR-022 | RF-01..RF-11, INV-01..INV-16, Matriz de autorização, 9 dívidas, 32 ITs, 9 UTs, 5 gates |
| **2** | 2026-09-28 | **`SECURITY-REVIEW-022` — veredito 🔴 BLOQUEADO** | Correção do bloqueio por **cobertura**, não por decisão: novo **RF-12** (veto de escrita sobre a área pessoal) com VETO-1/VETO-2/VETO-3, **INV-17** e **INV-18**, causa raiz estrutural registrada (§0.1), 12 ITs novas (**IT-33..IT-44**), reescrita de **RF-08** por C-1/C-2/C-3, envelope 503 sem vazamento de causa interna (C-6), mapa de mudança ampliado (M-12 corrigido por C-5, M-26..M-30 novos), gates ampliados (G-01/G-06), e risco de processo novo (R-11). |
| **3** | 2026-09-28 | **Decisão do responsável técnico sobre C-4** (Q-8): **endurecer `chk_root_parent` por migration**; a alternativa (b), gate de estado, é **descartada como mitigação** e permanece apenas como **dupla defesa** já existente | Novo **RF-13** (endurecimento do CHECK por migration, com passo prévio de detecção/convergência que **falha alto nomeando a empresa**), nova **INV-19** (`parent_id IS NULL ⇔ code = 'ROOT'`), **IT-45/IT-46** novas e **IT-40** deixe de ser condicional na camada de banco, **M-31** nova, **G-01** ampliado para incluir a checagem como dupla defesa, dívida 12 (gate redundante para este caso), **§9 item 7** reescrito de decisão aberta para decisão fechada, e **§9 item 11** nova com a pendência de correção do `ADR-022` (pré-requisito de implementação). O ADR **não** foi reescrito. |
| **4** | 2026-09-28 | **`SECURITY-REVIEW-022-ADDENDUM-rev3.md` — veredito 🟡 APROVADO COM RESSALVAS** (B-1 e B-2 fechados; 4 ressalvas objetivas + ITs) | **Correção de R-3 — a revisão 3 apontava o serviço errado.** **M-26** corrigido: o veto de VETO-1 **não** vive em `FolderServiceImpl` (que não está no caminho de escrita da herança) e passa a ser especificado na **decisão de escrita de herança** (`NodeGrantServiceImpl:129`) e/ou na **última escrita efetiva** (`DocumentNodeInheritanceReader:99`), com a **restrição de dependência de módulo** (`access-control/impl` **não** depende de `document-api`) declarada e a escolha concreta marcada `[A CONFIRMAR]`. **M-27** reescrito no mesmo eixo. **UT-10** corrigido (afirmava o oposto de M-26). **RF-12** reescrito para dizer **onde cada veto age**. **IT-48** nova (obrigatória, **bloqueante de release**), **IT-49/IT-50** novas no gate G-01, **IT-37** ganha o terceiro caso (R-1), **IT-33/IT-34** com estágio explícito (R-5), **R-2** registrada (pai cross-tenant representável, dívida 13), **M-32** nova (porta invertida, condicional), **R-17** nova, e **rollback de M-31** nomeado em §10.2. |

**Nota de revisão 4 (por que esta revisão existe):** a revisão 3 foi **aprovada com ressalvas**, e a ressalva **R-3** é uma **contradição interna** desta SPEC: M-26 indicava `FolderServiceImpl` como ponto de entrada do veto de VETO-1, e `FolderServiceImpl` **não está no caminho de escrita da herança** (caminho real conferido no parecer: `NodePermissionController:83` → `PermissionEndpointSupport:76` → `NodeGrantServiceImpl:129` → `DocumentNodeInheritanceReader:99`, esta última a **última escrita efetiva**). A revisão 3 **satisfazia M-26 ao pé da letra sem fechar B-1** — e, pior, o oposto era afirmado em UT-10, de modo que a SPEC dizia simultaneamente que o veto estava e não estava no caminho. Esta revisão desfaz a contradição. **VETO-2 não foi tocado**: o parecer confirmou que o veto em `FolderServiceImpl`, antes de `resetSubtreeGrants`, é estrangulamento completo (o único chamador de `resetInheritInFolders`), e B-2 está fechado sem ressalva.

**Contagem da revisão 4**: **13 RF** (RF-01..RF-13) · **19 invariantes** (INV-01..INV-19) mais **INV-03b**, que subdivide INV-03 para fixar as três checagens de prontidão · **50 ITs** (IT-01..IT-50, sendo 3 novas em §6.2.3) · **11 UTs** (UT-01..UT-11) · **6 gates** (G-01..G-06, com G-01 ampliado) · **32 itens de mapa de mudança** (M-01..M-32) · **17 riscos** (R-1..R-17) · **13 dívidas**.

**Contagem da revisão 3** (histórico): **13 RF** (RF-01..RF-13) · **19 invariantes** (INV-01..INV-19) mais **INV-03b** · **47 ITs** (IT-01..IT-47, sendo 3 novas em §6.2.2) · **11 UTs** (UT-01..UT-11) · **6 gates** (G-01..G-06) · **31 itens de mapa de mudança** (M-01..M-31) · **12 dívidas** · **16 riscos** (R-1..R-16).

**Contagem da revisão 2** (histórico): **12 RF** (RF-01..RF-12) · **18 invariantes** (INV-01..INV-18) mais **INV-03b**, que subdivide INV-03 para fixar as três checagens de prontidão · **44 ITs** (IT-01..IT-44, sendo 12 novas em §6.2.1) · **11 UTs** (UT-01..UT-11) · **6 gates** (G-01..G-06) · **30 itens de mapa de mudança** (M-01..M-30) · **11 dívidas**.

**Por que a revisão 2 existe:** a revisão 1 foi bloqueada pelo `SECURITY-REVIEW-022` por dois caminhos de escrita de **estado** (`PUT /inheritance` e `POST /move`) que quebram INV-02/D6 e que nenhuma IT da revisão 1 detectava. A correção escolhida pelo usuário em 2026-09-28 é **OPÇÃO (B) — veto no serviço**: negação explícita de domínio, aplicada antes de qualquer escrita de grant, fail-closed. A alternativa (endurecer `setInheritance`) está **fora do escopo do ADR** e não foi adotada.

**Status do parecer (leitura correta):** o veredito do `security-engineer` foi 🔴 **BLOQUEADO pela cobertura, não pela decisão**. A decisão de projeto Q-1=(a) — exceção de readiness por owner — foi considerada **defensável**, e R-1 foi julgado **aceitável com registro normativo**. O próximo leitor **não** deve concluir que a decisão do usuário foi rejeitada: ela foi mantida, com três condições (C-1, C-2, C-3) e com a propriedade enfraquecida escrita de forma normativa em §0.2.

---

## 0. Decisões fechadas pelo usuário (2026-09-28) — LEI, não reabrem

| Q | Resposta | Efeito normativo nesta SPEC |
|---|----------|-----------------------------|
| **Q-1** (C-1) | **(a) EXCEÇÃO POR OWNER** | O readiness (`requireReadableRoot` / `RootAccessState.noValidManage()`) aceita `MANAGE` na área pessoal **somente quando o solicitante é o DONO**. Admin **não** passa por essa exceção. Ver RF-08 e INV-03. |
| **Q-2** (C-2) | **SIM — `name` físico derivado do usuário** (slug + sufixo desambiguador) | `uq_folders_company_parent_name` **não** é tocada. O rótulo exibido é separado do nome físico. Ver RF-02 e RF-06 (`displayName`). |
| **Q-3** (C-4) | **SIM — `FolderResponseDTO` ganha `displayName` + `parentVisible`** | Contrato de DTO muda (RF-06). A UI **não** precisa adivinhar se o pai é navegável. |
| **Q-4** (C-6) | **PERMANENTE** | `shareable=false` é fixo nesta entrega. **NÃO** implementar `shareable=true`. A dívida 6 do ADR (mecânica de não-compartilhável) fica inteira. |
| **Q-5** (§3.3.3) | **SOBREVIVE** | Área pessoal sobrevive a `REMOVED`/block/unblock. Retenção de dado do usuário — precisa de DONO DE PRODUTO nomeado; sem nome, é **pendência bloqueante de produção**. Ver §8 dívida 5 e §9. |
| **Q-6** (§3.5) | **SIM** | Entra tela de `503 ROOT_REPAIR_REQUIRED` **distinguida**, com instrução acionável e **sem retry cego**. Ver RF-09. |
| **D6** (reafirmado 2x, requisito duro) | "Meus Documentos" visível **SÓ ao dono** | Admin **não** vê por herança, nem por `MANAGE` no tenant, nem em listagem global. Isso **elimina** a necessidade de grant negativo neste escopo. Ver INV-02 e a Matriz de Autorização. |
| **Q-7** (`SECURITY-REVIEW-022`, 2026-09-28) | **(B) VETO NO SERVIÇO** — fechar B-1/B-2 por negação explícita de domínio, não por hardening de `setInheritance` | A área pessoal é tratada como **nó estrutural imutável quanto a estrutura**, simétrico a `ROOT_IMMUTABLE`: o dono é o único sujeito que poderia tentar mutá-la, e ainda assim é **recusado**. Ver RF-12, INV-17, INV-18 e §1.1. |
| **Q-8** (**C-4**, 2026-09-28, responsável técnico) | **(a) ENDURECER O CHECK POR MIGRATION** — a restrição `chk_root_parent` passa a proibir qualquer `CUSTOM` (ou código não-raiz) com `parent_id IS NULL`, de modo que `parent_id IS NULL` volte a ser **exclusivo da raiz**. A alternativa (b), gate de estado, é **descartada como mitigação** — não como complemento | C-4 deixa de ser decisão de schema pendente e passa a ser **RF-13 + INV-19**, com plano de migration **nova** (nunca `ALTER` de migration aplicada), **passo prévio de detecção/convergência que falha alto nomeando a empresa**, IT-40 **não condicional**, IT-45/IT-46 novas, **M-31**, G-01 ampliado como **dupla defesa**, dívida 12 (gate redundante neste caso) e **pendência de correção do ADR-022** (§9 item 11) como pré-requisito de implementação. Ver RF-13, INV-19, §9 itens 7 e 11. |

**Por que Q-1 é requisito de segurança e não apenas de UX:** a exceção é aberta apenas para o dono, e a checagem é feita sobre o vínculo `owner_company_user_id` do solicitante corrente. Um `COMPANY_ADMIN` que descubra a pasta pessoal de outro membro **não** obtém readiness por ela. A IT negativa correspondente é obrigatória (ver §6, IT-10).

### 0.1 Causa raiz estrutural registrada (lição, não incidente pontual)

O `SECURITY-REVIEW-022` achou que a falha **não é** um bug de guarda faltando em dois métodos, e sim uma escolha estrutural: **usar dois booleanos (`inherit_permissions`, `shareable`) como único mecanismo de enforcement**, sem restrição de banco que amarre o estado, e sem veto de domínio que negue a mutação.

Consequência dessa escolha, e a razão de os dois achados serem da mesma família:

1. Nenhum booleano **impede** a operação — ele apenas descreve o estado. Quem decide é o caminho de escrita, e o caminho de escrita não pergunta.
2. Os dois caminhos que furam o requisito duro D6 são **mutações de estado**, não escritas de grant. Por isso **nenhuma** das defesas projetadas os cobre: a recusa "sujeito ≠ dono" de RF-07 vive em `replaceAll`; `requireLastManage` e `requireAnotherManageOnClosedNode` cuidam de remoção de grant; o anti-oracle 404 vive no `AclGate`. Todas são defesas de **grant** e nenhuma é defesa de **estrutura**.
3. O guard disponível nesses dois caminhos é apenas `requireManage`, e **o dono tem `MANAGE` na própria área pessoal** — por INV-02. Ou seja: a única permissão que existe sobre o nó é exatamente a que o solicitante malicioso tem. Nenhum veto por papel, permissão ou UI sobrevive a isso, porque o dono satisfaz todas elas. `@HasPermission("FOLDER_WRITE")`/`FOLDER_MOVE` é concedido a `COMPANY_MEMBER` no stage B, o que torna os dois caminhos alcançáveis por qualquer membro puro, e não apenas por `COMPANY_ADMIN`.
4. A defesa correta para um nó estrutural é **negação explícita no serviço**, aplicada **antes** de qualquer escrita de grant ou de estado, expressa **por tipo de nó** (nunca por papel, permissão ou flag de UI), e **fail-closed**. É a mesma forma da `RootImmutableException` que já protege a raiz de renomear/mover/deletar.

**Regra que a área pessoal ensina (normativa, e registrada no Brain):** *quando um atributo booleano é usado como precondição de segurança, ele precisa ser acompanhado de um veto de domínio que torne a transição proibida — o booleano passa a ser consequência, não garantia.* `ROOT_IMMUTABLE` e o veto de escrita da área pessoal (RF-12) são o mesmo mecanismo aplicado a dois nós estruturais; qualquer nó estrutural novo precisa dos dois, na mesma entrega.

### 0.2 Propriedade normativa enfraquecida por Q-1=(a), com registro

O `SECURITY-REVIEW-022` exige que a SPEC **declare** a perda de propriedade em vez de deixá-la implícita (a IT-10/IT-11 fixa exatamente esta frase). Em forma normativa:

> **Nenhum membro que não seja dono de área pessoal consegue ler em um tenant sem `MANAGE` válido na raiz.** Membros `ACTIVE` que **são** donos de área pessoal **conseguem** ler nesse tenant, e apenas o conteúdo que a ACL já lhes concede.

A propriedade anterior — *"nenhum membro consegue ler em um tenant sem admin ativo"* — deixa de ser invariante e vira esta, mais fraca. É decisão de produto com risco aceito, mitigada por C-1/C-2/C-3 e pelo Degrau 3 de rollback (§10.2), que é a primeira resposta a qualquer suspeita de vazamento de readiness.

### 0.3 Premissa falsa que a revisão 1 aceitou como dada, e que a decisão Q-8 restaura (rev. 3)

A revisão 1 desta SPEC **aceitou como premissa** a afirmação de que a restrição `chk_root_parent` já garantia que `parent_id = NULL` é **exclusivo da raiz** — a afirmação vem da alternativa **P-3** do `ADR-022`, e a revisão 1 a repetiu inclusive na seção de mapa de mudança, listando a constraint entre o que estava **sem mudança**.

Essa premissa é **tecnicamente falsa**, e a revisão 2 já tinha registrado a suspeita (C-4) sem fechá-la. A forma vigente da restrição é `CHECK ((code = 'ROOT' AND parent_id IS NULL) OR (code = 'CUSTOM'))`: a segunda disjunta é satisfeita **independentemente de `parent_id`**, de modo que uma pasta `CUSTOM` com `parent_id IS NULL` **passa** a restrição.

Duas consequências, ambas normativas nesta revisão:

1. **A garantia que o ADR citava como dada volta a ser verdadeira — por migration, e não por restrição já existente.** Com RF-13 aplicado, `parent_id IS NULL` é de fato exclusivo da raiz, e INV-19 passa a ser uma invariante **de banco**, verificada no instante de cada escrita, e não uma convenção de aplicação. A diferença é de grau, não de forma: enquanto a garantia não existiu, ela foi um **pressuposto**; depois de RF-13, ela é um **fato verificado**.
2. **Essa garantia precisa ser reescrita no `ADR-022`, e a pendência é pré-requisito de implementação.** Enquanto o ADR afirmar que `chk_root_parent` já garante a exclusividade, ele descreve um estado de schema que não existe — e um leitor que confie na frase do ADR pode concluir que a invariante já é respeitada e **não implementar RF-13**. O ADR **não** foi reescrito nesta revisão: registrar a pendência é o que cabe à SPEC (ver §9 item 11), e a correção do ADR cabe ao **arquiteto**.

**Regra de leitura decorrente (normativa):** nenhuma invariante desta SPEC pode ser justificada por uma frase do ADR. Quando a invariante for sustentada por restrição de banco, a SPEC tem de citar a **forma da restrição** e a **migration que a estabelece**. A frase do ADR é contexto, não prova.

### 0.4 Veredito do addendum de revalidação (rev. 4) e o que ele fecha

O parecer de revalidação da revisão 3 está em `SECURITY-REVIEW-022-ADDENDUM-rev3.md` (mesmo diretório) e tem veredito **🟡 APROVADO COM RESSALVAS**. Ele **não** é editado por esta SPEC; o que esta seção registra é o seu efeito normativo.

| Elemento | Veredito do addendum | Encaminhamento na revisão 4 |
|---|---|---|
| **B-1** (`PUT /inheritance` com `inherit = true` abre a área ao admin) | **Fechado pelo contrato** de RF-12, com **ressalva de ponto de entrada** (R-3) | Contrato mantido; o **ponto de entrada** é corrigido em RF-12, M-26, M-27 e UT-10, e a prova de residência do veto passa a ser a **IT-48** |
| **B-2** (`move` da área destrói isolamento e acesso do dono) | **Fechado, sem ressalva** — veto antes de `resetSubtreeGrants` é estrangulamento completo, porque `resetInheritInFolders` tem **um único** chamador | **Não tocado.** O veto de movimento permanece em `FolderServiceImpl`, e M-28 permanece como está |
| **C-1..C-6** | ✅ resolvidos ou satisfatoriamente declarados | Sem mudança de conteúdo; C-5 segue decisão aberta (§9 item 8) |
| **R-1** (falta o caso "rebaixado a `READ`" em IT-37) | Condição objetiva | **Fechado**: IT-37 passa a ter **três** casos, sendo o terceiro o `MANAGE` rebaixado a `READ` ⇒ 503 |
| **R-2** (`parent_id` de outra empresa representável) | **Não bloqueante**; detectar e nomear é aceitável, impedir não é exigido | **Fechado por registro**: §0.4.1, dívida 13, IT-49 |
| **R-3** (M-26 contradiz UT-10/M-27 sobre o ponto de entrada de VETO-1) | Contradição interna a desfazer **antes do `PLAN.md`** | **Fechado**: M-26/M-27/UT-10 corrigidos; a restrição de dependência de módulo é declarada |
| **R-4** (C-5 continua decisão aberta) | Decisão de schema, não falha de segurança; fechar no `PLAN.md` | **Permanece aberto** (§9 item 8, dívida 10) — declarado, não fingido |
| **R-5** (as ITs de veto não provam o estágio em que rodam) | Registrar o estágio e rodar IT-33/IT-34 explicitamente no estágio permissivo | **Fechado**: IT-33/IT-34 passam a exigir `ATLAS_ACL_L1_STAGE=B` explicitamente |
| **Observação menor** (reversão de M-31 não nomeada em nenhum degrau de rollback) | Convém nomear, porque R-16 é o risco de maior impacto | **Fechado**: §10.2 nomeia a reversão de M-31 como **reversão sem perda** |
| **IT-48** (obrigatória, bloqueante de release) | Exigida: nenhuma IT de veto é de fato sem `MockMvc` | **Incorporada** em §6.2.3 |
| **IT-49 / IT-50** (gate) | Exigidas no G-01 | **Incorporadas** em §6.2.3 e no G-01 |

#### 0.4.1 R-2 — `parent_id` apontando para pasta de outra empresa é representável (registro, não reparo)

O addendum verificou no schema que **uma pasta de uma empresa pode ter `parent_id` apontando para um nó de outra empresa**, e que nada amarra o par: `chk_root_parent` é de uma linha só; `uq_folders_company_parent_name` inclui `company_id` mas não valida o pai; `uq_folders_root` é por tenant. **INV-19, como redigido (`parent_id IS NULL ⇔ code = 'ROOT'`), não cobre este caso** — ela trata exclusividade do pai nulo, não coincidência de empresa entre pai e filho.

Registro de como cada lacuna deste tipo é fechada neste schema, porque a SPEC atribui a exclusividade estrutural ao CHECK e um leitor pode supor que o CHECK é o que impede tudo:

- **Órfã por deleção — impossível, e quem impede é a FK, não o CHECK.** A referência de `parent_id` é restritiva (`ON DELETE RESTRICT`), de modo que uma pasta `CUSTOM` não fica órfã quando o pai é deletado. Convém registrá-lo porque a exclusividade estrutural **não** é atributo de uma constraint só: parte vem do CHECK, parte vem da FK, e as duas precisam ser citadas separadamente quando uma invariante depende delas.
- **Pai de outra empresa — representável, e não impedido em banco.** A disjunção de dono que RF-13 menciona como `[A CONFIRMAR]` **opcional** não resolveria isso mesmo se existisse: um `CHECK` não expressa referência a outra linha, de modo que o meio em banco seria uma FK composta sobre o par empresa/pai, ou um trigger. **Não é o CHECK que impede, e esta SPEC não afirma que seja.**

**Gravidade e decisão:** o `security-engineer` classificou como **não bloqueante**. A projeção é escopada por `company_id` e a construção da cadeia filtra por empresa do sujeito, de modo que o vetor quebra a **promessa de unicidade estrutural** — a premissa de que a árvore tem uma âncora por tenant — e propaga `path`/`depth` herdados de um pai alienígena, **não** um vazamento de dados entre empresas. **A defesa nesta entrega é um gate de estado (IT-49, dentro de G-01)**, que detecta e nomeia a empresa, e **não** uma constraint. Registrado como **dívida 13**. O `PLAN.md` **não** é obrigado a fechá-la em banco; se quiser, o meio é a FK composta — e nesse caso ela passa a exigir um teste de banco no formato de IT-45, por coerência com INV-19.

---

## 1. Requisitos funcionais

Cada RF traz **Critério de aceite verificável** — ou seja, algo que um teste automatizado (unit, IT ou gate) asserta. Nenhum critério depende de inspeção visual.

### RF-01 — Ocultar a raiz física em toda projeção de pasta

A raiz física (`folders.code = 'ROOT'`) **nunca** aparece em nenhuma projeção de pasta dirigida a cliente: grid de listagem, listagem de filhos, árvore e breadcrumb.

**Critério de aceite:**
- `GET /internal/folders` (F2): o `id` da raiz do tenant **não** aparece em nenhum elemento de `content`, e o total reportado é o total do conjunto **já filtrado** (invariante B7.1 do ADR preservada: `total == items visíveis depois da projeção`).
- `GET /internal/folders/{id}/children` (F8): a raiz nunca aparece como item de retorno.
- `GET /internal/folders/tree` (F3): a raiz **não** é o nó raiz do resultado. A resposta começa nas subárvores de primeiro nível, **sem ancestral sintético**.
- `GET /internal/folders/{id}/breadcrumb` (F9): a trilha não contém a raiz como primeiro item. Uma pasta de primeiro nível devolve breadcrumb de **um** item.
- O filtro é aplicado como passo do `ProjectionStep` (ADR §3.1), **não** no `FolderRepository`: os caminhos de cascata (`findSubtree`, `findSubtreeIdsRecursive`, `updateSubtreePaths`, `resetInheritInFolders`, `lockOrderedForUpdate`) continuam vendo a raiz. Teste de comportamento equivalente: um `move` de uma pasta de primeiro nível **atualiza o `path` da subárvore inteira**, incluindo o segmento da raiz (a cascata não foi truncada).

**Filtros derivados desta entrega (lista fechada, mas com detector obrigatório):** qualquer endpoint **novo** que devolva linhas de `folders` tem de passar por `scanProjected`. O detector é RF-11/TEST-11 (§6), não um teste opcional.

### RF-02 — Nome físico da área pessoal derivado do usuário, rótulo exibido fixo

O `name` físico da pasta pessoal é **derivado do usuário solicitante** (slug do identificador do usuário + sufixo desambiguador determinístico), e o **rótulo exibido** é o texto fixo "Meus Documentos". As duas coisas são colunas distintas: a detecção é por `owner_company_user_id` (D5), e o nome físico é irrelevante para a detecção (D5 satisfeito literalmente).

**Critério de aceite:**
- O **segundo** usuário `ACTIVE` do mesmo tenant recebe a sua pasta pessoal com sucesso — sem `FOLDER_NAME_CONFLICT`. Este é o critério que C-2 predicts e que a constraint `uq_folders_company_parent_name` tornaria impossível.
- A pasta pessoal criada pelo usuário A e a criada pelo usuário B, ambas filhas da mesma raiz, têm `name` físico **distinto** e o mesmo `displayName`.
- O `name` derivado satisfaz o VO `Folder.FolderName` (2..120 caracteres, sem `/`) **para qualquer entrada de usuário** — incluindo identificadores com caracteres fora do alfabeto do slug, com 120+ caracteres de origem, ou que colapse para menos de 2 caracteres após normalização. A regra de derivação, truncamento e normalização é a que fixa RF-02; ela é determinística (mesmo usuário ⇒ mesmo nome) e estável no tempo.
- Nenhuma alteração em `uq_folders_company_parent_name` nem em qualquer índice de unicidade de nome.
- A detecção por nome é **inexistente** em runtime: renomear a pasta pessoal (quando permitido, ver RF-04) não a faz deixar de ser área pessoal — `displayName` continua o rótulo fixo.

### RF-03 — Provisão transacional da área pessoal no onboarding da membership

A pasta pessoal de um `company_user` é criada **no mesmo caminho transacional que ativa a membership**, nunca lazy no primeiro acesso (D3, alternativa P-5/P-9 rejeitadas).

**Critério de aceite:**
- Os **quatro** produtores existentes que levam a membership a `ACTIVE` com papel efetivo — `createDirect`, `createDirectMember`, `accept`, `update` — resultam em pasta pessoal criada, por dentro do mesmo `try` e depois da gravação da membership e dos papéis.
- **Um único** helper decide a publicação. Não existe um quinto helper nem um quinto produtor (ADR §3.3.2): o predicado novo (`ACTIVE`) é mais fraco que o existente (`ACTIVE` + `COMPANY_ADMIN`) e nunca perde um caso que o existente cobre.
- **Idempotência**: reprocessar o evento é no-op — nunca duplica a pasta, nunca lança "já existe", nunca regranta. A chave de reprocessamento é por `companyUserId` (não por tenant), então promover, rebaixar ou reativar **não** recria nem regranta.
- **Fail-closed**: falha de infraestrutura no provisionamento **rola a transação do produtor** — nunca existe um estado observável de membership `ACTIVE` commitada sem pasta pessoal. Teste: uma falha injetada no provisionamento resulta em membership não commitada.
- **Publicação fora de transação falha alto** (propagação `MANDATORY` no listener): publicar sem transação do produtor não abre janela, e sim erro.
- **A porta não cria raiz**: pré-condição é a raiz do tenant existir. Se faltar, o onboarding falha e o gate de CI aponta o tenant.
- **Escopo por membership, não por usuário global**: um `app_user` com duas memberships (dois tenants) tem **duas** áreas pessoais, uma por tenant.
- **A pasta pessoal existe mesmo para `COMPANY_MEMBER` sem nenhum papel** (alternativa P-10 rejeitada): a área pessoal é do membro, não do papel.

### RF-04 — Ciclo de vida completo de pasta, com destino escolhido

Criar, listar, renomear, mover e deletar pastas, com a raiz fora do alcance de exibição e o destino **sempre escolhido** pelo usuário (D4).

**Critério de aceite:**

| Operação | Critério de aceite verificável |
|---|---|
| **Criar** | `POST /internal/folders` com `parentId` **explícito e apontando para pasta visível e gravável** cria a pasta e a retorna. `parentId = null` é **rejeitado na camada web** com erro de validação (ADR §6 item 3) — o cliente interno não pode mais criar sob uma raiz que a listagem nunca devolve. A resolução `null → loadRoot(companyId)` **permanece no backend** por compatibilidade, mas não é alcançável pelo cliente interno web. |
| **Listar** | Grid e árvore woken sem ancestral sintético; totais exatos (RF-01). Listagem global (`filter`) nunca contém área pessoal de **terceiro**; pode conter a do próprio solicitante (ADR §3.2.3 — decisão de produto, não de ACL). |
| **Renomear** | Renomear uma pasta **comum** funciona e não afeta a árvore. Renomear a **raiz** falha com `ROOT_IMMUTABLE` e status de erro imutabilidade (comportamento de `RootImmutableException` preservado). Renomear a **área pessoal** é permitido e **não** altera o rótulo exibido nem a detecção (RF-02). |
| **Mover** | Mover exige `WRITE` no destino. Mover para dentro da área pessoal de **terceiro** é **negado** (cadeia fecha na pasta; a negativa está na Matriz §3). Mover a raiz é `ROOT_IMMUTABLE`. `updateSubtreePaths` continua reescrevendo o prefixo de `path` da subárvore inteira. |
| **Deletar** | Deletar pasta com conteúdo é `FolderNotEmptyException` / `FOLDER_HAS_DOCUMENTS` por padrão, ou cascata com `force=true`. Deletar a raiz é `ROOT_IMMUTABLE`. A área pessoal **não** pode ser deletada pelo próprio dono nesta entrega (o `DONO` é a identidade que a define; permitir a deleção quebraria INV-01 e INV-02 sem substituição — o registro é dívida, ver §8 item 8). |

### RF-05 — "Meus Documentos" como pasta inicial do usuário

O usuário tem uma entrada de primeiro nível, de rótulo fixo e não editável, correspondente à sua pasta pessoal.

**Critério de aceite:**
- Para todo `company_user` `ACTIVE`, existe **exatamente uma** pasta com `owner_company_user_id = companyUserId` no tenant (unicidade garantida em banco, não só por transação).
- A pasta pessoal tem, no momento da criação: `code = CUSTOM`, `parent_id` = raiz do tenant, `depth = 1`, `path` derivado da raiz, `shareable = FALSE`, `inherit_permissions = FALSE`.
- A pasta pessoal tem **exatamente um** grant efetivo, `MANAGE` para o dono, obtido pela porta de grant já existente (nenhum SQL de ACL novo).
- O `parent_id` da pasta pessoal é a raiz, e portanto `displayName` é o rótulo fixo enquanto `parentVisible` é `false` (RF-06) — o cliente sabe que a pasta é de primeiro nível sem conhecer a raiz.
- A área pessoal é a **pasta inicial** do usuário: o destino padrão do fluxo de "criar minha primeira pasta" quando não há nenhuma pasta visível. Isso é comportamento de UI sobre um contrato de API já existente (F2/F8), não um endpoint novo.
- A ação de **compartilhar** não é disponível na área pessoal, porque o backend recusa (INV-04) — a UI reflete o backend, não o esconde.

### RF-06 — Contrato de DTO: `displayName` e `parentVisible`

`FolderResponseDTO` ganha dois campos (Q-3=C):

- **`displayName`**: rótulo a renderizar. Para a área pessoal, o rótulo fixo. Para as demais, o `name` físico.
- **`parentVisible`**: booleano dizendo se o `parentId` devolvido é um id que a própria API de listagem pode devolver. Para pasta de primeiro nível, `false` (o pai é a raiz invisível). Para as demais, `true`.

**Critério de aceite:**
- Uma pasta de primeiro nível devolve `parentVisible = false` e `parentId` = id da raiz.
- Uma pasta de segundo nível devolve `parentVisible = true` e `parentId` = id de uma pasta que a listagem devolve.
- A área pessoal devolve `displayName` = rótulo fixo, independentemente do `name` físico e independentemente de renomeação.
- `displayName` **não** é o campo de persistência: renomear a pasta altera o `name` devolvido em outro campo, e `displayName` da área pessoal não muda.
- A árvore (F3) e o breadcrumb (F9) seguem a mesma regra de ocultação de raiz, de modo que nenhum dos três payloads de pasta expõe a raiz como nó navegável.

### RF-07 — Recusa de compartilhamento da área pessoal (`shareable = false`)

O caminho de escrita de grants recusa qualquer sujeito que não seja o dono quando o nó é a área pessoal. Regra escrita **pelo tipo de sujeito** (sujeito ≠ dono ⇒ recusa), e não por lista de sujeitos permitidos — assim `EVERYONE`, `organization_group` e `company_user` externo estão fora **por construção**, não por enumeração.

**Critério de aceite:**
- `PUT` de substituição de grants em pasta pessoal com qualquer sujeito que não seja o dono ⇒ recusado, **sem** gravar nada em `node_grant` e **sem** deixar estado parcial.
- O caso `EVERYONE` é coberto por teste explícito, e não por dedução (é o vetor de vazamento identificado no ADR §5.3).
- A recusa é registrada na auditoria com um `event_action`/`subject_type` **aceito** pelo CHECK `chk_acl_audit_event_subject_action` (ADR §5.2 item 7) — a recusa não pode falhar por violação de constraint de auditoria, que mascararia o 403 esperado por um 500.
- Convivência com `requireLastManage`/`requireAnotherManageOnClosedNode`: substituir grants num nó fechado retém um `MANAGE`; remover o `MANAGE` do dono numa área pessoal é **negado**.
- `shareable` é **atributo do nó, não editável por API nesta entrega** (Q-4 permanente): nenhuma requisição consegue levar a área pessoal de `shareable = false` para `true`.

### RF-08 — Exceção de readiness por owner (Q-1 = a), com força igual à da raiz

O gate `requireReadableRoot` aceita o estado em que a raiz do tenant **não** tem `MANAGE` válido **apenas** quando o **solicitante corrente** tem `MANAGE` efetivo **sobre a sua própria área pessoal**, com membership e usuário ativos, na mesma empresa. Esta é a única alteração de semântica do reader de prontidão, e ela é restrita ao dono.

**C-1 — a exceção é por grant nominal do solicitante, nunca por existência da linha.** A formulação "existe uma pasta pessoal" da revisão 1 desta SPEC estava errada e está substituída. A cláusula tem a **mesma força** da cláusula da raiz (`level = 4` efetivo, sujeito `ACTIVE`, não-`EVERYONE`, mesma `company_id`); provar por existência da linha é **proibido** por esta SPEC. Sem essa paridade, a cláusula nova seria qualativamente mais fraca do que a que substitui, aplicada ao mesmo ponto que decide se o tenant é saudável — e um `company_user` `BLOCKED`/`REMOVED` (cuja área pessoal sobrevive por RF-10) passaria a ser considerado "pronto", trocando o `503` correto por `404` num gate cuja função é ser o alarme.

**Critério de aceite:**
- **Positivo**: `company_user` `ACTIVE` **dono** de uma área pessoal, com `MANAGE` efetivo nela, em tenant **sem** nenhum `MANAGE` válido na raiz, tem suas leituras (`findById`, `filter`, `children`, `tree`, `breadcrumb`, `documentsInFolder`, e as leituras de documento) respondendo normalmente.
- **Negativo obrigatório — grant nominal ausente**: dono cuja área pessoal **não tem** `MANAGE` efetivo (grant removido, ou nunca criado) em tenant sem `MANAGE` válido na raiz recebe **503 `ROOT_REPAIR_REQUIRED`**. Esta IT é a que prova que a exceção é por grant, e não por existência de linha (ver IT-37).
- **Negativo obrigatório — admin**: `COMPANY_ADMIN` do mesmo tenant, **sem** ser dono de nenhuma área pessoal, **continua** recebendo `503 ROOT_REPAIR_REQUIRED`. A IT que prova isto é bloqueante de release (ver IT-10).
- **Negativo obrigatório — não-dono**: `COMPANY_MEMBER` que **não** é dono de nenhuma área pessoal **continua** recebendo 503 (ver IT-11).
- **Negativo obrigatório — terceiros**: um `COMPANY_MEMBER` que é dono da **sua** área pessoal e tenta ler a área pessoal de **outro** recebe 404 anti-oracle, **não** 403 e **não** 200 (ver IT-06).
- **Negativo obrigatório — membership não ativa**: dono `BLOCKED`, `REMOVED` e usuário bloqueado globalmente **não** obtêm readiness pela cláusula, em tenant sem `MANAGE` na raiz; a resposta é negação (404/403 conforme contrato), **nunca** 200 e **nunca** "pronto"; pasta e documentos permanecem intactos (ver IT-36). A sobrevivência dos dados (RF-10) **não** se converte em sobrevivência de acesso.
- **Owner só**: a exceção verifica o vínculo de dono do **solicitante corrente**, obtido do portador do token (`CompanyContext`); ela **não** é "existe alguma pasta pessoal no tenant", e **não** aceita `companyUserId` vindo de corpo, header ou query.
- **C-2 — a exceção vive em um único ponto.** A regra **não** é duplicada em `document` e em `access-control`. Duas formas aceitas, ambas com a mesma exigência de nome e tipo que declarem a semântica **por sujeito**:
  1. um método **novo**, com nome e tipo de retorno **distintos** do registro de estado de tenant; ou
  2. a exceção resolvida em `requireReadableRoot`, com **reader separado** que a interroga.
  Em ambos os casos, o método existente de leitura do estado de raiz **mantém assinatura e semântica** — segue sendo a leitura de prontidão **independente do sujeito**, que é o contrato declarado no javadoc da porta pública `RootAccessStateReader` e que o gate de CI e consumidores futuros usam como detector de "o tenant está quebrado". Passar a responder por sujeito nessa porta faria esses consumidores herdarem a exceção sem saber.
- **Não escapa pelo reader**: o reader de prontidão **não muda**. Ele continua exigindo a raiz como âncora da interrogação (`code = 'ROOT'`), e a exceção é um ramo **adicional e restrito**, nunca uma substituição da condição. Prova de não-regressão: a pasta pessoal, por si só, **não** satisfaz o reader (C-3 do ADR), e a área pessoal de um membro **não** torna o tenant pronto para outros membros (ver IT-19, IT-43).
- **C-3 — as três checagens de `requireReadableRoot`, declaradas uma a uma:**

| Checagem | Estado na revisão 2 | Justificativa |
|---|---|---|
| Raiz **existe** | **DURA** — não relaxada | Pré-condição estrutural do tenant. Não é relaxada porque não é affordability da exceção: se a raiz não existe, a área pessoal também não existe (é filha da raiz, INV-15), logo a exceção cairia sozinha. Mantida dura por clareza e por ser o sinal de tenant não provisionado. |
| Raiz **fechada** (`inherit_permissions = FALSE`) | **DURA** — não relaxada | É o estado que INV-02 depende (`inherit = FALSE` é o que fecha a cadeia no nó e impede o `MANAGE` do admin de entrar no fold). Abrir a raiz é um estado observável e alcançável, e o dono **não** pode passar por ele. Relaxar esta checagem transformaria a exceção em passagem para tenant aberto — exatamente o erro caro que o ADR nomeia. |
| `MANAGE` **válido** na raiz | **RELAXADA — única relaxada**, e só para o dono com `MANAGE` nominal na própria área pessoal, `ACTIVE`, mesma empresa | É a única que a decisão Q-1=(a) afeta. O critério de substituição tem a mesma força da original (C-1). |

- **Cross-tenant**: a consulta da exceção carrega a empresa no filtro e na junção, com o mesmo par de parâmetros da consulta da raiz, e o `companyUserId` vem do portador do token. Um par de claims inconsistente (`company_id` de um tenant + `company_user_id` de outro) produz negação, e um dono com pasta pessoal no tenant A **não** ganha readiness num tenant B quebrado (ver IT-38).
- **Compatibilidade com o gate de raiz**: `TenantRootProvisioningGateIT`, `CompanyRootProvisioningIT` e `RootClosedIT` continuam verdes sem alteração de expectativa (a exceção vive no gate de **leitura**, não na provisão).

### RF-09 — Tela de `503 ROOT_REPAIR_REQUIRED` distinguida (Q-6 = SIM)

O `503 ROOT_REPAIR_REQUIRED` é um estado de produto próprio, não um erro genérico, e ganha tela própria com instrução acionável.

**Critério de aceite:**
- O envelope de erro de 503 é **estruturado e estável**: um cliente pode distinguir `ROOT_REPAIR_REQUIRED` de qualquer outra falha 503 por **campo**, sem parsing de texto e sem inferir do corpo.
- O corpo **não** contém stack trace, nome de tabela, id interno de tenant nem qualquer detalhe de infraestrutura — e, por C-6, **também não contém o motivo interno** da falha de prontidão (ver o critério específico abaixo).
- A mensagem exibida **não** termina em reticências, **não** oferece retry cego (o gate de CI é o que repara, não o retry) e **não** sugere uma ação que o usuário não tem.
- Um 503 genérico (outra causa) **não** é apresentado como `ROOT_REPAIR_REQUIRED` — a distinção é por código, não por status.
- **C-6 — anti-oracle no corpo, motivo no log.** O corpo carrega **apenas** o código distinguível por campo e uma mensagem neutra, **fixa**, que não distingue entre "raiz ausente", "raiz aberta" e "raiz sem `MANAGE` válido". O motivo interno vai para o **log**, com request id e `company_id`, para o operador — nunca para o corpo. Justificativa: distinguir as causas no corpo transforma o 503 em oráculo de estado interno da infraestrutura para qualquer cliente que receba o erro, o que é antidirigido pelo próprio objetivo desta entrega (esconder a raiz). A implementação atual concatena o motivo no texto visível; **o ajuste de implementação é escopo desta entrega e item de mapa de mudança (M-19)**, e sua materialização em componente de web de advice é `[A CONFIRMAR]` no `PLAN.md` (o registro de erro atual só transporta status, o que significa que o campo de código pode exigir extensão do contrato de erro, e não apenas do advice).
- Como esconder a raiz tira a pista visual de que o tenant está quebrado, a tela é **obrigatória** nesta entrega, e sua ausência é falha de aceite, não dívida.

### RF-10 — Sobrevivência da área pessoal a `REMOVED`, block e unblock (Q-5 = SOBREVIVE)

A área pessoal e seu conteúdo **não** são apagados por mudança de status da membership.

**Critério de aceite:**
- `ACTIVE → BLOCKED`: pasta e documentos **intactos**; acesso negado no request seguinte por checagem de status; **nenhum** `DELETE` emitido. Não há purge nesta entrega.
- `BLOCKED → ACTIVE` (unblock): **nada é recriado**; nenhum segundo grant; o `processed_event` já marcado garante a não-duplicação.
- `→ REMOVED`: pasta e documentos **sobrevivem**; a membership removida continua referenciada por `owner_company_user_id`; nenhuma cascata destrutiva é disparada.
- Rebaixar de `COMPANY_ADMIN` **mantém** a área pessoal (a área é do membro, não do papel).
- Teste de não-regressão de auditoria: nenhuma das três transições produz remoção de dado de usuário.

### RF-11 — Gate de CI da provisão de área pessoal

Gate no formato de `TenantRootProvisioningGateIT`: uma query barata, contagem **exata**, offenders limitados a 50, mensagem **nomeando** tenant e membership. **Duas** peças, porque uma só dá verde falso (ADR §3.4, alternativa P-11).

**Critério de aceite:**
- **Gate pós-provisionamento**: falha quando existe `company_user` com `status = 'ACTIVE'` cujo `company_id` não tem nenhuma pasta com `owner_company_user_id` igual ao seu `id`. A mensagem nomeia `slug` do tenant e `company_user_id`.
- **Gate de convergência de migration**: classe **separada**, sem `@BeforeEach` que trunque, que executa o **script real** de backfill e **depois** afirma que a query do gate volta vazia — **incluindo** o tenant `atlas-demo`, vítima original do bug `acl-seed-tenant-no-root`.
- **Negativos do gate**: `PENDING_INVITE` e `BLOCKED` **não** são offense (a pasta nasce na ativação, não no convite); `REMOVED` **não** é offense (RF-10).
- **Detector de reintrodução da raiz**: um teste que consulta F2 e F3 e afirma que o id da raiz **não** aparece. É critério de aceite de RF-01, não teste opcional (ADR §5.3, risco de "caminho novo que não passa pelo `ProjectionStep`").
- **Teste de transacionalidade**: caso irmão de `TenantAdminRootGrantTransactionIT` para o listener da área pessoal — falha de provisioning **rola a membership**, e publicação fora de transação **falha alto**.

### RF-12 — Veto de escrita sobre a área pessoal (Q-7 = (B) VETO NO SERVIÇO)

A área pessoal é um **nó estrutural**, e como tal tem, em relação à própria estrutura, o mesmo regime de imutabilidade que a raiz física: **toda operação de escrita cujo alvo seja a própria área pessoal é recusada**, exceto o que é explicitamente listado como permitido. O veto é de **domínio**, aplicado **antes** de qualquer escrita de grant ou de estado, e é **fail-closed** (na dúvida, recusa).

Este RF **não** é um endurecimento de guarda existente. É uma **negação explícita**, porque a única permissão que existe sobre o nó — `MANAGE` — é a que o próprio solicitante malicioso tem (INV-02), de modo que nenhum veto baseado em papel, permissão ou UI sobreviveria. Ver §0.1.

**Onde cada veto mora (normativo, rev. 4).** Este bloco foi reescrito na revisão 4 porque a revisão 3 nomeava **um único** serviço — o de pasta — como ponto de entrada dos **dois** vetos, e isso está **errado para VETO-1**. A tabela abaixo é a forma vigente e **não** deve ser abreviada em revisões futuras.

| Veto | O que protege | Onde o veto mora | Caminho real (conferido no parecer) |
|---|---|---|---|
| **VETO-1** (herança) | `inherit_permissions` da área pessoal | **NO CAMINHO DE HERANÇA — não no serviço de pasta.** Ou na **decisão** de escrita de herança (`NodeGrantServiceImpl:129`), ou na **última escrita efetiva** (`DocumentNodeInheritanceReader:99`) | `access-control/web/internal` `NodePermissionController:83` → `PermissionEndpointSupport:76` → `access-control/impl` `NodeGrantServiceImpl:129` (guard único: `requireManage`, que o dono satisfaz) → reader de herança → `document/impl` `DocumentNodeInheritanceReader:99` (última escrita efetiva) |
| **VETO-2** (movimento) | `parent_id` da área pessoal | **NO SERVIÇO DE PASTA** (`FolderServiceImpl`), antes da limpeza de grants da subárvore e antes do reparent | `document/web` `POST /internal/folders/{id}/move` → `FolderServiceImpl` `doMove` → `resetSubtreeGrants` → reparent. `resetInheritInFolders` tem **um único** chamador nesse fluxo, o que torna o veto **antes** dele um estrangulamento completo |

**Por que a distinção é obrigatória e não estilística — restrição de dependência de módulo (verificada nos `pom.xml` pelo parecer):**

| Módulo | Dependências declaradas | Consequência para o veto de VETO-1 |
|---|---|---|
| `access-control/impl` | `commons-api`, `commons-impl`, `access-control-api`, `identity-api`, `organization-api`, `company-api` | **Não** tem `document-api`. **Não** pode consultar domínio de pasta. |
| `document/api` | `commons-api`, `metadata-api` | **Não** tem `access-control-api`. |
| `document/impl` | `document-api`, `metadata-api`, `identity-api`, `access-control-api`, `organization-api` | **Único** lugar com os dois lados. |

Logo, o veto de VETO-1 só cabe em **dois** lugares, e ambos precisam estar explícitos porque a escolha é forçada pela fronteira de módulos, não por preferência:

1. **Guard no reader** — `document/impl` · `DocumentNodeInheritanceReader.setInheritPermissions`, a **última escrita efetiva** antes do banco. É o único ponto que é estrangulamento **de fato**: cobre o endpoint de hoje e qualquer chamador futuro, inclusive de script, sem depender de quem decide acima. Esta é a **recomendação** do parecer (não imposta).
2. **Porta invertida** — `access-control/impl` · `NodeGrantServiceImpl.setInheritance` decide, e para saber se o alvo é área pessoal precisa de uma **porta nova declarada em `access-control/api` e implementada em `document/impl`**. O padrão já existe neste repositório, porque `document/impl` já implementa a porta de escrita de herança. Custo: reintroduz a dependência de que **todo chamador lembre de consultar o guard**.

**Escolha concreta: [A CONFIRMAR] no `PLAN.md`** (ver §9 item 12). A SPEC **não** escolhe, porque escolher é decisão de arquitetura, e o que ela fixa é:

- o veto de VETO-1 **não** é implementado em `FolderServiceImpl`, porque ali ele **não** fecha B-1 — `FolderServiceImpl` não está no caminho de escrita da herança;
- o veto de VETO-2 **é** implementado em `FolderServiceImpl`, e **permanece lá** (B-2 está fechado sem ressalva e esta revisão não o toca);
- o guard, qualquer que seja a forma escolhida, é fail-closed, é decidido **por tipo de nó** (nunca por papel, permissão ou flag de UI), é consultado **antes** de qualquer escrita de grant, de qualquer reset de herança e de qualquer reparent, e **não** é removível por `ATLAS_ACL_L1_STAGE` (stage A/B), nem por `@HasPermission`, nem por UI.

**Veto em camada web é PROIBIDO, por este RF, para os dois vetos.** Um veto em advice, controller, filtro de servlet ou interceptor produziria o comportamento correto pelo caminho HTTP e deixaria a mutação aberta para qualquer outro chamador do serviço ou da porta. Como o bypass de VETO-1 está em **outro módulo** (`access-control`) e o ponto de entrada é uma decisão não forçada pela SPEC, a classe de defeito "veto na camada errada" é real — e a única forma de detectá-la é uma IT que **chame o serviço/porta sem `MockMvc`**. Essa IT é a **IT-48** (§6.2.3), e a proibição acima é a razão de ela existir, não um detalhe de estilo.

**VETO-1 (B-1) — herança da própria área pessoal: recusada, sempre, para qualquer sujeito.**

Alterar a herança da própria área pessoal com `inherit = true` é **recusado sempre**, para qualquer sujeito, **incluindo o próprio dono**.

Justificativa a constar da SPEC (verificada no parecer, com caminho e linha): o caminho de escrita de herança (`NodeGrantServiceImpl.setInheritance`, linha 129) só valida o ramo `inherit == false` — todo o bloco de proteção ("o nó não pode quebrar a herança sem `MANAGE` no nó **e** no pai") só executa nesse ramo. O ramo `inherit == true` **não tem nenhuma verificação**, e o único guard do caminho é `requireManage`, que o dono satisfaz. Com `inherit_permissions = TRUE` na área pessoal, a montagem da cadeia deixa de fechar no nó, a cadeia passa a incluir o pai corporativo e a raiz, o `MANAGE` do admin entra no fold e o admin lê a área pessoal. O endpoint correspondente carrega `@HasPermission("FOLDER_WRITE")`, concedido a `COMPANY_MEMBER` no stage B — logo um único `PUT`, alcançável por qualquer membro puro, derruba D6, INV-02 e as linhas 5/6/10 da Matriz de autorização.

**Onde este veto tem de estar, e onde ele não tem:** neste caminho — na decisão de escrita da herança ou na última escrita efetiva dela (ver a tabela no início deste RF). Ele **não** pode estar em `FolderServiceImpl`, porque `FolderServiceImpl` **não participa** deste caminho: um veto ali satisfaz a leitura da SPEC e deixa a escrita de herança aberta, que é exatamente o bypass de B-1. Registrado em M-26/M-27, e detectado por IT-48.

**VETO-2 (B-2) — movimento da própria área pessoal: recusado.**

Reparentar a própria área pessoal é **recusado**, sempre, para qualquer sujeito, incluindo o próprio dono.

Justificativa a constar da SPEC: o caminho de `move` valida `WRITE` no próprio nó — que o dono tem — e então executa, nesta ordem, a limpeza de grants da subárvore (`resetSubtreeGrants`, linha 462), que apaga **todos** os grants do recurso e portanto **o `MANAGE` do próprio dono**; e a re-herança da subárvore (`resetInheritInFolders`, linha 506), que força `inherit_permissions = TRUE` em toda a subárvore; e só então o reparent. Efeito combinado: a área sai de baixo da raiz fechada, fica com herança aberta e perde o único grant que a fechava. INV-02 passa a ser falsificável por uma chamada do próprio dono (quem tem `MANAGE` no novo pai passa a ler), e o dono pode **perder o acesso aos próprios documentos** — quebra de disponibilidade auto-infligida e silenciosa, que independe do destino. RF-04 protege a **deleção** da área pessoal e nunca protegeu o **movimento**; a Matriz de autorização não tinha linha para este caso.

**Onde este veto tem de estar (rev. 4, confirmado pelo parecer):** em `FolderServiceImpl`, **antes** de `resetSubtreeGrants` e do reparent, e este veto **permanece** no serviço de pasta. A razão de ele ser um estrangulamento completo, ao contrário do de VETO-1, é estrutural e verificável: `resetInheritInFolders` tem **um único** chamador no repositório de pastas, e a limpeza de grants (`deleteAllForResources`) só é alcançável pela mesma chamada. Não existe segundo chamador, portanto um veto antes dela cobre todo o caminho. B-2 está fechado sem ressalva e esta revisão **não** o toca.

**VETO-3 — subpasta interna da área pessoal: permitido, deliberadamente.**

Mover uma **subpasta interna** da área pessoal continua **permitido**, quando o destino é gravável pelo solicitante, e a operação continua valendo `WRITE` no destino. Não criar um veto aqui seria erro: o veto é sobre a **estrutura da área pessoal** (a pasta que a define), não sobre a organização do conteúdo dentro dela. Sem VETO-3, o produto perderia o fluxo normal de organização sem qualquer ganho de segurança.

**Critério de aceite (RF-12):**

- `PUT` de herança com `inherit = true` na área pessoal é **recusado** para o dono, para `COMPANY_MEMBER` e para `COMPANY_ADMIN` — cada um por caso explícito, não por dedução. `inherit_permissions` continua `FALSE`; nada é gravado.
- `inherit = false` na área pessoal **continua disponível** onde aplicável (o nó já nasce fechado; o ramo é preciso para o resto da árvore e o veto é por nó, não por operação). A recusa de `inherit = true` **não** vira recusa de toda a edição de herança do sistema.
- Após a recusa de VETO-1, a área pessoal **permanece** inacessível a terceiro: o admin continua recebendo `404` anti-oracle em `GET /{id}` da área alheia. É a asserção que prova que o veto falhou **fechado**.
- `POST` de `move` da área pessoal é **recusado** para qualquer sujeito; `parent_id`, `path` e `depth` ficam **inalterados**; `inherit_permissions` continua `FALSE`; e o `MANAGE` do dono **continua existindo** — a asserção que prova que a limpeza de grants não rodou.
- Após a recusa de VETO-2, o dono **continua** com acesso efetivo aos seus próprios documentos, e um terceiro com `MANAGE` no destino pretendido **não** passa a ver nada da área pessoal.
- Mover uma subpasta interna da área pessoal, com destino gravável, é **permitido**; o dono mantém `MANAGE` efetivo pela cadeia fechada; o admin continua em `404` (não-regressão do efeito de re-herança da subárvore dentro de uma cadeia fechada).
- O veto **não** é alcançável por `ATLAS_ACL_L1_STAGE` nem por ausência de `@HasPermission`: em stage B, com `FOLDER_WRITE`/`FOLDER_MOVE` concedidos a `COMPANY_MEMBER`, os dois vetores continuam recusados.
- O veto é **fail-closed**: erro ao avaliar o alvo (consulta indisponível) resulta em recusa com erro de contrato, não em "deixa passar".
- **O veto é domain-level, não HTTP-level (rev. 4):** chamado **direto na porta/serviço de escrita, sem `MockMvc` e sem camada web**, o veto de VETO-1 **e** o de VETO-2 continuam recusando, com o estado lido **fora** do caminho exercitado. Um veto implementado em advice/controller — que este RF **proíbe** — faz todas as ITs de ponta a ponta passarem, e só esta IT o reprova (ver IT-48, bloqueante de release).
- A recusa de VETO-1/VETO-2 é registrada em auditoria com combinação `event_action`/`subject_type` **aceita** pelo CHECK `chk_acl_audit_event_subject_action`, para que a recusa não vire `500` e não fique sem rastro (CWE-755 / CWE-223).
- Nenhum caminho novo de escrita de pasta pode contornar o guard (regra de projeto, análoga a INV-16, verificada por code review + detector, ver G-06). Para o caminho de herança, o detector é a IT-48 e a verificação de residência é a leitura do estado fora do caminho exercitado — não a existência de um método de guard em classe isolada.

**Não faz parte deste RF:** mover a área pessoal *para dentro* de outra pasta por caminho administrativo de provisioning ou de convergência de migration. A provisão é um caminho de escrita próprio, é fail-closed por INV-15/RF-03, e é coberta por IT-25/IT-26; ela não é um "caminho de escrita de pasta" e não deve ser submetida ao veto. Registrar a exclusão é parte do requisito: sem ela, um implementador bem-intencionado bloqueia o onboarding.

### RF-13 — Endurecer `chk_root_parent` por migration, para que `parent_id IS NULL` volte a ser exclusivo da raiz (Q-8 = (a), C-4)

**A restrição passa a ser endurecida em banco.** A forma vigente da constraint (`CHECK ((code = 'ROOT' AND parent_id IS NULL) OR (code = 'CUSTOM')`) é reforçada de modo a proibir qualquer `CUSTOM` — ou, de forma equivalente, qualquer código **não-raiz** — quando `parent_id IS NULL`. O resultado é a equivalência `parent_id IS NULL ⇔ code = 'ROOT'`, que a revisão 1 acreditava existir e que não existe (ver §0.3).

Este RF é a **camada de banco** de C-4. A camada de serviço (recusa no `FolderServiceImpl`) e a camada de gate (`G-01`) **permanecem** e são mantidas como **dupla defesa** — mas o gate deixa de ser a mitigação primária e passa a ser redundante para este caso específico (dívida 12).

**Forma exata da restrição endurecida: [A CONFIRMAR].** A SPEC fixa o **efeito** (a equivalência acima) e a **recusa do dado inválido em banco**; a redação literal do CHECK — se mantém a forma de duas disjuntas com a segunda reforçada, se passa a ser uma forma equivalente mais legível, se acrescenta a disjunção de dono que o `SECURITY-REVIEW-022` sugeriu (`owner_company_user_id IS NOT NULL ⇒ code = 'CUSTOM'` e `⇒ parent_id` = raiz da mesma empresa) — é decisão de implementação, a ser confirmada no `PLAN.md` contra a forma vigente no schema. Não inventar a expressão aqui.

**Comportamento sobre dado violador já existente — DECIDIDO: falhar alto, nomeando a empresa, sem convergir.** A migration **não** converge, **não** reparenta, **não** renomeia código, **não** deleta e **não** desativa linhas. Se ela detectar linha violadora, a migration **aborta com erro**, e o erro **nomeia a empresa** (e a pasta), com o mesmo formato de dump limitado usado pelos gates de CI, para que o dado não fique em um limbo entre "a constraint falhou" e "algo foi corrigido às cegas".

Por que falhar alto, e não convergir:

1. **Não existe reparo inequívoco.** Uma linha violadora é, por construção, `CUSTOM` com `parent_id IS NULL` — e não pode ser `ROOT`, porque o índice único parcial por tenant sobre a raiz já impede duas raízes. Reparar exigiria escolher entre (a) reparentar para a raiz do tenant, o que é uma **escrita de estrutura** com efeito sobre `path`, `depth`, herança e toda a subárvore; (b) deletar, o que **destrói dado de usuário**; ou (c) reclassificar como `ROOT`, o que viola o índice único parcial. Nenhuma dessas três é uma correção mecânica, e as três têm consequências de produto diferentes. Uma migration que escolhesse por conta própria estaria decidindo política de dados dentro de um script.
2. **O silêncio é o pior resultado possível.** Uma convergência bem-sucedida e não comunicada troca "o banco recusou" por "o banco reorganizou sua árvore sem dizer a ninguém", e o efeito fica visível só quando alguém descobrir que uma pasta mudou de pai. Falhar alto é reversível; convergir em silêncio, não.
3. **A probabilidade é baixa e o custo é alto.** O caminho de escrita que produz a linha violadora já é recusado em serviço (IT-40, camada de serviço) e o gate de CI já a detecta; o estado violador, se existir, é resíduo de escrita fora da aplicação — exatamente o caso em que se quer um humano no meio do processo, não um script.
4. **Consistência com o precedente do domínio.** A regra já provada neste contexto (AGENTS.md e a lição de `V20260927001__converge_tenant_roots`) é: dado derivado por tenant precisa de backfill **e** de convergência posterior, e a **raiz é imutável** — convergência é dado, nunca *self-heal* em runtime. O mesmo spirit se aplica aqui: a constraint endurecida é o estado desejado; converter dado que ninguém pediu para converter é decisão de produto, não de schema.

**Critérios de aceite de RF-13 (verificáveis por IT):**

- **Rejeição em banco da inserção inválida:** após a migration, uma tentativa de inserir/atualizar uma pasta com `parent_id IS NULL` e `code = 'CUSTOM'` é **rejeitada pelo banco**, com violação de constraint. O teste **não** é de aplicação: é a prova de que a garantia é de banco. Nenhum caminho de aplicação, nenhum catch e nenhuma classe Java participate do veredito (ver IT-45).
- **A raiz continua válida:** a inserção/atualização da raiz do tenant — `code = 'ROOT'` com `parent_id IS NULL` — é **aceita** pelo banco. A migration não pode endurecer a ponto de rejeitar a linha que a própria aplicação cria em toda criação de tenant (ver IT-46). Este é o critério que impede que a correção de C-4 quebre a provisão de raiz.
- **Segurança sobre dado existente:** a migration, executada sobre base **sem** linhas violadoras, conclui com sucesso. Executada sobre base **com** linha violadora, ela **aborta** e o erro **nomeia a empresa** e a pasta, com dump limitado; nenhuma linha foi alterada antes da falha. O teste de convergência ([G-03]-análogo, ver §6.3) precisa cobrir os dois lados: base limpa passa, base violadora falha nomeando.
- **Sem alteração retroativa indevida:** a migration **não** toca em `parent_id`, `path` ou `depth` de nenhuma linha que já satisfaz a nova restrição. Reforçar uma restrição é endurecer a admission de linhas novas e a atualização de linhas existentes que já violam; a migration **não** é permissão para reescrever a árvore.
- **Localização e versionamento:** a migration vive no módulo `dbupdate` do contexto `document`, é uma migration **nova** no padrão `V{YYYYMMDD}{NNN}__...`, e **jamais** um `ALTER` dentro de `V20260910005__create_folders.sql` ou de qualquer outra migration já aplicada (ver M-31). Versão e nome exatos: **[A CONFIRMAR]** no `PLAN.md` — a data é a da escrita, e o número é o sequencial livre do módulo na data.
- **Dupla defesa no gate:** `G-01` ampliado passa a **incluir** a checagem de ausência de nó estrutural paralelo, de modo que o CHECK e o gate cobrem a mesma invariante por mecanismos independentes (ver §6.3 e dívida 12).

**O que este RF NÃO faz, declaradamente:** não elimina a linha raiz (dívida 1, fora de escopo por decisão); não cria `code = 'PERSONAL'` (alternativa P-4 do ADR, rejeitada — `owner_company_user_id` já é o discriminador); não endurece `setInheritance` nem `doMove` (fora do escopo do ADR, por Q-7=(b)); não converge dado violador.

---

## 2. Invariantes

Formais. Cada uma cita a invariante do ADR que origina, o requisito que a mantém, e o teste que a fixa.

| # | Invariante | Origem | Mantida por | Fixada por |
|---|-----------|--------|-------------|-----------|
| **INV-01** | `company_user.status = 'ACTIVE'` **⇒** existe exatamente uma pasta com `owner_company_user_id = companyUserId` no mesmo `company_id` | ADR §3.2.2 (índice único parcial) + D3 | RF-03 (fail-closed, idempotente), RF-11 (gate) | Gate pós-provisionamento; IT de falha rolando a membership; IT de unicidade em concorrência |
| **INV-02** | Área pessoal é **inalcançável** por qualquer sujeito que não seja o dono — por herança, por `MANAGE` no tenant, por listagem global, e por `GET` de id. E o dono **também não pode** tornar isso falso por uma chamada: a área não abre herança nem muda de pai (§0.1) | D6 (reafirmado), ADR §3.2.1 (`inherit_permissions = FALSE`), C-6 | RF-05, RF-07, RF-01, RF-12 (VETO-1/VETO-2), matriz de autorização §3 | IT-05/06/07/11 (**leitura**, §6.2) **e IT-33/IT-34/IT-35/IT-42** (o dono mexendo nela — a IT-05/IT-06 **não** pega isso) |
| **INV-03** | A exceção de readiness é **restrita ao owner com grant nominal**: `MANAGE` válido na raiz **ou** solicitante corrente é dono de área pessoal sobre a qual tem `MANAGE` efetivo, com membership e usuário `ACTIVE`, na mesma empresa. Existência da linha **não** basta. Admin **não** passa | Q-1=(a), C-1 (força igual à da cláusula da raiz) | RF-08 | IT-09 (positivo), **IT-10 (negativo, admin)**, IT-11 (negativo, não-dono), **IT-37** (negativo, sem grant nominal), IT-36 (negativo, membership não ativa) |
| **INV-03b** | As três checagens de `requireReadableRoot` são declaradas: **raiz-existe** e **raiz-fechada** continuam **duras** e não são relaxadas por owner; só a checagem de `MANAGE` na raiz é relaxada, e só para o dono | C-3 | RF-08 (tabela das três checagens) | IT-39 (raiz ausente ⇒ 503; raiz aberta ⇒ 503, **ambos para o dono**) |
| **INV-04** | `shareable = false` na área pessoal é fixo e recusado **por tipo de sujeito**; nenhum caminho de escrita de grant a leva a `true` | Q-4 (permanente), ADR §5.3 | RF-07 | IT-13 (`EVERYONE`), IT-14 (sujeito ≠ dono), IT-15 (remoção do `MANAGE` do dono) |
| **INV-05** | O `name` físico derivado **nunca** colide com outro `name` sob o mesmo pai, para nenhum par de membros do mesmo tenant | Q-2=(i), C-2 | RF-02 | IT-04 (segundo usuário), IT-16 (slug patológico / 120+ caracteres) |
| **INV-06** | A raiz física **nunca** é exposta em projeção de pasta dirigida a cliente | D1, RF-01 | Filtro no `ProjectionStep` (ADR §3.1) | IT-01/02/03 + detector RF-11 |
| **INV-07** | A raiz física **nunca** é retornada por cascade (`move`, `delete`); o `path` da subárvore preserva o segmento da raiz | ADR §3.1 (R-4 rejeitado) | Nenhum filtro no `FolderRepository` | IT-17 (`move` de primeiro nível reescreve `path`) |
| **INV-08** | Esconder a raiz **não desliga** o readiness: `requireReadableRoot` continua sendo chamado em todas as leituras, inclusive nas projeções que não exibem a raiz | ADR §3.1 (contrato interno preservado) | RF-08 | IT-18 (projeção com tenant quebrado ainda devolve 503) |
| **INV-09** | O total reportado por qualquer projeção paginada é o total do conjunto **visível depois** da projeção, nunca do conjunto pré-filtro | ADR §3.1 (B7.1) | Filtro pós-candidato, pós-ACL | IT-01 (total == `content` filtrado) |
| **INV-10** | A readiness **não** é-afrouxada por fora do dono: `RootAccessStateReader` continua exigindo a raiz como âncora, e a pasta pessoal **satisfaz** o reader | C-3 (erro mais caro disponível nesta entrega) | RF-08 (ramo adicional, nunca substituição) | IT-19 (área pessoal não satisfaz o reader isoladamente) |
| **INV-11** | O orçamento de projeção permanece **fail-closed**: duplicata de `id`, estouro de 10 janelas / 1.000 candidatos, deadline estourado e falha de query continuam falhando **sem página nem total parcial** | ADR §3.1 (custo honesto: 1 dos 1.000 candidatos gasto com a raiz) | Ordem total `(depth, name, id)` preservada | Regressão da suíte de projeção; IT-20 (total ausente quando a projeção fecha) |
| **INV-12** | A área pessoal de uma membership removida **permanece** em disco; nenhuma transição de status apaga dado de usuário | Q-5 (sobrevive), ADR §3.3.3 | RF-10 | IT-21 (`REMOVED` mantém pasta e documentos) |
| **INV-13** | Documento `DRAFT` criado dentro da área pessoal **aparece** para o dono, e **não** aparece para terceiros | ADR C-10 | `autoGrantCreator` dá grant **direto** (não herdado) + `enforceDraftVisibility` | IT-22 |
| **INV-14** | `parentId = null` é rejeitado na camada **web**; a resolução `null → raiz` permanece **apenas** no backend | ADR §6 item 3, C-5 | RF-04 | IT-23 (400/406 na web) + IT-24 (backend ainda resolve) |
| **INV-15** | Nenhuma escrita nova de pasta pessoal duplica a escrita de **raiz**; a raiz tem dono único de escrita (`RootFolderWriter`) | ADR §3.3.1 (pré-condição) | RF-03 (a porta não cria raiz) | IT-25 (raiz ausente ⇒ onboarding falha, não cria raiz) |
| **INV-16** | Nenhuma listagem de pasta nova contorna `scanProjected` | ADR §5.3 (risco principal) | Regra de projeto + RF-11 | Code review obrigatória (§7) + detector de F2/F3 |
| **INV-17** | A área pessoal **nunca** muda de herança: `inherit_permissions` permanece `FALSE` em qualquer estado alcançável, e nenhuma requisição — de qualquer sujeito, incluindo o próprio dono — a leva a `TRUE`. O dono é o **único** sujeito que poderia sequer tentar (porque `MANAGE` no nó só ele tem), e ainda assim é **recusado** | `SECURITY-REVIEW-022` B-1, D6, §0.1 | RF-12 VETO-1 (veto de domínio, antes de qualquer escrita) | **IT-33** (recusa; estado inalterado), IT-44 (recusa por tipo de sujeito), IT-42 (drift de estado em CI), G-06 |
| **INV-18** | A área pessoal **nunca** é reparentada: `parent_id` permanece a raiz do mesmo tenant, e nenhuma requisição — de qualquer sujeito, incluindo o próprio dono — a move. Consequência encadeada que **também** é invariante: o `MANAGE` do dono **sobrevive** a qualquer tentativa de `move` da área, porque a limpeza de grants da subárvore jamais roda. O dono é o **único** sujeito que poderia sequer tentar, e ainda assim é **recusado** | `SECURITY-REVIEW-022` B-2, D6, §0.1 | RF-12 VETO-2 (veto de domínio, antes de qualquer escrita) | **IT-34** (recusa; `parent_id`/`path`/`depth` inalterados; `MANAGE` sobrevive), IT-35 (não-regressão: subpasta interna continua movível), IT-42, G-06 |
| **INV-19** | **`parent_id IS NULL ⇔ code = 'ROOT'`** — ou seja: nenhuma pasta com `code` não-raiz pode ter `parent_id IS NULL`, e nenhuma pasta com `parent_id` não nulo pode ter `code = 'ROOT'`. É a garantia que o `ADR-022` (alternativa **P-3**) citava como **já dada** e que **não era**: a forma vigente da restrição satisfaz a segunda disjunta **independentemente de `parent_id`**, logo `CUSTOM` com pai nulo **passava**. Com RF-13, ela passa a ser **verdadeira por migration, e não por restrição já existente** — e portanto é uma invariante de **banco**, verificada no instante de cada escrita, não uma convenção de aplicação | **C-4 / Q-8=(a)**; a afirmação original vem do `ADR-022` P-3, e é **tecnicamente falsa** (§0.3) | **RF-13** (endurecimento do `chk_root_parent` em migration nova, M-31), e em segunda camada `G-01` (dupla defesa) | **IT-45** (banco rejeita `CUSTOM` com `parent_id IS NULL`), **IT-46** (banco aceita a raiz), **IT-47** (migration segura sobre dado existente: base limpa passa, base violadora **falha alto nomeando a empresa**), IT-40 (**camada de banco agora obrigatória**, não condicional), IT-42/G-01 (checagem por gate) |

---

## 3. Matriz de autorização

Sujeito × recurso × operação × permitido/negado. Sujeito corrente em todos os casos. **Linhas negativas são explícitas e obrigatórias** — nenhuma está implícita por "não testada".

| # | Solicitante | Recurso | Operação | Veredito | Mecanismo |
|---|-------------|---------|----------|----------|-----------|
| 1 | Dono da área pessoal | Raiz física | `GET /{id}` | **Permitido** | `findById` devolve a raiz (ADR §6 item 1, risco aceito R-5) |
| 2 | Dono da área pessoal | Raiz física | Renomear / mover / deletar | **Negado** `ROOT_IMMUTABLE` | `RootImmutableException` |
| 3 | **Admin** do tenant | Raiz física | Listar / ver na projeção | **Negado** — **não aparece** | `code = 'ROOT'` filtrado no `ProjectionStep` (RF-01) |
| 4 | **Admin** do tenant | Raiz física | `GET /{id}` com id conhecido | **Permitido** (`200`) — risco aceito R-5; id não é descoberto por nenhum caminho de UI | `findById` |
| 5 | **Admin** do tenant | Área pessoal de **outro** membro | Listar (grid/árvore/filhos) | **Negado** — não aparece | Cadeia fecha na pasta (`inherit = FALSE`); dono ≠ admin; sem grant na cadeia (INV-02) |
| 6 | **Admin** do tenant | Área pessoal de **outro** membro | `GET /{id}` | **Negado** `404` **anti-oracle** (não 403) | `AclGate`/`AclManageGuard` tratam ausência de cadeia como 404 |
| 7 | **Admin** do tenant | Área pessoal de **outro** membro | Mover subpasta para dentro | **Negado** | `doMove` exige `WRITE` no destino; admin não o tem na cadeia fechada |
| 8 | **Admin** do tenant | Área pessoal de **outro** membro | Conceder `READ`/`EVERYONE`/grupo | **Negado**, sem escrita parcial | Regra "sujeito ≠ dono ⇒ recusa" **por tipo de sujeito** (RF-07) |
| 9 | **Admin** do tenant | Tenant sem `MANAGE` válido na raiz | Qualquer leitura | **Negado** `503 ROOT_REPAIR_REQUIRED` | Exceção de readiness é **só owner** (INV-03) — IT-10 |
| 10 | **Outro usuário** do mesmo tenant | Área pessoal alheia | Qualquer operação | **Negado** | Idem linha 5/6 |
| 11 | **Outro usuário** do mesmo tenant | Área pessoal alheia | Fazer `shareable = true` | **Negado** — não existe endpoint; atributo não é editável | Q-4 permanente (INV-04) |
| 12 | **Usuário sem papéis** (`COMPANY_MEMBER` puro) | Sua própria área pessoal | Ler / criar subpasta | **Permitido** | `MANAGE` direto do dono; `inherit = FALSE` |
| 13 | Usuário sem papéis, **sem** área pessoal (tenant sem admin ativo) | Leitura | Qualquer | **Negado** `503` | Não-dono não se beneficia da exceção (INV-03) — IT-12 |
| 14 | Usuário `BLOCKED` | Própria área pessoal | Qualquer | **Negado** | `AclGateImpl.requireActiveMembership` por request; dados intactos (RF-10) |
| 15 | Usuário `BLOCKED` | Própria área pessoal | (efeito de dados) | **Nenhum** — nada é apagado | RF-10 / INV-12 |
| 16 | Usuário `REMOVED` | Própria área pessoal | Ler | **Negado** | Membership não ativa |
| 17 | **Cross-tenant** (mesmo `app_user`, outra `company_id`) | Área pessoal de tenant X | Qualquer | **Negado** — nem entra no conjunto de candidatos da empresa corrente | Isolamento por `company_id` em toda janela de projeção; IT-23 |
| 18 | Cross-tenant | Área pessoal de tenant X | Grant / escrita | **Negado** | `AclManageGuard` + escopo de empresa; IT-24 |
| 19 | Dono | Pasta corporativa comum | Criar/ler/renomear/mover/deletar conforme permissão | **Permitido** conforme `READ`/`WRITE` | ACL corporativa inalterada |
| 20 | Dono | Pasta corporativa comum, `shareable = true` (nunca implementada nesta entrega) | Compartilhar | **Fora de escopo** | Q-4 permanente — dívida §8 item 6 |
| 21 | Qualquer | Raiz física | Criar documento direto | **Negado** `ROOT_CANNOT_CONTAIN_DOCUMENTS` | `DocumentServiceImpl.requireParentFolder` — inalterado (ADR C-11) |
| 22 | Dono | Área pessoal | Criar documento dentro | **Permitido** | A pasta pessoal não é a raiz; C-11 não se aplica |
| 23 | **Dono** | **Própria** área pessoal | `inherit = true` | **Negado** — VETO-1 | Veto de domínio **no caminho de escrita da herança** (`NodeGrantServiceImpl.setInheritance` e/ou `DocumentNodeInheritanceReader.setInheritPermissions`), fail-closed, antes de qualquer escrita; **não** no serviço de pasta, que não está neste caminho (rev. 4). Simétrico a `ROOT_IMMUTABLE`. Não por `@HasPermission`, não por papel, não por UI — o dono satisfaz todos esses |
| 24 | **Dono** | **Própria** área pessoal | `inherit = false` | **Permitido** (onde aplicável) | O veto é por **nó** e por **transição proibida**, não por operação; banir toda edição de herança quebraria o resto da árvore |
| 25 | **Dono** | **Própria** área pessoal | `move` (reparent) | **Negado** — VETO-2 | Veto de domínio **no serviço de pasta** (`FolderServiceImpl`), antes de qualquer escrita e antes da limpeza de grants da subárvore (rev. 4: este ponto **permanece**, e é estrangulamento completo). `ROOT_IMMUTABLE` de fato não cobre o movimento, e RF-04 protege só a deleção |
| 26 | **Dono** | **Subpasta interna** da própria área pessoal | `move` para destino gravável | **Permitido** — VETO-3 | Continua exigindo `WRITE` no destino; a cadeia fechada preserva o `MANAGE` efetivo do dono |
| 27 | `COMPANY_ADMIN` (não-dono) | Área pessoal alheia | `inherit = true` / `move` da área | **Negado** | `requireManage` já barra (404 anti-oracle) por cadeia fechada; o veto é a segunda camada e **não depende** do estágio de permissão |
| 28 | Qualquer | Área pessoal | `shareable = true` | **Negado** — não existe transição | Q-4 permanente (INV-04) |

**Linhas que não podem ser omitidas em nenhuma revisão:** 5, 6, 8, 9, 10, 13, 17, **23, 25**. As linhas 9 e 13 são a prova de que Q-1=(a) foi implementado com a restrição de owner, e não como "existe alguma pasta pessoal ⇒ tenant pronto". As linhas 23 e 25 são a prova de que a área pessoal é tratada como nó estrutural e não como pasta comum — e são as duas linhas cujas ITs (IT-33/IT-34) **não** podem ser substituídas por IT-05/IT-06, porque aquelas verificam *leitura por terceiro*, e não *mutação pelo próprio dono*. **Rev. 4:** as duas linhas apontam agora para **pontos de escrita diferentes** — a 23 para o caminho de herança, a 25 para o serviço de pasta — e as ITs que as fixam precisam exercitar **cada** ponto pelo caminho que o exercise, sem o que uma implementação pode deixar a linha 23 ou a linha 25 sem enforcement nenhum (ver IT-48).

---

## 4. Contrato de API

### 4.1 Endpoints tocados

| Endpoint | Mudança nesta SPEC | Motivo |
|---|---|---|
| `GET /internal/folders` (F2) | Raiz ausente do `content`; total já filtrado | RF-01, INV-06, INV-09 |
| `GET /internal/folders/tree` (F3) | Raiz **não** é nó raiz; começa em primeiro nível | RF-01, §3.5.1 do ADR |
| `GET /internal/folders/{id}/children` (F8) | Raiz nunca aparece como item | RF-01 |
| `GET /internal/folders/{id}/breadcrumb` (F9) | Sem crumb de raiz; primeiro nível ⇒ 1 item | RF-01, C-4 |
| `POST /internal/folders` | `parentId` **obrigatório** (não-nulo) para cliente interno web | RF-04, INV-14, C-5 |
| `PUT /internal/folders/{id}` | Renomeação de área pessoal permitida, rótulo não muda | RF-02, RF-04 |
| `DELETE /internal/folders/{id}` | Raiz e área pessoal protegidas | RF-04, INV-01 |
| `GET /internal/folders/{id}` | Sem mudança de status: a raiz **continua** devolvendo `200` | ADR §6 item 1, R-5 aceito |
| `GET /internal/folders/{id}/documents` (F10) | Sem mudança de contrato; predicado o mesmo | ADR §3.1 |
| `PUT` de substituição de grants (`NodePermissionController`) | Recusa sujeito ≠ dono em `shareable = false` | RF-07, INV-04 |
| `DELETE` de grant | Idem; remoção do `MANAGE` do dono negada | RF-07 |
| **Endpoint de escrita de herança — `PUT /{id}/inheritance`**, exposto por `access-control/web/internal` (`NodePermissionController`, com `@HasPermission("FOLDER_WRITE")`), **não** por um endpoint de pasta | **`inherit = true` na área pessoal é recusado (VETO-1)**, para qualquer sujeito; `inherit = false` inalterado. A observação de que o endpoint vive em **`access-control`**, e não no contexto `document`, é o que torna a ressalva R-3 possível e é por isso que a rev. 4 nomeia o caminho de escrita em vez do serviço de pasta (ver RF-12) | RF-12, INV-17, `SECURITY-REVIEW-022` B-1, addendum §1.2 |
| **`POST /internal/folders/{id}/move`** (serviço de pasta) | **A área pessoal não é reparentável (VETO-2)**; `move` de subpasta interna inalterado (VETO-3). Este veto **permanece** em `FolderServiceImpl` (rev. 4) | RF-12, INV-18, `SECURITY-REVIEW-022` B-2 |

**Não há endpoint novo.** "Meus Documentos" não é recurso próprio: é a mesma entidade `folders`, com atalho de UI (ADR §6 item 5). Não existe "criar pasta pessoal" no produto. Os dois endpoints de VETO-1/VETO-2 **já existem** e continuam existindo com o mesmo contrato de entrada e saída — o que muda é que a operação passa a ser recusada para um alvo específico, não que o endpoint deixe de existir. Consequência de UI: os controles de herança e de mover sobre a área pessoal **somem** (o usuário não pode pedir o que é recusado), e a área pessoal aparece como item de primeiro nível **não arrastável**.

### 4.2 DTO

**`FolderResponseDTO` — dois campos novos (Q-3 = SIM):**

| Campo | Tipo | Semântica | Regra |
|---|---|---|---|
| `displayName` | string | Rótulo a renderizar | Área pessoal ⇒ rótulo fixo "Meus Documentos" (i18n no cliente, chave por locale). Demais ⇒ igual ao `name` físico. **Não** é persistido. |
| `parentVisible` | boolean | O `parentId` devolvido é navegável na API de listagem? | `false` para pasta de primeiro nível (pai = raiz invisível) e para a área pessoal. `true` caso contrário. |
| `name` | string (existente) | Nome físico | Inalterado no formato; na área pessoal, derivado (RF-02). |
| `parentId` | UUID (existente) | Pai físico | Inalterado. Pode apontar para id que a listagem **nunca** devolve — daí `parentVisible`. |

`FolderTreeNodeDTO` e a resposta de breadcrumb seguem a **mesma** regra de ocultação; nenhum dos três payloads expõe a raiz como nó navegável.

**Envelope de erro do 503 (RF-09):** estruturado e estável, com **código** distinguível por **campo**, sem parsing de texto, sem stack trace, sem nome de tabela, sem id de tenant e — por C-6 — **sem o motivo interno** da falha de prontidão. O corpo distingue **apenas** duas coisas: "este pedido precisa de reparo no tenant" e "algo mais falhou". Ele **não** distingue entre raiz ausente, raiz aberta e raiz sem `MANAGE` válido, porque essa distinção é estado interno de infraestrutura. O motivo vai para o **log**, com request id e `company_id`.

Um 503 de outra causa **não** carrega esse código. A mensagem presented **não** termina em reticências, **não** oferece retry cego e **não** sugere ação indisponível ao usuário.

### 4.3 Códigos de status

| Situação | Status | Código |
|---|---|---|
| Sucesso de leitura/projeção | 200 / 204 (padrão do projeto) | — |
| Criação de pasta com `parentId` explícito válido | 201 | — |
| `parentId = null` / ausente no cliente interno web | **400/406** (validação, conforme `ControllerExceptionHandler` do projeto) | erro de validação de campo |
| `parentId` apontando para pasta invisível/inalcançável | **404** anti-oracle | — |
| Operação em pasta não legível pelo solicitante | **404** anti-oracle — **não** 403 (não confirma existência) | — |
| Operação que exige permissão mas com recurso **existindo e visível** | **403** | — |
| Recusa de compartilhamento em `shareable = false` | **403** | regra "sujeito ≠ dono" |
| `shareable` alvo não editável nesta entrega | **403** (ou 400 de contrato — [A CONFIRMAR] ver §9) | — |
| Raiz: renomear / mover / deletar | erro de imutabilidade existente | `ROOT_IMMUTABLE` |
| Documento direto na raiz | erro de hierarquia existente | `ROOT_CANNOT_CONTAIN_DOCUMENTS` |
| Deletar pasta não vazia | erro de conteúdo existente | `FOLDER_HAS_DOCUMENTS` |
| Tenant sem readiness, e solicitante **não** é dono | **503** | `ROOT_REPAIR_REQUIRED` (envelope estruturado) |
| Projeção fecha por orçamento/duplicata/deadline/query | **503** genérico | **sem** o código `ROOT_REPAIR_REQUIRED` (INV-11) |
| `shareable = false` com `EVERYONE`/grupo/sujeito externo | **403** | recusa por tipo de sujeito, sem escrita parcial |
| `inherit = true` na área pessoal (VETO-1) | **403** (o solicitante **vê** a área — é a dele — e a operação é proibida; o status é o mesmo de "raiz imutável", simétrico a `ROOT_IMMUTABLE`) — **[A CONFIRMAR]** o valor exato entre 403 e código de imutabilidade dedicado na seção de status (§9 item 3) | veto de domínio, por tipo de nó |
| `move` da área pessoal (VETO-2) | **o mesmo valor de VETO-1**, por coerência de par | veto de domínio, por tipo de nó |
| Avaliação do alvo do veto indisponível (fail-closed) | **503 genérico**, **sem** o código `ROOT_REPAIR_REQUIRED` | INV-11 (falha de infraestrutura interna não é estado de tenant quebrado) |
| Tenant sem readiness estrutural (raiz ausente ou aberta) | **503** | `ROOT_REPAIR_REQUIRED` — inclusive **para o dono** (INV-03b) |
| Tenant sem `MANAGE` na raiz, e solicitante **não** é dono com grant nominal | **503** | `ROOT_REPAIR_REQUIRED` (envelope estruturado) |

**Princípio anti-oracle aplicado de forma consistente:** ausência de permissão sobre recurso que o solicitante não pode ver responde **404**; `403` é reservado ao caso em que o solicitante **vê** o recurso e a operação é proibida. A recusa de `shareable = false` é `403` porque o solicitante tem acesso ao nó e a operação proibida é sobre esse nó.

---

## 5. Mapa de mudança

Arquivo/função, por que muda, e qual invariante passa a depender. Nomes reaproveitados do ADR. **Caminho incerto é marcado `[A CONFIRMAR]`** e não inventado.

| # | Onde muda | Por que | Invariante que passa a depender |
|---|-----------|---------|----------------------------------|
| M-01 | `FolderServiceImpl` — predicado `isHiddenStructuralRow` como passo do `ProjectionStep` (dentro de `scanProjected`), aplicado em `filter` (F2), `children` (F8), `tree` (F3), `breadcrumb` (F9) | Ponto **único** do filtro (ADR §3.1); fora dele o total quebra (INV-09) e a árvore ganha ancestral sintético | INV-06, INV-09, INV-16 |
| M-02 | `DocumentServiceImpl` — mesmo predicado onde a raiz poderia aparecer como linha | ADR §3.1; hoje não ocorre, mas a lista nunca deve exibir documento ancorado só na raiz | INV-06 |
| M-03 | `FolderRepository` — **nenhum** método de listagem novo, **nenhuma** query nova de raiz. `findRootByCompany` segue a única leitura de `code = 'ROOT'` por id, só por caminhos estruturais | ADR §3.1 (regra derivada); filtrar no repositório quebra `move`/`delete` | INV-07 |
| M-04 | Projeção de pasta — mesma família de `ProjectionStep` que hoje faz `filterByLevels` / `resolveFolderLevels` | o filtro tem de ser o **mesmo passo** que decide visibilidade por permissão, não um passo novo | INV-06, INV-16 |
| M-05 | `FolderServiceImpl.requireReadableRoot` / `DocumentServiceImpl.requireReadableRoot` — **uma única** ocorrência da regra (C-2), com reader **separado** para a consulta de exceção por sujeito. Nenhuma duplicação da regra em `document` e `access-control` | C-1, C-2: hoje M-05 e M-06 descrevem o mesmo ramo nos dois módulos, o que é duplicação de regra de segurança | INV-03, INV-08 |
| M-06 | **`RootAccessStateReader.read(companyId, rootFolderId)` NÃO muda** — assinatura e semântica preservadas (sujeito-independente), continua exigindo `code = 'ROOT'` e tenant-scoping duplo. A interrogação por sujeito é um **reader novo**, com nome, tipo de retorno e javadoc próprios, que declara a semântica por sujeito | C-2, C-3: aceitar `CUSTOM` em geral abriria o tenant; introduzir sujeito nessa porta faria o gate de CI e consumidores futuros herdarem a exceção sem saber | INV-03, INV-10 |
| M-07 | `FolderResponseDTO` (web) — campos `displayName` e `parentVisible` | Q-3=(i); sem isso a UI navega para id que a listagem nunca devolve | INV-06 |
| M-08 | `FolderController` (internal/v1) — validação de `parentId` **não-nulo** no `POST` | C-5 + ADR §6 item 3: `null` criaria pasta de primeiro nível invisível sem o usuário escolher | INV-14 |
| M-09 | `FolderServiceImpl.create(name, parentId)` — resolução `null → loadRoot(companyId)` **mantida** (compatibilidade), sem novo caminho de escrita | ADR §6 item 3; a rejeição é **na web**, não no serviço | INV-14 |
| M-10 | `folder/api` — porta `PersonalFolderProvisioner` (idempotente, fail-closed, `REQUIRED` explícito; pré-condição: raiz existe; não cria raiz) | ADR §3.3.1, no formato de `TenantRootProvisioner` | INV-01, INV-15 |
| M-11 | `document/impl` — implementação da porta: cria a **linha** `folders` (dono, `shareable = FALSE`, `inherit_permissions = FALSE`, `parent_id` = raiz, `depth = 1`, `path` derivado) e pede o grant via `NodeGrantService.ensureCreatorManage` | ADR §3.3.1: `document` escreve pasta, `access-control` escreve grant; zero SQL de ACL novo | INV-01, INV-02, INV-04 |
| M-12 | Migration de `folders` — coluna de dono (`company_user_id`), índice único parcial de unicidade por dono, e seed de transição. **C-5 (corrigido na rev. 2):** esta linha passa a declarar **também** o que acontece com o atributo de não-compartilhável, porque RF-05/INV-04 dependem dele e ele hoje **não existe no schema**. Duas formas aceitas, **decisão exigida antes da implementação** — (a) **coluna** `shareable`, com restrição de banco amarra `owner_company_user_id IS NOT NULL ⇒ shareable = FALSE`, para que Q-4 "permanente" não dependa de disciplina de aplicação; ou (b) **predicado derivado** de `owner_company_user_id IS NOT NULL`, sem coluna nova, tornando Q-4 trivialmente permanente. Enquanto a forma não for decidida, RF-05/INV-04 **não podem** ser implementadas como se a coluna existisse: ver §9 item 7 | ADR §3.2.2 + Q-2=(i) + C-5; o índice **novo** é o de dono; o de nome **não** é tocado | INV-01, INV-04, INV-05 |
| M-13 | Regra de derivação/normalização/truncamento do `name` físico da área pessoal (slug + sufixo desambiguador determinístico) | Q-2=(i) e C-8: sem regra explícita o 2º usuário volta a falhar | INV-05 |
| M-14 | `document/dbupdate` — script de backfill/convergência da área pessoal para members `ACTIVE` existentes, e **depois** a convergência | ADR §3.4: dado derivado por tenant precisa de backfill **e** convergência posterior, e o caminho de criação em runtime precisa semear o mesmo dado | INV-01 |
| M-15 | `identity` — o helper único de publicação passa a emitir **dois** eventos: o existente e o novo de membership `ACTIVE`, para qualquer `ACTIVE` sem exigir admin | ADR §3.3.2: o predicado novo é mais fraco, logo nunca perde caso; um único ponto de publicação | INV-01 |
| M-16 | `identity` — consumidor novo, síncrono, `Propagation.MANDATORY`, idempotente por `processed_event`, chave por `companyUserId` | ADR §3.3.1/3.3.2: a precondição é a transação do produtor; publicar fora de tx falha alto em vez de abrir janela split-brain | INV-01 |
| M-17 | `PermissionApplicationServiceImpl.replaceAll` — recusa "sujeito ≠ dono" quando o nó é `shareable = false`, **escrita pelo tipo de sujeito**; e gravação da recusa em auditoria com `event_action`/`subject_type` aceito pelo CHECK | RF-07 + ADR §5.2 item 7 + §5.3: regra por tipo sobrevive; enumeração de permitidos não | INV-04 |
| M-18 | `AclManageGuard` / caminho de `DELETE` de grant — mesma recusa e negação de remoção do `MANAGE` do dono em nó fechado | ADR §3.2.2: `shareable = false` e "só o dono" são **duas** regras; a segunda sai de graça, a primeira exige `replaceAll` | INV-02, INV-04 |
| M-19 | Componente que materializa o envelope de erro (`document/web` e/ou advice global de web — **[A CONFIRMAR]** no `PLAN.md`, ver §9 item 8) — código distinguível por campo, **motivo interno removido do corpo** e enviado ao log com request id e `company_id`. O registro de erro atual só transporta status, o que significa que o campo de código pode exigir extensão do contrato de erro, e não apenas do advice | RF-09 + Q-6=SIM + **C-6**: sem isso o 503 é indistinguível de erro genérico, a raiz — a pista visual — sumiu, e o corpo passa a ser oráculo de causa interna | RF-09 (INV-08 corolário), INV-11 |
| M-20 | Gate de CI: `PersonalFolderGateIT` (pós-provisionamento) **e** `PersonalFolderConvergenceMigrationIT` (convergência, sem `@BeforeEach` troncante) | ADR §3.4: um gate só dá verde falso sobre migration sem backfill | INV-01 |
| M-21 | IT de transacionalidade para o listener da área pessoal (caso irmão do `TenantAdminRootGrantTransactionIT`): falha rola a membership; publicação fora de tx falha alto | ADR §3.4, terceiro teste | INV-01, INV-08 |
| M-22 | Detetor de reintrodução da raiz: teste que consulta F2 e F3 e afirma ausência do id da raiz | ADR §5.3, risco principal: "caminho novo que não passa pelo `ProjectionStep`" | INV-06, INV-16 |
| M-23 | `SchemaAlignmentTest` (gate TD-01) — nova coluna precisa existir na migration correspondente | Regra de gate de schema×entidade; adicionar coluna sem amend quebra o build | INV-05 |
| M-24 | `bootstrap` — módulo `document` com `dbupdate` e a nova migration na lista de `flyway.locations`; wiring do listener e da porta | ADR §3.3.1: a escrita é de `document` | INV-01 |
| M-25 | Frontend (`displayName`, `parentVisible`, seletor de destino, tela de 503, rótulo fixo, ação de compartilhar ausente/desabilitada, e agora: controle de herança e de mover **ausentes** sobre a área pessoal, por VETO-1/VETO-2/VETO-3) | D4, Q-3, Q-6, §3.5 do ADR, RF-12 | INV-02, INV-06, INV-14, INV-17, INV-18 |
| M-26 | **Guard de veto da área pessoal** — rev. 4: o guard é **único** (o mesmo que responde "este alvo é a área pessoal?"), mas **não** tem um único **local**: é invocado em **dois** pontos de escrita, porque os dois vetos vivem em caminhos de escrita diferentes (ver RF-12). **(a) Ponto do caminho de herança** — `NodeGrantServiceImpl.setInheritance` (`NodeGrantServiceImpl:129`, decisão) **e/ou** `DocumentNodeInheritanceReader.setInheritPermissions` (`DocumentNodeInheritanceReader:99`, última escrita efetiva); **(b) ponto do serviço de pasta** — `FolderServiceImpl`, antes de `resetSubtreeGrants` e do reparent. Em ambos: fail-closed, decidido por tipo de nó, consultado antes de qualquer escrita de grant, reset de herança ou reparent, não removível por stage/`@HasPermission`/UI. **Restrição de módulo que força (a):** `access-control/impl` **não** depende de `document-api`, logo o guard em (a) só existe como **guard no reader** (`document/impl`) ou como **porta invertida** em `access-control/api` implementada em `document/impl` (ver M-32). Nomes de classe, pacote, assinatura e **escolha entre as duas formas: [A CONFIRMAR]** no `PLAN.md` (§9 item 12) | RF-12 VETO-1/VETO-2: o guard disponível nesses caminhos é só `requireManage`, e o **dono** o satisfaz; nenhum veto por papel/permissão/UI sobrevive a isso. A revisão 3 apontava este item para `FolderServiceImpl` **apenas**, o que **não** fecha B-1 (ressalva R-3 do addendum) | INV-17, INV-18 |
| M-27 | **Caminho de escrita de herança de pasta — recusa de `inherit = true` sobre a área pessoal, antes da escrita** (rev. 4, corrigido). É o item que **fecha B-1**, e ele mora **no caminho de herança**: `access-control/impl` · `NodeGrantServiceImpl.setInheritance` (onde o `inherit` é decidido/aplicado) **e/ou** `document/impl` · `DocumentNodeInheritanceReader.setInheritPermissions` (última escrita efetiva), conforme a forma escolhida em M-26/M-32. `inherit = false` inalterado. **Não** é implementado em `FolderServiceImpl`, que não está neste caminho | RF-12 VETO-1 / `SECURITY-REVIEW-022` B-1 / addendum §1.2: hoje o ramo `inherit == true` não tem verificação nenhuma e o `inherit == false` é o único protegido; e o serviço de pasta, que a revisão 3 indicava, **não participa da escrita de herança** | INV-17 |
| M-28 | Caminho de escrita de `move` de pasta — recusa de reparent da área pessoal **antes** da limpeza de grants da subárvore e antes do reparent, como ramo explícito e nomeado; `move` de subpasta interna inalterado. **Rev. 4: inalterado** — este veto **permanece** em `FolderServiceImpl`, e o parecer confirmou ser estrangulamento completo (`resetInheritInFolders` tem um único chamador) | RF-12 VETO-2 / `SECURITY-REVIEW-022` B-2: a ordem atual (limpar grants → forçar herança aberta → reparentar) torna o dano irreversível antes de qualquer validação posterior | INV-18 |
| M-29 | **Gravação de auditoria das recusas de VETO-1/VETO-2** — `event_action`/`subject_type` escolhidos entre os aceitos pelo CHECK `chk_acl_audit_event_subject_action`, para que a recusa não vire `500` nem fique sem rastro. Nomes de ação: **[A CONFIRMAR]** contra o catálogo existente | `SECURITY-REVIEW-022` §7 (Repudiation) e IT item 10: negação de mutação de ACL que não é gravada é falha silenciosa de requisito | INV-17, INV-18 |
| M-30 | **Gate de estado de área pessoal** (IT-42): para **toda** área pessoal, afirmar `inherit_permissions = FALSE`, atributo de não-compartilhável efetivo, exatamente um grant `MANAGE` cujo sujeito é o dono, e `parent_id` = raiz da mesma empresa. Em caso de C-4, acrescenta-se o par "nenhum nó estrutural paralelo" | `SECURITY-REVIEW-022` IT item 12: o gate de CI tem de ser detector de **estado**, não só de existência — é o que detecta a deriva de VETO-1/VETO-2 em produção | INV-01, INV-02, INV-17, INV-18 |
| **M-31** | **`document/dbupdate` — migration NOVA `V{YYYYMMDD}{NNN}__...` (versão e nome exatos: [A CONFIRMAR] no `PLAN.md`) que (i) **detecta** linhas violadoras — `parent_id IS NULL` com `code` não-raiz — e **aborta nomeando a empresa** e a pasta, sem alterar nada; e (ii) só então **endurece** `chk_root_parent` para proibir `CUSTOM`/código não-raiz com `parent_id IS NULL`** | **RF-13 / Q-8=(a) / C-4.** A forma vigente da restrição satisfaz a segunda disjunta independentemente de `parent_id`, logo o nó estrutural paralelo é representável. O endurecimento **precisa** vir depois da detecção, porque a tabela já está populada em produção | INV-19, INV-01 |

| **M-32** | **`access-control/api` + `document/impl` — porta invertida de consulta "este alvo é a área pessoal?" (rev. 4, CONDICIONAL).** Só existe se a escolha em §9 item 12 for a **forma 2** (veto na decisão, `NodeGrantServiceImpl`), e é o que torna essa escolha possível apesar de `access-control/impl` **não** depender de `document-api`. A porta é declarada no `api` de `access-control` e implementada em `document/impl` — que é o **único** módulo com os dois lados, e que **já** implementa a porta de escrita de herança, de modo que o padrão já existe neste repositório. Contrato: leitura por empresa + id, resposta binária (é / não é área pessoal), **fail-closed**, sem semântica de permissão e sem decidir nada por conta própria. Nome, assinatura e pacote: **[A CONFIRMAR]** no `PLAN.md`. **Se a escolha for a forma 1 (guard no reader), este item não existe** | Addendum §1.2: a fronteira de módulos é verificável nos `pom.xml` e torna a escolha **obrigatória**, não estilística. A forma 2 reintroduz a dependência de "todo chamador lembrar de consultar o guard", que é a classe de defeito que R-12 e G-06 reconhecem; por isso o parecer **recomenda** a forma 1 — recomendação, não imposição | INV-17 |

**Regra dura de versionamento, aplicável a M-31 e a qualquer item desta tabela que envolva schema:** **nunca editar migration já aplicada.** A constraint `chk_root_parent` nasce em `V20260910005__create_folders.sql`; o endurecimento, portanto, **não** é um `ALTER` dentro dela nem de qualquer outra migration já executada, e sim uma migration **nova**, com versão e nome próprios, no padrão `V{YYYYMMDD}{NNN}__...` do módulo `dbupdate` do contexto `document`. O mesmo vale para a coluna de dono e o índice único parcial de M-12: são migrations novas, e a data/versão exata de cada uma é `[A CONFIRMAR]` no `PLAN.md`. Onde o módulo `document` já tenha migrations aplicadas, nada é reescrito — a divergência entre a migration original e o schema atual é **absorvida pela migration nova**, que é idempotente quando o endurecimento já estiver em vigor.

**Mapa explicitamente **sem** mudança** (o que o ADR probou que não pode ser tocado):** `AclChainBuilder`, `AclContextAssembler`, `AclGateImpl`, `NodePermissionResolver`, `AclManageGuard` (fora da recusa nova), `RootFolderWriter`, `RootImmutableException` (o novo veto o **espelha**, não o altera), `DocumentServiceImpl.requireParentFolder` / `ROOT_CANNOT_CONTAIN_DOCUMENTS`, `FolderCode`, `uq_folders_root`, `uq_folders_company_parent_name`, toda query de `node_grant`, todo plano de índice de ACL.

**Sobre `chk_root_parent` (revisão 3 — resolvido):** na revisão 1 esta constraint aparecia como "sem mudança", porque o ADR a declarava como a garantia de que `parent_id = NULL` é exclusivo da raiz. A revisão 2 **não** confirmou isso e abriu C-4 como decisão de schema pendente. A revisão 3 **fecha** a questão: pela decisão Q-8, a constraint **é endurecida por migration nova** (RF-13, M-31), e a garantia que o ADR atribuía a ela — e que ela **não** fornecia — passa a existir de fato. Consequência para este mapa: a constraint **sai** da lista de "sem mudança" e **entra** em M-31. A lista de "sem mudança" acima foi escrita na rev. 2 e, lida isoladamente, voltaria a afirmar o oposto do que a decisão de agora estabelece.

---

## 6. Matriz de testes

### 6.1 Unitários (JUnit 5 + Mockito + AssertJ, `*ServiceImpl`, **sem** `@SpringBootTest`, **sem** `@WebMvcTest`, **sem** H2, **sem** Lombok, fakes em `fake/`)

| ID | Alvo | O que fixa |
|---|---|---|
| UT-01 | `FolderServiceImpl` — projeção | Predicado de linha estrutural oculta aplicado **antes** do cálculo do total; `total == items` |
| UT-02 | `FolderServiceImpl` — `tree` | Raiz não é nó raiz; primeira camada é a de primeiro nível |
| UT-03 | `FolderServiceImpl` — `breadcrumb` | Sem crumb de raiz; primeiro nível ⇒ 1 item |
| UT-04 | `FolderServiceImpl` — `create` com `parentId` nulo e não nulo | `null` resolve para a raiz (backend); com `parentId` explícito usa o destino |
| UT-05 | `FolderServiceImpl.requireReadableRoot` / `DocumentServiceImpl.requireReadableRoot` | Ramo de owner **com grant nominal** aceita; ramo sem grant nominal, sem dono, ou com membership não ativa rejeita; `RootAccessState` interroga a raiz (não a pasta); a checagem de raiz-fechada continua dura mesmo no ramo de owner (INV-03b) |
| UT-06 | Regra de derivação do `name` físico | Determinismo, normalização, truncamento, limite de 2..120, ausência de `/`, sufixo desambiguador |
| UT-07 | `PersonalFolderProvisioner` (impl) | Idempotência (2ª chamada é no-op); fail-closed propaga; pré-condição de raiz ausente **falha** e não cria raiz |
| UT-08 | `FolderController` / mapper web (sem `MockMvc`, sem Spring) | `parentId` nulo ⇒ rejeição de validação; `displayName`/`parentVisible` projetados conforme INV-06 |
| UT-09 | Envelope de erro 503 | Código de distinguishing presente; sem stack trace; sem nome de tabela; sem id de tenant; **sem motivo interno** (C-6) |
| **UT-10** | **Ponto de escrita de herança** (rev. 4 — corrigido; a revisão 3 afirmava que o alvo era `FolderServiceImpl`, o oposto de M-26 na mesma revisão). Alvo: o veto de **VETO-1** exercitado **no ponto de escrita de herança escolhido em M-26/M-32** — `NodeGrantServiceImpl.setInheritance` (decisão) **e/ou** `DocumentNodeInheritanceReader.setInheritPermissions` (última escrita efetiva) —, **não** `FolderServiceImpl` | `inherit = true` sobre a área pessoal ⇒ veto, **antes** de qualquer escrita; `inherit = false` ⇒ sem veto; alvo comum ⇒ sem veto; **avaliação do alvo com erro ⇒ veto** (fail-closed). **Declaração explícita de cobertura:** um teste que exercite **apenas** `FolderServiceImpl` **não cobre VETO-1** e **não pode ser contabilizado** para VETO-1, porque `FolderServiceImpl` não está no caminho de escrita da herança. A prova de que o veto é **invocado pelo caminho de produção** é a **IT-48** (chamada sem `MockMvc`), não esta UT: uma UT de classe isolada prova a decisão da classe, e a decisão de uma classe nunca invocada continua sendo verde. |
| **UT-11** | **Ponto de escrita de `move`** (rev. 4 — o alvo não mudou: `FolderServiceImpl`, antes da limpeza de grants) | `move` com alvo = área pessoal ⇒ veto, **antes** da limpeza de grants; `move` com alvo = subpasta interna ⇒ **sem** veto (VETO-3); o veto é decidido por **tipo de nó**, e um teste que varia `ATLAS_ACL_L1_STAGE` e `@HasPermission` demonstra que o resultado **não** muda |

### 6.2 Integração (`*IT.java`, Testcontainers PostgreSQL, `DatabaseCleaner.reset()`)

| ID | Cenário | Veredito exigido |
|---|---|---|
| IT-01 | `GET /internal/folders` com tenant saudável | Raiz ausente do `content` **e** `total` == quantidade filtrada |
| IT-02 | `GET /internal/folders/tree` | `$[0]` **não** é a raiz; nenhum nó tem a raiz como pai sintético |
| IT-03 | `GET /internal/folders/{id}/breadcrumb` de pasta de primeiro nível | 1 item, sem "Raiz" |
| IT-04 | Segundo usuário `ACTIVE` do mesmo tenant recebe área pessoal | Sucesso, sem `FOLDER_NAME_CONFLICT` |
| IT-05 | **Admin** lista grid/árvore | Área pessoal de **outro** membro **ausente** (INV-02) |
| IT-06 | Admin faz `GET /{id}` da área pessoal alheia | **404** anti-oracle, **não** 403, **não** 200 |
| IT-07 | Usuário comum tenta grant `EVERYONE`/grupo na área pessoal alheia | **403**, sem escrita parcial em `node_grant` |
| IT-08 | Dono cria subpasta, documento e `DRAFT` dentro da área pessoal | `DRAFT` visível para o dono (INV-13) |
| **IT-09** | **OWNER** em tenant **sem** `MANAGE` válido na raiz lê grid/árvore/breadcrumb/documentos | **200** — ramo de owner do readiness (INV-03) |
| **IT-10** | **ADMIN (não-dono)** em tenant **sem** `MANAGE` válido na raiz | **503** `ROOT_REPAIR_REQUIRED` — **negativo obrigatório**; bloqueante de release |
| **IT-11** | `COMPANY_MEMBER` **sem** área pessoal, tenant sem admin ativo | **503** — não-dono não se beneficia (INV-03) |
| IT-12 | `COMPANY_MEMBER` **sem papéis** mas **com** área pessoal, tenant sem admin ativo | **200** — área pessoal é do membro, não do papel |
| **IT-13** | `PUT` replace de grants com `EVERYONE` em `shareable = false` | **403**; nada gravado; auditoria com `event_action`/`subject_type` aceito pelo CHECK (sem 500) |
| IT-14 | `PUT` replace de grants com `company_user` externo em `shareable = false` | **403**, sem escrita parcial |
| IT-15 | `DELETE` do `MANAGE` do dono na pasta pessoal (nó fechado) | **Negado** — convive com `requireAnotherManageOnClosedNode` |
| IT-16 | Nome de usuário patológico (caracteres fora do alfabeto, 120+ chars, colapso < 2 chars) | Provisão **não** quebra; `name` derivado válido e distinto |
| IT-17 | `move` de pasta de primeiro nível com subárvore | `path` da subárvore inteira reescrito, **incluindo** o segmento da raiz (cascata não truncada) |
| IT-18 | Projeção em tenant quebrado, solicitante não-dono | **503** — esconder a raiz **não** desligou o readiness (INV-08) |
| IT-19 | Interrogação do reader com apenas a área pessoal, sem `MANAGE` na raiz | `noValidManage` **para não-dono**; a pasta pessoal **não** satisfaz o reader (INV-10) |
| IT-20 | Projeção que estoura orçamento / duplicata / deadline | Fecha **sem** página nem total parcial; 503 **sem** o código de reparo |
| IT-21 | `ACTIVE → BLOCKED → ACTIVE → REMOVED` | Pasta e documentos **intactos** em todas as transições (INV-12) |
| IT-22 | **Cross-tenant**: membership do tenant Y em projeção e escrita do tenant X | **Não aparece**; escrita **negada** (isolamento) |
| IT-23 | `POST /internal/folders` com `parentId` nulo/absente no cliente interno | **400/406** de validação |
| IT-24 | `FolderService.create(name, null)` chamado internamente (fora da web) | Ainda resolve para a raiz — compatibilidade preservada (INV-14) |
| IT-25 | Onboarding de membership em tenant **sem** raiz | Onboarding **falha**; raiz **não** é criada pela porta (INV-15) |
| IT-26 | Falha de provisioning injetada | Membership **não** commitada (fail-closed) |
| IT-27 | Publicação do evento de membership **fora** de transação | Falha alto; nada é gravado |
| IT-28 | Reprocessamento do evento (chave já em `processed_event`) | No-op; sem pasta duplicada, sem regrant |
| IT-29 | `GET /internal/folders/{id}` com o id da raiz | **200** — comportamento de `RootClosedIT` preservado (R-5 aceito) |
| IT-30 | Renomear/mover/deletar a raiz | Erro de imutabilidade, sem alteração |
| IT-31 | `FolderResponseDTO` de pasta de primeiro nível e de área pessoal | `parentVisible = false`; `displayName` = rótulo fixo na área pessoal (Q-3) |
| IT-32 | Renomear a área pessoal | `displayName` **inalterado**; detecção por dono **inalterada** |

#### 6.2.1 ITs adicionais exigidas pelo `SECURITY-REVIEW-022` (rev. 2)

Estas 12 ITs foram exigidas pelo parecer para liberar a entrega. **IT-33, IT-34 e IT-42 são as três que faltavam** e que fecham B-1, B-2 e a detecção de deriva. Nomes são propostas do parecer; **o critério é o que importa** (ver §10.1, R-11, sobre por que a suíte da revisão 1 dava verde sobre INV-02 quebrado).

| ID | Cenário | Veredito exigido |
|---|---|---|
| **IT-33** | Dono faz `PUT /internal/folders/{id}/inheritance` com `inherit = true` na **própria** área pessoal, **rodada explicitamente com `ATLAS_ACL_L1_STAGE=B`** (rev. 4, R-5) | **Recusado** (VETO-1); `inherit_permissions` continua `FALSE`; admin continua em `404` na área (o veto falhou fechado); nada gravado fora da combinação de auditoria aceita pelo CHECK. **Estágio explícito:** o stage B é o estágio em que `FOLDER_WRITE` chega a `COMPANY_MEMBER`; rodar ali prova que o veto **não depende do estágio**, que é o que UT-11 afirma. O estado é lido **fora** do caminho HTTP exercitado (ver IT-48) |
| **IT-34** | Dono faz `POST /internal/folders/{id}/move` da **própria** área pessoal para uma pasta corporativa onde ele tem `WRITE`, **rodada explicitamente com `ATLAS_ACL_L1_STAGE=B`** (rev. 4, R-5) | **Recusado** (VETO-2); `parent_id`/`path`/`depth` **inalterados**; `inherit_permissions = FALSE`; o `MANAGE` do dono **continua existindo** (prova contra a limpeza de grants da subárvore). **Estágio explícito:** mesmo motivo de IT-33, com `FOLDER_MOVE`. O estado é lido **fora** do caminho HTTP exercitado (ver IT-48) |
| **IT-35** | Dono move uma **subpasta dentro** da própria área pessoal, para destino gravável | **Permitido** (VETO-3); o dono mantém `MANAGE` efetivo pela cadeia fechada; admin continua em `404` (não-regressão da re-herança de subárvore em cadeia fechada) |
| **IT-36** | Dono `BLOCKED` e, separadamente, `REMOVED`, e usuário bloqueado globalmente, em tenant sem `MANAGE` na raiz | **Negação** (404/403 conforme contrato) — **nunca** 200, **nunca** "pronto"; a pasta e os documentos continuam **intactos** (C-1 + RF-10) |
| **IT-37** | **Três casos explícitos (rev. 4 — R-1)**, todos em tenant sem `MANAGE` na raiz, com o solicitante sendo o **dono** da área pessoal: (a) a área pessoal **nunca teve** grant `MANAGE`; (b) o grant `MANAGE` do dono foi **removido**; (c) o grant do dono foi **rebaixado de `MANAGE` para `READ`** | **503 `ROOT_REPAIR_REQUIRED` nos três casos.** Os três juntos provam que a exceção é por **grant nominal de nível `MANAGE`**, e não por existência da linha nem por existência de grant de qualquer nível (C-1). **Por que o caso (c) é obrigatório e não decorativo:** é a variante mais provável de bug de implementação da cláusula — comparar a **existência** do grant em vez do **nível** efetivo — e nenhuma IT anterior a rev. 4 o pegava: (a) e (b) passam com uma implementação `!= null` |
| **IT-38** | **Cross-tenant de readiness**: (a) `company_user` dono em A pede leitura em B quebrado; (b) token com `company_id` = B + `company_user_id` de A | (a) **503**; (b) **404 sem nenhum dado de B**; nenhuma linha de A aparece em resposta |
| **IT-39** | Pré-condições estruturais sob a exceção: (a) tenant **sem raiz**; (b) raiz com `inherit_permissions = TRUE` | **503** nos dois casos, **mesmo para o dono** (INV-03b / C-3) |
| **IT-40** | Integridade estrutural: criação de pasta pessoal **fora** da raiz do mesmo tenant; e `CUSTOM` com `parent_id = NULL` | Ambas **negadas no serviço** e barradas por restrição de banco; nenhum nó estrutural extra aparece na projeção. **Rev. 3: a camada de banco deixou de ser condicional.** A camada de serviço (recusa no `FolderServiceImpl`) e a camada de banco (CHECK endurecido por RF-13/M-31) são **ambas obrigatórias** nesta IT. A marcação de "camada de banco condicional à decisão pendente" **está removida** — ela existia na revisão 2 porque C-4 estava aberta, e não há mais decisão a aguardar. A prova de que a camada de banco está presente é IT-45/IT-47, não IT-40 (ver §6.2.2) |
| **IT-41** | Envelope do 503: corpo, campos e **contraste** com outro 503 | Código por campo presente; **sem motivo interno**, nome de tabela, id de tenant, stack trace; 503 genérico **sem** o código; o motivo está no **log** com request id e `company_id` (C-6) |
| **IT-42** | **Drift de estado em CI** (gate M-30 / G-01 ampliado) | Para **toda** área pessoal: `inherit_permissions = FALSE`, atributo de não-compartilhável efetivo, **exatamente um** grant `MANAGE` cujo sujeito é o dono, `parent_id` = raiz da mesma empresa. Falha **nomeando** tenant + `company_user_id` |
| **IT-43** | **INV-10 ampliado**: tenant cujo **único** `MANAGE` está numa área pessoal | `noValidManage` para não-dono **e** para o dono de uma área de **outro** membro; o reader **não** aceita `code = 'CUSTOM'`; `MANAGE` na raiz continua sendo a única condição que satisfaz o caminho legado (C-2/C-3) |
| **IT-44** | Recusa de não-compartilhável e de herança com `EVERYONE`, `organization_group` e `company_user` externo | Todas **recusadas**, cada uma por caso explícito; `node_grant` **inalterado**; `MANAGE` do dono não removível; auditoria aceita pelo CHECK (**sem** 500) |

#### 6.2.2 ITs adicionais exigidas pela decisão Q-8 (rev. 3 — C-4 fechado)

**IT-45, IT-46 e IT-47 são obrigatórias, não condicionais.** A revisão 2 declarava a camada de banco de IT-40 como **condicional** a uma decisão que ainda não existia, o que autorizava uma entrega com o CHECK por endurecer. Com Q-8 decidido, essa condicionalidade **cai**: a garantia de que `parent_id IS NULL` é exclusivo da raiz passa a ser exigida em banco, e o teste que a exige é de **banco**, não de aplicação.

| ID | Cenário | Veredito exigido |
|---|---|---|
| **IT-45** | **Rejeição em banco da inserção inválida** — após a migration de M-31, tentativa de inserir e, separadamente, de **atualizar** uma pasta com `parent_id IS NULL` e `code = 'CUSTOM'` | **Rejeitada pelo banco** com violação de constraint. O teste escreve direto no banco, sem passar por serviço, controller ou repositório: nenhum `catch` de aplicação pode converter a violação em sucesso, e nenhum caminho de aplicação pode ser creditado por esta prova. AIT que passasse pelo serviço não provaria INV-19 (INV-19) |
| **IT-46** | **A raiz continua válida** — inserção e atualização da raiz do tenant (`code = 'ROOT'`, `parent_id IS NULL`), e a criação de tenant **pela aplicação** | **Aceitas pelo banco**, e a criação de tenant pela aplicação **segue funcionando**. Esta é a IT que impede que a correção de C-4 quebre a provisão de raiz (RF-03/INV-15): uma restrição endurecida que rejeita a própria raiz é pior que a segunda raiz, porque derruba o tenant inteiro |
| **IT-47** | **Segurança da migration sobre dado existente**, nos dois lados: (a) base sem linhas violadoras; (b) base com ao menos uma linha `CUSTOM` com `parent_id IS NULL` | (a) a migration **conclui**; (b) a migration **aborta**, o erro **nomeia a empresa e a pasta** com dump limitado, e **nenhuma linha foi alterada** antes da falha. Comportamento **não convergente** é o decidido (ver RF-13, justificativa) — a IT fixa isso, para que uma futura "melhoria" que converja em silêncio quebre um teste em vez de passar despercebida |

#### 6.2.3 ITs exigidas pelo addendum de revalidação (rev. 4)

**IT-48 é obrigatória e bloqueante de release**; IT-49 e IT-50 são checagens de **gate**, não ITs de comportamento, e entram em G-01.

| ID | Cenário | Veredito exigido |
|---|---|---|
| **IT-48** | **Veto exercitado na camada de escrita, sem `MockMvc`.** Três chamadas diretas ao serviço/porta, cada uma sobre a área pessoal e cada uma com o estado lido **fora** do caminho exercitado: (a) `NodeGrantService.setInheritance(..., FOLDER, areaId, true, actor)` — a decisão de escrita da herança; (b) `FolderService.move(areaId, destinoGravavel)` — o serviço de pasta; (c) `NodeInheritanceReader.setInheritPermissions(..., FOLDER, areaId, true)` — a última escrita, incluída **se e somente se** essa for a forma escolhida em M-26/M-32 | (a) **recusado**, e `folders.inherit_permissions` continua `FALSE`; (b) **recusado**, com `parent_id`/`path`/`depth` **inalterados** e o grant `MANAGE` do dono **ainda presente**; (c) **recusado**, com o mesmo estado. **Todas** as asserções de estado são lidas por leitura direta no banco (ou por repositório, fora do serviço sob teste) — **nunca** pelo corpo de uma resposta. **Bloqueante de release** |
| **IT-49** | **Gate de estado (G-01): nenhum nó com `parent_id` apontando para pasta de outra `company_id`** | Contagem **exata**; falha **nomeando a empresa** do nó e a empresa do pai, com dump limitado. Query barata, equivalente às demais de G-01. Cobre a lacuna de R-2 (§0.4.1): pai cross-tenant é **representável** e **não** impedido em banco, logo a defesa é **detecção nomeada**, e a IT precisa dizer isso em vez de fingir que impede |
| **IT-50** | **Gate de estado (G-01): exclusividade de `parent_id IS NULL` em escala GLOBAL** — nenhuma pasta, de **qualquer** `code` não-raiz, em **qualquer** tenant, com pai nulo | Falha nomeando tenant e pasta. **Gate ≠ prova de banco:** esta checagem é a duplicação de INV-19 no gate (dublada por dívida 12), e a **prova de que a garantia é de banco é IT-45** — escrever no gate que IT-50 é a prova seria exatamente a confusão que R-11 registrou |

**Por que IT-48 é obrigatória — a lacuna que ela fecha (rev. 4).** Todas as ITs de veto desta SPEC até a revisão 3 — IT-33, IT-34, IT-35, IT-44 — são **de ponta a ponta**, pelo `MockMvc`. Nenhuma delas prova que o veto mora no **domínio**. Um veto implementado em advice, controller, filtro ou interceptor — que é **exatamente** o que RF-12 proíbe — **passaria** todas elas, porque o endpoint devolveria a recusa. E as UT-10/UT-11 testam a *classe do guard* em isolamento, o que **não** prova que o caminho de produção a invoca: uma classe de veto corretamente implementada e nunca chamada é verde. Como o bypass de VETO-1 está em **outro módulo** (`access-control`) e o ponto de entrada é uma decisão não forçada pela SPEC (M-26/M-32, forma 1 ou forma 2), a classe de defeito **"veto na camada errada"** — e, com ela, **"veto na classe certa mas no caminho errado"** — não é descoberta por nenhum teste. IT-48 é a única que a pega, porque é a única que **não passa pelo HTTP**.

**A mesma exigência se estende às asserções de estado de IT-33 e IT-34:** `inherit_permissions`, `parent_id`, `path`, `depth` e a existência do `MANAGE` do dono precisam ser lidos **fora** do caminho exercitado, para que uma resposta mentirosa — ou um advice que responda a recusa sem que nada tenha sido de fato barrado — não produza verde. Isso está escrito nos critérios de IT-33/IT-34 na revisão 4.

### 6.3 Gate de CI

| ID | Gate | O que falha |
|---|---|---|
| G-01 | `PersonalFolderGateIT` — pós-provisionamento, **ampliado na rev. 2** (M-30), **novamente na rev. 3** (Q-8) e **novamente na rev. 4** (IT-49/IT-50): existência **e estado**, incluindo ausência de nó estrutural paralelo e ausência de pai alienígena | `ACTIVE` sem pasta pessoal; ou área pessoal com `inherit_permissions = TRUE`, sem atributo de não-compartilhável efetivo, com `parent_id` ≠ raiz da mesma empresa, ou com grant `MANAGE` cujo sujeito não é o dono / duplicado. **Rev. 3:** verifica que **não existe nenhuma pasta com `parent_id IS NULL` e `code` não-raiz** em nenhum tenant — a mesma invariante de INV-19 que o CHECK endurecido de RF-13 mantém em banco. **Rev. 4 — IT-50:** a exclusividade de `parent_id IS NULL` é afirmada **globalmente** (qualquer `code` não-raiz, em qualquer tenant), e não apenas para linhas com dono. **Rev. 4 — IT-49:** verifica que **nenhum** nó de `folders`, de qualquer tipo, tem `parent_id` apontando para nó de outra `company_id` — lacuna de R-2, que é **detectada e nomeada**, não impedida em banco (§0.4.1, dívida 13). Mensagem nomeia `slug` + `company_user_id`; contagem exata com dump limitado |
| G-02 | `PersonalFolderGateIT` — **negativos** | `PENDING_INVITE`, `BLOCKED` e `REMOVED` **não** são offense |
| G-03 | `PersonalFolderConvergenceMigrationIT` — classe separada, **sem** `@BeforeEach` troncante | Executa o **script real** de backfill e depois exige gate vazio, **incluindo** o tenant `atlas-demo` |
| G-04 | Detector de raiz (M-22) | Id da raiz aparece em F2 ou F3 |
| G-05 | `SchemaAlignmentTest` (Surefire, TD-01) | Coluna nova de entidade sem coluna correspondente na migration — cobre a coluna de dono **e** o atributo de não-compartilhável, se ele for coluna (C-5) |
| **G-06** | **Detector de bypass do veto** (M-26, novo na rev. 2; rev. 4) | Um caminho de escrita de pasta **ou de herança** novo que não consulta o guard de veto da área pessoal. Analogue a INV-16/G-04: a classe de bypass é "caminho novo que não passa pelo ponto único", e ela só é detectável se o detector existir. **Rev. 4:** o detector passa a cobrir **os dois** pontos de escrita nomeados em M-26 — o do caminho de herança e o do serviço de pasta — porque eles não são o mesmo ponto, e um detector ancorado em um só deixa o outro descoberto. Complemento mecânico do G-06 é a **IT-48**, que prova residência do veto no caminho exercitado |

**Dupla defesa declarada (rev. 3, mantida na rev. 4):** a checagem de exclusividade de `parent_id IS NULL` aparece em **dois** lugares independentes — a restrição de banco de RF-13/M-31, verificada no instante de cada escrita, e a checagem de `G-01` (IT-50), que a torna **redundante como mitigação** e útil como **detecção nomeada** de banco já violado (dívida 12). A eliminação de um dos dois **não** é neutra: remover a constraint reintroduz C-4 e remover a checagem do gate perde a nomeação da empresa em ambiente já degradado. As ITs que travam as duas metades são IT-45/IT-46 (banco) e IT-42/IT-50 (gate). **A mesma separação vale para R-2** (§0.4.1): IT-49 é **gate**, e não existeConstraint que impeça pai cross-tenant — a prova de que essa garantia existe em banco seria uma IT no formato de IT-45, e ela não é exigida nesta entrega porque a garantia **não** é exigida.

**Gate de release (H6):** `mvn clean install -Dintegration.test.skip=false -Pintegration` com **0 falhas**, incluindo as duas ITs negativas de readiness (IT-10, IT-11) **e as negativas de veto (IT-33, IT-34, IT-37)**, as negativas de visibilidade (IT-05, IT-06, IT-22) e, **desde a rev. 3, as três ITs de banco de RF-13 (IT-45, IT-46, IT-47)**. **Desde a rev. 4, acresce-se a IT-48, bloqueante de release**, e as checagens de gate IT-49/IT-50 dentro de G-01. Cobertura mínima: 80% de service, 90% de domain.

**Advertência de gate (rev. 2, ampliada na rev. 4):** IT-05 e IT-06 **não** são evidência de INV-02 para os fins desta revisão — elas verificam *leitura por terceiro no estado provisionado*, e o bypass de VETO-1/VETO-2 produz o estado degradado **antes** de elas medirem qualquer coisa. Um gate de release que conte IT-05/IT-06 como prova de isolamento e dispense IT-33/IT-34 está medindo o estado errado. O par obrigatório de prova de isolamento é **IT-05/IT-06 (estado provisionado) + IT-33/IT-34 (após tentativa de mutação pelo dono) + IT-42 (drift em CI)**. **Acrescentado na rev. 4:** a esse trio acresce a **IT-48**, porque IT-33/IT-34 medem a mutação pelo caminho HTTP e não provam que o veto está no domínio — um gate que dispense a IT-48 pode ser verde com o veto na camada errada. E **IT-50 não pode ser creditada como prova de INV-19 em banco**: a prova de banco é IT-45.

---

## 7. Rastreabilidade e breaking changes

### 7.1 RF → teste

| RF | Unit | IT | Gate |
|---|---|---|---|
| RF-01 ocultar raiz | UT-01, UT-02, UT-03 | IT-01, IT-02, IT-03, IT-29, IT-30 | G-04 |
| RF-02 nome derivado | UT-06 | IT-04, IT-16, IT-31, IT-32 | G-01 |
| RF-03 provisão transacional | UT-07 | IT-25, IT-26, IT-27, IT-28 | G-01, G-03 |
| RF-04 ciclo de vida de pasta | UT-04, UT-08 | IT-17, IT-23, IT-24, IT-30 | — |
| RF-05 pasta inicial | UT-07 | IT-04, IT-08, IT-12 | G-01, G-02 |
| RF-06 DTO | UT-08 | IT-31, IT-32 | — |
| RF-07 `shareable = false` | — | IT-07, IT-13, IT-14, IT-15 | — |
| RF-08 exceção por owner (grant nominal) | UT-05 | **IT-09**, **IT-10**, IT-11, IT-12, IT-18, IT-19, **IT-36**, **IT-37**, **IT-38**, **IT-39**, **IT-43** | — |
| RF-09 tela de 503 | UT-09 | IT-18, IT-20, **IT-41** | — |
| RF-10 sobrevivência | UT-07 | IT-21, **IT-36** | G-02 |
| RF-11 gate de CI | — | — | G-01..G-05, **IT-49, IT-50 (dentro de G-01)** |
| **RF-12 veto de escrita** | **UT-10** (ponto de escrita de herança), **UT-11** (ponto de escrita de `move`) | **IT-33**, **IT-34**, **IT-35**, **IT-44**, **IT-48 (bloqueante de release, sem `MockMvc`)** | **G-01 (estado), G-06 (bypass, nos dois pontos de escrita)** |
| **RF-13 CHECK endurecido por migration** (rev. 3) | — (é mudança de schema; sem lógica de aplicação a testar em unidade) | **IT-45**, **IT-46**, **IT-47**, IT-40 | **G-01 (IT-50: exclusividade de `parent_id IS NULL`, dupla defesa), G-03-análogo (convergência da migration)** |

Cobertura RF→teste: **13/13 (100%)**. Cobertura IT→INV: todas as 19 invariantes têm pelo menos um teste; INV-02 e INV-17/INV-18 têm **três** cada (estado provisionado, tentativa de mutação, drift em CI), porque uma só não cobre as duas classes de defeito; INV-19 tem **quatro** (IT-45 e IT-46 no banco, IT-47 na migration, IT-40/IT-42 na aplicação e no gate), porque a garantia é de banco e a prova de uma garantia de banco não pode ser um teste de aplicação. **Rev. 4:** INV-17 e INV-18 ganham uma **quarta** cobertura cada — a **IT-48**, sem `MockMvc` — porque as três anteriores medem o efeito pelo caminho HTTP ou em CI, e nenhuma delas prova que o veto **é invocado pelo caminho de escrita**. INV-19 **não** ganha IT de banco para o pai cross-tenant, porque essa garantia **não** é exigida (é dívida 13, defendida por gate e não por constraint).

### 7.2 Breaking changes esperados

1. **`AclPageProjectionIT` — quebra esperada.** fixa `$[0].id` = raiz em `/tree`. Com RF-01, `$[0]` é a primeira pasta de nível superior. É **atualização de expectativa**, não bug: o teste fixava o comportamento antigo.
2. **`FolderControllerIT` caso BDD-12 — quebra esperada.** fixa breadcrumb de dois itens começando com "Raiz". Com RF-01, um breadcrumb de pasta de primeiro nível tem **um** item. Atualização de expectativa.
3. **`FolderResponseDTO` ganha campos** — mudança de contrato additive; clientes que desserializam com schema estrito precisam aceitar campos novos.
4. **`POST /internal/folders` com `parentId = null` passa a ser rejeitado na web** — breaking para qualquer cliente que dependia da resolução implícita. Coberto por IT-23; resolução no backend preservada (INV-14).
5. **Leituras de não-dono em tenant sem admin ativo mudam de 503 para 200 se o solicitante for dono de área pessoal** — mudança de status intencional; IT-09 fixa o novo comportamento e IT-10/IT-11 fixam que **não** vaza para admin/não-dono.
6. **Grants em `shareable = false` passam a ser recusados** — breaking para qualquer escrita que hoje "funciona" e não deveria; hoje nenhuma-ui expõe, mas a API é alcançável direto.
7. **Total de paginação** pode **diminuir** em 1 em grids que incluíam a raiz — correto (INV-09), mas clientes que guardavam a contagem precisam releitura.
8. **A raiz continua devolvendo `200` em `GET /{id}`** — inalterado, deliberado (R-5 aceito, ADR §6 item 1).
9. **`PUT` de herança com `inherit = true` sobre a área pessoal passa a ser recusado** (rev. 2) — breaking para qualquer escrita que hoje "funciona" e não deveria: no estado atual, um `PUT` desses **abre a área pessoal ao admin**. Nenhuma UI expõe esse toggle hoje, mas a API é alcançável direto por qualquer membro no stage B, e a operação que hoje "funciona" é exatamente a que quebra o requisito duro D6.
10. **`POST` de `move` da área pessoal passa a ser recusado** (rev. 2) — breaking para qualquer cliente que movesse a própria área pessoal. Consequência funcional a declarar: o dono **não** tem mais como reporar a própria área, e portanto a área pessoal é estruturalmente fixa sob a raiz do tenant, como a raiz é estruturalmente fixa. Clientes de UI devem refletir: item de primeiro nível **não arrastável**.
11. **O motivo interno do 503 sai do corpo** (rev. 2, C-6) — clientes que parseavam a mensagem para distinguir causa passam a usar o **campo** de código. É breaking por construção e é intencional: o campo de código é o contrato, o texto nunca foi contrato.

Nenhum dos itens 1 e 2 é bug a ser corrigido: são os testes do comportamento anterior, e a atualização de expectativa precisa passar por revisão explícita para que ninguém "conserte" o filtro em vez do teste.

---

## 8. Dívidas

**Nenhuma resolvida nesta entrega.** As quatro primeiras são as do ADR (§8 itens 1–4); as demais são acrescidas por esta SPEC. **Rev. 4: 13 dívidas** (12 na rev. 3, mais a 13, que é o registro de R-2).

| # | Dívida | Origem | Encargo | Impacto se nunca paga |
|---|--------|--------|---------|---------------------|
| 1 | **Eliminar de verdade a linha raiz** (desenho de herança sem elo de truncamento, readiness sem ponto de interrogação, retirada do `TenantRootProvisioningGateIT`) | ADR §8.1 | Arquitetura | Maior rendimento e maior destruction se atacada por partes |
| 2 | **Árvore física no storage + mudança da assinatura da porta `ContentStorage`** | ADR §8.2 | Arquitetura | `move` segue como `UPDATE` em massa de prefixo; a área pessoal não é exceção |
| 3 | **`unblock` / `unblockGlobal` — 2 arestas que não publicam o evento de membership** | ADR §8.3, colisão C-9 | `identity` | Inofensivo para a área pessoal (a pasta já existe, chave marcada). Quando alguém "consertar" para emitir, o `processed_event` ignora — **correto**, e é a prova de que a chave por membership é a escolha certa |
| 4 | **Volume por empresa em tabela** | ADR §8.4, colisão C-2 | Arquitetura | A raiz segue como única referência estrutural compartilhada; a área pessoal depende dela |
| 5 | **Retenção / purga da área pessoal de membership `REMOVED`** | ADR §8.5; Q-5 = SOBREVIVE | Produto + Arquitetura | Pastas órfãs em disco, contando para `Folder.TREE_CAP` e para o orçamento de projeção. **A decisão de sobrevivência precisa de DONO DE PRODUTO nomeado** (Q-5); sem nome, é pendência **bloqueante de produção** (§9) |
| 6 | **Mecânica de "não compartilhavel" para o caso `shareable = true`** | ADR §8.6, colisão C-6; Q-4 = PERMANENTE | `access-control` | `NodePermissionResolver` só faz `max()` e não existe grant negativo: `shareable = true` exigiria negação explícita ou escopo de sujeito. Implementá-lo hoje produziria **falsa promessa** de área editável. Dívida assumida conscientemente |
| 7 | **Remoção do fallback `parentId = null → raiz` no backend** | ADR §8.7; INV-14 | `document` | Ambiguidade de contrato permanente: a web rejeita, o serviço aceita |
| 8 | **Proteção contra deleção da própria área pessoal pelo dono** (RF-04) | Esta SPEC | `document` | Sem substituição para a pasta, o dono perde a entrada; hoje a proteção é por veto, não por modelo |
| 9 | **Envelope de erro 503 estruturado** (RF-09) | Esta SPEC | `document/web` | Sem ele, o 503 é indistinguível de erro genérico e o usuário fica sem pista — esconder a raiz **aumenta** esse risco |
| 10 | **Atributo de não-compartilhável como coluna de primeira classe** (C-5) | `SECURITY-REVIEW-022` 5.4 + M-12 corrigido | `access-control` + `document` | Enquanto a forma não for decidida (coluna com CHECK, ou predicado derivado de `owner_company_user_id IS NOT NULL`), Q-4 "permanente" é regra **aplicacional** sem restrição de banco: um `UPDATE` de coluna — seed novo, restore de dump, script de convergência — levaria o atributo a `true` e **nenhuma** IT de grant acusaria, porque elas cobrem `replaceAll`, não o estado da coluna. Detectado por G-01/IT-42, não impEDITO |
| 11 | **Proteção contra `move` da área pessoal por modelagem, não por veto** (RF-12 é veto; a dívida é o modelo) | Esta SPEC (rev. 2), espelhando a dívida 1 | Arquitetura | O veto de VETO-2 é fail-closed e testado, mas continua sendo uma **negação** em código: ele protege enquanto ninguém escreve um caminho novo que o contorne. O detector G-06 é o que fecha a janela, e detectores não substituem invariante em banco |
| **12** | **Gate de estado (G-01) fica redundante para a exclusividade de `parent_id IS NULL`** (rev. 3, consequência de Q-8=(a)) | Esta SPEC (rev. 3), C-4 | `document` | Com o CHECK endurecido (INV-19), a exclusividade de `parent_id IS NULL` passa a ser garantida **em banco**, no instante de cada escrita: nenhum `INSERT`/`UPDATE` — vindo da aplicação, de um script, de um restore de dump ou de um seed — consegue produzi-la. A checagem correspondente em `G-01` **deixa de ser a mitigação** e passa a ser **dupla defesa**: ela é mantida porque (i) é a forma de **detectar** um banco já em estado violador (o CHECK impede, mas não detecta o que já existia antes da migration) e (ii) o gate é onde a divergência aparece **nomeada por empresa**, o que a migration não faz depois de aplicada. Ela **segue válida e obrigatória para as outras invariantes** do gate — `inherit_permissions = FALSE`, atributo de não-compartilhável efetivo, `MANAGE` único cujo sujeito é o dono, `parent_id` = raiz da mesma empresa — que continuam **sem** contraparte em banco. Encargo: manter a checagem, e não usá-la como justificativa para adiar outras políticas de endurecimento de schema |
| **13** | **`parent_id` apontando para pasta de outra empresa é representável** (rev. 4, R-2) | Addendum §4.2 e §6 R-2 | `document` | INV-19 trata a exclusividade do pai nulo, **não** a coincidência de empresa entre pai e filho; nada no schema amarra o par. Gravidade **baixa** e **não bloqueante**, por decisão de parecer: a projeção é escopada por `company_id` e a construção da cadeia filtra por empresa do sujeito, de modo que o vetor quebra a **promessa de unicidade estrutural** (a árvore tem uma âncora por tenant) e propaga `path`/`depth` herdados de um pai alienígena, **não** um vazamento de dados entre empresas. **Detectado por G-01/IT-49, não impEDITO** — mesma forma das dívidas 10 e 11. Encargo, se for paga: FK composta sobre o par empresa/pai, o que exige índice único correspondente e, por coerência com INV-19, um teste de banco no formato de IT-45. **Nota de leitura:** a órfã por deleção **não** faz parte desta dívida — ela é impossível, e quem a impede é a restrição da FK, não o CHECK (§0.4.1) |

---

## 9. Pendências e `[A CONFIRMAR]`

1. **[A CONFIRMAR] Nome da coluna de dono em `folders`.** O ADR escreve `folders.owner_company_user_id`. O nome exato da coluna e a entidade que a hospeda dependem da nomenclatura de `FolderEntity`/VO já adotada em `document/impl` — **não inventar aqui**; confirmar no `PLAN.md` contra o código real.
2. **[A CONFIRMAR] Localização física da regra de derivação do `name`.** Pode ser VO (`Folder`), `api` do domínio ou componente dedicado em `impl`. O ADR fixa a **semântica** (slug + sufixo desambiguador determinístico, respeitando 2..120 e sem `/`), não o **lugar**. Confirmar no `PLAN.md`; o comportamento é coberto por UT-06 e IT-16 independentemente do lugar.
3. **[A CONFIRMAR] Status do `shareable` alvo.** `shareable` não é editável por API (Q-4 permanente), logo o `403` de "não editável" é um caminho **teoricamente inalcançável** nesta entrega. Deixar o registro de status (403 vs 400 de contrato) definido no `PLAN.md`, sem criar endpoint para produzi-lo.
4. **[A CONFIRMAR] Rótulo exibido e i18n.** O rótulo é "Meus Documentos" (pt-BR) por decisão de D5/Q-2. A chave de i18n e a forma de entrega (chave no cliente vs rótulo no backend) não estão fixadas; `displayName` é o campo de contrato, e quem decide é o `ux-designer` junto com o frontend.
5. **Bloqueante de produção: DONO DE PRODUTO para a retenção (Q-5).** A decisão técnica está tomada e registrada (sobrevive), mas é decisão de **retenção de dado do usuário**. Sem um nome de dono de produto, a entrega fica bloqueada para produção — não para merge.
6. **Fora de escopo, por decisão:** eliminar a linha raiz; `shareable = true`; endpoint "criar pasta pessoal"; purge de membership removida; "voltar ao topo" por clique na árvore (mitigado por o grid ser a tela de topo).
   - **Nota rev. 2:** "mover a pasta pessoal" saiu desta lista. Na revisão 1 ela era "fora de escopo" por omissão; o `SECURITY-REVIEW-022` mostrou que a omissão **é** o bug (B-2), porque "não especificado" foi lido pelo código como "permitido". Item 6 agora significa "não é uma operação de produto" e o veto de VETO-2 é a regra — não há `move` da área pessoal em nenhum sentido.
7. **✅ C-4 — FECHADO pela decisão Q-8: endurecer `chk_root_parent` por migration.**
   O `SECURITY-REVIEW-022` §5.5 verificou que a restrição que o ADR citava **não** produz o efeito atribuído a ela: a disjunta de `CUSTOM` é satisfeita **independentemente de `parent_id`**, logo uma pasta com `parent_id = NULL` e `code = 'CUSTOM'` **passa** a restrição. Consequência: uma pasta pessoal criada assim seria (a) invisível ao filtro de exibição, que é por `code = 'ROOT'`; (b) invisível ao reader de prontidão, que exige `code = 'ROOT'`; (c) um nó estrutural **paralelo**, quebrando a premissa de "a raiz é a única âncora"; e (d) **não detectada** por `G-01`, cuja query só verifica empresa + dono.

   **Decisão do responsável técnico (2026-09-28), Q-8 = (a):** a restrição é **endurecida por migration**, de modo que nenhum `CUSTOM` (ou código não-raiz) possa ter `parent_id IS NULL`, e `parent_id IS NULL` volta a ser **exclusivo da raiz**. Registrado em **RF-13** (com o comportamento sobre dado violador — **falhar alto nomeando a empresa**, sem convergir — e seus quatro motivos), **INV-19** (`parent_id IS NULL ⇔ code = 'ROOT'`, agora invariante **de banco**), **M-31** (migration nova em `document/dbupdate`, nome/versão `[A CONFIRMAR]`), **IT-45/IT-46/IT-47**, IT-40 sem condicionalidade, **G-01** ampliado como dupla defesa e dívida 12.

   **A alternativa (b), gate de estado, está descartada como mitigação — não como complemento.** Ela deixa de ser o mecanismo que fecha C-4, e o que ela de fato fixava (a exclusividade de `parent_id IS NULL`) passa a ser garantido em banco. A checagem permanece dentro de `G-01` por outro motivo — **detectar** estado já violado e nomear a empresa — e é isso que a dívida 12 registra; ela não é mais a mitigação de C-4.

   **O ADR precisa ser corrigido** (ver item 11): a alternativa que ele cita como garantia é tecnicamente falsa. A SPEC **não** reescreve o ADR; registra a pendência.
8. **C-5 — atributo de não-compartilhável: coluna ou predicado derivado (decisão pendente, ver dívida 10 e M-12).** O `SECURITY-REVIEW-022` verificou que a coluna **não existe** no schema e **não** estava no mapa de mudança da revisão 1, embora RF-05 e INV-04 dependam dela. A SPEC agora declara as duas formas possíveis e a exigência de que **uma** seja decidida antes da implementação; a dívida 10 registra por que adiar a decisão é o pior caminho.
9. **C-2 / C-6 — dois `[A CONFIRMAR]` de materialização, ambos no `PLAN.md`.** (i) Onde a exceção de prontidão por sujeito mora, e qual é o nome/tipo do reader novo — mas com o **contrato** já fechado nesta SPEC (um único ponto, nome e tipo que declarem semântica por sujeito, e a porta de prontidão do tenant intocada); (ii) qual componente materializa o envelope do 503 e se o campo de código exige extensão do contrato de erro, já que o registro de erro atual transporta apenas status.
10. **Ambiente alvo de estágio de permissão (item 2 do `SECURITY-REVIEW-022` §12; rev. 4 fecha R-5 do addendum).** O parecer assumiu que o ambiente alvo pode estar em estágio que concede as permissões de escrita de pasta a `COMPANY_MEMBER`. Se for o caso, VETO-1 e VETO-2 são alcançáveis por qualquer membro puro e a correção é **obrigatória**; se o alvo for o estágio restrito, os dois caminhos ficam inalcançáveis por membro puro **e a correção continua obrigatória**, porque o estágio mais permissivo já existe como propriedade do código e voltaria a expor o vetor na primeira vez que alguém ligasse o estágio. Confirmar o estágio do ambiente alvo no `PLAN.md`; a resposta **não** muda a arquitetura da correção, só a urgência. **O que a rev. 4 fixa, independentemente dessa confirmação:** **IT-33 e IT-34 têm de rodar explicitamente com `ATLAS_ACL_L1_STAGE=B`**, o estágio em que `FOLDER_WRITE`/`FOLDER_MOVE` chegam a `COMPANY_MEMBER`. A razão de explicitar o estágio não é provar *reachability* — que o código já prova — e sim provar que o veto **não depende** dele, que é o que UT-11 afirma e o que uma IT de ponta a ponta rodada em estágio implícito não demonstraria.

11. **🔴 PRÉ-REQUISITO DE IMPLEMENTAÇÃO — correção do `ADR-022` em dois pontos.** O ADR **não** foi reescrito nesta revisão; o que cabe à SPEC é registrar a pendência. São dois pontos, ambos a fechar pelo **arquiteto**, e o segundo não pode ser implementado antes do primeiro:
    1. **A garantia citada como dada é tecnicamente falsa.** A alternativa **P-3** do ADR afirma que `parent_id = NULL` é exclusivo da raiz "por `chk_root_parent`". Não é: a forma vigente da restrição — `CHECK ((code = 'ROOT' AND parent_id IS NULL) OR (code = 'CUSTOM'))` — satisfaz a segunda disjunta independentemente de `parent_id`, e portanto admite `CUSTOM` com pai nulo. A correção tem de dizer a verdade sobre o estado do schema, e não apenas trocar a redação.
    2. **Com a decisão Q-8, essa garantia volta a ser verdadeira — por migration, e não por restrição já existente.** A redação corrigida precisa atribuir a garantia ao **endurecimento por RF-13/M-31**, e não a `chk_root_parent` como se ela sempre a tivesse fornecido. A diferença é de grau e não de forma, e a redação errada produz o efeito oposto ao desejado: induz o leitor a concluir que a invariante já é respeitada e a **pular RF-13**.

    **Por que isso é pré-requisito, e não melhoria de documentação.** RF-13 existe para fechar C-4, e C-4 nasceu precisamente porque a SPEC rev. 1 aceitou a frase do ADR como premissa (§0.3). Se o ADR continuar afirmando a garantia, o próximo leitor enfrenta exatamente a mesma armadilha que a revisão 1 enfrentou, e o desfecho mais provável é alguém concluir que a invariante já é respeitada e dispensar a migration. Registrado também em §0.3: **nenhuma invariante desta SPEC pode ser justificada por uma frase do ADR** — quando a invariante for sustentada por restrição de banco, a SPEC cita a **forma** da restrição e a **migration** que a estabelece.

12. **[A CONFIRMAR] Ponto de entrada do veto de VETO-1 (rev. 4, fecha a ressalva R-3 do addendum).** O `PLAN.md` tem de escolher **uma** das duas formas, e declarar a escolha antes de implementar M-26/M-27:
    - **Forma 1 — guard no reader:** a recusa mora em `document/impl` · `DocumentNodeInheritanceReader.setInheritPermissions` (a última escrita efetiva). **Recomendada** pelo parecer, por ser o único ponto que sobrevive a um caminho de escrita novo. Não exige porta nova; M-32 **não** existe.
    - **Forma 2 — porta invertida:** a recusa mora em `access-control/impl` · `NodeGrantServiceImpl.setInheritance` (a decisão), apoiada em porta nova declarada em `access-control/api` e implementada em `document/impl` (M-32). Exige o item condicional M-32.

    **O que já está fechado e não é `[A CONFIRMAR]`:** o veto **não** pode ser implementado em `FolderServiceImpl` (não está no caminho de escrita da herança), a restrição de módulo é `access-control/impl` **não** depende de `document-api`, e o veto de **VETO-2 permanece** em `FolderServiceImpl` (B-2 fechado sem ressalva). **O que a escolha tem de resolver:** nome, assinatura e pacote; e, na forma 2, o nome e o contrato da porta. Enquanto não for escolhida, M-26 e M-27 estão especificados por **efeito** (nenhum caminho de escrita de herança consegue levar a área pessoal a `inherit_permissions = TRUE`), que é o que a IT-48 testa.

### 9.1 Status do parecer do `security-engineer` (SECURITY-REVIEW-022)

**Veredito registrado: 🔴 BLOQUEADO — pela COBERTURA, não pela DECISÃO.** Esta distinção é normativa e precisa sobreviver a quem ler esta SPEC depois, porque a leitura errada levaria a reverter uma decisão de produto que o parecer **aprova**.

| Elemento | Veredito do parecer | Encaminhamento nesta SPEC |
|---|---|---|
| **Decisão de projeto Q-1=(a)** — exceção de readiness por owner | **Defensável.** "Não concede acesso, não amplia a superfície de leitura do solicitante além da própria área, não toca o gate de CI que é o alarme real, e tem rollback nomeado." Isolada, seria aprovada | **Mantida.** A propriedade enfraquecida está escrita de forma normativa em §0.2, e o Degrau 3 de rollback permanece a primeira resposta a qualquer suspeita de vazamento de readiness |
| **R-1** (risco da exceção) | **Não é bloqueador.** Aceitável **com registro normativo** | Registrado em §0.2 e em R-1 (§10.1); IT-10/IT-11 seguem bloqueantes de release |
| **Recomendação do arquiteto** (não criar exceção) | **Rejeitada por decisão do usuário** — registrada como decisão de produto com risco aceito | Mantida, com mitigação C-1/C-2/C-3 e rollback nomeado. **Não** deve ser re-sugerida como se fosse pendência aberta |
| **B-1** (`PUT /inheritance` abre a área) | 🔴 **Bloqueador** (parecer original) | **Corrigido** na rev. 2: RF-12 VETO-1, INV-17, M-26/M-27/M-29, IT-33, IT-44, G-06. **Rev. 4:** o addendum confirmou o fechamento **pelo contrato** e apontou **ressalva de ponto de entrada** (R-3) — corrigida em RF-12, M-26, M-27, UT-10 e provada por **IT-48** |
| **B-2** (`move` da área destrói isolamento e acesso do dono) | 🔴 **Bloqueador** (parecer original) | **Corrigido** na rev. 2: RF-12 VETO-2, INV-18, M-26/M-28/M-29, IT-34, IT-35, G-06. **Rev. 4:** o addendum confirmou **fechado sem ressalva** (o veto antes de `resetSubtreeGrants` é estrangulamento completo). Não tocado |
| **C-1** (cláusula mais fraca que a da raiz) | Condição de liberação | **Resolvida** em RF-08 + INV-03: a exceção passa a exigir `MANAGE` nominal do solicitante corrente, `ACTIVE`, mesma empresa. Provada por IT-37 |
| **C-2** (duplicação + quebra do contrato da porta) | Condição de liberação | **Resolvida** em RF-08 + M-05/M-06: um único ponto, reader novo com nome e tipo próprios, e a porta de prontidão do tenant **intocada**. Provado por IT-43 |
| **C-3** (as outras checagens não declaradas) | Condição de liberação | **Resolvida** em RF-08 (tabela das três checagens) + INV-03b: raiz-existe e raiz-fechada **duras**; só a checagem de `MANAGE` relaxada. Provado por IT-39 |
| **C-4** (segunda raiz representável) | Condição de liberação; **decisão de schema** | **FECHADO na rev. 3 pela decisão Q-8=(a)** — endurecer o CHECK por migration. Ver RF-13, INV-19, M-31, IT-45/IT-46/IT-47, §9 item 7. A alternativa (b), gate de estado, foi **descartada como mitigação**; permanece no gate como dupla defesa (dívida 12). Pendência que sobra: correção do `ADR-022` (§9 item 11) |
| **C-5** (`shareable` não existe no schema) | Condição de liberação | **Resolvida como declaração, não como decisão**: M-12 passa a declarar as duas formas (coluna com CHECK, ou predicado derivado) e a exigir que uma seja decidida antes da implementação; dívida 10 registra por que adiar é o pior caminho. Ver §9 item 8 |
| **C-6** (503 concatena motivo interno no corpo) | Condição, baixa severidade | **Resolvida** em RF-09, §4.2 e M-19: corpo com código por campo e **sem** motivo interno; motivo no log com request id e `company_id`; IT-41 prova o contraste com outro 503 |
| **12 ITs exigidas** (§11 do parecer) | Condição de liberação | **Todas as 12 incorporadas** como IT-33..IT-44 em §6.2.1, com critério de aceite |
| **9 condições objetivas** (§10 do parecer) | Condição de liberação | **9 das 9 endereçadas** a partir da rev. 3: as 8 da rev. 2, mais C-4, fechada pela decisão Q-8=(a) (§9 item 7) |

**Consequência para o próximo leitor (rev. 3):** C-4 **não** é mais bloqueio de schema — foi decidido (Q-8=(a)) e está especificado em RF-13/INV-19/M-31, com a camada de banco de IT-40 deixada de ser condicional. Restam **duas** pendências: **(i)** a correção do `ADR-022` em dois pontos, que é **pré-requisito de implementação** de RF-13 e cabe ao **arquiteto** (§9 item 11); e **(ii)** a decisão de coluna C-5, que bloqueia a implementação de RF-05/INV-04 como escritas (dívida 10). Nenhuma das duas é bloqueante para merge de código; ambas são bloqueantes para entrega em produção.

---

## 10. Riscos e plano de rollback

### 10.1 Riscos desta implementação

**Rev. 4: 17 riscos (R-1..R-17).** R-17 é novo e é a materialização de R-12 no caso concreto que a revisão 3 nomeou errado.

> **Aviso de numeração, para evitar leitura cruzada:** os identificadores `R-1..R-5` desta tabela são **riscos de implementação** e pertencem a esta SPEC. Os identificadores `R-1..R-5` do **addendum** e do parecer original são **ressalvas de parecer**. Onde este documento cita uma ressalva de parecer, ela vem escrita por extenso ("ressalva R-3 do addendum", "R-2 do addendum") ou dentro de §0.4, que é a seção de mapeamento. As duas numerações não são o mesmo espaço e não devem ser lidas como tal.

| # | Risco | Prob. | Impacto | Mitigação | Falha detectada por |
|---|-------|-------|---------|-----------|--------------------|
| R-1 | A exceção de readiness (Q-1=(a)) vaza para **admin** ou não-dono, afrouxando `admin ativo ⇒ raiz utilizável` | **Média** — é a decisão de maior risco do ADR. **Aceitável com registro normativo** (`SECURITY-REVIEW-022` §4: não concede acesso, não amplia superfície além da área própria, não toca o gate de CI, tem rollback nomeado) | **Alto** — a rede de segurança do P0 abre para um tenant quebrado | Regra escrita por **grant nominal do solicitante corrente** (C-1), nunca por "existe pasta pessoal no tenant"; propriedade enfraquecida escrita em §0.2; IT-10 e IT-11 negativas e bloqueantes de release; Degrau 3 de rollback nomeado | IT-10, IT-11, IT-19, **IT-37**, **IT-36**, **IT-43** |
| R-2 | `RootAccessStateReaderImpl` passa a aceitar `code = 'CUSTOM'` (o "erro mais caro disponível nesta entrega", C-3) | Baixa | **Crítico** — abre o tenant inteiro para qualquer membro | A exceção é ramo **adicional** sobre a interrogação da raiz, nunca substituição; IT-19 prova que a área pessoal sozinha **não** satisfaz o reader | IT-19, G-01 |
| R-3 | `shareable = false` aplicado só em `replaceAll` e o caminho `EVERYONE` escapa | **Baixa, não Média** — o parecer rebaixou: o guard de escrita exige `MANAGE` efetivo **antes** de `replaceAll`, e o admin não tem, porque a cadeia fecha no nó. No estado atual, o caminho `EVERYONE` não chega à escrita de grant | A regra por **tipo de sujeito** (sujeito ≠ dono ⇒ recusa) continua sendo desejável como defesa em profundidade — mas a gravidade "vazamento de toda a área pessoal" **não** se sustenta no código atual, e a SPEC deixa de apresentá-la | IT-13, IT-44 |
| R-4 | A recusa de shareability grava auditoria com combinação recusada pelo CHECK `chk_acl_audit_event_subject_action` | Média | **403 mascarado por 500** — falha silenciosa de requisito | Combinação de `event_action`/`subject_type` validada contra o CHECK na SPEC de M-17 | IT-13 |
| R-5 | Gate verde-falso se só o gate pós-truncate for escrito | **Alta** se G-03 for omitido | Migration sem backfill passa em CI | G-03 obrigatório, classe separada, sem `@BeforeEach` troncante — mesmo precedente de `TenantRootConvergenceMigrationIT` | G-03 |
| R-6 | A raiz reaparece na UI por um caminho novo (relatório, busca, export) que não passe pelo `ProjectionStep` | Média | O defeito original volta em lugar não testado | Regra: toda listagem de pasta passa por `scanProjected`; detector G-04 sobre F2/F3 | G-04 + review |
| R-7 | `name` derivado colide com o slug de outro usuário, ou viola 2..120 | Média (C-8) | 2º usuário falha na criação — o defeito que Q-2 existe para evitar | Sufixo desambiguador determinístico + normalização/truncamento explícitos | IT-04, IT-16, UT-06 |
| R-8 | Documento "sobe e some" na área pessoal por suposição errada sobre herança (C-10) | Média | Alarme falso com causa errada, que pode levar a "corrigir" a ACL à toa | `autoGrantCreator` dá grant **direto**, então `inherited = false` e o `DRAFT` **aparece**; registrado explicitamente para o revisor não ler como bug | IT-08, IT-13 |
| R-9 | A tela de 503 não entra e o usuário perde a pista visual do tenant quebrado | Média (era o item 4 de §5.2 do ADR) | Erro não acionável pelo usuário | RF-09 é obrigatório nesta entrega, não dívida; envelope estruturado por campo | UT-09, IT-18 |
| R-10 | Estouro de orçamento de projeção com 1 candidato a mais (a raiz sempre morre depois da ACL) | Baixa agora | Projeção fecha sem página | Ordem total `(depth, name, id)` **preservada**; o custo é 1/1.000, e a falha continua fail-closed | IT-20 |
| **R-11** | **Falsa sensação de cobertura de segurança: a suíte da revisão 1 daria verde sobre INV-02 quebrado** (achado de processo, `SECURITY-REVIEW-022` §12) | **Alta** — não é hipótese, é o que aconteceria | **Alto** — entrega aprovada com promessa de isolamento que o dono pode desativar com dois `PUT`/`POST` | **As ITs da revisão 1 medem o estado errado.** IT-05/IT-06 verificam *leitura por terceiro no estado provisionado*; o bypass de VETO-1/VETO-2 produz o estado degradado **antes** de elas medirem qualquer coisa, e a área de terceiro só passa a vazar **depois** da mutação. Nenhuma IT da revisão 1 detects B-1/B-2, e a suíte **passa** sem elas | **IT-33, IT-34, IT-35, IT-42** + advertência de gate em §6.3 |
| **R-12** | O veto é escrito **num só caminho** e um caminho novo de escrita o contorna (o que RF-04 já-chamava de risco de "caminho novo que não passa pelo `ProjectionStep`", agora no veto) | Média | INV-17/INV-18 caem por rota não testada, sem sinal | Ponto de entrada único no serviço + detector G-06 + code review obrigatória; a exclusão explícita do caminho de provisionamento evita o contra-efeito de bloquear o onboarding | G-06, IT-33, IT-34 |
| **R-13** | O veto ser implementado como endurecimento de `setInheritance`/`doMove` em vez de negação nomeada, e depois "rearranjado" em outra entrega | Média — é a leitura mais provável de um ticket curto | A garantia volta a depender de guarda, que cede quando o guard muda | Negação explícita, simétrica a `ROOT_IMMUTABLE`, com UT-10/UT-11 que provam que o resultado **não** muda com estágio de permissão nem com `@HasPermission` | UT-10, UT-11 |
| **R-14** | Veto excessivo: implementar VETO-2 de forma que também bloqueie `move` de subpasta interna, ou o caminho de provisionamento | Média (é o erro natural de "seguro por padrão") | Perda do fluxo normal de organização; ou **onboarding quebrado** (INV-01 violado em produção) | VETO-3 escrito como requisito positivo com IT própria (IT-35), e exclusão do caminho de provisionamento escrita **no RF-12** e não deixada à interpretação | IT-35, IT-04, IT-25 |
| **R-15** | C-4: "segunda raiz" representável, invisível a filtro, reader e G-01 | Baixa de probabilidade, **Alta** de impacto silencioso | Âncora estrutural paralela; promessa de unicidade de estrutura que o banco não sustenta | **Fechado na rev. 3 por RF-13**: CHECK endurecido em migration nova, com detecção prévia que **falha alto nomeando a empresa** e sem convergir dado. IT-45/IT-46/IT-47 passam a ser **obrigatórias**, a camada de banco de IT-40 deixa de ser condicional, e G-01 mantém a checagem como dupla defesa | IT-40, **IT-45, IT-46, IT-47**, G-01 |
| **R-16** | A migration de RF-13 endurecer a restrição **além do decidido** e passar a rejeitar a própria raiz (`code = 'ROOT'`, `parent_id IS NULL`), derrubando a criação de tenant | **Baixa de probabilidade, impacto total** — o pior resultado possível desta mudança | Tenant inteiro não provisiona; a correção de C-4 passa a causar o incidente que INV-15 existe para evitar | A IT-46 fixa explicitamente que a raiz **continua válida** e que a criação de tenant pela aplicação segue funcionando; a redação exata do CHECK é `[A CONFIRMAR]` no `PLAN.md` e o critério é o efeito (INV-19), não a forma | **IT-46**, IT-25, G-01 |
| **R-17** | **O veto de VETO-1 é posto na camada errada — em `FolderServiceImpl`, que não está no caminho de escrita da herança, ou em advice/controller** (rev. 4; é a forma materializada do risco R-12 desta tabela e da **ressalva R-3 do addendum**) | **Alta** — a revisão 3 nomeava o serviço de pasta, e essa é a leitura mais literal do texto anterior | **Alto** — a SPEC é satisfeita, as ITs de ponta a ponta (IT-33/IT-34) **passam**, e B-1 continua **aberto em produção**: um `PUT` de herança ainda abre a área ao admin | RF-12 reescrito nomeando os **dois** pontos de escrita e a restrição de módulo; M-26/M-27 corrigidos; UT-10 deixa explícito que um teste só de `FolderService` **não** cobre VETO-1; e a prova de residência é a **IT-48**, que chama o serviço/porta **sem `MockMvc`** e lê o estado **fora** do caminho exercitado — a única IT que reprova um veto em advice/controller | **IT-48** (bloqueante de release), IT-33, IT-34 |

### 10.2 Plano de rollback

A migração é **aditiva** (coluna de dono + índice único parcial + backfill), e o filtro de exibição vive em **projeção de service layer**. Isso define quatro degraus de rollback, do mais barato ao mais caro.

**Degrau 1 — desligar a exibição da área pessoal (minutos, sem rollback de schema).**
Remover a entrada de primeiro nível de "Meus Documentos" na UI e o roteamento que leva a ela. As pastas, os documentos e os grants **continuam** no banco, intocados, e os ITs de projeção continuam verdes. Nenhum dado é perdido; a área pessoal volta a ser apenas "a pasta do dono que ninguém mostra". **Este é o rollback padrão para defeito de UX** e é o que cobre R-9, R-6 e R-7.

**Degrau 2 — desligar a provisão (minutos, sem rollback de schema).**
Destravar o consumidor novo: a pasta pessoal deixa de ser criada, a membership segue `ACTIVE` sem área pessoal, e o gate G-01 passa a **falhar nomeando** os tenants afetados — o que é exatamente o sinal que se quer durante o incidente. Nenhum purge: as áreas pessoais já criadas permanecem. **Atenção:** com a provisão desligada, INV-01 é violado por construção, e o gate é o detector — ele **tem de continuar rodando** durante e depois do rollback, ou o estado fica silenciosamente errado.

**Degrau 3 — reverter a exceção de readiness (minutos).**
Reverter o ramo de owner em `requireReadableRoot` e no reader, voltando ao comportamento único de interrogação da raiz. Custo: membros `ACTIVE` de tenant sem admin ativo voltam a receber 503 — que é o comportamento **anterior** e **seguro**. Este degrau é o rollback de R-1 e **deve ser o primeiro a ser executado** se houver qualquer dúvida sobre vazamento de readiness: reverter custa um 503 para um grupo pequeno, deixar vaza custa um tenant aberto.

**Degrau 4 — reverter a migration (horas, com perda de dados).**
Reverter a migration de `document/dbupdate` **remove a coluna de dono e o índice**. Isto **destrói a informação de propriedade**: pastas pessoais perdem a identidade de dono e voltam a ser pastas corporativas comuns sob a raiz — o que significa que o rótulo fixo e o isolamento por `inherit = FALSE` deixam de ser garantidos, e o `shareable = false` volta a valer por linha, sem dono identificável. **Este degrau só é aceitável se o índice de satisfy de dados der uma janela de perda compatível**; caso contrário, o caminho correto é restaurar de dump e reprocessar por `processed_event`. Ordem de decisão: **Degraus 1 → 2 → 3 primeiro; o Degrau 4 é último recurso e exige plano de restauração escrito antes de ser tentado.**

**Reversão de M-31 — independente do Degrau 4, e SEM PERDA (rev. 4).** O Degrau 4 acima desfaz a migration **de dados** (coluna de dono + índice + backfill), e é por isso que ele fala em perda. A reversão do **endurecimento do CHECK** que M-31 faz é outra operação, com natureza oposta, e a revisão 3 a deixava sem nome em nenhum degrau — o que é um problema operacional, porque R-16 é o risco de **maior impacto** desta revisão (uma restrição que rejeite a própria raiz) e o operador precisa saber desfazê-la sem passar por um caminho que destrói dado.

**Por que é reversão sem perda:** endurecer um CHECK altera **o que o banco admite**, não **o que o banco contém**. Ele não reescreve linha alguma, não converte valor algum e não toca `parent_id`, `path` nem `depth`. Consequentemente, desfazê-lo devolve o schema à forma anterior **sem** mover dado, e sem perda de informação de usuário. E, como a migration que endurece **primeiro detecta e aborta se já houver linha violadora**, a base que chegou ao estado endurecido **não tem** linha violadora — o que faz da reversão uma operação limpa, e não uma reversão que precise devolver o banco a um estado que nunca existiu. Se houvesse linha violadora, a reversão seria o **único** caminho que permitiria que ela persistisse, e é exatamente por isso que a migration falha alto em vez de convergir (ver RF-13).

**Procedimento, em prosa (o `PLAN.md` fixa versão, ordem e nome exatos; esta SPEC não escreve migration):** identificar a versão exata da migration de M-31; rodar a detecção de linha violadora **antes** de qualquer ação, e, se ela acusar algo, parar e tratar como **incidente de dado** — não como rollback de schema, porque a linha violadora precisa de decisão de produto (as três alternativas de reparo de RF-13) e nenhuma delas é mecânica; em base sem violação, aplicar a nova migration que restaure a forma anterior de `chk_root_parent`, que é uma operação de schema e **não** de dado; confirmar, com o mesmo critério de IT-46, que a raiz do tenant continua válida depois da reversão — a reversão não pode reintroduzir C-4, e reintroduzi-lo é o risco que se estaria trocando; registrar o rollback no Brain com o motivo, e reavaliar a dívida 12, porque com o CHECK de volta à forma frouxa a checagem de `parent_id IS NULL` em `G-01` deixa de ser dupla defesa e volta a ser a **única** defesa de INV-19. **Este degrau não toca, e não substitui, os Degraus 1 a 4** — eles continuam sendo a ordem de decisão.

**Pós-rollback, obrigatório:** manter `PersonalFolderGateIT` e `PersonalFolderConvergenceMigrationIT` verdes, registrar o incidente no Brain, e **não** remover `displayName`/`parentVisible` do DTO — eles são additive e retrocompatíveis com clientes que não os leem; removê-los é um breaking change desnecessário.

---

## 11. Delta Specs (entrada para o Archive na Fase 5)

Para mesclagem na SPEC do contexto `document` pelo `sdd-compiler` na Fase 5:

- **Seção 1 (requisitos funcionais de pasta):** acrescentar RF-01..RF-13, com destaque para a criação com destino escolhido, a rejeição de `parentId = null` na web, o **veto de escrita sobre a área pessoal** (VETO-1 herança, VETO-2 movimento, VETO-3 subpasta interna) como requisito de **segurança**, não de produto — registrar que os **dois** vetos vivem em **pontos de escrita diferentes**, e que um veto em camada web é proibido —, e o **endurecimento em banco de `chk_root_parent`** como requisito de **integridade estrutural**.
- **Seção de segurança / autorização:** acrescentar a Matriz de autorização (§3, linhas 1–28) e o requisito de **`503 ROOT_REPAIR_REQUIRED` distinguido com envelope estruturado e sem motivo interno no corpo**.
- **Seção de DTO:** `FolderResponseDTO` passa a expor `displayName` e `parentVisible`.
- **Seção de invariantes:** incorporar INV-01..INV-19, com INV-02 (área pessoal inalcançável por não-dono) e INV-17/INV-18 (área pessoal nunca muda de herança, nunca é reparentada) como invariantes de **segurança**, INV-03/INV-03b (exceção de readiness por grant nominal, com as três checagens declaradas) como invariantes de **disponibilidade e sinalização**, e **INV-19** (`parent_id IS NULL ⇔ code = 'ROOT'`) como invariante de **integridade estrutural em banco**.
- **Seção de lições (nova, rev. 2):** incorporar a regra de §0.1 — *quando um atributo booleano é usado como precondição de segurança, ele precisa ser acompanhado de um veto de domínio que torne a transição proibida; o booleano passa a ser consequência, não garantia* — junto com o padrão de nó estrutural (veto de mutação de estado por tipo de nó, nunca por papel/permissão/UI).
- **Seção de migrações:** registrar a coluna de dono, o índice único parcial por dono, o backfill e a convergência; a decisão pendente sobre a forma do atributo de não-compartilhável (coluna com CHECK, ou predicado derivado); e o **endurecimento de `chk_root_parent` por migration nova** (RF-13/M-31), com o passo prévio de detecção que **falha alto nomeando a empresa**, sem convergir. Registrar também a regra dura de que **migration aplicada não se edita** — todo endurecimento de schema é migration nova. Registrar também, na seção de operação, que a **reversão do endurecimento do CHECK é reversão sem perda** (§10.2), distinta do rollback com perda de dado da migration de dono.
- **Seção de débitos:** incorporar as 13 dívidas de §8, com destaque para as de retenção de dado (bloqueante de produção), `shareable = true`, atributo de não-compartilhável como coluna de primeira classe, a proteção de `move` por modelagem em vez de veto, a **redundância do gate de estado para a exclusividade de `parent_id IS NULL`** (dívida 12 — redundante para esse caso, ainda válida para as demais invariantes do gate) e a **representabilidade de pai cross-tenant** (dívida 13 — detectada por gate, não impedida em banco, não bloqueante por parecer).
- **Seção de breaking changes:** registrar que `AclPageProjectionIT` e `FolderControllerIT` BDD-12 passam a falhar **por mudança de expectativa**, que a atualização desses dois testes faz parte do escopo, e que a recusa de `inherit = true` e de `move` sobre a área pessoal é breaking intencional (§7.2 itens 9 e 10).
- **Seção de pendências:** registrar C-4 como **fechado** pela decisão de endurecer o CHECK por migration, e transferir para a pendência viva apenas a **correção do `ADR-022`** (dois pontos, arquiteto, pré-requisito de implementação), a decisão de coluna C-5 e a **escolha do ponto de entrada do veto de VETO-1** (§9 item 12, formas 1 ou 2). Registrar também a lição de §0.3: **nenhuma invariante pode ser justificada por uma frase do ADR** — quando sustentada por restrição de banco, citar a **forma** da restrição e a **migration** que a estabelece.
- **Seção de lições (rev. 4, nova):** incorporar, além da regra de §0.1, duas lições que o addendum estabeleceu e que são transferíveis para fora deste projeto: (a) **o ponto de estrangulamento de uma escrita é a última escrita efetiva, não o serviço que parece dono do agregado** — no caso, a escrita de herança é decidida em um módulo e gravada em outro, e o serviço "de pastas" não está no caminho; (b) **veto de nó estrutural é fail-closed e por tipo de nó, e sua prova de residência é uma IT que chama o serviço sem a camada web**, porque veto em advice/controller passa em toda IT de ponta a ponta. Registrar também a lição de **numeração**: identificadores de risco e de ressalva de parecer coexistem no mesmo texto e precisam ser distinguidos por extenso.

> **ENTREGUE (2026-10-15):** L2/L3 implementados por `acl-member-root-personal` (D3/Q-1..Q-4 conforme decidido). Ver `.spec/archive/20261015-acl-member-root-personal/`.
