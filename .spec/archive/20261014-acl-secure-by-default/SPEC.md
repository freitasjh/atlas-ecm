# Architecture & Software Specification — `acl-secure-by-default`

> **ID**: `acl-secure-by-default`
> **Status**: `Approved / Planning` — aprovação humana em 2026-09-23; implementação não iniciada
> **Author**: sdd-compiler / orchestrator
> **Date**: 2026-09-23
> **Source**: `PROPOSAL.md`, decisões humanas vinculantes, auditoria pós-E1 e `workflow-state.json`
> **Domínio**: `access-control` com integração coordenada de `document`
> **Escopo desta revisão**: somente documentos e governança; nenhum código, migration ou `TASKS.md` foi alterado. Opção A aprovada; `workflow-state.json` registra `Ready for TASKS generation`, com TASKS pendente de autorização humana.

---

## 1. Objetivo e Escopo

O ACL de nó deve ser default-deny, sem bypass de role, plataforma ou configuração. Um recurso só é visível quando o solicitante tem `READ` efetivo. Toda rota de conteúdo exige L1 `@HasPermission` e L2 `AclGate.require`.

Esta SPEC define contrato, arquitetura, dados, eventos, testes e rollout. Não declara implementação executada.

### 1.1 Objetivos

1. Remover fail-open de L2 e tornar qualquer kill-switch fail-closed.
2. Fechar roots novas e normalizar roots existentes com `MANAGE` comprovado.
3. Tornar `EVERYONE` estritamente opt-in e auditável.
4. Corrigir membership: `ACTIVE` é condição de autorização em cada request.
5. Preservar grants diretos em `GroupMemberRemoved`, sem revogação implícita.
6. Manter registros de grants de membership removida/bloqueada como dormentes, sem purge automático nesta entrega.
7. Resolver total exato com over-fetch limitado, p95 definido e snapshot de grants entre páginas.
8. Expor somente `load`, `require`, `resolvePage` e `filter`.
9. Manter ownership de `folders.inherit_permissions` no bounded context `document`.
10. Impedir rollout incompleto: produção recebe bundle completo e não fases isoladas.
11. Adaptar nominalmente 14 ITs antes de enforcement, com fixture/grant e prova, sem skip.
12. Harmonizar respostas HTTP de segurança ACL pela precedência ADR-018, sem usar 406.
13. Persistir auditoria ACL-local durável e transacional no próprio `access-control`, sem criar API pública adicional.

### 1.2 Fora de escopo

- DENY explícito, ABAC, property-level ACL, DEPARTMENT como sujeito e impersonation.
- Cache Redis/Caffeine, broker externo, outbox e-consumer distribuído.
- E4 versionamento, E7 search como novo BC, E8 lixeira e trilha E9 platform-wide. A auditoria ACL-local durável/transacional é parte desta entrega; E9 apenas consumirá/expandirá esses registros futuramente.
- Alteração de migration aplicada.
- Criação de `TASKS.md` nesta revisão.
- Execução de build, testes, migrations ou deploy.

## 2. Limites e Ownership

| Módulo | Owner | Pode depender de | Não pode fazer |
|---|---|---|---|
| `access-control/api` | contratos, VOs, subjects, paths, eventos | `commons/api`, APIs de identidade/organização/company | JPA, servlet, `document/impl` |
| `access-control/impl` | grants, gate, chain, manifest, listeners | próprio `api`, APIs necessárias, `commons/impl` | importar `document/impl` |
| `access-control/dbupdate` | `node_grant`, manifest, proveniência e persistência de snapshot/revision | Flyway e domínio access-control | alterar DDL/tabela `folders` |
| `access-control/web/internal` | HTTP, DTOs, mapper | `access-control/api` | repository ou gate paralelo |
| `document/api` | contratos de Folder/Document/Version | `commons/api` | implementar ACL em controller |
| `document/impl` | recurso, path, estado e `folders.inherit_permissions` | `document/api`, `access-control/api` | acoplar `access-control/impl` |
| `document/dbupdate` | schema e normalização de `folders` exclusivamente em `backend/document/dbupdate/src/main/resources/db/migration/document/` | Flyway e domínio document | colocar migration de `folders` em access-control |
| `bootstrap` | config, locations, readiness e harness | módulos explicitamente agregados | regra ACL em controller |

Toda query de ACL, grant, sujeito, membership, evento e listagem inclui `company_id` do contexto ou do recurso já validado. `resource_id` permanece lógico entre `FOLDER` e `DOCUMENT`; existência e tenant são validados por `document` antes do gate.

### ADR-021 — Retenção do identificador cross-tenant em `acl_audit_event`

Decisão de produto/privacidade registrada em 2026-09-26 (origem: review B8.1, item 🟡-4; ciclo `acl-subject-anti-oracle`). **Nenhum código, migration, teste ou frontend muda** — o comportamento já implementado é o decidido; o que faltava era o registro na fonte de verdade.

O anti-oracle de sujeito (ADR-018, RF-SEC-05) recusa com `404` genérico uma concessão cujo sujeito pertence a outro tenant. Como a negação é um evento de segurança (OWASP A09), `PermissionApplicationServiceImpl` grava a operação `REJECTED` com `error_code = 'ACL_SUBJECT_CROSS_TENANT'` e um child por sujeito em `acl_audit_event`, persistindo — para `subject_type = 'COMPANY_USER'` — o identificador do tenant sondado, com `retention_until` de 7 anos.

**Decisão: o identificador cross-tenant é retido, e a retenção é declarada, não acidental.**

1. **Finalidade limitada e declarada** — a linha existe exclusivamente para responder "quem sondou um identificador de outro tenant, quantas vezes, por qual recurso". Não é usada para autorização, não alimenta o gate de permissão, não é exposta em resposta de API e não é copiada para outra tabela. Nenhuma leitura de ACL consulta `acl_audit_event`.
2. **Pseudonimização** — `subject_user_id` é identificador interno de membership (`company_user.id`), não dado pessoal direto. A linha não contém PII direta; a associação `company_user → app_user → nome/e-mail` existe em `identity` e nenhuma consulta de auditoria a percorre. Relatório que precise exibir identidade resolve a associação **no momento da leitura**, sob controle de acesso, nunca materializada na tabela.
3. **Base legal e necessity test** (OWASP / LGPD art. 7º IX e art. 46) — legítimo interesse em detectar/investigar sondagem cross-tenant; retenção de 7 anos, o mesmo prazo já adotado nas duas tabelas de auditoria ACL (SPEC §6.3 / RF-SEC-27). Sem base para retenção maior; sem purge automático (purge futuro exige SDD próprio).
4. **Ausência de transferência** — o dado não sai do tenant audited; a linha vive em `acl_audit_event`, no mesmo banco e no mesmo `company_id` de quem sondou. Exportação para analytics é vedada sem SDD próprio.
5. **Direito de descarte** — pedido de eliminação do titular (LGPD art. 18) **não** é atendido por cascade nesta tabela (destruiria a prova de segurança); o procedimento correto é anonimização de `subject_user_id` preservando linha/`occurred_at`/`resource_id`, e **não existe ainda** — pendência de produto, não dívida de código.

**O que NÃO muda:** nenhuma migration, coluna, CHECK, índice, código, teste ou frontend.

**Efeito de leitura e pendências declaradas.** Consumidores **devem filtrar por `outcome`**: a mesma linha que carrega o identificador cross-tenant carrega `EVERYONE_EXPOSE` com `outcome = 'REJECTED'` (ADR-019 §2), e uma contagem de `event_action = 'EVERYONE_EXPOSE'` sem `AND outcome = 'SUCCESS'` reporta exposição pública inexistente. Pendências de produto registradas: (a) procedimento de anonimização por pedido do titular; (b) definição de quem pode ler `subject_user_id` em relatório de auditoria — ambas exigem SDD próprio.

**Obrigação de revisões futuras:** reter por mais de 7 anos, copiar para fora de `acl_audit_event` ou expor em resposta de API é mudança de produto e exige ADR nova, não ajuste de implementação.

**Rastreabilidade:** comportamento observado por `SubjectTenantIT`; consumo por `outcome` em `PermissionApplicationServiceImpl#rejectedEvents`; retenção de 7 anos em SPEC §6.3 / RF-SEC-27.

## 3. Decisões e ADRs

### ADR-012 — `node_grant` lógico entre recursos

`node_grant` aceita exatamente um sujeito entre `company_user`, `organization_group` e `EVERYONE`. A referência de recurso é lógica; não há FK cross-BC para `folders` ou `documents`. Níveis são cumulativos: `READ=1`, `WRITE=2`, `DELETE=3`, `MANAGE=4`.

### ADR-013 — L1 e L2 independentes

L1 continua no `PermissionInterceptor` e no catálogo. Conteúdo sempre exige `@HasPermission` e `AclGate.require`. Role, `PLATFORM_*`, suporte e configuração não ignoram L2.

### ADR-014 — Herança e break

A cadeia percorre o nó atual até o primeiro ancestral com `inherit_permissions=false`, incluindo esse ancestral. O nó fechado considera somente o próprio grant. Break exige `MANAGE` no nó e no pai, grant próprio e proteção do último `MANAGE`.

### ADR-015 — Isolamento de plataforma

Acesso a conteúdo de cliente exige company context e ACL normal. Token sem company, empresa divergente ou recurso cross-tenant resulta em resposta anti-oracle 404.

### ADR-016 — Kill-switch fail-closed

`atlas.acl.enforcement.enabled`, se mantido durante transição, tem default obrigatório `true`. `enabled=false` não libera L2: deve falhar startup/readiness ou negar todo acesso. Não existe bypass emergencial silencioso.

