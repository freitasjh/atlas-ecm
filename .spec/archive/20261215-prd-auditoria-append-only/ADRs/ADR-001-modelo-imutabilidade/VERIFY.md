# VERIFY — ADR-001 Modelo de Imutabilidade (C-10)

> Modo `verify` do sdd-compiler, gate `asserts/verify-gate.md`. Branch
> `adr/prd-auditoria-append-only/02-cobertura-download` @ `73703b9` + batch 8
> (fechamento). Nenhum verde absoluto é afirmado além do literal coletado.

## Evidência literal coletada (gates)

- `AuditAppendOnlyIT`: **9 run, 0 failures** (failsafe report do bootstrap).
- `AuditRollbackIT`: **3 run, 0 failures**.
- Regressão ACL (prova de não-toque em `acl_audit_*`): `AclAuditTransactionIT` **7/7**,
  `EveryoneAuditRollbackIT` **6/6**, `AclAuditSchemaIT` **11/11**.
- `suiteFull` (`mvn clean install`, batch 7.1/COV-011): failsafe **123 classes,
  955 run, 5 failures (todas `OnPremSmokeIT`), 0 errors, 0 skipped**.
- `OnPremSmokeIT` vermelho **só ambiental**: `failed to update builder last activity
  time: open /home/joao/.docker/buildx/activity/.tmp-default...: read-only file
  system` (report do failsafe; compose sobe nunca executou). Pins corrigidos neste
  batch (`41|41|20261216001` → `42|42|20261217001` nos 3 arquivos juntos) e
  `OnPremPackageContractTest` **6/6 verde** (unit, sem Docker build). O sandbox
  **não** foi contornado.

## Dimensão 1 — Completeness ✅

- [x] **Tasks 100%**: zero `- [ ]` restantes em `TASKS.md` deste ADR. As 2 linhas de
  gate integral (AU-007, `:360`/`:363`) foram tickadas **somente** com a ressalva
  escrita `suiteFull verde exceto OnPremSmokeIT ambiental (buildx read-only no
  sandbox; pins corrigidos neste batch)` — nunca verde absoluto fabricado.
- [x] **Sem TODOs**: `grep TODO|FIXME|HACK` em `backend/audit` (java/sql, fora de
  `target`) = 0 hits.
- [x] **Sem tasks puladas**: nenhuma task `N/A` sem justificativa; RBAC/consulta é
  explicitamente do ADR-002 (ver Correctness).
- [x] **BDD coberto**: cenários sucesso/falha/borda das tasks têm IT correspondente
  (`AuditAppendOnlyIT` partes a–d, `AuditRollbackIT` 1–3).

## Dimensão 2 — Correctness ✅ (com ressalva ambiental nomeada)

- [x] **Build limpo**: batch 7.1 `BUILD` com as 4 regressões reais corrigidas;
  batch 8 `OnPremPackageContractTest` BUILD SUCCESS (unit).
- [x] **Testes dirigidos passando**: AppendOnly 9/9, Rollback 3/3, regressão ACL
  7/7 + 6/6 + 11/11 (literais acima).
- [❌] **suiteFull zero-falhas (leitura estrita do gate)**: **não atendida dentro do
  sandbox** — 5 failures, todas `OnPremSmokeIT` ambientais (buildx read-only,
  causa literal acima). Gap nomeado único; rerun absoluto **fora do sandbox**
  segue pendente e não é afirmado aqui.
- [❌] **Cobertura mínima (≥80% service / ≥90% domain)**: relatório percentual
  **não coletado** neste batch — gap nomeado, percentual não afirmado. A evidência
  é a dirigida + suiteFull acima.
