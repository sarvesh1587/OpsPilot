import { ArrowLeft, PackageCheck, Plus, Send, Trash2, X } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { useItemOptions, useWarehouses, type Item } from '@/features/inventory/api/inventory'
import {
  poStatuses, usePoAction, usePurchaseOrder, usePurchaseOrders, useReceiveGoods, useReorderSuggestions, useSavePurchaseOrder,
  useSaveSupplier, useSupplierOptions, useSuppliers, type PoInput, type PurchaseOrder, type Supplier,
} from '@/features/inventory/api/purchasing'
import { actionErrorMessage, toProblem } from '@/shared/api/problem'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { formatMoney } from '@/shared/money'
import { formatDateTime } from '@/shared/time'
import { Alert, Button, TextField } from '@/shared/ui/forms'
import { Dialog, Pager, SelectField, StatusBadge } from '@/shared/ui/overlay'
import { SearchBox } from '@/shared/ui/SearchBox'
import { LoadingPage, LoadingRows } from '@/shared/ui/Skeleton'
import { useDebounced } from '@/shared/useDebounced'

const qty = /^\d{1,7}(\.\d{1,3})?$/
const money = /^\d{1,10}(\.\d{1,2})?$/
const empty = (text: string) => <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-6 py-10 text-center text-fg-2">{text}</p>
const statusLabel = (s: string) => (s.charAt(0) + s.slice(1).toLowerCase()).replaceAll('_', ' ')

// ---------------------------------------------------------------- reorder suggestions

