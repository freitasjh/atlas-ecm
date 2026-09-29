# Tech Debts — acl-secure-by-default (B7.1–B7.3, Atlas ECM)

> Origem: `fullstack-code-reviewer` pós-B7.1 (2026-09-25, veredito APPROVED, zero crítico/atenção). Governança — **sem `src`** neste arquivo. Nenhum item aqui fecha nem bloqueia batch, fase ou gate.
>
> **Contexto**: B7.1 entregou a projeção exato por janelas com `Isolation.REPEATABLE_READ` nas cinco entradas de projeção multi-window (ADR-020). Os débitos abaixo são **não bloqueantes** e não invalidam o batch: 3 follow-ups registrados pelo review, 4 itens catalogados aqui (os dois débitos pré-existentes de query-por-item formam um único follow-up).

## Não bloqueantes registrados no review de B7.1

| ID | Débito | Origem | Contexto | Critério de aceite | Prioridade |
|---|---|---|---|---|---|
| **TD-ACL-B71-01** | Scanner de projeção duplicado — `scanProjected`, `requireWithinDeadline`, `elapsedMs`, `budgetExceeded`, `projectionUnavailable`, `toPage`, `CandidateWindow`, `WindowOutcome` existem em `FolderServiceImpl` e em `DocumentServiceImpl` com corpo quase idêntico (~70 linhas cada) | Review B7.1 | `document/impl/.../service/FolderServiceImpl.java:649-770` e `DocumentServiceImpl.java:514-620` | Extrair para colaborador único parametrizado por operação/window-strategy; ambas as operações produzem a mesma página, total exato e mesmos motivos de 503; suite completa verde | P3 — follow-up de B7.2+ |
| **TD-ACL-B71-02** | Ancestrais de `folderChainsForEntities` dispersos entre o assembler e os consumidores | Review B7.1 | `document/impl/.../acl/AclContextAssembler.java:121` consumido por `FolderServiceImpl.java:851` | Monitorar custo por chamada; se passar a N+1 de chain, criar índice/batch de ancestrais em fase própria com IT de query count | P3 — monitorar |
| **TD-ACL-B71-03** | `resolveCurrentNumber` faz 1 query por item da página | Review B7.1 | `document/impl/.../service/DocumentServiceImpl.java:398`, chamada no `toPage` de `filter` | Pré-existente, **não introduzido por B7.1** e fora do escopo da projeção. Se aceito, registrar ADR; se corrigido, batch em lote por janela com IT de query count | P3 — pré-existente, monitorar — **RESOLVIDO: `pendingRemove` limpo no `finally` de `onConfirmRemove`; diálogo fecha quando a escrita assenta (sucesso ou recusa), permanece aberto só durante o loading (`:loading="removing"` desabilita o confirm, sem duplo envio); banner + `Retry` alcançáveis; matriz 403/409/422/503 coberta em teste. Review final APPROVED.** |
| **TD-ACL-B71-04** | `DocumentVersionService.listVersions` retorna `Page` completa em endpoint paginado | Review B7.1 | `document/impl/.../service/DocumentVersionServiceImpl.java:216` | Pré-existente, **não introduzido por B7.1**. Alinhar ao padrão de projeção exata de B7.1 em fase própria, com contrato de total preservado | P3 — pré-existente, monitorar — **RESOLVIDO: `pendingRemove` limpo no `finally` de `onConfirmRemove`; diálogo fecha quando a escrita assenta (sucesso ou recusa), permanece aberto só durante o loading (`:loading="removing"` desabilita o confirm, sem duplo envio); banner + `Retry` alcançáveis; matriz 403/409/422/503 coberta em teste. Review final APPROVED.** |

## Débitos registrados em B7.3 (Y-A/Y-B/Y-C/Y-D, 2026-09-26)

> Origem: `fullstack-code-reviewer` pós-B7.3 + harness H3 (Chrome real, backend real, PostgreSQL real).
> Evidência: `.spec/backend/acl-secure-by-default/evidence/p7/harness/` (log, 12 screenshots, `result.json`).
> Nenhum item abaixo altera `src` neste batch; todos são follow-ups com batch próprio.

