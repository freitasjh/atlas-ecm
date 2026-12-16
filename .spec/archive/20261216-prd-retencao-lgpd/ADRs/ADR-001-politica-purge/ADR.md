---
status: accepted
date: 2026-12-15
decision-makers: owner do produto (humano) — aprovação no merge, não neste rascunho
consulted: RESEARCH.md (parecer técnico, APTO com spike obrigatório) e SPIKE.md S1–S3 (2026-12-15, GO condicionado B1–B4); emendas E1–E7 da revisão architect de 2026-12-15 incorporadas ao rascunho, antes de qualquer aceitação
informed: product-manager (PRD §16 aprovado em 2026-12-15)
confidence: média-alta — mecanismo provado em PG 16.9 descartável (S1–S3); risco residual é do caminho real Flyway/JVM/Testcontainers, que a SPEC deve provar no IT real
prd: prd-retencao-lgpd
origin: PRD RF-01/RF-02/RF-03/RF-04/RF-06/RF-07/RF-08/RF-09 e Q-01/Q-03/Q-04/Q-05/Q-06 (§16); RESEARCH §2–§4/§6/§7 (A2 primário, A1 fallback, J1); SPIKE §0–§5 (GO condicionado)
depends_on: nenhum ADR deste PRD — depende do PRD prd-retencao-lgpd aprovado em 2026-12-15 (§16), do RESEARCH.md e do SPIKE.md S1–S3 deste PRD, e do C-10 mergeado (audit_event + acl_audit_* congeladas)
superseded-by: nenhum
---

# ADR-001 — Politica de retencao, legal hold e purge auditado (C-11)

> Unidade de decisão: 1 ADR = 1 branch = 1 PR (merge humano). Este rascunho nasce `proposed`
> (índice `todo`) e **não** vira `accepted` sem aprovação humana observável no merge.
> **Aviso de rito deste ciclo**: a branch `adr/prd-retencao-lgpd/01-politica-purge` **já existe**
> localmente (`@c86b90b`, com PRD+RESEARCH+SPIKE commitados). Na retomada de 2026-12-15, o rito
> executado é o do C-10: commit `proposed` nesta branch → merge local na `master` com aprovação
> do owner → só então `accepted` + linha `merged`. O `merge` do índice fica
> `aguardando revisão humana` enquanto `proposed`.

- **Decisão**: adotamos **política de retenção por tipo documental com fallback global**
  (escopos `GLOBAL`/`TENANT`/`TYPE`, precedência `TYPE > TENANT > GLOBAL`), **legal hold**
  por recurso/tipo/tenant e **purge em lotes idempotentes retomáveis** no **módulo `audit`**
  (J1): `@Scheduled` dry-run-first + endpoint manual de confirmação dupla para force purge;
  o purge da trilha `audit_event` roda **só** pelas funções `SECURITY DEFINER` guardadas
  (tripé de papéis B1 do §3.2, predicado de piso+política+hold **dentro** da função, SELECT
  materializado + DELETE/UPDATE separados B2/B3) dentro da **janela auditada** (run gravado e
  commitado ANTES em tx própria → janela por lote com `DISABLE`/`ENABLE`, exceção ⇒ rollback
  restaura linhas+trigger e o run é marcado `FAILED` em tx nova); ordem congelada
  **binários → documents → acl_audit_* → audit_event**; o **piso
  de 7 anos é inegociável** — a política só bloqueia/estende a trilha e só encurta
  documents/lixeira. `acl_audit_*` segue **sem trigger novo** (dívida registrada, §6).
- **Motivo**: `retention_until` existe nas duas trilhas mas **ninguém o lê** (F5) — sem job,
  sem política e sem hold, reter-para-sempre é passivo legal e purgar prova por acidente é o
  risco nomeado RF30. O critério de pronto do programa exige purge só de vencidos sem hold,
  job idempotente e `AclAuditRetentionIT` verde, sem enfraquecer a imutabilidade do C-10:
  a guarda mora **no banco** (função filtrada), não só no `WHERE` do job (A2 vs A1, §5).
- **Alternativas descartadas**: A1 grant-back+DISABLE como primário (guarda só no job, §5),
  A3 runbook manual sem aplicação (sem IT/lote retomável, §5), J2 contexto `retention` novo
  e J3 scheduler em `platform` (§5), Quartz (§5), trigger próprio em `acl_audit_*` nesta onda
  (§5/§6, dívida separada), enfraquecer o CHECK de 7 anos para encurtar a trilha (§5).
- **depende-de**: nenhum ADR. Depende do PRD `prd-retencao-lgpd` (aprovado 2026-12-15, §16),
  do `RESEARCH.md` (A2 primário + fallback A1, J1) e do `SPIKE.md` S1–S3 (**GO condicionado**
  B1–B4, §6). O ADR-002 depende **deste** ADR (consome a função guardada e a janela).
- **Interface congelada**: **§3** (tabelas `retention_policy`/`legal_hold`/`retention_purge_run`,
  função guardada e janela, elegibilidade e piso, ordem de purge e lotes, `@Scheduled` +
  endpoint de confirmação dupla, portas cruzadas mínimas). Alterar qualquer item é nova decisão.
- **Fora desta decisão**: **§7** (anonimização LGPD/tombstone/`client_ip` = ADR-002; trigger em
  `acl_audit_*` = dívida separada; restore/RF32 completo, painel UI e purge de tenant = fora).
- **Status**: `proposed` (rascunho de 2026-12-15; aprovação humana no merge — índice `todo`).

---

## 1. Contexto e evidência verificada

Fatos conferidos por leitura direta do repositório em 2026-12-15 (o prefixo `F` segue a
numeração do RESEARCH §1; aqui são a base literal da decisão).

