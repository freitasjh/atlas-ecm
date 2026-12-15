# PRD — Auditoria append-only global: trilha imutável de escrita e download (C-10)

> **prd-id**: `prd-auditoria-append-only` (casa com `.spec/prd/prd-auditoria-append-only/`)
> **Dono da aprovação**: owner do produto (humano) — portão humano **deste** PRD; **não** herda o veredito do programa
> **Status**: APROVADO em 2026-12-15 (§16 carimbado pelo owner)
> **Capacidade**: **C-10** 'Audit trail append-only global — capa P0 auditada', esforço **L**, janela **2026-12-30 → 2027-01-12** (`.spec/prd/atlas-ecm-beta/PRD.md:366`)
> **ADRs previstos (após o §16)**: **2** — (a) modelo `audit_event` + imutabilidade no banco; (b) cobertura de escrita + download auditado
> **Mapa das 16 seções**: espelha `.spec/prd/prd-metadados-ricos/PRD.md`; as âncoras `§1..§10` seguem também o template canônico da skill `product-discovery-prd` para fechar o validador `check-prd` sem remover seções
> **Base de verificação**: contexto verificado da análise de **2026-12-14** (fatos observáveis com `arquivo:linha`); `brain_search` indisponível neste ambiente — limitação declarada na Etapa 0 da skill, suprida por fontes observáveis no repositório
> **Decisões confirmadas pelo owner em 2026-12-14** (resposta 'confirmado' à análise — tratadas como **afirmado**, não inferido): **D1** tabela única `audit_event` genérica convivendo com `acl_audit_*` congelada; **D2** gravação explícita via recorder na **mesma tx** da escrita, **fail-closed**; **D3** imutabilidade no banco = trigger `BEFORE UPDATE/DELETE` com `RAISE` + `REVOKE` do role da aplicação; **D4** IP = `remoteAddr`, `X-Forwarded-For` só atrás de proxy confiável configurado; **D5** escopo = 52 endpoints de escrita + download com 200 (304 **não** audita); login sucesso/falha e negações de autorização **fora** (C-20); `AUDIT_READ` no `PermissionCatalog` nesta onda; consulta da trilha por API nesta onda, painel frontend = fast-follow

## 1. Cabeçalho

- Status: aprovado — §16 carimbado em 2026-12-15 pelo owner (P0 Discovery; zero código nesta fase)
- Decisor: owner do produto (humano)
- Aprovador: owner do produto (humano) — ver §16
- Data: 2026-12-14
- Release alvo: 2027-01-12 (fim da janela C-10 no roadmap do programa — `.spec/prd/atlas-ecm-beta/PRD.md:366`)
- Fontes: `.spec/prd/atlas-ecm-beta/PRD.md` (§8.1 `:340`, §9.1 `:366`, critério de pronto `:410`, fila §12.2 `:474`, P0-B §13.1 `:534`); `.doc/roadmap-produto.md:89-90` (métricas), `:433` (história), `:444` (tela); `.doc/especificacao-requisitos-ecm.md:85` (RF29), `:126` (RF-SEC-18), `:259` (caso 10), `:278` (decisão 'tabela PostgreSQL agora'); `.agents/rules/security-standard.md` §3.1.16 `:280-289`, D-13 `:614`, D-16 `:616`; código medido em 2026-12-14

> ❓ Validação: decisor, aprovador, data e fontes identificados? (sim — owner do produto; fontes acima; aprovação no §16, carimbado em 2026-12-15)

## 2. Contexto e objetivo

**Problema P0-B (afirmado — `.spec/prd/atlas-ecm-beta/PRD.md:534` §13.1).** Sem trilha global, upload e download não têm prova persistida para compliance: hoje só ACL persiste trilha (`acl_audit_operation`/`acl_audit_event`) e log SLF4J não é prova (`.doc/especificacao-requisitos-ecm.md:85` RF29). Vender a compliance fica bloqueado.

