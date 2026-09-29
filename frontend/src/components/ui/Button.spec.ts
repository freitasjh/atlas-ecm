import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import Button from '@/components/ui/Button.vue'

describe('Button', () => {
  it('renders secondary variant', () => {
    const wrapper = mount(Button, { props: { variant: 'secondary' }, slots: { default: 'Filtrar' } })
    expect(wrapper.text()).toContain('Filtrar')
    expect(wrapper.classes().join(' ')).toContain('bg-zinc-100')
  })

  it('applies size classes', () => {
    const sm = mount(Button, { props: { size: 'sm' }, slots: { default: 'S' } })
    expect(sm.classes().join(' ')).toContain('min-h-[36px]')
    const lg = mount(Button, { props: { size: 'lg' }, slots: { default: 'L' } })
    expect(lg.classes().join(' ')).toContain('min-h-[52px]')
  })

  it('applies xs 28px visual with 44px hit-area expansion', () => {
    const wrapper = mount(Button, { props: { size: 'xs' }, slots: { default: 'X' } })
    const classes = wrapper.classes().join(' ')
    expect(classes).toContain('min-h-[28px]')
    expect(classes).toContain('before:-inset-2')
  })
  it('disables and shows spinner when loading', () => {
    const wrapper = mount(Button, { props: { loading: true }, slots: { default: 'Salvar' } })
    expect((wrapper.element as HTMLButtonElement).disabled).toBe(true)
    expect(wrapper.attributes('aria-busy')).toBe('true')
    expect(wrapper.find('[data-testid="button-spinner"]').exists()).toBe(true)
  })

  it('keeps primary default with 44px touch target', () => {
    const wrapper = mount(Button, { slots: { default: 'OK' } })
    expect(wrapper.classes().join(' ')).toContain('min-h-[44px]')
    expect(wrapper.classes().join(' ')).toContain('bg-pulse')
  })
})
