# TASKS — Bug: tenant semeado por migration nunca recebe a pasta raiz (503 em todo o Drive)

> Origem: harness H3 do batch **B8.3** (`acl-secure-by-default`, P8) — QA-engineer, 2026-09-27.
> Severidade **P1**: reproduz determinística em qualquer banco recriado do zero (H3 greenfield).
> **Nenhuma correção foi aplicada neste batch** — achado = registro (B8.3 é batch de verificação).

---

## Bug

Depois de `docker compose -f docker/docker-compose-postgresql.yml down -v && up -d` + boot do backend
(Flyway aplica 24 migrations), o tenant de demonstração **`atlas-demo`** fica **sem pasta raiz**.
Qualquer operação de conteúdo nesse tenant responde **503 `ROOT_REPAIR_REQUIRED`**, e a tela
`/drive` fica permanentemente em estado de erro: **0 itens**, "Nova pasta" e "Enviar arquivo" inúteis.

Reproduzido 3× em wiping + boot consecutivos, sempre igual.

---

## Evidência (artefatos, não descrição)

| Fonte | Observação |
|-------|------------|
| `harness/reports/` + `console/` + `network/` | DB pós-wipe: `atlas-demo` → **0** pastas; `atlas-platform` → 1; `harness-qa` (criado via serviço) → 1 |
| SQL | `select c.slug, count(f.id) from company c left join folders f on f.company_id=c.id group by 1` → `atlas-demo=0`, `atlas-platform=1` |
| API | `GET /internal/folders/tree` (JWT do `admin@atlas-demo.local`) → **503** `{"message":"ROOT_REPAIR_REQUIRED: root is missing; authorized human repair and audit are required","status":503}` |
| UI (browser real) | `screenshots/p1-atlas-demo-drive-503-1280x800.png` e `...-375x800.png` — `/drive` mostra "Não foi possível carregar o Drive. Tentar novamente" com **0 item(ns)** |
| Network | `GET /api/internal/folders/tree?depth=1 → 503` (única chamada de pasta; nenhuma tentativa de escrita) |
| Console | `Failed to load resource: 503 (Service Unavailable)` |

---

## Causa raiz (arquivo:linha)

Duas causas que se combinam:

1. **Ordenação de versão do Flyway.**
   `backend/document/dbupdate/src/main/resources/db/migration/document/V20260910006__document_parent.sql:11-16`
   faz o backfill da raiz **por empresa existente no momento da migration**:
   ```sql
   INSERT INTO folders (company_id, parent_id, code, name, path, depth)
   SELECT c.id, NULL, 'ROOT', 'Raiz', '/', 0
   FROM company c
   WHERE NOT EXISTS (SELECT 1 FROM folders f WHERE f.company_id = c.id AND f.code = 'ROOT');
   ```
   O seed do tenant de demo é `backend/identity/dbupdate/.../V20260911001__seed_demo_tenant.sql`
   (**número de versão MAIOR** que `V20260910006`). O Flyway aplica em ordem de versão **entre todas as
   locations**, então `atlas-demo` **não existia** quando o backfill rodou — e nenhuma migration posterior
   recria a raiz. Já `atlas-platform` vem de `V20260906001` (versão **menor**), existia no backfill e por isso
   recebeu a raiz. É exatamente o padrão observado no banco.

2. **O auto-cure existe mas não tem caller de produção.**
   `backend/document/api/.../service/FolderService.java:16` declara `Folder ensureRoot()` e a implementação
   existe (`backend/document/impl/.../service/FolderServiceImpl.java:138`), porém
   `grep -rn "ensureRoot" --include=*.java` **não acha nenhum chamador fora de testes** e nenhuma migration.
   O caminho de criação via **`POST /internal/registrations`** **provisiona a raiz** (único caller de produção de
   `rootGrantSeeder`: `RegistrationServiceImpl.java:106`) — por isso o tenant criado pelo wizard
   (slug `harness-ui-qa`) funciona normalmente.

   > ⚠️ **RETIFICAÇÃO (review B8.3, C1 — 2026-09-27).** A afirmação original de que o buraco é
   > *"exclusivamente o caminho SQL/semente"* estava **errada** e a severidade estava **subclassificada**.
   > Existe uma **segunda classe** de bug, independente da semente:
   >
   > **Classe (b) — criação de tenant por API não provisiona raiz.**
   > `POST /internal/companies` (`@HasPermission("COMPANY_WRITE")`, exposto na UI por
   > `frontend/src/modules/company/pages/CompanyFormView.vue`) chama
   > `CompanyServiceImpl.create()` (`backend/company/impl/.../CompanyServiceImpl.java:54-104`), que grava a
   > empresa e **nunca chama `rootGrantSeeder` nem `ensureRoot()`**. `grep` confirma: `rootGrantSeeder` tem
   > **um único** caller de produção, e `ensureRoot()` **zero**. Consequência: **qualquer tenant criado pelo
   > PLATFORM_ADMIN pela tela de Companhias nasce sem pasta raiz** → `FolderServiceImpl.requireReadableRoot`
   > → **503 `ROOT_REPAIR_REQUIRED` permanente**, sem recuperação pela UI.
   >
   > **Severidade corrigida: P0 de produto**, não P1 de dev. Não é dado de fixture — é o fluxo de cadastro de
   > tenant suportado, e o **primeiro cliente real** criado por ele nasce morto no Drive. Uma migration de
   > convergência de seeds (o BE-01 original) **corrige só a classe (a)**: a classe (b) continua produzindo
   > tenant morto hoje e depois de a migration ter rodado.

Por que 503 e não auto-cura: por decisão de projeto a raiz é **imutável** (`RootClosedIT` cobre
`ROOT_REPAIR_REQUIRED`) e o reparo exige um humano autorizado e auditado. A decisão está correta;
o que falta é o seed ou o boot fazerem o provimento dentro dessa decisão.

---

## Impacto

- **H3 greenfield é bloqueado** para o tenant de demo: o fluxo de 12 passos não roda nele (rodei no tenant
  criado pelo wizard para contornar — registrado como passo adaptado justificado no `REPORT.md`).
- Qualquer ambiente novo (dev, CI, review, demo) nasce com um tenant quebrado.
- O usuário vê uma tela de erro legível e traduzida (isso está correto e é creditado no `REPORT.md`),
  mas não há caminho de recuperação pela UI — só por SQL.

---

## Solução proposta (NÃO implementada neste batch)

Escolher **uma** das, com ADR:

- **BE-01 (recomendada) — migration de convergência idempotente.**
  Nova `V<data><NNN>__seed_tenant_roots.sql` no `document/dbupdate` aplicando o mesmo `INSERT ... WHERE NOT EXISTS`
  da `V20260910006`. Corrige bancos já existentes **e** novos, é idempotente e não mexe em código.
  Cuidado: números de versão novos de qualquer seed **futuro** voltariam a cair no mesmo buraco —
  por isso precisa vir acompanhada da BE-02.
- **BE-02 — travar a classe de bug.**
  Restringir a criação de `company` por SQL de seed a uma trilha auditada, **ou** adicionar um
  `SchemaAlignmentTest`-style gate que, num contexto de teste, falhe se existir `company` sem
  `folders.code='ROOT'`. Converte o silêncio em falha de build.
