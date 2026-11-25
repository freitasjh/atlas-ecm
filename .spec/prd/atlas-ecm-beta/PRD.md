# PRD — Atlas ECM: roadmap de produto até o Beta completo

> **prd-id**: `atlas-ecm-beta` (casa com `.spec/prd/atlas-ecm-beta/`)
> **Natureza**: PRD de **programa** (não é PRD de domínio). Esta é a materialização do roadmap aprovado, não um novo documento de requisitos.
> **Origem**: materializado de `.doc/roadmap-produto.md` (602 linhas, documento datado de **2026-10-16**), aprovado pelo owner no portão **P0→P1** em **2026-10-16**. O arquivo de origem **não** é alterado por esta materialização.
> **Data da materialização**: **2026-10-26**
> **Dono da aprovação**: owner do produto (humano) — portão P0→P1 do **roadmap de programa** (ver §16)
> **Status**: `approved` — veredito do roadmap transportado em §16; **não** aprova nenhum PRD de domínio
> **Contrato estrutural**: 16 seções; §1, §2, §5, §6, §7, §9 e §16 obrigatórias; headings `## <N>. <título>` em linha única e marcador `> ❓ Validação:` preservados do original sem reescrita.
> **Transporte fiel**: o corpo abaixo (do sumário de conformidade ao §16) é o conteúdo do roadmap **transportado sem reescrita**. Nenhum requisito, capacidade, onda, data, estimativa, métrica, confiança ou decisão foi criado, corrigido ou removido nesta materialização; ambiguidades do original permanecem em §14. Esta afirmação vale para o transporte original de 2026-10-26; datas, somatórios e marcos foram rebaselineados em 2026-11-18 — ver errata no topo e o artefato de rebaseline.
> **Divergências medidas em 2026-10-26 — registradas e NÃO corrigidas no corpo** (o corpo permanece datado de 2026-10-16): a contagem de ITs do roadmap (**104**) difere da medição desta data — `find backend -name '*IT.java' -path '*/src/test/*' | wc -l` ⇒ **106** arquivos (105 em `backend/bootstrap/src/test`, dos quais 1 é a base abstrata `AbstractIT`; 1 em `backend/metadata/web/internal`). A contagem de componentes de UI (**37**) confere (`find frontend/src/modules -name '*.vue' | wc -l` ⇒ 37). Nada além desta nota foi tocado. **Medição histórica, superada pelo rebaseline 2026-11-18: 111 ITs (110 bootstrap + 1 metadata/web/internal).**

> **Errata de calendário (2026-11-18):** datas, somatórios e marcos rebaselineados por `.spec/prd/atlas-ecm-beta/REBASELINE-2026-11-18.md`; escopo, dependências, esforços, confiança e critérios de pronto §9.2 permanecem intactos. Em caso de conflito, o artefato de rebaseline prevalece.

---

## Sumário de conformidade com a aceitação

| # | Critério de aceite | Onde está neste arquivo | Estado |
|---|---|---|---|
| 1 | PRD com as 16 seções (§1, §2, §5, §6, §7, §9, §16) aprovado por `PRD-01` | §1…§16 abaixo; contrato estrutural honrado (`## <N>. <título>` em linha única, marcador `> ❓ Validação:` nas obrigatórias) | 🟠 estrutura honrada + portão humano do roadmap cumprido (2026-10-16); verde de `PRD-01` **condicionado** à materialização em `.spec/prd/**` — ver §14, FU-ROADMAP-04 |
| 2 | Toda capacidade com dependência + critério de pronto verificável + esforço + prazo com fator de confiança | §9.1 (dependência, esforço, prazo, confiança) + §9.2 (critério de pronto) | ✅ 25/25 capacidades |
| 3 | Ondas com fronteira vendável explícita e escopo congelado | §6.1 | ✅ 9/9 ondas |
| 4 | §16 preenchido no portão P0→P1 (aprovação humana do roadmap) | §16 | ✅ `Veredito: aprovado` · `Data: 2026-10-16` · `Portão: P0→P1` |

---

## 1. Problema [obrigatória]

Um ECM sem membro capaz de escrever, sem trilha de auditoria, sem busca por conteúdo e sem controle comercial de licença **não é vendável**: o comprador de ECM compra prova de conformidade e de localização do documento, não um repositório de arquivos.

Hoje o Atlas ECM tem fundação sólida e produto quase inerte: a ACL por nó, o isolamento multi-tenant e o enforcement L1 existem e são provados por **111 ITs (110 bootstrap + 1 metadata/web/internal), re-baseline 2026-11-18**, mas o **default de produção (`atlas.acl.l1.stage=A`) deixa um `COMPANY_MEMBER` sem `FOLDER_WRITE`/`FOLDER_MOVE`/`DOCUMENT_WRITE`** — o membro comum não cria pasta nem sobe documento. A busca só filtra nome/status/tipo. Não existe taxa de auditoria global, taxonomia, OCR, preview, quota aplicada ou licenciamento.

> ❓ Validação: a dor existe hoje e dói o bastante para justificar a mudança? (sim — a alavanca desligada é reproduzível: `application.properties:26` + `L1EnforcementIT:240`)

## 2. Objetivo [obrigatória]

Ao fim do programa, o Atlas ECM é **demonstrável e vendável em dois modos** — SaaS multi-tenant e on-premise single-tenant — com: um membro comum operando conteúdo ponta-a-ponta; todo documento localizável por conteúdo, metadado e classificação; todo acesso e edição rastreável em trilha imutável; e consumo controlado por franquia (SaaS) ou licença (on-premise).

Objetivo mensurável: **9 ondas fechadas, cada uma com harness E2E verde** (8 comprometidas; a 9ª é condicional a gatilho comercial declarado), com o **marco de programa decidido em §14 P-12 — rota A (deslocar o marco), escopo intacto**. A cadência é de **5 dias úteis por semana**, com taxa única de **`1u = 1 dia útil`** (§3.2). Sob essa cadência, conforme o rebaseline 2026-11-18 (`.spec/prd/atlas-ecm-beta/REBASELINE-2026-11-18.md`), o plano serial fecha as **8 ondas comprometidas em `2027-08-04`** e as **9 ondas (com a 8 condicional) em `2027-09-03`** — o marco histórico **`2027-07-02` não cabe** (§6.1.3). O marco **vigente** preserva a reserva bruta de **24u (4,8 semanas úteis)** sobre o término do plano: **`2027-09-07`** no cenário de 8 ondas e **`2027-10-07`** no de 9 (§6.1.3). Total rebaselineado: **224u / 225 dias úteis**.

> ❓ Validação: o objetivo é mensurável e não é uma solução? (sim — conta ondas fechadas com evidência, não descreve implementação)

## 3. Contexto e evidências

### 3.1 Estado verificado no código (2026-10-16)

