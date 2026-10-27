# JIRA BOARD — Atlas ECM

## frontend-auth-onboarding (Fase 2 — SPEC aprovada)
- [x] Batch 1 — parecer ux-designer (Pulse, fluxos /login /register /select-company, guards, i18n)
- [x] Batch 2 — PROPOSAL + SPEC frontend (111 + 317 linhas, score 9.2/10, security pass)
- [x] Batch 3 — PLAN (190l) + TASKS (269l, 28 microtasks, T0 spike bloqueador)
- [x] Batch 4 — spike T0 CONTRACT.md (312l, Q1..Q4, 4 bloqueios)
- [ ] Batch 5 — decisão bloqueios + scaffold T1 (pendente aprovação)
- [ ] Batch 4 — telas login/cadastro + guards + harness visual (pendente)

## onboarding-public (B1 análise)
- [x] B1 — causa raiz R1..R6 + TASKS 229l + solução (ii) registrations
- [ ] B2 — implementação (pendente aprovação B1→B2)

## onboarding-public (B3 review)
- [x] B2 implementação (registrations + SecurityConfig + handler, 196 testes)
- [x] B3 review + loop 2 🔴 corrigidos, re-review zero 🔴
- [ ] B4 suite final qa-engineer + fechamento (pendente aprovação)

## onboarding-public (B4 harness)
- [x] B4 H1 PASS (199+46, 0 falha)
- [ ] H3 E2E BLOCKED (Boot sem datasource/JWT props)
- [ ] 8 gaps B3 documentados (nenhum exige fix imediato)

## onboarding-public (B4 fechamento)
- [x] H1 PASS + H3 13/13 + fixes schema re-aprovados
- [x] Bug Completed

## tech-debt TD-01
- [x] TD-01 checklist entidade×migration (SchemaAlignmentTest 4 + docs, review zero 🔴)

## frontend T1 scaffold
- [x] T1 AO-FE-01..06 (Vite+Pulse+i18n+router+axios+models, 12 testes, build verde)
- [x] Review + loop 1🔴 corrigido, re-review zero 🔴
- [ ] T2 auth core (pendente aprovação)

## frontend T2 auth core
- [x] T2 AO-FE-07..13 (interceptors, stores, guards, login, select-company, favicon — 45 testes, build verde)
- [x] Review APPROVED zero 🔴 (2 🟡 não bloqueadores → T3)
- [ ] T3 wizard cadastro (pendente aprovação)

## frontend T3 wizard
- [x] T3 AO-FE-14..20 (wizard 4 steps, ViaCEP, strength, 409/400 parser — 71 testes, build verde)
- [x] Review APPROVED zero 🔴 (4 🟡 → T4)
- [ ] T4 polish + harness visual backend UP (pendente aprovação)

## frontend T4 polish+harness
- [x] T4 (4 🟡 resolvidos, 73 testes, build verde, backend UP 201+JWT real)
- [x] Review APPROVED zero 🔴 (1 🟡 composable futuro)
- [ ] Bug backend registrations 500 sem address/timezone (pendente decisão)

## bugfix registrations defaults
- [x] Fix 500→201/400 (defaults 3 camadas) + testes (6+1+2+1)
- [x] Review APPROVED zero 🔴 (1 🟡 constante única — futuro)
- [ ] Verify Fase 5 (pendente aprovação)

## frontend correção UX (2026-09-06)
- [x] Parecer ux-designer (DEC-01..06, 10 correções priorizadas)
- [ ] Correções developer-engineer (pendente aprovação)

## frontend correção UX (retomada pós-opencode)
- [x] Correções DEC-01..06 (split, sem cadastro público, /companies superusuário, sidebar por role)
- [x] Review APPROVED zero 🔴 (107 testes, build 0 erros)
- [ ] Harness visual por tela (pendente aprovação)

## harness visual (2026-09-06)
- [x] 10 telas com screenshot (login/companies/new/sidebar, 1280+375)
- [x] Backend UP, fluxo login real, i18n pt-BR, processos informados (pre-existentes mantidos)
- [ ] D1 backend filter 400 + D2-D4 frontend (pendente decisão)

## lote D1–D4 (2026-09-06)
- [x] D1 clamp Pageable + IT cap + D2 trade_name + D3 shell + D4 aria
- [x] Review APPROVED zero 🔴 (backend 22/22, frontend 110/110)
- [ ] Verify + archive + commit (pendente aprovação)

## seed admin + responsivo (2026-09-06)
- [x] DevAdminSeeder dev-only + login 200 JWT
- [x] Loop 2 🔴 corrigidos, re-review zero 🔴
- [x] Responsivo list/form/drawer + screenshots
- [ ] Follow-ups: TokenProvider, @Autowired redundante (propostos)

## company-create-lock (B1 análise)
- [x] B1 — causa raiz checkIdor:269-275 + TASKS 91l + solução bypass PLATFORM_ADMIN
- [ ] B2 — implementação (pendente aprovação B1→B2)

## company-create-lock (B2+B3 fechamento)
- [x] Bypass isPlatformAdmin + escopo filter + seed via migration (não seeder)
- [x] Review APPROVED zero 🔴/🟡 (34/34 testes)
- [x] Bug Completed

## registration-extraction (fase 1)
- [x] T1→T7 (BC registration api/impl/web, TokenIssuer A, MOVE 12 arquivos)
- [x] Review APPROVED zero 🔴/🟡 (36 testes, smoke 201+JWT)
- [ ] Verify + archive + commit (pendente aprovação)

## security-extraction (fase 2, planejamento)
- [x] Plano 4 tasks/11 microtasks (advice + teste órfão + delete JwtPrincipal)
- [ ] Implementação (pendente aprovação)

## extraction Verify+Archive (2026-09-07)
- [x] Verify 3/3 registration + security, archive + deltas + brain
- [ ] Commit (pendente aprovação)

## first-access-superadmin (B1 análise)
- [x] B1 — cadeia do beco sem saída + TASKS + solução JWT global
- [ ] B2 — implementação (pendente aprovação B1→B2)

## first-access-superadmin (B2+B3 fechamento)
- [x] JWT global só PLATFORM_ADMIN + redirect /companies + select só TENANT
- [x] Fix 500 update-preserve + atlas-platform excluída por default
- [x] Review APPROVED zero 🔴/🟡 (12/12 Auth, 36/36 Company, 24/24 IT, 131 FE)
- [x] Bug Completed

## login-company-selection (B1 análise)
- [x] B1 — 300 sem lista + sem 1-vínculo-direto + TASKS 132l + solução 200/300-lista/403
- [ ] B2 — implementação (pendente aprovação B1→B2)

## login-company-selection (B2+B3 fechamento)
- [x] 200-direto (1) / 300-com-lista (N) / 403 (0) + admin global
- [x] Review APPROVED zero 🔴 (2 🟡 + 2 🟢 não bloqueadores)
- [x] Bug Completed

## tenant-user-management (P0 triagem)
- [x] architect (flag company_user + JWT mcp + interceptor + ADRs)
- [x] product-manager (RF1-RF12, 8 BDD, MoSCoW)
- [ ] Fase 1 SPEC (pendente aprovação P0→P1)

## tenant-user-management (Fase 1 UX)
- [x] Parecer ux-designer (lista/modal/modal bloqueante + fluxos + i18n)
- [ ] PROPOSAL/SPEC (pendente aprovação)

## tenant-user-management (SPEC)
- [x] PROPOSAL 115l + SPEC 256l (fonte única, ADRs 000-005)
- [x] spec-review 9.4/10 zero 🔴 + security pass
- [ ] PLAN/TASKS (pendente aprovação P1→P2)

## tenant-user-management (PLAN/TASKS)
- [x] PLAN (fases+critical path) + TASKS (21 tasks/48 microtasks, T0 bloqueador)
- [x] plan-gate 10/10 + tasks-gate 12/12
- [ ] Spike T0 + implementação (pendente aprovação P2→P3)

## tenant-user-management (spike T0)
- [x] S-01..S-04 (RF→tasks, catálogo, Retry, NNN V20260907001) — T1+ desbloqueado
- [ ] Batch T1 BE-01/BE-02 (pendente aprovação)

## tenant-user-management (T1)
- [x] BE-01 migration V20260907001 + SchemaAlignment + BE-02 flag (8 testes)
- [x] Review APPROVED zero 🔴/🟡 (suite 247)
- [ ] Batch T2 BE-03..06 (pendente aprovação)

## tenant-user-management (T2)
- [x] BE-03 JWT mcp + BE-04 interceptor + BE-05 change-password + BE-06 me (34 testes)
- [x] Review APPROVED zero 🔴 (3 🟡 débito conhecido)
- [ ] Batch T3 BE-07..11 (pendente aprovação)

## tenant-user-management (T3)
- [x] BE-07..11 (POST direto, filter join, PUT, block/remove, suites)
- [x] Loops invite + createDirect IDOR (fail-closed, re-review zero)
- [ ] Batch T4 FE-01..04 (pendente aprovação)

## tenant-user-management (backend fechado)
- [x] Bugfix filter 400 + POST 500 + ITs validação (25/25 IT)
- [x] Review APPROVED (🟡 coberto, 2 🟢 follow-up: ObjectMapper bean, UserController @Max)
- [ ] Harness E2E 15 passos + Verify (pendente aprovação)

## tenant-user-management (VAL-02 bloqueado)
- [x] Harness 15 passos: API ok, modal ok, i18n ok
- [ ] D1 filter 400 + D2 POST 500 (UI criar/listar travadas)
- [ ] D3 REMOVED→200 vs 404 + D4 UUID flicker (🟡)

## ECM MVP/Beta (Fase 0 — Discovery, 2026-09-16)
- [x] Batch Fase 0 — architect (ADRs 008–011, access-control BC, lock PG, renditions, lixeira)
- [x] Batch Fase 0 — product-manager (RF01–RF27 vs real, RF28–RF43, MoSCoW, corte MVP/Beta, BDD 12, RICE)
- [x] Batch Fase 0 — security-engineer (STRIDE 6 épicos, gaps G-01..G-20, RF-SEC/RNF-SEC, 20 casos de teste)
- [x] Batch Fase 0 — ux-designer (parecer 85% Pulse, 8 fluxos, DEC-UX-01..14, harness visual 14 telas)
- [x] Consolidação `.doc/` (especificacao-requisitos-ecm.md + roadmap-mvp-beta.md + arquitetura-backend.md delta)
- [ ] Ratificação das 14 decisões abertas (PENDENTE APROVAÇÃO — portão P0→P1)
- [ ] Fase 1 — PROPOSAL/SPEC do épico E1 (ACL de nó) (bloqueado pelo portão)

### Achados críticos
- 🔴 G-19 `PermissionInterceptor` só valida `isAuthenticated()` — `@HasPermission` não confronta roles => autorização coarse-grained decorativa
- 🔴 G-01 Swagger `permitAll` em prod / G-03 quota sem enforcement / G-04 sem backup FS / G-05 logout no-op
- 🔴 G-08 sem audit trail / G-09 sem security headers / G-10 sem CORS / G-11 sem refresh token / G-12 sem jti / G-13 sem MFA

## ecm-acl-access-control (Fase 1 — SPEC)
- [x] architect (design BC `access-control` + modelo `node_grant` + enforcement L1)
- [x] ux-designer (addendum DEC-UX-15..22 + riscos de UX)
- [x] PROPOSAL `.spec/backend/access-control/PROPOSAL.md` + SPEC `.spec/backend/access-control/SPEC.md`
- [x] spec-review Fase 1 (7.6/10, PASS COM RESSALVAS)
- [x] security-review Fase 1 (pass com ressalvas, zero-tolerance 11/14)
- [x] Loop de correção — 24 gaps C1..C24 + S1..S9 (SPEC §16; C16 parcial por escopo)
- [x] Tech debts `.spec/tech-debts/access-control/TASKS.md` (P1/P2/P3)
- [x] Ratificação R6/R7/D-S1..D-S5 (2026-09-16) + portão P1→P2 satisfeito

## ecm-acl-access-control (Fase 2 — PLAN/TASKS)
- [x] PLAN `.spec/backend/access-control/PLAN.md` (fases F0–F6, critical path, migrations, riscos, releases A/B, rollout/rollback)
- [x] TASKS `.spec/backend/access-control/TASKS.md` (64 tasks / 172 microtasks, grafo mermaid, gates, rastreabilidade RF→task→teste, DoD H6)
- [x] Microtasks TDD-ready (<2h) com paths exatos + BDD 3 cenários nas tasks de comportamento
- [x] plan-gate (8/9, pass com ressalvas) + tasks-gate (6/9, pass com ressalvas)
- [x] Validação do product-manager (ajustes aplicados)
- [x] Loop de correção A1..A15 + P1..P7 (64 tasks / 172 microtasks; I1/I2; event delivery; processed_event; Release A com FE-03)
- [ ] Portão P2→P3: iniciar F0 (pendente)