**Fronteira transacional (afirmado — programa §8.1 `:340`).** A auditoria entra **dentro** da tx de escrita: rollback não pode deixar evento órfão. O padrão já provado é o da ACL (`AclAuditServiceImpl` `@Transactional` REQUIRED, `idempotency_key`+`correlation_id`+`retention_until=occurred_at+7y`, `AuditUnavailableException` reprova a operação — decisão D2 do owner, 2026-12-14).

- Métrica de sucesso: cobertura de auditoria de escrita 100% (52 endpoints POST/PUT/PATCH/DELETE + download com 200) e imutabilidade 0 mutação bem-sucedida em `audit_event` — medir em `AuditCoverageSweepIT` e `AuditAppendOnlyIT` (`.doc/roadmap-produto.md:89-90`; critério de pronto `.spec/prd/atlas-ecm-beta/PRD.md:410`)
- Sinal de rollback: qualquer um dos três se observa em teste — (i) `AuditAppendOnlyIT` verde por tabela vazia ou grant errado (mutação passa); (ii) `AuditCoverageSweepIT` < 100% (endpoint de escrita sem evento); (iii) `EveryoneAuditRollbackIT` ou `AclAuditTransactionIT` vermelhos após a mudança (órfão ou quebra do padrão ACL)

> ❓ Validação: métrica de sucesso e sinal de rollback observáveis? (sim — cobertura 100% dos 52 endpoints + download 200 e 0 mutação, medidos pelos ITs do §5/§6)

## 3. Não-goals e fora de escopo

- **Retenção e LGPD — C-11** (purge, anonimização, legal hold): dependência dura **C-11→C-10** (programa `:367` `[D]`); esta onda só grava, com `retention_until` no mesmo padrão da ACL
- **Painel frontend 'painel de trilha'** (`.doc/roadmap-produto.md:444`, onda 2): fast-follow; nesta onda a consulta é **só por API** (D5, afirmado)
- **Login sucesso/falha e negações de autorização** — C-20 (D5, afirmado); o remanescente D-13 (`.agents/rules/security-standard.md:614`) não é entregue aqui
- **Assinatura digital / hash-chain** de eventos: fora — imutabilidade é do banco (trigger + REVOKE, D3), não criptográfica
- **Alterar `acl_audit_*` congelada** (CHECKs/ações/tabelas): D1 proíbe — AclAudit* e `EveryoneAuditRollbackIT`/`AclAuditTransactionIT` seguem verdes sem tocar no modelo ACL
- **RBAC customizado / governança do `AUDIT_READ`** além de entrar no catálogo: FU-ROADMAP-03 é C-19; aqui entra só o código (D5)
- **Mudar datas, esforços ou ordem de ondas do roadmap**: janela C-10 2026-12-30→2027-01-12 intocada (`:366`)

## 4. Evidência e oportunidade-alvo

Oportunidade-alvo: o administrador de conformidade consulta a trilha de um documento em ordem cronológica, sem edição (`.doc/roadmap-produto.md:433`), com prova persistida de quem/o quê/quando/IP — incluindo DOWNLOAD (`.doc/especificacao-requisitos-ecm.md:85` RF29; `:126` RF-SEC-18).

| Oportunidade | Fonte | Data | Sinal observado |
|---|---|---|---|
| Sem trilha global não há prova p/ compliance; log não é prova (P0-B) | `.spec/prd/atlas-ecm-beta/PRD.md:534` §13.1 | 2026-12-14 | Só `acl_audit_*` persiste; upload/download sem registro (D-16, `.agents/rules/security-standard.md:616`) |
| Imutabilidade exigida no banco, não por convenção | `.spec/prd/atlas-ecm-beta/PRD.md:410` (critério de pronto) | 2026-12-14 | Nenhum `REVOKE`/trigger de imutabilidade em migrations (grep 2026-12-14: 0 hits SQL); append-only hoje é só convenção |
| Cobertura total da superfície de escrita | `.doc/roadmap-produto.md:89` (métrica) | 2026-12-14 | 52 endpoints de escrita em 14 controllers; download 200 sem auditoria (`DocumentControllerV1.java`) |
| Trilha consultável em ordem, sem edição | `.doc/roadmap-produto.md:433` | 2026-12-14 | Não existe tabela `audit_event`, porta global `AuditRecorder` nem módulo `audit` (grep 2026-12-14) |

