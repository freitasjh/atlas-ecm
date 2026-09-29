# Execution Backlog: Document Management MVP

## 1. Traceability Context
- **Source SPEC**: `.spec/backend/document-management/SPEC.md` (RF14/RN9/BDD10/ADRs7/15 endpoints/9 AC M-01..M-09)
- **Source PLAN**: `.spec/backend/document-management/PLAN.md` (22 tasks: S×4 + BE×13 + FE×3 + VAL×2)
- **Goal**: Tickets TDD-ready atômicos (<2h), BDD 3 cenários cada, paths físicos exatos. Sem src nesta fase.
- **Conventions**: Sem Lombok / sem field @Autowired / sem MapStruct / sem `@WebMvcTest` / sem H2 / sem `MockMvcBuilders.standaloneSetup` / sem `deleteAll()` (usar `DatabaseCleaner.reset()`) / sem Vuetify / sem axios direto / i18n zero literal / paginação cap 100 clamp / streaming sem `getBytes()`.

## 2. Sprint Summary
| Phase | Task ID | Type | Priority | Risk | Complexity | Status |
|-------|---------|------|----------|------|------------|--------|
| Ph0 spike | S-01 | Infra | P0 | Low | 1 | Todo |
| Ph0 spike | S-02 | Infra | P0 | Med | 1 | Todo |
| Ph0 spike | S-03 | Infra | P0 | Med | 1 | Todo |
| Ph0 spike | S-04 | Infra | P0 | High | 2 | Todo |
| Ph1 meta | BE-01 | Infra | P0 | Low | 1 | Todo |
| Ph1 meta | BE-02 | Data | P0 | Med | 1 | Todo |
| Ph1 meta | BE-03 | Domain | P0 | Med | 2 | Todo |
| Ph1 meta | BE-04 | API | P0 | Med | 2 | Todo |
| Ph1 meta | BE-05 | Test | P0 | Low | 2 | Todo |
| Ph1 meta | BE-06 | Test | P0 | Med | 2 | Todo |
| Ph2 doc | BE-07 | Infra | P0 | Low | 1 | Todo |
| Ph2 doc | BE-08 | Data | P0 | High | 2 | Todo |
| Ph2 doc | BE-09 | Domain | P0 | High | 2 | Todo |
| Ph2 doc | BE-10 | Infra | P0 | High | 2 | Todo |
| Ph2 doc | BE-11 | API | P0 | High | 2 | Todo |
| Ph2 doc | BE-12 | Test | P0 | Med | 2 | Todo |
| Ph2 doc | BE-13 | Test | P0 | High | 2 | Todo |
| Ph3 FE | FE-01 | Frontend | P1 | Med | 2 | Todo |
| Ph3 FE | FE-02 | Frontend | P1 | Med | 2 | Todo |
| Ph3 FE | FE-03 | Frontend | P1 | Med | 2 | Todo |
| Ph4 VAL | VAL-01 | Test | P0 | Med | 2 | Todo |
| Ph4 VAL | VAL-02 | Test | P1 | Med | 2 | Todo |

## 3. Dependency Graph
```mermaid
graph TD
    S01[S-01] --> S02[S-02]
    S01 --> S03[S-03]
    S01 --> S04[S-04]
    S01 --> BE01[BE-01]
    S04 --> BE01
    BE01 --> BE02[BE-02]
    BE02 --> BE03[BE-03]
    BE03 --> BE04[BE-04]
    BE03 --> BE05[BE-05]
    BE04 --> BE06[BE-06]
    BE01 --> BE07[BE-07]
    BE02 --> BE08[BE-08]
    BE07 --> BE08
    BE08 --> BE09[BE-09]
    BE09 --> BE10[BE-10]
    BE03 --> BE10
    BE10 --> BE11[BE-11]
    BE09 --> BE12[BE-12]
    BE11 --> BE13[BE-13]
    BE04 --> FE01[FE-01]
    BE11 --> FE02[FE-02]
    FE01 --> FE02
    FE02 --> FE03[FE-03]
    BE06 --> VAL01[VAL-01]
    BE13 --> VAL01
    FE03 --> VAL01
    VAL01 --> VAL02[VAL-02]
```