| Camada | Estado | Evidência |
|---|---|---|
| **Sólido** | Multi-tenancy row-level: 26 tabelas com `company_id` (50 arquivos SQL); resolução per-request por `CompanyContextFilter` + `CompanyContextTenantResolver` + `TenantContextInterceptor` (claim JWT) | varredura de `backend/**` |
| **Sólido** | ACL por nó completa: `node_grant` + `acl_resolution_snapshot` + `acl_grant_revision` + `acl_audit_operation` + `node_grant_seed_manifest`; dado derivado convergido em migration real | `V20260927001__converge_tenant_roots.sql` |
| **Sólido** | Enforcement L1 real: `PermissionCatalog` (**27** códigos — *errata 2026-10-28: o texto dizia 28; `grep -c "catalog.put(" = 27`. O 28 vinha de contar `@HasPermission`, que inclui o fixture `SOME_UNKNOWN_CODE` de `PermissionInterceptorTest:47`; mesma família do erro já corrigido no `prd-habilitacao-acl-l1` em 2026-10-16*) + `PermissionEvaluator` + `PermissionInterceptor`; sweep de rotas `@HasPermission`; código desconhecido → 403 fail-closed | `L1EnforcementIT`, `AclSecuritySweepIT`, `TenantScopedRouteSweepIT` |
| **Sólido** | Escala de teste: 118 classes `*Test` e 34 migrations (medição de 2026-10-16); **111 ITs (110 bootstrap + 1 metadata/web/internal), re-baseline 2026-11-18**; 12 contexts, frontend com 37 componentes | `find backend -name '*IT.java'`; proveniência: `.spec/prd/atlas-ecm-beta/REBASELINE-2026-11-18.md` |
| **Alavanca desligada** | `stage A` do L1 → membro só tem READ | `bootstrap/.../application.properties:26`; documentado como transitório em `L1EnforcementIT:240` |
| **Ausente** | taxonomia, captura/digitalização, OCR, check-in/check-out (`document_lock` = 0 hits), preview/rendition (0 hits), busca full-text (0 hits), audit global (só `acl_audit_*`), RBAC customizado (sem `role_permission`), API pública/M2M (superfície 100% `/internal/*`), webhooks/outbox (0 hits), Dockerfile/compose da aplicação, enforcement de quota (`storage_quota_bytes` só como coluna), security headers/CORS, refresh token (0 hits), MFA (0 hits), `S3ContentStorage` (port existe, impl não) | varredura dirigida por literal |
| **Raso** | `document_type` + `metadata_definition` com `field_type ∈ {TEXT,NUMBER,DATE,ENUM}` e `options TEXT`; `metadata_json` JSONB por versão | `metadata/.../V20260910002__create_metadata.sql` |
| **Raso** | `version_number` denso + restore de versão; sem MAJOR/MINOR (`version_kind` = 0 hits) | `document/api` |

### 3.2 Base de estimativa (explícita — nenhum prazo neste documento existe sem ela)

- **Taxa única de esforço (fixada nesta rodada — 5ª rodada, 2026-10-16)**: **`1u = 1 dia útil de trabalho`** ⇒ **1 semana útil ≈ 5u**. A cadência de referência é de **5 dias úteis por semana**: sábado, domingo e os feriados nomeados abaixo **não** são dias de avanço. Decisão do usuário de 2026-10-16 ("pode arrumar com os 5 dias de trabalho"), registrada como **P-11 decidida** em §14.
- **Defeito de modelo reconciliado nesta rodada**: o documento carregava **duas** definições incompatíveis de `1u` — (a) a desta §3.2, que dizia `1 semana ≈ 7u` e implicava `1u = 1 dia de calendário`; e (b) a legenda de esforço de **§9.1** (`S = 1,5u (~1–2 dias)`, `M = 4u (~1 semana)`, `L = 9u (~1,5–2 semanas)`, `XL = 16u (~3–4 semanas)`), que implica **~5u por semana útil** e `1u = 1 dia útil`. **A legenda governa**, por duas razões: é o único lugar do documento onde a unidade está ancorada em tempo real observável (`M = 4u ≈ 1 semana`), e é a única concordante com a cadência de 5 dias úteis decidida pelo usuário. A leitura de 7 unidades por **semana de calendário** está **descartada** e não é usada em nenhum cálculo deste documento. As duas definições conviviam e produziam prazos ~7 semanas mais cedo do que a legenda — era o defeito; agora há uma só.
- **Calibração observada (contexto histórico — não é taxa de conversão)**: `git log` = **33 commits entre 2026-09-03 e 2026-10-14**, **1 humano + agentes**, entregando 6 bounded contexts ponta-a-ponta (company, identity, organization, metadata, document, access-control), registration e security, 34 migrations, 222 classes de teste e 37 componentes de UI. Esse intervalo cobre ~6 semanas de **calendário**, isto é **~30 dias úteis**: 6 semanas de calendário não são 7 dias de trabalho por semana. A observação é compatível com a taxa fixada e **não** é usada como rateio.
- **Modelo derivado**: `S = 1,5u`, `M = 4u`, `L = 9u`, `XL = 16u`, sob a taxa única **`1u = 1 dia útil`**. O número já embute (a) a aceleração por agentes e (b) a reserva de **25–30%** para portões HITL, code review e harness E2E (§5 H3, 30–60 min por sub-fase).
- **Regra de conversão (única — usada em §6.1, §6.1.2, §6.1.3, §9.1 e §12.3)**: cada capacidade ocupa **`⌈unidades⌉` dias úteis** (`S` = 2, `M` = 4, `L` = 9, `XL` = 16); **semanas úteis = Σ ÷ 5**. Dias úteis = segunda a sexta, excluídos os feriados nomeados abaixo. `Σ` total rebaselineado = **224u** ⇒ **225 dias úteis** ⇒ **45,0 semanas úteis** (rebaseline 2026-11-18; antes 222,5u/223/44,6). Folga por onda e folga de programa declaradas em §6.1 e §6.1.3.
- **Feriados nomeados (dias úteis não-avançáveis, com data)**: **2026-12-25** (Natal, sexta-feira) · **2027-01-01** (Ano Novo, sexta-feira) · **2027-02-08** (Carnaval, segunda-feira) · **2027-02-09** (Carnaval, terça-feira) · **2027-03-26** (Sexta-feira Santa). São **5 dias úteis** pulados pela escala de §6.1: nenhuma capacidade tem dia de trabalho neles, e eles **não** são "desconto de folga" — são dias que simplesmente não existem para o avanço.
- **Fator de confiança por capacidade** (§9.1):
  - **ALTA** — o mecanismo já existe no código e há IT de referência para estender.
  - **MÉDIA** — subsistema novo com desenho claro, sem precedente no repositório.
  - **BAIXA** — depende de escolha externa (motor de OCR, container OnlyOffice, criptografia/air-gap do license server) ou de decisão comercial ainda não tomada.
- **Calendário**: os cinco feriados nomeados acima são **pulados** pela escala serial (§6.1) — o dia seguinte a um feriado é o próximo dia útil. Não há "desconto de folga" por feriado: eles não são dia de avanço e, por isso, **não** consomem nem liberam capacidade.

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

**Escala serial estrita, em dias úteis** (5ª rodada): `Σ` = soma das unidades de esforço da onda; `cap` = janela da onda na escala serial, contada em **dias úteis** (`1u = 1 dia útil` — taxa única de §3.2, cadência de 5 dias úteis por semana); `folga = cap − Σ`. Cada capacidade ocupa `⌈unidades⌉` **dias úteis** (`S` = 2d, `M` = 4d, `L` = 9d, `XL` = 16d) e é **encadeada** à anterior: o início de uma capacidade é o **próximo dia útil** ao fim da anterior — sábado, domingo e os feriados nomeados (2026-12-25, 2027-01-01, 2027-02-08, 2027-02-09, 2027-03-26) são pulados. Uma capacidade por vez (1 humano + agentes). Tabela exaustiva de pares em **§6.1.2**; encadeamento, folga, buffer e as duas rotas de marco em **§6.1.3**; registro da rodada em **§6.1.4**.