Rollback antes de tráfego usa snapshot testado. Depois de tráfego usa migration compensatória aprovada. A flag não é mecanismo normal de operação nem rollback.

### ADR-017 — `AclGate` e over-fetch limitado

O gate tem pipeline único `load -> require -> filter`, com API pública exatamente:

| Operação | Responsabilidade |
|---|---|
| `load` | validar company, recurso, path e snapshot de entrada; 404 anti-oracle |
| `require` | validar `ACTIVE` membership, exigir nível e aplicar C1/C3/C5 |
| `resolvePage` | resolver janela de candidatos em batch, sem total heurístico |
| `filter` | filtrar READ, projetar página e total pós-filtro |

`AclChainBuilder` é único. Cada janela e cada `IN` têm no máximo 100 IDs. O limite conservador é 10 janelas/1.000 candidatos por operação. O gate de performance usa PostgreSQL 16 sem cache, dataset determinístico de 1.000 candidatos, página 100, 5 aquecimentos seguidos de 30 execuções medidas, p95 máximo de 500 ms e timeout rígido de 750 ms por operação. A 11ª janela, timeout ou estouro do budget falha fechado, sem página/total parcial, retornando 503 genérico e registrando métrica/auditoria. Estouro de p95 no conjunto de aceitação bloqueia rollout.

A paginação é consistente sob snapshot lógico de grants. `grantRevision` nasce de contador monotônico tenant-scoped incrementado na mesma transação que persiste qualquer alteração de grant; cliente não pode fornecê-lo. A revisão e os dados imutáveis do cursor são persistidos no armazenamento de snapshot do `access-control`, com expiração de 15 minutos, e o cursor carrega `companyId`, hash de filtros, última chave determinística e `grantRevision`. Todas as páginas usam a mesma revisão. Se a revisão mudar ou expirar, responder `ACL_SNAPSHOT_CHANGED` e falhar fechado; nunca misturar estados de grants.

### ADR-018 — Exceção HTTP ACL

O contrato geral de validação não pode decidir autorização por conveniência. O payload canônico de cada grant usa capabilities:

```json
{"permissions":["READ","WRITE","DELETE","MANAGE"]}
```

O array pode representar qualquer subconjunto cumulativo não vazio. `level` e booleanos `read`/`write` não são entradas aceitas; o nível persistido é derivado do maior capability e implica todos os inferiores. Assim, `permissions:["READ","WRITE"]` é normalizado como READ+WRITE e equivale a `level=WRITE` no estado persistido.

A precedência é determinística quando mais de uma condição falha:

1. `400` — JSON malformado, tipo/formato inválido ou campo estrutural obrigatório ausente, como `grants` ou `permissions` em um grant.
2. `401` — token ausente, inválido ou expirado.
3. `404` — recurso/contexto/company inválido, cross-tenant, sem `READ`, grant de outro nó ou sujeito inválido; resposta anti-oracle equivalente à inexistência.
4. `403` — L1 não satisfeito ou nível superior necessário, somente depois de `READ` confirmado.
5. `422` — semântica ACL, incluindo capabilities não cumulativos, shape alternativo não canônico e confirmação condicional de EVERYONE.
6. `409` — `LAST_MANAGE_REQUIRED`, idempotency key reutilizada com fingerprint diferente ou conflito serializado de estado; a chave só é avaliada depois de 400, 401, 404, 403 e 422.
7. `503` — budget, snapshot ou `acl_audit_operation`/`acl_audit_event` indisponível; resposta genérica e sem revelar existência.

Regras semânticas específicas:

- `permissions:["WRITE"]` isolado, `level:"WRITE"` isolado ou `write:true` com `read` ausente/null/false retornam `422 ACL_LEVEL_NOT_CUMULATIVE`, com zero alteração no replace-set e zero grant persistido.
- `confirmPublicExposure` ausente, null ou false quando o payload contém EVERYONE retorna `422 EVERYONE_CONFIRMATION_REQUIRED`; é a única ausência condicional classificada como semântica 422, não estrutural 400.
- Nenhuma falha semântica ou de auditoria persiste parte do replace-set. A primeira categoria da cadeia prevalece.
- `406` nunca é resposta de erro ACL.

Esta é exceção deliberada e formal à regra genérica de validação. Os Delta Specs em §14 devem atualizar `.agents/rules/backend-coding-standards.md` e `.agents/rules/security-standard.md` antes da implementação. Nenhuma migration ou handler pode converter silenciosamente 422 em 400/406.

**Anti-oracle de sujeito e envelope de auditoria (ADR-021 / RF-SEC-05).** O anti-oracle de sujeito é produzido por **ausência** de linha (lookup `id AND company_id`), nunca por normalização de exceção. A negação é **fail-open quanto à própria auditoria** — indisponibilidade da auditoria **não** transforma a negação em `503` — e a **mutação é fail-closed `503`**. O envelope `503 "ACL audit transaction failed"` é **contrato, não bug**: é proibido "corrigi-lo" para o `404` anti-oracle, porque isso recriaria o oráculo.

### ADR-019 — Reconciliação B6.1: identidade persistida do ator e matriz de audit de EVERYONE

Decisão humana de 2026-09-25, aplicada à documentação depois que o schema real e o `PermissionApplicationServiceImpl` existiram. Nenhum código, migration, teste ou frontend muda: os dois fatos abaixo já são o estado real do banco e da implementação, e a documentação é que estava divergente.

**1. `node_grant.granted_by` persiste `app_user.id`.** `V20260912001__create_access_control.sql` define `granted_by UUID REFERENCES app_user(id) ON DELETE SET NULL`; portanto o dado persistido é o identificador do usuário global e **não** o `company_user.id`. `PermissionApplicationServiceImpl` resolve `actor_company_user_id` → `app_user.id` na mesma transação da escrita e atribui o resultado a `granted_by`.

- **Ator de negócio** permanece `company_user`: é o portador do contexto de tenant, da membership `ACTIVE` e de `acl_audit_operation.actor_company_user_id`.
- **Provenance do grant** referencia `app_user`: `granted_by` é quem executou, no nível global de identidade.
- Leitura de auditoria que exige autor de negócio usa `company_user`; leitura de provenance do grant usa `app_user`. Os dois identificadores não são intercambiáveis em nenhum contrato, filtro, índice ou payload.

**2. Remoção de EVERYONE usa `EVERYONE_REVOKE` em qualquer endpoint.** O CHECK `chk_acl_audit_event_subject_action` de `V20260924002__create_acl_audit.sql` admite, para `subject_type = 'EVERYONE'`, somente `EVERYONE_EXPOSE` e `EVERYONE_REVOKE`; `GRANT_REMOVED` é recusado pelo banco. A linha "DELETE grant endpoint → child `GRANT_REMOVED`, inclusive EVERYONE" das versões anteriores de SPEC/PROPOSAL/PLAN/TASKS/JIRA_BOARD está revogada por esta ADR.

- No DELETE de grant EVERYONE, `acl_audit_operation.action` continua `GRANT_DELETE` e o child é `EVERYONE_REVOKE`.
- `GRANT_REMOVED` permanece válido somente para `subject_type` `COMPANY_USER` e `ORGANIZATION_GROUP`.
- O CHECK do banco é a fonte normativa; a matriz em §3.1 deve concordar com ele, nunca o contrário.

**Efeito de leitura:** `EVERYONE_REVOKE` não distingue, isoladamente, remoção por replace-set de remoção por DELETE grant. O endpoint de origem continua identificável por `acl_audit_operation.action` (`GRANT_REPLACE` vs `GRANT_DELETE`), por `correlation_id` e por `occurred_at`. Nenhum novo valor de catálogo é criado.

### ADR-020 — Projeção multi-window em `REPEATABLE_READ` (B7.1)

Decisão humana de 2026-09-25, aplicada à documentação depois que `FolderServiceImpl`/`DocumentServiceImpl` implementaram a projeção exata de B7.1. Nenhum código, migration, teste ou frontend muda: a anotação já é o estado real da implementação e a documentação é que prescrevia `SUPPORTS`/`READ_COMMITTED` implícito para toda leitura.

**1. As cinco entradas de projeção multi-window declaram `Isolation.REPEATABLE_READ` com `readOnly = true`.** Todas declaram `@Transactional(propagation = Propagation.REQUIRED, readOnly = true, isolation = Isolation.REPEATABLE_READ)`.

| Serviço | Método | Operação |
|---|---|---|
| `FolderServiceImpl` | `filter` | `folders.filter` |
| `FolderServiceImpl` | `children` | `folders.children` |
| `FolderServiceImpl` | `tree` | `folders.tree` |
| `FolderServiceImpl` | `documentsInFolder` | `folders.documentsInFolder` |
| `DocumentServiceImpl` | `filter` | `documents.filter` |

**2. Por que snapshot único é requisito, não otimização.** A projeção exata (C2) emite, para uma única requisição, uma sequência de janelas de candidatos de no máximo `ACL_WINDOW_SIZE` (100) linhas, ordenadas por `createdAt DESC, id ASC`, mais uma resolução ACL em lote por janela. Sob `READ_COMMITTED` — default do PostgreSQL e o que `SUPPORTS` herda — **cada statement** recebe snapshot próprio: linha confirmada entre janelas some da janela seguinte, linha nova entra no meio da ordenação e a repetição de `id` entre janelas fica indistinguível de dado real. Consequências: `total` deixa de ser o tamanho exato do conjunto visível (C2 violada), a mesma chamada pode repetir ou omitir linha (C9/tie-breaker violado) e a detecção de janela inconsistente por `id` duplicado — que é justamente o gatilho de 503 — perde sinal confiável. Com `REPEATABLE_READ` as janelas leem **um** snapshot MVCC, o conjunto de candidatos é estável, o total é exato por construção e a ordenação é determinística dentro da requisição.

