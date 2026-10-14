# P9 / B9.1 — Bundle & Artifact Manifest

> Feature: `acl-secure-by-default` · Batch: **B9.1** (Release/Bundle)
> Microtasks: `MT-B9.1-01` (inventário code/migrations/config/tests/frontend),
> `MT-B9.1-02` (checksums/versions/ordem), `MT-B9.1-03` (no placeholder / no
> phase-only path), `MT-B9.1-04` (arquivar bundle manifest + version evidence).
> Owner: developer-engineer · Date: 2026-10-14 · Scope: inventário/manifesto.
>
> **ZERO alteração de código de produção, migration aplicada, config de runtime
> ou frontend.** Nenhum stage, commit ou descarte. Nenhum deploy. D0–D4 não
> executados. Flag `atlas.acl.enforcement.enabled` intacta.

---

## 1. Estado do repositório no momento do inventário

| Campo | Valor |
|---|---|
| Branch | `master` |
| `git rev-parse HEAD` | `35281d8ba7e72ab858f7263eb9447b4b9ec13d9a` |
| Short SHA | `35281d8` |
| HEAD commit | `2026-10-01 18:25:52 -0300 · test(global-row): sonda de by-slug agora alcanca a guarda; PLATFORM_SUPPORT pinado` |
| Working tree | **DIRTY** — 161 entradas (`git status --porcelain=v1`) |
| Maven `revision` | `1.0.0-SNAPSHOT` (`backend/.mvn/maven.config`) |

### Composição da sujeira (fora de `evidence/p9`)

| Tipo | Entradas | Onde |
|---|---|---|
| `M` modificado | 44 | `.agents/*` (agents/rules), `opencode.json`, `harness.config.json`, `workflow-state.json`, backend identity (7 prod + 1 test) + 5 ITs de bootstrap |
| `D` deletado | 56 | `.agents/agents/bkp/*` (árvore de backups) |
| `??` untracked | 60 | `.agents/*` (178 arquivos), `.spec/*`, `opencode.bak`, **35 no backend** |

> **ADVERTÊNCIA (não maquiada):** a sujeira pertence aos ciclos em andamento
> `acl-global-row-scope` e `acl-root-admin-carrier-invariant`. O "release
> candidate" **inclui** esse código não-commitado. Nada foi commitado, staged ou
> descartado nesta batch.
>
> **`access-control/` e `document/` (módulos-foco do ACL bundle) NÃO têm
> alteração não-commitada.** Toda a sujeira backend concentra-se em
> `identity/` + testes do `bootstrap/`.

### Backend produzido pelos ciclos em andamento (incluído no bundle)

Produção (7 modificados + 23 untracked) e testes (8 untracked) em `identity/`,
mais 3 migrations identity untracked e 5 ITs bootstrap. Destaque para as 3
migrations — ver §4.

---

## 2. Código — reator Maven completo

- **Coordenadas:** `br.com.fusionlf.atlas.ecm:*:1.0.0-SNAPSHOT`.
- **Parent BOM:** `dependencies` (Spring Boot 4.1.1 parent, Java 21).
- **Módulos no reator:** `dependencies, commons, identity, company, organization,
  metadata, document, access-control, security, registration, bootstrap`.
- **Ordem de build observada no H1:** **49 entradas** de reator (poms agregadores
  + jars), terminando em `Atlas ECM Bootstrap`.
- **Artefatos executáveis:** só `atlas-ecm-bootstrap` — `packaging=jar`,
  `spring-boot-maven-plugin` (único jar executável do bundle).
- **Contagem de fontes:** 452 `.java` main · 213 `.java` test · 90 `*IT.java`.

Módulos `*-dbupdate`: `company, identity, organization, metadata, document,
access-control` — todos dependência direta do `bootstrap` (prova de bundle
único; ver `version-and-order.md` §6).

---

## 3. Config / runtime

