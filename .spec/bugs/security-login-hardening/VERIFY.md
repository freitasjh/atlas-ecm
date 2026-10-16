# VERIFY — `security-login-hardening` (Fase B4)

> **ID**: `security-login-hardening`
> **Ciclo**: bugfix (`.agents/rules/workflow-rules.md` §4, fast-track B1→B4). B1 aprovado · B2 executado ·
> B3 revisado · confirmação (iteração 2) feita · B4 = este artefato + commit único.
> **Asserts**: `.agents/skills/sdd-compiler/asserts/verify-gate.md` (3 dimensões).
> **Régua**: `.agents/rules/security-standard.md` (§3.1.11, §3.1.14, §3.1.16; inventário §5 `D-13`/`D-14`).
> **Evidência independente (o que sustenta a Corretude abaixo)**: `REVIEW.md` (B3) e
> `REVIEW-CONFIRMATION.md` (iteração 2). **Não** é a auto-avaliação do autor — este documento
> transcreve os vereditos delas e nomeia o que elas **não** conseguiram verificar.
> **Fontes**: `TASKS.md` (B1 + correções do loop) · `REVIEW.md` · `REVIEW-CONFIRMATION.md` ·
> `AuthServiceImpl.java` · `LoginFailureReason.java` · os 3 arquivos de teste · `GlobalExceptionHandler.java`
> · relatórios de build em `backend/**/target/`.

---

## 0. Placar dos dois defeitos do ciclo

| Defeito | Severidade | Estado no fechamento | O que ficou de fora (nomeado) |
|---|---|---|---|
| **`D-13`** — falha de login sem evento de segurança (`§3.1.16`) | 🔴 no inventário | ✅ **fechado na origem, com escopo estreitado**: as **6 rejeições** de `authenticate` (`:93,97,103,109,114,122` — 5 motivos) emitem **1 linha `WARN`** com motivo enumerado e sem e-mail/senha/hash/token | **negação de autorização sem evento** (`:252`, `:306`) — `L-5`; os `400` de entrada em branco (`:85`, `:88`) e o catch-all (`:141`) também não emitem |
| **`D-14`** — mensagem interna ao cliente (`§3.1.11`) | 🟠 no inventário | 🟠 **parcial, ratificado**: os dois call-sites internos da cadeia de login foram corrigidos **na origem** (`:123` e `:141`) | o **handler** (`GlobalExceptionHandler.handleBase:205`) devolve `ex.getMessage()` a qualquer `BaseException` — opção **(b)**, intocado por decisão do dono |

**Mudança de comportamento em produção no ciclo**: 6 linhas `WARN` novas + 2 mensagens de erro internas
trocadas por literais genéricos. **Nenhum status HTTP mudou** — tabela de 13 caminhos antes×depois em
`REVIEW.md` §3 (`401/403/423/429/400/300/503` intactos, nenhum 401 genérico novo).

---

## Dimensão 1 — Completeness ✅ (com 1 requisito literal não cumprido, declarado)

| Critério (`verify-gate`) | Resultado | Evidência |
|---|---|---|
| Tasks 100% marcadas | ✅ N/A (formal) | Ciclo de bugfix fast-track: o `TASKS.md` **não tem checkboxes** (`grep -c "^- \[ \]"` = **0**) — o rastreio é por `T-01`…`T-07` (§4) e pelo §6/§7 |
| Sem `TODO`/`FIXME`/`HACK` | ✅ | `grep` nos 4 arquivos do ciclo (`AuthServiceImpl`, `LoginFailureReason`, `identity/impl/.../service/` de teste, `AuthControllerIT`) → **zero** ocorrências |
| Sem task pulada sem justificativa | ✅ | `T-07` é **N/A** sob a opção (b), decidido e registrado em `TASKS.md` §6 (o próprio item o condiciona à opção (a); o `handleBase` não foi alterado) |
| BDD/cenários cobertos | ✅ com 1 ressalva | `T-01` (1 linha por motivo, 5 motivos) + `T-02` (ausência de PII/segredo) + `T-03` (sucesso não virou falha) + `T-04` (fonte) + `T-05` (corpo HTTP) entregues. **`T-06` não cumprido no literal** ("com o **serviço real**") — a metade de canal é **limite declarado** (`L-1`), não requisito cumprido |