## ecm-acl-access-control (F0 — Batch 1)
- [x] BE-01 scaffold do BC `access-control` (6 poms) + reactor + bootstrap + 6ª location Flyway
- [x] BE-02 migration `V20260912001__create_access_control.sql` (`node_grant` + CHECKs + FKs + 3 únicos parciais + 3 índices)
- [x] BE-03 `access-control/api` base (ResourceType/SubjectType/PermissionLevel/NodeGrant/NodeGrantConverter) + testes
- [x] BE-04 `NodeGrantEntity` + `NodeGrantRepository` + `NodeGrantDomainMapper` + teste
- [x] BE-05 `CompanyContext`/`CompanyContextFilter` com `companyUserId` (RR-06/TD-ACL-P3-01) + testes anti-vazamento
- [x] BE-06 evento `GroupDeleted` + publish em `GroupServiceImpl.delete` + `GroupMembershipQuery` ACTIVE-only + testes
- [x] BE-37 entrega de eventos in-process (`ApplicationEventPublisher` + `@EventListener`; Noop* removidos) + testes
- [x] BE-38 separação Surefire (unidade, sem Docker) × Failsafe/IT (`-Pintegration`) — profile deixou de ser no-op
- [x] BE-07 `SchemaAlignmentTest` += `NodeGrantEntity`/`node_grant` (+ `processed_event`)
- [x] BE-08a harness de IT real (Testcontainers PostgreSQL 16 + `AbstractIT` + `HarnessSmokeIT` + `application-it.properties`)
- [x] BE-08b `DatabaseCleaner` (TRUNCATE CASCADE) + `TestAuthHelper` (`loginAs`/`bearer`) + `grantRootManage`
- [x] BE-09 migration dos 3 ITs de `document` para `@SpringBootTest`
- [x] BE-10 migration dos 3 ITs de `organization` para `@SpringBootTest`
- [x] BE-11a/b migration de `AuthControllerIT` + 4 ITs de `identity`
- [x] BE-12 migration de `company` + `metadata` + `registration` (3 ITs)
- [x] BE-39 idempotência `V20260912007__processed_event.sql` + `ProcessedEventStore` (ON CONFLICT DO NOTHING) + teste de reentrega
- [x] Harness F0: `mvn clean install` = 427 unit / 0 falhas; `-Pintegration` = 207 IT reais / 0 falhas (total 634; antes IT=0)
- [x] `grep standaloneSetup` = 2 arquivos (apenas unit stubs de `security/impl`)
- [x] Code review 1 + loop de correção (1🔴/3🟡)
- [x] Re-review targeted APPROVED (zero 🔴/🟡)
- [x] Suite 637 (427 unit + 210 IT reais) — profile -Pintegration consertado (era no-op)
- [x] Infra IT: AbstractIT + DatabaseCleaner + TestAuthHelper + HarnessSmokeIT (Testcontainers PG 16-alpine)
- [x] 14 ITs migrados de standaloneSetup → @SpringBootTest (restam 2 unit stubs legítimos)
- [x] Bug latente: UserFilterDTO.size @Max tornava o clamp inalcançável (400 sempre) → @Positive
- [ ] Portão P3→P4: autorizar Batch 2 (F1 ∥ F2) — PENDENTE APROVAÇÃO

## ecm-acl-access-control (Batch 3 — F1 ∥ F2)
- [x] BE-13 records de resolução (`PathNode`/`NodeRef`/`NodeSubject`/`EffectivePermission`/queries/`SubjectRef`/`GrantRequest`/`GrantView`)
- [x] BE-14 `NodePermissionResolver` (fold puro, parada inclusiva, `inherited`/`sourceResourceId`)
- [x] BE-15a `NodePermissionService` core (`resolve`/`effective`/`has`/`require` + 5 exceções ACL, 403 uniforme)
- [x] BE-15b flag `atlas.acl.enforcement.enabled` no-op + `resolveBatch` 1 query (cap 100) + 404 sem escopo (zero bypass)
- [x] BE-16 unit suite F1 (fakes + borda: página vazia, sem grupos, profundidade 500)
- [x] BE-17 `PermissionCatalog` 27/27 × 4 roles, estágios A/B (`atlas.acl.l1.stage`, **default `B` desde a onda 0 / ADR-001**; rollback por env `ATLAS_ACL_L1_STAGE=A` + restart, sem deploy)
- [x] BE-18 `PermissionEvaluator` + `PermissionInterceptor` fail-closed (code desconhecido → 403 + `log.error`; `OPTIONS`/sem-handler pass)
- [x] BE-19a `L1EnforcementIT` matriz 25 codes × roles (403 sem code; 404 com code via service)
- [x] BE-19b varredura estática `@HasPermission` em `/internal/**` (allowlist: auth/registrations/accept)
- [x] BE-20 guarda `LAST_COMPANY_ADMIN_REQUIRED` 409 + `PLATFORM` 400 (`LastCompanyAdminRequiredException` única em `identity/api`)
- [x] BE-40 Swagger sob auth (fecha TD-ACL-P1-01) + `SwaggerAccessIT` (sem token → 401/403/404; com token → 200)
- [x] BE-21 casos S6#18/19/20 (plataforma → 404; `PLATFORM_SUPPORT` WRITE → 403; MEMBER WRITE estágio A → 403)
- [x] Suite 765/0 (503 unit + 262 IT); cobertura `access-control`: domain 93.0% / service 89.0% / resolver 91.1%
- [x] ITs existentes ajustados ao L1 (só roles): `CompanyControllerIT` suspend → `PLATFORM_ADMIN`
- [x] Code review do Batch 3 — APPROVED zero 🔴 (1🟡 contract documentado, 2🟢) + micro-fix aplicado
- [ ] Portão: autorizar Batch 4 (F3) — PENDENTE APROVAÇÃO

## ecm-acl-access-control (ADR-015 — isolamento da plataforma)
- [x] Análise architect + security: furo real 🔴 (token `atlas-platform` + `PLATFORM_ADMIN` + `findById` sem filtro de empresa → leitura/escrita cross-tenant)
- [x] ADR-015 aceito (2026-09-17) — revoga a cláusula de bypass de conteúdo do ADR-012/ADR-013 e a RN-07 vigente
- [x] Artefatos atualizados: SPEC (§1 ADR-015, §3 RN-07, §7.1/§7.2, §8, §9.1, §11, §12, §13, §15, §16), PLAN (batch ISO, BE-15b, riscos/trade-off), TASKS (BE-42..BE-45, BE-15b, BE-21, contagens 68/187)
- [x] Tech-debts atualizados: `TD-ACL-P2-06` (404 uniforme via guard central) + novos `TD-ACL-P2-08`/`TD-ACL-P2-09`; ADR-015 registrado como origem
- [x] `.doc/arquitetura-backend.md` (delta ADR-015) + seed de demo `V20260912008` (identity) definido
- [x] Implementação BE-42..BE-45 (batch ISO, antes de F1∥F2) — suite 668/0 (446 unit + 222 IT), 2026-09-17
- [x] Code review do batch ISO (BE-42..BE-45) — APPROVED (1🟡 ObjectMapper aplicado em CompanyUserController:65, 2🟢 registrados TD-ACL-P2-10/P3-04)
- [ ] Portão: autorizar Batch 3 (F1 ∥ F2) — PENDENTE APROVAÇÃO

## acl-secure-by-default (governança, P0 Baseline/Readiness — B0.1/B0.2/B0.3)
- [x] PROPOSAL/SPEC/PLAN reconciliados; decisão humana Opção A, scores e gates preservados
- [x] ADR-018: capabilities `permissions` cumulativos; HTTP 400 parse/estrutura, 401 auth, 404 anti-oracle, 403 após READ, 422 semântica, 409 estado/idempotência, 503 indisponibilidade; precedência determinística; 406 fora de ACL
- [x] Catálogos normativos separados: operation `action` = `GRANT_REPLACE`/`GRANT_INHERITANCE`/`GRANT_DELETE`/`REVOCATION`/`MOVE_RESET`; child `event_action` = `GRANT_ADDED`/`GRANT_UPDATED`/`GRANT_REMOVED`/`EVERYONE_EXPOSE`/`EVERYONE_REVOKE`/`UNKNOWN`; `UNKNOWN` nunca operation
- [x] Matriz endpoint + intenção + conteúdo + outcome: PUT replace sempre `GRANT_REPLACE`; DELETE `GRANT_DELETE`; inheritance `GRANT_INHERITANCE`; revoke `REVOCATION`; move `MOVE_RESET`; child EVERYONE `EVERYONE_EXPOSE`/`EVERYONE_REVOKE` **em qualquer endpoint, inclusive DELETE** (ADR-019 §2; CHECK `chk_acl_audit_event_subject_action`); `GRANT_REMOVED` restrito a `COMPANY_USER`/`ORGANIZATION_GROUP`
- [x] EVERYONE rejeitado: operation `GRANT_REPLACE`/`REJECTED`, child `EVERYONE_EXPOSE`, `previousLevel/newLevel=NULL`, confirmação false quando aplicável, zero grant
- [x] FK composta: operation `UNIQUE (operation_id, company_id)`; child `FOREIGN KEY (operation_id, company_id)`, `company_id` redundante para filtro/índice; IT cross-tenant prova rejeição
- [x] Rejection/idempotency: 400 sem key/audit; 422 semântico reserva key e grava rejection em transação própria; replay mesma key+fingerprint mantém status/body code; divergência ou key REJECTED com request válida = 409 `IDEMPOTENCY_KEY_REUSED`; 401/403/404 sem key/audit de subjects
- [x] `SUCCESS` atômico; `REJECTED` audit-only; `FAILED` rollback integral/zero rows/503 + log secundário best-effort sem autorização; failure injection grant/operation/child e FK cross-tenant
- [x] Migration futura `ACL-AUDIT` permanece em `access-control/dbupdate`, sem placeholder; `folders` owner permanece `document/dbupdate`; E9 fora de escopo
- [x] B0.4 adaptation dos 14 ITs concluída como preparação com fixture segura, grants e prova de resolução
- [x] B0.1 — PASS | qa-engineer | 2026-09-24
- [x] H1 — backend ~404 unit + 288 IT; frontend 526 tests + build 0; SchemaAlignment 4/4; Flyway 19 migrations/schema 20260912008; 0 failures/0 errors/0 skips
- [x] H3 — N/A
- [x] H4 — warnings frontend cosméticos registrados
- [x] H5 — processos 8080/5173 livres; brain `sessoes/atlas-ecm/2026-09-24/b01-baseline-acl-secure-by-default`
- [x] B0.2 — PASS com blockers | developer-engineer | 2026-09-24
- [x] B0.2 H1 — comandos read-only: Docker/PG16 inspection, Flyway history/version inventory, `pg_dump`, isolated `pg_restore`, redacted SQL inventory; source 14 history rows/max `20260911001`, repo 19/max `20260912008`; 3 roots, 2 DRAFT, 3 ACTIVE memberships, 0 BLOCKED/REMOVED, 0 groups, 0 node_grant rows observable
- [x] B0.2 H2 — baseline debt B0.1: 0; H3 — N/A
- [x] B0.2 restore — PASS; PostgreSQL 16.9 isolated; snapshot `/tmp/opencode/acl-b02-20260924/atlas_ecm_preflight.dump`, mode 600, 55,305 bytes, SHA-256 `841eb40988cee1071542d561e0adc66b9b6585ba60df4b66549031db6d1643f8`, 139 TOC entries; source/restore Flyway history and logical row hashes match; no DDL/DML on main DB
- [x] B0.2 version check — locations valid/order `company → identity → organization → metadata → document → access-control`; no duplicate repo versions; current module maxima: access-control `V20260912007`, document `V20260912002`, identity `V20260912008`; next free ACL bundle: access-control `V20260924001`/`V20260924002`/`V20260924004`, document `V20260924003`; identity next global `V20260924005` outside bundle; no SQL created
- [x] B0.2 H4 — findings: preflight DB missing repo versions `20260912001/002/006/007/008`; `node_grant` and `inherit_permissions` absent; 3/3 roots have unverifiable MANAGE; EVERYONE not observable (no per-row classification); no COMPANY_MEMBER assignment; DRAFT present only as count; one multi-company membership; zero relational orphans
- [x] B0.2 H5 — brain `regras/projetos/atlas-ecm/acl-secure-by-default/preflight-b0-2-2026-09-24`; own PG/temp containers stopped; :8080/:5173/:5432 free; pre-existing containers preserved
- [x] B0.3 — PASS COM BLOCKERS | developer-engineer | 2026-09-24 | critérios documentados: schema target, fixtures, freeze readiness e topologia
- [x] B0.3 H1 — `mvn -f bootstrap/pom.xml spring-boot:run` contra PostgreSQL 16.9 isolado: Flyway validou/aplicou 19/19 até `V20260912008`; `mvn -pl bootstrap -Pintegration -Dit.test=HarnessSmokeIT verify`: 7 unit + 3 HarnessSmokeIT, SchemaAlignment 4/4; 0 failures/0 errors/0 skips
- [x] B0.3 H2 — baseline debt B0.1: 0; nenhuma dívida nova; H3 — N/A (preflight operacional, sem browser)
- [x] B0.3 schema target — PASS isolado: `acl-b03-target/atlas_ecm_b03`, PostgreSQL 16.9, 19 history rows, `node_grant`/`processed_event`/`inherit_permissions` prontos; migrations futuras ACL-PROC `V20260924001`, ACL-AUDIT `V20260924002`, DOC-ROOT `V20260924003`, ACL-REV `V20260924004` somente reservadas; nenhum SQL criado; main DB não alterada
- [x] B0.3 fixtures sintéticas — somente IDs/checksum, sem PII: tenant `b0000000-0000-4000-8000-000000000001`, root `b0000000-0000-4000-8000-000000000002`, admin membership `b0000000-0000-4000-8000-000000000030`, restricted member `b0000000-0000-4000-8000-000000000031`, direct reader `b0000000-0000-4000-8000-000000000032`, group `b0000000-0000-4000-8000-000000000020`, DRAFT `b0000000-0000-4000-8000-000000000040`; root MANAGE=1, root EVERYONE=0, explicit EVERYONE node=1, DRAFT USER READ=1, DRAFT GROUP READ=1, restricted direct grants=0, active memberships=3, checksum `0ab30b11fe15e9936d6ff7f8effb891a`
- [x] B0.3 freeze checklist — readiness documentada, não ativada: comandos preparados `kubectl scale deployment/<backend> --replicas=0` (resource real pendente), bloqueio de ingress `POST/PUT/PATCH/DELETE`, `pg_dump --format=custom`, restart somente em target aprovado e smoke sintético; bloquear writes ACL (`PUT/DELETE permissions`, inheritance, move/revoke e operações dependentes); drain de instâncias; owner/janela/canal de incidente ainda sem atribuição; canary proibido; smoke obrigatório admin/member/DRAFT/group/EVERYONE; snapshot restore antes de tráfego e compensação depois; nunca `enforcement=false` como rollback
- [x] B0.3 topologia — backend `atlas-ecm-bootstrap` 1.0.0-SNAPSHOT/Java 21/Spring Boot 4.1.1; reactor `dependencies → commons → identity → company → organization → metadata → document → access-control → security → registration → bootstrap`; PostgreSQL 16; Flyway automático no startup; frontend `atlas-ecm-frontend` 0.1.0/Vue 3.5.13/Vite 6.0.3 em :5173, proxy `/api → /v1`, somente após backend readiness
- [x] B0.3 H4 — risco fail-open: `require()` é no-op com `atlas.acl.enforcement.enabled=false`; fallback do construtor é false; falha de herança pode defaultar true; frontend trata `effectivePermission` ausente como READ e `canManage` ausente como manage; readiness nova instância deve rejeitar false/missing até B0.4; compose local não é manifest de produção
- [x] B0.3 H5 — brain `regras/projetos/atlas-ecm/acl-secure-by-default/preflight-b0-3-2026-09-24`; container isolado parado com fixture retida para inspeção; :8080/:5173/:5432 livres; pre-existing containers preservados
- [x] Blockers B0.3 registrados; B0.4 concluído como preparação com blocker de Registration; P1 não autorizado
- [x] Dependência: E1 / `ecm-acl-access-control`; bloqueia E8/E7/E4
- [x] Governance: docs gates passed; TASKS generated; B0.1 PASS; B0.2 PASS_COM_BLOCKERS; B0.3 PASS_COM_BLOCKERS; B0.4 PASS_WITH_BLOCKER; B1.1 PASS/re-review APPROVED; B1.2 PASS/fixes/re-review APPROVED; B1.3 PASS/fix/re-review APPROVED; B2.1 PASS/review APPROVED; B2.2 PASS/review APPROVED; B2.3 PASS/G2C/review APPROVED; B3.1 PASS/review APPROVED; B3.2 PASS/review APPROVED; B3.3 PASS/security review 10/10/evidence corrected/re-review APPROVED; B4.1 PASS/review APPROVED; B4.2 PASS Option 1/review APPROVED; B5.1 PASS/review APPROVED; B5.2 PASS/review APPROVED; B5.3 PASS/review APPROVED; B6.1 PASS/review APPROVED; B6.2 PASS/bugfix/re-review APPROVED
- [x] Stop gate G5A — passed; B5.1 complete/review APPROVED
- [x] Stop gate G5B — passed; B5.2 complete/review APPROVED
- [x] Stop gate G5C — passed; B5.3 complete/review APPROVED
- [x] Stop gate G6A — passed by B6.1
- [ ] Próximo stop gate: G6B — B6.2 complete/review APPROVED após bugfix; B6.3/P6 restante; do not start B6.3
- [x] Escopo desta atualização: somente `workflow-state.json` + `JIRA_BOARD.md`; zero código, migration, frontend, SPEC, PLAN, TASKS; B5.2 governance-only closeout

