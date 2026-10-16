# REVIEW-SECURITY — `l1-stage-b-default`

> **Revisor**: sessão independente do autor (`architect`). Não participei da redação da SPEC, do
> PROPOSAL, do PRD, do RESEARCH nem do ADR.
> **Escopo**: threat modeling da mudança de autorização (virar o default de `atlas.acl.l1.stage` para
> `B`), na fase de SPEC — alinhado a `.agents/skills/security-review/SKILL.md` (Fase 1) e às regras do
> projeto (`.agents/rules/backend-coding-standards.md` → ver §8 "não verificado", item 9, sobre
> `security-standard.md`, que **não existe** em `.agents/rules/`).
> **Método**: a prova da pergunta obrigatória foi feita **por varredura do código real**
> (`backend/**`), não pela leitura da SPEC. Cada linha abaixo tem arquivo e linha.
> **Nada foi alterado** — nem a SPEC, nem o código (constraints da tarefa).

---

## 1. Veredito

**APROVADO COM RESSALVAS** — 🔴 0 · 🟡 4 · 🟢 1.

A pergunta obrigatória tem resposta **negativa com prova completa**: **nenhum** dos 12 endpoints que
consomem `FOLDER_WRITE`/`FOLDER_MOVE`/`DOCUMENT_WRITE` depende apenas do L1 — todos passam por decisão
de nó (L2). A composição com o estado intermediário (tenant sem raiz / sem ACL) **falha fechada**. As
ressalvas não são buracos de autorização: são (a) alcance novo para 6 endpoints de **gestão de ACL** que
a SPEC nega em prosa, (b) um caso de mascaramento de teste em que a camada que recusa muda
silenciosamente, e (c) um detector de teste negativo que não é suficiente como está formulado. Nenhuma
delas é explorável por si só; todas são declaráveis/corrigíveis na SPEC.

---

## 2. Pergunta obrigatória — "existe endpoint cuja barreira seja APENAS o L1?"

**Resposta: NÃO existe, e isto está provado por enumeração dos consumidores dos três códigos.**

Varredura: `grep -rn 'HasPermission("FOLDER_WRITE"|"FOLDER_MOVE"|"DOCUMENT_WRITE")' backend --include='*.java'`
devolve **12 endpoints de produção** (as demais ocorrências são um teste de interceptor e um javadoc).
Para cada um, a incidência do L2:

| # | Endpoint | L1 (`@HasPermission`) | Onde o L2 incide |
|---|---|---|---|
| 1 | `POST /internal/folders` | `FolderControllerV1.java:60` | `FolderServiceImpl.java:181-183` — `loadRoot` + `requireFolder(..., WRITE)` no nó pai (a raiz quando `parentId=null`) |
| 2 | `PUT /internal/folders/{id}` (rename) | `FolderControllerV1.java:125` | `FolderServiceImpl.java:236-237` — `requireFolder(..., WRITE)` antes de `requirePersonalFolderMutable` |
| 3 | `POST /internal/folders/{id}/move` | `FolderControllerV1.java:143` | `FolderServiceImpl.java:496-497` (origem) **e** `506-507` (destino) — dois `requireFolder(..., WRITE)` |
| 4 | `PUT /internal/folders/{id}/permissions` | `NodePermissionController.java:66` | `PermissionEndpointSupport.java:74-76` → `PermissionApplicationServiceImpl.java:155` → `AclManageGuard.java:63-75` (`MANAGE`) |
| 5 | `PUT /internal/folders/{id}/permissions/inheritance` | `NodePermissionController.java:84` | `NodeGrantServiceImpl.java:142` → `manageGuard.requireManage` (+ `:171-172`, MANAGE no pai) |
| 6 | `DELETE /internal/folders/{id}/permissions/{grantId}` | `NodePermissionController.java:100` | `PermissionApplicationServiceImpl.java:231` → `requireManage` |
| 7 | `POST /internal/documents` (multipart) | `DocumentControllerV1.java:74` | `DocumentServiceImpl.java:170` — `requireFolderNode(..., WRITE)` na pasta pai |
| 8 | `PUT /internal/documents/{id}` | `DocumentControllerV1.java:148` | `DocumentServiceImpl.java:273` — `requireDocument(..., WRITE)` |
| 9 | `POST /internal/documents/{documentId}/versions` (multipart) | `DocumentVersionControllerV1.java:55` | `DocumentVersionServiceImpl.java:104` (e `:165`, `:259`) — `requireDocument(..., WRITE)` |
| 10 | `PUT /internal/documents/{id}/permissions` | `DocumentPermissionController.java:66` | `PermissionApplicationServiceImpl.java:155` → `requireManage` (`MANAGE`) |
| 11 | `PUT /internal/documents/{id}/permissions/inheritance` | `DocumentPermissionController.java:84` | `NodeGrantServiceImpl.java:142` → `requireManage` |
| 12 | `DELETE /internal/documents/{id}/permissions/{grantId}` | `DocumentPermissionController.java:100` | `PermissionApplicationServiceImpl.java:231` → `requireManage` |

