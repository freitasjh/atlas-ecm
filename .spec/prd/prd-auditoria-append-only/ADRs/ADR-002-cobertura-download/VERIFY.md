# VERIFY — ADR-002 Cobertura + Download (C-10)

> Modo `verify` do sdd-compiler, gate `asserts/verify-gate.md`. Branch
> `adr/prd-auditoria-append-only/02-cobertura-download` @ `73703b9` + batch 8
> (fechamento). Depende do ADR-001 (tabela/módulo `audit_event`), consumido e
> nunca re-decidido. Nenhum verde absoluto é afirmado além do literal coletado.

## Evidência literal coletada (gates)

- `AuditDownloadIT`: **4 run, 0 failures** (200=1 evento, 304=0, storage=0,
  recorder falhou=503 sem bytes).
- `AuditQueryIT`: **6 run, 0 failures** (403 sem `AUDIT_READ`, 200 só do tenant,
  404 anti-oráculo idêntico, vazio próprio 200, XFF sem trusted-proxy).
- `AuditCoverageSweepIT`: **12 run, 0 failures** (52 escritas inventariadas;
  HTTP feliz em 5 controllers + estrutural mapping × inventário × enum × chamada
  nos 14; exceções login/logout=0; check-in=2 linhas; custo amostrado ≤1 stmt).
- `DocumentLockScopeTest` (guard R3): **4 run, 0 failures** (surefire do bootstrap).
- `AuditAppendOnlyIT` **9/9** e `AuditRollbackIT` **3/3** (ADR-001); regressão ACL
  `AclAuditTransactionIT` 7/7, `EveryoneAuditRollbackIT` 6/6, `AclAuditSchemaIT` 11/11.
- `suiteFull` (batch 7.1/COV-011): failsafe **123 classes, 955 run, 5 failures
  (todas `OnPremSmokeIT`), 0 errors, 0 skipped**.
- `OnPremSmokeIT` vermelho **só ambiental**: `failed to update builder last
  activity time: open /home/joao/.docker/buildx/activity/.tmp-default...:
  read-only file system` (report do failsafe). Pins corrigidos no batch 8
  (`42|42|20261217001` nos 3 arquivos juntos) e `OnPremPackageContractTest`
  **6/6 verde** (unit, sem Docker build). O sandbox **não** foi contornado.

## Dimensão 1 — Completeness ✅

- [x] **Tasks 100%**: zero `- [ ]` restantes em `TASKS.md` deste ADR. Os 11 stale
  (COV-006 ×6 + COV-009 ×5) tickados com a evidência da review final: dep
  `atlas-ecm-audit-api` em `backend/document/impl/pom.xml:56`; mocks
  `AuditRecorder` nos 4 tests do document/impl (`FolderServiceImplTest`,
  `DocumentServiceImplTest`, `DocumentLockServiceImplTest`,
  `DocumentVersionServiceImplTest`); recorder injetado nos 4 impls via
  `DocumentAuditRecorder`; guard R3 `DocumentLockScopeTest` 4/4; nenhuma
  DDL/entidade própria de `audit_event` sob `backend/document` (só citações à FK
  `fk_audit_event_company` em comentários).
- [x] **Sem TODOs**: `grep TODO|FIXME|HACK` em `backend/audit` (java/sql, fora de
  `target`) = 0 hits.
- [x] **Sem tasks puladas**: nenhuma task `N/A` sem justificativa; COV-011 registra
  a ressalva ambiental do `OnPremSmokeIT` em vez de verde absoluto.
- [x] **BDD coberto**: cenários sucesso/falha/borda com IT/unit correspondente
  (`AuditDownloadIT` a–d, `AuditQueryIT` a–e, sweep estrutural + HTTP).

## Dimensão 2 — Correctness ✅ (com ressalva ambiental nomeada)

- [x] **Build limpo**: batch 7.1 com as 4 regressões reais dos batches 5/6
  corrigidas (portas em `audit/api` + `recordDownload` em `DocumentVersionService`;
  company do resultado no accept/invite/download via draft override); batch 8
  contract test BUILD SUCCESS (unit).
- [x] **Testes dirigidos passando**: Download 4/4, Query 6/6, Sweep 12/12, guard
  R3 4/4, AppendOnly 9/9, Rollback 3/3, ACL 7/7 + 6/6 + 11/11 (literais acima).
  Dirigidos verdes adicionais do batch 7.1: ContentGateSweepIT 7/7,
  PlatformAdminNominationBrokenTenantIT 8/8, CompanyRootProvisioningIT 14/14,
  DocumentControllerIT 26/26.
- [❌] **suiteFull zero-falhas (leitura estrita do gate)**: **não atendida dentro do
  sandbox** — 5 failures, todas `OnPremSmokeIT` ambientais (buildx read-only,
  causa literal acima). Gap nomeado único; rerun absoluto **fora do sandbox**
  segue pendente e não é afirmado aqui.
- [❌] **Cobertura mínima (≥80% service / ≥90% domain)**: relatório percentual
  **não coletado** neste batch — gap nomeado, percentual não afirmado.
