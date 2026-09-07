export function stripDigits(input: string): string {
  return input.replace(/\D/g, '')
}

export function maskCpf(digits: string): string {
  const d = stripDigits(digits).slice(0, 11)
  return d
    .replace(/(\d{3})(\d)/, '$1.$2')
    .replace(/(\d{3})(\d)/, '$1.$2')
    .replace(/(\d{3})(\d{1,2})$/, '$1-$2')
}

export function maskCnpj(digits: string): string {
  const d = stripDigits(digits).slice(0, 14)
  return d
    .replace(/(\d{2})(\d)/, '$1.$2')
    .replace(/(\d{3})(\d)/, '$1.$2')
    .replace(/(\d{3})(\d)/, '$1/$2')
    .replace(/(\d{4})(\d{1,2})$/, '$1-$2')
}

export function maskDocument(digits: string, type: 'LEGAL_ENTITY' | 'INDIVIDUAL'): string {
  return type === 'LEGAL_ENTITY' ? maskCnpj(digits) : maskCpf(digits)
}

export function maskCep(digits: string): string {
  const d = stripDigits(digits).slice(0, 8)
  if (d.length <= 5) return d
  return `${d.slice(0, 5)}-${d.slice(5)}`
}

export function maskPhone(digits: string): string {
  const d = stripDigits(digits).slice(0, 11)
  if (d.length <= 2) return d.length > 0 ? `(${d}` : ''
  if (d.length <= 6) return `(${d.slice(0, 2)}) ${d.slice(2)}`
  if (d.length <= 10) return `(${d.slice(0, 2)}) ${d.slice(2, 6)}-${d.slice(6)}`
  return `(${d.slice(0, 2)}) ${d.slice(2, 7)}-${d.slice(7)}`
}

function checkDigits(base: string, weights: number[]): string {
  let sum = 0
  for (let i = 0; i < weights.length; i++) {
    sum += Number(base[i]) * weights[i]
  }
  const mod = sum % 11
  return mod < 2 ? '0' : String(11 - mod)
}

export function isValidCpf(input: string): boolean {
  const d = stripDigits(input)
  if (d.length !== 11 || /^(\d)\1{10}$/.test(d)) return false
  const d1 = checkDigits(d.slice(0, 9), [10, 9, 8, 7, 6, 5, 4, 3, 2])
  const d2 = checkDigits(d.slice(0, 9) + d1, [11, 10, 9, 8, 7, 6, 5, 4, 3, 2])
  return d === d.slice(0, 9) + d1 + d2
}

export function isValidCnpj(input: string): boolean {
  const d = stripDigits(input)
  if (d.length !== 14 || /^(\d)\1{13}$/.test(d)) return false
  const d1 = checkDigits(d.slice(0, 12), [5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2])
  const d2 = checkDigits(d.slice(0, 12) + d1, [6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2])
  return d === d.slice(0, 12) + d1 + d2
}
