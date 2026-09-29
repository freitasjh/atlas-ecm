import { describe, expect, it, vi } from 'vitest'
import {
  extensionOf,
  validateFileBasic,
  validateMagicBytes,
} from '@/modules/documents/composables/useUploadValidation'

describe('useUploadValidation', () => {
  it('rejects files over 25 MB', () => {
    expect(validateFileBasic({ name: 'a.pdf', size: 26 * 1024 * 1024, type: 'application/pdf' })).toBe('FILE_TOO_LARGE')
  })

  it('rejects disallowed extensions', () => {
    expect(validateFileBasic({ name: 'evil.exe', size: 100, type: 'application/x-msdownload' })).toBe('UNSUPPORTED_MEDIA')
  })

  it('rejects mime mismatch', () => {
    expect(validateFileBasic({ name: 'doc.pdf', size: 100, type: 'image/png' })).toBe('UNSUPPORTED_MEDIA')
  })

  it('accepts allowed files', () => {
    expect(validateFileBasic({ name: 'doc.pdf', size: 100, type: 'application/pdf' })).toBeNull()
  })

  it('validates magic bytes for pdf/png/jpeg/docx/txt', () => {
    expect(validateMagicBytes(new Uint8Array([0x25, 0x50, 0x44, 0x46]), 'pdf')).toBe(true)
    expect(validateMagicBytes(new Uint8Array([0x89, 0x50, 0x4e, 0x47]), 'png')).toBe(true)
    expect(validateMagicBytes(new Uint8Array([0xff, 0xd8, 0xff, 0xe0]), 'jpg')).toBe(true)
    expect(validateMagicBytes(new Uint8Array([0x50, 0x4b, 0x03, 0x04]), 'docx')).toBe(true)
    expect(validateMagicBytes(new Uint8Array([0x68, 0x69]), 'txt')).toBe(true)
    expect(validateMagicBytes(new Uint8Array([0x00, 0x01]), 'txt')).toBe(false)
    expect(validateMagicBytes(new Uint8Array([0x4d, 0x5a]), 'pdf')).toBe(false)
  })

  it('extracts extensions case-insensitively', () => {
    expect(extensionOf('DOC.PDF')).toBe('pdf')
    expect(extensionOf('noext')).toBe('')
  })

  it('debounce helper waits 300ms', async () => {
    vi.useFakeTimers()
    const { useDebouncedSearch } = await import('@/modules/documents/composables/useDebouncedSearch')
    const fn = vi.fn()
    const { trigger } = useDebouncedSearch(fn, 300)
    trigger()
    trigger()
    expect(fn).not.toHaveBeenCalled()
    vi.advanceTimersByTime(300)
    expect(fn).toHaveBeenCalledTimes(1)
    vi.useRealTimers()
  })
})
