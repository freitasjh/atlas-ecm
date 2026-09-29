# TASKS — Bugfix B1 Análise: folder-management harness (B-003, B-004, B-005)

> Fase: BugAnalysis (B1) — SOMENTE análise. Nenhum fix aplicado. Nenhum commit. Nenhuma porta aberta.
> Evidências base: `.spec/backend/folder-management/harness/REPORT.md` (2026-09-11, qa-engineer SDET; H1 bloqueado pré-fix B-001/B-002; H3 7/12 passos OK, 2 FAIL passo 7, 3 BLOCKED passos 5-ciclo/8/12; Network 0 erros transporte, Console 0 erros/warns; screenshots `step-{1-login,2-tree-root,3-tree-created}.png`).
> Tela já confirmada pelo harness QA (R1): reusar evidências abaixo — NÃO re-subir :8080/:5173 nesta fase.

## Prioridade de B2

- **P1 (primeiro):** B-004 — bloqueia passos 7-doc-com-parent/8-mover-doc; 500 em contrato documentado 422.
- **P1 (junto):** B-003 — sem empresa visível o harness via UI não anda (tree vazia, types sem tenant real); raiz dos outros dois em ambiente greenfield de seed único.
- **P2 (depois):** B-005 — endpoint types 500; investigar com tenant real pós B-003 (causa exata não isolada no REPORT — hipóteses ordenadas abaixo).
- Ordem sugerida B2: B-003 → B-004 → B-005 → re-harness H3 passos 5-ciclo-real/7/8/12.

---

## B-003 (P1) — Company filter exclui todas as empresas (seed é platform_owned)

- **Bug (harness H3 passo 2, REPORT l.28 + conclusão l.113):** após login como `admin@atlas.local` (PLATFORM_ADMIN, membership ancorada no seed), `GET /internal/companies/filter` retorna vazio — nenhuma empresa listada. Tree aparece vazia ("empresa sem dados"), harness via UI bloqueado.
- **Causa raiz:**
  - Seed `backend/identity/dbupdate/.../identity/V20260906001__seed_platform_admin.sql:20-28` — única company do banco greenfield é `atlas-platform` (`settings.platform_owned=true`).
  - `CompanySpecification.createFilter` (`backend/company/impl/.../specification/CompanySpecification.java:33-41`) exclui `slug = 'atlas-platform'` por default (`INTERNAL_PLATFORM_SLUG`, l.18); `includeInternal=false` default.
  - `CompanyServiceImpl.findAll(filter, pageable)` (`backend/company/impl/.../service/CompanyServiceImpl.java:262-280`) — branch `isPlatformAdmin` (l.266) NÃO aplica escopo de tenant, então a única spec vigente é a exclusão do seed ⇒ página vazia por construção.
  - Camada: `impl/specification` (regra de exclusão) + `impl/service` (sem fallback) + `dbupdate/seed` (banco com 1 linha). NÃO é bug de frontend nem de auth — login/dashboard passaram (REPORT passo 1 ✅).
  - Nota: comportamento é o desenhado em `.spec/bugs/first-access-superadmin/TASKS.md:19` (BE-04: admin lista tenants reais, exclui `atlas-platform` por default). Em greenfield com zero tenants reais, "correto por spec" = "inútil no harness".
- **Solução proposta (B2):** decisão produto/orchestrator pendente — (A) manter exclusão e criar tenant real no setup do harness (seed adicional `atlas-demo` + membership admin; menor diff, preserva BE-04); (B) `?includeInternal=true` visível para PLATFORM_ADMIN quando resultado vazio (muda contrato de listagem — rejeitado salvo decisão explícita). Sugerido: (A) + documentar no REPORT que passo 2 exige tenant não-plataforma. Em ambos, NADA muda em `CompanySpecification` sem ADR (risco billing/suporte: vazar `atlas-platform` como tenant).
- **Arquivos:** `CompanySpecification.java:18-41`; `CompanyServiceImpl.java:262-280`; `V20260906001__seed_platform_admin.sql:20-28`; `CompanyFilterDTO.java:105` (`includeInternal` opt-in); `.spec/bugs/first-access-superadmin/TASKS.md:19` (BE-04, contexto).
- **Testes necessários:** IT (existente/pós BE-04): login admin global → `GET /filter` 200 sem `atlas-platform` por default, com `?includeInternal` aparece; tenant A não lista B. Novo (B2, se opção A): seed-demo + IT assert que admin vê ≥1 tenant real em DB greenfield. Unit `CompanySpecification`: `includeInternal=false` exclui slug; `true` inclui.
- **Riscos:** baixo se opção A (só seed + doc). Opção B vaza company interna como tenant (billing/suporte confuso). Não tocar `checkIdor` (`CompanyServiceImpl.java:282-290`).

