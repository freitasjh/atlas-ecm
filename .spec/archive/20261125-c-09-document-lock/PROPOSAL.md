# Change Proposal: C-09 — Check-in / check-out com `document_lock`

> **ID**: `c-09-document-lock`
> **Status**: `Aguardando aprovação do desenho`
> **Author**: architect (Principal Engineer)
> **Date**: 2026-11-25
> **Source**: `.spec/prd/atlas-ecm-beta/PRD.md:409`, `.doc/roadmap-produto.md:407`, C-08 concluída (`workflow-state.json`)

---

## 1. Problem Statement

- **Contexto**: C-06 entregou versionamento MAJOR/MINOR e C-08 entregou o outbox durável. Hoje qualquer usuário com `DOCUMENT_WRITE` pode criar versões concorrentes do mesmo documento; não existe estado de “estou editando”.
- **Evidência**: não há `document_lock` em nenhum migration ou código (`rg -i document_lock backend` ⇒ 0). `DocumentVersionService.createVersion(...)` já cria versões com `VersionKind`, mas não exige posse de lock. `AclGate.require(..., PermissionLevel.MANAGE)` e `CompanyContext` já existem e devem ser reutilizados.
- **Impacto**: sem lock atômico, dois editores podem sobrescrever a mesma versão; sem `expires_at`, um check-out abandonado bloqueia o documento para sempre; sem force-unlock auditado, um admin não tem caminho seguro para destravar.
- **Dependência**: C-09 é dependente de C-06 (base de versão) e C-08 (evento de lock). Ambas estão fechadas.

## 2. Proposed Solution

**Resumo**: criar a tabela `document_lock` fora de `documents`, com `document_id` como chave, token de posse e `expires_at`. Check-out adquire por `INSERT`/`UPDATE` condicional; check-in gera uma versão e remove o lock na **mesma transação**; force-unlock exige `MANAGE` no recurso e publica evento de auditoria pelo outbox da C-08.

### Approaches considerados

| Opção | Forma | Trade-off | Veredito |
|---|---|---|---|
| 1 | Tabela `document_lock` + check-in reutilizando `DocumentVersionService` na mesma tx | Uma tabela nova e quatro endpoints; atende literalmente todos os critérios e preserva o serviço de versão existente | **Escolhida** |
| 2 | Coluna de lock em `documents` | Menos uma tabela, mas viola “`document_lock` nunca em `documents`” e mistura conteúdo com estado de edição | Rejeitada |
| 3 | `SELECT FOR UPDATE` em `documents` sem tabela | Simples para requisições curtas, mas não representa check-out entre requisições, não tem `expires_at` persistido e não registra force-unlock | Rejeitada |

### Decisões (propostas do autor)

- **Proposta A1**: migration `V20261216001__create_document_lock.sql` em `db/migration/document`. Nenhuma migration aplicada é editada; `ddl-auto=none` permanece.
- **Proposta A2**: lock é agregado separado, com `document_id UUID PK`, `company_id`, `holder_company_user_id`, `lock_token`, `acquired_at`, `expires_at` e `reason`. Nenhuma coluna nova em `documents`.
- **Proposta A3**: check-out é idempotente para o mesmo holder — renova `expires_at` **sem trocar `lock_token` e sem emitir novo evento**; retorna `409` para holder diferente com lock ativo e faz takeover atômico com token novo quando `expires_at <= now()`.
- **Proposta A4**: check-in recebe `lockToken` como request param, exige `comment` com no mínimo 10 caracteres (RF-SEC-07/ADR-009) e aceita os mesmos parâmetros de criação de versão (`file`, `metadataJson`, `versionKind`). Ele chama `DocumentVersionService` dentro da transação do lock e remove a linha com o mesmo `lock_token`. Se o lock estiver expirado, o chamador com `WRITE` faz takeover com token novo e check-in na mesma transação; o token enviado pelo cliente é comparado com o token vigente antes da rotação.
- **Proposta A5**: force-unlock exige `PermissionLevel.MANAGE` no documento via `AclGate`; não cria código L1 novo. `DOCUMENT_WRITE` continua sendo o `@HasPermission` de entrada do endpoint.
- **Proposta A6**: `document/impl` passa a depender de `platform/api` para publicar `DocumentCheckedOut`, `DocumentCheckedIn`, `DocumentLockDiscarded` e `DocumentLockForceReleased` via `AsyncDomainEventPublisher` na transação do produtor. `platform/api` não depende de `document`.
- **Proposta A7**: TTL padrão de **8 horas**, conforme ADR-009 / RF-SEC-08, configurável por `atlas.document.lock-ttl-minutes=480` com override por env. Heartbeat fica fora do Beta (ADR-009).
- **Proposta A8**: até C-10 entregar `audit_event`, a auditoria do force-unlock é o evento durável no outbox; C-10 poderá consumi-lo sem reescrever o domínio.
- **Proposta A9**: o desenho **honra o ADR-009**, não o supera: `base_version_id`, `comment`, cancelamento pelo holder e force-unlock por `MANAGE` entram nesta capacidade. Onde a prosa antiga diz `/internal/v1`, usa-se o padrão atual do repo sem `/v1` em `/internal`.
- **Proposta A10**: o guard de lock fica no serviço, não no controller. `createVersion*`, `createMetadataOnlyVersion*` e `restore*` existentes falham `409 DOCUMENT_LOCKED` quando **qualquer** lock ativo existe, inclusive para o próprio holder — a única saída é o check-in. O check-in chama um método interno do `DocumentVersionServiceImpl` que não reaplica o guard, sem novo overload público.
- **Proposta A11**: os valores de wire dos eventos são congelados aqui: `eventType` exatamente `DocumentCheckedOut`, `DocumentCheckedIn`, `DocumentLockDiscarded`, `DocumentLockForceReleased`; `aggregateType = DOCUMENT`; nomes de campos do payload conforme a tabela §5. C-10 consumirá esse contrato sem retrabalho do domínio.

