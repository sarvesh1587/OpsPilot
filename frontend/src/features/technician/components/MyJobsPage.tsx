import { ChevronRight } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router'
import { useMyJobs } from '@/features/technician/api/technician'
import { toProblem } from '@/shared/api/problem'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { formatDateTime } from '@/shared/time'
import { Alert } from '@/shared/ui/forms'
import { Pager, StatusBadge } from '@/shared/ui/overlay'

const tabs = [
  { value: 'OPEN', label: 'To do' },
  { value: 'IN_PROGRESS', label: 'In progress' },
  { value: 'COMPLETED', label: 'Done' },
]

/** Phone-first list of the technician's own jobs. New assignments say "Needs your answer". */
export function MyJobsPage() {
  const tz = useTimeZone()
  const [status, setStatus] = useState('OPEN')
  const [page, setPage] = useState(0)
  const { data, isPending, isError, error } = useMyJobs(status, page)

  return (
    <div className="space-y-4">
      <h1 className="text-2xl font-bold">My jobs</h1>
      <div role="tablist" aria-label="Job status" className="flex rounded-lg bg-slate-100 p-1 text-sm font-medium">
        {tabs.map((t) => (
          <button
            key={t.value}
            role="tab"
            aria-selected={status === t.value}
            onClick={() => { setStatus(t.value); setPage(0) }}
            className={`flex-1 rounded-md px-3 py-2 ${status === t.value ? 'bg-white shadow-sm' : 'text-slate-600'}`}
          >
            {t.label}
          </button>
        ))}
      </div>
      {isPending && <p className="text-slate-500">Loading…</p>}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && data.content.length === 0 && (
        <p className="rounded-lg border border-dashed border-slate-300 p-6 text-center text-slate-500">Nothing here right now.</p>
      )}
      <ul className="space-y-3">
        {data?.content.map((j) => (
          <li key={j.id}>
            <Link to={`/app/technician/jobs/${j.id}`} className="flex items-center gap-3 rounded-lg border border-slate-200 bg-white p-4 hover:bg-slate-50">
              <span className="min-w-0 flex-1 space-y-1">
                <span className="flex flex-wrap items-center gap-2">
                  {j.myAssignment === 'PENDING' && <span className="rounded-full bg-amber-100 px-2 py-0.5 text-xs font-semibold text-amber-800">Needs your answer</span>}
                  <StatusBadge status={j.priority} />
                </span>
                <span className="block font-semibold">{j.title}</span>
                <span className="block text-sm text-slate-600">
                  {j.customerName}
                  {j.assetName && ` · ${j.assetName}`}
                </span>
                <span className="block text-sm text-slate-500">
                  {j.reference} · {j.scheduledStart ? formatDateTime(j.scheduledStart, tz) : 'Time not set yet'}
                </span>
              </span>
              <ChevronRight className="h-5 w-5 shrink-0 text-slate-400" aria-hidden />
            </Link>
          </li>
        ))}
      </ul>
      {data && <Pager page={page} totalPages={data.page.totalPages} onChange={setPage} />}
    </div>
  )
}
