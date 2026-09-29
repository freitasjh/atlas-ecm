# Proposal — E1 `access-control` (ACL de nó)

> **ID**: `ecm-acl-access-control`
> **Épico**: E1
> **Status**: `Draft` — aguardando ratificação (R6/R7 + portão P1→P2)
> **Author**: developer-engineer (compilador de spec, Fase 1)
> **Date**: 2026-09-16
> **Source**: `.doc/especificacao-requisitos-ecm.md` (§3 RF04–RF08/RF14, §5 RF-SEC-01..05, §6 G-19, §8 MoSCoW, §9 épicos, §11 BDD), `.doc/roadmap-mvp-beta.md`, `.doc/arquitetura-backend.md` (delta ECM MVP/Beta), `.doc/especificacao-sistema.md` (delta) + código verificado no repositório em 2026-09-16
> **Decisões ratificadas pelo usuário (2026-09-16)**: D1–D9 abaixo

---

## 1. Contexto e problema

### 1.1 Estado atual (verificado no código)

| ID | Achado | Evidência |
|----|--------|-----------|
| **G-19** | `@HasPermission` é **decorativo**: `PermissionInterceptor.preHandle` só verifica `isAuthenticated()`; a string `required.value()` é usada apenas em log | `security/impl/.../interceptor/PermissionInterceptor.java:33-44,52-55` |
| **ACL inexistente** | Não existe tabela, entidade, serviço ou resolução de permissão por nó | nenhum BC `access-control` no reactor (`backend/pom.xml:16-27`) |
| **`Role`/`RoleType` prontos** | 4 roles seed (`PLATFORM_ADMIN`, `PLATFORM_SUPPORT`, `COMPANY_ADMIN`, `COMPANY_MEMBER`); `CompanyUserRole` liga membership↔role | `identity/.../V20260903002__create_identity.sql`, `Role.java`, `RoleType.java` |
| **Roles já chegam no JWT** | claim `roles` emitida em `JwtProvider.generateToken` (`:85,98`) e exposta em `AuthenticatedPrincipal.getRoles()` | `JwtProvider.java:98`, `AuthenticatedPrincipal.java:37-39`, `LoginResponseDTO.java:22`, `MeResponseDTO.java:18` |
| **`companyUserId` já no principal** | `JwtAuthenticationFilter` constrói `AuthenticatedPrincipal(..., claims.companyUserId(), ...)` | `JwtAuthenticationFilter.java:46`; `TokenClaims.java:5` |
| **`CompanyContext` sem `companyUserId`** | ThreadLocal guarda `companyId`, `userId` (app_user), `roles` — **não** guarda o id do membership | `CompanyContext.java:8-10,15-19` |
| **`Invalid` Caminho do nó existe** | `folders.path` materialized path (`/<rootId>/<id>/.../`), `depth 0..20`, root física por tenant | `FolderEntity.java:34-38`; `V20260910005__create_folders.sql` |
| **Grupos prontos** | `organization_group` + `group_member` (`company_user`), status `ACTIVE/INACTIVE/BLOCKED`, eventos `GroupCreated`/`MemberAdded`/`MemberRemoved` | `GroupEntity.java:16`, `GroupMemberEntity.java:15`, `GroupStatus.java`, `organization/api/events/*` |
| **Evento `GroupDeleted` ausente** | `GroupServiceImpl.delete` **não publica** evento | `GroupServiceImpl.java:226-246` (só log) |

### 1.2 Requisitos de negócio não atendidos

- **RF04** ACL 3 sujeitos (usuário/grupo/everyone) — ❌ inexistente.
- **RF05** níveis cumulativos READ1/WRITE2/DELETE3/MANAGE4 — ❌ inexistente.
- **RF06** política de maior privilégio (`max(level)`) — ❌ inexistente.
- **RF07** allow-only (sem negação concedida) — ❌ inexistente (nada a negar).
- **RF08** herança + recálculo no move — ❌ inexistente (move existe, sem ACL).
- **RF14** visibilidade condicional (READ só vê publicado) — ⚠️ divergente: hoje READ vê rascunho.
- **RF32** permissão de restore/purge na lixeira (consumida por E8) — ❌ inexistente.
- **RF-SEC-01..05** (ACL normativa), **RF02/RNF02** (RBAC real).

### 1.3 Ameaça