| ID | Débito | Origem | Contexto | Critério de aceite | Prioridade |
|---|---|---|---|---|---|
| **TD-ACL-B73-01** | **`npm run lint` não é executável**: o script `eslint . --max-warnings 0` existe em `frontend/package.json`, mas `eslint` **não está em `devDependencies`** e não há binário em `node_modules/.bin`. O gate de lint do frontend é inexistente — nenhuma regra de `.agents/rules/frontend-coding-standards.md` é verificada por máquina | Review B7.3 (débito explícito do batch) | `frontend/package.json:11`, `frontend/node_modules/.bin` (sem `eslint`) | Adicionar `eslint` + `@eslint/js` + `typescript-eslint` + `eslint-plugin-vue` + `vue-eslint-parser` + `eslint-config-prettier` e um `eslint.config.js` flat config; `npm run lint` verde com `--max-warnings 0`; rodar em CI. **Nenhuma dependência foi instalada neste batch** (decisão do orchestrator) | P2 — gate ausente |
| **TD-ACL-B73-02** | **Toast global sem host visual**: `useToast()` é um buffer global (`toast.items`) que nenhuma tela renderiza como host. `CompanyFormView`, `LoginView` e `RegisterView` escrevem nele e cada um renderiza o seu próprio `<span>` local; o painel de ACL não tinha host nenhum e mesmo assim empurrava cada resultado para o buffer — crescimento sem renderização e dependência de um sink inexistente | Review B7.3 (Y-D) + harness | `frontend/src/composables/useToast.ts`, `frontend/src/modules/acl/composables/useAclPanel.ts:announce` | B7.3 removeu a dependência: o painel anuncia **apenas** via `onAnnounce` (live region local, buffer de 1 mensagem, limpo a cada open/close). Follow-up: introduzir `ToastHost.vue` real no layout autenticado, migrar as três telas que escrevem no buffer e decidir se `toast.items` passa a ter dono único | P2 — dívida de UX herdada |
| **TD-ACL-B73-03** ✅ **RESOLVIDO 2026-09-26** | **[RESOLVIDO] Banner de exposição EVERYONE fica obsoleto após um `DELETE`**: `removeGrant` filtra a lista local mas não recalcula `warnings`, então remover o único grant EVERYONE deixa o banner `EVERYONE_PUBLIC_EXPOSURE` na tela até o próximo GET. A tela **super**-declara a exposição (nunca sub-declara), logo a falha é fail-safe, mas é um dado de segurança errado na UI | Harness H3 B7.3 (check `the EVERYONE banner is gone after the removal` → FAIL, `evidence/p7/harness/08-after-everyone-remove.png`) | `frontend/src/modules/acl/composables/useAclPanel.ts:removeGrant` | Decisão de SPEC entre (a) filtrar o warning do sujeito removido localmente e (b) refazer o GET após um `DELETE` bem-sucedido. Exige teste de componente (DOM) e re-harness | P1 para UX de segurança — **fail-safe**, não bloqueia o batch — **RESOLVIDO: refetch autoritativo pós-DELETE (`load({ background: true, announceWarnings: false })`); warning sempre é veredito do GET, nunca derivado da lista local; falha de refetch zera `loadedOnce` → `canWrite=false` fail-closed; harness real 55/55 provando `DELETE` → `GET /permissions` → banner limpo. Review final APPROVED.** |
| **TD-ACL-B73-04** ✅ **RESOLVIDO 2026-09-26** | **[RESOLVIDO] ConfirmDialog de remoção bloqueia a tabela após escrita recusada**: quando o `DELETE` é recusado (409/422), `pendingRemove` continua preenchido e o overlay fica aberto sobre a tabela; o usuário precisa clicar fora ou apertar Esc para voltar a agir. Comportamento pré-existente, **não introduzido por B7.3** (o harness precisou de um `dismissOverlays` explícito) | Harness H3 B7.3 | `frontend/src/modules/acl/components/AclPanel.vue:askRemove/onConfirmRemove` | Ao fechar o painel de confirmação após uma escrita recusada (ou mover a mensagem para dentro do diálogo), a tabela volta a ser acionável sem gesto extra. Requer decisão de UX | P3 — pré-existente, monitorar — **RESOLVIDO: `pendingRemove` limpo no `finally` de `onConfirmRemove`; diálogo fecha quando a escrita assenta (sucesso ou recusa), permanece aberto só durante o loading (`:loading="removing"` desabilita o confirm, sem duplo envio); banner + `Retry` alcançáveis; matriz 403/409/422/503 coberta em teste. Review final APPROVED.** |

### Débitos residuais abertos no fechamento de B7.3 (2026-09-26, review final)

| ID | Débito | Origem | Contexto | Critério de aceite | Prioridade |
|---|---|---|---|---|---|
| **TD-ACL-B73-05** | Exposição **nova** revelada pelo refetch pós-DELETE não é anunciada na live region (`announceWarnings: false` suprime o anúncio): o banner fica visível, mas o leitor de tela só ouviu "grant removido" | Review final B7.3 (R1) | `frontend/src/modules/acl/composables/useAclPanel.ts` (`load` background pós-DELETE) | Anunciar apenas na transição `false → true` de `everyoneWarning` (comparar antes/depois), sem duplicar o anúncio da escrita; teste DOM de announcements | P2 — a11y, não bloqueia B7.3 |
| **TD-ACL-B73-06** | Falha no refetch após DELETE aceito limpa a tabela (`showTable` falso por `loadedOnce=false`). Fail-closed correto, mas a lista legível some por um GET 5xx transitório | Review final B7.3 (R3) | `useAclPanel.ts` (caminho de erro do refetch background) | Avaliar manter `grants` pintados com `canWrite=false` (leitura preservada, escrita bloqueada) em vez de esconder a tabela; harness com 503 no refetch | P2 — UX, não bloqueia B7.3 |
| **TD-ACL-B73-07** | `Retry` visível em recusa 403 (não recuperável) repete a mesma requisição | Review final B7.3 (🟢 com follow-up) | `AclPanel.vue` banner `acl-retry` | Marcar o banner com `retryable` e ocultar/rotular o retry quando o status não é transitório (403/404) | P3 — cosmético/UX |

### Achados verificados **sem** débito em B7.3

