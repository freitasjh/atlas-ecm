---
status: accepted
date: 2026-12-15
decision-makers: owner do produto (humano) — aprovação no merge, não neste rascunho
consulted: RESEARCH.md (parecer técnico, 2026-12-14, Alternativa A recomendada; B/C descartadas com prova) e SPIKE.md (GO com condições A1/A2/A3, absorvidas pelo ADR-001)
informed: product-manager (PRD §16 aprovado)
confidence: alta — mecanismo idêntico ao padrão ACL provado por 6 ITs; download é o único caminho sem precedente e está congelado em §3.4
prd: prd-auditoria-append-only
origin: PRD RF-01/RF-02/RF-04/RF-05/RF-07/RF-08 e D2/D4/D5; Q-01/Q-03 decididas no §16; RESEARCH §2/§2.1/§3; SPIKE §0–§6
depends_on: ADR-001 (modelo audit_event + imutabilidade + módulo audit); consome a tabela e o schema congelados lá
superseded-by: nenhum
---

# ADR-002 — Cobertura de escrita, download auditado e consulta AUDIT_READ (C-10)

> Unidade de decisão: 1 ADR = 1 branch = 1 PR (merge humano). Este rascunho nasce `proposed`
> (índice `todo`) e **não** vira `accepted` sem aprovação humana observável no merge. Ritualmente:
> nenhuma branch foi criada e nenhum commit foi feito nesta fase (ordem do lead, P1 do C-10) — a
> coluna `branch` do índice registra o nome **planejado**
> (`adr/prd-auditoria-append-only/02-cobertura-download`).

- **Decisão**: adotamos o **recorder explícito síncrono na tx** (Alternativa A do RESEARCH, padrão
  `AclAuditServiceImpl`): porta `AuditRecorder` em `audit/api`, chamada dentro do
  `@Transactional(REQUIRED)` de cada serviço de escrita, **fail-closed** (`AuditUnavailable` 503
  reprova a escrita); o download grava em **tx curta própria após sucesso** de leitura do conteúdo
  e **não entrega bytes** se a auditoria falhar; `AUDIT_READ` entra como **28º código** do
  `PermissionCatalog` (tenant-admin concede — Q-01, §16) e a consulta é `GET /internal/audit/events`
  paginada, com 404 anti-oráculo cross-tenant.
- **Motivo**: o critério de pronto do programa exige cobertura 100% dos 52 endpoints de escrita +
  download 200 dentro da tx (fronteira §8.1) — e as fontes alternativas estão medidas como
  incompletas ou fail-open (F15: `company`/`registration` publicam zero eventos, `safePublish`
  engole falha; outbox C-08 não grava trilha e entrega com DLQ). Só a chamada explícita prova
  cobertura por endpoint no sweep.
- **Alternativas descartadas**: `@TransactionalEventListener` sobre eventos de domínio (B — §5),
  consumer async do outbox (C — §5), anotação/interceptor AOP como mecanismo único (§5).
- **depende-de**: **ADR-001** (tabela `audit_event`, imutabilidade, módulo `audit`). Depende
  também do PRD `prd-auditoria-append-only` aprovado em 2026-12-15 (§16) e do `RESEARCH.md`.
- **Interface congelada**: **§3** (assinatura da porta e do draft, enrich de ator/IP, catálogo de
  ações e denominador do sweep, exceções nomeadas, download, `AUDIT_READ`, shape da consulta).
- **Fora desta decisão**: **§7** (retenção/purge/LGPD = C-11; login/negações = C-20; painel
  frontend = fast-follow; SCHEMA/tabela = ADR-001).
- **Status**: `proposed` (rascunho de 2026-12-15; aprovação humana no merge — índice `todo`).

---

## 1. Contexto e evidência verificada

Fatos conferidos por leitura direta do repositório em 2026-12-15 (prefixo `F` do RESEARCH §1):

