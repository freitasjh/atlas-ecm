# Post-mortem — Instalação do Harness em `atlas-ecm`

**Alvo:** `/home/joao/fusionlf/wsProjeto/atlas-ecm`
**Instalador:** `harness@1.0.0` · `date: 2026-10-14T18:00:41.280Z` (registrado em `.harness-install.json`)
**Autor do relatório:** orchestrator (auditoria forense, read-only — nenhum arquivo do harness foi alterado)
**Data:** 2026-10-14
**Classificação:** a instalação **reportou sucesso** (`checks.passed = true`) mas deixou o harness **parcialmente inoperante** no destino.

---

## 1. Sumário executivo

O instalador copiou 128 arquivos (`.opencode/plugins/**`, `.agents/**`) e gerou `harness.config.json` + `opencode.json` a partir do Q&A. Ao final, gravou:

```json
"checks": { "passed": true, "failed": [] },
"flagged": [], "flaggedResolution": [], "merged": [],
"validationMarks": [
  { "item": "project", "status": "validated" },
  { "item": "stack", "status": "validated" },
  { "item": "suiteCommand", "status": "validated" },
  { "item": "pluginsDir", "status": "validated" }
]
```

**Esse "sucesso" é falso.** A auto-suite do próprio harness — instalada por este mesmo instalador — falha **9 de 20 testes**:

```
$ node --test .opencode/plugins/__tests__/*.spec.mjs
# tests 20
# pass 11
# fail 9
exit=1
```

| Spec (instalado) | Resultado |
|---|---|
| `seal.spec.mjs` | ✅ PASS |
| `config-loader.spec.mjs` | ❌ FAIL |
| `dogfood.spec.mjs` | ❌ FAIL |
| `gate.spec.mjs` | ❌ FAIL |
| `report-schema.spec.mjs` | ❌ FAIL |
| `sdd-checks.spec.mjs` | ❌ FAIL |

A causa não é aleatória: **o instalador entrega artefatos que dependem de coisas que o próprio instalador não entrega**, e a checagem de sucesso (`checks.passed`) **não testa a operabilidade do que foi instalado**.

---

## 2. Escopo e evidência

- `harness.config.json` (destino): `stack=java+vue`, `commands.suiteFull="mvn clean install"`, `evidence.schema=".agents/schemas/harness-report.schema.json"`, `protectedPaths=[".opencode/plugins/**",".agents/rules/**",".agents/schemas/**",".agents/agents/**","opencode.json","harness.config.json"]`.
- `.harness-install.json`: `installed` = 128 entradas; `answers = { project:"atlas-ecm", stack:"java+vue", suiteCommand:"mvn clean install", pluginsDir:"/home/joao/fusionlf/wsProjeto/atlas-ecm" }`.
- `backupDir` = `/home/joao/fusionlf/wsProjeto/.harness-backup-atlas-ecm-2026-10-14T18-00-41-180Z` (fora do repo, por desenho).
- `opencode.json`: `plugin = ["./.opencode/plugins/gate.js", "./.opencode/plugins/harness-validator.js", "./.opencode/plugins/hitl-guardrail.js"]`, `permission.task = "ask"`.
- Os 3 plugins passam em `node --check` (sintaxe OK) — o problema é de **integração/artefatos**, não de parse.

**Reprodução mínima (qualquer pessoa):**
```sh
cd atlas-ecm
node --test .opencode/plugins/__tests__/*.spec.mjs            # 9 falhas
node --test --test-reporter=tap .opencode/plugins/__tests__/*.spec.mjs
```

---

## 3. Falhas encontradas (com evidência)

### F1 — (CRÍTICA) `checks.passed=true` não valida operabilidade pós-instalação
O contrato do instalador diz o que o PASS significa (`SKILL.md` §7):
> "`out.checks.passed === true` significa: **JSONs parseiam, `harness.config.json` existe, nenhum flag pendente, zero adoção de stack alheia** nos arquivos instalados (DENYLIST)."

Nenhum desses critérios:
1. confere que **os paths referenciados pelo `harness.config.json` recém-escrito existem**;
2. executa **a própria suite de testes que o instalador acabou de copiar**;
3. confere que as dependências dos testes instalados resolvem.

