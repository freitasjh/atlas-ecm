# Change Proposal: Company Rich Registration

> **ID**: `company-rich-registration`
> **Status**: `Approved`
> **Author**: architect (sdd-architecture-board)
> **Date**: 2026-09-03
> **Source**: Escopo aprovado MUST/SHOULD + ADRs 001-007 validados + análise Company atual (api/impl/web)

---

## 1. Problem Statement

- **Contexto**: Bounded Context `company` é o Tenant do Atlas ECM (multi-tenant root). Hoje é domínio pobre e inconsistente: `Company` domain tem apenas `name`, `Document VO`, `Address VO`, `phone/cellPhone String`; `CompanyEntity` persiste `name/document/phone/cellPhone` sem demais atributos; `CompanySaveDTO` quebrado com `Long id` + `cpf String` (diverge de `UUID` + `Document VO`). Não há `slug`, `status`, `type`, `email`, `legalName/tradeName`, `createdBy`, nem gestão de quota/storage. Frontend futuro ficará bloqueado e regras de tenancy/isolation não têm base de dados.
- **Impacto atual**: (1) Cadastro de tenant incompleto → não atende ECM enterprise (razão social vs fantasia, CNPJ/CPF único, contato, endereço completo). (2) Sem `slug` imutável → sem URL amigável / lookup por slug / isolamento lógico. (3) Sem `status` → impossível suspender/reativar tenant (suspension flow). (4) DTO divergente → contrato quebrado com frontend e testes. (5) Sem `@HasPermission` / validação → gap OWASP A01/A03/A05. Custo: retrabalho de migração futura maior, risco de duplicidade de `document/slug`, dívida técnica que bloqueia `identity`, `organization`, `access-control`, `document`.
- **Evidência**: Código atual em `company/api/domain/Company.java:9-58`, `company/impl/entity/CompanyEntity.java:11-57` (`BaseEntity` com `LocalDate` vs `BaseDomain` com `LocalDateTime`), `company/web/internal/dto/CompanySaveDTO.java:10-13` (`Long id`); stack exige Flyway + `@HasPermission` + `UUID` (`AGENTS.md`, `backend-coding-standards.md`, `security-standard.md` A01/A03).

---

## 2. Proposed Solution

**Resumo**: Enriquecer `Company` para Tenant rico no monolito modular (api/impl/dbupdate/web) com contratos coesos, VOs canônicos, enums separados STRING, slug imutável único, status com transições controladas, persistência enriquecida via migration `V20260903001__enrich_company.sql` (JSONB para Address + colunas dedicadas), endpoints `internal/v1` com `@HasPermission` + `@Valid` e filtro paginado.