| Onda | Janela serial (dia-exata, dias úteis) | Capacidades (ordem serial) | Σ / cap | Folga | Fronteira vendável (o que fica demonstrável por harness) | Escopo congelado ao fim da onda |
|---|---|---|---|---|---|---|
| **0 — Habilitação P0** | 2026-10-19 → 2026-10-28 | C-01, C-02 | 8u / 8u | 0u (0,0%) | Um membro comum **cria pasta e sobe documento**; isolamento por tenant e ACL por nó provados por IT; documentação de governança re-baselinada no estado real do código | Stage B do L1 ativo por default com rollback provado; dívida FU-04/05/06 zerada |
| **1 — Conteúdo rico, versionado e instalável** | 2026-10-29 → 2026-12-02 | C-03, C-04, C-05a, C-05b, C-06, C-07 | 24u / 25u | +1u (4,0%) | Tipos de documento com **formulário rico validado no servidor** e revisões **MAJOR/MINOR**; o produto **instala numa VM sem internet** | Modelo de metadados congelado (tipo, validação, versionamento de schema, herança) |
| **2 — Ciclo de vida controlado, auditável e conforme** | 2026-12-03 → 2027-01-25 | C-08, C-09, C-10, C-11 | 36u / 36u | 0u (0,0%) | **Ninguém edita sem check-out**; toda ação fica em **trilha imutável**; retenção e legal hold aplicáveis por tipo | Contrato de eventos (outbox) congelado; modelo de `audit_event` congelado; política de retenção congelada |
| **3 — Encontrar** | 2027-01-26 → 2027-03-03 | C-12, C-13 | 25u / 25u | 0u (0,0%) | **Achar qualquer documento por conteúdo, metadado e classificação** — com corte por ACL no índice | Vocabulário de taxonomia e schema de índice congelados; contrato de busca congelado |
| **4 — Digitalizar e visualizar (integração 1)** | 2027-03-04 → 2027-04-21 | C-14, C-15, C-16 | 34u / 34u | 0u (0,0%) | **Digitalizar papel em lote, indexar por OCR e visualizar no browser sem baixar** | Contrato de ingestão (push/pull) congelado; pipeline de OCR congelado; chave de rendition congelada (`versionId`) |
| **5 — Escala de armazenamento e planos SaaS** | 2027-04-22 → 2027-05-17 | C-17, C-18 | 18u / 18u | 0u (0,0%) | **SaaS com franquia aplicada** e conteúdo em **S3**, com estado compartilhado entre instâncias | Modelo de planos/franquia e contrato de storage congelados |
| **6 — Identidade e segurança comercial** | 2027-05-18 → 2027-06-21 | C-20 → C-19 (**dependência primeiro**) | 25u / 25u | 0u (0,0%) | **Papéis definidos pelo próprio tenant** + MFA + headers/CORS/refresh rotativo | Modelo de RBAC por tenant congelado; política de MFA congelada |
| **7 — Multi-tenant em escala e distribuição** | 2027-06-22 → 2027-08-04 | C-21, C-22 | 32u / 32u | 0u (0,0%) | **Schema-per-tenant no mesmo PostgreSQL** + **licença on-premise com controle de pagamento** | Modelo de seleção de schema e contrato de licença congelados |
| **8 — API pública e integração M2M** *(condicional)* | 2027-08-05 → 2027-09-03 | C-23, C-24, C-25 | 22u / 22u | 0u (0,0%) | **Superfície pública versionada** com auth máquina-a-máquina e **webhooks com entrega confiável** | Contrato público v1 congelado |

**Data de marco — decidida em §14 P-12 (rota A, 2026-10-16; calendário rebaselineado em 2026-11-18): `2027-07-02` não cabe e é substituído.** Sob a taxa fixada (`1u = 1 dia útil`) e a cadência de **5 dias úteis por semana**, o plano serial fecha a **onda 7 em `2027-08-04`** e a **onda 8 (condicional) em `2027-09-03`**. Contra o marco `2027-07-02` isso era **+33 dias (4,7 semanas)** para as 8 ondas comprometidas e **+63 dias (9,0 semanas)** para as 9. O marco **não** é preservado por folga: ele não cabia no calendário útil disponível — **180 dias úteis** até `2027-07-02` contra **225 dias úteis** de esforço, déficit de **44u ≈ 8,8 semanas úteis**. O usuário **decidiu deslocar o marco (rota A), com escopo intacto** (§14 P-12). O marco **vigente** preserva a reserva bruta de **24u (4,8 semanas úteis)** e é **`2027-09-07`** (8 ondas) ou **`2027-10-07`** (9 ondas) — derivação em `.spec/prd/atlas-ecm-beta/REBASELINE-2026-11-18.md`.

**Condição de disparo da onda 8**: existência de demanda comercial declarada por escrito (contrato, LOI ou pedido nomeado de cliente), **até 2027-08-05** (primeiro dia da janela serial da onda 8); gatilho posterior desloca a onda 8 sem tocar as 8 ondas comprometidas. Sem gatilho, a onda 8 não entra no calendário e o plano encerra na onda 7 (**`2027-08-04`**) — o produto não depende dela para ser vendável. O gatilho **também seleciona qual das duas variantes do marco vigora** (§14 P-12, rota A): **sem** a onda 8 o marco é **`2027-09-07`**; **com** a onda 8, **`2027-10-07`**. O marco histórico `2027-07-02` **não** é honrado em nenhum dos dois cenários — foi substituído pela decisão de rota A. Ver `.spec/prd/atlas-ecm-beta/REBASELINE-2026-11-18.md` e §14 **P-12**.

#### 6.1.1 Correção FU-ROADMAP-09 — janelas redesenhadas como escala serial estrita (3ª rodada, 2026-10-16) — *registro histórico; todas as datas desta subseção são históricas e foram superadas por `.spec/prd/atlas-ecm-beta/REBASELINE-2026-11-18.md`; a grade vigente é a de §6.1/§6.1.2/§6.1.3/§6.1.4*

**Defeito corrigido.** O documento calculava folga por onda (`Σ ≤ cap`) e **ignorava a serialização**: com 1 humano + agentes, duas capacidades não podem ocupar a mesma janela. Cinco pares de capacidades estavam, de fato, sobrepostos — quatro apontados na auditoria do orquestrador e **um novo** encontrado nesta varredura:

| # | Onda | Par sobreposto | Janelas (antes) | Sobreposição |
|---|---|---|---|---|
| 1 | 1 | **C-06 × C-07** | ambos `2026-11-23 → 2026-11-27` | 8u numa única semana |
| 2 | 4 | **C-15 × C-16** | ambos `2027-03-29 → 2027-04-09` | 18u em duas semanas |
| 3 | 5 | **C-17 × C-18** *(novo)* | `2027-04-12 → 2027-04-23` × `2027-04-19 → 2027-04-30` | 5 dias (04-19 → 04-23) |
| 4 | 7 | **C-21 × C-22** | `2027-06-07 → 2027-06-25` × `2027-06-14 → 2027-07-02` | ~2 semanas |
| 5 | 8 | **C-24 × C-25** | ambos iniciando `2027-07-19` | C-24 e C-25 concorrentes |

Agravantes também corrigidos: as ondas **6 e 7 tinham janelas sobrepostas** (`2027-05-03 → 2027-06-04` × `2027-05-31 → 2027-07-02`, 5 dias de contato entre fronteiras vendáveis) e a onda 1 tinha **contatos de fronteira de 1 dia** (`C-04`/`C-05` em 11-20 e `C-05`/`C-06` em 11-23 — tratados como não-sobreposição apenas porque o fim era inclusivo). Agora **não há nem contato**: o início de cada capacidade é estritamente o **próximo dia útil** ao fim da anterior (regra vigente em §6.1, com sábado, domingo e feriados pulados).

