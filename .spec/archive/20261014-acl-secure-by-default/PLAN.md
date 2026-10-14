# Implementation Plan: ACL Secure-by-Default + Clean Code Refactor

> **Feature**: `acl-secure-by-default`
> **Status**: `Ready for TASKS generation` — decisão humana Opção A em 2026-09-23; proposal/spec/plan gates passaram; TASKS não gerado e pendente de autorização
> **Target SPEC**: `.spec/backend/acl-secure-by-default/SPEC.md`
> **Source PROPOSAL**: `.spec/backend/acl-secure-by-default/PROPOSAL.md`
> **Plan owner**: developer-engineer quando houver autorização de execução
> **Governance owner**: orchestrator
> **Execution mode**: este artifact é somente plano. Não há código, migration, frontend ou `TASKS.md` alterado; `workflow-state.json` registra Planning/Ready for TASKS generation.
> **Critical rule**: P0–P8 são build/verification. D0–D4 são production deployment/post-release. Fases de build não são aplicadas isoladamente em produção.

---

## 1. Governance and Context

### 1.1 Aprovação

A decisão humana de 2026-09-23 aprova escopo e decisões abaixo. O PROPOSAL e a SPEC mantêm metadata de aprovação. O PLAN não declara implementação.

`workflow-state.json` foi reconciliado anteriormente: `current_feature=acl-secure-by-default`, fase `Planning`, artifacts apontando para estes três arquivos e feature `planned` com progresso 40. O contrato de audit desta revisão não muda esse status. Governance documental está `Ready for TASKS generation`; `tasks=not_generated_pending_user_authorization`. Próximo passo exige autorização humana explícita para gerar TASKS. P0 continua futuro e não foi executado.

### 1.2 Objetivo

Entregar default-deny real, roots fechadas, membership verificada por request, `EVERYONE` opt-in, total exato, gate único, rollout fail-closed e bundle de produção seguro. Nenhuma mudança de código é feita nesta revisão.

### 1.3 Decisões normativas

- `GroupMemberRemoved` preserva grants diretos e não revoga acesso por si.
- `CompanyMembershipRemoved` e `CompanyMembershipBlocked` negam no request seguinte e enquanto status não for `ACTIVE`; status é consultado em cada request. Grants são retidos como dormentes, sem purge automático; purge futuro é procedimento separado e auditado.
- Kill-switch false falha startup/readiness ou nega; nunca libera L2. Snapshot antes de tráfego e compensação depois.
- Produção não recebe fases P1–P8 deste plano isoladamente; `P1–P8` em referências de rotas indica somente o bundle histórico de endpoints E1, não fases deste plano.
- Contrato canônico de capabilities: cada grant usa `permissions` cumulativo, por exemplo `{"permissions":["READ","WRITE","DELETE","MANAGE"]}`. `level`/booleanos não são entradas aceitas. `permissions:["WRITE"]`, `level:"WRITE"` isolado ou `write:true` sem `read=true` retornam 422 e não persistem; capabilities `["READ","WRITE"]` são normalizados como READ+WRITE/`level=WRITE`.
- Over-fetch/CTE: janelas <=100, máximo 10 janelas/1.000 candidatos. Performance usa PostgreSQL 16 sem cache, 1.000 candidatos, 5 aquecimentos + 30 execuções, p95 <=500 ms e timeout 750 ms; estouro falha fechado sem parcial.
- `grantRevision` nasce na transação que persiste grant change, é persistido no snapshot do access-control, expira em 15 minutos e nunca vem do cliente; mudança/expiração falha fechado.
- Root e MANAGE são provisionados em transação única/idempotente. Root sem MANAGE bloqueia rollout e exige reparo humano auditado. GET/list/tree não criam root; `loadOrCreateRootRead` proibido.
- Manifest `grant_id` é snapshot lógico sem FK para `node_grant`, com estados `CAPTURED`, `REVOKED`, `RESTORED`, `COMPENSATED`, `CONFLICT`, `AMBIGUOUS`, `RETENTION`; delete, restore, compensação, conflito, ambiguidade e retenção são testados.
- EVERYONE sempre opt-in no mesmo PUT, com `confirmPublicExposure=true`, warning estruturado, `granted_by` = `app_user.id` do ator resolvido de `actor_company_user_id` na mesma transação, `grant_origin=MANUAL`, audit de sucesso/rejeição e negative tests; manual só preservado com origem/ator confirmados; ambíguos bloqueiam. Nenhuma quinta operação pública. Ator de negócio é `company_user`; `granted_by` é provenance `app_user` (ADR-019 §1).
- 14 ITs legados nominalmente inventariados em §4/B0.4 e adaptados antes de enforcement, sem skips.
- HTTP ACL ADR-018: 400 parse/tipo/formato/estrutura; 401 auth; 404 recurso/contexto/cross-tenant/sem READ; 403 L1 ou nível superior após READ; 422 semântica ACL e confirmação EVERYONE; 409 estado/idempotência; 503 disponibilidade. Precedência 400 → 401 → 404 → 403 → 422 → 409 → 503; 406 nunca é ACL.
- API pública exatamente `load`, `require`, `resolvePage`, `filter`.
- Opção A: migration lógica futura `ACL-AUDIT` cria `acl_audit_operation` e `acl_audit_event` em `access-control/dbupdate`; `AclAuditService`/port é contrato interno. `SUCCESS` usa mesma transação para operation/events/replace-set; `REJECTED` usa transação audit-only; `FAILED` causa rollback total, zero rows e 503, com log secundário best-effort sem efeito de autorização. Retenção padrão 7 anos, sem purge automático; E9 futuro consumirá/expandirá.
- `folders.inherit_permissions` é owned por `document/dbupdate`; migration DOC-ROOT existe somente em `backend/document/dbupdate/src/main/resources/db/migration/document/`. Access-control nunca altera `folders`. Flyway locations e version check impõem ordem `ACL-PROC < ACL-AUDIT < DOC-ROOT < ACL-REV`.
- P0 inclui suite, frontend aplicável, Flyway validate/history, restore, roots, usuários sintéticos, freeze e topologia.
- Version check é obrigatório; não existe placeholder de migration.
- Build/verification e production deployment são separados; nenhum TASKS agora.

### 1.4 Premissas e limites

