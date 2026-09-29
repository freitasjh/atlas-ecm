# PLAN-022 — Ocultar a raiz física e introduzir "Meus Documentos"

**Data**: 2026-09-28 · **Revisão**: 1 · **Status**: pronto para TASKS · **Batch**: planejamento (nenhum código, migration ou teste escrito aqui)
**Fonte da verdade**: `SPEC-022-ocultar-raiz-e-meus-documentos.md` **revisão 4** (856 linhas) · `ADR-022-ocultar-raiz-e-meus-documentos.md` **revisão 2** (1203 linhas) · `SECURITY-REVIEW-022-ADDENDUM-rev3.md` · `SECURITY-REVIEW-022-CONFIRMATION-rev4.md` (**veredito final 🟢 aprovado**).
**Escopo**: bounded context `document` + `access-control` + `identity` (backend) e `frontend` (M-25).

**Natureza deste documento.** Sequência de implementação, dependências entre lotes, ordem de escrita dos
testes, rastreabilidade, harness e rollback. **Zero código, zero migration escrita, zero teste escrito.**
Onde o nome de um artefato de código ainda não existe, o texto diz `[A CONFIRMAR]` em vez de inventar.

## 0. Decisões fechadas, e o que este PLAN deliberadamente **não** reabre

| Decisão | Estado | Efeito neste PLAN |
|---|---|---|
| Q-1 = **(a)** exceção de readiness por owner | FECHADA (produto, com risco aceito) | Implementada em L5, testada por IT-09/10/11/12/36/37/38/39/43. A recomendação do arquiteto **não** é re-sugerida (ADR §9.1). |
| Q-2 = (i) `name` físico derivado | FECHADA | L3 (regra de derivação + IT-16) |
| Q-3 = `displayName` + `parentVisible` | FECHADA | L6 |
| Q-4 = `shareable = false` **permanente** | FECHADA | Com D-B, o atributo deixa de existir como coluna e passa a ser predicado derivado |
| Q-5 = área pessoal **sobrevive** a `REMOVED` | FECHADA tecnicamente | L3 testa a sobrevivência; falta dono de produto (§8) |
| Q-6 = tela de 503 distinguida **entra** | FECHADA | L5 (backend) + L8 (tela; ver achado de materialização em L8) |
| Q-7 = (B) **veto no serviço** | FECHADA | L4 |
| Q-8 = (a) **endurecer o CHECK por migration** | FECHADA | L2 (D-C) |
| D6 = "Meus Documentos" visível **só ao dono** | REAFIRMADO | L4 é onde isso vira negação de domínio |
| C-4 = segunda raiz | FECHADA por RF-13 | L2 |
| B-1 / B-2 | FECHADOS (B-2 sem ressalva) | L4 (VETO-1 forma 1, VETO-2 em `FolderServiceImpl`) |
| IT-48 obrigatória e bloqueante de release | FECHADA | L4, com módulo decidido em D-D |

---

## 1. Decisões de arquitetura fechadas neste PLAN

### D-A — Ponto de entrada do VETO-1: **FORMA 1 (guard no reader)**

**Decisão.** O veto de VETO-1 mora em `document/impl` · `DocumentNodeInheritanceReader.setInheritPermissions`
(`DocumentNodeInheritanceReader:99`), a **última escrita efetiva** de `folders.inherit_permissions` por
caminho de aplicação. Não em `NodeGrantServiceImpl.setInheritance` (`NodeGrantServiceImpl:129`, a decisão),
e **jamais** em `FolderServiceImpl`.

**Justificativa (trêsgrounds, todos verificáveis).**

1. **Superfície.** A forma 1 acrescenta **um** guard em **um** ponto. A forma 2 acrescenta **dois**
   artefatos — o guard *e* a porta invertida de M-32, declarada em `access-control/api` e implementada em
   `document/impl` — e uma fronteira nova entre módulos que hoje não existe. Em um lote cuja premissa é
   "três vetos de escrita, três ITs de escrita e uma IT de residência", menos peça é melhor.
2. **Nenhuma dependência nova.** A restrição de módulo verificada nos `pom.xml` é dura: `access-control/impl`
   declara `commons-api`, `commons-impl`, `access-control-api`, `identity-api`, `organization-api`,
   `company-api` — **não** tem `document-api`. A forma 1 não exige cruzar essa fronteira, porque o reader já
   vive no lado que enxerga os dois contextos. A forma 2 criaria o primeiro consumidor de domínio de pasta
   dentro de `access-control/impl`.
3. **É a recomendação do parecer, e o parecer está certo por um motivo que o próprio addendum nomeou:**
   o ponto de estrangulamento de uma escrita é a **última escrita efetiva**, não o serviço que parece dono
   do agregado. O reader é o único ponto que sobrevive a um chamador novo, inclusive de script, sem depender
   de que quem decide acima lembre de consultar o guard.

**Consequências obrigatórias, todas registradas.**

| Consequência | Efeito |
|---|---|
| **M-32** | **INAPLICÁVEL.** A porta invertida não existe. A SPEC já previa: *"se a escolha for a forma 1 (guard no reader), este item não existe"*. Não há item condicional a implementar, revisar ou testar. |
| **IT-48(c)** | **Deixa de ser condicional e passa a rodar sempre.** É a chamada direta a `NodeInheritanceReader.setInheritPermissions` — exatamente o ponto escolhido. Além disso, adota-se a recomendação **N-1** do `SECURITY-REVIEW-022-CONFIRMATION-rev4.md`: na dúvida, o teste roda. |
| **UT-10** | Alvo = o reader. A proibição que a SPEC já escreve fica valendo: um teste que exercite apenas `FolderServiceImpl` **não** cobre VETO-1 e não pode ser contabilizado. |
| **G-06** | Ancorado em **dois** pontos concretos: o reader (herança) e `FolderServiceImpl` (movimento). Com a forma 1, o detector de VETO-1 passa a ser verificável por leitura direta: existe **um** escritor de `folders.inherit_permissions` por caminho de aplicação, e ele é o reader. A classe de defeito "todo chamador precisa lembrar de consultar o guard" **deixa de existir** para VETO-1 — o que não é verdade para as recusas de RF-07, que ficam dependentes de o `replaceAll` consultar o predicado derivado (ver L4 e risco R-12). |
| **Proibições nominais, mantidas** | `FolderServiceImpl` é **nominalmente proibido** como ponto do VETO-1 (M-26/M-27): ele não participa do caminho de escrita da herança, e um veto ali satisfaz a leitura da SPEC e deixa B-1 aberto. E **veto em advice, controller, filtro de servlet ou interceptor é proibido** (RF-12) — arazão de a IT-48 existir. |
| **N-2** | A IT-48(b) passa a repetir a asserção `inherit_permissions = FALSE`, para ficar autossuficiente e alinhada à IT-34, sem depender de leitura cruzada. |

### D-B — C-5: atributo de não-compartilhável = **PREDICADO DERIVADO**, sem coluna nova

**Decisão.** O atributo de não-compartilhável é o predicado derivado `owner_company_user_id IS NOT NULL`.
**Não há coluna `shareable`.** RF-04/INV-04 passam a ser expressos por esse predicado, e
`shareable` é registrado como **dívida viva**.

**Justificativa.** É o mesmo argumento que geralizou a rejeição da coluna `visibility` no ADR §3.1 e §4.1/R-2:
*estado que ninguém consulta diverge*. A coluna `shareable` teria exatamente um valor no mundo (`FALSE`, e só
na área pessoal) e seria uma **segunda fonte de verdade** para um fato que a coluna de dono já expressa — e as
duas divergem no primeiro `UPDATE` manual, no primeiro seed novo e no primeiro restore de dump. Com predicado
derivado, "não compartilhável" é **tautologia**, não convenção, e o vetor que a ADR descreve como dívida 10
(`UPDATE` de coluna levando o atributo a `true` sem que nenhuma IT de grant acuse) **não existe**. O ADR já
registrou que `owner IS NOT NULL` discrimina, e que `code = 'PERSONAL'` seriaRejected por quebrar
`chk_root_parent` sem ganho.

**Consequências obrigatórias.**

| Consequência | Efeito |
|---|---|
| **M-12** | Reescrito: a migration de pasta pessoal passa a conter **apenas** a coluna de dono (FK para `company_user.id`) e o índice único parcial `UNIQUE (company_id, owner_company_user_id) WHERE owner_company_user_id IS NOT NULL`. **A disjunção de dono que o `SECURITY-REVIEW-022` sugeriu (`owner IS NOT NULL ⇒ shareable = FALSE`) desaparece** — não há coluna para amarrar. |
| **G-01 e IT-42 reescritos** | Ambos citavam coluna que talvez não exista. Passam a afirmar o **predicado derivado**: para toda linha com `owner_company_user_id IS NOT NULL` (a) nenhum `node_grant` existe cujo sujeito não seja o dono, e (b) a recusa é o que a regra de escrita produz. A afirmação deixa de ser "a coluna vale `FALSE`" e passa a ser "**a única** escrita de grant possível na área pessoal é a do dono, e o caminho de escrita recusa todas as outras". Isso é **mais forte** que verificar uma coluna, e é verificável por query. |
| **RF-05** | O critério "`shareable = FALSE`" é reescrito como "atributo de não-compartilhável efetivo = derivado de `owner_company_user_id IS NOT NULL`, sem coluna". |
| **INV-04** | Reescrito: "nenhum caminho de escrita de grant leva a área pessoal a ser compartilhável, porque a recusa é por **tipo de sujeito** sobre o predicado derivado, e não por valor de coluna". |
| **G-05** | Continua obrigatório, mas passa a pinar **uma** coluna nova (a de dono) em vez de duas. |
| **Dívida 10** | Muda de "atributo como coluna de primeira classe" para "**`shareable` é dívida viva**: o valor editável `shareable = true` exigirá mecânica de não-compartilhável que **não existe** e que a derivada não fornece". O encerramento continua sendo o mesmo: `NodePermissionResolver` só faz `max()` e não há grant negativo. |
| **Mapa de mudança** | `folders.shareable` **sai** do mapa por never-written e `shareable` como termo de coluna **sai** do texto de implementação. Nenhuma entidade, migration ou índice passa a carregar o atributo. |

### D-C — Migration de RF-13: destino, forma e comportamento

**Decisão.** RF-13/INV-19 é entregue por **migration nova** no `dbupdate` do contexto `document`
(`backend/document/dbupdate/src/main/resources/db/migration/document/`), no padrão `V{YYYYMMDD}{NNN}__...`.
**Nunca** um `ALTER` dentro de `V20260910005__create_folders.sql` nem de qualquer outra migration aplicada.

**O que a migration faz, em ordem (a ordem é normativa).**

1. **Detecta** linhas violadoras: `parent_id IS NULL` com `code` **não-raiz** (hoje, na prática,
   `code = 'CUSTOM'`, porque `code IN ('ROOT','CUSTOM')` é o CHECK de coluna). A detecção é por empresa e por
   pasta, com **dump limitado** no mesmo formato dos gates de CI, e a mensagem **nomeia a empresa e a pasta**.
2. **Se encontrar qualquer linha, aborta com erro.** Não reparenta, não renomeia código, não deleta, não
   desativa, não converte. Nenhuma linha é alterada antes da falha.
3. **Só depois** da detecção limpa, endurece `chk_root_parent` de modo a proibir `code` não-raiz com
   `parent_id IS NULL` — a equivalência `parent_id IS NULL ⇔ code = 'ROOT'` (INV-19). Endurecer um CHECK
   altera **o que o banco admite**, não **o que o banco contém**: nenhuma linha existente é reescrita, e
   `parent_id`/`path`/`depth` de quem já satisfaz a nova forma não são tocados.

**Nome e versão: `[A CONFIRMAR]`. Justificativa do número, e a data provável.**

- As migrations do contexto `document` são versionadas no padrão `V{YYYYMMDD}{NNN}`, e o conjunto inteiro do
  módulo vive num **único** local do Flyway (`classpath:db/migration/document`), compartilhado com
  `company`, `identity`, `metadata` e `organization`. Versão é, portanto, **global entre contextos**: cada
  migration nova precisa de versão distinta, e o maior prefixo de data em uso hoje é `20260927`
  (`V20260927001__converge_tenant_roots.sql`, o próprio precedente da convergência de raiz).
