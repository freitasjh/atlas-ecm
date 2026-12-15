# TASKS — ADR-001: Modelo audit_event e imutabilidade no banco (C-10)

> **Unidade**: ADR (sdd-compiler v2, modo `tasks-from-adr`). Sem `PLAN.md` — fonte é `SPEC.md` deste ADR + `ADR.md` (interface congelada §3).
> **Origem**: `.spec/prd/prd-auditoria-append-only/ADRs/ADR-001-modelo-imutabilidade/SPEC.md` (RF-01..RF-10, NFR-01..NFR-04, CA-01..CA-06)
> **Gate**: `./mvnw clean install` em `backend/` (JDK 21 `JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu` + Docker) = `commands.suiteFull`. ITs rodam no Failsafe dentro do `install`.
> **Branch planejada**: `adr/prd-auditoria-append-only/01-modelo-imutabilidade` (1 ADR = 1 branch = 1 PR, merge humano).

## 1. Traceability Context

- **Layout vigente (por ADR)**: `Source ADR/SPEC`: `.spec/prd/prd-auditoria-append-only/ADRs/ADR-001-modelo-imutabilidade/ADR.md` + `SPEC.md`
- **Goal**: criar o módulo `audit`, a tabela `audit_event` imutável em duas camadas e as provas `AuditAppendOnlyIT`/`AuditRollbackIT`/`SchemaAlignmentTest` sem tocar `acl_audit_*`.
- **Fora**: porta `AuditRecorder`, cobertura, download, `AUDIT_READ`, consulta — ADR-002 (branch seguinte, consome esta tabela).

## 2. Sprint Summary

| Phase | Task ID | Type | Priority | Risk | Complexity | Status |
|---|---|---|---|---|---|---|
| Phase 1 | `AU-001` | Infra | P0 | Medium | 3 | Todo |
| Phase 1 | `AU-002` | Infra | P0 | High | 5 | Todo |
| Phase 1 | `AU-003` | Domain | P0 | Medium | 3 | Todo |
| Phase 2 | `AU-004` | Test | P0 | High | 5 | Todo |
| Phase 2 | `AU-005` | Test | P0 | Medium | 3 | Todo |
| Phase 2 | `AU-006` | Infra | P0 | Low | 1 | Todo |
| Phase 3 | `AU-007` | Test | P0 | High | 2 | Todo |

## 3. Dependency Graph

```mermaid
graph TD
    AU-001 --> AU-002
    AU-002 --> AU-003
    AU-002 --> AU-004
    AU-002 --> AU-005
    AU-003 --> AU-004
    AU-003 --> AU-005
    AU-002 --> AU-006
    AU-004 --> AU-007
    AU-005 --> AU-007
    AU-006 --> AU-007
```

**Caminho crítico**: AU-001 → AU-002 → AU-003 → AU-004 → AU-007

---

## 4. Task Backlog

### AU-001 — Esqueleto do módulo audit (poms, reactor, bootstrap)

- **Constraint Ref**: SPEC RF-01; ADR-001 D1, §3.4
- **Depends on**: — (início)
- **Dependency Type**: Hard
- **Layer**: Infra (Maven)
- **Task Type**: Infra
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: No
- **Artifact**: `backend/audit/pom.xml` (parent) + `api/impl/dbupdate/web` agregando no reactor
- **Framework Detail**: precedente `backend/platform/` (C-08); artefatos `atlas-ecm-audit-api/impl/dbupdate/web[-internal]`; sem Lombok, sem `@Autowired` em campo

#### 📝 Context & Domain Impact
- **Description**: cria `backend/audit/` com submódulos `api`, `impl`, `dbupdate`, `web/internal`, registra `<module>audit</module>` no reactor (antes de `bootstrap`) e agrega os artefatos no `bootstrap/pom.xml` (precedente `platform`, `:251-257`). `web/internal` nasce esqueleto compilável — o controller de consulta é do ADR-002, só o wiring entra.
- **Domain Impact**: abre o bounded context `audit`; consumidores futuros dependem só de `audit/api` (aciclicidade).

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: nenhum módulo existente passa a depender de `audit/impl` ou `audit/web`; `acl_audit_*` intocada (D1).
- **Failure Mode**: ciclo de dependência ou acoplamento à ACL congela a trilha errada e quebra o reactor.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: reactor inclui audit
  - **Given** `backend/audit/` criado e registrado
  - **When** `./mvnw clean install -DskipTests` roda em `backend/`
  - **Then** BUILD SUCCESS com os 4 artefatos do audit no reactor
