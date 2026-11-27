# Change Proposal: C-07 — Pacote on-premise single-tenant (API-only)

> **ID**: `c-07-onpremise-package`
> **Status**: `Approved` (rota **Opção A** confirmada pelo usuário)
> **Author**: Orchestrator + `sdd-compiler`
> **Date**: 2026-11-24
> **Source**: Opção A (usuário) + `.spec/prd/atlas-ecm-beta/PRD.md:407` + `.doc/roadmap-produto.md:405` + `.spec/prd/atlas-ecm-beta/REBASELINE-2026-11-18.md:15,56` + inspeção de `docker/`, `backend/bootstrap/src/main/resources/application.properties` e controllers de registro/login.

---

## 1. Problem Statement

- **Contexto**: a Onda 1 termina com um backend API funcional, mas o repositório não contém imagem de aplicação nem compose de instalação. Hoje `docker/` possui **apenas** `docker-compose-postgresql.yml`, usado para desenvolvimento; não existe `Dockerfile` de app nem `docker-compose.onprem.yml`.
- **Impacto atual**: não há forma reproduzível de entregar o Atlas ECM numa VM on-premise sem internet. O critério de pronto C-07 exige subida do zero em perfil single-tenant, admin inicial, criação de pasta, upload e instalação em ≤30 min — nenhum desses pontos é verificável hoje. O piloto on-premise fica bloqueado e o risco registrado no roadmap (`R8 — reempacotar on-premise a cada onda`) não tem mecanismo de verificação.
- **Evidência**:
  - `find docker -maxdepth 1 -type f` → somente `docker/docker-compose-postgresql.yml`.
  - `find . -iname 'Dockerfile*'` → nenhum arquivo.
  - `application.properties` já lê `SPRING_DATASOURCE_*`, `JWT_PRIVATE_KEY`/`JWT_PUBLIC_KEY`, `ATLAS_STORAGE_PATH` e expõe `/actuator/health` — a aplicação está preparada para configuração externa, mas não está empacotada.
  - `SecurityConfig` já libera `POST /internal/registrations`, `POST /internal/auth/login` e `GET /actuator/health/**`.
  - O JAR de `bootstrap` gerado hoje é **thin** (`unzip -p ... META-INF/MANIFEST.MF` sem `Main-Class`/`Start-Class`; `rg spring-boot-maven-plugin backend --glob pom.xml` → zero hits). Qualquer desenho de runtime precisa tratar isso explicitamente.

## 2. Proposed Solution

**Resumo**: entregar um pacote **API-only** de instalação on-premise single-tenant, verificável por um smoke test real e por um runbook executado literalmente na bancada.

**Abordagem**:
- `docker/Dockerfile` multi-stage: builder `maven:3.9-eclipse-temurin-21`, runtime `eclipse-temurin:21-jre`, usuário não-root, porta 8080, volume de storage e JAR do bootstrap **com classpath explícito de dependências** (o JAR é thin; não há plugin de repackage no repositório).
- `docker/docker-compose.onprem.yml`: app + `postgres:16`, healthchecks, volumes nomeados, `depends_on` condicionado à saúde do banco, segredos somente por variáveis de ambiente obrigatórias (`${VAR:?...}`), projeto isolado por nome e porta configurável.
- `OnPremSmokeIT`: sobe o compose do zero com projeto isolado, espera health, aplica as **39** migrations via Flyway, registra tenant+admin por `/internal/registrations`, faz login real em `/internal/auth/login`, cria pasta e sobe documento; cleanup obrigatório com `down -v` em `finally`/`@AfterEach`.
- `docs/onprem.md`: pré-requisitos, imagens pré-carregadas para air-gap, variáveis, comandos `up`/`down`, verificação guiada e limite ≤30 min.
- **Alternativas descartadas**: frontend embutido/Nginx, OnlyOffice, license server, quota, RBAC novo e alterações de domínio/controller/migration — todos fora da Opção A. Também descartado: adicionar `spring-boot-maven-plugin` ao POM para gerar fat JAR (mudaria build de produção, fora do escopo).

## 3. Scope

### In Scope
- [ ] `docker/Dockerfile` multi-stage (API-only, não-root, classpath explícito, storage volume).
- [ ] `docker/docker-compose.onprem.yml` (app + PostgreSQL, healthchecks, secrets por env, volumes, projeto isolado).
- [ ] `OnPremSmokeIT` com registro, login, criação de pasta e upload reais; cleanup `down -v`.
- [ ] Teste de contrato estático dos arquivos de pacote (TDD-first, sem Spring/Docker).
- [ ] `docs/onprem.md` com runbook literal e instruções air-gap.
- [ ] Rastreabilidade 1:1 dos critérios de pronto C-07 e do comando canônico `mvn clean install` com o IT incluído.

### Out of Scope
- Frontend embutido, Nginx, SPA build no runtime, OnlyOffice, license server, quota/planos, RBAC novo, schema-per-tenant.
- Mudanças em domínio, controller, service, repository, DTO, migration, `application.properties`, POMs, `harness.config.json`, CI, `.github/`, C-05b/C-06/archive.
- `@Disabled`, `-DskipITs`, `-DskipTests` no gate canônico. O builder da imagem usa `-DskipTests` **apenas para empacotamento**; isso não é o gate.
- Execução de build/testes nesta fase de planejamento (sem código de produção alterado).

## 4. Architecture Impact

