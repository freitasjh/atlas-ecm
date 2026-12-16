# PRD — Retenção, legal hold, purge auditado e LGPD (C-11)

> **prd-id**: `prd-retencao-lgpd` (casa com `.spec/prd/prd-retencao-lgpd/`)
> **Dono da aprovação**: owner do produto (humano) — portão humano **deste** PRD; **não** herda o veredito do programa
> **Status**: P0 Discovery — §16 **carimbado APROVADO em 2026-12-15** (gate humano cumprido); zero código, zero ADR nesta entrega (ADR pós-§16 em etapa própria)
> **Capacidade**: **C-11** 'Retenção e LGPD', esforço **L**, janela **2027-01-13 → 2027-01-25**, depende de **C-10 [D]** (`.spec/prd/atlas-ecm-beta/PRD.md:367`)
> **ADRs previstos (após o §16)**: **2** — (a) política de retenção/legal hold/purge; (b) LGPD: anonimização vs trilha, base legal, direito ao esquecimento (`.spec/prd/atlas-ecm-beta/PRD.md:475`, fila §12.2 item 7)
> **Mapa das 16 seções**: espelha o PRD aprovado do C-10 (`.spec/archive/20261215-prd-auditoria-append-only/PRD.md`) — §1–§10 no template canônico + §11–§16 — com o §16 carimbado pelo owner em 2026-12-15 (veredito e data na mesma linha)
> **Base de verificação**: contexto verificado medido em **2026-12-15** (fatos observáveis com `arquivo:linha`); `brain_search` indisponível neste ambiente — limitação declarada, suprida por fontes observáveis no repositório
> **Decisões neste ciclo**: owner aprovou o PRD em **2026-12-15** com os defaults registrados como **AFIRMADAS** no §9/§16 (Q-01 por tipo documental com fallback global; Q-02 tombstone de `app_user` com trilha não mutada e qualificação jurídica pendente DPO; Q-03 binários dentro, binário-primeiro; Q-04 purge sob política sim, restore/RF32 não; Q-05 só API/job; Q-06 `@Scheduled` sem Quartz); PRE-01/PRE-04/PRE-05 fechadas pela decisão (§5); PRE-02/PRE-03/PRE-06 seguem inferidas, desenho a provar no spike/ADR

## 1. Cabeçalho

- Status: P0 Discovery — **aprovado no gate §16 em 2026-12-15**; zero código e zero ADR nesta entrega (ADR pós-§16 é etapa seguinte)
- Decisor: owner do produto (humano)
- Aprovador: owner do produto (humano) — ver §16 (APROVADO, 2026-12-15)
- Data: 2026-12-15
- Release alvo: 2027-01-25 (fim da janela C-11 no roadmap do programa — `.spec/prd/atlas-ecm-beta/PRD.md:367`)
- Fontes: `.spec/prd/atlas-ecm-beta/PRD.md` (§8.1 `:341`, C-11 `:367`, critério de pronto `:411`, fila §12.2 `:475`); `.doc/especificacao-requisitos-ecm.md` (RF20 `:69`, RF30 `:86`, RF32 `:88`, RF-SEC-16 `:124`, decisões 9 `:277` e 13 `:281`); PRD arquivado do C-10 e seu spike S4/A2 (`.spec/archive/20261215-prd-auditoria-append-only/`); código medido em 2026-12-15

> ❓ Validação: decisor, aprovador, data e fontes identificados? (sim — owner do produto; fontes acima; aprovação registrada no §16 em 2026-12-15)

## 2. Contexto e objetivo

**Problema (observado — código medido em 2026-12-15).** `retention_until` existe e é plano: `acl_audit_*` com CHECK igual a `occurred_at` + 7 anos e índices (`AclAuditRetentionIT` verde) e `audit_event` do C-10 com o mesmo padrão — mas **nenhum job lê** `retention_until`: não há tabela de política, `legal_hold`, job de expurgo nem anonimização (grep purge em 2026-12-15 só encontra `purgeFolderGrants`/`OrphanGrantCleaner`/`purgeExpired` de snapshots, nenhum de retenção). O risco é dos dois lados: reter para sempre (passivo legal) e purgar prova por acidente (`.doc/especificacao-requisitos-ecm.md:86` RF30, Should — 'purge acidental destrói prova').

**Fronteira transacional (afirmado — programa §8.1 `:341`).** Purge/anonimização em lote sobre linhas auditadas, protegida por `AclAuditRetentionIT` + `RetentionPurgeJobIT`. O C-11 **consome** a tabela `audit_event` congelada do C-10 sem redecidi-la (só a emenda A2 documentada do spike S4/A2). Fronteira vendável da onda 2: 'retenção e legal hold aplicáveis **por tipo**'.