1. Flyway é único dono do schema; `ddl-auto=none` permanece.
2. `company_id` é obrigatório em toda query ACL, recurso, sujeito, membership, listagem, evento e auditoria.
3. `document` valida recurso/path/estado; `access-control` consome contratos, nunca `document/impl`.
4. Unit usa JUnit 5/Mockito/AssertJ; IT usa PostgreSQL 16 Testcontainers/MockMvc.
5. Nenhuma alteração de migration aplicada é feita.
6. Nenhum batch inicia outro batch sem stop gate e nova delegação/aprovação.
7. Se o baseline falhar, registrar tech debt e bloquear o batch; não tolerar skip.
8. Se qualquer root sem MANAGE, origem ambígua, budget incompatível ou snapshot inconsistente aparecer, fail closed.

### 1.5 Desvios aceitos

Desvios assumidos conscientemente entre o contrato ideal e a implementação entregue. Nenhum marca fase como concluída, nenhum dispensa stop gate e nenhum sobrevive ao fim da execução da fase que o originou.

| ID | Desvio | Onde fica | Condição de saída |
|---|---|---|---|
| DEV-01 | Bridge do DTO interno legado, declarado `AclPayloadContract.LEGACY_INTERNAL_DTO`, normalizando `level` em capabilities cumulativas antes de delegar ao serviço de aplicação | B6.1, `NodeGrantServiceImpl` | Até B6.2, quando DTOs de `web/internal` usarem `permissions` canônico |
| DEV-02 | Guardrail de último `MANAGE` responde 409 `LAST_MANAGE_REQUIRED` dentro do lock sem reservar `(company_id,idempotency_key)` e sem gravar operation/event | B6.1, `requireLastManage` | Até B6.2; auditoria de 409 de estado exige SDD próprio |
| DEV-03 | `setInheritance` fora do contrato de escrita B6.1, porque `folders.inherit_permissions` é agregado de `document` e `GRANT_INHERITANCE` não tem child subject normativo | B6.1, `NodeGrantServiceImpl` | Até existir subject normativo para `GRANT_INHERITANCE` em SDD próprio |
| DEV-04 | Falha de infraestrutura causa rollback integral, 503 genérico, zero rows locais e log secundário `FAILED` best-effort sem efeito autorizativo | B6.1, `AclAuditServiceImpl` | Permanente nesta entrega |
| DEV-05 | `AclGate` expõe exatamente 4 operações (`load`, `require`, `resolvePage`, `filter`), sem sinônimos | B5.1/B6.1, superfície congelada | Permanente; nova operação exige SPEC |

## 2. Technical Strategy

### 2.1 Gate

`AclGate` expõe somente `load`, `require`, `resolvePage`, `filter`. O pipeline é `load -> require -> filter`. `AclChainBuilder` monta cadeia nearest-first, ancestrais, subjects e lotes uma única vez. Detalhes internos podem existir, mas não são APIs públicas alternativas.

### 2.2 Membership

O request carrega company context e consulta membership ACTIVE. Eventos de membership processam manutenção em background, mas não são authority; a auditoria ACL-local da Opção A é gravada transacionalmente pelo serviço de aplicação, não por consumidor assíncrono. `GroupMemberRemoved` não executa revoke de grant direto. Membership removed/blocked retém grants dormentes; não há purge automático nesta entrega. `GroupDeleted` invalida sujeito grupo, sem apagar grants diretos de usuários.

### 2.3 Fail-closed

`atlas.acl.enforcement.enabled`, se temporariamente mantido, tem default `true`. `false` não é rollback: falha startup/readiness ou nega. Propriedade ausente, inválida, catálogo desconhecido, repository indisponível ou snapshot inconsistente não libera conteúdo. Remoção da flag é mudança posterior, após release verde, nunca precedida por bypass silencioso.

### 2.4 Over-fetch e total

CTE seleciona candidatos por company, estado, filtro, path e ordenação determinística. ACL é resolvida em lote. Cada janela e `IN` têm <=100 IDs. Máximo de 10 janelas/1.000 candidatos. Dataset de performance: PostgreSQL 16 sem cache, 1.000 candidatos, page size 100, 5 aquecimentos + 30 execuções medidas, p95 <=500ms e timeout rígido 750ms. A 11ª janela, timeout ou p95 acima do budget falha fechado, sem content/total parcial, 503 genérico e métrica.

Cursor entre páginas contém snapshot lógico: company, hash do filtro, última chave determinística e `grantRevision`. Revisão é monotônica tenant-scoped, incrementada na transação de alteração do grant e persistida no armazenamento de snapshot do access-control por 15 minutos. Cliente não fornece revisão. Mudança ou expiração gera `ACL_SNAPSHOT_CHANGED` e não mistura estados.

### 2.5 Root e EVERYONE

Root só nasce por onboarding/seeder explícito. Root, fechamento e grants MANAGE são gravados em uma única transação com chave de idempotência; retry não duplica. GET/list/tree não criam root. `loadOrCreateRootRead` não pode existir. Root sem MANAGE bloqueia rollout e exige reparo humano auditado.

EVERYONE só por PUT existente com MANAGE e `confirmPublicExposure=true`; flag ausente/null/falsa retorna 422 sem persistência e rejection audit. Sucesso inclui `warnings[].code=EVERYONE_PUBLIC_EXPOSURE`, `grant_origin=MANUAL` e `granted_by` = `app_user.id` do ator (ADR-019 §1). Remoção de EVERYONE usa child `EVERYONE_REVOKE` também no DELETE grant endpoint, porque `chk_acl_audit_event_subject_action` recusa `GRANT_REMOVED` para `subject_type=EVERYONE` (ADR-019 §2). Negative tests cobrem flag, autorização, tenant, sujeito, retry, idempotência e falha de auditoria. Origem/ator manual confirmados são requisito para preservação; ambíguos bloqueiam.

### 2.6 Ownership e HTTP

Access-control possui `node_grant`/manifest/snapshot de revisão. Document/dbupdate possui `folders.inherit_permissions`; DOC-ROOT é a única migration da coluna/tabela e reside somente em `backend/document/dbupdate/src/main/resources/db/migration/document/`. ACL 404 é anti-oracle; 422 é semântica; 400 é sintaxe/estrutura; 406 não é ACL. ADR-018 registra a exceção; Delta Specs atualizam regras backend/security antes da implementação.

### 2.7 Auditoria ACL-local — Opção A

`AclAuditService`/port fica no contrato interno de `access-control`; adapters/entities/repositories ficam em `impl`. Não é uma quinta API pública. A migration lógica futura `ACL-AUDIT`, cujo nome físico futuro é `V{YYYYMMDD}{NNN}__create_acl_audit.sql` após P0 version check, cria duas tabelas/contratos; nenhum placeholder é reservado nesta revisão.

