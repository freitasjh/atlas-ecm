# B8.1 — Evidência da matriz de segurança SEC-01..23 (`acl-secure-by-default`)

**Batch**: B8.1 · **Layer**: Test/Security · **P0** · **Owner**: security-engineer
**Data**: 2026-09-26 · **Gate**: G8A (SEC-01..23 verdes) · **Predecessor**: B7.3 APROVADO (P7 fechado)

---

## 1. Contagens reais da suíte

Comando canônico (H1.3), executado na raiz de `backend/`:

```bash
cd backend && ./mvnw clean install -Dintegration.test.skip=false -Pintegration
```

Resultado: **BUILD SUCCESS**, exit `0`.

| Camada | Fonte | Testes | Falhas | Erros | Skips |
|---|---|---|---|---|---|
| Unit (Surefire) | 90 `TEST-*.xml` em `**/target/surefire-reports` | **845** | 0 | 0 | 0 |
| Integração (Failsafe) | 58 `TEST-*.xml` em `**/target/failsafe-reports` | **534** | 0 | 0 | 0 |
| **Total** | — | **1379** | **0** | **0** | **0** |

### 1.0 B8.1-fix — contagem final e o que ela mede

| Etapa | Surefire | Failsafe | Total | F/E/S | Natureza |
|---|---|---|---|---|---|
| Etapa 1 (produção: BUG-ACL-01/02/03) | 845 | 534 | **1379** | 0/0/0 | 3 arquivos de `src/main` |
| Etapa 2 (testes/evidência/build) | 845 | 534 | **1379** | 0/0/0 | 8 arquivos de teste + 1 `pom.xml` |

A **contagem é idêntica** entre as duas etapas, e é o resultado esperado: a etapa 2 substituiu corpo
e comentário de asserts existentes e **não** adicionou nem removeu nenhum `@Test`. Nenhuma classe,
nenhum método e nenhum teste foi renomeado. `ConcurrencyIT` continua com 3 testes.

> **Rodada 1 da etapa 1 falhou com 200 errors por morte do container do Testcontainers** — falha de
> **infraestrutura**, não de código: o `Could not find a valid Docker environment` /
> `ContainerLaunchException` derrubou a JVM de testes e o Surefire reportou 200 erros em cascata sem
> que nenhum teste tivesse chegado a executar. Reexecutado com o Docker de pé, ficou verde
> (1379, 0/0/0). Registrado porque "200 errors" de uma rodada é exatamente o número que alguém
> poderia depois citar como "200 testes quebrados" — não foi: nenhum teste rodou.

> **B8.1-fix (etapa 1 — produção, 2026-09-26)**: a contagem acima é a **rodada 3**. A rodada 2
> (1373 = 844 + 529) acresceu **+1 unit** (`PermissionApplicationServiceImplTest.whenOriginRaisesItsOwnLiteral_thenNormalizedToTheAntiOracleLiteral`)
> e **+5 ITs** (3 em `SubjectTenantIT` + 2 na nova `InternalRouteNotFoundIT`).
> `AclHttpContractIT` e `SubjectTenantIT` tiveram asserções **substituídas** (literal do contrato e
> auditoria da negação), nunca relaxadas.

Baseline declarado na entrada do batch: 1333 (844 + 489). Delta = **+40 ITs**.

**Revisão pós-review (2026-09-26, 2ª rodada):** a rodada anterior desta evidência afirmava 1371
(844 + 527) com "+38 ITs". O recount real do baseline foi 1333 e o total real agora é **1373**
(844 + 529). As duas tabelas abaixo discriminam o que cada rodada adicionou:

| Rodada | Surefire | Failsafe | Total | Δ |
|---|---|---|---|---|
| Baseline (entrada do batch) | 844 | 489 | 1333 | — |
| B8.1 rodada 1 (7 classes novas) | 844 | 527 | 1371 | +38 |
| B8.1 rodada 2 (pós-review) | 844 | **529** | **1373** | **+2** |

Composição do Δ da rodada 2 (as 7 classes, contagem real do Failsafe):

| Classe | Rodada 1 | Rodada 2 | Motivo |
|---|---|---|---|
| `TenantIsolationACLIT` | 6 | **5** | `whenSameResourceIdInTwoCompanies_thenBothGrantSetsCoexist` removido — era tautológico (COUNT sobre linhas inseridas pelo próprio teste); a propriedade foi **realizada** em `NodeGrantSeedManifestIT` |
| `NodeGrantSeedManifestIT` | 6 | **7** | `whenSameResourceIdInTwoCompanies_thenEachCompanySeesOnlyItsOwnGrant` — prova via repositório da aplicação, não via constraint do Postgres |
| `DeniedResponseProjectionIT` | 6 | **8** | `whenTokenIsAbsent_then401ProjectsNothingSensitive` (o `whenTokenIsMissing` antigo mandava token **inválido**) + `whenDeniedOperationsFail_thenLogsCarryNoPiiSecretSqlOrStackTrace` (SEC-19 cobria só a resposta, não o log) |
| `ConcurrencyIT` | 3 | 3 | mesmos 3 testes; asserções substituídas por provas não tautológicas (§2, SEC-14) |
| `EveryOneOptInIT` | 6 | 6 | mesmo nº; G-1 e Y-6 corrigidos |
| `LastManageGuardIT` | 6 | 6 | mesmo nº; Y-5 e Y-6 corrigidos |
| `AclEnforcementDisabledFailClosedIT` | 5 | 5 | mesmo nº; Y-4 corrigido (canário da flag + seed extraído) |

Nenhuma classe existente foi duplicada; 17 das 23 classes listadas no TASKS §B8.1 já existiam e
foram **reutilizadas** como prova. Nenhum teste foi removido sem que a propriedade esteja provada
em outro lugar.

| Verificação adicional | Resultado |
|---|---|
| Flyway | `Successfully applied 24 migrations to schema "public", now at version v20260926001` — **24/24 clean**, `validate()` sem erro em `AclMigrationReversalIT.whenAclRevRunsAgainstAll23MigrationsInIsolatedDb_thenSchemaIsStable` |
| `SchemaAlignmentTest` | **5/5** verde |
| Main DB untouched | `AclMigrationReversalIT.whenNoMainDbDdlDmlExecuted_thenMainDatabaseUntouched` + `whenNoMainDbDdlDmlExecuted_thenHistoryIsUnchanged` verdes; ITs rodam em container PostgreSQL 16 efêmero (Testcontainers) |
| Skip / `@Disabled` / `assumeTrue` | **0** em todo o módulo `bootstrap` (verificado por varredura dos 57 relatórios Failsafe e do código) |
| H2 / `@WebMvcTest` / RestAssured | 0 ocorrências nas classes tocadas |
| Limpeza de banco | `DatabaseCleaner.reset()` (TRUNCATE … CASCADE) via `AbstractIT.resetDatabase()`; nenhum `deleteAll()` |
| Produção / migration / frontend | B8.1 (rodadas 1–2): **0 alterações**. B8.1-fix: **3 arquivos de produção** (`PermissionApplicationServiceImpl`, `AclRejectionAuditRecorder` — só javadoc —, `GlobalExceptionHandler`), **0 migration**, **0 frontend** |

### 1.1 Classes do batch (contagem real, rodada 2)

| Classe | Testes | Caminho |
|---|---|---|
| `TenantIsolationACLIT` | 5 | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/accesscontrol/TenantIsolationACLIT.java` |
| `SubjectTenantIT` | 6 (**9** em B8.1-fix) | `…/it/accesscontrol/SubjectTenantIT.java` |
| `EveryOneOptInIT` | 6 | `…/it/accesscontrol/EveryOneOptInIT.java` |
| `ConcurrencyIT` | 3 | `…/it/accesscontrol/ConcurrencyIT.java` |
| `LastManageGuardIT` | 6 | `…/it/accesscontrol/LastManageGuardIT.java` |
| `DeniedResponseProjectionIT` | 8 | `…/it/accesscontrol/DeniedResponseProjectionIT.java` |
| `AclEnforcementDisabledFailClosedIT` | 5 | `…/it/accesscontrol/AclEnforcementDisabledFailClosedIT.java` (extra, ver §4) |
| `NodeGrantSeedManifestIT` | 7 (6 + 1 recebido na rodada 2) | `…/it/accesscontrol/NodeGrantSeedManifestIT.java` |
| `InternalRouteNotFoundIT` (**B8.1-fix**, 2) | `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/security/InternalRouteNotFoundIT.java` |
| `DeniedProjectionAssert` (utilitário, 0 teste) | — | `…/it/DeniedProjectionAssert.java` — fonte única do contrato anti-PII (Y-5) |

Grep de execução (failsafe, suíte completa, 0/0/0):

```
Tests run: 5, Failures: 0, Errors: 0, Skipped: 0 -- …accesscontrol.TenantIsolationACLIT
Tests run: 9, Failures: 0, Errors: 0, Skipped: 0 -- …accesscontrol.SubjectTenantIT  (B8.1-fix)
Tests run: 2, Failures: 0, Errors: 0, Skipped: 0 -- …it.security.InternalRouteNotFoundIT  (B8.1-fix)
Tests run: 6, Failures: 0, Errors: 0, Skipped: 0 -- …accesscontrol.EveryOneOptInIT
Tests run: 3, Failures: 0, Errors: 0, Skipped: 0 -- …accesscontrol.ConcurrencyIT
Tests run: 6, Failures: 0, Errors: 0, Skipped: 0 -- …accesscontrol.LastManageGuardIT
Tests run: 8, Failures: 0, Errors: 0, Skipped: 0 -- …accesscontrol.DeniedResponseProjectionIT
Tests run: 5, Failures: 0, Errors: 0, Skipped: 0 -- …accesscontrol.AclEnforcementDisabledFailClosedIT
Tests run: 7, Failures: 0, Errors: 0, Skipped: 0 -- …accesscontrol.NodeGrantSeedManifestIT
```

---

## 2. Matriz SEC-01..23 — prova por linha

Legenda: **classe** = arquivo em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/`;
`ac/` = `accesscontrol/`, `se/` = `security/`. Todos os métodos abaixo executaram **verde** na
suíte completa (527 ITs, 0 falhas). "(novo B8.1)" marca as asserções criadas neste batch.

