# Change Proposal: ACL Secure-by-Default + Clean Code Refactor

> **ID**: `acl-secure-by-default`
> **Status**: `Approved / Planning` — decisão humana registrada em 2026-09-23
> **Author**: orchestrator
> **Date**: 2026-09-23
> **Execution state**: Opção A aprovada e reconciliação documental concluída; nenhuma implementação, migration, alteração de frontend ou geração de `TASKS.md` foi executada. `workflow-state.json` registra `Ready for TASKS generation`, com TASKS pendente de autorização humana.
> **Source**: auditoria pós-E1, decisão humana vinculante da Opção A (auditoria ACL-local durável/transacional), `.spec/backend/acl-secure-by-default/SPEC.md` e `.spec/backend/acl-secure-by-default/PLAN.md`.

---

## 1. Problem Statement

O desenho atual deixa L2 vulnerável a fail-open operacional e cria falso senso de segurança:

- `atlas.acl.enforcement.enabled=false` como default permite ambientes novos sem gate de nó.
- O backfill legado abre roots com `EVERYONE -> READ`; com herança, o gate deixa de proteger o conteúdo.
- `adjustedTotal` estima total pós-filtro, produzindo paginação inconsistente.
- Há APIs, chains, controllers e chunks duplicados, permitindo bypass por caminho esquecido.
- A revogação existente não cobre corretamente os três casos de membership e grupo.
- A documentação mistura contrato HTTP genérico com exceções de segurança ACL.
- A mudança de `folders.inherit_permissions` pode violar ownership entre bounded contexts.

Impacto: lockout de tenants, acesso indevido, listagens com total incorreto, decisões de autorização inconsistentes e rollout sem prova operacional de fail-closed.

## 2. Binding Human Decisions

Estas decisões são vinculantes e devem aparecer sem divergência em PROPOSAL, SPEC e PLAN.

