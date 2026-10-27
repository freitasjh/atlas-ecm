# Especificação de Requisitos — Atlas ECM (MVP/Beta)

| Campo | Valor |
|-------|-------|
| **Status** | Proposta para ratificação — Fase 0 concluída em 2026-09-16 |
| **Origem** | Documento de requisitos do cliente (Google Docs) + análise de 4 agentes (architect, product-manager, security-engineer, ux-designer) confrontada com o código real do repositório |
| **Aviso** | Este documento **substitui o texto original em Google Docs** como fonte da verdade |

> Toda referência a arquivo:linha foi verificada no repositório em 2026-09-16. Divergências entre o briefing da Fase 0 e o código estão marcadas com **[DIV]**.

---

## §1 Módulos do Sistema e Mapa para os Bounded Contexts reais

| Módulo (doc cliente) | Bounded Context(s) Maven reais | Status |
|----------------------|-------------------------------|--------|
| Mód.1 Auth / Authz / Governança | `identity` + `security` + `access-control` (BC **existente** — ver RF04/RF05/RF08) | Parcial |
| Mód.2 Hierarquia (árvore de pastas) | `document` (Folder) | Existente |
| Mód.3 Documentos core (tipo, metadado, versão, upload) | `document` + `metadata` | Existente |
| Mód.4 Ciclo de vida / versão / edição colaborativa | `document` + **[NOVO] lock/check-out** + **[NOVO] integração OnlyOffice** | Parcial |
| Mód.5 Visualização / Renditions | **[NOVO]** (sem BC atual) | Novo |
| Mód.6 Storage | `document/api/port/ContentStorage` + `LocalFileSystemContentStorage` | Parcial (adapters S3/Azure/GCP inexistentes) |
| Mód.7 Busca | `document` (filtros) | Parcial |

**Bounded Contexts existentes (7):** `company`, `identity`, `organization`, `document`, `metadata`, `registration`, `security`.

Módulos Maven por BC (padrão `api/impl/dbupdate/web`): `company` (api/impl/dbupdate/web/internal), `identity` (api/impl/dbupdate/web/internal), `organization` (api/impl/dbupdate/web), `document` (api/impl/dbupdate/web/internal), `metadata` (api/impl/dbupdate/web), `registration` (api/impl/web — sem `dbupdate`), `security` (api/impl — sem `dbupdate`/`web`).

---

## §2 Correções obrigatórias ao texto original do cliente

| Item do doc | Correção ratificada | Motivo |
|-------------|---------------------|--------|
| RNF01 "Spring Boot 3" | **Spring Boot 4.1.1** (BOM `backend/dependencies/pom.xml:8-9`), Java 21 (`:19`) | Stack do projeto vence o doc; parent BOM já fixa 4.1.1 |
| RNF03 "PrimeVue + Sass/SCSS global (`_variables.scss`, `_mixins.scss`, `_document_preview.scss`)" | **shadcn-vue + Tailwind CSS 3.4 + Design System Pulse** (`frontend/DESIGN.md`; `frontend/package.json` sem PrimeVue/Vuetify) | Vuetify/PrimeVue proibidos por `.agents/rules/frontend-coding-standards.md`; tokens Pulse já em produção |
| RF02 "ROLE_ADMIN / ROLE_USER" | 4 roles reais: `PLATFORM_ADMIN`, `PLATFORM_SUPPORT`, `COMPANY_ADMIN`, `COMPANY_MEMBER` | Seed em `identity/dbupdate/.../V20260903002__create_identity.sql`; `Role` + `RoleType`. Não renomear |
| Mód.6 "StorageService" | Nome real do port é **`ContentStorage`** (`document/api/.../port/ContentStorage.java`) | Evitar contrato fictício; impl `LocalFileSystemContentStorage` |
| RNF (doc) "Redis para sessões e lock SETNX" | Decisão **ADR-009: lock em PostgreSQL no MVP** | Redis fica para fase multi-instância; evita dependência não prevista no BOM |
| RNF (doc) "metadados dinâmicos em JSONB" | Arquitetura híbrida real: **schema relacional** (`document_type` + `metadata_definition`) **+ valores em `metadata_json JSONB`** (`document/dbupdate/.../V20260910003__create_document.sql:57`) | JSONB é por **versão**, não por documento; **índice GIN ausente** — a avaliar (ver §7) |

