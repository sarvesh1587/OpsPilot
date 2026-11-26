import { Link } from 'react-router'
import { BackendStatusCard } from '@/features/system/components/BackendStatusCard'
import { useNotifications } from '@/features/notifications/api/notifications'
import { OfficeSnapshot } from '@/features/reports/components/OfficeSnapshot'
import { TechnicianToday } from '@/features/technician/components/TechnicianToday'
import { useSessionUser } from '@/shared/auth/AuthProvider'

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
        <h1 className="text-2xl font-bold">Hello, {user.fullName.split(' ')[0]}</h1>
        <p className="mt-1 text-slate-600">{intro[user.role]}</p>
      </div>

      {user.role === 'TECHNICIAN' && <TechnicianToday />}
      {(user.role === 'ADMIN' || user.role === 'MANAGER') && <OfficeSnapshot />}

      <section className="rounded-lg border border-slate-200 bg-white p-5">
        <div className="mb-3 flex items-center justify-between">
          <h2 className="font-semibold">Unread notifications</h2>
          <Link to="/app/notifications" className="text-sm text-blue-600 hover:underline">
            View all
          </Link>
        </div>
        {latest.length === 0 ? (
          <p className="text-sm text-slate-500">You're all caught up.</p>
        ) : (
          <ul className="space-y-2">
            {latest.map((n) => (
              <li key={n.id} className="text-sm">
                <span className="font-medium">{n.title}</span>
                <span className="text-slate-600">: {n.body}</span>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  )
}

export function PlatformOverviewPage() {
  const user = useSessionUser()
  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-2xl font-bold">Platform</h1>
        <p className="text-slate-600">Signed in as {user.email}. Organization management screens come next.</p>
      </div>
      <BackendStatusCard />
    </div>
  )
}
