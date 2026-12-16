# SPIKE S1–S3 — Retenção/LGPD C-11 (prd-retencao-lgpd)

> **Tarefa**: spike S1–S3 do C-11 (RESEARCH §6, 4h) com veredito GO/NO-GO por experimento.
> **Escopo cumprido**: este relatório é a entrega inteira — ZERO código de produção, ZERO migration permanente, ZERO commit. Postgres 16 descartável via Docker; nenhum container pré-existente tocado (`shared-postgres-dev` intacto). Comandos somente-leitura no repo exceto este `SPIKE.md` (scripts temporários `SPIKE-fn-tmp.*` na raiz foram removidos ao fim — ver §6).
> **Data da execução**: 2026-12-15 (America/Sao_Paulo).
> **Ambiente**: Docker 29.10.1; imagem `postgres:16-alpine` (PostgreSQL 16.9, x86_64-pc-linux-musl) — mesma linhagem do Testcontainers do projeto (`AbstractIT` usa `postgres:16-alpine`); container `atlas-spike-c11` descartável criado e removido ao fim (verificado vazio).
> **Refs**: `.spec/prd/prd-retencao-lgpd/PRD.md` (RF-01..09, PRE-01..06, Q-01..06) + `RESEARCH.md` §2 (A2/A1/A3), §4 (ordem binário→documents→acl_audit_*→audit_event), §6 (S1–S3), §7 (piso 7y); spike arquivado C-10 `.spec/archive/20261215-prd-auditoria-append-only/SPIKE.md` (S4/A2 — janela 2 passos em PG16.9 descartável).
> **O que este spike NÃO prova**: o caminho JVM/Flyway/Testcontainers real (nenhum IT foi criado nem executado — proibido tocar produção). A migration REAL `V20261217001` foi aplicada num PG descartável com stub `company(id)`, via `psql --single-transaction` como `atlas_ecm` não-superuser (equivalente tx-única estilo Flyway), e a função de purge foi criada fora do Flyway. A diferença Flyway-vs-psql é declarada em cada veredito.

## 0. Veredito global

**GO condicionado** — S1/S2/S3 respondidos com comando literal; o stop do RESEARCH §6 ("S1 falhar nos 2 mundos ⇒ fallback A1") **não disparou** porque A2 fechou no mundo superuser e o fallback A1 fechou no mundo não-superuser no mesmo setup. A recomendação A2 do RESEARCH fica **parcialmente** sustentada: a função guardada funciona, mas **não** com o mundo não-superuser puro (`atlas_ecm` dono com REVOKE vigente) — exige dono privilegiado da função (ver achado B1).

- **S1 — GO condicionado (B1/B2/B3)**: migration real aplica em tx única como `atlas_ecm`; DELETE direto = 42501 (não-superuser) e P0001 (superuser); função `SECURITY DEFINER` purga só elegíveis, mas **só** com dono `postgres` (superuser) — com dono `atlas_ecm` falha 42501 por dentro. Rollback por exceção restaura linhas+trigger `O`; INSERT concorrente durante a janela ok. Fallback A1 (grant-back+DISABLE) provado no mesmo setup.
- **S2 — GO**: FK RESTRICT real barra apagar operação com evento vivo; purge child-first com guarda `NOT EXISTS` preserva a operação vencida com filho não vencido; falha injetada no lote 2 rola back sem desfazer o lote 1 e a retomada não duplica (re-run = `DELETE 0`). EXPLAIN usa `idx_*_retention_until` (Incremental Sort) — cursor sustentável sem índice novo neste volume.
- **S3 — GO condicionado (B4)**: `LocalFileSystemContentStorage.delete` em chave ausente é no-op idempotente **provado executando o código compilado** (jshell, JDK local) — `Files.deleteIfExists` + `IOException` engolido com WARN. Ordem binário-primeiro com falha no meio: o ponteiro pendente **existe durante** a janela falhada (binário já deletado, linha ainda viva) e **some após retomada concluída** — nunca há linha apontando para binário faltante após uma retomada completa; a janela mid-run exige que o job trate load de doc em purge como `StorageInconsistent` transitório (ver B4).

