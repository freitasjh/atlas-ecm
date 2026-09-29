# TASKS — Bugfix B1 Análise: document-management harness (7 bugs)

> Fase: BugAnalysis (B1) — SOMENTE análise. Nenhum fix aplicado. Nenhum commit. Nenhuma porta aberta.
> Evidências base: `brain regras/projetos/atlas-ecm/document-harness/2026-09-10` (H1 PASS: BE 94 unit OK, FE 302 OK; H3 passos 1-12; screenshots `.spec/backend/document-management/harness/step-{1,2,3,4,5}-{1280,375}.png`).
> Tela já confirmada pelo harness QA (R1): reusar evidências abaixo — NÃO re-subir :8080/:5173 nesta fase.

## Prioridade de B2

- **P1 (antes):** BUG-003, BUG-005, BUG-006 — bloqueiam fluxo / retornam 500 em contrato.
- **P2 (depois):** BUG-001, BUG-002 (regressão pin — já fixados no setup, só blindar), BUG-004.
- **P3 (por último):** BUG-007 (depende do mapeamento de erro de BUG-006).

---

## BUG-001 — Noop bean name conflict (setup, já fixado — blindar)

- **Bug:** backend não subia — `NoSuchBeanDefinition`/`ConflictingBeanDefinitionException`: duas classes com mesmo simple name `NoopDomainEventPublisher` geravam bean `noopDomainEventPublisher` duplicado.
- **Causa raiz:**
  - `backend/metadata/impl/.../events/NoopDomainEventPublisher.java:8` — `@Component("metadataNoopDomainEventPublisher")` (fix aplicado no setup; antes era `@Component` puro).
  - `backend/organization/impl/.../events/NoopDomainEventPublisher.java:8` — `@Component("organizationNoopDomainEventPublisher")` (idem).
  - Camada: `impl/events` (infra wiring) nos módulos `metadata` e `organization`. Spring deriva bean name do simple name — colisão cross-módulo no monolito.
  - Nota: `backend/document/impl/.../events/NoopDocumentEventPublisher.java:8-9` tem simple name distinto (`NoopDocumentEventPublisher`), fora da colisão.
- **Solução proposta (B2):** NÃO recodificar; apenas teste de regressão — asserts de contexto carregam com ambos os beans nomeados + teste que falha se `@Component` voltar a ser anônimo. Opcional: renomear classes para `MetadataNoopPublisher`/`OrganizationNoopPublisher` (preferência: manter `@Component("...")` explícito, menor diff).
- **Arquivos:** os 2 `NoopDomainEventPublisher.java` acima (leitura); novo teste de wiring/regressão (a criar em B2).
- **Testes necessários:** unit: nenhum (wiring); integração: boot-context carrega `metadata+organization` sem conflito; mutação: remover nome explícito → contexto deve falhar.
- **Riscos:** baixo. Renomear classe toca imports de `DomainEventPublisher` consumers — checar via `grep NoopDomainEventPublisher`.

## BUG-002 — Storage ctor ambíguo (setup, já fixado — blindar)

- **Bug:** backend não subia — Spring não resolvia `LocalFileSystemContentStorage` (2 construtores, nenhum marcado).
- **Causa raiz:**
  - `backend/document/impl/.../infra/storage/LocalFileSystemContentStorage.java:30-38` — ctor público `@Value("${atlas.storage.local-path...}")` + ctor package-private `Path` (teste). Sem `@Autowired` o container marcava ambiguidade. Fix setup: `@Autowired` no ctor `@Value` (linha 30).
  - Camada: `impl/infra/storage`, módulo `document`.
- **Solução proposta (B2):** NÃO recodificar; teste de regressão — contexto resolve `ContentStorage` com 2 ctores presentes; documentar padrão "2+ ctores ⇒ `@Autowired` no ctor primário".
- **Arquivos:** `LocalFileSystemContentStorage.java` (leitura); novo teste wiring (B2).
- **Testes necessários:** unit existente cobre `store/load` via ctor `Path`; integração: boot-context instancia bean real.
- **Riscos:** baixo. Não mudar visibilidade do ctor de teste.

## BUG-003 (P1) — FE types URL ≠ BE types URL

- **Bug (tela, H3 passo 2):** página Types exibe "Não foi possível carregar os tipos." — request FE 404.
- **Causa raiz:**
  - FE: `frontend/src/modules/types/service/documentTypeService.ts:35` — `endpoint = '/internal/document-types'`.
  - BE: `backend/metadata/web/internal/.../controller/DocumentTypeController.java:51` — `@RequestMapping("/internal/types")` (ITs confirmam: `DocumentTypeControllerIT.java:144,206` usam `/internal/types`).
  - Camada: FE `service` vs BE `web/internal`. Contrato divergiu; nenhum teste capturou (FE spec mocka URL errada junto).
