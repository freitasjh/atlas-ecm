---
status: proposed
date: 2026-12-15
decision-makers: owner do produto (humano) — aprovação no merge, não neste rascunho
consulted: RESEARCH.md (parecer técnico, 2026-12-14) e SPIKE.md S1–S4 (2026-12-15)
informed: product-manager (PRD §16 aprovado)
confidence: alta — desenho provado pelo spike S1–S4 em PostgreSQL 16.9; risco residual é de deploy (roles), não de mecanismo
prd: prd-auditoria-append-only
origin: PRD RF-01/RF-03/RF-06/RF-09 e D1/D3/D4; RESEARCH §2–§4; SPIKE §0–§6 (GO com condições A1/A2/A3)
depends_on: nenhum ADR — depende do PRD prd-auditoria-append-only aprovado em 2026-12-15 (§16) e do RESEARCH.md deste PRD
superseded-by: nenhum
---

# ADR-001 — Modelo audit_event e imutabilidade no banco (C-10)

> Unidade de decisão: 1 ADR = 1 branch = 1 PR (merge humano). Este rascunho nasce `proposed`
> (índice `todo`) e **não** vira `accepted` sem aprovação humana observável no merge.
> **Aviso de rito deste repositório**: o índice registra a branch **planejada**
> (`adr/prd-auditoria-append-only/01-modelo-imutabilidade`); **nenhuma branch foi criada** e
> nenhum commit foi feito nesta fase (P1 do C-10). O `merge` do índice fica
> `aguardando revisão humana` enquanto `proposed`.

- **Decisão**: adotamos **uma** tabela genérica `audit_event` no **módulo `audit` novo**
  (`api/impl/dbupdate/web`), convivendo com `acl_audit_*` **congelada** (D1), gravada na mesma
  transação da escrita pelo recorder do ADR-002 (D2); o banco garante a imutabilidade em **duas
  camadas provadas no spike** — (1) trigger `BEFORE UPDATE/DELETE` com `RAISE` (SQLSTATE `P0001`) e
  (2) `REVOKE UPDATE, DELETE, TRUNCATE` + `GRANT INSERT, SELECT` ao role da aplicação (SQLSTATE
  `42501`) — com `retention_until = occurred_at + 7 years` por `CHECK`, `details` JSONB objeto com
  `CHECK` anti-PII idêntico ao da ACL, e go-forward **sem backfill**.
- **Motivo**: hoje só a ACL persiste trilha (`acl_audit_operation/event`) e log SLF4J não é prova
  (RF29); upload/download não têm quem/o quê/quando/IP persistido — sem isso, P0-B (compliance)
  está bloqueado. A fronteira do programa (§8.1) exige a auditoria **dentro** da tx de escrita:
  rollback não pode deixar evento órfão (padrão `AclAuditServiceImpl` já provado por 6 ITs).
- **Alternativas descartadas**: estender/dentro de `access-control` (rejeitada em §5 — ciclo de
  dependência + contaminação da ACL congelada), backfill histórico (rejeitado em §5 — prova da
  impossibilidade no RESEARCH §6), catálogo fechado de `action` por `CHECK` (rejeitado em §3.2 —
  52 ações novas exigiriam migration a cada endpoint), trigger `BEFORE TRUNCATE` (rejeitado —
  quebraria o `DatabaseCleaner` de todos os ITs).
- **depende-de**: nenhum ADR. Depende do PRD `prd-auditoria-append-only` (aprovado 2026-12-15, §16),
  do `RESEARCH.md` (parecer técnico, Alternativa A recomendada) e do `SPIKE.md` S1–S4 (**GO** com
  condições A1/A2/A3 registradas em §6). O ADR-002 depende **deste** ADR.
- **Interface congelada**: **§3** (DDL de `audit_event`, camada de privilégio, catálogo de `action`,
  módulo `audit` + location Flyway, índice composto). Alterar qualquer item é nova decisão.
- **Fora desta decisão**: **§7** (mecanismo de cobertura, `AuditRecorder`, download, `AUDIT_READ` e
  API de consulta = ADR-002; retenção/purge/LGPD = C-11).
