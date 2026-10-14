# P9 / B9.2 — Security Review & Final Sign-off

> Feature: `acl-secure-by-default` · Batch: **B9.2** (Review final / security sign-off)
> Owner: **security-engineer** · Date: 2026-10-14 · HEAD `35281d8` (`35281d8ba7e72ab858f7263eb9447b4b9ec13d9a`)
> Microtasks: `MT-B9.2-01` (traceability RF/RNF/SEC→task→test) ·
> `MT-B9.2-03` (checklist OWASP/API/anti-oracle/tenancy/PII) ·
> `MT-B9.2-04` (resolve/justify critical+attention) · `MT-B9.2-05` (arquivar + atualizar code_review).

---

## 0. Fonte de segurança e declarações de escopo

### 0.1 Fonte da verdade de segurança — ARQUIVO AUSENTE (declarado)

- **`.agents/rules/security-standard.md` NÃO existe na árvore ativa.** Foi
  consultado o backup **`.agents/bkp/rules/security-standard.md`** (241 linhas,
  "Segurança de Sistemas — Padrão Obrigatório (Atlas ECM)"). Base: OWASP Top 10
  (2021), OWASP API Security Top 10 (2023), ASVS 4.x (Nível 2), MASVS 2.x,
  NIST SP 800-63B, CWE Top 25.
- **Gap de governança declarado:** a referência canônica de segurança em
  `.agents/rules/` está ausente; o `AGENTS.md` ainda aponta `.agents/rules/security-standard.md`
  como fonte da verdade. **Achado de documentação, fora do código da feature.**

### 0.2 Escopo travado (constraint 1 do contrato de revisão)

| Área | Tratamento |
|---|---|
| `backend/access-control/**` | **In-scope** — 0 alteração não-commitada; código do RC commitado |
| `backend/document/**` (ACL) | **In-scope** — 0 alteração não-commitada |
| `backend/security/**` | **In-scope** — 0 alteração não-commitada |
| `backend/commons/{api,impl}/**` | **In-scope** — 0 alteração não-commitada |
| `backend/bootstrap` (config/Flyway/tests ACL) | **In-scope**; testes sujos são achado 🟡-1 (atribuição) |
| `backend/identity/**` e demais ciclos paralelos | **FORA DE ESCOPO** — declarado; não é código desta feature |

Comando de verificação:
```sh
git status --porcelain -- backend/access-control/ backend/document/ backend/security/ backend/commons/
# → vazio (código da feature commitado, sem diff pendente)
```

### 0.3 Harness degradado (risco aceito 2026-10-14)

| Gap | Detalhe |
|---|---|
| F2 | `.agents/schemas/harness-report.schema.json` **ausente** (`.agents/schemas/` vazio) |
| F5 | Backstop CI/pre-commit do harness ausente |

Declarados como **gaps de governança, fora-do-código**; não bloqueiam o veredito
de código/segurança do bundle ACL (não há evidência de que degradem a feature).

---

## 1. Traceability — RF/RNF/SEC → task → test (MT-B9.2-01)

**Método.** Fontes: SPEC §10 (RF-SEC-01..27), SPEC §11 (RNF-01..20), SPEC §12.1
(matriz SEC), TASKS §11/§12/§13 (matrizes de execução) e verificação **em disco**
de cada arquivo de teste nomeado (`ls`/`grep` no reator). "Task" = batch P0–P9 do
backlog. "Test" = evidência primária nomeada; ✅ = arquivo existe no reator.

### 1.1 RF-SEC → task → test (SPEC §10 / TASKS §11)

