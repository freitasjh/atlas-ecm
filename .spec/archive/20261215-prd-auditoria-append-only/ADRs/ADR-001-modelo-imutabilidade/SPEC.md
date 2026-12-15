# SPEC — ADR-001: Modelo audit_event e imutabilidade no banco (C-10)

> **Unidade**: ADR (sdd-compiler v2, modo `spec-from-adr`). Sem `PLAN.md` — o ADR já é o plano.
> **Fonte**: `.spec/prd/prd-auditoria-append-only/ADRs/ADR-001-modelo-imutabilidade/ADR.md` (status accepted, 2026-12-15)
> **Insumos**: `PRD.md` aprovado (RF-03/RF-06/RF-07/RF-09), `RESEARCH.md`, `SPIKE.md` (GO com condições A1/A2/A3 absorvidas no ADR-001 §6)
> **Escopo desta SPEC**: somente o modelo persistido e a imutabilidade no banco. Porta, cobertura, download, `AUDIT_READ` e consulta são do ADR-002.
> **Regras da casa**: Java 21 / Spring Boot 4.1.1, sem Lombok, sem `@Autowired` em campo, Tomcat, `ddl-auto=none`, Flyway dono do schema.

## 1. Architecture Decision Records (ADRs)

Esta SPEC especifica **uma** decisão — a do ADR-001. Detalhe e alternativas rejeitadas vivem no ADR; aqui ficam as decisões congeladas que viram requisito.

| ADR | Decisão (congelada) | Origem no ADR-001 |
|---|---|---|
| ADR-001 D1 | Tabela única genérica `audit_event` no **módulo `audit` novo** (`api/impl/dbupdate/web`), convivendo com `acl_audit_*` **congelada** — nenhuma alteração em CHECKs, ações ou tabelas da ACL | §2 D1, §3.4 |
| ADR-001 D3 | Imutabilidade em **duas camadas**: (a) trigger `BEFORE UPDATE OR DELETE` com `RAISE` (SQLSTATE `P0001`); (b) `REVOKE UPDATE, DELETE, TRUNCATE` + `GRANT INSERT, SELECT` ao role da aplicação (SQLSTATE `42501`) | §2 D3, §3.3 |
| ADR-001 D5 | `retention_until = occurred_at + 7 years` por `CHECK` (padrão ACL, Q-03 afirmada no §16 do PRD) | §2 D5, §3.1 |
| ADR-001 D6 | Go-forward **sem backfill**: a tabela nasce vazia | §2 D6, §5 |
| ADR-001 D7 | `action`/`resource_type` = texto validado na porta, **sem** `CHECK` enumerando vocabulário; o banco pinna só a forma (UPPER_SNAKE, até 64) | §2 D7, §3.2 |

## 2. Domain Context, Tenant Strategy & Provisioning

- **Bounded Context**: `audit` — trilha global append-only de escrita e download. Novo módulo Maven `backend/audit/` com submódulos `api`, `impl`, `dbupdate`, `web/internal` (precedente `platform` C-08, `bootstrap/pom.xml:251-257`, mais `web` porque a consulta existe nesta onda via ADR-002).
- **System Type**: monólito modular (Spring Boot) + PostgreSQL via Flyway. Sem broker, sem scheduler, sem frontend nesta decisão.
- **Tenant Strategy**: row-level isolation por `company_id` **NOT NULL** com FK `REFERENCES company(id) ON DELETE RESTRICT` — o corte por tenant é estrutural, nunca filtro opcional do caller.
- **Tenant Provisioning**: **sem mudança** no caminho de criação de empresa (`CompanyServiceImpl.create`). Empresa nova simplesmente passa a ter linhas em `audit_event` quando escritas ocorrerem (o recorder, ADR-002, lê o ator de `CompanyContext`).
- **Tenant Lifecycle**: suspensão/exclusão de tenant **não** apaga trilha — `ON DELETE RESTRICT` impede apagar empresa com eventos; purge/anonimização são do C-11 (fora, §11).

## 3. Identity & Access Management (IAM)

