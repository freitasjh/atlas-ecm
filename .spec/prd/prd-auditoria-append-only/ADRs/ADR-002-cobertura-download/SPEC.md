# SPEC — ADR-002: Cobertura de escrita, download auditado e consulta AUDIT_READ (C-10)

> **Unidade**: ADR (sdd-compiler v2, modo `spec-from-adr`). Sem `PLAN.md` — o ADR já é o plano.
> **Fonte**: `.spec/prd/prd-auditoria-append-only/ADRs/ADR-002-cobertura-download/ADR.md` (status accepted, 2026-12-15)
> **Depende de**: ADR-001 (tabela `audit_event`, imutabilidade, módulo `audit`) — esta SPEC **consome** aquela entrega; nada aqui re-decide schema.
> **Insumos**: `PRD.md` aprovado (RF-01/RF-02/RF-04/RF-05/RF-07/RF-08/RF-09), `RESEARCH.md`, `SPIKE.md` (GO A1/A2/A3 absorvidas no ADR-001)
> **Regras da casa**: Java 21 / Spring Boot 4.1.1, sem Lombok, sem `@Autowired` em campo, `@HasPermission` em endpoints, `@Valid` DTOs, JPQL parametrizada, unit + IT por mudança de controller/service.

## 1. Architecture Decision Records (ADRs)

| ADR | Decisão (congelada) | Origem no ADR-002 |
|---|---|---|
| ADR-002 D1 (D2 do PRD) | **Recorder explícito síncrono** na tx de cada serviço de escrita, **fail-closed** (`AuditUnavailable` 503 reprova a operação) | §2 D1, §3.1 |
| ADR-002 D2 | Cobertura por **catálogo em código + chamada explícita**: enum `AuditAction` em `audit/api` é a única fonte de literais; denominador do sweep = **operação persistida** | §2 D2, §3.2 |
| ADR-002 D3 (D5 do PRD) | Download: 200 grava **1** evento `DOCUMENT_DOWNLOADED` em tx curta própria após sucesso; falha de auditoria ⇒ **não entrega bytes**. 304 e falha de storage ⇒ **0** eventos | §2 D3, §3.4 |
| ADR-002 D4 (D4 do PRD) | Impl enriquece ator (`CompanyContext`) e IP (`remoteAddr`); `X-Forwarded-For` só com `atlas.audit.trusted-proxy` configurado (default seguro = ignorado) | §2 D4, §3.3 |
| ADR-002 D5 (Q-01) | `AUDIT_READ` = **28º** código do `PermissionCatalog`; **tenant-admin concede** | §2 D5, §3.6 |
| ADR-002 D6 (D5 do PRD) | Consulta `GET /internal/audit/events` paginada, `company_id` implícito do ator, **404 anti-oráculo** para recurso de outro tenant | §2 D6, §3.6 |
| ADR-002 D7 (R3) | `DocumentLockScopeTest` atualizado: **permite** a porta `audit/api` no document, **proíbe** DDL/entidade própria de `audit_event` lá | §2 D7, §3.5 |

Alternativas rejeitadas (ADR §5): listener sobre eventos de domínio (B — cobertura incompleta + `safePublish` engole falha), consumer async do outbox (C — fail-open/DLQ), AOP como mecanismo único (invisível à revisão), fail-open no download (byte sem prova).

## 2. Domain Context, Tenant Strategy & Provisioning

- **Bounded Contexts tocados**: `audit` (porta/impl/web novos), mais chamadas explícitas nos serviços de escrita de `metadata`, `identity`, `organization`, `document`, `access-control`, `company`, `registration`. Nenhum contexto ganha regra de negócio nova — só a gravação da prova.
- **System Type**: monólito modular; a porta vive em `audit/api`, a impl em `audit/impl` (`@Transactional(REQUIRED)`), a consulta em `audit/web/internal`.
- **Tenant Strategy**: `company_id` sempre do `CompanyContext` do ator (ou do resultado em registro/onboarding, §3.3); filtro de empresa vindo do cliente na consulta é **ignorado/recusado** — nunca filtro aceito.
- **Tenant Provisioning**: `COMPANY_CREATED`/`COMPANY_REGISTERED` gravam com `companyId` do resultado persistido e atores NULL honestos quando não há contexto — nunca ator fabricado.