| SEC | Requisito (SPEC RF-SEC) | Prova — classe → método | Resultado |
|---|---|---|---|
| **SEC-01** | Sem READ, objeto é inexistente: 404 genérico; `403` só após READ confirmado | `ac/NoReadAccessIT` → `whenDocumentHasNoRead_thenDetailListVersionAndDownloadAre404`, `whenMembershipIsBlockedOrRemoved_thenRequireReturnsGeneric404`, `whenMembershipIsMissing_thenRequireReturnsGeneric404`, `whenReadConfirmedButManageMissing_thenRequireReturns403` · `ac/AntiOracleResponseIT.whenNoReadAndMissingResource_thenResponsesHaveSameAntiOracleShape` · `ac/DocumentAclRealReaderIT.whenNonCanonicalShapeWithoutRead_then404BeforeSemantic` · `ac/AclHttpContractIT.whenNoReadOnNode_then404AntiOracle`, `whenNoRead_then404AntiOracle` · unit `AclGateImplTest.whenRequireWithNoRead_thenReturnsGeneric404`, `whenRequireWithReadButMissingManage_thenReturns403` | PASS |
| **SEC-02** | Anti-oracle: inexistente = cross-tenant = sem contexto = sem READ (status **e body**) | `ac/AntiOracleResponseIT` → `whenNoReadAndMissingResource_thenResponsesHaveSameAntiOracleShape`, `whenCrossTenantAndMissingResource_thenResponsesHaveSameAntiOracleShape` · `ac/DocumentAclRealReaderIT.whenNoReadOrUnknownOrCrossTenant_thenIdenticalGeneric404` · `ac/AclHttpContractIT.whenCrossTenant_then404` · `ac/DeniedResponseProjectionIT.whenNoRead_then404ProjectsNothingSensitive` (`denied.isEqualTo(unknown)`) · **`ac/SubjectTenantIT.whenForeignAndUnknownSubject_thenBodiesAreByteIdentical`** (B8.1-fix: subject cross-tenant e subject inexistente produzem **bytes idênticos** — o oráculo é provado por identidade, não por literal copiado) | **PASS** (B8.1-fix) |
| **SEC-03** | L1 + L2 em toda rota de conteúdo; role não faz bypass | `ac/ContentGateSweepIT` → `whenAclInternalRoutes_thenAllTenantScopedAndGuarded`, `whenContentRoutes_thenAllGuarded`, `whenControllers_thenNoRepositoryNoGateNoImpl`, `whenContentServices_thenAllHoldTheGate`, `whenPermissionControllers_thenSameCollaborators`, `whenUnclassifiedHandler_thenSweepDetectsIt` · `se/L1EnforcementIT` → `whenRoleLacksCode_then403`, `whenRoleHasCode_then200`, `whenUnknownCode_then403`, `whenInternalEndpointWithoutHasPermission_thenFail`, `whenPlatformAdminWithoutGrant_then404`, `whenPlatformSupportContentAccess_then404`, `whenMemberFolderWriteStageA_then403` · `ac/AclHttpContractIT.whenL1Missing_then403` | PASS |
| **SEC-04** | Company filter em toda query/CRUD; zero cross-tenant | `ac/TenantIsolationACLIT` (novo) → `whenNodeOfAnotherTenant_thenEveryPermissionRouteIs404` (6 rotas), `whenActorOfAnotherTenant_thenEveryPermissionRouteIs404` (simétrico), `whenCrossCompanyGrantRowExists_thenItIsNeverProjected` (linha `node_grant` órfã de outra empresa nunca projetada), `whenContentOfAnotherTenant_then404`, `whenDocumentFilterRuns_thenOnlyOwnCompanyRowsAreCandidates` (`totalElements=1`), `whenNodeOfAnotherTenant_thenEveryPermissionRouteIs404AndChangesNothing` (as 6 rotas 404 **e** snapshot antes/depois de `node_grant` e `acl_audit_event` de `COMPANY_B` inalterado) · `ac/AclPageProjectionIT.whenAnotherTenantHasRows_thenTheyAreNeverCandidates` · `ac/NodeGrantSeedManifestIT.whenManifestQueried_thenCompanyFilterIsMandatory`, **`whenSameResourceIdInTwoCompanies_thenEachCompanySeesOnlyItsOwnGrant`** (mesmo `resource_id` em duas empresas, lido por `NodeGrantRepository.findByResource`/`findByIdAndCompany` — substitui o `COUNT(*)` tautológico removido desta linha) · `ac/AclMigrationReversalIT.whenManifestCompanyDiffersFromGrantCompany_thenTenantScopePreventsDelete` | PASS |
| **SEC-05** | Subject `USER`/`GROUP` de outro tenant é 404; `EVERYONE` não cruza tenant | `ac/SubjectTenantIT` (novo) → `whenUserSubjectOfAnotherTenant_then404AndZeroGrant` (**literal do contrato ADR-018; `node_grant` zero; negação auditada como `REJECTED`/`ACL_SUBJECT_CROSS_TENANT` — B8.1-fix**), `whenGroupSubjectOfAnotherTenant_then404AndZeroGrant` (idem), `whenUnknownSubjectId_thenSameGeneric404`, `whenForeignSubjectRejected_thenKeyRemainsUsable` (404 não queima a chave), `whenGroupSubjectOfOwnTenant_then200`, `whenEveryoneGrantedInOtherTenant_thenItGrantsNothingHere` · **B8.1-fix: `whenForeignAndUnknownSubject_thenBodiesAreByteIdentical` (anti-oracle por identidade de bytes), `whenSubjectDeniedByAntiOracle_thenRejectionIsAuditedAndGrantsNothing` (A09: 2 operações + 2 filhos `REJECTED`, zero grant, corpo limpo), `whenForeignSubjectDenied_thenKeyIsNotReservedByTheAudit` (a auditoria da negação não reserva a chave do chamador)** · `ac/NodePermissionIT.whenPutSubjectOtherTenant_then404` · `ac/AclHttpContractIT.whenSubjectOfAnotherTenant_then404` (**B8.1-fix: passou a exigir `before + 1` operação `REJECTED` em vez de "zero auditoria"**) | **PASS** (B8.1-fix) — anti-oracle e auditabilidade **ambos provados** |
| **SEC-06** | `EVERYONE` só com opt-in explícito + warning; flag inválida 422 sem persistência | `ac/EveryOneOptInIT` (novo) → `whenConfirmationIsMissing_then422AndZeroEveryoneGrant`, `whenConfirmationIsFalse_then422AndZeroEveryoneGrant`, `whenConfirmed_then200WithWarningAndEffectiveGrant` (warning + `aclGate.load` do membro = READ, ou seja a exposição é real; o bloco `warnings` é asserted por extenso — **G-1**: o `doesNotContain("subjectUserId\":\"")` anterior era quase vazio), `whenNoEveryoneRequested_thenNoWarning`, `whenIsolatedCapabilityWithoutConfirmation_thenShapeCodeWins` (`ACL_LEVEL_NOT_CUMULATIVE` domina a confirmação), **`whenNoSeederNorMigrationCreatedEveryoneGrant_thenNoEveryoneRowExists`** (renomeado na revisão: o nome antigo descrevia o ato de semear, não a propriedade; zero `subject_everyone` na tabela inteira, zero `ROOT_SEEDER`/`LEGACY_SEED`) · `ac/AclHttpContractIT.whenEveryoneWithoutConfirmation_then422`, `whenEveryoneConfirmed_then200WithWarning` · `ac/EveryoneAuditRollbackIT.whenConfirmationIsMissingNullOrFalse_then422RejectionAuditOnlyAndZeroGrant` | PASS |
| **SEC-07** | Root fechada em transação única/idempotente; sem root implícito | `ac/RootClosedIT` → `whenRootClosedWithManage_thenGetListTreeAndMemberReadWork`, `whenRootReadyButMemberHasNoRead_thenContentRemainsDenied`, `whenRootAbsent_thenReadRoutesFailClosedWithoutCreatingRoot`, `whenRootClosedWithoutManage_thenReadRoutesRequireHumanRepair`, `whenOnlyCrossCompanyManageExists_thenRootStateFailsClosed`, `whenRootStateIsChecked_thenNoImplicitRootHelperAndNoEveryoneSeedRemain` · `ac/DocumentRootMigrationIT` → `whenFlywayValidatesAndDocRootReplays_thenOrderAndIdempotencyAreStable`, `whenRootsHaveManage_thenOnlyRootsCloseAndGrantsRemain`, `whenAnyRootHasNoManage_thenWholeMigrationRollsBack`, `whenRootManageComesFromOtherCompany_thenMigrationBlocksBeforeClosing`, `whenRootHasAmbiguousManifest_thenMigrationBlocksWithoutDeletingEvidence` | PASS |
| **SEC-08** | `DRAFT` não herda: herdado sem READ direto = 404; direto = 200 | `ac/DraftNoInheritanceIT` → `whenDraftReadComesOnlyFromFolder_thenDetailAndVersionAre404`, `whenDraftReadComesOnlyFromFolder_thenFilterOmitsDraft`, `whenDraftHasDirectRead_thenDetailIs200` · `ac/AclPageProjectionIT.whenDraftOnlyInheritsFolderPermission_thenItIsExcluded`, `whenDraftHasOwnGrant_thenItIsVisible` · unit `AclGateImplTest.whenDRAFTPermissionIsInherited_thenContextMarksItInherited`, `whenDRAFTPermissionIsDirect_thenContextMarksItDirect` | PASS |
| **SEC-09** | Total exato: `total`/páginas correspondem ao conjunto visível | `ac/AclPageProjectionIT` (16 métodos) → `whenHiddenInLaterWindow_thenTotalIsExactVisibleCount`, `whenHiddenRowsExist_thenContentCarriesNoHiddenId`, `whenPagingAcrossWindows_thenNoDuplicateAndNoOmission`, `whenPageIsBeyondTheVisibleSet_thenContentIsEmpty`, `whenChildrenContainHiddenSiblings_thenTotalIsExact`, `whenChildrenOfClosedBranchAreRequested_thenNotFound`, `whenDocumentsAreHidden_thenTotalIsExactVisibleCount`, `whenDocumentPagesAcrossWindows_thenNoDuplicateAndNoOmission`, `whenDocumentsInFolderContainDraftAndHidden_thenTotalIsExact`, `whenFolderHasNoReadableDocument_thenTotalIsZero`, `whenTreeContainsClosedBranch_thenOnlyReadableNodesAreProjected`, `whenBusinessFilterIsApplied_thenOnlyMatchingCandidatesAreProjected` · `ac/AclSnapshotConsistencyIT.whenSameRevisionWalkedPageByPage_thenContentAndTotalAreExactAndDuplicateFree` · `ac/AclBatchLimitIT.when1000Candidates_thenExactTotal` | PASS |
| **SEC-10** | Batch ≤100; 1001 candidatos / 11ª janela recusados | `ac/AclBatchLimitIT` → `whenExactly100Nodes_thenAllResolve`, `when101Nodes_thenLimitIsViolated`, `when1000Candidates_thenExactTotal`, `when1001Candidates_thenBudgetExceeded` · `ac/AclPerformanceIT.when1001Candidates_thenEleventhWindowIsRefused`, `when1001FolderCandidates_thenEleventhWindowIsRefused` · unit `AclGateImplTest.whenBatchHas100Nodes_thenSingleGrantQuery` | PASS |
| **SEC-11** | Sem N+1: uma query ACL por janela, zero por item | `ac/AclNPlusOneIT` → `whenPageGrows_thenGrantQueryCountIsConstant`, `whenFiftyDocumentsShareOneFolder_thenSingleWindowResolvesAll`, `whenDocumentIsBehindClosedFolder_thenItIsOmitted`, `whenCandidatesGrowFivefold_thenStatementsStayBoundedByWindows`, `whenFolderListingIsWindowed_thenOneBatchPerWindow`, `whenHiddenCandidatesExist_thenTotalIsExactVisibleCount` | PASS |
| **SEC-12** | Herança inclusiva: o primeiro break participa, avós não | `ac/InheritanceBoundaryIT` → `whenBreakIsAtLeaf_thenChainStopsAtLeaf`, `whenOnlyGrandParentGrantExists_thenDocumentIsDenied`, `whenNodeItselfIsClosed_thenAncestorGrantIsIgnored`, `whenClosedDocumentHasOwnGrant_thenPermissionIsDirect`, `whenRootIsClosed_thenRootResolvesWithOwnGrantOnly`, `whenBatchResolvesThroughBreak_thenGrandParentIsNotVisible`, `whenDocumentIsBeyondBreak_thenDetailIs404`, `whenDocumentHasGrantOnBreakAncestor_thenDetailIs200` | PASS |
| **SEC-13** | Break de herança exige MANAGE no nó e no pai; sem grant próprio 422 | `ac/NodePermissionIT` → `whenBreakWithoutOwnGrant_then422`, `whenBreakWithoutManageOnParent_then403` · `ac/DocumentAclRealReaderIT.whenBreakWithoutManageOnParent_then403`, `whenBreakInheritanceWithoutOwnManage_thenActorIsLockedOutAfterTheChange` · unit `AclManageGuardTest.whenReadWithoutManage_then403`, `whenWriteOrDeleteWithoutManage_then403AfterReadIsConfirmed`, `whenReadComesFromAnotherTenant_thenGeneric404EvenWithOwnReadGrant` | PASS |
| **SEC-14** | PUT serializado: concorrência termina em conjunto completo; 409 controlado | `ac/ConcurrencyIT` → `whenConcurrentPuts_thenFinalStateIsOneCompleteSubmittedSet` (**3 formas distintas** submetidas: `{admin MANAGE}`, `{admin+member READ}`, `{admin+member2 READ,WRITE}`; 2 requests por forma; precondição `grantsOfFolder()==0`; 6×200; `committedShape()` ∈ formas **e** `isNotEqualTo(unionOf(formas))` — **esta é a prova real de "nenhum conjunto misturado"**; `distinctSubjects()==grantsOfFolder()` é apenas um **TRIPWIRE** (G-5); zero `EVERYONE`; 6 operações de auditoria), `whenSameKeyWithDifferentFingerprints_thenControlled409AndCompleteSet` (**B8.1-fix / BF-01: reescrito como caso SEQUENCIAL e determinístico** — request 1 reserva a chave com `{MANAGE, member READ}` → 200; request 2 reusa a **mesma** chave com `{MANAGE, EVERYONE}` → **409**; `committedShape()` **igual** à forma reservada; `everyoneRows()==0`; `manageRows()==1`; `memberRows()==1`; 1 operação de auditoria para a chave. Propriedade provada: "chave reservada nunca é reescrita ⇒ exposição pública não escapa por reuso de chave"), `whenSameKeyAndSamePayload_thenExactlyOneCommittedOperation` (4×200 replay, 1 operação, `committedShape()` igual à forma reproduzida) · `ac/NodePermissionIT.whenConcurrentPut_thenConsistentFinalState` · `ac/AclAuditIdempotencyIT.whenSameKeyDifferentFingerprint_then409WithoutNewAuditRowOrMutation` | PASS — **C-1 fechado** (§2.1), **BF-01 fechado sem garantia falsa** (§2.3) |
| **SEC-15** | Último `MANAGE`: remoção inválida é 409 e **não altera o banco** | `ac/LastManageGuardIT` (novo) → `whenReplaceRemovesLastManage_then409AndDatabaseUnchanged` (snapshot completo de `node_grant` antes/depois + contagem de `acl_audit_operation` inalterada), `whenDeleteLastManage_then409AndGrantRemains` (**Y-6**: confere também `acl_audit_operation` antes/depois, como o caso `PUT`), `whenAnotherManageHolderExists_thenRemovalSucceeds` (204, resta 1 MANAGE), `whenClosedDocumentLosesLastManage_then409AndDatabaseUnchanged`, `whenNodeInherits_thenRemovingDirectManageSucceeds` (nó que herda não é protegido pelo guard), `whenLastManageRejected_thenBodyIsMachineCodedAndClean` (**Y-5**: usa o helper compartilhado, ganhou os marcadores de UUID/camelCase/case-insensitive) · `ac/AclHttpContractIT.whenLastManageRemoved_then409` · `ac/NodePermissionIT.whenReplaceRemovingLastManageOnBreak_then409`, `whenDeleteLastManageOnBreak_then409` · unit `AclManageGuardTest` | PASS |
| **SEC-16** | Membership lifecycle: bloqueio/remoção negam no request seguinte; `GroupMemberRemoved` preserva grant direto | `ac/MembershipRevocationIT` → `whenMembershipBlocked_thenNextRequestDeniedAndGrantsStayDormant`, `whenMembershipRemoved_thenNextRequestDeniedAndGrantsStayDormant`, `whenMembershipOfOtherTenantRemoved_thenGrantsOfBothTenantsUntouched` · `ac/GroupMemberRemovedIT` → `whenMemberRemoved_thenDirectGrantPreservedAndGroupSubjectStopsCounting`, `whenMemberRemovedFromLastGroup_thenDirectGrantStillEffectiveAndGroupGrantDenied` · `ac/NoReadAccessIT.whenMembershipIsBlockedOrRemoved_thenRequireReturnsGeneric404` · `ac/NodePermissionIT.whenMemberRemoved_thenDirectPreserved` | PASS |
| **SEC-17** | Grants de membership removida/bloqueada ficam dormentes; sem purge; reativação reavalia sem concessão implícita | `ac/MembershipRevocationIT.whenMembershipBlocked_thenNextRequestDeniedAndGrantsStayDormant`, `whenMembershipRemoved_thenNextRequestDeniedAndGrantsStayDormant`, `whenMembershipReactivated_thenDormantGrantBecomesEffectiveWithoutNewGrant` (nenhuma escrita nova de grant no caminho da reativação) · `ac/GroupMemberRemovedIT.whenMemberRemovedFromLastGroup_thenDirectGrantStillEffectiveAndGroupGrantDenied` | PASS |
| **SEC-18** | `GroupDeleted` invalida o sujeito grupo, não apaga grants diretos, replay é no-op | `ac/RevocationRedeliveryIT` → `whenGroupDeleted_thenOnlyGroupSubjectIsRevoked`, `whenGroupDeleted_thenOtherTenantIsUntouched`, `whenGroupDeletedTwice_thenSecondDeliveryIsNoOp`, `whenGroupDeletedThroughProducer_thenProcessedOnceAndRevoked`, `whenConcurrentRedelivery_thenExactlyOneEffectiveRevoke`, `whenTwoGroupsDeleted_thenEachProcessedOnce` · `ac/GroupMemberRemovedIT.whenMemberRemoved_thenEventIsMarkedProcessedExactlyOnce`, `whenMemberRemoved_thenNoMembershipEventIsRecorded` · `ac/NodePermissionIT.whenGroupDeleted_thenGroupGrantsRevoked` | PASS |
| **SEC-19** | Anti-PII: resposta **e log** sem token, senha, PII, path ou stack trace | `ac/DeniedResponseProjectionIT` → `whenTokenIsInvalid_then401ProjectsNothingSensitive`, **`whenTokenIsAbsent_then401ProjectsNothingSensitive`** (novo: header `Authorization` vazio ocupa o nome e anula o bearer default do `AbstractIT`, então o filtro realmente não recebe credencial), `whenL1Denies_then403ProjectsNothingSensitive`, `whenNoRead_then404ProjectsNothingSensitive`, `whenKeyIsReused_then409ProjectsNothingSensitive` (body não devolve a chave), `whenSemanticRejected_then422ProjectsNothingSensitive`, `whenAuditInfrastructureFails_then503ProjectsNothingSensitive` — todas por `DeniedProjectionAssert.assertDeniedBodyIsClean` (**27 marcadores** na etapa 2, §2.2/§2.4) + whitelist de chaves `message`/`status`/`code`/`retryAfterSeconds` · **`whenDeniedOperationsFail_thenLogsCarryNoPiiSecretSqlOrStackTrace`** (novo: 404 + 409 + 503 num único teste, `ListAppender` do Logback nos loggers `PermissionApplicationServiceImpl` e `AclAuditServiceImpl`, canário "≥1 evento WARN/ERROR" (A09) + **25 marcadores** no log + `CapturedOutput` sem `	at `/`Caused by`/`org.springframework`) · `ac/LastManageGuardIT.whenLastManageRejected_thenBodyIsMachineCodedAndClean` (mesmo helper; **B8.1-fix/Y-1**: a asserção de *log* passou a proibir também o **id do sujeito rejeitado**, que antes era proibido só no body) · `ac/AclEnforcementDisabledFailClosedIT.whenEnforcementDisabled_then503BodyIsGeneric` (mesmo helper + literais de fixture) · `ac/AclHttpContractIT.whenSuccessResponse_thenNoCrossTenantIdentifierNorPathNorStackTrace` · `ac/AclSnapshotConsistencyIT.whenSnapshotRowsAreInspected_thenTheyCarryNoPiiOrSecret`, `whenClientPayloadsAreInspected_thenNoDtoCarriesRevisionOrSnapshotState` · `ac/MembershipRevocationIT.whenMembershipBlocked_thenProcessedKeyCarriesNoPii` · `ac/GroupMemberRemovedIT.whenMemberRemoved_thenProcessedKeyCarriesNoPii` · `ac/RevocationRedeliveryIT.whenGroupDeleted_thenProcessedKeyCarriesNoPii` · `se/InternalRouteNotFoundIT` (B8.1-fix, corpo do 404 de rota inexistente pelo helper compartilhado) | PASS — **C-2 fechado** (§2.2) |
| **SEC-20** | Default-deny: fresh boot, `enabled=false` e falha de repositório falham closed | `ac/AclEnforcementDisabledFailClosedIT` (novo; **Y-4**: `@Value("${atlas.acl.enforcement.enabled}")` + `assertThat(flag).isFalse()` no `@BeforeEach` como canário, e o seed cru extraído para `AbstractIT#seedAclFixtureRows()` sem auto-verificação) → `whenEnforcementDisabled_thenReadinessIsDown`, `whenEnforcementDisabled_thenContentRoutesAre503` (4 rotas, nunca 200), `whenEnforcementDisabled_thenPermissionWritesAre503AndZeroGrant`, `whenEnforcementDisabled_thenGateFailsClosed` (as 3 operações do gate → 503), `whenEnforcementDisabled_then503BodyIsGeneric` · `ac/AclDefaultDenyIT.whenAclEnforcementIsTrue_thenReadinessIsUpAndHealthDoesNotExposeSecrets` · `ac/AclRolloutReadinessIT.whenFlagTrue_thenReadinessUp`, `whenFlagTrue_thenHealthDetailsDoNotExposeSecrets` · unit `AclGateImplTest.whenRepositoryFails_thenReturns503FailClosed`, `whenMembershipProviderFails_thenReturns503FailClosed`, `whenAncestorSnapshotIsMissing_thenReturns503` · unit `AclReadinessHealthIndicatorTest` (false/missing/invalid/divergência) | PASS |
| **SEC-21** | Migration reversa: estados `CAPTURED/REVOKED/RESTORED/COMPENSATED/CONFLICT/AMBIGUOUS/RETENTION`; ambiguidade bloqueia | `ac/AclMigrationReversalIT` (16 métodos) → `whenFlywayRuns_thenAclRevFollowsProcAuditAndDocRoot`, `whenCapturedLegacyGrantExists_thenCaptureDeleteAndReplayAreIdempotent`, `whenProvenLegacyRootGrantHasNoManifest_thenMigrationCapturesBeforeDelete`, `whenManualRootNullAndProtectedStatesExist_thenPreserveEverything`, `whenAmbiguousManifestExists_thenMigrationRollsBackAllDeletes`, `whenManifestCompanyDiffersFromGrantCompany_thenTenantScopePreventsDelete`, `whenRevokedManifestAndGrantAbsent_thenCompensationIsNoop`, `whenConflictManifestExists_thenNotOverwrittenByMigration`, `whenRestoredManifestExists_thenReplayIsNoop`, `whenCompensatedManifestExists_thenReplayIsNoop`, `whenRetentionManifestExists_thenGrantNotPurged`, `whenCapturedManifestGrantManuallyDeleted_thenMigrationHandlesGracefully`, `whenMultipleCapturedGrantsInDifferentCompanies_thenOnlyMatchingCompanyRevoked`, `whenAclRevRunsAgainstAll23MigrationsInIsolatedDb_thenSchemaIsStable` (**24/24 migrations**), `whenSnapshotChecksumsComparedAfterMigration_thenIntegrityPreserved`, `whenNoMainDbDdlDmlExecuted_thenMainDatabaseUntouched` · `ac/NodeGrantSeedManifestIT` (7) · `ac/DocumentRootMigrationIT` (5) | PASS |
| **SEC-22** | Cobertura de rotas: toda rota interna é tenant-scoped ou allowlisted, com L1/L2 quando conteúdo | `ac/ContentGateSweepIT` (6 métodos, varredura por reflexão de todas as rotas `/internal`) · `TenantScopedRouteSweepIT.whenSweepingInternalRoutes_thenAllClassified`, `whenUnclassifiedHandler_thenSweepDetectsIt`, `whenClassifiedHandler_thenSweepAccepts` · `se/L1EnforcementIT.whenInternalEndpointWithoutHasPermission_thenFail`, `whenAllowlistedPublic_thenIgnored` · `ac/NodeGrantSeedManifestIT.whenManifestQueried_thenCompanyFilterIsMandatory` · **`se/InternalRouteNotFoundIT` (B8.1-fix, novo) → `whenInternalRouteDoesNotExist_then404WithCleanBody`, `whenInternalRouteHasWrongShape_then404WithCleanBody`** (rota inexistente é 404 com corpo limpo, não 500 — BUG-ACL-02) | PASS |
| **SEC-23** | Rollout: bundle, freeze, restore, auditoria, smoke e reabertura ordenados | `ac/AclRolloutReadinessIT` → `whenFlagTrue_thenReadinessUp`, `whenFlagTrue_thenReadinessEndpointUp`, `whenFlagTrue_thenHealthDetailsDoNotExposeSecrets`, `whenFlagTrue_thenReadinessDetailIsEnabled`, `whenD4NotGreen_thenFlagStillBoundAndRemovalBlocked` (a remoção da flag antes de D4 quebra o TC-01 — bloqueio automatizado) · `ac/AclEnforcementDisabledFailClosedIT.whenEnforcementDisabled_thenReadinessIsDown` (fail-closed com a flag desligada) · `ac/AclMigrationReversalIT.whenAclRevRunsAgainstAll23MigrationsInIsolatedDb_thenSchemaIsStable` (bundle ordenado `20260924001..004`) · `HarnessSmokeIT` (3) | PASS |

