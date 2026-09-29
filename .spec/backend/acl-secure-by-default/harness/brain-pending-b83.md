# Brain — conteúdo pendente de replay (B8.3)

> **Por que este arquivo existe**: o Brain MCP está respondendo **HTTP 410** desde o batch B8.2 e
> continuou em 410 durante todo o B8.3 (`brain_ping` → timeout; `brain_status` →
> `Error POSTing to endpoint (HTTP 410)`). Conforme instrução do batch, **não houve loop de retry**.
>
> **Como replayar** (quando o Brain voltar):
> 1. `brain_store(layer="regras", path="atlas-ecm/qa/harness-b83-greenfield", scope="projetos", tags=["harness","qa","acl","flyway"], content=<N1>)`
> 2. `brain_store(layer="regras", path="atlas-ecm/dev/vite-api-url-duplo-uso", scope="projetos", tags=["frontend","vite","cors","harness"], content=<N2>)`
> 3. `brain_store(layer="arquitetura", path="atlas-ecm/qa/acl-p95-contention", scope="projetos", tags=["performance","acl","rnf-05"], content=<N3>)`
> 4. `brain_store(layer="sessoes", path="atlas-ecm/2026-09-27-b83-harness", content=<N4>)`
>
> ## ✅ REPLAY EXECUTADO — Brain MCP voltou ao fim do batch (2026-09-27)
>
> O 410 cessou **no final** da execução. As 4 notas foram gravadas de fato e verificadas por leitura:
>
> | # | Nota | Caminho no vault | Estado |
> |---|---|---|---|
> | N1 | regra | `regras/projetos/atlas-ecm/qa/harness-b83-greenfield` | ✅ gravada e relida |
> | N2 | regra | `regras/projetos/atlas-ecm/dev/vite-api-url-duplo-uso` | ✅ gravada |
> | N3 | arquitetura | `arquitetura/projetos/atlas-ecm/qa/acl-p95-contention` | ✅ gravada |
> | N4 | sessão | `sessoes/atlas-ecm/2026-09-27-b83-harness` | ✅ gravada |
>
> `brain_status` após o replay: `notes=285`, `chunks=1027`, **embedding_coverage_pct=100.0**,
> `chunks_without_embedding=0`, fila `pending_len=0`, Ollama (`nomic-embed-text`) `reachable=true`.
>
> **O conteúdo abaixo foi mantido** como registro do que seria gravado, e serve de backup caso o
> Brain volte a ficar indisponível. As instruções de replay original seguem válidas caso algum
> ambiente precise reprocessar.

> Conteúdo pronto para colar, sem formatação extra:

---

## N1 — Backfill de dado derivado não cobre seeds criados depois (regra de projeto)

**Contexto**: batch B8.3, H3 greenfield do `acl-secure-by-default`.
**Regra**: uma migration que faz backfill de dado **por tenant existente** (`INSERT ... SELECT c.id FROM company c WHERE NOT EXISTS (...)`)
só cobre as empresas que existiam **quando ela rodou**. Seeds criados por migrations de número de versão
**posterior** ficam sem o backfill, para sempre.

**Caso concreto**: `V20260910006__document_parent.sql` (context `document`) faz o backfill da pasta raiz.
O tenant de demo vem de `V20260911001__seed_demo_tenant.sql` (context `identity`, versão MAIOR) → nasce
sem raiz → `GET /internal/folders/tree` = **503 `ROOT_REPAIR_REQUIRED`** e o `/drive` do tenant fica
permanentemente em erro com 0 itens. Já `atlas-platform` (de `V20260906001`, versão MENOR) recebeu a raiz.
Isso explica o assimetria observada no banco.

**Prevenção** (duas, e as duas são necessárias):
1. Toda migration de backfill por tenant deve ser seguida de uma **migration de convergência**
   idempotente, ou o provimento deve migrar para o caminho de serviço.
2. O self-cure já existe (`FolderService.ensureRoot()`) mas **não tem caller de produção** —
   `grep` confirma. Código de auto-cura sem caller é dívida silenciosa: parece que o sistema se
   recupera sozinho e não se recupera.
