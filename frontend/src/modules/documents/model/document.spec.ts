import { describe, expect, it } from 'vitest'
import {
  emptyDocumentPage,
  metadataTop3,
  normalizeDocument,
  normalizeDocumentPage,
  parseMetadataJson,
} from '@/modules/documents/model/document'

describe('document model', () => {
  it('returns empty page for invalid payloads', () => {
    expect(emptyDocumentPage().content).toEqual([])
    expect(normalizeDocumentPage(null).totalElements).toBe(0)
  })

  it('normalizes paginated payload', () => {
    const page = normalizeDocumentPage({
      content: [{ id: 'd1', title: 'Doc', status: 'DRAFT', currentVersion: 1 }],
      totalElements: 1,
      totalPages: 1,
      number: 0,
      size: 20,
    })
    expect(page.content).toHaveLength(1)
    expect(page.totalElements).toBe(1)
  })

  it('returns top3 metadata entries in stable order', () => {
    const top = metadataTop3({ b: '2', a: '1', d: '4', c: '3' })
    expect(top).toHaveLength(3)
    expect(top[0]).toEqual({ key: 'a', value: '1' })
  })

  it('handles empty metadata', () => {
    expect(metadataTop3(undefined)).toEqual([])
    expect(metadataTop3({})).toEqual([])
  })

  it('parses metadataJson string into metadata object (BUG-004)', () => {
    expect(parseMetadataJson('{"campo":"valor"}')).toEqual({ campo: 'valor' })
    expect(parseMetadataJson('{}')).toBeNull()
    expect(parseMetadataJson('not-json')).toBeNull()
    const doc = normalizeDocument({ id: 'd1', metadataJson: '{"a":"1"}' })
    expect(doc.metadata).toEqual({ a: '1' })
  })
})