**Condições para o ADR/SPEC (não são NO-GO do spike)**:
1. **B1 — dono da função `SECURITY DEFINER`**: no mundo não-superuser, dono=`atlas_ecm` (com `REVOKE DELETE` vigente sobre a própria tabela) ⇒ a função falha 42501 por dentro, mesmo com trigger DISABLED. A função precisa de dono com `DELETE` efetivo (superuser `postgres` no Testcontainers/on-prem atual, ou role DBA dedicada sem REVOKE). Em produção com separação de roles, provisionar a função como role privilegiada separada — nunca como o owner sob REVOKE.
2. **B2 — `FOR UPDATE SKIP LOCKED` é incompatível com o REVOKE**: a variante com lock de linha falhou 42501 na checagem de privilégio do chamador (antes de qualquer linha). A forma que fechou separa SELECT e DELETE e **não** faz lock de linha; concorrência é coberta por cursor keyset + lotes curtos + `pg_try_advisory_lock` single-run (RESEARCH §4.3), não por `SKIP LOCKED` dentro da função sob REVOKE.
3. **B3 — separação SELECT/DELETE na função**: `DELETE … USING (SELECT …)` no mesmo statement checa privilégio do chamador (42501) mesmo em `SECURITY DEFINER`. A função deve materializar os ids (`array_agg`) num statement e deletar noutro.
4. **B4 — janela dangling em S3**: binário-primeiro deixa, entre o delete do binário e o delete da linha, uma janela em que a linha aponta para binário ausente. Se a retomada for concluída, nenhuma janela persiste; se o processo morrer no meio, a próxima execução retoma (delete idempotente) e fecha. O job deve logar/contabilizar a janela e nunca servir `load` para doc em purge sem tratar `StorageInconsistentException` como transitório-retryable.

---

## 1. Método (comandos literais reproduzíveis)

Setup de cada rodada: container descartável `atlas-spike-c11`, roles como `postgres`/superuser:

```bash
docker rm -f atlas-spike-c11 2>/dev/null; docker run -d --name atlas-spike-c11 -e POSTGRES_USER=postgres -e POSTGRES_PASSWORD=spike -e POSTGRES_DB=spike_c11 postgres:16-alpine
# aguardar pg_isready; versão observada: PostgreSQL 16.9 on x86_64-pc-linux-musl
docker exec -i atlas-spike-c11 psql -X -U postgres -d spike_c11 -v ON_ERROR_STOP=1 <<'SQL'
CREATE ROLE atlas_ecm LOGIN PASSWORD 'atlas';
CREATE ROLE retention_job LOGIN PASSWORD 'jobpw';
CREATE ROLE app_writer LOGIN PASSWORD 'apppw';
GRANT CREATE ON SCHEMA public TO atlas_ecm;
GRANT CREATE ON SCHEMA public TO retention_job;
GRANT CREATE ON SCHEMA public TO app_writer;
SQL
# stub mínimo p/ FK da migration real (company(id) existe no schema real; aqui só o id):
docker exec -i atlas-spike-c11 psql -X -U postgres -d spike_c11 -v ON_ERROR_STOP=1 -c "CREATE TABLE company (id UUID PRIMARY KEY); GRANT SELECT, INSERT, REFERENCES ON company TO atlas_ecm;"
docker cp backend/audit/dbupdate/src/main/resources/db/migration/audit/V20261217001__create_audit_event.sql atlas-spike-c11:/tmp/v20261217001.sql
docker exec -i atlas-spike-c11 psql -X -U atlas_ecm -d spike_c11 -v ON_ERROR_STOP=1 --single-transaction -f /tmp/v20261217001.sql
# provisão DBA do role que a migration guardada só cria com CREATEROLE (WARNING observado — ver §2):
docker exec -i atlas-spike-c11 psql -X -U postgres -d spike_c11 -v ON_ERROR_STOP=1 -c "CREATE ROLE audit_event_writer NOLOGIN; REVOKE UPDATE, DELETE, TRUNCATE ON audit_event FROM audit_event_writer; GRANT INSERT, SELECT ON audit_event TO audit_event_writer; GRANT INSERT, SELECT ON audit_event TO app_writer; GRANT USAGE ON SCHEMA public TO app_writer, retention_job;"
```

Notas de fidelidade: (i) `--single-transaction` replica a tx única do Flyway (`spring.flyway` em `application.properties:2-5`, 8 locations incluindo `classpath:db/migration/audit`) sem executar o Flyway JVM — limite declarado. (ii) A migration real `V20261217001` foi lida integralmente (135 linhas) e aplicada **sem edição**; o arquivo `V20260924002__create_acl_audit.sql` (access-control) idem em S2. (iii) Blocos de afirmação usam `ON_ERROR_STOP=0` para que uma falha esperada não aborte os passos seguintes (equivalente a afirmar a exceção no IT). (iv) Falhas com `SELECT 1/0` são injeção de exceção mid-window (equivalente a `RAISE` no corpo do job).