`acl_audit_operation` contém uma linha por operação de escrita (replace, inheritance, delete, revocation ou move): `operationId`, `idempotencyKey`, `requestFingerprint`, `actorCompanyUserId`, `companyId`, `resourceType/resourceId`, `action`, `outcome`, `occurredAt`, `correlationId`, `confirmPublicExposure`, `payloadHash` e `errorCode`. Não contém N detalhes de subjects. `action` da operation é catálogo fechado (`GRANT_REPLACE`, `GRANT_INHERITANCE`, `GRANT_DELETE`, `REVOCATION`, `MOVE_RESET`); `EVERYONE_EXPOSE` é exclusivamente `event_action` child. `outcome` é `SUCCESS`, `REJECTED` ou `FAILED`; `UNKNOWN` nunca é operation action/outcome.

`acl_audit_event` contém uma ou N linhas filhas por subject alterado: `eventId`, `operationId` + `companyId` com FK composta, `eventAction` (catálogo `GRANT_ADDED`, `GRANT_UPDATED`, `GRANT_REMOVED`, `EVERYONE_EXPOSE`, `EVERYONE_REVOKE`, `UNKNOWN`), `subjectType/subjectId`, `previousLevel/newLevel`, `outcome`, `occurredAt` e metadata mínima do subject. A operation é a fonte de `action`/aggregate; events carregam `event_action` e detalhe N. IDs são referências internas opacas; não há senha, token, email, nome, path ou payload bruto/PII.

`requestFingerprint` é SHA-256 de JSON normalizado: company/resource/action/effective payload incluídos, capabilities ordenadas, grants deduplicados e ordenados por `subjectType+subjectId`. `payloadHash` é hash do payload efetivo normalizado/redigido, sem PII/secrets. UNIQUE de operation é `(company_id, idempotency_key)` e também `(operation_id, company_id)` para a FK composta; event FK é `(operation_id, company_id)`. Índices são operation por company/time/resource e event por company/subject/time + `operation_id/time`; `retention_until` representa 7 anos, sem purge automático.

`PUT permissions` usa a mesma transação para replace-set, eventual revisão, `acl_audit_operation` e N `acl_audit_event` somente em `SUCCESS`. `REJECTED` usa transação de auditoria própria, sem mutation; `FAILED` faz rollback integral, zero rows locais, resposta 503 e somente log secundário `FAILED` best-effort, que nunca autoriza/revoga. A precedência é 400 → 401 → 404 → 403 → 422 → 409 → 503: erros estruturais, auth, recurso, autorização e semântica são processados antes de reuso de key. Request semanticamente inválido retorna 422, reserva key quando livre e grava operation+child REJECTED; replay da mesma key/fingerprint retorna mesmo status/body code sem novo audit. Request válido com mesma key/fingerprint retorna mesmo status/body code e não grava novo audit; mesma key com fingerprint diferente é 409 `IDEMPOTENCY_KEY_REUSED`, zero nova auditoria. Key ocupada por REJECTED followed by semanticamente válida também 409. EVERYONE exige `confirmPublicExposure=true`, warning e child `EVERYONE_EXPOSE`; false/missing gera 422, child `EVERYONE_EXPOSE`, levels null e zero grant. E9 futuro apenas consome/expande operation + events.

## 2.8 Matriz endpoint + intenção + conteúdo + outcome

| Endpoint/operação | Operation `action` | Child `event_action` | Conteúdo e outcome |
|---|---|---|---|
| PUT replace-set | `GRANT_REPLACE` sempre, mesmo remove/add/change | `GRANT_ADDED` ausente→presente; `GRANT_UPDATED` presente→presente com mudança efetiva/manutenção; `GRANT_REMOVED` presente→ausente | `SUCCESS` com replace-set atômico ou `REJECTED` sem mutation |
| PUT com EVERYONE | `GRANT_REPLACE` | `EVERYONE_EXPOSE` para exposição adicionada/mantida; `EVERYONE_REVOKE` para remoção | `REJECTED` sem grant, levels null e confirmação false quando aplicável |
| DELETE grant endpoint | `GRANT_DELETE` | `GRANT_REMOVED` para `COMPANY_USER`/`ORGANIZATION_GROUP`; `EVERYONE_REVOKE` para `EVERYONE` (ADR-019 §2) | `SUCCESS` ou `REJECTED` sem mutation |
| Inheritance endpoint | `GRANT_INHERITANCE` | `GRANT_UPDATED` para mudança efetiva — contrato de destino, fora de B6.1 (DEV-03) | `SUCCESS` ou `REJECTED` sem mutation |
| Membership/group revoke | `REVOCATION` | `GRANT_REMOVED` somente se revogação remove/invalida grant | `GroupMemberRemoved` não revoga grant direto e não gera remoção |
| Move | `MOVE_RESET` | `GRANT_REMOVED` para cada grant removido | `SUCCESS` ou `REJECTED` sem mutation |

Operation action = `GRANT_REPLACE`, `GRANT_INHERITANCE`, `GRANT_DELETE`, `REVOCATION`, `MOVE_RESET`. Child event_action = `GRANT_ADDED`, `GRANT_UPDATED`, `GRANT_REMOVED`, `EVERYONE_EXPOSE`, `EVERYONE_REVOKE`, `UNKNOWN`. `UNKNOWN` é exclusivo de child subject irreconhecível, nunca operation. Toda operation carrega action/outcome; todo child carrega event_action/outcome. O CHECK `chk_acl_audit_event_subject_action` é a fonte normativa do par (`subject_type`, `event_action`): `EVERYONE` só admite `EVERYONE_EXPOSE`/`EVERYONE_REVOKE`, `COMPANY_USER`/`ORGANIZATION_GROUP` só admitem `GRANT_ADDED`/`GRANT_UPDATED`/`GRANT_REMOVED` (ADR-019 §2).

## 2.9 Rejeição/idempotência e rollback

- 400 parse/structural: não reserva `(company_id,idempotency_key)`, não grava audit.
- 422 semântico, incluindo EVERYONE confirmation ausente/null/falsa: antes de 409; reserva key quando livre e grava operation+child `REJECTED` em transação audit-only, zero grant.
- Replay mesma key + mesmo canonical fingerprint: mesmo status/body code original, sem nova operation/event e sem mutation.
- Replay mesma key + fingerprint diferente: 409 `IDEMPOTENCY_KEY_REUSED`, sem nova operation/event; key de REJECTED com nova request semanticamente válida também 409 e exige nova key.
- 401/403/404 antes de idempotência: não reservam key nem auditam subjects; somente security log sem PII.
- `SUCCESS`: operation, child events, grant mutation e revision commitam juntos.
- `FAILED`: falha de grant, operation ou child após início de transação causa rollback integral, zero rows locais e 503; storage secundário tenta `FAILED` best-effort, sem efeito de autorização.

