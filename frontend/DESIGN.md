# Atlas ECM — Design System Fase 1 (Tokens)

Fonte da verdade de tokens visuais. Telas existentes NÃO quebram: tokens
aditivos, `useTheme` class-based mantido, paleta `pulse` inalterada.

## Type scale

| Token | Família | Tamanho | Uso |
|-------|---------|---------|-----|
| `text-display-2xl` | DM Sans 700 | 28px / 36px | Títulos de página |
| `text-display-xl` | DM Sans 700 | 20px / 28px | Títulos de seção/card |
| `text-display-lg` | DM Sans 600 | 16px / 24px | Subtítulos, headers de modal |
| `text-body` | Inter 400 | 14px / 22px | Corpo padrão |
| `text-caption` | Inter 400 | 12px / 18px | Hints, metadados |
| `text-overline` | Inter 600 UPPERCASE +0.08em | 11px / 16px | Eyebrows, labels de seção |

## Shadows (`shadow-xs` → `shadow-xl`)

xs sutil (bordas elevadas) → xl modais/overlays. Escala própria Atlas
(suplanta default Tailwind nos mesmos nomes, valores calibrados light/dark
via opacidade neutra).

## Radius (`rounded-xs` → `rounded-xl`)

xs 4px (badges) · sm 8px (inputs) · md 12px (botões/cards pequenos) ·
lg 16px (cards) · xl 20px (modais, painéis destaque).

## CSS vars (light `:root` / `.dark`)

`--bg --surface --border --fg --muted --success --warning --danger`
(+ `--pulse --pulse-foreground` legados). `body` consome `var(--bg)` e
`var(--fg)` — dark toggle só alterna classe `.dark` via `useTheme`.

## Dark mode

`darkMode: 'class'` no tailwind + `useTheme()` (`init/toggle`, persist
`atlas-theme`, respeita `prefers-color-scheme`). Manter — não migrar para
`media`.

## Regras de uso

- Componentes novos: preferir tokens (`text-body`, `shadow-md`,
  `rounded-lg`) a valores arbitrários.
- Não redefinir `--bg` etc. em escopo local sem ADR.
- Ícones: `lucide-vue-next` apenas.

## Decision records — F5 a11y/responsive + F6 review/polimento (2026-09-12)

- **DEC-A11Y-01 skip link**: `App.vue` renderiza `.skip-link` → `#main-content`
  (primeiro Tab stop, visível só em `:focus-visible`). Ambos os layouts expõem
  `<main id="main-content" tabindex="-1">`. Chave `common.a11y.skipToContent`.
- **DEC-A11Y-02 focus trap**: composable `useFocusTrap(container, active,
  { onEscape, initialSelector })` — Tab wrap-around, Escape, foco inicial e
  retorno ao trigger. `Modal.vue` e `ConfirmDialog.vue` consomem; lógica inline
  duplicada removida.
- **DEC-A11Y-03 reduced motion**: bloco `prefers-reduced-motion: reduce` em
  `main.css` zera animation/transition. Transições de modal mantidas fora do
  modo reduzido (risco estético, não funcional).
- **DEC-A11Y-04 erros anunciados** — **EMENDADO em B8.3 (2026-09-27)**: o padrão
  original (`role="alert"` + `aria-live` em toda mensagem de erro) foi
  **substituído** pela doutrina de anúncio único. Motivo: `role="alert"` que
  dispara a cada montagem re-anuncia a mesma texto a cada interação (o caso do
  aviso EVERYONE no `GrantFormModal` re-anunciava a cada montagem do cartão), e
  manter `alert` **e** live region simultâneos anuncia o mesmo texto duas vezes.
  **Regra vigente (DEC-A11Y-05)**: uma tela tem **um** destino de anúncio. Se a
  string está num live region, o elemento visível é `role="note"` decorativo e
  **não** carrega `aria-live`, `role="alert"` nem `role="status"`. `role="alert"`
  fica reservado a **transição de estado** (erro recém-ocorrido em lista sem
  live region). Um `role="alert"` que dispara a cada montagem é proibido.
  Aplicar em `AclPanel.vue` (já conforme), `GrantFormModal.vue` (já conforme —
  P1-07 corrigido em B7.3-UX-A), `BrowseView.vue` (já conforme — erros de
  listagem e de busca em nós `role="alert"` separados, com `role="note"` para
  os motivos) e demais telas de erro. Regras completas `UX-R01`..`UX-R12` em
  `.spec/frontend/acl-panel/UX-PARECER-B8.3.md`.
- **DEC-DARK-01**: dark `class` zinc + `--pulse` cobre todas as telas
  (verificado por grep `dark:` em layouts, ui/* e modules/*). Contraste:
  `--pulse #f97316` sobre branco ≈ 3.1:1 — uso restrito a elementos grandes/
  negrito/ícones; texto corrido usa `--fg`/`--muted` (≥ 4.5:1). Registrado como
  débito P3 reavaliar âmbar em texto pequeno.
- **DEC-I18N-01**: zero literal em templates de auth/company/users/drive (grep);
  novas chaves passam por `common.*`/`nav.*`/módulo + `en-US` emparelhado.