| # | Fato | Onde |
|---|---|---|
| F3 | `audit_event` (C-10): `retention_until` DEFAULT + CHECK `= occurred_at + 7 years`, índice `(retention_until)`, ator UUIDs **sem FK**, `details` anti-PII, `client_ip INET`, trigger P0001 + REVOKE do role da aplicação | `backend/audit/dbupdate/.../V20261217001__create_audit_event.sql:47,58-60,83-91,100-101,106,129-133` |
| F4 | `acl_audit_operation`/`acl_audit_event`: mesmo CHECK de 7 anos + índices; FK event→operation **RESTRICT**; **sem trigger e sem REVOKE** no DDL (0 camadas no banco) | `backend/access-control/dbupdate/.../V20260924002__create_acl_audit.sql:18,50-52,67,69-70,109-117,126-136` |
| F5 | **Nenhum job lê `retention_until`**: grep `purge` em `backend/` só acha snapshot TTL, grants órfãos e reset de pasta — nenhum de retenção; `AclAuditRetentionIT` afirma 'no automatic purge' como contrato vigente | `backend/access-control/impl/.../AclResolutionSnapshotService.java:125`; `backend/bootstrap/.../AclAuditRetentionIT.java:29-36` |
| F6 | **Sem** tabela de política, **sem** `legal_hold`, **sem** job de expurgo, **sem** anonimização (grep em `backend/` = 0 classes de retenção) | `RESEARCH.md` §1 F6 (grep 2026-12-15) |
| F7 | Soft-delete **só em `documents`**: `deleted_at` + índice; `folders` sem soft-delete; sem endpoints/UI de restore/purge de lixeira | `backend/document/dbupdate/.../V20260910003__create_document.sql:34,43`; RF20 `.doc/especificacao-requisitos-ecm.md:69` |
| F8 | Agendamento atual = `@Scheduled` single-instance; Quartz **desligado** (0 deps); precedente completo = `OutboxRelayScheduler` com flag + `fixedDelay` | `backend/platform/impl/.../OutboxRelayScheduler.java:19`; `OutboxRelayConfiguration.java:32-37`; `.doc/especificacao-requisitos-ecm.md:277` (decisão 9) |
| Flyway | 8 locations (…`platform`, `audit`); `ddl-auto=none`; **um** `spring.datasource.username` (`atlas_ecm`) roda Flyway **e** aplicação | `backend/bootstrap/.../application.properties:3-5,10` |
| SPIKE S1 | **GO condicionado**: migration real aplica em tx única como `atlas_ecm`; DELETE direto = `42501` (não-superuser) / `P0001` (superuser); função purga **só** com dono privilegiado (v4/`postgres`); exceção mid-window ⇒ rollback restaura linhas+trigger `O`; INSERT concorrente ok; fallback **A1 provado** no mesmo setup | `SPIKE.md` §2 (B1/B2/B3 em §0) |
| SPIKE S2 | **GO**: FK RESTRICT barra operação com filho vivo; child-first + `NOT EXISTS` preserva; falha no lote 2 ⇒ retomada sem duplicar (re-run `DELETE 0`); `EXPLAIN` usa `idx_*_retention_until` (Incremental Sort) | `SPIKE.md` §3 |
| SPIKE S3 | **GO condicionado (B4)**: `ContentStorage.delete` em chave ausente é no-op idempotente (código compilado via jshell); dangling binário→linha **existe mid-run** e **some após retomada** | `SPIKE.md` §4; `ContentStorage.java:14`; `LocalFileSystemContentStorage.java:97` |

**Limite honesto do spike (vincula a SPEC)**: o Flyway JVM/Testcontainers **real** NÃO foi
executado — a migration real foi aplicada via `psql --single-transaction` e a função criada fora
do Flyway (`SPIKE.md:8`). Este ADR congela o mecanismo; a SPEC deve prová-lo no IT real
(Flyway + Testcontainers, dois mundos de role), nunca presumir o caminho JVM.

## 2. Decisão

| # | Pergunta | Decisão (congelada) |
|---|---|---|
| D1 (Q-01 do PRD) | Granularidade da política | **Por tipo documental com fallback global** (§16): escopos `GLOBAL`/`TENANT`/`TYPE`, precedência **`TYPE > TENANT > GLOBAL`**. Tabela `retention_policy` nova em `audit/dbupdate` (§3.1). |
| D2 (RF-02) | Legal hold | Tabela `legal_hold` nova (§3.1): por recurso, por tipo ou por tenant, com `reason` obrigatório e `placed`/`released` auditáveis. Hold ativo **bloqueia** o lote mesmo vencido; expirado/liberado não bloqueia. |
| D3 (RF-03/RF-08) | Auditoria do purge | Tabela `retention_purge_run` nova (§3.1): **linha de run gravada e commitada ANTES** da janela, em **tx própria** separada das txs de lote (rollback da janela nunca apaga a linha do run; falha marca `FAILED` em tx nova), `dry_run`, contagens por tabela, atores da confirmação dupla do manual. Recusa sem 2ª confirmação também é registrada. |
| D4 (RF-09, PRE-03) | Mecanismo do purge da trilha | **A2**: funções `SECURITY DEFINER` guardadas com o predicado de elegibilidade **dentro da função** (piso + política resolvida + sem hold, §3.2/§3.3) + `DISABLE TRIGGER` em janela auditada (§3.2). Fallback **A1** (grant-back temporário) só se o IT real reprovar a função — downgrade registrado (§5/§6), nunca silencioso. |
| D5 (RESEARCH §7) | Piso de retenção | **Piso de 7 anos inegociável**: política só **bloqueia/estende** a trilha (`retention_until` do CHECK); **encurtar** vale só para `documents`/lixeira (computado de `deleted_at`, default 30d). Nenhum relaxamento do CHECK do C-10 (§3.3). |
| D6 (Q-03/Q-04) | Ordem e escopo do purge | **Binários → documents(+versões/locks) → acl_audit_* → audit_event** (§3.4). Binários entram (Q-03, binário-primeiro); purge de lixeira **sob política sim**, restore/RF32 completo **não** (Q-04). |
| D7 (RESEARCH §3) | Dono do job | **Módulo `audit` (J1)**: scheduler + serviço em `audit/impl`, DDL em `audit/dbupdate`; deletes destrutivos só por portas mínimas (§3.6) + teste de arquitetura. |
| D8 (Q-06) | Agendamento | **`@Scheduled` single-instance** (J1), **dry-run default `true`** na primeira entrega; Quartz fora (§3.5). Endpoint manual de force purge em `audit/web/internal` com o código novo **`RETENTION_PURGE`** (29º do `PermissionCatalog`, papéis `all` = PLATFORM_ADMIN+COMPANY_ADMIN) e **confirmação dupla** (2 admins distintos, hash das contagens). |
| D9 (DV-4) | `acl_audit_*` | **Sem trigger/REVOKE novo** nesta onda: mesma disciplina de janela via porta estreita (§3.6). Trigger próprio = **dívida separada registrada** (§6). |