Conclusão: **0 de 12** é "só-L1". Portanto, pela regra da tarefa, **não há 🔴 por este critério**.

**Nuance que a SPEC precisa declarar (não é buraco, é alcance):** nos 6 endpoints de ACL (linhas 4, 5,
6, 10, 11, 12) a barreira L1 **desaparece** com a virada e o L2 `MANAGE` passa a ser a **única**. Isso é
consequência direta de `PermissionCatalog.java:118,119,122` — os mesmos três códigos que o membro ganha
são os que guardam o `NodePermissionController`/`DocumentPermissionController`
(`NodePermissionController.java:66,84,100`; `DocumentPermissionController.java:66,84,100`). Ver SEC-01.

---

## 3. Achados

### 🟡 SEC-01 — a virada habilita, para o membro, 6 endpoints de **gestão de ACL** que a SPEC apresenta como "nunca de gestão"

- **Local**: `.spec/backend/l1-stage-b-default/SPEC.md:94-108` (tabela RBAC + parágrafo `:106-108`) ·
  `SPEC.md:695-696` (§13 item 2) · `SPEC.md:263` (SR-07) ·
  `backend/access-control/web/internal/src/main/java/br/com/fusionlf/ecm/accesscontrol/web/internal/controller/NodePermissionController.java:66,84,100` ·
  `backend/access-control/web/internal/src/main/java/br/com/fusionlf/ecm/accesscontrol/web/internal/controller/DocumentPermissionController.java:66,84,100`
- **Problema**: a SPEC diz textualmente que os três códigos concedidos "são **de escrita de conteúdo**,
  nunca de **gestão**" (`SPEC.md:106`) e que o membro "não ganha gestão" (§13 item 2). Contra o código,
  os três códigos guardam **também** as rotas de gestão de grants (P2/P3/P4 e P6/P7/P8). Hoje o membro
  não as alcança porque o L1 nega (`PermissionCatalog.java:118,119,122` sem `stageB`); depois da virada
  ele as alcança, e a decisão passa a ser só do L2 `MANAGE` (`AclManageGuard.java:63-75`) — que ele
  **tem** nos nós que ele mesmo cria, por posse pré-existente
  (`FolderServiceImpl.java:211` + `autoGrantCreator` `:963-970` → `NodeGrantServiceImpl.java:208-232`,
  `ensureCreatorManage` grava `level = MANAGE`), e nos nós em que um admin lhe concedeu MANAGE.
  Reconheço que isto é semântica normal de `MANAGE` (nível 4 = gerir permissões,
  `PermissionLevel.java:11-14`) e que o ADR-024 não é violado; mas o **delta declarado** da onda está
  incompleto: o texto fala de "escrita de conteúdo" e o efeito real é "escrita de conteúdo **+** gestão
  de grants nos nós onde já há MANAGE de L2".