| RF | Tasks | Test primário | Status |
|---|---|---|---|
| RF-SEC-01 | B5.2, B6.2, B7.1, B8.1 | `NoReadAccessIT` | ✅ |
| RF-SEC-02 | B5.2, B6.2, B7.1 | `AntiOracleResponseIT`, `DeniedResponseProjectionIT` | ✅ |
| RF-SEC-03 | B3.1, B5.2, B6.2, B8.1 | `ContentGateSweepIT`, `L1EnforcementIT` | ✅ |
| RF-SEC-04 | B3.2, B5.2, B5.3, B6.3 | `TenantIsolationACLIT`, `AclNPlusOneIT` | ✅ |
| RF-SEC-05 | B5.2, B6.1, B6.2 | `SubjectTenantIT` | ✅ |
| RF-SEC-06 | B4.1, B4.2, B6.1, B6.2 | `EveryOneOptInIT`, `EveryoneAuditRollbackIT` | ✅ |
| RF-SEC-07 | B2.1, B4.1, B4.2, B8.1 | `RootClosedIT`, `RegistrationControllerIT` | ✅ |
| RF-SEC-08 | B5.2, B7.1, B8.1 | `DraftNoInheritanceIT` | ✅ |
| RF-SEC-09 | B7.1, B7.2, B8.1 | `AclPageProjectionIT`, `AclPerformanceIT` | ✅ |
| RF-SEC-10 | B5.3, B7.1, B8.1 | `AclBatchLimitIT`, `AclPerformanceIT` | ✅ |
| RF-SEC-11 | B5.3, B7.1, B8.1 | `AclNPlusOneIT` | ✅ |
| RF-SEC-12 | B5.3, B6.2 | `InheritanceBoundaryIT` | ✅ |
| RF-SEC-13 | B6.1, B6.2 | `NodePermissionIT` | ✅ |
| RF-SEC-14 | B6.1, B8.2 | `ConcurrencyIT` | ✅ |
| RF-SEC-15 | B6.1, B6.2 | `LastManageGuardIT` | ✅ |
| RF-SEC-16 | B5.2, B6.3, B8.1 | `MembershipRevocationIT`, `GroupMemberRemovedIT` | ✅ |
| RF-SEC-17 | B6.3, B8.1 | `MembershipRevocationIT` (dormant/reactivation) | ✅ |
| RF-SEC-18 | B6.3, B8.1 | `GroupMemberRemovedIT`, `RevocationRedeliveryIT` | ✅ |
| RF-SEC-19 | B3.3, B6.2, B7.3, B8.2 | `DeniedResponseProjectionIT`, anti-PII sweep | ✅ |
| RF-SEC-20 | B3.1, B3.2, B3.3, B8.1 | `AclDefaultDenyIT`, `AclRolloutReadinessIT` | ✅ |
| RF-SEC-21 | B1.1, B2.2, B2.3, B8.1 | `AclMigrationReversalIT` | ✅ |
| RF-SEC-22 | B5.1, B6.2, B8.1 | `ContentGateSweepIT` | ✅ |
| RF-SEC-23 | B9.1, B9.2, B9.3, D0–D4 | `AclRolloutReadinessIT` + rollout evidence (B9.1) | ✅¹ |
| RF-SEC-24 | B1.2, B1.3, B6.1, B8.2 | `AclAuditTransactionIT` | ✅ |
| RF-SEC-25 | B6.1, B6.2, B8.2 | `EveryOneOptInIT`, `EveryoneAuditRollbackIT` | ✅ |
| RF-SEC-26 | B1.3, B6.1, B8.2 | `AclAuditIdempotencyIT` | ✅ |
| RF-SEC-27 | B1.2, B1.3, B8.2 | `AclAuditRetentionIT` | ✅ |

¹ RF-SEC-23 tem task+test (`AclRolloutReadinessIT`) e a evidência de rollout
operacional é o bundle P9 (B9.1 ✅) + sign-off (este) + B9.3/D0–D4 (futuro,
separado). Não é órfão; o segmento operacional é intencionalmente pós-P9.

### 1.2 RNF → task → test (SPEC §11 / TASKS §12)