**Entregue** — `D-13`: helper `logAuthFailure` (`AuthServiceImpl.java:152-154`) + **6 call-sites**
(`:93,97,103,109,114,122`), 1 por rejeição, em ramos mutuamente exclusivos (`INVALID_CREDENTIALS` 2×, de
propósito); enum `LoginFailureReason` extraído para **arquivo próprio** (`LoginFailureReason.java:13-19`,
mesmo pacote, *package-private*); `AuthServiceImplSecurityLogTest` (**7 testes**, todos com controle
positivo `securityLines == 1`). `D-14`: `TenantBlockedException()` sem o enum interno (`:123`) e catch-all
`new DomainException("Authentication failed", e)` (`:141`); os caminhos `:252`/`:306` **não** foram tocados
(nem deviam); `GlobalExceptionHandler` **intocado** (opção (b)).

**Não entregue, nomeado** (não é omissão silenciosa — cada item tem `L-` correspondente ou decisão em §6):

1. evento de segurança para **negação de autorização** (`:252`, `:306`) — `L-5`;
2. `log.error` da causa do catch-all — `L-4`;
3. **hash dummy**/equalização de tempo no bcrypt — `L-2` (decisão: não crescer o diff);
4. **amostragem** do log de rate limit — `L-3` (remanescente aceito);
5. `T-06` com o **serviço real** — `L-1`;
6. `T-07` (não-regressão do 503) — **N/A** por construção sob (b);
7. **cenário E2E de browser** — dispensado (decisão registrada em `TASKS.md` §6 item 3; ver §4 abaixo);
8. itens 🟢 `S-03`…`S-09` do `REVIEW.md` — aceitos como débito, sem pedido de correção;
9. `N-04` (`AuthServiceImplTest` — `satisfies(ex -> getCause()).isNull()` não alcançável) — **inofensivo**
   (guardado por pino exato na mesma cadeia), mantido.

---

## Dimensão 2 — Correctness ✅ (evidência = revisões independentes + relatórios de build; suíte **não** reexecutada nesta fase)