- Métrica de sucesso: purge somente de linhas vencidas e sem hold (`RetentionPolicyIT`/`LegalHoldIT`), anonimização preservando a trilha (`LgpdErasureIT`), job idempotente (`RetentionPurgeJobIT`) e `AclAuditRetentionIT` verde (critério de pronto `.spec/prd/atlas-ecm-beta/PRD.md:411`)
- Sinal de rollback: qualquer um se observa em teste — (i) `RetentionPolicyIT`/`LegalHoldIT` mostram linha não vencida ou sob hold apagada; (ii) `LgpdErasureIT` mostra trilha degradada ou menor após anonimizar; (iii) `RetentionPurgeJobIT` não idempotente (reexecução muda o estado); (iv) `AclAuditRetentionIT` vermelho após a mudança

> ❓ Validação: métrica de sucesso e sinal de rollback observáveis? (sim — purge só de vencidos sem hold, anonimização preservando a trilha, idempotência e `AclAuditRetentionIT` verde, medidos pelos ITs do §5/§6)

## 3. Não-goals e fora de escopo

- **Redesenhar `audit_event`**: fora — a tabela está congelada no C-10 e o C-11 só a consome (emenda A2 do spike S4/A2 documentada, sem redecisão); `acl_audit_*` congelada idem
- **Restore/purge de lixeira do usuário além do que a política exigir**: fora nesta onda — RF20 (`.doc/especificacao-requisitos-ecm.md:69`) segue sem endpoints/UI de restore e RF32 completo (`:88`, Must) decidido fora no §16 (Q-04, 2026-12-15); o purge da lixeira entra **somente** como efeito da política vencida
- **Quartz**: fora por decisão do owner no §16 (Q-06, 2026-12-15) — o padrão é `@Scheduled` single-instance (`OutboxRelayScheduler` com `fixedDelay`) e Quartz segue desligado (0 deps); o desenho de idempotência é PRE-02, a provar no spike/ADR (a)
- **UI além do mínimo**: decidido no §16 (Q-05, 2026-12-15) — operação só por job/API mínima nesta onda; painel de retenção é fast-follow
- **Apagar o ator da trilha**: fora — a anonimização preserva os eventos (a prova); o que some é o dado pessoal identificável (Q-02 delimita exatamente o quê)
- **Mudar datas, esforços ou ordem de ondas do roadmap**: janela C-11 2027-01-13→2027-01-25 intocada (`:367`)

## 4. Evidência e oportunidade-alvo

Oportunidade-alvo: o administrador de conformidade define quanto tempo cada tipo documental vive, suspende o expurgo sob litígio (legal hold) e atende ao direito ao esquecimento **sem destruir a prova** — purge/anonimização em lote sobre linhas auditadas, protegida por `AclAuditRetentionIT` + `RetentionPurgeJobIT` (programa `:341`).

| Oportunidade | Fonte | Data | Sinal observado |
|---|---|---|---|
| `retention_until` é plano: ninguém o lê | `.spec/prd/atlas-ecm-beta/PRD.md:411` + código (grep purge, 2026-12-15) | 2026-12-15 | Nenhum job de retenção, tabela de política, `legal_hold` ou anonimização no código |
| Purge acidental destrói prova (risco nomeado) | `.doc/especificacao-requisitos-ecm.md:86` (RF30, Should) | 2026-12-15 | Retenção/legal hold/LGPD são requisito formal sem implementação |
| Purge exige confirmação dupla + auditoria (P0) | `.doc/especificacao-requisitos-ecm.md:124` (RF-SEC-16) | 2026-12-15 | Sem mecanismo de dupla confirmação nem trilha de lote hoje |
| Trilha do C-10 congelada e consumível | `.spec/prd/atlas-ecm-beta/PRD.md:367` (C-11 depende de C-10, dura) + arquivo do C-10 | 2026-12-15 | C-10 mergeado; `audit_event` com CHECK de retenção e índice prontos para consumo |
| Erasure por soft-delete mantém referência viva | ADENDO-03 (C-03): `loadIncludingDeletedTarget` | 2026-12-15 | Documento só soft-deletado continua referenciável; o purge precisa endereçar |
| Purge da trilha exige janela auditada em 2 passos | Spike C-10 S4/A2 arquivado no RESEARCH do C-10 | 2026-12-15 | GRANT temporário OU função `SECURITY DEFINER` guardada + `DISABLE TRIGGER`, com reversão ao fim |

Fatos observáveis complementares (medidos em 2026-12-15): `documents` tem `deleted_at` (soft-delete) sem endpoints/UI de restore/purge e `folders` **não** têm soft-delete (`.doc/especificacao-requisitos-ecm.md:69` RF20); a lixeira tem política com default de 30 dias na decisão 13 (`:281`); identidade: `app_user` (email UNIQUE lower, username, name) é o dado pessoal central, e `audit_event` guarda actor ids (UUIDs) — anonimizar o ator na trilha vs preservar a prova é o cerne do ADR (b); no on-prem atual (`POSTGRES_USER=atlas` superuser) a proteção é trigger-only até a separação de roles (spike S4/A2).