Fatos observáveis complementares (análise de 2026-12-14): trilha persistida hoje só em access-control (`acl_audit_operation`/`acl_audit_event`, migration `V20260924002__create_acl_audit.sql`) e identity (`identity_global_block_audit`, `V20261010002__identity_global_block_audit.sql:23`); outbox C-08 publica p/ RabbitMQ sem gravar trilha; ator via `CompanyContext` ThreadLocal (`companyId,userId,companyUserId,roles`); IP hoje só em rate-limit/registro. Download atual: `GET /internal/documents/id/content` em `DocumentControllerV1`, sem auditoria, 304 em `If-None-Match` (grep 2026-12-14; o path template com chaves está no contexto verificado do PICCO, §15). `PermissionCatalog` tem 27 códigos hardcoded.

## 5. Premissas e testes

| ID | Premissa | Categoria | Teste | Critério de parada | Responsável | Status | Como medir |
|---|---|---|---|---|---|---|---|
| PRE-01 | O padrão ACL (recorder explícito na tx, fail-closed, idempotência) cobre os 52 endpoints sem N+1 por requisição | técnica | spike de `AuditCoverageSweepIT` num controller piloto (document) medindo queries/evento | > 1 query extra por escrita ou endpoint sem hook natural → reabre D2 no ADR (a) | engineer (RESEARCH) | aberta | `AuditCoverageSweepIT` no piloto: 100% dos endpoints de escrita com evento; ≤ 1 query extra por escrita |
| PRE-02 | Trigger + REVOKE bloqueia `UPDATE`/`DELETE` sem quebrar Flyway nem o role da aplicação em Testcontainers | técnica | spike da migration em `AuditAppendOnlyIT` (tentativa como role da app) | mutação passa, ou migration exige superuser → ADR (a) muda o mecanismo | engineer (RESEARCH) | aberta | `AuditAppendOnlyIT`: tentativa de `UPDATE`/`DELETE` como role da app falha (trigger RAISE + REVOKE); 0 mutação bem-sucedida |
| PRE-03 | `remoteAddr` basta atrás do proxy atual; `X-Forwarded-For` só com proxy confiável configurado (D4) não gera IP forjável | negócio | revisão do topology de deploy + caso no IT com header forjado | qualquer caminho aceita XFF sem proxy confiável → fecha a feature até corrigir | engineer (RESEARCH) | aberta | `AuditDownloadIT` + IT de IP: 200 grava `remoteAddr`, 304 não grava; `XFF` forjado sem proxy confiável ignorado |
| PRE-04 | Dono de `AUDIT_READ` é o tenant admin por padrão (quem aprova a concessão) | negócio | decisão do owner no §16 (Q-01) | sem decisão no §16 → `AUDIT_READ` não entra no catálogo nesta onda | owner (humano) | fechada — decidida no §16 em 2026-12-15 (tenant admin concede `AUDIT_READ`) | trilha de `AUDIT_READ`: sem a permissão → 403; com `AUDIT_READ` (tenant admin) → 200 só dos eventos do próprio tenant |
| PRE-05 | Volume de 52 endpoints + downloads cabe no Postgres sem partição nesta onda | técnica | estimativa de linhas/dia no RESEARCH (endpoints × tráfego) | projeção > limiar declarado → ADR (a) propõe particionamento ou a feature fatia | engineer (RESEARCH) | aberta | `EveryoneAuditRollbackIT` e `AclAuditTransactionIT` seguem verdes; projeção de linhas/dia do RESEARCH dentro do limiar declarado |

> Origem: PRE-01..PRE-03 e PRE-05 são **inferidas** (marcadas aqui; viram fato só com o teste da coluna 4). PRE-04 foi **decidida e afirmada no §16 em 2026-12-15** (tenant admin concede `AUDIT_READ`); o fato afirmado é que `AUDIT_READ` entra no catálogo nesta onda (D5).