- Tabela de grants, `edit` e `remove` permanecem presentes e utilizáveis após 409/403/422 de escrita, desde que `loadedOnce === true` (Y-A) — provado no browser real.
- `canWrite` é fail-closed quando só o **tipo** muda sob o mesmo id (Y-C); o painel recarrega por `type:id`.
- Cada resultado (sucesso/aviso/erro) é anunciado **exatamente uma vez**: banners `role="note"` sem `aria-live`, live region local como único sink (Y-B).
- Console do browser: **0 erros e 0 warnings** fora das duas respostas injetadas de propósito (503 no GET, 422 no DELETE). Nenhum `4xx/5xx` inesperado em 19 chamadas de API.

## Débitos movidos de B8.1 para cá em B8.1-fix (2026-09-26)

> Origem: findings de B8.1 (matriz SEC-01..23), registrados em
> `.spec/bugs/acl-subject-anti-oracle/TASKS.md`. BUG-ACL-01/02/03 foram **corrigidos** no batch
> B8.1-fix; **estes dois permanecem abertos** e não podem ser corrigidos sem batch próprio — um
> exige migration, o outro exige configuração de log.

| ID | Débito | Origem | Contexto | Critério de aceite | Prioridade |
|---|---|---|---|---|---|
| **TD-ACL-B81-01** (`BUG-ACL-04`) | `uq_node_grant_everyone` é um índice único parcial **sem `company_id`**: `CREATE UNIQUE INDEX ... ON node_grant (resource_type, resource_id) WHERE subject_everyone`. Duas empresas nunca podem ter um grant EVERYONE sobre o mesmo `resource_id`; todos os outros índices de `node_grant` **incluem** `company_id` | Matriz B8.1 / SEC-04 | `backend/access-control/dbupdate/src/main/resources/db/migration/access-control/V20260912001__create_access_control.sql:33-34` | Nova migration (nunca editar a aplicada): `DROP INDEX IF EXISTS uq_node_grant_everyone;` + `CREATE UNIQUE INDEX ... ON node_grant (company_id, resource_type, resource_id) WHERE subject_everyone;` em bloco único, sem janela sem proteção. Prova: `NodeGrantSeedManifestIT` passa a inserir um EVERYONE em **cada** empresa sobre o mesmo `resource_id` e afirmar coexistência; `AclMigrationReversalIT` garante que a remoção do índice não quebra `validate()` nem a ordem do bundle | **P3** — `resource_id` é UUID gerado pelo servidor, colisão entre tenants não é alcançável por atacante; efeito é operacional (backfill/import que reusa identificadores trava a exposição pública de uma empresa) |
| **TD-ACL-B81-02** (`BUG-ACL-05`) | No caminho de falha de auditoria (503), o logger JDBC do Hibernate emite em WARN `ERROR: relation "acl_audit_event" does not exist` + `SQLState: 42P01` no log do processo. RF-SEC-19 ("resposta/log sem SQL") é violado **no log**, embora a resposta 503 esteja correta e genérica | Matriz B8.1 / SEC-19 | `org.hibernate.orm.jdbc.error` em WARN (default); `AclAuditServiceImpl#logSecondaryFailure` registra o evento sem a exceção, mas o log do driver vem antes e não passa por redator | Rebaixar `logging.level.org.hibernate.orm.jdbc.error` para `ERROR`/`OFF` em `application-it.properties` e em produção (o log estruturado de `AclAuditServiceImpl` continua sendo a fonte de diagnóstico, com `errorCode` em vez de SQL) — **ou** filtro de log que redija a mensagem do driver. Só então `DeniedResponseProjectionIT.whenDeniedOperationsFail_thenLogsCarryNoPiiSecretSqlOrStackTrace` pode passar a afirmar ausência de nome de relação/SQLState (hoje a asserção está deliberadamente limitada a stack frames e cadeias causais) | **P2** — conformidade A09/log interno; nada disso chega ao chamador |

## Regra H2.3
- Nenhum item de B7.1 é P1/P2: **zero débitos bloqueantes** oriundos de B7.1.
- Em B7.3: `TD-ACL-B73-01` (lint) e `TD-ACL-B73-02` (toast sem host) são débitos **pré-existentes de infraestrutura**; `TD-ACL-B73-03` e `TD-ACL-B73-04` foram **achados reais do harness e resolvidos dentro de B7.3** com TDD, review e re-harness (55/55); `TD-ACL-B73-05..07` são residuais P2/P3 do review final. Nenhum item bloqueia o batch.
- Nenhum item autoriza `@Disabled`, `assumeTrue` ou skip para "passar" a suite.
- Correção de qualquer item exige TDD (teste antes da implementação), review com zero crítico e suite completa verde — `mvn clean install -Dintegration.test.skip=false -Pintegration` e `npm run test:run` + `npm run build`.
- Nenhum item pode ser usado para clicar checkbox, marcar fase como concluída ou dispensar gate.

## Estado do batch