Fingerprint canônico: company/resource/action + effective payload, capabilities ordenadas/deduplicadas, grants deduplicados/ordenados por `subjectType+subjectId`, UTF-8 estável, SHA-256, sem PII/secrets. Operation `UNIQUE (operation_id, company_id)`; event `FOREIGN KEY (operation_id, company_id)`; IT futura tenta child cross-tenant e prova rejeição sem row.

## 3. Architecture Mapping

| SPEC reference | Enforcement point | Failure mode | Strategy | Gate |
|---|---|---|---|---|
| C1 / RF-SEC-01 | `require`, `filter`, capabilities validation | capabilities WRITE isolado/shape alternativo, 403 oracle | contrato `permissions` cumulativo; 422 sem persistência; capabilities READ+WRITE derivados como level WRITE; 404 sem READ | SEC-01/02 |
| C2 / RF-SEC-09 | `filter`, cursor, total | total heurístico | paginação pós-filtro exata | SEC-09 |
| C3 / RF-SEC-08 | document context + gate | DRAFT herdado | grant direto obrigatório | SEC-08 |
| C4 / RF-SEC-03 | L1 interceptor + gate | rota só-L1 | sweep e integração | SEC-03/22 |
| C5 / RF-SEC-12 | chain builder | ancestral além do break | break inclusivo | SEC-12 |
| C6 / RF-SEC-13/15 | grant service + lock | perda de recovery | dupla MANAGE + último MANAGE | SEC-13/15 |
| C7 / RF-SEC-14 | application service | conjunto parcial | replace-all serializado | SEC-14 |
| C8 / RF-SEC-04/05 | repositories/subjects | cross-tenant | company filter obrigatório | SEC-04/05 |
| C9 / RF-SEC-10/11 | builder/repositories/snapshot | IN ilimitado/N+1/revisão misturada | janela <=100, <=10 janelas, p95, timeout, grantRevision persistido/expirado | SEC-10/11 |
| Membership | request-time membership port | evento atrasado | ACTIVE em cada request | SEC-16/17/18 |
| ADR-016 | config + readiness | L2 liberado | false falha/deny | SEC-20/23 |
| ADR-018 | HTTP handler | parse/estrutura/semântica/estado conflitantes | precedência 400/401/404/403/422/409/503; 406 proibido | SEC-01/02/19 |
| ADR-019 | provenance do ator + matriz de audit | `granted_by` = `app_user.id`; ator de negócio = `company_user` | remoção de EVERYONE usa `EVERYONE_REVOKE`; `GRANT_REMOVED` restrito a `COMPANY_USER`/`ORGANIZATION_GROUP`; desvio entre matriz e CHECK bloqueia | SEC-24/25/26 |
| ADR-020 | isolamento das cinco entradas de projeção multi-window | `REPEATABLE_READ` em `folders.filter`/`children`/`tree`/`documentsInFolder` e `documents.filter`; demais leituras em `SUPPORTS` | total exato por construção sobre snapshot MVCC único; duplicata, budget, deadline e falha de query falham fechados em 503 sem página/total parcial; propagar isolamento além das cinco entradas bloqueia | SEC-09/10/11 |
| Opção A / RF-SEC-24..27 | `AclAuditService`/port + `acl_audit_operation` + `acl_audit_event` | grant commita sem audit ou retry duplica | operation/events/grant mutation transacionais, fingerprint/replay, precedência e retenção | SEC-24..27 |
| Root | document owner + seeder | root read cria aberto | onboarding explícito, repair humano | SEC-06/07 |
| Manifest | ACL-PROC/ACL-REV | delete perde prova | manifest sem FK + compensação | SEC-21/22 |

## 4. Build/Verification Phases P0–P8

P0–P8 nunca são fases de deploy isoladas. Cada uma termina em ambiente de validação, salva evidência e para em stop gate.

### P0 — Baseline, preflight e ITs legados

**Entrega**: B0.1 baseline, B0.2 restore/inventário/version check, B0.3 topologia/freeze, B0.4 adaptação explícita dos 14 ITs.

**Preflight obrigatório**:

- suite backend `mvn clean install -Dintegration.test.skip=false -Pintegration`; unit e IT separados quando aplicável;
- frontend `npm run test:run` e `npm run build` quando houver impacto ou o gate exigir;
- Flyway validate e inspeção de `flyway_schema_history`/migrations existentes;
- snapshot/backup e restore em banco isolado;
- inventário de roots, EVERYONE, MANAGE, grants, memberships, grupos e usuários sintéticos admin/member;
- confirmação de topologia de deploy, maintenance/drain, owners, canal de incidente e freeze de escritas ACL;
- confirmar que Synthetic admin/member e cenário DRAFT serão usados no smoke;
- confirmar versões livres no repositório e em cada ambiente para `ACL-PROC < ACL-AUDIT < DOC-ROOT < ACL-REV`; nenhum placeholder de versionamento é criado.

**B0.4 — inventário nominal confirmado e adaptação antes de enforcement**:

Inventário confirmado no repositório em 2026-09-23 pelo conjunto histórico BE-09..BE-12 (3 `document` + 3 `organization` + 5 `identity` + 1 `company` + 1 `metadata` + 1 `registration` = 14). Todos os paths abaixo existem. B0.4 ainda não foi executado.