**[DIV]** RNF03 é usado no briefing com dois assuntos distintos (§2 = frontend styling; §7 = JSONB/GIN). Resolvido: RNF03 = frontend (correção do cliente); JSONB/GIN documentado como linha própria `RNF (metadados)` em §7.

---

## §3 Aderência RF01–RF27

| ID | Requisito | Veredito | Evidência/Lacuna |
|---|---|---|---|
| RF01 | Login JWT + sessões centralizadas | 🟡 | JWT RS256 com claim `company_id` + lockout 423 + rate 429 ok em `identity/impl`; **sem Redis**, logout no-op (`AuthController.java:54-61`), sem refresh token |
| RF02 | RBAC global de sistema | ✅ | **27 codes** distintos via `@HasPermission`, **enforçados em runtime** por `PermissionEvaluator`/`PermissionInterceptor` (`security/impl`): papel sem o código ⇒ 403; código desconhecido ⇒ 403 (fail-closed). Gap **G-19 fechado**. **[REBASELINE 2026-10-22]** — *histórico: até 2026-10-22 esta linha citava "25 codes" e o enforcement como "concedido em código mas não aplicado em runtime"* |
| RF03 | Grupos N:N | ✅ | `organization` Group (`organization_group`) + `group_member` (`V20260909001__create_organization.sql:8,28`); `GroupType.SYSTEM/CUSTOM` (`V20260910001`). **[DIV]** não existe **seed** de grupos de sistema nas migrations de `organization` |
| RF04 | ACL 3 sujeitos (usuário/grupo/everyone) | ✅ | BC `access-control` implementado (`access-control/{api,impl,dbupdate,web}`; `node_grant` + herança) e provado por IT (`TenantIsolationACLIT`, `AclSecuritySweepIT`, `NoReadAccessIT`). **[REBASELINE 2026-10-22]** — *histórico: até 2026-10-22 esta linha dizia "Não existe BC `access-control`"* |
| RF05 | Níveis cumulativos READ1/WRITE2/DELETE3/MANAGE4 | ✅ | `PermissionLevel` (`access-control/api`): READ(1) < WRITE(2) < DELETE(3) < MANAGE(4), cumulativos (`isAtLeast`). **[REBASELINE 2026-10-22]** — *histórico: "Não existe modelo de nível"* |
| RF06 | Resolução por maior privilégio | ✅ | `NodePermissionResolver` (`access-control/impl`): `maxFor` sobre o nó + cadeia de ancestrais; o baseline da raiz é **node-local** (`ROOT_BASELINE`, ADR-024) e não propaga ao conteúdo. **[REBASELINE 2026-10-22]** — *histórico: "Não existe resolução de grants"* |
| RF07 | Política allow-only | ✅ | o modelo é **allow-only por construção**: só há `node_grant` concessivos — o resolver não implementa negação. **[REBASELINE 2026-10-22]** — *histórico: "Não existe negação concedida"* |
| RF08 | Herança + recálculo no move | ✅ | herança por `inherit_permissions`; no move, `FolderServiceImpl.resetSubtreeGrants` (`:543-567`) apaga os grants próprios da subárvore e volta a herança (`ADR-008`); `FolderControllerV1` expõe `POST /internal/folders/{id}/move`. **[REBASELINE 2026-10-22]** — *histórico: "sem ACL para recalcular"* |
| RF09 | Árvore de pastas | ✅ | `V20260910005__create_folders.sql` (materialized path, depth 0-20, root por tenant via partial UQ, anti-ciclo); `documents.parent_folder_id` FK RESTRICT (`V20260910006__document_parent.sql`) |
| RF10 | Tipos documentais | ✅ | `metadata` DocumentType (`document_type`) + MetadataDefinition (`metadata_definition`, `V20260910002__create_metadata.sql:8,28`) |
| RF11 | Upload draft v0.1 vs publish v1.0 | 🟡 | Status `DRAFT/PUBLISHED` ok (`V20260910003:31-32`); numeração 0.1/1.0 inexistente (`version_number` inteiro denso, CHECK >= 1) |
| RF12 | Formulários dinâmicos por schema | ✅ | `metadata_json` JSONB + schema de campos (`metadata_definition`) + form dinâmico no frontend |
| RF13 | Versionamento Major/Minor | 🟡 | `version_number` denso (`document_versions`); sem `version_kind` |
| RF14 | Visibilidade condicional (READ só vê publicado) | ⚠️ | Divergente: hoje READ vê rascunho; depende de RF05 |
| RF15 | Check-out com bloqueio exclusivo | ❌ | Inexistente |
| RF16 | Check-in com comentário obrigatório + Major/Minor | ❌ | Inexistente |
| RF17 | Cancelar check-out + destravamento forçado | ❌ | Inexistente |
| RF18 | Edição web via OnlyOffice | ❌ | Inexistente (última etapa do MVP) |
| RF19 | Fluxo offline (check-out→download→desktop→check-in) | ❌ | Base técnica existe (download `GET /{id}/content` + upload de versão `POST /{documentId}/versions`) |
| RF20 | Lixeira soft-delete restore/purge | 🟡 | `documents.deleted_at` existe (`V20260910003:34`); sem endpoints/UI de restore/purge; `folders` sem soft-delete |
| RF21 | Busca estruturada e filtros | 🟡 | Filtros por nome/status/tipo (`GET /internal/documents/filter`); **sem tags, sem campos do JSONB, sem faceta de pasta** |
| RF22 | Download seguro (READ mínimo) | ✅ | `@HasPermission("DOCUMENT_READ")` + `Content-Disposition` sanitizado (`DocumentControllerV1.java:192-226,260-272`) |
| RF23 | Preview na interface | ❌ | Inexistente (última etapa do MVP) |
| RF24 | Conversão Office→PDF assíncrona | ❌ | Inexistente |
| RF25 | Cache permanente de rendition | ❌ | Inexistente |
| RF26 | Visualizador PDF.js + imagens | ❌ | Inexistente |
| RF27 | Leitura via OnlyOffice modo `view` | ❌ | Inexistente |

