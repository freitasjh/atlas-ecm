# Parecer de UX/Visual — B8.3 · acl-secure-by-default

> **Fonte da verdade visual**: `ux-designer`, 2026-09-27. Emitido como pendência de `MT-B8.3-05` (o `qa-engineer`
> não emite veredito visual por regra). Base: 34 capturas em
> `.spec/backend/acl-secure-by-default/harness/screenshots/` + `screen-inventory.json`, o `REPORT.md` §5.1,
> o Design System **Pulse** (`frontend/DESIGN.md`) e a skill `ui-ux-pro-max`.
> **Nenhum arquivo de produção ou de teste foi alterado** — só este parecer.
>
> ⚠️ O `ux-designer` **contesta** o `REPORT.md` §7.1 do `qa-engineer`, que chamava o tratamento de erro de
> "comportamento exemplar". A retificação está registrada em C4 do review. **Fechar `MT-B8.3-05` como "UX OK"
> com base naquele texto faz o gate passar errado.**

## Veredito
Comportamento correto (fail-closed de escrita, `showTable`, anúncio único, anti-oracle na API) e **trava de
design system** em três pontos: (1) ações primárias invisíveis a 375, (2) estado de listagem que afirma duas
coisas mutuamente exclusivas ao mesmo tempo, (3) cor usada para codificar *privilégio* nos mesmos tokens que
codificam *estado*.

## O que está certo (manter)
- ACL como **drawer** no desktop e **tela cheia** no mobile (`vp-1280x800-acl-panel.png`, `vp-375x800-acl-panel.png`).
- Duas rotas de saída além do botão: `Esc` e clique no scrim (`AclPanel.vue:58-62`).
- `useFocusTrap` com foco inicial parametrizável — a infra existe, falta usar (P2-06).
- Skip link + `main#main-content[tabindex=-1]`.
- Tabela preservada após erro de escrita (`step-13a2-last-manage-409-1280x800.png`) — Y-A funcionando.
- Anti-oracle com mensagem única 403/404 (`pt-BR.ts:846`) — copy exemplar: *"Item indisponível. Ele pode não
  existir ou você não ter acesso a ele."*
- Modal com `max-h-[60vh]` no corpo e rodapé fixo; uma única ação primária âmbar por tela.

## Falta na ordem de leitura
O usuário não vê **quem vê o quê**. A herança é um switch booleano: diz *se* está ativa, nunca *o que* foi
herdado nem *de quem*. Quem audita não responde "esta pasta está exposta a quem?" sem clicar item por item.
O painel hoje é um **editor**; falta o **leitor**.

Ordem recomendada (de "controle" para "recibo"):
1. **IDENTIFIQUE** — breadcrumb do recurso: `Financeiro › Contratos 2026 › Contratos QA`
2. **ENTENHA** — "3 pessoas e 1 grupo têm acesso. Herdada de Contratos 2026." + tabela *efetiva* read-only
   (sujeito | nível próprio | nível efetivo | origem) **antes** de qualquer edição
3. **DECIDA O RISCO** — se qualquer linha é EVERYONE, chip "EXPOSIÇÃO PÚBLICA" no cabeçalho, não escondido
   dentro do modal de criação
4. **EDITE** — `[Adicionar permissão]`, único CTA âmbar
5. **CONFIRA** — faixa de status no rodapé: "Permissão salva. Desfazer." (local, sem toast global)

## P1 — quebra UX (10)