## 3. Domain Model, Invariants e Transições

### Aggregate `DocumentLock`

| Campo | Regra |
|---|---|
| `documentId` | PK; um documento tem no máximo um lock |
| `companyId` | sempre o tenant do documento; nunca vem do body |
| `holderCompanyUserId` | usuário que possui o lock |
| `lockToken` | UUID estável na renovação pelo mesmo holder; trocado em takeover; usado no check-in |
| `baseVersionId` | versão ativa no momento do check-out (ADR-009) |
| `comment` | comentário do check-out (`VARCHAR(1000)`), reutilizado como trilha mínima do check-out |
| `acquiredAt` / `expiresAt` | `expiresAt > acquiredAt` por CHECK |
| `reason` | opcional, curto, usado apenas na auditoria de force-unlock |

### Estados

`FREE → LOCKED → (CHECKED_IN | DISCARDED | FORCE_UNLOCKED | TAKEOVER)` e `LOCKED → EXPIRADO → (TAKEOVER | CHECK_IN | FORCE_UNLOCKED)`. `EXPIRADO` é derivado de `expires_at <= now()`, não é coluna de status — evita job de transição. `DISCARDED` é o cancelamento pelo holder (ADR-009), que remove a linha.

### Invariantes

1. `documents` não ganha coluna de lock.
2. Aquisição concorrente produz no máximo um dono; o segundo recebe `409 DOCUMENT_LOCKED`.
3. `lock_token` muda em toda aquisição/takeover; check-in com token antigo falha com `409 DOCUMENT_LOCK_CONFLICT`.
4. Check-in cria exatamente uma versão nova e remove o lock na mesma transação; rollback remove ambos.
5. Force-unlock só acontece com `MANAGE` no documento; sem isso, `403`.
6. Todo evento de lock é gravado no outbox na transação do produtor; nenhum evento é publicado se a transação fizer rollback.
7. Cross-tenant é 404 uniforme: `company_id` do lock sempre igual ao `company_id` do documento autenticado.
8. Nenhuma criação de versão, incluindo `POST /versions` e `restore`, bypassa o guard quando existe qualquer lock ativo; somente o check-in pode gerar versão durante o lock.
9. Check-in exige `comment` com `length(trim(comment)) >= 10`; comentário ausente ou curto é `422 DOCUMENT_CHECKIN_COMMENT_REQUIRED`, sem versão e sem remoção do lock.

### Concorrência

- Insert com `ON CONFLICT (document_id) DO NOTHING`; se 0 linhas inseridas, ler a linha existente e decidir entre renovação (mesmo holder), `409` (holder diferente ativo) ou takeover atômico.
- Takeover e force-unlock usam `UPDATE/DELETE ... WHERE document_id = ? AND lock_token = ?` (ou `SELECT FOR UPDATE` equivalente) para evitar corrida com check-in. Se dois atores disputam um lock expirado, o CAS vence para um e o outro recebe `409 DOCUMENT_LOCK_CONFLICT`, sem retry automático.

