# RESEARCH — C-11 Retenção e LGPD (prd-retencao-lgpd)

> **Papel**: engineer (dono de RESEARCH.md, skill `harness-prd`). Parecer técnico anexo ao futuro PRD do C-11; **não** aprova (§16 é humano), **não** cria ADR e **não** autoriza código.
> **Data/premissas**: medido em 2026-12-15 em `/home/joao/fusionlf/wsProjeto/atlas-ecm` (brain_search indisponível — fatos observáveis por leitura/grep). Decisões abaixo são **inferidas** até o owner confirmar no gate §16.
> **Escopo entregue**: (1) estado medido arquivo:linha; (2) ≥2 alternativas p/ mecanismo do purge da trilha; (3) ownership do job; (4) desenho da política; (5) desenho da anonimização LGPD; (6) spike timeboxed; (7) backfill/política sobre linhas existentes. ANEXO = parecer.

---

## 1. Estado medido (F1–F11)

| # | Fato | Evidência (arquivo:linha) |
|---|---|---|
| F1 | Programa: C-11 no PRD beta, esforço L, 2027-01-13→25, depende C-10 [D]; critério nomeia `RetentionPolicyIT`, `LegalHoldIT`, `LgpdErasureIT`, `RetentionPurgeJobIT` + `AclAuditRetentionIT` verde; fronteira §8.1 = purge/anonimização em lote sobre linhas auditadas; fila §12.2 item 7 com 2 ADRs prováveis (a política; b LGPD) | `.spec/prd/atlas-ecm-beta/PRD.md:367`, `:411`, `:341`, `:475` |
| F2 | Especificação: RF30 retenção/legal hold/LGPD (Should, ‘purge acidental destrói prova’); RF-SEC-16 purge com confirmação dupla + auditoria (P0); decisão 9 = CleanupJob manual no MVP vs `@Scheduled` single-instance Beta+1; decisão 13 = lixeira default 30 dias; RF20 lixeira; RF32 permissão restore/purge (Must) | `.doc/especificacao-requisitos-ecm.md:86`, `:124`, `:277`, `:281`, `:69`, `:88` |
| F3 | `audit_event` (C-10): `retention_until` com DEFAULT + CHECK de igualdade; índice dedicado; actor ids são UUIDs nus **sem FK**; `details` anti-PII por CHECK; FK p/ `company` RESTRICT; trigger append-only P0001 | `backend/audit/dbupdate/.../V20261217001__create_audit_event.sql:47-48,60,62-63,83-91,100-101,103-108` |
| F4 | `acl_audit_operation`/`acl_audit_event`: mesmo CHECK `= occurred_at + 7 years` + 2 índices; FK event→operation RESTRICT; `subject_metadata` anti-PII; **sem trigger append-only e sem REVOKE** no DDL (arquivo lido integralmente: só tabelas+CHECKs+índices, grep `CREATE TRIGGER` = 0) | `backend/access-control/dbupdate/.../V20260924002__create_acl_audit.sql:18,50-52,67,69-70,109-117,126-136` |
| F5 | **Nenhum job lê `retention_until`.** Grep `purge` em `backend/` = só `AclResolutionSnapshotService.purgeExpired` (TTL de snapshot técnico), `OrphanGrantCleaner.purgeOrphans` (grants órfãos) e `FolderServiceImpl.purgeFolderGrants` (reset de grants) — nenhum de retenção. AclAuditRetentionIT afirma explicitamente ‘no automatic purge’ como contrato vigente | `backend/access-control/impl/.../AclResolutionSnapshotService.java:125`; `backend/bootstrap/.../AclAuditRetentionIT.java:29-36` |
| F6 | **Sem** tabela de política, **sem** legal_hold, **sem** job de expurgo, **sem** anonimização (grep `legal_hold`/`RetentionPolicy` em `backend/` = 0 classes; únicos hits são `java.lang.annotation.RetentionPolicy`) | grep executado nesta sessão (2026-12-15) |
| F7 | Soft-delete **só em documents**: `deleted_at` + índice; `FolderEntity` não tem `deletedAt` (128 linhas sem o campo); sem endpoints/UI de restore/purge de lixeira; existe helper genérico `AbstractRepository.restore` (UPDATE `deleted_at=NULL` por nome de tabela refletido — perigoso p/ folders, que não têm a coluna) | `backend/document/dbupdate/.../V20260910003__create_document.sql:34,43`; `backend/document/impl/.../entity/FolderEntity.java` (integral); `backend/commons/impl/.../AbstractRepository.java:222-230`; SPEC RF20 `:69` |
| F8 | Agendamento atual = `@Scheduled` single-instance; Quartz **desligado** (0 deps — há IT de escopo que reprova quartz nos poms); precedente completo = `OutboxRelayScheduler` com flag de enable + config bean | `backend/platform/impl/.../OutboxRelayScheduler.java:8-25` (`fixedDelayString` :19); `OutboxRelayConfiguration.java:32-37`; `backend/bootstrap/.../PlatformOutboxScopeTest.java:48`; SPEC decisão 9 `:277` |
| F9 | `app_user` é o dado pessoal central: email NOT NULL + UNIQUE(lower), username UNIQUE(lower) parcial, name NOT NULL, password_hash nullable, status ∈ {ACTIVE, INVITED, BLOCKED_GLOBAL} (**sem valor ERASED**); `company_user.user_id` FK→`app_user` ON DELETE CASCADE | `backend/identity/dbupdate/.../V20260903002__create_identity.sql:8-23,55-56` |
| F10 | Soft-deleted **continua referenciável por desenho**: `AclGate.loadIncludingDeletedTarget` (lista de chamadores fechada em `DocumentLookupResolver`) lê o alvo **sem** filtro `deleted_at` — erasure por soft-delete **não** apaga o alvo do lookup de metadados | `backend/access-control/api/.../AclGate.java:19-29`; `backend/document/impl/.../DocumentRepository.java:57-65`; ADENDO-03 em `.spec/prd/prd-metadados-ricos/ADRs/ADR-001-modelo-de-campo-e-validacao/ADENDO-03-acl-alvo-soft-deleted.md` |
| F11 | Spike C-10 S4/A2 (arquivado, verificado): purge da trilha exige janela em 2 passos — GRANT temporário OU função `SECURITY DEFINER` guardada (search_path fixo) **+** `DISABLE TRIGGER`, com re-REVOKE/ENABLE ao fim; `DISABLE` sozinho = 42501 com REVOKE vigente; `SECURITY DEFINER` sem `DISABLE` = P0001. C-10 mergeado/pushed (`039ba12`/`238ec95`, conferidos via `git log`) | `.spec/archive/20261215-prd-auditoria-append-only/SPIKE.md:16,20,187,189`; `ADRs/ADR-001.../ADR.md:230-234` |