> ❓ Validação: toda premissa tem categoria, teste, critério de parada e como medir? (sim — PRE-01..PRE-05 com a coluna 'como medir' preenchida pelos ITs nomeados)

## 6. Requisitos

| ID | História | Critério observável | Prioridade | Motivo | Origem | Risco |
|---|---|---|---|---|---|---|
| RF-01 | Como admin de conformidade, consulto a trilha da minha empresa por API, em ordem cronológica, sem edição | IT de consulta: linhas ordenadas por `occurred_at`, corte por `company_id`, sem endpoint de escrita na trilha | alta | prova p/ compliance (P0-B) | afirmado D1/D5; `.doc/roadmap-produto.md:433` | vazamento cross-tenant |
| RF-02 | Como sistema, toda escrita (52 endpoints) grava evento na mesma tx (fail-closed) | `AuditCoverageSweepIT` = 100%; falha do recorder reprova a escrita sem órfão | alta | critério de pronto `:410` | afirmado D2/D5; programa `:410` | disponibilidade (fail-closed) |
| RF-03 | Como sistema, `UPDATE`/`DELETE` em `audit_event` falham no banco | `AuditAppendOnlyIT`: mutação como role da app → erro (trigger RAISE + REVOKE) | alta | imutabilidade 0 mutação (`roadmap:90`) | afirmado D3; programa `:410` | trigger × Flyway/Docker |
| RF-04 | Como auditor, download com 200 gera evento (quem/o quê/quando/IP); 304 não gera | `AuditDownloadIT`: 200 → 1 evento; `If-None-Match` → 304 sem evento | alta | RF29 inclui DOWNLOAD (`especificacao:85`) | afirmado D5; `especificacao:259` caso 10 | auditar 304 infla volume |
| RF-05 | Como tenant admin, leio a trilha só com `AUDIT_READ` no `PermissionCatalog` | consulta sem `AUDIT_READ` → 403; com → 200 só do meu tenant | alta | menor privilégio na leitura da prova | afirmado D5 | concessão excessiva (Q-01) |
| RF-06 | Como sistema, detalhes JSONB nunca carregam PII/segredo | IT rejeita/challenge payload com email/token/password/secret (padrão `acl_audit_event`) | alta | §3.1.16 (`security:280-289`) | afirmado D5; D-16 (`security:616`) | PII em log/trilha |
| RF-07 | Como sistema, `EveryoneAuditRollbackIT` e `AclAuditTransactionIT` seguem verdes | gate da suíte `mvn clean install` | alta | não regredir o padrão ACL | observado (programa `:410`) | quebra de tx existente |
| RF-08 | Como sistema, IP do evento = `remoteAddr` (XFF só com proxy confiável configurado) | IT: sem proxy confiável, XFF forjado é ignorado | media | D4 anti-spoofing | afirmado D4 | XFF spoofing |
| RF-09 | Como sistema, evento carrega ator (companyId/userId/companyUserId), ação, recurso, timestamp, correlation/idempotency (padrão RF-SEC-18) | IT afirma campos por escrita amostrada; replay idempotente não duplica | media | RF-SEC-18 (`especificacao:126`) | afirmado D1/D2; `especificacao:126` | N+1/volume (PRE-01/PRE-05) |

Decisões de produto que não viram requisito: tabela `audit_event` genérica convivendo com `acl_audit_*` congelada (D1 — não alterar CHECKs/ações da ACL); retenção/LGPD fica em C-11 (§3); painel frontend é fast-follow, consulta por API nesta onda (D5); login/negação ficam em C-20 (§3).

> ❓ Validação: todo requisito RF-nn tem critério observável e origem marcada? (sim — RF-01..RF-09 com origem afirmado/observado na tabela)

## 7. UX/design