**3. Escopo deliberadamente estreito.** Nenhuma outra query muda. Todas as demais leituras de `document`/`access-control` — inclusive `DocumentVersionService.listVersions`, `DocumentServiceImpl.findById` e as operações de escrita — permanecem em `SUPPORTS` ou no default do container. Motivo: `REPEATABLE_READ` mantém snapshots long-lived, amplia custo de vacuum e risco de serialização quando aplicado a leituras que não precisam de consistência multi-statement; a exceção só é paga onde a exatidão do total a exige. Ampliar o isolamento além das cinco entradas é bug, não evolução.

**4. Fail-closed obrigatório.** Dentro do snapshot único, qualquer uma destas condições responde **503 genérico, sem página parcial e sem total inventado** (C2/C9):

- `id` repetido entre janelas ou candidato `null` — janela inconsistente;
- 11ª janela ou estouro de `ACL_MAX_CANDIDATES` (10 janelas/1.000 candidatos) — budget exceeded;
- deadline estourado — `acl_projection_timeout`, respeitando o budget rígido de 750 ms do gate;
- `WindowOutcome` nulo ou com `levels`/`items` nulos;
- window `null` ou maior que `ACL_WINDOW_SIZE`, e qualquer falha de query.

Logs estruturados `acl_projection`, `acl_projection_inconsistent`, `acl_projection_budget_exceeded`, `acl_projection_timeout` e `acl_projection_failed` registram operação, company, janelas, candidatos e duração, sem PII. O 503 nunca revela existência de recurso (anti-oracle, ADR-018).

**5. Relação com B7.2 (ADR-017).** `REPEATABLE_READ` garante consistência **intra-request**. O `grantRevision`/snapshot de cursor de B7.2 garante consistência **inter-request** entre páginas. São complementares: o primeiro é pré-requisito do total exato, o segundo é pré-requisito da multi-página. Nenhum dos dois substitui o outro.

**6. Exceção registrada ao padrão de transação.** `.agents/rules/backend-coding-standards.md` prescreve `SUPPORTS`/`NOT_SUPPORTED` para leituras. Esta ADR é a exceção formal e limitada: `REPEATABLE_READ` é obrigatório **apenas** nas cinco entradas da tabela acima, e qualquer propagação além desse conjunto exige SPEC nova. Desvio catalogado como **DEV-06**; o Delta Spec de §14 atualiza a regra com o limite explícito.

## 3.1 Matriz normativa de audit action

| Endpoint/operação | Intenção | Operation `action` | Child `event_action` | Conteúdo e outcome |
|---|---|---|---|---|
| PUT replace-set | Replace-set completo | `GRANT_REPLACE` sempre, mesmo quando remove/add/change | `GRANT_ADDED` ausente→presente; `GRANT_UPDATED` presente→presente com mudança efetiva/manutenção; `GRANT_REMOVED` presente→ausente | `SUCCESS` com mutation atômica ou `REJECTED` sem mutation |
| PUT com EVERYONE | Adicionar/manter exposição ou remover | `GRANT_REPLACE` | `EVERYONE_EXPOSE` para exposição adicionada/mantida; `EVERYONE_REVOKE` para remoção | `REJECTED` com levels null e zero grant se confirmação falhar |
| DELETE grant endpoint | Remover grant | `GRANT_DELETE` | `GRANT_REMOVED` para `COMPANY_USER`/`ORGANIZATION_GROUP`; `EVERYONE_REVOKE` para `EVERYONE` (ADR-019 §2 — CHECK `chk_acl_audit_event_subject_action`) | `SUCCESS` ou `REJECTED` sem mutation |
| Inheritance endpoint | Alterar herança | `GRANT_INHERITANCE` | `GRANT_UPDATED` para mudança efetiva — contrato de destino, não entregue em B6.1 (DEV-03) | `SUCCESS` ou `REJECTED` sem mutation |
| Membership/group revoke | Revogar acesso | `REVOCATION` | `GRANT_REMOVED` somente se revogação remove/invalida grant | `GroupMemberRemoved` preserva grant direto e não gera remoção |
| Move | Resetar grants por movimento | `MOVE_RESET` | `GRANT_REMOVED` para cada grant removido | `SUCCESS` ou `REJECTED` sem mutation |

Toda operation tem `action`; todo child tem `event_action` e `outcome`. Catálogos fechados: operation action = `GRANT_REPLACE`, `GRANT_INHERITANCE`, `GRANT_DELETE`, `REVOCATION`, `MOVE_RESET`; child event_action = `GRANT_ADDED`, `GRANT_UPDATED`, `GRANT_REMOVED`, `EVERYONE_EXPOSE`, `EVERYONE_REVOKE`, `UNKNOWN`. `UNKNOWN` é exclusivo de child subject irreconhecível, nunca operation. `EVERYONE` em operação rejeitada tem `event_action=EVERYONE_EXPOSE`, `previous_level=NULL`, `new_level=NULL` e `confirm_public_exposure=false` quando aplicável.

A classificação do child é função de `subject_type`, não do endpoint: `subject_type=EVERYONE` só admite `EVERYONE_EXPOSE`/`EVERYONE_REVOKE` em qualquer endpoint (ADR-019 §2), enquanto `subject_type=COMPANY_USER`/`ORGANIZATION_GROUP` só admite `GRANT_ADDED`/`GRANT_UPDATED`/`GRANT_REMOVED`. O par (`subject_type`, `event_action`) é validado por CHECK no banco; nenhuma linha desta matriz pode exigir combinação recusada por `chk_acl_audit_event_subject_action`.

## 3.2 Rejeição, idempotência, transação e resposta

A precedência é `400 → 401 → 404 → 403 → 422 → 409 → 503`.

- Parse/structural 400: não calcula fingerprint, não reserva `(company_id,idempotency_key)`, não grava audit.
- Semantic invalid, incluindo EVERYONE confirmation ausente/null/falsa: 422 antes de 409; calcula fingerprint determinístico, reserva key quando livre, grava operation+child `REJECTED` em transação de auditoria própria e faz zero grant.
- Replay mesma key + mesmo canonical fingerprint: devolve exatamente status e body code original, inclusive 422; não grava nova operation/event e não muta grant.
- Replay mesma key + fingerprint diferente: 409 `IDEMPOTENCY_KEY_REUSED`, sem nova operation/event e sem mutation.
- Key ocupada por REJECTED + nova request semanticamente válida: 409 `IDEMPOTENCY_KEY_REUSED`, sem nova operation/event; exige nova key.
- 401/403/404: precedência antes de idempotência; não reservam key nem auditam subjects. Somente log de segurança sem PII é permitido. 400 segue a mesma ausência de audit.
- `SUCCESS`: operation, child events, grant mutation e `grantRevision` commitam juntos.
- `REJECTED`: rejection audit-only em transação própria; falha dessa gravação vira `FAILED`, rollback local e 503.
- `FAILED`: falha de infraestrutura/grant/operation/child após início de transação causes rollback integral, zero operation/event/grant/revision local e resposta 503. Após rollback, tenta evento estruturado `FAILED` em storage secundário best-effort; falha do logger não cria row local. Log secundário nunca autoriza/revoga.
- Testes futuros: falha injetada em grant, operation e child; provar zero rows, 503, log secundário e ausência de alteração de autorização. IT de FK tenta child com operation de outra company e espera rejeição, sem child row.

O fingerprint canônico inclui company/resource/action e effective payload; subjects são deduplicados e ordenados por `subjectType+subjectId`, capabilities são ordenadas/deduplicadas, serialização UTF-8 é estável e o hash é SHA-256 sem PII/secrets. Fingerprint é calculado após parse/estrutura e antes de reuso 409; validação semântica vem antes de 409.

## 3.3 Registro de desvios aceitos

Desvios de implementação assumidos conscientemente contra o contrato ideal desta SPEC. Cada um é aceito com limite explícito: nenhum é permanente por omissão e nenhum pode ser excedido sem novo SDD.

| ID | Desvio | Justificativa | Limite e condição de saída |
|---|---|---|---|
| DEV-01 | `NodeGrantServiceImpl` aceita o DTO interno legado, declarado como `AclPayloadContract.LEGACY_INTERNAL_DTO`, e normaliza `level` nas capabilities cumulativas equivalentes antes de delegar ao serviço de aplicação | B6.1 entrega o serviço único de escrita; os DTOs de `access-control/web/internal` ainda são os legados e não podem mudar nesta revisão | Bridge **até B6.2**; removido quando `GrantSaveRequestDTO`/`GrantSaveItemDTO` usarem `permissions` canônico. Legacy nunca concede acesso sem audit |
| DEV-02 | Guardrail de último `MANAGE` responde 409 `LAST_MANAGE_REQUIRED` dentro do lock **sem** reservar `(company_id,idempotency_key)` e **sem** gravar `acl_audit_operation`/`acl_audit_event` | 409 é estado conflitante decidido pela precedência ADR-018; reservar key aqui faria toda tentativa inválida de remoção consumir idempotency key e produzir audit sem mutation | Aceito até B6.2; auditoria de 409 de estado exige SDD próprio com subject e action normativos |
| DEV-03 | `setInheritance` permanece fora do contrato de escrita B6.1 | `folders.inherit_permissions` é agregado owned por `document`; `GRANT_INHERITANCE` não tem child subject definido e nenhum CHECK admite `GRANT_UPDATED` para um subject de herança | Aceito até existir subject normativo para `GRANT_INHERITANCE` em SDD próprio; nunca muta sem atomicidade de audit |
| DEV-04 | Falha de infraestrutura na escrita causa rollback integral, 503 genérico, zero rows locais e log secundário `FAILED` best-effort | ADR-018 posiciona 503 como indisponibilidade; o log secundário nunca autoriza nem revoga e não substitui row local | Permanente nesta entrega |
| DEV-05 | `AclGate` expõe exatamente 4 operações (`load`, `require`, `resolvePage`, `filter`), sem sinônimos e sem alias | Superfície congelada em B5.1 (26/26 checagens de reflexão); sinônimos reabrem divergência de gate e duplicam caminho de autorização | Permanente; qualquer operação nova exige SPEC e revisão de superfície |
| DEV-06 | As cinco entradas de projeção multi-window (`FolderServiceImpl.filter`/`children`/`tree`/`documentsInFolder` e `DocumentServiceImpl.filter`) usam `Isolation.REPEATABLE_READ` em vez de `SUPPORTS`, contrariando a prescrição genérica de leitura de `.agents/rules/backend-coding-standards.md` | O total exato de C2 só é construível se as janelas de candidatos leem um snapshot MVCC único; sob `READ_COMMITTED` cada statement vê snapshot próprio e total, tie-breaker e detecção de janela inconsistente perdem garantia (ADR-020 §2) | Exceção **limitada às cinco entradas** da tabela ADR-020 §1; propagar `REPEATABLE_READ` a qualquer outra query é bug e exige SPEC nova. Revisto em B7.2 junto do `grantRevision`, que adiciona consistência inter-request em vez de substituir esta |