**Divergência estrutural que o C-11 herda (DV-4)**: `audit_event` tem defesa em 2 camadas (trigger + REVOKE); `acl_audit_*` tem **zero** camada no banco (só CHECK de retenção + disciplina do serviço). O mecanismo de purge, portanto, **não é uniforme entre as trilhas** — ver §2.

---

## 2. Alternativas — mecanismo do purge da trilha (a)

Restrições medidas que vinculam qualquer alternativa: trigger barra até superuser (F3/F11); REVOKE morde o owner não-superuser mas é no-op p/ superuser (`V20261217001:10-26`, header honesto do batch 2.1); on-prem atual roda como superuser único (`POSTGRES_USER=atlas` = Flyway = datasource, F11/header :16-21) → **hoje só existe a camada trigger**.

### A1 — grant-back temporário + DISABLE TRIGGER em janela auditada
O job (como owner) executa: `GRANT DELETE` a si → `DISABLE TRIGGER` → DELETE guardado por `WHERE` de elegibilidade → `REVOKE` + `ENABLE TRIGGER`, tudo em tx única com linha de auditoria do próprio purge gravada **antes** da janela (a linha de purge não pode ser apagada pela própria janela).
- **Viabilidade**: provada no spike R2-C2 (F11). Funciona nos 2 mundos (prod não-superuser e on-prem superuser — no superuser o GRANT é no-op inofensivo).
- **Risco**: durante a janela o owner tem DELETE **pleno** na tabela — a guarda é só o `WHERE` do job; bug de predicado apaga trilha viva sem segunda barreira. Blast radius de credencial comprometida = máximo.
- **Custo**: baixo (DDL simples, sem função nova).
- **Reversibilidade**: total (janela curta, REVOKE/ENABLE restaura o desenho C-10).
- **Efeito na fronteira §8.1**: `RetentionPurgeJobIT` provável, mas o IT prova comportamento do job, não contenção no banco — a fronteira fica protegida por disciplina de código, não por construção.

