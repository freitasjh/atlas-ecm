# BUGFIX B1 — security-login-hardening (Análise, sem código)

> **Fase**: `BugAnalysis` (B1) — **portão B1→B2**: aguarda a resposta humana a
> *"Aprova seguir para implementação?"*. **Nada foi implementado**: nenhum arquivo em `backend/`,
> `frontend/` ou `.opencode/` foi tocado nesta rodada; este documento é a única entrega.
> **Tipo**: ciclo de bugfix de `.agents/rules/workflow-rules.md` §4 (fast-track B1→B4).
> **Régua normativa**: `.agents/rules/security-standard.md` — §3.1.11 (resposta genérica ao cliente,
> anti-oracle) e §3.1.16 (evento de segurança em falha de autenticação); inventário de desvios §5
> (**D-13** 🔴 e **D-14** 🟠).
> **Proveniência**: os dois defeitos estavam absorvidos na SPEC `.spec/backend/l1-stage-b-default/` e
> foram **retirados** de lá (revisão R3) porque exigem mudar Java de produção **além** do efeito do
> default, o que excede a interface congelada do `ADR-001` — mantê-los na SPEC seria, na hora da
> correção, a mesma classe de defeito reprovada em `SEC-01` ("alcance não declarado"). O `ADR-001`
> fica **intacto**; a SPEC volta ao escopo congelado.

---

## 1. Bug

Dois defeitos de segurança na **cadeia de login** (`POST /internal/auth/login`), independentes entre si
mas no mesmo caminho de código.

### BUG-01 · metadado — **D-13** · severidade 🔴

- **Comportamento atual**: a falha de login **não gera evento de segurança**. O sucesso é registrado
  (`log.info`), todas as falhas são silenciosas para operação e para auditoria.
- **Impacto**: não existe rastro de tentativa de acesso negada. Lockout, rate limit e bloqueio de
  membership passam a ser invisíveis: um ataque de força bruta, uma enumeração de contas ou uma
  tentativa de entrada em tenant alheio **não deixam evidência** — não há como investigar
  incidente, nem correlacionar, nem alimentar detecção. O único sinal existente é um `debug` de evicção
  do serviço de tentativas (`LoginAttemptService.java:116`), que não é evento de segurança e não é
  emitido por motivo de falha.
- **Regra violada**: `security-standard.md` §3.1.16 — "login com falha, lockout, rate limit atingido e
  negação de autorização **DEVEM** ser registrados".

### BUG-02 · metadado — **D-14** · severidade 🟠

- **Comportamento atual**: a resposta de erro do login devolve **detalhe interno** ao cliente. Dois
  vazamentos distintos:
  1. estado interno da membership — `"Membership status: INACTIVE"` (nome do enum de domínio) chega no
     corpo da resposta, com status **403**;
  2. qualquer exceção inesperada é convertida em `"Login failed: " + e.getMessage()` — a mensagem da
     exceção interna entra no corpo, com status **400** (`DomainException` → `BAD_REQUEST` no
     `resolveStatus`), e a causa segue attachada à exceção, **mas nenhum componente a registra em
     log** (limite nomeado no §7.1: o `GlobalExceptionHandler` não loga e é o único advice do backend).
- **Impacto**: (a) vaza **estado interno do domínio** e a **existência/vínculo** de uma conta num
  tenant, o que num cenário de enumeração ajuda o atacante a distinguir contas existentes de
  inexistentes; (b) a mensagem propagada de exceção inesperada pode carregar detalhe de infraestrutura
  (nome de classe, SQL, caminho) para o cliente — o mesmo canal de vazamento que a revisão de segurança
  sinalizou como "resposta interna na borda".
- **Regra violada**: `security-standard.md` §3.1.11 — erro **genérico** ao cliente; detalhe apenas no
  log. Complementarmente §3.1.14 (anti-enumeração): "e-mail inexistente" e "senha incorreta" precisam
  ser **indistinguíveis** na resposta.

---

## 2. Causa raiz (arquivo:linha confirmados)

