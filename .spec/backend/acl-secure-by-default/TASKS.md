# Execution Backlog — ACL Secure-by-Default

## 1. Traceability Context

- **Feature**: `acl-secure-by-default`
- **Source SPEC**: `.spec/backend/acl-secure-by-default/SPEC.md`
- **Source PLAN**: `.spec/backend/acl-secure-by-default/PLAN.md`
- **Task template**: `.agents/skills/sdd-compiler/references/task-template.md`
- **Tasks gate**: `.agents/skills/sdd-compiler/asserts/tasks-gate.md`
- **Scope deste artefato**: documentação de execução; nenhuma implementação foi executada.
- **Execution inventory**: 10 fases de build/verification, `P0`–`P9`, com 30 batches; D0–D4 são 5 gates de production deployment separados e não entram nas 30 units.
- **P9 derivation**: sealing de release candidate e aprovação do bundle, derivado dos stop gates G9/G10 do PLAN; P9 não executa deploy. D0–D4 iniciam somente após P9 aprovado.
- **Status inicial**: todas as tasks e microtasks começam desmarcadas.

## 2. Regras Globais de Execução

1. **TDD-first obrigatório**: primeiro microtask executável de cada batch cria/adapta teste ou caracterização que falha; somente depois vem implementação.
2. **Atomicidade**: cada `MT-*` deve ser concluído em até 2 horas. Batch é unidade de revisão/stop gate; microtask é unidade atômica de execução.
3. **Sem encadeamento automático**: dependência no grafo representa prerequisite, não autorização. Cada batch exige delegação nova, revisão da última mudança e stop gate aprovado antes do próximo.
4. **Baseline antes de implementação**: nenhuma alteração em `src`, migration, teste, configuração ou frontend antes de B0.1. Falha de baseline bloqueia implementation e exige tech-debt em `.spec/tech-debts/{contexto}/TASKS.md`.
5. **Zero bypass**: `PLATFORM_*`, role, suporte, configuração, mock ou evento nunca dispensam L1, L2, company scope ou membership `ACTIVE` no request.
6. **Testes**: unitários usam JUnit 5, Mockito e AssertJ, sem Spring, H2, `Thread.sleep`, Lombok ou `@WebMvcTest`; IT usa PostgreSQL 16 Testcontainers, MockMvc e `DatabaseCleaner.reset()`.
7. **Segurança**: toda query/CRUD/evento/auditoria inclui `company_id`; inputs usam `@Valid`; SQL/JPQL parametrizado; nenhum PII, token, senha, path ou payload bruto em logs/auditoria.
8. **Flyway**: nenhuma migration aplicada é alterada. Nenhum arquivo de migration é criado antes do version check de B0.2. DOC-ROOT pertence exclusivamente a `document/dbupdate`.
9. **Harness**: H1, H3, H4 e H5 são gates obrigatórios. Chrome DevTools exige screenshots, Network, Console, Snapshot, responsividade e cleanup de `:8080`/`:5173`.
10. **Rollout**: fases P0–P9 não são deploys isolados. Produção recebe bundle completo via D0–D4. Flag não é rollback; remoção ocorre somente em release posterior com D4 verde.
11. **Documentação**: este arquivo não autoriza execução. Implementação continua condicionada a aprovação explícita e preflight de baseline.

## 3. Preflight Obrigatório — Nenhuma Implementação Antes Dele

- [ ] B0.1 executou baseline backend unit + integration com zero falhas e zero skips não autorizados.
- [ ] Frontend executou `npm run test:run` e `npm run build` com zero falhas/erros.
- [ ] Docker/PostgreSQL disponível e versão 16-alpine comprovada.
- [ ] `flyway_schema_history` e migrations do repositório foram inventariados.
- [ ] Snapshot e restore foram testados em banco isolado.
- [ ] Versões reais de ACL-PROC, ACL-AUDIT, DOC-ROOT e ACL-REV foram alocadas após comparação repo + ambientes.
- [ ] Topologia, owners, maintenance/drain, freeze e canal de incidente foram aprovados.
- [ ] Usuários sintéticos admin/member e cenário DRAFT foram criados sem dados sensíveis.
- [ ] Baseline falhou: tech debt criado, batches P1–P9 bloqueados e nenhum código alterado.

**Preflight stop gate**: `G0 — Baseline/IT migration`. Resultado GREEN obrigatório. Aprovação para próximo batch permanece desmarcada.

## 4. Normas Contratuais Fixas

### 4.1 Capabilities e HTTP ADR-018

Payload canônico por grant:

```json
{"permissions":["READ","WRITE","DELETE","MANAGE"]}
```

- `level` e booleanos `read`/`write` não são entradas aceitas; shapes alternativos são reconhecidos somente para 422 sem persistência.
- Capability superior isolada é inválida; qualquer capability persistida inclui READ e inferiores.
- `confirmPublicExposure` é condicional: ausente/null/falso com EVERYONE retorna 422 e nunca 400.
- Precedência: `400 -> 401 -> 404 -> 403 -> 422 -> 409 -> 503`.
- 406 nunca representa erro ACL.
- 404 equivale para inexistente, cross-tenant, sem contexto, sujeito inválido ou sem READ.
- 403 ocorre somente para L1 ou nível superior depois de READ confirmado.
- Fingerprint canônico usa company/resource/action/payload efetivo, capabilities ordenadas, subjects deduplicados/ordenados, UTF-8 estável e SHA-256; exclui PII/secrets.

### 4.2 Audit Action Matrix

| Operação | Operation action | Child event_action | Outcome e mutação |
|---|---|---|---|
| PUT replace-set | `GRANT_REPLACE` sempre | `GRANT_ADDED`, `GRANT_UPDATED`, `GRANT_REMOVED` | `SUCCESS` atômico ou `REJECTED` com zero grant |
| PUT com EVERYONE | `GRANT_REPLACE` | `EVERYONE_EXPOSE` ao adicionar/manter; `EVERYONE_REVOKE` ao remover | Confirmação inválida: `REJECTED`, levels null, zero grant |
| DELETE grant | `GRANT_DELETE` | `GRANT_REMOVED` para `COMPANY_USER`/`ORGANIZATION_GROUP`; `EVERYONE_REVOKE` para `EVERYONE` (ADR-019 §2) | `SUCCESS` ou `REJECTED` sem mutação |
| Inheritance | `GRANT_INHERITANCE` | `GRANT_UPDATED` para mudança efetiva — contrato de destino, fora de B6.1 (DEV-03) | `SUCCESS` ou `REJECTED` sem mutação |
| Membership/group revoke | `REVOCATION` | `GRANT_REMOVED` somente se remove/invalida grant | `GroupMemberRemoved` preserva grant direto e não gera remoção |
| Move | `MOVE_RESET` | `GRANT_REMOVED` por grant removido | `SUCCESS` ou `REJECTED` sem mutação |

Catálogos fechados:

- Operation: `GRANT_REPLACE`, `GRANT_INHERITANCE`, `GRANT_DELETE`, `REVOCATION`, `MOVE_RESET`.
- Child: `GRANT_ADDED`, `GRANT_UPDATED`, `GRANT_REMOVED`, `EVERYONE_EXPOSE`, `EVERYONE_REVOKE`, `UNKNOWN`.
- `UNKNOWN` é exclusivo de child subject irreconhecível; nunca operation action/outcome.
- O par (`subject_type`, `event_action`) é validado pelo CHECK `chk_acl_audit_event_subject_action` de `V20260924002`: `EVERYONE` só admite `EVERYONE_EXPOSE`/`EVERYONE_REVOKE`; `COMPANY_USER`/`ORGANIZATION_GROUP` só admitem `GRANT_ADDED`/`GRANT_UPDATED`/`GRANT_REMOVED` (ADR-019 §2). Nenhuma linha da matriz pode exigir combinação recusada pelo CHECK.
- `node_grant.granted_by` persiste `app_user.id`, resolvido de `actor_company_user_id` na mesma transação; o ator de negócio é `company_user` (ADR-019 §1).

### 4.3 Audit Outcome e Transação

- `SUCCESS`: operation + N events + grant mutation + `grantRevision` commitam na mesma transação.
- `REJECTED`: operation + events de rejeição em transação audit-only; zero grant e zero revision.
- `FAILED`: rollback de toda row local; zero operation/event/grant/revision; resposta 503 genérica; log secundário best-effort sem efeito autorizativo.
- Replay com mesma key/fingerprint retorna mesmo status/body code e não cria nova operation/event.
- Replay com fingerprint diferente retorna 409 `IDEMPOTENCY_KEY_REUSED` sem mutation/audit nova.
- 401/403/404 precedem idempotência, não reservam key e não auditam subjects.

### 4.4 Desvios aceitos (ADR-019)

Desvios assumidos conscientemente. São registro de governança, **não** entrega: nenhum desvio marca checkbox, microtask, fase ou gate como concluído, e nenhum é aceito como equivalência de requisito.

| ID | Desvio | Batch | Condição de saída |
|---|---|---|---|
| DEV-01 | Bridge do DTO interno legado (`AclPayloadContract.LEGACY_INTERNAL_DTO`) normaliza `level` em capabilities cumulativas antes de delegar ao serviço de aplicação | B6.1 | B6.2, quando `GrantSaveRequestDTO`/`GrantSaveItemDTO` usarem `permissions` canônico |
| DEV-02 | Guardrail de último `MANAGE` responde 409 `LAST_MANAGE_REQUIRED` dentro do lock, sem reservar `(company_id,idempotency_key)` e sem gravar operation/event | B6.1 | B6.2; auditoria de 409 de estado exige SDD próprio |
| DEV-03 | `setInheritance` fora do contrato de escrita, por `folders.inherit_permissions` ser agregado de `document` e `GRANT_INHERITANCE` não ter child subject normativo | B6.1 | Subject normativo para `GRANT_INHERITANCE` em SDD próprio |
| DEV-04 | Falha de infraestrutura causa rollback integral, 503 genérico, zero rows locais e log secundário `FAILED` best-effort | B6.1 | Permanente nesta entrega |
| DEV-05 | `AclGate` expõe exatamente `load`, `require`, `resolvePage`, `filter`, sem sinônimos | B5.1/B6.1 | Permanente; nova operação exige SPEC |

## 5. Sprint Summary

| Fase | Batch | Tipo | Prioridade | Risco | Owner agent | Estimativa | Microtasks | Estado |
|---|---|---|:---:|---|---|---:|---:|---|
| P0 | B0.1 | Test/Infra | P0 | High | qa-engineer | 6h | 5 | Unchecked |
| P0 | B0.2 | Data/Infra | P0 | High | developer-engineer | 8h | 5 | Unchecked |
| P0 | B0.3 | Release/Test | P0 | High | qa-engineer | 6h | 4 | Unchecked |
| P0 | B0.4 | Test | P0 | High | developer-engineer | 20h | 18 | Unchecked |
| P1 | B1.1 | Data/Domain | P0 | High | developer-engineer | 10h | 5 | Unchecked |
| P1 | B1.2 | Data/API | P0 | High | developer-engineer | 12h | 5 | Unchecked |
| P1 | B1.3 | Infra/Domain | P0 | High | developer-engineer | 10h | 5 | Unchecked |
| P2 | B2.1 | Data | P0 | High | developer-engineer | 8h | 5 | Unchecked |
| P2 | B2.2 | Data | P0 | High | developer-engineer | 10h | 5 | Unchecked |
| P2 | B2.3 | Test/Data | P0 | High | qa-engineer | 10h | 5 | Unchecked |
| P3 | B3.1 | Infra/Security | P0 | High | developer-engineer | 6h | 4 | Unchecked |
| P3 | B3.2 | Domain/API | P0 | High | developer-engineer | 8h | 4 | Unchecked |
| P3 | B3.3 | Test/Infra | P0 | High | security-engineer | 6h | 4 | Unchecked |
| P4 | B4.1 | Domain/Data | P0 | High | developer-engineer | 10h | 5 | Unchecked |
| P4 | B4.2 | Domain/Integration | P0 | High | developer-engineer | 12h | 5 | Unchecked |
| P5 | B5.1 | Refactor/Test | P0 | High | developer-engineer | 8h | 5 | Unchecked |
| P5 | B5.2 | Domain/API | P0 | High | developer-engineer | 10h | 5 | Unchecked |
| P5 | B5.3 | Domain/Performance | P0 | High | developer-engineer | 8h | 5 | Unchecked |
| P6 | B6.1 | Domain/API/Audit | P0 | High | developer-engineer | 12h | 5 | Unchecked |
| P6 | B6.2 | API/Web | P0 | High | developer-engineer | 10h | 5 | Unchecked |
| P6 | B6.3 | Event/Domain | P0 | High | developer-engineer | 12h | 5 | Unchecked |
| P7 | B7.1 | Domain/Performance | P0 | High | developer-engineer | 10h | 5 | Unchecked |
| P7 | B7.2 | Data/Domain | P0 | High | developer-engineer | 10h | 5 | Unchecked |
| P7 | B7.3 | Frontend/API | P1 | Medium | developer-engineer | 8h | 5 | Unchecked |
| P8 | B8.1 | Test/Security | P0 | High | security-engineer | 10h | 5 | Unchecked |
| P8 | B8.2 | Test/Performance | P0 | High | qa-engineer | 12h | 5 | Unchecked |
| P8 | B8.3 | Harness/UX | P0 | High | qa-engineer | 16h | 7 | Unchecked |
| P9 | B9.1 | Release/Data | P0 | High | developer-engineer | 6h | 4 | Unchecked |
| P9 | B9.2 | Review/Security | P0 | High | security-engineer | 8h | 5 | Unchecked |
| P9 | B9.3 | Release | P0 | High | qa-engineer | 6h | 4 | Unchecked |

**Totais build/verification**: 30 batches, 159 microtasks, 288 horas estimadas, 36 person-days. D0–D4 adicionam 20 passos operacionais de production deployment, executáveis somente após P9.

## 6. Dependency Graph

Arestas representam dependência, não autorização de execução.

