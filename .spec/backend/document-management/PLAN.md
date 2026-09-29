# Implementation Plan: Document Management MVP

## 1. Context & SPEC Traceability
- **Target Specification**: `.spec/backend/document-management/SPEC.md` (472l, score 9.4/10)
- **Goal**: Traduzir SPEC em plano executável determinístico. Sem código src nesta fase — só PLAN + TASKS.
- **Scope**: BCs `metadata` (005) + `document` (006), 15 endpoints internal/v1, 9 permissões lógicas, UI espelho §10, security H/M/L decididos.

### 1.1 SPEC Validation Report
- **Status**: Validated with Warnings (nenhum bloqueante; 9 AC M-01..M-09 vinculantes §9).
- **Gaps/Warnings**:
  - T3 status duality (TYPE_WRITE vs TYPE_BLOCK OR) — decisão delegada ao PLAN (M-03): adotar `TYPE_WRITE OR (status-only AND TYPE_BLOCK)`, sem endpoint extra.
  - Magic-bytes DOCX/TXT pode não ficar pronto — fallback allowlist `{pdf,png,jpg}` (SPEC §4 H-1).
  - Quota tenant contador derivado `contents.size_bytes` — P2, fora MVP (debt registrado).
  - `contents`/`document_versions` sem `updated_at` — exceção BaseEntity documentada (M-07).
- **Assumptions**: NNN `V20260910` livre (colisão checada S-01); rate-limit upload segue padrão identity in-memory (S-02); CompanyContext dono `commons` (S-04/A-01); broker/outbox F2 noop V1 (A-06).

## 2. Technical Strategy
### 2.1 Backend Strategy
- **Framework**: Java 21 + Spring Boot 4.1.1, monólito modular (padrão company/identity).
- **Pattern**: DDD + Hexagonal leve: `api/` puro (domain/VO/port/service), `impl/` JPA + adapters, `web/internal/v1` controllers + DTOs + mappers manuais. Sem Lombok, sem field @Autowired, sem MapStruct.
- **Ports**: `ContentStorage` (adapter local V1), `DocumentTypeValidator` (interface em `document/api/port`, impl em `metadata/impl/adapter`), `MalwareScanner` noop V1 (M-1), `DomainEventPublisher` noop/log V1.

### 2.2 Frontend Strategy
- **Framework**: Vue 3.5 + TS + shadcn-vue + Tailwind + Pinia + vee-validate/zod + vue-i18n. Sem Vuetify, sem axios direto (usar `http` de `@/lib/axios`).
- **Modules**: `src/modules/documents/{model,service,store,pages,components}` + `src/modules/types/...`. Rotas lazy, guards por permissão, i18n zero literal (`documents.*`, `types.*` pt-BR + en-US).

### 2.3 Infrastructure Strategy
- **DB**: PostgreSQL LTS + Flyway (`V20260910001` metadata → `V20260910002` document, locations nessa ordem). `ddl-auto=none`.
- **Storage**: filesystem local `${atlas.storage.local-path}/{companyId}/{hh}/{hash}` V1, `storage_key` opaco compatível S3.
- **CI**: `mvn clean install -Dintegration.test.skip=false -Pintegration` + `npm run test:run && npm run build` + SchemaAlignmentTest gate antes de IT/boot.