Nenhum desvio pode ser usado para clicar checkbox, marcar fase como concluída ou dispensar gate. Divergência entre esta tabela e o código é bug, não desvio novo.

## 4. Regras Canônicas C1–C9

### C1 — Sem READ válido é objeto inexistente

- `READ` é cumulativamente inferior a `WRITE`, `DELETE` e `MANAGE`.
- O contrato canônico é a lista `permissions` de cada grant. `permissions:["WRITE"]` isolado, shape `level:"WRITE"` isolado ou `write:true` com `read` ausente/null/false é semanticamente inválido: 422 `ACL_LEVEL_NOT_CUMULATIVE`, zero alteração no replace-set e nenhum grant persistido.
Capabilities explícitos `["READ","WRITE"]`, `["READ","WRITE","DELETE"]` e `["READ","WRITE","DELETE","MANAGE"]` são normalizados, respectivamente, como READ+WRITE (`level=WRITE`), READ+WRITE+DELETE (`level=DELETE`) e READ+WRITE+DELETE+MANAGE (`level=MANAGE`). Não existe estado persistido “nível superior sem READ”.
- `level` persistido é valor derivado, nunca aceito como payload de entrada. Formas alternativas são reconhecidas apenas para produzir 422 determinístico e não são convertidas em autorização válida.
- Ausência de grant, grant expirado e `READ` inválido resultam em 404 genérico para leitura.
- `403` só ocorre após `READ` confirmado e quando a operação exige nível maior, como listar grants com `MANAGE`.
- Listas omitem item sem READ; resposta não confirma existência.
- Testes devem cobrir payload canônico válido, capabilities WRITE isolado, shapes level/write alternativos, ausência, expiração e normalização, nunca aceitando “WRITE sem READ” como permissão persistida.

### C2 — Total pós-filtro exato

- `Page.totalElements` e qualquer `total` representam exatamente o conjunto visível.
- `adjustedTotal`, subtração heurística e estimativa são proibidos.
- Ordenação inclui tie-breaker estável.
- Total e páginas usam cursor/snapshot lógico de grants.
- Se budget, snapshot ou query falhar, não retornar página parcial nem total inventado.
- A projeção multi-window (`folders.filter`, `folders.children`, `folders.tree`, `folders.documentsInFolder`, `documents.filter`) roda em `Isolation.REPEATABLE_READ` para que todas as janelas leiam um único snapshot e o total seja exato por construção; duplicata, budget, deadline e falha de query falham fechados em 503 sem página nem total parcial (ADR-020). Todas as demais leituras permanecem em `SUPPORTS`.

### C3 — DRAFT não herda

DRAFT exige `READ` efetivo no próprio documento. Herança de pasta/root não promove DRAFT. Grant direto READ ou superior torna DRAFT visível; ausência de READ direto segue C1.

### C4 — L1 e L2 sempre

Todo endpoint de conteúdo tem `@HasPermission` e L2. Nenhum service público aceita bypass. Falha de repositório, configuração ou catálogo falha fechado.

### C5 — Herança inclusiva

O grant do primeiro ancestral com `inherit_permissions=false` participa; avós não. Nó fechado usa somente o próprio grant. A origem vencedora e `inherited` são determinísticos.

### C6 — Break e último MANAGE

Break exige MANAGE no nó e pai, grant próprio válido e lock transacional. Remover último MANAGE de nó fechado retorna 409 e não altera persistência.

### C7 — PUT replace-all serializado

`PUT /permissions` substitui o conjunto completo, é idempotente e serializado por company/type/resource. A transação relê, valida e substitui tudo; não deixa union/intersection parcial. Constraint conflict vira 409 controlado.

### C8 — Sujeito e company filter

USER/GROUP deve pertencer ao mesmo company. EVERYONE é tenant-scoped. Toda query, delete, grant, evento e validação usa company filter e parâmetros vinculados. Divergência é 404 genérico.

### C9 — Batch e janelas

Cada janela e `IN` possui no máximo 100 IDs. Não há query ACL por item. O gate usa 1.000 candidatos, 10 janelas, 5 aquecimentos + 30 execuções, p95 <=500 ms e timeout 750 ms. A 11ª janela, timeout ou snapshot inconsistente falham closed. A métrica deve registrar candidatos, janelas, duração, revisão e motivo de falha sem PII.

## 5. Membership, Grupos e Retenção

### 5.1 Regra por request

Toda autorização L2 consulta status de membership do `companyUserId` e exige `ACTIVE`. Evento é sinal de manutenção, nunca fonte única de autorização. Falha ao consultar status nega acesso e registra falha segura.

| Evento/estado | Grants diretos | Acesso | Retenção/purge |
|---|---|---|---|
| `GroupMemberRemoved` | Preservados | Group membership deixa de contar; grant direto continua efetivo | Não purgar por este evento |
| `CompanyMembershipRemoved` | Retidos como dormentes | Negado na requisição seguinte e enquanto não ACTIVE | Sem purge automático nesta entrega |
| `CompanyMembershipBlocked` | Retidos como dormentes | Negado na requisição seguinte e enquanto não ACTIVE | Sem purge automático nesta entrega |
| Membership reativada `ACTIVE` | Grants existentes são reavaliados; não há concessão implícita | Passa a valer apenas se READ efetivo e demais invariantes | Purge futuro somente procedimento auditado |
| `GroupDeleted` | Grants de sujeito grupo podem ser removidos | Sujeito grupo não resolve mais | Grants diretos de usuários permanecem |

Não existe purge automático, TTL ou remoção silenciosa nesta entrega. Qualquer purge futuro exige aprovação de retenção, auditoria, dry-run, snapshot e migration/procedimento próprio.

### 5.2 Idempotência

`processed_event` usa `(consumer, idempotency_key)`. Revogação de `GroupDeleted` e registro de evento occurrem na mesma transação. Replay é no-op. `GroupMemberRemoved` não executa delete de grant e não marca revogação de acesso.

## 6. Roots, EVERYONE e Procedência

### 6.1 Root fechada

- Root só é criada por onboarding/seeder explícito.
- Criação da root, `inherit_permissions=false` e grants `MANAGE` para `COMPANY_ADMIN` ativo e creator válido ocorrem em uma única transação; qualquer falha faz rollback integral.
- Provisionamento usa chave de idempotência por operação/company. Retry não duplica root, creator ou MANAGE grants.
- Nunca `EVERYONE` automático.
- Root sem `MANAGE` bloqueia rollout e exige reparo humano documentado, autorizado e auditado; reparo não usa criação implícita nem default EVERYONE.
- GET/list/tree não criam root. `loadOrCreateRootRead` é proibido.

### 6.2 EVERYONE opt-in

EVERYONE somente via `PUT permissions` explícito de ator com MANAGE, sem criar quinta operação pública. O grant EVERYONE no payload canônico exige `confirmPublicExposure=true`; `false`, null ou ausente retorna 422 `EVERYONE_CONFIRMATION_REQUIRED`, não persiste nada e registra outcome `REJECTED`. A resposta de sucesso inclui warning estruturado `warnings[]` com código `EVERYONE_PUBLIC_EXPOSURE`. Grant aceito sempre recebe `grant_origin=MANUAL` e `granted_by` = `app_user.id` do ator, resolvido de `actor_company_user_id` na mesma transação (ADR-019 §1; FK `granted_by → app_user(id)` em `V20260912001`). O ator de negócio permanece o `company_user` do contexto e da membership `ACTIVE`; `granted_by` é provenance de identidade global e não substitui `actor_company_user_id` em auditoria.

Testes negativos obrigatórios: flag ausente/null/falsa, ator sem MANAGE, recurso cross-tenant, sujeito/empresa inválidos, retry e falha de auditoria; todos devem falhar fechado e não persistir grant. Grant EVERYONE manual existente só é preservado na normalização quando origem e ator forem confirmados; linhas ambíguas bloqueiam revisão/rollout.

### 6.3 Opção A — auditoria ACL-local durável e transacional em duas tabelas

O bounded context `access-control` persiste auditoria ACL-local para operações de escrita de replace-set, herança, delete, revogação e move, em dois contratos/tabelas, sem criar REST API pública. `AclAuditService`/port vive no contrato interno do módulo; adapters, entities e repositories vivem em `access-control/impl`. Nenhuma quinta operação pública é criada: cada intenção usa endpoint existente e action normativa.

#### 6.3.1 `acl_audit_operation`