| ID | Arquivo/tela | Achado | Critério de aceite testável |
|---|---|---|---|
| **UX-B83-P1-01** | `BaseDataTable.vue:38,46` (`min-w-[720px]` + `overflow-x-auto`) → atinge ACL, Drive e todos os `*ListView` | **Ações primárias fora de tela em 375×800**: coluna "Ações" (editar/remover) invisível; indistinguível de "não existe". Pior no ACL: corpo do drawer já é `overflow-y-auto` ⇒ scroll aninhado perpendicular | `getBoundingClientRect().left + width <= 375` para `acl-remove-*` **sem scroll horizontal**; alternativa aceita: card-linha em <768px com `role="menu"` |
| **UX-B83-P1-02** | `BrowseView.vue:171` + `:182` | Estado de listagem afirma **duas coisas contrárias**: banner "Não foi possível carregar o Drive" **e** empty state "Crie uma pasta ou envie um arquivo" com 0 itens. A tela convida a uma ação que vai falhar com o mesmo 503 | Com GET 503, `browse.empty` **ausente do DOM**; exatamente um estado. Teste: `error` + `rows=[]` ⇒ `not.toContain(t('browse.empty'))` |
| **UX-B83-P1-03** | `BrowseView.vue:132` | CTA "Nova pasta" **habilitado durante falha total de carga** (`drive-upload` em `:131` é guardado por `currentId`; o gatilho da criação não) | Com `drive.error` definido, `drive-new-folder` tem `disabled` + `aria-describedby` explicando; nenhum POST emitido |
| **UX-B83-P1-04** | `BrowseView.vue:171` + i18n | 503 não é acionável: causa ausente (não diz "a pasta raiz não foi criada"), recovery impossível (retry determinístico), sem saída (é infraestrutura, não erro de usuário) | Erro determinístico **não** oferece retry; oferece escalonar. `error='browse.errors.rootRepair'` ⇒ `drive-retry` ausente, `drive-escalate` presente |
| **UX-B83-P1-05** | `AclPanel.vue:357-366` vs `GrantFormModal.vue` | **Recusa de escrita renderizada atrás do scrim**: o modal não tem slot de erro de submit; a recusa aparece no pai, esmaecida. O live region (`AclPanel.vue:374`) também está atrás do modal | Elemento **dentro de `[data-testid="grant-modal"]`** com o texto, `role="note"`, único no DOM; painel não repete. **Não fechar o modal** no erro (o formulário preservou os dados — correto) |
| **UX-B83-P1-06** | `BrowseView.vue:201-206` (`min-h-[32px]`), `AclPanel.vue:444,453` (`40px`), `GrantFormModal.vue:285` (checkbox 16px) | Alvos de toque abaixo de 44px no caminho primário. Inconsistência interna: o projeto já usa 44px na paginação do `BaseDataTable` | `height >= 44 && width >= 44` para `acl-edit-*`, `acl-remove-*`, `drive-permissions-*` e todo `role="menuitem"`; espaçamento ≥8px. `min-h-11 md:min-h-8` |
| **UX-B83-P1-07** | `GrantFormModal.vue:263,277-282,343` | **Romp﻿e a doutrina de anúncio único do projeto**: `role="alert"` + `aria-live` concorrentes, e o `role="alert"` dispara **a cada montagem** (tocar em "Toda a empresa" reanuncia). Rótulo "Sujeito" aparece 3× como rótulo acessível | `findAll('[aria-live], [role="alert"]').length <= 1`; `subjectLabel` rotula **no máximo 1** controle; nova chave `acl.form.subjectKind` ("Tipo de sujeito") distinta |
| **UX-B83-P1-08** | `GrantFormModal.vue` (`acl.form.subjectIdLabel`) | **UUID em texto livre como caminho co-principal**: duas entradas de peso igual para "quem"; o buscador (que deveria ser principal) parece bônus | Disclosure "Avançado" fechado (`aria-expanded="false"`), somente leitura quando a busca definiu o valor |
| **UX-B83-P1-09** | `useFocusTrap.ts:39-42` + `AclPanel.vue:62,262,266,471` + `Modal.vue:66` | **Confirmado pelo review como defeito real**: o trap de Escape faz `onEscape?.()` **sem `stopPropagation`**; o `GrantFormModal` é filho DOM do diálogo do painel ⇒ `Esc` fecha **os dois** e **perde o rascunho**. Dois `aria-modal="true"` ativos ao mesmo tempo | `Esc` fecha **só o modal**; o painel continua no DOM e os valores do formulário são preservados; um único `[aria-modal="true"]` (via `Teleport` para `body`). **Confirmar em navegador antes de corrigir** (`Modal.vue` pode já parar propagação) |
| **UX-B83-P1-10** | `useAclPanel.ts` + `pt-BR.ts:846` | **Anti-oracle sem evidência de UI**: `step-11-crosstenant` mostra outro recurso, não negação; a validação foi por API. E a mensagem, coerente com anti-oracle, não é acionável | (1) teste injeta 403 e 404 e afirma **string e `data-testid` idênticos**; (2) mensagem contém ação ("Volte ao Drive ou peça acesso a um administrador"); (3) nova captura com fault injection de 404 em 1280 e 375. **Nunca** diferenciar 403 de 404 visualmente |

## P2 — degrada (12)