- **Identity Provider**: inalterado (JWT RS256 local existente). Esta SPEC não cria autenticação nova.
- **Role da aplicação**: `spring.datasource.username` vigente (`atlas_ecm`, `application.properties:10`) roda Flyway **e** aplicação hoje (F16). O `<app_role>` do `REVOKE`/`GRANT` é esse usuário; se o deploy separar owner != app_user (hardening A1), o `GRANT` vai ao usuário de aplicação e o `REVOKE` ao owner — a semântica das duas camadas não muda (ADR-001 §9).
- **RBAC Matrix** (deste ADR):

| Papel | Recurso | INSERT | SELECT | UPDATE/DELETE/TRUNCATE | Escopo |
|---|---|---|---|---|---|
| Role da aplicação (`atlas_ecm`) | `audit_event` | ✅ | ✅ | ❌ `42501` | tenant da linha |
| Owner / superuser sem grant-back | `audit_event` | ✅ | ✅ | ❌ `P0001` (trigger) | — |
| Tenant admin com `AUDIT_READ` | API de consulta (ADR-002 §3.6) | — | via API | ❌ (sem endpoint de escrita) | próprio tenant |

## 4. Security, Key Management (KMS) & Disaster Recovery

- **Key Management**: N/A — nenhum segredo, chave ou certificado novo neste ADR (a imutabilidade é do banco, não criptográfica — PRD §3).
- **Segredos em log**: proibido gravar segredo em `details` (CHECK anti-PII, RF-06) e proibido logar payload da trilha (`.agents/rules/security-standard.md` §3.1.16).
- **Backup & Disaster Recovery**: sem mudança — reutiliza backup/PITR já existentes do PostgreSQL. A trilha herda a mesma retenção operacional do banco; purge lógico de 7 anos é do C-11.
- **RTO/RPO**: herdados da infraestrutura vigente (nenhum objetivo novo é criado por este ADR).

## 5. Data Model & Concurrency

### 5.1 ERD

```mermaid
erDiagram
    company ||--o{ audit_event : "company_id FK ON DELETE RESTRICT"
    audit_event {
        uuid event_id PK "DEFAULT gen_random_uuid()"
        uuid company_id FK "NOT NULL"
        uuid actor_user_id "NULL sem ator autenticado"
        uuid actor_company_user_id "NULL sem membership"
        varchar action "CHECK forma UPPER_SNAKE"
        varchar resource_type "CHECK forma UPPER_SNAKE"
        uuid resource_id "NULL sem alvo único"
        varchar outcome "CHECK SUCCESS/REJECTED/FAILED"
        timestamptz occurred_at "DEFAULT CURRENT_TIMESTAMP"
        uuid correlation_id "NOT NULL"
        varchar idempotency_key "UNIQUE (company_id, idempotency_key)"
        char request_fingerprint "CHECK 64 hex minusculos"
        char payload_hash "CHECK 64 hex minusculos"
        inet client_ip "NULL quando indisponivel"
        jsonb details "CHECK objeto sem chaves proibidas"
        timestamptz retention_until "CHECK = occurred_at + 7 years"
    }
```

DDL congelado completo: ADR-001 §3.1 (colunas, tipos, nulabilidade, defaults e CHECKs) + §3.3 (função, trigger, `REVOKE`, `GRANT`) + 4 índices. Esta SPEC não re-decide coluna nenhuma; divergência é nova decisão.

### 5.2 Concurrency & Consistency

| Operação | Estratégia | Motivo |
|---|---|---|
| INSERT de evento (1/operação HTTP) | Append-only, sem lock otimista nem pessimista | Linha imutável nunca é relida para escrita; concorrência é só de INSERTs |
| Replay com mesma `(company_id, idempotency_key)` | `UNIQUE` rejeita `23505`; o recorder (ADR-002) trata como duplicidade já gravada | Idempotência estrutural no banco (RF-08) |
| Lote (move/delete em árvore) | **1 linha** por operação HTTP, ids afetados em `details` (array) | Evita explosão de volume; `saveAll` + 1 flush, contagem de queries constante (precedente `AclNPlusOneIT`) |

### 5.3 Entidade JPA (decisão de mapeamento)