1. `GroupMemberRemoved` preserva grants diretos e não revoga acesso por si. `CompanyMembershipRemoved` e `CompanyMembershipBlocked` negam acesso na requisição seguinte; membership deve estar `ACTIVE` em cada request. Grants removidos/bloqueados ficam retidos como registros dormentes nesta entrega, sem purge automático; purge futuro exige procedimento auditado separado.
2. Kill-switch fail-closed. `enabled=false` nunca libera L2. Se a propriedade for mantida durante transição, deve falhar startup/readiness ou negar acesso. Não existe bypass emergencial silencioso. Rollback é snapshot testado antes de tráfego ou migration compensatória depois.
3. Fases de construção/verificação não são fases de deploy. Produção recebe bundle completo, freeze de escritas ACL, maintenance/drain, snapshot e restore testado, auditoria e reparo humano de roots sem `MANAGE`, migrations, deploy, smoke sintético admin/member/DRAFT e reabertura de tráfego.
4. Níveis são cumulativos: `READ < WRITE < DELETE < MANAGE`. O contrato canônico único de cada grant é `{"permissions":["READ","WRITE","DELETE","MANAGE"]}` ou um subconjunto cumulativo não vazio; `level` e `read`/`write` booleanos não são entradas aceitas. `permissions:["WRITE"]` isolado, `level:"WRITE"` isolado ou `write:true` com `read` ausente/null/false retornam 422 e não persistem. O nível persistido é derivado do maior capability: capabilities explícitos `["READ","WRITE"]` equivalem a `level=WRITE` e são normalizados como READ+WRITE.
5. Total exato usa CTE/over-fetch em janelas de no máximo 100, máximo de 10 janelas/1.000 candidatos. O gate de performance usa PostgreSQL 16 sem cache, dataset de 1.000 candidatos, página 100, 5 aquecimentos + 30 execuções medidas, p95 <=500 ms e timeout rígido de 750 ms. Estouro de janela, timeout ou budget falha fechado, sem página/total parcial. Páginas usam `grantRevision` de origem transacional, persistido no snapshot de cursor do access-control e expirado em 15 minutos.
6. Provisionamento de root ocorre em transação única: criação da root, fechamento de herança e grants `MANAGE` são all-or-nothing, com chave de idempotência; falha não deixa root parcial. Root sem `MANAGE` bloqueia rollout e exige reparo humano auditado. GET/list/tree nunca criam root. `loadOrCreateRootRead` é proibido como criação implícita.
7. `node_grant_seed_manifest.grant_id` é snapshot lógico, sem FK restritiva para `node_grant`. Estados normativos: `CAPTURED`, `REVOKED`, `RESTORED`, `COMPENSATED`, `CONFLICT`, `AMBIGUOUS` e `RETENTION`. Capturar, deletar grant e manter manifest é comportamento esperado; restore/compensação, conflito e retenção precisam de prova.
8. `EVERYONE` é sempre opt-in no mesmo `PUT permissions`, sem quinta operação pública. O grant EVERYONE exige `confirmPublicExposure=true`; ausência, null ou falso resulta 422, zero persistência e outcome de auditoria rejeitado. A resposta retorna warning estruturado de exposição pública. Grant aceito grava `grant_origin=MANUAL` e `granted_by` = `app_user.id` do ator, resolvido de `actor_company_user_id` na mesma transação (ADR-019 §1); o ator de negócio permanece o `company_user`. Testes negativos cobrem flag ausente/falsa, ator sem MANAGE, cross-tenant, sujeito inválido, retry e falha de auditoria.
9. Os 14 ITs legados nominalmente inventariados no PLAN são adaptados antes de enforcement, em B0.4 explícito, sem `@Disabled`, `assumeTrue` ou skip.
10. HTTP ACL ADR-018 é determinístico: 400 para JSON malformado, tipo/formato inválido ou campo estrutural obrigatório ausente; 401 para token ausente/inválido/expirado; 404 para recurso/contexto/cross-tenant/sem `READ` por anti-oracle; 403 para L1 ou nível superior somente depois de `READ` confirmado; 422 para semântica ACL, incluindo capabilities não cumulativos e confirmação condicional de EVERYONE; 409 para conflito de estado/invariante transacional aplicável; 503 para indisponibilidade. A precedência é 400 → 401 → 404 → 403 → 422 → 409 → 503. `confirmPublicExposure` ausente/null/false é exceção semântica 422, não campo estrutural 400. 406 nunca é resposta ACL.
11. API pública tem exatamente quatro operações: `load`, `require`, `resolvePage`, `filter`.
12. `folders.inherit_permissions` é owned por `document/dbupdate`. Qualquer migration dessa propriedade deve existir somente em `backend/document/dbupdate/src/main/resources/db/migration/document/`; `access-control/dbupdate` nunca altera tabela `folders`. Flyway carrega locations company, identity, organization, metadata, document e access-control, e P0 exige version check para ordem relativa `ACL-PROC < ACL-AUDIT < DOC-ROOT < ACL-REV`.
13. P0 inclui suite backend, frontend test/build quando aplicável, Flyway validate/history, backup/restore testado, inventário de roots, usuários sintéticos admin/member, freeze de escritas e topologia de deploy.
14. Não existe placeholder de migration. Version check no repositório e em cada ambiente continua obrigatório antes de reservar qualquer versão, inclusive ACL-AUDIT.
15. Build/verification e production deployment são separados. Nenhum TASKS é criado nesta revisão.
16. Nenhuma decisão pode ser implementada por atalho: qualquer divergência entre proposta, spec e plan bloqueia a etapa seguinte.
17. Opção A aprovada: `PUT permissions` grava, para `SUCCESS`, na mesma transação do replace-set; para `REJECTED`, em transação de auditoria própria; e para `FAILED`, com rollback integral e log secundário best-effort: `acl_audit_operation` (uma linha por operação de escrita: replace, inheritance, delete, revocation ou move) e `acl_audit_event` (linhas filhas por subject alterado). Contrato interno `AclAuditService`/port; sem nova API pública. Falha de qualquer gravação de operation, event ou grant mutation causa rollback total e zero grant persistido. `acl_audit_operation` contém `operationId`, `idempotencyKey`, `requestFingerprint`, `actorCompanyUserId`, `companyId`, `resourceType/resourceId`, `action`, `outcome`, `timestamp`, `correlationId`, `confirmPublicExposure`, `payloadHash` e `errorCode`; não armazena N detalhes de subjects. `acl_audit_event` contém `operationId`, `eventAction`, `subjectType/subjectId`, `previousLevel/newLevel`, `outcome`, `timestamp` e metadata mínima de subject. `event_action` é catálogo fechado: `GRANT_ADDED`, `GRANT_UPDATED`, `GRANT_REMOVED`, `EVERYONE_EXPOSE`, `EVERYONE_REVOKE`, `UNKNOWN`. `UNKNOWN` só é permitido para subject realmente irreconhecível; nunca é action/outcome de operation. `action` da operation é catálogo fechado: `GRANT_REPLACE`, `GRANT_INHERITANCE`, `GRANT_DELETE`, `REVOCATION`, `MOVE_RESET`. `EVERYONE_EXPOSE` nunca é action de operation; é `event_action` child. `outcome` é `SUCCESS`, `REJECTED` ou `FAILED`; `UNKNOWN` só pode representar subject realmente irreconhecível, nunca operation `action` ou outcome aggregate. `requestFingerprint` é SHA-256 de JSON canônico estável do effective payload, incluindo company/resource/action, subjects deduplicados e ordenados por `subjectType+subjectId`, capabilities ordenadas e deduplicadas, sem PII/secrets. A precedência de validação é 400, 401, 404, 403, 422 antes de 409 de reuso; mesma key+fingerprint retorna mesmo status/body code original sem novo audit, key válida com fingerprint diferente retorna 409, e request semanticamente inválido retorna 422 antes de 409, reservando key quando livre e registrando somente rejection audit em transação própria. EVERYONE exige `confirmPublicExposure=true`, warning e audit child; flag ausente/falsa não persiste. Migration futura específica `ACL-AUDIT` pertence a `access-control/dbupdate` e cria as duas tabelas, constraints, índices e retenção padrão de 7 anos; não altera `folders`, cujo owner permanece `document/dbupdate`. E9 permanece fora de escopo e consumirá/expandirá esses registros futuramente.
18. ADR-019 aprovada em 2026-09-25, sem alteração de código: (a) `node_grant.granted_by` persiste `app_user.id` porque `V20260912001` define FK para `app_user(id)`, e `PermissionApplicationServiceImpl` resolve `actor_company_user_id` → `app_user.id` na mesma transação, enquanto o ator de negócio continua sendo `company_user`; (b) remoção de EVERYONE usa `EVERYONE_REVOKE` em qualquer endpoint porque o CHECK `chk_acl_audit_event_subject_action` de `V20260924002` só admite `EVERYONE_EXPOSE`/`EVERYONE_REVOKE` para `subject_type=EVERYONE` — a linha anterior "DELETE grant endpoint → child `GRANT_REMOVED`, inclusive EVERYONE" fica revogada. Desvios aceitos e registrados: DEV-01 bridge `LEGACY_INTERNAL_DTO` até B6.2, DEV-02 guardrail de último `MANAGE` 409 sem reserva de audit, DEV-03 `setInheritance` fora de B6.1, DEV-04 infraestrutura 503 com rollback integral, DEV-05 `AclGate` com exatamente 4 operações. Desvios não marcam fase concluída nem dispensam gate.
19. ADR-020 aprovada em 2026-09-25, sem alteração de código: as cinco entradas de projeção multi-window (`FolderServiceImpl.filter`/`children`/`tree`/`documentsInFolder` e `DocumentServiceImpl.filter`) declaram `Isolation.REPEATABLE_READ` com `readOnly=true`, substituindo o `SUPPORTS` de leitura, porque o total exato de C2 só é construível quando todas as janelas de candidatos leem um snapshot MVCC único — sob `READ_COMMITTED` cada statement vê snapshot próprio e total, tie-breaker e detecção de janela inconsistente perdem garantia. Duplicata de `id` entre janelas, 11ª janela/estouro de 1.000 candidatos, deadline estourado e falha de query falham fechados em 503 genérico, sem página nem total parcial. Todas as demais leituras seguem `SUPPORTS`; propagar `REPEATABLE_READ` além dessas cinco entradas exige SPEC nova. Exceção registrada como DEV-06 e limitada no Delta Spec de `backend-coding-standards.md`. É complemento do `grantRevision` de B7.2: consistência intra-request aqui, consistência inter-request no snapshot de cursor.