**Correção.** Redisposição como **escala serial estrita**: uma capacidade por vez (§6.1), encadeada dia a dia. Cada par é provado não-sobreposto em **§6.1.2** e o encadeamento entre ondas em **§6.1.3**. `Σ` total permanece **222,5u** — a redisposição move datas, não escopo nem esforço. Nenhuma capacidade mudou de onda; nenhum `S`/`M`/`L`/`XL` nem nenhuma confiança mudou. Valores desta rodada históricos; Σ vigente = 224u (rebaseline 2026-11-18).

**Reordenações `[R]` (justificativa em uma linha):**

- **onda 4 — `C-15` antes de `C-16`**: não há aresta entre eles (`C-15 → C-14` **[R]**, `C-16 → C-06` **[D]**); mantida a ordem de listagem e resolvido o empate pela serialização (`C-15` `2027-03-29 → 2027-04-08`; `C-16` `2027-04-09 → 2027-04-21` — datas vigentes de §6.1).
- **onda 5 — `C-17` antes de `C-18`**: `C-17 → C-08` **[R]** e `C-18 → C-07` **[R]** já satisfeitas; ordem de listagem mantida.
- **onda 6 — `C-20` antes de `C-19`**: aresta `C-19 → C-20` **[R]** — a dependência (P0 de segurança) roda primeiro, o dependente (RBAC) depois. É a correção D1, agora consequência natural da serialização, **sem** precisar de janela estendida (`C-20` `2027-05-18 → 2027-05-28`; `C-19` `2027-05-31 → 2027-06-21`).
- **onda 8 — `C-23` antes de `C-24`/`C-25`**: `C-24 → C-23` **[D]** e `C-25 → C-23` **[D]** obrigam a ordem; `C-24` precede `C-25` por listagem (empate livre) — `C-23` `2027-08-03 → 2027-08-13`, `C-24` `2027-08-18 → 2027-08-23`, `C-25` `2027-08-24 → 2027-09-03` (**datas históricas**, exceto a janela rebaselineada de C-25).

**Ajustes que a serialização torna desnecessários** (declarados, não silenciosos): a "janela estendida em 1 semana" da onda 6 (D1) e a "semana ociosa para a onda 7" (item 3 da nota anterior) **deixam de existir** — a onda 6 tem janela real `2027-05-14 → 2027-06-17` (25 dias úteis) e a onda 7 tem janela real `2027-06-18 → 2027-08-02` (32 dias úteis), **sem nenhum dia ocioso contado como capacidade**.

#### 6.1.2 Prova de não-sobreposição — registro histórico da 5ª rodada (superseded pelo REBASELINE-2026-11-18; prova vigente no artefato de rebaseline)

**Aviso:** as datas e os 27 pares abaixo são históricos, não vigentes; a prova vigente está em `.spec/prd/atlas-ecm-beta/REBASELINE-2026-11-18.md`.

Critério: para cada par `(A, B)`, `fim(A) ≤ início(B)` ⇒ **zero dias úteis em comum**. Datas em `MM-DD`; o ano segue a onda (ondas 0–1 começam em 2026; a onda 2 cruza 2026→2027; ondas 3–8 são 2027). **Todas** as datas abaixo são **dias úteis** (§3.2) — nenhuma cai em sábado, domingo ou nos feriados nomeados (2026-12-25, 2027-01-01, 2027-02-08, 2027-02-09, 2027-03-26).

**Onda 0 — 1 par**

| Par | Janela A | Janela B | Teste |
|---|---|---|---|
| C-01 × C-02 | 10-19 → 10-22 | 10-23 → 10-28 | 10-22 < 10-23 ✅ |

**Onda 1 — 10 pares** (`C-03` 10-29→11-10; `C-04` 11-11→11-16; `C-05a` 11-17→11-18; `C-05b` 11-19→11-21; `C-06` 11-22→11-26; `C-07` 11-27→12-02)

| Par | Teste |
|---|---|
| C-03 × C-04 | 11-10 < 11-11 ✅ |
| C-03 × C-05 | 11-10 < 11-17 ✅ |
| C-03 × C-06 | 11-10 < 11-19 ✅ |
| C-03 × C-07 | 11-10 < 11-25 ✅ |
| C-04 × C-05 | 11-16 < 11-17 ✅ |
| C-04 × C-06 | 11-16 < 11-19 ✅ |
| C-04 × C-07 | 11-16 < 11-25 ✅ |
| C-05 × C-06 | 11-18 < 11-19 ✅ |
| C-05 × C-07 | 11-18 < 11-25 ✅ |
| C-06 × C-07 | 11-24 < 11-25 ✅ |

**Onda 2 — 6 pares** (`C-08` 12-01→12-11; `C-09` 12-14→12-24; `C-10` 12-28→01-08; `C-11` 01-11→01-21)

| Par | Teste |
|---|---|
| C-08 × C-09 | 12-11 < 12-14 ✅ |
| C-08 × C-10 | 12-11 < 12-28 ✅ |
| C-08 × C-11 | 12-11 < 01-11 ✅ |
| C-09 × C-10 | 12-24 < 12-28 ✅ |
| C-09 × C-11 | 12-24 < 01-11 ✅ |
| C-10 × C-11 | 01-08 < 01-11 ✅ |

**Onda 3 — 1 par** (`C-12` 01-22→02-03; `C-13` 02-04→03-01)

| Par | Janela A | Janela B | Teste |
|---|---|---|---|
| C-12 × C-13 | 01-22 → 02-03 | 02-04 → 03-01 | 02-03 < 02-04 ✅ |

**Onda 4 — 3 pares** (`C-14` 03-02→03-23; `C-15` 03-24→04-06; `C-16` 04-07→04-19)

| Par | Teste |
|---|---|
| C-14 × C-15 | 03-23 < 03-24 ✅ |
| C-14 × C-16 | 03-23 < 04-07 ✅ |
| C-15 × C-16 | 04-06 < 04-07 ✅ |

**Onda 5 — 1 par** (`C-17` 04-20→04-30; `C-18` 05-03→05-13)

| Par | Janela A | Janela B | Teste |
|---|---|---|---|
| C-17 × C-18 | 04-20 → 04-30 | 05-03 → 05-13 | 04-30 < 05-03 ✅ |

**Onda 6 — 1 par** (`C-20` 05-14→05-26; `C-19` 05-27→06-17)

| Par | Janela A | Janela B | Teste |
|---|---|---|---|
| C-20 × C-19 | 05-14 → 05-26 | 05-27 → 06-17 | 05-26 < 05-27 ✅ |

**Onda 7 — 1 par** (`C-21` 06-18→07-09; `C-22` 07-12→08-02)

| Par | Janela A | Janela B | Teste |
|---|---|---|---|
| C-21 × C-22 | 06-18 → 07-09 | 07-12 → 08-02 | 07-09 < 07-12 ✅ |

**Onda 8 — 3 pares** (`C-23` 08-03→08-13; `C-24` 08-16→08-19; `C-25` 08-20→09-01)

| Par | Teste |
|---|---|
| C-23 × C-24 | 08-13 < 08-16 ✅ |
| C-23 × C-25 | 08-13 < 08-20 ✅ |
| C-24 × C-25 | 08-19 < 08-20 ✅ |

**Resultado:** **27/27 pares** não-sobrepostos (1+10+6+1+3+1+1+1+3), **zero** dias úteis em comum em qualquer onda, e **zero** dia de trabalho em sábado, domingo ou feriado. Os cinco pares defeituosos (ondas 1, 4, 5, 7 e 8) seguem resolvidos (registro histórico; a prova vigente está no artefato de rebaseline).

