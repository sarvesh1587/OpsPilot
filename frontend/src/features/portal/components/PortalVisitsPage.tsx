import { ArrowLeft } from 'lucide-react'
import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { JobAttachments } from '@/features/attachments/JobAttachments'
import { useMyVisit, useMyVisits } from '@/features/portal/api/portal'
import { toProblem } from '@/shared/api/problem'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { formatDateTime, formatTime } from '@/shared/time'
import { Alert } from '@/shared/ui/forms'
import { Pager, SelectField, StatusBadge } from '@/shared/ui/overlay'
import { LoadingRows, LoadingPage } from '@/shared/ui/Skeleton'
import { t } from '@/shared/i18n/i18n'

const when = (start: string | null | undefined, end: string | null | undefined, tz: string) =>
  start && end ? `${formatDateTime(start, tz)} – ${formatTime(end, tz)}` : t('Time to be confirmed')

export function PortalVisitsPage() {
  const tz = useTimeZone()
  const [status, setStatus] = useState('')
  const [page, setPage] = useState(0)
  const { data, isPending, isError, error } = useMyVisits(status, page)
  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-2xl font-bold">{t('Visits')}</h1>
        <p className="text-sm text-fg-2">{t('Work our technicians do for you.')}</p>
      </div>
      <SelectField
        label="Status"
        value={status}
        onChange={(v) => { setStatus(v); setPage(0) }}
        options={[{ value: '', label: t('All') }, { value: 'OPEN', label: t('Planned') }, { value: 'IN_PROGRESS', label: t('In progress') }, { value: 'COMPLETED', label: t('Completed') }]}
      />
      {isPending && <LoadingRows />}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && data.content.length === 0 && <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-6 py-10 text-center text-fg-2">{t('No visits yet.')}</p>}
      <ul className="divide-y divide-line rounded-lg border border-line bg-surface empty:hidden">
        {data?.content.map((j) => (
          <li key={j.id}>
            <Link to={`/app/portal/work-orders/${j.id}`} className="flex flex-wrap items-center gap-x-3 gap-y-1 px-4 py-3 hover:bg-surface-2">
              <span className="min-w-0 flex-1">
                <span className="block font-medium">{j.title}</span>
                <span className="block text-sm text-fg-2">
                  {j.reference} · {when(j.scheduledStart, j.scheduledEnd, tz)}
                </span>
              </span>
              <StatusBadge status={j.status} />
            </Link>
          </li>
        ))}
      </ul>
      {data && <Pager page={page} totalPages={data.page.totalPages} onChange={setPage} />}
    </div>
  )
}

export function PortalVisitPage() {
  const { id = '' } = useParams()
  const tz = useTimeZone()
  const { data: j, isPending, isError, error } = useMyVisit(id)
  if (isPending) return <LoadingPage />
  if (isError) return <Alert tone="error">{toProblem(error).status === 404 ? t('Visit not found.') : toProblem(error).detail}</Alert>
  return (
    <div className="max-w-2xl space-y-4">
      <Link to="/app/portal/work-orders" className="inline-flex items-center gap-1 text-sm text-primary hover:underline">
        <ArrowLeft className="h-4 w-4" aria-hidden /> {t('Visits')}
      </Link>
      <div>
        <p className="text-sm text-fg-2">
          {j.reference}
          {j.serviceRequestReference && ` · your request ${j.serviceRequestReference}`}
        </p>
        <h1 className="text-2xl font-bold">{j.title}</h1>
        <p className="mt-1">
          <StatusBadge status={j.status} />
        </p>
      </div>
      {j.status === 'COMPLETED' && (
        <Alert tone="success">
          Completed {j.completedAt && formatDateTime(j.completedAt, tz)}.
          {j.completionNotes && <span className="mt-1 block whitespace-pre-line">What was done: {j.completionNotes}</span>}
        </Alert>
      )}
      <dl className="grid gap-3 rounded-lg border border-line bg-surface p-5 text-sm sm:grid-cols-2">
        <div><dt className="text-xs font-semibold uppercase text-fg-2">{t('When')}</dt><dd>{when(j.scheduledStart, j.scheduledEnd, tz)}</dd></div>
        <div><dt className="text-xs font-semibold uppercase text-fg-2">{t('Technician')}</dt><dd>{j.technicians.length ? j.technicians.join(', ') : t('To be assigned')}</dd></div>
        <div><dt className="text-xs font-semibold uppercase text-fg-2">{t('Equipment')}</dt><dd>{j.asset?.name ?? t('Not specified')}</dd></div>
        {j.startedAt && <div><dt className="text-xs font-semibold uppercase text-fg-2">{t('Work started')}</dt><dd>{formatDateTime(j.startedAt, tz)}</dd></div>}
      </dl>
      {j.status !== 'OPEN' && <JobAttachments workOrderId={j.id} canAddPhotos={false} canAddFiles={false} canSign={false} customerView />}
    </div>
  )
}