## 3. Interface congelada

Alterar qualquer item abaixo é **nova decisão** (novo ADR), não ajuste de implementação.

### 3.1 Tabelas novas (módulo `audit`, migration do §9)

Todas em `classpath:db/migration/audit` (location já vigente, `application.properties:3` —
nenhuma location nova). `company_id` quando presente é FK `REFERENCES company(id) ON DELETE RESTRICT`.

**`retention_policy`** — escopo e intervalo por tipo/tenant/global:

| Coluna | Tipo SQL | Nulabilidade | Invariante |
|---|---|---|---|
| `policy_id` | `UUID` | `NOT NULL` | PK, `gen_random_uuid()` |
| `company_id` | `UUID` | `NULL` | NULL = escopo global (só `GLOBAL`); FK RESTRICT |
| `document_type_id` | `UUID` | `NULL` | NULL = sem recorte por tipo; presente só em `TYPE` |
| `scope` | `VARCHAR(16)` | `NOT NULL` | `CHECK (scope IN ('GLOBAL','TENANT','TYPE'))` + CHECK de forma do escopo: `GLOBAL` ⇒ ambos NULL; `TENANT` ⇒ `company_id` NOT NULL e `document_type_id` NULL; `TYPE` ⇒ ambos NOT NULL |
| `retention_interval` | `INTERVAL` | `NOT NULL` | `CHECK (retention_interval > INTERVAL '0')`; para a trilha vale como **extensão** sobre o piso (§3.3), para documents como prazo desde `deleted_at` |
| `enabled` | `BOOLEAN` | `NOT NULL` | `DEFAULT true`; desabilitada = escopo cai para o próximo da precedência |
| `created_by` / `created_at` / `updated_by` / `updated_at` | — | — | trilha de autoria da política (padrão da casa) |

- **Precedência congelada**: `TYPE > TENANT > GLOBAL`. Sem linha habilitada aplicável ⇒ **nada é
  elegível** naquele escopo (fail-closed: ausência de política nunca autoriza purge) — com a
  resolução por alvo do §3.3: escopo `TYPE` aplica-se **só a `documents`** (trilhas não têm
  `document_type_id`); trilhas resolvem `TENANT > GLOBAL` por `company_id`. Exceção única e
  nomeada: lixeira de documentos sem nenhuma política aplicável usa o default de 30 dias (§3.3).
- `document_type_id` é UUID **sem FK cruzada** para o módulo metadata (sem acoplamento de DDL:
  a integridade é da porta de aplicação, como os UUIDs de ator do C-10).

**`legal_hold`** — suspensão do expurgo sob litígio:

| Coluna | Tipo SQL | Nulabilidade | Invariante |
|---|---|---|---|
| `hold_id` | `UUID` | `NOT NULL` | PK |
| `company_id` | `UUID` | `NOT NULL` | FK RESTRICT; corte por tenant estrutural |
| `resource_type` | `VARCHAR(64)` | `NULL` | tipo do recurso sob hold (ex.: `DOCUMENT`); NULL quando o hold é por tipo documental/tenant |
| `resource_id` | `UUID` | `NULL` | recurso específico; NULL = hold amplo (tipo ou tenant) |
| `document_type_id` | `UUID` | `NULL` | recorte por tipo documental; NULL = sem recorte |
| `reason` | `TEXT` | `NOT NULL` | `CHECK (BTRIM(reason) <> '')` — hold sem motivo não existe |
| `placed_by` / `placed_at` | — | `NOT NULL` | quem/quando colocou (ator da requisição, nunca fabricado) |
| `expires_at` | `TIMESTAMPTZ` | `NULL` | NULL = sem expiração; expirado **não** bloqueia |
| `released_at` / `released_by` | — | `NULL` | liberação auditável; liberado **não** bloqueia |

- **Ativo** = `released_at IS NULL AND (expires_at IS NULL OR expires_at > now())`. Autorização
  congelada: (a) hold **por recurso** (QUALQUER alvo preenchido) — `COMPANY_ADMIN` do próprio
  tenant, `@HasPermission("RETENTION_PURGE")`; (b) hold de **tenant inteiro** (os três alvos NULL)
  — só `PLATFORM_ADMIN` (nunca tenant-admin sobre o próprio tenant sem recorte nomeado). A
  liberação segue a mesma regra de quem colocou. Sem terceiro papel nesta onda.

**`retention_purge_run`** — a própria execução auditável (sem escrever em `audit_event` na janela):