Todos os pontos abaixo foram **confirmados por leitura** nesta rodada (não são hipótese).

| # | Arquivo:linha | Evidência |
|---|---|---|
| **R-BUG-01-a** | `backend/identity/impl/src/main/java/br/com/fusionlf/ecm/identity/impl/service/AuthServiceImpl.java:99-111` | Os dois caminhos de credencial inválida — e-mail inexistente (`:99-101`) e senha incorreta (`:108-110`) — chamam `loginAttemptService.recordFailure(normalized)` e lançam `InvalidCredentialsException` **sem log**. São as falhas de maior valor de auditoria e as únicas silenciosas em par. |
| **R-BUG-01-b** | `AuthServiceImpl.java:92-93` (rate limit), `:95-96` (lockout), `:105-106` (bloqueio global), `:116-117` (membership inativa) | As outras quatro falhas também lançam sem emitir evento de segurança. |
| **R-BUG-01-c** | `AuthServiceImpl.java:130` | **Assimetria que define o defeito**: `log.info("Login success userId={} companyId={}", …)` — o sucesso é logado e a falha não. A mesma classe tem o padrão correto em metade do fluxo. |
| **R-BUG-01-d** | `backend/identity/impl/src/main/java/br/com/fusionlf/ecm/identity/impl/infra/security/LoginAttemptService.java:116` | Único log da família: `log.debug("LoginAttemptService evictExpired: size={}", …)`. É evicção de mapa, não evento de segurança; nível `debug`, sem motivo de falha. |
| **R-BUG-02-a** | `AuthServiceImpl.java:117` | `throw new TenantBlockedException("Membership status: " + resolved.getStatus())` — interpola o **enum de estado interno da membership** na mensagem que vai ao cliente (`TenantBlockedException` → **403**). |
| **R-BUG-02-b** | `AuthServiceImpl.java:135` | `throw new DomainException("Login failed: " + e.getMessage(), e)` — o *catch-all* de `Exception` (`:134`) propaga a mensagem da exceção interna para o cliente. `DomainException` → **400** (`resolveStatus`, `:326-337`). |
| **R-BUG-02-c** | `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/web/advice/GlobalExceptionHandler.java:202-205` | `handleBase`: `HttpStatus status = resolveStatus(ex)` + `body(ex.getMessage(), status.value())` — o handler devolve `ex.getMessage()` **sem censura**. O vazamento não é uma decisão local do serviço: é o contrato do handler da borda. Corrigir só o serviço deixaria a classe de defeito aberta para qualquer exceção futura com mensagem interna. |

**Controle que confirma a leitura**: `InvalidCredentialsException.java:18` e
`TenantBlockedException.java:18` já têm mensagens fixas e genéricas em seus construtores padrão
(`"Invalid email or password"` / `"User blocked in this tenant"`). O defeito do BUG-02 **não** é a
exceção — são os dois call-sites que passam mensagem interna para dentro dela.

**Status HTTP do caminho, para não errar o contrato na correção**
(`identity/api/.../exception/*.java` + `GlobalExceptionHandler.resolveStatus`):

| Motivo | Exceção | Status |
|---|---|---|
| credencial inválida | `InvalidCredentialsException` | 401 |
| membership inativa no tenant | `TenantBlockedException` | 403 |
| usuário bloqueado global | `GloballyBlockedException` | 403 |
| account lockout | `AccountLockedException` | 423 |
| rate limit do IP | `TooManyRequestsException` | 429 |

---

## 3. Solução proposta

### BUG-01 (D-13) — evento de segurança por falha de login

- **Onde**: `AuthServiceImpl.authenticate` — **uma** linha de segurança por motivo de falha, emitida na
  mesma classe que já emite a linha de sucesso (`:130`), mantendo **fonte única**.
- **Forma**: nível `WARN`, com **motivo enumerado** de máquina — `INVALID_CREDENTIALS`,
  `ACCOUNT_LOCKED`, `RATE_LIMITED`, `MEMBERSHIP_NOT_ACTIVE`, `BLOCKED_GLOBAL` — e correlação
  (`companyId` quando já resolvido e/ou identificador de requisição/IP já disponível no método).
