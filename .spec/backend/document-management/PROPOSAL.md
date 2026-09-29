# Change Proposal: Document Management MVP

> **ID**: `document-management`
> **Status**: `Under Review`
> **Author**: architect (Principal Engineer)
> **Date**: 2026-09-10
> **Source**: Fase 0 — Architect blueprint + Product RF-01..14/RN-01..09/BDD-01..10/MoSCoW + UX parecer vinculante (delegação SDD Fase 1, sem código src)

---

## 1. Problem Statement

- **Contexto**: Atlas ECM tem `company` (tenant) + `identity` (User/CompanyUser/Role) + `organization` (Groups, proposta), mas nenhum núcleo de conteúdo: sem Document, sem Version, sem Content, sem DocumentType/Metadata. ECM sem gestão documental não é ECM.
- **Impacto atual**: sem MVP documental, impossível armazenar, versionar, baixar ou tipar documentos por tenant; access-control futuro (ACL), workflow e search/OCR não têm entidade âncora. Toda feature ECM downstream bloqueada.
- **Evidência**: Architect blueprint Fase 0 (BCs `document`+`metadata`, invariante DOCUMENT≠VERSION≠CONTENT, adapter `ContentStorage` local, 15 endpoints, ERD com dedup por hash + snapshot de schema); Product Fase 0 (RF-01..14, RN-01..09, BDD-01..10, MoSCoW Must = CRUD+versões+tipos, Won't = OCR/Solr/S3); UX parecer vinculante (DocList, Form dinâmico por tipo, UploadZone, VersionsDrawer, Types admin, Pulse, i18n `documents.*`+`types.*`, a11y AA).

---

## 2. Proposed Solution

**Resumo**: Criar BCs `document` + `metadata` V1 (MVP sem OCR/Solr/S3) com invariante DOCUMENT≠VERSION≠CONTENT, storage local via porta `ContentStorage`, dedup por SHA-256 + snapshot de schema por versão, 15 endpoints RBAC `DOCUMENT_*/TYPE_*`, UI completa espelho UX.

**Abordagem**:
- Dois BCs novos `document/{api,impl,dbupdate,web/internal}` + `metadata/{api,impl,dbupdate,web/internal}` — não estender `company/identity/organization` (ADR DOC-001). Padrão company/identity: `api` puro (zero infra), `impl` JPA + adapter storage local, `dbupdate` Flyway, `web/internal` controllers + DTOs + mappers.
- Modelo: `documents(id, company_id FK, document_type_id FK NULL, title, description, status DRAFT/PUBLISHED/ARCHIVED, current_version_id FK NULL, created_by/at/updated_at)` + `document_versions(id, document_id FK, version_number INT, content_hash SHA-256, size_bytes, mime_type, storage_key, metadata_json JSONB snapshot, created_by/at)` imutável + `contents(content_hash PK, size_bytes, mime_type, storage_key, ref_count)` dedup por tenant + `document_types(id, company_id FK, code UPPER_SNAKE único/tenant imutável, name, schema_json JSONB, status, created_by/at)` (ADR DOC-002/003/004).
- Storage: porta `ContentStorage` em `document/api` (`store/load/delete/exists`); impl V1 `LocalFileSystemContentStorage` em `document/impl/infra/storage` (base path por env, layout `{companyId}/{hash[0..2]}/{hash}`); S3 futuro troca só adapter (ADR DOC-005).
- Versões numeradas 1..N sequenciais por documento (lock otimista + UNIQUE(document_id, version_number)); conteúdo imutável — correção = nova versão; restore = nova versão copiando hash (nunca reescrita, nunca delete físico de versão); download `GET content` com `?version=` default current, `Content-Disposition: attachment`.
- Tipos com `schema_json` (lista fields: key/label/type/required/options); documento carrega `metadata_json` validado contra schema do tipo no momento da escrita + snapshot copiado para cada versão (mudança futura de tipo não reescreve passado).
- Tenant isolation via `CompanyContext` ThreadLocal + Filter (padrão company); todo query escopada `company_id`; cross-tenant → 404 uniforme; `companyId` nunca em DTO/URL — sai do contexto no service.
- RBAC: 15 endpoints com `@HasPermission DOCUMENT_*` (11) + `TYPE_*` (4); STRIDE leve aplicado (ver SPEC §4).
- Eventos `DocumentCreated/VersionCreated/StatusChanged/TypeChanged` modelados como domain events com payload + idempotencyKey, publicados via `DomainEventPublisher` noop/log V1, broker RabbitMQ só fase 2 (ADR DOC-006).
- Frontend espelho SPEC §10 (vinculante UX): DocListView, DocumentFormView dinâmico, UploadZone, VersionsDrawer, Types admin, Pulse, i18n, a11y.

- **Alternativas descartadas e por quê**:
  - BLOB em coluna PostgreSQL — rejeitado: explode TOAST/backup, sem streaming, sem dedup barato; filesystem local V1 + porta abstrai S3 futuro.
  - VERSION como coluna mutável em `documents` — rejeitado: viola DOCUMENT≠VERSION≠CONTENT, perde histórico/auditoria; tabela versão imutável exigida.
  - Dedup global cross-tenant — rejeitado: vaza existência de conteúdo entre tenants (oráculo hash); dedup escopado por `company_id`.
  - Solr/OCR/S3 no MVP — rejeitado (Won't explícito): triplicam superfície infra; fase 2 pluga via `SearchPort/OcrPort/ContentStorage` sem mudar `api/`.
  - Unificar `document`+`metadata` num BC só — rejeitado: coesão distinta (ciclo de vida conteúdo vs catálogo schema); `document/api` depende de `metadata/api` via port `DocumentTypeValidator`, sem `impl→impl`.

---

## 3. Scope

### In Scope
- [ ] Backend `document` 4 módulos: `api` (Document/DocumentVersion/ContentInfo domains, ContentStorage port, DocumentService/VersionService, exceptions, converters), `impl` (entities + repositories AbstractRepository + services + LocalFileSystemContentStorage adapter), `dbupdate` (V{YYYYMMDD}NNN create_document), `web/internal` (DocumentControllerV1 + VersionControllerV1 + DTOs + mappers + `*IT` standalone MockMvc)
- [ ] Backend `metadata` 4 módulos: `api` (DocumentType domain, schema VO, DocumentTypeService + validator port), `impl`, `dbupdate` (V create_metadata), `web/internal` (DocumentTypeControllerV1)
- [ ] RF Must 01..14 (ver SPEC §8): CRUD documento, versões (create/list/get/restore/download), status machine, tipos CRUD + validação schema
- [ ] RN-01..09 enforcement + 10 error codes (inclui 413/415/422)
- [ ] Upload multipart 25 MB cap (413), allowlist mime (415), hash SHA-256 server-side, dedup ref_count
- [ ] Frontend §10: DocListView, DocumentFormView dinâmico, UploadZone, VersionsDrawer, Types admin, i18n `documents.*`+`types.*`, Pulse, a11y AA
- [ ] SchemaAlignmentTest gate + paginação cap 100 clamp
- [ ] Delta Specs (SSoT Product): impacto em `.doc/`/regras

### Out of Scope (Won't MVP → fase 2)
- OCR / extração texto / thumbnails (OcrPort futuro, evento `ContentProcessingRequested` já tipado)
- Solr índice/busca full-text (SearchPort futuro, evento `DocumentIndexed` já tipado; filter V1 = SQL LIKE/paginado)
- S3/MinIO storage real (só adapter local V1; layout de `storage_key` já compatível S3)
- ACL granular por documento / workflow aprovações (consumidores futuros; eventos sem broker V1)
- Bulk upload / versionamento concorrente multi-writer além de lock otimista
- Departments hierarchy, retention/legal-hold, e-signature

---

## 4. Architecture Impact

| Aspecto | Impacto | ADR Necessário? |
|---------|---------|-----------------|
| Backend (módulos afetados) | NOVOS `document/{api,impl,dbupdate,web/internal}` + `metadata/{api,impl,dbupdate,web/internal}`; `bootstrap` agrega 8 + 2 flyway locations | Sim (DOC-001..006) |
| Frontend (componentes/stores) | NOVOS `modules/documents` + `modules/types`: DocListView, DocumentFormView, UploadZone, VersionsDrawer, Types views, stores Pinia, services axios | Sim (DOC-007 §10) |
| Banco de dados (migrations) | 2 migrations: `create_document` (documents + document_versions + contents) + `create_metadata` (document_types); UNIQUEs, CHECKs, índices tenant | Sim (DOC-002..004) |
| Multi-tenancy | row-level `company_id` em 4 tabelas; CompanyContext; cross-tenant 404; dedup escopado tenant | Não (padrão herdado) |
| Segurança / RBAC | 9 permissões novas `DOCUMENT_READ/WRITE/DELETE/PUBLISH/VERSION_RESTORE`, `TYPE_READ/WRITE/DELETE/BLOCK` (catálogo lógico V1); `@HasPermission` nos 15 | Sim (SPEC §3) |
| Eventos (async) | 5 domain events tipados, publisher noop V1, broker fase 2 (RabbitMQ) | Sim (DOC-006) |

---

## 5. Delta Preview

| Documento Alvo | Tipo de Mudança | Seção Afetada |
|----------------|-----------------|---------------|
| `.doc/especificacao-sistema.md` | MODIFIED | §6 SSoT — adicionar document+metadata RF/RN |
| `.doc/arquitetura-backend.md` | MODIFIED | bounded contexts — adicionar document + metadata |
| `.agents/rules/db-migration-flyway.md` | MODIFIED | Ordem das Migrations — linhas document(005)+metadata(006) |
| `AGENTS.md` | MODIFIED | Repo Layout / Estado atual |
| `.agents/rules/security-standard.md` | ADDED | Exemplo A01/API5 DOCUMENT_*/TYPE_* |

---

## 6. Risk Assessment

| Risco | Probabilidade | Impacto | Mitigação |
|-------|---------------|---------|-----------|
| Upload grande estoura disco/memória | Média | Alto | cap 25 MB (413) + streaming `InputStream→file` sem `byte[]` em memória + `spring.servlet.multipart.max-file-size` + teste 413 |
| Race cria versão duplicada (2 uploads concorrentes) | Média | Médio | UNIQUE(document_id,version_number) + retry 1x com reload `MAX(version)+1`; teste concorrência unit |
| Mime spoof (extensão vs conteúdo) | Média | Alto | allowlist por extensão+mime declarado + validação magic-bytes mínima (PDF/PNG/JPEG) em impl; resto 415 |
| Hash oráculo cross-tenant | Baixa | Alto | dedup + contents escopados por `company_id` (PK composta hash+company); nunca 409 por hash alheio |
| JSONB schema drift quebra leitura antiga | Baixa | Médio | snapshot por versão (imutável); validação só na escrita contra schema atual; leitura sem revalidação |
| Scope creep (OCR/Solr no MVP) | Média | Alto | Won't explícito + ports tipados; review barra import `solr/ocr/s3` em `api/` |

---

## 7. Success Criteria

- [ ] Usuário TENANT_ADMIN cria tipo com schema, cria documento com upload, publica, cria v2, restaura v1 como v3, baixa bytes idênticos (fluxo BDD-01..10 verde)
- [ ] 15 endpoints respondem 2xx happy + 400/401/403/404/409/413/415/422 mapeados; cross-tenant sempre 404; `size=500` clampa 100 sem 400
- [ ] `mvn test` unit (service ≥80%, domain ≥90%) + `*IT` 15 endpoints + `SchemaAlignmentTest` verdes; zero `solr/ocr/s3` import em `api/`
- [ ] Frontend: DocList filtra/pagina, Form dinâmico valida por schema, UploadZone drag-drop com progresso, VersionsDrawer restaura, Types admin CRUD, i18n PT-BR sem literal, console/network zero erro
- [ ] Coverage e gates: proposal-gate 11/11 + spec-gate 10/10 antes de PLAN

---

## 8. Completion Metadata

- **Archived on**: —
- **Duration**: —
- **Archive path**: —
- **Files changed**: —
