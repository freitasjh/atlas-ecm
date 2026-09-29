import { describe, expect, it } from 'vitest'
import { emptyGroupPage, normalizeGroupPage, toFinite } from '@/modules/groups/model/group'

describe('toFinite', () => {
  it('keeps finite numbers and floors paging math downstream', () => {
    expect(toFinite(3)).toBe(3)
    expect(toFinite('7')).toBe(7)
    expect(toFinite(Number.NaN)).toBeNull()
    expect(toFinite(Number.POSITIVE_INFINITY)).toBeNull()
    expect(toFinite('')).toBeNull()
    expect(toFinite(null)).toBeNull()
    expect(toFinite(undefined)).toBeNull()
  })
})

describe('normalizeGroupPage', () => {
  it('keeps a complete flat Spring Page payload untouched', () => {
    const page = normalizeGroupPage({
      content: [{ id: 'g1', name: 'Financeiro', code: 'FINANCEIRO', status: 'ACTIVE', type: 'CUSTOM', memberCount: 2 }],
      totalElements: 1,
      totalPages: 1,
      number: 0,
      size: 20,
    })
    expect(page.content).toHaveLength(1)
    expect(page.content[0]?.code).toBe('FINANCEIRO')
    expect(page.totalElements).toBe(1)
    expect(page.totalPages).toBe(1)
    expect(page.number).toBe(0)
    expect(page.size).toBe(20)
  })

  it('never yields NaN when paging fields are missing', () => {
    const page = normalizeGroupPage({ content: [{ id: 'g1' }] })
    expect(Number.isFinite(page.number)).toBe(true)
    expect(Number.isFinite(page.totalPages)).toBe(true)
    expect(Number.isFinite(page.totalElements)).toBe(true)
    expect(Number.isFinite(page.size)).toBe(true)
    expect(page.totalElements).toBe(1)
    expect(page.totalPages).toBe(1)
  })

  it('reads Spring Data nested page object', () => {
    const page = normalizeGroupPage({
      content: [{ id: 'g1' }, { id: 'g2' }],
      page: { size: 20, number: 0, totalElements: 3, totalPages: 1 },
    })
    expect(page.totalElements).toBe(3)
    expect(page.totalPages).toBe(1)
    expect(page.number).toBe(0)
    expect(page.size).toBe(20)
    expect(page.content).toHaveLength(2)
  })

  it('falls back to pageable.pageNumber/pageSize shape', () => {
    const page = normalizeGroupPage({ content: [], totalElements: 0, pageable: { pageNumber: 2, pageSize: 10 } })
    expect(page.number).toBe(2)
    expect(page.size).toBe(10)
    expect(page.totalPages).toBe(0)
  })

  it('derives totalPages from totalElements/size when absent', () => {
    const page = normalizeGroupPage({ content: [], totalElements: 45, size: 20 })
    expect(page.totalPages).toBe(3)
  })

  it('returns empty page for nullish payloads', () => {
    expect(normalizeGroupPage(null)).toEqual(emptyGroupPage())
    expect(normalizeGroupPage(undefined)).toEqual(emptyGroupPage())
  })
})
