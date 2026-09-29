# SECURITY-REVIEW-022 — CONFIRMAÇÃO (revisão 4 da SPEC-022)

**Data**: 2026-09-28 · **Parecerista**: `security-engineer` · **Escopo**: confirmação da
revisão 4 (856 linhas) contra as ressalvas **R-1, R-2, R-3, R-5** e as ITs **IT-48/IT-49/IT-50**
do `SECURITY-REVIEW-022-ADDENDUM-rev3.md`. Escopo estreito: **não** reabre B-1, B-2,
C-1..C-6, C-4, nem as decisões já aprovadas.

**Fontes lidas**: SPEC-022 rev. 4 (RF-08, RF-09, RF-12, RF-13, INV-17/18, M-26/27/28/32,
UT-10/11, §6.2.1, §6.2.3, §6.3, §9 itens 5/10/11/12, §0.2/§0.3/§0.4/§0.4.1, §10.1 R-17,
§10.2) e o código real de escrita de herança. Nenhuma afirmação abaixo depende de leitura de
diff: foi conferida contra o código.

## Veredito

🟢 **APROVADO.**

Nada que eu tenha exigido na rev. 3 está em aberto como falha de segurança. Restam **duas
recomendações textuais não bloqueantes** e **um `[A CONFIRMAR]` de materialização**.

---

## 1. R-3 — FECHADO

A contradição interna está desfeita, e a correção foi no sentido certo: a SPEC não *escolheu* o
ponto de entrada, **nomeou o caminho real e declarou a restrição de módulo que força a escolha**.

- **M-26** (linha 536) aponta `NodeGrantServiceImpl:129` (decisão) e/ou
  `DocumentNodeInheritanceReader:99` (última escrita efetiva), e **proíbe explicitamente**
  `FolderServiceImpl` para VETO-1; VETO-2 permanece em `FolderServiceImpl`, nomeado em M-28 como
  inalterado (linha 538).
- **M-27** (linha 537) diz, em texto, que **não** é implementado em `FolderServiceImpl`, "que não
  está neste caminho". É a negação literal do defeito que eu apontei.
- **UT-10** (linha 568) foi reescrito no mesmo sentido e acrescenta a **declaração explícita de
  cobertura**: um teste que exercite apenas `FolderServiceImpl` "**não cobre VETO-1** e não pode
  ser contabilizado" para VETO-1. Isso é melhor do que eu exigi — transforma a minha ressalva em
  prohibition testável.
- **UT-11** (linha 569) mantém `FolderServiceImpl`, coerente com M-28.
- A **restrição de dependência de módulo está declarada em quatro lugares** — RF-12 (linhas
  283-294, tabela de `pom.xml` e as duas formas), M-26 (texto em negrito), §9 item 12 (linha 763) e
  M-32. Um dev que implemente no lugar errado não pode alegar que a SPEC não o avisou: o nome do
  caminho errado está **proibido nominalmente**, não apenas omitido.

Conferi o código: `NodeGrantServiceImpl.setInheritance` (linha 129) só valida o ramo
`inherit == false` (linhas 135-152) e grava em `inheritanceReader.setInheritPermissions` (linha
153) — a SPEC descreve isso com fidelidade, inclusive a observação de que o `requireManage`
(linha 133) é o único guard e é satisfeito pelo dono. **R-3 fechada.**

## 2. IT-48 — bem especificada; a lista de chamadas cobre os pontos de escrita

Antes de responder, reconferi no código todos os escritores de `folders.inherit_permissions` por
caminho de aplicação. Existem **exatamente dois**, e a IT cobre os dois:

| Escritor | Chamado por | Chamado por IT-48 |
|---|---|---|
| `NodeGrantServiceImpl:153` → reader | `NodePermissionController:96` e `DocumentPermissionController:96` (ambos via `PermissionEndpointSupport:79`) | ✅ (a) |
| `DocumentNodeInheritanceReader:99-111` (última escrita efetiva) | só o item acima | ✅ (c) |
| `FolderRepository:218` (`resetInheritInFolders`, JPQL) | **só** `FolderServiceImpl:506`, dentro de `resetSubtreeGrants`, alcançável **só** por `doMove` | ✅ (b), por eliminação |

Verifiquei os pontos que você levantou:

- **"outra entrada que alcance `NodePermissionController`"** — `PermissionEndpointSupport:76` é
  compartilhado por `NodePermissionController` (FOLDER) e `DocumentPermissionController`
  (DOCUMENT). A entrada DOCUMENT não é bypass de VETO-1: o veto é **por tipo de nó**, e a área
  pessoal é `FOLDER`. Não falta chamada.
- **"escrita direta no reader"** — é exatamente o item (c). Como a SPEC o faz **condicional**,
  ver recomendação N-1 abaixo.
- **Ordem de prova** — (a) vem antes de (c) na lista, e os dois são acionados pela mesma função de
  produção, o que é a redundância correta: cada um pega a classe de bypass do outro.
- **Leitura de estado fora do caminho** — está escrito três vezes (RF-12 linha 334, IT-48 linha 643
  e §6.2.3 linha 649, este último estendido a IT-33/IT-34). É o que impede que um advice que
  responda a recusa sem barrar nada produza verde.
- **Bloqueio de release** — nomeado em três lugares (§6.2.3, §6.3 gate H6, advertência de gate).

**A IT-48 fecha o bypass.** Uma implementação do veto em advice/controller/filtro/interceptor não
é acionada por (a), (b) nem (c) — o serviço prossegue, grava, e a leitura direta no banco falha a
IT.

## 3. Proibição de veto em advice/controller — explícita o bastante

Sim, em quatro lugares, e o terceiro é o que importa:

- RF-12 linha 302: "**Veto em camada web é PROIBIDO, por este RF, para os dois vetos**", nomeando
  advice, controller, filtro de servlet e interceptor, **com o motivo** (produziria o comportamento
  certo pelo HTTP e deixaria a mutação aberta para qualquer outro chamador).
- RF-12 linha 334: entra como **critério de aceite** de RF-12, não como nota de estilo.
- §6.2.3 linha 647: explica que as ITs de ponta a ponta **passariam** com veto na camada errada, e
  que a UT de classe isolada também não pega (classe correta nunca invocada continua verde).
- **G-06** (linha 660) foi ampliado para cobrir **os dois** pontos nomeados em M-26, justamente
  porque "eles não são o mesmo ponto, e um detector ancorado em um só deixa o outro descoberto".

Nenhuma formulação permite ler "a proibição é do RF-12, e o RF-12 é sobre serviço, logo
vale para o advice". O texto é explícito no sentido inverso.

## 4. M-32 condicional — inequívoco

Sim. Quatro Declarações concordantes:

1. M-32 (linha 543) abre com "**rev. 4, CONDICIONAL**" e fecha com "**Se a escolha for a forma 1
   (guard no reader), este item não existe**".
2. M-26: "escolha entre as duas formas: **[A CONFIRMAR]** no `PLAN.md`".
3. M-27: "conforme a forma escolhida em M-26/M-32".
4. §9 item 12: o `PLAN.md` "tem de escolher **uma** das duas formas, e declarar a escolha **antes
   de implementar** M-26/M-27", com as duas formas nomeadas, a recomendação do parecer marcada
   como recomendação (não imposição), e uma separação explícita entre **o que já está fechado e o
   que não é** `[A CONFIRMAR]`.

O ponto que eu mais valorizo, e que a SPEC já diz: "Enquanto não for escolhida, M-26 e M-27
estão especificados por **efeito** (nenhum caminho de escrita de herança consegue levar a área
pessoal a `inherit_permissions = TRUE`), que é o que a IT-48 testa." Isso é o correto — a escolha
não é pré-requisito de *segurança*, é pré-requisito de *materialização*, e a SPEC não finge o
contrário.

## 5. Ressalvas e ITs anteriores