Uma linha representa uma operação de escrita (replace-set, inheritance, delete, revoke ou move), não uma lista de subjects:

| Campo | Regra |
|---|---|
| `operation_id` | UUID único; PK e `UNIQUE (operation_id, company_id)` para FK composta |
| `idempotency_key` | Chave obrigatória; UNIQUE por tenant e operação |
| `request_fingerprint` | SHA-256 obrigatório do contrato canônico descrito em §6.3.3 |
| `actor_company_user_id` | UUID do ator autenticado; referência interna opaca |
| `company_id` | UUID tenant; obrigatório em constraints, filtros e índices |
| `resource_type` / `resource_id` | Recurso lógico; tipo validado por CHECK |
| `action` | Catálogo fechado: `GRANT_REPLACE`, `GRANT_INHERITANCE`, `GRANT_DELETE`, `REVOCATION`, `MOVE_RESET`; `EVERYONE_EXPOSE` é exclusivamente `event_action` child |
| `outcome` | `SUCCESS`, `REJECTED` ou `FAILED`; CHECK obrigatório |
| `occurred_at` | Timestamp com timezone no commit lógico |
| `correlation_id` | UUID/identificador estável de correlação; obrigatório |
| `confirm_public_exposure` | Boolean NOT NULL; `true` somente para operação aceita de EVERYONE; `false` para não-EVERYONE ou rejeição de EVERYONE; flag ausente no request nunca é persistida como `true`; não substitui child event |
| `payload_hash` | SHA-256 do payload efetivo normalizado e redigido; obrigatório, sem PII/secrets |
| `error_code` | Código de erro/rejeição quando aplicável; sem mensagem, stack trace ou PII |

`acl_audit_operation` não armazena detalhes de N subjects. Toda operation tem `action` e `outcome`; `UNKNOWN` nunca é action ou outcome de operation. Falha de persistência da operation, child ou grant mutation causa rollback integral, sem incremento de revisão e sem rows locais. Após rollback, storage secundário pode receber log estruturado `FAILED` best-effort; isso nunca autoriza/revoga. Resposta é 503 genérico.

#### 6.3.2 `acl_audit_event`

Uma ou mais linhas filhas representam subjects afetados pela operação. `event_action` é obrigatório e classifica a intenção efetiva do child; a operação pode ter N events. `company_id` é redundante para filtro/índice, mas deve ser igual ao tenant da operation. `FOREIGN KEY (operation_id, company_id)` referencia `acl_audit_operation(operation_id, company_id)`, garantindo isolamento cross-tenant.

| Campo | Regra |
|---|---|
| `event_id` | UUID único; PK |
| `event_action` | Catálogo fechado: `GRANT_ADDED`, `GRANT_UPDATED`, `GRANT_REMOVED`, `EVERYONE_EXPOSE`, `EVERYONE_REVOKE`, `UNKNOWN`; obrigatório |
| `operation_id` / `company_id` | FK composta `(operation_id, company_id)` para operation; company_id redundante para filtro/índice |
| `subject_type` / `subject_id` | `COMPANY_USER`, `ORGANIZATION_GROUP`, `EVERYONE` ou `UNKNOWN`; `EVERYONE`/`UNKNOWN` usam `subject_id=null` |
| `previous_level` / `new_level` | SMALLINT 1..4 ou null, conforme aplicável |
| `outcome` | `SUCCESS`, `REJECTED` ou `FAILED`; event segue o resultado da operação |
| `occurred_at` | Timestamp com timezone no commit lógico |
| `subject_metadata` | Metadata mínima necessária ao Event Registry, sem nome, email, path, token, senha ou payload bruto |

`UNKNOWN` é permitido somente para `subject_type` realmente irreconhecível em rejeição; nesse caso `event_action=UNKNOWN`. Não representa action/outcome de operation, não transforma outcome em `UNKNOWN` e não armazena valor bruto inválido. `subject_type=EVERYONE` usa `event_action=EVERYONE_EXPOSE` quando exposição é adicionada/mantida e `EVERYONE_REVOKE` quando removida, em qualquer endpoint (ADR-019 §2); `GRANT_REMOVED` é exclusivo de `subject_type` `COMPANY_USER`/`ORGANIZATION_GROUP`. O CHECK `chk_acl_audit_event_subject_action` de `V20260924002` é a fonte normativa desse acoplamento.

```mermaid
erDiagram
    acl_audit_operation ||--o{ acl_audit_event : "operation_id + company_id"
    acl_audit_operation {
        uuid operation_id PK
        uuid company_id UK
        string idempotency_key
        string request_fingerprint
        string action
        string outcome
    }
    acl_audit_event {
        uuid event_id PK
        uuid operation_id FK
        uuid company_id FK
        string event_action
        string subject_type
        uuid subject_id
        smallint previous_level
        smallint new_level
        string outcome
    }
```

#### 6.3.3 Fingerprint canônico, idempotência e precedência

Após parse/estrutura, autenticação, resolução de recurso e autorização prévia, a validação semântica e a precedência são aplicadas antes do conflito 409. `request_fingerprint` é calculado antes da consulta de reuso para requests estruturalmente válidos, inclusive requests semanticamente inválidos:

1. Construir JSON canônico do effective payload, incluindo `companyId`, `resourceType`, `resourceId`, `action` e payload efetivo.
2. Normalizar capabilities: ordenar valores e remover duplicatas.
3. Ordenar grants por `subjectType + subjectId`.
4. Deduplicar subjects/linhas equivalentes e remover representações redundantes.
5. Serializar UTF-8 estável e calcular SHA-256; não incluir senha, token, email, nome, path ou outro PII/secrets.

A precedência é processada nesta ordem: `400` → `401` → `404` → `403` → `422` → `409` → `503`. Parse/structural 400 não reserva key nem grava audit. Semantic invalid — incluindo EVERYONE confirmation ausente/null/falsa — retorna 422 antes de 409, reserva `(company_id, idempotency_key)` quando livre e grava operation+child `REJECTED` em transação de auditoria própria, sem mutation. Reuso de key com request semanticamente inválido retorna 422, e o replay da mesma key/fingerprint devolve o mesmo status/body code sem novo audit. 401/404/403 são avaliados antes de idempotência, não reservam key e não auditam subjects; apenas log de segurança sem PII é permitido.

Para request semanticamente válido: mesma key + mesmo `request_fingerprint` retorna exatamente status e body code original, sem nova operation/event e sem mutation; mesma key + fingerprint diferente retorna `409 IDEMPOTENCY_KEY_REUSED`, com zero mutation e zero nova auditoria. Key já ocupada por outcome `REJECTED` e nova request semanticamente válida também retorna 409 e exige nova key. A UNIQUE constraint é `(company_id, idempotency_key)`, e `UNIQUE (operation_id, company_id)` é necessária para a FK composta. A resolução de concorrência deve garantir uma única operation. `payload_hash` é hash de auditoria do payload efetivo redigido e não substitui `request_fingerprint` para replay.

EVERYONE exige `confirmPublicExposure=true` na mesma operação. `true` gera warning estruturado e child `event_action=EVERYONE_EXPOSE`; `false`, null ou ausente retorna 422, child rejection `EVERYONE_EXPOSE`, `previous_level/new_level=NULL`, `confirm_public_exposure=false` quando aplicável e zero grant. Remoção de EVERYONE gera child `EVERYONE_REVOKE` tanto no replace-set quanto no DELETE grant endpoint (ADR-019 §2); o endpoint de origem permanece distinguível por `acl_audit_operation.action` (`GRANT_REPLACE` vs `GRANT_DELETE`), por `correlation_id` e por `occurred_at`, porque o child em si não carrega o endpoint. A migration futura é específica de `access-control/dbupdate`; `folders.inherit_permissions` continua owned exclusivamente por `document/dbupdate`. `SUCCESS` grava operation, events, grant mutation e `grantRevision` juntos; `REJECTED` grava somente operation/events rejection em transação audit-only; `FAILED` causa rollback integral, zero rows locais, resposta 503 e somente log secundário `FAILED` best-effort, que nunca autoriza/revoga. E9 permanece fora de escopo e futuramente consumirá/expandirá operation + events. Retenção padrão: 7 anos em `retention_until`, sem purge automático; mudanças de retenção/purge requerem novo SDD/procedimento auditado.

### 6.4 Manifest sem FK

`node_grant_seed_manifest.grant_id` é snapshot lógico do grant capturado, não FK restritiva para `node_grant`. Estados e transições normativos:

| Estado | Semântica | Transição/prova |
|---|---|---|
| `CAPTURED` | snapshot persistido antes da revogação | `CAPTURED -> REVOKED` somente após delete comprovado |
| `REVOKED` | grant legado capturada foi removida; manifest permanece | `REVOKED -> RESTORED` ou `REVOKED -> COMPENSATED` |
| `RESTORED` | tentativa de restore_snapshot concluída quando destino seguro | prova de vínculo e ausência de overwrite |
| `COMPENSATED` | migration/procedimento compensatório concluído | replay é no-op e auditado |
| `CONFLICT` | grant manual divergente/incompatível impede escrita | nenhuma sobrescrita; revisão humana obrigatória |
| `AMBIGUOUS` | origem não comprovável bloqueia captura/revogação | rollback/abort e retenção do inventário |
| `RETENTION` | evidência final preservada, sem purge automático | expiração/purge somente procedimento auditado futuro |

Fluxo principal: capturar linha, deletar `node_grant`, manter manifest. `CONFLICT` e `AMBIGUOUS` exigem reparo humano; `RETENTION` não é removida por ACL-REV. Testes devem provar delete, restore, compensação, replay/no-op, conflito sem overwrite, ambiguidade abortando e retenção.