## 2.1 Contrato normativo P0/P1 — auditoria ACL-local

### Matriz endpoint + intenção + conteúdo + outcome

| Endpoint/operação | Intenção | `acl_audit_operation.action` | Child `acl_audit_event.event_action` | Conteúdo e outcome |
|---|---|---|---|---|
| PUT replace-set | Substituir conjunto completo | `GRANT_REPLACE` sempre, inclusive remoção/adição/change | `GRANT_ADDED` ausente→presente; `GRANT_UPDATED` presente→presente com mudança efetiva/manutenção; `GRANT_REMOVED` presente→ausente | `SUCCESS` com mutation atômica ou `REJECTED` sem mutation; sem union/intersection parcial |
| PUT replace-set com EVERYONE | Adicionar/manter exposição ou remover | `GRANT_REPLACE` | `EVERYONE_EXPOSE` para exposição adicionada/mantida; `EVERYONE_REVOKE` para remoção | `SUCCESS` para exposição válida; `REJECTED` sem grant quando confirmação ausente/null/falsa |
| DELETE grant endpoint | Remover grant específico | `GRANT_DELETE` | `GRANT_REMOVED` para `COMPANY_USER`/`ORGANIZATION_GROUP`; `EVERYONE_REVOKE` para `EVERYONE` (ADR-019 §2) | `SUCCESS` com remoção atômica ou `REJECTED` sem mutation |
| Inheritance endpoint | Alterar herança do nó | `GRANT_INHERITANCE` | `GRANT_UPDATED` para mudança efetiva de herança — contrato de destino, não entregue em B6.1 (DEV-03) | `SUCCESS` com alteração atômica ou `REJECTED` sem mutation |
| Membership/group revoke | Revogar acesso por membership/grupo | `REVOCATION` | `GRANT_REMOVED` somente quando revogação remove/invalida grant | `GroupMemberRemoved` não revoga grant direto e não gera `GRANT_REMOVED`; demais revogações aplicáveis usam `SUCCESS`/`REJECTED` |
| Move | Resetar grants afetados por movimento | `MOVE_RESET` | `GRANT_REMOVED` para cada grant removido | `SUCCESS` com reset atômico ou `REJECTED` sem mutation |

