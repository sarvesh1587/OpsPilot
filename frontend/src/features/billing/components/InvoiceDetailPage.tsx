import { ArrowLeft, Printer, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { Link, useParams } from 'react-router'
import type { Invoice } from '@/features/billing/api/invoiceSchemas'
import { paymentMethods } from '@/features/billing/api/invoiceSchemas'
import { useInvoice, useIssueInvoice, useRecordPayment, useUpdateDraft, useVoidInvoice, type LineInput } from '@/features/billing/api/invoices'
import { InvoiceLines } from '@/features/billing/components/InvoiceLines'
import { useItemOptions } from '@/features/inventory/api/inventory'
import { actionErrorMessage, toProblem } from '@/shared/api/problem'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { formatMoney } from '@/shared/money'
import { addDays, formatDateTime, todayIn } from '@/shared/time'
import { Alert, Button, TextField } from '@/shared/ui/forms'
import { Dialog, SelectField, StatusBadge } from '@/shared/ui/overlay'
import { LoadingPage } from '@/shared/ui/Skeleton'
import { buttonClass } from '@/shared/ui/styles'

export function InvoiceDetailPage() {
  const { id = '' } = useParams()
  const tz = useTimeZone()
  const { data: inv, isPending, isError, error } = useInvoice(id)
  const [dialog, setDialog] = useState<null | 'issue' | 'pay' | 'void'>(null)
  if (isPending) return <LoadingPage />
  if (isError) return <Alert tone="error">{toProblem(error).status === 404 ? 'This invoice does not exist.' : toProblem(error).detail}</Alert>
  const m = (n: number) => formatMoney(n, inv.currency)
  const payable = inv.status === 'ISSUED' || inv.status === 'PARTIALLY_PAID'

  return (
    <div className="max-w-4xl space-y-5">
      <Link to="/app/invoices" className="inline-flex items-center gap-1 text-sm text-primary hover:underline">
        <ArrowLeft className="h-4 w-4" aria-hidden /> Invoices
      </Link>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">{inv.number ?? 'Draft invoice'}</h1>
          <p className="text-sm text-fg-2">
            <Link to={`/app/customers/${inv.customer.id}`} className="text-primary hover:underline">{inv.customer.name}</Link>
            {inv.workOrder && <> · <Link to={`/app/work-orders/${inv.workOrder.id}`} className="text-primary hover:underline">{inv.workOrder.name}</Link></>}
            {inv.issueDate && ` · issued ${inv.issueDate} · due ${inv.dueDate}`}
          </p>
          <p className="mt-1 flex gap-2"><StatusBadge status={inv.status} />{inv.overdue && <StatusBadge status="OVERDUE" />}</p>
        </div>
        <div className="flex flex-wrap gap-2">
          <Link to={`/print/invoices/${inv.id}`} className={buttonClass('secondary')}><Printer className="h-4 w-4" aria-hidden /> Print / PDF</Link>
          {inv.status === 'DRAFT' && <Button onClick={() => setDialog('issue')}>Issue invoice</Button>}
          {payable && <Button onClick={() => setDialog('pay')}>Record payment</Button>}
          {inv.status !== 'VOID' && inv.status !== 'PAID' && inv.payments.length === 0 && (
            <Button variant="ghost" className="text-danger-fg" onClick={() => setDialog('void')}>Void</Button>
          )}
        </div>
      </div>
      {inv.status === 'VOID' && <Alert tone="info">Void{inv.voidedAt && ` since ${formatDateTime(inv.voidedAt, tz)}`}: {inv.voidReason}</Alert>}

      {inv.status === 'DRAFT' ? <DraftEditor inv={inv} key={inv.version} /> : <InvoiceLines lines={inv.lines} currency={inv.currency} subtotal={inv.subtotal} taxTotal={inv.taxTotal} total={inv.total} />}

      {inv.status !== 'DRAFT' && (
        <section className="rounded-lg border border-line bg-surface p-4 text-sm">
          <h2 className="mb-2 font-semibold">Payments</h2>
          {inv.payments.length === 0 && <p className="text-fg-2">None yet.</p>}
          <ul className="space-y-1">
            {inv.payments.map((p) => (
              <li key={p.id} className="flex justify-between gap-3">
                <span>{p.receivedOn} · {p.method.replace('_', ' ').toLowerCase()} {p.reference && `(${p.reference})`} {p.note && <span className="text-fg-2">· {p.note}</span>}</span>
                <span>{m(p.amount)}</span>
              </li>
            ))}
          </ul>
          <p className="mt-3 flex justify-between border-t border-line pt-2 font-semibold"><span>Balance due</span><span>{m(inv.balanceDue)}</span></p>
        </section>
      )}

      {dialog === 'issue' && <IssueDialog inv={inv} onClose={() => setDialog(null)} />}
      {dialog === 'pay' && <PaymentDialog inv={inv} onClose={() => setDialog(null)} />}
      {dialog === 'void' && <VoidDialog inv={inv} onClose={() => setDialog(null)} />}
    </div>
  )
}

interface EditLine { kind: LineInput['kind']; itemId: string; description: string; quantity: string; unitPrice: string; taxRate: string }
const toEdit = (inv: Invoice): EditLine[] =>
  inv.lines.map((l) => ({ kind: l.kind, itemId: l.itemId ?? '', description: l.description, quantity: String(l.quantity), unitPrice: l.unitPrice.toFixed(2), taxRate: l.taxRate == null ? '' : String(l.taxRate) }))
const lineOk = (l: EditLine) =>
  l.description.trim() && /^\d{1,7}(\.\d{1,3})?$/.test(l.quantity) && Number(l.quantity) > 0 && /^\d{1,10}(\.\d{1,2})?$/.test(l.unitPrice) &&
  (l.taxRate === '' || (/^\d{1,3}(\.\d{1,2})?$/.test(l.taxRate) && Number(l.taxRate) <= 100)) && (l.kind !== 'PART' || l.itemId)

/** A draft is edited as a whole (PUT replaces all lines). Totals are recalculated by the server on save. */
function DraftEditor({ inv }: { inv: Invoice }) {
  const save = useUpdateDraft()
  const { data: items } = useItemOptions()
  const [lines, setLines] = useState<EditLine[]>(() => toEdit(inv))
  const [notes, setNotes] = useState(inv.notes ?? '')
  const [currency, setCurrency] = useState(inv.currency)
  const set = (i: number, patch: Partial<EditLine>) => setLines(lines.map((l, j) => (j === i ? { ...l, ...patch } : l)))
  const dirty = JSON.stringify(lines) !== JSON.stringify(toEdit(inv)) || notes !== (inv.notes ?? '') || currency !== inv.currency
  const valid = lines.every(lineOk) && /^[A-Z]{3}$/.test(currency)

  return (
    <section className="space-y-3">
      {save.isError && <Alert tone="error">{actionErrorMessage(save.error)}</Alert>}
      <div className="space-y-2">
        {lines.map((l, i) => (
          <div key={i} className={`grid gap-2 rounded-lg border bg-surface p-3 sm:grid-cols-12 ${lineOk(l) ? 'border-line' : 'border-warning/60'}`}>
            <div className="sm:col-span-2"><SelectField label="Kind" value={l.kind} onChange={(k) => set(i, { kind: k as EditLine['kind'], itemId: '' })} options={[{ value: 'LABOUR', label: 'Labour' }, { value: 'PART', label: 'Part' }, { value: 'OTHER', label: 'Other' }]} /></div>
            <div className="sm:col-span-4">
              {l.kind === 'PART' ? (
                <SelectField label="Part" value={l.itemId} onChange={(itemId) => {
                  const it = items?.find((x) => x.id === itemId)
                  set(i, { itemId, description: it ? `${it.sku} ${it.name}` : l.description, unitPrice: it ? it.unitPrice.toFixed(2) : l.unitPrice })
                }} options={[{ value: '', label: 'Choose…' }, ...(items ?? []).map((x) => ({ value: x.id, label: `${x.sku} · ${x.name}` })), ...(l.itemId && !items?.some((x) => x.id === l.itemId) ? [{ value: l.itemId, label: l.description }] : [])]} />
              ) : (
                <TextField label="Description" name={`d${i}`} maxLength={300} value={l.description} onChange={(e) => set(i, { description: e.target.value })} />
              )}
            </div>
            <div className="sm:col-span-2"><TextField label="Qty" name={`q${i}`} inputMode="decimal" value={l.quantity} onChange={(e) => set(i, { quantity: e.target.value.trim() })} /></div>
            <div className="sm:col-span-2"><TextField label="Unit price" name={`p${i}`} inputMode="decimal" value={l.unitPrice} onChange={(e) => set(i, { unitPrice: e.target.value.trim() })} /></div>
            <div className="sm:col-span-1"><TextField label="Tax %" name={`t${i}`} inputMode="decimal" value={l.taxRate} onChange={(e) => set(i, { taxRate: e.target.value.trim() })} /></div>
            <div className="flex items-end sm:col-span-1">
              <button type="button" aria-label={`Remove line ${i + 1}`} className="rounded p-2 text-fg-2 hover:bg-surface-2" onClick={() => setLines(lines.filter((_, j) => j !== i))}>
                <Trash2 className="h-4 w-4" aria-hidden />
              </button>
            </div>
          </div>
        ))}
        <div className="flex gap-2">
          <Button variant="ghost" onClick={() => setLines([...lines, { kind: 'LABOUR', itemId: '', description: '', quantity: '1', unitPrice: '', taxRate: '18' }])}>+ Labour</Button>
          <Button variant="ghost" onClick={() => setLines([...lines, { kind: 'PART', itemId: '', description: '', quantity: '1', unitPrice: '', taxRate: '18' }])}>+ Part</Button>
          <Button variant="ghost" onClick={() => setLines([...lines, { kind: 'OTHER', itemId: '', description: '', quantity: '1', unitPrice: '', taxRate: '' }])}>+ Other</Button>
        </div>
      </div>
      <div className="grid gap-3 sm:grid-cols-4">
        <TextField label="Currency" name="currency" maxLength={3} value={currency} onChange={(e) => setCurrency(e.target.value.toUpperCase().trim())} />
        <label className="block space-y-1 text-sm sm:col-span-3">
          <span className="font-medium text-fg">Notes on the invoice (the customer sees these)</span>
          <textarea rows={2} maxLength={2000} value={notes} onChange={(e) => setNotes(e.target.value)} className="field" />
        </label>
      </div>
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-line bg-surface p-4 text-sm">
        <span>
          Saved total: <strong>{formatMoney(inv.total, inv.currency)}</strong> (subtotal {formatMoney(inv.subtotal, inv.currency)} + tax {formatMoney(inv.taxTotal, inv.currency)})
          {dirty && <span className="block text-warning-fg">Unsaved changes. The total is recalculated when you save.</span>}
        </span>
        <Button disabled={!dirty || !valid} loading={save.isPending}
          onClick={() => save.mutate({
            inv, currency, notes: notes.trim() || null,
            lines: lines.map((l) => ({ kind: l.kind, itemId: l.kind === 'PART' ? l.itemId : null, description: l.description.trim(), quantity: Number(l.quantity), unitPrice: Number(l.unitPrice), taxRate: l.taxRate === '' ? null : Number(l.taxRate) })),
          })}>
          Save draft
        </Button>
      </div>
    </section>
  )
}

function IssueDialog({ inv, onClose }: { inv: Invoice; onClose: () => void }) {
  const today = todayIn(useTimeZone())
  const issue = useIssueInvoice()
  const [issueDate, setIssueDate] = useState(today)
  const [dueDate, setDueDate] = useState(addDays(today, 15))
  return (
    <Dialog open onClose={onClose} title="Issue invoice">
      {issue.isError && <Alert tone="error">{actionErrorMessage(issue.error)}</Alert>}
      <p className="text-sm text-fg-2">It gets its number now and can't be edited afterwards; the customer is notified. Total: <strong>{formatMoney(inv.total, inv.currency)}</strong>.</p>
      <div className="grid gap-3 sm:grid-cols-2">
        <TextField label="Issue date" name="issueDate" type="date" value={issueDate} onChange={(e) => setIssueDate(e.target.value)} />
        <TextField label="Due date" name="dueDate" type="date" min={issueDate} value={dueDate} onChange={(e) => setDueDate(e.target.value)} />
      </div>
      <Button className="w-full" disabled={!issueDate || !dueDate || dueDate < issueDate} loading={issue.isPending} onClick={() => issue.mutate({ inv, issueDate, dueDate }, { onSuccess: onClose })}>
        Issue {formatMoney(inv.total, inv.currency)}
      </Button>
    </Dialog>
  )
}

function PaymentDialog({ inv, onClose }: { inv: Invoice; onClose: () => void }) {
  const today = todayIn(useTimeZone())
  const pay = useRecordPayment()
  const [f, setF] = useState({ amount: inv.balanceDue.toFixed(2), method: 'UPI', reference: '', receivedOn: today, note: '' })
  const amountOk = /^\d{1,12}(\.\d{1,2})?$/.test(f.amount) && Number(f.amount) > 0
  return (
    <Dialog open onClose={onClose} title="Record payment">
      {pay.isError && <Alert tone="error">{actionErrorMessage(pay.error)}</Alert>}
      <p className="text-sm text-fg-2">Balance due: {formatMoney(inv.balanceDue, inv.currency)}</p>
      <div className="grid gap-3 sm:grid-cols-2">
        <TextField label="Amount" name="amount" inputMode="decimal" value={f.amount} onChange={(e) => setF({ ...f, amount: e.target.value.trim() })} error={f.amount && !amountOk ? 'More than 0, up to 2 decimals' : undefined} />
        <SelectField label="Method" value={f.method} onChange={(method) => setF({ ...f, method })} options={paymentMethods.map((p) => ({ value: p, label: p.replace('_', ' ').toLowerCase() }))} />
        <TextField label="Reference (UTR, cheque no.)" name="reference" maxLength={100} value={f.reference} onChange={(e) => setF({ ...f, reference: e.target.value })} />
        <TextField label="Received on" name="receivedOn" type="date" max={today} value={f.receivedOn} onChange={(e) => setF({ ...f, receivedOn: e.target.value })} />
      </div>
      <TextField label="Note (optional)" name="note" maxLength={500} value={f.note} onChange={(e) => setF({ ...f, note: e.target.value })} />
      <Button className="w-full" disabled={!amountOk || !f.receivedOn} loading={pay.isPending}
        onClick={() => pay.mutate({ inv, amount: Number(f.amount), method: f.method, reference: f.reference.trim() || null, receivedOn: f.receivedOn, note: f.note.trim() || null }, { onSuccess: onClose })}>
        Record {amountOk ? formatMoney(Number(f.amount), inv.currency) : 'payment'}
      </Button>
    </Dialog>
  )
}

function VoidDialog({ inv, onClose }: { inv: Invoice; onClose: () => void }) {
  const v = useVoidInvoice()
  const [reason, setReason] = useState('')
  return (
    <Dialog open onClose={onClose} title={`Void ${inv.number ?? 'draft'}`}>
      {v.isError && <Alert tone="error">{actionErrorMessage(v.error)}</Alert>}
      <p className="text-sm text-fg-2">The invoice stays on record (numbers have no gaps) but nothing is owed on it.</p>
      <TextField label="Reason" name="reason" maxLength={1000} value={reason} onChange={(e) => setReason(e.target.value)} />
      <Button className="w-full" disabled={!reason.trim()} loading={v.isPending} onClick={() => v.mutate({ inv, reason: reason.trim() }, { onSuccess: onClose })}>Void invoice</Button>
    </Dialog>
  )
}