---

## §4 Requisitos NOVOS (lacunas de negócio) — RF28..RF43

| ID | Requisito | MoSCoW | Justificativa | Risco se ausente no Beta |
|----|-----------|--------|---------------|--------------------------|
| RF28 | Multi-tenancy explícito (resolução central de tenant, isolamento row-level, provisioning/suspensão) | Must | Base existe mas não é requisito formal; testers operam 2 tenants | Testes de isolamento não rastreáveis |
| RF29 | Audit trail append-only (quem/o quê/quando/IP; inclui DOWNLOAD) | Must | ECM sem trilha não é homologável; log SLF4J não é prova | Bloqueia aceite |
| RF30 | Retenção / legal hold / LGPD (direitos do titular, DPIA, expurgo, anonimização) | Should | Passivo legal | Purge acidental destrói prova |
| RF31 | Quotas de storage por plano com enforcement (413/422) | Must | Débito P1 aberto; campo `storage_quota_bytes` existe sem enforcement | Tenant estoura disco |
| RF32 | Permissão de restauração/purge na lixeira | Must | Qualquer membro recuperaria documento sensível | Vazamento via restore |
| RF33 | Política de senha + MFA + gestão de sessões ativas | Should | Conta admin frágil | Comprometimento de conta privilegiada |
| RF34 | Notificações (convite, check-in esperado, compartilhamento) | Should | Fluxo colaborativo silencioso | Usuário não sabe que precisa agir |
| RF35 | Busca avançada (full-text, tags, facets, campos JSONB) | Should | Usuário não acha documento em escala | Adoção baixa |
| RF36 | OCR (texto pesquisável em PDF/imagem) | Should | Depende de RF35 | Busca cega em digitalizados |
| RF37 | Workflow/aprovação (ciclo de aprovação, task inbox) | Could | Pós-Beta | — |
| RF38 | Backup/DR (FS + PG PITR + runbook de restore) | Should | Débito P1 | Perda de bytes irreversível |
| RF39 | Métricas/observabilidade (health, uso, alertas) | Should | Cegueira operacional | Incidente não detectado |
| RF40 | i18n pt-BR + en-US completos | Must | Padrão do projeto | en-US incompleto |
| RF41 | Compartilhamento externo por link temporário assinado | Could | Complementa RNF08 | — |
| RF42 | Governança de evolução de schema de tipo documental | Should | Campo novo quebra leitura legada | Erro em runtime ao ler versão antiga |
| RF43 | Varredura de malware (port `MalwareScanner` hoje no-op) | Should | Upload malicioso aceito | Comprometimento por arquivo malicioso |