| Coluna | Tipo SQL | Nulabilidade | Invariante |
|---|---|---|---|
| `run_id` | `UUID` | `NOT NULL` | PK |
| `company_id` | `UUID` | `NULL` | tenant do lote; NULL = run global do scheduler |
| `dry_run` | `BOOLEAN` | `NOT NULL` | `DEFAULT true` — primeira entrega sempre em dry-run (§3.5) |
| `status` | `VARCHAR(16)` | `NOT NULL` | `CHECK (status IN ('RUNNING','COMPLETED','FAILED','REJECTED'))`; `REJECTED` = tentativa sem 2ª confirmação (auditada) |
| `requested_by` / `approved_by` | `UUID` | `NULL` | atores da confirmação dupla do manual (D8); NULL no scheduler policy-driven |
| `confirmation_hash` | `CHAR(64)` | `NULL` | SHA-256 hex das contagens confirmadas (o 2º admin confirma **o hash**, nunca um clone editável) |
| `counts` | `JSONB` | `NOT NULL` | `DEFAULT '{}'::jsonb` objeto; contagens por tabela/categoria + janelas dangling pendentes (B4) |
| `started_at` / `finished_at` | `TIMESTAMPTZ` | — | `started_at` gravado **antes** de qualquer DELETE/janela (§3.2) |

- Índices mínimos: `retention_policy (company_id, document_type_id, scope)`,
  `legal_hold (company_id, resource_type, resource_id)` + parcial de ativos,
  `retention_purge_run (started_at DESC)`. Nomes `ck_*`/`fk_*`/`uq_*` próprios, nunca gerados.

### 3.2 Função guardada e janela auditada (A2 congelado, B1–B3)

Duas funções congeladas na migration do `audit` (§9): `purge_audit_event_batch` (DELETE) e
`erase_audit_client_ip_batch` (UPDATE do ADR-002 §3.3). Forma congelada — executar os dois
statements **separados** (B3), **sem** lock de linha (B2), com o corte **derivado dentro da
função** a partir de `retention_policy`/`legal_hold` (a guarda mora no banco, não no `WHERE`
do job):

```sql
-- Statement 1: materializa ids elegíveis (piso + política resolvida + sem hold, §3.3):
SELECT array_agg(event_id) INTO v_ids FROM (
  SELECT e.event_id FROM audit_event e
  WHERE e.retention_until <= clock_timestamp()
    AND e.occurred_at + COALESCE(
          (SELECT p.retention_interval FROM retention_policy p
            WHERE p.enabled
              AND ((p.scope = 'TENANT' AND p.company_id = e.company_id)
                OR (p.scope = 'GLOBAL' AND p.company_id IS NULL))
            ORDER BY CASE p.scope WHEN 'TENANT' THEN 0 ELSE 1 END
            LIMIT 1),
          INTERVAL '7 years') <= clock_timestamp()
    AND NOT EXISTS (SELECT 1 FROM legal_hold h
            WHERE h.company_id = e.company_id
              AND h.released_at IS NULL
              AND (h.expires_at IS NULL OR h.expires_at > clock_timestamp())
              AND ((h.resource_type = 'AUDIT_EVENT' AND h.resource_id = e.event_id)
                OR (h.document_type_id IS NULL AND h.resource_type IS NULL AND h.resource_id IS NULL)))
  ORDER BY e.retention_until, e.event_id LIMIT p_batch_limit
) s;
-- Statement 2 (noutro statement):
DELETE FROM audit_event WHERE event_id = ANY(v_ids);
```

A segunda função espelha a forma para UPDATE (`SET client_ip = NULL WHERE event_id = ANY(v_ids)`,
predicado `actor_user_id = p_actor_user_id OR actor_company_user_id = p_actor_company_user_id`
— ADR-002 R3). Sem política `TENANT`/`GLOBAL` aplicável, o intervalo resolvido é o piso de
7 anos: a função **só** fica mais restritiva que a coluna, nunca libera além dela (BUG de
cutoff no chamador não apaga trilha viva — é isto que separa A2 de A1, §5). Escopo `TYPE` não
se aplica a trilhas (§3.3), e a função nunca faz join com `documents` (a ordem §3.4 purga
documents antes; nenhum join é necessário).

- **Tripé de papéis (B1) congelado** — três identidades distintas, nenhuma ambígua:
  (i) **executor** do `DISABLE`/`ENABLE TRIGGER` = **owner de `audit_event`** (no on-prem atual
  `atlas_ecm`; quem não é owner não desabilita trigger — por desenho);
  (ii) **dono das funções** = papel **DBA dedicado sem REVOKE** sobre `audit_event`
  (`GRANT DELETE, UPDATE` só a esse papel; no Testcontainers/on-prem superuser atual esse papel
  é o próprio superuser por acidente de ambiente — a SPEC/IT provam os dois mundos, §8);
  (iii) **chamador** = **role do job** (`retention_job`), com `GRANT EXECUTE` **só** a ela e
  `REVOKE ALL` de `PUBLIC`; o chamador **nunca** é o owner sob REVOKE (`atlas_ecm` dono +
  REVOKE ⇒ `42501` por dentro, SPIKE v3). `search_path` **fixo** (`public, pg_temp`); a SPEC
  garante `CREATE` negado a papéis da aplicação em `public`. Sem `FOR UPDATE SKIP LOCKED` (B2)
  e sem `DELETE … USING (SELECT …)` / `UPDATE … FROM (SELECT …)` no mesmo statement (B3).
- **Provisão do dono (parte da entrega, não passo informal)**: a migration cria as funções como
  o usuário Flyway; em mundo com separação de roles o passo DBA obrigatório
  `ALTER FUNCTION … OWNER TO <papel-dba>` (+ grants do tripé) conclui a entrega e é registrado
  no runbook de deploy (§9). Omitido o passo, o modo de falha é **purge negado (`42501`)** —
  nunca purge aberto. Dono sob REVOKE é proibido (§6).
- **Janela (ordem e fronteiras de tx congeladas)**: (1) INSERT de `retention_purge_run`
  (`RUNNING`) em **tx própria, commitada** — nunca na tx da janela; (2) por lote, em **tx curta
  própria**: `DISABLE TRIGGER trg_audit_event_append_only` → função → `ENABLE TRIGGER`
  (em A2 **nunca** houve grant de DELETE à aplicação: não há re-REVOKE a restaurar — o desenho
  do C-10 permanece intacto fora da janela); (3) ao fim, UPDATE do run (`COMPLETED`+contagens)
  em tx nova. **Exceção ⇒ rollback restaura linhas e trigger** (DDL transacional provado no
  spike §2.4) **e** uma tx nova marca o run `FAILED` — a linha do run sobrevive à falha por
  construção (RF-SEC-16). Nunca deixar janela aberta sem próximo run agendado (B4).
