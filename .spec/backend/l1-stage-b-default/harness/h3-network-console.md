# H3 — Network / Console (Chrome DevTools MCP, Chrome real)

> Sessão única (pageId 2) contra o frontend Vite em `http://127.0.0.1:5173`
> (proxy `/api` → backend `http://127.0.0.1:8080`).
> Fonte: `list_network_requests` / `list_console_messages` do MCP `chrome-devtools`
> (repositório do harness; `harness.config.json` → `mcp.required = ["chrome-devtools"]`).
> Gerado em 2026-10-22.

## FASE 1 — default B (produto): login → criar pasta na RAIZ → subir documento

### Requests (xhr/fetch)

| reqid | requisição | status |
|---|---|---|
| 43 | POST /api/internal/auth/login | 200 |
| 46 | GET  /api/internal/companies/6cb27d56-… | 200 |
| 86 | GET  /api/internal/types/filter?page=0&size=100 | 200 |
| 87 | GET  /api/internal/folders/tree?depth=1 | 200 |
| **88** | **POST /api/internal/folders** (member, `{"name":"H3-Membro-Pasta-1010","parentId":null}`) | **201** |
| 89 | GET  /api/internal/folders/tree?depth=2 | 200 |
| 90 | GET  /api/internal/folders/tree?depth=1 | 200 |
| 91 | GET  /api/internal/folders/857e1e56-… | 200 |
| 92 | GET  /api/internal/folders/857e1e56-…/breadcrumb | 200 |
| 93 | GET  /api/internal/folders/857e1e56-…/children?page=0&size=100 | 200 |
| 94 | GET  /api/internal/folders/857e1e56-…/documents?page=0&size=100 | 200 |
| **95** | **POST /api/internal/documents** (multipart: title, parentFolderId, file PDF) | **201** |
| 96 | GET  /api/internal/documents/filter?page=0&size=20 | 200 |
| 97-100 | folder / breadcrumb / children / documents (releitura) | 200 |

**Total FASE 1: 17 xhr/fetch — 15×200, 2×201, ZERO 4xx, ZERO 5xx.**
Primeiro load da página (42 requests, incluindo módulos Vite e fontes do Google Fonts):
**todos 200**, nenhum 4xx/5xx.

### Console (FASE 1)

```
msgid=1 [debug] [vite] connecting...
msgid=2 [debug] [vite] connected.
msgid=3 [issue] A form field element should have an id or name attribute (count: 1)
```

- **ZERO `[ERROR]` e ZERO `[WARN]` da aplicação.**
- `msgid=3` é dica do próprio DevTools (Issue panel) sobre um campo de formulário sem
  `id`/`name` — aparece em **todas** as telas (login e Drive), não é erro de aplicação.
- Os únicos `[debug]` são do cliente HMR do Vite.

## FASE 2 — rollback `ATLAS_ACL_L1_STAGE=A` (ADR-001 §2-e)

Boot log do backend (arquivo `backend-boot-stageA-rollback.log`):

```
INFO … PermissionCatalog : ACL L1 stage resolved: property=atlas.acl.l1.stage stage=A
```

| reqid | requisição | status |
|---|---|---|
| 302 | POST /api/internal/auth/login | 200 |
| 343 | GET  /api/internal/types/filter | 200 |
| 344 | GET  /api/internal/folders/tree?depth=1 | 200 |
| 345 | GET  /api/internal/companies/6cb27d56-… | 200 |
| **346** | **POST /api/internal/folders** (mesmo member, `{"name":"H3-Membro-Pasta-STAGE-A-1015","parentId":null}`) | **403** |

Body da resposta 403 (extraído com `get_network_request`):

```json
{"message":"Forbidden: authentication required","status":403}
```

Claims do JWT usado na requisição (do header `authorization`):

```json
{"sub":"18d42513-…","company_id":"6cb27d56-…","roles":["COMPANY_MEMBER"],"mcp":false,"alg":"RS256"}
```

**Total FASE 2: 5 xhr/fetch — 4×200, 1×403 (esperado: é a prova do estágio restritivo), ZERO 5xx.**

