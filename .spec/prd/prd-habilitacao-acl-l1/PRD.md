# PRD — Habilitação de escrita do membro no L1 (onda 0)

> **prd-id**: `prd-habilitacao-acl-l1` (casa com `.spec/prd/prd-habilitacao-acl-l1/`)
> **Dono da aprovação**: owner do produto (humano) — portão humano **deste** PRD (separado do portão P0→P1 do roadmap)
> **Status**: draft
> **Onda**: 0 do roadmap `.doc/roadmap-produto.md` — capacidades C-01 e C-02
> **Mapa das 16 seções**: §1, §2, §5, §6, §7, §9 e §16 são **obrigatórias**; §3, §4, §8, §10–§15 são recomendadas.
> **Base de verificação**: fatos verificados por varredura direta no repositório (ver §3).

## 1. Problema [obrigatória]

Na configuração padrão do produto (`atlas.acl.l1.stage=A`), um **membro comum** de um tenant (`COMPANY_MEMBER`) **não consegue criar pasta nem subir documento**: o catálogo de permissões do L1 não lhe entrega `FOLDER_WRITE`, `FOLDER_MOVE` nem `DOCUMENT_WRITE`. O caso de uso mais básico do ECM — guardar um documento — está indisponível para quem não é admin. O produto tem fundação sólida e fica **inerte** para o usuário comum.

> ❓ Validação: a dor existe hoje e dói o bastante para justificar a mudança? (sim — alavanca desligada reproduzível: `application.properties:26` + `L1EnforcementIT:240`)

## 2. Objetivo [obrigatória]

Com a **configuração padrão** (sem nenhum override), um **`COMPANY_MEMBER` ativo cria uma pasta e sobe um documento** com sucesso, mantendo o **isolamento por tenant** e a **ACL de nó (L2)** inalterados e provados por IT. O resultado é observável na resposta HTTP: 2xx onde hoje é 403.

> ❓ Validação: o objetivo é mensurável e não é uma solução? (sim — mede o resultado 403→2xx por IT, não prescreve o mecanismo)

## 3. Contexto e evidências

- **Config**: `atlas.acl.l1.stage` tem default **`A`** — `backend/bootstrap/src/main/resources/application.properties:26` → `atlas.acl.l1.stage=${ATLAS_ACL_L1_STAGE:A}`.
- **Catálogo L1**: `PermissionCatalog` (`backend/security/impl/.../permission/`) é uma **matriz hardcoded de 27 códigos**. Em stage A, `COMPANY_MEMBER` recebe **apenas** os códigos de leitura (`COMPANY_READ`, `USER_READ`, `GROUP_READ`, `FOLDER_READ`, `DOCUMENT_READ`, `TYPE_READ`). Em stage B, o catálogo acrescenta `COMPANY_MEMBER` a **`FOLDER_WRITE`**, **`FOLDER_MOVE`** e **`DOCUMENT_WRITE`** (helper `withMember`).
- **Comportamento atual documentado**: `L1EnforcementIT:240` — "COMPANY_MEMBER FOLDER_WRITE in stage A -> 403 (transitory, documented)". Esse teste **muda de expectativa** na virada (§9 RF-05).
- **ITs que já forçam stage B** via `@TestPropertySource`: `RootMemberFolderCreationIT` e `AclMemberRootPersonalSecMatrixIT` — provam o caminho de membro escritor; a virada do default traz esse caminho para a configuração padrão.
- **`RootFolderQuotaRateLimitIT` não força o estágio** — usa o fixture admin porque o default é `A`; a virada **não** altera esse IT. *(Correção de 2026-10-16: detectada na conferência de código do RESEARCH.)*
- **L1 × L2 não se substituem**: L1 é **papel → código**; L2 é **ACL de nó** (§13).

## 4. Público e impacto

| Público | O que ganha |
|---|---|
| `COMPANY_MEMBER` (usuário comum) | passa a criar pasta e subir documento na raiz e em pastas com grant de escrita |
| Admin do tenant (`COMPANY_ADMIN`) | deixa de ser o único capaz de cadastrar conteúdo |
| Cliente SaaS / on-premise (single-tenant) | o caso de uso básico funciona na instalação padrão, sem configuração manual |

Impacto negativo explícito: nenhuma permissão de **gestão** é ampliada — `MANAGE` segue **exclusivo de admin** (§7, §13).

## 5. Métricas de sucesso [obrigatória]

| Métrica | Como medir | Meta |
|---|---|---|
| Membro cria pasta na configuração padrão | `RootMemberFolderCreationIT` verde com `atlas.acl.l1.stage` **ausente** (default A→B) | 2xx |
| Membro sobe documento na configuração padrão | `DocumentControllerIT` + `FolderControllerIT` verdes sem override de stage | 2xx |
| Isolamento por tenant preservado | `TenantScopedRouteSweepIT` + `TenantIsolationACLIT` | 0 vazamento |
| ACL de nó (L2) preservada | `AclSecuritySweepIT` + `NoReadAccessIT` + `PersonalFolderVetoIT` | 100% verde |
| Rollback por variável de ambiente | `L1StageBRollbackIT` — `ATLAS_ACL_L1_STAGE=A` restaura o 403 sem deploy | A→B→A sem perda |