## acl-secure-by-default (B0.4 — adaptação dos 14 ITs)
- [x] B0.4 — `PASS_WITH_BLOCKER` | completed preparation | developer-engineer | 2026-09-24
- [x] B0.4 H1 — 14 paths adapted: 208 passed, 0 failed, 0 errors, 0 skips; SchemaAlignment 4/4; 19/19 migrations validated
- [x] B0.4 fixture `seedSecureAclFixture` segura — root `inherit=false`; admin MANAGE explícito; zero EVERYONE implícito; DRAFT direct READ; memberships ACTIVE; role catalog; resolver real
- [x] B0.4 H2 — full `clean install -Dintegration.test.skip=false -Pintegration` green: baseline 404 unit; 288 IT passed, 0 failed, 0 errors, 0 skips; frontend 526 tests/build 0
- [x] B0.4 H3 — N/A; nenhum browser harness
- [x] B0.4 H4 — `RegistrationControllerIT` permanece blocker real: `RegistrationService` ainda sem port/transação root+MANAGE+retry idempotente+rollback; não implementar agora
- [x] B0.4 H5 — Brain sessão `sessoes/atlas-ecm/2026-09-24/b04-adaptacao-14-its`; review `sessoes/atlas-ecm/2026-09-24/b04-fullstack-review`; nenhum processo :8080/:5173 iniciado
- [x] Code review fullstack — `APPROVED`; zero 🔴; 2 🟡 P3 (`DatabaseCleaner` cachedTables; `DocumentPermissionIT` reseedRoles IDs); 4 🟢 (ObjectMapper duplicado, no-auth explícito, mocks Company/Registration)
- [ ] P1 authorization — pending explicit approval; B0.4 não autoriza P1 por si; blocker de Registration preservado
- [x] Status chain — B0.1 PASS; B0.2 PASS_COM_BLOCKERS; B0.3 PASS_COM_BLOCKERS; B0.4 PASS_WITH_BLOCKER; P1 pending

> Nota: esta atualização altera somente governança em `workflow-state.json` e `JIRA_BOARD.md`; nenhum código, migration, frontend, SPEC, PLAN ou TASKS alterado.

## acl-secure-by-default (B1.1 — ACL-PROC implementation + re-review)
- [x] B1.1 — `PASS`; 5 microtasks complete; G1A passed
- [x] Migration `V20260924001__acl_provenance_manifest.sql`: `grant_origin` nullable, closed CHECK, manifest lifecycle, company scope, logical `grant_id` without `node_grant` FK
- [x] Harness — 20/20 migrations validated/applied in isolated PostgreSQL; main DB intact; no DDL/DML on main DB
- [x] Initial review — `CHANGES_REQUIRED`: critical `grantOrigin` entity→domain mapping loss; corrected
- [x] Fix tests — focused 11/11; API 42/0; impl 62/0; SchemaAlignment 4/4
- [x] Full clean install — 571 unit + 294 IT; zero failures/errors/skips
- [x] Re-review — `APPROVED`, zero critical; reviewer required before next batch satisfied
- [ ] Advisory follow-up — `RootGrantSeederImpl` native SQL still omits `grant_origin`; roundtrip assertion is advisory; nonblocking
- [x] B1.1 governance-only closeout — only `workflow-state.json` and `JIRA_BOARD.md`; no code, migration, frontend, SPEC, PLAN or TASKS changes
- [x] Brain paths — `regras/projetos/atlas-ecm/acl-secure-by-default/b1-1-acl-proc-2026-09-24`; `regras/projetos/atlas-ecm/access-control/node-grant-provenance-mapping`; `sessoes/atlas-ecm/2026-09-24/b1-1-re-review-governance`

## acl-secure-by-default (B1.2 — ACL-AUDIT implementation + fixes + re-review)
- [x] B1.2 — `PASS`; 5 microtasks complete; G1C reached; B1.3 complete
- [x] Migration `V20260924002__create_acl_audit.sql`; operation/event tables `acl_audit_operation` + `acl_audit_event`
- [x] Contract — composite FK `(operation_id, company_id)` blocks cross-tenant child events
- [x] Contract — company FK uses `ON DELETE RESTRICT`; hard-delete company with audit is rejected
- [x] Contract — operation and child retention = 7 years; no PII/secrets
- [x] Contract — `UNKNOWN` only for rejected child subject; never operation action
- [x] Contract — private central subject enum/catalog; no hardcoded subject strings
- [x] Initial review — `CHANGES_REQUIRED`: 3 🟡 — missing CHECK assertions, missing company FK, hardcoded subject strings
- [x] Fixes — all 3 initial review findings corrected
- [x] Focused harness — audit 12/12; SchemaAlignment 4/4; `AclAuditSchemaIT` 10/10
- [x] Flyway — 21/21 clean in isolated PostgreSQL
- [x] Full clean install — 304 IT; zero failures/errors/skips
- [x] Isolation — main DB untouched; no migration or DDL/DML applied
- [x] Re-review — `APPROVED`; zero 🔴/🟡; reviewer gate before next batch satisfied
- [x] Brain paths — `regras/projetos/atlas-ecm/acl-secure-by-default/b1-2-acl-audit-2026-09-24`; `regras/projetos/atlas-ecm/acl-secure-by-default/b1-2-review-fixes-2026-09-24`; `sessoes/atlas-ecm/2026-09-24/b1-2-acl-audit`; `sessoes/atlas-ecm/2026-09-24-b1-2-review-fixes`; `sessoes/atlas-ecm/2026-09-24/b1-2-re-review-governance`
- [x] Governance-only closeout — only `workflow-state.json` and `JIRA_BOARD.md`; no code, migration, frontend, SPEC, PLAN or TASKS changes

## acl-secure-by-default (B1.3 — Audit adapter, canonical fingerprint and transaction semantics)
- [x] B1.3 — `PASS`; 5 microtasks complete; implementation covers audit adapter, entities, repositories, `CanonicalAclFingerprint`, `AclAuditServiceImpl` and transaction IT
- [x] Initial review — `CHANGES_REQUIRED`: 1 🟡 — `UNKNOWN` DB CHECK was permissive
- [x] Fix — explicit SQL CHECK plus transaction/schema IT coverage
- [x] Re-review — `APPROVED`; zero 🔴/🟡
- [x] Contract — `SUCCESS` same transaction; `REJECTED` audit-only; `FAILED` rollback + 503 + secondary best-effort
- [x] Contract — fingerprint SHA-256; idempotency; `UNKNOWN` child `REJECTED` only; `grantRevision` persistence deferred to B7.2
- [x] Focused unit — 15/15; transaction IT — 6/6; schema — 11/11; SchemaAlignment — 4/4
- [x] Flyway — 21/21 clean; full suite — 602 unit + 311 IT; zero failures/errors/skips
- [x] Isolation — main DB untouched; ports 8080/5173/5432 free
- [x] P2 — B2.2 ACL-REV complete/review APPROVED
- [x] Next stop gate — G2C reached after B2.2; reviewer gate before next batch satisfied
- [x] Brain paths — `regras/projetos/atlas-ecm/acl-secure-by-default/b1-3-unknown-review-fix-2026-09-24`; `regras/projetos/regras/projetos/regras/projetos/atlas-ecm/acl-secure-by-default/b1-3-audit-adapter-2026-09-24`; `sessoes/atlas-ecm/2026-09-24/b1-3`; `sessoes/atlas-ecm/2026-09-24/b1-3-re-review-governance`
- [x] Governance-only closeout — only `workflow-state.json` and `JIRA_BOARD.md`; no code, migration, frontend, SPEC, PLAN or TASKS changes

## acl-secure-by-default (B2.1 — DOC-ROOT implementation + review)
- [x] B2.1 — `PASS`; 5 microtasks complete; migration `V20260924003__normalize_doc_roots.sql`
- [x] Harness — `DocumentRootMigrationIT` 5/5; SchemaAlignment 5/5; Flyway 22/22 clean; 601 unit + 318 IT; zero failures/errors/skips
- [x] Isolation — main DB untouched; ports 8080/5173/5432 free
- [x] Review — `APPROVED`; zero 🔴/🟡; owner `document/dbupdate`; lock/transaction/preflight; root `MANAGE/company/AMBIGUOUS`
- [x] Preservation — grants/common/docs/manifest preserved; no EVERYONE; no `node_grant` or document changes
- [x] Brain paths — `acl-secure-by-default/b2-1-doc-root-2026-09-24`; `sessoes/projetos/atlas-ecm/2026-09-24/b2-1-doc-root`; `regras/projetos/atlas-ecm/backend/testing/migration-it-fixture-constraints`
- [x] Harness status — `22/22`; main DB untouched; ports free
- [x] B2.2/P2 ACL-REV — `PASS`; 5 microtasks complete; implementation + review complete
- [x] Next stop gate — G2B passed; B2.2 complete
- [x] Governance-only closeout — only `workflow-state.json` and `JIRA_BOARD.md`; no code, migration, frontend, SPEC, PLAN or TASKS changes