- **Estritamente proibido no log** (é o outro lado do requisito): e-mail ou parte local de e-mail,
  senha bruta, hash, token, corpo da requisição e id de usuário. **Nada de entrada não saneada
  concatenada** (anti log-injection). O `normalized` (e-mail) **não** entra na linha.
- **Não confundir com o sucesso**: os caminhos de falha **não** passam a logar sucesso, e o sucesso
  (`:130`) permanece como está.
- **Refatoração permitida**: se preferir, extrair um helper privado único de emissão (uma chamada por
  caminho de `throw`), desde que a linha permaneça 1:1 com o motivo. Não criar abstração nova de
  auditoria nesta correção.

### BUG-02 (D-14) — resposta genérica ao cliente, detalhe só no log

- **Onde (1)**: `AuthServiceImpl.java:123` — remover o sufixo `"Membership status: " + getStatus()`;
  usar a mensagem fixa que a própria exceção já define.
- **Onde (2)**: `AuthServiceImpl.java:141` — parar de propagar `e.getMessage()` ao cliente: mensagem
  genérica fixa, com a **causa attachada** (`new DomainException(<mensagem genérica>, e)` — o
  `getCause()` continua attachado).
  > **Declaração corrigida (A-06/B3)**: attachar a causa **não** a leva a log nenhum. O
  > `GlobalExceptionHandler` **não loga** e é o único `@RestControllerAdvice` do backend, e nenhum
  > componente consome `getCause()` neste caminho: o detalhe interno é **preservado e descartado**.
  > Isso é um **limite nomeado** (§7.1), não uma mitigação — a correção (logar antes de converter)
  > **não** foi feita nesta rodada porque seria escopo novo.
- **Onde (3) — a decisão de contrato**: `GlobalExceptionHandler.handleBase:205` é o ponto de
  vazamento por onde **qualquer** `BaseException` futura passaria. A correção precisa **declarar** o
  que fazer ali e **não** deixar a decisão implícita. Duas formas aceitáveis, com trade-off explícito:
  - **(a) allowlist por família de exceção** — o handler devolve `ex.getMessage()` apenas para
    exceções cuja mensagem é **contrato público declarado** (ex.: o 503 de raiz
    `ROOT_REPAIR_REQUIRED`/`ROOT_MISSING`, já pinado por `SR-25`/IT próprio), e um texto genérico +
    `code` para as demais;
  - **(b) fechar na origem** — manter o handler e garantir que **as duas mensagens de credencial e a
    de membership inativa** (os três call-sites corrigidos) não nasçam com texto interno, provando
    por teste que esses caminhos de login não carregam detalhe.
    > **Qualificação da sentença (A-03/B3)**: a garantia **não** é sobre *toda* a família de
    > identidade. `AuthServiceImpl.java:252` continua nascendo com `"No membership in company: " +
    > companyId` (eco do **valor da requisição** — não é vazamento novo para o chamador, mas é texto
    > derivado da entrada) e `:306` com o literal anti-enumeração declarado. A **classe** do defeito
    > segue aberta em `GlobalExceptionHandler.handleBase` (**D-14 parcial**, ver §6).
  > **Recomendação**: (a). Ela protege a **classe** do defeito e não só as duas linhas de hoje — e o
  > risco de (a) é regredir o 503 da raiz, que por isso **exige** o teste de não-regressão nomeado em
  > §4 (o contrato do 503 é servido pelo mesmo `handleBase`).
- **Não inventar código de máquina novo**: usar o que a família de exceções já expõe (`code` existente);
  **nenhuma** alteração de status HTTP é pretendida — 401/403/423/429 permanecem.
- **Anti-oracle (requisito, não enfeite)**: a resposta de "e-mail inexistente" e a de "senha incorreta"
  precisam ser **idênticas** — mesmo status (401) e mesmo corpo.

