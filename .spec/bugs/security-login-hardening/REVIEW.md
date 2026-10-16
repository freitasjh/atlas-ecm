# REVIEW.md — `security-login-hardening` (Fase B3 — revisão obrigatória)

> **Ciclo**: bugfix (`.agents/rules/workflow-rules.md` §4, fast-track B1→B4), fase **B3**.
> **Especificação do ciclo**: `.spec/bugs/security-login-hardening/TASKS.md` (único artefato existente na pasta).
> **Régua de segurança**: `.agents/rules/security-standard.md` (§3.1.11, §3.1.14, §3.1.16; inventário §5 D-13/D-14).
> **Papel desta revisão**: parecer. Nada foi corrigido por este revisor; nenhum arquivo do ciclo foi alterado.
> **Método**: `git diff` + leitura integral de `AuthServiceImpl.java` (343 linhas) e dos três arquivos de teste;
> leitura de `GlobalExceptionHandler.java`, das 7 exceções de `identity/api`, de `BaseException`/`DomainException`,
> `RateLimiter`, `LocalAuthenticationProvider`, `AuthController`; leitura do consumidor real no frontend
> (`authService.ts`, `useAuthStore.ts`) e de `.spec/frontend/auth-onboarding/CONTRACT.md`;
> `lsof` das portas citadas no relatório de B2. Nada foi executado no Maven (ver §8).

---

## 1. Veredito

**APROVADO COM RESSALVAS** — `0 🔴` · `8 🟡` · `9 🟢`.

As duas correções ratificadas (BUG-01/D-13 e BUG-02/D-14) **fazem o que prometem** e as cinco afirmações do autor
se sustentam, com uma ressalva material (a declaração do remanescente não está atualizada fora do
`workflow-state.json`) e duas declarações **factualmente erradas** (oráculo de tempo descrito como custo de query
quando o custo é bcrypt; e a mitigação de volume do RK-04, que o código contradiz). Nenhuma delas altera o produto.

O achado de maior risco pedido pelo portão — "um catch-all novo engoliu a diferenciação de status" — **não se
materializou**: verificação caso a caso em §3.

**Nada bloqueia o fechamento do B3.** Os itens 🟡 A-01, A-03, A-06 e A-07 deveriam ser resolvidos antes de o ciclo
ser declarado `Completed` (B4), porque são declaração/prova — não código de produto.

---

## 2. As 5 afirmações do autor × veredito

### Afirmação 1 — "Nenhuma semântica de status mexida: 401/403/423/429/503 intactos" → **PROCEDE**

Confirmado por leitura caso a caso (§3). O mecanismo que protege a diferenciação é o `catch (BaseException e)
{ throw e; }` de `AuthServiceImpl.java:138-139`, que é **contexto pré-existente do diff** (não foi tocado) e vem
**antes** do novo catch-all. Portanto o catch-all só alcança exceções que não são `BaseException` — nenhuma
diferenciação de status passava por ele antes e nenhuma passa agora. Os status são, além disso, propriedade da
**classe** da exceção (`httpStatus` no construtor) e as classes não foram alteradas; a mensagem mudou em dois
pontos, o status não.

Ressalva de qualidade da prova (não da afirmação): nenhum teste novo assere o **status** do catch-all. O teste
`AuthServiceImplTest.java:144-160` assere classe e mensagem do `DomainException`, e o status 400 vem de
`DomainException.java:17` — a transitividade existe, mas não está escrita. Se alguém trocar o catch-all por
`new InvalidCredentialsException(...)`, nenhum teste novo falha (o status mudaria de 400 para 401).

### Afirmação 2 — "Corpo idêntico byte-a-byte nas duas falhas de credencial, provado por `cmp -s` na API real" → **PROCEDE na substância · NÃO CONFIRMÁVEL o `cmp -s` · e a resposta exata sobre a fragilidade do teste:**

**Qual dos dois casos é o do `AuthControllerIT`?** Nenhum dos dois descritos no portão: `AuthControllerIT.java:184-188`
**compara corpo contra corpo** (`missingEmail.getResponse().getContentAsString()` × `wrongPassword...`), sem literal
nenhum. A fragilidade temida (cada corpo contra um literal **diferente**) **não existe** neste teste. Ainda assim,
o terceiro caso — o que de fato ocorre — é pior para o *nome* do teste e melhor para a *espécie* da asserção:

`AuthControllerIT.java:169-170` instala `doThrow(new InvalidCredentialsException())` para **qualquer** requisição.
Os dois requests, portanto, recebem a mesma exceção **por construção do mock** — o teste não pode distinguir o
ramo "e-mail inexistente" do ramo "senha incorreta", porque nenhum dos dois é exercitado. O que ele prova é uma
propriedade real e não-trivial, porém mais fraca: **a resposta 401 não depende do conteúdo da requisição**
(falharia se o corpo refletisse o e-mail). Ele **não** prova a equivalência dos dois ramos de falha, que é o que o
`@DisplayName` ("unknown e-mail and wrong password answer identically") e o requisito `T-06` (`TASKS.md:160`)
pedem.
A metade de serviço, essa sim, prova a convergência: `AuthServiceImplTest.java:162-181` exercita os dois ramos
reais (mock de repositório devolvendo vazio × senha não conferindo) e assere `getClass()` e `getMessage()` iguais —
logo status igual (a classe carrega o `HttpStatus`).
O `cmp -s` de `workflow-state.json:1056` é prova **fora de banda** (comando manual contra backend real em :8080);
não há artefato no repositório que a reproduza.

### Afirmação 3 — "Log sem PII, provado em unidade e na API" → **PROCEDE na unidade (com ressalvas) · NÃO CONFIRMÁVEL na API**