#### 6.1.3 Encadeamento entre ondas, folga recalculada, buffer de programa e as duas rotas de marco

**Encadeamento entre ondas** (fim da última capacidade da onda N ≤ início da primeira capacidade da onda N+1; o início é o **próximo dia útil** ao fim):

| Transição | Fim da onda N | Início da onda N+1 | Teste |
|---|---|---|---|
| 0 → 1 | 2026-10-28 | 2026-10-29 | 10-28 < 10-29 ✅ |
| 1 → 2 | 2026-12-02 | 2026-12-03 | ✅ |
| 2 → 3 | 2027-01-25 | 2027-01-26 | ✅ |
| 3 → 4 | 2027-03-03 | 2027-03-04 | ✅ |
| 4 → 5 | 2027-04-21 | 2027-04-22 | ✅ |
| 5 → 6 | 2027-05-17 | 2027-05-18 | ✅ |
| 6 → 7 | 2027-06-21 | 2027-06-22 | ✅ |
| 7 → 8 | 2027-08-04 | 2027-08-05 | ✅ |

Nenhuma janela de onda se sobrepõe (fronteiras vendáveis sequenciais) e nenhuma capacidade começa antes do fim da anterior.

**Folga recalculada** (`cap` = janela real da onda na escala serial, em **dias úteis**, sem dia ocioso; `folga = cap − Σ`):

| Onda | 0 | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 |
|---|---|---|---|---|---|---|---|---|---|
| `Σ` | 8u | 24u | 36u | 25u | 34u | 18u | 25u | 32u | 22u |
| `cap` (dias úteis) | 8u | 25u | 36u | 25u | 34u | 18u | 25u | 32u | 22u |
| **Folga** | **0,0%** | **+1u (4,0%)** | **0,0%** | **0,0%** | **0,0%** | **0,0%** | **0,0%** | **0,0%** | **0,0%** |

A leitura é a mesma da rodada anterior: em escala serial a janela de uma onda **é** o seu esforço, e a folga de onda tende a zero *por construção* — o fatamento C-05a/C-05b (2+2 dias úteis) dá +1u de folga na onda 1 no rebaseline 2026-11-18. A reserva de 25–30% para portões HITL, code review e harness E2E **já está embutida em §3.2**, dentro das unidades. A folga verdadeira é de **programa**:

| Folga de programa | Valor |
|---|---|
| Calendário até o marco histórico (`2026-10-19 → 2027-07-02`) — medição do déficit que motivou P-12 | 257 dias corridos = **180 dias úteis = 180u = 36,0 semanas úteis** |
| `Σ` de todas as capacidades (rebaseline 2026-11-18) | **224u = 225 dias úteis = 45,0 semanas úteis** |
| **Buffer bruto** | **−44u ≈ −8,8 semanas úteis** (déficit, não folga) |
| Feriados nomeados (5 dias úteis: 2026-12-25, 2027-01-01, 2027-02-08, 2027-02-09, 2027-03-26) | **0u de desconto adicional** — são dias não-avançáveis por construção, já ausentes dos **dois** lados da conta |
| **Buffer residual** | **−44u ≈ −8,8 semanas úteis** (igual ao bruto) |

**Término do plano e deslocamento contra o marco histórico `2027-07-02`** (sexta-feira) — grade vigente do rebaseline 2026-11-18:

| Medida | 8 ondas comprometidas (0–7) | 9 ondas (com a 8 condicional) |
|---|---|---|
| Término do plano serial | **2027-08-04** (quarta-feira) | **2027-09-03** (sexta-feira) |
| Deslocamento contra `2027-07-02` | **+33 dias ≈ +4,7 semanas** | **+63 dias ≈ +9,0 semanas** |
| Buffer | **−44u** (déficit contra o marco histórico) | **−44u** (déficit contra o marco histórico) |

**Correção de conta, declarada.** A conta antiga (223 unidades de trabalho, 228 dias de semana, 318 dias corridos) foi superada pelo rebaseline 2026-11-18: **225 dias de trabalho + 5 feriados = 230 dias de semana = 320 dias corridos inclusive**, de `2026-10-19` a `2027-09-03`, com as 8 ondas comprometidas terminando em `2027-08-04`. Derivação em `.spec/prd/atlas-ecm-beta/REBASELINE-2026-11-18.md`.

**As duas rotas foram publicadas com o efeito medido; a escolha foi do usuário (§14 P-12).** Em **2026-10-16** o usuário escolheu a **rota A — deslocar o marco, escopo intacto**, com a reserva preservada. Os efeitos das duas rotas ficam registrados abaixo; a **rota B permanece não escolhida** (memória apenas).

- **Rota A — deslocar o marco para o término do plano + reserva. ✅ ESCOLHIDA pelo usuário em 2026-10-16; datas rebaselineadas em 2026-11-18.** Efeito: o marco sai de `2027-07-02` para o término do plano **acrescido** da reserva bruta preservada de **24u (4,8 semanas úteis)** — sem reserva (marco colado ao término) os números seriam `2027-08-04` (+33 dias) e `2027-09-03` (+63 dias), com buffer **0u**; a decisão **preserva os 24u**. Com a reserva, o marco vigente é **`2027-09-07`** no cenário de 8 ondas comprometidas (onda 8 sem gatilho comercial) e **`2027-10-07`** no cenário de 9 ondas (onda 8 condicional) — derivação e conta abaixo. Escopo, esforço, confiança e ordem das ondas ficam **intactos**.
- **Rota B — cortar escopo (não escolhida; números históricos de 2026-10-16, superados pelo rebaseline 2026-11-18).** Efeito medido então: o déficit era de **42,5u ≈ 8,5 semanas úteis**; para o plano fechar em `2027-07-02` seria preciso remover **≥42,5u** de `Σ` (o corte de exatamente `42,5u` faria o plano terminar em `2027-07-02` com buffer `0u`). A onda 8 (condicional, 22u = 4,4 semanas úteis ≈ 31 dias corridos) cobria **52%** do déficit e, cortada sozinha, ainda deixava **20,5u ≈ 4,1 semanas úteis** de estouro (o plano terminaria em `2027-08-02`, +31 dias) — **insuficiente sozinha**. O restante teria de sair das 8 ondas comprometidas, e **qual** escopo comprometido sairia **não pertence a este documento**: as ondas 0, 2 e 5 contêm capas P0 (C-01, C-08, C-10, C-17) e as ondas 1–7 contêm as fronteiras vendáveis — nenhuma capacidade poderia sair sem redefinir a fronteira da onda e recalcular §6.1, §6.1.2 e §12.3.

**Derivação do marco vigente (P-12, rota A) — base, conta e as duas variantes.** Base declarada: **marco = término do plano serial + reserva bruta preservada de 24u (= 4,8 semanas úteis; `1u = 1 dia útil`, §3.2)**, contada em **dias úteis** e pulando sábado, domingo e os cinco feriados nomeados (nenhum feriado cai depois de `2027-03-26`, logo nenhum incide sobre a reserva). Publicadas **as duas** variantes:

| Base (término do plano serial) | + reserva bruta | **Marco vigente** |
|---|---|---|
| 8 ondas comprometidas (0–7) — término **`2027-08-04`** (quarta-feira) | +24 dias úteis | **`2027-09-07`** (terça-feira) |
| 9 ondas, com a 8 condicional — término **`2027-09-03`** (sexta-feira) | +24 dias úteis | **`2027-10-07`** (quinta-feira) |

