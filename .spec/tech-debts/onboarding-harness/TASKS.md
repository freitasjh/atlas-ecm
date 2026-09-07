# Tech Debt — onboarding-public / harness recorrência (Atlas ECM)

Origem: bugfix onboarding-public B2→B4 (H3 BLOCKED por config/schema; 8 gaps B3 documentados). Objetivo: impedir reincidência em novos BCs.

## P1 (bloqueia próxima feature do mesmo domínio se não resolvido)
- [ ] **TD-01 — Checklist entidade×migration no harness**: antes de qualquer IT/Boot, validar que toda `@Column` das entities existe na migration (plan, created_by, granted_by, address_json/settings). Adicionar step no H1 ou job `architect` pré-dev. Aceite: `mvn verify -Pintegration` + Boot UP sem `SchemaManagementException`. (Origem: B1-B4 H3 B2/B4/B5)

## P2 (degrada segurança/manutenção)
- [ ] **TD-02 — JwtPort em identity-api**: desacoplar bootstrap de identity-impl (JwtAuthenticationFilter/RegistrationService importam JwtProvider impl). Extrair `JwtPort` (generate/validate) em api; impl binda runtime. Aceite: grep `identity.impl` em bootstrap = 0; suite verde.
- [ ] **TD-03 — Rate-limit distribuído**: `RegistrationRateLimiter`/LoginAttempt InMemory → Redis com TTL (stack já tem); documentar single-instance até migrar. Aceite: restart não zera limites em multi-instance.
- [ ] **TD-04 — inviteExpiresAt exposto**: remover do response ou trocar por boolean `expired`. Aceite: response sem timestamp exato + IT cobre.
- [ ] **TD-05 — Logout real**: `POST /internal/auth/logout` revoga JTI (blacklist) em vez de no-op client-side. Aceite: token revogado → 401 subsequente.

## P3 (cosmético/melhorias)
- [ ] **TD-06 — Invite 2N + filtro in-memory**: batch `findByCodeIn` + Specification/criteria com join user.name/email. Aceite: sem N+1 em login/invite, sem `toString().contains` em UUID.
- [ ] **TD-07 — JWT efêmero dev**: prod lança `IllegalStateException` sem chaves (dev mantém ephemeral + warn). Aceite: Boot prod sem env falha com mensagem clara.
- [ ] **TD-08 — Roadmap adiado**: captcha, refresh token, verificação e-mail, `GET memberships` no 300. Aceite: issues separadas, fora deste lote.

## Regra H2.3
Resolver 🔴 P1 (TD-01) antes da próxima feature do domínio (frontend T1 usa onboarding). P2/P3 em sprint de saneamento.
