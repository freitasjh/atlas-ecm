import { describe, expect, it, vi } from 'vitest'
import { useRegisterWizard } from '@/modules/auth/composables/useRegisterWizard'
import { RegistrationApiError } from '@/modules/auth/service/registrationService'

function fillValid(wizard: ReturnType<typeof useRegisterWizard>) {
  wizard.identification.type = 'LEGAL_ENTITY'
  wizard.identification.document = '11222333000181'
  wizard.identification.legalName = 'Acme Corporation Ltda'
  wizard.identification.tradeName = 'Acme Corp'
  wizard.contact.mainEmail = 'contato@acme.com'
  wizard.admin.name = 'Root Admin'
  wizard.admin.email = 'root@acme.com'
  wizard.admin.password = 'Abc123!defg'
  wizard.admin.confirm = 'Abc123!defg'
  wizard.admin.terms = true
}

describe('useRegisterWizard (TDD)', () => {
  it('blocks advance on invalid step and back retains draft', () => {
    const wizard = useRegisterWizard()
    expect(wizard.next()).toBe(false)
    expect(wizard.step.value).toBe(0)
    wizard.identification.document = '11222333000181'
    wizard.identification.legalName = 'Acme Corporation Ltda'
    wizard.identification.tradeName = 'Acme Corp'
    expect(wizard.next()).toBe(true)
    expect(wizard.step.value).toBe(1)
    wizard.back()
    expect(wizard.step.value).toBe(0)
    expect(wizard.identification.tradeName).toBe('Acme Corp')
  })

  it('fires a single POST on double submit', async () => {
    const register = vi.fn().mockResolvedValue({ company: { id: '1', slug: 'acme', status: 'ACTIVE' } })
    const wizard = useRegisterWizard({ register } as never)
    fillValid(wizard)
    const [first, second] = await Promise.all([wizard.submit(), wizard.submit()])
    expect(first.type).toBe('created')
    expect(register).toHaveBeenCalledTimes(1)
    expect(second.type).toBe('error')
  })

  it('maps 409 document to step 0 with inline error and keeps draft', async () => {
    const register = vi.fn().mockRejectedValue(new RegistrationApiError(409, 'Company with document already exists'))
    const wizard = useRegisterWizard({ register } as never)
    fillValid(wizard)
    wizard.goTo(3)
    const outcome = await wizard.submit()
    expect(outcome).toMatchObject({ type: 'validation', step: 0 })
    expect(wizard.step.value).toBe(0)
    expect(wizard.fieldErrors.value.document).toBe('company.errors.documentTaken')
    expect(wizard.identification.tradeName).toBe('Acme Corp')
  })

  it('maps 400 field message to its step', async () => {
    const register = vi.fn().mockRejectedValue(new RegistrationApiError(400, 'mainEmail: must be valid email', undefined))
    const wizard = useRegisterWizard({ register } as never)
    fillValid(wizard)
    const outcome = await wizard.submit()
    expect(outcome).toMatchObject({ type: 'validation', step: 1 })
    expect(wizard.fieldErrors.value.mainEmail).toBe('must be valid email')
  })

  it('strips punctuation from document and zipCode in payload', () => {
    const wizard = useRegisterWizard()
    fillValid(wizard)
    wizard.identification.document = '11.222.333/0001-81'
    wizard.address.zipCode = '01310-100'
    wizard.address.street = 'Av. Paulista'
    wizard.address.city = 'São Paulo'
    wizard.address.state = 'sp'
    const payload = wizard.buildPayload()
    expect(payload.company.document).toBe('11222333000181')
    expect(payload.company.address?.zipCode).toBe('01310100')
    expect(payload.company.address?.state).toBe('SP')
    expect(payload.admin.password).toBe('Abc123!defg')
  })
})
