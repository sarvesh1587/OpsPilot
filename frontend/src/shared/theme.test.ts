import { afterEach, describe, expect, it, vi } from 'vitest'
import { applyTheme, readThemeChoice } from './theme'

function fakeOsDark(dark: boolean) {
  vi.stubGlobal('matchMedia', () => ({ matches: dark, addEventListener() {}, removeEventListener() {} }))
}

describe('theme', () => {
  afterEach(() => {
    localStorage.clear()
    document.documentElement.classList.remove('dark')
    vi.unstubAllGlobals()
  })

  it('follows the device when nothing is chosen', () => {
    fakeOsDark(true)
    applyTheme(readThemeChoice())
    expect(document.documentElement.classList.contains('dark')).toBe(true)
  })

  it('an explicit choice wins over the device', () => {
    fakeOsDark(true)
    localStorage.setItem('opspilot.theme', 'light')
    applyTheme(readThemeChoice())
    expect(document.documentElement.classList.contains('dark')).toBe(false)
  })

  it('falls back to the device setting when storage is blocked', () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new Error('blocked')
    })
    expect(readThemeChoice()).toBe('system')
  })

  it('ignores junk in storage', () => {
    localStorage.setItem('opspilot.theme', 'purple')
    expect(readThemeChoice()).toBe('system')
  })
})