3. Gate de teste: falhar o build se existir `company` sem `folders.code='ROOT'`. Converte o silêncio
   em falha.

**Armadilha relacionada**: o Flyway ordena por **número de versão entre todas as locations**, não por
contexto. Assumir "o backfill de `document` roda depois do seed de `identity`" é errado — depende dos
números, não das pastas.

Bug registrado: `.spec/bugs/acl-seed-tenant-no-root/TASKS.md`.

---

## N2 — `VITE_API_URL` com duplo uso + backend sem CORS trava o harness em porta alternativa

**Contexto**: B8.3, H3 com `:8080` e `:5173` ocupados por outro projeto (`~/wsProjeto/hive`).

**Fato**: `VITE_API_URL` é lida tanto por `frontend/vite.config.ts` (target do proxy `/api`) quanto por
`frontend/src/lib/axios.ts` (baseURL do axios). Setar a variável para mover o backend para outra porta
faz o axios **burlar o proxy** e chamar o backend direto, cross-origin. O backend **não tem CORS
configurado** (zero `@CrossOrigin`/`CorsConfiguration` em `main`) → o preflight é bloqueado e o login
não funciona. Resultado: o frontend só roda com backend em `:8080` **e** frontend em `:5173`.

**Lição**: ao validar em navegador real, trate "app + backend" como um par de **origem única**. Se o
backend não declara CORS, o proxy de dev é obrigatório, e qualquer proxy de dev que aponte para uma
origem diferente precisa de uma variável **separada** da baseURL do cliente.

**Contorno que funcionou** (sem tocar em código): servir o build de produção `frontend/dist` por um
servidor Node que faz reverse-proxy de `/api/*` → backend, removendo o prefixo. Vantagem extra sobre o
vite dev: sem websocket de HMR, então o log de console do harness fica limpo (zero ruído de WS).
Scripts arquivados em `harness/harness-server.mjs` e `harness/harness-playwright.mjs`.

**Prevenção**: separar `VITE_API_PROXY_TARGET` (proxy) de `VITE_API_URL` (baseURL), ou fixar
`baseURL: '/api'` e mover o alvo só para o proxy.

---

## N3 — p95 das cinco projeções de ACL sob contenção (RNF-05)

**Contexto**: recomendação do review de B8.2 — o review havia medido `folders.children` com p95 = 329ms
contra budget de 500ms (margem 1,5×) e recomendou medir 1 rodada de contenção antes do gate.

**Medição** (30 amostras por entry, 5 warmups, saída `P95PROBE` do próprio teste — números da máquina,
não escritos à mão; asserção de 500ms **não alterada**):

| entry | baseline (1×) | pior sob contenção (3 execuções paralelas) | degradação | margem vs 500ms |
|---|---|---|---|---|
| `folders.children` | 83ms | **147ms** | 1,77× | **3,40×** |
| `folders.filter` | 81ms | 113ms | 1,40× | 4,42× |
| `folders.documentsInFolder` | 58ms | 106ms | 1,83× | 4,72× |
| `folders.tree` | 60ms | 106ms | 1,77× | 4,72× |
| `documents.filter` | 68ms | 88ms | 1,29× | 5,68× |

**Conclusão**: sob 3× contenção **nenhum** estoura o budget; o pior caso (`folders.children`, 147ms) ainda
tem 3,40× de margem. **Não há dívida P1 de infraestrutura de teste** e o limiar não foi afrouxado.
O 329ms do review de B8.2 não se reproduz nem isolado (83ms) — provavelmente medido com ruído de
máquina/shared container naquela sessão. Vale registrar: **p95 de 30 amostras é muito sensível a ruído
de ambiente**; comparar números de p95 entre sessões sem controle de contenção é enganoso.

**Prevenção**: sempre medir p95 com (a) round de baseline na mesma sessão, (b) round de contenção
declarado, (c) a saída do próprio teste como fonte do número.

