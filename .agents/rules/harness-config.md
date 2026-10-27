# harness-config — project data for the harness (descriptive policy, not enforcement)

`harness.config.json` is the single source of project data: commands,
paths, ports, risk surfaces, gate modes. Gates read it; rules and
plugins never hardcode its values (SPEC ADR-003). Enforcement lives in
`gate.js` (Batch 4) — **neste destino não há CI** (o "CI job (step 0)" do
repo do harness não existe aqui: `.github/` ausente); this file only
describes.

> **Instância `atlas-ecm`.** O instalador do harness entrega este mesmo arquivo a
> **todo** destino; os valores da tabela abaixo são os **deste** repo
> (`harness.config.json` na raiz). Não copie o valor de outro destino: o config local
> é a fonte (SPEC ADR-003).

## Key map (every key exists in SPEC §5.1; values reflect THIS repo)

| Key | Value in this repo |
|---|---|
| `version` / `project` | `1` / `"atlas-ecm"` |
| `stack.backend` / `stack.frontend` | `java+vue backend (declared via Q&A)` / `java+vue frontend (declared via Q&A)` — este repo **tem** backend Java (reactor Maven em `backend/`) e frontend Vue 3 (`frontend/`). A contraprova é o **build Maven**; não há runtime Node de testes neste destino. |
| `moduleMap` | real paths: plugins (`.opencode/plugins`), rules (`.agents/rules`), schemas (`.agents/schemas`) |
| `commands.suiteFull` | `mvn clean install` — build do reactor Maven (`backend/`). **Inclui a camada de integração** (104 classes `*IT` **concretas** do `bootstrap`, 838 testes medidos): o Surefire exclui `**/*IT.java` da fase unitária, mas o **Failsafe roda os `*IT.java` dentro do mesmo comando** (binding padrão do lifecycle `jar`; `bootstrap/pom.xml` declara o plugin e **não** define `<skipITs>`). **Precondições**: **Docker** (Testcontainers PostgreSQL 16 — sem Docker o comando **falha**) e **JDK 21** (enforcer `requireJavaVersion [21,22)` — `backend/pom.xml` + `.sdkmanrc` na raiz). `-Pintegration` / `-Dintegration.test.skip=false` são **NO-OP** (ver "Camada de integração") |
| `commands.unit` | `mvn clean install` — **o mesmo valor** do `suiteFull`; o config não declara um comando de teste unitário separado (o `mvn test` puro roda **só** a fase unitária — Surefire, que exclui `**/*IT.java`) |
| `infra` | nulls — sem compose file e sem portas declaradas (`infra.ports` = `null`) neste destino |
| `mcp.required` | `["chrome-devtools"]` (SPEC §5.1; RF-06) |
| `protectedPaths` | lista canônica (SPEC ADR-007): `.opencode/plugins/**`, `.agents/rules/**`, `.agents/schemas/**`, `.agents/agents/**`, `opencode.json`, `harness.config.json` |
| `gates.*` | informative/audited only — see below |
| `riskPaths` / `escalateOnRisk` | `**/security/**` e `**/auth/**`; mudança em risk path escala `e2eGreenfield` para `enforce` e exige evidência E2E do fluxo afetado |
| `contraproveTimeoutMs` | `900000` — re-execução past this timeout é `contraprove-timeout` deny (ADR-002) |
| `evidence` | `harness/` + `.agents/schemas/harness-report.schema.json` (ambos existem neste destino) |

> Nota (installer-melhoria, 2026-10-11): menu W2m 5 itens produto→stack,
> entrypoints `init`/`doctor` e padrão de erro 4-linhas **não alteram**
> `harness.config.json` — comandos, portas, `mcp.required` e selo `suiteFull`
> idênticos; `STACK_VALUES`/`STACK_PROFILES` preservados sem nova key.

## Fail-closed (RF-01/RF-02)

Missing or invalid config ⇒ every gate fails closed with a clear
message (never a crash). Canonical commands resolve from the config,
never from prose. (O teste `config-loader.spec.mjs` vive no **repo do
harness** — **não existe neste destino**; aqui a verificação é manual.)