## 5. Premissas e testes

| ID | Premissa | Categoria | Teste | Critério de parada | Responsável | Status | Como medir |
|---|---|---|---|---|---|---|---|
| PRE-01 | A granularidade da política é por tipo documental (document_type), com default global apenas como fallback | negócio | Decisão do owner no §16 (Q-01) + `RetentionPolicyIT` com dois tipos de prazos distintos | Owner escolhe tenant/global → ADR (a) muda a chave da política; sem decisão, política não entra nesta onda | owner (humano) | fechada pela decisão do owner (Q-01, 2026-12-15) — afirmada no §16 (por tipo, fallback global) | `RetentionPolicyIT`: tipo vencido é purgável, tipo não vencido é bloqueado, na mesma execução |
| PRE-02 | `@Scheduled` single-instance basta (padrão `OutboxRelayScheduler`); Quartz não entra | técnica | RESEARCH compara `@Scheduled` × Quartz; spike de idempotência em `RetentionPurgeJobIT` | Concorrência/cluster real exigir lock distribuído → ADR (a) adota Quartz ou lock dedicado | engineer (RESEARCH) | aberta — inferida; Q-06 decidida pelo owner (`@Scheduled` sem Quartz, 2026-12-15), desenho a provar no spike/ADR | `RetentionPurgeJobIT`: duas execuções seguidas terminam no mesmo estado, sem apagar além do lote |
| PRE-03 | A janela auditada em 2 passos do spike A2 (GRANT temporário ou `SECURITY DEFINER` com `search_path` fixo + `DISABLE TRIGGER`, revertendo ao fim) executa o purge sem redecidir a imutabilidade do C-10 | técnica | Spike em IT com o papel `audit_event_writer` como sujeito de prova | `SECURITY DEFINER` barrada pelo trigger (P0001) sem `DISABLE`, ou reversão falhar → ADR (a) muda mecanismo ou separação de roles | engineer (RESEARCH) | aberta — inferida — desenho a provar no spike/ADR (janela provada só no spike descartável C-10 S4/A2) | `RetentionPurgeJobIT`: `DELETE` fora da janela falha (trigger RAISE + REVOKE 42501); dentro dela, só o lote autorizado apaga |
| PRE-04 | A base legal da anonimização é o direito ao esquecimento do titular, atendido por pseudonimização do ator com preservação integral dos eventos | negócio | Decisão do owner no §16 (Q-02) sobre o que anonimizar e a base legal | Owner exige apagamento físico do ator ou outra base → ADR (b) muda; sem decisão, anonimização não entra nesta onda | owner (humano) | fechada pela decisão do owner (Q-02, 2026-12-15) — conteúdo afirmado no §16; qualificação jurídica pendente DPO (não bloqueia a engenharia) | `LgpdErasureIT`: após anonimizar, a contagem de eventos do titular é idêntica e nenhum email/nome permanece |
| PRE-05 | A ordem do purge é: linhas de auditoria vencidas e documentos/lixeira vencidos sob a política; binários no FS só entram se o §16 confirmar (Q-03) | técnica | Decisão do owner no §16 (Q-03) + asserções por categoria em `RetentionPolicyIT` | Binários fora da onda → ficam no `CleanupJob` do MVP (decisão 9, `:277`); sem decisão, purge físico de binário não entra | owner (humano) | fechada pela decisão do owner (Q-03, 2026-12-15) — afirmada no §16 (binários entram, ordem binário-primeiro) | `RetentionPolicyIT`/`RetentionPurgeJobIT` afirmam, por categoria, o conjunto apagado e o preservado |
| PRE-06 | A confirmação dupla do RF-SEC-16 são duas confirmações independentes (quem solicita + quem aprova o lote), ambas auditadas antes da execução | negócio | Fluxo exercitado em `LegalHoldIT`/`LgpdErasureIT` com e sem a segunda confirmação | Owner aceita confirmação única auditada → RF-03 muda no ADR (a); divergência registrada como desvio | owner (humano) | aberta — inferida — desenho a provar no spike/ADR (a) (forma exata da confirmação dupla RF-SEC-16) | Purge sem a 2ª confirmação é recusado em IT; com as duas, executa e grava o evento do lote |

> Origem: PRE-01/PRE-04/PRE-05 são **fechadas pela decisão do owner** no §16 (2026-12-15) e viraram afirmação do owner; PRE-02/PRE-03/PRE-06 seguem **inferidas**, desenho a provar no spike/ADR (§8/§14). Nenhuma premissa entra neste PRD como fato afirmado sem a decisão registrada ou o teste da coluna 4.

> ❓ Validação: toda premissa tem categoria, teste, critério de parada e como medir? (sim — PRE-01..PRE-06 com a coluna 'como medir' preenchida pelos ITs nomeados)