| # | Fato | Onde |
|---|---|---|
| F2 | Porta estreita `AclAuditService.record(operation, events)`; impl `@Transactional(REQUIRED)`, idempotência `(company_id, idempotency_key)`+fingerprint, `AuditUnavailableException`(503) fail-closed, `save()` em loop + `flush()` | `access-control/api/.../AclAuditService.java:12-15`; `access-control/impl/.../AclAuditServiceImpl.java:43-91` (503 `:219-235`) |
| F12 | Download sem auditoria: responde 304 em If-None-Match antes de abrir conteúdo; o 200 não grava. `openContent` é `@Transactional(SUPPORTS, readOnly=true)` (:364), publica `ContentDownloaded` **antes** do `storage.load` (:384) e o evento **não tem companyId** | `document/web/internal/.../DocumentControllerV1.java` (`download`, ~:194-228); `document/impl/.../DocumentVersionServiceImpl.java:364-387`; `document/api/.../events/ContentDownloaded.java:6` |
| F13 | Superfície medida: **52** endpoints POST/PUT/PATCH/DELETE em **14** controllers — metadata 8; identity 14 (company-users 7 + users 4 + auth 3); organization 6; document 14 (folders 4 + doc 4 + lock 4 + versions 2); access-control 6; company 3; registration 1 | Recontado em 2026-12-15: `grep` das anotações de mapping write nos 14 controllers = 52 (8+7+4+4+4+4+4+3+3+3+3+2+2+1 por arquivo, ver §3.2) |
| F14 | `PermissionCatalog` hardcoded com **27** códigos (`catalog.put` ×27); `AUDIT_READ` **não existe** (0 hits em `backend/`) | `security/impl/.../permission/PermissionCatalog.java:88-135` (RESEARCH); recontado 2026-12-15 (= 27) |
| F15 | Eventos de domínio in-process **incompletos**: `company`/`registration` publicam zero; `update/delete` de documento não publicam; `FolderServiceImpl.safePublish` **engole** exceção de publish (:704-710); login roda em tx `readOnly` | greps do RESEARCH §1 + leitura 2026-12-15 |
| F7/R3 | **Guard vigente proíbe `audit_event` no módulo document**: varre `backend/document` por literais (split para não auto-flag) e exige zero hits | `bootstrap/it/document/DocumentLockScopeTest.java:105-110` (`noBrokersSchedulersOrAuditTable`) |
| F8/F9 | Outbox C-08: envelope sem actor/IP; relay at-least-once com backoff/DLQ **não grava trilha**; único produtor hoje = 4 eventos de lock | `platform/api/.../OutboundEvent.java:10-18`; `RESEARCH.md` §1 F8/F9 |

Exceções nomeadas na superfície (RESEARCH §2.1): `logout` é POST sem escrita de serviço (no-op
cliente); login (2 dos 3 POSTs de auth) e negações estão fora por D5/C-20 — o remanescente D-13
permanece aberto até o C-20, sem promessa nesta onda. `registration` manipula `CompanyContext`
manualmente (`RegistrationServiceImpl.java:98-103`): ator/company vêm do **resultado** da criação,
não do ThreadLocal pré-existente (§3.3).

## 2. Decisão

| # | Pergunta | Decisão (congelada) |
|---|---|---|
| D1 (D2 do PRD) | Mecanismo de gravação | **Recorder explícito síncrono** (Alternativa A): chamada direta à porta `AuditRecorder` dentro da tx de cada serviço de escrita; falha de auditoria ⇒ `AuditUnavailable`(503) reprova a operação. B e C descartadas em §5. |
| D2 | Cobertura: catálogo ou interceptor? | **Catálogo fechado em código + chamada explícita por serviço** — enum `AuditAction` em `audit/api` é a única fonte de literais (§3.2); anotação/interceptor AOP rejeitado (§5). Denominador do sweep = **operação persistida** (§3.2). |
| D3 (D5 do PRD) | Download 200/304 | 200 grava **1** evento `DOCUMENT_DOWNLOADED` em **tx curta própria após o sucesso** da leitura; falha de auditoria ⇒ **não entrega bytes** (503). 304 e falha de storage gravam **0**. É o congelamento da "decisão a congelar" do RESEARCH §2.1 (§3.4). |
| D4 (D4 do PRD) | IP/ator no evento | Impl enriquece de `CompanyContext` + `remoteAddr`; `X-Forwarded-For` só com proxy confiável **configurado** (propriedade nova, default seguro) (§3.3). |
| D5 (Q-01 do PRD) | Quem lê | `AUDIT_READ` = **28º** código do `PermissionCatalog`; **tenant-admin concede** (afirmado pelo owner, §16). Sem o código ⇒ 403; com ⇒ 200 só do próprio tenant. |
| D6 (D5 do PRD) | Consulta | `GET /internal/audit/events` paginada, filtros por recurso/ator/período, `company_id` **implícito**; recurso explicitamente pedido de outro tenant ⇒ **404 anti-oráculo** (§3.6). |
| D7 (R3) | Guard do document | `DocumentLockScopeTest` é atualizado nesta onda: passa a **permitir** o uso da porta `audit/api` no módulo document e a **proibir** DDL/tabela própria `audit_event` lá (§3.5). Sem isso, o gate do C-09 quebra ao adicionar o recorder no document. |

