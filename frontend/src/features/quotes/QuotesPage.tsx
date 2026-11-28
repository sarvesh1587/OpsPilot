import { Plus, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { actionErrorMessage, toProblem } from '@/shared/api/problem'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { formatMoney } from '@/shared/money'
import { AssetSelect, CustomerPicker, TechnicianChecklist, type NamedRef } from '@/shared/pickers/pickers'
import { addDays, formatDateTime, todayIn } from '@/shared/time'
import { Alert, Button, TextField } from '@/shared/ui/forms'
import { Dialog, Pager, SelectField, StatusBadge } from '@/shared/ui/overlay'
import { SearchBox } from '@/shared/ui/SearchBox'
import { LoadingPage, LoadingRows } from '@/shared/ui/Skeleton'
import { useDebounced } from '@/shared/useDebounced'
import {
  shownStatus, useCancelQuote, useCreateQuote, useQuote, useQuotes, useQuoteToJob, useSendQuote, useUpdateQuote, type Quote, type SaveQuote,
} from './api'
import { QuoteLinesTable } from './QuoteLinesTable'

export function QuotesPage() {
  const [search, setSearch] = useState('')
  const q = useDebounced(search.trim())
  const [f, setF] = useState({ status: '', page: 0 })
  const { data, isPending, isError, error } = useQuotes({ ...f, q })
  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">Quotes</h1>
          <p className="text-sm text-fg-2">Price the work first. The customer approves it in their portal, then it becomes a job.</p>
        </div>
        <Link to="/app/quotes/new" className="inline-flex items-center gap-2 rounded-md bg-primary px-4 py-2 text-sm font-semibold text-on-primary hover:bg-primary-hover">
          <Plus className="h-4 w-4" aria-hidden /> New quote
        </Link>
      </div>
      <div className="flex flex-wrap items-end gap-3">
        <SearchBox value={search} onChange={(v) => { setSearch(v); setF({ ...f, page: 0 }) }} placeholder="Quote number, title or customer" />
        <SelectField label="Status" value={f.status} onChange={(status) => setF({ status, page: 0 })}
          options={[{ value: '', label: 'All' }, { value: 'DRAFT', label: 'Draft' }, { value: 'SENT', label: 'Waiting for the customer' }, { value: 'APPROVED', label: 'Approved' }, { value: 'DECLINED', label: 'Declined' }, { value: 'CANCELLED', label: 'Cancelled' }]} />
      </div>
      {isPending && <LoadingRows />}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && data.content.length === 0 && <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-6 py-10 text-center text-fg-2">No quotes here yet.</p>}
      <ul className="divide-y divide-line rounded-lg border border-line bg-surface empty:hidden">
        {data?.content.map((x) => (
          <li key={x.id}>
            <Link to={`/app/quotes/${x.id}`} className="flex flex-wrap items-center gap-x-3 gap-y-1 px-4 py-3 text-sm hover:bg-surface-2">
              <span className="min-w-0 flex-1">
                <span className="block font-medium">{x.reference} · {x.title}</span>
                <span className="block text-fg-2">{x.customer.name} · valid until {x.validUntil}</span>
              </span>
              <span className="font-semibold">{formatMoney(x.total, x.currency)}</span>
              <StatusBadge status={shownStatus(x)} />
            </Link>
          </li>
        ))}
      </ul>
      {data && <Pager page={f.page} totalPages={data.page.totalPages} onChange={(page) => setF({ ...f, page })} />}
    </div>
  )
}

interface EditLine { description: string; quantity: string; unitPrice: string; taxRate: string }
const blankLine = (): EditLine => ({ description: '', quantity: '1', unitPrice: '', taxRate: '18' })
const num = /^\d+(\.\d{1,3})?$/
const price = /^\d+(\.\d{1,2})?$/
const lineOk = (l: EditLine) =>
  l.description.trim().length > 0 && num.test(l.quantity) && Number(l.quantity) > 0 && price.test(l.unitPrice) && (l.taxRate === '' || (price.test(l.taxRate) && Number(l.taxRate) <= 100))

export function NewQuotePage() {
  return <QuoteEditor />
}

