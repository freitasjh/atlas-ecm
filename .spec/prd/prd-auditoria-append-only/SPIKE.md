# SPIKE S1–S4 — Imutabilidade audit_event (C-10, Alternativa A)

> **Tarefa**: spike de imutabilidade S1–S4 do C-10 (RESEARCH §7, bitola 4h) com veredito GO/NO-GO por experimento.
> **Escopo cumprido**: este relatório é a entrega inteira — ZERO código de produção, ZERO migration permanente, ZERO commit. Experimentos rodaram fora da árvore (SQL avulso via `docker run` em Postgres 16 descartável); nenhum IT temporário foi criado; nenhum arquivo do repo foi editado além deste `SPIKE.md`.
> **Data da execução**: 2026-12-15 (America/Sao_Paulo).
> **Ambiente**: Docker 29.10.1; imagem `postgres:16-alpine` (PostgreSQL 16.9, x86_64-pc-linux-musl) — mesma linhagem do Testcontainers do projeto (PostgreSQL 16-alpine); container `atlas-spike-c10` criado e removido em cada rodada (verificado vazio ao fim).
> **Refs**: `.spec/prd/prd-auditoria-append-only/RESEARCH.md` §4 (desenho) e §7 (spike); `DatabaseCleaner.java:34` (`TRUNCATE TABLE … RESTART IDENTITY CASCADE` como superuser, sem `flyway_schema_history`).

## 0. Veredito global

**GO (com duas condições registradas para o ADR/SPEC)** — o stop global do RESEARCH §7 **não** disparou: S1 funcionou (ver achado A1, que muda a justificativa, não o resultado).

- **S1 — GO** (com ressalva A1): DDL mínimo como `atlas_ecm` (owner==app, não-superuser) aplica em tx única estilo Flyway; INSERT ok; UPDATE/DELETE falham.
- **S2 — GO**: `TRUNCATE … CASCADE` como superuser limpa `audit_event` (e dependentes) sem trigger BEFORE TRUNCATE, preservando `flyway_schema_history` — o `DatabaseCleaner` não quebra.
- **S3 — GO**: `SET ROLE`/`SET LOCAL ROLE` para role restrito (só INSERT/SELECT) funciona em sessão IT-like; UPDATE/DELETE/TRUNCATE falham com 42501 por privilégio.
- **S4 — GO condicionado** (condição A2): `DISABLE/ENABLE TRIGGER` como owner funciona, **mas**, com o REVOKE aplicado, `DISABLE` sozinho não libera o purge (42501) — a emenda C-11 precisa de grant-back temporário **ou** função `SECURITY DEFINER` guardada (ambos provados em R2-C2/R2-C3b).

**Condições para ADR/SPEC (não são bloqueios do spike)**:
1. **A1 — corrigir a premissa F16 do RESEARCH §4**: no PostgreSQL, `REVOKE UPDATE/DELETE/TRUNCATE … FROM <owner>` **morde o próprio owner** (provado: `has_table_privilege=false` e 42501 em UPDATE/DELETE/TRUNCATE como `atlas_ecm`). Não é no-op. A garantia efetiva com usuário único é trigger **+** REVOKE — e o REVOKE passa a morder também em futuros DDLs de dados como owner (ver §2, efeito colateral). A separação owner≠app_user deixa de ser pré-condição para o REVOKE funcionar e vira defesa em profundidade (recomendada, não gate).
2. **A2 — emenda C-11 em 2 passos**: purge futuro exige (a) `GRANT` temporário ao owner **ou** função `SECURITY DEFINER` de propriedade superuser/owner privilegiado **e** (b) `DISABLE TRIGGER` durante a janela, com re-`REVOKE`/`ENABLE` ao fim (provado em R2-C2 e R2-C3b). Sozinho, o `DISABLE` **não** basta com REVOKE vigente (provado em R2-C1: 42501).
3. **A3 — FK de entrada** (novo): outra tabela com FK `REFERENCES audit_event` cujo INSERT roda como role com REVOKE vigente falha com 42501 no `FOR KEY SHARE` da checagem referencial (R2-D). O C-10 nasce sem FK de entrada — registrar no ADR que referências futuras a `audit_event` exigem `GRANT SELECT` (ou REFERENCES) ao role inseridor.