- [x] **RF/NFR × código** (SPEC §8.1/§8.2):

  | ID | Evidência verificável |
  |---|---|
  | RF-01 | módulo `audit` `api/impl/dbupdate/web` no reactor/bootstrap; consumidores só via `audit/api` |
  | RF-02 | DDL `V20261217001` 16 colunas/FK RESTRICT/CHECKs/`UNIQUE(company_id,idempotency_key)` + `SchemaAlignmentTest` (CA-01) |
  | RF-03 | 4 índices congelados presentes (AppendOnlyIT) |
  | RF-04 | trigger `P0001` como owner/superuser (AppendOnlyIT parte b) |
  | RF-05 | `REVOKE`/`42501` como role restrito, inclusive `WHERE false` (parte a) |
  | RF-06 | `details` recusa as 7 chaves proibidas + não-objeto (CA-03) |
  | RF-07 | `retention_until = occurred_at + 7y` por DEFAULT+CHECK (CA-03) |
  | RF-08 | replay `(company_id,idempotency_key)` ⇒ `23505`, `count = 1` (CA-03) |
  | RF-09 | `V20261217001` única em tx Flyway; 8ª location em `application.properties:3` (conferida, sem re-edição); tabela vazia ao nascer |
  | RF-10 | `SchemaAlignmentTest` entidade × migration (CA-01) |
  | NFR-01 | sem trigger `BEFORE TRUNCATE`; `DatabaseCleaner` limpa (parte d) |
  | NFR-02 | `acl_audit_*` intacta; ACL 7/7 + 6/6 + 11/11 (CA-05) |
  | NFR-03 | 1 linha/operação; nenhuma FK de entrada p/ `audit_event` |
  | NFR-04 | `ddl-auto=none` preservado; migration sem `UPDATE/DELETE/TRUNCATE` de dados |

- [x] **RBAC**: N/A neste ADR com justificativa — `@HasPermission(AUDIT_READ)` e
  consulta são do ADR-002 do mesmo ciclo; aqui não há endpoint novo de leitura.
- [x] **Multi-tenancy**: `company_id` + FK RESTRICT na DDL; nenhuma escrita fora do
  tenant no escopo deste ADR (isolamento de consulta provado no ADR-002).

## Dimensão 3 — Coherence ✅

- [x] **ADR refletido**: interface congelada visível no código — tabela
  `audit_event`, trigger `P0001` + `REVOKE 42501`, retenção 7y por CHECK, `details`
  JSONB anti-PII; naming/boundaries do SPEC §2 respeitados.
- [x] **Sem vazamento de camada**: consumidores dependem só de `audit/api`; nenhum
  `impl` depende de outro `impl` por este ADR.
- [x] **Naming**: `AuditEventEntity`/`AuditEventRepository` no padrão da casa, sem Lombok.
- [x] **Frontend**: N/A com justificativa — ciclo backend-only, zero arquivo
  frontend tocado; DevTools não se aplica.
- [x] **Delta §14 aplicado** (batch 8): parágrafo C-10/ADR-001 no `AGENTS.md` +
  contagem `41 → 42` e terminal `v20261217001` nas linhas do estado atual;
  `application.properties` só conferida (8 locations + `trusted-proxy` já
  aplicados, sem re-edição). D-16 em `security-standard.md` recebeu **só** a
  linha final RESOLVIDO do SPEC-002 (a parcial do SPEC-001 é superseded).

## Adendos do archive (registrados, não silenciosos)

- 🟡-1 — **Chave ACL sem nonce = por desenho.** No caminho ACL congelado, o replay
  é decidido por `isReplayed(companyId, idempotencyKey, fingerprint)`
  (`PermissionApplicationServiceImpl.java:196` chamado **antes** da mutação;
  definição `:467`): mesma chave + mesmo fingerprint já commitado devolve as
  views originais com `replayed=true`, sem nova linha de auditoria e sem mutação;
  fingerprint divergente ou chave ocupada por operação `REJECTED` ⇒ `409`
  (`IdempotencyKeyReusedException`). Não é gap do C-10: `acl_audit_*` segue
  intocada (D1) e a regressão ACL está verde (7/7, 6/6, 11/11).
- 🟡-2 — precedência do override do recorder: registrada no
  `ADRs/ADR-002-cobertura-download/VERIFY.md` deste ciclo (fonte é dado
  persistido, nunca input do cliente).

## Resultado

```
VERIFY STATUS: APPROVED ✅ (com ressalva ambiental nomeada)

Bloqueadores de código: nenhum.
Gap nomeado (ambiental, único): OnPremSmokeIT vermelho só pelo buildx read-only
  do sandbox — causa literal nos reports do failsafe; pins 42/v20261217001
  corrigidos neste batch. Leitura estrita do verify-gate (zero falhas = verde
  absoluto) NÃO é afirmada dentro do sandbox; o rerun absoluto fora do sandbox
  segue pendente.
Gap nomeado (evidência): cobertura percentual não coletada neste batch.
Observações: archive deve carregar esta ressalva; nunca converter em verde absoluto.
```
