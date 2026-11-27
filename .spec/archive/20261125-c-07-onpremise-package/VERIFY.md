# VERIFY — C-07: Pacote on-premise single-tenant (API-only)

- **Data**: 2026-11-25
- **Feature**: `c-07-onpremise-package`
- **Veredito**: **APROVADO COM RESSALVA HITL**
- **Observação de veredito**: não é um `3/3 APPROVED` irrestrito. A dimensão **Completeness** não é 100% porque o critério (i) — execução literal do runbook por operador humano com cronômetro — continua pendente. Não foi reivindicado.

## 1. Completeness

| Item | Resultado |
|---|---|
| Tasks TDD BE-01…BE-06 | **6/6 concluídas**; checkboxes aplicáveis fechados em `TASKS.md`; os dois itens HITL permanecem deliberadamente abertos |
| RF-C07-01…RF-C07-08 | **8/8** rastreados em SPEC → PLAN → TASKS → execução |
| RNF-C07-01…RNF-C07-05 | **5/5** rastreados; RNF-C07-03/04/05 fechados pelo gate canônico e pela varredura de escopo |
| Casos (a)…(j) | **10/10** rastreados; (a)–(h) automatizados em contrato/smoke, (i) HITL pendente, (j) gate canônico verde |
| Critérios de pronto do roadmap | 3/4 automatizados e verificados; critério (i) depende de bancada humana |
| Review por batch | BE-01 ✅, BE-02 ✅, BE-03 🟠 corrigido, BE-04 🟠 corrigido, BE-05 🔴 corrigido e smoke revalidado; **0 🔴 técnico remanescente** |

**Ressalva obrigatória**: `docs/onprem.md` existe, é copiável, declara air-gap, Docker 24+/Compose v2, `up -d --build --wait`, `down -v`, aviso de perda de dados, health, 39 migrations, registro/login/pasta/upload e limite ≤ 30 min. Porém não houve operador disponível para executá-lo literalmente com cronômetro e anotar versões/resultados. O green do `OnPremSmokeIT` prova o fluxo automatizado, **não** a bancada.

## 2. Correctness

- **Gate canônico**: `env JAVA_HOME=/home/joao/.sdkman/candidates/java/21.0.8-zulu ./mvnw -B clean install` em `backend/` ⇒ exit 0, `BUILD SUCCESS`, 49 módulos, 07:44 min, JDK 21 + Docker 29.8.1/PostgreSQL. Sem `-DskipTests`, `-DskipITs`, `-Pintegration` ou `@Disabled` no smoke.
- **Contagem verificada**: Surefire **1389** testes + Failsafe **912** completados = **2301**, `0 falhas / 0 erros / 0 skips`.
- **Smoke real**: `OnPremSmokeIT` **6/0/0/0**, `180,1 s`. Subida isolada por `docker compose`, health UP, Flyway com **39** migrations até `v20261123001`, registro com `COMPANY_ADMIN`/`companyId`, login JWT real, criação de pasta, upload multipart com `currentVersion=1`, 401 sem `Authorization` sem efeito colateral, dois tenants com sufixo UUID e `down -v` idempotente sem resíduo.
- **Imagem**: `docker/Dockerfile` multi-stage (`maven:3.9-eclipse-temurin-21 AS builder` → `eclipse-temurin:21-jre`), API-only, JAR thin executado por `java -cp "/app/app.jar:/app/deps/*" br.com.fusionlf.ecm.AtlasEcmApplication`, `-DskipTests` apenas no builder, `EXPOSE 8080`, usuário não-root e volume `/var/lib/atlas/storage`. `curl` confirmado na imagem runtime (review BE-02).
- **Compose**: exatamente `app` + `postgres`, healthchecks `pg_isready` e `/actuator/health`, `depends_on: service_healthy`, volumes nomeados `postgres-data`/`atlas-storage`, porta `${ATLAS_HTTP_PORT:-8080}:8080`, projeto/porta isolados pelo chamador e segredos obrigatórios via `${VAR:?...}` — nenhum literal, PEM ou `container_name` fixo.
- **ADR-007 runtime**: `backend/bootstrap/pom.xml` declara `spring-boot-starter-logging` e `spring-boot-starter-tomcat` em `runtime`. As duas causas do `unhealthy` foram provadas no gate real: sem logback a thread principal terminava sem log; sem Tomcat a porta 8080 não abria. Contrato estático **6/0/0/0** cobre ambos.
- **Runbook e segredos**: `docs/onprem.md` e `.dockerignore` não contêm credenciais reais; `.env` é apenas placeholder, `*.pem`/`*.key`/`.aws` ficam fora do contexto de build. A varredura de relatórios e mensagens de falha não encontrou vazamento de segredos; `assertNoSensitiveLeak` inspeciona o texto original sem tratar o JWT legítimo devolvido ao próprio teste como vazamento.
- **Correções de review validadas**: CRLF no corpo multipart do smoke; remoção do `loginToken` como `extra` proibido; guardas de logging/Tomcat no POM autorizado. Cada correção teve reexecução verde documentada em `TASKS.md`/`workflow-state.json`.

## 3. Coherence

- **ADRs refletidos**: ADR-001 (API-only), ADR-002 (JAR thin/classpath), ADR-003 (segredos por env `:?`), ADR-004 (projeto/porta isolados e `down -v`), ADR-005 (air-gap com imagens pré-carregadas), ADR-006 (sem domínio/migration/RBAC/evento novo) e ADR-007 (logging e Tomcat em runtime no `backend/bootstrap/pom.xml`).
- **Fora do escopo, sem alteração**: frontend, OnlyOffice, licença, quota, RBAC novo, migration, domínio/controller, CI, harness e capacidades arquivadas (C-05b/C-06). Nenhuma rota ou permissão nova.
- **POMs e generated files**: único POM de produção alterado é `backend/bootstrap/pom.xml`, autorizado por ADR-007/aprovação do owner em 2026-11-25. `backend/.flattened-pom.xml` e `backend/bootstrap/.flattened-pom.xml` foram restaurados ao conteúdo exato de `HEAD` (`git diff --quiet` ⇒ 0 em ambos).
- **Contrato e estado**: `c07_*` apontam para `.spec/archive/20261125-c-07-onpremise-package/`; `workflow-state.json` registra `Completed`, `previous_phase=Testing`, `next_phase=C-08 — Plataforma assíncrona confiável (outbox + relay) (03/12→15/12)`, `code_review_status=passed` e ressalva HITL explícita. Nenhum commit foi criado.

## Veredito final

**APROVADO COM RESSALVA HITL.** O pacote on-premise está técnica e automaticamente fechado; a entrega só é integralmente completa quando um operador executar `docs/onprem.md` na bancada, com cronômetro e registro de versões do Docker/Compose, em ≤ 30 min.