- **A data provável é a data de implementação**, não uma data de projeto: a SPEC e o ADR fixam a data como "a
  da escrita", e fixar uma data de projeto numa migration é uma mentira que o `flyway_schema_history` passa a
  sustentar. Consequentemente, com data de hoje, o número **001** está livre no módulo `document` para essa
  data — e a regra de numbering do projeto (sequencial de 3 dígitos por dia) implica que, se a implementação
  ocorrer num dia que já tenha migration no módulo, o número passa a ser o **primeiro livre daquele dia**, não
  `001`.
- **Ordem dentro do lote L2** (versões distintas, numeração crescente):
  1. `V{A}__...` — coluna de dono + FK + índice único parcial (M-12, precedência de L0 quanto à *forma*, execução aqui ou em L0, ver §2.1);
  2. `V{B}__...` — script de backfill/convergência da área pessoal para membros `ACTIVE` existentes (M-14);
  3. `V{C}__...` — detecção + endurecimento de `chk_root_parent` (M-31 / RF-13).
  Com data de hoje: `001`, `002`, `003`. Nomes exatos `[A CONFIRMAR]`.
- **A data de hoje é `[A CONFIRMAR]` porque depende de quando o lote for executado.** Registrar isto aqui para
  que ninguém fixe a data no ticket.

**Reversão (sem perda, já nomeada na SPEC §10.2, aqui com o procedimento de lote).** Endurecer um CHECK é
reversão limpa: aplicar migration nova que restaure a forma anterior de `chk_root_parent`, **sem** tocar
linha. Antes de qualquer ação, rodar a detecção; se ela acusar algo, tratar como **incidente de dado** (as três
alternativas de reparo de RF-13 não são mecânicas), não como rollback de schema. Depois de reverter,
confirmar com o critério da IT-46 que a raiz continua válida, e registrar no Brain — porque, com o CHECK de
volta à forma frouxa, a checagem de `parent_id IS NULL` em G-01 deixa de ser dupla defesa e volta a ser a
única defesa de INV-19 (dívida 12).

### D-D — Módulo e harness da IT-48

**Estado verificado do repositório:** `backend/integration-test/` **não existe** (verificado em 2026-09-28).
Existe `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/document/`, que é onde vivem as ITs
do contexto, e `bootstrap/pom.xml` já declara surefire e failsafe para esse módulo.

**Decisão.** A IT-48 vive em **`backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/document/`**,
rodada pelo Failsafe em `verify -Pintegration`, e **não** pode ser um `standaloneSetup` de `MockMvc`.

**Por quê.** A IT-48 precisa de **contexto Spring completo** porque invoca beans de `access-control/impl`
**e** de `document/impl` contra banco PostgreSQL real, e lê o estado por leitura direta no banco (ou por
repositório, fora do serviço sob teste). Um `standaloneSetup` de `MockMvc` monta o MVC sem o advice, ou o
monta **com** o advice — e nos dois casos a IT perde o poder de reprovar um veto em camada web, que é
exatamente o que ela existe para reprovar. `bootstrap` é o módulo que agrega todos os contextos e o único
caminho aceito pelo projeto enquanto `integration-test` não existir.

**Estrutura exigida** (descrita, não escrita): `@SpringBootTest(webEnvironment = RANDOM_PORT)`
+ `@AutoConfigureTestDatabase(replace = NONE)` + container PostgreSQL pelo mecanismo já usado pelas ITs
vizinhas, contexto completo, **chamadas diretas** a `NodeGrantService.setInheritance`, `FolderService.move` e
`NodeInheritanceReader.setInheritPermissions`, e todas as asserções de estado lidas **fora** do caminho
exercitado. `MockMvc` pode existir no contexto, mas **não** pode ser o caminho das três chamadas.

### D-E — Componente do envelope 503 (C-6)

**Estado verificado do código.**

- O envelope é montado por um **único** `@RestControllerAdvice` do projeto:
  `security/impl/.../web/advice/GlobalExceptionHandler.java`. Não existe `ControllerExceptionHandler` em
  `commons` — o nome citado em alguns trechos da SPEC é legado.
- O corpo é um `LinkedHashMap` com `message` + `status` (`body(...)`). Já existe um segundo caminho,
  `code(HttpStatus, String)`, que **acrescenta o campo `code`**, e ele já é usado por `AclPayloadException`,
  `AclSemanticException`, `IdempotencyKeyReusedException`, `LastManageRequiredException` e
  `UserInactiveException`.
- Hoje a falha de prontidão lança `BaseException` com a mensagem **concatenada** com o motivo interno:
  `FolderServiceImpl:594` e `DocumentServiceImpl:385`, ambos `new BaseException("ROOT_REPAIR_REQUIRED: " + reason
  + "; authorized human repair and audit are required", SERVICE_UNAVAILABLE)`. Isso cai em `handleBase`, que
  põe a mensagem no corpo e **não** emite `code`.
- O frontend já detecta esse caso **parseando a mensagem**: `frontend/src/modules/drive/model/driveErrors.ts:30`
  (`isRootRepairRequired`), com o comentário do próprio arquivo registrando que o token chega como
  `BaseException` **message** e não como `code`.

**Decisão.** O **envelope existente já serve** — o campo `code` faz parte do contrato de resposta do projeto,
com precedente e com testagem própria (`GlobalExceptionHandlerTest`). O que falta não é envelope: é que o
**caminho de prontidão emita código em vez de frase**.

**A extensão necessária, descrita sem escrever código.**

1. **Uma exceção de domínio dedicada** para a falha de prontidão, em vez de `BaseException` genérica, com:
   código estável `ROOT_REPAIR_REQUIRED`; mensagem **neutra e fixa**, que não distingue "raiz ausente" /
   "raiz aberta" / "raiz sem `MANAGE` válido"; e o **motivo interno retido apenas para log**. Nome e pacote
   `[A CONFIRMAR]` — a casa natural é ao lado de `RootImmutableException`, em `document/api/exception`, porque
   é a simetria exata de um erro de nó estrutural já modelado.
2. **Uma linha de ramo em `handleBase`**, da mesma forma que o ramo já existente de `UserInactiveException`
   (`payload.put("code", inactive.getCode())`). Sem advice novo, sem handler novo, sem segunda
   `@RestControllerAdvice` — que criaria ambiguidade de ordenação entre dois advice.
3. **Os dois lançadores migrados**: `FolderServiceImpl:594` **e** `DocumentServiceImpl:385`. Migrar só o
   primeiro deixa o 503 assimétrico — leitura de documentos continuaria vazando o motivo interno, e a
   distinção por campo seria verdadeira em um caminho e falsa no outro. Este é um achado de código além do
   texto literal da SPEC (que cita só `FolderServiceImpl`), e é tratado como parte do mesmo lote, não como
   item novo.
4. **O motivo vai para o log**, com request id e `company_id`, e **não** para o corpo.
5. **Atualização de expectativa, não bug**: `RootClosedIT` assere `$.message` com
   `containsString("ROOT_REPAIR_REQUIRED")`; passa a asserir `$.code`. É a instância concreta do breaking
   change 11 da SPEC §7.2 ("clientes que parseavam a mensagem passam a usar o campo de código"), e o mesmo
   churn aparece no frontend (L8).

**Alternativa rejeitada, e por quê.** Um advice novo em `document/web` materializaria o envelope. Rejeitado
por dois motivos: cria um segundo `@RestControllerAdvice` competindo com o global pela mesma exceção base, e
é a **mesma forma** que RF-12 proíbe para o veto — "produz o comportamento certo pelo caminho errado". O
envelope de erro não é o ponto de estrangulamento da escrita, mas a simetria de *camada* com a proibição é o
sinal de que eu a materializaria no lugar errado.

---

## 2. Sequência de implementação — 9 lotes, em ordem obrigatória

Cada lote é um **batch**: termina em code review com zero 🔴, harness completo verde e `brain_store` antes
do próximo. A ordem não é preferência; as dependências estão em §2.10.

### 2.1 L0 — Decisão C-5 aplicada ao schema e ao mapa (sem comportamento observável)

**Objetivo.** Materializar D-B no schema e no texto de mapa, para que nenhum lote posterior implemente
RF-05/INV-04 como se houvesse coluna.

**Escopo.** Migration com a coluna de dono em `folders` (FK para `company_user.id`, `ON DELETE` **não**
`CASCADE` nem `SET NULL` — a área pessoal sobrevive a `REMOVED`, RF-10/INV-12, e um `SET NULL` faria a pasta
voltar a ser corporativa comum silenciosamente) + índice único parcial
`UNIQUE (company_id, owner_company_user_id) WHERE owner_company_user_id IS NOT NULL`; `FolderEntity` e o VO
`Folder`/mapeadores com o campo; reescrita de M-12, RF-05, INV-04; dívida 10 reescrita como dívida viva;
`shareable` removido do texto de implementação.

**Números de versão.** `[A CONFIRMAR]`. Se o lote for executado antes de L2 e no mesmo dia, esta é a
`001`; se L2 for executado antes, esta é a `001` e a de RF-13 passa a `003`. A ordem interna de
versionamento é sempre **primeiro a coluna, depois o backfill, depois o endurecimento do CHECK**, porque cada
passo consome o anterior.

**Testes escritos ANTES do código.**

| Ordem | Artefato | Fixa |
|---|---|---|
| 1 | Extensão de `SchemaAlignmentTest` (`bootstrap/.../bootstrap/schema/`) com o pin da coluna nova | TD-01: entidade com coluna e migration sem coluna quebra o build (G-05) |
| 2 | UT do VO `Folder`/conversor com a coluna de dono presente e nula | Mapeamento; e a invariante de que `null` = pasta corporativa, não = área pessoal inválida |
| 3 | UT da unicidade: dois `owner` distintos no mesmo tenant **passam**; o mesmo dono duas vezes **falha** | É o índice único parcial que garante INV-01 por banco, não só por transação |

**Harness.** Suíte completa verde **antes** de começar (H2.2). Após o lote: `mvn clean install
-Dintegration.test.skip=false -Pintegration` com 0 falhas; `SchemaAlignmentTest` verde; code review sem 🔴;
`brain_store` da decisão D-B.

**Pré-condições / o que quebra se rodar fora de ordem.**

- **Não pode rodar depois de L3.** L3 escreve a coluna; sem ela, o provisionamento não tem discriminador.
- **Não pode rodar depois de L2** (ordem de versão) — mas **pode** rodar em qualquer momento em relação a L1,
  que é ortogonal.
- **Risco específico deste lote:** se a coluna for criada com `ON DELETE SET NULL` ou `CASCADE` por conveniência
  de engineering, RF-10/INV-12 quebram silenciosamente e **nenhuma** IT deProvisionamento acusa, porque as
  ITs de sobrevivência (IT-21, IT-36) rodam em L3/L5. Por isso a IT de sobrevivência é escrita em L3 e o gate
  de estado (L7) afirma a integridade da referência.

**Rollback.** Remover a migration enquanto **nenhuma linha** tiver a coluna preenchida: perda zero, porque
L0 é schema puro e o backfill está em L2. Depois que L2/L3 preencherem a coluna, a remoção passa a ser o
**Degrau 4** da SPEC §10.2, com perda de identidade de dono — último recurso, exige plano de restauração
escrito antes.

**Esforço.** **P**.

### 2.2 L1 — Filtro de visibilidade da raiz (um ponto: `ProjectionStep`)

**Objetivo.** RF-01, INV-06, INV-07, INV-09, INV-16: a raiz física nunca aparece em projeção dirigida a cliente,
e o total reportado é o do conjunto já filtrado.

