export type ConflictField = 'document' | 'email' | 'slug'

export function parseFieldErrors(message: string): Record<string, string> {
  const result: Record<string, string> = {}
  for (const part of message.split(';')) {
    const separator = part.indexOf(':')
    if (separator <= 0) continue
    const field = part.slice(0, separator).trim()
    const detail = part.slice(separator + 1).trim()
    if (field && detail && !(field in result)) {
      result[field] = detail
    }
  }
  return result
}

export function inferConflictField(message: string): ConflictField | null {
  const normalized = message.toLowerCase()
  if (normalized.includes('slug')) return 'slug'
  if (normalized.includes('e-mail') || normalized.includes('email') || normalized.includes('user')) return 'email'
  if (normalized.includes('document') || normalized.includes('company')) return 'document'
  return null
}

function normalizeField(field: string): string {
  return field.replace(/^(company\.|admin\.|address\.)+/, '')
}

export function fieldStep(field: string): number {
  const name = normalizeField(field).toLowerCase()
  if (['legalname', 'tradename', 'document', 'slug', 'type'].includes(name)) return 0
  if (['mainemail', 'phone', 'cellphone', 'website'].includes(name)) return 1
  if (['zipcode', 'street', 'number', 'complement', 'neighborhood', 'city', 'state', 'country'].includes(name)) return 2
  if (['name', 'email', 'password', 'confirm', 'terms'].includes(name)) return 3
  return 0
}

export function conflictStep(field: ConflictField): number {
  // Backend POST /internal/registrations 409 shapes (RegistrationService.java):
  // "Company already exists" (document dup) -> step 0 identification;
  // "User already exists" (admin e-mail dup) -> step 3 access (NOT step 1
  // contact mainEmail — that field never 409s on this endpoint).
  if (field === 'document' || field === 'slug') return 0
  return 3
}