Qualquer usuário autenticado — inclusive `COMPANY_MEMBER` de outro setor — acessa **qualquer endpoint** hoje: CRUD de grupos, suspensão de empresa, upload, download de conteúdo alheio, exclusão. A correção de G-19 (L1) sem L2 apenas troca "qualquer autenticado" por "qualquer membro do tenant". Ambas as camadas são necessárias para um ECM homologável.

---

## 2. Objetivo e não-objetivos

### 2.1 Objetivo

Entregar o BC **`access-control`** com ACL de nó (grant por sujeito em folder/document), resolução por herança com maior privilégio, e **enforcement real em 2 camadas**:

- **L1** — `@HasPermission` confrontado com as roles do principal (`PermissionCatalog` + avaliador), corrigindo G-19.
- **L2** — node gate: `require(subject, node, minimumLevel)` + resolução por path; `PLATFORM_ADMIN` ignora L2; `PLATFORM_SUPPORT` ignora L2 apenas em READ.

Com APIs `internal` de gestão de grants, backfill na root, auto-grant do criador, herança com break-inheritance, e preservação de acesso no move.

### 2.2 Não-objetivos (explícitos)

| Fora de escopo | Onde entra |
|----------------|------------|
| **DENY explícito** / negação concedida | Pós-Beta (ADR-008, `.doc/especificacao-requisitos-ecm.md` §9) |
| **ABAC** / ACL por propriedade (property-level) | Beta+1 |
| **Audit trail em tabela** de mudanças de grant | Épico **E9** (aqui: log SLF4J + evento) |
| **Cache de ACL** (Redis/Caffeine) | Pós-MVP (sem cache no MVP — decisão ratificada) |
| **Lixeira** restore/purge | Épico **E8** (E1 só fornece o gate MANAGE) |
| **Check-out/check-in/lock** | Épico **E4** (ADR-009) |
| **Enforcement de quota / headers / CORS** | Épico **E10** |
| **Departamento como sujeito** | Não existe BC `organization.department`; sujeitos MVP = USER/GROUP/EVERYONE |
| **`/me/permissions` dedicado** | Rejeitado no MVP (ver §3.2) |

---

## 3. Alternativas avaliadas e rejeitadas

### 3.1 Subpacote dentro de `document` vs BC próprio `access-control`

| Alternativa | Prós | Contras | Veredito |
|-------------|------|---------|----------|
| Subpacote `document/{api,impl}` (`accesscontrol/`) | 0 módulo Maven novo; sem ciclo | ACL governa **todo nó** (folder+document) e será consumida por `search`, `trash`, `workflow`; acopla o avaliador puro a um BC de conteúdo; extração futura arrasta metade do módulo | **Rejeitada** |
| **BC `access-control/{api,impl,dbupdate,web/internal}`** | Coesão (RBAC+ACL), extração futura limpa, dependências acíclicas via `api`, evento para revogação em massa | 1 contexto a mais no reactor; `document/impl → access-control/api` | **Aceita (ADR-012)** |

### 3.2 `subject_type`+`subject_id` polimórfico vs 3 FKs com CHECK

| Alternativa | Prós | Contras | Veredito |
|-------------|------|---------|----------|
| `subject_type VARCHAR` + `subject_id UUID` único | 1 coluna; extensível a "department" futuro | **Perde FK e integridade referencial** (delete de `company_user`/grupo deixa grant órfão sem cascade); impede 3 índices únicos parciais corretos; validação de tenant só em app | **Rejeitada** |
| **3 colunas FK + 2 CHECKs** (`chk_node_grant_single_subject`, `chk_node_grant_subject_type`) | `ON DELETE CASCADE` real em user/grupo; índices únicos parciais por sujeito; invariante no DB | 2 colunas nulas por linha (irrelevante) | **Aceita (ADR-012)** |

> `resource_id` permanece **polimórfico lógico** (sem FK) — folders e documents vivem em BC diferente (`document`) e `access-control/impl` **não pode** importar `document`. O 404 uniforme de tenancy é responsabilidade do chamador (`document`) antes do gate L2.

### 3.3 Materializar nível no nó vs resolver por query

| Alternativa | Prós | Contras | Veredito |
|-------------|------|---------|----------|
| Coluna `effective_level` no nó recalculada em cada grant/move | Leitura 1 coluna | **Explosão combinatória** (nível depende do sujeito — não do nó); move/grant dispararia recálculo de toda a subtree × todos os sujeitos; risco de drift | **Rejeitada** |
| **Resolver por query** (`MAX(level)` + `GROUP BY resource_id`) | Verdade única na tabela; sem drift; move não recalcula nível (só apaga grants da subtree) | 1 query extra por página (`resolveBatch`) | **Aceita (ADR-012)** |

