# gate-contract — prosa descreve, runtime nega (DOC-01)

> Regra normativa de **descrição**, não de enforcement (mesmo estatuto de
> `.agents/rules/harness-config.md`: SPEC §2, linha "`.agents/rules/*.md` —
> política descritiva — ❌ não bloqueia").
> **Regra do DOC-01:** toda afirmação de gate nesta prosa cita o mecanismo
> que a sustenta (RUNTIME-CONTRACT ou SPEC). Linha de gate sem citação =
> gate órfão = defeito. Nenhuma linha aqui nega tool por si só.
>
> **Escopo deste arquivo neste destino (`atlas-ecm`).** O texto abaixo é o
> **contrato do repo do harness** (`/home/joao/fusionlf/wsProjeto/harness`),
> instalado em todo destino pelo `installer`. **Nem todo mecanismo citado
> existe aqui.** Estado medido neste destino: `scripts/static-checks.mjs`
> **não existe** · `.opencode/plugins/__tests__/` **não existe** ·
> `installer/` **não existe** · `.github/` **não existe** (⇒ **não há CI**) ·
> `git remote -v` **vazio** (sem remote) · **sem pre-commit** (`.git/hooks/`
> só tem `.sample`). Onde a linha cita CI, hook ou runner **do repo do
> harness**, ela descreve o contrato **de lá**; **neste destino** o nível cai
> para **🔴 aberto** (o gate simplesmente **não roda**). Níveis (mesmo
> vocabulário de `.agents/rules/security-standard.md` §1.2): 🟢 runtime ·
> 🟠 parcial · 🟡 processo · 🔴 aberto. Conferir com:
> `ls scripts .github installer .opencode/plugins/__tests__ 2>&1` · `git remote -v`.

## 1. Onde mora cada negação

| # | Afirmação de gate | Mecanismo (citação obrigatória) | Garantia declarada |
|---|---|---|---|
| I1 | `task` sem bloco PICCO válido ⇒ deny; tag `<open_questions>` obrigatória, vazia = válido; E1/E2 ausentes ⇒ deny, E3–E6 ⇒ aviso | `gate.js` em `tool.execute.before` — único primitivo de deny é `throw` (SPEC ADR-001); contrato exato da tag (SPEC ADR-004); input `{tool,sessionID,callID}` + `args` (RUNTIME-CONTRACT §4) | 🟢 garantido (SPEC §7.1) |
| I2 | `Completed` exige escrita pela via estruturada + contraprova por re-execução; próximo `task` exige `Completed` + `harness_status` + `code_review_status` do ciclo anterior | `gate.js` âncoras A (path-check em `args.filePath`/`args.patchText`, dois shapes de `write` — RUNTIME-CONTRACT H6) + B (state anterior) + re-execução do comando selado (SPEC ADR-008, ADR-002) | 🟠 parcial — escape por escrita fora da allowlist; a **rede final** seria o CI do repo do harness (SPEC §7.1), **que não existe neste destino** (`.github/` ausente) ⇒ aqui o escape **não tem rede automática** |
| I3 | zero path/comando de projeto hardcoded em rules e plugins | check estático V3 — `grep` por literais (SPEC §12 V3); dados vêm de `harness.config.json` (SPEC ADR-003) | 🟠 parcial no repo do harness (o check roda no `commands.suiteFull` **de lá**) · **🔴 aberto neste destino**: o `scripts/static-checks.mjs` **não existe** aqui e não há CI ⇒ o check **não roda** |
| I4 | nenhum portão confiável existe apenas como prosa | auditoria manual periódica H7 — invariante **de processo**, não auto-enforçável (SPEC §7.1 I4) | 🟡 processo — declarado como tal, não como garantia (SPEC §7.1) |
| I5 | `orchestrator`/`code-reviewer`/`ux-designer` sem `write`/`edit` | `opencode.json` (`tools.write/edit: false`) — camada nativa, grosseira (SPEC §2, ADR-001) | 🟢 literal · 🟠 intenção — `bash` contorna (SPEC §7.1) |
| I6 | batch concluído não inicia o próximo sem pausa HITL; exceção: loop `developer-engineer → code-reviewer` (2 calls) | `hitl-guardrail.js` bloqueante; fronteira de turno via `chat.message` (1 call site — RUNTIME-CONTRACT §2); definição precisa de batch vs loop (SPEC §7.2) | 🟠 parcial (SPEC §7.1) |
| I7 | nunca executar `pkill -f`; `bash` contendo o padrão ⇒ deny | `gate.js` por parse de comando — **evadível** (`bash -c`, `python -c` — SPEC §7.3 fixture de evasão); `permission.bash` casa comando, não alvo (RUNTIME-CONTRACT H4); rede final = CI (SPEC ADR-007) — **não aplicada neste destino** (sem CI) ⇒ aqui o parse do `gate.js` é a única barreira | 🟠 parcial (SPEC §7.1) |
| I8 | `DenyError` ⇒ deny; qualquer outro erro ⇒ allow + log `error` | contrato tipado do dispatcher: `catch (e) { if (e instanceof DenyError) throw e; … }` (SPEC ADR-006); `throw` propaga sem `catch` no dispatcher (RUNTIME-CONTRACT §2) | 🟢 garantido (SPEC §7.1) |
| I9 | não-orquestrador não escreve em path protegido, por nenhuma via (incl. `bash`) | CI + pre-commit revertem/falham commit sem trailer `Harness-Gate-Change` (SPEC ADR-007); parse no gate é defesa em profundidade, evadível (SPEC §1 ADR-007) | 🔴 não garantido por runtime · **🔴 aberto neste destino**: o passo 0 (remote + CI + pre-commit) **não** ocorreu — `git remote -v` vazio, sem pre-commit ⇒ o trailer `Harness-Gate-Change` é **convenção**, não mecanismo |
| I10 | motivo de negação sem segredo no log | scrub antes do log (SPEC RF-12, §7.1 I10) | 🟢 garantido (SPEC §7.1) |
| I11 | mapa `sessionID → agente` disponível aos gates que precisam | alimentado por `chat.message` / `chat.params` (`chat.params` inclui `agent` — RUNTIME-CONTRACT §4); `tool.execute.before` não traz o agente (SPEC §3) | 🟢 garantido (SPEC §7.1) |
| I12 | ordem config → schema → gate(warn) → enforce respeitada | checklist de rollout (SPEC §16, ADR-010) — processo | 🟡 processo (SPEC §7.1) |
| RF-01/RF-02 | config ausente/inválido ⇒ fail-closed com mensagem; comandos sempre resolvidos do config | `gate.js` loader (SPEC §8 RF-01/RF-02); `gates.*` do config é informativo, não desliga nada (SPEC ADR-009) | mecanismo em `gate.js` (Batch 4) |
| RF-04 | `Completed` sem `harness/<demand>.json` ⇒ deny; contagens divergentes ⇒ deny | contraprova por re-execução + selo `sha256` do comando (`sealed-command-mismatch` — SPEC ADR-002/U6=b) | mecanismo em `gate.js` (Batch 4) |
| KILL | desligar gates = env `HARNESS_GATES=off` no processo host; `harness.config.json` **não** desliga | leitura de env no `gate.js` (SPEC ADR-009); fato: config é gravável por `bash`, logo não pode ser kill-switch (SPEC §1 ADR-009) | 🟢 por construção (SPEC §15) |
| TIME | re-execução além de `contraproveTimeoutMs` ⇒ deny `contraprove-timeout` | veredito do gate, não exceção de plugin (SPEC ADR-002) | mecanismo em `gate.js` (Batch 4) |

| V15 | nenhuma referencia de rede em `installer/` (builtins, libs HTTP, globais, comandos child_process da classe fechada) | check estatico `checkV15` em `scripts/static-checks.mjs` (varre `installer/`; roda no `commands.suiteFull` do **repo do harness** via `harness.config.json`; bounds anti-ReDoS POR FORMA — string-unica {0,4} pares flag+arg antes do subcomando, array {0,200} chars antes do subcomando; teste de tempo <50ms nos dois caminhos) — **não aplicado neste destino**: `scripts/` e `installer/` **não existem** aqui e não há CI | 🟠 parcial no repo do harness · **🔴 aberto neste destino** — arestas declaradas: comando em variavel (`--suite-command`/`commands.suiteFull` lido em runtime — E1), alias de global/fetch (E2), specifier construido (E3), builtins internos fora da lista (`node:_http_agent` — E4), array-form com elemento quotado em qualquer posicao (E5), comandos de rede fora da lista fechada (E6), padrao dividido entre linhas (scan linha-a-linha — E7, nao cacado), alias de require (E8, nao cacado), npx so na forma string-unica (E9, nao cacado); FP residual `npx --version`; varredura e linha-inteira — mencao em comentario tambem bate (intencional); limites dos bounds: >4 pares flag+arg (string-unica) ou elemento de array >200 chars antes do subcomando git/pkg nao casa |

## 2. Não-promessas explícitas (o runtime NÃO tem — RUNTIME-CONTRACT §3/H5, §6)

1. **Prosa não é negada.** Nenhum hook bloqueia declaração em linguagem
   natural (RUNTIME-CONTRACT H5). "Declarou pronto em prosa e parou" é
   fuga de processo, coberta por regra de processo + âncora B no
   encadeamento (SPEC ADR-008) — nunca afirmar bloqueio de prosa.
2. **`permission.ask` não existe.** 0 call sites no binário
   (RUNTIME-CONTRACT §2, H1). Nenhum gate o usa; asserção de contrato
   `permission-ask-absent` (SPEC §7.3).
3. **`output.system = string` não propaga** (RUNTIME-CONTRACT H2);
   nenhum plugin re-injeta regra por esse hook (SPEC §6).
4. **Não existe evento de bus `tool.execute.after`** (RUNTIME-CONTRACT H3);
   handlers que filtram esse nome de evento **nunca disparam** (SPEC §7.3
   `bus-event-dead-handler`). Observação usa o hook confirmado
   `tool.execute.after` (7 call sites — RUNTIME-CONTRACT §2).
5. **Contraprova = consistência, não cobertura.** Cobertura de cenário de
   risco vem de `escalateOnRisk` (SPEC §5.1, §14): mudança em `riskPaths`
   exige evidência E2E do fluxo afetado. Suite verde + bug P0 = lacuna de
   cobertura, não falha da contraprova (RUNTIME-CONTRACT §6, caso ACL/ECM).

## 3. Higiene de prosa (vale para rules, skills e AGENT.md)

- Afirmar "bloqueia/nega/impede/garante" só com citação da linha da §1.
- Nível de garantia sempre explícito: 🟢 runtime · 🟠 parcial/CI-dependente · 🟡 processo · 🔴 declarado-aberto.
- `code-reviewer` (nome desde o RENAME, Batch 7 — SPEC §23/U11):
  veredito dele é parecer; o bloqueio é a
  âncora B lendo `code_review_status` (SPEC ADR-008, §5.3).