---

## 4. Task Backlog

### Task S-01: Checar NNN V20260910 + ordem 005→006
- **Constraint Ref**: §5 DDL pins, M-01 | **Depends on**: None | **Type**: Hard | **Layer**: Infra | **Task Type**: Infra | **Priority**: P0 | **Risk**: Low | **Parallelizable**: No | **Artifact**: spike note §1.1 | **Framework Detail**: Flyway history + ls dbupdate
- **Description**: Confirmar `V20260910001/002` livres vs aplicadas (`...03001/03002/06001/07001/09001`) + locations ordem metadata→document.
- **Domain Impact**: Nenhum; desbloqueia T0.
- **Rule**: locations `classpath:db/migration/metadata` antes de `document`. **Failure**: colisão Flyway trava boot.
- **BDD**: S1 Given history sem V20260910 When validar Then livre+ordem ok. S2 Given colisão When validar Then renomear NNN + nota. S3 Given offboard futuro When wipe Then recreate limpo via Flyway.
- **Steps (TDD)**: [ ] `backend/bootstrap` props locations (doc-only diff) antes de migration. [ ] Registrar resultado em PLAN §1.1 (spike note, sem src).
- **DoD**: [ ] Teste de colisão documentado. [ ] Ordem 005→006 fixada. [ ] Sem TODO.

### Task S-02: Spike rate-limiter upload 5/min + Retry-After
- **Constraint Ref**: §4 H-2 | **Depends on**: S-01 | **Type**: Hard | **Layer**: Infra | **Task Type**: Infra | **Priority**: P0 | **Risk**: Med | **Parallelizable**: Yes | **Artifact**: spike note | **Framework Detail**: reusar padrão identity (in-memory user+tenant, 429 + Retry-After)
- **Description**: Decidir reuse do limiter identity 10/min para D1/D7 5/min por user+tenant.
- **Domain Impact**: D1/D7 429 RATE_LIMITED.
- **Rule**: 429 com `Retry-After` header+corpo. **Failure**: DoS upload sem throttle.
- **BDD**: S1 Given 5 uploads/min When 6º Then 429+Retry-After. S2 Given outro tenant When mesmo user Then bucket separado. S3 Given janela expira When retry Then 201.
- **Steps**: [ ] Ler limiter identity (read-only). [ ] Escrever decisão (filtro/interceptor + chaves) em PLAN (sem src).
- **DoD**: [ ] Reuse confirmado. [ ] Header/corpo Retry-After definido.

### Task S-03: Spike magic-bytes 5 tipos + fallback
- **Constraint Ref**: §4 H-1 | **Depends on**: S-01 | **Type**: Hard | **Layer**: Infra | **Task Type**: Infra | **Priority**: P0 | **Risk**: Med | **Parallelizable**: Yes | **Artifact**: spike note | **Framework Detail**: assinaturas PDF/PNG/JPEG/ZIP+Content_Types/TXT-UTF8-NUL, sem lib pesada
- **Description**: Definir validador magic-bytes em impl + fallback allowlist `{pdf,png,jpg}` se docx/txt não pronto.
- **Domain Impact**: 415 UNSUPPORTED_MEDIA.
- **Rule**: `exe→pdf` = 415. **Failure**: malware mascarado passa.
- **BDD**: S1 Given `%PDF` When upload Then 201. S2 Given exe renomeado pdf When upload Then 415. S3 Given docx sem validador pronto When fallback Then allowlist reduzida explícita.
- **Steps**: [ ] Mapear assinaturas (tabela). [ ] Registrar fallback explícito (sem silencioso).
- **DoD**: [ ] 5 assinaturas tabeladas. [ ] Fallback decidido.

