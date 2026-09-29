import { describe, expect, it } from 'vitest'
import {
  emptyTypePage,
  normalizeTypePage,
  normalizeUpperSnake,
  type DocumentType,
} from '@/modules/types/model/documentType'

describe('documentType model', () => {
  it('normalizes UPPER_SNAKE removing accents and separators', () => {
    expect(normalizeUpperSnake('contrato-x')).toBe('CONTRATO_X')
    expect(normalizeUpperSnake('contrato prestação!')).toBe('CONTRATO_PRESTACAO')
    expect(normalizeUpperSnake('  NF-e 2024 ')).toBe('NF_E_2024')
  })

  it('returns empty page for invalid payloads', () => {
    expect(emptyTypePage().content).toEqual([])
    expect(normalizeTypePage(null).totalElements).toBe(0)
    expect(normalizeTypePage({ content: [{ id: '1' }] }).content).toHaveLength(1)
  })

  it('clamps pagination numbers to safe values', () => {
    const page = normalizeTypePage({ content: [], totalElements: 0, number: -5, size: 0 })
    expect(page.number).toBe(0)
    expect(page.size).toBe(20)
  })

  it('keeps DocumentType shape with schema fields', () => {
    const type: DocumentType = {
      id: 't1',
      code: 'CONTRATO',
      name: 'Contrato',
      description: null,
      status: 'ACTIVE',
      schema: { fields: [{ key: 'numero', label: 'Número', type: 'TEXT', required: true }] },
      documentCount: 0,
    }
    expect(type.schema.fields[0].required).toBe(true)
  })
})