- **Sem tela nesta onda** (D5, afirmado): a consulta é por API; o 'painel de trilha' (`.doc/roadmap-produto.md:444`) é fast-follow.
- Contrato da API de consulta deve sustentar a história do roadmap (`:433`): trilha do documento/empresa em ordem cronológica, somente leitura, paginada — forma exata (payload, filtros, paginação) é do ADR (b).
- Estados obrigatórios na API: vazio (sem eventos), 403 sem `AUDIT_READ`, 404 anti-oracle para recurso de outro tenant (§13).

> ❓ Validação: consulta sem tela nesta onda e estados obrigatórios nomeados? (sim — API only; vazio, 403 sem `AUDIT_READ`, 404 anti-oracle)

## 8. Dependências, desvios e ADRs

Dependências: **C-11 depende de C-10** `[D]` (programa `:367`) — C-10 bloqueia retenção/LGPD; C-08 (outbox) já entregue publica p/ RabbitMQ e **não** grava trilha (relay fora do escopo: a trilha é síncrona na tx, D2). Gate de execução: `mvn clean install` (Docker/Testcontainers PostgreSQL 16 + JDK 21); ITs novos em `backend/bootstrap/src/test/java/**/it/audit/` (programa `:410`: `AuditAppendOnlyIT`, `AuditCoverageSweepIT`, `AuditDownloadIT`).

ADRs relacionados: nenhum criado (vedado antes do §16). Previstos **2** após aprovação — (a) modelo `audit_event` + imutabilidade; (b) cobertura + download. Fila do programa §12.2 `:474` (item 6).

### Desvios

Nenhum desvio.

## 9. Perguntas abertas

| ID | Pergunta | Dono | Prazo | Resposta | Data |
|---|---|---|---|---|---|
| Q-01 | Quem aprova/concede `AUDIT_READ` — tenant admin por padrão, ou papel dedicado de compliance? | owner (humano) | 2026-12-30 | **Decidida — tenant admin concede `AUDIT_READ`** (afirmado pelo owner; §16) | 2026-12-15 |
| Q-02 | Shape exato do recorder (porta global × anotações/interceptor nos 52 endpoints) cabe no ADR (a)/(b) ou há restrição de produto? | engineer (RESEARCH) | 2026-12-30 | em aberto — RESEARCH pós-§16 | — |
| Q-03 | `retention_until` na trilha nova segue o padrão ACL (+7y) ou fica para o C-11 definir? | owner (humano) | 2026-12-30 | **Decidida — `retention_until` = agora + 7y, padrão ACL** (afirmado pelo owner; §16) | 2026-12-15 |
| Q-04 | Download auditado cobre só `GET .../content` 200 ou também respostas com range/parcial quando existirem? | product-manager | 2026-12-30 | em aberto — confirmar com D5 | — |

> ❓ Validação: toda pergunta tem dono, prazo e resposta ou está explicitamente em aberto? (sim — Q-01 e Q-03 decididas pelo owner em 2026-12-15; Q-02/Q-04 em aberto com dono)

## 10. Aprovação

- Aprovado por: owner do produto — Dado o PRD submetido ao gate humano §16, Quando o owner decidiu, Então o veredito é APROVADO (ver §16)
- Data: 2026-12-15 — Dado o gate §16, Quando o owner carimbou a aprovação, Então as reservas Q-01/Q-03 ficam afirmadas (§9/§14)

Reservas: Q-01 = tenant admin concede `AUDIT_READ`; Q-03 = `retention_until` agora + 7y, padrão ACL (§9/§14)

**Estado**: **aprovado** pelo owner em 2026-12-15 (§16 carimbado). Este §10 é a âncora executável do validador `check-prd`; o gate humano canônico é o **§16** abaixo. Nenhum ADR/ADR-INDEX nasce antes do §16 (programa §12.3/rito; ver §12).

## 11. Histórias de usuário

