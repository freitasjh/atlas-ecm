# REVIEW-CONFIRMATION.md — `security-login-hardening` (iteração 2 — confirmação do B3)

> **Ciclo**: bugfix, `.spec/bugs/security-login-hardening/` (`.agents/rules/workflow-rules.md` §4, fast-track B1→B4).
> **Papel deste documento**: parecer de **confirmação** (iteração 2 do loop de correção). Escopo **restrito** aos
> deltas produzidos depois do B3. Não reabre nada aceito no `REVIEW.md` (B3) e não reabre decisão ratificada pelo
> dono — opção **(b)** (`GlobalExceptionHandler` intocado, D-14 parcial) e opção **(i)** (hash dummy **não**
> implementado) permanecem ratificadas.
> **Nada foi corrigido por este revisor**; nenhum arquivo do ciclo foi alterado além deste relatório.
> **Régua**: `.agents/rules/security-standard.md` (§3.1.16, inventário §5), `TASKS.md`, `REVIEW.md`.

---

## 1. Veredito

**CONFIRMADO COM RESSALVAS** — `0 🔴` · `2 🟡` (novos/residuais) · `3 🟢` (novos).

| | |
|---|---|
| Itens do `REVIEW.md` **fechados** | `A-01`, `A-02`, `A-03`, `A-05`, `A-07`, `A-08` (6 de 8) |
| Itens **parcialmente fechados** | `A-04` (o texto do ledger sobrevive), `A-06` (`log.error` não feito — declarado como limite) |
| `S-01` | **fechado** |
| Bônus fora do loop | `S-02` corrigido (não pedido) e `S-08` fechado (T-07 declarado **N/A** em `TASKS.md:223`) |
| Mudança de comportamento em produção | **nenhuma** (o delta é enum + testes + documentos) |
| Regressão de status/contrato | **nenhuma** encontrada |

O núcleo do ciclo está sólido: as duas correções de produto seguem no lugar, o refactor do enum é **seguro**
(mesmo pacote, *package-private*, 6 *call-sites* intactos, 1 linha por motivo preservada) e a **asserção antes
tautológica do `A-03` foi substituída por uma que pode falhar de verdade**.

As ressalvas são de **declaração** e foram introduzidas/sobrevividas **nesta iteração**:

1. **`N-01` (🟡)** — a linha `D-13` do `security-standard.md` passou a **"🟢 fechado na origem"** com a sentença
   "login **com sucesso e com falha** geram linha de segurança", mas `§3.1.16` exige evento para "**negação de
   autorização**" e os dois caminhos de **negação da cadeia de login não emitem evento nenhum** — e o texto
   antigo da própria `D-13` listava "**negação**" no defeito e no remédio ("logar falha/lockout/deny").
2. **`N-02` (🟡)** — `workflow-state.json:1087` continua dizendo "oracle de **TEMPO** entre **1 e 2 queries**",
   **contradizendo** o `RK-02` corrigido (`TASKS.md:195`) e o próprio bloco B3 do ledger. É prosa que
   **sobrevive à correção que a contradiz**.

Nenhuma das duas exige código de produto ou teste novo: são **edições de texto** (1 linha cada). Como o B4 vai
**congelar** esses artefatos (o `VERIFY.md` nasce deles), o meu parecer as encaminha como *must-fix* de
documentação — ver §9.

---

## 2. Método, e o limite honesto do escopo

- **Leitura no código, nunca no relatório do autor.** Cada item abaixo traz `arquivo:linha` conferido no disco.
- **Não rodei Maven, não subi backend, não reproduzi mutação** (disciplina de revisão — não gerar artefato de
  build nem interferir na contraprova do `gate.js`). Tudo o que dependa de execução está em §7.
