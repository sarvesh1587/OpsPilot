import { ArrowLeft, Plus } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { useCancelMyRequest, useMyAssets, useMyRequest, useMyRequests, useRaiseRequest } from '@/features/portal/api/portal'
import { actionErrorMessage, toProblem } from '@/shared/api/problem'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { priorityOptions, type Priority } from '@/shared/pickers/data'
import { formatDateTime, todayIn } from '@/shared/time'
import { Alert, Button, TextField } from '@/shared/ui/forms'
import { Pager, SelectField, StatusBadge } from '@/shared/ui/overlay'
import { LoadingRows, LoadingPage } from '@/shared/ui/Skeleton'
import { t } from '@/shared/i18n/i18n'

/** Customer words for the request states. */
const requestStatusText: Record<string, string> = {
  SUBMITTED: 'We have your request and will review it soon.',
  APPROVED: 'Approved. We will schedule a visit.',
  REJECTED: 'Not accepted.',
  CANCELLED: 'Cancelled.',
}

export function PortalRequestsPage() {
  const tz = useTimeZone()
  const [status, setStatus] = useState('')
  const [page, setPage] = useState(0)
  const { data, isPending, isError, error } = useMyRequests(status, page)
  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">{t('Service requests')}</h1>
          <p className="text-sm text-fg-2">{t('Tell us what needs fixing; follow what happens next.')}</p>
        </div>
        <Link to="/app/portal/requests/new" className="inline-flex items-center gap-2 rounded-md bg-primary px-4 py-2 text-sm font-semibold text-on-primary transition-colors hover:bg-primary-hover">
          <Plus className="h-4 w-4" aria-hidden /> {t('New request')}
        </Link>
      </div>
      <SelectField
        label="Status"
        value={status}
        onChange={(v) => { setStatus(v); setPage(0) }}
        options={[{ value: '', label: t('All') }, { value: 'SUBMITTED', label: t('Waiting for review') }, { value: 'APPROVED', label: t('Approved') }, { value: 'REJECTED', label: t('Not accepted') }, { value: 'CANCELLED', label: t('Cancelled') }]}
      />
      {isPending && <LoadingRows />}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && data.content.length === 0 && <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-6 py-10 text-center text-fg-2">{t('No requests yet.')}</p>}
      <ul className="divide-y divide-line rounded-lg border border-line bg-surface empty:hidden">
        {data?.content.map((r) => (
          <li key={r.id}>
            <Link to={`/app/portal/requests/${r.id}`} className="flex flex-wrap items-center gap-x-3 gap-y-1 px-4 py-3 hover:bg-surface-2">
              <span className="min-w-0 flex-1">
                <span className="block font-medium">{r.title}</span>
                <span className="block text-sm text-fg-2">
                  {r.reference} · sent {formatDateTime(r.createdAt, tz)}
                </span>
              </span>
              <StatusBadge status={r.status} />
            </Link>
          </li>
        ))}
      </ul>
      {data && <Pager page={page} totalPages={data.page.totalPages} onChange={setPage} />}
    </div>
  )
}

