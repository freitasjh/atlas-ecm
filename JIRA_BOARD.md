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