### Fora do escopo desta correção (declarado)

- `D-07` (par RSA efêmero quando a env está ausente) e `D-11` (token em `localStorage`) **não** entram
  aqui: são decisões de arquitetura, não hardening de login.
- `D-16` (trilha de auditoria de documento) é do `C-10`.
- Não se mexe em `AuthenticationProvider`, `JwtProvider`, claim, filtro ou sessão: o defeito é de
  **resposta e observabilidade**, não de autenticação.

---

## 4. Testes necessários

Os dois defeitos exigem **teste que falha antes** (RED) — declarado o nome do artefato e o que ele
prova. Nenhum deles substitui o outro: os canais são diferentes (unit prova a **fonte**; IT prova o
**corpo HTTP** da borda).

### Para BUG-01

| # | Artefato | O que prova |
|---|---|---|
| T-01 | `AuthServiceImplSecurityLogTest` (**novo**) — `backend/identity/impl/src/test/java/br/com/fusionlf/ecm/identity/impl/service/`, com `@ExtendWith(OutputCaptureExtension.class)` | Para **cada** um dos 5 motivos (credencial inválida, conta bloqueada, rate limit, membership inativa, bloqueio global): **exatamente 1 linha** de segurança emitida, com o motivo enumerado. Sem esta prova o requisito "uma linha por motivo" não é verificável. |
| T-02 | `AuthServiceImplSecurityLogTest` (mesmo arquivo) | **Ausência**: o texto capturado **não** contém o e-mail de entrada, a senha bruta, o token, a palavra `password`, nem o literal `"Login failed"`. É a metade negativa do requisito (log que vira vazamento é reprovação, não aprovação). |
| T-03 | `AuthServiceImplTest` (**estendido**, existente) | O caminho de sucesso continua emitindo a linha de sucesso e **não** passou a emitir linha de falha (não confundir os dois). |

### Para BUG-02

| # | Artefato | O que prova |
|---|---|---|
| T-04 | `AuthServiceImplTest` (**estendido**, existente) — casos `whenLogin_thenThrowWhenTenantBlocked`, `whenLogin_thenThrowWhenWrongPassword`, `whenLogin_thenThrowWhenNoMembership` | Na **fonte**: a mensagem da exceção lançada **não** contém `"Membership status"`, `"Login failed"`, nome de classe nem `getMessage()` de componente interno; e, no *catch-all*, a causa continua **attachada** (`getCause()` não nulo). **Correção (A-06/B3)**: a frase original dizia "*o detalhe vai para o log, não para o cliente*" — é **falsa**: ninguém registra essa causa (`L-4`), ela fica **preservada e descartada**. O que o teste prova é só que a causa continua attachada e que o cliente não a recebe. |
| T-05 | `AuthControllerIT` (**estendido**) — `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/identity/AuthControllerIT.java` | No **corpo HTTP** das falhas de login (401/403/423/429): sem `"Login failed"`, sem `"Membership status"`, sem nome de classe/exceção e sem SQL. **Atenção ao limite já conhecido**: este IT **mocka** `authService`, então ele prova o **handler**, não a mensagem do serviço — por isso T-04 é obrigatório em par. |
| T-06 | `AuthControllerIT` (**estendido**) — equivalência anti-oracle | Com o **serviço real** no caminho de credencial inválida, "e-mail inexistente" e "senha incorreta" devolvem resposta **idêntica** (status e corpo). Se o IT do módulo não comportar o serviço real, o VERIFY registra o limite e a equivalência fica provada no nível da fonte (T-04). **Estado no B3 (A-01)**: a premissa "não comporta" **não** foi verificada; o teste entregue mocka o serviço e prova apenas "o 401 não reflete a requisição" — logo isto é um **limite declarado**, **não** um requisito cumprido — registrado no `VERIFY.md` como `L-1` (ver §7.1). |
| T-07 | Não-regressão do contrato do 503 (obrigatório **se** a opção (a) de §3 for escolhida) | A allowlist do `handleBase` **não** pode regredir o 503 `ROOT_REPAIR_REQUIRED`/`ROOT_MISSING`: o caso existente de `SR-25` (`L1StageBRollbackIT @Nested RootMissingSubState`) permanece verde. O 503 é servido pelo mesmo handler que está sendo alterado. |

