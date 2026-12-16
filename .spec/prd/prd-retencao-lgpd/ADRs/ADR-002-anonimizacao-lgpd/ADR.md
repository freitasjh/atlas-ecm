---
status: proposed
date: 2026-12-15
decision-makers: owner do produto (humano) — aprovação no merge, não neste rascunho
consulted: RESEARCH.md §5 (anonimização recomendada) e SPIKE.md S1–S3 (2026-12-15, GO condicionado B1/B3 — janela reutilizada); parecer jurídico: NENHUM (pendência DPO, §6); emendas R1–R6 da revisão architect de 2026-12-15 incorporadas ao rascunho, antes de qualquer aceitação
informed: product-manager (PRD §16 aprovado em 2026-12-15)
confidence: alta na engenharia (tombstone + trilha intacta é desenho simples e provado por contagem); pendência jurídica DPO declarada — não bloqueia a engenharia por decisão do owner (§16/Q-02)
prd: prd-retencao-lgpd
origin: PRD RF-05/RF-07/RF-08 e Q-02 (§16); RESEARCH §5 + conflito ADENDO-03; SPIKE §2 (B1/B3) consumido via ADR-001
depends_on: ADR-001 (função guardada, janela auditada, retention_purge_run e ordem de purge); consome a janela congelada lá
superseded-by: nenhum
---

# ADR-002 — LGPD: tombstone de app_user, trilha intacta e client_ip guardado (C-11)

> Unidade de decisão: 1 ADR = 1 branch = 1 PR (merge humano). Este rascunho nasce `proposed`
> (índice `todo`) e **não** vira `accepted` sem aprovação humana observável no merge. Ritualmente:
> na retomada de 2026-12-15, a branch `adr/prd-retencao-lgpd/02-anonimizacao-lgpd` nasce do merge
> local do ADR-001 (ordem 2), recebe o commit `proposed` deste ADR e o merge local na `master`
> com aprovação do owner, no mesmo rito do C-10. A coluna `branch` do índice registra o nome
> planejado (`adr/prd-retencao-lgpd/02-anonimizacao-lgpd`) até esse nascimento observável.

- **Decisão**: anonimização LGPD = **tombstone in-place de `app_user`** (email irreversível
  `erased+<uuid>@removed.invalid`, `username` NULL, `name` tombstone, `password_hash` NULL,
  `status` → `ERASED` via **migration própria** com CHECK nova **e** enum `UserStatus.ERASED` +
  guardas anti-ressurreição em login/invite/accept), com **`audit_event`/`acl_audit_*` NÃO
  mutadas** (exceto `client_ip` do §3.3) — os UUIDs de ator viram pseudônimos órfãos e a prova
  fica intacta; **`client_ip` zerável SÓ via segunda função guardada dentro da janela do
  ADR-001** (B1/B3); erasure de conteúdo **só**
  no purge físico do ADR-001 (soft-delete referenciável ≠ erasure, ADENDO-03); **nunca DELETE de
  `app_user`** (FK CASCADE apaga memberships).
- **Motivo**: o dado pessoal central é `app_user` (F9) e a trilha guarda só UUIDs nus sem FK
  (F3) + `details` anti-PII por CHECK — dá para apagar o **vínculo** identidade↔pessoa sem
  apagar a **prova** (ação/recurso/hash/correlação), que é exatamente o critério `LgpdErasureIT`
  ('contagem idêntica, sem email/nome'). Mutar ator fabricaria 'sem ator' retroativo (§5).
- **Alternativas descartadas**: apagar/mutar ator na trilha (§5), NULL retroativo nos UUIDs de
  ator (§5), reusar `BLOCKED_GLOBAL` sem migration (§5), DELETE físico de `app_user` (§5),
  erasure por soft-delete de documento (§5, ADENDO-03), apagar documento autoral do titular (§5).