## 3. Architecture Realization & Constraint Mapping
| SPEC Ref | Constraint | Enforcement Point | Failure Mode | Strategy |
|----------|------------|-------------------|--------------|----------|
| DOC-001/A-01 | TenantResolver dono commons, api/ sem contexto | `commons/api` port + `commons/impl` filter; `api/` recebe companyId explícito | impl→impl, contexto em controller | S-04 cria port + move leitura p/ impl/web |
| DOC-002/RN-02 | VERSION imutável, soft-delete deleted_at | domain + DDL (sem endpoint U/D version; D5 SET deleted_at) | histórico reescrito | BE-03/BE-09 + BE-02/BE-08 CHECKs |
| DOC-003/RN-03 | Dedup SHA-256 por tenant, ref_count | service tx + PK(company,hash) | cross-tenant oracle, ref perdida | BE-09 streaming hash + IT dedup |
| DOC-004/RN-04 | Snapshot JSONB, valida só escrita | validator port + `@JdbcTypeCode(JSON)` | leitura histórica quebra | BE-10 adapter + IT METADATA_INVALID |
| DOC-005 | Streaming, sem byte[] integral, 25MB cap | controller InputStream + multipart props + service stream | OOM, 413 errado | M-04: props 25/26MB, zero getBytes() |
| DOC-007/RN-09 | RBAC 15 endpoints, cross→404 | `@HasPermission` + specs tenant + handler | 403 vaza existência | BE-04/BE-11 + IT 403 matriz por endpoint |
| §4 H-1 | Allowlist + magic-bytes 5 tipos | impl validator (PDF/PNG/JPEG/DOCX/TXT) | exe renomeado passa | S-03 spike + BE-09 + IT 415 |
| §4 H-2 | Rate upload 5/min 429+Retry-After, quota P2 | limiter user+tenant D1/D7; contador derivado P2 | DoS upload | S-02 spike + BE-11 + IT 429 |
| §4 M-2/L-1 | ETag/304 + no-store + audit DOWNLOAD | D11 headers + SLF4J | cache privado vaza | BE-11 + IT 304 |
| §5 A-04 | current FK DEFERRABLE + ordem tx fixa | DDL + `@Transactional(REQUIRED)` INSERT NULL→version→UPDATE | current órfão | BE-08 DDL + BE-09 ordem fixa |
| §5 A-06 | idempotencyKey determinística sem clock | producer função pura (id+v/schema-hash) | retry duplica | BE-09/BE-03 keys + VAL-01 |
| §7 RN-06/07 | code UPPER_SNAKE imutável; machine DRAFT→PUBLISHED→ARCHIVED | CHECK+UNIQUE+domain transition() | transição ilegal aceita | BE-03/BE-09 + IT 422/409 |
| §9 M-06/cap100 | @Valid espelho zod; size clamp 100 nunca 400 | Bean + Pageable clamp + zod | 400 em size=500 (D1) | BE-04/BE-11 + FE-02 + IT clamp |
| §9 M-05 | Disposition RFC5987 + sanitize | D11 filename* + strip path | header injection | BE-11 + IT filename malicioso |
| §9 M-02/M-08 | Handler dono commons + TENANT_SUSPENDED 422 | commons GlobalExceptionHandler + ErrorCode enum | 500 em suspenso | S-04 + BE-04 + IT BLOCKED→422 |

## 4. Module & Code Structure
| Module | Responsibilities | Boundaries |
|--------|------------------|------------|
| `metadata/api` | DocumentType, TypeCode/TypeSchema VOs, DocumentTypeService, exceptions | só commons/api; sem infra |
| `metadata/impl` | DocumentTypeEntity, repos, *ServiceImpl, adapter MetadataDocumentTypeValidator | → metadata/api + document/api(port) |
| `metadata/dbupdate` | V20260910001 create_metadata | flyway location 005 |
| `metadata/web` | DocumentTypeControllerV1 + DTOs + mappers internal/v1 | → metadata/api |
| `document/api` | Document/Version/ContentInfo, Title VO, port ContentStorage/DocumentTypeValidator/MalwareScanner, services, converters | só commons/api (+port p/ metadata) |
| `document/impl` | 3 entities, repos, *ServiceImpl, LocalFileSystemContentStorage, NoOpMalwareScanner | → document/api + metadata/api(port impl) |
| `document/dbupdate` | V20260910002 create_document | flyway location 006, após 005 |
| `document/web` | DocumentControllerV1 + DocumentVersionControllerV1 + DTOs + mappers | → document/api |
| `commons/api` | TenantResolver/CompanyContextPort, TenantSuspendedException(422), ErrorCode+=TENANT_SUSPENDED | shared kernel |
| `commons/impl` | CompanyContext ThreadLocal + Filter global, handler 429/TENANT_SUSPENDED | — |
| `bootstrap` | +8 módulos, flyway locations += metadata,document (ordem), multipart 25/26MB | agrega tudo |
| `frontend documents/types` | list/form/upload/versions/types-admin + stores + i18n | http `/api/internal/v1/*` |

