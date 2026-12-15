# RESEARCH — prd-auditoria-append-only (C-10)

> Parecer tecnico anexo ao futuro PRD (harness-prd). **Aqui mora recomendacao, nao decisao**:
> a decisao congelada e do ADR, que so nasce apos a aprovacao humana no §16 do PRD.
> Este documento nao edita PRD/ADR/SPEC/TASKS, nao escreve codigo de producao e nao aprova nada.

**Etapa 0 (product-discovery-prd)**: `brain_search` indisponivel neste ambiente — limitacao
declarada; toda afirmacao abaixo e `afirmado` (owner, 2026-12-14), `observado` (codigo/docs
lidos nesta sessao, com arquivo:linha) ou `inferido` (marcado como tal).

**Fontes primarias**: `.spec/prd/atlas-ecm-beta/PRD.md` (§8.1:340, C-10:366, criterio:410,
§12.2 item 6:474, P0-B:534), `.doc/roadmap-produto.md` (§5 metricas:89-90, historia:433, tela:444),
`.doc/especificacao-requisitos-ecm.md` (RF29:85, RF-SEC-18:126, caso 10:259, decisao tabela:278),
`.agents/rules/security-standard.md` (§3.1.16:280-289, D-13:614, D-16:616), codigo atual (medido abaixo).

## 1. Estado atual medido no codigo (observado, 2026-12-14)