- **Solução proposta (B2):** alinhar FE ao BE (`/internal/types`) — 1 linha + corrigir `documentTypeService.spec.ts` e `useDocumentTypeStore.spec.ts` se espelham a URL errada. Alternativa (rejeitada): mudar BE — quebraria ITs + API já usada no harness via API direta. Decisão: FE muda.
- **Arquivos:** `frontend/src/modules/types/service/documentTypeService.ts:35`; specs do módulo `types` (verificar `service/documentTypeService.spec.ts`, `store/useDocumentTypeStore.spec.ts`).
- **Testes necessários:** FE Vitest: `filter/findById/create/update/remove` assertam path `/internal/types/...`; IT BE já cobre `/internal/types/filter` (manter). Harness H3 passo 2 refeito via UI.
- **Riscos:** baixo-médio. Buscar outros usos da string `document-types` no FE (`grep`) — `documentService.newVersion` usa `/internal/documents/{id}/versions` (correto, não tocar).

## BUG-004 (P2) — Detail mostra "Sem metadados"

- **Bug (tela, H3 passo 5):** detail exibe título/status/versão/botões, mas metadados sempre "Sem metadados" mesmo com `metadataJson` enviado no upload.
- **Causa raiz (BE projeta fora, FE lê vazio):**
  - Domínio `Document` (`backend/document/api/.../domain/Document.java:9-23`) NÃO tem campo metadata — metadados vivem em `DocumentVersion.metadataJson` (`DocumentVersion.java:19`, populado em `DocumentVersionServiceImpl.java:280` / `DocumentServiceImpl.java:338`).
  - `DocumentWebMapper.toResponseDTO(Document)` (`backend/document/web/internal/.../mapper/DocumentWebMapper.java:49-64`) nunca copia metadata; `DocumentResponseDTO` (`.../dto/DocumentResponseDTO.java:6-18`) nem tem campo metadata.
  - `DocumentControllerV1.findById` (`.../controller/DocumentControllerV1.java:127-129`) retorna DTO sem versão corrente; `filter` (l.115) idem.
  - `VersionResponseDTO` (`.../dto/VersionResponseDTO.java:6-16`) também não expõe `metadataJson` — drawer de versões não tem como exibir.
  - FE `DocumentDetailView.vue:34` lê `currentDoc.metadata` via `metadataTop3` (`model/document.ts:140-146`) — BE nunca envia `metadata` ⇒ `[]` ⇒ `noMetadata`.
  - Camada: BE `api/domain` (ausência) + `web` (DTO/mapper) + FE `model/store` (contrato órfão).
- **Solução proposta (B2):** expor metadata da versão corrente no `GET /internal/documents/{id}` e em `GET .../versions/{v}`: adicionar `metadataJson` (ou `metadata` parseado) a `DocumentResponseDTO` + `VersionResponseDTO`, preencher em `DocumentWebMapper` via `versionService.findVersion(id, currentVersion)`; FE mapear `metadata` no `normalizeDocumentPage`/store. Decisão de formato (string JSON vs objeto) fica para B2 — sugerido: objeto `metadata` + manter `metadataJson` interno. Validar contra `DocumentTypeValidator`/`typeValidator.validate` para chaves.
- **Arquivos:** `DocumentResponseDTO.java`, `VersionResponseDTO.java`, `DocumentWebMapper.java`, `DocumentControllerV1.java:118-129`, `DocumentDetailView.vue:34,170-178`, `model/document.ts`, `store/useDocumentStore.ts:44-55`, `service/documentService.ts:63-70`.
- **Testes necessários:** unit mapper (DTO carrega metadata da versão); IT `GET /{id}` após create com `metadataJson` ⇒ response contém metadata; FE spec `DocumentDetailView` renderiza entries (não "Sem metadados").
- **Riscos:** médio. `findById` passa a fazer 2ª query (versão) — paginação `filter` NÃO deve replicar (N+1); só detail. Sanitizar chaves/valores (XSS via `{{ }}` é escaped, mas não usar `v-html`).

## BUG-005 (P1) — POST versions sem file ⇒ 500

