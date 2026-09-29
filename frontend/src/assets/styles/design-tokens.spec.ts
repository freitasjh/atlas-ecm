import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { cwd } from 'node:process'
// @ts-ignore - tailwind.config.js sem declaração de tipos
import tailwindConfig from '../../../tailwind.config.js'

const cssPath = join(cwd(), 'src/assets/styles/main.css')
const css = readFileSync(cssPath, 'utf-8')

function themeExtend(): Record<string, unknown> {
  const theme = (tailwindConfig as unknown as { theme: { extend: Record<string, unknown> } }).theme
  return theme.extend
}

describe('design tokens fase 1', () => {
  it('exposes shadow scale xs-xl', () => {
    const shadows = themeExtend()['boxShadow'] as Record<string, string>
    for (const key of ['xs', 'sm', 'md', 'lg', 'xl']) {
      expect(shadows[key], `shadow-${key}`).toBeTruthy()
    }
  })

  it('exposes radius scale xs-xl', () => {
    const radius = themeExtend()['borderRadius'] as Record<string, string>
    for (const key of ['xs', 'sm', 'md', 'lg', 'xl']) {
      expect(radius[key], `radius-${key}`).toBeTruthy()
    }
  })

  it('exposes type scale DM Sans 28/20/16 + Inter 14/12/11 uppercase tracking', () => {
    const sizes = themeExtend()['fontSize'] as Record<string, unknown>
    expect(sizes['display-2xl']).toBeTruthy()
    expect(sizes['display-xl']).toBeTruthy()
    expect(sizes['display-lg']).toBeTruthy()
    expect(sizes['body']).toBeTruthy()
    expect(sizes['caption']).toBeTruthy()
    expect(sizes['overline']).toBeTruthy()
    const overline = sizes['overline'] as [string, Record<string, string>]
    expect(overline[1]['textTransform']).toBe('uppercase')
    expect(overline[1]['letterSpacing']).toBeTruthy()
  })

  it('defines CSS vars for light + dark (bg/surface/border/fg/muted/success/warning/danger)', () => {
    for (const v of ['--bg', '--surface', '--border', '--fg', '--muted', '--success', '--warning', '--danger']) {
      expect(css.includes(v), v).toBe(true)
    }
    expect(css.includes('.dark')).toBe(true)
  })

  it('keeps class-based dark mode in tailwind config', () => {
    expect((tailwindConfig as unknown as { darkMode: string }).darkMode).toBe('class')
  })
})