| # | Path real | Dependência atual | Novo fixture/grant em B0.4 | Prova de saída |
|---|---|---|---|---|
| 1 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/document/FolderControllerIT.java` | `AbstractIT` + filter chain; `FolderService` mockado e IDs sintéticos sem ACL real | company + membership ACTIVE; root `inherit=false`; MANAGE para admin; READ/direct grant mínimo por cenário; colaboradores ACL reais | enforcement=true sem EVERYONE; 2xx com grant, 404 sem READ/cross-tenant, 403 apenas L1 ou nível superior após READ |
| 2 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/document/DocumentControllerIT.java` | idem para documento; serviço mockado pode ocultar L2 | root fechada + MANAGE admin; READ/WRITE/DELETE explícitos por caso; DRAFT sempre com READ direto | CRUD permitido 2xx/4xx conforme operação; negação L2 404; cross-tenant 404; sem estado WRITE sem READ |
| 3 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/document/DocumentVersionControllerIT.java` | versão usa DRAFT/documentId sintético sem vínculo com ACL real | root fechada; MANAGE admin; READ direto no DRAFT; WRITE direto para criação/restore | criação/list/restore com READ+op exigida; sem READ 404; cross-tenant 404; nenhum bypass |
| 4 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/organization/GroupSecurityIT.java` | L1/RBAC e anti-IDOR; não é recurso de nó | atores ACTIVE com roles L1 explícitos; nenhum node grant/EVERYONE | matriz `@HasPermission`; L1 insuficiente 403; cross-tenant 404; sucesso não depende de EVERYONE |
| 5 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/organization/GroupControllerV1IT.java` | filter chain real; service mockado | actor ACTIVE + role `COMPANY_ADMIN`/L1; sem node grant | CRUD 2xx/4xx preservado; role sem L1 403; company divergente 404; zero EVERYONE |
| 6 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/organization/GroupMemberControllerV1IT.java` | filter chain real; membership sintética via mocks | actor e company user ACTIVE; role `GROUP_MANAGE_MEMBERS`; sem node grant | add/list/remove preservados; inactive/cross-tenant negados; zero EVERYONE |
| 7 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/identity/AuthControllerIT.java` | login público; service mockado, sem token/ACL | sucesso: usuário + membership ACTIVE + company válida; negativos usam membership BLOCKED/nonexistente; sem node grant | login 200/JWT; wrong 401; blocked 403; lock 423; rate 429; multi-tenant 300; nenhum grant implícito |
| 8 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/identity/UserControllerIT.java` | filtro real; `UserService` mockado; rotas globais | principal ACTIVE com role L1; sem node grant | CRUD/block preservados; L1 insuficiente 403; validações 400; nenhuma dependência EVERYONE |
| 9 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/identity/MeControllerIT.java` | principal com company context; sem ACL de nó | membership ACTIVE no caso 200; membership ausente/BLOCKED no caso negativo | projeção 200 sem passwordHash; membership inativa 403; sem seed/grant global |
| 10 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/identity/ChangePasswordControllerIT.java` | principal autenticado; operação de sessão | membership ACTIVE; sem node grant | 200 + novo JWT; senha errada 401; inativo 403; payload vazio 400; sem EVERYONE |
| 11 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/identity/CompanyUserControllerIT.java` | filtro/company context; service mockado | company/company-user ACTIVE e role L1; accept público usa invite válido; sem node grant | invite/list/block/IDOR preservados; membership inativa bloqueia; nenhum EVERYONE |
| 12 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/company/CompanyControllerIT.java` | company context e L1; service mockado | company ACTIVE + platform/company admin conforme endpoint; sem node grant | 2xx conforme operação; L1 403; company divergente 404; validações 400; zero EVERYONE |
| 13 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/DocumentTypeControllerIT.java` | filtro real; metadata service mockado; não é pasta/documento | membership ACTIVE + role L1; nenhum node grant | CRUD/status preservados; L1 403; cross-tenant 404; zero EVERYONE |
| 14 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/registration/RegistrationControllerIT.java` | endpoint público; `RegistrationService` mockado; não prova root/grant atômico | fixture real de company/admin/membership ACTIVE + root fechada + MANAGE em uma transação, com idempotency key | 201; retry mesma chave não duplica root/grant; falha faz rollback integral; nenhum EVERYONE |

Regras comuns obrigatórias:

- remover dependência implícita de EVERYONE;
- root fechada e MANAGE explícito; `inherit=false` para isolamento;
- grants mínimos diretos ou via grupo/membership ACTIVE; DRAFT recebe READ direto;
- substituir mocks que ocultem L2 por colaboradores ACL reais no caminho testado; mocks permanecem somente fora do gate;
- não usar `@Disabled`, `@Ignore`, `assumeTrue`, `skip` ou seed de produção;
- rodar os 14 em batch explícito com enforcement=true antes de qualquer teste de enforcement;
- se lista divergir do inventário confirmado, P0 bloqueia até reconciliação nominal, sem inventar paths.

**Exit**: baseline verde, restore testado, 14 ITs verdes, fixtures/grant explícitos, topologia aprovada e versões confirmadas. Falha bloqueia P1. TASKS permanece `not_generated_pending_user_authorization`; P0 é futuro.

### P1 — Provenance, manifest e auditoria ACL-local

**Entrega**: ACL-PROC e ACL-AUDIT em `access-control/dbupdate`, versões reais alocadas somente após version check em repositório e cada ambiente. ACL-AUDIT cria `acl_audit_operation` e `acl_audit_event`; contrato interno `AclAuditService`/port e adapters/entities/repositories entram antes de qualquer endpoint de escrita ACL. Esta revisão não cria migration nem implementa P1.

- adicionar `grant_origin` compatível, manifest e suporte de persistência de snapshot/`grantRevision` do access-control;
- capturar candidatos legados somente quando origem for provada;
- manter `grant_id` lógico sem FK para `node_grant`;
- mapear entity/schema somente após DDL definitivo;
- cobrir estados `CAPTURED`, `REVOKED`, `RESTORED`, `COMPENSATED`, `CONFLICT`, `AMBIGUOUS`, `RETENTION`;
- testar bootstrap vazio, seed provado, manual, ambiguidade, replay/no-op e retenção;
- rodar SchemaAlignmentTest, Flyway validate e smoke;
- criar `acl_audit_operation` e `acl_audit_event` com PKs, `UNIQUE (operation_id, company_id)`, FK composta, constraints, CHECKs separados para operation `action`, child `event_action` e `outcome`, unique `(company_id, idempotency_key)`, índices por company/time/resource/subject e `retention_until` de 7 anos;
- implementar `AclAuditService`/port interno e adapters/entities/repositories sem controller/API pública;
- mapear operation com `requestFingerprint`, `payloadHash`, `confirmPublicExposure` e `errorCode`, sem PII, e events com metadata mínima de subject, previous/new level e outcome;
- testar canonical fingerprint, precedência 400/401/404/403/422 antes de 409, replay por `(idempotency_key, request_fingerprint)`, rejection audit-only sem mutation e FK composta cross-tenant;
- testar unitariamente contrato/validação e via migration IT constraints, índices, FK operation/event, child cross-tenant e retenção;
- injetar falha em grant, operation e child; provar rollback integral, zero rows locais, 503 e log secundário `FAILED` best-effort, sem alteração de autorização.

**Stop**: zero drift, constraints/índices/FK corretos, manifest + `acl_audit_operation` + `acl_audit_event` criados, port interno testado, review sem crítico/alto. P1 é execução futura.

### P2 — Reversão de seed e coordenada de root

**Entrega**: bundle de migrations com versões reais e ordem `ACL-PROC < ACL-AUDIT < DOC-ROOT < ACL-REV`: ACL-PROC/ACL-AUDIT/ACL-REV em `access-control/dbupdate`; DOC-ROOT existe somente em `backend/document/dbupdate/src/main/resources/db/migration/document/`.