**Efeito:** instalação quebrada assinada como `passed`.

### F2 — (CRÍTICA) O `harness.config.json` instalado aponta para um arquivo que o instalador NÃO instala
- `harness.config.json` → `"evidence": { "schema": ".agents/schemas/harness-report.schema.json" }`.
- `installed[]` do manifesto → **NENHUMA entrada `schemas/`** (`[p for p in installed if "schemas/" in p] == NONE`).
- Estado real do destino: `.agents/schemas/` **não existe** (a única cópia é `.agents/bkp/schemas/harness-report.schema.json`, snapshot de 2026-09-29).

`report-schema.spec.mjs` lê exatamente esse path:
```
const SCHEMA_PATH = join(REPO_ROOT, ".agents", "schemas", "harness-report.schema.json");
→ ENOENT: no such file or directory, open '.../.agents/schemas/harness-report.schema.json'
```
**Efeito:** o gate de evidência (validação de `harness/<demand>.json` contra o schema) fica **sem o schema**.

### F3 — (ALTA) Testes instalados importam `scripts/` que não é instalado nem existe
`config-loader.spec.mjs` e `dogfood.spec.mjs` fazem:
```js
import { tempScope } from "../../../scripts/test-temp.mjs";
import { ... } from "../../../scripts/static-checks.mjs";
```
`scripts/` **não está em `installed[]`** e **não existe** no destino (`ls scripts/` → inexistente).
**Efeito:** erro de import → o arquivo de teste inteiro falha, independentemente do conteúdo.

### F4 — (ALTA) O instalador gera um `harness.config.json` que um teste instalado rejeita
`dogfood.spec.mjs` (S4, "this repo's consumer suite is the harness suite itself"):
```js
assert.match(config.commands.suiteFull, /opencode\/plugins\/__tests__/);
```
Mas o `harness.config.json` **gerado pelo Q&A** tem `suiteFull = "mvn clean install"` (`answers.suiteCommand`).
**Efeito:** contradição embutida — o instalador escreve a config e copia o teste que a reprova simultaneamente.

### F5 — (CRÍTICA de segurança) Rede de reversão / backstop de path protegido ausente
`dogfood.spec.mjs` (S2, V11) exige que existam CI + pre-commit backstop ("the revert net") para o `bash` em path protegido. No destino **não há** `.github/`, `.githooks/`, `.pre-commit-config.yaml` (todos ausentes). Esses arquivos também **não estão em `installed[]`**.
**Efeito:** a proteção declarada em `protectedPaths` (`.agents/rules/**`, `opencode.json`, `harness.config.json`, etc.) **não tem enforcement**. Observado na prática: durante a sessão de 2026-10-14 uma edição em `.agents/rules/backend-coding-standards.md` (path protegido) **não foi barrada**.

### F6 — (MÉDIA) Regra instalada contradiz a config instalada
`.agents/rules/harness-config.md` (instalado) descreve o repo do **próprio harness** (Node ESM, `node --test`, `node scripts/static-checks.mjs`) e afirma textualmente:
> "this repo has no Java/Maven backend and no Vue/Vite frontend"

Mas o `harness.config.json` instalado para o atlas-ecm declara `stack = java+vue` e `suiteFull = "mvn clean install"`.
**Efeito:** doc instalada mente sobre o próprio projeto → leva agente humano a rodar o comando errado.

### F7 — (MÉDIA) Referências pendentes após deleções colaterais
Na mesma janela, sumiram do destino (via `git diff --stat HEAD`):
- `.agents/rules/security-standard.md` (−241 linhas) — porém `AGENTS.md` **ainda o cita como fonte da verdade de segurança** → referência pendurada;
- `.agents/rules/harness-continuous.md` (−506) — fusão DOC-02 (intencional);
- `.agents/schemas/harness-report.schema.json` (−81);
- `.agents/agents/{fullstack-code-reviewer, sdd-orquestrador,bkp}/*`, `.agents/skills/brain/*`.
Parte é intencional (fusão DOC-02, extração do brain); **`security-standard.md` não está reconciliado**.

