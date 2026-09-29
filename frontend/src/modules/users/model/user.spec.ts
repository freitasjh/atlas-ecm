import { describe, expect, it } from 'vitest'
import { emptyUserPage, normalizeUserPage } from '@/modules/users/model/user'

describe('normalizeUserPage', () => {
  it('keeps a complete Spring Page payload untouched', () => {
    const page = normalizeUserPage({ content: [{ id: 'm1' }], totalElements: 1, totalPages: 1, number: 0, size: 20 })
    expect(page.content).toHaveLength(1)
    expect(page.totalElements).toBe(1)
    expect(page.totalPages).toBe(1)
    expect(page.number).toBe(0)
    expect(page.size).toBe(20)
  })

  it('never yields NaN when paging fields are missing', () => {
    const page = normalizeUserPage({ content: [{ id: 'm1' }] })
    expect(Number.isFinite(page.number)).toBe(true)
    expect(Number.isFinite(page.totalPages)).toBe(true)
    expect(Number.isFinite(page.totalElements)).toBe(true)
    expect(Number.isFinite(page.size)).toBe(true)
    expect(page.totalElements).toBe(1)
    expect(page.totalPages).toBe(1)
  })

  it('falls back to pageable.pageNumber/pageSize shape', () => {
    const page = normalizeUserPage({ content: [], totalElements: 0, pageable: { pageNumber: 2, pageSize: 10 } })
    expect(page.number).toBe(2)
    expect(page.size).toBe(10)
    expect(page.totalPages).toBe(0)
  })

  it('returns empty page for nullish payloads', () => {
    expect(normalizeUserPage(null)).toEqual(emptyUserPage())
    expect(normalizeUserPage(undefined)).toEqual(emptyUserPage())
  })

  it('derives totalPages from totalElements/size when absent', () => {
    const page = normalizeUserPage({ content: [], totalElements: 45, size: 20 })
    expect(page.totalPages).toBe(3)
  })

  it('reads Spring Data nested page object (P1-A regression)', () => {
    const page = normalizeUserPage({
      content: [{ id: 'm1' }, { id: 'm2' }],
      page: { size: 20, number: 0, totalElements: 3, totalPages: 1 },
    })
    expect(page.totalElements).toBe(3)
    expect(page.totalPages).toBe(1)
    expect(page.number).toBe(0)
    expect(page.size).toBe(20)
    expect(page.content).toHaveLength(2)
  })

  it('returns totalPages 0 when nested page reports zero elements', () => {
    const page = normalizeUserPage({
      content: [],
      page: { size: 20, number: 0, totalElements: 0, totalPages: 0 },
    })
    expect(page.totalElements).toBe(0)
    expect(page.totalPages).toBe(0)
  })
})
