# Change Proposal: C-06 — Versionamento MAJOR/MINOR

> **ID**: `c-06-versionamento-major-minor`
> **Status**: `Approved` (escopo congelado por PRD/rebaseline; sem aprovação de código novo nesta fase)
> **Author**: Codex (compilador SDD)
> **Date**: 2026-11-19
> **Source**: `.spec/prd/atlas-ecm-beta/PRD.md` §6.1/§9.2 (C-06)/§12.3; `.spec/prd/atlas-ecm-beta/REBASELINE-2026-11-18.md`; `.doc/especificacao-sistema.md:97-101`; `.doc/especificacao-requisitos-ecm.md` RF13 e BDD 7; `workflow-state.json`

---

## 1. Problem Statement

- **Contexto**: `document_versions` hoje registra apenas `version_number INTEGER NOT NULL CHECK (>= 1)` com `UNIQUE(document_id, version_number)` (`V20260910003__create_document.sql`). `DocumentVersionServiceImpl` cria versões densas em `createVersion`, `createMetadataOnlyVersion` e `restore`; `VersionResponseDTO` expõe `version` como inteiro; `VersionCreated` é um record de 7 componentes cuja chave de idempotência usa `doc:<id>:v<version>`. Não existe `version_kind` em nenhum módulo (`rg version_kind|versionKind|VersionKind backend` ⇒ 0 hits).
- **Impacto atual**: RF13 está marcado como 🟡 em `.doc/especificacao-requisitos-ecm.md:62` — "numeração densa; sem MAJOR/MINOR". O BDD 7 (`:256`) exige que, a partir de v1.3, um check-in MINOR produza v1.4 e um MAJOR produza v2.0; sem o dado persistido por versão, não há como derivar o rótulo nem como provar a regra. C-09 (check-out/check-in) e C-16 (preview por `versionId`) dependem desta base (PRD §12.1).
- **Evidência**: PRD §9.2 linha C-06 exige migration `document_versions.version_kind`, novo `VersionKindIT` (bump MAJOR/MINOR, restore de MAJOR, densidade preservada, default MINOR) e `DocumentVersionControllerIT`/`ConcurrencyIT` verdes; janela rebaselineada **2026-11-23 → 2026-11-26**. `.doc/especificacao-sistema.md:101` fixa `VARCHAR(8) NOT NULL`, `CHECK (MAJOR|MINOR)`, `DEFAULT MINOR`.

## 2. Proposed Solution

**Resumo**: persistir `version_kind` por versão com default `MINOR`, aceitar `versionKind` opcional nos caminhos de criação/restore e derivar o rótulo `MAJOR.MINOR` do histórico ordenado — sem criar colunas `major`/`minor`, sem alterar `version_number`, sem eventos novos e sem abrir check-out/check-in.

**Abordagem**:
- Migration nova no módulo dono: `backend/document/dbupdate/src/main/resources/db/migration/document/V20261123001__document_version_kind.sql`, contendo `ADD COLUMN IF NOT EXISTS version_kind VARCHAR(8) NOT NULL DEFAULT 'MINOR'` e `CHECK (version_kind IN ('MAJOR','MINOR'))`. Linhas já existentes recebem `MINOR` pelo default; `UNIQUE(document_id, version_number)` permanece intacto.
- Enum `VersionKind` em arquivo próprio em `document/api` (`MINOR`, `MAJOR`) e helper puro `VersionLabel.of(List<VersionKind>)` na mesma camada. Regra congelada: primeira versão ⇒ `1.0` (independentemente do `kind` da primeira linha); para i > 1, MINOR incrementa `minor` e MAJOR incrementa `major` e zera `minor`. Exemplo: v1..v4 MINOR ⇒ `1.0, 1.1, 1.2, 1.3`; o próximo MINOR ⇒ `1.4`; o próximo MAJOR ⇒ `2.0`.
- `DocumentVersion`, `DocumentVersionEntity`, `DocumentDomainMapper`, `VersionResponseDTO` e `DocumentWebMapper` ganham `versionKind` de forma aditiva. `VersionResponseDTO.version` continua inteiro; `versionKind` é um campo novo `"MAJOR"|"MINOR"`. Nenhum campo `versionLabel` é exposto em HTTP nesta fatia — o rótulo é derivado e provado no teste.
- `DocumentVersionService` mantém as três assinaturas atuais e acrescenta três sobrecargas com `VersionKind` como último parâmetro. As assinaturas antigas delegam para as novas com `MINOR`; `null` recebido diretamente no serviço também normaliza para `MINOR`. O controller chama as assinaturas antigas quando `versionKind` é omitido e as novas quando o parâmetro é enviado; assim `DocumentVersionControllerIT` continua verde sem edição.
- `DocumentVersionControllerV1` aceita `@RequestParam(name = "versionKind", required = false) VersionKind versionKind` em `POST .../versions` (também no ramo metadata-only) e `POST .../{v}/restore`. Valor fora de `MAJOR|MINOR` ⇒ **400** pelo tratamento existente de `TypeMismatchException`, sem nova exceção, sem `code` e sem escrita.
- `VersionCreated` permanece com 7 componentes e o mesmo `idempotencyKey()`; `version_number` continua `max + 1` com o retry atual em `DataIntegrityViolationException`.