### F8 — (OBSERVAÇÃO) `permission.task = "ask"` em `opencode.json`
Toda delegação via `task` exige aprovação humana. Não é falha do instalador, mas **não está documentado no `AGENTS.md`** e interrompe o fluxo autônomo do orchestrator (um `task` foi cancelado por isso em 2026-10-14). Confirmar se é intencional; se sim, documentar.

---

## 4. Causa raiz

O instalador **não distingue artefatos de "consumidor" de artefatos internos do repositório do harness**. Ele copia a árvore de testes do harness (`__tests__/`) para o destino como se fossem de consumidor, mas esses testes foram escritos assumindo o layout **de dentro do repo do harness**:

- importam `scripts/*.mjs` (tooling interno, não empacotado como artefato de instalação);
- afirmam que `suiteFull` é a própria suíte do harness (S4) — invariante que **só vale no repo do harness**;
- exigem um backstop de CI que existe no repo do harness e **não é instalado**.

Ao mesmo tempo, o instalador **omite** artefatos que o harness precisa para operar no consumidor (`.agents/schemas/`), mas cujo path ele próprio grava no `harness.config.json`.

Resultado: `harness.config.json` + testes + regras instalados **não formam um conjunto auto-consistente**, e a validação de sucesso é fraca demais para perceber.

---

## 5. Impacto

| Área | Impacto |
|---|---|
| Gate de evidência | `harness.config.json.evidence.schema` aponta para arquivo ausente → validação de relatório de harness **não funciona / fail-closed sem diagnóstico**. |
| Rede de reversão (CI/pre-commit) | Ausente → nenhuma barreira a commit/edição em path protegido. |
| Auto-teste do harness no destino | 9/20 vermelhos → **não há sinal confiável** de que o harness funciona; o PASS do instalador é enganoso. |
| Documentação | `harness-config.md` instalado descreve outro repo; `AGENTS.md` referencia `security-standard.md` inexistente. |
| Fluxo multiagente | `permission.task=ask` não documentado interrompe delegação. |

Nada disso afeta o **build do produto** (`mvn clean install` roda; a suíte Java/Vue do atlas-ecm é independente do harness) — o problema é a **camada de governança/gates**.

---

## 6. O que NÃO é culpa do instalador (para não desviar o foco)

- `workflow-state.json` desatualizado e ciclos ACL em andamento — estado de projeto, não do install.
- Deleções intencionais da fusão DOC-02 (`harness-continuous.md`→`workflow-rules.md §5`) e extração do brain (`../brain`).
- `seal.spec.mjs` PASS: o selo de comando (`lib/seal.mjs`) está íntegro.
- Suíte do produto (Java/Vue) verde — `1811` testes, `0/0/0` (evidência B9.1).

---

## 7. Recomendações para a equipe do harness (priorizadas)

**P0 — o instalador não pode assinar sucesso sem rodar o que instalou.**
1. Adicionar ao `checks` um passo que executa a auto-suite instalada no destino (`node --test .opencode/plugins/__tests__/*.spec.mjs`) e **falha** o `checks.passed` se ela ficar vermelha.
2. Adicionar ao `checks` um **validador de referências**: para cada path citado em `harness.config.json` (ao menos `evidence.schema`), confirmar `existsSync` no destino após o write. Falha ⇒ `checks.failed[]` com bloco de 4 linhas.

**P1 — separar artefatos de consumidor dos artefatos internos do harness.**
3. **Não instalar** `config-loader.spec.mjs`/`dogfood.spec.mjs` (ou qualquer spec que importe `scripts/` ou afirme invariantes do repo do harness) no consumidor — ou **instalar junto** o `scripts/` de que dependem.
4. Corrigir o S4 do dogfood: `suiteFull` do consumidor **não** é a suíte do harness; o assert deve rodar só no repo do harness.

**P1 — não gravar config que o harness não consegue honrar.**
5. **Instalar `.agents/schemas/harness-report.schema.json`** (está em `installed[]` ausente hoje) OU não gravar `evidence.schema` apontando para ele. O par config↔artefato tem de fechar no destino.