| Item | Status na rev. 4 | Verificação |
|---|---|---|
| **R-1** (caso "rebaixado a `READ`") | ✅ Fechado | IT-37 (linha 618) tem os três casos (a)/(b)/(c), todos ⇒ 503, com a justificativa de que (a) e (b) passam com implementação `!= null` |
| **R-2** (pai cross-tenant) | ✅ Fechado por registro | §0.4.1 (linhas 100-109) distingue órfã-por-deleção (impossível, **`ON DELETE RESTRICT`**, e a SPEC diz explicitamente que quem impede é a FK, não o CHECK — o ponto que eu pedi) de pai-alienígena (representável, **não** impedido); dívida 13; IT-49 no G-01 |
| **R-3** | ✅ Fechado | Seção 1 acima |
| **R-4** (C-5) | ⬜ Permanece **aberto por decisão declarada** | §9 item 8, dívida 10. Não é falha de segurança e eu **não** reabro. Fica como está |
| **R-5** (estágio) | ✅ Fechado | IT-33 e IT-34 (linhas 614-615) exigem `ATLAS_ACL_L1_STAGE=B` explicitamente, com o motivo (provar que o veto **não depende** do estágio) e o registro de que o estado é lido fora do caminho HTTP |
| **IT-48** | ✅ Incorporada e bloqueante de release | Seção 2 |
| **IT-49** | ✅ No G-01 | Contagem exata, nomeando empresa do nó e do pai; e a IT **diz** que detecta e não impede — exatamente o registro honesto que exigi |
| **IT-50** | ✅ No G-01, com a advertência de gate | "**Gate ≠ prova de banco**" e "a prova de que a garantia é de banco é IT-45" — evita a confusão que R-11 do addendum registrou |
| Observação menor (rollback M-31) | ✅ Fechado | §10.2 linha 833, com o argumento de por que é **sem perda** (endurecer CHECK altera o que o banco admite, não o que contém) e o pós-rollback obrigatório |

**Nenhuma IT adicional obrigatória.** As duas recomendações abaixo são textuais.

### Recomendações não bloqueantes

**N-1 — IT-48(c) condicional demais; tornar fail-closed.**
O item (c) está especificado "incluída **se e somente se** essa for a forma escolhida em M-26/M-32".
Tentei construir um bypass vivo a partir dessa condicionalidade e **não consegui**: se a forma
declarada for a 1 (reader) e o veto for implementado no serviço, o item (a) pega; se o inverso, o
(c) pega. Além disso, a forma 2 é **não implementável sem a porta M-32** — `access-control/impl` não
depende de `document-api`, então não há como o serviço saber se o alvo é a área pessoal sem a porta
nova. A condicionalidade, portanto, não abre bypass hoje.
Ainda assim, sugiro trocar por: *"incluída se a forma escolhida gravar no reader **ou** se a escolha
não tiver sido declarada — na dúvida, o teste roda"*. O custo é uma IT; o benefício é que a
própria regra de fail-closed que RF-12 impõe ao veto de produção (linha 333) seja imposta também
ao teste que o prova.

**N-2 — IT-48(b) não repete `inherit_permissions = FALSE`.**
O critério de (b) lista `parent_id`/`path`/`depth` inalterados e `MANAGE` do dono presente, mas não
o `inherit_permissions`. Isso é **suficiente** — a asserção do `MANAGE` prova que
`resetSubtreeGrants` não rodou, e `resetInheritInFolders` está no mesmo método (linha 506) —, e o
critério de aceite de RF-12 (linha 329) e IT-34 já afirmam `FALSE`. Ainda assim, acrescentar a
asserção a (b) deixa a IT-48 autossuficiente e alinhada a IT-34, sem depender de leitura cruzada.

### `[A CONFIRMAR]`

**`[A CONFIRMAR]` — módulo e harness de IT-48.** A SPEC diz "sem `MockMvc` e sem camada web" e não
nomeia onde a classe vive. Ela precisa de contexto Spring completo, porque invoca beans de
`access-control/impl` **e** de `document/impl` contra banco real — ou seja, `bootstrap/src/test` ou
`integration-test/`, e **não** pode ser um `standaloneSetup` de MockMvc (aí um `@ControllerAdvice`
volta a ser acionado e a IT perde o poder de reprovar). Não é exigido pela rev. 4 — é materialização
do `PLAN.md` — mas registro porque é a condição que faz a IT funcionar.

---

## 6. Veredito final

🟢 **APROVADO.** A revisão 4 fecha R-1, R-2, R-3, R-5 e incorpora IT-48/IT-49/IT-50 conforme
exigi. Nenhuma falha de segurança em aberto. R-4 permanece aberto **por decisão declarada e
corretamente rotulada**, e é decisão de schema, não de segurança — fecha no `PLAN.md` antes de
RF-05/INV-04, como eu já disse.

Bloqueio de produção que permanece e não é de segurança: **dono de produto nomeado para Q-5**
(§9 item 5), mais os dois pré-requisitos de material já registrados — ADR-022 (item 11) e a escolha da
forma em §9 item 12.