- **BE-03 — self-heal no boot, dentro da decisão RootClosed.**
  Chamar `ensureRoot()` de um inicializador de boot **apenas** para empresas sem raiz, gravando a
  operação em auditoria. Precisa de decisão explícita: hoje o projeto optou por falhar fechado e
  exigir reparo humano — BE-03 muda essa postura, então é a mais cara e a mais visível.
- **FE-01 (opcional) — surfacing do 503.**
  O `ROOT_REPAIR_REQUIRED` merece um texto de erro próprio (hoje cai no `t(drive.error)` genérico),
  dizendo que o tenant está sem raiz e que isso exige reparo autorizado. Não é correção do bug, é clareza.

---

## Testes necessários

- [ ] **IT de boot greenfield**: wipe + migrate → para **cada** `company`, existe exatamente 1
      `folders` com `code='ROOT'`, `parent_id IS NULL`, `depth=0`. (falha hoje para `atlas-demo`)
- [ ] **IT de convergência**: aplicar a migration nova sobre um banco já torto → corrige;
      reaplicar → no-op (idempotência).
- [ ] **IT de ordenação**: seed novo com versão **maior** que o backfill → a raiz aparece
      (trava a classe de bug, cobre BE-02).
- [ ] **Regressão**: `RootClosedIT` e `ContentGateSweepIT` continuam verdes (a raiz continua imutável).
- [ ] **H3**: repetir o wipe + os 12 passos **no tenant de demo**, sem contorno.

---

## Riscos

- **BE-01**: `folders` tem FK/CHECK de unicidade de raiz por empresa? Se sim, o `WHERE NOT EXISTS` já
  garante idempotência; se não, o gate de teste é obrigatório junto. Baixo risco, era o caminho
  pretendido desde a `V20260910006`.
- **BE-03**: abre uma postura de auto-cura que o projeto recusou explicitamente (fail-closed + auditoria
  humana). **Requer decisão de arquitetura**, não deve ser implementada por solução da QA.
- Reclassificar como P2/P3 é tentador porque "só" afeta o seed de demo — não aceito: em qualquer
  ambiente novo, um dos tenants nasce quebrado, e o H3 é a verificação que deveria pegar isso.

---

## Regra aprendida (Brain pendente — MCP em HTTP 410)

> Uma migration de backfill por tenant só cobre as empresas que **existiam quando ela rodou**.
> Seeds criados por versões **posteriores** ficam sem o backfill. Backfill de dado derivado
> (pasta raiz, ACL padrao, pasta de entrada) deve ter uma migration de **convergência** posterior,
> ou o provimento deve viver no caminho de serviço com caller de produção.


---

## Retificação de severidade e escopo (review B8.3, 2026-09-27)

**Veredito do review**: o documento original afirmava que o buraco era *"exclusivamente o caminho SQL/semente"* e
classificava como P1. **Ambas as afirmações estavam erradas**:

| Afirmação original | Verificação | Correção |
|---|---|---|
| "Exclusivamente o caminho SQL/semente" | `grep -rn rootGrantSeeder` (fora de teste) = **2 callers** (`RegistrationServiceImpl:106` e `FolderServiceImpl:143`, este último dentro de `ensureRoot()`); `ensureRoot()` = **0 callers externos**. A conclusão sobrevive e sai mais forte: nenhum dos 2 callers é tocado por `CompanyServiceImpl.create`. `CompanyServiceImpl.create` grava a empresa e não toca em raiz | **Duas classes**: (a) semente posterior ao backfill; (b) criação por API sem provimento |
| "P1" | `POST /internal/companies` é caminho de produto com UI (`CompanyFormView.vue`); o tenant nasce sem raiz e o Drive responde 503 permanente sem recuperação | **P0 de produto** |

### Opções de solução (ampliadas — as originais cobriam só a classe (a))
> **Canonical:** BE-01, BE-02 e BE-04. `BE-03` aparece duas vezes em versões anteriores deste arquivo
> (self-heal no boot × corrigir a versão do seed): a de self-heal foi renumerada **BE-05** e a de seed foi
> **descartada**. Nada de produção foi alterado — a escolha é do orquestrador/usuário.
| ID | Opção | Cobre |
|---|---|---|
| **BE-01** | Migration de convergência: semear `folders.code='ROOT'` + ACL de raiz para qualquer `company` sem raiz | (a) |
| **BE-02** | Gate que **falha** se existir `company` sem `folders.code='ROOT'` — trava **as duas classes** em CI/readiness | (a) + (b) |
| **BE-04** | `CompanyServiceImpl.create` semeia a raiz sob a mesma decisão de `RootClosed` (ou **falha a criação** com erro explícito, em vez de criar um tenant morto) | (b) |
| ~~**BE-03**~~ | *(descartado)* Corrigir a versão do seed para que o backfill o alcance | (a) apenas — frágil por depender de ordem de versão, e o próprio bug doc desaconselha |
| **BE-05** | Self-heal no boot para tenant sem raiz | (a) — porém **conflita** com `RootClosedIT` (raiz imutável, reparo humano auditado). Só aceitável com decisão explícita de produto |

### Testes obrigatórios (o caso da API faltava)
1. Tenant criado por **`CompanyService.create`** ⇒ exatamente 1 `ROOT` + ACL de raiz utilizável. **Este é o teste que faltava.**
2. Tenant criado por **`POST /internal/registrations`** ⇒ 1 `ROOT` (comportamento atual correto — é a regressão a proteger).
3. Tenant criado por **seed** (`atlas-demo`) ⇒ 1 `ROOT`.
4. Gate **BE-02**: banco com `company` sem raiz ⇒ falha com mensagem que nomeia a empresa.
5. Todos: `RootClosedIT` continua verde (a raiz continua **imutável**; isto é provimento, não auto-cura).

**Não** implementar neste arquivo: o bug fica registrado para batch de correção próprio, aprovado pelo usuário.

---

# ✅ CORREÇÃO APLICADA — batch `acl-seed-tenant-no-root-fix` (developer-engineer, 2026-09-27)

> Status: **corrigido**. TDD com RED provado por revertimento do comportamento
> (`provisionRoot` comentado + migration removida do classpath) e GREEN na suite completa.
> Decisões **BE-04 (canônica)** e **BE-02 (canônica)** + **BE-01 (complementar)** implementadas.
> `BE-03` (ordem de versão do seed) e **BE-05** (self-heal no boot) **não** foram implementados —
> ver "O que não foi feito".

## Causa raiz (confirmada, sem reabertura)

Duas classes independentes, ambas verificadas por `grep` e por `fullstack-code-reviewer`:

| Classe | Mecanismo | Fechada por |
|---|---|---|
| **(a)** semente posterior ao backfill | `V20260910006__document_parent.sql` roda **antes** de `V20260911001__seed_demo_tenant.sql` (versão maior) ⇒ `atlas-demo` não existia no backfill e nenhuma migration posterior recriava a raiz | **BE-01** |
| **(c)** criação de tenant por API sem provimento | `CompanyServiceImpl.create` gravava a empresa e nunca chamava `rootGrantSeeder` nem `ensureRoot` (`ensureRoot` tinha **zero** callers de produção) ⇒ qualquer tenant de `POST /internal/companies` nascia sem raiz | **BE-04** (+ **BE-02** como trava) |

