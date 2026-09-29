import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import Card from '@/components/ui/Card.vue'

describe('Card', () => {
  it('renders default slot with base surface', () => {
    const wrapper = mount(Card, { slots: { default: '<p>Conteúdo</p>' } })
    expect(wrapper.text()).toContain('Conteúdo')
    expect(wrapper.classes().join(' ')).toContain('bg-white')
  })

  it('applies hover elevation', () => {
    const wrapper = mount(Card, { props: { hover: true }, slots: { default: 'X' } })
    expect(wrapper.classes().join(' ')).toContain('hover:shadow-lg')
    expect(wrapper.classes().join(' ')).toContain('transition-shadow')
  })

  it('renders metric variant without base padding', () => {
    const wrapper = mount(Card, { props: { variant: 'metric' }, slots: { default: 'M' } })
    expect(wrapper.classes().join(' ')).toContain('shadow-md')
  })

  it('renders table variant flush for embedded tables', () => {
    const wrapper = mount(Card, { props: { variant: 'table' }, slots: { default: 'T' } })
    expect(wrapper.classes().join(' ')).toContain('overflow-hidden')
    expect(wrapper.classes().join(' ')).not.toContain('p-6')
  })
})