## 6. Requisitos

| ID | História | Critério observável | Prioridade | Motivo | Origem | Risco |
|---|---|---|---|---|---|---|
| RF-01 | Como admin de conformidade, defino o prazo de retenção por tipo documental e o sistema bloqueia o purge antes do vencimento | `RetentionPolicyIT`: tipo A vencido entra no lote; tipo B não vencido é bloqueado na mesma execução | alta | retenção por tipo é o critério de pronto do C-11 | afirmado existência (programa `:411`); granularidade inferida (PRE-01/Q-01) | política errada apaga prova cedo demais |
| RF-02 | Como sistema, um documento ou linha sob legal hold ativo nunca entra no lote, mesmo vencido | `LegalHoldIT`: item vencido com hold é preservado; ao liberar o hold, o purge volta a alcançá-lo | alta | hold é a suspensão legal do expurgo (RF30) | afirmado RF30 (`especificacao:86`); programa `:411` | hold esquecido retém dado além do prazo (LGPD) |
| RF-03 | Como operador, só executo purge em lote com confirmação dupla auditada (RF-SEC-16) | Purge sem a 2ª confirmação é recusado; com as duas, executa e grava o evento de lote (quem/quando/quantos) | alta | RF-SEC-16 é P0 (`especificacao:124`) | afirmado RF-SEC-16; forma da dupla confirmação inferida (PRE-06) | clique errado destrói prova em massa |
| RF-04 | Como sistema, o job de purge é idempotente e retomável após falha parcial | `RetentionPurgeJobIT`: reexecução após falha parcial converge ao mesmo estado, sem apagar além do lote | alta | lote sobre linhas auditadas roda desatendido (§8.1) | afirmado programa `:341`/`:411`; mecanismo inferido (PRE-02) | reexecução apaga duas vezes ou pula itens |
| RF-05 | Como titular, exerço o direito ao esquecimento sem destruir a trilha | `LgpdErasureIT`: após anonimizar, eventos permanecem, contagem idêntica, sem email/nome do titular | alta | anonimização preserva a trilha (programa `:411`) | afirmado programa `:411` + RF30; conteúdo exato inferido (PRE-04/Q-02) | anonimizar demais apaga prova; de menos mantém PII |
| RF-06 | Como sistema, `AclAuditRetentionIT` segue verde e a trilha ACL/C-10 não regride | Gate da suíte `mvn clean install` com `AclAuditRetentionIT`, `EveryoneAuditRollbackIT` e `AclAuditTransactionIT` verdes | alta | não regredir C-10 nem a ACL congelada | observado (programa `:411`) | quebra silenciosa da prova existente |
| RF-07 | Como sistema, documento expurgado fisicamente não resolve mais como vivo via lixeira | IT: após o purge, referência pela lixeira (`loadIncludingDeletedTarget`) não devolve documento vivo | alta | conflito ADENDO-03 (C-03): soft-delete mantém referência | observado ADENDO-03; tratamento inferido (Q-03/Q-04) | erasure fantasma mantém dado alcançável |
| RF-08 | Como auditor, toda execução de purge/anonimização deixa trilha própria (solicitante, aprovador, executor, lote, contagem) | IT afirma evento de lote por execução, inclusive nas recusas (sem 2ª confirmação, item sob hold) | alta | RF-SEC-16 exige auditoria do purge | afirmado RF-SEC-16 (`especificacao:124`) | lote invisível é indistinguível de apagamento acidental |
| RF-09 | Como sistema, o purge roda pelo papel dedicado (writer), sujeito de prova em IT; on-prem superuser segue trigger-only até a separação de roles | IT com papel `audit_event_writer`: fora da janela o `DELETE` é negado no banco | media | spike S4/A2: `DISABLE` sozinho não basta com `REVOKE` vigente | observado spike C-10 S4/A2 | janela aberta sem reversão vira bypass permanente |

Decisões de produto que não viram requisito (Q-01..Q-06 **AFIRMADAS pelo owner** no §16, 2026-12-15; a forma exata de PRE-02/PRE-03/PRE-06 segue inferida até o spike/ADR): granularidade por tipo documental (Q-01); binários dentro, ordem binário-primeiro (Q-03); purge sob política sim, restore/RF32 completo não (Q-04); só API/job, painel fast-follow (Q-05); `@Scheduled` sem Quartz (Q-06).

> ❓ Validação: todo requisito RF-nn tem critério observável e origem marcada? (sim — RF-01..RF-09 com origem afirmado/observado/inferido declarada na tabela)

## 7. UX/design