Toda operation carrega `action`; todo child carrega `event_action` e `outcome`. Catálogos são fechados: operation `action` = `GRANT_REPLACE`, `GRANT_INHERITANCE`, `GRANT_DELETE`, `REVOCATION`, `MOVE_RESET`; child `event_action` = `GRANT_ADDED`, `GRANT_UPDATED`, `GRANT_REMOVED`, `EVERYONE_EXPOSE`, `EVERYONE_REVOKE`, `UNKNOWN`. `UNKNOWN` é exclusivo de child subject irreconhecível; nunca action/outcome de operation. O par (`subject_type`, `event_action`) é classificado pelo CHECK `chk_acl_audit_event_subject_action`: `EVERYONE` só aceita `EVERYONE_EXPOSE`/`EVERYONE_REVOKE`; `COMPANY_USER`/`ORGANIZATION_GROUP` só aceitam `GRANT_ADDED`/`GRANT_UPDATED`/`GRANT_REMOVED`.

### Rejeição e idempotência

| Entrada | Resposta | Reserva `(company_id,idempotency_key)` | Auditoria local |
|---|---:|---|---|
| Parse/structural inválido | 400 | Não | Nenhuma operation/event |
| Semanticamente inválido, inclusive EVERYONE sem confirmação | 422 antes de 409 | Sim, na primeira ocorrência | operation + child `REJECTED` em transação de auditoria própria; zero grant |
| Mesma key + mesmo canonical fingerprint | Mesmo status e mesmo body code original | Key já reservada | Nenhuma nova operation/event; sem mutation |
| Mesma key + fingerprint diferente | 409 `IDEMPOTENCY_KEY_REUSED` | Não nova | Nenhuma nova operation/event; sem mutation |
| Key já ocupada por REJECTED + nova request semanticamente válida | 409 `IDEMPOTENCY_KEY_REUSED`; exige nova key | Não nova | Nenhuma nova operation/event |
| 401/403/404 | 401/403/404 antes de idempotência | Não | Nenhum subject auditado; somente log de segurança sem PII permitido |

A precedência é `400 → 401 → 404 → 403 → 422 → 409 → 503`. Fingerprint canônico inclui company/resource/action e effective payload; ordena/deduplica subjects por `subjectType+subjectId` e capabilities, serializa UTF-8 estável e calcula SHA-256, sem PII/secrets. Structural failure ocorre antes do cálculo; semantic validation ocorre antes da consulta de reuso 409. Uma request semanticamente inválida ainda recebe fingerprint determinístico e reserva a key quando ainda livre.

### Sucesso, rejeição e falha

- `SUCCESS`: operation, child events, grant mutation e `grantRevision` commitam juntos.
- `REJECTED`: zero grant mutation; operation e child rejection commitam juntos em transação de auditoria separada, e resposta é 422. Falha ao gravar rejection segue semântica `FAILED`, rollback local e resposta 503.
- `FAILED`: falha de infraestrutura, grant, operation ou child após início de transação causa rollback integral, zero operation/event/grant/revision local e resposta 503 genérica. Após rollback, tenta evento estruturado `FAILED` em storage secundário best-effort; falha do logger também deixa zero row local. Log secundário nunca autoriza, revoga ou altera autorização.
- Testes futuros injetam falha em grant, operation e child; provam zero rows, 503, log secundário e ausência de efeito de autorização.

### FK composta e migration futura

`acl_audit_operation.operation_id` é UUID PK e também possui `UNIQUE (operation_id, company_id)`. `acl_audit_event` mantém `company_id` redundante para filtro/índice e usa `FOREIGN KEY (operation_id, company_id) REFERENCES acl_audit_operation(operation_id, company_id)`, impedindo child cross-tenant. `event_id` permanece UUID PK. Migration futura `ACL-AUDIT` fica em `access-control/dbupdate`; nenhum código, migration ou placeholder é criado nesta revisão. IT futura tenta child com operation de outra company e prova rejeição por FK, sem child row.

## 3. Proposed Solution