- **Unidade: procede, e a asserção de ausência não é vácua.** `AuthServiceImplSecurityLogTest.java:192-213` faz
  `doesNotContain(EMAIL)` (`:207`), `doesNotContain(EMAIL_LOCAL_PART)` (`:208`), `doesNotContain(RAW_PASSWORD)`
  (`:209`), `doesNotContainIgnoringCase("password")` (`:211`), `doesNotContainIgnoringCase("login failed")`
  (`:212`). **Como provaria a falha**: mutar `AuthServiceImpl.java:167` para
  `log.warn("auth_failure reason={} email={}", reason, normalized)` — `:207` fica vermelho imediatamente (o e-mail
  existe em tempo de execução: é o primeiro argumento de `login(...)` em `:200`). A ausência de gerador de
  CR/LF não é testada, mas também não é necessária: o valor interpolado é um `UUID` tipado.
  O que impede o passe vazio: **cada** método assere primeiro o controle positivo na mesma captura
  (`securityLines(output).isEqualTo(1)` em `:117, :132, :144, :155, :173, :188, :203`, mais
  `contains(SECURITY_MARKER + " reason=...")`). Se a captura de log não funcionasse, o teste falha — não passa em
  silêncio.
- **API: não confirmável por artefato.** O que existe no canal HTTP é `AuthControllerIT.assertNoInternalDetail`
  (`:68-75`), que assere o **corpo da resposta**, não o log. A afirmação "1 linha WARN por falha ... sem PII" na
  API vive **apenas como prosa** em `workflow-state.json:1057`. Nenhum teste commitado inspeciona o log de uma
  execução real.
- Ressalvas materiais (viram 🟢): ausência provada em **1 dos 5 motivos** (`:192-213` cobre só
  `INVALID_CREDENTIALS`/senha errada); o sentinela do **hash de senha** (`$2a$10$hash`, item explícito de
  §3.1.16) está no fixture (`:55`, `:89`) e **não** é assertado; e `TOKEN_SENTINEL` é tautológico (§5 S-02).

### Afirmação 4 — "Prova por mutação: revertidas as 2 correções ⇒ 9 falhas" → **PROCEDE (consistente e sensível) · não reproduzido**

Contabilidade independente, por leitura das asserções:

| Mutação | Testes que ficam vermelhos | N |
|---|---|---|
| remover as 6 chamadas `logAuthFailure` | `AuthServiceImplSecurityLogTest` inteiro — todos os 7 métodos asseram `securityLines(output).isEqualTo(1)` (`:117, :132, :144, :155, :173, :188, :203`) | 7 |
| reintroduzir `"Membership status: " + status` | `AuthServiceImplTest.java:229` (`hasMessage("User blocked in this tenant")`) | 1 |
| reintroduzir `"Login failed: " + e.getMessage()` | `AuthServiceImplTest.java:154` (`hasMessage("Authentication failed")`) | 1 |
| | **total** | **9** |

Consistente com o reportado (7 de log + 2 de mensagem). Cada uma das 9 asserções é sensível à sua mutação — não
encontrei nenhuma que passaria apesar da reversão. **Nenhum IT contribui para as 9**, porque o IT mocka o serviço
(coerente com o limite RK-06 declarado em `TASKS.md:187` e no javadoc `AuthControllerIT.java:64-66`).

O que a contagem de 9 **não** prova: que o IT detectaria um `handleBase` voltando a ecoar texto interno — ver A-02.

**Testes tautológicos encontrados** (não invalidam as 9, mas não são prova):
`AuthServiceImplTest.java:248-250` (três `hasMessageNotContaining` sobre uma mensagem que é
`"No membership in company: <uuid>"` — nenhuma pode falhar), as redundâncias
`hasMessage(exato)` + `hasMessageNotContaining` (`:138-140`, `:229-231`), e `TOKEN_SENTINEL` (§5 S-02).

### Afirmação 5 — Qualidade e regras do projeto → **PROCEDE, com uma violação de convenção (🟢 S-01)**

| Critério | Veredito | Evidência |
|---|---|---|
| `when{Action}_then{Expected}` | ✅ | `AuthServiceImplSecurityLogTest.java:109, 122, 137, 149, 160, 178, 193`; `AuthServiceImplTest.java:145, 163`; `AuthControllerIT.java:168` |
| Sem Lombok | ✅ | `grep -n lombok` nos 4 arquivos: vazio |
| Sem `@Autowired` em campo | ✅ | serviço com injeção por construtor (`AuthServiceImpl.java:62-78`); no IT, `@MockitoBean` (obrigatório em bean de teste) e não `@Autowired` |
| Sem `@Disabled`/`@Ignore`/`assumeTrue`/`Thread.sleep()` | ✅ | `grep` nos 4 arquivos: sem ocorrência |
| Sem vazamento de camada (log no serviço, não no controller) | ✅ | `AuthServiceImpl.java:166-168`; `AuthController.java:49` só extrai o IP e não loga |
| Enum de motivo em arquivo próprio | ❌ | `AuthServiceImpl.java:151-157` — `private enum LoginFailureReason` aninhado (ver S-01) |

---

## 3. Status por caminho — antes × depois (o achado de maior risco)

Todos os números de linha são do arquivo **depois** do diff. "Antes" = `AuthServiceImpl` na revisão anterior, conforme
o diff e a tabela de `TASKS.md:78-84`.

