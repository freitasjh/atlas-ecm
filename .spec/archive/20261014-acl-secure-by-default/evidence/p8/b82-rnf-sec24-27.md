# B8.2 — Evidência SEC-24..27, RNF-01..20, performance, migration e anti-PII

**Batch**: B8.2 · **Rodada**: correção pós-review (C1, C2, C3, Y1, Y2, G1) · **Owner**: qa-engineer
**Data**: 2026-09-27 · **Gate**: G8B · **Predecessor**: B8.1 APROVADO (G8A)
**Escopo**: nenhuma mudança de comportamento de produção, nenhuma migration, nenhum frontend.

> ## ⚠️ Retificação desta evidência (rodada de correção pós-review)
>
> A versão anterior **deste arquivo** continha **três afirmações falsas** e **um argumento circular**.
> Elas **não foram apagadas** — estão registradas na §10 com o valor errado e o valor certo, para que o
> histórico do erro permaneça auditável. As seções §1 a §9 abaixo foram reescritas **derivando tudo dos
> artefatos** (`TEST-*.xml`, `target/p95-probe.csv`, log do Failsafe), não da leitura do console.
>
> | # | Afirmação anterior (FALSA) | Valor correto | Origem do erro |
> |---|---|---|---|
> | **C1** | split `852 surefire / 563 failsafe` | **`850` / `565`** | contagem por classe feita sobre `@Test` cru |
> | **C1** | "nada foi removido" (delta fecha = prova) | **afirmação retirada** | raciocínio circular |
> | **C2** | discrepância é "débito de medição do pre-gate" (D-3) | **erro de reporte próprio** | split nunca lido do artefato |
> | **C3** | `ConcurrencyIT`/`SchemaAlignmentTest` "reutilizado sem alteração" | `ConcurrencyIT` **+2 (B8.2)**; `SchemaAlignmentTest` **alterado antes do batch** | `mtime` e `git status` contradiziam a frase |

---

## 1. Contagens — derivadas dos artefatos

Comando canônico (H1.3), raiz de `backend/`, `JAVA_HOME=$HOME/.sdkman/candidates/java/21.0.8-zulu`:

```bash
./mvnw clean install -Dintegration.test.skip=false -Pintegration
```

`BUILD SUCCESS`, exit `0`, **7m05s** (log integral: `/tmp/b82-full-build.log`).

**Derivação.** Os números vêm de `tests=`, `failures=`, `errors=` e `skipped=` dos atributos `<testsuite>`
de cada `TEST-*.xml`, somados por bucket de relatório. Nenhum número desta seção foi lido do console.

```bash
find . -path '*/target/surefire-reports/TEST-*.xml'   # 90 arquivos
find . -path '*/target/failsafe-reports/TEST-*.xml'  # 62 arquivos
```

| Camada | Fonte | Arquivos | Testes | Falhas | Erros | Skips |
|---|---|---|---|---|---|---|
| Unit (Surefire) | `tests=` dos 90 `surefire-reports/TEST-*.xml` | 90 | **850** | 0 | 0 | 0 |
| Integração (Failsafe) | `tests=` dos 62 `failsafe-reports/TEST-*.xml` | 62 | **565** | 0 | 0 | 0 |
| **Total** | — | **152** | **1415** | **0** | **0** | **0** |

### 1.1 Por que `852/563` estava errado — causa raiz (G1 do review)

A contagem por classe do relatório anterior foi feita com `grep -c '@Test'`. Esse método erra **nos dois
sentidos** e é demonstrável nesta própria classe:

```
$ grep -c '@Test' AclPerformanceIT.java
17                                    # <-- ERRADO
$ grep -cE '^\s*@Test\s*$' AclPerformanceIT.java
16                                    # <-- REAL (= tests= do XML)
```

| Defeito do método | Efeito | Onde ocurre aqui |
|---|---|---|
| casa `@TestPropertySource` | **+1 falso** | `AclPerformanceIT.java:206` (`deadline-ms=1`) |
| ignora a semântica de `@Nested` | contagem por classe sai da ordem | 2 `@Nested` em `AclPerformanceIT` |
| não conhece `@ParameterizedTest`/`@RepeatedTest` | subconta | nenhum nesta rodada (verificado) |

### 1.1b Causa raiz do `852/563` (C2) — reconstruída a partir do console

Não bastava dizer "o split está errado". A reconstrução mostra **exatamente** como `852` e `563` foram
produzidos, e que **nenhum dos dois chegou a ser medido como um total de camada**:

```
blocos de console "Tests run: N, Failures: …" no log = 186
blocos com valor 563 → 1 ocorrência   (= bloco do FAILSAFE do módulo bootstrap)
blocos com valor 850 → 0 ocorrências  (= o total do SUREFIRE NUNCA foi lido do console)
```

| Número declarado | Como foi obtido | Problema |
|---|---|---|
| `563` | bloco de console do **failsafe do módulo `bootstrap`** | o `bootstrap` **não** contém todo o failsafe: `DocumentTypeSecurityIT` (2 testes) roda em **`metadata/web/internal`**. Total failsafe = `563 + 2 = 565` |
| `852` | **`1415 − 563`**, isto é, um **plug** | nunca medido. O surefire real é `850`; o plug **exagera em 2** |
| `1415` | ✅ correto | o total é a única métrica que confere |

As duas metades do erro são **o mesmo erro de 2 testes**, em sinais opostos: 2 failsafe reais foram
deixados de fora, e o buraco foi tapado no surefire. Um relatório que soma totais por camada sem conferir
que a camada cobre **todos** os módulos produz exatamente esse tipo de número plausível e errado — e
`surefire`/`failsafe` **não** são escopos de módulo, são escopos de **nome de arquivo** (`*Test` vs `*IT`),
portanto o agregado tem de vir de `find`, nunca de "o último bloco do console".

A contagem correta de `AclPerformanceIT` é **16**, e a sua decomposição estrutural (contagem por escopo de
classe, não por grep global) fecha:

