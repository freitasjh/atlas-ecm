# Bug — anti-oracle偏差 no corpo 404 de subject cross-tenant (ACL) + 500 em rota interna inexistente

**Batch de origem**: B8.1 (matriz de segurança SEC-01..23, `acl-secure-by-default`)
**Descoberto por**: `SubjectTenantIT.whenUserSubjectOfAnotherTenant_then404AndZeroGrant`,
`TenantIsolationACLIT` (rodagem inicial), `AclEnforcementDisabledFailClosedIT` (rodagem inicial).
**BUG-ACL-03/04/05** adicionados na rodada 2 (pós-review), todos achados **durante a construção da
prova** — nenhum deles é um bypass de autorização.
**Status**: BUG-ACL-01, BUG-ACL-02 e BUG-ACL-03 **RESOLVIDOS** no batch **B8.1-fix** (etapa 1 —
producao, 2026-09-26), com TDD. BUG-ACL-04 e BUG-ACL-05 **movidos para tech-debt**
(`.spec/tech-debts/acl-secure-by-default/TASKS.md`, P3 e P2) — nao corrigidos neste batch.
B8.1 (rodadas 1 e 2) nao produziu nenhuma correcao de producao; a correcao veio toda em B8.1-fix.

---

## BUG-ACL-01 — `404` de subject `USER` cross-tenant carrega literal diferente do contrato anti-oracle

### RESOLVIDO em B8.1-fix (2026-09-26)

**Causa raiz**: `PermissionApplicationServiceImpl#assertSubjectsSameTenant` tinha
`catch (TenantResourceNotFoundException e) { throw e; }` **antes** de
`catch (BaseException e)`, e a primeira clausula re-propagava o literal de
`CompanyUserServiceImpl#checkTenantAccess` (`"CompanyUser not found"`); a segunda normalizava
para `"Resource not found"`. O mesmo par exceptions nao produzia, portanto, o mesmo corpo.

**Correcao**: a clausula que re-propagava foi **removida**; existe um unico
`catch (BaseException e)` que normaliza qualquer literal de origem para
`new TenantResourceNotFoundException("Resource not found")`. Alem disso, o metodo foi envolvido por
`assertSubjectsSameTenantAudited` (ver BUG-ACL-03).

**Testes (RED → GREEN)**:
- RED `SubjectTenantIT.whenForeignAndUnknownSubject_thenBodiesAreByteIdentical`:
  `expected: {"message":"Resource not found","status":404} but was: {"message":"CompanyUser not found","status":404}`.
- GREEN: igual, e a prova do oraculo e agora **identidade de bytes** entre o subject cross-tenant e
  o subject inexistente, nao um literal copiado duas vezes.
- Unit `PermissionApplicationServiceImplTest.whenOriginRaisesItsOwnLiteral_thenNormalizedToTheAntiOracleLiteral`
  (novo): com o origin lancando `TenantResourceNotFoundException("CompanyUser not found")`, a
  excecao propagada carrega `Resource not found` e 404.
- `SubjectTenantIT.whenUserSubjectOfAnotherTenant_then404AndZeroGrant` deixou de fixar o literal
  defeituoso e passa a afirmar o literal do contrato.

**Secao original (historico, mantida) abaixo.**

### Bug
`PUT /internal/folders/{id}/permissions` com um item de grant `subjectType=USER` cujo
`subjectUserId` pertence a **outro tenant** responde `404`, mas com o corpo
`{"message":"CompanyUser not found","status":404}`.

O contrato ADR-018 e RF-SEC-02/RF-SEC-05 exigem o literal generico `Resource not found`, igual ao
de "recurso inexistente", "sem contexto de tenant" e "sem READ". Um subject com id **desconhecido**
(sem empresa associated) responde corretamente `{"message":"Resource not found","status":404}`.
Logo um chamador consegue distinguir:

| subject enviado | status | body |
|---|---|---|
| `company_user` de outro tenant | 404 | `CompanyUser not found` |
| id inexistente | 404 | `Resource not found` |
| node sem READ | 404 | `Resource not found` |
| node inexistente | 404 | `Resource not found` |

### Causa raiz
1. `identity/impl/.../CompanyUserServiceImpl#loadWithTenantCheck` → `checkTenantAccess(companyId)`
   (linhas 609-618) lanca `new TenantResourceNotFoundException("CompanyUser not found")` para
   empresa diferente da atual.