| Critério | Resultado | Evidência |
|---|---|---|
| Build limpo | ✅* | `*` não reexecutado nesta fase. Execução de **B2**: **`BUILD SUCCESS`**, exit 0, 10:29 min (`workflow-state.json:1054`). Comando: `./mvnw clean install -Dintegration.test.skip=false -Pintegration` (a partir de `backend/`), `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu` (Zulu 21.0.8 — presente no `sdkman`; o `java` default do ambiente hoje é 25.0.2-open, logo o `JAVA_HOME` **é** necessário para reproduzir) |
| Testes passando | ✅* | **UNIT 1105** (surefire) / **IT 820** (failsafe) / **0 falhas · 0 erros · 0 skips**. Os relatórios em disco conferem: **118** XML surefire = 1105 testes e **103** XML failsafe = 820 testes, todos `failures=0 errors=0 skipped=0` (mtime `2026-10-16T19:53:43` e `19:58:11`). Contagem feita por parser XML nesta fase sobre `backend/**/target/{surefire,failsafe}-reports` — os novos testes estão neles (`AuthServiceImplSecurityLogTest` 7, `AuthServiceImplTest` 17, `AuthControllerIT` 10) |
| Cobertura mínima (80/90) | ⚠️ **não medida** | JaCoCo **não** foi rodado em nenhuma fase do ciclo; nenhum relatório de cobertura existe. O ciclo é correção em serviço existente — não há `*ServiceImpl` novo. Não alegar conformidade de cobertura |
| Requisitos do ciclo cobertos | ✅ | `D-13`/`D-14` com produto + teste (acima). Veredito do revisor B3: **"APROVADO COM RESSALVAS — 0 🔴 · 8 🟡 · 9 🟢"** (`REVIEW.md:17`, `:459-463`); as duas correções "**fazem o que prometem**" e o achado de maior risco ("catch-all engoliu diferenciação de status") **não se materializou** (`REVIEW.md:24-25`, §3) |
| Itens do `REVIEW.md` (8 🟡) fechados | ✅ 6 + 2 parciais | Confirmação: `A-01`, `A-02`, `A-03`, `A-05`, `A-07`, `A-08` **fechados**; `A-04` **parcialmente** (artefato do ciclo ✅ · ledger ❌ → `N-02`, corrigido pelo orquestrador em `workflow-state.json:1087` — **conferido por leitura**: "este campo dizia 'entre 1 e 2 queries', que e o mecanismo ERRADO… O delta real e o bcrypt custo 10… sem hash dummy"); `A-06` **parcialmente** (declaração ✅ · `log.error` não feito, declarado — `L-4`). Fonte: `REVIEW-CONFIRMATION.md:19-20`, §3 |
| Itens da confirmação (2 🟡 `must-fix`) | ✅ ambos endereçados | `N-01` → `D-13` **estreitada** em `.agents/rules/security-standard.md:614` + `L-5` em `TASKS.md §7.1`; `N-02` → `workflow-state.json:1087` (dono = orquestrador; **não** editado por esta rodada). ⚠️ **`N-01`/`L-5` não passaram por nova leitura independente** — a confirmação os pediu como *must-fix* de documentação e esta rodada os aplicou; **não** há terceiro parecer |
| RBAC | ✅ N/A | Nenhum endpoint, `@HasPermission` ou `SecurityConfig` foi tocado; o alvo é `POST /internal/auth/login` (rota de autenticação, sem `@HasPermission`). `REVIEW.md` §9 confirma escopo do diff limitado ao bloco de login |
| Multi-tenancy / isolamento | ✅ N/A | Nenhuma mudança de persistência ou de query; os caminhos cross-tenant (`300` em `AuthServiceImpl.java:304`, `403` em `:306`) foram conferidos **inalterados** (`REVIEW.md` §3, caminhos 7-8 — **atenção**: as linhas citadas lá são do B3, antes do deslocamento de linhas do loop; as desta linha foram conferidas no disco) |

**Contraprova de sensibilidade (não é execução)**: a contabilidade de mutação do `REVIEW.md` §2 (afirmação 4)
— remover as 6 chamadas ⇒ 7 falhas de log; reintroduzir `"Membership status: " + status` ⇒ 1; reintroduzir
`"Login failed: " + e.getMessage()` ⇒ 1; **total 9**, consistente com o declarado. É **leitura de asserções**,
não mutação reproduzida — tratar como tal (ver Gaps).

---

## Dimensão 3 — Coherence ✅