- **Impacto**: um leitor de risco (produto, auditoria) conclui da SPEC que a exposição nova é só de
  conteúdo. Um membro com MANAGE concedido por admin passa a poder reescrever a ACL do nó (conceder a
  terceiros, ligar `EVERYONE` com `confirmPublicExposure`) sem passar por admin — antes, o L1 barrava.
  Não há escalação acima do que o L2 já autoriza, e o veto de área pessoal continua:
  a recusa de compartilhamento é tratada como **403** (`GlobalExceptionHandler.java:167-170`,
  `PersonalFolderNotShareableException`) e o não-dono recebe **404** anti-oracle
  (`AclManageGuard.java:63-75`). O ponto de lançamento desse veto no serviço de escrita de ACL está
  declarado como não lido por inteiro em §8, item 3.
- **Correção sugerida**: acrescentar às tabelas de `SPEC.md:94-108` e ao §13 uma linha explícita
  ("endpoints de gestão de grants ficam alcançáveis onde o L2 concede MANAGE — 6 rotas"), decidir se
  isso é aceito (com o registro do dono) e cobrir por prova: um caso no IT novo em que um membro com
  MANAGE de posse no nó criado **usa** uma das rotas de ACL (200), e outro em que um membro **sem**
  MANAGE recebe 404/403 anti-oracle.

### 🟡 SEC-02 — mascaramento de teste: 4 asserções de `AclSecuritySweepIT` mudam de camada e continuam verdes, e 2 testes irmãos quebram

- **Local**: `.spec/backend/l1-stage-b-default/SPEC.md:427` (§9.6, "Intocados") ·
  `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/AclSecuritySweepIT.java:186-190` (javadoc),
  `:196-199`, `:206-209`, `:214-215`, `:218-219` (refusals), `:97-100` (status set), `:231-233` (token de membro) ·
  `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/DeniedResponseProjectionIT.java:93-104` ·
  `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclHttpContractIT.java:248-253`
- **Problema**: o javadoc de `AclSecuritySweepIT:186-190` afirma que "o token de membro **não tem
  MANAGE** na pasta do fixture, então **toda** rota de ACL o recusa **no L2**". Isso **não** é verdade
  hoje para as rotas de escrita: o membro não tem `FOLDER_WRITE`/`DOCUMENT_WRITE` no L1 e a recusa vem
  do L1 (`PermissionInterceptor.java:55-65`, corpo fechado `:95`). Depois da virada a frase passa a ser
  verdadeira — 4 refusals (`:196-199` folders.replace, `:206-209` replace sem chave, `:214-215`
  folders.inheritance, `:218-219` folders.delete) trocam de camada de L1 para L2. Como o sweep só exige
  `status ∈ {400,401,403,404,409,422,503}` (`:97-100`) e corpo fechado, ele **continua verde** com
  significados diferentes — teste verde que deixa de provar o que provava.
  Pior: os dois irmãos que **afirmam 403 explicitamente** não sobrevivem — em
  `DeniedResponseProjectionIT.java:93-104` e `AclHttpContractIT.java:248-253` o membro não tem `READ`
  no `FIXTURE_FOLDER` (`AbstractIT.java:161-163` concede só `MANAGE` ao admin no root, `:231-238`; e
  `READ` no documento DRAFT ao membro), então `AclManageGuard.java:71-73` responde **404 anti-oracle** e
  a asserção `isForbidden()` falha. (Detalhe completo em `REVIEW-SPEC.md` RED-02.)
- **Impacto**: a superfície de prova anti-oracle/anti-PII (`SEC-19`) muda de camada sem que a SPEC
  mande ninguém olhar; a correção "natural" (afrouxar para `is4xxClientError()`) apaga a prova da
  projeção do 403 do L1 — que é justamente o contrato que o ADR §2-c quer preservar.
- **Correção sugerida**: (a) exigir na SPEC a atualização do javadoc de `AclSecuritySweepIT:186-190`
  para dizer a camada real em cada estágio; (b) fixar `@TestPropertySource(properties = "atlas.acl.l1.stage=A")`
  em `DeniedResponseProjectionIT` e `AclHttpContractIT` (o sujeito deles **é** a recusa do L1, e a regra
  do ADR §3.6 admite override forçando `A`); (c) opcionalmente, uma asserção de proveniência no sweep
  (mesma rota, dois estágios, dois status) para que a troca de camada nunca volte a ser silenciosa.