- `AuditEventEntity` em `audit/impl` segue o precedente `AclAuditOperationEntity` (`access-control/impl/.../entity/`): `@Entity` standalone com `@Id` em `event_id` **sem** `@GeneratedValue` — o impl gera o UUID (como a ACL gera `operationId`).
- **Não** estende `BaseEntity` (`commons/impl`): o DDL congelado **não** tem `created_at`/`updated_at`, e estender exigiria colunas fora do §3.1 do ADR. `SchemaAlignmentTest` (CA-01) é o portão que prova entidade × migration.
- Repository `AuditEventRepository` estende `AbstractRepository` (`commons/impl/.../repository/`), no padrão da casa.

## 6. Event Model, Integrations & Messaging Isolation

- **Nenhum** evento de domínio é publicado ou consumido por este ADR. O Event Registry é **N/A — sem barramento nesta decisão**: a trilha é escrita síncrona na tx (porta do ADR-002), nunca derivada de evento/outbox.
- `ContentDownloaded` (pré-load, sem `companyId`, F12) **não** é fonte da trilha — congelado no ADR-002 §3.4.
- Outbox C-08 segue só para distribuição (RabbitMQ), não para prova (ADR-002 §5).

## 7. Invariants & Property-Based Testing (PBT)

### 7.1 Entity Invariants

| Entidade | Propriedade (invariante) | Origem |
|---|---|---|
| `audit_event` | `company_id` NOT NULL + FK RESTRICT: evento sem tenant é impossível no banco | ADR §3.1 |
| `audit_event` | `action` e `resource_type` casam a forma UPPER_SNAKE (início em letra, até 64 chars) — vocabulário **não** enumerado no CHECK | ADR §3.2/D7 |
| `audit_event` | `outcome IN (SUCCESS, REJECTED, FAILED)`; nesta onda o writer grava `SUCCESS` (e `REJECTED` em recusa já modelada) | ADR §3.1 |
| `audit_event` | `retention_until = occurred_at + INTERVAL 7 years` (CHECK + DEFAULT) | ADR D5 |
| `audit_event` | `request_fingerprint` e `payload_hash` = 64 hex minúsculos (SHA-256) | ADR §3.1 |
| `audit_event` | `idempotency_key` não-branca; `UNIQUE (company_id, idempotency_key)` | ADR §3.1 |
| `audit_event` | `details` é objeto JSONB **sem** `email/name/path/password/secret/token/payload` | ADR §3.1 (anti-PII da ACL) |
| `audit_event` | `client_ip` é `INET` válido ou NULL — string malformada é recusada pelo banco | ADR §3.1/D4 |

### 7.2 Workflow & State Invariants

- **Append-only**: após o INSERT, nenhuma transição de estado existe — `UPDATE`/`DELETE` falham no banco (`42501`/`P0001`) e nenhum repository de escrita além de `save` é exposto pelo módulo.
- **Rollback sem órfão**: evento inserido dentro da tx da escrita some com o rollback (`count = 0` provado em `AuditRollbackIT`, CA-04).
- **Sem FK de entrada** (A3): nenhuma tabela referencia `audit_event` nesta onda; `actor_*` e `resource_id` são UUIDs sem FK.
- **Sem backfill** (D6): linhas históricas pré-cutover nunca são fabricadas com ator/`occurred_at`/IP inventados.

### 7.3 Generator Constraints (Testing Data)

| Campo | Tipo | Restrição | Objetivo PBT |
|---|---|---|---|
| `action` | VARCHAR(64) | `^[A-Z][A-Z0-9_]{0,63}$` | Gerar strings válidas/inválidas e afirmar rejeição das inválidas |
| `idempotency_key` | VARCHAR(255) | não-branca após BTRIM | Replay duplicado não cria segunda linha |
| `details` | JSONB objeto | sem as 7 chaves proibidas | Qualquer chave proibida ⇒ erro de CHECK |
| `retention_until` | TIMESTAMPTZ | `= occurred_at + 7 years` exato | Desvio de 1s ⇒ erro de CHECK |

## 8. Functional Requirements & Core Journeys

```mermaid
journey
    title Escrita auditada com prova imutavel
section Escrita
  Executar escrita em servico transacional: 5: Ator
  Recorder grava evento na mesma tx: 5: Sistema
section Prova
  Consultar trilha por API (ADR-002): 4: Admin
  Tentar mutar audit_event e falhar no banco: 5: Auditor
```

### 8.1 Requisitos funcionais

