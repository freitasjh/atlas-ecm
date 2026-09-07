# VERIFY — registration BC extraction (fase 1, Fase 5)

> Veredito: **APROVADO — archive liberado**. Verificação architect em 2026-09-07 (sdd-compiler modo verify, 3 dimensões).

## 1. Completude ✅

- TASKS.md: 7/7 checkboxes `[x]` (T1 poms → T7 smoke).
- Zero TODOs no escopo (`grep TODO` nos 3 módulos: só dívidas pré-existentes fora do escopo).
- MOVE sem resíduo: 12 arquivos origem deletados; `grep RegistrationService backend/bootstrap/src` = 0; bootstrap/main = só `AtlasEcmApplication` + `application.properties`.
- Bootstrap thin (parcial, previsto): restavam `config/JwtPrincipal` + `web/advice` → escopo fase 2.

## 2. Corretude ✅

- Build: `mvn clean install -pl security/impl,registration/api,registration/impl,registration/web,bootstrap -am` → **BUILD SUCCESS (25 módulos)**, revalidado 2026-09-07.
- Testes: registration/impl 21/21, registration/web 17/17 (RegistrationControllerIT 11), bootstrap SchemaAlignmentTest 4/4. Zero failures/errors/skips.
- Contratos preservados: `POST /internal/registrations` path inalterado; 201 + Location + JWT RS256 (iss/aud/exp, company_id) / 400 / 409 / 429 + `Retry-After: 60`.
- Smoke Boot :8081 registrado (brain `sessoes/atlas-ecm/2026-09-06-registration-extraction-done`): 201 + claims JWT, 409 reuso, 429 + Retry-After.

## 3. Coerência ✅

- ADR TokenIssuer A: porta `TokenIssuer` + `TokenClaims`/`validate()` em identity-api; `JwtProvider` adapta; registration injeta só a porta. Zero `import identity.impl` em registration/security (grep = 0).
- Web sem `company.web.internal`: `RegistrationAddressDTO` cópia local; mapper sem import cruzado.
- DDD: `api` puro (interface + result + defaults), runtime em `impl`, HTTP em `web`. Sem vazamento de camada.
- Review: APPROVED zero 🔴/🟡 (3 🟢 informativas).

## Gate

Nenhuma dimensão falhou → archive liberado, sem retorno para correção.