**Cobertura: 23/23 linhas com prova concreta, padrao de nome `when{Action}_then{Expected}`, 0 skip.**

---

## 2.1 C-1 — SEC-14: a prova era tautológica, agora prova de verdade

**Defeito encontrado na rodada 1.** `ConcurrencyIT` montava **6 payloads byte-idênticos** (só o
`idempotencyKey` mudava) e afirmava que o conjunto final estava "no conjunto submetido". Com 6
conjuntos iguais, *qualquer* resultado satisfaz a asserção — inclusive um interleave quebrado. Pior:
no caso de fingerprints diferentes a asserção era `grantsOfFolder()).isIn(1, 2)` + `manageRows()==1`,
que **passa** se o payload vencedor for `{MANAGE, EVERYONE}` (2 linhas) — e ninguém verificava
`everyoneRows()` naquele teste.

**Correção.**

| Item | Antes | Agora |
|---|---|---|
| Formas submetidas | 6× a mesma | 3 distintas × 2 requests: `{admin MANAGE}`, `{admin+member READ}`, `{admin+member2 READ,WRITE}` (3º membership semeado no `@BeforeEach`) |
| Precondição | nenhuma | `grantsOfFolder() == 0` antes da corrida — o estado final só pode vir dos提交的 payloads |
| Comparação do estado final | `COUNT(*)` | `committedShape()`: lista canônica `kind:subject:level` ordenada, comparada com `isIn(3 formas)` **e** `isNotEqualTo(unionOf(3 formas))` — a união tem 3 linhas e não é nenhuma das 3 formas, então "nenhum blend" tem conteúdo |
| Duplicata parcial | não verificada | `distinctSubjects() == grantsOfFolder()` |
| Caso chave reaproveitada | `isIn(1,2)` | `committedShape()` ∈ **apenas** as 2 formas sem EVERYONE + `everyoneRows() == 0` + `noneMatch(status >= 500)` |
| Replay | `COUNT==2` | `committedShape()` **igual** à forma reproduzida |