## 5. Risks & Complexity Analysis
- **🔥 CRITICAL: Cross-tenant leak** — Mitigação: CompanyContext central + specs + IT cross→404 por endpoint.
- **🔥 CRITICAL: OOM upload** — Mitigação: streaming obrigatório, IT 30MB→413, nenhum getBytes().
- **HIGH: Magic-bytes DOCX/TXT incompleto** — Mitigação: fallback allowlist reduzida, decisão explícita S-03.
- **HIGH: MAX+1 race** — Mitigação: UNIQUE(document,version) + retry 1x, IT concorrência.
- **MED: T3 permission OR complexo** — Mitigação: IT matriz 403 (write sem block, block sem write, status-only vs full).
- **MED: Filesystem fora backup PG** — Débito P2 documentado (S3 F2). Offboard files órfãos P2 + ContentCleanupJob manual V1 (L-2).
- **LOW: Quota/MalwareScan F2** — Ports criados agora (MalwareScanner noop), contador quota P2 registrado.

## 6. Implementation Phases & Dependencies
### Phase 0 — Spikes (S-01..S-04, sem src, só decisão registrada)
- Scope: NNN collision, limiter reuse, magic-bytes lib + fallback, TenantResolver ownership + T3 decision. Bloqueia tudo (T0).
### Phase 1 — BE metadata 005 (BE-01..BE-06)
- Depends: S-01..S-04. Scaffold → migration → domain → controllers → unit → IT.
### Phase 2 — BE document 006 (BE-07..BE-13)
- Depends: Phase 1 (BE-02 migration order + BE-10 validator precisa metadata). Scaffold → migration → domain → storage adapter → controllers → unit → IT.
### Phase 3 — FE (FE-01..FE-03)
- Depends: BE controllers (contratos §9). Tipos → docs+upload → versions/guards. Mock via contratos até BE pronto.
### Phase 4 — VAL (VAL-01..VAL-02)
- Depends: tudo. Suite + E2E greenfield.

## 7. Critical Execution Path
S-01 → S-04 → BE-01 → BE-02 → BE-03 → BE-07 → BE-08 → BE-09 → BE-10 → BE-11 → VAL-01 → VAL-02

## 8. Atomic Task Breakdown & Execution Graph
### Spikes Phase 0
- **[S-01]** [ ] Checar NNN V20260910 sem colisão + ordem 005→006
  - Depends: None | Layer: Infra | Artifact: spike note | Enforcement: flyway locations ordem | Ref: §5 DDL pins | Detail: `flyway_schema_history` + `ls dbupdate`
- **[S-02]** [ ] Spike rate-limiter: reusar padrão identity 10/min p/ upload 5/min user+tenant + Retry-After
  - Depends: S-01 | Layer: Infra | Artifact: spike note | Enforcement: 429 RATE_LIMITED | Ref: §4 H-2 | Detail: in-memory vs filter, header Retry-After
- **[S-03]** [ ] Spike magic-bytes: lib/algoritmo 5 tipos + fallback allowlist reduzida
  - Depends: S-01 | Layer: Infra | Artifact: spike note | Enforcement: 415 UNSUPPORTED_MEDIA | Ref: §4 H-1 | Detail: assinaturas PDF/PNG/JPEG/ZIP+Content_Types/TXT-UTF8-NUL
- **[S-04]** [ ] Spike TenantResolver: port commons/api + Filter commons/impl + decisão T3 (OR vs PATCH)
  - Depends: S-01 | Layer: Infra | Artifact: spike note + ErrorCode.TENANT_SUSPENDED | Enforcement: A-01/M-02/M-03/M-08 | Ref: DOC-001 | Detail: ThreadLocal, nunca company/impl dono
