# Roadmap MVP/Beta — Atlas ECM

| Campo | Valor |
|-------|-------|
| **Status** | Proposta para ratificação — Fase 0 concluída em 2026-09-16 |
| **Objetivo** | MVP/Beta funcional e **liberável para testes** (valor real de ECM ponta-a-ponta) |
| **Referência** | `.doc/especificacao-requisitos-ecm.md` (fonte da verdade de requisitos) |

---

## §1 Épicos E1–E10

| Épico | Escopo | Depende de | Esforço | Ordem de execução | Migrations Flyway previstas |
|-------|--------|-----------|---------|-------------------|-----------------------------|
| E9 Audit/Compliance | RF29 append-only + download | — | M | 1º | tabela de audit (`audit_event`) — ver §2 |
| E8 Lixeira | RF20, RF32 restore/purge | E1 (permissão MANAGE) | M | 2º | `V20260912004__document_trash_columns.sql` |
| E10 Operação | RF31, RF39, RF40, RF38 | — | M | 3º | — (quota já existe) |
| E7 Busca | RF21 estruturada + tags | E3 | M | 4º | índice GIN em `metadata_json` + coluna `tags` (a numerar) |
| E1 ACL de nó | RF04–RF08, RF14, RF32 | — | L | 5º | `V20260912001__create_access_control.sql`, `V20260912002__inherit_permissions.sql`, `V20260912006__backfill_root_grants.sql` |
| E4 Ciclo de vida/versão/check-out | RF11, RF13, RF15–RF17 | E1 | L | 6º | `V20260912003__document_lock.sql` (+ `version_kind`) |
| E6 Storage | RNF05 FS local + enforcement | E10 | S | 7º | — |
| E5 Preview/Rendition/OnlyOffice | RF23–RF27, RF18 (última etapa) | E4, E6 | XL | 8º | `V20260912005__document_rendition.sql` |

Legenda de esforço: S (1-2 dias), M (3-5 dias), L (1-2 semanas), XL (> 2 semanas).

---

## §2 Migrations Flyway propostas

Próximo `NNN` livre: **`V20261030001`** (re-baseline 2026-10-31, pós-`V20261029001__metadata_rich_fields.sql`). Coordenação de `spring.flyway.locations` atual: `classpath:db/migration/company,classpath:db/migration/identity,classpath:db/migration/organization,classpath:db/migration/metadata,classpath:db/migration/document` (`bootstrap/src/main/resources/application.properties:3`).

| Migration | Módulo | Conteúdo |
|-----------|--------|----------|
| `V20260912001__create_access_control.sql` | `access-control/dbupdate` | tabela `node_grant` (ver ADR-008) |
| `V20260912002__inherit_permissions.sql` | `document/dbupdate` | `inherit_permissions BOOLEAN NOT NULL DEFAULT TRUE` em `folders` e `documents` |
| `V20260912003__document_lock.sql` | `document/dbupdate` | tabela `document_lock` + coluna `document_versions.version_kind` (`MAJOR`/`MINOR`, default `MINOR`) |
| `V20260912004__document_trash_columns.sql` | `document/dbupdate` | `documents.deleted_by UUID`, `documents.deleted_reason VARCHAR` |
| `V20260912005__document_rendition.sql` | `document/dbupdate` | tabela `document_rendition` (status PENDING/READY/FAILED) |
| `V20260912006__backfill_root_grants.sql` | `access-control/dbupdate` | backfill de grants na root |

**Notas de dependência:**
- A migration 6 (access-control) **referencia `folders`** (módulo `document`). Ordem de aplicação deve ser após `V2026091000x` de `document` — Flyway resolve por versão, mas a migration precisa que as tabelas existam no schema.
- `bootstrap`/`application.properties`: adicionar `classpath:db/migration/access-control` à lista de `spring.flyway.locations`.
- Migrations de audit (E9), GIN/tags (E7) serão numeradas após `V20260912006`.

---

## §3 ADRs aprovados na Fase 0 (resumo executivo)

O detalhe técnico completo está em `.doc/arquitetura-backend.md` (delta ECM MVP/Beta).

**ADR-008 — Access Control dual.** Criar novo BC `access-control` com 4 submódulos (`api/impl/dbupdate/web/internal`). Modelo de dados: tabela `node_grant` (`company_id`, `resource_type FOLDER|DOCUMENT`, `resource_id`, exatamente 1 sujeito entre `subject_user_id` → `company_user` / `subject_group_id` → `organization_group` / `subject_everyone`, `level 1-4`, `granted_by`, timestamps) + índices únicos parciais. Herança via `inherit_permissions BOOLEAN DEFAULT TRUE` em `folders` e `documents`. Resolução em **1 query** com `max(level)` sobre o nó + ancestrais extraídos do materialized path; grupos do sujeito resolvidos 1× por request; **sem cache no MVP**. No move, apaga grants próprios da subtree e volta `inherit_permissions=true` (assume ACL do destino, com auditoria WARN). Ordem de avaliação: L1 `@HasPermission` (role) AND L2 node gate; PLATFORM_ADMIN ignora L2, PLATFORM_SUPPORT ignora L2 apenas para READ.