2. `access-control/impl/.../PermissionApplicationServiceImpl#assertSubjectsSameTenant` (linhas 371-398)
   faz:
   ```java
   } catch (TenantResourceNotFoundException e) {
       throw e;                       // <-- repropaga o literal do identity
   } catch (BaseException e) {
       throw new TenantResourceNotFoundException("Resource not found");
   }
   ```
   A primeira clausula existe para nao mascarar o 404 anti-oracle, mas ela tambem preserva o literal
   vazado por `CompanyUserServiceImpl`.
3. O ramo `GROUP` nao sofre do mesmo defeito: `groupService.findById` lanca um `BaseException` que cai
   no segundo `catch` e vira `Resource not found` — confirmado por
   `SubjectTenantIT.whenGroupSubjectOfAnotherTenant_then404AndZeroGrant` (verde).

### Impacto / explorabilidade
- **Severidade: Baixa (informacao) / Media (desvio de contrato de seguranca)**.
- Nao ha bypass de autorizacao: nenhuma escrita ocorre (`node_grant` e `acl_audit_operation` ficam
  em zero, provado pelo proprio teste).
- O oraculo expoe apenas a **existencia de um `company_user` de outro tenant**, e exige que o
  atacante ja possua um UUID valido de outra empresa (o proprio segredo da antiforense do tenant).
- Sem exposicao de PII, path, SQL ou stack trace.
- Impacto principal e de **contrato**: RF-SEC-02 ("status/body equivalentes") e RF-SEC-05
  ("USER/GROUP cross-tenant e 404" com o corpo anti-oracle) ficam nao atendidos.

### Solucao proposta (NAO aplicada em B8.1)
Duas opcoes, ambas de uma linha, a escolher pelo orchestrator:

- **A (recomendada, mantem a intencao do `catch`)** — normalizar o literal no `catch`:
  ```java
  } catch (TenantResourceNotFoundException e) {
      throw new TenantResourceNotFoundException("Resource not found");
  } catch (BaseException e) { ... }
  ```
  (ou `catch (BaseException e)` unico, ja que os dois ramos produzem o mesmo resultado).
- **B (padrao do `GlobalExceptionHandler`)** — `handleBase` normaliza toda
  `TenantResourceNotFoundException` para o literal `ACL_NOT_FOUND_MESSAGE`, como ja faz para
  `GrantNotFoundException`. Isso fecha o vetor para **qualquer** origem futura do mesmo literal, e
  exige revisar se algum outro consumidor depende da mensagem atual.

Opcao B e mais defensiva; opcao A e a menor. Ambas exigem:
- teste de regressao em `SubjectTenantIT` trocando a assertiva fixada para `Resource not found`;
- varredura dos outros pontos que emitem `"CompanyUser not found"`
  (linhas 611/615/630/635/640/647 de `CompanyUserServiceImpl`).

### Testes necessarios
- `SubjectTenantIT.whenUserSubjectOfAnotherTenant_then404AndZeroGrant` — trocar o assertivo do body
  para `{"message":"Resource not found","status":404}` (o resto ja prova zero grant/zero audit).
- `SubjectTenantIT.whenUnknownSubjectId_thenSameGeneric404` — ja verde, passa a ser o par do oraculo.
- Novo: `GET` de subject invalido em rota de `company_user` para confirmar o alcance da opcao B.

### Risco
Baixo. Comportamento observavel (status) nao muda; apenas o literal do body.

---

## BUG-ACL-02 — rota interna inexistente responde `500` em vez de `404`

### RESOLVIDO em B8.1-fix (2026-09-26)

**Causa raiz**: `GlobalExceptionHandler` nao tinha handler para
`org.springframework.web.servlet.resource.NoResourceFoundException`; a excecao caia no
`@ExceptionHandler(Exception.class)` → `handleUnexpected` → 500.

**Correcao**: handler especifico `handleNoResourceFound` → 404 com o **mesmo literal anti-oracle**
`ACL_NOT_FOUND_MESSAGE` das demais 404, mais um `log.warn` estruturado
(`unmapped_route method=... path=...`), sem corpo de framework e sem PII.

**Testes (RED → GREEN)**: nova classe `bootstrap/src/test/java/.../it/security/InternalRouteNotFoundIT`
(2 testes, consumindo `DeniedProjectionAssert.assertDeniedBodyIsClean`).
- RED: `whenInternalRouteDoesNotExist_then404WithCleanBody` → `Status expected:<404> but was:<500>`
  (idem `whenInternalRouteHasWrongShape_then404WithCleanBody`).
- GREEN: 2/2 verdes, corpo `{"message":"Resource not found","status":404}`.