## 3. Identity & Access Management (IAM)

- **Identity Provider**: inalterado (JWT RS256 local). Login sucesso/falha **não** ganha trilha nesta onda (C-20/D-13) — o sweep afirma 0 eventos nesses caminhos como comportamento desejado.
- **RBAC Matrix**:

| Papel | Recurso | Permissão | Escopo |
|---|---|---|---|
| Qualquer usuário autenticado (escrita) | Serviços de escrita (52 endpoints) | `@HasPermission` existente por endpoint (**inalterado**) | próprio tenant |
| Servidor (impl do recorder) | `audit_event` INSERT | — (transacional, sem endpoint) | tenant do `CompanyContext` |
| Tenant admin que concede | `AUDIT_READ` no `PermissionCatalog` (28º código) | concede a membros do próprio tenant | próprio tenant |
| Leitor da trilha | `GET /internal/audit/events` | `@HasPermission("AUDIT_READ")` obrigatório; sem o código ⇒ 403 | só eventos do próprio `company_id` |

- **Token/session**: inalterados. Nenhum endpoint de escrita sobre a trilha existe (imutabilidade, ADR-001).

## 4. Security, Key Management (KMS) & Disaster Recovery

- **Key Management**: N/A — nenhum segredo/chave novo. A propriedade `atlas.audit.trusted-proxy` é um booleano de configuração (default desabilitada), não segredo.
- **Anti-spoofing de IP**: XFF forjado sem proxy confiável configurado é **ignorado** (grava-se `remoteAddr`). Sites legados que confiam em XFF sem allowlist **não** são corrigidos nesta onda (ADR §3.3).
- **Anti-PII**: `details` nunca carrega `email/name/path/password/secret/token/payload` (CHECK do ADR-001 recusa); o draft do caller não fornece hash, ator, IP nem `retention_until` (ADR §3.1).
- **Backup/DR**: herdados da infraestrutura (ADR-001 §4).

## 5. Data Model & Concurrency

### 5.1 ERD

Sem DDL própria nesta decisão (ADR §9): consome `audit_event` do ADR-001. Relacionamento lógico apenas:

```mermaid
erDiagram
    company ||--o{ audit_event : "company_id (ADR-001)"
```

- `AuditEventDraft` (Java, `audit/api`): `action` (enum), `resourceType`, `resourceId`, `outcome`, `correlationId`, `idempotencyKey`, `requestPayload`, `details`, `companyId` (override só registro/onboarding). O impl deriva `occurred_at`, `retention_until = occurred_at + 7y`, hashes SHA-256 hex, ator e IP.
- `AuditUnavailableException` (novo, `audit/api/.../exception/`): estende `BaseException`, HTTP **503**. **Não** reusar a classe aninhada da ACL (`AclAuditServiceImpl:219`) — módulo novo não depende de impl de access-control.

### 5.2 Concurrency & Consistency

| Caminho | Estratégia | Motivo |
|---|---|---|
| Escrita (52 endpoints) | Recorder `@Transactional(REQUIRED)` **participa** da tx do caller; sem tx ativa ⇒ falha alto (`AuditUnavailable`) | Rollback não deixa órfão; nunca grava async nem engole exceção |
| Download 200 | Tx **curta própria de escrita** após `openContent` retornar sucesso — nunca reusar a tx readOnly/`SUPPORTS` nem o `ContentDownloaded` pré-load | Bytes só saem com a prova commitada (fail-closed §3.4.3) |
| Replay | `UNIQUE (company_id, idempotency_key)` (ADR-001) | Reexecução idempotente não duplica |

Famílias de ação por controller (ADR §3.2, denominador = operação persistida; `logout`/login fora): metadata 8 (`DOCUMENT_TYPE_CREATED/UPDATED/DELETED`, `FIELD_ADDED/UPDATED/REMOVED`); identity company-users 7 + users 4 (`USER_CREATED/UPDATED/DELETED/PASSWORD_CHANGED`); organization 6 (`GROUP_*`, `GROUP_MEMBER_ADDED/REMOVED`); document folders 4 + doc 4 (+`STATUS_CHANGED`) + lock 4 (`DOCUMENT_CHECKED_OUT/CHECKED_IN/LOCK_RELEASED/FORCE_UNLOCKED`) + versions 2 (`VERSION_CREATED/RESTORED`); access-control 6 (3 literais genéricos — a trilha `acl_audit_*` segue a prova da ACL, intacta); company 3; registration 1 (`COMPANY_REGISTERED`).

