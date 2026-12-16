# SPEC — ADR-001: Politica de retencao, legal hold e purge auditado (C-11)

> **Unidade**: ADR (sdd-compiler v2, modo `spec-from-adr`). Sem `PLAN.md` — o ADR ja e o plano.
> **Fonte**: `.spec/prd/prd-retencao-lgpd/ADRs/ADR-001-politica-purge/ADR.md` (status accepted, emendas E1-E7 incorporadas)
> **Insumos**: `PRD.md` aprovado em 2026-12-15 (RF-01..RF-04, RF-06..RF-09, PRE-02/PRE-03/PRE-06, Q-01/Q-03/Q-04/Q-05/Q-06, §16), `RESEARCH.md` (A2 primario, A1 fallback, J1), `SPIKE.md` S1-S3 (GO condicionado B1-B4)
> **Escopo desta SPEC**: somente a politica de retencao, o legal hold e o purge em lotes auditado do modulo `audit` (incluindo as portas `document/api` e `access-control/api` e a segunda funcao guardada, entregue aqui e consumida pelo ADR-002). Anonimizacao LGPD/tombstone/`client_ip` em uso e do ADR-002.
> **Regras da casa**: Java 21 / Spring Boot 4.1.1, sem Lombok, sem `@Autowired` em campo (construtor), Tomcat, `ddl-auto=none`, Flyway dono do schema. Nenhum cutoff e calculado em Java: `now()` e a aritmetica de intervalo sao sempre SQL (a guarda mora no banco — e isto que separa A2 de A1).

## 1. Architecture Decision Records (ADRs)

Esta SPEC especifica **uma** decisao — a do ADR-001. Detalhe e alternativas rejeitadas vivem no ADR; aqui ficam as decisoes congeladas que viram requisito, mais os congelamentos de implementacao que o ADR deixou parametrico (marcados **[SPEC]**).