- Dado um administrador de conformidade com `AUDIT_READ`, Quando ele consulta a trilha de um documento por API, Então ele vê escritas e downloads em ordem cronológica, sem possibilidade de edição (`.doc/roadmap-produto.md:433`).
- Dado um usuário que executa uma escrita num dos 52 endpoints, Quando a transação commita, Então existe exatamente 1 evento em `audit_event` com ator, ação, recurso e IP.
- Dado um usuário que executa uma escrita num dos 52 endpoints, Quando o recorder falha dentro da transação, Então a escrita é reprovada (fail-closed, D2) e nenhum evento órfão permanece.
- Dado um download com `If-None-Match` válido, Quando o servidor responde 304, Então nenhum evento é gravado.
- Dado um download sem `If-None-Match` válido, Quando o servidor responde 200, Então é gravado exatamente um evento DOWNLOAD (D5).
- Dado um atacante com SQL na conexão da aplicação, Quando ele tenta `UPDATE` ou `DELETE` em `audit_event`, Então o banco recusa a mutação (trigger RAISE + REVOKE, D3), com 0 mutação bem-sucedida.
- Dado um admin de tenant sem `AUDIT_READ`, Quando ele consulta a trilha, Então ele recebe 403.
- Dado um tenant admin com `AUDIT_READ` concedido, Quando ele consulta a trilha, Então ele vê somente eventos do próprio `company_id` (corte por tenant).

## 12. Dependências (detalhe)

- **C-10 → C-11 é dependência dura** `[D]` (programa `:367`): retenção/LGPD escreve sobre a trilha que C-10 cria — sem C-10, C-11 não começa.
- **Outbox C-08 não substitui a trilha**: `OutboundEvent` (companyId/eventType/aggregateType/aggregateId/idempotencyKey/payloadJson/occurredAt) publica p/ RabbitMQ; o relay não grava trilha. A auditoria é explícita na tx (D2), não derivada do outbox.
- **Estado do programa**: `workflow-state.json` com `current_feature=c-09-document-lock` Completed e `next_phase=C-10` (`:801`) — verificado por grep em 2026-12-14; último gate C-09 verde (2293 testes, 2026-11-25) é contexto, não reexecutado nesta fase P0.
- **Rito**: nenhum `ADRs/**`, `ADR-INDEX` ou `RESEARCH.md` antes do §16 preenchido pelo humano. Este PRD para aqui (P0 Discovery).

## 13. Segurança

- **Detalhes sem PII/segredo**: JSONB de detalhes proíbe email/token/password/secret como já faz `acl_audit_event` (D5, afirmado); §3.1.16 (`.agents/rules/security-standard.md:280-289`) — log nunca é prova nem repositório da trilha.
- **Leitura com menor privilégio**: `AUDIT_READ` entra no `PermissionCatalog` nesta onda (D5); 27 códigos hardcoded hoje (FU-ROADMAP-03/RBAC é C-19) — esta onda adiciona 1 código, não redesenha o catálogo.
- **Corte por tenant**: toda consulta filtra por `company_id` do ator (`CompanyContext`: companyId/userId/companyUserId/roles); recurso de outro tenant → 404 anti-oracle (§7).
- **IP confiável**: `remoteAddr` por padrão; `X-Forwarded-For` só atrás de proxy confiável configurado (D4) — header forjado sem proxy é ignorado (RF-08).
- **Imutabilidade da prova**: trigger `BEFORE UPDATE/DELETE` com `RAISE` + `REVOKE` do role da aplicação (D3); a trilha ACL congelada (`acl_audit_*`) não é alterada (D1).

## 14. Perguntas abertas e ledger (detalhe)

**Ledger de origem** (Etapa 0 da skill): **afirmado** = decisões D1–D5 do owner (2026-12-14) e fontes do programa/roadmap citadas; **observado** = fatos de código/docs medidos em 2026-12-14 com `arquivo:linha` (§4); **inferido** = PRE-01..PRE-05 (§5), nunca apresentado como fato. `brain_search` indisponível neste ambiente — declarado no cabeçalho, suprido por fatos observáveis.