- **Bug (tela/API, H3 passo 6):** `POST /internal/documents/{id}/versions` só com `metadataJson` (sem `file`) retorna 500; esperado: nova versão metadata-only (201) ou no mínimo 400 validado.
- **Causa raiz:**
  - `DocumentVersionControllerV1.createVersion` (`.../controller/DocumentVersionControllerV1.java:63-66`) declara `@RequestParam("file") MultipartFile file` (required). Sem parte `file` ⇒ `MissingServletRequestPartException` antes do service ⇒ `GlobalExceptionHandler.handleUnexpected` (`security/impl/.../advice/GlobalExceptionHandler.java:94-99`) ⇒ 500.
  - O guard de domínio (`DocumentVersionServiceImpl.java:92-94` `content == null` ⇒ `DomainException` ⇒ 400 via `resolveStatus` l.116-118) nunca é alcançado.
  - Camada: BE `web` (binding) mascarando regra de `impl/service`.
- **Solução proposta (B2):** decisão de produto pendente — (A) suportar metadata-only: `required=false`, quando `file==null` clonar `storageKey/hash` da versão corrente em nova versão com novo `metadataJson` (reuso de `restore` l.178-223 como referência); (B) rejeitar com 400: `required=false` + `DomainException("File content is required")` explícito + handler `MissingServletRequestPartException ⇒ 400`. Sugerido: (A) se SPEC D7 prevê "metadata-only v2" (harness passo 6 chama de fluxo esperado); senão (B). Em ambos, adicionar `@ExceptionHandler(MissingServletRequestPartException)` no controller ou no `GlobalExceptionHandler` ⇒ 400, nunca 500.
- **Arquivos:** `DocumentVersionControllerV1.java:63-74`, `DocumentVersionServiceImpl.java:80-139`, `GlobalExceptionHandler.java:70-99`, IT `DocumentVersionControllerIT.java` (estender).
- **Testes necessários:** unit service: `content null ⇒ DomainException`; IT: `POST versions` sem `file` ⇒ 201 (opção A) ou 400 (opção B), NUNCA 500; IT com `file` mantém 201.
- **Riscos:** médio. Opção A cria versão com mesmo `contentHash` — checar `incrementRefCount` (como em `restore:190`) e validação `typeValidator.validate` + `ARCHIVED` guard antes de clonar. Rate-limit (`rateLimiter.check` l.96) mantido.

## BUG-006 (P1) — Download 500, sem ETag/304

- **Bug (API, H3 passo 9):** `GET /internal/documents/{id}/content` retorna 500; sem header `ETag`; 304 não observado.
- **Causa raiz (cadeia do 500 engole o ETag):**
  - Código atual calcula ETag do meta e trata `If-None-Match` (`DocumentControllerV1.java:186-211`), mas `openContent` (`DocumentVersionServiceImpl.java:226-253`) chama `storage.load` que lança `StorageInconsistentException` com `HttpStatus.INTERNAL_SERVER_ERROR` fixo (`StorageInconsistentException.java:13-19`) quando o arquivo sumiu do disco (base `java.io.tmpdir/atlas-storage` — `LocalFileSystemContentStorage.java:31-32` — é volátil entre restarts/wipe ⇒ passo 9 roda após recriações).
  - `openContent:249-252` embrulha qualquer `Exception` inesperada em `new BaseException("Error opening content", e)` — ctor `BaseException(message, cause)` (`BaseException.java:35-37`) deixa `httpStatus=null` ⇒ `resolveStatus` cai em 500. Headers ETag/Cache-Control montados depois nunca chegam ao client.
  - Possível NPE adicional: `meta.getContentHash()` null ⇒ `etag="\"null\""` (l.192) — checar.
  - Camada: BE `impl/service` (tradução de erro) + `api/exception` (status fixo) + `web` (ordem: ETag calculado mas stream aberto depois — correto, porém sem fallback 404).