---

## §5 Requisitos de segurança normativos (absorver)

### RF-SEC

| ID | Requisito | Prioridade |
|----|-----------|-----------|
| RF-SEC-01 | ACL de nó com 4 níveis cumulativos, maior privilégio, allow-only, herança com flag | P0 |
| RF-SEC-02 | `companyId` (tenant) verificado em TODA query de ACL/CRUD | P0 |
| RF-SEC-03 | 3 tipos de sujeito (USER / GROUP / EVERYONE escopo company) | P0 |
| RF-SEC-04 | break-inheritance exige MANAGE no nó **e** na pasta-mãe + registro de auditoria | P1 |
| RF-SEC-05 | recálculo de ACL em transação atômica no move (anti-TOCTOU, lock na subtree) | P0 |
| RF-SEC-06 | check-out com aquisição atômica (PK única + tratamento de conflito 409) | P0 |
| RF-SEC-07 | comentário obrigatório no check-in (mínimo 10 chars) + registro | P1 |
| RF-SEC-08 | TTL de lock configurável (default 8h) + expiração/limpeza | P0 |
| RF-SEC-09 | callback OnlyOffice validado (JWT/assinatura com segredo compartilhado + `key` de correlação + status enumerado + idempotência) | P0 |
| RF-SEC-10 | URL do documento para o Document Server temporária (TTL curto, single-use) com bloqueio de IP privado/metadata | P0 |
| RF-SEC-11 | container OnlyOffice em rede Docker isolada, sem acesso a DB/Redis/broker | P0 |
| RF-SEC-12 | rendition servida com autenticação obrigatória + `Content-Type: application/pdf` + `X-Content-Type-Options: nosniff` | P0 |
| RF-SEC-13 | deny-list de JWT (`jti`) | P0 |
| RF-SEC-14 | refresh token rotativo com detecção de reuse (NIST 800-63B) | P0 |
| RF-SEC-15 | MFA (TOTP/WebAuthn) para PLATFORM_ADMIN e COMPANY_ADMIN | P1 |
| RF-SEC-16 | purge com confirmação dupla + auditoria | P0 |
| RF-SEC-17 | download bloqueado para item com `deleted_at != null` (só via restore) | P0 |
| RF-SEC-18 | audit trail com actor, ação, recurso, timestamp, IP, detalhes | P0 |

### RNF-SEC

| ID | Requisito | Prioridade |
|----|-----------|-----------|
| RNF-SEC-01 | security headers em toda resposta (CSP, X-Content-Type-Options, X-Frame-Options DENY, HSTS, Referrer-Policy, Permissions-Policy) | P0 |
| RNF-SEC-02 | Swagger/OpenAPI desabilitado em produção ou protegido | P0 |
| RNF-SEC-03 | CORS com allowlist de origens exatas (nunca `*` em produção) | P0 |
| RNF-SEC-04 | rate limiting distribuído (login + upload) | P1 |
| RNF-SEC-05 | quota enforcement antes do upload, 413 + header `X-Quota-Remaining` | P0 |
| RNF-SEC-06 | job de limpeza física de binário (idempotente + auditoria) | P1 |
| RNF-SEC-07 | log de segurança (login sucesso/falha, logout, mudança de permissão, exclusão, acesso negado) sem PII | P0 |
| RNF-SEC-08 | auditoria de dependências no CI (OWASP Dependency-Check + npm audit) | P0 |