- **⚠️ Limite metodológico do `git diff` deste ciclo**: nada do ciclo está *commitado*, logo
  `git diff` é **B2 ∪ iteração-2** — não é possível separar as duas rodadas por `git diff`. A atribuição
  "isto é iteração 2" foi feita **por comparação com as linhas que o `REVIEW.md` (B3) citou** — que continuam
  batendo: `AuthServiceImplTest.java:138-140` (redundância preservada), `:154` (`hasMessage("Authentication failed")`),
  `:248-250` (bloco tautológico, agora substituído), `AuthControllerIT.java:68-75` (helper) e `:161-189`
  (teste T-06, hoje `:170-210`), `AuthServiceImpl.java:166-168` (helper, hoje `:145-154`).
- **`AuthServiceImplSecurityLogTest.java` é *untracked*** (nunca `git add`ado), então o delta `S-02` **não é
  diffável**; comparei com as citações do B3 (o arquivo deslocou +1/+3 linhas e ganhou o segundo login do
  método negativo — §4, pergunta 7).
- Estado do *working tree* conferido com `git status --porcelain`: os 6 arquivos do delta declarado + o
  `workflow-state.json` (mexido pelo orquestrador, não pelo autor) + 3 *untracked*
  (`REVIEW.md`, `AuthServiceImplSecurityLogTest.java`, `LoginFailureReason.java`).

---

## 3. Veredito por item (`A-01`…`A-08`, `S-01`)

| Item | Sev. B3 | Veredito | Evidência no código (arquivo:linha) |
|---|---|---|---|
| **A-01** — IT do T-06 prova menos do que o nome afirma | 🟡 | **fechado na declaração** (a materialização é entregável do B4) | `AuthControllerIT.java:170-185` (javadoc declara "channel half only", "cannot tell unknown e-mail apart from wrong password", "**declared limit, not a fulfilled requirement**") + `:185` (`@DisplayName` renomeado para o que o teste prova) + `:202-209` (`.as(...)` nas duas asserções) ; `TASKS.md:172` (estado no B3 registrado no T-06) ; `TASKS.md:253` (`L-1` exige o registro no `VERIFY.md`) |
| **A-02** — javadoc prometia o que o teste não entrega | 🟡 | **fechado** | `AuthControllerIT.java:64-71` — "What these tests actually pin (A-02 correction)": (a) o status da classe, (b) que o corpo ecoado é o literal da própria classe; "**they do not prove that the handler censors anything**"; "would fail only if the class literal or the class status changed" |
| **A-03** — 3 asserções tautológicas + mensagem real sem pino | 🟡 | **fechado** | `AuthServiceImplTest.java:250-255` — as três `hasMessageNotContaining` **saíram** e entrou `.hasMessage("No membership in company: " + companyId)` (`:255`) com `.as(...)` (`:252-254`) ; sentença generalizante da opção (b) qualificada em `TASKS.md:129-132` |
| **A-04** — mecanismo do oráculo de tempo errado | 🟡 | **parcialmente fechado** | ✅ `TASKS.md:195` (RK-02: "1 query cada `:100`", "bcrypt custo 10 `LocalAuthenticationProvider.java:21,56,76`", "sem hash dummy") + `TASKS.md:254` (`L-2`) ; ❌ `workflow-state.json:1087` **mantém** "oracle de TEMPO entre **1 e 2 queries**" (ver `N-02`) |
| **A-05** — RK-04 subestima o volume | 🟡 | **fechado** | `TASKS.md:197` reescrito (rejeitada × bloqueada, `RateLimiter.java:55-57` devolve `false` sem consumir, `IP_MAX_PER_MINUTE` em `:18`, 1 WARN por requisição rejeitada, OWASP A09) + `L-3` em `TASKS.md:255` ; **citações conferidas no código e exatas** |
| **A-06** — "causa para o log" sem ninguém logar | 🟡 | **parcialmente fechado** (declaração fechada; lacuna permanece declarada) | ✅ `AuthServiceImplTest.java:158-162` (`.as(...)` agora diz a verdade: "preserved and discarded: no component on this path writes it to a log - `handleBase` does not log and is the only advice") ; `TASKS.md:45`, `:114-118`, `:256` (`L-4`) ; ❌ `log.error` **não** foi adicionado (`AuthServiceImpl.java:140-141`) — declarado como limite, **não reabro** |
| **A-07** — remanescente não atualizado onde deveria | 🟡 | **fechado** | `.agents/rules/security-standard.md:614-615` reescritas com citações **exatas** (`:93,97,103,109,114,122` × `:136`, helper `:145-154`; `GlobalExceptionHandler.java:205` = `body(ex.getMessage(), status.value())`, conferido) ; `TASKS.md:205-232` (§6 "decidido" com as duas ratificações) ; `TASKS.md:114` (§1 corrigido) ; `L-1`…`L-4` como insumo do `VERIFY` (ressalva `N-01`) |
| **A-08** — "5 chamadas" quando são 6 | 🟡 | **fechado** | `TASKS.md:258-264` (§7.2: 6 *call-sites*, 5 motivos, `grep -c` = 7) ; `workflow-state.json:1057` corrigido para "6 chamadas … (a revisão B3 contou 6 em :93,97,103,109,114,122)" ; **conferido por grep: 6 chamadas + 1 declaração = 7** |
| **S-01** — enum aninhado | 🟢 | **fechado** | `LoginFailureReason.java:1-19` (arquivo próprio, `enum` em `:13-18`) ; `AuthServiceImpl.java:152` consome ; nenhuma referência fora do pacote (`grep -rn LoginFailureReason`: 8 ocorrências, todas `identity/impl/.../service/`) ; enum aninhado **não existe mais** em `AuthServiceImpl` (grep vazio) |