---

## 1. Método (comandos literais reproduzíveis)

Setup de cada rodada (container descartável; roles criados como `postgres`/superuser):

```bash
docker run -d --name atlas-spike-c10 -e POSTGRES_USER=postgres -e POSTGRES_PASSWORD=spike -e POSTGRES_DB=spike_c10 postgres:16-alpine
# aguardar pg_isready; versão observada:
#   PostgreSQL 16.9 on x86_64-pc-linux-musl, compiled by gcc (Alpine 14.2.0) 14.2.0, 64-bit
docker exec -i atlas-spike-c10 psql -X -U postgres -d spike_c10 -v ON_ERROR_STOP=1 <<'SQL'
CREATE ROLE atlas_ecm LOGIN PASSWORD 'atlas';
CREATE ROLE audit_app LOGIN PASSWORD 'audit';
CREATE ROLE cleaner_super LOGIN SUPERUSER PASSWORD 'cleaner';  # só na rodada 1 (S2)
GRANT CREATE ON SCHEMA public TO atlas_ecm;
GRANT CREATE ON SCHEMA public TO audit_app;
SQL
```

Execução (rodada 1 = S1–S4 como pedidos; rodada 2 = isolamento de camada + caminhos de purge): cada bloco SQL foi executado com `docker exec -i atlas-spike-c10 psql -X -U <role> -d spike_c10 -v ON_ERROR_STOP=0` via scripts temporários fora da árvore (saídas brutas: 237 e 159 linhas, descartadas com a sessão). Os comandos literais reproduzidos nas seções 2–5 são a fonte de reprodução. Ao fim de cada rodada: `docker rm -f atlas-spike-c10` (verificado: nenhum container `atlas-spike-c10` restante).

> Nota de desenho do experimento: o DDL mínimo usa `\set VERBOSITY verbose` para capturar SQLSTATE; `ON_ERROR_STOP=0` nos blocos de afirmação para que uma falha esperada não aborte os passos seguintes da mesma sessão (equivalente a afirmar a exceção no IT).

## 2. S1 — Flyway+trigger como `atlas_ecm` (owner==app): **GO** (com achado A1)

**Afirmação (RESEARCH §7)**: UPDATE/DELETE falham; INSERT ok, com o DDL aplicado como `atlas_ecm` (dono e aplicação, não-superuser), em transação única estilo Flyway.

Comando literal (DDL mínimo, conectado como `atlas_ecm`):

```sql
docker exec -i atlas-spike-c10 psql -X -U atlas_ecm -d spike_c10 -v ON_ERROR_STOP=1 <<'SQL'
BEGIN;
CREATE TABLE audit_event (
  event_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  company_id UUID NOT NULL,
  actor_company_user_id UUID,
  action VARCHAR(64) NOT NULL,
  resource_type VARCHAR(64) NOT NULL,
  resource_id UUID,
  occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  retention_until TIMESTAMPTZ NOT NULL DEFAULT (CURRENT_TIMESTAMP + INTERVAL '7 years'),
  details JSONB NOT NULL DEFAULT '{}'::jsonb,
  CONSTRAINT chk_audit_event_retention CHECK (retention_until = occurred_at + INTERVAL '7 years')
);
CREATE OR REPLACE FUNCTION audit_event_append_only() RETURNS trigger
  LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'audit_event is append-only (C-10 spike S1)'; END; $$;
CREATE TRIGGER trg_audit_event_append_only
  BEFORE UPDATE OR DELETE ON audit_event
  FOR EACH ROW EXECUTE FUNCTION audit_event_append_only();
REVOKE UPDATE, DELETE, TRUNCATE ON audit_event FROM atlas_ecm;
GRANT INSERT, SELECT ON audit_event TO atlas_ecm;
COMMIT;
SQL
```