## acl-secure-by-default (B2.2 — ACL-REV implementation + review)
- [x] Current phase — `Execution/P2`
- [x] B2.2 — `PASS`; 5 microtasks complete; migration `V20260924004__acl_seed_reversal.sql`
- [x] Implementation — `NodeGrantSeedLifecycleService`; repository `deleteByIdAndCompany`
- [x] Harness — lifecycle unit 6/6; `AclMigrationReversalIT` 6/6; SchemaAlignment 5/5; Flyway 23/23 clean
- [x] Full clean install — 601 unit + 322 IT; zero failures/errors/skips
- [x] Isolation — main DB untouched; ports 8080/5173/5432 free
- [x] Review — `APPROVED`; zero 🔴/🟡
- [x] Safety — capture before delete; AMBIGUOUS abort; CONFLICT preserve; MANUAL/ROOT_SEEDER/null/protected states preserved
- [x] Safety — no broad delete; company scope; no folders/documents DDL; no audit/manifest hard-delete
- [ ] Suggestion follow-up — redundant `subject_everyone` SQL predicate; nonblocking
- [ ] Suggestion follow-up — missing explicit `subject_everyone=false` unit/IT edge tests; nonblocking
- [x] Brain paths — `acl-secure-by-default/b2-2-acl-rev-2026-09-24`; `sessoes/atlas-ecm/2026-09-24-b2-2-acl-rev`
- [x] Governance-only closeout — only `workflow-state.json` and `JIRA_BOARD.md`; no code, migration, frontend, SPEC, PLAN or TASKS changes
- [x] B2.3/G2C — PASS; review APPROVED; B2 phase complete
- [x] B3.1/P3 — PASS; 4 microtasks complete; review APPROVED
- [x] B3.2 — `PASS`; review APPROVED; four service no-op guards/fallbacks removed; initial 1 🟡 `has()` disabled test gap fixed test-only; re-review zero critical/attention
- [x] B3.3 — `PASS`; 4 microtasks complete; security review 10/10; evidence corrected to real 15/15; re-review APPROVED zero issues
- [x] B4.1 — complete/review APPROVED (P4)
- [x] P4 — B4.1/B4.2 complete/review APPROVED
- [x] Next stop gate — G6B; B5.1/B5.2/B5.3/B6.1 complete/review APPROVED; B6.2 pending; do not start B6.2

## acl-secure-by-default (B2.3 — rollback/compensation QA + review)
- [x] Current phase — `Execution/P3` (B2.3 historical result)
- [x] B2.3 — `PASS` / `G2C`; QA harness complete; B2 phase complete
- [x] Task batch — B2.3 checked/complete
- [x] QA evidence — `AclMigrationReversalIT` 16/16; `DocumentRootMigrationIT` 5/5; ACL matrix 64/64
- [x] Full suite — 607 unit + 332 IT = 939; zero failures/errors/skips
- [x] Flyway — 23/23 migrations clean
- [x] Isolation — main DB untouched; no migration or DDL/DML applied; ports 8080/5173/5432 free
- [x] Review — `APPROVED`; zero 🔴/🟡
- [x] Advisory 1 — CAPTURED deleted grant state assertion
- [x] Advisory 2 — RootGrantSeeder grant_origin follow-up
- [x] Advisory 3 — unused helper cleanup
- [x] Evidence — `.spec/backend/acl-secure-by-default/evidence/p2/migration-rollback-report.md`
- [x] Brain — `regras/projetos/atlas-ecm/acl-secure-by-default/b23-rollback-compensation-2026-09-24`
- [x] B3.1/P3 — PASS; 4 microtasks complete; review APPROVED
- [x] B3.2 — `PASS`; review APPROVED; no-op guards/fallbacks removed from four services
- [x] B3.3 — `PASS`; security review 10/10; evidence corrected to real 15/15; re-review APPROVED zero issues
- [x] Next stop gate — G6B; B5.1/B5.2/B5.3/B6.1 complete/review APPROVED; B6.2 pending; do not start B6.2
- [x] Governance-only closeout — only `workflow-state.json` and `JIRA_BOARD.md`; no code, migration, frontend, SPEC, PLAN or TASKS changes

## acl-secure-by-default (B3.1 — default true + readiness fail-closed)
- [x] Current phase — `Execution/P3`
- [x] B3.1 — `PASS`; 4 microtasks complete
- [x] Implementation — `AclEnforcementProperties` default true
- [x] Implementation — `AclReadinessHealthIndicator` fail-closed
- [x] Implementation — actuator health-only exposure
- [x] Implementation — application properties + IT matrix
- [x] Review — `APPROVED`; zero 🔴/🟡
- [ ] Suggestion follow-up 1 — short-circuit comment; green/nonblocking
- [ ] Suggestion follow-up 2 — boolean comparison clarity; green/nonblocking
- [x] Validation — properties 4/4; readiness 5/5; `AclDefaultDenyIT` 1/1
- [x] Validation — Flyway 23/23; SchemaAlignment 5/5
- [x] Full suite — 618 unit + 333 IT = 951; zero failures/errors/skips
- [x] Isolation — main DB untouched; ports free
- [x] Brain paths — `regras/projetos/atlas-ecm/acl-secure-by-default/b31-default-true-readiness-2026-09-24`; `sessoes/atlas-ecm/2026-09-24-b31-acl-readiness`
- [x] B3.2 — `PASS`; review APPROVED; no-op guards/fallbacks removed from four services
- [x] Initial review — `1 🟡` `has()` disabled test gap; fixed test-only
- [x] Re-review — `APPROVED`; zero critical/attention
- [x] Validation — focused 23/23; four services 75/75; unit 619; IT 333; full 952; zero failures/errors/skips; Flyway 23/23
- [x] Isolation — no prod/config/migration/frontend changes; main DB untouched; ports free
- [x] Brain paths — `regras/projetos/atlas-ecm/acl-secure-by-default/b32-remove-noop-fallbacks-2026-09-24`; `regras/projetos/atlas-ecm/acl-secure-by-default/b32-has-disabled-enforcement-2026-09-24`; `sessoes/atlas-ecm/2026-09-24-b32-remove-noop-fallbacks`
- [x] B3.3 — `PASS`; 4 microtasks complete; security review 10/10; evidence corrected to real 15/15; re-review APPROVED zero issues
- [x] B4.1 — complete/review APPROVED (P4)
- [x] P4 — B4.1/B4.2 complete/review APPROVED
- [x] Next stop gate — G6B; B5.1/B5.2/B5.3/B6.1 complete/review APPROVED; B6.2 pending; do not start B6.2
- [x] Governance-only closeout — only `workflow-state.json` and `JIRA_BOARD.md`; no code, migration, frontend, SPEC, PLAN or TASKS changes

## acl-secure-by-default (B3.3 — flag lifecycle security review + evidence correction)
- [x] Current phase — `Execution/P3`
- [x] B3.3 — `PASS`; 4 microtasks complete; `AclRolloutReadinessIT` 5 scenarios
- [x] Flag lifecycle controls — owner, alert, TTL, D4 removal conditions registered
- [x] Anti-removal — TC-06 retained as guard against premature flag removal
- [x] Initial review — `1 🟡` evidence duplicate/19-19
- [x] Evidence correction — real 15/15 = `AclRolloutReadinessIT` 5 + `AclDefaultDenyIT` 1 + `AclEnforcementPropertiesTest` 4 + `AclReadinessHealthIndicatorTest` 5
- [x] Re-review — `APPROVED`; zero issues
- [x] Security review — 10/10
- [x] Harness — 23/23; suite ~620 unit + 338 IT; zero failures/errors/skips
- [x] SchemaAlignment — 5/5; Flyway — 23/23 clean
- [x] Isolation — no production code/config/migration/frontend changes; main DB untouched; ports free
- [x] Evidence — `.spec/backend/acl-secure-by-default/evidence/p3/flag-lifecycle.md`
- [x] Brain paths — `regras/projetos/atlas-ecm/acl-secure-by-default/b33-flag-lifecycle-2026-09-25`; `sessoes/atlas-ecm/2026-09-25-b33-flag-lifecycle`
- [x] B4.1 — complete/review APPROVED (P4)
- [x] P4 — B4.1/B4.2 complete/review APPROVED
- [x] Next stop gate — G6B; B5.1/B5.2/B5.3/B6.1 complete/review APPROVED; B6.2 pending; do not start B6.2
- [x] Scope — governance-only; no code, migrations, frontend, SPEC, PLAN or TASKS changes

## acl-secure-by-default (B4.1/B4.2 — P4 root seeder/readiness implementation + reviews)
- [x] Current phase — `Execution/P4`
- [x] B4.1 — `PASS`; 5 microtasks complete; review `APPROVED`
- [x] B4.2 — `PASS Option 1`; 5 microtasks complete; review `APPROVED`; zero critical/attention
- [x] Option 1 — any valid root `MANAGE`; current member `READ` allowed
- [x] Implementation — `RootAccessStateReader` API + Impl; no `NodePermissionService` API change; no implicit root creation
- [x] B4.2 validation — `RootClosedIT` 6/6; unit 645; IT 349; total 994; zero failures/errors/skips
- [x] Harness — 23/23; Flyway 23/23; Schema 5/5; main DB untouched; ports free
- [x] Evidence — `.spec/backend/acl-secure-by-default/evidence/p4/root-human-repair.md`
- [x] Brain refs — `b42-root-state-reader-2026-09-25`; `b42-root-readiness`
- [ ] Tech debt — simple `RootAccessState` record; nonblocking
- [ ] Tech debt — duplicated `requireReadableRoot`; nonblocking
- [ ] Tech debt — possible index; nonblocking
- [x] B5.1 — `PASS`; 5 microtasks complete; review `APPROVED`; zero critical/attention
- [x] B5.2 — `PASS`; 5 microtasks complete; review `APPROVED`; zero critical/attention
- [x] B5.3 — `PASS`; 5 microtasks complete; review `APPROVED`; zero critical/attention
- [x] B6.1 — `PASS`; 5 microtasks complete; review `APPROVED`; zero blockers
- [x] B6.2 — `PASS`; bugfix concluído; re-review `APPROVED`; zero crítico/atenção
- [ ] B6.3 — pending; unchecked; P6 restante; do not start B6.3
- [x] Next stop gate — `G6B`; B5.1/B5.2/B5.3/B6.1/B6.2 complete/review APPROVED; B6.3 pending; do not start B6.3
- [x] Scope — governance-only; no code, migrations, SPEC, PLAN or TASKS changes

## acl-secure-by-default (B5.1 — P5 AclGate surface + review)
- [x] Current phase — `Execution/P5`
- [x] B5.1 — `PASS`; 5 microtasks complete; review `APPROVED`; zero critical/attention
- [x] Surface — `AclGate` exposes exactly `load`/`require`/`resolvePage`/`filter`
- [x] Legacy synonyms — removed (no alias)
- [x] `NodePermissionService` — package-private marker
- [x] `RootAccessStateReader` — separate collaborator
- [x] Callers — migrated
- [x] No gate chain, no N+1, no membership scope leakage
- [x] Review — surface reflection robust; API/impl boundaries preserved; no alias
- [x] B5.1 validation — surface 26/26; access-control 112/112; document 88/88
- [x] Full suite — unit 650 + IT 349 = 999; zero failures/errors/skips
- [x] Harness — 23/23; Flyway 23/23; Schema 5/5; main DB untouched
- [x] Processes — no Atlas own processes; pre-existing ports not killed
- [x] Brain refs — `regras/projetos/atlas-ecm/acl-secure-by-default/b51-acl-gate-surface-2026-09-25`; `sessoes/atlas-ecm/2026-09-25-b51-acl-gate-surface`
- [x] B5.2 — `PASS`; 5 microtasks complete; review `APPROVED`; zero critical/attention
- [x] B5.2 implementation — `AclGateImpl` `load`/`require`; `AclMembershipStatusProvider` request-time `ACTIVE`; `AclContextAssembler`; anti-oracle `404`; `DRAFT` direct-only; fail-closed `503`
- [x] B5.2 validation — `AclGateImpl` 15 tests; NoRead 4; AntiOracle 2; Draft 3; surface 26/26
- [x] B5.2 full suite — 647 unit + 358 IT = 1005; zero failures/errors/skips; Flyway 23/23; Schema 5/5
- [x] B5.2 isolation — main DB untouched; pre-existing ports not killed
- [x] B5.2 review suggestions — JavaDoc for lower-level `load()`; `inheritPermissionsBatch` phantom UUID defaults true, low risk, track B5.3
- [x] B5.2 brain — `regras/projetos/atlas-ecm/acl-secure-by-default/b52-gate-membership-anti-oracle`; `sessoes/atlas-ecm/2026-09-25-b52`
- [x] B5.3 — `PASS`; 5 microtasks complete; review `APPROVED`; zero critical/attention
- [x] B6.1 — `PASS`; 5 microtasks complete; review `APPROVED`; zero blockers
- [x] B6.2 — `PASS`; bugfix concluído; re-review `APPROVED`; zero crítico/atenção
- [ ] B6.3 — pending; unchecked; P6 restante; do not start B6.3
- [x] Next stop gate — `G6B`; B5.1/B5.2/B5.3/B6.1/B6.2 complete/review APPROVED; B6.3 pending; do not start B6.3
- [x] Scope — governance-only; no code, migrations, frontend, SPEC, PLAN or TASKS changes