**Conta verificada** (por encadeamento de dias úteis, rebaseline 2026-11-18): `2027-08-04` + 24 dias úteis = `2027-09-07`; `2027-09-03` + 24 dias úteis = `2027-10-07`. Ambas as variantes derivam da mesma reserva bruta de 24u, sem arredondamento; a derivação completa está em `.spec/prd/atlas-ecm-beta/REBASELINE-2026-11-18.md`.

#### 6.1.4 Registro da 5ª rodada (2026-10-16) — taxa única e janelas em dias úteis

**Defeito corrigido (modelo).** Duas definições de `1u` conviviam no mesmo documento: a de §3.2 (`1 semana ≈ 7u`, implicando `1u = 1 dia de calendário` com avanço em **dias corridos**) e a legenda de §9.1 (implicando **~5u por semana útil** e `1u = 1 dia útil`). A escala serial da rodada anterior usou a primeira e encadeou capacidades em dias corridos — daí todas as datas saírem ~7 semanas mais cedo do que as janelas ancoradas na legenda.

**Correção aplicada.** (1) **Uma única taxa**: `1u = 1 dia útil`, ~5u por semana útil — declarada em §3.2 e repetida na legenda de §9.1, que agora concordam. (2) **Janelas redesenhadas em dias úteis**: cada capacidade ocupa `⌈unidades⌉` dias úteis, encadeados, pulando sábado, domingo e os cinco feriados nomeados. (3) **Nada mais mudou**: `Σ` segue **222,5u**; nenhum `S`/`M`/`L`/`XL`, nenhuma confiança, nenhum escopo e nenhuma ordem de onda foi tocada. **Valores desta rodada, inclusive `Σ`, são históricos e foram superados pelo rebaseline 2026-11-18 (§6.1).**

**Efeito líquido.** A grade inteira desloca para a direita: onda 0 termina `2026-10-28` (antes `2026-10-26`), onda 7 termina `2027-08-04` (antes `2027-05-07`), onda 8 termina `2027-09-03` (antes `2027-05-29`). O marco `2027-07-02` deixa de caber (§6.1.3) e a decisão de marco × escopo fica publicada como **P-12** em §14 — **decidida em 2026-10-16 (rota A), com datas rebaselineadas em 2026-11-18: marco vigente `2027-09-07`/`2027-10-07`, derivação em `.spec/prd/atlas-ecm-beta/REBASELINE-2026-11-18.md`**.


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
| **C-01** | Ativação do stage B do L1 (membro escreve) — capa P0 | 0 | — | — | M | 2026-10-19 → 2026-10-22 | ALTA |
| **C-02** | Re-baseline de governança + materialização do PRD do programa — capa de dívida FU-04/05/06 | 0 | — | — | M | 2026-10-23 → 2026-10-28 | ALTA |
| **C-03** | Metadados ricos — núcleo de tipos e validação | 1 | — | — | L | 2026-10-29 → 2026-11-10 | MÉDIA |
| **C-04** | Schema de metadados versionado + herança entre tipos | 1 | C-03 | **[D]** | M | 2026-11-11 → 2026-11-16 | MÉDIA |
| **C-05a** | Índice de busca de metadados — migration GIN + `idx_documents_current_version_id` + prova de plano (`MetadataIndexPlanIT`) | 1 | C-03 | **[D]** | S | 2026-11-17 → 2026-11-18 | ALTA |
| **C-05b** | Filtro por metadado pesquisável (`metadataField`+`metadataValue`+`documentTypeId`) + allowlist `searchable` + anti-oracle (`MetadataFilterIT`) | 1 | C-03, C-05a | **[D]** | S | 2026-11-19 → 2026-11-20 | ALTA |
| **C-06** | Versionamento MAJOR/MINOR | 1 | — (document já versiona denso) | — | M | 2026-11-23 → 2026-11-26 | ALTA |
| **C-07** | Pacote on-premise single-tenant (embalagem) | 1 | — | — | M | 2026-11-27 → 2026-12-02 | ALTA |
| **C-08** | Plataforma assíncrona confiável (outbox + relay) — capa P0 auditada | 2 | — | — | L | 2026-12-03 → 2026-12-15 | MÉDIA |
| **C-09** | Check-in / check-out (lock de documento) | 2 | C-06 (base de versão), C-08 (evento de lock) | **[R]** | L | 2026-12-16 → 2026-12-29 | ALTA |
| **C-10** | Audit trail append-only global — capa P0 auditada | 2 | — | — | L | 2026-12-30 → 2027-01-12 | MÉDIA |
| **C-11** | Retenção e LGPD | 2 | C-10 | **[D]** | L | 2027-01-13 → 2027-01-25 | MÉDIA |
| **C-12** | Taxonomia (categorias, hierarquia de assuntos, tags) — FU-ROADMAP-02 | 3 | C-03, C-04 | **[D]** | L | 2027-01-26 → 2027-02-05 | MÉDIA |
| **C-13** | Busca full-text (conteúdo + metadado + taxonomia) | 3 | C-12 **[D]** + C-03 **[D]** | **[D]** | XL | 2027-02-10 → 2027-03-03 | MÉDIA |
| **C-14** | Captura / digitalização (push e pull, lote, dedup, fila de exceção) | 4 | C-13, C-03 | **[R]** | XL | 2027-03-04 → 2027-03-25 | BAIXA |
| **C-15** | OCR | 4 | C-14 | **[R]** | L | 2027-03-29 → 2027-04-08 | BAIXA |
| **C-16** | Preview / rendition (chave = `versionId` imutável) | 4 | C-06 | **[D]** | L | 2027-04-09 → 2027-04-21 | BAIXA |
| **C-17** | Quota com enforcement + planos — capa P0 auditada | 5 | C-08 | **[R]** | L | 2027-04-22 → 2027-05-04 | ALTA |
| **C-18** | Storage S3 + estado distribuído | 5 | C-07 | **[R]** | L | 2027-05-05 → 2027-05-17 | MÉDIA |
| **C-19** | RBAC customizado por tenant — FU-ROADMAP-03 | 6 | C-20 | **[R]** | XL | 2027-05-31 → 2027-06-21 | MÉDIA |
| **C-20** | P0 de segurança restante (headers, CORS, refresh rotativo, MFA) | 6 | — | — | L | 2027-05-18 → 2027-05-28 | ALTA |
| **C-21** | Schema-per-tenant (seleção de schema, mesmo PostgreSQL) | 7 | C-19 | **[R]** | XL | 2027-06-22 → 2027-07-13 | MÉDIA |
| **C-22** | License server on-premise (controle de pagamento) | 7 | C-07, C-17 | **[R]** | XL | 2027-07-14 → 2027-08-04 | BAIXA |
| **C-23** | API pública versionada (`/public/v1`) | 8 *(cond.)* | C-19, C-21 | **[R]** | L | 2027-08-05 → 2027-08-17 | MÉDIA |
| **C-24** | Autenticação máquina-a-máquina (client credentials, escopos) | 8 *(cond.)* | C-23 | **[D]** | M | 2027-08-18 → 2027-08-23 | MÉDIA |
| **C-25** | Webhooks com entrega confiável (assinatura, retry, DLQ) | 8 *(cond.)* | C-08, C-23 | **[D]** | L | 2027-08-24 → 2027-09-03 | MÉDIA |