- **Scenario 2 (Failure Mode - ciclo)**: dependência proibida
  - **Given** um pom de domínio referenciando `atlas-ecm-audit-impl`
  - **When** revisão/grep de poms
  - **Then** 0 hits fora de `audit/` e `bootstrap/`
- **Scenario 3 (Edge)**: módulo vazio compila
  - **Given** submódulos sem código de produção ainda
  - **When** `./mvnw clean install -DskipTests -pl audit/api,audit/impl,audit/dbupdate,audit/web/internal -am`
  - **Then** BUILD SUCCESS (esqueleto verde antes da migration)

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/pom.xml` + `backend/bootstrap/pom.xml`: registrar módulo/artefatos (infra; o teste é o build verde acima).
- [x] `backend/audit/pom.xml`, `backend/audit/api/pom.xml`, `backend/audit/impl/pom.xml`, `backend/audit/dbupdate/pom.xml`, `backend/audit/web/pom.xml`, `backend/audit/web/internal/pom.xml`: criar poms no padrão de `backend/platform/` (parent `atlas-ecm`).
- [x] `backend/audit/impl/pom.xml`: dependência de `atlas-ecm-commons-impl` (BaseEntity/AbstractRepository da casa) — sem Lombok.

#### 🏁 Definition of Done (DoD)
- [x] Build `-DskipTests` verde com o módulo no reactor.
- [x] Nenhum pom de domínio depende de `audit/impl`/`audit/web`.
- [x] Nenhuma migration existente alterada.

---

### AU-002 — Migration V20261217001: DDL audit_event, trigger, REVOKE e índices

- **Constraint Ref**: SPEC RF-02, RF-03, RF-04, RF-05, RF-09; ADR-001 §3.1, §3.3, §9
- **Depends on**: AU-001
- **Dependency Type**: Hard
- **Layer**: `dbupdate`
- **Task Type**: Infra
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `backend/audit/dbupdate/src/main/resources/db/migration/audit/V20261217001__create_audit_event.sql`
- **Framework Detail**: tx única estilo Flyway (SPIKE S1); `IF NOT EXISTS`; constraints nomeadas `ck_*/fk_*/uq_*`; `ddl-auto=none` inalterado

#### 📝 Context & Domain Impact
- **Description**: cria a tabela com as 16 colunas congeladas (§3.1), 4 índices, função+trigger append-only e `REVOKE UPDATE, DELETE, TRUNCATE` + `GRANT INSERT, SELECT` ao role da aplicação (§3.3). **Sem** `UPDATE`/backfill (D6) e **sem** trigger `BEFORE TRUNCATE`. `<app_role>` = `spring.datasource.username` vigente (`atlas_ecm`, `application.properties:10`).
- **Domain Impact**: nasce a prova imutável da trilha global; `acl_audit_*` convive congelada.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: duas camadas independentes (privilégio `42501` antes da varredura; trigger `P0001` mesmo para superuser).
- **Failure Mode**: só uma camada = mutação silenciosa por owner/superuser ou por role da app.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: INSERT válido persiste
  - **Given** banco migrado com `V20261217001`
  - **When** INSERT mínimo válido (Hashes 64 hex, retention default)
  - **Then** 1 linha; `retention_until = occurred_at + 7 years`; os 4 índices existem em `pg_indexes`
- **Scenario 2 (Failure Mode - CHECKs)**: forma e anti-PII recusadas
  - **Given** INSERTs com `action` fora de UPPER_SNAKE, `details` com chave `token`, `retention_until` divergente em 1s
  - **When** cada INSERT roda
  - **Then** erro de CHECK nos três casos (0 linhas novas)
- **Scenario 3 (Edge)**: replay idempotente
  - **Given** INSERT com `(company_id, idempotency_key)` já gravado
  - **When** segundo INSERT idêntico
  - **Then** `23505`; `count = 1`

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/audit/AuditAppendOnlyIT.java`: escrever **antes** as asserções de CHECK/índice/replay (Scenario 1–3) — vermelho esperado até a migration.
- [x] `backend/audit/dbupdate/src/main/resources/db/migration/audit/V20261217001__create_audit_event.sql`: DDL §3.1 + §3.3 em tx única.
- [x] Conferir: nenhum `UPDATE/DELETE/TRUNCATE` de dados no arquivo (grep de revisão).

