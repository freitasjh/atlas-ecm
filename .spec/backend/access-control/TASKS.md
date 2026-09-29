# Execution Backlog — E1 `access-control` (ACL de nó + enforcement L1)

## 1. Cabeçalho de rastreabilidade

- **Fonte SPEC**: `.spec/backend/access-control/SPEC.md` (931l; §2 RF/RN, §3, §4 design BC, §5 SQL/fold, §6 contratos P1–P8, §7 L1, §8 integração `document`, §9 frontend, §10 migrations, §11 testes, §12 harness, §13 fases, §15 ratificações 2026-09-16).
- **Fonte PLAN**: `.spec/backend/access-control/PLAN.md` (fases F0–F6, critical path, migrations, riscos, rollout A/B, incrementos I1/I2, release notes).
- **Objetivo**: converter a SPEC ratificada em tickets TDD-ready atômicos, com paths físicos exatos, **BDD de 3 cenários (sucesso + falha + borda)** em todas as tasks, **ordem test-first** (`M1` = teste que falha), matriz de rastreabilidade completa e grafo sem ciclo/órfão. **Sem código `src` nesta fase.**
- **Convenções obrigatórias**: sem Lombok · sem field `@Autowired` (construtor) · sem MapStruct (converter `of()`) · sem `@WebMvcTest` · sem H2 · sem `MockMvcBuilders.standaloneSetup` · sem `repository.deleteAll()` (`DatabaseCleaner.reset()`) · sem Vuetify/PrimeVue (shadcn-vue + Tailwind) · services usam `http` de `@/lib/axios` (**nunca** axios direto em componente) · i18n **zero literal** · `maxPageSize=100` (clamp) · `ddl-auto=none` (Flyway dono do schema) · enums em arquivo próprio · `@HasPermission` em **todo** endpoint `/internal/**` incl. GET.
- **Ratificações incorporadas**: **R6** (MEMBER = `*_READ` no estágio A; `FOLDER_WRITE`/`FOLDER_MOVE`/`DOCUMENT_WRITE` só no estágio B, junto com L2) · **R7** (Release A = L1; Release B = L2 atrás de `atlas.acl.enforcement.enabled=false`) · **D-S1** (GET permissions exige MANAGE) · **D-S2** (último writer vence) · **D-S3** (`EVERYONE→READ` na root preservado) · **D-S4** (`maxPageSize=100`) · **D-S5** (escalada via `GROUP_MANAGE_MEMBERS` = risco aceito no MVP).
- **ADR-015 incorporado (2026-09-17)**: **isolamento estrito da plataforma** — `PLATFORM_*` **não** acessa conteúdo de empresa cliente; ausência de contexto/empresa divergente → **404 uniforme**; batch **ISO (BE-42..BE-45)** no critical path **antes de F1∥F2**; seed de demo em `V20260912008`. Revoga a cláusula de bypass do ADR-012/ADR-013 e a RN-07 vigente.
- **Módulo de IT**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/**` (único ponto que sobe filter chain real + 6 locations Flyway).
- **Unidade de estimativa (A8)**: pontos de esforço em bandas de 1h — `1 = ≤1h` (teto de microtask), `2 = ≤2h`, `3 = ≤3h`, `4 = ≤4h` (teto de task atômica), `5 = >4h` (**não atômico ⇒ deve ser fatieado**). Toda fatia derivada de um `5` tem alvo `≤2h`.
- **Convenção de IDs**: IDs numéricos são **estáveis** (`BE-xx`/`FE-xx`/`VAL-xx`) para preservar a matriz RF/RN→task e as referências do PLAN/SPEC. Novos itens são **append-only** (`BE-37+`); fatias de uma task usam sufixo `a/b` (`BE-08a`, `BE-08b`). A fase é dada pela coluna `Fase`, não pela ordem do ID.
- **Ordem TDD (A9)**: em toda task, `M1` é o **teste que falha** (unit ou IT) antes do código; `M2..Mn` implementam até o teste passar. Tasks puramente de wiring declaram `M1 = verificação que falha` (ex.: `mvn validate`/boot) quando não há teste unitário aplicável.
- **Entrega de eventos (A2)**: eventos de domínio passam a ser entregues **in-process** via `ApplicationEventPublisher` + `@EventListener` (contrato em `BE-37`); os `Noop*EventPublisher` atuais (organization/document/metadata) são substituídos por adapters Spring registrados como bean. Sem isso, a revogação por `MemberRemoved`/`GroupDeleted` não funciona de fato.
- **Idempotência (A3)**: consumidores de evento usam `processed_event` (`V20260912007`) como store de idempotência (`event_id`/`idempotency_key` PK, `consumer`, `processed_at`); evento já processado = **no-op**.
- **Produtores de evento (A13)**: `MemberRemoved`/`MemberAdded` são publicados por **`GroupMemberServiceImpl`**; `GroupDeleted` (novo) por **`GroupServiceImpl.delete`**; `FolderMoved` por `FolderServiceImpl.doMove`; `NodeGrantsReset` por `NodeGrantServiceImpl.deleteAllForResources` (via `access-control`).
- **Enum canônico (A13)**: o tipo de recurso é **`ResourceType`** (`{FOLDER, DOCUMENT}` — SPEC §4.2/§4.7 é a fonte). Não usar `NodeResourceType`.

---

## 2. Sprint Summary

| Fase | Task ID | Tipo | Prioridade | Risco | Complexidade | Estimativa | Micro | Release | Status |
|------|---------|------|:----------:|:-----:|:------------:|:----------:|:-----:|:-------:|--------|
| F0 | BE-01 | Infra | P0 | Low | 2 | 4 | 3 | A | Todo |
| F0 | BE-02 | Data | P0 | Med | 2 | 4 | 3 | A | Todo |
| F0 | BE-03 | Domain | P0 | Med | 2 | 4 | 4 | A | Todo |
| F0 | BE-04 | Data | P0 | Med | 2 | 3 | 3 | A | Todo |
| F0 | BE-05 | Infra | P0 | High | 2 | 3 | 4 | A | Todo |
| F0 | BE-06 | Domain | P0 | Med | 3 | 4 | 4 | A | Todo |
| F0 | BE-37 | Infra | P0 | High | 3 | 3 | 3 | A | Todo |
| F0 | BE-38 | Infra | P0 | Med | 2 | 2 | 3 | A | Todo |
| F0 | BE-07 | Test | P0 | Low | 1 | 1 | 2 | A | Todo |
| F0 | BE-08a | Infra | P0 | High | 3 | 2 | 3 | A | Todo |
| F0 | BE-08b | Infra | P0 | High | 3 | 2 | 3 | A | Todo |
| F0 | BE-09 | Test | P1 | High | 3 | 4 | 2 | A | Todo |
| F0 | BE-10 | Test | P1 | High | 3 | 4 | 2 | A | Todo |
| F0 | BE-11a | Test | P1 | High | 3 | 2 | 2 | A | Todo |
| F0 | BE-11b | Test | P1 | Med | 2 | 2 | 2 | A | Todo |
| F0 | BE-12 | Test | P1 | Med | 2 | 3 | 2 | A | Todo |
| ISO | BE-42 | API/Security | P0 | High | 3 | 4 | 4 | A | Todo |
| ISO | BE-43 | API/Security | P0 | High | 3 | 3 | 3 | A | Todo |
| ISO | BE-44 | API/Security | P0 | High | 3 | 4 | 4 | A | Todo |
| ISO | BE-45 | Infra | P0 | High | 3 | 4 | 4 | A | Todo |
| F1 | BE-13 | Domain | P0 | Low | 1 | 2 | 3 | A | Todo |
| F1 | BE-14 | Domain | P0 | High | 3 | 4 | 4 | A | Todo |
| F1 | BE-15a | API | P0 | High | 3 | 2 | 3 | A | Todo |
| F1 | BE-15b | API | P0 | High | 3 | 2 | 3 | A | Todo |
| F1 | BE-16 | Test | P1 | Med | 2 | 4 | 3 | A | Todo |
| F2 | BE-17 | Infra | P0 | High | 3 | 4 | 3 | A | Todo |
| F2 | BE-18 | Infra | P0 | High | 3 | 4 | 3 | A | Todo |
| F2 | BE-19a | Test | P0 | High | 3 | 2 | 2 | A | Todo |
| F2 | BE-19b | Test | P0 | High | 3 | 2 | 2 | A | Todo |
| F2 | BE-20 | API | P0 | Med | 2 | 3 | 3 | A | Todo |
| F2 | BE-40 | Infra | P0 | Med | 2 | 3 | 3 | A | Todo |
| F2 | BE-21 | Test | P1 | Med | 2 | 3 | 2 | A | Todo |
| F3 | BE-22 | Data | P0 | Med | 2 | 3 | 3 | B | Todo |
| F3 | BE-23a | API | P0 | High | 3 | 2 | 3 | B | Todo |
| F3 | BE-23b | API | P0 | High | 3 | 2 | 3 | B | Todo |
| F3 | BE-39 | Data | P0 | Med | 2 | 2 | 3 | B | Todo |
| F3 | BE-24 | Infra | P0 | High | 3 | 4 | 3 | B | Todo |
| F3 | BE-25 | Infra | P0 | High | 3 | 4 | 3 | B | Todo |
| F3 | BE-26 | Data | P0 | High | 3 | 4 | 3 | B | Todo |
| F3 | BE-27a | API | P0 | High | 3 | 2 | 3 | B | Todo |
| F3 | BE-27b | API | P0 | High | 3 | 2 | 3 | B | Todo |
| F3 | BE-28 | Test | P1 | Med | 2 | 4 | 2 | B | Todo |
| F3 | BE-29a | Test | P0 | High | 3 | 2 | 3 | B | Todo |
| F3 | BE-29b | Test | P0 | High | 3 | 2 | 3 | B | Todo |
| F4 | BE-30a | API | P0 | High | 3 | 2 | 2 | B | Todo |
| F4 | BE-30b | API | P0 | High | 3 | 2 | 3 | B | Todo |
| F4 | BE-31a | API | P0 | High | 3 | 2 | 2 | B | Todo |
| F4 | BE-31b | API | P0 | High | 3 | 2 | 3 | B | Todo |
| F4 | BE-32a | API | P0 | High | 3 | 2 | 3 | B | Todo |
| F4 | BE-32b | API | P0 | High | 3 | 2 | 3 | B | Todo |
| F4 | BE-33a | API | P0 | High | 3 | 2 | 2 | B | Todo |
| F4 | BE-33b | API | P0 | High | 3 | 2 | 3 | B | Todo |
| F4 | BE-34 | Infra | P2 | Med | 1 | 2 | 2 | B | Todo |
| F4 | BE-35 | Test | P1 | Med | 2 | 4 | 2 | B | Todo |
| F4 | BE-36a | Test | P0 | High | 3 | 2 | 2 | B | Todo |
| F4 | BE-36b | Test | P0 | High | 3 | 2 | 2 | B | Todo |
| F4 | BE-41 | Infra | P2 | Med | 2 | 2 | 2 | B | Todo |
| F5 | FE-01 | Frontend | P1 | Med | 2 | 4 | 3 | A | Todo |
| F5 | FE-02a | Frontend | P1 | High | 3 | 2 | 2 | A/B | Todo |
| F5 | FE-02b | Frontend | P1 | High | 3 | 2 | 3 | A/B | Todo |
| F5 | FE-03 | Frontend | P1 | Med | 2 | 4 | 3 | A | Todo |
| F5 | FE-04 | Frontend | P1 | Med | 2 | 3 | 3 | B | Todo |
| F5 | FE-05 | Frontend | P1 | Med | 2 | 3 | 2 | B | Todo |
| F6 | VAL-01 | VAL | P0 | Med | 2 | 2 | 2 | B | Todo |
| F6 | VAL-02 | VAL | P1 | Low | 1 | 1 | 2 | B | Todo |
| F6 | VAL-03a | VAL | P0 | High | 3 | 2 | 2 | B | Todo |
| F6 | VAL-03b | VAL | P0 | High | 3 | 2 | 2 | B | Todo |
| F6 | VAL-04 | VAL | P0 | Med | 2 | 3 | 3 | B | Todo |

**Totais**: **68 tasks** (F0 16 · ISO 4 · F1 5 · F2 7 · F3 12 · F4 13 · F5 6 · F6 5) · **187 microtasks**.
**Prioridades (A-P3)**: **P0 = 50** (critical path; +4 do batch ISO) · **P1 = 16** (suporte/paralelo) · **P2 = 2** (débito/limpeza: BE-34 consolidada, BE-41). `BE-12` rebaixada de P0→P1 (ITs de company/metadata/registration não exercitam ACL e não bloqueiam L1).

---

## 3. Dependency Graph

```mermaid
graph TD
    subgraph F0
      BE01[BE-01 scaffold] --> BE02[BE-02 migration 001]
      BE01 --> BE03[BE-03 api base]
      BE02 --> BE03
      BE02 --> BE04[BE-04 entity+repo]
      BE03 --> BE04
      BE01 --> BE05[BE-05 CompanyContext]
      BE01 --> BE37[BE-37 event delivery]
      BE01 --> BE38[BE-38 surefire/failsafe]
      BE37 --> BE06[BE-06 GroupDeleted+Query]
      BE02 --> BE07[BE-07 SchemaAlignment]
      BE04 --> BE07
      BE38 --> BE08a[BE-08a harness IT]
      BE08a --> BE08b[BE-08b cleaner+auth helper]
      BE08b --> BE09[BE-09 ITs document]
      BE08b --> BE10[BE-10 ITs organization]
      BE08b --> BE11a[BE-11a AuthControllerIT]
      BE11a --> BE11b[BE-11b ITs identity 4]
      BE08b --> BE12[BE-12 ITs company/meta/reg]
    end
    subgraph ISO
      BE08b --> BE42[BE-42 document bypass]
      BE08b --> BE43[BE-43 organization bypass]
      BE08b --> BE44[BE-44 metadata+identity+seed]
      BE38 --> BE45[BE-45 guard central]
      BE05 --> BE45
      BE45 --> BE13
      BE45 --> BE17
    end
    subgraph F1
      BE03 --> BE13[BE-13 records]
      BE13 --> BE14[BE-14 resolver]
      BE14 --> BE15a[BE-15a service core]
      BE04 --> BE15a
      BE15a --> BE15b[BE-15b flag+batch]
      BE13 --> BE16[BE-16 unit F1]
      BE15b --> BE16
    end
    subgraph F2
      BE08b --> BE17[BE-17 catalog]
      BE17 --> BE18[BE-18 interceptor]
      BE18 --> BE19a[BE-19a matrix 25 codes]
      BE19a --> BE19b[BE-19b static scan]
      BE18 --> BE20[BE-20 role guard]
      BE11b --> BE20
      BE18 --> BE40[BE-40 swagger hardening]
      BE19b --> BE21[BE-21 L1 security IT]
      BE20 --> BE21
    end
    subgraph F3
      BE03 --> BE22[BE-22 inherit_permissions]
      BE04 --> BE23a[BE-23a grants replace]
      BE06 --> BE23a
      BE15b --> BE23a
      BE22 --> BE23a
      BE23a --> BE23b[BE-23b inheritance+reset]
      BE23a --> BE39[BE-39 processed_event]
      BE06 --> BE25[BE-25 revocation listener]
      BE37 --> BE25
      BE23a --> BE25
      BE39 --> BE25
      BE25 --> BE29b
      BE23b --> BE24[BE-24 RootGrantSeeder]
      BE24 --> BE26[BE-26 backfill 006]
      BE23b --> BE27a[BE-27a DTO+mapper]
      BE18 --> BE27a
      BE27a --> BE27b[BE-27b controllers P1-P8]
      BE27b --> BE28[BE-28 unit F3]
      BE26 --> BE29a[BE-29a matrix P1-P8]
      BE27b --> BE29a
      BE29a --> BE29b[BE-29b security cases]
    end
    subgraph F4
      BE23b --> BE30a[BE-30a assembler]
      BE05 --> BE30a
      BE27b --> BE30a
      BE30a --> BE30b[BE-30b require folders]
      BE30b --> BE31a[BE-31a require documents core]
      BE31a --> BE31b[BE-31b RF14+versions]
      BE30b --> BE32a[BE-32a subtree CTE+lock]
      BE32a --> BE32b[BE-32b delete+events+log]
      BE30a --> BE33a[BE-33a batch+filtro]
      BE15b --> BE33a
      BE33a --> BE33b[BE-33b clamp+N+1]
      BE33b --> BE34[BE-34 feature flag]
      BE30b --> BE35[BE-35 unit F4]
      BE31b --> BE35
      BE32b --> BE35
      BE33b --> BE36a[BE-36a RF14+cross-tenant]
      BE34 --> BE36a
      BE36a --> BE36b[BE-36b N+1+move+flag]
      BE27b --> BE41[BE-41 orphan cleanup]
      BE31b --> BE41
    end
    subgraph F5
      BE27b --> FE04[FE-04 integracao real]
      FE01[FE-01 acl module] --> FE02a[FE-02a AclPanel]
      FE02a --> FE02b[FE-02b inheritance+request]
      FE01 --> FE03[FE-03 roles+403]
      FE02b --> FE04
      FE03 --> FE04
      FE04 --> FE05[FE-05 vitest]
    end
    subgraph F6
      BE21 --> VAL01[VAL-01 backend suite]
      BE29b --> VAL01
      BE36b --> VAL01
      VAL01 --> VAL02[VAL-02 frontend suite]
      VAL02 --> VAL03a[VAL-03a stack+backfill]
      VAL03a --> VAL03b[VAL-03b E2E 12+ACL]
      VAL03b --> VAL04[VAL-04 review+brain]
    end

    classDef terminal fill:#d4edda,stroke:#28a745;
    classDef entry fill:#fff3cd,stroke:#856404;
    class BE07,BE09,BE10,BE11b,BE12,BE16,BE21,BE28,BE35,BE40,BE41,BE42,BE43,BE44,FE05,VAL04 terminal;
    class BE01,FE01 entry;
```

> **Sem ciclos.** Entradas (`entry`, amarelo): `BE-01` (raiz do reactor) e `FE-01` (módulo `acl` parte do **contrato mockado** da SPEC §6/§7 — no Release A **não** depende de `BE-27`). **Terminais** (`terminal`, verde): entregáveis sem consumidor posterior — `BE-07` (gate de schema), `BE-09`/`BE-10`/`BE-11b`/`BE-12` (ITs migrados), `BE-16`/`BE-21`/`BE-28`/`BE-35` (unit suites), `BE-40` (Swagger), `BE-41` (limpeza de grants órfãos), **`BE-42`/`BE-43`/`BE-44` (remoção dos bypasses de conteúdo — ADR-015)**, `FE-05` (vitest), `VAL-04` (fecho H6). A aresta `BE-18 --> BE-27a` materializa **F2 → F3** ("fail-closed antes de expor endpoints"). A aresta `BE-27 → FE-01/FE-03` foi **removida**; a integração real do frontend entra por `BE-27b --> FE-04` (Release B).
>
> **Subgrafo ISO (ADR-015)** — `BE-42`/`BE-43`/`BE-44` removem os bypasses de conteúdo (BCs distintos, paralelizáveis) e `BE-45` cria o guard central; as arestas **`BE-45 --> BE-13`** e **`BE-45 --> BE-17`** materializam o gate **ISO → F1∥F2** (isolamento da plataforma **antes** do enforcement de conteúdo).

---

## 4. Task Backlog

> **BDD** = sucesso (`S1`), falha (`S2`) e borda (`S3`). **Testes** nomeados no padrão `when{Action}_then{Expected}`.

### F0 — Scaffold + Plumbing (Release A)

#### Task BE-01: Scaffold do BC `access-control` (6 poms) + reactor + bootstrap
- **Tipo**: Infra · **Depends on**: — (raiz) · **Pri**: P0 · **Risco**: Low · **Parallel**: No · **Release**: A · **Estimativa**: 4.
- **Arquivos**: criar `backend/access-control/pom.xml`, `backend/access-control/api/pom.xml`, `.../impl/pom.xml`, `.../dbupdate/pom.xml`, `.../web/pom.xml`, `.../web/internal/pom.xml`; alterar `backend/pom.xml` (module `access-control`), `backend/bootstrap/pom.xml` (+4 deps `atlas-ecm-access-control-{api,impl,dbupdate,web-internal}`).
- **Detalhe técnico**: artifactIds `atlas-ecm-access-control` / `-api` / `-impl` / `-dbupdate` / `-web` / `-web-internal`; packages `br.com.fusionlf.ecm.accesscontrol.{api,impl,web.internal}`; `api` depende só de `commons/api` (+ `identity/api`,`organization/api`,`company/api` para tipos, sem impl); `impl` **não** depende de `document`; `web/internal` depende do `api`.
- **Critérios de aceite**: `./mvnw validate -pl access-control/api -am` resolve; `mvn clean install -pl access-control/impl -am -DskipTests` compila; nenhum import de `document` em `access-control/{api,impl}`.
- **BDD**: `S1` Given poms criados When `mvn validate` Then resolve · `S2` Given import de `document` em `access-control/impl` When compilar Then falha (boundary) · `S3` Given `bootstrap` sem as 4 deps When boot Then classe não encontrada (garante agregação).
- **Testes**: n/a (wiring) — provado por `mvn validate` (M1).
- **Microtasks (test-first)**: [ ] M1 `mvn validate` sem os módulos falha (baseline) · [ ] M2 poms (parent+api+impl+dbupdate+web+web/internal) + `backend/pom.xml` module + `bootstrap` aggregate · [ ] M3 `mvn validate` verde.
- **DoD**: 6 poms criados, reactor compila, boundary respeitada.

#### Task BE-02: Migration `V20260912001__create_access_control.sql` + 6ª location Flyway
- **Tipo**: Data · **Depends on**: BE-01 · **Pri**: P0 · **Risco**: Med · **Parallel**: No · **Release**: A · **Estimativa**: 4.
- **Arquivos**: criar `backend/access-control/dbupdate/src/main/resources/db/migration/access-control/V20260912001__create_access_control.sql`; alterar `backend/bootstrap/src/main/resources/application.properties`.
- **Detalhe técnico**: DDL idêntico à SPEC §4.3 (`node_grant` + `chk_node_grant_resource_type` + `chk_node_grant_level` + `chk_node_grant_single_subject` + `chk_node_grant_subject_type` + FKs `company`/`company_user`/`organization_group`/`app_user` + `uq_node_grant_{user,group,everyone}` + `idx_node_grant_{lookup,group_lookup,user_lookup}`); `IF NOT EXISTS`. `spring.flyway.locations=…,classpath:db/migration/document,classpath:db/migration/access-control`.
- **Critérios de aceite**: boot aplica a migration limpo (6 locations); `flyway:validate` verde; `\d node_grant` mostra 2 CHECKs + 4 FKs + 6 índices.
- **BDD**: `S1` Given PG limpo When boot Then `node_grant` criada com 2 CHECKs · `S2` Given insert `level=5` When persistir Then CHECK falha · `S3` Given insert com `subject_user_id` **e** `subject_group_id` When persistir Then `single_subject` falha.
- **Testes (M1)**: `SchemaAlignmentTest.whenNodeGrantRegistered_thenColumnsMatchMigration` (falha antes da migration existir — ver BE-07).
- **Microtasks**: [ ] M1 `SchemaAlignmentTest` referencia `node_grant` e falha (migration ausente) · [ ] M2 DDL completo (SPEC §4.3) · [ ] M3 location (após `document`) + boot + `flyway:validate`.
- **DoD**: migration aplicada; location ordenada (backfill de F3 lê `folders`).

#### Task BE-03: `access-control/api` base de persistência (enums + `NodeGrant` + converter)
- **Tipo**: Domain · **Depends on**: BE-01, BE-02 · **Pri**: P0 · **Risco**: Med · **Parallel**: Yes · **Release**: A · **Estimativa**: 4.
- **Arquivos**: `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/domain/{ResourceType,SubjectType,PermissionLevel,NodeGrant}.java`, `.../converter/NodeGrantConverter.java`.
- **Detalhe técnico**: enums em **arquivo próprio** (nome canônico **`ResourceType`**); `PermissionLevel` com `int value` + `isAtLeast(PermissionLevel)` (cumulativo 1<2<3<4 — RN-01); `NodeGrant extends BaseDomain` (`commons/api`); `NodeGrantConverter` com construtor privado + `of()` estático (sem MapStruct).
- **Critérios de aceite**: `api` sem import de JPA/Servlet/Spring-web; `PermissionLevel.isAtLeast` cumulativo; converter testável via instância real.
- **BDD**: `S1` Given `effective=WRITE` When `isAtLeast(READ)` Then true · `S2` Given `effective=READ` When `isAtLeast(WRITE)` Then false · `S3` Given `level=4` (MANAGE) When comparar com todos Then true.
- **Testes**: `PermissionLevelTest.whenCompare_thenCumulativeOrder`; `whenRead_thenNotAtLeastWrite`; `NodeGrantConverterTest.whenRoundTrip_thenSameValues`.
- **Microtasks**: [ ] M1 `PermissionLevelTest`/`NodeGrantConverterTest` falham (classes ausentes) · [ ] M2 enums (3 arquivos próprios) · [ ] M3 `NodeGrant` domain + factories · [ ] M4 converter `of()`.
- **DoD**: compile limpo; api puro.

#### Task BE-04: `access-control/impl` — `NodeGrantEntity` + `NodeGrantRepository`
- **Tipo**: Data · **Depends on**: BE-02, BE-03 · **Pri**: P0 · **Risco**: Med · **Parallel**: Yes · **Release**: A · **Estimativa**: 3.
- **Arquivos**: `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/entity/NodeGrantEntity.java`, `.../repository/NodeGrantRepository.java`, `.../mapper/NodeGrantDomainMapper.java`.
- **Detalhe técnico**: `@Entity @Table(name="node_grant")`, `extends BaseEntity`, `@Enumerated(EnumType.STRING)`; repository `extends AbstractRepository<NodeGrantEntity, UUID>` com JPQL parametrizada (`findByResource`, `findByResourceInAndCompany`, `deleteByResource`, `countByResourceAndLevel`); mapper manual.
- **Critérios de aceite**: nomes de colunas batem com `V20260912001`; nenhuma query por concatenação.
- **BDD**: `S1` Given grant persistido When `findByResource` Then retorna o grant do tenant · `S2` Given `resourceId` de outro tenant When `findByResourceInAndCompany` Then vazio (RN-06) · `S3` Given lista vazia When `findByResourceInAndCompany` Then vazio (sem IN inválido).
- **Testes**: `NodeGrantDomainMapperTest.whenEntity_thenDomainRoundTrip`; query parametrizada coberta no IT de BE-29a.
- **Microtasks**: [ ] M1 `NodeGrantDomainMapperTest` falha (mapper ausente) · [ ] M2 entity (colunas da SPEC §4.3) · [ ] M3 repository JPQL + mapper.
- **DoD**: compila; colunas ≡ migration (validado em BE-07).

#### Task BE-05: `CompanyContext` + `CompanyContextFilter` — `companyUserId` (RR-06)
- **Tipo**: Infra · **Depends on**: BE-01 · **Pri**: P0 · **Risco**: High · **Parallel**: Yes · **Release**: A · **Estimativa**: 3.
- **Arquivos**: **alterar** `backend/commons/impl/src/main/java/br/com/fusionlf/atlas/ecm/impl/context/CompanyContext.java`, `.../filter/CompanyContextFilter.java`; **alterar** (já existem) `backend/commons/impl/src/test/java/br/com/fusionlf/atlas/ecm/impl/context/CompanyContextTest.java` e `.../filter/CompanyContextFilterTest.java`.
- **Detalhe técnico**: novo `ThreadLocal<UUID> CURRENT_COMPANY_USER_ID`; sobrecarga `set(companyId,userId,companyUserId,roles)` retrocompatível (o `set(3 args)` delega com `null`); `getCurrentCompanyUserId()`; `clear()` remove também. O filter extrai via `principal.getClaim("company_user_id")` (já suportado por `AuthenticatedPrincipal.getClaim`). **Não criar** novos arquivos de teste — estender os existentes (A13).
- **Critérios de aceite**: request resolve `companyUserId`; `clear()` no `finally` sem resíduo entre requests/threads (RR-06/TD-ACL-P3-01); `set(3 args)` não quebra chamadas existentes.
- **BDD**: `S1` Given principal com `company_user_id` When request Then `getCurrentCompanyUserId()` = claim · `S2` Given request sem `company_user_id` When request Then getter `null` (sem NPE) · `S3` Given 2 requests de tenants diferentes no mesmo thread When terminar Then contexto zerado (sem vazamento).
- **Testes**: `CompanyContextTest.whenSet4Args_thenGettersReturnValues`; `whenClear_thenRemoveAllThreadLocals`; `CompanyContextFilterTest.whenTwoRequestsDifferentTenantsSameThread_thenNoResidue`.
- **Microtasks**: [ ] M1 estender `CompanyContextTest` (falha: `getCurrentCompanyUserId` inexistente) · [ ] M2 estender `CompanyContextFilterTest` (falha: claim não persistido) · [ ] M3 ThreadLocal + sobrecarga + getter + `clear()` · [ ] M4 filter lê claim.
- **DoD**: teste anti-vazamento verde.

#### Task BE-06: `organization` — evento `GroupDeleted` + `GroupMembershipQuery` (só `ACTIVE`)
- **Tipo**: Domain · **Depends on**: BE-01, BE-37 · **Pri**: P0 · **Risco**: Med · **Parallel**: Yes · **Release**: A · **Estimativa**: 4.
- **Arquivos**: criar `backend/organization/api/src/main/java/br/com/fusionlf/ecm/organization/api/events/GroupDeleted.java`, `.../service/GroupMembershipQuery.java`; alterar `backend/organization/impl/src/main/java/br/com/fusionlf/ecm/organization/impl/service/GroupServiceImpl.java` (publish no `delete`), `.../repository/GroupMemberRepository.java` (query nova), criar `.../service/GroupMembershipQueryImpl.java`; teste `backend/organization/impl/src/test/java/.../service/GroupMembershipQueryTest.java`.
- **Detalhe técnico**: payload `{eventId, version=1, companyId, groupId, by, at}` + `idempotencyKey {groupId}:deleted:v1`; `GroupMembershipQuery.findActiveGroupIds(companyUserId)` / `isMember(companyUserId, groupId)` com **JOIN em `organization_group`** filtrando `status='ACTIVE'` (RN-10). **`MemberRemoved`/`MemberAdded` já são publicados por `GroupMemberServiceImpl` (linhas 91/120) — não por `GroupServiceImpl` (A13); `GroupDeleted` (novo) é publicado por `GroupServiceImpl.delete` (hoje só `log`, linhas 226-246).**
- **Critérios de aceite**: `GroupServiceImpl.delete` publica `GroupDeleted`; query só retorna grupos `ACTIVE`; `findActiveGroupIds` 1 query.
- **BDD**: `S1` Given usuário em G1 ACTIVE e G2 BLOCKED When `findActiveGroupIds` Then `[G1]` · `S2` Given delete de grupo When executar Then `GroupDeleted` publicado (verify publisher) · `S3` Given usuário sem grupo When resolver sujeito Then lista vazia (válida).
- **Testes**: `GroupMembershipQueryTest.whenUserInActiveAndBlockedGroups_thenOnlyActiveReturned`; `whenNoMembership_thenEmptyList`; `GroupServiceImplTest.whenDelete_thenGroupDeletedPublished`.
- **Microtasks**: [ ] M1 `GroupMembershipQueryTest` falha (ACTIVE-only) · [ ] M2 evento `GroupDeleted` + publish em `GroupServiceImpl.delete` · [ ] M3 `GroupMembershipQuery` api + impl JPQL (`ACTIVE`) · [ ] M4 rodar unit.
- **DoD**: evento publicado; query `ACTIVE`-only testada.

#### Task BE-37: Entrega de eventos in-process (`ApplicationEventPublisher` + `@EventListener`) (A2)
- **Tipo**: Infra · **Depends on**: BE-01 · **Pri**: P0 · **Risco**: High · **Parallel**: Yes · **Release**: A · **Estimativa**: 3.
- **Arquivos**: criar `backend/organization/impl/.../events/SpringDomainEventPublisher.java` (substitui `NoopDomainEventPublisher`), `backend/document/impl/.../events/SpringDocumentEventPublisher.java` e `.../SpringFolderEventPublisher.java` (substituem `NoopDocumentEventPublisher`/`NoopFolderEventPublisher`), `backend/access-control/api/.../events/{DomainEventPublisher,NodeGrantsResetEvent}.java` + `backend/access-control/impl/.../events/SpringAccessControlEventPublisher.java`; ajustar `backend/metadata/impl/.../events/NoopDomainEventPublisher.java` (mesmo padrão); teste `.../events/SpringDomainEventPublisherTest.java`.
- **Detalhe técnico (contrato)**: cada adapter implementa a interface existente do BC (`organization/api.DomainEventPublisher`, `document/api.DocumentEventPublisher`/`FolderEventPublisher`) e delega a `ApplicationEventPublisher.publishEvent(event)`; os beans `Noop*` são **removidos** (ou `@ConditionalOnMissingBean`) para não haver dois publishers. Eventos realmente entregues: **`GroupDeleted`**, **`MemberRemoved`**, **`MemberAdded`** (organization), **`FolderMoved`** (document) e **`NodeGrantsReset`** (access-control). Consumo por `@EventListener` (`MembershipGrantRevocationListener` em BE-25, auditoria E9 futura). O `eventId`/`idempotencyKey` do payload é a chave de deduplicação (BE-39).
- **Critérios de aceite**: publicar via interface chega ao `@EventListener` correspondente; nenhum bean `Noop*EventPublisher` ativo; sem dependência circular entre BCs.
- **BDD**: `S1` Given `GroupDeleted` publicado When listener de teste recebe Then 1 entrega · `S2` Given nenhum listener registrado When publicar Then sem exceção propagada (log) · `S3` Given 2 listeners para o mesmo evento When publicar Then ambos recebem (fan-out in-process).
- **Testes**: `SpringDomainEventPublisherTest.whenPublish_thenEventListenerReceives`; `whenNoListener_thenNoException`; `whenTwoListeners_thenBothReceive`; `NoopPublisherBeanNameTest` (existente) ajustado para provar ausência do Noop.
- **Microtasks**: [ ] M1 teste do listener falha (evento não entregue pelos Noop) · [ ] M2 adapters Spring + remoção dos `Noop*` (bean único) · [ ] M3 contrato dos 5 eventos entregues + teste de `@EventListener`.
- **DoD**: entrega in-process comprovada; revogação por evento deixa de ser decorativa.

#### Task BE-38: Separar Surefire (unidade, sem Docker) de Failsafe/IT no `bootstrap` (A7)
- **Tipo**: Infra · **Depends on**: BE-01 · **Pri**: P0 · **Risco**: Med · **Parallel**: Yes · **Release**: A · **Estimativa**: 2.
- **Arquivos**: alterar `backend/bootstrap/pom.xml` (remover `<include>**/*IT.java</include>` do Surefire; adicionar `maven-failsafe-plugin` com `**/*IT.java` + `-Pintegration`/`integration.test.skip`).
- **Detalhe técnico**: hoje `bootstrap/pom.xml:228-235` inclui `**/*IT.java` no Surefire → `mvn test` passaria a exigir Testcontainers/Docker e quebraria o H2.2 ("zero falhas antes de iniciar dev"). Após o fix: `mvn test` roda **só** unit (sem Docker); `mvn verify -Pintegration` roda os ITs (Docker); `mvn clean install -Dintegration.test.skip=false -Pintegration` roda tudo.
- **Critérios de aceite**: `mvn test -pl bootstrap` verde **sem Docker**; `mvn verify -pl bootstrap -Pintegration` roda os `*IT` (Docker); nenhum IT no Surefire.
- **BDD**: `S1` Given Docker parado When `mvn test -pl bootstrap` Then 0 falhas · `S2` Given Docker parado When `mvn verify -pl bootstrap -Pintegration` Then falha explícita de Testcontainers (não passa silencioso) · `S3` Given Docker up When `mvn verify -Pintegration` Then ITs executam.
- **Testes**: gate de build (receita M3) — sem teste unitário; evidência = log dos dois comandos.
- **Microtasks**: [ ] M1 provar que `mvn test -pl bootstrap` hoje exige Docker (falha baseline) · [ ] M2 excluir `*IT.java` do Surefire + Failsafe/`-Pintegration` · [ ] M3 provar `mvn test` sem Docker + `mvn verify -Pintegration` com Docker.
- **DoD**: suíte de unidade executável sem Docker; comando canônico por camada documentado (§5).

#### Task BE-07: `SchemaAlignmentTest` += `NodeGrantEntity`/`node_grant`
- **Tipo**: Test · **Depends on**: BE-02, BE-04 · **Pri**: P0 · **Risco**: Low · **Parallel**: No · **Release**: A · **Estimativa**: 1.
- **Arquivos**: alterar `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/schema/SchemaAlignmentTest.java`.
- **Detalhe técnico**: adicionar `NodeGrantEntity.class` a `ENTITY_CLASSES` e `node_grant` ao mapa de colunas críticas (`resource_type`,`resource_id`,`subject_user_id`,`subject_group_id`,`subject_everyone`,`level`,`granted_by`). **Pins de `inherit_permissions` ficam em BE-22** (a coluna só existe após `V20260912002`).
- **Critérios de aceite**: `mvn test -pl bootstrap -Dtest=SchemaAlignmentTest` verde.
- **BDD**: `S1` Given `node_grant` migrada e entity mapeada When gate roda Then verde · `S2` Given coluna removida da migration (mutação local) When gate roda Then falha · `S3` Given `inherit_permissions` ainda não migrada When gate roda Then não falha (pin só em BE-22).
- **Testes**: `SchemaAlignmentTest.whenNodeGrantRegistered_thenColumnsMatchMigration`.
- **Microtasks**: [ ] M1 adicionar entity ao gate (falha antes) · [ ] M2 rodar gate verde.
- **DoD**: gate verde.

#### Task BE-08a: Harness de IT — deps + profile + `AbstractIT` + `HarnessSmokeIT` (absorve S-01)
- **Tipo**: Infra · **Depends on**: BE-38 · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: A · **Estimativa**: 2.
- **Arquivos**: alterar `backend/bootstrap/pom.xml` (testcontainers `postgresql` 16-alpine + junit-jupiter integration); criar `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/AbstractIT.java`, `backend/bootstrap/src/test/resources/application-it.properties`, `.../it/HarnessSmokeIT.java`.
- **Detalhe técnico**: absorve a decisão do antigo spike **S-01** (deps/compat do BOM SB 4.1.1, nome do profile `it`, assinatura de `AbstractIT`) — a única incerteza real era **Testcontainers ausente em todos os poms (~1h)**. `@SpringBootTest(webEnvironment=RANDOM_PORT)` + `@AutoConfigureMockMvc` + `@Testcontainers` + `PostgreSQLContainer<>("postgres:16-alpine")` + `@DynamicPropertySource`; profile `it` habilita `hibernate.generate_statistics=true`.
- **Critérios de aceite**: `HarnessSmokeIT` sobe contexto + Flyway 6 locations + MockMvc.
- **BDD**: `S1` Given Docker up When `HarnessSmokeIT` roda Then contexto sobe com PG real 16 · `S2` Given Docker parado When rodar Then falha explícita (não passa silencioso) · `S3` Given profile `it` When boot Then 6 locations Flyway aplicadas.
- **Testes**: `HarnessSmokeIT.whenContextUp_thenFlywaySixLocationsAndMockMvc`.
- **Microtasks**: [ ] M1 registrar decisão deps/profile (absorve S-01) e adicionar deps (smoke falha sem Testcontainers) · [ ] M2 `AbstractIT` + `application-it.properties` · [ ] M3 `HarnessSmokeIT` verde.
- **DoD**: contexto de IT sobe com PG real.

#### Task BE-08b: Harness de IT — `DatabaseCleaner` + `TestAuthHelper.loginAs` + `grantRootManage`
- **Tipo**: Infra · **Depends on**: BE-08a · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: A · **Estimativa**: 2.
- **Arquivos**: criar `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/DatabaseCleaner.java`, `.../it/TestAuthHelper.java`, `.../it/JwtTestHelper.java` (se necessário).
- **Detalhe técnico**: `DatabaseCleaner.reset()` com `TRUNCATE ... CASCADE` (nunca `deleteAll()`); `TestAuthHelper.loginAs(role)` emite JWT real via login (`PLATFORM_ADMIN`/`COMPANY_ADMIN`/`COMPANY_MEMBER`/`PLATFORM_SUPPORT`) e `grantRootManage()` cria o grant da root para os ITs de `document`.
- **Critérios de aceite**: `reset()` limpa entre métodos; login por 4 roles funciona.
- **BDD**: `S1` Given dados inseridos When `reset()` Then tabelas truncadas (CASCADE) · `S2` Given credencial inválida When `loginAs` Then exceção de teste (não 200) · `S3` Given root sem grant When `grantRootManage()` Then grant criado e reutilizável.
- **Testes**: `TestAuthHelperTest.whenLoginAs_thenTokenNotNull`; `whenLoginAsMember_thenRoleClaim`; `DatabaseCleanerTest.whenReset_thenTablesEmpty`.
- **Microtasks**: [ ] M1 `DatabaseCleanerTest`/`TestAuthHelperTest` falham (classes ausentes) · [ ] M2 `DatabaseCleaner` (`TRUNCATE ... CASCADE`) · [ ] M3 `TestAuthHelper` (`loginAs` 4 roles + `grantRootManage`).
- **DoD**: helper de login por role e limpeza entre ITs disponíveis.

#### Task BE-09: Migrar ITs de `document` (3) para `@SpringBootTest`
- **Tipo**: Test · **Depends on**: BE-08b · **Pri**: P1 · **Risco**: High · **Parallel**: Yes · **Release**: A · **Estimativa**: 4.
- **Arquivos (origem → destino)**: `backend/document/web/internal/src/test/java/br/com/fusionlf/ecm/document/web/internal/controller/{FolderControllerIT,DocumentControllerIT,DocumentVersionControllerIT}.java` → `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/document/...`.
- **Detalhe técnico**: remover `MockMvcBuilders.standaloneSetup`; injetar `MockMvc` real; autenticar com `TestAuthHelper.loginAs("COMPANY_ADMIN")` + `grantRootManage()`; `DatabaseCleaner.reset()` no `@BeforeEach`.
- **Critérios de aceite**: os 3 ITs passam exercitando a filter chain real; zero `standaloneSetup` no módulo `document/web`.
- **BDD**: `S1` Given contexto real When `FolderControllerIT` roda Then 200/201 com JWT real · `S2` Given token sem permissão When endpoint protegido Then 403 · `S3` Given cross-tenant When acessar Then 404 uniforme.
- **Testes**: os próprios ITs migrados.
- **Microtasks**: [ ] M1 mover + reescrever `FolderControllerIT` (falha em `standaloneSetup`) · [ ] M2 migrar os 2 ITs de documento e rodar.
- **DoD**: 3 ITs verdes em contexto real.

#### Task BE-10: Migrar ITs de `organization` (3)
- **Tipo**: Test · **Depends on**: BE-08b · **Pri**: P1 · **Risco**: High · **Parallel**: Yes · **Release**: A · **Estimativa**: 4.
- **Arquivos (origem → destino)**: `backend/organization/web/internal/src/test/java/br/com/fusionlf/ecm/organization/web/internal/controller/{GroupSecurityIT,GroupControllerV1IT,GroupMemberControllerV1IT}.java` → `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/organization/...`.
- **Critérios de aceite**: 3 ITs verdes com contexto real; assertions de segurança preservadas.
- **BDD**: `S1` Given membro do grupo When listar Then 200 · `S2` Given usuário sem `GROUP_READ` When listar Then 403 · `S3` Given grupo de outro tenant When acessar Then 404.
- **Testes**: os próprios ITs migrados.
- **Microtasks**: [ ] M1 migrar 3 arquivos (falha em `standaloneSetup`) · [ ] M2 rodar + limpar `standaloneSetup`.
- **DoD**: 3 ITs verdes.

#### Task BE-11a: Migrar `AuthControllerIT` (piloto de login real)
- **Tipo**: Test · **Depends on**: BE-08b · **Pri**: P1 · **Risco**: High · **Parallel**: Yes · **Release**: A · **Estimativa**: 2.
- **Arquivos (origem → destino)**: `backend/identity/web/internal/src/test/java/br/com/fusionlf/ecm/identity/web/internal/controller/AuthControllerIT.java` → `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/identity/AuthControllerIT.java`.
- **Detalhe técnico**: `AuthControllerIT` é o caso mais sensível (login real emite JWT para os demais); ordenar login (`@Order(1)`).
- **Critérios de aceite**: login real serve de base para `TestAuthHelper`; IT verde.
- **BDD**: `S1` Given credencial válida When POST login Then 200 + JWT · `S2` Given credencial inválida When POST login Then 401 · `S3` Given lockout atingido When POST login Then 423.
- **Testes**: o próprio `AuthControllerIT` migrado.
- **Microtasks**: [ ] M1 migrar `AuthControllerIT` (falha sem contexto) · [ ] M2 rodar + alimentar `TestAuthHelper`.
- **DoD**: login real verde em contexto real.

#### Task BE-11b: Migrar ITs de `identity` restantes (4)
- **Tipo**: Test · **Depends on**: BE-11a · **Pri**: P1 · **Risco**: Med · **Parallel**: Yes · **Release**: A · **Estimativa**: 2.
- **Arquivos (origem → destino)**: `backend/identity/web/internal/src/test/java/br/com/fusionlf/ecm/identity/web/internal/controller/{CompanyUserControllerIT,ChangePasswordControllerIT,MeControllerIT,UserControllerIT}.java` → `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/identity/...`.
- **Detalhe técnico**: remover os `standaloneSetup` extras de `UserControllerIT` (3 ocorrências).
- **Critérios de aceite**: 4 ITs verdes; zero `standaloneSetup` em `identity/web`.
- **BDD**: `S1` Given admin When listar company-users Then 200 · `S2` Given usuário sem `USER_READ` When listar Then 403 · `S3` Given `PUT` sem `roleIds` When atualizar Then 400/406 (validação).
- **Testes**: os próprios ITs migrados.
- **Microtasks**: [ ] M1 migrar 4 arquivos (falha em `standaloneSetup`) · [ ] M2 rodar + `grep standaloneSetup` em `identity/web` = 0.
- **DoD**: 4 ITs verdes.

#### Task BE-12: Migrar ITs de `company` (1) + `metadata` (1) + `registration` (1)
- **Tipo**: Test · **Depends on**: BE-08b · **Pri**: **P1 (rebaixada de P0 — não exercita ACL e não bloqueia L1)** · **Risco**: Med · **Parallel**: Yes · **Release**: A · **Estimativa**: 3.
- **Arquivos (origem → destino)**: `backend/company/web/internal/src/test/java/br/com/fusionlf/ecm/company/web/internal/controller/CompanyControllerIT.java`, `backend/metadata/web/internal/src/test/java/br/com/fusionlf/ecm/metadata/web/internal/controller/DocumentTypeControllerIT.java`, `backend/registration/web/src/test/java/br/com/fusionlf/ecm/registration/web/controller/RegistrationControllerIT.java` → `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/{company,metadata,registration}/...`.
- **Observação**: **`DocumentTypeSecurityIT` NÃO migra** — é teste de reflexão de `@HasPermission`, não usa `standaloneSetup` (SPEC D11).
- **Critérios de aceite**: 3 ITs verdes; zero `standaloneSetup` no repo (exceto os 2 stubs unit de `security/impl`).
- **BDD**: `S1` Given admin When listar companies Then 200 · `S2` Given usuário sem `COMPANY_READ` When listar Then 403 · `S3` Given cross-tenant When acessar Then 404.
- **Testes**: os próprios ITs migrados.
- **Microtasks**: [ ] M1 migrar 3 arquivos (falha em `standaloneSetup`) · [ ] M2 `grep standaloneSetup` = 2 (stubs).
- **DoD**: ITs de suporte em contexto real; **não bloqueia o Release A**.

---

### ISO — Isolamento da plataforma (ADR-015, Release A) — **antes de F1∥F2**

> **ADR-015**: `PLATFORM_*` **não** acessa conteúdo de empresa cliente; ausência de contexto de empresa ou empresa divergente → **404 uniforme**. Este batch remove os **9 bypasses de conteúdo** (document+organization) + 3 pontos correlatos (metadata/identity) e cria o guard central. Depende apenas de F0 (`BE-05` contexto, `BE-08b` harness, `BE-38` Failsafe).

#### Task BE-42: Remover bypass de conteúdo em `document` (5 pontos)
- **Tipo**: API/Security · **Depends on**: BE-08b, BE-05 · **Pri**: P0 · **Risco**: High · **Parallel**: Yes · **Release**: A · **Estimativa**: 4.
- **Arquivos**: alterar `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/DocumentServiceImpl.java` (`loadActive` ~310, `requireParentFolder` ~388), `.../FolderServiceImpl.java` (`doMove` ~345, `loadFolder` ~446), `.../DocumentVersionServiceImpl.java` (~318); testes `backend/document/impl/src/test/java/.../service/{DocumentServiceImplTest,DocumentVersionServiceImplTest}.java`.
- **Detalhe técnico**: cada `load`/`findById` que hoje faz early-return por role de plataforma passa a consultar **sempre** filtrado por `companyId` do contexto (RN-07/RN-12). Empresa divergente ou contexto ausente → `TenantResourceNotFoundException` (**404 uniforme**, nunca 403). Remove o branch de bypass; nenhum `if (isPlatformAdmin()) return ...` de conteúdo.
- **Critérios de aceite**: nenhum early-return de plataforma nos 5 métodos; consulta sempre com `companyId`; 404 uniforme; `@HasPermission` (L1) intacto.
- **BDD**: `S1` Given token do próprio tenant + grant When `loadActive`/`loadFolder` Then 200 · `S2` Given `companyId` divergente do contexto When `loadActive` Then **404** · `S3` Given contexto ausente (`companyUserId`/`companyId` nulo) When `loadActive` Then **404** (não NPE).
- **Testes**: `DocumentServiceImplTest.whenForeignCompany_then404`; `whenPlatformAdminContentAccess_then404`; `whenNullContext_then404`; `DocumentVersionServiceImplTest.whenForeignCompanyVersion_then404`; IT `DocumentPermissionIT.whenMoveCrossTenant_then404` + negação de download de versão de cliente.
- **Microtasks**: [ ] M1 `DocumentServiceImplTest.whenForeignCompany_then404` falha (branch de bypass presente) · [ ] M2 remover bypass em `DocumentServiceImpl:310/:388` + consulta filtrada · [ ] M3 `DocumentVersionServiceImpl:318` (download/versão) + teste de negação · [ ] M4 `FolderServiceImpl:345/:446` (`doMove`/`loadFolder`) + IT de move cross-tenant.
- **DoD**: 5 pontos sem bypass; testes de negação verdes.

#### Task BE-43: Remover bypass em `organization` (4 pontos, inclui papel morto)
- **Tipo**: API/Security · **Depends on**: BE-08b · **Pri**: P0 · **Risco**: High · **Parallel**: Yes · **Release**: A · **Estimativa**: 3.
- **Arquivos**: alterar `backend/organization/impl/src/main/java/br/com/fusionlf/ecm/organization/impl/service/GroupServiceImpl.java` (`loadScoped` ~301, `enforceOwnership` ~325, `:330`), `.../GroupMemberServiceImpl.java` (~184); testes `.../service/{GroupServiceImplTest,GroupMemberServiceImplTest}.java`.
- **Detalhe técnico**: `loadScoped`/`enforceOwnership` passam a filtrar por `companyId` do contexto → **404 uniforme**; **em `:330` remover o papel morto `TENANT_ADMIN` e o `PLATFORM_ADMIN`** (manter `COMPANY_ADMIN`); `GroupMemberServiceImpl:184` idem (sem early-return de plataforma).
- **Critérios de aceite**: nenhum ponto de bypass restante; `TENANT_ADMIN`/`PLATFORM_ADMIN` fora da lista de roles de grupo; 404 uniforme.
- **BDD**: `S1` Given membro do próprio tenant When `loadScoped`/`enforceOwnership` Then 200 · `S2` Given `PLATFORM_ADMIN` em grupo de cliente When acessar Then **404** · `S3` Given ausência de contexto When acessar grupo Then **404**.
- **Testes**: `GroupServiceImplTest.whenForeignCompany_then404`; `whenPlatformAdminContentAccess_then404`; `whenDeadTenantAdminRole_thenNotGranted`; `GroupMemberServiceImplTest.whenForeignCompany_then404`; IT `GroupControllerV1IT`/`GroupMemberControllerV1IT` (grupo de cliente → 404 sem contexto).
- **Microtasks**: [ ] M1 `GroupServiceImplTest.whenForeignCompany_then404` falha · [ ] M2 `loadScoped`/`enforceOwnership` filtrados por `companyId` + remover `TENANT_ADMIN`/`PLATFORM_ADMIN` de `:330` · [ ] M3 `GroupMemberServiceImpl:184` + testes + IT.
- **DoD**: 4 pontos sem bypass; `TENANT_ADMIN` morto removido.

#### Task BE-44: Remover bypass em `metadata` + `identity` + contexto obrigatório + login global + seed demo
- **Tipo**: API/Security · **Depends on**: BE-08b, BE-11b · **Pri**: P0 · **Risco**: High · **Parallel**: Yes · **Release**: A · **Estimativa**: 4.
- **Arquivos**: alterar `backend/metadata/impl/src/main/java/.../service/DocumentTypeServiceImpl.java` (~292); `backend/identity/impl/src/main/java/.../service/CompanyUserServiceImpl.java` (`checkTenantAccess` ~565, `resolveEffectiveCompanyId` ~575), `.../service/AuthServiceImpl.java` (login global ~272); `backend/identity/web/internal/src/main/java/.../controller/CompanyUserController.java` (~143); criar `backend/identity/dbupdate/src/main/resources/db/migration/identity/V20260912008__strict_platform_isolation_demo_seed.sql`; testes `backend/identity/impl/src/test/java/.../service/AuthServiceImplTest.java` + `.../it/identity/CompanyUserControllerIT.java`.
- **Detalhe técnico**:
  - `DocumentTypeServiceImpl:292` sem early-return de plataforma → tipo documental de cliente → **404**.
  - `CompanyUserServiceImpl:565` (`checkTenantAccess`) e `:575` (`resolveEffectiveCompanyId`) sem early-return de plataforma.
  - `CompanyUserController:143` → **exigir `companyId` sempre** (sem contexto → **404**); **permitir apenas o primeiro `COMPANY_ADMIN`** de empresa sem nenhum admin ativo (**onboarding**) e **negar** listagem/gestão subsequente de usuários de cliente.
  - `AuthServiceImpl` (**login global**, sem `company_id`): carregar **somente papéis `PLATFORM_*`** (nunca `COMPANY_*`).
  - **Seed de demo** (migration idempotente `V20260912008__strict_platform_isolation_demo_seed.sql`, próximo livre após `V20260912007`): revogar o vínculo `COMPANY_ADMIN` do `admin@atlas.local` no tenant `atlas-demo` e criar um admin próprio do tenant (`admin@atlas-demo.local` / `Atlas@123`, **dev-only**; mesmo padrão/BCrypt do seed existente `V20260906001`). **Decisão P-D11**: o seed fica **dentro desta task** (não em `BE-46`).
- **Critérios de aceite**: nenhum bypass em metadata/identity; contexto obrigatório no controller; onboarding do 1º admin funciona e o resto é negado; login global só `PLATFORM_*`; seed demo idempotente.
- **BDD**: `S1` Given empresa sem admin + `PLATFORM_ADMIN` When atribui 1º `COMPANY_ADMIN` Then 200 · `S2` Given empresa com admin When `PLATFORM_ADMIN` lista/gerencia usuários Then **404/negado** · `S3` Given login sem `company_id` When autenticar Then `roles` só `PLATFORM_*`.
- **Testes**: `AuthServiceImplTest.whenGlobalLogin_thenOnlyPlatformRoles`; `whenCompanyLogin_thenCompanyRoles`; `CompanyUserControllerIT.whenNoContext_then404`; `whenFirstCompanyAdminOnboarding_thenAllowed`; `whenSecondCompanyAdmin_thenDenied`; `DocumentTypeControllerIT.whenClientDocumentType_then404`; SQL idempotente do seed.
- **Microtasks**: [ ] M1 `AuthServiceImplTest.whenGlobalLogin_thenOnlyPlatformRoles` falha (papéis mistos) · [ ] M2 metadata (`DocumentTypeServiceImpl:292`) + identity (`checkTenantAccess`/`resolveEffectiveCompanyId`) sem bypass · [ ] M3 `CompanyUserController:143` contexto obrigatório + primeiro admin (onboarding) + `AuthServiceImpl` login global → testes IT/unit · [ ] M4 migration `V20260912008` idempotente + verificação SQL + documentação dev-only.
- **DoD**: 3 pontos sem bypass; contexto obrigatório; seed demo migrado.

#### Task BE-45: Guard central de tenancy (`@TenantScoped` + interceptor + sweep)
- **Tipo**: Infra · **Depends on**: BE-38, BE-05 · **Pri**: P0 · **Risco**: High · **Parallel**: Yes · **Release**: A · **Estimativa**: 4.
- **Arquivos**: `backend/commons/api/src/main/java/br/com/fusionlf/ecm/commons/api/tenant/TenantScoped.java` (+ `TenantResolver.java` **já existente**, hoje não usado); criar `backend/commons/impl/src/main/java/br/com/fusionlf/atlas/ecm/impl/context/CompanyContextTenantResolver.java` (implementa `TenantResolver`) e `backend/commons/impl/src/main/java/br/com/fusionlf/atlas/ecm/impl/exception/TenantResourceNotFoundException.java` (404); criar `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/interceptor/TenantContextInterceptor.java`; alterar `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/config/WebMvcConfig.java` (registrar **após** o `PermissionInterceptor`); criar `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/{TenantContextInterceptorIT,TenantScopedRouteSweepIT}.java`.
- **Detalhe técnico**:
  - `@TenantScoped` (anotação, `commons/api`) marca rotas que exigem empresa no contexto.
  - `TenantResolver` (existente) implementado por `CompanyContextTenantResolver` (`commons/impl`) lendo `CompanyContext.getCurrentCompanyId()`.
  - `TenantContextInterceptor` (`security/impl`): em rota `@TenantScoped` sem `companyId` no contexto → **404 uniforme** (`return false`), lançando `TenantResourceNotFoundException` (404, `commons/impl`); registrado **após** o `PermissionInterceptor` no `WebMvcConfig`.
  - `TenantScopedRouteSweepIT`: varredura de `RequestMappingHandlerMapping.getHandlerMethods()` exigindo que **toda** rota `/internal/**` seja `@TenantScoped` **ou** esteja em **allowlist explícita** (cadastro de empresa, auth/login/registrations/accept, actuator/health) — rota nova sem classificação **falha o build**.
- **Critérios de aceite**: rota `@TenantScoped` sem contexto → 404; rota em allowlist passa sem contexto; toda `/internal/**` classificada (sweep verde); interceptor **após** `PermissionInterceptor`.
- **BDD**: `S1` Given rota `@TenantScoped` + contexto de empresa When request Then prossegue · `S2` Given rota `@TenantScoped` sem contexto When request Then **404** (`return false`) · `S3` Given rota `/internal/**` nova sem `@TenantScoped`/allowlist When sweep roda Then **falha o build**.
- **Testes**: `TenantContextInterceptorIT.whenNoTenantContext_then404`; `whenTenantContext_thenProceeds`; `whenAllowlistedWithoutContext_thenProceeds`; `TenantScopedRouteSweepIT.whenUnclassifiedInternalRoute_thenBuildFails`; `whenAllowlist_thenIgnored`.
- **Microtasks**: [ ] M1 `TenantContextInterceptorIT.whenNoTenantContext_then404` falha (interceptor ausente) · [ ] M2 `@TenantScoped` + `CompanyContextTenantResolver` + `TenantResourceNotFoundException` · [ ] M3 `TenantContextInterceptor` registrado após `PermissionInterceptor` no `WebMvcConfig` · [ ] M4 `TenantScopedRouteSweepIT` + allowlist (falha build em rota não classificada).
- **DoD**: guard central ativo; sweep verde; sem contexto → 404.

---

### F1 — Resolução pura (Release A/B)

#### Task BE-13: Records de resolução (`PathNode`, `NodeRef`, `NodeSubject`, `EffectivePermission`, queries)
- **Tipo**: Domain · **Depends on**: BE-03 · **Pri**: P0 · **Risco**: Low · **Parallel**: Yes · **Release**: A · **Estimativa**: 2.
- **Arquivos**: `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/domain/{PathNode,NodeRef,NodeSubject,EffectivePermission,PermissionQuery,PermissionBatchQuery,GrantRequest,GrantView,SubjectRef}.java`.
- **Detalhe técnico**: records da SPEC §4.2; `PathNode(id, depth, inheritPermissions)` **ordenado mais próximo → mais distante** (raiz no fim); `EffectivePermission(level, inherited, sourceResourceId)` (`level == null` = sem acesso); `NodeSubject(companyId, companyUserId, activeGroupIds)` montado 1×/request; `SubjectRef.ofUser/ofGroup/everyone()` com invariante de exatamente 1 sujeito. **Sem o "(se necessários)"** — `PermissionQuery`/`PermissionBatchQuery` fazem parte do entregável (A13).
- **Critérios de aceite**: invariantes validadas no compact constructor; `EffectivePermission` com `@JsonInclude(NON_NULL)` quando exposto em DTO (aplicado em BE-33a).
- **BDD**: `S1` Given `SubjectRef.ofUser(id)` When construir Then 1 sujeito · `S2` Given `SubjectRef` com 2 sujeitos When construir Then exceção de invariante · `S3` Given `EffectivePermission(null)` When serializar Then campo ausente (`NON_NULL`).
- **Testes (A12)**: `SubjectRefTest.whenTwoSubjects_thenThrowInvariant`; `whenEveryone_thenSingleSubject`; `EffectivePermissionTest.whenNullLevel_thenNoAccess`; `whenInherited_thenSourceSet`.
- **Microtasks**: [ ] M1 `SubjectRefTest`/`EffectivePermissionTest` falham (records ausentes) · [ ] M2 records de resolução · [ ] M3 `SubjectRef`/`GrantRequest`/`GrantView` válidos.
- **DoD**: api compila; sem infra.

#### Task BE-14: `NodePermissionResolver` (fold puro de herança)
- **Tipo**: Domain · **Depends on**: BE-13 · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: A · **Estimativa**: 4.
- **Arquivos**: `backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/resolver/NodePermissionResolver.java`; teste `.../resolver/NodePermissionResolverTest.java`.
- **Detalhe técnico**: entrada `(companyId, companyUserId, groupIds, nodes ordenados, grantRows)`; `effective = max(own ∪ ancestrais)` (RN-02); se `node.inheritPermissions=false` → só `own`; ao subir a cadeia, a 1ª ancestral com `inherit=false` **é incluída** e a subida **para** (RN-05); `inherited=true` e `sourceResourceId` quando o vencedor não é o próprio nó; **sem ThreadLocal e sem bypass de plataforma** (ADR-015 — o resolver recebe o `companyId` do contexto e nunca roles de plataforma para ignorar L2).
- **Critérios de aceite**: maximização, parada inclusive, allow-only (sem grant = `null`), fonte do nível.
- **BDD**: `S1` Given U em G1=READ e G2=MANAGE no nó When resolver Then MANAGE · `S2` Given pasta A `inherit=false` When resolver doc em A Then só grants de A (avós ignorados) · `S3` Given nenhum grant When resolver Then nível `null` (allow-only).
- **Testes**: `whenOwnAndAncestorGrants_thenReturnMaxLevel`; `whenNodeBreakInheritance_thenIgnoreAncestors`; `whenAncestorBreak_thenStopAtAncestorInclusive`; `whenNoGrant_thenReturnNullLevel`; `whenWinnerIsAncestor_thenInheritedTrueAndSourceSet`.
- **Microtasks**: [ ] M1 `NodePermissionResolverTest` falha (5 casos) · [ ] M2 fold base + maximização · [ ] M3 parada de herança inclusive · [ ] M4 `inherited`/`sourceResourceId`.
- **DoD**: coverage ≥90% no domínio.

#### Task BE-15a: `NodePermissionService` — core (`resolve`/`effective`/`has`/`require`)
- **Tipo**: API · **Depends on**: BE-04, BE-14 · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: A · **Estimativa**: 2.
- **Arquivos**: criar `backend/access-control/api/src/main/java/br/com/fusionlf/ecm/accesscontrol/api/service/NodePermissionService.java`, `.../api/exception/{NodeAccessDeniedException,GrantNotFoundException,TooManyGrantsException,LastManageRequiredException,InheritanceRequiresOwnGrantException}.java`; criar `backend/access-control/impl/src/main/java/.../service/NodePermissionServiceImpl.java`; teste `.../service/NodePermissionServiceImplTest.java`.
- **Detalhe técnico (A1)**: **NÃO criar** `LastCompanyAdminRequiredException` aqui — ela existe **uma única vez** em `backend/identity/api/src/main/java/br/com/fusionlf/ecm/identity/api/exception/LastCompanyAdminRequiredException.java` (criada por BE-20). Se `access-control` precisar dela, **importa de `identity/api`** (BE-01 já declara a dep); nunca duplicar. Exceções de ACL estendem `BaseException` com HTTP (`403/404/422/409`). `require(subject, type, id, ancestors, minimum)` lança 403 uniforme se `level < mínimo` (RN-03).
- **Critérios de aceite**: `require` lança 403 uniforme; nenhuma query interpolada; nenhuma classe `LastCompanyAdminRequiredException` em `access-control`.
- **BDD**: `S1` Given nível READ e mínimo READ When `require` Then passa · `S2` Given nível `null` When `require` Then 403 (allow-only) · `S3` Given mínimo MANAGE e nível DELETE When `require` Then 403 (cumulativo).
- **Testes**: `whenLevelEqualsMinimum_thenPass`; `whenNoGrant_thenThrow403`; `whenLevelBelowMinimum_thenThrow403`.
- **Microtasks**: [ ] M1 `NodePermissionServiceImplTest` falha (interface/impl ausentes) · [ ] M2 interface + exceptions de ACL (**sem** `LastCompanyAdminRequiredException`) · [ ] M3 impl `resolve`/`effective`/`has`/`require`.
- **DoD**: 403 uniforme; sem exceção duplicada.

#### Task BE-15b: `NodePermissionService` — flag no-op + `resolveBatch` (1 query) — **sem bypass de plataforma (ADR-015)**
- **Tipo**: API · **Depends on**: BE-15a · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: A · **Estimativa**: 2.
- **Arquivos**: alterar `backend/access-control/impl/src/main/java/.../service/NodePermissionServiceImpl.java`; teste `.../service/NodePermissionServiceImplTest.java`.
- **Detalhe técnico**: **não existe bypass de plataforma (ADR-015)**: `PLATFORM_ADMIN`/`PLATFORM_SUPPORT` **não** ignoram L2 — a resolução usa sempre o `companyId` do contexto e role de plataforma **não** concede conteúdo; empresa divergente/ausente → **404** (guard central BE-45). Flag `atlas.acl.enforcement.enabled=false` → `require` no-op (consolida a verificação de **BE-34**); `resolveBatch`/`effectiveLevels` = **1 SQL/página** (SPEC §5.1, `:allNodeIds` distinto, `GROUP BY resource_type, resource_id`), cap 100 (RN-21).
- **Critérios de aceite**: 1 query por `resolveBatch`; **zero ramo de bypass**; flag no-op.
- **BDD**: `S1` Given `PLATFORM_ADMIN` sem grant em empresa cliente When `require(READ)` Then **404** (sem bypass) · `S2` Given empresa divergente do contexto When `resolve` Then **404** · `S3` Given flag `false` When `require` Then no-op (não bloqueia).
- **Testes**: `whenPlatformAdminContentAccess_then404` (revoga `whenPlatformAdmin_thenBypassL2`); `whenForeignCompany_then404`; `whenPlatformSupportWrite_thenForbidden`; `whenFlagDisabled_thenRequireIsNoOp`; `whenBatch_thenSingleQueryCall`.
- **Microtasks**: [ ] M1 testes de flag/batch/negação falham · [ ] M2 **nenhum** bypass (roles de plataforma não concedem conteúdo) + flag no-op · [ ] M3 `resolveBatch` 1 query (cap 100).
- **DoD**: ≥80% service; 1 query/página; zero bypass.

#### Task BE-16: Unit suite F1 (resolver/service/level/converter)
- **Tipo**: Test · **Depends on**: BE-13, BE-15b · **Pri**: P1 · **Risco**: Med · **Parallel**: Yes · **Release**: A · **Estimativa**: 4.
- **Arquivos**: `backend/access-control/impl/src/test/java/.../{resolver,service,converter}/…Test.java` + `.../fake/NodeGrantFake.java`, `.../fake/PathNodeFake.java`.
- **Detalhe técnico**: fakes com `fake()`/`fakeDomain()`; AssertJ; sem Spring/DB; cobrir edge cases (vazio, null, profundidade máxima, `activeGroupIds` vazio).
- **Critérios de aceite**: service ≥80%, domain ≥90%.
- **BDD**: `S1` Given página vazia When resolver batch Then `Map` vazio · `S2` Given `activeGroupIds` vazio When resolver Then só grants USER/EVERYONE · `S3` Given profundidade máxima When fold Then sem estouro de pilha.
- **Testes**: `whenEmptyPage_thenEmptyMap`; `whenNoActiveGroups_thenOnlyUserAndEveryone`; `whenMaxDepth_thenNoStackOverflow`.
- **Microtasks**: [ ] M1 fakes + casos de borda falham · [ ] M2 cobertura de borda · [ ] M3 relatório de coverage.
- **DoD**: coverage atingida.

---

### F2 — L1 (Release A)

#### Task BE-17: `PermissionCatalog` (25 codes × 4 roles, 2 estágios A/B)
- **Tipo**: Infra · **Depends on**: BE-08b · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: A · **Estimativa**: 4.
- **Arquivos**: criar `backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/permission/PermissionCatalog.java` (+ `PermissionCatalogEntry.java` se necessário); teste `backend/security/impl/src/test/java/.../permission/PermissionCatalogTest.java`.
- **Detalhe técnico**: mapa `code → Set<role>` **fonte única**; **estágio A** = R6 (MEMBER só `*_READ`); **estágio B** = + `FOLDER_WRITE`/`FOLDER_MOVE`/`DOCUMENT_WRITE`; estágio por propriedade de rollout (`atlas.acl.l1.stage=A|B`, default `A`); 25 codes conforme SPEC §7.1.
- **Critérios de aceite**: 25 codes presentes; estágio A MEMBER **não** tem code de escrita; `PLATFORM_SUPPORT` só READ; `GROUP_MANAGE_MEMBERS` fora de MEMBER (D-S5).
- **BDD**: `S1` Given estágio A When consultar MEMBER Then só `*_READ` · `S2` Given estágio B When consultar MEMBER Then `FOLDER_WRITE`/`FOLDER_MOVE`/`DOCUMENT_WRITE` presentes · `S3` Given MEMBER When consultar `GROUP_MANAGE_MEMBERS` Then ausente.
- **Testes**: `whenCatalog_thenAll25CodesPresent`; `whenStageA_thenMemberHasNoWriteCode`; `whenStageB_thenMemberHasWriteCodes`; `whenPlatformSupport_thenOnlyReadCodes`.
- **Microtasks**: [ ] M1 `PermissionCatalogTest` falha (catálogo ausente) · [ ] M2 25 codes mapeados · [ ] M3 estágios A/B.
- **DoD**: catálogo 25/25; estágios testados.

#### Task BE-18: `PermissionEvaluator` + `PermissionInterceptor` fail-closed
- **Tipo**: Infra · **Depends on**: BE-17 · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: A · **Estimativa**: 4.
- **Arquivos**: criar `backend/security/impl/src/main/java/.../permission/PermissionEvaluator.java`; alterar `backend/security/impl/src/main/java/.../interceptor/PermissionInterceptor.java`; atualizar `backend/security/impl/src/test/java/.../interceptor/PermissionInterceptorTest.java`.
- **Detalhe técnico**: após `required != null`, resolver roles do principal/`CompanyContext.getCurrentRoles()` e confrontar com o catálogo; sem interseção → **403 uniforme**; **code desconhecido → nega + `log.error`** (fail-closed); `HandlerMethod` nulo e `OPTIONS` pass-through; endpoints públicos sem `@HasPermission` intocados.
- **Critérios de aceite**: 403 uniforme preservado; code desconhecido nunca libera.
- **BDD**: `S1` Given role com o code When request Then passa · `S2` Given role sem o code When request Then 403 · `S3` Given code desconhecido When request Then 403 + `log.error`.
- **Testes**: `whenRoleHasCode_thenPass`; `whenRoleLacksCode_then403`; `whenUnknownCode_then403AndLogError`; `whenNoHandlerMethod_thenPass`; `whenOptions_thenPass`.
- **Microtasks**: [ ] M1 `PermissionInterceptorTest` falha (fail-closed) · [ ] M2 evaluator · [ ] M3 interceptor consulta catálogo + testes.
- **DoD**: testes verdes; zero bypass.

#### Task BE-19a: `L1EnforcementIT` — matriz 25 codes × roles por requisição
- **Tipo**: Test · **Depends on**: BE-18 · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: A · **Estimativa**: 2.
- **Arquivos**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/L1EnforcementIT.java`.
- **Detalhe técnico**: para cada um dos 25 codes, requisição autenticada com role sem o code → 403; com role → passa; code desconhecido → 403 fail-closed.
- **Critérios de aceite**: 25/25 com o estágio ativo (A).
- **BDD**: `S1` Given `COMPANY_ADMIN` When request com o code Then passa · `S2` Given SEM o code When request Then 403 · `S3` Given code desconhecido When request Then 403 fail-closed.
- **Testes (A12)**: `whenRoleHasCode_then200`; `whenRoleLacksCode_then403`; `whenUnknownCode_then403`.
- **Microtasks**: [ ] M1 matriz 25 codes × roles falha (interceptor ausente) · [ ] M2 rodar.
- **DoD**: 25/25 verde.

#### Task BE-19b: `L1EnforcementIT` — varredura estática de `@HasPermission` em `/internal/**`
- **Tipo**: Test · **Depends on**: BE-19a · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: A · **Estimativa**: 2.
- **Arquivos**: estender `.../it/security/L1EnforcementIT.java` (método de varredura).
- **Detalhe técnico**: **varredura estática (RF-SEC-E1-01/S1)**: `RequestMappingHandlerMapping.getHandlerMethods()` filtra paths `/internal/**` e assere `@HasPermission` (método ou classe), com allowlist explícita (login, registrations, accept, actuator/health).
- **Critérios de aceite**: varredura falha se um endpoint `/internal/**` nascer sem anotação.
- **BDD**: `S1` Given todos os `/internal/**` anotados When varrer Then verde · `S2` Given handler de teste sem `@HasPermission` When varrer Then falha · `S3` Given path na allowlist When varrer Then ignorado.
- **Testes (A12)**: `whenInternalEndpointWithoutHasPermission_thenFail`; `whenAllowlistedPublic_thenIgnored`.
- **Microtasks**: [ ] M1 varredura falha (detecta endpoint sem anotação em handler de teste) · [ ] M2 allowlist + rodar.
- **DoD**: teste-guarda anti-regressão de G-19.

#### Task BE-20: Guarda `LAST_COMPANY_ADMIN_REQUIRED` (409) + papel PLATFORM imutável (400)
- **Tipo**: API · **Depends on**: **BE-11b, BE-18** (A4) · **Pri**: P0 · **Risco**: Med · **Parallel**: Yes · **Release**: A · **Estimativa**: 3.
- **Arquivos**: alterar `backend/identity/impl/src/main/java/br/com/fusionlf/ecm/identity/impl/service/CompanyUserServiceImpl.java` (`update:340-380`); criar/estender `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/identity/CompanyUserControllerIT.java`; **criar `backend/identity/api/src/main/java/br/com/fusionlf/ecm/identity/api/exception/LastCompanyAdminRequiredException.java` (classe única — A1)**.
- **Detalhe técnico**: **antes** do `deleteByCompanyUserId`, dentro da transação, contar `COMPANY_ADMIN` ativos (`status='ACTIVE'`) do tenant; se a operação deixaria zero → **409 `LAST_COMPANY_ADMIN_REQUIRED`** (RN-16). `roleIds` com `RoleType.PLATFORM` → **400** (RN-17; `resolveCompanyRoles:392-394` já lança `DomainException` — aqui fixa-se o HTTP). Depende de BE-11b (`CompanyUserControllerIT` migrado) e BE-18 (L1 ativo no `PUT`).
- **Critérios de aceite**: remover/alterar o último admin → 409; atribuir `PLATFORM_ADMIN` → 400; estados `INACTIVE`/`BLOCKED`/`REMOVED` não contam.
- **BDD**: `S1` Given tenant com 1 `COMPANY_ADMIN` When PUT remove o papel Then 409 · `S2` Given 2 admins When remover 1 Then 200 · `S3` Given `roleIds` com `PLATFORM_ADMIN` When PUT Then 400.
- **Testes**: `whenRemovingLastActiveAdmin_thenThrow409`; `whenAssigningPlatformRole_thenReject400`; `whenOtherAdminExists_thenAllow`.
- **Microtasks**: [ ] M1 IT 409 falha · [ ] M2 guarda de contagem dentro da transação + exception única em `identity/api` · [ ] M3 papel PLATFORM 400 + IT.
- **DoD**: lockout administrativo impossível; exceção única.

#### Task BE-40: Swagger/OpenAPI desabilitado/protegido fora de `dev` (resolve TD-ACL-P1-01) (PM-P2)
- **Tipo**: Infra · **Depends on**: BE-18 · **Pri**: P0 · **Risco**: Med · **Parallel**: Yes · **Release**: A · **Estimativa**: 3.
- **Arquivos**: alterar `backend/bootstrap/src/main/resources/application.properties` (+ `application-prod.properties` se existir) e `backend/security/impl/.../config/SecurityConfig.java`; criar IT `backend/bootstrap/src/test/java/.../it/security/SwaggerAccessIT.java`.
- **Detalhe técnico**: `springdoc.api-docs.enabled=${SPRINGDOC_ENABLED:false}` fora do profile `dev` **ou** rotas `/v3/api-docs/**` + `/swagger-ui/**` sob autenticação (role/`@HasPermission`). Fecha o débito **TD-ACL-P1-01** (G-01) — o DoD "zero P1 no domínio" passa a valer para o E1.
- **Critérios de aceite**: profile != `dev` → `/v3/api-docs` responde 401/403 sem token (ou 404 desabilitado); profile `dev` → acessível; nenhum `permitAll` residual em prod.
- **BDD**: `S1` Given profile prod When GET `/v3/api-docs` sem token Then 401/403 (ou 404) · `S2` Given profile dev When GET `/v3/api-docs` Then 200 · `S3` Given token válido em prod protegido When GET Then 200 (se sob auth).
- **Testes**: `whenProdAndNoToken_thenUnauthorizedOrNotFound`; `whenDev_thenApiDocsAvailable`.
- **Microtasks**: [ ] M1 IT de boot falha (Swagger exposto) · [ ] M2 propriedade por profile/proteção por auth · [ ] M3 IT 401/403 verde.
- **DoD**: TD-ACL-P1-01 fechado no E1.

#### Task BE-21: Casos de segurança L1 (S6#18/19/20) + `TestAuthHelper.loginAs`
- **Tipo**: Test · **Depends on**: BE-19b, BE-20 · **Pri**: P1 · **Risco**: Med · **Parallel**: Yes · **Release**: A · **Estimativa**: 3.
- **Arquivos**: estender `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/L1EnforcementIT.java` (+ `TestAuthHelper`).
- **Detalhe técnico (ADR-015)**: **S6#18** `PLATFORM_ADMIN` sem grant/contexto em **conteúdo de cliente** → **404** (sem bypass L2); **S6#19** `PLATFORM_SUPPORT` em conteúdo de cliente → **404** (READ) / 403 em WRITE por L1 (sem "READ cross-tenant"); **S6#20** MEMBER com `FOLDER_WRITE` e L2 desligado → asserta o **estágio ativo** (A → 403; B+flag on → 200).
- **Critérios de aceite**: 3 casos verdes e alinhados ao estágio; negações via **404 uniforme**.
- **BDD**: `S1` Given `PLATFORM_ADMIN` sem grant em conteúdo de cliente When GET nó Then **404** · `S2` Given `PLATFORM_SUPPORT` em conteúdo de cliente When GET/WRITE Then **404** · `S3` Given MEMBER estágio A com `FOLDER_WRITE` When request Then 403 (transitório documentado).
- **Testes (A12)**: `whenPlatformAdminWithoutGrant_then404` (revoga `..._then200`); `whenPlatformSupportContentAccess_then404`; `whenMemberFolderWriteStageA_then403`.
- **Microtasks**: [ ] M1 `loginAs(role)` por 4 roles falha (helper) · [ ] M2 casos 18/19/20 (18/19 com **404**).
- **DoD**: matriz L1×L2 documentada por teste; nenhum bypass de plataforma.

---

### F3 — Escrita de grants (Release B)

#### Task BE-22: `V20260912002__inherit_permissions.sql` + colunas + pins
- **Tipo**: Data · **Depends on**: BE-03 · **Pri**: P0 · **Risco**: Med · **Parallel**: No · **Release**: B · **Estimativa**: 3.
- **Arquivos**: criar `backend/document/dbupdate/src/main/resources/db/migration/document/V20260912002__inherit_permissions.sql`; alterar `backend/document/impl/src/main/java/.../entity/{FolderEntity,DocumentEntity}.java`; alterar `SchemaAlignmentTest` (pins `folders.inherit_permissions`, `documents.inherit_permissions`).
- **Detalhe técnico**: `ALTER TABLE folders/documents ADD COLUMN IF NOT EXISTS inherit_permissions BOOLEAN NOT NULL DEFAULT TRUE`; entities com `@Column(name="inherit_permissions", nullable=false)`.
- **Critérios de aceite**: migration aplicada; `SchemaAlignmentTest` verde com os 2 pins.
- **BDD**: `S1` Given migration aplicada When gate roda Then pins verdes · `S2` Given coluna ausente (mutação) When gate roda Then falha · `S3` Given linha antiga When `SELECT` Then `TRUE` (default).
- **Testes**: `SchemaAlignmentTest.whenInheritPermissionsRegistered_thenBothPinsGreen`.
- **Microtasks**: [ ] M1 gate com pins falha (migration ausente) · [ ] M2 SQL + colunas nas entities · [ ] M3 gate verde.
- **DoD**: gate verde; herança disponível.

#### Task BE-23a: `NodeGrantService` — `list`/`replace` (advisory lock + 409) + tenancy do sujeito
- **Tipo**: API · **Depends on**: BE-04, BE-06, BE-15b, BE-22 · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: B · **Estimativa**: 2.
- **Arquivos**: criar `backend/access-control/api/.../service/NodeGrantService.java`; criar `backend/access-control/impl/.../service/NodeGrantServiceImpl.java`; teste `.../service/NodeGrantServiceImplTest.java`.
- **Detalhe técnico**: `list` (exige MANAGE — chamada no service/controller), `replace` (substituição transacional + `pg_advisory_xact_lock(hashtext(companyId||':'||type||':'||id))` + 409 idempotente em colisão `uq_node_grant_*` + `LAST_MANAGE_REQUIRED` reverificado **dentro** do lock); sujeito de outro tenant → 404 uniforme (RN-11/RN-20). Usa **`ResourceType`** (nome canônico).
- **Critérios de aceite**: idempotência; nenhum 500 em concorrência; `LAST_MANAGE_REQUIRED` sob lock; tenancy do sujeito validada; índice `(company_id, …)` em toda query (RN-20).
- **BDD**: `S1` Given nó `inherit=false` com 1 MANAGE When PUT remove Then 409 `LAST_MANAGE_REQUIRED` · `S2` Given 2 PUTs concorrentes When executar Then estado final consistente (último writer, sem grants parciais) · `S3` Given `subject_group_id` de outro tenant When PUT Then 404 uniforme.
- **Testes**: `whenReplace_thenIdempotent`; `whenDeleteLastManageOnBreak_thenThrow409`; `whenSubjectOtherTenant_thenNotFound`; `whenUniqueViolation_thenMaps409`.
- **Microtasks**: [ ] M1 `NodeGrantServiceImplTest` (replace/idempotência/tenancy) falha · [ ] M2 interface + guards + tenancy · [ ] M3 `replace` advisory lock + 409 + `LAST_MANAGE` sob lock.
- **DoD**: unit verde; nenhuma query interpolada.

#### Task BE-23b: `NodeGrantService` — `setInheritance` (dupla validação) + `deleteAllForResources` + cap 200 + log S3
- **Tipo**: API · **Depends on**: BE-23a · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: B · **Estimativa**: 2.
- **Arquivos**: alterar `backend/access-control/impl/.../service/NodeGrantServiceImpl.java`; criar `backend/access-control/api/.../service/RootGrantSeeder.java` (interface); teste `.../service/NodeGrantServiceImplTest.java`.
- **Detalhe técnico**: `setInheritance` (dupla validação MANAGE nó+pai + ≥1 grant próprio — RN-15); `deleteAllForResources` (C2, `Collection<UUID>`); cap **200 grants** → 422 `TOO_MANY_GRANTS` (RN-14); log estruturado `acl_action=… actorCompanyId=… actorCompanyUserId=… resourceType=… resourceId=… action=…` (S3/RF-SEC-E1-04); publica `NodeGrantsReset` via publisher de BE-37.
- **Critérios de aceite**: break-inheritance com dupla validação; 201 grants → 422; delete em massa por `Collection<UUID>`; log emitido.
- **BDD**: `S1` Given `inherit=false` sem grant próprio When PUT Then 422 `INHERITANCE_REQUIRES_OWN_GRANT` · `S2` Given break sem MANAGE no pai When PUT Then 403 `INHERITANCE_REQUIRES_MANAGE_BOTH` · `S3` Given 201 grants When PUT Then 422 `TOO_MANY_GRANTS`.
- **Testes**: `whenSetInheritanceWithoutOwnGrant_thenThrow422`; `whenSetInheritanceWithoutManageBoth_thenForbidden`; `whenReplaceOver200_thenThrow422`; `whenDeleteAllForResources_thenRemoveBothTypes`.
- **Microtasks**: [ ] M1 testes de herança/cap falham · [ ] M2 `setInheritance` (nó+pai, ≥1 próprio) · [ ] M3 `deleteAllForResources` + cap 200 + log S3 + `NodeGrantsReset`.
- **DoD**: unit verde; log estruturado emitido.

#### Task BE-39: `V20260912007__processed_event.sql` + `ProcessedEventStore` (idempotência) (A3)
- **Tipo**: Data · **Depends on**: BE-23a · **Pri**: P0 · **Risco**: Med · **Parallel**: Yes · **Release**: B · **Estimativa**: 2.
- **Arquivos**: criar `backend/access-control/dbupdate/src/main/resources/db/migration/access-control/V20260912007__processed_event.sql`; criar `backend/access-control/impl/.../entity/ProcessedEventEntity.java`, `.../repository/ProcessedEventRepository.java`, `.../idempotency/ProcessedEventStore.java`; teste `.../idempotency/ProcessedEventStoreTest.java`.
- **Detalhe técnico**: tabela `processed_event` (`event_id`/`idempotency_key` **PK**, `consumer` VARCHAR NOT NULL, `processed_at` TIMESTAMPTZ NOT NULL); `ProcessedEventStore.markProcessed(key, consumer)` com `INSERT ... ON CONFLICT DO NOTHING` retornando `true` se inseriu; base do "evento duplicado = no-op" de BE-25. **Store persistido (não in-memory)** — decisão registrada; dispensa débito.
- **Critérios de aceite**: reentrega do mesmo `idempotencyKey` = **no-op**; nenhuma dependência de estado em memória (sobrevive a restart).
- **BDD**: `S1` Given chave nova When `markProcessed` Then true · `S2` Given chave já processada When `markProcessed` Then false (no-op) · `S3` Given 2 consumers distintos When mesma chave Then cada um processa 1× (PK por `consumer` não colide indevidamente).
- **Testes**: `whenNewKey_thenProcessed`; `whenDuplicateKey_thenNoOp`; `ProcessedEventStoreIT` (reentrega com PG real em BE-25).
- **Microtasks**: [ ] M1 teste de reentrega falha (store ausente) · [ ] M2 migration `V20260912007` + entity/repository · [ ] M3 `ProcessedEventStore` (`ON CONFLICT DO NOTHING`) + no-op.
- **DoD**: idempotência persistida; reentrega = no-op.

#### Task BE-24: `RootGrantSeeder` + hook de criação de tenant
- **Tipo**: Infra · **Depends on**: BE-23b · **Pri**: P0 · **Risco**: High · **Parallel**: Yes · **Release**: B · **Estimativa**: 4.
- **Arquivos**: criar `backend/access-control/impl/.../seed/RootGrantSeederImpl.java`; alterar o ponto de criação de tenant (`backend/registration/impl/.../RegistrationServiceImpl.java` **ou** `backend/company/impl/.../service/CompanyServiceImpl.java` — decidir pelo módulo que já depende de `document`); teste `.../seed/RootGrantSeederImplTest.java`.
- **Detalhe técnico**: `seedRoot(companyId, rootFolderId, creatorCompanyUserId)` = `EVERYONE→READ` + `COMPANY_ADMIN→MANAGE` (todos os memberships ativos com role COMPANY_ADMIN) + fallback criador (`MANAGE`), idempotente (`ON CONFLICT`/existência).
- **Critérios de aceite**: tenant novo nasce com root acessível; sem duplicatas em reexecução; **nunca** deixa tenant sem `EVERYONE→READ`.
- **BDD**: `S1` Given tenant novo com admin When criar root Then `EVERYONE→READ` + admin `MANAGE` · `S2` Given sem admin When criar root Then criador recebe `MANAGE` · `S3` Given seeder executado 2× When repetir Then sem duplicatas.
- **Testes**: `whenSeedRoot_thenEveryoneReadAndAdminManage`; `whenTenantWithoutAdmin_thenCreatorFallback`; `whenExistingGrants_thenNoDuplicates`.
- **Microtasks**: [ ] M1 `RootGrantSeederImplTest` falha (seeder ausente) · [ ] M2 seeder idempotente + hook no fluxo de criação de tenant · [ ] M3 unit.
- **DoD**: tenant novo sem lockout.

#### Task BE-25: `MembershipGrantRevocationListener` (`MemberRemoved` + `GroupDeleted`) + idempotência
- **Tipo**: Infra · **Depends on**: BE-06, BE-23a, BE-37, BE-39 · **Pri**: P0 · **Risco**: High · **Parallel**: Yes · **Release**: B · **Estimativa**: 4.
- **Arquivos**: criar `backend/access-control/impl/.../listener/MembershipGrantRevocationListener.java`; teste `.../listener/MembershipGrantRevocationListenerTest.java`; IT de reentrega `.../it/accesscontrol/MembershipRevocationIT.java`.
- **Detalhe técnico (decisão A-P1 resolvida)**: `MemberRemoved` (publicado por **`GroupMemberServiceImpl`**) → **NÃO apagar grants diretos do usuário**; apenas os grants **do grupo** deixam de ser efetivos (a remoção do grupo já corta a efetividade) e os grants diretos **permanecem**. Apenas `GroupDeleted` revoga os grants **do grupo** em massa. Idempotência via `ProcessedEventStore` (BE-39) por `idempotencyKey`; revogação de evento **força** remoção (sem bloquear por 409, decisão registrada).
- **Critérios de aceite**: efeito imediato (sem cache) na requisição seguinte; reprocessar 2× = mesmo resultado; grants diretos preservados em `MemberRemoved`.
- **BDD**: `S1` Given membro removido do grupo When requests subsequentes Then 403 pelo grant de grupo (direto preservado) · `S2` Given grupo deletado When replay Then mesmo estado (idempotente) · `S3` Given evento duplicado When processar 2× Then no-op (store) sem erro.
- **Testes**: `whenMemberRemoved_thenGroupGrantsIneffectiveAndDirectPreserved`; `whenGroupDeleted_thenGroupGrantsBulkRevoked`; `whenDuplicateEvent_thenNoOp` (store).
- **Microtasks**: [ ] M1 teste do listener falha (revogação por evento) · [ ] M2 listener `@EventListener` `MemberRemoved`/`GroupDeleted` + `ProcessedEventStore` (BE-39) · [ ] M3 revogação em massa + testes de reentrega.
- **DoD**: revogação por evento testada; idempotência persistida.

#### Task BE-26: `V20260912006__backfill_root_grants.sql` (3 blocos + WARN)
- **Tipo**: Data · **Depends on**: BE-24 · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: B · **Estimativa**: 4.
- **Arquivos**: criar `backend/access-control/dbupdate/src/main/resources/db/migration/access-control/V20260912006__backfill_root_grants.sql`.
- **Detalhe técnico**: SPEC §10.1 — bloco 1 `EVERYONE→READ` (root `code='ROOT'`), bloco 2 `COMPANY_ADMIN→MANAGE` (join `company_user_role` + `role.code='COMPANY_ADMIN'` + `status='ACTIVE'`), bloco 3 fallback criador (`company.created_by` → `company_user.user_id`), bloco 3b `DO $$ … RAISE WARNING 'acl_seed=NO_ADMIN …'`; tudo `ON CONFLICT DO NOTHING`.
- **Critérios de aceite**: todo tenant com `EVERYONE→READ`; nenhum tenant sem MANAGE (senão WARN explícito); reexecução idempotente.
- **BDD**: `S1` Given tenant com `COMPANY_ADMIN` When backfill Then EVERYONE→READ + admin MANAGE · `S2` Given tenant sem admin When backfill Then criador MANAGE · `S3` Given tenant sem admin e sem criador When backfill Then WARN `NO_ADMIN` + mantém apenas EVERYONE→READ.
- **Testes**: verificação SQL (contagem por tenant) + `BackfillRootGrantsIT` (via BE-29a) assertando `EVERYONE→READ` em 100% dos tenants.
- **Microtasks**: [ ] M1 verificação SQL falha (backfill ausente) · [ ] M2 3 blocos + bloco 3b WARN · [ ] M3 contagem por tenant.
- **DoD**: backfill verificável; nenhum tenant sem READ.

#### Task BE-27a: Contratos P1–P8 — DTOs + mapper + `@Valid` (sem controller ainda)
- **Tipo**: API · **Depends on**: BE-23b, BE-18 · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: B · **Estimativa**: 2.
- **Arquivos**: criar `backend/access-control/web/internal/src/main/java/br/com/fusionlf/ecm/accesscontrol/web/internal/dto/{GrantSaveItemDTO,GrantSaveRequestDTO,GrantListResponseDTO,GrantViewDTO,InheritancePatchDTO}.java`, `.../mapper/NodePermissionWebMapper.java`; teste `.../mapper/NodePermissionWebMapperTest.java`.
- **Detalhe técnico**: DTOs com `@Valid` + `@AssertTrue isSubjectConsistent()` (C21); cap `@Size(max=200)`; mapper com construtor privado + `of()` (sem MapStruct). Congela os contratos usados pelo frontend (mock no Release A) e pela integração real (Release B).
- **Critérios de aceite**: `@Valid` em todo input; `@AssertTrue` rejeita sujeito inconsistente; `@Size(max=200)`.
- **BDD**: `S1` Given DTO com 1 sujeito When validar Then ok · `S2` Given DTO com 2 sujeitos When validar Then falha (`isSubjectConsistent`) · `S3` Given DTO com 201 itens When validar Then falha (`@Size`).
- **Testes**: `whenSingleSubject_thenValid`; `whenTwoSubjects_thenInvalid`; `when201Items_thenInvalid`; `whenMapperRoundTrip_thenSameValues`.
- **Microtasks**: [ ] M1 `NodePermissionWebMapperTest` + validação falham · [ ] M2 DTOs + mapper `of()` · [ ] M3 `@Valid`/`@AssertTrue`/`@Size`.
- **DoD**: contratos congelados; validação verde.

#### Task BE-27b: Controllers P1–P8 + `@HasPermission` + error codes + log S3
- **Tipo**: API · **Depends on**: BE-27a · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: B · **Estimativa**: 2.
- **Arquivos**: criar `backend/access-control/web/internal/src/main/java/br/com/fusionlf/ecm/accesscontrol/web/internal/controller/{NodePermissionController,DocumentPermissionController}.java`.
- **Detalhe técnico**: paths `/internal/folders/{id}/permissions` e `/internal/documents/{id}/permissions` (sem `/v1`); `@HasPermission` P1/P5=`*_READ`, P2/P3/P4/P6/P7/P8=`*_WRITE`; L2 MANAGE no GET (P1/P5); log estruturado S3.
- **Critérios de aceite**: 8 endpoints; `@HasPermission` em todos incl. GET; GET exige MANAGE (C5/RN-19); erros mapeados (403/404/409/422).
- **BDD**: `S1` Given `COMPANY_ADMIN` When P2 PUT Then 200 · `S2` Given role sem `*_WRITE` When P2 PUT Then 403 · `S3` Given GET com apenas READ When P1 Then 403 (RN-19).
- **Testes**: matriz de contrato coberta por `NodePermissionIT` (BE-29a).
- **Microtasks**: [ ] M1 contrato P1–P8 falha (controllers ausentes) · [ ] M2 controllers + `@HasPermission` · [ ] M3 error codes + log S3.
- **DoD**: 8/8 mapeados.

#### Task BE-28: Unit suite F3 (grants/seeder/listener/mapper)
- **Tipo**: Test · **Depends on**: BE-27b · **Pri**: P1 · **Risco**: Med · **Parallel**: Yes · **Release**: B · **Estimativa**: 4.
- **Arquivos**: `backend/access-control/impl/src/test/java/.../{service,seed,listener,idempotency}/…Test.java` + `backend/access-control/web/internal/src/test/java/.../mapper/NodePermissionWebMapperTest.java`.
- **Detalhe técnico**: mocks de repositório/eventos; converters/mappers via instância real (`of()`), nunca mock.
- **Critérios de aceite**: service ≥80%, domain ≥90%.
- **BDD**: `S1` Given mock de repo vazio When `list` Then lista vazia · `S2` Given listener com evento duplicado When processar Then no-op · `S3` Given mapper com DTO nulo When `toDomain` Then `null`/exceção de domínio.
- **Testes**: `whenRepoEmpty_thenEmptyList`; `whenDuplicateEvent_thenNoOp`; `whenNullDto_thenDomainException`.
- **Microtasks**: [ ] M1 unit falha (classes novas) · [ ] M2 coverage.
- **DoD**: coverage.

#### Task BE-29a: `NodePermissionIT` — matriz P1–P8 + erros (400/401/403/404/409/422)
- **Tipo**: Test · **Depends on**: BE-26, BE-27b · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: B · **Estimativa**: 2.
- **Arquivos**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/NodePermissionIT.java`.
- **Detalhe técnico**: matriz P1–P8 × (200/201/204 + 400/401/403/404/409/422) + cross-tenant 404 uniforme + `EVERYONE` cross-tenant + `GET sem MANAGE → 403` (S6#9) + `201 grants → 422` (RN-14) + `DELETE grant de outro nó → 404` + `inherit=false sem grant → 422` + break sem MANAGE no pai → 403. **`DocumentPermissionIT` NÃO pertence a esta task — dono é BE-36 (A14).**
- **Critérios de aceite**: cobertura da matriz; zero H2/standalone/deleteAll.
- **BDD**: `S1` Given payload válido When P2 PUT Then 200/201 · `S2` Given `size` inválido/`level=5` When PUT Then 400/422 · `S3` Given ID de outro tenant When P1 GET Then 404.
- **Testes**: `whenPutGrant_then201`; `whenGetWithReadOnly_then403`; `when201Grants_then422`; `whenCrossTenant_then404`.
- **Microtasks**: [ ] M1 matriz P1–P8 falha · [ ] M2 erros 400/401/403/404/409/422 · [ ] M3 rodar.
- **DoD**: IT verde; matriz rastreada.

#### Task BE-29b: `NodePermissionIT` — 20 casos de segurança + concorrência + eventos
- **Tipo**: Test · **Depends on**: BE-29a · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: B · **Estimativa**: 2.
- **Arquivos**: estender `.../it/accesscontrol/NodePermissionIT.java`.
- **Detalhe técnico**: 20 casos da SPEC §11.3 (IDOR, herança barrada, break sem MANAGE, `EVERYONE` cross-tenant, revogação por evento, escalada por grupo, GET sem MANAGE, 201→422, DELETE de outro nó, `inherit=false` sem grant, break sem MANAGE no pai, **PUT concorrente S6#15**, `MemberRemoved`/`GroupDeleted` efeito imediato).
- **Critérios de aceite**: 20/20 rastreados.
- **BDD**: `S1` Given dois PUT concorrentes When executar Then estado consistente (S6#15) · `S2` Given `MemberRemoved` When request seguinte Then 403 · `S3` Given `EVERYONE` de outro tenant When resolver Then sem acesso.
- **Testes**: `whenConcurrentPut_thenConsistentFinalState`; `whenMemberRemoved_thenNextRequest403`; `whenGroupDeleted_thenNextRequest403`; `whenEveryoneOtherTenant_thenNoAccess`.
- **Microtasks**: [ ] M1 casos 1–17 falham · [ ] M2 concorrência + eventos · [ ] M3 rodar.
- **DoD**: casos 1–20 verdes.

---

### F4 — Integração `document` (Release B)

#### Task BE-30a: `AclContextAssembler` — `NodeSubject` + `List<PathNode>` 1×/request
- **Tipo**: API · **Depends on**: BE-23b, BE-27b · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: B · **Estimativa**: 2.
- **Arquivos**: criar `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/acl/AclContextAssembler.java`; teste `.../acl/AclContextAssemblerTest.java`.
- **Detalhe técnico**: `NodeSubject(companyId, companyUserId, activeGroupIds)` montado **1×/request** via `GroupMembershipQuery.findActiveGroupIds`; `List<PathNode>` de `folders.path` (mais próximo → mais distante, raiz no fim) + `inherit_permissions` por id; sem bean request-scoped/`@Cacheable` (C14).
- **Critérios de aceite**: 1 query de grupos por request; ordem do `PathNode` correta; `PathNode` do alvo com `inheritPermissions` real do banco (`folders`/`documents.inherit_permissions`).
- **BDD**: `S1` Given usuário em 2 grupos ACTIVE When montar Then `activeGroupIds` = 2 · `S2` Given `company_user_id` ausente When montar Then exceção/403 (não NPE) · `S3` Given path de 3 níveis When montar Then ordem raiz-no-fim.
- **Testes**: `whenTwoActiveGroups_thenSubjectHasTwoIds`; `whenNoCompanyUser_thenFailClosed`; `whenDeepPath_thenOrderedRootLast`.
- **Microtasks**: [ ] M1 `AclContextAssemblerTest` falha · [ ] M2 assembler (`NodeSubject` + `PathNode`).
- **DoD**: montagem 1×/request; sem N+1.

#### Task BE-30b: `require` em `FolderServiceImpl` (9 métodos) + auto-grant do criador
- **Tipo**: API · **Depends on**: BE-30a · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: B · **Estimativa**: 2.
- **Arquivos**: alterar `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/FolderServiceImpl.java`; alterar `backend/document/api/src/main/java/.../service/FolderService.java` (se necessário).
- **Detalhe técnico**: ordem **RN-08** (load com `companyId` → 404 tenancy → `require(min)` → 403) em `findById`, `filter`, `children`, `tree`, `breadcrumb`, `documentsInFolder`, `rename`, `move`, `delete`; auto-grant `MANAGE` ao `companyUserId` do criador na `create` (mesma transação).
- **Critérios de aceite**: nenhuma resolução por item; 403 uniforme; criador acessa o nó criado.
- **BDD**: `S1` Given usuário com READ When `findById` Then 200 · `S2` Given usuário sem grant When `rename` Then 403 · `S3` Given criador When `create` Then MANAGE auto-concedido.
- **Testes**: `whenUserWithRead_thenFindByIdOk`; `whenNoGrant_thenRename403`; `whenCreate_thenCreatorAutoGrantManage`.
- **Microtasks**: [ ] M1 `FolderServiceImplTest` (require/ordem RN-08) falha · [ ] M2 `require` nos 9 métodos (ordem RN-08) · [ ] M3 auto-grant na create.
- **DoD**: folders gated; sem N+1.

#### Task BE-31a: `require` em `DocumentServiceImpl` — leitura/escrita core
- **Tipo**: API · **Depends on**: BE-30b · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: B · **Estimativa**: 2.
- **Arquivos**: alterar `backend/document/impl/src/main/java/.../service/DocumentServiceImpl.java`.
- **Detalhe técnico**: `require` em `findById`, `filter`, `update`, `delete`, `changeStatus`, `download`; ordem RN-08.
- **Critérios de aceite**: 403 uniforme na ordem RN-08; nenhuma listagem sem `require`.
- **BDD**: `S1` Given usuário com READ When `findById` Then 200 · `S2` Given usuário sem grant When `update` Then 403 · `S3` Given cross-tenant When `findById` Then 404 (não 403).
- **Testes**: `whenReadGrant_thenFindByIdOk`; `whenNoGrant_thenUpdate403`; `whenCrossTenant_then404`.
- **Microtasks**: [ ] M1 `DocumentServiceImplTest` (require core) falha · [ ] M2 `require` nos métodos core (ordem RN-08).
- **DoD**: documentos gated no core.

#### Task BE-31b: `DocumentServiceImpl`/`DocumentVersionServiceImpl` — RF14 + versões + auto-grant
- **Tipo**: API · **Depends on**: BE-31a · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: B · **Estimativa**: 2.
- **Arquivos**: alterar `backend/document/impl/src/main/java/.../service/{DocumentServiceImpl,DocumentVersionServiceImpl}.java`.
- **Detalhe técnico**: `require` em `createVersion`, `listVersions`, `findVersion`, `restore`, `openContent`; **RF14**: status `DRAFT` + usuário só READ → **404 uniforme**; auto-grant do criador na `create`.
- **Critérios de aceite**: draft invisível para READ; autor enxerga o próprio draft; ordem RN-08.
- **BDD**: `S1` Given doc DRAFT e U só READ When GET Then 404 · `S2` Given autor do doc When GET Then 200 · `S3` Given cross-tenant When GET Then 404 (não 403).
- **Testes**: `whenDraftAndOnlyRead_thenThrowNotFound`; `whenCreator_thenAutoGrantManage`; `whenVersionListWithoutGrant_then403`.
- **Microtasks**: [ ] M1 testes RF14/versões falham · [ ] M2 RF14 (DRAFT + READ → 404) · [ ] M3 auto-grant + versões/`openContent`.
- **DoD**: RF14 verde.

#### Task BE-32a: Subtree CTE recursiva + lock determinístico no `doMove`
- **Tipo**: API · **Depends on**: BE-30b · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: B · **Estimativa**: 2.
- **Arquivos**: alterar `backend/document/impl/.../service/FolderServiceImpl.java` (`doMove:342+`, `MAX_LOCK_RETRIES=3`), `.../repository/FolderRepository.java` (CTE recursiva), `.../repository/DocumentRepository.java` (ids por pasta).
- **Detalhe técnico**: ordem vinculante ADR-014: `lockForUpdate(nó)` → recompute path → **lock da subtree** (`FOR UPDATE` por nó em ordem `id` ASC **ou** `pg_advisory_xact_lock`); recursive CTE sobre `folders.parent_id` para coletar `folderIds`+`documentIds`.
- **Critérios de aceite**: lock determinístico impede TOCTOU; CTE retorna subtree completa.
- **BDD**: `S1` Given subtree de 3 pastas When CTE Then 3 ids + docs · `S2` Given grant concorrente durante o lock When mover Then nenhum grant sobrevive (lock) · `S3` Given falha de lock após 3 retries When mover Then erro com o comportamento vigente (sem novo HTTP code).
- **Testes**: `whenSubtree_thenCteReturnsAllIds`; `whenConcurrentGrantDuringMove_thenNotLost`; `whenLockFailsAfterRetries_thenExistingBehaviour`.
- **Microtasks**: [ ] M1 testes CTE/lock falham · [ ] M2 CTE recursiva (folders+documents) · [ ] M3 lock de subtree em ordem determinística.
- **DoD**: CTE e lock verdes.

#### Task BE-32b: `doMove` — `deleteAllForResources` + `inherit=true` + `NodeGrantsReset`/`FolderMoved` + log `MOVE_RESET`
- **Tipo**: API · **Depends on**: BE-32a · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: B · **Estimativa**: 2.
- **Arquivos**: alterar `backend/document/impl/.../service/FolderServiceImpl.java`; alterar `backend/document/api/.../events/FolderMoved.java` (se preciso).
- **Detalhe técnico**: `NodeGrantService.deleteAllForResources(companyId, FOLDER, folderIds)` + `(DOCUMENT, documentIds)` → `inherit=true` em cada nó → publica `NodeGrantsReset` + `FolderMoved` + log `MOVE_RESET` (mesma transação, eventos após commit).
- **Critérios de aceite**: grants da subtree apagados; herança forçada; evento idempotente.
- **BDD**: `S1` Given subtree com grants próprios When mover Then grants apagados + `inherit=true` + `NodeGrantsReset` · `S2` Given move repetido When executar Then eventos idempotentes · `S3` Given subtree sem grants When mover Then `deleteAllForResources` no-op sem erro.
- **Testes**: `whenMove_thenSubtreeGrantsDeletedAndInheritTrue`; `whenMoveTwice_thenIdempotent`; `whenNoGrants_thenNoOp`.
- **Microtasks**: [ ] M1 teste move-reset falha · [ ] M2 delete + `inherit=true` + eventos + log · [ ] M3 idempotência.
- **DoD**: move concorrente testado.

#### Task BE-33a: `effectiveBatch`/`resolveBatch` + `effectivePermission` no DTO + filtro sem READ
- **Tipo**: API · **Depends on**: BE-15b, BE-30a · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: B · **Estimativa**: 2.
- **Arquivos**: alterar `backend/document/impl/.../service/{FolderServiceImpl,DocumentServiceImpl}.java`, `backend/document/web/internal/.../dto/{FolderResponseDTO,DocumentResponseDTO,DocumentSummaryDTO}.java`, `.../mapper/*`.
- **Detalhe técnico**: **1×/página** — coletar `folderIds`+`documentIds`, expandir `ancestorIds` de `folders.path`, `:allNodeIds = distinct(∪)`, `Map<UUID,List<PathNode>>`, `activeGroupIds` no `NodeSubject`; `effectivePermission` com `@JsonInclude(NON_NULL)` (ausente = sem READ; item sem READ é **filtrado** antes da resposta). **Nome correto do DTO: `DocumentSummaryDTO.java`** (não `DocumentSummaryResponseDTO` — A13).
- **Critérios de aceite**: 1 query de `node_grant` por página; itens sem READ não aparecem.
- **BDD**: `S1` Given 20 itens na página When listar Then 1 query de ACL (C19) · `S2` Given item sem READ When listar Then item ausente da resposta · `S3` Given página vazia When listar Then 0 query de ACL.
- **Testes**: `whenFilterPage_thenSingleAclQuery`; `whenItemWithoutRead_thenFilteredOut`.
- **Microtasks**: [ ] M1 testes batch/filtro falham · [ ] M2 montagem do batch 1×/página + `effectivePermission` + filtro.
- **DoD**: itens sem READ filtrados; 1 SQL/página.

#### Task BE-33b: clamp `size ≤ 100` + `totalElements` estimado + medição N+1
- **Tipo**: API · **Depends on**: BE-33a · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: B · **Estimativa**: 2.
- **Arquivos**: alterar `backend/document/web/internal/.../controller/{FolderControllerV1,DocumentControllerV1}.java`; instrumentação `datasource-proxy`/Hibernate Statistics.
- **Detalhe técnico**: clamp `size ≤ 100` (RN-21/S2/D-S4); `totalElements` estimado **aceito** (C20); acoplar `hibernate.generate_statistics=true` no profile de teste.
- **Critérios de aceite**: `size=500` → 100; 20 itens → 1 query de `node_grant`.
- **BDD**: `S1` Given `size=500` When listar Then 100 itens · `S2` Given 20 itens When listar Then 1 query ACL · `S3` Given `size=0`/negativo When listar Then default/clamp sem erro.
- **Testes**: `whenSize500_thenClamp100`; `whenPageOf20_thenOneAclQuery`.
- **Microtasks**: [ ] M1 testes clamp/N+1 falham · [ ] M2 clamp 100 + `totalElements` estimado · [ ] M3 medição N+1 no IT.
- **DoD**: 1 SQL/página provado.

#### Task BE-34: Feature flag `atlas.acl.enforcement.enabled` (default `false`) — consolidada em BE-15
- **Tipo**: Infra · **Depends on**: BE-33b · **Pri**: **P2 (consolidação/limpeza — o teste `whenFlagDisabled_thenRequireIsNoOp` já é exercitado em BE-15b)** · **Risco**: Med · **Parallel**: Yes · **Release**: B · **Estimativa**: 2.
- **Arquivos**: alterar `backend/bootstrap/src/main/resources/application.properties`.
- **Detalhe técnico**: `atlas.acl.enforcement.enabled=${ATLAS_ACL_ENFORCEMENT_ENABLED:false}`; Release A = `false`; Release B = `true`; desligar = rollback de L2 sem perda de dados. A verificação de no-op **não** é reimplementada aqui (coberta em `BE-15b.whenFlagDisabled_thenRequireIsNoOp`); esta task fica com a propriedade + prova de rollback.
- **Critérios de aceite**: com `false`, `require` não bloqueia e as listagens não filtram; com `true`, gate ativo; rollback por flag documentado.
- **BDD**: `S1` Given flag `false` When listar Then sem filtro · `S2` Given flag `true` When listar Then filtro ativo · `S3` Given troca de `true`→`false` When restart Then comportamento anterior restaurado.
- **Testes**: coberto por `NodePermissionServiceImplTest.whenFlagDisabled_thenRequireIsNoOp` (BE-15b) + `DocumentPermissionIT` flag off (BE-36b).
- **Microtasks**: [ ] M1 propriedade ausente (gate falha) · [ ] M2 propriedade + referência ao no-op consolidado.
- **DoD**: rollback de L2 por flag comprovado.

#### Task BE-35: Unit suite F4 (folder/document/version services)
- **Tipo**: Test · **Depends on**: BE-30b, BE-31b, BE-32b · **Pri**: P1 · **Risco**: Med · **Parallel**: Yes · **Release**: B · **Estimativa**: 4.
- **Arquivos**: alterar/criar `backend/document/impl/src/test/java/.../service/{FolderServiceImplTest,DocumentServiceImplTest,DocumentVersionServiceImplTest}.java`.
- **Detalhe técnico**: mocks de `NodePermissionService`/`NodeGrantService`/repositórios; cobrir ordem RN-08, RF14, move-reset, auto-grant e **negação de plataforma (404)** (ADR-015).
- **Critérios de aceite**: coverage ≥80%.
- **BDD**: `S1` Given mock de `require` ok When `findById` Then 200 · `S2` Given `require` lança 403 When `update` Then propaga · `S3` Given `companyId` divergente When load Then 404 antes do `require`.
- **Testes**: `whenRequireOk_thenServiceProceeds`; `whenRequire403_thenPropagates`; `whenWrongCompany_then404BeforeGate`.
- **Microtasks**: [ ] M1 unit falha (mocks novos) · [ ] M2 unit document/version + coverage.
- **DoD**: coverage ≥80%.

#### Task BE-36a: `DocumentPermissionIT` — RF14 + cross-tenant (**dono do IT — A14**)
- **Tipo**: Test · **Depends on**: BE-33b, BE-34 · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: B · **Estimativa**: 2.
- **Arquivos**: `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/document/DocumentPermissionIT.java` (**não** em BE-29).
- **Detalhe técnico**: draft+só READ → 404; cross-tenant → 404; `grantRootManage()` para a raiz.
- **Critérios de aceite**: casos 1/7/14 rastreados; zero H2/standalone.
- **BDD**: `S1` Given doc DRAFT e U só READ When GET Then 404 · `S2` Given autor When GET Then 200 · `S3` Given cross-tenant When GET Then 404.
- **Testes (A12)**: `whenDraftAndOnlyRead_then404`; `whenAuthor_then200`; `whenCrossTenant_then404`.
- **Microtasks**: [ ] M1 RF14/cross-tenant falham · [ ] M2 rodar verde.
- **DoD**: IT verde (RF14/cross-tenant).

#### Task BE-36b: `DocumentPermissionIT` — N+1 + move concorrente + flag
- **Tipo**: Test · **Depends on**: BE-36a · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: B · **Estimativa**: 2.
- **Arquivos**: estender `.../it/document/DocumentPermissionIT.java`.
- **Detalhe técnico**: 20 itens → 1 query ACL; move concorrente → grants da subtree apagados; com flag `false` → sem filtro (regressão transitória documentada).
- **Critérios de aceite**: casos 8/14/20 rastreados.
- **BDD**: `S1` Given 20 itens When listar Then 1 query ACL · `S2` Given move concorrente When executar Then subtree sem grants · `S3` Given flag `false` When listar Then sem filtro.
- **Testes (A12)**: `whenPageOf20_thenOneAclQuery`; `whenConcurrentMove_thenSubtreeGrantsGone`; `whenFlagDisabled_thenUnfilteredList`.
- **Microtasks**: [ ] M1 N+1/move/flag falham · [ ] M2 rodar verde.
- **DoD**: IT verde (N+1/move/flag).

#### Task BE-41: Purga de `node_grant` órfão no hard-delete (contrato para E8) (PM-P6)
- **Tipo**: Infra · **Depends on**: BE-27b, BE-31b · **Pri**: **P2** · **Risco**: Med · **Parallel**: Yes · **Release**: B · **Estimativa**: 2.
- **Arquivos**: criar `backend/access-control/impl/.../cleanup/OrphanGrantCleaner.java` (+ teste); registrar débito no `.spec/tech-debts/access-control/TASKS.md` (`TD-ACL-P2-05`).
- **Detalhe técnico**: `node_grant.resource_id` **não tem FK** (fronteira BC) → hard-delete de pasta/documento (E8) deixa grants órfãos. Esta task expõe `deleteAllForResources` como contrato de purga para o E8 e adiciona um **detector** de órfãos (query `NOT EXISTS` contra `folders`/`documents` — executável por job/manutenção) sem criar FK cross-BC. A integração efetiva no fluxo de purge fica registrada como débito do E8.
- **Critérios de aceite**: detector retorna grants cujo `resource_id` não existe; `deleteAllForResources` reutilizável pelo E8; débito `TD-ACL-P2-05` registrado.
- **BDD**: `S1` Given grants válidos When detector roda Then 0 órfãos · `S2` Given grant de recurso apagado When detector roda Then 1 órfão · `S3` Given purge do E8 invoca `deleteAllForResources` When executar Then grants do recurso removidos.
- **Testes**: `whenNoOrphan_thenZero`; `whenResourceDeleted_thenOrphanDetected`; `whenPurge_thenGrantsRemoved`.
- **Microtasks**: [ ] M1 teste do detector de órfãos falha · [ ] M2 detector + contrato para E8 + registro `TD-ACL-P2-05`.
- **DoD**: contrato de purga disponível; débito rastreado.

---

### F5 — Frontend (Release A/B)

#### Task FE-01: Módulo `acl` (model + service + store + composable + i18n `acl.*`) — **contrato mockado no Release A**
- **Tipo**: Frontend · **Depends on**: — (contrato da SPEC §6/§7; **não** depende de BE-27 no Release A) · **Pri**: P1 · **Risco**: Med · **Parallel**: Yes · **Release**: A (contrato) · **Estimativa**: 4.
- **Arquivos**: criar `frontend/src/modules/acl/model/acl.ts`, `frontend/src/modules/acl/service/aclService.ts`, `frontend/src/modules/acl/store/useAclStore.ts`, `frontend/src/modules/acl/composables/usePermissionGate.ts` (+ `.spec.ts`); alterar `frontend/src/i18n/messages/{pt-BR,en-US}.ts` (**chaves `acl.*`**).
- **Detalhe técnico**: `aclService` usa `http` de `@/lib/axios` (baseURL `/api`, proxy remove `/api`); endpoints `/internal/folders/{id}/permissions` e `/internal/documents/{id}/permissions`; `usePermissionGate` deriva de `useAuthStore.roles` (JWT) + `effectivePermission` do DTO — **sem** `/me/permissions`. **Contrato mockado**: no Release A o service é exercitado via mock (BE-27 ainda não implementado); i18n `acl.*` fica **aqui** (A6c) porque `AclPanel`/`RequestAccessModal` as usam. **`DriveView` não existe** — a tela é `frontend/src/modules/drive/pages/BrowseView.vue` (A5).
- **Critérios de aceite**: nenhum axios direto em componente; gating L1 coerente com o estágio do catálogo; `acl.*` completo (pt-BR + en-US).
- **BDD**: `S1` Given roles do JWT When `usePermissionGate` Then libera conforme estágio · `S2` Given sem o code When gate Then bloqueia com mensagem · `S3` Given `effectivePermission` do DTO When `READ` Then ações de escrita desabilitadas.
- **Testes**: `usePermissionGate.spec.ts` (`whenRoleHasCode_thenAllowed`; `whenRoleLacksCode_thenDenied`); `aclService.spec.ts` (`whenList_thenHttpGet`).
- **Microtasks**: [ ] M1 specs de service/model falham · [ ] M2 model + service (mock) · [ ] M3 store + composable + i18n `acl.*`.
- **DoD**: specs verdes; coverage ≥70%; `acl.*` completo.

#### Task FE-02a: `AclPanel` + estados + cadeia de ancestrais (mock no Release A, real no B)
- **Tipo**: Frontend · **Depends on**: FE-01 · **Pri**: P1 · **Risco**: High · **Parallel**: No · **Release**: A (mock) / B (real) · **Estimativa**: 2.
- **Arquivos**: criar `frontend/src/modules/acl/components/AclPanel.vue` (+ spec, **mora em `frontend/src/modules/acl/components/`** — A5).
- **Detalhe técnico**: drawer (`Sheet`) com lista de grants agrupada por sujeito, nível em badge, add/remove, cadeia de ancestrais via `sourceResourceId` (C24), 375px = 5 grants + "ver todos" + bottom sheet; só acessível com MANAGE (403 → mensagem); loading/empty/error.
- **Critérios de aceite**: estados tratados; i18n zero literal; a11y (focus trap/Esc/aria).
- **BDD**: `S1` Given grants When render Then lista agrupada + badges · `S2` Given 403 When abrir Then mensagem de acesso negado · `S3` Given 375px When render Then 5 grants + "ver todos".
- **Testes**: `AclPanel.spec.ts` (`whenGrants_thenRendersGrouped`; `when403_thenShowsDenied`; `whenMobile_thenShowsFiveAndSeeAll`).
- **Microtasks**: [ ] M1 spec `AclPanel` falha · [ ] M2 `AclPanel` + estados + cadeia de ancestrais.
- **DoD**: specs verdes; 375px ok.

#### Task FE-02b: `InheritanceSwitch` (checkbox de reconhecimento) + `RequestAccessModal`
- **Tipo**: Frontend · **Depends on**: FE-02a · **Pri**: P1 · **Risco**: High · **Parallel**: No · **Release**: A (mock) / B (real) · **Estimativa**: 2.
- **Arquivos**: criar `frontend/src/modules/acl/components/{GrantForm.vue,InheritanceSwitch.vue,RequestAccessModal.vue}` (+ specs); criar primitivo `Switch`/checkbox em `frontend/src/components/ui/` se ausente.
- **Detalhe técnico**: toggle de herança com **checkbox de reconhecimento** (DEC-UX-21); `RequestAccessModal` copia mensagem pronta (DEC-UX-19). **Sem notificação de compartilhamento no MVP** (P7).
- **Critérios de aceite**: i18n zero literal; a11y; confirmação obrigatória no break.
- **BDD**: `S1` Given toggle `false` When confirmar sem checkbox Then bloqueado · `S2` Given checkbox marcado When confirmar Then patch de herança enviado · `S3` Given 403 de ACL When request Then mensagem copiada.
- **Testes**: `InheritanceSwitch.spec.ts` (`whenUnchecked_thenBlocks`; `whenChecked_thenEmits`); `RequestAccessModal.spec.ts` (`whenCopy_thenClipboard`).
- **Microtasks**: [ ] M1 specs inheritance/request falham · [ ] M2 `InheritanceSwitch` + checkbox + `GrantForm` · [ ] M3 `RequestAccessModal` copiar.
- **DoD**: specs verdes.

#### Task FE-03: `UserRoleModal` + coluna "Papel" + `AccessDeniedView` + rota/guard (**Release A**)
- **Tipo**: Frontend · **Depends on**: BE-20 (contrato 409/400; consome `PUT /internal/company-users/{id}` já existente) · **Pri**: P1 · **Risco**: Med · **Parallel**: Yes · **Release**: A · **Estimativa**: 4.
- **Arquivos**: alterar `frontend/src/modules/users/pages/UserListView.vue` (+ coluna "Papel"); criar `frontend/src/modules/users/components/UserRoleModal.vue` (+ spec); criar `frontend/src/modules/auth/pages/AccessDeniedView.vue` (+ spec); alterar `frontend/src/router/index.ts` (rota `/access-denied`) e `frontend/src/router/guards.ts`; alterar `frontend/src/modules/users/service/userService.ts` (`PUT /internal/company-users/{id}`).
- **Detalhe técnico (A6a)**: **movida para o Release A e desacoplada de BE-27** — só usa `PUT /internal/company-users/{id}` (já existe); radio exclusivo para papéis COMPANY; PLATFORM read-only (DEC-UX-15/16/17); 403 de sistema → `AccessDeniedView`; 403 de ACL → tooltip inline (DEC-UX-18); erros 409/400 do backend exibidos inline; i18n **`roles.*`/`accessDenied.*`**.
- **Critérios de aceite**: papéis COMPANY editáveis; PLATFORM bloqueado na UI; rota 403 + tooltip de ação bloqueada funcionam.
- **BDD**: `S1` Given membership COMPANY_MEMBER When abrir modal Then COMPANY editável · `S2` Given papel PLATFORM When abrir modal Then read-only · `S3` Given 409 do backend When salvar Then erro inline (último admin).
- **Testes**: `UserRoleModal.spec.ts` (`whenCompanyRole_thenEditable`; `whenPlatformRole_thenReadOnly`; `when409_thenInlineError`); `AccessDeniedView.spec.ts` (`whenRendered_thenI18nAndActions`).
- **Microtasks**: [ ] M1 spec `UserRoleModal` falha · [ ] M2 modal + coluna "Papel" + i18n `roles.*` · [ ] M3 `AccessDeniedView` + rota/guard + tooltip + i18n `accessDenied.*`.
- **DoD**: specs verdes; guard ok.

#### Task FE-04: Aviso de recálculo no move + gating integrado real + i18n `folders.move.aclWarning`
- **Tipo**: Frontend · **Depends on**: FE-02b, FE-03, BE-27b · **Pri**: P1 · **Risco**: Med · **Parallel**: No · **Release**: B (integração real) · **Estimativa**: 3.
- **Arquivos**: alterar `frontend/src/modules/folders/components/FolderMoveDrawer.vue`; alterar `frontend/src/i18n/messages/{pt-BR,en-US}.ts`; integrar gating real em `frontend/src/modules/drive/pages/BrowseView.vue`, `frontend/src/modules/folders/pages/FolderListView.vue`, `frontend/src/modules/documents/pages/DocListView.vue`, `frontend/src/modules/documents/pages/DocumentDetailView.vue`.
- **Detalhe técnico (A5)**: **`DriveView` não existe** — é `drive/pages/BrowseView.vue`; `documents` = `documents/pages/{DocListView,DocumentDetailView}.vue`; `folders` = `folders/pages/FolderListView.vue`. As chaves **`acl.*` migraram para FE-01** (A6c); aqui ficam apenas `folders.move.aclWarning` + integração aos endpoints reais P1–P8.
- **Critérios de aceite**: zero string fora do locale; aviso do move visível + confirmação.
- **BDD**: `S1` Given mover pasta When drawer Then aviso de recálculo visível · `S2` Given não confirmado When mover Then bloqueado · `S3` Given lista real de documentos When render Then gating MANAGE/READ aplicado.
- **Testes**: `FolderMoveDrawer.spec.ts` (`whenOpen_thenShowsAclWarning`; `whenUnconfirmed_thenBlocksMove`); `BrowseView.spec.ts` (`whenListReal_thenGatingApplied`).
- **Microtasks**: [ ] M1 spec de aviso do move falha · [ ] M2 aviso + confirmação · [ ] M3 gating integrado real (endpoints P1–P8) em `BrowseView`/`FolderListView`/`DocListView`/`DocumentDetailView`.
- **DoD**: `npm run build` 0 erros; i18n completa.

#### Task FE-05: Specs vitest (AclPanel/UserRoleModal/composable/gating)
- **Tipo**: Frontend · **Depends on**: FE-04 · **Pri**: P1 · **Risco**: Med · **Parallel**: No · **Release**: B · **Estimativa**: 3.
- **Arquivos**: `frontend/src/modules/acl/**/*.spec.ts`, `frontend/src/modules/users/components/UserRoleModal.spec.ts`, `frontend/src/modules/auth/pages/AccessDeniedView.spec.ts`.
- **Detalhe técnico**: Vitest + happy-dom (nunca jsdom); mocks de `aclService`; coverage ≥70% no novo.
- **Critérios de aceite**: `npm run test:run` verde; coverage ≥70%.
- **BDD**: `S1` Given mocks When rodar Then todos passam · `S2` Given componente sem mock When rodar Then falha isolada · `S3` Given coverage When relatório Then ≥70% no novo.
- **Testes**: specs listadas (execução é o próprio entregável).
- **Microtasks**: [ ] M1 specs de componentes falham (componentes novos) · [ ] M2 coverage.
- **DoD**: `npm run test:run` verde.

---

### F6 — Liga L2 + harness (Release B)

#### Task VAL-01: Suite backend completa (H1/H2)
- **Tipo**: VAL · **Depends on**: BE-21, BE-29b, BE-36b · **Pri**: P0 · **Risco**: Med · **Parallel**: No · **Release**: B · **Estimativa**: 2.
- **Arquivos**: nenhum `src`; relatório de harness.
- **Comando**: `mvn clean install -Dintegration.test.skip=false -Pintegration` → **0 falhas/erros/skips não-autorizados**; `SchemaAlignmentTest` primeiro; `mvn test` (unidade, sem Docker) separado por BE-38.
- **BDD**: `S1` Given suite completa When rodar Then 0 falhas (H1/H2) · `S2` Given falha pré-existente When rodar Then bloqueia e reporta `classe:linha` (H2.2) · `S3` Given `SchemaAlignmentTest` When rodar primeiro Then verde antes do restante.
- **Microtasks**: [ ] M1 `mvn test -pl bootstrap -Dtest=SchemaAlignmentTest` · [ ] M2 suite completa + relatório.
- **DoD**: 0 falhas (H2).

#### Task VAL-02: Frontend — typecheck + build + testes
- **Tipo**: VAL · **Depends on**: VAL-01 · **Pri**: P1 · **Risco**: Low · **Parallel**: No · **Release**: B · **Estimativa**: 1.
- **Comando**: `cd frontend && npm run test:run && npm run build` → 0 falhas / 0 erros TS.
- **BDD**: `S1` Given frontend When `npm run test:run` Then 0 falhas · `S2` Given erro de tipo When `npm run build` Then falha (`vue-tsc`) · `S3` Given novas telas When relatório Then coverage ≥70% no novo.
- **Microtasks**: [ ] M1 `npm run test:run` · [ ] M2 `npm run build`.
- **DoD**: verde.

#### Task VAL-03a: E2E greenfield — stack + wipe + backfill verificado
- **Tipo**: VAL · **Depends on**: VAL-02 · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: B · **Estimativa**: 2.
- **Arquivos**: screenshots `.spec/backend/access-control/harness/step-*.png`.
- **Detalhe técnico**: subir deps + backend + frontend; **wipe do DB** + migração; ligar `atlas.acl.enforcement.enabled=true` **após** verificar backfill (`EVERYONE→READ` em todos os tenants + MANAGE resolvível).
- **Critérios de aceite**: backfill 100% `EVERYONE→READ`; nenhum `NO_ADMIN` silencioso; backend UP :8080 / frontend UP :5173.
- **BDD**: `S1` Given DB wirado When migrar Then 6 locations aplicadas · `S2` Given tenant sem admin When backfill Then WARN + `EVERYONE→READ` · `S3` Given flag `true` When boot Then gate ativo.
- **Testes**: verificação SQL + smoke de boot (harness).
- **Microtasks**: [ ] M1 subir stack + verificação de backfill falha (sem grants) · [ ] M2 wipe + migração + seeder.
- **DoD**: backfill verificado; flag apta a ligar.

#### Task VAL-03b: E2E greenfield — 12 passos + fluxo ACL + screenshots + kill
- **Tipo**: VAL · **Depends on**: VAL-03a · **Pri**: P0 · **Risco**: High · **Parallel**: No · **Release**: B · **Estimativa**: 2.
- **Arquivos**: `.../harness/REPORT.md` + screenshots.
- **Detalhe técnico**: 12 passos H3 + 8 passos da SPEC §12 (AclPanel grants, `EVERYONE` na root, break-inheritance, move com aviso, login como M read-only, remoção de grupo → acesso cai) + **2 passos adicionais (P5)**: (i) documento **sem** grant → ausente da lista + `GET` direto 403/404; (ii) revogação (remover membro do grupo → acesso cai **na requisição seguinte**). Network sem `/api/api/` e 0 4xx/5xx inesperados; Console 0 erro/warn; i18n pt-BR/en-US; 1280×800 + 375×800; encerrar `:8080`/`:5173`.
- **Critérios de aceite**: H3/H4 ok; processos `free`.
- **BDD**: `S1` Given doc sem grant When listar Then ausente + `GET` 403/404 · `S2` Given membro removido When requisitar Then acesso cai imediatamente · `S3` Given 375px When navegar Then sem quebra.
- **Testes**: harness Chrome DevTools (Network/Console/snapshot/screenshot).
- **Microtasks**: [ ] M1 executar 12 passos + fluxo ACL + screenshots · [ ] M2 i18n/responsivo + kill processos.
- **DoD**: H3/H4 ok; `:8080`/`:5173` free.

#### Task VAL-04: Review (`fullstack-code-reviewer`) + Brain + workflow-state
- **Tipo**: VAL · **Depends on**: VAL-03b · **Pri**: P0 · **Risco**: Med · **Parallel**: No · **Release**: B · **Estimativa**: 3.
- **Detalhe técnico**: invocar `fullstack-code-reviewer` após a última mudança → **zero 🔴**; corrigir 🟡 aplicáveis; `brain_store` das lições (scope `projetos`/`global`); atualizar `workflow-state.json` (`code_review_status` + `harness_status`).
- **BDD**: `S1` Given última mudança When review Then zero 🔴 · `S2` Given débito 🔴 When corrigir Then re-review até zero (máx. 3 iterações) · `S3` Given lições When `brain_store` Then scope correto (`projetos` vs `global`) registrado.
- **Microtasks**: [ ] M1 review + loop de correção · [ ] M2 `brain_store` · [ ] M3 `workflow-state.json` H6.
- **DoD**: H6 7 itens completos.

---

## 5. Gates e comandos canônicos por camada

> **Separação de camadas (A7/BE-38)**: `mvn test` = **unidade, sem Docker**; `mvn verify -Pintegration` = **IT, com Docker**; `mvn clean install -Dintegration.test.skip=false -Pintegration` = **tudo**. O `bootstrap` **não** inclui `*IT.java` no Surefire.

| Camada | Comando canônico | Docker? |
|--------|------------------|:-------:|
| Unidade (JUnit 5 + Mockito + AssertJ) | `mvn test` | Não |
| IT (Testcontainers PostgreSQL 16-alpine) | `mvn verify -pl bootstrap -Pintegration` | Sim |
| Suite completa (H1/H2) | `mvn clean install -Dintegration.test.skip=false -Pintegration` | Sim |
| Frontend typecheck/build | `cd frontend && npm run build` | Não |
| Frontend testes | `cd frontend && npm run test:run` | Não |
| Schema gate | `mvn test -pl bootstrap -Dtest=SchemaAlignmentTest` | Não |

| Fase | Gate | Comando/Verificação | Evidência esperada |
|------|------|---------------------|--------------------|
| F0 | Build do reactor + harness de IT | `mvn clean install -Dintegration.test.skip=false -Pintegration` | 0 falhas; `HarnessSmokeIT` verde; 14 ITs migrados; `grep standaloneSetup` = 2 (stubs) |
| F0 | Unidade sem Docker | `mvn test` (após BE-38) | verde sem Docker |
| F0 | Gate schema×migration | `mvn test -pl bootstrap -Dtest=SchemaAlignmentTest` | verde com `NodeGrantEntity`/`node_grant` |
| F0 | Anti-vazamento de contexto | teste de 2 requests/tenants no mesmo thread | `getCurrentCompanyId()` nulo no início |
| F0 | Entrega de evento (A2) | `SpringDomainEventPublisherTest` + `NoopPublisherBeanNameTest` | listener recebe; nenhum Noop ativo |
| **ISO** | **Isolamento da plataforma** | `PlatformAdminContentAccessIT` | `PLATFORM_*` → **404** em documento/pasta/versão/tipo/grupo/usuário de cliente; 200 na empresa da plataforma com grant; 403 sem grant na própria empresa |
| **ISO** | **Guard central de tenancy** | `TenantContextInterceptorIT` + `TenantScopedRouteSweepIT` | sem contexto → 404; rota `/internal/**` sem classificação **falha o build** |
| **ISO** | **Login global + onboarding** | `AuthServiceImplTest.whenGlobalLogin_thenOnlyPlatformRoles` + `CompanyUserControllerIT` | só `PLATFORM_*`; sem contexto → 404; 1º admin permitido; 2º negado |
| **ISO** | **Seed de demo** | verificação SQL + `V20260912008` idempotente | `admin@atlas.local` sem `COMPANY_ADMIN` em `atlas-demo`; admin próprio do tenant |
| F1 | Resolução pura | unit `NodePermissionResolverTest`/`NodePermissionServiceImplTest`/`PermissionLevelTest` | coverage ≥90% domínio / ≥80% service |
| F2 | Catálogo L1 | `PermissionCatalogTest` | 25/25 codes; estágio A sem escrita p/ MEMBER |
| F2 | Enforcement L1 | `L1EnforcementIT` (25 codes + varredura estática) | 403 sem code; 403 fail-closed em code desconhecido; endpoint `/internal/**` sem `@HasPermission` falha |
| F2 | Guarda de papel | `CompanyUserControllerIT` | último admin → 409; `PLATFORM_*` → 400 |
| F2 | Swagger (TD-ACL-P1-01) | `SwaggerAccessIT` | prod ≠ `dev` → 401/403/404; `dev` → 200 |
| F3 | Grants + concorrência | `NodePermissionIT` | P1–P8 + 20 casos; PUT concorrente consistente; 409 idempotente |
| F3 | Idempotência de evento | `ProcessedEventStoreTest` + reentrega no IT | chave duplicada = no-op |
| F3 | Backfill | SQL de verificação + `NodePermissionIT` | todo tenant com `EVERYONE→READ`; nenhum `NO_ADMIN` silencioso |
| F4 | Integração `document` | `DocumentPermissionIT` (**dono: BE-36**) | draft+READ → 404; move-reset sem TOCTOU; 1 query ACL/página; `size=500`→100 |
| F4 | Flag L2 | teste de flag (BE-15b) | `false` = no-op; `true` = gate ativo (rollback por flag) |
| F4 | Grants órfãos (P6) | `OrphanGrantCleanerTest` | recurso apagado → órfão detectado; contrato p/ E8 |
| F5 | Frontend | `npm run test:run` + `npm run build` | 0 falhas; 0 erros TS; coverage ≥70% no novo; zero literal |
| F6 | Suite completa | `mvn clean install -Dintegration.test.skip=false -Pintegration` | 0 falhas (H2) |
| F6 | E2E greenfield | Chrome DevTools (H3 + SPEC §12 + §9) | Network sem `/api/api/` + 0 4xx/5xx inesperados; Console 0 erro/warn; screenshots; `:8080`/`:5173` free |
| F6 | Conclusão H6 | checklist de 7 itens + review + brain | `code_review_status=passed`; `harness_status=passed` |

---

## 6. Matriz de rastreabilidade (RF/RN/RF-SEC/RNF-SEC → tasks → teste)

| Requisito | ADR | Task(s) | Teste |
|-----------|-----|---------|-------|
| **RF04** (3 sujeitos, grant em qualquer nó) | ADR-012 | BE-03, BE-04, BE-23a, BE-27b | `NodeGrantServiceImplTest`, `NodePermissionIT` |
| **RF05** (níveis 1..4) | ADR-012 | BE-03, BE-02 | `PermissionLevelTest`, CHECK da migration |
| **RF06** (maior privilégio `max`) | ADR-012 | BE-14, BE-16 | `NodePermissionResolverTest` |
| **RF07** (allow-only) | ADR-012 | BE-14, BE-16, BE-29a | unit + IT (sem linha = 403) |
| **RF08** (herança + recálculo no move) | ADR-014 | BE-22, BE-32a, BE-32b, BE-35, BE-36b | `FolderServiceImplTest`, `FolderMoveAclIT`/`DocumentPermissionIT` |
| **RF14** (DRAFT + READ → 404) | ADR-013 | BE-31b, BE-36a | `DocumentPermissionIT` (BDD#3) |
| **RF32** (restore/purge exige MANAGE) | ADR-012 | BE-23a, BE-29a, BE-41 | `NodePermissionServiceImplTest` (`require MANAGE`) + IT E8 |
| **RF-SEC-01** (ACL 4 níveis/maior privilégio/allow-only/herança) | ADR-012/014 | BE-02, BE-14, BE-22 | `NodePermissionResolverTest` + `NodePermissionIT` |
| **RF-SEC-02** (`companyId` em toda query) | ADR-012 | BE-23a, BE-29a | IT cross-tenant 404 uniforme (BDD#11) |
| **RF-SEC-03** (3 sujeitos escopo company) | ADR-012 | BE-03, BE-13, BE-29a | IT `EVERYONE` cross-tenant |
| **RF-SEC-04** (break com MANAGE nó+pai + auditoria) | ADR-014 | BE-23b, BE-29b | `NodePermissionIT` dupla validação |
| **RF-SEC-05** (recálculo atômico no move) | ADR-014 | BE-32a, BE-32b, BE-36b | IT move concorrente |
| **RF-SEC-E1-01** (varredura estática `@HasPermission`) | ADR-013 | BE-19b | `L1EnforcementIT` (varredura) |
| **RF-SEC-E1-02** (GET permissions exige MANAGE — C5/D-S1) | ADR-013 | BE-27b, BE-29a | `NodePermissionIT` S6#9 (`whenGetWithReadOnly_then403`) |
| **RF-SEC-E1-03** (`maxPageSize=100`) | ADR-012 | BE-33b, BE-36b | IT batch (`size=500 → 100`) |
| **RF-SEC-E1-04** (log estruturado em mutação de grant) | ADR-013 | BE-23b, BE-27b, BE-32b | assert de log `acl_action=…` (unit/IT) |
| **RNF-SEC-E1-01** (interceptor fail-closed) | ADR-013 | BE-18, BE-19a | `PermissionInterceptorTest`, `L1EnforcementIT` |
| **RNF-SEC-E1-02** (PUT idempotente/transacional) | ADR-012 | BE-23a, BE-29b | `NodeGrantServiceImplTest` + S6#15 |
| **RF-E1-01** (gestão de papel/L1) | ADR-013 | BE-17, BE-20, FE-03 | `PermissionCatalogTest`, `CompanyUserControllerIT`, `UserRoleModal` |
| **RF-E1-02** (`effectivePermission` sem N+1) | ADR-012 | BE-15b, BE-33a, BE-36b | `resolveBatch` unit + IT contagem de queries |
| **RF-E1-03** (move com aviso + auditoria) | ADR-014 | BE-32b, BE-36b, FE-04 | IT + harness UI |
| **RF-E1-04** (pedido de acesso por cópia) | ADR-013 | FE-02b, FE-05 | `RequestAccessModal.spec.ts` + harness |
| **RF-E1-05** (break com dupla validação + confirmação) | ADR-014 | BE-23b, BE-29b, FE-02b | IT + harness |
| **RN-01** (níveis cumulativos 1..4) | ADR-012 | BE-03, BE-14, BE-15a | `PermissionLevelTest.whenCompare_thenCumulativeOrder` |
| **RN-02/RN-06** (`max`; `EVERYONE` tenant) | ADR-012 | BE-14, BE-23a | `NodePermissionResolverTest`; IT `EVERYONE` cross-tenant |
| **RN-03** (sem grant → null → 403) | ADR-012 | BE-14, BE-15a | `whenNoGrant_thenReturnNullLevel`; `whenNoGrant_thenThrow403` |
| **RN-04** (allow-only) | ADR-012 | BE-14, BE-29a | `whenNoGrant_thenReturnNullLevel` + IT (sem linha = 403) |
| **RN-05** (parada inclusive no `inherit=false`) | ADR-014 | BE-14, BE-22 | `whenAncestorBreak_thenStopAtAncestorInclusive`; pin `inherit_permissions` |
| **RN-06** (`EVERYONE` nunca cross-tenant) | ADR-012 | BE-23a, BE-29b | IT `EVERYONE` cross-tenant |
| **RN-07** (isolamento da plataforma: `PLATFORM_*` **não** ignora L2; 404 uniforme; papel por vínculo) | **ADR-015** | BE-42, BE-43, BE-44, BE-45, BE-15b, BE-21 | `whenPlatformAdminContentAccess_then404`; `whenForeignCompany_then404`; `PlatformAdminContentAccessIT`; `TenantContextInterceptorIT` |
| **RF-SEC-PLAT-01/02** (`PLATFORM_*` sem acesso a conteúdo de cliente) | **ADR-015** | BE-42, BE-43, BE-44 | `PlatformAdminContentAccessIT` (documento/pasta/versão/tipo/grupo/usuário → 404) |
| **RF-SEC-PLAT-03** (cross-tenant/sem contexto → 404 uniforme) | **ADR-015** | BE-42, BE-43, BE-44, BE-45 | `whenForeignCompany_then404`; `TenantContextInterceptorIT.whenNoTenantContext_then404` |
| **RF-SEC-PLAT-04** (guard central `@TenantScoped` + sweep) | **ADR-015** | BE-45 | `TenantContextInterceptorIT`; `TenantScopedRouteSweepIT` |
| **RF-SEC-PLAT-05** (1º `COMPANY_ADMIN` onboarding; resto negado) | **ADR-015** | BE-44 | `CompanyUserControllerIT.whenFirstCompanyAdminOnboarding_thenAllowed`; `whenSecondCompanyAdmin_thenDenied` |
| **RF-SEC-PLAT-06** (login global só `PLATFORM_*`) | **ADR-015** | BE-44 | `AuthServiceImplTest.whenGlobalLogin_thenOnlyPlatformRoles` |
| **RF-SEC-PLAT-07** (seed de demo sem admin de plataforma) | **ADR-015** | BE-44 | verificação SQL `V20260912008` |
| **RN-08** (ordem load→require→RF14) | ADR-013 | BE-30b, BE-31a, BE-31b, BE-36a | IT draft/cross-tenant + `whenWrongCompany_then404BeforeGate` |
| **RN-09** (`LAST_MANAGE_REQUIRED`) | ADR-014 | BE-23a, BE-29a | `NodeGrantServiceImplTest` + IT |
| **RN-10** (grupo `ACTIVE`) | ADR-012 | BE-06, BE-16 | `GroupMembershipQueryTest` |
| **RN-11/RN-12** (tenancy) | ADR-012 | BE-23a, BE-29a | IT 404 uniforme |
| **RN-13/RN-18** (PUT idempotente/serializado) | ADR-012 | BE-23a, BE-29b | unit concorrência + IT |
| **RN-14** (cap 200 → 422) | ADR-012 | BE-23b, BE-27a, BE-29a | `whenReplaceOver200_thenThrow422` |
| **RN-15** (break MANAGE nó+pai + ≥1 grant) | ADR-014 | BE-23b, BE-29b | `whenSetInheritanceWithoutOwnGrant_thenThrow422` + IT |
| **RN-16/RN-17** (último admin + plataforma) | — | BE-20, BE-21 | `CompanyUserControllerIT` |
| **RN-19/C5** (GET permissions exige MANAGE) | ADR-013 | BE-27b, BE-29a | `NodePermissionIT` S6#9 |
| **RN-20** (validação app-level de `company_id`) | ADR-012 | BE-23a, BE-29b | `whenSubjectOtherTenant_thenNotFound` + índice `(company_id, …)` |
| **RN-21/S2/D-S4** (`maxPageSize=100`) | ADR-012 | BE-33b, BE-36b | IT batch (`whenSize500_thenClamp100`) |
| **R6/R7** (estágios A/B; rollout) | ADR-013 | BE-17, BE-34, VAL-03a | `PermissionCatalogTest` + E2E |
| **TD-ACL-P1-01** (Swagger) | — | **BE-40 (resolvido no E1/F2)** | `SwaggerAccessIT` |
| **TD-ACL-P2-05** (grants órfãos) | — | BE-41 | `OrphanGrantCleanerTest` |
| **TD-ACL-P3-01** (RR-06 `clear()`) | — | BE-05 | teste anti-vazamento |
| **TD-ACL-P3-02** (C16 regra Flyway) | — | BE-07 | gate atualizado |
| **A2** (entrega de eventos in-process) | ADR-012 | BE-37, BE-25 | `SpringDomainEventPublisherTest` |
| **A3** (idempotência persistida) | ADR-012 | BE-39, BE-25 | `ProcessedEventStoreTest` + reentrega |

---

## 7. Definition of Done do épico (H6) + aceite de negócio (P4)

```markdown
### Build & Testes
- [ ] `mvn clean install -Dintegration.test.skip=false -Pintegration` → 0 falhas (H1/H2)
- [ ] `mvn test` (unidade) → 0 falhas **sem Docker** (BE-38)
- [ ] Isolamento da plataforma (ADR-015): `TenantScopedRouteSweepIT` + `PlatformAdminContentAccessIT` + `TenantContextInterceptorIT` verdes; zero bypass de conteúdo remanescente (BE-42..BE-45)
- [ ] `cd frontend && npm run test:run` → 0 falhas
- [ ] `cd frontend && npm run build` → 0 erros TypeScript

### Harness Funcional (H3)
- [ ] E2E Greenfield (H3) executado: wipe + 12 passos + fluxo ACL → Network 0 `/api/api/`, 0 4xx/5xx inesperados, Console 0 erro/warn
- [ ] Backfill verificado: `EVERYONE→READ` em 100% dos tenants

### Aceite de negócio (PM-P4)
- [ ] (a) usuário B sem grant **não vê** o documento na listagem **e** `GET` direto → 403/404
- [ ] (b) revogação efetiva **na requisição seguinte** (sem cache), verificada no harness
- [ ] (c) `COMPANY_MEMBER` **não escreve** no Release A (critério negativo, declarado em release notes)
- [ ] (d) `PLATFORM_ADMIN` **não** acessa conteúdo de empresa cliente (**404 uniforme**); opera em `atlas-platform` por ACL normal — ADR-015 (trade-off do suporte registrado)
- [ ] (e) `totalElements` estimado **aceito** no MVP
- [ ] (f) **zero P1 no domínio** (Swagger resolvido no E1 — BE-40) **ou** exceção formal registrada

### Avaliação Contínua (H4)
- [ ] Avaliação contínua (H4) preenchida (UI/UX + regras + lógica + performance); P1→bug, P2/P3→`tech-debts`/`roadmap`

### Code Review + Brain
- [ ] `fullstack-code-reviewer` invocado após a última mudança → zero 🔴
- [ ] `brain_store` das lições da fase executado (H5.2)
- [ ] Processos `:8080`/`:5173` finalizados (H5.1)
```

### Composição dos releases

| Release | Tasks |
|---------|-------|
| **A — L1** | BE-01..BE-08b, BE-37, BE-38, BE-09..BE-12, **BE-42..BE-45 (ISO/ADR-015)**, BE-13..BE-16, BE-17..BE-21, BE-40, FE-01 (contrato mockado), FE-02a/02b (contrato mockado), FE-03; flag L2 `false` |
| **B — L2** | BE-22..BE-29b, BE-39, BE-30a..BE-36b, BE-41, BE-34, FE-04, FE-05, VAL-01..VAL-04; flag L2 `true` **após** backfill + seeder + auto-grant + helper IT + BE-40 (Swagger) resolvido |

**Incrementos demonstráveis (A6d — detalhe no PLAN §2.4/§3)**: **I1** = fim de F2 + **FE-03** (papéis + 403 com UX) · **I2** = fim de F3 + **FE-02** (ver/editar grants na raiz, `EVERYONE→READ` visível, break-inheritance com confirmação; L2 ainda desligado).

---

## 8. Microtasks por fase

| Fase | Tasks | Microtasks |
|------|:-----:|:----------:|
| F0 | 16 | 45 |
| ISO | 4 | 15 |
| F1 | 5 | 16 |
| F2 | 7 | 18 |
| F3 | 12 | 35 |
| F4 | 13 | 31 |
| F5 | 6 | 16 |
| F6 | 5 | 11 |
| **Total** | **68** | **187** |

> Naming dos microtasks: `M{n}` dentro de cada task; na execução herdam `{BE|FE|VAL}-{NN}-M{n}`. Nenhum microtask cruza a fronteira BE/FE/VAL. **`M1` é sempre o teste que falha** (ou a verificação que falha, em tasks de wiring).

---

## 9. Harness E2E — passos adicionais (P5)

Acrescentados ao fluxo da SPEC §12 (executados em `VAL-03b`):

1. **Documento sem grant**: criar documento sem grant para o usuário B → **ausente** da listagem **e** `GET /internal/documents/{id}` direto → **403/404**.
2. **Revogação na requisição seguinte**: remover o membro do grupo que concedia acesso → o acesso do usuário **cai imediatamente** (sem cache), sem restart.
3. **Isolamento da plataforma (ADR-015)**: logar como `admin@atlas.local` (token de `atlas-platform`) e tentar abrir documento de empresa cliente → **404 na Network** (sem revelar existência); operar em `atlas-platform` normalmente (com grant → 200; sem grant → 403).
4. **Request sem contexto de empresa**: chamada a rota `@TenantScoped` sem `companyId` → **404 uniforme** na Network.

> **Nota de escopo**: a SPEC §12 (arquivo fora do escopo autorizado desta correção) permanece como fonte dos 8 passos originais; esta seção registra os 2 passos adicionais exigidos pelo PM e usados por `VAL-03b`.