`BE-01` sozinha **não** fecha o bug: a classe (c) continuaria produzindo tenant morto depois
de a migration ter rodado. As duas são necessárias.

## O que foi implementado

### BE-04 — provimento transacional na criação (canônico)
- **Porta** `company/api` · `TenantRootProvisioner#provisionRoot(UUID companyId)` — porta orientada ao
  consumidor (o `company` consome o provimento; o acesso a ACL o fornece), para que o módulo `company`
  não dependa de SQL nem de `document`/`access-control`.
- **Implementação** `access-control/impl` · `TenantRootProvisionerImpl` (`REQUIRED`, cria a raiz na
  transação da criação). **Nenhum SQL novo**: delega a `RootFolderWriter`.
- **`RootFolderWriter`** (novo, `access-control/impl/seed`): dono único dos statements de
  `folders.code='ROOT'` (`insertRootIfAbsent` / `findRootId` / `closeRoot`), **extraídos** de
  `RootGrantSeederImpl`. Insert conflict-safe (`ON CONFLICT (company_id) WHERE code='ROOT' DO NOTHING`),
  `closeRoot` deixa o estado de imutabilidade (path canônico `/<rootId>/`, `inherit_permissions=FALSE`)
  e **falha fechado** se a raiz não for da empresa. `RootGrantSeederImpl` passou a usar o writer — não
  existe mais um segundo caminho de escrita de raiz, nem um terceiro.
- `CompanyServiceImpl.create` chama o provimento **depois** do `save` e **na mesma transação**;
  falha de provimento ⇒ rollback ⇒ **zero** empresa gravada (fail-closed). A criação **não** passa a
  falhar por já existir raiz (é idempotente por construção).
- **Ordem**: a raiz é criada antes de qualquer `node_grant`; o provimento **não grava grant**
  (ver "Limitação estrutural"). `created_by` fica **null** — no momento da criação não existe
  `app_user` do tenant, e apontar para o usuário de outro tenant seria atribuição falsa.

### BE-01 — migration de convergência (complementar)
`backend/document/dbupdate/.../document/V20260927001__converge_tenant_roots.sql` (**25ª** migration):
1. snapshot (`TEMP TABLE ... ON COMMIT DROP`) das empresas **sem** raiz — delimita todo o escopo;
2. insere 1 raiz fechada para essas empresas (`ON CONFLICT DO NOTHING`);
3. canonicaliza o path (`/<rootId>/`);
4. grava `MANAGE` na raiz para os `COMPANY_ADMIN` **ativos** dessas empresas, com
   `grant_origin = 'ROOT_SEEDER'` (nunca `MANUAL`) e `granted_by = app_user.id` do próprio sujeito
   — mesma marca de proveniência do seeder de runtime;
5. **falha fechado** (`TENANT_ROOT_CONVERGENCE_FAILED`) se alguma raiz convergida com administrador
   ativo ficar sem `MANAGE` — convergência parcial não é estado aceito.

Idempotente (snapshot vazio na reexecução, `ON CONFLICT DO NOTHING`, UPDATEs no-op) e **não toca**
tenants que já têm raiz: para eles nada é inserido, fechado nem concedido.

### BE-02 — gate (canônico)
`bootstrap/src/test/.../it/accesscontrol/TenantRootProvisioningGateIT.java` (3 testes).
**Por que IT e não `SchemaAlignmentTest`**: o gate de schema é **estático** (compara `@Column` com os
arquivos de migration, zero infra, roda no Surefire); BE-02 é um invariante de **dado** — só é
observável contra um PostgreSQL migrado de verdade, e precisa poder apontar para um banco
deliberadamente quebrado, o que o Surefire não faz sem container. Custo: uma query (`NOT EXISTS`),
sem JOIN pesado, com mensagem que **nomeia** a empresa (`slug (legal_name, document=...)`).

## Testes (RED → GREEN)

| # | Teste | Classe | RED | GREEN |
|---|---|---|---|---|
| 1 | `whenTenantCreatedByCompanyService_thenExactlyOneClosedRootIsProvisioned` (+ `..._rootExistsBeforeAnyGrantIsWritten`) | `CompanyRootProvisioningIT` | ❌ `EmptyResultDataAccess` (0 roots) | ✅ |
| 1b | `whenTenantAdministratorIsOnboarded_thenDriveAnswersInsteadOfRootRepair` (Drive 200 em vez de 503) | `CompanyRootProvisioningIT` | ❌ | ✅ |
| 2 | `whenTenantCreatedByRegistration_thenSingleRootAndSingleManageGrant` (+ retry sem duplicar) | `CompanyRootProvisioningIT` | ❌ | ✅ |
| 3 | `whenTenantWasSeededAfterBackfill_thenConvergenceGivesItAUsableClosedRoot` + replay idempotente + não tocar tenant com raiz + Drive 200 | `TenantRootConvergenceMigrationIT` (6) | ❌ `Missing classpath migration` | ✅ |
| 4 | `whenCompanyHasNoRoot_thenGateFailsNamingTheCompany` (+ 2 healthy/offender) | `TenantRootProvisioningGateIT` (3) | ❌ | ✅ |
| 5 | `RootClosedIT` (6) · `AclRolloutReadinessIT` (5) · `DocumentRootMigrationIT` (5) · `AclMigrationReversalIT` (16) | regressão | ✅ | ✅ |
| 6 | `whenRootProvisioningFails_thenNoCompanyIsPersisted` (+ `..._leavesNoHalfProvisionedTenant`) | `CompanyRootProvisioningFailureIT` (2) | ❌ | ✅ |
| 7 | `whenRootIsProvisionedAgain_thenNoDuplicateRootAndNoGrant` · `whenCreationIsRetried_thenSingleRootRemains` | `CompanyRootProvisioningIT` | ❌ | ✅ |

Unitários: `CompanyServiceImplTest` (+4), `TenantRootProvisionerImplTest` (4), `RootFolderWriterTest` (6).

## Limitação estrutural (declarada, não escondida)

O requisito "ACL de raiz utilizável **no mesmo instante da criação**" é **impossível** sem mudar o
contrato de `RootClosed`, e o gate **não** foi alterado. Motivo: prontidão da raiz =
`RootAccessStateReader` exige `MANAGE` para um sujeito **ATIVO do mesmo tenant**
(`company_user` ACTIVE ou `organization_group` ACTIVE). No momento de `CompanyService.create` o tenant
**não tem membro nenhum** (`POST /internal/companies` cria o tenant; o primeiro administrador entra
depois, e o único caminho que hoje o faz — `POST /internal/registrations` — já era o único que
semeava a raiz). Escrever um grant exigiria inventar um sujeito (grupo de sistema por tenant), o que
quebraria `RootOnboardingIT.whenRegistrationRetries_thenRowsRemainUnique` (que exige exatamente 1 grant
de pasta por tenant) e é decisão de produto, não de correção de bug.

O que a correção garante, e é o que era garantível:
- **nenhum tenant nasce sem raiz** (BE-04) e **todo tenant sem raiz é reparado** (BE-01);
- o tenant de seed (`atlas-demo`) fica **plenamente utilizável** (raiz + `MANAGE` do admin ativo), o
  que destrava o H3 greenfield;