- **Sem tela nova nesta onda** (decidido no §16, Q-05, 2026-12-15): a operação é só job + API mínima de política/hold/anonimização; o painel de retenção é fast-follow (fora, §3) e a forma exata de qualquer tela futura é do ADR
- Estados obrigatórios na operação: lote vazio (nada vencido) auditado, item sob hold preservado com motivo, confirmação dupla pendente recusando a execução, 403 sem permissão, 404 anti-oracle para recurso de outro tenant (§13)
- Toda confirmação humana (RF-SEC-16) é explícita e registrada **antes** do lote — nunca um clique único irreversível sem trilha

> ❓ Validação: operação sem tela nova confirmada e estados obrigatórios nomeados? (sim — job/API mínima inferida; lote vazio, hold, dupla confirmação pendente, 403, 404 anti-oracle)

## 8. Dependências, desvios e ADRs

Dependências: **C-11 → C-10 é dependência dura [D]** (programa `:367`) — o C-11 consome `audit_event` e `acl_audit_*` congelados, sem redecidi-los; fronteira §8.1 (`:341`): purge/anonimização em lote sobre linhas auditadas. Gate de execução: `mvn clean install` (Docker/Testcontainers PostgreSQL 16 + JDK 21); ITs novos em `backend/bootstrap/src/test/java/**/it/retention/` (programa `:411`: `RetentionPolicyIT`, `LegalHoldIT`, `LgpdErasureIT`, `RetentionPurgeJobIT`). Entrada técnica consumida: spike C-10 S4/A2 (janela auditada em 2 passos).

ADRs relacionados: nenhum criado nesta entrega (nascem pós-§16, em etapa própria — vedado criar ADR antes do gate). Previstos **2** após a aprovação (carimbada em 2026-12-15) — (a) política de retenção/legal hold/purge; (b) LGPD: anonimização vs trilha, base legal, direito ao esquecimento. Fila do programa §12.2 `:475` (item 7). `RESEARCH.md` já entregue ao lado (parecer do engineer, APTO com spike S1–S3 obrigatório antes do ADR); nenhum ADR nasce antes do spike.

### Desvios

Nenhum desvio.

## 9. Perguntas abertas

| ID | Pergunta | Dono | Prazo | Resposta | Data |
|---|---|---|---|---|---|
| Q-01 | Granularidade da política de retenção — por tipo documental, por tenant ou global? | owner (humano) | 2027-01-13 | DECIDIDA — política POR TIPO documental (fallback global) — AFIRMADA pelo owner no §16 | 2026-12-15 |
| Q-02 | Anonimização apaga o quê exatamente (`app_user`? ator nos `audit_events`? `details`?) e sob qual base legal? | owner (humano) | 2027-01-13 | DECIDIDA — tombstone de `app_user` (email irreversível, username NULL, name tombstone, password_hash NULL, status ERASED via migration nova); `audit_event`/`acl_audit` NÃO mutadas; `client_ip` anonimizado via função guardada na janela (decisão de desenho, DPO pode rever); qualificação jurídica (art. 16, I vs art. 18, VI) = pendência DPO no §16, não bloqueia a engenharia — AFIRMADA pelo owner | 2026-12-15 |
| Q-03 | Purge físico de binários entra nesta onda ou fica no `CleanupJob` do MVP? | owner (humano) | 2027-01-13 | DECIDIDA — binários entram nesta onda, ordem binário-primeiro — AFIRMADA pelo owner no §16 | 2026-12-15 |
| Q-04 | Lixeira: o purge sob política entra nesta onda (restore manual fora) ou RF20/RF32 completo entra? | owner (humano) | 2027-01-13 | DECIDIDA — purge sob política SIM; restore/RF32 completo NÃO (fast-follow) — AFIRMADA pelo owner no §16 | 2026-12-15 |
| Q-05 | Painel de retenção (UI) nesta onda ou operação só por API/job? | owner (humano) | 2027-01-13 | DECIDIDA — só API/job nesta onda; painel fast-follow — AFIRMADA pelo owner no §16 | 2026-12-15 |
| Q-06 | `@Scheduled` single-instance basta ou Quartz entra? | engineer (RESEARCH) | 2027-01-13 | DECIDIDA — `@Scheduled` single-instance, sem Quartz — AFIRMADA pelo owner no §16; desenho a provar no spike/ADR (PRE-02) | 2026-12-15 |

> ❓ Validação: toda pergunta tem dono, prazo e resposta ou está explicitamente em aberto? (sim — Q-01..Q-06 decididas pelo owner em 2026-12-15 e registradas como AFIRMADAS no §16, com dono e prazo na janela C-11; nenhuma resposta veio de inferência)

## 10. Aprovação

- Aprovado por: owner do produto (humano) — Dado este PRD submetido ao gate humano §16, Quando o owner decidiu em 2026-12-15, Então o carimbo APROVADO foi registrado no §16
- Data: 2026-12-15 — Dado este draft de P0 Discovery de 2026-12-15, Quando o owner carimbou o §16, Então a data de aprovação é 2026-12-15