## B-004 (P1) — Document POST sem parentFolderId retorna 500 em vez de 422

- **Bug (harness H3 passo 7, REPORT l.49 + H4 l.88):** `POST /internal/documents` multipart sem `parentFolderId` ⇒ 500 `INTERNAL_SERVER_ERROR`; esperado 422 (`ParentFolderRequiredException` → `UNPROCESSABLE_ENTITY`).
- **Causa raiz:**
  - Guard de domínio EXISTE e está correto: `DocumentServiceImpl.requireParentFolder` (`backend/document/impl/.../service/DocumentServiceImpl.java:396-399`) lança `ParentFolderRequiredException("PARENT_FOLDER_REQUIRED...")`, que carrega `HttpStatus.UNPROCESSABLE_ENTITY` (`ParentFolderRequiredException.java:13-14`) ⇒ `GlobalExceptionHandler.handleBase→resolveStatus` (`security/impl/.../advice/GlobalExceptionHandler.java:57-60,114-117`) retornaria 422.
  - O 500 vem de ANTES do guard: `DocumentControllerV1.create` (`backend/document/web/internal/.../controller/DocumentControllerV1.java:83-100`) abre `file.getInputStream()` (l.91) sem checar `file == null`. No cenário harness passo 7 (multipart sem parent, e — pelo FAIL duplo l.50 "doc com parent também 500, provavelmente precisa documentTypeId" — muito provavelmente sem `file` ou sem `title`), o fluxo cai num dos caminhos sem handler:
    - `file` ausente ⇒ `MissingServletRequestPartException` — JÁ mapeado para 400 (`GlobalExceptionHandler.java:94-97`), então NÃO é este o 500 atual;
    - `title` ausente (required) ⇒ `MissingServletRequestParameterException` — SEM handler ⇒ catch-all `handleUnexpected` (l.99-104) ⇒ 500;
    - `parentFolderId=""` ou UUID malformado ⇒ `MethodArgumentTypeMismatchException`/`ConversionFailedException` — SEM handler ⇒ 500;
    - `file.getInputStream()` lançando `IOException`/NPE dentro do `try` ⇒ `catch (Exception)` em `DocumentServiceImpl.create` (l.157-...) embrulha em `new BaseException("Error creating document", e)` com `httpStatus=null` ⇒ `resolveStatus` cai em 500 (l.114-124).
  - Qual dos três acendeu no harness não dá para cravar sem o payload do REPORT (só status). Camada: BE `web` (binding multipart sem validação antecipada) + `GlobalExceptionHandler` (handlers de binding incompletos) + `impl/service` (embrulho genérico).
  - Nota: `FolderNotFoundException extends ObjectNotFoundException` (404) e `RootCannotContainDocumentsException` (422, `RootCannotContainDocumentsException.java:13-14`) estão corretos — parent inexistente/root já retornam o status certo; só o caminho "ausente/malformado + file" escapa.