Saída resumida:

```
BEGIN / CREATE TABLE / CREATE FUNCTION / CREATE TRIGGER / REVOKE / GRANT / COMMIT   (exit 0)
tableowner(audit_event) = atlas_ecm
has_table_privilege(atlas_ecm, audit_event): INSERT=t SELECT=t UPDATE=f DELETE=f TRUNCATE=f
pg_trigger: trg_audit_event_append_only tgenabled=O (além dos RI_* internos)
INSERT como atlas_ecm ............ INSERT 0 1  (event_id af5e8a09-…, retention = occurred_at +7y)  -> OK, count=1
UPDATE ... SET action='MUTATED' .. ERROR: permission denied for table audit_event   (exit 1)
DELETE ........................... ERROR: permission denied for table audit_event   (exit 1)
TRUNCATE TABLE audit_event ....... ERROR: permission denied for table audit_event   (count segue 1)  [achado A1]
UPDATE ... WHERE false ........... ERROR: permission denied for table audit_event   (checa antes de varrer)
```

**Achado A1 (corrige F16)**: o `REVOKE … FROM atlas_ecm` executado pelo próprio owner **não é no-op** — morde o owner (`UPDATE/DELETE/TRUNCATE = f`; as três operações devolvem 42501 como `atlas_ecm`). Logo, em S1 o bloqueio observado vem da **camada de privilégio**, não do trigger. A rodada 2 (R2-A) isolou a camada do trigger: **sem** REVOKE, UPDATE/DELETE como owner (e como superuser) falham com `P0001: audit_event is append-only (C-10 spike)` — o trigger dispara inclusive para superuser, que ignora privilégio mas não trigger. Conclusão de desenho: as **duas camadas funcionam**; com usuário único hoje, o efeito líquido é o mesmo pretendido (0 mutação pela aplicação), só que a justificativa muda — não é "só o trigger" (RESEARCH §4/F16), é trigger+REVOKE já efetivos. Efeito colateral a registrar no ADR: qualquer migration futura de **dados** (UPDATE/DELETE/TRUNCATE) sobre `audit_event` como `atlas_ecm` nascerá bloqueada por 42501 — DDL estrutural (coluna/índice/função) não é afetado.

**Nuances**: (i) trigger row-level `BEFORE UPDATE/DELETE` **não** dispara em `TRUNCATE` (R2-A3: TRUNCATE como owner sem REVOKE esvazia a tabela) — coerente com a decisão de não criar BEFORE TRUNCATE (RESEARCH §4); (ii) com REVOKE vigente, até `UPDATE … WHERE false` falha (checagem de privilégio precede a varredura) — o IT deve afirmar o erro, não `UPDATE 0`.

**Veredito S1: GO.** Critério de parada do RESEARCH §7 (migration não aplicar ou trigger não disparar) **não** ocorreu: DDL aplicou em tx única como `atlas_ecm` não-superuser e ambas as camadas bloqueiam.

---

## 3. S2 — `DatabaseCleaner` após S1: **GO**

**Afirmação**: `TRUNCATE … CASCADE` limpa `audit_event` e a suite sobe (critério de parada: cleaner quebra → manter trigger só UPDATE/DELETE; nunca BEFORE TRUNCATE).

Comando literal (forma do `DatabaseCleaner.java:34`, como superuser `cleaner_super`; lista de tabelas via `pg_tables` excluindo `flyway_schema_history`, como no cleaner real):

```sql
docker exec -i atlas-spike-c10 psql -X -U cleaner_super -d spike_c10 -v ON_ERROR_STOP=0 <<'SQL'
TRUNCATE TABLE audit_event, audit_event_ref RESTART IDENTITY CASCADE;
SELECT (SELECT count(*) FROM audit_event)        AS audit_rows_after_truncate,
       (SELECT count(*) FROM audit_event_ref)    AS ref_rows_after_truncate,
       (SELECT count(*) FROM flyway_schema_history) AS flyway_rows_untouched;
SQL
```