- assim que o primeiro administrador do tenant é onboardado, o `RootGrantSeeder` fecha a ACL e o Drive
  responde 200 (comprovado em `..._thenDriveAnswersInsteadOfRootRepair`).

**Follow-up de produto (não implementado, precisa de decisão):** `CompanyUserService.createDirect`
(Novo `COMPANY_ADMIN` em tenant existente) não chama `rootGrantSeeder` — um tenant criado por
`POST /internal/companies` eivado por ele hoje fica em `noValidManage` (503) mesmo com a raiz presente.
Candidatos: (i) `createDirect` semeia a raiz quando concede `COMPANY_ADMIN`; ou (ii) descontinuar
`POST /internal/companies` a favor de `POST /internal/registrations`.

## O que **não** foi feito

- **BE-03** (corrigir a versão do seed para o backfill alcançá-lo): **descartado** — frágil, depende de
  ordem de versão, e a convergência (BE-01) cobre o mesmo dado sem essa dependência.
- **BE-05** (self-heal no boot): **descartado** — conflita com `RootClosedIT` (raiz imutável, reparo
  humano auditado). Este batch é **provimento na criação + convergência de dado**, nunca auto-cura em runtime.
- Nenhuma mudança de frontend; nenhum teste afrouxado; nenhum `@Disabled`/`assumeTrue`/`deleteAll()`.
- `AclSnapshotConsistencyIT` teve a contagem **exata** de migrations atualizada 24 → **25** (a
  invariante que este batch muda intencionalmente); as demais asserções do teste seguem intactas.

## Brain

`brain_store` **não executou**: MCP responde **HTTP 410** ( Brain indisponível). Lição registrada em
`brain-pending.md`, no mesmo diretório, para reprocessamento.

## H4 — avaliação contínua (deste batch)

| Área | Veredito |
|---|---|
| **Regras de negócio** | ✅ tenant sem raiz deixa de existir por dois caminhos (criação + convergência). ⚠️ **P1 residual**: `CompanyUserService.createDirect` com `COMPANY_ADMIN` em tenant existente não semeia a raiz ⇒ tenant com raiz mas `noValidManage` (503). Exige decisão de produto (ver "Follow-up"). |
| **Lógica** | ✅ sem SQL duplicado (dono único `RootFolderWriter`); sem N+1 novo (3 statements por criação, 1 por tenant); JPQL/native **parametrizado** em toda a migration e no writer (`:companyId`, `:creator`, `:rootId`) |
| **Performance** | ✅ provimento = 3 statements por criação de tenant; gate BE-02 = 1 query `NOT EXISTS` (idx parcial `uq_folders_root` disponível) |
| **Segurança** | ✅ nenhum grant `EVERYONE`; `grant_origin='ROOT_SEEDER'` (nunca `MANUAL`); `created_by` **null** em vez de apontar usuário de outro tenant; log sem PII (`companyId`/`rootId` apenas); falha fechada em toda divergência (convergência, `closeRoot`, criação) |
| **Frontend** | ➖ nenhuma mudança (escopo proibido). O sintoma de UI (503 na tela) desaparece como consequência; o *copy* do 503 (`FE-01` do bug doc) segue **não** implementado |

## Harness (H3) — não re-executado, e por quê

Este batch é backend + migration. O H3 (wipe + boot + 12 passos no browser) **não** foi re-executado
neste batch: exige subir backend/frontend e é do orchestrator/QA. O que a IT prova, e é a prova
funcional que faltava: `GET /internal/folders/tree` responde **200** para o tenant convergido
(`TenantRootConvergenceMigrationIT.TC-04`) e para o tenant criado por `CompanyService.create` +
primeiro admin onboardado (`CompanyRootProvisioningIT.TC-05`) — o caminho HTTP exato que o browser
usa, com o filtro de verdade e o `RootAccessStateReader` de verdade. **H3 continua pendente** para
confirmação visual, agora **sem** o passo adaptado de antes.

---

# ✅ RODADA 2 — P0 **FECHADO** (developer-engineer, 2026-09-27)

> Fecha o **follow-up de produto** que a rodada 1 deixou registrado como ⚠️ P1 residual, e os
> achados 🟡-1..🟡-6 do review. Baseline desta rodada: **1447** testes (864 surefire + 583
> failsafe, medidos do XML da rodada 1).

## Por que a rodada 1 não tinha fechado o P0

A rodada 1 provou o provimento da **raiz** (classe (c), primeira metade). A **segunda metade da
mesma classe** continuava aberta e é a que produzia o sintoma: o tenant nascia **com** raiz e
**sem** `MANAGE`, caindo em `noValidManage` → **503 permanente**. Quem fecha a ACL é o passo
seguinte (onboarding do primeiro `COMPANY_ADMIN`), e esse passo não tinha provedor de grant:
`grep` de `rootGrantSeeder` em produção tinha **um** caller (`RegistrationServiceImpl:106`), e
`createDirect`/`createDirectMember` (`identity/impl/.../CompanyUserServiceImpl.java:213` e `:277`)
não semeavam nada. A IT `TC-05` só obtinha 200 porque chamava `rootGrantSeeder.seedRoot(...)` **à
mão** — quando o teste precisa do conserto manual, a produção não tem o passo.

## Conserto — evento de domínio `TenantAdminAssigned`

Escolha: **evento de domínio síncrono** (doutrina do `AGENTS.md`: `identity` não conhece ACL;
`access-control` consome). Publicação via `ApplicationEventPublisher` + `@EventListener` simples ⇒
entrega **na thread do produtor, dentro da transação do produtor**.

| # | Peça | Arquivo |
|---|---|---|
| 1 | Evento `TenantAdminAssigned(companyId, companyUserId, by)` — payload só ids, `idempotencyKey() = {companyUserId}:tenant-admin:v1` | `identity/api` · `events/TenantAdminAssigned.java` |
| 2 | Publicado ao fim de `createDirect`/`createDirectMember`, **só** quando o papel concedido é `COMPANY_ADMIN` | `identity/impl` · `CompanyUserServiceImpl` (`:213`, `:277`, helper `publishTenantAdminAssignedIfNeeded`) |
| 3 | Consumidor: `processOnce('acl-root-bootstrap', …)` → `rootGrantSeeder.seedRoot(companyId, companyUserId)` | `access-control/impl` · `listener/TenantAdminRootGrantListener.java` |

Propriedades garantidas por construção:

- **Nenhum caminho de escrita de raiz novo**: o consumidor chama o `RootGrantSeeder` já existente,
  que delega ao `RootFolderWriter` (dono único do SQL). `RootFolderWriter` segue sendo o único.
- **Não há janela 503**: publicação síncrona ⇒ a associação, o link de papel, a linha de
  `processed_event` e a ACL da raiz commitam juntos. Se a semeadura falhar, o erro é registrado e
  **repropagado** (fail-closed) e a associação é revertida — nunca um tenant com admin e Drive
  quebrado.
- **Idempotência**: `processed_event(consumer, idempotency_key)` na mesma transação do efeito
  (mesmo mecanismo de B6.3, consumidor `acl-root-bootstrap`); reentrega é no-op.