## 3. Interface congelada

Alterar qualquer item abaixo é **nova decisão** (novo ADR), não ajuste de implementação.

### 3.1 Porta `AuditRecorder` (audit/api) e semântica fail-closed

```java
package br.com.fusionlf.ecm.audit.api.service;

public interface AuditRecorder {
    void record(AuditEventDraft draft) throws AuditUnavailableException;
}
```

- **Pacote/tipo**: `br.com.fusionlf.ecm.audit.api.service.AuditRecorder` (módulo ADR-001); tipos puros
  em `audit/api`, impl em `audit/impl` — consumidores dependem **só** de `audit/api` (aciclicidade).
- **`AuditUnavailableException`** (novo, `audit/api/.../exception/`): estende `BaseException`,
  HTTP **503**. Não reusar a classe aninhada da ACL (`AclAuditServiceImpl:219`) — módulo novo não
  depende de impl de access-control. Mesmo contrato: qualquer falha de persistência/idempotência
  do recorder vira 503 e reprova a operação (fail-closed, D2).
- **Transação**: o impl é `@Transactional(REQUIRED)` — **participa** da tx do caller sem criar a
  própria (exceto o caminho de download, §3.4, onde o caller abre tx curta dedicada). Sem tx ativa
  no caminho de escrita, o impl falha alto (`AuditUnavailable`) em vez de gravar fora da fronteira —
  nunca grava async nem engole exceção.
- **Quem chama**: o **serviço de escrita** (impl de domínio), após a mutação persistida e **antes**
  do commit, 1 chamada por operação HTTP. Controller nunca chama o recorder (regra da casa: sem
  regra de negócio no controller) — exceto o download, cuja gravação é do caminho do controller por
  não haver serviço transacional de escrita (§3.4).

**`AuditEventDraft`** (tipos congelados; o caller **não** fornece ator, IP, hashes nem retenção):

| Campo do draft | Origem |
|---|---|
| `action` | literal do enum `AuditAction` (§3.2) — único vocabulário |
| `resourceType` / `resourceId` | alvo da operação (resourceId NULL quando sem alvo único) |
| `outcome` | `SUCCESS` nas escritas commitadas; `REJECTED` só onde o caller já modela recusa gravada (vocabulário do ADR-001 §3.1) |
| `correlationId` | correlação da requisição/operação (padrão ACL) |
| `idempotencyKey` | chave estável da operação; replay não duplica (`UNIQUE (company_id, idempotency_key)` — ADR-001) |
| `requestPayload` | payload canônico da operação (string/JSON) — o impl deriva `request_fingerprint` e `payload_hash` (SHA-256 hex); o caller nunca fornece hash |
| `details` | JSONB objeto do caller, **sem** chaves proibidas (CHECK do ADR-001 recusa `email/name/path/password/secret/token/payload`); ids afetados de lote em array quando aplicável |
| `companyId` (override, só registro/onboarding) | presente **só** quando não há `CompanyContext` válido (criação de empresa/usuário): vem do **resultado** persistido; ausente nos demais caminhos (§3.3) |

O impl deriva: `occurred_at` (relógio do banco/servidor), `retention_until = occurred_at + 7y`
(nunca do caller — padrão F3), ator/IP (§3.3), e faz `save()` + `flush()` na tx (padrão F2).
Cada item proibido acima é contrato: caller fornecendo hash, IP ou ator é erro de revisão.