### BE metadata 005
- **[BE-01]** [ ] Scaffold metadata 4 módulos + bootstrap aggregate
  - Depends: S-01,S-04 | Layer: Infra | Artifact: poms 4 módulos | Ref: §9 módulos | Detail: reactor order dependencies→commons→metadata-*
- **[BE-02]** [ ] Migration V20260910001 create_metadata
  - Depends: BE-01 | Layer: Data | Artifact: V20260910001__create_metadata.sql | Ref: M-01 | Detail: types + UNIQUE(company,code) + CHECKs
- **[BE-03]** [ ] Domain metadata: DocumentType/TypeCode/TypeSchema + service + exceptions
  - Depends: BE-02 | Layer: Domain | Artifact: api domain/vo/service | Ref: RN-06 | Detail: NFD→UPPER_SNAKE, schema validation, code imutável
- **[BE-04]** [ ] Controllers T1-T4 + DTOs/mappers + @HasPermission + handler wiring
  - Depends: BE-03 | Layer: Interface | Artifact: DocumentTypeControllerV1 | Ref: M-03/M-06 | Detail: T3 OR logic, @Valid, clamp 100
- **[BE-05]** [ ] Unit metadata (service ≥80%, domain ≥90%)
  - Depends: BE-03 | Layer: Test | Artifact: *ServiceImplTest + VO tests | Ref: §9 Test Strategy | Detail: JUnit5+Mockito+AssertJ, fakes, converters via of()
- **[BE-06]** [ ] IT metadata (T1-T4 + 401/403/cross-404/clamp/TYPE_IN_USE)
  - Depends: BE-04 | Layer: Integration | Artifact: DocumentTypeControllerIT | Ref: RN-01/09 | Detail: Testcontainers PG16, DatabaseCleaner, MockMvc
### BE document 006
- **[BE-07]** [ ] Scaffold document 4 módulos + bootstrap aggregate
  - Depends: BE-01 | Layer: Infra | Artifact: poms 4 módulos | Ref: §9 módulos | Detail: api→metadata/api port only
- **[BE-08]** [ ] Migration V20260910002 create_document
  - Depends: BE-02,BE-07 | Layer: Data | Artifact: V20260910002__create_document.sql | Ref: M-01/A-04/A-05 | Detail: 3 tabelas, PK(company,hash), FK DEFERRABLE, deleted_at
- **[BE-09]** [ ] Domain document: Document/Version/ContentInfo/Title + services + machine + dedup hash streaming
  - Depends: BE-08 | Layer: Domain | Artifact: api+impl services | Ref: DOC-002/003/004, RN-02/03/04/07 | Detail: MAX+1 retry, ref_count tx, ordem tx fixa, transition()
- **[BE-10]** [ ] Adapters: LocalFileSystemContentStorage + MetadataDocumentTypeValidator + NoOpMalwareScanner + events noop
  - Depends: BE-09,BE-03 | Layer: Infra | Artifact: infra/storage + adapter | Ref: DOC-005/006, M-1 | Detail: layout {company}/{hh}/{hash}, InputStream/Resource, keys determinísticas A-06
- **[BE-11]** [ ] Controllers D1-D11 + DTOs/mappers + multipart/ETag/Disposition/429 wiring
  - Depends: BE-10 | Layer: Interface | Artifact: DocumentControllerV1 + DocumentVersionControllerV1 | Ref: M-04/M-05/M-06 | Detail: streaming, clamp, 304, sanitize filename*, 5/min limiter
- **[BE-12]** [ ] Unit document (service ≥80%, domain ≥90%)
  - Depends: BE-09 | Layer: Test | Artifact: *ServiceImplTest + machine/dedup/restore tests | Ref: §9 | Detail: mocks ContentStorage/Validator/Scanner
- **[BE-13]** [ ] IT document (11 endpoints × tabela erros + dedup + restore + soft-delete + 413/415/429/304)
  - Depends: BE-11 | Layer: Integration | Artifact: DocumentControllerIT + VersionIT | Ref: BDD-01..10 | Detail: Testcontainers, DatabaseCleaner, bytes igualdade