---

## §6 Gaps críticos do estado atual

| ID | Gap | Severidade | Evidência (verificada) / correção |
|----|-----|-----------|-----------------------------------|
| G-01 | Swagger `permitAll()` | 🔴 (débito P1) | `security/impl/config/SecurityConfig.java:33` — `/v3/api-docs/**`, `/swagger-ui/**`, `/swagger-ui.html` públicos |
| G-02 | MalwareScanner no-op | 🔴 | `document/impl/.../infra/scan/NoOpMalwareScanner.java:16-18`; chamado em `DocumentServiceImpl.java:114` e `DocumentVersionServiceImpl.java:102` |
| G-03 | Quota sem enforcement | 🔴 (débito P1) | Coluna `storage_quota_bytes BIGINT` (`company/.../V20260903001:23`), campo `CompanyEntity.storageQuotaBytes`; nenhuma checagem em upload. Aliases `maxStorageBytes`/`storageQuotaBytes` mapeados no mesmo campo (`CompanyDomainMapper.java:96-101,190-191`) |
| G-04 | Sem backup do storage de arquivos | 🔴 (débito P1) | Nenhum script/rota de backup do diretório base do `LocalFileSystemContentStorage` |
| G-05 | Logout no-op, sem revogação de sessão | 🔴 | `AuthController.java:54-61` retorna 204 sem revogar; `JwtProvider.revokeToken` só é chamado em change-password (`AuthServiceImpl.java:184`) |
| G-06 | Rate limiting in-memory | 🟡 | `LoginAttemptService`, `RateLimiter` (identity), `DocumentUploadRateLimiter`, `RegistrationRateLimiter`, `CompanyCreateRateLimiter` — todos `ConcurrentHashMap` locais |
| G-07 | JWT efêmero em dev (chaves geradas em runtime) | 🟡 | `JwtProvider.java:176-193` gera keypair RSA 2048 quando `JWT_PRIVATE_KEY`/`JWT_PUBLIC_KEY` ausentes |
| G-08 | Audit trail ausente | 🔴 | Nenhuma entidade/tabela de auditoria no repo |
| G-09 | Security headers ausentes | 🔴 | Sem config de headers em `SecurityConfig`/`WebMvcConfig` |
| G-10 | CORS não configurado | 🔴 | Sem `CorsConfigurationSource`/`@CrossOrigin` no backend |
| G-11 | Refresh token ausente | 🔴 | Só `/internal/auth/login`; sem `/refresh`. Access token TTL 15 min (`JwtProvider.java:40`) |
| G-12 | `jti` **presente**, mas denylist in-memory e não exercitada no logout | 🔴 | **[DIV]** briefing diz "jti ausente". Real: `JwtProvider.java:84,92` emite `jti`; `revoke()` (`:140`) e checagem (`:120-123`) usam `ConcurrentHashMap` local (`:49`); `logout` não invoca `revoke` |
| G-13 | MFA ausente | 🔴 | Nenhum fluxo TOTP/WebAuthn |
| G-19 | ~~**`PermissionInterceptor` só valida `isAuthenticated()` — a string de `@HasPermission` NÃO é confrontada com as roles do usuário. Qualquer usuário autenticado acessa qualquer endpoint.**~~ **FECHADO (2026-10-22)** | ✅ | `PermissionInterceptor.java:54-64` confronta o código de `@HasPermission` com os papéis do principal e nega por papel sem o código e por código desconhecido; `L1EnforcementIT` + `AclSecuritySweepIT` provam. **[REBASELINE 2026-10-22]** |
| G-20 | Sem job de limpeza física de binário | 🟡 | **[DIV]** briefing cita "CleanupJob só marca órfão". Real: **não existe `CleanupJob`**; `ContentRepository.decrementRefCount` (`:63`) apenas decrementa `ref_count`; `ContentStorage.delete` só é chamado em rollback de upload (`DocumentServiceImpl.java:336`). Binário órfão nunca é apagado |