- **Solução proposta (B2):** traduzir "conteúdo ausente" para 404 com `errorCode` próprio em vez de 500: `openContent`/`resolveVersionMeta` capturam `StorageInconsistentException` de `load` ⇒ lançam `DocumentNotFoundException("CONTENT_MISSING...")` (404 via `ObjectNotFoundException`, `GlobalExceptionHandler.java:113-115`); NUNCA embrulhar `BaseException` em `BaseException` genérico — rethrow direto (padrão já usado l.247-248, estender ao `download`). Adicionar teste com disco vazio (apagar arquivo após create) ⇒ `GET /content` ⇒ 404 + `ETag` presente no erro? Não — 404 sem body binário. Caminho feliz mantém `ETag` + `Cache-Control: private, no-store` + 304 (já implementado l.194-199 — cobrir com teste `If-None-Match` ⇒ 304).
- **Arquivos:** `DocumentControllerV1.java:186-243`, `DocumentVersionServiceImpl.java:226-253`, `StorageInconsistentException.java`, `BaseException.java:35-37`, `GlobalExceptionHandler.java:109-120`.
- **Testes necessários:** unit service: `storage.load` throw ⇒ `DocumentNotFoundException` (não 500); IT: create ⇒ deletar arquivo do `basePath` ⇒ `GET /content` ⇒ 404; IT: `GET /content` ⇒ 200 com `ETag`; `GET` com `If-None-Match: <etag>` ⇒ 304.
- **Riscos:** médio. Distinguir "doc deletado" (BUG-007) de "arquivo órfão" — mensagens distintas (`DOCUMENT_NOT_FOUND` vs `CONTENT_MISSING`). Não vazar `storageKey`/path absoluto no payload (segurança: path traversal já guardado em `resolve` l.103-113 — manter).

## BUG-007 (P3) — Download pós-delete ⇒ 500, esperado 404

- **Bug (API, H3 passo 11):** delete `204` OK, filter vazio OK, mas `GET /content` do doc deletado ⇒ 500 em vez de 404.
- **Causa raiz (mesma família do BUG-006):**
  - Rota feliz deveria ser `resolveVersionMeta` (`DocumentControllerV1.java:234-243`) ⇒ `findVersion`/`findById` ⇒ `loadActive` (`DocumentVersionServiceImpl.java:255-269` / `DocumentServiceImpl.java:290-306`) ⇒ `DocumentNotFoundException extends ObjectNotFoundException` (`DocumentNotFoundException.java:7`) ⇒ 404 via `GlobalExceptionHandler.java:113-115`.
  - 500 observado indica que o fluxo caiu no `catch (Exception)` genérico: `openContent:249-252` ou `findVersion:170-173` embrulham em `new BaseException("Error ...", e)` com `httpStatus=null` ⇒ 500 — ex.: `meta.getContentHash()` null após delete, ou `storage.load` 500 (BUG-006) alcançado porque `loadActive` não barrou (checar ordem: `resolveVersionMeta` com `?version=` chama `findVersion` que faz `loadActive` primeiro — OK; sem `?version=` chama `documentService.findById` — OK; então o 500 veio do embrulho genérico ou do storage).
  - Camada: BE `web` + `impl/service` (tradução de erro), módulo `document`.
- **Solução proposta (B2):** após BUG-006: garantir short-circuit 404 antes de tocar storage (já existe — validar com teste) + remover embrulho `new BaseException(...)` nos paths de leitura (`findVersion`, `openContent`, `resolveVersionMeta`): rethrow `BaseException` direto, `Exception` inesperada ⇒ log + `DocumentNotFoundException` quando `deletedAt != null`, senão 500 com `errorCode` interno (nunca stack). Depende de BUG-006 — fazer em sequência.
- **Arquivos:** mesmos do BUG-006 + `DocumentServiceImpl.java:290-306`.
- **Testes necessários:** IT: create ⇒ delete (sem force, DRAFT) ⇒ `GET /content` ⇒ 404; com `?version=1` ⇒ 404; doc ativo ⇒ 200 (controle). Unit: `loadActive` com `deletedAt` ⇒ `DocumentNotFoundException`.
- **Riscos:** baixo (pós BUG-006). Atenção `isPlatformAdmin` bypass (`DocumentVersionServiceImpl.java:259-266`): mantém checagem `deletedAt` — não relaxar.

---

## Checklist B2 (portão HITL)

- [ ] BUG-003 FE URL alinhada + specs FE verdes
- [ ] BUG-005 decisão A/B registrada + sem-file nunca 500
- [ ] BUG-006 storage-missing ⇒ 404 + ETag/304 com IT
- [ ] BUG-004 metadata no detail + spec FE verde
- [ ] BUG-007 download pós-delete ⇒ 404
- [ ] BUG-001/002 testes de regressão wiring verdes
- [ ] `mvn test` + `npm run test:run` verdes antes de declarar B2 done

## Riscos transversais

- `BaseException(String, Throwable)` sem status (500 por default) — auditar outros `new BaseException("Error ...")` no módulo `document` para não mascarar 4xx.
- `java.io.tmpdir` como storage em dev/harness — testes de BUG-006 devem usar `@TempDir`/base isolada, nunca o disco real do harness.
- Metadata em `filter` (lista) — FORA de escopo: só detail/versions para evitar N+1.