```mermaid
erDiagram
    company ||--o{ node_grant : "company_id"
    company_user ||--o{ node_grant : "subject_user_id"
    organization_group ||--o{ node_grant : "subject_group_id"
    company ||--o{ node_grant_seed_manifest : "snapshot tenant"
    node_grant {
        uuid id PK
        uuid company_id FK
        string resource_type
        uuid resource_id
        uuid subject_user_id
        uuid subject_group_id
        boolean subject_everyone
        smallint level
        uuid granted_by
        string grant_origin
    }
    node_grant_seed_manifest {
        uuid grant_id PK
        uuid company_id
        string resource_type
        uuid resource_id
        boolean subject_everyone
        smallint level
        string source_migration
        string state
        timestamp created_at
        timestamp captured_at
        timestamp revoked_at
        timestamp restored_at
        timestamp compensated_at
        timestamp retention_until
    }
```

O manifest não concede acesso e não declara FK para `node_grant`. Em `node_grant`, `granted_by` referencia `app_user(id)` e `company_id`/`subject_user_id`/`subject_group_id` permanecem no próprio tenant; o ator de negócio é `company_user` e é resolvido para `app_user.id` na mesma transação de escrita (ADR-019 §1). `folders.inherit_permissions` não aparece como propriedade de access-control: é coluna de `document`; somente DOC-ROOT, em `backend/document/dbupdate/src/main/resources/db/migration/document/`, normaliza a tabela sob version check.

## 7. Dados, Migrations e Rollback

### 7.1 Invariantes de `node_grant`

- Exatamente um sujeito.
- `level` entre 1 e 4.
- `company_id` imutável.
- `granted_by` referencia `app_user(id)` e recebe o `app_user.id` do ator, resolvido de `actor_company_user_id` na mesma transação de escrita; nunca recebe `company_user.id` (ADR-019 §1).
- `grant_origin` em `MANUAL`, `ROOT_SEEDER` ou `LEGACY_SEED` quando aplicável.
- Grants manuais não são apagados por reversão de seed.
- Recurso e sujeito são validados no mesmo tenant.
- API que representa WRITE sem READ é rejeitada com 422 e não persiste; nível normalizado WRITE inclui READ.

### 7.2 Migration logicamente prevista

Version check em repositório, histórico Flyway e cada ambiente é obrigatório. Nenhuma terceira versão placeholder é reservada neste documento.

| Ordem lógica | Owner/path obrigatório | Finalidade | Versioning |
|---|---|---|---|
| ACL-PROC | `access-control/dbupdate` | `grant_origin`, manifest, snapshot/revision persistence e índices | versão real alocada no P0 após version check |
| ACL-AUDIT | `access-control/dbupdate` + `backend/access-control/dbupdate/src/main/resources/db/migration/access-control/` | criar `acl_audit_operation` e `acl_audit_event`, constraints, índices, unicidade idempotente e retenção | nome físico lógico `V{YYYYMMDD}{NNN}__create_acl_audit.sql`; versão real deve ser maior que ACL-PROC e menor que DOC-ROOT |
| DOC-ROOT | `document/dbupdate` + `backend/document/dbupdate/src/main/resources/db/migration/document/` | fechar/normalizar `folders.inherit_permissions` e roots | versão real deve ser maior que ACL-AUDIT e menor que ACL-REV |
| ACL-REV | `access-control/dbupdate` | deletar seed legado, preservar manifest e grants manuais | versão real alocada no P0 após version check |

Bootstrap carrega `classpath:db/migration/company,classpath:db/migration/identity,classpath:db/migration/organization,classpath:db/migration/metadata,classpath:db/migration/document,classpath:db/migration/access-control`. A localização determina visibilidade das migrations; a ordem de aplicação é dada pelo histórico Flyway e pelas versões globais. Migrations de access-control não podem alterar `folders`; DOC-ROOT é a única migration autorizada dessa tabela. Nenhuma migration aplicada é editada nem placeholder de versão é criado.

`ACL-AUDIT` cria `acl_audit_operation` e `acl_audit_event`, com PKs, `UNIQUE (operation_id, company_id)`, FK composta `FOREIGN KEY (operation_id, company_id)`, company filter, colunas obrigatórias dos contratos da §6.3, CHECKs para `action`, `event_action`, `outcome`, `resource_type`, `subject_type`, levels 1..4/null, relação entre tipo de sujeito e `subject_id` e regras de `confirm_public_exposure`. `company_id`, ator, recurso, timestamp, correlation, idempotency, `request_fingerprint` e `payload_hash` são NOT NULL; payload bruto, senha, token e campos de PII são proibidos.

Índices obrigatórios:

- `acl_audit_operation`: UNIQUE `(company_id, idempotency_key)`;
- `acl_audit_operation`: UNIQUE `(operation_id, company_id)`;
- `acl_audit_event`: FK composta `(operation_id, company_id)` para operation; IT cross-tenant deve provar rejeição;
- `acl_audit_operation`: `(company_id, occurred_at DESC)`;
- `acl_audit_operation`: `(company_id, resource_type, resource_id, occurred_at DESC)`;
- `acl_audit_event`: `(company_id, subject_type, subject_id, occurred_at DESC)`;
- `acl_audit_event`: `(operation_id, occurred_at DESC)`.

A migration também garante `retention_until` calculável para 7 anos. O nome lógico é `ACL-AUDIT`; a versão física só é escolhida após version check em repositório, histórico Flyway e cada ambiente. Constraints e índices devem ser validados por migration IT e `SchemaAlignmentTest` quando houver entity.

### 7.3 Captura e reversão

1. Preflight grava inventário sem PII e cria snapshot testado.
2. ACL-PROC captura candidatos comprovadamente legados no manifest.
3. ACL-AUDIT cria `acl_audit_operation` e `acl_audit_event` antes de qualquer endpoint usar `AclAuditService`/port.
4. DOC-ROOT, na migration `document/dbupdate`, normaliza `folders` e roots na versão intermediária aprovada.
5. ACL-REV remove somente `grant_id` presente no manifest, com audit transacional quando executado pela aplicação.
6. Grant manual confirmado permanece. Ambiguidade aborta transação e rollout.
7. Auditoria pós-migration confirma zero seed legado, roots com MANAGE e ausência de grant manual perdido.
8. Compensação é nova migration baseada no manifest, com teste de delete, restore, conflito, ambiguidade, retenção e compensação. Snapshot é rollback preferencial antes de tráfego.

## 8. Contrato HTTP

Base: `/internal`, sem `/v1`, conforme controllers existentes. Todas as rotas são tenant-scoped, usam Bearer JWT, `@Valid` e `@HasPermission`.

| Operação | L1 | L2 | Sucesso | ACL errors |
|---|---|---|---|---|
| GET folder permissions | FOLDER_READ | MANAGE | 200 | 401, 403 após READ, 404 |
| PUT folder permissions | FOLDER_WRITE | MANAGE | 200 | 400, 401, 403, 404, 409, 422 |
| PUT folder inheritance | FOLDER_WRITE | MANAGE nó/pai | 200 | 400, 401, 403, 404, 409, 422 |
| DELETE folder grant | FOLDER_WRITE | MANAGE | 204 | 401, 403, 404, 409 |
| GET document permissions | DOCUMENT_READ | MANAGE | 200 | 401, 403 após READ, 404 |
| PUT document permissions | DOCUMENT_WRITE | MANAGE | 200 | 400, 401, 403, 404, 409, 422 |
| PUT document inheritance | DOCUMENT_WRITE | MANAGE nó/pai | 200 | 400, 401, 403, 404, 409, 422 |
| DELETE document grant | DOCUMENT_WRITE | MANAGE | 204 | 401, 403, 404, 409 |

Regras adicionais:

- 400 para JSON malformado, tipo/formato inválido ou campo estrutural ausente; `confirmPublicExposure` condicional ausente é a exceção explícita 422.
- Precedência quando há múltiplas falhas: 400 → 401 → 404 → 403 → 422 → 409 → 503.
- 404 genérico para inexistente, cross-tenant, sem contexto, sem READ, sujeito inválido e grant de outro nó; vem antes de 403 para impedir oracle.
- 403 exige L1 ou nível superior depois de READ confirmado. 422 cobre semântica ACL, capabilities não cumulativos, shapes `level`/booleanos não canônicos e confirmação EVERYONE. 406 nunca é usado.
- O payload canônico de cada grant é `permissions` cumulativo. `permissions:["WRITE"]`, `level:"WRITE"` isolado e `write:true` sem `read=true` retornam 422 sem persistência. Capabilities `["READ","WRITE"]` equivalem a READ+WRITE/`level=WRITE`.
- Falha de budget/snapshot ou `acl_audit_operation`/`acl_audit_event` é 503 genérico, sem página parcial e sem grant persistido.
- `PUT permissions` exige `idempotencyKey`; replay com mesma key/fingerprint retorna mesmo status/body code e não grava novo audit; reuso com fingerprint diferente retorna 409 `IDEMPOTENCY_KEY_REUSED`; key de REJECTED com nova request semanticamente válida exige nova key.
- EVERYONE exige `confirmPublicExposure=true`; ausência/null/falso é 422 sem persistência e rejection audit. Sucesso inclui `warnings[].code=EVERYONE_PUBLIC_EXPOSURE`, `grant_origin=MANUAL`, `granted_by` = `app_user.id` do ator (ADR-019 §1) e audit transacional. Não existe endpoint adicional.
- Testes negativos EVERYONE cobrem flag ausente/null/falsa, ator sem MANAGE, cross-tenant, sujeito inválido, retry, idempotency key reutilizada e falha de auditoria com rollback total.

## 9. Eventos e Registry