| Critério | Resultado | Evidência |
|---|---|---|
| Decisão ratificada (b) refletida **no código** | ✅ | `GlobalExceptionHandler.java` **não** aparece no `git status` (intocado) e `:205` segue `body(ex.getMessage(), status.value())`; o remanescente é o handler, e a correção ficou em `AuthServiceImpl.java:123` e `:141` |
| Decisão (b) refletida **nos artefatos** | ✅ | `TASKS.md` §6 ("decidido — opção (b)", `T-07` N/A), `.agents/rules/security-standard.md:615` (`D-14` 🟠 parcial, remanescente `GlobalExceptionHandler.java:205`), `workflow-state.json:1085` (`consequencia_tecnica_da_opcao_b`) |
| Decisão (i) — hash dummy **não** implementado | ✅ | `grep -rni "dummy\|constant.time" backend/identity/impl/src/main` → **vazio**; `TASKS.md` §6 item 2 + `L-2`; o limite nomeia a **ausência** como remanescente |
| Enum em arquivo próprio (regra do projeto) | ✅ | `LoginFailureReason.java:1` (mesmo pacote `...identity.impl.service`), `enum` em `:13-19`; **não** existe mais enum aninhado (`grep "enum LoginFailureReason" AuthServiceImpl.java` → vazio); referências só no pacote (`grep -rn` sobre `backend/identity/impl/src`: 7 em `AuthServiceImpl` + 1 na declaração) |
| Sem vazamento de camada | ✅ | Log de segurança no **serviço** (`AuthServiceImpl.java:136,153`); o controller só extrai o IP e não loga (`REVIEW.md` §2, afirmação 5). `api/` não ganhou dependência de infra |
| Naming conventions | ✅ | `when{Action}_then{Expected}` nos testes; sem Lombok; sem `@Autowired` em campo; sem `@Disabled`/`@Ignore`/`assumeTrue`/`Thread.sleep()` (`REVIEW.md` §2, afirmação 5) |
| Frontend DevTools | ✅ N/A | Sem mudança de frontend (decisão registrada em `TASKS.md` §6 item 3) |

**Contrato público preservado**: o consumidor não ramifica por texto — `useAuthStore.ts:87-108` e
`authService.ts:109-116` decidem **só por status**; e `.spec/frontend/auth-onboarding/CONTRACT.md:228` já
documentava `"User blocked in this tenant"`, de modo que a correção **alinhou** o código ao contrato
documentado (`REVIEW.md` §9). `RK-01` (parada por dependência de texto) **não** se disparou.

---

## Limites declarados (`L-1`…`L-5`) — "o que o `VERIFY` deve registrar", cumprido

| Limite | Registro neste `VERIFY.md` |
|---|---|
| **`L-1`** · `T-06` metade de canal | O texto literal de `T-06` ("com o **serviço real**") **não** foi cumprido; a premissa de substituição ("o IT do módulo não comporta o serviço real") **não** foi verificada; o `AuthControllerIT` **mocka** o serviço e o mock lança a **mesma** exceção para qualquer request (`:185` `@DisplayName` já renomeado para o que o teste prova). A convergência dos ramos é provada **na fonte**, em `AuthServiceImplTest` (`REVIEW.md` §2, afirmação 2). **Limite declarado, não requisito cumprido** |
| **`L-2`** · oráculo de tempo | Mecanismo **correto**: `bcrypt` custo 10 no ramo de senha (`LocalAuthenticationProvider.java:21,56,76`), **ausente** no ramo de e-mail inexistente; os **dois** caminhos fazem **1 query** (`AuthServiceImpl.java:100`); **não** é "1 vs 2 queries" — aquela declaração do B2 estava **errada** (`A-04`). Remanescente = **ausência de hash dummy**; decisão: **não** implementar |
| **`L-3`** · custo de log do rate limit | **O custo NÃO foi medido** — nenhuma medição de volume de log foi feita em nenhuma fase. O que está provado é a **contagem 1:1** por requisição rejeitada (`RateLimiter.java:55-57` devolve `false` **sem consumir** + `AuthServiceImpl.java:93`) — **contagem**, não magnitude. A **amostragem não foi implementada** |
| **`L-4`** · causa attachada sem log | `AuthServiceImpl.java:141` attacha a causa, mas **nenhum** ponto do caminho a registra: `GlobalExceptionHandler.handleBase` (`:202-223`) **não loga** e é o único `@RestControllerAdvice` do backend ⇒ o detalhe é **preservado e descartado**. A correção (`log.error` antes de converter) **não** foi feita — seria escopo novo |
| **`L-5`** · negação de autorização sem evento | `§3.1.16` exige evento para "**negação de autorização**" e os dois caminhos de negação da cadeia de login **não emitem nada** (`AuthServiceImpl.java:252`, `:306`); o enum `LoginFailureReason` **não tem** valor para isso. A `D-13` foi **estreitada** para as 6 rejeições entregues (`.agents/rules/security-standard.md:614`) e a negação não logada ficou como **remanescente nomeado** — **não** entregue nesta rodada (a correção mínima ratificada foi **declarar**) |

