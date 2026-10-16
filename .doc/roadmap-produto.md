# PRD — Atlas ECM: roadmap de produto até o Beta completo

> **prd-id**: `atlas-ecm-beta` (a materializar como `.spec/prd/atlas-ecm-beta/`)
> **Dono da aprovação**: owner do produto (humano) — portão P0→P1
> **Status**: `draft`
> **Tipo de rota**: planejamento de produto — PRD de **programa** (não feature isolada)
> **Mapa das 16 seções**: §1, §2, §5, §6, §7, §9 e §16 são **obrigatórias**; §3, §4, §8, §10–§15 são recomendadas.
> **Fonte das decisões travadas**: `workflow-state.json` → bloco `roadmap_program` (confirmado em 2026-10-16) + `follow_ups` FU-ROADMAP-01..06.
> **Escopo deste arquivo**: roadmap de programa. Os PRDs por domínio são **propostos** em §12.2 e nascem em `.spec/prd/**` na onda seguinte.
> **Base de verificação**: todo dado de estado neste documento foi verificado por varredura direta no repositório em 2026-10-16 (`grep`/`find`/`git log`).
> **Nota de orçamento (NFR-5)**: o teto de 120 linhas / 15 linhas por seção do template vale para os PRDs por domínio. Este é o contêiner do programa e por construção é maior.

## Sumário de conformidade com a aceitação

| # | Critério de aceite | Onde está neste arquivo | Estado |
|---|---|---|---|
| 1 | PRD com as 16 seções (§1, §2, §5, §6, §7, §9, §16) aprovado por `PRD-01` | §1…§16 abaixo; contrato estrutural honrado (`## <N>. <título>` em linha única, marcador `> ❓ Validação:` nas obrigatórias) | 🟠 estrutura honrada; verde **condicionado** ao portão humano (§16) e à materialização em `.spec/prd/**` — ver §14, FU-ROADMAP-04 |
| 2 | Toda capacidade com dependência + critério de pronto verificável + esforço + prazo com fator de confiança | §9.1 (dependência, esforço, prazo, confiança) + §9.2 (critério de pronto) | ✅ 25/25 capacidades |
| 3 | Ondas com fronteira vendável explícita e escopo congelado | §6.1 | ✅ 9/9 ondas |
| 4 | §16 vazio, aguardando o portão P0→P1 | §16 | ✅ labels presentes, valores vazios por decisão |

---

## 1. Problema [obrigatória]

Um ECM sem membro capaz de escrever, sem trilha de auditoria, sem busca por conteúdo e sem controle comercial de licença **não é vendável**: o comprador de ECM compra prova de conformidade e de localização do documento, não um repositório de arquivos.

Hoje o Atlas ECM tem fundação sólida e produto quase inerte: a ACL por nó, o isolamento multi-tenant e o enforcement L1 existem e são provados por 104 ITs, mas o **default de produção (`atlas.acl.l1.stage=A`) deixa um `COMPANY_MEMBER` sem `FOLDER_WRITE`/`FOLDER_MOVE`/`DOCUMENT_WRITE`** — o membro comum não cria pasta nem sobe documento. A busca só filtra nome/status/tipo. Não existe taxa de auditoria global, taxonomia, OCR, preview, quota aplicada ou licenciamento.

> ❓ Validação: a dor existe hoje e dói o bastante para justificar a mudança? (sim — a alavanca desligada é reproduzível: `application.properties:26` + `L1EnforcementIT:240`)

## 2. Objetivo [obrigatória]

Ao fim do programa, o Atlas ECM é **demonstrável e vendável em dois modos** — SaaS multi-tenant e on-premise single-tenant — com: um membro comum operando conteúdo ponta-a-ponta; todo documento localizável por conteúdo, metadado e classificação; todo acesso e edição rastreável em trilha imutável; e consumo controlado por franquia (SaaS) ou licença (on-premise).

Objetivo mensurável: **9 ondas fechadas, cada uma com harness E2E verde, até 2027-07-02** (8 comprometidas; a 9ª é condicional a gatilho comercial declarado).

> ❓ Validação: o objetivo é mensurável e não é uma solução? (sim — conta ondas fechadas com evidência, não descreve implementação)

## 3. Contexto e evidências

### 3.1 Estado verificado no código (2026-10-16)

| Camada | Estado | Evidência |
|---|---|---|
| **Sólido** | Multi-tenancy row-level: 26 tabelas com `company_id` (50 arquivos SQL); resolução per-request por `CompanyContextFilter` + `CompanyContextTenantResolver` + `TenantContextInterceptor` (claim JWT) | varredura de `backend/**` |
| **Sólido** | ACL por nó completa: `node_grant` + `acl_resolution_snapshot` + `acl_grant_revision` + `acl_audit_operation` + `node_grant_seed_manifest`; dado derivado convergido em migration real | `V20260927001__converge_tenant_roots.sql` |
| **Sólido** | Enforcement L1 real: `PermissionCatalog` (28 códigos) + `PermissionEvaluator` + `PermissionInterceptor`; sweep de rotas `@HasPermission`; código desconhecido → 403 fail-closed | `L1EnforcementIT`, `AclSecuritySweepIT`, `TenantScopedRouteSweepIT` |
| **Sólido** | Escala de teste: 118 classes `*Test`, 104 `*IT` (53 em `it/accesscontrol`, 17 em `it/document`), 34 migrations, 12 contexts, frontend com 37 componentes | `find backend -name '*IT.java'` |
| **Alavanca desligada** | `stage A` do L1 → membro só tem READ | `bootstrap/.../application.properties:26`; documentado como transitório em `L1EnforcementIT:240` |
| **Ausente** | taxonomia, captura/digitalização, OCR, check-in/check-out (`document_lock` = 0 hits), preview/rendition (0 hits), busca full-text (0 hits), audit global (só `acl_audit_*`), RBAC customizado (sem `role_permission`), API pública/M2M (superfície 100% `/internal/*`), webhooks/outbox (0 hits), Dockerfile/compose da aplicação, enforcement de quota (`storage_quota_bytes` só como coluna), security headers/CORS, refresh token (0 hits), MFA (0 hits), `S3ContentStorage` (port existe, impl não) | varredura dirigida por literal |
| **Raso** | `document_type` + `metadata_definition` com `field_type ∈ {TEXT,NUMBER,DATE,ENUM}` e `options TEXT`; `metadata_json` JSONB por versão | `metadata/.../V20260910002__create_metadata.sql` |
| **Raso** | `version_number` denso + restore de versão; sem MAJOR/MINOR (`version_kind` = 0 hits) | `document/api` |

### 3.2 Base de estimativa (explícita — nenhum prazo neste documento existe sem ela)