### Task S-04: Spike TenantResolver commons + T3 decision + TENANT_SUSPENDED
- **Constraint Ref**: DOC-001/A-01, M-02/M-03/M-08 | **Depends on**: S-01 | **Type**: Hard | **Layer**: Infra | **Task Type**: Infra | **Priority**: P0 | **Risk**: High | **Parallelizable**: No | **Artifact**: `commons/api` port + ErrorCode | **Framework Detail**: ThreadLocal + Filter global em commons/impl; T3 OR
- **Description**: Port `TenantResolver/CompanyContextPort` em commons/api; Filter em commons/impl; `TenantSuspendedException(422)` + `ErrorCode.TENANT_SUSPENDED`; decisão T3 = `TYPE_WRITE OR (status-only AND TYPE_BLOCK)`.
- **Domain Impact**: Todo endpoint tenant-scoped; D6 BLOCKED→422.
- **Rule**: NUNCA company/impl dono; api/ recebe companyId explícito. **Failure**: impl→impl, contexto em controller.
- **BDD**: S1 Given JWT companyId When request Then contexto resolvido. S2 Given company BLOCKED + D6 When PATCH Then 422 TENANT_SUSPENDED. S3 Given T3 status-only + só TYPE_BLOCK When PUT Then 200; full-schema sem TYPE_WRITE Then 403.
- **Steps**: [ ] Teste contrato port (TDD FIRST, `commons/api/src/test`). [ ] Port + exception + enum (sem Filter impl nesta fase — só contrato).
- **DoD**: [ ] Port testado antes. [ ] T3 OR fixada. [ ] M-02/M-08 endereçados.

### Task BE-01: Scaffold metadata 4 módulos + bootstrap
- **Constraint Ref**: §9 módulos | **Depends on**: S-01,S-04 | **Type**: Hard | **Layer**: Infrastructure | **Task Type**: Infra | **Priority**: P0 | **Risk**: Low | **Parallelizable**: No | **Artifact**: `backend/metadata/{api,impl,dbupdate,web}/pom.xml` + bootstrap deps | **Framework Detail**: reactor `dependencies→commons→metadata-api→impl→dbupdate→web→bootstrap`
- **Description**: Criar 4 poms metadata + agregar no bootstrap (sem locations ainda — BE-02).
- **BDD**: S1 Given reactor When `mvn validate` Then 4 módulos resolvem. S2 Given bootstrap sem metadata When compile Then falha (prova wiring). S3 Given ordem errada When build Then erro dependência.
- **Steps**: [ ] `mvn validate -pl metadata/api -am` (teste de wiring FIRST). [ ] Poms + parent/reactor + bootstrap aggregate.
- **DoD**: [ ] `mvn validate` verde. [ ] Packages `br.com.fusionlf.ecm.metadata.{api,impl,web}`.

### Task BE-02: Migration V20260910001 create_metadata
- **Constraint Ref**: M-01, RN-06 | **Depends on**: BE-01 | **Type**: Hard | **Layer**: Data | **Task Type**: Infra | **Priority**: P0 | **Risk**: Med | **Parallelizable**: No | **Artifact**: `backend/metadata/dbupdate/src/main/resources/db/migration/metadata/V20260910001__create_metadata.sql` | **Framework Detail**: Flyway, IF NOT EXISTS, tenant_id FK+índice
- **Description**: `document_types` + UNIQUE(company,code) + CHECKs status/code.
- **BDD**: S1 Given migrate When validar Then tabela+constraints ok. S2 Given code duplicado tenant When insert Then 409 base. S3 Given code minúsculo When insert Then CHECK falha.
- **Steps**: [ ] SchemaAlignment expectation (lista colunas FIRST). [ ] SQL + locations += metadata (ordem 005).
- **DoD**: [ ] `flyway:validate` verde. [ ] Colunas ≡ §5 ERD types.

### Task BE-03: Domain metadata (Type + VOs + service + keys)
- **Constraint Ref**: RN-06, A-06 | **Depends on**: BE-02 | **Type**: Hard | **Layer**: Domain | **Task Type**: Domain | **Priority**: P0 | **Risk**: Med | **Parallelizable**: No | **Artifact**: `metadata/api/.../domain/DocumentType, vo/TypeCode, vo/TypeSchema, service/DocumentTypeService, exceptions/*` | **Framework Detail**: records + compact validation, `of()`, enums próprios
- **Description**: TypeCode NFD→UPPER_SNAKE imutável; TypeSchema fields key/type/required/options; service CRUD; key `type:{id}:schema:{hash8}`.
- **BDD**: S1 Given schema válido When create Then 201 + key determinística. S2 Given code `contrato-x` When normalizar Then `CONTRATO_X`. S3 Given PUT code divergente When update Then 400 IMMUTABLE_FIELD; retry mesmo input Then mesma key.
- **Steps**: [ ] `TypeCodeTest/TypeSchemaTest` (TDD FIRST, domain ≥90%). [ ] VOs + domain + service iface + exceptions.
- **DoD**: [ ] Domain coverage ≥90%. [ ] Nenhum import infra em api/.

