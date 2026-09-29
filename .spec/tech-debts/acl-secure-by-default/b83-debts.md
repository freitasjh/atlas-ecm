# Débitos técnicos — B8.3 (harness/UX) — `acl-secure-by-default`

> Origem: batch **B8.3**, `qa-engineer`, 2026-09-27. **Somente registro** — nenhuma correção aplicada
> (B8.3 é batch de verificação; o escopo proibia mexer em código de produção/frontend).
> Severidades: **P1** bloqueia · **P2** degrada · **P3** cosmético.
> O P1 achado no harness está em `.spec/bugs/acl-seed-tenant-no-root/TASKS.md` (é bug, não dívida).

---

## P2-01 — `VITE_API_URL` com duplo uso trava o harness contra porta alternativa

**Onde**: `frontend/vite.config.ts:19-27` e `frontend/src/lib/axios.ts:5`

`VITE_API_URL` é lida em **dois** lugares com **significados diferentes**:
1. `vite.config.ts` → `server.proxy['/api'].target` (alvo do proxy de dev);
2. `lib/axios.ts` → `baseURL` do axios (origem das chamadas do browser).

Consequência medida: para apontar o frontend para um backend fora de `:8080` é **preciso** setar a variável,
e aí o axios passa a chamar o backend **direto** (cross-origin) em vez de usar o proxy. Como o backend
**não tem nenhuma configuração de CORS** (`grep -rn 'CorsConfiguration|@CrossOrigin|addCorsMappings' backend --include=*.java`
→ **zero** ocorrências em `main`), o preflight é bloqueado e o login falha com
`Access to XMLHttpRequest at 'http://localhost:8081/internal/auth/login' from origin 'http://localhost:5175'
has been blocked by CORS policy`.

Ou seja: **o frontend só roda contra backend em `:8080` servindo o frontend em `:5173`.** Nesta sessão as
duas portas estavam ocupadas por outro projeto (`~/wsProjeto/hive`), o que bloqueou o H3 pelo caminho
documentado em `harness-continuous.md` H3.3.

**Contorno usado** (somente harness, sem tocar em código): servir o **build de produção** `frontend/dist`
por um servidor Node local em `:5176` que faz reverse-proxy de `/api/*` → `http://localhost:8081/*`
removendo o prefixo `/api` — exatamente o que o proxy do vite faz, sem websocket de HMR.
Scripts: `harness/harness-server.mjs` e `harness/harness-playwright.mjs`.

**Correção candidata** (para o time, não aplicada): separar as variáveis
(`VITE_API_PROXY_TARGET` para o proxy do vite, `VITE_API_URL` só como baseURL) **ou** passar a usar
`baseURL: '/api'` fixo e configurar o alvo do proxy por `server.proxy` apenas. Avaliar também se o
backend deve passar a declarar CORS explícito (allowlist de origens) para o cenário de frontend
servido em origem própria.

**Por que P2 e não P1**: Em topo de 8080/5173 livres o fluxo funciona; o problema é de ergonomia de
dev/harness e de portabilidade, não de produto.

---

## P2-02 — `POST /internal/auth/logout` responde 401 e polui o console a cada logout

**Evidência**: `network/network-log.json` → `401 POST /api/internal/auth/logout`;
`console/console-log.json` → `Failed to load resource: 401 (Unauthorized)`.

O frontend chama `logout` no botão "Sair" mesmo com JWT stateless (sem sessão no servidor para invalidar).
O 401 é **correto** do ponto de vista do backend, mas: (a) a chamada é inútil, (b) cada logout produz um
erro de console — o que quebra o critério de "console zero error" de qualquer futuro harness de smoke.

**Correção candidata**: ou o backend passa a aceitar `POST /logout` idempotente (204 mesmo sem sessão),
ou o frontend para de chamar o endpoint em logout puramente local. Decisão de produto/arquitetura.

---

## P2-03 — Sem locale switcher: `en-US` é inalcançável pela UI

**Evidência**: `grep -rnE 'i18n\.global\.locale|setLocale|useLocale|LocaleSwitch' frontend/src`
(fora de `.spec.ts`) → **zero** ocorrências. `frontend/src/i18n/index.ts` fixa `locale: 'pt-BR'`
com `fallbackLocale: 'pt-BR'`.

O `frontend-coding-standards.md` exige i18n com **default pt-BR** (cumprido) e mantém `en-US` como
second locale (arquivo existe e está completo), mas **não há controle de troca na UI**. Consequência:
o passo "trocar locale e conferir" do MT-B8.3-04 é **impossível de executar na UI** — declarado como
pendência, não como falha.

**O que foi verificado no lugar**: paridade de chaves por build com esbuild —
**pt-BR = 672 chaves, en-US = 672 chaves, 0 órfãs em ambos os lados** (artefato em `REPORT.md`).
Então a tradução está pronta; falta o seletor.

**Correção candidata**: componente de troca de locale no `DefaultLayout` (persistindo a escolha),
permitindo ao harness e ao usuário alternar en-US.

---

## P3-01 — Chamadas repetidas por navegação: `users/me` 22×, `types/filter?size=100` 14×

Derivado de `h4-technical-evidence.txt` (131 requests na corrida):

| endpoint | requests |
|---|---|
| `GET /internal/users/me` | **22** |
| `GET /internal/types/filter?page=0&size=100` | **14** |
| `GET /internal/folders/{id}` + `/breadcrumb` + `/children` + `/documents` | 13 cada |
| `GET /internal/folders/tree?depth=1` | 9 |

O harness navega muito (16 telas), então parte disso é o próprio harness. Mas `users/me` e
`types/filter?size=100` sendo refeitos a **cada** navegação, sem cache/dedupe, é ineficiência real de
rede. Note que o time já sabe do padrão Hibernate `open-in-view=false` + cache de 1st-level;
aqui o custo é HTTP, não SQL.

**Correção candidata**: cache de sessão do `users/me` no store (já é reidratado do token) e carregar
`types/filter` uma vez por sessão em vez de por `drive-filters-open`.

**Por que P3**: não quebra nada; com 1 pasta e 1 documento o custo é de poucos ms. Registrado porque
cresce linearmente com o uso real.

---

## P3-02 — Máscara de CNPJ aceita 11 dígitos e só falha no submit

Reproduzido: no wizard `/register`, com o radio "Pessoa jurídica" selecionado, digitar **11** dígitos
no campo "CNPJ / CPF" é aceito pela máscara (exibe `52.998.224/725`) e só no submit aparece
**"Documento inválido."** — sem dizer que CNPJ exige 14 dígitos.

**Nota importante (evitação de falso bug)**: investigatedi se o backend estava mais frouxo que o frontend
e **concluí que não** — `52998224725` é um **CPF matematicamente válido** (dígitos verificadores conferem
pela regra clássica), e o backend (`commons/api/.../vo/Document.java:85-104`) está correto ao rejeitar
`99887766554`. Não há divergência de validação; o problema é só de feedback no formulário.

**Correção candidata**: validação de comprimento no blur do campo, com mensagem específica por tipo
("CNPJ tem 14 dígitos", "CPF tem 11").

---

## P3-03 — `npm run lint` não é executável (eslint ausente)

`frontend/package.json` define `"lint": "eslint . --max-warnings 0"`, mas **não há `eslint` nem
`@eslint/js` em `devDependencies`**. O comando falha. **Não instalei** a dependência (fora do escopo do
batch). Já registrado como `TD-ACL-B73-01`; confirmado nesta corrida.