**Prova de que falha (mutação, revertida).** `NodeGrantRepository#deleteByResource` neutralizado
(`return 0`, isto é, o replace-all deixa de limpar o conjunto anterior):
`whenSameKeyWithDifferentFingerprints_thenControlled409AndCompleteSet` falha em

```
[the committed set must be one of the non-EVERYONE submitted shapes]
Expecting actual: "e:-:1|u:b0000000-0000-4000-8000-000000000030:4"
to be in: ["u:...030:4|u:...031:1", "u:...030:4"]
```

isto é, **o payload EVERYONE foi commitado** — exatamente o resultado que a asserção antiga
aceitava. A outra mutação (remover `pg_advisory_xact_lock` de `acquireWriteLock`) derruba os 3
testes com 503. Ambas as mutações foram revertidas; os 5 arquivos de produção involved estão
byte-idênticos ao estado de entrada do batch (`diff` limpo).

---

## 2.2 C-2 — SEC-19: anti-PII não detectava identificador e não cobria log

**Defeito encontrado na rodada 1.** O `assertClean` só tinha literais; um `UUID` de company/node/
subject, um marcador camelCase de DTO (`subjectUserId`, `fingerprint`, `payloadHash`) ou um
`Exception`/`SELECT`/`org.springframework` reescrito passavam. E **o log não era verificado**:
RF-SEC-19 cobre "resposta/log", e a rodada 1 só olhava o body.