- **depende-de**: **ADR-001** (função `SECURITY DEFINER` guardada, janela auditada,
  `retention_purge_run`, ordem binário→documents→trilhas). Depende também do PRD
  `prd-retencao-lgpd` aprovado em 2026-12-15 (§16) e do `RESEARCH.md` §5.
- **Interface congelada**: **§3** (tombstone campo a campo, invariantes da trilha intacta,
  `client_ip` só na janela, completion de conteúdo no purge físico, confirmação dupla do erasure
  manual, porta `identity/api`). Alterar qualquer item é nova decisão.
- **Fora desta decisão**: **§7** (política/hold/purge = ADR-001; qualificação jurídica final =
  DPO — pendência registrada, §6/§7; restore/RF32 e painel = fora).
- **Status**: `proposed` (rascunho de 2026-12-15; aprovação humana no merge — índice `todo`).

---

## 1. Contexto e evidência verificada

Fatos conferidos por leitura direta do repositório em 2026-12-15 (prefixo `F` do RESEARCH §1):

| # | Fato | Onde |
|---|---|---|
| F9 | `app_user` é o dado pessoal central: `email` NOT NULL + `UNIQUE(lower)`, `username` `UNIQUE(lower)` **parcial** (`WHERE username IS NOT NULL`), `name` NOT NULL, `password_hash` nullable, `status ∈ {ACTIVE, INVITED, BLOCKED_GLOBAL}` (**sem `ERASED`**); `company_user.user_id` FK→`app_user(id)` **ON DELETE CASCADE** | `backend/identity/dbupdate/.../V20260903002__create_identity.sql:8-23,55-56` |
| F3 | Trilha guarda só UUIDs nus **sem FK**: `actor_user_id`/`actor_company_user_id` nullable; `details` anti-PII por CHECK (`email/name/path/password/secret/token/payload` proibidos); único dado pessoal na linha = `client_ip INET` | `backend/audit/dbupdate/.../V20261217001__create_audit_event.sql:47,58-60,83-91` |
| F4 | `acl_audit_*` idem: `subject_metadata` anti-PII por CHECK, sem email/nome do ator na linha | `backend/access-control/dbupdate/.../V20260924002__create_acl_audit.sql:69-70,109-117` |
| F10/ADENDO-03 | Soft-deleted **continua referenciável por desenho**: `AclGate.loadIncludingDeletedTarget` lê o alvo **sem** filtro `deleted_at` — erasure por soft-delete **não** apaga o alvo do lookup | `backend/access-control/api/.../AclGate.java:28`; `backend/access-control/impl/.../AclGateImpl.java:66`; `backend/document/impl/.../DocumentLookupResolver.java:115`; ADENDO-03 (`.spec/prd/prd-metadados-ricos/ADRs/ADR-001-.../ADENDO-03-acl-alvo-soft-deleted.md`) |
| ADR-001 | Função guardada + janela auditadas já congeladas: dono privilegiado B1, SELECT materializado + DELETE separado B2/B3, run gravado ANTES, `ENABLE`+re-REVOKE ao fim; `retention_purge_run` com atores de confirmação dupla | `ADRs/ADR-001-politica-purge/ADR.md` §3.2/§3.5 (deste PRD); `SPIKE.md` §2 |
| §16/Q-02 | Owner decidiu: tombstone de `app_user` (email irreversível, username NULL, name tombstone, password_hash NULL, status `ERASED` via migration nova); trilhas **NÃO** mutadas; `client_ip` via função guardada na janela (desenho; DPO pode rever); **qualificação jurídica = pendência DPO, não bloqueia a engenharia** | `PRD.md` §9 Q-02 `:114`, §14 `:161`, §16 `:181` |

## 2. Decisão