- ACL-REV captura antes de deletar e remove somente manifest;
- `AMBIGUOUS` aborta; `CONFLICT` não sobrescreve; ambos exigem reparo humano auditado;
- grants manuais confirmados permanecem;
- EVERYONE manual exige `confirmPublicExposure=true`, warning estruturado, `granted_by` = `app_user.id` do ator, `grant_origin=MANUAL` e audit transacional de sucesso;
- ACL-PROC/ACL-REV nunca alteram tabela `folders`;
- DOC-ROOT fecha `folders.inherit_permissions` e exige root MANAGE;
- root provisioning é uma transação única/idempotente; root sem MANAGE bloqueia e exige reparo humano;
- testar manifest após delete, restore, compensação, replay, retenção, ambiguidade e conflito;
- snapshot é rollback preferencial antes de tráfego; migration compensatória é o mecanismo aprovado depois de tráfego.

**Stop**: zero seed legado, zero grant manual perdido, zero root sem MANAGE, compensação testada.

### P3 — Configuração fail-closed

- default seguro `true` em todas as fontes;
- `false` falha startup/readiness ou nega;
- propriedade ausente/inválida, catálogo desconhecido e repository failure não liberam;
- remover no-op, fallback e branches que transformam falha em lista aberta;
- inventário de flag, owner, alert, TTL e remoção futura;
- L1 permanece obrigatório.

**Stop**: fresh boot nega, false não serve tráfego, testes de failure mode verdes.

### P4 — RootGrantSeeder e onboarding

- root explícita com `inherit=false`, criação e MANAGE na mesma transação;
- chave de idempotência por company/operação; retry não duplica root nem grants;
- MANAGE para admins ativos e creator válido;
- sem EVERYONE;
- ausência/falha de manager/creator/admin faz rollback integral, nunca abre root;
- remover `loadOrCreateRootRead`;
- GET/list/tree somente leem e falham se root ausente;
- helper de IT cria MANAGE explícito;
- root incompleta existente bloqueia e exige reparo humano auditado.

**Stop**: root nova/existente fechada, root read-only e onboarding fail-fast verdes.

### P5 — AclGate e AclChainBuilder

- testes de caracterização;
- API pública exatamente quatro operações;
- pipeline único;
- chain builder único e nearest-first;
- contrato capabilities único e cumulativo: `permissions:["WRITE"]`, `level:"WRITE"` isolado ou `write:true` sem `read=true` retornam 422 sem persistência; capabilities `["READ","WRITE"]` são derivados/ormalizados como READ+WRITE/`level=WRITE`;
- sem API synonyms públicas;
- DRAFT, herança, anti-oracle e company filter cobertos.

**Stop**: surface test, callers migrados, zero cadeia duplicada, review sem crítico/alto.

### P6 — Aplicação, controllers e membership/events

- `PermissionApplicationService` único;
- dois controllers finos por ResourceType;
- PUT replace-all serializado;
- controllers preservam `@TenantScoped`, `@HasPermission` e `@Valid`;
- `GroupMemberRemoved` preserva grants diretos;
- `CompanyMembershipRemoved`/`Blocked` deny no request seguinte e no request-time check;
- grants dormentes sem purge automático;
- EVERYONE no PUT exige `confirmPublicExposure=true`, warning estruturado, `granted_by` = `app_user.id` do ator, `grant_origin=MANUAL` e audit completo;
- audit de sucesso grava na mesma transação do replace-set; rejection EVERYONE grava operation+child `REJECTED` em transação audit-only; falha de audit de rejection/grant/operation/child causa rollback total, 503 e zero grant;
- negative tests: flag ausente/null/falsa, ator sem MANAGE, cross-tenant, sujeito inválido, retry, key/fingerprint e falha de auditoria; zero persistência em falhas;
- `GroupDeleted` invalida sujeito grupo;
- `processed_event` transacional e replay no-op;
- testes de request seguinte, reativação e retenção.

**Stop**: todas as rotas do bundle histórico E1 `P1–P8` têm aplicação única, membership fail-closed, audit transacional e replay/rollback coberto; `P1–P8` não representa fases deste plano.

### P7 — List/tree/detail e performance

- CTE/over-fetch em janelas <=100;
- as cinco entradas de projeção multi-window rodam em `Isolation.REPEATABLE_READ` com `readOnly=true` para que todas as janelas leiam um snapshot MVCC único e o total seja exato por construção; demais leituras permanecem em `SUPPORTS` (ADR-020);
- máximo 10 janelas/1.000 candidatos; dataset PostgreSQL 16 sem cache, 5 aquecimentos + 30 execuções, p95 <=500ms, timeout 750ms;
- total pós-filtro exato;
- `grantRevision` monotônica criada na transação, persistida no snapshot do access-control e expirada em 15 minutos;
- cursor com snapshot lógico; mudança/expiração falha closed;
- 11ª janela/timeout/budget falha closed, 503 genérico, sem parcial;
- `id` duplicado entre janelas também falha closed em 503, porque o snapshot único torna a duplicata sinal confiável de janela inconsistente (ADR-020);
- DRAFT, detail, tree, version e filtro existente usam gate;
- frontend, se impactado, preserva `null`/ausente e i18n.

**Stop**: total/páginas exatos, uma query ACL por janela, zero N+1, snapshot e performance verdes.

### P8 — SEC matrix, suite e harness

Executar SEC-01..27, os 14 ITs nominais de B0.4, unit, IT, concorrência, migration, auditoria transacional/rollback/idempotência/retention, performance, frontend aplicável, smoke e harness. O harness de validação usa usuários sintéticos, não altera produção. Após qualquer execução, revisar processos e evidências; esta revisão documental não executa harness.

**Stop**: SEC-01..27 verdes, sem skips, suite completa verde, report/Network/Console/Snapshot quando aplicável, review final.

## 5. Production Deployment D0–D4

D0–D4 só inicia após P8 aprovado. Não substitui P0–P8 e não permite aplicar fases isoladas.

### D0 — Prepare

- aprovação do bundle completo e da janela;
- freeze de escritas ACL;
- maintenance/drain;
- owners de backend, DBA, product, security e incidente;
- topologia de deploy e readiness confirmados.

### D1 — Protect

- snapshot imediatamente antes das mudanças;
- restore testado;
- inventário pré e relatório de roots sem MANAGE;
- reparo humano de roots sem MANAGE;
- ambiguous EVERYONE/seed bloqueia;
- confirmar B0.4 dos 14 ITs nominais e usuários sintéticos.

### D2 — Apply

