import { ArrowLeft } from 'lucide-react'
import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { LanguageSwitch } from '@/shared/i18n/LanguageSwitch'
import { useT } from '@/shared/i18n/i18n'

export function OpsPilotMark({ className = 'h-6 w-6' }: { className?: string }) {
  return (
    <svg viewBox="0 0 24 24" className={className} aria-hidden>
      <rect x="1.5" y="1.5" width="21" height="21" rx="6.5" fill="#0b6e6e" />
      <rect x="1.5" y="1.5" width="21" height="10.5" rx="6.5" fill="#36b3aa" opacity="0.35" />
      <path d="M7 12.5 10.4 16 17 8.5" fill="none" stroke="#f2b13a" strokeWidth="2.6" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}

/**
 * The frame around every public sign-in page (login, sign-up, forgot / reset password, invitation): a top bar with
 * the OpsPilot logo and "Back to home", both going to the homepage, and, on the login page, the language switch (D-075).
 */
export function AuthFrame({ children, languageSwitch = false }: { children: ReactNode; languageSwitch?: boolean }) {
  const t = useT()
  return (
    <div className="flex min-h-dvh flex-col bg-bg">
      <header className="border-b border-line bg-surface">
        <nav aria-label={t('Main')} className="mx-auto flex h-14 w-full max-w-[1200px] items-center justify-between gap-3 px-4 sm:px-6">
          <div className="flex items-center gap-1 sm:gap-3">
            <Link to="/" className="flex items-center gap-2 rounded-md font-display text-[17px] font-extrabold tracking-tight">
              <OpsPilotMark /> OpsPilot
            </Link>
            <span aria-hidden className="hidden h-5 w-px bg-line sm:block" />
            <Link to="/" className="inline-flex items-center gap-1.5 rounded-md px-2 py-1.5 text-sm font-medium text-fg-2 transition-colors hover:bg-surface-2 hover:text-fg">
              <ArrowLeft className="h-4 w-4" aria-hidden /> {t('Back to home')}
            </Link>
          </div>
          {languageSwitch && <LanguageSwitch compact />}
        </nav>
      </header>
      <main className="flex flex-1 items-center justify-center px-4 py-10">{children}</main>
    </div>
  )
}