| RNF | Tasks | Evidência primária | Status |
|---|---|---|---|
| RNF-01 | B3.1, B3.2, B3.3 | `AclDefaultDenyIT` | ✅ |
| RNF-02 | B1.3, B2.2, B4.1, B6.1 | transaction/rollback ITs | ✅ |
| RNF-03 | B6.1, B8.2 | `ConcurrencyIT` | ✅ |
| RNF-04 | B5.3, B7.1, B8.2 | `AclBatchLimitIT`, `AclNPlusOneIT` | ✅ |
| RNF-05 | B7.1, B7.2, B8.2 | `AclPerformanceIT` | ✅ |
| RNF-06 | B3.2, B5.2, B6.2 | `TenantIsolationACLIT` | ✅ |
| RNF-07 | B6.2, B7.3 | HTTP/frontend validation tests | ✅ |
| RNF-08 | B1.1, B2.1, B2.2, B5.3 | migration/query parameterized tests | ✅ |
| RNF-09 | B1.2, B1.3, B6.1, B8.2 | audit action matrix / anti-PII | ✅ |
| RNF-10 | B6.3, B8.2 | `RevocationRedeliveryIT`, `processed_event` | ✅ |
| RNF-11 | B0.2, B1.1, B2.1, B2.2 | Flyway validate + `SchemaAlignmentTest` | ✅ |
| RNF-12 | B0.1, B8.1, B8.2 | JUnit/PostgreSQL/MockMvc evidence (H1) | ✅ |
| RNF-13 | B7.1, B7.2, B8.2 | metrics windows/budget/revision | ✅ |
| RNF-14 | B6.2, B7.3, B8.3 | route/HTTP/Network contract | ✅ |
| RNF-15 | B2.3, B9.1, B9.3, D1–D4 | snapshot/compensation/rollout evidence | ✅ |
| RNF-16 | B1.1, B7.2, B8.2 | `AclSnapshotConsistencyIT`, TTL tests | ✅ |
| RNF-17 | B1.3, B6.1, B8.2 | `AclAuditTransactionIT` | ✅ |
| RNF-18 | B1.2, B2.1, B2.2, B8.2 | `AclAuditSchemaIT`, `SchemaAlignmentTest` | ✅ |
| RNF-19 | B1.2, B1.3, B6.2, B8.2 | audit/log anti-PII tests | ✅ |
| RNF-20 | B1.2, B6.2 | no fifth public ACL operation/API | ✅ |

### 1.3 SEC → task → test (SPEC §12.1 / TASKS §13)

| SEC | Tasks | Test | SEC | Tasks | Test |
|---|---|---|---|---|---|
| SEC-01 | B5.2,B6.2 | `NoReadAccessIT` ✅ | SEC-15 | B6.1,B6.2 | `LastManageGuardIT` ✅ |
| SEC-02 | B5.2,B6.2 | `AntiOracleResponseIT` ✅ | SEC-16 | B5.2,B6.3 | `MembershipRevocationIT` ✅ |
| SEC-03 | B5.2,B6.2 | `ContentGateSweepIT` ✅ | SEC-17 | B6.3 | `GroupMemberRemovedIT` ✅ |
| SEC-04 | B5.2,B6.3 | `L1EnforcementIT`,`TenantIsolationACLIT` ✅ | SEC-18 | B6.3 | `RevocationRedeliveryIT` ✅ |
| SEC-05 | B5.2,B6.1 | `SubjectTenantIT` ✅ | SEC-19 | B6.2,B7.3,B8.2 | `DeniedResponseProjectionIT` ✅ |
| SEC-06 | B4.1,B6.1,B6.2 | `EveryOneOptInIT` ✅ | SEC-20 | B3.1,B3.2 | `AclDefaultDenyIT` ✅ |
| SEC-07 | B2.1,B4.1,B4.2 | `RootClosedIT` ✅ | SEC-21 | B1.1,B2.2,B2.3 | `AclMigrationReversalIT` ✅ |
| SEC-08 | B5.2,B7.1 | `DraftNoInheritanceIT` ✅ | SEC-22 | B6.2,B9.1 | `ContentGateSweepIT` + route manifest ✅ |
| SEC-09 | B7.1,B7.2 | `AclPageProjectionIT` ✅ | SEC-23 | B3.3,B9.1,B9.3 | `AclRolloutReadinessIT` ✅ |
| SEC-10 | B5.3,B7.1 | `AclBatchLimitIT` ✅ | SEC-24 | B1.2,B1.3,B6.1 | `AclAuditTransactionIT` ✅ |
| SEC-11 | B5.3,B7.1 | `AclNPlusOneIT` ✅ | SEC-25 | B6.1,B6.2 | `EveryoneAuditRollbackIT` ✅ |
| SEC-12 | B5.3 | `InheritanceBoundaryIT` ✅ | SEC-26 | B1.3,B6.1 | `AclAuditIdempotencyIT` ✅ |
| SEC-13 | B6.1 | `NodePermissionIT` ✅ | SEC-27 | B1.2,B8.2 | `AclAuditRetentionIT` ✅ |
| SEC-14 | B6.1,B8.2 | `ConcurrencyIT` ✅ | | | |