```mermaid
graph TD
    "B0.1"["B0.1 Baseline"] --> "B0.2"["B0.2 Restore inventory version"]
    "B0.2" --> "B0.3"["B0.3 Topology freeze users"]
    "B0.3" --> "B0.4"["B0.4 Fourteen IT adaptation"]
    "B0.4" --> "B1.1"["B1.1 ACL-PROC provenance manifest"]
    "B1.1" --> "B1.2"["B1.2 ACL-AUDIT schema contract"]
    "B1.2" --> "B1.3"["B1.3 Audit adapter fingerprint"]
    "B1.3" --> "B2.1"["B2.1 DOC-ROOT"]
    "B1.3" --> "B2.2"["B2.2 ACL-REV"]
    "B2.1" --> "B2.3"["B2.3 Rollback state tests"]
    "B2.2" --> "B2.3"
    "B2.3" --> "B3.1"["B3.1 Fail-closed config"]
    "B3.1" --> "B3.2"["B3.2 Remove no-op guards"]
    "B3.2" --> "B3.3"["B3.3 Readiness flag lifecycle"]
    "B3.3" --> "B4.1"["B4.1 Atomic root seeder"]
    "B4.1" --> "B4.2"["B4.2 No implicit root repair"]
    "B4.2" --> "B5.1"["B5.1 Exact public surface"]
    "B5.1" --> "B5.2"["B5.2 AclGate load require"]
    "B5.2" --> "B5.3"["B5.3 Inclusive chain builder"]
    "B5.3" --> "B6.1"["B6.1 Permission application audit"]
    "B6.1" --> "B6.2"["B6.2 Thin controllers HTTP"]
    "B6.2" --> "B6.3"["B6.3 Membership group events"]
    "B6.3" --> "B7.1"["B7.1 Exact projection CTE"]
    "B7.1" --> "B7.2"["B7.2 Grant revision snapshot"]
    "B7.2" --> "B7.3"["B7.3 Frontend contract defense"]
    "B7.3" --> "B8.1"["B8.1 SEC matrix"]
    "B8.1" --> "B8.2"["B8.2 RNF performance migration"]
    "B8.2" --> "B8.3"["B8.3 H1 H3 H4 H5"]
    "B8.3" --> "B9.1"["B9.1 Bundle manifest"]
    "B9.1" --> "B9.2"["B9.2 Final review"]
    "B9.2" --> "B9.3"["B9.3 Production readiness"]
```

- **Critical path**: B0.1 -> B0.2 -> B0.3 -> B0.4 -> B1.1 -> B1.2 -> B1.3 -> B2.1/B2.2 -> B2.3 -> B3.1 -> B3.2 -> B3.3 -> B4.1 -> B4.2 -> B5.1 -> B5.2 -> B5.3 -> B6.1 -> B6.2 -> B6.3 -> B7.1 -> B7.2 -> B7.3 -> B8.1 -> B8.2 -> B8.3 -> B9.1 -> B9.2 -> B9.3 -> D0 -> D4.
- **Longest batch**: B0.4, 18 microtasks de adaptation nominal.
- **Parallel allowed only inside batch**: B2.1 e B2.2 podem ser preparedas em paralelo após B1.3, mas B2.3 exige ambas e nenhuma fase avança automaticamente.
- **Cycle check**: zero ciclos.
- **Orphan check**: todas as 30 tasks possuem inbound ou são B0.1; todas terminam em cadeia até B9.3.

## 7. Task Backlog

### P0 — Baseline, Preflight e ITs Nominais

#### B0.1 — Baseline completo antes de qualquer implementação

- **Mapped from PLAN**: P0 preflight; H2; mandatory H1.
- **Depends on**: nenhum.
- **Dependency Type**: entry.
- **Layer**: Test/Infra.
- **Task Type**: Test.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: qa-engineer.
- **Estimate**: 6h.
- **Physical paths/evidence**:
  - `backend/pom.xml`
  - `backend/bootstrap/pom.xml`
  - `frontend/package.json`
  - `.spec/backend/acl-secure-by-default/evidence/p0/baseline-backend.log`
  - `.spec/backend/acl-secure-by-default/evidence/p0/baseline-frontend.log`
- **Technical enforcement**: H2 exige zero falhas/erros/skips não autorizados antes de implementação; falha preexistente é bloqueio, não dívida tolerada.
- **Failure mode**: começar alteração com baseline vermelho mascara regressão e viola H1/H2.
- **BDD acceptance**:
  - **Success**: Given repositório sem mudança desta feature, When executa unit + IT + frontend gates, Then zero falhas e logs preservados.
  - **Failure**: Given qualquer teste falhando, When B0.1 termina, Then batch para e cria tech-debt; nenhum `src` é alterado.
  - **Edge**: Given skip não autorizado, When suíte termina, Then gate falha como zero-tolerância.
- **TDD microtasks**:
  - [ ] `MT-B0.1-01` `backend/`: executar `./mvnw test` e registrar contagem de unit tests.
  - [ ] `MT-B0.1-02` `backend/`: executar `./mvnw verify -pl bootstrap -Pintegration` e registrar ITs/skips.
  - [ ] `MT-B0.1-03` `backend/`: executar `./mvnw clean install -Dintegration.test.skip=false -Pintegration` e confirmar reactor completo.
  - [ ] `MT-B0.1-04` `frontend/`: executar `npm run test:run` e `npm run build`; registrar zero failures/errors.
  - [ ] `MT-B0.1-05`: validar ausência de `@Disabled`, `@Ignore`, `assumeTrue` e skips disfarçados nos gates executados.
- **Stop gate G0A**: baseline verde e evidência reproduzível.
- [ ] Aprovação explícita para B0.2 permanece separada.

#### B0.2 — Restore, inventário e version check Flyway

- **Mapped from PLAN**: P0 B0.2.
- **Depends on**: B0.1.
- **Dependency Type**: Hard.
- **Layer**: Data/Infra.
- **Task Type**: Infra.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: developer-engineer.
- **Estimate**: 8h.
- **Physical paths/evidence**:
  - `backend/bootstrap/src/main/resources/application.properties`
  - `backend/access-control/dbupdate/src/main/resources/db/migration/access-control/`
  - `backend/document/dbupdate/src/main/resources/db/migration/document/`
  - `docker/docker-compose-postgresql.yml`
  - `.spec/backend/acl-secure-by-default/evidence/p0/restore-report.md`
  - `.spec/backend/acl-secure-by-default/evidence/p0/flyway-version-inventory.md`
  - `.spec/backend/acl-secure-by-default/evidence/p0/acl-inventory-redacted.csv`
- **Technical enforcement**: snapshot antes de qualquer mudança; ordem real deve confirmar `ACL-PROC < ACL-AUDIT < DOC-ROOT < ACL-REV`; nenhum nome/versão placeholder é criado.
- **Failure mode**: restaurar snapshot não testado ou colidir versão interrompe rollout e pode ocultar perda de dados.
- **BDD acceptance**:
  - **Success**: Given banco isolado e Flyway history, When executa snapshot/restore e version inventory, Then dados/inventário são restauráveis e quatro versões reais ficam reservadas.
  - **Failure**: Given versão já usada em repo/ambiente, When B0.2 aloca versões, Then aborta e não cria migration.
  - **Edge**: Given origem de seed ambígua, When inventário é gerado, Then linha marcada `AMBIGUOUS` e rollout bloqueado.
- **TDD microtasks**:
  - [ ] `MT-B0.2-01` criar teste/characterization de restore em banco isolado e provar falha antes de qualquer DDL.
  - [ ] `MT-B0.2-02` produzir inventário redacted de roots, EVERYONE, MANAGE, grants, memberships, groups e usuários sintéticos.
  - [ ] `MT-B0.2-03` inspecionar migrations e `flyway_schema_history` no repo e cada ambiente.
  - [ ] `MT-B0.2-04` alocar versões físicas reais e registrar ordem sem criar arquivos SQL.
  - [ ] `MT-B0.2-05` executar restore, comparar contagens/checksums e arquivar relatório sem PII.
- **Stop gate G0B**: restore GREEN, ambiguidades zero e versions reais documentadas.
- [ ] Aprovação explícita para B0.3 permanece separada.

#### B0.3 — Topologia, freeze e usuários sintéticos