**Escopo.** Predicado de linha estrutural oculta como passo do `ProjectionStep` já existente (o mesmo que
faz `filterByLevels`/`resolveFolderLevels`), aplicado em `filter` (F2), `children` (F8), `tree` (F3) e
`breadcrumb` (F9) de `FolderServiceImpl`, e o mesmo predicado em `DocumentServiceImpl` onde a raiz poderia
aparecer como linha (hoje não ocorre, M-02). `FolderRepository` **não** ganha método de listagem nem query
de raiz: `findRootByCompany` segue a única leitura de `code = 'ROOT'` por id, só por caminho estrutural.
`requireReadableRoot` **continua** sendo chamado em todas as leituras (INV-08) — esconder a linha não
desliga o readiness.

**Testes escritos ANTES do código.**

| Ordem | Artefato | Fixa |
|---|---|---|
| 1 | **G-04 — detector de raiz**: teste que consulta F2 e F3 e afirma que o id da raiz não aparece em nenhum payload, com a árvore começando no primeiro nível e o breadcrumb de pasta de primeiro nível com **um** item | É o critério de aceite de RF-01 e o detector de "caminho novo que não passa pelo `ProjectionStep`" |
| 2 | IT-01, IT-02, IT-03 | Projeção, árvore, breadcrumb, **e** `total == items` filtrados (INV-09) |
| 3 | IT-17 | **Não-regressão de cascata**: `move` de pasta de primeiro nível reescreve o `path` da subárvore inteira, **incluindo** o segmento da raiz. Esta é a IT que pega o filtro posto no lugar errado (repositório), e ela é a prova de INV-07 |
| 4 | UT-01, UT-02, UT-03 | Predicado aplicado **antes** do cálculo do total; raiz não é nó raiz; breadcrumb sem crumb de raiz |
| 5 | IT-29, IT-30 | `GET /{id}` da raiz continua 200 (R-5 aceito) e renomear/mover/deletar continuam erro de imutabilidade |

**Ajuste de ordem em relação à sugestão.** G-04 entra **em L1**, não em L7. Um detector que chega três lotes
depois da invariante que ele detecta não fecha nada: entre L1 e L7 qualquer endpoint novo de listagem
introduziria a raiz sem que nada gritasse. O mesmo argumento tira G-06 de L7 (vai para L4) e G-05 de L7 (primeira
aparição em L0).

**Harness.** Suíte completa; `AclPageProjectionIT` e `FolderControllerIT` caso BDD-12 **vão falhar** — são
**atualização de expectativa**, não bug, e a atualização passa por revisão explícita para que ninguém
"conserte" o filtro em vez do teste (SPEC §7.2 itens 1 e 2).

**Pré-condições.**

- **Independente de L0/L2/L3.** Pode ser o primeiro lote de comportamento.
- **Mas não pode ser o primeiro lote do projeto:** H2.2 exige suíte zerada antes de qualquer dev.
- **Risco de ordem:** se L1 rodar **depois** de L6, a UI recebe `parentVisible` e a raiz some no mesmo
  momento, o que é melhor; se L1 rodar **antes** de L6, existe uma janela em que pastas de primeiro nível
  trazem `parentId` de um id que a listagem nunca devolve. Com o frontend existente (`frontend/src/modules/drive`,
  `frontend/src/modules/folders`), essa janela é **visível** — ver L8. É a razão de L1 e L6 serem lotes
  distintos e de L8 depender das duas.

**Rollback.** Remover o predicado: **Degrau 1** da SPEC §10.2, sem rollback de schema, sem perda. A raiz
reaparece na listagem e as ITs de projeção voltam a ser as antigas. Custo zero de dados.

**Esforço.** **P**.

### 2.3 L2 — Migration de RF-13 (endurecimento do CHECK) + backfill/convergência da área pessoal

**Objetivo.** INV-19 em banco (RF-13/M-31) e o dado derivado por tenant semeado (M-14/INV-01).

**Escopo.** Duas migrations (B e C de D-C): o script de backfill/convergência da área pessoal para membros
`ACTIVE` já existentes, e a detecção + endurecimento de `chk_root_parent`. Nenhuma linha existente que já
satisfaça a nova forma é reescrita.

**Ponto que este lote tem de resolver e que a SPEC deixa implícito.** O backfill cria a **linha** da pasta
pessoal. Mas a pasta pessoal só fecha o isolamento quando tem **exatamente um** grant `MANAGE` cujo sujeito é o
dono (INV-01 + IT-42). Um backfill que só criasse a linha deixaria todo membro pré-existente **sem acesso à
própria área**, e o gate de estado (L7) falharia. Logo: **o script de backfill também tem de conceder o grant
do dono**, pelo mesmo caminho de escrita de grant que o caminho de runtime usa — nunca por SQL de ACL
novo (ADR §3.3.1). Isto é a razão pela qual a convergência **não é testada em L2** (ver abaixo).

**Testes escritos ANTES do código.**

| Ordem | Artefato | Fixa |
|---|---|---|
| 1 | **IT-45** — banco **rejeita** inserir e **atualizar** `code = 'CUSTOM'` com `parent_id IS NULL`; escreve **direto no banco**, sem serviço, controller ou repositório | INV-19 é de **banco**; uma IT de aplicação não a provaria |
| 2 | **IT-46** — banco **aceita** a raiz (`code = 'ROOT'`, `parent_id IS NULL`) na inserção e na atualização, e a criação de tenant **pela aplicação** segue funcionando | Impede que a correção de C-4 derrube a provisão de raiz (R-16, o pior resultado possível) |
| 3 | **IT-47** — (a) base sem violadoras: a migration conclui; (b) base com ao menos uma violadora: **aborta**, o erro nomeia empresa e pasta com dump limitado, e **nenhuma linha foi alterada** antes da falha | Fixa o comportamento **não convergente** dos dois lados, para que uma "melhoria" futura que converja em silêncio quebre um teste |
| 4 | IT-40 | Criar pasta pessoal fora da raiz do mesmo tenant, e `CUSTOM` com pai nulo: **ambas** negadas em serviço **e** barradas em banco (camada de banco não é mais condicional) |

**IT-47 exige executar a migration real contra base com violação.** Isso significa que a IT precisa de um
mecanismo de execução pontual da migration sobre schema preparado, no formato do precedente
`TenantRootConvergenceMigrationIT` — sem `@BeforeEach` que trunque. A clase é **separada** do gate de L7,
pelo mesmo motivo pelo qual aquele gate é separado (ADR §3.4).

**Harness.** Suíte completa; `mvn clean install` aplica as migrations do zero em banco limpo (Testcontainers),
o que já é metade da prova de IT-46.

**Pré-condições / o que quebra se rodar fora de ordem.**

- **L0 antes de L2 (obrigatório).** O backfill escreve a coluna de dono; sem ela não há discriminador.
- **A "ausência de segunda raiz" de que RF-13 depende é garantida pelo próprio lote**, pela etapa de detecção
  que falha alto nomeando a empresa — não por um gate anterior. Por isso L2 **não** depende de L7 e pode
  rodar antes dele. O gate IT-50 (em G-01, L7) é a **segunda** defesa (dívida 12): detecta banco já violado e
  nomeia a empresa, o que a migration, depois de aplicada, não faz.
- **Não pode rodar depois de L4.** L4 assume que a forma do schema é a de D-C; um endurecimento posterior
  mudaria a falha observada por IT-40.
- **Risco de ordem, o mais concreto deste lote:** se o backfill rodar **antes** do caminho de runtime existir
  (L3), as linhas por ele criadas são uma produção por caminho diferente do de produção. Por isso o **teste de
  convergência (G-03) vai em L7, não em L2** — ele só tem valor depois que o caminho de runtime existe, porque
  o que se compara é "o que o script produziu" contra "o que o caminho de produção produz".

**Rollback.**

- **Endurecimento do CHECK**: reversão **sem perda** (§1 D-C, procedimento nomeado).
- **Backfill**: **não** apagar as pastas pessoais criadas pelo script. Elas são pastas válidas com possível
  conteúdo de usuário; apagá-las é o Degrau 4 com perda. O rollback do backfill é **desligar o script** (ele
  é idempotente e só roda uma vez), não desfazer suas linhas.

**Esforço.** **M**.

### 2.4 L3 — Nome derivado, provisão transacional no onboarding e grant nominal

**Objetivo.** RF-02, RF-03, RF-05, RF-10, e parte de RF-04 (criar/listar/renomear/deletar, e a proteção contra
deleção da área pessoal pelo dono).

**Escopo.** Regra de derivação, normalização e truncamento do `name` físico (slug do identificador + sufixo
desambiguador determinístico, respeitando o VO `FolderName`: 2..120, sem `/`); porta `PersonalFolderProvisioner`
em `document/api` no formato de `TenantRootProvisioner` (idempotente, fail-closed, `REQUIRED` explícito,
pré-condição **raiz existe**, **não cria raiz**); implementação em `document/impl` criando a linha
(`CUSTOM`, `parent_id` = raiz, `depth = 1`, `path` derivado, `inherit_permissions = FALSE`) e pedindo o grant
via a porta de grant **já existente** (zero SQL de ACL novo); o helper **único** de publicação em
`identity/impl` passa a emitir, além do evento existente, o evento de membership `ACTIVE` para **qualquer**
`ACTIVE` sem exigir `COMPANY_ADMIN`; consumidor novo síncrono, `Propagation.MANDATORY`, idempotente por
`processed_event` com chave **por `companyUserId`**; a exclusão explícita do caminho de provisionamento do
veto (RF-12) para que o onboarding não seja bloqueado por um veto de escrita; `parentId` **não-nulo** validado
na camada web, com a resolução `null → raiz` mantida apenas no serviço.

**Testes escritos ANTES do código.**

| Ordem | Artefato | Fixa |
|---|---|---|
| 1 | UT-06 — regra de derivação: determinismo (mesmo usuário ⇒ mesmo nome), normalização, truncamento, limite 2..120, ausência de `/`, sufixo desambiguador | Sem a regra explícita, o 2º usuário volta a falhar (C-8) |
| 2 | UT-07 — porta: idempotência (2ª chamada é no-op), fail-closed propaga, **pré-condição de raiz ausente falha e não cria raiz** | INV-15 |
| 3 | IT-25, IT-26, IT-27 — onboarding sem raiz falha e não cria raiz; falha de provisioning injetada **rola a membership**; publicação fora de transação **falha alto** | INV-01 fail-closed; o `MANDATORY` é o que impede a janela split-brain |
| 4 | IT-28 — reprocessamento: no-op, sem pasta duplicada, sem regrant | Idempotência por `companyUserId` |
| 5 | IT-04, IT-16 — segundo usuário `ACTIVE` recebe a sua pasta sem `FOLDER_NAME_CONFLICT`; identificador patológico (fora do alfabeto, 120+, colapso < 2) não quebra a provisão | INV-05 |
| 6 | IT-05, IT-06 — admin **não** vê a área pessoal alheia na listagem, e `GET /{id}` responde **404 anti-oracle** (não 403, não 200) | INV-02, lado leitura, no estado provisionado |
| 7 | IT-22 — cross-tenant: a área pessoal de outro tenant não aparece e a escrita é negada | Isolamento |
| 8 | IT-08, IT-21, IT-23, IT-24, IT-30 | Documento `DRAFT` visível ao dono (INV-13, C-10); `ACTIVE → BLOCKED → ACTIVE → REMOVED` com pasta e documentos intactos (INV-12); `parentId` nulo rejeitado na web e ainda resolvido no serviço (INV-14); raiz imutável |
| 9 | IT-09, IT-12 — owner em tenant sem `MANAGE` na raiz lê normalmente; `COMPANY_MEMBER` **sem papéis** **com** área pessoal lê normalmente | IT-09 é o **positivo** de RF-08; os **negativos** são L5. Escrever o positivo junto com a provisão impede que a exceção de readiness seja implementada como "não existe área pessoal ⇒ não pronto" |

**Harness.** Suíte completa; as quatro ITs de transaction (`TenantAdminRootGrantTransactionIT` e o caso
irmão) verdes; code review sem 🔴; `brain_store` do padrão de helper único.

**Pré-condições.**

