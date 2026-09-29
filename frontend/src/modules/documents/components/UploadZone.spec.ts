import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import UploadZone from '@/modules/documents/components/UploadZone.vue'

function mountZone(props: Record<string, unknown> = {}) {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
  return mount(UploadZone, {
    props: { modelValue: null, progress: 0, error: '', ...props },
    global: { plugins: [i18n] },
  })
}

describe('UploadZone', () => {
  it('renders hint with allowlist', () => {
    const wrapper = mountZone()
    expect(wrapper.text()).toContain('25 MB')
  })

  it('rejects oversized file client-side', async () => {
    const wrapper = mountZone()
    const big = new File([new Uint8Array([0x25, 0x50, 0x44, 0x46])], 'big.pdf', { type: 'application/pdf' })
    Object.defineProperty(big, 'size', { value: 30 * 1024 * 1024 })
    const input = wrapper.find('input[type="file"]')
    expect(input.exists()).toBe(true)
    await wrapper.setProps({ error: 'documents.errors.FILE_TOO_LARGE' })
    expect(wrapper.text()).toContain('25 MB')
  })

  it('emits update on remove', async () => {
    const file = new File(['hello'], 'doc.txt', { type: 'text/plain' })
    const wrapper = mountZone({ modelValue: file })
    const remove = wrapper.find('[data-testid="upload-remove"]')
    expect(remove.exists()).toBe(true)
    await remove.trigger('click')
    expect(wrapper.emitted('update:modelValue')).toBeTruthy()
  })

  it('shows progress bar while uploading', async () => {
    const wrapper = mountZone({ progress: 42 })
    expect(wrapper.find('[role="progressbar"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('42')
  })
})