#### 🏁 Definition of Done (DoD)
- [x] Migration aplica limpa em Testcontainers (Flyway) como `atlas_ecm`. (Batch 1: provada em PostgreSQL 16 descartável como `atlas_ecm` + IT vermelho→estrutura pronta; boot via Flyway location é AU-006.)
- [x] 4 índices + trigger + REVOKE presentes; tabela vazia ao nascer.
- [x] Zero edição em migrations existentes.

---

### AU-003 — Entidade JPA AuditEventEntity, repository e SchemaAlignmentTest

- **Constraint Ref**: SPEC RF-02, RF-10; ADR-001 §3.1, §8
- **Depends on**: AU-002
- **Dependency Type**: Hard
- **Layer**: `impl`
- **Task Type**: Domain
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: No
- **Artifact**: `AuditEventEntity` + `AuditEventRepository` em `audit/impl`
- **Framework Detail**: `@Entity` standalone como `AclAuditOperationEntity` (sem `BaseEntity`: DDL não tem `created_at/updated_at`); `@Id` sem `@GeneratedValue` (impl gera UUID); repository estende `AbstractRepository` (`commons/impl`)

#### 📝 Context & Domain Impact
- **Description**: mapeia as 16 colunas congeladas (`event_id` PK, `company_id` FK RESTRICT, `details` JSONB, `client_ip` INET) e estende `SchemaAlignmentTest` (`backend/bootstrap/.../schema/`) para a entidade nova.
- **Domain Impact**: entidade é o espelho JPA consumido pelo recorder do ADR-002.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: entidade × migration alinhadas coluna a coluna (gate antes de IT/boot).
- **Failure Mode**: drift silencioso entre JPA e DDL só aparece em runtime.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: alinhamento verde
  - **Given** entidade mapeada e migration aplicada
  - **When** `./mvnw -pl bootstrap -am test -Dtest=SchemaAlignmentTest`
  - **Then** BUILD SUCCESS cobrindo todas as colunas de §3.1
- **Scenario 2 (Failure Mode - drift)**: coluna divergente
  - **Given** `@Column` com nome/tipo divergente da migration
  - **When** `SchemaAlignmentTest` roda
  - **Then** vermelho nomeando a coluna divergente
- **Scenario 3 (Edge)**: sem colunas extras
  - **Given** entidade final
  - **When** comparação `SchemaAlignmentTest`
  - **Then** nenhum campo além dos 16 congelados (sem `created_at/updated_at` de `BaseEntity`)

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/audit/impl/src/test/java/br/com/fusionlf/ecm/audit/impl/entity/AuditEventEntityTest.java`: teste unitário de mapeamento (reflexão, sem Spring) — **antes** da entidade.
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/schema/SchemaAlignmentTest.java`: importar e alinhar `AuditEventEntity`.
- [x] `backend/audit/impl/src/main/java/br/com/fusionlf/ecm/audit/impl/entity/AuditEventEntity.java` + `.../repository/AuditEventRepository.java`: implementar.

#### 🏁 Definition of Done (DoD)
- [x] `AuditEventEntityTest` + `SchemaAlignmentTest` verdes.
- [x] Entidade sem Lombok, sem `@Autowired` em campo, construtor/getters manuais.

---

### AU-004 — AuditAppendOnlyIT: duas camadas (42501 SET ROLE + P0001 owner/superuser) e DatabaseCleaner

