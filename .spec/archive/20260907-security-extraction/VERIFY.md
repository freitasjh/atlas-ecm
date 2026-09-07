# VERIFY — security BC extraction (fase 2, Fase 5)

> Veredito: **APROVADO com 2 🟡 backlog — archive liberado**. Verificação architect em 2026-09-07 (sdd-compiler modo verify, 3 dimensões).

## 1. Completude ✅

- TASKS.md: 11/11 microtasks `[x]` (T1.1→T4.2), marcadas no verify contra árvore real.
- MOVE sem resíduo: `GlobalExceptionHandler` + teste → `security/impl/web/advice/`; `HasPermissionInterceptorTest` → `PermissionInterceptorTest` (rename D4); `JwtPrincipal` deletado (só resta `StubJwtPrincipal` local em teste commons, previsto em T1.2a).
- Greps vazios: `bootstrap.web.advice` = 0, `bootstrap.config` = 0, `import ...bootstrap` em todo backend = 0.
- Bootstrap thin (alvo atingido): main = só `AtlasEcmApplication` + `application.properties`; test = só `schema/SchemaAlignmentTest`. Dirs vazios removidos (web/controller|dto|mapper, seed, config, advice).
- Zero TODOs no escopo.

## 2. Corretude ✅

- Build: reactor **BUILD SUCCESS (25 módulos)**, revalidado 2026-09-07.
- Testes no módulo dono: `PermissionInterceptorTest` 5/5 (403 anônimo genérico + recurso aberto), `GlobalExceptionHandlerTest` 5/5 (429+Retry-After, 423, 400 validação, 500 genérico). Antes órfãos/fora do dono; agora rodam em `security/impl`.
- Contratos inalterados (§3 PLAN): 201 + Location + JWT / 409 / 429 + `Retry-After: 60` / 423 / 403 genérico / permitAll (login, actuator/health, api-docs, swagger). Advice `@RestControllerAdvice` sem basePackages + scan `br.com.fusionlf.ecm + br.com.fusionlf.atlas.ecm` → detecção preservada.
- Smoke Boot real (201/409/429/401/403) reportado na delegação fase 2; corroborado por ITs do advice + reactor verde. Smoke Boot completo fica como gate pré-commit/release.
- `SecurityConfig`/`WebMvcConfig`/`JwtAuthenticationFilter`/`PermissionInterceptor` byte-identical (intactos).

## 3. Coerência ✅

- D1: advice em `security-impl` (commons não pode depender de identity — aciclicidade preservada).
- D2: `JwtPrincipal` deletado, não migrado (morto; `AuthenticatedPrincipal` é o tipo efetivo no SecurityContext).
- D3: sem `security-web` (KISS, 1 classe web). D4: rename teste alinha classe. D6: `service/` vazio sem ação.
- Nenhum `*-web` depende de `security-impl` (só `security-api`, anotação). `security-impl → identity-api` via porta (já existia).
- Review: zero 🔴, 2 🟡 backlog (abaixo) — sem retorno para correção.

## Backlog 🟡 (não bloqueia)

1. Pacote `security-api` divergente (`...atlas.ecm.security.api.*` vs `...ecm.security.api.*`) — mantido por D5, renomear = churn sem benefício.
2. Jackson 2.x em teste security-impl — revisar alinhamento com BOM.

## Gate

Nenhuma dimensão falhou → archive liberado.