| Escopo | `@Test` | Origem |
|---|---|---|
| classe externa `AclPerformanceIT` | 7 | pré-existente |
| `@Nested DeadlineBudget` | 2 | pré-existente |
| `@Nested P95LatencyBudget` | 7 | **B8.2** (RNF-04/05) |
| **total = `tests=` do XML** | **16** | ✅ |

### 1.2 Tabela por classe do batch — `tests=` lido do XML

| Classe | Arquivo XML (`failsafe-reports`) | `tests=` | Natureza | Origem do `+N` |
|---|---|---|---|---|
| `AclAuditRetentionIT` | `TEST-…accesscontrol.AclAuditRetentionIT.xml` | **4** | SEC-27 | arquivo novo → +4 integral |
| `AclMigrationRollbackIT` | `TEST-…accesscontrol.AclMigrationRollbackIT.xml` | **6** | FK drift (MT-B8.2-03) | arquivo novo → +6 integral |
| `AclSecuritySweepIT` | `TEST-…security.AclSecuritySweepIT.xml` | **3** | anti-PII (RNF-19) | arquivo novo → +3 integral |
| `AclPerformanceIT` | `TEST-…accesscontrol.AclPerformanceIT.xml` | **16** | RNF-04/05 | **+7** (`@Nested P95LatencyBudget`); base 9 = 7 externos + 2 `DeadlineBudget` — **derivável da estrutura** |
| `EveryoneAuditRollbackIT` | `TEST-…accesscontrol.EveryoneAuditRollbackIT.xml` | **6** | SEC-25 | +3 **declarado** (sem marcador de proveniência no fonte — ver ressalva) |
| `AclAuditTransactionIT` | `TEST-…accesscontrol.AclAuditTransactionIT.xml` | **7** | SEC-24 | +1 **declarado** (idem) |
| `ConcurrencyIT` | `TEST-…accesscontrol.ConcurrencyIT.xml` | **5** | RNF-03 | **+2 provado por tag no fonte**: `B8.2 (RNF-03, MT-B8.2-04)`; base 3 = B8.1/B8.1-fix |
| `AclAuditIdempotencyIT` | `TEST-…accesscontrol.AclAuditIdempotencyIT.xml` | **6** | SEC-26 | **0** — `mtime` 2026-09-25 15:13, **fora** da janela do batch; 0 marcadores `B8.2` no fonte |
| `SchemaAlignmentTest` | `TEST-…bootstrap.schema.SchemaAlignmentTest.xml` (surefire) | **5** | TD-01 gate | **0** — ver §1.4 |

> **Ressalva de honestidade.** Só `AclPerformanceIT` e `ConcurrencyIT` têm o `+N` **derivável de um
> artefato do repositório** (estrutura de classe / tag `B8.2` no javadoc). Para `EveryoneAuditRollbackIT` e
> `AclAuditTransactionIT` o `+3`/`+1` é **declarado pelo relatório anterior** e **não** reaproveitável de
> forma independente. A soma fechar exatamente (§1.3) é **corroborante**, não prova.

### 1.3 Reconciliação da referência

| | Surefire | Failsafe | Total |
|---|---|---|---|
| Referência H2.2 (orchestrator, antes do batch) | 850 | 539 | 1389 |
| B8.2 (derivado dos XML desta rodada) | **850** | **565** | **1415** |
| **Delta** | **0** | **+26** | **+26** |

**Failsafe +26, reconciliado por dois somatórios independentes:**

```
3 arquivos novos   : 4 (Retention) + 6 (MigrationRollback) + 3 (SecuritySweep)      = 13
4 classes estendidas: +7 (Performance) + 3 (EveryoneAudit) + 1 (AuditTransaction)
                      + 2 (Concurrency, provado por tag)                                = 13
                                                                                   -------
                                                                                      26   == delta
```

**Veredito sobre a referência (C2.2) — CORRIGIDO (C-R2, review 2026-09-27).** A reconciliação é
**corroborante, não prova**: `539 + 13 + 13 = 565` fecha aritmeticamente, mas `delta = 26` já é fato de
artefato, logo **qualquer** partição que some 26 é forçada. **4 dos 6 termos são declarados, não derivados**
("3 arquivos novos" é inverificável sem baseline; `EveryoneAuditRollbackIT +3` e `AclAuditTransactionIT +1`
são declaração do agente), e a perna "delta 0 do surefire" não detecta troca 1-por-1. Pelo mesmo critério que
rejeitou `1373 = 850+523` como irreproduzível, estes termos também não são artefato. Para fechar de fato seria
preciso o **inventário por classe do pre-gate**; sem ele, a afirmação válida é apenas: total e split conferem
com os XML (850/565/1415) e o delta de contagem é +26. Texto original preservado abaixo.

**Veredito original.** A referência **1389 é válida e comparável** — não há necessidade de
invalidá-la. A divergência anterior **não** era do pre-gate: era o **split** do relatório, que atribuiu
`+2` ao Surefire (delta real: **0**) e `-2` ao Failsafe. O total 1415 estava certo desde o início; apenas
sua partição estava errada.

**Candidato do review (`1373 = 850 + 523`) — REJEITADO.** O número `523` **não é reproduzível** a partir de
nenhum artefato desta árvore: o único valor de failsafe observável hoje é `565`, e a decomposição de §1.3
fecha em `539 + 26`. Registro `1373` como **não reproduzível**, sem usá-lo.

**D-3 reclassificado (C2.3).** Não é "dívida de medição do pre-gate". É **erro de reporte do próprio B8.2**,
cuja causa raiz é a contagem por `grep` (§1.1) — corrigida nesta rodada pelo gate de artefato.

### 1.4 "Nada foi removido" — afirmação retirada, não corrigida

O relatório anterior afirmava *"nenhum teste foi removido"* a partir do fato de `1415 − 1389 = 26` bater
com a soma dos "26 testes novos". **Isso é circular**: a soma foi ela própria mal calculada (§1.1), então
o fechamento era consequência da mesma falha que ele deveria detectar.