| # | Fato | Onde (arquivo:linha) | Confere? |
|---|---|---|---|
| F1 | Trilha persistida de ACL: 2 tabelas `acl_audit_operation`/`acl_audit_event`, CHECKs de acao/outcome/tipo, `retention_until = occurred_at + 7 years`, anti-PII no JSONB (`email/name/path/password/secret/token/payload` proibidos) | `backend/access-control/dbupdate/.../V20260924002__create_acl_audit.sql` (CHECK anti-PII ~l.108-112) | sim |
| F2 | Porta estreita `AclAuditService.record(operation, events)`; impl `@Transactional(REQUIRED)`, idempotencia por `(company_id,idempotency_key)`+fingerprint, `AuditUnavailableException`(503) fail-closed, loop `save()` por evento + `flush()` | `access-control/api/.../service/AclAuditService.java:12-15`; `access-control/impl/.../service/AclAuditServiceImpl.java:43-91` (loop :73-75, flush :79, 503 :219-235) | sim |
| F3 | `retention_until` derivado no dominio (`occurredAt+7y`), nao no caller | `access-control/api/.../domain/audit/AclAuditOperation.java:51-53` | sim |
| F4 | Rejeicao ACL grava em tx independente `REQUIRES_NEW` (audit-only, zero grant); negacao anti-oracle e fail-open quanto a propria auditoria, mutacao e fail-closed 503 | `access-control/impl/.../service/AclRejectionAuditRecorder.java:29-32`; `PermissionApplicationServiceImpl.java:537-543` | sim |
| F5 | Trilha de identity: `identity_global_block_audit` 1 linha/membership, `origin(RUNTIME|BACKFILL)`, `acted_by` NULL em backfill ('guessed actor would be fabricated provenance'); escrita na MESMA tx da cascata via `GlobalBlockCascader.cascade @Transactional(REQUIRED)` | `identity/dbupdate/.../V20261010002__identity_global_block_audit.sql`; `identity/impl/.../service/GlobalBlockCascader.java:48-67` | sim |
| F6 | **Zero** `REVOKE`/`GRANT` SQL de privilegio em migrations (12 hits de `revoke` sao literal `REVOKED`); **nenhum** trigger BEFORE UPDATE/DELETE de imutabilidade (`RAISE EXCEPTION` so em DO-blocks de convergencia) — append-only hoje e convencao | `grep -rn REVOKE backend --include=*.sql` = 0 statements; `V20260927001:108`, `V20261014004:56` (DO-blocks) | sim |
| F7 | Nao existe tabela `audit_event`, porta `AuditRecorder` nem modulo `audit` (`backend/` sem dir `audit/`); o unico `audit_event` no repo e o guard do C-09 proibindo-o no modulo document | `ls backend/`; `bootstrap/it/document/DocumentLockScopeTest.java:81,107-109` | sim |
| F8 | Outbox C-08: envelope `OutboundEvent(id,companyId,eventType,aggregateType,aggregateId,idempotencyKey,payloadJson,occurredAt)`; `OutboxWriter.publish` exige tx ativa, insere idempotente; relay entrega ao RabbitMQ (backoff/DLQ) e **nao grava trilha** | `platform/api/.../OutboundEvent.java:10-18`; `platform/impl/.../OutboxWriter.java:27-34`; `OutboxRelayService.java:60-82` | sim |
| F9 | Unico produtor outbox hoje: eventos de lock do C-09 (4 tipos, `aggregateType=DOCUMENT`); nenhum listener sincrono foi migrado p/ outbox no C-08 | `document/impl/.../events/DocumentLockEventPublisher.java:30-87`; AGENTS.md (C-08) | sim |
| F10 | Ator: `CompanyContext` ThreadLocal (companyId,userId,companyUserId,roles) populado por `CompanyContextFilter` e limpo no finally; porta `TenantResolver` em commons/api, adapter em commons/impl | `commons/impl/.../context/CompanyContext.java:8-25`; `commons/api/.../tenant/TenantResolver.java:6-19`; `commons/impl/.../filter/CompanyContextFilter.java:42-47` | sim |
| F11 | IP hoje: **divergente** — `AuthController` usa so `getRemoteAddr()` (:49,:76); `CompanyServiceImpl.resolveClientIp` (:401-412) e `RegistrationController` (:64-76) confiam em `X-Forwarded-For`/`X-Real-IP` sem allowlist de proxy (anti-padrao que D4 veda p/ auditoria) | ver coluna anterior | sim (diverge do briefing, ver DV-2) |
| F12 | Download sem auditoria persistida: `GET /internal/documents/{id}/content` responde 304 em If-None-Match antes de abrir conteudo; caminho 200 nao grava nada. `openContent` e `@Transactional(SUPPORTS, readOnly=true)`, publica `ContentDownloaded` **antes** de `storage.load` e o evento **nao tem companyId** | `document/web/internal/.../DocumentControllerV1.java:194-228`; `document/impl/.../DocumentVersionServiceImpl.java:364-387`; `document/api/.../events/ContentDownloaded.java:6` | sim |
| F13 | Superficie de escrita medida: **52** endpoints POST/PUT/PATCH/DELETE em **14** controllers (metadata 8; identity 14 = company-users 7 + users 4 + auth 3; organization 6; document 14 = folders 4 + doc 4 + lock 4 + versions 2; access-control 6; company 3; registration 1) | `grep -c` por controller (contagem reproduzivel na sessao) | sim, exato |
| F14 | `PermissionCatalog` hardcoded com **27** codigos (`catalog.put` x27); `AUDIT_READ` **nao existe** (0 hits) | `security/impl/.../permission/PermissionCatalog.java:88-135` | sim |
| F15 | Eventos de dominio in-process sao **incompletos** p/ auditoria: `company` e `registration` nao publicam nenhum; `DocumentServiceImpl.update/delete` nao publicam (so create:203,206 e status:382); `FolderServiceImpl.safePublish` **engole** excecao de publish (:704-710); login roda em tx `readOnly` (`AuthServiceImpl.java:81`) | greps da sessao | sim |
| F16 | Flyway: 41 migrations, 7 locations `db/migration/{company,identity,organization,metadata,document,access-control,platform}`; **sem usuario Flyway separado** — migracoes rodam com o mesmo `spring.datasource.username` da app (`atlas_ecm`, application.properties:10), logo owner da tabela == role da aplicacao hoje | `bootstrap/.../application.properties:2-3,10`; `find V*.sql | wc -l` = 41 | sim |
| F17 | Limpeza de IT: `DatabaseCleaner.reset` faz `TRUNCATE ... CASCADE` de todas as tabelas como superuser Testcontainers (`AbstractIT.java:47-49,77-79`) — TRUNCATE ignora trigger row-level e REVOKE UPDATE/DELETE nao o cobre | `bootstrap/it/DatabaseCleaner.java:21-35` | sim |
| F18 | Precedentes de prova ja verdes: 6 ITs ACL (`AclAuditIdempotency/Retention/Schema/TransactionIT`, `EveryoneAuditRollbackIT`, `RejectionAuditUnavailableIT`) + `OutboxRelayIT`/`OutboxRollbackIT` + `AclNPlusOneIT` (contagem de queries via Hibernate Statistics) | `bootstrap/it/accesscontrol/`, `bootstrap/it/platform/` | sim |

**Divergencias contra o briefing do lead (medidas, DFS = nao bloqueiam):**

