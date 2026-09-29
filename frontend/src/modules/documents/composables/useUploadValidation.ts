export const MAX_FILE_BYTES = 25 * 1024 * 1024

export const ALLOWED_EXTENSIONS = ['pdf', 'png', 'jpg', 'jpeg', 'txt', 'docx'] as const

export const ALLOWED_MIME: Record<string, string[]> = {
  pdf: ['application/pdf'],
  png: ['image/png'],
  jpg: ['image/jpeg'],
  jpeg: ['image/jpeg'],
  txt: ['text/plain'],
  docx: ['application/vnd.openxmlformats-officedocument.wordprocessingml.document'],
}

export type UploadValidationError = 'FILE_TOO_LARGE' | 'UNSUPPORTED_MEDIA' | null

export function extensionOf(filename: string): string {
  const parts = filename.toLowerCase().split('.')
  return parts.length > 1 ? (parts[parts.length - 1] ?? '') : ''
}

export function validateFileBasic(file: { name: string; size: number; type: string }): UploadValidationError {
  if (file.size > MAX_FILE_BYTES) return 'FILE_TOO_LARGE'
  if (file.size <= 0) return 'UNSUPPORTED_MEDIA'
  const ext = extensionOf(file.name)
  if (!(ALLOWED_EXTENSIONS as readonly string[]).includes(ext)) return 'UNSUPPORTED_MEDIA'
  const mimes = ALLOWED_MIME[ext] ?? []
  if (file.type && file.type !== '' && !mimes.includes(file.type)) return 'UNSUPPORTED_MEDIA'
  return null
}

function startsWith(bytes: Uint8Array, signature: number[]): boolean {
  if (bytes.length < signature.length) return false
  return signature.every((byte, index) => bytes[index] === byte)
}

export function validateMagicBytes(bytes: Uint8Array, ext: string): boolean {
  if (ext === 'pdf') return startsWith(bytes, [0x25, 0x50, 0x44, 0x46])
  if (ext === 'png') return startsWith(bytes, [0x89, 0x50, 0x4e, 0x47])
  if (ext === 'jpg' || ext === 'jpeg') return startsWith(bytes, [0xff, 0xd8, 0xff])
  if (ext === 'docx') return startsWith(bytes, [0x50, 0x4b, 0x03, 0x04])
  if (ext === 'txt') {
    for (const byte of bytes) {
      if (byte === 0x00) return false
    }
    return true
  }
  return false
}

export async function validateFile(file: File): Promise<UploadValidationError> {
  const basic = validateFileBasic(file)
  if (basic) return basic
  const ext = extensionOf(file.name)
  try {
    const slice = file.slice(0, 16)
    const buffer = await slice.arrayBuffer()
    if (!validateMagicBytes(new Uint8Array(buffer), ext)) return 'UNSUPPORTED_MEDIA'
    return null
  } catch {
    return null
  }
}