### 1.4 Score (assert `traceability-gate.md`)

| Critério | Peso | Resultado |
|---|---|---|
| RF→Task mapping | 30% | **100%** (27 RF-SEC + 20 RNF + 27 SEC = 74/74 com task) |
| Task→Code mapping | 30% | **100%** (30/30 batches com physical paths; módulos-foco = 0 diff pendente) |
| Zero orphaned specs | 20% | **0** RF/RNF/SEC sem task |
| Zero orphaned code | 20% | **0** em escopo (todo módulo-foco mapeia a RF; sujeira identidade é fora-de-escopo) |

**Overall: 100% ✅ PASS** (limiar ≥80%).

**Órfãos:** nenhum. **Declaração anti-inflação:** a perna "Task→Code" é avaliada
no nível de **batch/módulo** (cada batch declara `physical paths`), não
arquivo-a-arquivo; o gate do projeto opera nesse grão. Os únicos arquivos sujos
estão em `identity/` + `bootstrap/` (fora-do-feature, achado 🟡-1) e **não** são
código órfão do ACL.

---

## 2. Security checklist — OWASP Top 10 (2021) (MT-B9.2-03)

| # | Categoria | Veredito | Evidência / justificativa |
|---|---|---|---|
| A01 | Broken Access Control | **PASS** | Núcleo da feature: default-deny (`AclDefaultDenyIT`), `@HasPermission` em 100% dos endpoints ACL (`NodePermissionController`/`DocumentPermissionController`), `@TenantScoped`, anti-oracle 404 equivalente (`AntiOracleResponseIT`: `status=404` genérico p/ inexistente e cross-tenant), tenant filter (C8/`TenantIsolationACLIT`), anti-IDOR (RNF-06) |
| A02 | Cryptographic Failures | **PASS** | JWT **RS256** (RSA-2048); dev=gera par efêmero com warn, prod=`JWT_PRIVATE_KEY`/`JWT_PUBLIC_KEY` via env (`application.properties`). Sem hash fraco/segredo no bundle ACL. Nenhuma criptografia própria introduzida |
| A03 | Injection | **PASS** | JPQL **parametrizado**; **zero** concatenação de input em `createQuery`. Native queries usam binds; únicos literais interpolados são `"folders"/"documents"` (enum fechado `ResourceType`) + `Math.max(limit,1)` int em `NodeGrantRepository.findOrphanResourceIds` (🟢-1, não-injetável). CTE recursiva de `findSubtreeIdsRecursive` 100% parametrizada |
| A04 | Insecure Design | **PASS** | STRIDE/ADRs no SPEC; limites de recurso no design: batch ≤100, ≤10 janelas, ≤1000 candidatos, p95 ≤500ms, timeout 750ms, fail-safe 503 (`AclChainBuilder`) |
| A05 | Security Misconfiguration | **PASS** (com residual declarado) | `ddl-auto=none` ✅; `server.error.include-stacktrace=never` ✅; actuator expõe **só** `health` (readiness) ✅; swagger `authenticated()` ✅; sessão `STATELESS` ✅. **Residual:** security headers (CSP/HSTS/X-Content-Type-Options…) não configurados no reator — terminam na borda web/reverse-proxy (fora do ownership runtime do repo); CORS sem mapping (sem wildcard `*`). Ver §4 residual |
| A06 | Vulnerable & Outdated Components | **N/A** (não avaliado nesta batch) | Bundle ACL **não altera dependências**. OWASP Dependency-Check / `npm audit` não executados no B9.2 → residuo de governança (§4). Zero CVE nova introduzida |
| A07 | Identification & Authentication Failures | **PASS** | JWT RS256, 401 genérico sem revelar parte do token (`SecurityConfig.writeUnauthorized`), stateless. Login lockout/rate-limit pertence a `identity` (**fora de escopo**) |
| A08 | Software & Data Integrity Failures | **PASS** | Integridade transacional do audit: `AclAuditTransactionIT` (falha → rollback total, zero grant); idempotência por `Idempotency-Key`/fingerprint + `processed_event` único |
| A09 | Security Logging & Monitoring | **PASS** | Auditoria ACL-local durável (`acl_audit_operation`/`acl_audit_event`, 7 anos); logs anti-PII (`DeniedResponseProjectionIT`); negações registradas. `JwtAuthenticationFilter:59` loga só `e.getMessage()` em debug (🟢-3) |
| A10 | SSRF | **N/A** | Nenhum fetch server-side a URL controlada pelo usuário no bundle ACL |

