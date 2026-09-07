import { computed, reactive, ref, watch } from 'vue'
import { stripDigits } from '@/modules/auth/model/masks'
import { slugify } from '@/modules/auth/model/slug'
import { addressSchema, adminSchema, contactSchema, identificationSchema } from '@/modules/auth/model/schemas'
import { conflictStep, fieldStep, inferConflictField, parseFieldErrors } from '@/modules/auth/model/registerErrors'
import { RegistrationApiError, RegistrationService, type RegistrationPayload, type RegistrationResponse } from '@/modules/auth/service/registrationService'

export const WIZARD_STEPS = ['identification', 'contact', 'address', 'access'] as const

export interface WizardOutcome {
  type: 'created' | 'validation' | 'error'
  step?: number
  focusField?: string | null
}

function zodErrors(schema: { safeParse: (value: unknown) => { success: boolean; error?: { issues: { path: (string | number)[]; message: string }[] } } }, draft: unknown): Record<string, string> {
  const result = schema.safeParse(draft)
  if (result.success) return {}
  const errors: Record<string, string> = {}
  for (const issue of result.error?.issues ?? []) {
    const key = String(issue.path[0] ?? 'form')
    if (!(key in errors)) errors[key] = issue.message
  }
  return errors
}

export function useRegisterWizard(service: RegistrationService = new RegistrationService()) {
  const step = ref(0)
  const isSubmitting = ref(false)
  const fieldErrors = ref<Record<string, string>>({})
  const formError = ref<string | null>(null)
  const created = ref<RegistrationResponse | null>(null)
  const focusField = ref<string | null>(null)

  const identification = reactive({ type: 'LEGAL_ENTITY' as 'LEGAL_ENTITY' | 'INDIVIDUAL', document: '', legalName: '', tradeName: '', slug: '', slugEdited: false })
  const contact = reactive({ mainEmail: '', phone: '', cellPhone: '', website: '' })
  const address = reactive({ zipCode: '', street: '', number: '', complement: '', neighborhood: '', city: '', state: '', country: '' })
  const admin = reactive({ name: '', email: '', password: '', confirm: '', terms: false })

  watch(
    () => [identification.tradeName, identification.slugEdited] as const,
    ([tradeName, edited]) => {
      if (!edited) identification.slug = tradeName.trim() ? slugify(tradeName) : ''
    },
  )

  watch(
    () => identification.type,
    () => {
      identification.document = stripDigits(identification.document)
    },
  )

  const canProceed = computed(() => !isSubmitting.value && step.value >= 0 && step.value < WIZARD_STEPS.length)

  function validateStep(index: number): boolean {
    let errors: Record<string, string> = {}
    if (index === 0) {
      const { slugEdited: _edited, ...rest } = identification
      errors = zodErrors(identificationSchema, rest)
    } else if (index === 1) {
      errors = zodErrors(contactSchema, { ...contact })
    } else if (index === 2) {
      errors = zodErrors(addressSchema, { ...address })
    } else {
      errors = zodErrors(adminSchema, { ...admin })
    }
    fieldErrors.value = errors
    focusField.value = Object.keys(errors)[0] ?? null
    return Object.keys(errors).length === 0
  }

  function next(): boolean {
    if (!validateStep(step.value) || step.value >= WIZARD_STEPS.length - 1) return false
    fieldErrors.value = {}
    focusField.value = null
    step.value += 1
    return true
  }

  function back(): void {
    fieldErrors.value = {}
    focusField.value = null
    formError.value = null
    if (step.value > 0) step.value -= 1
  }

  function goTo(index: number): void {
    fieldErrors.value = {}
    focusField.value = null
    step.value = Math.min(Math.max(index, 0), WIZARD_STEPS.length - 1)
  }

  function buildPayload(): RegistrationPayload {
    const company: RegistrationPayload['company'] = {
      legalName: identification.legalName.trim(),
      tradeName: identification.tradeName.trim(),
      document: stripDigits(identification.document),
      type: identification.type,
    }
    const slug = identification.slug.trim().toLowerCase()
    if (slug !== '') company.slug = slug
    if (contact.mainEmail.trim() !== '') company.mainEmail = contact.mainEmail.trim()
    if (stripDigits(contact.phone) !== '') company.phone = contact.phone.trim()
    if (stripDigits(contact.cellPhone) !== '') company.cellPhone = contact.cellPhone.trim()
    if (contact.website.trim() !== '') company.website = contact.website.trim()
    const addressFilled = [address.zipCode, address.street, address.city, address.state, address.number].some(
      (field) => field.trim() !== '',
    )
    if (addressFilled) {
      company.address = {
        street: address.street.trim(),
        city: address.city.trim(),
        state: address.state.trim().toUpperCase(),
        zipCode: stripDigits(address.zipCode),
        ...(address.number.trim() !== '' ? { number: address.number.trim() } : {}),
        ...(address.complement.trim() !== '' ? { complement: address.complement.trim() } : {}),
        ...(address.neighborhood.trim() !== '' ? { neighborhood: address.neighborhood.trim() } : {}),
        ...(address.country.trim() !== '' ? { country: address.country.trim() } : {}),
      }
    }
    return {
      company,
      admin: { name: admin.name.trim(), email: admin.email.trim(), password: admin.password },
    }
  }

  async function submit(): Promise<WizardOutcome> {
    if (isSubmitting.value) return { type: 'error' }
    for (let index = 0; index < WIZARD_STEPS.length; index += 1) {
      if (!validateStep(index)) {
        step.value = index
        return { type: 'validation', step: index, focusField: focusField.value }
      }
    }
    isSubmitting.value = true
    fieldErrors.value = {}
    formError.value = null
    focusField.value = null
    try {
      created.value = await service.register(buildPayload())
      return { type: 'created' }
    } catch (error: unknown) {
      if (error instanceof RegistrationApiError && error.status === 409) {
        const field = inferConflictField(error.rawMessage)
        if (field) {
          const target = conflictStep(field)
          fieldErrors.value = { [field]: field === 'document' ? 'company.errors.documentTaken' : field === 'email' ? 'company.errors.emailTaken' : 'company.errors.slugTaken' }
          step.value = target
          focusField.value = field
          return { type: 'validation', step: target, focusField: field }
        }
        formError.value = error.rawMessage
        return { type: 'error' }
      }
      if (error instanceof RegistrationApiError && error.status === 400) {
        const parsed = parseFieldErrors(error.rawMessage)
        if (Object.keys(parsed).length > 0) {
          fieldErrors.value = parsed
          const first = Object.keys(parsed)[0] as string
          const target = fieldStep(first)
          step.value = target
          focusField.value = first
          return { type: 'validation', step: target, focusField: first }
        }
        formError.value = error.rawMessage
        return { type: 'error' }
      }
      if (error instanceof RegistrationApiError && error.status === 429) {
        formError.value = 'common.errors.rateLimited'
        return { type: 'error' }
      }
      formError.value = 'common.actions.error'
      return { type: 'error' }
    } finally {
      isSubmitting.value = false
    }
  }

  return {
    step,
    isSubmitting,
    fieldErrors,
    formError,
    created,
    focusField,
    identification,
    contact,
    address,
    admin,
    canProceed,
    validateStep,
    next,
    back,
    goTo,
    buildPayload,
    submit,
  }
}
