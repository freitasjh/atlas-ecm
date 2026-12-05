import { describe, expect, it } from 'vitest'
import {
  emptyTypePage,
  normalizeDocumentType,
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

  it('converts backend fields wire into schema fields', () => {
    const page = normalizeTypePage({
      content: [{
        id: 't1', code: 'QA', name: 'QA', status: 'ACTIVE', fieldCount: 1,
        fields: [{ key: 'departamento', label: 'Departamento', fieldType: 'TEXT', required: false }],
      }],
    })
    expect(page.content[0].schema.fields).toEqual([
      { key: 'departamento', label: 'Departamento', type: 'TEXT', required: false, options: undefined, inherited: false, originTypeId: null },
    ])
  })

  it('propagates inherited from the backend field wire', () => {
    const type = normalizeDocumentType({
      fields: [
        { key: 'proprio', label: 'Próprio', fieldType: 'TEXT', required: false },
        { key: 'herdado', label: 'Herdado', fieldType: 'DATE', required: true, inherited: true, originTypeId: 'origin' },
      ],
    })
    expect(type.schema.fields.map((field) => field.inherited)).toEqual([false, true])
    expect(type.schema.fields.map((field) => field.originTypeId)).toEqual([null, 'origin'])
  })

  it('returns empty schema when type has neither schema nor fields', () => {
    expect(normalizeDocumentType({ id: 't1', code: 'QA', name: 'QA', status: 'ACTIVE' }).schema.fields).toEqual([])
    expect(normalizeDocumentType(null).schema.fields).toEqual([])
  })

  it('converts enum options from backend string into array', () => {
    const type = normalizeDocumentType({
      fields: [{ key: 'prioridade', label: 'Prioridade', fieldType: 'ENUM', required: true, options: 'ALTA,BAIXA' }],
    })
    expect(type.schema.fields[0].options).toEqual(['ALTA', 'BAIXA'])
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
