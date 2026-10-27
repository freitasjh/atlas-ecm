# HARNESS REPORT — `l1-stage-b-default` (Fase 7 / Quality Gate, H1+H2+H3+H4+H5)

> **Onda**: virada do default do L1 de `A` para `B` (`atlas.acl.l1.stage`).
> **Efeito de produto verificado**: um `COMPANY_MEMBER` ativo **cria pasta na raiz** e **sobe
> documento** — antes `403`, agora `201`.
> **Executor**: `qa-engineer` (subagente). **Data**: 2026-10-22.
> **Escopo desta rodada**: **nenhum arquivo de produção foi alterado** (SPEC/PLAN/TASKS/
> `workflow-state.json` intactos; escrita restrita a `.spec/backend/l1-stage-b-default/harness/**`
> e `harness/l1-stage-b-default.json`).
> **Veredito: APROVADO COM RESSALVAS** — H1/H2/H3/H5 verdes; **1 achado P2** (i18n) e
> **1 observação de escopo declarado** (SR-07) registrados abaixo. Nenhum P1.

---

## H1 — Suite completa ✅

**Comando canônico** (`harness.config.json` → `commands.suiteFull`, sem substituto):

```bash
cd backend && JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw clean install
```

| item | valor |
|---|---|
| exit code | **0** (`BUILD SUCCESS`) |
| duração | **05:57 min** (357 s) |
| reactor | **47/47** módulos `SUCCESS` |
| precondições | Docker UP (Testcontainers PostgreSQL 16) + **JDK 21** (o `java` do PATH é 25 e o enforcer reprova de propósito) |
| camada de integração | **rodou dentro do mesmo comando** — Failsafe ligado pelo lifecycle `jar` no `bootstrap` (`bootstrap/pom.xml` sem `<skipITs>`) |

### Contagens — método declarado

**Método A (autoridade = atributo `tests` dos XML)**: soma do atributo `tests` de
`**/target/surefire-reports/TEST-*.xml` e de `**/target/failsafe-reports/TEST-*.xml`
(`glob` recursivo).
**Método B (autoridade = sumário do Maven)**: linhas `Tests run:` do log do build.

| camada | classes | testes | falhas | erros | skipped | método A | método B |
|---|---|---|---|---|---|---|---|
| **Unit** (Surefire) | 120 | **1159** | 0 | 0 | 0 | 1159 | 1159 |
| **IT** (Failsafe) | 104 concretas + 5 grupos `@Nested` | **838** | 0 | 0 | 0 | **835** | **838** |
| **Frontend** (vitest) | 100 arquivos | **932** | 0 | 0 | 0 | 932 | 932 |
| **total executado** | — | **2929** | **0** | **0** | **0** | 2926 | 2929 |

**Reconciliação do Δ3 do IT (835 vs 838) — medida, não estimada:**

- O sumário do Failsafe (`:6414` do log) diz **838** e é a soma de **109** linhas por classe:
  **104 de topo** (soma 804) + **5 de classes `@Nested`** (soma 34).
- A soma dos atributos `tests` dos **104 XML** dá **835** porque o Surefire **deduplica nomes de
  teste**: em `L1StageBRollbackIT` há **18 testcases executados** (1 + 8 + 9 nos 3 grupos aninhados)
  mas apenas **15 nomes distintos** (`whenManagementOperation_then403`, `whenBaseline_thenIdenticalRow`
  e `whenUnknownCode_then403` repetem-se entre os grupos `DefaultStage` e `StageAOverride`) ⇒
  o atributo do XML conta 15, o provedor conta 18. **835 + 3 = 838**. ✔
- Os `.txt` do Failsafe somam **804** porque 2 classes imprimem `Tests run: 0`
  (`AclPerformanceIT` = 16, `L1StageBRollbackIT` = 15) — **804 + 16 + 15 = 835**. ✔
- **Método B (838) é o número de testes executados** — é o que o gate re-executa.
  Método A (835) é o que o XML declara. Ambos declarados, diferença explicada, **nenhuma
  recontagem inventada**.

### Unit por módulo (método A)