- aplicar migrations aprovadas na ordem versionada `ACL-PROC < ACL-AUDIT < DOC-ROOT < ACL-REV` após version check em repo e cada ambiente;
- ACL-PROC/ACL-AUDIT/ACL-REV não alteram schema/tabela document;
- DOC-ROOT em `backend/document/dbupdate/src/main/resources/db/migration/document/` executa fechamento de root;
- deploy backend/config fail-closed do bundle completo;
- readiness não aceita flag false nem fonte ausente.

### D3 — Validate

- smoke sintético admin/member/DRAFT;
- confirmar negação sem READ, READ explícito e DRAFT direto;
- confirmar list total/budget/snapshot;
- auditoria pós-deploy de `acl_audit_operation` + `acl_audit_event`, incluindo sucesso/rejeição EVERYONE, Network/Console e métricas;
- confirmar roots com MANAGE e zero seed legado.

### D4 — Reopen

- reabrir tráfego somente com todos os gates verdes;
- monitorar deny unexpected, lockout, 404 cross-tenant, 409/500, queries/janelas, grants e memberships;
- não desligar L2 como rollback;
- após tráfego, rollback usa compensação aprovada.

## 6. Event Lifecycle

| Event | Producer | Outbox | Broker | Consumer | Resultado esperado |
|---|---|---|---|---|---|
| `GroupMemberRemoved` | P6/B6.1 | N/A MVP | N/A in-process | P6/B6.3 | Preserva grant direto; sem revoke |
| `CompanyMembershipRemoved` | P6/B6.1 | N/A MVP | N/A in-process | P6/B6.3 + request port | Membership inactive bloqueia request |
| `CompanyMembershipBlocked` | P6/B6.1 | N/A MVP | N/A in-process | P6/B6.3 + request port | Membership inactive bloqueia request |
| `GroupDeleted` | P6/B6.1 | N/A MVP | N/A in-process | P6/B6.3 | Sujeito grupo revogado |
| `NodeGrantsReset` | P5/P6 | N/A MVP | N/A in-process | P8 evidence | Move-reset auditável |
| `AclPermissionChanged` | P6 `PermissionApplicationService`/`AclAuditService` | N/A; audit transacional local | N/A; `acl_audit_operation` + `acl_audit_event` duráveis | P8 evidence; E9 future consumer | Sucesso aggregate + N child events e same-key replay |
| `EveryoneConfirmationRejected` | P6 `PermissionApplicationService`/`AclAuditService` | N/A; audit transacional local | N/A; `acl_audit_operation` + child event(s) duráveis | P8 evidence; E9 future consumer | 422, rejection e zero grant |
| `AclGrantsRevoked` | P6/B6.3 | N/A MVP | N/A in-process | P8/E9 future | Evento mínimo, idempotente |

Outbox e broker são N/A para eventos de domínio porque o MVP não possui broker externo. A auditoria ACL-local da Opção A é diferente: `AclAuditService`/port grava `SUCCESS` com operation/events na mesma transação da mutation; `REJECTED` usa transação de auditoria própria; `FAILED` faz rollback integral e somente storage secundário tenta evento estruturado best-effort. Falha de qualquer gravação local bloqueia commit; log secundário nunca autoriza/revoga. Isso não remove `processed_event` nem permite depender de evento para membership ACTIVE. Futura mudança para RabbitMQ ou E9 exige novo SDD, outbox quando aplicável, retry/DLQ e consumer idempotente.

## 7. Traceability Summary

| Grupo | SPEC IDs | PLAN coverage |
|---|---|---|
| C1–C4 | C1, C2, C3, C4; RF-SEC-01..03 | P3, P5, P7, P8; SEC-01..03; capabilities canônicos |
| C5–C7 | C5, C6, C7; RF-SEC-12..15 | P5, P6, P8; SEC-12..15 |
| C8–C9 | C8, C9; RF-SEC-04, 05, 10, 11 | P1, P5, P7, P8; SEC-04/05/10/11 |
| Membership | RF-SEC-16..18 | P6/P8; SEC-16..18 |
| Root/EVERYONE | RF-SEC-06, 07 | P2/P4/P6/P8; SEC-06/07; warning, `granted_by` = `app_user.id`, `grant_origin=MANUAL`, child `EVERYONE_REVOKE` na remoção, rejection |
| Auditoria ACL-local | RF-SEC-24..27; RNF-17..20 | P1/P6/P8; SEC-24..27; migration ACL-AUDIT com `acl_audit_operation` + `acl_audit_event`, port interno, fingerprint/precedência, rollback, retry e retenção |
| HTTP/anti-PII | RF-SEC-01, 02, 19 | P5/P6/P8; SEC-01/02/19 |
| Fail-closed/rollout | RF-SEC-20, 22, 23; RNF-01, 15 | P3/P8/D0–D4; SEC-20/22/23 |
| Performance | RF-SEC-09..11; RNF-04, 05, 13, 16 | P0/P7/P8; SEC-09..11 |
| Dados | RF-SEC-21; RNF-02, 10, 11 | P1/P2/P8; SEC-21/22 |
| Concorrência/API | RF-SEC-14, 22; RNF-03, 14 | P6/P8; SEC-14/22 |
| Anti-IDOR | RF-SEC-02, 04, 05; RNF-06 | P0/P6/P8; SEC-02/04/05 |
| Testes/transparência | RNF-07, 08, 09, 12, 13 | P0/B0.4/P8; SEC-04/05/19/20 |

A matriz completa de RF-SEC-01..27, RNF-01..20 e SEC-01..27 deve ser preservada no TASKS futuro; este PLAN mantém o mapeamento normativo e não cria TASKS.

## 8. Verification Commands

Executar de `backend/`; comandos são gates futuros, não resultados desta revisão.

```bash
docker compose -f docker/docker-compose-postgresql.yml up -d
./mvnw test
./mvnw verify -pl bootstrap -Pintegration
./mvnw clean install -Dintegration.test.skip=false -Pintegration
./mvnw flyway:validate -pl bootstrap -am
./mvnw test -pl bootstrap -Dtest=SchemaAlignmentTest
```

Frontend aplicável:

```bash
cd frontend
npm run test:run
npm run build
```

Harness exige wipe/recreate, backend/frontend, Chrome DevTools, Network/Console/Snapshot, screenshots, smoke admin/member/DRAFT e cleanup de :8080/:5173. Em caso de falha, documentar bug separado; não desligar suite nem enforcement.

## 9. Risks and Stop Gates