- Gate único `AclGate` com pipeline `load -> require -> filter`; `AclChainBuilder` único; API pública limitada a `load`, `require`, `resolvePage`, `filter`.
- L1 continua em `@HasPermission`; L2 é obrigatório, fail-closed e nunca bypass por role, plataforma ou configuração.
- Roots novas e normalizadas ficam fechadas. Provisionamento de root, fechamento e grants `MANAGE` executam em transação única/idempotente; ausência bloqueia onboarding/rollout e exige reparo humano auditado.
- Seed legado `EVERYONE -> READ` só é removido quando manifest e origem forem provados. Ambiguidade bloqueia.
- Membership é verificada em cada request. Eventos aceleram manutenção/auditoria, mas não são authority de autorização.
- `GroupMemberRemoved` não altera grants diretos. `GroupDeleted` invalida o sujeito grupo. Membership removida/bloqueada mantém registros dormentes, sem autorização enquanto não `ACTIVE`.
- Listagens usam candidatos ordenados, janelas de até 100, total exato, p95 de 500 ms, máximo de 10 janelas e cursor com snapshot lógico de grants.
- O payload canônico de cada grant usa capabilities `permissions`; o nível persistido é derivado e cumulativo. Formas `level`/booleanas não são aceitas e violações semânticas retornam 422 sem persistência.
- EVERYONE exige `confirmPublicExposure=true`, resposta contém warning estruturado e o grant aceito recebe `grant_origin=MANUAL` e `granted_by` = `app_user.id` do ator (ADR-019 §1; ator de negócio é `company_user`); ausência/null/falso retorna 422 sem persistência e registra rejeição. Remoção de EVERYONE, em qualquer endpoint, usa child `EVERYONE_REVOKE` (ADR-019 §2).
- `PUT permissions` é replace-all, idempotente, serializado e validado com `company_id`.
- Opção A: contrato interno `AclAuditService`/port persiste `acl_audit_operation` e `acl_audit_event`. `SUCCESS` grava operation, events e replace-set atomicamente; `REJECTED` grava somente rejection em transação de auditoria própria; `FAILED` faz rollback integral e registra somente log secundário best-effort, sem efeito de autorização. Operation carrega `action`, outcome e requestFingerprint; events carregam `event_action`, outcome e subject metadata mínima. Sem segredo/PII.
- `folders.inherit_permissions` permanece sob ownership exclusivo de `document/dbupdate`; DOC-ROOT é a única migration autorizada em `backend/document/dbupdate/src/main/resources/db/migration/document/`.

## 4. Scope

### In Scope futuro

- [ ] Configuração fail-closed e readiness.
- [ ] Manifest/proveniência, reversão auditada e compensação testada.
- [ ] Membership ACTIVE por request e matriz de eventos.
- [ ] Root fechada em transação única, idempotência, reparo humano obrigatório e proibição de criação implícita.
- [ ] `AclGate`, `AclChainBuilder`, controllers finos e `PermissionApplicationService`.
- [ ] Níveis cumulativos, C1–C9, total exato, over-fetch limitado, `grantRevision` persistido/expirado e snapshot de grants.
- [ ] Adaptação nominal dos 14 ITs em B0.4, antes do enforcement, sem skips.
- [ ] Contrato canônico de capabilities, validação cumulativa e precedência HTTP ADR-018.
- [ ] Contrato EVERYONE com `confirmPublicExposure=true`, warning, `granted_by` = `app_user.id`, `grant_origin=MANUAL`, child `EVERYONE_REVOKE` para remoção e auditoria, sem quinta operação pública.
- [ ] Opção A: auditoria ACL-local durável em `access-control/dbupdate`, contrato `AclAuditService`/port e tabelas `acl_audit_operation` + `acl_audit_event`, com `SUCCESS` atômico, `REJECTED` em transação de auditoria própria, `FAILED` com rollback/log secundário, FK composta, idempotência/fingerprint canônico, precedência HTTP, retenção e testes futuros de rollback.
- [ ] Contrato HTTP ACL 400/401/404/403/422/409/503 e atualização das regras backend/security via Delta Specs.
- [ ] Rollout de produção como bundle completo, separado de build/verification.
- [ ] Harness sintético admin/member/DRAFT, auditoria e smoke de drenagem.

### Out of Scope

- [ ] DENY explícito, ABAC/property-level ACL e DEPARTMENT como sujeito.
- [ ] Cache Redis/Caffeine de ACL.
- [ ] E8 lixeira, E4 versionamento, E7 search como novo BC e trilha E9 platform-wide. A auditoria ACL-local durável/transacional da Opção A permanece dentro do escopo; E9 apenas consumirá/expandirá esses registros futuramente.
- [ ] Impersonation, refresh token/jti, headers/CORS, quota e broker externo.
- [ ] Qualquer alteração de código nesta revisão documental.
- [ ] Criação de `TASKS.md`; geração fica para etapa posterior e aprovada.

## 5. Architecture Impact