- **Mapped from PLAN**: P0 B0.3.
- **Depends on**: B0.2.
- **Dependency Type**: Hard.
- **Layer**: Release/Test.
- **Task Type**: Test.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: qa-engineer.
- **Estimate**: 6h.
- **Physical paths/evidence**:
  - `backend/bootstrap/src/main/resources/application.properties`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/AbstractIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/TestAuthHelper.java`
  - `.spec/backend/acl-secure-by-default/evidence/p0/topology-freeze.md`
  - `.spec/backend/acl-secure-by-default/evidence/p0/synthetic-users-redacted.md`
- **Technical enforcement**: topologia, maintenance/drain, owner de incidente e freeze de escrita ACL aprovados; synthetic admin/member possuem company context e membership `ACTIVE`.
- **Failure mode**: topologia ou usuário sintético incompleto mascara lockout/cross-tenant no harness.
- **BDD acceptance**:
  - **Success**: Given topologia aprovada, When smoke de autenticação sintética roda, Then admin e member obtêm tokens com company correto.
  - **Failure**: Given owner/canal/freeze ausente, When B0.3 revisa gate, Then fase bloqueia antes de IT adaptation.
  - **Edge**: Given usuário sem membership `ACTIVE`, When smoke tenta L2, Then acesso é negado e caso é registrado.
- **TDD microtasks**:
  - [ ] `MT-B0.3-01` criar checklist automatizável de topologia, owners, maintenance/drain, freeze e incidente.
  - [ ] `MT-B0.3-02` criar fixtures sintéticas admin/member ACTIVE e DRAFT sem PII real.
  - [ ] `MT-B0.3-03` provar token company correto e negação para membership inativa.
  - [ ] `MT-B0.3-04` registrar topologia/freeze/synthetic users e submeter a aprovação operacional.
- **Stop gate G0C**: topologia e usuários sintéticos aprovados.
- [ ] Aprovação explícita para B0.4 permanece separada.

#### B0.4 — Adaptar nominalmente 14 ITs antes de enforcement

- **Mapped from PLAN**: P0 B0.4; exatamente 14 paths, sem skip.
- **Depends on**: B0.3.
- **Dependency Type**: Hard.
- **Layer**: Test.
- **Task Type**: Test.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: Yes, somente após harness comum e com execução conjunta final.
- **Owner agent**: developer-engineer.
- **Estimate**: 20h.
- **Physical paths/evidence**: 14 paths nominais listados na tabela abaixo; evidências em `.spec/backend/acl-secure-by-default/evidence/p0/`.
- **Technical enforcement**: cada IT recebe company + membership `ACTIVE`, root fechada, MANAGE explícito e grant mínimo por operação; DRAFT recebe READ direto; nenhum EVERYONE implícito; nenhum `@Disabled`, `@Ignore`, `assumeTrue`, skip ou seed de produção.
- **Failure mode**: mocks ocultam L2 e dependência implícita de EVERYONE cria lockout ou falsa assurance.
- **BDD acceptance**:
  - **Success**: Given enforcement ainda não habilitado, When 14 ITs rodam com fixtures/ACLs reais, Then todos passam por filter chain e persistência reais.
  - **Failure**: Given READ ausente, cross-tenant ou membership inativa, When cenário negativo roda, Then resposta esperada é 404/negação e nenhum EVERYONE é criado.
  - **Edge**: Given retry de registration, When mesma idempotency key repete, Then root/MANAGE não duplicam e não há EVERYONE.
- **14 paths, dependência, fixture/grant e evidence**:

| # | Path físico real | Dependência | Fixture/grant B0.4 | Evidência de saída |
|---:|---|---|---|---|
| 1 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/document/FolderControllerIT.java` | `AbstractIT`, filter chain real | company + ACTIVE; root closed; admin MANAGE; READ/direct mínimo por cenário; sem EVERYONE | `evidence/p0/it-01-folder-controller.log` |
| 2 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/document/DocumentControllerIT.java` | `AbstractIT`, ACL real | root closed + admin MANAGE; READ/WRITE/DELETE explícitos; DRAFT READ direto | `evidence/p0/it-02-document-controller.log` |
| 3 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/document/DocumentVersionControllerIT.java` | `AbstractIT`, document ACL | root closed; admin MANAGE; DRAFT READ direto; WRITE para create/restore | `evidence/p0/it-03-document-version.log` |
| 4 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/organization/GroupSecurityIT.java` | filter chain + L1/RBAC | actors ACTIVE com L1 explícito; nenhum node grant/EVERYONE | `evidence/p0/it-04-group-security.log` |
| 5 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/organization/GroupControllerV1IT.java` | filter chain real | actor ACTIVE + `COMPANY_ADMIN`/L1; nenhum node grant | `evidence/p0/it-05-group-controller.log` |
| 6 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/organization/GroupMemberControllerV1IT.java` | filter chain real | actor/member ACTIVE + `GROUP_MANAGE_MEMBERS`; nenhum node grant | `evidence/p0/it-06-group-member.log` |
| 7 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/identity/AuthControllerIT.java` | login público/JWT real | user + membership ACTIVE + company válida; negativos BLOCKED/inexistente | `evidence/p0/it-07-auth.log` |
| 8 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/identity/UserControllerIT.java` | filtro real | principal ACTIVE + L1; nenhum node grant | `evidence/p0/it-08-user.log` |
| 9 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/identity/MeControllerIT.java` | company context | membership ACTIVE no 200; ausente/BLOCKED no negativo | `evidence/p0/it-09-me.log` |
| 10 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/identity/ChangePasswordControllerIT.java` | sessão autenticada | membership ACTIVE; nenhum node grant | `evidence/p0/it-10-password.log` |
| 11 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/identity/CompanyUserControllerIT.java` | filtro/company context | company e company-user ACTIVE + L1; invite válido; nenhum node grant | `evidence/p0/it-11-company-user.log` |
| 12 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/company/CompanyControllerIT.java` | company context + L1 | company ACTIVE + admin conforme endpoint; nenhum node grant | `evidence/p0/it-12-company.log` |
| 13 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/DocumentTypeControllerIT.java` | filtro real + L1 | membership ACTIVE + role L1; nenhum node grant | `evidence/p0/it-13-document-type.log` |
| 14 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/registration/RegistrationControllerIT.java` | onboarding transacional | company/admin/membership ACTIVE + root closed + MANAGE em uma transação + idempotency key | `evidence/p0/it-14-registration.log` |

- **TDD microtasks**:
  - [ ] `MT-B0.4-01` adaptar `FolderControllerIT.java`: characterization antes de enforcement, sem EVERYONE.
  - [ ] `MT-B0.4-02` adaptar `DocumentControllerIT.java`: grants por operação + DRAFT direto.
  - [ ] `MT-B0.4-03` adaptar `DocumentVersionControllerIT.java`: READ DRAFT + WRITE operação.
  - [ ] `MT-B0.4-04` adaptar `GroupSecurityIT.java`: L1 explícito, sem node grant.
  - [ ] `MT-B0.4-05` adaptar `GroupControllerV1IT.java`: ACTIVE + company scope.
  - [ ] `MT-B0.4-06` adaptar `GroupMemberControllerV1IT.java`: ACTIVE + role de gestão.
  - [ ] `MT-B0.4-07` adaptar `AuthControllerIT.java`: member status sem ACL implícita.
  - [ ] `MT-B0.4-08` adaptar `UserControllerIT.java`: L1 preservado.
  - [ ] `MT-B0.4-09` adaptar `MeControllerIT.java`: ACTIVE vs inactive.
  - [ ] `MT-B0.4-10` adaptar `ChangePasswordControllerIT.java`: sessão + ACTIVE.
  - [ ] `MT-B0.4-11` adaptar `CompanyUserControllerIT.java`: invite/list/block/IDOR.
  - [ ] `MT-B0.4-12` adaptar `CompanyControllerIT.java`: company scope + L1.
  - [ ] `MT-B0.4-13` adaptar `DocumentTypeControllerIT.java`: metadata L1, zero EVERYONE.
  - [ ] `MT-B0.4-14` adaptar `RegistrationControllerIT.java`: root+MANAGE+retry+rollback atômicos.
  - [ ] `MT-B0.4-15` rodar exatamente os 14 paths em um batch explícito com enforcement ainda não habilitado.
  - [ ] `MT-B0.4-16` provar zero skip, zero dependência EVERYONE e zero grant de produção.
  - [ ] `MT-B0.4-17` arquivar 14 evidences com contagem passed/failed/skipped.
  - [ ] `MT-B0.4-18` rodar code review e suíte baseline após adaptações; qualquer falha bloqueia P1.
- **Stop gate G0/G0D**: 14/14 verdes, sem skip, fixtures/grant explícitos, zero seed implícito.
- [ ] Aprovação explícita para P1 permanece separada.

### P1 — Provenance, Manifest e Auditoria ACL-Local

#### B1.1 — ACL-PROC: grant origin e manifest lifecycle

- **Mapped from PLAN**: P1 provenance + manifest.
- **Depends on**: B0.4.
- **Dependency Type**: Hard.
- **Layer**: Data/Domain.
- **Task Type**: Data.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: developer-engineer.
- **Estimate**: 10h.
- **Physical paths**:
  - `backend/access-control/dbupdate/src/main/resources/db/migration/access-control/` — ACL-PROC com nome físico real definido por B0.2.
  - `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/domain/NodeGrantSeedManifest.java`
  - `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/domain/NodeGrantSeedManifestState.java`
  - `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/domain/GrantOrigin.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/entity/NodeGrantSeedManifestEntity.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/repository/NodeGrantSeedManifestRepository.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/entity/NodeGrantEntity.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/schema/SchemaAlignmentTest.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/NodeGrantSeedManifestIT.java`
- **Technical enforcement**: manifest `grant_id` é referência lógica sem FK para `node_grant`; estados `CAPTURED`, `REVOKED`, `RESTORED`, `COMPENSATED`, `CONFLICT`, `AMBIGUOUS`, `RETENTION`; toda query inclui company.
- **Failure mode**: apagar seed sem prova ou adicionar FK cross-lifecycle impede compensação.
- **BDD acceptance**:
  - **Success**: Given seed legado comprovado, When ACL-PROC roda, Then provenance+manifest são persistidos e replay é no-op.
  - **Failure**: Given origem ambígua, When captura é tentada, Then estado `AMBIGUOUS`, rollback e rollout bloqueado.
  - **Edge**: Given grant MANUAL, When ACL-REV futuro roda, Then manifest não o captura para remoção.
- **TDD microtasks**:
  - [ ] `MT-B1.1-01` criar testes unitários dos sete estados e transições permitidas.
  - [ ] `MT-B1.1-02` criar `NodeGrantSeedManifestIT` para company filter, sem FK e replay/no-op.
  - [ ] `MT-B1.1-03` escrever teste `SchemaAlignmentTest` que falha para novas colunas/tabelas.
  - [ ] `MT-B1.1-04` implementar ACL-PROC, enums, entity, repository e mapping de `grant_origin`.
  - [ ] `MT-B1.1-05` executar Flyway validate, SchemaAlignmentTest, manifest IT e smoke empty/seed/manual.
- **Stop gate G1A**: provenance/manifest sem drift e replay determinístico.
- [ ] Aprovação explícita para B1.2 permanece separada.

#### B1.2 — ACL-AUDIT: schema, contratos e FK composta

- **Mapped from PLAN**: P1 ACL-AUDIT; SPEC §6.3/§7.2.
- **Depends on**: B1.1.
- **Dependency Type**: Hard.
- **Layer**: Data/API.
- **Task Type**: Data.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: developer-engineer.
- **Estimate**: 12h.
- **Physical paths**:
  - `backend/access-control/dbupdate/src/main/resources/db/migration/access-control/` — filename deve usar versão real alocada em B0.2 e suffix `__create_acl_audit.sql`; antes de B0.2, arquivo não existe.
  - `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/service/AclAuditService.java`
  - `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/domain/audit/AclAuditOperation.java`
  - `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/domain/audit/AclAuditEvent.java`
  - `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/domain/audit/AclOperationAction.java`
  - `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/domain/audit/AclEventAction.java`
  - `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/domain/audit/AclAuditOutcome.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclAuditSchemaIT.java`
- **Technical enforcement**: `acl_audit_operation` e `acl_audit_event`; `UNIQUE (operation_id, company_id)`; event FK `(operation_id, company_id)`; `UNIQUE (company_id, idempotency_key)`; checks separados; índices SPEC; retenção 7 anos sem purge; nenhuma API pública nova.
- **Failure mode**: child cross-tenant ou audit parcial cria histórico inconsistente.
- **BDD acceptance**:
  - **Success**: Given schema válida, When operation+child são inseridos, Then FK composta e checks aceitam contrato canônico.
  - **Failure**: Given child de outra company, When insert tenta, Then FK rejeita e não cria row.
  - **Edge**: Given subject irreconhecível em rejection, When child `UNKNOWN` é criado, Then operation action/outcome permanecem válidos e `UNKNOWN` fica só no child.
- **TDD microtasks**:
  - [ ] `MT-B1.2-01` criar unit tests dos catálogos action/event_action/outcome e defaults de levels/subject.
  - [ ] `MT-B1.2-02` criar `AclAuditSchemaIT` para PKs, uniques, checks e índices.
  - [ ] `MT-B1.2-03` criar teste de FK composta cross-tenant e teste de `retention_until` sete anos.
  - [ ] `MT-B1.2-04` implementar contratos/value objects e ACL-AUDIT SQL com versão real.
  - [ ] `MT-B1.2-05` rodar Flyway validate, SchemaAlignmentTest e migration IT em PostgreSQL 16 limpo.
- **Stop gate G1B**: DDL/contratos completos; nenhum endpoint usa audit antes deste gate.
- [ ] Aprovação explícita para B1.3 permanece separada.

#### B1.3 — Audit adapter, fingerprint canônico e transaction semantics

- **Mapped from PLAN**: P1 audit adapter/port e failure injection.
- **Depends on**: B1.2.
- **Dependency Type**: Hard.
- **Layer**: Infra/Domain.
- **Task Type**: Domain.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: developer-engineer.
- **Estimate**: 10h.
- **Physical paths**:
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/service/AclAuditServiceImpl.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/entity/AclAuditOperationEntity.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/entity/AclAuditEventEntity.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/repository/AclAuditOperationRepository.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/repository/AclAuditEventRepository.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/service/CanonicalAclFingerprint.java`
  - `backend/access-control/impl/src/test/java/br/com/fusionlf/ecm/accesscontrol/impl/service/AclAuditServiceImplTest.java`
  - `backend/access-control/impl/src/test/java/br/com/fusionlf/ecm/accesscontrol/impl/service/CanonicalAclFingerprintTest.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclAuditTransactionIT.java`
- **Technical enforcement**: `SUCCESS` same transaction; `REJECTED` audit-only; `FAILED` rollback total+503+secondary best-effort; SHA-256 canonical sem PII; replay não duplica audit.
- **Failure mode**: commit de grant sem audit, ou retry duplica operation/event/revision.
- **BDD acceptance**:
  - **Success**: Given request válida, When audit+grant executam, Then operation/events/revision commitam juntos e fingerprint canônico é determinístico.
  - **Failure**: Given falha em grant/operation/child, When transaction termina, Then zero rows locais e 503 genérico; logger secundário nunca autoriza.
  - **Edge**: Given mesma key/fingerprint, When replay, Then status/body code original e zero nova row; fingerprint diferente retorna 409.
- **TDD microtasks**:
  - [ ] `MT-B1.3-01` criar unit tests de canonicalização, ordenação, dedupe e SHA-256 sem PII.
  - [ ] `MT-B1.3-02` criar tests SUCCESS/REJECTED/FAILED e matriz de actions/child actions.
  - [ ] `MT-B1.3-03` criar IT com falhas injetadas em grant, operation e child.
  - [ ] `MT-B1.3-04` implementar entities, repositories, fingerprint e `AclAuditServiceImpl` transacional.
  - [ ] `MT-B1.3-05` rodar unit, IT, FK cross-tenant, replay e scan de logs sem PII.
- **Stop gate G1C**: audit transacional e rollback fail-closed comprovados.
- [ ] Aprovação explícita para P2 permanece separada.

### P2 — Seed Reversal e Root Coordinate

#### B2.1 — DOC-ROOT em document/dbupdate

- **Mapped from PLAN**: P2 DOC-ROOT.
- **Depends on**: B1.3.
- **Dependency Type**: Hard.
- **Layer**: Data.
- **Task Type**: Data.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: Yes, com B2.2; execução conjunta ainda exige aprovação.
- **Owner agent**: developer-engineer.
- **Estimate**: 8h.
- **Physical paths**:
  - `backend/document/dbupdate/src/main/resources/db/migration/document/` — DOC-ROOT com versão real entre ACL-AUDIT e ACL-REV.
  - `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/entity/FolderEntity.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/schema/SchemaAlignmentTest.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/DocumentRootMigrationIT.java`
- **Technical enforcement**: access-control nunca altera `folders`; migration normaliza `folders.inherit_permissions` e exige inventário roots com MANAGE; versão real segue ordem aprovada.
- **Failure mode**: migration no owner errado viola bounded context; root fechada sem MANAGE cria lockout.
- **BDD acceptance**:
  - **Success**: Given roots com MANAGE confirmado, When DOC-ROOT roda, Then `inherit_permissions=false` e dados manuais permanecem.
  - **Failure**: Given root sem MANAGE, When migration é avaliada, Then aborta/bloqueia antes de fechar root.
  - **Edge**: Given coluna já normalizada, When rerun/validate, Then operação é idempotente e Flyway history íntegra.
- **TDD microtasks**:
  - [ ] `MT-B2.1-01` criar `DocumentRootMigrationIT` para root fechada, manual preservado e ordem de versão.
  - [ ] `MT-B2.1-02` criar teste que falha se SQL access-control tocar `folders`.
  - [ ] `MT-B2.1-03` criar teste de root sem MANAGE e ambiguous origin bloqueando.
  - [ ] `MT-B2.1-04` implementar DOC-ROOT exclusivamente em `document/dbupdate` com versão real.
  - [ ] `MT-B2.1-05` executar migrate/validate, SchemaAlignmentTest e inventário pós-migration.
- **Stop gate G2A**: ownership e root normalization corretos.
- [ ] Aprovação explícita para B2.3 permanece separada após B2.2.

#### B2.2 — ACL-REV: remover seed legado via manifest

- **Mapped from PLAN**: P2 ACL-REV.
- **Depends on**: B1.3.
- **Dependency Type**: Hard.
- **Layer**: Data.
- **Task Type**: Data.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: Yes, com B2.1; execução conjunta ainda exige aprovação.
- **Owner agent**: developer-engineer.
- **Estimate**: 10h.
- **Physical paths**:
  - `backend/access-control/dbupdate/src/main/resources/db/migration/access-control/` — ACL-REV com versão real maior que DOC-ROOT.
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/service/NodeGrantSeedLifecycleService.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/repository/NodeGrantSeedManifestRepository.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclMigrationReversalIT.java`
- **Technical enforcement**: remove somente manifest `CAPTURED`; grava `REVOKED`; preserva MANUAL; `AMBIGUOUS` aborta; `CONFLICT` não sobrescreve; manifest sem FK.
- **Failure mode**: seed reversal apaga grant manual ou perde trilha de compensação.
- **BDD acceptance**:
  - **Success**: Given manifest seed comprovado, When ACL-REV roda, Then seed é removido, manifest permanece `REVOKED` e manual permanece.
  - **Failure**: Given manifest `AMBIGUOUS`, When ACL-REV roda, Then transaction aborta sem delete.
  - **Edge**: Given `CONFLICT`, When retry/replay, Then nenhuma escrita/overwrite e revisão humana é exigida.
- **TDD microtasks**:
  - [ ] `MT-B2.2-01` criar IT delete/restore/compensação/replay/no-op/retention.
  - [ ] `MT-B2.2-02` criar IT MANUAL preservado e `CONFLICT` sem overwrite.
  - [ ] `MT-B2.2-03` criar IT `AMBIGUOUS` abort e zero delete.
  - [ ] `MT-B2.2-04` implementar lifecycle transacional e ACL-REV com versão real.
  - [ ] `MT-B2.2-05` executar migração em ordem, auditoria pós-migration e inventário zero seed legado.
- **Stop gate G2B**: zero seed legado, zero manual perdido, manifest auditável.
- [ ] Aprovação explícita para B2.3 permanece separada após B2.1.

#### B2.3 — Rollback, compensação e estados do manifest

- **Mapped from PLAN**: P2 rollback/compensation.
- **Depends on**: B2.1, B2.2.
- **Dependency Type**: Hard.
- **Layer**: Test/Data.
- **Task Type**: Test.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: qa-engineer.
- **Estimate**: 10h.
- **Physical paths**:
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclMigrationReversalIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/DocumentRootMigrationIT.java`
  - `backend/access-control/dbupdate/src/main/resources/db/migration/access-control/`
  - `.spec/backend/acl-secure-by-default/evidence/p2/migration-rollback-report.md`
