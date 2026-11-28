import { Plus } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { useQuery } from '@tanstack/react-query'
import { z } from 'zod'
import { httpClient } from '@/shared/api/httpClient'
import { pageSchema } from '@/shared/api/page'
import { actionErrorMessage, toProblem } from '@/shared/api/problem'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { formatMoney } from '@/shared/money'
import { useActiveTechnicians } from '@/shared/pickers/data'
import { CustomerPicker, type NamedRef } from '@/shared/pickers/pickers'
import { addDays, todayIn } from '@/shared/time'
import { Alert, Button, TextField } from '@/shared/ui/forms'
import { Dialog, Pager, SelectField, StatusBadge } from '@/shared/ui/overlay'
import { LoadingPage, LoadingRows } from '@/shared/ui/Skeleton'
import { every, intervals, useCancelContract, useContract, useContracts, useCreateContract, useNextVisit, useUpdateContract, type Contract } from './api'
import { ContractFacts, VisitList } from './ContractParts'

export function ContractsPage() {
  const [f, setF] = useState({ status: 'ACTIVE', page: 0 })
  const { data, isPending, isError, error } = useContracts(f)
  const [creating, setCreating] = useState(false)
  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">AMC contracts</h1>
          <p className="text-sm text-fg-2">Maintenance contracts. Each visit job is created by itself a week before it is due.</p>
        </div>
        <Button onClick={() => setCreating(true)}><Plus className="h-4 w-4" aria-hidden /> New contract</Button>
      </div>
      <SelectField label="Status" value={f.status} onChange={(status) => setF({ status, page: 0 })}
        options={[{ value: 'ACTIVE', label: 'Active' }, { value: 'ENDED', label: 'Ended' }, { value: 'CANCELLED', label: 'Cancelled' }, { value: '', label: 'All' }]} />
      {isPending && <LoadingRows />}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && data.content.length === 0 && <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-6 py-10 text-center text-fg-2">No contracts here.</p>}
      <ul className="divide-y divide-line rounded-lg border border-line bg-surface empty:hidden">
        {data?.content.map((c) => (
          <li key={c.id}>
            <Link to={`/app/contracts/${c.id}`} className="flex flex-wrap items-center gap-x-3 gap-y-1 px-4 py-3 text-sm hover:bg-surface-2">
              <span className="min-w-0 flex-1">
                <span className="block font-medium">{c.reference} · {c.title}</span>
                <span className="block text-fg-2">{c.customer.name} · {every(c.intervalMonths).toLowerCase()} · {c.visitsDone} visits so far</span>
              </span>
              <span className="text-right text-fg-2">{c.nextVisitDate ? `next ${c.nextVisitDate}` : `ends ${c.endDate}`}</span>
              <StatusBadge status={c.status} />
            </Link>
          </li>
        ))}
      </ul>
      {data && <Pager page={f.page} totalPages={data.page.totalPages} onChange={(page) => setF({ ...f, page })} />}
      {creating && <NewContractDialog onClose={() => setCreating(false)} />}
    </div>
  )
}

function useCustomerAssets(customerId: string | null) {
  return useQuery({
    queryKey: ['assets', 'picker', customerId],
    queryFn: async () =>
      pageSchema(z.object({ id: z.string(), name: z.string() }).passthrough()).parse(
        (await httpClient.get('/v1/assets', { params: { customerId, status: 'ACTIVE', size: 100, sort: 'name,asc' } })).data,
      ).content,
    enabled: !!customerId,
  })
}

function AssetChecklist({ customerId, selected, onChange }: { customerId: string | null; selected: string[]; onChange: (ids: string[]) => void }) {
  const { data } = useCustomerAssets(customerId)
  if (!customerId) return null
  return (
    <fieldset className="space-y-1 text-sm">
      <legend className="mb-1 font-medium text-fg">Equipment covered</legend>
      {data?.length === 0 && <p className="text-fg-2">This customer has no active equipment yet.</p>}
      {(data ?? []).map((a) => (
        <label key={a.id} className="flex items-center gap-2">
          <input type="checkbox" checked={selected.includes(a.id)} onChange={(e) => onChange(e.target.checked ? [...selected, a.id] : selected.filter((x) => x !== a.id))} />
          {a.name}
        </label>
      ))}
    </fieldset>
  )
}