export function NewPortalRequestPage() {
  const tz = useTimeZone()
  const navigate = useNavigate()
  const raise = useRaiseRequest()
  const { data: assets } = useMyAssets()
  const [f, setF] = useState({ assetId: '', title: '', description: '', priority: 'MEDIUM' as Priority, preferredDate: '' })
  const ready = f.title.trim() && f.description.trim()
  return (
    <div className="max-w-xl space-y-4">
      <Link to="/app/portal/requests" className="inline-flex items-center gap-1 text-sm text-primary hover:underline">
        <ArrowLeft className="h-4 w-4" aria-hidden /> {t('Service requests')}
      </Link>
      <h1 className="text-2xl font-bold">{t('New service request')}</h1>
      <form
        noValidate
        className="space-y-3 rounded-lg border border-line bg-surface p-5"
        onSubmit={(e) => {
          e.preventDefault()
          if (!ready) return
          raise.mutate(
            { assetId: f.assetId || null, title: f.title.trim(), description: f.description.trim(), priority: f.priority, preferredDate: f.preferredDate || null },
            { onSuccess: (r) => navigate(`/app/portal/requests/${r.id}`) },
          )
        }}
      >
        {raise.isError && <Alert tone="error">{actionErrorMessage(raise.error)}</Alert>}
        <SelectField
          label="Which equipment? (optional)"
          value={f.assetId}
          onChange={(assetId) => setF({ ...f, assetId })}
          options={[{ value: '', label: t('Not sure / other') }, ...(assets ?? []).filter((a) => a.status === 'ACTIVE').map((a) => ({ value: a.id, label: [a.name, a.location].filter(Boolean).join(' · ') }))]}
        />
        <TextField label="What is the problem?" name="title" maxLength={150} value={f.title} onChange={(e) => setF({ ...f, title: e.target.value })} />
        <label className="block space-y-1 text-sm">
          <span className="font-medium text-fg">{t('Details')}</span>
          <textarea rows={4} maxLength={4000} value={f.description} onChange={(e) => setF({ ...f, description: e.target.value })} className="field" placeholder={t('What happens, since when, where exactly')} />
        </label>
        <div className="grid gap-3 sm:grid-cols-2">
          <SelectField label="How urgent?" value={f.priority} onChange={(p) => setF({ ...f, priority: p as Priority })} options={priorityOptions} />
          <TextField label="Preferred date (optional)" name="preferredDate" type="date" min={todayIn(tz)} value={f.preferredDate} onChange={(e) => setF({ ...f, preferredDate: e.target.value })} />
        </div>
        <Button type="submit" className="w-full" disabled={!ready} loading={raise.isPending}>
          {t('Send request')}
        </Button>
      </form>
    </div>
  )
}

export function PortalRequestPage() {
  const { id = '' } = useParams()
  const tz = useTimeZone()
  const { data: r, isPending, isError, error } = useMyRequest(id)
  const cancel = useCancelMyRequest()
  if (isPending) return <LoadingPage />
  if (isError) return <Alert tone="error">{toProblem(error).status === 404 ? t('Request not found.') : toProblem(error).detail}</Alert>
  return (
    <div className="max-w-2xl space-y-4">
      <Link to="/app/portal/requests" className="inline-flex items-center gap-1 text-sm text-primary hover:underline">
        <ArrowLeft className="h-4 w-4" aria-hidden /> {t('Service requests')}
      </Link>
      <div>
        <p className="font-mono text-xs text-fg-2">{r.reference}</p>
        <h1 className="text-2xl font-bold">{r.title}</h1>
        <p className="mt-1 flex gap-2">
          <StatusBadge status={r.status} /> <StatusBadge status={r.priority} />
        </p>
      </div>
      {cancel.isError && <Alert tone="error">{actionErrorMessage(cancel.error)}</Alert>}
      <Alert tone={r.status === 'REJECTED' ? 'error' : 'info'}>
        {t(requestStatusText[r.status] ?? '')}
        {r.rejectionReason && ` Reason: ${r.rejectionReason}`}
      </Alert>
      <dl className="grid gap-3 rounded-lg border border-line bg-surface p-5 text-sm sm:grid-cols-2">
        <div><dt className="text-xs font-semibold uppercase text-fg-2">{t('Equipment')}</dt><dd>{r.asset?.name ?? t('Not specified')}</dd></div>
        <div><dt className="text-xs font-semibold uppercase text-fg-2">{t('Preferred date')}</dt><dd>{r.preferredDate ?? t('Any')}</dd></div>
        <div><dt className="text-xs font-semibold uppercase text-fg-2">{t('Sent')}</dt><dd>{formatDateTime(r.createdAt, tz)}</dd></div>
        <div className="sm:col-span-2"><dt className="text-xs font-semibold uppercase text-fg-2">{t('Details')}</dt><dd className="whitespace-pre-line">{r.description}</dd></div>
      </dl>
      {r.status === 'APPROVED' && (
        <p className="text-sm">
          {t('Follow the visit under')} <Link to="/app/portal/work-orders" className="text-primary hover:underline">{t('Visits')}</Link>.
        </p>
      )}
      {r.status === 'SUBMITTED' && (
        <Button variant="ghost" className="text-danger-fg" loading={cancel.isPending} onClick={() => cancel.mutate(r)}>
          {t('Cancel this request')}
        </Button>
      )}
    </div>
  )
}