- Fora da janela, `DELETE` direto segue negado: `42501` (role sem privilégio) / `P0001`
  (superuser — o trigger barra). INSERT concorrente durante a janela **não** é afetado
  (o trigger só cobre UPDATE/DELETE) — produtores não param.
- **Fallback A1 nomeado**: se o IT real (Flyway+Testcontainers) reprovar a função nos dois
  mundos, a SPEC troca para grant-back temporário + `DISABLE` (provado no spike §2.6) e
  registra o downgrade como desvio deste ADR — não é ajuste silencioso.

### 3.3 Elegibilidade e piso de 7 anos (congelado)

Um item só entra no lote se **todas** valerem (predicado mora **dentro da função** para
`audit_event` e dentro da porta estreita para os demais alvos, §3.6 — nunca só no `WHERE` do
job; o operador de fronteira é `<=` nos dois lados, `retention_until <= clock_timestamp()`):

1. **Piso da trilha**: `retention_until <= now()` **e** `now() >= occurred_at + policy_interval`
   resolvido **dentro da função** (§3.2) por `TENANT > GLOBAL` sobre `company_id` — escopo
   `TYPE` **não** se aplica a linhas da trilha (elas não têm `document_type_id` nem o resolvem
   via `documents`, purgados antes na ordem §3.4; nenhum snapshot de tipo é criado). Política só
   **estende/bloqueia**; o CHECK `retention_until = occurred_at + 7 years` é intocado — encurtar
   a trilha exigiria relaxar o CHECK e desfazer a garantia RF-SEC-27 provada por
   `AclAuditRetentionIT`, RESEARCH §7. Retenção maior por tenant/global **trava** o purge mesmo
   após o vencimento da coluna; por tipo, trava só `documents` (item 2).
2. **Documents**: `deleted_at IS NOT NULL` **e** `now() >= deleted_at + policy_interval(type)`
   (default de lixeira **30 dias** quando não há política do tipo — `.doc/...:281` decisão 13).
   Sem `deleted_at` = **nunca** elegível (não é purge, é delete de negócio existente).
3. **Sem hold ativo** (§3.1) cobrindo recurso, tipo ou tenant. Expirado/liberado não bloqueia.
4. **Integridade**: `acl_audit_operation` só com **zero** eventos filhos restantes (FK RESTRICT,
   F4); `audit_event` nunca apaga `company` (purge de tenant está fora, §7).

### 3.4 Ordem de purge e lotes (congelado)

Por lote, nesta ordem — falha no passo N não desfaz os `< N` já commitados:

1. **Binários** (`ContentStorage.delete` por `storage_key` das versões elegíveis): idempotente
   por construção (`deleteIfExists`, S3); chave malformada lança (correto, não é o caso ausente).
2. **`documents`** (+ filhos, ordem das FKs reais nomeadas aqui para poupar um ciclo de IT
   vermelho: anular `documents.current_version_id` (FK RESTRICT deferrable,
   `V20260910003:68-71`) antes de apagar `document_versions`; apagar `document_lock` antes das
   versions (`base_version_id` FK RESTRICT, `V20261216001:8`) — o `document_id` CASCADE da lock
   só fecha o resto). A SPEC ossifica a sequência completa; estes dois RESTRICT são o piso.
3. **`acl_audit_event`** elegíveis → **`acl_audit_operation`** elegíveis sem filhos (child-first +
   `NOT EXISTS`, S2).
4. **`audit_event`** elegíveis (janela do §3.2, por tenant ou global paginado).
5. Fechar `retention_purge_run` com contagens por tabela; falha parcial ⇒ run `FAILED` com o
   cursor do último lote commitado (retomada = próxima execução recomputa da linha mais antiga).

- **Lotes**: keyset `(retention_until, event_id)` sobre `idx_*_retention_until` (GO no spike S2;
  índice composto é otimização futura, não gate). Tamanho por config (ex.: 500), tx curta por lote.
- **Concorrência**: `pg_try_advisory_lock` single-run (um run por vez); **sem** `SKIP LOCKED` (B2).
- **Idempotência**: DELETE já purgado casa 0; reexecução sobre a mesma janela é no-op;
  retomada nunca duplica (S2 provado). **Janela B4**: entre o delete do binário e o da linha há
  dangling pointer por desenho — o job trata `load` de doc em purge como `StorageInconsistent`
  transitório, contabiliza janelas pendentes em `counts` e nunca termina sem próximo run agendado.

### 3.5 Agendamento e confirmação dupla (congelado)

- **`@Scheduled` no módulo `audit`** (J1), padrão `OutboxRelayScheduler` (`fixedDelay` + flag
  `atlas.retention.enabled`): `atlas.retention.batch-size`, `atlas.retention.dry-run`
  (**default `true`** — dry-run conta e registra com a mesma seleção, **zero** DELETE; primeiro
  contato em produção sempre em dry-run). Quartz **fora** (Q-06; 0 deps hoje).
- **Confirmação dupla escopada ao purge manual** (DV-2): o job agendado por expiração é dirigido
  por política versionada + run auditado, **sem** confirmação por lote (senão o agendamento não
  existe). O **endpoint manual** de force purge — dono `audit/web/internal`, controller novo
  `@HasPermission("RETENTION_PURGE")` (código novo, 29º do `PermissionCatalog`, papéis `all`:
  PLATFORM_ADMIN+COMPANY_ADMIN; `AUDIT_READ` é leitura e não autoriza escrita destrutiva) —
  exige **2 admins distintos**: o 1º solicita (dry-run produz as contagens), o 2º aprova o
  **hash das contagens** (`confirmation_hash`); sem a 2ª confirmação ⇒ execução **recusada e
  auditada** como run `REJECTED` (RF-SEC-16, P0).