## 3. Security checklist — OWASP API Security Top 10 (2023)

| # | Risco | Veredito | Evidência |
|---|---|---|---|
| API1 | BOLA | **PASS** | `id AND company_id`; tratamento uniforme inexistente/cross-tenant (`AntiOracleResponseIT`) |
| API2 | Broken Authentication | **PASS** | RS256, `exp`/`iss`/`aud`, 401 genérico |
| API3 | BOPLA | **PASS** | DTOs de resposta explícitos (`GrantListResponseDTO`); nunca serializa entidade JPA |
| API4 | Resource Consumption | **PASS** | `MAX_BATCH_IDS=100`, janelas ≤10, candidatos ≤1000, p95/timeout (`AclBatchLimitIT`,`AclPerformanceIT`) |
| API5 | BFLA | **PASS** | `@HasPermission` em **todos** os 8 endpoints ACL (4 folder + 4 document) |
| API6 | Sensitive Business Flows | **PASS** | EVERYONE opt-in com `confirmPublicExposure=true` + warning + audit; replace-all serializado (`ConcurrencyIT`) |
| API7 | SSRF | **N/A** | Sem fetch server-side |
| API8 | Security Misconfiguration | **PASS** (residual §2 A05) | Mesmo veredito de A05 |
| API9 | Improper Inventory Management | **PASS** | Exatamente **4 operações** públicas ACL (`load`/`require`/`resolvePage`/`filter`; RNF-20, sem quinta API); rotas `/internal` versionadas |
| API10 | Unsafe Consumption of APIs | **N/A** | Sem consumo de API de terceiro no bundle ACL |

### 3.1 Checklist transversal (security-standard §"Checklist Zero-Tolerance")

| Item | Veredito | Evidência |
|---|---|---|
| Controle de acesso server-side em todos endpoints | **PASS** | `@HasPermission` nos 8 ACL; `SecurityConfig` `anyRequest().authenticated()` |
| Input validation server-side (`@Valid`) | **PASS** | `GrantSaveRequestDTO`/`InheritancePatchDTO` com `@Valid` |
| SQL/JPQL parametrizado — zero concat de input | **PASS** | §A03 |
| Senhas com bcrypt/Argon2 (não texto/hash fraco) | **N/A** | AuthN fora do bundle ACL (identity) |
| JWT RS256/ES256 + validação assinatura/iss/aud/exp | **PASS** | RS256; validação em `TokenIssuer`/`JwtAuthenticationFilter` |
| HTTPS/TLS 1.2+ em produção | **N/A-para-feature** | Terminação TLS na borda (D0/topologia de produção); não é atributo do bundle ACL |
| Security headers (CSP etc.) | **N/A-para-feature + residual** | API não serve HTML; headers na borda web. Resíduo §4 |
| Zero `v-html` não sanitizado | **PASS** | Frontend ACL sem `v-html` (B7.3; fora do escopo backend) |
| Sem segredos em código/logs/API | **PASS** | Grep: 0 segredo hardcoded; `application.properties` só placeholders `${ENV}`; logs anti-PII |
| Rate limiting em auth/sensíveis | **N/A-para-feature** | Lockout/rate em `identity` (fora de escopo) |
| Dependências auditadas (CVE) | **N/A** | Sem mudança de dependência; scan não executado (§4) |
| Actuator/Swagger protegidos | **PASS** | `health` só; swagger `authenticated()` |
| Mobile (Keychain/TLS) | **N/A** | Sem client mobile |