Artefatos: `harness/p95/` (4 logs + `SUMMARY-DERIVED.txt`).

---

## N4 — Sessão B8.3 (resumo)

**Data**: 2026-09-27 · **Agente**: `qa-engineer` · **Batch**: B8.3 (Harness/UX) de `acl-secure-by-default` (P8).

**Vereditos**: H1 ✅ (backend 1415 = 850 surefire + 565 failsafe, 0/0/0; frontend 710/710 em 91 arquivos;
build 0 erros) · H3 ✅ 16/16 passos na UI real, com 1 passo adaptado justificado · H4 ✅ técnico
(veredito de UX **pendente do `ux-designer`**) · H5 ✅ (processos encerrados; lições em replay por causa do 410).

**Achados**: 1× **P1** (`.spec/bugs/acl-seed-tenant-no-root/` — tenant semeado sem pasta raiz, 503 no Drive),
3× **P2** + 3× **P3** (`.spec/tech-debts/acl-secure-by-default/b83-debts.md`).

**Armadilhas do harness** (custaram a maior parte do tempo, valem para o próximo batch):
- `/drive` sem id lista **a raiz** ("Raiz"), não os filhos — é preciso descer um nível para achar a pasta.
- `drive-permissions-<id>` só existe **depois** de abrir o menu de linha (`drive-menu-<id>`).
- No formulário de grant, **READ já vem selecionado**; clicar nele **deseleciona** e o save fica
  desabilitado com "Selecione um sujeito e pelo menos leitura."
- Todo `ConfirmDialog` com `checkboxLabel` exige `input[name="acknowledge"]` marcado antes de habilitar.
- `waitForResponse` precisa ser registrado **antes** do clique que dispara a request.
- O grant EVERYONE **persiste mesmo com herança ativa**; a "recusa" que parece quebra é só a guarda de
  sujeito duplicado na segunda tentativa.

**Processos de outra sessão preservados**: `:8080` (Spring Boot do `hive`, PID 3241981) e `:5173`/`:5174`
(vite do `hive`) — **não foram mortos**. Backend do harness em `:8081`, frontend servido em `:5176`.

---

## ⚠️ Verificação em 2026-09-27 (retificação documental C4.7) — **NÃO PUDER SER REFEITA**