- **DV-1** — '2293 testes' nao localizado em `workflow-state.json` (grep = 0). Aceito como **afirmado** pelo lead; nao re-medido (instrucao: nao reexecutar suite nesta fase). `current_feature=c-09-document-lock/Completed`, `next_phase=C-10...` conferem no arquivo.
- **DV-2** — IP nao e uniforme hoje (F11): dois sites confiam em XFF sem proxy confiavel. D4 (owner) corrige so a auditoria; os sites legados sao divida fora do C-10 (§7).
- **DV-3** — `safePublish` que engole falha (F15) e `update/delete` sem evento tornam a Alternativa B inviavel como fonte unica — o briefing nao registrava o swallow.
- **DV-4** — `DocumentLockScopeTest` **proibe** `audit_event` no modulo document: a SPEC do C-10 precisa listar a atualizacao desse guard (teste em bootstrap) senao o gate do C-09 quebra ao adicionar o recorder no document.
- **DV-5** — `NodePermissionServiceImpl` e stub vazio; o sweep de cobertura deve contar **endpoints HTTP**, nao services.

## 2. Alternativas p/ o mecanismo de gravacao (D2 do owner fixa A; comparamos p/ o ADR)

Decisoes do owner tratadas como **afirmadas** (2026-12-14): D1 tabela unica `audit_event`
con-vivendo com `acl_audit_*` congelada; **D2 recorder explicito na mesma tx, fail-closed**;
D3 trigger RAISE + REVOKE; D4 IP=remoteAddr (XFF so atras de proxy confiavel);
D5 escopo 52 escritas + download 200 (304 nao audita), login/negacoes fora (C-20),
`AUDIT_READ` entra no catalogo nesta onda, consulta por API (painel = fast-follow).
As alternativas abaixo sao comparadas para o ADR registrar o descarte fundamentado.

### Alternativa A — Recorder explicito sincrono na tx (padrao ACL) — RECOMENDADA

Chamada direta a porta `AuditRecorder` (novo modulo `audit/api`) dentro do `@Transactional(REQUIRED)`
de cada servico de escrita; falha de auditoria => `AuditUnavailable`(503) reprova a operacao,
mesmo desenho de `AclAuditServiceImpl:43-91` com idempotency_key+correlation_id.

- **Fontes**: https://www.postgresql.org/docs/current/sql-revoke.html (revogar UPDATE/DELETE e a
  camada de banco da garantia, §4); https://cheatsheetseries.owasp.org/cheatsheets/Logging_Cheat_Sheet.html
  (eventos de seguranca devem ser registrados de forma confiavel e protegidos contra adulteracao).
  Precedente interno provado: 6 ITs ACL (F18) incluindo rollback integral 503/zero-linha.
- **Viabilidade**: ALTA. Todos os servicos de escrita relevantes ja sao `@Transactional(REQUIRED)`
  (F15; excecao confirmada: `openContent` SUPPORTS/readOnly e `login` readOnly — ambos fora ou
  tratados a parte, §2.1). Custo: 1 INSERT+flush na mesma tx por operacao.
- **Risco**: MEDIO — acoplamento explicito em 52 endpoints (mitigado pelo sweep F13); recorder vira
  ponto unico de falha de disponibilidade (fail-closed e intencional p/ compliance, §8.1).
- **Custo**: M (porta + impl + migration + wiring em ~14 controllers/services + 3 ITs novos).
- **Reversibilidade**: ALTA — remover chamadas nao toca dados; tabela pode ser esvaziada pelo owner.
- **Fronteira §8.1**: CUMPRE por construcao — rollback nao deixa evento orfao (mesma tx);
  `AuditAppendOnlyIT`+`EveryoneAuditRollbackIT`+`AclAuditTransactionIT` sao a prova nomeada.

### Alternativa B — `@TransactionalEventListener` sobre eventos de dominio in-process — DESCARTADA como fonte unica

Listener `BEFORE_COMMIT` consumindo os eventos existentes (`DocumentCreated`, `VersionCreated`, ...)
substituiria chamadas explicitas, reusando o barramento `SpringDomainEventPublisher`.

- **Fontes**: https://docs.spring.io/spring-framework/reference/data-access/transaction.html
  (transacoes e eventos transacionais do Spring; listener de fase transacional so roda se houver
  tx ativa — eventos publicados fora de tx sao descartados pelas fases AFTER_* e exigem cuidado em BEFORE_*).
- **Viabilidade**: BAIXA como fonte unica (medido, F12/F15): (i) cobertura de eventos incompleta —
  `company`/`registration` publicam zero eventos, `update/delete` de documento nao publicam;
  (ii) `safePublish` engole falha silenciosamente (:704-710) — auditoria nao pode engolir;
  (iii) eventos nao carregam IP nem (em `ContentDownloaded`) companyId — faltaria enriquecer todos;
  (iv) `openContent` publica antes do load e em tx readOnly — evento orfao em falha de storage.