- **L0 antes de L3** (coluna de dono) — sem ela não há discriminador nem índice de unicidade.
- **L2 antes de L3** — a pasta pessoal tem `parent_id` = raiz, e é exatamente esse o nó que C-4 tornava
  representável. Rodar L3 antes de L2 cria área pessoal em um schema onde uma segunda âncora ainda é
  admissível.
- **L1 pode vir antes ou depois** — ortogonal.
- **Risco de ordem:** os quatro produtores (`createDirect`, `createDirectMember`, `accept`, `update`) e o
  helper único precisam ser tocados **juntos**. Se o helper for estendido e um produtor não for coberto, o
  usuário fica sem pasta — a mesma classe de falha do P0, com a mesma distância de detecção. O helper único
  é precisamente o que torna isso impossível por construção; portanto **L3 não pode ser dividido** entre
  "publicação" e "consumo" em lotes diferentes.

**Rollback.** **Degrau 2** da SPEC §10.2: desligar o consumidor novo. A pasta pessoal deixa de ser criada, a
membership segue `ACTIVE` sem área, e **o gate G-01 passa a falhar nomeando** os tenants afetados — o que é
o sinal desejado durante o incidente. Nenhum purge: as áreas já criadas permanecem. **O gate tem de continuar
rodando** durante e depois do rollback, senão INV-01 fica violada em silêncio.

**Esforço.** **G**.

### 2.5 L4 — Camada de escrita: as negações de domínio (RF-07 e RF-12)

**Objetivo.** Fechar B-1 e B-2, e a recusa de compartilhamento, todas como **negação explícita de domínio**,
aplicada antes de qualquer escrita de grant, reset de herança ou reparent, fail-closed, decidida por **tipo
de nó** — nunca por papel, permissão, `@HasPermission`, estágio ou flag de UI.

**Escopo.**

| Item | Onde | Nota |
|---|---|---|
| **VETO-1** (herança) | `document/impl` · `DocumentNodeInheritanceReader.setInheritPermissions` (`DocumentNodeInheritanceReader:99`), **por D-A** | Último escritor de `folders.inherit_permissions` por caminho de aplicação. `inherit = false` **inalterado** — o veto é por nó e por transição proibida, não por operação |
| **VETO-2** (movimento) | `FolderServiceImpl`, **antes** de `resetSubtreeGrants` e antes do reparent | Permanece no serviço de pasta, sem ressalva (B-2). É estrangulamento completo: `resetInheritInFolders` tem **um único** chamador nesse fluxo |
| **VETO-3** (subpasta interna) | **ausência** de veto | Requisito **positivo**: mover subpasta interna continua permitido quando o destino é gravável. Banir seria erro (R-14) |
| **RF-07** (sujeito ≠ dono) | `PermissionApplicationServiceImpl.replaceAll` (`PermissionApplicationServiceImpl:131`) e o caminho de `DELETE` de grant (`AclManageGuard`) | Regra escrita **pelo tipo de sujeito** (sujeito ≠ dono ⇒ recusa), com o predicado derivado de D-B, e a remoção do `MANAGE` do dono negada em nó fechado, convivendo com `requireLastManage`/`requireAnotherManageOnClosedNode` |
| **Auditoria das recusas** | combinação `event_action`/`subject_type` **aceita** pelo CHECK `chk_acl_audit_event_subject_action` | Para que a recusa não vire `500` nem fique sem rastro. Nomes de ação `[A CONFIRMAR]` contra o catálogo existente |
| **Exclusão do caminho de provisionamento** | escrita no próprio código, não em comentário | A provisão **não** é submetida ao veto (RF-12); sem essa exclusão escrita, um implementador bem-intencionado bloqueia o onboarding (R-14) |

**Proibições que este lote carrega, e que o code review tem de verificar nominalmente.**

1. `FolderServiceImpl` **não** pode receber o veto de VETO-1 (D-A). Um veto ali satisfaz a leitura da SPEC e
   deixa B-1 aberto — é o defeito de R-17, e a leitura mais provável é a literal do texto anterior.
2. **Veto em advice, controller, filtro de servlet ou interceptor é proibido** (RF-12). advice/controller
   passaria IT-33/IT-34/IT-35/IT-44, porque o endpoint devolveria a recusa; a única prova é a IT-48.
3. A recusa é **fail-closed**: erro ao avaliar o alvo (consulta indisponível) ⇒ recusa com erro de contrato,
   nunca "deixa passar".
4. O resultado **não** pode depender de `ATLAS_ACL_L1_STAGE` nem de `@HasPermission`. Em stage B, com
   `FOLDER_WRITE`/`FOLDER_MOVE` concedidos a `COMPANY_MEMBER`, os dois vetos continuam recusados.

**Testes escritos ANTES do código — e a ordem importa mais aqui do que em qualquer outro lote.**

| Ordem | Artefato | Fixa |
|---|---|---|
| 1 | **IT-48** (D-D) — três chamadas **diretas**, sem `MockMvc`: (a) `NodeGrantService.setInheritance(..., FOLDER, areaId, true, actor)`, (b) `FolderService.move(areaId, destinoGravavel)`, (c) `NodeInheritanceReader.setInheritPermissions(..., FOLDER, areaId, true)`; todas as asserções de estado lidas **fora** do caminho exercitado; (c) **incondicional** por D-A efail-closed por N-1 | **A única IT que reprova veto em camada errada, e a única que prova residência.** Bloqueante de release. Inclui a asserção `inherit_permissions = FALSE` em (b), por N-2 |
| 2 | **IT-33** — dono faz `PUT /inheritance` com `inherit = true`, **rodada explicitamente com `ATLAS_ACL_L1_STAGE=B`**; recusado; `inherit_permissions` continua `FALSE`; admin continua em **404** na área (o veto falhou fechado); nada gravado fora da combinação de auditoria aceita | Fecha B-1 pelo caminho HTTP. O "admin continua 404" é a asserção que prova que o veto **falhou fechado** |
| 3 | **IT-34** — dono faz `POST /move` da própria área, **com `ATLAS_ACL_L1_STAGE=B`**; recusado; `parent_id`/`path`/`depth` inalterados; `inherit_permissions = FALSE`; e o **`MANAGE` do dono continua existindo** | Fecha B-2. A asserção do `MANAGE` presente é a prova literal de que `resetSubtreeGrants` não rodou |
| 4 | UT-10 (alvo = reader) e UT-11 (alvo = `FolderServiceImpl`) | Decisão da classe, com fail-closed e independência de estágio e de `@HasPermission` |
| 5 | IT-13, IT-14, IT-15, IT-07 | `EVERYONE` ⇒ 403 sem escrita parcial; `company_user` externo ⇒ 403; remoção do `MANAGE` do dono em nó fechado ⇒ negada; usuário comum contra área alheia ⇒ 403 |
| 6 | IT-44 — `EVERYONE`, `organization_group` e `company_user` externo, **cada um por caso explícito**; `node_grant` inalterado; `MANAGE` do dono não removível; auditoria aceita pelo CHECK (**sem 500**) | Fecha R-4 (403 mascarado por 500) |
| 7 | IT-35 — dono move subpasta **interna**, destino gravável: **permitido**; dono mantém `MANAGE` efetivo pela cadeia fechada; admin continua em 404 | VETO-3 como requisito positivo; prova que `resetInheritInFolders` é inofensivo dentro de cadeia fechada |
| 8 | **G-06** — detector de bypass: nenhum caminho novo de escrita de pasta **ou de herança** que não consulte o guard, ancorado nos **dois** pontos | Um detector ancorado em um só deixa o outro descoberto |

**Por que estes testes vêm primeiro, e não depois.** O `security-engineer` mostrou (R-11) que **IT-05 e IT-06
passariam verde sobre INV-02 quebrado**: elas verificam *leitura por terceiro no estado provisionado*, e o
bypass de VETO-1/VETO-2 produz o estado degradado **antes** de elas medirem qualquer coisa. A suíte de leitura
dá verde com o bypass aberto. Consequência de ordem, e ela é dura: **os testes de escrita de estado precisam
existir antes do código de escrita**, e os de leitura **não podem ser creditados** como prova de isolamento.
O par obrigatório de prova é IT-05/06 (estado provisionado) + IT-33/34 (após tentativa de mutação pelo
dono) + IT-42 (drift em CI) + **IT-48** (residência no domínio).

**Harness.** Suíte completa; IT-33/IT-34 **com `ATLAS_ACL_L1_STAGE=B` explícito** (`ATLAS_ACL_L1_STAGE=A` é o
default em `bootstrap/src/main/resources/application.properties:26`); IT-48 verde; code review sem 🔴, com
verificação nominal das quatro proibições acima; `brain_store` do padrão "veto de nó estrutural".

**Pré-condições.**

- **L3 antes de L4, obrigatório.** Os vetos só têm alvo depois que existe área pessoal. Sem L3, IT-33/34/35/44
  e IT-48 não têm o que exercitar, e um veto implementado sem alvo é um veto não testado.
- **L0 antes de L4.** O discriminador dos três é o predicado derivado de D-B.
- **L2 antes de L4.** INV-19 precisa estar em banco antes de o veto passar a ser a única defesa de
  integridade estrutural do nó.
- **Risco de ordem, o mais caro do plano:** este é o lote em que um veto placeado na camada errada produz
  **verde**. Se L4 for implementado sem a IT-48 já escrita, o defeite R-17 é indetectável pelo conjunto da
  suíte. Daí a IT-48 ser o **primeiro** item da lista de testes do lote, e não o último.

**Rollback.** Reverter o código do lote. **Não há dimensão de dados**: os vetos são fail-closed e recusam
**antes** de escrever, então não há estado gravado a desfazer; as recusas de RF-07 também não gravam.
Advertência explícita: reverter este lote **reabre B-1 e B-2 em produção**. Ele não é reversível por decisão
de negócio — só por incidente grave da própria correção, e nesse caso o Degrau 3 da SPEC (reverter a
exceção de readiness) **não** é o primeiro recurso: o primeiro recurso aqui é o revert do lote, e a
consequência de segurança precisa ser comunicada.

**Esforço.** **G**.

### 2.6 L5 — Exceção de readiness por owner + 503 distinguido com envelope anti-oracle

**Objetivo.** RF-08 (INV-03, INV-03b, INV-10) e RF-09 (envelope estruturado, anti-oracle).

**Por que RF-08 e RF-09 são um lote.** Eles vivem nos **mesmos métodos** — `requireReadableRoot` e
`rootRepairRequired`, em `FolderServiceImpl` e `DocumentServiceImpl` — e o second muda a assinatura do
primeiro (a exceção agora menciona `company_id` no log). Separá-los em dois lotes faria a suíte de readiness
chocar duas vezes de expectativa: uma quando o ramo do dono muda quem recebe 503, outra quando a mensagem do
503 muda. O envelope **antes** do ramo tornaria IT-10/IT-11/IT-18/IT-19/IT-20 ilegíveis por duas rodadas.

**Escopo.**

1. A **única** ocorrência da regra de prontidão por sujeito (C-2), com reader **separado** para a consulta da
   exceção. `RootAccessStateReader.read(companyId, rootFolderId)` **não muda** — assinatura e semântica
   preservadas, continua exigindo `code = 'ROOT'` e tenant-scoping duplo. O reader novo tem nome, tipo de
   retorno e javadoc próprios, e declara a semântica **por sujeito** (INV-10: a área pessoal **não
   satisfaz** o reader). O `companyUserId` vem do portador do token (`CompanyContext`), nunca de corpo,
   header ou query; a consulta carrega empresa no filtro e na junção.
2. As três checagens declaradas uma a uma (C-3): **raiz-existe DURA**, **raiz-fechada DURA**, **`MANAGE` na
   raiz RELAXADA — só para o dono, com `MANAGE` efetivo na própria área pessoal, `ACTIVE`, mesma empresa**.
3. O envelope de D-E: exceção de domínio dedicada, `code` estável, mensagem neutra fixa, motivo no log com
   request id e `company_id`, nos **dois** lançadores (`FolderServiceImpl:594` e `DocumentServiceImpl:385`).

**Testes escritos ANTES do código.**

