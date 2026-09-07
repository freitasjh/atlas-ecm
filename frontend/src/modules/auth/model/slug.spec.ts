import { describe, expect, it } from 'vitest'
import { isValidSlug, slugify } from '@/modules/auth/model/slug'

describe('slug utils', () => {
  it('derives slug stripping accents', () => {
    expect(slugify('Caça Rápida LTDA!')).toBe('caca-rapida-ltda')
  })

  it('accepts valid slugs', () => {
    expect(isValidSlug('atlas-ltda')).toBe(true)
  })

  it('rejects short slugs', () => {
    expect(isValidSlug('ab')).toBe(false)
  })
})