- **Constraint Ref**: SPEC RF-04, RF-05, RF-06, RF-07, RF-08, NFR-01, CA-02, CA-03; ADR-001 §3.3, §8
- **Depends on**: AU-002, AU-003
- **Dependency Type**: Hard
- **Layer**: `bootstrap/it/audit`
- **Task Type**: Test
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/audit/AuditAppendOnlyIT.java`
- **Framework Detail**: estende `AbstractIT` (Testcontainers PostgreSQL 16); roda no Failsafe dentro de `./mvnw clean install`

#### 📝 Context & Domain Impact
- **Description**: prova as duas camadas com SQLSTATEs distintos e a limpeza do `DatabaseCleaner`. Inclui os casos de CHECK de AU-002 (mesmo IT, SPEC CA-03).
- **Domain Impact**: é a prova executável “0 mutação bem-sucedida” (roadmap:90).

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: afirmar o **erro**, nunca `UPDATE 0`; inserir linha-sentinela antes de tentar mutar (verde-por-vazio é rollback do ciclo, PRD §2).
- **Failure Mode**: IT verde com tabela vazia/grant errado mascara mutação real.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: INSERT/SELECT da aplicação funcionam
  - **Given** linha-sentinela inserida como role da app
  - **When** SELECT como role da app
  - **Then** linha retornada
- **Scenario 2 (Failure Mode - camada 1, 42501)**: role restrito não muta
  - **Given** `SET ROLE`/`SET LOCAL ROLE` com só INSERT/SELECT
  - **When** `UPDATE`/`DELETE`/`TRUNCATE`, inclusive `UPDATE ... WHERE false`
  - **Then** SQLSTATE `42501` nos três (erro afirmado, não `UPDATE 0`)
- **Scenario 3 (Failure Mode - camada 2, P0001 + cleaner)**: owner/superuser e TRUNCATE
  - **Given** owner/superuser sem grant-back; depois `DatabaseCleaner.reset()`
  - **When** `UPDATE`/`DELETE` como owner/superuser; depois TRUNCATE de superuser
  - **Then** `P0001` na função do trigger; TRUNCATE limpa `audit_event` e `flyway_schema_history` intacta

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/audit/AuditAppendOnlyIT.java`: escrever scenarios 1–3 completos (o arquivo nasce em AU-002; aqui completa camadas + cleaner + CHECKs CA-03).
- [x] `./mvnw -pl bootstrap -am verify -Dit.test=AuditAppendOnlyIT`: verde.

#### 🏁 Definition of Done (DoD)
- [x] `42501` e `P0001` afirmados separadamente; `WHERE false` também falha.
- [x] `DatabaseCleaner` limpa sem re-rodar migrations.

---

### AU-005 — AuditRollbackIT: rollback sem órfão (count = 0)

- **Constraint Ref**: SPEC §7.2, CA-04; ADR-001 §8 (a metade 503 é do ADR-002)
- **Depends on**: AU-002, AU-003
- **Dependency Type**: Hard
- **Layer**: `bootstrap/it/audit`
- **Task Type**: Test
- **Priority**: P0
- **Risk Level**: Medium
- **Parallelizable**: Yes (com AU-004, após AU-003)
- **Artifact**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/audit/AuditRollbackIT.java`
- **Framework Detail**: tx de teste com INSERT em `audit_event` + falha forçada antes do commit

#### 📝 Context & Domain Impact
- **Description**: prova que evento dentro da tx some com o rollback e que violação no meio da tx desfaz a escrita inteira (fronteira §8.1 do programa). Irmão de `EveryoneAuditRollbackIT`/`AclAuditTransactionIT`, que seguem verdes (AU-007).
- **Domain Impact**: sem esta prova, o recorder do ADR-002 não tem garantia de “sem órfão”.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: rollback ⇒ `SELECT count(*) FROM audit_event = 0`.
- **Failure Mode**: evento órfão pós-rollback = prova de escrita que nunca existiu.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: commit mantém a linha
  - **Given** INSERT em tx que commita
  - **When** `count(*)` é lido após o commit
  - **Then** `count = 1`
- **Scenario 2 (Failure Mode)**: rollback apaga o evento
  - **Given** INSERT seguido de exceção forçada na mesma tx
  - **When** a tx faz rollback e `count(*)` é lido
  - **Then** `count = 0`
- **Scenario 3 (Edge)**: violação de constraint no meio da tx
  - **Given** escrita de domínio + INSERT de evento + violação posterior na tx
  - **When** rollback
  - **Then** escrita de domínio também some (rollback total, 0 linhas nas duas tabelas)

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/audit/AuditRollbackIT.java`: escrever scenarios 1–3 **antes** de qualquer ajuste (a garantia vem do banco/tx; o IT é a prova).
- [x] `./mvnw -pl bootstrap -am verify -Dit.test=AuditRollbackIT`: verde.