---

## 2. S1 — A2 no caminho real (Flyway-like, 2 mundos): **GO condicionado**

**Afirmação (RESEARCH §6/S1)**: migration cria função `SECURITY DEFINER` (search_path fixo, EXECUTE só ao role do job); sob superuser (Testcontainers) **e** sob não-superuser (`SET ROLE`): DELETE direto = 42501/P0001; função purga só elegíveis; exceção no meio da janela ⇒ rollback + trigger ENABLED; INSERT concorrente durante a janela ok. Se S1 falhar nos 2 mundos ⇒ fallback A1 no mesmo setup.

### 2.1 Migration real como `atlas_ecm` (tx única estilo Flyway)

```sql
-- stub company(id) como postgres (FK fk_audit_event_company -> company(id) RESTRICT, V20261217001:62-63)
CREATE TABLE company (id UUID PRIMARY KEY);
GRANT SELECT, INSERT, REFERENCES ON company TO atlas_ecm;  -- REFERENCES exigido: sem ele, CREATE TABLE falha 42501 "permission denied for table company" (observado)
-- migration REAL sem edição:
docker exec -i atlas-spike-c11 psql -X -U atlas_ecm -d spike_c11 -v ON_ERROR_STOP=1 --single-transaction -f /tmp/v20261217001.sql
```

Saída resumida:

```
CREATE TABLE / CREATE INDEX x4 / CREATE FUNCTION / DROP TRIGGER / CREATE TRIGGER / DO / DO   APPLY_EXIT=0
NOTICE: trigger "trg_audit_event_append_only" ... does not exist, skipping   (idempotência batch 2.1, :105)
WARNING: audit_event_writer not created: migration user atlas_ecm lacks CREATEROLE; provision the role as DBA ...  (:123-124 — guard batch 2.1 funcionando)
tableowner(audit_event)=atlas_ecm ; audit_event_writer ausente após a migration (provisão DBA feita no setup, acima)
has_table_privilege(atlas_ecm): INSERT=t SELECT=t UPDATE=f DELETE=f   (REVOKE morde o owner não-superuser — spike C-10 A1 confirmado na migration real)
pg_trigger: trg_audit_event_append_only tgenabled=O
```

Leitura: a migration real aplica como `atlas_ecm` não-superuser em tx única (com o stub `company`). O `WARNING` de CREATEROLE é o comportamento desenhado (:36-40) — em produção o role deve ser provisionado por DBA; no spike foi. Este é o **mundo não-superuser**; o **mundo superuser** (Testcontainers) é exercitado via conexão `postgres` + `SET ROLE`, como no C-10/S3.

Seeds (como `atlas_ecm`, CHECK `retention_until = occurred_at + 7 years` em :89-91 respeitado):

```sql
INSERT ... 'S1_ELIGIBLE_OLD' occurred_at=now()-10y retention_until=now()-3y  -- elegível (vencido)
INSERT ... 'S1_FRESH'       occurred_at=now()     retention_until=now()+7y -- não elegível
-- SELECT action, retention_until < now() AS eligible: S1_ELIGIBLE_OLD=t, S1_FRESH=f (chk_ok=t nas duas)
```

### 2.2 DELETE direto nos 2 mundos (esperado: 42501 / P0001)

```sql
-- (a) atlas_ecm (owner não-superuser, REVOKE vigente) — camada privilégio:
DELETE FROM audit_event WHERE action='S1_ELIGIBLE_OLD';
-- ERROR: permission denied for table audit_event   (42501) exit=1, count segue 2
-- (b) escritor direto NÃO é membro de audit_event_writer (SET ROLE falha 42501 "permission denied to set role") —
--     a forma IT correta é SET ROLE a partir da sessão superuser (Testcontainers):
-- (c) SET ROLE a partir de postgres (forma do harness IT em AbstractIT, superuser postgres):
SET ROLE audit_event_writer; SELECT current_user, session_user;  -- audit_event_writer | postgres
DELETE FROM audit_event WHERE action='S1_ELIGIBLE_OLD';
-- ERROR: permission denied for table audit_event   (42501) — a sessão superuser NÃO deleta como writer; RESET ROLE restaura
-- (d) superuser postgres direto — privilégio ignorado, trigger barra (P0001):
DELETE FROM audit_event WHERE action='S1_ELIGIBLE_OLD';
-- ERROR: audit_event is append-only  CONTEXT: audit_event_append_only() line 1 at RAISE   (P0001) exit=1, count=2
```

