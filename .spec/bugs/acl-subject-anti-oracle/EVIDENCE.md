# B8.1-fix — Evidência de execução (etapa 3: follow-ups do review)

**Batch**: B8.1-fix · **Etapa**: 3 (Y-1..Y-5 do review + mutação 1) · **Data**: 2026-09-26
**Owner**: developer-engineer · **Predecessor**: etapa 2 (testes/evidência/build) sobre a etapa 1
(BUG-ACL-01/02/03)

Escopo desta etapa: **produção** (o anti-oracle de sujeito, a política de falha da auditoria da
negação e o log de rota inexistente), **testes**, **1 ADR** e **nenhuma migration, nenhum frontend**.

---

## 0. Resultado da suíte completa (H1.3) e o delta

```bash
cd backend && ./mvnw clean install -Dintegration.test.skip=false -Pintegration
```

`BUILD SUCCESS`, exit `0`.

| Camada | Fonte | Testes | Falhas | Erros | Skips |
|---|---|---|---|---|---|
| Unit (Surefire) | 90 `TEST-*.xml` | **850** | 0 | 0 | 0 |
| Integração (Failsafe) | 59 `TEST-*.xml` | **539** | 0 | 0 | 0 |
| **Total** | — | **1389** | **0** | **0** | **0** |

**Delta = +10 sobre a referência 1379**, e o delta é **só teste novo** (nenhum `@Test` removido,
renomeado ou desligado; nenhum assert afrouxado):

| Onde | +N | Quais |
|---|---|---|
| `PermissionApplicationServiceImplTest` | +5 | `whenTheSubjectLookupFailsWithAnInfrastructureError_…`, `whenTheGroupLookupFailsWithAnInfrastructureError_…`, `whenTheSubjectLookupIsScopedByTheCommandCompany_…`, `whenTheRejectionAuditIsUnavailable_…`, `whenTheRejectionAuditConflicts_…` |
| `SubjectTenantIT` | +2 | `whenNoTenantContext_thenIntentional404WithoutAnyDenialAudit`, `whenEveryOneIsRequestedWithAForeignSubject_thenTheRejectionRowIsExposeWithRejectedOutcome` |
| `InternalRouteNotFoundIT` | +1 | `whenUnmappedRoutePathIsAttackerControlled_thenTheLogIsBoundedAndClean` |
| `RejectionAuditUnavailableIT` (classe nova) | +2 | `whenTheRejectionRecorderIsHealthy_thenTheDenialIsAudited` (controle), `whenTheRejectionAuditIsUnavailable_thenTheDenialStaysTheGeneric404AndWritesNothing` |

Um teste existente foi **reaproveitado**, não acrescentado:
`whenOriginRaisesItsOwnLiteral_thenNormalizedToTheAntiOracleLiteral` virou
`whenTheSubjectIsNotAMemberOfTheCallerTenant_thenTheOriginIsNeverAskedByIdAlone` — a normalização
deixou de existir, então a afirmação honesta passou a ser "a origem nunca é consultada por id
sozinho", com `verify(companyUserService, never()).findById(any())`.

| Verificação | Resultado |
|---|---|
| Flyway | `Successfully applied 24 migrations to schema "public", now at version v20260926001` — **24/24** |
| `SchemaAlignmentTest` | **5/5** verde |
| Main DB untouched | `AclMigrationReversalIT` **16/16** verde |
| Skip / `@Disabled` / `assumeTrue` / `deleteAll()` | **0** (varredura em todos os `.java` alterados) |
| H2 / `@WebMvcTest` / RestAssured | 0 |
| Processo `atlas-ecm` ao final | **nenhum** (ITs em container efêmero; `mvn` encerrado). `:8080` segue ocupada por um processo cujo `cwd` é `~/wsProjeto/hive/backend` — **não morto**, por instrução; identificado pelo projeto dono da porta, não por PID |

---

## 0.1 RED/GREEN por item

| Item | RED (antes da correção) | GREEN (depois) |
|---|---|---|
| **Y-1** | `PermissionApplicationServiceImplTest` 41 testes, **3 falhas**: as duas de infraestrutura rediziam `not to be an instance of TenantResourceNotFoundException` (o `catch` da etapa 1 normalizava) | 41/41 verde; as duas passam a exigir `isSameAs(infraFailure)` + `verifyNoInteractions(rejectionRecorder, auditService)` |
| **Y-2** | a terceira falha: `Expecting actual throwable to be an instance of TenantResourceNotFoundException but was: AclAuditServiceImpl$AuditUnavailableException` | 41/41 verde; IT nova `RejectionAuditUnavailableIT` 2/2 (com o controle que prova que a injeção de falha é a única diferença entre as duas execuções) |
| **Y-3** | sem RED por desenho: **não há mudança de produção**; é teste de caracterização da linha da matriz | `SubjectTenantIT` 11/11 |
| **Y-4** | sem RED por desenho: **documento** (ADR-021) | — |
| **Y-5** | `InternalRouteNotFoundIT` 3 testes, **1 falha**: `[the logged path must be bounded…]` com as 400 caracteres do path no log | 3/3 verde |
| **MUT-1** | mutação 1 → `whenSameKeyWithDifferentFingerprints` **não** falha (inerte); `whenConcurrentPuts_thenFinalStateIsOneCompleteSubmittedSet` falha com `[503, 503, 503, 503, 503, 200]` | mutação 1B → `whenSameKeyWithDifferentFingerprints` falha com `expected: 409 but was: 200` |