**Correção.**

1. **`DeniedProjectionAssert`** (novo, `…/bootstrap/it/DeniedProjectionAssert.java`) é agora a
   **fonte única** do contrato (Y-5). Conjunto dirigido a dados, com contagem calculada a partir
   das coleções — a evidência não pode mais divergir do código:

   | Grupo | Nº | Itens |
   |---|---|---|
   | Literais comuns | 19 → **17** | `Bearer`, `eyJ`, `password`, `secret`, `credential`, `Traceback`, `Caused by`, `org.postgresql`, `jdbc`, `postgres`, `node_grant`, `subject_user_id`, `subject_everyone`, `granted_by`, `resource_path`, `subjectType`, `"permissions":` — **B8.1-fix etapa 2**: `acl-fixture` e `@example.invalid` saíram (Y-3, foram para o dono da fixture e para os call sites) e `"permissions"` virou a forma de chave JSON (G-6). A última linha desta tabela é um registro histórico da rodada 1; a contagem vigente é **17** |
   | Literal só-corpo | 1 | `acl_audit` (o log nomeia os próprios eventos `acl_audit_secondary` / `acl_audit_rejection_race`, então lá é permitido) |
   | Marcadores camelCase de DTO | 5 | `subjectUserId`, `subjectGroupId`, `idempotencyKey`, `fingerprint`, `payloadHash` |
   | Case-insensitive | 3 | `exception`, `\bselect\b`, `org\.springframework` |
   | UUID | 1 | `[0-9a-fA-F]{8}-…-[0-9a-fA-F]{12}` |
   | **`BODY_MARKER_COUNT`** | 29 → **27** | + whitelist de chaves `message`/`status`/`code`/`retryAfterSeconds` |
   | **`LOG_MARKER_COUNT`** | 27 → **25** | mesmo conjunto sem o marcador de UUID (A09 exige identificador de correlação de tenant no log de segurança; UUID cru não é PII nem sai do processo) e sem o literal só-corpo |

   *Contagem real conferida no código* (a rodada 1 afirmava "22 marcadores"; o literal eram 20
   + 2 por call-site, e o conjunto era fraco). O escopo do contrato fechado é o conjunto **negado**
   (401/403/404/409/422/503): um 400 de bean validation legtimamente nomeia o campo, então nenhum
   IT aplica os marcadores a um body 400.

2. **`whenDeniedOperationsFail_thenLogsCarryNoPiiSecretSqlOrStackTrace`** (novo) — 404 (subject
   desconhecido) + 409 (chave reaproveitada com fingerprint diferente) + 503 (falha real de
   auditoria) num único teste. Duas capturas combinadas:
   - `ListAppender` do Logback ligado a `PermissionApplicationServiceImpl` e `AclAuditServiceImpl`,
     para a asserção ser escopada ao código sob teste e não poder ser quebrada por ruído de
     framework;
   - `@ExtendWith(OutputCaptureExtension.class)` sobre a saída do processo inteiro, provando que
     nenhum stack frame escapa enquanto uma operação é negada.

   **Canário, não formalidade:** `assertThat(warnOrErrorEvents).isNotEmpty()` — se o caminho
   negado deixar de logar, o teste **falha** (é a regressão A09 que ele existe para pegar), em vez
   de passar capturing nada.

   O body do 404 também é asserted (`assertClean` + `doesNotContainPattern(UUID)`), fechando o
   vetor "404 ecoa o id do sujeito rejeitado".

**Prova de que falha (mutações, revertidas).**

| Mutação | Resultado |
|---|---|
| `GlobalExceptionHandler#handleBase` passa a usar `String.valueOf(ex)` no lugar de `ex.getMessage()` | 2 testes falham: `[denied body must not match the forbidden pattern 'exception': {"message":"...AuditUnavailableException: ACL audit transaction failed","status":503}]` e o 404 equivalente |
| `assertSubjectsSameTenant` passa a anexar `subject.companyUserId()` à mensagem anti-oracle | `DeniedResponseProjectionIT` falha: `[denied body must not carry any UUID: {"message":"Resource not found 38a86301-ce69-44f6-a69a-dec07cab6879","status":404}]` — o conjunto antigo de 23 literais **não** pegaria |
| `AclAuditServiceImpl#logSecondaryFailure` passa a anexar o `Throwable` | `DeniedResponseProjectionIT` falha no `CapturedOutput` (`\tat ` / `org.springframework` no stack completo) |

**Achado colateral honesto (BUG-ACL-05, registrado, não corrigido).** Na mutação 3 o log do processo
mostrou que o logger JDBC do Hibernate emite em WARN
`ERROR: relation "acl_audit_event" does not exist` no caminho 503. É log **interno** — nada chega ao
chamador —, portanto a asserção de `CapturedOutput` foi deliberadamente limitada a stack frames e
cadeias causais, e o vazamento de nome de relação foi **registrado** em vez deVirar um teste
vermelho que este batch não pode corrigir.

## 2.3 BF-01 — a prova de SEC-14 afirmava uma garantia que o sistema não faz