**Resultado 2.2: PASS nos 2 mundos.** Não-superuser é barrado por privilégio (42501) antes de qualquer linha; superuser é barrado pelo trigger (P0001) — defesa em profundidade real, como no C-10.

### 2.3 Função SECURITY DEFINER — três formas testadas, uma fecha (B1/B2/B3)

Forma testada (search_path fixo `public, pg_temp`; EXECUTE só ao `retention_job`):

```sql
CREATE OR REPLACE FUNCTION purge_audit_event_eligible(p_batch_limit int DEFAULT 500, p_cutoff timestamptz DEFAULT now())
RETURNS bigint LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp AS $$ ... $$;
REVOKE ALL ON FUNCTION purge_audit_event_eligible(int, timestamptz) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION purge_audit_event_eligible(int, timestamptz) TO retention_job;
-- has_function_privilege('retention_job',...)=t ; has_function_privilege('app_writer',...)=f
-- app_writer chamando direto: ERROR permission denied for function purge_audit_event_eligible (42501) — EXECUTE restrito provado
```

| Forma | Corpos | Trigger ENABLED | Trigger DISABLED | Diagnóstico |
|---|---|---|---|---|
| v1/v2 (dono `atlas_ecm`) | `WITH doomed AS (SELECT … FOR UPDATE SKIP LOCKED …) DELETE … USING` e depois sem lock | 42501 por dentro | 42501 por dentro | CTE `SELECT…DELETE` no mesmo statement checa privilégio do **chamador** (sem SELECT/DELETE na tabela); `FOR UPDATE` idem |
| v3 (dono `atlas_ecm`) | `array_agg` (SELECT) + `DELETE … ANY(ids)` separados | 42501 na linha do DELETE | 42501 na linha do DELETE | SELECT por dentro passa (owner tem SELECT); DELETE falha: o owner sob `REVOKE DELETE` não tem DELETE efetivo — SECURITY DEFINER executa como o owner |
| **v4 (dono `postgres`)** | idem v3 | **P0001** (`audit_event is append-only`) | **`deleted=1`; sobram `S1_CONCURRENT,S1_FRESH`** | Dono privilegiado com DELETE efetivo: só o trigger barra; com DISABLE, purga **só** elegíveis |

Comandos literais da forma que fechou (v4):

```sql
-- criar como postgres (arquivo /tmp/purge-fn.sql, mesmo corpo de v3 + DROP prévio):
DROP FUNCTION IF EXISTS purge_audit_event_eligible(int, timestamptz);
CREATE OR REPLACE FUNCTION purge_audit_event_eligible(p_batch_limit int DEFAULT 500, p_cutoff timestamptz DEFAULT now())
RETURNS bigint LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp
AS $fn$ DECLARE v_deleted bigint; v_ids uuid[]; BEGIN
  SELECT array_agg(event_id) INTO v_ids FROM (SELECT event_id FROM audit_event WHERE retention_until < p_cutoff ORDER BY retention_until, event_id LIMIT p_batch_limit) s;
  IF v_ids IS NULL THEN RETURN 0; END IF;
  DELETE FROM audit_event WHERE event_id = ANY(v_ids);
  GET DIAGNOSTICS v_deleted = ROW_COUNT; RETURN v_deleted; END; $fn$;
REVOKE ALL ON FUNCTION purge_audit_event_eligible(int, timestamptz) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION purge_audit_event_eligible(int, timestamptz) TO retention_job;
-- pg_proc: owner=postgres prosecdef=t proconfig={search_path=public, pg_temp}
SELECT purge_audit_event_eligible(500, now());            -- como retention_job, trigger ENABLED:
-- ERROR audit_event is append-only  CONTEXT: audit_event_append_only() RAISE + "DELETE FROM audit_event WHERE event_id = ANY(v_ids)"  (P0001)
ALTER TABLE audit_event DISABLE TRIGGER trg_audit_event_append_only;  -- como atlas_ecm (owner): OK, tgenabled O->D
SELECT purge_audit_event_eligible(500, now()) AS deleted;  -- como retention_job, trigger DISABLED:
-- deleted=1 ; restantes: S1_CONCURRENT,S1_FRESH (só o elegível saiu — predicado no banco provado)
ALTER TABLE audit_event ENABLE TRIGGER trg_audit_event_append_only;   -- como atlas_ecm: OK, volta O
```