- B7.1: `PASS`; review `APPROVED`; stop gate G7A verde.
- Validação: full suite 761 unit + 468 IT = 1229 testes, 0 falhas/0 erros/0 skips; Schema 5/5; Flyway 23/23; main DB untouched.
- B7.2: `PASS`; review `APPROVED`; migration `V20260926001` aplicada.
- B7.3: **PASS**; review final `APPROVED` (zero crítico, zero bloqueante). Fechado em 2026-09-26.
  - Escopo: **somente frontend** (`frontend/src/modules/acl/**` + i18n) — sem backend, sem migration e sem B8.
  - Entregas verificadas: payload canônico; EVERYONE opt-in com `confirmPublicExposure` + warning + marker; code-first errors (`aclMachineCode` com precedência `code` > mensagem UPPER_SNAKE, pois `GlobalExceptionHandler.handleBase` omite `code`); 404 anti-oracle; 503 com retry; `null` vs `undefined` fail-closed; `subjectType` inválido → oculto/unknown; C1 fail-closed de escrita (`canWrite = loadedOnce && loadedType:type:id && !isLoading`, `refuseWriteWithoutState`); Y5 recusa visível sem return silencioso; Y-A `showTable` sobrevive a erro de escrita; Y-B anúncio único; Y-C identidade `type:id`; Y-D sem sink global de toast; TD-B73-04 diálogo fecha no settle; TD-B73-03 refetch autoritativo pós-DELETE.
  - H1: `npm run test:run` **710/710 verdes** (91 arquivos; ACL 219 = composable 63 + componente 72), `npm run build` (vue-tsc + vite) verde. 2 timeouts flaky de carga na 1ª rodada, verdes na rodada completa e isolados (pré-existente, não é lógica).
  - H3 real (Chrome + backend :8080 + PostgreSQL real): **55/55 checks PASS** — `evidence/p7/harness/b73-td.js`, `harness-b73-td.log`, `td/result-td.json`, 8 screenshots. Matriz 403/409/422/503 com diálogo ausente + banner + Retry + tabela acionável; EVERYONE com `DELETE` → `GET /permissions` comprovado na network → banner limpo; reopen limpo; 375×800 sem overflow. Console: 0 erros inesperados (4 = recusas injetadas), 0 warnings; API 23×2xx + 4 recusas injetadas; **:8080 e :5173 livres**.
  - Limitação honesta: "remover um de dois EVERYONE" não é reproduzível no backend real (422 `ACL_DUPLICATE_SUBJECT`, sujeito único) → coberto por teste unitário + DOM com `fakeAclBackend` stateful; o caso single-EVERYONE foi verificado no browser real.
  - `npm run lint` não executável: `eslint` ausente de `devDependencies` (`TD-ACL-B73-01`, P2, gate de ferramental ausente). Nenhuma dependência instalada neste batch.
  - Residuais abertos: `TD-ACL-B73-01` (lint), `TD-ACL-B73-02` (toast sem host), `TD-ACL-B73-05` (a11y refetch), `TD-ACL-B73-06` (UX refetch 5xx), `TD-ACL-B73-07` (retry em 403). Nenhum bloqueia B8.1.
- B8.1: matriz de segurança SEC-01..23 fechada com 5 findings registrados (0 bypass).
- B8.1-fix (etapa 1 — produção, 2026-09-26): **BUG-ACL-01, BUG-ACL-02 e BUG-ACL-03 corrigidos** com
  TDD; SEC-02 e SEC-05 voltam a `PASS` sem defeito pinado. **BUG-ACL-04 → `TD-ACL-B81-01` (P3)** e
  **BUG-ACL-05 → `TD-ACL-B81-02` (P2)** movidos para cá, sem correção. Validação: **1379 testes
  (845 surefire + 534 failsafe), 0/0/0**; Flyway 24/24; SchemaAlignment 5/5; main DB untouched;
  `:8080`/`:5173` livres.

## Débitos abertos no fechamento de B8.2 (2026-09-27, review)

> Origem: `fullstack-code-reviewer` pós-B8.2. Nenhum bloqueia B8.3; nenhum permite clickar checkbox ou dispensar gate.