| ID | Requisito | Rastreio (ADR-001) | Rastreio (PRD) | Critério executável |
|---|---|---|---|---|
| RF-01 | Módulo `audit` novo criado com `api/impl/dbupdate/web`, agregado no reactor e no `bootstrap`, espelhando o precedente `platform`; consumidores dependem só de `audit/api` | D1, §3.4 | RF-07 (convivência) | `./mvnw clean install -DskipTests` verde com os 4 artefatos no reactor; `grep` de dependência de `audit/impl` fora do módulo = 0 hits |
| RF-02 | DDL de `audit_event` aplicada conforme §3.1: 16 colunas, PK `event_id`, FK RESTRICT, CHECKs de forma/outcome/retention/hex/não-branco, `UNIQUE (company_id, idempotency_key)`, defaults | §3.1 | RF-09 (forma do evento) | `SchemaAlignmentTest` verde (CA-01); INSERT mínimo válido persiste 1 linha |
| RF-03 | 4 índices de consulta/retencao criados (`company_resource_occurred`, `company_actor_occurred`, `company_occurred`, `retention_until`) | §3.1 | RF-01 (consulta ADR-002) | `SELECT indexname FROM pg_indexes WHERE tablename = audit_event` retorna os 4 nomes congelados |
| RF-04 | Camada trigger: `BEFORE UPDATE OR DELETE` por linha levanta `audit_event is append-only` (`P0001`) como owner/superuser sem grant-back | D3, §3.3 | RF-03 | `AuditAppendOnlyIT` parte (b): SQLSTATE `P0001` (CA-02) |
| RF-05 | Camada privilégio: `REVOKE UPDATE, DELETE, TRUNCATE` + `GRANT INSERT, SELECT` ao role da aplicação; mutação como role restrito falha `42501` **antes** de varrer linhas (inclusive `WHERE false`) | D3, §3.3 | RF-03 | `AuditAppendOnlyIT` parte (a): SQLSTATE `42501` via `SET ROLE`/`SET LOCAL ROLE` (CA-02) |
| RF-06 | `details` recusa as 7 chaves proibidas (`email/name/path/password/secret/token/payload`) e tipos não-objeto | §3.1 | RF-06 | INSERT com cada chave proibida ⇒ erro de CHECK; INSERT com objeto limpo ⇒ sucesso (CA-03) |
| RF-07 | `retention_until = occurred_at + 7 years` garantido por DEFAULT + CHECK; caller nunca fornece o valor | D5, §3.1 | RF-09, Q-03 | INSERT sem `retention_until` persiste `occurred_at + 7y`; INSERT com desvio ⇒ erro de CHECK (CA-03) |
| RF-08 | Idempotência estrutural: replay da mesma `(company_id, idempotency_key)` não duplica linha | §3.1 | RF-09 | Segundo INSERT idêntico ⇒ `23505`; `count = 1` (CA-03) |
| RF-09 | Migration única `V20261217001__create_audit_event.sql` em tx única estilo Flyway, **sem** `UPDATE`/backfill; `classpath:db/migration/audit` entra como 8ª location (7 atuais intactas) | §9, §3.4 | RF-07 | Boot sobe e `flyway_schema_history` contém `20261217001`; `audit_event` vazia ao nascer (CA-01/CA-02) |
| RF-10 | `SchemaAlignmentTest` cobre todas as colunas de `AuditEventEntity` × migration antes de qualquer IT/boot | §8 | — (gate de qualidade) | `./mvnw -pl bootstrap -am test -Dtest=SchemaAlignmentTest` verde (CA-01) |

### 8.2 Requisitos não funcionais

