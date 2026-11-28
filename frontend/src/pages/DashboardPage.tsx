import { Suspense } from 'react'
import { Link } from 'react-router'
import { useNotifications } from '@/features/notifications/api/notifications'
import { lazyPage } from '@/app/lazyPage'
import { useSessionUser } from '@/shared/auth/AuthProvider'
import { t } from '@/shared/i18n/i18n'

// role-specific parts load only for that role (the office snapshot brings the charts with it)
const OfficeSnapshot = lazyPage(() => import('@/features/reports/components/OfficeSnapshot'), 'OfficeSnapshot')
const TechnicianToday = lazyPage(() => import('@/features/technician/components/TechnicianToday'), 'TechnicianToday')

const intro: Record<string, string> = {
  ADMIN: 'You manage the organization: people, customers, jobs, billing and settings.',
  MANAGER: 'You run day-to-day operations: service requests, work orders, scheduling and stock.',
  TECHNICIAN: 'Your jobs for today and anything waiting for your answer.',
  CUSTOMER: 'Send a service request, follow visits to your site, and see your invoices.',
}

/** First screen after login. Real numbers come from later screens/reports; nothing here is invented. */
export function DashboardPage() {
  const user = useSessionUser()
  const { data } = useNotifications(true, 0)
  const latest = data?.content.slice(0, 5) ?? []

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold">{t('Hello, {name}', { name: user.fullName.split(' ')[0] })}</h1>
        <p className="mt-1 text-fg-2">{t(intro[user.role])}</p>
      </div>

      <Suspense fallback={null}>
        {user.role === 'TECHNICIAN' && <TechnicianToday />}
        {(user.role === 'ADMIN' || user.role === 'MANAGER') && <OfficeSnapshot />}
      </Suspense>

      <section className="rounded-lg border border-line bg-surface p-5">
        <div className="mb-3 flex items-center justify-between">
          <h2 className="font-semibold">{t('Unread notifications')}</h2>
          <Link to="/app/notifications" className="text-sm text-primary hover:underline">
            {t('View all')}
          </Link>
        </div>
        {latest.length === 0 ? (
          <p className="text-sm text-fg-2">{t('You\'re all caught up.')}</p>
        ) : (
          <ul className="space-y-2">
            {latest.map((n) => (
              <li key={n.id} className="text-sm">
                <span className="font-medium">{n.title}</span>
                <span className="text-fg-2">: {n.body}</span>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  )
}