### Task BE-04: Controllers T1-T4 + DTOs/mappers + RBAC
- **Constraint Ref**: M-03/M-06, RN-09 | **Depends on**: BE-03 | **Type**: Hard | **Layer**: Interface | **Task Type**: API | **Priority**: P0 | **Risk**: Med | **Parallelizable**: No | **Artifact**: `metadata/web/.../internal/v1/controller/DocumentTypeControllerV1, dto/DocumentTypeSaveDTO+ResponseDTO, mapper/` | **Framework Detail**: `@HasPermission(TYPE_*)`, `@Valid`, clamp 100, T3 OR
- **Description**: T1 POST 201 / T2 filter 200 clamp / T3 PUT 200 (OR) / T4 DELETE 204-409; handler commons.
- **BDD**: S1 Given admin When T1 válido Then 201. S2 Given size=500 When T2 Then 200/100 itens. S3 Given delete tipo em uso When T4 Then 409 TYPE_IN_USE+documentCount; sem token Then 401; sem perm Then 403.
- **Steps**: [ ] IT skeleton T1-T4 (TDD FIRST, vai em BE-06; aqui só contrato). [ ] Controller + DTOs + mappers (`of()`, construtor privado).
- **DoD**: [ ] 4 endpoints mapeados §9. [ ] @Valid + @HasPermission nos 4 incl. GET.

### Task BE-05: Unit metadata
- **Constraint Ref**: §9 Test Strategy (80/90) | **Depends on**: BE-03 | **Type**: Soft | **Layer**: Test | **Task Type**: Test | **Priority**: P0 | **Risk**: Low | **Parallelizable**: Yes | **Artifact**: `metadata/impl/src/test/.../service/*Test + fake/` | **Framework Detail**: JUnit5+Mockito+AssertJ, fakes, converters via of(), sem Spring
- **Description**: Service happy + TYPE_CODE_EXISTS + SCHEMA_INVALID + IMMUTABLE_FIELD + TYPE_IN_USE count; VOs; converters.
- **BDD**: S1 Given duplicado When create Then TYPE_CODE_EXISTS. S2 Given schema sem fields When create Then SCHEMA_INVALID. S3 Given tipo em uso When delete Then TYPE_IN_USE.
- **Steps**: [ ] `DocumentTypeServiceImplTest` FIRST. [ ] Impl + fakes (só teste nesta task; impl src vai na execução — ordem TDD).
- **DoD**: [ ] Service ≥80%, domain ≥90%. [ ] Zero @SpringBootTest.

### Task BE-06: IT metadata
- **Constraint Ref**: RN-01/09, BDD-08/09/10 | **Depends on**: BE-04 | **Type**: Hard | **Layer**: Integration | **Task Type**: Test | **Priority**: P0 | **Risk**: Med | **Parallelizable**: No | **Artifact**: `backend/integration-test/.../metadata/DocumentTypeControllerIT` (ou bootstrap/src/test até harness) | **Framework Detail**: RANDOM_PORT+MockMvc, PG16 Testcontainers, DatabaseCleaner.reset(), JwtTestHelper
- **Description**: T1-T4 × (2xx + 400/409/422 + 401/403 + cross-404 + clamp).
- **BDD**: S1 Given 2 tenants When GET id alheio Then 404. S2 Given size=500 Then 200/100. S3 Given sem perm When T1 Then 403 errorCode.
- **Steps**: [ ] `DocumentTypeControllerIT` FIRST (red). [ ] Seed via TestUserFactory/TestTenantFactory.
- **DoD**: [ ] 4 endpoints × matriz verde. [ ] Sem H2/standaloneSetup/deleteAll.