**Perguntas decididas pelo humano no §16 em 2026-12-15** (também em §9, com dono/prazo): Q-01 — **tenant admin concede `AUDIT_READ`** (afirmado pelo owner); Q-03 — **`retention_until` = agora + 7y, padrão ACL** (afirmado pelo owner). Q-02 e Q-04 seguem em aberto com RESEARCH/product-manager pós-gate. Nenhuma resposta foi preenchida por inferência.

**Riscos registrados** (do PICCO, viram consequência dos RFs): fail-closed × disponibilidade (RF-02 — recorder fora do ar reprova escrita legítima; é o preço aceito em D2); volume/N+1 (PRE-01/PRE-05, RF-09); spoofing de `X-Forwarded-For` (RF-08); trigger × Flyway em Testcontainers (PRE-02/RF-03).

**Gates G1..G7 (`product-discovery-prd`) — declaração honesta**: G1/G2/G3/G4/G5 fecham por construção neste draft (RFs com origem marcada §6; evidência com fonte+data §4; premissas com categoria/teste/parada §5; métricas mensuráveis §2/§5 do roadmap `:89-90`; fora de escopo nomeado §3). **G6** fecha aqui só como 'nenhum desvio' (§8) — desvios futuros exigem aprovação+guarda registrados. **G7** (artefato existente consistente verificado, não reescrito): não se aplica — não havia PRD anterior de C-10 neste path (verificado por leitura do diretório em 2026-12-14). O veredito semântico final dos gates é do revisor/humano; o `check-prd` confere só forma.

## 15. PICCO (prompt da demanda)

<task>Escrever o PRD do `prd-auditoria-append-only` (C-10) e parar no gate humano §16 — ZERO código, sem ADR/ADR-INDEX, sem editar `workflow-state.json`, sem commit.</task>
<context>Programa `.spec/prd/atlas-ecm-beta/PRD.md:366` C-10 (L, 2026-12-30→2027-01-12), `:410` critério de pronto, `:340` §8.1 (auditoria dentro da tx), `:474` §12.2 item 6 (2 ADRs prováveis), `:534` §13.1 P0-B. Métricas `.doc/roadmap-produto.md:89-90`, história `:433`, tela `:444`. Requisitos `.doc/especificacao-requisitos-ecm.md:85` RF29, `:126` RF-SEC-18, `:259` caso 10, `:278`. Segurança `.agents/rules/security-standard.md:280-289`, D-13 `:614`, D-16 `:616`. Código: só `acl_audit_*` persiste (`V20260924002`); sem `REVOKE`/trigger em migrations; sem tabela `audit_event`/porta `AuditRecorder`/módulo `audit`; outbox C-08 sem trilha; download sem auditoria com 304 em `DocumentControllerV1`; 52 endpoints de escrita em 14 controllers; `PermissionCatalog` com 27 códigos. Decisões D1–D5 confirmadas pelo owner em 2026-12-14 (cabeçalho). Intenção: PRD+RESEARCH aprovável no gate §16, só em `.spec/prd/prd-auditoria-append-only/`.</context>

## 16. Aprovação [obrigatória] — GATE HUMANO

- **Veredito**: APROVADO
- **Data**: 2026-12-15
- **Aprovador**: owner do produto
- **Reservas**: Q-01 = tenant admin concede `AUDIT_READ`; Q-03 = `retention_until` agora + 7y, padrão ACL — ambas registradas como **afirmadas** pelo owner em 2026-12-15 (§9/§14)
- **Portão**: P0→P1 do PRD de domínio (portão próprio, não herdado do roadmap de programa)

*Carimbado pelo product-manager em 2026-12-15 com a decisão do owner do produto (veredito APROVADO, data 2026-12-15). Pré-condição de deploy registrada no RESEARCH: separação owner != app_user (F16); spike S1–S4 de 4h do RESEARCH §7 segue obrigatório antes dos ADRs — falha de S1 = NO-GO do trigger.*

> ❓ Validação: o owner aprovou (veredito + data) antes de qualquer ADR? (sim — veredito APROVADO em 2026-12-15 pelo owner; nenhum `ADRs/**` criado por este carimbo)