- **Status**: `proposed` (rascunho de 2026-12-15; aprovação humana no merge — índice `todo`).

---

## 1. Contexto e evidência verificada

Fatos conferidos por leitura direta do repositório em 2026-12-15 (independente de o `RESEARCH.md`
já os citar — aqui são a base literal da decisão). O prefixo `F` segue a numeração do RESEARCH §1.

| # | Fato | Onde |
|---|---|---|
| F1 | Trilha de ACL: `acl_audit_operation`/`acl_audit_event` com `CHECK`s de ação/outcome/tipo, `retention_until = occurred_at + 7 years`, anti-PII no JSONB (`email/name/path/password/secret/token/payload` proibidos) e índices `(company_id, occurred_at DESC)`, `(company_id, resource_type, resource_id, occurred_at DESC)`, `(retention_until)` | `backend/access-control/dbupdate/.../access-control/V20260924002__create_acl_audit.sql:3-136` (CHECK anti-PII `:109-114`; retention `:50-52`) |
| F2 | Porta `AclAuditService.record(operation, events)`; impl `@Transactional(REQUIRED)`, idempotência por `(company_id, idempotency_key)` + fingerprint, `AuditUnavailableException`(503) fail-closed | `access-control/api/.../AclAuditService.java:12-15`; `access-control/impl/.../AclAuditServiceImpl.java:43-91` (503 `:219-235`) |
| F3 | `retention_until` derivado no domínio (`occurredAt+7y`), não no caller | `access-control/api/.../domain/audit/AclAuditOperation.java:51-53` |
| F6 | Zero `REVOKE`/`GRANT` de privilégio e nenhum trigger de imutabilidade em migrations — append-only hoje é só convenção | `RESEARCH.md` §1 F6 (grep 2026-12-14: 0 statements) |
| F7 | Não existe tabela `audit_event`, porta `AuditRecorder` nem módulo `audit/`; o único `audit_event` no repo é o guard do C-09 | `ls backend/` (sem `audit/`); `bootstrap/it/document/DocumentLockScopeTest.java:105-110` (atualização no ADR-002) |
| F10 | Ator: `CompanyContext` ThreadLocal (`companyId,userId,companyUserId,roles`), limpo no `finally` | `commons/impl/.../CompanyContext.java:8-25` |
| F16 | Flyway: **82** arquivos `V*.sql` (41 lógicos × 2 com `target/classes`), última convergente `V20261216001` (C-09); 7 locations (company, identity, organization, metadata, document, access-control, platform); **um** `spring.datasource.username` (`atlas_ecm`) roda Flyway **e** aplicação | `backend/bootstrap/.../application.properties:3,10` |
| F17 | `DatabaseCleaner.reset` faz `TRUNCATE … CASCADE` como superuser Testcontainers — trigger row-level não bloqueia TRUNCATE | `bootstrap/it/DatabaseCleaner.java:21-35` (SPIKE S2 provou GO) |
| SPIKE | **GO** S1–S4 em PostgreSQL 16.9 descartável: DDL como `atlas_ecm` em tx única aplica; INSERT ok; duas camadas bloqueiam; `SET ROLE` restrito falha `42501`; owner/superuser sem grant-back falha `P0001`; TRUNCATE de superuser limpa sem quebrar `flyway_schema_history` | `SPIKE.md` §2–§5 (comandos literais reproduzíveis) |

**Correção ao RESEARCH (§4/F16) registrada pelo spike (A1)**: no PostgreSQL 16.9 testado,
`REVOKE UPDATE, DELETE, TRUNCATE … FROM <owner>` **morde o próprio owner** — não é no-op:
`has_table_privilege(atlas_ecm, audit_event)` devolve `UPDATE=f DELETE=f TRUNCATE=f` e as três
operações falham `42501` como `atlas_ecm` (SPIKE §2). A separação `owner != app_user` deixa de ser
pré-condição para o REVOKE funcionar e passa a **hardening de deploy** recomendado, não gate.
ORDEM inversa também provada: sem REVOKE, UPDATE/DELETE como owner **e** como superuser falham
`P0001` pela função do trigger (SPIKE rodada 2 / R2-A) — o superuser ignora privilégio, mas não
ignora trigger. As duas camadas são independentes; o privilégio é checado antes do trigger e
antes da varredura (`UPDATE … WHERE false` também falha — o IT deve afirmar o erro, não `UPDATE 0`).