### Task BE-07: Scaffold document 4 módulos + bootstrap
- **Constraint Ref**: §9 módulos, A-02 | **Depends on**: BE-01 | **Type**: Hard | **Layer**: Infrastructure | **Task Type**: Infra | **Priority**: P0 | **Risk**: Low | **Parallelizable**: No | **Artifact**: `backend/document/{api,impl,dbupdate,web}/pom.xml` | **Framework Detail**: document/api→metadata/api (port only, zero impl→impl)
- **Description**: 4 poms document + bootstrap aggregate.
- **BDD**: S1 Given reactor When validate Then resolve. S2 Given import metadata/impl When compile Then falha (boundary). S3 Given bootstrap sem document Then 404 (prova).
- **Steps**: [ ] `mvn validate` FIRST. [ ] Poms + aggregate.
- **DoD**: [ ] Build reactor verde. [ ] Boundary port-only.

### Task BE-08: Migration V20260910002 create_document
- **Constraint Ref**: M-01/A-04/A-05 | **Depends on**: BE-02,BE-07 | **Type**: Hard | **Layer**: Data | **Task Type**: Infra | **Priority**: P0 | **Risk**: High | **Parallelizable**: No | **Artifact**: `backend/document/dbupdate/.../db/migration/document/V20260910002__create_document.sql` | **Framework Detail**: PK(company,hash), FK DEFERRABLE, deleted_at, UNIQUE(doc,version)
- **Description**: documents + contents + versions + índices + CHECKs status/version.
- **BDD**: S1 Given migrate ordem 005→006 Then FK ok. S2 Given ordem inversa Then falha FK (prova). S3 Given version duplicada Then UNIQUE viola.
- **Steps**: [ ] Expectation colunas incl. current_version_id/deleted_at/metadata_json FIRST. [ ] SQL + locations += document.
- **DoD**: [ ] Ordem 005→006. [ ] SchemaAlignment pronto p/ VAL-01.

### Task BE-09: Domain document (services + machine + dedup)
- **Constraint Ref**: DOC-002/003/004, RN-02/03/04/07, A-04 | **Depends on**: BE-08 | **Type**: Hard | **Layer**: Domain | **Task Type**: Domain | **Priority**: P0 | **Risk**: High | **Parallelizable**: No | **Artifact**: `document/api/.../domain/{Document,DocumentVersion,ContentInfo}, vo/DocumentTitle, service/{DocumentService,DocumentVersionService}, converter/*` + impl entities/repos/services | **Framework Detail**: transition(), MAX+1+retry, SHA-256 streaming, ref_count tx, ordem tx fixa
- **Description**: Title 2..200; machine DRAFT→PUBLISHED→ARCHIVED terminal; dedup tenant; snapshot; delete→deleted_at + ref_count--.
- **BDD**: S1 Given PDF 1MB When D1 Then v1+hash (BDD-02). S2 Given PUBLISHED→DRAFT When status Then 422 (BDD-04); ARCHIVED+version Then ARCHIVED_IMMUTABLE. S3 Given 2 uploads concorrentes When version Then denso sem buraco (retry 1x).
- **Steps**: [ ] `DocumentServiceImplTest` machine/dedup/restore FIRST (domain ≥90%). [ ] Domain + services (controllers em BE-11).
- **DoD**: [ ] Machine + dedup + restore-copia-hash. [ ] api/ zero nio/aws.

### Task BE-10: Adapters storage + validator + noop scan + events
- **Constraint Ref**: DOC-005/006, M-1, A-02/A-06 | **Depends on**: BE-09,BE-03 | **Type**: Hard | **Layer**: Infra | **Task Type**: Infra | **Priority**: P0 | **Risk**: High | **Parallelizable**: No | **Artifact**: `document/impl/.../infra/storage/LocalFileSystemContentStorage, adapter/MetadataDocumentTypeValidator(em metadata/impl/adapter), NoOpMalwareScanner, events+publisher noop` | **Framework Detail**: InputStream/Resource, layout {company}/{hh}/{hash}, storage_key opaco
- **Description**: store/load/exists streaming; validação metadata vs schema; scan noop; publish keys determinísticas.
- **BDD**: S1 Given mesmos bytes 2 docs When upload Then mesmo hash ref_count=2 (BDD-02). S2 Given metadata sem required When D1 com tipo Then 422 METADATA_INVALID (BDD-01). S3 Given retry mesmo input When publish Then mesma key (sem clock).
- **Steps**: [ ] Adapter contract tests FIRST (mock ContentStorage/Validator). [ ] Adapters + events tipados (DocumentCreated/VersionCreated/StatusChanged + F2 tipados sem consumer).
- **DoD**: [ ] Streaming sem byte[] integral. [ ] A-02 (impl em metadata) + A-06 respeitados.