---

## 4. Achados — resolve/justify (MT-B9.2-04)

> Critério interpretado: **zero 🔴** + **todo 🟡 resolvido ou justificado com
> risco aceito + follow-up rastreado**. Ver §6 para a leitura do stop gate G9B.

### 🔴 Críticos

**Nenhum.** O `code-reviewer` (HEAD `35281d8`) reportou 0 críticos.

### 🟡-1 — Sujeira de escopo em 11 arquivos de teste do `bootstrap` → **RESOLVIDO (atribuição)**

- **Fato:** 10 ITs + `SchemaAlignmentTest` sujos por conteúdo dos ciclos
  `acl-global-row-scope` / `acl-root-admin-carrier-invariant` (migrations identity
  untracked `V2026101000x`/`V20261012001`; `AclSnapshotConsistencyIT:351` asserta
  `applied == 30`).
- **Resolução:** o código dos **módulos-foco não tem alteração não-commitada**
  (`git status` vazio para `access-control`/`document`/`security`/`commons`).
  A sujeira é **fora de escopo** (constraint 1) e **não é defeito desta feature** —
  nenhum arquivo sujo contém código de produção ACL. Sem impacto de segurança.
- **Ação:** declarado como fora-de-escopo; o RC continua sendo o bundle com o
  conteúdo paralelo, conforme já declarado em `bundle-manifest.md` §1.

### 🟡-2 — N+1 proporcional à profundidade no write-path → **JUSTIFICADO (risco aceito + follow-up)**

- **Fato:** `AclManageGuard.ancestorChain:88-104` itera `inheritPermissions(...)`
  por ancestral; `DocumentNodeInheritanceReader.ancestorIds:63-65` descarta as
  flags já carregadas pela query batch de `AclContextAssembler`.
- **Por que NÃO é 🔴:** é o caminho de autorização de **um nó** (PUT permissions /
  `requireManage`), não a listagem paginada (RNF-04/05/N+1 de lista já provado por
  `AclNPlusOneIT`/`AclPerformanceIT`). N = profundidade de pasta (limitada na
  prática); não há input do usuário que escolha N livremente. **Sem impacto em
  confidencialidade/integridade** — só custo de I/O.
- **Risco aceito:** performance de write-path em árvores profundas.
- **Follow-up rastreado:** reutilizar `PathNode`/`inheritPermissionsBatch` no
  caminho de ancestral (o método batch já existe) — débito P2/P3, não bloqueia P9.
  Registrado em §7 (Brain) e recomendado como tech-debt.
- **Mitigação existente:** `folderInherit`/`documentInherit` usam `findByIdAndCompany`
  (linha única, indexada por PK), e a profundidade de pastas é estruturalmente limitada.

### 🟢 (aceitos, sem ação bloqueante)

- 🟢-1 `NodeGrantRepository:175-193` — interpolação enum fechado + int, **não
  injetável**; doc diverge do SQL (`NOT EXISTS`+`GROUP BY`). Sem risco.
- 🟢-2 imports de pacote legado `br.com.fusionlf.atlas.ecm.*` — **pré-existente**,
  fora do escopo do B9.2.
- 🟢-3 `JwtAuthenticationFilter:59` log.debug de `e.getMessage()` — não loga token;
  recomendação: logar tipo da exceção. Risco residual baixo.