**Alternativas descartadas**: colunas `major`/`minor` (quebraria a regra de identidade e criaria segunda fonte de verdade); mudar `UNIQUE(document_id, version_number)`; backfill manual em vez de `DEFAULT MINOR`; reutilizar o número `V20260912003` da prosa antiga; publicar `versionKind` no evento; exigir `versionKind` sempre (mudaria o contrato atual); incluir `document_lock`, check-in com comentário, audit, frontend ou novas permissões.

## 3. Scope

### In Scope
- [ ] Migration `V20261123001__document_version_kind.sql` em `document/dbupdate`; pino de contagem `38 → 39` em `AclSnapshotConsistencyIT` (precedente C-05a: `37 → 38`).
- [ ] Enum `VersionKind`, helper `VersionLabel`, domínio/entidade/mappers/DTO aditivos e testes unitários correspondentes.
- [ ] Sobrecargas de serviço para os três caminhos de escrita (conteúdo, metadata-only, restore), com default `MINOR` e persistência do `kind` também no retry de corrida.
- [ ] Parâmetro HTTP opcional `versionKind` nos dois endpoints existentes; recusa 400 para valor inválido.
- [ ] Novo `VersionKindIT extends AbstractIT` em `backend/bootstrap/.../it/document/` com os casos (a)…(g), mais os gates de regressão `DocumentVersionControllerIT` e `ConcurrencyIT`.

### Out of Scope
- Check-out/lock/check-in, `document_lock`, token de lock, force-unlock, comentário ≥ 10 caracteres e conflito 409 — pertencem a C-09.
- Frontend, i18n, stores, rotas Vue e exibição do rótulo na UI.
- Audit global/outbox/broker/consumer (C-08/C-10); nenhum evento novo.
- Mudança de `PermissionCatalog`, `@HasPermission`, de regras de ACL ou de isolamento multi-tenant.
- Colunas `major`/`minor`, alteração da UNIQUE existente, reintrodução de `v0.1` (RF11 permanece 🟡), edição de migrations aplicadas, rebaseline/CI/documentação fora do diretório do ciclo.

## 4. Architecture Impact

| Aspecto | Impacto | ADR Necessário? |
|---------|---------|-----------------|
| Backend (`document/api`, `document/impl`, `document/web/internal`, `document/dbupdate`) | 1 enum, 1 helper puro, 1 coluna persistida, 3 sobrecargas de serviço, 1 parâmetro opcional em 2 endpoints, 1 campo aditivo no DTO | Não — regra congelada no contrato C-06 e registrada na SPEC |
| Frontend | Nenhum | Não |
| Banco de dados | 1 migration nova em `document/dbupdate`; 1 pino de contagem de migrations em IT | Não |
| Multi-tenancy | Nenhuma mudança: `requireCompanyId()` + `loadActive` + `requireDocument` continuam na mesma ordem; nenhuma query nova | Não |
| Segurança / RBAC | `DOCUMENT_WRITE` e `DOCUMENT_VERSION_RESTORE` inalterados; 400 para `versionKind` inválido é conversão de tipo já mapeada | Não |
| Eventos (RabbitMQ/async) | `VersionCreated` permanece com 7 componentes; nenhum produtor/consumidor/outbox novo | Não |