| # | Pergunta | Decisão (congelada) |
|---|---|---|
| D1 (Q-02 do PRD) | O que a anonimização muda | **Tombstone in-place de `app_user`** (§3.1): email `erased+<uuid>@removed.invalid`, username NULL, name `[titular removido]` (literal fixo), password_hash NULL, status `ERASED` via CHECK nova + enum (§9). Operação online sob demanda do titular — **sem backfill**. |
| D2 (Q-02) | A trilha muda? | **Não mutar** `audit_event`/`acl_audit_*` (§3.2): UUIDs de ator viram **pseudônimos órfãos**; ação/recurso/hash/correlação/contagem intactos. NULL retroativo em ator = proveniência fabricada, proibido. |
| D3 (Q-02) | E o `client_ip`? | **Só via segunda função guardada dentro da janela** do ADR-001 (§3.3): UPDATE … `SET client_ip=NULL` com predicado `actor_user_id = <titular> OR actor_company_user_id ∈ memberships do titular`, na janela auditada (B1/B3). Fora da janela, trigger+`REVOKE` barram — por desenho. DPO pode rever o desenho (§6). |
| D4 (ADENDO-03) | Erasure de conteúdo | **Só no purge físico** do ADR-001 (§3.4): soft-delete referenciável **≠** erasure; documento autoral do titular **não** apaga (titularidade é do tenant; `created_by` vira pseudônimo órfão). |
| D5 (F9) | Por que nunca DELETE? | `company_user.user_id ON DELETE CASCADE` apagaria memberships e quebraria a âncora referencial. Tombstone preserva a linha; o vínculo some pela sobrescrita irreversível (§3.1). |
| D6 (RF-08) | Confirmação dupla | **Também para erasure manual** (§3.5): 2 admins distintos + hash das contagens, run auditado; sem a 2ª ⇒ recusado e auditado. Consome `retention_purge_run` do ADR-001. |
| D7 (Q-02) | Base legal | **Pendência DPO registrada** (art. 16, I vs art. 18, VI, §3.6): não bloqueia a engenharia por decisão do owner; a entrega é pseudonimização irreversível do vínculo + prova preservada. |

## 3. Interface congelada

Alterar qualquer item abaixo é **nova decisão** (novo ADR), não ajuste de implementação.

### 3.1 Tombstone de `app_user` (campo a campo, congelado)

UPDATE in-place da **única** linha do titular — nunca INSERT de substituto, nunca DELETE (D5):

| Campo | Antes | Depois do tombstone | Por quê |
|---|---|---|---|
| `email` | endereço real (UNIQUE lower) | `erased+<uuid-da-linha>@removed.invalid` | irreversível **sem mapa externo**; preserva `UNIQUE(lower(email))` e não libera o endereço para re-registro silencioso |
| `username` | login único (parcial) | `NULL` | o índice parcial `WHERE username IS NOT NULL` admite; some o pseudônimo público |
| `name` | nome real (NOT NULL) | literal fixo `[titular removido]` (exato, sem variação) | coluna NOT NULL — tombstone, nunca vazio/NULL; `LgpdErasureIT` §8(b) asserta a string exata |
| `password_hash` | hash ou NULL | `NULL` | credencial morta: login impossível pós-erasure |
| `status` | `ACTIVE/INVITED/BLOCKED_GLOBAL` | `ERASED` (CHECK nova, §9) | estado terminal explícito e auditável, distinto de bloqueio administrável |
| `id` | UUID | **inalterado** | âncora referencial (`company_user` CASCADE) e chave dos pseudônimos na trilha |

- **Irreversibilidade**: nenhum mapa email-original↔tombstone é persistido (nem em tabela, nem em
  log, nem em `details` — casa também com o CHECK anti-PII). Reverter exige conhecer o original,
  que a operação apaga. `erased+<uuid>` usa o **próprio UUID da linha** (já público na trilha como
  pseudônimo) — não vaza nada além do que os eventos já expõem.
- **Idempotência**: re-anonimizar titular já `ERASED` é **no-op** (mesmo tombstone, contagem de
  runs registra a tentativa; nenhum campo volta a dado real).
- **Memberships**: `company_user` **não** é tocado — a linha tombstonada segue referenciada
  (órfã de identidade, não de estrutura). Bloqueio de acesso vem de `status = ERASED` na porta
  de autenticação, nunca de apagar membership.
