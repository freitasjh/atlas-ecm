import { describe, expect, it } from 'vitest'
import { scorePassword } from '@/modules/users/composables/usePasswordStrength'

describe('scorePassword', () => {
  it('scores 0 for empty or short passwords', () => {
    expect(scorePassword('')).toBe(0)
    expect(scorePassword('Ab1!')).toBe(0)
  })

  it('scores length-only password as 1', () => {
    expect(scorePassword('abcdefghij')).toBe(1)
  })

  it('adds one point per class: upper, digit, symbol', () => {
    expect(scorePassword('Abcdefghij')).toBe(2)
    expect(scorePassword('Abcdefghi1')).toBe(3)
    expect(scorePassword('Abcdefg1!x')).toBe(4)
  })

  it('caps at 4 for long complex passwords', () => {
    expect(scorePassword('AAbb11!!ccdd')).toBe(4)
  })
})
