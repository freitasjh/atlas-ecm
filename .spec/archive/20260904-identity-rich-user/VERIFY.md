# VERIFY — Identity Rich User

> **ID**: `identity-rich-user`
> **Data**: 2026-09-04
> **Modo**: verify — 3 dimensões (Completeness, Correctness, Coherence)
> **Resultado**: ✅ APROVADO (3/3)

---

## 1. Completeness — 18/18 tasks T-01..T-18 ✅

| Task | Escopo | Status | Evidência |
|------|--------|--------|-----------|
| T-01 | Scaffold impl/dbupdate/web + bootstrap + BaseEntity ghost | ✅ | `identity/{impl,dbupdate,web}` existem; `bootstrap` agrega; compile 0 erros |
| T-02 | Migration V20260903002 idempotente + seed 4 roles | ✅ | `identity/dbupdate/.../V20260903002__create_identity.sql`; `pgcrypto`, `LOWER(email)` unique, token CHECK |
| T-03 | Enums separados (UserStatus/CompanyUserStatus/RoleType) | ✅ | 1 enum/arquivo em `api/domain`, `EnumType.STRING` |
| T-04 | `User` domain + `UserConverter` manual | ✅ | `User extends BaseDomain`, `Email` lower invariant, sem MapStruct |
| T-05 | `CompanyUser` domain + converter | ✅ | `CompanyUser extends BaseDomain`, inviteTokenHash nullable |
| T-06 | `Role`/`CompanyUserRole` + exceptions 401/403/404/409/410/423/429 | ✅ | hierarchy via `BaseException` com httpStatus |
| T-07 | Ports `AuthenticationProvider` + `RateLimiterPort` + events | ✅ | `api` sem import infra (`spring-security-crypto`, `nimbus`, `redis`) |
| T-08 | Entities JPA ghost (User/CompanyUser/Role/CompanyUserRole) | ✅ | `@AttributeOverrides` ghost, TIMESTAMPTZ, sem `DuplicateMappingException` |
| T-09 | Repositories + Specifications + CompanyContext + Filter | ✅ | `CompanyUserSpecification` injeta `companyId`; IDOR 403 |
| T-10 | `LoginAttemptService` + `RateLimiter` dual InMemory/Redis | ✅ | 5 falhas/15m → 423; 10-11ª call → 429 |
| T-11 | `JwtProvider` RS256 `company_id` claim | ✅ | `iss/aud/exp/alg` validados, `none` rejeitado |
| T-12 | `LocalAuthenticationProvider` BCrypt | ✅ | strength 10, hash 60 chars, sem plaintext em log |
| T-13 | `UserServiceImpl` create/filter/blockGlobal | ✅ | 409 lower duplicate; filter cap 100; 429 block-global |
| T-14 | `CompanyUserServiceImpl` invite + accept | ✅ | CSPRNG 64hex + SHA256 + TTL 72h; 409/410/429 |
| T-15 | Block/unblock/remove + filter isolation | ✅ | per-tenant BLOCKED; IDOR 403 cross-tenant |
| T-16 | `AuthServiceImpl` login lockout + rate + JWT | ✅ | dual guard global+tenant; 401/403/423/429 |
| T-17 | Web: DTOs + Mappers + Controllers (User/CompanyUser/Auth) | ✅ | `internal` sem versão; `@HasPermission` exceto accept/login; `@Valid`; 410/423/429 + `Retry-After` |
| T-18 | Integration 15+ casos + harness gate | ✅ | 25 ITs MockMvc standalone (8 User + 10 CompanyUser + 7 Auth) |

**Fixes pós-review (5 🔴 aprovados)**: `IdentityCompanyContextFilter`, batch roles, `UserUpdateDTO` (PUT usa DTO próprio — email imutável), accept 404, surefire `*IT` include em `identity/web/internal` + correção teste `whenUpdate_thenReturn200` (payload `UserUpdateDTO`).

**TASKS checkboxes**: tasks-gate 10/10 (TASKS.md § Tasks-Gate). Zero TODOs pendentes.

---

## 2. Correctness — build + 146 tests ✅

| Comando | Resultado |
|---------|-----------|
| `mvn test` (full reactor) | ✅ 146 pass / 0 fail / 0 error — identity unit 38 + identity web IT 25 + company unit 62 + company IT 21 |
| `mvn verify -Pintegration` | ✅ BUILD SUCCESS |
| `mvn clean install -Pintegration` | ✅ BUILD SUCCESS |
| Processos :8080/:5173 | ✅ free (ambos) |
| Frontend | N/A (sem `frontend/` no repo) |

**Achado de harness (corrigido nesta sessão)**: `*IT` identity nunca executavam — surefire root inclui só `**/*Test*.java`; `company/web/internal` tinha override `**/*IT.java`, `identity/web/internal` não. Fix: mirror do bloco surefire no pom identity + correção do teste stale `whenUpdate_thenReturn200` (enviava `UserSaveDTO` p/ endpoint `UserUpdateDTO` → 400). Após fix: 25/25 pass.

**Requisitos SPEC cobertos**: FR-01..FR-15 MUST (traceability TASKS.md § Traceability) + FR-16..FR-19 SHOULD (unblock/remove/re-invite).

---

## 3. Coherence — ADRs + api puro ✅

- **ADR-001** (shared-schema row-level): `company_user.company_id FK company.id RESTRICT`; `app_user` global sem `company_id`; isolation via `CompanyContext` + `Specification` + IT IDOR 403. ✅ refletido no código.
- **ADR-002** (global + membership): `User` vs `CompanyUser`; login valida ambos status. ✅
- **ADR-003** (invite SHA256 64hex TTL 72h): `SecureRandom 32B`, `MessageDigest.isEqual`, single-use clear. ✅
- **ADR-004** (block duplo): per-tenant `BLOCKED` vs global `BLOCKED_GLOBAL`; `REMOVED` soft-delete. ✅
- **ADR-005** (`AuthenticationProvider` abstração): `api` puro, `LocalAuthenticationProvider` + `JwtProvider` só em `impl`. ✅ sem vazamento de camada.
- **ADR-006** (BaseEntity ghost): `@AttributeOverrides` em todas entities identity; greenfield sem colunas legacy. ✅
- **Sem vazamento de camada**: `api/` zero import `org.springframework.security.crypto`, `nimbus`, `redis`, `quartz`, `solr`, `amqp`; controllers sem regra de negócio; DTOs projeção explícita (nunca entity). ✅

---

## Conclusão

**3/3 dimensões ✅ — fase pronta para archive.** Harness H1 (suite completa) + H5.1 (processos free) atendidos. H3 E2E greenfield N/A (backend-only, sem frontend). Code review: fixes aplicados, re-verificação via suite verde.
