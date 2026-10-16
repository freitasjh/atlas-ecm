# Lote 5 — H3 focado (UI tocada: breadcrumb/tree displayName)

Re-execução focada do harness de browser porque o Lote 5 alterou superfícies de UI
(`FolderBreadcrumb.vue`, `FolderTreeNodeItem.vue`, `FolderTreeSelect.vue`, `FolderMoveDrawer.vue`).
O defeito G8 encontrado na H3 da P5 era o breadcrumb exibir o nome FÍSICO
`Meus Documentos · <companyUserId>` em vez do `displayName`.

## Ambiente
- backend: `mvnw spring-boot:run -pl bootstrap` em `:8081` (PostgreSQL descartável em `:5434`, DB `atlas_h3`)
- frontend: `vite` dev em `:5176`, proxy `/api` -> `:8081`
- login: `admin@atlas-demo.local` (COMPANY_ADMIN, tenant `atlas-demo`)

## Prova (API) — o payload traz os dois campos
`GET /api/internal/folders/9d345d38-…/breadcrumb` -> 200:
```json
[{"canManage":false,"code":"CUSTOM","depth":1,
  "displayName":"Meus Documentos",
  "name":"Meus Documentos · 2704060c-12f5-45d9-b43d-bd0485d73103",
  "personal":true, ...}]
```
A UI renderizou `Meus Documentos` (o `displayName`) — o sufixo físico `· 2704060c-…` NÃO aparece.

## Passos (Chrome DevTools MCP)
1. home do Drive renderiza; card fixado "Abrir Meus Documentos"                         PASS
2. entrar na área pessoal -> breadcrumb `Raiz > Meus Documentos` (SEM sufixo `· <uuid>`) PASS  (era o defeito)
3. reload da página -> breadcrumb idêntico                                               PASS
4. 375x800 -> breadcrumb responsivo, sem sufixo; rótulo visível "Meus Documentos"        PASS

## Console (navegação corrente, tipos error+warn)
`<no console messages found>` => 0 errors, 0 warnings.
(única mensagem é um `issue` de auditoria do Chrome — "form field sem id/name" — do
input de busca já pré-existente; não é `[ERROR]`/`[WARN]`.)

## Network (navegação corrente, xhr+fetch) — 6 requests, ZERO 4xx/5xx, sem `/api/api/`
- GET /api/internal/users/me                                       200
- GET /api/internal/types/filter?page=0&size=100                   200
- GET /api/internal/folders/{personalId}                           200
- GET /api/internal/folders/{personalId}/breadcrumb                200
- GET /api/internal/folders/{personalId}/children?page=0&size=100  200
- GET /api/internal/folders/{personalId}/documents?page=0&size=100 200

## Screenshots
- p5-h3-breadcrumb-displayName-1280.png
- p5-h3-breadcrumb-displayName-375.png