| Ordem | Artefato | Fixa |
|---|---|---|
| 1 | **IT-37 com os três casos** — (a) área que nunca teve grant, (b) grant removido, (c) `MANAGE` rebaixado para `READ`; os três ⇒ **503** | C-1. Os casos (a) e (b) passam com uma implementação `!= null`; **só (c)** pega a comparação de existência em vez de nível |
| 2 | **IT-10** — `COMPANY_ADMIN` **não-dono** em tenant sem `MANAGE` válido na raiz ⇒ **503 ROOT_REPAIR_REQUIRED** | Negativo obrigatório, **bloqueante de release**. Prova que a exceção é por dono e não por `COMPANY_ADMIN` |
| 3 | **IT-11** — `COMPANY_MEMBER` **sem** área pessoal ⇒ **503** | Negativo obrigatório |
| 4 | **IT-39** — (a) tenant **sem raiz**; (b) raiz **aberta** ⇒ **503 nos dois, mesmo para o dono** | C-3 / INV-03b. Sem ela, INV-03b é decorativo |
| 5 | **IT-19, IT-43** — a pasta pessoal **não** satisfaz o reader; o reader **não** aceita `code = 'CUSTOM'`; `MANAGE` na raiz continua a única condição do caminho legado | C-2/C-3. O "erro mais caro disponível nesta entrega" (R-2) |
| 6 | IT-36 — dono `BLOCKED`, `REMOVED` e usuário bloqueado globalmente ⇒ negação, **nunca** 200, **nunca** "pronto"; pasta e documentos intactos | Sobrevivência de dados **não** vira sobrevivência de acesso |
| 7 | IT-38 — (a) dono em A pede leitura em B quebrado ⇒ 503; (b) token com `company_id` = B + `company_user_id` de A ⇒ **404 sem nenhum dado de B** | Spoofing por par de claims |
| 8 | IT-18 — projeção em tenant quebrado, solicitante não-dono ⇒ **503** | INV-08: esconder a raiz **não** desligou o readiness |
| 9 | IT-20 — projeção que estoura orçamento/duplicata/deadline fecha **sem** página nem total, com 503 **sem** o código de reparo | INV-11 e o contraste que RF-09 exige |
| 10 | **IT-41** — corpo com `code` por campo, **sem** motivo interno, sem nome de tabela, sem id de tenant, sem stack trace; 503 genérico **sem** o código; motivo presente no **log** com request id e `company_id` | C-6, com o contraste |
| 11 | UT-05, UT-09 | Ramo de owner com grant nominal aceita; sem grant nominal, sem dono, ou membership inativa rejeita; `RootAccessState` interroga a raiz; raiz-fechada continua dura no ramo de owner. Envelope: código presente, sem stack trace, sem nome de tabela, sem id de tenant, **sem motivo interno** |

**Atualização de expectativa no caminho.** `RootClosedIT` assere `$.message` com
`containsString("ROOT_REPAIR_REQUIRED")`; passa a asserir `$.code`. É a instância concreta do breaking change
11 da SPEC §7.2. **Não** é bug: o campo de código é o contrato e o texto nunca foi contrato.

**Harness.** Suíte completa; IT-10 e IT-11 **bloqueantes de release**; `TenantRootProvisioningGateIT`,
`CompanyRootProvisioningIT` e `RootClosedIT` verdes **sem alteração de expectativa** (a exceção vive no gate
de leitura, não na provisão); code review sem 🔴; `brain_store` da propriedade normativa enfraquecida de §0.2.

**Pré-condições.**

- **L3 antes de L5, obrigatório.** O ramo do dono só existe se o dono tem `MANAGE` efetivo na **sua** área
  pessoal. Rodar L5 antes de L3 faria IT-09/IT-12 sem objeto e, pior, poderia levar a uma implementação que
  aceita "existe alguma pasta pessoal no tenant" — que é exatamente a formulação que C-1 substituiu e que a
  SPEC **proíbe textualmente**.
- **L0 antes de L5** (predicado derivado) e **L2 antes de L5** (INV-19 em banco, para que a pasta pessoal não
  possa ser um nó estrutural paralelo que o reader não vê).
- **L4 não é pré-requisito de L5**, mas L5 antes de L4 é a ordem **menos** segura: com o ramo de readiness
  ativo e os vetos ausentes, um `PUT` de herança do dono degrada a área e IT-10/IT-11 continuam verdes — porque
  elas medem prontidão, não escrita. A ordem L4 → L5 é escolhida por isso, não por dependência técnica.

**Rollback.**

- **Ramo de readiness**: **Degrau 3** da SPEC §10.2, e é a **primeira** resposta a qualquer suspeita de
  vazamento de readiness. Reverter custa um 503 a um grupo pequeno; deixar vaza custa um tenant aberto.
- **Envelope**: reverter é reexpor o motivo interno no corpo e quebrar o cliente por campo. Não é um rollback
  desejável; se o envelope é o problema, corrige-se o envelope.

**Esforço.** **G**.

### 2.7 L6 — Contrato de DTO: `displayName` e `parentVisible`

**Objetivo.** RF-06 (Q-3), e a rejeição de `parentId = null` na camada web já prepares em L3.

**Escopo.** `FolderResponseDTO` ganha `displayName` (rótulo a renderizar: rótulo fixo na área pessoal,
independentemente do `name` físico e de renomeação; igual ao `name` nas demais) e `parentVisible` (`false`
para pasta de primeiro nível e para a área pessoal, `true` caso contrário). `FolderTreeNodeDTO` e a resposta
de breadcrumb seguem a **mesma** regra de ocultação. `displayName` **não** é persistido. Mapeamento do rótulo
fixo: a chave de i18n e a forma de entrega são decisão de frontend (§9 item 4) — no backend, o DTO carrega
o rótulo como **derivado do predicado**, e a tradução por locale é do cliente.

**Testes escritos ANTES do código.**

| Ordem | Artefato | Fixa |
|---|---|---|
| 1 | UT-08 (segunda parte) — mapper web **sem** `MockMvc` e **sem** Spring | `displayName` = rótulo fixo na área pessoal; `parentVisible = false` em pasta de primeiro nível e na área pessoal; `parentId` continua sendo o pai físico, mesmo quando invisível |
| 2 | IT-31 — pasta de primeiro nível e área pessoal | `parentVisible = false`; `displayName` = rótulo fixo; pasta de segundo nível com `parentVisible = true` e pai que a listagem devolve |
| 3 | IT-32 — renomear a área pessoal | `displayName` **inalterado**; detecção por dono **inalterada** (é o que RF-02 exige: renomear não desfaz a detecção) |

**Pré-condições.**

- **L0 e L3 antes de L6.** `displayName` da área pessoal depende do discriminador (L0) e de existir área
  pessoal com `displayName` observável (L3). Sem L3, L6 entregaia `displayName = name` para toda pasta, e
  teria de ser tocado de novo.
- **L1:** pode vir antes ou depois, mas **antes de L8**. L8 consome os dois campos e a raiz já oculta; entregar
  L6 depois de L8 produziria UI que não sabe se o pai é navegável.
- **Não remover em rollback.** `displayName` e `parentVisible` são additive e retrocompatíveis com clientes
  que não os leem; removê-los é breaking change desnecessário (SPEC §10.2, pós-rollback obrigatório).

**Rollback.** Nenhum. O lote é aditivo; o rollback é o lote inteiro, sem perda e sem migração.

**Esforço.** **P**.

### 2.8 L7 — Gates de CI: G-01 (reescrito), G-02, G-03

**Objetivo.** RF-11. O gate de estado é o **detector de deriva** de VETO-1/VETO-2 e de toda a forma escolhida
por D-B.

**Escopo.**

| Gate | Conteúdo |
|---|---|
| **G-01** | Existência **e estado**: (a) `ACTIVE` sem pasta pessoal; (b) para toda área pessoal — `inherit_permissions = FALSE`; **atributo de não-compartilhável efetivo = predicado derivado de D-B**, isto é, nenhum `node_grant` cujo sujeito não seja o dono, e nenhum segundo `MANAGE`; `parent_id` = raiz da **mesma** empresa; (c) exclusividade de `parent_id IS NULL` em escala **global** (IT-50); (d) nenhum nó com `parent_id` apontando para nó de **outra** `company_id` (IT-49). Contagem exata, offenders limitados a 50, mensagem **nomeando** `slug` do tenant + `company_user_id`, dump limitado |
| **G-02** | Negativos do gate: `PENDING_INVITE`, `BLOCKED` e `REMOVED` **não** são offense (a pasta nasce na ativação, não no convite; e `REMOVED` sobrevive por RF-10) |
| **G-03** | Classe **separada**, sem `@BeforeEach` que trunque: executa o **script real** de backfill e depois exige a query do gate vazia, **incluindo** o tenant `atlas-demo`, vítima original do P0 `acl-seed-tenant-no-root` |

**A advertência de gate que o classe tem de carregar, por extenso.** **IT-50 não é prova de INV-19 em banco**:
a prova de banco é **IT-45**. E **IT-05/IT-06 não são evidência de INV-02** para os fins desta revisão: elas
medem leitura por terceiro no estado provisionado. Um gate que conte IT-05/IT-06 como prova de isolamento e
dispense IT-33/IT-34 está medindo o estado errado.

**Por que G-03 fica em L7 e não em L2.** Porque o que o G-03 compara é "o que o script de backfill produziu"
contra "o que o caminho de produção produz". Com L3 já executado, essa comparação é possível e é o que
prova que o caminho de runtime e o caminho de convergência produzem o **mesmo** estado. Rodando em L2, ele
provaria apenas que um script funciona.

**Testes escritos ANTES do código.** As classes de gate são, elas próprias, o artefato de teste; a ordem é:
(1) as **queries** de detecção e as asserções de contagem exata e nomeação, contra base com violação
fabricada; (2) os **negativos** de G-02, que são os que impedem o gate de virar falso-positivo sobre
convidado nunca ativado; (3) a classe de convergência, com o caso `atlas-demo`.

**Pré-condições.**

- **L0..L6 antes de L7.** G-01 afirma estado que os lotes anteriores produzem; rodando antes, ele dá vermelho
  falso e o time aprende a ignorar o gate — que é a forma mais cara de um gate inútil (R-5, probabilidade
  **Alta** se o G-03 for omitido).
- **G-01 é onde a reescrita de D-B é visível.** Com a forma (a) de C-5, o gate consultaria uma coluna que não
  existe; com a forma (b), consultaria uma coluna que ninguém consulta. A.query reescrita afirma a
  **derivação**, que é verificável por `node_grant`.
- **IT-49 e IT-50 são gate, não IT de comportamento.** IT-49 **detecta e nomeia** o pai cross-tenant, e **não
  o impede** — nenhuma constraint no schema amarra o par, e uma `CHECK` não expressa referência a outra linha.
  A dívida 13 registra isso; o meio em banco seria FK composta sobre o par empresa/pai, com o teste no
  formato de IT-45, e isso **não** é exigido nesta entrega.

**Rollback.** Nenhum. Gate não tem rollback: **remover um gate é remover a detecção**, e a resposta correta a
um gate que dá falso positivo é corrigir o gate, nunca desligá-lo. Em incidente, o gate continua rodando —
é o Degrau 2 que depende dele.

**Esforço.** **M**.

### 2.9 L8 — Frontend (M-25) + harness E2E greenfield

**Objetivo.** Consumir o contrato: raiz oculta, "Meus Documentos" como entrada de primeiro nível, rótulo
fixo, `displayName`/`parentVisible`, seletor de destino, tela de 503 distinguida, e os controles de herança e
de mover **ausentes** sobre a área pessoal (VETO-1/VETO-2/VETO-3 refletidos, não escondidos).

**Achado de materialização que muda o tamanho deste lote.** O frontend **existe** e já entrega parte do que
RF-09 exige:

| Estado verificado | Consequência para L8 |
|---|---|
| `frontend/src/i18n/messages/pt-BR.ts:754` já tem `browse.errors.rootRepair`, e `browse.recovery.escalate`/`escalateHint` | A tela de 503 distinguida, com texto **não acionável pelo usuário** e **sem retry cego**, **já existe**. Não é para construir; é para **realinhar com o campo de código** |
| `frontend/src/modules/drive/model/driveErrors.ts:30` detecta `ROOT_REPAIR_REQUIRED` **parseando a mensagem** (o comentário do arquivo registra que o token chega como `BaseException` message e não como `code`) | **Quebra em L5.** Depois de L5, o detector passa a ler `code`, e a detecção por mensagem vira caminho morto que ainda "funciona" por acidente enquanto a mensagem contiver o token. É a instância frontend do breaking change 11 |
| `frontend/src/modules/drive/pages/BrowseViewListingState.spec.ts` tem **dezenas** de fixtures com `'ROOT_REPAIR_REQUIRED: root is missing'` na **mensagem** | Churn de expectativa grande e mecânico. Tem de ser feito no mesmo lote de L5/L8, senão a suíte frontend fica vermelha entre os dois |
| `frontend/src/modules/drive` e `frontend/src/modules/folders` renderizam "Raiz" (`pt-BR.ts:509`, specs de `useDriveBrowse`, `FolderTreeView`, `FolderBreadcrumb`, `useFolderStore`) | Vários testes frontend fixam o comportamento **antigo** (a raiz como nó e como primeiro item). Atualização de expectativa, com a mesma disciplina do backend: revisar explicitamente para que ninguém "conserte" o filtro em vez do teste |
| `pt-BR.ts:754` diz, em texto, *"A pasta raiz desta empresa não foi criada"* | Isso nomeia a causa interna na cara do usuário — o mesmo antidirigido de C-6, no lado da UI. `[A CONFIRMAR]` com produto/UX: reescrever o texto para não nomear a causa interna e continuar acionável, **ou** registrar aceitação explícita. Não é decisão de backend e **não** é reabrição de Q-6 |

**Escopo.** Renderização sem ancestral sintético; grade e árvore começando no primeiro nível; breadcrumb sem
crumb de raiz; entrada "Meus Documentos" de primeiro nível com rótulo fixo e ícone de privado; destino
escolhido no "Nova pasta" (nunca `parentId = null`); ação de compartilhar ausente ou desabilitada com texto
explicativo; item de primeiro nível **não arrastável**; controles de herança e de mover ausentes sobre a área
pessoal; área pessoal como pasta inicial quando não há nenhuma pasta visível; leitura do 503 por **campo**;
`displayName`/`parentVisible` consumidos; i18n completo, zero literal.

**Harness — este é o lote onde H3 é obrigatório.** `mvn spring-boot:run -pl bootstrap` + `npm run dev`,
DB wipe, fluxo de re-cadastro completo pela **UI** (não por API), e validação em cada passo: **Network** sem
`/api/api/` e sem 4xx/5xx inesperado, **Console** com zero `[ERROR]` e zero `[WARN]`, snapshot com elementos
e dados populados, screenshot contra `frontend-coding-standards.md`, responsivo 1280×800 e 375×800,
acessibilidade básica. Encerramento limpo por **porta** (`lsof -ti :8080` → conferir owner com
`ps -o pid,command` → `kill` pelo PID; **nunca** `pkill -f`, que casa por command line e já derrubou stack de
outro projeto), com a saída do `lsof` antes e depois anexada como evidência.

**Pré-condições.** L1, L5 e L6 **todas** antes. L3 e L4 antes, para que os controles ausentes e o rótulo fixo
tenham o que refletir. Uma janela em que o backend esconde a raiz e o frontend ainda mostra "Raiz" é
**invisível ao usuário** (a UI continuaria Navigando por baixo, com o crumb apontando para um id que a
listagem devolve), e uma janela em que o 503 vem por campo e o frontend lê por mensagem é **visível** — é o
motivo de L5 e L8 serem tratados como um par.

**Rollback.** **Degrau 1** da SPEC §10.2: remover a entrada "Meus Documentos" e o roteamento. Pastas,
documentos e grants intocados. Cobre R-6, R-7 e R-9.

**Esforço.** **G**.

### 2.10 Mapa de dependências

```
L0 (coluna de dono + D-B no mapa) ──┬──> L1 (filtro da raiz) ──┐
                                    │                          │
                                    ├──> L2 (RF-13 + backfill) ├──> L3 (nome + provisão + grant)
                                    │         ^                │            │
                                    │         │                │            ├──> L4 (negações de escrita)
                                    │         └────────────────┘            │            │
                                    └──> (L5 e L6 também dependem)          │            v
                                                                              v
                                                                          L5 (readiness + 503)
                                                                              │
                                                                    ┌─────────┴─────────┐
                                                                    v                   v
                                                                 L6 (DTO)          L8 (frontend)
                                                                    └─────────┬─────────┘
                                                                              v
                                                                       L7 (gates G-01/02/03)
```

**Leitura do grafo.** L1 é ortogonal a L0/L2/L3 (só depende de H2.2). L2 depende de L0 por versão de coluna.
L3 depende de L0 **e** L2. L4 depende de L0, L2 e L3. L5 depende de L0, L2 e L3. L6 depende de L0 e L3.
L7 depende de tudo. L8 depende de L1, L3, L4, L5 e L6, e é o único lote com H3 obrigatório.

**A trilha crítica, se algo atrasar:** L3 → L4 → L5 → L8. É a trilha que carrega as três invariantes de
segurança (INV-02, INV-17, INV-18) e a disponibilidade. Se houver apaguão, ela não deve ser partida; o
adiamento preferível é de L1 e L6, que são de exibição e de contrato aditivo.

---

## 3. Mapa de rastreabilidade: RF → lote → teste (sem órfãos)

### 3.1 Requisitos funcionais

| RF | Lote primário | Lotes que também tocam | UT | IT | Gate |
|---|---|---|---|---|---|
| RF-01 ocultar raiz | **L1** | — | UT-01, UT-02, UT-03 | IT-01, IT-02, IT-03, IT-17, IT-29, IT-30 | **G-04 (L1)** |
| RF-02 nome derivado | **L3** | L0 (coluna) | UT-06 | IT-04, IT-16, IT-31, IT-32 | G-01 |
| RF-03 provisão transacional | **L3** | — | UT-07 | IT-25, IT-26, IT-27, IT-28 | G-01, G-03 |
| RF-04 ciclo de vida | **L3** | L1 (cascata, IT-17), L4 (move, IT-35) | UT-04, UT-08 | IT-17, IT-23, IT-24, IT-30, IT-35 | — |
| RF-05 pasta inicial | **L3** | L0 (predicado) | UT-07 | IT-04, IT-08, IT-12 | G-01, G-02 |
| RF-06 DTO | **L6** | — | UT-08 | IT-31, IT-32 | — |
| RF-07 não compartilhável (predicado derivado) | **L4** | L0 (D-B) | — | IT-07, IT-13, IT-14, IT-15, IT-44 | G-01 (via IT-42) |
| RF-08 exceção por owner | **L5** | L3 (grant do dono) | UT-05 | IT-09, IT-10, IT-11, IT-12, IT-18, IT-19, IT-36, IT-37, IT-38, IT-39, IT-43 | — |
| RF-09 503 distinguido | **L5** | L8 (tela) | UT-09 | IT-18, IT-20, IT-41 | — |
| RF-10 sobrevivência | **L3** | L5 (acesso ≠ dado) | UT-07 | IT-21, IT-36 | G-02 |
| RF-11 gate de CI | **L7** | L1 (G-04), L0 (G-05), L4 (G-06) | — | — | G-01, G-02, G-03, G-04, G-05, G-06, IT-49, IT-50 |
| RF-12 veto de escrita | **L4** | — | UT-10, UT-11 | IT-33, IT-34, IT-35, IT-44, **IT-48** | G-06, G-01 (estado) |
| RF-13 CHECK endurecido | **L2** | — | — | IT-40, IT-45, IT-46, IT-47 | G-01 (IT-50), G-03-análogo |

**Cobertura: 13/13 RF com lote primário e com pelo menos um artefato de teste.**

### 3.2 As 50 ITs

| Lote | ITs | Qtd |
|---|---|---|
| L1 | IT-01, IT-02, IT-03, IT-17, IT-29, IT-30 | 6 |
| L2 | IT-40, IT-45, IT-46, IT-47 | 4 |
| L3 | IT-04, IT-05, IT-06, IT-08, IT-16, IT-21, IT-22, IT-23, IT-24, IT-25, IT-26, IT-27, IT-28 | 13 |
| L4 | IT-07, IT-13, IT-14, IT-15, IT-33, IT-34, IT-35, IT-44, **IT-48** | 9 |
| L5 | IT-09, IT-10, IT-11, IT-12, IT-18, IT-19, IT-20, IT-36, IT-37, IT-38, IT-39, IT-41, IT-43 | 13 |
| L6 | IT-31, IT-32 | 2 |
| L7 | IT-42, IT-49, IT-50 | 3 |
| **Total** | | **50** |

Nenhuma IT órfã. IT-09 e IT-12 são escritas em L3 (o **positivo** de RF-08) e executadas de novo em L5, com os
**negativos** (IT-10/IT-11/IT-37): o positivo sem os negativos é o que produz a implementação "existe pasta
pessoal ⇒ tenant pronto", que C-1 proíbe.

### 3.3 As 11 UTs

| Lote | UTs | Qtd |
|---|---|---|
| L1 | UT-01, UT-02, UT-03 | 3 |
| L3 | UT-04, UT-06, UT-07, UT-08 (parte `parentId` nulo) | 4 |
| L4 | UT-10, UT-11 | 2 |
| L5 | UT-05, UT-09 | 2 |
| L6 | UT-08 (parte `displayName`/`parentVisible`) | — (extensão da anterior) |
| **Total** | | **11** |

### 3.4 Os 6 gates

| Gate | Lote de primeira aparição | Por que não espera L7 |
|---|---|---|
| G-04 detector de raiz | **L1** | É o critério de aceite de RF-01; depois de L7 ele não detecta nada |
| G-05 schema × entidade | **L0** | TD-01: sem coluna na migration, o build quebra no lote que a criou |
| G-06 detector de bypass do veto | **L4** | Ancorado nos dois pontos de escrita nomeados em M-26; um detector que chega depois do veto não impede o bypass, apenas o documenta |
| G-01 estado de área pessoal | **L7** | Afirma estado produzido por L0–L4; antes disso, dá falso vermelho |
| G-02 negativos do gate | **L7** | Idem |
| G-03 convergência | **L7** | Só vale depois de L3, porque compara script com caminho de produção |

### 3.5 As 19 invariantes

| INV | Lote que a torna verdadeira | Fixada por |
|---|---|---|
| INV-01 | L3 (+ L0 unicidade) | IT-04, IT-25, IT-26, IT-28, G-01, G-03 |
| INV-02 | L4 (escrita) + L3 (provisionado) | IT-05, IT-06, IT-33, IT-34, IT-42, IT-48 |
| INV-03 | L5 | IT-09, IT-10, IT-11, IT-37, IT-36, IT-43 |
| INV-03b | L5 | IT-39 |
| INV-04 | L4 (recusa) + L0 (predicado derivado, D-B) | IT-13, IT-14, IT-15, IT-44, IT-42 |
| INV-05 | L3 (+ L0) | IT-04, IT-16, UT-06 |
| INV-06 | L1 | IT-01, IT-02, IT-03, G-04 |
| INV-07 | L1 | IT-17 |
| INV-08 | L1 + L5 | IT-18 |
| INV-09 | L1 | IT-01 |
| INV-10 | L5 | IT-19, IT-43 |
| INV-11 | L1 + L5 | IT-20, regressão da suíte de projeção |
| INV-12 | L3 | IT-21, IT-36 |
| INV-13 | L3 | IT-08 |
| INV-14 | L3 | IT-23, IT-24 |
| INV-15 | L3 | IT-25 |
| INV-16 | L1 (regra) + code review | G-04 |
| INV-17 | L4 | IT-33, IT-44, IT-42, IT-48, G-06 |
| INV-18 | L4 | IT-34, IT-35, IT-42, IT-48, G-06 |
| INV-19 | L2 | IT-45, IT-46, IT-47, IT-40, IT-50 |