| Evento | Producer | Consumer | Idempotency | Efeito |
|---|---|---|---|---|
| `GroupMemberRemoved` | organization/impl | MembershipGrantRevocationListener ou auditoria | chave estável | Preserva grant direto; não revoga por si |
| `CompanyMembershipRemoved` | identity/company | MembershipAuthorizationPort + listener | chave estável | Membership deixa de autorizar; grants dormentes |
| `CompanyMembershipBlocked` | identity/company | MembershipAuthorizationPort + listener | chave estável | Membership deixa de autorizar; grants dormentes |
| `GroupDeleted` | organization/impl | MembershipGrantRevocationListener | process once | Remove/revoga sujeito grupo; não apaga grants diretos |
| `NodeGrantsReset` | document/impl | auditoria/search futuros | chave de subtree | Mantém contrato de move-reset |
| `AclPermissionChanged` | `PermissionApplicationService` via `AclAuditService` | `acl_audit_operation` + N `acl_audit_event`; E9 futuro consumirá/expandirá | `idempotencyKey` + `requestFingerprint` | `SUCCESS` com operation `GRANT_REPLACE` e child `event_action` conforme matriz |
| `AclInheritanceChanged` | `PermissionApplicationService` via `AclAuditService` | `acl_audit_operation` + child | fingerprint/key | Operation `GRANT_INHERITANCE`, child `GRANT_UPDATED` |
| `AclGrantDeleted` | `PermissionApplicationService` via `AclAuditService` | `acl_audit_operation` + child | fingerprint/key | Operation `GRANT_DELETE`; child `GRANT_REMOVED` para `COMPANY_USER`/`ORGANIZATION_GROUP` e `EVERYONE_REVOKE` para `EVERYONE` (ADR-019 §2) |
| `AclGrantRevoked` | membership/group listener | `acl_audit_operation` + child quando remove/invalida grant | processed event + key | Operation `REVOCATION`; `GroupMemberRemoved` não remove grant direto |
| `AclMoveReset` | document/application service | `acl_audit_operation` + children | move key | Operation `MOVE_RESET`, child `GRANT_REMOVED` para cada remoção |
| `EveryoneConfirmationRejected` | `PermissionApplicationService` via `AclAuditService` | `acl_audit_operation` + child `EVERYONE_EXPOSE` rejection; E9 futuro consumirá/expandirá | mesma key/fingerprint no replay | 422, rejection audit-only, levels null e zero grant |
| `AclGrantsRevoked` | access-control/impl | auditoria local e E9 futura | chave de revogação | Evento mínimo, sem PII |

No MVP, eventos de domínio de membership são in-process. A auditoria ACL-local não usa publicação assíncrona: `AclAuditService`/port grava `SUCCESS` com operation/events na mesma transação da mutation, `REJECTED` em transação de auditoria própria, e `FAILED` somente após rollback em storage secundário best-effort. A falha de qualquer componente local causa 503 e zero rows locais; o log secundário nunca autoriza/revoga. Outbox/broker continuam N/A porque não existem no escopo; E9 futuro pode consumir registros duráveis, mas nunca é autoridade para confirmar a transação de autorização. A autorização não depende de consumidor assíncrono: membership ACTIVE é consultada no request.

## 10. RFs — Requisitos Funcionais e de Segurança

| ID | Requisito | Aceitação |
|---|---|---|
| RF-SEC-01 | Sem READ, objeto é inexistente | 404 genérico; lista omite; capabilities/shape WRITE sem READ retornam 422 sem persistência; capabilities READ+WRITE persistem como READ+WRITE/`level=WRITE` |
| RF-SEC-02 | Anti-oracle | Inexistente, cross-tenant, sem contexto e sem READ têm status/body equivalentes |
| RF-SEC-03 | L1 + L2 | Toda rota de conteúdo tem os dois gates; role não bypass |
| RF-SEC-04 | Company filter | Toda query/CRUD inclui company; zero cross-tenant |
| RF-SEC-05 | Subject same tenant | USER/GROUP cross-tenant é 404; EVERYONE não cruza tenant |
| RF-SEC-06 | EVERYONE opt-in | Só PUT explícito com `confirmPublicExposure=true`, warning e auditoria; flag inválida 422 sem persistência |
| RF-SEC-07 | Root fechada | root+fechamento+MANAGE em transação única/idempotente; sem root implícito; repair humano auditado |
| RF-SEC-08 | DRAFT não herda | Herdado sem READ direto retorna 404; direto retorna 200 |
| RF-SEC-09 | Total exato | total/páginas correspondem ao conjunto visível |
| RF-SEC-10 | Batch <=100 | HTTP, chain, IN e janelas respeitam limite |
| RF-SEC-11 | Sem N+1 | Uma query ACL por janela; zero por item |
| RF-SEC-12 | Herança inclusiva | Primeiro break participa; avós não |
| RF-SEC-13 | Break dupla MANAGE | Falta MANAGE no pai é 403; sem grant próprio é 422 |
| RF-SEC-14 | PUT serializado | Concorrência termina em conjunto completo; 409 controlado |
| RF-SEC-15 | Último MANAGE | Remoção inválida é 409 e não altera banco |
| RF-SEC-16 | Membership lifecycle | `GroupMemberRemoved` preserva grant direto; `CompanyMembershipRemoved`/`Blocked` negam no request seguinte e enquanto status != ACTIVE |
| RF-SEC-17 | Membership retention | Grants de membership removida/bloqueada ficam dormentes; sem purge automático; reativação reavalia sem concessão implícita |
| RF-SEC-18 | Group deletion | `GroupDeleted` invalida sujeito grupo; não apaga grants diretos; replay é no-op |
| RF-SEC-19 | Anti-PII | Resposta/log não contém token, senha, PII, path ou stack trace |
| RF-SEC-20 | Default-deny | Fresh boot, `enabled=false` e falha de catálogo/repositório falham closed |
| RF-SEC-21 | Migration reversa | estados `CAPTURED/REVOKED/RESTORED/COMPENSATED/CONFLICT/AMBIGUOUS/RETENTION`; manual preservado; ambiguidade bloqueia |
| RF-SEC-22 | Cobertura de rotas | Toda rota interna é tenant-scoped ou allowlisted e tem L1/L2 quando conteúdo |
| RF-SEC-23 | Rollout completo | Bundle, freeze, restore, auditoria, smoke e reabertura ordenados |
| RF-SEC-24 | Auditoria ACL-local transacional | Audit + replace-set commitam juntos; falha de audit causa rollback total e zero grant |
| RF-SEC-25 | EVERYONE auditável | Sucesso e rejection registram contrato mínimo; sucesso usa `granted_by` = `app_user.id` do ator e `grant_origin=MANUAL`; remoção em qualquer endpoint usa child `EVERYONE_REVOKE` (ADR-019) |
| RF-SEC-26 | Retry idempotente | Mesma key/fingerprint é no-op; key diferente com outro fingerprint é 409 e zero escrita |
| RF-SEC-27 | Auditoria durável/retenção | `acl_audit_operation` + `acl_audit_event` ficam em access-control/dbupdate, 7 anos, sem purge automático; E9 futuro consome/expande |

## 11. RNFs

| ID | Requisito | Aceitação |
|---|---|---|
| RNF-01 | Fail-closed | false não libera L2; readiness/startup falha ou nega |
| RNF-02 | Integridade transacional | Grants, membership e manifest são all-or-nothing |
| RNF-03 | Concorrência | Sem partial set, 500 ou bypass |
| RNF-04 | Performance batch | 100 por janela, uma query ACL, zero N+1 |
| RNF-05 | Budget over-fetch | 1000 candidatos, 10 janelas, 5 warmups + 30 execuções, p95 <=500ms, timeout 750ms; 503 fail-safe |
| RNF-06 | Anti-IDOR | Platform/admin sem company não acessa cliente |
| RNF-07 | Input validation | @Valid, limite de payload e subject/type válidos |
| RNF-08 | SQL seguro | JPQL/SQL parametrizado; zero concatenação de input |
| RNF-09 | Auditoria | ator/company/resource/action/outcome; EVERYONE completo |
| RNF-10 | Idempotência persistente | processed_event único por consumer/key |
| RNF-11 | Bootstrap/Flyway | locations, validate/history e ddl-auto=none |
| RNF-12 | Testabilidade | unit sem Spring/H2; IT PostgreSQL 16 + MockMvc |
| RNF-13 | Observabilidade | métricas de janela/budget sem segredo/PII |
| RNF-14 | API | Paths existentes preservados; sem `/api/api/` |
| RNF-15 | Rollback | Snapshot antes de tráfego; compensação depois; sem flag bypass |
| RNF-16 | grantRevision/snapshot | origem transacional, persistência no access-control, TTL 15 min e rejeição de revisão/expiração |
| RNF-17 | Audit failure closed | Falha de `AclAuditService` nunca deixa replace-set parcial; resposta genérica e zero grant |
| RNF-18 | Audit schema | PK, FKs/checks, unique key/fingerprint, índices e retention_until validados |
| RNF-19 | Anti-PII durável | Audit/log não contém senha, token, email, nome, path ou payload bruto |
| RNF-20 | Internal boundary | `AclAuditService`/port é interno ao access-control; nenhuma quinta API pública |

## 12. Testes e Harness

### 12.1 Matriz SEC