**Abordagem**:
- **Domain (api)**: `Company extends BaseDomain` com `legalName/tradeName (String)`, `document (Document VO unique)`, `slug (String ^[a-z0-9-]{3,64}$ imutável)`, `status:CompanyStatus`, `type:CompanyType`, `taxRegime:TaxRegime?`, `plan:CompanyPlan`, `email:Email`, `address:Address`, `phone:Phone`, `cellPhone:Phone?`, `website/description/industry/timezone/locale/maxUsers/maxStorageBytes/logoStorageId (SHOULD nullable)`, `createdAt/updatedAt:LocalDateTime`, `createdBy:UUID?`. Enums cada um em arquivo próprio (`CompanyStatus`, `CompanyType`, `CompanyPlan`, `TaxRegime`, `IndustryType` se necessário). Ports: `StoragePort` (abstrai S3/MinIO para logo) + `CompanyQuotaPort` (validação quota) em `api` — impl em `impl/infra`.
- **Persistência (impl/dbupdate)**: `CompanyEntity extends BaseEntity` corrigindo gap `LocalDate vs LocalDateTime` documentado (BaseEntity mantém `LocalDate` por compat, Company adiciona `createdAt/updatedAt` + `createdBy` ou migra para `Instant` em ADR). Mapear `document` normalizado (value único), `slug` único, `email` string, `status/type/plan/taxRegime` `EnumType.STRING`, `address` como `JSONB` (coluna `address_json`) + colunas derivadas indexáveis se necessário; `phone/cellPhone` via `Phone VO` (string normalizada). Migration `V20260903001__enrich_company.sql` ALTER TABLE `company` (criar `dbupdate` module: `backend/company/dbupdate/src/main/resources/db/migration/company/`).
- **Web (web/internal/v1)**: DTOs separados `CompanySaveDTO` (input @Valid) / `CompanyResponseDTO` + `CompanyFilterDTO` + `CompanyStatusPatchDTO` (SHOULD PATCH status). Mapper manual `CompanyWebMapper` (construtor privado `of()`). Controller `CompanyController @RequestMapping("/internal/v1/companies")` com `POST /` 201, `GET /{id}` 200, `GET /by-slug/{slug}` 200, `PUT /{id}` 200, `GET /filter` paginado, `PATCH /{id}/status` 200 (SHOULD). Todos com `@HasPermission("COMPANY_WRITE"/"COMPANY_READ")` e `server.error.include-stacktrace=never`.
- **Fluxos**: create: normaliza `slug` auto de `tradeName/legalName` se não enviado, valida regex + unicidade (409), valida `document` (Document VO) + unicidade (409), auditoria `createdBy` do JWT. update: slug imutável (ignora/rejeita 400), document imutável após criação (ou exige privilégio). suspension: `ACTIVE → SUSPENDED → ACTIVE` (não para `DELETED` sem offboard).
- **Alternativas descartadas**: (1) Normalizar `Address` em tabela separada — descartado: Address é VO imutável, JSONB simplifica versionamento e evita join N+1, mantém domain puro. (2) `dbupdate` temporário em `impl/resources` — descartado: viola layout modular (`AGENTS.md` exige `company/dbupdate`). (3) `ORDINAL` para enums — descartado ADRs 001-007: quebra migrations ao reordenar; usar `STRING`. (4) Slug mutável — descartado: quebra URLs/bookmarks e isolamento lógico; imutável com validação.

---

## 3. Scope

### In Scope (MUST)
- [ ] Domain `Company` rico: `legalName`, `tradeName`, `document (Document VO unique)`, `slug unique imutável ^[a-z0-9-]{3,64}$`, `status:CompanyStatus`, `type:CompanyType (+ TaxRegime)`, `email:Email`, `Address VO completo`, `phone:Phone`, `createdAt/updatedAt/createdBy`.
- [ ] Enums separados (cada enum arquivo próprio, `EnumType.STRING`).
- [ ] Ports `StoragePort` + `CompanyQuotaPort` em `api` (contratos apenas, sem client S3 real neste backend-only).
- [ ] Migration `V20260903001__enrich_company.sql` + `CompanyEntity` JSONB + correção documentada `BaseEntity` LocalDate gap.
- [ ] DTOs `CompanySaveDTO`/`CompanyResponseDTO` com `@Valid` (NotBlank, Email, Pattern slug, @Valid Address/Phone/Document) + `CompanyFilterDTO` paginado.
- [ ] Controller `internal/v1` com `POST /`, `GET /{id}`, `GET /by-slug/{slug}`, `PUT /{id}`, `GET /filter` paginado, `@HasPermission` em todos.

### In Scope (SHOULD — colunas nullable + PATCH)
- [ ] Campos nullable: `cellPhone:Phone`, `website`, `description`, `industry:IndustryType`, `timezone`, `locale`, `maxUsers`, `maxStorageBytes`, `logoStorageId` (via StoragePort).
- [ ] `PATCH /{id}/status` para `ACTIVE↔SUSPENDED` (transição validada).