Saída resumida:

```
TRUNCATE TABLE
audit_rows_after_truncate=0  ref_rows_after_truncate=0  flyway_rows_untouched=1
trg_audit_event_append_only tgenabled=O   (trigger intacto após o truncate)
reinsert como atlas_ecm: INSERT 0 1, count=1
```

Leitura: o superuser contorna privilégio (e o cleaner roda como superuser em Testcontainers — premissa F17 do RESEARCH); sem trigger de TRUNCATE, nada bloqueia. `flyway_schema_history` permanece, logo migrations não re-rodam entre métodos — exatamente o comportamento de `DatabaseCleaner.reset()` (`backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/DatabaseCleaner.java:34`).

**Veredito S2: GO.** Nenhum redesenho da limpeza de IT é necessário; proibição de BEFORE TRUNCATE mantida (o trigger row-level não é chamado por TRUNCATE — R2-A3).

---

## 4. S3 — `SET ROLE` em IT: **GO**

**Afirmação**: como role restrito (só INSERT/SELECT), UPDATE falha por privilégio (42501) além do trigger. (Critério de parada do RESEARCH: se `SET ROLE` for inviável no harness, o IT prova só o trigger e o REVOKE vira verificação de deploy.)

Setup (como `postgres`): `REVOKE ALL … FROM PUBLIC; GRANT INSERT, SELECT … TO audit_app;` → `has_table_privilege(audit_app): INSERT=t SELECT=t UPDATE=f DELETE=f TRUNCATE=f`.

Comandos literais e saídas:

```sql
-- (a) SET ROLE em sessão de superuser (forma do harness IT)
docker exec -i atlas-spike-c10 psql -X -U postgres -d spike_c10 <<'SQL'
SET ROLE audit_app;  SELECT current_user, session_user;   -- audit_app | postgres
INSERT INTO audit_event ...;                              -- INSERT 0 1 (OK)
SELECT count(*) FROM audit_event;                         -- 2
UPDATE audit_event SET action='MUTATED' ...;              -- ERROR 42501: permission denied for table audit_event
DELETE FROM audit_event ...;                              -- ERROR 42501
TRUNCATE TABLE audit_event;                               -- ERROR 42501
ALTER TABLE audit_event DISABLE TRIGGER ...;              -- ERROR 42501: must be owner of table audit_event
RESET ROLE;                                               -- current_user volta a postgres
SQL
-- (b) SET LOCAL ROLE dentro de transação (forma p/ pool JDBC / @Transactional)
BEGIN; SET LOCAL ROLE audit_app; SELECT current_user;     -- audit_app
-- DO block captura: S3b UPDATE_BLOCKED sqlstate=42501 msg=permission denied for table audit_event
COMMIT;  SELECT current_user, session_user;               -- postgres | postgres (rollback restaura)
-- (c) login direto como audit_app: INSERT 0 1; UPDATE -> ERROR 42501
```

Leitura: (a) prova `SET ROLE` em sessão de superuser — o harness de IT (Testcontainers como `postgres`) pode afirmar o REVOKE por role restrito **sem** provar só o trigger; (b) prova o padrão transacional (`SET LOCAL ROLE` + `COMMIT` restaura `current_user` — equivalente ao que um `SET LOCAL` por transação JDBC faria); (c) prova o login direto (deploy com usuário de aplicação separado). Em todos, a falha é 42501 por privilégio, **antes** de qualquer linha — camada mais externa que o trigger.

**Veredito S3: GO.** O `AuditAppendOnlyIT` pode (e deve) afirmar as duas camadas: 42501 como role restrito via `SET ROLE`/`SET LOCAL ROLE` e P0001 como owner/superuser sem privilégio concedido de volta — nenhum deles depende de provar só o trigger.

---