---

## Gaps declarados (arredondar para verde seria pior que não ter `VERIFY`)

| ID | Gap | Impacto / o que **não** está provado |
|---|---|---|
| **G-1** | **A prova de mutação não tem artefato** e **não** é reproduzível por terceiro a partir do repositório: nada do ciclo está commitado em separado, não há log de mutação anexado, e **nenhum** revisor a reproduziu (`REVIEW.md` §8 item 1; `REVIEW-CONFIRMATION.md` §7 item 1). A contabilidade 7+1+1=9 existe só como **leitura de asserções** | "9 falhas" é **declarado, não reproduzido**. `REVIEW-CONFIRMATION.md:212` recomenda exatamente este registro |
| **G-2** | **`T-06` — metade de canal** (o `IT` mocka o serviço; prova "o 401 não reflete a requisição", não a convergência) | `L-1`; a equivalência anti-oracle no canal HTTP **não** está provada por este teste |
| **G-3** | **Log da API observado, não assertado**: nenhum teste inspeciona o log de uma execução real; o que existe no canal HTTP (`AuthControllerIT.assertNoInternalDetail:77-84`) assere o **corpo**, não o log (`REVIEW.md` §2 afirmação 3; `REVIEW-CONFIRMATION.md` §7 item 5) | A metade "log sem PII **na API**" é **prosa** (`workflow-state.json:1057`), não asserção |
| **G-4** | **Suíte não reexecutada nesta fase nem pelas revisões** (`REVIEW.md` §8 item 1; `REVIEW-CONFIRMATION.md` §7 item 1): os números 1105/820 vêm da execução de B2; nesta fase foram **conferidos** nos relatórios XML em `target/` (`mtime` 2026-10-16 19:53/19:58), que **não** são artefatos versionados e **não** provam, por si, que correspondem ao byte atual de cada arquivo do ciclo | "Build limpo / testes passando" = ✅ **condicional** à execução do autor |
| **G-5** | `cmp -s` **fora de banda** (backend real + PostgreSQL descartável, B2): sem artefato no repositório — não confirmável por terceiro (`REVIEW.md` §8 item 2) | Corpo 401 byte-idêntico é **declarado**; a convergência dos ramos **dentro** do serviço é que está provada por teste |
| **G-6** | Captura de log no JVM do Surefire (`OutputCaptureExtension`) **arguida, não medida** — não há `logback*.xml`/`logging.*` no módulo; risco assimétrico a favor do teste (se a captura quebrasse, os controles positivos falhariam) (`REVIEW-CONFIRMATION.md` §7 item 4) | A captura funciona na prática (7 testes verdes em disco), mas não foi medida como mecanismo |
| **G-7** | **`N-01`/`L-5` sem terceiro parecer**: a confirmação pediu a estreitar como *must-fix*; esta rodada a aplicou, mas **não** houve nova leitura independente da linha corrigida nem da `L-5` | Não repetir o erro do ciclo: as 2 correções do loop **foram** confirmadas; **estas** (texto de fechamento) são novas e auto-aplicadas |
| **G-8** | **Cobertura não medida** (JaCoCo não rodado) | O critério 80/90 do `verify-gate` **não** tem evidência neste ciclo |
| **G-9** | Débito 🟢 herdado, **não** corrigido: `S-03` (hash do fixture não assertado), `S-04` (ausência de PII provada em 1 dos 5 motivos), `S-05` (rótulo `companyId` carrega valor *pedido*), `S-06` (literal 429 do mock), `S-09` (motivo da exclusão do IP impreciso), `N-04` (`getCause().isNull()` inalcançável) | Aceitos; `N-04` **inofensivo** |