| ID | Débito | Origem | Contexto | Critério de aceite | Prioridade |
|---|---|---|---|---|---|
| **TD-ACL-AUDIT-FINGERPRINT-2LDEF** | A guarda de fingerprint de idempotência em `AclAuditServiceImpl.handleExisting` é **redundante** no caminho sequencial (coberta por `isReplayed`) e **única barreira** no caminho concorrente. `isReplayed` (linha 343) e `recordInternal` (linha 60) fazem o mesmo `findByCompanyIdAndIdempotencyKey`; duas transações concorrentes com a **mesma key e payloads diferentes** passam ambas por `isReplayed` e só a segunda — que encontra a row da primeira — é barrada por `handleExisting` (linha 94). **Esse caminho não tem teste** (`ConcurrencyIT` de fingerprint diferente é sequencial) | Review B8.2 (C-R3); mutação M8 (remoção da checagem) ficou **12/12 verde** | `access-control/impl/.../service/AclAuditServiceImpl.java:60,94`; `PermissionApplicationServiceImpl.isReplayed` | IT de caracterização `whenConcurrentSameKeyDifferentPayload_thenExactlyOne409AndNoDivergentOperation` (par de 2 threads no padrão que `ConcurrencyIT` já usa para shapes). Cálculo da fingerprint já tem unit test; o gap é só a guarda de corrida | **P2** — integridade de auditoria/idempotência, não cosmético. Reclassificado de P3: mesma condição de `TD-ACL-EVERYONE-REVOKE-DERIVADOR` (invariante provadamente desacoplada por mutação, não coincidência de cobertura) |
| **TD-ACL-P95-MARGIN** | p95 real de `folders.children` = **329ms** contra budget de 500ms (margem **1,5×**), e o p95 é *nearest-rank* com `RUNS=30` ⇒ equivale ao **2º pior de 30** (resolução 3,3%). Um GC pause, um checkpoint do container ou um runner compartilhado 1,5× mais lento no caminho de banco deixa o assert vermelho. O deadline interno NÃO é o risco: `MAX_PROJECTION_MILLIS = 20_000L` (não 2s) ⇒ folga de 60× | Review B8.2 (C-R4); D-9 do evidence | `AclPerformanceIT` (budget 500ms, timeout 750ms, 1000 candidatos, sem cache) | 1) Rodar `P95LatencyBudget` **3×** e registrar o pior p95 antes de tratar 500ms como SGO. 2) Guard relativo pareado: `p95 ≤ budget` **E** `p95 ≤ 3× p50` — regressão de complexidade move p50, não só a cauda. 3) Rodadas de contenção em B8.3 (H3, Chrome + backend real). **Não** reduzir o dataset de 1000 candidatos (é o que torna `100×10=1000` e o 11º-window um orçamento derivado) e **não** afrouxar 500→750 sem aplicar (2) antes | **P2** — pré-SGO, **não** pré-B8.3 |
| **TD-ACL-P95-CSV-HEADER** | `target/p95-probe.csv` não emite cabeçalho; a ordem de colunas só existe em prosa (e a prosa afirmava um cabeçalho que não existia — ver §3.2 do evidence) | Review B8.2 (C-R5) | `AclPerformanceIT` (emissão do CSV) | Emitir a linha de cabeçalho `entry,p50,p95,max,samples,budget,timeout`; opcionalmente `run_id`/timestamp ou arquivo por build para o diff não ficar ambíguo entre rodadas | P3 — receipt auto-descritivo |
| **TD-ACL-EVERYONE-REVOKE-DERIVADOR** | `EVERYONE_REVOKE` é decidido em **dois** lugares independentes (`removalActionOf()` e um ramo em `successEvents()`). A mutação provou a independência: alterar um não quebra o teste do outro ⇒ a concordância é **coincidência de cobertura**, não invariante estrutural. Divergência faria o CHECK `chk_acl_audit_event_subject_action` recusar a transação, convertendo o revoke de exposição pública em 422 (negação de escrita) | B8.2 D-1 + review (Y2) | `access-control/impl/.../service/PermissionApplicationServiceImpl` | Derivador único; os dois caminhos chamam o mesmo; manter a matriz do CHECK coberta nos dois sentidos (5 recusadas, 3 admitidas) | **P2** — blast radius: revoke de exposição pública |

## Débitos de UX abertos no fechamento de B8.3 (2026-09-27)

> Origem: parecer do `ux-designer` (fonte da verdade visual) em B8.3, persistido em
> `.spec/frontend/acl-panel/UX-PARECER-B8.3.md`. **O `ux-designer` não tem ferramenta de escrita**: sem este
> registro, os achados viviam só na conversa e o gate G8C seria assinado errado. Nenhum item fecha batch, fase
> ou gate; nenhum implementa correção.

### P1 (10) — quebra de UX, exigem batch de frontend próprio
| ID | Local | Achado | Prioridade |
|---|---|---|---|
| **UX-B83-P1-01** | `BaseDataTable.vue:38,46` | Ações primárias (editar/remover/permissões) fora de tela em 375×800; indistinguível de "não existe". Alcança ACL, Drive e todos os `*ListView` | P1 — maior alcance: resolve 4+ telas |
| **UX-B83-P1-02** | `BrowseView.vue:171,182` | Estado de listagem afirma duas coisas contrárias: banner de erro 503 **e** empty state "Crie uma pasta" com 0 itens | P1 |
| **UX-B83-P1-03** | `BrowseView.vue:132` | CTA "Nova pasta" habilitado durante falha total de carga (`drive-upload` é guardado, o CTA de criação não) | P1 |
| **UX-B83-P1-04** | `BrowseView.vue:171` + i18n | 503 sem causa, sem recovery e sem saída; retry determinístico | P1 |
| **UX-B83-P1-05** | `AclPanel.vue:357` vs `GrantFormModal.vue` | Recusa de escrita renderizada **atrás do scrim**; live region também atrás do modal | P1 |
| **UX-B83-P1-06** | `BrowseView.vue:201-206`, `AclPanel.vue:444,453`, `GrantFormModal.vue:285` | Alvos de toque 32–40px no caminho primário (WCAG 2.5.8 pede 24; Apple/Material 44) — inconsistente com os 44px já usados na paginação | P1 |
| **UX-B83-P1-07** | `GrantFormModal.vue:263,277-282,343` | Rompe a doutrina de anúncio único: `role="alert"` + `aria-live` concorrentes, `alert` disparando a cada montagem; rótulo "Sujeito" 3× | P1 |
| **UX-B83-P1-08** | `GrantFormModal.vue` | UUID em texto livre como caminho co-principal, ao lado do buscador | P1 |
| **UX-B83-P1-09** | `useFocusTrap.ts:39-42` | `Esc` no modal fecha o painel e perde o rascunho; 2× `aria-modal="true"]` | P1 — **bug aberto** em `.spec/bugs/acl-escape-nested-trap/` |
| **UX-B83-P1-10** | `useAclPanel.ts` + `pt-BR.ts:846` | Anti-oracle sem evidência de UI e sem ação na copy | P1 |

