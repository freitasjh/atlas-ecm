# TASKS — registration BC extraction (fase 1)

- [x] T1: poms `registration/` (pai + api/impl/web) + root +module + bootstrap +3 deps + BOM entries
- [x] T2: `registration/api` (`RegistrationService`, `RegistrationResult`, `RegistrationDefaults`) + porta `TokenIssuer` em identity-api (+ `TokenClaims`/`validate` p/ filtro) + ADR
- [x] T3: `RegistrationServiceImpl` (rename, injeta `TokenIssuer`) + `RegistrationRateLimiter` (move) + `JwtProvider implements TokenIssuer`
- [x] T4: 4 DTOs + `RegistrationAddressDTO` + controller (path inalterado) + mapper sem import `company.web.internal`
- [x] T5: 4 testes movidos; `RegistrationControllerIT` com advice stub local; surefire includes IT no web pom
- [x] T6: 12 arquivos origem deletados (8 main + 4 test); grep refs vazio; `mvn clean install` verde
- [x] T7: smoke Boot :8081 (201 + Location + JWT RS256 validado / 409 / 429 + Retry-After: 60); SchemaAlignmentTest 4/4; :8081 liberada

## ADR curta — TokenIssuer A
Alternativa B (registration depender de identity-impl) acoplaria BCs via impl e quebraria regra `api→api`. A escolhida: porta em identity-api, `JwtProvider` adapta, `validate()` retorna `TokenClaims` neutro (sem vazar auth0). `JwtAuthenticationFilter` (security-impl) consome a porta — remove acoplamento impl→impl pré-existente.