---

## §7 RNF revisados (RNF01–RNF10)

| RNF | Texto original | Texto corrigido | Status real |
|-----|----------------|-----------------|-------------|
| RNF01 | "Spring Boot 3" | Spring Boot 4.1.1 + Java 21 | ✅ BOM `backend/dependencies/pom.xml:8-9,19` |
| RNF02 | RBAC / papéis | 4 roles fixos (PLATFORM_ADMIN, PLATFORM_SUPPORT, COMPANY_ADMIN, COMPANY_MEMBER) | ✅ seed ok; **enforcement real implementado e provado** (G-19 fechado — `PermissionEvaluator`/`PermissionInterceptor`) **[REBASELINE 2026-10-22]** |
| RNF03 | PrimeVue + Sass/SCSS global (`_variables.scss`, `_mixins.scss`, `_document_preview.scss`) | shadcn-vue + Tailwind CSS 3.4 + Design System Pulse | ✅ `frontend/DESIGN.md`; ❌ doc proibido (PrimeVue/Vuetify) |
| RNF04 | Redis para sessões e lock (SETNX) | Lock em PostgreSQL (ADR-009); Redis só em fase multi-instância | 🔴 Redis inexistente; decisão aberta §12-6 |
| RNF05 | Camada de storage plugável | Strategy port `ContentStorage` + `LocalFileSystemContentStorage` | 🟡 FS local ok; adapters S3/Azure/GCP ausentes (Won't no MVP) |
| RNF06 | Soberania/LGPD | OnlyOffice on-premise (Docker isolado); dados não saem do tenant | 🟡 sem DPIA/legal hold; retenção ausente (RF30) |
| RNF07 | Custo zero de licença | PDF.js + OnlyOffice Community | ✅ decisão de stack |
| RNF08 | BCrypt + JWT + URL assinada | BCrypt ok + JWT RS256 ok; URL temporária assinada | 🟡 BCrypt/JWT ✅; URL assinada ❌ |
| RNF09 | Empacotamento Docker/Compose | Dockerfile + docker-compose do repo | ❌ inexistente no repo |
| RNF10 | i18n | vue-i18n `legacy:false`, pt-BR default + en-US | 🟡 pt-BR ✅; en-US parcial |
| RNF (metadados) | "metadados dinâmicos em JSONB" | `document_type` + `metadata_definition` relacionais + `metadata_json JSONB` por versão | 🟡 **índice GIN ausente** em `document_versions.metadata_json` — decidir índice (§12) |

---

## §8 MoSCoW

**Must**
- RF01 (ok), RF02 (tornar `@HasPermission` real), RF03 (ok), RF04, RF05, RF06, RF07, RF08, RF09 (ok), RF10 (ok), RF11, RF12 (ok), RF13, RF14, RF15, RF16, RF17, RF20, RF21 (tags), RF22 (ok), RF31, RF32, RF40.
- RF23, RF24, RF25, RF26, RF18, RF27 — **última etapa do MVP**.
- RF28, RF29.
- **RF-SEC P0 (Must obrigatório):** RF-SEC-01, RF-SEC-02, RF-SEC-05, RF-SEC-06, RF-SEC-09, RF-SEC-10, RF-SEC-13, RF-SEC-14, RF-SEC-16, RF-SEC-17, RF-SEC-18 + RNF-SEC-01, RNF-SEC-02, RNF-SEC-03, RNF-SEC-05, RNF-SEC-07.

**Should:** RF30, RF33, RF34, RF35, RF36, RF38, RF39, RF42, RF43.

**Could:** RF37, RF41, operações em lote, assinatura digital.

**Won't (explícito no MVP/Beta):** adapters S3/Azure/GCP, Solr full-text, RabbitMQ/Quartz/outbox, SSO/LDAP/SAML, app mobile, multi-região/HA, IA/classificação, ACL por propriedade (property-level).

---

## §9 Corte de release — Épicos

| Épico | RFs | MVP (Beta testável) | Beta+1 | Pós-Beta |
|-------|-----|---------------------|--------|----------|
| E1 ACL de nó (`access-control`) | RF04–RF08, RF14, RF32 | MVP completo | property-level ACL | deny explícito |
| E2 Hierarquia | RF09, RF28 | ✅ done + multi-tenancy formal | — | deleção em lote |
| E3 Documentos core | RF10–RF12, RF22 | ✅ done | — | — |
| E4 Ciclo de vida/versão/check-out | RF11, RF13, RF15–RF17 | MVP sem o fluxo offline | RF19 offline fallback | — |
| E5 Preview/Rendition/OnlyOffice | RF23–RF27, RF18 | MVP: PDF.js + imagens + conversão + cache (**última etapa**) | OnlyOffice edit/view | edição colaborativa avançada |
| E6 Storage | RNF05 | FS local + enforcement | adapter S3/MinIO | Azure/GCP |
| E7 Busca | RF21 | estruturada + tags | full-text + OCR (RF35/36) | — |
| E8 Lixeira | RF20, RF32 | restore/purge + permissões (documentos) | lixeira de pastas | retenção/legal hold |
| E9 Audit/Compliance | RF29 | append-only + download | LGPD/DPIA | assinatura digital |
| E10 Operação | RF31, RF39, RF40, RF38 | quota enforced + i18n + health | backup/DR + métricas | multi-região |

**Critério do corte:** "liberável para testes com valor real de ECM" = um tester consegue, sem jargão, **organizar, versionar, trancar, editar, visualizar, compartilhar, buscar, excluir e restaurar** documentos entre usuários de um tenant, com **ACL real** e **trilha de auditoria**.

**Sequência recomendada (RICE × risco):** E9 → E8 → E10 → E7 → E1 → E4 → E6 → E5. (E1/E4 são Must apesar do score RICE menor; ordem governada por risco.)

---

## §10 Definition of Ready / Definition of Done / Release Acceptance

### Definition of Ready (por épico)
- SPEC + PLAN + TASKS gerados por épico.
- ADRs ratificados (os 4 da Fase 0 + os cabeados ao épico).
- Contratos `internal/v1` + error codes definidos.
- Migrations Flyway ordenadas + `SchemaAlignmentTest` previsto (ver `.agents/rules/db-migration-flyway.md`).
- Chaves i18n pt-BR/en-US definidas antes do código.
- Estratégia de teste: unit ≥80% service / ≥90% domain + IT por controller.
- Baseline harness verde: `mvn clean install -Dintegration.test.skip=false -Pintegration` → 0 falhas.

### Definition of Done (por épico)
- Suite completa verde + frontend `npm run test:run` / `npm run build` 0 erros.
- E2E greenfield (wipe DB + re-cadastro 12 passos + ACL + check-out), Network sem `/api/api/`, sem 4xx/5xx, Console 0 erro.
- `fullstack-code-reviewer` zero 🔴 (🟡 justificados).
- Zero P1 aberto no domínio.
- `brain_store` de lições executado.
- `.doc/` consolidado + `workflow-state.json` atualizado.
- Processos `:8080`/`:5173` encerrados.
- Screenshots em `.spec/{feature}/harness/`.

### Release Acceptance (fluxo ponta-a-ponta)
cadastro → login → select company → criar pasta A/B → upload (DRAFT) → publicar → nova versão → check-out → download → check-in (comentário) → preview PDF → compartilhar ACL (grupo READ no nó) → usuário B vê só publicado → buscar por tag/metadado → excluir → lixeira → restaurar.

---

## §11 BDD — 12 cenários

| # | Cenário | Given | When | Then |
|---|---------|-------|------|------|
| 1 | Herança ACL + recálculo no move | Pasta A com grant GROUP G=READ; doc D em A | Move D para B (sem grant próprio) | Resolução de D passa a considerar D + ancestrais de B; grants próprios de D apagados; auditoria registrada |
| 2 | Maior privilégio entre grants | Usuário U em G1=READ e G2=MANAGE no nó N | U acessa N | Efetivo = MANAGE (`max(level)`) |
| 3 | Visibilidade condicional de rascunho | Doc D em DRAFT; U só com READ | U faz `GET /documents/{id}` | 404 uniforme (não 403, não 200) |
| 4 | Check-out exclusivo | Doc D livre; U1 faz check-out | U2 tenta check-out de D | 409 (unique violation na PK `document_id`) |
| 5 | Check-in com comentário obrigatório | D em LOCKED por U1 | U1 faz check-in sem comentário (ou < 10 chars) | 400/422; com comentário ≥ 10 chars → nova versão |
| 6 | Force unlock por MANAGE + auditoria | D em LOCKED por U1; U2 com MANAGE | U2 chama `POST /lock/force` | Lock liberado + registro de auditoria (ator, motivo) |
| 7 | Major/Minor | D em v1.3 | Check-in MINOR → v1.4; check-in MAJOR → v2.0 | `version_kind` persistido; numeração conforme regra |
| 8 | Restore autorizado | Doc D com `deleted_at != null` | U sem MANAGE chama restore; U com MANAGE chama restore | Sem permissão → 403; com permissão → restaurado, sem criar versão nova |
| 9 | Quota enforced | Tenant com quota esgotada | Upload de arquivo | 413 + `X-Quota-Remaining`; **nenhum byte persistido** |
| 10 | Download auditado | Doc D publicado | U com READ baixa `GET /{id}/content` | 200 + evento de audit trail com actor/ação/recurso/IP |
| 11 | Acesso cross-tenant | Doc D do tenant A | Usuário do tenant B consulta D | 404 uniforme (nunca 403, nunca dado de A) |
| 12 | Preview gera rendition e reutiliza cache | Doc PDF sem rendition | Preview 1 → gera `PENDING→READY`; Preview 2 | Segunda chamada reusa cache por `versionId` (sem reconversão) |

---

## §12 Decisões abertas (para o portão)

| # | Decisão | Recomendação |
|---|---------|--------------|
| 1 | Enforcement real dos 27 codes de `@HasPermission` no MVP (L1) | **FEITO** — implementado e provado por IT (a matriz tem 27 codes; `L1EnforcementIT`). **[REBASELINE 2026-10-22]** — *histórico: a decisão anotava "hoje decorativo — G-19"* |
| 2 | Backfill da ACL: `EVERYONE→READ` + `COMPANY_ADMIN→MANAGE` na root vs `CREATOR→MANAGE` owner-only | **Primeiro + auto-grant MANAGE ao criador** (Beta testável; não amarrar acesso) |
| 3 | Sujeito de ACL = `company_user` (membership) | Confirmar |
| 4 | `PLATFORM_SUPPORT` com bypass L2 somente READ | Confirmar |
| 5 | `version_kind` (`MAJOR`/`MINOR`) em `document_versions` default `MINOR` | Confirmar |
| 6 | Lock em PostgreSQL (ADR-009) | Confirmar |
| 7 | TTL do lock: 8h default vs outro valor + heartbeat no Beta | 8h; heartbeat em Beta+1 |
| 8 | OnlyOffice: quem opera o container; entra em `docker-compose` do repo? | Definir dono do deploy; compose no repo |
| 9 | Purge físico do binário: `CleanupJob` manual no MVP vs `@Scheduled` single-instance | Manual no MVP; `@Scheduled` single-instance em Beta+1 |
| 10 | Audit trail: tabela PostgreSQL agora vs evento/log até Beta+1 | **Tabela PostgreSQL agora** |
| 11 | Tabela `document_rendition` no MVP vs só cache em FS por convenção de chave | Tabela no MVP (rastreável) |
| 12 | MFA: infra/endpoint no MVP com enforcement em Beta+1 vs enforcement no MVP | **Infra no MVP, enforcement em Beta+1** |
| 13 | Lixeira: política de retenção + aviso ao usuário | Default 30 dias |
| 14 | Limite de preview acima do qual só download | Sugestão 50 MB |