- **Calibração observada**: `git log` = **33 commits entre 2026-09-03 e 2026-10-14** (~6 semanas), **1 humano + agentes**, entregando 6 bounded contexts ponta-a-ponta (company, identity, organization, metadata, document, access-control), registration e security, 34 migrations, 222 classes de teste e 37 componentes de UI.
- **Modelo derivado**: **1 semana de calendário ≈ 7 unidades de esforço**, onde `S=1.5u`, `M=4u`, `L=9u`, `XL=16u`. Esse número já embute (a) a aceleração por agentes e (b) a reserva de **25–30%** para portões HITL, code review e harness E2E (§5 H3, 30–60 min por sub-fase).
- **Regra de conversão**: `semanas = Σ unidades ÷ 7`, arredondado para cima em blocos de 1 semana. Folga por onda declarada em §6.1.
- **Fator de confiança por capacidade** (§9.1):
  - **ALTA** — o mecanismo já existe no código e há IT de referência para estender.
  - **MÉDIA** — subsistema novo com desenho claro, sem precedente no repositório.
  - **BAIXA** — depende de escolha externa (motor de OCR, container OnlyOffice, criptografia/air-gap do license server) ou de decisão comercial ainda não tomada.
- **Calendário**: as janelas de onda já acomodam ~2 semanas agregadas de feriados BR e recesso de fim de ano (2026-12-25, 2027-01-01, Carnaval 2027, 2027-03-26 Sexta-feira Santa). Não há desconto adicional.

## 4. Público e impacto

| Público | O que ganha | Onda em que passa a valer |
|---|---|---|
| **Cliente SaaS (multi-tenant)** | planos com franquia, storage escalável, papéis próprios, MFA | 5, 6 |
| **Cliente on-premise (single-tenant)** | instalação autocontida, licença com controle de pagamento | 1 (piloto), 7 (comercial) |
| **Compliance / jurídico** | trilha append-only, retenção, legal hold, LGPD | 2 |
| **Time de operação documental** | digitalização em lote, OCR, preview sem download | 4 |
| **Usuário final** | busca por conteúdo, metadado e classificação | 3 |
| **Integrador / TI** | API pública, autenticação máquina-a-máquina, webhooks | 8 (condicional) |

Impacto negativo explícito: nas ondas 6 e 7 o repositório passa por cirurgia estrutural (RBAC dinâmico, schema-per-tenant). Ambas exigem janela de regressão dedicada — ver §8 R1 e R5.

## 5. Métricas de sucesso [obrigatória]

| Métrica | Como medir | Meta |
|---|---|---|
| Membro comum opera conteúdo | `RootMemberFolderCreationIT` + `FolderControllerIT` + `DocumentControllerIT` verdes com `atlas.acl.l1.stage=B` como default | 100% |
| Cobertura de auditoria de escrita | `AuditCoverageSweepIT` — endpoints `/internal/**` de escrita que emitem evento ÷ total | 100% |
| Imutabilidade da trilha | `AuditAppendOnlyIT` — `UPDATE`/`DELETE` em `audit_event` falham com o grant revogado | 0 sucesso de mutação |
| Não-vazamento na busca | `SearchAclLeakIT` + `TenantIsolationACLIT` + `NoReadAccessIT` | 0 vazamento |
| Enforcement de quota | `QuotaEnforcementIT` — upload além da franquia retorna 4xx acionável | 100% |
| Instalação on-premise | `OnPremSmokeIT` — do zero (compose) até login + upload | ≤ 30 min |
| Invariante transacional preservada | `TenantAdminRootGrantTransactionIT` + `CompanyRootProvisioningIT` + `TenantRootProvisioningGateIT` verdes após cada onda que toca fronteira transacional | 100% das ondas |
| Saúde da suíte | `mvn clean install` (valor de `commands.suiteFull`) | 0 falhas / 0 erros / 0 skips não autorizados |
| Ondas fechadas na data estimada | Onda fechada com harness E2E (§5 H3) verde na data de §6.1 | ≥ 6 de 8 |

> ❓ Validação: ao menos uma métrica tem a coluna "como medir" preenchida? (sim — todas as nove)

## 6. Escopo [obrigatória]

### 6.1 Ondas, fronteira vendável e escopo congelado

Modelo: `Σ` = soma das unidades de esforço das capacidades da onda; `cap` = semanas × 7u; `folga` = cap − Σ.

| Onda | Janela estimada | Capacidades | Σ / cap | Folga | Fronteira vendável (o que fica demonstrável por harness) | Escopo congelado ao fim da onda |
|---|---|---|---|---|---|---|
| **0 — Habilitação P0** | 2026-10-19 → 2026-10-30 | C-01, C-02 | 8u / 14u | 43% | Um membro comum **cria pasta e sobe documento**; isolamento por tenant e ACL por nó provados por IT; documentação de governança re-baselinada no estado real do código | Stage B do L1 ativo por default com rollback provado; dívida FU-04/05/06 zerada |
| **1 — Conteúdo rico, versionado e instalável** | 2026-11-02 → 2026-11-27 | C-03…C-07 | 22.5u / 28u | 20% | Tipos de documento com **formulário rico validado no servidor** e revisões **MAJOR/MINOR**; o produto **instala numa VM sem internet** | Modelo de metadados congelado (tipo, validação, versionamento de schema, herança) |
| **2 — Ciclo de vida controlado, auditável e conforme** | 2026-11-30 → 2027-01-22 | C-08…C-11 | 36u / 42u | 14% | **Ninguém edita sem check-out**; toda ação fica em **trilha imutável**; retenção e legal hold aplicáveis por tipo | Contrato de eventos (outbox) congelado; modelo de `audit_event` congelado; política de retenção congelada |
| **3 — Encontrar** | 2027-01-25 → 2027-02-26 | C-12, C-13 | 25u / 35u | 29% | **Achar qualquer documento por conteúdo, metadado e classificação** — com corte por ACL no índice | Vocabulário de taxonomia e schema de índice congelados; contrato de busca congelado |
| **4 — Digitalizar e visualizar (integração 1)** | 2027-03-01 → 2027-04-09 | C-14, C-15, C-16 | 34u / 42u | 19% | **Digitalizar papel em lote, indexar por OCR e visualizar no browser sem baixar** | Contrato de ingestão (push/pull) congelado; pipeline de OCR congelado; chave de rendition congelada (`versionId`) |
| **5 — Escala de armazenamento e planos SaaS** | 2027-04-12 → 2027-04-30 | C-17, C-18 | 18u / 21u | 14% | **SaaS com franquia aplicada** e conteúdo em **S3**, com estado compartilhado entre instâncias | Modelo de planos/franquia e contrato de storage congelados |
| **6 — Identidade e segurança comercial** | 2027-05-03 → 2027-05-28 | C-19, C-20 | 25u / 28u | 11% | **Papéis definidos pelo próprio tenant** + MFA + headers/CORS/refresh rotativo | Modelo de RBAC por tenant congelado; política de MFA congelada |
| **7 — Multi-tenant em escala e distribuição** | 2027-05-31 → 2027-07-02 | C-21, C-22 | 32u / 35u | 9% | **Schema-per-tenant no mesmo PostgreSQL** + **licença on-premise com controle de pagamento** | Modelo de seleção de schema e contrato de licença congelados |
| **8 — API pública e integração M2M** *(condicional)* | 2027-07-05 → 2027-07-31 | C-23, C-24, C-25 | 22u / 28u | 21% | **Superfície pública versionada** com auth máquina-a-máquina e **webhooks com entrega confiável** | Contrato público v1 congelado |

**Beta comprometido: 2027-07-02** (fim da onda 7). **Beta completo com a onda 8: 2027-07-31.**