**Secao original (historico, mantida) abaixo.**

### Bug
`GET /internal/folders/{id}/tree` (rota que **nao existe**; a arvore e `GET /internal/folders/tree`)
responde **500** com `{"message":"Internal server error","status":500}`.

### Causa raiz
`security/impl/.../web/advice/GlobalExceptionHandler` nao tem handler para
`org.springframework.web.servlet.resource.NoResourceFoundException` (Spring 6). A excecao cai no
`@ExceptionHandler(Exception.class)` → `handleUnexpected` → `500`. Um mapeamento inexistente sob
`/internal` e, portanto, reportado como erro de servidor.

### Impacto / explorabilidade
- **Severidade: Baixa.** Nao ha bypass nem vazamento: o corpo e generico e sem stack trace.
- Consequencias reais: poluicao de log/metricas com `500` para varredura de rotas, e quebra da
  distinguishibilidade `404` (recurso inexistente) vs `500` (erro do servidor) que o restante da
  API e o ADR-018 dependem.

### Solucao proposta (NAO aplicada em B8.1)
Adicionar em `GlobalExceptionHandler`:
```java
@ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
public ResponseEntity<Map<String, Object>> handleNoResourceFound(...) {
    return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(body(ACL_NOT_FOUND_MESSAGE, HttpStatus.NOT_FOUND.value()));
}
```
usando o mesmo literal anti-oracle dos outros `404`.

### Testes necessarios
- Novo IT: `GET /internal/folders/{id}/tree` (ou `/internal/rota-inexistente`) → 404 com
  `Resource not found`; nenhum `500`.

### Risco
Baixo. Altera apenas o status de um caminho que hoje ja e `500` generico.

---

---

## BUG-ACL-03 — negacao anti-oracle 404 nao grava auditoria (OWASP A09)

**Descoberto em**: B8.1 rodada 2 (pós-review), ao construir a prova de SEC-19 sobre o log.

### Bug
Uma tentativa de escrita recusada por sujeito cross-tenant (o `404` anti-oracle de
RF-SEC-02/RF-SEC-05) **nao deixa nenhum registro de auditoria**. `acl_audit_operation` e
`acl_audit_event` ficam em zero para a empresa atacante.

Evidencia direta e ja existente no repositorio:
`SubjectTenantIT.whenUserSubjectOfAnotherTenant_then404AndZeroGrant` afirma, nas linhas 95-96:

```java
assertThat(grantsOf(FIXTURE_COMPANY, FIXTURE_FOLDER)).isZero();
assertThat(auditOperations(FIXTURE_COMPANY)).isZero();   // <-- o bug
```

O mesmo vale para `whenGroupSubjectOfAnotherTenant_then404AndZeroGrant` (linhas 108-109).

### Causa raiz
`access-control/impl/.../PermissionApplicationServiceImpl#replaceAll`
(linhas 122-176) so grava auditoria em tres caminhos:
1. `rejectSemanticViolations(...)` — recusa semantica (linha 141), que grava `REJECTED` em transacao
   independente **apenas se a chave ainda estiver livre**;
2. o caminho de sucesso `auditService.recordWithMutation(...)` (linha 152).

A validacao de sujeito cross-tenant, `assertSubjectsSameTenant(command.companyId(), requested)`
(linha **140**; metodo nas linhas **378-398**), e lancada **antes** de `rejectSemanticViolations`
e fora de qualquer recording de auditoria:

```
138  String idempotencyKey = resolveIdempotencyKey(command, fingerprint);
139  String payloadHash = ...;
140  grantRepository.acquireWriteLock(...)          <-- lock
141  NodeSubject subject = manageGuard.subjectOf(...)
...
139  List<NodeGrantEntity> current = grantRepository.findByResource(...)
140  assertSubjectsSameTenant(command.companyId(), requested);   <-- lanca TenantResourceNotFoundException
141  rejectSemanticViolations(...)                             <-- unreachable no caso cross-tenant
```

Como `TenantResourceNotFoundException` e um `BaseException`, o `catch (BaseException e) { throw e; }`
do topo (linha 170) repropaga e a transacao rola sem nenhum insert de auditoria.

### Impacto / explorabilidade
- **Severidade: Média (conformidade A09), sem bypass.** Nenhuma escrita ocorre — o deny e
  correto. O que falta e a **rastreabilidade**: um operador nao consegue responder "quem tentou
  conceder acesso a um sujeito de outra empresa, quantas vezes, a partir de qual IP".