- **Enum e guardas (congelado, R1/R6)**: `UserStatus` (identity/api) ganha `ERASED` — sem ele,
  ler a linha tombstonada via `@Enumerated(STRING)` explode em runtime (`SchemaAlignmentTest`
  não cobre enum). Guard explícito `globalStatus == ERASED` nos **dois** pontos de login
  (`LocalAuthenticationProvider` e `AuthServiceImpl` — hoje só `BLOCKED_GLOBAL` é checado) e
  recusa em `invite`/`accept`/`createDirect` quando o `app_user` está `ERASED`: o `accept`
  atual só checa membership `PENDING_INVITE` e seta `globalStatus=ACTIVE` incondicionalmente —
  sem a guarda por `globalStatus`, invite pendente **ressuscita** o erased como `ACTIVE` com
  email tombstone. `password_hash` NULL sozinho não é o gate (o caminho multi-tenant chama
  `matches` sem null-check ali).

### 3.2 Trilha intacta — `audit_event`/`acl_audit_*` NÃO mutadas (congelado)

- **Exceto §3.3 (`client_ip`), nenhum** UPDATE/DELETE em `audit_event` ou `acl_audit_*` como
  parte da anonimização — ator/recurso/hash/correlação nunca mudam retroativamente: os
  UUIDs de ator (`actor_user_id`, `actor_company_user_id`, `subject_id`, `created_by` e pares)
  permanecem e viram **pseudônimos órfãos** quando o join com `app_user` tombstonado deixa de
  resolver para uma pessoa. Ação, recurso, hashes, correlação e **contagem** ficam idênticos.
- **NULL retroativo é proibido**: gravar ator NULL onde houve ator fabrica 'sem ator' — o
  precedente correto é o backfill do C-10 (ator NULL só onde o ator **nunca existiu**; RESEARCH
  §5.2). A prova RF29 não se edita.
- `details`/`subject_metadata` já são anti-PII por CHECK (F3/F4): nenhuma chave de PII nova pode
  entrar por esta onda, e nenhuma linha existente é reescrita para 'limpar' — o CHECK já garante.

### 3.3 `client_ip` — só via função guardada na janela (congelado)

- `client_ip` é o **único** dado pessoal na linha de `audit_event` (F3). Congelado: zerar
  (`client_ip → NULL`) **somente** pela **segunda** função `SECURITY DEFINER`
  (`erase_audit_client_ip_batch`, criada na migration `audit` do ADR-001 — E7 — nunca em jar
  `identity`: DDL sobre `audit_event` fora do domínio `audit` quebraria a propriedade por
  domínio), **dentro** da janela auditada (run gravado e commitado antes, que consome o
  `retention_purge_run`), com predicado cobrindo **os dois** atores enriquecidos pelo
  `AuditRecorderImpl`: `actor_user_id = <titular> OR actor_company_user_id IN (memberships do
  titular)` — só `actor_user_id` deixaria escapar eventos com ator global NULL e membership
  erased. Tripé B1 idêntico ao DELETE (dono DBA sem REVOKE, chamador = role do job, executor =
  owner); SELECT materializa ids e UPDATE roda em statement separado (B3), **sem** re-REVOKE ao
  fim (em A2 nunca houve grant de DELETE/UPDATE à aplicação — o trigger é re-habilitado e só).
  A função de DELETE do ADR-001 **não** faz UPDATE: são duas funções, dois statements.
- Fora da janela, UPDATE em `audit_event` segue barrado (`42501`/`P0001`) — nenhum caminho de
  aplicação zera IP fora do purge/erasure auditado. Alternativa 'reter IP justificado' também
  é decisão DPO (§3.6): se o DPO mandar reter, o SPEC desliga só este passo — o restante do ADR
  não muda (a interface é aditiva e desligável).

### 3.4 Erasure de conteúdo = purge físico, nunca soft-delete (congelado)