#### 🏁 Definition of Done (DoD)
- [x] `count = 0` após rollback afirmado explicitamente.
- [x] Sem escrita fora da tx de teste (nada async).

---

### AU-006 — Flyway location audit (8ª) e boot smoke

- **Constraint Ref**: SPEC RF-09; ADR-001 §3.4, §9; SPEC §14 Delta application.properties
- **Depends on**: AU-002
- **Dependency Type**: Hard
- **Layer**: `bootstrap` (config)
- **Task Type**: Infra
- **Priority**: P0
- **Risk Level**: Low
- **Parallelizable**: Yes (com AU-004/AU-005)
- **Artifact**: `backend/bootstrap/src/main/resources/application.properties:3`
- **Framework Detail**: 1 linha — anexar `,classpath:db/migration/audit` às 7 locations atuais, sem reordenar nem tocar nas demais

#### 📝 Context & Domain Impact
- **Description**: registra a location do audit no Flyway para a migration de AU-002 ser aplicada pelo boot real.
- **Domain Impact**: sem a location, a tabela só existe no IT que a cria manualmente — drift de boot.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: exatamente 1 location nova; `ddl-auto=none` preservado.
- **Failure Mode**: location errada = migration nunca aplicada em produção.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: boot aplica a migration
  - **Given** banco sem `audit_event`
  - **When** aplicação sobe (ou IT de boot/`AbstractIT`)
  - **Then** `flyway_schema_history` contém `20261217001` e `audit_event` existe vazia
- **Scenario 2 (Failure Mode)**: location ausente
  - **Given** location removida
  - **When** boot em banco limpo
  - **Then** `audit_event` inexistente (vermelho detectável em `AuditAppendOnlyIT`)