- RF-SEC-02/RF-SEC-05 tratam do *status/body*; A09 trata do *log de seguranca*. Ambos estao
  hoje em desacordo, e o codigo de producao tambem.
- Explorabilidade por um atacante: **nenhuma** para fins de acesso. O valor é forense.

### Decisao do batch (nao relaxar o assert)
O `assertThat(auditOperations(FIXTURE_COMPANY)).isZero()` de `SubjectTenantIT` **foi mantido
intacto**. Este batch é SOMENTE de teste e a regra do batch proibe relaxar assert para passar.
O defeito fica **pinado** aqui, com a causa raiz, para que a correcao o vire de proposito.

### Solucao proposta (NAO aplicada em B8.1)
Gravar a recusa de sujeito no mesmo caminho de `rejectSemanticViolations` — ou seja, mover
`assertSubjectsSameTenant` para **depois** de um recording de auditoria de `REJECTED` com
`errorCode=ACL_SUBJECT_CROSS_TENANT`, ou involveda-la no mesmo `try/catch`:

```java
try {
    assertSubjectsSameTenant(command.companyId(), requested);
} catch (BaseException e) {
    // mesma transacao independente de rejectSemanticViolations:
    // INSERT acl_audit_operation (outcome=REJECTED, error_code=ACL_SUBJECT_CROSS_TENANT)
    // INSERT acl_audit_event     (event_action=UNKNOWN, subject_type=<o tipo tentado>, outcome=REJECTED)
    throw e;
}
```
Reutilizar `rejectionRecorder.record(operation, rejectedEvents(operation, requested))` garante o
`RETRY` de `AuditConflictException` e a semantica de "chave ocupada nunca e sobrescrita".

### Testes necessarios
- `SubjectTenantIT.whenUserSubjectOfAnotherTenant_then404AndZeroGrant` — trocar
  `auditOperations(...)).isZero()` por `isOne()` e afirmar
  `SELECT outcome, error_code FROM acl_audit_operation WHERE company_id = ?` = `REJECTED` /
  `ACL_SUBJECT_CROSS_TENANT` (o status 404 e o corpo **nao** mudam).
- `SubjectTenantIT.whenGroupSubjectOfAnotherTenant_then404AndZeroGrant` — idem.
- Novo: duas tentativas com chaves diferentes -> duas operacoes, provando que a recusa de auditing
  nao queima a chave (espelha `whenForeignSubjectRejected_thenKeyRemainsUsable`).

### Risco
Baixo a Médio. Grava uma linha nova de auditoria num caminho que hoje nao grava nada; nenhuma
mudanca de status/corpo, nenhuma mudanca de decisao de autorizacao. Cuidado com a matriz de
`chk_acl_audit_event_event_action` (o unico `action` aceito para um sujeito recusado e `UNKNOWN`) e
com `subject_type` (aceita `COMPANY_USER`/`ORGANIZATION_GROUP`/`EVERYONE`/`UNKNOWN`).

---

## BUG-ACL-04 — `uq_node_grant_everyone` nao inclui `company_id` — MOVIDO PARA TECH-DEBT (P3)

**Descoberto em**: B8.1 rodada 2, ao mover a prova tautologica de SEC-04 para uma forma real.
**Nao corrigido em B8.1-fix**: nenhum finding de batch pode virar migration sem janela propria.
Agora vive em `.spec/tech-debts/acl-secure-by-default/TASKS.md` como **TD-ACL-B81-01 (P3)**.

### Bug
O indice unico parcial de grants EVERYONE e global, nao por empresa:

`access-control/dbupdate/.../V20260912001__create_access_control.sql`, linhas 33-34:
```sql
CREATE UNIQUE INDEX IF NOT EXISTS uq_node_grant_everyone
    ON node_grant (resource_type, resource_id) WHERE subject_everyone;
```

Nao ha `company_id` no indice. Consequencia: **duas empresas nunca podem ter um grant EVERYONE
sobre o mesmo `resource_id`**, porque a segunda viola a unicidade — independentemente de o
`resource_id` pertencer a uma empresa diferente. Todos os outros indices de `node_grant`
(`idx_node_grant_lookup`, `idx_node_grant_group_lookup`, `idx_node_grant_user_lookup`) **incluem**
`company_id`, o que torna `uq_node_grant_everyone` a unica saida do padrao.

Reproduzido durante a construcao do teste: `INSERT ... (company_id=B, resource_id=<id de A>,
subject_everyone=TRUE)` falha com
`duplicate key value violates unique constraint "uq_node_grant_everyone"`.

