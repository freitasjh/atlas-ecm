# Brain pendente — B8.2 (MCP indisponível, HTTP 410)

> `brain_store`/`brain_search` retornam **HTTP 410 Gone** para o `qa-engineer` (D-8 no evidence) **e para o
> orchestrator** em 2026-09-26. Conteúdo abaixo para replay quando o Brain MCP voltar. Não é dívida de produto;
> é indisponibilidade de infraestrutura de memória. **Reproduzir assim que `brain_ping` responder.**

## Nota 1 — contagem de teste escrita à mão é prova inválida
Layer: `regras` · path: `atlas-ecm/testes/contagem-de-teste-vem-do-artefato` · scope: `projetos`

**Contexto.** B8.2 reportou `852 surefire + 563 failsafe = 1415` e "delta = +26 = soma exata das classes novas,
logo nada foi removido". O review contou direto dos `TEST-*.xml`: real **850 + 565 = 1415** — nenhum dos dois
números declarados existe. Contagem por classe errada em 3 de 7 (as com `@Nested`/parametrizado):
`AclPerformanceIT` 7→16, `AclAuditTransactionIT` 1→7, `EveryoneAuditRollbackIT` 3→6.

**Por que a reconciliação era inválida.** A "soma exata" foi ela própria mal calculada; e "nada foi removido
porque o delta fecharia" é circular — o delta fecha justamente porque ninguém conta `@Nested` e parametrizados.

**Regras.**
1. Contagem sempre do artefato: `tests=` do `TEST-*.xml`. `grep -c '@Test'` casa `@TestPropertySource` e ignora
   `@Nested`/`@ParameterizedTest`/`@RepeatedTest`.
2. Split que não bate com o total → o split está errado; publicar o número derivado dos XML. Referência de
   comparação que não reconcilia → corrigir a referência (marcando inválida) em vez de culpar o pre-gate.
3. Métrica de performance só vale se estiver em artefato: o XML do Failsafe só dá tempo total. p50/p95/max por
   entrada precisam ser **emitidos em stdout** e colados na evidência. Número só em prosa não é auditável.
4. "Reutilizado sem alteração" é afirmação verificável — neste caso `git status` e `mtime` desmentiram.
5. Mutação que não cobre a propriedade central do batch é mutação de cortesia. Em B8.2 as 5 mutações cobriam
   retenção e a duplicação do `EVERYONE_REVOKE`, mas **não** o rollback parcial da auditoria — o headline do SEC-24.

**Corolário para o orquestrador.** Ao repassar números de subagente para o review, verificar dos artefatos antes:
o gate de contagem é ele próprio o objeto do batch.

## Nota 2 — D-1: regra de auditoria duplicada é dívida, não observação
Layer: `regras` · path: `atlas-ecm/access-control/everyone-revoke-duplicado` · scope: `projetos`

`EVERYONE_REVOKE` é decidido em dois lugares independentes (`removalActionOf()` e um ramo em `successEvents()`).
Mutação provou que alterar um **não** quebra o teste do outro — ou seja, a concordância é coincidência de
cobertura, não invariante estrutural. Se um dia os dois divergirem, um caminho audita `GRANT_REMOVED` num
sujeito EVERYONE e o CHECK `chk_acl_audit_event_subject_action` recusa a transação: negação de escrita indevida
(vira 422) em vez de exposição silenciosa. Blast radius: revoke de exposição pública. Centralizar em um único
derivador;两 caminhos passam a chamar o mesmo.

## Nota 3 — mutação que "não compila" instala o jar velho e finge ser resultado
Layer: `regras` · path: `atlas-ecm/testes/mutacao-jar-velho-e-o-guard-de-compilacao` · scope: `global`

**Contexto.** Rodada de correção pós-review do B8.2 (C1/C2/Y1). Duas armadilhas de mutação, ambas
confirmadas na prática, ambas com o mesmo modo de falha: **um build que não rodou parece um build que rodou**.

1. **Stale jar silencioso.** `install -pl <modulo> -DskipTests` com **compilação falha** não instala nada
   e **não apaga o jar anterior**. A mutação seguinte roda contra o artefato da mutação *anterior* e devolve
   um resultado plausível e errado. Pior: com `-q`/`tail` o erro some e olote parece terRodado.
2. **`unreachable statement` como mutação.** Inserir um `throw` incondicional no meio de um método deixa
   o resto do corpo inalcançável e o `javac` **rejeita**. A mutação "deixa a auditoria meio escrita" foi
   escrita assim na primeira tentativa — nunca compilou, e o IT rodou contra o jar anterior.

**Regras.**
1. **Gate de artefato antes de cada rodada de mutação:** after `install`, grep o `.class` no `~/.m2` por uma
   string **literal** do marker. Comentário (`//`, `/* */`) **não** vai para o bytecode — só serve literal.
   Marker em comentário dá falso "mutação aplicada".
2. `if (false)` / `if (true)` também podem ser removidos por compilador; preferir condição **não constante
   em tempo de compilação** (ex.: `if (!events.isEmpty())`) que o javac não consiga dobrar.
3. `install` de módulo que **compila** falha é sinalizado por `clean`, e o `BUILD SUCCESS` é condição
   necessária (não suficiente) — conferir sempre o conteúdo do jar, não só o exit code.
4. **Mutação inerte é achado, não fracasso.** M8 (remover a comparação de fingerprint de
   `AclAuditServiceImpl.handleExisting`) deixou a suíte **verde**: o 409 do IT vem de uma guarda anterior e
   independente (`PermissionApplicationServiceImpl` → `IdempotencyKeyReusedException`). O IT fixa o
   **resultado**, não a **camada** que o produz. Registrado como `TD-ACL-AUDIT-FINGERPRINT-2LDEF` (P3):
   comportamento correto, cobertura da defence-in-depth ausente.

**Generalizável (scope global).** Vale para qualquer prova de não-vácuo por mutação: *a confiança na
mutação é proporcional à prova de que a mutação entrou no artefato*. Sem gate de artefato, a mutação prova
nada — e o resultado mais perigoso é o verde, porque parece sucesso.
