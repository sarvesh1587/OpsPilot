import { Link } from 'react-router'
import { useMyAssets } from '@/features/portal/api/portal'
import { toProblem } from '@/shared/api/problem'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { todayIn } from '@/shared/time'
import { Alert } from '@/shared/ui/forms'
import { StatusBadge } from '@/shared/ui/overlay'

export function PortalEquipmentPage() {
  const tz = useTimeZone()
  const today = todayIn(tz)
  const { data, isPending, isError, error } = useMyAssets()
  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-2xl font-bold">Your equipment</h1>
        <p className="text-sm text-slate-600">What we look after for you. Something wrong? <Link to="/app/portal/requests/new" className="text-blue-600 hover:underline">Send a request</Link>.</p>
      </div>
      {isPending && <p className="text-slate-500">Loading…</p>}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && data.length === 0 && <p className="rounded-lg border border-dashed border-slate-300 p-6 text-center text-slate-500">No equipment registered yet.</p>}
      <ul className="grid gap-3 sm:grid-cols-2">
        {data?.map((a) => (
          <li key={a.id} className="space-y-1 rounded-lg border border-slate-200 bg-white p-4 text-sm">
            <div className="flex items-start justify-between gap-2">
              <span className="font-semibold">{a.name}</span>
              {a.status !== 'ACTIVE' && <StatusBadge status={a.status} />}
            </div>
            <p className="text-slate-600">{[a.category, a.manufacturer, a.model].filter(Boolean).join(' · ')}</p>
            {a.location && <p className="text-slate-600">{a.location}</p>}
            {a.serialNumber && <p className="text-slate-500">S/N {a.serialNumber}</p>}
            {a.warrantyExpiresOn && (
              <p className={a.warrantyExpiresOn < today ? 'text-slate-500' : 'text-green-700'}>
                Warranty {a.warrantyExpiresOn < today ? 'ended' : 'until'} {a.warrantyExpiresOn}
              </p>
            )}
          </li>
        ))}
      </ul>
    </div>
  )
}