### 🟡 SEC-03 — o caso negativo (`T3-04`) pode rebaixar a classe inteira para o estágio `A`, e o detector negativo prescrito em `T3-03` não é suficiente

- **Local**: `.spec/backend/l1-stage-b-default/SPEC.md:318` (T3-03, alíneas (a) e (c)) ·
  `SPEC.md:319` (T3-04, "na mesma classe") · `SPEC.md:410-416` (§9.5, mecânica de dois contextos) ·
  `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/interceptor/PermissionInterceptor.java:92,95`
- **Problema**:
  1. `T3-04` diz "na **mesma classe**", com `@Nested` apresentado como "o padrão do projeto"
     (`AclPerformanceIT.java:251-252` — precedente real, conferido). Mas nada na SPEC **proíbe** a forma
     de anotação **de classe**. Se `atlas.acl.l1.stage=A` for posto no nível da classe, **toda** a
     `L1EnforcementIT` roda em `A`: o caso reescrito de `T3-03` volta a receber 403 do L1 e o
     `@DisplayName` "prova que o L1 não nega sob o default" vira mentira — com a suíte **verde**. O probe
     de código desconhecido (`:148-155`) continuaria passando (é independente do estágio, `:47` +
     `PermissionCatalog.java:56-57`), o que elimina o sinal de alarme.
  2. O detector de `T3-03(c)` é a **ausência** da linha `log.warn` de `PermissionInterceptor.java:92`,
     capturada por `ListAppender`. Ausência de log é detector **negativo**: ele não distingue "o L1
     aprovou" de "o interceptor não foi alcançado/registrado", nem de "o nível de log foi alterado". O
     discriminador **positivo** existe e é o corpo literal do deny, `PermissionInterceptor.java:95`
     (`{"message":"Forbidden: authentication required","status":403}`).
  3. A alínea `(a)` ("status fixado ao **valor observado**", candidatos `400` ou guard de tenant)
     permitiria pinar **403** — e aí o caso passaria a ser tautologia do comportamento antigo, com o
     `ListAppender` como única (e fraca) evidência.
- **Impacto**: risco de a onda declarar "provado que o L1 não nega sob o default" sem ter provado nada.
- **Correção sugerida**: proibir explicitamente o `@TestPropertySource` **de classe** em
  `L1EnforcementIT` (só `@Nested`/método) e acrescentar a asserção positiva: o corpo da resposta **não**
  é o literal de deny do L1 (`PermissionInterceptor.java:95`) e o status observado **não é 403** (se for,
  o caso não prova a virada e deve ser reescrito). Manter o `ListAppender` como evidência complementar,
  não como prova principal.

### 🟡 SEC-04 — estado intermediário (raiz/ACL não provisionada) falha fechado, mas o status que o membro passa a ver não é o que a pergunta sugere, e não há prova disso no §9

- **Local**: `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/FolderServiceImpl.java:181` (ordem: raiz antes do ACL) e `:635-637` (`loadRoot` → `ROOT_MISSING`) ·
  `backend/commons/api/src/main/java/br/com/fusionlf/ecm/commons/api/exceptions/RootRepairRequiredException.java:68-69` (503) ·
  `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/service/AclGateImpl.java:87-90` (404), `:146-151` (503), `:168-172` (404) ·
  `backend/document/impl/.../FolderServiceImpl.java:1056-1060` (503) ·
  `.spec/backend/l1-stage-b-default/SPEC.md:963-976` (§16.2, sem caso para este estado)