| Artefato | sha256 | Papel |
|---|---|---|
| `backend/bootstrap/src/main/resources/application.properties` | `d8a2fc48472c00715e1697d14e3e499353221fdf1dc1e252a757dac29ab2ab0d` | 6 locations Flyway, `ddl-auto=none`, `baseline-on-migrate=false`, flag `atlas.acl.enforcement.enabled=${ATLAS_ACL_ENFORCEMENT_ENABLED:true}` |
| `backend/pom.xml` | `49109c3780bc2f2bfffc486817a646cbf26ecdf2738f3c0354608635fb2ab96f` | reator, surefire `**/*Test*.java`, perfil `integration` (failsafe `**/*IT.java`) |
| `backend/dependencies/pom.xml` | `9ab3e513fcb7267543dc139dc002a76a8cfd24a5806a1fdbb13d76ad3c457057` | BOM Spring Boot 4.1.1 / Java 21 |
| `backend/bootstrap/pom.xml` | `3fb784fe837b93a6f6d8ac408fffb874867c072618c824ea735afc8a15689df1` | agrega todos os `*-dbupdate` |
| `opencode.json` | `0d9cbf15b4a1c7bfd0353e7937e0c5d6681982a88bf47f58e8cb85debabae4cc` | agentes/harness |
| `harness.config.json` | `af4c8fac513d71f8b7ecf36bf5d52053f98e014052e182b1f1d9806b4705c924` | comandos/portas/evidência |
| `backend/scripts/count-tests.py` | `57ab34e79a671eced474c9f686755944e6593fd600fca70cdf330e60bbc61ac2` | método de contagem por XML |
| `docker/docker-compose-postgresql.yml` | `495f2e7399a1af67e16f4ad67a851fbbbc17936947b84af14c08f9670fe72cb3` | Postgres dev/H3 (não usado pelo IT) |

`@Profile` no backend: **nenhum**. Perfis Maven: **apenas `integration`** (teste).

---

## 4. Migrations — 30 arquivos, 6 locations, checksums

`spring.flyway.locations` cobre, nesta ordem:
`company, identity, organization, metadata, document, access-control`.

> **Discrepância declarada (fail-loud):** SPEC/TASKS/workflow-state registram o
> baseline "**25 migrations aplicadas** (2026-09-27)". A contagem real de
> arquivos de migration **nunca foi 25**: no commit E1 (`200dbf1`, B1–B8.3) o
> repositório já tinha **27** `V*.sql`, e o HEAD `35281d8` mantém **27**. A
> árvore atual soma **+3 untracked** (`identity/V20261010001`, `...02`,
> `...V20261012001`) → **30**. O "25" é, portanto, contagem de
> `flyway_schema_history` de um banco específico (2 arquivos do repo não
> aplicados àquele banco), não o tamanho do bundle. Não é artefato ausente: é o
> bundle real do RC adiante do baseline declarado. O H1 (Testcontainers) aplica
> **todas as 30** a frio — prova de aplicabilidade (§7).