- **Nada de grant para sujeito não-admin**: o evento só é publicado com `COMPANY_ADMIN` no conjunto
  concedido; `COMPANY_MEMBER` puro não gera evento, nem grant (IT `TC-10`).

## 🔴-1 — RED/GREEN

| Teste | RED | GREEN |
|---|---|---|
| `CompanyRootProvisioningIT.TC-08` `whenTenantAdminIsOnboardedViaHttp_thenDriveAnswersWithoutManualSeedRoot` (**caminho HTTP real**: `POST /internal/company-users` com token `PLATFORM_ADMIN`, depois `GET /internal/folders/tree` com o token do admin novo) | ❌ `503` (`noValidManage`) — nenhum `seedRoot` em produção | ✅ `201` + `200`, 1 grant `level=4`, `grant_origin='ROOT_SEEDER'`, 1 linha `processed_event` |
| `CompanyRootProvisioningIT.TC-09` `…ViaCreateDirect_…` (serviço, sem endpoint HTTP) | ❌ | ✅ `200` |
| `CompanyRootProvisioningIT.TC-05` — **não removido**: deixou de chamar `seedRoot` à mão e passou a usar o caminho de produção (`createDirectMember`); o caso continua provando "Drive responde em vez de 503" e agora sem passo manual | — | ✅ |
| `CompanyRootProvisioningIT.TC-10` `whenOnlyNonAdminMemberIsOnboarded_thenNoRootGrantIsSeeded` (negativo anti-vazamento) | ❌ | ✅ 0 grants, 0 `processed_event` |
| `TenantAdminAssignedTest` (5) · `TenantAdminRootGrantListenerTest` (6) · `CompanyUserServiceImplTest` (+5) | ❌ `cannot find symbol: TenantAdminAssigned` | ✅ |
| `TenantAdminRootGrantListenerTest.whenSeedFails_then…` — falha da semeadura **propaga** (fail-closed, não engole) | ✅ | ✅ |

**Lacuna registrada (🟡-4):** `CompanyRootProvisioningFailureIT` usa `@MockitoBean TenantRootProvisioner`
(porta mockada) — prova a **fronteira de rollback** da criação, **não** que uma falha real do
`RootFolderWriter` desfaz a empresa. O caminho real de escrita está coberto pelo listener
(`TC-09`) e por `TC-06/TC-07`; fechar esta lacuna exige injeção de falha em nível de container
(batch próprio). Declarado no javadoc da classe, não escondido.

**Lacuna residual menor (nova, registrada):** `CompanyUserService.update` pode promover uma
associação existente a `COMPANY_ADMIN` reescrevendo os papéis. Não publica o evento (fora do
escopo desta rodada). O sintoma é estritamente menor que o P0: o tenant já tem ao menos um admin
ativo (`requireNotLastActiveAdmin`), logo o Drive não cai em 503 para o tenant inteiro — o admin
promovido é que fica sem `MANAGE` na raiz. Batch próprio.

**🟡-5 (documentado, não unificado):** `TC-01`/`TC-02` de `CompanyRootProvisioningFailureIT` são
primos: TC-01 pergunta *ausência de todo side effect* (company/folders/node_grant vazios), TC-02
pergunta *propagação da causa* + o invariante pela pergunta do gate (`rootlessTenants()` vazio).
Unificar perderia uma das duas perguntas. Registrado no javadoc da classe; nenhum teste removido.

## 🟡-1 — gate BE-02 honesto

O `@BeforeEach` do gate chama `resetDatabase()` (TRUNCATE de tudo), logo `TenantRootProvisioningGateIT`
**nunca** observa o estado pós-migration puro — justamente o estado da vítima original
(`atlas-demo` de `V20260911001`). O javadoc e o `AGENTS.md` afirmavam uma cobertura que o teste
não tem. Correção:

- **Coberto pelo gate:** tenant *depois* do provimento (criado via `CompanyService.create` ou
  onboardado com admin) — é a rede contra regressão do caminho de criação e do onboarding.
- **Não coberto:** estado pós-seed puro de banco recém-migrado. Agora coberto por
  **`TenantRootConvergenceMigrationIT.TC-07`**, que executa o **script real**
  `db/migration/identity/V20260911001__seed_demo_tenant.sql` (não um stand-in escrito à mão),
  afirma que o tenant nasce **sem** raiz e com a query do gate **não vazia**, roda a convergência e
  afirma a **mesma query do gate vazia** e o Drive em 200. A constante `GATE_QUERY` foi duplicada
  de propósito: compartilhar uma constante entre ITs esconderia drift entre o gate e a coisa que
  ele guarda.
- Javadoc da classe e `AGENTS.md` reescritos para dizer **o que cobre** e **o que não cobre**.

## 🟡-2 — check de falha fechada alinhado ao contrato

O `DO $converge$` de `V20260927001` aceitaria `NOT EXISTS (… level=4 AND subject_everyone=FALSE)`
para **qualquer** sujeito, enquanto o comentário promete "active administrator" — um grant para
sujeito não-admin satisfazia o check e a convergência passaria com a raiz inutilizável. O check
passou a ser **por administrador ativo**: existe administrador ativo do tenant para o qual **não**
existe `node_grant` (mesmo `company_id`/`resource_id`, `subject_user_id = cu.id`, `level=4`,
`subject_everyone=FALSE`) ⇒ `RAISE EXCEPTION TENANT_ROOT_CONVERGENCE_FAILED`.

**Teste que trava isso (`TC-08` `whenOnlyAnotherSubjectHasManage_thenConvergenceFailsClosed`)**:
roda o *prefixo real* da migration (cria a raiz + o grant do admin), **apaga** o grant do
administrador, dá `MANAGE` a um outro sujeito ativo não-admin, e executa o bloco `DO $converge$`
real ⇒ deve levantar. As duas metades saem do **arquivo da migration** (recorte em
`DO $converge$`), nunca de SQL duplicado no teste, e as duas metades compartilham **uma**
transação porque a migration se delimita por `TEMP TABLE … ON COMMIT DROP`.

> **Nota de changelog:** `V20260927001` foi **editada** (não há V26 amending). Justificativa: o
> arquivo está **untracked no git** (`?? backend/document/dbupdate/`) e nunca foi aplicado fora de
> containers efêmeros de teste — nenhum ambiente tem checksum guardado. Se um dia for commitada,
> a regra "nunca editar migration aplicada" volta a valer.

## 🟡-3 — drive-by separado, não revertido

`CompanyServiceImpl.update` ganhou preservação de `status`/`type` (+146..155) na rodada 1, e isso
**não** pertence ao P0. **Reverter foi testado e rejeitado por evidência**, não por conveniência:
`V20260903001__create_company.sql:10` declara `company.status VARCHAR(32) NOT NULL`, e o
`CompanyFormView.vue` faz PATCH sem `status` — reverter reintroduziria escrita `NULL` e
violação de constraint na tela de Companhias. Decisão: **manter o comportamento, separar o
escopo**. O teste que misturava as duas mudanças foi **dividido** em dois casos próprios
(`whenUpdate_withoutStatus_thenPreserveExistingStatus` e `whenUpdate_withoutType_thenPreserveExistingType`,
+1 teste), com javadoc dizendo que **não** faz parte deste bug. Fica registrado como achado
independente para o seu próprio batch.