**Condição de disparo da onda 8**: existência de demanda comercial declarada por escrito (contrato, LOI ou pedido nomeado de cliente). Sem gatilho, a onda 8 não entra no calendário e o Beta encerra em 2027-07-02 — o produto não depende dela para ser vendável.

### 6.2 O que ENTRA

Captura/digitalização (push e pull); OCR; metadados ricos; taxonomia; versionamento MAJOR/MINOR; check-in/check-out; preview/rendition; busca full-text; audit trail append-only; retenção/LGPD; RBAC customizado por tenant; P0 de segurança (headers/CORS/refresh/MFA); quota + planos; estado distribuído + S3; pacote on-premise; license server; schema-per-tenant; API pública + auth máquina-a-máquina + webhooks sob demanda comercial.

> ❓ Validação: o escopo é fechado o bastante para caber em um ADR? (sim — cada capacidade de §9.1 pertence a exatamente um PRD de §12.2, e nenhum PRD passa de 5 ADRs)

## 7. NÃO entra [obrigatória]

- **CMIS** — não é épico. Entra apenas sob exigência contratual futura declarada por escrito (§14 P-06).
- **Aplicativo mobile** — não é épico nesta janela. A UI é web (Vue 3 + shadcn-vue).
- **IA / classificação automática de conteúdo** — não é épico. A classificação vem de taxonomia curada por humano (C-12).
- **Adapters Azure/GCP** — fora. O contrato de storage é o port `ContentStorage` (`document/api`); a única implementação nova é S3-compatível (C-18), que cobre MinIO on-premise.
- **Marketplace de terceiros** — fora.
- **Workflow/BPMN de aprovação** — fora desta janela (não foi declarado no escopo do usuário).
- **Federação de identidade (OAuth2/OIDC/SAML/LDAP)** — fora. `AuthenticationProvider` é abstração mantida para o futuro; a entrega desta janela é local + MFA (C-20).
- **Notificações por e-mail/push** — fora, exceto o transporte genérico de webhooks (C-25, condicional).
- **Migração de conteúdo legado / conectores ECM de terceiros** — fora.
- **Multi-região, DR geográfico, criptografia de campo por tenant** — fora desta janela; §14 P-07.

> ❓ Validação: o que não entra está declarado, não inferido? (sim — oito exclusões nomeadas, com o portão de exceção para CMIS)

## 8. Riscos e mitigação

| # | Risco | Nível | Mitigação |
|---|---|---|---|
| **R1** | **Invariante `Propagation.MANDATORY` quebrada por mudança de fronteira transacional** → reabre a janela split-brain do bug P0 `acl-seed-tenant-no-root` (`TenantAdminRootGrantListener` e `PersonalFolderProvisioner` consomem eventos na transação do produtor) | 🔴 | Contrato: **produtor e consumidor permanecem na mesma conexão/transação**. Prova obrigatória em toda onda que toque fronteira: `TenantAdminRootGrantTransactionIT` (publicar fora de tx falha alto) + `CompanyRootProvisioningIT` (TC-08/11/12) + `TenantRootProvisioningGateIT` (gate de CI) + `PersonalFolderProvisioningIT`. Decisão D1=b (schema-per-tenant no **mesmo** PostgreSQL, nunca banco físico) existe exatamente para preservar isso. Ver §8.1 |
| **R2** | **`stage A` do L1 impede membro de criar pasta e subir documento** — o produto está inerte para o caso de uso mais básico | 🔴 | C-01 na onda 0, com `L1StageBRollbackIT` provando A→B→A sem perda de acesso. Nenhuma onda de feature começa antes |
| **R3** | **Busca full-text sem filtro de ACL vaza documento** entre tenants e entre usuários do mesmo tenant (índice é leitura fora do `NodePermissionResolver`) | 🔴 | ADR obrigatório no `prd-busca-full-text` fixando o corte no índice por `acl_grant_revision` + snapshot; `SearchAclLeakIT` (novo) + `TenantIsolationACLIT` + `NoReadAccessIT` + `AclSnapshotConsistencyIT` como gate. Sem ADR aprovado, C-13 não inicia |
| **R4** | **Dependência externa de runtime**: motor de OCR self-hosted e container OnlyOffice têm dono de deploy indefinido (risco já registrado em `.doc/roadmap-mvp-beta.md`) | 🟡 | ADR de escolha **antes** de codar (é o que rebaixa C-15 e C-16 para confiança BAIXA). Fallback declarado: sem conversor, o preview degrada para download autenticado — a onda 4 permanece vendável |
| **R5** | **Schema-per-tenant multiplica 34 migrations × N schemas** e permite divergência silenciosa entre tenants | 🟡 | `prd-schema-per-tenant` exige ADR de migração por schema + novo `SchemaAlignmentAllTenantsIT` (extensão de `SchemaAlignmentTest` para varrer todos os schemas) + `SchemaDriftGateIT` no `suiteFull` |
| **R6** | **Gates de UI não resolvíveis pelo config**: `harness.config.json` tem `commands.suiteFull`/`unit` apenas, ambos `mvn clean install`; não há `commands.frontendTest`/`frontendBuild` | 🟡 | Registrar como follow-up de governança; até lá, o gate de UI é `npm run test:run` + `npm run build` (`.agents/rules/frontend-coding-standards.md`). Toda capacidade com UI cita esta dupla em §9.2 |
| **R7** | **Dívida de governança**: a prosa de `.agents/rules/prd-adr-pipeline.md` promete `PRD-01`/`ADR-01`/`ADR-02` rodando via `scripts/static-checks.mjs` no `suiteFull`; `scripts/` **não existe** na raiz e o `suiteFull` é `mvn clean install` | 🟡 | C-02 (onda 0): decisão explícita entre **criar o runner** ou **corrigir a prosa** (FU-ROADMAP-04). `AGENTS.md` (FU-05) e `.doc/especificacao-requisitos-ecm.md` (FU-06) re-baselinados no mesmo passo |
| **R8** | **Reempacotar on-premise a cada onda** (imagem e compose envelhecem) | 🟢 | `OnPremSmokeIT` entra no `suiteFull`; o custo de re-testar é de minutos, não de dias |
| **R9** | Ticket médio de manutenção: 118 `*Test` + 104 `*IT` crescem a cada onda e o `mvn clean install` alonga o ciclo de feedback | 🟢 | Aceito. Ordem de grandeza medida no fim de cada onda; se o `suiteFull` passar de ~20 min, a paralelização de módulos entra como item de infra (§14 P-08) |

### 8.1 Fronteira transacional por capacidade (obrigatório — nomeia o teste que protege)

Toda capacidade abaixo altera uma fronteira transacional ou o caminho que publica/consome evento de domínio. Nenhuma delas inicia sem declarar no seu PRD que produtor e consumidor permanecem na mesma transação, com a prova nomeada.

