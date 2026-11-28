import { useSyncExternalStore } from 'react'
import { hi } from './hi'

/**
 * Screen language, chosen per user (D-080). The English text itself is the key ("gettext style"): code stays
 * readable, and a sentence without a Hindi entry simply shows in English instead of breaking.
 * Variables: t('Uploading {n} files…', { n: 3 }).
 * The language lives in a tiny module store, so plain functions (toasts) can translate too.
 */
export type Lang = 'en' | 'hi'
export const languages: { value: Lang; label: string }[] = [
  { value: 'en', label: 'English' },
  { value: 'hi', label: 'हिन्दी' },
]

const KEY = 'opspilot.language'
const listeners = new Set<() => void>()

function initial(): Lang {
  try {
    const saved = localStorage.getItem(KEY)
    if (saved === 'en' || saved === 'hi') return saved
  } catch {
    // storage blocked: fall through
  }
  return typeof navigator !== 'undefined' && navigator.language?.toLowerCase().startsWith('hi') ? 'hi' : 'en'
}

let current: Lang = initial()
if (typeof document !== 'undefined') document.documentElement.lang = current

export function getLang(): Lang {
  return current
}

export function setLang(lang: Lang) {
  if (lang === current) return
  current = lang
  try {
    localStorage.setItem(KEY, lang)
  } catch {
    // not remembered on this device; the account still keeps it
  }
  document.documentElement.lang = lang
  listeners.forEach((l) => l())
}

function subscribe(listener: () => void) {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

export function t(text: string, vars?: Record<string, string | number>): string {
  const s = current === 'hi' ? (hi[text] ?? text) : text
  return vars ? s.replace(/\{(\w+)\}/g, (m, k: string) => (k in vars ? String(vars[k]) : m)) : s
}

/** Re-renders the component when the language changes. */
export function useLang(): Lang {
  return useSyncExternalStore(subscribe, getLang, getLang)
}

export function useT() {
  useLang()
  return t
}

/** Locale for Intl date and number formatting. */
export const locale = () => (current === 'hi' ? 'hi-IN' : undefined)

/** Translates plain-text children; anything else (elements, numbers) passes through. */
export const tx = <T,>(node: T): T | string => (typeof node === 'string' ? t(node) : node)