- **Technical enforcement**: snapshot é rollback pré-tráfego; após tráfego somente compensação aprovada; nenhuma edição de migration aplicada.
- **Failure mode**: rollback destrói manual grant ou manifest fica sem prova.
- **BDD acceptance**:
  - **Success**: Given DB isolado pós-migrations, When executa restore/compensação, Then estado final e manifest são esperados.
  - **Failure**: Given target inseguro, When compensation tenta, Then aborta e mantém inventário.
  - **Edge**: Given replay de `RESTORED`/`COMPENSATED`, When repetido, Then no-op e audit preservado.
- **TDD microtasks**:
  - [ ] `MT-B2.3-01` parametrizar teste dos sete estados e transições.
  - [ ] `MT-B2.3-02` provar restore de snapshot sem alterar migration aplicada.
  - [ ] `MT-B2.3-03` provar compensação de manifest e rejeição de overwrite.
  - [ ] `MT-B2.3-04` provar `RETENTION` sem purge automático.
  - [ ] `MT-B2.3-05` arquivar relatório e revisar rollback contra SPEC/PLAN.
- **Stop gate G2C**: rollback/compensação verdes; nenhuma ambiguidade.
- [ ] Aprovação explícita para P3 permanece separada.

### P3 — Configuração Fail-Closed

#### B3.1 — Default true e readiness fail-closed

- **Mapped from PLAN**: P3 fail-closed config.
- **Depends on**: B2.3.
- **Dependency Type**: Hard.
- **Layer**: Infra/Security.
- **Task Type**: Infra.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: developer-engineer.
- **Estimate**: 6h.
- **Physical paths**:
  - `backend/bootstrap/src/main/resources/application.properties`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/config/AclEnforcementProperties.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/config/AclReadinessHealthIndicator.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclDefaultDenyIT.java`
- **Technical enforcement**: default `true`; propriedade ausente/inválida e `false` devem falhar startup/readiness ou negar todo acesso; flag não remove L2.
- **Failure mode**: false/default inconsistente libera L2 silenciosamente.
- **BDD acceptance**:
  - **Success**: Given propriedade válida true, When boot/readiness, Then L2 obrigatório e serviço pronto.
  - **Failure**: Given false/ausente/inválida, When boot/readiness, Then startup ou readiness falha/negação; tráfego não é aceito.
  - **Edge**: Given config source divergente, When resolução, Then default seguro prevalece e alerta sem PII.
- **TDD microtasks**:
  - [ ] `MT-B3.1-01` criar testes de properties para true/default/false/invalid.
  - [ ] `MT-B3.1-02` criar IT de readiness que falha com false e ausência.
  - [ ] `MT-B3.1-03` implementar properties, default true e health indicator fail-closed.
  - [ ] `MT-B3.1-04` executar boot/readiness matrix e suíte.
- **Stop gate G3A**: false nunca libera tráfego.
- [ ] Aprovação explícita para B3.2 permanece separada.

#### B3.2 — Remover no-op guards e fallbacks dos callers

- **Mapped from PLAN**: P3 remove no-op/fallback.
- **Depends on**: B3.1.
- **Dependency Type**: Hard.
- **Layer**: Domain/API.
- **Task Type**: Domain.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: developer-engineer.
- **Estimate**: 8h.
- **Physical paths**:
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/service/NodePermissionServiceImpl.java`
  - `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/FolderServiceImpl.java`
  - `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/DocumentServiceImpl.java`
  - `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/DocumentVersionServiceImpl.java`
  - `backend/bootstrap/src/main/resources/application.properties`
  - unit tests correspondentes em `access-control/impl/src/test` e `document/impl/src/test`.
- **Technical enforcement**: remover `if (!enforcementEnabled) return`, defaults repository/flag `true`, fallback de herança que abre lista e branches que convertem falha em acesso; preservar somente ausência de L2 explícita no código até gate posterior.
- **Failure mode**: branch no-op permite bypass por módulo/caminho mesmo com config true.
- **BDD acceptance**:
  - **Success**: Given enforcement true, When cada caller chama L2, Then gate executa sem retorno antecipado.
  - **Failure**: Given dependência ausente/falha, When caller tenta operar, Then nega/503 fail-closed.
  - **Edge**: Given serviço não-content, When varredura roda, Then não é confundido com rota de conteúdo nem recebe ACL indevido.
- **TDD microtasks**:
  - [ ] `MT-B3.2-01` criar characterization tests para cada no-op guard.
  - [ ] `MT-B3.2-02` criar teste de fallback de inherit flag que deve falhar fechado.
  - [ ] `MT-B3.2-03` remover guards/fallbacks e ajustar default de properties.
  - [ ] `MT-B3.2-04` executar unit tests dos quatro services e varredura de branches.
- **Stop gate G3B**: zero no-op/fallback que libere L2.
- [ ] Aprovação explícita para B3.3 permanece separada.

#### B3.3 — Lifecycle da flag e preparação de remoção pós-D4

- **Mapped from PLAN**: P3 flag owner/alert/TTL/remoção futura.
- **Depends on**: B3.2.
- **Dependency Type**: Hard.
- **Layer**: Test/Infra.
- **Task Type**: Test.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: security-engineer.
- **Estimate**: 6h.
- **Physical paths**:
  - `backend/bootstrap/src/main/resources/application.properties`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclRolloutReadinessIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclDefaultDenyIT.java`
  - `.spec/backend/acl-secure-by-default/evidence/p3/flag-lifecycle.md`
- **Technical enforcement**: flag não é delete neste batch; owner, alerta, TTL e remoção só depois de D4 verde; false nunca rollback.
- **BDD acceptance**:
  - **Success**: Given release atual, When inventory de flag roda, Then owner/readiness/removal condition documentados.
  - **Failure**: Given tentativa de remover flag antes de D4, When gate roda, Then bloqueia.
  - **Edge**: Given D4 verde, When next release preparation occurs, Then remoção é change separado, não automática no mesmo deploy.
- **TDD microtasks**:
  - [ ] `MT-B3.3-01` criar teste que falharia se `false` retornasse acesso.
  - [ ] `MT-B3.3-02` criar teste de flag lifecycle/readiness e owner metadata.
  - [ ] `MT-B3.3-03` documentar remoção condicional pós-D4 sem editar flag nesta fase.
  - [ ] `MT-B3.3-04` executar security review e suite H1.
- **Stop gate G3C**: lifecycle fail-closed e remoção condicionada.
- [ ] Aprovação explícita para P4 permanece separada.

### P4 — Root Seeder e Onboarding

#### B4.1 — Root seeder atômico/idempotente, sem EVERYONE

- **Mapped from PLAN**: P4 RootGrantSeeder.
- **Depends on**: B3.3.
- **Dependency Type**: Hard.
- **Layer**: Domain/Data.
- **Task Type**: Domain.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: developer-engineer.
- **Estimate**: 10h.
- **Physical paths**:
  - `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/service/RootGrantSeeder.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/seed/RootGrantSeederImpl.java`
  - `backend/registration/impl/src/main/java/br/com/fusionlf/ecm/registration/impl/RegistrationServiceImpl.java`
  - `backend/registration/impl/src/test/java/br/com/fusionlf/ecm/registration/impl/RegistrationServiceImplTest.java`
  - `backend/access-control/impl/src/test/java/br/com/fusionlf/ecm/accesscontrol/impl/seed/RootGrantSeederImplTest.java`
- **Technical enforcement**: root + `inherit_permissions=false` + MANAGE para admin/creator em uma transação; chave por company/operação; retry no-op; nenhum EVERYONE; falha rollback integral.
- **Failure mode**: root aberta ou EVERYONE implícito cria lockout/exposição pública.
- **BDD acceptance**:
  - **Success**: Given onboarding válido, When root é criada, Then root fechada e admin/creator MANAGE commitam juntos.
  - **Failure**: Given creator/admin ausente ou falha de grant, When onboarding roda, Then tudo rollbacka e nenhuma root aberta permanece.
  - **Edge**: Given retry mesma key, When onboarding repete, Then não duplica root, creator ou grants.
- **TDD microtasks**:
  - [ ] `MT-B4.1-01` criar tests de success, rollback, retry e ausência de EVERYONE.
  - [ ] `MT-B4.1-02` criar characterization para `seedRoot` e onboarding transacional.
  - [ ] `MT-B4.1-03` implementar contrato/implementation do seeder com MANAGE e idempotency.
  - [ ] `MT-B4.1-04` integrar RegistrationService sem bypass e com mesma transação.
  - [ ] `MT-B4.1-05` rodar unit/IT e verificar rows `node_grant` exatas.
- **Stop gate G4A**: root seeder fail-closed e sem EVERYONE.
- [ ] Aprovação explícita para B4.2 permanece separada.

#### B4.2 — Remover criação implícita e exigir reparo humano

- **Mapped from PLAN**: P4 GET/list/tree somente leitura; helper IT sem EVERYONE.
- **Depends on**: B4.1.
- **Dependency Type**: Hard.
- **Layer**: Domain/Integration.
- **Task Type**: Domain.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: developer-engineer.
- **Estimate**: 12h.
- **Physical paths**:
  - `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/FolderServiceImpl.java`
  - `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/DocumentServiceImpl.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/AbstractIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/RootClosedIT.java`
  - `.spec/backend/acl-secure-by-default/evidence/p4/root-human-repair.md`
- **Technical enforcement**: eliminar `loadOrCreateRootRead` e criação em GET/list/tree; ausência de root falha; root sem MANAGE bloqueia rollout e exige reparo humano autorizado/auditado; helper IT cria MANAGE explícito, nunca EVERYONE.
- **Failure mode**: read path cria root aberta ou helper reintroduz EVERYONE.
- **BDD acceptance**:
  - **Success**: Given root fechada, When GET/list/tree, Then apenas leem e respeitam ACL.
  - **Failure**: Given root ausente/sem MANAGE, When reader chama rota, Then falha fechada; reparo exige procedimento humano.
  - **Edge**: Given root vazia em onboarding, When retry, Then não nasce root read-only.
- **TDD microtasks**:
  - [ ] `MT-B4.2-01` criar testes que falham enquanto `loadOrCreateRootRead` existir.
  - [ ] `MT-B4.2-02` criar IT para GET/list/tree sem criação de root.
  - [ ] `MT-B4.2-03` criar IT para root sem MANAGE e reparo humano obrigatório.
  - [ ] `MT-B4.2-04` remover helpers de criação read-path e ajustar AbstractIT sem EVERYONE.
  - [ ] `MT-B4.2-05` registrar repair evidence e rodar suite/harness de Folder/Document.
- **Stop gate G4B**: zero implicit root e root incompleta bloqueia.
- [ ] Aprovação explícita para P5 permanece separada.

### P5 — AclGate e AclChainBuilder

#### B5.1 — Characterization e superfície pública exatamente quatro operações

- **Mapped from PLAN**: P5 clean-code/API pública.
- **Depends on**: B4.2.
- **Dependency Type**: Hard.
- **Layer**: Refactor/Test.
- **Task Type**: Test.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: developer-engineer.
- **Estimate**: 8h.
- **Physical paths**:
  - `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/service/AclGate.java`
  - `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/service/NodePermissionService.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/service/NodePermissionServiceImpl.java`
  - `backend/access-control/impl/src/test/java/br/com/fusionlf/ecm/accesscontrol/impl/service/AclGateSurfaceTest.java`
  - `backend/access-control/impl/src/test/java/br/com/fusionlf/ecm/accesscontrol/impl/service/NodePermissionServiceImplTest.java`
- **Technical enforcement**: API pública contém exatamente `load`, `require`, `resolvePage`, `filter`; synonyms antigos `resolve`, `effective`, `has`, `resolveBatch`, `effectiveLevels` não ficam públicos.
- **Failure mode**: múltiplas synonyms/parallel gate paths divergem e deixam bypass.
- **BDD acceptance**:
  - **Success**: Given reflection sobre interface pública, When surface é enumerada, Then somente quatro métodos normativos existem.
  - **Failure**: Given synonym antigo ainda público, When contract test roda, Then falha com nome do método.
  - **Edge**: Given callers legados, When migrados, Then compilam somente contra quatro operações, sem API alias.
- **TDD microtasks**:
  - [ ] `MT-B5.1-01` criar testes de surface que falham enquanto synonyms existem.
  - [ ] `MT-B5.1-02` criar testes de caracterização dos quatro fluxos atuais.
  - [ ] `MT-B5.1-03` definir `AclGate` e remover synonyms públicos.
  - [ ] `MT-B5.1-04` migrar callers e executar grep/compilation de superfície.
  - [ ] `MT-B5.1-05` executar unit tests e clean-code review.
- **Stop gate G5A**: API exata e zero synonym.
- [ ] Aprovação explícita para B5.2 permanece separada.

#### B5.2 — AclGate load/require e membership ACTIVE

- **Mapped from PLAN**: P5 AclGate, anti-oracle, DRAFT.
- **Depends on**: B5.1.
- **Dependency Type**: Hard.
- **Layer**: Domain/API.
- **Task Type**: Domain.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: developer-engineer.
- **Estimate**: 10h.
- **Physical paths**:
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/service/AclGateImpl.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/acl/AclMembershipStatusProvider.java`
  - `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/acl/AclContextAssembler.java`
  - `backend/access-control/impl/src/test/java/br/com/fusionlf/ecm/accesscontrol/impl/service/AclGateImplTest.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/NoReadAccessIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AntiOracleResponseIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/DraftNoInheritanceIT.java`
- **Technical enforcement**: load valida company/resource/path/snapshot; require consulta membership `ACTIVE` por request; sem READ = 404 genérico; L1 permanece separado; nenhum role/platform bypass.
- **Failure mode**: membership cacheada/event-only ou `has` fail-open libera recurso.
- **BDD acceptance**:
  - **Success**: Given ACTIVE + READ, When `require(READ)`, Then acesso permitido e origem/inherited determinísticos.
  - **Failure**: Given BLOCKED/REMOVED/sem READ/cross-tenant, When `require`, Then 404/negação genérica; `require(MANAGE)` só pode gerar 403 após READ.
  - **Edge**: Given DRAFT herdado sem READ direto, When detail/list, Then DRAFT omitido/404; READ direto superior retorna 200.