Nenhuma invariante fica sem lote e sem teste.

---

## 4. Ordem de escrita dos testes (TDD), e por que ela é carga, não ritual

**Regra geral, derivada de R-11.** O `security-engineer` demonstrou que **IT-05 e IT-06 passariam verde sobre
INV-02 quebrado**. Elas medem *leitura por terceiro no estado provisionado*; o bypass de VETO-1/VETO-2 produz o
estado degradado **antes** de elas medirem qualquer coisa. Portanto:

1. **Teste de escrita de estado vem antes do código de escrita**, e sempre **sem `MockMvc` onde isso importa** —
   porque `MockMvc` devolve a recusa de um advice que não barrou nada, e o teste fica verde.
2. **Teste de leitura não é crédito de prova de isolamento.** As duas families medem classes de defeito
   diferentes, e o gate de release precisa das duas.
3. **Asserção de estado é lida fora do caminho exercitado.** `inherit_permissions`, `parent_id`, `path`,
   `depth` e a existência do `MANAGE` do dono são lidos por leitura direta no banco (ou por repositório, fora
   do serviço sob teste), nunca pelo corpo de uma resposta.

| Lote | Testes de escrita de estado (primeiro) | Testes de leitura / contrato (depois) |
|---|---|---|
| L0 | — (schema; o gate G-05 é o artefato) | UT de mapeamento e de unicidade |
| L1 | **IT-17** (a cascata **não** foi truncada) — primeiro, porque é o teste de escrita cuja regressão o filtro de leitura introduz | G-04, IT-01, IT-02, IT-03, UT-01..03, IT-29, IT-30 |
| L2 | **IT-45, IT-46, IT-47** (escrita direta no banco, sem aplicação) | IT-40 |
| L3 | **IT-25, IT-26, IT-27, IT-28** (fail-closed e idempotência do onboarding) | UT-06, UT-07, UT-04, IT-04, IT-16, IT-05, IT-06, IT-22, IT-08, IT-21, IT-23, IT-24, IT-30, IT-09, IT-12 |
| L4 | **IT-48** (sem `MockMvc`), **IT-33**, **IT-34**, **IT-35** | UT-10, UT-11, IT-13, IT-14, IT-15, IT-07, IT-44, G-06 |
| L5 | **IT-37** (os três casos), **IT-10**, **IT-11**, **IT-39**, **IT-19**, **IT-43**, **IT-36**, **IT-38** | IT-18, IT-20, IT-41, UT-05, UT-09 |
| L6 | — | UT-08, IT-31, IT-32 |
| L7 | — | IT-42, IT-49, IT-50 |
| L8 | — | Toda a suíte frontend, com as fixtures de 503 migradas de mensagem para campo |

---

## 5. Harness obrigatório por lote (H1–H6)

### 5.1 Portão de entrada — **antes de L1**

```
docker compose -f docker/docker-compose-postgresql.yml up -d
mvn clean install -Dintegration.test.skip=false -Pintegration
```

- **0 falhas** → começar.
- **N falhas** → **bloquear o dev**, abrir `.spec/tech-debts/{contexto}/TASKS.md` com cada falha, classificar
  🔴/🟡/🟢 e sanear **antes** da feature (H2.2/H2.3). `@Disabled`, `@Ignore` e `assumeTrue` para "passar a
  suíte" são dívida disfarçada e não são aceitos.
- O `security-engineer` revalidou a SPEC inteira; a suíte precisa estar **zerada antes de L1**, porque L1 já
  altera expectativa de dois testes existentes (`AclPageProjectionIT`, `FolderControllerIT` BDD-12) e uma
  suíte já vermelha esconde a attributable.

### 5.2 Portão de saída — **depois de cada lote**

| Item | Exigência |
|---|---|
| H1 suíte completa | `mvn clean install -Dintegration.test.skip=false -Pintegration` → **0 falhas, 0 erros, 0 skips não-autorizados** |
| H1.2 se falhar | **PARAR.** Reportar `classe:linha` + mensagem + stack + suíte; diagnosticar causa raiz; corrigir teste **ou** código; re-rodar a suíte; `brain_store` da lição. Não avançar com falha |
| H2 | Nenhuma falha pré-existente tolerada; se o lote introduziu regressão, é bug do lote, não dívida |
| Code review | `fullstack-code-reviewer` **depois** da última mudança do lote; **zero 🔴**; 🟡 corrigidos ou justificados por escrito; máximo de 3 iterações, depois escalar |
| H4 avaliação contínua | Telas, regras de negócio, lógica, performance — toda melhoria vira ticket (P1 bug, P2 dívida técnica, P3 roadmap) |
| H5.1 encerramento de processo | Se DevTools subiu `:8080`/`:5173`: matar **por porta** (`lsof -ti :PORT` → conferir owner com `ps -o pid,command` → `kill` pelo PID), **nunca `pkill -f`**; saída do `lsof` antes e depois anexada. Se a porta pertence a outro projeto, declarar a ocupação e usar porta alternativa — derrubar stack alheio é incidente a reportar |
| H5.2 Brain | `brain_store` da lição do lote, com `scope` correto: `projetos` para o que é específico do Atlas ECM, `global` para o que é padrão de stack |
| H6 portão de conclusão | Os 7 itens do H6 conferidos, com evidência, antes de declarar o lote concluído |

### 5.3 H3 — obrigatório **apenas em L8**

Para L0–L7 o H3 é **parcialmente aplicável**: não há tela nova para percorrer, mas o backend muda o contrato
que a tela existente consome. O mínimo por lote backend, sem H3 completo:

- suíte completa (H1) — obrigatória, sempre;
- para os lotes que mudam payload consumido pelo frontend (**L1**, **L5**, **L6**): `cd frontend && npm run
  test:run` e `npm run build` (typecheck + build) verdes, **no mesmo lote**, porque a suíte frontend fixa o
  comportamento antigo e vai falhar;
- para **L5** especificamente: as fixtures de 503 do frontend (`BrowseViewListingState.spec.ts`,
  `driveErrors.spec.ts`) migram de mensagem para campo **no mesmo lote**, para não deixar a suíte frontend
  vermelha entre L5 e L8.

O H3 completo — DB wipe, fluxo de re-cadastro pela UI, Network/Console/snapshot/responsivo/a11y — é de **L8**,
e é lá que a ausência da tela de 503 vira falha de aceite, como RF-09 exige.

---

## 6. Riscos do plano

### 6.1 Os 17 riscos da SPEC, reidratados para a execução

| # | Risco (SPEC §10.1) | Como este plano o trata | Onde fica visível |
|---|---|---|---|
| R-1 | A exceção de readiness vaza para admin/não-dono | Registrada como aceita, com C-1/C-2/C-3; IT-10/IT-11 negativas e bloqueantes; **Degrau 3 é a primeira resposta** a qualquer dúvida. A recomendação do arquiteto **não** é re-sugerida | L5 |
| R-2 | O reader passa a aceitar `code = 'CUSTOM'` (o erro mais caro) | A exceção é ramo **adicional**; `RootAccessStateReader` intocado; IT-19 e IT-43 escritas **antes** do código | L5 |
| R-3 | `shareable = false` só em `replaceAll` e `EVERYONE` escapa | Com D-B a recusa é por tipo de sujeito sobre predicado derivado; IT-13/IT-44 por caso explícito | L4 |
| R-4 | A recusa grava auditoria com combinação recusada pelo CHECK | A combinação é validada contra o catálogo **antes** de implementar; IT-13 e IT-44 exigem ausência de 500 | L4 |
| R-5 | Gate verde-falso se só o pós-truncate for escrito | G-03 é classe separada, sem `@BeforeEach` troncante, com o caso `atlas-demo` | L7 |
| R-6 | A raiz reaparece por caminho novo | `ProjectionStep` como ponto único + G-04 **em L1** (não em L7) | L1 |
| R-7 | `name` derivado colide ou viola 2..120 | Regra de derivação com sufixo desambiguador; UT-06 e IT-16 | L3 |
| R-8 | Documento "sobe e some" por suposição errada de herança | IT-08 verifica o `DRAFT` visível ao dono; registrado no critério para o revisor não ler como bug | L3 |
| R-9 | A tela de 503 não entra e o usuário perde a pista | RF-09 obrigatório; e o achado de L8 mostra que a tela **já existe** — o risco residual é a **incoerência de detecção** (mensagem vs campo), tratada em L5+L8 | L5, L8 |
| R-10 | Orçamento de projeção com 1 candidato a mais | Ordem total `(depth, name, id)` preservada; IT-20 continua fail-closed | L1, L5 |
| R-11 | Falsa sensação de cobertura: a suíte de leitura daria verde sobre INV-02 quebrado | **Estruturalmente tratado**: §4 separa teste de escrita de teste de leitura, IT-48 entra **primeiro** na lista de L4, e o gate de release carrega a advertência de que IT-05/IT-06 não são prova de isolamento | L4, L7 |
| R-12 | Veto escrito num só caminho, caminho novo o contorna | Com D-A o VETO-1 tem **um** escritor, o que elimina a classe para herança; **para RF-07 a classe permanece** (o `replaceAll` tem de consultar o predicado), e é por isso que G-06 é entregue **em L4**, junto do veto | L4 |
| R-13 | Veto implementado como endurecimento de guarda e depois rearranjado | Negação explícita, simétrica a `ROOT_IMMUTABLE`; UT-10/UT-11 provam que o resultado não muda com estágio nem com `@HasPermission` | L4 |
| R-14 | Veto excessivo (bloqueia subpasta interna ou o onboarding) | VETO-3 como requisito positivo com IT própria; exclusão do caminho de provisionamento escrita **no RF-12** | L4, L3 |
| R-15 | Segunda raiz representável | Fechado por RF-13; IT-45/46/47 obrigatórias; IT-40 sem condicionalidade | L2 |
| R-16 | O CHECK endurecido rejeita a própria raiz e derruba o tenant | IT-46 fixa explicitamente que a raiz continua válida e que a criação de tenant segue funcionando; reversão sem perda nomeada | L2 |
| R-17 | O veto de VETO-1 na camada errada | **Fechado por D-A** (forma 1, ponto nomeado) + proibição nominal de `FolderServiceImpl` + IT-48 como prova de residência + code review com verificação nominal | L4 |

### 6.2 Riscos que decorrem **da ordem escolhida** (não existem na SPEC)