### Causa raiz
A migration `V20260912001` cria o indice sem o `company_id`, enquanto o requisito RN-06/RF-SEC-04
exige que **toda** a superficie de `node_grant` seja escopada por `company_id`.

### Impacto / explorabilidade
- **Severidade: Informativa.** `resource_id` e um UUID gerado pelo servidor, nunca escolhido pelo
  cliente, entao a colisao entre tenants nao e alcancavel por um atacante. Nao ha bypass, nao ha
  negacao de servico induzida por um terceiro, nao ha leitura cross-tenant.
- O efeito real e **operacional**: um `resource_id` reutilizado legitimamente (p.ex. um
  backfill/import que reusa identificadores) trava a exposicao publica de uma das empresas, e o
  erro chega ao chamador como falha de infraestrutura.
- RF-SEC-04 e violado no nivel do schema, ainda que o codigo de aplicacao esteja correto (e esta
  e a razao de o teste movido passar: `NodeGrantRepository.findByResource` e escopado por
  `companyId`).

### Solucao proposta (NAO aplicada em B8.1)
Nova migration (nunca editar `V20260912001`, ja aplicada):
```sql
DROP INDEX IF EXISTS uq_node_grant_everyone;
CREATE UNIQUE INDEX IF NOT EXISTS uq_node_grant_everyone
    ON node_grant (company_id, resource_type, resource_id) WHERE subject_everyone;
```

### Testes necessarios
- `NodeGrantSeedManifestIT.whenSameResourceIdInTwoCompanies_thenEachCompanySeesOnlyItsOwnGrant`
  (criado na rodada 2) — proving `findByResource` por empresa. **Estender** para inserir um
  EVERYONE em cada empresa sobre o mesmo `resource_id` e afirmar que as duas coexistem: e
  exatamente o que falha hoje.
- `AclMigrationReversalIT` — garantir que a remocao do indice nao quebra `validate()` nem a
  ordem do bundle.

### Risco
Baixo.Indice novo, nenhum dado movido. Exige `DROP INDEX` + `CREATE INDEX` numa unica migration
para nao deixar janela sem protecao.

---

## BUG-ACL-05 — o caminho 503 loga nome de relacao e SQLState — MOVIDO PARA TECH-DEBT (P2)

**Descoberto em**: B8.1 rodada 2, ao construir `whenDeniedOperationsFail_thenLogsCarryNoPiiSecretSqlOrStackTrace`.
**Nao corrigido em B8.1-fix**: exigir a ausencia do nome de relacao no log reprovaria a suite sem
correcao de producao, e a correcao (nivel de log do Hibernate) e config, nao `src` de ACL.
Agora vive em `.spec/tech-debts/acl-secure-by-default/TASKS.md` como **TD-ACL-B81-02 (P2)**.

### Bug
No caminho de falha de auditoria (a tabela `acl_audit_event` indisponivel -> `503`), o logger JDBC
do Hibernate emite em WARN, no log do processo:

```
WARN  org.hibernate.orm.jdbc.error : HHH000247: ErrorCode: 0, SQLState: 42P01
WARN  org.hibernate.orm.jdbc.error : ERROR: relation "acl_audit_event" does not exist
```

Isto e, RF-SEC-19 ("resposta/log sem SQL") e violado **no log**, ainda que a resposta esteja
correta e generica.

### Causa raiz
`org.hibernate.orm.jdbc.error` esta em `WARN` por default e o `SqlExceptionHelper` do Hibernate
inclui a mensagem do driver no log. O `AclAuditServiceImpl#logSecondaryFailure`
(linhas 203-209) registra o evento de auditoria **sem** a excecao, mas o log do Hibernate vem
antes, do proprio driver, e nao passa por nenhum redator.

### Impacto / explorabilidade
- **Severidade: Baixa.** Log **interno** de servidor: nada disso reacha o chamador, a resposta 503
  continua generica e `DeniedResponseProjectionIT.whenAuditInfrastructureFails_then503ProjectsNothingSensitive`
  prova isso. O requisito A09, por outro lado, pede log de seguranca; e o padrao do projeto e
  "no secrets, no PII, no SQL" tambem no log.
- Superfície: quem tem acesso ao log (operador, agregador) passa a conhecer o schema interno e o
  `SQLState`, o que ajuda a mapear a superfície em um comprometimento de baixo privilégio.