| ID | Local | Achado | Correção |
|---|---|---|---|
| UX-B83-P2-01 | `AclPanel.vue:363` | **Retry incondicional e rotulado errado**: `retry()` recarrega a lista, não repete a escrita; em recusa determinística não resolve, rotula-se "Tentar novamente" e **descarta o contexto** que Y-A preservara | `acl-retry` só em `load`/`unavailable`/`concurrentRefetched`; recusa mostra orientação ("Conceda Gestão a outra pessoa"). Teste: `lastManage` ⇒ retry ausente |
| UX-B83-P2-02 | `AclPanel.vue:171,434` + `Badge.vue` | **Eixo de privilégio pintado com tokens de estado**: Leitura→`active`, Escrita→`system`, Exclusão→`warning`, Gestão→`blocked`. "Gestão" herda o vermelho do botão **remover** na mesma linha; mesmo nível é âmbar no modal e verde na tabela | Badge **neutro** para nível; hierarquia em tipografia (peso + tracking); teste que falhe se `badgeVariant` retornar variante de status para nível |
| UX-B83-P2-03 | `GrantFormModal.vue` | 2ª linha de chips (Exclusão/Gestão) **cortada** sem afordância; o nível de maior consequência é o invisível | Fade inferior 24px + scrollbar quando `scrollHeight > clientHeight`; nenhum chip cortado em 1280 e 375 com o aviso EVERYONE aberto |
| UX-B83-P2-04 | `GrantFormModal.vue` + `AclPanel.vue:410-430` | Mesma frase **3×** na linha ("Toda a empresa" nome + subtítulo + nota) e 2× no modal | Uma vez por superfície; na linha: nome + nível; nota só no `aria-label` do ícone |
| UX-B83-P2-05 | `AclPanel.vue:268-275,463-467` | **Sem botão de fechar no cabeçalho** (~700px abaixo do título); o modal da mesma feature tem `X` | `X` no topo com `aria-label`, `top < 100` |
| UX-B83-P2-06 | `AclPanel.vue:61-62` | Foco inicial cai no switch de herança; o leitor de tela não ouve "Permissões · Raiz" ao abrir | `initialSelector: '#acl-panel-title'` + `tabindex="-1"` no `h2`; assert de `document.activeElement.id` |
| UX-B83-P2-07 | `BrowseView.vue:120`, `UserListView.vue:150-157` | Toolbar sem `flex-wrap`, input `h-7`/`text-[13px]`: buscador colapsa (~60px), CTA cortado na borda | `flex-wrap` + `h-11 md:h-7` / `text-base md:text-[13px]`; nada ultrapassa `innerWidth` em 375 |
| UX-B83-P2-08 | `AclPanel.vue:274` | Subtítulo = nome curto, idêntico ao breadcrumb; ambíguo em árvore profunda | Subtítulo = caminho completo, truncado, com `title` |
| UX-B83-P2-09 | `GrantFormModal.vue` (`grid-cols-3`) | Segmentado de 3 colunas em 375: rótulos quebram, alturas desiguais | Rótulos de 1 linha em 375, ou `grid-cols-1` com `role="radiogroup"` abaixo de 400px |
| UX-B83-P2-10 | `DESIGN.md` DEC-A11Y-04 | **Drift de governança**: a fonte de verdade manda `role="alert"`; o painel usa `role="note"`. Três convenções hoje. Um agente futuro que siga a fonte de verdade **reintroduz** a duplicação de anúncio que o B7.3 removeu | Emendar DEC-A11Y-04 (ou DEC-A11Y-05) com a doutrina de anúncio único |
| UX-B83-P2-11 | `i18n/index.ts` | **Sem troca de locale na UI**: `en-US` (672 chaves, pareadas) é **inalcançável** ⇒ consistência verificada só por paridade de chaves. Textos em inglês são mais longos e os layouts já estão justos | Seletor de locale (fora de escopo). Até lá: **nenhum batch visualmente aprovado sem renderizar `en-US`** |
| UX-B83-P2-12 | harness | **O estado mais denso nunca foi capturado em 375**: modal com aviso EVERYONE aberto + confirmação. P1-07/P2-03/P2-09 no mobile são inferidos do modal em estado inicial | Captura `vp-375x800-acl-grant-everyone-warning.png` como **gate** de qualquer aprovação visual |

## P3 — cosmético (5)
`P3-01` cartão de aviso EVERYONE **idêntico** antes e depois de confirmar ⇒ confirmar colapsa em uma linha neutra com "Desfazer". `P3-02` marcador EVERYONE usa ícone `aria-hidden` **e** `span role="img"` — dois caminhos para o mesmo rótulo. `P3-03` `:aria-checked` redundante em checkbox nativo. `P3-04` `levelIncluded: 'Inclui {levels}'` ⇒ "Concede também: {levels}." `P3-05` **12 das 21** mensagens `acl.errors.*` sem caminho de recuperação — **contagem verificada contra `pt-BR.ts`: 21 chaves em `acl.errors`**.