**Nota de escopo do `A-01`/`A-07`**: ambos dependem do `VERIFY.md`, que **não existe** (a pasta tem `TASKS.md` e
`REVIEW.md`; `find .spec -name "VERIFY*.md"` vazio). Não é omissão desta rodada — o `VERIFY` é entregável do B4, e
o §7.1 foi escrito para ser o insumo dele. Considero os dois **fechados na parte que cabia à iteração 2**, com a
pendência declarada.

---

## 4. As 7 perguntas

### 1. Os 8 itens do `REVIEW.md` fecharam de fato?
**6 fechados, 2 parcialmente** — sempre lendo o código, não o relatório do autor (§3). `A-04` fechou no artefato
do ciclo (`TASKS.md:195`) mas o texto que eu havia citado **também** em `workflow-state.json` **não** foi
corrigido; `A-06` fechou a **declaração falsa** e deixou a lacuna de observabilidade declarada como limite — o que
aceito, porque a declaração agora existe em três lugares (`TASKS §1`, `§3`, `L-4`) e no `.as(...)` do teste.

### 2. As asserções antes tautológicas (`A-03`) agora podem falhar?
**Sim — e a tautologia foi removida, não reembalada.** As três `hasMessageNotContaining("Membership status"/"Login failed"/"Exception")`
sobre `"No membership in company: <uuid>"` sumiram de `AuthServiceImplTest.java` (não aparecem mais no arquivo) e
entrou `:255` `.hasMessage("No membership in company: " + companyId)`:
- **o valor asserido pode aparecer no ponto asserido**: `AuthServiceImpl.java:252` constrói exatamente
  `"No membership in company: " + companyId` a partir do **parâmetro** (não de membership resolvida — conferido);
- **pode falhar**: se a produção voltar ao construtor padrão (`"Access denied for this tenant"`), deixar de
  interpolar, ou interpolar outro valor, o `hasMessage` exato fica vermelho. O elemento discriminante é o `UUID`
  gerado em runtime (`AuthServiceImplTest.java:242`), não o literal — o literal vem da **própria classe sob teste**,
  e é o `UUID` que prova o comportamento.
- **Asserções que pinam literal da própria classe sob teste**: `hasMessage("Authentication failed")` (`:154`) e
  `hasMessage("User blocked in this tenant")` (`:233`) são dessa espécie — provam que o literal está lá e que o
  *catch-all* não voltou a concatenar `e.getMessage()`; não provam nada além disso, e **não** é defeito (o pino
  exato é sensível à reversão, conferido).
- **Asserção nova que não pode falhar** (achado `N-04`): `.satisfies(ex -> assertThat(ex.getCause()).isNull())`
  em `AuthServiceImplTest.java:236`.

