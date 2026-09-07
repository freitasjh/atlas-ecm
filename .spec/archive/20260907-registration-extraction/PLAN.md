# PLAN — registration BC extraction (fase 1, sem mudança de comportamento)

## Decisões aprovadas
- **TokenIssuer A**: porta `TokenIssuer` em `identity-api`; `JwtProvider` (identity-impl) implementa; registration injeta só a porta. Zero import `identity.impl` no main de registration.
- **Web direto**: `registration/web` jar único (`br.com.fusionlf.ecm.registration.web.*`), sem `web/internal`.
- **Bootstrap final**: `AtlasEcmApplication` + `application.properties` + agregação. `config/JwtPrincipal` + `web/advice` ficam para fase 2 (NÃO mover).

## Módulos
- `registration/api`: `RegistrationService` (interface), `RegistrationResult`, `RegistrationDefaults` (timezone/locale, fonte única).
- `registration/impl`: `RegistrationServiceImpl` (rename, sem `REQUIRED` alterado), `RegistrationRateLimiter` (move).
- `registration/web`: 4 DTOs + `RegistrationAddressDTO` (cópia local, sem import `company.web.internal`), controller path inalterado `/internal/registrations`, mapper sem import `company.web.internal`.

## Contrato inalterado
201 + Location + JWT (RS256, iss/aud/exp, company_id) / 400 / 409 / 429 + Retry-After.

## Collateral (árvore vermelha pré-existente, extração security em voo)
- `HasPermission` movido p/ `security.api.permission` — 3 controllers + 1 teste apontavam p/ pacote antigo.
- `JwtAuthenticationFilter` importava `JwtProvider` impl + `JwtPrincipal` do bootstrap + pom com `spring-boot-security` inválido → porta `TokenIssuer.validate(): TokenClaims` + `AuthenticatedPrincipal` em security-api.
- BOM + poms: entradas registration-*, security-impl; bootstrap agrega registration-* + security-impl.