### Gate de prova (B3/B4)

- RED **provado por mutação**: cada correção deve vir com a evidência de que a suíte fica **vermelha**
  com a correção revertida (log removido ⇒ T-01 falha; mensagem interna reintroduzida ⇒ T-04 falha;
  `handleBase` voltando a ecoar ⇒ T-05 falha). Log de mutação anexado ao ciclo — **não entregue**:
  o log **não** foi anexado e a mutação **não** foi reproduzida por ninguém; o `VERIFY.md` registra
  isso como gap declarado (`G-1`), não como prova.
- Suíte completa (H1/H2) verde antes de declarar o bugfix fechado; `mvn` obrigatório com
  `JAVA_HOME` no JDK 21 (`EN-05`), e ITs via `-Pintegration` (o `suiteFull` selado não roda `*IT`).
- **Alcance por `riskPaths`**: `AuthServiceImpl` casa `**/auth/**`/`**/security/**` e o
  `GlobalExceptionHandler` casa `**/security/**` (`harness.config.json:43-50`), com
  `escalateOnRisk.e2eGreenfield = "enforce"` e `evidenceScenario = "required"` ⇒ **E2E obrigatório**
  (login falhando de ponta a ponta, Network/Console) **ou** waiver explícito do dono registrado no
  VERIFY — silêncio não é waiver. **Decisão (§6 item 3)**: dispensado, porque a correção é
  **backend-only** (`workflow-rules.md` §4, Fase 3); a verificação equivalente foi **por API**.

---

## 5. Riscos