- Toda execução (scheduler, manual, recusa) fecha em `retention_purge_run` com
  solicitante/aprovador/executor e contagens — lote invisível é indistinguível de apagamento
  acidental (RF-08). Corte por tenant: `company_id` do contexto (`CompanyContext`); recurso de
  outro tenant ⇒ **404**. O run global do scheduler (`company_id` NULL) **não** tem contexto de
  tenant: a SPEC trata o caminho global explicitamente (sem `CompanyContext`), nunca o inventa.

### 3.6 Portas cruzadas mínimas e `acl_audit_*` (congelado)

- `audit/impl` apaga destrutivamente **só** por portas estreitas em `*/api` (aciclicidade do
  `AGENTS.md`; `document/impl → audit/api` do C-10 é o sentido inverso em outro módulo):
  `document/api` (`ContentStorage` já existe + porta de purge físico de `documents`),
  `access-control/api` (porta nova estreita de purge de `acl_audit_*`), `identity/api` (só ADR-002).
  Nenhum acesso direto a entidade/repository alheio; **teste de arquitetura** (precedente
  `DocumentLockScopeTest`, `backend/bootstrap/.../DocumentLockScopeTest.java:46-49,90`) reprova
  vazamento de porta na SPEC.
- **`acl_audit_*` sem trigger/REVOKE novo** (DV-4): o purge aplica a **mesma disciplina de janela +
  predicado guardado** via sua porta (§3.4 passo 3), não simetria de trigger. Endurecer a ACL com
  trigger próprio é **dívida separada registrada** (§6) — não entra nesta onda. Fronteira de tx
  congelada: a porta de purge de `access-control/api` executa **um lote por tx curta própria**
  (`Propagation.REQUIRES_NEW` por lote, nunca a tx ambiente do run) — o precedente
  `AuditRecorderImpl` (`REQUIRED`, :65) é de escrita não-destrutiva e não se aplica aqui;
  propagação idêntica vale para a porta de purge físico de `documents`.

---

## 4. (sem seção própria — ver §6 para B1–B4 como consequências)

> As quatro condições do spike (B1 dono privilegiado, B2 sem SKIP LOCKED, B3 SELECT/DELETE
> separados, B4 janela dangling) são consequências/erros de evolução e vivem em §6, para não
> duplicar o §5 de alternativas — mesmo padrão do ADR-001 do C-10.

---

## 5. Alternativas rejeitadas

| Alternativa (`RESEARCH` §) | Motivo em uma linha |
|---|---|
| **A1 — grant-back temporário + DISABLE como primário** (§2) | Janela dá DELETE **pleno** ao owner; a guarda é só o `WHERE` do job — bug de predicado apaga trilha viva sem segunda barreira e o IT prova comportamento, não contenção no banco. Fica só como **fallback nomeado** se o IT real reprovar a função (§3.2). |
| **A3 — purge só por SQL de operação/runbook** (§2) | Inviável como entrega: sem scheduler, sem lote retomável, sem `RetentionPurgeJobIT` — quebra o critério do PRD beta (`:411`) e o RF-SEC-16 (purge sem trilha). Só como break-glass documentado. |
| **J2 — contexto novo `retention`** (§3) | Mais puro por construção, mas custo explícito (bootstrap, location Flyway, wiring) no orçamento L e o mecanismo continua dividido em 2 módulos (função/janela moram no `audit`). J1 resolve com portas + teste de arquitetura. |
| **J3 — scheduler em `platform`** (§3) | Purge é regra de domínio (política, hold, LGPD) transacional por tenant com FKs — não infra stateless como o relay. `platform/impl` viraria dumping ground dependente de 4 domínios. |
| **Quartz** (Q-06) | 0 deps hoje; `@Scheduled` single-instance + advisory lock basta neste ciclo (decisão 9 da SPEC é Beta+1). Clusterização reavaliada no C-18. |
| **Trigger próprio em `acl_audit_*` nesta onda** (DV-4) | Endurecer a ACL congelada é hardening maior que o mínimo; a disciplina de janela via porta cobre a fronteira §8.1 nas duas trilhas. Registrada como dívida separada (§6), não escondida. |
| **Encurtar a trilha relaxando o CHECK de 7 anos** (§7) | Desfaz a garantia RF-SEC-27 provada por `AclAuditRetentionIT` (a mutação do CHECK **é** o teste). Trilha <7y p/ algum tipo = PRD próprio (DV-1), fora do C-11. |
| **Confirmação dupla também no job agendado** (DV-2) | Exigir 2 confirmações por expiração automática torna o agendamento teatro ou inexistente. A dupla vale no **manual/force**; o agendado é policy-driven + run auditado (§3.5). |

---

## 6. Consequências

**Positivas**

- Purge **provável no banco**: DELETE direto fora da janela falha (`42501`/`P0001`) e só a função
  filtrada purga — a fronteira §8.1 é cumprida por construção nas duas trilhas.
- Retenção por tipo **bloqueia** sem reescrever passado: o piso do CHECK segue intocado e
  `AclAuditRetentionIT` segue verde sem afrouxar nada.
- Lotes idempotentes retomáveis (S2) + dry-run default: o primeiro contato em produção conta,
  nunca apaga; falha parcial deixa run `FAILED` auditável, não estado mudo.

**Negativas (declaradas, não escondidas)**

- **B1 — dono da função vira sujeito privilegiado permanente**: no on-prem superuser atual a
  função roda como superuser (mesma credencial do app) — ganho parcial até a separação de
  roles. Em produção com separação, provisionar papel DBA dedicado; nunca o owner sob REVOKE.