### Console (FASE 2)

```
msgid=9  [debug] [vite] connecting...
msgid=10 [debug] [vite] connected.
msgid=11 [issue] A form field element should have an id or name attribute (count: 1)
msgid=12 [error] Failed to load resource: the server responded with a status of 403 (Forbidden)
msgid=13 [warn] [intlify] Not found 'folders.errors.Forbidden: authentication required' key in 'pt' locale messages.
```

- `msgid=12` é a linha de rede do próprio browser para o 403 esperado (não é erro de aplicação).
- **`msgid=13` é ACHADO P2 (ver REPORT.md §H4):** a chave i18n `folders.errors.Forbidden` **não
  existe** em `pt-BR.ts`; a tela mostra literalmente
  `folders.errors.Forbidden: authentication required` (screenshot `qa-h3-05-…png`).
  Só aparece no caminho de rollback (403); no default B o membro não toma 403 ao criar pasta.

## FASE 3 — volta ao default B (mesmo artefato, sem deploy de código)

Boot log (`backend-boot-stageB-default.log`):

```
INFO … PermissionCatalog : ACL L1 stage resolved: property=atlas.acl.l1.stage stage=B
```

| reqid | requisição | status |
|---|---|---|
| 385 | GET  /api/internal/users/me | **401** (token do processo anterior — chave RSA efêmera por boot) |
| 425 | GET  /api/internal/types/filter | **401** (idem) |
| 426 | GET  /api/internal/folders/tree?depth=1 | **401** (idem) |
| 429 | POST /api/internal/auth/login (re-login) | 200 |
| 431-433 | types / folders tree / companies | 200 |
| **434** | **POST /api/internal/folders** (member, `H3-Membro-Pasta-STAGE-B-1018`) | **201** |
| 435-436 | folders tree depth=2 / depth=1 | 200 |

**Total FASE 3: 10 xhr/fetch — 3×401 (esperados: reinício invalida o token emitido pelo processo
anterior, porque a chave RSA é efêmera — `application.properties:14-17` + `JwtProvider`), 6×200,
1×201, ZERO 5xx.** O app se recupera sozinho: 401 → redireciona para `/login?redirect=/drive`.

### Console (FASE 3)

```
msgid=14 [debug] [vite] connecting...
msgid=15 [debug] [vite] connected.
msgid=16 [error] Failed to load resource: the server responded with a status of 401 (Unauthorized) [3 times]
msgid=19 [issue] A form field element should have an id or name attribute (count: 1)
```

### FASE 4 — rate limit do caminho do membro (H4 / negócio)

`POST /internal/folders` em rajada com token de membro: **30×201 e a 31ª ⇒ 429**

```json
{"message":"RATE_LIMIT_EXCEEDED","status":429,"code":"RATE_LIMIT_EXCEEDED"}
```

Na UI (mesmo fluxo): `POST /api/internal/folders [429]` e a mensagem renderizada em pt-BR é
**"Muitas criações em sequência. Aguarde um instante."** — o mapeamento de erro **com `code`**
funciona (chave `folders.errors.RATE_LIMIT_EXCEEDED` existe em `pt-BR.ts`), o que contrasta com o
403 sem `code` (achado P2 acima).

## Resumo de rede

| fase | xhr/fetch | 2xx | 4xx | 5xx | 4xx esperado? |
|---|---|---|---|---|---|
| FASE 1 (default B, valor da onda) | 17 | 17 | 0 | 0 | — |
| FASE 2 (rollback A) | 5 | 4 | 1 | 0 | sim (403 = prova do estágio restritivo) |
| FASE 3 (volta a B) | 10 | 7 | 3 | 0 | sim (401 = token do processo anterior) |
| **total** | **32** | **28** | **4** | **0** | — |

Load inicial da página (42 requests de assets) — todos 200.
**ZERO requisições 5xx em toda a sessão.**
**ZERO rota duplicada** (`/api/api/` não apareceu em nenhuma requisição).