| # | Caminho | Antes | Depois | Status antes → depois | Veredito |
|---|---|---|---|---|---|
| 1 | E-mail inexistente (`:100-105`) | `InvalidCredentialsException()` → 401 `"Invalid email or password"` | idem + `logAuthFailure(INVALID_CREDENTIALS)` (`:103`) | 401 → 401 | ✅ intacto |
| 2 | Senha incorreta (`:112-116`) | `InvalidCredentialsException()` → 401 literal | idem + log (`:114`) | 401 → 401 | ✅ intacto · corpo idêntico ao do #1 |
| 3 | Membership não-ATIVA no tenant (`:119-124`) | `TenantBlockedException("Membership status: " + status)` → **403** com o enum interno | `TenantBlockedException()` → **403** `"User blocked in this tenant"` + log (`:122`) | 403 → 403 | ✅ status intacto · **corpo mudou de propósito** (é a correção de D-14) |
| 4 | Usuário bloqueado global (`:108-111`) | `GloballyBlockedException()` → 403 `"User blocked globally"` | idem + log (`:109`) | 403 → 403 | ✅ intacto |
| 5 | Account lockout (`:96-99`) | `AccountLockedException(900)` → 423 + `Retry-After: 900` | idem + log (`:97`) | 423 → 423 | ✅ intacto |
| 6 | Rate limit por IP (`:92-95`) | `TooManyRequestsException("Too many login attempts", 60)` → 429 + `Retry-After: 60` | idem + log (`:93`) | 429 → 429 | ✅ intacto · ver A-05 (volume) |
| 7 | Multi-tenant, `companyId` nulo (`:314-319`) | `TenantRequiredException(options)` → 300 | inalterado (é `BaseException`: rethrow em `:138-139`) | 300 → 300 | ✅ intacto |
| 8 | Nenhuma membership ativa, `companyId` nulo (`:320`) | `TenantAccessDeniedException("No active membership for user")` → 403 | inalterado | 403 → 403 | ✅ intacto |
| 9 | Sem membership, `companyId` ≠ nulo (`:266`) | `TenantAccessDeniedException("No membership in company: " + companyId)` → 403 | inalterado | 403 → 403 | ✅ status intacto · mensagem remanescente com valor da requisição (ver A-03/§6) |
| 10 | E-mail/senha em branco (`:84-89`) | `DomainException("Email is required"/"Password is required")` → 400 | inalterado | 400 → 400 | ✅ intacto |
| 11 | **Exceção inesperada — catch-all (`:140-141`)** | `DomainException("Login failed: " + e.getMessage(), e)` → 400 com detalhe | `DomainException("Authentication failed", e)` → 400 genérico | **400 → 400** | ✅ **status preservado** (a mudança é de corpo) · ver A-06 (causa não vai a log nenhum) |
| 12 | Bean Validation no DTO (`AuthControllerIT.java:191-201`) | 400 | inalterado | 400 → 400 | ✅ intacto |
| 13 | 503 da raiz (`ROOT_REPAIR_REQUIRED`) | `handleBase` → 503 | `handleBase` **não foi tocado** (opção (b)) | 503 → 503 | ✅ intacto por construção |

**Conclusão do item de maior risco**: o catch-all novo **não engoliu diferenciação alguma**. A causa é estrutural:
`catch (BaseException e) { throw e; }` (`:138-139`) precede o catch-all e as exceções de identidade estendem
`BaseException`. Nenhum 401 genérico novo foi introduzido. O único caso que mudou de status em toda a cadeia
seria um `BaseException` sem `httpStatus` (→ 500 em `GlobalExceptionHandler.java:336`), e nenhum caminho de login
usa esse construtor (`BaseException2-args` só em `DomainException.java:17`, que fixa 400).
Observação lateral (pré-existente, não introduzida aqui): o catch-all continua mapeando falha de infraestrutura
para **400** (erro de servidor reportado como erro de cliente) — comportamento declarado em `TASKS.md:67`.

---

## 4. Achados — 🟡 atenção

