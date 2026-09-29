import { describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import AclPanel from '@/modules/acl/components/AclPanel.vue'
import GrantFormModal from '@/modules/acl/components/GrantFormModal.vue'
import { http } from '@/lib/axios'
import { ACL_LEVELS, aclLevelTypography, aclLevelVariant, type AclDisplayLevel } from '@/modules/acl/model/acl'

/**
 * UX-B83-P2-02 — colour was coding *rank*, not *state*.
 *
 * `Badge`/`badgeVariant` mapped the access level onto the state tokens: Leitura→`active` (green),
 * Escrita→`system` (cyan), Exclusão→`warning` (amber), Gestão→`blocked` (**the same red as the
 * "Remover" button on the same row**), while the same level was amber in the modal and green in the
 * table. The Pulse doctrine the design system states is the opposite: semantic tokens are for
 * **state**, and a four-step ordinal scale uses typography, with colour reserved for the one binary
 * that cannot be misread — public exposure.
 *
 * `DESIGN.md` (Fase 1) is the token source of truth in this repo and defines the status scale as
 * `--success` / `--warning` / `--danger` — state, not privilege. The "badge semântico = estado" rule
 * is quoted from Pulse by the parecer and is not, verbatim, a line of `DESIGN.md`; recording that
 * here so the next reader does not go looking for a clause that is not there.
 */

const STATE_VARIANTS = ['active', 'blocked', 'warning', 'system', 'default']

const grantsPayload = {
  resourceType: 'FOLDER',
  resourceId: 'f1',
  inheritPermissions: true,
  grants: ACL_LEVELS.map((level, index) => ({
    id: `g${index + 1}`,
    subjectType: 'USER',
    subjectUserId: `u${index + 1}`,
    subjectLabel: `Pessoa ${level}`,
    level,
  })),
  warnings: [],
}

function i18n() {
  return createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
}

describe('access level is not a state (UX-B83-P2-02)', () => {
  it('never maps a level onto a state token, for any level', () => {
    for (const level of [...ACL_LEVELS, 'unknown' as AclDisplayLevel]) {
      expect(STATE_VARIANTS, `level ${level}`).not.toContain(aclLevelVariant(level))
    }
  })

  it('gives every level the same neutral badge', () => {
    const variants = ACL_LEVELS.map((level) => aclLevelVariant(level))
    expect(new Set(variants).size).toBe(1)
    expect(variants[0]).toBe('custom')
  })

  it('carries the hierarchy in typography, heaviest for the widest level', () => {
    const read = aclLevelTypography('READ')
    const manage = aclLevelTypography('MANAGE')
    expect(read).not.toBe(manage)
    expect(manage).toContain('font-semibold')
    expect(manage).toContain('uppercase')
    expect(read).not.toContain('uppercase')
    // Every level is still distinguishable without colour.
    for (const level of ACL_LEVELS) expect(aclLevelTypography(level).length).toBeGreaterThan(0)
  })

  it('renders the panel levels as neutral chips with a typographic hierarchy', async () => {
    setActivePinia(createPinia())
    vi.spyOn(http, 'get').mockResolvedValue({ data: grantsPayload } as never)
    const wrapper = mount(AclPanel, {
      props: { open: true, resourceType: 'folder', resourceId: 'f1' },
      global: { plugins: [createPinia(), i18n()] },
      attachTo: document.body,
    })
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    const cells = wrapper.findAll('[data-testid="row-card"], [data-testid="data-row"]')
    expect(cells.length).toBeGreaterThan(0)
    const levelBadges = wrapper.findAll('td .rounded-full, [data-testid="card-cell-level"] .rounded-full')
    expect(levelBadges.length).toBeGreaterThan(0)
    for (const badge of levelBadges) {
      const cls = badge.classes().join(' ')
      // Neutral: zinc, and none of the state ramps (green/cyan/amber/red).
      expect(cls).toContain('zinc')
      expect(cls).not.toMatch(/green|cyan|amber|red/)
    }
    // The management row, which used to be red next to a red "Remover" button, is now distinguished
    // by its type treatment.
    const manageBadge = levelBadges.find((b) => b.text().includes('Gestão'))
    expect(manageBadge?.classes().join(' ')).toContain('uppercase')
    wrapper.unmount()
    document.body.innerHTML = ''
  })

  it('renders the modal level chips neutral too, so the same level is not two colours', async () => {
    const el = document.createElement('div')
    document.body.appendChild(el)
    const wrapper = mount(GrantFormModal, {
      props: { open: true, editing: null, candidates: [] },
      global: { plugins: [createPinia(), i18n()] },
      attachTo: el,
    })
    await wrapper.vm.$nextTick()
    const chips = document.body.querySelectorAll('[data-testid^="grant-level-"] .rounded-full')
    expect(chips.length).toBe(ACL_LEVELS.length)
    for (const chip of chips) {
      expect(chip.className).toContain('zinc')
      expect(chip.className).not.toMatch(/green|cyan|amber|red/)
    }
    wrapper.unmount()
    document.body.innerHTML = ''
  })
})