### 3. A extração do enum (`S-01`) introduziu risco?
**Não.** (a) **Mesmo pacote**: `LoginFailureReason.java:1` = `br.com.fusionlf.ecm.identity.impl.service`, o mesmo
de `AuthServiceImpl` — `package-private` é visível e não adiciona superfície pública (o javadoc `:9-11` declara
isso); `grep -rn LoginFailureReason` no `backend/` mostra **8** ocorrências, todas no pacote. (b) **Sem mudança de
comportamento**: o corpo do helper é o mesmo `log.warn("auth_failure reason={} companyId={}", reason, companyId)`
(`:152-154`), sem loop nem segunda instrução. (c) **1 linha por motivo preservada**: **6** *call-sites*
(`:93, :97, :103, :109, :114, :122`), cada um imediatamente antes do respectivo `throw`, em ramos mutuamente
exclusivos ⇒ no máximo **1** evento por login rejeitado; `INVALID_CREDENTIALS` aparece **2×** (desenho correto).
Nenhum outro `log.*` no caminho de login (`grep "log\."`: `:136` sucesso, `:153` falha, `:203`/`:212` em
`changePassword`). O teste de log assere `securityLines(output) == 1` nos **5** motivos
(`AuthServiceImplSecurityLogTest.java:118, :133, :145, :156, :174, :189`).

### 4. A edição do `security-standard.md` está correta e contida?
- **(a) Só 2 linhas?** **Sim.** `git diff --numstat` do arquivo = **2 inserções / 2 remoções**, e o diff tem **um
  único hunk** (`@@ -611,8 +611,8 @@`) alterando as linhas `614` (D-13) e `615` (D-14).
- **(b) A nova afirmação é verdadeira?** **D-14: sim, exata** — o remanescente citado, `GlobalExceptionHandler.java:205`,
  é literalmente `Map<String, Object> payload = body(ex.getMessage(), status.value());`, e as origens corrigidas
  (`AuthServiceImpl.java:123`, `:141`) conferem. **D-13: verdadeira para os 6 call-sites citados, mas
  sobre-ampla como escrita** — ver `N-01`. O "sem e-mail/senha/hash/token" é estruturalmente verdadeiro: o helper
  interpola **só** `reason` (enum) e `companyId` (`UUID`), sem texto livre.
- **(c) Não deveria ter tocado mais nada?** **Correto não tocar mais.** O resto do inventário (`D-15`, `D-16`,
  `D-11`, `D-12`) segue como estava; o arquivo não foi reformatado. Concordei no B3 (`A-07`) exatamente com essas
  duas linhas, e a restrição de escopo do ciclo (`RK-07`) as limita.

### 5. As "redundâncias" que o loop não tocou
**São inofensivas — ficam como 🟢, e eu não peço correção.** Os dois pontos são
`AuthServiceImplTest.java:138-140` (senha errada: `hasMessage(exato)` + 2 `hasMessageNotContaining`) e
`:233-235` (membership bloqueada: `hasMessage(exato)` + 2 `hasMessageNotContaining`).
- **Não mascaram**: em ambos, o **pino exato vem antes** e é estritamente mais forte — se a mensagem mudar, o
  teste fica vermelho no `hasMessage`, e nenhum `hasMessageNotContaining` posterior pode "segurar" o resultado. A
  redundância é apenas ruído de leitura.
- **Não são vacuidade de asserção**: a vacuidade do `A-03` era que **nada** na cadeia podia falhar. Aqui há pino
  real na mesma cadeia.
- Único item **novo** da mesma família: `N-04` (o `isNull()` de `:236`), também inofensivo pela mesma razão.

### 6. O `TASKS §7.1` (`L-1`…`L-4`) descreve o que o `VERIFY.md` precisa registrar?
**Sim, na forma** — as 4 linhas (`TASKS.md:253-256`) têm as três informações exigidas: **o que é** o limite,
**onde está declarado** e **o que o `VERIFY` precisa registrar**, e o §7.1 declara que o `VERIFY` ainda não existe.
Ressalvas de conteúdo (não reabro nenhuma decisão):
- **`L-3` pede "o custo medido"** — e **nada foi medido** neste ciclo. Se o B4 não medir, o `VERIFY` tem de
  registrar o não-medido explicitamente, senão a linha nasce inatendível.