## 4. Persistence e Migration

- Migration: `backend/document/dbupdate/src/main/resources/db/migration/document/V20261216001__create_document_lock.sql`.
- DDL planejado: `document_lock(document_id UUID PK, company_id UUID NOT NULL, holder_company_user_id UUID NOT NULL, lock_token UUID NOT NULL, base_version_id UUID NOT NULL, comment VARCHAR(1000) NULL, acquired_at TIMESTAMPTZ NOT NULL DEFAULT now(), expires_at TIMESTAMPTZ NOT NULL, reason VARCHAR(255) NULL, CHECK (expires_at > acquired_at))`. `base_version_id` referencia `document_versions(id)`; `holder_company_user_id` referencia `company_user(id)` conforme ADR-009.
- Índice: `idx_document_lock_tenant_expiry (company_id, expires_at)` para consultas de lock por tenant e varredura de expirados.
- Sem backfill: tabela nova e vazia. Nenhuma linha de `documents` é alterada.
- FK: `document_id` referencia `documents(id)` com `ON DELETE CASCADE` se a convenção de soft-delete do repo permitir; caso contrário, FK omitida com comentário no SQL. A decisão final é do implementador com base nas migrations existentes, sem mudar regra de domínio.

## 5. API e Event Contracts

### Endpoints (`document/web/internal`, `DocumentLockControllerV1`)

| Método | Rota | L1 | L2 | Sucesso | Erros |
|---|---|---|---|---|---|
| `GET` | `/internal/documents/{id}/lock` | `DOCUMENT_READ` | `READ` no documento | `200` com `documentId`, `companyId`, `lockToken`, `holderCompanyUserId`, `baseVersionId`, `comment`, `acquiredAt`, `expiresAt`, `expired` ou `204` sem lock | `404` |
| `POST` | `/internal/documents/{id}/check-out` | `DOCUMENT_WRITE` | `WRITE` no documento | `200` com lock | `409`, `422` |
| `DELETE` | `/internal/documents/{id}/lock` | `DOCUMENT_WRITE` | holder do lock (`WRITE`) | `204` (`DISCARDED`) | `403`, `404`, `409` |
| `POST` | `/internal/documents/{id}/check-in` (multipart) | `DOCUMENT_WRITE` | `WRITE` no documento | `201` com `VersionResponseDTO` | `400`, `403`, `409`, `413`, `415`, `422` |
| `POST` | `/internal/documents/{id}/force-unlock` | `DOCUMENT_WRITE` | `MANAGE` no documento | `204` | `403`, `404`, `409` |

Corpo/parâmetros: `lockToken` (UUID, request param) e `comment` (≥10 chars) no check-in; `comment` opcional no check-out; `reason` opcional no force-unlock. `companyId`, `holder` e `baseVersionId` nunca vêm do cliente. `409` de lock ativo inclui apenas `holderCompanyUserId` — nenhum e-mail ou nome.

### Eventos via outbox

| Evento | Payload mínimo | Idempotency key |
|---|---|---|
| `DocumentCheckedOut` | documentId, companyId, holderCompanyUserId, lockToken, baseVersionId, comment, acquiredAt, expiresAt | `document-lock:{documentId}:{lockToken}:checked-out` |
| `DocumentCheckedIn` | documentId, companyId, actorCompanyUserId, lockToken, baseVersionId, versionNumber, versionKind, comment, occurredAt | `document-lock:{documentId}:{lockToken}:checked-in` |
| `DocumentLockDiscarded` | documentId, companyId, actorCompanyUserId, lockToken, occurredAt | `document-lock:{documentId}:{lockToken}:discarded` |
| `DocumentLockForceReleased` | documentId, companyId, actorCompanyUserId, previousHolderCompanyUserId, lockToken, reason, occurredAt | `document-lock:{documentId}:{lockToken}:force-unlocked` |

Nenhum payload contém segredo, conteúdo binário ou token JWT. O `reason` é texto curto e auditável.

### Matriz de erro