### Decisao do batch (nao assertar vermelho)
A asserção de `CapturedOutput` em `DeniedResponseProjectionIT` foi deliberadamente limitada a
**stack frames e cadeias causais** (`\tat `, `Caused by`, `Traceback`, `org.springframework`,
`org.postgresql`). Asseverar "nenhum nome de relacao no log do processo" hoje reprovaria a suite
por um defeito que este batch nao pode corrigir. O vazamento fica registrado e o limite esta
comentado no proprio teste.

### Solucao proposta (NAO aplicada em B8.1)
Duas opcoes:

- **A (recomendada)** — em `application-it.properties` e em producao, rebaixar
  `logging.level.org.hibernate.orm.jdbc.error=ERROR` (ou `OFF`). O log de falha de auditoria
  estruturado do `AclAuditServiceImpl` continua sendo a fonte de diagnostico, com `errorCode` em vez de SQL.
- **B** — um `logback`/`log4j2` filter que redija mensagens do driver nas entradas
  `org.hibernate.orm.jdbc.error`. Mais heavyweight, cobre tambem qualquer outro ponto de entrada.

### Testes necessarios
- Estender `whenDeniedOperationsFail_thenLogsCarryNoPiiSecretSqlOrStackTrace` com
  `assertThat(output).doesNotContainPattern(RELATION_NAME_PATTERN)` depois da correcao — hoje
  reprovaria, entao so deve ser adicionado junto com a correcao (ou com um marcador de defeito
  pinado, como em BUG-ACL-01).
- `AclRolloutReadinessIT` ja cobre `flagTrue_thenHealthDetailsDoNotExposeSecrets`; o mesmo padrao
  pode ser estendido para o log de readiness.

### Risco
Muito baixo. Rebaixar um nivel de log nao muda decisao de autorizacao nem resposta. Cuidado: o
`HHH000247` tambem aparece em falhas de join legitimas durante desenvolvimento — perda de
diagnostico, aceitavel em producao, a analisar em dev.

---

## Nenhum outro finding em B8.1

Os demais itens da matriz SEC-01..23 passaram sem desvio. Nao houve bypass de autorizacao,
vazamento de PII/segredo **para o chamador**, `skip`, `@Disabled` nem `assumeTrue` em nenhum dos
ITs. Os 5 findings acima sao de **contrato de resposta** (01, 02), **rastreabilidade** (03),
**schema** (04) e **log interno** (05) — nenhum concede acesso.

### Estado em 2026-09-26 (B8.1-fix, etapa 1 — producao)

| ID | Severidade original | Estado | Onde esta agora |
|---|---|---|---|
| BUG-ACL-01 | Baixa (info) / Média (contrato) | **RESOLVIDO** | anti-oracle normalizado em `assertSubjectsSameTenant`; SEC-02/SEC-05 voltam a PASS sem defeito pinado |
| BUG-ACL-02 | Baixa | **RESOLVIDO** | `GlobalExceptionHandler#handleNoResourceFound` → 404 generico; SEC-22 coberto por IT |
| BUG-ACL-03 | Média (A09) | **RESOLVIDO** | `assertSubjectsSameTenantAudited` grava `REJECTED` em `REQUIRES_NEW`, sem reservar a chave do chamador |
| BUG-ACL-04 | Informativa | **ABERTO (tech-debt P3)** | `TD-ACL-B81-01` em `.spec/tech-debts/acl-secure-by-default/TASKS.md` |
| BUG-ACL-05 | Baixa | **ABERTO (tech-debt P2)** | `TD-ACL-B81-02` em `.spec/tech-debts/acl-secure-by-default/TASKS.md` |

Validacao do batch: `mvn clean install -Dintegration.test.skip=false -Pintegration` →
**1379 testes (845 surefire + 534 failsafe), 0 falhas / 0 erros / 0 skips**; Flyway 24/24;
SchemaAlignment 5/5; main DB untouched; nenhuma migration nova; nenhum frontend tocado.

---

## Follow-ups do review B8.1 — etapa 3 (2026-09-26)

O review de B8.1-fix aprovou o batch com 0 critico e 5 itens de atencao, sendo **3 obrigatorios
antes de fechar B8.1** (um deles, regressao introduzida pela etapa 1). Todos tratados nesta etapa.