- **Falta um limite** para a negação da cadeia de login não logada e para a mensagem de `AuthServiceImpl.java:306`
  não pinada (a irmã do `A-03`: `AuthServiceImplTest.java:391-402` assere só a **classe**) — ver `N-01`.
- O **item 3 do §6** (`TASKS.md:233-234`, E2E por `riskPaths` ou waiver explícito do dono) **não tem decisão
  registrada**, apesar de o §6 estar sob o cabeçalho "**decidido**". Fica como ⓘ para o B4 — não é achado desta
  iteração e o waiver é decisão do dono.

### 7. Surgiu achado novo?
**Sim**: `N-01` 🟡, `N-04` 🟢, `N-05` 🟢 (e `N-02` 🟡 como **residual** do `A-04`, não como novidade). Detalhe em §5.
O refactor do enum e a mudança de nomes de teste **não** produziram achado; a mudança de asserções produziu
exatamente um (`N-04`).

---

## 5. Achados novos / residuais

### 🟡 N-01 · `security-standard.md:614` — `D-13` foi fechada com uma sentença mais larga que o código (e a "negação" ficou fora)
- **Local**: `.agents/rules/security-standard.md:614` (linha `D-13`) × `security-standard.md:280-286` (`§3.1.16`)
  × `AuthServiceImpl.java:250-257` e `:306` × `TASKS.md:253` (`L-1`).