## 🟡-6 — dump do gate limitado, contagem exata

A query do gate agora tem `LIMIT 50` e a falha usa uma **contagem total exata** separada, com a
mensagem no formato `TENANT_ROOT_MISSING: N company(ies) … -> first 50 of N: [...]`. Em um banco
realmente quebrado o log do CI recebe 50 ofensores e o número verdadeiro, em vez de despejar a
tabela inteira. Trava por `TC-04`
(`whenOffendersExceedTheLimit_thenCountIsExactAndDumpIsBounded`: 57 ofensores ⇒ contagem 57,
dump 50).

## 🔴-2 — gatilho da `TD-ACL-P95-MARGIN` disparado (registro, dívida do orchestrator)

**Não** foi alargado o budget (500ms continua 500ms; timeout 750ms continua 750ms).

| Item | Valor |
|---|---|
| Teste | `AclPerformanceIT.AclProjectionBudgetIT.whenFolderFilter_thenP95IsWithinBudget` |
| Evento | falha numa execução anterior do batch (rodada 1), com `p50=249ms`, `max=587ms` ⇒ **p95 > 500ms** |
| Budget / timeout | p95 ≤ **500ms** / max < **750ms** |
| Protocolo | 5 warmups + **30 runs**, **1000** candidatos, 1 banco (Testcontainers PostgreSQL 16, `max_connections=300`), mesma JVM, depois de `seedFolders(998)` + `seedDocuments(1000)` |
| Gatilho da dívida | literal: *"(a) qualquer p95 > 250ms em qualquer corrida ⇒ dívida"* |
| Medida nesta rodada | `folders.filter` **p50=193ms p95=231ms max=260ms** — não reproduziu. Mesma classe de rodada: `folders.tree` p50=200/p95=247/max=261; `folders.children` 125/162/170; `documents.filter` 58/81/82; `folders.documentsInFolder` 53/63/65 |

**Causa-raiz provável: ambiente, não código — e declarada como não provada.** O p50 da execução que
falhou (249ms) está **acima** do p50 desta rodada (193ms) e o `max` quase dobra (587ms vs 260ms):
a forma é compatível com contenção de host / GC / checkpoint do container, mas **não se sabe se o
banco estava lento**, porque falta a **rodada intra-JVM contra um único banco** (mesmo p95 medido
com e sem pressão de recurso concorrente, ou o mesmo p95 em 2 execuções seguidas na mesma JVM).
Nenhuma dessasilo mede causa; o que existe hoje é uma execução que estourou e uma que não.
**A dívida `TD-ACL-P95-MARGIN` precisa ser reaberta pelo orchestrator** — o gatilho é literal e
disparou; o que falta é o método que atribui causa, não o gatilho.

## Contagens — derivadas dos XML (não de declaração)

`./mvnw clean install -Dintegration.test.skip=false -Pintegration` → **BUILD SUCCESS**, 0 falhas /
0 erros / 0 skips.

| Fonte | Surefire | Failsafe | Total |
|---|---|---|---|
| Baseline declarado | — | — | 1415 |
| Rodada 1 (medido do XML, reconciliado com o review) | 864 | 583 | 1447 |
| **Rodada 2 (medido do XML agora)** | **881** (94 arquivos) | **589** (66 arquivos) | **1470** |
| **Delta da rodada 2** | **+17** | **+6** | **+23** |

Reconciliação pedida no review: o review mediu **864 surefire / 583 failsafe** (= 1447) contra os
**866/581** declarados no texto; o total batia, a divisão não. A leitura canônica é a dos **XML**,
e o total da rodada 1 (1447) confere com o baseline declarado + 32.

Delta de +23 conferido caso a caso, sem teste removido:
`TenantAdminAssignedTest` +5 · `TenantAdminRootGrantListenerTest` +6 · `CompanyUserServiceImplTest` +5 ·
`CompanyServiceImplTest` +1 (divisão) · `CompanyRootProvisioningIT` +3 (TC-08/09/10) ·
`TenantRootProvisioningGateIT` +1 (TC-04) · `TenantRootConvergenceMigrationIT` +2 (TC-07/TC-08).

## Estado do P0

**Fechado**, com as **duas classes de origem** e o evento como peça do conserto:

| Classe | Origem | Fechada por |
|---|---|---|
| (a) semente posterior ao backfill | `V20260910006` roda antes de `V20260911001` ⇒ `atlas-demo` sem raiz | **BE-01** (convergência, `V20260927001`) + IT do script real (`TC-07`) |
| (c) criação por API sem provimento — **raiz** | `CompanyServiceImpl.create` não semeava nada | **BE-04** (`TenantRootProvisioner`, mesmo `RootFolderWriter`) |
| (c) criação por API sem provimento — **`MANAGE`** | `createDirect`/`createDirectMember` sem seeding ⇒ `noValidManage` (503) | **`TenantAdminAssigned` + `TenantAdminRootGrantListener`** (esta rodada) |

O sintoma de produto (tenant criado por `POST /internal/companies` + primeiro admin ⇒ Drive 503
permanente) está fechado no caminho HTTP, provado por `TC-08`. A raiz continua **imutável**
(`RootClosedIT` verde): convergência e provimento, nunca auto-cura em runtime.

**Pendências que permanecem (registradas, não escondidas):** a lacuna de injeção de falha real do
`RootFolderWriter` (🟡-4); a atribuição de causa do evento de performance (🔴-2); `FE-01` (copy
próprio do 503 na UI) segue não implementado; H3 (wipe + 12 passos no browser) segue **pendente de
execução** pelo orchestrator/QA — a prova funcional existente é a IT no caminho HTTP, não o browser.
A promoção de papel por `update`, registrada aqui como pendência da rodada 2, **foi fechada na
rodada 3** (abaixo).

---

# ✅ RODADA 3 — os **4** caminhos de promoção a administrador (developer-engineer, 2026-09-27)

> Fecha o último ponto aberto da invariante. Baseline: **1470** (881 surefire + 589 failsafe, medidos do XML
> da rodada 2). Resultado: **1481** (887 + 594), 0/0/0, nenhum teste removido.

## A invariante, agora escrita por inteiro

> **Um tenant com um `COMPANY_ADMIN` ATIVO tem a raiz utilizável** — `folders.code='ROOT'` fechada
> e `MANAGE` (`level=4`, `subject_everyone=FALSE`, `grant_origin='ROOT_SEEDER'`) para cada
> administrador ativo.

Essa frase é **uma** afirmação sobre o **estado resultante**, não sobre o ponto de entrada. A rodada 2
a implementou para dois dos quatro caminhos que podem produzir `COMPANY_ADMIN` ATIVO e, ao fazer
isso, registrou — corretamente — a promoção por `update` como pendência. Esta rodada fecha os quatro
e, com isso, a lacuna de classe some: não existe mais nenhuma transição de estado na API capaz de
deixar a invariante quebrada.

## Por que faltavam dois (a rodada 2 Announcement Point era estreito demais)