### 3.2 Catálogo de ações, mecanismo e denominador do sweep

**Mecanismo congelado: chamada explícita + catálogo em código.** Cada serviço de escrita chama
`record(...)` diretamente; o literal vem do enum `AuditAction` (`audit/api`) — **nenhum** outro
ponto do código pode inventar ação. Famílias por controller (52 endpoints medidos, F13):

| Controller (módulo) | Escrita | Famílias de `action` no enum |
|---|---|---|
| `DocumentTypeController` (metadata) | 8 | `DOCUMENT_TYPE_CREATED/UPDATED/DELETED`, `FIELD_ADDED/UPDATED/REMOVED` |
| `CompanyUserController` (identity) | 7 | `COMPANY_USER_CREATED/UPDATED/DELETED/BLOCKED/UNBLOCKED/ROLE_GRANTED/ROLE_REVOKED` |
| `UserController` (identity) | 4 | `USER_CREATED/UPDATED/DELETED/PASSWORD_CHANGED` |
| `AuthController` (identity) | 3 | ver exceções abaixo — **nenhuma** ação de login nesta onda |
| `GroupController` + `GroupMemberController` (organization) | 6 | `GROUP_CREATED/UPDATED/DELETED`, `GROUP_MEMBER_ADDED/REMOVED` |
| `FolderControllerV1` (document) | 4 | `FOLDER_CREATED/UPDATED/MOVED/DELETED` |
| `DocumentControllerV1` (document) | 4 | `DOCUMENT_CREATED/UPDATED/DELETED/STATUS_CHANGED` (+ download, §3.4) |
| `DocumentLockControllerV1` (document) | 4 | `DOCUMENT_CHECKED_OUT/CHECKED_IN/LOCK_RELEASED/FORCE_UNLOCKED` |
| `DocumentVersionControllerV1` (document) | 2 | `VERSION_CREATED/VERSION_RESTORED` |
| `NodePermissionController` + `DocumentPermissionController` (access-control) | 6 | `PERMISSION_GRANTED/REVOKED/REPLACED` (linha genérica; a trilha `acl_audit_*` segue **intacta** e é a prova da ACL — D1 do ADR-001) |
| `CompanyController` (company) | 3 | `COMPANY_CREATED/UPDATED/DELETED` (nilpotente de ator no onboarding, §3.3) |
| `RegistrationController` (registration) | 1 | `COMPANY_REGISTERED` (companyId do resultado, ator NULL honesto) |

Regras congeladas do catálogo:

- **1 endpoint de escrita persistida ⇒ 1 literal ⇒ 1 chamada**; criar/atualizar/apagar/restaurar
  são literais distintos (nunca um genérico `WRITE`). Lote (move/delete em árvore) = **1 linha**
  com ids afetados em `details` (ADR-001 §3.1).
- A **lista exata** de literais vive no enum; esta tabela congela as **famílias por controller** e a
  regra 1:1. Acrescentar endpoint sem literal correspondente reprova o sweep (§8), não vira ajuste.

**Denominador do sweep = operação persistida** (não "endpoint HTTP"): endpoint conta se a chamada
feliz persiste algo. Daí as **exceções nomeadas**, congeladas e testadas (§8):

| Exceção | Tratamento |
|---|---|
| `logout` (POST no-op cliente, sem escrita de serviço) | **Não audita.** Está fora do denominador; `AuditCoverageSweepIT` afirma **0 eventos** para ele (evita falso-negativo; RESEARCH §2.1) |
| `login` sucesso/falha (auth) e negações de autorização | **Fora nesta onda** (D5 → C-20; remanescente D-13 aberto). Sweep afirma 0 eventos globais nesses caminhos; nenhuma promessa de trilha de login é feita aqui |

Todo o resto dos 52 é operação persistida auditável. Endpoint novo sem escrita persistida só entra
como exceção **nomeada neste ADR** — exceção silenciosa reprova o sweep.

### 3.3 Enrichment: ator e IP (o impl, nunca o caller)

