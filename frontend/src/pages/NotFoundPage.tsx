import { Link } from 'react-router'
import { t } from '@/shared/i18n/i18n'

export function NotFoundPage() {
  return (
    <div className="flex min-h-screen flex-col items-center justify-center gap-2 bg-bg px-4 text-center">
      <h1 className="text-2xl font-bold">{t('Page not found')}</h1>
      <Link to="/" className="text-primary underline">
        {t('Back to home')}
      </Link>
    </div>
  )
}

/** Inside the app layout: a route that has no screen yet. */
export function ComingSoonPage() {
  return (
    <div className="space-y-2">
      <h1 className="text-2xl font-bold">{t('Not available yet')}</h1>
      <p className="text-fg-2">{t('This screen is part of a later milestone.')}</p>
      <Link to="/app" className="text-primary underline">
        {t('Back to dashboard')}
      </Link>
    </div>
  )
}