### Out of Scope
- Frontend Vue 3 (shadcn-vue) — fase posterior (backend-only nesta delivery).
- Implementação real S3/MinIO ou `Solr/Redis/RabbitMQ` integração — apenas ports; adapters ficam para feature `storage/search/notification`.
- Multi-tenancy `tenant_id` FK em `company` (company É o tenant root) — isolation valerá para domínios filhos; não criar `tenant_id` auto-referenciado agora.
- Identity `TenantUser` provisioning / `Company offboarding DELETE` físico — apenas `SUSPENDED` lógico; offboard em fase `tenant-lifecycle`.
- Alterar `BaseEntity` global para `LocalDateTime`/`Instant` — apenas documentar gap + workaround em Company (evitar migração ampla agora).
- Rate limiting / idempotency key distribuído — avaliar em `security-review` futuro, não bloquear MUST.

---

## 4. Architecture Impact

| Aspecto | Impacto | ADR Necessário? |
|---------|---------|-----------------|
| Backend (módulos afetados) | `company/api` (domain+VOs+enums+ports), `company/impl` (entity/mapper/service/repo/spec + infra adapters stub), `company/dbupdate` (NOVO: Flyway), `company/web/internal` (DTOs+mapper+controller), `commons/api` (Address/Phone/Email/Document já existentes), `bootstrap` (Flyway locations + aggregation) | Sim — ADRs 001-007 já validados, referenciados no SPEC |
| Frontend (componentes/stores) | Nenhum nesta fase (backend only) — contrato OpenAPI preparado para `modules/company` futuro | Não |
| Banco de dados (migrations) | `V20260903001__enrich_company.sql` ALTER TABLE `company`: add `legal_name/trade_name/slug/status/type/tax_regime/plan/email/phone/cell_phone/address_json/website/description/industry/timezone/locale/max_users/max_storage_bytes/logo_storage_id/created_by` + uniques `document/slug` + índices `status/type` + `CREATE TABLE IF NOT EXISTS` se tabela não existir; Flyway locations `classpath:db/migration/company` | Sim — ADR migration ordering |
| Multi-tenancy | Company é Tenant root (sem `tenant_id`); domínios filhos referenciam `company_id/tenant_id`; slug/document uniqueness garantem isolation lógica; sem cross-tenant leak | Sim — ADR Tenant Strategy |
| Segurança / RBAC | Novos perms `COMPANY_READ`, `COMPANY_WRITE`, `COMPANY_SUSPEND` (SHOULD PATCH); `@HasPermission` em todos endpoints; `@Valid` + JPQL parametrizado (anti A01/A03); sem PII em log | Sim — ADR IAM |
| Eventos (async) | SHOULD: `CompanyCreated/CompanyUpdated/CompanySuspended` domain events (via `DomainEventPublisher` port) sem broker real nesta fase — outbox preparado para RabbitMQ | Sim — ADR Event Integrity (Outbox deferred) |

---

## 5. Delta Preview

| Documento Alvo | Tipo de Mudança | Seção Afetada |
|----------------|-----------------|---------------|
| `.doc/arquitetura-backend.md` | MODIFIED | Seção Bounded Context Company + Módulos `company/dbupdate` + Ports `StoragePort/CompanyQuotaPort` |
| `.doc/especificacao-sistema.md` | MODIFIED | Entidade Company (atributos MUST/SHOULD + invariantes) + endpoints internal/v1 |
| `.agents/rules/backend-coding-standards.md` | MODIFIED | Regra enums em arquivos separados + JSONB para VOs + EnumType.STRING |
| `AGENTS.md` | MODIFIED | Estado atual `company` (de “falta dbupdate + DTO quebrado” para “rich tenant”) + package quirk mitigação |
| `backend/company/dbupdate/src/main/resources/db/migration/company/V20260903001__enrich_company.sql` | ADDED | Nova migration |
| `backend/company/api/.../domain/Company.java` | MODIFIED | Domain rico |

---

## 6. Risk Assessment