**Achados B1/B2/B3**: (B2) `FOR UPDATE SKIP LOCKED` dentro da função sob REVOKE falha 42501 na checagem do chamador — não usar lock de linha na função; (B3) `DELETE … USING (SELECT…)` no mesmo statement idem — separar SELECT e DELETE; (B1) mesmo separando, dono=`atlas_ecm` sob REVOKE não deleta por dentro — a função precisa de dono com DELETE efetivo. No on-prem superuser atual e no Testcontainers (superuser `postgres`), o dono natural é o próprio superuser da infra — ganho parcial até separação de roles (RESEARCH §2/A2 já previa; PRE-06).

### 2.4 Exceção no meio da janela ⇒ rollback + trigger ENABLED

```sql
-- script /tmp/rollback.sql como postgres (sessão superuser; arquivo p/ evitar escape de DO/$$ no heredoc):
BEGIN;
ALTER TABLE audit_event DISABLE TRIGGER trg_audit_event_append_only;
SELECT purge_audit_event_eligible(500, now()) AS purged_inside_tx;   -- 1 (S1_ELIGIBLE3 some dentro da tx)
SELECT string_agg(action,',' ORDER BY action) FROM audit_event;      -- inside: S1_CONCURRENT,S1_FRESH
SELECT 1/0;                                                          -- ERROR division by zero (injeção mid-window)
ROLLBACK;
SELECT tgname, tgenabled FROM pg_trigger WHERE tgname='trg_audit_event_append_only';  -- O
SELECT string_agg(action,',' ORDER BY action) FROM audit_event;      -- after: S1_CONCURRENT,S1_ELIGIBLE3,S1_FRESH (linha restaurada)
```

Leitura: o `DISABLE TRIGGER` é DDL transacional — o rollback restaura **linhas e trigger** atomicamente. A janela falha-fechada não deixa trigger DISABLED órfão. (Nuance observada: um script concorrente abortado por heredoc deixou `tgenabled=D` após COMMIT forçado do cliente — normalizado com `ENABLE` explícito ao fim; o job deve sempre fechar a janela com ENABLE no caminho feliz e confiar no rollback no caminho de exceção.)

### 2.5 INSERT concorrente durante a janela

```sql
docker exec -i atlas-spike-c11 psql -X -U app_writer -d spike_c11 -c "INSERT INTO audit_event (...) VALUES (..., 'S1_CONCURRENT', occurred_at=now(), retention_until=now()+7y);"
-- durante a janela com trigger DISABLED (sessão A): INSERT 0 1 como app_writer (só INSERT/SELECT) — OK, count 2->3
-- forma concorrente real (sessão A em tx aberta com DISABLE não-commitado, sessão B app_writer):
--   sessão B INSERT ... 'S1_CONCURRENT2' -> INSERT 0 1 (conc_insert_exit=0), linha visível após commit da sessão A
```

Leitura: escritas da aplicação não são afetadas pela janela (a janela só mexe no trigger de UPDATE/DELETE; INSERT nunca foi barrado). O purge não bloqueia produtores.

### 2.6 Fallback A1 provado no mesmo setup (mesmo que S1 não tenha falhado nos 2 mundos)

```sql
BEGIN;  -- como atlas_ecm (owner não-superuser)
ALTER TABLE audit_event DISABLE TRIGGER trg_audit_event_append_only;
GRANT DELETE ON audit_event TO atlas_ecm;
DELETE FROM audit_event WHERE retention_until < now();   -- DELETE 1 (só elegível)
REVOKE DELETE ON audit_event FROM atlas_ecm;
ALTER TABLE audit_event ENABLE TRIGGER trg_audit_event_append_only;
COMMIT;  -- exit 0; restantes S1_CONCURRENT,S1_FRESH ; tgenabled=O
DELETE FROM audit_event WHERE action='S1_FRESH';  -- como atlas_ecm pós-janela: ERROR permission denied (42501) — janela fechada restaura o desenho
```

**Veredito S1: GO condicionado.** A2 fecha nos dois mundos **desde que** o dono da função seja privilegiado (v4/`postgres`); no mundo não-superuser puro com dono sob REVOKE, A2 falha e A1 é o caminho provado. O ADR (a) deve registrar: função como role privilegiada separada (nunca o owner sob REVOKE), sem `FOR UPDATE`/`USING`-CTE na função, ou A1 como mecanismo do mundo não-superuser. Stop do RESEARCH §6 não disparou (A2 não falhou nos 2 mundos — falhou num mundo e numa forma de dono; A1 cobre o resíduo).