| Capacidade | Fronteira tocada | Teste que protege |
|---|---|---|
| C-08 outbox | publicação de evento sai da transação e vai para o relay | `TenantAdminRootGrantTransactionIT` + `OutboxRollbackIT` (novo) + `OutboxRelayIT` (novo) |
| C-09 check-in/check-out | aquisição de lock atômica + geração de versão na mesma tx do `check-in` | `ConcurrencyIT` + `DocumentLockIT` (novo) |
| C-10 audit append-only | auditoria dentro da tx de escrita (rollback não pode deixar evento órfão) | `EveryoneAuditRollbackIT` + `AclAuditTransactionIT` + `AuditAppendOnlyIT` (novo) |
| C-11 retenção/LGPD | purge/anonimização em lote sobre linhas auditadas | `AclAuditRetentionIT` + `RetentionPurgeJobIT` (novo) |
| C-17 quota + planos | contabilização de consumo concorrente ao upload | `RootFolderQuotaRateLimitIT` + `QuotaEnforcementIT` (novo) |
| C-19 RBAC customizado | L1 passa a resolver papel dinâmico no mesmo caminho do `@HasPermission` | `L1EnforcementIT` + `AclSecuritySweepIT` + `TenantScopedRouteSweepIT` |
| C-21 schema-per-tenant | seleção de schema troca o alvo das queries **sem** trocar conexão/transação | `TenantAdminRootGrantTransactionIT` + `TenantRootProvisioningGateIT` + `SchemaIsolationIT` (novo) |

**Regra de retenção do `stage A`** (`L1EnforcementIT:240`) e das cinco entradas de projeção com `REPEATABLE_READ` (`backend-coding-standards.md`, desvio DEV-06): qualquer capacidade acima que precise mexer nessas duas exceções registradas exige SPEC nova; não é ajuste incidental.

## 9. Requisitos funcionais [obrigatória]

Cada linha de §9.1 **é** uma tarefa datada (granularidade escolhida: prazo por tarefa). Dependência marcada **[D]** = dura (verificada no código, ordem obrigatória) ou **[R]** = recomendada (julgamento; pode ser reordenada com justificativa no PRD). `—` = sem dependência.

### 9.1 Capacidades, dependência, esforço, prazo e confiança

| id | Capacidade | Onda | Depende de | Tipo | Esforço | Prazo estimado | Confiança |
|---|---|---|---|---|---|---|---|
| **C-01** | Ativação do stage B do L1 (membro escreve) — capa P0 | 0 | — | — | M | 2026-10-19 → 2026-10-23 | ALTA |
| **C-02** | Re-baseline de governança + materialização do PRD do programa — capa de dívida FU-04/05/06 | 0 | — | — | M | 2026-10-26 → 2026-10-30 | ALTA |
| **C-03** | Metadados ricos — núcleo de tipos e validação | 1 | — | — | L | 2026-11-02 → 2026-11-13 | MÉDIA |
| **C-04** | Schema de metadados versionado + herança entre tipos | 1 | C-03 | **[D]** | M | 2026-11-16 → 2026-11-20 | MÉDIA |
| **C-05** | Índice de busca de metadados (GIN + flag "pesquisável") | 1 | C-03 | **[D]** | S | 2026-11-20 → 2026-11-23 | ALTA |
| **C-06** | Versionamento MAJOR/MINOR | 1 | — (document já versiona denso) | — | M | 2026-11-23 → 2026-11-27 | ALTA |
| **C-07** | Pacote on-premise single-tenant (embalagem) | 1 | — | — | M | 2026-11-23 → 2026-11-27 | ALTA |
| **C-08** | Plataforma assíncrona confiável (outbox + relay) — capa P0 auditada | 2 | — | — | L | 2026-11-30 → 2026-12-11 | MÉDIA |
| **C-09** | Check-in / check-out (lock de documento) | 2 | C-06 (base de versão), C-08 (evento de lock) | **[R]** | L | 2026-12-14 → 2026-12-24 | ALTA |
| **C-10** | Audit trail append-only global — capa P0 auditada | 2 | — | — | L | 2026-12-28 → 2027-01-08 | MÉDIA |
| **C-11** | Retenção e LGPD | 2 | C-10 | **[D]** | L | 2027-01-11 → 2027-01-22 | MÉDIA |
| **C-12** | Taxonomia (categorias, hierarquia de assuntos, tags) — FU-ROADMAP-02 | 3 | C-03, C-04 | **[D]** | L | 2027-01-25 → 2027-02-05 | MÉDIA |
| **C-13** | Busca full-text (conteúdo + metadado + taxonomia) | 3 | C-12 **[D]** + C-03 **[D]** | **[D]** | XL | 2027-02-08 → 2027-02-26 | MÉDIA |
| **C-14** | Captura / digitalização (push e pull, lote, dedup, fila de exceção) | 4 | C-13, C-03 | **[R]** | XL | 2027-03-01 → 2027-03-26 | BAIXA |
| **C-15** | OCR | 4 | C-14 | **[R]** | L | 2027-03-29 → 2027-04-09 | BAIXA |
| **C-16** | Preview / rendition (chave = `versionId` imutável) | 4 | C-06 | **[D]** | L | 2027-03-29 → 2027-04-09 | BAIXA |
| **C-17** | Quota com enforcement + planos — capa P0 auditada | 5 | C-08 | **[R]** | L | 2027-04-12 → 2027-04-23 | ALTA |
| **C-18** | Storage S3 + estado distribuído | 5 | C-07 | **[R]** | L | 2027-04-19 → 2027-04-30 | MÉDIA |
| **C-19** | RBAC customizado por tenant — FU-ROADMAP-03 | 6 | C-20 | **[R]** | XL | 2027-05-03 → 2027-05-21 | MÉDIA |
| **C-20** | P0 de segurança restante (headers, CORS, refresh rotativo, MFA) | 6 | — | — | L | 2027-05-17 → 2027-05-28 | ALTA |
| **C-21** | Schema-per-tenant (seleção de schema, mesmo PostgreSQL) | 7 | C-19 | **[R]** | XL | 2027-05-31 → 2027-06-18 | MÉDIA |
| **C-22** | License server on-premise (controle de pagamento) | 7 | C-07, C-17 | **[R]** | XL | 2027-06-14 → 2027-07-02 | BAIXA |
| **C-23** | API pública versionada (`/public/v1`) | 8 *(cond.)* | C-19, C-21 | **[R]** | L | 2027-07-05 → 2027-07-16 | MÉDIA |
| **C-24** | Autenticação máquina-a-máquina (client credentials, escopos) | 8 *(cond.)* | C-23 | **[D]** | M | 2027-07-12 → 2027-07-16 | MÉDIA |
| **C-25** | Webhooks com entrega confiável (assinatura, retry, DLQ) | 8 *(cond.)* | C-08, C-23 | **[D]** | L | 2027-07-19 → 2027-07-31 | MÉDIA |

Legenda de esforço: **S** = 1.5u (~1–2 dias) · **M** = 4u (~1 semana) · **L** = 9u (~1,5–2 semanas) · **XL** = 16u (~3–4 semanas). Fator de confiança: ver §3.2.

**Ordem obrigatória confirmada pelo código** (espinha dura, §12.1): C-03 → **C-12** → **C-13** (metadados ricos antes de taxonomia e busca); C-06 → **C-16** (versionamento antes de preview, porque a chave de rendition é `versionId`); C-10 → **C-11** (audit antes de retenção). **Stage B do L1 (C-01) e quota (C-17) são capas próprias**, nunca diluídas em épico de feature.