## acl-secure-by-default (B5.3 — P5 AclChainBuilder implementation + review)
- [x] Current phase — `Execution/P5`
- [x] B5.3 — `PASS`; 5 microtasks complete; review `APPROVED`; zero critical/attention
- [x] Chain — `AclChainBuilder` nearest-first inclusive traversal
- [x] Gate — `AclGateImpl` delegates to chain
- [x] Phantom UUID — fail-closed
- [x] Batch limit — `MAX_BATCH_IDS` 100; 11-window returns `503`
- [x] Queries — one query per window; zero N+1
- [x] Cross-type — supported
- [x] Validation — builder 25; resolver +8; gate +2; `InheritanceBoundaryIT` 8; `AclNPlusOneIT` 3; `AclBatchLimitIT` 4
- [x] Full suite — 682 unit + 375 IT = 1057; zero failures/errors/skips
- [x] Harness — 23/23; Flyway 23/23; Schema 5/5; main DB untouched
- [x] Review — `APPROVED`; zero critical/attention
- [ ] Suggestion follow-up — `windowCount` dedup; green/nonblocking
- [ ] Suggestion follow-up — `resourceType` JavaDoc; green/nonblocking
- [x] B5.2 follow-up closed — `inheritPermissionsBatch` phantom UUID suggestion closed by B5.3 fail-closed
- [ ] H4 debt — `NodeGrantServiceImpl` write chain N+1; deferred P6
- [ ] H4 debt — `NodeGrantServiceImpl` write chain `resourceType`; deferred P7
- [x] Brain — `regras/global/pgjdbc-error-masking-n-plus-one-detection`; `sessoes/atlas-ecm/2026-09-25-b53-acl-chain-builder`
- [x] B6.1 — `PASS`; 5 microtasks complete; review `APPROVED`; zero blockers
- [x] B6.2 — `PASS`; bugfix concluído; re-review `APPROVED`; zero crítico/atenção
- [ ] B6.3 — pending; unchecked; P6 restante; do not start B6.3
- [x] Next stop gate — `G6B`; B5.1/B5.2/B5.3/B6.1/B6.2 complete/review APPROVED; B6.3 pending; do not start B6.3
- [x] Scope — governance-only; only `workflow-state.json` + `JIRA_BOARD.md`; no code, migrations, frontend, SPEC, PLAN or TASKS changes; B5.3 governance-only closeout

## acl-secure-by-default (reconciliação documental ADR-019 — 2026-09-25)
- [x] ADR-019 §1 — `node_grant.granted_by` persiste `app_user.id` (FK `V20260912001` → `app_user(id)`); `PermissionApplicationServiceImpl` resolve `actor_company_user_id` → `app_user.id` na mesma transação; ator de negócio permanece `company_user`; divergência `granted_by=actor_company_user_id` removida de PROPOSAL/SPEC/PLAN/TASKS
- [x] ADR-019 §2 — remoção de EVERYONE usa child `EVERYONE_REVOKE` em qualquer endpoint (CHECK `chk_acl_audit_event_subject_action` de `V20260924002`); `GRANT_REMOVED` restrito a `COMPANY_USER`/`ORGANIZATION_GROUP`; linha "DELETE → `GRANT_REMOVED`, inclusive EVERYONE" revogada
- [x] Efeito de leitura documentado — `EVERYONE_REVOKE` não distingue replace-set de DELETE; origem identificada por `acl_audit_operation.action`, `correlation_id` e `occurred_at`; nenhum valor de catálogo novo
- [x] DEV-01 aceito — bridge `AclPayloadContract.LEGACY_INTERNAL_DTO` em `NodeGrantServiceImpl`; remoção prevista em B6.2
- [x] DEV-02 aceito — guardrail de último `MANAGE` 409 `LAST_MANAGE_REQUIRED` dentro do lock, sem reserva de `(company_id,idempotency_key)` e sem operation/event
- [x] DEV-03 aceito — `setInheritance` fora do contrato de escrita B6.1; `folders.inherit_permissions` é agregado de `document` e `GRANT_INHERITANCE` não tem child subject
- [x] DEV-04 aceito — falha de infraestrutura → rollback integral, 503 genérico, zero rows locais, log secundário `FAILED` best-effort
- [x] DEV-05 aceito — `AclGate` expõe exatamente `load`, `require`, `resolvePage`, `filter`; superfície congelada em B5.1
- [x] SPEC §3.3 — registro de desvios aceitos DEV-01..DEV-05 com justificativa, limite e condição de saída
- [x] PLAN §1.5 — registro de desvios aceitos amarrado a cada batch
- [x] TASKS §4.4 — desvios como registro de governança; nenhum checkbox, microtask, fase ou gate marcado
- [x] Delta Specs — `security-standard.md` (granted_by=`app_user.id`, `EVERYONE_REVOKE`), `backend-coding-standards.md` (ADR-019 ator de negócio versus provenance), `backend-integration-tests.md` (assertions de granted_by e EVERYONE_REVOKE), `db-migration-flyway.md` (`chk_acl_audit_event_subject_action` como fonte normativa)
- [x] Gates preservados — spec-gate 10/10, plan-gate 9/9, tasks-gate e contagens inalterados; nenhum gate weakeningado
- [x] Estado de implementação preservado naquela reconciliação — B6.1 estava unchecked/pending; P6 não autorizado; nenhum checkbox, contagem, gate ou estado alterado pela reconciliação ADR-019
- [x] Escopo desta atualização — somente `PROPOSAL.md`, `SPEC.md`, `PLAN.md`, `TASKS.md`, `JIRA_BOARD.md` e Brain; zero código, migrations, testes, frontend e `workflow-state.json`
- [x] B6.1 — `PASS`; 5 microtasks complete; review `APPROVED` (reconciliação ADR-019 não marcou task, fase ou gate)
- [x] B6.2 — `PASS`; bugfix concluído; re-review `APPROVED`; zero crítico/atenção
- [ ] B6.3 — pending; unchecked; P6 restante; do not start B6.3
- [x] Next stop gate — `G6B`; B5.1/B5.2/B5.3/B6.1/B6.2 complete/review APPROVED; B6.3 pending; do not start B6.3

## acl-secure-by-default (B6.1 — P6 PermissionApplicationService + audit transacional + reconciliação ADR-019)
- [x] Current phase — `Execution/P6`
- [x] B6.1 — `PASS`; 5 microtasks complete; review `APPROVED`; zero blockers
- [x] Serviço de aplicação — `PermissionApplicationServiceImpl` único (replace-all, delete, audit, idempotência, hook `grantRevision`)
- [x] Capabilities — cumulativas; fingerprint canônico + payload hash
- [x] Audit EVERYONE — `EVERYONE_EXPOSE` na exposição, `EVERYONE_REVOKE` na remoção, warning `EVERYONE_PUBLIC_EXPOSURE`, `grant_origin=MANUAL`, `granted_by`=`app_user.id` resolvido na mesma transação
- [x] Idempotência — mesma key + mesmo fingerprint replay da resposta original; mesma key + fingerprint diferente `409` sem rows
- [x] Transação — `recordWithMutation` com mutation atômica; `AclRejectionAuditRecorder` `REQUIRES_NEW` para a auditoria de rejeição 422 sobreviver ao rollback
- [x] `LAST_MANAGE` — guardrail `409 LAST_MANAGE_REQUIRED` dentro do lock; sem reserva de idempotency key e sem operation/event
- [x] `NodeGrantServiceImpl` — virou adapter (bridge `AclPayloadContract.LEGACY_INTERNAL_DTO`, `level` → capabilities, delega)
- [x] Precedência — 400 estrutural → 404/403 no advisory lock → 422 semântico (audit `REJECTED`) → 409 idempotência/`LAST_MANAGE` → 503 rollback integral
- [x] Desvios declarados reconciliados por humano — `granted_by=app_user.id` (`V20260912001`); `EVERYONE_REVOKE` no delete (`V20260924002` CHECK); bridge legado até B6.2; guardrail `LAST_MANAGE` 409; `setInheritance` fora do contrato de escrita; infra 503
- [x] Reconciliação documental ADR-019 — PROPOSAL/SPEC/PLAN/TASKS/JIRA/`security-standard.md`; spec-gate 10/10, plan-gate 9/9, tasks-gate e contagens preservados
- [x] Review — `APPROVED`; zero blockers
- [x] Full suite — 721 unit + 382 IT = 1103; zero failures/errors/skips
- [x] Harness — 23/23; Flyway 23/23; Schema 5/5; main DB untouched
- [x] Processes — no Atlas own processes; pre-existing ports not killed
- [x] Brain — `regras/projetos/atlas-ecm/acl-secure-by-default/adr-019-reconciliacao-b61`; `regras/global/schema-check-como-fonte-normativa-de-auditoria`; `sessoes/atlas-ecm/2026-09-25-reconciliacao-adr-019-acl`
- [x] B6.2 — `PASS`; bugfix concluído; re-review `APPROVED`; zero crítico/atenção
- [ ] B6.3 — pending; unchecked; P6 restante; do not start B6.3
- [x] Next stop gate — `G6B`; B5.1/B5.2/B5.3/B6.1/B6.2 complete/review APPROVED; B6.3 pending; do not start B6.3
- [x] Scope — governance-only; only `workflow-state.json` + `JIRA_BOARD.md`; no code, migrations, frontend, SPEC, PLAN or TASKS changes

## acl-secure-by-default (B6.2 — P6 HTTP contract: bugfix ancestorChain/anti-oracle/422 + re-review)
- [x] Current phase — `Execution/P6`
- [x] B6.2 — `PASS`; bugfix concluído; re-review `APPROVED`; zero crítico/atenção
- [x] Escopo do batch — caminho HTTP: DTO canônico, controllers finos, precedência ADR-018
- [x] Initial review — `CHANGES_REQUIRED`; 4 achados publicados pela revisão
- [x] Achado 1 (CRÍTICO) — `ancestorChain` consultava `inheritPermissions` com o tipo do alvo em vez do ancestral; **todas** as rotas de ACL de `DOCUMENT` (P5 list, P6 replace, P7 inheritance, P8 delete) respondiam 404
- [x] Achado 2 — anti-oracle quebrado no `requireManage`: nível efetivo nulo (ou abaixo de `READ`) respondia 403 e expunha a existência do recurso; a regra é 404 genérico
- [x] Achado 3 — precedência: `NodePermissionWebMapper` lançava 422 semântico **antes** de `requireManage`; payload não canônico sobre recurso inexistente/cross-tenant vazava 422
- [x] Achado 4 — máscara de teste: `NodePermissionIT` injeta `TestReader` `@Primary` que zera a cadeia de ancestrais e o `inherit` real, escondendo o achado 1
- [x] Bugfix — artefato `.spec/bugs/acl-ancestor-chain/TASKS.md` concluído
- [x] Correção 1 — `NodeInheritanceReader.ancestorType(ResourceType)` (default `FOLDER`): o tipo do ancestral é conhecimento do reader, a fronteira que conhece a árvore
- [x] Correção 2 — `AclManageGuard.ancestorChain` lê a flag de cada ancestral com `inheritanceReader.ancestorType(type)` e expõe `ancestorType(type)`
- [x] Correção 3 — `requireManage` reordenado: sem `READ` (nível/level nulo) ou cross-tenant → `TenantResourceNotFoundException` 404 genérico; `READ` confirmado e `< MANAGE` → `NodeAccessDeniedException` 403
- [x] Correção 4 — `NodeGrantServiceImpl.setInheritance` carrega o pai com o tipo do ancestral (2 linhas); sem isso o P7 de `DOCUMENT` continuava 404
- [x] Correção 5 — `PermissionReplaceCommand.nonCanonicalShape` com construtor de 8 argumentos retrocompatível; payload misto (`permissions` + `level`) não vira autorização por acidente (ADR-018 C1)
- [x] Correção 6 — `PermissionApplicationServiceImpl`: shape não canônico devolve `ACL_NON_CANONICAL_PAYLOAD` como primeira regra semântica, **depois** de `requireManage` (404/403) e **antes** de 409; `permissions: []` continua 400 estrutural
- [x] Correção 7 — `NodePermissionWebMapper` não lança mais 422; apenas marca o comando; 400 estrutural preservado
- [x] Efeito colateral documentado — `CanonicalAclFingerprint.normalizePermissions` lançava para conjunto vazio e devolvia 503 em vez de 422; a variante leniente `fingerprintForRejectedRequest` (ADR-018 §6.3.3) representa o conjunto vazio como a forma canônica do shape não canônico
- [x] Comportamento discovered e documentado (não alterado) — `inherit=false` fecha a cadeia no próprio documento; ator com `MANAGE` só herdado é autorizado e a mutação é aplicada, mas a resposta re-resolve `MANAGE` no documento fechado e devolve 404 anti-oracle; fail-closed e pinado por `whenBreakInheritanceWithoutOwnManage_thenActorIsLockedOutAfterTheChange`
- [x] Prova do bug (TDD vermelho) — `DocumentAclRealReaderIT` 11/14 falhando com 404 enquanto `ancestorChain` usava o tipo do alvo
- [x] Validação — `DocumentAclRealReaderIT` 14/14 (reader real `DocumentNodeInheritanceReader`, sem `@Primary`); `AclManageGuardTest` 15/15; `AclHttpContractIT` 25/25; `NodePermissionIT` 15/15
- [x] Full suite — 717 unit + 428 IT = 1145; zero failures/errors/skips
- [x] Harness — 23/23; Flyway 23/23 clean (nenhuma migration nova); Schema 5/5; main DB untouched
- [x] Isolamento — banco principal `atlas_ecm` intacto: 19 linhas em `flyway_schema_history`, última `20260912008`, nenhuma tabela de audit criada; ITs em container efêmero
- [x] Processes — nenhum processo Atlas próprio criado; `:8080` livre; `:5173` pertence a outro projeto (`hive/frontend`, outra sessão)
- [x] Re-review — `APPROVED`; zero crítico; zero atenção
- [x] Sugestão verde 1 — `ancestorType` JavaDoc para o caminho de extensão a um futuro tipo de nó; nonblocking
- [x] Sugestão verde 2 — tratamento defensivo de item nulo no mapper; nonblocking porque o `@Valid` do Spring bloqueia antes do mapper
- [x] Sugestão verde 3 — semântica de payload misto (`permissions` + `level`); nonblocking
- [x] Contagem verificada no closeout — aggregate dos failsafe reports = **428** IT (bate com o artefato do bug); a instrução de closeout citava 430 IT, número não reproduzível, então 428 foi registrado; unit nominal 717 do harness (aggregate cru dos XML surefire = 767 porque alguns poms incluem `**/*IT.java` no surefire) — follow-up nonblocking
- [x] Bug fixed registrado — `B6.2-acl-ancestor-chain`; fixed; achado pelo review inicial; evidência `.spec/bugs/acl-ancestor-chain/TASKS.md`
- [x] Brain — `estudos/projetos/atlas-ecm/acl/b6-2-ancestor-chain-anti-oracle`; `regras/global/test-fixture-permissivo-mascara-bug`; `regras/projetos/atlas-ecm/acl-secure-by-default/b62-thin-controllers-adr018-2026-09-25`
- [x] B6.1 — segue `PASS`/review `APPROVED`; reconciliação ADR-019 continua registrada como done
- [ ] B6.3 — pending; unchecked; P6 restante; do not start B6.3
- [x] Next stop gate — `G6B`; B5.1/B5.2/B5.3/B6.1/B6.2 complete/review APPROVED; B6.3 pending; do not start B6.3
- [x] Scope — governance-only; only `workflow-state.json` + `JIRA_BOARD.md`; no code, migrations, frontend, SPEC, PLAN or TASKS changes

