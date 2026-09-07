const I18N_PREFIXES = ['auth.', 'company.', 'validation.', 'common.', 'dashboard.', 'notFound.', 'nav.'] as const

export function isI18nKey(raw: string): boolean {
  if (!raw) return false
  return I18N_PREFIXES.some((prefix) => raw.startsWith(prefix))
}