- **Soft-delete ≠ erasure** (ADENDO-03, F10): documento só soft-deletado continua resolúvel via
  `loadIncludingDeletedTarget` — conteúdo e existência vazam por referência. Logo erasure de
  **conteúdo** só se completa no **purge físico** do ADR-001 (binários → documents, §3.4 dele),
  e só quando elegível por política **sem hold** — erasure de titular **não** força purge de
  documento sob hold nem fora de prazo.
- **Documento autoral do titular NÃO apaga**: titularidade é do tenant; `created_by` vira
  pseudônimo órfão como os atores da trilha (não-objetivo explícito, RESEARCH §5).
- **Nenhum restore ressuscita linha purgada** (inexistente) e todo restore de soft-deleted futuro
  exige a permissão RF32 **antes** de qualquer UI de lixeira — o helper genérico de restore não
  é exposto sem esse gate (ADR-001 §7.2). Após o purge físico, referência pela lixeira **não**
  devolve documento vivo (RF-07).

### 3.5 Confirmação dupla do erasure manual e porta `identity/api` (congelado)

- O erasure manual (endpoint administrativo) exige **confirmação dupla**: 2 admins distintos
  (solicitante + aprovador), o 2º confirma o **hash das contagens** afetadas (eventos do titular,
  linhas `client_ip` a zerar) — mesmo contrato do force purge do ADR-001 §3.5, gravado em
  `retention_purge_run` (run `REJECTED` auditado quando falta a 2ª). Nunca clique único.
- **Autoridade (congelado, R2)**: `app_user` é **global** (sem `company_id`; memberships de vários
  tenants apontam para a mesma linha) — tombstonear por admin de um tenant apagaria a identidade
  nos **outros** tenants. Logo erasure = **`PLATFORM_ADMIN` apenas**, código novo **`USER_ERASE`**
  (grant `adminOnly` = {PLATFORM_ADMIN}, precedente `USER_BLOCK_GLOBAL` no `PermissionCatalog`),
  endpoint em `identity/web/internal` (onde vivem `UserController`/`CompanyUserController`).
  A regra "outro tenant ⇒ 404" do ADR-001 **não** se aplica a usuário global: tenant-admin
  recebe **403** por código de permissão (nunca 404 por tenant), e `LgpdErasureIT` prova a
  negação cross-tenant (§8).
- **Porta**: a operação mora em `identity/api` (serviço de erasure estreito sobre `app_user`)
  consumida pelo job/serviço do ADR-001; `audit/impl` **nunca** escreve `app_user` direto
  (teste de arquitetura do ADR-001 §3.6 cobre as três portas). Pré-condição: titular existe e
  não está já `ERASED` (no-op idempotente, §3.1). O serviço **não loga o email original**
  (precedente `accept`: só `userId`; o provider mascara credenciais — o CHECK anti-PII cobre
  `details`, esta regra cobre o log da operação).

### 3.6 Qualificação jurídica — pendência DPO (registrada, não bloqueante)

- **Pendente, com dono e guarda**: a qualificação jurídica (retenção da trilha sob obrigação legal
  — LGPD art. 16, I — vs. direito de eliminação do titular — art. 18, VI) é **pendência DPO**
  registrada no §16/Q-02. Por decisão do owner, **não bloqueia a engenharia**: este ADR entrega
  pseudonimização irreversível do vínculo + preservação da prova, que é o desenho aprovado.
- **Guarda**: se o DPO exigir mutação de `client_ip` diferente (§3.3), retenção distinta da
  trilha ou outro destino para atores, a mudança é **nova decisão** (emenda deste ADR) — nunca
  ajuste silencioso de SPEC. Até lá, nenhum parecer jurídico é afirmado por este ADR.

---

## 4. (sem seção própria — alternativas em §5; B1/B3 vivem no ADR-001 §6)

> Este ADR consome a janela via ADR-001: B1 (dono privilegiado), B2 (sem SKIP LOCKED), B3
> (SELECT/DELETE separados) e B4 (janela dangling) são consequências lá. Nada aqui as reabre;
> §3.3 só fixa que `client_ip` **não** tem caminho fora da janela.