| Área | Impacto | Regra de fronteira |
|---|---|---|
| `access-control/api` | Contratos `AclGate`, aplicação, subjects, paths, eventos, membership e contrato interno `AclAuditService`/port | Sem JPA, servlet ou `document/impl`; audit port não é API REST pública |
| `access-control/impl` | Gate, chain builder, grants, manifest, listeners, `AclAuditService` adapter/repository e idempotência | Não importa `document/impl`; falha de audit propaga rollback |
| `access-control/dbupdate` | Proveniência, manifest, cursor/revision persistence, `acl_audit_operation`, `acl_audit_event` e reversão de `node_grant` | Migration futura específica `ACL-AUDIT`; nunca altera schema/tabela `folders` |
| `access-control/web/internal` | Dois controllers finos por ResourceType e DTOs | Sem repositories ou ACL local |
| `document/api`/`document/impl` | Valida recurso/path; owner de `folders.inherit_permissions` | Coordena normalização de roots com Flyway |
| `document/dbupdate` | Migration DOC-ROOT de normalização de roots em `db/migration/document/` | Dono exclusivo de schema `folders` |
| `bootstrap` | Config, locations Flyway, readiness, baseline e harness | Sem regra ACL em controller |
| frontend | Somente defesa de contrato se necessária | Nunca Decide autorização |
| tenancy/RBAC | L1 + L2, company filter e membership ACTIVE por request | Sem bypass de role/plataforma |
| eventos | Membership/group in-process no MVP | Outbox/broker N/A somente com justificativa |

## 6. Rollout Shape

### Build/verification

P0–P8 produzem código, migrations, testes e evidências em ambiente de validação. Nenhuma dessas fases é publicada isoladamente em produção.

### Production deployment

1. Freeze de escritas ACL e maintenance/drain.
2. Snapshot testado e restore verificado.
3. Auditoria de roots, grants, memberships e origem.
4. Reparo humano de todo root sem `MANAGE`; ambíguos bloqueiam.
5. Aplicação do bundle de migrations aprovado na ordem versionada `ACL-PROC < ACL-AUDIT < DOC-ROOT < ACL-REV`; ACL-AUDIT fica em `access-control/dbupdate`, DOC-ROOT existe apenas no owner `document/dbupdate` e tudo requer version check em repo e cada ambiente.
6. Deploy do backend/config fail-closed.
7. Smoke sintético com admin, member e DRAFT.
8. Reabertura de tráfego somente após todos os gates verdes.
9. Rollback antes de tráfego: snapshot. Depois de tráfego: compensação aprovada; não desligar L2.

## 7. Risks and Mitigations

| Risco | Mitigação | Stop condition |
|---|---|---|
| Lockout após remoção de seed | Snapshot/restore, inventário, roots com MANAGE, smoke admin/member | Root sem MANAGE ou ambiguidade bloqueia |
| Grant manual apagado | Manifest por grant capturado, sem heurística | Origem não confirmada bloqueia |
| Membership revogada tarde | Status ACTIVE consultado em todo request | Falha de consulta nega e audita |
| Over-fetch excessivo | 10 janelas, p95 500 ms, CTE e query count | 11ª janela ou budget excedido falha fechado |
| Root criado por leitura | API explícita de onboarding; GET/list/tree read-only | Qualquer `loadOrCreateRootRead` bloqueia review |
| Contrato HTTP inconsistente | ADR-018, capabilities e Delta Specs para backend/security | Handler que retorna 406, altera precedência ou converte 422 em 400 bloqueia |
| Owner de schema violado | DOC-ROOT exclusivo em `document/dbupdate` | DDL em `access-control` bloqueia |
| ITs legados skipped | B0.4 explícito com 14 paths nominais e fixture/grant por teste | Qualquer skip bloqueia enforcement |
| EVERYONE sem confirmação/auditoria | Flag `confirmPublicExposure=true`, warning, `granted_by` = `app_user.id`, `grant_origin=MANUAL`, child `EVERYONE_REVOKE` na remoção e audit transacional obrigatório | Persistência com flag ausente/falsa, child incompatível com `chk_acl_audit_event_subject_action` ou falha de audit bloqueia rollout |
| Auditoria ACL local ausente/desalinhada | `AclAuditService`/port + `acl_audit_operation` + `acl_audit_event`; `SUCCESS` atômico, `REJECTED` audit-only e `FAILED` rollback/log secundário | Falha de insert de operation/event ou grant mutation faz rollback total e zero grant persistido |
| Rollback fail-open | Kill-switch só falha readiness/negação; snapshot/compensação | `enabled=false` servindo tráfego bloqueia |

## 8. Success Criteria