| # | Risco | Sev. | Mitigação exigida na correção |
|---|---|---|---|
| **RK-01** | **A resposta de erro do login é observável.** Mudar o corpo de erro é mudança de **contrato público**: pode quebrar o consumidor (frontend) que ramifica por `status` ou por texto, e pode trocar silenciosamente 401×403 se a exceção errada for usada. | **Alta** | Nenhum status pretendido muda (401/403/423/429 confirmados em §2); os testes T-05/T-06 pinam **status e corpo**; se o frontend ramificar por mensagem literal, a correção **para** e a dependência é declarada antes de seguir. A troca de camada/status é tratada como **regressão**, não como detalhe. |
| **RK-02** | **Oracle por diferença.** "E-mail inexistente" e "senha incorreta" podem continuar distinguíveis por **mensagem**, por **corpo** ou por **tempo** de resposta — a correção formal do texto não garante indistinguibilidade. | **Alta** | T-06 exige **igualdade** de resposta entre os dois casos com o serviço real. **Oráculo de TEMPO — mecanismo corrigido (A-04/B3)**: os **dois** caminhos fazem **1 query** cada (`AuthServiceImpl.java:100`, `findByEmailLower`); o que os separa é o **bcrypt custo 10** (`LocalAuthenticationProvider.java:21,56,76` — `BCryptPasswordEncoder.matches`), executado **só** no ramo "senha incorreta", **sem hash dummy** para equalizar o tempo. O delta observável é o KDF (dezenas de ms), não rede/DB — um oráculo de enumeração **praticamente explorável**. Mantido como **limite declarado** nesta rodada (decisão do dono: **não** crescer o diff; o hash dummy **não** foi implementado). O **remanescente** nomeado é a **ausência de hash dummy**, não a contagem de queries. |
| **RK-03** | **O log de segurança vira vazamento.** Um evento de falha que carregue e-mail, parte local de e-mail, senha, hash, token ou corpo da requisição troca um defeito por outro pior — e o log é exatamente onde o segredo passa a ter mais leitores. | **Alta** | T-02 assere **ausência** de PII e segredo, e proíbe concatenar entrada não saneada (anti log-injection, `security-standard.md` §3.1.16). Motivo sempre **enumerado**, nunca texto livre com dado de entrada. |
| **RK-04** | **Log ruidoso / custo de volume**: uma linha por falha em rota de login pode virar amplificador de log sob força bruta (a rota é justamente a que sofre volume). | Média | **Risco declarado corrigido (A-05/B3)** — a mitigação anterior ("o volume já é limitado por IP") é **falsa** para o caminho que sofre o volume: `RateLimiter.tryAcquire` devolve `false` **sem consumir** (`RateLimiter.java:55-57`), então a requisição é **rejeitada**, não bloqueada — cada requisição acima de **10/min** do mesmo IP (`IP_MAX_PER_MINUTE`, `RateLimiter.java:18`) emite **1 linha WARN** adicional (`AuthServiceImpl.java:93`). O volume de log cresce **com o volume do ataque** (limite só da camada HTTP): amplificação de log / enchimento de disco sob força bruta (OWASP **A09**, flooding) na única rota pública do sistema. A linha é 1 por motivo e sem stack trace, o que limita o **tamanho**, não a **contagem**. **Remanescente aceito**: amostragem (ex.: 1 por janela de IP) **não** implementada; o **custo não foi medido** nesta rodada — o `VERIFY` registra a **contagem 1:1** (não a magnitude), em `L-3`. |
| **RK-05** | **Regressão do 503 de raiz** se a correção for feita no `handleBase` por censura genérica (opção (a)): o contrato `ROOT_REPAIR_REQUIRED`/`ROOT_MISSING` é servido pelo **mesmo** handler e é pinado por `SR-25`. | Média | T-07 obrigatório; a allowlist nomeia a família que permanece com mensagem pública, em vez de "genérico para todos". |
| **RK-06** | **A cobertura de teste é de handler, não de serviço** (`AuthControllerIT` mocka `authService`). Confiar só no IT produziria prova de um canal e aprovação do outro. | Média | T-04 (fonte) **em par** com T-05 (canal). O par é a prova; qualquer metade sozinha é cobertura declarada como incompleta no VERIFY. |
| **RK-07** | **Escopo elástico**: os desvios vizinhos do inventário (`D-07` par RSA efêmero, `D-11` token em `localStorage`, `D-16` auditoria de documento) entram "de carona" na correção. | Média | §3 os declara **fora do escopo**; qualquer inclusão exige decisão explícita do dono, não conveniência do implementador. |
| **RK-08** | **Divergência de fonte**: o defeito foi descrito na SPEC de outra onda; se a correção for feita sem reconciliar a origem, o mesmo item passa a existir em dois lugares (a classe de defeito que o ciclo existe para eliminar). | Baixa | A remoção na SPEC já aconteceu (R3, com varredura de resíduo); este ciclo é a **fonte única** dos dois defeitos, e o cabeçalho registra a proveniência. |

---

## 6. Portão B1→B2 (HITL) — **decidido**

**Estado do ciclo**: B1 **aprovado pelo usuário**; B2 **executado** (diff de produção em um arquivo +
três arquivos de teste); B3 **revisado** por revisor independente
(`.spec/bugs/security-login-hardening/REVIEW.md` — **0 🔴 / 8 🟡 / 9 🟢**, "aprovado com ressalvas").
Em curso: o **loop de correção dos achados 🟡** (B3 → correção → nova leitura), registrado no §7.

**Decisão ratificada por escrito — opção (b), *correção na origem***: o `GlobalExceptionHandler`
(`handleBase`, `GlobalExceptionHandler.java:202-205`) permanece **intocado** e o remanescente é
**aceito e declarado**; **D-14 fica parcial**. A garantia prestada é sobre **as duas mensagens de
credencial e a de membership inativa** (os três call-sites corrigidos) — **não** sobre toda a família
de identidade (§3 acima). A classe do defeito (handler devolvendo `ex.getMessage()` a qualquer
`BaseException`) segue **aberta** e **não** foi fechada nesta rodada.