### Y-1 — decisão: normalização-por-exceção eliminada, não podada

O review Ofereceu duas vias e a segunda foi escolhida (registro completo em `TASKS.md`): o sujeito é
consultado por **`id AND company_id`**, e **ausência é retorno normal** (`Optional.empty()`), não
exceção. Consequência: não existe mais nenhum `catch` no caminho do sujeito, logo **não existe
caminho pelo qual uma exceção vire 404** — a propriedade é estrutural, não garantida por uma lista
de tipos. `CompanyUserService(Impl)#findByIdAndCompanyId` e `GroupService(Impl)#findByIdAndCompany`
não consultam `CompanyContext` e **não** fazem `try/catch` (ao contrário de `findById`), de modo que
falha de banco emerge como `RuntimeException` → `503` fail-closed, sem negação e sem auditoria.

### Y-2 — a assimetria fail-open / fail-closed, e onde ela está

| Caminho | Política | Mecanismo | Prova |
|---|---|---|---|
| **negação** anti-oracle | **fail-open** | `catch (RuntimeException)` → `acl_audit_rejection_unavailable` → `404` genérico | `RejectionAuditUnavailableIT` (2) + `PermissionApplicationServiceImplTest#whenTheRejectionAuditIsUnavailable_…` |
| **mutação** de grants | **fail-closed 503** | inalterado | `PermissionApplicationServiceImplTest#whenAuditServiceIsUnavailable_then503WithoutMutation` + `whenGrantMutationFails_then503PropagatesAndNoLocalRowIsKept` + `DeniedResponseProjectionIT` (que renomeia `acl_audit_event` e prova o 503 real) |

O log da negação **não** carrega o tipo da exceção: a palavra `Exception` é proibida no contrato
anti-PII de log negado (`DeniedProjectionAssert`), e o teste `assertDeniedLogIsClean` pegou isso na
primeira execução. O que fica é `auditErrorCode=ACL_AUDIT_REJECTION_UNAVAILABLE` + a correlação
A09 (`companyId`, `resourceType`, `resourceId`); o detalhe da falha continua sendo logado por
`AclAuditServiceImpl` em `acl_audit_secondary`.

A injeção de falha do IT **não usa DDL**: um `@Primary AclRejectionAuditRecorder` delega ao bean real
até um flag ser ligado, porque uma tabela renomeada não distingue "a auditoria da **negação** falhou"
de "a auditoria da **mutação** falhou" — e o teste precisa isolates exatamente a primeira. A delegação
passa por `AopTestUtils.getTargetObject` porque o override herda o `@Transactional(REQUIRES_NEW)` do
método sobrescrito e pedir uma terceira conexão estouraria `maximum-pool-size=2` do perfil `it` (foi
exatamente o primeiro sintoma observado: `HikariPool-1 - Connection is not available`).

### Y-5 — path truncado

`GlobalExceptionHandler#loggablePath` remove a query string, remove caracteres de controle (sem
`CR`/`LF` não há linha de log forjada) e corta em 120 caracteres com marcador explícito `...` (nunca
corte silencioso: um path encurtado em silêncio descreveria errado o que foi sondado). O IT
`InternalRouteNotFoundIT` agora verifica **o log** — antes só verificava o body — com 400 caracteres
de path, query string com `%0d%0a` e `assertDeniedLogIsClean`.

### Y-1 — premissa do review que o código desmentiu

O review esperava um IT de status `300` via `TenantRequiredException` para o caminho "sem contexto de
tenant". O IT foi escrito assim mesmo, com o status **real**: `404`, do guard `@TenantScoped`
(ADR-015). `TenantRequiredException` é lançada só por `AuthServiceImpl` (login) e
`GroupServiceImpl#requireCompanyId` lança `DomainException` — nenhuma das duas reachability claims do
review se confirma. O teste novo afirma o `404` **e** zero linha de auditoria, que é a parte que a
normalização excessiva ameaçava. Detalhes em `TASKS.md`.

---

# B8.1-fix — Evidência de execução (etapa 2: testes / evidência / config de build)


**Batch**: B8.1-fix · **Etapa**: 2 (somente testes, evidência e config de build) · **Data**: 2026-09-26
**Owner**: security-engineer · **Predecessor**: etapa 1 (3 correções de produção: BUG-ACL-01/02/03)