---

## 3. S2 — Lote paginado real com FK RESTRICT: **GO**

**Afirmação (RESEARCH §6/S2)**: operação vencida com evento não vencido FICA; falha injetada no lote 2 ⇒ retomada sem duplicar; EXPLAIN do cursor `(retention_until, id)` usa o índice.

Schema real aplicado sem edição (`V20260924002__create_acl_audit.sql`, `docker cp` + `psql -f` como postgres; stub `company` já existia):

```sql
-- fk confirmada: fk_acl_audit_event_operation_company FOREIGN KEY (operation_id, company_id)
--   REFERENCES acl_audit_operation(operation_id, company_id) ON DELETE RESTRICT
-- seeds: op1 vencida + evento filho FRESH; op2 vencida + evento filho vencido; op3 vencida sem filho (ops=3, evts=2)
DELETE FROM acl_audit_operation WHERE idempotency_key='s2-op-old-freshchild';
-- ERROR: update or delete on table "acl_audit_operation" violates foreign key constraint "fk_acl_audit_event_operation_company" ... still referenced (RESTRICT barra)
WITH doomed AS (SELECT event_id FROM acl_audit_event WHERE retention_until < now() ORDER BY retention_until, event_id LIMIT 500)
DELETE FROM acl_audit_event e USING doomed d WHERE e.event_id=d.event_id;   -- DELETE 1 (só o filho vencido)
WITH doomed AS (SELECT o.operation_id FROM acl_audit_operation o WHERE o.retention_until < now()
  AND NOT EXISTS (SELECT 1 FROM acl_audit_event e WHERE e.operation_id=o.operation_id AND e.company_id=o.company_id)
  ORDER BY o.retention_until, o.operation_id LIMIT 500)
DELETE FROM acl_audit_operation o USING doomed d WHERE o.operation_id=d.operation_id;  -- DELETE 2 (op2+op3; op1 FICA com filho vivo)
-- remaining_ops=s2-op-old-freshchild ; remaining_events=1
```

Falha no lote 2 + retomada (5 ops vencidas sem filhos, lote=`LIMIT 2`):

```sql
-- lote 1 (tx própria): DELETE 2 -> restam s2-batch-2,s2-batch-3,s2-batch-4,s2-op-old-freshchild
-- lote 2 (/tmp/s2-batch2.sql): BEGIN; DELETE 2; SELECT 1/0; ROLLBACK;
--   -> ERROR division by zero; após rollback restam s2-batch-2,s2-batch-3,s2-batch-4,s2-op-old-freshchild (lote 1 intacto, lote 2 desfeito)
-- retomada (LIMIT 500): DELETE 3 -> resta só s2-op-old-freshchild (events=1) — sem duplicar, sem perder
-- re-run idempotente: DELETE 0
```

EXPLAIN do cursor (volume realista do spike: 20.000 linhas vencidas + ANALYZE; INSERT via generate_series respeitando o CHECK de 7 anos):

```sql
EXPLAIN (COSTS OFF) SELECT event_id FROM audit_event WHERE retention_until < now() ORDER BY retention_until, event_id LIMIT 500;
-- Limit -> Incremental Sort (Sort Key: retention_until, event_id; Presorted Key: retention_until)
--   -> Index Scan using idx_audit_event_retention_until  Index Cond: (retention_until < now())
EXPLAIN (COSTS OFF) SELECT event_id FROM audit_event WHERE retention_until < now() AND (retention_until, event_id) > ('2030-01-01'::timestamptz, '0...'::uuid) ORDER BY retention_until, event_id LIMIT 500;
-- Limit -> Incremental Sort -> Index Scan idx_audit_event_retention_until
--   Index Cond: ((retention_until < now()) AND (retention_until >= '2030-01-01')) + Filter ROW(...) > ROW(...)
-- índices existentes: idx_audit_event_retention_until, idx_acl_audit_operation_retention_until, idx_acl_audit_event_retention_until (só retention_until)
```

Leitura: o cursor keyset é **sustentado** pelo índice simples — o planner faz Index Scan + Incremental Sort só para desempatar `event_id` dentro do mesmo `retention_until` (presorted). Não há Seq Scan nem sort total no volume testado. **Ressalva de escala**: 20k linhas não provam 10M; se a SPEC projetar volumes grandes, um índice composto `(retention_until, event_id)` elimina o Incremental Sort — decisão de custo, não correção (o stop do RESEARCH §6 — índice não sustentar o cursor — não disparou).