## 2. Decisão

| # | Pergunta | Decisão (congelada) |
|---|---|---|
| D1 (D1 do PRD) | Onde mora a trilha global | **Tabela única genérica `audit_event` no módulo `audit` novo** (`api/impl/dbupdate/web`), convivendo com `acl_audit_*` **congelada** — nenhuma alteração em CHECKs/ações/tabelas ACL (RF-07). Quem consome a porta depende só de `audit/api`; `audit/impl` depende de `audit/api`+`commons/impl`; `audit/web` de `audit/api`+`security/api` (`@HasPermission AUDIT_READ`). Espelha o precedente `platform` C-08 (`api/impl/dbupdate`, já em `bootstrap/pom.xml:251-257`) mais `web` porque o PRD exige API de consulta nesta onda. |
| D2 (D2 do PRD) | Quando grava | **Na mesma tx** da escrita, via recorder explícito do ADR-002, **fail-closed**: falha de auditoria reprova a operação (`AuditUnavailable` 503, padrão `AclAuditServiceImpl:219-235`). Rollback não deixa evento órfão. |
| D3 (D3 do PRD) | Como o banco garante imutabilidade | **Duas camadas**: (a) trigger `BEFORE UPDATE OR DELETE … FOR EACH ROW` → função `RAISE EXCEPTION 'audit_event is append-only'` → SQLSTATE `P0001`; (b) `REVOKE UPDATE, DELETE, TRUNCATE` + `GRANT INSERT, SELECT` ao role da aplicação → SQLSTATE `42501` quando a camada de privilégio morde primeiro. Sem trigger `BEFORE TRUNCATE` (ver §6). |
| D4 (D4 do PRD) | Coluna de ator/IP | Ator via `CompanyContext` (`companyId`, `userId`, `companyUserId`, `roles` — F10). IP = `remoteAddr`; `X-Forwarded-For` só atrás de proxy confiável **configurado** (propriedade nova, default seguro = ignorar XFF). O congelamento da captura/enriquecimento é do ADR-002 (§3.3 dele); aqui congela-se a **forma** da coluna (§3.1). |
| D5 (Q-03 do PRD) | Retenção | `retention_until = occurred_at + 7 years` por `CHECK` (padrão ACL F1/F3, afirmado pelo owner em 2026-12-15, §16). Purge/LGPD/legal-hold são do C-11 (§7). |
| D6 | Backfill | **Go-forward, sem backfill**: a tabela nasce vazia; a trilha pré-cutover fica nos artefatos legados (`acl_audit_*`, `identity_global_block_audit`, logs) com nota de corte no runbook. Fabricar `occurred_at`/ator histórico é proveniência falsa (RESEARCH §6). |
| D7 | Catálogo de `action` | **Texto livre validado na porta** (`VARCHAR`, regex de forma no `CHECK`, vocabulário fechado em código no recorder do ADR-002) — **sem** `CHECK` enumerando as ações. Justificativa completa em §3.2. |

## 3. Interface congelada

Alterar qualquer item abaixo é **nova decisão** (novo ADR), não ajuste de implementação.

### 3.1 DDL congelado de `audit_event`

Espelha `acl_audit_operation` onde aplicável (F1) e diverge só onde a trilha global exige:

| Coluna | Tipo SQL | Nulabilidade | Default / invariante |
|---|---|---|---|
| `event_id` | `UUID` | `NOT NULL` | `DEFAULT gen_random_uuid()`; PK |
| `company_id` | `UUID` | `NOT NULL` | FK `REFERENCES company(id) ON DELETE RESTRICT` — corte por tenant é estrutural |
| `actor_user_id` | `UUID` | `NULL` | ator global (`CompanyContext.userId`); NULL quando não há ator autenticado (ex.: registro/onboarding, RESEARCH §2.1) |
| `actor_company_user_id` | `UUID` | `NULL` | membership (`CompanyContext.companyUserId`); NULL nos mesmos casos; colunas **sem** FK para `audit_event` (evita A3, §6) |
| `action` | `VARCHAR(64)` | `NOT NULL` | texto validado na porta (§3.2); `CHECK` de forma com regex UPPER_SNAKE (início em letra, até 64 chars) |
| `resource_type` | `VARCHAR(64)` | `NOT NULL` | texto validado na porta, mesmo vocabulário do recorder; `CHECK` de forma idêntica |
| `resource_id` | `UUID` | `NULL` | recurso afetado; NULL quando a operação não tem alvo único (ex.: criação de empresa no registro) |
| `outcome` | `VARCHAR(16)` | `NOT NULL` | `CHECK (outcome IN ('SUCCESS','REJECTED','FAILED'))` — mesmo enum da ACL (F1 `:27-29`); nesta onda o writer grava `SUCCESS` (escritas commitadas) e `REJECTED` quando o recorder é chamado em caminho de recusa já modelado; `FAILED` reservado, sem writer nesta onda |
| `occurred_at` | `TIMESTAMPTZ` | `NOT NULL` | `DEFAULT CURRENT_TIMESTAMP` |
| `correlation_id` | `UUID` | `NOT NULL` | correlação da requisição/operação (padrão ACL F1 `:12`) |
| `idempotency_key` | `VARCHAR(255)` | `NOT NULL` | `CHECK (BTRIM(idempotency_key) <> '')`; `UNIQUE (company_id, idempotency_key)` — replay não duplica (RF-09) |
| `request_fingerprint` | `CHAR(64)` | `NOT NULL` | `CHECK` de 64 hex minúsculos — SHA-256 hex (padrão ACL F1 `:36-38`) |
| `payload_hash` | `CHAR(64)` | `NOT NULL` | `CHECK` de 64 hex minúsculos — SHA-256 hex (padrão ACL F1 `:39-41`) |
| `client_ip` | `INET` | `NULL` | `remoteAddr` (D4); NULL quando indisponível (chamada interna sem request). `INET` (não VARCHAR) para o banco recusar string malformada; XFF nunca é gravado sem proxy confiável (ADR-002) |
| `details` | `JSONB` | `NOT NULL` | `DEFAULT 'obj-vazio'::jsonb` (objeto JSON vazio); `CHECK (jsonb_typeof(details) = 'object' AND NOT details ?\| ARRAY['email','name','path','password','secret','token','payload'])` — mesmo vocabulário anti-PII da ACL (F1 `:109-114`) |
| `retention_until` | `TIMESTAMPTZ` | `NOT NULL` | `DEFAULT (CURRENT_TIMESTAMP + INTERVAL '7 years')`; `CHECK (retention_until = occurred_at + INTERVAL '7 years')` (D5) |

Consequências congeladas do DDL:

- **Uma linha por operação HTTP** (recomendação do RESEARCH §5): lote (move/delete em árvore)
  grava **1** linha com os ids afetados em `details` (array), não 1 linha por nó — evita explosão
  de volume; `saveAll` + 1 flush, contagem de queries constante provada por IT análogo ao
  `AclNPlusOneIT`.
- **Sem FK de entrada** nesta onda (A3, §6): nenhuma tabela referencia `audit_event`.
- Sem `company_id` derivado no caller: o recorder lê o ator de `CompanyContext` (ADR-002);
  `company_id` NOT NULL + FK RESTRICT impede evento órfão de tenant.
- Índices (RESEARCH §4, espelhando F1 `:120-127`):

```sql
CREATE INDEX IF NOT EXISTS idx_audit_event_company_resource_occurred
    ON audit_event (company_id, resource_type, resource_id, occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_audit_event_company_actor_occurred
    ON audit_event (company_id, actor_company_user_id, occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_audit_event_company_occurred
    ON audit_event (company_id, occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_audit_event_retention_until
    ON audit_event (retention_until);
```

### 3.2 `action`: texto validado na porta, **sem** CHECK enumerado (decisão D7)

Adotamos **texto livre com validação na porta** e rejeitamos o catálogo fechado por `CHECK`:

1. **Evidência**: a ACL pode enumerar porque o vocabulário é dela e fechado (5 ações, F1 `:24-26`).
   A trilha global nasce com 52 endpoints nomeados (F13) + download; enumerar no `CHECK` exigiria
   **migration a cada endpoint novo** — custo permanente para um benefício (rejeitar typo no banco)
   que a porta já dá num único ponto (o enum de código do ADR-002, §3.2 dele).
2. **Forma garantida no banco**: o `CHECK` de regex (§3.1) pinna o alfabeto (`UPPER_SNAKE`, até 64)
   sem enumerar vocabulário — INSERT fora da aplicação grava ação malformada só se respeitar a forma.
3. **Preço nomeado**: dois writers podem divergir no vocabulário sem o banco perceber. Mitigação
   congelada: **um** enum em `audit/api` (ADR-002) é a única fonte de literais; `AuditCoverageSweepIT`
   falha se um endpoint gravar ação fora do enum. Divergência é erro de teste vermelho, não de DDL.

Alternativa rejeitada (catálogo fechado por `CHECK`): ver §5.

### 3.3 Imutabilidade: trigger + REVOKE (as duas camadas do spike)

```sql
CREATE OR REPLACE FUNCTION audit_event_append_only() RETURNS trigger
  LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'audit_event is append-only'; END; $$;
CREATE TRIGGER trg_audit_event_append_only
  BEFORE UPDATE OR DELETE ON audit_event
  FOR EACH ROW EXECUTE FUNCTION audit_event_append_only();
REVOKE UPDATE, DELETE, TRUNCATE ON audit_event FROM <app_role>;
GRANT INSERT, SELECT ON audit_event TO <app_role>;
```

- **Camada 1 — privilégio (`42501`)**: com o REVOKE vigente, `UPDATE`/`DELETE`/`TRUNCATE` como
  role da aplicação (ou owner sem grant-back — A1) falham `permission denied for table audit_event`
  **antes** de varrer qualquer linha (inclusive `WHERE false`). É a afirmação do role restrito
  (`SET ROLE`/`SET LOCAL ROLE`, SPIKE S3).
- **Camada 2 — trigger (`P0001`)**: sem REVOKE (ou com grant-back), `UPDATE`/`DELETE` como owner ou
  superuser falham `P0001` na função — o superuser ignora privilégio mas não ignora trigger
  (SPIKE R2-A). É a afirmação do owner/superuser (`AuditAppendOnlyIT`, §8).
- **Proibido congelado**: trigger `BEFORE TRUNCATE` — ele quebraria o `DatabaseCleaner` de todos os
  ITs (S2 GO depende da sua ausência; RESEARCH §4). A foice restante é o superuser, fora do alcance
  do role da aplicação — aceita e declarada.
- **Migrations futuras**: DDL estrutural (coluna/índice/função `CREATE OR REPLACE`) não é afetado;
  migration de **dados** (`UPDATE`/`DELETE`/`TRUNCATE`) sobre `audit_event` nasce bloqueada (`42501`)
  e exige grant-back deliberado — é exatamente o semáforo do C-11 (§6/A2).

### 3.4 Módulo `audit` novo + location Flyway

- `backend/audit/` com submódulos `api`, `impl`, `dbupdate`, `web` — `api` puro (porta + tipos), `impl` JPA, `dbupdate` com
  `db/migration/audit`, `web/internal` com a API de consulta do ADR-002. Bootstrap agrega os 4
  (precedente `platform`, `bootstrap/pom.xml:251-257`).
- `classpath:db/migration/audit` entra em `spring.flyway.locations`
  (`backend/bootstrap/src/main/resources/application.properties:3` — hoje 7 locations) em **1 linha**
  na SPEC deste ADR. Nenhuma outra location muda.
- Consumidores dependem só de `audit/api` (aciclicidade do `AGENTS.md`); `acl_audit_*` e
  `identity_global_block_audit` **não** são tocadas (D1).

---

## 4. (sem seção própria — ver §6 para A1/A2/A3 como consequências)

