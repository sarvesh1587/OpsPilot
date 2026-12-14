import { ArrowLeft, MapPin, Phone } from 'lucide-react'
import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { JobAttachments } from '@/features/attachments/JobAttachments'
import { useWarehouses, useStock } from '@/features/inventory/api/inventory'
import { useJobAction, useMyJob, useMyJobParts, usePartsChange, type Job } from '@/features/technician/api/technician'
import { actionErrorMessage, toProblem } from '@/shared/api/problem'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { formatDateTime, formatTime } from '@/shared/time'
import { Alert, Button, TextField } from '@/shared/ui/forms'
import { Dialog, SelectField, StatusBadge } from '@/shared/ui/overlay'
import { LoadingRows, LoadingPage } from '@/shared/ui/Skeleton'
import { useT } from '@/shared/i18n/i18n'

const money = (n: number) => n.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })

export function MyJobPage() {
  const { id = '' } = useParams()
  const t = useT()
  const tz = useTimeZone()
  const { data: job, isPending, isError, error } = useMyJob(id)
  const act = useJobAction()
  const [dialog, setDialog] = useState<null | 'decline' | 'complete' | 'use' | 'return'>(null)

  if (isPending) return <LoadingPage />
  if (isError)
    return <Alert tone="error">{toProblem(error).status === 404 ? t('This job is not yours (any more), or it does not exist.') : toProblem(error).detail}</Alert>

  const accepted = job.myAssignment === 'ACCEPTED'
  const working = accepted && job.status === 'IN_PROGRESS'
  const c = job.customer
  const address = [c.addressLine1, c.addressLine2, c.city, c.state, c.postalCode].filter(Boolean).join(', ')

  return (
    <div className="space-y-5 pb-24">
      <Link to="/app/technician/jobs" className="inline-flex items-center gap-1 text-sm text-primary hover:underline">
        <ArrowLeft className="h-4 w-4" aria-hidden /> {t('My jobs')}
      </Link>
      <div>
        <p className="font-mono text-xs text-fg-2">{job.reference}</p>
        <h1 className="text-2xl font-bold">{job.title}</h1>
        <p className="mt-1 flex gap-2">
          <StatusBadge status={job.status} /> <StatusBadge status={job.priority} />
        </p>
      </div>
      {act.isError && <Alert tone="error">{actionErrorMessage(act.error)}</Alert>}
      {job.status === 'COMPLETED' && <Alert tone="success">{t('Completed')} {job.completedAt && formatDateTime(job.completedAt, tz)}. {job.completionNotes}</Alert>}

      <section className="space-y-1 rounded-lg border border-line bg-surface p-4">
        <h2 className="text-xs font-semibold uppercase tracking-wide text-fg-2">{t('When')}</h2>
        <p>
          {job.scheduledStart && job.scheduledEnd
            ? `${formatDateTime(job.scheduledStart, tz)} – ${formatTime(job.scheduledEnd, tz)}`
            : t('Time not set yet. The office will schedule it.')}
        </p>
        {job.startedAt && <p className="text-sm text-fg-2">{t('Started')} {formatDateTime(job.startedAt, tz)}</p>}
      </section>

      <section className="space-y-2 rounded-lg border border-line bg-surface p-4">
        <h2 className="text-xs font-semibold uppercase tracking-wide text-fg-2">{t('Customer')}</h2>
        <p className="font-semibold">{c.name}</p>
        {address && (
          <a className="flex items-start gap-2 text-primary" href={`https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(address)}`} target="_blank" rel="noreferrer">
            <MapPin className="mt-0.5 h-4 w-4 shrink-0" aria-hidden /> {address}
          </a>
        )}
        {c.phone && (
          <a className="flex items-center gap-2 text-primary" href={`tel:${c.phone}`}>
            <Phone className="h-4 w-4" aria-hidden /> {c.phone}
          </a>
        )}
      </section>

      <section className="space-y-2 rounded-lg border border-line bg-surface p-4 text-sm">
        <h2 className="text-xs font-semibold uppercase tracking-wide text-fg-2">{t('The job')}</h2>
        {job.asset && (
          <p>
            <span className="font-medium">{job.asset.name}</span>
            {[job.asset.model, job.asset.serialNumber && `S/N ${job.asset.serialNumber}`, job.asset.location].filter(Boolean).map((x) => ` · ${x}`)}
          </p>
        )}
        <p className="whitespace-pre-line">{job.description}</p>
        {job.teammates.length > 0 && <p className="text-fg-2">{t('With:')} {job.teammates.map((m) => m.name).join(', ')}</p>}
      </section>

      {accepted && (job.status === 'IN_PROGRESS' || job.status === 'COMPLETED') && <PartsSection job={job} editable={working} onUse={() => setDialog('use')} onReturn={() => setDialog('return')} />}

      {accepted && (
        <JobAttachments
          workOrderId={job.id}
          canAddPhotos={job.status !== 'CANCELLED'}
          canAddFiles={false}
          canSign={job.status === 'IN_PROGRESS' || job.status === 'COMPLETED'}
        />
      )}

      {/* Main action sits at the bottom of the screen, where a thumb reaches on a phone. */}
      <div className="fixed inset-x-0 bottom-[calc(3.5rem+env(safe-area-inset-bottom))] z-20 border-t border-line bg-surface/95 p-3 backdrop-blur md:bottom-0 md:left-60 lg:static lg:border-0 lg:bg-transparent lg:p-0">
        <div className="mx-auto flex max-w-xl gap-2">
          {job.myAssignment === 'PENDING' && job.status !== 'COMPLETED' && (
            <>
              <Button variant="ghost" className="flex-1" onClick={() => setDialog('decline')}>
                Decline
              </Button>
              <Button className="flex-1" loading={act.isPending} onClick={() => act.mutate({ id: job.id, action: 'accept' })}>
                Accept job
              </Button>
            </>
          )}
          {accepted && job.status === 'OPEN' && (
            <Button className="flex-1" loading={act.isPending} onClick={() => act.mutate({ id: job.id, action: 'start' })}>
              I'm on site: start work
            </Button>
          )}
          {working && (
            <Button className="flex-1" onClick={() => setDialog('complete')}>
              Mark job complete
            </Button>
          )}
        </div>
      </div>

      {dialog === 'decline' && (
        <ReasonDialog title="Decline this job" label="Why can't you take it?" submit="Decline job" onClose={() => setDialog(null)}
          onSubmit={(reason, done) => act.mutate({ id: job.id, action: 'decline', body: { reason } }, { onSuccess: done })} pending={act.isPending} error={act.error} />
      )}
      {dialog === 'complete' && (
        <ReasonDialog title="Complete the job" label="What did you do? (the customer sees this)" submit="Complete job" onClose={() => setDialog(null)}
          onSubmit={(notes, done) => act.mutate({ id: job.id, action: 'complete', body: { notes } }, { onSuccess: done })} pending={act.isPending} error={act.error} />
      )}
      {(dialog === 'use' || dialog === 'return') && <PartsDialog job={job} returning={dialog === 'return'} onClose={() => setDialog(null)} />}
    </div>
  )
}

