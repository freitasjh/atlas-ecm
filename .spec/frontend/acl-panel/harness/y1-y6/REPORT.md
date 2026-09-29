# Harness B7.3 — revisão Y1–Y6 (2026-09-26)

Escopo: correções de frontend da review B7.3 (Y1–Y6 + endurecimento de `subjectType`).
Sem backend, sem migration, sem SPEC/PLAN/TASKS, sem B8.

## Ambiente

| Item | Valor |
|---|---|
| Backend | `./mvnw spring-boot:run -pl bootstrap` → :8080, Flyway 24/24 clean |
| Frontend | `npm run dev` (Vite) → :5173, proxy `/api` |
| Empresa | `Harness Y1Y6` (slug `harness-y1y6`, CNPJ 21.080.756/0015-63) criada pelo wizard público (H3 re-cadastro) |
| Admin | `harness.y1y6@example.invalid` / `Harness@2026x` (COMPANY_ADMIN do tenant) |
| Alvo ACL | pasta `Y1Y6 Alvos` `af207cde-f846-4e86-ba35-78dfd68db1f9` |
| Browser | Chrome 154 via Chrome DevTools MCP, 1280x800 e 375x800 (mobile+touch) |
| Screenshots | `.spec/frontend/acl-panel/harness/y1-y6/*.png` (9) |

## Evidências por item

| Item | Cenário exercitado | Resultado | Evidência |
|---|---|---|---|
| **Y1** live region | save (EVERYONE), remove, herança, falha de load, exposição pública | `aria-live=polite` + `sr-only` dentro do painel; textos traduzidos anunciados; nenhum toast host novo global | `01`, `03`, `06`; `useToast` só consumido, `ToastHost` não criado |
| **Y2** duplicado | adicionar permissão para sujeito já existente | erro **inline no form** + banner + live region; **nenhum PUT** na rede | `02-y2-duplicate-inline.png`; network sem `/permissions` PUT |
| **Y3** snapshot | PUT interceptado com `503 ACL_SNAPSHOT_CHANGED` (fault injetado no XHR) | banner `acl.errors.snapshotConflict` + **refetch** GET + `aria-busy=false` | `05-y3-snapshot-503.png`; calls: `fake-503` → `GET .../permissions` |
| **Y4** reabrir | fechar e reabrir o mesmo recurso | novo GET a cada `open===true`; lista e veredito de gestão recarregados; **um** GET por abertura | `06`; `window.__aclLog` = 1 entrada por abertura |
| **Y5** indeterminado | trava de escrita com grant sem nível | recusa local, banner + toast `acl.errors.indeterminateLevel`, sem request | coberto por teste unitário (`useAclPanel.spec.ts`) — sem dado real com nível indeterminado no banco |
| **Y6** EVERYONE | editar grant EVERYONE (READ → MANAGE) | inicia **desmarcado**, aviso + "confirme…" visíveis, `Salvar` desabilitado até o check explícito | `04-y6-everyone-edit-unconfirmed.png` |
| **7** subjectType | modelo (payload com `subjectType` inválido) | `null` + `visible=false`; nunca EVERYONE; `toInputs()` recusa o replace | `acl.spec.ts` — 3 describes novos |
| **8** invariantes | payload canônico, code-first, 404 anti-oracle, i18n | PUT observed: `{idempotencyKey, grants:[{subjectType,subjectUserId,subjectGroupId,permissions}], confirmPublicExposure}` — sem `level`; 404 → `acl.errors.noAccess`; zero literal novo | request body reqid=635 |

## Rede e console

- XHR/fetch: todos `200`; único `503` foi o fault injetado (tratado, sem retry loop).
- Zero `/api/api/`, zero payload duplicado, `Idempotency-Key` presente no DELETE.
- Console: **0 erros, 0 warnings** na sessão inteira (verificado em 1280 e 375).

## 375x800 (mobile + touch)

- `08-375-panel-open.png`: painel ocupa 375px, tabela com scroll, rodapé "Fechar" alcançável.
- `09-375-grant-modal-everyone.png`: aviso EVERYONE + checkbox + "Confirme o aviso…" visíveis; `Salvar permissão` desabilitado; corpo com scroll (`scrollHeight > clientHeight`), botão dentro da viewport.
- Medido: `saveVisible=true`, `saveDisabled=true` antes da confirmação.

## Suite

- `npm run test:run` → **636 testes / 91 arquivos, 0 falhas** (ACL: 145).
- `npm run build` (`vue-tsc --noEmit` + `vite build`) → **0 erros**.
- Lint: **indisponível** (débito pré-existente, registrado).

## Achados não corrigidos (fora do escopo Y1–Y6)

1. **Banner EVERYONE some ao reabrir** — `GET /permissions` responde `warnings: []`; só a mutação
   devolve `EVERYONE_PUBLIC_EXPOSURE`. A linha EVERYONE continua marcada ("Permissão válida para
   toda a empresa"). Contrato do backend, não do painel → P2 para o orchestrator.
2. **Lockout de login é in-memory** — tentativas erradas de harness deixarem `harness.b73` em 423 até
   o restart do backend. Comportamento esperado (fail-closed), anotado para quem for reutilizar a conta.
3. **Lista do Drive não refresca após criar pasta** (pré-existente, fora do escopo ACL): o item só
   aparece após reload da página.

## Encerramento

- Processos :8080 e :5173 encerrados; portas livres.
- Nenhuma migration aplicada; nenhum DDL/DML direto — apenas o wizard público (UI) e o backend.