> ❓ Validação: ao menos uma métrica tem a coluna "como medir" preenchida? (sim — todas as cinco)

## 6. Escopo [obrigatória]

- **C-01 — ativação do `stage B` do L1.** O `stage B` passa a ser o **default de produto**: `COMPANY_MEMBER` ganha `FOLDER_WRITE`, `FOLDER_MOVE` e `DOCUMENT_WRITE` na matriz de papéis. **Resultado de produto declarado: um membro comum cria pasta e sobe documento**, com **isolamento por tenant** e **ACL de nó** provados por IT.
- **Sem tela nova**: a superfície de UI existente (`drive`/`folders`) passa a concluir para o membro comum — o 403 hoje é a única barreira.

> ❓ Validação: o escopo é fechado o bastante para caber em um ADR? (sim — uma decisão arquitetural, §14 Q-01)

## 7. NÃO entra [obrigatória]

- **Nenhuma decisão de ADR neste PRD** — a mecânica da virada é da etapa de ADR, depois do RESEARCH; §14 registra as **perguntas**, não as respostas.
- **Alteração do L2 / da ACL de nó** — o L2 segue soberano; nenhum grant novo é criado por esta capacidade.
- **`MANAGE` para `COMPANY_MEMBER`** — vetado; segue exclusivo de admin.
- **Códigos de permissão novos** e **RBAC customizado por tenant** (C-19, onda 6).
- **C-02 como requisito funcional** — tratada como habilitador de engenharia (§12), não como capacidade de produto.
- **Cortar/alterar escopo do roadmap** — nenhuma janela, esforço, confiança ou ordem de onda é tocada (`Σ` = 222,5u).

> ❓ Validação: o que não entra está declarado, não inferido? (sim — seis exclusões nomeadas)

## 8. Riscos e mitigação

| # | Risco | Mitigação |
|---|---|---|
| R1 | Virada afrouxa o **fail-closed**: código desconhecido passaria a ser aceito | **403 para código desconhecido permanece** (RF-04) |
| R2 | Virada vaza **escrita** além do nó pretendido | O L2 decide; `ROOT_BASELINE` é **node-local** — `EVERYONE` WRITE só na raiz, nunca propaga (ADR-024) |
| R3 | Rollback impossível sem deploy | Rollback = **variável de ambiente** `ATLAS_ACL_L1_STAGE=A`, provado por `L1StageBRollbackIT` |
| R4 | Nó na **área pessoal** aceitaria escrita de não-dono | Veto server-side de dono permanece (RF-06); `PersonalFolderVetoIT` como gate |

## 9. Requisitos funcionais [obrigatória]

- **RF-01** — Com `atlas.acl.l1.stage` no default (sem override), `COMPANY_MEMBER` ativo obtém 2xx ao criar pasta na raiz do tenant. Prova: `RootMemberFolderCreationIT` sem `@TestPropertySource`.
- **RF-02** — Com o default, `COMPANY_MEMBER` ativo obtém 2xx ao subir documento em pasta que lhe concede escrita no L2. Prova: `DocumentControllerIT`/`FolderControllerIT`.
- **RF-03** — `COMPANY_MEMBER` **não** obtém `MANAGE`: operações de gestão permanecem 403. Prova: `RootEveryoneLockoutIT`/`AclMemberRootPersonalSecMatrixIT`.
- **RF-04** — Código de permissão **desconhecido** continua **403** (fail-closed preservado). Prova: teste de código desconhecido no catálogo.
- **RF-05** — `L1EnforcementIT:240` deixa de esperar 403 para `FOLDER_WRITE` e passa a exigir 2xx sob o default B. Prova: o próprio IT.
- **RF-06** — Escrita em nó de **área pessoal** por não-dono continua recusada (404 anti-oracle). Prova: `PersonalFolderVetoIT`/`AclMemberRootPersonalIT`.
- **RF-07** — **Rollback**: definir `ATLAS_ACL_L1_STAGE=A` restaura o comportamento anterior (403) **sem deploy**. Prova: `L1StageBRollbackIT`.
- **RF-08** — **Isolamento por tenant** inalterado: nenhuma rota passa a aceitar recurso de outro tenant. Prova: `TenantScopedRouteSweepIT`/`TenantIsolationACLIT`.

> ❓ Validação: cada requisito é verificável por um teste? (sim — RF-01…RF-08 nomeiam a verificação)

## 10. Histórias de usuário

- Dado um `COMPANY_MEMBER` ativo de um tenant, Quando ele cria uma pasta na raiz, Então a operação conclui com 2xx (hoje o default `stage A` responde 403).
- Dado um `COMPANY_MEMBER` ativo, Quando ele sobe um documento numa pasta com escrita no L2, Então o documento é criado com sucesso.
- Dado um `COMPANY_MEMBER` ativo, Quando ele tenta uma operação de gestão (MANAGE), Então o sistema responde 403.
- Dado um operador de implantação, Quando ele define `ATLAS_ACL_L1_STAGE=A`, Então o membro volta a receber 403 sem redeploy.