## Kill-switch (ADR-009)

`gates.*` does NOT switch anything off. The only kill-switch is the
host-process env `HARNESS_GATES=off`. (O teste
`configGatesDisableEnforcement` vive no **repo do harness** — **não existe
neste destino**; aqui a verificação é manual.)

## Command seal (ADR-002, U6=b)

`suiteFull` is sealed: `.opencode/plugins/lib/seal.mjs` exposes
`sha256` / `sealCommands` / `verifySeal`. `gate.js` (Batch 4, GATE-01)
**reads the published seal from `HARNESS_SEAL_JSON`** (rollout step 1 = the
trust root, *not* the worktree — U6=b; `loadPublishedSeal`, `gate.js:640-651`)
and compares it at runtime against the value read from the config;
divergence ⇒ `DenyError sealed-command-mismatch`; **seal absent ⇒ fail-closed**
(`cause: "empty-seal"`) — never allow. Regenerate with `sealCommands(commands)`
whenever `commands.suiteFull` changes.
Seal behavior is covered by the tests of the **harness repo** (`seal.spec.mjs`)
— **esse arquivo não existe neste destino** (só na cópia de backup `bkp/`, que é
gitignored e **não** é runner); aqui a verificação é manual, pelos comandos de
`seal.mjs` (`sha256` / `sealCommands` / `verifySeal`).

> **Estado do selo neste destino (declarado, não inferido).** Não há selo
> publicado neste repo: `HARNESS_SEAL_JSON` não está no ambiente e o gate lê o
> selo **apenas** do ambiente/`ctx.publishedSeal` (o *worktree* não é a raiz de
> confiança). Com o selo **ausente**, `verifySealOrDeny` (`gate.js:129-131`)
> lança `empty-seal` **antes de qualquer comparação** ⇒ hoje a contraprova nega
> por `empty-seal` e o **valor** de `commands.suiteFull` **não participa** dessa
> negação. **Por isso o comando selado foi mantido**: a troca de valor só
> passaria a ter efeito **depois** que o operador publicar um selo — e, nesse
> ponto, um selo derivado do valor **antigo** produziria `sealed-command-mismatch`
> (`gate.js:132-133`, com `mismatches` nomeando a chave), que é **menos
> transparente** que `empty-seal`, mas **não** silencioso. Publicar o selo e
> mudar o valor é, portanto, **um passo só** do operador.

## Camada de integração — como roda (fato medido, não premissa)

- **Surefire ≠ Failsafe.** O Surefire do reactor (`backend/pom.xml`) roda `**/*Test*.java` e
  **exclui** `**/*IT.java` — logo a **fase unitária** não executa os ITs.
- **O Failsafe roda os ITs dentro de `mvn clean install`** — no módulo `bootstrap`, o único
  **módulo** que declara `maven-failsafe-plugin` **fora** do profile `integration`
  (`bootstrap/pom.xml`; o profile vive no reactor root e é herdado por todos os módulos). O
  plugin fica ligado pelo **binding padrão do lifecycle `jar`** (`integration-test` + `verify`) e o
  `bootstrap/pom.xml` **não** define `<skipITs>` nem `<executions>` ⇒ `skipITs` fica no
  default (`false`) e os `*IT.java` executam no `install`.
  Confirmação mecânica, sem BUILD: `mvn help:effective-pom -pl bootstrap` mostra o
  `maven-failsafe-plugin` 3.5.6 com `<executions>` `integration-test` + `verify` e **sem**
  `<skipITs>`.
- **`integration.test.skip` é SWITCH MORTO fora do profile `integration`.** A propriedade
  (`backend/pom.xml`, `<properties>`) só é consumida por `<skipITs>` **dentro** do profile
  `integration`; fora dele, `-Dintegration.test.skip=false` **não tem consumidor** e
  `-Pintegration` fixa `skipITs=false`, que **já é o default** ⇒
  **`-Pintegration -Dintegration.test.skip=false` é NO-OP** para a execução dos ITs.
  Registrado como dívida técnica em
  `.spec/tech-debts/integration-test-skip-switch/TASKS.md`.
