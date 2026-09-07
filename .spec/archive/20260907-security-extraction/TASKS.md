# TASKS — Extração BC `security` fase 2 (4 tasks / 11 microtasks, cada ≤2h)

> Convenção: move = `git mv` + ajuste só de `package` (+ rename D4 em T3.1). Nenhuma lógica alterada.
> Smoke Boot (T4.2): reutilizar lições fase 1 — porta livre via `SERVER_PORT=808x` se `:8080` ocupada, `install` antes do `run` (jars frescos do `~/.m2`), sem actuator no classpath (`/actuator/health` 500 = esperado), rate smoke com mesmo doc (409s consomem bucket; 6ª req → 429).

## T1 — Baseline e portões (pré-requisito)

- [x] **T1.1 — Baseline verde** (~30min). DoD: `mvn clean install -DskipTests=false` (ou `clean install -Dintegration.test.skip=false -Pintegration` se harness exigir) exit 0 na branch limpa. Gate: sem baseline verde, não iniciar T2 (falha pré-existente = bug P1, sanear antes).
- [x] **T1.2 — Confirmar acoplamento atual** (~30min). DoD: (a) `grep -rn "security-impl\|bootstrap.config\|bootstrap.web.advice" backend/*/web*/pom.xml backend --include=pom.xml` prova que nenhum `*-web` depende de `security-impl` nem bootstrap; (b) `grep -rn "JwtPrincipal" backend --include="*.java" --include="*.properties" --include="*.xml" --include="*.yml" | grep -v target` confirma zero uso fora do próprio arquivo; (c) registrar saída dos dois greps no corpo da task antes de T3.2. Gate: se (a) falhar, parar e replanejar (ciclo web→impl).

## T2 — Mover GlobalExceptionHandler + teste → security-impl

- [x] **T2.1 — Deps security-impl** (~30min). DoD: `security/impl/pom.xml` com `spring-boot-starter-validation` (compile) + `starter-test`, `webmvc-test`, `security-test` (test); `mvn validate -pl security/impl` ok. Gate: sem validation em compile o handler não compila (importa `jakarta.validation.*`).
- [x] **T2.2 — Mover handler (main)** (~30min). `git mv bootstrap/.../bootstrap/web/advice/GlobalExceptionHandler.java → security/impl/.../security/impl/web/advice/GlobalExceptionHandler.java`, ajustar `package` para `br.com.fusionlf.ecm.security.impl.web.advice`. Imports inalterados (`commons.api`, `identity.api`, `jakarta.*`, spring). DoD: `mvn compile -pl security/impl -am` exit 0. Gate: compilar antes de deletar origem (T2.4).
- [x] **T2.3 — Mover teste do handler** (~45min). `git mv .../bootstrap/web/advice/GlobalExceptionHandlerTest.java → security/impl/.../security/impl/web/advice/GlobalExceptionHandlerTest.java`, ajustar `package`. DoD: `mvn test -pl security/impl -Dtest=GlobalExceptionHandlerTest` verde (casos 429+Retry-After, 423, 400 validação, 500 genérico). Gate: teste verde no módulo novo.
- [x] **T2.4 — Deletar origem + verificar** (~30min). `git rm` dos 2 arquivos bootstrap + `mvn test -pl bootstrap -am` (SchemaAlignmentTest e demais ainda verdes; falhas "classe não encontrada" = resíduo de import — corrigir). DoD: `ls backend/bootstrap/src/main/.../bootstrap/{config,web/advice}` vazios ou só com JwtPrincipal pendente de T3.2.

## T3 — Teste órfão + código morto

- [x] **T3.1 — Migrar teste do interceptor (move + rename)** (~45min). `git mv .../bootstrap/config/HasPermissionInterceptorTest.java → security/impl/.../security/impl/interceptor/PermissionInterceptorTest.java`; ajustar `package` + nome da classe; imports de `PermissionInterceptor`/`HasPermission` inalterados. DoD: `mvn test -pl security/impl -Dtest=PermissionInterceptorTest` verde (403 anônimo + body genérico sem vazar permissão + recurso aberto passa). Gate: teste executa no módulo dono (antes não rodava em contextociklo security).
- [x] **T3.2 — Deletar JwtPrincipal morto** (~30min). Pré-condição: evidência T1.2(b) anexada. `git rm backend/bootstrap/.../bootstrap/config/JwtPrincipal.java`. DoD: `grep -rn "bootstrap.config.JwtPrincipal\|bootstrap\.config" backend --include="*.java" | grep -v target` retorna vazio. Gate: qualquer acerto = abortar delete e reavaliar (migrar vira D2-revert).
- [x] **T3.3 — Compile full** (~20min). DoD: `mvn clean install -DskipTests` (ou com `-am` por módulo se rápido) exit 0 em todos os módulos. Gate: exit ≠ 0 bloqueia T4.

## T4 — Bootstrap thin + verificação final

- [x] **T4.1 — Limpar diretórios vazios** (~20min). Remover `bootstrap/.../bootstrap/{web/controller,web/dto,web/mapper,seed}` e `src/test/.../bootstrap/{web/controller,web/mapper}` **se e somente se** vazios (`ls -R` anexado). `AtlasEcmApplication.java` + `application.properties` intactos. DoD: `ls -R backend/bootstrap/src` mostra só app, advice removido, config removido, seed removido (ou justificativa se algo vivo aparecer). Gate: nunca deletar dir não-vazio sem revisão.
- [x] **T4.2 — Suite + smoke Boot (portão final)** (~1h). DoD: (a) suite completa projeto exit 0 (comando canônico `mvn clean install -Dintegration.test.skip=false -Pintegration` + `fullstack-code-reviewer` zero 🔴 por workflow); (b) smoke Boot com DB real: `201` + Location + JWT em `POST /internal/registrations`, `409` no reuso, `429` + `Retry-After: 60` na 6ª req, `401/403` em rota protegida sem token, login `200`; (c) processos `:808x` finalizados (`lsof` free). Gate: qualquer status divergente da tabela §3 do PLAN = regressão — voltar a T2/T3.

## Ordem e dependências

`T1 → T2.1 → T2.2 → T2.3 → T2.4 → T3.1 → T3.2 → T3.3 → T4.1 → T4.2` (T3.1 independente de T2.4 — pode paralelizar com T2.2/T2.3 se desejado).

## Resumo de arquivos

| Ação | Arquivos |
|---|---|
| Mover (main) | `bootstrap/.../bootstrap/web/advice/GlobalExceptionHandler.java` → `security/impl/.../security/impl/web/advice/GlobalExceptionHandler.java` |
| Mover (test) | `bootstrap/.../bootstrap/web/advice/GlobalExceptionHandlerTest.java` → `security/impl/.../security/impl/web/advice/GlobalExceptionHandlerTest.java` |
| Mover+rename (test) | `bootstrap/.../bootstrap/config/HasPermissionInterceptorTest.java` → `security/impl/.../security/impl/interceptor/PermissionInterceptorTest.java` |
| Deletar | `bootstrap/.../bootstrap/config/JwtPrincipal.java` (+ dirs vazios em T4.1) |
| Editar (pom) | `backend/security/impl/pom.xml` (+4 deps: validation compile; starter-test, webmvc-test, security-test test) |
| Intactos | `SecurityConfig`, `WebMvcConfig`, `JwtAuthenticationFilter`, `PermissionInterceptor`, `AtlasEcmApplication`, `application.properties`, `SchemaAlignmentTest`, stubs locais dos ITs |