| ID | Sev | Item | Destino | Onde |
|---|---|---|---|---|
| **Y-1** | 🟡 **OBRIGATORIO** | `catch (BaseException e)` de `assertSubjectsSameTenant` reconstruia `TenantResourceNotFoundException` para **tudo**: falha de infra virava 404 (5xx sumia do alerta) e gravava `REJECTED`/`ACL_SUBJECT_CROSS_TENANT` **falso** | **CORRIGIDO** — normalizacao por excecao **eliminada**; ausencia e retorno normal (`Optional`), lookup por `id AND company_id` | `PermissionApplicationServiceImpl#firstAbsentSubject`; `CompanyUserService(Impl)#findByIdAndCompanyId`; `GroupService(Impl)#findByIdAndCompany` |
| **Y-2** | 🟡 **OBRIGATORIO** | falha da auditoria da negacao virava 503, contradizendo "the audit never answers the caller" | **CORRIGIDO** — negacao fail-open (log `acl_audit_rejection_unavailable` + `404` generico); mutacao segue fail-closed 503 | `PermissionApplicationServiceImpl#assertSubjectsSameTenantAudited` |
| **Y-3** | 🟡 | `EVERYONE_EXPOSE` com `outcome=REJECTED` contavel como exposicao | **IT + comentario no metodo** (semmudanca de producao) | `SubjectTenantIT#whenEveryOneIsRequestedWithAForeignSubject_thenTheRejectionRowIsExposeWithRejectedOutcome`; javadoc de `rejectedEvents` |
| **Y-4** | 🟡 | retencao do identificador cross-tenant em `acl_audit_event` sem decisao registrada | **ADR** (documento; sem codigo) | `ADR-021-retencao-identificador-cross-tenant.md` (mesclar na SPEC §2 no Archive) |
| **Y-5** | 🟡 | `log.warn("unmapped_route ... path={}")` com path controlado pelo atacante, sem limite | **CORRIGIDO** — path truncado em 120 chars + query string removida + caracteres de controle removidos | `GlobalExceptionHandler#loggablePath`; IT em `InternalRouteNotFoundIT` |
| **MUT-1** | — | mutacao 1 nunca reexecutada contra a forma sequencial de `ConcurrencyIT` | **EXECUTADA** — e **corrigida a atribuicao**: ver `EVIDENCE.md` §3 | `EVIDENCE.md` |

### Y-1 — decisao de implementacao (a "opcao mais limpa" foi a escolhida)

O review pediu normalizar apenas o conjunto anti-oracle **ou** eliminar a normalizacao-por-excecao.
Foi escolhida a **segunda**, por tres razoes:

1. **Estruturalmente impossivel** errar: sem `catch`, nao existe caminho pelo qual uma excecao vire
   404. Com normalizacao por conjunto anti-oracle, a correcao depende de uma lista de tipos se
   manter correta a cada mudanca no modulo de origem.
2. **Elimina a dependencia de contexto ambiente**: `CompanyUserServiceImpl#findById` e
   `GroupServiceImpl#findById` dependem de `CompanyContext` e levantam
   `DomainException`/`TenantResourceNotFoundException`/`TenantRequiredException`. O novo metodo
   recebe o `companyId` do comando e nao consulta o contexto.
3. **Preserva o sinal de infra**: os metodos novos **nao** fazem `try/catch` (ao contrario de
   `findById`), logo uma falha de banco emerge como `RuntimeException` e chega ao `catch (Exception)`
   externo — 503 fail-closed, sem negacao e sem auditoria — em vez de virar 400/404.

Custo assumido e declarado: `CompanyUserService` e `GroupService` (contratos de `api/`) ganharam um
metodo cada, e `CompanyUserRepository` ganhou uma query. Nenhuma migration, nenhum frontend.

### Premissa do review corrigida (Y-1, IT de status "sem contexto de tenant")

O review esperava `300` via `TenantRequiredException` nesse caminho. **Isso nao e verdade no codigo**:

- `TenantRequiredException` e lancada **somente** por `AuthServiceImpl` (login, usuario ACTIVE em
  mais de uma company). Nao ha outro lanador no repositorio.
- `GroupServiceImpl#requireCompanyId` lanca `DomainException("companyId is required")`, nao
  `TenantRequiredException`.
- Todas as rotas ACL sao `@TenantScoped`, entao o `TenantContextInterceptor` (ADR-015) responde
  **antes** de qualquer servico ser alcancado.

O status realmente observado e fixado por
`SubjectTenantIT#whenNoTenantContext_thenIntentional404WithoutAnyDenialAudit` e o **404 intencional**
do guard — e o teste afirma tambem **zero** linha de auditoria, que e a parte que a normalizacao
excessiva ameaçava. A premissa errada do review esta registrada aqui para que ninguem a "conserte"
depois.