| módulo | classes | testes | módulo | classes | testes |
|---|---|---|---|---|---|
| access-control/api | 13 | 80 | identity/impl | 23 | 207 |
| access-control/impl | 25 | 283 | metadata/api | 3 | 18 |
| access-control/web/internal | 2 | 28 | metadata/impl | 2 | 26 |
| bootstrap | 2 | 10 | organization/api | 3 | 12 |
| commons/api | 1 | 4 | organization/impl | 4 | 33 |
| commons/impl | 6 | 38 | registration/impl | 2 | 23 |
| company/impl | 4 | 87 | registration/web | 1 | 6 |
| document/api | 2 | 9 | security/impl | 9 | 123 |
| document/impl | 17 | 165 | document/web/internal | 1 | 7 |
| **total** | **120** | **1159** | | | |

### Frontend ✅

| comando | exit | resultado |
|---|---|---|
| `cd frontend && npm run test:run` (vitest, happy-dom) | **0** | **100 arquivos / 932 testes, 100 passed, 0 failed** — 17.50 s |
| `cd frontend && npm run build` (`vue-tsc --noEmit && vite build`) | **0** | **0 erros de TypeScript**, bundle gerado — 8.25 s |

Logs: `h1-suite-full.log` (984 KB) · `frontend-test.log` · `frontend-build.log`.

**Nenhuma falha. Nada a reportar por classe:linha — a suite está verde.**

---

## H2 — Débito pré-existente: **ZERO** ✅

| fonte | unit | it | frontend | failed | skipped |
|---|---|---|---|---|---|
| evidência da última onda neste repo (`harness/acl-member-root-personal.json`, commit `db0e8a7`) | 1096 | 819 | 932 | **0** | **0** |
| esta rodada | 1159 | 838 | 932 | **0** | **0** |
| **delta** | **+63** | **+19** | 0 | 0 | 0 |

- A suite **já estava verde antes desta onda** (evidência `harness/acl-member-root-personal.json`
  no próprio repositório, ciclo `acl-member-root-personal`) ⇒ **nenhum saneamento P1 prévio** a
  executar, nenhuma tarefa de dívida técnica aberta por conta do H2.
- O delta **+63 unit / +19 IT** é compatível com os testes novos da onda
  (`PermissionCatalogStageResolutionTest`, `PermissionCatalogStageLogTest`,
  `L1StageBRollbackIT`, `L1StageAOverrideIT`) e com a reescrita de `L1EnforcementIT`.
  Nenhuma classe de teste **removida** (o IT `L1EnforcementIT` foi reescrito, não apagado).
- **Não houve `@Disabled`/`@Ignore`/`assumeTrue`**: `skipped = 0` em todas as camadas.

---

## H3 — E2E Greenfield (Chrome real via MCP `chrome-devtools`) ✅

### Ambiente

| item | valor |
|---|---|
| backend | `http://127.0.0.1:8080` — `AtlasEcmApplication` real, `/actuator/health` → **UP** |
| frontend | `http://127.0.0.1:5173` — Vite dev server, proxy `/api` → `:8080` |
| banco | PostgreSQL 16 (container `postgres` do host) `:5433/atlas_l1qa` — **DB descartável criado do zero** (greenfield), Flyway aplicou as 25 migrations |
| navegador | **Chrome real** (MCP `chrome-devtools`, `harness.config.json` → `mcp.required = ["chrome-devtools"]`) |
| papel do ator | `COMPANY_MEMBER` **ativo** (confirmado no banco e no claim `roles` do JWT) |
| empresa | `L1 QA Harness` (`companyId 6cb27d56-936d-423d-b428-c169a9ad4b74`) |

> **Limite declarado e respeitado**: o backend não sobe como aplicação web pelo
> `spring-boot:run`/jar porque `dependencies/pom.xml` declara `spring-boot-starter-tomcat` como
> `provided` e nenhum módulo o redeclara (achado de empacotamento **pré-existente**, já reportado
> em ciclos anteriores). O harness sobe o app pelo **classpath de runtime + as jars exatas** já
> presentes no repositório local (`spring-boot-web-server`, `spring-boot-tomcat`, `tomcat-embed-core`,
> `tomcat-embed-websocket`, `logback-classic`, `logback-core`) — **nenhuma linha de código de
> produto alterada**. Receita idêntica à de `.spec/bugs/acl-global-row-scope/harness/boot-harness.sh`.