### Task BE-11: Controllers D1-D11 + multipart/ETag/429
- **Constraint Ref**: M-04/M-05/M-06, H-2, M-2/L-1 | **Depends on**: BE-10 | **Type**: Hard | **Layer**: Interface | **Task Type**: API | **Priority**: P0 | **Risk**: High | **Parallelizable**: No | **Artifact**: `document/web/.../internal/v1/controller/{DocumentControllerV1,DocumentVersionControllerV1}, dto/*, mapper/*` + bootstrap multipart props | **Framework Detail**: InputStream params, 25/26MB, Disposition RFC5987+sanitize, ETag/304, no-store, limiter 5/min, clamp 100
- **Description**: 11 endpoints §9 + error codes + audit DOWNLOAD log.
- **BDD**: S1 Given 30MB When D1 Then 413 FILE_TOO_LARGE (BDD-03). S2 Given If-None-Match=hash When D11 Then 304 sem bytes. S3 Given 6º upload/min When D7 Then 429 RATE_LIMITED+Retry-After; filename `../../x` Then sanitizado.
- **Steps**: [ ] IT skeleton D1-D11 FIRST (vai em BE-13). [ ] Controllers + DTOs + mappers + props.
- **DoD**: [ ] 11 endpoints + @HasPermission incl. GETs. [ ] Zero getBytes().

### Task BE-12: Unit document
- **Constraint Ref**: §9 (80/90) | **Depends on**: BE-09 | **Type**: Soft | **Layer**: Test | **Task Type**: Test | **Priority**: P0 | **Risk**: Med | **Parallelizable**: Yes | **Artifact**: `document/impl/src/test/.../service/*Test + fake/` | **Framework Detail**: mocks Storage/Validator/Scanner, JUnit5+Mockito+AssertJ
- **Description**: happy + machine ilegal + dedup reuse + restore copia + TYPE validation + MAX+1 retry + TENANT_SUSPENDED + quota-path.
- **BDD**: S1 Given restore v1 (N=2) Then v3 mesmo hash (BDD-05). S2 Given company BLOCKED When create Then TENANT_SUSPENDED. S3 Given version race When concorrente Then retry 1x sem dup.
- **Steps**: [ ] Tests FIRST. [ ] Fakes DocumentFake/VersionFake.
- **DoD**: [ ] Service ≥80%, domain ≥90%.

### Task BE-13: IT document (matriz completa)
- **Constraint Ref**: BDD-01..10, RN-01/05/09 | **Depends on**: BE-11 | **Type**: Hard | **Layer**: Integration | **Task Type**: Test | **Priority**: P0 | **Risk**: High | **Parallelizable**: No | **Artifact**: `.../document/DocumentControllerIT + DocumentVersionControllerIT` | **Framework Detail**: Testcontainers PG16, DatabaseCleaner, MockMvc multipart, bytes igualdade
- **Description**: 11 endpoints × (2xx + 400/401/403/404/409/413/415/422/429 + cross-404 + clamp + dedup ref_count + restore N+1 + deleted_at + 304 + DOWNLOAD audit).
- **BDD**: S1 Given re-upload bytes Then deduped hash igual + download v3==v1 (BDD-02/05). S2 Given DELETE PUBLISHED sem force Then 409; com force Then 204 (BDD-07). S3 Given cross-tenant GET Then 404 (BDD-06); size=500 Then 200/100 (BDD-09).
- **Steps**: [ ] ITs FIRST (red). [ ] Multipart real + magic exe→pdf=415 + 30MB=413 + 429 upload + filename malicioso.
- **DoD**: [ ] BDD-01..10 todos cobertos. [ ] Sem H2/standalone/deleteAll.