## 5. S4 — Semáforo de owner p/ futuro purge C-11: **GO condicionado** (achado A2)

**Afirmação**: `DISABLE TRIGGER` como owner + re-enable funciona para o futuro purge do C-11. (Critério de parada: se não, C-11 precisará de função `SECURITY DEFINER` — registrar como emenda obrigatória.)

Comandos literais (rodada 1, com REVOKE vigente; rodada 2, isolamento):

```sql
-- Rodada 1 (REVOKE vigente) como atlas_ecm:
ALTER TABLE audit_event DISABLE TRIGGER trg_audit_event_append_only;  -- OK; tgenabled O->D
UPDATE audit_event SET action='MUTATED_BY_OWNER' ...;                  -- ERROR 42501 (REVOKE morde)
DELETE FROM audit_event WHERE action='MUTATED_BY_OWNER';               -- ERROR 42501
ALTER TABLE audit_event ENABLE TRIGGER trg_audit_event_append_only;   -- OK; tgenabled D->O
-- Rodada 2, R2-C2 (caminho 1 — grant-back do owner):
GRANT UPDATE, DELETE ON audit_event TO atlas_ecm;   -- com trigger ainda DISABLED
DELETE FROM audit_event WHERE action='DOCUMENT_CREATED';  -- DELETE 1 (OK)
REVOKE UPDATE, DELETE, TRUNCATE ON audit_event FROM atlas_ecm;
ALTER TABLE audit_event ENABLE TRIGGER trg_audit_event_append_only;  -- volta O; UPDATE -> 42501
-- Rodada 2, R2-C3 (caminho 2 — SECURITY DEFINER de propriedade superuser):
-- purge_spike() SECURITY DEFINER SET search_path=public, EXECUTE só p/ audit_app:
SELECT purge_spike();  -- trigger ENABLED:  ERROR P0001 (o trigger barra até SECURITY DEFINER)
-- após ALTER ... DISABLE TRIGGER (como postgres):
SELECT purge_spike();  -- trigger DISABLED: retorna 1 (linha purgada); audit_app sem DELETE direto
```

**Achado A2**: com o REVOKE aplicado (desenho D3), `DISABLE TRIGGER` sozinho **não** libera o owner para mutar (rodada 1 e R2-C1: 42501 nas duas operações apesar de `tgenabled=D`). O purge do C-11 precisa dos **dois** movimentos — privilégio **e** trigger — em janela única e auditada: (1) grant-back temporário ao owner + `DISABLE` → mutação → re-`REVOKE` + `ENABLE` (R2-C2, provado); ou (2) função `SECURITY DEFINER` de propriedade superuser/owner privilegiado, chamada pelo job, **com** `DISABLE` durante a janela (R2-C3b, provado; com trigger ENABLED a própria SECURITY DEFINER é barrada por P0001 — R2-C3a). A emenda documentada no RESEARCH §4 está, portanto, **incompleta sem o passo de privilégio** (e sem `search_path` fixo na função).

**Veredito S4: GO condicionado.** O mecanismo semáforo (DISABLE/ENABLE como owner) existe e é reversível (O→D→O observado), mas o ADR/C-11 deve registrar a emenda em 2 passos (privilégio + trigger) como obrigatória — nunca purge "só com DISABLE".

---

## 6. Achados transversais