### Wipe + re-cadastro (greenfield)

| passo | como | resultado |
|---|---|---|
| 1. banco | `CREATE DATABASE atlas_l1qa` (novo, vazio) | ✅ 25 migrations aplicadas no boot |
| 2. empresa + admin | `POST /internal/registrations` (API real) | ✅ **201** |
| 3. membro | `POST /internal/company-users` com `roleIds=["COMPANY_MEMBER"]` (admin) | ✅ **201** |
| 4. senha do membro | `POST /internal/auth/change-password` (exigido por `must_change_password`) | ✅ **200** |
| 5. frontend | `new_page http://127.0.0.1:5173/login` → `take_snapshot` | ✅ **árvore a11y renderiza** (não é tela branca): "Entrar no Atlas ECM", formulário, menu |

### O FLUXO DE VALOR DA ONDA (heart do H3) — feito **na UI**, com Network

| passo | ação na UI | request | status |
|---|---|---|---|
| 6. login | preenche e-mail/senha do `COMPANY_MEMBER` → **Entrar** | `POST /api/internal/auth/login` | **200** |
| 7. drive | menu **Drive** → lista "Área da empresa" renderiza | `GET /api/internal/folders/tree?depth=1` | **200** |
| 8. **criar pasta na RAIZ** | botão **Nova pasta** → nome `H3-Membro-Pasta-1010` → **Salvar pasta** | **`POST /api/internal/folders`** (`parentId:null`) | **201** ✅ |
| 9. entrar na pasta | **Abrir: H3-Membro-Pasta-1010** | `GET /internal/folders/{id}` + `/breadcrumb` + `/children` + `/documents` | 200 ×4 |
| 10. **subir documento** | **Enviar arquivo** → título + PDF + pasta + **Salvar documento** | **`POST /api/internal/documents`** (multipart) | **201** ✅ |
| 11. conferir | lista mostra **"H3 Documento Membro L1" · v1 · Rascunho** | `GET /internal/documents/filter` | 200 |

**Confirmação no banco** (`evidence/db-evidence.sql.out`):

```
folders: 857e1e56-… "H3-Membro-Pasta-1010"  depth=1  path=/<root>/857e1e56-…/
documents: 72150b71-… "H3 Documento Membro L1"  parent_folder_id=857e1e56-…  status=DRAFT
papel: membro.l1qa.100514@atlas.local → COMPANY_MEMBER
```

> **Não foi preciso o plano B (prova só por API)**: a UI **permitiu** criar o membro
> (administração de usuários), o membro entrou na UI e fez as duas escritas. A prova por API
> (mesmo `COMPANY_MEMBER`, mesmo tenant) foi feita **em paralelo** como contra-prova
> (`evidence/member-flow-*.txt`).

### Rollback **A → B → A → B** (ADR-001 §2-e) — os dois lados com evidência

| ciclo | boot log (arquivo) | `POST /internal/folders` do mesmo membro | `POST /internal/documents` | leitura |
|---|---|---|---|---|
| **B (default)** | `ACL L1 stage resolved: property=atlas.acl.l1.stage stage=B` | **201** | **201** | 200 |
| **A (rollback por env)** | `… stage=A` (`ATLAS_ACL_L1_STAGE=A`, **mesmo jar**, só restart) | **403** `{"message":"Forbidden: authentication required","status":403}` | **403** | 200 (leitura segue) |
| **B (volta ao default)** | `… stage=B` | **201** | **201** | 200 |

- Mesma requisição, mesmo membro, mesmo tenant: **`403` sob `A` ⇒ `201` sob `B`** — o contrato de
  rollback do ADR §2-e está **provado nos dois sentidos**, por env + restart, sem deploy de código.