### P2 (12) — degrada
`UX-B83-P2-01` retry incondicional que recarrega em vez de repetir (e descarta contexto) · `-02` eixo de privilégio
pintado com tokens de estado (vermelho de "Gestão" colide com o de "Remover") · `-03` chips cortados sem afordância,
escondendo o nível de maior consequência · `-04` mesma frase 3× na linha e 2× no modal · `-05` sem `X` no
cabeçalho do painel (o modal tem) · `-06` foco inicial no switch em vez do título · `-07` toolbar sem `flex-wrap`,
input `h-7`/`13px` em 375 · `-08` subtítulo ambíguo em árvore profunda · `-09` segmentado de 3 colunas em 375 ·
`-10` **drift de governança no `DESIGN.md`** (DEC-A11Y-04 manda `role="alert"`, o painel usa `role="note"` —
corrigido em B8.3) · `-11` sem locale switcher: `en-US` inalcançável, aprovação visual parcialmente provisória ·
`-12` **o estado mais denso (modal EVERYONE em 375) nunca foi capturado** — gate de qualquer aprovação visual.

### P3 (5)
`P3-01` cartão de aviso EVERYONE idêntico antes e depois de confirmar · `P3-02` marcador EVERYONE com dois
mecanismos de rótulo · `P3-03` `:aria-checked` redundante em checkbox nativo · `P3-04` microcopy
`"Inclui {levels}"` ambíguo · `P3-05` 12 das 21 mensagens `acl.errors.*` sem caminho de recuperação — **contagem verificada contra `pt-BR.ts`: 21 chaves em `acl.errors`**.

### Outros achados de B8.3 rebaixados/confirmados pelo review
| ID | Achado | Destino |
|---|---|---|
| **TD-ACL-UX-01** | `/logout` responde **401** com JWT stateless (chamada inútil) ⇒ **contamina a métrica "console zero error"** que o H3 consome. Não é ruído tolerável | P2 — precisa de decisão de produto antes de qualquer H4 com gate de console |
| **TD-ACL-UX-02** | `VITE_API_URL` com duplo uso (`vite.config.ts` proxy + `axios.ts` baseURL) e **zero CORS no backend** ⇒ o frontend é impossível de servir em origem própria sem proxy. Em produção/CDN é bloqueador | **P1 de empacotamento** (review) ou registrar explicitamente que o build só é suportado atrás de proxy `/api` e documentá-lo como requisito de deploy |
| **TD-ACL-UX-03** | `users/me` 22× / `types/filter` 14× no fluxo do harness; cresce linearmente com uso real. Cache de sessão de `users/me` é trivial (já reidratado do token) | P3 |
| **TD-ACL-HARNESS-PKILL** | Um agente de harness usou **`pkill -f` descuidado** no cleanup, que casa por **command line** e é cross-projeto: derrubou o stack do projeto `hive` (`:8080`/`:5173`) e a causa não pôde ser atribuída. `harness-continuous.md` H5.1 **já manda** `lsof -ti :PORT` | P1 de processo — regra nova em `harness-continuous.md` H5.1: **`pkill -f` é proibido em harness; cleanup exclusivamente por `lsof -ti :PORT` → PID → `kill`, com a saída do `lsof` anexada como evidência** |
| **TD-ACL-P95-MARGIN** (reclassificado) | p95 sob 3× contenção = 147ms, margem 3,40×; o 329ms de B8.2 não reproduz. Limiar de 500ms e dataset de 1000 candidatos **intocados**. Limitação declarada: as 3 execuções foram 3 JVMs/3 Testcontainers ⇒ mediu contenção de **host**, não de **banco** | Rebaixada de **P2 para P3 informativo**, com gatilho de reabertura: (a) qualquer p95 > 250ms em qualquer corrida ⇒ dívida; (b) exigir rodada **intra-JVM contra um único banco** antes de declarar folga |

## Débitos abertos no fechamento do P0 `acl-seed-tenant-no-root` (2026-09-27, rodada 3, review APPROVED)

> A切口 do bug foi **declarado FECHADO** com o invariante escrito como: *"qualquer caminho que **crie, ative ou
> promova** um administrador de tenant anuncia; nenhum anúncio ocorre fora da transação do produtor"* — que é
> exatamente o que as 4 cadeias HTTP + 3 negativos + `TC-16` provam. As arestas abaixo ficam **declaradas** para
> que ninguém escreva o invariante sem a ressalva.