### A2 — função SECURITY DEFINER guardada + DISABLE TRIGGER em janela auditada
Função de propriedade privilegiada (owner/superuser), `SECURITY DEFINER` com `search_path` fixo, `EXECUTE` concedido **só** ao role do job; corpo filtra elegibilidade (`retention_until < now()` + sem legal hold) — o predicado mora **no banco**, não só no job. A janela faz `DISABLE` → chama a função → `ENABLE`.
- **Viabilidade**: provada no spike R2-C3b (F11) em PG 16.9 descartável; **não** provada no caminho real (Flyway criando a função + Testcontainers superuser vs prod `atlas_ecm` não-superuser) → vira spike S1 (§6).
- **Risco**: menor blast radius (função não deleta fora do predicado; EXECUTE restrito). Novos riscos: dono da função vira sujeito privilegiado permanente (superuser no on-prem atual = mesma credencial do app → ganho parcial até separação de roles); `search_path` mal fixado = hijack clássico de SECURITY DEFINER.
- **Custo**: médio (migration da função + grants + IT de contenção).
- **Reversibilidade**: alta (função removível por migration; janela idêntica à A1).
- **Efeito na fronteira §8.1**: o mecanismo é provável **no banco** — `RetentionPurgeJobIT` pode afirmar que DELETE direto falha (42501/P0001) e que só a função guardada purga. Fronteira cumprida por construção.

### A3 — purge só por SQL de operação, fora da aplicação (runbook)
DBA executa manualmente, em janela operacional, o par grant-back+DISABLE (ou quebra do trigger como superuser) e os DELETEs. A aplicação nunca purga.
- **Viabilidade**: trivialmente viável como operação de emergência; **inviável como entrega**: nenhum scheduler, nenhum lote retomável, nenhuma prova em `RetentionPurgeJobIT`.
- **Risco**: processo humano sem guarda de predicado versionada; ‘purge acidental destrói prova’ (RF30) vira risco operacional permanente; sem trilha do purge (o purge deve ser auditado — RF-SEC-16).
- **Custo**: zero de código, alto de operação/controle.
- **Reversibilidade**: SQL manual é irreversível por definição (DELETE).
- **Efeito na fronteira §8.1**: quebra o critério do PRD beta (`RetentionPurgeJobIT` novo, :411) → exigiria emenda do PRD do programa pelo PM. **Rejeitada como mecanismo primário**; registrar apenas como caminho de emergência documentado no runbook (break-glass).

| Dimensão | A1 grant-back+DISABLE | A2 SECURITY DEFINER+DISABLE | A3 runbook manual |
|---|---|---|---|
| Guarda de elegibilidade | `WHERE` no job (código) | predicado **no banco** (função) | nenhuma versionada |
| Janela de privilégio pleno | owner com DELETE total | só via função filtrada | sessão DBA integral |
| Funciona no on-prem superuser atual | sim (GRANT no-op) | sim, com ganho parcial (dono=superuser) | sim |
| Prova em IT da contenção | fraca (comportamento) | **forte** (banco nega) | nenhuma |
| Custo de implementação | baixo | médio | zero código / alto operação |
| Reversibilidade do desenho | total | alta | n/a (DELETE irreversível) |

**Recomendação (INFERIDA)**: **A2 como mecanismo primário** para `audit_event`, com A1 como fallback explícito no spike S1 (§6) caso a função não feche sob Flyway/Testcontainers no caminho real. Para `acl_audit_*` (sem trigger/REVOKE hoje, F4), o C-11 deve aplicar a **mesma disciplina de janela + predicado guardado** via porta estreita (§3) — não por simetria de trigger, mas para a fronteira §8.1 valer nas duas trilhas; endurecer `acl_audit_*` com trigger próprio é hardening fora do escopo mínimo (registrar como dívida provável, decisão do owner no ADR (a)). A3 apenas como break-glass de runbook.