**Decisão sobre o oráculo de tempo (RK-02)**: **aceito como limite declarado** — mecanismo real
descrito em §5 RK-02 (**bcrypt custo 10**, sem hash dummy). O **hash dummy não foi implementado**,
por decisão explícita de **não crescer o diff** nesta rodada.

**T-07** (não-regressão do 503): **N/A** sob a opção (b) — o próprio item o condiciona à opção (a), e
o `handleBase` **não** foi alterado.

**Itens que exigiram decisão no portão** (além do "aprova seguir"):

1. **Opção (a) vs (b)** de §3 para `GlobalExceptionHandler.handleBase` — **decidido: (b)**, *correção
   na origem*, com o remanescente aceito e declarado (a recomendação original era (a); o dono optou
   por (b)).
2. **Oracle de tempo** (RK-02) — **decidido: limite declarado**, mecanismo corrigido para **bcrypt**
   (§5 RK-02); equalização (hash dummy) **fora** do escopo desta rodada.
3. **E2E de escalada por `riskPaths`** (§4): **decidido — E2E de browser dispensado**. A correção é
   **backend-only** (nenhum arquivo de `frontend/` foi tocado neste ciclo), e `workflow-rules.md` §4
   (Fase 3) só exige o Chrome DevTools para correção de **frontend** — "*Correção só-backend pula esta
   etapa*". A verificação equivalente foi feita **por API** (backend real + PostgreSQL descartável,
   corpo 401 comparado com `cmp -s`). **Registro honesto**: essa prova de API é **fora de banda**
   (comando manual em B2, `workflow-state.json:1056`) — **não** há artefato no repositório que a
   reproduza, e é assim que o `VERIFY.md` a registra (não como waiver silencioso).

---

## 7. Correções do B3 (loop dos achados 🟡) e o que o `VERIFY.md` precisa registrar

> Rodada de correção pedida pela revisão independente (`REVIEW.md` — **0 🔴 / 8 🟡 / 9 🟢**). Escopo
> fechado nos 8 itens 🟡 por ela levantados: **A-01…A-08 + S-01** (`A-08` é o item da contagem
> `logAuthFailure`, tratado em §7.2). **Nenhuma** mudança de comportamento em produção; a única
> alteração estrutural é a extração do enum (**S-01**, sem alterar comportamento).

### 7.1 Limites nomeados — e o que **não** ficou provado

Este ciclo **passou a ter** `VERIFY.md` (criado no B4 — no B3 a pasta tinha só `TASKS.md` e
`REVIEW.md`, e depois `REVIEW-CONFIRMATION.md`). Os limites abaixo estão **registrados** nele, em
`L-1`…`L-5` — é o que o próprio §4 (T-06) e o §5 (RK-04) exigem.