Escopo declarado desta etapa: **nenhum `.java` de produção, nenhuma migration, nenhum frontend**.
Verificado mecanicamente em §4.

---

## 1. Resultado da suíte completa (H1.3)

```bash
cd backend && ./mvnw clean install -Dintegration.test.skip=false -Pintegration
```

`BUILD SUCCESS`, exit `0`.

| Camada | Fonte | Testes | Falhas | Erros | Skips |
|---|---|---|---|---|---|
| Unit (Surefire) | 90 `TEST-*.xml` em `**/target/surefire-reports` | **845** | 0 | 0 | 0 |
| Integração (Failsafe) | 58 `TEST-*.xml` em `**/target/failsafe-reports` | **534** | 0 | 0 | 0 |
| **Total** | — | **1379** | **0** | **0** | **0** |

> **Contagens desta tabela são as da etapa 2 (históricas).** A contagem vigente é a da **etapa 3**,
> na §0 deste arquivo: **1389 = 850 + 539**, 0/0/0.

Contagem **igual** à referência da etapa 1 (1379 = 845 + 534): nenhuma classe, nenhum método e
nenhum teste foi adicionado, removido ou renomeado nesta etapa. A etapa 2 **substituiu corpo e
comentário** de asserts existentes; a contagem não pode mudar porque nenhum `@Test` entrou nem
saiu.

| Verificação | Resultado |
|---|---|
| Flyway | `Successfully applied 24 migrations to schema "public", now at version v20260926001` — **24/24** |
| `SchemaAlignmentTest` | **5/5** verde |
| Main DB untouched | `AclMigrationReversalIT` **16/16** verde, incluindo `whenNoMainDbDdlDmlExecuted_thenMainDatabaseUntouched` e `whenNoMainDbDdlDmlExecuted_thenHistoryIsUnchanged` |
| Skip / `@Disabled` / `assumeTrue` / `@Ignore` | **0** (varredura em `backend/bootstrap/src/test/**/*.java`; a única ocorrência de `deleteAll()` é a menção em prosa no javadoc de `DatabaseCleaner`, que diz *"never `repository.deleteAll()`"*) |
| H2 / `@WebMvcTest` / RestAssured | 0 |
| Limpeza de banco | `DatabaseCleaner.reset()` (TRUNCATE … CASCADE); nenhum `deleteAll()` |
| Processo `atlas-ecm` ao final | **nenhum** (`ps -eo pid,args \| grep [j]ava \| grep -i atlas` → 0; ITs rodam em container efêmero via Testcontainers e o `mvn` encerrou). **A porta :8080 está ocupada por um processo `java` que pertence ao projeto `~/wsProjeto/hive` — deliberadamente NÃO morto**, apenas registrado, conforme instrução. (O PID mudou durante a sessão porque o servidor do `hive` reiniciou; por isso o processo é identificado pelo **projeto dono da porta**, não por PID — citar um PID fixo num arquivo de evidência é um dado que envelhece e vira mentira.) `:5173` livre. |

---

## 2. BF-01 — `ConcurrencyIT#whenSameKeyWithDifferentFingerprints` não-determinístico

### 2.1 Diagnóstico

Quatro payloads compartilhavam **a mesma** `idempotencyKey`; um deles era
`{MANAGE, EVERYONE}` com `confirmPublicExposure=true`. `acquireWriteLock` **não ordena as
threads** — quem serializa primeiro sob uma chave **livre** vence legitimamente. Se o payload
EVERYONEvenceu o lock, o resultado correto do sistema seria: `200` para ele,
`{MANAGE, EVERYONE}` commitado, `409` para os outros três. O assert `everyoneRows().isZero()`
falhava em ~1 execução em 4.