- [ ] Fresh boot sem configuração explícita executa L2 fail-closed.
- [ ] `enabled=false` não libera tráfego; startup/readiness falha ou acesso é negado.
- [ ] Membership não ACTIVE é negada na requisição seguinte e em cada request posterior.
- [ ] `GroupMemberRemoved` preserva grant direto; `GroupDeleted` não preserva sujeito grupo.
- [ ] Nenhum root novo/existente fica sem `MANAGE`; GET/list/tree não criam root.
- [ ] Contrato único de capabilities aceita somente `permissions` cumulativos; `permissions:["WRITE"]`, `level:"WRITE"` isolado ou `write=true` sem `read=true` retornam 422 e não persistem; capabilities `["READ","WRITE"]` persistem como READ+WRITE/`level=WRITE`.
- [ ] Precedência ADR-018 é 400 → 401 → 404 → 403 → 422 → 409 → 503; 400, 401, 404, 403 e 422 são processados antes de 409 de reuso de idempotencyKey; 406 nunca responde ACL.
- [ ] `EVERYONE` só existe por PUT explícito com `confirmPublicExposure=true`, warning estruturado, `granted_by` = `app_user.id` do ator, `grant_origin=MANUAL` e audit; flag ausente/null/falsa retorna 422, rejection audit e zero persistência; remoção em qualquer endpoint persiste child `EVERYONE_REVOKE` (ADR-019 §2).
- [ ] Auditoria ACL-local é durável, tenant-scoped e gravada em `acl_audit_operation` + `acl_audit_event`; operation contém `action`, `requestFingerprint`, `payloadHash`, confirmação e `errorCode`; events contêm `event_action`, subject metadata mínima, `previousLevel/newLevel` e outcome; FK `(operation_id,company_id)` é composta, sem senha/token/PII, retenção padrão de 7 anos e sem purge automático.
- [ ] Falha de audit/grant/operation/child causa rollback integral e resposta 503; após rollback, somente storage secundário best-effort pode receber evento estruturado `FAILED`, sem conceder/revogar acesso. Rejection semântico grava operation+child `REJECTED` em transação própria, reserva key e retorna 422; replay da mesma key/fingerprint retorna mesmo status/body code sem novo audit; fingerprint diferente ou key de REJECTED followed by semanticamente válida retorna 409 sem novo audit.
- [ ] `AclAuditService`/port permanece interno ao access-control e nenhuma quinta API pública é criada.
- [ ] E9 permanece fora de escopo e consumirá/expandirá registros ACL locais futuramente.
- [ ] Ambiguidade de seed bloqueia migration e rollout.
- [ ] Manifest permanece após delete do grant e compensa sem FK restritiva.
- [ ] C1 aplica o contrato canônico de capabilities e retorna 404 anti-oracle para recurso sem READ.
- [ ] Listagem entrega total exato, máximo 100 por janela, máximo 10 janelas e p95 <=500 ms em dataset de 1.000 candidatos, 5 aquecimentos + 30 execuções, timeout 750 ms.
- [ ] Cursor impede mistura de páginas: `grantRevision` nasce na transação de alteração do grant, persiste com snapshot no access-control e expira em 15 minutos.
- [ ] 14 ITs legados nominalmente adaptados no B0.4 antes de enforcement, cada um com fixture/grant e prova, sem skip.
- [ ] ACL usa exatamente `load`, `require`, `resolvePage`, `filter`.
- [ ] `folders.inherit_permissions` é alterado somente por DOC-ROOT em `document/dbupdate`; access-control nunca altera `folders`.
- [ ] Produção executa bundle completo e smoke admin/member/DRAFT antes de reabrir tráfego.
- [ ] Suite, Flyway validate/history, backup/restore, frontend aplicável e review final possuem evidência.
- [ ] Nenhum código ou migration é alterado nesta revisão documental; somente PROPOSAL/SPEC/PLAN, governança e board são atualizados.

## 9. Delta Preview

| Documento | Tipo | Delta |
|---|---|---|
| `.spec/backend/acl-secure-by-default/SPEC.md` | MODIFIED | decisões humanas, ADR-018, ADR-019, ADR-020, desvios DEV-01..DEV-06, C1–C9, budgets, ownership, rollout |
| `.spec/backend/acl-secure-by-default/PLAN.md` | MODIFIED | P0 preflight completo, B0.4, build/verification separado de D0–D4, linha ADR-020 no constraint mapping |
| `.agents/rules/backend-coding-standards.md` | MODIFIED | ADR-018: capabilities canônicos, precedência 400/401/404/403/422/409/503 e 406 fora de ACL; ADR-020: exceção limitada de isolamento (`REPEATABLE_READ` só nas cinco entradas de projeção multi-window, demais leituras em `SUPPORTS`) |
| `.agents/rules/security-standard.md` | MODIFIED | confirmação EVERYONE, `granted_by` = `app_user.id`/`grant_origin=MANUAL`, child `EVERYONE_REVOKE` para remoção, fail-closed, membership ACTIVE, root repair e auditoria ACL transacional |
| `.agents/rules/db-migration-flyway.md` | MODIFIED | migration lógica ACL-AUDIT, constraints/índices/retenção, manifest sem FK, ownership de `folders`, compensação e version check |
| `.agents/rules/backend-integration-tests.md` | MODIFIED | membership, 14 ITs, auditoria ACL local, rollback/falha/retry, snapshot, budgets e anti-oracle |
| `workflow-state.json` | HISTORICAL / UNCHANGED | metadata existente reconciliada anteriormente: Planning, artifacts, feature entry e pre-delegation gate; contrato documental desta revisão não muda status |
| `TASKS.md` | NOT GENERATED | depende de PLAN aprovado e nova autorização |

## 10. Proposal Gate