### FE
- **[FE-01]** [ ] Módulo types: model/service/store/pages/components + i18n types.*
  - Depends: BE-04 | Layer: Frontend | Artifact: src/modules/types/* | Ref: §10 Types admin | Detail: schema builder, delete confirm documentCount
- **[FE-02]** [ ] Módulo documents: list + form dinâmico + UploadZone
  - Depends: BE-11,FE-01 | Layer: Frontend | Artifact: src/modules/documents/* (list/form/upload) | Ref: §10 + M-06/M-09 | Detail: BaseSearchFilter+BaseDataTable, zod espelho, debounce, deduped flag
- **[FE-03]** [ ] Detail + VersionsDrawer + routes/guards + i18n documents.*
  - Depends: FE-02 | Layer: Frontend | Artifact: detail/drawer/routes | Ref: M-09 | Detail: Sheet 480px, guards 403 view, a11y, dark, 1280+375
### VAL
- **[VAL-01]** [ ] Suite: SchemaAlignment + mvn clean install + frontend build/test
  - Depends: BE-06,BE-13,FE-03 | Layer: Test | Artifact: harness report | Ref: H1/H2 | Detail: 0 falhas, M-07 exceção documentada
- **[VAL-02]** [ ] E2E greenfield wipe + recadastro UI (tipo→doc→publish→v2→restore→download→clamp→403/404)
  - Depends: VAL-01 | Layer: Test | Artifact: screenshots + network/console | Ref: H3/H4 | Detail: DevTools 0 err, i18n, a11y, processos free

## 9. Event Implementation Mapping (MANDATORY)
| Event Name | Producer | Outbox | Broker | Consumer |
|------------|----------|--------|--------|----------|
| DocumentCreated | BE-10 (noop/log, key `doc:{id}:v1`) | N/A F2 outbox (justificado §6) | N/A F2 RabbitMQ | N/A F2 audit/search |
| VersionCreated | BE-10 (key `doc:{id}:v{N}`) | N/A F2 | N/A F2 | N/A F2 search/ocr |
| StatusChanged | BE-09 (key `doc:{id}:status:{to}:v{N}`) | N/A F2 | N/A F2 | N/A F2 audit |
| TypeCreated | BE-03 (key `type:{id}:schema:{hash8}`) | N/A F2 | N/A F2 | N/A F2 audit |
| TypeChanged | BE-03 (mesma key fn) | N/A F2 | N/A F2 | N/A F2 audit |
| ContentProcessingRequested F2 | BE-10 producer tipado, sem consumer V1 | N/A F2 | N/A F2 | N/A F2 OCR |
| DocumentIndexed F2 | BE-10 producer tipado, sem consumer V1 | N/A F2 | N/A F2 | N/A F2 Solr |

## 10. Execution Readiness Checklist
- [x] Dependencies sem ciclo (grafo §8; T0=S-01..S-04 bloqueia resto).
- [x] Eventos com 4-task mapping (V1 producer + N/A F2 justificado, keys A-06).
- [x] Testing tasks explícitas (BE-05/06/12/13 + VAL-01/02; tenant isolation + failure modes + idempotency keys).
- [x] Infra bootstrap first (S-* + BE-01/BE-07 + migrations antes de domain).
- [x] Critical path só fluxo core (§7).

### plan-gate (10/10)
- [x] Traceability 1:1 (RF14/RN9/BDD10/ADRs7 → §3/§8). [x] Constraint mapping (§3). [x] Infra first (§6 Ph0-1).
- [x] Execution graph camadas (§8). [x] Critical path (§7). [x] 4-task lifecycle (§9, N/A justificado).
- [x] Tenant isolation IT (BE-06/13). [x] Failure mode tests (413/415/422/429/409/304 por task). [x] Idempotency validation (keys A-06 em BE-03/09/10 + VAL-01).
- [x] M-01..M-09 todos endereçados (§3 + tasks correspondentes).