| # | Limite nomeado | Onde está declarado | O que o `VERIFY.md` precisa registrar |
|---|---|---|---|
| **L-1** | **T-06 — metade de canal (A-01)**: `AuthControllerIT` mocka o serviço e o mock lança a **mesma** exceção para **qualquer** request ⇒ os dois ramos de falha **não** são exercitados; o teste prova "**o 401 não reflete a requisição**", **não** a convergência dos ramos (essa é provada na fonte, por `AuthServiceImplTest.whenCredentialFails_thenUnknownEmailAndWrongPasswordAreIndistinguishable`) | §4 T-06 + javadoc do teste | que o texto literal de T-06 ("com o **serviço real**") **não** foi cumprido; a premissa de substituição ("o IT do módulo não comporta o serviço real") **não** foi verificada; a metade de canal é **limite declarado**, não requisito cumprido |
| **L-2** | **Oráculo de tempo (A-04)**: **bcrypt custo 10** no ramo de senha (`LocalAuthenticationProvider.java:21,56,76`), **ausente** no ramo de e-mail inexistente, **sem hash dummy**; os dois caminhos fazem **1 query** cada | §5 RK-02 | o **mecanismo correto** (bcrypt, e **não** "1 vs 2 queries") e o **remanescente** = **ausência de hash dummy**; decisão do dono: **não** implementar nesta rodada |
| **L-3** | **Custo de log do rate limit (A-05)**: 1 linha WARN por **requisição rejeitada** (`RateLimiter.java:55-57` devolve `false` **sem consumir**) ⇒ o volume de log cresce com o volume do ataque | §5 RK-04 | que o **custo não foi medido** nesta rodada (nenhuma medição de volume de log foi feita); o que está provado é a **contagem 1:1** por requisição rejeitada — por leitura de `RateLimiter.java:55-57` + `AuthServiceImpl.java:93`, **não** a magnitude; a amostragem **não** foi implementada |
| **L-4** | **Causa attachada sem log (A-06)**: `AuthServiceImpl.java:141` attacha a causa, mas **nenhum** ponto do caminho a registra — `GlobalExceptionHandler.handleBase` (`:202-223`) **não loga** e é o único `@RestControllerAdvice` do backend ⇒ o detalhe é **preservado e descartado** | §1 BUG-02 + §3 Onde (2) + `.as(...)` de `AuthServiceImplTest` | este limite nomeado; a correção (logar **antes** de converter para o `DomainException` genérico) **não** foi feita — seria escopo novo |
| **L-5** | **Negação de autorização sem evento de segurança (N-01)**: `§3.1.16` exige evento para "**negação de autorização**", e os dois caminhos de negação da cadeia de login **não emitem nada** — ausência de membership com `companyId` (`AuthServiceImpl.java:252`) e ausência de membership ativa no login global (`:306`); o enum `LoginFailureReason` **não tem** valor para isso (as 6 chamadas são `:93,97,103,109,114,122`) | §1 BUG-01 + `.agents/rules/security-standard.md:614` (entrada `D-13`, remanescente declarado) | que a `D-13` foi **estreitada** para as 6 rejeições entregues e que a **negação não logada** é **remanescente nomeado**, **não** entregue nesta rodada (a correção mínima ratificada foi **declarar**; criar o evento é decisão de escopo do dono) |

### 7.2 Inventário do diff — contagem corrigida (A-08)

`AuthServiceImpl.java`: **6** chamadas `logAuthFailure` (`:93, :97, :103, :109, :114, :122`) para **5**
motivos enumerados — o motivo `INVALID_CREDENTIALS` aparece **duas** vezes (e-mail inexistente e senha
incorreta), que é o desenho correto. A contagem anterior ("**5** chamadas") era **errada**. O total de
`grep -c "logAuthFailure(LoginFailureReason"` é **7** = 6 chamadas + a declaração do helper
(`AuthServiceImpl.java:152`, após a extração do enum de S-01).

### 7.3 Asserções tautológicas corrigidas (A-03 + S-02)

- `AuthServiceImplTest.whenLogin_thenThrowWhenNoMembership` — as **três** `hasMessageNotContaining`
  **impossíveis de falhar** foram trocadas por um **pino do texto real**
  (`hasMessage("No membership in company: " + companyId)`): o `companyId` (eco da própria requisição)
  **pode aparecer** no ponto asserido, logo a asserção **pode** falhar.
- `AuthServiceImplSecurityLogTest` (**S-02**) — o `TOKEN_SENTINEL` passou a **existir em runtime** (o
  login de sucesso do mesmo método realmente emite esse token), então
  `doesNotContain(TOKEN_SENTINEL)` **pode** falhar.
- Ambas vêm com **prova por mutação** — declarada em `workflow-state.json:1055` ("revertidas as duas
  correções → 9 falhas") e **conferida por contabilidade independente** no `REVIEW.md` §2 (afirmação 4:
  7 de log + 1 + 1 = 9). **Não** existe artefato de mutação no repositório: a rodada não foi
  reproduzida por revisor nenhum (`REVIEW.md` §8 item 1 e `REVIEW-CONFIRMATION.md` §7 item 1 declaram
  isso). O `VERIFY.md` registra o gap como "declarado, não reproduzido como artefato" (`G-1`).