---

## 3. Ownership do job

Precedente medido: scheduling vive em `platform/impl` (`OutboxRelayScheduler:19` + `OutboxRelayConfiguration:32-37`, F8) — padrão `@Scheduled(fixedDelay)` + flag `atlas.<x>.enabled`, **sem** Quartz. O job de retenção precisa apagar linhas de `audit_event`, `acl_audit_*`, `documents` (+ versões) e binários via `ContentStorage` (`backend/document/api/.../port/ContentStorage.java:6-14`, delete :14) — 4 contextos.

| Opção | Dono | Aciclicidade | Custo/risco |
|---|---|---|---|
| **J1 — módulo `audit`** (existente, C-10) | scheduler + serviço de purge em `audit/impl`; política/holds em `audit/dbupdate`; deletes destrutivos via portas: `document/api` (ContentStorage já existe), `identity/api` (erasure), porta nova estreita em `access-control/api` p/ purge de `acl_audit_*` | `audit/impl → document/api` **não** fecha ciclo: `document/impl → audit/api` (AuditRecorder C-10) é o sentido inverso em **outro** módulo (api≠impl). SPEC deve provar com teste de arquitetura (precedente `DocumentLockScopeTest`) | menor custo (reusa módulo/ADI C-10); risco = `audit/impl` conhecer demais se a SPEC não fechar as portas |
| **J2 — contexto novo `retention`** (`api/impl/dbupdate`) | orquestrador fino consumindo só portas dos 4 contextos; função/janela da trilha moram em `audit` (migration do C-11 em `audit/dbupdate`) | limpa por construção (só depende de `*/api`) | mais puro, porém contexto novo no orçamento L (9u): bootstrap, Flyway location, wiring — e o mecanismo continua dividido entre 2 módulos |
| **J3 — módulo `platform`** | scheduler em `platform/impl` ao lado do relay | `platform/impl` passaria a depender dos `api` de todos os domínios (identity, document, access-control, audit) — grafo legível, mas `platform` viraria dumping ground de regra de domínio | rejeitada: purge é regra de domínio (política, hold, LGPD), não infra; relay é infra stateless por lote, purge é transacional por tenant com FKs |

**Recomendação (INFERIDA)**: **J1** — job e política em `audit`, com as 3 portas cruzadas mínimas e teste de arquitetura como critério de aceite no futuro PRD. Se o owner preferir contexto próprio por razões de ownership de produto, J2 é a alternativa pura (custo explícito). J3 descartada. Agendamento: `@Scheduled` single-instance com flag (decisão 9 da SPEC é Beta+1 = este ciclo), `fixedDelay` longo (ex.: diário via config) + endpoint manual admin com confirmação dupla (§4) — **não** ligar Quartz neste ciclo (0 deps hoje; C-18 reavaliará clusterização).

---

## 4. Desenho da política (proposta para o PRD — tudo INFERIDO)

### 4.1 Onde mora
Novas tabelas em `audit/dbupdate` (migration C-11, nunca editar as aplicadas):
- `retention_policy (id, company_id NULL, document_type_id NULL, scope, retention_interval, enabled, created_by, created_at)` — escopo GLOBAL (ambos NULL, default), TENANT (`company_id`), TYPE (`company_id`+`document_type_id`). Precedência: TYPE > TENANT > GLOBAL.
- `legal_hold (id, company_id NOT NULL, resource_type, resource_id NULL, document_type_id NULL, reason NOT NULL, placed_by, placed_at, expires_at NULL, released_at NULL, released_by)` — hold por recurso **ou** por tipo (ambos NULL = tenant inteiro, só p/ admin de plataforma; parametrizar no ADR).
- `retention_purge_run (id, started_at, finished_at, actor, dry_run, counts JSONB)` — a própria execução de purge é auditável (RF-SEC-16) sem escrever em `audit_event` durante a janela (ver §2/A2).
Config (`application.properties`): `atlas.retention.enabled`, `atlas.retention.batch-size`, `atlas.retention.dry-run` (default **true** na primeira entrega — prova antes de apagar).