| ID | Requisito | Rastreio | Critério executável |
|---|---|---|---|
| NFR-01 | **Sem** trigger `BEFORE TRUNCATE`: o `DatabaseCleaner` (TRUNCATE de superuser) limpa `audit_event` sem quebrar a suíte nem re-rodar migrations | §3.3, §6 | `AuditAppendOnlyIT` parte (d): TRUNCATE limpa e `flyway_schema_history` intacta; suíte segue verde (CA-02) |
| NFR-02 | `acl_audit_*` e `identity_global_block_audit` **intactas**; ITs ACL (`AclAuditTransactionIT`, `EveryoneAuditRollbackIT`, `AclAuditSchemaIT`) seguem verdes sem tocar no modelo ACL | D1, §8 | `./mvnw clean install` verde incluindo os 3 ITs nomeados (CA-05) |
| NFR-03 | Uma linha por operação HTTP (lote = 1 linha com ids em `details`); nenhuma FK de entrada referencia `audit_event` (A3) | §3.1, §6 | `SELECT` em chaves estrangeiras apontando para `audit_event` = 0 |
| NFR-04 | `ddl-auto=none` preservado; DDL estrutural futura não é afetada, mas migration de **dados** nasce bloqueada (`42501`) e exige grant-back deliberado (semáforo A1/A2 do C-11) | §9, §6 | `application.properties` mantém `ddl-auto=none`; revisão da migration não contém `UPDATE/DELETE/TRUNCATE` de dados |

### 8.3 Critérios de aceite executáveis (comandos a partir de `backend/`, JDK 21 + Docker)

| ID | Comando / asserção | Esperado |
|---|---|---|
| CA-01 | `./mvnw -pl bootstrap -am test -Dtest=SchemaAlignmentTest` | BUILD SUCCESS; `AuditEventEntity` alinhada à migration em todas as colunas |
| CA-02 | `./mvnw -pl bootstrap -am verify -Dit.test=AuditAppendOnlyIT` | (a) role restrito: `42501` em UPDATE/DELETE/TRUNCATE inclusive `WHERE false`; (b) owner/superuser: `P0001`; (c) INSERT/SELECT como role da app OK; (d) TRUNCATE do `DatabaseCleaner` limpa sem tocar `flyway_schema_history` |
| CA-03 | Asserções SQL do `AuditAppendOnlyIT` (mesmo IT) | Cada chave proibida em `details` ⇒ CHECK; `retention_until` divergente ⇒ CHECK; action fora da forma ⇒ CHECK; replay idempotente ⇒ `23505` e `count = 1` |
| CA-04 | `./mvnw -pl bootstrap -am verify -Dit.test=AuditRollbackIT` | (a) falha forçada após INSERT na tx ⇒ rollback ⇒ `count(*) = 0`; (b) violação de constraint no meio da tx ⇒ rollback total, escrita de domínio também some |
| CA-05 | `./mvnw clean install` (= `commands.suiteFull`) | Verde integral, incluindo `AclAuditTransactionIT`, `EveryoneAuditRollbackIT`, `AclAuditSchemaIT` — zero toque em `acl_audit_*` |
| CA-06 | `grep -rn audit_event backend/access-control backend/identity --include=*.sql` (revisão) | 0 hits novos: nenhuma migration existente foi editada |

## 9. Test Strategy

- **Unit** (Surefire, `*Test`, sem `@SpringBootTest`/`@WebMvcTest`/H2 — regra da casa): `AuditEventEntityTest` em `audit/impl` (mapeamento coluna-a-coluna por reflexão, sem Spring) + `SchemaAlignmentTest` no `bootstrap` estendido para `AuditEventEntity`.
- **Integração** (Failsafe, `*IT` sob `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/audit/`, estendendo `AbstractIT` com Testcontainers PostgreSQL 16 — rodam dentro de `./mvnw clean install`):

| IT | Prova exigida |
|---|---|
| `AuditAppendOnlyIT` | Duas camadas/dois SQLSTATEs: `SET ROLE` restrito ⇒ `42501`; owner/superuser sem grant-back ⇒ `P0001`; INSERT/SELECT da app funcionam; `DatabaseCleaner` limpa sem quebrar `flyway_schema_history` (ADR §8) |
| `AuditRollbackIT` | Rollback ⇒ `count(*) = 0` (sem órfão); violação no meio da tx ⇒ rollback completo. A metade `503 AuditUnavailable` do §8 do ADR é provada no ADR-002 (porta `AuditRecorder`) |

- **Regressão obrigatória**: `AclAuditTransactionIT`, `EveryoneAuditRollbackIT`, `AclAuditSchemaIT` verdes sem nenhuma edição em `acl_audit_*` (RF-07 do PRD).
- **Sinal de rollback do ciclo** (PRD §2): `AuditAppendOnlyIT` verde por tabela vazia ou grant errado (mutação passa) reprova o ciclo — o IT deve afirmar INSERT prévio de linha-sentinela antes de tentar mutar.

