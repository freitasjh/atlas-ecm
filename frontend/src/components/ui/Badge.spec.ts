import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import Badge from '@/components/ui/Badge.vue'

describe('Badge', () => {
  it('renders warning variant with amber classes', () => {
    const wrapper = mount(Badge, { props: { variant: 'warning' }, slots: { default: 'Pendente' } })
    expect(wrapper.text()).toContain('Pendente')
    expect(wrapper.classes().join(' ')).toContain('bg-amber-100')
  })

  it('renders status dot when dot is true', () => {
    const wrapper = mount(Badge, { props: { variant: 'active', dot: true }, slots: { default: 'Ativo' } })
    const dot = wrapper.find('[data-testid="badge-dot"]')
    expect(dot.exists()).toBe(true)
    expect(dot.attributes('aria-hidden')).toBe('true')
  })

  it('omits dot by default', () => {
    const wrapper = mount(Badge, { slots: { default: 'X' } })
    expect(wrapper.find('[data-testid="badge-dot"]').exists()).toBe(false)
  })
})
