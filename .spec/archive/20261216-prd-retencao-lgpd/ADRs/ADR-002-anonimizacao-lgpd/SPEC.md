# SPEC — ADR-002: LGPD — tombstone de app_user, trilha intacta e client_ip guardado (C-11)

> **Unidade**: ADR (sdd-compiler v2, modo `spec-from-adr`). Sem `PLAN.md` — o ADR já é o plano.
> **Fonte**: `.spec/prd/prd-retencao-lgpd/ADRs/ADR-002-anonimizacao-lgpd/ADR.md` (status accepted, 2026-12-15; emendas R1–R6 incorporadas)
> **Depende de**: ADR-001 (funções guardadas `purge_audit_event_batch`/`erase_audit_client_ip_batch`, janela auditada, `retention_purge_run` com atores) — esta SPEC **consome** aquele contrato congelado (§3.2/§3.5/§9 dele) e **nunca** o re-decide. Contratos nomeados consumidos (fix do SPEC do ADR-001, decisões do lead **D-A/D-B**): porta **`RetentionRunPort`** (`audit/api/service`, ciclo de vida do run) + **`RetentionBatchExecutor.eraseAuditIpWindow`** (janela `REQUIRES_NEW` + advisory lock) + schema estendido de `counts` (§6.3). Onde o consumidor precisa de campo da view/resposta, esta SPEC declara **needed-from-ADR001** observável (§6.3) em vez de inventar assinatura.
> **Insumos**: `PRD.md` aprovado (RF-05, RF-07, RF-08; Q-02 §9/§16), `RESEARCH.md` §5, `SPIKE.md` §0/§2 (B1 tripé, B2 sem lock, B3 SELECT/UPDATE separados); cross-review do lead (decisões congeladas **D-A..D-K** — esta revisão reescreve §§5.2, 6.2, 6.3, 6.4, 7.3, RF-01/RF-09, §9, §12 em torno delas)
> **Regras da casa**: Java 21 / Spring Boot 4.1.1, sem Lombok, sem `@Autowired` em campo, `@HasPermission` em endpoints, `@Valid` DTOs, JPQL parametrizada, unit + IT por mudança de controller/service, `ddl-auto=none`.

## 1. Architecture Decision Records (ADRs)

| ADR | Decisão (congelada) | Origem no ADR-002 |
|---|---|---|
| ADR-002 D1 (Q-02) | **Tombstone in-place de `app_user`** (§3.1): email `erased+<uuid>@removed.invalid`, username NULL, name literal exato `[titular removido]`, password_hash NULL, status `ERASED` via migration própria + enum + guardas anti-ressurreição; nunca DELETE (CASCADE), nunca mapa email↔tombstone | §2 D1, §3.1 |
| ADR-002 D2 (Q-02) | **Trilha intacta**: `audit_event`/`acl_audit_*` **não** mutadas (exceto `client_ip` §3.3); UUIDs de ator viram pseudônimos órfãos; NULL retroativo proibido | §2 D2, §3.2 |
| ADR-002 D3 (Q-02) | `client_ip` zerável **só** pela **segunda** função guardada `erase_audit_client_ip_batch` (entregue pela migration `audit` do ADR-001) dentro da **janela** (B1/B3), predicado duplo `actor_user_id = titular OR actor_company_user_id ∈ memberships` | §2 D3, §3.3 |
| ADR-002 D4 (ADENDO-03) | **Erasure de conteúdo só no purge físico** do ADR-001 (§3.4): soft-delete ≠ erasure; documento autoral do titular **não** apaga | §2 D4, §3.4 |
| ADR-002 D5 (F9) | **Nunca DELETE de `app_user`**: `company_user.user_id ON DELETE CASCADE` apagaria memberships e a âncora referencial | §2 D5, §3.1 |
| ADR-002 D6 (RF-08) | **Confirmação dupla também no erasure manual** (§3.5): 2 admins distintos + hash das contagens, run em `retention_purge_run` (ADR-001); recusa de run **existente** ⇒ `REJECTED` (same-admin ⇒ 403 `SAME_ADMIN`; hash divergente ⇒ 422 `HASH_MISMATCH`) | §2 D6, §3.5 |
| ADR-002 D7 (Q-02) / R2 | **Autoridade `PLATFORM_ADMIN`-only**: código novo **`USER_ERASE`** (30º; `adminOnly` = {PLATFORM_ADMIN}); `app_user` é global — tenant-admin recebe **403** por código, **nunca 404** por tenant | §2 D7, §3.5 (§abaixo) |
| ADR-002 D8 (Q-02) / §9 | Migration própria **`V20261218002`** no domínio `identity` (namespace Flyway **global**; ADR-001 mantém `V20261218001` no `audit`): CHECK de status nomeado `ck_app_user_status` com `'ERASED'` (descoberta do CHECK inline por **nome primeiro** — D-K); enum `UserStatus.ERASED`; nenhum UPDATE de dado | §3.1, §9 |

Alternativas rejeitadas (ADR §5): mutar/apagar ator na trilha, NULL retroativo nos UUIDs de ator, reusar `BLOCKED_GLOBAL` sem migration, DELETE físico de `app_user`, erasure por soft-delete de documento, apagar documento autoral do titular.

## 2. Domain Context, Tenant Strategy & Provisioning

- **Bounded Contexts tocados**: `identity` (dono do tombstone + guardas + endpoint + **ciclo de vida do run de erasure via porta consumida**), `audit` (portas de leitura/contagem/IP **dentro** da janela do ADR-001 + porta `RetentionRunPort` do ciclo de vida — contratos em `audit/api`, impl em `audit/impl`), `security` (código `USER_ERASE` no `PermissionCatalog`). Nenhum contexto ganha regra de negócio nova além do congelado no ADR.
- **System Type**: monólito modular; a porta do tombstone vive em `identity/api`, a impl em `identity/impl`; as portas de contagem/IP e de run vivem em `audit/api`, as impls em `audit/impl`; o endpoint vive em `identity/web/internal` (mesmo prefixo de `UserController`/`CompanyUserController`).
- **Tenant Strategy**: `app_user` é **global** (sem `company_id`; memberships de vários tenants apontam para a mesma linha). Erasure é operação **global** de `PLATFORM_ADMIN`, **sem** corte por tenant: a regra "outro tenant ⇒ 404" do ADR-001 **não** se aplica (ADR §3.5). Tenant-admin ⇒ **403**. Runs de erasure são discriminados **dentro** de `retention_purge_run` por `counts.run_kind = "ERASURE"` + `counts.subject_user_id`, com **`company_id = NULL`** (global — D-A, §6.3). Não há `company_id` implícito nem filtro de cliente a ignorar neste fluxo.
- **Tenant Provisioning**: inalterado. Pós-erasure, `publishTenantAdminAssignedIfNeeded` **nunca** dispara para o erased (guardas §7.3 bloqueiam os caminhos que o chamam: `accept`, `createDirect`, `createDirectMember`).
- **Cross-module (verificado, congela LG-003/LG-004)**: `identity/impl` **já** depende de `atlas-ecm-audit-api` (`backend/identity/impl/pom.xml:59`, usado por `CompanyUserServiceImpl.recordAudit`) — `identity → audit/api` é direção **permitida e acyclic**: `audit/api` depende só de `commons/api` + Spring (sem `identity/*`). `audit/impl` depende só de `atlas-ecm-audit-api` + `commons/impl` — **nunca** de `identity/impl` nem escreve `app_user` (porta de arquitetura §10/ADR-001 §3.6). O ciclo de vida do run (`RetentionRunPort`, D-B) é consumido de `identity/impl` — **nunca** implementado lá: quem cria/completa/falha/rejeita a linha é o impl do ADR-001 em `audit/impl`.
- **Sem recorder no fluxo de erasure (D-G)**: erasure é global (run com `company_id = NULL`); `AuditEventDraft.companyId` exige empresa **real** — não há fonte honesta de `companyId` para requests/executes/rejeições de erasure multi-tenant. **Congelado**: o fluxo de erasure **não** emite `audit_event` e **não** adiciona literais `USER_ERASURE_*` a `AuditAction` (o enum ganha só os 5 literais do ADR-001). A linha do run (`counts` + `requestedBy`/`approvedBy` + `confirmed_snapshot`/`rejection_reason`/`failed_step`) **é** a trilha da operação (RF-09 reescrito; racional em §12 R-08).

## 3. Identity & Access Management (IAM)

- **Identity Provider**: inalterado (JWT RS256 local). Esta SPEC **não** muda emissão/validação de token; muda só quem **pode** autenticar (status `ERASED` é terminal em login).
- **RBAC Matrix**:

| Papel | Recurso | Permissão | Escopo |
|---|---|---|---|
| `PLATFORM_ADMIN` (solicitante, #1) | `POST /internal/users/{userId}/erasure-requests` (erasure-request: cria run dry) | `@HasPermission("USER_ERASE")` obrigatório | usuário **global** (qualquer `userId`) |
| `PLATFORM_ADMIN` distinto (confirmador, #2) | `POST /internal/users/{userId}/erasure-requests/{runId}/confirm` | `@HasPermission("USER_ERASE")` | usuário **global**; ator ≠ solicitante (≠ ⇒ **403** `SAME_ADMIN`) |
| `COMPANY_ADMIN` / tenant-admin | os dois endpoints acima | **sem** o código ⇒ **403** (nunca 404) | — |
| Qualquer ator não-`PLATFORM_ADMIN` | os dois endpoints | sem `USER_ERASE` ⇒ **403** | — |
| Titular erased | login (ambos os caminhos) | — | falha genérica anti-oráculo (§7.3) |

- **Token/session**: tokens já emitidos para o titular **não** são revogados por esta onda (nenhum revocation list existe no produto); o bloqueio é na **porta de autenticação** (novos logins) — declarado, não escondido (§11).
- **Anti-oráculo**: `userId` inexistente ⇒ **404** genérico (mesmo corpo do `USER_NOT_FOUND` da casa); tenant-admin **não** recebe 404 por tenant — recebe 403 por código de permissão **antes** de qualquer lookup de tenant (o `@HasPermission` decide primeiro).

## 4. Security, Key Management (KMS) & Disaster Recovery

- **Key Management**: **N/A** — nenhum segredo/chave nova. O `confirmation_hash` é SHA-256 hex de forma canônica (§6.3), não credencial.
- **Anti-PII (imutável, força tripla)**: (i) `details`/`subject_metadata` anti-PII por CHECK (C-10 — email/name/path/password/secret/token/payload proibidos); (ii) **nunca** persiste mapa email-original↔tombstone (tabela, log ou `details` — ADR §3.1); (iii) **nunca** loga o email original nem o nome original na operação (precedente `accept`: só `userId`). O log da operação carrega **só** `userId` + contagens + `runId`.
- **Irreversibilidade**: `erased+<uuid-da-linha>@removed.invalid` usa o **próprio UUID da linha** (já público na trilha como pseudônimo) — não vaza nada além do que os eventos já expõem. Reverter exige conhecer o original, que a operação apaga. Preserva `UNIQUE(lower(email))` sobre a **linha tombstonada**; o endereço **original** volta a ficar livre para uma **nova identidade** (novo UUID, sem vínculo com o tombstone — política D-H, §7.3; tensão com o wording do ADR §3.1 registrada em §12 R-07, sem editar o ADR).
- **Backup/DR**: herdados da infraestrutura; tombstone é UPDATE online (sem backfill); `app_user` tombstonado **não** é "restaurável" por nenhum caminho de runtime (nenhum endpoint grava email real sobre `ERASED` — guardas §7.3).

## 5. Data Model & Concurrency

### 5.1 ERD

```mermaid
erDiagram
    app_user ||--o{ company_user : "user_id FK ON DELETE CASCADE (intocado)"
    app_user {
        uuid id PK "inalterado"
        varchar email "NOT NULL, UNIQUE(lower)"
        varchar username "NULL apos tombstone (parcial unique admite)"
        varchar name "NOT NULL = [titular removido]"
        varchar password_hash "NULL apos tombstone"
        varchar status "ACTIVE|INVITED|BLOCKED_GLOBAL|ERASED"
    }
    company_user {
        uuid id PK "membership (intocada)"
        uuid user_id FK "-> app_user(id)"
        varchar status "PENDING_INVITE|ACTIVE|..."
    }
    audit_event {
        uuid actor_user_id "pseudonimo orfao (intocado)"
        uuid actor_company_user_id "pseudonimo orfao (intocado)"
        inet client_ip "NULL so via janela (ADR-001)"
    }
    retention_purge_run {
        uuid run_id PK "do ADR-001 (consome via RetentionRunPort, nao re-decide)"
        varchar status "RUNNING|COMPLETED|FAILED|REJECTED"
        uuid company_id "NULL p/ erasure (global, D-A)"
        uuid requested_by
        uuid approved_by
        varchar failed_step "CLIENT_IP em falha parcial (D-A)"
        char confirmation_hash
        jsonb counts "discriminado por run_kind=ERASURE + subject_user_id"
    }
```

- `app_user` (`identity`): `id` UUID PK (inalterado — âncora referencial + chave dos pseudônimos); `email` VARCHAR(255) NOT NULL + `UNIQUE(lower(email))`; `username` VARCHAR(64) nullable + partial unique `WHERE username IS NOT NULL`; `name` VARCHAR(255) NOT NULL; `password_hash` VARCHAR(255) nullable; `status` VARCHAR(32) NOT NULL + CHECK nomeado `ck_app_user_status` (esta SPEC §6.1). Entidade JPA `UserEntity` (`@Table(app_user)`, `@Enumerated(STRING)` em `globalStatus`, length 32 — `ERASED` cabe).
- `company_user` (**intocado**): memberships seguem referenciadas; bloqueio vem do `status = ERASED` na porta de autenticação, nunca de apagar/inativar membership (ADR §3.1).
- `audit_event` (ADR-001/C-10, **consumido**): `actor_user_id`/`actor_company_user_id` UUIDs nus sem FK (inalterados); único dado pessoal na linha = `client_ip INET` (zerável só na janela).
- `retention_purge_run` (**do ADR-001**, consumido via `RetentionRunPort` — schema/CHECK/atores dele, estendido em `counts` por D-A §6.3): esta SPEC só **grava** linhas via a porta (§6.4) e **nunca** redefine schema.

### 5.2 Concurrency & Consistency

| Caminho | Estratégia | Motivo |
|---|---|---|
| Tombstone (execução confirmada) | Tx **própria e separada** no componente `UserTombstoneWriter` (`@Transactional(REQUIRED)`, chamado pelo orquestrador **sem** tx ambiente — §6.2/D-F); linha já `ERASED` ⇒ **skip** total (nenhum UPDATE — branch de retomada, D-D) | Idempotência + retomada; commit do tombstone **antes** da janela; nunca toca membership |
| `client_ip` (janela) | **Duas txs separadas**: (1) tx do tombstone **commita**; (2) janela do ADR-001 via `RetentionBatchExecutor.eraseAuditIpWindow` em **REQUIRES_NEW** com advisory lock compartilhado `hashtext('atlas.retention.purge')` (SELECT materializa ids → UPDATE em statement separado, B3; tripé B1) | Falha no IP **não** desfaz o tombstone commitado; reexecução retoma **só** o IP (§6.4/§8.3) |
| Ciclo de vida do run | `RetentionRunPort` (ADR-001) em **tx própria commitada** por transição: `createRun` grava `RUNNING` (dry) **antes** de qualquer execução; `completeRun`/`failRun`/`rejectRun` fecham (D-B) — nunca na tx da janela nem na do tombstone | A linha do run sobrevive a falha de tombstone/IP; progresso `client_ip_erased` persiste na falha (§6.3/D-D) |
| Contagens (erasure-request) | Leitura consistente via porta `audit/api` (snapshot DISTINCT no instante do request; hash congela o snapshot em `counts.ip_rows`); o confirmador confirma **o hash**, nunca um clone editável; drift detectado na confirmação (§6.4) | Aritmética de progresso D-D separa drift de retomada legítima |
| Concorrência de execução | Um run `RUNNING` por titular por vez para **confirm** (segunda confirmação concorrente do mesmo `runId` ⇒ **409**); requests dry concorrentes do mesmo titular são permitidos (runIds distintos — confirmar um **não** invalida o outro; o segundo confirmará com drift ⇒ 422, §6.4) | Evita duplo tombstone/IP concorrente sem bloquear o preview |

## 6. Migration & Contracts (congelado)

### 6.1 Migration `V20261218002` (domínio `identity`)

- **Arquivo** (ADR §9): `backend/identity/dbupdate/src/main/resources/db/migration/identity/V20261218002__app_user_erased_status.sql` — `V` + `20261218` + `002`. Namespace Flyway é **global** (um único `flyway_schema_history` sobre as 8 locations): `V20261218001` já está ocupado pela migration `audit` do ADR-001; `002` é o próximo livre — nunca reutilizar `001`.
- **Estado atual verificado**: `V20260903002:14` define `CHECK (status IN ('ACTIVE','INVITED','BLOCKED_GLOBAL'))` **inline sem nome** (PostgreSQL nomeia `app_user_status_check`); convergente do `identity` hoje = `V20261012001` (sem colisão com `20261218002`); location `classpath:db/migration/identity` já vigente (`application.properties:3`) — nenhuma location nova.
- **Conteúdo congelado** (bloco `DO` guardado, idempotente, **sem UPDATE de dado** — nenhum usuário nasce erased; descoberta do CHECK **por nome primeiro** com fallback textual — D-K):

```sql
DO $$
DECLARE v_constr text;
BEGIN
  -- idempotencia: se ck_app_user_status ja existe, nao faz nada
  IF NOT EXISTS (SELECT 1 FROM pg_constraint
                  WHERE conname = 'ck_app_user_status'
                    AND conrelid = 'app_user'::regclass) THEN
    -- D-K: 1) nome primeiro (o inline de V20260903002 chama-se app_user_status_check)
    SELECT conname INTO v_constr FROM pg_constraint
     WHERE conrelid = 'app_user'::regclass AND contype = 'c'
       AND conname = 'app_user_status_check';
    -- D-K: 2) fallback pela definicao textual
    IF v_constr IS NULL THEN
      SELECT conname INTO v_constr FROM pg_constraint
       WHERE conrelid = 'app_user'::regclass AND contype = 'c'
         AND pg_get_constraintdef(oid) LIKE '%status IN%';
    END IF;
    IF v_constr IS NOT NULL THEN
      EXECUTE 'ALTER TABLE app_user DROP CONSTRAINT ' || quote_ident(v_constr);
    END IF;
    ALTER TABLE app_user ADD CONSTRAINT ck_app_user_status
      CHECK (status IN ('ACTIVE','INVITED','BLOCKED_GLOBAL','ERASED'));
  END IF;
END $$;
```

- **Regras**: `ddl-auto=none` preservado; constraint com nome próprio; **nenhuma** conversão de `BLOCKED_GLOBAL` existente; **nenhuma** coluna nova (tombstone reusa email/username/name/password_hash/status existentes).
- **Enum Java acompanha na mesma entrega** (não é migration, mas entrega junto): `UserStatus.ERASED` em `identity/api/.../domain/UserStatus.java` — sem ele, ler a linha tombstonada via `@Enumerated(STRING)` explode em runtime. A **prova do CHECK é `LgpdErasureIT` (b)** (D-I): o IT afirma a presença de `'ERASED'` na definição do constraint (assert textual sobre `pg_get_constraintdef`) e lê a linha via JPA/`UserStatus.ERASED`. **`SchemaAlignmentTest` NÃO é prova do CHECK** (não cobre enum nem definição de constraint) — ele permanece apenas como regressão geral da suíte (§9), nunca como evidência de RF-01.

### 6.2 Porta do tombstone — `identity/api` (dono: este ADR)

- **`UserErasureService`** em `identity/api/.../service/UserErasureService.java` (interface pura, sem JPA/Spring), impl **`UserErasureServiceImpl`** em `identity/impl/.../service/` (precedente `UserServiceImpl`/`CompanyUserServiceImpl`).
- **Separação transacional congelada (D-F)**: o orquestrador `UserErasureServiceImpl` é **não-transacional** (nenhum `@Transactional` na classe/métodos — ele nunca abre tx). A única escrita de tombstone vive no componente separado **`UserTombstoneWriter`** (`identity/impl`, `@Transactional(REQUIRED)` no método), chamado pelo orquestrador **sem tx ambiente**: a tx do tombstone abre, grava e **commita** antes de o orquestrador tocar a janela. Sem essa separação, uma falha no IP dentro da mesma tx desfaria o tombstone — proibido (§5.2).

```java
public interface UserErasureService {

    /**
     * Creates the dry RUNNING erasure run (counts+hash frozen in the run row via
     * RetentionRunPort) and returns the preview. Writes ONLY the dry run row;
     * never app_user/client_ip. (The old "preview never writes" contract is DELETED.)
     */
    ErasurePreview requestErasure(UUID userId, UUID requestedBy);

    /**
     * Confirms (2nd admin) and executes a previously requested erasure run.
     * The subject userId is loaded from the run row (findRun counts.subject_user_id).
     * Idempotent tombstone (already ERASED => skip); IP window resumes by the
     * progress arithmetic of §6.4 (D-D).
     */
    ErasureResult execute(UUID runId, UUID confirmedBy);
}

public record ErasurePreview(UUID userId, UUID runId, long auditEventsByActor,
                             long auditEventsByMembership, long clientIpRowsToNull,
                             long membershipsCount, String confirmationHash, boolean alreadyErased) {}

public record ErasureResult(UUID userId, UUID runId, long clientIpRowsNulled,
                            boolean alreadyErased, String status) {} // status: COMPLETED|FAILED
```

- **Contagens do request** (leitura + run dry; **nunca** escreve `app_user`, nunca zera IP): eventos com `actor_user_id = userId` (`auditEventsByActor`), eventos com `actor_company_user_id ∈ memberships(userId)` (`auditEventsByMembership` — ids de `company_user` lidos de `identity` via `CompanyUserRepository.findByUserId`), linhas `client_ip` não-NULL a zerar pelo predicado duplo **DISTINCT** (`clientIpRowsToNull` = `counts.ip_rows`, §6.3), total de memberships (`membershipsCount`). Titular **já `ERASED`** ⇒ `alreadyErased = true` e contagens lidas normalmente (request registrado; tombstone será skip no confirm).
- **Execute**: carrega o run (`RetentionRunPort.findRun`), valida (§6.4), tombstona via `UserTombstoneWriter` (tx própria commitada; já-`ERASED` ⇒ skip), depois consome a janela do ADR-001 para o IP via §6.3. **Ordem congelada**: (i) tombstone commitado primeiro; (ii) janela/IP depois. Falha em (ii) ⇒ run `FAILED` com `failed_step = CLIENT_IP` e progresso persistido; reexecução do confirm retoma **só (ii)** (§8.3). Retorno carrega `clientIpRowsNulled` real desta execução (não o preview) + `status`.
- **Nunca loga** email/nome original; log = `userId` + contagens + `runId` apenas.

### 6.3 Portas do lado `audit` — run (D-A/D-B), contagem + IP na janela (D-C)

**Ciclo de vida do run — `RetentionRunPort`** (`audit/api/.../service/RetentionRunPort.java`, criado pelo fix do SPEC do ADR-001; este ADR só **consome** por este nome/assinaturas):

```java
public interface RetentionRunPort {
    /** Own committed tx; inserts row RUNNING (dryRun as given). Returns the runId. */
    UUID createRun(RunKind kind, UUID companyId, boolean dryRun, UUID requestedBy,
                   String confirmationHash, Map<String, Object> counts);

    /** Terminal success: COMPLETED + approvedBy + final counts (dry flip per needed-list). */
    void completeRun(UUID runId, UUID approvedBy, Map<String, Object> counts);

    /** Terminal failure: FAILED + approvedBy + failedStep (e.g. "CLIENT_IP") + progress counts. */
    void failRun(UUID runId, UUID approvedBy, String failedStep, String reason, Map<String, Object> counts);

    /** Terminal refusal of an EXISTING run: REJECTED + counts.rejection_reason. */
    void rejectRun(UUID runId, String reason);

    /** Loads the run row for confirm-time validation (subject, actors, counts, hash). */
    Optional<RetentionRunView> findRun(UUID runId);
}
```

**Discriminante e schema de `counts` para runs de erasure (D-A, congelado aqui; o SPEC-001 estende o schema dele para casar)**: `company_id = NULL` + `counts.run_kind = "ERASURE"` + `counts.subject_user_id` identificam o run. Chaves de `counts` em runs `ERASURE` — **conjunto fechado**:

| Chave | Tipo | Semântica |
|---|---|---|
| `run_kind` | `"ERASURE"` (constante) | Discriminante dentro de `retention_purge_run` |
| `subject_user_id` | UUID | Titular — recuperado no confirm via `findRun` (execute não recebe `userId`) |
| `by_actor_user_id` | number | Contagem preview com `actor_user_id = titular` (informacional; pode sobrepor memberships) |
| `by_actor_company_user_id` | number | Contagem preview com `actor_company_user_id ∈ memberships` (informacional; pode sobrepor) |
| `ip_rows` | number | **DISTINCT** de eventos com `client_ip NOT NULL` casando o predicado duplo **no instante do request** (`ip_rows_at_preview` — nunca reescrito depois; é a âncora da aritmética D-D) |
| `memberships` | number | Total de memberships do titular no request |
| `client_ip_erased` | number | Progresso acumulado já zerado (`0` no request; somado a cada execução; persistido em `failRun`/`completeRun`) |
| `confirmed_snapshot` | boolean | `false` no request (dry); `true` após o confirm validar o hash (gravado nas transições terminais) |
| `rejection_reason` | string (opcional) | Só em run `REJECTED`: `SAME_ADMIN` ou `HASH_MISMATCH` |

Exemplo no request: `{"run_kind":"ERASURE","subject_user_id":"<uuid>","by_actor_user_id":12,"by_actor_company_user_id":3,"ip_rows":10,"memberships":2,"client_ip_erased":0,"confirmed_snapshot":false}`.

**Contrato observável — reconciliado com o SPEC do ADR-001 (2026-12-15)**: assinaturas literais acima são as do `RetentionRunPort` do ADR-001 (`RunKind` enum, `counts` como `Map<String,Object>`). (1) `RetentionRunView` expõe `runId, runKind, companyId` (nullable)`, status, dryRun, requestedBy, approvedBy` (nullable)`, counts, confirmationHash, startedAt, finishedAt`; `failedStep` vive em `counts.failed_step`. (2) `failRun(approvedBy, …, counts)` persiste o progresso — após `failRun(CLIENT_IP)`, `findRun(runId).counts.client_ip_erased` reflete o acumulado recebido e `counts.ip_rows` permanece o do preview. (3) As transições terminais (`completeRun`/`failRun`) **carimbam `approvedBy` do parâmetro** e fazem o **flip** `dry_run=false`; `confirmed_snapshot=true` é gravado **pelo chamador** nos counts passados (identity), não pela porta. (4) `rejectRun` preserva os counts existentes e adiciona `counts.rejection_reason`, sem flip.

**Contagem/IP — `AuditErasurePort`** (`audit/api/.../service/AuditErasurePort.java`), impl em `audit/impl` (`AuditErasurePortImpl`). **Não** estende `AuditEventQueryService` (leitura tenant-scoped de consulta): contagem/IP de erasure são **globais por titular** e a escrita de IP só existe dentro da janela — misturar na porta de consulta vazaria escrita para a leitura. Interface congelada (sem parâmetros de run — o ciclo de vida é do `RetentionRunPort` no serviço de `identity`, D-C):

```java
public interface AuditErasurePort {

    /** Read-only counts for the data subject (erasure-request). Zero writes. */
    ErasureCounts countForTitular(UUID actorUserId, List<UUID> actorCompanyUserIds);

    /**
     * Zeroes client_ip for the titular INSIDE the ADR-001 window via
     * RetentionBatchExecutor.eraseAuditIpWindow (REQUIRES_NEW + advisory lock
     * hashtext('atlas.retention.purge')), calling erase_audit_client_ip_batch
     * (B1 tripod, B3 separate statements). batchLimit is internal to the port impl.
     * Returns rows actually nulled in THIS execution; on partial window failure
     * throws AuditErasureException carrying erasedSoFar (rows nulled this execution).
     */
    long eraseClientIp(UUID actorUserId, List<UUID> actorCompanyUserIds);
}

public record ErasureCounts(long byActorUserId, long byActorCompanyUserId, long clientIpRows) {}
```

- **Predicado duplo (R3, congelado)**: `actor_user_id = :actorUserId OR actor_company_user_id IN (:memberships)` — só `actor_user_id` deixaria escapar eventos com ator global NULL e membership erased. O impl delega a janela a `RetentionBatchExecutor.eraseAuditIpWindow` (ADR-001) e chama `erase_audit_client_ip_batch` (segunda função do ADR-001 §3.2) com os ids **materializados em statement separado** (B3: SELECT ids → UPDATE `SET client_ip = NULL WHERE event_id = ANY(...)`), dentro da janela (tripé B1: executor=owner, dono=DBA sem REVOKE, chamador=role do job; `search_path` fixo).
- **Lista de memberships vazia (D-C)**: a porta Java **short-circuita** para a chamada de array vazio e o predicado reduz a `actor_user_id = :actorUserId` — em SQL, `actor_company_user_id = ANY('{}')` é **false-safe** (nenhuma linha casa pelo ramo membership). Ambos os mundos são **testados** (unit da porta + IT (d) sem memberships, §9).
- **Semântica das contagens (D-C)**: `by_actor_user_id` e `by_actor_company_user_id` são **informacionais** e **podem sobrepor** (um evento com ambos os atores casa nos dois). `ip_rows` é **DISTINCT**: `COUNT(DISTINCT event_id WHERE client_ip IS NOT NULL AND (actor_user_id = :u OR actor_company_user_id IN :memberships))`. O hash usa `ip_rows` DISTINCT (nunca a soma das contagens informacionais).
- **Quem computa o hash**: o serviço de erasure (`identity`) pede as contagens à porta e computa o hash — a forma canônica é **congelada aqui** (inalterada):

```
confirmationHash = SHA-256 hex( utf8(
  "v1|user=" + userId + "|byActor=" + byActor
      + "|byMembership=" + byMembership + "|ip=" + ipRows
      + "|memberships=" + membershipsCount ) )
```

  (lowercase hex, 64 chars — casa com `CHAR(64)` de `retention_purge_run.confirmation_hash`.) O hash cobre `ip_rows_at_preview` (`counts.ip_rows`) e **exclui** o progresso `client_ip_erased` (D-D) — por isso a mesma string valida tanto o confirm inicial quanto a retomada.
- **Quem grava o run**: **só** o `RetentionRunPort` (impl do ADR-001), sempre em tx própria commitada — nunca na tx do tombstone nem na da janela. **Nunca** `audit/impl` escreve `app_user`; **nunca** `identity/impl` chama a função SQL direto (só via portas `audit/api`).

### 6.4 Fluxo de confirmação dupla (espelha ADR-001 §3.5) e REST

Endpoints em **`identity/web/internal`** (controller novo `UserErasureController`, `@RequestMapping("/internal/users")` — mesmo prefixo de `UserController`, onde vivem `UserController`/`CompanyUserController`). Sem literais `AuditAction` em nenhum ponto (D-G): a trilha é a linha do run.

| # | Endpoint | Permissão | Comportamento congelado |
|---|---|---|---|
| 1 | `POST /internal/users/{userId}/erasure-requests` | `USER_ERASE` | **Erasure-request** (#1): valida `userId` existe (⇒ 404 genérico); lê memberships + contagens (`AuditErasurePort.countForTitular`); cria o run dry `RUNNING` via `RetentionRunPort.createRun("ERASURE", companyId=null, dryRun=true, requestedBy=#1, counts, hash)` (tx própria commitada — §6.3); responde **200** `ErasurePreviewDTO{userId, runId, auditEventsByActor, auditEventsByMembership, clientIpRowsToNull, membershipsCount, confirmationHash, alreadyErased}`. **Zero** escrita em `app_user`/`client_ip`; **zero** `audit_event`. Sem `USER_ERASE` ⇒ **403** (antes do lookup). Não há body (sem request DTO). |
| 2 | `POST /internal/users/{userId}/erasure-requests/{runId}/confirm` `{confirmationHash}` | `USER_ERASE` | **Confirm** (#2 ≠ #1): valida na ordem de §6.4.1; executa tombstone (tx própria) + janela/IP; fecha via `completeRun` (sucesso) ou `failRun(CLIENT_IP, …)` (parcial). Responde **200** `ErasureResultDTO{userId, runId, clientIpRowsNulled, alreadyErased, status}`; parcial ⇒ **502** genérico (§6.4.1 passo 6). |

#### 6.4.1 Passos do confirm (ordem congelada)

1. `findRun(runId)` vazio ⇒ **404** genérico, **sem** linha `REJECTED` (não há run para rejeitar — `rejectRun` só aceita run existente).
2. `counts.subject_user_id != {userId}` do path ⇒ **404** genérico (nunca confirma run alheio).
3. Confirmador == `requestedBy` ⇒ `rejectRun(runId, "SAME_ADMIN")` + **403** `SAME_ADMIN` (corpo genérico, alinhado ao SPEC-001).
4. **Revalidação do hash (D-D)**: recomputa as contagens atuais e aceita **se e somente se**: `memberships` atual == `counts.memberships` **e** `byActor`/`byMembership` atuais == preview **e** `ip_rows_remaining <= counts.ip_rows` **e** `(counts.ip_rows − ip_rows_remaining) == counts.client_ip_erased` **e** o hash canônico recomputado sobre `(user, byActor, byMembership, counts.ip_rows, memberships)` == hash gravado. (Run fresco: `client_ip_erased = 0` ⇒ `remaining == preview` — qualquer drift ⇒ recusa. Retomada pós-`FAILED/CLIENT_IP`: o progresso registrado legitima a queda.) Falha ⇒ `rejectRun(runId, "HASH_MISMATCH")` + **422** `HASH_MISMATCH` (corpo genérico — nunca ecoa contagens novas nem o hash esperado).
5. Tombstone via `UserTombstoneWriter` — tx própria **commita**; titular já `ERASED` ⇒ **skip** (branch de retomada: nenhum UPDATE, §8.3).
6. Janela/IP via `AuditErasurePort.eraseClientIp` (retorna nulled **desta** execução; exceção carrega `erasedSoFar`): sucesso ⇒ `completeRun(runId, counts finais com client_ip_erased acumulado + confirmed_snapshot=true)` + **200**; falha parcial ⇒ `failRun(runId, "CLIENT_IP", counts com client_ip_erased = anterior + erasedSoFar + confirmed_snapshot=true)` + **502** `ERASURE_IP_PARTIAL` genérico `{error, runId}`. A retomada é **re-confirm** do mesmo `runId`+hash (passo 4 legitima pelo progresso).
7. Run já `COMPLETED`/`REJECTED` ⇒ **409** genérico, zero escrita, sem re-rejeitar.

- **Exceções de domínio** (`identity/api/.../exception/`, mapeadas pelo controller): `ErasureRunNotFoundException` ⇒ 404; `SameAdminException` (código `SAME_ADMIN`) ⇒ 403; `ErasureHashMismatchException` (código `HASH_MISMATCH`) ⇒ 422; `ErasureIpPartialException` (carrega `erasedSoFar`) ⇒ 502. Nenhuma tentativa de confirm escreve `app_user` nem toca `client_ip` antes do passo 5 aprovado.
- **Crash duro no meio da janela** (sem `failRun` persistido): o progresso real não está em `counts`, logo o passo 4 do run antigo diverge ⇒ 422 + `rejectRun` — o operador emite um **novo** erasure-request (preview reflete o restante; tombstone vira skip). A aritmética D-D só legitima progresso **persistido** — congelado, não é bug.
- **403 por código, nunca 404**: tenant-admin (sem `USER_ERASE`) ⇒ **403** nos dois endpoints — a decisão é do `@HasPermission` **antes** de qualquer lookup; `userId` de outro tenant não muda a resposta (usuário é global).
- **Já `ERASED`** (no-op idempotente, ADR §3.1): request devolve `alreadyErased=true` e grava o run dry; confirm responde **200** executando tombstone-skip + janela do restante (`clientIpRowsNulled` = restante real desta execução). Nenhum campo volta a dado real; nenhum caminho ressuscita.

## 7. Functional Requirements & Core Journeys

### 7.1 Requisitos funcionais

| ID | Requisito | Rastreio (ADR-002) | Rastreio (PRD) | Critério executável |
|---|---|---|---|---|
| RF-01 | Migration `V20261218002`: CHECK nomeado `ck_app_user_status` com `'ERASED'` (DO-block **nome primeiro** `app_user_status_check` + fallback `LIKE`, idempotente, sem UPDATE de dado) + enum `UserStatus.ERASED` | §9, §3.1 | RF-05 | Unit pin `UserStatus` (valores exatos) verde; **`LgpdErasureIT` (b)**: definição do constraint contém `'ERASED'` (assert textual `pg_get_constraintdef`) + leitura via enum; reaplicação em dev não quebra (CA-01). `SchemaAlignmentTest` **não** é prova (D-I) |
| RF-02 | Porta `UserErasureService` (`identity/api`) + impl orquestrador **não-transacional** + `UserTombstoneWriter` transacional: `requestErasure` cria run dry (counts D-A + hash canônico) e devolve preview; `execute(runId, confirmedBy)` carrega o titular do run (`findRun`) e tombstona campo a campo (email `erased+<uuid>@removed.invalid`, username NULL, name `[titular removido]` exato, password_hash NULL, status `ERASED`, `id` inalterado); já-`ERASED` = skip | §3.1, §3.5 | RF-05 | Unit do impl (fakes repo/porta/run) afirma os 6 campos + skip + aritmética D-D; IT (b)(e) verde (CA-02) |
| RF-03 | Porta `AuditErasurePort` (`audit/api`): `countForTitular` read-only (`ip_rows` DISTINCT; byActor/byMembership informacionais) + `eraseClientIp(actorUserId, memberships)` (**sem** params de run) **só na janela** via `RetentionBatchExecutor.eraseAuditIpWindow` (REQUIRES_NEW + advisory lock `hashtext('atlas.retention.purge')`; `erase_audit_client_ip_batch` B1/B3; predicado duplo; lista vazia ⇒ ramo actor-only false-safe) | §3.3 | RF-05, RF-08 | IT (d): fora da janela UPDATE negado `42501`/`P0001`; dentro, só linhas do predicado duplo mudam; caso sem memberships verde por id só (CA-03) |
| RF-04 | Confirmação dupla + REST `identity/web/internal`: erasure-request (run dry `RUNNING`, `company_id=NULL`, `run_kind=ERASURE`) → confirm (#2 distinto + hash, aritmética D-D) → tombstone (tx própria) → janela → `completeRun`; parcial ⇒ `failRun(CLIENT_IP)` + progresso + 502; same-admin ⇒ 403 `SAME_ADMIN` + `rejectRun`; hash divergente ⇒ 422 `HASH_MISMATCH` + `rejectRun`; `runId` desconhecido ⇒ 404 **sem** reject; tenant-admin **403**; `userId` inexistente **404**; já-erased 200 skip | §3.5 | RF-05, RF-08 | IT (f) verde: sem-2ª recusado+auditado no run, com-2ª executa, 403/422/404 conforme §6.4.1, retomada pós-falha (CA-04) |
| RF-05 | Trilha intacta: zero UPDATE/DELETE em `audit_event`/`acl_audit_*` além do `client_ip` da janela; contagem e UUIDs de ator idênticos pós-erasure | §3.2 | RF-05 | IT (a)(c): contagem idêntica, atores inalterados, nenhum NULL retroativo (CA-02) |
| RF-06 | Guardas anti-ressurreição nos pontos exatos (§7.3): login×2, accept (load→guard→activate), createDirect por id, invite/createDirectMember **defense-in-depth** (lookup-miss honesto — D-H), grantPlatformRole, update/block/unblock | §3.1 (R1/R6) | RF-05 | IT (e): invite pendente pré-erasure + accept ⇒ 404 e segue `ERASED`; re-registro do email original ⇒ **nova** identidade `ACTIVE` (UUID distinto, tombstone intacto); unit por chamador verde (CA-05) |
| RF-07 | `USER_ERASE` = **30º** código do `PermissionCatalog` (`adminOnly`), sequência **sequencial** congelada com ADR-001 (29º = `RETENTION_PURGE` já entregue): esta SPEC atualiza `hasSize(29)→30` em `PermissionCatalogTest` **e** `GlobalBlockPermissionTest:143`, `ALL_CODES`/`PLATFORM_ONLY` += `USER_ERASE`, comentários `28 codes` reescritos | §3.5 (R2) | RF-08 | Unit `PermissionCatalogTest` + `GlobalBlockPermissionTest`: 30 códigos incl. `USER_ERASE`+`RETENTION_PURGE`; `USER_ERASE` só `PLATFORM_ADMIN` (teste `whenCompanyAdmin` verde via `PLATFORM_ONLY`); `AUDIT_READ` tenant-grant inalterado (CA-06) |
| RF-08 | Completion de conteúdo: documento soft-deleted do titular **não** conta como erasure; documento autoral **permanece**; só o purge físico do ADR-001 fecha (RF-07) | §3.4 | RF-07 | IT (g) verde: autoral permanece; soft-deleted não-erasure até purge; pós-purge referência não resolve vivo (CA-03) |
| RF-09 | Auditabilidade **sem recorder** (rewritten, D-G): a linha do run **é** a trilha — `counts` (chaves D-A) + `requestedBy` + `approvedBy` (carimbado na transição) + `confirmed_snapshot` + `rejection_reason`/`failed_step`; **nenhum** literal `AuditAction` novo (enum = 42 + 5 do ADR-001, zero deste ADR; `AuditActionTest` **intocado**); log sem email/nome | §3.5 | RF-08 | IT (f) afirma linhas de run (`REJECTED`+`rejection_reason`, `FAILED`+`failed_step=CLIENT_IP`+progresso, `COMPLETED`+atores); diff de `AuditAction`/`AuditActionTest` = zero; grep de log = 0 email original (CA-04) |
| RF-10 | Endpoints `@HasPermission("USER_ERASE")` + `@Valid` DTOs (`ErasureConfirmDTO`, `ErasurePreviewDTO`, `ErasureResultDTO` — request **sem body**, sem DTO); `PathVariable UUID` sempre | §3.5 | RF-08 | Revisão + IT: sem código ⇒ 403; DTO inválido ⇒ 400 (CA-04) |

### 7.2 Requisitos não funcionais

| ID | Requisito | Rastreio | Critério executável |
|---|---|---|---|
| NFR-01 | Idempotência/retomada: re-erasure = skip registrado; falha na janela/IP ⇒ run `FAILED` (`failed_step=CLIENT_IP`) com `client_ip_erased` persistido, tombstone permanece, re-confirm retoma **só** o IP pela aritmética D-D (nunca duplica tombstone) | §3.1, §3.5 | IT (e)/(f) + caso de falha injetada na janela (CA-02/CA-04) |
| NFR-02 | Sem regressão: `AclAuditRetentionIT`, `RetentionPolicyIT`, `LegalHoldIT`, `RetentionPurgeJobIT` (ADR-001) verdes; `acl_audit_*` intocada | §3.2/§3.4 | `./mvnw clean install` verde (CA-07) |
| NFR-03 | Custo constante: request = 1 contagem por ator + 1 por memberships + 1 lookup de memberships (sem N+1 por evento); confirm = 1 UPDATE (skip se erased) + janela por lote | §3.5 | Revisão: contagens por `COUNT` agregado (`DISTINCT` em `ip_rows`), nunca `findAll` |
| NFR-04 | Controller nunca escreve `app_user`/`audit_event` direto: chama `UserErasureService`; run só via `RetentionRunPort`; janela/IP só via porta `audit/api` | §3.5/§3.6 | Revisão: 0 imports de impl alheio no web; teste de arquitetura verde (§10) |

### 7.3 Guardas anti-ressurreição — pontos exatos de inserção (congelado, D-H)

O `password_hash` NULL sozinho **não** é o gate (o caminho multi-tenant de `AuthServiceImpl` chama `matches` sem null-check ali — :120; `matches` tolera hash NULL retornando false no provider, mas a forma multi-tenant confia na exceção). Logo o gate é **explícito por `globalStatus == ERASED`** em cada ponto.

**Política de re-registro (D-H, congelada)**: o tombstone reescreve o email para `erased+<uuid>@removed.invalid`; logo `findByEmailLower(emailOriginal)` **erra** a linha tombstonada. Re-registrar com o email original **cria uma NOVA `app_user`** (novo UUID, `INVITED`/`ACTIVE`) — predecessor permanece tombstonado, **sem ressurreição** (identidade nova ≠ identidade antiga: nenhum FK, credencial ou membership compartilhado). Consequência honesta: as guardas por **lookup de email** (`invite`, `createDirectMember`) **não** alcançam o tombstone pelo email original — elas só disparam quando o email endereçado é o literal tombstone (`erased+<uuid>@removed.invalid`) ⇒ **defense-in-depth**. A anti-ressurreição real é `accept` + login (abaixo).

| Chamador / arquivo | Ponto exato | Comportamento congelado |
|---|---|---|
| `LocalAuthenticationProvider.authenticate` (`identity/impl/.../infra/auth/`, hoje :51 só `BLOCKED_GLOBAL`, :55-59 trata hash NULL) | Logo **após** o check `BLOCKED_GLOBAL` (:51-54), **antes** de ler `passwordHash` | `ERASED` ⇒ `AuthResult.failure()` **genérica idêntica** à de credencial inválida (mesma mensagem, nunca distingue "erased" — anti-oráculo). Log com email **mascarado** (padrão `maskEmail` existente :89-98), nunca o email tombstone completo cru além do já mascarado. |
| `AuthServiceImpl.login` (`identity/impl/.../service/`, hoje :116 `BLOCKED_GLOBAL`→`GloballyBlockedException` 403, :120 `matches` sem null-check) | **Imediatamente após** o branch `BLOCKED_GLOBAL` (:116-119), **antes** do `matches` (:120) | `ERASED` ⇒ `logAuthFailure(LoginFailureReason.INVALID_CREDENTIALS, …)` + `throw new InvalidCredentialsException()` (401, mensagem genérica "Invalid email or password"). **Não** reusar `GloballyBlockedException` (403 distinguiria erased de bloqueado = oráculo de enumeração para terceiro); mapeamento HTTP = **401 genérico**, byte-idêntico ao de senha errada. `LoginFailureReason` **não** ganha literal novo (o evento de segurança registra falha genérica, sem vazar o motivo — anti-oráculo). |
| `AuthServiceImpl.resolveLoginWithoutCompany` (:300-303, filtro `ACTIVE`) | **Sem mudança** | Filtro `ACTIVE` já cobre: erased nunca entra (branch por contagem de `ACTIVE` = 0 ⇒ 403 genérico existente). Declarar no código só via comentário/teste, nunca novo branch. |
| `CompanyUserServiceImpl.invite` (:141-199; resolve `existing` por `findByEmailLower` :159) | **Após** resolver `existing.isPresent()` (:160-164), **antes** de reusar `userEntity` | Defense-in-depth (D-H): `existing.globalStatus == ERASED` ⇒ `throw new UserInactiveException(...)` (**403** — tipo existente, mensagem sem afirmar "erased"). Dispara **só** se o email endereçado for o literal tombstone; email **original** ⇒ lookup-miss ⇒ **nova** `app_user` `INVITED` (política D-H — permitido, não é ressurreição). Nunca reusar a linha tombstonada para membership nova. |
| `CompanyUserServiceImpl.accept` (:209-260, **verificado no código vivo**) | **Reordenar load→guard→activate**: mover o load do usuário (`findById(saved.getUserId())` hoje :236-242) para **antes** da ativação da membership (`entity.setStatus(ACTIVE)` :232); guarda **após** carregar `userEntity` e **antes** de `setPasswordHash`/`setGlobalStatus(ACTIVE)` (:243-244) | `userEntity.globalStatus == ERASED` ⇒ `throw new InviteNotFoundException("Invite already used")` (**404** — literal idêntico ao de invite já usado :227: invite pendente pré-erasure **não** ressuscita; o token não autentica). **Nunca** persiste membership `ACTIVE`, **nunca** seta `ACTIVE` no usuário, **nunca** publica `TenantAdminAssigned` (publicação :249-250 inalcançável neste caminho) — sem depender de rollback para corrigir escrita prematura. |
| `CompanyUserServiceImpl.createDirect` (:264-327; recebe `userId` já existente, load :289-292) | Após carregar o `UserEntity` por `userId` (:289-292), **antes** de criar a membership (:293) | `globalStatus == ERASED` ⇒ recusar com `UserInactiveException` (**403** — tipo existente "membership is not active" sem vazar "erased"). Guarda **real** (endereçamento por id). Novo usuário **não** pode nascer `ERASED` (este caminho só bloqueia existente). |
| `CompanyUserServiceImpl.createDirectMember` (:331-403; resolve `existing` por email :352) | **Após** resolver `existing.isPresent()` (:353-357), **antes** de reusar/criar | Defense-in-depth (D-H): `existing.globalStatus == ERASED` ⇒ `UserInactiveException` (**403**, mesma forma do `invite` — dispara só no endereçamento ao email tombstone literal; email original ⇒ lookup-miss ⇒ **novo** usuário `ACTIVE` com UUID novo, tombstone intacto). Linha nova nunca nasce `ERASED` (só o tombstone grava esse literal). |
| `CompanyUserServiceImpl.grantPlatformRole` (:568-…) | Após carregar `membership` (:578-581), **antes** do link de role | `membership.user.globalStatus == ERASED` (lookup por `membership.getUserId()`) ⇒ recusar com `UserInactiveException` (**403**). Papel de plataforma nunca renasce sobre tombstone. |
| `UserServiceImpl.update` (:225) / `blockGlobal` (:300) / `unblockGlobal` (:350) | `update`: após carregar a linha; `blockGlobal`/`unblockGlobal`: após `findById` | `ERASED` ⇒ **recusar sem efeito**: `update` ⇒ `UserInactiveException` (403); `blockGlobal`/`unblockGlobal` ⇒ `UserInactiveException` (403) — **nunca** `setGlobalStatus(ACTIVE/BLOCKED_GLOBAL)` sobre tombstone (o `unblockGlobal` hoje seta `ACTIVE` :358 incondicionalmente: sem guarda, desblock ressuscitaria o erased). |
| `TenantAdminRecoveryServiceImpl` (:83 `!= ACTIVE`) / `ActiveAdminReader` (predicate `ACTIVE`) | **Sem mudança** | Já exigem `ACTIVE` (seguro por construção — citado, não tocado). |
| `AuthServiceImpl.changePassword` (:154+) | **Sem mudança** | Caminho exige membership `ACTIVE` + `matches` — erased nunca chega (login negado antes). Declarar, não tocar. |

### 7.4 Critérios de aceite executáveis (comandos a partir de `backend/`, JDK 21 + Docker)

| ID | Comando / asserção | Esperado |
|---|---|---|
| CA-01 | `./mvnw -pl identity/api -am test` + `./mvnw -pl bootstrap -am verify -Dit.test=LgpdErasureIT` (parte b) | Verde: pin enum (4 valores), CHECK `ck_app_user_status` com `ERASED` (assert textual no IT (b) — **sem** `SchemaAlignmentTest` como prova, D-I), reaplicação sem erro, leitura via `UserStatus.ERASED` sem explodir |
| CA-02 | `./mvnw -pl bootstrap -am verify -Dit.test=LgpdErasureIT` (partes a,b,c,e) | (a) contagem idêntica; (b) tombstone campo a campo + literal exato `[titular removido]` + zero email/nome residual; (c) atores inalterados; (e) re-erasure skip + anti-ressurreição: accept de invite pendente ⇒ 404 e segue `ERASED`; **re-registro do email original ⇒ nova identidade `ACTIVE` (UUID distinto, tombstone intocado)** |
| CA-03 | `./mvnw -pl bootstrap -am verify -Dit.test=LgpdErasureIT` (partes d,g) | (d) fora da janela `42501`/`P0001`; dentro só predicado duplo muda; caso **sem memberships** (ramo actor-only) verde; (g) autoral permanece, soft-deleted ≠ erasure, pós-purge físico não resolve vivo |
| CA-04 | `./mvnw -pl bootstrap -am verify -Dit.test=LgpdErasureIT` (parte f) + unit do serviço (LG-003) | Sem 2ª ⇒ recusado **no run** (`REJECTED` + `rejection_reason`; same-admin **403**, hash **422**); `runId` desconhecido ⇒ **404 sem reject**; com 2ª ⇒ executa com hash (200 `COMPLETED`); tenant-admin ⇒ 403; retomada pós-`FAILED/CLIENT_IP` retoma o IP (200); **zero** literais `AuditAction` novos |
| CA-05 | `./mvnw -pl identity/impl -am test` (guards unit: `LocalAuthenticationProviderTest`, `AuthServiceImplTest`, `CompanyUserServiceImplTest`, `UserServiceImplTest`) | ERASED recusado nos 2 logins + accept (404) + createDirect por id (403); invite/createDirectMember: 403 só no endereçamento ao tombstone, **criação de nova identidade no email original** afirmada; grantPlatformRole/update/block/unblock 403 sem escrita — exceções/HTTP de §7.3 |
| CA-06 | `./mvnw -pl security/impl -am test` (`PermissionCatalogTest` + `GlobalBlockPermissionTest`) | 30 códigos (sequencial: ADR-001 entregou 29; LG-006 atualiza `hasSize(29)→30` nos dois arquivos, incl. `GlobalBlockPermissionTest:143`); `USER_ERASE` em `ALL_CODES` + `PLATFORM_ONLY` (só `PLATFORM_ADMIN`, teste `whenCompanyAdmin` verde); `RETENTION_PURGE` presente; `AUDIT_READ` tenant-grant inalterado |
| CA-07 | `./mvnw clean install` (= `commands.suiteFull`) | Verde integral incl. `LgpdErasureIT`, `RetentionPolicyIT`, `LegalHoldIT`, `RetentionPurgeJobIT`, `AclAuditRetentionIT` (sem afrouxar o CHECK de 7 anos) |

## 8. Functional Requirements (Core Journeys)

```mermaid
journey
    title Erasure LGPD com prova intacta e confirmacao dupla
section Request
  Platform admin solicita erasure-request (run dry): 5: Admin
  Sistema conta eventos/IP DISTINCT/memberships: 4: Sistema
section Confirmacao
  Segundo admin confirma o hash: 5: Admin
  Sem segunda confirmacao: 1: Admin
section Execucao
  Tombstone de app_user (tx propria): 5: Sistema
  Janela zera client_ip do titular: 4: Sistema
section Anti-ressurreicao
  Login do titular erased: 1: Titular
  Invite pendente pre-erasure + accept: 1: Titular
```

### 8.1 Jornada feliz (executável)

1. `PLATFORM_ADMIN` A chama `POST /internal/users/{id}/erasure-requests` ⇒ erasure-request: contagens lidas à porta, run dry `RUNNING` gravado via `RetentionRunPort` (`company_id=NULL`, `run_kind=ERASURE`, `requestedBy=A`, hash canônico devolvido no preview). `app_user` intacto, `client_ip` intacto, zero `audit_event`.
2. `PLATFORM_ADMIN` B (≠ A) chama `…/confirm {confirmationHash}` ⇒ validação §6.4.1 (ator distinto + hash fresco) ⇒ tombstone commitado em tx própria ⇒ janela/IP via porta ⇒ `completeRun` com counts finais (`confirmed_snapshot=true`); resposta 200 com `clientIpRowsNulled` real + `status=COMPLETED`.
3. Trilha: contagem de eventos do titular **idêntica**; atores intactos (pseudônimos órfãos); `client_ip` zerado só nas linhas do predicado duplo; `LgpdErasureIT` (a)–(d) verdes.

### 8.2 Jornada de recusa (executável)

- B = A (mesmo ator) ⇒ **403 `SAME_ADMIN`** + run `REJECTED` (`rejection_reason=SAME_ADMIN`); B omitindo/errando hash ⇒ **422 `HASH_MISMATCH`** + run `REJECTED` (`rejection_reason=HASH_MISMATCH`); `runId` desconhecido ⇒ **404 sem** linha `REJECTED`; tenant-admin em qualquer endpoint ⇒ **403**; `userId` inexistente ⇒ **404**. Nenhum destes escreve `app_user` nem toca `client_ip`.

### 8.3 Jornada de retomada (executável, D-D)

- Tombstone commitado, janela falha parcialmente (ex.: dono não provisionado ⇒ `42501`, ou falha após N lotes) ⇒ `failRun(CLIENT_IP)` persiste `client_ip_erased = erasedSoFar` + `confirmed_snapshot=true`, resposta **502**; HTTP nunca desfaz o tombstone.
- Reexecução do **confirm** (mesmo `runId` + hash gravado): a revalidação recomputa `ip_rows_remaining` e aceita **se e somente se** `remaining <= counts.ip_rows` **e** `(counts.ip_rows − remaining) == counts.client_ip_erased` registrado (progresso legítimo ≠ drift) — os demais campos (byActor/byMembership/memberships) devem seguir iguais ao preview.
- No passo do tombstone, o status já é `ERASED` ⇒ **skip** (nenhum UPDATE); roda **só** o IP restante; sucesso ⇒ `completeRun` com `client_ip_erased` acumulado final.
- Divergência qualquer (progresso não bate, contagem nova, membership nova) ⇒ **422 `HASH_MISMATCH`** + `rejectRun`; a saída legítima é um **novo** erasure-request (nunca apagar o histórico do run rejeitado).

## 9. Test Strategy

- **Unit** (Surefire `*Test`, sem Spring/H2; fakes em `identity/impl/.../fake/` no padrão `CompanyUserFake`):
  - `UserStatusTest` (identity/api): pin exato dos 4 valores (`ACTIVE, INVITED, BLOCKED_GLOBAL, ERASED`) — a prova do CHECK é o IT (b), não este pin (D-I).
  - `ErasureHashTest` (identity/api): hash canônico estável + sensível a cada campo, 64 hex minúsculas.
  - `UserErasureServiceImplTest` (identity/impl, fakes repo/portas/`RetentionRunPort`): tombstone campo a campo (6 asserções); já-`ERASED` skip (nenhum setter de dado real); same-admin ⇒ exceção `SAME_ADMIN` **antes** de qualquer escrita (+ `rejectRun` chamado); hash divergente ⇒ `HASH_MISMATCH`; `runId` desconhecido ⇒ `ErasureRunNotFoundException`; **aritmética D-D** (remaining ≤ preview com diff == `client_ip_erased` ⇒ aceita e retoma; diff ≠ ⇒ recusa); falha parcial ⇒ `failRun(CLIENT_IP)` com progresso acumulado; nunca loga email (assert via fake logger/captor ou revisão). **Este unit é a cobertura do fluxo do controller** — não existe padrão `@WebMvcTest` no repo (grep em `identity/`+`bootstrap` = **0** ocorrências; `identity/web` tem zero testes hoje): **congelado service-unit + IT HTTP, sem web unit nova** (D-K/TDD resolvido no LG-007).
  - `AuditErasurePortImplTest` (audit/impl, fakes): contagens do predicado duplo com `ip_rows` **DISTINCT** (evento casando os dois ramos conta 1 em `ip_rows`, 1 em cada informacional); lista de memberships **vazia** ⇒ predicado actor-only (chamada de array vazio, false-safe); `eraseClientIp` delega à janela e devolve a contagem; falha parcial propaga `erasedSoFar`.
  - Guardas (§7.3): `LocalAuthenticationProviderTest` (ERASED ⇒ failure genérica), `AuthServiceImplTest` (ERASED ⇒ `InvalidCredentialsException` 401; `resolveLoginWithoutCompany` sem mudança), `CompanyUserServiceImplTest` (accept 404 sem escrita; createDirect por id 403; invite/createDirectMember defense-in-depth 403 no email tombstone **e** nova identidade no email original), `UserServiceImplTest` (update/block/unblock sobre ERASED ⇒ 403 sem escrita).
  - `PermissionCatalogTest` + `GlobalBlockPermissionTest` (security/impl): sequencial 29→30 (LG-006); `USER_ERASE` 30º `adminOnly` via `ALL_CODES`/`PLATFORM_ONLY`; comentários `28 codes` removidos como verdade vigente.
  - `AuditActionTest`: **intocado por este ADR** (zero literais novos — D-G); permanece verde como regressão do freeze do ADR-001 (+5).

- **Integração** — **`LgpdErasureIT`** em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/retention/LgpdErasureIT.java` (mesmo path do ADR-001 §8; estende `AbstractIT`, Testcontainers PostgreSQL + Flyway JVM — o caminho que o spike **não** executou):

| Parte | Prova exigida (ADR §8 verbatim, expandida) |
|---|---|
| (a) | **Contagem de eventos do titular idêntica** antes/depois (trilha intacta) |
| (b) | `app_user` tombstonado campo a campo: `erased+…@removed.invalid`, username NULL, name string exata `[titular removido]`, password_hash NULL, status `ERASED` lido via enum sem explodir; **definição do constraint `ck_app_user_status` contém `'ERASED'`** (assert textual `pg_get_constraintdef` — prova do CHECK, D-I); **nenhum** email/nome real em `app_user`, `details`, logs da operação ou `subject_metadata` |
| (c) | UUIDs de ator na trilha **inalterados** (nenhum NULL retroativo) |
| (d) | `client_ip` zerado **só** via janela e **só** pela segunda função; fora ⇒ `42501`/`P0001`; dentro só linhas com `actor_user_id` **ou** `actor_company_user_id` ∈ memberships (predicado duplo — inclui evento com `actor_user_id` NULL e membership erased; e titular **sem memberships** casa só pelo ramo actor) |
| (e) | Re-erasure **skip idempotente** (200, run registrado); login erased impossível; **anti-ressurreição**: invite pendente pré-erasure + `accept` ⇒ **404** e usuário segue `ERASED` (membership não ativa); `createDirect` por id sobre erased ⇒ **403**; `invite`/`createDirectMember` ao email tombstone literal ⇒ **403**; **re-registro com o email original ⇒ NOVA `app_user` `ACTIVE` (UUID distinto, tombstone intacto — assert dos dois lados)** |
| (f) | Sem 2ª confirmação ⇒ **recusado no run** (`REJECTED` + `rejection_reason`): same-admin ⇒ **403**, hash divergente ⇒ **422**; `runId` desconhecido ⇒ **404 sem** linha `REJECTED`; com as duas ⇒ 200 `COMPLETED` (hash); tenant-admin ⇒ **403**; **retomada**: janela falha parcial ⇒ run `FAILED` (`failed_step=CLIENT_IP`, `client_ip_erased` persistido) + 502, re-confirm do mesmo run retoma o IP restante ⇒ `COMPLETED` |
| (g) | Documento autoral do titular **permanece**; soft-deleted do titular **não** conta como erasure até o purge físico do ADR-001 fechar (referência pós-purge não resolve como vivo — RF-07) |

- **Regressão**: `RetentionPolicyIT`/`LegalHoldIT`/`RetentionPurgeJobIT` (ADR-001) verdes + `AclAuditRetentionIT` (RF-06) — a trilha ACL não é mutada (§3.2); `SchemaAlignmentTest` verde apenas como regressão geral (nunca prova do CHECK, D-I); `AuditActionTest` verde intocado (D-G).

## 10. Traceability (PRD → SPEC-002)

| PRD | SPEC-002 | Observação |
|---|---|---|
| RF-05 (direito ao esquecimento sem destruir a trilha) | RF-02, RF-03, RF-04, RF-05, RF-06, CA-02..CA-05 | Tombstone + trilha intacta + IP guardado; critério `LgpdErasureIT` |
| RF-07 (purgado não resolve como vivo) | RF-08, CA-03 | Completion só no purge físico do ADR-001; soft-delete ≠ erasure |
| RF-08 (toda execução deixa trilha: solicitante/aprovador/executor/contagem) | RF-04, RF-09, CA-04 | Run ADR-001 via `RetentionRunPort` é a trilha (counts+atores); **zero** literais `AuditAction` novos (D-G) |
| Q-02 §16 (desenho aprovado; qualificação DPO pendente) | RF-01..RF-10 (tudo) | Qualificação jurídica **não** é afirmada aqui (§6 do ADR = pendência DPO) |
| RF-06 (não regredir C-10/ACL) | NFR-02, CA-07 | `AclAuditRetentionIT` verde, `acl_audit_*` intocada |

## 11. Fora de escopo e proibições congeladas

- **ADR-001**: política/hold/purge/janela/funções (consumidos, nunca re-decididos). **DPO**: qualificação jurídica final (art. 16, I vs art. 18, VI) — pendência registrada, não bloqueante (§3.6 do ADR); decisão DPO divergente volta como **emenda nova**, nunca reinterpretação silenciosa. **Restore/RF32 completo e painel UI**: fora (Q-04/Q-05). **Erasure em massa retroativa/backfill**: fora — operação online sob demanda. **Revogação de tokens já emitidos**: fora (sem revocation list no produto). **Purge de tenant/`company`**: fora.

Passa a ser proibido (ADR §6): (1) mutar ator/recurso/hash em `audit_event`/`acl_audit_*` por erasure (incl. NULL retroativo); (2) DELETE físico de `app_user` (ou de `company_user` por atalho); (3) zerar `client_ip` fora da janela, ou persistir mapa email↔tombstone em qualquer lugar; (4) apresentar soft-delete como erasure concluído, ou apagar documento autoral do titular por este pedido; (5) erasure manual com clique único (sem 2º + hash) ou reusar `BLOCKED_GLOBAL` como "erased"; (6) qualquer caminho que volte `ERASED → ACTIVE` **na mesma linha** (login, accept, createDirect por id, grantPlatformRole, block/unblock, update) — re-registro como **nova** identidade (D-H) não é ressurreição e não está nesta proibição.

## 12. Riscos e premissas

| ID | Risco/premissa | Mitigação congelada |
|---|---|---|
| R-01 | Enum sem pin: `SchemaAlignmentTest` não cobre enum nem definição de constraint; ler `ERASED` sem o literal explode em runtime | Unit pin `UserStatus` (RF-01) + IT (b) lê via enum **e** afirma o CHECK textualmente; enum e migration na **mesma** entrega |
| R-02 | `password_hash` NULL tratado como gate (falso): `AuthServiceImpl:120` chama `matches` sem null-check; `matches(NULL)` no provider retorna false mas a forma multi-tenant confia no caminho | Gate explícito `== ERASED` **antes** do `matches` nos 2 logins (§7.3) — nunca depender do NULL |
| R-03 | Ressurreição via invite pendente: `accept` vivo ativa a membership em `:232` **antes** de carregar o usuário (`:236-244`) | **Reordenação load→guard→activate** (§7.3): carrega `userEntity` antes de `:232`, guarda `== ERASED` ⇒ 404 antes de `:243-244`; IT (e) prova invite-pendente-pré-erasure sem depender de rollback |
| R-04 | Sequência do catálogo: ADR-001 adiciona `RETENTION_PURGE` (29º) — esta SPEC entrega o 30º **sequencialmente** | **FREEZE**: `RETENTION_PURGE` = 29º (ADR-001, já entregue); LG-006 atualiza `hasSize(29)→30` com esse texto em `PermissionCatalogTest` (:34,:118) **e** `GlobalBlockPermissionTest:143`, `ALL_CODES`/`PLATFORM_ONLY` += `USER_ERASE` — nenhum número "28" sobrevive como verdade |
| R-05 | DPO mandar reter `client_ip` (não zerar) | Interface desligável: §6.3 `eraseClientIp` vira no-op por flag/emenda — tombstone e trilha não mudam (ADR §3.3) |
| R-06 | Flyway/JVM real ≠ spike psql (a migration real nunca rodou via JVM/Testcontainers) | `LgpdErasureIT` roda o caminho real (CA-01..CA-04); função/janela provadas no IT do ADR-001 nos 2 mundos do tripé B1 |
| R-07 | **Tensão ADR × mecânica (flag ao owner/DPO — ADR NÃO editado)**: o ADR-002 §3.1 afirma que o tombstone "não libera o endereço", mas a mecânica é oposta — o email original sai da linha, logo `findByEmailLower(original)` erra e um re-registro cria **nova** `app_user` com o endereço | Clarificação **nesta SPEC** (nível SPEC, sem tocar o ADR): a intenção vinculante é "a linha tombstonada nunca libera/ressuscita o endereço" (nenhum caminho reescreve dado real sobre `ERASED`); identidade nova é **juridicamente desvinculada** (novo UUID, zero FK/credencial/membership herdado) — pseudonimato preservado. Se o owner/DPO exigir bloqueio do endereço por tempo/propósito, é **emenda nova** ao ADR (ex.: denylist de endereços erased) — nunca reinterpretado em silêncio aqui |
| R-08 | **Recorder impossível para erasure global (D-G)**: runs de erasure têm `company_id = NULL`; emitir `audit_event` exigiria uma empresa real arbitrária (risco 503/timeout e poluição cross-tenant da trilha tenant-scoped) | **Congelado**: zero literais `USER_ERASURE_*`; a linha do run é a trilha (RF-09). Risco residual aceito: consumidores que esperavam evento na trilha tenant leem `retention_purge_run` — decisão registrada para o owner, reversível por emenda se o recorder ganhar modo global |

## 13. Restrições de implementação

- Java 21 + Spring Boot 4.1.1; sem Lombok; sem `@Autowired` em campo; Tomcat only; `ddl-auto=none`.
- **`V20261218002` é a única migration desta decisão** (domínio `identity`); `V20261218001` (audit, ADR-001) é consumida, nunca editada. Nunca editar migration aplicada.
- `@HasPermission("USER_ERASE")` obrigatório nos 2 endpoints; `@Valid` em DTOs; JPQL parametrizada (nenhum concat de SQL; predicado duplo por named params).
- Nomes congelados: `UserErasureService`/`UserErasureServiceImpl` (orquestrador **não-transacional**), `UserTombstoneWriter` (`@Transactional`), `AuditErasurePort`/`AuditErasurePortImpl` (**sem** params de run), `RetentionRunPort`/`RetentionRunView` (**consumidos** do ADR-001 em `audit/api/service`), `RetentionBatchExecutor.eraseAuditIpWindow` (**consumido** do ADR-001), `UserErasureController`, DTOs `ErasureConfirmDTO`/`ErasurePreviewDTO`/`ErasureResultDTO` (request sem body), exceções `ErasureRunNotFoundException`/`SameAdminException`/`ErasureHashMismatchException`/`ErasureIpPartialException`, CHECK `ck_app_user_status`, migration `V20261218002__app_user_erased_status.sql`. **Nenhum literal novo em `AuditAction`** (zero `USER_ERASURE_*` — D-G; `AuditActionTest` intocado).
- Literal exato do tombstone de nome: `[titular removido]` (sem variação). Email tombstone: `erased+<uuid>@removed.invalid` (uuid da linha, lowercase).
- Controller nunca escreve entidade alheia: chama `UserErasureService`; run só via `RetentionRunPort`; IP só via `AuditErasurePort` (`audit/api`). `audit/impl` nunca escreve `app_user`.
- Ordem de execução congelada: tombstone commitado **antes** da janela/IP; falha pós-tombstone ⇒ run `FAILED` (`failed_step=CLIENT_IP`) com progresso persistido + retomada só do IP (§6.4.1/§8.3).

## 14. Delta Specs

### Delta: `AGENTS.md`

#### MODIFIED

> **Seção alvo**: o parágrafo de estado atual "Atualização C-08 (migrations): o estado atual é **42 migrations**" (estado pós-C-10). Este delta roda **depois** do delta equivalente do ADR-001 (que sobe para 43 com `V20261218001`); resultado líquido C-11 = **44 migrations**, terminal `V20261218002`.

```
- **Atualização C-08 (migrations):** o stmt acima é o re-baseline de 2026-11-18; o estado atual é **44 migrations** (C-11 ADR-001: `V20261218001__create_retention_purge.sql` em `db/migration/audit` — 3 tabelas de retenção + 2 funções guardadas; C-11 ADR-002: `V20261218002__app_user_erased_status.sql` em `db/migration/identity` — CHECK `ck_app_user_status` com `ERASED`). A migration terminal em `application.properties`/smoke passa a `v20261218002`.
C-11 (ADR-002) fecha a anonimização LGPD: tombstone in-place de `app_user` (email `erased+<uuid>@removed.invalid`, username NULL, name `[titular removido]`, password_hash NULL, status `ERASED` + enum + guardas anti-ressurreição login/accept/createDirect), trilha `audit_event`/`acl_audit_*` intacta (UUIDs viram pseudônimos órfãos) com `client_ip` zerado só pela segunda função guardada dentro da janela do ADR-001, `USER_ERASE` como 30o codigo do `PermissionCatalog` (`PLATFORM_ADMIN`-only, tenant-admin 403) e confirmação dupla com hash das contagens em `retention_purge_run` (a linha do run é a trilha da operação — zero literais `AuditAction` novos). `LgpdErasureIT` prova contagem idêntica, predicado duplo de IP e anti-ressurreição.
```

### Delta: `.agents/rules/security-standard.md`

#### MODIFIED

> **Seção alvo**: linha D-16 (`:617`, resolvida no C-10). Este delta **adiciona** a exceção nomeada do C-11 à mesma linha — sem reabrir D-16.

```
| **D-16** | auditoria de operacao de documento (§3.1.16) | RESOLVIDO (C-10): trilha `audit_event` (ADR-001) + recorder nos servicos de escrita e download 200 auditado (ADR-002); login/negacoes seguem no C-20 (D-13). Excecao C-11 (ADR-002): `client_ip` zeravel so pela segunda funcao guardada dentro da janela auditada do purge (predicado duplo por titular); trilha intacta no restante (pseudonimos orfaos); operacao de erasure auditada na linha do run (`retention_purge_run`), sem `audit_event` (run global sem companyId) | `V20261217001` (audit); `AuditCoverageSweepIT`/`AuditDownloadIT`; C-11: `V20261218001`/`V20261218002`, `LgpdErasureIT` | resolvido | — |
```

### Delta: código (sem doc vivo)

#### MODIFIED

> `PermissionCatalog.java:134-137` (comentário "28th code") e os testes do catálogo: o ADR-001 entrega o 29º (`RETENTION_PURGE`) e atualiza 28→29; **esta** decisão atualiza **29→30** (`USER_ERASE`): comentário da sequência em `PermissionCatalog.java`, `PermissionCatalogTest` (`ALL_CODES` += `USER_ERASE`, `PLATFORM_ONLY` += `USER_ERASE`, `hasSize(29)→30` em :34 e :118) e `GlobalBlockPermissionTest:143` (`hasSize(29)→30` + cadeia de comentários). Nenhum comentário "28th code"/"28 codes" sobrevive como verdade após o C-11. `AuditAction.java`/`AuditActionTest.java`: **zero delta** (D-G).

```
        // C-10 COV-010 (ADR-002 section 3.6): 28th code. Tenant-admin grants AUDIT_READ
        // (PLATFORM_ADMIN too, via `all`); ... -> C-11 sequencial: 28 ate C-10; RETENTION_PURGE
        // e o 29o (ADR-001); USER_ERASE e o 30o adminOnly (ADR-002, PLATFORM_ADMIN-only).
```

### Sem delta (explícito)

- `application.properties`: nenhuma property nova, nenhuma location nova (as 8 vigentes bastam) — **zero delta**.
- `AGENTS.md` contagem de códigos: o trecho "28o codigo" do parágrafo C-10 (ADR-002) **permanece histórico** (era verdade no C-10); o parágrafo novo do C-11 registra o 30º. Não se reescreve história.
- `acl_audit_*`: **zero toque** (imutabilidade C-10 preservada).
- `AuditAction`/`AuditActionTest`: **zero delta** (§13/D-G).

### Resumo do impacto

| Documento | ADDED | MODIFIED | REMOVED |
|---|---|---|---|
| `AGENTS.md` | 1 parágrafo (C-11 ADR-002) | contagem 42 → 44 migrations, terminal `v20261218002` | 0 |
| `.agents/rules/security-standard.md` | 0 | D-16 ganha exceção C-11 nomeada | 0 |
| `PermissionCatalog.java`/`PermissionCatalogTest.java`/`GlobalBlockPermissionTest.java` (código) | 1 código (`USER_ERASE`) | comentário + asserções 29 → 30 (sequencial pós-ADR-001) | comentários "28 codes" como verdade |
| `AuditAction.java`/`AuditActionTest.java` (código) | 0 | 0 | 0 |

## 15. Spec-gate (autoavaliação contra `asserts/spec-gate.md`)

- [x] **ADRs**: §1 registra D1–D8 com origem (§3.1–§3.6, §5, §6, §9) + R2/R4
- [x] **DDD Modular**: §2/§5/§6 (portas em `identity/api` + `audit/api` — `UserErasureService`, `AuditErasurePort`, `RetentionRunPort` consumida —, impls nos `impl` donos, web em `identity/web/internal`; controllers não escrevem entidade alheia)
- [x] **Segurança/IAM**: §3 (matriz RBAC, `USER_ERASE` 30º adminOnly, 403 tenant-admin, anti-oráculo 404/401, anti-PII triplo)
- [x] **ERD**: §5.1 (app_user/company_user/audit_event/retention_purge_run mínimo, com campos e FK)
- [x] **Event Registry**: §6.3/§6.4 (trilha = linha do run via `RetentionRunPort`: counts D-A + atores + `confirmed_snapshot`/`rejection_reason`/`failed_step`; **zero** literais `AuditAction` novos — D-G; payload só ids/contagens, nunca PII)
- [x] **Migrations**: §6.1 (`V20261218002` com DO-block guardado nome-primeiro, CHECK nomeado, idempotência; namespace global justificado)
- [x] **Invariantes de Entidade**: §5/§7.1 RF-02 (tombstone campo a campo, id inalterado, já-ERASED skip; `company_user` intocado)
- [x] **Invariantes de Workflow**: §6.4/§7.3/§8 (request→confirm→janela, recusa `REJECTED`/`SAME_ADMIN`/`HASH_MISMATCH`, retomada só-IP D-D, guardas anti-ressurreição com exception/HTTP por ponto)
- [x] **Test Strategy**: §9 (unit pin/hash/serviço/portas/guardas/catálogo sequencial + `LgpdErasureIT` (a)–(g) + regressão ADR-001/ACL; `AuditActionTest` intocado)
- [x] **Single File**: este documento
- [x] **Domínio claro**: anonimização LGPD do titular (`app_user`) + guarda de `client_ip` na janela — domínio `retention-lgpd`/identidade

Score esperado do portão: 11/11 aplicáveis = **100%**.