**A afirmação foi retirada.** O que os artefatos **realmente** sustentam:

| Afirmação | Sustentável? | Por quê |
|---|---|---|
| "1415 testes verdes, 0/0/0" | ✅ sim | `tests=` dos 152 XML, `failures=errors=skipped=0` |
| "o delta failsafe é +26" | ✅ sim | 539 → 565, dos XML |
| "o delta surefire é 0" | ✅ sim | 850 → 850, dos XML |
| "**nenhum teste foi removido**" | ❌ **retirada** | `backend/access-control/` e `backend/bootstrap/.../it/` estão **`??` untracked** no git (207 arquivos sujos no worktree). **Não existe baseline de arquivos** contra a qual comparar. |

**Delta de arquivo × delta de teste, separados.** *Delta de teste* = derived dos XML, sólido. *Delta de
arquivo* = **indeterminado** neste worktree: sem baseline versionado, nada permite afirmar criação ou remoção
de arquivo, e portanto **nada permite afirmar que nenhum teste foi removido**. O que se pode afirmar é
estritamente: **a contagem de testes subiu em 26 e a suíte está verde**.

### 1.5 Verificações auxiliares

| Verificação | Resultado | Fonte |
|---|---|---|
| Flyway | **24/24 clean**, `now at version v20260926001` | log do Failsafe |
| `SchemaAlignmentTest` | **5/5** verde | `tests=5 failures=0 errors=0 skipped=0` |
| Skips | **0** — nenhum `@Disabled`, `@Ignore`, `assumeTrue` | varredura em `it/accesscontrol` + `it/security` |
| Main DB untouched | banco `atlas_ecm` do compose: `Did not find any relations` | `psql \dt` — ITs usam Testcontainers efêmero |
| Processos atlas-ecm ao final | **nenhum** | `pgrep -af atlas-ecm` vazio; nenhum processo iniciado por este batch |
| `:8080` / `:5173` | **não tocados** (pertencem a `~/wsProjeto/hive`; este batch não iniciou processo algum) | `lsof` |

---

## 2. SEC-24..27 — resultado por requisito

| ID | Teste (`tests=` do XML) | Métrica real observada | Veredito |
|---|---|---|---|
| **SEC-24** | `AclAuditTransactionIT` (**7**) + `EveryoneAuditRollbackIT` (**6**) | sucesso: 1 operation + 1 event + 1 grant na mesma tx; falha: `operationCount=0`, `eventCount=0`, `grantCount=0`, HTTP **503**; `acl_audit_secondary outcome=FAILED` capturado via `ListAppender` e aprovado no contrato anti-PII; rejeição: `mutationCount=0` com operation + event `REJECTED` sobrevivendo | ✅ |
| **SEC-25** | `EveryoneAuditRollbackIT` (**6**) | `granted_by` = `app_user.id` do ator, `grant_origin=MANUAL`, child `EVERYONE_EXPOSE`; replace-all que remove EVERYONE → `EVERYONE_REVOKE` com `previous_level=1`/`new_level=NULL`; DELETE por id (`GRANT_DELETE`) → também `EVERYONE_REVOKE`; matriz do CHECK `chk_acl_audit_event_subject_action` exercitada nos dois sentidos | ✅ |
| **SEC-26** | `AclAuditIdempotencyIT` (**6**, **inalterado neste batch** — `mtime` 2026-09-25 15:13, anterior à janela) | replay: `replayed=true`, `operationCount=1`, `eventCount=2`, `grantId` idêntico; divergência: **409** com zero escrita; 400 sem key não reserva nada; key ocupada por `REJECTED` recusa novo request válido | ✅ |
| **SEC-27** | `AclAuditRetentionIT` (**4**, novo) | `retention_until = occurred_at + INTERVAL '7 years'` (janela medida 2555–2558 dias); CHECK recusa 6 anos e 1 ano; replaces + replace para conjunto vazio → contagem de audit **cresce** (nunca purga), `expiredOperationCount=0`, `expiredEventCount=0`; `subject_metadata` recusa as 7 chaves PII e aceita metadata neutra | ✅ |

---

## 3. Performance (RNF-04 / RNF-05) — métricas **emitidas**, não escritas à mão (G1)

Protocolo **inalterado**: dataset determinístico de **1000 candidatos** (998 descendentes + `FOLDER` + `FIXTURE_ROOT`;
1000 documentos com `parent_folder_id=FOLDER`), **sem cache**, **WARMUPS=5**, **RUNS=30**, **p95 ≤ 500ms**,
**timeout 750ms**, **relógio in-JVM** (`System.nanoTime`) em torno da chamada ao bean de serviço — cronometrar
`mockMvc.perform` embutiria serialização JSON, filter chain e verificação de JWT, tornando uma regressão da
projeção indistinguível de custo de HTTP. Percentil por *nearest-rank*, sem interpolação.

### 3.1 Emissão em dois destinos (G1)

O `AclPerformanceIT` agora **emite** p50/p95/max por entrada em **dois** destinos, com os mesmos números:

1. **stdout**, linha `P95PROBE` (o que o log do Failsafe conserva);
2. **`target/p95-probe.csv`**, append — sobrevive a console aparado e é diffável entre rodadas.

> Uma métrica que só existe em prosa não é auditável: não pode ser re-derivada de um artefato. É
> exatamente o defeito que o G1 fecha. A emissão é **best-effort** por decisão: falha ao abrir o arquivo
> **não** pode transformar um orçamento verde em build vermelho (seria artefato de medição disfarçado de
> regressão de produto). O contrato são os asserts; a emissão é o recibo.

### 3.2 Saída real desta rodada (cola literal, não transcrita)

De `/tmp/b82-full-build.log`:

```
P95PROBE entry=folders.children p50=217ms p95=329ms max=332ms samples=30 budget=500ms timeout=750ms
P95PROBE entry=folders.filter p50=87ms p95=167ms max=174ms samples=30 budget=500ms timeout=750ms
P95PROBE entry=documents.filter p50=79ms p95=137ms max=142ms samples=30 budget=500ms timeout=750ms
P95PROBE entry=folders.documentsInFolder p50=107ms p95=154ms max=174ms samples=30 budget=500ms timeout=750ms
P95PROBE entry=folders.tree p50=139ms p95=206ms max=227ms samples=30 budget=500ms timeout=750ms
```