## 10. Traceability (PRD → SPEC-001)

| PRD | SPEC-001 | Observação |
|---|---|---|
| RF-03 (imutabilidade) | RF-04, RF-05, CA-02 | Núcleo deste ADR |
| RF-06 (anti-PII) | RF-06, CA-03 | CHECK idêntico ao da ACL |
| RF-07 (não regredir ACL) | RF-01, RF-09, NFR-02, CA-05/CA-06 | Convivência sem tocar `acl_audit_*` |
| RF-09 (forma do evento) | RF-02, RF-07, RF-08 | Campos/retenção/idempotência; ator/IP enriquecidos no ADR-002 |
| RF-01/RF-02/RF-04/RF-05/RF-08 | — (ADR-002) | Consulta, cobertura, download, `AUDIT_READ`, IP: fora desta SPEC por desenho (§11) |

## 11. Fora de escopo e proibições congeladas

- **ADR-002**: porta `AuditRecorder`, catálogo de ações, cobertura dos 52 endpoints, download 200 em tx curta, exceções nomeadas, guard `DocumentLockScopeTest` (R3), `AUDIT_READ` (28º) e API de consulta paginada.
- **C-11**: purge, anonimização, legal hold — incluindo a emenda em 2 passos de A2 (grant temporário **e** `DISABLE TRIGGER`); `DISABLE` sozinho não libera owner com REVOKE vigente.

Passa a ser proibido (ADR §6): (1) `UPDATE/DELETE/TRUNCATE` em `audit_event` pelo role da aplicação; (2) trigger `BEFORE TRUNCATE` sobre `audit_event`; (3) migration de dados sem grant-back deliberado e temporário (A1/A2); (4) FK de entrada sem `GRANT SELECT` mínimo ao inseridor (A3); (5) alterar `acl_audit_*` por esta onda (D1); (6) chaves proibidas em `details`; (7) backfill fabricando ator/`occurred_at`/IP (D6).

## 12. Riscos e premissas

| ID | Risco/premissa | Mitigação congelada |
|---|---|---|
| PRE-02 | Trigger + REVOKE quebram Flyway/Docker | SPIKE S1–S4 GO em PostgreSQL 16.9 (DDL como `atlas_ecm` em tx única aplica); `AuditAppendOnlyIT` reprova em CI se mutação passar |
| A1 | REVOKE morde o próprio owner (`atlas_ecm` = owner = app) | Comportamento desejado (semáforo); separação owner/app_user é hardening de deploy, **não** gate |
| A2 | Purge do C-11 em 2 passos | Documentado como evolução conhecida; C-10 nunca entrega `DISABLE TRIGGER` isolado |
| A3 | FK de entrada sob REVOKE falha `42501` no `FOR KEY SHARE` | Nasce **sem** FK de entrada; referência futura exige `GRANT SELECT` (NFR-03) |
| PRE-05 | Volume de 7 anos sem particionamento | Gatilho adiado (> ~10M linhas ou purge lento provado no C-11); índices de §3.1 sustentam a consulta |

## 13. Restrições de implementação

- Java 21 + Spring Boot 4.1.1 (BOM em `dependencies/pom.xml`); **sem Lombok**, **sem `@Autowired` em campo** (injeção por construtor), Tomcat only.
- `spring.jpa.hibernate.ddl-auto=none` — Flyway é dono do schema; **nunca** editar migration já aplicada (convenção `V{YYYYMMDD}{NNN}__desc.sql`).
- Migration em transação única estilo Flyway (provada no SPIKE S1 como `atlas_ecm`); `IF NOT EXISTS` em tabela/índices; constraints com nome próprio (`ck_*`/`fk_*`/`uq_*`), nunca o gerado.
- JPQL sempre parametrizada (sem concatenação de string) em qualquer consulta futura sobre a tabela.
- Ordem Maven: `dependencies → commons → audit-api → audit-impl → audit-dbupdate → audit-web → bootstrap` (bootstrap agrega tudo; ver `AGENTS.md`).

## 14. Delta Specs

### Delta: `AGENTS.md`

#### ADDED