- O `403` foi observado **também na UI** (screenshot `qa-h3-05-…png`) e por API
  (`evidence/member-flow-stageA-rollback.txt`: `create_folder_http=403`, `upload_document_http=403`).
- O claim do JWT da requisição 403 foi conferido: `roles:["COMPANY_MEMBER"]`,
  `company_id:6cb27d56-…`, `alg:RS256` — é o **membro**, não outra coisa que negou.

### Network / Console / i18n / viewports

| item | resultado |
|---|---|
| Network total | **32 xhr/fetch** em 3 fases: **28 × 2xx**, **4 × 4xx esperados** (1×403 = prova do rollback; 3×401 = token do processo anterior após restart), **ZERO 5xx** |
| Load inicial | 42 requests de assets, **todos 200**, nenhuma rota duplicada (`/api/api/` nunca apareceu) |
| Console | **ZERO `[ERROR]`/`[WARN]` da aplicação** no caminho de valor. Só existem: `[debug]` do HMR do Vite; uma *Issue* do próprio DevTools ("A form field element should have an id or name attribute") presente em **todas** as telas; e as linhas de rede do browser para os 403/401 **esperados** |
| i18n | **pt-BR** em toda a UI: "Entrar no Atlas ECM", "Nova pasta", "Salvar pasta", "Enviar arquivo", "Área da empresa", "Sua área", "Rascunho" |
| Viewports | **1280×800** e **375×800** verificados (nav colapsa em "Abrir menu"; tabela e CTA continuam alcançáveis) |

Detalhe item a item: `h3-network-console.md`.

### Screenshots

| arquivo | o que prova |
|---|---|
| `qa-h3-01-drive-root-member-1280x800.png` | raiz do Drive como membro, com a pasta criada (2 itens) |
| `qa-h3-02-upload-modal-member-1280x800.png` | modal "Novo documento" com arquivo anexado (`harness-upload.pdf · 0.3 KB`) |
| `qa-h3-03-member-document-created-1280x800.png` | **documento criado pelo membro** (v1 · Rascunho) dentro da pasta que ele criou |
| `qa-h3-04-member-document-created-375x800.png` | o mesmo estado em **375×800** |
| `qa-h3-05-stageA-403-member-folder-1280x800.png` | **rollback A**: 403 com a chave i18n crua na tela (achado P2-01) |
| `qa-h3-06-stageB-201-after-rollback-1280x800.png` | **volta a B**: 201, 3 itens na raiz |
| `qa-h3-07-drive-root-member-375x800.png` | raiz do Drive em 375×800 |

### H5 — encerramento limpo ✅

| porta | encerramento | dono conferido | estado final |
|---|---|---|---|
| **8080** | `lsof -nP -iTCP:8080 -sTCP:LISTEN -t` → `ps -o pid,command` → `kill` **por PID** | PID 1806555 (B) / 1821996 (A) / 1824799 (B) — todos `…AtlasEcmApplication` deste repo | **PORT 8080 free** |
| **5173** | idem | PID 1807415 `node …/atlas-ecm/frontend/node_modules/.bin/vite` | **PORT 5173 free** |
| banco | `DROP DATABASE atlas_l1qa` | DB descartável desta rodada | bancos pré-existentes (`atlas_ecm`, `atlas_admin`, `hive`, `taskflow`, `postgres`) **intactos** |
| navegador | aba do harness fechada | — | Chrome do MCP permanece (pertence ao harness, não ao projeto) |

**`pkill -f` NÃO foi usado em nenhum momento** (regra `workflow-rules.md` §5 H5.1 / SPEC I7).
Nenhum processo de outro projeto foi tocado.

> **Incidente menor, declarado**: a **1ª versão** do `stop-by-port.sh` (escrita por mim nesta
> rodada) usava `lsof -ti :PORT` (sem `-sTCP:LISTEN`), o que listou também o *socket conectado* do
> Chrome do harness em `:5173`, e o laço de `kill -9` seguinte não respeitou o "SKIPPED" — matou 2
> processos utilitários do **Chrome do próprio harness** (não de outro projeto; o MCP continuou
> vivo, verificado por `list_pages` após). O script foi **corrigido** (agora usa `-sTCP:LISTEN` e
> só força o que matou) e a verificação final mostra `PORT 8080 free` / `PORT 5173 free`.