- **NÃO há lacuna de integração.** A camada de integração **está** dentro do comando selado —
  a afirmação anterior neste arquivo (de que ela ficava fora) estava **errada** e foi
  corrigida. `harness.config.json` **não** precisa mudar por causa disso.
- **Medição** (comandos reproduzíveis): de `backend/`, com
  `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu`, `./mvnw clean install` —
  **sem** `-Pintegration` e **sem** `-Dintegration.test.skip=false` — resulta em
  `failsafe:3.5.6:integration-test (default) @ atlas-ecm-bootstrap` com
  `Tests run: 838, Failures: 0, Errors: 0, Skipped: 0`, `failsafe:3.5.6:verify (default)` e
  `BUILD SUCCESS` (`Total time: 06:35 min`).
  - `ls backend/bootstrap/target/failsafe-reports/*.txt | wc -l` ⇒ **104** relatórios = **104**
    classes `*IT` concretas do `bootstrap`
    (`find backend/bootstrap/src/test -name '*IT.java' | wc -l` ⇒ **105**, dos quais **1** é a
    base abstrata `AbstractIT`).
  - `find backend -name '*IT.java' -path '*/src/test/*' | wc -l` ⇒ **106** classes `*IT` no repo:
    **105** em `backend/bootstrap/src/test` (**104** classes concretas + a base abstrata
    `AbstractIT`) + **1** em `backend/metadata/web/internal`
    (**`DocumentTypeSecurityIT`**).
- **Exceção medida (1 classe):** `DocumentTypeSecurityIT` **não** roda no build padrão —
  `metadata/web/internal` **não** declara `maven-failsafe-plugin` (só `bootstrap/pom.xml` e o
  profile `integration` declaram) e o Surefire do reactor exclui `**/*IT.java` ⇒ aquela classe
  só roda com `-Pintegration`. Registrado em
  `.spec/tech-debts/integration-test-skip-switch/TASKS.md` (TD-03).
- **Precondições do comando selado** (sem elas o comando **falha**):
  1. **Docker** rodando — os ITs usam Testcontainers PostgreSQL 16 (`AbstractIT`);
  2. **JDK 21** — `maven-enforcer-plugin` com `requireJavaVersion [21,22)` em `backend/pom.xml`
     (o `java` do PATH nesta máquina é **25** ⇒ o build falha **de propósito**; o `.sdkmanrc`
     da raiz pinca `java=21.0.8-zulu`).

## Static checks (TST-02)

**Não existem neste destino.** O runner `scripts/static-checks.mjs` e a suíte
`.opencode/plugins/__tests__/` **não estão neste repo** — eles pertencem ao
repo do harness, não ao destino instalado. Não há CI aqui (nem `.github/`, nem
pre-commit), logo **nenhum check de static analysis roda automaticamente neste
destino**; a execução é manual. A prosa que citava esses scripts como
executados neste repo foi corrigida (EN-01 / FU-ROADMAP-04).

## Perfil mobile Flutter/Dart (harness-installer-mobile, 2026-10-08)

O instalador ganhou perfil de stack `flutter`/`dart` (ADR-008): `generateConfig` resolve por
`STACK_PROFILES` (puro). Perfil `flutter` → `mcp.required ['marionette_mcp','dart']`, `commands
{suiteFull:'flutter test', unit, analyze:'dart analyze'}`, `moduleMap {lib,test}`. Vendor de 22 skills
`dart-*`/`flutter-*` (BSD-3-Clause) com `.vendor-lock.json` + `scripts/vendor-skills.mjs --check`
(ADR-009). Wizard interativo W0..W7 + auto-detecção de `pubspec.yaml` (ADR-010). Canário R3 agora
por **escopo** (substring só em código/config; pula prosa `.md`).
