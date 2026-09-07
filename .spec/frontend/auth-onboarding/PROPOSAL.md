# Change Proposal: Frontend Auth + Onboarding (Atlas ECM)

> **ID**: `frontend-auth-onboarding`
> **Status**: `Under Review`
> **Author**: architect (Principal Engineer)
> **Date**: 2026-09-04
> **Source**: Sessão `sessoes/atlas-ecm/2026-09-04-ux-login-cadastro.md` — parecer ux-designer (fonte da verdade) + backend company/identity imutável

---

## 1. Problem Statement

- **Contexto**: Frontend greenfield — não existe `frontend/` no repo. Backend `company` (POST /internal/companies + CRUD/filter) e `identity` (POST /internal/auth/login JWT RS256 com claim `company_id`, fluxos invite/accept, lockout 423, rate 429) prontos, mas sem superfície visual para testes e onboarding de tenants.
- **Impacto atual**: Sem login/cadastro visual, validação ponta-a-ponta exige curl/MockMvc; novos tenants não se auto-registram; fluxo 300 multi-tenant sem tela de seleção; risco de contrato frontend↔backend divergir quando frontend nascer sem SPEC.
- **Evidência**: `workflow-state.json` — `current_feature: frontend-auth-onboarding`, `current_phase: Análise (parecer ux-designer concluído)`; brain session `2026-09-04-ux-login-cadastro.md`; backend suite 146 verde (company 62+21, identity 38+25).

---

## 2. Proposed Solution

**Resumo**: Scaffold Vue 3 + shadcn-vue + Tailwind + Pinia com 4 rotas (`/login`, `/register`, `/select-company`, `/dashboard` shell) integradas aos contratos backend existentes, sob Design System Pulse.

**Abordagem**:
- Rotas + guards `public-only / auth-required / tenant-required` com redirect preservado (`?redirect=`).
- Stores Pinia `auth` (token/user) + `session` (currentCompany + lista 300) + axios instance com Bearer interceptor + tratamento 401 genérico.
- Wizard `/register` 4 steps (Identificação PJ/PF máscara dinâmica + slug preview editável → Contato → Endereço ViaCEP auto-fill → Admin root strength meter) + POST /internal/companies + auto-login pós-201.
- `/login` card + `/select-company` modal/tela para resposta 300 multi-tenant.
- Erros mapeados por campo: 409 slug/document inline com retenção; 401 genérico anti-enumeração; toast 423/429; anti duplo-submit + spinner global.
- i18n `vue-i18n` pt-BR default, chaves `auth.*`, `company.*`, `common.*` — zero hardcoded.
- Nenhum código escrito neste batch — apenas PROPOSAL + SPEC.

**Alternativas descartadas**:
- Monolito register single-page (descartado — D1 ux-designer: 30+ campos CompanySaveDTO exigem progressive disclosure; wizard reduz abandono).
- Slug server-only sem preview (descartado — D2: preview editável evita 409 surpresa e educa URL tenant).
- Token em cookie HttpOnly (descartado — backend emite JWT Bearer sem endpoint cookie; security-standard Atlas ECM aceita `localStorage("accessToken")`; refresh só se backend expuser — SPEC marca como condicional).
- Vuetify/PrimeVue (proibido — stack definitiva shadcn-vue).

---

## 3. Scope

### In Scope
- [ ] Scaffold `frontend/` (Vite + Vue 3.5 + TS + shadcn-vue + Tailwind + Pinia + vue-router + vue-i18n + axios + vee-validate+zod + lucide-vue-next) — especificado, não implementado neste batch
- [ ] 4 rotas: `/login`, `/register`, `/select-company`, `/dashboard` (shell pós-auth com sidebar 240/64 + topbar 56px Pulse)
- [ ] Guards + stores + axios interceptors + error mapping 200/300/400/401/409/423/429
- [ ] Wizard 4 steps + máscaras CPF/CNPJ dinâmicas + ViaCEP + strength meter + slug preview
- [ ] i18n keys `auth.* / company.* / common.*` pt-BR (+ en-US esqueleto)
- [ ] Contratos API espelhados do backend (imutáveis) + plano de testes (Vitest + Chrome DevTools Network/Console/Snapshot)