---

## H4 — Avaliação contínua

### Telas ✅ (com 1 achado)

- **Drive como `COMPANY_MEMBER`**: "Sua área" (pessoal) + "Área da empresa" (compartilhada) +
  CTA "Nova pasta"; estado vazio próprio ("Nenhum item por aqui ainda"); tabela com colunas
  Nome/Versão/Situação/Publicado por/Atualizado em/Ações; breadcrumb "Raiz › <pasta>".
- **Estados de rede**: loading com `status="Carregando"` (a11y), erro com `data-testid="drive-error"`
  + botão "Tentar novamente", e `drive-new-folder-reason`/`drive-upload-reason` com a razão do
  botão desabilitado ("Selecione uma pasta para enviar arquivos.").
- **Filtros/visão**: lista ⇄ grade, busca rápida e popover de filtros — todos funcionais.
- **i18n**: 100% pt-BR, **sem literal** visível nas telas percorridas.
- **RBAC na navegação**: o menu do membro **não** traz "Empresas" (só `PLATFORM_ADMIN`); traz
  Painel/Usuários/Grupos/Drive/Tipos documentais.
- **Achado P2-01 (abaixo)**: no caminho de 403 a tela mostra **chave i18n crua**.

### Regras ✅ (segurança/negócio)

| verificação | método | resultado |
|---|---|---|
| membro **com** `MANAGE` de posse alcança a gestão de grants da própria pasta | `PUT /internal/folders/{minhaPasta}/permissions` com token de membro | **200** (grant criado) |
| membro **sem** `MANAGE` **não** alcança a gestão de grants de pasta alheia | mesmo PUT na pasta do **admin** | **404 `{"message":"Resource not found","status":404}`** — anti-oracle, **não** 403 |
| membro não lê pasta alheia | `GET /internal/folders/{pastaDoAdmin}` | **404 `Resource not found`** (sem vazamento) |
| pasta do admin **não aparece** na listagem do membro | UI | ausente da "Área da empresa" (4 pastas do membro listadas; a do admin, não) |
| veto de área pessoal | não exercitado nesta rodada (coberto por `PersonalFolderVetoIT`/`L1StageBRollbackIT`) | — |
| path de escrita do membro passa pelo **mesmo guard de cota/rate-limit** | 31 criações de pasta em rajada com token de membro | **30×201 e a 31ª ⇒ 429 `RATE_LIMIT_EXCEEDED`** — o guard `RootFolderCreationGuard` (30/min por membership) vale para o membro |
| 429 renderiza i18n correto | UI | "Muitas criações em sequência. Aguarde um instante." |
| headers de segurança na resposta | `get_network_request` | `x-content-type-options: nosniff`, `x-frame-options: DENY`, `cache-control: no-store` (**sem CSP** — débito pré-existente `security-standard.md` D-09) |

> **Observação de escopo declarado (não é defeito)**: as **6 rotas de gestão de grants** deixam de ter
> a barreira de L1 e passam a depender **só** do L2 `MANAGE` — exatamente o alcance declarado em
> `SPEC §3 (SR-07)` / `ADR-001 §5.1`, com a **condição de prova atendida**: membro com posse ⇒ 200,
> membro sem `MANAGE` ⇒ 404 anti-oracle. **Nada escalou acima do L2.**

### Lógica ✅

- Nenhum N+1 observado: a árvore vem em `GET /folders/tree?depth=1|2` (1 request), a listagem de
  subpastas em `/children` e os documentos em `/documents` — 4 requests por navegação de pasta.
- Idempotência/atomicidade: a pasta recusa nome duplicado; a escrita do documento é 1 request
  multipart com `parentFolderId` (o backend recusa a raiz como pai).