## Estados de listagem — mutuamente exclusivos

| Estado | Condição | Ação |
|---|---|---|
| `carregando` | `isLoading && !loaded` | skeleton `role="status"` |
| `sem-acesso` | 403/404 | Voltar ao Drive · Pedir acesso |
| `vazio` | `loaded && rows=0` | `[Nova pasta]` |
| `erro` | `loaded=false && erro não-negociável` | retry **ou** escalonar, **nunca os dois** |
| `pronto` | `rows>0` | — |

## Fluxo ideal — conceder EVERYONE
`[não-everyone]` 3 níveis, sem alarme → usuário escolhe "Toda a empresa" → (a) aviso **no ponto do risco**, com peso
de status; (b) nível ganha rótulo de consequência ("Concede também: Leitura, Escrita, Exclusão"); (c) confirmação
obrigatória com o que muda explicitado; (d) **Salvar bloqueado com o motivo ao lado do botão**, não só no topo do
cartão → usuário confirma → cartão colapsa em "✓ Exposição pública confirmada" + "Desfazer". Hoje (d) está a
~400px do botão.

## Fluxo ideal — remover a última gestão
Hoje: "Não é possível remover a última permissão de gestão." + [Tentar novamente].
Ideal: **Remover gestão de X** / "Esta é a única permissão de gestão nesta pasta." / "**Depois:** a pasta fica sem
ninguém que possa alterar permissões, e documentos nela passam a herdar as permissões de *Contratos 2026*." /
`[Manter]` `[Remover mesmo assim]` (não habilitado, com o motivo escrito). O diálogo vira uma **prévia de
consequência**, e a ação oferecida é a que **resolve**, não a que repete.

## Gaps de pulso
| Regra | Estado | Correção |
|---|---|---|
| "Nunca âmbar em elementos passivos" | ❌ | o âmbar do Pulse (`#f97316`) é **ação**; o aviso é **estado** ⇒ usar `--warning` (`#f59e0b`), que já existe como `Badge variant="warning"` |
| "Badge semântico = estado" | ❌ | privilégio não é status (P2-02) |
| "Cyan só para data" | 🟡 | ciano aplicado a "Escrita" (privilégio) |
| "Primary: um CTA por tela" | ✅ | — |
| "Input: ring âmbar" | ✅ | — |
| "Empty states convidam à ação" | ⚠️ | empty state aparece **no estado de erro** (P1-02) |
| "Erros explicam o que aconteceu e como corrigir" | ❌ | 503 genérico + 12/16 mensagens sem recuperação (P1-04, P3-05) |
| DEC-DARK-01 | ⚠️ | instrução "Confirme o aviso…" em **vermelho** dentro de cartão âmbar: mistura dois eixos de severidade |
| DEC-A11Y-04 | ❌ | drift de governança (P2-10) |
| `touch-target-size` ≥44px | ❌ | 32/40px (P1-06) |
| `readable-font-size` 16px no mobile | ❌ | `text-[13px]` (P2-07) |
| `confirmation-dialogs` / `error-recovery` | ⚠️ | diálogo sem consequência; retry em recusa determinística (P2-01) |

## Regras de UX a promover para `.agents/rules/frontend-coding-standards.md`
> Redigidas, prontas para inserção. As quatro de maior valor por linha: **UX-R02, UX-R05, UX-R06, UX-R09**
> — fecham 6 dos 10 P1.

**UX-R01 — Um anúncio por mensagem (sink único).** Toda mensagem visível tem **no máximo um** destino de anúncio. Se
a string está num live region, o elemento visível é `role="note"` decorativo e **não** tem `aria-live`,
`role="alert"` nem `role="status"`. `role="alert"` que dispara a cada montagem é proibido — é para **transição de
estado**, não para conteúdo inicial de um componente.

**UX-R02 — Advertência de segurança tem peso de status, não de nota.** Aviso que bloqueia uma ação (EVERYONE,
`confirmPublicExposure`, herança quebrada) usa a escala `--warning`/`--danger`, **nunca** o âmbar de ação; ícone **e**
rótulo (cor nunca sozinha); `role="note"` + anúncio único; e a **instrução** ("o que fazer") em cor de texto normal
com `font-medium` — **nunca** em vermelho. Aviso não confirmado e confirmado **não** podem ser idênticos.

