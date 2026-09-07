export const SLUG_PATTERN = /^[a-z0-9-]{3,64}$/

export function slugify(input: string): string {
  return input
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .replace(/-{2,}/g, '-')
}

export function isValidSlug(slug: string): boolean {
  return SLUG_PATTERN.test(slug)
}