---

## 5. Alternativas rejeitadas

| Alternativa (`RESEARCH` §5) | Motivo em uma linha |
|---|---|
| **Mutar/apagar o ator na trilha** (`audit_event`/`acl_audit_*`) | Destrói a prova (ação/hash/correlação) que `LgpdErasureIT` exige intacta e reabre a imutabilidade do C-10 inteiro — apagar o vínculo dispensa tocar os eventos (§3.2). |
| **NULL retroativo nos UUIDs de ator** | Fabrica 'sem ator' onde houve ator — proveniência falsa. NULL honesto é só onde o ator nunca existiu (backfill C-10, RESEARCH §5.2). |
| **Reusar `BLOCKED_GLOBAL` sem migration** (DV-3) | Confunde bloqueio administrável (reversível, operacional) com erasure terminal (jurídico, irreversível) — auditoria e suporte leriam errado para sempre. A CHECK nova é barata (§9). |
| **DELETE físico de `app_user`** | `ON DELETE CASCADE` apaga `company_user` (memberships) e a âncora referencial — perda estrutural para ganhar nada: o tombstone já é irreversível sem mapa (§3.1). |
| **Erasure por soft-delete de documento** | ADENDO-03: soft-deleted continua resolúvel por `loadIncludingDeletedTarget` — 'apagar' por soft-delete vaza conteúdo/existência por referência (§3.4). |
| **Apagar documento autoral do titular** | Titularidade é do tenant, não da pessoa: apagar seria destruir ativo corporativo por pedido individual; `created_by` órfão preserva a prova sem o vínculo (§3.4). |

---

## 6. Consequências

**Positivas**

- Direito ao esquecimento atendido **sem** destruir prova: contagem de eventos idêntica
  pós-erasure e nenhum email/nome recuperável (`LgpdErasureIT`, §8).
- Imutabilidade do C-10 **não é reaberta**: a única escrita nova sobre a trilha é o `client_ip`
  zerado dentro da janela já auditada do ADR-001 — exceção nomeada, não precedente aberto.
- Reversão de desenho é cirúrgica: desligar §3.3 (IP) por decisão DPO não toca tombstone nem trilha.

**Negativas (declaradas, não escondidas)**

- **Pseudonímia não é anonimato absoluto**: UUIDs órfãos + timestamps/ações ainda descrevem
  comportamento passado de uma pessoa não identificável — é o preço consciente de preservar a
  prova; a qualificação (art. 16, I vs 18, VI) é do DPO (§3.6), não deste ADR.
- **`client_ip` zerado perde valor forense futuro** sobre aquele titular — aceito e auditado no
  run; hits antigos seguem defensáveis pelos demais campos do evento.
- Erasure de conteúdo depende de elegibilidade do purge (sem hold, vencido) — pedido do titular
  pode ficar **parcialmente pendente** até o prazo, por desenho legal (§3.4), e isso deve ser
  comunicado como estado, não como falha.

**Passa a ser proibido**

1. Mutar (UPDATE/DELETE/NULL retroativo) ator/recurso/hash em `audit_event`/`acl_audit_*` por erasure.
2. DELETE físico de `app_user` (ou de `company_user` por atalho de erasure).
3. Zerar `client_ip` fora da janela guardada do ADR-001, ou persistir mapa email↔tombstone em qualquer lugar.
4. Apresentar soft-delete como erasure concluído, ou apagar documento autoral do titular por esse pedido.
5. Erasure manual com clique único (sem 2ª confirmação + hash) ou reusar `BLOCKED_GLOBAL` como 'erased'.

---

## 7. Fora desta decisão

### 7.1 Política, hold, purge e janela — **ADR-001**

Não decididos aqui, e nomeados: tabelas de política/hold/run, função guardada e dono por ambiente,
elegibilidade/piso, ordem e lotes, `@Scheduled` e portas cruzadas. Este ADR só os **consome**.

### 7.2 Qualificação jurídica final — **DPO (pendência, §3.6)**