> A referência C-03 tinha uma §4 de exceção numerada. Aqui as três condições do spike (A1/A2/A3)
> são consequências/erros de evolução e vivem em §6, para não duplicar o §5 de alternativas.

---

## 5. Alternativas rejeitadas

| Alternativa (`RESEARCH` §) | Motivo em uma linha |
|---|---|
| **Módulo dentro de `access-control`** (§3) | Todo módulo de escrita passaria a depender de `access-control/api` só para auditar (hoje só `document/impl` depende, `pom:67` — os demais nasceriam acoplados); sobrecarrega o bounded context de ACL com trilha global e arrisca contaminar CHECKs/enums congelados (D1). |
| **Catálogo fechado de `action` por CHECK** (§3.2) | Vocabulário de 52+ ações exigiria migration a cada endpoint novo; a ACL enumera porque tem 5 ações próprias (F1). Texto validado na porta + regex de forma dão a mesma garantia sem esse custo. |
| **Backfill histórico** (§6) | Fontes esgotadas: logs não são prova nem têm IP/ator consistentes; `acl_audit_*` está congelada e sem campos globais; outbox cobre só locks sem ator/IP. Fabricar quem/quando/IP é proveniência falsa — o repo veda isso (`V20261010002`, F5). |
| **Só trigger, sem REVOKE** (§4) | O spike provou as duas camadas independentes e o REVOKE mordendo até o owner (A1) — abrir mão dele é enfraquecer a garantia sem ganho; a separação de roles vira hardening, não substitui a camada. |
| **Só REVOKE, sem trigger** (§4) | Superuser ignora privilégio mas não trigger (SPIKE R2-A2) — sem a função, qualquer sessão superuser muta a trilha silenciosamente. |
| **Trigger BEFORE TRUNCATE** (§4) | Quebra o `DatabaseCleaner` de todos os ITs (S2 GO depende da ausência); TRUNCATE row-level nem dispara em trigger de linha (SPIKE R2-A3). |

---

## 6. Consequências

**Positivas**

- A trilha global passa a ter **imutabilidade de banco provada em duas camadas** (§8), não convenção:
  o role da aplicação não atualiza, não apaga e não trunca — e nem o owner/superuser atualiza/apaga
  sem grant-back + DISABLE deliberados.
- `acl_audit_*` congelada segue verde (RF-07): a trilha nova convive, não migra nem contamina.
- Custo de escrita = 1 INSERT + flush na mesma tx/conexão (RESEARCH §5); precedência provada pelos
  6 ITs ACL (F18 do RESEARCH).
- A3/A2 viram **erros de evolução conhecidos**, não surpresas: ver abaixo.

**Negativas (declaradas, não escondidas)**

- **A1 — REVOKE morde o owner**: migration futura de dados sobre `audit_event` como `atlas_ecm`
  nasce bloqueada (`42501`). É comportamento desejado (semáforo), mas exige grant-back explícito —
  quem esquecer verá o erro, não mutação silenciosa.
- **A2 — purge C-11 em 2 passos (nunca só DISABLE)**: `DISABLE TRIGGER` sozinho **não** libera o
  owner com REVOKE vigente (`42501` — SPIKE R2-C1); `SECURITY DEFINER` sozinha é barrada pelo trigger
  ENABLED (`P0001` — R2-C3a). O C-11 entrega, em janela auditada única: (a) `GRANT UPDATE/DELETE`
  temporário ao owner **ou** função `SECURITY DEFINER` de propriedade privilegiada com `search_path`
  fixo, **e** (b) `DISABLE TRIGGER` → mutação guardada por `retention_until < now()`/legal-hold →
  re-`REVOKE`/`ENABLE` (R2-C2/R2-C3b provados). O C-10 entrega trigger+REVOKE e **documenta a emenda**;
  a métrica "0 mutação com sucesso" vale para o role da aplicação, com a exceção do C-11 fora do
  denominador e provada pelo seu próprio IT.
- **A3 — FK de entrada sob REVOKE falha `42501`**: tabela futura com `REFERENCES audit_event` cujo
  INSERT roda como role com REVOKE vigente falha no `FOR KEY SHARE` da checagem referencial (SPIKE
  R2-D). O C-10 nasce **sem FK de entrada**; qualquer referência futura exige `GRANT SELECT` (mínimo)
  ao role inseridor — registrado como restrição de evolução.