| ADR | Decisao (congelada) | Origem no ADR-001 |
|---|---|---|
| ADR-001 D1 | Politica por tipo documental com fallback global: escopos `GLOBAL`/`TENANT`/`TYPE`, precedencia `TYPE > TENANT > GLOBAL`; trilhas resolvem `TENANT > GLOBAL` por `company_id` (**`TYPE` so em `documents`** — trilhas nao tem `document_type_id`); sem linha habilitada aplicavel = **nada elegivel** (fail-closed), excecao unica: lixeira sem politica usa default de **30 dias** | §2 D1, §3.1, §3.3 |
| ADR-001 D2 | `legal_hold` por recurso/tipo/tenant, `reason` obrigatorio (`BTRIM(reason) <> ''`), ativo = `released_at IS NULL AND (expires_at IS NULL OR expires_at > now())`; hold de tenant inteiro so `PLATFORM_ADMIN` | §2 D2, §3.1 |
| ADR-001 D3 | `retention_purge_run` e a propria trilha da execucao: linha `RUNNING` gravada e **commitada ANTES** da janela, em **tx propria**; fechamento (`COMPLETED`/`FAILED`/`REJECTED`) em tx nova; **sem escrever em `audit_event` dentro da janela** | §2 D3, §3.1, §3.2 |
| ADR-001 D4 | Mecanismo **A2**: funcoes `SECURITY DEFINER` guardadas com o predicado de elegibilidade **dentro da funcao** (piso + politica resolvida `TENANT>GLOBAL` + sem hold) + `DISABLE/ENABLE TRIGGER` em janela por lote; fallback **A1** nomeado so se o IT real reprovar a funcao (downgrade registrado, nunca silencioso) | §2 D4, §3.2, §5 |
| ADR-001 D4/B1-E1 | **Tripé de papeis**: (i) executor do `DISABLE` = **owner de `audit_event`** (`atlas_ecm`); (ii) **dono das funcoes** = papel **DBA dedicado sem REVOKE** (`GRANT DELETE, UPDATE` so a ele) — **nunca o owner sob REVOKE**; (iii) **chamador** = role do job `retention_job` com `GRANT EXECUTE` minimo, `REVOKE ALL` de `PUBLIC`, `search_path` fixo `public, pg_temp` | §3.2, §6 B1 |
| ADR-001 [SPEC] | **Congelamento do chamador (desvio nomeado da coreografia do spike v4)**: hoje existe **um unico** `spring.datasource.username` (`atlas_ecm`, `application.properties:10`) e **dois datasources nao existem**. Congela-se: a aplicacao conecta como `atlas_ecm` (**owner** = executor do `DISABLE`) e e **tambem chamadora** da funcao via `GRANT EXECUTE` minimo que a migration concede ao `current_user` (precedente do REVOKE dinamico de `V20261217001:129-130`); o **dono da funcao continua ≠ chamador** (papel DBA, passo de deploy obrigatorio — §5.3). O papel `retention_job` e o chamador **nominal**: existe como grantee de `EXECUTE` e e provado no IT (§5.3/§9), mas nenhum datasource conecta com ele nesta onda. Flexivel: nomes dos papeis. Congelado: `dono ≠ sob-REVOKE`, `EXECUTE` minimo, janela por lote | §3.2 B1; `application.properties:10`; SPIKE §2.3 v3/v4 |
| ADR-001 D5 | **Piso de 7 anos inegociavel**: politica so **bloqueia/estende** a trilha (`retention_until` do CHECK intocado); **encurtar** vale so para `documents`/lixeira (`deleted_at + intervalo`, default 30d) | §2 D5, §3.3 |
| ADR-001 D6 | Ordem congelada por lote: **binarios → documents(+versoes/locks) → acl_audit_* → audit_event**; lotes keyset `(retention_until, event_id)`, idempotentes e retomaveis; `pg_try_advisory_lock` single-run; janela dangling B4 contabilizada em `counts` e **nunca** termina sem proximo run agendado | §2 D6, §3.4 |
| ADR-001 D7/D8 | **J1**: scheduler + servico no modulo `audit`; construcao por `@Value` + `application.properties` (precedente `OutboxRelayScheduler` — **nenhum `@ConfigurationProperties`** no platform); `@Scheduled` `fixedDelay`, `atlas.retention.enabled` default **`false`**, `atlas.retention.dry-run` default **`true`**, `atlas.retention.batch-size` default `500`, `atlas.retention.poll-interval-ms` default `3600000` **[SPEC]**; endpoint manual de confirmacao dupla com o codigo novo **`RETENTION_PURGE`** (29o do `PermissionCatalog`, conjunto `all` = PLATFORM_ADMIN+COMPANY_ADMIN; `AUDIT_READ` nao autoriza escrita destrutiva) | §2 D7/D8, §3.5 |
| ADR-001 D9 | `acl_audit_*` **sem trigger/REVOKE novo** nesta onda (divida DV-4 registrada); purge pela mesma disciplina de janela via porta estreita | §2 D9, §3.6, §6 |
| ADR-001 E5 | Fronteira de tx das portas: `document/api` e `access-control/api` executam **um lote por tx curta propria** (`Propagation.REQUIRES_NEW` por lote, nunca a tx ambiente do run). O precedente `AuditRecorderImpl` (`REQUIRED`, nao-destrutivo) **nao** se aplica aqui. Fronteira da linha de run: `RetentionRunPort` (`audit/api`) e o unico caminho de leitura/escrita em `retention_purge_run` [SPEC, D-B] | §3.6 |
| ADR-001 E6/E7 | ITs em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/retention/` (desvio de §8 do rascunho: `it/retention/`, nao `it/audit/`); a segunda funcao `erase_audit_client_ip_batch` nasce **na mesma migration** `V20261218001` (dominio `audit`) — nenhum arquivo compartilhado com o ADR-002 | §8, §9 |

## 2. Domain Context, Tenant Strategy & Provisioning

- **Bounded Context**: `audit` (existente do C-10) — dono da politica, do hold, do scheduler e do endpoint manual. Portas estreitas em `document/api` e `access-control/api`; `identity/api` (ADR-002) consome `RetentionRunPort` (`audit/api`, D-B) **sem** depender de `audit/impl`. Nenhum contexto novo (J2/J3 rejeitados).
- **System Type**: monolito modular (Spring Boot) + PostgreSQL via Flyway. `@Scheduled` single-instance + advisory lock; Quartz fora (0 deps, Q-06).
- **Tenant Strategy**: `company_id` presente nas 3 tabelas novas (FK `REFERENCES company(id) ON DELETE RESTRICT`); `retention_policy.company_id` NULL = escopo global. O run do scheduler e **global** (`company_id` NULL, sem `CompanyContext` — caminho explicito, nunca inventado); runs manuais nascem do `CompanyContext`. Recurso de outro tenant ⇒ **404 anti-oracle**. **[SPEC, D-A] `company_id` NULL em `retention_purge_run` e sobrecarregado**: scheduler-global **e** runs `ERASURE` (ADR-002) gravam `company_id = NULL`; a discriminacao e sempre por `counts.run_kind` (`PURGE`|`ERASURE`), nunca pelo NULL isolado — regra de lookup congelada no §5.4/§8.1.
- **Tenant Provisioning**: **sem mudanca** no onboarding. Empresa nova nasce **sem politica** (fail-closed: nada elegivel ate existir linha `GLOBAL`/`TENANT` habilitada — exceto o default de lixeira de 30d) e sem holds.
- **Tenant Lifecycle**: purge de tenant/`company` e `folders` **fora** (§11); `audit_event` nunca apaga `company` (FK RESTRICT + escopo do purge e linha-a-linha vencida).

## 3. Identity & Access Management (IAM)

- **Identity Provider**: inalterado (JWT RS256 local existente). Corte por tenant via `CompanyContext` (`br.com.fusionlf.atlas.ecm.impl.context.CompanyContext`, ThreadLocal; papeis em `getCurrentRoles()`).
- **Codigo novo `RETENTION_PURGE` (29o)**: entrada no `PermissionCatalog` (`backend/security/impl/.../permission/PermissionCatalog.java`, apos `AUDIT_READ:137`) no conjunto `all` (`PLATFORM_ADMIN` + `COMPANY_ADMIN`). O catalogo e **em memoria** (codigo → papeis): nenhuma linha de seed em banco e necessaria alem dos papeis `PLATFORM_ADMIN`/`COMPANY_ADMIN` ja existentes; o `PermissionInterceptor` resolve a autorizacao sem mudanca. `PermissionCatalogTest` passa de 28 → 29 codigos nos dois asserts de tamanho + assercao nova do 29o (RT-003).
- **RBAC Matrix** (deste ADR):

| Papel | Recurso | Pode | Nao pode | Escopo |
|---|---|---|---|---|
| Papel do job (`retention_job`, nominal) | funcoes guardadas | `EXECUTE` nas 2 funcoes | `SELECT/INSERT/UPDATE/DELETE` direto em `audit_event` | — |
| Papel DBA (`purge_dba`, dono das funcoes) | `audit_event` | `DELETE, UPDATE` **como dono da funcao** (so por dentro dela) | conectar-se como aplicacao; `EXECUTE` nao e concedido a ele | — (sem login; `NOLOGIN`) |
| `atlas_ecm` (datasource unico, owner) | `audit_event` + funcoes | `INSERT, SELECT` (C-10); `DISABLE/ENABLE TRIGGER` (owner); `EXECUTE` nas 2 funcoes (concedido pela migration) | `DELETE/UPDATE` direto fora da janela (`42501` — REVOKE dinamico do C-10 morde o owner nao-superuser) | tenant da linha |
| `COMPANY_ADMIN` com `RETENTION_PURGE` | API manual + holds direcionados | solicitar purge do proprio tenant; confirmar purge **alheio** do proprio tenant; colocar/liberar hold por recurso/tipo do proprio tenant | tenant-wide hold; run global; confirmar o proprio pedido; tocar tenant alheio (404) | proprio tenant |
| `PLATFORM_ADMIN` | tudo | run global; hold tenant-wide; qualquer tenant (via `companyId` explicito) | confirmar o proprio pedido (vale tambem p/ platform) | global |

- **Hold tenant-wide** (resource_type/resource_id/document_type_id todos NULL): so `PLATFORM_ADMIN` coloca **e** libera; `COMPANY_ADMIN` ⇒ **403**. Hold direcionado (qualquer alvo preenchido): `COMPANY_ADMIN` do tenant dono ou `PLATFORM_ADMIN`. Alvo de outro tenant por nao-platform ⇒ **404**.

## 4. Security, Key Management (KMS) & Disaster Recovery

- **Key Management**: N/A — nenhum segredo/chave/certificado novo (a guarda e do banco + funcao filtrada, nao criptografica). O `confirmation_hash` e SHA-256 de contagens (integridade da confirmacao), nao segredo.
- **Segredos em log**: proibido logar `payload`/contagens sensiveis alem das contagens agregadas do run; `details` das acoes novas (`RETENTION_PURGE_*`, `LEGAL_HOLD_*`) anti-PII como no C-10 (sem `email/name/path/password/secret/token/payload`).
- **Backup & Disaster Recovery**: sem mudanca no mecanismo (backup/PITR existentes). **Congelado operacionalmente**: `atlas.retention.enabled=true` em producao so apos backup verificado — o purge e irreversivel por desenho; o runbook (`docs/onprem.md`, §14) registra a exigencia junto do passo DBA.
- **RTO/RPO**: herdados da infraestrutura vigente (nenhum objetivo novo).

## 5. Data Model & Concurrency

### 5.1 ERD

```mermaid
erDiagram
    company ||--o{ retention_policy : "company_id FK ON DELETE RESTRICT (NULL=GLOBAL)"
    company ||--o{ legal_hold : "company_id FK ON DELETE RESTRICT"
    company ||--o{ retention_purge_run : "company_id FK ON DELETE RESTRICT (NULL=run global ou ERASURE; discrimina por counts.run_kind)"
    retention_policy {
        uuid policy_id PK "DEFAULT gen_random_uuid()"
        uuid company_id FK "NULL somente em GLOBAL"
        uuid document_type_id "NULL exceto escopo TYPE; sem FK (porta)"
        varchar scope "CHECK GLOBAL/TENANT/TYPE + CHECK de forma"
        interval retention_interval "CHECK > 0"
        boolean enabled "DEFAULT true"
        uuid created_by "trilha de autoria"
        timestamptz created_at "DEFAULT now()"
        uuid updated_by "trilha de autoria"
        timestamptz updated_at "DEFAULT now()"
    }
    legal_hold {
        uuid hold_id PK "DEFAULT gen_random_uuid()"
        uuid company_id FK "NOT NULL"
        varchar resource_type "NULL = sem recorte de recurso"
        uuid resource_id "NULL = hold amplo"
        uuid document_type_id "NULL = sem recorte por tipo"
        text reason "CHECK BTRIM(reason) <> ''"
        uuid placed_by "ator da requisicao"
        timestamptz placed_at "actor/time real"
        timestamptz expires_at "NULL = sem expiracao"
        timestamptz released_at "NULL = nao liberado"
        uuid released_by "quem liberou"
    }
    retention_purge_run {
        uuid run_id PK "DEFAULT gen_random_uuid()"
        uuid company_id FK "NULL = scheduler-global ou ERASURE (discrimina por counts.run_kind)"
        boolean dry_run "DEFAULT true"
        varchar status "CHECK RUNNING/COMPLETED/FAILED/REJECTED"
        uuid requested_by "1o admin (manual); NULL no scheduler"
        uuid approved_by "2o admin (manual); NULL no scheduler"
        char confirmation_hash "NULL ou 64 hex minusculos"
        jsonb counts "objeto; schema congelado em 5.4"
        timestamptz started_at "antes de qualquer DELETE/janela"
        timestamptz finished_at "NULL ate fechar"
    }
```

DDL congelado completo: ADR-001 §3.1 + §3.2 (funcoes) + indices minimos (`retention_policy (company_id, document_type_id, scope)`, `legal_hold (company_id, resource_type, resource_id)` + parcial de ativos, `retention_purge_run (started_at DESC)`), nomes `ck_*`/`fk_*`/`uq_*` proprios. **[SPEC] Unicidade congelada**: `uq_retention_policy_scope UNIQUE NULLS NOT DISTINCT (scope, company_id, document_type_id)` — um escopo, uma politica viva (a resolucao `ORDER BY` continua deterministica, mas a duplicata concorrente some no banco). `document_type_id` sem FK cruzada p/ metadata (porta da aplicacao, como os UUIDs de ator do C-10). Indice parcial de holds ativos: `... ON legal_hold(company_id) WHERE released_at IS NULL` (expiracao e dinamica — nao indexavel).

### 5.2 Concurrency & Consistency

| Operacao | Estrategia congelada | Motivo |
|---|---|---|
| Linha do run (`RUNNING`) | INSERT em **tx propria commitada** via `TransactionTemplate` com `PROPAGATION_REQUIRES_NEW` no orquestrador — **antes** de qualquer lote; nunca na tx da janela | Rollback da janela nunca apaga o proprio run (RF-SEC-16) |
| Lote `documents` | Porta `document/api` executa o lote em **tx `REQUIRES_NEW` propria** (bean da porta, fora do orquestrador) | Falha no passo N nao desfaz `< N` commitados (ADR §3.4) |
| Lote `acl_audit_*` | Porta `access-control/api` idem, `REQUIRES_NEW` por lote, child-first + `NOT EXISTS` | FK RESTRICT real (SPIKE S2) |
| Lote `audit_event` | `RetentionBatchExecutor` (bean separado, sem self-invocation) com `@Transactional(REQUIRES_NEW)`: `DISABLE TRIGGER trg_audit_event_append_only` → funcao guardada → `ENABLE TRIGGER` na **mesma tx**; excecao ⇒ rollback restaura linhas **e** trigger (DDL transacional, SPIKE §2.4) | Janela curta, falha-fechada |
| Fechamento do run | UPDATE (`COMPLETED`+contagens / `FAILED` / `REJECTED`) em **tx nova** (`TransactionTemplate` REQUIRES_NEW); `FAILED` grava `counts.failed_step` | A linha do run sobrevive a falha por construcao |
| Exclusao mutua | `pg_try_advisory_lock(hashtext('atlas.retention.purge'))` (chave unica congelada; session-level) numa **conexao dedicada so para o lock**, segurada por toda a execucao; lotes nas conexoes do pool, em sequencia estrita (lock-conn + 1 lote = pico de 2 conexoes — compativel com o pool=2 do perfil `it`) | Um run por vez; sem `SKIP LOCKED` (B2) |
| INSERT concorrente na janela | **Nao afetado** (o trigger so cobre UPDATE/DELETE; SPIKE §2.5) | Produtores nao param |
| Orquestrador | `RetentionPurgeService` **sem tx ambiente** (nenhum `@Transactional` de classe): toda escrita passa pelo template, pelo executor ou pelas portas | Nenhum `REQUIRES_NEW` e engolido por tx ambiente |
| `AuditRecorder` nos fluxos manuais | Chamadas **so fora da janela**, dentro da tx do run-row (pedido) ou do fechamento (confirmacao/recusa) ou na tx REQUIRED do `LegalHoldService`; o recorder e fail-closed sem tx (lanca `AuditUnavailableException`). **[SPEC, D-E] Runs com `company_id` NULL (scheduler-global e ERASURE) NAO emitem `audit_event` via `AuditRecorder` — a linha do run e a trilha**; literais do recorder so em purge manual tenant-scoped (pedido/confirmacao/recusa) e holds (contexto tenant presente) | Nunca escrever na trilha dentro da janela; run global/erasure sem tenant nao fabrica ator |

### 5.3 Tripé de papeis — coreografia congelada (IT + producao)

Congelado (ADR §3.2/§3.3, emenda E1; coreografia do chamador resolvida na linha [SPEC] do §1):

- **Migration `V20261218001`** (roda como o usuario Flyway): cria as funcao como esse usuario; `REVOKE ALL ON FUNCTION ... FROM PUBLIC` nas duas; `GRANT EXECUTE` ao `current_user` via bloco dinamico (precedente `V20261217001:129-130`); bloco guardado por `IF EXISTS(SELECT FROM pg_roles WHERE rolname='retention_job')` concede `EXECUTE` a `retention_job` (o papel pode nao existir sem `CREATEROLE` — provimento DBA, nunca aborta o Flyway); `REVOKE CREATE ON SCHEMA public FROM PUBLIC` em bloco guardado com `EXCEPTION WHEN insufficient_privilege THEN RAISE WARNING` (nunca silencioso em CI: o IT afirma `has_schema_privilege('retention_job','public','CREATE') = false`).
- **Passo DBA obrigatorio de deploy** (runbook `docs/onprem.md`, §14; a migration **sozinha nao** entrega a funcao pronta em mundo com separacao de roles): `CREATE ROLE purge_dba NOLOGIN; CREATE ROLE retention_job NOLOGIN;` (se ausentes) + `GRANT DELETE, UPDATE ON audit_event TO purge_dba; GRANT USAGE ON SCHEMA public TO purge_dba, retention_job; ALTER FUNCTION purge_audit_event_batch(int, uuid) OWNER TO purge_dba; ALTER FUNCTION erase_audit_client_ip_batch(uuid, uuid[], int) OWNER TO purge_dba; GRANT EXECUTE ... TO retention_job` (e ao usuario do datasource, se !== `current_user` da migration). **Modo de falha se omitido**: dono = `atlas_ecm` sob REVOKE ⇒ call falha `42501` **por dentro** (SPIKE v3) ⇒ run `FAILED` registrado — purge **negado**, nunca aberto. Dono sob REVOKE e proibido (§11).
- **Mundos**: (a) Testcontainers/on-prem superuser atual — o dono nasce `postgres`/superuser por acidente de ambiente e tudo funciona sem o passo DBA; (b) mundo separado — o passo DBA e parte da entrega. O IT prova os dois (tabela no §9).
- **Coreografia do IT** (congelada para o implementador nao inventar — `RetentionPurgeJobIT`, superuser `postgres` do `AbstractIT`): `@BeforeAll` cria `purge_dba`, `retention_job`, `atlas_ecm_app` (`NOLOGIN`), concede `GRANT DELETE, UPDATE ON audit_event TO purge_dba`, e faz `ALTER FUNCTION ... OWNER TO purge_dba` nas duas funcoes; cada cenario roda em tx com `SET LOCAL ROLE <papel>` (nunca `SET ROLE` generico solto): chamador nominal `retention_job` purga dentro da janela; chamador-real `atlas_ecm_app` (com `EXECUTE`, sem `DELETE`) purga dentro da janela — **prova do modelo (a)**; `DELETE` direto como `atlas_ecm_app`/`retention_job` fora da janela ⇒ `42501`; call com trigger `ENABLED` ⇒ `P0001`; sub-prova do modo de falha: `ALTER FUNCTION ... OWNER TO atlas_ecm_app` (papel **sem** grant de `DELETE`) ⇒ call `42501` por dentro. `@AfterAll` devolve o dono a `postgres` e derruba os papeis (o container e compartilhado entre ITs).

### 5.4 `counts` JSONB — schema congelado

Objeto JSONB; chaves numericas sao `long`; `run_kind`/`subject_user_id`/`failed_step`/`rejection_reason` sao string ou null; `confirmed_snapshot` e objeto aninhado (contagens do dry-run confirmado, gravado antes de sobrescrever com as contagens reais). **Nenhum cursor e persistido**: a retomada recomputa da linha mais antiga (keyset deterministico, ADR §3.4) — idempotencia sem estado escondido.

**[SPEC, D-A] Extensibilidade congelada sem coluna nova**: o ADR-001 congelou 3 tabelas **sem** coluna de run-kind; a discriminacao `PURGE`|`ERASURE` mora **dentro** do `counts` JSONB — `run_kind` sempre presente + `subject_user_id` (string, so em `ERASURE`) + `client_ip_erased` (numerica, permanente). Nenhuma coluna nova entra em `V20261218001` por isto; o schema abaixo e o contrato completo que o `RetentionRunPort` (§5.5) escreve/le.

| Chave | Tipo | Significado |
|---|---|---|
| `run_kind` | string | `PURGE` (default desta SPEC) \| `ERASURE` (ADR-002) — discriminador unico quando `company_id` e NULL (§5.4/D-A) |
| `subject_user_id` | string\|null | UUID do sujeito apagado; presente **somente** em runs `ERASURE` (ausente/null em `PURGE`) |
| `client_ip_erased` | long | linhas com `client_ip` nulificado via `erase_audit_client_ip_batch`; permanente no schema (0 em purge puro) |
| `binaries_deleted` | long | blobs **efetivamente** apagados via `ContentStorage.delete` (distintos; so conta delecao real — §5.5/D-D) |
| `documents_deleted` | long | linhas `documents` apagadas |
| `document_versions_deleted` | long | linhas `document_versions` apagadas |
| `document_locks_deleted` | long | linhas `document_lock` apagadas |
| `contents_deleted` | long | linhas `contents` apagadas **somente** quando `ref_count == 0` **e** sem versao restante referenciando `(company_id, content_hash)` (§5.5/D-D) |
| `acl_audit_events_deleted` | long | linhas `acl_audit_event` apagadas |
| `acl_audit_operations_deleted` | long | linhas `acl_audit_operation` apagadas |
| `audit_events_deleted` | long | linhas `audit_event` apagadas pela funcao guardada |
| `dangling_pending` | long | janela B4 aberta no fechamento (definicao operacional abaixo) |
| `batches_completed` | long | lotes commitados neste run |
| `failed_step` | string\|null | `DOCUMENTS`/`ACL`/`AUDIT_EVENT`/`DRY_RUN`/`CLIENT_IP` quando `FAILED` (`CLIENT_IP` cobre a retomada de erasure — §7.2/§8.1) |
| `rejection_reason` | string\|null | `HASH_MISMATCH`/`SAME_ADMIN` quando `REJECTED` |
| `confirmed_snapshot` | objeto\|null | contagens do dry-run ligadas ao `confirmation_hash` |

**`dangling_pending` (definicao operacional congelada)**: no fechamento de um run `FAILED` no passo de documentos, o orquestrador consulta `DocumentPurgePort.countDanglingBlobs(companyId)` — versoes de documentos **elegiveis** (linhas ainda vivas pos-rollback) cujo blob esta ausente (`ContentStorage.exists = false`). Num run `COMPLETED`, vale `0` por construcao (o conjunto elegivel esvaziou). A falha tipica (blob apagado, tx revertida) e re-convergida idempotentemente no proximo run (`deleteIfExists`), fechando a janela.

**Chaves de erasure toleradas (congelado, D-A)**: o assert "rejeita chave de `counts` desconhecida" (§7.3) aceita, alem das chaves acima, exatamente o conjunto de erasure enumerado no SPEC-002 §6.4 — `client_ip_erased`, `run_kind`, `subject_user_id`, `by_actor_user_id`, `by_actor_company_user_id`, `ip_rows`, `memberships`. Qualquer outra chave continua rejeitada. Sem esta emenda, o caminho `ERASURE` seria reprovado pelo proprio assert de fechamento de `PURGE`.

**Canonizacao do `confirmation_hash` por-kind (congelado, D-A)**: ambas as kinds gravam na coluna `confirmation_hash`, mas o canonico e **por-kind** — `PURGE` canoniza sobre as 8 chaves numericas de purge (§5.5); `ERASURE` canoniza sobre o conjunto de chaves definido pelo SPEC-002 (§6.4 dele). Nunca misturar conjuntos: um hash `PURGE` nao valida um run `ERASURE` e vice-versa.

**Retomada de `FAILED` (congelado, D-A)**: terminais `COMPLETED`/`REJECTED` ⇒ confirmacao nova = **409** (imutaveis). `FAILED` e retomavel pelo endpoint `confirm` (mesmo `runId`, **mesmo** hash) **somente** quando `counts.failed_step` constar do conjunto retomavel definido no SPEC-002 — hoje o unico caminho congelado e `failed_step=CLIENT_IP` (retomar a janela de IP restante, com revalidacao do hash sobre o remanescente). `FAILED` em qualquer outro passo nao e retomavel por confirm: exige run novo.

**`dry_run` flip (congelado, D-A)**: no confirm feliz, o fechamento da execucao vira `dry_run=false` **na mesma tx de fechamento** que grava as contagens reais; `REJECTED` **nao** vira o flip (segue `true` — nada executou). O flip nunca e um UPDATE orfao separado das contagens.

**Discriminacao e lookup com `company_id` NULL (congelado, D-A)**: runs `ERASURE` gravam `company_id = NULL` (sem tenant dono) e sao discriminados por `counts.run_kind = 'ERASURE'`; scheduler-global tambem e NULL com `run_kind = 'PURGE'`. Regra de lookup congelada: o endpoint de confirmacao valida **`run_kind` + `subject_user_id`**, **nunca** a regra de 404-por-`company` para runs `ERASURE` (a regra 404 de tenant so vale para `PURGE` tenant-scoped/global do §8.1). Runs conhecidos so pelo NULL sem `run_kind` nao deviam existir — `run_kind` ausente em run nao-legado e erro de integridade (§7.3).

### 5.5 Classes congeladas (nomes + pacotes exatos)

| Artefato | Pacote / classe | Notas |
|---|---|---|
| `RetentionScope` | `audit/api/.../audit/api/domain/RetentionScope.java` | enum `GLOBAL, TENANT, TYPE` (um enum por arquivo) |
| `RunStatus` | `audit/api/.../audit/api/domain/RunStatus.java` | enum `RUNNING, COMPLETED, FAILED, REJECTED` |
| `RunKind` | `audit/api/.../audit/api/domain/RunKind.java` | **[SPEC, D-A]** enum `PURGE, ERASURE` — espelha `counts.run_kind`; um enum por arquivo |
| `AuditAction` (+5 literais) | `audit/api/.../audit/api/domain/AuditAction.java` | literais novos **somente**: `RETENTION_PURGE_REQUESTED`, `RETENTION_PURGE_CONFIRMED`, `RETENTION_PURGE_REJECTED`, `LEGAL_HOLD_PLACED`, `LEGAL_HOLD_RELEASED` — a execucao em si **nao** e `AuditAction` (a linha do run e a trilha) |
| `LegalHoldService` + `LegalHoldPlaceCommand` + `LegalHoldView` | `audit/api/.../audit/api/service/` | metodos: `place(UUID companyId, String resourceType, UUID resourceId, UUID documentTypeId, String reason, OffsetDateTime expiresAt)`, `release(UUID holdId)`; autorizacao e o corte tenant-wide moram no impl |
| `RetentionPurgeService` + `RetentionPurgeRequest` + `RetentionPurgeRunView` | `audit/api/.../audit/api/service/` | metodos **congelados**: `UUID requestManualPurge(RetentionPurgeRequest request)`, `RetentionPurgeRunView confirmManualPurge(UUID runId, String confirmationHash)`, `void runScheduledOnce()`; delega todo trafego de linha de run ao `RetentionRunPort` abaixo (nunca escreve `retention_purge_run` direto) |
| `RetentionRunPort` + `RetentionRunView` | `audit/api/.../audit/api/service/` | **[SPEC, D-B] porta estreita nova** — contrato congelado logo abaixo (assinaturas literais); `identity/api` (ADR-002) consome esta porta + `AuditErasurePort`; a porta **nao** grava nada em `audit_event` por si (D-E) |
| Excecoes | `audit/api/.../audit/api/exception/` | `RetentionPurgeRejectedException` (com `Reason{HASH_MISMATCH→422, SAME_ADMIN→403, ALREADY_TERMINAL→409, RUN_IN_PROGRESS→409}`), `RetentionPurgeExecutionException` (falha de execucao pos-`FAILED` registrado → 500), `LegalHoldException` (com `Reason{TENANT_WIDE_REQUIRES_PLATFORM_ADMIN→403, CROSS_TENANT→404, ALREADY_RELEASED→409, EXPIRES_AT_NOT_FUTURE→422}`) |
| `DocumentPurgePort` + `DocumentPurgeResult` | `document/api/.../document/api/port/` | `purgeDeletedBatch(OffsetDateTime now, UUID companyId, int batchLimit)`, `countPurgable(OffsetDateTime now, UUID companyId)`, `countDanglingBlobs(UUID companyId)`; record `DocumentPurgeResult(documentsDeleted, versionsDeleted, locksDeleted, contentsDeleted, binariesDeleted)` — `companyId` null = global |
| `AclAuditPurgePort` + `AclAuditPurgeResult` | `access-control/api/.../accesscontrol/api/service/` | `purgeExpiredBatch(OffsetDateTime now, UUID companyId, int batchLimit)`, `countExpirable(OffsetDateTime now, UUID companyId)`; record `AclAuditPurgeResult(eventsDeleted, operationsDeleted)` |
| Entidades | `audit/impl/.../audit/impl/entity/` | `RetentionPolicyEntity`, `LegalHoldEntity`, `RetentionPurgeRunEntity` — standalone como `AuditEventEntity` (PKs nomeadas `policy_id/hold_id/run_id` ≠ `id` do `BaseEntity`; **sem** `@GeneratedValue`: o servico gera o UUID, precedente C-10) |
| `retentionInterval` | `RetentionPolicyEntity` | `java.time.Duration` com `@Column(columnDefinition="INTERVAL")` **[SPEC]** — semear em dias (`INTERVAL '4000 days'`) p/ nao depender de conversao ano→dia do Hibernate (risco no §12); comparacoes sempre em SQL |
| `counts` | `RetentionPurgeRunEntity` | `Map<String, Object>` + `@JdbcTypeCode(SqlTypes.JSON)` (precedente `details`/`subjectMetadata`) |
| Repositorios JPA | `audit/impl/.../audit/impl/repository/` | `RetentionPolicyRepository`, `LegalHoldRepository`, `RetentionPurgeRunRepository` estendem `AbstractRepository` |
| `AuditEventPurgeRepository` | `audit/impl/.../audit/impl/repository/` | gateway `JdbcTemplate` **purpose-built** (nao-JPA): `purgeAuditEventBatch(int)` (global), `purgeAuditEventBatch(int, UUID companyId)`, `countEligibleAuditEvents(UUID companyId)` (espelho do predicado §3.3 — dry-run), `eraseAuditClientIpBatch(UUID actorUserId, UUID[] actorCompanyUserIds, int batchLimit)` via `createArrayOf("uuid", ...)` |
| `RetentionBatchExecutor` | `audit/impl/.../audit/impl/service/` | `@Component`; `@Transactional(REQUIRES_NEW) long purgeAuditBatchWindow(int batchLimit, UUID companyId)` = DISABLE → gateway → ENABLE na mesma tx; **[SPEC, D-C]** + `@Transactional(REQUIRES_NEW) long eraseAuditIpWindow(UUID actorUserId, UUID[] companyUserIds)` (contrato abaixo) |
| `RetentionPurgeServiceImpl` | `audit/impl/.../audit/impl/service/` | orquestrador **sem** tx ambiente; `TransactionTemplate(REQUIRES_NEW)` p/ linhas de run; injeta `Clock`, `DataSource`, portas, gateway, executor, `AuditRecorder` |
| `LegalHoldServiceImpl` | `audit/impl/.../audit/impl/service/` | `@Transactional` REQUIRED nos metodos (recorder participa da mesma tx) |
| `RetentionPurgeScheduler` + `RetentionPurgeConfiguration` | `audit/impl/.../audit/impl/service/` + `audit/impl/.../audit/impl/` | espelho do precedente `OutboxRelayScheduler`/`OutboxRelayConfiguration`: scheduler **sem** `@Component`, registrado como `@Bean` com `@Value` (`atlas.retention.enabled:false`, `atlas.retention.poll-interval-ms:3600000` via `fixedDelayString`, `dry-run:true`, `batch-size:500`) |
| `DocumentPurgePortImpl` | `document/impl/.../document/impl/service/` | `@Transactional(REQUIRES_NEW)` no lote |
| `AclAuditPurgePortImpl` | `access-control/impl/.../accesscontrol/impl/service/` | `@Transactional(REQUIRES_NEW)` no lote |
| Controllers + DTOs | `audit/web/internal/.../audit/web/internal/{controller,dto}/` | `RetentionPurgeController` (`/internal/audit/retention`), `LegalHoldController` (`/internal/audit/legal-holds`) — ver §8.1 p/ rotas |

**`RetentionPolicyService`: NAO criado [SPEC].** A resolucao de politica e SQL (funcao da trilha + espelhos nas portas); CRUD de politica **esta fora desta onda** (politicas nascem por SQL/seed — §11); `RetentionPolicyRepository` existe para leitura/seed dos ITs e do futuro admin. Criar um servico de CRUD agora seria superficie sem requisito.

**`RetentionRunPort` — contrato congelado [SPEC, D-B]** (`audit/api/.../audit/api/service/RetentionRunPort.java`; nome e metodos literais — as tasks LG/ADR-002 citam exatamente esta superficie):

```java
UUID createRun(RunKind runKind, UUID companyId, boolean dryRun,
               UUID requestedBy, String confirmationHash, Map<String, Object> counts);
void completeRun(UUID runId, UUID approvedBy, Map<String, Object> counts);
void failRun(UUID runId, UUID approvedBy, String failedStep, String reason, Map<String, Object> counts);
void rejectRun(UUID runId, String reason);
Optional<RetentionRunView> findRun(UUID runId);
```

- `createRun`: tx **propria commitada** (`REQUIRES_NEW` no impl, status `RUNNING`); `counts` ja nasce com `run_kind` (+ `subject_user_id` em `ERASURE`). Retorna o `runId` gerado. E o **unico** caminho de INSERT em `retention_purge_run` — `RetentionPurgeServiceImpl` delega; `identity/api` (ADR-002) consome a mesma porta.
- `completeRun`: tx nova; grava `approved_by` + contagens finais (com `confirmed_snapshot=true` quando `ERASURE`) + `finished_at`; o flip `dry_run=false` nos transitions terminais mora aqui (D-A) — nunca um UPDATE orfao.
- `failRun`: tx nova; grava `approved_by` + status `FAILED` + `counts.failed_step` ∈ {`DOCUMENTS`,`ACL`,`AUDIT_EVENT`,`DRY_RUN`,`CLIENT_IP`} + `reason` (nunca stack/log sensivel — §4) + os `counts` de progresso recebidos (para `ERASURE`/`CLIENT_IP`: `client_ip_erased` acumulado + `confirmed_snapshot=true`; o flip `dry_run=false` tambem mora aqui, senao o resume rejeita pela aritmetica D-D do ADR-002).
- `rejectRun`: tx nova; status `REJECTED` + `counts.rejection_reason` (`HASH_MISMATCH`|`SAME_ADMIN`); sem flip de `dry_run`.
- `findRun`: leitura (`REQUIRED`, sem escrita); `Optional.empty()` = runId inexistente (o chamador decide 404/422 — a porta nao conhece tenant).
- `RetentionRunView` (record, `audit/api`): `(UUID runId, RunKind runKind, RunStatus status, boolean dryRun, UUID companyId, String confirmationHash, Map<String,Object> counts, UUID requestedBy, UUID approvedBy, OffsetDateTime startedAt, OffsetDateTime finishedAt)`. `runKind` e derivado de `counts.run_kind` — nao ha coluna; `companyId == null` sem `runKind` e impossivel por construcao (toda linha nasce via `createRun`).
- A porta **nao** emite `audit_event` (D-E): quem chama decide os literais do recorder — e so para purge manual tenant-scoped; runs globais/`ERASURE` nao emitem nada por esta porta.

**`eraseAuditIpWindow` — contrato congelado [SPEC, D-C]** (`RetentionBatchExecutor`, bean separado):

```java
@Transactional(propagation = Propagation.REQUIRES_NEW)
long eraseAuditIpWindow(UUID actorUserId, UUID[] companyUserIds)
```

- Mesma chave de advisory lock do purge — `hashtext('atlas.retention.purge')` — numa **conexao dedicada** segurada pelo chamador (§5.2): janela de IP e janela de purge **nunca** correm juntas. Falha de aquisicao do lock ⇒ `failRun(..., CLIENT_IP, ...)`/skip com excecao tipada (`RetentionPurgeExecutionException`), **nunca** uma segunda janela concorrente.
- Internamente fatia em lotes de `atlas.retention.batch-size` ate esgotar o predicado e retorna o **total** apagado (o gateway `eraseAuditClientIpBatch` ja esta congelado e nao muda).
- Cada lote = DISABLE → funcao → ENABLE na mesma tx `REQUIRES_NEW` (mesma disciplina do `purgeAuditBatchWindow`); excecao ⇒ rollback do lote, linhas+trigger intactos.

**Assinaturas SQL congeladas** (migration `V20261218001`; corpos na forma B2/B3 — dois statements separados, `array_agg` materializado, sem lock de linha, sem CTE `USING`; `search_path` fixo `public, pg_temp`):

```sql
CREATE FUNCTION purge_audit_event_batch(p_batch_limit int, p_company_id uuid DEFAULT NULL)
  RETURNS bigint LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp;
-- predicado: retention_until <= clock_timestamp()
--   AND occurred_at + COALESCE(<TENANT>GLOBAL resolvido por company_id>, INTERVAL '7 years') <= clock_timestamp()
--   AND (p_company_id IS NULL OR e.company_id = p_company_id)
--   AND NOT EXISTS (hold ativo AUDIT_EVENT do evento OU hold tenant-wide do tenant)
-- ORDER BY retention_until, event_id LIMIT p_batch_limit -> DELETE em statement separado; retorna ROW_COUNT

CREATE FUNCTION erase_audit_client_ip_batch(p_actor_user_id uuid, p_actor_company_user_ids uuid[], p_batch_limit int)
  RETURNS bigint LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp;
-- predicado: client_ip IS NOT NULL AND (actor_user_id = p_actor_user_id OR actor_company_user_id = ANY(p_actor_company_user_ids))
-- UPDATE SET client_ip = NULL; MESMA forma de 2 statements; SO muda dentro da janela (DISABLE) **[SPEC: sem gate de
-- retention/hold nesta SPEC — semantica de uso e do ADR-002; aqui entregam-se funcao + prova de janela (g)]**
```

**[SPEC] Completude de assinatura nomeada**: o ADR §3.4 passo 4 exige purge da trilha "por tenant ou global paginado"; por isso `purge_audit_event_batch` ganha `p_company_id uuid DEFAULT NULL` alem de `p_batch_limit` — completar o parametro e congelamento de SPEC, nao mudanca de decisao (o corpo/predicado do §3.2 permanecem verbatim). Se o revisor do ADR preferir a forma de 1 parametro, o preco e documentado: runs manuais de tenant nao podem usar a funcao sem vazar escopo.

**[SPEC, D-C] Desvio de assinatura nomeado — `eraseAuditIpWindow` (array) vs. forma singular do ADR**: o ADR §3.4 descreve a segunda funcao com parametro singular de ator; esta SPEC congela `UUID[] companyUserIds` (array) espelhando `p_actor_company_user_ids uuid[]` da funcao SQL congelada logo acima e o `createArrayOf("uuid", ...)` do gateway — um ator global pode pertencer a N memberships e o predicado e `actor_company_user_id = ANY(...)`. Completar singular→array e congelamento de SPEC (mesma classe do desvio `p_company_id` acima), nao mudanca de decisao: o predicado, a janela e o retorno total nao mudam.

**Ordem interna do lote de documentos (congelada, `DocumentPurgePortImpl`, uma tx/lote)**:

1. Seleciona ids elegiveis: `deleted_at IS NOT NULL AND deleted_at + <intervalo resolvido TYPE>TENANT>GLOBAL, default 30d> <= now AND NOT EXISTS hold ativo (DOCUMENT do id OU document_type_id do doc OU tenant-wide)`, keyset `(deleted_at, id)`, `LIMIT batch`.
2. **Nao decrementa `contents.ref_count` [SPEC, D-D]**: o soft-delete (`DocumentServiceImpl.delete`) ja decrementou uma vez por hash distinto ao sair da lixeira; decrementar de novo zeraria conteudo compartilhado com versao viva. O purge le `ref_count` como esta e decide pela existencia de versao restante (passo 3).
3. **Binario + linha `contents` por `(company_id, content_hash)` distinto dos documentos removidos [SPEC, D-D]**: para cada hash distinto, apaga o binario via `ContentStorage.delete(companyId, contents.storage_key)` — **sempre** a chave de `contents`, **nunca** a chave de versao — **e** apaga a linha `contents` **somente se** `ref_count == 0` **e** `NOT EXISTS` versao restante (qualquer documento, mesma `company_id`+`content_hash`) referenciando o hash. Se `ref_count > 0` **ou** restar versao: mantem binario **e** linha intactos. `binaries_deleted` conta **somente** delecoes reais (hashes cujo binario foi efetivamente apagado).
5. `UPDATE documents SET current_version_id = NULL` (FK RESTRICT deferrable, `V20260910003:68-71`) — **antes** de apagar versoes.
6. Apaga `document_lock` do lote (`base_version_id` RESTRICT, `V20261216001:8`) — **antes** das versoes (o `document_id` CASCADE da lock so fecha o resto).
7. Apaga `document_versions`, depois `documents`. Retorna as cinco contagens.

**[SPEC, D-D] Refinamento normativo do ADR-001 §3.4 passo 1**: a ordem "binarios antes das linhas" do ADR, lida sem o filtro de referencia, apagaria o blob compartilhado de um documento vivo. O refinamento congelado aqui — deletar binario+linha `contents` **somente** quando `ref_count == 0` **e** sem versao restante, pelo `storage_key` de `contents` — e registrado como refinamento normativo, nao correcao silenciosa; `binaries_deleted` conta apenas delecoes reais. (O mesmo hash em varias versoes do **mesmo** documento purgado conta uma unica vez — distinto por `(company_id, content_hash)`.)

**Ordem interna do lote ACL (congelada, `AclAuditPurgePortImpl`, uma tx/lote)**: seleciona eventos elegiveis (piso + `TENANT>GLOBAL` + sem hold `ACL_AUDIT_EVENT`/tenant-wide, keyset `(retention_until, event_id)`) → apaga eventos → apaga operacoes elegiveis **sem filhos restantes** (`NOT EXISTS` recomputado na mesma tx — recolhe operacoes cujo ultimo evento morreu neste ou em lote anterior) → retorna `(eventsDeleted, operationsDeleted)`.

**Predicados de hold por alvo (congelados)** — um hold bloqueia a linha se: **tenant-wide** (tres alvos NULL) do `company_id` da linha; **ou** `resource_type`+`resource_id` casam o alvo (`DOCUMENT`/`AUDIT_EVENT`/`ACL_AUDIT_EVENT`/`ACL_AUDIT_OPERATION`); **ou** `document_type_id` casa o tipo do documento (so em `documents`). Expirado/liberado nunca bloqueia. Espelhos SQL identicos na funcao, no gateway (`countEligibleAuditEvents`) e nas duas portas — obrigacao de paridade provada por IT (§9).

**Idempotencia**: `DELETE` ja purgado casa 0; reexecucao recomputa da linha mais antiga e converge (SPIKE S2); `ContentStorage.delete` em chave ausente e no-op (S3, `LocalFileSystemContentStorage:97` `deleteIfExists`).

### 5.6 Entidades JPA e `SchemaAlignmentTest` (adicoes exatas congeladas)

- As 3 entidades entram em `ENTITY_CLASSES` (`backend/bootstrap/.../schema/SchemaAlignmentTest.java`) e ganham entradas em `CRITICAL_COLUMNS`: `retention_policy → {policy_id, company_id, document_type_id, scope, retention_interval, enabled}`; `legal_hold → {hold_id, company_id, resource_type, resource_id, document_type_id, reason, placed_by, placed_at, expires_at, released_at, released_by}`; `retention_purge_run → {run_id, company_id, dry_run, status, requested_by, approved_by, confirmation_hash, counts, started_at, finished_at}`. Os tres nomes de tabela entram tambem no assert `containsAll` de tabelas migradas do mesmo teste. Nova assercao `assertJsonField(RetentionPurgeRunEntity.class, "counts")` (precedente `details`). Sem isso o teste passa **silencioso** sobre as tabelas novas (so varre `ENTITY_CLASSES`).
- `AuditEventEntity` e seu repositorio **intocados** (`AuditRecorderImpl`/`save`/`flush` seguem; os mutators lancam). Nenhuma entidade nova estende `BaseEntity` (PKs nomeadas; precedente C-10 §5.3).

## 6. Event Model, Integrations & Messaging Isolation

- **Nenhum** evento de dominio e publicado ou consumido por este ADR. O Event Registry e **N/A — sem barramento nesta decisao**: a trilha de execucao e a propria linha `retention_purge_run` (gravada antes, fora da janela); os 5 literais novos de `AuditAction` sao linhas de `audit_event` via recorder sincrono **fora** da janela — prova, nao distribuicao. Outbox C-08 intocado.
- **Integracoes**: `ContentStorage` (binarios, `document/api/port`), portas `DocumentPurgePort`/`AclAuditPurgePort` (destrutivas, `REQUIRES_NEW`), funcoes SQL da migration. `identity/api` **nao** e tocada nesta SPEC (so ADR-002).

## 7. Invariants & Property-Based Testing (PBT)

### 7.1 Entity Invariants

| Entidade | Propriedade (invariante) | Origem |
|---|---|---|
| `retention_policy` | forma do escopo por CHECK (`GLOBAL`⇒ambos NULL; `TENANT`⇒company NOT NULL, tipo NULL; `TYPE`⇒ambos NOT NULL); `retention_interval > 0`; uma linha viva por escopo (`uq_... NULLS NOT DISTINCT`) | ADR §3.1; [SPEC] unicidade |
| `legal_hold` | `reason` nao-branco; ativo = nao liberado e nao expirado; `company_id` NOT NULL (corte estrutural) | ADR §3.1 |
| `retention_purge_run` | `status IN (RUNNING, COMPLETED, FAILED, REJECTED)`; `confirmation_hash` NULL ou 64 hex; `counts` objeto; `started_at` sempre < primeiro DELETE do run | ADR §3.1/D3 |
| `audit_event` (consumida) | `retention_until = occurred_at + 7 years` intocado; fora da janela, mutacao ⇒ `42501`/`P0001` | ADR D5 |

### 7.2 Workflow & State Invariants

- **Piso**: linha da trilha dentro de 7 anos **nunca** purga, mesmo com politica curta; politica maior **trava** apos o vencimento da coluna — inclusive frente a lote montado com cutoff errado pelo chamador (a guarda e a funcao, nao o `WHERE` do job).
- **Janela**: `DISABLE` so existe dentro da tx do lote; excecao ⇒ rollback restaura linhas **e** trigger `ENABLED`, e o run e marcado `FAILED` em tx nova (a linha do run sobrevive a propria falha).
- **Fail-closed de politica**: sem `TENANT`/`GLOBAL` habilitada aplicavel, a trilha resolve o piso de 7 anos (nunca libera alem da coluna); `documents` sem politica do tipo cai no default de 30d da lixeira.
- **Confirmacao dupla**: pedido e confirmacao de **admins distintos**; o 2o confirma o `confirmation_hash` (SHA-256 hex do canonico `<company>;k=v;...` sobre as 8 chaves numericas ordenadas — §5.5/RT-007), nunca um clone editavel; recusa (hash errado / mesmo admin) ⇒ run `REJECTED` auditado e terminal.
- **Dry-run**: conta com **zero** DELETE e **zero** janela (sem `DISABLE`), com a **mesma** selecao do caminho real (espelhos SQL) — provado por paridade no IT.
- **Fechamento do manual**: no `confirm` feliz, as chaves numericas do `counts` sao **sobrescritas** pelas contagens reais (o snapshot confirmado fica em `confirmed_snapshot`); no `REJECTED`, valem as contagens dry do pedido + `rejection_reason`.
- **Retomada de `FAILED`**: `COMPLETED`/`REJECTED` sao terminais (reconfirmar ⇒ 409). `FAILED` so e retomavel via `confirm` (mesmo `runId`/hash) quando `failed_step` esta no conjunto retomavel do SPEC-002 — o unico passo congelado hoje e `CLIENT_IP` (revalidacao do hash sobre o IP restante, SPEC-002) **[SPEC, D-A]**.
- **Recorder global (D-E)**: runs com `company_id` NULL (scheduler-global e `ERASURE`) **nao** emitem `audit_event` via `AuditRecorder` — a linha do run (`RetentionRunPort`) e a trilha; literais do recorder so para purge manual tenant-scoped e holds.
- **Refcount (D-D)**: purge **nunca** decrementa `contents.ref_count` (o soft-delete ja o fez, uma vez por hash distinto); binario (`contents.storage_key`) + linha `contents` so somem com `ref_count == 0` **e** sem versao restante — `binaries_deleted` conta so delecoes reais.
- **Ordem e retomada**: binarios → documents → acl → audit; falha parcial nao desfaz lotes commitados; reexecucao converge sem duplicar nem apagar alem do elegivel.
- **Dangling B4**: entre o delete do binario e o da linha pode haver ponteiro pendente — observavel so mid-run; `load` nesse estado e `StorageInconsistent` transitorio; o run nunca termina sem proximo run agendado (o scheduler sempre reagenda por `fixedDelay`).

### 7.3 Generator Constraints (Testing Data)

| Campo | Tipo | Restricao | Objetivo PBT |
|---|---|---|---|
| `scope` × (`company_id`,`document_type_id`) | enum × UUIDs | 3 formas do CHECK | Qualquer forma invalida ⇒ erro de CHECK |
| `reason` | TEXT | nao-branco apos `BTRIM` | `''`/`'   '` ⇒ erro de CHECK |
| `retention_interval` | INTERVAL | `> 0` | zero/negativo ⇒ erro de CHECK |
| `confirmation_hash` | CHAR(64) | NULL ou `^[0-9a-f]{64}$` | hex invalido ⇒ erro de CHECK |
| `counts` | JSONB objeto | chaves do §5.4/PURGE + conjunto de erasure tolerado (§5.4, SPEC-002 §6.4) | chave fora de `PURGE ∪ ERASURE` ⇒ revisao reprova (assert no IT de fechamento); `run_kind` ausente ⇒ erro de integridade |

## 8. Functional Requirements & Core Journeys

```mermaid
journey
    title Purge auditado com confirmacao dupla
section Pedido
  Admin solicita purge manual (dry-run): 5: Admin
  Sistema grava run + hash das contagens: 5: Sistema
section Confirmacao
  Segundo admin confirma o hash: 5: Admin
  Lotes binarios>>documents>>acl>>audit: 4: Sistema
section Prova
  Run fecha COMPLETED com contagens: 5: Auditor
  Recusa sem 2o admin vira REJECTED: 5: Auditor
```

### 8.1 Requisitos funcionais

**Rotas congeladas** (controladores em `audit/web/internal`, `@HasPermission("RETENTION_PURGE")` em todos; `@Valid` em todos os DTOs; company sempre do `CompanyContext`, nunca confiado do corpo alem da regra abaixo):

| Metodo + rota | DTOs | Regras congeladas |
|---|---|---|
| `POST /internal/audit/retention/purge-runs` | req `RetentionPurgeRequestDTO(UUID companyId, boolean global)` → **201** `RetentionPurgeRunResponseDTO` | Cria o run de pedido (`RUNNING`, `dry_run=true`, `run_kind=PURGE`, contagens dry + `confirmation_hash`). `global=true` exige `PLATFORM_ADMIN` (senao **403**); `companyId` presente e ≠ contexto e nao-platform ⇒ **404** |
| `POST /internal/audit/retention/purge-runs/{runId}/confirm` | req `RetentionPurgeConfirmDTO(String confirmationHash)` → **200** `RetentionPurgeRunResponseDTO` | Lookup escopado (outro tenant/global p/ nao-platform ⇒ **404**); `run_kind != PURGE` ⇒ **422** (erasure confirma so nos endpoints do ADR-002 — D-A); terminal `COMPLETED`/`REJECTED` ⇒ **409**; `FAILED` retomavel so com `failed_step=CLIENT_IP` (mesmo `runId`/hash, §7.2/D-A), demais `FAILED` ⇒ **409**; hash divergente ⇒ run `REJECTED` + **422**; confirmante = solicitante ⇒ run `REJECTED` + **403 SAME_ADMIN**; lock ocupado ⇒ **409** (run segue `RUNNING`-dry); sucesso ⇒ executa, flip `dry_run=false` (§5.4) e fecha `COMPLETED`/`FAILED` |
| `POST /internal/audit/legal-holds` | req `LegalHoldCreateDTO(UUID companyId, String resourceType, UUID resourceId, UUID documentTypeId, String reason, OffsetDateTime expiresAt)` → **201** `LegalHoldResponseDTO` | Regra do §3 (tenant-wide so platform ⇒ **403** p/ COMPANY_ADMIN; outro tenant ⇒ **404**); `expiresAt` futuro obrigatorio se presente (senao **422**) |
| `POST /internal/audit/legal-holds/{holdId}/release` | sem corpo → **200** `LegalHoldResponseDTO` | Mesma regra de quem colocou (tenant-wide ⇒ platform); ja liberado ⇒ **409**; outro tenant ⇒ **404**. *Release e transicao de estado (a linha fica), nunca DELETE* |

| ID | Requisito | Rastreio (ADR-001) | Rastreio (PRD) | Criterio executavel |
|---|---|---|---|---|
| RF-01 | Migration unica `V20261218001__create_retention_purge.sql` (3 tabelas + 2 funcoes + grants do tripe) em tx unica Flyway, **sem** backfill/seed; location `audit` ja vigente (nenhuma nova) | §3.1, §3.2, §9 | RF-01..RF-04 (base) | `flyway_schema_history` contem `20261218001`; tabelas vazias ao nascer; `SchemaAlignmentTest` verde (CA-01) |
| RF-02 | Resolucao `TYPE > TENANT > GLOBAL` em `documents` (default lixeira 30d sem politica do tipo); sem `deleted_at` nunca elegivel | §3.3.2 | RF-01, RF-07 | `RetentionPolicyIT` (a)(c): tipo vencido purge, tipo nao-vencido bloqueado na mesma execucao; doc sem `deleted_at` preservado |
| RF-03 | Piso 7y + extensao `TENANT>GLOBAL` **dentro da funcao**; lote com cutoff errado do chamador nao apaga trilha viva; sem politica ⇒ piso 7y | §3.3.1, §3.2 | RF-01, RF-06 | `RetentionPolicyIT` (b)(d) |
| RF-04 | Hold ativo (recurso/tipo/tenant) preserva item vencido; liberado/expirado nao bloqueia; colocacao/liberacao auditaveis (quem/quando/porque) | §3.1, §3.3.3 | RF-02 | `LegalHoldIT` (a)-(d) |
| RF-05 | Janela: run commitado antes → lotes `REQUIRES_NEW` (DISABLE→funcao→ENABLE) → fechamento em tx nova; excecao mid-window ⇒ rollback restaura linhas+trigger **e** run `FAILED` sobrevive | §3.2, D3 | RF-04, RF-08 | `RetentionPurgeJobIT` (a)(b) |
| RF-06 | Tripe provisionado: dono DBA ≠ sob-REVOKE, `EXECUTE` minimo, `REVOKE PUBLIC`, `search_path` fixo; passo DBA no runbook; omissao ⇒ `42501` por dentro (nunca purge aberto) | §3.2 B1, §9 | RF-09 | `RetentionPurgeJobIT` (a) coreografia §5.3 + `docs/onprem.md` com o SQL literal |
| RF-07 | Ordem binarios→documents→acl→audit por categoria; keyset; reexecucao pos-falha converge sem duplicar nem exceder o lote; janela B4 contabilizada e fechada na retomada | §3.4 | RF-04, RF-07 | `RetentionPurgeJobIT` (c)(f) |
| RF-08 | Dry-run: mesma selecao, **zero** DELETE, **zero** janela; contagens identicas as do caminho real | §3.5 | RF-03, RF-08 | `RetentionPurgeJobIT` (d) — paridade dry × elegivel medida antes/depois |
| RF-09 | Manual de confirmacao dupla (2 admins distintos, hash das contagens); sem 2a ⇒ recusado e auditado `REJECTED`; codigo `RETENTION_PURGE` 29o (`all`) | D8, §3.5 | RF-03 | `RetentionPurgeJobIT` (e) + `PermissionCatalogTest` 29 (CA-06) |
| RF-10 | Scheduler `@Scheduled` single-instance com advisory lock; defaults §1 (`enabled=false`, `dry-run=true`, batch 500); lock ocupado no scheduler = no-op sem run | §3.5 | RF-04 (PRE-02) | unit do gate `enabled` + `RetentionPurgeJobIT` sob lock ocupado |
| RF-11 | Portas estreitas `document/api`/`access-control/api` com `REQUIRES_NEW` por lote; nenhum acesso destrutivo cross-module fora delas; `RetentionRunPort` (`audit/api`, D-B) e o unico caminho de escrita em `retention_purge_run` | §3.6 | RF-08 | `RetentionScopeTest` (CA-05) + ITs |
| RF-12 | Segunda funcao `erase_audit_client_ip_batch` entregue nesta SPEC com prova de janela (so muda dentro dela, so p/ o ator do predicado) — consumo e do ADR-002 | §3.2 | RF-08 (base p/ ADR-002) | `RetentionPurgeJobIT` (g) |
| RF-13 | Toda execucao/recusa fecha em `retention_purge_run`; pedido/confirmacao/recusa manual tenant-scoped e place/release de hold gravam `audit_event` **fora** da janela (5 literais novos); runs com `company_id` NULL (scheduler-global/`ERASURE`) **nao** emitem `audit_event` — a linha do run e a trilha (D-E) | D3, §3.5 | RF-08 | `RetentionPurgeJobIT` (b)(e)(i) + `LegalHoldIT` (d) afirmam as linhas nos dois lugares; scheduler sem nenhum literal novo |
| RF-14 | `AclAuditRetentionIT` segue verde **sem afrouxar o CHECK**: job **inerte** no fixture (`atlas.retention.enabled=false` no perfil `it`) | §8 | RF-06 | CA-07 |

### 8.2 Requisitos nao funcionais

| ID | Requisito | Rastreio | Criterio executavel |
|---|---|---|---|
| NFR-01 | Nenhuma location Flyway nova; `ddl-auto=none`; `V20261217001`, trigger e REVOKE do C-10 intocados | ADR §9 | diff de migrations = so `V20261218001` novo; `AuditAppendOnlyIT` verde (CA-08) |
| NFR-02 | `acl_audit_*` sem trigger/REVOKE novo (divida DV-4 nomeada, nunca simetria por fora) | D9, §6 | `grep` de DDL em `access-control/dbupdate` no diff = 0 |
| NFR-03 | **Sem** `@ConfigurationProperties` novo: `@Value` + `application.properties` (precedente platform) | §3.5/F8 | `grep -rn ConfigurationProperties backend/audit backend/platform` sem hits novos |
| NFR-04 | Lotes curtos e keyset sobre `idx_*_retention_until` (EXPLAIN usa o indice — SPIKE S2); `batch-size` por config | §3.4 | `RetentionPurgeJobIT` roda lote > batch-size em N txs; sem `SKIP LOCKED` no codigo (grep) |
| NFR-05 | `DatabaseCleaner` (superuser, TRUNCATE CASCADE) limpa as 3 tabelas novas sem re-rodar migrations — **sem** `BEFORE TRUNCATE` novo (superuser bypassa mesmo assim) | §8 precedent | suíte `it/retention/` verde em sequencia (cleaner entre metodos) |
| NFR-06 | Um unico datasource (`atlas_ecm` = owner/executor + chamador com `EXECUTE`); dono da funcao = DBA ≠ sob-REVOKE (§5.3) | [SPEC]/§1 | coreografia do IT (a) afirma os dois chamadores e o modo de falha `42501` |

### 8.3 Criterios de aceite executaveis (comandos a partir de `backend/`, JDK 21 + Docker)

| ID | Comando / assercao | Esperado |
|---|---|---|
| CA-01 | `./mvnw -pl bootstrap -am test -Dtest=SchemaAlignmentTest` | BUILD SUCCESS com as 3 entidades, `CRITICAL_COLUMNS`, tabelas no `containsAll` e `assertJsonField(counts)` |
| CA-02 | `./mvnw -pl bootstrap -am verify -Dit.test=RetentionPolicyIT` | (a) precedencia em documents; (b) piso + trava por politica maior + cutoff errado inofensivo; (c) `deleted_at`+intervalo/default 30d; (d) sem politica ⇒ piso 7y |
| CA-03 | `./mvnw -pl bootstrap -am verify -Dit.test=LegalHoldIT` | (a) vencido sob hold preservado com motivo; (b) liberado/expirado volta a purgar; (c) expirado/liberado nao bloqueia; (d) trilha quem/quando/porque nas duas tabelas |
| CA-04 | `./mvnw -pl bootstrap -am verify -Dit.test=RetentionPurgeJobIT` | (a) funcao real via Flyway nos 2 mundos + tripe §5.3; (b) excecao mid-window ⇒ rollback + trigger ENABLED + run FAILED vivo; (c) retomada converge; (d) dry-run zero DELETE + paridade; (e) dupla confirmacao/REJECTED; (f) ordem por categoria + B4 fecha; (g) erase so na janela, so p/ o ator |
| CA-05 | `./mvnw -pl bootstrap -am test -Dtest=RetentionScopeTest,DocumentLockScopeTest` | BUILD SUCCESS (varredura estatica das portas §3.6) |
| CA-06 | `./mvnw test -pl security/impl -Dtest=PermissionCatalogTest` (a partir de `backend/`) | 29 codigos; `RETENTION_PURGE` nos papeis `all`, fora de member/support |
| CA-07 | `./mvnw -pl bootstrap -am verify -Dit.test=AclAuditRetentionIT` | Verde **sem** afrouxar o CHECK (job inerte no perfil `it`) |
| CA-08 | `./mvnw clean install` (= `commands.suiteFull`) | Verde integral, incluindo `AuditAppendOnlyIT` e os ITs ACL — zero toque em migrations aplicadas |

## 9. Test Strategy

- **Unit** (Surefire, `*Test`, sem `@SpringBootTest`/H2 — regra da casa): `RetentionPolicyEntityTest`/`LegalHoldEntityTest`/`RetentionPurgeRunEntityTest` em `audit/impl` (mapeamento por reflexao + invariantes §7.1, sem Spring); `LegalHoldServiceImplTest` (matriz de autorizacao §3 com `CompanyContext` + fakes de repository/recorder); `RetentionPurgeServiceImplTest` (vetores do canonico do hash, fluxos `RUNNING→COMPLETED/FAILED/REJECTED`, paridade dry via fakes das portas/gateway, lock ocupado); `RetentionPurgeSchedulerTest` (gate `enabled`); `PermissionCatalogTest` atualizado (29).
- **Integracao** (Failsafe, `*IT` sob `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/retention/`, estendendo `AbstractIT` — Testcontainers PostgreSQL 16 + Flyway JVM, o caminho que o spike NAO executou; rodam em `./mvnw clean install`). Seeds por SQL (`JdbcTemplate`) respeitando os CHECKs (`retention_until = occurred_at + 7 years` calculado em SQL, intervalos em dias grandezas absolutas); documentos/versoes/contents/locks semeados por SQL sobre `FIXTURE_FOLDER`/`FIXTURE_COMPANY` do `AbstractIT`:

| IT | Prova exigida (ADR §8) |
|---|---|
| `RetentionPolicyIT` | (a) `TYPE > TENANT > GLOBAL` em documents — tipo A vencido entra, tipo B nao-vencido bloqueado **na mesma execucao**; (b) piso: trilha <7y nunca purga com politica curta; politica maior trava apos os 7y da coluna — **inclusive** com lote de cutoff errado do chamador; (c) `deleted_at + intervalo` (default 30d) decide, sem `deleted_at` nunca elegivel; (d) sem politica `TENANT`/`GLOBAL` ⇒ resolvido = piso 7y; (e) refcount D-D: hash compartilhado entre doc vivo e doc purgado mantem blob+linha; mesmo doc multi-versao no mesmo hash contado uma vez |
| `LegalHoldIT` | (a) vencido sob hold (recurso/tipo/tenant) preservado com motivo; (b) liberar/expirar devolve o item ao purge; (c) expirado/liberado nao bloqueia; (d) colocacao/liberacao auditaveis nas duas trilhas |
| `RetentionPurgeJobIT` | (a) DELETE direto fora da janela = `42501`/`P0001`; dentro, so elegiveis, nos 2 mundos do tripe (§5.3: superuser-dono por acidente + nao-superuser simulado com `SET LOCAL ROLE`, nunca `SET ROLE` generico) — incluindo chamador-real `atlas_ecm_app` e modo de falha dono-sem-grant `42501`; (b) excecao mid-window ⇒ rollback restaura linhas **e** trigger ENABLED **e** a linha do run sobrevive `FAILED`; (c) reexecucao pos-falha converge, sem duplicar/exceder; (d) dry-run zero DELETE + contagens iguais ao elegivel; (e) manual sem 2a confirmacao ⇒ `REJECTED` auditado, com as duas ⇒ executa com hash; (f) ordem binario→documents→acl→audit por categoria, B4 (`dangling_pending > 0` apos falha pos-binario, `0` apos retomada — injecao via `@SpyBean ContentStorage` que lanca apos deletar); (g) `erase_audit_client_ip_batch`: so dentro da janela, so para o ator do predicado (ADR-002 §3.3 no caminho real); (h) `eraseAuditIpWindow` compartilha o lock `hashtext('atlas.retention.purge')` com o purge — segunda janela concorrente negada (skip/`failRun CLIENT_IP`), nunca paralela; (i) scheduler-global (`company_id` NULL) fecha sem nenhum literal novo em `audit_event` (D-E); (j) `FAILED`+`CLIENT_IP` retomavel pelo confirm (mesmo `runId`/hash), demais terminais ⇒ 409 |
| `RetentionScopeTest` | Gate estatico (padrao `DocumentLockScopeTest`): varredura de fontes proibindo em `audit/impl` imports/entidades/repositorios de `document.impl`/`accesscontrol.impl`, `DELETE FROM audit_event` fora do gateway, e literais `purge_audit_event_batch` fora de `AuditEventPurgeRepository`; nenhum `@ConfigurationProperties` novo em `audit` |
| Regressao | `AclAuditRetentionIT` verde com o job inerte (`atlas.retention.enabled=false` em `application-it.properties`); `AuditAppendOnlyIT` verde (trigger/REVOKE intactos); `SchemaAlignmentTest` verde |

- **Fixture do job nos ITs (congelado)**: `application-it.properties` ganha `atlas.retention.enabled=false` — o scheduler existe mas e no-op no fixture compartilhado (a assercao "nada purga" de `AclAuditRetentionIT:175-182` segue verde por desenho, nao por regressao). `RetentionPurgeJobIT` liga o job so no seu contexto via `@TestPropertySource(properties = {"atlas.retention.enabled=true", "atlas.retention.dry-run=false", "atlas.retention.poll-interval-ms=3600000"})` e exercita o **servico diretamente** (nunca espera o relogio); `DatabaseCleaner` trunca as tabelas novas automaticamente (varredura de `pg_tables`), sem trigger `BEFORE TRUNCATE` novo.
- **Sinal de rollback do ciclo** (ADR §8): qualquer IT mostrando linha nao vencida/sob hold apagada, reexecucao nao idempotente ou `AclAuditRetentionIT` vermelho reprova o ciclo.

## 10. Traceability (PRD → SPEC-001)

| PRD | SPEC-001 | Observacao |
|---|---|---|
| RF-01 (politica por tipo bloqueia antes do vencimento) | RF-02, RF-03, CA-02 | `TYPE > TENANT > GLOBAL` em documents; trilha `TENANT > GLOBAL` |
| RF-02 (legal hold nunca entra no lote) | RF-04, CA-03 | Hold ativo preserva vencido; liberado/expirado nao bloqueia |
| RF-03 (confirmacao dupla auditada, RF-SEC-16) | RF-08, RF-09, RF-13, CA-04(e) | Manual de 2 admins com hash; recusa auditada `REJECTED` |
| RF-04 (job idempotente e retomavel) | RF-05, RF-07, RF-10, CA-04(b)(c) | Lotes `REQUIRES_NEW`, recomputo keyset, advisory lock |
| RF-06 (`AclAuditRetentionIT` verde, sem regredir C-10/ACL) | RF-14, NFR-01, NFR-02, CA-07, CA-08 | Job inerte no fixture `it`; CHECK intocado |
| RF-07 (expurgado nao resolve como vivo via lixeira) | RF-02, RF-07, CA-02(c) | Purge fisico sob politica; sem `deleted_at` nunca elegivel |
| RF-08 (trilha propria de toda execucao, inclusive recusa) | RF-05, RF-13, CA-04(b)(e)(i), CA-03(d) | Run-row (via `RetentionRunPort`) + literais fora da janela so tenant-scoped; global/erasure sem `audit_event` (D-E) |
| RF-09 (purge pelo papel dedicado; on-prem superuser trigger-only) | RF-06, NFR-06, CA-04(a) | Tripe §5.3; chamador-real = owner com `EXECUTE` [SPEC §1] |
| RF-05 (LGPD/anonimizacao) | — (ADR-002) | Esta SPEC entrega so a funcao `erase_*` + prova de janela (RF-12) |
| PRE-02 (@Scheduled basta) / PRE-03 (janela A2) / PRE-06 (forma da dupla) | RF-10 / RF-05 / RF-09 | Desenho do spike/ADR; prova no caminho real e do IT (CA-04) |

## 11. Fora de escopo e proibicoes congeladas

- **ADR-002**: tombstone de `app_user`, destino de `client_ip` em uso, erasure de conteudo vs soft-delete (ADENDO-03), qualificacao juridica DPO. Esta SPEC entrega a funcao guardada e a prova de janela; **nenhum** chamador de erasure nasce aqui.
- **Restore de lixeira / RF32 completo** (Q-04): fora — o purge sob politica entra; nenhum endpoint de restore pode ressuscitar linha purgada.
- **Painel de retencao (UI)** (Q-05) e **CRUD de politica por API**: fora — politicas nascem por SQL/seed nesta onda (§5.5); o painel e fast-follow.
- **Trigger/REVOKE proprios em `acl_audit_*`** (DV-4): divida separada registrada — esta onda cobre a ACL por disciplina de janela via porta, nunca por simetria de DDL.
- **Purge de tenant/`company` e de `folders`**, trilha <7 anos p/ algum tipo (exige PRD proprio), particionamento por mes (gatilho: >~10M linhas ou purge lento provado), Quartz/cluster (reavaliar no C-18), redesenhar `audit_event`/`acl_audit_*` do C-10.

Passa a ser proibido (ADR §6): (1) `DELETE`/`UPDATE` direto em `audit_event` fora da janela; (2) funcao guardada com dono sob REVOKE, `search_path` solto ou `GRANT EXECUTE` a `PUBLIC`/app writer generico; (3) `FOR UPDATE SKIP LOCKED` ou `DELETE ... USING (SELECT ...)` **dentro** da funcao (B2/B3); (4) purge sem linha de run previa commitada, sem predicado de elegibilidade ou com hold ativo ignorado; (5) encurtar `retention_until`/relaxar o CHECK de 7 anos; (6) ordem trocada (banco antes de binario) ou lote sem retomada/idempotencia provada; (7) acesso destrutivo cross-module fora das portas de §5.5; trigger novo em `acl_audit_*` sem ADR proprio; (8) `@ConfigurationProperties` novo no `audit` (NFR-03).

## 12. Riscos e premissas

| ID | Risco/premissa | Mitigacao congelada |
|---|---|---|
| B1 (ADR §6) | Dono da funcao vira sujeito privilegiado permanente; no superuser atual a funcao roda como superuser (mesma credencial do app) — ganho parcial ate a separacao de roles | Passo DBA obrigatorio no runbook (§14); dono ≠ sob-REVOKE provado nos 2 mundos no IT (CA-04(a)) |
| B2/B3 | Forma restrita da funcao: quem reescrever com `SKIP LOCKED`/`USING` vera `42501` em producao nao-superuser | E contencao, nao defeito: proibido em §11(3); grep no scope test |
| B4 | Janela dangling mid-run (binario deletado, linha viva) observavel e transitoria; `load` nesse estado lanca `StorageInconsistent` | `dangling_pending` operacional (§5.4); retomada fecha (CA-04(f)); job nunca termina sem proxima execucao agendada |
| DV-4 | `acl_audit_*` segue com zero camada no banco (so disciplina de janela via porta) | Divida separada com dono futuro (§11) — declarada, nao esquecida |
| PRE-02 | `@Scheduled` single-instance + advisory lock basta | Lock ocupado = no-op (scheduler) / 409 (manual); reavaliacao de cluster no C-18 |
| Pool=2 no IT | Conexao do lock + lote + run-row disputam 2 conexoes | Sequencia estrita congelada (§5.2): nunca simultaneas; `@TestPropertySource` do IT nao toca o pool |
| `Duration`↔INTERVAL | Conversao ano→dia do Hibernate pode derivar intervalos grandes | Seeds em dias; comparacoes sempre em SQL com `now()` do banco; o round-trip e provado pelo `SchemaAlignmentTest` + ITs |
| Volume 7y | Sem particionamento nesta onda | Gatilho adiado (>~10M linhas ou purge lento provado); keyset sobre `idx_*_retention_until` (S2) |

## 13. Restricoes de implementacao

- Java 21 + Spring Boot 4.1.1 (BOM em `dependencies/pom.xml`); **sem Lombok**, **sem `@Autowired` em campo** (injecao por construtor), Tomcat only.
- `spring.jpa.hibernate.ddl-auto=none` preservado — Flyway e dono do schema; **nunca** editar migration aplicada (`V{YYYYMMDD}{NNN}__desc.sql`). A migration `V20261218001` e a unica do ciclo no dominio `audit`, em tx unica estilo Flyway, com `IF NOT EXISTS` e constraints nomeadas.
- JPQL/SQL sempre parametrizados (sem concatenacao) — inclusive o espelho de contagem e os predicados das portas; ids da funcao vem de `array_agg` materializado (B3), nunca de string montada.
- Nenhum cutoff calculado em Java (§5): `now` entra como parametro ISO nas portas e `clock_timestamp()` na funcao; skew app↔banco e aceito e nomeado (§12), nao corrigido por relogio local.
- Ordem Maven inalterada: `audit` ja esta no reactor (`backend/pom.xml:28`) e agregado no `bootstrap/pom.xml`; `audit/impl` depende de `document/api` e `access-control/api` (ja no reactor) — nenhuma dependencia nova de `*-impl` alheio (aciclicidade, §11(7)).
- O orquestrador **nunca** roda dentro de tx ambiente (§5.2); `AuditRecorder` so e chamado com tx ativa e **fora** da janela (fail-closed do recorder) — e **nunca** para runs com `company_id` NULL (scheduler-global/`ERASURE`, D-E): nesses casos a linha do run via `RetentionRunPort` e a trilha.

## 14. Delta Specs

### Delta: `AGENTS.md`

#### ADDED

> Inserir apos o paragrafo de C-10 (ADR-002) na secao de estado atual:

```
C-11 (ADR-001) adiciona retencao por tipo documental com fallback global
(escopos GLOBAL/TENANT/TYPE, precedencia TYPE > TENANT > GLOBAL), legal_hold
e purge auditado em lotes no modulo `audit` (migration
`V20261218001__create_retention_purge.sql`): tabelas `retention_policy`,
`legal_hold` e `retention_purge_run` (run commitado antes da janela, em tx
propria); purge da trilha `audit_event` so pelas funcoes guardadas
`purge_audit_event_batch`/`erase_audit_client_ip_batch` (SECURITY DEFINER,
predicado dentro da funcao, dono DBA via passo obrigatorio de deploy) dentro
da janela auditada por lote (DISABLE/ENABLE TRIGGER; rollback restaura
linhas+trigger e o run e marcado FAILED em tx nova). Piso de 7 anos
inegociavel: politica so bloqueia/estende a trilha e so encurta
documents/lixeira. Ordem binarios -> documents -> acl_audit_* -> audit_event;
`acl_audit_*` segue sem trigger novo (divida DV-4). Codigo novo
`RETENTION_PURGE` (29o do PermissionCatalog) protege o endpoint manual de
confirmacao dupla; scheduler `@Scheduled` dry-run default. Anonimizacao
LGPD/tombstone/`client_ip` e do ADR-002 do mesmo ciclo.
```

#### MODIFIED

> **Secao alvo**: paragrafo de migrations (contagem e migration terminal)

```
42 migrations passa a 43: acrescimo `V20261218001__create_retention_purge.sql`
(C-11/ADR-001, dominio audit). A migration terminal em `application.properties`/
smoke passa a `v20261218001`.
```

### Delta: `backend/bootstrap/src/main/resources/application.properties`

#### ADDED

> apos a linha `atlas.audit.trusted-proxy` (bloco `atlas.*` existente):

```properties
# C-11 retention purge (ADR-001): scheduled job disabled by default; dry-run is the safe first contact.
atlas.retention.enabled=${ATLAS_RETENTION_ENABLED:false}
atlas.retention.dry-run=${ATLAS_RETENTION_DRY_RUN:true}
atlas.retention.batch-size=${ATLAS_RETENTION_BATCH_SIZE:500}
atlas.retention.poll-interval-ms=${ATLAS_RETENTION_POLL_INTERVAL_MS:3600000}
```

> Sem mudanca na linha de locations (a 8a, `audit`, ja existe) nem no usuario do datasource.

### Delta: `backend/bootstrap/src/test/resources/application-it.properties`

#### ADDED

```properties
# C-11: retention job inert in the shared IT fixture (AclAuditRetentionIT contract);
# RetentionPurgeJobIT enables it in its own context via @TestPropertySource.
atlas.retention.enabled=false
```

### Delta: `docs/onprem.md` (runbook de deploy)

#### ADDED

> Nova secao "C-11 — retencao/purge: passo DBA obrigatorio pos-migration" com o SQL literal do §5.3 (criar `purge_dba`/`retention_job` NOLOGIN, grants minimos, `ALTER FUNCTION ... OWNER TO purge_dba` nas duas funcoes, `EXECUTE` ao chamador) e o modo de falha nomeado: omitido o passo, o dono nasce sob REVOKE e o purge falha **negado** (`42501` por dentro, run `FAILED`) — nunca aberto. Aplicado na implementacao (RT-010), conferido no archive.

### Delta: `.agents/rules/security-standard.md` (item D-16)

#### MODIFIED

> **Secao alvo**: linha D-16 (`:617`). Hoje `RESOLVIDO (C-10)`. O delta **acrescenta a excecao nomeada** sem reabrir o resolvido:

```
| **D-16** | auditoria de operacao de documento (§3.1.16) | RESOLVIDO (C-10): trilha `audit_event` (ADR-001) + recorder nos servicos de escrita e download 200 auditado (ADR-002); login/negacoes seguem no C-20 (D-13). EXCECAO NOMEADA (C-11/ADR-001): `audit_event` mutavel so via janela auditada — funcoes guardadas `SECURITY DEFINER` (dono DBA, predicado no banco) + DISABLE/ENABLE TRIGGER por lote com run commitado antes; fora da janela, trigger+REVOKE intactos | `V20261217001` (audit); `V20261218001` (purge) | resolvido | — |
```

### Sem delta (explicito)

- `acl_audit_*` (DDL, trigger — inexistente e continua inexistente, entidades): **zero toque** (D9/NFR-02).
- `audit_event` DDL/`V20261217001`/trigger/REVOKE do C-10: **zero toque** (NFR-01) — esta SPEC so a consome via janela.
- Nenhum outro documento vivo muda neste ADR.

### Resumo do impacto

| Documento | ADDED | MODIFIED | REMOVED |
|---|---|---|---|
| `AGENTS.md` | 1 paragrafo (C-11/ADR-001) | contagem 42 → 43 migrations + terminal `v20261218001` | 0 |
| `application.properties` | bloco `atlas.retention.*` (4 linhas) | 0 | 0 |
| `application-it.properties` | `atlas.retention.enabled=false` | 0 | 0 |
| `docs/onprem.md` | secao do passo DBA (SQL literal) | 0 | 0 |
| `.agents/rules/security-standard.md` | 0 | D-16 (excecao nomeada da janela) | 0 |

## 15. Spec-gate (autoavaliacao contra `asserts/spec-gate.md`)

- [x] **ADRs**: §1 registra a decisao e a origem (ADR-001 D1-D9 + E1-E7, §3/§5/§6/§8/§9)
- [x] **DDD Modular**: §2 (bounded context `audit`, portas `document/api`/`access-control/api`, aciclicidade provada pelo scope test)
- [x] **Seguranca/IAM**: §3 (matriz do tripe + `RETENTION_PURGE` 29o em `@HasPermission`, corte tenant/404, tenant-wide so platform)
- [x] **ERD**: §5.1 (as 3 tabelas + FKs `company_id`)
- [x] **Event Registry**: N/A — sem barramento nesta decisao (§6: a trilha do run e a propria linha `retention_purge_run`; recorder sincrono fora da janela; motivo escrito)
- [x] **Migrations**: RF-01/§13 — `V20261218001__create_retention_purge.sql` planejada em formato `V{YYYYMMDD}{NNN}`, tx unica, sem location nova
- [x] **Invariantes de Entidade**: §7.1
- [x] **Invariantes de Workflow**: §7.2 (janela, piso, fail-closed, dupla confirmacao, dry-run, retomada)
- [x] **Test Strategy**: §9 (unit + `RetentionPolicyIT`/`LegalHoldIT`/`RetentionPurgeJobIT` em `bootstrap/it/retention/` + `RetentionScopeTest` + regressao ACL)
- [x] **Single File**: este documento
- [x] **Dominio claro**: `audit` (retencao/legal hold/purge sobre a trilha do C-10)

Score esperado do portao: 11/11 aplicaveis (Event Registry = N/A com motivo declarado, fora do denominador) = **100%**.