- **Ator**: `actor_user_id`/`actor_company_user_id`/`company_id` de `CompanyContext` (F10:
  `companyId/userId/companyUserId/roles` via ThreadLocal do `CompanyContextFilter`). Sem contexto
  válido, o impl usa o `companyId` do draft (§3.1) e grava atores **NULL** — honesto, nunca fabricado
  (mesma regra do `origin=BACKFILL` com ator NULL de F5).
- **IP**: `remoteAddr` da requisição corrente por padrão. `X-Forwarded-For` é honrado **somente** se
  a propriedade nova `atlas.audit.trusted-proxy` indicar proxy confiável configurado (**default
  seguro = desabilitada**, XFF ignorado). Header forjado sem proxy confiável é ignorado (RF-08).
  Os sites legados que confiam em XFF sem allowlist (F11/DV-2) **não** são corrigidos nesta onda.
- `registration`: `companyId` do resultado da criação; o `CompanyContext` manipulado manualmente em
  `RegistrationServiceImpl.java:98-103` **não** é a fonte do ator. Idem `CompanyServiceImpl.create`.

### 3.4 Download auditado (200 grava, 304 não, falha não entrega)

Caminho medido (F12): o controller resolve os metadados da versão, responde 304 em If-None-Match
válido, senão chama `openContent` — que é `SUPPORTS/readOnly`, publica `ContentDownloaded` **antes**
do load e sem `companyId`. Esse evento **não** é a fonte da trilha. Congelado:

1. **304** (If-None-Match válido): retorna **antes** de qualquer gravação — **0 eventos**.
2. **200**: após `openContent` retornar com sucesso (stream aberto), o controller chama o recorder
   para **uma** linha `DOCUMENT_DOWNLOADED` (`resourceType=DOCUMENT`, `resourceId` do documento,
   ator/IP enriquecidos pelo impl) em **tx curta de escrita própria** — nunca reutilizar a tx
   readOnly de `openContent` nem o evento pré-load.
3. **Fail-closed = não entrega bytes**: se o recorder falhar (`AuditUnavailable` 503), a resposta
   **não** devolve o stream. O stream aberto é descartado/fechado; nenhum byte do conteúdo sai sem
   prova. (Fail-open com métrica foi rejeitado: destruiria a prova RF29 do DOWNLOAD.)
4. **Falha de storage** (`openContent` lança antes do recorder): **0 eventos** — prova só existe
   para bytes efetivamente entregáveis.

### 3.5 Guard `DocumentLockScopeTest` (R3) — atualização congelada

A SPEC desta onda atualiza `DocumentLockScopeTest.noBrokersSchedulersOrAuditTable`
(`bootstrap/it/document/DocumentLockScopeTest.java:105-110`, escopo `backend/document`):

- **Passa a permitir**: referência à porta `audit/api` no módulo document (import/uso de
  `AuditRecorder`, `AuditEventDraft`, `AuditAction`) — é o recorder gravando a trilha global, não
  tabela do C-10.
- **Continua proibido** (o guard segue falhando se encontrar): DDL ou entidade **própria** de
  `audit_event` dentro de `backend/document` (ex.: `CREATE TABLE audit_event`, `@Table` de auditoria,
  repository/entidade de trilha no document). A tabela mora só no módulo `audit` (ADR-001).
- A atualização é **delimitada** ao literal/alvo do guard: o resto do teste do C-09 (Rabbit listeners,
  Quartz, colunas de lock) **não muda**. Sem esta atualização nomeada, adicionar o recorder no
  document reprova o gate do C-09 — por isso ela é item de SPEC deste ciclo, não descoberta.

### 3.6 `AUDIT_READ` e API de consulta (shape congelado)

- **`AUDIT_READ` entra como 28º código** em `PermissionCatalog` (`catalog.put` ×27 → ×28; F14),
  concedido pelo **tenant-admin** (Q-01 afirmado, §16). Não há redesenho do catálogo nesta onda
  (RBAC customizado é C-19). Sem `AUDIT_READ` na empresa do ator ⇒ **403** em qualquer leitura.