- **TDD microtasks**:
  - [ ] `MT-B5.2-01` criar unit tests load/require para READ, MANAGE, anti-oracle e ACTIVE.
  - [ ] `MT-B5.2-02` criar tests de DRAFT direto versus herdado.
  - [ ] `MT-B5.2-03` implementar `AclGateImpl` e membership provider request-time.
  - [ ] `MT-B5.2-04` remover fallbacks que retornam lista aberta e preservar company filter.
  - [ ] `MT-B5.2-05` rodar unit + NoRead/AntiOracle/Draft ITs e revisar 404 bodies.
- **Stop gate G5B**: L1+L2, ACTIVE e anti-oracle verdes.
- [ ] Aprovação explícita para B5.3 permanece separada.

#### B5.3 — AclChainBuilder inclusivo, batch e zero N+1

- **Mapped from PLAN**: P5 chain inclusive, no N+1.
- **Depends on**: B5.2.
- **Dependency Type**: Hard.
- **Layer**: Domain/Performance.
- **Task Type**: Domain.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: developer-engineer.
- **Estimate**: 8h.
- **Physical paths**:
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/acl/AclChainBuilder.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/resolver/NodePermissionResolver.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/repository/NodeGrantRepository.java`
  - `backend/access-control/impl/src/test/java/br/com/fusionlf/ecm/accesscontrol/impl/resolver/NodePermissionResolverTest.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/InheritanceBoundaryIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclNPlusOneIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclBatchLimitIT.java`
- **Technical enforcement**: cadeia nearest-first; primeiro ancestral com break participa; avós não; IN <=100; uma query ACL por janela; zero query por item.
- **Failure mode**: cadeia incorreta concede acesso além do break ou N+1 estoura budget.
- **BDD acceptance**:
  - **Success**: Given break inclusivo, When resolve, Then grant do break participa e origem é determinística.
  - **Failure**: Given chain além do break, When resolve, Then avô não participa; window >100/11th window falha 503.
  - **Edge**: Given 100 candidatos em uma janela, When resolver, Then uma query ACL e page correta; 101 viola limite.
- **TDD microtasks**:
  - [ ] `MT-B5.3-01` criar tests nearest-first, break inclusivo, nó fechado e avô excluído.
  - [ ] `MT-B5.3-02` criar tests de limite 100 e query count por janela.
  - [ ] `MT-B5.3-03` implementar AclChainBuilder único e resolver pipeline.
  - [ ] `MT-B5.3-04` remover duplicação de chain/grant loading e ajustar repository parametrizado.
  - [ ] `MT-B5.3-05` executar inheritance/batch/N+1 ITs e clean-code review.
- **Stop gate G5C**: chain correta, budget local e zero N+1.
- [ ] Aprovação explícita para P6 permanece separada.

### P6 — Aplicação, Controllers, Membership e Eventos

#### B6.1 — PermissionApplicationService e audit transacional

- **Mapped from PLAN**: P6 service único, capabilities, EVERYONE, idempotência.
- **Depends on**: B5.3.
- **Dependency Type**: Hard.
- **Layer**: Domain/API/Audit.
- **Task Type**: Domain.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: developer-engineer.
- **Estimate**: 12h.
- **Physical paths**:
  - `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/service/PermissionApplicationService.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/service/PermissionApplicationServiceImpl.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/service/NodeGrantServiceImpl.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/repository/NodeGrantRepository.java`
  - `backend/access-control/impl/src/test/java/br/com/fusionlf/ecm/accesscontrol/impl/service/PermissionApplicationServiceImplTest.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclAuditIdempotencyIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/EveryoneAuditRollbackIT.java`
- **Technical enforcement**: único serviço de aplicação; PUT replace-all serializado; capabilities cumulativas; idempotency key/fingerprint; EVERYONE confirmação+warning+`grant_origin=MANUAL`+`granted_by`=`app_user.id` resolvido de `actor_company_user_id` na mesma transação; remoção de EVERYONE persiste child `EVERYONE_REVOKE` também no DELETE grant; audit matrix.
- **Failure mode**: controller/service paralelo cria replace parcial ou replay duplicado.
- **BDD acceptance**:
  - **Success**: Given canonical payload e MANAGE, When replace, Then operation/events/revision commitam e warning EVERYONE aparece quando aplicável.
  - **Failure**: Given WRITE isolado, shape alternativo, EVERYONE sem confirmação, grant/audit failure, When request, Then 422/503 conforme precedence, zero mutation.
  - **Edge**: Given same key/different fingerprint, When replay, Then 409 sem rows; same key/same fingerprint returns original response.
- **TDD microtasks**:
  - [ ] `MT-B6.1-01` criar unit tests para canonical payload, cumulative level e precedence.
  - [ ] `MT-B6.1-02` criar tests de EVERYONE success/rejection/warning/`granted_by`=`app_user.id`/origin e de remoção de EVERYONE com child `EVERYONE_REVOKE`.
  - [ ] `MT-B6.1-03` criar tests de replace serialized, last MANAGE e same/different fingerprint.
  - [ ] `MT-B6.1-04` implementar `PermissionApplicationServiceImpl` e lock/transação/audit integration.
  - [ ] `MT-B6.1-05` rodar unit + audit/idempotency/rollback ITs.
- **Desvios aceitos neste batch (não fecham task)**: DEV-01 (bridge `LEGACY_INTERNAL_DTO`, removido em B6.2), DEV-02 (409 de último `MANAGE` sem reserva de audit), DEV-03 (`setInheritance` fora do contrato de escrita), DEV-04 (503 de infraestrutura com rollback integral), DEV-05 (`AclGate` com 4 operações). Ver §4.4.
- **Stop gate G6A**: aplicação única e audit atômico.
- [ ] Aprovação explícita para B6.2 permanece separada.

#### B6.2 — Controllers finos e contrato HTTP ADR-018

- **Mapped from PLAN**: P6 two thin controllers, L1/L2, canonical DTO.
- **Depends on**: B6.1.
- **Dependency Type**: Hard.
- **Layer**: API/Web.
- **Task Type**: API.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: developer-engineer.
- **Estimate**: 10h.
- **Physical paths**:
  - `backend/access-control/web/internal/src/main/java/br/com/fusionlf/ecm/accesscontrol/web/internal/controller/NodePermissionController.java`
  - `backend/access-control/web/internal/src/main/java/br/com/fusionlf/ecm/accesscontrol/web/internal/controller/DocumentPermissionController.java`
  - `backend/access-control/web/internal/src/main/java/br/com/fusionlf/ecm/accesscontrol/web/internal/dto/GrantSaveRequestDTO.java`
  - `backend/access-control/web/internal/src/main/java/br/com/fusionlf/ecm/accesscontrol/web/internal/dto/GrantSaveItemDTO.java`
  - `backend/access-control/web/internal/src/main/java/br/com/fusionlf/ecm/accesscontrol/web/internal/dto/AclWarningDTO.java`
  - `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/web/advice/GlobalExceptionHandler.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclHttpContractIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/ContentGateSweepIT.java`
- **Technical enforcement**: controllers preservam `@TenantScoped`, `@HasPermission`, `@Valid`; não possuem regra ACL; base `/internal`; L1 FOLDER/DOCUMENT + L2 MANAGE; status 200/204 e precedence ADR-018; 406 excluído.
- **Failure mode**: controller aceita shape legado, retorna 406 ou ejecuta L2 parallel.
- **BDD acceptance**:
  - **Success**: Given canonical payload, When PUT/GET/inheritance/delete, Then status/body/warnings corretos e tenant-safe.
  - **Failure**: Given malformed JSON/missing grants/permissions, When request, Then 400; semantic EVERYONE/level gives 422; no READ/cross-tenant gives 404.
  - **Edge**: Given semantic invalid + reused key, When precedence resolves, Then 422 before 409; same invalid replay returns 422 and no new audit.
- **TDD microtasks**:
  - [ ] `MT-B6.2-01` criar contract tests para 200/204, 400/401/404/403/422/409/503.
  - [ ] `MT-B6.2-02` criar sweep test para toda rota interna ter L1 e route de conteúdo ter L2.
  - [ ] `MT-B6.2-03` adaptar DTOs para capabilities, idempotencyKey e confirmPublicExposure condicional.
  - [ ] `MT-B6.2-04` adelgar controllers e mapear exceptions/warnings no handler.
  - [ ] `MT-B6.2-05` executar MockMvc ITs, reflection route sweep e anti-PII response tests.
- **Stop gate G6B**: controllers finos, HTTP ADR-018 e L1/L2 comprovados.
- [ ] Aprovação explícita para B6.3 permanece separada.

#### B6.3 — Membership/group events e processed_event idempotency

- **Mapped from PLAN**: P6 membership and events.
- **Depends on**: B6.2.
- **Dependency Type**: Hard.
- **Layer**: Event/Domain.
- **Task Type**: Event.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: developer-engineer.
- **Estimate**: 12h.
- **Physical paths**:
  - `backend/organization/api/src/main/java/br/com/fusionlf/ecm/organization/api/events/GroupMemberRemoved.java`
  - `backend/organization/impl/src/main/java/br/com/fusionlf/ecm/organization/impl/service/GroupMemberServiceImpl.java`
  - `backend/organization/impl/src/main/java/br/com/fusionlf/ecm/organization/impl/service/GroupServiceImpl.java`
  - `backend/identity/api/src/main/java/br/com/fusionlf/ecm/identity/api/events/CompanyMembershipRemoved.java`
  - `backend/identity/api/src/main/java/br/com/fusionlf/ecm/identity/api/events/CompanyMembershipBlocked.java`
  - `backend/identity/impl/src/main/java/br/com/fusionlf/ecm/identity/impl/service/CompanyUserServiceImpl.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/listener/MembershipGrantRevocationListener.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/service/ProcessedEventStore.java`
  - `backend/access-control/impl/src/test/java/br/com/fusionlf/ecm/accesscontrol/impl/listener/MembershipGrantRevocationListenerTest.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/MembershipRevocationIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/GroupMemberRemovedIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/RevocationRedeliveryIT.java`
- **Technical enforcement**: `GroupMemberRemoved` preserva grant direto; `CompanyMembershipRemoved`/`Blocked` consultam status ACTIVE por request e retêm grants dormentes; `GroupDeleted` revoga sujeito grupo; `processed_event(consumer,idempotency_key)` na mesma transação; replay no-op.
- **Failure mode**: evento atrasado ou redelivery remove grant direto/purga dormente ou autoriza membership inactive.
- **BDD acceptance**:
  - **Success**: Given ACTIVE membership + direct grant, When GroupMemberRemoved, Then direct grant permanece e group path deixa de contar.
  - **Failure**: Given removed/blocked, When next request, Then membership status != ACTIVE nega; rows ficam dormentes sem purge.
  - **Edge**: Given GroupDeleted replay, When listener processa duas vezes, Then uma revoke efetiva e segunda no-op por processed_event.
- **TDD microtasks**:
  - [ ] `MT-B6.3-01` criar testes producers para GroupMemberRemoved, membership removed/blocked e GroupDeleted.
  - [ ] `MT-B6.3-02` criar unit tests preservacao direct grant, dormência e ACTIVE request-time.
  - [ ] `MT-B6.3-03` criar tests processed_event replay/concurrency/transação.
  - [ ] `MT-B6.3-04` implementar events, producers, listener e request-time membership port.
  - [ ] `MT-B6.3-05` rodar ITs membership/group/redelivery e confirmar zero purge/zero PII.
- **Stop gate G6C**: semântica de eventos e idempotência verdes.
- [ ] Aprovação explícita para P7 permanece separada.

### P7 — List, Tree, Detail, Total e Performance

#### B7.1 — Projeção exata com CTE windows <=100

- **Mapped from PLAN**: P7 list/tree/detail/DRAFT/total.
- **Depends on**: B6.3.
- **Dependency Type**: Hard.
- **Layer**: Domain/Performance.
- **Task Type**: Domain.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: developer-engineer.
- **Estimate**: 10h.
- **Physical paths**:
  - `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/FolderServiceImpl.java`
  - `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/DocumentServiceImpl.java`
  - `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/repository/FolderRepository.java`
  - `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/repository/DocumentRepository.java`
  - `backend/document/impl/src/test/java/br/com/fusionlf/ecm/document/impl/service/FolderServiceImplTest.java`
  - `backend/document/impl/src/test/java/br/com/fusionlf/ecm/document/impl/service/DocumentServiceImplTest.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclPageProjectionIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclBatchLimitIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclNPlusOneIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclPerformanceIT.java`
- **Technical enforcement**: CTE seleciona candidatos por company/state/filter/path; janelas <=100; máximo 10 janelas/1000 candidatos; total pós-filtro exato; DRAFT direto; tie-breaker determinístico; sem `adjustedTotal`/heurística. As cinco entradas de projeção multi-window (`filter`, `children`, `tree`, `documentsInFolder` em `FolderServiceImpl`; `filter` em `DocumentServiceImpl`) declaram `Isolation.REPEATABLE_READ` com `readOnly=true` para que todas as janelas leiam um snapshot MVCC único (ADR-020); demais leituras seguem `SUPPORTS`. Duplicata de `id` entre janelas, budget estourado, deadline estourado e falha de query falham fechados em 503 genérico sem página/total parcial.
- **Failure mode**: subtração de hidden da página gera total errado; query por item gera N+1; budget devolve parcial. Sem snapshot único, leitura entre janelas mistura visibilidades e o total exato deixa de ser garantido.
- **BDD acceptance**:
  - **Success**: Given 1000 candidates, When page 100, Then filtered content/total correspondem exatamente ao conjunto visível.
  - **Failure**: Given 1001 candidates, timeout, 11th window ou query failure, When resolve, Then 503 generic, zero partial page/total.
  - **Edge**: Given stable sort tie, When pages, Then same snapshot key prevents duplicate/omission and DRAFT direct behavior holds.
- **TDD microtasks**:
  - [ ] `MT-B7.1-01` criar testes de total exato para list, children, documentsInFolder e tree.
  - [ ] `MT-B7.1-02` criar testes de 100/1000/1001 candidates, timeout e query failure.
  - [ ] `MT-B7.1-03` criar testes de DRAFT e query count por janela.
  - [ ] `MT-B7.1-04` implementar CTE windows, stable ordering e fail-closed budget.
  - [ ] `MT-B7.1-05` remover adjustedTotal e bypass legado; executar page/batch/N+1/performance ITs.
- **Desvio aceito neste batch (não fecha task)**: DEV-06 — `REPEATABLE_READ` nas cinco entradas de projeção multi-window em vez de `SUPPORTS`, contrariando a prescrição genérica de leitura de `.agents/rules/backend-coding-standards.md`. Exceção limitada a essas cinco entradas; propagar o isolamento exige SPEC nova. Ver SPEC §3.3 e ADR-020.
- **Débitos não bloqueantes registrados (não fecham task nem fase)**: scanner de projeção duplicado (~70 linhas em `FolderServiceImpl` e `DocumentServiceImpl`, extração prevista para B7.2+), ancestrais de `folderChainsForEntities` dispersos (monitorar), `resolveCurrentNumber` com 1 query por item e `DocumentVersionService.listVersions` retornando `Page` completa (ambos pré-existentes). Catalogados em `.spec/tech-debts/acl-secure-by-default/TASKS.md`.
- **Stop gate G7A**: total exato, no N+1 e budget local verdes.
- [ ] Aprovação explícita para B7.2 permanece separada.

#### B7.2 — grantRevision snapshot TTL 15 minutos

- **Mapped from PLAN**: P7 snapshot/cursor/grantRevision.
- **Depends on**: B7.1.
- **Dependency Type**: Hard.
- **Layer**: Data/Domain.
- **Task Type**: Data.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: developer-engineer.
- **Estimate**: 10h.
- **Physical paths**:
  - `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/domain/AclSnapshotCursor.java`
  - `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/service/AclSnapshotStore.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/entity/AclResolutionSnapshotEntity.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/repository/AclResolutionSnapshotRepository.java`
  - `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/service/AclResolutionSnapshotService.java`
  - `backend/access-control/impl/src/test/java/br/com/fusionlf/ecm/accesscontrol/impl/service/AclResolutionSnapshotServiceTest.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclSnapshotConsistencyIT.java`
- **Technical enforcement**: revision monotônica tenant-scoped nasce na transação de grant change; cursor carrega company/filter hash/last key/revision; snapshot persistido no access-control; TTL 15min; mudança/expiração `ACL_SNAPSHOT_CHANGED` fail-closed.
- **Failure mode**: misturar páginas com estados de grant ou aceitar cursor expirado quebra consistência/authorization.
- **BDD acceptance**:
  - **Success**: Given same grantRevision, When pages 1..N, Then same snapshot and exact total/content.
  - **Failure**: Given grant change or TTL expiration, When next page requested, Then `ACL_SNAPSHOT_CHANGED`, no partial result.
  - **Edge**: Given same logical request ordering, When replay, Then deterministic last key and no duplicate rows.
- **TDD microtasks**:
  - [ ] `MT-B7.2-01` criar unit tests para monotonic revision, cursor hash/key e TTL.
  - [ ] `MT-B7.2-02` criar IT de multi-page consistency e revision change.
  - [ ] `MT-B7.2-03` criar IT de expiration, missing snapshot e cross-company cursor.
  - [ ] `MT-B7.2-04` implementar snapshot entity/store/service e integrar grant mutation transaction.
  - [ ] `MT-B7.2-05` rodar performance/snapshot tests e verificar grantRevision nunca vem do cliente.
- **Follow-up herdado de B7.1 (não bloqueia B7.2)**: extração do scanner de projeção duplicado (~70 linhas em `FolderServiceImpl` e `DocumentServiceImpl`) para colaborador único, prevista para B7.2 ou posterior. Ver `.spec/tech-debts/acl-secure-by-default/TASKS.md`.
- **Stop gate G7B**: snapshot TTL/revision fail-closed verdes.
- [ ] Aprovação explícita para B7.3 permanece separado.

#### B7.3 — Frontend null/undefined defense, EVERYONE warning e i18n

- **Mapped from PLAN**: P7 frontend aplicável.
- **Depends on**: B7.2.
- **Dependency Type**: Hard.
- **Layer**: Frontend/API.
- **Task Type**: Frontend.
- **Priority**: P1.
- **Risk Level**: Medium.
- **Parallelizable**: No.
- **Owner agent**: developer-engineer.
- **Estimate**: 8h.
- **Physical paths**:
  - `frontend/src/modules/acl/model/acl.ts`
  - `frontend/src/modules/acl/model/acl.spec.ts`
  - `frontend/src/modules/acl/service/aclService.ts`
  - `frontend/src/modules/acl/service/aclService.spec.ts`
  - `frontend/src/modules/acl/composables/useAclPanel.ts`
  - `frontend/src/modules/acl/composables/useAclPanel.spec.ts`
  - `frontend/src/modules/acl/components/AclPanel.vue`
  - `frontend/src/modules/acl/components/AclPanel.spec.ts`
  - `frontend/src/modules/acl/components/GrantFormModal.vue`
  - `frontend/src/modules/acl/components/GrantFormModal.spec.ts`
  - `frontend/src/i18n/messages/pt-BR.ts`
  - `frontend/src/i18n/messages/en-US.ts`
  - `frontend/src/i18n/i18n.spec.ts`
- **Technical enforcement**: defensive normalization aceita `null`/undefined/missing fields; canonical capabilities; idempotencyKey; confirmPublicExposure; EVERYONE warning `EVERYONE_PUBLIC_EXPOSURE`; 404/422/409/503 differentiated sem revelar PII; i18n pt-BR/en-US.
- **Failure mode**: `as AclGrant[]` crashing em payload ausente, EVERYONE sem confirmação/warning ou mensagem literal/hardcoded quebra contrato/UX.
- **BDD acceptance**:
  - **Success**: Given valid API response and EVERYONE, When user saves with confirmation, Then canonical payload/warning and i18n appear.
  - **Failure**: Given null/undefined/missing grants, malformed capability or missing confirmation, When service/UI receives data, Then safe empty/error state; no runtime exception.
  - **Edge**: Given 404 anti-oracle, 422 semantic, 409 idempotency and 503 budget, When rendered, Then user sees translated actionable state without PII/stack trace.
- **TDD microtasks**:
  - [ ] `MT-B7.3-01` criar tests de normalizeAclState para null/undefined/missing/partial responses.
  - [ ] `MT-B7.3-02` criar tests de canonical payload, idempotencyKey e EVERYONE confirmation/warning.
  - [ ] `MT-B7.3-03` criar tests component/composable para loading/empty/error/404/422/409/503.
  - [ ] `MT-B7.3-04` implementar model/service/composable/UI warning sem strings hardcoded.
  - [ ] `MT-B7.3-05` adicionar/validar i18n pt-BR/en-US e rodar Vitest, lint, typecheck, build.
- **Stop gate G7C**: frontend contract, i18n, null defense e warning verdes.
- [ ] Aprovação explícita para P8 permanece separada.

### P8 — SEC Matrix, RNFs, Suite e Harness

#### B8.1 — SEC-01..23 backend/security matrix

- **Mapped from PLAN**: P8 SEC-01..23; execute full matrix.
- **Depends on**: B7.3.
- **Dependency Type**: Hard.
- **Layer**: Test/Security.
- **Task Type**: Test.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: security-engineer.
- **Estimate**: 10h.
- **Physical test paths**:
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/NoReadAccessIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AntiOracleResponseIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/ContentGateSweepIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/L1EnforcementIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/TenantIsolationACLIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/SubjectTenantIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/EveryOneOptInIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/RootClosedIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/DraftNoInheritanceIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclPageProjectionIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclBatchLimitIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclNPlusOneIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/InheritanceBoundaryIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/NodePermissionIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/ConcurrencyIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/LastManageGuardIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/MembershipRevocationIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/GroupMemberRemovedIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/RevocationRedeliveryIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/DeniedResponseProjectionIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclDefaultDenyIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclMigrationReversalIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclRolloutReadinessIT.java`
- **Technical enforcement**: SEC-01..23 cobrem no-read/anti-oracle, L1+L2, company/subject, EVERYONE, root, DRAFT, exact total, batch, inheritance, concurrency, last MANAGE, membership, anti-PII, fail-closed, migration/rollout.
- **Failure mode**: matriz parcial deixa rota/borda sem prova ou aceita skip.
- **BDD acceptance**:
  - **Success**: Given full matrix, When Failsafe runs, Then each SEC row has concrete pass evidence.
  - **Failure**: Given any SEC missing/skip/fail, When P8 gate evaluates, Then phase blocks.
  - **Edge**: Given old pre-existing test, When failure appears, Then root cause recorded and fixed before proceeding.