### Out of Scope
- Implementação de telas/componentes (próximo batch `developer-engineer` + TASKS).
- Conteúdo real do `/dashboard` (documentos, busca, workflow) — shell vazio com slot.
- Mudanças backend (contratos imutáveis; divergência 300 payload lista companhias vira pergunta aberta, não mudança).
- Refresh-token rotation real (só se backend expuser endpoint; SPEC marca `CONDICIONAL`).
- E2E greenfield H3 completo (harness contínuo roda no batch de implementação).

---

## 4. Architecture Impact

| Aspecto | Impacto | ADR Necessário? |
|---------|---------|-----------------|
| Backend (módulos afetados) | Nenhum — contratos consumidos read-only | Não |
| Frontend (componentes/stores) | Novo `frontend/src/`: router, guards, stores auth/session, services company/auth/viacep, views Login/Register/SelectCompany/DashboardShell, componentes wizard | Não (stack já decidida em AGENTS.md) |
| Banco de dados (migrations) | Nenhuma | Não |
| Multi-tenancy | Contexto via claim `company_id` do JWT; troca de company = re-login; sem header `X-Tenant-ID` | Não (reafirma decisão backend) |
| Segurança / RBAC | Login sem `@HasPermission` (público justificado); demais rotas autenticadas; anti-enumeração 401; rate-limit UX | Não (validado security-review Fase 1) |
| Eventos (Kafka/async) | Nenhum | Não |

---

## 5. Delta Preview

| Documento Alvo | Tipo de Mudança | Seção Afetada |
|----------------|-----------------|---------------|
| `AGENTS.md` | MODIFIED | Estado atual — adicionar `frontend Auth+Onboarding SPEC aprovada, sem código` |
| `.agents/rules/frontend-coding-standards.md` | ADDED | Seção `Auth + Onboarding (Atlas ECM)` — guards, stores, interceptors, wizard, i18n keys |
| `spec-developed.md` (raiz, se existir) | ADDED | Entrada `frontend-auth-onboarding — SPEC (sem código)` |

---

## 6. Risk Assessment

| Risco | Probabilidade | Impacto | Mitigação |
|-------|---------------|---------|-----------|
| Payload 300 multi-tenant divergir (lista companhias formato) | Média | Alto | SPEC marca contrato como `A CONFIRMAR`; TASKS batch seguinte inclui task de spike contrato antes de implementar SelectCompany |
| CompanySaveDTO 30+ campos sem doc campo-a-campo | Média | Médio | SPEC usa progressive disclosure por step; TASKS inclui task de levantamento DTO real no backend antes de codar wizard |
| ViaCEP fora do ar / latência | Baixa | Médio | Auto-fill best-effort com fallback manual + debounce; erro ViaCEP nunca bloqueia submit |
| Slug race (409 pós-preview) | Média | Baixo | Preview é hint; 409 inline por campo com retenção + sugestão alternativa |
| Refresh endpoint inexistente | Média | Baixo | Interceptor 401 faz logout limpo + redirect /login; refresh só condicional |

---

## 7. Success Criteria

- [ ] PROPOSAL + SPEC salvos em `.spec/frontend/auth-onboarding/`
- [ ] Parecer ux-designer incorporado em seção UX/visual da SPEC (Pulse, wizard, guards, i18n)
- [ ] Zero 🔴 spec-review/security-review pendente (ou listados com plano)
- [ ] Nenhum código frontend escrito (sem `frontend/`)
- [ ] Rotas, guards, stores, interceptors, wizard, máscaras, ViaCEP, strength meter especificados
- [ ] Tratamento 200/300/400/401/409/423/429 + i18n keys + contratos API na SPEC
- [ ] Critérios de aceite dos 7 itens + plano de testes (Vitest + DevTools) na SPEC

---

## 8. Completion Metadata

- **Archived on**: —
- **Duration**: —
- **Archive path**: —
- **Files changed**: —