- **Risco**: ALTO — lacunas silenciosas = falsa sensacao de cobertura; sweep 100% nao fecha sem
  antes completar o barramento (trabalho maior que A).
- **Custo**: L (completar eventos em 6 modulos + enriquecer payloads + listener + manter contrato).
- **Reversibilidade**: MEDIA — eventos completados podem servir no futuro, mas acopla auditoria ao contrato de eventos.
- **Fronteira §8.1**: PARCIAL — BEFORE_COMMIT na mesma tx cumpre rollback, mas AFTER_COMMIT (padrao
  Spring) deixaria a prova fora da tx; e eventos publicados sem tx ativa (ex.: download) se perdem.
- **Veredito**: descartada como mecanismo unico; **registrada** como complemento futuro (cache/analytics), nunca prova.

### Alternativa C — Consumer async do outbox gravando `audit_event` — DESCARTADA como trilha primaria

Produtor grava no outbox (ja transacional, C-08); um consumer posterior transformaria cada
`OutboundEvent` entregue em linha de `audit_event`.

- **Fontes**: https://cheatsheetseries.owasp.org/cheatsheets/Logging_Cheat_Sheet.html (registros devem
  estar disponiveis quando necessarios a investigacao — janela async + DLQ contradizem prontidao da prova);
  padrao interno C-08: relay at-least-once com backoff e DLQ (`OutboxRelayService.java:74-99`).
- **Viabilidade**: BAIXA hoje: so 4 eventos de lock existem no outbox (F9); envelope nao tem actor/IP;
  seria preciso publicar evento de auditoria por escrita (trabalho ~= A) + consumer + idempotencia.
- **Risco**: ALTO p/ o criterio P0-B — entrega pode parar em DLQ/retry e a trilha **nunca** existir
  calando o operador; duplicidade at-least-once exige dedup; prova atrasada quebra 'consulta em ordem' apos a acao.
- **Custo**: L (publicacoes + consumer + topologia + observabilidade de backlog/DLQ).
- **Reversibilidade**: BAIXA — trilha derivada de fila historica nao se desfaz sem perder prova.
- **Fronteira §8.1**: rollback OK (outbox na tx), mas **fail-open**: escrita commita sem prova;
  viola a exigencia de auditoria dentro da tx de escrita (PRD beta §8.1, linha C-10).
- **Veredito**: descartada como registro; outbox segue para distribuicao (C-25 webhooks), nao para prova.

#### 2.1 Download (200) e os casos de borda medidos

- Download 200: gravar via recorder **no controller/servico apos `openContent` ter sucesso**, em tx
  escrita curta propria (nova tx com INSERT + commit antes de devolver o stream) — nao reutilizar a
  tx readOnly de `openContent` (F12) nem o evento `ContentDownloaded` (sem companyId, pre-load).
  304 retorna antes (§F12) e **nao** audita (D5). Falha de auditoria no download: fail-closed = nao
  entregar bytes (decisao a congelar no ADR; alternativa fail-open com metrica destruiria a prova RF29).
- `login` (3 POSTs do AuthController) roda em tx readOnly e D5 exclui login sucesso/falha e negacoes
  (vao p/ C-20) — tensao declarada com `security-standard §3.1.16`/D-13: o PRD do C-10 deve citar que
  o remanescente D-13 permanece aberto ate o C-20, sem prometer o que D5 excluiu.
- `logout` e POST sem escrita de servico (no-op cliente) — o `AuditCoverageSweepIT` deve definir se
  conta **endpoint** ou **operacao persistida**; recomendacao: contar operacao persistida e listar
  `logout` como excecao nomeada e testada (evita falso-negativo do sweep).
- `registration` cria company+user e manipula `CompanyContext` manualmente
  (`RegistrationServiceImpl.java:98-103`) — actor/companyId da trilha devem vir do resultado da criacao,
  nao do ThreadLocal pre-existente. Idem `CompanyServiceImpl.create` (contexto do onboarding).

## 3. Ownership: modulo `audit` novo vs dentro de access-control — RECOMENDADO: modulo novo