**Gaps fechados nesta rodada** (do relatório de confirmação): `N-01` → `security-standard.md:614` + `L-5`;
`N-03` (âncora de mutação) → `TASKS.md` §7.3 aponta para `REVIEW.md` §2 e para `workflow-state.json:1055` e
declara a ausência de artefato; `N-05` → citação `:117` → **`:123`** (`TASKS.md:109`) e
`handleBase (":202-222")` → **`:202-223`** (`L-4`); `L-3` → custo declarado **não medido**; `§6` item 3 →
decisão do E2E registrada.

---

## Decisões ratificadas — estado no fechamento

| Decisão | Como foi ratificada | Refletida em |
|---|---|---|
| **(b)** correção na origem, `GlobalExceptionHandler` intocado, **`D-14` parcial** | Ratificação por escrito do dono (`workflow-state.json:1083-1085`, `TASKS.md` §6) | Código (`:123`, `:141`; handler intocado) + `security-standard.md:615` + `TASKS.md` §6 + `workflow-state.json:1085` |
| **(i)** hash dummy **não** implementado | Decisão explícita de não crescer o diff (`TASKS.md` §6 item 2) | `grep` vazio; `L-2` |
| **`T-07` N/A** sob (b) | Decisão do portão (`TASKS.md` §6) | `TASKS.md:223` (item declarado N/A) |
| **E2E de browser dispensado** | Decisão registrada nesta rodada (`TASKS.md` §6 item 3) | `TASKS.md` §6 item 3: correção **backend-only** ⇒ `workflow-rules.md` §4 Fase 3 ("*Correção só-backend pula esta etapa*"); verificação equivalente **por API** — registrada como **fora de banda** (`G-5`), **não** como waiver silencioso |
| **IP excluído do evento** | Escolha do autor, motivo **impugnado** pelo revisor (`REVIEW.md` §7, `S-09`) | Mantida a exclusão; o motivo como escrito ("entrada controlada pelo atacante") segue impreciso — débito (`G-9`) |

---

## Resultado Final

```
VERIFY STATUS: APPROVED ✅ (com limites e gaps declarados)

Bloqueadores: nenhum. Zero 🔴 em todas as fases (REVIEW.md: 0 🔴 / 8 🟡 / 9 🟢;
REVIEW-CONFIRMATION.md: 0 🔴 / 2 🟡 / 3 🟢, ambos os 🟡 de documentação, endereçados).

Dimensões:
- Completeness ✅ — 2 defeitos entregues com o escopo declarado; 1 requisito literal (T-06) não
  cumprido e nomeado como L-1; T-07 N/A justificado; zero TODO.
- Correctness ✅* — *sem reexecução de suíte nesta fase: evidência = revisões independentes +
  relatórios de build em target/ (1105 unit / 820 IT / 0 falhas). Cobertura não medida (G-8).
- Coherence ✅ — decisões (b) e (i) refletidas no código e nos artefatos; enum em arquivo próprio;
  contrato público preservado (consumidor ramifica só por status).

Gaps: G-1 (mutação sem artefato) · G-2 (canal do T-06) · G-3 (log da API observado, não assertado) ·
G-4 (suíte não reexecutada pelas revisões) · G-5 (cmp -s fora de banda) · G-6 (captura Logback
arguida) · G-7 (N-01/L-5 sem terceiro parecer) · G-8 (cobertura não medida) · G-9 (débito 🟢 herdado).
```

**Veredito do ciclo**: **`D-13` fechado na origem com escopo estreitado; `D-14` parcial por decisão
ratificada — ciclo encerrado em B4 com 0 🔴 e limites/gaps declarados.** Os 5 limites (`L-1`…`L-5`) e os
9 gaps acima são o que sobra; nada foi arredondado para verde.