### 3.4 `@PreAuthorize`/`@EnableMethodSecurity` vs estender `PermissionInterceptor`

| Alternativa | Prós | Contras | Veredito |
|-------------|------|---------|----------|
| `@PreAuthorize("hasRole(...)")` + `@EnableMethodSecurity` | Padrão Spring Security | Projeto já tem `@HasPermission` em **25 códigos** e um interceptor próprio; migrar = reescrever todos os controllers + perder o catálogo; `@PreAuthorize` não natural para o par L1×L2 por nó | **Rejeitada** |
| **Estender `PermissionInterceptor`** + `PermissionCatalog` (code→roles) | Zero mudança nos controllers; comportamento uniforme 403; testável isoladamente | Interceptor precisa de `PermissionCatalog` (bean) | **Aceita (ADR-013)** |

### 3.5 Redis vs PostgreSQL para a resolução (referência ADR-009)

Sem cache de ACL no MVP (decisão ratificada). Resolução direta em PostgreSQL (mesma transação, consistência forte com os grants). Redis fica para fase multi-instância. **ADR-009** já usa PostgreSQL para lock — padrão do projeto no MVP.

---

## 4. Escopo entregue, impacto por BC e corte MVP vs Beta

### 4.1 Escopo entregue (E1)

1. BC `access-control` (4 módulos Maven) + tabela `node_grant`.
2. Resolução de ACL (nó + ancestrais via `folders.path`), allow-only, `max(level)`.
3. APIs de gestão de grants (GET/PUT/DELETE) para folders e documents.
4. `inherit_permissions` em `folders` e `documents` (break-inheritance).
5. **L1 real**: `PermissionCatalog` (25 codes × 4 roles) + avaliador no `PermissionInterceptor`.
6. Integração com `document`: `require` nas operações, auto-grant do criador, `effectiveBatch` nas listagens, move-reset atômico.
7. Backfill na root (`EVERYONE→READ` + `COMPANY_ADMIN→MANAGE`) + `RootGrantSeeder` (tenants novos) + fallback do criador.
8. Eventos de revogação em massa (`MemberRemoved`, `GroupDeleted` — este **criado**).
9. Frontend: `AclPanel`, `UserRoleModal`, `AccessDeniedView`, `RequestAccessModal`, gating, i18n.
10. Migração dos ITs legados de `standaloneSetup` → contexto Spring (para exercitar o filter chain).

### 4.2 Impacto por BC

| BC | Impacto | Dependência |
|----|---------|-------------|
| **`access-control` (novo)** | 4 módulos; `api` puro; `impl` (entity/repo/service/resolver/seeder); `dbupdate` (2 migrations); `web/internal` (controllers ACL) | `commons/api`, `identity/api`, `organization/api`, `company/api`, `commons/impl` |
| **`document`** | `render`: chamadas `require`; `inherit_permissions`; auto-grant; move-reset; `effectiveBatch`; DTO com `effectivePermission`; `FolderServiceImpl`/`DocumentServiceImpl`/`DocumentVersionServiceImpl` | `access-control/api` (nova), sem ciclo |
| **`organization`** | novo evento `GroupDeleted` em `api` + publish no delete; nova query `GroupMembershipQuery` em `api` (grupos ativos do `company_user`) | — |
| **`security`** | `PermissionInterceptor` passa a confrontar o catálogo; `WebMvcConfig` inalterado; `security/impl` **não** depende de `access-control` — `PermissionCatalog` vive em **`security/impl`** (pacote `br.com.fusionlf.ecm.security.impl.permission`), `HasPermission` permanece em `security/api` (C7) | — |
| **`commons`** | `CompanyContext` ganha `companyUserId` (+ set/get/clear) | — |
| **`bootstrap`** | agrega `access-control-*`; `application.properties` += `classpath:db/migration/access-control` | — |

### 4.3 Corte MVP vs Beta

| Item | MVP (E1) | Beta/Beta+1 |
|------|----------|-------------|
| Níveis cumulativos 1..4, `max(level)`, allow-only | ✅ | — |
| 3 sujeitos (USER/GROUP/EVERYONE) | ✅ | + DEPARTMENT (quando `organization.department` existir) |
| Herança + break-inheritance com dupla validação | ✅ | — |
| Move-reset (apaga grants da subtree + `inherit=true`) com auditoria | ✅ | — |
| Enforcement L1 (25 codes) | ✅ (Release A) | — |
| Enforcement L2 atrás de feature flag | ✅ código; flag `false` no Release A, `true` no Release B | — |
| Cache de ACL | ❌ | Redis/Caffeine |
| DENY explícito | ❌ | Pós-Beta |
| Property-level ACL | ❌ | Beta+1 |
| Audit trail por tabela | ❌ (log + evento) | E9 |