/** One form for a new quote and for a draft. A quote that was sent is read-only (the customer may be reading it). */
function QuoteEditor({ quote }: { quote?: Quote }) {
  const tz = useTimeZone()
  const navigate = useNavigate()
  const create = useCreateQuote()
  const update = useUpdateQuote()
  const [customer, setCustomer] = useState<NamedRef | null>(quote?.customer ?? null)
  const [assetId, setAssetId] = useState(quote?.asset?.id ?? '')
  const [title, setTitle] = useState(quote?.title ?? '')
  const [notes, setNotes] = useState(quote?.notes ?? '')
  const [validUntil, setValidUntil] = useState(quote?.validUntil ?? addDays(todayIn(tz), 15))
  const [currency, setCurrency] = useState(quote?.currency ?? 'INR')
  const [lines, setLines] = useState<EditLine[]>(
    quote ? quote.lines.map((l) => ({ description: l.description, quantity: String(l.quantity), unitPrice: l.unitPrice.toFixed(2), taxRate: String(l.taxRate) })) : [blankLine()],
  )
  const set = (i: number, patch: Partial<EditLine>) => setLines(lines.map((l, j) => (j === i ? { ...l, ...patch } : l)))
  const valid = !!customer && title.trim() && validUntil && /^[A-Z]{3}$/.test(currency) && lines.length > 0 && lines.every(lineOk)
  const preview = lines.filter(lineOk).reduce((s, l) => s + Number(l.quantity) * Number(l.unitPrice) * (1 + Number(l.taxRate || 0) / 100), 0)
  const error = create.error ?? update.error
  const body = (): SaveQuote => ({
    customerId: customer!.id, assetId: assetId || null, title: title.trim(), notes: notes.trim() || null, currency, validUntil,
    lines: lines.map((l) => ({ description: l.description.trim(), quantity: Number(l.quantity), unitPrice: Number(l.unitPrice), taxRate: l.taxRate === '' ? 0 : Number(l.taxRate) })),
  })

  return (
    <div className="max-w-3xl space-y-5">
      <Link to="/app/quotes" className="text-sm text-primary hover:underline">← Quotes</Link>
      <h1 className="text-2xl font-bold">{quote ? `${quote.reference} (draft)` : 'New quote'}</h1>
      {error && <Alert tone="error">{actionErrorMessage(error)}</Alert>}
      <div className="grid gap-4 sm:grid-cols-2">
        <div className="space-y-1 text-sm">
          <span className="font-medium text-fg">Customer</span>
          <CustomerPicker value={customer} onChange={(c) => { setCustomer(c); setAssetId('') }} />
        </div>
        <AssetSelect customerId={customer?.id ?? null} value={assetId} onChange={setAssetId} />
        <div className="sm:col-span-2">
          <TextField label="Title" name="title" maxLength={150} value={title} onChange={(e) => setTitle(e.target.value)} placeholder="e.g. Replace lobby AC compressor" />
        </div>
        <TextField label="Valid until" name="validUntil" type="date" value={validUntil} onChange={(e) => setValidUntil(e.target.value)} />
        <TextField label="Currency" name="currency" maxLength={3} value={currency} onChange={(e) => setCurrency(e.target.value.toUpperCase().trim())} />
      </div>

      <section className="space-y-2" aria-label="Lines">
        <h2 className="text-lg font-semibold">What you will do</h2>
        {lines.map((l, i) => (
          <div key={i} className={`grid gap-2 rounded-lg border bg-surface p-3 sm:grid-cols-12 ${lineOk(l) ? 'border-line' : 'border-warning/60'}`}>
            <div className="sm:col-span-5"><TextField label="Description" name={`d${i}`} maxLength={300} value={l.description} onChange={(e) => set(i, { description: e.target.value })} /></div>
            <div className="sm:col-span-2"><TextField label="Qty" name={`q${i}`} inputMode="decimal" value={l.quantity} onChange={(e) => set(i, { quantity: e.target.value.trim() })} /></div>
            <div className="sm:col-span-2"><TextField label="Unit price" name={`p${i}`} inputMode="decimal" value={l.unitPrice} onChange={(e) => set(i, { unitPrice: e.target.value.trim() })} /></div>
            <div className="sm:col-span-2"><TextField label="Tax %" name={`t${i}`} inputMode="decimal" value={l.taxRate} onChange={(e) => set(i, { taxRate: e.target.value.trim() })} /></div>
            <div className="flex items-end sm:col-span-1">
              <button type="button" aria-label={`Remove line ${i + 1}`} disabled={lines.length === 1} className="rounded p-2 text-fg-2 hover:bg-surface-2 disabled:opacity-40" onClick={() => setLines(lines.filter((_, j) => j !== i))}>
                <Trash2 className="h-4 w-4" aria-hidden />
              </button>
            </div>
          </div>
        ))}
        <Button variant="ghost" onClick={() => setLines([...lines, blankLine()])} disabled={lines.length >= 50}>+ Add line</Button>
      </section>
      <label className="block space-y-1 text-sm">
        <span className="font-medium text-fg">Notes for the customer (scope, warranty, terms)</span>
        <textarea rows={3} maxLength={2000} value={notes} onChange={(e) => setNotes(e.target.value)} className="field" />
      </label>
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-line bg-surface p-4 text-sm">
        <span>About <strong>{formatMoney(preview, /^[A-Z]{3}$/.test(currency) ? currency : 'INR')}</strong> with tax. The exact total is worked out when you save.</span>
        <Button disabled={!valid} loading={create.isPending || update.isPending}
          onClick={() => quote
            ? update.mutate({ ...body(), id: quote.id, version: quote.version })
            : create.mutate(body(), { onSuccess: (q) => navigate(`/app/quotes/${q.id}`, { replace: true }) })}>
          {quote ? 'Save draft' : 'Create draft'}
        </Button>
      </div>
    </div>
  )
}