### 4.2 Decisão de elegibilidade (o job só apaga se TODAS valerem)
1. **Piso da trilha**: `retention_until <= now()` (coluna + índice já existem, F3/F4) **e** `now() >= occurred_at + policy_interval` (política só **estende**, nunca encurta o piso de 7 anos — §7).
2. **Documents**: `deleted_at IS NOT NULL` **e** `now() >= deleted_at + policy_interval(type)` (default lixeira 30d, decisão 13). Sem `deleted_at` = nunca elegível (não é purge, é delete de negócio existente).
3. **Sem legal hold ativo** cobrindo o recurso, o tipo ou o tenant (hold vence a política; expirado/released não bloqueia).
4. **Integridade referencial**: operação de `acl_audit_*` só purga com **zero** eventos filhos restantes (FK RESTRICT, F4); `audit_event` nunca apaga `company` (purge de tenant está fora do C-11).

### 4.3 Lote, idempotência, retomada
- Cursor keyset `(retention_until, event_id)` sobre o índice existente; lote = config (ex.: 500), cada lote em tx própria curta; falha no lote N não desfaz <N.
- Idempotência estrutural: DELETE de linha já purgada casa 0; reexecução sobre a mesma janela é no-op (precedente: `purgeExpired` de snapshot é idempotente e provado assim, F5).
- Retomada = próxima execução recomputa da linha elegível mais antiga (skip-locked não é necessário com lock advisory single-run `pg_try_advisory_lock`).
- Modo `dry-run` conta e registra sem apagar (mesma seleção, zero DELETE) — primeiro contato em produção sempre em dry-run.
### 4.4 Ordem do que apaga (por lote)
1. **Binários primeiro** (`ContentStorage.delete` por `storage_key` das versões dos documents elegíveis): se o FS falhar, a linha fica e a próxima execução tenta de novo; se o DELETE do banco rolasse depois, a reexecução repete o delete do binário — exige `delete` idempotente p/ chave ausente (verificar impl local no spike S3). Janela inversa (banco primeiro) vazaria binário órfão sem ponteiro.
2. `documents` (+ `document_versions`/locks filhos, ordem definida na SPEC pelas FKs reais do document).
3. `acl_audit_event` elegíveis → `acl_audit_operation` elegíveis sem filhos.
4. `audit_event` elegíveis (janela A2, por tenant ou global paginado).
5. Fecha `retention_purge_run` com contagens por tabela; falha parcial deixa o run `FAILED` com o cursor do último lote commitado.

**Confirmação dupla (RF-SEC-16, DV-2)**: aplicar ao **endpoint manual** de purge imediato/force (dois admins distintos, typed confirmation com hash das contagens, auditado) — o job agendado por expiração é dirigido por política versionada + run auditado, sem confirmação por lote (senão o agendamento não existe). Escopo exato = decisão do owner no PRD (§8).

---

## 5. Anonimização LGPD — ADR (b) provável

Dado pessoal central = `app_user(email, username, name)` (F9). A trilha guarda só UUIDs nus **sem FK** (F3: `actor_user_id`/`actor_company_user_id` nullable) e `details`/`subject_metadata` já são anti-PII por CHECK (F3/F4). Resta `client_ip INET` em `audit_event` (`V20261217001:58`) — dado pessoal na trilha.