**Defeito encontrado na revisão da etapa 1.** `ConcurrencyIT#whenSameKeyWithDifferentFingerprints`
submetia **4 payloads com a mesma `idempotencyKey`**, um deles `{MANAGE, EVERYONE}` com
`confirmPublicExposure=true`, e afirmava `everyoneRows() == 0` com o `.as("an EVERYONE payload can
never win the race of a shared idempotency key")`. O `@DisplayName` repetia a mesma afirmação
("…and never exposes EVERYONE").

**Isso é falso.** `acquireWriteLock` não ordena as threads. Numa chave **livre**, quem serializa
primeiro vence legitimamente: se o payload EVERYONE tomasse o lock primeiro, o resultado correto do
sistema seria `200` para ele, `{MANAGE, EVERYONE}` commitado e `409` para os outros três — e o
assert falharia. A asserção falhava em **~1 execução em 4**, ou seja ~25% das execuções.

Pior que o flake: a evidência publicava uma **garantia de segurança falsa**. Um leitor concluiria que
a chave de idempotência impede exposição pública, quando na verdade ela apenas serializa quem chega
primeiro.

**Correção (determinístico, sem depender de scheduling).** O caso passou a ser **sequencial**:
request 1 reserva a chave com `{MANAGE, member READ}` → `200`; request 2 reusa a **mesma** chave com
`{MANAGE, EVERYONE}` → `409`; e então verifica-se que `committedShape()` continua **igual** à forma
reservada, `everyoneRows()==0`, `manageRows()==1`, `memberRows()==1` e há **1** operação de auditoria
para a chave. Isso prova a propriedade que de fato existe: **chave reservada nunca é reescrita, logo
exposição pública não escapa por reuso de chave de outro chamador.**

`@DisplayName`, `.as(...)`, javadoc do método e javadoc da classe foram reescritos para não afirmar
a garantia falsa. Se alguém reintroduzir uma variante com threads, a invariante honesta é
`everyoneRows() == (committedShape().equals(shapeAdminAndEveryone) ? 1 : 0)` — e isso está escrito
no código.

**O teste 1 não foi tocado.** `whenConcurrentPuts_thenFinalStateIsOneCompleteSubmittedSet` foi
verificado como sound e continua sendo a prova de "nenhum conjunto misturado". Nenhum assert foi
afrouxado em nenhum dos dois casos: `noneMatch(status >= 500)`, `committedShape()` e a unicidade de
uma operação por chave continuam exigidos.

**Não-flake: 10 execuções consecutivas, 10/10 BUILD SUCCESS, 30/30 testes verdes.**

**Limitação declarada.** 10 execuções provam ausência de flake **para o caso sequencial** (que não
tem scheduler no caminho crítico). Elas **não** provam ausência de flake na corrida de 6 threads do
teste 1 — aquela continua sendo uma prova estatística, e é suposto ser. A correção removeu a
dependência de scheduling do caso de reuso de chave; ela não transformou a corrida de 6 threads em
determinística.

**Não-vacuidade: pendência declarada.** A mutação 1 da §5.1 (`deleteByResource` → `return 0`) foi
vista falhar contra a versão **de corrida** daquele caso. Ela **não foi reexecutada** contra a nova
versão sequencial, porque esta etapa não tem autorização para mutar `.java` de produção, nem
temporariamente. A verificação de não-vacuidade da nova forma fica como **pendência** para o próximo
batch autorizado. A nova forma é estruturalmente diferente e mais explícita (o `409` é asserted
diretamente, sem `isIn` sobre status), mas "mais explícita" não é "mutada e vista falhar" — e a
diferença importa.

### 2.4 Demais fechamentos da etapa 2 (testes/evidência/build, sem produção)

| ID | Sev | Defeito | Fechamento |
|---|---|---|---|
| **Y-1** | 🟡 | `assertDeniedLogIsClean` não proibia o id do sujeito rejeitado — o body proibia, o log não. Um log que ecoasse o id do sujeito rejeitado ficaria **verde** | O id é guardado numa variável e passado como `extraForbiddenLiterals` do log (mais `doesNotContain(rejectedSubject.toString())` no body). Cobertura **simétrica** body↔log. `LOG_MARKER_COUNT` continua sem o marcador genérico de UUID (A09 exige identificador de correlação no log de segurança); o que se proíbe agora é o **id específico rejeitado**, que é o controle correto |
| **Y-2** | 🟡 | Sequencialidade da suíte era **acidente** dos defaults do plugin, não uma declaração | `backend/bootstrap/pom.xml` declara `forkCount=1`, `reuseForks=true` e `junit.jupiter.execution.parallel.enabled=false` em surefire **e** failsafe, com comentário explicando que `DeniedResponseProjectionIT` faz `ALTER TABLE acl_audit_event RENAME …` e quebra sob paralelismo, e que a injeção de falha deve ir para container dedicado **antes** de ligar paralelismo |
| **Y-3** | 🟡 | Javadoc afirmava que o helper "stays free of fixture knowledge" enquanto o helper embutia `acl-fixture` e `@example.invalid` | Os dois literais **saíram** do helper e foram declarados pelo **dono da fixture** (`AbstractIT#FIXTURE_MAIL_LOCAL_PART` / `#FIXTURE_MAIL_DOMAIN`), passados nos 6 call sites. O helper é agora realmente agnóstico e a afirmação do javadoc virou verdade |
| **Y-4** | 🟡 | Mutações e diff de produção não persistidos | `.spec/bugs/acl-subject-anti-oracle/EVIDENCE.md` §3 (10 mutações + 3 RED da etapa 1) e §4 (diff, com ressalva de árvore suja e a limitação "ausência de fix, não identidade byte-a-byte") |
| **G-5** | 🟢 | `distinctSubjects()==grantsOfFolder()` rotulado como prova anti-mistura | Relabelado como **TRIPWIRE**; a prova real é `isNotEqualTo(unionOf(shapes))` |
| **G-6** | 🟢 | `"permissions"` colidiria com uma futura mensagem genérica ("Insufficient permissions…") | Marcador virou a forma de chave JSON `"permissions":` — sem colisão com prosa, válido para body **e** log, contagem inalterada (19) |
| **G-7** | 🟢 | `distinctSubjects()` usava `'e:'||level`, tornando o **level** parte da identidade de EVERYONE (2 rows EVERYONE em levels distintos contariam como 2 subjects) | Identidade de EVERYONE corrigida para a constante `'e:-'`. Efeito colateral **positivo**: 2 rows EVERYONE passam a colapsar em 1 sujeito e a **quebrar** a igualdade — o tripwire ficou mais forte |

**Contagem de marcadores mudou — e a contagem anterior estava descrevendo o conjunto errado.**
Y-3 removeu 2 literais de fixture do helper (`acl-fixture`, `@example.invalid`) e G-6 trocou
`"permissions"` por `"permissions":` (mesma família, mesmo efeito). Efeito líquido **verificado por
contagem do código**, não por suposição:

| Grupo | Antes | Agora |
|---|---|---|
| Literais no helper | 19 | **17** (`-2` de fixture; G-6 foi troca 1-a-1) |
| Só-corpo | 1 | 1 |
| camelCase | 5 | 5 |
| case-insensitive | 3 | 3 |
| UUID | 1 | 1 |
| **`BODY_MARKER_COUNT`** | 29 | **27** |
| **`LOG_MARKER_COUNT`** | 27 | **25** |

O número **por call site** subiu em 2 (cada call site agora passa `FIXTURE_MAIL_LOCAL_PART` e
`FIXTURE_MAIL_DOMAIN`), então **cada asserção individual continua com o mesmo poder de detecção**:
os mesmos literais são verificados, apenas moram em outro lugar. O que muda é o número no helper e,
consequentemente, as duas constantes — que são calculadas das coleções, então não podem divergir do
código. **A tabela da §2.2 abaixo está desatualizada em 2 itens** e isso está anotado nela; a
correção da tabela para 17/27/25 é a mesma correção de Y-3, e por isso fica como efeito colateral
documentado e não como um achado independente.

## 3. Findings de segurança (5) — 3 corrigidos em B8.1-fix, 2 movidos para tech-debt

Nenhum bypass de autorização, nenhum vazamento de PII/segredo para o chamador, nenhum `skip`. Em
B8.1 (rodadas 1 e 2) os cinco desvios abaixo foram apenas registrados, com causa raiz em
arquivo:linha. Em **B8.1-fix (etapa 1 — produção, 2026-09-26)** três foram **corrigidos com TDD** e
os outros dois foram **movidos para** `.spec/tech-debts/acl-secure-by-default/TASKS.md`
(`TD-ACL-B81-01` P3, `TD-ACL-B81-02` P2) — nenhum deles exige/cabe em migration ou config neste batch.