| Aspecto | Impacto | ADR Necessário? |
|---------|---------|-----------------|
| Backend (módulos afetados) | Nenhum módulo Java de produção é alterado. `bootstrap` é apenas o artefato executado; os testes ficam em `bootstrap/src/test`. | Sim (ADR-002) |
| Frontend (componentes/stores) | Nenhum. Pacote é API-only; sem assets, SPA ou proxy reverso. | Sim (ADR-001) |
| Banco de dados (migrations) | Nenhuma migration nova. Flyway deve aplicar as **39** migrations existentes num banco vazio. | Sim (ADR-003/ADR-006) |
| Multi-tenancy | Perfil **single-tenant** = N=1 do mesmo código. Isolamento por `company_id` e raiz semeada no registro permanecem intactos; sem schema-per-tenant nesta capacidade. | Sim (ADR-003) |
| Segurança / RBAC | Nenhuma permissão nova. Registro/login públicos existentes; `@HasPermission` e JWT RS256 inalterados. Segredos por env, nunca literais no compose/Dockerfile. | Sim (ADR-003) |
| Eventos (Kafka/async) | Nenhum evento novo. Eventos de domínio existentes não são publicados/consumidos pelo pacote. | Sim (ADR-006 — N/A justificado) |

## 5. Delta Preview

| Documento Alvo | Tipo de Mudança | Seção Afetada |
|----------------|-----------------|---------------|
| `docs/onprem.md` | ADDED | Novo runbook de instalação API-only (pré-requisitos, air-gap, env, up/down, verificação ≤30 min). |
| `AGENTS.md` | MODIFIED (somente no `archive`) | Seção "Commands"/"Testing": registrar o comando do pacote on-premise e que `OnPremSmokeIT` roda no `mvn clean install`. **Não alterar nesta fase.** |
| `.agents/rules/backend-integration-tests.md` | ADDED (somente no `archive`) | Convenção para ITs que orquestram `docker compose`: projeto isolado, `down -v`, segredos efêmeros. **Não alterar nesta fase.** |

## 6. Risk Assessment

| Risco | Probabilidade | Impacto | Mitigação |
|-------|---------------|---------|-----------|
| `java -jar` falhar por JAR thin | Alta se não tratado | Alto | ADR-002: `dependency:copy-dependencies` no builder + `java -cp ... br.com.fusionlf.ecm.AtlasEcmApplication` no runtime; teste de contrato afirma classpath. |
| Healthcheck do app depender de ferramenta ausente na imagem | Média | Médio | Usar `curl`/`wget` do `eclipse-temurin:21-jre` com fallback documentado; IT falha antes do smoke se health não ficar UP; reconstruir a imagem não esconde a falha. |
| Colisão de porta/volume entre execuções | Média | Médio | Projeto com nome único e porta efêmera no IT; compose parametriza `ATLAS_HTTP_PORT`. |
| Segredo vazar para imagem/logs | Baixa | Alto | `${VAR:?...}` no compose, nenhum default de senha, secrets gerados no IT e não ecoados; teste de contrato varre literais. |
| Imagem não disponível em air-gap | Média | Alto | `docs/onprem.md` exige `docker save`/`load` das três imagens (builder, JRE, postgres) antes da instalação. |
| Docker indisponível no ambiente de planejamento | Alta | Médio | Nenhum build executado nesta fase; TASKS registra pré-condição Docker para execução e gate final. |

## 7. Success Criteria

- [ ] **Funcional**: a partir de um banco vazio, o compose sobe app+PostgreSQL em perfil single-tenant; `OnPremSmokeIT` registra empresa+admin, faz login real, cria pasta e envia documento, terminando verde.
- [ ] **Funcional**: um humano seguindo `docs/onprem.md` literalmente conclui instalação e verificação em ≤30 min na bancada (registro HITL).
- [ ] **Técnico**: `mvn clean install` (canônico, JDK 21 + Docker) termina verde **com** `OnPremSmokeIT` incluído, sem `@Disabled` e sem skip de ITs.
- [ ] **Técnico**: Flyway aplica exatamente as 39 migrations até `v20261123001` no banco do compose.
- [ ] **Segurança**: nenhuma credencial hardcoded no Dockerfile/compose/docs; senha do banco e chaves JWT vêm de env obrigatórios.
- [ ] **Escopo**: zero alterações em produção Java, migrations, frontend, C-05b/C-06/archive, harness/CI neste ciclo; nenhuma nova permissão, evento ou migration.
- [ ] **Higiene**: IT usa projeto isolado e cleanup `down -v` mesmo em falha; nenhum volume/contêiner residual.
- [ ] **Offline**: documentação declara explicitamente que instalação air-gap exige imagens pré-carregadas e lista quais.

**Correspondência dos critérios de pronto com os RFs da SPEC** (rastreio completo em SPEC §9.1, PLAN §10.1 e TASKS §5.2):

| Critério de pronto C-07 | RF na SPEC |
|---|---|
| Dockerfile + compose (app + PostgreSQL) sobem do zero em single-tenant | RF-C07-01, RF-C07-02 |
| `OnPremSmokeIT`: Flyway, admin autentica, cria pasta, sobe documento | RF-C07-03, RF-C07-04, RF-C07-05, RF-C07-06 |
| Documentação executada literalmente por humano na bancada | RF-C07-07 |
| `mvn clean install` verde (critério comum) | RF-C07-08 |

## 8. Completion Metadata

- **Archived on**: —
- **Duration**: —
- **Archive path**: —
- **Files changed**: —
