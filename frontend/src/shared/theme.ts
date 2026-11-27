import { useEffect, useState } from 'react'

export type ThemeChoice = 'system' | 'light' | 'dark'
const KEY = 'opspilot.theme'

/** Stored choice; storage can be blocked (private mode), so every access is guarded and "system" is the fallback. */
export function readThemeChoice(): ThemeChoice {
  try {
    const v = localStorage.getItem(KEY)
    return v === 'light' || v === 'dark' ? v : 'system'
  } catch {
    return 'system'
  }
}

const media = () => window.matchMedia?.('(prefers-color-scheme: dark)')

export function applyTheme(choice: ThemeChoice) {
  const dark = choice === 'dark' || (choice === 'system' && !!media()?.matches)
  document.documentElement.classList.toggle('dark', dark)
}

/** Current choice + setter; also follows the OS setting live while the choice is "system". */
export function useTheme() {
  const [choice, setChoice] = useState<ThemeChoice>(readThemeChoice)
  useEffect(() => {
    applyTheme(choice)
    try {
      if (choice === 'system') localStorage.removeItem(KEY)
      else localStorage.setItem(KEY, choice)
    } catch {
      /* not saved; still applied for this visit */
    }
    if (choice !== 'system') return
    const m = media()
    const onChange = () => applyTheme('system')
    m?.addEventListener?.('change', onChange)
    return () => m?.removeEventListener?.('change', onChange)
  }, [choice])
  return { choice, setChoice }
}