| SEC | Evidência futura | Resultado |
|---|---|---|
| 01-02 | NoReadAccessIT, AntiOracleResponseIT | 404 equivalente e omissão |
| 03-05 | ContentGateSweepIT, L1EnforcementIT, TenantIsolationACLIT, SubjectTenantIT | L1/L2 e company filter |
| 06-08 | EveryOneOptInIT, RootClosedIT, DraftNoInheritanceIT | opt-in, root fechada, DRAFT |
| 09-11 | AclPageProjectionIT, AclBatchLimitIT, AclNPlusOneIT | total exato, budget e sem N+1 |
| 12-15 | InheritanceBoundaryIT, NodePermissionIT, ConcurrencyIT, LastManageGuardIT | cadeia, break, replace e último MANAGE |
| 16-19 | MembershipRevocationIT, GroupMemberRemovedIT, RevocationRedeliveryIT, DeniedResponseProjectionIT | membership, replay e anti-PII |
| 20-23 | AclDefaultDenyIT, AclMigrationReversalIT, AclRolloutReadinessIT | fail-closed, manifest e rollout |
| 24-27 | AclAuditTransactionIT, EveryoneAuditRollbackIT, AclAuditIdempotencyIT, AclAuditRetentionIT | rollback total, EVERYONE negativo, retry e retenção |

Unitários usam JUnit 5, Mockito e AssertJ; cobertura mínima: service 80%, domain/gate 90%. `AclAuditService`/port é testado sem mock do mapper/converter: action/event_action catalogs, canonical fingerprint, rejection EVERYONE, reuso de key, replay original status/body code, `SUCCESS`/`REJECTED`/`FAILED` e zero PII. IT usa Testcontainers PostgreSQL 16, MockMvc, `DatabaseCleaner.reset()` e token real; `AclAuditTransactionIT` injeta falha em grant, operation e child, prova rollback integral/zero rows/503/log secundário, e testa FK composta cross-tenant. B0.4 usa a lista nominal de 14 ITs do PLAN e prova fixture/grant antes de enforcement. Não usar SpringBootTest em unit, H2, WebMvcTest, RestAssured, `deleteAll`, Lombok ou `Thread.sleep`.

### 12.2 Harness de build/verification

- Suite backend e frontend aplicável.
- Flyway validate/history e SchemaAlignmentTest.
- Backup e restore em banco isolado.
- Inventário de roots, grants, memberships, grupos e usuários sintéticos admin/member.
- Freeze ACL e topologia de maintenance/drain.
- Quando houver impacto frontend: `npm run test:run`, `npm run build`, Chrome Network/Console/Snapshot/1280x800/375x800.
- Smoke sintético admin, member e DRAFT; sem dados sensíveis no report.
- Encerrar processos :8080/:5173.

### 12.3 Produção

A produção executa o bundle D0–D4 descrito no PLAN. P0–P8 não são deploys isolados. Após tráfego, qualquer reversão de schema usa compensação aprovada; snapshot não é assumido disponível para sempre.

## 13. Build/Verification e Production Deployment

### 13.1 Build/verification P0–P8

P0 preflight/version check; P1 provenance/manifest + migration lógica ACL-AUDIT e contrato interno `AclAuditService`/port; P2 seed reversal + DOC-ROOT em `document/dbupdate`; P3 fail-closed; P4 root seeder; P5 gate/chain e contrato capabilities; P6 aplicação/controllers/events, integração transacional do audit e idempotência; P7 list/detail/tree/budget; P8 matriz e harness. Todas as fases terminam em ambiente de validação, com stop gate.

### 13.2 Production D0–D4

- **D0 Prepare**: aprovação de bundle, owners, topologia, janela, freeze de escritas ACL e maintenance/drain.
- **D1 Protect**: snapshot, restore testado, inventário, auditoria/repair humano de roots sem MANAGE, ambiguidades bloqueadas.
- **D2 Apply**: migrations aprovadas em ordem `ACL-PROC < ACL-AUDIT < DOC-ROOT < ACL-REV`, com ACL-AUDIT em access-control e DOC-ROOT somente no owner document, e deploy fail-closed do bundle completo.
- **D3 Validate**: smoke sintético admin/member/DRAFT, auditoria pós-deploy, Network/Console quando aplicável, readiness e métricas.
- **D4 Reopen**: reabrir tráfego somente com todos os gates verdes; depois de tráfego, rollback por compensação, nunca flag false.

## 14. Delta Specs

| Documento | Delta obrigatório |
|---|---|
| `.agents/rules/security-standard.md` | fail-closed, membership ACTIVE, root repair, EVERYONE com warning/`granted_by` = `app_user.id`/`grant_origin=MANUAL`, child `EVERYONE_REVOKE` para remoção de EVERYONE em qualquer endpoint (ADR-019 §2), audit ACL-local transacional e anti-oracle |
| `.agents/rules/backend-coding-standards.md` | ADR-018 capabilities canônicos e precedência 400/401/404/403/422/409/503; 406 fora de ACL; `AclAuditService`/port interno; ADR-019 separação ator de negócio (`company_user`) versus provenance persistida (`app_user.id`); ADR-020 exceção limitada ao isolamento — `REPEATABLE_READ` obrigatório apenas nas cinco entradas de projeção multi-window (`folders.filter`, `folders.children`, `folders.tree`, `folders.documentsInFolder`, `documents.filter`), demais leituras seguem `SUPPORTS`, com fail-closed 503 em duplicata/budget/deadline (DEV-06) |
| `.agents/rules/backend-integration-tests.md` | 14 ITs nominais do PLAN, B0.4, membership, snapshot, budget, manifest, anti-oracle, rollback de audit e idempotência; asserção de que `granted_by` é `app_user.id` e de que remoção de EVERYONE persiste `EVERYONE_REVOKE` |
| `.agents/rules/db-migration-flyway.md` | ownership de folders, manifest sem FK, compensação, version check e ACL-AUDIT com constraints/índices/retenção, incluindo `chk_acl_audit_event_subject_action` como fonte normativa do par (`subject_type`, `event_action`) |
| `AGENTS.md` | estado E1, gate, rollout e bounds |
| `.spec/backend/access-control/SPEC.md` | C1–C9, decisões, HTTP e membership |
| `.spec/backend/access-control/PLAN.md` | P0-P8 verification e D0-D4 deployment |
| `.spec/backend/acl-secure-by-default/{PROPOSAL,SPEC,PLAN,TASKS}.md` + `JIRA_BOARD.md` | MODIFIED — reconciliação ADR-019 (`granted_by` = `app_user.id`, matriz `EVERYONE_REVOKE`) e registro de desvios DEV-01..DEV-05; reconciliação ADR-020 (`REPEATABLE_READ` nas cinco entradas de projeção multi-window, demais leituras em `SUPPORTS`, fail-closed 503, DEV-06) e débitos não bloqueantes de B7.1; sem alteração de código, migrations, testes, frontend, contagens, gates ou estado de implementação |
| `workflow-state.json` | HISTORICAL / UNCHANGED — Planning, artifacts, dependências e Pre-Delegation Gate / F0 permanecem; esta revisão documental não muda status |
| `TASKS.md` | não gerar nesta revisão; `not_generated_pending_user_authorization` |

## 15. Gates da SPEC

| Critério | Evidência | Resultado |
|---|---|---|
| ADRs | ADR-012..020 + decisões humanas Opção A e ADR-019 | PASS |
| DDD modular | api/impl/dbupdate/web/internal + audit port interno + ownership document | PASS |
| Segurança/IAM | JWT, L1, L2, membership ACTIVE, anti-oracle, EVERYONE e audit fail-closed | PASS |
| ERD | §6.3/§6.4 com `acl_audit_operation` + `acl_audit_event` e manifest sem FK cross-BC | PASS |
| Event Registry | §9 com producers, consumers locais, payload mínimo e idempotência | PASS |
| Migrations | ACL-PROC, ACL-AUDIT, DOC-ROOT owner exclusivo, ACL-REV, locations e version check | PASS |
| Invariantes entidade | §6.3 e §7.1 | PASS |
| Invariantes workflow | membership, root, manifest, audit atômico, C1/C2 | PASS |
| Test strategy | §12 unit/IT/harness, rollback de audit e retry | PASS |
| Single file/domínio | SPEC único, access-control + coordenação document | PASS |

**Spec-gate score: 10/10. Gaps residuais do spec-gate: 0 (zero crítico/alto).**

Gates de execução ainda obrigatórios: confirmar versões Flyway em repo e cada ambiente, executar suite baseline, restore, B0.4 dos 14 ITs nominais, usuários sintéticos, topologia e aprovação D0. Esses são gaps de execução, não gaps desta SPEC. `workflow-state.json` foi reconciliado; TASKS permanece `not_generated_pending_user_authorization`.

## 16. Resultado

- RFs: 27 (`RF-SEC-01..27`).
- RNFs: 20 (`RNF-01..20`).
- Regras: C1–C9.
- ADRs: ADR-016, ADR-017, ADR-018, ADR-019, ADR-020, além dos ADRs herdados e decisão humana Opção A.
- Desvios aceitos: DEV-01..DEV-06, todos com limite e condição de saída (§3.3).
- Auditoria ACL-local: `AclAuditService`/port + `acl_audit_operation` + `acl_audit_event` transacionais; E9 futuro fora de escopo.
- Build/verification: P0–P8.
- Produção: D0–D4.
- TASKS: `not_generated_pending_user_authorization`.
- Código/migrations/frontend: não alterados; `workflow-state.json` reconciliado em governança.
- Reconciliação documental 2026-09-25 (ADR-019): `granted_by` = `app_user.id`; remoção de EVERYONE usa `EVERYONE_REVOKE`; desvios DEV-01..DEV-05 aceitos; sem alteração de código, migrations, testes, frontend, contagens, gates ou estado de implementação.
- Reconciliação documental 2026-09-25 (ADR-020): projeção multi-window em `REPEATABLE_READ` nas cinco entradas de list/children/tree/documentsInFolder; demais leituras em `SUPPORTS`; fail-closed 503 em duplicata, budget e deadline; desvio DEV-06 aceito; débitos não bloqueantes de B7.1 catalogados; sem alteração de código, migrations, testes, frontend, contagens, gates ou estado de implementação.
