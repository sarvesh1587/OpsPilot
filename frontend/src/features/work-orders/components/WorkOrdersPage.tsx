import { CalendarClock, Plus } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { useCreateWorkOrder, useWorkOrders } from '@/features/work-orders/api/workOrders'
import { actionErrorMessage, toProblem } from '@/shared/api/problem'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { priorityOptions, type Priority } from '@/shared/pickers/data'
import { AssetSelect, CustomerPicker, TechnicianChecklist, type NamedRef } from '@/shared/pickers/pickers'
import { formatDateTime } from '@/shared/time'
import { Alert, Button, TextField } from '@/shared/ui/forms'
import { Dialog, Pager, SelectField, StatusBadge } from '@/shared/ui/overlay'
import { SearchBox } from '@/shared/ui/SearchBox'
import { useDebounced } from '@/shared/useDebounced'

export function WorkOrdersPage() {
  const tz = useTimeZone()
  const [search, setSearch] = useState('')
  const q = useDebounced(search.trim())
  const [filter, setFilter] = useState({ status: 'OPEN', technicianId: '', page: 0 })
  const { data, isPending, isError, error } = useWorkOrders({ ...filter, q })
  const [creating, setCreating] = useState(false)

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">Work orders</h1>
          <p className="text-sm text-slate-600">Jobs for your technicians: assign, schedule and follow them.</p>
        </div>
        <div className="flex gap-2">
          <Link to="/app/schedule" className="inline-flex items-center gap-2 rounded-md px-4 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-100">
            <CalendarClock className="h-4 w-4" aria-hidden /> Schedule
          </Link>
          <Button onClick={() => setCreating(true)}>
            <Plus className="h-4 w-4" aria-hidden /> New job
          </Button>
        </div>
      </div>
      <div className="flex flex-wrap items-end gap-3">
        <SearchBox value={search} onChange={(v) => { setSearch(v); setFilter({ ...filter, page: 0 }) }} placeholder="Title or WO number" />
        <SelectField
          label="Status"
          value={filter.status}
          onChange={(status) => setFilter({ ...filter, status, page: 0 })}
          options={[
            { value: 'OPEN', label: 'Open' },
            { value: 'IN_PROGRESS', label: 'In progress' },
            { value: 'COMPLETED', label: 'Completed' },
            { value: 'CANCELLED', label: 'Cancelled' },
            { value: '', label: 'All' },
          ]}
        />
      </div>

      {isPending && <p className="text-slate-500">Loading…</p>}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && data.content.length === 0 && (
        <p className="rounded-lg border border-dashed border-slate-300 p-6 text-center text-slate-500">No work orders here.</p>
      )}
      {data && data.content.length > 0 && (
        <ul className="divide-y divide-slate-100 rounded-lg border border-slate-200 bg-white">
          {data.content.map((w) => {
            const team = w.assignments.filter((a) => a.status === 'PENDING' || a.status === 'ACCEPTED').map((a) => a.technician.name)
            return (
              <li key={w.id}>
                <Link to={`/app/work-orders/${w.id}`} className="flex flex-wrap items-center gap-x-3 gap-y-1 px-4 py-3 hover:bg-slate-50">
                  <span className="min-w-0 basis-full sm:basis-auto sm:flex-1">
                    <span className="block font-medium sm:truncate">
                      <span className="text-slate-500">{w.reference}</span> {w.title}
                    </span>
                    <span className="block text-sm text-slate-500 sm:truncate">
                      {w.customer.name} · {team.length ? team.join(', ') : 'Nobody assigned'} ·{' '}
                      {w.scheduledStart ? formatDateTime(w.scheduledStart, tz) : 'Not scheduled'}
                    </span>
                  </span>
                  <StatusBadge status={w.priority} />
                  <StatusBadge status={w.status} />
                </Link>
              </li>
            )
          })}
        </ul>
      )}
      {data && <Pager page={filter.page} totalPages={data.page.totalPages} onChange={(page) => setFilter({ ...filter, page })} />}
      {creating && <NewJobDialog onClose={() => setCreating(false)} />}
    </div>
  )
}

/** A planned job without a service request (e.g. quarterly maintenance). */
function NewJobDialog({ onClose }: { onClose: () => void }) {
  const create = useCreateWorkOrder()
  const navigate = useNavigate()
  const [customer, setCustomer] = useState<NamedRef | null>(null)
  const [f, setF] = useState({ assetId: '', title: '', description: '', priority: 'MEDIUM' as Priority })
  const [techs, setTechs] = useState<string[]>([])
  return (
    <Dialog open onClose={onClose} title="New job">
      <form
        noValidate
        className="space-y-3"
        onSubmit={(e) => {
          e.preventDefault()
          if (!customer) return
          create.mutate(
            { customerId: customer.id, assetId: f.assetId || null, title: f.title.trim(), description: f.description.trim(), priority: f.priority, technicianIds: techs },
            { onSuccess: (wo) => navigate(`/app/work-orders/${wo.id}`) },
          )
        }}
      >
        {create.isError && <Alert tone="error">{actionErrorMessage(create.error)}</Alert>}
        <div className="space-y-1 text-sm">
          <span className="font-medium text-slate-700">Customer</span>
          <CustomerPicker value={customer} onChange={(c) => { setCustomer(c); setF({ ...f, assetId: '' }) }} />
        </div>
        <AssetSelect customerId={customer?.id ?? null} value={f.assetId} onChange={(assetId) => setF({ ...f, assetId })} />
        <TextField label="Title" name="title" maxLength={150} value={f.title} onChange={(e) => setF({ ...f, title: e.target.value })} />
        <div className="space-y-1">
          <label htmlFor="wo-description" className="block text-sm font-medium text-slate-700">
            What needs to be done
          </label>
          <textarea id="wo-description" rows={3} value={f.description} onChange={(e) => setF({ ...f, description: e.target.value })} className="block w-full rounded-md border border-slate-300 px-3 py-2" />
        </div>
        <SelectField label="Priority" value={f.priority} onChange={(p) => setF({ ...f, priority: p as Priority })} options={priorityOptions} />
        <TechnicianChecklist selected={techs} onChange={setTechs} />
        <Button type="submit" className="w-full" loading={create.isPending} disabled={!customer || !f.title.trim() || !f.description.trim()}>
          Create job
        </Button>
      </form>
    </Dialog>
  )
}