| # | Risco da ordem | Por que a ordem provoca | Mitigação |
|---|---|---|---|
| **O-1** | **IT-48 verde com veto na camada errada** se L4 for implementado sem a IT-48 escrita | A IT-48 é a única prova de residência, e é cara de escrever (contexto Spring completo, D-D). A pressão natural é escrevê-la por último, "quando a API estiver pronta" — e nesse ponto a implementação já existe e já a molda | IT-48 é o **primeiro** artefato de L4, escrito contra a interface atual da porta (que já existe: `NodeGrantService.setInheritance`, `FolderService.move`, `NodeInheritanceReader.setInheritPermissions` **já são assinaturas existentes** — a IT pode ser escrita antes de qualquer código novo, contra o comportamento atual, e deve **falhar** antes da correção) |
| **O-2** | **Vazamento de readiness silencioso** se L5 vier antes de L4 | Com o ramo de owner ativo e os vetos ausentes, um `PUT` de herança do dono degrada a área, e **IT-10/IT-11 continuam verdes** porque medem prontidão, não escrita | Ordem fixa L4 → L5, e a trilha crítica declarada em §2.10 |
| **O-3** | **Gate que ensina a ser ignorado** se L7 rodar antes de L3 | G-01 dá vermelho falso para todo `ACTIVE` sem área pessoal, e a resposta natural do time é afrouxar o gate | L7 é o **último** lote backend; e o gate falso-vermelho é registrado como incidente de processo, não como débito a sanear |
| **O-4** | **Backfill por caminho diferente do de produção** se L2 vier antes de L3 sem teste de convergência | O script cria linha + grant; se o caminho de runtime criar algo subtly diferente, o banco tem dois dialetos de "área pessoal" | G-03 em L7 (não em L2), comparando script contra caminho de produção, com o caso `atlas-demo` |
| **O-5** | **Incompatibilidade transitória visível ao usuário** entre L1 e L6/L8 | Entre L1 e L8, a listagem devolve pastas de primeiro nível cujo `parentId` aponta para um id que ela nunca devolve | Janela **de backend**, e o consumidor é um lote posterior. Aceito conscientemente: o custo é um item de UI que não funciona direito por um período curto, e a alternativa (L1 atrasado) é a raiz visível por um período longo. Registrado como risco aceito, com mitigação: **L8 não pode atrasar mais de um ciclo** depois de L6 |
| **O-6** | **Coluna de dono com `ON DELETE SET NULL`** por conveniência, quebrando RF-10 em silêncio | `folders.created_by` já é `ON DELETE SET NULL` (D5 do ADR registra isso como o motivo de não servir), então o padrão **existe** no schema e é fácil copiar | A regra de `ON DELETE` é escrita como parte de L0, e IT-21/IT-36 em L3/L5 + IT-42 em L7 são a rede |
| **O-7** | **Churn de expectativa grande concentrado** em L5 (backend) e L8 (frontend) para a mesma mudança do envelope | O mesmo contrato muda em dois módulos, e o frontend tem dezenas de fixtures com a forma antiga | As fixtures frontend migram **em L5** (churn de teste, sem mudar comportamento de tela), e L8 muda só a leitura do campo. Assim o churn é feito uma vez |
| **O-8** | **Regressão silenciosa de `AclPageProjectionIT` e `FolderControllerIT` BDD-12** em L1 | São os dois testes que fixam o comportamento **antigo**, e a SPEC já declara que vão falhar | A atualização de expectativa éitem **escopo** de L1 e passa por revisão explícita, para que ninguém "conserte" o filtro em vez do teste |

---

## 7. Ponto de rollback por lote

| Lote | Reversão | Dimensão de dados | Observação |
|---|---|---|---|
| **L0** | Remover a migration da coluna de dono | **Zero enquanto nenhuma linha tiver a coluna preenchida** (L0 é schema puro, o backfill é L2) | Depois de L2/L3, a remoção é o **Degrau 4** da SPEC §10.2, com perda de identidade de dono. Último recurso, exige plano de restauração escrito antes |
| **L1** | Remover o predicado da projeção | Zero | **Degrau 1.** A raiz reaparece; ITs de voltam ao estado anterior |
| **L2** | Endurecimento do CHECK: migration nova que restaura a forma anterior, **sem tocar linha**, com a detecção rodada antes e a confirmação de IT-46 depois. Backfill: **desligar o script**, **não** apagar as pastas que ele criou | **Zero** no endurecimento. **Apagar as pastas do backfill é perda de dado de usuário** e é proibido | Procedimento nomeado na SPEC §10.2; reavaliar a dívida 12 depois (a checagem do gate deixa de ser dupla defesa) |
| **L3** | Desligar o consumidor novo | Zero (nenhum purge; as áreas criadas permanecem) | **Degrau 2.** INV-01 fica violada **por construção** e o gate G-01 passa a falhar nomeando — o gate **tem de continuar rodando** |
| **L4** | Reverter o código do lote | **Zero** — os vetos são fail-closed e recusam antes de escrever; as recusas de RF-07 também não gravam | Reverter **reabre B-1 e B-2**. Não é reversão por decisão de negócio; a consequência de segurança precisa ser comunicada se for feito |
| **L5** | Reverter o ramo de readiness: **Degrau 3**, primeira resposta a qualquer suspeita de vazamento. Envelope: corrigir, não reverter | Zero | Reverter o ramo custa um 503 a um grupo pequeno; deixar vaza custa um tenant aberto |
| **L6** | Reverter o lote inteiro | Zero | `displayName`/`parentVisible` são additive: **não remover** em rollback de nada |
| **L7** | — | — | **Remover um gate é remover a detecção.** Se o gate dá falso positivo, corrige-se o gate. Em incidente, ele **continua rodando** |
| **L8** | Remover a entrada "Meus Documentos" e o roteamento | Zero | **Degrau 1.** Cobre R-6, R-7, R-9 |

**Ordem de decisão em incidente, consolidada:** L8 (degrau de exibição) → L3 (degrau de provisão) → L5
(degrau de readiness) →, só com plano escrito, L2 (degrau de CHECK, sem perda) e L0 (degrau de coluna, com
perda). L4 e L7 não têm rollback próprio: L4 se reverte por incidente da própria correção, e L7 é detector.

---

## 8. Pendências que **não** são deste PLAN

**Nenhuma delas bloqueia este PLAN. As três primeiras bloqueiam produção.**

| # | Pendência | Quem resolve | Bloqueia |
|---|---|---|---|
| 1 | 🔴 **DONO DE PRODUTO nomeado** para a retenção/purga da área pessoal de membership `REMOVED` (Q-5 = SOBREVIVE) | Produto | **Produção.** Não bloqueia merge. A decisão técnica está tomada e testada (IT-21, IT-36); o que falta é o **nome** |
| 2 | **Nome e versão das migrations** (coluna de dono, backfill, RF-13) | Implementação, no momento da escrita | **Runbook de produção.** O padrão, a ordem e a justificativa do número estão em D-C; a data é a da implementação e é `[A CONFIRMAR]` |
| 3 | **Nome da coluna de dono** em `folders` | Implementação, contra `FolderEntity`/VO reais | Não bloqueia nada; o nome de trabalho do ADR é `owner_company_user_id`, que precisa ser confirmado contra a nomenclatura já adotada em `document/impl` e **não** inventado |
| 4 | **Correção do `ADR-022` em dois pontos** (a garantia citada como dada é falsa; e ela volta a ser verdadeira **por migration**, não por restrição já existente) | Arquiteto | **Pré-requisito de RF-13** por decisão da SPEC §9 item 11. Não é trabalho de PLAN, e o ADR **não** foi editado aqui |
| 5 | **Forma literal do CHECK endurecido** | Implementação | Nada. A SPEC fixa o **efeito** (INV-19); a redação é confirmada contra a forma vigente no schema no momento de escrever a migration. A disjunção de dono **opcional** (`owner IS NOT NULL ⇒ code = 'CUSTOM'` **e** `⇒ parent_id` = raiz da mesma empresa) fica **fora**: uma `CHECK` não expressa referência a outra linha, e o vínculo pai-da-mesma-empresa é dívida 13, detectada por IT-49 e não impedida |
| 6 | **Status do `shareable` alvo** (403 vs 400 de contrato) | Implementação | Nada — o caminho é **teoricamente inalcançável** nesta entrega, porque Q-4 é permanente e não existe endpoint que produza a transição. Definir o registro de status sem criar endpoint para produzi-lo |
| 7 | **Rótulo exibido e chave de i18n** | UX + frontend | Nada no backend. `displayName` é o campo de contrato |
| 8 | **Local físico da regra de derivação do `name`** (VO `Folder`, `api` do domínio, ou componente dedicado em `impl`) | Implementação | Nada. O comportamento é coberto por UT-06 e IT-16 independentemente do lugar |
| 9 | **Estágio de permissão do ambiente alvo** | Operação | Nada na arquitetura. **O que a SPEC já fixa, e que independe da resposta:** IT-33 e IT-34 têm de rodar explicitamente com `ATLAS_ACL_L1_STAGE=B`, e o motivo não é provar *reachability* — é provar que o veto **não depende** do estágio |
| 10 | **Texto da tela de 503 nomeia a causa interna** ("a pasta raiz desta empresa não foi criada", `pt-BR.ts:754`) | Produto + UX, em L8 | Nada. C-6 proíbe a distinção de causa no **corpo** da API, e o corpo vai ficar neutro; o texto de tela é decisão de produto e fica registrado como tal |
| 11 | **Dívidas 10, 11, 12 e 13** | Arquitetura | Nada nesta entrega. Registradas como dívida viva: a dívida 10 muda de forma com D-B (`shareable = true` exigiria mecânica de não-compartilhável que não existe), a 11 é a exposição do veto como negação em código, a 12 é a redundância do gate para a exclusividade de pai nulo, a 13 é o pai cross-tenant detectável e não impeditível |

---

## 9. Esforço estimado

**Complexidade relativa.** P = mudança localizada, um lote, sem harness novo. M = mudança com harness novo,
migration, ou área de gate. G = mudança transacional, de segurança ou de contrato, com IT que reprova
classe de defeito e code review com verificação nominal.

| Lote | Esforço | O que domina |
|---|---|---|
| L0 | **P** | Uma migration aditiva, um campo em entity/VO, um gate que já existe |
| L1 | **P** | Um predicado em um ponto, mais atualização de expectativa em dois testes existentes |
| L2 | **M** | Duas migrations, uma delas com fail-closed sobre dado violador, e um harness de execução de migration real (IT-47) |
| L3 | **G** | Malha transacional em três lugares (publicação, consumo idempotente, grant), regra de derivação, e quatro produtores que precisam ser cobertos por um helper só |
| L4 | **G** | Três negações de domínio em dois módulos, auditoria com CHECK, e a IT-48 — harness novo com contexto Spring completo |
| L5 | **G** | Uma invariante de segurança com três negativos obrigatórios, mais a extensão de contrato de erro em dois lançadores e a quebra de um contrato consumido pelo frontend |
| L6 | **P** | Dois campos additive e três testes |
| L7 | **M** | Três classes de gate, uma delas sem `@BeforeEach` troncante, com reescrita por D-B |
| L8 | **G** | Duas telas, um contrato novo (`displayName`/`parentVisible`), controles ausentes, e o H3 completo |

**Leitura do perfil.** A entrega é **G-heavy nos quatro lotes de segurança e transacionalidade** (L3, L4, L5,
L8) e **P-heavy nos dois de exibição e contrato** (L1, L6). Isso é o reflexo direto da mudança de perfil do
pedido: o diff visível ao usuário é pequeno, e a parte cara é o que impede o usuário de desligar o isolamento
com dois `PUT`/`POST`. **A ordem não pode ser invertida paraeconomizar tempo nos lotes G** — L4 → L5 é a
trilha crítica, e é nela que os riscos O-1 e O-2 moram.

---

## 10. Rastreabilidade deste PLAN para a SPEC

| Elemento da SPEC | Onde este PLAN o trata |
|---|---|
| RF-01..RF-13 | §3.1, com lote primário e artefatos de teste; nenhum sem lote |
| INV-01..INV-19 + INV-03b | §3.5, com lote que a torna verdadeira e teste que a fixa |
| IT-01..IT-50 | §3.2, lote primário por IT; nenhuma órfã |
| UT-01..UT-11 | §3.3 |
| G-01..G-06 | §3.4, com a razão de cada um não esperar L7 |
| M-01..M-32 | Distribuídos por lote em §2; **M-32 inaplicável** por D-A; M-12 reescrito por D-B; M-19 resolvido por D-E |
| R-1..R-17 | §6.1, reidratados; R-17 fechado por D-A |
| Dívidas 1..13 | §8, com a 10 reescrita por D-B |
| Q-1..Q-8, D6, C-4, B-1, B-2 | §0, como fechados, não reabertos |
| §9 item 5 (dono de produto) | §8, item 1 |
| §9 item 10 (estágio) | §8, item 9 |
| §9 item 11 (correção do ADR) | §8, item 4 |
| §9 item 12 (forma do VETO-1) | **D-A** |
| §9 itens 1, 2, 3, 4 | §8, itens 3, 8, 6, 7 |
| §10.1 rollback (4 degraus + reversão de M-31) | §7, por lote, e D-C para a reversão sem perda |
| §10.2 pós-rollback obrigatório | §7, L6 (`displayName`/`parentVisible` não removidos) e L7 (gate não removido) |
| §11 Delta Specs | Fora do escopo do PLAN; a entrada de Delta Specs é criada em `TASKS.md` do batch de implementação |

**Arquivos que este PLAN não toca, por instrução:** `SPEC-022`, `ADR-022`, os três pareceres,
`.agents/rules/` e `workflow-state.json`. Este PLAN é o único arquivo gravado.