- Colunas de ator NULL (registro/onboarding) exigem disciplina do recorder (ADR-002) para não
  fabricar proveniência; NULL é o preço honesto (§3.1).
- Volume de 7 anos sem particionamento nesta onda (gatilho adiado: > ~10M linhas ou purge lento
  provado no C-11 — RESEARCH §5/PRE-05).

**Passa a ser proibido**

1. `UPDATE`/`DELETE`/`TRUNCATE` em `audit_event` pelo role da aplicação (banco recusa; código que
   tentar está errado por construção).
2. Trigger `BEFORE TRUNCATE` sobre `audit_event`.
3. Migration de dados sobre `audit_event` sem grant-back deliberado e temporário (A1/A2).
4. FK de entrada referenciando `audit_event` sem `GRANT SELECT` (mínimo) ao role inseridor (A3).
5. Alterar `acl_audit_*` (CHECKs/ações/tabelas) por esta onda (D1).
6. Chaves proibidas em `details` (`email/name/path/password/secret/token/payload`) — o CHECK recusa.
7. Backfill histórico fabricando ator/`occurred_at`/IP (D6).

---

## 7. Fora desta decisão

### 7.1 Cobertura, recorder, download, AUDIT_READ e consulta — **ADR-002**

Não decididos aqui, e nomeados: assinatura da porta `AuditRecorder` e semântica fail-closed,
catálogo de ações e mecanismo de cobertura dos 52 endpoints, download 200 em tx curta própria,
exceções nomeadas (`logout`), atualização do guard `DocumentLockScopeTest` (R3), código `AUDIT_READ`
(28º) e shape da API de consulta paginada anti-oráculo.

### 7.2 Retenção/purge/LGPD — **C-11**

Dependência dura C-11 → C-10 (programa `:367 [D]`). O C-11 decide purge, anonimização e legal-hold
sobre a emenda em 2 passos de A2 (§6). Anonimização que **preserva** a trilha (sem mutar linha) é
compatível sem exceção.

### 7.3 Outros não-escopos

- Painel frontend 'painel de trilha' (fast-follow, D5) — a decisão de **forma** da tabela não depende
  de tela nenhuma.
- Login sucesso/falha e negações de autorização — C-20 (remanescente D-13 aberto).
- Correção dos sites legados de IP que confiam em XFF sem proxy (F11 do RESEARCH/DV-2) — fora do C-10;
  a trilha nova usa `remoteAddr` e nunca XFF sem proxy confiável configurado.
- RBAC customizado/governança de `AUDIT_READ` (FU-ROADMAP-03/C-19) — aqui só a tabela e o banco.
- Particionamento por mês (gatilho em §6), assinatura digital/hash-chain (imutabilidade é do banco,
  não criptográfica — PRD §3).

---

## 8. Provas exigidas na implementação

