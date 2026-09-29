# BUG — Dois `aria-modal="true"` simultâneos no painel de permissões

> Origem: parecer do `ux-designer` em B8.3 (UX-B83-P1-09), que **empacotou dois defeitos diferentes** sob
> um ID. Veredito completo em "VEREDITO B7.3-UX-A" no fim deste documento.
> O defeito real é a **modalidade dupla**. A perda de rascunho foi **refutada por medição**.

## Bug (defeito real, confirmado)
Com o painel de permissões aberto, qualquer overlay filho — o `GrantFormModal`, o `ConfirmDialog` de quebra
de herança ou o de remoção — deixava o DOM com **dois** elementos `aria-modal="true"` ao mesmo tempo: o
`role="dialog"` do painel e o do próprio overlay.

Para leitor de tela, "modal" é uma exclusividade: ele é informado de que existem duas camadas modais quando o
usuário só pode agir sobre uma. O `aria-modal="false"` no painel enquanto o overlay está em cima é a única
codificação correta desse estado.

## Causa raiz
O `AclPanel.vue` declarava `aria-modal="true"` incondicionalmente, sem saber se havia overlay filho. Dois
overlays distintos carregavam o defeito, por motivos diferentes:
- `Modal.vue:66` — o `GrantFormModal` teletransporta para `<body>`, portanto é **irmão** de `acl-panel` na
  árvore de acessibilidade, e ambos se declaram modais.
- `ConfirmDialog.vue:50` — **não** usa `Teleport` (ao contrário de `Modal.vue`), portanto é filho de DOM de
  `acl-panel` e o conflito é literal. O parecer apontou `AclPanel` + `Modal` e não tinha visto o `ConfirmDialog`.

## Impacto
- Leitor de tela recebe duas camadas modais concorrentes; a semântica de "qual camada está no topo" fica
  indefinida e a navegação por `Esc`/`Tab` fica ambígua.
- **Sem perda de dados.** Ver "VEREDITO" — a perda de rascunho alegada **não existe**.

## Reprodução
1. Abrir o Drive como admin com `canManage` em uma pasta.
2. Abrir o painel de permissões.
3. Abrir `[Adicionar permissão]` (modal) **ou** o `X`/a lixeira de uma linha (confirmação).
4. `document.querySelectorAll('[aria-modal="true"]').length` → **2** (esperado: 1).
5. O `aria-modal` do painel → `"true"` (esperado: `"false"` enquanto houver overlay).

## O que NÃO é bug (refutado por medição — não "corrigir")
`Esc` **já** fecha apenas a camada mais alta, hoje, sem nenhuma alteração de código. `Modal.vue:51`
teletransporta para `<body>`, e `GrantFormModal`/`ConfirmDialog` são **irmãos** de `acl-body`, cujo trap está em
`AclPanel.vue:301` — o `keydown` **não chega lá por bubble**. Duas razões independentes, e nenhuma depende de
`Modal.vue` estar parando propagação.

Adicionar `stopPropagation` em `useFocusTrap.ts:39` "para corrigir" P1-09 seria **correção às cegas** em um
composable compartilhado por 4 overlays: acoplaria todos a uma topologia de DOM que eles não controlam, e
quebraria a propagação de `Esc` nos outros três. O que **deve** permanecer é o teste que fixa esse contrato
(`useFocusTrap.spec.ts` + `AclPanelLayering.spec.ts`).

**Armadilha que fabricou o bug original**: `AclPanel.spec.ts:38` tem `stubs: { Teleport: true }`, que **forja**
o aninhamento de DOM e faz o componente parecer filho do container do trap. É essa linha que produziu a crença errada.
A autoridade de camada é `AclPanelLayering.spec.ts`, que monta `Teleport` real.

## Estado
**FECHADO (parcialmente refutado)** — a perda de rascunho não existe; o defeito real (modalidade dupla) foi
corrigido e provado. `stopPropagation` em `useFocusTrap` **não** foi aplicado, de propósito.