| Critério | Resultado |
|---|---|
| Problem Statement concreto e evidenciado | PASS |
| Impacto qualificado | PASS |
| In/Out of Scope | PASS |
| Escopo único | PASS |
| Architecture impact completo | PASS |
| Conflitos DDD/tenancy/RBAC identificados | PASS |
| Delta preview com tipo | PASS |
| Critérios funcionais e técnicos testáveis | PASS |
| Blockers do proposal-gate | PASS |

**Proposal-gate score: 15/15. Gaps residuais do gate: 0.**
Gates de execução, não gaps deste proposal, permanecem subjects de P0: version check Flyway, restore, execução do B0.4 dos 14 ITs, baseline, topologia e aprovação D0. O inventário nominal dos 14 ITs está no PLAN; sua execução continua futura.

## 11. Completion Metadata

- **Human approval**: 2026-09-23
- **Archived on**: —
- **Duration**: —
- **Archive path**: —
- **Files changed in this review**: `PROPOSAL.md`, `SPEC.md`, `PLAN.md`, `JIRA_BOARD.md`; `workflow-state.json` unchanged
- **Code changed**: none
- **TASKS status**: `not_generated_pending_user_authorization`; proposal/spec/plan gates passaram, mas nenhum TASKS foi gerado

### 11.1 Reconciliação documental 2026-09-25 (ADR-019)

- **Escopo**: somente documentação e governança. `PROPOSAL.md`, `SPEC.md`, `PLAN.md`, `TASKS.md` e `JIRA_BOARD.md`.
- **Decisão 1**: `node_grant.granted_by` persiste `app_user.id` (FK de `V20260912001`); ator de negócio permanece `company_user`; `PermissionApplicationServiceImpl` resolve `actor_company_user_id` → `app_user.id` na mesma transação.
- **Decisão 2**: remoção de EVERYONE usa child `EVERYONE_REVOKE` em qualquer endpoint (CHECK `chk_acl_audit_event_subject_action` de `V20260924002`); `GRANT_REMOVED` fica restrito a `COMPANY_USER`/`ORGANIZATION_GROUP`.
- **Decisão 3**: desvios aceitos registrados como DEV-01..DEV-05 (bridge `LEGACY_INTERNAL_DTO` até B6.2, guardrail 409 de último `MANAGE` sem reserva de audit, `setInheritance` fora de B6.1, infraestrutura 503, `AclGate` com 4 operações).
- **Decisão 4**: tarefas concluídas, contagens, gates e estado de implementação preservados; Delta Specs e Brain atualizados.
- **Código, migrations, testes e frontend**: nenhuma alteração.

### 11.2 Reconciliação documental 2026-09-25 (ADR-020)

- **Escopo**: somente documentação e governança. `PROPOSAL.md`, `SPEC.md`, `PLAN.md`, `TASKS.md`, `JIRA_BOARD.md`, `.agents/rules/backend-coding-standards.md` e `workflow-state.json` (campos de estado).
- **Decisão 1**: as cinco entradas de projeção multi-window (`FolderServiceImpl.filter`/`children`/`tree`/`documentsInFolder` e `DocumentServiceImpl.filter`) usam `@Transactional(propagation = REQUIRED, readOnly = true, isolation = REPEATABLE_READ)`.
- **Justificativa**: o total exato de C2 exige que as janelas de candidatos leiam um snapshot MVCC único; sob `READ_COMMITTED` cada statement vê snapshot próprio, o total deixa de ser o tamanho exato do conjunto visível, o tie-breaker pode repetir/omitir linha e a detecção de janela inconsistente por `id` duplicado perde sinal confiável.
- **Decisão 2**: duplicata de `id` entre janelas, 11ª janela/estouro de 1.000 candidatos, deadline estourado, `WindowOutcome` nulo e falha de query falham fechados em 503 genérico, sem página nem total parcial, com log estruturado sem PII.
- **Decisão 3**: nenhuma outra query muda de isolamento; todas as demais leituras de `document`/`access-control` permanecem em `SUPPORTS` ou no default do container. Propagar `REPEATABLE_READ` além das cinco entradas é bug e exige SPEC nova.
- **Decisão 4**: exceção registrada como DEV-06, com limite e condição de saída em SPEC §3.3, e aplicada como delta em `.agents/rules/backend-coding-standards.md` sem remover a prescrição genérica `SUPPORTS`/`NOT_SUPPORTED` de leitura.
- **Decisão 5**: `REPEATABLE_READ` é complemento do `grantRevision` de B7.2, não substituto — consistência intra-request aqui, consistência inter-request no snapshot de cursor.
- **Decisão 6**: débitos não bloqueantes de B7.1 catalogados (scanner duplicado, ancestrais dispersos, `resolveCurrentNumber` e `listVersions` pré-existentes) em `.spec/tech-debts/acl-secure-by-default/TASKS.md`; nenhum deles fecha nem bloqueia batch, fase ou gate.
- **Código, migrations, testes e frontend**: nenhuma alteração.