Reservas: Q-01..Q-06 decididas e AFIRMADAS pelo owner (§9/§16); PRE-01/PRE-04/PRE-05 fechadas pela decisão (§5); PRE-02/PRE-03/PRE-06 seguem como desenho a provar no spike/ADR. Qualificação jurídica da anonimização (art. 16, I vs art. 18, VI) pendente DPO — não bloqueia a engenharia (§16/§14).

**Estado**: **aprovado** — §16 carimbado em 2026-12-15. Este §10 é a âncora executável do validador `check-prd`; o gate humano canônico é o **§16** abaixo. ADR/ADR-INDEX nascem pós-§16 em entrega própria (ver §12) — nenhum criado aqui.

## 11. Histórias de usuário

- Dado um documento vencido pela política do seu tipo e sem legal hold, Quando o job de purge executa, Então somente ele entra no lote e o expurgo é auditado.
- Dado um documento vencido com legal hold ativo, Quando o job executa, Então o documento é preservado e o bloqueio fica registrado com o motivo.
- Dado um titular que exerceu o direito ao esquecimento, Quando a anonimização executa, Então email/nome/pseudoidentificadores somem, mas os eventos da trilha permanecem consultáveis sem regressão da contagem.
- Dado um lote de purge reexecutado após falha parcial, Quando o job roda de novo, Então o estado final é o mesmo (idempotente), sem apagar além do lote.
- Dado um operador sem a segunda confirmação, Quando ele dispara o purge, Então a execução é recusada e a tentativa é auditada (RF-SEC-16).
- Dado um documento expurgado fisicamente, Quando código o referencia pela lixeira, Então ele não resolve mais como vivo — o conflito do ADENDO-03 fica endereçado.
- Dado um admin de outro tenant, Quando ele tenta agir sobre a política alheia, Então ele recebe 404 anti-oracle.

## 12. Dependências (detalhe)

- **C-11 → C-10 é dependência dura** `[D]` (programa `:367`): retenção/LGPD escreve sobre a trilha que o C-10 criou — sem C-10, o C-11 não começa; o C-10 já está mergeado e a tabela `audit_event` está congelada (só a emenda A2 do spike S4/A2 foi documentada).
- **Spike C-10 S4/A2 consumido, não redecidido**: purge da trilha exige janela auditada em 2 passos — GRANT temporário OU função `SECURITY DEFINER` guardada (`search_path` fixo) + `DISABLE TRIGGER`, com re-REVOKE/`ENABLE` ao fim; `DISABLE` sozinho não basta com `REVOKE` vigente e `SECURITY DEFINER` sem `DISABLE` é barrada pelo trigger (P0001). Em Testcontainers o REVOKE dinâmico via `current_user` resolve para superuser (no-op); o papel `audit_event_writer` é o sujeito de prova em IT; no on-prem atual (`POSTGRES_USER=atlas` superuser) vale trigger-only até a separação de roles.
- **Estado do programa**: `workflow-state.json` com `current_feature=c-11-retencao-lgpd` em Discovery (verificado por grep em 2026-12-15) — este PRD é o artefato dessa fase; nada de código, ADR ou edição de estado nasce aqui.
- **Order de purge sobre a lixeira**: `documents.deleted_at` existe sem endpoints de restore/purge e `folders` não tem soft-delete (RF20, `:69`) — decidido no §16 (Q-04, 2026-12-15): purge sob política sim; restore/RF32 completo não.
- **Rito**: §16 carimbado pelo owner em 2026-12-15 — `ADRs/**` e `ADR-INDEX` nascem pós-§16 em etapa própria (fora desta entrega); `RESEARCH.md` (parecer do engineer) já entregue ao lado. Este PRD para aqui (P0 Discovery aprovada), sem código.

## 13. Segurança

- **Confirmação dupla + auditoria do purge (RF-SEC-16, P0)**: duas confirmações independentes registradas antes do lote (PRE-06); tentativas sem a segunda confirmação são recusadas **e** auditadas (RF-03/RF-08).
- **Janela auditada em 2 passos (spike S4/A2)**: GRANT temporário OU `SECURITY DEFINER` com `search_path` fixo + `DISABLE TRIGGER`, sempre com re-REVOKE/`ENABLE` ao fim; fora da janela, trigger RAISE + REVOKE 42501 negam a mutação (`audit_event_writer` como sujeito de prova em IT, RF-09).
- **Anonimização sem PII residual**: o payload de `details` segue anti-PII como no C-10; anonimizar preserva os eventos e remove só o dado pessoal identificável (PRE-04/Q-02, fechada no §16) — pseudonimizar o ator nunca é apagar a prova; `client_ip` é anonimizado via função guardada na janela (decisão de desenho Q-02; DPO pode rever).
- **Corte por tenant**: política, holds e lotes filtram por `company_id`; recurso de outro tenant → 404 anti-oracle (§7/§11).
- **Imutabilidade preservada fora da janela**: o C-11 não enfraquece trigger/REVOKE do C-10 — a janela é exceção auditada, reversível e provada por IT (PRE-03).