---

## 5. Riscos e mitigações

| # | Risco | Nível | Mitigação |
|---|-------|-------|-----------|
| R1 | **Lockout por backfill**: ligar L2 sem grants torna conteúdo existente inacessível | 🔴 | Backfill na root (`EVERYONE→READ`) na própria migration + `RootGrantSeeder` para tenants novos + auto-grant MANAGE ao criador + **rollout em 2 releases** (L1 primeiro) + feature flag default `false` (R7) |
| R2 | **N+1** na resolução (listas de pastas/documentos) | 🟡 | `resolveBatch`/`effectiveBatch`: 1 SQL extra por **página**; `effectivePermission` como campo do DTO; proibido consultar por item |
| R3 | **Escalada de privilégio via `GROUP_MANAGE_MEMBERS`**: usuário com esse L1 code adiciona a si mesmo (ou a cúmplice) a um grupo com MANAGE num nó | 🔴 | No MVP, `GROUP_MANAGE_MEMBERS` **não** é concedido a `COMPANY_MEMBER` (só ADMIN); documentar que editar membros de grupo é operação administrativa; teste de segurança explícito |
| R4 | **TOCTOU no move**: grant concedido durante o move para a subtree | 🟡 | `move-reset` na mesma transação (`REQUIRED`) + **lock da subtree** (`SELECT ... FOR UPDATE` por nó, ou `pg_advisory_xact_lock`, adquirido **antes** do delete); ordem: lock nó → recompute path → lock subtree → apaga grants da subtree → `inherit=true` → publica evento. Lock de 1 linha (`repository.lockForUpdate`) é **insuficiente** (C3) |
| R5 | **Consistência L1×L2**: L1 libera `FOLDER_WRITE` e L2 (sem flag) não barra escrita global | 🔴 | R7 (Release A liga só L1; L2 no Release B) + mapa L1 mínimo do MEMBER (R6) + testes L1×L2 combinados |
| R6 | **`inherit=false` órfão**: nó com break-inheritance sem nenhum grant próprio → ninguém acessa | 🟡 | No PUT de `inherit=false`, exigir ≥1 grant próprio (ou avisar na UI — DEC-UX-21); `RootGrantSeeder`/raiz nunca herda de lugar nenhum (raiz sem pai) |
| R7 | **Migração de ITs legados quebra a suíte** (**14** ITs em `standaloneSetup` passam a subir contexto) | 🟡 | Fase F0 dedicada; `DatabaseCleaner.reset()` + factories; helper `grantRootManage()` nos ITs de `document` |
| R8 | **`PLATFORM_ADMIN` com falso sentimento de acesso total** (bypass L2) | 🟢 | DEC-UX: não exibir `AclPanel` para admin de plataforma ou exibir aviso "seu acesso de plataforma ignora estas permissões" |
| R9 | **Excesso de 403 após ligar L1** | 🟡 | Copy orientando contato com o admin + `RequestAccessModal` (DEC-UX-19) |
| R10 | **Nó de outro tenant via `resource_id`** | 🔴 | Chamador (`document`) resolve o nó com `companyId` do contexto **antes** do gate; 404 uniforme (nunca 403) |
| R11 | **`subject_everyone` sem tenant** | 🟡 | Toda query filtra `company_id`; `GrantRequest` valida sujeito no mesmo tenant; teste `EVERYONE` cross-tenant |
| R12 | **Cap de grants / payload gigante** | 🟢 | PUT cap **200 grants** por chamada (422 `TOO_MANY_GRANTS`); `@Valid` |

---

## 6. Decisões de UX vinculantes (tabela resumida)

> Fonte: parecer do `ux-designer` (Fase 0) + addendum (Fase 1). Todas vinculantes; o PLAN/TASKS/implementação DEVEM espelhar.

### 6.1 Fase 0 — DEC-UX-01..14

