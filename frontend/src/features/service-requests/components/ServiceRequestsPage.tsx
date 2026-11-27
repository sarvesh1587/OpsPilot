import { Plus } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { useCreateParam } from '@/shared/useCreateParam'
import { useLogServiceRequest, useServiceRequests } from '@/features/service-requests/api/serviceRequests'
import { actionErrorMessage, toProblem } from '@/shared/api/problem'
import { priorityOptions, type Priority } from '@/shared/pickers/data'
import { AssetSelect, CustomerPicker, type NamedRef } from '@/shared/pickers/pickers'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { formatDateTime } from '@/shared/time'
import { Alert, Button, TextField } from '@/shared/ui/forms'
import { Dialog, Pager, SelectField, StatusBadge } from '@/shared/ui/overlay'
import { SearchBox } from '@/shared/ui/SearchBox'
import { useDebounced } from '@/shared/useDebounced'
import { LoadingRows } from '@/shared/ui/Skeleton'

/** Incoming requests: from the customer portal or logged by the office after a phone call. */
export function ServiceRequestsPage() {
  const tz = useTimeZone()
  const [search, setSearch] = useState('')
  const q = useDebounced(search.trim())
  const [filter, setFilter] = useState({ status: 'SUBMITTED', priority: '', page: 0 })
  const { data, isPending, isError, error } = useServiceRequests({ ...filter, q })
  const [logging, setLogging] = useCreateParam()

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">Service requests</h1>
          <p className="text-sm text-fg-2">Review what customers asked for, then turn approved requests into jobs.</p>
        </div>
        <Button onClick={() => setLogging(true)}>
          <Plus className="h-4 w-4" aria-hidden /> Log request
        </Button>
      </div>
      <div className="flex flex-wrap items-end gap-3">
        <SearchBox value={search} onChange={(v) => { setSearch(v); setFilter({ ...filter, page: 0 }) }} placeholder="Title or SR number" />
        <SelectField
          label="Status"
          value={filter.status}
          onChange={(status) => setFilter({ ...filter, status, page: 0 })}
          options={[
            { value: 'SUBMITTED', label: 'Waiting for review' },
            { value: 'APPROVED', label: 'Approved' },
            { value: 'REJECTED', label: 'Rejected' },
            { value: 'CANCELLED', label: 'Cancelled' },
            { value: '', label: 'All' },
          ]}
        />
        <SelectField label="Priority" value={filter.priority} onChange={(priority) => setFilter({ ...filter, priority, page: 0 })} options={[{ value: '', label: 'Any' }, ...priorityOptions]} />
      </div>

      {isPending && <LoadingRows />}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && data.content.length === 0 && (
        <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-6 py-10 text-center text-fg-2">No service requests here.</p>
      )}
      {data && data.content.length > 0 && (
        <ul className="divide-y divide-line rounded-lg border border-line bg-surface">
          {data.content.map((r) => (
            <li key={r.id}>
              <Link to={`/app/service-requests/${r.id}`} className="flex flex-wrap items-center gap-x-3 gap-y-1 px-4 py-3 hover:bg-surface-2">
                <span className="min-w-0 flex-1">
                  <span className="block truncate font-medium">
                    <span className="font-mono text-[0.85em] text-fg-2">{r.reference}</span> {r.title}
                  </span>
                  <span className="block truncate text-sm text-fg-2">
                    {r.customer.name}
                    {r.asset?.name ? ` · ${r.asset.name}` : ''} · {formatDateTime(r.createdAt, tz)}
                  </span>
                </span>
                <StatusBadge status={r.priority} />
                <StatusBadge status={r.status} />
              </Link>
            </li>
          ))}
        </ul>
      )}
      {data && <Pager page={filter.page} totalPages={data.page.totalPages} onChange={(page) => setFilter({ ...filter, page })} />}
      {logging && <LogRequestDialog onClose={() => setLogging(false)} />}
    </div>
  )
}

function LogRequestDialog({ onClose }: { onClose: () => void }) {
  const log = useLogServiceRequest()
  const navigate = useNavigate()
  const [customer, setCustomer] = useState<NamedRef | null>(null)
  const [f, setF] = useState({ assetId: '', title: '', description: '', priority: 'MEDIUM' as Priority, preferredDate: '' })
  const ready = customer && f.title.trim() && f.description.trim()

  return (
    <Dialog open onClose={onClose} title="Log a service request">
      <form
        noValidate
        className="space-y-3"
        onSubmit={(e) => {
          e.preventDefault()
          if (!customer) return
          log.mutate(
            { customerId: customer.id, assetId: f.assetId || null, title: f.title.trim(), description: f.description.trim(), priority: f.priority, preferredDate: f.preferredDate || null },
            { onSuccess: (sr) => navigate(`/app/service-requests/${sr.id}`) },
          )
        }}
      >
        {log.isError && <Alert tone="error">{actionErrorMessage(log.error)}</Alert>}
        <div className="space-y-1 text-sm">
          <span className="font-medium text-fg">Customer</span>
          <CustomerPicker value={customer} onChange={(c) => { setCustomer(c); setF({ ...f, assetId: '' }) }} />
        </div>
        <AssetSelect customerId={customer?.id ?? null} value={f.assetId} onChange={(assetId) => setF({ ...f, assetId })} />
        <TextField label="What is the problem?" name="title" value={f.title} onChange={(e) => setF({ ...f, title: e.target.value })} maxLength={200} />
        <div className="space-y-1">
          <label htmlFor="sr-description" className="block text-sm font-medium text-fg">
            Details
          </label>
          <textarea id="sr-description" rows={3} value={f.description} onChange={(e) => setF({ ...f, description: e.target.value })} className="field" />
        </div>
        <div className="grid gap-3 sm:grid-cols-2">
          <SelectField label="Priority" value={f.priority} onChange={(p) => setF({ ...f, priority: p as Priority })} options={priorityOptions} />
          <TextField label="Preferred date (optional)" name="preferredDate" type="date" value={f.preferredDate} onChange={(e) => setF({ ...f, preferredDate: e.target.value })} />
        </div>
        <Button type="submit" className="w-full" loading={log.isPending} disabled={!ready}>
          Log request
        </Button>
      </form>
    </Dialog>
  )
}