- [x] **RF/NFR × código** (SPEC §8.1/§8.2):

  | ID | Evidência verificável |
  |---|---|
  | RF-01 | porta `AuditRecorder` em `audit/api` + impl fail-closed `save()`+`flush()` na tx, `503` sem tx (unit CA-01) |
  | RF-02 | enum `AuditAction` única fonte de literais; `AuditEventDraft` sem ator/IP/hash do caller |
  | RF-03 | enriquecimento de `CompanyContext`; XFF só com `atlas.audit.trusted-proxy=true` (default falsa, `application.properties:37` — só conferida); onboarding com atores NULL (CA-02) |
  | RF-04 | cobertura nos serviços persistidos — `AuditCoverageSweepIT` 12/12, denominador = operação persistida, 52 endpoints (CA-03) |
  | RF-05 | `logout`=0 e login/ne negações=0 afirmados no sweep (CA-03) |
  | RF-06 | download 200=1 `DOCUMENT_DOWNLOADED`, 304=0, storage=0, recorder falhou=503/0 bytes — `AuditDownloadIT` 4/4 (CA-04) |
  | RF-07 | guard R3 verde com a porta `audit/api` em uso; DDL plantada reprova (provado e removido) — `DocumentLockScopeTest` 4/4 (CA-05) |
  | RF-08 | `AUDIT_READ` 28º código do `PermissionCatalog` (unit 28 códigos; sem código ⇒ 403 no CA-06) |
  | RF-09 | `GET /internal/audit/events` `@HasPermission(AUDIT_READ)` + `@Valid`, teto 100, DESC, `company_id` implícito — `AuditQueryIT` 6/6 (CA-06) |
  | RF-10 | anti-oráculo: `resourceId` alheio/inexistente ⇒ 404 idêntico; vazio próprio ⇒ 200 (CA-06) |
  | NFR-01 | fail-closed 503/0 linhas; rollback apaga o evento (ADR-001 3/3) |
  | NFR-02 | `acl_audit_*` intacta; ACL 7/7 + 6/6 + 11/11 (CA-07) |
  | NFR-03 | custo ≤1 stmt extra por escrita amostrada (sweep) |
  | NFR-04 | controllers de escrita sem chamada ao recorder; única exceção = download (revisão) |

- [x] **RBAC**: `AUDIT_READ` no `PermissionCatalog` (28º), endpoint com
  `@HasPermission`; sem código ⇒ 403 provado no `AuditQueryIT`.
- [x] **Multi-tenancy**: consulta escopada por `company_id` implícito (Query 6/6);
  `companyId` de empresa **nunca** aceito do cliente como parâmetro.

## Dimensão 3 — Coherence ✅

- [x] **ADR refletido**: porta em `audit/api`, impl em `audit/impl`, web em
  `audit/web/internal`; serviços chamam, controllers não (exceto download
  congelado §3.4); interface congelada §3.1/§3.6 visível no código.
- [x] **Sem vazamento de camada**: consumidores dependem **só** de `audit/api`
  (batch 7.1 moveu as portas para lá); nenhum `impl` depende de outro `impl`.
  Web expõe DTOs; query com JPQL parametrizada.
- [x] **Naming**: literais só do enum `AuditAction`; `AuditEventDraft` sem campos
  derivados expostos.
- [x] **Frontend**: N/A com justificativa — ciclo backend-only, zero arquivo
  frontend tocado; DevTools não se aplica.
- [x] **Delta §14 aplicado** (batch 8): parágrafo C-10/ADR-002 no `AGENTS.md`;
  `security-standard.md` D-16 com **só** a linha final RESOLVIDO desta SPEC (a
  parcial do SPEC-001 é superseded); `application.properties` só conferida
  (8 locations `:3` + `atlas.audit.trusted-proxy` `:37` já aplicados).

## Adendos do archive (registrados, não silenciosos)

- 🟡-2 — **Precedência do override invertida vs ADR §3.1 — fonte é dado
  persistido, nunca input.** O ADR §3.1/§3.3 congelou o `companyId` do draft
  como override "presente **só** quando não há `CompanyContext` válido". A
  implementação resolve o inverso quando o override está presente: o draft
  **vence** o contexto ambiente (`AuditRecorderImpl.java:97-100`, batch 7.1) — o
  ambiente é `null` nos caminhos por token/públicos e pode pertencer a outro
  escopo (tenant platform) no onboarding cross-tenant, o que violava
  `fk_audit_event_company` e respondia `503`. A fonte do override é sempre dado
  **persistido** (resultado do invite/accept, company do invite, company do
  documento baixado), **nunca** input do cliente; o enriquecimento de
  ator/IP segue do contexto ambiente (NULL honesto quando ausente). Desvio
  registrado aqui em vez de silencioso; o texto do ADR §3.1 não é reescrito.
- 🟡-1 — chave ACL sem nonce = por desenho (`isReplayed` antes da mutação):
  registrada no `ADRs/ADR-001-modelo-imutabilidade/VERIFY.md` deste ciclo.

## Resultado

```
VERIFY STATUS: APPROVED ✅ (com ressalva ambiental nomeada)

Bloqueadores de código: nenhum.
Gap nomeado (ambiental, único): OnPremSmokeIT vermelho só pelo buildx read-only
  do sandbox — causa literal nos reports do failsafe; pins 42/v20261217001
  corrigidos neste batch. Leitura estrita do verify-gate (zero falhas = verde
  absoluto) NÃO é afirmada dentro do sandbox; o rerun absoluto fora do sandbox
  segue pendente.
Gap nomeado (evidência): cobertura percentual não coletada neste batch.
Observações: archive deve carregar esta ressalva; nunca converter em verde absoluto.
```