function TechnicianSelect({ value, onChange }: { value: string; onChange: (id: string) => void }) {
  const { data } = useActiveTechnicians()
  return (
    <SelectField label="Technician for every visit (optional)" value={value} onChange={onChange}
      options={[{ value: '', label: 'Decide per visit' }, ...(data ?? []).map((t) => ({ value: t.id, label: t.fullName }))]} />
  )
}

const money = /^\d+(\.\d{1,2})?$/

function NewContractDialog({ onClose }: { onClose: () => void }) {
  const tz = useTimeZone()
  const navigate = useNavigate()
  const create = useCreateContract()
  const today = todayIn(tz)
  const [customer, setCustomer] = useState<NamedRef | null>(null)
  const [assetIds, setAssetIds] = useState<string[]>([])
  const [title, setTitle] = useState('Annual maintenance')
  const [startDate, setStartDate] = useState(today)
  const [endDate, setEndDate] = useState(addDays(today, 364))
  const [firstVisit, setFirstVisit] = useState(today)
  const [interval, setInterval] = useState('3')
  const [technicianId, setTechnicianId] = useState('')
  const [value, setValue] = useState('')
  const [notes, setNotes] = useState('')
  const valid = customer && title.trim() && startDate && endDate > startDate && firstVisit >= startDate && firstVisit <= endDate && (value === '' || money.test(value))
  return (
    <Dialog open onClose={onClose} title="New AMC contract">
      {create.isError && <Alert tone="error">{actionErrorMessage(create.error)}</Alert>}
      <div className="space-y-1 text-sm">
        <span className="font-medium text-fg">Customer</span>
        <CustomerPicker value={customer} onChange={(c) => { setCustomer(c); setAssetIds([]) }} />
      </div>
      <AssetChecklist customerId={customer?.id ?? null} selected={assetIds} onChange={setAssetIds} />
      <TextField label="Title" name="title" maxLength={150} value={title} onChange={(e) => setTitle(e.target.value)} />
      <div className="grid gap-3 sm:grid-cols-2">
        <TextField label="Starts" name="startDate" type="date" value={startDate} onChange={(e) => setStartDate(e.target.value)} />
        <TextField label="Ends" name="endDate" type="date" value={endDate} onChange={(e) => setEndDate(e.target.value)} error={endDate <= startDate ? 'After the start date' : undefined} />
        <SelectField label="Visits" value={interval} onChange={setInterval} options={intervals} />
        <TextField label="First visit" name="firstVisit" type="date" value={firstVisit} min={today} onChange={(e) => setFirstVisit(e.target.value)} />
      </div>
      <TechnicianSelect value={technicianId} onChange={setTechnicianId} />
      <TextField label="Contract value, INR (optional)" name="value" inputMode="decimal" value={value} onChange={(e) => setValue(e.target.value.trim())} />
      <label className="block space-y-1 text-sm">
        <span className="font-medium text-fg">What each visit covers (copied into every visit job)</span>
        <textarea rows={3} maxLength={2000} value={notes} onChange={(e) => setNotes(e.target.value)} className="field" />
      </label>
      <Button className="w-full" disabled={!valid} loading={create.isPending}
        onClick={() => create.mutate({
          customerId: customer!.id, title: title.trim(), notes: notes.trim() || null, startDate, endDate, intervalMonths: Number(interval),
          firstVisitDate: firstVisit, technicianId: technicianId || null, contractValue: value === '' ? null : Number(value), currency: 'INR', assetIds,
        }, { onSuccess: (c) => navigate(`/app/contracts/${c.id}`) })}>
        Create contract
      </Button>
    </Dialog>
  )
}