| ID | Débito | Origem | Contexto | Critério de aceite | Prioridade |
|---|---|---|---|---|---|
| **TD-ACL-ROOT-UNBLOCK-EDGE** | O predicado real do seeder é **duplo**: membership `ACTIVE` **E** `app_user.status='ACTIVE'`. Duas arestas restauram "admin efetivo ativo" **sem** anunciar: (a) `CompanyUserServiceImpl.unblock:614-624` (`BLOCKED → ACTIVE` do membership, `POST /internal/company-users/{id}/unblock`); (b) `UserServiceImpl.unblockGlobal:222-236` (`app_user.status BLOCKED_GLOBAL → ACTIVE`). Num banco convergido, nenhum dos dois **cria** tenant quebrado — só importam para linhas que já eram ADMIN antes de `V20260927001`, e a convergência **declara de propósito** que não repara tenant sem admin ativo (fail-closed by design) | Review P0 rodada 3 (achado 1) | `identity/impl/.../CompanyUserServiceImpl.java:614-624`; `identity/impl/.../UserServiceImpl.java:222-236` | Publicar pelo mesmo helper em `unblock`, e avaliar `unblockGlobal` (que muda o predicado do seeder). **OU** registrar guarda explícita de "estado pré-fix, dívida aceita" e escrever o invariante com a ressalva | **P2** — não bloqueia o P0; consequence = 503 `noValidManage` eterno, mas só em linhas pré-fix |
| **TD-ACL-ROOT-DEMOTION-EVENT** | O `update` também publica no **rebaixamento** (união "admin antes ou depois"). O evento não mente — o payload é "esta membership é/foi admin; garanta a raiz usável", converge para o estado desejado, não para o delta — mas **não há âncora de teste**: `TC-14` (2→2) é compatível tanto com "emitiu e deduplicou" quanto com "não emitiu", e não existe unitário afirmando emissão no rebaixamento | Review P0 rodada 3 (achado 2) | `CompanyUserServiceImpl.update:375-402`; `CompanyRootProvisioningIT.TC-14` | Unitário que discrimine: afirmar **emissão** no rebaixamento e **ausência de efeito** (grant já existente). O IT deve separar "emitiu+deduplicou" de "não emitiu" (ex.: contagem de publicações no listener) | P3 |
| **TD-ACL-ROOT-PENDING-STATUS-GUARD** | O guard `status != ACTIVE` no helper é o ramo que impede anunciar admin não-ativo, e é **justamente** o que o javadoc vende — mas o ramo do caminho `update` (promoção de membership `PENDING_INVITE`) **não tem teste** | Review P0 rodada 3 (achado 3) | `CompanyUserServiceImpl.publishTenantAdminAssignedIfNeeded` | Teste: `update` de membership `PENDING_INVITE` para `COMPANY_ADMIN` ⇒ **não** publica | P3 |
| **TD-ACL-ROOT-PENDING-COMPANY-4XX** | O seeder exige `c.status='ACTIVE'` e `u.status='ACTIVE'`. Em tenant `PENDING_APPROVAL` (default de `CompanyServiceImpl:92`), `accept`/`createDirectMember` de `COMPANY_ADMIN` agora **falha com 4xx** ("Root seed requires an active creator in the same company") em vez de criar a membership e o Drive dar 503. Fail-closed e provavelmente correto, mas é **mudança de contrato de API em `identity`**, sem teste e sem registro | Review P0 rodada 3 (achado de arquitetura) | `TenantAdminAssigned` + seeder + `CompanyUserServiceImpl.accept` | Teste que fixe o 4xx intencional **e** decisão de produto documentada: o `create` deve ativar a empresa, ou o onboarding de admin deve ser bloqueado enquanto `PENDING_APPROVAL`? | P2 — decisão de produto |
| **TD-ACL-ROOT-EVENT-JAVADOC** | O javadoc de `TenantAdminAssigned` ainda diz "Published when the membership is **created with** the tenant administrator role" — pré-rodada-3. É o documento que o **próximo produtor** vai ler para decidir se anuncia; deve descrever o predicado ("membership é admin **ativo**; garante a raiz usável") | Review P0 rodada 3 | `identity/api/.../events/TenantAdminAssigned.java` | Javadoc descrevendo o predicado real, não o gatilho original | P3 — documentação que governa código futuro |
| **TD-ACL-ROOT-WRITER-INJECTION** | `CompanyRootProvisioningFailureIT` usa `@MockitoBean TenantRootProvisioner` (porta mockada): prova a **fronteira de rollback**, não falha real do `RootFolderWriter` (query nativa estourando). `TC-16` cobre falta de transação, não falha de escrita | Bug doc, declarada | `bootstrap/.../it/accesscontrol/CompanyRootProvisioningFailureIT` | Injeção de falha em nível de container (derrubar/reescrever a tabela `folders` no Postgres do teste) | P2 — batch de infraestrutura de teste |
| **TD-ACL-P95-MARGIN** (REABERTA) | **Gatilho disparado.** `AclPerformanceIT.whenFolderFilter_thenP95IsWithinBudget` falhou numa execução: a métrrica do assert é **p95** (imprime p50/p95/max), com p50=249ms e max=587ms ⇒ **p95 > 500ms** contra budget de 500ms e timeout 750ms (5 warmups + 30 runs, 1000 candidatos, 1 banco). Na rodada seguinte `folders.filter` deu p50=193/p95=231/max=260 — **não reproduziu**. Causa **provável** (contenção de host/GC/checkpoint) declarada **não provada**; não se sabe se o banco estava lento, porque falta a rodada intra-JVM contra um único banco. Budget **não** alargado | Review da rodada 1 do P0 (achado 2) | `bootstrap/.../accesscontrol/AclPerformanceIT.java:566` | 1) Rodar o bloco 3× e registrar o **pior** p95. 2) Guard relativo pareado: `p95 ≤ budget` **E** `p95 ≤ 3× p50` (regressão de complexidade move p50, não só a cauda). 3) Rodada **intra-JVM contra um único banco** antes de declarar folga | **P2** (era P3) — o gatilho escrito na dívida era literal ("qualquer p95 > 250ms ⇒ dívida") e foi atingido |