| Risco | Probabilidade | Impacto | Mitigação |
|-------|---------------|---------|-----------|
| Colisão `document/slug` único em concorrência | Média | Alto | Unique constraint DB + validação service com `existsByDocument/existsBySlug` + tratamento `DataIntegrityViolationException` → 409; teste integração concorrente |
| Slug imutável quebrado por update | Média | Médio | Service rejeita mudança (400) ou ignora; campo `updatable=false` no JPA; teste unit PUT com slug diferente |
| Gap `BaseEntity LocalDate` vs spec `LocalDateTime` causa perda de precisão auditoria | Alta | Médio | Documentar gap no SPEC; CompanyEntity usa `createdAt:LocalDateTime` + `@PrePersist/@PreUpdate` sobrescrito; ADR propõe migração commons futura sem bloquear phase |
| JSONB `address_json` sem validação → payload inválido | Média | Médio | VO `Address` valida no domain + `@Valid` no DTO + converter `AddressJsonConverter` com `ObjectMapper`; teste PBT de invariantes Address |
| Package typo `funcionlf` perpetuado | Alta | Baixo | Corrigir imports ao tocar `company/impl` (mover para `br.com.fusionlf.ecm.company.impl`); manter compat via alias apenas nesta phase se necessário; registrar em Delta |
| Permissões faltando → A01 Broken Access Control | Média | Alto | Todos endpoints com `@HasPermission`; `security-review` fase 1 valida matriz RBAC; ITs cobrem 401/403 |
| Over-engineering SHOULD atrasando MUST | Média | Médio | SHOULD como colunas nullable + PATCH opcional; priorizar MUST em PLAN/TASKS; SHOULD marcado `SHOULD` e atrás de feature flag se necessário |

---

## 7. Success Criteria

- [ ] `Company` domain contém `legalName/tradeName/document/slug/status/type/email/address/phone/createdAt/updatedAt/createdBy` (MUST) + enums separados cada arquivo próprio, `Phone/Email/Document/Address` VOs com validação (binário: fields existem + compilam).
- [ ] `V20260903001__enrich_company.sql` existe em `company/dbupdate` e `mvn flyway:validate` / `spring.flyway.locations` inclui `classpath:db/migration/company` (verificável por `ls` + `bootstrap/application.properties`).
- [ ] `CompanyEntity` mapeia `document unique`, `slug unique imutável ^[a-z0-9-]{3,64}$`, `status/type/plan/taxRegime STRING`, `address_json JSONB`, `email/phone` normalizados; gap `BaseEntity LocalDate` documentado no SPEC (grep entity).
- [ ] DTOs `CompanySaveDTO`/`CompanyResponseDTO` com `@Valid` + Bean Validation (NotBlank/size/Pattern/Email) e `CompanyController` expõe `POST /internal/v1/companies →201`, `GET /{id} →200`, `GET /by-slug/{slug} →200`, `PUT /{id} →200`, `GET /filter →200 paginado` todos com `@HasPermission` (verificável por `grep @HasPermission` + `mvn test` contrato).
- [ ] Fluxos: create com slug auto (quando não enviado) derivado de `tradeName/legalName` + unicidade `document/slug` retorna 409, suspension `ACTIVE↔SUSPENDED` via `PATCH /{id}/status` (SHOULD) com transição validada (teste integração).
- [ ] `mvn clean install -pl company/api -am -DskipTests` + `mvn compile -pl company/impl -am` sem erros; `mvn clean install -DskipTests` na raiz passa (técnico).
- [ ] `security-standard.md` checklist A01/A03/A05: `@Valid`, JPQL parametrizado, `@HasPermission`, `ddl-auto=none`, `include-stacktrace=never` validados no SPEC security-review (binário: checklist anexado).

---

## 8. Completion Metadata

- **Archived on**: —
- **Duration**: —
- **Archive path**: —
- **Files changed**: —