- **Solução proposta (B2):** (1) `GlobalExceptionHandler` += `@ExceptionHandler({MissingServletRequestParameterException, MethodArgumentTypeMismatchException, ConversionFailedException / PropertyValueException})` ⇒ 400 (fecha os 500 de binding de uma vez, cobre `title` e `parentFolderId` malformado); (2) `DocumentControllerV1.create`: `required=false` em `file` + checagem explícita `file == null || file.isEmpty()` ⇒ `DomainException("File content is required")` (400, padrão já usado em `DocumentServiceImpl.java:116-118` e `DocumentVersionServiceImpl.java:93`); (3) validar `parentFolderId` ANTES de tocar `file.getInputStream()` (chamar `requireParentFolder` ou checar `doc.getParentFolderId() == null` ⇒ deixa o service lançar 422) para o caso "sem parent" retornar 422 mesmo quando `file` presente. Não mudar status de `ParentFolderRequiredException` (422 é o contrato do passo 7).
- **Arquivos:** `DocumentControllerV1.java:83-100`; `DocumentServiceImpl.java:107-160,396-414`; `ParentFolderRequiredException.java:13-14`; `RootCannotContainDocumentsException.java:13-14`; `FolderNotFoundException.java:7`; `GlobalExceptionHandler.java:57-125`.
- **Testes necessários:** unit service: `create(doc sem parent)` ⇒ `ParentFolderRequiredException` (422); IT MockMvc standalone + advice real: multipart sem `parentFolderId` (com `file`+`title`) ⇒ 422; sem `title` ⇒ 400 (nunca 500); `parentFolderId` inválido (`"abc"`) ⇒ 400 (nunca 500); sem `file` ⇒ 400 (nunca 500); parent=root ⇒ 422; parent inexistente ⇒ 404. Harness H3 passo 7 refeito (422 + 201 com parent válido + `documentTypeId` se obrigatório).
- **Riscos:** médio-baixo. Adicionar handlers de binding afeta todos os controllers (efeito global desejado, mas rodar suite completa). `required=false` em `file` muda mensagem de "sem file" de 400-Spring para 400-domínio — atualizar ITs que assertam a mensagem antiga. Passo 7 l.50 indica que "doc com parent" também 500 — provavelmente `documentTypeId` ausente/inválido (`typeValidator.validate` em `DocumentServiceImpl.java:122`) — cobrir esse caso no mesmo IT (esperado 400/422 conforme validator, nunca 500).

## B-005 (P2) — Document types endpoint retorna 500

- **Bug (harness REPORT l.30 + conclusão l.115):** endpoint de types (`GET /internal/types/filter`) retorna 500. REPORT não registra payload, query, tenant ou stack — causa exata NÃO isolada.
- **Causa raiz (hipóteses ordenadas, a confirmar em B2 com tenant real pós B-003):**
  - H1 — `requireCompanyId` vazio (mais provável no contexto B-003): `DocumentTypeServiceImpl.filter` (`.../service/DocumentTypeServiceImpl.java:163-184`) chama `requireCompanyId()` (l.165 → l.327-333) ⇒ sem `CompanyContext` (harness sem empresa selecionada, B-003 bloqueando UI) ⇒ `DomainException("companyId is required")` ⇒ 400 via `resolveStatus`, NÃO 500. Sozinho não explica 500 — salvo se o caller passou `filter=null` + `pageable` com sort inválido... mas `buildOrderBy` (`DocumentTypeRepository.java:92-112`) tem fallback `t.name ASC`. H1 sozinha insuficiente; manter como contribuinte.
  - H2 — `status` inválido no query (`?status=XXX`): binding de enum `DocumentTypeStatus` falha ⇒ `MethodArgumentTypeMismatch`/`ConversionFailedException` — SEM handler (`grep` confirma: nenhum `MissingServletRequestParameter|MethodArgumentTypeMismatch` no backend) ⇒ catch-all 500 (`GlobalExceptionHandler.java:99-104`). Mesmo padrão do B-004. Se o harness/FE chamou `/filter?status=` com valor fora do enum, é 500 garantido.
  - H3 — `DocumentTypeFilterDTO` com `q`/`status` nulos + `definitionRepository.countByTypeIds(ids)` (`MetadataDefinitionRepository.java:61-74`): lista vazia retorna `Map.of()` (OK); mas se `page.getContent()` contém entidade com `id` null (seed parcial) ⇒ `counts.getOrDefault(null, 0L)` OK... `mapper.toDomain(entity)` com campo null ⇒ NPE ⇒ `catch (Exception)` l.181-183 embrulha em `new BaseException("Error filtering document types", e)` sem status ⇒ 500. Só se houver linha corrompida — improvável em greenfield, verificar via `SELECT` em B2.
  - Camada: BE `web` (binding sem handler, H2) + `impl/service` (embrulho genérico sem status, H3) + contexto (B-003, H1). Controller `DocumentTypeController.filter` (`.../controller/DocumentTypeController.java:85-100`) e JPQL `findByCompany` (`DocumentTypeRepository.java:47-81`) estão sãos por inspeção.