| ID | Sev | Linha | Estado em B8.1-fix |
|---|---|---|---|
| BUG-ACL-01 | Baixa (info) / Média (contrato) | SEC-02, SEC-05 | ✅ **CORRIGIDO** — literal anti-oracle normalizado; a matriz **deixou de ter defeito pinado** |
| BUG-ACL-02 | Baixa | SEC-22 | ✅ **CORRIGIDO** — `NoResourceFoundException` → 404 genérico, com IT |
| BUG-ACL-03 | Média (A09) | SEC-05 | ✅ **CORRIGIDO** — negação anti-oracle gravada como `REJECTED` em `REQUIRES_NEW` |
| BUG-ACL-04 | Informativa | SEC-04 | ⏸ **ABERTO** → tech-debt `TD-ACL-B81-01` (P3, exige migration) |
| BUG-ACL-05 | Baixa | SEC-19 | ⏸ **ABERTO** → tech-debt `TD-ACL-B81-02` (P2, exige config de log) |

### 3.1 Correções de B8.1-fix (o que a matriz deixou de ter pinado)

| ID | Causa raiz | Correção | Prova (RED → GREEN) |
|---|---|---|---|
| **BUG-ACL-01** | `PermissionApplicationServiceImpl#assertSubjectsSameTenant`: `catch (TenantResourceNotFoundException e) { throw e; }` re-propagava o literal do identity (`"CompanyUser not found"`), enquanto `catch (BaseException e)` normalizava — dois caminhos, dois corpos | Clausula de re-propagação **removida**; um único `catch (BaseException e)` normaliza qualquer literal de origem para `Resource not found`. O envelope `assertSubjectsSameTenantAudited` (BF-02) grava a negação sem alterar status/corpo | `SubjectTenantIT.whenForeignAndUnknownSubject_thenBodiesAreByteIdentical` — RED: `expected: {"message":"Resource not found","status":404} but was: {"message":"CompanyUser not found","status":404}` · unit novo `whenOriginRaisesItsOwnLiteral_thenNormalizedToTheAntiOracleLiteral` · `SubjectTenantIT.whenUserSubjectOfAnotherTenant_then404AndZeroGrant` deixou de fixar o literal defeituoso |
| **BUG-ACL-03** | `assertSubjectsSameTenant` era chamado antes de `rejectSemanticViolations` e fora de qualquer recording; `TenantResourceNotFoundException` é `BaseException`, então o `catch (BaseException e) { throw e; }` do topo rolava a transação sem insert | `assertSubjectsSameTenantAudited` grava `REJECTED` / `ACL_SUBJECT_CROSS_TENANT` pelo `AclRejectionAuditRecorder` (`REQUIRES_NEW`), com filho `REJECTED`, **zero grant**, **sem reservar a chave do chamador** (`anti-oracle-rejection:<uuid>`) e relançando a exceção original | `SubjectTenantIT.whenSubjectDeniedByAntiOracle_thenRejectionIsAuditedAndGrantsNothing` — RED: `Expected size: 2 but was: 0` · `whenForeignSubjectDenied_thenKeyIsNotReservedByTheAudit` — RED: `Expected size: 2 but was: 0` · `AclHttpContractIT.whenSubjectOfAnotherTenant_then404` deixou de exigir "zero auditoria" (também pinava o defeito) |
| **BUG-ACL-02** | `GlobalExceptionHandler` sem handler para `NoResourceFoundException` (Spring 6) → `@ExceptionHandler(Exception.class)` → 500 | `handleNoResourceFound` → 404 com o literal anti-oracle `ACL_NOT_FOUND_MESSAGE` + `log.warn` estruturado (`unmapped_route method=... path=...`) | `InternalRouteNotFoundIT` (novo, 2 testes, via `DeniedProjectionAssert`) — RED: `Status expected:<404> but was:<500>` |

Guardas de anti-oracle verificadas em B8.1-fix: 404 continua 404 (precedência ADR-018 preservada);
o audit **não** muda corpo nem status (nenhum oráculo novo); o corpo continua dentro da projeção
anti-PII fechada (`assertDeniedBodyIsClean`, **27 marcadores** após a etapa 2 — eram 29; ver §2.4); nenhum PII/segredo em log
(manual, sem `@Slf4j`); nenhuma resposta difere por existência — a prova é **igualdade de bytes**
entre "existe em outro tenant" e "não existe".

| ID | Sev | Descrição | Causa raiz | Prova | Impacto |
|---|---|---|---|---|---|
| **BUG-ACL-01** | Baixa (info) / Média (contrato) | `404` de subject `USER` cross-tenant responde `{"message":"CompanyUser not found","status":404}` em vez do literal anti-oracle `Resource not found`; um id desconhecido responde `Resource not found` — oráculo de existência de `company_user` entre tenants | `CompanyUserServiceImpl#checkTenantAccess` (linhas 609-618) emite o literal; `PermissionApplicationServiceImpl#assertSubjectsSameTenant` — **linhas 378-398** (a evidência anterior citava 371; a declaração do método está na 378, o `catch` que repropaga na 393) — em `catch (TenantResourceNotFoundException e) { throw e; }`. O ramo `GROUP` não é afetado. **Nota de rodapé:** a mutação de teste mostrou que `member == null` é código morto na prática — `companyUserService.findById` **lança** em vez de devolver `null`, então o id desconhecido também cai no primeiro `catch`. Isso não muda o diagnóstico, mas a opção A de correção proposta no bug file é a via real | `SubjectTenantIT.whenUserSubjectOfAnotherTenant_then404AndZeroGrant` (status 404, zero grant, zero audit — o literal atual está **fixado** no teste com o marcador BUG-ACL-01 para que a correção o vire de propósito) | Sem escrita indevida; exige UUID válido de outro tenant para ser explorável. Viola RF-SEC-02/RF-SEC-05 |
| **BUG-ACL-02** | Baixa | Rota interna inexistente (ex.: `GET /internal/folders/{id}/tree`, que não existe — a árvore é `GET /internal/folders/tree`) responde **500** em vez de 404 | `GlobalExceptionHandler` não trata `NoResourceFoundException` (Spring 6); a exceção cai no `@ExceptionHandler(Exception.class)` → `handleUnexpected` → 500 | Observado duas vezes na rodagem inicial (`TenantIsolationACLIT` e `AclEnforcementDisabledFailClosedIT`, antes de as classes serem corrigidas para usar rotas reais). **Não há teste no repositório que fixe hoje esse 500** — ver "Por que não há teste" abaixo | Corpo genérico, sem stack trace. Polui log/métrica com 500 em varredura de rotas e quebra a distinção 404 (inexistente) vs 500 (erro) |

### Por que BUG-ACL-02 não virou teste verde (histórico — resolvido em B8.1-fix)

Um teste que **afirme** `500` para rota inexistente seria fabricar prova de um defeito como se fosse
contrato, e um teste que exija `404` reprovaria a suíte sem alteração de produção autorizada. O
achado ficou registrado no bug file com a causa raiz e o teste a criar no momento da correção — foi
exatamente o que B8.1-fix fez (`InternalRouteNotFoundIT`, 2 testes, RED 500 → GREEN 404).

### Exceptions / justificativas de segurança registradas neste batch

Nenhuma. Não houve exceção ao `security-standard.md`, nem desvio de OWASP ASVS L2, nem
`@Disabled`/`assumeTrue` para "passar". Os únicos desvios do padrão são os findings da §3,
documentados como bug (não como exceção aceita).

Duas decisões de escopo do contrato, taken deliberadamente e **não** são relaxamento:

1. **Marcador de UUID não se aplica ao log.** A resposta tem `assertThat(body).doesNotContainPattern(UUID)`
   (27 marcadores na etapa 2; eram 29 — os 2 literais de fixture migraram para os call sites, ver §2.4); o log tem 25 (eram 27) e não inclui o UUID cru, porque A09 exige um identificador de
   correlação de tenant/recurso no log de segurança e UUID cru não é PII nem sai do processo. A
   assimetria está escrita na própria constante `LOG_MARKER_COUNT`.
2. **Literal `acl_audit` não se aplica ao log.** O log nomeia os próprios eventos estruturados
   `acl_audit_secondary` / `acl_audit_rejection_race`; proibir a string lá seria falso positivo. Em
   resposta ela continua proibida. Também escrito na constante.

Nenhuma outra asserção foi relaxada: nenhum `isIn` foi alargado, nenhum `doesNotContain` removido,
nenhum `COUNT` Tolerante. Onde a prova anterior era fraca, ela foi **substituída** por uma mais
forte (SEC-14, SEC-19, SEC-04, SEC-06, SEC-15).

---

## 4. Classe extra fora da lista de 23

`AclEnforcementDisabledFailClosedIT` (5 testes) **não** estava na lista de 23 classes do TASKS
§B8.1. Ela existe porque RF-SEC-20 exige a prova de `atlas.acl.enforcement.enabled=false` falhando
closed, e:
- `AclDefaultDenyIT` fixa `enabled=true` no nível de classe (`@TestPropertySource`), logo não
  consegue provar o caminho `false` sem um contexto Spring distinto;
- `AclReadinessHealthIndicatorTest` cobre `false` apenas no nível unitário (MockEnvironment);
- sem a classe, a linha SEC-20 ficaria **sem prova de integração** do fail-closed por flag.

Nenhuma classe da lista de 23 foi duplicada; `AclDefaultDenyIT` e `AclRolloutReadinessIT` foram
**completadas** por citação (cobertura de `enabled=true` + readiness) sem alteração de código.

---

## 5. Regras de teste respeitadas