/** Items at or below their reorder level, per store. Pick some, choose a supplier, get a draft purchase order. */
export function ReorderPage() {
  const { data, isPending, isError, error } = useReorderSuggestions()
  const [picked, setPicked] = useState<Set<string>>(new Set())
  const [ordering, setOrdering] = useState(false)
  const key = (s: { warehouse: { id: string }; item: { id: string } }) => `${s.warehouse.id}/${s.item.id}`
  const chosen = (data ?? []).filter((s) => picked.has(key(s)))
  const oneStore = new Set(chosen.map((s) => s.warehouse.id)).size === 1
  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm text-fg-2">Items at or below their reorder level. The suggestion refills to twice that level, minus what is already on order.</p>
        <Button disabled={!chosen.length || !oneStore} onClick={() => setOrdering(true)}><Plus className="h-4 w-4" aria-hidden /> Create purchase order</Button>
      </div>
      {chosen.length > 0 && !oneStore && <Alert tone="error">One purchase order goes to one store. Pick items from the same store.</Alert>}
      {isPending && <LoadingRows />}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && data.length === 0 && empty('Nothing to reorder. Every item is above its reorder level.')}
      {data && data.length > 0 && (
        <div tabIndex={0} className="overflow-x-auto rounded-lg border border-line bg-surface">
          <table className="w-full min-w-[44rem] text-sm">
            <thead className="border-b border-line bg-surface-2 text-left text-fg-2">
              <tr>
                <th className="w-10 px-3 py-2"><span className="sr-only">Pick</span></th>
                <th className="px-3 py-2 font-medium">Store</th><th className="px-3 py-2 font-medium">Item</th>
                <th className="px-3 py-2 text-right font-medium">On hand</th><th className="px-3 py-2 text-right font-medium">Reorder at</th>
                <th className="px-3 py-2 text-right font-medium">On order</th><th className="px-3 py-2 text-right font-medium">Suggested</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-line">
              {data.map((s) => (
                <tr key={key(s)}>
                  <td className="px-3 py-2">
                    <input type="checkbox" aria-label={`Pick ${s.item.name} for ${s.warehouse.name}`} disabled={s.suggested <= 0} checked={picked.has(key(s))}
                      onChange={(e) => { const n = new Set(picked); if (e.target.checked) n.add(key(s)); else n.delete(key(s)); setPicked(n) }} />
                  </td>
                  <td className="px-3 py-2">{s.warehouse.name}</td>
                  <td className="px-3 py-2"><span className="font-mono text-[0.85em] text-fg-2">{s.item.code}</span> {s.item.name}</td>
                  <td className="px-3 py-2 text-right font-medium text-danger-fg">{s.quantity} {s.unit}</td>
                  <td className="px-3 py-2 text-right text-fg-2">{s.reorderLevel}</td>
                  <td className="px-3 py-2 text-right">{s.onOrder}</td>
                  <td className="px-3 py-2 text-right font-semibold">{s.suggested}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {ordering && (
        <PurchaseOrderDialog onClose={() => setOrdering(false)} preset={{
          warehouseId: chosen[0].warehouse.id,
          lines: chosen.map((s) => ({ itemId: s.item.id, quantity: String(s.suggested), unitCost: s.lastUnitCost != null ? String(s.lastUnitCost) : '' })),
        }} />
      )}
    </div>
  )
}

// ---------------------------------------------------------------- purchase orders

export function PurchaseOrdersPage() {
  const [search, setSearch] = useState('')
  const q = useDebounced(search.trim())
  const [f, setF] = useState({ status: '', page: 0 })
  const { data, isPending, isError, error } = usePurchaseOrders({ ...f, q })
  const [creating, setCreating] = useState(false)
  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-end gap-3">
        <SearchBox value={search} onChange={(v) => { setSearch(v); setF({ ...f, page: 0 }) }} placeholder="PO number" />
        <SelectField label="Status" value={f.status} onChange={(status) => setF({ status, page: 0 })} options={[{ value: '', label: 'All' }, ...poStatuses.map((s) => ({ value: s, label: statusLabel(s) }))]} />
        <Button className="ml-auto" onClick={() => setCreating(true)}><Plus className="h-4 w-4" aria-hidden /> New purchase order</Button>
      </div>
      {isPending && <LoadingRows />}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && data.content.length === 0 && empty('No purchase orders yet.')}
      {data && data.content.length > 0 && (
        <div tabIndex={0} className="overflow-x-auto rounded-lg border border-line bg-surface">
          <table className="w-full min-w-[40rem] text-sm">
            <thead className="border-b border-line bg-surface-2 text-left text-fg-2">
              <tr><th className="px-3 py-2 font-medium">Number</th><th className="px-3 py-2 font-medium">Supplier</th><th className="px-3 py-2 font-medium">Deliver to</th><th className="px-3 py-2 font-medium">Status</th><th className="px-3 py-2 font-medium">Expected</th><th className="px-3 py-2 text-right font-medium">Total</th></tr>
            </thead>
            <tbody className="divide-y divide-line">
              {data.content.map((p) => (
                <tr key={p.id}>
                  <td className="px-3 py-2"><Link to={`/app/inventory/purchase-orders/${p.id}`} className="font-mono font-medium text-primary hover:underline">{p.number}</Link></td>
                  <td className="px-3 py-2">{p.supplier.name}</td>
                  <td className="px-3 py-2 text-fg-2">{p.warehouse.name}</td>
                  <td className="px-3 py-2"><StatusBadge status={p.status} /></td>
                  <td className="px-3 py-2 text-fg-2">{p.expectedOn ?? '–'}</td>
                  <td className="px-3 py-2 text-right">{formatMoney(p.total, p.currency)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {data && <Pager page={f.page} totalPages={data.page.totalPages} onChange={(page) => setF({ ...f, page })} />}
      {creating && <PurchaseOrderDialog onClose={() => setCreating(false)} />}
    </div>
  )
}

interface LineDraft { itemId: string; quantity: string; unitCost: string }

/** New draft (optionally pre-filled from reorder suggestions) or edit of an existing draft. */
function PurchaseOrderDialog({ po, preset, onClose }: { po?: PurchaseOrder; preset?: { warehouseId: string; lines: LineDraft[] }; onClose: () => void }) {
  const save = useSavePurchaseOrder()
  const navigate = useNavigate()
  const { data: suppliers } = useSupplierOptions()
  const { data: ws } = useWarehouses()
  const { data: items } = useItemOptions()
  const [f, setF] = useState({
    supplierId: po?.supplier.id ?? '', warehouseId: po?.warehouse.id ?? preset?.warehouseId ?? '', expectedOn: po?.expectedOn ?? '', notes: po?.notes ?? '',
  })
  const [lines, setLines] = useState<LineDraft[]>(
    po?.lines.map((l) => ({ itemId: l.item.id, quantity: String(l.quantityOrdered), unitCost: String(l.unitCost) })) ?? preset?.lines ?? [{ itemId: '', quantity: '', unitCost: '' }],
  )
  const setLine = (n: number, patch: Partial<LineDraft>) => setLines(lines.map((l, i) => (i === n ? { ...l, ...patch } : l)))
  const linesOk = lines.length > 0 && lines.every((l) => l.itemId && qty.test(l.quantity) && Number(l.quantity) > 0 && money.test(l.unitCost))
    && new Set(lines.map((l) => l.itemId)).size === lines.length
  const ready = f.supplierId && f.warehouseId && linesOk
  const total = linesOk ? lines.reduce((sum, l) => sum + Math.round(Number(l.quantity) * Number(l.unitCost) * 100), 0) / 100 : null
  const input = (): PoInput => ({
    supplierId: f.supplierId, warehouseId: f.warehouseId, currency: po?.currency ?? 'INR', expectedOn: f.expectedOn || null, notes: f.notes.trim() || null,
    lines: lines.map((l) => ({ itemId: l.itemId, quantity: Number(l.quantity), unitCost: Number(l.unitCost) })),
  })
  const itemLabel = (i: Item) => `${i.sku} · ${i.name}`
  return (
    <Dialog open onClose={onClose} title={po ? `Edit ${po.number}` : 'New purchase order'}>
      {save.isError && <Alert tone="error">{actionErrorMessage(save.error)}</Alert>}
      {suppliers && suppliers.length === 0 && <Alert tone="error">Add a supplier first (Suppliers tab).</Alert>}
      <div className="grid gap-3 sm:grid-cols-2">
        <SelectField label="Supplier" value={f.supplierId} onChange={(supplierId) => setF({ ...f, supplierId })} options={[{ value: '', label: 'Choose…' }, ...(suppliers ?? []).map((s) => ({ value: s.id, label: s.name }))]} />
        <SelectField label="Deliver to" value={f.warehouseId} onChange={(warehouseId) => setF({ ...f, warehouseId })}
          options={[{ value: '', label: 'Choose…' }, ...(ws ?? []).filter((w) => w.status === 'ACTIVE').map((w) => ({ value: w.id, label: `${w.name} (${w.code})` }))]} />
      </div>
      <fieldset className="space-y-2">
        <legend className="mb-1 text-[13px] font-medium text-fg-2">Items</legend>
        {lines.map((l, n) => (
          <div key={n} className="grid grid-cols-[1fr_5rem_6rem_auto] items-end gap-2">
            <SelectField label={`Item ${n + 1}`} value={l.itemId} onChange={(itemId) => setLine(n, { itemId })} options={[{ value: '', label: 'Choose…' }, ...(items ?? []).map((i) => ({ value: i.id, label: itemLabel(i) }))]} />
            <TextField label="Qty" name={`qty-${n}`} inputMode="decimal" value={l.quantity} onChange={(e) => setLine(n, { quantity: e.target.value.trim() })} />
            <TextField label="Unit cost" name={`cost-${n}`} inputMode="decimal" value={l.unitCost} onChange={(e) => setLine(n, { unitCost: e.target.value.trim() })} />
            <button type="button" aria-label={`Remove item ${n + 1}`} className="mb-1 rounded p-2 text-fg-2 hover:bg-surface-2 disabled:opacity-40" disabled={lines.length === 1}
              onClick={() => setLines(lines.filter((_, i) => i !== n))}><Trash2 className="h-4 w-4" aria-hidden /></button>
          </div>
        ))}
        <Button variant="ghost" onClick={() => setLines([...lines, { itemId: '', quantity: '', unitCost: '' }])}><Plus className="h-4 w-4" aria-hidden /> Add item</Button>
        {new Set(lines.map((l) => l.itemId)).size !== lines.length && <p className="text-sm text-danger-fg">Each item only once.</p>}
      </fieldset>
      <div className="grid gap-3 sm:grid-cols-2">
        <TextField label="Expected on (optional)" name="expectedOn" type="date" value={f.expectedOn} onChange={(e) => setF({ ...f, expectedOn: e.target.value })} />
        <TextField label="Notes (optional)" name="notes" maxLength={2000} value={f.notes} onChange={(e) => setF({ ...f, notes: e.target.value })} />
      </div>
      {total != null && <p className="text-right text-sm">Total <span className="font-semibold">{formatMoney(total, po?.currency ?? 'INR')}</span></p>}
      <Button className="w-full" disabled={!ready} loading={save.isPending}
        onClick={() => save.mutate({ po, input: input() }, { onSuccess: (saved) => { onClose(); if (!po) void navigate(`/app/inventory/purchase-orders/${saved.id}`) } })}>
        {po ? 'Save changes' : 'Create draft'}
      </Button>
    </Dialog>
  )
}

export function PurchaseOrderDetailPage() {
  const { id = '' } = useParams()
  const tz = useTimeZone()
  const { data: po, isPending, isError, error } = usePurchaseOrder(id)
  const action = usePoAction()
  const [dialog, setDialog] = useState<null | 'edit' | 'receive'>(null)
  if (isPending) return <LoadingPage />
  if (isError) return <Alert tone="error">{toProblem(error).status === 404 ? 'This purchase order does not exist.' : toProblem(error).detail}</Alert>
  const m = (n: number) => formatMoney(n, po.currency)
  const open = po.status === 'ORDERED' || po.status === 'PARTIALLY_RECEIVED'
  return (
    <div className="max-w-4xl space-y-4">
      <Link to="/app/inventory/purchase-orders" className="inline-flex items-center gap-1 text-sm text-primary hover:underline"><ArrowLeft className="h-4 w-4" aria-hidden /> Purchase orders</Link>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="font-mono text-xl font-bold">{po.number}</h2>
          <p className="text-sm text-fg-2">{po.supplier.name} · deliver to {po.warehouse.name}{po.expectedOn && ` · expected ${po.expectedOn}`}</p>
          <p className="mt-1"><StatusBadge status={po.status} /></p>
        </div>
        <div className="flex flex-wrap gap-2">
          {po.status === 'DRAFT' && <Button variant="ghost" onClick={() => setDialog('edit')}>Edit</Button>}
          {po.status === 'DRAFT' && <Button loading={action.isPending} onClick={() => action.mutate({ po, action: 'order' })}><Send className="h-4 w-4" aria-hidden /> Mark as ordered</Button>}
          {open && <Button onClick={() => setDialog('receive')}><PackageCheck className="h-4 w-4" aria-hidden /> Receive goods</Button>}
          {(po.status === 'DRAFT' || po.status === 'ORDERED') && <Button variant="ghost" loading={action.isPending} onClick={() => action.mutate({ po, action: 'cancel' })}><X className="h-4 w-4" aria-hidden /> Cancel</Button>}
        </div>
      </div>
      {action.isError && <Alert tone="error">{actionErrorMessage(action.error)}</Alert>}
      <div tabIndex={0} className="overflow-x-auto rounded-lg border border-line bg-surface">
        <table className="w-full min-w-[40rem] text-sm">
          <thead className="border-b border-line bg-surface-2 text-left text-fg-2">
            <tr><th className="px-3 py-2 font-medium">Item</th><th className="px-3 py-2 text-right font-medium">Ordered</th><th className="px-3 py-2 text-right font-medium">Received</th><th className="px-3 py-2 text-right font-medium">Unit cost</th><th className="px-3 py-2 text-right font-medium">Amount</th></tr>
          </thead>
          <tbody className="divide-y divide-line">
            {po.lines.map((l) => (
              <tr key={l.id}>
                <td className="px-3 py-2"><span className="font-mono text-[0.85em] text-fg-2">{l.item.code}</span> {l.item.name}</td>
                <td className="px-3 py-2 text-right">{l.quantityOrdered} {l.unit}</td>
                <td className={`px-3 py-2 text-right ${l.remaining === 0 ? 'text-success-fg' : ''}`}>{l.quantityReceived}</td>
                <td className="px-3 py-2 text-right">{m(l.unitCost)}</td>
                <td className="px-3 py-2 text-right">{m(l.lineTotal)}</td>
              </tr>
            ))}
          </tbody>
          <tfoot><tr className="border-t border-line"><td colSpan={4} className="px-3 py-2 text-right font-medium">Total</td><td className="px-3 py-2 text-right font-semibold">{m(po.total)}</td></tr></tfoot>
        </table>
      </div>
      {po.notes && <p className="text-sm"><span className="text-fg-2">Notes: </span>{po.notes}</p>}
      <p className="text-xs text-fg-3">Created {formatDateTime(po.createdAt, tz)}{po.orderedAt && ` · ordered ${formatDateTime(po.orderedAt, tz)}`}{po.cancelledAt && ` · cancelled ${formatDateTime(po.cancelledAt, tz)}`}</p>
      {dialog === 'edit' && <PurchaseOrderDialog po={po} onClose={() => setDialog(null)} />}
      {dialog === 'receive' && <ReceiveDialog po={po} onClose={() => setDialog(null)} />}
    </div>
  )
}

function ReceiveDialog({ po, onClose }: { po: PurchaseOrder; onClose: () => void }) {
  const receive = useReceiveGoods()
  const pending = po.lines.filter((l) => l.remaining > 0)
  const [amounts, setAmounts] = useState<Record<string, string>>(Object.fromEntries(pending.map((l) => [l.id, String(l.remaining)])))
  const [note, setNote] = useState('')
  const filled = pending.filter((l) => amounts[l.id] && Number(amounts[l.id]) > 0)
  const ok = pending.every((l) => !amounts[l.id] || (qty.test(amounts[l.id]) && Number(amounts[l.id]) <= l.remaining))
  return (
    <Dialog open onClose={onClose} title={`Receive goods for ${po.number}`}>
      {receive.isError && <Alert tone="error">{actionErrorMessage(receive.error)}</Alert>}
      <p className="text-sm text-fg-2">Enter what actually arrived. Leave a line empty or 0 if it did not come yet. Stock goes into {po.warehouse.name}.</p>
      {pending.map((l) => (
        <TextField key={l.id} label={`${l.item.code} · ${l.item.name} (still to come: ${l.remaining} ${l.unit})`} name={`recv-${l.id}`} inputMode="decimal" value={amounts[l.id] ?? ''}
          onChange={(e) => setAmounts({ ...amounts, [l.id]: e.target.value.trim() })}
          error={amounts[l.id] && (!qty.test(amounts[l.id]) || Number(amounts[l.id]) > l.remaining) ? `At most ${l.remaining}` : undefined} />
      ))}
      <TextField label="Note (optional, e.g. supplier bill number)" name="note" maxLength={500} value={note} onChange={(e) => setNote(e.target.value)} />
      <Button className="w-full" disabled={!ok || filled.length === 0} loading={receive.isPending}
        onClick={() => receive.mutate({ po, note: note.trim() || null, lines: filled.map((l) => ({ lineId: l.id, quantity: Number(amounts[l.id]) })) }, { onSuccess: onClose })}>
        Add to stock
      </Button>
    </Dialog>
  )
}

// ---------------------------------------------------------------- suppliers

export function SuppliersPage() {
  const [search, setSearch] = useState('')
  const q = useDebounced(search.trim())
  const [f, setF] = useState({ status: 'ACTIVE', page: 0 })
  const { data, isPending, isError, error } = useSuppliers({ ...f, q })
  const [editing, setEditing] = useState<Supplier | 'new' | null>(null)
  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-end gap-3">
        <SearchBox value={search} onChange={(v) => { setSearch(v); setF({ ...f, page: 0 }) }} placeholder="Name or contact" />
        <SelectField label="Status" value={f.status} onChange={(status) => setF({ status, page: 0 })} options={[{ value: 'ACTIVE', label: 'Active' }, { value: 'INACTIVE', label: 'Inactive' }, { value: '', label: 'All' }]} />
        <Button className="ml-auto" onClick={() => setEditing('new')}><Plus className="h-4 w-4" aria-hidden /> New supplier</Button>
      </div>
      {isPending && <LoadingRows />}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && data.content.length === 0 && empty('No suppliers yet.')}
      <ul className="grid gap-3 sm:grid-cols-2">
        {data?.content.map((s) => (
          <li key={s.id} className="flex items-start justify-between gap-3 rounded-lg border border-line bg-surface p-4 text-sm">
            <span className="min-w-0">
              <span className="block font-semibold">{s.name} {s.status !== 'ACTIVE' && <StatusBadge status={s.status} />}</span>
              {s.contactName && <span className="block text-fg-2">{s.contactName}</span>}
              {(s.phone || s.email) && <span className="block text-fg-2">{[s.phone, s.email].filter(Boolean).join(' · ')}</span>}
              {s.taxId && <span className="block font-mono text-xs text-fg-2">GST {s.taxId}</span>}
            </span>
            <Button variant="ghost" onClick={() => setEditing(s)}>Edit</Button>
          </li>
        ))}
      </ul>
      {data && <Pager page={f.page} totalPages={data.page.totalPages} onChange={(page) => setF({ ...f, page })} />}
      {editing && <SupplierDialog s={editing === 'new' ? undefined : editing} onClose={() => setEditing(null)} />}
    </div>
  )
}

function SupplierDialog({ s, onClose }: { s?: Supplier; onClose: () => void }) {
  const save = useSaveSupplier()
  const [f, setF] = useState({ name: s?.name ?? '', contactName: s?.contactName ?? '', email: s?.email ?? '', phone: s?.phone ?? '', address: s?.address ?? '', taxId: s?.taxId ?? '', status: s?.status ?? 'ACTIVE' })
  const emailOk = !f.email || /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(f.email)
  const nn = (v: string) => v.trim() || null
  return (
    <Dialog open onClose={onClose} title={s ? `Edit ${s.name}` : 'New supplier'}>
      {save.isError && <Alert tone="error">{actionErrorMessage(save.error)}</Alert>}
      <TextField label="Name" name="name" maxLength={150} value={f.name} onChange={(e) => setF({ ...f, name: e.target.value })} />
      <div className="grid gap-3 sm:grid-cols-2">
        <TextField label="Contact person (optional)" name="contactName" maxLength={150} value={f.contactName} onChange={(e) => setF({ ...f, contactName: e.target.value })} />
        <TextField label="Phone (optional)" name="phone" maxLength={30} value={f.phone} onChange={(e) => setF({ ...f, phone: e.target.value })} />
        <TextField label="Email (optional)" name="email" type="email" maxLength={254} value={f.email} onChange={(e) => setF({ ...f, email: e.target.value.trim() })} error={!emailOk ? 'Not an email address' : undefined} />
        <TextField label="GST number (optional)" name="taxId" maxLength={30} value={f.taxId} onChange={(e) => setF({ ...f, taxId: e.target.value.trim().toUpperCase() })} />
      </div>
      <TextField label="Address (optional)" name="address" maxLength={300} value={f.address} onChange={(e) => setF({ ...f, address: e.target.value })} />
      {s && <SelectField label="Status" value={f.status} onChange={(v) => setF({ ...f, status: v as 'ACTIVE' | 'INACTIVE' })} options={[{ value: 'ACTIVE', label: 'Active' }, { value: 'INACTIVE', label: 'Inactive (no new orders)' }]} />}
      <Button className="w-full" disabled={!f.name.trim() || !emailOk} loading={save.isPending}
        onClick={() => save.mutate({ s, status: f.status, input: { name: f.name.trim(), contactName: nn(f.contactName), email: nn(f.email), phone: nn(f.phone), address: nn(f.address), taxId: nn(f.taxId) } }, { onSuccess: onClose })}>
        {s ? 'Save changes' : 'Add supplier'}
      </Button>
    </Dialog>
  )
}