Legenda de esforço — **taxa única de §3.2: `1u = 1 dia útil`** (~5u por semana útil): **S** = 1,5u (~1–2 dias úteis) · **M** = 4u (~1 semana útil) · **L** = 9u (~1,5–2 semanas úteis) · **XL** = 16u (~3–4 semanas úteis). Todos os prazos acima são **intervalos de dias úteis** — nenhum início nem fim cai em sábado, domingo ou feriado nomeado. Fator de confiança: ver §3.2.

**Ordem obrigatória confirmada pelo código** (espinha dura, §12.1): C-03 → **C-12** → **C-13** (metadados ricos antes de taxonomia e busca); C-06 → **C-16** (versionamento antes de preview, porque a chave de rendition é `versionId`); C-10 → **C-11** (audit antes de retenção). **Stage B do L1 (C-01) e quota (C-17) são capas próprias**, nunca diluídas em épico de feature.

**Arestas revalidadas em 2026-10-16 — 5ª rodada, escala serial estrita em dias úteis** (auditoria completa das 24 arestas em §12.3; desenho das janelas em §6.1):

- **Zero aresta invertida.** Com a escala serial (uma capacidade por vez, §6.1), toda aresta `[D]` e `[R]` é satisfeita por construção dentro de cada onda: a capacidade dependente começa no **próximo dia útil** ao fim da dependência. As 24 arestas foram conferidas uma a uma com as datas novas (§12.3) — **24/24 ✅, zero `[D]` violada**.
- **D1 (`C-19 → C-20` [R], onda 6)** deixa de ser "correção de janela" e é ordem serial natural: `C-20` `2027-05-18 → 2027-05-28` (dependência, L) e `C-19` `2027-05-31 → 2027-06-21` (dependente, XL). A antiga "janela estendida em 1 semana" **não é mais necessária**.
- **D2 (`C-24 → C-23` [D], onda 8)** resolvido por encadeamento: `C-23` `2027-08-05 → 2027-08-17`, `C-24` `2027-08-18 → 2027-08-23`, `C-25` `2027-08-24 → 2027-09-03`.
- **Nenhuma capacidade mudou de onda; nenhum escopo, esforço (`S`/`M`/`L`/`XL`) ou confiança mudou; `Σ` total rebaselineado é 224u (225 dias úteis).** Toda mudança de data está declarada em `.spec/prd/atlas-ecm-beta/REBASELINE-2026-11-18.md`, §6.1 e §12.3.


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

### 12.3 Auditoria de agenda das arestas de dependência (2026-10-16)

**Escopo:** todas as 24 arestas declaradas em §9.1 (a lista abaixo é exaustiva; não há aresta fora da tabela). **Regra aplicada:** para aresta `[D]` (dura) é violação o fim da dependência ser **posterior** ao início do dependente; para aresta `[R]` (recomendada) a inversão é defeito de agenda, reordenável com justificativa registrada. **Prova:** duas datas por aresta — fim da dependência e início do dependente. **5ª rodada (escala serial estrita em dias úteis):** as datas abaixo são as **novas** (§6.1/§9.1), com `1u = 1 dia útil` (§3.2) e o encadeamento uma-capacidade-por-vez pulando sábado, domingo e os cinco feriados nomeados; nenhuma aresta ficou invertida, porque na escala serial o dependente começa sempre no **próximo dia útil** ao fim da dependência. A coluna "Veredito" refere-se às datas novas.

| # | Aresta (dependente → dependência) | Tipo | Fim da dependência | Início do dependente | Veredito |
|---|---|---|---|---|---|
| 1 | C-04 → C-03 | [D] | 2026-11-10 | 2026-11-11 | ✅ 10/11 ≤ 11/11 (margem 1 dia útil) |
| 2 | C-05a → C-03 | [D] | 2026-11-10 | 2026-11-17 | ✅ 10/11 ≤ 17/11 |
| 2b | C-05b → C-03 | [D] | 2026-11-10 | 2026-11-19 | ✅ 10/11 ≤ 19/11 |
| 2c | C-05b → C-05a | [D] | 2026-11-18 | 2026-11-19 | ✅ 18/11 ≤ 19/11 |
| 3 | C-09 → C-06 | [R] | 2026-11-26 | 2026-12-16 | ✅ 26/11 ≤ 16/12 |
| 4 | C-09 → C-08 | [R] | 2026-12-15 | 2026-12-16 | ✅ 15/12 ≤ 16/12 (próximo dia útil) |
| 5 | C-11 → C-10 | [D] | 2027-01-12 | 2027-01-13 | ✅ 12/01 ≤ 13/01 (próximo dia útil) |
| 6 | C-12 → C-03 | [D] | 2026-11-10 | 2027-01-26 | ✅ 10/11 ≤ 26/01 |
| 7 | C-12 → C-04 | [D] | 2026-11-16 | 2027-01-26 | ✅ 16/11 ≤ 26/01 |
| 8 | C-13 → C-12 | [D] | 2027-02-05 | 2027-02-10 | ✅ 05/02 ≤ 10/02 (08–09/02 feriado) |
| 9 | C-13 → C-03 | [D] | 2026-11-10 | 2027-02-10 | ✅ 10/11 ≤ 10/02 |
| 10 | C-14 → C-13 | [R] | 2027-03-03 | 2027-03-04 | ✅ 03/03 ≤ 04/03 (margem 1 dia útil) |
| 11 | C-14 → C-03 | [R] | 2026-11-10 | 2027-03-04 | ✅ 10/11 ≤ 04/03 |
| 12 | C-15 → C-14 | [R] | 2027-03-25 | 2027-03-29 | ✅ 25/03 ≤ 29/03 (26/03 feriado) |
| 13 | C-16 → C-06 | [D] | 2026-11-26 | 2027-04-09 | ✅ 26/11 ≤ 09/04 |
| 14 | C-17 → C-08 | [R] | 2026-12-15 | 2027-04-22 | ✅ 15/12 ≤ 22/04 |
| 15 | C-18 → C-07 | [R] | 2026-12-02 | 2027-05-05 | ✅ 02/12 ≤ 05/05 |
| 16 | C-19 → C-20 | [R] | 2027-05-28 | 2027-05-31 | ✅ 28/05 ≤ 31/05 (margem 1 dia útil) — dependência primeiro |
| 17 | C-21 → C-19 | [R] | 2027-06-21 | 2027-06-22 | ✅ 21/06 ≤ 22/06 (margem 1 dia útil) |
| 18 | C-22 → C-07 | [R] | 2026-12-02 | 2027-07-14 | ✅ 02/12 ≤ 14/07 |
| 19 | C-22 → C-17 | [R] | 2027-05-04 | 2027-07-14 | ✅ 04/05 ≤ 14/07 |
| 20 | C-23 → C-19 | [R] | 2027-06-21 | 2027-08-05 | ✅ 21/06 ≤ 05/08 |
| 21 | C-23 → C-21 | [R] | 2027-07-13 | 2027-08-05 | ✅ 13/07 ≤ 05/08 |
| 22 | C-24 → C-23 | [D] | 2027-08-17 | 2027-08-18 | ✅ 17/08 ≤ 18/08 (próximo dia útil) |
| 23 | C-25 → C-08 | [D] | 2026-12-15 | 2027-08-24 | ✅ 15/12 ≤ 24/08 |
| 24 | C-25 → C-23 | [D] | 2027-08-17 | 2027-08-24 | ✅ 17/08 ≤ 24/08 |