## acl-secure-by-default (B6.3 — P6 membership/group events + processed_event idempotency + Instant fix + re-review)
- [x] Current phase — `Execution/P6`
- [x] B6.3 — `PASS`; 5 microtasks complete; review `APPROVED`; zero crítico/atenção
- [x] Escopo do batch — eventos de membership/grupo, `processed_event` idempotency, request-time membership port
- [x] Semântica `GroupMemberRemoved` — saiu do grupo: **zero mutação de grant**; grant direto preservado e linha de `node_grant` do grupo preservada; só o sujeito grupo deixa de contar (`group_member` + `GroupMembershipQuery`)
- [x] Rename `MemberRemoved` → `GroupMemberRemoved` — o nome antigo não distinguia "saiu do grupo" de "membership removida", que são contratos opostos; `GroupMemberServiceImpl.removeMember` proibido de publicar evento de membership (garantido por teste)
- [x] Semântica `CompanyMembershipBlocked` — **zero mutação**; grants ficam dormentes; o evento não é autoridade
- [x] Semântica `CompanyMembershipRemoved` — **zero mutação**; grants dormentes; sem caminho de reativação no mesmo evento (`unblock` não publica evento)
- [x] Semântica `GroupDeleted` — revoga **só o sujeito grupo** (`deleteByGroupSubject` com `companyId`); grants diretos de usuário preservados
- [x] Membership request-time — status `ACTIVE` resolvido na requisição (`AclGateImpl.requireActiveMembership` → `company_user.status='ACTIVE'`); sem cache de grant; negação é 404 genérico anti-oracle
- [x] `processed_event` — `(consumer, idempotency_key)` gravado na **mesma transação** do efeito (`ProcessedEventStore.processOnce`, REQUIRED); redelivery e concorrência são no-op; chaves determinísticas `{groupId}:{companyUserId}:removed:v1`, `{groupId}:deleted:v1`, `{companyUserId}:membership:{blocked|removed}:v1`
- [x] PII-free — payload mínimo `eventId, version, companyId, groupId/companyUserId, by, at`; `reason` free-text do `block()` não vai para o evento; nada de nome, e-mail ou documento
- [x] No purge — membership blocked/removed deixa grants **dormentes**, sem purge; zero delete físico de histórico
- [x] Initial review — 1 achado `ATENÇÃO`: `GroupMemberRemoved` usava `LocalDateTime` enquanto o resto do contrato de eventos é `Instant`
- [x] Fix — `GroupMemberRemoved` normalizado para `Instant`; contrato de timestamp do evento unificado
- [x] Re-review — `APPROVED`; zero crítico; zero atenção
- [x] Validação producers/listener — `GroupMemberRemovedIT` 5/5; `MembershipRevocationIT` 5/5; `RevocationRedeliveryIT` 7/7
- [x] Full suite — 1234 testes; 0 failures / 0 errors / 0 skips
- [x] Contagem registrada como reportado — 1234 (closeout). A nota de brain `b6-3-membership-events-2026-09-25` registra `788 unit + 445 IT = 1233`; diferença de 1 não reconciliada aqui — follow-up nonblocking, mesmo tratamento do case B6.2 (430 vs 428)
- [x] Harness — 23/23; Flyway 23/23; Schema 5/5; main DB untouched
- [x] Processes — nenhum processo Atlas próprio criado; portas de outro projeto não mortas
- [x] Desvio 1 — `AclGrantsRevoked` **não** criado: nenhum consumidor novo exige o evento, portanto nenhum contrato novo foi exposto
- [x] Desvio 2 — audit `REVOCATION` deferido para B8; B6.3 entrega o efeito de revogação, a trilha de auditoria fica para a fase de auditoria
- [x] Desvio 3 — publicação via `ApplicationEventPublisher` direto no `identity` impl; abstraído em fase posterior quando houver consumo externo (broker)
- [x] Sugestão verde — chave de idempotency é UUID sem `company_id`; não colide com a chave `(company_id, idempotency_key)` de ACL e fica nonblocking
- [x] Brain — `regras/projetos/atlas-ecm/acl-secure-by-default/b6-3-membership-events-2026-09-25`; `regras/global/acl/aclgate-load-vs-require-membership-check` (lição global: negação por membership se prova em `require`/`resolvePage`, nunca em `load`); `regras/projetos/atlas-ecm/acl-secure-by-default/b63-group-member-removed-instant-2026-09-25`
- [x] B6.1 — segue `PASS`/review `APPROVED`; reconciliação ADR-019 continua registrada como done
- [x] B6.2 — segue `PASS`/re-review `APPROVED`; bugfix `acl-ancestor-chain` continua fechado
- [x] P6 — concluído (B6.1 + B6.2 + B6.3)
- [x] B7.1/B7.2 — `PASS`/review `APPROVED`; B7.3 `PASS`/review `APPROVED` (harness 55/55); P7 concluído (P7: projeção exata + snapshot `grantRevision` + painel ACL frontend)
- [x] Next stop gate — `G7B` **satisfeito**; B6.1/B6.2/B6.3 e B7.1/B7.2/B7.3 complete/review APPROVED; P7 concluído; B8.1 aguarda aprovação explícita do usuário
- [x] Code review — `passed`; `harness` 23/23
- [x] Scope — governance-only; only `workflow-state.json` + `JIRA_BOARD.md`; no code, migrations, frontend, SPEC, PLAN or TASKS changes