| Eixo | Novo modulo `audit` (api/impl/dbupdate/web) | Dentro de `access-control` |
|---|---|---|
| Dependencias | Consumidores dependem so de `audit/api` (porta + tipos puros); `audit/api` depende de `commons/api`; `audit/impl` de `audit/api`+`commons/impl`; `audit/web` de `audit/api`+`security/api` (`@HasPermission AUDIT_READ`). Aciclico por construcao; espelha `platform` (api/impl/dbupdate, F8/F16) + `web` porque D5 exige API de consulta nesta onda. Bootstrap agrega (precedente `bootstrap/pom.xml:251-257` p/ platform). | Todo modulo de escrita passaria a depender dos tipos de auditoria em `access-control/api`. Hoje so `document/impl` depende de `access-control-api` (pom:67); identity/metadata/organization/company/registration nao — passariam a depender, e qualquer necessidade futura de access-control sobre eles cria ciclo. |
| Congresso semantico | `acl_audit_*` permanece congelada e com semantica propria (D1: nao alterar CHECKs/acoes ACL); `audit_event` generico nao herda CHECKs de grant. | Sobrecarrega o bounded context de ACL com trilha global de documentos/identity/registro; risco de violar D1 por contaminacao de CHECK/enum. |
| Evolucao | Retencao/LGPD (C-11) e RH de purge nascem no modulo dono da tabela; painel frontend (fast-follow) consome `web` sem tocar ACL. | C-11 precisaria abrir access-control p/ rotinas globais de retencao. |

**Fontes**: precedente estrutural interno `platform` C-08 (`backend/platform/pom.xml` modulos
api/impl/dbupdate; `AGENTS.md` C-08: porta separada do `DomainEventPublisher`, nenhum listener
migrado) e a regra de aciclicidade com `commons` como unico kernel compartilhado (`AGENTS.md`,
Architecture & Multi-tenancy). Flyway: nova location `classpath:db/migration/audit` entra em
`application.properties:3` na SPEC (1 linha) — padrao repetido nas 7 locations atuais (F16).

## 4. Garantia de imutabilidade: trigger RAISE + REVOKE (D3) — desenho e interacoes

**Desenho recomendado p/ o ADR**: (1) trigger `BEFORE UPDATE OR DELETE ON audit_event FOR EACH ROW`
executando funcao que `RAISE EXCEPTION 'audit_event is append-only'`; (2) `REVOKE UPDATE, DELETE,
TRUNCATE ON audit_event FROM <app role>` + `GRANT INSERT, SELECT`; (3) CHECKs de formato no INSERT
(action/resource_type como texto livre validado na porta, `details` JSONB objeto sem chaves proibidas
`email/name/path/password/secret/token/payload` — mesmo vocabulario do CHECK de `acl_audit_event`, F1);
(4) indices `(company_id, resource_type, resource_id, occurred_at DESC)`, `(company_id, actor_company_user_id,
occurred_at DESC)`, `(company_id, occurred_at DESC)`, `(retention_until)`.

- **Fontes**: https://www.postgresql.org/docs/current/sql-revoke.html (REVOKE remove privilegios;
  o **dono da tabela nao pode ter privilegio revogado** — owner sempre pode tudo);
  https://www.postgresql.org/docs/current/trigger-definition.html (triggers BEFORE podem impedir a
  operacao levantando excecao); https://www.postgresql.org/docs/current/sql-grant.html (GRANT por
  privilegio/tabela).
- **Owner vs app role (medido, F16)**: hoje um unico usuario (`atlas_ecm`) e dono **e** aplicacao, e
  Flyway roda com ele — `REVOKE ... FROM atlas_ecm` executado pelo proprio owner e **no-op**.
  A garantia efetiva no app atual e o **trigger**; o REVOKE so morde se operacao separar
  usuario de migracao (owner DDL) de usuario de aplicacao (INSERT/SELECT). Isso e decisao de
  provisionamento (fora do codigo do C-10): o ADR deve registra-la como pre-condicao de deploy,
  e o `AuditAppendOnlyIT` deve provar o trigger como superuser (sempre disponivel em Testcontainers).
- **Flyway futuro**: migrations futuras podem fazer DDL na tabela como owner (coluna/indice) sem
  tocar dados; nenhuma migration de dados deve UPDATE/DELETE em `audit_event`. Funcao do trigger e
  substituivel por migration nova (`CREATE OR REPLACE FUNCTION`) sem downtime.
- **Testcontainers/audit IT**: `DatabaseCleaner` usa TRUNCATE como superuser (F17) — trigger row-level
  nao bloqueia TRUNCATE, entao a suite nao quebra; deliberadamente **nao** criar trigger BEFORE TRUNCATE
  (quebraria o cleaner de todos os ITs). O `AuditAppendOnlyIT` afirma UPDATE/DELETE falham (trigger)
  e, se o spike (§6) provar `SET ROLE` viavel em IT, afirma tambem o REVOKE para role restrito.