| Condição | HTTP / código |
|---|---|
| Lock ativo de outro usuário no check-out, ou qualquer lock ativo em `POST /versions`/`restore` (inclusive do próprio holder) | `409 DOCUMENT_LOCKED` + `holderCompanyUserId` |
| Check-in sem lock, com token divergente ou takeover disputado | `409 DOCUMENT_LOCK_CONFLICT` |
| Check-in sem comentário ou com menos de 10 chars | `422 DOCUMENT_CHECKIN_COMMENT_REQUIRED` |
| Force-unlock sem `MANAGE` | `403 LOCK_MANAGE_REQUIRED` |
| Documento inexistente ou de outro tenant | `404` uniforme |
| Documento arquivado | `422` |

## 6. Segurança, Observabilidade e Retenção

- `CompanyContext` fornece o tenant; `AclGate` valida `WRITE`/`MANAGE` no documento usando a cadeia de pastas já existente. Não existe `PermissionLevel.EDIT`.
- `@TenantScoped` e `@HasPermission` seguem o padrão dos controllers atuais; nenhuma rota pública é criada.
- Logs registram apenas `documentId`, `companyId`, `lockToken`, `versionNumber` e resultado; nunca `reason` longo, conteúdo ou PII.
- Métricas: `document_checkout_success`, `document_checkout_conflict`, `document_checkin_success`, `document_force_unlock_success`.
- Linhas de lock são removidas no check-in/force-unlock; expirados permanecem até takeover/check-in. Retenção de eventos segue o outbox/C-11.

## 7. Scope

### In Scope

- Migration, entidade/repositório, `DocumentLockService` em `document/api` + `document/impl`, controller/DTOs em `document/web/internal`.
- Dependência `document/impl → platform/api` para o port `AsyncDomainEventPublisher`.
- Reutilização de `DocumentVersionService.createVersion`/`createMetadataOnlyVersion`/`restore` sem duplicar lógica de versão, com guard de lock centralizado no serviço e caminho interno usado pelo check-in.
- Config `atlas.document.lock-ttl-minutes`.
- Testes unitários e `it/document/DocumentLockIT`; `ConcurrencyIT`, `VersionKindIT` e `TenantAdminRootGrantTransactionIT` permanecem verdes.

### Out of Scope

- UI de check-out/check-in, `audit_event` (C-10), retenção/LGPD (C-11), OCR/webhook/Quartz, lock de pasta, alteração em `documents`, nova permissão L1, heartbeat de lock (Beta+1 conforme ADR-009).

## 8. Test Strategy e Critério de Pronto

- `DocumentLockIT`: aquisição atômica → `409` na corrida; check-in gera versão na mesma tx e exige comentário ≥10; `base_version_id` e `comment` persistidos; stale takeover por `expires_at` com perdedor `409 DOCUMENT_LOCK_CONFLICT`; cancelamento pelo holder (`DISCARDED`); force-unlock por `MANAGE` com evento no outbox; `POST /versions` e `restore` bloqueados por qualquer lock ativo, inclusive do holder; sem lock em `documents`; cross-tenant `404`; rollback sem versão e sem lock.
- `ConcurrencyIT` e `VersionKindIT` verdes; nenhuma assinatura existente de `DocumentVersionService` removida.
- Gate canônico `mvn clean install` em `backend/` com JDK 21 e Docker, sem skip.
- `SchemaAlignmentTest` verde para `document_lock`.

## 9. Riscos e Mitigações

| Risco | Mitigação |
|---|---|
| Corrida check-in × force-unlock | token + `SELECT FOR UPDATE`/UPDATE condicional; somente uma operação remove a linha |
| Lock abandonado | TTL de 8 h configurável + takeover (heartbeat fica para Beta+1, ADR-009) |
| Versão criada sem remover lock | mesma transação; rollback desfaz ambos |
| Admin sem caminho de destravamento | force-unlock com `MANAGE` e evento de auditoria |
| Evento de lock publicado fora da tx | `AsyncDomainEventPublisher` grava no outbox na transação do produtor |

## 10. Completion Metadata

- **Archived on**: 2026-11-25
- **Duration**: mesmo dia da aprovação à-verificação; gate canônico 06:22 min na execução final
- **Archive path**: `.spec/archive/20261125-c-09-document-lock/`
- **Files changed**: `document/{api,impl,dbupdate,web/internal}`, `application.properties`, `SchemaAlignmentTest`, `DocumentLockIT`, `DocumentLockScopeTest`, quatro ITs de pin de migration, `docs/onprem.md`, `AGENTS.md`, `workflow-state.json`, `spec-developed.md` e os cinco artefatos SDD; sem commit
