import { z } from 'zod'
import { isValidCnpj, isValidCpf, stripDigits } from '@/modules/auth/model/masks'
import { SLUG_PATTERN } from '@/modules/auth/model/slug'

export const COMPANY_TYPES = ['LEGAL_ENTITY', 'INDIVIDUAL'] as const
export type WizardCompanyType = (typeof COMPANY_TYPES)[number]

export function passwordScore(password: string): number {
  let score = 0
  if (password.length >= 10) score += 1
  if (/[A-Z]/.test(password)) score += 1
  if (/\d/.test(password)) score += 1
  if (/[^A-Za-z0-9]/.test(password)) score += 1
  return score
}

function documentCheck(document: string, type: WizardCompanyType): boolean {
  const digits = stripDigits(document)
  if (type === 'LEGAL_ENTITY') {
    return digits.length === 14 && isValidCnpj(digits)
  }
  return digits.length === 11 && isValidCpf(digits)
}

export const identificationSchema = z
  .object({
    type: z.enum(COMPANY_TYPES),
    document: z.string().min(1, 'validation.required'),
    legalName: z.string().min(2, 'validation.min').max(255, 'validation.max'),
    tradeName: z.string().min(2, 'validation.min').max(255, 'validation.max'),
    slug: z
      .string()
      .max(64, 'validation.max')
      .refine((value) => value === '' || SLUG_PATTERN.test(value), 'validation.slug'),
  })
  .refine((value) => documentCheck(value.document, value.type), {
    message: 'validation.document',
    path: ['document'],
  })

export const contactSchema = z.object({
  mainEmail: z.string().min(1, 'validation.required').email('validation.email'),
  phone: z
    .string()
    .refine((value) => value === '' || stripDigits(value).length >= 10, 'validation.phone'),
  cellPhone: z
    .string()
    .refine((value) => value === '' || stripDigits(value).length >= 10, 'validation.phone'),
  website: z.string().refine((value) => value === '' || /^https:\/\/.+/.test(value), 'validation.websiteHttps'),
})

const addressEmpty = (value: {
  zipCode: string
  street: string
  city: string
  state: string
  number: string
  complement: string
  neighborhood: string
  country: string
}): boolean =>
  [value.zipCode, value.street, value.city, value.state, value.number, value.complement, value.neighborhood].every(
    (field) => stripDigits(field) === '' && field.trim() === '',
  )

export const addressSchema = z
  .object({
    zipCode: z.string(),
    street: z.string().max(255, 'validation.max'),
    number: z.string().max(32, 'validation.max'),
    complement: z.string().max(255, 'validation.max'),
    neighborhood: z.string().max(255, 'validation.max'),
    city: z.string().max(128, 'validation.max'),
    state: z.string().max(64, 'validation.max'),
    country: z.string().max(64, 'validation.max'),
  })
  .refine(
    (value) => {
      if (addressEmpty(value)) return true
      return (
        value.street.trim() !== '' &&
        value.city.trim() !== '' &&
        value.state.trim() !== '' &&
        stripDigits(value.zipCode).length === 8
      )
    },
    { message: 'validation.addressIncomplete', path: ['zipCode'] },
  )

export const adminSchema = z
  .object({
    name: z.string().min(2, 'validation.min').max(120, 'validation.max'),
    email: z.string().min(1, 'validation.required').email('validation.email'),
    password: z.string().min(8, 'validation.min').max(128, 'validation.max'),
    confirm: z.string().min(1, 'validation.required'),
    terms: z.literal(true, { errorMap: () => ({ message: 'validation.terms' }) }),
  })
  .refine((value) => passwordScore(value.password) >= 3, {
    message: 'validation.weakPassword',
    path: ['password'],
  })
  .refine((value) => value.password === value.confirm, {
    message: 'validation.match',
    path: ['confirm'],
  })

export type IdentificationDraft = z.infer<typeof identificationSchema>
export type ContactDraft = z.infer<typeof contactSchema>
export type AddressDraft = z.infer<typeof addressSchema>
export type AdminDraft = z.infer<typeof adminSchema>