export function QuoteDetailPage() {
  const { id = '' } = useParams()
  const tz = useTimeZone()
  const { data: q, isPending, isError, error } = useQuote(id)
  const send = useSendQuote()
  const cancel = useCancelQuote()
  const [dialog, setDialog] = useState<null | 'job' | 'cancel'>(null)
  if (isPending) return <LoadingPage />
  if (isError) return <Alert tone="error">{toProblem(error).status === 404 ? 'This quote does not exist.' : toProblem(error).detail}</Alert>
  const failure = send.error ?? cancel.error

  return (
    <div className="max-w-3xl space-y-5">
      {q.status === 'DRAFT' && (
        <div className="flex flex-wrap items-center justify-end gap-2 rounded-lg border border-info/30 bg-info-soft p-3 text-sm text-info-fg">
          <span className="mr-auto">Draft: only your office can see it. Save your changes, then send it.</span>
          <Button variant="ghost" onClick={() => setDialog('cancel')}>Cancel quote</Button>
          <Button loading={send.isPending} onClick={() => send.mutate(q)}>Send to customer</Button>
        </div>
      )}
      {failure && <Alert tone="error">{actionErrorMessage(failure)}</Alert>}
      {q.status === 'DRAFT' ? (
        <QuoteEditor key={q.version} quote={q} />
      ) : (
        <>
          <Link to="/app/quotes" className="text-sm text-primary hover:underline">← Quotes</Link>
          <div className="flex flex-wrap items-start justify-between gap-3">
            <div>
              <p className="text-sm text-fg-2">{q.reference} · <Link className="text-primary hover:underline" to={`/app/customers/${q.customer.id}`}>{q.customer.name}</Link>{q.asset && ` · ${q.asset.name}`}</p>
              <h1 className="text-2xl font-bold">{q.title}</h1>
              <p className="mt-1"><StatusBadge status={shownStatus(q)} /></p>
            </div>
            <div className="flex gap-2">
              {q.status === 'SENT' && <Button variant="ghost" className="text-danger-fg" onClick={() => setDialog('cancel')}>Withdraw</Button>}
              {q.status === 'APPROVED' && !q.workOrder && <Button onClick={() => setDialog('job')}>Create job</Button>}
            </div>
          </div>
          {q.status === 'SENT' && <Alert tone={q.expired ? 'error' : 'info'}>{q.expired ? `Expired on ${q.validUntil}. Make a new quote if the customer still wants the work.` : `Waiting for the customer. Valid until ${q.validUntil}.`}</Alert>}
          {q.status === 'APPROVED' && (
            <Alert tone="success">
              Approved by {q.decidedByName} on {q.decidedAt && formatDateTime(q.decidedAt, tz)}.
              {q.workOrder && <> Job <Link className="font-semibold underline" to={`/app/work-orders/${q.workOrder.id}`}>{q.workOrder.name}</Link> was created.</>}
            </Alert>
          )}
          {q.status === 'DECLINED' && <Alert tone="error">Declined by {q.decidedByName}{q.decidedAt && ` on ${formatDateTime(q.decidedAt, tz)}`}. Reason: {q.declineReason}</Alert>}
          {q.status === 'CANCELLED' && <Alert tone="info">Cancelled. The customer can no longer approve it.</Alert>}
          <QuoteLinesTable q={q} />
          {q.notes && <p className="whitespace-pre-line rounded-lg border border-line bg-surface p-4 text-sm">{q.notes}</p>}
        </>
      )}
      {dialog === 'job' && <JobDialog q={q} onClose={() => setDialog(null)} />}
      {dialog === 'cancel' && (
        <Dialog open onClose={() => setDialog(null)} title={q.status === 'SENT' ? 'Withdraw this quote?' : 'Cancel this draft?'}>
          <p className="text-sm text-fg-2">The customer will no longer be able to approve it. This can't be undone.</p>
          <Button variant="danger" className="w-full" loading={cancel.isPending} onClick={() => cancel.mutate(q, { onSuccess: () => setDialog(null) })}>
            {q.status === 'SENT' ? 'Withdraw quote' : 'Cancel quote'}
          </Button>
        </Dialog>
      )}
    </div>
  )
}

function JobDialog({ q, onClose }: { q: Quote; onClose: () => void }) {
  const toJob = useQuoteToJob()
  const navigate = useNavigate()
  const [technicians, setTechnicians] = useState<string[]>([])
  return (
    <Dialog open onClose={onClose} title={`Create a job from ${q.reference}`}>
      {toJob.isError && <Alert tone="error">{actionErrorMessage(toJob.error)}</Alert>}
      <p className="text-sm text-fg-2">The job gets the quote's title, customer, equipment and lines. Schedule it on the job page.</p>
      <TechnicianChecklist selected={technicians} onChange={setTechnicians} />
      <Button className="w-full" loading={toJob.isPending}
        onClick={() => toJob.mutate({ q, technicianIds: technicians }, { onSuccess: (r) => r.workOrder && navigate(`/app/work-orders/${r.workOrder.id}`) })}>
        Create job
      </Button>
    </Dialog>
  )
}