### A-01 · `AuthControllerIT.java:161-189` — o IT do T-06 prova menos do que o nome afirma
- **Local**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/identity/AuthControllerIT.java:161-189`
  (requisito em `.spec/bugs/security-login-hardening/TASKS.md:160`).
- **Problema**: `:169-170` faz o mock lançar a mesma exceção para as duas requisições; os dois ramos de falha do
  serviço **não são exercitados**. O teste prova "a resposta 401 não depende do request" (propriedade real) e não
  "e-mail inexistente ≡ senha incorreta" (o que o `@DisplayName` e o T-06 pedem). O javadoc `:161-165` reconhece
  que a metade de serviço está em outro arquivo, mas **não declara** que esta metade não distingue ramos.
- **Por que conta**: o `TASKS.md:160` exigia "**com o serviço real** no caminho de credencial inválida" e admitia a
  substituição apenas se "o IT do módulo **não** comportar o serviço real" + "o **VERIFY** registra o limite". O
  `AbstractIT` desta mesma classe já sobe contexto Spring + PostgreSQL real, então a premissa do "não comporta"
  não é óbvia; e **não existe `VERIFY.md`** — a pasta `.spec/bugs/security-login-hardening/` contém só `TASKS.md`.
  O limite, portanto, não está registrado no lugar que a própria spec nomeou.
- **Impacto**: o ledger de provas do ciclo superestima a cobertura anti-oracle de canal. Um futuro consumidor que
  ramificasse por texto divergente entre os dois ramos passaria por este teste verde.
- **Correção sugerida**: (i) escrever o limite no `VERIFY` do ciclo (mínimo aceitável, já previsto pela spec) e
  renomear o `@DisplayName` para o que o teste realmente prova ("o 401 não reflete o request"); **ou** (ii) criar um
  IT dedicado com o `AuthService` **real** (a base `AbstractIT` tem contexto + Postgres para isso), semeando um
  usuário e batendo nas duas falhas — aí o T-06 literal se cumpre.

### A-02 · `AuthControllerIT.java:59-66` — a afirmação do javadoc sobre o handler **não procede**
- **Local**: `AuthControllerIT.java:59-66` e as asserções `:99-111, :113-127, :129-143, :145-159`.
- **Problema**: o javadoc afirma que o corpo é assertado "para que um handler futuro que volte a ecoar
  `ex.getMessage()` **falhe aqui**". Com estes mocks, **não pode falhar**: as exceções lançadas são as de construtor
  padrão, cujo literal (`"Invalid email or password"`, `"User blocked in this tenant"`, …) é exatamente o literal
  assertado em `$.message`. Um `handleBase` que ecoasse `ex.getMessage()` produziria **o mesmo corpo** —
  aliás, é o que ele já faz (`GlobalExceptionHandler.java:205`), e os testes passam. O que os 4 testes realmente
  pinam é: (a) o status por classe de exceção e (b) que o corpo ecoado é o literal da própria classe.
- **Impacto**: falsa confiança sobre a capacidade de detectar regressão do handler. Foi exatamente por isso que a
  opção (b) foi ratificada como remanescente — mas então o javadoc não pode prometer o que o teste não entrega.
- **Correção sugerida**: reescrever o comentário para declarar o que é verificado ("o corpo é o literal declarado
  da classe + o status"; o eco-do-handler é o remanescente aceito) ou tornar a promessa real com um caso em que a
  exceção carregue texto interno (impossível pelos construtores atuais — mais um motivo para documentar, não
  prometer).

### A-03 · `AuthServiceImplTest.java:235-251` — três asserções tautológicas e a mensagem real sem pino
- **Local**: `backend/identity/impl/src/test/java/br/com/fusionlf/ecm/identity/impl/service/AuthServiceImplTest.java:248-250`
  (caminho `AuthServiceImpl.java:263-271`).
- **Problema**: a mensagem lançada nesse caminho é `"No membership in company: " + companyId` (`:266`). As três
  asserções novas (`hasMessageNotContaining("Membership status")`, `("Login failed")`, `("Exception")`) não têm
  como falhar: nenhuma dessas cadeias aparece nesse caminho, **antes ou depois** da correção. O conteúdo real da
  mensagem — que interpola um valor da requisição — fica sem asserção alguma, e o teste não assere sequer o
  literal padrão que a exceção já define (`"Access denied for this tenant"`, `TenantAccessDeniedException.java:18`).
- **Junto deste achado**: a sentença da opção (b) ("garantir que **nenhuma** exceção de identidade nasça com texto
  interno", `TASKS.md:120-121`) é **falsa como está**: `:266` continua nascendo com texto derivado da requisição, e
  `:320` com uma sentença interna. Não é vazamento novo para o chamador (o UUID é dele, e `:320` é o literal
  anti-enumeração declarado no próprio código), mas a sentença generalizante induz a leitura errada.
- **Impacto**: asserção que não pode falhar não é prova; e a alegação generalizante da opção ratificada fica sem
  correspondência no código revisado.
- **Correção sugerida**: trocar as três asserções por uma que tenha como falhar (ex.: pinar o literal esperado e
  declarar por escrito que o `companyId` é eco de entrada, ou usar o construtor padrão em `:266` e asserir
  `hasMessage("Access denied for this tenant")`); e qualificar a sentença de (b) para "as duas mensagens de
  credencial e a de membership inativa".

### A-04 · Declaração do oráculo de tempo erra o mecanismo (o custo real é bcrypt, não query)
- **Local**: `.spec/bugs/security-login-hardening/TASKS.md:183` (RK-02) e `workflow-state.json:1069`
  ("oracle de TEMPO entre 1 e 2 queries na cadeia de login").
- **Problema**: **ambos** os caminhos fazem exatamente **1** query (`AuthServiceImpl.java:100`,
  `userRepository.findByEmailLower`); a assimetria real é que o ramo "senha incorreta" executa
  `authenticationProvider.matches` (`:112`) → `LocalAuthenticationProvider.matches` (`:76`) →
  `BCryptPasswordEncoder.matches` com custo 10 (`LocalAuthenticationProvider.java:21,29`), enquanto o ramo
  "e-mail inexistente" retorna antes disso. Não há comparação dummy nem equalização de tempo em nenhum ponto
  (`grep dummy|constant.time` em `identity/impl/src/main`: vazio).
- **Declaração honesta?** Honesta **em espécie** (o oráculo existe e está declarado, e é localizável), **imprecisa
  em mecanismo e em ordem de magnitude**: "1 vs 2 queries" sugere diferença de rede/DB (~sub-ms), quando o delta
  observável é o KDF do bcrypt (dezenas de ms), ou seja, um oráculo de enumeração **praticamente explorável**.
  A decisão ratificada de não corrigir permanece; o texto que a sustenta é que precisa dizer a verdade.
- **Impacto**: quem herdar o ciclo pode reavaliar o risco como "desprezível" com base na descrição errada.
- **Correção sugerida**: reescrever o limite como "assimetria de custo de verificação: bcrypt (custo 10) no ramo de
  senha, ausente no ramo de e-mail inexistente (`LocalAuthenticationProvider.java:21,56,76`); sem equalização por
  hash dummy" — mantendo o limite aceito, sem correção.

### A-05 · RK-04 subestima o volume: a linha de rate limit é emitida **por requisição rejeitada**
- **Local**: `AuthServiceImpl.java:92-94` (log novo) × `TASKS.md:185` (mitigação declarada) ×
  `RateLimiter.java:25-30,47-61` (`IP_MAX_PER_MINUTE = 10`, `:18`).
- **Problema**: a mitigação declarada é "rate limit continua antes do resto, então o volume **já é limitado** por
  IP". Falso para o caminho que sofre o volume: `tryAcquire` devolve `false` **sem consumir nada** quando o bucket
  está cheio (`RateLimiter.java:55-57`) e o serviço lança 429 (`:94`) — a requisição é **rejeitada**, não
  bloqueada. Logo, cada requisição acima de 10/min daquele IP gera **1 linha WARN** adicional: o volume de log
  passa a crescer com o volume do ataque (limite só da camada HTTP), no caminho exato que a mitigação dizia
  proteger. A linha é 1 por motivo (não há stack trace), o que limita o tamanho, não a contagem.
- **Impacto**: amplificação de log / enchimento de disco sob força bruta (OWASP A09, flooding) na única rota
  pública do sistema.
- **Correção sugerida**: emitir o evento de `RATE_LIMITED` com **amostragem** (ex.: 1 por janela de IP, ou
  agregado a cada N rejeições) — ou, mantendo 1:1 por política, **registrar o custo medido como limite declarado
  no `VERIFY`**, que é o que o próprio RK-04 pede ("Registrar o custo no VERIFY se o volume medido incomodar") e
  não foi feito (não existe `VERIFY.md`).

### A-06 · "A causa fica attachada **para o log**" — mas ninguém escreve esse log
- **Local**: `AuthServiceImpl.java:140-141` (catch-all) × `AuthServiceImplTest.java:157-159` (justificativa da
  asserção) × `GlobalExceptionHandler.java:202-222`.
- **Problema**: a causa é attachada e **nenhum** ponto do caminho a registra. `handleBase` (`:202-222`) **não tem
  nenhuma chamada de log**; o único `@RestControllerAdvice` do backend é ele (`grep -rn RestControllerAdvice`
  retorna 1 arquivo); nenhum componente consome `getCause()` de `DomainException` (`grep getCause()`: apenas
  `BaseException.getDetailMessage`, que também não é chamado nesse caminho); o `log.error` existe só em
  `handleUnexpected` (`:314`), que **não** é acionado porque o `DomainException` é tratado. Com nível default
  (não há `logback*.xml` nem `logging.*` em `application.properties`), o detalhe interno
  (`SQLSTATE 42P01: relation "app_user" does not exist`) não é escrito em lugar nenhum.
- **Impacto**: duplo. (1) O comentário do teste (`:158`) afirma uma finalidade que o código não cumpre — a próxima
  pessoa que mexer no catch-all vai confiar nele. (2) Operacionalmente, uma falha inesperada no login agora
  responde 400 genérico **e** não deixa evidência server-side: o defeito de observabilidade que o próprio ciclo
  combate (D-13) reaparece, um nível acima, para a classe "falha inesperada". Não é regressão (antes o detalhe
  também não ia ao log — ia ao cliente), é lacuna herdada que a mitigação declarada diz estar coberta.
- **Correção sugerida**: `log.error("auth_unexpected", e)` (ou `log.error("authentication failed", e)`) **antes**
  de converter para o `DomainException` genérico, mantendo o corpo genérico ao cliente; e ajustar o `.as(...)` do
  teste para refletir o que existe de fato.

### A-07 · A declaração do remanescente de D-14 está correta onde está, mas **não** está atualizada onde deveria
- **Local**: `workflow-state.json:1067` (`consequencia_tecnica_da_opcao_b`) ×
  `.spec/bugs/security-login-hardening/TASKS.md:195` e `:23-52` × `.agents/rules/security-standard.md:614-615`.
- **O que está correto**: o texto de `workflow-state.json:1067` é preciso e suficiente **em conteúdo** —
  nomeia que a correção ficou na origem, que `GlobalExceptionHandler.handleBase (:202-205)` continua devolvendo
  `ex.getMessage()`, que a **classe** do defeito segue aberta e que D-14 fica **parcial**. Confere com o código
  (`GlobalExceptionHandler.java:205`, inalterado) e com a restrição de escopo do ciclo. O mesmo vale para o
  inventário de limites (`workflow-state.json:1069`), que nomeia o oráculo de tempo e a ausência de cobertura de
  `TenantAccessDeniedException`.
- **O que falta**: o remanescente **não vive em nenhum artefato do ciclo**.
  - `TASKS.md:195` ainda diz "**Aguardando decisão humana**" (fase B1), e `§1` continua listando BUG-01/BUG-02 como
    comportamento atual; a ratificação da opção (b) e a decisão sobre o oráculo de tempo não estão registradas nele.
  - `.spec/bugs/security-login-hardening/` contém **apenas** `TASKS.md` — não há `VERIFY.md`, que é o lugar que a
    própria spec (`TASKS.md:160`, `:185`, `:207-210`) aponta três vezes para registrar limites e waiver.
  - `security-standard.md:614-615` mantém **D-13 "🔴 aberto"** e **D-14 🟠 parcial** citando `AuthServiceImpl.java:99-111`,
    `:135` e `:117` — linhas que **já não existem como descrito** (foram corrigidas para `:123` e `:141`). O inventário
    aponta para o passado e omite o remanescente real (`GlobalExceptionHandler.java:205` sozinho).
- **Impacto**: rastreabilidade. O portão existe tecnicamente (está num JSON sob
  `roadmap_program/prd_onda0_2026_10_16/bugfix_b2_2026_10_16`) e não existe auditavelmente no artefato do ciclo nem
  na fonte da verdade de segurança — a mesma classe de furo que o próprio `workflow-state.json:1063-1066` registrou
  como "regra derivada" para a ratificação.
- **Correção sugerida**: (1) atualizar as linhas D-13/D-14 do `security-standard.md` (D-13 → fechado pela origem,
  com ponteiro para `AuthServiceImpl.java:166-168`; D-14 → parcial, remanescente = `GlobalExceptionHandler.java:205`);
  (2) escrever o `VERIFY.md` do ciclo com as decisões ratificadas (opção (b), oráculo de tempo como limite, limite
  RK-06 de canal, ausência de cobertura de `TenantAccessDeniedException`) — corrigindo o mecanismo do oráculo
  conforme A-04; (3) marcar em `TASKS.md:195` o estado real (B1 aprovado, B2 executado, opção (b) ratificada).

### A-08 · `workflow-state.json:1054` — "5 chamadas `logAuthFailure`": são **6**
- **Local**: `workflow-state.json:1054` × `AuthServiceImpl.java:93, 97, 103, 109, 114, 122`.
- **Problema**: o inventário do diff diz "5 chamadas". São **6** call-sites para 5 motivos (o motivo
  `INVALID_CREDENTIALS` aparece duas vezes — e-mail inexistente e senha incorreta, que é justamente o desenho
  correto). `grep -c "logAuthFailure(LoginFailureReason"` = 7 (6 chamadas + a declaração em `:166`).
- **Impacto**: baixo, mas é erro de inventário em item que serve de prova de escopo do B2 ("um arquivo, 33/2"), num
  ciclo cuja lição foi exatamente "contagem errada vira conclusão errada" (`A_QUEDA_ERA_FALSA`).
- **Correção sugerida**: corrigir para 6.

---

## 5. Achados — 🟢 sugestões

- **S-01 · enum aninhado** — `AuthServiceImpl.java:151-157` declara `private enum LoginFailureReason` dentro da
  classe de serviço. `AGENTS.md` ("Each enum in its own file") e `.agents/rules/backend-coding-standards.md`
  ("Enums em arquivos separados: NUNCA declarar enums dentro de entidades. Cada enum em seu próprio `.java`")
  — este último redigido sob a seção de **entidades**. Leitura irrestrita do `AGENTS.md` → violação; leitura
  escopada da regra detalhada → tolerável. Não cruza fronteira de módulo e é `private`, então o impacto é zero.
  Correção mecânica: extrair para `identity/impl/.../service/LoginFailureReason.java` (ou declarar a exceção no
  `AGENTS.md`, se a intenção for permitir enums privados de conveniência).
- **S-02 · sentinela tautológico** — `AuthServiceImplSecurityLogTest.java:53` + `:210`: `TOKEN_SENTINEL`
  ("sentinel-jwt-token") **nunca é injetado em nada** (não é valor de retorno de mock, não entra em request): a
  asserção `doesNotContain(TOKEN_SENTINEL)` não pode falhar. Para valer, o token precisaria existir em runtime —
  ex.: `doReturn(TOKEN_SENTINEL).when(jwtProvider).generateToken(...)` num caso de sucesso assertado no mesmo
  método (como `AuthServiceImplTest.java:109,122` já faz com `"jwt-token"`).
- **S-03 · hash de senha não assertado** — `AuthServiceImplSecurityLogTest.java:55` e `:89` põem `$2a$10$hash` no
  fixture (logo existe em runtime) e a metade negativa (`:204-212`) **não** assere sua ausência, apesar de
  "hash de senha" ser item explícito de `security-standard.md:284`. `doesNotContain(HASH)` sairia de graça e
  fecharia a lacuna.
- **S-04 · ausência provada em 1 de 5 motivos** — `AuthServiceImplSecurityLogTest.java:192-213` cobre só
  `INVALID_CREDENTIALS`. Aceitável (todas as linhas saem do mesmo helper `:166-168`), mas o título do ciclo fala em
  "log sem PII" para 5 motivos; parametrizar ou repetir a metade negativa nos outros 4 custa pouco.
- **S-05 · rótulo `companyId` engana o investigador** — `AuthServiceImpl.java:161-164` afirma que só o
  "**already-resolved** `companyId`" é divulgado. Em 5 das 6 chamadas (`:93, :97, :103, :109, :114`) o valor é o
  **parâmetro da requisição**, ainda não verificado contra nenhuma membership (a resolução só ocorre em `:120-124`);
  apenas a chamada `:122` tem membership resolvida. Como o campo é `UUID` tipado, não há risco de injeção de
  CR/LF — o problema é de **atribuição**: quem lê `companyId=` no log pode concluir vínculo confirmado do usuário
  com o tenant. Sugestão: renomear o campo para `requestedCompanyId` (ou documentar a semântica).
- **S-06 · literal 429 duplicado entre mock e produção** — `AuthControllerIT.java:148` repete o literal de produção
  `AuthServiceImpl.java:94`. É o **único** pino do literal 429 no canal HTTP e ele é um mock: se a produção mudar a
  mensagem, o IT continua verde. Registrar a limitação (ou pinar a mensagem também na unidade, junto de
  `AuthServiceImplTest.java:192-198`, que hoje só assere o tipo da exceção).
- **S-07 · ver §4 A-08** (5 → 6 chamadas).
- **S-08 · T-07 ancorado em artefato inexistente** — `TASKS.md:161` cita `L1StageBRollbackIT @Nested
  RootMissingSubState`; `find . -name L1StageBRollbackIT.java` retorna vazio (o stage B não foi implementado).
  Sob a opção (b) o T-07 é N/A **pelo próprio condicional** ("obrigatório se a opção (a)…"), mas isso não está
  escrito em lugar nenhum: `TASKS.md:205-206` segue exigindo "com T-07 obrigatório". Registrar "N/A sob (b)"
  fecharia o item sem reabrir nada.
- **S-09 · motivo da exclusão do IP está impreciso e no lugar errado** — `workflow-state.json:1057` justifica
  excluir o IP por ser "entrada controlada pelo atacante". No código atual o valor vem de
  `request.getRemoteAddr()` (`AuthController.java:49`), que é **endereço de socket**, não header — a premissa
  ("entrada do atacante") só passaria a valer atrás de proxy com `forward-headers-strategy` configurado
  (não há configuração em `identity/web` nem em `application.properties`). Ver §7.

---

## 6. Auditoria das decisões ratificadas (avaliação da **declaração**, não reabertura)

| Decisão ratificada | A declaração está correta? | Está localizável? | Veredito |
|---|---|---|---|
| **`BUG-01`/D-13** — um evento de segurança por falha, sem PII | ✅ Correto: 1 linha por motivo (`securityLines == 1` provado nos 5 motivos), motivo enumerado, sem e-mail/senha/hash/token. Sem PII porque não há texto livre interpolado | ✅ `AuthServiceImpl.java:145-168` (javadoc + helper) e `AuthServiceImplSecurityLogTest` | ✅ suficiente |
| **`BUG-02`/D-14 — opção (b)**, com remanescente em `handleBase` | ✅ **Conteúdo correto** (`workflow-state.json:1067`: handler intocado, classe do defeito aberta, D-14 parcial). ⚠️ **Documentação desatualizada** nos dois artefatos normativos (TASKS + security-standard) — A-07 | ⚠️ Só em `workflow-state.json`, sob a chave de PRD; nada no diretório do ciclo, nenhum `VERIFY.md` | ⚠️ **honesta, mas não suficiente onde vive** |
| **Oráculo de tempo** como limite | ⚠️ Espécie correta, **mecanismo errado** (diz "1 vs 2 queries"; o delta é bcrypt) — A-04 | ✅ `TASKS.md:183` (RK-02) + `workflow-state.json:1069` | ⚠️ declarado, impreciso |
| **`TenantAccessDeniedException` sem cobertura** como limite | ⚠️ A frase "endpoint ausente" (`workflow-state.json:1069`) não é verificável como escrita: existe IT de login para 403 com essa exceção (`AuthControllerIT.java:226-239`, mockada, sem asserção de corpo) e **não** existe `@ExceptionHandler` dedicado no `GlobalExceptionHandler` — são duas leituras possíveis. O fato substantivo que a frase acerta é que **`:266` e `:320` não estão pinados por teste** (ver A-03) | ⚠️ Ambíguo: o limite deveria ser reescrito de forma que aponte a linha (`AuthServiceImpl.java:266, :320`) | ⚠️ declarado, mas não localizável com precisão |

**Não reabri** nenhuma dessas decisões: a correção na origem, a recusa de tocar o `handleBase`, o oráculo de tempo
como limite e a ausência de cobertura dedicada permanecem como ratificados. O que está em pauta aqui é apenas se o
texto que as declara descreve o que o código faz — e em dois casos (A-04 e A-07) **não** descreve.

---

## 7. IP e `companyId` no evento de segurança (escolhas — concordar/discordar com argumento)

**Excluir o IP — concordo em manter a exclusão, discordo do argumento como está escrito.** (S-09)
- A favor da exclusão: o `security-standard.md:284-286` proíbe log "montado com valor controlado pelo atacante sem
  saneamento"; a mitigação do projeto existe e é boa (`GlobalExceptionHandler.loggablePath:297-310` — trunca e
  remove caracteres de controle), mas ela é aplicada a **path de rota**, não a IP, e replicá-la aqui seria mais
  código do que a correção de login comporta.
- Contra a premissa: `clientIp` vem de `request.getRemoteAddr()` (`AuthController.java:49`), não de
  `X-Forwarded-For` — é endereço de transporte, e só se tornaria "entrada do atacante" se uma estratégia de
  forward-headers fosse adotada. Ao mesmo tempo, esse mesmo valor é **confiado para a decisão de enforcement**
  (chave do rate limit, `AuthServiceImpl.java:91-92`): admitir o IP para negar o acesso e omiti-lo do evento
  impede o investigador de correlacionar o 429 com a origem — que é o que o OWASP Logging Cheat Sheet recomenda
  registrar (ator/origem).
- **Conclusão**: a escolha é defensável (não é violação de §3.1.16, que não exige IP); o que falta é (a) a
  **declaração viver no artefato do ciclo** (hoje só em `workflow-state.json:1057`) e (b) o motivo ser reescrito
  para o que é verdade neste código ("não incluído: endereço de socket, sem saneamento próprio; a correlação de
  origem fica pelo `reason` + janela de tempo"), em vez de "entrada controlada pelo atacante".

**`companyId=null` no log — correto, e a decisão está certa do jeito que está.**
- Antes da autenticação **não existe** tenant resolvido: `companyId` chega como parâmetro da requisição
  (`AuthController.java:50`) e só é validado contra membership em `AuthServiceImpl.java:120-124`. No login global
  (`companyId` nulo, `:127-131`) e no multi-tenant 300 (`:314-319`), `null` é a informação **honesta**, e omiti-lo
  seria esconder que o evento não tem tenant.
- O que enfraquece a utilidade do evento não é o valor `null` — é o **rótulo** `companyId`, que em 5 das 6 chamadas
  carrega o valor *pedido*, não o *verificado* (S-05). Trocar o nome do campo para `requestedCompanyId` resolve o
  risco de atribuição falsa sem perder o dado. Não pedi inclusão de IP maior que isso: o par
  `reason` + `requestedCompanyId` + timestamp já sustenta investigação de força bruta e de tentativa cross-tenant.

**Fonte única do log — confirmado.** A linha de sucesso (`AuthServiceImpl.java:136`) e a de falha
(`:166-168`) estão na **mesma classe**, e o helper é o único emissor de falha (6 call-sites). O
`LocalAuthenticationProvider` tem logs WARN próprios (`:41,47,52,57`) mas **não** é acionado neste caminho: o
serviço chama `matches` (`:72-77`), que não loga — logo não há evento duplicado por falha de credencial. A
contagem `securityLines == 1` (`AuthServiceImplSecurityLogTest.java:203`) confirma o mesmo no nível do teste.

---

## 8. O que eu **NÃO** consegui verificar

1. **Execução da suíte (H1/H2)** — não rodei Maven (por disciplina de revisão: não gerar artefato de build nem
   interferir na contraprova do `gate.js`). Os números de B2 (UNIT 1105 / IT 820, `BUILD SUCCESS`, 10:29 min,
   0 falhas/0 erros/0 skips) e a **reprodução** da prova por mutação (9 falhas) são **avaliados por leitura**, não
   reproduzidos. A contabilidade 7+2=9 fecha (§2, afirmação 4) e cada asserção é sensível à sua mutação, mas isso
   não é o mesmo que ter visto a suíte vermelha.
2. **Prova de API fora de banda** — `workflow-state.json:1056` (`cmp -s`, backend real em :8080, PostgreSQL
   descartável em :55432, corpo `{"message":"Invalid email or password","status":401}` byte-idêntico). Não subi
   backend nem banco; **não posso confirmar** o `cmp`. O que pude confirmar é que as portas estão livres agora
   (§9), o que corrobora o encerramento, não a execução.
3. **Log real da API** — "1 linha WARN por falha ... zero ocorrência de e-mail, senha, token"
   (`workflow-state.json:1057`): sem artefato de captura no repositório e sem execução, não verificável. A metade
   de unidade, essa sim, foi verificada por leitura (§2, afirmação 3).
4. **Captura de log no JVM do Surefire** — não há `logback*.xml` nem `logging.*` em `application.properties`
   (confirmado), e o projeto tem precedente (`RootGrantSeederImplTest:31,218`, 3 ITs). A captura por
   `OutputCaptureExtension` depende de a inicialização do Logback ocorrer após a substituição do `System.out`;
   **arguido, não medido**. Risco assimétrico a favor do teste: se a captura quebrasse, as asserções de controle
   positivo (`securityLines == 1`, `contains("reason=...")`) **falhariam**, o que descarta passe vazio.
5. **Contagem "~75 asserções que pinam `$.message`"** (`workflow-state.json:1068`) — não é reproduzível como
   "asserções"; medi 79 **ocorrências** de `$.message` em 26 arquivos. Ordem de grandeza confere; o número exato
   como contagem de asserções não.
6. **Processos do relatório de B2** — `lsof` mostra nada escutando em :8080, :55432 e :5173 (corrobora "livres"),
   mas não posso confirmar o que existia no momento da execução, nem que :5173 estivesse em uso por outro projeto.
7. **Auditoria de segurança de stack (`security-review`)** — fora do escopo desta revisão de diff; os itens de
   §5 do `security-standard.md` (D-01…D-16) não foram reauditados aqui.
8. **`globalStatus`/membership de usuário real** — todos os caminhos foram lidos no código, com mocks; não exercitei
   fluxo real de login contra banco.
9. **A decisão ratificada em si** — por instrução, não reabri opção (a) vs (b), nem o oráculo de tempo, nem a
   cobertura ausente de `TenantAccessDeniedException`.

---

## 9. Higiene e confirmações

- **Escopo do diff**: `git diff --numstat` confirma **33 inserções / 2 deleções** em
  `AuthServiceImpl.java` (as 2 deleções são exatamente as duas mensagens internas corrigidas). Os 3 arquivos de
  teste batem com o descrito.
- **Divergência de escopo a registrar**: `git status --porcelain` lista **5** arquivos alterados, não 4 — o quinto é
  `workflow-state.json` (ledger do orquestrador, +30 linhas, bloco
  `roadmap_program/prd_onda0_2026_10_16/bugfix_b2_2026_10_16` a partir de `:1051`). Não é defeito do autor do diff,
  mas é relevante: **é o único lugar onde estão** as declarações de ratificação, dos limites e do remanescente
  (§4 A-07). `code_review_status` no topo do arquivo segue `"passed"`, do ciclo anterior — este parecer é o B3.
- **Nada do ciclo stage B foi tocado**: `git status --porcelain --untracked-files=all` não mostra nenhum arquivo
  de `l1-stage-b-default`/`acl`; `git diff` do `AuthControllerIT` está integralmente no bloco de login. Confirmado
  também que `L1StageBRollbackIT.java` **não existe** no disco (S-08).
- **`h5` corroborado**: `lsof -i` mostra nenhum listener em **:8080**, **:55432** e **:5173**; `docker ps` não
  mostra container descartável correspondente. Nada indica processo órfão do ciclo.
- **Contrato de corpo × consumidor (RK-01) verificado**: o item de maior risco de contrato do `TASKS.md:182`
  ("se o frontend ramificar por mensagem literal, a correção **para**") **não se dispara** — `useAuthStore.ts:87-108`
  ramifica **somente por status** (300/401/403/423/429) e exibe chaves i18n próprias (`auth.errors.*`), nunca o
  `message` do servidor; `authService.ts:109-116` também só olha `status`. Além disso
  `.spec/frontend/auth-onboarding/CONTRACT.md:228` **já documentava** `"User blocked in this tenant"` para o 403 de
  identity: a correção do A-03/caminho 3 **alinhou o código ao contrato documentado**, em vez de quebrá-lo.
- **Nenhum arquivo foi alterado por esta revisão** além da criação deste `REVIEW.md`; nenhum comando de escrita git
  (`add`/`commit`/`checkout`/`branch`/`stash`/push) foi executado. Somente leitura
  (`git status`, `git diff`, `git log`, `git branch --show-current`) e leitura de arquivos.

---

## 10. Contagem final

| Severidade | Qtde | IDs |
|---|---|---|
| 🔴 crítico | **0** | — |
| 🟡 atenção | **8** | A-01 … A-08 |
| 🟢 sugestão | **9** | S-01 … S-09 |

**Veredito: APROVADO COM RESSALVAS.** Produto correto nos dois defeitos do ciclo; status HTTP integralmente
preservado; prova de origem sólida e sensível a mutação. As ressalvas são de **declaração e de prova** — nenhuma
altera comportamento em produção. Antes de B4 declarar o ciclo `Completed`, o autor deveria endereçar A-01,
A-03, A-06 e A-07 (o restante pode ser registrado como débito), e esta revisão volta para nova leitura — no
máximo 3 iterações, conforme a regra.