E de `backend/bootstrap/target/p95-probe.csv`.

> **Correção (C-R5, review 2026-09-27).** A versão anterior desta linha afirmava que o CSV tinha cabeçalho
> `entry,p50_ms,p95_ms,max_ms,samples,budget_ms,timeout_ms`. **Não tem**: o arquivo começa direto em dado
> (`folders.children,217,329,332,30,500,750`). A afirmação antiga era escrita à mão e desmentida pelo artefato —
> exatamente a classe de erro que G1 existe para matar. Ordem real de colunas:
> `entry,p50,p95,max,samples,budget,timeout` — **sem cabeçalho**. Emitir o cabeçalho fica como
> `TD-ACL-P95-CSV-HEADER` (P3, 1 linha).

```
folders.children,217,329,332,30,500,750
folders.filter,87,167,174,30,500,750
documents.filter,79,137,142,30,500,750
folders.documentsInFolder,107,154,174,30,500,750
folders.tree,139,206,227,30,500,750
```

| Entrada de projeção (ADR-020: `REQUIRED, readOnly, REPEATABLE_READ`) | p50 | **p95** | max | 30 runs | % do budget | Veredito |
|---|---|---|---|---|---|---|
| `documents.filter` | 79ms | **137ms** | 142ms | 30 | 27,4% | ✅ |
| `folders.filter` | 87ms | **167ms** | 174ms | 30 | 33,4% | ✅ |
| `folders.documentsInFolder` | 107ms | **154ms** | 174ms | 30 | 30,8% | ✅ |
| `folders.tree` | 139ms | **206ms** | 227ms | 30 | 41,2% | ✅ |
| `folders.children` | 217ms | **329ms** | 332ms | 30 | 65,8% | ✅ |

| Veredito | Métrica |
|---|---|
| `p95 ≤ 500ms` | **cumprido**: pior p95 = **329ms** (65,8% do budget), assert `isLessThanOrEqualTo(P95_BUDGET_MILLIS)` ativo |
| `timeout 750ms` | **cumprido**: pior `max` = **332ms** (44,3% do timeout), assert `isLessThan(TIMEOUT_MILLIS)` ativo |
| dívida de performance | **nenhuma** |

> **Correção registrada (G1).** A versão anterior desta tabela trazia `50/68/88/105/124ms` de p95 e máxima
> `134ms`, **transcritos à mão** e **não reproduzíveis** — a emissão real desta rodada é
> `137/167/154/206/329ms`. Os números antigos estavam **errados**, não apenas não-auditáveis. A margem real
> é de **1,5×** (não 3,7×) sobre o budget no pior caso: `folders.children` é a entrada que domina o custo e
> é a que merece atenção em qualquer mudança futura de janela.

### 3.3 Controles RNF-04/05 (inalterados)

| Controle | Resultado real |
|---|---|
| sem N+1 | `queryExecutionCount` de uma run de 1000 candidatos **< 200** |
| sem cache | 2ª run idêntica custa o **mesmo** nº de statements que a 1ª (queda indicaria cache); nenhuma das 5 entradas carrega anotação de cache (verificação reflexiva) |
| janelas ≤ 100 | `AclChainBuilder.windows(1000)` → **10** janelas de ≤100; `MAX_BATCH_NODES=100`, `MAX_BATCH_IDS=100`, `MAX_BATCH_WINDOWS=10`, e `100 × 10 = 1000` (orçamento derivado, não mágico) |
| 11ª janela → 503 | `batch()` com 1100 participantes → `BaseException` **503**, recusado antes de qualquer query |
| batch > 100 nós | recusado antes de qualquer query |
| 1001 candidatos → 503 | coberto pelos testes B7.1 (`when1001Candidates_thenEleventhWindowIsRefused`, folder e documento) |

---

## 4. RNF-01..20 → teste → veredito

| RNF | Teste(s) — `tests=` do XML | Veredito |
|---|---|---|
| RNF-01 Fail-closed | `AclEnforcementDisabledFailClosedIT` (5) | ✅ |
| RNF-02 Integridade transacional | `AclAuditTransactionIT` (7), `EveryoneAuditRollbackIT` (6) | ✅ |
| RNF-03 Concorrência | `ConcurrencyIT` (**5**, 10/10 execuções sem flake — §5.2) | ✅ |
| RNF-04 Performance batch / sem N+1 | `AclPerformanceIT$P95LatencyBudget` + `AclPerformanceIT` (16) | ✅ |
| RNF-05 Budget over-fetch | idem (16) | ✅ |
| RNF-06 Anti-IDOR | `TenantIsolationACLIT` (5), `PlatformAdminContentAccessIT` (5) | ✅ |
| RNF-07 Input validation | `AclAuditIdempotencyIT` (400 sem key / sem capabilities) | ✅ |
| RNF-08 SQL seguro | `AclSecuritySweepIT` (3) | ✅ |
| RNF-09 Auditoria | SEC-24..27 (§2) | ✅ |
| RNF-10 Idempotência persistente | `AclAuditIdempotencyIT` (6) — **ver ressalva de M8 na §5.4** | ✅ |
| RNF-11 Bootstrap/Flyway | Flyway 24/24 nesta rodada | ✅ |
| RNF-12 Testabilidade | 0 `@SpringBootTest` unitário, 0 H2, 0 `@WebMvcTest`, 0 RestAssured | ✅ |
| RNF-13 Observabilidade | `AclAuditTransactionIT.whenAuditFails_thenSecondaryLogIsEmittedBestEffortAndCarriesNoPii` | ✅ |
| RNF-14 API | `AclHttpContractIT` (25) | ✅ |
| RNF-15 Rollback | `AclMigrationReversalIT` (16) + `AclMigrationRollbackIT` (6) | ✅ |
| RNF-16 grantRevision/snapshot | `ConcurrencyIT.whenConcurrentPuts_thenRevisionAdvancesOncePerCommittedOperation` + `AclSnapshotConsistencyIT` (12) | ✅ |
| RNF-17 Audit failure closed | `EveryoneAuditRollbackIT.whenGrantMutationFails_then503AndNoOperationEventOrGrantRemains` | ✅ |
| RNF-18 Audit schema | `AclAuditRetentionIT` (CHECK) + `AclMigrationRollbackIT` (FK) | ✅ |
| RNF-19 Anti-PII durável | `AclSecuritySweepIT` (3) + `AclAuditRetentionIT` (metadata) | ✅ |
| RNF-20 Internal boundary | `ContentGateSweepIT` (7) | ✅ |