- **Problema em três partes**:
  1. `§3.1.16` exige evento de segurança para "login com sucesso, login com falha, lockout, rate limit atingido,
     **negação de autorização**, mudança de ACL, exclusão de dado".
  2. A `D-13` **antiga** (citada no `A-07`) listava explicitamente "**negação**" no defeito ("falha, lockout e
     negação **não** geram log de segurança") e no remédio ("logar falha/lockout/**deny** com correlação"). A nova
     linha diz apenas "login **com sucesso e com falha**" e marca **🟢 fechado na origem**.
  3. No código, a negação da cadeia de login **não emite evento**: ausência de membership com `companyId`
     informado (`AuthServiceImpl.java:252`, em `resolveCompanyUser`) e ausência de membership ativa no login
     global (`:306`) não chamam `logAuthFailure` — o enum `LoginFailureReason` **não tem** valor para isso e as 6
     chamadas são `:93, :97, :103, :109, :114, :122`. Pela mesma razão, os 400 de entrada em branco (`:85`, `:88`)
     e o *catch-all* (`:141`) também não geram evento.
- **Impacto**: a fonte da verdade de segurança passa a **afirmar conformidade que o código não tem**, num item
  cujo critério é exatamente o `§3.1.16`; e a coluna de remanescente nomeia **só** "a causa do catch-all não é
  registrada em log", o que não cobre a negação não logada. Quem herdar o ciclo lê "🟢 fechado" e não audita.
- **Correção sugerida (texto, sem código de produto)**: estreitar a sentença para o que foi entregue ("as **cinco
  rejeições de política** — `:93,:97,:103,:109,:114,:122` — geram 1 linha com motivo enumerado e sem PII") **e**
  nomear o remanescente ("negação sem direito de acesso (`:252`, `:306`) segue sem evento, `§3.1.16`"), ou
  registrar isso como um `L-5` no `TASKS.md §7.1` para o `VERIFY`. **Não** exijo `DENIED` no enum nesta rodada —
  a correção mínima é **declarar**; transformar em comportamento é decisão de escopo do dono.
- **Não reabre nada ratificado**: é a linha do inventário, não a opção (b).

### 🟡 N-02 · `workflow-state.json:1087` — texto que sobrevive à correção que o contradiz (residual do `A-04`)
- **Local**: `workflow-state.json:1087` (`"limites_declarados_nao_silenciados": "endpoint TenantAccessDeniedException
  ausente; **oracle de TEMPO entre 1 e 2 queries** na cadeia de login"`) × `TASKS.md:195` (`RK-02` corrigido:
  1 query em cada caminho, delta = **bcrypt custo 10**) × `workflow-state.json:1059-1081` (bloco B3, que registra
  corretamente "MECANISMO_ERRADO").
- **Problema**: o `A-04` citava **dois** locais (`TASKS.md:183` e `workflow-state.json:1069`). O `TASKS` foi
  corrigido; o campo do ledger **não** — e o arquivo foi editado nesta mesma rodada (foi feito o `git diff`),
  então a janela existiu. Resultado: a mesma frase "1 e 2 queries" que eu classifiquei como **imprecisa em
  mecanismo e em ordem de grandeza** (o oráculo real é dezenas de ms de KDF, não sub-ms de rede) continua no artefato.
- **Impacto**: rastreabilidade. Quem ler o ledger isolado reavalia o oráculo como desprezível; é a segunda vez no
  ciclo que uma frase errada sobrevive a uma correção correta.
- **Correção sugerida**: trocar o campo por "oráculo de TEMPO = **bcrypt custo 10** ausente no ramo de e-mail
  inexistente (`LocalAuthenticationProvider.java:21,56,76`), **sem hash dummy**; `L-2`". Dono do arquivo é o
  orquestrador — este revisor **não** escreve nele (restrição de escopo).

### 🟢 N-03 · `TASKS.md:275` — "prova por mutação no relatório da rodada de correção (B3)" aponta para artefato que não existe
`TASKS.md:275` ("Ambas vêm com **prova por mutação** no relatório da rodada de correção (B3)") ancora a prova num
documento que **não está no repositório**: `.spec/bugs/security-login-hardening/` contém apenas `TASKS.md` e
`REVIEW.md`; o `workflow-state.json` não tem entrada da rodada de correção; e o `REVIEW.md` é a **minha** revisão
— que, no `§8.1`, declara **não** ter reproduzido a mutação. Mesma classe do `S-08` (âncora em artefato ausente):
**não pede correção**, mas o `VERIFY` do B4 deve escrever "declarado, não reproduzido como artefato" (ou o autor
anexa o log). Por disciplina, **não reproduzi** a mutação — ver §7.1.

### 🟢 N-04 · `AuthServiceImplTest.java:236` — asserção nova que não pode falhar
`.satisfies(ex -> assertThat(ex.getCause()).isNull())` na cadeia da `TenantBlockedException` **não tem como
falhar**: `TenantBlockedException` (`identity/api`) só expõe `(String)` e `()`, e ambos chegam a
`BaseException(String, HttpStatus)` → `super(message)`, sem causa. Nenhuma construção possível a partir de
`AuthServiceImpl` produz causa ⇒ a asserção passa independentemente do valor. **Inofensiva**: está guardada pelo
pino exato `hasMessage("User blocked in this tenant")` (`:233`), que é sensível à reversão. **Sem ação** — é
redundância, não mascaramento (por isso `🟢`, não a trato como o `A-03`).

### 🟢 N-05 · precisão de citação (duas ocorrências, informativo)
1. `TASKS.md:256` (`L-4`) cita `GlobalExceptionHandler.handleBase (":202-222")`; o método vai até `:223`
   (a linha citada como última, `:221`, é o `return`, e o `}` fecha em `:223`). **Herdado do meu `REVIEW.md §4
   A-06`** — a imprecisão é minha, não do autor; registro para não repetir no `VERIFY`.
2. `TASKS.md:109` ("Onde (1)") ainda cita `AuthServiceImpl.java:117`, a linha **pré-correção**; a remoção está em
   `:123` (como a própria `D-14` corrigida diz). O "Onde (2)" foi atualizado para `:141` e esse não. Cosmético: o
   parágrafo é instrução de plano, não estado.

**Nada pedido para `N-03`, `N-04`, `N-05`.**

---

## 6. Carregado do B3, não tocado pelo loop (sem ação)

O loop foi fechado em `A-01…A-08 + S-01`; o `S-02` foi corrigido de bônus (o `TOKEN_SENTINEL` passou a existir em
runtime — `AuthServiceImplSecurityLogTest.java:216` injeta o token como retorno do mock e `:220` assere
`issued.accessToken()`, de modo que `doesNotContain(TOKEN_SENTINEL)` em `:229` **pode** falhar — verifiquei que a
linha de sucesso loga apenas `userId`/`companyId` em `AuthServiceImpl.java:136`). Permanecem 🟢, **sem pedido de
correção** (o `S-08` saiu: `TASKS.md:223` declara T-07 **N/A** sob (b)):
`S-03` (hash de senha no fixture não assertado), `S-04` (ausência de PII provada em 1 dos 5 motivos),
`S-05` (rótulo `companyId` carrega o valor *pedido*, não o *verificado*), `S-06` (literal 429 do mock — o IT
**melhorou**: `AuthControllerIT.java:157` agora passa o literal de produção), `S-09` (motivo da exclusão do IP,
ainda como "entrada controlada pelo atacante" em `workflow-state.json:1057`).

---

## 7. O que eu **NÃO** consegui verificar

1. **Execução da suíte (H1/H2) e a prova por mutação da iteração 2** — não rodei Maven nem reproduzi mutação. A
   "prova por mutação (2 mutações em cópia, com `md5sum` de restauração)" **não existe como artefato no
   repositório** (ver `N-03`); avaliei as asserções **por leitura**, aplicando o teste "o valor asserido pode
   aparecer no ponto asserido?" (§4, pergunta 2). A restauração por `md5sum` não é verificável e a suíte verde
   herdada do B2 (UNIT 1105 / IT 820) não foi reexecutada.
2. **Separação B2 × iteração 2 por `git diff`** — impossível sem commit (nada do ciclo está *commitado*); a
   atribuição foi feita por comparação com as linhas citadas no `REVIEW.md` (§2).
3. **Delta do `AuthServiceImplSecurityLogTest.java`** — arquivo *untracked* (nunca `git add`ado), logo sem diff;
   comparei com as citações do B3 e li o arquivo inteiro.
4. **Captura de log no JVM do Surefire** — o `AuthServiceImplTest` ganhou `@ExtendWith(OutputCaptureExtension.class)`
   (`:48`) e `contains("Login success userId=")` (`:120`), que exige que o `log.info` de `AuthServiceImpl:136`
   chegue ao `System.out` do teste (nível INFO). Conferi que **não há** `logback*.xml`/`logging.*` no módulo nem
   no `bootstrap` (só `logging.level.springframework.web=WARN` em `application-it.properties`), e que
   **`forkCount=1` + paralelismo desligado** no `bootstrap/pom.xml:294-298` (não há config equivalente em
   `identity/impl`) ⇒ sem contaminação cruzada entre métodos — mas a captura em si é **arguida, não medida**.
5. **Log real da API** — continua sendo prosa (`workflow-state.json:1057` já admite isso, em
   `correcao_do_orquestrador_2026_10_16`); nenhum teste commitado inspeciona o log por HTTP.
6. **`§3.1.16` como requisito de produto** — li a régua textualmente, mas **não** auditei `mudança de ACL` e
   `exclusão de dado` (fora do escopo deste ciclo); a leitura de `N-01` se apoia na letra de `§3.1.16` e no texto
   antigo da própria `D-13`.
7. **Linha `D-13` como "fechado" vs. política do projeto** — se a intenção do dono for considerar "negação de
   autorização" apenas no nível de recurso (ACL/`access-control`), a minha cobrança de `N-01` se reduz a
   **precisão de escopo**; o que permanece verdadeiro em qualquer leitura é que `:252`/`:306` não emitem evento.
8. **`AuthControllerIT` em execução real** (contexto Spring + PostgreSQL): as asserções novas foram lidas, não
   executadas; `jsonPath("$.message")` casa com os literais das classes (`InvalidCredentialsException`,
   `TenantBlockedException`, `AccountLockedException`, `TooManyRequestsException` — todos conferidos em `identity/api`).
9. **Itens que eu já havia declarado não-verificáveis no B3** (`cmp -s` fora de banda, `lsof` do momento da
   execução, contagem "~75 asserções") — seguem não-verificados, e nada nesta iteração mudou isso.

---

## 8. Higiene e confirmação de escopo

- **Nenhum arquivo foi alterado por esta revisão além da criação deste `REVIEW-CONFIRMATION.md`.** Nenhum comando
  de escrita git (`add`, `commit`, `checkout`, `branch`, `stash`, push) foi executado; nenhuma escrita em
  `backend/**`, `TASKS.md`, `security-standard.md`, `REVIEW.md` ou `workflow-state.json`.
- **Não reabri**: opção (b)/`GlobalExceptionHandler` intocado; hash dummy não implementado; a escolha de não
  adicionar `log.error` (declarada como limite) — embora eu a registre como `A-06` **parcialmente fechado**, não
  peço código novo; `N-01` não exige `DENIED` no enum.
- **O delta não tocou nada fora do bloco de login**: `AuthControllerIT` alterado só no bloco de login
  (`:56-210`); nenhum arquivo de `l1-stage-b`/`acl` aparece no `git status`.
- **Mudanças de comportamento em produção nesta iteração: nenhuma.** O delta de produção é a extração do enum
  (`AuthServiceImpl.java` + `LoginFailureReason.java`), mecanicamente neutra; o resto é teste e documento.

---

## 9. Contagem final

| Severidade | Qtde | IDs |
|---|---|---|
| 🔴 crítico | **0** | — |
| 🟡 atenção | **2** | `N-01` (D-13 sobre-ampla / negação sem evento), `N-02` (ledger: "1 e 2 queries") |
| 🟢 sugestão | **3** | `N-03` (âncora de mutação), `N-04` (`getCause().isNull()` inalcançável), `N-05` (citações) |

**Must-fix antes de declarar o ciclo `Completed` (B4)** — texto, 1 linha cada, **nenhum código de produto ou
teste novo**:

1. `N-01` — estreitar a sentença da `D-13` (`security-standard.md:614`) para os 6 *call-sites* entregues **e**
   nomear no remanescente a negação não logada (`AuthServiceImpl.java:252`, `:306`) **ou** registrar isso como
   `L-5` em `TASKS.md §7.1`.
2. `N-02` — trocar o texto de `workflow-state.json:1087` pelo mecanismo correto (**bcrypt custo 10**, sem hash
   dummy) — arquivo do orquestrador.

`N-03`, `N-04`, `N-05` ficam como débito 🟢 e **não** pedem correção.

| Item | Veredito |
|---|---|
| `A-01`, `A-02`, `A-03`, `A-05`, `A-07`, `A-08`, `S-01` | fechado |
| `A-04` | parcialmente fechado (artefato do ciclo ✅ · ledger ❌) → `N-02` |
| `A-06` | parcialmente fechado (declaração ✅ · `log.error` não feito, declarado como limite) |

```json
{
  "review": "REVIEW-CONFIRMATION.md",
  "iteration": 2,
  "scope": "deltas desde a revisão B3",
  "approval_status": "CHANGES_REQUIRED",
  "critical_issues_count": 0,
  "attention_issues_count": 2,
  "suggestion_issues_count": 3,
  "items_confirmed": ["A-01", "A-02", "A-03", "A-05", "A-07", "A-08", "S-01"],
  "items_partial": ["A-04", "A-06"],
  "items_not_confirmed": [],
  "must_fix_before_done": [
    "security-standard.md:614 (D-13) - estreitar a sentenca para os 6 call-sites entregues e nomear a negacao nao logada (AuthServiceImpl.java:252, :306) como remanescente, ou registrar como L-5 no TASKS.md 7.1",
    "workflow-state.json:1087 - substituir 'oracle de TEMPO entre 1 e 2 queries' pelo mecanismo correto (bcrypt custo 10, sem hash dummy); dono = orquestrador"
  ],
  "not_requested": ["N-03", "N-04", "N-05"],
  "product_behavior_changed_by_delta": false,
  "files_confirmed_unchanged_by_reviewer": true
}
```