## 14. Perguntas abertas e ledger (detalhe)

**Ledger de origem** (Etapa 0 da skill): **afirmado** = programa (`.spec/prd/atlas-ecm-beta/PRD.md:341/:367/:411/:475`) e especificação (RF20/RF30/RF32/RF-SEC-16/decisões 9 e 13); **observado** = fatos de código/docs medidos em 2026-12-15 com `arquivo:linha` (§4) + spike C-10 S4/A2 arquivado + conflito ADENDO-03 (C-03); **inferido** = PRE-02/PRE-03/PRE-06 (§5) e a granularidade/conteúdo dos RFs onde a coluna Origem declara. `brain_search` indisponível neste ambiente — declarado no cabeçalho, suprido por fatos observáveis. Q-01..Q-06 foram decididas pelo owner em 2026-12-15 e registradas como AFIRMADAS (§9/§16) — nenhuma decisão veio de inferência do PM; PRE-01/PRE-04/PRE-05 fechadas pela decisão (§5).

**Decisões do §16 (owner, 2026-12-15)** (bloqueavam o carimbo; registradas como AFIRMADAS no §16): Q-01 (política por tipo documental, fallback global), Q-02 (tombstone de `app_user` com trilha não mutada; `client_ip` via função guardada; qualificação jurídica art. 16, I vs art. 18, VI = pendência DPO, não bloqueia a engenharia) e Q-03 (binários entram, ordem binário-primeiro) fecharam PRE-01/PRE-04/PRE-05; Q-04 (purge sob política sim, restore/RF32 completo não) e Q-05 (só API/job) delimitaram o escopo; Q-06 adotou `@Scheduled` single-instance sem Quartz. PRE-02/PRE-03/PRE-06 seguem como desenho a provar no spike/ADR (S1–S3); ainda NÃO provado: função via Flyway no caminho real (Testcontainers), lote com FK RESTRICT `acl_audit_event`→`operation` e idempotência de `ContentStorage.delete`.

**Riscos registrados** (do contexto verificado, viram consequência dos RFs): purge acidental destrói prova (RF30, `:86` — mitigado por RF-01/RF-03); janela do spike A2 mal revertida vira bypass (RF-09/PRE-03); anonimização divergente entre `app_user` e ator na trilha (PRE-04/Q-02); referência viva via lixeira após erasure (ADENDO-03, RF-07); `DISABLE`/`SECURITY DEFINER` × trigger em Testcontainers (PRE-03).

**Gates G1..G7 (`product-discovery-prd`) — declaração honesta**: G1/G2/G3/G4/G5 fecham por construção neste draft (RFs com origem marcada §6; evidência com fonte+data §4; premissas com categoria/teste/parada §5; métricas mensuráveis §2/§5 pelo critério `:411`; fora de escopo nomeado §3). **G6** fecha aqui só como 'nenhum desvio' (§8) — desvios futuros exigem aprovação+guarda registrados. **G7** (artefato existente consistente verificado, não reescrito): não se aplica — não havia PRD anterior do C-11 neste path (verificado por leitura do diretório vazio em 2026-12-15). O veredito semântico final dos gates é do revisor/humano; os validadores conferem só forma. **Estado mecânico (pós-carimbo 2026-12-15)**: `check-prd` 27/27 PASS e `runPrdChecks` PRD-01 PASS (§16 com veredito e data na mesma linha) — saídas literais em `check-prd-output.txt` ao lado deste PRD.

## 15. PICCO (prompt da demanda)

<task>Escrever o PRD do prd-retencao-lgpd (C-11: retenção por tipo, legal hold, purge auditado, LGPD/anonimização) e parar no gate humano §16 — ZERO código, sem ADR, sem editar workflow-state, sem commit.</task>
<context>Programa .spec/prd/atlas-ecm-beta/PRD.md:367 C-11 Retenção e LGPD (L, 2027-01-13→2027-01-25, depende C-10 dura), :411 critério de pronto (novos RetentionPolicyIT, LegalHoldIT, LgpdErasureIT, RetentionPurgeJobIT; AclAuditRetentionIT verde), :341 §8.1 (purge/anonimização em lote sobre linhas auditadas), :475 fila §12.2 item 7 com 2 ADRs prováveis (a política de retenção/legal hold/purge; b LGPD anonimização vs trilha, base legal, direito ao esquecimento). Especificação .doc/especificacao-requisitos-ecm.md:86 RF30, :124 RF-SEC-16 (purge com confirmação dupla + auditoria, P0), :69 RF20 (lixeira sem endpoints/UI; folders sem soft-delete), :88 RF32, :277 decisão 9 (CleanupJob manual MVP vs @Scheduled Beta+1), :281 decisão 13 (lixeira default 30 dias). Código medido em 2026-12-15: retention_until plano em acl_audit_* e audit_event sem nenhum job que o leia; sem tabela de política, legal_hold, expurgo ou anonimização. Spike C-10 S4/A2 arquivado: janela auditada em 2 passos (GRANT temporário ou SECURITY DEFINER guardada + DISABLE TRIGGER, com reversão). Conflito ADENDO-03 (C-03): erasure por soft-delete mantém referência via loadIncludingDeletedTarget. workflow-state: current_feature=c-11-retencao-lgpd Discovery (sem editar). Fronteira vendável onda 2: retenção e legal hold aplicáveis por tipo. Intenção: PRD aprovável no gate §16, só em .spec/prd/prd-retencao-lgpd/, decisões inferidas até o owner confirmar.</context>