**Veredito S2: GO.**

---

## 4. S3 — `ContentStorage.delete` idempotente + ordem binário-primeiro: **GO condicionado**

**Afirmação (RESEARCH §6/S3)**: `delete` em chave ausente = no-op? Ordem binário-primeiro com falha no meio do lote: nenhuma linha aponta p/ binário faltante após retomada.

### 4.1 Leitura do código (fonte, sem edição)

- Porta: `backend/document/api/.../port/ContentStorage.java:14` — `void delete(UUID companyId, String storageKey)` (sem `throws` declarado).
- Impl: `backend/document/impl/.../infra/storage/LocalFileSystemContentStorage.java:95-101` — `Files.deleteIfExists(resolve(...))` dentro de `try/catch (IOException)` que só loga WARN (`DELETE_FILE_FAIL`) e **não** relança. `deleteIfExists` retorna `false` (sem exceção) para caminho ausente — no-op por construção do JDK.
- `resolve():103-113` valida prefixo da chave e barra traversal com `StorageInconsistentException` (delete de chave malformada **lança** — comportamento correto, não é o caso ausente-válida).
- `load():79-80` lança `StorageInconsistentException` ("content missing") se o arquivo sumiu — é o sintoma observável de dangling pointer.

### 4.2 Execução do código compilado (jshell, sem tocar produção)

Limite honesto: o repo não foi recompilado nem instrumentado; o probe carregou as **classes já compiladas** em `target/classes` (`LocalFileSystemContentStorage` + `ContentStorage` + `commons/api`) via JShell (JDK 25 local; o build formal exige JDK 21 — o probe é leitura/execução descartável, não build). Construtor package-private acessado por reflexão dentro do próprio probe. Classpath: `document/impl/target/classes:document/api/target/classes:commons/api/target/classes:slf4j-api-2.0.17:spring-core/beans/context/web-7.0.10`.

```java
// SPIKE-fn-tmp.jsh (descartável, removido ao fim):
var dir = Files.createTempDirectory("spike-c11-storage");
LocalFileSystemContentStorage storage = /* ctor(Path) via reflexão com setAccessible */;
var company = UUID.fromString("11111111-1111-4111-8111-111111111111");
var key = company + "/ab/" + "c".repeat(64);
storage.delete(company, key);  System.out.println("DELETE_ABSENT_1 OK");
storage.delete(company, key);  System.out.println("DELETE_ABSENT_2 OK idempotent");
System.out.println("EXISTS_ABSENT=" + storage.exists(company, key));
try { storage.delete(company, "../escape"); } catch (Exception e) { System.out.println("DELETE_TRAVERSAL throws " + e.getClass().getSimpleName()); }
var stored = storage.store(new ByteArrayInputStream("hello-spike".getBytes()), company, "a.txt", "text/plain");
System.out.println("STORED exists=" + storage.exists(company, stored.storageKey()));
storage.delete(company, stored.storageKey()); System.out.println("AFTER_DELETE exists=" + storage.exists(company, stored.storageKey()));
storage.delete(company, stored.storageKey()); System.out.println("DELETE_AGAIN OK exists=" + storage.exists(company, stored.storageKey()));
try { storage.load(company, stored.storageKey()); } catch (Exception e) { System.out.println("LOAD_AFTER_DELETE throws " + e.getClass().getSimpleName()); }
// saída literal:
// DELETE_ABSENT_1 OK / DELETE_ABSENT_2 OK idempotent / EXISTS_ABSENT=false
// DELETE_TRAVERSAL throws StorageInconsistentException
// STORED exists=true / AFTER_DELETE exists=false / DELETE_AGAIN OK exists=false
// LOAD_AFTER_DELETE throws StorageInconsistentException / PROBE_DONE
```

**Resultado 4.2: PASS.** Delete em chave ausente (válida) é no-op silencioso e repetível; delete repetido após sucesso idem. Chave com traversal lança (correto). `load` pós-delete lança `StorageInconsistentException` — o dangling pointer, quando existe, é observável e tipado.

### 4.3 Ordem binário-primeiro com falha no meio (FS+SQL equivalentes)

Equivalente FS (Python sobre diretório temporário, espelhando `unlink(missing_ok=True)` = semântica de `deleteIfExists`): 3 docs, binários deletados doc1→doc2→(falha)→retomada doc2/doc3.