- **B2/B3 — forma restrita da função**: sem lock de linha e sem CTE DELETE — quem reescrever a
  função com `SKIP LOCKED`/`USING` verá `42501` em produção não-superuser. É contenção, não defeito.
- **B4 — janela dangling mid-run**: binário deletado com linha ainda viva durante a janela
  falhada é observável e transitório (retomada fecha, S3); `load` nesse estado lança
  `StorageInconsistentException` tipado. Zero-janela exigiria `purge_pending` prévio — não adotado.
- **Dívida DV-4**: `acl_audit_*` segue com **zero** camada no banco (só disciplina de janela via
  porta). Trigger/REVOKE próprios na ACL = dívida separada com dono futuro, não esquecimento.
- Volume de 7 anos sem particionamento nesta onda (gatilho adiado: > ~10M linhas ou purge lento
  provado — mesmo adiamento do C-10). Índice composto `(retention_until, id)` = otimização futura.

**Passa a ser proibido**

1. DELETE/UPDATE direto em `audit_event` fora da janela (§3.2) — fora do purge, o banco recusa.
2. Função guardada com dono sob REVOKE, `search_path` solto ou `GRANT EXECUTE` a `PUBLIC`/app writer.
3. `FOR UPDATE SKIP LOCKED` ou `DELETE … USING (SELECT …)` **dentro** da função (B2/B3).
4. Purge sem linha de run prévia, sem predicado de elegibilidade (§3.3) ou com hold ativo ignorado.
5. Encurtar `retention_until`/relaxar o CHECK de 7 anos por esta onda (D5).
6. Ordem trocada (banco antes de binário) ou lote sem retomada/idempotência provada.
7. Acesso destrutivo cross-module fora das portas de §3.6; trigger novo em `acl_audit_*` sem ADR próprio.

---

## 7. Fora desta decisão

### 7.1 Anonimização LGPD (tombstone, `client_ip`, erasure) — **ADR-002**

Não decidido aqui, e nomeado: tombstone de `app_user` (status `ERASED`), destino de `client_ip`
na janela, erasure de conteúdo vs soft-delete (ADENDO-03) e qualificação jurídica DPO. O ADR-002
depende **deste** ADR: consome a função guardada e a janela aqui congeladas.

### 7.2 Dívidas e continuações nomeadas

- **Trigger/REVOKE próprios em `acl_audit_*`** (DV-4): dívida separada (§6) — esta onda cobre a ACL
  por disciplina de janela via porta, nunca por simetria de DDL.
- **Restore de lixeira / RF32 completo** (Q-04): fora — o purge sob política entra; nenhum endpoint
  de restore pode ressuscitar linha purgada (inexistente) e todo restore futuro exige o gate RF32.
- **Painel de retenção (UI)** (Q-05): fast-follow — operação só por job/API mínima nesta onda.

### 7.3 Outros não-escopos

- Purge de tenant/`company` e de `folders` (sem soft-delete, F7) — delete físico atual segue como está.
- Trilha <7 anos para algum tipo (exige PRD próprio, §5) e particionamento por mês (gatilho em §6).
- Clusterização multi-instância do scheduler (advisory lock single-run basta; reavaliar no C-18).
- Redesenhar `audit_event`/`acl_audit_*` do C-10 — congeladas; este ADR só as consome via janela A2.

---

## 8. Provas exigidas na implementação