### O que a anonimização muda (recomendação INFERIDA)
1. **`app_user` tombstone in-place** (nunca DELETE: `company_user.user_id` cascateia memberships, F9, e a linha é âncora de integridade referencial): email → `erased+<uuid>@removed.invalid` (preserva UNIQUE(lower), irreversível sem mapa externo), `username` → NULL (índice parcial admite), `name` → literal tombstone (coluna NOT NULL), `password_hash` → NULL, `status` → novo valor `ERASED` via **migration nova** (CHECK atual não o admite, F9; alternativa sem migration = reusar `BLOCKED_GLOBAL` + tombstone — decisão DV-3).
2. **`audit_event`/`acl_audit_*`: NÃO mutar.** Os UUIDs de ator viram pseudônimos órfãos quando o join com `app_user` tombstonado some — a prova (ação, recurso, hash, correlação) fica intacta, que é exatamente o critério `LgpdErasureIT` (‘anonimização preserva a trilha’, PRD beta :411). NULL em ator fabricaria ‘sem ator’ — o precedente correto é o backfill C-10: origem `BACKFILL` com ator NULL porque ‘guessed actor would be fabricated provenance’ (`.spec/archive/20261215-prd-auditoria-append-only/RESEARCH.md` F5) — ou seja, NULL só onde o ator **nunca existiu**, jamais como edição retroativa.
3. **`client_ip`**: exceção candidata — ou NULL via a mesma função guardada (UPDATE limitado a `actor=<erased>` dentro da janela) ou retenção justificada. **Decisão do owner/DPO** (DV-3); tecnicamente trivial dentro de A2, impossível sem janela (trigger+REVOKE barram UPDATE comum, F3).
4. **Base legal (ADR (b), decisão fora da engenharia)**: recomendo ao owner/DPO registrar a retenção da trilha sob obrigação legal (LGPD art. 16, I) vs. direito de eliminação do titular (art. 18, VI) — a engenharia entrega pseudonimização irreversível do vínculo + preservação da prova; a qualificação jurídica não é deste parecer.

### Conflito ADENDO-03 — endereçamento obrigatório na SPEC do C-11
Apagar documento do titular **por soft-delete não é erasure**: o alvo continua resolúvel via `loadIncludingDeletedTarget`/`findByIdAndCompanyIncludingDeleted` (F10) e como alvo de lookup de metadados — conteúdo e existência vazam por referência. Logo: (i) erasure de **conteúdo** só se completa no purge físico (§4.4, passo 1–2); (ii) erasure de **identidade** (§5.1–5.2) não depende de documents; (iii) documento corporativo **autoral** do titular não é apagado por erasure (titularidade é do tenant; `created_by` vira pseudônimo órfão como os atores da trilha) — não-objetivo explícito; (iv) nenhum endpoint de restore pode ressuscitar linha purgada (inexistente) e todo restore de soft-deleted exige a permissão RF32 **antes** de qualquer UI de lixeira — o helper genérico `AbstractRepository.restore` (F7) não deve ser exposto sem esse gate.

---

## 6. Spike timeboxed (4h, antes do ADR — espelha o modelo C-10 S1–S4)

| # | Experimento | Critério de parada |
|---|---|---|
| S1 | A2 no caminho real: migration Flyway cria função `SECURITY DEFINER` (search_path fixo, EXECUTE só do role do job); provar sob Testcontainers (superuser) **e** sob role não-superuser simulada (`SET ROLE`, padrão `audit_event_writer` do C-10): DELETE direto = 42501/P0001; função purga só elegíveis; exceção no meio da janela → tx rola back e trigger volta ENABLED; INSERT concorrente durante a janela não é afetado | Se S1 falhar nos 2 mundos → cai p/ **A1** (grant-back) e o ADR (a) registra o downgrade; se A1 também falhar → A3 + emenda do PRD beta (PM) |
| S2 | Lote real com FKs: purge paginado de `acl_audit_event→operation` (RESTRICT) e `audit_event` com orphan parcial (operação vencida com evento não vencido fica); `EXPLAIN` do cursor no índice `retention_until`; falha injetada no lote 2 → retomada sem duplicar | Se o índice não sustentar o cursor → adiciona índice composto na migration do C-11 (sem tocar schema C-10) |
| S3 | `ContentStorage.delete` em chave ausente = no-op? Ordem binário-primeiro com falha injetada no meio do lote: nenhuma linha aponta p/ binário faltante após retomada | Se delete não for idempotente → SPEC exige delete tolerante ou marcação `purge_pending` prévia (decide no ADR) |

Produto do spike: `SPIKE.md` no diretório do PRD (padrão C-10), vereditos GO/NO-GO por experimento. **Sem spike, o §16 aprova prosa; com spike, aprova mecanismo.**

---

## 7. Backfill de política p/ linhas existentes