Todos em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/audit/` (programa `:410`),
estendendo `AbstractIT` (PostgreSQL real via Testcontainers), mais o gate estático:

| IT | O que **precisa** provar |
|---|---|
| **`AuditAppendOnlyIT`** | **Duas camadas, dois SQLSTATEs** (SPIKE §7): (a) como role restrito (`SET ROLE`/`SET LOCAL ROLE` com só INSERT/SELECT), `UPDATE`/`DELETE`/`TRUNCATE` falham **`42501`** antes de varrer (`WHERE false` também falha — afirmar o erro, não `UPDATE 0`); (b) como owner/superuser sem grant-back, `UPDATE`/`DELETE` falham **`P0001`** na função do trigger; (c) `INSERT`/`SELECT` como role da app funcionam; (d) `DatabaseCleaner` (TRUNCATE de superuser) limpa `audit_event` e **não** quebra a suite nem re-roda migrations (`flyway_schema_history` intacta — SPIKE S2). |
| **`AuditRollbackIT`** | (a) operação que força falha após o recorder → rollback → `count(*)` de `audit_event` = **0** (sem órfão — fronteira §8.1); (b) recorder indisponível → escrita reprovada `503 AuditUnavailable` e **0** linhas. Irmão dos ITs ACL `EveryoneAuditRollbackIT`/`AclAuditTransactionIT`, que devem seguir verdes (RF-07). |
| Gate estático **`SchemaAlignmentTest`** | Verde para todas as colunas de §3.1 (entidade × migration; precedente F11 do ADR-001 de referência) — antes de qualquer IT ou boot. |

Invariante de regressão: `AclAudit*IT` (6), `EveryoneAuditRollbackIT` e `AclAuditTransactionIT`
seguem verdes **sem tocar** em `acl_audit_*` (RF-07). Sinal de rollback do PRD §2: `AuditAppendOnlyIT`
verde por tabela vazia ou grant errado (mutação passa) reprova o ciclo.

---

## 9. Migração

- **Arquivo** (nome congelado, um único arquivo para esta decisão):
  `backend/audit/dbupdate/src/main/resources/db/migration/audit/V20261217001__create_audit_event.sql`
  — `V` + `20261217` + `001`, formato V (data AAAAMMDD) + sequencial de 3 dígitos.
- **Justificativa da data `20261217`**: é o primeiro dia útil ≥ 2026-12-16 (mínimo exigido pelo lead:
  data ≥ 2026-12-16, após a aprovação do §16 em 2026-12-15 e após a última migration convergente
  `V20261216001` do C-09) e cai **dentro** da janela C-10 do programa (2026-12-30 → 2027-01-12 é a
  janela de entrega; a migration é escrita antes, na fase de implementação). `001` é a primeira
  migration do domínio `audit` (módulo novo, sem histórico).
- **Conteúdo**: o DDL de §3.1 (`CREATE TABLE`, CHECKs, FK, UNIQUE, 4 índices) + §3.3 (função, trigger,
  `REVOKE`, `GRANT`) em **transação única estilo Flyway** (provada no SPIKE S1 como `atlas_ecm`).
  **Nenhum** `UPDATE`/backfill de dado (D6).
- **Regras respeitadas**:
  - `spring.jpa.hibernate.ddl-auto=none` preservado — Flyway é dono do schema.
  - `classpath:db/migration/audit` entra em `spring.flyway.locations`
    (`application.properties:3`) — 1 linha, nesta SPEC; as 7 locations atuais não mudam.
  - Idempotência: `IF NOT EXISTS` em tabela/índices; constraints com nome próprio (`ck_*`/`fk_*`/`uq_*`),
    nunca o gerado.
  - `<app_role>` no `REVOKE`/`GRANT` é o `spring.datasource.username` vigente (`atlas_ecm`,
    `application.properties:10`); se o deploy separar owner/app_user (hardening A1), o GRANT vai ao
    usuário de aplicação e o REVOKE ao owner — a semântica das duas camadas não muda.
- **Gate**: `SchemaAlignmentTest` verde antes de qualquer IT/boot (§8).

---

## 10. Rito de branch/PR — intenção declarada

O template diz "1 ADR = 1 branch = 1 PR (merge humano)". **Esta fase não criou branch nem commit**
(ordem explícita do lead na P1 do C-10: sem código de produção, sem branch, sem commit). O
`ADR-INDEX.md` registra `branch = adr/prd-auditoria-append-only/01-modelo-imutabilidade` (nome
**planejado**, padrão `^adr/[slug]/NN-slug$`) e `merge = aguardando revisão humana`, porque
**nenhum merge ocorreu** e este ADR está `proposed` — o ledger não afirma artefato que não existe.
Quando o rito for executado, a branch é criada, o merge humano ocorre, e só então este ADR passa a
`accepted` e a linha do índice a `merged`. O merge é, e permanece, **humano**.

**Perguntas abertas:** nenhuma — Q-01 (`AUDIT_READ`) e Q-03 (`retention_until`) foram decididas pelo
owner em 2026-12-15 (§16 do PRD); Q-02/Q-04 são do ADR-002. Desvio declarado em §10 (branch não
criada por ordem da fase) com a guarda de que nada aqui é afirmado como existente.