function ReasonDialog(p: {
  title: string; label: string; submit: string; pending: boolean; error: unknown
  onClose: () => void; onSubmit: (text: string, done: () => void) => void
}) {
  const [text, setText] = useState('')
  const t = useT()
  return (
    <Dialog open onClose={p.onClose} title={p.title}>
      {p.error != null && <Alert tone="error">{actionErrorMessage(p.error)}</Alert>}
      <label className="block space-y-1 text-sm">
        <span className="font-medium text-fg">{t(p.label)}</span>
        <textarea rows={4} maxLength={4000} value={text} onChange={(e) => setText(e.target.value)} className="field" />
      </label>
      <Button className="w-full" disabled={!text.trim()} loading={p.pending} onClick={() => p.onSubmit(text.trim(), p.onClose)}>
        {p.submit}
      </Button>
    </Dialog>
  )
}

function PartsSection({ job, editable, onUse, onReturn }: { job: Job; editable: boolean; onUse: () => void; onReturn: () => void }) {
  const { data, isPending } = useMyJobParts(job.id, true)
  const t = useT()
  return (
    <section className="space-y-2">
      <div className="flex items-center justify-between">
        <h2 className="text-lg font-semibold">{t('Parts used')}</h2>
        {editable && (
          <div className="flex gap-1">
            {data && data.parts.length > 0 && (
              <Button variant="ghost" onClick={onReturn}>
                Return
              </Button>
            )}
            <Button variant="ghost" onClick={onUse}>
              Add part
            </Button>
          </div>
        )}
      </div>
      {isPending && <LoadingRows rows={2} />}
      {data && data.parts.length === 0 && <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-4 py-6 text-center text-sm text-fg-2">{t('No parts recorded.')}</p>}
      {data && data.parts.length > 0 && (
        <ul className="divide-y divide-line rounded-lg border border-line bg-surface text-sm">
          {data.parts.map((p) => (
            <li key={p.item.id} className="flex items-center justify-between gap-3 px-4 py-2">
              <span>
                <span className="font-medium">{p.item.name}</span> <span className="font-mono text-[0.85em] text-fg-2">{p.item.code}</span>
              </span>
              <span className="whitespace-nowrap">
                {p.quantity} {p.unit}
              </span>
            </li>
          ))}
          <li className="flex justify-between px-4 py-2 font-semibold">
            <span>{t('Parts value')}</span>
            <span>{money(data.total)}</span>
          </li>
        </ul>
      )}
    </section>
  )
}

/** Take a part from a store or van (stock shown), or put back what wasn't needed. */
function PartsDialog({ job, returning, onClose }: { job: Job; returning: boolean; onClose: () => void }) {
  const change = usePartsChange()
  const t = useT()
  const { data: warehouses } = useWarehouses()
  const { data: parts } = useMyJobParts(job.id, true)
  const active = (warehouses ?? []).filter((w) => w.status === 'ACTIVE')
  const [picked, setWarehouseId] = useState('')
  // start with the technician's van (or the only store), so most of the time only the part needs choosing
  const preferred = active.find((w) => w.type === 'VAN') ?? (active.length === 1 ? active[0] : undefined)
  const warehouseId = picked || preferred?.id || ''
  const [itemId, setItemId] = useState('')
  const [qty, setQty] = useState('1')
  const { data: stock } = useStock({ warehouseId, itemId: '', lowStock: false, page: 0 }, !!warehouseId && !returning)

  const itemOptions = returning
    ? (parts?.parts ?? []).map((p) => ({ value: p.item.id, label: `${p.item.name} (${t('used')} ${p.quantity} ${p.unit})` }))
    : (stock?.content ?? []).filter((s) => s.quantity > 0).map((s) => ({ value: s.item.id, label: `${s.item.name} · ${s.item.code} (${s.quantity} ${s.unit} ${t('here')})` }))
  const quantity = Number(qty)
  const valid = warehouseId && itemId && quantity > 0 && /^\d+(\.\d{1,3})?$/.test(qty)

  return (
    <Dialog open onClose={onClose} title={returning ? t('Return a part') : t('Add a part')}>
      {change.isError && <Alert tone="error">{actionErrorMessage(change.error)}</Alert>}
      <SelectField
        label={returning ? t('Put it back in') : t('Take it from')}
        value={warehouseId}
        onChange={(v) => { setWarehouseId(v); setItemId('') }}
        options={[{ value: '', label: t('Choose…') }, ...active.map((w) => ({ value: w.id, label: `${w.name} (${w.type === 'VAN' ? t('van') : t('store')})` }))]}
      />
      <SelectField
        label="Part"
        value={itemId}
        onChange={setItemId}
        options={[{ value: '', label: warehouseId || returning ? t('Choose…') : t('Choose a store first') }, ...itemOptions]}
      />
      {warehouses && active.length === 0 && (
        <Alert tone="info">{t('No store or van is set up yet. The office adds them under Inventory (Stores & vans, Items, Receive stock).')}</Alert>
      )}
      {!returning && warehouseId && stock && itemOptions.length === 0 && (
        <p className="text-sm text-fg-2">{t('Nothing in stock here. The office can receive stock under Inventory, or choose another store.')}</p>
      )}
      <TextField label="Quantity" name="quantity" inputMode="decimal" value={qty} onChange={(e) => setQty(e.target.value)} />
      <Button
        className="w-full"
        disabled={!valid}
        loading={change.isPending}
        onClick={() => change.mutate({ id: job.id, returning, warehouseId, itemId, quantity }, { onSuccess: onClose })}
      >
        {returning ? t('Return part') : t('Add to job')}
      </Button>
    </Dialog>
  )
}