Art. 16, I vs art. 18, VI, destino definitivo de `client_ip` e dos pseudônimos: pendência DPO
registrada no §16/Q-02. Este ADR não emite parecer jurídico e não bloqueia a engenharia; uma
decisão DPO divergente volta como **emenda nova** (§3.6), nunca como reinterpretação silenciosa.

### 7.3 Outros não-escopos

- Restore de lixeira / RF32 completo e painel de titular/administração (UI) — operação só job/API (ADR-001 §7).
- Erasure em massa retroativa de titulares históricos — a operação é online, sob demanda (§3.1); sem backfill.
- Criptografia/hash-chain sobre a trilha — a imutabilidade é do banco (C-10), não criptográfica.
- Purge de tenant/`company` — fora (ADR-001 §7.3); tombstone não remove tenant nenhum.

## 8. Provas exigidas na implementação

Todos em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/retention/`
(mesmo path do ADR-001 §8 — programa `:411`; desvio `it/audit/` do rascunho anterior corrigido),
estendendo `AbstractIT` (PostgreSQL real via Testcontainers + Flyway JVM — caminho que
o spike NÃO executou, ADR-001 §1), mais o gate estático:

| IT | O que **precisa** provar |
|---|---|
| **`LgpdErasureIT`** | (a) **contagem de eventos do titular idêntica** antes/depois (trilha intacta, prova preservada); (b) `app_user` tombstonado campo a campo: email no formato `erased+…@removed.invalid`, username NULL, name string exata `[titular removido]`, password_hash NULL, status `ERASED` (lido via `UserStatus.ERASED` sem explodir — R1) — e **nenhum** email/nome real recuperável em `app_user`, `details`, logs da operação ou `subject_metadata`; (c) UUIDs de ator na trilha **inalterados** (pseudônimos órfãos — nenhum NULL retroativo); (d) `client_ip` zerado **só** via janela e só pela segunda função (fora dela o UPDATE é negado — `42501`/`P0001` — e dentro só mudam linhas com `actor_user_id` **ou** `actor_company_user_id` memberships do titular — predicado duplo R3); (e) re-erasure é **no-op idempotente**; login do titular erased é impossível **e anti-ressurreição**: invite pendente pré-erasure + `accept`, `invite` novo e `createDirect` sobre erased são **recusados** (§3.1 R1 — nenhum caminho volta a `ACTIVE`); (f) sem 2ª confirmação ⇒ erasure manual **recusado e auditado**, com as duas ⇒ executa (hash das contagens); tenant-admin ⇒ **403** (`USER_ERASE` adminOnly, autoridade global R2 — nunca 404); (g) documento autoral do titular **permanece** e soft-deleted do titular **não** conta como erasure até o purge físico do ADR-001 fechar (referência pós-purge não resolve como vivo — RF-07). |
| **`RetentionPolicyIT` / `LegalHoldIT` / `RetentionPurgeJobIT`** (ADR-001) | Verdes sem regressão: o completion de conteúdo por esta onda é o purge físico deles (§3.4); hold continua vencendo erasure (§3.4). `AclAuditRetentionIT` verde (RF-06) — a trilha ACL não é mutada (§3.2). |
| Gate estático | **Teste de arquitetura** do ADR-001 §3.6 verde com a terceira porta (`identity/api`): `audit/impl` nunca escreve `app_user` direto; `SchemaAlignmentTest` verde p/ o CHECK novo de §9. |

Sinal de rollback do PRD §2: `LgpdErasureIT` mostrando trilha degradada/menor ou email/nome
residual reprova o ciclo.

---

## 9. Migração

- **Arquivo** (nome congelado, um único arquivo para esta decisão):
  `backend/identity/dbupdate/src/main/resources/db/migration/identity/V20261218002__app_user_erased_status.sql`
  — `V` + `20261218` + `002`, formato V (data AAAAMMDD) + sequencial de 3 dígitos.
- **Justificativa da data `20261218` e do sequencial** (renumerado R4): versões Flyway são
  namespace **global** sobre todas as locations (um único `flyway_schema_history`) — o mesmo
  `V20261218001` em `db/migration/audit` e `db/migration/identity` seria *duplicate version*
  na subida com os dois jars agregados no bootstrap. O ADR-001 (ordem 1 de merge) mantém
  `001`; este ADR (ordem 2) usa `002`. O prefixo `20261218` segue o primeiro dia útil
  ≥ 2026-12-16 conferido **livre** em 2026-12-15; a convergente atual do `identity` é
  `V20261012001`, sem colisão com `002`.
- **Conteúdo**: substituir o `CHECK` de `status` de `app_user` (hoje `IN ('ACTIVE','INVITED',
  'BLOCKED_GLOBAL')` **sem nome** — `V20260903002:14`, que o PostgreSQL nomeia
  `app_user_status_check`) por CHECK nomeado **`ck_app_user_status`** incluindo **`'ERASED'`**:
  localizar o constraint atual por `pg_constraint` em bloco `DO` guardado (drop por nome
  descoberto + add nomeado, um passo, **sem** UPDATE de dado — nenhum usuário nasce erased).
  Nenhuma coluna nova: o tombstone (§3.1) reusa email/username/name/password_hash existentes.
  O conteúdo Java da mesma decisão (não é migration, mas entrega junto): enum
  `UserStatus.ERASED` em `identity/api` + guardas §3.1 (R1/R6).
- **Regras respeitadas**:
  - `spring.jpa.hibernate.ddl-auto=none` preservado; location `classpath:db/migration/identity`
    já vigente — nenhuma location nova, nenhum arquivo compartilhado com a migration do ADR-001.
  - Constraint com nome próprio (`ck_app_user_status`), admissão idempotente via bloco guardado
    (reaplicação em dev não duplica nem quebra).
  - A migration **não** converte `BLOCKED_GLOBAL` existentes: erasure é operação online (§3.1);
    quem está bloqueado segue bloqueado até pedido/purge próprios.
  - Ordem com o ADR-001: esta migration é **posterior** à `V20261218001` do `audit` no rito e
    na versão global Flyway (`002 > 001` — ADR-002 mergeia depois, ordem 2); sem dependência
    cruzada de DDL.
- **Gate**: `SchemaAlignmentTest` + `LgpdErasureIT` verdes no `mvn clean install`
  (Docker/Testcontainers PostgreSQL 16 + JDK 21), incluindo o caminho Flyway/JVM real.

---

## 10. Rito de branch/PR — intenção declarada

O template diz "1 ADR = 1 branch = 1 PR (merge humano)". Na retomada de 2026-12-15 o rito é o do
C-10: a branch `adr/prd-retencao-lgpd/02-anonimizacao-lgpd` nasce do merge local do ADR-001 na
`master`, recebe o commit `proposed` deste ADR (± a função UPDATE já entregue pela migration do
ADR-001, E7) e mergeia local na `master` com aprovação humana do owner. Enquanto `proposed`, o
`ADR-INDEX.md` registra `branch = adr/prd-retencao-lgpd/02-anonimizacao-lgpd` (nome planejado,
padrão `^adr/[slug]/NN-slug$`) e `merge = aguardando revisão humana` — o ledger não afirma
artefato que não existe. Este ADR depende do ADR-001: consome as funções guardadas, a janela e
o `retention_purge_run` congelados lá e só é aceito depois dele (ordem 2 no índice). O merge é,
e permanece, **humano**.

**Perguntas abertas:** Q-02 foi decidida pelo owner em 2026-12-15 (§16) quanto ao **desenho**
 (tombstone + trilha intacta + `client_ip` guardado); a **qualificação jurídica** subjacente
 (art. 16, I vs art. 18, VI, destino definitivo do IP/pseudônimos) segue como **pendência DPO**
nomeada em §3.6/§7.2 — registrada com dono, sem bloquear a engenharia por decisão do owner.