```
True doc1 binary deleted -> row delete OK
True doc2 binary deleted
INJECTED FAILURE after doc2 binary delete, before doc2 row delete
mid-run: doc2 row alive + binary exists=False -> DANGLING POINTER present mid-run
mid-run: doc3 binary exists=True (untouched)
True resume: doc2 binary delete again (idempotent no-op) -> row delete OK
True resume: doc3 binary deleted -> row delete OK
final: all binaries gone=True
True re-run: doc1 delete again idempotent
```

Espelho SQL (tabela `spike_doc(id, storage_key, deleted_at)`, mesma disciplina de lotes): lote doc1 commita (`DELETE 1`, restam 2,3); retomada apaga os elegíveis restantes (`DELETE 2`, `rows_left=0`); re-run `DELETE 0`.

**Leitura precisa do critério**: a frase do RESEARCH §6/S3 ("nenhuma linha aponta p/ binário faltante **após retomada**") é **verdadeira para retomada concluída** e **falsa durante a janela falhada** — entre o delete do binário e o delete da linha há dangling pointer por desenho da ordem binário-primeiro. É o preço conhecido da ordem (a alternativa banco-primeiro vazaria binário órfão sem ponteiro, RESEARCH §4.4).

**Veredito S3: GO condicionado (B4).** Idempotência provada no código compilado; a SPEC deve exigir: (i) job trata `load` de doc em purge como transitório, (ii) run auditado conta janelas pendentes, (iii) retomada é o fechamento — nunca deixar janela aberta sem próximo run agendado. Se a SPEC quiser zero-janela, precisa de marcação `purge_pending` prévia (stop do RESEARCH §6 — desnecessária se B4 for aceita como está).

---

## 5. Impacto no parecer do RESEARCH (anexo técnico)

- **Stop global NÃO disparou**: S1 não falhou nos 2 mundos (A2 fechou com dono privilegiado; A1 fechou no mundo não-superuser). O parecer permanece **APTO com spike cumprido**; nenhuma evidência volta ao gate por falha de mecanismo.
- **Correção de desenho para o ADR (a)**: a recomendação "A2 primário" precisa da qualificação B1 (dono privilegiado da função) e B2/B3 (forma do corpo). Sem isso, a SPEC nasceria com a função como `atlas_ecm` e falharia 42501 em produção não-superuser — exatamente o modo de falha que o spike existe para pegar.
- **PRE-06 reforçada**: até separação de roles, a garantia forte é trigger+janela (superuser ignora REVOKE); a função como `postgres`/DBA separada é desenho de deploy, não detalhe.
- **S2 sem índice novo**: cursor sustentável nos 3 índices atuais; composto `(retention_until, id)` é otimização futura, não gate.
- **S3 sem código novo**: idempotência já existe na impl; o trabalho da SPEC é disciplina de retomada/contagem (B4), não tolerância de delete.

---

## 6. Limpeza e ausência de efeitos colaterais

- Containers: `atlas-spike-c11` removido ao fim (`docker rm -f atlas-spike-c11`; `docker ps -a --filter name=atlas-spike-c11` vazio) — nenhum Postgres descartável remanescente; `shared-postgres-dev` e demais containers pré-existentes não tocados.
- Árvore: scripts temporários `SPIKE-fn-tmp.sql/.jsh/.py` na raiz removidos; nenhum arquivo de produção/migration/teste criado ou editado; o **único** arquivo novo atribuível a este spike é este `SPIKE.md`. Nenhum commit realizado.
- `git status` no escopo ao fim: `.spec/prd/prd-retencao-lgpd/` segue não-rastreado (baseline pré-existente: PRD.md + RESEARCH.md + check-prd-output.txt anterior ao spike) acrescido deste `SPIKE.md`; nenhuma alteração em `backend/` ou migrations.

## 7. Reprodução rápida

Repetir os comandos literais das seções 1–4 num container `postgres:16-alpine` descartável (`atlas-spike-c11`, removido ao fim) + jshell sobre as classes compiladas em `target/classes` (seção 4.2). Os arquivos SQL/JShell/Python do spike são reproduzíveis a partir dos literais deste relatório.

> Este spike não aprova o PRD (§16 é humano, INV-3) nem autoriza o código do C-11: entrega a evidência S1–S3 para os ADRs (a)/(b); a SPEC consome os vereditos acima.