- Transação: a recusa do guard de cota acontece **antes** do insert (nada é gravado).
- **Reinício invalida o token** (chave RSA efêmera por boot) ⇒ 401 → redirecionamento para
  `/login?redirect=…` e recuperação automática. **Comportamento pré-existente**, não introduzido pela
  onda (ver P3-02).

### Performance ⚠️ (sem regressão observada; 1 limitação declarada)

- Latência percebida OK; a criação de pasta dispara `tree?depth=2` + `tree?depth=1` (re-leitura) —
  2 requests extras por criação, comportamento **pré-existente** do Drive (não introduzido pela onda).
- **Limitação declarada**: o rate-limit de criação na raiz é **in-process** (`ConcurrentHashMap`),
  sem Redis compartilhado — desvio já declarado no próprio código (`RootFolderCreationGuard`) e
  alinhado com `security-standard.md` D-12. Multi-instância ⇒ limite não global.
- O `max` de pastas na raiz (50/membro, 5000/tenant) e o rate-limit (30/min) **foram exercitados
  pelo caminho do membro** nesta rodada — lacuna que a SPEC §12.4 declarava não coberta, agora
  coberta empiricamente.

### Achados classificados

| id | sev | local | descrição | ação sugerida (NÃO executada — QA não altera produção) |
|---|---|---|---|---|
| **QA-P2-01** | 🟡 P2 | `frontend/src/i18n/messages/pt-BR.ts` (falta `folders.errors.Forbidden`) + `frontend/src/modules/folders/components/FolderFormModal.vue:66-67` | No caminho **403** (o de rollback, ADR §2-e) a tela mostra a chave crua: `folders.errors.Forbidden: authentication required` e o console loga `[intlify] Not found … key in 'pt' locale messages`. Causa raiz: o body 403 do backend **não traz `code`** ⇒ o front usa a `message` como chave de i18n. Erro de mapeamento com erro **com `code`** (429, 409) renderiza certo | (a) backend: incluir `code` (`FORBIDDEN`) no body 403; **ou** (b) front: sem `code`, cair em `folders.form.saveError` em vez de interpolar a mensagem. Abrir `.spec/bugs/` |
| **QA-P3-01** | 🟢 P3 | DevTools Issue em todas as telas | "A form field element should have an id or name attribute" — pré-existente, fora do escopo da onda | `.spec/tech-debts/` |
| **QA-P3-02** | 🟢 P3 | `application.properties:14-17` + `JwtProvider` | Reinício do processo invalida os tokens emitidos (chave RSA efêmera) ⇒ 401 + volta ao login. Pré-existente e **já declarado** (`security-standard.md` D-07); observado no H3 porque o rollback exige restart | dívida já registrada; nada a fazer nesta onda |
| **QA-P3-03** | 🟢 P3 | `dependencies/pom.xml:53` (`spring-boot-starter-tomcat` como `provided`) | O jar/mvn-run não sobe como app web; o harness contorna com jars explícitas. **Achado de empacotamento pré-existente**, já reportado em ciclos anteriores; **não** introduzido pela onda | dívida de empacotamento (D-xxx) |
| **QA-SCOPE-01** | ⚠️ observação | `SPEC §3 (SR-07)` | As 6 rotas de gestão de grants passam a depender só do L2 `MANAGE` para membros — alcance **já declarado e aceito** no ADR; condição de prova verificada nesta rodada (200 com posse / 404 sem) | nenhuma ação; **não** escale acima do L2 |

**Nenhum P1 encontrado.**

---

## Conclusão

| dimensão | veredito |
|---|---|
| **H1 suite completa** | ✅ **PASS** — `mvn clean install` exit 0; unit **1159**/0/0, IT **838**/0/0, frontend **932**/0/0 (contagens reconciliadas, Δ3 do IT explicado) |
| **H2 pré-existente** | ✅ **ZERO** — suite já verde; delta +63/+19 coerente com os testes novos da onda |
| **H3 E2E Greenfield** | ✅ **PASS** — o fluxo de valor da onda feito **na UI** com `COMPANY_MEMBER`: pasta na raiz **201**, documento **201**; rollback **A→403 / B→201** provado nos dois sentidos; 0 erros de console da aplicação; **zero 5xx**; 1280×800 e 375×800; i18n pt-BR |
| **H4 avaliação contínua** | ✅ **PASS com achados** — telas/regras/lógica/perf preenchidos; 1 P2 (i18n no caminho 403), 3 P3, 1 observação de escopo declarado |
| **H5 encerramento** | ✅ **PASS** — portas 8080 e 5173 livres, processos encerrados **por PID** (sem `pkill -f`), DB descartável removido |