**P2 — backstop e prosa.**
6. Instalar o **backstop** (CI + pre-commit) que o V11 exige — ou remover a exigência do teste instalado e declarar que o enforcement é opcional no consumidor.
7. Corrigir `.agents/rules/harness-config.md` instalado: hoje descreve o repo do harness, não o consumidor. Deve dizer `stack=java+vue`, `suiteFull="mvn clean install"`.
8. Reconciliar `AGENTS.md` × `.agents/rules/security-standard.md` (arquivo removido, referência viva).

**P3 — documentar.**
9. Documentar no `AGENTS.md` o efeito de `permission.task="ask"` no fluxo autônomo.

---

## 8. Estado atual do destino (para correção imediata, se desejado)

| Item | Estado | Ação sugerida |
|---|---|---|
| `.agents/schemas/harness-report.schema.json` | AUSENTE (cópia em `.agents/bkp/schemas/`, set-29) | restaurar no path da config |
| `scripts/` (`static-checks.mjs`, `test-temp.mjs`) | AUSENTE | instalar ou remover dependência dos testes |
| CI/pre-commit backstop | AUSENTE | instalar ou rebaixar a exigência |
| `config-loader`/`dogfood` specs | instalados, não-runnáveis | tratar (P1) |
| `.agents/rules/harness-config.md` | descreve outro repo | corrigir (P2) |
| `AGENTS.md` → `security-standard.md` | referência pendurada | reconciliar (P2) |

**Rollback completo disponível:** o `SKILL.md §6` define rollback = restaurar do `backupDir` (`/home/joao/fusionlf/wsProjeto/.harness-backup-atlas-ecm-2026-10-14T18-00-41-180Z`) + apagar `.harness-install.json`. O backup **não deve ser descartado** até (a) `flagged[]` resolvidos e (b) suite verde no destino — hoje (b) **não** vale.

---

## 9. Anexo — comandos de verificação

```sh
# 1. auto-suite do harness no destino
node --test .opencode/plugins/__tests__/*.spec.mjs

# 2. schema de evidência existe no path da config?
python3 -c "import json;print(json.load(open('harness.config.json'))['evidence']['schema'])"
ls -la .agents/schemas/harness-report.schema.json   # hoje: inexistente

# 3. tooling interno dos testes
ls -la scripts/                                     # hoje: inexistente

# 4. backstop de path protegido
ls -la .github .githooks .pre-commit-config.yaml     # hoje: todos inexistentes

# 5. manifesto da instalação
python3 -c "import json;d=json.load(open('.harness-install.json'));print(d['checks']);print(len(d['installed']),'instalados')"
```


---

## 10. Anexo pós-relatório — conflito gate × contrato do projeto (novo, 2026-10-14)

Durante o B9.3 (P9) o gate **negou** a escrita do subagente `qa-engineer` em `.spec/backend/acl-secure-by-default/evidence/p9/`:

```
DenyError: qa-scope-violation  (.opencode/plugins/gate.js:447)
qa-engineer && !isHarnessScoped(normalized) -> deny
harness.config.json: evidence.path = "harness/"
```

O contrato do projeto (`.spec/backend/acl-secure-by-default/TASKS.md`, B9.3) exige as evidências em `.spec/.../evidence/p9/*.md`. O `qa-engineer` **respeitou o gate** (não evadiu) e escreveu em `harness/` (raiz do repo); o **orchestrator** relocou os 2 arquivos para o path do contrato, via mecanismo de governança.

**Defeito de configuração a reportar à equipe:** `harness.config.json.evidence.path = "harness/"` (raiz) colide com a convenção de evidência **por-feature** deste projeto (`.spec/<layer>/<feature>/evidence/...`) e com o que o próprio contrato do TASKS.md prescreve. Um subagente escopado a `harness/` **não pode** produzir a evidência onde o contrato manda. Recomendação: (a) tornar `evidence.path` um glob/allowlist que inclua `.spec/**/evidence/**`, ou (b) alinhar o contrato do projeto ao `harness/` global — escolher UM. Hoje os dois convivem e o gate sempre vence o contrato.

**Nota positiva:** este gate **funciona** (é uma negação real e correta do ponto de vista do config) — o problema é a **config divergir do contrato**, não o gate em si.