## 6. Event Model, Integrations & Messaging Isolation

| Evento / artefato | Produtor | Consumidor | Payload | Idempotency Key |
|---|---|---|---|---|
| Linha `audit_event` (escrita) | `AuditRecorder` (impl `audit/impl`, na tx do serviço) | Consulta `GET /internal/audit/events` (leitura) | ação/recurso/ator/IP/`occurred_at`/`details` | `(company_id, idempotency_key)` |
| Linha `audit_event` (download) | Controller `download` via tx curta (ADR §3.4) | Consulta (leitura) | `DOCUMENT_DOWNLOADED`, `resourceType=DOCUMENT` | `(company_id, idempotency_key)` da entrega |
| `ContentDownloaded` (existente) | `openContent` (pré-load) | **não** é fonte da trilha (F12) | sem `companyId`/IP | — |

- **Delivery Guarantee**: síncrona na tx (sem outbox, sem broker) — a prova é atômica com a escrita; nada de AFTER_COMMIT/DLQ como prova (proibido, ADR §6.1).
- **Messaging Isolation**: N/A — nenhum tópico/fila novo; RabbitMQ/outbox C-08 intactos e fora da prova.

## 7. Invariants & Property-Based Testing (PBT)

### 7.1 Entity Invariants

| Entidade | Propriedade (invariante) | Origem |
|---|---|---|
| `AuditEventDraft` | Caller **nunca** fornece ator, IP, hashes ou `retention_until` — tudo derivado no impl | ADR §3.1/§3.3 |
| `audit_event` (via recorder) | 1 chamada feliz = exatamente 1 linha com ator/ação/recurso/IP presentes (exceto ator NULL honesto em onboarding) | ADR §8 |

### 7.2 Workflow & State Invariants

- **Fail-closed**: falha do recorder reprova a escrita (503) com 0 linhas — disponibilidade subordinada à prova (preço aceito D2 do owner).
- **Download**: byte entregue ⇒ 1 linha `DOCUMENT_DOWNLOADED`; 304 ⇒ 0; falha de storage ⇒ 0 linhas e 0 bytes; recorder falhou ⇒ 503 e 0 bytes.
- **Denominador**: endpoint conta só se a chamada feliz **persiste** algo. Exceções nomeadas e testadas: `logout` (0 eventos), login/negações (0 eventos globais nesta onda). Endpoint novo sem literal/chamada ⇒ sweep vermelho — exceção silenciosa reprova.
- **Consulta**: recurso de outro tenant ⇒ 404 byte-idêntico ao de inexistente (anti-oráculo); lista vazia do próprio tenant ⇒ 200 vazio; ordenação `occurred_at DESC`; paginação default 0/20, teto 100.
- **Guard R3**: porta `audit/api` permitida no document; DDL/entidade própria de `audit_event` no document segue proibida (guard vermelho).

### 7.3 Generator Constraints (Testing Data)

| Campo | Tipo | Restrição | Objetivo PBT |
|---|---|---|---|
| `action` | enum `AuditAction` | literal ∈ famílias de §3.2 | Qualquer literal fora do enum é impossível por construção |
| `clientIp` | INET | `remoteAddr`; XFF só com `trusted-proxy=true` | XFF forjado sem proxy ⇒ IP = `remoteAddr` |
| `page/size` | query params | default 0/20, teto 100 | `size=500` ⇒ resposta capa em 100 |

## 8. Functional Requirements & Core Journeys

```mermaid
journey
    title Escrita e download com prova consultavel
section Escrita
  Executar escrita persistida: 5: Usuario
  Recorder grava na tx: 5: Sistema
section Download
  Baixar documento 200: 5: Usuario
  Baixar com If-None-Match 304: 3: Usuario
section Consulta
  Admin com AUDIT_READ consulta a trilha: 5: Admin
```

### 8.1 Requisitos funcionais