### 9.2 Critério de pronto — verificável por comando ou IT nomeado

Comando canônico de `harness.config.json`: **`mvn clean install`** (`commands.suiteFull` e `commands.unit` têm hoje o mesmo valor). Toda capacidade exige esse comando verde; abaixo consta **adicionalmente** o que prova especificamente a capacidade. ITs novos seguem a convenção do repositório: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/<área>/<Nome>IT.java`.

| id | Critério de pronto (além de `mvn clean install` verde) |
|---|---|
| **C-01** | `L1EnforcementIT`, `RootMemberFolderCreationIT`, `FolderControllerIT`, `DocumentControllerIT` e `TenantScopedRouteSweepIT` verdes com `atlas.acl.l1.stage=B` como default em `application.properties:26`; **novo** `it/security/L1StageBRollbackIT` prova A→B→A sem perda de acesso; `RootEveryoneLockoutIT` e `NoReadAccessIT` continuam verdes (o membro ganha escrita, não MANAGE) |
| **C-02** | `.spec/prd/atlas-ecm-beta/{PRD.md,RESEARCH.md,ADR-INDEX.md}` materializados; invocação direta de `runPrdChecks(root)` (`.agents/skills/prd-adr-pipeline/checks.mjs`) retorna `ok:true` com `PRD-01`/`ADR-01`/`ADR-02` = PASS; `AGENTS.md` e `.doc/especificacao-requisitos-ecm.md` sem afirmação refutada por `git log`/`find`; decisão registrada para FU-ROADMAP-04 (runner **ou** correção da prosa) |
| **C-03** | **novos** `it/metadata/MetadataFieldTypeIT` (BOOLEAN, multi-valor, lookup entre tipos, default, regex/min-max, ordem/agrupamento de formulário, flag pesquisável) e `MetadataValidationIT` (obrigatório ausente → 406 com campos); `SchemaAlignmentTest` verde para toda coluna nova; migrations com `ddl-auto=none` preservado |
| **C-04** | **novo** `it/metadata/MetadataSchemaVersionIT` (alterar o schema não corrompe `metadata_json` de versões antigas) + `MetadataInheritanceIT` (herança entre tipos, override explícito); `MetadataControllerIT` (existente) verde |
| **C-05** | migration com índice GIN; **novo** `it/metadata/MetadataIndexPlanIT` afirma uso do índice via `EXPLAIN` e ausência do campo fora do filtro em campo não pesquisável |
| **C-06** | migration `document_versions.version_kind`; **novo** `it/document/VersionKindIT` (bump MAJOR/MINOR, restore de MAJOR, densidade de `version_number` preservada, default `MINOR`); `DocumentVersionControllerIT` e `ConcurrencyIT` verdes |
| **C-07** | `docker/Dockerfile` multi-stage + `docker/docker-compose.onprem.yml` (app + PostgreSQL) sobem do zero em perfil single-tenant; **novo** `it/ops/OnPremSmokeIT` (Flyway aplica, admin inicial autentica, cria pasta, sobe documento) verde; documentação de instalação executada literalmente por um humano na bancada |
| **C-08** | migration `domain_event_outbox`; **novos** `it/platform/OutboxRelayIT` (evento gravado na tx do produtor, entregue após commit, reentrega idempotente por chave, broker indisponível não perde evento) e `OutboxRollbackIT` (rollback não publica); `TenantAdminRootGrantTransactionIT` verde (prova de que a `Propagation.MANDATORY` segue intacta) |
| **C-09** | migration `document_lock`; **novo** `it/document/DocumentLockIT` (aquisição atômica → 409 na corrida, `check-in` gera versão, `force-unlock` por MANAGE auditado, stale takeover por `expires_at`, `document_lock` nunca em `documents`); `ConcurrencyIT` verde |
| **C-10** | migration `audit_event` com `UPDATE`/`DELETE` negados no banco; **novos** `it/audit/AuditAppendOnlyIT` (mutação falha), `AuditCoverageSweepIT` (todo endpoint `/internal/**` de escrita produz evento — 100%), `AuditDownloadIT`; `EveryoneAuditRollbackIT` e `AclAuditTransactionIT` verdes |
| **C-11** | **novos** `it/retention/RetentionPolicyIT` (retenção por tipo bloqueia purge), `LegalHoldIT`, `LgpdErasureIT` (anonimização preserva a trilha), `RetentionPurgeJobIT`; `AclAuditRetentionIT` verde |
| **C-12** | **novos** `it/taxonomy/TaxonomyHierarchyIT` (árvore de assuntos, ciclo rejeitado, profundidade), `TaxonomyAssignmentIT` (atribuição por tipo, obrigatoriedade), `TaxonomyVocabularyGovernanceIT` (merge/rename auditado, sem referência órfã) |
| **C-13** | **novos** `it/search/FullTextSearchIT` (conteúdo + metadado + taxonomia, facetas, paginação, ranking), `SearchAclLeakIT` (usuário sem READ não vê o documento no resultado — corte no índice por `acl_grant_revision`), `SearchExtractionIT` (texto extraído de PDF/Office); `TenantIsolationACLIT`, `NoReadAccessIT` e `AclSnapshotConsistencyIT` verdes; `AclNPlusOneIT` verde (sem N+1 no corte de ACL) |
| **C-14** | **novos** `it/capture/CapturePullIT` (pasta monitorada / SMB → lote), `CapturePushIT` (agente de scanner / endpoint de ingestão), `CaptureDedupIT` (mesmo hash não duplica; duplicata vai para o lote conforme política), `CaptureExceptionQueueIT` (item sem metadado obrigatório fica em fila, nunca em estado parcial), `CaptureMappingIT` (mapeamento para metadados do tipo) |
| **C-15** | **novos** `it/ocr/OcrPipelineIT` (imagem/PDF digitalizado → texto → índice e metadado de confiança), `OcrReprocessIT` (reprocessamento idempotente por `versionId`), `OcrLanguageIT`; `NullOcrOnPremiseIT` prova que a ausência do motor não derruba o pipeline (degrada com status explícito) |
| **C-16** | migration de rendition com status `PENDING` / `READY` / `FAILED`; **novos** `it/preview/RenditionByVersionIT` (chave = `versionId` imutável; nova versão ⇒ nova rendition), `RenditionCallbackSecurityIT` (assinatura + `key` + status + idempotência no callback público), `RenditionFallbackIT` (conversor indisponível ⇒ download autenticado); `DocumentAclRealReaderIT` verde no endpoint de leitura da rendition |
| **C-17** | **novos** `it/quota/QuotaEnforcementIT` (upload além de `storage_quota_bytes` ⇒ 4xx acionável), `QuotaPlanIT` (franquia por plano, upgrade/downgrade refletem no limite), `QuotaConsistencyIT` (upload concorrente não fura a franquia); `RootFolderQuotaRateLimitIT` verde |
| **C-18** | **novo** `it/storage/S3ContentStorageIT` (Testcontainers MinIO: put/get/delete, multipart, streaming de arquivo grande sem carregar em memória, presigned quando aplicável) + `DistributedStateIT` (estado compartilhado entre duas instâncias: revogação e rate limit valem nas duas; agendamento clusterizado não duplica job) |
| **C-19** | migration `role_permission` + papéis por tenant; **novos** `it/rbac/TenantRoleCrudIT` (tenant define papel), `RolePermissionMatrixIT` (código desconhecido ⇒ 403 fail-closed preservado), `RbacPrecedenceIT` (papel × ACL de nó — L1 AND L2 inalterados), `RbacMigrationIT` (os 4 papéis fixos viram dados iniciais sem regressão); `L1EnforcementIT`, `AclSecuritySweepIT` e `TenantScopedRouteSweepIT` verdes |
| **C-20** | **novos** `it/security/SecurityHeadersIT` (HSTS, CSP, `X-Content-Type-Options`, `Referrer-Policy`), `CorsPolicyIT` (origem não listada recusada), `RefreshTokenRotationIT` (rotação + detecção de reuso + revogação distribuída vale em todas as instâncias), `MfaTotpIT` (enroll, login com TOTP, códigos de recuperação, política por tenant), `RateLimitByIdentityIT` |
| **C-21** | **novos** `it/tenant/SchemaIsolationIT` (dado de um schema nunca visível por outro; `company_id` permanece como defesa em profundidade — teste prova o **duplo** corte), `SchemaProvisioningIT` (onboarding cria o schema e aplica todas as migrations), `SchemaAlignmentAllTenantsIT` (alinhamento coluna×migration em **todos** os schemas), `SchemaDriftGateIT`; **`TenantAdminRootGrantTransactionIT` verde é bloqueante** (a seleção de schema não pode trocar conexão/transação) |
| **C-22** | **novos** `it/license/LicenseIssuanceIT` (emissão, ativação, binding à instalação, expiração, período de graça, revogação), `LicenseOfflineIT` (instalação air-gapped valida a licença sem rede), `LicensePaymentControlIT` (estado de pagamento bloqueia/libera a instalação conforme a política), `LicenseTamperIT` (licença alterada é recusada) |
| **C-23** | **novos** `it/publicapi/PublicApiContractIT` (contrato `/public/v1` versionado, nenhum recurso `/internal/**` exposto), `PublicApiDeprecationIT` (política de versão), `PublicApiRateLimitIT`; `TenantScopedRouteSweepIT` estendido para incluir `/public/**` |
| **C-24** | **novos** `it/publicapi/MachineToMachineAuthIT` (client credentials, expiração, rotação de segredo), `PublicApiScopeIT` (escopo insuficiente ⇒ 403), `PublicApiTenantBindingIT` (credencial de máquina é amarrada a um tenant) |
| **C-25** | **novos** `it/webhook/WebhookDeliveryIT` (entrega assinada a partir do outbox, retry com backoff, DLQ após esgotar tentativas), `WebhookSignatureIT` (assinatura verificável pelo consumidor), `WebhookIdempotencyIT` (reentrega não duplica efeito no consumidor de teste), `WebhookOrderingIT` (ordem por agregado preservada) |

> ❓ Validação: cada requisito é verificável por um teste? (sim — 25/25 capacidades têm comando canônico `mvn clean install` **e** IT nomeado que prova a capacidade; nenhuma tem critério de prosa)

## 10. Histórias de usuário

- Dado um `COMPANY_MEMBER` ativo de um tenant, Quando ele cria uma pasta na raiz ou envia um documento, Então a operação conclui com sucesso (hoje o default `stage A` responde 403).
- Dado um tipo de documento com metadados obrigatórios, Quando o usuário envia o arquivo sem preencher um campo obrigatório, Então o sistema recusa com 406 e lista exatamente os campos faltantes.
- Dado um usuário sem READ sobre um documento, Quando ele busca um termo contido apenas nesse documento, Então o documento não aparece no resultado nem em contagem de faceta.
- Dado um documento em check-out por outro usuário, Quando o segundo usuário tenta enviar nova versão, Então o sistema recusa com 409 e informa o dono do lock.
- Dado um administrador de conformidade, Quando ele consulta a trilha de um documento, Então vê todas as leituras, edições e alterações de permissão, em ordem, sem possibilidade de edição.
- Dado um tenant on-premise instalado numa VM sem internet, Quando a licença válida está presente, Então a aplicação funciona dentro da franquia licenciada; Quando a licença expira, Então entra em período de graça e depois em somente-leitura, nunca perde dado.
- Dado um tenant SaaS que excedeu a franquia do plano, Quando ele tenta subir novo conteúdo, Então o upload é recusado com mensagem que indica o caminho de upgrade.
- Dado um integrador autorizado por escopo, Quando ele chama a API pública, Então obtém o recurso do seu tenant e nada além dele.

## 11. UX / experiência

O frontend é sistema real (37 componentes Vue em `frontend/src/modules/{acl,auth,company,documents,drive,folders,groups,types,users}`) e cada onda com superfície nova entrega UI no mesmo recorte — não existe entrega backend-only com a onda fechada.

Padrões de UX obrigatórios por onda (herdados de `.agents/rules/frontend-coding-standards.md` e do §5 H3/H4): estados de loading/empty/error em toda lista; `Skeleton` no carregamento; i18n total em `pt-BR`/`en-US` (proibido literal em template, placeholder, `aria-label` e tooltip); `lucide-vue-next` apenas; foco visível e `aria-label` nas duas resoluções (1280x800 e 375x800).

Telas novas por onda: **1** — formulário rico de metadados (tabs + preview) e seletor MAJOR/MINOR; **2** — banner de lock/check-out e painel de trilha; **3** — busca com facetas; **4** — console de captura (lotes, exceções), viewer de preview; **5** — painel de consumo e planos; **6** — editor de papéis por tenant e enrolamento de MFA; **7** — instalador on-premise e ativação de licença.

## 12. Dependências

### 12.1 Espinha de dependência técnica

| Tipo | Ordem | Base da verificação |
|---|---|---|
| **[D] dura** | metadados ricos (**C-03**) → taxonomia (**C-12**) → busca (**C-13**) | taxonomia e busca indexam metadado; sem tipo/validação definidos não há o que classificar nem faceta a recortar |
| **[D] dura** | versionamento (**C-06**) → preview/rendition (**C-16**) | a chave de rendition é `versionId`, que é imutável — já previsto no ADR-010 de `.doc/roadmap-mvp-beta.md` |
| **[D] dura** | audit (**C-10**) → retenção (**C-11**) | política de retenção precisa da trilha para decidir e provar purge/legal hold |
| **[R] recomendada** | metadados (**C-03**) + busca (**C-13**) → captura (**C-14**) | a captura depende de mapeamento para metadados, dedup por hash e fila de exceção |
| **[R] recomendada** | captura (**C-14**) → OCR (**C-15**) | OCR é etapa do pipeline de digitalização |
| **[R] recomendada** | independente e barata → pode ir cedo: pacote on-premise (**C-07**, onda 1) | single-tenant é o caso N=1 do mesmo caminho de código; o custo é imagem + compose |
| **[R] recomendada** | license server (**C-22**) desacoplado do produto, acoplado à decisão de billing | a licença precisa do modelo de plano (C-17) para ter semântica de franquia |
| **[R] recomendada** | RBAC (**C-19**) → schema-per-tenant (**C-21**) → API pública (**C-23**) | papéis dinâmicos mudam o L1; a superfície pública deve nascer já sobre o modelo final para não versionar duas vezes |

Não há ciclo: a ordem por onda em §6.1 respeita todas as arestas acima. Duas arestas **[R]** são questionáveis com justificativa registrada no PRD do domínio — a mudança de onda exige recalcular `Σ/cap` de §6.1.

### 12.2 Decomposição proposta em PRDs por domínio (19 PRDs, teto de 5 ADRs por PRD respeitado)

| # | prd-id | Onda | Escopo (capacidades) | ADRs prováveis | Dir. proibida |
|---|---|---|---|---|---|
| 1 | `prd-habilitacao-acl-l1` | 0 | C-01, C-02 | 1 — ativação do stage B com rollout e rollback | sem ADR de feature |
| 2 | `prd-metadados-ricos` | 1 | C-03, C-04, C-05 | 3 — (a) modelos de campo e validação; (b) versionamento de schema + herança; (c) estratégia de índice GIN | — |
| 3 | `prd-ciclo-de-vida-documento` | 1 e 2 | C-06 (fatia 1), C-09 (fatia 2) | 2 — (a) MAJOR/MINOR e regra de bump; (b) lock/check-out (reusa o desenho do ADR-009 anterior) | — |
| 4 | `prd-embalagem-on-premise` | 1 | C-07 | 1 — estratégia de distribuição single-tenant (N=1 do mesmo código) | toca a fronteira transacional ⇒ §8.1 |
| 5 | `prd-plataforma-assincrona-outbox` | 2 | C-08 | 2 — (a) outbox transacional + relay; (b) topologia de filas, idempotência e DLQ | toca a fronteira ⇒ §8.1, R1 |
| 6 | `prd-auditoria-append-only` | 2 | C-10 | 2 — (a) modelo de `audit_event` e garantia de imutabilidade; (b) cobertura de ações e auditoria de download | toca a fronteira ⇒ §8.1 |
| 7 | `prd-retencao-lgpd` | 2 | C-11 | 2 — (a) política de retenção, legal hold e purge; (b) LGPD: anonimização vs trilha, base legal, direito ao esquecimento | **[D]** de #6 |
| 8 | `prd-taxonomia` | 3 | C-12 | 2 — (a) modelo (hierárquica × facetada × tag livre); (b) obrigatoriedade de atribuição por tipo | **[D]** de #2 |
| 9 | `prd-busca-full-text` | 3 | C-13 | 3 — (a) índice/extracção/ranking; (b) **segurança da busca: corte por ACL sem N+1**; (c) facetas e paginação | **[D]** de #8; **R3 bloqueia o início** |
| 10 | `prd-captura-digitalizacao` | 4 | C-14 | 2 — (a) modelo de lote/sessão, dedup e política de duplicata; (b) protocolos de pull e push + fila de exceção | **[R]** de #2/#9 |
| 11 | `prd-ocr` | 4 | C-15 | 2 — (a) motor self-hosted e pipeline; (b) fluxo assíncrono sobre o outbox | **[R]** de #10; R4 (escolha externa) |
| 12 | `prd-preview-rendition` | 4 | C-16 | 2 — (a) storage de rendition com chave `versionId` + ciclo PENDING/READY/FAILED; (b) conversor, callback público seguro e fallback | **[D]** de #3; R4 |
| 13 | `prd-quota-planos` | 5 | C-17 | 2 — (a) modelo de planos e franquia; (b) enforcement: onde checar, reserva/estorno sob concorrência | capa P0 própria |
| 14 | `prd-storage-s3-estado-distribuido` | 5 | C-18 | 2 — (a) impl S3 sobre o port `ContentStorage` + contratos de streaming; (b) estado distribuído, revogação e agendamento clusterizado | **[R]** de #4 |
| 15 | `prd-rbac-customizado` | 6 | C-19 | 3 — (a) modelo de RBAC por tenant (`role_permission`, escopos); (b) migração do `PermissionCatalog` hardcoded preservando o fail-closed; (c) precedência papel × ACL de nó | **[R]** de #16; R1 |
| 16 | `prd-seguranca-p0-restante` | 6 | C-20 | 2 — (a) refresh rotativo + revogação distribuída; (b) MFA TOTP: enrolamento, recuperação, política por tenant | capaz independente; caminho em `**/security/**` e `**/auth/**` ⇒ `escalateOnRisk` exige E2E do fluxo |
| 17 | `prd-schema-per-tenant` | 7 | C-21 | 3 — (a) seleção de schema e ciclo de vida; (b) **preservação da invariante `Propagation.MANDATORY` sob troca de schema**; (c) migração e alinhamento de todos os schemas | **[R]** de #15; R1 e R5; decisão D1=b |
| 18 | `prd-license-server` | 7 | C-22 | 2 — (a) modelo de licença e assinatura criptográfica; (b) modo offline/air-gapped e enforcement | **[R]** de #4 e #13 |
| 19 | `prd-api-publica-m2m-webhooks` | 8 *(cond.)* | C-23, C-24, C-25 | 3 — (a) contrato público e versionamento; (b) auth M2M e autorização por escopo; (c) webhooks: outbox → assinatura → retry → DLQ | **[R]** de #15 e #17; condicionado ao gatilho comercial |

**Ordem de nascimento dentro de cada onda**: `PRD.md` aprovado (§16 preenchido) → `RESEARCH.md` (≥2 alternativas com fonte `http`) → `ADR-INDEX.md` → `ADR.md` → branch `adr/{prd-id}/{nn}-{slug}` → SDD scoped. Nenhum `ADRs/**` nasce antes do §16 do PRD daquele domínio. Total previsto: **41 ADRs**, nenhum PRD acima de 3.

## 13. Segurança

### 13.1 Capas P0 (itens próprios — nunca diluídas em épico de feature)

| Capa | Achado auditado | Capacidade | Estado hoje |
|---|---|---|---|
| **P0-A** | `atlas.acl.l1.stage=A` deixa `COMPANY_MEMBER` sem `FOLDER_WRITE`/`FOLDER_MOVE`/`DOCUMENT_WRITE` — membro não cria pasta nem sobe documento | **C-01** | 🔴 bloqueia o produto |
| **P0-B** | trilha de auditoria global ausente (existe só `acl_audit_operation`) | **C-10** | 🔴 bloqueia venda a compliance |
| **P0-C** | `storage_quota_bytes` sem nenhuma checagem no upload | **C-17** | 🔴 bloqueia cobrança por franquia |
| **P0-D** | `DomainEventPublisher` → `ApplicationEvent` in-process; nada sai da JVM, sem outbox | **C-08** | 🔴 bloqueia captura assíncrona, OCR e webhooks |
| **P0-E** | security headers, CORS, refresh token e MFA ausentes | **C-20** | 🟠 bloqueia venda SaaS empresarial |

### 13.2 Capas de dívida auditada

| Follow-up | Achado | Capacidade que fecha | Onda |
|---|---|---|---|
| **FU-ROADMAP-01** | stage A travando o membro (P0 de produto) | C-01 | 0 |
| **FU-ROADMAP-02** | taxonomia inexistente (P1) | C-12 (+ C-03/C-04) | 3 |
| **FU-ROADMAP-03** | RBAC com 4 papéis fixos e matriz hardcoded em Java (P2) | C-19 | 6 |
| **FU-ROADMAP-04** | prosa de `prd-adr-pipeline.md` promete `PRD-01`/`ADR-01`/`ADR-02` via `scripts/static-checks.mjs` no `suiteFull`; o runner não existe e o `suiteFull` é `mvn clean install` (governança) | C-02 | 0 |
| **FU-ROADMAP-05** | `AGENTS.md` afirma "sem integration-test e sem frontend"; o real é 104 `*IT` e 37 componentes (governança) | C-02 | 0 |
| **FU-ROADMAP-06** | `.doc/especificacao-requisitos-ecm.md` declara ACL inexistente e `@HasPermission` decorativo; ambos implementados e testados (governança) | C-02 | 0 |

### 13.3 Regras de segurança que atravessam todo o programa

- `@HasPermission` em toda rota nova; `L1EnforcementIT`/`AclSecuritySweepIT`/`TenantScopedRouteSweepIT` falham fechado para rota sem `@HasPermission` fora da allowlist.
- Toda superfície nova declara seu tenant: `/public/**` entra no `TenantScopedRouteSweepIT` (C-23); o callback de rendition é `permitAll` **com** assinatura + `key` + status + idempotência (C-16).
- Toda tabela corporativa nova carrega `company_id` **mesmo depois** do schema-per-tenant — defesa em profundidade (C-21).
- Segredo nunca em código, log ou URL; `server.error.include-stacktrace=never` em produção.

## 14. Perguntas abertas

| # | Pergunta | Impacto se não respondida | Bloqueia |
|---|---|---|---|
| **P-01** | `PRD-01`/`ADR-01`/`ADR-02`: criar `scripts/static-checks.mjs` (e ligá-lo ao `suiteFull`, coordenando o selo de comando se o `gate.js` o verificar) **ou** corrigir a prosa da regra? | sem isso a aceitação "aprovado por `PRD-01`" não é verificável por comando | C-02 |
| **P-02** | Motor de OCR self-hosted: Tesseract/OCRmyPDF, ou outro? Aceita-se degradação quando o motor estiver ausente no on-premise? | rebaixa C-15 a confiança BAIXA; trava o início da onda 4 | C-15 |
| **P-03** | Quem opera o container OnlyOffice e ele entra no repositório? Se não entrar, o fallback é "só download"? | trava C-16; decisão já aberta desde `.doc/roadmap-mvp-beta.md` | C-16 |
| **P-04** | License server: assinatura assimétrica própria, modo air-gapped obrigatório, e qual a política de graça? | trava C-22 | C-22 |
| **P-05** | Billing SaaS: gateway de pagamento externo ou ativação manual de plano nesta janela? | define se C-17 tem integração ou só administração | C-17 |
| **P-06** | Existe exigência contratual futura para CMIS? Se sim, ela entra como PRD próprio com data declarada; se não, permanece fora (§7) | pode alterar o escopo do programa | — |
| **P-07** | Multi-região, DR geográfico e criptografia de campo por tenant entram no Beta ou no pós-Beta? | não bloqueia; declarado fora em §7 | — |
| **P-08** | `harness.config.json` precisa de `commands.frontendTest`/`frontendBuild` para o gate de UI deixar de ser prosa? | 🟡 documentado em R6 | — |
| **P-09** | Semântica de franquia: bytes de storage, contagem de documentos, ou ambos? Com quantas aulas de tolerância (soft limit)? | muda o enforcement de C-17 | C-17 |
| **P-10** | Gatilho comercial da onda 8: qual evidência escrita conta como "demanda declarada"? | decide se o Beta termina em 2027-07-02 ou 2027-07-31 | C-23/C-24/C-25 |

## 15. PICCO (prompt da demanda)

As seções 1–14 acima são a resposta. O prompt desta demanda, normalizado:

```
<role>product-manager (product strategy specialist)</role>
<task>Produzir o roadmap de produto do Atlas ECM cobrindo todos os épicos até o Beta completo,
com cada capacidade decomposta em tarefa datada e sequenciada por dependência real do código,
e cada onda terminando em estado vendável e demonstrável por harness.</task>
<context>atlas-ecm: Java 21 + Spring Boot 4.1.1 + Vue 3, monólito modular Maven multi-módulo.
Estado verificado em 2026-10-16: ACL por nó, isolamento multi-tenant e enforcement L1 sólidos
(104 ITs); stage A do L1 desligado; taxonomia, captura, OCR, lock, preview, busca full-text,
audit global, RBAC customizado, API pública, outbox, quota aplicada, S3, headers/CORS/refresh/MFA
ausentes. Calibração: 33 commits / ~6 semanas, 1 humano + agentes.</context>
<constraints>sequenciar por dependência verificada (metadados antes de taxonomia e busca;
taxonomia antes de busca; audit antes de retenção; versionamento antes de preview); stage B do L1
e quota em capa própria; critério de pronto executável por comando de harness.config.json ou IT
nomeado; todo prazo marcado como estimativa com fator de confiança; schema-per-tenant é seleção
de schema com company_id preservado; declarar o risco da invariante Propagation.MANDATORY
nomeando TenantAdminRootGrantTransactionIT; capas P0 e de dívida auditada como itens próprios;
sem CMIS, mobile ou IA como épico sem exigência comercial declarada</constraints>
<acceptance>16 seções do PRD com §16 aguardando o portão humano; toda capacidade com dependência,
esforço, prazo com fator e critério de pronto verificável; ondas com fronteira vendável e escopo
congelado; nenhum épico fora do escopo declarado</acceptance>
<open_questions></open_questions>
```

## 16. Aprovação [obrigatória]

- **Veredito**:
- **Data**:
- **Portão**:

**Estado deliberado**: veredito e data ficam **vazios** até o portão P0→P1 (aprovação humana do roadmap). Este documento não escreve em `.spec/prd/**`, portanto `PRD-01` não é executável sobre ele hoje — o contrato estrutural (headings `## <N>. <título>` em linha única, marcador `> ❓ Validação:` nas seções obrigatórias, rótulo `Veredito:` no §16) é honrado para que a materialização em `.spec/prd/atlas-ecm-beta/PRD.md`, na capacidade C-02, passe `PRD-01` sem reescrita.

Tensão declarada (não mascarada): a aceitação "aprovado por `PRD-01`" e a aceitação "§16 vazio aguardando o portão" são mutuamente exclusivas por construção — `PRD-01` exige veredito e data não vazios em §16. A resolução honesta é: **verde estrutural agora, verde de `PRD-01` somente depois da aprovação humana e da materialização** (e da decisão P-01/FU-ROADMAP-04, porque o runner `scripts/static-checks.mjs` não existe neste repositório).

> ❓ Validação: o owner aprovou (veredito + data) antes de qualquer ADR? (não — aguardando o portão P0→P1; nenhum `ADRs/**` nasce antes disto)