| Risco | Gate |
|---|---|
| Lockout | P0 restore, P2 root inventory, P4 repair, D3 smoke |
| Seed manual apagado | P1 manifest, P2 ambiguity abort, compensation test |
| Membership eventual | P6 request-time ACTIVE e request seguinte IT |
| Root aberto | P4 fail-fast, D1 human repair |
| N+1/budget | P7 100/10/p95/timeout e grantRevision persistida/expirada |
| HTTP conflict | P3/P6 ADR-018, capabilities, precedência e handler contract tests |
| Audit ausente/parcial | P1 ACL-AUDIT, P6 `SUCCESS` atômico/`REJECTED` audit-only, failure-injection em operation/event/grant, 503 e zero rows |
| Retry duplica grant/audit | unique key, canonical `requestFingerprint`, replay mesmo status/body code sem novo audit, precedência 400/401/404/403/422 antes de 409 e reuso divergente 409 |
| Schema owner violation | P1/P2 ACL-AUDIT, DOC-ROOT e version check |
| IT skip | B0.4 com lista nominal de 14, fixture/grant por item e SEC suite sem `@Disabled` |
| Rollback fail-open | D0–D4 snapshot/compensação; false não serve |

Stop gates: G0 Baseline/IT migration; G1 provenance + ACL-AUDIT schema/port; G2 reversal/root; G3 fail-closed; G4 root seeder; G5 gate API/capabilities; G6 application/membership/audit transaction; G7 list/performance; G8 SEC/harness; G9 production D0–D4; G10 post-release observation. Nenhum gate é vencido por compilação isolada.

## 10. Plan-Gate Self-Review

| Critério | Evidência | Resultado |
|---|---|---|
| Traceability 1:1 | C1–C9, RF-SEC-01..27, RNF-01..20, SEC-01..27 mapeados em §7 e fases | PASS |
| Constraint Mapping | §3 liga SPEC, capabilities, audit transacional, enforcement, failure mode e strategy | PASS |
| Infra Bootstrap First | P0 baseline, suite, Flyway/version check, restore, topologia e B0.4 nominal antes de P1 | PASS |
| Execution Graph | P0→P1→P2→P3→P4→P5→P6→P7→P8→D0→D4 | PASS |
| Critical Execution Path | §4 e §5; P0–P8 não são deploy | PASS |
| Event lifecycle 4 tasks | §6 tem Producer/Outbox/Broker/Consumer ou N/A justificado; audit local transacional é fronteira separada | PASS |
| Mandatory IT isolation | 14 paths nominais, fixture/grant/prova por IT, AbstractIT, PostgreSQL 16, cross-tenant | PASS |
| Failure mode testing | membership, audit rollback, ambiguity/conflito/retention, budget, snapshot/grantRevision, HTTP, EVERYONE negativo, concorrência, restore | PASS |
| Idempotency validation | GroupDeleted replay, processed_event, audit key/fingerprint, 14 ITs sem skip | PASS |

**Plan-gate score: 9/9. Gaps residuais do plan-gate: 0 (zero crítico/alto).**

Gaps de execução, não do plan-gate: confirmar version check em repo e cada ambiente para ACL-PROC/ACL-AUDIT/DOC-ROOT/ACL-REV, executar suite baseline, restore, B0.4 dos 14 ITs, usuários sintéticos, topologia e aprovação formal D0. O inventário nominal dos 14 paths está confirmado; sua adaptação continua futura. Nenhum TASKS foi criado: `not_generated_pending_user_authorization`.

## 11. Definition of Done

- [x] Escopo e decisões humanas incorporados.
- [ ] Execução futura P0 baseline/preflight — bloqueada até aprovação.
- [ ] Execução futura B0.4 dos 14 ITs antes de enforcement — bloqueada até aprovação.
- [x] Fases de build/verification P0–P8 separadas de D0–D4; `P1–P8` de rotas permanece marcado como bundle histórico E1.
- [x] Membership, root transacional/idempotente, EVERYONE, manifest states, capabilities, performance/snapshot, HTTP e ownership definidos.
- [x] Opção A definida: ACL-AUDIT com `acl_audit_operation` + `acl_audit_event`, action/event_action separados, FK composta, `AclAuditService`/port, fingerprint canônico, rejection/idempotency matrix, `SUCCESS`/`REJECTED`/`FAILED`, precedência 400/401/404/403/422 antes de 409, rollback, log secundário, retenção e E9 futuro.
- [x] RF/RNF/SEC rastreados.
- [x] Event lifecycle justificada.
- [x] Spec/plan gates reexecutados e sem gap crítico/alto.
- [x] Nenhum TASKS gerado; `not_generated_pending_user_authorization`.
- [x] Nenhum código, migration ou frontend alterado nesta revisão.
- [x] `workflow-state.json` reconciliado para Planning.

## 12. Reconciliação documental 2026-09-25 (ADR-020)

Escopo: somente documentação e governança. Nenhum código, migration, teste, frontend, contagem, checkbox ou gate alterado.

- **ADR-020 — isolamento da projeção multi-window**: `@Transactional(propagation = REQUIRED, readOnly = true, isolation = REPEATABLE_READ)` nas cinco entradas `FolderServiceImpl.filter`/`children`/`tree`/`documentsInFolder` e `DocumentServiceImpl.filter`; demais leituras de `document`/`access-control` em `SUPPORTS` ou no default do container.
- **Justificativa de plano**: o total pós-filtro exato de P7 é calculado varrendo janelas sucessivas de candidatos. Sem snapshot único, `READ_COMMITTED` entrega statement a statement com visibilidade diferente, e o total, o tie-breaker e o sinal de janela inconsistente deixam de ter garantia — a página pode repetir, omitir ou superestimar. `REPEATABLE_READ` torna o total exato por construção e é o piso de consistência que o `grantRevision` de B7.2 estende entre requisições.
- **Fail-closed**: duplicata de `id` entre janelas, 11ª janela/estouro de 1.000 candidatos, deadline estourado, `WindowOutcome` nulo e falha de query → 503 genérico, sem página nem total parcial, log estruturado sem PII.
- **Limite da exceção**: registrada como DEV-06; `SUPPORTS` continua a regra genérica de leitura em `.agents/rules/backend-coding-standards.md`, e ampliar o isolamento exige SPEC nova.
- **Débitos não bloqueantes de B7.1**: scanner de projeção duplicado (~70 linhas em cada serviço, extração em B7.2+), ancestrais de `folderChainsForEntities` dispersos (monitorar), `resolveCurrentNumber` com 1 query por item e `DocumentVersionService.listVersions` retornando `Page` completa — todos pré-existentes ou não funcionais, catalogados em `.spec/tech-debts/acl-secure-by-default/TASKS.md`, nenhum fechando nem bloqueando batch, fase ou gate.
- **Verificação**: full suite 761 unit + 468 IT = 1229 testes, 0 falhas/erros/skips; Schema 5/5; Flyway 23/23; main DB untouched; plan-gate 9/9 e spec-gate 10/10 mantidos.