**Achado vinculante**: o CHECK `retention_until = occurred_at + INTERVAL '7 years'` (3 ocorrências: `audit_event`, `acl_audit_operation`, `acl_audit_event` — F3/F4) torna **impossível encurtar** `retention_until` de qualquer linha, existente ou futura: um UPDATE violaria o CHECK (e, em `audit_event`, o trigger P0001 antes disso). Encurtar exigiria migration nova relaxando o CHECK p/ `>= occurred_at + <mínimo>` — o que **desfaz a garantia RF-SEC-27** provada por `AclAuditRetentionIT` (F5: a mutação do CHECK é o teste; enfraquecê-lo quebra o IT).

Logo, a política por tipo do C-11 **só pode bloquear/estender** o purge da trilha (piso de 7 anos inegociável neste ciclo) e **encurtar apenas documents/lixeira** (sem coluna de retenção hoje — a política computa de `deleted_at`, §4.2.2). Isso é compatível com o critério do PRD beta: `RetentionPolicyIT` = ‘retenção por tipo **bloqueia** purge’ (:411) — tipo com retenção maior (ex.: fiscal 20 anos) trava o purge mesmo após os 7 anos da coluna. Se o owner quiser trilha <7 anos p/ algum tipo, é mudança de garantia legal do produto: fora do C-11, exige PRD próprio (DV-1).

Backfill efetivo: **nenhum** p/ trilhas (toda linha já nasce com `retention_until` por DEFAULT+CHECK — provado por `AclAuditRetentionIT`); documents soft-deleted pré-política são elegíveis por `deleted_at + interval` corrente (grandfather explícito na SPEC); `app_user` não tem backfill (erasure é operação online, sob demanda do titular).

---

## 8. Premissas (INFERIDAS — owner confirma no §16) e divergências

- **PRE-01** Piso de 7 anos da trilha é inegociável neste ciclo; política só estende/bloqueia (§7). Parada: owner exigir <7y → sai do C-11 (DV-1).
- **PRE-02** Mecanismo A2 com fallback A1 decidido pelo spike S1 (§6). Parada: parar e re-decidir no ADR (a).
- **PRE-03** Job em `audit` (J1) com portas mínimas; Quartz fora (§3). Parada: owner exigir contexto próprio → J2 com recálculo de esforço.
- **PRE-04** Anonimização = tombstone de identidade + trilha intacta; nenhuma mutação retroativa de ator (§5). Parada: DPO exigir mutação de `client_ip`/atores → janela A2 cobre ip; atores = decisão jurídica (DV-3).
- **PRE-05** Erasure não apaga documento corporativo autoral do titular (§5, conflito ADENDO-03).
- **PRE-06** On-prem superuser único persiste até separação de roles (operação); até lá a garantia é trigger+janela, não REVOKE (F3/F8/F11).
- **PRE-07** Purge de tenant/company e de folders (sem soft-delete, F7) estão **fora** do C-11.
- **DV-1** `RetentionPolicyIT` (‘por tipo bloqueia purge’) vs CHECK de 7 anos — resolvido em §7 como bloqueio-only; encurtar trilha = fora de escopo.
- **DV-2** RF-SEC-16 (confirmação dupla) aplicado ao purge **manual**; job agendado é policy-driven (§4.3).
- **DV-3** Base legal LGPD + destino de `client_ip`/status ERASED (§5) — decisão do owner/DPO, engenharia só pavimenta.
- **DV-4** Assimetria `audit_event` (2 camadas) vs `acl_audit_*` (0 camadas) — §2/§3 endereçam por disciplina de janela; trigger em `acl_audit_*` = dívida provável separada.
- **DV-5** RF20 parcial: lixeira de **pastas** não existe (sem soft-delete) — C-11 entrega purge de documents; folders ficam no delete físico atual (F7).

## 9. Fontes