- `AbstractIT` + Testcontainers PostgreSQL 16 real + MockMvc (`@SpringBootTest` RANDOM_PORT).
- Nenhum H2, `@WebMvcTest`, RestAssured, `deleteAll()`, `@Disabled`, `assumeTrue` ou skip.
- Limpeza por `DatabaseCleaner.reset()` (TRUNCATE … CASCADE).
- JWT real (`TestAuthHelper` → `JwtAuthenticationFilter`), sem bypass de filtro; `AbstractIT` injeta
  um bearer `COMPANY_ADMIN` por default e cada teste que precisa de outro papel/tenant o substitui.
- Fixtures sintéticas e tenant-scoped; nenhum dado de produção.
- Nome `when{Action}_then{Expected}` em todas as asserções novas.
- Javadoc em cada classe nova referenciando o RF-SEC coberto.
- Contrato anti-PII em **fonte única** (`DeniedProjectionAssert`), consumida por
  `DeniedResponseProjectionIT`, `LastManageGuardIT` e `AclEnforcementDisabledFailClosedIT` — nenhum
  IT mantém cópia local do conjunto de marcadores.
- Risco de DDL documentado: `DeniedResponseProjectionIT` renomeia `acl_audit_event` dentro do teste.
  Só é seguro porque a suíte roda **sequencialmente** (nenhum `junit.jupiter.execution.parallel.*`
  em `backend/pom.xml` nem `bootstrap/pom.xml`). O comentário no código exige mover a injeção de
  falha para um container dedicado antes de ligar paralelismo.

### 5.1 Não-vacuidade: cada prova nova foi mutada e vista falhar

Nenhum teste novo foi aceito por "passar". Cada um teve o controle regredido por mutação local,
foi visto **falhar** com a mensagem de asserção, e a mutação foi revertida
(`diff` limpo nos 5 arquivos de produção envolvidos).

| Prova nova | Mutação aplicada (revertida) | Falha observada |
|---|---|---|
| SEC-14 (C-1a/b) | `deleteByResource` → `return 0` | `whenSameKeyWithDifferentFingerprints…` falha: committed set = `e:-:1\|u:…030:4` (EVERYONE commitado) — a asserção antiga aceitava |
| SEC-14 (C-1a) | `acquireWriteLock` → advisory lock desligado | 3/3 falham com 503 |
| SEC-19 (C-2a) | `handleBase` → `String.valueOf(ex)` | 2 testes: `must not match the forbidden pattern 'exception'` |
| SEC-19 (C-2a) | anti-oracle ecoa `subject.companyUserId()` | `must not carry any UUID: {"message":"Resource not found 38a86301-…","status":404}` |
| SEC-19 (C-2b) | `logSecondaryFailure` anexa o `Throwable` | `CapturedOutput` pega `	at `/`org.springframework` |
| SEC-20 (Y-4) | `@TestPropertySource` → `enabled=true` | 5/5 falham no canário `the enforcement flag under test must be bound and false` |
| SEC-04 (Y-6) | escrita no nó do outro tenant entre o snapshot e a comparação | `a cross-tenant 404 must not write, delete or alter any grant of the other tenant` |
| SEC-15 (Y-5/Y-6) | `handleLastManage` → nome da classe em vez da mensagem | 4/6 falham, incluindo `whenLastManageRejected_thenBodyIsMachineCodedAndClean` |
| SEC-06 (G-1) | `PermissionWarning.everyonePublicExposure()` anexa `subjectUserId` ao code | `whenConfirmed_then200WithWarningAndEffectiveGrant` falha |
| SEC-04 (Y-6, movido) | — | a prova substituta é a mesma do baseline já verde (`NodeGrantRepository` escopado por `companyId`); o teste movido acrescentaria zero valor |

---

## 6. H5 — encerramento e memória

- Processos: nenhuma aplicação foi subida (ITs rodam em container efêmero via Testcontainers;
  `mvn clean install` encerrou). `:8080` e `:5173` verificados **livres** (`lsof` sem saída).
- `brain_store` executado com as lições deste batch (ver relatório de handoff ao orchestrator).
- `fullstack-code-reviewer` **não** foi invocado — por contrato, é o orchestrator quem o invoca
  após este retorno.

---

## 7. Status final da matriz

| SEC | Status |
|---|---|
| SEC-01 | PASS |
| SEC-02 | **PASS** (B8.1-fix — BUG-ACL-01 corrigido, anti-oracle provado por identidade de bytes) |
| SEC-03 | PASS |
| SEC-04 | PASS (índice EVERYONE residual em tech-debt `TD-ACL-B81-01`) |
| SEC-05 | **PASS** (B8.1-fix — anti-oracle **e** auditoria da negação provados) |
| SEC-06 | PASS |
| SEC-07 | PASS |
| SEC-08 | PASS |
| SEC-09 | PASS |
| SEC-10 | PASS |
| SEC-11 | PASS |
| SEC-12 | PASS |
| SEC-13 | PASS |
| SEC-14 | PASS (C-1 fechado) |
| SEC-15 | PASS (Y-5, Y-6 fechados) |
| SEC-16 | PASS |
| SEC-17 | PASS |
| SEC-18 | PASS |
| SEC-19 | PASS (C-2 fechado; log interno residual em tech-debt `TD-ACL-B81-02`) |
| SEC-20 | PASS (Y-4 fechado) |
| SEC-21 | PASS |
| SEC-22 | PASS (B8.1-fix — BUG-ACL-02 corrigido com IT) |
| SEC-23 | PASS |

**23/23 linhas com prova concreta e não-vacua. 0 skip. 0 defeito de autorização. 0 defeito pinado.**

Impacto da etapa 3 sobre as linhas: **SEC-05** ganhou o IT de status "sem contexto de tenant" (o
status real é o `404` do guard `@TenantScoped`, não o `300` de `TenantRequiredException` que o review
supunha) e a prova de que a negação é fail-open quando a auditoria cai; **SEC-02** ganhou a
assertion de log do `unmapped_route`; **SEC-19** ganhou a proibição de tipo de exceção no log da
negação (o `assertDeniedLogIsClean` pegou `AuditUnavailableException` na primeira execução); **SEC-14**
teve a atribuição da mutação 1 corrigida e a forma sequencial provada não-vazia por mutação 1B.

**B8.1-fix (etapa 3 — follow-ups do review, 2026-09-26):** suíte **1389 = 850 surefire + 539
failsafe**, 0/0/0 (**+10, só teste novo**: +5 `PermissionApplicationServiceImplTest`, +2
`SubjectTenantIT`, +1 `InternalRouteNotFoundIT`, +2 `RejectionAuditUnavailableIT`). Os 5 itens de
atenção do review (**Y-1..Y-5**) foram fechados, sendo 3 obrigatórios: Y-1 eliminou a
normalização-por-exceção do anti-oracle (ausência = retorno normal, lookup `id AND company_id`),
Y-2 tornou a negação fail-open quanto à própria auditoria (a mutação segue fail-closed 503), Y-3
fixou a linha `EVERYONE_EXPOSE`/`REJECTED` com IT + requisito de filtrar por `outcome`, Y-4
registrou a **ADR-021** (retenção/pseudonimização do identificador cross-tenant), Y-5 truncou o path
do log `unmapped_route` (120 chars, sem query string, sem caractere de controle). A **mutação 1 foi
reexecutada** e a atribuição da §3 foi **corrigida**: ela é inerte para o caso sequencial e é
detectada por `whenConcurrentPuts_thenFinalStateIsOneCompleteSubmittedSet`; a não-vacuidade do caso
sequencial foi provada por uma mutação substituta (Y-1 do histórico de mutações, agora 1B).
Flyway 24/24; SchemaAlignment 5/5; main DB untouched; nenhuma migration; nenhum frontend.

**B8.1-fix (etapa 2 — testes/evidência/build, 2026-09-26):** suíte **inalterada em 1379 = 845 +
534**, 0/0/0 — a etapa 2 não adicionou nem removeu teste. `ConcurrencyIT` **10/10 execuções
verdes** após a remoção do não-determinismo de SEC-14 (BF-01), com a **garantia falsa removida da
evidência** (§2.3). 7 itens de teste/evidência/build fechados (Y-1..Y-4, G-5..G-7), **0 arquivos de
produção, 0 migrations, 0 frontend**. Pendência declarada na época
(etapa 2): não-vacuidade da nova forma sequencial de SEC-14 por mutação — **resolvida na etapa 3**
(mutação 1 reexecutada, atribuição corrigida, mutação 1B substituta; ver `EVIDENCE.md` §3.1/§3.2).

**B8.1-fix (etapa 1 — produção, 2026-09-26):** 3 dos 5 findings **corrigidos** (BUG-ACL-01, -02,
-03) e 2 movidos para tech-debt (`TD-ACL-B81-01` P3, `TD-ACL-B81-02` P2). Suíte: **1379 = 845
surefire + 534 failsafe**, 0/0/0; Flyway 24/24; SchemaAlignment 5/5; main DB untouched; nenhuma
migration nova; nenhum frontend tocado. BUG-ACL-05 (log do Hibernate no caminho 503) permanece
**deliberadamente** sem asserção que o reprove — ver tech-debt.