| ID | Requisito | Rastreio (ADR-002) | Rastreio (PRD) | Critério executável |
|---|---|---|---|---|
| RF-01 | Porta `AuditRecorder.record(draft)` em `audit/api` + `AuditUnavailableException` (503, `BaseException` própria) + impl `@Transactional(REQUIRED)` com `save()`+`flush()` e derivação de hashes/retenção — padrão `AclAuditServiceImpl` sem depender do impl da ACL | §3.1, D1 | RF-02, RF-09 | Unit do impl verde; chamada sem tx ativa ⇒ `AuditUnavailable` 503, 0 linhas (CA-01) |
| RF-02 | Enum `AuditAction` em `audit/api` como única fonte de literais (famílias por controller de §3.2) + `AuditEventDraft` com os campos congelados (sem ator/IP/hash/`retention_until` do caller) | §3.1, §3.2 | RF-09 | `grep` de literais de ação fora do enum = 0; unit do draft rejeita caller com hash/ator (CA-01) |
| RF-03 | Enriquecimento no impl: ator de `CompanyContext` (`companyId/userId/companyUserId`); sem contexto válido ⇒ atores NULL + `companyId` do draft (só registro/onboarding); IP = `remoteAddr`, XFF só com `atlas.audit.trusted-proxy=true` (default falsa) | §3.3, D4 | RF-08, RF-09 | IT/unit: XFF forjado sem proxy ⇒ IP = `remoteAddr`; com proxy ⇒ XFF honrado; onboarding ⇒ atores NULL (CA-02) |
| RF-04 | Cobertura explícita nos serviços de escrita persistidos (metadata, identity company-users/users/change-password, organization, document folders/doc/lock/versions, access-control via `PermissionApplicationServiceImpl`, company, registration) — 1 chamada por operação HTTP feliz, literal do enum | §3.2, D2 | RF-02 | `AuditCoverageSweepIT` = 100% dos persistidos (CA-03) |
| RF-05 | Exceções nomeadas afirmadas: `logout` ⇒ 0 eventos; login sucesso/falha e negações ⇒ 0 eventos globais nesta onda | §3.2 | RF-02 (denominador) | Sweep afirma os zeros; endpoint/mapping novo sem inventário e literal ⇒ vermelho (CA-03) |
| RF-06 | Download: 200 ⇒ exatamente 1 `DOCUMENT_DOWNLOADED` (tx curta própria após sucesso de `openContent`); 304 ⇒ 0; falha de storage ⇒ 0; recorder falhou ⇒ 503 e **0 bytes** (stream descartado) | §3.4, D3 | RF-04 | `AuditDownloadIT` partes (a)–(d) verdes (CA-04) |
| RF-07 | Guard R3: `DocumentLockScopeTest` permite import/uso de `audit/api` no document e segue proibindo DDL/entidade própria de `audit_event` lá; resto do C-09 intocado | §3.5, D7 | RF-07 (não regredir) | Guard verde com recorder no document; DDL plantada no document ⇒ guard vermelho (CA-05) |
| RF-08 | `AUDIT_READ` como 28º código do `PermissionCatalog` (catálogo 27 → 28), concedido por tenant-admin; sem redesenho (C-19 fora) | §3.6, D5 | RF-05, Q-01 | Unit `PermissionCatalogTest` afirma 28 códigos incl. `AUDIT_READ`; sem código ⇒ 403 (CA-06) |
| RF-09 | Consulta `GET /internal/audit/events` (`@HasPermission("AUDIT_READ")`, `@Valid`): filtros `resourceType/resourceId/actorCompanyUserId/from/to`, paginação 0/20 teto 100, ordem `occurred_at DESC`, envelope `content/page/size/totalElements`, `company_id` implícito (param de empresa ignorado/recusado) | §3.6, D6 | RF-01, RF-05 | `AuditQueryIT` partes (b)(d) verdes (CA-06) |
| RF-10 | Anti-oráculo: `resourceId` explícito de outro tenant/inexistente ⇒ 404 byte-idêntico ao de inexistente; nunca 403 por recurso alheio; lista vazia do próprio tenant ⇒ 200 vazio | §3.6 | RF-01, RF-05 | `AuditQueryIT` parte (c) verde (CA-06) |

### 8.2 Requisitos não funcionais