**Resultado da revalidação (5ª rodada, escala serial estrita em dias úteis; datas rebaselineadas em 2026-11-18):** **24/24 arestas satisfeitas**. **Zero** aresta `[D]` com fim da dependência posterior ao início do dependente; **zero** aresta `[R]` invertida. Toda mudança de data está declarada em `.spec/prd/atlas-ecm-beta/REBASELINE-2026-11-18.md`, §6.1 e §9.1 — nada foi obtido por reordenação sem registro. As arestas `[R]` reordenadas (§6.1.1) tiveram as justificativas registradas em uma linha. **Data de marco `2027-07-02`: não cabe** sob a taxa única e a cadência de 5 dias úteis de §3.2 — o plano serial fecha a onda 7 em `2027-08-04` e a onda 8 (condicional) em `2027-09-03`, com déficit de `44u`. A decisão foi tomada em **§14 P-12 (rota A, 2026-10-16)**: o marco é **deslocado**, com escopo intacto, para **`2027-09-07`** (8 ondas) ou **`2027-10-07`** (9 ondas), preservando a reserva bruta de 24u — derivação em `.spec/prd/atlas-ecm-beta/REBASELINE-2026-11-18.md`.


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
| **P-10** | Gatilho comercial da onda 8: qual evidência escrita conta como "demanda declarada"? | decide se o plano encerra na onda 7 (**2027-08-04**) ou inclui a onda 8 (**2027-09-03**). O gatilho **não** resolve o marco: sob a cadência decidida em P-11, `2027-07-02` não cabe em nenhum dos dois cenários — ver P-12 e `.spec/prd/atlas-ecm-beta/REBASELINE-2026-11-18.md` | C-23/C-24/C-25 |
| **P-11** | **Cadência do roadmap — DECIDIDA pelo usuário em 2026-10-16.** A cadência é de **5 dias úteis por semana**: sábado, domingo e os feriados nomeados (2026-12-25 Natal, 2027-01-01 Ano Novo, 2027-02-08 e 2027-02-09 Carnaval, 2027-03-26 Sexta-feira Santa) **não** são dias de avanço. A taxa única fixada é **`1u = 1 dia útil`** ⇒ **~5u por semana útil**, declarada em §3.2 e na legenda de §9.1 (as duas agora concordam). Instrução textual do usuário: "pode arrumar com os 5 dias de trabalho". | **decidida** — a ambiguidade de `1u` (7 unidades por semana de calendário × ~5u por semana útil) foi removida e a taxa única vale em §3.2, §6.1, §9.1 e §12.3. O que a decisão **revela** — o estouro do marco `2027-07-02` — passa a ser o item **P-12** | **nada** (a decisão destrava o calendário; não bloqueia mais) |
| **P-12** | **Marco `2027-07-02` × cadência de 5 dias úteis — DECIDIDA pelo usuário em 2026-10-16: rota A (deslocar o marco), escopo intacto; calendário rebaselineado em 2026-11-18 por `.spec/prd/atlas-ecm-beta/REBASELINE-2026-11-18.md`.** Decisão textual do usuário: **"rota A"** — a recomendação que acompanhava a rota A foi **aceita** e a **reserva explícita preservada**; nada de corte de escopo. O marco histórico `2027-07-02` **não cabe** sob a cadência de P-11: o plano serial termina em **`2027-08-04`** (8 ondas) ou **`2027-09-03`** (com a onda 8 condicional), déficit de **44u ≈ 8,8 semanas úteis** contra os 180 dias úteis até o marco antigo. **Marco vigente** (rota A — término do plano **+** reserva bruta de 24u = 4,8 semanas úteis preservada): **`2027-09-07`** no cenário de 8 ondas e **`2027-10-07`** no de 9 — derivação em `.spec/prd/atlas-ecm-beta/REBASELINE-2026-11-18.md`. **Rota B — cortar escopo: NÃO escolhida** (o déficit de 44u exigiria remover ≥44u de `Σ`; registrada em §6.1.3 só para memória). Escopo, esforço, confiança e ordem das ondas **intactos**; `Σ` rebaselineado é **224u / 225 dias úteis**. | **decidida** — o compromisso de data está fixado em `2027-09-07`/`2027-10-07`; o que segue em aberto é apenas o **gatilho comercial da onda 8** (P-10), que seleciona entre as duas variantes do marco | **nada** (a decisão destrava o marco; P-10 apenas escolhe a variante) |

## 15. PICCO (prompt da demanda)

As seções 1–14 acima são a resposta. O prompt desta demanda, normalizado:

```
<role>product-manager (product strategy specialist)</role>
<task>Produzir o roadmap de produto do Atlas ECM cobrindo todos os épicos até o Beta completo,
com cada capacidade decomposta em tarefa datada e sequenciada por dependência real do código,
e cada onda terminando em estado vendável e demonstrável por harness.</task>
<context>atlas-ecm: Java 21 + Spring Boot 4.1.1 + Vue 3, monólito modular Maven multi-módulo.
Estado verificado em 2026-10-16 (contagem de ITs re-baselineada em 2026-11-18): ACL por nó, isolamento multi-tenant e enforcement L1 sólidos
(111 ITs (110 bootstrap + 1 metadata/web/internal), re-baseline 2026-11-18); stage A do L1 desligado; taxonomia, captura, OCR, lock, preview, busca full-text,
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

- **Veredito**: aprovado
- **Data**: 2026-10-16
- **Portão**: P0→P1

**Estado**: **aprovado** no portão **P0→P1** em **2026-10-16** — resposta textual do owner ao portão: **"aprovado"**. A aprovação é **deste roadmap** (documento de programa). O §16 de cada PRD de domínio em `.spec/prd/**` é um **portão humano separado** e **não** herda este veredito — cada PRD nasce com §16 vazio (o primeiro, `prd-habilitacao-acl-l1`, já existe nesse estado). Este documento não vive em `.spec/prd/**`, portanto `PRD-01` não é executável sobre ele; o contrato estrutural (headings `## <N>. <título>` em linha única, marcador `> ❓ Validação:` nas seções obrigatórias, rótulo `Veredito:` no §16) é honrado para que a materialização em `.spec/prd/atlas-ecm-beta/PRD.md`, na capacidade C-02, passe `PRD-01` sem reescrita.

**Nota de tensão — resolvida.** Antes da aprovação, "§16 vazio aguardando o portão" e "aprovado por `PRD-01`" eram mutuamente exclusivos por construção. Com o §16 preenchido, resta apenas o verde de `PRD-01`, ainda **condicionado à materialização** em `.spec/prd/**` e à decisão P-01/FU-ROADMAP-04 (o runner `scripts/static-checks.mjs` não existe neste repositório).

**Nota de proveniência desta materialização (2026-10-26)**: este bloco §16 **é a aprovação do roadmap de programa transportada na materialização** de `.doc/roadmap-produto.md` → `.spec/prd/atlas-ecm-beta/PRD.md`. Ele **NÃO aprova nenhum PRD de domínio**: cada `.spec/prd/<dominio>/` tem portão humano **próprio** (bloco §16 próprio, aberto separadamente), conforme declaram o §16 original acima e a ordem de nascimento de §12.2. Em particular, esta aprovação **não** se estende a `prd-habilitacao-acl-l1` nem a qualquer um dos 19 PRDs propostos em §12.2. O parágrafo **"Estado"** acima descreve o **documento de origem**; após a materialização, este arquivo passa a viver em `.spec/prd/**`, e é o contrato estrutural preservado que torna `PRD-01` executável sobre ele.

> ❓ Validação: o owner aprovou (veredito + data) antes de qualquer ADR? (sim — aprovado no portão P0→P1 em 2026-10-16; nenhum `ADRs/**` nasce antes disto)