- **C-11 (purge/LGPD)**: a garantia **precisa de excecao futura nomeada**, senao o C-11 nasce bloqueado:
  purge/anonimizacao so como owner (funcao `SECURITY DEFINER` guardada por `retention_until < now()` +
  legal hold, ou `DISABLE TRIGGER` pelo owner em job auditado) — decisao do PRD/ADR do C-11 (§8.1 beta:
  `AclAuditRetentionIT`+`RetentionPurgeJobIT`). O C-10 entrega trigger+REVOKE e **documenta a emenda**;
  a metrica '0 mutacao com sucesso' do roadmap vale para o **role da aplicacao**, com a excecao do C-11
  fora do denominador e provada pelo seu proprio IT. Legal hold/anonimizacao que PRESERVA a trilha
  (LgpdErasureIT no beta) nao muta linha — compativel sem excecao.

## 5. Custo de escrita, volume e N+1

- **Escrita**: 1 INSERT + flush por operacao de escrita (52 endpoints, F13) na mesma tx/conexao —
  custo marginal desprezivel vs upload/processamento; unico hot spot e upload grande, onde 1 INSERT
  e ruido. Precedente ACL grava 1+N `save()` em loop com flush unico (`AclAuditServiceImpl:73-79`).
- **Lote**: operacoes em arvore (move/delete de pasta) hoje publicam 1 evento/op; se o ADR optar por
  1 linha por no afetado, usar `saveAll` (existe em `AbstractRepository.java:59-63`) + 1 flush e afirmar
  contagem de queries constante via Hibernate Statistics — precedente `AclNPlusOneIT` (F18).
  **Recomendacao**: 1 linha por operacao HTTP com `details` array de ids afetados (evita explosao de volume).
- **Volume**: sem telemetria de producao nesta fase (inferido): ordem de grandeza = taxa de escrita
  dos 52 endpoints; retencao de 7 anos (precedente CHECK `retention_until=occurred_at+7y`, F1/F3)
  com indice por `retention_until` p/ o purge do C-11. Particionamento por mes: **adiado** (gatilho:
  tabela > ~10M linhas ou purge lento provado no C-11) — registrado como premissa PRE-05.
- **Leitura**: consulta por recurso/ator sempre filtrada por `company_id` (isolamento tenant, indice composto);
  paginacao obrigatoria na API (padrao `cap(pageable)` dos controllers, ex. `DocumentControllerV1:290-293`).

## 6. Backfill historico — RECOMENDADO: go-forward, sem backfill