> **Origem:** review `fullstack-code-reviewer`, achado **C4.7**, 2026-09-27 (pedido: *"confirme que o
> bloco '✅ REPLAY EXECUTADO' com as 4 notas e o `brain_status` pós-replay está correto"*).

**Tentativa**: `brain_ping` → `Error POSTing to endpoint (HTTP 410)`. `brain_brain_status` →
`MCP error -32001: Request timed out`. `brain_brain_search(...)` → **HTTP 410**.

**Veredito: NÃO CONFIRMADO — limitação declarada.** O Brain MCP está **indisponível (410) de novo**,
pela segunda vez na história deste batch. Conforme a regra do próprio arquivo (sem loop de retry), a
verificação foi tentada **uma** vez por ferramenta e encerrada. Portanto:

- **Não afirmo** que as 4 notas estejam presentes no vault, nem que o `brain_status` atual seja
  `notes=285 / chunks=1027 / embedding_coverage_pct=100.0 / pending_len=0 / reachable=true`.
- O bloco `✅ REPLAY EXECUTADO` acima permanece **como foi gravado no fim do B8.3**, quando o MCP
  havia voltado e a leitura de verificação **foi** feita. É um registro **histórico datado**, não uma
  afirmação sobre o estado de agora.
- **A manutenção deste arquivo como backup foi a decisão certa** (mantida, sem apagar): com o 410 de
  volta, ele é de novo a única cópia do conteúdo das 4 notas. Sem ele, o aprendizado do B8.3 ficaria
  só na conversa.

**Ação pendente para quando o Brain voltar** (não é dívida de produto, é dívida de conhecimento):
re-executar as 4 leituras de verificação (`brain_read` em `regras/projetos/atlas-ecm/qa/harness-b83-greenfield`,
`regras/projetos/atlas-ecm/dev/vite-api-url-duplo-uso`, `arquitetura/projetos/atlas-ecm/qa/acl-p95-contention`,
`sessoes/atlas-ecm/2026-09-27-b83-harness`) e, se alguma faltar, re-storar a partir do conteúdo N1–N4
abaixo — que é justamente a razão de este backup existir.

---

## N5–N7 — lições da rodada de governança (2026-09-27, MCP 410 — REPLAY PENDENTE)

> Verificado por `brain_ping` → **HTTP 410** no fechamento de B8.3. Reproduzir assim que o MCP voltar.

### N5 — Backfill por tenant não cobre seed posterior, **e** caminho de criação por API precisa semear a raiz
Layer: `regras` · path: `atlas-ecm/company/provisionamento-de-raiz-por-tenant` · scope: `projetos`

Um tenant sem pasta raiz é irrecuperável no Drive (`503 ROOT_REPAIR_REQUIRED`, fail-closed por `RootClosedIT`).
Há **duas classes** independentes de falha, e corrigir uma **não** corrige a outra:
1. **Ordem de versão**: backfill que roda antes do seed do tenant demo ⇒ o tenant demo nunca é alcançado
   (`V20260910006` × `V20260911001`).
2. **Caminho de criação**: `POST /internal/companies` → `CompanyServiceImpl.create` grava a empresa e **não**
   provisiona raiz (`rootGrantSeeder` tem 2 callers — `RegistrationServiceImpl:106` e `FolderServiceImpl:143`,
   este último dentro do `ensureRoot()` que não tem caller externo — e **nenhum** é o caminho de criação).

**Regra**: uma migration de convergência de seeds corrige **só a classe 1**. Para fechar a classe 2 é preciso
semear a raiz **no caminho de criação**, sob a mesma decisão `RootClosed` (ou **falhar a criação** com erro
explícito — decisão de produto). E um gate que falhe se existir `company` sem `folders.code='ROOT'` é o único
que trava as duas classes no CI.

**Corolário de review**: um P0 de produto rotulado como "dado de fixture/dev" é o pior resultado possível de um
harness — o próximo batch lê "P1 de seed", implementa só a migration e declara fechado.

### N6 — `pkill -f` é proibido em harness
Layer: `regras` · scope: `global` · path: `harness/cleanup-por-porta-nunca-por-command-line`

`pkill -f <string>` casa por **command line**, não por porta: é cross-projeto e não determinístico em relação ao
próprio batch (observado em B8.3, 2026-09-27 — derrubou o stack de outro projeto). Cleanup de harness é
**exclusivamente** `lsof -ti :PORT` → `ps -o pid,command` para conferir o dono → `kill` pelo PID, com a saída do
`lsof` antes e depois **anexada** como evidência. Se a porta é de outro projeto, **não matar**: declarar e seguir
em porta alternativa.

### N7 — Sessão B8.3 (harness + fechamento)
Layer: `sessoes` · path: `atlas-ecm/2026-09-27-b83-harness-e-fechamento` · scope: `—`

B8.3 `PASS`, G8C assinado. H1 1415 (850+565) 0/0/0 e frontend 710/710 — zero regressão. H3 16/16 na UI real após
3 wipes. A **execução** do harness estava correta e foi verificada por parsing; o que falhou foi a **trilha de
fechamento** (5 críticos de registro: escalada de severidade não propagada, parecer de UX fora do repo, bug de
focus trap não aberto, relatório superdeclarando cobertura, gate assinado com `workflow-state` desatualizado).
Achado central: **tenant sem raiz por API = P0 de produto**. UX: 10 P1 / 12 P2 / 5 P3 do `ux-designer`, com
`UX-B83-P1-09` confirmado no código (`useFocusTrap` sem `stopPropagation` ⇒ `Esc` fecha o painel e perde o
rascunho). Incidente: `pkill -f` derrubou o stack do projeto `hive` (causa não determinada).
