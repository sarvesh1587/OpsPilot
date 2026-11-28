import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { actionErrorMessage, toProblem } from '@/shared/api/problem'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { formatMoney } from '@/shared/money'
import { formatDateTime } from '@/shared/time'
import { Alert, Button } from '@/shared/ui/forms'
import { Dialog, Pager, StatusBadge } from '@/shared/ui/overlay'
import { LoadingPage, LoadingRows } from '@/shared/ui/Skeleton'
import { shownStatus, useApproveQuote, useDeclineQuote, useMyQuote, useMyQuotes } from './api'
import { QuoteLinesTable } from './QuoteLinesTable'
import { billingTabs, PortalTabs } from '@/features/portal/components/PortalTabs'
import { t } from '@/shared/i18n/i18n'

export function PortalQuotesPage() {
  const [page, setPage] = useState(0)
  const { data, isPending, isError, error } = useMyQuotes(page)
  return (
    <div className="space-y-4">
      <PortalTabs tabs={billingTabs} />
      <div>
        <h1 className="text-2xl font-bold">{t('Quotes')}</h1>
        <p className="text-sm text-fg-2">{t('Prices for work we propose. Approve one and we schedule the job.')}</p>
      </div>
      {isPending && <LoadingRows />}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && data.content.length === 0 && <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-6 py-10 text-center text-fg-2">{t('No quotes yet.')}</p>}
      <ul className="divide-y divide-line rounded-lg border border-line bg-surface empty:hidden">
        {data?.content.map((q) => (
          <li key={q.id}>
            <Link to={`/app/portal/quotes/${q.id}`} className="flex flex-wrap items-center gap-x-3 gap-y-1 px-4 py-3 text-sm hover:bg-surface-2">
              <span className="min-w-0 flex-1">
                <span className="block font-medium">{q.title}</span>
                <span className="block text-fg-2">{q.reference} · valid until {q.validUntil}</span>
              </span>
              <span className="font-semibold">{formatMoney(q.total, q.currency)}</span>
              <StatusBadge status={q.status === 'SENT' && !q.expired ? 'PENDING' : shownStatus(q)} />
            </Link>
          </li>
        ))}
      </ul>
      {data && <Pager page={page} totalPages={data.page.totalPages} onChange={setPage} />}
    </div>
  )
}

export function PortalQuotePage() {
  const { id = '' } = useParams()
  const tz = useTimeZone()
  const { data: q, isPending, isError, error } = useMyQuote(id)
  const approve = useApproveQuote()
  const [declining, setDeclining] = useState(false)
  if (isPending) return <LoadingPage />
  if (isError) return <Alert tone="error">{toProblem(error).status === 404 ? t('Quote not found.') : toProblem(error).detail}</Alert>
  const open = q.status === 'SENT' && !q.expired
  return (
    <div className="max-w-2xl space-y-4">
      <Link to="/app/portal/quotes" className="text-sm text-primary hover:underline">← {t('Quotes')}</Link>
      <div>
        <p className="text-sm text-fg-2">{q.reference}{q.asset && ` · ${q.asset.name}`}</p>
        <h1 className="text-2xl font-bold">{q.title}</h1>
        <p className="mt-1"><StatusBadge status={open ? 'PENDING' : shownStatus(q)} /></p>
      </div>
      {approve.isError && <Alert tone="error">{actionErrorMessage(approve.error)}</Alert>}
      {open && <Alert tone="info">{t('Please approve or decline by {date}.', { date: q.validUntil })}</Alert>}
      {q.expired && <Alert tone="error">{t('This quote expired on {date}. Ask us for a new one if you still want the work.', { date: q.validUntil })}</Alert>}
      {q.status === 'APPROVED' && <Alert tone="success">{t('You approved this on {date}. We will schedule the visit.', { date: q.decidedAt ? formatDateTime(q.decidedAt, tz) : '' })}</Alert>}
      {q.status === 'DECLINED' && <Alert tone="info">{t('You declined this. Reason:')} {q.declineReason}</Alert>}
      {q.status === 'CANCELLED' && <Alert tone="info">{t('We withdrew this quote.')}</Alert>}
      <QuoteLinesTable q={q} />
      {q.notes && <p className="whitespace-pre-line rounded-lg border border-line bg-surface p-4 text-sm">{q.notes}</p>}
      {open && (
        <div className="flex gap-2">
          <Button variant="secondary" className="flex-1" onClick={() => setDeclining(true)}>{t('Decline')}</Button>
          <Button className="flex-1" loading={approve.isPending} onClick={() => approve.mutate(q.id)}>{t('Approve {amount}', { amount: formatMoney(q.total, q.currency) })}</Button>
        </div>
      )}
      {declining && <DeclineDialog id={q.id} onClose={() => setDeclining(false)} />}
    </div>
  )
}

function DeclineDialog({ id, onClose }: { id: string; onClose: () => void }) {
  const decline = useDeclineQuote()
  const [reason, setReason] = useState('')
  return (
    <Dialog open onClose={onClose} title={t('Decline the quote')}>
      {decline.isError && <Alert tone="error">{actionErrorMessage(decline.error)}</Alert>}
      <label className="block space-y-1 text-sm">
        <span className="font-medium text-fg">{t('Tell us why, so we can do better')}</span>
        <textarea rows={3} maxLength={1000} value={reason} onChange={(e) => setReason(e.target.value)} className="field" />
      </label>
      <Button className="w-full" disabled={!reason.trim()} loading={decline.isPending} onClick={() => decline.mutate({ id, reason: reason.trim() }, { onSuccess: onClose })}>
        {t('Decline quote')}
      </Button>
    </Dialog>
  )
}
