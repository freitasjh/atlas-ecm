# Tech Debts — document-management (Atlas ECM)

> Governança final. Sem src. Origem: harness B4 regressão 7/7 (2026-09-10) + VAL-02. Classificação H2.3 (P1 bloqueia próxima feature do domínio; P2 degrada; P3 cosmético/backlog).

## P1 — Bloqueia / segurança / perda dados

| ID | Débito | Contexto | Ação futura |
|----|--------|----------|-------------|
| TD-DM-P1-01 | Quota por tenant só contador (sem enforcement) | `quota_used_bytes` incrementa mas sem bloqueio/limite por plano | Enforce quota: checar antes upload, 413 + header `X-Quota-*`, teste IT quota-exceeded |
| TD-DM-P1-02 | Swagger/OpenAPI exposto em prod (#12 herdado) | Regra security-standard: swagger restrito/autenticado em prod | Gate `springdoc.api-docs.enabled=false` em prod ou auth; teste boot prod-profile |
| TD-DM-P1-03 | ContentCleanupJob só marca `orphan=true` (sem delete físico) | Conteúdo órfão acumula em FS/S3 indefinidamente | Job físico: delete blob + row após TTL/grace, idempotente, teste IT |
| TD-DM-P1-04 | Backup FS inexistente | `FileSystemContentStorage` sem snapshot/restore documentado | Política backup FS (volume snapshot + restore runbook) ou migrar p/ S3 versionado |

## P2 — Funcionalidade maior adiada

| ID | Débito | Contexto | Ação futura |
|----|--------|----------|-------------|
| TD-DM-P2-01 | Storage adapter real ausente (S3/Drive/MinIO) | `ContentStorage` só FS local; interface pronta p/ adapter | Implementar `S3ContentStorageAdapter` (+MinIO compat) atrás da interface; IT Testcontainers MinIO |
| TD-DM-P2-02 | OCR não implementado | `processing/OCR` fora do escopo; evento `ContentProcessingRequested` sem consumer | Pipeline OCR (Tesseract/AWS Textract) via consumer idempotente + `ocr_text` em metadata/search |
| TD-DM-P2-03 | Solr index/search não implementado | `search` bounded context futuro; busca atual só SQL LIKE | `DocumentIndexer` → Solr (`fq=tenant_id`, sanitize, rows capped) + `SearchPort`; IT Solr Testcontainers |
| TD-DM-P2-04 | Preview PDF inexistente | Download direto sem preview inline | Endpoint preview (PDF inline / thumbnail) + viewer FE (shadcn-vue dialog + pdf.js) |
| TD-DM-P2-05 | Sem `Accept-Ranges` (resume/stream) | Download 200 full-body; arquivos grandes sem resume | Suporte `Range`/`Accept-Ranges: bytes` + 206 partial + teste IT range |

## P3 — Polish frontend / backlog

| ID | Débito | Contexto | Ação futura |
|----|--------|----------|-------------|
| TD-DM-P3-01 | Falta debounce em busca/filtros | Types: search dispara por keystroke | Debounce 300ms (`useDebounce` / vueuse) em `DocumentListView` filtros |
| TD-DM-P3-02 | z-index drawer/dialog conflita | Drawer sob dialog em telas document | Token z-index central (drawer < dialog < toast) em `styles/` |
| TD-DM-P3-03 | Botão fechar usa `✕` literal em vez de lucide | i18n/icons: `lucide-vue-next` obrigatório, `mdi` proibido | Trocar por `<X class="h-4 w-4" />` + aria-label i18n `common.actions.close` |

## Regra H2.3

- P1 (TD-DM-P1-01..04) resolve antes da próxima feature do domínio `document`.
- P2 vira roadmap `.spec/roadmap/document-management/` quando priorizado.
- P3 backlog livre; cada fix com teste (unit `*.spec.ts` / IT) + review zero 🔴.