| # | Migration | sha256 |
|---|---|---|
| 1 | `company/V20260903001__create_company.sql` | `7dc1743c8ac6826bd504883328e6c9027b187c2a05b4c6bb3028e45b6199165f` |
| 2 | `company/V20260905001__add_plan_column.sql` | `a68e6b85d01fb97dd3db7187d9f33f8976218fff9c697ad3eea1bb73b43a3660` |
| 3 | `identity/V20260903002__create_identity.sql` | `21ce222c369819b3e6184228617b1df051408b5ffef8d3b4bb4d31f8a87a1eb3` |
| 4 | `identity/V20260905002__add_missing_columns.sql` | `aaf3a2a62f1d2f672f6f7ecc46581b57ebecd5c4f2cc50facd86f4286f5a3c72` |
| 5 | `identity/V20260906001__seed_platform_admin.sql` | `c152da0a3e6921404795742af8a6334a1d1846ba3add6dd058881508665f369b` |
| 6 | `identity/V20260907001__add_must_change_password.sql` | `892a695ddea5110233dd31289d415e5dd0aee86139fcd2f1501d871fe98482c0` |
| 7 | `organization/V20260909001__create_organization.sql` | `ec68bb2f9eda14b2424056cdf48e2e8f9b9d49c8343be404f30780f3f93f1945` |
| 8 | `organization/V20260910001__add_group_type.sql` | `fc9c06f4d5b61aaa8cef3909c1129417f344f2a36078b8eb8f39597451f43583` |
| 9 | `metadata/V20260910002__create_metadata.sql` | `91918d150b98e904e123b1f288bc1e093b660c97770b733ebb6d85f8aa288d79` |
| 10 | `document/V20260910003__create_document.sql` | `4873529278c96a326340cfe30013b9b9e1f20a4d0664020c0cc856cb02e51231` |
| 11 | `document/V20260910004__fix_contents_default.sql` | `c42b063ec081eeee45b18da5bc96a5ed9c6533d724c2f01e7851bfc94cd5c23e` |
| 12 | `document/V20260910005__create_folders.sql` | `c9400fa610ba4994b2d4ad4947e3333bb27d10d10dc3d929965f92392f95a8dc` |
| 13 | `document/V20260910006__document_parent.sql` | `04814a14df2b4b3cb328b3bdc58bd6c0397f16de15169ee1b9ec4f23a8ece38c` |
| 14 | `identity/V20260911001__seed_demo_tenant.sql` | `dedadd10eddabd99db4594c8f50c559e0ff049b40be07d91f41a0c8a17a5ac1d` |
| 15 | `access-control/V20260912001__create_access_control.sql` | `345ec74fbfa93eb6bd5bc6c1988eb29c551f2e3a0eb6eb410d2ecf57d7d8575c` |
| 16 | `document/V20260912002__inherit_permissions.sql` | `995ce96f5777bbd1ffdcebd44f9e0a271e70f42724bc4d6f031521f1a401e815` |
| 17 | `access-control/V20260912006__backfill_root_grants.sql` | `ec88fe3a2f1928d326dc08e900eeed357bd4c5838000737b14af8c87b2320f34` |
| 18 | `access-control/V20260912007__processed_event.sql` | `345c600ab5f70833b2d4b0795beb58e3ae37d1ccae4e045fdddefbba622fa13a` |
| 19 | `identity/V20260912008__strict_platform_isolation_demo_seed.sql` | `82a2ac0c71cfcf5e503d369a6b95f9d8f14c060d5ff62e9d79d7ca21dfbe72af` |
| 20 | **`access-control/V20260924001__acl_provenance_manifest.sql`** (ACL-PROC) | `dfd45c8a3fc2f001d5dee6185cbe115619bd9d37685398b85b1069fa82e86861` |
| 21 | **`access-control/V20260924002__create_acl_audit.sql`** (ACL-AUDIT) | `144e39b15e44933c70a4f34e456f2a0d7c30a8281bdc2c94e4b5a051f5e26918` |
| 22 | **`document/V20260924003__normalize_doc_roots.sql`** (DOC-ROOT) | `16955b74c86c3de7798ba747c0472a73973693b2b36db3828334521bf263c151` |
| 23 | **`access-control/V20260924004__acl_seed_reversal.sql`** (ACL-REV) | `585dba211df20bf3959ff77416313c644744fa190e5727150c916e0a4136e260` |
| 24 | `identity/V20260925001__company_user_company_id_id_unique.sql` | `a7b68bf5ae6b7dc50b163687e29e7b5d2be691e72cf1fa931648ae9596e471c9` |
| 25 | `access-control/V20260926001__acl_resolution_snapshot.sql` | `51bdb136263501fbb81b28fe09e9c6652772e9942fd665a0d9bde1828cf72263` |
| 26 | `document/V20260927001__converge_tenant_roots.sql` | `d0ff0cd3a07aa2bdc0b6001ae7bb0b0c997784cee35826ed15668b3bd6af3f89` |
| 27 | `document/V20260928001__folder_personal_owner.sql` | `196e0a165b130749f8567ced71b8acd001ae903a70fdb10452b3d2e55b9ea918` |
| 28 | `identity/V20261010001__company_user_suspension_source.sql` *(untracked)* | `27bb4e62149af4b6b1e15040c6437b2ba330b122e7bfa538e5eb7a00b09e305b` |
| 29 | `identity/V20261010002__identity_global_block_audit.sql` *(untracked)* | `e7df8e262e0524e135ea9abcdd557a68e376ba5166582019df86954514e1f415` |
| 30 | `identity/V20261012001__company_user_suspension_provenance_check.sql` *(untracked)* | `e89f2e20fa5f573b95eec1ea5b56c97667ac52ee876fb44483b3c8bd2766ead0` |

Ordem, ownership e ausência de placeholder/fase-única: **`version-and-order.md`**.

---

## 5. Testes — inventário do bundle

| Camada | Arquivos | Testes | Falhas/Erros/Skips | Fonte |
|---|---|---|---|---|
| Backend surefire (unit) | 112 XML | 1050 | 0/0/0 | H1 |
| Backend failsafe (IT) | 89 XML | 761 | 0/0/0 | H1 |
| **Backend total** | **201 classes** | **1811** | **0/0/0** | `count-tests.py` |
| Frontend (vitest/happy-dom) | 100 spec | 918 | 0 falhas | `npm run test:run` |

- **Sem skip silencioso:** `@Disabled`/`@Ignore`/`assumeTrue`/`Assumptions.*` no
  backend → **0**. `.skip()/.todo()/xit()/xdescribe()` no frontend → **0**.
- Crypto do RC: `AclAudit*`, `AclChain*`, `NodeGrant*`, `AclPerformanceIT`,
  `NoReadAccessIT`, `AntiOracleResponseIT`, `EveryOneOptInIT`,
  `EveryoneAuditRollbackIT`, `TenantIsolationACLIT`, `AclNPlusOneIT` verdes.

---

## 6. Frontend — artefatos