- **Problema**: sim, **existe** a janela (membro `ACTIVE` num tenant cuja raiz/ACL ainda não está
  provisionada), e a composição **falha fechada**, mas com um status diferente do que "403/404" sugere:
  - raiz ausente ⇒ `FolderServiceImpl.java:635-637` lança `RootRepairRequiredException(ROOT_MISSING)` ⇒
    **503** `{code: ROOT_REPAIR_REQUIRED, reason: ROOT_MISSING, message, status: 503}`
    (`RootRepairRequiredException.java:68-69` + `GlobalExceptionHandler.java:202-220`). A checagem de
    raiz (`:181`) acontece **antes** do `requireFolder` (`:182-183`), logo o L2 nem é avaliado;
  - raiz presente e sem grant/baseline ⇒ `AclGateImpl.java:87-90` ⇒ **404** anti-oracle
    (`TenantResourceNotFoundException.java:18`);
  - flag de enforcement fora, ou dependência de ACL indisponível ⇒ `AclGateImpl.java:146-151` e
    `FolderServiceImpl.java:1056-1060` ⇒ **503**.
  Nenhum caminho escreve nada e nenhum vaza existência (corpo anti-oracle fechado) — **fail-closed
  confirmado**. O que **não** está declarado é que, sob `B`, o membro deixa de ver 403 e passa a ver
  **503** nesse estado (hoje quem vê 503 ali é o admin, porque o membro é barrado antes pelo L1). A SPEC
  não tem caso de teste para isso em §9 e a UI do membro passa a poder exibir 503 onde exibia 403.
- **Impacto**: baixo em segurança (fecha em vez de abrir); alto em contrato de resposta e em suporte —
  um 503 sugere indisponibilidade e é o único status que o membro não tinha antes.