- **A1 — REVOKE morde o owner** (decide S1/S4): contraria a frase do RESEARCH §4/F16 ("`REVOKE … FROM atlas_ecm` executado pelo próprio owner é no-op" / "o dono da tabela não pode ter privilégio revogado"). No PG 16.9 testado, `REVOKE` do owner remove o privilégio corrente (inclusive TRUNCATE) e o owner não muta sem novo GRANT. **Impacto**: a separação owner≠app_user sai de pré-condição para o REVOKE funcionar e entra como defesa em profundidade; em compensação, migrations futuras de dados como owner exigirão grant-back deliberado (bom: é exatamente o semáforo do C-11). Cabe ao ADR corrigir F16 com esta evidência.
- **A2 — purge em 2 passos** (acima): `DISABLE` sem `GRANT` = 42501; `SECURITY DEFINER` sem `DISABLE` = P0001. Os dois caminhos provados exigem a janela completa.
- **A3 — FK de entrada sob REVOKE** (R2-D): `INSERT` em tabela com FK para `audit_event`, como role com UPDATE/DELETE revogados, falha 42501 no `SELECT … FOR KEY SHARE` da checagem referencial. Sem FK de entrada o C-10 nasce imune; qualquer referência futura precisa de `GRANT SELECT` (no mínimo) ao role inseridor — registrar no ADR como restrição de evolução.
- **Sem trigger BEFORE TRUNCATE** (decisão do RESEARCH §4 confirmada): TRUNCATE não chama trigger row-level (R2-A3) e o cleaner depende disso (S2). A única foice restante é o superuser — fora do alcance do role da aplicação, aceito pelo desenho (F17).
- **Camadas independentes**: privilégio (42501) é checado antes do trigger (P0001) e antes da varredura (`WHERE false` também falha); superuser ignora privilégio mas **não** ignora trigger (R2-A2) — defesa em profundidade real, não redundância decorativa.

---

## 7. Impacto no parecer do RESEARCH (anexo técnico)

- **Stop global NÃO disparou**: S1 passou (DDL como `atlas_ecm` + INSERT ok + mutação bloqueada). O parecer permanece **APTO com spike obrigatório cumprido**; não cai para "viável condicionado" por falha de S1, e nenhuma evidência volta ao gate humano por esse motivo.
- **Duas correções de texto para o ADR** (não reabrem o desenho): (i) F16 — REVOKE morde o owner; a garantia atual é trigger+REVOKE, e a separação de roles vira recomendação de hardening/deploy, não pré-condição; (ii) §4/C-11 — a emenda de purge passa a ser "GRANT temporário **ou** SECURITY DEFINER guardada **+** DISABLE/ENABLE em janela auditada" (nunca só DISABLE).
- **PRE-02 do PRD** ("Trigger + REVOKE bloqueia sem quebrar Flyway nem o role da aplicação em Testcontainers"): **sustentada** — DDL em tx única como `atlas_ecm` (S1), cleaner íntegro (S2) e afirmação por role restrito em IT viável (S3). O `AuditAppendOnlyIT` da SPEC deve afirmar 42501 (role restrito/app sob REVOKE) **e** P0001 (owner/superuser sem grant-back), não apenas um dos dois.

---

## 8. Limpeza e ausência de efeitos colaterais

- Containers: `atlas-spike-c10` removido ao fim de cada rodada (`docker ps -a --filter name=atlas-spike-c10` vazio) — nenhum Postgres descartável remanescente; `shared-postgres-dev` e demais containers pré-existentes não foram tocados.
- Árvore: nenhum arquivo de produção/migration/teste criado ou editado; scripts/logs temporários da execução ficaram fora da árvore e foram descartados com a sessão.
- `git status` ao fim: além dos itens pré-existentes (alterações em `.claude/skills/ui-ux-pro-max/data/*.csv`, `.codex/*`, `harness/*` e o diretório do PRD `.spec/prd/prd-auditoria-append-only/` não rastreado — baseline anterior ao spike), o **único** arquivo novo atribuível a este spike é este `SPIKE.md`. Nenhum commit realizado.

---

## 9. Reprodução rápida (1 comando)

Repetir os comandos literais das seções 2–5 (setup da seção 1 + conexão `docker exec -i atlas-spike-c10 psql -X -U <role> -d spike_c10`) num container `postgres:16-alpine` descartável criado e removido com `docker run -d --name atlas-spike-c10 …` / `docker rm -f atlas-spike-c10`.

> Este spike não aprova o PRD (§16 é humano, INV-3) nem autoriza o código do C-10: entrega a evidência S1–S4 para o ADR-001(a); a SPEC consome os vereditos acima.


