import { ArrowLeft, Plus } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { useAsset, useAssets, useCreateAsset, useRetireAsset, useUpdateAsset, type Asset } from '@/features/assets/api/assets'
import { AssetForm } from '@/features/assets/components/AssetForm'
import { actionErrorMessage, toProblem } from '@/shared/api/problem'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import type { NamedRef } from '@/shared/pickers/pickers'
import { todayIn } from '@/shared/time'
import { Alert, Button } from '@/shared/ui/forms'
import { Dialog, Pager, SelectField, StatusBadge } from '@/shared/ui/overlay'
import { SearchBox } from '@/shared/ui/SearchBox'
import { useDebounced } from '@/shared/useDebounced'

function Warranty({ until }: { until?: string | null }) {
  const today = todayIn(useTimeZone())
  if (!until) return <span className="text-slate-400">No warranty date</span>
  return until < today ? <span className="text-slate-500">Warranty ended {until}</span> : <span className="text-green-700">Warranty until {until}</span>
}

/** Equipment list; with `customer` it is the block on a customer's page. */
export function AssetsList({ customer }: { customer?: NamedRef }) {
  const [search, setSearch] = useState('')
  const q = useDebounced(search.trim())
  const [filter, setFilter] = useState({ status: 'ACTIVE', category: '', page: 0 })
  const { data, isPending, isError, error } = useAssets({ ...filter, q, customerId: customer?.id ?? '' })
  const [creating, setCreating] = useState(false)
  const create = useCreateAsset()
  const navigate = useNavigate()

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-end gap-3">
        <SearchBox value={search} onChange={(v) => { setSearch(v); setFilter({ ...filter, page: 0 }) }} placeholder="Name, model or serial" />
        <SelectField label="Status" value={filter.status} onChange={(status) => setFilter({ ...filter, status, page: 0 })}
          options={[{ value: 'ACTIVE', label: 'In use' }, { value: 'RETIRED', label: 'Retired' }, { value: '', label: 'All' }]} />
        <Button className="ml-auto" onClick={() => setCreating(true)}>
          <Plus className="h-4 w-4" aria-hidden /> Add equipment
        </Button>
      </div>
      {isPending && <p className="text-slate-500">Loading…</p>}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && data.content.length === 0 && <p className="rounded-lg border border-dashed border-slate-300 p-6 text-center text-slate-500">No equipment here.</p>}
      <ul className="divide-y divide-slate-100 rounded-lg border border-slate-200 bg-white empty:hidden">
        {data?.content.map((a) => (
          <li key={a.id}>
            <Link to={`/app/assets/${a.id}`} className="flex flex-wrap items-center gap-x-3 gap-y-1 px-4 py-3 text-sm hover:bg-slate-50">
              <span className="min-w-0 flex-1">
                <span className="block font-medium">{a.name}</span>
                <span className="block text-slate-500">
                  {[!customer && a.customer.name, a.category, a.model, a.location].filter(Boolean).join(' · ')}
                </span>
              </span>
              <span className="text-xs"><Warranty until={a.warrantyExpiresOn} /></span>
              {a.status !== 'ACTIVE' && <StatusBadge status={a.status} />}
            </Link>
          </li>
        ))}
      </ul>
      {data && <Pager page={filter.page} totalPages={data.page.totalPages} onChange={(page) => setFilter({ ...filter, page })} />}
      <Dialog open={creating} onClose={() => { setCreating(false); create.reset() }} title="Add equipment">
        {create.isError && <Alert tone="error">{actionErrorMessage(create.error)}</Alert>}
        {creating && (
          <AssetForm fixedCustomer={customer} submitLabel="Add equipment" busy={create.isPending}
            onSubmit={(input) => create.mutate(input, { onSuccess: (a) => navigate(`/app/assets/${a.id}`) })} />
        )}
      </Dialog>
    </div>
  )
}

export function AssetsPage() {
  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-2xl font-bold">Equipment</h1>
        <p className="text-sm text-slate-600">Machines you service at your customers' sites.</p>
      </div>
      <AssetsList />
    </div>
  )
}

export function AssetDetailPage() {
  const { id = '' } = useParams()
  const { data: a, isPending, isError, error } = useAsset(id)
  const [editing, setEditing] = useState(false)
  const update = useUpdateAsset()
  const retire = useRetireAsset()
  if (isPending) return <p className="text-slate-500">Loading…</p>
  if (isError) return <Alert tone="error">{toProblem(error).status === 404 ? 'This equipment does not exist.' : toProblem(error).detail}</Alert>
  return (
    <div className="space-y-5">
      <Link to="/app/assets" className="inline-flex items-center gap-1 text-sm text-blue-600 hover:underline">
        <ArrowLeft className="h-4 w-4" aria-hidden /> Equipment
      </Link>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <p className="text-sm">
            <Link to={`/app/customers/${a.customer.id}`} className="text-blue-600 hover:underline">{a.customer.name}</Link>
          </p>
          <h1 className="text-2xl font-bold">{a.name}</h1>
          <p className="mt-1"><StatusBadge status={a.status} /></p>
        </div>
        <div className="flex gap-2">
          <Button variant="ghost" onClick={() => setEditing(true)}>Edit</Button>
          <Button variant="ghost" loading={retire.isPending} onClick={() => retire.mutate({ a, retire: a.status === 'ACTIVE' })}>
            {a.status === 'ACTIVE' ? 'Retire' : 'Put back in use'}
          </Button>
        </div>
      </div>
      {retire.isError && <Alert tone="error">{actionErrorMessage(retire.error)}</Alert>}
      {a.status === 'RETIRED' && <Alert tone="info">Retired: it is no longer offered for new requests or jobs, and its history stays.</Alert>}
      <section className="grid gap-4 rounded-lg border border-slate-200 bg-white p-5 text-sm sm:grid-cols-2">
        <Info label="Category">{a.category}</Info>
        <Info label="Make / model">{[a.manufacturer, a.model].filter(Boolean).join(' ') || '–'}</Info>
        <Info label="Serial number">{a.serialNumber ?? '–'}</Info>
        <Info label="Location">{a.location ?? '–'}</Info>
        <Info label="Installed on">{a.installedOn ?? '–'}</Info>
        <Info label="Warranty"><Warranty until={a.warrantyExpiresOn} /></Info>
        <div className="sm:col-span-2"><Info label="Internal notes"><span className="whitespace-pre-line">{a.notes ?? '–'}</span></Info></div>
      </section>
      <Dialog open={editing} onClose={() => { setEditing(false); update.reset() }} title={`Edit ${a.name}`}>
        {update.isError && <Alert tone="error">{actionErrorMessage(update.error)}</Alert>}
        {editing && <EditForm a={a} busy={update.isPending} onSubmit={(input) => update.mutate({ a, input }, { onSuccess: () => setEditing(false) })} />}
      </Dialog>
    </div>
  )
}

const EditForm = ({ a, busy, onSubmit }: { a: Asset; busy: boolean; onSubmit: Parameters<typeof AssetForm>[0]['onSubmit'] }) => (
  <AssetForm initial={a} submitLabel="Save changes" busy={busy} onSubmit={onSubmit} />
)

function Info({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div>
      <div className="text-xs font-semibold uppercase tracking-wide text-slate-500">{label}</div>
      <div>{children}</div>
    </div>
  )
}