**UX-R03 — Cor codifica estado, não ranking.** Tokens semânticos são para **estado**. Uma escala ordinal de 4+ níveis
(privilégio, severidade, prioridade) **não** usa rampa de cor — usa tipografia. A cor fica reservada para ação,
estado e risco binário e inegável (exposição pública).

**UX-R04 — Alvos de toque ≥44×44px em todo caminho primário.** `min-h-11 min-w-11` efetivos, espaçamento ≥8px. Ícone
de 14–16px dentro de alvo de 44px é o padrão; ícone pequeno com linha de 40px **não** conta.

**UX-R05 — Estados de tela são mutuamente exclusivos; erro nunca autoriza ação que vai falhar.** Uma listagem tem
**um** estado: `carregando` · `sem-acesso` · `vazio` · `erro` · `pronto`. Nenhum CTA cujo sucesso depende do recurso
que falhou ao carregar permanece habilitado.

**UX-R06 — Retry só onde repetir pode resolver.** A ação de recuperação é escolhida pelo **código**, não pela existência
de erro: transiente ⇒ "Tentar novamente" (o rótulo descreve a ação real); determinístico ⇒ **sem retry**, orientação
que resolve; infraestrutura ⇒ sem retry, escalonar. O botão de recuperação **nunca** descarta contexto de edição, e
o diálogo de confirmação de remoção mostra a **consequência**, não apenas a pergunta.

**UX-R07 — Microcopy de erro = causa + recovery, em 2 frases.** (1) o fato em linguagem de domínio (não status HTTP, não
jargão) e (2) o que o usuário faz agora. Exceção deliberada: negação anti-oracle usa **uma** frase neutra que cobre 403
e 404 indistintivelmente e **nunca** um retry. Nenhuma mensagem começa com "Não foi possível" sem segunda frase.

**UX-R08 — Ação primária no caminho de leitura, não atrás de afordância oculta.** A ação que o usuário veio fazer fica
visível no primeiro screenful do viewport-alvo, ou em menu por linha com alvo ≥44px. Rolagem horizontal só é
aceitável com afordância explícita **e** o conteúdo fora da tela não sendo a única via. **375×800 é o primeiro
viewport, não o último.**

**UX-R09 — Diálogo nomeado, foco no título, saída visível no topo.** Todo `role="dialog" aria-modal="true"`:
`initialSelector` apontando para o `#id` do título (com `tabindex="-1"`), `X` no topo com `aria-label` **igual em
todos os diálogos**, e `Esc` fecha **apenas a camada mais alta** (o `keydown` do diálogo interno **para a
propagação**; um único `aria-modal="true"` no DOM por vez, via `Teleport`).

**UX-R10 — Anti-oracle é uma mensagem, não duas telas.** Onde o backend colapsa 403 e 404, a UI renderiza string e
`data-testid` **idênticos** e nunca diferencia visualmente. Onde **pode** diferenciar (recurso removido vs. sem
permissão, garantido pelo backend), diferencia por **ação de saída**, não por aparência. Teste obrigatório: 403 e 404
na mesma tela produzem o mesmo texto.

**UX-R11 — Risco visível onde o dado é lido, não só onde é editado.** EVERYONE aparece como **estado do recurso** na
linha da listagem e no cabeçalho, e **reforça** (não substitui) o aviso no modal. Quem audita só pelas listagens
**descobre** a exposição.

**UX-R12 — Formulário com dois caminhos declara qual é principal.** Busca é o caminho principal e sempre visível;
identificador cru (UUID, código) vai para disclosure "Avançado" fechado e fica somente leitura quando a busca já
definiu o valor. Nenhum formulário de segurança expõe `uuid` em texto livre como escolha de primeiro nível.

## Ressalvas de método
- Escopos de toque julgados por **leitura de classe Tailwind**, não por medição no DOM — o critério de aceite de
  P1-06 é propositalmente medível para validar a inferência.
- As capturas são da build **servida** (sem HMR) e podem divergir do que `npm run dev` mostra.
- **P1-09 foi confirmado pelo review no código** (`useFocusTrap.ts:39` sem `stopPropagation`); ainda assim a correção
  deve ser precedida de repro em navegador, porque `Modal.vue` pode já parar a propagação.
- `en-US` **nunca foi renderizado** (P2-11) ⇒ toda aprovação visual deste batch é parcialmente provisória.