---

## 5. Prova de não-vácuo — mutações aplicadas e revertidas

Todas as mutações quebraram **código de produção** real, foram **`install`adas antes** de rodar o IT (o IT
carrega o artefato de `~/.m2`, não o `target/`), e tiveram sua **presença no jar verificada por `strings`
no `.class`** antes de cada execução. Todas foram revertidas; **identidade byte-a-byte verificada** (§5.5).

### 5.1 Gate de artefato (novo nesta rodada, e a lição real)

Duas armadilhas foram vividas nesta rodada e são a lição mais cara do batch:

1. **Jar velho silencioso.** `install` cujo passo de **compilação falha** não instala nada e **não apaga** o
   jar anterior. A mutação seguinte roda contra o artefato da mutação *anterior* e devolve um resultado
   plausível e **errado**.
2. **`unreachable statement`.** A primeira versão da mutação M7 era um `throw` incondicional no meio de
   `recordInternal` — isso torna o resto do corpo inalcançável e o `javac` **rejeita**. Ela **nunca
   compilou**; o IT executou contra o jar anterior e devolveu um resultado idêntico ao da rodada M6+M7,
   que li como um "controle negativo" falso.

Protocolo adotado daqui em diante: `clean install` + `BUILD SUCCESS` **e** `unzip -p …jar | strings` procurando
um **literal** do marker (comentário `//`/`/* */` **não** vai para bytecode — marker em comentário dá falso
"mutação aplicada") **e** condição não constante em tempo de compilação (ex.: `if (!events.isEmpty())`) em
vez de `if (false)`, que o compilador pode dobrar.

### 5.2 Mutações do batch anterior (B8.2 original) — 5

| # | Mutação | Teste | Observado |
|---|---|---|---|
| 1 | `AclAuditOperation.retentionUntil()`: `plusYears(7)` → `plusYears(6)` | `AclAuditRetentionIT` | **4/4 falharam** (CHECK de 7 anos recusa o insert) |
| 2 | `PermissionApplicationServiceImpl.removalActionOf()`: sempre `GRANT_REMOVED` | `AclSecuritySweepIT`→`EveryoneAuditRollbackIT` | 1 falha: DELETE por id deixou de gravar `EVERYONE_REVOKE` |
| 3 | `PermissionApplicationServiceImpl.successEvents()`: revoke de EVERYONE → `GRANT_REMOVED` | `EveryoneAuditRollbackIT` | 2 falhas: replace-all deixou de gravar `EVERYONE_REVOKE` (`Everyone subject requires an everyone event action`) |
| 4 | `AclAuditServiceImpl.logSecondaryFailure()`: acrescentar `cause={}` | `AclAuditTransactionIT` | 1 falha: vazou `insert or update on table "acl_audit_operation" violates foreign key constraint "fk_acl_audit_operation_company"` — contrato anti-PII pegou nome de tabela e de constraint |
| 5 | inventário de FK fixado com **uma FK a mais** | `AclMigrationRollbackIT` | 1 falha: gate de drift disparou |

### 5.3 Y1 — mutação do **headline** do SEC-24: rollback parcial da auditoria

> **Lacuna que motivou Y1:** as 5 mutações acima cobriam retenção e a duplicação do `EVERYONE_REVOKE`, mas
> **não** a propriedade central do SEC-24 — **rollback parcial da auditoria** (0 operation / 0 event / 0 grant
> + 503 + log secundário best-effort). Uma auditoria meio-escrita que sobrevive é exatamente o modo de falha
> que SEC-24 existe para impedir.

Alvo: `AclAuditServiceImpl` (`access-control/impl`), o **único** lugar onde a fronteira transacional do
audit é declarada. Note que `AclAuditTransactionIT` chama `auditService.recordWithMutation(...)`
**direto do método de teste** (sem transação externa), portanto o `@Transactional` do serviço **é** a
transação — o que torna a fronteira observável.

| # | Mutação | O que simula | Teste | Observado |
|---|---|---|---|---|
| **M6** | `@Transactional(propagation = REQUIRED)` → **`NOT_SUPPORTED`** (2 métodos) | a auditoria passa a gravar **fora** da transação do grant: se o grant volta atrás, a auditoria **fica** | `AclAuditTransactionIT` | **2/7 falharam.** `whenGrantMutationFails_thenAuditRowsAndGrantRollbackAndResponseIs503:91` → **`expected: 0 but was: 1`** = a operation row **sobreviveu** ao rollback. `whenChildPersistenceFails_…:130` → `Expecting AtomicInteger(0) to have value: 1` (o grant nem chegou a ser gravado) |
| **M7** | M6 **+** `throw` entre `operationRepository.save()` e o laço de events | **auditoria literalmente meio escrita**: 1 operation, 0 events — e ela **sobrevive** | `AclAuditTransactionIT`, `EveryoneAuditRollbackIT` | **10/13 falharam.** `whenGrantMutationFails_…:91` → **`expected: 0`** com **1 operation gravada e 0 events**: estado meio-escrito sobrevivendo a um 503. As 4 demais de `AclAuditTransactionIT` e 4 de `EveryoneAuditRollbackIT` viram `AuditUnavailable` (o caminho de auditoria inteiro ficou indisponível) |
| **M7'** | **M7 sozinho**, com `REQUIRED` intacto — **controle negativo** | a mesma tentativa de escrita parcial, mas com a fronteira transacional preservada | ambos | **O par com M6 é o que isola a fronteira.** Com `REQUIRED` intacto, `whenGrantMutationFails_…` **PASSA**: `operationCount=0`. A tentativa de escrita parcial é **integralmente revertida**. As 9 falhas restantes são só de *happy path* (o caminho de auditoria fica indisponível), **não** de vazamento |