## acl-secure-by-default (B7.1 — P7 projeção exata + reconciliação ADR-020)
- [x] Current phase — `Execution/P7`
- [x] B7.1 — `PASS`; 5 microtasks complete; review `APPROVED`; zero crítico/atenção
- [x] Escopo do batch — projeção exata em janelas de até 100 candidatos, total pós-filtro exato sem `adjustedTotal`, DRAFT direto, tie-breaker determinístico
- [x] ADR-020 §1 — `Isolation.REPEATABLE_READ` + `readOnly=true` nas **cinco** entradas de projeção multi-window: `FolderServiceImpl.filter`/`children`/`tree`/`documentsInFolder` e `DocumentServiceImpl.filter`
- [x] ADR-020 §2 — justificativa: sem snapshot MVCC único, `READ_COMMITTED` entrega visibilidade distinta por statement; total exato, tie-breaker e detecção de janela inconsistente perdem garantia (linhas somem/entram entre janelas)
- [x] ADR-020 §3 — escopo estreito: **nenhuma** outra query muda; demais leituras de `document`/`access-control` em `SUPPORTS`/default; `DocumentVersionService.listVersions` e `DocumentServiceImpl.findById` intocados
- [x] ADR-020 §4 — fail-closed 503 genérico em duplicata de `id` entre janelas, 11ª janela/estouro de 1.000 candidatos, deadline estourado, `WindowOutcome` nulo e falha de query; zero página/total parcial; log estruturado sem PII
- [x] ADR-020 §5 — `REPEATABLE_READ` (intra-request) complementa o `grantRevision` de B7.2 (inter-request); nenhum substitui o outro
- [x] ADR-020 §6 — exceção registrada como **DEV-06** em SPEC §3.3, com limite às cinco entradas; propagar isolamento exige SPEC nova
- [x] Exceção justificada no `backend-coding-standards.md` — delta aplicado: `SUPPORTS`/`NOT_SUPPORTED` continua a regra genérica de leitura; bullet `Atlas ECM (ACL, ADR-020)` registra a exceção limitada; registro também no Delta Specs de SPEC §14, PROPOSAL §9 e PLAN §12
- [x] Débitos não bloqueantes (4 itens, 3 follow-ups) — `.spec/tech-debts/acl-secure-by-default/TASKS.md`: `TD-ACL-B71-01` scanner duplicado ~70 linhas (extrair B7.2+), `TD-ACL-B71-02` ancestrais de `folderChainsForEntities` dispersos (monitorar), `TD-ACL-B71-03` `resolveCurrentNumber` 1 query/página (pré-existente), `TD-ACL-B71-04` `DocumentVersionService.listVersions` `Page` completa (pré-existente)
- [x] Validação — full suite **761 unit + 468 IT = 1229**, 0 failures / 0 errors / 0 skips
- [x] Schema alignment — 5/5
- [x] Flyway — 23/23 clean
- [x] Main DB — untouched
- [x] Brain — `regras/projetos/atlas-ecm/acl-secure-by-default/b71-exact-projection-windows-2026-09-25`; `regras/global/maven/maven-stale-jar-integration-tests`; `regras/projetos/atlas-ecm/acl-secure-by-default/acl-pagination-harness-lessons`
- [x] Gates — spec-gate 10/10, plan-gate 9/9, tasks-gate 10/10; `workflow-state.json` válido; diff check sem alteração de código
- [x] Escopo — governance-only; `PROPOSAL.md`, `SPEC.md`, `PLAN.md`, `TASKS.md`, `JIRA_BOARD.md`, `.agents/rules/backend-coding-standards.md`, `.spec/tech-debts/acl-secure-by-default/TASKS.md`, `workflow-state.json`; zero código, migrations, testes ou frontend
- [x] B7.2 — `PASS`; 5 microtasks complete; review `APPROVED`; zero crítico/atenção
- [x] Migration autorizada — `V20260926001__acl_resolution_snapshot.sql` (`access-control/dbupdate`): `acl_grant_revision` + `acl_resolution_snapshot`, índices `(company_id, filter_hash)` e `refreshed_at`; autorização e aplicação no mesmo batch
- [x] Blocker B7.2 resolvido — nota `regras/projetos/atlas-ecm/acl-secure-by-default/b7-2-snapshot-schema-blocker-2026-09-26` (sem tabela para revision/snapshot) fechada: DDL autorizada e aplicada no mesmo batch; nenhuma entidade sem `CREATE TABLE`
- [x] `PersistentGrantRevisionAdvancer` — revisão monotônica atômica dentro da transação de mutation; rollback da mutação reverte a revision
- [x] `AclResolutionSnapshotService` sobre a port `AclSnapshotStore` — `SNAPSHOT_TTL` 15min, `open`/`resume`/`refresh`/`purgeExpired` idempotente, `isExpired` no limite exato; `ACL_SNAPSHOT_CHANGED` → 503 genérico
- [x] `AclSnapshotCursor` — record imutável (companyId, filterHash, lastKey, grantRevision); `filterHash` SHA-256; `lastKey` determinístico para `createdAt DESC, id ASC`; envelope opaco `v1` com digest anti-corrupção; `requireScope`/`requireCurrentRevision` fail-closed
- [x] Autoridade do `grantRevision` — `AclSnapshotStore.currentRevision` é a única fonte; nunca vem do cliente
- [x] DTOs — `grantRevision` ausente de todos os DTOs (nem aceito nem retornado)
- [x] Snapshot sem PII — payload mínimo: company, hash canônico de filtro, revision, boundary key; zero token
- [x] Validação — `AclResolutionSnapshotServiceTest` 19/19; `AclSnapshotCursorTest` 14/14; `AclSnapshotConsistencyIT` 12/12; `access-control` unit 217
- [x] Schema alignment — 5/5
- [x] Flyway — 24/24 clean
- [x] Main DB — untouched (nenhuma migration/DDL/DML aplicada; ITs em container efêmero)
- [x] Sugestões verdes (3, nonblocking) — `@Autowired` redundante; IT envelhece o snapshot com SQL manual em vez da API de TTL/purge; tolerância de +1min em `updated_at` por clock skew
- [x] Brain — `regras/projetos/atlas-ecm/acl/acl-snapshot-grant-revision-b7-2`; blocker `.../b7-2-snapshot-schema-blocker-2026-09-26` marcado resolvido
- [x] B7.1 — segue `PASS`/review `APPROVED`; ADR-020 continua reconciliado (DEV-06 limitado às cinco entradas)
- [x] B6.1/B6.2/B6.3 — seguem `PASS`/re-review `APPROVED`; reconciliação ADR-019 continua registrada como done
- [x] Gates — `workflow-state.json` válido (round-trip `indent=2`); diff check sem alteração de código, migration, SPEC, PLAN ou TASKS
- [x] Escopo — governance-only; `workflow-state.json` + `JIRA_BOARD.md`
- [x] B7.3 — `PASS`; review final `APPROVED`; zero crítico / zero bloqueante; P7 **concluído**
- [x] Escopo do batch — **somente frontend** (`frontend/src/modules/acl/**` + i18n); sem backend, sem migration e sem B8
- [x] Payload canônico — replace sem `level` legado; sem `grantedBy`/PII
- [x] EVERYONE opt-in — `confirmPublicExposure` obrigatório, warning `EVERYONE_PUBLIC_EXPOSURE`, marker por linha, confirmação re-armada na edição
- [x] Erros code-first — `aclMachineCode` com precedência `code` > mensagem UPPER_SNAKE (`GlobalExceptionHandler.handleBase` omite `code`); `INHERITANCE_REQUIRES_OWN_GRANT`, 409 de `GrantConflictException` com refetch, 422 genérico `payloadRejected`; códigos fictícios removidos; 404 anti-oracle
- [x] C1 (crítico, corrigido) — escrita fail-closed: `canWrite = loadedOnce && loadedType:type:id && !isLoading`; `refuseWriteWithoutState` antes de save/toggle/remove; replace vazio nunca chega ao `http`
- [x] Y5 — recusa visível (banner + inline + live region) com form aberto; sem return silencioso
- [x] Y-A — `showTable = loadedOnce && !isLoading`: tabela sobrevive a erro de escrita, some só em GET falhado
- [x] Y-B — buffer local único `aria-live=polite`; banners `role=note`; anúncio exatamente uma vez
- [x] Y-C — identidade `type:id`; nenhuma escrita entre recursos/tipos diferentes
- [x] Y-D — sem sink global de toast; `toast.items` permanece `[]`
- [x] TD-ACL-B73-04 (resolvido) — `pendingRemove` limpo no `finally`; diálogo fecha quando a escrita assenta; banner + `Retry` alcançáveis
- [x] TD-ACL-B73-03 (resolvido) — refetch autoritativo pós-DELETE (`load({ background: true, announceWarnings: false })`); warning é sempre veredito do GET
- [x] Corrida de load — `loadSequence` monotônico impede resposta obsoleta de pintar estado de outro recurso
- [x] H1 — `npm run test:run` **710/710** (91 arquivos; ACL 219 = composable 63 + componente 72); `npm run build` verde
- [x] H3 real (Chrome + backend :8080 + PostgreSQL) — **55/55 PASS**; matriz 403/409/422/503; EVERYONE com `DELETE` → `GET /permissions` comprovado na network → banner limpo; reopen limpo; 375×800 sem overflow
- [x] Evidência — `.spec/backend/acl-secure-by-default/evidence/p7/harness/` (`b73-td.js`, `harness-b73-td.log`, `td/result-td.json`, 8 screenshots)
- [x] Console / Network — 0 erros inesperados (4 = recusas injetadas), 0 warnings; 23×2xx + 4 recusas injetadas
- [x] Limpeza — `:8080` e `:5173` livres
- [x] Main DB — untouched (batch frontend-only)
- [x] Débitos — `TD-ACL-B73-03`/`04` **resolvidos**; abertos `TD-ACL-B73-01` (lint não executável, P2), `-02` (toast sem host, P2), `-05` (a11y anúncio pós-refetch, P2), `-06` (UX refetch 5xx, P2), `-07` (retry em 403, P3) — `.spec/tech-debts/acl-secure-by-default/TASKS.md`; **nenhum bloqueia B8.1**
- [x] Limitação registrada — "remover um de dois EVERYONE" não reproduzível no backend real (422 `ACL_DUPLICATE_SUBJECT`); coberto por unit + DOM com fake stateful; caso single-EVERYONE verificado no browser real
- [x] Brain — `regras/projetos/atlas-ecm/acl-secure-by-default/acl-panel-c1-fail-closed-2026-09-26`; `.../acl/td-b73-03-04-warning-rederivation-and-dead-dialog`; `regras/global/frontend/estado-ui-visibilidade-vs-mensagem`; `sessoes/atlas-ecm/2026-09-26-b73-acl-panel-ya-yb-yc-yd`
- [x] Escopo do closeout — governance-only; `workflow-state.json` + `JIRA_BOARD.md` + `.spec/tech-debts/acl-secure-by-default/TASKS.md` + Brain; zero código, migration, SPEC, PLAN ou TASKS
## acl-secure-by-default (B7.3-UX-A — painel de permissões, 5 P1 + 2 P2) — APROVADO
- [x] Sub-batch **A** — `APPROVED`; 2 rodadas de review; **zero crítico**; libera o sub-batch B
- [x] **745 testes / 93 arquivos / 0 falhas** (710 → 745, +35); `npm run build` limpo; **harness 17/18**
- [x] Corrigidos: **P1-05** (recusa dentro do modal, sink único na camada de topo), **P1-06** (alvos ≥44px), **P1-07** (destino único de anúncio + `acl.form.subjectKind`), **P1-08** (UUID em disclosure "Avançado"), **P2-05** (`X` no cabeçalho), **P2-06** (foco inicial no título), **A-5** (`acl-saving` colapsado no buffer)
- [x] 🔵 **P1-09 do parecer: REPRODUÇÃO REFUTADA por medição** — `Modal.vue:51` teletransporta e `GrantFormModal`/`ConfirmDialog` são **irmãos** de `acl-body` (o container do trap em `AclPanel.vue:301`); o `keydown` **não** chega por bubble. A recusa a corrigir às cegas foi correta: `stopPropagation` num composable compartilhado por 4 overlays teria quebrado `Esc` nos outros três
- [x] 🔴 Causa do falso positivo: `stubs: { Teleport: true }` em `AclPanel.spec.ts` forjava o aninhamento de DOM — **removido**; os **77** testes de `AclPanel` passam agora contra o portal real
- [x] Defeito real encontrado: **dois `aria-modal="true"`** simultâneos (`AclPanel` incondicional + `ConfirmDialog.vue` **sem** `Teleport`) — corrigido; bug doc `.spec/bugs/acl-escape-nested-trap/` reescrito
- [x] Regressão capturada pelo próprio agente: mover a live region para dentro do modal **perdia** o anúncio de sucesso (live region criada preenchida é silenciosa) — resolvido com sink único + `formOpenedAtSeq` + preenchimento pós-mount
- [x] **A-2 com honestidade**: o check de alcance em 375 **falha** (`left=505..601`, `atingidoPor=null`, 2/2) — é o **UX-B83-P1-01 aberto e medido**; o critério **não** foi afrouxado para passar
- [x] **C-2**: captura-gate `vp-375x800-acl-grant-everyone-warning.png` existe, com 7 asserções (mais forte que "o modal cabe")
- [x] Débitos renomeados para faixa livre: `TD-ACL-B73-08` (inputs 36px), `-09` (2º destino de anúncio na paginação), `-10` (`ConfirmDialog` sem `Teleport`) — a colisão com `-02/-03/-04` já ocupados foi eliminada
- [x] Pendências honestas: **UX-B83-P1-01 aberto**, `en-US` **nunca renderizado** (aprovação visual parcialmente provisória), `P2-02`, `P3-05`, lint
- [ ] Sub-batch **B** — `BaseDataTable` + Drive (P1-01, P1-02, P1-03, P1-04, P1-10, P2-02); `pending`
- [ ] P9 (B9.1 bundle/manifesto, B9.2 readiness, B9.3 release) — `pending`; o `TASKS.md` exige **aprovação explícita separada**; **não autorizado**; do not start

## acl-secure-by-default (B8.3 — H1/H3/H4/H5 + Chrome + frontend + cleanup) — P8 CONCLUÍDO
- [x] B8.3 — `PASS`; **G8C assinado**; review `APPROVED` após as correções de governança
- [x] **H1** — backend **1415 = 850 surefire + 565 failsafe** 0/0/0 · frontend **710/710** em 91 arquivos · build exit 0 — **idêntico ao gate H2.2, zero regressão**
- [x] **H3** — 16/16 na UI real após **3 wipes**; 1 passo **adaptado** (wizard, porque o seed estava 503 — o wizard entrega company+admin+raiz+ACL do zero)
- [x] Network — 131 req / 130 res; `/api/api/` = **0**; **5xx = 0**; 4xx = 2 injetados; a órfã (`GET companies/filter`) declarada com causa **não determinada**
- [x] Console — **2 erros, ambos injetados**; **0 warnings**; 0 pageerror; varredura de 16 telas = 0 entradas
- [x] Segredos — 289 marcadores `<REDACTED>`; **0** JWT; **0** senha literal
- [x] Screenshots — 34 em 1280x800 e 375x800
- [x] **H4 técnico** — estados com `role="status"`; sem N+1 na camada HTTP (1 GET por recurso); RBAC com `acl-readonly`; 404 anti-oracle; nenhuma rota inventada
- [x] **H4 visual** — veredito do `ux-designer` (fonte da verdade): **10 P1 / 12 P2 / 5 P3**, 4 gaps de Pulse e 12 regras `UX-R01..R12` → `.spec/frontend/acl-panel/UX-PARECER-B8.3.md`
- [x] `REPORT.md` §7.1 **retraído** — "comportamento exemplar" era falso (`BrowseView.vue:171`+`:181+` dois estados contraditórios; `:131` CTA sem `disabled`; `BaseDataTable.vue:38,46` ações fora de tela em 375)
- [x] p95 sob 3× contenção — `folders.children` 83ms → **147ms**, margem **3,40×**; limiar 500ms e dataset de 1000 **intocados**; limitação declarada (3 JVMs/3 Testcontainers medem **host**, não banco) → `TD-ACL-P95-MARGIN` rebaixada a **P3**
- [x] 🔴 **P0 DE PRODUTO** — tenant sem pasta raiz: `CompanyServiceImpl.create` (`company/impl/.../CompanyServiceImpl.java:54-104`) **não provisiona raiz** (`rootGrantSeeder` tem 1 único caller, `ensureRoot()` tem **zero**) ⇒ **qualquer tenant criado por `POST /internal/companies` (tela de Companhias) nasce com 503 `ROOT_REPAIR_REQUIRED` permanente**. Bug reescrito com 2 classes (semente **e** API) e opções BE-01/BE-02/BE-04
- [x] 🔴 **UX-B83-P1-09 confirmado no código** — `useFocusTrap.ts:39-42` chama `onEscape()` **sem `stopPropagation`**; `GrantFormModal` é filho DOM do diálogo do painel ⇒ `Esc` fecha **os dois** e **perde o rascunho**; 2× `aria-modal="true"]`. Bug aberto em `.spec/bugs/acl-escape-nested-trap/`, repro em navegador pendente
- [x] Os outros 9 P1 de UX registrados em `.spec/tech-debts/acl-secure-by-default/TASKS.md` — nenhum implementa correção neste batch
- [x] 🚨 **Incidente de processo** — um agente de harness usou **`pkill -f`** descuidado e derrubou o stack do **projeto `hive`** (`:8080`/`:5173`), causa não determinada. **Regra nova em `.agents/rules/harness-continuous.md` H5.1**: `pkill -f` **proibido**; cleanup só por `lsof -ti :PORT` → PID → `kill`, com a saída do `lsof` anexada. Dívida `TD-ACL-HARNESS-PKILL` (P1 de processo). Portas do hive verificadas e **não mortas**
- [x] `DESIGN.md` **DEC-A11Y-04 emendado → DEC-A11Y-05** (doutrina de anúncio único, `role="note"` como padrão) — sem isso um agente futuro **reintroduziria** a duplicação de anúncio que o B7.3 removeu
- [x] `TD-ACL-UX-01` (P2) `/logout` → 401 com JWT stateless: chamada inútil que **contamina a métrica de console limpo**; exige decisão de produto
- [x] `TD-ACL-UX-02` (**P1 de empacotamento**) `VITE_API_URL` com duplo uso + **zero CORS** ⇒ o frontend é impossível de servir em origem própria sem proxy; bloqueador para produção/CDN
- [x] Escopo — **ZERO** alteração de produção/frontend; nenhum teste frontend tocado; 0 skip
- [x] Ressalvas honestas — sem artefato de prova do wipe (container recriado depois); `en-US` **nunca renderizado** (sem locale switcher); estado mais denso do modal EVERYONE em 375 **nunca capturado**; Brain MCP oscilou entre 410 e OK
- [x] MT-B8.3-01..07 concluídos (05 = técnico + UX avaliado com veredito emitido); **gate de aprovação de P9 intocado**