**A evidência anterior declarava uma garantia de segurança falsa**: "an EVERYONE payload can never
win the race of a shared idempotency key". Nada no design impede isso — é uma corrida por uma
chave livre, e o vencedor é quem chega primeiro. O `@DisplayName` ("…and never exposes
EVERYONE") e o `.as(...)` afirmavam a mesma falsehood.

### 2.2 Correção aplicada — determinístico, sem depender de scheduling

O caso passou a ser **sequencial**, o que prova a propriedade que de fato existe:

1. Request 1 (síncrono) com `sharedKey` + `{MANAGE, member READ}` → **200** (reserva a chave).
2. Request 2 (sequencial) com a **mesma** `sharedKey` + `{MANAGE, EVERYONE}` → **409**.
3. `committedShape() == shapeAdminAndMember` — a chave reservada **nunca é reescrita**.
4. `everyoneRows() == 0`, `manageRows() == 1`, `memberRows() == 1`, `auditOperationsForKey(sharedKey) == 1`.

Ou seja: **exposição pública não escapa por reuso de chave de outro chamador**.

Comentários e javadocs reescritos para não afirmar a garantia falsa. A classe
`whenConcurrentPuts_thenFinalStateIsOneCompleteSubmittedSet` (a corrida de 6 requests por 3
formas) **não foi tocada** — ela foi verificada como sound e continua sendo a prova de "nenhum
conjunto misturado". Nenhum assert foi afrouxado: os dois casos continuam exigindo
`noneMatch(status >= 500)`, `committedShape()` e a unicidade de uma operação por chave.

Se alguém reintroduzir uma variante com threads, a invariante honesta é
`everyoneRows() == (committedShape().equals(shapeAdminAndEveryone) ? 1 : 0)` — e isso está escrito
no javadoc do método.

### 2.3 Prova de não-flake — 10 execuções consecutivas

```bash
cd backend && for i in $(seq 1 10); do ./mvnw -o verify -pl bootstrap -Pintegration -Dit.test=ConcurrencyIT; done
```

| # | Testes | F | E | S | BUILD |
|---|---|---|---|---|---|
| 1 | 3 | 0 | 0 | 0 | SUCCESS |
| 2 | 3 | 0 | 0 | 0 | SUCCESS |
| 3 | 3 | 0 | 0 | 0 | SUCCESS |
| 4 | 3 | 0 | 0 | 0 | SUCCESS |
| 5 | 3 | 0 | 0 | 0 | SUCCESS |
| 6 | 3 | 0 | 0 | 0 | SUCCESS |
| 7 | 3 | 0 | 0 | 0 | SUCCESS |
| 8 | 3 | 0 | 0 | 0 | SUCCESS |
| 9 | 3 | 0 | 0 | 0 | SUCCESS |
| 10 | 3 | 0 | 0 | 0 | SUCCESS |

**30/30 execuções de teste verdes, 10/10 BUILD SUCCESS, zero flake.**

> **Limitação declarada honestamente:** 10 execuções provam ausência de flake **para este caso**,
> que agora é sequencial e portanto não tem scheduler no caminho crítico. Elas **não** provam
> ausência de flake na corrida de 6 threads do teste 1 — aquela continua sendo uma prova
> estatística, não determinística, e continua sendo a que era. A correção de BF-01 removeu a
> dependência de scheduling do caso de reuso de chave; ela não transformou a corrida de 6 threads
> em determinística (e não deveria: o ponto daquele teste é justamente exercitar a serialização).

---

## 3. Mutações — 10 entradas da etapa 1/2 (mutação → IT → falha esperada)

> A tabela abaixo é a **da etapa 1/2** e é preservada como registro. A mutação 1 teve a atribuição
> corrigida na §3.1, e as mutações 11–13 da etapa 3 estão na §3.2.

Cada prova nova do B8.1 foi mutada **localmente**, vista **falhar** e revertida. Nenhuma mutação
está no código sob revisão.

| # | Mutação (revertida) | IT que deve falhar | Mensagem de falha esperada |
|---|---|---|---|
| 1 | `NodeGrantRepository#deleteByResource` → `return 0` (replace-all deixa de limpar o conjunto anterior) | **ver §3.1 — a atribuicao desta linha estava errada** | — |
| 2 | Remover `pg_advisory_xact_lock` de `acquireWriteLock` | `ac/ConcurrencyIT` (3/3) | `503` nas três operações — fail-closed sem o lock |
| 3 | `GlobalExceptionHandler#handleBase` → `String.valueOf(ex)` no lugar de `ex.getMessage()` | `ac/DeniedResponseProjectionIT` (2 testes) | `[denied body must not match the forbidden pattern 'exception': {"message":"…AuditUnavailableException: ACL audit transaction failed","status":503}]` |
| 4 | Anti-oracle passa a anexar `subject.companyUserId()` à mensagem | `ac/DeniedResponseProjectionIT`, `ac/SubjectTenantIT` | `[denied body must not carry any UUID: {"message":"Resource not found 38a86301-…","status":404}]` — o conjunto antigo de literais **não** pegaria |
| 5 | `AclAuditServiceImpl#logSecondaryFailure` passa a anexar o `Throwable` | `ac/DeniedResponseProjectionIT.whenDeniedOperationsFail_thenLogsCarryNoPiiSecretSqlOrStackTrace` | `CapturedOutput` pega `\tat ` / `org.springframework` |
| 6 | `@TestPropertySource` → `atlas.acl.enforcement.enabled=true` | `ac/AclEnforcementDisabledFailClosedIT` (5/5) | canário `the enforcement flag under test must be bound and false` |
| 7 | Escrita no nó do **outro** tenant entre o snapshot e a comparação | `ac/TenantIsolationACLIT.whenNodeOfAnotherTenant_thenEveryPermissionRouteIs404AndChangesNothing` | `a cross-tenant 404 must not write, delete or alter any grant of the other tenant` |
| 8 | `GlobalExceptionHandler#handleLastManage` → nome da classe em vez da mensagem | `ac/LastManageGuardIT` (4/6, incluindo `whenLastManageRejected_thenBodyIsMachineCodedAndClean`) | `must not match the forbidden pattern 'exception'` / marcador do nome da classe |
| 9 | `PermissionWarning.everyonePublicExposure()` passa a anexar `subjectUserId` ao `code` | `ac/EveryOneOptInIT.whenConfirmed_then200WithWarningAndEffectiveGrant` | `must not carry the DTO marker 'subjectUserId'` |
| 10 | **Etapa 1** — restaurar a cláusula `catch (TenantResourceNotFoundException e) { throw e; }` em `PermissionApplicationServiceImpl#assertSubjectsSameTenant` (desfaz BUG-ACL-01) | `ac/SubjectTenantIT.whenForeignAndUnknownSubject_thenBodiesAreByteIdentical` | `expected: {"message":"Resource not found","status":404} but was: {"message":"CompanyUser not found","status":404}` |

Além das 10 mutações acima, a etapa 1 registrou **3 RED-before-GREEN** de correção (não mutações de
regressão, e por isso listados à parte para não inflar a contagem):

| Correção | IT | RED observado |
|---|---|---|
| BUG-ACL-03 (auditoria da negação) | `SubjectTenantIT.whenSubjectDeniedByAntiOracle_thenRejectionIsAuditedAndGrantsNothing` | `Expected size: 2 but was: 0` |
| BUG-ACL-03 (a auditoria não reserva a chave) | `SubjectTenantIT.whenForeignSubjectDenied_thenKeyIsNotReservedByTheAudit` | `Expected size: 2 but was: 0` |
| BUG-ACL-02 (rota inexistente) | `se/InternalRouteNotFoundIT` (2 testes) | `Status expected:<404> but was:<500>` |

### 3.1 Mutação 1 — reexecutada na etapa 3, e a atribuição estava errada

A etapa 2 declarou a mutação 1 como **não reexecutada** contra a forma sequencial. A etapa 3 recebeu
autorização explícita para mutar `src/main` e a reexecutou (backup em `/tmp/opencode/`, restauração
por `cp` — `git checkout` não restaura neste worktree sujo — e **reinstall do módulo** depois de cada
mexida, porque o jar stale já enganou este batch uma vez).

**Resultado 1 — a mutação 1 é INERTE para `whenSameKeyWithDifferentFingerprints`.**

```bash
# NodeGrantRepository#deleteByResource → return 0
./mvnw -o verify -pl bootstrap -Pintegration -Dit.test='ConcurrencyIT'
→ Tests run: 3, Failures: 0     (o método sequencial NÃO falha)
```

A razão é estrutural e não é um buraco da prova: o caso sequencial aplica o replace-set **uma única
vez, sobre um nó vazio** (passo 1 = `200`, passo 2 = `409` decidido pela chave reservada, antes de
qualquer mutação). Com o nó vazio, `deleteByResource` não tem o que apagar, então retornar `0` é
indistinguível do comportamento correto.

**Consequência: a linha 1 da tabela da §3 estava attributada ao teste errado.** A falha registrada
na etapa 1 (`committedShape() = e:-:1|u:…030:4` com `everyoneRows()==1`) é a **flakiness de BF-01**,
não o efeito da mutação — a forma `e:-:1` é exatamente o conjunto do payload EVERYONE, e a forma sequencial
não tem scheduler no caminho crítico. A mutação 1 é detectada, sim, mas por **outro** teste:

```bash
./mvnw -o verify -pl bootstrap -Pintegration -Dit.test='ConcurrencyIT'   # com a mutação
→ ac/ConcurrencyIT.whenConcurrentPuts_thenFinalStateIsOneCompleteSubmittedSet:103
   Expecting all elements of: [503, 503, 503, 503, 503, 200] to match given predicate
   but these elements did not: [503, 503, 503, 503, 503]
```

Causa: a corrida de 6 requests escreve o replace-set sobre um nó **já populado**; sem o
`DELETE`, o `INSERT` seguinte viola a unicidade de `node_grant` → rollback → `AuditUnavailableException`
→ 503. Ou seja, a semântica "replace-all limpa o conjunto anterior" é coberta pela **corrida de 6
threads**, e o caso sequencial cobre "chave reservada nunca é reescrita". São propriedades
diferentes, com testes diferentes — a tabela da §3 confundiu as duas.

**Resultado 2 — mutação substituta, aplicável à forma sequencial (não-vacuidade provada).**

Como a mutação 1 não pega o caso sequencial, foi aplicada uma mutação que pega a propriedade que
ele realmente afirma:

| # | Mutação (revertida) | IT que deve falhar | Mensagem de falha observada |
|---|---|---|---|
| 1B | `isReplayed` passa a aceitar divergência de fingerprint (`if (Boolean.FALSE) throw new IdempotencyKeyReusedException()`) | `ac/ConcurrencyIT.whenSameKeyWithDifferentFingerprints_thenControlled409AndCompleteSet` | `[a fingerprint divergence under a reserved key is a controlled 409, never a 5xx] expected: 409 but was: 200` (linha 167) |

Restauração verificada por `grep -c MUTATION` = 0 nos dois arquivos, `install` do módulo e
`ConcurrencyIT` 3/3 verde depois de cada restauração. Nenhuma mutação está no código sob revisão.

### 3.2 Mutações novas da etapa 3 (itens Y-1 e Y-2)

| # | Mutação (revertida) | IT / teste que deve falhar | Mensagem de falha observada |
|---|---|---|---|
| 11 | `firstAbsentSubject` volta a normalizar **toda** `BaseException` em `TenantResourceNotFoundException` (o mecanismo da etapa 1) | `PermissionApplicationServiceImplTest.whenTheSubjectLookupFailsWithAnInfrastructureError_thenTheStatusIsPreservedAndNothingIsAudited` e `…Group…` | `Expecting actual throwable to be an instance of: TenantResourceNotFoundException` / `not to be an instance of TenantResourceNotFoundException` — **RED registrado antes da correção** |
| 12 | `assertSubjectsSameTenantAudited` deixa a falha da auditoria escapar (sem o `catch (RuntimeException)`) | `PermissionApplicationServiceImplTest.whenTheRejectionAuditIsUnavailable_thenTheDenialRemainsTheAntiOracle404` | `Expecting actual throwable to be an instance of: TenantResourceNotFoundException but was: AclAuditServiceImpl$AuditUnavailableException` — **RED registrado antes da correção** |
| 13 | `GlobalExceptionHandler#handleNoResourceFound` volta a logar `ex.getResourcePath()` cru | `se/InternalRouteNotFoundIT.whenUnmappedRoutePathIsAttackerControlled_thenTheLogIsBoundedAndClean` | `[the logged path must be bounded, or an unauthenticated probe can flood the security log]` com as 400 caracteres do path no log — **RED registrado antes da correção** |

11 e 12 foram observadas vermelhas na **rodada real** (não reconstruídas): os testes foram escritos
primeiro contra o código da etapa 1 e a suíte rodou com 3 falhas antes de qualquer alteração de
produção (§ "RED/GREEN" do retorno). 13 precisou de duas rodadas porque a constante
`MAX_LOGGED_PATH_LENGTH` foi adicionada antes da truncagem, para que o IT pudesse compilar contra o
código ainda sem correção — a primeira rodada foi vermelha pelo path de 400 caracteres, a segunda
verde.


---

## 4. Escopo de arquivos — o que a §4 realmente prova

> **Correção de subdeclaração (registrada em 2026-09-26, pós-batch B8.1-fix):** a §4.1 demonstra que a
> **etapa 2** não tocou produção (9 arquivos, todos de teste/build). O **delta de produção da etapa 3**
> (7 arquivos `src/main`) **não era enumerado** aqui, sendo a prova mais forte disponível. Ele passou
> a constar na **§4.1.1**, verificado por mtime (19:58–20:15) — a subdeclaração foi **corrigida**, não
> removida: a §4.1 original permanece como está.

### 4.1 Diff da etapa 2, com a ressalva honesta

A árvore **já estava suja** antes desta etapa (batches B6, B7, B8.0 e a própria etapa 1 do B8.1
têm commits de produção não consolidados). Portanto o `git diff` abaixo é **relativo ao HEAD** e
**não** isola esta etapa:

```bash
$ git diff --stat -- 'backend/**/src/main/**' 'backend/**/dbupdate/**' 'frontend/src/**'
 69 files changed, 3769 insertions(+), 384 deletions(-)
```

Esse número de 69 arquivos é o **acumulado de todos os batches anteriores**, não desta etapa.

**Isolamento real desta etapa** (por data de modificação — o que o `git diff` não consegue fazer
numa árvore suja):

```bash
$ find . -newermt '-40 minutes' -type f \( -name '*.java' -o -name '*.xml' -o -name '*.sql' -o -name '*.ts' -o -name '*.vue' \) \
    -not -path './*/target/*' -not -path './.git/*' -not -name '.flattened-pom.xml' | sort
./backend/bootstrap/pom.xml
./backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/AbstractIT.java
./backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/AclEnforcementDisabledFailClosedIT.java
./backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/ConcurrencyIT.java
./backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/DeniedResponseProjectionIT.java
./backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/LastManageGuardIT.java
./backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/SubjectTenantIT.java
./backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/DeniedProjectionAssert.java
./backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/InternalRouteNotFoundIT.java

$ find frontend/src -newermt '-40 minutes' -type f          # → vazio
$ find backend -path '*dbupdate*' -name '*.sql' -newermt '-40 minutes'   # → vazio
```

**9 arquivos, todos de teste ou de build. Zero produção, zero migration, zero frontend.**

### 4.1.1 Delta de produção da etapa 3 — a prova mais forte que a §4.1 não tinha

A §4.1 prova a **ausência** de produção tocada na *etapa 2* (que era corretamente só de teste e
build). A **etapa 3 é de produção** — BUG-ACL-01/02/03 e Y-1..Y-5 — e o seu delta **precisava** ser
enumerado, não só declarado. Ele é verificável por data de modificação (janela 19:58–20:15), já que
`access-control/` e `organization/impl/` são untracked (§4.2) e o `git diff` não os mostra.

**7 arquivos `src/main` alterados na etapa 3** (verificados por `stat -c '%y'`):

| # | Arquivo | mtime | Correção |
|---|---|---|---|
| 1 | `identity/api/.../service/CompanyUserService.java` | 19:58:50 | contrato de consulta por `id AND company_id` |
| 2 | `identity/impl/.../repository/CompanyUserRepository.java` | 19:58:43 | `findByIdAndCompanyId` parametrizado |
| 3 | `identity/impl/.../service/CompanyUserServiceImpl.java` | 19:59:04 | implementação do contrato |
| 4 | `organization/api/.../service/GroupService.java` | 19:59:12 | idem, para sujeito do tipo grupo |
| 5 | `organization/impl/.../service/GroupServiceImpl.java` | 19:59:22 | idem |
| 6 | `security/impl/.../web/advice/GlobalExceptionHandler.java` | 20:03:10 | Y-3: path de rota não mapeado logado de forma limitada (`MAX_LOGGED_PATH_LENGTH`), sem eco cru |
| 7 | `access-control/impl/.../service/PermissionApplicationServiceImpl.java` | 20:15:29 | anti-oracle de sujeito, política fail-open do `REJECTED` e o de reuso de chave |

Ressalva: os caminhos 6 e 7 estão listados pelo pacote real
(`security/impl/.../web/advice/GlobalExceptionHandler.java`); `identity/api`, `identity/impl` e
`organization/api` estão **tracked** e também aparecem no `git status` acumulado, o que é por isso que
a enumeração por mtime — e não o `git diff` — é a evidência que isola a etapa.

**`NodeGrantRepository` foi tocado e revertido** pela mutação 1B (`isReplayed` aceitando divergência
de fingerprint, §3.2). **Resíduo zero**, verificado por `grep -c MUTATION|BREAK` = **0** no arquivo e
por restauração via `cp` do backup em `/tmp`; `ConcurrencyIT` 3/3 verde depois da restauração.

**`access-control/`, `organization/impl/` e `backend/bootstrap/src/test/.../it/` são untracked nesta
árvore suja** (`??` no `git status`) — logo `git diff` **não** mostra nenhuma dessas alterações, nem
da etapa 3 nem da etapa 1. É por isso que a enumeração por mtime da tabela acima é a evidência real
do delta de produção, e a limitação declarada na §4.2 continua válida: isto é **ausência de fix**, não
identidade byte-a-byte.

### 4.2 Limitação declarada

O diretório `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/` está
**untracked** (`??` no `git status`) — o agente do B8.1 criou as classes mas elas nunca foram
`git add`. Consequência: **`git diff` não mostra nenhuma dessas alterações**, nem as desta etapa
nem as da etapa 1. Por isso a prova de "produção intacta nesta etapa" é:

* **negativa por data de modificação** (§4.1) — a evidência mais forte disponível aqui;
* **ausência de fix** — nenhum arquivo de `src/main` recebeu correção funcional;
* **e NÃO é identidade byte-a-byte.** As correções de produção da etapa 1 (BUG-ACL-01/02/03) estão
  presentes no `src/main` e permanecem lá; esta etapa **não as reverteu nem as alterou**. Isso foi
  verificado por data de modificação e por `git status` (nenhum `src/main` listado), mas a
  linguagem correta é "nenhum arquivo de produção foi tocado **nesta etapa**", não "o `src/main`
  está idêntico ao que era antes do batch".

---

## 5. Itens fechados nesta etapa

| ID | Sev | Item | Fechado como |
|---|---|---|---|
| **BF-01** | 🔴 | `ConcurrencyIT#whenSameKeyWithDifferentFingerprints` não-determinístico (~25% de flake) e garantia de segurança **falsa** na evidência | Caso **sequencial e determinístico**; propriedade real provada (chave reservada nunca é reescrita); comentários/javadocs sem garantia falsa; **10/10 execuções verdes** |
| **Y-1** | 🟡 | `assertDeniedLogIsClean` recebia só o log; o id do sujeito rejeitado era proibido **só no body** | O id rejeitado é guardado numa variável e passado como `extraForbiddenLiterals` do log (mais `doesNotContain(rejectedSubject.toString())` no body). Cobertura agora simétrica body↔log |
| **Y-2** | 🟡 | Precondição de sequencialidade era um **acidente** dos defaults do plugin, não uma declaração | `backend/bootstrap/pom.xml`: `forkCount=1`, `reuseForks=true` e `junit.jupiter.execution.parallel.enabled=false` em **surefire e failsafe**, com comentário que explica que `DeniedResponseProjectionIT` faz `ALTER TABLE … RENAME` e quebra sob paralelismo, e que a injeção de falha deve migrar para container dedicado **antes** de ligar paralelismo |
| **Y-3** | 🟡 | Javadoc afirmava que o helper "stays free of fixture knowledge" enquanto o helper embutia `acl-fixture` e `@example.invalid` | Os dois literais **saíram** do helper e foram para o **dono da fixture** (`AbstractIT#FIXTURE_MAIL_LOCAL_PART` / `FIXTURE_MAIL_DOMAIN`), passados em cada call site (6 call sites). Helper agora é realmente agnóstico; a afirmação do javadoc virou verdade |
| **Y-4** | 🟡 | Tabela das mutações e diff de produção não persistidos | §3 e §4 deste arquivo, **com** a ressalva de árvore suja e a limitação "ausência de fix, não identidade byte-a-byte" |
| **G-6** | 🟢 | `"permissions"` em `FORBIDDEN_LITERALS` colidiria com uma futura mensagem genérica ("Insufficient permissions…") → falso positivo | Marcador virou a **forma de chave JSON** `"permissions":` (aspas + dois-pontos). Sem colisão com prosa genérica; continua valendo para body **e** log. G-6 é troca 1-a-1, então não move a contagem |
| **C-1m** | 🟡 | **Efeito colateral de Y-3 que precisei declarar**: a contagem de marcadores do contrato anti-PII **caiu** — `BODY_MARKER_COUNT` 29 → **27** e `LOG_MARKER_COUNT` 27 → **25** (2 literais de fixture saíram do helper). *Não é perda de detecção*: os mesmos literais continuam verificados, apenas passados pelos call sites — cada asserção individual mantém o **mesmo** poder de detecção. As constantes são calculadas das coleções, então não podem divergir do código. Todas as ocorrências de "29"/"27" na matriz SEC foram corrigidas e a tabela histórica da §2.2 da matriz recebeu marca de desatualizada |
| **G-7** | 🟢 | `distinctSubjects()` usava `COALESCE(subject_user_id::text,'e:'||level)` — o **level** fazia parte da identidade de EVERYONE (2 rows EVERYONE em levels distintos contariam como 2 subjects) | Identidade de EVERYONE corrigida para a constante `'e:-'`. Consequência: 2 rows EVERYONE agora colapsam em 1 sujeito e **quebram** a igualdade `distinctSubjects() == grantsOfFolder()` — o tripwire ficou mais forte, não mais fraco |
| **G-5** | 🟢 | `distinctSubjects() == grantsOfFolder()` rotulado como prova anti-mistura | Relabelado explicitamente como **TRIPWIRE**; a prova real de "nenhum mistura" é `isNotEqualTo(unionOf(shapes))` (a união tem 3 linhas e não é nenhuma das 3 formas submetidas) |

---

## 6. Regras de teste respeitadas (verificadas, não afirmadas)

* `AbstractIT` + Testcontainers PostgreSQL 16 real + MockMvc (`@SpringBootTest` RANDOM_PORT).
* Nenhum H2, `@WebMvcTest`, RestAssured, `deleteAll()`, `@Disabled`, `@Ignore`, `assumeTrue` ou skip.
* Nenhum assert afrouxado: nenhum `isIn` alargado, nenhum `doesNotContain` removido, nenhum `COUNT`
  tolerante. Onde a prova era fraca, ela foi **substituída** por uma mais honesta (BF-01) ou
  **reforçada** (Y-1, G-6, G-7).
* Nome `when{Action}_then{Expected}` preservado em todos os métodos tocados.
* Contrato anti-PII continua em **fonte única** (`DeniedProjectionAssert`); nenhum IT mantém
  cópia local do conjunto de marcadores.
* 1 `@DisplayName` foi reescrito (`whenSameKeyWithDifferentFingerprints…`): o antigo afirmava
  "never exposes EVERYONE", que era falso.

---

## 7. H5 — encerramento e memória

* **Processos**: nenhuma aplicação subida (ITs em container efêmero via Testcontainers; `mvn`
  encerrado). **Nenhum processo `atlas-ecm` vivo** ao final. `:8080` ocupada por um processo `java`
  pertencente a `~/wsProjeto/hive` — **não morta** (instrução explícita), apenas registrada; o PID
  desse processo mudou durante a sessão (o `hive` reiniciou), o que reforça identificar o processo
  pelo projeto dono da porta e não por PID. `:5173` livre.
* `brain_store` executado com as lições desta etapa.
* `fullstack-code-reviewer` **não** foi invocado — por contrato, é o orchestrator quem o invoca
  após este retorno.