| ID | Requisito | Rastreio | Critério executável |
|---|---|---|---|
| NFR-01 | Fail-closed sem órfão: recorder indisponível reprova a escrita (503) com 0 linhas; rollback da escrita apaga o evento (provado no ADR-001) | §3.1, D1 | `AuditCoverageSweepIT`/`AuditRollbackIT` (ADR-001) verdes; nenhum caller engole exceção do recorder (revisão) |
| NFR-02 | `acl_audit_*` intacta e `AclAuditTransactionIT`/`EveryoneAuditRollbackIT` verdes — a trilha ACL segue a prova da ACL (D1 do ADR-001) | §3.2 (access-control) | `./mvnw clean install` verde (CA-07) |
| NFR-03 | Custo constante por escrita: 1 INSERT + flush na mesma tx/conexão, sem N+1 por requisição (PRE-01) | §3.1 | Sweep mede ≤ 1 query extra por escrita amostrada |
| NFR-04 | Controller nunca chama o recorder nas escritas (quem chama é o serviço); única exceção congelada é o download (§3.4) | §3.1 | Revisão: 0 chamadas a `AuditRecorder` em controllers de escrita |

### 8.3 Critérios de aceite executáveis (comandos a partir de `backend/`, JDK 21 + Docker)

| ID | Comando / asserção | Esperado |
|---|---|---|
| CA-01 | `./mvnw -pl audit/impl -am test` (unit do recorder/draft) | Verde: derivação de hashes/retenção, enriquecimento, `503` sem tx, idempotência sem duplicar |
| CA-02 | `./mvnw -pl bootstrap -am verify -Dit.test=AuditQueryIT` (parte e) | XFF forjado sem `atlas.audit.trusted-proxy` ⇒ IP gravado = `remoteAddr` |
| CA-03 | `./mvnw -pl bootstrap -am verify -Dit.test=AuditCoverageSweepIT` | Denominador = operação persistida: 100% com exatamente 1 evento/chamada feliz; `logout` 0; login 0; inventário versionado dos 52 (14 controllers) com mapping novo sem linha ⇒ vermelho |
| CA-04 | `./mvnw -pl bootstrap -am verify -Dit.test=AuditDownloadIT` | (a) 200 ⇒ 1 `DOCUMENT_DOWNLOADED` com ator/recurso/IP; (b) 304 ⇒ 0 eventos; (c) falha de storage ⇒ 0; (d) recorder forçado a falhar ⇒ 503 e nenhum byte |
| CA-05 | `./mvnw -pl bootstrap -am verify -Dit.test=DocumentLockScopeTest` | Verde com a porta `audit/api` no document; DDL/entidade própria plantada ⇒ vermelho |
| CA-06 | `./mvnw -pl bootstrap -am verify -Dit.test=AuditQueryIT -Dtest=PermissionCatalogTest` | Sem `AUDIT_READ` ⇒ 403; com ⇒ 200 só do tenant, DESC, teto 100; outro tenant ⇒ 404 idêntico; vazio próprio ⇒ 200 |
| CA-07 | `./mvnw clean install` (= `commands.suiteFull`) | Verde integral incluindo `AclAuditTransactionIT`, `EveryoneAuditRollbackIT`, `AuditAppendOnlyIT`, `AuditRollbackIT` (ADR-001) |

## 9. Test Strategy