## acl-secure-by-default (B8.2 — SEC-24..27 + RNF-01..20)
- [x] B8.2 — `PASS`; **G8B assinado**; review final `APPROVED` após 2 rodadas; zero crítico
- [x] Pre-Delegation Gate (H2.2) — baseline **1389 = 850 surefire + 539 failsafe**, 0/0/0
- [x] SEC-24 — auditoria transacional: sucesso 1+1+1 na mesma tx; falha → **0/0/0 rows + 503**; log secundário best-effort anti-PII limpo; `REJECTED` audit-only sobrevive ao rollback
- [x] SEC-25 — `granted_by`=app_user, `grant_origin=MANUAL`; revoke por replace-all **e** por DELETE emitem `EVERYONE_REVOKE`; matriz do CHECK exercitada nos dois sentidos (5 recusadas, 3 admitidas)
- [x] SEC-26 — replay no-op; 409 com zero escrita
- [x] SEC-27 — retenção: 7 anos exatos nas duas tabelas, CHECK recusa 6y/1y, sem purge entre replaces, 7 chaves de metadata PII recusadas
- [x] RNF de performance com protocolo real — 1000 candidatos, sem cache, **5 warmups + 30 runs**, clock in-JVM, `p95≤500ms` e `timeout 750ms` como **asserts ativos**, `@Nested DeadlineBudget` com `deadline-ms=1` fail-closed, prova reflexiva de ausência de cache
- [x] p95 real por entrada — `documents.filter 137` · `documentsInFolder 154` · `children 329` · `tree 206`; **pior 329ms vs 500ms = margem 1,5×** (números escritos à mão eram 50/68/124/105 — **corrigidos**)
- [x] p50/p95/max **emitidos** em `stdout` (`P95PROBE`) e em `target/p95-probe.csv` (G1 — métricas auditáveis, não prosa)
- [x] Non-vacuity do SEC-24 = **fatoriel 2×2** — M6/M7 vermelhos no mesmo teste; **M7′ (controle) verde isola `@Transactional(REQUIRED)` como causa**; M8 (fingerprint) **inerte** no sequencial
- [x] Reversão — `sha256 AclAuditServiceImpl` byte-idêntico ao pré-batch; `@Transactional(REQUIRED)` presente; jar de `~/.m2` reinstalado; varredura de marcador no `.class` = 0
- [x] Contagem **derivada dos XML** (nunca de `@Test` cru) — 850 surefire (90 arquivos) + 565 failsafe (62) = **1415** em 152 arquivos, 0/0/0; 9/9 classes conferem
- [x] Split 852/563 desmontado — `563` era o bloco de console do failsafe do `bootstrap`, que **omite `DocumentTypeSecurityIT`** (2 testes, roda em `metadata/web/internal`); `852` era plug `1415−563`, nunca medido. Surefire/failsafe são escopos de **nome de arquivo**, não de módulo
- [x] `ConcurrencyIT` +2 (`…RevisionAdvancesOncePerCommittedOperation`, `…TargetOneNode_thenAnotherNodeIsUntouched`) com tag de provenance; asserções do B8.1 conferidas intactas; 10/10 execuções verdes
- [x] `SchemaAlignmentTest` 5/5 — alterado **36 min antes** da janela (pré-existente), inventário com as 6 entidades de access-control
- [x] Afirmação **retirada, não reformulada** — "nenhum teste removido" é indeterminável (diretórios untracked, sem baseline; remover 1 + adicionar 2 manteria o delta +26). O erro está preservado em §5.5/§9
- [x] Reconciliação marcada como **corroborante** (4 de 6 termos declarados; "3 arquivos novos" inverificável)
- [x] Escopo — **ZERO diff de produção**, 0 migration, 0 frontend, 0 skip, nenhum limiar afrouxado, dataset não reduzido
- [x] Débitos — `TD-ACL-AUDIT-FINGERPRINT-2LDEF` (P2, janela TOCTOU sem teste), `TD-ACL-P95-MARGIN` (P2, pré-SGO), `TD-ACL-P95-CSV-HEADER` (P3), `TD-ACL-EVERYONE-REVOKE-DERIVADOR` (P2) — **nenhum bloqueia B8.3**
- [x] Brain MCP **HTTP 410** para qa-engineer **e** orchestrator; notas 1 e 2 persistidas em `evidence/p8/brain-pending-b82-orchestrator.md` para replay
- [x] Recomendações do reviewer para B8.3 — rodadas de **contenção** do p95 (`children` é a única entrada com 65,8% do budget) junto do H3 real; guard relativo `p95 ≤ 3×p50`; 3 execuções do bloco de latência antes de tratar 500ms como SGO
- [x] MT-B8.2-01..05 fechados; **gate de aprovação de B8.3 intocado**

## acl-secure-by-default (B8.1 — matriz de segurança SEC-01..23 + B8.1-fix)
- [x] B8.1 — `PASS`; **G8A assinado**; review final `APPROVED`; zero crítico
- [x] Pre-Delegation Gate (H2.2) antes do batch — baseline **1333 = 844 surefire + 489 failsafe**, 0/0/0
- [x] Matriz SEC-01..23 — 23/23 com **prova concreta e não-vácua**; 0 skip; **0 defeito pinado**
- [x] 7 ITs novas — `TenantIsolationACLIT`, `SubjectTenantIT`, `EveryOneOptInIT`, `ConcurrencyIT`, `LastManageGuardIT`, `DeniedResponseProjectionIT`, `AclEnforcementDisabledFailClosedIT`
- [x] SEC-14 — caso da chave de idempotência compartilhada reescrito **sequencial** (Req1 200; Req2 reuso com `EVERYONE` → 409, `everyoneRows==0`); caso concorrente de 6 threads mantido com 3 shapes distintos + `isNotEqualTo(union)`
- [x] SEC-19 — helper único `DeniedProjectionAssert` (27 body / 25 log markers derivados das coleções) + regex de UUID + camelCase + case-insensitive; captura de log com `ListAppender` **e** `OutputCaptureExtension`; canário A09 não-vácuo
- [x] `AclEnforcementDisabledFailClosedIT` — canário `@Value` da flag `isFalse()` + `AbstractIT#seedAclFixtureRows()` (SQL cru, sem auto-verificação pelo gate sob teste)
- [x] Sequencialidade declarada no `bootstrap/pom.xml` — `forkCount=1`, `reuseForks=true`, `junit.jupiter.execution.parallel.enabled=false` (o IT faz `ALTER TABLE … RENAME`)
- [x] **BF-01 (🔴)** — `ConcurrencyIT` não-determinístico (~25% de flake) corrigido; a evidência afirmava garantia de segurança **falsa**; 10 execuções → **10/10 BUILD SUCCESS, 30/30 verdes**
- [x] **BF-02 (P1, BUG-ACL-03)** — negação anti-oracle não gravava auditoria (violava A09); agora grava `REJECTED`/`ACL_SUBJECT_CROSS_TENANT` via `AclRejectionAuditRecorder` `REQUIRES_NEW`, chave server-generated, status/corpo inalterados, zero grant
- [x] **BF-03 (P1, BUG-ACL-01)** — literal `CompanyUser not found` eliminou o oráculo de existência cross-tenant; **normalização-por-exceção removida** (`firstAbsentSubject` + lookups escopados), não podada; `CompanyUserService.findByIdAndCompanyId` e `GroupService.findByIdAndCompany` novas
- [x] **BF-04 (P1-lite, BUG-ACL-02)** — `NoResourceFoundException` → 404 genérico; path do log sanitizado (120 chars, sem query string, sem control chars) + IT de log com path de 400 chars
- [x] **BF-05 / Y-1..Y-5** — id do sujeito como literal proibido no log; fixture knowledge saiu do helper; `EVIDENCE.md`; ADR-021 de retenção do identificador cross-tenant
- [x] Mutações — 10 + **1B substituta** (a mutação 1 provou-se **inerte** para a forma sequencial: replace-set uma vez sobre nó vazio) + 11/12/13; resíduo zero verificado por `grep MUTATION|BREAK=0`
- [x] H1 final — **1389 = 850 surefire + 539 failsafe**, 0/0/0; delta +53 no batch; 0 teste removido; 0 assert relaxado
- [x] Flyway 24/24 · SchemaAlignment 5/5 · `AclMigrationReversalIT` 16/16 · main DB untouched · 0 skip · 0 `deleteAll()`
- [x] Evidência — `.spec/backend/acl-secure-by-default/evidence/p8/b81-sec-matrix.md` e `.spec/bugs/acl-subject-anti-oracle/{TASKS,EVIDENCE}.md`; subdeclaração de diff de produção **corrigida, não apagada**
- [x] Colateral aceito e documentado — `500 → 503` no caminho de leitura de subject (envelope pré-existente): status correto para falha retryable, sem oráculo, inerte contra atacante; literal preservado; **proibido "corrigir" para 404** em batch futuro
- [x] Findings resolvidos — `BUG-ACL-01` (P1), `BUG-ACL-02` (P1-lite), `BUG-ACL-03` (P1)
- [x] Findings/dívidas em tech-debt — `BUG-ACL-04` (P3, `uq_node_grant_everyone` inalcançável hoje), `BUG-ACL-05` (P2), `TD-ACL-CAUSE-CHANNEL` (P2, A09 degradado), `TD-ACL-REJECTED-EVENTS-HOIST` (P3), `TD-ACL-EXISTS-PROJECTION` (P3) — **nenhum bloqueia B8.2**
- [x] Obrigação de closure (OBR-1..OBR-4) — merge da `ADR-021` na `SPEC.md` §2 pelo `sdd-compiler` **bloqueia o Archive**
- [x] Incidente honesto — 1ª rodada da etapa 1 teve 200 errors (container Postgres do Testcontainers morreu); reexecução do módulo e da suíte verdes
- [x] Escopo do closeout — governance-only; `workflow-state.json` + `JIRA_BOARD.md` + Brain; zero código
- [x] Next stop gate — `G7B` **satisfeito**; B7.1/B7.2/B7.3 complete/review APPROVED; code review `passed`; harness frontend 710/710 + H3 55/55

## l1-stage-b-default (onda 0 — C-01 stage B default + C-02 re-baseline) — P1/P2/P3 + P7
> PRD `prd-habilitacao-acl-l1` aprovado 2026-10-16 · ADR-001 congelado · SPEC/PLAN/TASKS em `.spec/backend/l1-stage-b-default/`.
> Resultado de produto: com a config padrão e **sem override**, `COMPANY_MEMBER` cria pasta e sobe documento (2xx onde antes era 403); rollback por env `ATLAS_ACL_L1_STAGE=A`, sem deploy, com restart.
- [x] **G1 PASS** (BE-01..BE-06) — review `APPROVED`, 0 críticos; `security/impl` 123 testes, 0 falha; 1 must-fix-before-done (divergência tab-B vs SPEC T2-01) declarada para o VERIFY
- [x] **G2 PASS** (BE-07..BE-15) — review `APPROVED`, 0 críticos; `bootstrap` 120/120 + `security` 61/61; desvios: `L1StageAOverrideIT` top-level (fallback SPEC §9.5) e 11ª refusal no sweep do L1-anchor
- [x] **G3 PASS** (BE-16..BE-20) — review `APPROVED` após 2 loops; `mvn clean install` BUILD SUCCESS, **838 ITs / 104 classes** + unit
- [x] **C-01 aplicado** — `application.properties:26` → `atlas.acl.l1.stage=${ATLAS_ACL_L1_STAGE:B}`; constante morta `STAGE_B_MEMBER_WRITE` removida (0 ocorrências); boot log `ACL L1 stage resolved: property=… stage=…` em `PermissionCatalog.java:35`
- [x] **Testes que mudaram de expectativa, nomeados** — `L1EnforcementIT` (matriz reescrita para o default B: `:141`, `:241`), `DeniedResponseProjectionIT:46` e `AclHttpContractIT:36` pinados em A, `NodePermissionIT:41` pinado em A, `AclMemberRootPersonalSecMatrixIT:44` retido em B, javadocs de `AclSecuritySweepIT:191-193` e `RootFolderQuotaRateLimitIT:20` corrigidos
- [x] **`L1StageBRollbackIT`** — prova dos dois lados (default B → 201; `@TestPropertySource(A)` → 403) com a linha `node_grant` do baseline igual nos dois contextos, para o delta ser provadamente L1
- [x] **EN-04 corrigido na origem** — premissa invertida: o **Failsafe roda a integração dentro do `mvn clean install`** (binding padrão do lifecycle `jar`), sem `-Pintegration`; `-Pintegration`/`-Dintegration.test.skip=false` são **NO-OP**
- [x] **Dívida registrada** — `.spec/tech-debts/integration-test-skip-switch/TASKS.md` (TD-01/02/03), incluindo `DocumentTypeSecurityIT` que **não** roda no build padrão (módulo sem Failsafe)
- [x] **Governança re-baselined** — `harness-config.md`, `gate-contract.md` (CI inexistente neste destino), `prd-adr-pipeline.md`, `workflow-rules.md`, `backend-integration-tests.md`, `AGENTS.md`, `.doc/{arquitetura-backend,especificacao-requisitos-ecm,roadmap-mvp-beta}.md`, `.sdkmanrc` (`java=21.0.8-zulu`), `backend/pom.xml`
- [x] **P7 H1** — `mvn clean install` exit 0 (05:57): unit **1159** + IT **838** + frontend **932**, 0 falha / 0 skip; H2 zero débito pré-existente (base 1096/819 → **+63 unit / +19 IT**)
- [x] **P7 H3** — Chrome real: membro cria pasta **201** e sobe documento **201** na UI; rollback `A→403` / `B→201` provado nos dois lados; 32 xhr (28×2xx / 4×4xx / **zero 5xx**); console 0 erro de app; i18n pt-BR; 7 screenshots
- [x] **P7 H4** — 1 achado **P2** (`403` sem `code` → i18n cru no front) + 3 **P3** pré-existentes; **zero P1**
- [x] **P7 H5** — `:8080`/`:5173` livres; DB descartável `atlas_l1qa` dropado; `brain_store` de 2 notas
- [x] **Evidência** — `.spec/backend/l1-stage-b-default/harness/` + `harness/l1-stage-b-default.json` (schema **válido**)
- [x] **Reconciliação 2026-10-26** — `TASKS.md` estava 20/20 em `Todo` apesar de G1/G2/G3 + P7 assinados; status corrigido para `Done (Gx)` com prova por arquivo (grep/leitura direta), ver `TASKS.md` §2.1
- [ ] **Fase 4.5** Security Verify (14 itens, skill `security-review`) → **Fase 5** `VERIFY.md` — `pending`
- [ ] **Commit do ciclo** — 20 arquivos sujos; trailer `Harness-Gate-Change` **obrigatório** (toca `.agents/rules/**`, path protegido) — `pending`
