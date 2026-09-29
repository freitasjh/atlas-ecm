import { computed } from 'vue'
import { useMediaQuery } from '@/composables/useMediaQuery'

/**
 * `true` when a listing must render as one card per row instead of a table.
 *
 * UX-B83-P1-01: with `min-w-[720px]` inside `overflow-x-auto`, the "Ações" column of a 375px
 * viewport sat at `left=505..601`. The targets there measured 44x44 and were **unreachable**, which
 * is worse than a visible-but-small control: nothing on screen told the user the action existed.
 *
 * The breakpoint lives in this one constant and both sides read it through this function — the table
 * picks its layout, and a host whose row actions are revealed on hover (the Drive row menu) has to
 * reveal them unconditionally in the narrow layout, because on a touch screen there is no hover to
 * reveal them and `opacity-0` still hit-tests. A host that did not ask would look fixed and stay
 * unreachable.
 *
 * A composable, not `provide`/`inject`: slot content is compiled and instantiated in the **host's**
 * scope, so a provider inside the table can never reach a row action it renders. The two readers of
 * the constant are what keeps the answers identical.
 */
export const DATA_TABLE_WIDE_QUERY = '(min-width: 768px)'

export type CompactState = Readonly<{ value: boolean }>

export function useDataTableCompact(): CompactState {
  const isWide = useMediaQuery(DATA_TABLE_WIDE_QUERY)
  return computed(() => !isWide.value)
}

/**
 * The reveal of a row's actions, in the two places it has to differ.
 *
 * On a pointer device the actions appear on hover, so the row stays quiet until it is aimed at. In
 * the narrow layout there is no hover to aim with, so the reveal is unconditional: `opacity-0` still
 * hit-tests, and a card whose actions are hit-testable but invisible is the exact defect this batch
 * was opened for. Both variants live here so the six listings that share them cannot drift.
 */
const ROW_ACTION_REVEAL_ON_HOVER =
  'opacity-0 transition-opacity group-hover:opacity-100 group-focus-within:opacity-100 focus-within:opacity-100'
const ROW_ACTION_REVEAL_ALWAYS = 'opacity-100 transition-opacity'

export function useRowActionRevealClass(): Readonly<{ value: string }> {
  const compact = useDataTableCompact()
  return computed(() => (compact.value ? ROW_ACTION_REVEAL_ALWAYS : ROW_ACTION_REVEAL_ON_HOVER))
}

/**
 * The **size floor** of a listing row target, in the two scopes the project actually uses.
 *
 * UX-R04 wants `>= 44x44` on the primary path and UX-B83-P1-06 is where it was measured as missing:
 * the harness found eleven targets between 25x20 and 86x32 — the row name link, the "members"
 * count, and every row action of `/usuarios` and `/grupos`. UX-B83-P2-07 had already established the
 * shape of this trade-off for the Drive toolbar (`h-11 md:h-7`), and the parecer prescribes
 * `min-h-11 md:min-h-8` for targets: **44px is the touch floor**, and the compact desktop table keeps
 * the 32px row it already had. A flat 44 would have made the listing visibly less dense on a pointer
 * screen to buy nothing a touch user can use.
 *
 * One constant, six listings. The sibling above exists for the same reason and the sixth consumer of
 * it was the one that had drifted — a hand-written copy of a shared class is a class that will drift
 * again, and the row *size* is exactly as shareable as the row *reveal*.
 */
export const ROW_ACTION_TARGET_SIZE = 'min-h-11 min-w-11 md:min-h-8 md:min-w-8'
