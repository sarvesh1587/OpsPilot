import { Languages } from 'lucide-react'
import { useState } from 'react'
import { httpClient } from '@/shared/api/httpClient'
import { useAuth } from '@/shared/auth/AuthProvider'
import { sessionUserSchema } from '@/shared/auth/types'
import { showToast } from '@/shared/ui/toast'
import { languages, setLang, t, useLang, type Lang } from './i18n'

/**
 * Switches English / हिन्दी. Signed in: saved on the account, so it follows the user to their phone (D-080).
 * On the login page: remembered on this device only.
 */
export function LanguageSwitch({ className = "", compact = false }: { className?: string; compact?: boolean }) {
  const lang = useLang()
  const { state, updateUser } = useAuth()
  const [busy, setBusy] = useState(false)
  const other: Lang = lang === 'hi' ? 'en' : 'hi'
  const label = languages.find((l) => l.value === other)!.label

  const change = async () => {
    if (state.status !== 'authenticated') {
      setLang(other)
      return
    }
    setBusy(true)
    try {
      const { data } = await httpClient.put('/v1/auth/me/language', { language: other })
      const user = sessionUserSchema.parse(data)
      setLang(other)
      updateUser?.(user)
    } catch {
      showToast(t('Could not change the language. Try again.'), 'error')
    } finally {
      setBusy(false)
    }
  }

  return (
    <button type="button" onClick={() => void change()} disabled={busy} lang={other}
      aria-label={other === 'hi' ? 'हिन्दी में देखें (Switch to Hindi)' : 'Switch to English (अंग्रेज़ी में देखें)'}
      className={`inline-flex items-center gap-1.5 rounded-md px-2.5 py-1.5 text-sm font-medium text-fg-2 hover:bg-surface-2 hover:text-fg disabled:opacity-50 ${className}`}>
      <Languages className="h-4 w-4" aria-hidden /> <span className={compact ? "hidden sm:inline" : ""}>{label}</span>
    </button>
  )
}