**Prova da impossibilidade (fontes esgotadas)**: (i) logs SLF4J nao sao prova (RF29) e nao tem IP/actor
consistente (F11/F12); (ii) `acl_audit_*` cobre so ACL e esta congelada (D1) — reutiliza-la como fonte
criaria linhas globais sem os campos globais; (iii) `identity_global_block_audit` cobre 1 cascata;
(iv) outbox cobre so locks desde o C-09 e sem actor/IP (F8/F9). Fabricar `occurred_at`/ator historico e
**proveniencia falsa** — o proprio repo veda isso (V20261010002: 'a guessed actor would be fabricated
provenance', F5). Precedente positivo: o backfill de global-block admitiu origem `BACKFILL` com ator NULL
porque a transicao era derivavel deterministicamente do estado — aqui nao e (quem/quando/IP nao derivaveis).

**Desenho**: tabela nasce vazia na migration do C-10; `AuditCoverageSweepIT` afirma cobertura **a partir
do deploy**; a trilha pre-cutover fica nos artefatos legados (acl/identity/logs) com nota de corte no
runbook. Custo zero, honestidade total. Alternativa de backfill parcial rejeitada pela prova acima.

## 7. Spike timeboxed (incognita real: imutabilidade sob Flyway/Testcontainers)

**Pergunta**: trigger RAISE + REVOKE funcionam (a) aplicados por Flyway como owner==app_user,
(b) sem quebrar `DatabaseCleaner`/suite, (c) com `SET ROLE` restrito dentro de IT?
**Formato**: experimento descartavel **fora** da arvore de producao (SQL avulso + IT temporario em branch
de spike), executado como primeira tarefa da SPEC — **nao** nesta fase P0 (zero codigo).
**Bitola**: 4h (S). **Entrega**: veredito go/no-go + SQL/IT minimos anexados ao ADR-001(a).

| Experimento | Afirma | Criterio de parada |
|---|---|---|
| S1 Flyway+trigger como `atlas_ecm` | UPDATE/DELETE falham (42501/exception da funcao); INSERT ok | Se migration nao aplicar ou trigger nao disparar => **NO-GO p/ trigger**; fallback = REVOKE + separacao de roles como pre-condicao |
| S2 `DatabaseCleaner` apos S1 | TRUNCATE CASCADE limpa `audit_event` e suite bootstrap sobe | Se cleaner quebrar => manter trigger so UPDATE/DELETE (desenho atual); **nunca** BEFORE TRUNCATE |
| S3 `SET ROLE` em IT | Como role restrito (so INSERT/SELECT), UPDATE falha por privilegio | Se SET ROLE inviavel no harness => `AuditAppendOnlyIT` prova so o trigger; REVOKE vira verificacao de deploy (sql de auditoria) |
| S4 semaforo de owner | `DISABLE TRIGGER` como owner + re-enable funciona p/ futuro purge C-11 | Se nao, C-11 precisara de funcao SECURITY DEFINER — registrar no ADR como emenda obrigatoria |

**Stop global**: se S1 falhar, o parecer cai para 'viavel condicionado' e a imutabilidade passa a
REVOKE+roles separados antes de qualquer escrita — evidencia volta ao gate humano, nao se improvisa.

## 8. Metricas mensuraveis (roadmap §5) e sinal de rollback

- **Cobertura de escrita**: `AuditCoverageSweepIT` — endpoints de escrita com evento / total = **100%** (alvo roadmap:89). Denominador: 52 medidos (F13) menos excecoes nomeadas (`logout` §2.1).
- **Imutabilidade**: `AuditAppendOnlyIT` — UPDATE/DELETE em `audit_event` pelo role da app = **0 sucessos** (roadmap:90).
- **Download**: `AuditDownloadIT` — 200 grava 1 evento actor/acao/recurso/IP; 304 grava 0; falha de storage grava 0.
- **Fronteira**: `EveryoneAuditRollbackIT` + `AclAuditTransactionIT` verdes (beta §9.2 C-10); rollback de operacao nao deixa linha orfa (assert count=0 apos 503).
- **Sinal de rollback do rollout**: recorder indisponivel => 503 nas escritas (fail-closed D2). Rollback operacional = flag de emergencia que **fecha** o recorder (503 continua, sem bypass silencioso) OU rollback de release; livro-razao: falha de auditoria nunca vira sucesso silencioso. Alarme: taxa de `*_AUDIT_UNAVAILABLE` > 0 sustentada / backlog de DLQ n/a (sem fila).

## 9. Premissas (G3: categoria + teste + criterio de parada)

| ID | Premissa | Categoria | Teste | Criterio de parada |
|---|---|---|---|---|
| PRE-01 | Recorder sincrono fail-closed nao degrada latencia de escrita a ponto de reprovar (afirmado D2; custo = 1 INSERT/tx) | viabilidade | IT de latencia relativa no upload + `AclNPlusOneIT` analogo p/ lote | p95 escrita com auditoria > 2x sem auditoria em fixture => voltar ao ADR (batch) |
| PRE-02 | Trigger RAISE bloqueia mutacao mesmo com owner==app_user hoje (F16) | viabilidade | Spike S1/S3 (§7) | S1 falha => NO-GO trigger; REVOKE+roles separados viram gate |
| PRE-03 | `DatabaseCleaner` segue funcional sem trigger de TRUNCATE (F17) | viabilidade | Spike S2 + suite bootstrap | Cleaner quebra => redesenhar limpeza de IT antes da SPEC |
| PRE-04 | Sweep 100% e alcancavel sem tocar login/negacoes (D5) com excecoes nomeadas (`logout`) | valor | `AuditCoverageSweepIT` sobre os 52 (F13) | Endpoint sem tx de escrita => excecao nomeada+testada ou sai do denominador com justificativa no PRD |
| PRE-05 | Volume de 7 anos cabe sem particionamento ate o C-11 | negocio | Estimativa por taxa de escrita + indice retention (F1) | Purge projetado > janela do job C-11 => ADR registra particionamento futuro com gatilho |
| PRE-06 | `details` JSONB sem PII (CHECK de chaves proibidas F1) e suficiente p/ compliance sem vazar segredo | valor | IT de CHECK + teste de varredura de literais (precedente DeniedProjectionAssert) | Qualquer chave proibida aceita => CHECK endurece antes do merge |
| PRE-07 | Consulta por API nesta onda entrega a historia do roadmap (admin de conformidade, ordem, sem edicao) sem painel | valor | `AuditQueryIT` (ordem cronologica, filtro tenant, 403 sem AUDIT_READ) | Historia nao atendida por API => HITL decide antecipar painel (fast-follow vira escopo) |

Gates (product-discovery-prd): G1 — requisitos RF do futuro PRD nascem de D1-D5 (afirmado) ou marcados como inferidos; G2 — evidencia = este documento + fontes §14; G3 = tabela acima; G4 = §8; G5 — fora de escopo no PRD deve repetir §10; G6 — desvios = DV-1..DV-5 com guarda neste RESEARCH; G7 — nenhum artefato previo em `.spec/prd/prd-auditoria-append-only/` (dir criado nesta sessao) — nada a reverificar.

## 10. O que esta onda NAO entrega (declarado, nao implicado)

1. Login sucesso/falha e negacoes de autorizacao **fora** (C-20) — remanescente D-13 aberto (§2.1).
2. Painel frontend 'painel de trilha' (roadmap:444) **fora** — API de consulta dentro, UI fast-follow (D5).
3. Retencao/purge/LGPD **fora** (C-11 **[D]** do C-10) — C-10 entrega so a emenda documentada (§4).
4. Backfill historico **fora** (§6) — cutover go-forward com prova da impossibilidade registrada.
5. `acl_audit_*` e `identity_global_block_audit` **intocadas** (D1) — trilha global convive, nao migra.
6. Correcao dos sites legados de IP (F11/DV-2) **fora** — C-10 usa remoteAddr e nao confia em XFF.
7. RBAC dinamico **fora** (C-19) — `AUDIT_READ` entra como codigo fixo no catalogo de 27 -> 28 (F14).

## 11. Fontes

- Interno (observado): PRD beta §8.1/§9.2/§12.2/§13.1; roadmap §5/§10/§11; especificacao RF29/RF-SEC-18/caso10/decisao10; security-standard §3.1.16/D-13/D-16; codigo citado arquivo:linha em §1.
- Externo (verificado por fetch em 2026-12-14, status 200): https://www.postgresql.org/docs/current/sql-revoke.html ; https://www.postgresql.org/docs/current/sql-grant.html ; https://www.postgresql.org/docs/current/trigger-definition.html ; https://docs.spring.io/spring-framework/reference/data-access/transaction.html ; https://cheatsheetseries.owasp.org/cheatsheets/Logging_Cheat_Sheet.html

---

## ANEXO — PARECER TECNICO (harness-prd: parecer nao e aprovacao)

- **Status**: APTO p/ gate humano §16 **com spike obrigatorio** (S1-S4, §7) como primeira tarefa da fase seguinte; zero codigo nesta fase.
- **Viabilidade**: ALTA p/ Alternativa A em modulo `audit` novo (§2-§3): padrao ACL provado por 6 ITs, fronteira §8.1 cumprida por construcao, dependencias aciclicas. Condicionada ao spike p/ a camada REVOKE sob usuario unico (F16).
- **Riscos (top)**: R1 owner==app_user torna REVOKE no-op hoje — mitigacao trigger + separacao de roles como pre-condicao de deploy; R2 sweep 100% furar em endpoint sem tx (`logout`, download readOnly) — mitigacao excecoes nomeadas §2.1; R3 `DocumentLockScopeTest` proibe `audit_event` no document (DV-4) — SPEC lista sua atualizacao; R4 C-11 nascer bloqueado pelo trigger — mitigacao emenda de owner documentada (§4) + S4.
- **Premissas**: PRE-01..PRE-07 (§9), todas com teste e parada; divergencias DV-1..DV-5 (§1).
- **Fontes**: §11 (internas com arquivo:linha; externas verificadas 2026-12-14).
- **HITL pendente**: aprovacao humana do PRD §16 (Decisor/Aprovador/Data — campos do PM, **em branco** por desenho: engineer nao aprova); autorizacao do spike S1-S4; decisao de provisionamento owner!=app_user (operacao); conjunto de roles com `AUDIT_READ` no catalogo (28o codigo).
- **Recomendacao em 3 linhas**: Adotar A (recorder sincrono fail-closed na tx, padrao ACL) em modulo `audit` novo, tabela unica `audit_event` congelando `acl_audit_*`, trigger RAISE como garantia testavel hoje + REVOKE p/ quando roles separarem. B e C descartadas com prova medida (eventos incompletos/swallow; DLQ/atraso fail-open). Go-forward sem backfill; spike S1-S4 de 4h fecha a unica incognita real antes do ADR.

> §16 do PRD permanece **em branco** ate o humano preencher veredito+data (checks.mjs INV-3).
> Este parecer e anexo tecnico: nao preenche §16, nao cria ADR-INDEX/ADR e nao autoriza codigo.