## Débitos abertos na 2ª rodada de B7.3-UX-A (2026-09-27) — evidência e robustez

> Rodada de evidência, sem mudança de escopo funcional. A inspeção de 375×800 da captura-gate
> (`vp-375x800-acl-grant-everyone-warning.png`) é o que levantou `TD-ACL-B73-08`.
>
> ⚠️ **Colisão de IDs corrigida (review B7.3-UX-A rodada 2).** A primeira redação desta tabela reusou
> `TD-ACL-B73-02/03/04` (já ocupados por "toast sem host", "banner EVERYONE pós-DELETE — RESOLVIDO" e
> "ConfirmDialog bloqueia tabela — RESOLVIDO"), o que fazia `grep TD-ACL-B73-03` devolver um item RESOLVIDO e
> outro ABERTO sem relação. Os novos foram renomeados para a faixa livre: **`-08`** (inputs 36px), **`-09`**
> (segundo destino de anúncio na paginação), **`-10`** (`ConfirmDialog` sem `Teleport`). A linha duplicada do
> `TD-ACL-B73-01` (P3) foi removida — o item original permanece **P2** na linha 24.

| ID | Débito | Origem | Contexto | Critério de aceite | Prioridade |
|---|---|---|---|---|---|
| **TD-ACL-B73-08** | Os dois inputs do caminho primário do formulário de permissão estão em **`h-9` (36px)**, abaixo do mínimo de 44px: a busca de sujeito e o identificador do sujeito. A enumeração de P1-06 no parecer **não os lista** (lista os alvos de ação da linha, o radio de tipo de sujeito, as opções de nível, os resultados e a confirmação EVERYONE — todos já em `min-h-11`), mas a **intenção** do item — alvo ≥44px no caminho primário — cobre. Não corrigido nesta rodada: é escopo de outro item | B7.3-UX-A rodada 2, revisão visual da captura-gate (G-1) | `src/modules/acl/components/GrantFormModal.vue:354` (busca) e `:424` (identificador) | Ambos em `min-h-11` (44px) com a mesma exceção mobile que o resto do formulário; as asserções `min-h-11` do spec acompanham; medição no harness em 375×800 | **P2** — alvo pequeno, não inacessível: o elemento **é** alcançável, só é menor que o mínimo |
| **TD-ACL-B73-09** | Existe um **segundo destino de anúncio na página**, fora do diálogo de permissão: um `<p aria-live="polite">` de informação de paginação, de `BaseDataTable.vue:188` (repetido em `Pagination.vue:42` e `FilterTags.vue:90`). Não é do escopo do P1-07, cujo critério é do **diálogo**, e o diálogo tem exatamente 1 destino (`grant-modal-live`) — mas o componente compartilhado fala por conta própria enquanto um diálogo modal está aberto | Harness `b7-3-ux-a.mjs` check 7, 2ª rodada (o critério fraco da 1ª rodada contava `[aria-live]` global e não via nada) | `src/components/ui/BaseDataTable.vue:188`; `Pagination.vue:42`; `FilterTags.vue:90` | Decidir por componente: ou o destino é removido (a informação de página é muda, rarely urgente), ou passa a `aria-live="off"`+`role="note"`, ou o P1-07 ganha uma exceção declarada no parecer. **Requer decisão de parecer**, não é correção local | **P2** — pré-existente, compartilhado por todo o Drive |
| **TD-ACL-B73-10** | `ConfirmDialog.vue` **não usa `Teleport`**, ao contrário de `Modal.vue`. Hoje isso é o que mantém o painel de permissões inteiro: o `keydown` do diálogo de confirmação não alcança o container `acl-body`, e é por isso que `Esc` no diálogo de confirmação não fecha o painel. A proteção é **acidental e posicional**, não declarativa — mover o diálogo para dentro de `acl-body` (refactor aparentemente inofensivo) faria um `Esc` fechar duas camadas | B7.3-UX-A rodada 2, item A-3 (caso novo no `AclPanelLayering.spec.ts` fixa o comportamento atual) | `src/components/ui/ConfirmDialog.vue:47` vs `src/components/ui/Modal.vue:51` | Uniformizar o portal de todos os diálogos, com `Teleport to="body"` e a asserção de camada em `AclPanelLayering.spec.ts` passando **antes e depois** | **P2** — risco de regressão latente, sem defeito observável hoje |


> **Coordenada corrigida (review B7.3-UX-B, 2026-09-27).** O 2º destino de anúncio é o
> `<p aria-live="polite">{{ pageInfo }}</p>` do `BaseDataTable.vue`, hoje na **linha 188** (não 102, que era a
> coordenada de quando o item foi aberto). `Pagination.vue:42` e `FilterTags.vue:90` seguem corretos.
> O item **não** foi corrigido — a decisão (remover o destino, `aria-live="off"`+`role="note"`, ou exceção
> declarada no parecer) é do `ux-designer`, não do orchestrator.