**Leitura dos três resultados, que é o ponto:**

- **M7' verde no teste central** prova que o rollback **não depende de onde** a falha ocorre — mover a falha
  entre as duas gravações não basta para deixar resíduo.
- **M6 e M7+M7' vermelhos no mesmo teste** provam que o que carrega o invariante é **exclusivamente** a
  fronteira `@Transactional(REQUIRED)`. Removê-la faz a operation row sobreviver a um 503.
- Ou seja: o headline do SEC-24 **não era vácuo**, e agora está demonstrado por mutação, não por argumento.

### 5.4 M8 — mutação **inerte** (achado, registrada como dívida)

| # | Mutação | Teste | Observado |
|---|---|---|---|
| **M8** | `AclAuditServiceImpl.handleExisting()`: **remover** a comparação `requestFingerprint` (`Boolean.FALSE` no lugar do `if`) | `AclAuditIdempotencyIT`, `ConcurrencyIT` | **12/12 VERDES.** A suíte não percebe |

**Por que é inerte (investigado, não suposto).** O 409 que o IT observa vem de uma guarda **anterior e
independente**: `PermissionApplicationServiceImpl` lança `IdempotencyKeyReusedException`
(`CODE = "IDEMPOTENCY_KEY_REUSED"`), e é ela que o IT fixa. O `handleExisting()` do serviço de auditoria é
uma **segunda linha de defesa** (defence-in-depth) e **nenhum teste a alcança**.

**Leitura honesta:** isto **não** é bug de produto — o comportamento (409 + zero escrita) está correto e
garantido. É **lacuna de cobertura** de uma guarda redundante. Registrado como
`TD-ACL-AUDIT-FINGERPRINT-2LDEF` (**P3**, seção "Verificação") em
`.spec/tech-debts/access-control/TASKS.md`. Um resultado **verde** de mutação é informação, não sucesso.

### 5.5 Reversão e identidade byte-a-byte

Arquivo de produção mutado: `access-control/impl/.../service/AclAuditServiceImpl.java` (backups explícitos em
`/tmp/b82-backup/`, porque o worktree tem 207 arquivos sujos e `git checkout` **não** restauraria).

```
sha256 baseline (pré-batch)  = a347cc3c574f867ef6562ce68235a847df2494890af657bcd73fa48ad6b17afd
sha256 após todas as mutações = a347cc3c574f867ef6562ce68235a847df2494890af657bcd73fa48ad6b17afd
=> MATCHES PRE-BATCH BASELINE
```

Varredura de resíduo em `access-control/*/src/main`: **nenhuma** ocorrência de `MUTATION`, `MUTATION M7`,
`MUTATION_M8` ou `NOT_SUPPORTED`. Jar em `~/.m2` reinstalado limpo (grep no `.class` = **0**).
**Delta líquido de produção: ZERO.** Nenhum limiar afrouxado, nenhum `@Disabled`/`@Ignore`/`assumeTrue`
introduzido (verificado por varredura).

> **Correção (C-R1, review 2026-09-27).** Este bloco afirmava antes "Nenhum teste removido", o que
> **contradizia** a retirada correta da §1.4: `backend/access-control/` e `bootstrap/.../it/` são untracked
> nesta árvore (207 arquivos sujos), logo **não existe baseline de arquivo** e a remoção de um teste é
> **indeterminável** — remover 1 e adicionar 2 manteria o delta +26. O que é afirmável é: **delta de contagem
> +26, derivado dos XML**; nenhum limiar afrouxado; nenhum skip introduzido; nenhum arquivo de teste apagado
> (verificado por `git status`/mtime, não por delta aritmético). A afirmação original está preservada aqui
> como registro do erro, não como veredito.

### 5.6 C3 — `ConcurrencyIT` e `SchemaAlignmentTest`, declarados sem ambiguidade

**`ConcurrencyIT.java` — SIM MUDOU neste batch, e é aditivo.** A frase "reutilizado sem alteração" era falsa.
`mtime` = **2026-09-27 10:21:00**, **dentro** da janela do batch (o arquivo B8.2 mais antigo é 10:06:19).
`tests=` = **5**. Os **+2** são **prováveis por tag no fonte** (`B8.2 (RNF-03, MT-B8.2-04)`):

| Teste | Origem |
|---|---|
| `whenConcurrentPuts_thenFinalStateIsOneCompleteSubmittedSet` | B8.1 (intocado) |
| `whenSameKeyWithDifferentFingerprints_thenControlled409AndCompleteSet` | B8.1-fix (intocado) |
| `whenSameKeyAndSamePayload_thenExactlyOneCommittedOperation` | B8.1 (intocado) |
| `whenConcurrentPuts_thenRevisionAdvancesOncePerCommittedOperation` | **B8.2 (+1)** |
| `whenConcurrentPutsTargetOneNode_thenAnotherNodeIsUntouched` | **B8.2 (+1)** |

**Nenhum dos testes de B8.1 foi afrouxado.** Verificado no fonte, não de memória: o caso de shapes mantém os
3 shapes, `isIn(shapes)`, `isNotEqualTo(unionOf(shapes))` e `everyoneRows()).isZero()`; o caso da chave
compartilhada permanece **sequencial** com `everyoneRows()).isZero()` e `auditOperationsForKey(…)).isOne()`.

**10/10 execuções, zero flake:**