- **Rota**: `GET /internal/audit/events` em `audit/web/internal`, `@HasPermission("AUDIT_READ")`.
- **Company implícito**: `company_id` **sempre** do `CompanyContext` do ator; parâmetro de empresa
  vindo do cliente é **ignorado/recusado** (nunca filtro). Toda resposta é recortada ao tenant.
- **Filtros** (todos opcionais, combináveis): `resourceType`, `resourceId` (UUID),
  `actorCompanyUserId` (UUID), `from`, `to` (instantes sobre `occurred_at`), `page`/`size`
  (default 0/20, teto 100 — padrão `cap(pageable)` da casa). Ordenação congelada: `occurred_at DESC`
  (a história do roadmap pede ordem cronológica; o índice composto do ADR-001 sustenta o DESC).
- **Anti-oráculo**: se `resourceId` é informado explicitamente e **não pertence** ao tenant corrente
  (inexistente ou de outro tenant), a resposta é **404** com corpo byte-idêntico ao de recurso
  inexistente — nunca 403 por recurso alheio, nunca lista vazia que distinga "não é seu" de
  "não existe". Sem `resourceId`, lista vazia do próprio tenant é **200** (estado vazio legítimo).
- **Item da lista** (campos, todos do próprio tenant): `eventId`, `actorUserId`,
  `actorCompanyUserId`, `action`, `resourceType`, `resourceId`, `outcome`, `occurredAt`,
  `correlationId`, `clientIp`, `details`. Envelope paginado no padrão da casa: `content`, `page`,
  `size`, `totalElements`. Nenhum endpoint de escrita sobre a trilha existe (imutabilidade, ADR-001).

---

## 4. (sem seção própria — alternativas em §5; A1/A2/A3 do spike vivem no ADR-001 §6)

> Este ADR consome as condições do spike via ADR-001: A1 (REVOKE morde o owner), A2 (purge C-11 em
> 2 passos) e A3 (FK de entrada sob REVOKE) são consequências lá. Nada aqui as reabre.

---

## 5. Alternativas rejeitadas

| Alternativa (`RESEARCH` §2) | Motivo em uma linha |
|---|---|
| **B — `@TransactionalEventListener` sobre eventos de domínio** | Cobertura medida incompleta (F15: `company`/`registration` publicam zero, `update/delete` não publicam) **e** `FolderServiceImpl.safePublish` (:704-710) **engole** a falha de publish — auditoria que engole falha é falsa cobertura; `ContentDownloaded` é pré-load, sem companyId nem IP (F12). BEFORE_COMMIT cumpriria rollback, mas sem completar o barramento o sweep 100% não fecha — trabalho maior que A. Pode existir como complemento futuro (cache/analytics), nunca como prova. |
| **C — consumer async do outbox gravando `audit_event`** | **Fail-open**: a escrita commita e a prova pode parar em DLQ/retry sem ninguém saber (relay at-least-once, F8) — viola a fronteira §8.1 e o critério P0-B (prova atrasada quebra "consulta em ordem" após a ação). Envelope sem actor/IP exigiria publicar evento por escrita (≈ custo de A) + consumer + dedup. O outbox segue para distribuição (C-25), não para prova. |
| **Anotação/interceptor AOP como mecanismo único** (Q-02 do PRD) | Esconde o ponto de escrita da revisão do serviço (mesmo defeito de invisibilidade de B), tropeça no download readOnly/SUPPORTS e no contexto manual do registro, e foge do padrão ACL provado (chamada explícita, F2). A cobertura tem que ser **visível por serviço** para o sweep cobrar 100% — AOP a tornaria inferência, não fato. |
| **Fail-open no download** (entregar bytes mesmo se o recorder falhar) | Destrói a prova RF29 exatamente no caminho que o PRD exige (DOWNLOAD): byte entregue sem linha é download inauditável. O preço congelado é 503 sem bytes (§3.4.3). |

---

## 6. Consequências

**Positivas**

- Cobertura **provável por endpoint**: o sweep conta operações persistidas com chamada visível por
  serviço (§3.2); `EveryoneAuditRollbackIT`/`AclAuditTransactionIT` seguem verdes pela mesma tx (RF-07).