`publishTenantAdminAssignedIfNeeded` estava ligado a `createDirect` e `createDirectMember`. O evento,
porém, é sobre **estado**, e existem **quatro** operações que deixam uma membership `COMPANY_ADMIN` +
`ACTIVE`, todas com endpoint HTTP público:

| # | Caminho | Endpoint | Estado alcançado | Produtor (rondas 1-2) | Produtor (ronda 3) |
|---|---|---|---|---|---|
| 1 | `createDirect` | — (usado pelo `POST /internal/registrations`) | admin + ACTIVE, memberships nova | ✅ Announcement | ✅ mesmo helper |
| 2 | `createDirectMember` | `POST /internal/company-users` | admin + ACTIVE, membership nova | ✅ Announcement | ✅ mesmo helper |
| 3 | `invite` + **`accept`** | `POST /internal/company-users/invite` + `/accept` | admin link escrito no invite, membership **ativada** no `accept` | ❌ **nenhum** | ✅ mesmo helper |
| 4 | **`update`** (promoção) | `PUT /internal/company-users/{id}` | admin + ACTIVE, **roles reescritos** (revogação + concessão) | ❌ **nenhum** | ✅ mesmo helper |

### (a) `accept` — por desenho, o caminho do *primeiro* administrador

`checkInviteAccess` (`CompanyUserServiceImpl:670-688`) existe **exclusivamente** para o caso "primeiro
admin de um tenant sem admin": `if (activeAdmins > 0) throw ...` ⇒ só passa quando o tenant **não**
tem admin. Logo o invite gravado é justamente o role link `COMPANY_ADMIN` que o `accept` transforma
em membership `ACTIVE` — e o `accept` (`POST /internal/company-users/accept`, **público**, sem
`CompanyContext`) não publicava nada:

```
POST /internal/companies
POST /internal/company-users/invite  {COMPANY_ADMIN}
POST /internal/company-users/accept
GET  /internal/folders/tree   → 503 ROOT_REPAIR_REQUIRED (noValidManage), para sempre
```

Correção: `accept` publica pelo **mesmo** helper quando a membership resolvida tem `COMPANY_ADMIN`
ativo. O helper não chama `checkTenantAccess`, o que é seguro justamente porque `accept` é público
e não tem `CompanyContext` — ele lê o tenant **da própria membership**, nunca do contexto. O
`by` do evento é o `invited_by` gravado no invite (mesmo ator dos outros dois produtores). Membership
de tenant que **já** tem admin semeado é no-op, porque a chave `processed_event` é por
`companyUserId` (`{companyUserId}:tenant-admin:v1`).

### (b) `update` — a lacuna declarada não era "estritamente menor"

`update` (`:371-386` → agora `:375-402`) reescreve os roles via `deleteByCompanyUserId` + inserts:
promover é **revogação + concessão**. `requireNotLastActiveAdmin` só protege "já era admin e deixa de
ser"; **promover** não-admin → admin passava sem evento, com o mesmo 503 permanente para o tenant
inteiro (mesma gravidade, um passo a mais). A caracterização "sintoma estritamente menor" da rodada 2
**estava errada** e é retirada.

Correção: publica quando a **união** (roles antigos ∪ novos) contiver `COMPANY_ADMIN` **e** a
membership estiver `ACTIVE`. A união — e não só "os novos" — é o que faz o rebaixamento ser
inofensivo: o consumidor reconhece a chave e não regranta. Idsem: reativação **não** precisa de
regrant, porque `MembershipGrantRevocationListener` mantém a linha de grant **dormente** por design e
o `AclGate` relê o status da membership; a re-promoção do mesmo `companyUserId` cai no
`processed_event` e é no-op, o que é exatamente o que `TC-14` prova.

### Um helper só, de propósito

O Announcement Point é **um** método privado, com o predicado completo (`ACTIVE` + `COMPANY_ADMIN`)
dentro dele, e não quatro chamadas-site com quatro predicados. O custo de um quinto produtor que
esqueça o evento é o mesmo P0; o custo de procurar o quarto foi o que a rodada 2 pagou.

## 🟡-1 — `Propagation.MANDATORY` no consumidor

`TenantAdminRootGrantListener` usava `REQUIRED`, que **inicia** transação se não houver. Um caller
futuro que publicasse fora de transação commitaria o `processed_event` + o efeito da ACL enquanto a
membership do produtor **não** commitava — split-brain, e o `processed_event` marcaria "processado"
para uma membership que nunca existiu, de modo que uma entrega posterior correta seria pulada e o
Drive ficaria 503 para sempre. Hoje não há tal caller, mas essa é a **única** precondição de
segurança do desenho, e uma precondição que só se manifesta depois do próximo commit não é uma
precondição.

Agora é `MANDATORY` (falha alto e cedo) + javadoc que diz que a precondição é a **transação do
produtor**, não a do listener. `TC-16` prova o comportamento: publicar fora de transação ⇒
`IllegalTransactionStateException` na cadeia de causas, **0** linhas em `processed_event`, **0**
grants. E o RED desse teste é instrutivo: com `REQUIRED` o listener abria a própria transação e
chegava a **tentar semear** (o `DomainException` do RED vinha dali, não da ausência de transação) —
o teste não falha por acidente, falha porque a janela split-brain estava mesmo aberta.

## 🟢-1 — evento malformado não passa mais sem rastro

`TenantAdminRootGrantListener:52-54` fazia `return` **sem log** quando `companyId`/`companyUserId`
era nulo: um evento malformado entraria pelo `ApplicationEventPublisher` e sumiria, sem nenhuma
evidência de que o Announcement Point foi acionado com payload incompleto. Agora há um
`log.warn` de uma linha com `action=malformed-event` e o `eventId` (id, sem PII).

## 🟢-2 — predicado duplicado colapsado na migration

`V20260927001:81-113` tinha o predicado de "administrador ativo do tenant" **duas vezes**: um
`EXISTS` externo e o mesmo conjunto como `EXISTS` interno com `NOT EXISTS` de grant. O segundo
implica o primeiro (se existe um administrador ativo sem `MANAGE`, então existe administrador ativo),
logo o externo era redundante. Colapsado em um só, com o porquê no comentário. O bloco `DO $converge$`
continua delimitado pelos mesmos marcadores, que é o que `TenantRootConvergenceMigrationIT.TC-08`
recorta do arquivo real.

## 🔴-1 — RED/GREEN