- Interno (observado com arquivo:linha em §1/§2): PRD beta §8.1/§9.1/§9.2/§12.2; especificação RF20/RF30/RF32/RF-SEC-16/RNF06/decisões 9 e 13; migrations `V20261217001`, `V20260924002`, `V20260910003`, `V20260903002`; `AclAuditRetentionIT`; spike C-10 S1–S4 + ADR-001/002 arquivados; ADENDO-03.
- Externo (verificado por fetch em 2026-12-15, status 200 e conteúdo conferido):
  - https://www.postgresql.org/docs/current/sql-createfunction.html — `SECURITY DEFINER` executa a função com os privilégios do dono; seção “Writing SECURITY DEFINER Functions Safely”: `search_path` deve excluir schemas graváveis por usuários não confiáveis (guarda de A2, §2).
  - https://www2.camara.leg.br/legin/fed/lei/2018/lei-13709-14-agosto-2018-787077-publicacaooriginal-156212-pl.html — texto integral da Lei nº 13.709/2018 (LGPD): art. 16 (eliminação após o término do tratamento; conservação por obrigação legal/regulatória, inciso I, ou com anonimização, inciso IV) e art. 18, IV (anonimização, bloqueio ou eliminação a pedido do titular) — base legal de §5. O espelho canônico em planalto.gov.br resetou a conexão (ECONNRESET) nas 3 tentativas desta sessão; a Câmara/LexML entrega o mesmo texto oficial.

---

## ANEXO — PARECER TÉCNICO (harness-prd: parecer não é aprovação)

- **Status**: APTO p/ gate humano §16 **com spike obrigatório** (S1–S3, §6, 4h) como primeira tarefa da fase seguinte; zero código nesta fase; nenhum ADR antes do §16.
- **Viabilidade**: ALTA p/ A2+J1 (§2–§3): fronteira §8.1 cumprida por construção, duas trilhas cobertas, aciclicidade demonstrável. Condicionada ao spike S1 no caminho real (Flyway+Testcontainers) e à confirmação das premissas PRE-01..07 — em especial PRE-01 (piso 7y), que o CHECK da §7 torna estrutural, não opcional.
- **Riscos (top)**: R1 predicado de purge errado apaga prova (RF30) — mitigação A2 (guarda no banco) + dry-run default + run auditado; R2 dono da função SECURITY DEFINER vira superuser permanente no on-prem atual — mitigação EXECUTE restrito + separação de roles como pré-condição de deploy (PRE-06); R3 ordem binário/banco deixa dangling pointer ou órfão de FS — mitigação §4.4 + spike S3; R4 erasure por soft-delete vaza por referência (ADENDO-03) — mitigação §5 (purge físico é o único completion); R5 confirmação dupla mal escopada trava o agendamento ou vira teatro — DV-2 no PRD.
- **Premissas**: PRE-01..07 (§8), todas inferidas com parada; divergências DV-1..DV-5 (§8).
- **Fontes**: §9 (internas com arquivo:linha medidas em 2026-12-15; 2 externas verificadas por fetch em 2026-12-15 — PostgreSQL CREATE FUNCTION e texto integral da LGPD).
- **HITL pendente**: aprovação humana do PRD §16 (campos Decisor/Aprovador/Data são do PM — **em branco** por desenho: engineer não aprova); autorização do spike S1–S3; decisão owner/DPO sobre base legal LGPD e destino de `client_ip`/status `ERASED` (DV-3); confirmação de PRE-01 (piso 7 anos) e do escopo da confirmação dupla (DV-2).
- **Recomendação em 3 linhas**: Adotar **A2** (SECURITY DEFINER guardada + DISABLE em janela auditada, fallback A1 pelo spike S1) com job e política no módulo **`audit`** (J1), `@Scheduled` single-instance dry-run-first, apagando binários→documents→`acl_audit_*`→`audit_event` em lotes idempotentes retomáveis. Política por tipo **bloqueia** purge (piso CHECK de 7 anos inegociável, §7); anonimização = tombstone de `app_user` com trilha intacta — nunca mutar ator, nunca confundir soft-delete com erasure (ADENDO-03). A3-runbook só como break-glass; spike S1–S3 de 4h fecha a única incógnita real antes dos ADRs (a)/(b).

> §16 do futuro PRD permanece **em branco** até o humano preencher veredito+data (INV-3 do harness-prd).
> Este parecer é anexo técnico: não preenche §16, não cria ADR-INDEX/ADR e não autoriza código.