## 11. UX / experiência

**Sem tela nova.** O fluxo de `drive`/`folders` (frontend Vue 3) passa a concluir para o membro comum onde hoje recebe 403. Estados de erro seguem o padrão vigente (toast + mensagem i18n); nenhuma alteração visual é exigida por esta capacidade.

## 12. Dependências

- **C-02 — re-baseline de governança: tratada como HABILITADOR DE ENGENHARIA (dependência), não requisito funcional.** Justificativa em uma linha: **não altera comportamento observável do produto** — é re-baseline de documentação/esteira (`AGENTS.md`, `.doc/especificacao-requisitos-ecm.md`, decisão FU-ROADMAP-04 "runner **ou** correção da prosa" e materialização dos PRDs em `.spec/prd/**`).
- **Nada antes**: C-01 não depende de capacidade anterior (é a onda 0); nenhuma onda de feature começa antes desta (roadmap §8 R2).
- **Base de teste**: os **dois** ITs que já forçam stage B (`RootMemberFolderCreationIT` e `AclMemberRootPersonalSecMatrixIT`) provam o caminho de membro escritor sob override — a virada traz esse caminho ao default. *(Correção de 2026-10-16: o quantitativo estava inflado em um item; o `RootFolderQuotaRateLimitIT` **não** força o estágio — ver §3.)*

## 13. Segurança

- **L1 × L2 não se substituem.** L1 = papel→código; L2 = ACL de nó. A virada habilita o membro **no L1**; o acesso a um nó continua decidido pelo **L2** — declarado para não prometer mais do que se entrega.
- **Raiz do tenant**: baseline `ROOT_BASELINE` é **node-local** — `EVERYONE` WRITE só na raiz (**nunca propaga** ao conteúdo) e `MANAGE` **segue só de admin** (ADR-024). Membro ganha escrita, **não** gestão.
- **Fail-closed preservado**: código de permissão **desconhecido** continua ⇒ **403**; a virada **não** afrouxa isso (RF-04).
- **Rollback por variável de ambiente** `ATLAS_ACL_L1_STAGE=A` — **sem deploy de código** (RF-07).
- `@HasPermission` permanece obrigatório; `AclSecuritySweepIT` (todo `/internal/**` carrega `@HasPermission` ou está em allowlist) e `TenantScopedRouteSweepIT` como gates.

## 14. Perguntas abertas

- **Q-01 (ADR)** — a virada deve ser **por default** (`B` em `application.properties`) ou por **outra mecânica** (chave explícita, migração de dados, feature flag)? Decisão da etapa de **ADR**, depois do RESEARCH — este PRD **não** a toma.
- **Q-02 (ADR)** — o `L1EnforcementIT:240` deve ser **reescrito** para exigir 2xx ou **removido** e substituído por IT de stage-B? (ADR/SPEC, não produto)
- **Q-03 (ADR)** — o rollback por env é suficiente como contrato de operação, ou exige também um caminho **por tenant**? (ADR)
- **Q-04 (governança)** — FU-ROADMAP-04: criar `scripts/static-checks.mjs` **ou** corrigir a prosa de `.agents/rules/prd-adr-pipeline.md`?
- **Q-05 (prova)** — quais ITs de referência (§3, §9) devem **mudar de expectativa** versus permanecer, para que nenhum gate fique verde por omissão?

## 15. PICCO (prompt da demanda)

<task>Habilitar o stage B do L1 como default de produto, de modo que um COMPANY_MEMBER crie pasta e suba documento com isolamento por tenant e ACL de nó provados por IT, com rollback por variável de ambiente.</task>
<context>Onda 0 do roadmap `.doc/roadmap-produto.md` (C-01, C-02). Config: `application.properties:26` (`atlas.acl.l1.stage=${ATLAS_ACL_L1_STAGE:A}`). Catálogo: `PermissionCatalog` (`backend/security/impl/.../permission/`, 27 códigos, helper `withMember`). Comportamento atual: `L1EnforcementIT:240`. ITs que já forçam stage B: `RootMemberFolderCreationIT`, `AclMemberRootPersonalSecMatrixIT`. L2 decidido pelo `NodePermissionResolver`; raiz `ROOT_BASELINE` node-local (ADR-024).</context>

## 16. Aprovação [obrigatória]

- **Veredito**: aprovado
- **Data**: 2026-10-16
- **Portão**: aprovacao do PRD (onda 0) - design liberado

**Estado**: §16 **preenchido** — o portão humano **deste PRD** foi aberto em **2026-10-16**. A aprovação do **roadmap** (P0→P1) **não** se transfere a este PRD: cada artefato tem o seu próprio bloco de aprovação, e o roadmap foi aprovado separadamente. O `ADR-001` nasceu **depois** deste §16 estar preenchido, respeitando o rito (nenhum `ADRs/**` antes do veredito).

> ❓ Validação: o owner aprovou (veredito + data) antes de qualquer ADR? (sim — aprovado em 2026-10-16; o `ADRs/ADR-001-default-stage-b-por-configuracao/` foi criado depois)