| ID | Decisão |
|----|---------|
| DEC-UX-01 | Painel de ACL é **drawer** (não modal) |
| DEC-UX-02 | Alterar herança exige **confirmação** explícita |
| DEC-UX-03 | Major/Minor explicado em linguagem simples (não jargão) |
| DEC-UX-04 | Preview inline na listagem/detalhe |
| DEC-UX-05 | Editor OnlyOffice embutido (E5b) |
| DEC-UX-06 | Lixeira é **página separada** (E8) |
| DEC-UX-07 | Filtros com `BaseSearchFilter` + `FilterTags` |
| DEC-UX-08 | Badge de edição (check-out) em variante warning (E4) |
| DEC-UX-09 | Conflito de check-out abre **somente leitura** (E4) |
| DEC-UX-10 | Deep links preservados |
| DEC-UX-11 | Empty state com CTA |
| DEC-UX-12 | **Nenhum PrimeVue/Vuetify/SCSS** — shadcn-vue + Tailwind + Pulse |
| DEC-UX-13 | Estados loading/empty/error obrigatórios |
| DEC-UX-14 | a11y AA: foco visível, aria-labels, teclado, contraste |

### 6.2 Fase 1 (addendum E1) — DEC-UX-15..22

| ID | Decisão |
|----|---------|
| DEC-UX-15 | `UserRoleModal` vive em `/users` (coluna "Papel" + ação "Gerenciar papel") |
| DEC-UX-16 | Papel de plataforma é **read-only** para `COMPANY_ADMIN` |
| DEC-UX-17 | Papéis COMPANY em **radio exclusivo** |
| DEC-UX-18 | 403 de sistema → `/access-denied`; 403 de ACL → **tooltip inline** (nunca toast de erro) |
| DEC-UX-19 | Pedido de acesso = **copiar mensagem** (sem notificações no MVP) |
| DEC-UX-20 | Grants de backfill são editáveis com confirmação ("PERMISSÕES PADRÃO DO ESPAÇO") |
| DEC-UX-21 | Break-inheritance exige **checkbox** de reconhecimento |
| DEC-UX-22 | Badges de papel usam variantes existentes (sem cores novas) |

### 6.3 Riscos de UX capturados

- Confusão entre **papel** (L1) e **permissão de item** (L2) → separar visualmente; explicar em tooltip.
- `PLATFORM_ADMIN` com falso sentimento de acesso total → aviso no painel.
- Densidade do painel em **375px** → limitar a 5 grants + "ver todos"; formulário em **bottom sheet**.
- Excesso de 403 após ligar L1 → copy orientando contato com admin.

---

## 7. Decisões ratificadas (entrada da SPEC)

| # | Decisão | Status |
|---|---------|--------|
| D1 | Enforcement L1 real dos 25 codes no MVP (corrige G-19) | ✅ ratificada |
| D2 | ACL de nó é MVP | ✅ ratificada |
| D3 | Backfill `EVERYONE→READ` + `COMPANY_ADMIN→MANAGE` na root + auto-grant MANAGE ao criador | ✅ ratificada |
| D4 | Sujeito = `company_user` | ✅ ratificada |
| D5 | `PLATFORM_ADMIN` ignora L2; `PLATFORM_SUPPORT` ignora L2 só em READ | ✅ ratificada |
| D6 | Lock PG (ADR-009) — fora deste épico | ✅ ratificada |
| D7 | Stack SB 4.1.1 / Java 21 / PG+Flyway; Vue 3 + shadcn-vue + Tailwind + Pulse | ✅ ratificada |
| D8 | Sem cache de ACL no MVP | ✅ ratificada |
| D9 | Paths reais `/internal/...` (sem `/v1`); frontend segue services atuais | ✅ resolvida pelo orquestrador (R1) |
| D10 | `effectivePermission` no DTO; sem `/me/permissions`; `resolveBatch` 1 SQL/página | ✅ resolvida (R2) |
| D11 | Grupo não-`ACTIVE` (INACTIVE/BLOCKED) não conta na resolução | ✅ resolvida (R3) |
| D12 | `EVERYONE` é sempre explícito (allow-only) | ✅ resolvida (R4) |
| D13 | Migrar ITs legados de `standaloneSetup` para contexto Spring | ✅ resolvida (R5) — débito herdado |
| D14 | Rollout em 2 releases (A=L1; B=L2 atrás de flag) | ⏳ **PENDENTE RATIFICAÇÃO (R7)** |
| D15 | Mapa L1 de `COMPANY_MEMBER` (`*_READ`+`FOLDER_WRITE`+`FOLDER_MOVE`+`DOCUMENT_WRITE`) | ⏳ **PENDENTE RATIFICAÇÃO (R6)** |