| Artefato | Valor |
|---|---|
| `frontend/package.json` | `atlas-ecm-frontend@0.1.0`, sha256 `8ec1376839cac600a38157f2dfb96572f5318bdee341191189d9b2461aafb2e4` |
| `frontend/package-lock.json` | sha256 `42495b2180f505ebd3dd7ff930f22bbd43c57444ae2b711b9e0a2fa351bc05d8` |
| `frontend/vite.config.ts` | sha256 `1c8dbbe5800cd5659996b865682155397822461275cf9b6cb4c01b76cf4884c2` |
| `frontend/tsconfig.json` | sha256 `b9dcf15c22209c6c2d3c74d3a18c2eaafd9edfd5b947d8280f718466bb52953d` |
| Build (`npm run build`) | **exit 0** (vue-tsc --noEmit + vite build → `dist/`) |
| Testes (`npm run test:run`) | 100 arquivos · 918 testes · 0 falhas |
| Módulos | acl, auth, company, documents, drive, folders, groups, types, users |
| Módulo ACL | 19 arquivos (3 components `.vue` + 2 composables + service + model + store + 11 specs) |
| Frontend alterado não-commitado | **0** (`git status -- frontend/` → vazio) |

Frontend artifacts **aplicáveis e presentes** (o RC tem painel ACL, B7.3/B8.3).
`npm run lint` permanece não-executável (`eslint` fora de `devDependencies`) —
débito declarado `TD-ACL-B73-01` (P2/P3), não regressão desta batch.

---

## 7. H1 — Contagem por XML (método declarado)

- **Comando (canônico, de `harness.config.json`/AGENTS.md):**
  `mvn clean install -Dintegration.test.skip=false -Pintegration` (a partir de `backend/`, `JAVA_HOME=21.0.8-zulu`).
- **Método:** contagem por **`TEST-*.xml`** (raiz confiável), agregando
  `**/target/surefire-reports` + `**/target/failsafe-reports` via
  `backend/scripts/count-tests.py`. O método por `.txt` é **proibido** aqui:
  `@Nested` (SUREFIRE-3356) subnotifica 5 classes/99 testes — o script
  reconcilia XML×TXT e explica cada divergência por `@Nested`.
- **Resultado:** `TOTAL testes = 1811 | falhas = 0 | erros = 0 | skips = 0`,
  `BUILD SUCCESS`, `Total time: 06:52 min`.
- **Log versionado:**
  `.spec/backend/acl-secure-by-default/evidence/p9/logs/h1-suite-B91-20261014.log`
  (sha256 `e37b918be4b5a8ed14f7a7f4366e3818a9ccd709d520a2fab51ab140d10fcd34`).
- Logs de frontend: `logs/frontend-tests-B91-20261014.log`
  (`709828d72b08e995b0d223d78fe030b6fc8a9619e15a8d2899c4580d2d103e44`),
  `logs/frontend-build-B91-20261014.log`
  (`e2de6a29317cbd41e86d3f105da13f3c295f61ba52982f350525126ff1a09ab1`).

**H2 — débito pré-existente:** **0** falhas/erros/skips antes e depois desta
batch. Nada foi `@Disabled`, `@Ignore`, `assumeTrue`, skip-comentado ou removido.

> Nota de reconciliação: H1 = 1811 > 1481 (baseline B8.3). O crescimento vem dos
> testes novos dos ciclos em andamento (GlobalBlock/Suspension/Recovery), todos
> presentes no bundle. Nenhuma cobertura foi perdida.

---

## 8. Microtasks B9.1

| Microtask | Descrição | Status |
|---|---|---|
| `MT-B9.1-01` | inventariar code/migrations/config/tests/frontend do bundle | ✅ §2–§6 |
| `MT-B9.1-02` | validar checksums/versions/ordem global | ✅ §4 + `version-and-order.md` §2–§4 |
| `MT-B9.1-03` | validar no placeholder / no phase-only deploy | ✅ `version-and-order.md` §5–§6 |
| `MT-B9.1-04` | arquivar bundle manifest + version evidence | ✅ este arquivo + `version-and-order.md` |

> MT-B9.1-01..04 registrados **aqui** (o REPORT). `TASKS.md` não foi alterado
> (não é de propriedade do developer-engineer).

## 9. G9A — Stop gate "bundle manifest completo"

| Requisito G9A | Evidência | Resultado |
|---|---|---|
| Todo artefato obrigatório versionado/hash | §3, §4, §6 | ✅ |
| Ordem `ACL-PROC < ACL-AUDIT < DOC-ROOT < ACL-REV` | §4 + `version-and-order.md` §2 | ✅ |
| Sem placeholder / sem fase-única | `version-and-order.md` §5–§6 | ✅ |
| H1 verde (0 falhas) + método declarado | §7 | ✅ |
| H2 débito = 0 | §7 | ✅ |
| Nada maquiado | §1, §4 (25→30 declarado) | ✅ |

**G9A: COMPLETO.** B9.2 (review/security sign-off) permanece com aprovação
separada — **não iniciada**.