- **Correção sugerida**: declarar na SPEC (em §7.2/§9) que, sem raiz, a resposta sob `B` é `503`
  `ROOT_REPAIR_REQUIRED` e não 403; acrescentar um caso no IT novo ("membro ativo, tenant sem raiz ⇒ 503
  e **zero** escrita") para que a composição fique provada e não apenas declarada.

---

## 4. Verificações que fiz e que sustentam o veredito (com evidência)

### 4.1 Fail-closed preservado nos dois estágios — ✅ (nenhum achado)
- Código desconhecido ⇒ 403 independentemente do estágio: `PermissionInterceptor.java:55-60` nega por
  `evaluator.isKnownCode(code)`; `PermissionEvaluator.java:18-20` delega a
  `PermissionCatalog.isKnownCode` (`PermissionCatalog.java:56-57`), que consulta as **chaves** do mapa;
  `buildCatalog` (`PermissionCatalog.java:84`) inclui os 27 códigos nos dois ramos — a única diferença
  entre estágios está em `:118,119,122` (`grep -n "stageB" PermissionCatalog.java` → apenas 84, 118,
  119, 122). Logo o probe `/l1-probe/unknown-code`
  (`L1EnforcementIT.java:42-51`, `:148-155`) **não** é enfraquecido por nenhum dos testes novos: ele é
  outro método da mesma classe e cada `@TestPropertySource` (de classe aninhada ou de método) cria
  contexto próprio, sem afetar os irmãos. ⚠️ Exceção: se `T3-04` for implementado com anotação de
  **classe**, o efeito sobre a classe é outro — ver SEC-03.
- Valor de estágio inválido continua caindo no restritivo: `PermissionCatalog.java:31-32`
  (`"B".equals(...)`; qualquer outra coisa ⇒ catálogo de `A`).

### 4.2 Remoção da constante `STAGE_B_MEMBER_WRITE` — ✅ nenhuma referência de código (cláusula de contenção NÃO acionada)
Saída do meu `grep` (repositório inteiro, sem `target/` e `/.git`; saída **condensada por arquivo**,
com os números de linha exatos, para caber no relatório — não há omissão de arquivo):

```
$ grep -rn "STAGE_B_MEMBER_WRITE" . --exclude-dir=target --exclude-dir=.git
./.spec/backend/l1-stage-b-default/SPEC.md:29, :277, :302, :935, :971   (SPEC)
./.spec/backend/l1-stage-b-default/PROPOSAL.md:48, :89, :90, :207       (PROPOSAL)
./.spec/prd/prd-habilitacao-acl-l1/RESEARCH.md:36, :87                  (RESEARCH)
./.spec/prd/prd-habilitacao-acl-l1/ADRs/ADR-001-.../ADR.md:9, :34, :97, :99, :101
./workflow-state.json:967, :985                                         (estado)
./backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalog.java:24
$ grep -rn "STAGE_B_MEMBER_WRITE" backend/*/*/src
backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalog.java:24:    private static final Set<String> STAGE_B_MEMBER_WRITE = Set.of(
```

Única ocorrência em código = **a própria declaração** (`PermissionCatalog.java:24`); nenhum *test* a
referencia. A remoção é neutra: `grep -n "stageB"` mostra que ela não participa da construção do
catálogo (só `:84,118,119,122`). **Ressalva de redação** (não de segurança): o critério "grep **vazio
antes** e depois" (`SPEC.md:277`, `SPEC.md:971`, `PROPOSAL.md:207`) é falso para o "antes" — ver
`REVIEW-SPEC.md` ATT-01.
Como não há referência, o resultado é o esperado e **não** há 🔴 aqui.

### 4.3 Composição com ADR-024 — ✅ escrita não vira MANAGE; veto de área pessoal nos dois estágios
- A virada concede **códigos L1** que mapeiam para o nível `WRITE` do L2 (`PermissionLevel.java:11-14`:
  `READ(1) < WRITE(2) < DELETE(3) < MANAGE(4)`), e a raiz só oferece `WRITE` pelo baseline
  (`ROOT_BASELINE`, nível 2). Não há caminho em que o L1 conceda `MANAGE`: não existe código `MANAGE`
  no catálogo (`PermissionCatalog.java:84-135`) e `grantsRole` opera por código.
- `MANAGE` de posse vem de `ensureCreatorManage` (`NodeGrantServiceImpl.java:208-232`) — pré-existente,
  acionado por `FolderServiceImpl.java:211`, sem dependência do estágio. Não é "write virando MANAGE".
- Baseline **node-local** confirmado no código:
  `NodePermissionResolver.java:86-88` (javadoc do ADR-024) e `:93-104` (`isTarget = nodeId.equals(targetId)`
  + `if (grant.getGrantOrigin() == GrantOrigin.ROOT_BASELINE && !isTarget) continue`).
- Veto de área pessoal ativo **nos dois** estágios: `FolderServiceImpl.java:912-921`
  (`requirePersonalFolderMutable` / `requirePersonalFolderNotMoved`, que rodam **depois** do
  `requireFolder(..., WRITE)` para que o não-dono receba 404 e não a existência do nó) e o veto de
  compartilhamento no caminho de grants (`PersonalFolderNotShareableException` tratada em
  `GlobalExceptionHandler.java:167-170`, 403; herança ⇒ 422 em `:175-179`). Nada nessa cadeia consulta
  `atlas.acl.l1.stage`.
- Consequência verificada: a virada **não** transforma escrita em MANAGE e **não** afeta o veto.

### 4.4 Isolamento por tenant — ✅ as provas nomeadas existem no repositório
- `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/TenantScopedRouteSweepIT.java`
  existe; o javadoc está em `:18-24` e a allowlist em `:31-36` (a SPEC cita `:18-23` e `:31-36` —
  confere).
- `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/TenantIsolationACLIT.java`
  existe; o javadoc que declara "every ACL read and write" escopado por `company_id` está em `:20-27`
  (a SPEC cita `:20-27` — confere).
- O L2 carrega o escopo sempre: `AclGateImpl.java:168-172` recusa sujeito sem tenant; `:87-90` recusa
  nível abaixo de `READ` como **404** (anti-oracle); `AclManageGuard.java:71-73` recusa nó de outro
  tenant como 404. A virada não adiciona caminho por tenant (`SPEC.md:605-612`, correto).

### 4.5 Linha de log de boot — ✅ a SPEC **fecha** explicitamente a divulgação de informação
- Conteúdo restrito a nome de propriedade + enum `A|B`, sem segredo/PII: `SPEC.md:114-116` e o contrato
  de `SPEC.md:337-342`. Nível `INFO` e emissão única por contexto: `SR-10` (`SPEC.md:266`) + §9.4
  (`SPEC.md:334-336`).
- Superfície nova **proibida**: `SPEC.md:123-126` ("Não se cria endpoint REST, `@Component` de actuator,
  indicador de saúde novo, nem se amplia `management.endpoints.web.exposure.include` (segue `health`,
  `application.properties:28`)") e `SPEC.md:701-703` (§13 item 5). Verifiquei os valores:
  `application.properties:26` = `atlas.acl.l1.stage=${ATLAS_ACL_L1_STAGE:A}` e `:28` =
  `management.endpoints.web.exposure.include=health`; `aclReadiness` deriva de outro parâmetro
  (`AclReadinessHealthIndicator.java:11` = `atlas.acl.enforcement.enabled`), intocado.
- Ou seja: **não** há vazamento do valor de configuração em resposta de erro, header ou corpo previsto
  pela SPEC; não abro achado aqui. (Sugestão em SEC-05.)

---

## 5. Threat model (STRIDE) da mudança

| Ameaça | Fluxo | Risco | Mitigação verificada |
|---|---|---|---|
| **Elevation of Privilege** | membro passa a alcançar 6 rotas de gestão de ACL | Médio | L2 `MANAGE` é a barreira (`AclManageGuard.java:63-75`; `PermissionApplicationServiceImpl.java:155,231`; `NodeGrantServiceImpl.java:98,142`); não-dono ⇒ 404 anti-oracle (`:71-73`). **Mas o alcance novo não está declarado** — SEC-01 |
| **Elevation of Privilege** | escrita do membro em nó sem grant | Baixo | `requireFolder`/`requireDocument(..., WRITE)` (`FolderServiceImpl.java:182,237,497,507`; `DocumentServiceImpl.java:170,273`) ⇒ 404 |
| **Elevation via `MANAGE`** | membro obter gestão | Muito baixo | não existe código `MANAGE`; posse é pré-existente (`NodeGrantServiceImpl.java:208-232`) |
| **Information Disclosure** | nova linha de log | Baixo | só nome de propriedade + `A|B` (`SPEC.md:114-116`); nenhuma superfície de resposta nova (`SPEC.md:123-126`) |
| **Information Disclosure** | 403/404 sob `B` | Baixo | corpo anti-oracle fechado nos dois caminhos (`PermissionInterceptor.java:95`; `AclManageGuard.java:71-73`); sweep `SEC-19` é gate (`SPEC.md:121-122`) |
| **Tampering** | ACL de área pessoal | Baixo | veto dono-only mantido (`FolderServiceImpl.java:912-921`; 403/422 em `GlobalExceptionHandler.java:167-179`) nos dois estágios |
| **Denial of Service** | criação na raiz agora alcançável pelo membro | Baixo | quota/rate-limit pré-existentes no caminho (`FolderServiceImpl.java:184-189` → `RootFolderCreationGuard`), agora exercitados por membro (o IT de quota usa fixture admin, `SPEC.md:426`) |
| **Repudiation** | ações de escrita do membro | Baixo | logs de ação já existem (`FolderServiceImpl.java:215-216`, `:253`) e o audit de ACL não é tocado |
| **Spoofing** | — | n/a | autenticação/JWT/claims intocados (`SPEC.md:79-83`) |

---

## 6. Sugestão (🟢)

- 🟢 **SEC-05** — fechar por asserção o que hoje só está fechado por inspeção: o §16.2 (`SPEC.md:963-976`)
  não inclui nenhuma verificação de que o valor de `atlas.acl.l1.stage` **não** aparece em resposta de
  erro/header/corpo. Hoje isso é consequência de "não criar superfície nova" (`SPEC.md:123-126`), que é
  verificado por inspeção de diff (`SR-11`, `SPEC.md:267`). Um item de gate do tipo "nenhuma rota nova
  contém `stage`, e nenhum handler ecoa a propriedade" custa uma linha e transforma inspeção em prova.

---

## 7. Resumo por severidade

| Severidade | Qtd | Itens |
|---|---|---|
| 🔴 crítico | 0 | — (a pergunta do "endpoint só-L1" foi respondida **negativamente com prova**; ver §2) |
| 🟡 atenção | 4 | SEC-01 (alcance novo aos 6 endpoints de gestão de ACL, não declarado) · SEC-02 (mascaramento: camada da recusa muda em `AclSecuritySweepIT`, e 2 ITs irmãos quebram) · SEC-03 (`T3-04` pode rebaixar a classe para `A`; detector negativo insuficiente) · SEC-04 (estado intermediário fecha em **503**, não em 403/404, e sem prova no §9) |
| 🟢 sugestão | 1 | SEC-05 (provar que o valor do estágio não vaza em resposta) |

---

## 8. O que eu NÃO consegui verificar

1. **Não executei nada.** Não subi a aplicação, não rodei `mvn`, não fiz uma única chamada HTTP. Toda a
   prova do §2 é **estática** (leitura da cadeia controller → support → application service →
   `AclManageGuard`/`AclGate` → resolver). A conclusão "o L2 incide em todos os 12 endpoints" está
   fundada em código lido, não em comportamento observado.
2. **Não verifiquei dinamicamente** que o membro sob `B` recebe 404 (e não 200) em
   `DeniedResponseProjectionIT`/`AclHttpContractIT`: a previsão vem de `AclManageGuard.java:63-75` +
   do fixture (`AbstractIT.java:161-163`); não houve execução.
3. **Não verifiquei os ramos de veto de área pessoal** além do que li: em particular o caminho
   "dono concedendo a terceiro ⇒ 403" e o `PERSONAL_FOLDER_*` de
   `PermissionApplicationServiceImpl.java:389-390` foram vistos em comentário/tratamento de exceção,
   não lidos por inteiro nem exercitados. Não afirmo que estão corretos por leitura completa.
4. **Não li `buildCatalog` inteiro.** Li o trecho relevante (linhas 84-135, mostrado) e confirmei por
   `grep -n "stageB"` que o estágio só afeta `:118,119,122`; **não** revi os 27 pares código×papel um a
   um para reafirmar `INV-03`/`INV-04` — isso é o que `PermissionCatalogTest` (estendido) deve provar.
5. **Não avaliei** se, além dos três códigos, alguma **outra** rota passou a ser alcançável pelo membro
   por efeito indireto (ex.: um `@HasPermission` composto, um bean validado por `grantsAny`). Fiz a
   varredura pelos três códigos, que foi o escopo da pergunta.
6. **Não verifiquei** o comportamento quando `atlas.acl.enforcement.enabled=false` de ponta a ponta:
   li o caminho que falha fechado (`AclGateImpl.java:146-151`, `FolderServiceImpl.java:1056-1060`) mas
   **não** executei `AclEnforcementDisabledFailClosedIT`.
7. **Não verifiquei** se existe, em produção, tenant com admin ativo e raiz não provisionada (a janela
   de SEC-04). Verifiquei o **código** que trata esse estado, não os **dados**.
8. **Não analisei o frontend como superfície** após a mudança (nenhum arquivo de `frontend/` foi aberto):
   não sei dizer se a UI do membro trata 503/404 de forma que não vaze detalhe do estado do tenant.
9. **`.agents/rules/security-standard.md` não existe neste repositório** (`.agents/rules/` não o
   contém; a SPEC registra o fato em `SPEC.md:684`), embora seja citado como "fonte da verdade de
   segurança" pela skill `security-review` e por `workflow-rules.md` §9. Portanto **não** reapliquei o
   checklist "zero-tolerance" da skill contra esse arquivo — usei os critérios OWASP/ASVS descritos na
   própria skill e as regras de `.agents/rules/backend-coding-standards.md`. Se existir uma versão
   canônica dele fora deste worktree, esta revisão não a viu.
10. **ASVS/OWASP formais**: não emiti percentual de cobertura de controles; a revisão é threat-model
    dirigida à mudança (L1 × L2, fail-closed, anti-oracle, tenancy), não uma auditoria ASVS do produto.