### Delta da suite

`1379 → 1389` (**+10**, todos testes novos; nenhum removido, nenhum assert relaxado):

| Camada | Antes | Agora | Delta |
|---|---|---|---|
| Surefire | 845 | **850** | +5 `PermissionApplicationServiceImplTest` (infra x2, escopo por company, audit indisponivel, conflict) |
| Failsafe | 534 | **539** | +2 `SubjectTenantIT`, +1 `InternalRouteNotFoundIT`, +2 `RejectionAuditUnavailableIT` (classe nova) |
| **Total** | 1379 | **1389** | 0 falhas / 0 erros / 0 skips |

Validacao: `mvn clean install -Dintegration.test.skip=false -Pintegration` → **BUILD SUCCESS**;
Flyway 24/24; SchemaAlignment 5/5; `AclMigrationReversalIT` 16/16 (main DB untouched); nenhum skip,
`@Disabled`, `assumeTrue` ou `deleteAll()`; nenhum processo `atlas-ecm` vivo.

### Delta Specs (para o `sdd-compiler` no Archive)

| Documento | Delta obrigatorio |
|---|---|
| `.spec/backend/acl-secure-by-default/SPEC.md` §2 | mesclar **ADR-021** (retencao/pseudonimizacao do identificador cross-tenant em `acl_audit_event`, base legal, 7 anos, proibicao de consumidores sem `outcome = 'SUCCESS'`) a partir de `.spec/bugs/acl-subject-anti-oracle/ADR-021-retencao-identificador-cross-tenant.md` |
| `.spec/backend/acl-secure-by-default/SPEC.md` §2 (ADR-018) | anti-oracle de sujeito e produzido por **ausencia** (lookup `id AND company_id`), nunca por normalizacao de excecao; negacao e fail-open quanto a propria auditoria, mutacao e fail-closed 503 |
| `.agents/rules/security-standard.md` | A09: negacao de seguranca nunca vira 503 por indisponibilidade da auditoria; `unmapped_route` loga path truncado (120) e sem query string |
| `.agents/rules/backend-coding-standards.md` | `CompanyUserService#findByIdAndCompanyId` / `GroupService#findByIdAndCompany`: ausencia e `Optional`, sem `CompanyContext` e sem `try/catch` |
| `.doc/arquitetura-backend.md` | idem (secao de auditoria ACL) |

### OBRIGACAO DE CLOSURE (checklist, nao intencao) — Archive bloqueado enquanto aberto

Isto **nao** e uma intencao a ser lembrada depois: e pre-condicao para o Archive deste bug. O
`sdd-compiler` (modo `archive`) so pode mover `.spec/bugs/acl-subject-anti-oracle/` para
`.spec/archive/` com **todos** os itens abaixo marcados.

- [ ] **OBR-1 — merge do ADR-021 na SPEC §2.** A segunda linha da tabela Delta Specs acima foi
      **executada**: o conteudo de `ADR-021-retencao-identificador-cross-tenant.md` (retencao e
      pseudonimizacao do identificador cross-tenant em `acl_audit_event`, base legal, 7 anos,
      proibicao de consumidores sem `outcome = 'SUCCESS'`) foi **mesclado** em
      `.spec/backend/acl-secure-by-default/SPEC.md` **§2**. Sem este merge o Archive **nao** ocorre:
      a decisao de retencao de dado pessoal cross-tenant ficaria fora da fonte de verdade.
- [ ] **OBR-2 — demais linhas do Delta Specs** (`SPEC.md` §2 ADR-018, `security-standard.md` A09,
      `backend-coding-standards.md`, `.doc/arquitetura-backend.md`) mescladas ou explicitamente
      descartadas com justificativa.
- [ ] **OBR-3 — `TD-ACL-CAUSE-CHANNEL`, `TD-ACL-REJECTED-EVENTS-HOIST` e `TD-ACL-EXISTS-PROJECTION`**
      registrados em `.spec/tech-debts/access-control/TASKS.md` (feito neste batch, 2026-09-26) e
      referenciados no `VERIFY.md`, para que nenhum fique só na memória do agente.
- [ ] **OBR-4 — envelope `503 "ACL audit transaction failed"` declarado como contrato** em
      `SPEC.md` §2 / ADR-018, com a proibição de "corrigi-lo" para o `404` anti-oracle (ver o javadoc
      de `assertSubjectsSameTenantAudited` e a nota de Brain). Sem isso, o próximo batch lê o `503`
      como bug e recria o oráculo.