### Bloqueios

- **Nenhum bloqueio para a onda.** A onda pode seguir para `VERIFY`/`archive`.
- **A ser decidido pelo orquestrador**: abrir `.spec/bugs/` para o **QA-P2-01** (chave i18n do 403
  crua) — é defeito de **frontend**, não da virada; não bloqueia esta onda, mas aparece para quem
  fizer o rollback manual (ADR §2-e).

### Lacunas declaradas (o que este harness **não** prova)

1. **Não é E2E automatizado**: o H3 foi executado manualmente via MCP `chrome-devtools`; **não há**
   suíte Playwright/Cypress no repositório (frontend sem runner de E2E). Regressão de UI não é
   barrada por CI — este repositório **não tem CI** (`.github/` ausente) e **não há pre-commit**;
   o trailer `Harness-Gate-Change` é convenção, não mecanismo.
2. **`DocumentTypeSecurityIT`** (`metadata/web/internal`, 1 das 106 classes `*IT` do repo) **não roda**
   no comando selado (aquele módulo não declara o Failsafe) ⇒ dívida **TD-03** pré-existente. As 104
   classes do `bootstrap` rodaram (835/838 conforme o método).
3. **Ausência de CI** ⇒ a "contraprova" do gate é manual; o selo `HARNESS_SEAL_JSON` não está
   publicado neste destino ⇒ o gate nega por `empty-seal` (§ "Estado do selo" do
   `harness-config.md`). Não é dívida desta onda.
4. **Rollback por tenant não existe** (ADR §6-2): o `ATLAS_ACL_L1_STAGE` é **tudo-ou-nada por
   processo** — verificado apenas no escopo de processo, como o ADR declara.
5. **Rate-limit in-process** (§ "Performance"): o limite de 30/min não é global entre instâncias.
6. **Escopo do H4 por amostragem**: o número de tenants/usuários real do produto é 1 (fixture
   descartável) — nada aqui mede desempenho com carga representativa.

---

## Artefatos desta rodada

```
.spec/backend/l1-stage-b-default/harness/
├── REPORT.md                      ← este relatório (template Anexo B)
├── h3-network-console.md          ← Network/Console por fase, com status codes
├── h1-suite-full.log              ← log completo do `mvn clean install` (984 KB)
├── frontend-test.log              ← vitest
├── frontend-build.log             ← vue-tsc + vite build
├── backend-boot-stageB-default.log← boot com default B (linha de estágio)
├── backend-boot-stageA-rollback.log ← boot com ATLAS_ACL_L1_STAGE=A
├── h1-counts.json                 ← contagens por módulo (método A)
├── boot-backend.sh                ← boot do backend :8080 (aceita `A`/`B`/default)
├── stop-by-port.sh                ← encerramento por PORTA (nunca `pkill -f`)
├── setup-fixture.sh               ← fixture greenfield (empresa + admin + membro)
├── member-flow-api.sh             ← prova de fluxo do membro por API (contra-prova)
├── qa-h3-01..07-*.png             ← 7 screenshots (1280×800 e 375×800)
└── evidence/
    ├── member-flow-stageB-default.txt / member-flow-stageA-rollback.txt / member-flow-stageB-after-rollback.txt
    ├── member-login-*.json · member-changepass-*.json · member-folder-*.json · member-document-*.json
    ├── registrations-response.json · member-created.json · admin-folder.json
    └── db-evidence.sql.out        ← evidência no banco (pastas, documento, papel)
```

Evidência canônica do gate: `harness/l1-stage-b-default.json`
(`harness.config.json` → `evidence.path` + `.agents/schemas/harness-report.schema.json`).