> Inserir após o parágrafo de C-09 (document_lock) na seção de estado atual:

```
C-10 (ADR-001) adiciona o modulo `audit` com `api/impl/dbupdate/web` e a tabela
`audit_event` (migration `V20261217001__create_audit_event.sql`, 8a Flyway location
`classpath:db/migration/audit`): trilha global append-only com imutabilidade em duas
camadas (trigger P0001 + REVOKE 42501), retencao de 7 anos por CHECK e details JSONB
anti-PII. `acl_audit_*` congelada e intocada. Cobertura de escrita/download e consulta
`AUDIT_READ` sao do ADR-002 do mesmo ciclo.
```

#### MODIFIED

> **Seção alvo**: parágrafo de migrations (contagem e migration terminal)

```
42 migrations: acrescimo `V20261217001__create_audit_event.sql` (C-10/ADR-001, dominio audit).
A migration terminal em `application.properties`/smoke passa a `v20261217001`.
```

### Delta: `backend/bootstrap/src/main/resources/application.properties`

#### MODIFIED

> **Seção alvo**: linha 3 — `spring.flyway.locations` (7 → 8 locations, **1 linha**, nenhuma outra muda)

```properties
spring.flyway.locations=classpath:db/migration/company,classpath:db/migration/identity,classpath:db/migration/organization,classpath:db/migration/metadata,classpath:db/migration/document,classpath:db/migration/access-control,classpath:db/migration/platform,classpath:db/migration/audit
```

### Delta: `.agents/rules/security-standard.md` (item D-16)

#### MODIFIED

> **Seção alvo**: linha D-16 (`:617`). Neste ADR o delta é **parcial e honesto**: a tabela/modelo nasce aqui; a resolução completa de D-16 (cobertura + download persistidos) é declarada na SPEC do ADR-002. Não marcar D-16 como resolvida neste ciclo isolado.

```
| **D-16** | auditoria de operacao de documento (C-10 em implantacao) | modelo `audit_event` criado (ADR-001: trigger+REVOKE, retencao 7y); cobertura/download pendente do ADR-002 | `V20261217001` (audit) | parcial | concluir com ADR-002 (AuditCoverageSweepIT/AuditDownloadIT) |
```

### Sem delta (explícito)

- `acl_audit_*` (tabelas, CHECKs, ações, entidade e `AclAuditServiceImpl`): **zero toque** — delta proibido por D1. `identity_global_block_audit` idem.
- Nenhum outro documento vivo muda neste ADR.

### Resumo do impacto

| Documento | ADDED | MODIFIED | REMOVED |
|---|---|---|---|
| `AGENTS.md` | 1 parágrafo (módulo audit/C-10) | contagem de migrations 41 → 42 + terminal | 0 |
| `application.properties` | 0 | 1 linha (8ª location Flyway) | 0 |
| `.agents/rules/security-standard.md` | 0 | D-16 parcial (resolução completa no ADR-002) | 0 |

## 15. Spec-gate (autoavaliação contra `asserts/spec-gate.md`)

- [x] **ADRs**: §1 registra a decisão e a origem (ADR-001 D1/D3/D5/D6/D7, §3/§6/§8/§9)
- [x] **DDD Modular**: §2 (bounded context `audit`, `api/impl/dbupdate/web`, aciclicidade via `audit/api`)
- [x] **Segurança/IAM**: §3 (role da aplicação, matriz de privilégios; `@HasPermission` da consulta no ADR-002 §3.6)
- [x] **ERD**: §5.1 (inclui `company_id`)
- [x] **Event Registry**: N/A — sem barramento nesta decisão (§6, motivo escrito)
- [x] **Migrations**: RF-09/§13 — `V20261217001__create_audit_event.sql` planejada em formato `V{YYYYMMDD}{NNN}`
- [x] **Invariantes de Entidade**: §7.1
- [x] **Invariantes de Workflow**: §7.2
- [x] **Test Strategy**: §9 (unit + IT em `bootstrap/it/audit` + regressão ACL)
- [x] **Single File**: este documento
- [x] **Domínio claro**: `audit` (trilha append-only global)

Score esperado do portão: 11/11 aplicáveis (Event Registry = N/A com motivo declarado, fora do denominador) = **100%**.