### 4.1 Residuais declarados (não-bloqueantes, fora-do-código)

| # | Residual | Natureza | Ação |
|---|---|---|---|
| R-1 | `.agents/rules/security-standard.md` ausente | Governança/doc | Referência via `.agents/bkp/`; restaurar a fonte canônica |
| R-2 | `.agents/schemas/harness-report.schema.json` ausente (F2) | Governança/harness | Risco aceito 2026-10-14 |
| R-3 | Backstop CI/pre-commit ausente (F5) | Governança/harness | Risco aceito 2026-10-14 |
| R-4 | OWASP Dependency-Check / `npm audit` não rodados no B9.2 | Ferramenta CI | Sem mudança de dependência; executar no CI |
| R-5 | Security headers na borda web | Infra/deploy | Terminam no reverse-proxy (D0/B9.3) |

---

## 5. Veredito G9B

### 5.1 Interpretação do stop gate (declarada)

- **Stop gate G9B (TASKS linha 1259):** "zero critical/attention, traceability green".
- **Técnica de enforcement (TASKS linha 1247):** "zero critical; **attention
  resolved/justified**".
- **MT-B9.2-04:** "**resolve/justify** all critical and attention findings with
  new review loop".

**Interpretação adotada (conforme instrução do contrato de revisão):** o critério
vinculante é `zero 🔴` **+** `todo 🟡 resolvido OU justificado (risco aceito +
follow-up rastreado)`. A leitura literal de "zero attention" do enunciado do stop
gate é incompatível com a própria técnica de enforcement e com MT-B9.2-04, que
**autorizam explicitamente** justificar attention. Portanto: os 🟡 são tratados por
resolve/justify, não por eliminação. `traceability` = green (100%).

### 5.2 Veredito

> ## **G9B: PASS** (conditional-free sob o critério interpretado)
>
> - 🔴 Críticos: **0**.
> - 🟡 Atenção: **2** — `🟡-1` **RESOLVIDO** (atribuição/fora-de-escopo),
>   `🟡-2` **JUSTIFICADO** (perf de write-path, risco aceito + follow-up rastreado).
> - 🟢 Sugestões: **3** (aceitas).
> - Traceability: **100% ✅ PASS** (74/74 IDs; 0 órfãos).
> - Checklist OWASP/API/anti-oracle/tenancy/PII: **sem fail** (PASS ou N/A-justificado).
> - Evidências P9: `bundle-manifest.md` ✅, `version-and-order.md` ✅,
>   `code-review.md` ✅, `security-review.md` (este) ✅.

---

## 6. status recomendado para `workflow-state.json`

```json
{
  "code_review": {
    "last_invoked_at": "2026-10-14",
    "last_status": "passed",
    "critical_issues": 0,
    "attention_issues": 2,
    "attention_resolved": 1,
    "attention_justified": 1,
    "reviewer_notes": "B9.2: 0 🔴, 2 🟡 (1 resolvido=atribuição/fora-escopo; 1 justificado=N+1 write-path com follow-up), 3 🟢. Traceability 100%. G9B PASS."
  },
  "harness_status": "degraded-accepted-2026-10-14"
}
```

- `code_review_status` recomendado: **passed**.
- `harness_status`: degradado por risco aceito (F2/F5); **não bloqueia** o
  veredito de código/segurança do bundle ACL.

---

## 7. Handoff / consumidores

- **`developer-engineer`:** follow-up 🟡-2 — reusar `PathNode`/`inheritPermissionsBatch`
  no caminho de ancestral de `AclManageGuard`/`DocumentNodeInheritanceReader`
  (débito P2/P3).
- **`devops-engineer`:** R-3 (backstop CI/pre-commit), R-4 (dep-check/audit no CI),
  R-5 (security headers na borda).
- **Orquestrador:** repor `.agents/rules/security-standard.md` (R-1) e o schema de
  harness (R-2); atualizar `workflow-state.json` com o bloco §6.