| Teste | RED | GREEN |
|---|---|---|
| `CompanyRootProvisioningIT.TC-11` `whenTenantAdminIsOnboardedViaInviteAndAccept_thenDriveAnswersWithoutManualSeedRoot` (**cadeia HTTP**: `invite{COMPANY_ADMIN}` + `accept` + `GET /internal/folders/tree`) | ❌ `expected: 1 but was: 0` (nenhum grant; `noValidManage`) | ✅ 200, `grant_origin='ROOT_SEEDER'`, exatamente 1 `processed_event` |
| `CompanyRootProvisioningIT.TC-12` `whenTenantMemberIsPromotedToAdminViaUpdate_thenDriveAnswersWithoutManualSeedRoot` (**cadeia HTTP**: `POST /internal/company-users{COMPANY_MEMBER}` + `PUT ...{id}{COMPANY_ADMIN}` + tree) | ❌ `expected: 1 but was: 0` | ✅ 200, `ROOT_SEEDER`, 1 `processed_event` |
| `CompanyRootProvisioningIT.TC-13` `whenInviteOfNonAdminIsAccepted_thenNoRootGrantIsSeeded` (**negativo obrigatório**) | ✅ já verde (guarda contra regressão) | ✅ 0 grant, 0 `processed_event` |
| `CompanyRootProvisioningIT.TC-14` `whenAdminIsDemotedAndPromotedAgain_thenNoAdditionalRootGrantIsSeeded` (**negativo do `update`**: rebaixar e re-promover) | ✅ já verde | ✅ `processed_event` e grants **inalterados** (2 e 2) |
| `TenantAdminRootGrantTransactionIT.TC-16` `whenTenantAdminAssignedIsPublishedOutsideATransaction_thenItFailsAndNothingIsRecorded` | ❌ `DomainException` (o listener abriu tx própria e tentou semear) | ✅ `IllegalTransactionStateException`, 0 `processed_event`, 0 grants |
| `CompanyUserServiceImplTest.whenAcceptInviteOfCompanyAdmin_thenPublishTenantAdminAssigned` | ❌ `Wanted but not invoked: publisher.publishEvent` | ✅ |
| `…whenAcceptInviteWithoutCompanyAdmin_thenNoTenantAdminAssignedPublished` | ❌ `UnnecessaryStubbing` (`accept` nem resolvia roles) | ✅ 0 publicação |
| `…whenAcceptInviteFails_thenNoTenantAdminAssignedPublished` | ❌ idem | ✅ `UserNotFoundException`, 0 publicação |
| `…whenUpdatePromotesToCompanyAdmin_thenPublishTenantAdminAssigned` | ❌ `Wanted but not invoked` | ✅ |
| `…whenUpdateKeepsNonAdminRoles_thenNoTenantAdminAssignedPublished` | ✅ já verde | ✅ 0 publicação |
| `…whenUpdateRenamesAnExistingAdminWithoutTouchingRoles_thenNoTenantAdminAssignedPublished` | ✅ já verde | ✅ 0 publicação e `deleteByCompanyUserId` nunca chamado |

**Desvio honesto em `TC-11`/`TC-13`** (não é passo manual de reparo): o invite é emitido por
`CompanyUserService.invite` — o método que o controller delega — porque
`POST /internal/company-users/invite` responde 201 com um DTO que **deliberadamente não carrega o
token bruto** (um token não deve viajar no corpo de resposta). Tudo que produz o sintoma — accept,
semeadura, leitura do Drive — vai pelo endpoint HTTP real, e não há `seedRoot` em lugar nenhum do
teste.

**`TC-14` precisa de dois administradores** porque `requireNotLastActiveAdmin` recusa rebaixar o
último administrador ativo: é regra de negócio correta e o teste não a combate.

## Contagens — derivadas dos XML

`./mvnw clean install -Dintegration.test.skip=false -Pintegration` → **BUILD SUCCESS**, 0 falhas /
0 erros / 0 skips.

| Fonte | Surefire | Failsafe | Total |
|---|---|---|---|
| Referência (rodada 2) | 881 (94 arquivos) | 589 (66 arquivos) | 1470 |
| **Rodada 3 (medido do XML agora)** | **887** (94 arquivos) | **594** (67 arquivos) | **1481** |
| **Delta** | **+6** | **+5** | **+11** |

Delta conferido caso a caso, sem teste removido: `CompanyUserServiceImplTest` **+6**;
`CompanyRootProvisioningIT` **+4** (TC-11/12/13/14) · `TenantAdminRootGrantTransactionIT` **+1**
(TC-16, arquivo novo). Nenhum `@Disabled`, `@Ignore`, `assumeTrue` ou `deleteAll()` introduzido.

## Decisão de produto registrada

> **A criação por API sempre semeia; a promoção de administrador sempre converge.**

- **Criação** (`POST /internal/companies`, `POST /internal/registrations`, seed): a raiz é
  provida na mesma transação da criação (BE-04) e todo tenant sem raiz é reparado pela convergência
  (BE-01). Nenhum tenant nasce morto, por nenhum caminho.
- **Promoção a administrador** (`createDirect`, `createDirectMember`, `invite`+`accept`, `update`):
  converge para "admin ativo ⇒ raiz utilizável" **no mesmo instante**, na transação do produtor, sem
  janela e sem passo manual. Reentrant e idempotente por `companyUserId`; rebaixar/re-promover não
  regranta.
- **O que continua fechado:** a raiz é **imutável**. `RootClosed` não foi tocado — `RootClosedIT`
  verde. Se um tenant ficar sem raiz por qualquer outra causa (remoção manual, corrupção), a
  resposta continua sendo **503 `ROOT_REPAIR_REQUIRED` com reparo humano auditado**, não auto-cura.
  Convergência de ACL na promoção é *provisioning* de um estado que a promoção criou; não é
  auto-cura de um estado que alguém quebrou.

## H4 — avaliação contínua (desta rodada)

| Área | Veredito |
|---|---|
| **Regras de negócio** | ✅ invariante escrita inteira e com teste por caminho; ✅ `checkInviteAccess` **não** foi tocada (é a regra que torna `accept` o caminho do primeiro admin); ✅ `requireNotLastActiveAdmin` **não** foi afrouxada — mudou só o retorno (a união), não o `throw` |
| **Lógica** | ✅ **um** Announcement Point, não quatro; ✅ sem SQL novo, sem caminho de escrita de raiz novo (`RootFolderWriter` segue dono único; o consumidor chama o `RootGrantSeeder` existente); ✅ uma query a menos em `update` (`hasRoleCode` deixou de ser lido duas vezes); ✅ nenhum N+1 novo |
| **Performance** | ✅ `accept` ganha 2 queries (role links + roles) **por invite aceito**, não por request; ✅ nada no caminho de leitura (`tree`/`filter`) |
| **Segurança** | ✅ evento carrega só ids; `by` = `invited_by` já persistido, sem PII; ✅ `accept` continua público e o helper **não** introduz `checkTenantAccess` (nenhum contexto de tenant é exigido de um endpoint público); ✅ `MANDATORY` fecha a janela split-brain; ✅ `log.warn` sem PII; ✅ nenhum grant `EVERYONE`; `grant_origin` continua `ROOT_SEEDER` |
| **Frontend** | ➖ nenhuma mudança (escopo proibido). `FE-01` (copy do 503) segue não implementado |

## Brain

`brain_store` segue **não** executado: MCP responde **HTTP 410**. Lição da rodada 3 acrescentada em
`brain-pending.md`, no mesmo diretório, sem retry em loop.

## H3 — não re-executado (obrigação de fase, não deste bug)

Esta rodada é backend puro. A prova funcional é a IT no caminho HTTP (`GET /internal/folders/tree`
= 200 nas quatro cadeias, com filtro e `RootAccessStateReader` reais). O **H3 de browser** (wipe +
12 passos) continua **pendente de execução** pelo orchestrator/QA, agora sem o passo adaptado de
antes — nenhuma das 4 cadeias exige passo manual. Nenhum processo `:8080`/`:5173` foi iniciado
nesta rodada; cleanup por `lsof -ti :PORT` → PID, sem `pkill -f`.

