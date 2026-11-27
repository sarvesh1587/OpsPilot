import { Plus } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { useCreateParam } from '@/shared/useCreateParam'
import { useCreateInvoice, useInvoiceFromJob, useInvoices } from '@/features/billing/api/invoices'
import { useWorkOrders } from '@/features/work-orders/api/workOrders'
import { actionErrorMessage, toProblem } from '@/shared/api/problem'
import { formatMoney } from '@/shared/money'
import { CustomerPicker, type NamedRef } from '@/shared/pickers/pickers'
import { Alert, Button, TextField } from '@/shared/ui/forms'
import { Dialog, Pager, SelectField, StatusBadge } from '@/shared/ui/overlay'
import { SearchBox } from '@/shared/ui/SearchBox'
import { useDebounced } from '@/shared/useDebounced'
import { LoadingRows } from '@/shared/ui/Skeleton'
import { ExportButton } from '@/shared/ui/ExportButton'

export function InvoicesPage() {
  const [search, setSearch] = useState('')
  const q = useDebounced(search.trim())
  const [f, setF] = useState({ status: '', overdue: false, page: 0 })
  const { data, isPending, isError, error } = useInvoices({ ...f, q, customerId: '' })
  const [creating, setCreating] = useCreateParam()
  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">Invoices</h1>
          <p className="text-sm text-fg-2">Bill finished jobs, issue invoices and record payments. The server does all the maths.</p>
        </div>
        <div className="flex gap-2">
          <ExportButton name="invoices" />
          <Button onClick={() => setCreating(true)}><Plus className="h-4 w-4" aria-hidden /> New invoice</Button>
        </div>
      </div>
      <div className="flex flex-wrap items-end gap-3">
        <SearchBox value={search} onChange={(v) => { setSearch(v); setF({ ...f, page: 0 }) }} placeholder="Invoice number" />
        <SelectField label="Status" value={f.status} onChange={(status) => setF({ ...f, status, page: 0 })}
          options={[{ value: '', label: 'All' }, { value: 'DRAFT', label: 'Draft' }, { value: 'ISSUED', label: 'Issued' }, { value: 'PARTIALLY_PAID', label: 'Partly paid' }, { value: 'PAID', label: 'Paid' }, { value: 'VOID', label: 'Void' }]} />
        <label className="flex items-center gap-2 pb-2 text-sm">
          <input type="checkbox" checked={f.overdue} onChange={(e) => setF({ ...f, overdue: e.target.checked, page: 0 })} /> Only overdue
        </label>
      </div>
      {isPending && <LoadingRows />}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && data.content.length === 0 && <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-6 py-10 text-center text-fg-2">No invoices here.</p>}
      <ul className="divide-y divide-line rounded-lg border border-line bg-surface empty:hidden">
        {data?.content.map((i) => (
          <li key={i.id}>
            <Link to={`/app/invoices/${i.id}`} className="flex flex-wrap items-center gap-x-3 gap-y-1 px-4 py-3 text-sm hover:bg-surface-2">
              <span className="min-w-0 flex-1">
                <span className="block font-medium">{i.number ?? 'Draft'} · {i.customer.name}</span>
                <span className="block text-fg-2">
                  {i.workOrder ? `${i.workOrder.name} · ` : ''}
                  {i.issueDate ? `issued ${i.issueDate} · due ${i.dueDate}` : 'not issued yet'}
                </span>
              </span>
              <span className="text-right">
                <span className="block font-semibold">{formatMoney(i.total, i.currency)}</span>
                {i.balanceDue > 0 && i.status !== 'DRAFT' && <span className="block text-fg-2">{formatMoney(i.balanceDue, i.currency)} open</span>}
              </span>
              {i.overdue ? <StatusBadge status="OVERDUE" /> : <StatusBadge status={i.status} />}
            </Link>
          </li>
        ))}
      </ul>
      {data && <Pager page={f.page} totalPages={data.page.totalPages} onChange={(page) => setF({ ...f, page })} />}
      {creating && <NewInvoiceDialog onClose={() => setCreating(false)} />}
    </div>
  )
}

/** Start a draft: from a finished job (its parts are copied) or empty for any customer. */
function NewInvoiceDialog({ onClose }: { onClose: () => void }) {
  const navigate = useNavigate()
  const fromJob = useInvoiceFromJob()
  const blank = useCreateInvoice()
  const [mode, setMode] = useState<'job' | 'blank'>('job')
  const [currency, setCurrency] = useState('INR')
  const [partsTax, setPartsTax] = useState('18')
  const [jobId, setJobId] = useState('')
  const [customer, setCustomer] = useState<NamedRef | null>(null)
  const { data: jobs } = useWorkOrders({ status: 'COMPLETED', technicianId: '', q: '', page: 0 })
  const error = fromJob.error ?? blank.error
  const currencyOk = /^[A-Z]{3}$/.test(currency)
  const taxOk = partsTax === '' || (/^\d{1,3}(\.\d{1,2})?$/.test(partsTax) && Number(partsTax) <= 100)
  const open = (inv: { id: string }) => navigate(`/app/invoices/${inv.id}`)
  return (
    <Dialog open onClose={onClose} title="New invoice">
      {error && <Alert tone="error">{toProblem(error).status === 409 ? 'This job already has an invoice. Find it in the list.' : actionErrorMessage(error)}</Alert>}
      <div role="radiogroup" className="flex gap-4 text-sm">
        <label className="flex items-center gap-2"><input type="radio" checked={mode === 'job'} onChange={() => setMode('job')} /> For a finished job</label>
        <label className="flex items-center gap-2"><input type="radio" checked={mode === 'blank'} onChange={() => setMode('blank')} /> Blank</label>
      </div>
      {mode === 'job' ? (
        <>
          <SelectField label="Finished job" value={jobId} onChange={setJobId}
            options={[{ value: '', label: 'Choose…' }, ...(jobs?.content ?? []).map((w) => ({ value: w.id, label: `${w.reference} · ${w.title} · ${w.customer.name}` }))]} />
          <TextField label="Tax rate on parts (%)" name="partsTax" inputMode="decimal" value={partsTax} onChange={(e) => setPartsTax(e.target.value.trim())} error={!taxOk ? '0 to 100, up to 2 decimals' : undefined} />
        </>
      ) : (
        <div className="space-y-1 text-sm">
          <span className="font-medium text-fg">Customer</span>
          <CustomerPicker value={customer} onChange={setCustomer} />
        </div>
      )}
      <TextField label="Currency" name="currency" maxLength={3} value={currency} onChange={(e) => setCurrency(e.target.value.toUpperCase().trim())} error={!currencyOk ? 'Three letters, e.g. INR' : undefined} />
      <Button className="w-full" loading={fromJob.isPending || blank.isPending}
        disabled={!currencyOk || (mode === 'job' ? !jobId || !taxOk : !customer)}
        onClick={() =>
          mode === 'job'
            ? fromJob.mutate({ workOrderId: jobId, currency, partsTaxRate: partsTax === '' ? null : Number(partsTax), notes: null, lines: [] }, { onSuccess: open })
            : blank.mutate({ customerId: customer!.id, currency, notes: null, lines: [] }, { onSuccess: open })
        }>
        Create draft
      </Button>
    </Dialog>
  )
}