- **Solução proposta (B2):** (1) reproduzir primeiro com tenant real (pós B-003): `GET /internal/types/filter`, `?status=ACTIVE`, `?status=XXX`, sem company no contexto — registrar status+payload de cada um; (2) os mesmos handlers de binding do B-004 fecham H2 de graça (fazer junto); (3) se H3 se confirmar (linha corrompida), corrigir seed/migration, NÃO mascarar com try-catch; (4) nunca embrulhar `BaseException` em `BaseException` genérico nos paths de leitura (padrão já apontado em `document-harness/TASKS.md` BUG-006/007 para `document` — mesmo anti-pattern aqui em l.181-183).
- **Arquivos:** `DocumentTypeController.java:85-100`; `DocumentTypeServiceImpl.java:161-184,327-333`; `DocumentTypeRepository.java:47-112`; `MetadataDefinitionRepository.java:60-74`; `GlobalExceptionHandler.java:94-125`; `DocumentTypeFilterDTO.java`; `DocumentTypeControllerIT.java` (estender).
- **Testes necessários:** IT: `GET /filter` com tenant válido ⇒ 200; `?status=XXX` ⇒ 400 (nunca 500, pós handlers B-004); sem company no contexto ⇒ 400 `companyId is required` (nunca 500); `size=500` ⇒ clamp 100 (padrão `cap`, l.322-325). Unit service: `filter` com `repository` lançando `RuntimeException` — documentar status atual (500 com `errorCode` interno) vs desejado; não mudar sem decisão.
- **Riscos:** baixo-médio. Handlers de binding são globais (mesmo cuidado do B-004). Auditar outros `new BaseException("Error ...")` no módulo `metadata` para não mascarar 4xx (mesmo débito transversal de `document-harness/TASKS.md` "Riscos transversais").

---

## Checklist B2 (portão HITL — perguntar ao usuário antes de implementar)

- [ ] B-003 decisão A/B registrada (sugerido: A — seed tenant demo, sem mudar `CompanySpecification`)
- [ ] B-004 handlers de binding (`MissingServletRequestParameter`, `MethodArgumentTypeMismatch`) + `file required=false` + validação parent antes do stream — sem-parent ⇒ 422, nunca 500
- [ ] B-004 caso "doc com parent 500" esclarecido (`documentTypeId` obrigatório?) com IT dedicado
- [ ] B-005 reproduzido com tenant real (4 casos) + causa marcada H1/H2/H3 + `?status=XXX` ⇒ 400
- [ ] H3 passos 7/8 refeitos + passo 5 anti-ciclo com ciclo real (Pasta B → Sub A1 → Pasta B ⇒ 422 `CYCLIC_MOVE`) + passo 12 via UI
- [ ] `mvn test` + ITs dos módulos tocados verdes antes de declarar B2 done

## Riscos transversais

- Handlers de binding ausentes (`MissingServletRequestParameter`, `MethodArgumentTypeMismatch`, `ConversionFailed`) afetam TODOS os controllers — B-004/B-005 são duas faces do mesmo buraco (o `document-harness` BUG-005 já cobriu `MissingServletRequestPart`; falta o resto).
- Anti-pattern `new BaseException("Error ...", e)` sem status (default 500) em `DocumentServiceImpl.create`, `DocumentTypeServiceImpl.filter` e `FolderServiceImpl.*` — mascara 4xx de domínio; auditar módulo a módulo, nunca em batch único.
- `java.io.tmpdir/atlas-storage` volátil (lição de `document-harness` BUG-006) — B2 deve usar `@TempDir`/base isolada nos novos ITs, nunca o disco do harness.
- B-003/B-005 entrelaçados: sem tenant real não há reprodução fiel do types 500 — não declarar B-005 "não reproduzido" sem antes resolver B-003.

## Pronto para B2?

- **SIM para B-003 e B-004** — causa isolada a arquivo:linha, solução concreta, testes listados. B-004 pede decisão menor (mensagem do "sem file") mas não bloqueia o início.
- **PARCIAL para B-005** — hipóteses ordenadas H1<H2<H3 com plano de reprodução, mas causa exata depende de tenant real (pós B-003) + payload que o REPORT não registrou. B2 deve reproduzir antes de codificar (portão R1/R3 do workflow-rules).