## 5. Delta Preview

| Documento Alvo | Tipo de Mudança | Seção Afetada |
|----------------|-----------------|---------------|
| `AGENTS.md` | MODIFIED | "Estado atual"/"Migrations" — 38 → 39, última migration `V20261123001`, e registro da base de versionamento semântico |
| `.agents/rules/db-migration-flyway.md` | MODIFIED | registrar que `version_kind` é derivado do histórico e nunca vira coluna `major`/`minor` |
| `.agents/rules/backend-integration-tests.md` | MODIFIED | registrar `VersionKindIT` em `it/document/` e a prova de densidade por consulta de catálogo |

> Deltas aplicados somente no `archive`, conforme `.agents/rules/sdd-workflow-standard.md`. Nenhum arquivo acima é tocado nesta fase. `.doc/especificacao-sistema.md` **não** é alvo: a errata da migration fica registrada na SPEC deste ciclo.

## 6. Risk Assessment

| Risco | Probabilidade | Impacto | Mitigação |
|-------|---------------|---------|-----------|
| Coluna `major`/`minor` criada por "facilidade" e virando segunda fonte de verdade | Média | Alto — rótulo divergente de `version_number` | Invariante INV-C06-04 + consulta de catálogo em `VersionKindIT` (caso f) |
| Pino de 38 migrations não atualizado | Alta (certo se nada for feito) | Alto — `mvn clean install` falha em `AclSnapshotConsistencyIT` | BE-01 atualiza 38 → 39 e registra a proveniência C-05a no comentário do teste |
| `versionKind` esquecido no retry de corrida | Média | Médio — versão recuperada sem `MAJOR` | Mesmo construtor de entidade nos dois ramos; teste unitário cobre o retry com `MAJOR` |
| Controller passa `null` e serviço grava `NULL` | Média | Alto — viola NOT NULL e muda default | Normalização `null → MINOR` no serviço + teste unitário + default no banco |
| Parâmetro inválido vira 500 ou grava versão | Baixa | Médio — escrita órfã | Envio como enum Spring + handler existente de `TypeMismatchException` ⇒ 400; IT-g afirma contagem inalterada |
| `DocumentVersionControllerIT` quebrar por mudança de assinatura | Média | Alto — gate de regressão | Manter assinaturas antigas e chamá-las quando o parâmetro é omitido; nenhum teste existente editado (exceto o pino) |
| Prosa antiga `V20260912003` ser reintroduzida | Média | Médio — colisão com `document_lock` e ordem Flyway | Decisão D-01 na SPEC; nenhuma edição de `.doc/`; migration nova monotônica |

## 7. Success Criteria

- [ ] Migration aplicada em `document/dbupdate` com `version_kind VARCHAR(8) NOT NULL DEFAULT 'MINOR'` e `CHECK (MAJOR, MINOR)`; nenhuma coluna `major`/`minor`; UNIQUE existente preservada.
- [ ] `mvn clean install` verde com JDK 21 + Docker; pino de migrations ajustado para 39 com a versão nomeada.
- [ ] `VersionKindIT` (novo) verde com PostgreSQL 16/Testcontainers nos casos (a)…(g): default MINOR, bumps MINOR/MAJOR, restore MAJOR, densidade, invalid 400.
- [ ] `DocumentVersionControllerIT` e `ConcurrencyIT` permanecem verdes, sem edição em seus testes.
- [ ] Rótulos derivados conferem literalmente `1.0, 1.1, 1.2, 1.3, 1.4, 2.0` na sequência do contrato, sem colunas derivadas.
- [ ] `version_number` permanece contíguo e imutável; `VersionCreated` continua com 7 componentes e a mesma chave de idempotência.
- [ ] 0 Lombok, 0 `@Autowired` de campo em produção, enum em arquivo próprio, nenhum frontend/lock/audit/permissão nova tocado.

## 8. Completion Metadata

- **Archived on**: —
- **Duration**: —
- **Archive path**: —
- **Files changed**: —