export function ContractDetailPage() {
  const { id = '' } = useParams()
  const { data: c, isPending, isError, error } = useContract(id)
  const next = useNextVisit()
  const [dialog, setDialog] = useState<null | 'edit' | 'cancel'>(null)
  if (isPending) return <LoadingPage />
  if (isError) return <Alert tone="error">{toProblem(error).status === 404 ? 'This contract does not exist.' : toProblem(error).detail}</Alert>
  const active = c.status === 'ACTIVE'
  return (
    <div className="max-w-3xl space-y-5">
      <Link to="/app/contracts" className="text-sm text-primary hover:underline">← AMC contracts</Link>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <p className="text-sm text-fg-2">{c.reference} · <Link className="text-primary hover:underline" to={`/app/customers/${c.customer.id}`}>{c.customer.name}</Link></p>
          <h1 className="text-2xl font-bold">{c.title}</h1>
          <p className="mt-1"><StatusBadge status={c.status} /></p>
        </div>
        {active && (
          <div className="flex flex-wrap gap-2">
            <Button variant="ghost" onClick={() => setDialog('edit')}>Edit</Button>
            <Button variant="ghost" className="text-danger-fg" onClick={() => setDialog('cancel')}>Cancel contract</Button>
            {c.nextVisitDate && <Button variant="secondary" loading={next.isPending} onClick={() => next.mutate(c)}>Create next visit now</Button>}
          </div>
        )}
      </div>
      {next.isError && <Alert tone="error">{actionErrorMessage(next.error)}</Alert>}
      {c.status === 'CANCELLED' && <Alert tone="info">Cancelled: {c.cancelReason}</Alert>}
      <ContractFacts c={c} />
      {c.contractValue != null && <p className="text-sm text-fg-2">Contract value: <strong className="text-fg">{formatMoney(c.contractValue, c.currency)}</strong></p>}
      <VisitList c={c} linkTo={(w) => `/app/work-orders/${w}`} />
      {dialog === 'edit' && <EditDialog c={c} onClose={() => setDialog(null)} />}
      {dialog === 'cancel' && <CancelDialog c={c} onClose={() => setDialog(null)} />}
    </div>
  )
}

function EditDialog({ c, onClose }: { c: Contract; onClose: () => void }) {
  const save = useUpdateContract()
  const [title, setTitle] = useState(c.title)
  const [notes, setNotes] = useState(c.notes ?? '')
  const [technicianId, setTechnicianId] = useState(c.technician?.id ?? '')
  const [value, setValue] = useState(c.contractValue != null ? c.contractValue.toFixed(2) : '')
  const [assetIds, setAssetIds] = useState(c.assets.map((a) => a.id))
  return (
    <Dialog open onClose={onClose} title={`Edit ${c.reference}`}>
      {save.isError && <Alert tone="error">{actionErrorMessage(save.error)}</Alert>}
      <TextField label="Title" name="title" maxLength={150} value={title} onChange={(e) => setTitle(e.target.value)} />
      <AssetChecklist customerId={c.customer.id} selected={assetIds} onChange={setAssetIds} />
      <TechnicianSelect value={technicianId} onChange={setTechnicianId} />
      <TextField label={`Contract value, ${c.currency} (optional)`} name="value" inputMode="decimal" value={value} onChange={(e) => setValue(e.target.value.trim())} />
      <label className="block space-y-1 text-sm">
        <span className="font-medium text-fg">What each visit covers</span>
        <textarea rows={3} maxLength={2000} value={notes} onChange={(e) => setNotes(e.target.value)} className="field" />
      </label>
      <p className="text-sm text-fg-2">Dates and the visit interval can't change. Cancel the contract and make a new one for that.</p>
      <Button className="w-full" disabled={!title.trim() || (value !== '' && !money.test(value))} loading={save.isPending}
        onClick={() => save.mutate({ c, title: title.trim(), notes: notes.trim() || null, technicianId: technicianId || null, contractValue: value === '' ? null : Number(value), assetIds }, { onSuccess: onClose })}>
        Save
      </Button>
    </Dialog>
  )
}

function CancelDialog({ c, onClose }: { c: Contract; onClose: () => void }) {
  const cancel = useCancelContract()
  const [reason, setReason] = useState('')
  return (
    <Dialog open onClose={onClose} title={`Cancel ${c.reference}`}>
      {cancel.isError && <Alert tone="error">{actionErrorMessage(cancel.error)}</Alert>}
      <p className="text-sm text-fg-2">No more visit jobs will be created. Jobs already created stay as they are.</p>
      <label className="block space-y-1 text-sm">
        <span className="font-medium text-fg">Reason</span>
        <textarea rows={2} maxLength={1000} value={reason} onChange={(e) => setReason(e.target.value)} className="field" />
      </label>
      <Button variant="danger" className="w-full" disabled={!reason.trim()} loading={cancel.isPending} onClick={() => cancel.mutate({ c, reason: reason.trim() }, { onSuccess: onClose })}>
        Cancel contract
      </Button>
    </Dialog>
  )
}