Todos em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/retention/`
(declaração de desvio de §8: o programa `:411` e o PRD §8 fixam `it/retention/`; o rascunho
anterior dizia `it/audit/` — corrigido aqui para seguir o programa, precedente de
`it/document/`/`it/accesscontrol/` por assunto), estendendo `AbstractIT` (PostgreSQL real via
Testcontainers + Flyway JVM — o caminho que o spike NÃO executou, §1), mais o gate estático:

| IT | O que **precisa** provar |
|---|---|
| **`RetentionPolicyIT`** | (a) precedência `TYPE > TENANT > GLOBAL` **em documents**: tipo A vencido entra no lote e tipo B não vencido é **bloqueado na mesma execução** (RF-01); (b) piso: linha da trilha dentro dos 7 anos **nunca** purga mesmo com política curta; política `TENANT`/`GLOBAL` com retenção maior **trava** a trilha após os 7 anos da coluna (resolução §3.3 dentro da função — o IT prova também o lote só com cutoff errado do chamador, que **não** apaga); (c) documents: `deleted_at + intervalo` (default 30d sem política aplicável) decide, sem `deleted_at` nunca elegível; (d) trilha sem política `TENANT`/`GLOBAL` aplicável ⇒ intervalo resolvido = piso de 7 anos (fail-closed: nunca libera além da coluna). |
| **`LegalHoldIT`** | (a) item vencido com hold ativo (recurso/tipo/tenant) é **preservado** com motivo registrado (RF-02); (b) ao liberar/expirar o hold, o purge volta a alcançá-lo; (c) hold expirado/liberado não bloqueia; (d) colocação/liberação auditáveis (quem/quando/porquê). |
| **`RetentionPurgeJobIT`** | (a) **função real via Flyway**: DELETE direto fora da janela = `42501`/`P0001`; dentro, só elegíveis saem nos **2 mundos com o tripé §3.2 exato** (superuser Testcontainers: dono=superuser por acidente; não-superuser simulado via `SET LOCAL ROLE` no tripé owner-executor/dono-DBA/chamador-job — nunca `SET ROLE` genérico); (b) exceção mid-window ⇒ rollback restaura linhas **e** trigger `ENABLED` **e a linha de run sobrevive** marcada `FAILED` em tx nova (RF-08 — o rollback nunca apaga o próprio run); (c) reexecução após falha parcial converge ao mesmo estado, sem duplicar nem apagar além do lote (RF-04); (d) dry-run conta com **zero** DELETE; (e) manual sem 2ª confirmação ⇒ **recusado e auditado** `REJECTED`, com as duas ⇒ executa com hash das contagens (RF-03/RF-08); (f) ordem binário→documents→acl→audit_event afirmada por categoria, com janela B4 contabilizada e fechada na retomada; (g) segunda função: `client_ip` só muda dentro da janela e só para o ator do predicado (ADR-002 §3.3, provada aqui no caminho real). |
| **`AclAuditRetentionIT`** (existente) | Segue **verde sem afrouxar o CHECK**: a garantia de 7 anos não regride (RF-06) e o purge child-first (S2) preserva operação com filho vivo. Nota de fixture: a asserção atual "nada expira/purga" (`:175-182`) só pode seguir verde com o job **inerte** no fixture (dry-run/sem política) — a SPEC declara isso explicitamente; job real ligado em fixture compartilhado quebraria a asserção por desenho, não por regressão. |
| Gate estático | **Teste de arquitetura** das portas de §3.6 (precedente `DocumentLockScopeTest`): `audit/impl` só toca `document/api`/`access-control/api`/`identity/api` por porta estreita; `SchemaAlignmentTest` verde p/ as 3 tabelas novas. |

Sinal de rollback do PRD §2: qualquer IT acima mostrando linha não vencida/sob hold apagada,
reexecução não idempotente ou `AclAuditRetentionIT` vermelho reprova o ciclo.

---

## 9. Migração

- **Arquivo** (nome congelado, um único arquivo para esta decisão):
  `backend/audit/dbupdate/src/main/resources/db/migration/audit/V20261218001__create_retention_purge.sql`
  — `V` + `20261218` + `001`, formato V (data AAAAMMDD) + sequencial de 3 dígitos.
- **Justificativa da data `20261218`**: é o primeiro dia útil ≥ 2026-12-16 (mínimo exigido pelo
  lead; `V20261218*` conferido **livre** no repo em 2026-12-15) e **estritamente posterior** à
  convergente do domínio `audit`, `V20261217001` (C-10) — a nova migration é escrita depois do
  §16 (2026-12-15) e do spike, dentro da janela de implementação. `001` inaugura o assunto
  retenção/purge no domínio (nenhuma outra migration C-11 no `audit` compartilha o prefixo).
- **Conteúdo**: DDL de §3.1 (3 tabelas, CHECKs, FKs, índices) + **as duas** funções guardadas
  de §3.2 (`purge_audit_event_batch` e `erase_audit_client_ip_batch`; `SECURITY DEFINER`,
  `search_path` fixo, `REVOKE`/`GRANT EXECUTE` mínimo ao tripé) em **transação única estilo
  Flyway**. **Nenhum** UPDATE/backfill de dado; nenhuma linha de política semeada (política
  nasce vazia = fail-closed, §3.1). A migration **sozinha não entrega** a função pronta no
  mundo com separação de roles: falta o passo DBA `ALTER FUNCTION … OWNER TO <papel-dba>`
  do §3.2 — sem ele o purge falha **negado** (`42501`), nunca aberto (o IT prova os 2 mundos).
- **Regras respeitadas**:
  - `spring.jpa.hibernate.ddl-auto=none` preservado — Flyway é dono do schema; location
    `classpath:db/migration/audit` já vigente (`application.properties:3`) — nenhuma location nova.
  - Idempotência: `IF NOT EXISTS` em tabelas/índices; constraints com nome próprio (`ck_*`/`fk_*`/`uq_*`).
  - O dono privilegiado das funções (B1, E1/E2) é provisionado por DBA **fora** da migration
    (`ALTER FUNCTION … OWNER TO` + grants do tripé, passo obrigatório de deploy registrado no
    runbook) — a migration **não** cria superuser nem concede `DELETE`/`UPDATE` amplo ao role da
    aplicação. Nos mundos atuais (Testcontainers `postgres` superuser; on-prem `atlas`
    superuser) o dono nasce privilegiado por acidente de ambiente; no mundo com separação de
    roles sem o passo DBA, a função nasce dono=`atlas_ecm` sob REVOKE e o purge é **negado**
    (`42501` por dentro, SPIKE v3) — falha fechada, declarada aqui, nunca presumida pronta.
  - O ADR-002 (ordem 2) consome a janela daqui; a migration `ERASED` dele (§9 dele) é em domínio
    distinto (`identity`) — nenhum arquivo é compartilhado entre os ADRs.
- **Gate**: `SchemaAlignmentTest` + os ITs de §8 verdes no `mvn clean install`
  (Docker/Testcontainers PostgreSQL 16 + JDK 21), incluindo o caminho Flyway/JVM real.

---

## 10. Rito de branch/PR — intenção declarada

O template diz "1 ADR = 1 branch = 1 PR (merge humano)". A branch
`adr/prd-retencao-lgpd/01-politica-purge` **já existe localmente** (`@c86b90b`, com PRD aprovado
§16 + RESEARCH + SPIKE S1–S3 GO condicionado). Na retomada de 2026-12-15 o rito executado é o do
C-10 (mesma forma, sem PR remoto — `master` local é a linha de merges, como em `0607fc7`/
`21cb90b`): (1) commit `proposed` deste ADR + `ADR-INDEX.md` nesta branch; (2) merge local na
`master` com aprovação humana do owner (observável na resposta à pergunta registrada no ciclo);
(3) só então `status: accepted` neste arquivo e linha `merged` no índice, no mesmo passo do
fechamento do ciclo. Enquanto `proposed`, o índice registra `merge = aguardando revisão humana`
— o ledger não afirma artefato que não existe. O merge é, e permanece, **humano**. A branch 02
nasce do merge deste ADR (§10 do ADR-002); o ADR-002 só é aceito depois (ordem 2 no índice).

**Perguntas abertas:** nenhuma herdada em aberto para esta decisão — Q-01/Q-03/Q-04/Q-05/Q-06
foram decididas pelo owner em 2026-12-15 (§16); PRE-02/PRE-03/PRE-06 foram provadas como desenho
pelo spike S1–S3 (GO condicionado B1–B4) e viram prova de IT real em §8.
