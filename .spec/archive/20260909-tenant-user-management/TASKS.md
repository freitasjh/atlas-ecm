# TASKS — tenant-user-management (21 tasks / 48 microtasks)

```mermaid
graph TD
  S01-->S02-->S04-->BE01-->BE02-->BE03-->BE04-->BE05-->BE07-->BE08-->BE09-->BE10-->BE11-->FE01-->FE02-->FE03-->FE04-->VAL01-->VAL02
  S03-->BE05
  S04-->BE06
  BE06-->BE11
  BE04-->BE11
```

## Padrão por ticket
BDD 3 cenários (sucesso/falha/borda) + TDD test-first (`*Test` antes `*Impl`, `*IT` antes controller) + DoD (teste antes, pasta exata `api/impl/web/internal/dbupdate`, coverage 80 service/90 domain, sem TODO, `DatabaseCleaner.reset()`, sem hash/`inviteExpiresAt` em lista). Caminhos: `identity/{api,impl,dbupdate,web/internal}` + `frontend/src/modules/users/{model,service,store,pages,components}` + `frontend/src/i18n/messages/{pt-BR,en-US}.ts`.

| ID | Título | Tipo | Pri | Risco | Dep | Microtasks |
|----|--------|------|-----|-------|-----|------------|
| S-01 | Spike RF integral | Spike | P0 | Low | — | 2: levantar texto RF1-12 produto + adendo SPEC |
| S-02 | Spike catálogo roles anti-escalada | Spike | P0 | High | S-01 | 2: listar `role` TENANT×PLATFORM + regra atribuição |
| S-03 | Spike Retry-After 423/429 | Spike | P1 | Low | — | 2: formato header×corpo + countdown UX |
| S-04 | Spike NNN + SaveDTO real | Spike | P0 | Low | S-02 | 2: próximo livre + `CompanyUserSaveDTO{name,email,roleIds}` sem companyId |
| BE-01 | Migration mcp + SchemaAlignment verde | Data | P0 | Med | S-04 | 3: SQL + `SchemaAlignmentTest` + `mvn test -pl bootstrap` |
| BE-02 | Domínio flag + converter/mapper | Domain | P0 | Med | BE-01 | 3: teste converter `of()` + domínio + entity |
| BE-03 | JWT `mcp` (TokenClaims+Provider+login) | Infra | P0 | High | BE-02 | 3: unit claim true/false/admin + login relê flag |
| BE-04 | `MustChangePasswordInterceptor` + wiring | Infra | P0 | High | BE-03 | 3: unit allowlist×bloqueio×isenção + config |
| BE-05 | change-password (score≥3, re-emissão) | App | P0 | High | BE-04,S-03 | 3: unit happy/old-errada/fraca + service |
| BE-06 | `GET /internal/users/me` | Interface | P1 | Low | S-04 | 2: mapper projeção + controller |
| BE-07 | POST direto (400 companyId, 409, Atlas@123) | Interface | P0 | High | BE-05 | 3: unit 201/409/400 + controller |
| BE-08 | filter join + detalhe + PUT sem senha | Interface | P0 | Med | BE-07 | 3: JPQL fetch join + PUT + paginação cap |
| BE-09 | block/unblock/remove soft | App | P0 | Med | BE-08 | 3: unit transições + terminal REMOVED + mcp preservado |
| BE-10 | Unit suite 80/90 + fakes | Test | P0 | Med | BE-09 | 2: fakes `fake()/fakeDomain()` + coverage |
| BE-11 | IT por endpoint + isolation + allowlist | Test | P0 | High | BE-04,BE-06,BE-09 | 3: CRUD IT + cross-tenant 403 + mcp allowlist |
| FE-01 | `UserListView` + service + store | Frontend | P0 | Med | BE-11 | 2: service/store spec + view |
| FE-02 | `UserFormModal` zod + 409 inline | Frontend | P0 | Med | FE-01 | 2: modal spec + validação |
| FE-03 | `MustChangePasswordModal` global + 403 code | Frontend | P0 | High | FE-01 | 2: modal bloqueante + interceptor axios |
| FE-04 | i18n `users.*` + `auth.passwordChange.*` + a11y | Frontend | P1 | Low | FE-02,FE-03 | 2: locales pt-BR/en + aria/foco/1280-375-dark |
| VAL-01 | Suite backend verde | VAL | P0 | Med | FE-04 | 1: `mvn clean install -Dintegration.test.skip=false -Pintegration` 0 falhas |
| VAL-02 | Harness E2E 15 passos DevTools | VAL | P0 | Med | VAL-01 | 1: wipe+login admin→lista→criar→troca forçada→filter→editar→block→login 403→unblock→remove→F5 modal→logout, network/console 0 |

Gates: plan-gate 10/10, tasks-gate 12/12 (trace 1:1, P0-P2/Risk/Type, paths+naming, BDD3, TDD-first, <2h, sem ciclo/órfão, sem macro inventada, DoD, coverage, failure-mode).