- **TDD microtasks**:
  - [ ] `MT-B8.1-01` preencher SEC-01..08 tests/execução e evidência.
  - [ ] `MT-B8.1-02` preencher SEC-09..15 tests/execução e evidência.
  - [ ] `MT-B8.1-03` preencher SEC-16..19 tests/execução e evidência.
  - [ ] `MT-B8.1-04` preencher SEC-20..23 tests/execução e evidência.
  - [ ] `MT-B8.1-05` executar suíte sem skip e registrar security exceptions/justificativas.
- **Stop gate G8A**: SEC-01..23 verdes.
- [ ] Aprovação explícita para B8.2 permanece separada.

#### B8.2 — SEC-24..27, RNFs, performance, migration e concurrency

- **Mapped from PLAN**: P8 audit/RNF/concurrency/performance.
- **Depends on**: B8.1.
- **Dependency Type**: Hard.
- **Layer**: Test/Performance.
- **Task Type**: Test.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: qa-engineer.
- **Estimate**: 12h.
- **Physical test paths**:
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclAuditTransactionIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/EveryoneAuditRollbackIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclAuditIdempotencyIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclAuditRetentionIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclPerformanceIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclMigrationRollbackIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/ConcurrencyIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/AclSecuritySweepIT.java`
  - `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/schema/SchemaAlignmentTest.java`
- **Technical enforcement**: SEC-24..27; RNF-01..20; p95 <=500ms, timeout 750ms, 5 warmups+30 runs, 1000 candidates, no cache; PostgreSQL 16; migration rollback/compensação; concurrency no partial/500/bypass; no PII.
- **Failure mode**: audit failure partial, performance regression, migration drift or concurrency corruption.
- **BDD acceptance**:
  - **Success**: Given failure injection/performance/concurrency scenarios, When suite runs, Then RNF and SEC evidence pass.
  - **Failure**: Given p95 >500ms, timeout, FK drift or partial replace, When gate evaluates, Then 503/fail-closed and rollout blocked.
  - **Edge**: Given two concurrent replace-all requests, When serialized, Then last valid set wins without corruption; audit/revision remain consistent.
- **TDD microtasks**:
  - [x] `MT-B8.2-01` criar SEC-24..27 audit transaction/idempotency/retention tests.
  - [x] `MT-B8.2-02` criar RNF performance tests with deterministic dataset and p95/timeout.
  - [x] `MT-B8.2-03` criar migration rollback/compensation and SchemaAlignment tests.
  - [x] `MT-B8.2-04` criar concurrency/security/anti-PII sweep tests.
  - [x] `MT-B8.2-05` executar suite completa, collect metrics and fail on any regression.
    - Fechado na **rodada de correção pós-review** (C1/C2/C3/Y1/Y2/G1): `clean install -Pintegration` → **1415 testes (850 surefire + 565 failsafe), 0/0/0, 0 skips**, ambos derivados do `tests=` dos `TEST-*.xml`; p50/p95/max **emitidos** por entrada (`stdout` + `target/p95-probe.csv`); headline do SEC-24 provado por mutação (M6/M7/M7') com **identidade byte-a-byte** restaurada; `ConcurrencyIT` **10/10** sem flake; D-1 registrado como `TD-ACL-EVERYONE-REVOKE-DERIVADOR` (**P2**). Evidência: `evidence/p8/b82-rnf-sec24-27.md` (§10 preserva as afirmações retiradas).
- **Stop gate G8B**: RNF-01..20/SEC-24..27 verdes.
- [ ] Aprovação explícita para B8.3 permanece separada.

#### B8.3 — H1/H3/H4/H5, Chrome DevTools, frontend e cleanup

- **Mapped from PLAN**: P8 harness H1/H3/H4/H5.
- **Depends on**: B8.2.
- **Dependency Type**: Hard.
- **Layer**: Harness/UX.
- **Task Type**: Test.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: qa-engineer.
- **Estimate**: 16h.
- **Physical paths/evidence**:
  - `docker/docker-compose-postgresql.yml`
  - `frontend/src/modules/acl/**/*.spec.ts`
  - `frontend/src/modules/folders/**/*.spec.ts`
  - `frontend/src/modules/documents/**/*.spec.ts`
  - `.spec/backend/acl-secure-by-default/harness/REPORT.md`
  - `.spec/backend/acl-secure-by-default/harness/screenshots/`
  - `.spec/backend/acl-secure-by-default/harness/network/`
  - `.spec/backend/acl-secure-by-default/harness/console/`
- **Technical enforcement**: H1 suite completa; H3 DB wipe + recadastro/ACL smoke via UI; H4 telas/regras/lógica/performance; H5 Brain e cleanup; screenshots 1280x800 e 375x800; Network sem `/api/api/`/4xx/5xx inesperado; Console zero errors/warnings; i18n pt-BR/en-US; semantic UI.
- **Failure mode**: browser contract, null payload, warning/i18n, responsive ou process leak can survive unit/IT.
- **BDD acceptance**:
  - **Success**: Given clean DB and real backend/frontend, When admin/member/DRAFT flow runs, Then UI, Network, Console, screenshots and i18n are green.
  - **Failure**: Given route 4xx/5xx, console error/warn, white screen, missing i18n or process leak, When harness ends, Then P8 fails and no process remains.
  - **Edge**: Given null/undefined ACL response or EVERYONE warning, When UI loads, Then safe translated state and explicit warning appear.
- **TDD microtasks** (estado consolidado em 2026-09-27, review `fullstack-code-reviewer` — a execução foi **aprovada**, apenas a trilha de fechamento foi retificada; ver `harness/REPORT.md`):
  - [x] `MT-B8.3-01` executar H1 backend + frontend suite e arquivar reports. — ✅ backend 1415 (850 surefire + 565 failsafe) 0/0/0; frontend 710/710 em 91 arquivos; build exit 0. `npm run lint` **não executável** (eslint fora de `devDependencies`) → `TD-ACL-B73-01` / P3-03, declarado.
  - [x] `MT-B8.3-02` executar H3 wipe/recreate, subir backend/frontend e validar 12-step adapted flow. — ✅ 16/16, 1 passo ADAPTADO justificado. **Ressalva de evidência declarada (C4.5)**: a contagem de migrations do banco de dev **não tem artefato**; o único "24 migrations" provado é o do Testcontainer do H1. Evidência em `harness/wipe-evidence-gap-2026-09-27.txt`.
  - [x] `MT-B8.3-03` executar Chrome Network/Console/Snapshot e salvar request/response artifacts sem secrets. — ✅ `/api/api/`=0, 5xx=0, 4xx=2 injetados, console 2 erros injetados + 0 warnings, 0 secrets (varredura). **Ressalva (C4.4)**: 131 req / 130 res reconciliada — 1 request sem resposta registrada, **causa não determinada**. `harness/network/req-res-reconciliation-2026-09-27.json`.
  - [x] `MT-B8.3-04` capturar screenshots 1280x800 e 375x800, validar layout/a11y/i18n. — ✅ 34 arquivos conferidos por `ls`. **Ressalva (C4.2)**: a tabela de cobertura original listava **10 arquivos inexistentes**; §5.1 foi refeita e as 10 telas navegadas-sem-captura estão listadas em §5.1.1. i18n: 672 chaves pareadas, mas `en-US` **inalcançável** na UI (P2-03 / `UX-B83-P2-11`).
  - [x] `MT-B8.3-05` executar H4 para telas, RBAC, N+1, performance, loading/empty/error. — ✅ **técnico concluído + UX avaliado com veredito emitido**. O `ux-designer` é a fonte da verdade e emitiu parecer persistido em `.spec/frontend/acl-panel/UX-PARECER-B8.3.md` (**10 P1 / 12 P2 / 5 P3**, 4 gaps de pulso, **12 regras de UX** prontas para inserção). **NÃO** é "UX OK": o parecer **contestou** o §7.1 do relatório, que chamava o tratamento de erro de "comportamento exemplar" — retração em `REPORT.md` §7.1.1 (C4.1) apontando `UX-B83-P1-01..04`. 1 P1 promovido a bug (`acl-escape-nested-trap`). 2 gaps de UX do próprio harness (anti-oracle sem prova de UI = `UX-B83-P1-10`; estado mais denso nunca capturado em 375 = `UX-B83-P2-12`).
  - [x] `MT-B8.3-06` registrar P1/P2/P3 improvements sem misturar com implementation batch. — ✅ 1 P1 → `.spec/bugs/acl-seed-tenant-no-root/` — **✅ CORRIGIDO** no batch `acl-seed-tenant-no-root-fix` (2026-09-27, BE-01 migration `V20260927001__converge_tenant_roots` + BE-04 provimento transacional em `CompanyServiceImpl.create` + BE-02 `TenantRootProvisioningGateIT`; 24 → 25 migrations; `RootClosed` intacto); P2/P3 → `.spec/tech-debts/acl-secure-by-default/`; débitos de UX (10 P1/12 P2/5 P3) → mesmo `TASKS.md` de tech-debts. **Nada implementado neste batch** (B8.3 é de verificação; o `git status` do B8.3 toca só `.spec/` — o P1 foi corrigido depois, no batch `acl-seed-tenant-no-root-fix`).
  - [x] `MT-B8.3-07` executar H5 cleanup, confirmar :8080/:5173 livres e brain_store de lições. — ✅ com ressalvas: (a) **incidente `pkill -f`** → `TD-ACL-HARNESS-PKILL` aberto, regra nova já em `harness-continuous.md` H5.1 (arquivo **não** editado por esta retificação); (b) `:8080`/`:5173` são do `hive`, **intocados**, hoje novamente **ocupados** por PIDs novos — causa do encerramento durante o batch **desconhecida**, declarada em `harness/port-evidence-2026-09-27.txt`; (c) `brain_store` das 4 notas executado no fim do B8.3, mas a **reconfirmação em 2026-09-27 não foi possível** (MCP 410 de novo) — limitação declarada em `harness/brain-pending-b83.md`.
- **Stop gate G8C**: H1/H3/H4/H5 verdes; nenhum processo órfão do Atlas ECM. — ✅ **VERDE**, com as ressalvas acima declaradas (nenhuma delas é falha de execução; são lacunas de evidência e um incidente de processo de outro projeto).
- [ ] Aprovação explícita para P9 permanece separada. — **INTOCADA por esta retificação** (critério do review): nenhum item aqui clicou, dispensou ou condicionou esse gate.

### P9 — Release Candidate e Readiness

#### B9.1 — Fechar bundle e manifesto de artefacts

- **Mapped from PLAN**: P9/G9; build/verification bundle fechado.
- **Depends on**: B8.3.
- **Dependency Type**: Hard.
- **Layer**: Release/Data.
- **Task Type**: Release.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: developer-engineer.
- **Estimate**: 6h.
- **Physical paths/evidence**:
  - `backend/pom.xml`
  - `backend/bootstrap/pom.xml`
  - `backend/access-control/dbupdate/src/main/resources/db/migration/access-control/`
  - `backend/document/dbupdate/src/main/resources/db/migration/document/`
  - `backend/bootstrap/src/main/resources/application.properties`
  - `.spec/backend/acl-secure-by-default/evidence/p9/bundle-manifest.md`
  - `.spec/backend/acl-secure-by-default/evidence/p9/version-and-order.md`
- **Technical enforcement**: bundle completo inclui code, migrations, config, tests, frontend artifacts quando aplicável; ordem `ACL-PROC < ACL-AUDIT < DOC-ROOT < ACL-REV`; nenhuma fase isolada.
- **Failure mode**: deploy de fase parcial deixa schema/gate/callers incompatíveis.
- **BDD acceptance**:
  - **Success**: Given P8 green, When manifest is generated, Then every required artifact/version/hash is present.
  - **Failure**: Given missing artifact/version/order mismatch, When bundle gate runs, Then P9 stops.
  - **Edge**: Given platform role/support release, When bundle is selected, Then no bypass-only bundle is possible.
- **TDD microtasks**:
  - [ ] `MT-B9.1-01` inventariar code/migrations/config/tests/frontend do bundle completo.
  - [ ] `MT-B9.1-02` validar checksums, versions and global order.
  - [ ] `MT-B9.1-03` validar no placeholder migration and no phase-only deploy path.
  - [ ] `MT-B9.1-04` archive bundle manifest and version evidence.
- **Stop gate G9A**: bundle manifest completo.
- [ ] Aprovação explícita para B9.2 permanece separada.

#### B9.2 — Review final e security sign-off

- **Mapped from PLAN**: P9/G9 final review.
- **Depends on**: B9.1.
- **Dependency Type**: Hard.
- **Layer**: Review/Security.
- **Task Type**: Test.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: security-engineer.
- **Estimate**: 8h.
- **Physical paths/evidence**:
  - `.spec/backend/acl-secure-by-default/SPEC.md`
  - `.spec/backend/acl-secure-by-default/PLAN.md`
  - `.spec/backend/acl-secure-by-default/TASKS.md`
  - `.agents/rules/security-standard.md`
  - `.agents/rules/backend-unit-tests.md`
  - `.agents/rules/backend-integration-tests.md`
  - `.agents/rules/db-migration-flyway.md`
  - `.agents/rules/harness-continuous.md`
  - `.spec/backend/acl-secure-by-default/evidence/p9/security-review.md`
  - `.spec/backend/acl-secure-by-default/evidence/p9/code-review.md`
- **Technical enforcement**: fullstack review after last code change; zero critical; attention resolved/justified; no PII/secrets; trace RF/RNF/SEC; reviewer must be after final change.
- **Failure mode**: approving stale diff or untraced requirement makes D0 unsafe.
- **BDD acceptance**:
  - **Success**: Given last change and evidence, When final review runs, Then zero critical/attention and all task/REQ mappings pass.
  - **Failure**: Given any critical/attention, When review ends, Then P9 blocks and developer loop restarts.
  - **Edge**: Given documentation-only change after implementation, When review scope is docs, Then code review status remains separate and no false implementation approval.
- **TDD microtasks**:
  - [ ] `MT-B9.2-01` run traceability validator RF/RNF/SEC -> task -> test.
  - [ ] `MT-B9.2-02` invoke fullstack code reviewer after final source/test change.
  - [ ] `MT-B9.2-03` invoke security-engineer checklist OWASP/API/anti-oracle/tenancy/PII.
  - [ ] `MT-B9.2-04` resolve/justify all critical and attention findings with new review loop.
  - [ ] `MT-B9.2-05` archive final review report and update code_review status.
- **Stop gate G9B**: zero critical/attention, traceability green.
- [ ] Aprovação explícita para B9.3 permanece separada.

#### B9.3 — Production readiness approval, sem deploy

- **Mapped from PLAN**: P9/G9 readiness; D0–D4 remain separate.
- **Depends on**: B9.2.
- **Dependency Type**: Hard.
- **Layer**: Release.
- **Task Type**: Release.
- **Priority**: P0.
- **Risk Level**: High.
- **Parallelizable**: No.
- **Owner agent**: qa-engineer.
- **Estimate**: 6h.
- **Physical paths/evidence**:
  - `.spec/backend/acl-secure-by-default/evidence/p9/production-readiness.md`
  - `.spec/backend/acl-secure-by-default/evidence/p9/rollback-compensation-plan.md`
  - `docker/docker-compose-postgresql.yml`
- **Technical enforcement**: P9 only signs readiness; no migration, no deploy, no flag removal; rollback pre-traffic=snapshot, post-traffic=compensation; D0 starts only with explicit approval.
- **Failure mode**: P9 accidentally deploys phase or treats D0 approval as implicit.
- **BDD acceptance**:
  - **Success**: Given P9 green and rollback plan, When readiness is signed, Then D0 may be requested.
  - **Failure**: Given missing owner/topology/snapshot/compensation/metrics, When readiness is evaluated, Then D0 blocked.
  - **Edge**: Given traffic already started, When rollback needed, Then only approved compensation is allowed; never `enabled=false`.
- **TDD microtasks**:
  - [ ] `MT-B9.3-01` confirm final suite, review, H1/H3/H4/H5 and evidence.
  - [ ] `MT-B9.3-02` confirm production topology, owners, freeze, maintenance/drain and incident channel.
  - [ ] `MT-B9.3-03` confirm snapshot/restore/compensation and no-flag-removal policy.
  - [ ] `MT-B9.3-04` sign readiness report; do not execute D0.
- **Stop gate G9C**: production-ready approval; D0 remains separate.
- [ ] D0–D4 execution authorization remains separate.

## 8. Production Deployment D0–D4 (Separate, Not Counted in 30 Batches)

These gates are operational, not build/verification phases. They require explicit release approval and never chain automatically.

### D0 — Prepare

- **Physical evidence**: `.spec/backend/acl-secure-by-default/evidence/d0/prepare.md`.
- **Owner**: qa-engineer + developer-engineer + security-engineer.
- **BDD success**: bundle, owners, topology, window, incident channel, freeze and maintenance/drain approved.
- **BDD failure**: any missing item blocks D0.
- **BDD edge**: write freeze is active before snapshot.
- [ ] `MT-D0-01` approve complete bundle and window.
- [ ] `MT-D0-02` confirm backend/frontend dependency topology and owners.
- [ ] `MT-D0-03` activate ACL write freeze and maintenance/drain.
- [ ] `MT-D0-04` record incident channel and explicit D0 approval.

**Stop gate G10A**: D0 green; D1 not started automatically.

### D1 — Protect

- **Physical evidence**: `.spec/backend/acl-secure-by-default/evidence/d1/protect.md`.
- **Owner**: developer-engineer + qa-engineer.
- **BDD success**: immediate snapshot, restore test, pre-inventory and human root repair green.
- **BDD failure**: root without MANAGE, ambiguous seed/EVERYONE, failed restore blocks D2.
- **BDD edge**: snapshot is tested before migration and no PII is exported.
- [ ] `MT-D1-01` create immediate snapshot.
- [ ] `MT-D1-02` restore snapshot in isolated DB and compare checksums.
- [ ] `MT-D1-03` capture pre-inventory roots/grants/memberships/groups/users.
- [ ] `MT-D1-04` perform authorized human root repair and block ambiguities.

**Stop gate G10B**: D1 green; D2 not started automatically.

### D2 — Apply

- **Physical paths**: `backend/access-control/dbupdate/src/main/resources/db/migration/access-control/` and `backend/document/dbupdate/src/main/resources/db/migration/document/`; real versions from B0.2.
- **Owner**: developer-engineer.
- **BDD success**: apply order `ACL-PROC < ACL-AUDIT < DOC-ROOT < ACL-REV`, then deploy complete fail-closed bundle.
- **BDD failure**: any migration/schema/config failure stops before D3; no partial phase release.
- **BDD edge**: ACL-AUDIT tables/FK exist before any ACL write endpoint is available.
- [ ] `MT-D2-01` apply ACL-PROC and validate schema/provenance.
- [ ] `MT-D2-02` apply ACL-AUDIT and validate tables/FK/indices.
- [ ] `MT-D2-03` apply DOC-ROOT in document/dbupdate and validate folders only.
- [ ] `MT-D2-04` apply ACL-REV, deploy complete bundle, verify readiness true and no phase-only artifact.

**Stop gate G10C**: D2 green; D3 not started automatically.

### D3 — Validate

- **Physical evidence**: `.spec/backend/acl-secure-by-default/evidence/d3/validate.md`.
- **Owner**: qa-engineer + security-engineer.
- **BDD success**: synthetic admin/member/DRAFT smoke, list total/budget/snapshot, audit success/rejection, roots/MANAGE, zero legacy seed green.
- **BDD failure**: any 4xx unexpected, 5xx, audit mismatch, root without MANAGE, snapshot failure or console/network issue blocks D4.
- **BDD edge**: EVERYONE requires explicit confirmation and warning/audit; no implicit exposure.
- [ ] `MT-D3-01` smoke synthetic admin/member/DRAFT.
- [ ] `MT-D3-02` validate list/tree/detail total, windows, p95, timeout and snapshot.
- [ ] `MT-D3-03` validate audit success/rejection/idempotency and no PII.
- [ ] `MT-D3-04` inspect roots/MANAGE, seed zero, Network/Console/metrics/readiness.

**Stop gate G10D**: D3 green; D4 not started automatically.

### D4 — Reopen, monitor and schedule next-release flag removal

- **Physical evidence**: `.spec/backend/acl-secure-by-default/evidence/d4/reopen.md`.
- **Owner**: qa-engineer + security-engineer + developer-engineer.
- **BDD success**: traffic reopens only when all gates green; monitor unexpected deny, lockout, 404 cross-tenant, 409/500, query/window/grants/memberships.
- **BDD failure**: after traffic, rollback only by approved compensation; `enabled=false` never used.
- **BDD edge**: flag removal is prepared as a separate next-release change only after D4 observation is green; no same-release silent removal.
- [ ] `MT-D4-01` reopen traffic only with explicit approval.
- [ ] `MT-D4-02` monitor deny/lockout/404/409/500/query/window/grants/memberships.
- [ ] `MT-D4-03` decide compensation before/after traffic using snapshot vs approved compensation.
- [ ] `MT-D4-04` create next-release flag-removal change only after D4 green; do not deploy it here.

**Stop gate G10E**: D4 green; feature rollout complete; future flag removal remains separately reviewed.

## 9. Coverage Validation Against tasks-gate

Static self-review result: **10/10**. Residual documentary gaps: 0. Execution gaps remain expected and are explicitly blocked by P0/P9 gates.

- [ ] All PLAN batches represented as 30 explicit P0–P9 batches.
- [ ] Every batch has priority, risk, type, dependency, owner, physical paths and stop gate.
- [ ] Every batch has Success, Failure and Edge BDD acceptance.
- [ ] Test/characterization is listed before implementation in every batch.
- [ ] Every microtask is atomic target <=2h.
- [ ] Mermaid graph contains all 30 batch IDs, no cycles and no orphan downstream tasks.
- [ ] P0 contains B0.1, B0.2, B0.3 and B0.4 with nominal 14 paths.
- [ ] D0–D4 are separate production gates and not counted in 30 batches.
- [ ] RF/RNF/SEC traceability matrix covers every normative ID.
- [ ] Global preflight, harness, security, migration, process cleanup and Brain gates are present.

## 10. Dependency and Stop-Gate Summary

| Gate | Phase | Required evidence | Blocks |
|---|---|---|---|
| G0A | B0.1 | suite baseline green | B0.2+ |
| G0B | B0.2 | restore/version/inventory green | B0.3+ |
| G0C | B0.3 | topology/freeze/users green | B0.4+ |
| G0D | B0.4 | 14 ITs green/no skip | P1+ |
| G1A/G1B/G1C | P1 | provenance/schema/audit transaction | P2+ |
| G2A/G2B/G2C | P2 | DOC-ROOT/ACL-REV/compensation | P3+ |
| G3A/G3B/G3C | P3 | fail-closed/no-op/flag lifecycle | P4+ |
| G4A/G4B | P4 | root atomic/no implicit root | P5+ |
| G5A/G5B/G5C | P5 | exact API/load/require/chain | P6+ |
| G6A/G6B/G6C | P6 | application/controllers/events | P7+ |
| G7A/G7B/G7C | P7 | exact total/snapshot/frontend | P8+ |
| G8A/G8B/G8C | P8 | SEC/RNF/harness | P9+ |
| G9A/G9B/G9C | P9 | bundle/review/readiness | D0 |
| G10A–G10E | D0–D4 | production lifecycle | rollout close |

## 11. Traceability Matrix — RF-SEC

| RF | Tasks | Primary tests/evidence |
|---|---|---|
| RF-SEC-01 | B5.2, B6.2, B7.1, B8.1 | `NoReadAccessIT`, capabilities contract, anti-oracle |
| RF-SEC-02 | B5.2, B6.2, B7.1 | `AntiOracleResponseIT`, `DeniedResponseProjectionIT` |
| RF-SEC-03 | B3.1, B5.2, B6.2, B8.1 | `ContentGateSweepIT`, `L1EnforcementIT` |
| RF-SEC-04 | B3.2, B5.2, B5.3, B6.3 | `TenantIsolationACLIT`, `AclNPlusOneIT` |
| RF-SEC-05 | B5.2, B6.1, B6.2 | `SubjectTenantIT`, canonical subject validation |
| RF-SEC-06 | B4.1, B4.2, B6.1, B6.2 | `EveryOneOptInIT`, `EveryoneAuditRollbackIT` |
| RF-SEC-07 | B2.1, B4.1, B4.2, B8.1 | `RootClosedIT`, `RegistrationControllerIT` |
| RF-SEC-08 | B5.2, B7.1, B8.1 | `DraftNoInheritanceIT` |
| RF-SEC-09 | B7.1, B7.2, B8.1 | `AclPageProjectionIT`, `AclPerformanceIT` |
| RF-SEC-10 | B5.3, B7.1, B8.1 | `AclBatchLimitIT`, `AclPerformanceIT` |
| RF-SEC-11 | B5.3, B7.1, B8.1 | `AclNPlusOneIT` |
| RF-SEC-12 | B5.3, B6.2 | `InheritanceBoundaryIT` |
| RF-SEC-13 | B6.1, B6.2 | `NodePermissionIT`, inheritance contract |
| RF-SEC-14 | B6.1, B8.2 | `ConcurrencyIT` |
| RF-SEC-15 | B6.1, B6.2 | `LastManageGuardIT` |
| RF-SEC-16 | B5.2, B6.3, B8.1 | `MembershipRevocationIT`, `GroupMemberRemovedIT` |
| RF-SEC-17 | B6.3, B8.1 | dormant grant/reactivation IT |
| RF-SEC-18 | B6.3, B8.1 | `GroupMemberRemovedIT`, `RevocationRedeliveryIT` |
| RF-SEC-19 | B3.3, B6.2, B7.3, B8.2 | `DeniedResponseProjectionIT`, anti-PII sweep |
| RF-SEC-20 | B3.1, B3.2, B3.3, B8.1 | `AclDefaultDenyIT`, `AclRolloutReadinessIT` |
| RF-SEC-21 | B1.1, B2.2, B2.3, B8.1 | `AclMigrationReversalIT` |
| RF-SEC-22 | B5.1, B6.2, B8.1 | `ContentGateSweepIT` |
| RF-SEC-23 | B9.1, B9.2, B9.3, D0–D4 | `AclRolloutReadinessIT`, production evidence |
| RF-SEC-24 | B1.2, B1.3, B6.1, B8.2 | `AclAuditTransactionIT` |
| RF-SEC-25 | B6.1, B6.2, B8.2 | `EveryOneOptInIT`, `EveryoneAuditRollbackIT` |
| RF-SEC-26 | B1.3, B6.1, B8.2 | `AclAuditIdempotencyIT` |
| RF-SEC-27 | B1.2, B1.3, B8.2 | `AclAuditRetentionIT` |

## 12. Traceability Matrix — RNF

| RNF | Tasks | Primary tests/evidence |
|---|---|---|
| RNF-01 | B3.1, B3.2, B3.3 | `AclDefaultDenyIT` |
| RNF-02 | B1.3, B2.2, B4.1, B6.1 | transaction/rollback ITs |
| RNF-03 | B6.1, B8.2 | `ConcurrencyIT` |
| RNF-04 | B5.3, B7.1, B8.2 | `AclBatchLimitIT`, `AclNPlusOneIT` |
| RNF-05 | B7.1, B7.2, B8.2 | `AclPerformanceIT` |
| RNF-06 | B3.2, B5.2, B6.2 | `TenantIsolationACLIT`, platform isolation |
| RNF-07 | B6.2, B7.3 | HTTP/frontend validation tests |
| RNF-08 | B1.1, B2.1, B2.2, B5.3 | migration/query parameterized tests |
| RNF-09 | B1.2, B1.3, B6.1, B8.2 | audit action matrix and anti-PII |
| RNF-10 | B6.3, B8.2 | `RevocationRedeliveryIT`, `processed_event` |
| RNF-11 | B0.2, B1.1, B2.1, B2.2 | Flyway validate/history/SchemaAlignmentTest |
| RNF-12 | B0.1, B8.1, B8.2 | JUnit/PostgreSQL/MockMvc evidence |
| RNF-13 | B7.1, B7.2, B8.2 | metrics windows/budget/revision |
| RNF-14 | B6.2, B7.3, B8.3 | route/HTTP/Network contract |
| RNF-15 | B2.3, B9.1, B9.3, D1–D4 | snapshot/compensation/rollout evidence |
| RNF-16 | B1.1, B7.2, B8.2 | `AclSnapshotConsistencyIT`, TTL tests |
| RNF-17 | B1.3, B6.1, B8.2 | `AclAuditTransactionIT` |
| RNF-18 | B1.2, B2.1, B2.2, B8.2 | `AclAuditSchemaIT`, `SchemaAlignmentTest` |
| RNF-19 | B1.2, B1.3, B6.2, B8.2 | audit/log anti-PII tests |
| RNF-20 | B1.2, B6.2 | no fifth public ACL operation/API |

## 13. Traceability Matrix — SEC

| SEC | Tasks | Primary test |
|---|---|---|
| SEC-01 | B5.2, B6.2 | `NoReadAccessIT` |
| SEC-02 | B5.2, B6.2 | `AntiOracleResponseIT` |
| SEC-03 | B5.2, B6.2 | `ContentGateSweepIT` |
| SEC-04 | B5.2, B6.3 | `L1EnforcementIT`, `TenantIsolationACLIT` |
| SEC-05 | B5.2, B6.1 | `SubjectTenantIT` |
| SEC-06 | B4.1, B6.1, B6.2 | `EveryOneOptInIT` |
| SEC-07 | B2.1, B4.1, B4.2 | `RootClosedIT` |
| SEC-08 | B5.2, B7.1 | `DraftNoInheritanceIT` |
| SEC-09 | B7.1, B7.2 | `AclPageProjectionIT` |
| SEC-10 | B5.3, B7.1 | `AclBatchLimitIT` |
| SEC-11 | B5.3, B7.1 | `AclNPlusOneIT` |
| SEC-12 | B5.3 | `InheritanceBoundaryIT` |
| SEC-13 | B6.1 | `NodePermissionIT` |
| SEC-14 | B6.1, B8.2 | `ConcurrencyIT` |
| SEC-15 | B6.1, B6.2 | `LastManageGuardIT` |
| SEC-16 | B5.2, B6.3 | `MembershipRevocationIT` |
| SEC-17 | B6.3 | `GroupMemberRemovedIT` |
| SEC-18 | B6.3 | `RevocationRedeliveryIT` |
| SEC-19 | B6.2, B7.3, B8.2 | `DeniedResponseProjectionIT` |
| SEC-20 | B3.1, B3.2 | `AclDefaultDenyIT` |
| SEC-21 | B1.1, B2.2, B2.3 | `AclMigrationReversalIT` |
| SEC-22 | B6.2, B9.1 | `ContentGateSweepIT`, route manifest |
| SEC-23 | B3.3, B9.1, B9.3 | `AclRolloutReadinessIT` |
| SEC-24 | B1.2, B1.3, B6.1 | `AclAuditTransactionIT` |
| SEC-25 | B6.1, B6.2 | `EveryoneAuditRollbackIT` |
| SEC-26 | B1.3, B6.1 | `AclAuditIdempotencyIT` |
| SEC-27 | B1.2, B8.2 | `AclAuditRetentionIT` |

## 14. Definition of Done Global

- [ ] B0.1–B0.4 concluídos antes de qualquer implementação.
- [ ] Baseline e restore comprovados em banco PostgreSQL 16 real.
- [ ] 14 ITs nominais adaptados e verdes sem skip.
- [ ] Todas as migrations reais obey version order e bounded-context ownership.
- [ ] `acl_audit_operation` + `acl_audit_event` possuem FK composta, uniques, checks, indices e retenção.
- [ ] Manifest possui lifecycle completo, compensação e ambiguidade abortando.
- [ ] Root seeder é atômico/idempotente, sem EVERYONE, sem criação read-path.
- [ ] `AclGate` public API tem exatamente `load`, `require`, `resolvePage`, `filter`.
- [ ] Membership ACTIVE é consultado por request; eventos não são authority.
- [ ] HTTP ADR-018, capabilities, fingerprint e idempotency matrix implementados.
- [ ] List/tree/detail/total/DRAFT usam windows <=100, max 10/1000, p95 <=500ms, timeout 750ms.
- [ ] `grantRevision` snapshot tem TTL 15min e falha fechado.
- [ ] Frontend tem null/undefined defense, EVERYONE warning e i18n pt-BR/en-US.
- [ ] SEC-01..27 e RNF-01..20 possuem evidências e zero skips.
- [ ] H1, H3, H4, H5 verdes; screenshots/Network/Console/responsive/i18n arquivados.
- [ ] `fullstack-code-reviewer` invocado após última alteração de código; zero crítico e atenção resolvida/justificada.
- [ ] Brain lessons/session summary armazenados.
- [ ] Processo :8080/:5173 encerrado e portas livres.
- [ ] D0–D4 executados como gates separados; D4 verde antes de preparar remoção de flag no próximo release.
- [ ] Nenhum checkbox marcado sem evidência anexada.

## 15. Residual Execution Gaps

Nenhum gap documental residual contra `tasks-gate`. gaps de execução permanecem intencionais e bloqueiam fases:

- [ ] Baseline B0.1 ainda não executado nesta revisão documental.
- [ ] Restore e inventário/version check B0.2 ainda não executados.
- [ ] Topologia/freeze/usuários sintéticos B0.3 ainda não aprovados.
- [ ] 14 ITs B0.4 ainda não adaptados nesta revisão.
- [ ] Migrações reais ACL-PROC/ACL-AUDIT/DOC-ROOT/ACL-REV ainda não criadas; criação bloqueada até B0.2.
- [ ] Harness H1/H3/H4/H5 e code review de implementação ainda não executados; esta revisão somente gera backlog.
- [ ] D0–D4 ainda não iniciados; producción exige aprovação separada.