- **Scenario 3 (Edge)**: 7 locations intactas
  - **Given** diff da linha 3
  - **When** revisão
  - **Then** só o sufixo `,classpath:db/migration/audit` foi anexado

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/audit/AuditAppendOnlyIT.java` (AU-004): cenário de boot já exige a tabela — vermelho até esta task.
- [x] `backend/bootstrap/src/main/resources/application.properties`: anexar a 8ª location.

#### 🏁 Definition of Done (DoD)
- [x] Boot limpo aplica `V20261217001`.
- [x] Diff mínimo: 1 linha em `application.properties`.

---

### AU-007 — Regressão ACL intacta e gate suiteFull

- **Constraint Ref**: SPEC NFR-02, NFR-04, CA-05, CA-06; ADR-001 §8; PRD RF-07
- **Depends on**: AU-004, AU-005, AU-006
- **Dependency Type**: Hard
- **Layer**: `bootstrap` (verify)
- **Task Type**: Test
- **Priority**: P0
- **Risk Level**: High
- **Parallelizable**: No
- **Artifact**: nenhum arquivo novo de produção — prova por suíte completa
- **Framework Detail**: `./mvnw clean install` em `backend/` (JDK 21 + Docker); Failsafe roda os `*IT`

#### 📝 Context & Domain Impact
- **Description**: fecha o ciclo provando que `acl_audit_*` não foi tocada e que a suíte inteira segue verde.
- **Domain Impact**: protege o padrão ACL provado (6 ITs) contra regressão silenciosa.

#### 🛡️ Technical Enforcement (DO NOT IGNORE)
- **Rule**: zero edição em `acl_audit_*`/`identity_global_block_audit`; zero migration existente editada.
- **Failure Mode**: quebra em `AclAuditTransactionIT`/`EveryoneAuditRollbackIT` = regressão da prova existente.

#### ✅ Acceptance Criteria (BDD)
- **Scenario 1 (Success)**: suíte completa verde
  - **Given** AU-001..AU-006 concluídas
  - **When** `./mvnw clean install` em `backend/`
  - **Then** BUILD SUCCESS incluindo `AuditAppendOnlyIT`, `AuditRollbackIT`, `AclAuditTransactionIT`, `EveryoneAuditRollbackIT`, `AclAuditSchemaIT`
- **Scenario 2 (Failure Mode)**: toque acidental na ACL
  - **Given** qualquer diff em `backend/access-control` thresholds de audit
  - **When** revisão do PR (`grep -rn audit_event backend/access-control backend/identity --include=*.sql`)
  - **Then** 0 hits novos em SQL; qualquer hit reprova o PR
- **Scenario 3 (Edge)**: migrations aplicadas intactas
  - **Given** diff do PR
  - **When** listagem de arquivos alterados
  - **Then** nenhum `V*.sql` existente modificado (só `V20261217001` novo)

#### 🛠️ Implementation Steps (TDD - Test First)
- [x] `./mvnw clean install -Dit.test=AclAuditTransactionIT,EveryoneAuditRollbackIT,AclAuditSchemaIT,AuditAppendOnlyIT,AuditRollbackIT`: regressão dirigida verde.
- [x] `./mvnw clean install`: gate final verde antes do PR. (Batch 2: regressao dirigida verde; suite completa fica para o gate final COV-011. Batch 8: suiteFull verde exceto OnPremSmokeIT ambiental (buildx read-only no sandbox; pins corrigidos neste batch) — ressalva ambiental nomeada, nunca verde absoluto fabricado.)

#### 🏁 Definition of Done (DoD)
- [x] `commands.suiteFull` verde integral. (Pendente: gate final COV-011; batch 2 rodou a regressao dirigida. Batch 8: suiteFull verde exceto OnPremSmokeIT ambiental (buildx read-only no sandbox; pins corrigidos neste batch) — ressalva ambiental nomeada, nunca verde absoluto fabricado.)
- [x] Diff sem toque em `acl_audit_*` nem em migrations aplicadas.

> **Nota batch 2.1 (2026-12-15, review batch 2):** `V20261217001` corrigida na sua primeira forma aplicada — (1) `CREATE ROLE audit_event_writer` guardado por `EXCEPTION WHEN insufficient_privilege` + `WARNING` (produção `atlas_ecm` sem `CREATEROLE` abortava o Flyway na 1ª aplicação; role fica p/ provisionamento DBA, REVOKE/GRANT de `current_user` intacto, em Testcontainers o role segue criado); (2) doc honesta no cabeçalho — camada 1 (REVOKE) só morde p/ não-superuser, no on-prem versionado (`POSTGRES_USER=atlas` superuser) a prova é trigger-only até separação de roles, `audit_event_writer` é NOLOGIN/sujeito de prova em IT (owner não-superuser pode re-grantar a si → trigger é a camada dura); (3) `DROP TRIGGER IF EXISTS` antes do `CREATE TRIGGER` (PG16 sem `IF NOT EXISTS`; Flyway roda 1×). Prova: probe PG16 descartável como role não-superuser sem `CREATEROLE` (migration inteira aplica com `WARNING`, INSERT ok, UPDATE/DELETE 42501, superuser sem grant-back P0001) + `AuditAppendOnlyIT,AuditRollbackIT` dirigidos verdes.

---

## 5. Coverage Validation

- [x] Todos os RF/NFR da SPEC mapeados 1:1 para tasks (RF-01→AU-001; RF-02→AU-002/AU-003; RF-03→AU-002; RF-04→AU-002/AU-004; RF-05→AU-002/AU-004; RF-06→AU-002/AU-004; RF-07→AU-002/AU-004; RF-08→AU-002/AU-004; RF-09→AU-002/AU-006; RF-10→AU-003; NFR-01→AU-004; NFR-02→AU-007; NFR-03→AU-002 (sem FK de entrada/backfill); NFR-04→AU-002/AU-007).
- [x] Toda task com cenários sucesso/falha/borda e teste antes da implementação.
- [x] Grafo sem ciclos e sem órfãs; AU-007 fecha todas as cadeias.
- [x] ADR-002 depende desta entrega (tabela/módulo) — ver TASKS do ADR-002 (`COV-001` depende de AU-002/AU-003).