- Download com prova real: 200 = 1 linha com quem/o quê/quando/IP; 304 = 0; falha = 0 linhas e 0 bytes.
- Leitura com menor privilégio e sem oráculo cross-tenant (§3.6); `acl_audit_*` intocada (D1).

**Negativas (declaradas, não escondidas)**

- **Disponibilidade**: recorder fora do ar reprova escrita legítima e download (fail-closed é o preço
  aceito em D2 do owner — disponibilidade subordinada à prova para compliance).
- Custo de manutenção: endpoint novo exige literal no enum + chamada + linha no inventário do sweep
  — é o custo deliberado de D2 (a alternativa invisível era B/AOP, rejeitada).
- O download passa a ter 1 tx curta extra por entrega (INSERT+commit) antes dos bytes — latência
  marginal vs download, mas é caminho quente: qualquer lentidão do `audit_event` aparece aqui primeiro.
- `logout`/login sem trilha nesta onda é lacuna **declarada** (C-20/D-13), não defeito escondido.

**Passa a ser proibido**

1. Gravar trilha fora da tx da escrita (async, evento AFTER_COMMIT/outbox, ou `ContentDownloaded`)
   como prova — B/C rejeitadas em §5.
2. Engolir falha do recorder (`safePublish`-style) em qualquer caminho auditado.
3. Caller fornecer ator, IP, hash ou `retention_until` no draft (§3.1/§3.3).
4. Literal de ação fora do enum `AuditAction`; endpoint persistido sem chamada/literal (sweep reprova).
5. Entregar bytes de download antes do commit da tx de auditoria (§3.4.3).
6. Filtro de consulta por empresa vindo do cliente; qualquer leitura sem `AUDIT_READ` (403) ou com
   vazamento cross-tenant.
7. Reintroduzir no módulo document DDL/entidade própria de `audit_event` (§3.5).

---

## 7. Fora desta decisão

### 7.1 Retenção, purge, LGPD, legal hold — **C-11**

Dependência dura C-11 → C-10. Esta decisão grava `retention_until` (ADR-001) e nada mais apaga;
a emenda de purge em 2 passos (A2) é do C-11.

### 7.2 Login sucesso/falha e negações — **C-20**

Excluídos por D5. O remanescente D-13 (`.agents/rules/security-standard.md:614`) permanece aberto;
esta onda afirma 0 eventos de login **como comportamento desejado desta onda**, não como esquecimento.

### 7.3 Outros não-escopos

- Painel frontend 'painel de trilha' (fast-follow) — a API de §3.6 é o contrato; tela nenhuma é decidida aqui.
- Mapa/schema da tabela e imutabilidade — ADR-001 (deste depende este).
- RBAC customizado e governança além do 28º código (C-19); correção dos sites legados de XFF (DV-2).
- Migração da trilha ACL para o modelo genérico — proibida por D1; as duas trilhas coexistem.
- Range/partial content quando existirem (Q-04 do PRD segue com o product-manager; hoje só há o
  caminho 200/304 medido em F12 — respostas parciais futuras herdam "byte entregue ⇒ 1 linha").

---

## 8. Provas exigidas na implementação