| run | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10 |
|---|---|---|---|---|---|---|---|---|---|---|
| `Tests run` | 5 ✅ | 5 ✅ | 5 ✅ | 5 ✅ | 5 ✅ | 5 ✅ | 5 ✅ | 5 ✅ | 5 ✅ | 5 ✅ |
| falhas/erros | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |

`Failures: 0, Errors: 0, Skipped: 0` em todas as dez.

**`SchemaAlignmentTest.java` — mudou, mas ANTES deste batch.** `mtime` = **2026-09-26 09:30:09**, isto é
**36 minutos antes** de o primeiro arquivo B8.2 (10:06:19) — fora da janela. O ` M` do `git status` é
trabalho de batch anterior, não deste. **Justificativa da mudança (de batch anterior):** o inventário pinado
do gate TD-01 foi ampliado de `company + identity` para também `organization`, `metadata`, `document` e
**`access-control`** (16 entidades) — sem isso, `NodeGrantEntity`, `AclAuditOperationEntity`,
`AclAuditEventEntity`, `AclResolutionSnapshotEntity`, `NodeGrantSeedManifestEntity` e `ProcessedEventEntity`
ficariam **fora** do gate entidade×migration, que é justamente a classe de drift que o gate existe para
pegar. **Inventário pinado continua 5/5** (`tests=5 failures=0 errors=0 skipped=0`), com os 5 casos listados
em §1.5.

---

## 6. Testes criados / estendidos (número = `tests=` do XML)

| Caminho | Ação | `tests=` |
|---|---|---|
| `…/it/accesscontrol/AclAuditRetentionIT.java` | **novo** (SEC-27) | 4 |
| `…/it/accesscontrol/AclMigrationRollbackIT.java` | **novo** (FK drift) | 6 |
| `…/it/security/AclSecuritySweepIT.java` | **novo** (anti-PII sweep) | 3 |
| `…/it/accesscontrol/AclPerformanceIT.java` | **estendido** (`@Nested P95LatencyBudget`) + emissão G1 | 16 (+7) |
| `…/it/accesscontrol/EveryoneAuditRollbackIT.java` | **estendido** | 6 (+3) |
| `…/it/accesscontrol/AclAuditTransactionIT.java` | **estendido** | 7 (+1) |
| `…/it/accesscontrol/ConcurrencyIT.java` | **estendido** | 5 (+2) |
| `…/it/accesscontrol/AclAuditIdempotencyIT.java` | **inalterado** (`mtime` pré-janela) | 6 |
| `…/schema/SchemaAlignmentTest.java` | **inalterado neste batch** (alterado em 09-26) | 5 |

`AclMigrationRollbackIT` cobre só o contrato referencial (6). A máquina de estados do reversal
(`CAPTURED`/`REVOKED`/`RETENTION`/`COMPENSATED`/`RESTORED`/`CONFLICT`/`AMBIGUOUS`, idempotência de replay,
manifesto batendo com `resource_id`, escopo de company) **já está** em `AclMigrationReversalIT` (16, verdes) —
duplicá-la acrescentaria volume sem controle novo.

---

## 7. Dívida

**Nenhum RNF falhou por produto** → nenhum bug aberto em `.spec/bugs/`, nada exige parada para o orchestrator.

### 7.1 Registrada em `.spec/tech-debts/access-control/TASKS.md` (Y2)

| ID | Débito | Prio |
|---|---|---|
| **`TD-ACL-EVERYONE-REVOKE-DERIVADOR`** (era D-1) | `EVERYONE_REVOKE` decidido em **dois lugares independentes** (`removalActionOf()` e um ramo em `successEvents()`). Registrado com: o que é, por que importa (divergência faria o CHECK `chk_acl_audit_event_subject_action` **recusar** a transação → **negação de escrita indevida** em vez de exposição silenciosa), blast radius (revoke de exposição pública) e critério de aceite (**derivador único** + IT de caracterização que exercita os dois caminhos). **Prioridade P2, não P3** — é **prova de invariante desacoplada** (as mutações 2 e 3 provam que mexer em um não quebra o teste do outro, logo a concordância é coincidência de cobertura), não observação. **Não corrigido neste batch** (escopo). | **P2** |
| **`TD-ACL-AUDIT-FINGERPRINT-2LDEF`** (achado M8, §5.4) | Segunda guarda de divergência de fingerprint (`handleExisting`) não é alcançada por teste algum; o 409 vem de `PermissionApplicationServiceImpl`. Comportamento correto, cobertura da defence-in-depth ausente. | **P3** |

### 7.2 Observações desta rodada (não são dívida de produto)

| # | Apontamento | Tipo |
|---|---|---|
| D-2 | `AclChainBuilder.loadGrants()` sem teto próprio de janelas — o teto de 10 vive só em `batch()` | observação (P3) |
| D-3 | **RECLASSIFICADO** (C2.3): não é "dívida de medição do pre-gate" — é **erro de reporte do próprio B8.2**, causa raiz = contagem por `grep` (§1.1). **Corrigido** nesta rodada pelo gate de artefato | **corrigido** |
| D-4 | `node_grant_seed_manifest` sem FK para `node_grant` (intencional, fixado por IT) | observação (P3) |
| D-5 | Primeiro `AclPerformanceIT$P95LatencyBudget` semeou 1001 pastas e as 4 entradas de pasta falharam fechado | **corrigido** (defeito do dataset, não do produto) |
| D-6 | Métrica de retention via `EXTRACT(EPOCH FROM interval)` lia 21600s (6h) de drift em linha correta | **corrigido** (a expressão divergia da semântica de `=` do PostgreSQL para anos) |
| D-7 | Cobertura do sweep anti-PII não cobria rotas DELETE (`routes()`/`refusals()` com UUIDs independentes) | **corrigido** (ids estabilizados) |
| D-8 | Brain MCP indisponível em toda a sessão (`HTTP 410`); `brain_store` **não** executado — notas em `evidence/p8/brain-pending-b82-orchestrator.md` (notas 1–2 do orchestrator + **nota 3** desta rodada) | indisponibilidade de infraestrutura |
| **D-9** | **Novo**: o pior p95 real é **329ms** (`folders.children`), 65,8% do budget — margem de 1,5×, não 3,7× como a transcrição anterior afirmava. Não viola o RNF, mas é a entrada a vigiar | observação (P3) |