## 16. Aprovação [obrigatória] — GATE HUMANO

- **Veredito**: APROVADO — 2026-12-15
- **Aprovador**: owner do produto
- **Data**: 2026-12-15
- **Portão**: P0→P1 do PRD de domínio cumprido neste carimbo (portão próprio, não herdado do roadmap de programa); ADR nasce pós-§16, em entrega própria — nenhum ADR criado aqui

**Decisões registradas como AFIRMADAS pelo owner (2026-12-15)** — defaults aprovados:
- Q-01 — política POR TIPO documental (fallback global).
- Q-02 — anonimização = tombstone de `app_user` (email irreversível, username NULL, name tombstone, password_hash NULL, status ERASED via migration nova); `audit_event`/`acl_audit` NÃO mutadas. **Qualificação jurídica (base legal art. 16, I vs art. 18, VI) registrada como pendência DPO — não bloqueia a engenharia.** `client_ip`: anonimizar via função guardada na janela (decisão de desenho; DPO pode rever).
- Q-03 — binários entram nesta onda (ordem binário-primeiro).
- Q-04 — purge sob política SIM; restore/RF32 completo NÃO.
- Q-05 — só API/job nesta onda (painel fast-follow).
- Q-06 — `@Scheduled` single-instance (sem Quartz).

- **Reservas**: PRE-01/PRE-04/PRE-05 fechadas pelas decisões acima (§5). PRE-02/PRE-03/PRE-06 seguem como desenho a provar no spike/ADR — o spike C-10 S4/A2 provou a janela em 2 passos em PG 16.9 descartável; ainda NÃO provado: função via Flyway no caminho real (Testcontainers), lote com FK RESTRICT `acl_audit_event`→`operation` e idempotência de `ContentStorage.delete`.

> ❓ Validação: o owner já aprovou antes de qualquer ADR? (sim — §16 carimbado APROVADO em 2026-12-15; nenhum ADR criado por esta entrega)

---

## 17. Arquivamento — SDD per ADR complete (C-11)

- **Data do arquivamento**: 2026-12-16.
- **Duração**: 2026-12-15 14:00 → 2026-12-16 ~12:00 (America/Sao_Paulo) ≈ 22h decorridas entre sessões.
- **Artefatos**: `.spec/archive/20261216-prd-retencao-lgpd/` — PRD, RESEARCH, SPIKE, `ADR-INDEX.md` e os dois `ADRs/**` (ADR, SPEC, TASKS, VERIFY). Nada ficou em `.spec/prd/`.
- **Arquivos alterados (grupos)**: 2 migrations (`V20261218001__create_retention_purge.sql` em `db/migration/audit`; `V20261218002__app_user_erased_status.sql` em `db/migration/identity` — 44ª, terminal `v20261218002` no smoke); módulos `audit`, `document`, `access-control`, `security`, `identity` (portas, serviços, controllers, DTOs, ITs); docs vivos `AGENTS.md` (parágrafos C-11 ADR-001/ADR-002 + contagem 44 migrations), `.agents/rules/security-standard.md` (D-16 — exceções nomeadas C-11), `docs/onprem.md` (§6 — passo DBA obrigatório pós-migration), `application.properties` (bloco `atlas.retention.*`) e `application-it.properties` (`atlas.retention.enabled=false`).
- **suiteFull** (`mvn clean install` em `backend/`, JDK 21 + Docker): **1028 / 0 / 0** (BUILD SUCCESS).
- **Gates**: `ADR-INDEX.md` 1:1 com o disco (2 linhas / 2 dirs); `ADR-001` e `ADR-002` com `status: accepted` e `VERIFY.md` **APPROVED**; `TASKS.md` sem checkboxes abertos; `check-prd` 27/27; `runPrdChecks` `ok:true` (PRD-01/ADR-01/ADR-02 PASS).
- **Delta Specs**: §14 de ambos os ADRs mesclados na implementação e conferidos no archive — nenhum delta pendente.

> Arquivado por `sdd-compiler` modo `archive` em 2026-12-16. Nenhum commit executado nesta etapa (fica a cargo do lead).