**ADR-009 — Lock em PostgreSQL.** Tabela `document_lock` com PK `document_id` = aquisição atômica por unique violation → 409, `lock_token`, `base_version_id`, `expires_at` default 8h, `comment`. Sem `SELECT FOR UPDATE` em `documents`. Force-unlock por MANAGE com auditoria. Stale takeover por `expires_at`. Máquina de estados FREE → LOCKED → CHECKED_IN | DISCARDED.

**ADR-010 — Storage/Renditions.** Mantém o port `ContentStorage`; **novo** port `RenditionStorage` (chaves explícitas, sem dedup) e **novo** port `DocumentConverter` (impl `OnlyOfficeDocumentConverter`). Layout `{base}/{companyId}/renditions/{documentId}/{versionId}.pdf`. Callback OnlyOffice em `/internal/v1/documents/{id}/versions/{v}/onlyoffice/callback` (`permitAll` mas com validação de assinatura + `key` + status + idempotência). PDF.js consome endpoint autenticado por Bearer no MVP (URL assinada no Beta). Chave de cache = `versionId` (imutável). Tabela `document_rendition` com status PENDING|READY|FAILED.

**ADR-011 — Lixeira.** `deleted_at` já existe em `documents` — adicionar `deleted_by`, `deleted_reason`; restore exige MANAGE e não cria versão nova; purge exige `deleted_at != null` + MANAGE + lock livre, com hard delete + `ref_count--`; lixeira de **pastas fica para Beta**; guards `FOLDER_NOT_EMPTY`/`FOLDER_HAS_DOCUMENTS`/`TYPE_IN_USE` passam a contar só itens com `deleted_at IS NULL`.

---

## §4 Riscos

| Risco | Nível |
|-------|-------|
| Ligar L2 sem backfill de grants torna o conteúdo existente inacessível | 🔴 |
| ~~`@HasPermission` decorativo — G-19~~ **fechado (2026-10-22)**: enforcement real por `PermissionEvaluator`/`PermissionInterceptor` — papel sem o código ⇒ 403, código desconhecido ⇒ 403 (fail-closed) | ✅ |
| Callback OnlyOffice público (superfície de ataque) | 🔴 |
| Move apaga grants silenciosamente | 🟡 |
| Lixeira de pastas adiada | 🟡 |
| `version_kind` não modelado | 🟡 |
| OnlyOffice fora do repo (dono do deploy indefinido) | 🟡 |
| Stale lock sem heartbeat | 🟢 |
| Sem cache de ACL | 🟢 |

### Estratégia de mitigação do risco de regressão #1 (lockout por backfill)
1. **Backfill na própria migration** (`V20260912006__backfill_root_grants.sql`): conceder `EVERYONE→READ` + `COMPANY_ADMIN→MANAGE` na root de cada tenant existente.
2. **Helper `grantRootManage()`** no bootstrap dos ITs existentes: `DocumentControllerIT`, `FolderControllerIT`, `DocumentVersionControllerIT` — garante que os testes atuais continuem autorizando antes do L2 ser ligado.

---

## §5 Decisões abertas (14 — recomendação do orquestrador)

| # | Decisão | Recomendação |
|---|---------|--------------|
| 1 | Enforcement real dos 27 codes de `@HasPermission` no MVP (L1) | **FEITO** (implementado e provado por IT; a matriz tem 27 codes) **[REBASELINE 2026-10-22]** — *histórico: a decisão anotava "hoje decorativo — G-19"* |
| 2 | Backfill da ACL: `EVERYONE→READ` + `COMPANY_ADMIN→MANAGE` na root vs `CREATOR→MANAGE` owner-only | **Primeiro + auto-grant MANAGE ao criador** (testável; não amarra acesso) |
| 3 | Sujeito de ACL = `company_user` (membership) | Confirmar |
| 4 | `PLATFORM_SUPPORT` com bypass L2 somente READ | Confirmar |
| 5 | `version_kind` (`MAJOR`/`MINOR`) em `document_versions` default `MINOR` | Confirmar |
| 6 | Lock: PostgreSQL (ADR-009) | Confirmar |
| 7 | TTL do lock: 8h default vs outro valor + heartbeat no Beta | 8h; heartbeat em Beta+1 |
| 8 | OnlyOffice: quem opera o container; entra em `docker-compose` do repo? | Definir dono; compose no repo |
| 9 | Purge físico do binário: `CleanupJob` manual no MVP vs `@Scheduled` single-instance | Manual no MVP |
| 10 | Audit trail: tabela PostgreSQL agora vs evento/log até Beta+1 | **Tabela PostgreSQL agora** |
| 11 | Tabela `document_rendition` no MVP vs apenas cache em FS por convenção de chave | Tabela no MVP |
| 12 | MFA: infra/endpoint no MVP com enforcement em Beta+1 vs enforcement no MVP | **Infra no MVP, enforcement em Beta+1** |
| 13 | Lixeira: política de retenção (default 30 dias) + aviso ao usuário | Default 30 dias |
| 14 | Limite de preview acima do qual só download | Sugestão 50 MB |

---

## §6 Referências cruzadas

- Requisitos e gaps: `.doc/especificacao-requisitos-ecm.md` (§6 gaps, §8 MoSCoW, §9 épicos, §11 BDD).
- Arquitetura de cada estrutura nova: `.doc/arquitetura-backend.md` (delta ECM MVP/Beta).
- Especificação de campos/tabelas/endpoints novos: `.doc/especificacao-sistema.md` (delta ECM MVP/Beta).