Todos em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/audit/` (programa `:410`),
estendendo `AbstractIT`:

| IT | O que **precisa** provar |
|---|---|
| **`AuditCoverageSweepIT`** | Denominador = **operação persistida** (§3.2): inventário versionado dos 52 endpoints (14 controllers) cruzando mapping real × literal/chamada; **100%** dos persistidos com exatamente 1 evento por chamada feliz (ator/ação/recurso/IP presentes, como RF-09); **exceções nomeadas afirmadas**: `logout` ⇒ 0 eventos, login ⇒ 0 eventos globais nesta onda; endpoint/mapping novo sem linha no inventário ⇒ **vermelho** (nenhum endpoint escapa em silêncio). |
| **`AuditDownloadIT`** | (a) download 200 ⇒ **exatamente 1** evento `DOCUMENT_DOWNLOADED` com ator/recurso/IP; (b) `If-None-Match` válido ⇒ 304 e **0** eventos; (c) falha de storage ⇒ 0 eventos; (d) recorder forçado a falhar ⇒ **503 e nenhum byte entregue** (fail-closed §3.4.3). |
| **`AuditQueryIT`** | (a) sem `AUDIT_READ` ⇒ **403**; (b) com `AUDIT_READ` (tenant-admin concede) ⇒ 200 **só** com eventos do `company_id` do ator, ordem `occurred_at DESC`, paginação com teto; (c) `resourceId` de **outro tenant** ⇒ **404** byte-idêntico ao de recurso inexistente (anti-oráculo); (d) lista vazia do próprio tenant ⇒ 200 vazio; (e) XFF forjado sem `atlas.audit.trusted-proxy` ⇒ IP gravado é o `remoteAddr` (RF-08). |
| **Guard atualizado** | `DocumentLockScopeTest` (§3.5) verde com a nova regra: porta `audit/api` permitida no document; DDL/entidade própria de `audit_event` no document segue **vermelha-o-guard**. |

Regressão obrigatória sem tocar em `acl_audit_*`: `AclAuditTransactionIT`, `EveryoneAuditRollbackIT`
e os `*IT` ACL seguem verdes (RF-07). Rollback sem órfão é provado no `AuditRollbackIT` do ADR-001.

---

## 9. Migração

- **Sem DDL própria nesta decisão.** O nome congelado do ciclo é único e mora no ADR-001:
  `backend/audit/dbupdate/src/main/resources/db/migration/audit/V20261217001__create_audit_event.sql`
  (formato V + 20261217 + 001; justificativa no ADR-001 §9). Este ADR **não** cria segunda migration:
  `AUDIT_READ` é código no `PermissionCatalog` (não precisa de seed SQL), a porta/enum são Java, e a
  consulta não muda schema.
- **Mudanças não-DDL congeladas** (SPEC deste ciclo):
  - `catalog.put` do `AUDIT_READ` (27º → 28º) em `PermissionCatalog.java`;
  - propriedade nova `atlas.audit.trusted-proxy` (default **desabilitada** = XFF ignorado, §3.3);
  - a linha `classpath:db/migration/audit` em `spring.flyway.locations` (`application.properties:3`)
    é do ciclo do ADR-001 §3.4 — este ADR a consome, não a re-decide;
  - atualização delimitada do guard `DocumentLockScopeTest` (§3.5) — teste, não schema.
- Qualquer DDL futuro sobre `audit_event` (coluna/índice/seed) exigirá migration **nova** no pacote
  `audit`, sequencialmente posterior a `V20261217001`, e respeitando as camadas de imutabilidade do
  ADR-001 (A1/A2/A3) — nunca edição da migration aplicada.
- **Gate**: `SchemaAlignmentTest` (ADR-001 §8) + `AuditCoverageSweepIT`/`AuditDownloadIT`/`AuditQueryIT`
  verdes no `mvn clean install` (Docker/Testcontainers PostgreSQL 16 + JDK 21).

---

## 10. Rito de branch/PR — intenção declarada

O template diz "1 ADR = 1 branch = 1 PR (merge humano)". **Esta fase não criou branch nem commit**
(ordem explícita do lead, P1 do C-10). O `ADR-INDEX.md` registra
`branch = adr/prd-auditoria-append-only/02-cobertura-download` (nome **planejado**, padrão
`^adr/[slug]/NN-slug$`) e `merge = aguardando revisão humana`, porque este ADR está `proposed` e
**nenhum merge ocorreu** — o ledger não afirma artefato que não existe. Este ADR depende do ADR-001:
consome a tabela/módulo congelados lá e só anda quando o anterior for aceito/mergeado (ordem 2 no
índice). O merge é, e permanece, **humano**.

**Perguntas abertas:** nenhuma herdada em aberto para esta decisão — Q-01 (`AUDIT_READ` pelo
tenant-admin) e Q-03 (`retention_until` +7y) foram decididas pelo owner em 2026-12-15 (§16); Q-02
é respondida pela decisão D2/§3 deste ADR; Q-04 (range) fica registrada como não-escopo nomeado em
§7.3 com dono product-manager no PRD — nenhum byte entregue fora do 200/304 medido fica sem regra
("byte entregue ⇒ 1 linha", §7.3).