### Task FE-01: Módulo types (admin)
- **Constraint Ref**: §10 Types + M-09 | **Depends on**: BE-04 | **Type**: Soft | **Layer**: Frontend | **Task Type**: Frontend | **Priority**: P1 | **Risk**: Med | **Parallelizable**: Yes | **Artifact**: `src/modules/types/{model,service,store,pages/TypesListView,components/TypeFormModal}, i18n types.*` | **Framework Detail**: shadcn-vue Table/Dialog, Pinia useTypeStore, http lib, vee-validate+zod
- **Description**: Tabela code mono/status + modal (code só create UPPER_SNAKE hint, schema builder add/remove field) + delete confirm documentCount.
- **BDD**: S1 Given admin When listar Then tabela + badges. S2 Given schema inválido When salvar Then 422→field error+toast. S3 Given tipo em uso When excluir Then 409+count (BDD-08 espelho).
- **Steps**: [ ] `types/*.spec.ts` (Vitest happy-dom) FIRST. [ ] Model/service/store/pages/components + pt-BR/en-US zero literal.
- **DoD**: [ ] Coverage ≥70% novo. [ ] Sem Vuetify/axios direto/literal.

### Task FE-02: Módulo documents list + form + UploadZone
- **Constraint Ref**: §10 + M-06/M-09 | **Depends on**: BE-11,FE-01 | **Type**: Soft | **Layer**: Frontend | **Task Type**: Frontend | **Priority**: P1 | **Risk**: Med | **Parallelizable**: No | **Artifact**: `src/modules/documents/{model,service,store,pages/DocListView+DocumentFormView,components/UploadZone}` | **Framework Detail**: BaseSearchFilter+BaseDataTable, Skeleton/empty/error, debounce 300ms, onUploadProgress, zod espelho title 2..200
- **Description**: Filter q+status+tipo + tabela + form dinâmico schema.fields + upload drag-drop allowlist visível + pré-val 25MB client (server decide).
- **BDD**: S1 Given q When digitar Then debounce + server-side page. S2 Given 30MB When selecionar Then erro client + server 413→toast (BDD-03 espelho). S3 Given metadata sem required When salvar Then 422 METADATA_INVALID→field error (BDD-01 espelho).
- **Steps**: [ ] specs list/form/upload FIRST. [ ] Implementação + i18n documents.fields/errors.
- **DoD**: [ ] Clamp server respeitado. [ ] `deduped` indicado no re-upload.