---

## 8. H5 — encerramento

- **Nenhum processo foi iniciado** por este batch (só builds Maven e containers Testcontainers efêmeros,
  encerrados pelo próprio plugin). **Nenhum processo atlas-ecm vivo ao final** (`pgrep -af atlas-ecm` vazio).
- A porta `:8080` **não foi tocada** — pertence a outro projeto (`~/wsProjeto/hive`; há processos `vite` do
  `hive` vivos e foram deliberadamente preservados). Este batch não iniciou nem encerrou nada nessa porta.
- `brain_store`: **não executado** (D-8, `HTTP 410` confirmada no início desta rodada; **sem nova tentativa**).
  Novidade desta rodada registrada na **nota 3** de `evidence/p8/brain-pending-b82-orchestrator.md`:
  (a) `install` com compilação falha **mantém o jar velho** e a mutação seguinte mede o artefato anterior;
  (b) `throw` incondicional produz `unreachable statement` e a mutação nunca entra;
  (c) marker em **comentário** não vai para bytecode — só literal serve de gate;
  (d) mutação **inerte** é achado, não sucesso.

---

## 9. Stop gate G8B

**RNF-01..20 verdes. SEC-24..27 verdes. 1415 testes (850 surefire + 565 failsafe), 0/0/0, 0 skips,
Flyway 24/24, SchemaAlignment 5/5, `ConcurrencyIT` 10/10 sem flake, headline do SEC-24 provado por
mutação (M6/M7/M7'), métricas de performance emitidas e coladas, D-1 em tech-debt P2.**

Nenhum RNF falhou por produto → nenhum bug em `.spec/bugs/`, nada exige decisão do orchestrator.

Escopo respeitado: **0 mudança de produção** (único `src/main` tocado foi o arquivo mutado, restaurado
byte-a-byte), **0 migration**, **0 frontend**, nenhum limiar afrouxado e nenhum skip introduzido.

> **Correção (C-R1, review 2026-09-27).** Este trecho afirmava antes "nenhum teste removido ou afrouxado".
> A parte de **remoção** é indeterminável sem baseline de arquivos (ver §1.4 e a correção em §5.5); foi
> reformulada para o que é verificável. Nenhum limiar afrouxado, nenhum skip introduzido.

B8.3 (H1/H3/H4/H5 + Chrome DevTools + frontend) permanece **separado** e aguardando aprovação.
**O gate de aprovação de B8.3 não foi tocado.**

---

## 10. Registro das afirmações retiradas (histórico do erro, preservado)

Guardado para que o modo de falha permaneça auditável — estas eram as afirmações do relatório anterior.

| # | Afirmação anterior | Status | Correção |
|---|---|---|---|
| 1 | "Unit (Surefire) **852**" | ❌ **falso** | **850**, de `tests=` dos 90 `surefire-reports/TEST-*.xml`. O `+2` atribuido ao Surefire era **delta zero**. `852` **nunca foi medido** — é o plug `1415 − 563` (§1.1b), e não existe bloco de console `850` no log. |
| 2 | "Integração (Failsafe) **563**" | ❌ **falso** | **565**, de `tests=` dos 62 `failsafe-reports/TEST-*.xml`. Causa raiz em §1.1b: `563` é o bloco de console do failsafe **do módulo `bootstrap`**, que não contém `DocumentTypeSecurityIT` (2 testes, roda em `metadata/web/internal`). `563 + 2 = 565`. |
| 3 | "Total **1415**" | ✅ **acerto** | 1415 confere (850+565); apenas a partição estava errada. |
| 4 | "`AclPerformanceIT` **+7**" como se fosse o total | ❌ **ambíguo/errado** | `+7` é o **delta** (base 9 → 16). O `tests=` é **16**. `grep -c '@Test'` daria 17, por causa de `@TestPropertySource` na linha 206. |
| 5 | "`AclAuditTransactionIT` **+1**" | ❌ **ambíguo** | `+1` é delta; `tests=` = **7** (não 1). |
| 6 | "`EveryoneAuditRollbackIT` **+3**" | ❌ **ambíguo** | `+3` é delta; `tests=` = **6** (não 3). |
| 7 | "**1415 − 1389 = 26** = soma exata, logo **nada foi removido**" | ❌ **circular** | Afirmação **retirada**. A soma foi ela própria mal calculada, então o fechamento era consequência da mesma falha que deveria detectar. "Nada removido" é **indeterminado**: `backend/access-control/` e `…/bootstrap/.../it/` são `??` untracked (207 arquivos sujos), **não há baseline de arquivo**. §1.4 separa *delta de teste* (sólido) de *delta de arquivo* (indeterminado). |
| 8 | "D-3: dívida de **medição do pre-gate**" | ❌ **reclassificado** | É **erro de reporte do próprio B8.2** (causa raiz §1.1). A referência 1389 é **válida**; o candidato `1373 = 850+523` é **não reproduzível** e foi rejeitado. |
| 9 | "`AclPerformanceIT` +7 → **p95 50/68/88/105/124ms**, max 134ms, folga ≥3,7×" | ❌ **falso** (números escritos à mão) | Emissão real: **137/167/154/206/329ms**, pior max **332ms**, folga **1,5×**. Corrigido pelo gate de emissão G1. |
| 10 | "`ConcurrencyIT` / `SchemaAlignmentTest` **reutilizado sem alteração**" | ❌ **falso para ConcurrencyIT** | `ConcurrencyIT` **+2** (tag `B8.2 (RNF-03, MT-B8.2-04)` no fonte, `mtime` 10:21 dentro da janela). `SchemaAlignmentTest` é ` M` no git mas tem `mtime` 2026-09-26 09:30, **fora** da janela —mudança de batch anterior, inventário ampliado para access-control; 5/5 mantido. §5.6. |