- **Unit** (Surefire `*Test`, sem Spring/H2): impl do recorder (enriquecimento/hash/retenção/fail-closed/idempotência), `AuditAction`/draft, `PermissionCatalogTest` (28º código), cada `*ServiceImplTest` estendido com o mock da porta nos caminhos auditados (metadata `DocumentTypeServiceImplTest`, identity `CompanyUserServiceImplTest`/`UserServiceImplTest`/`AuthServiceImplTest`, organization `GroupServiceImplTest`/`GroupMemberServiceImplTest`, document `FolderServiceImplTest`/`DocumentServiceImplTest`/`DocumentLockServiceImplTest`/`DocumentVersionServiceImplTest`, access-control `PermissionApplicationServiceImplTest`, company `CompanyServiceImplTest`, registration `RegistrationServiceImplTest`).
- **Integração** (Failsafe `*IT` em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/audit/`, estendendo `AbstractIT`; rodam dentro de `./mvnw clean install`):

| IT | Prova exigida |
|---|---|
| `AuditCoverageSweepIT` | Denominador + exceções nomeadas (§3.2): inventário versionado dos 52 endpoints cruzando mapping real × literal/chamada; 100% persistidos com 1 evento/chamada feliz; `logout` 0; login 0; mapping novo sem inventário ⇒ vermelho |
| `AuditDownloadIT` | 200 ⇒ 1 evento; 304 ⇒ 0; falha de storage ⇒ 0; recorder falhando ⇒ 503 sem bytes |
| `AuditQueryIT` | 403 sem `AUDIT_READ`; 200 só do tenant com DESC/paginação/teto; outro tenant ⇒ 404 idêntico; vazio próprio ⇒ 200; XFF forjado ignorado |
| Guard `DocumentLockScopeTest` (atualizado) | Porta `audit/api` permitida no document; DDL/entidade própria ⇒ vermelho; demais asserções do C-09 intactas |

- **Regressão**: `AclAuditTransactionIT`, `EveryoneAuditRollbackIT`, `AuditAppendOnlyIT`, `AuditRollbackIT` verdes (CA-07).

## 10. Traceability (PRD → SPEC-002)

| PRD | SPEC-002 | Observação |
|---|---|---|
| RF-01 (consulta ordenada, sem edição, corte tenant) | RF-09, RF-10, CA-06 | Forma congelada em §3.6 do ADR |
| RF-02 (52 endpoints, mesma tx, fail-closed) | RF-01, RF-04, RF-05, NFR-01, CA-03 | Denominador = persistida; exceções nomeadas |
| RF-04 (download 200/304) | RF-06, CA-04 | Tx curta própria; byte só com prova |
| RF-05 (`AUDIT_READ` concede tenant admin) | RF-08, RF-09, CA-06 | 28º código, Q-01 |
| RF-07 (não regredir ACL) | RF-07, NFR-02, CA-07 | Guard R3 + ITs ACL verdes |
| RF-08 (IP confiável) | RF-03, CA-02 | `trusted-proxy` default seguro |
| RF-09 (ator/ação/recurso/IP) | RF-01, RF-02, RF-03 | Enriquecimento no impl, nunca no caller |
| RF-03/RF-06 | — (ADR-001) | Imutabilidade/anti-PII no banco: SPEC-001 |

## 11. Fora de escopo e proibições congeladas

- **C-11**: retenção/purge/LGPD/legal hold (emenda A2 em 2 passos). **C-20**: login sucesso/falha e negações (D-13 aberto). **Fast-follow**: painel frontend. **C-19**: RBAC customizado/governança além do 28º código. Range/partial content: regra “byte entregue ⇒ 1 linha” herdada (§7.3 do ADR). Correção dos sites legados de XFF: fora.

Passa a ser proibido (ADR §6): (1) gravar fora da tx (async/evento/outbox/`ContentDownloaded`) como prova; (2) engolir falha do recorder; (3) caller fornecer ator/IP/hash/`retention_until`; (4) literal fora do enum ou endpoint persistido sem chamada; (5) entregar bytes antes do commit da tx de auditoria; (6) filtro de empresa vindo do cliente ou leitura sem `AUDIT_READ`; (7) DDL/entidade própria de `audit_event` no document.

## 12. Riscos e premissas

| ID | Risco/premissa | Mitigação congelada |
|---|---|---|
| PRE-01 | Padrão ACL não cobre os 52 sem N+1 | Sweep piloto por controller + NFR-03 (≤ 1 query extra); endpoint sem hook natural reprova a task, não vira exceção silenciosa |
| PRE-03 | XFF forjável atrás do proxy atual | Default seguro (XFF ignorado sem config) + CA-02 prova o forjado ignorado |
| Q-04 | Range/parcial sem regra | Fora de escopo nomeado: byte entregue ⇒ 1 linha (herda §3.4) |
| Disponibilidade | Recorder fora ⇒ escrita/download reprovados (503) | Preço aceito (D2 do owner); nenhum fail-open escondido |

## 13. Restrições de implementação

- Java 21 + Spring Boot 4.1.1; sem Lombok; sem `@Autowired` em campo; Tomcat only; `ddl-auto=none`.
- Esta decisão **não** tem DDL própria (ADR §9): `AUDIT_READ` é código no catálogo (sem seed SQL), porta/enum são Java, consulta não muda schema. A location Flyway do audit é do ADR-001 — consumida, não re-decidida.
- `@HasPermission` obrigatório em endpoint novo; `@Valid` em DTOs; JPQL parametrizada (padrão `cap(pageable)` da casa para teto 100).
- Controller nunca chama o recorder nas escritas (chama o serviço); exceção única: download (§3.4).
- Nunca editar migration aplicada; qualquer DDL futuro exige migration nova sequencial a `V20261217001` respeitando A1/A2/A3.

## 14. Delta Specs

### Delta: `AGENTS.md`

#### ADDED

> Inserir após o parágrafo do ADR-001 (módulo audit) na seção de estado atual:

```
C-10 (ADR-002) fecha a cobertura: porta `AuditRecorder` fail-closed chamada nos servicos
de escrita persistidos (52 endpoints, denominador = operacao persistida; excecoes nomeadas
`logout`/login -> C-20), download 200 auditado em tx curta (304=0, falha nao entrega bytes),
`AUDIT_READ` como 28o codigo do `PermissionCatalog` (tenant-admin concede) e consulta
`GET /internal/audit/events` paginada anti-oraculo. Guard `DocumentLockScopeTest` atualizado
(R3: porta audit/api permitida no document; DDL propria proibida).
```

### Delta: `.agents/rules/security-standard.md` (item D-16 — resolução)

#### MODIFIED

> **Seção alvo**: linha D-16 (`:617`). Este delta **completa** o delta parcial da SPEC-001: com cobertura + download persistidos, D-16 é resolvida.

```
| **D-16** | auditoria de operacao de documento (§3.1.16) | RESOLVIDO (C-10): trilha `audit_event` (ADR-001) + recorder nos servicos de escrita e download 200 auditado (ADR-002); login/negacoes seguem no C-20 (D-13) | `V20261217001` (audit); `AuditCoverageSweepIT`/`AuditDownloadIT` | resolvido | — |
```

### Sem delta (explícito)

- `application.properties`: a 8ª location Flyway é do ADR-001; `atlas.audit.trusted-proxy` entra como propriedade nova de runtime (catalogada abaixo) sem delta de doc vivo além deste registro.
- `acl_audit_*`: **zero toque** (D1). Segue a prova da ACL.

Propriedade nova de runtime (sem delta de doc vivo): `atlas.audit.trusted-proxy` (default `false` = XFF ignorado) em `backend/bootstrap/src/main/resources/application.properties`.

### Resumo do impacto

| Documento | ADDED | MODIFIED | REMOVED |
|---|---|---|---|
| `AGENTS.md` | 1 parágrafo (cobertura/download/`AUDIT_READ`) | 0 | 0 |
| `.agents/rules/security-standard.md` | 0 | D-16 resolvida (completa SPEC-001) | 0 |
| `application.properties` (runtime) | 1 propriedade `atlas.audit.trusted-proxy` | 0 | 0 |

## 15. Spec-gate (autoavaliação contra `asserts/spec-gate.md`)

- [x] **ADRs**: §1 registra D1–D7 com origem (§3.1–§3.6, §5, §6)
- [x] **DDD Modular**: §2/§5 (porta em `audit/api`, impl em `audit/impl`, web em `audit/web/internal`; serviços chamam, controllers não chamam — exceto download)
- [x] **Segurança/IAM**: §3 (matriz RBAC, `AUDIT_READ` 28º, `@HasPermission`, anti-spoofing/anti-PII)
- [x] **ERD**: §5.1 (consome `audit_event` do ADR-001; sem DDL própria — motivo escrito)
- [x] **Event Registry**: §6 (linhas da trilha + `ContentDownloaded` fora da prova; entrega síncrona na tx)
- [x] **Migrations**: N/A — sem DDL própria (ADR §9, motivo escrito); consome `V20261217001` do ADR-001
- [x] **Invariantes de Entidade**: §7.1
- [x] **Invariantes de Workflow**: §7.2
- [x] **Test Strategy**: §9 (unit por serviço + `AuditCoverageSweepIT`/`AuditDownloadIT`/`AuditQueryIT` + guard R3)
- [x] **Single File**: este documento
- [x] **Domínio claro**: cobertura de escrita + download + consulta da trilha global

Score esperado do portão: 11/11 aplicáveis (Migrations = N/A com motivo declarado no ADR §9, fora do denominador) = **100%**.