### Task FE-03: Detail + VersionsDrawer + routes/guards
- **Constraint Ref**: M-09, §10 a11y/vis | **Depends on**: FE-02 | **Type**: Soft | **Layer**: Frontend | **Task Type**: Frontend | **Priority**: P1 | **Risk**: Med | **Parallelizable**: No | **Artifact**: `pages/DocumentDetailView + components/VersionsDrawer + router + guards` | **Framework Detail**: Sheet 480px, timeline desc, lazy routes, 403 view, focus-trap/Esc, dark, 1280+375
- **Description**: Detail + drawer (badge vN+current, hash mono, baixar/restaurar confirm) + nav Conteúdo>Documentos, Admin>Tipos + guards DOCUMENT_READ/TYPE_READ.
- **BDD**: S1 Given restore When confirmar Then 201+toast+bump current (BDD-05 espelho). S2 Given ARCHIVED When abrir drawer Then ações disabled+tooltip. S3 Given sem perm When navegar Then 403 view; Esc fecha drawer.
- **Steps**: [ ] specs detail/drawer/guards FIRST. [ ] Routes + i18n documents.status/title/*.
- **DoD**: [ ] WCAG AA básico. [ ] Zero literal.

### Task VAL-01: Suite completa + SchemaAlignment gate
- **Constraint Ref**: H1/H2, M-07 | **Depends on**: BE-06,BE-13,FE-03 | **Type**: Hard | **Layer**: Test | **Task Type**: Test | **Priority**: P0 | **Risk**: Med | **Parallelizable**: No | **Artifact**: harness report | **Framework Detail**: `mvn clean install -Dintegration.test.skip=false -Pintegration` + `npm run test:run && npm run build`, SchemaAlignmentTest primeiro
- **Description**: Gate coluna×migration (incl. current DEFERRABLE, deleted_at, JSONB @JdbcTypeCode; exceção sem updated_at documentada) + suite 0 falhas.
- **BDD**: S1 Given coluna sem migration When SchemaAlignment Then FAIL (mutação prova). S2 Given suite When rodar Then 0 falhas (H2). S3 Given frontend When build+test Then 0 erros.
- **Steps**: [ ] `mvn test -pl bootstrap -Dtest=SchemaAlignmentTest` FIRST. [ ] Suite completa + relatório H1.
- **DoD**: [ ] 0 falhas/errors/skips não-autorizados. [ ] M-07 exceção registrada.

### Task VAL-02: E2E greenfield wipe + recadastro UI
- **Constraint Ref**: H3/H4 | **Depends on**: VAL-01 | **Type**: Hard | **Layer**: Test | **Task Type**: Test | **Priority**: P1 | **Risk**: Med | **Parallelizable**: No | **Artifact**: `.spec/backend/document-management/harness/step-*.png + report` | **Framework Detail**: Chrome DevTools (network/console/snapshot/screenshot), wipe+Flyway recreate, :8080+:5173, kill após
- **Description**: Fluxo: tipo CONTRATO→doc upload→422 sem required→publish→v2→restore v1=v3→download igualdade→clamp size=500→cross-404→403→i18n→logout; H4 (BaseSearchFilter/Table, loading/empty/error, dark, 1280+375, a11y).
- **BDD**: S1 Given wipe When recadastro Then 12 passos OK + network 0 4xx/5xx + console 0. S2 Given locale en-US When trocar Then zero literal. S3 Given mobile 375 When listar Then sem quebra.
- **Steps**: [ ] Subir dep+back+front + DevTools FIRST (evidência). [ ] Executar fluxo + screenshots + kill :8080/:5173.
- **DoD**: [ ] Network/console zerados. [ ] Processos free. [ ] H4 avaliado (P1→bug, P2/P3→tech-debt/roadmap).

---

## 5. Coverage Validation
- [x] 22/22 PLAN tasks convertidas (S-01..VAL-02, 1:1 sem macro inventada).
- [x] Constraints §3 → BDD explícitos por task.
- [x] Failure modes em toda task (S2/S3 dedicados).
- [x] Grafo sem ciclo/órfãs (§3).
- [x] TDD order (teste FIRST em cada Steps).
- [x] Granularidade <2h (escopo 1 arquivo-grupo por task; BE-09/BE-11 divididos via BE-10/12/13).
- [x] Paths físicos + naming por stack (api/impl/dbupdate/web/internal, modules/documents+types).
- [x] DoD por ticket. [x] Coverage 80/90 BE + 70 FE. [x] DatabaseCleaner, sem Lombok/axios/Vuetify, i18n, SchemaAlignment, cap100.

## 6. Plan Feedback
- **T3 OR mantida** (sem endpoint PATCH extra — IT matriz cobre em BE-06).
- **Outbox/Broker/Consumer N/A F2** com producer tipado V1 — sem task fantasma, determinismo preservado.
- **Quota contador + S3 + OCR/Solr + cleanup físico** como debts P2 explícitos (não tasks MVP).
- **Microtasks (jira-breaker)**: ~64 micros embutidos nos Steps (cada BDD cenário ≈ 1 micro; naming `DOC-{BE|FE|VAL}-{NN}` herdado do Task ID; layer isolation respeitada — nenhum micro cruza BE/FE).

### tasks-gate (12/12)
- [x] Traceability 1:1. [x] Priority/Risk/Type/Dependência. [x] Layer-to-folder mapping.
- [x] BDD 3 cenários/task. [x] TDD order. [x] <2h atômicas.
- [x] Mermaid sem ciclo/órfãs. [x] Sem macro inventada.
- [x] DoD por ticket. [x] Coverage validation. [x] Plan feedback. [x] Conventions (DatabaseCleaner/i18n/cap100/SchemaAlignment/sem Lombok-axios-Vuetify).
