import { ArrowDownToLine, ArrowLeftRight, Plus, SlidersHorizontal } from 'lucide-react'
import { useState } from 'react'
import { NavLink, Outlet, useSearchParams } from 'react-router'
import {
  useItemOptions, useItems, useMovements, useSaveItem, useSaveWarehouse, useStock, useStockMove, useWarehouses,
  type Item, type Movement, type StockMove, type Warehouse,
} from '@/features/inventory/api/inventory'
import { actionErrorMessage, toProblem } from '@/shared/api/problem'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { formatDateTime } from '@/shared/time'
import { Alert, Button, TextField } from '@/shared/ui/forms'
import { Dialog, Pager, SelectField, StatusBadge } from '@/shared/ui/overlay'
import { SearchBox } from '@/shared/ui/SearchBox'
import { useDebounced } from '@/shared/useDebounced'
import { LoadingRows } from '@/shared/ui/Skeleton'
import { ExportButton } from '@/shared/ui/ExportButton'

const qty = /^\d{1,7}(\.\d{1,3})?$/
const signedQty = /^-?\d{1,7}(\.\d{1,3})?$/
const tab = ({ isActive }: { isActive: boolean }) =>
  `rounded-md px-3 py-1.5 text-sm font-medium ${isActive ? 'bg-surface shadow-sm' : 'text-fg-2 hover:text-fg'}`

export function InventoryLayout() {
  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">Inventory</h1>
          <p className="text-sm text-fg-2">Parts in your stores and vans, and buying them from suppliers. Every change is recorded in the ledger.</p>
        </div>
        <ExportButton name="stock" label="Export stock CSV" />
      </div>
      <nav aria-label="Inventory" className="inline-flex flex-wrap gap-1 rounded-lg bg-surface-2 p-1">
        <NavLink to="/app/inventory/stock" className={tab}>Stock</NavLink>
        <NavLink to="/app/inventory/items" className={tab}>Items</NavLink>
        <NavLink to="/app/inventory/warehouses" className={tab}>Stores & vans</NavLink>
        <NavLink to="/app/inventory/movements" className={tab}>Ledger</NavLink>
        <NavLink to="/app/inventory/reorder" className={tab}>Reorder</NavLink>
        <NavLink to="/app/inventory/purchase-orders" className={tab}>Purchase orders</NavLink>
        <NavLink to="/app/inventory/suppliers" className={tab}>Suppliers</NavLink>
      </nav>
      <Outlet />
    </div>
  )
}

const warehouseOptions = (ws: Warehouse[] | undefined, first: string) => [
  { value: '', label: first },
  ...(ws ?? []).filter((w) => w.status === 'ACTIVE').map((w) => ({ value: w.id, label: `${w.name} (${w.code})` })),
]
const itemOptions = (items: Item[] | undefined) => [{ value: '', label: 'Choose…' }, ...(items ?? []).map((i) => ({ value: i.id, label: `${i.sku} · ${i.name}` }))]

// ---------------------------------------------------------------- stock

export function StockPage() {
  const [params, setParams] = useSearchParams() // ?itemId= comes from the low-stock notification link
  const itemId = params.get('itemId') ?? ''
  const [f, setF] = useState({ warehouseId: '', lowStock: false, page: 0 })
  const { data, isPending, isError, error } = useStock({ ...f, itemId })
  const { data: ws } = useWarehouses()
  const { data: items } = useItemOptions()
  const [move, setMove] = useState<null | StockMove['kind']>(null)

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-end gap-3">
        <SelectField label="Store / van" value={f.warehouseId} onChange={(warehouseId) => setF({ ...f, warehouseId, page: 0 })} options={warehouseOptions(ws, 'All')} />
        <SelectField label="Item" value={itemId} onChange={(v) => setParams(v ? { itemId: v } : {})} options={[{ value: '', label: 'All' }, ...itemOptions(items).slice(1)]} />
        <label className="flex items-center gap-2 pb-2 text-sm">
          <input type="checkbox" checked={f.lowStock} onChange={(e) => setF({ ...f, lowStock: e.target.checked, page: 0 })} /> Only low stock
        </label>
        <div className="ml-auto flex flex-wrap gap-2">
          <Button onClick={() => setMove('receipt')}><ArrowDownToLine className="h-4 w-4" aria-hidden /> Receive</Button>
          <Button variant="ghost" onClick={() => setMove('transfer')}><ArrowLeftRight className="h-4 w-4" aria-hidden /> Transfer</Button>
          <Button variant="ghost" onClick={() => setMove('adjustment')}><SlidersHorizontal className="h-4 w-4" aria-hidden /> Adjust</Button>
        </div>
      </div>
      {isPending && <LoadingRows />}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && data.content.length === 0 && <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-6 py-10 text-center text-fg-2">No stock here.</p>}
      {data && data.content.length > 0 && (
        <div tabIndex={0} className="overflow-x-auto rounded-lg border border-line bg-surface">
          <table className="w-full min-w-[36rem] text-sm">
            <thead className="border-b border-line bg-surface-2 text-left text-fg-2">
              <tr><th className="px-3 py-2 font-medium">Store / van</th><th className="px-3 py-2 font-medium">Item</th><th className="px-3 py-2 text-right font-medium">On hand</th><th className="px-3 py-2 text-right font-medium">Reorder at</th><th className="px-3 py-2"></th></tr>
            </thead>
            <tbody className="divide-y divide-line">
              {data.content.map((s) => (
                <tr key={s.warehouse.id + s.item.id} className={s.lowStock ? 'bg-danger-soft/50' : ''}>
                  <td className="px-3 py-2">{s.warehouse.name}</td>
                  <td className="px-3 py-2"><span className="font-mono text-[0.85em] text-fg-2">{s.item.code}</span> {s.item.name}</td>
                  <td className="px-3 py-2 text-right font-medium">{s.quantity} {s.unit}</td>
                  <td className="px-3 py-2 text-right text-fg-2">{s.reorderLevel ?? '–'}</td>
                  <td className="px-3 py-2 text-right">{s.lowStock && <span className="rounded-full bg-danger-soft px-2 py-0.5 text-xs font-semibold text-danger-fg">Low</span>}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {data && <Pager page={f.page} totalPages={data.page.totalPages} onChange={(page) => setF({ ...f, page })} />}
      {move && <StockMoveDialog kind={move} warehouses={ws} items={items} onClose={() => setMove(null)} />}
    </div>
  )
}

function StockMoveDialog({ kind, warehouses, items, onClose }: { kind: StockMove['kind']; warehouses?: Warehouse[]; items?: Item[]; onClose: () => void }) {
  const mutate = useStockMove()
  const [f, setF] = useState({ warehouseId: '', toWarehouseId: '', itemId: '', amount: '', text: '' })
  const amountOk = kind === 'adjustment' ? signedQty.test(f.amount) && Number(f.amount) !== 0 : qty.test(f.amount) && Number(f.amount) > 0
  const ready = f.warehouseId && f.itemId && amountOk && (kind !== 'transfer' || (f.toWarehouseId && f.toWarehouseId !== f.warehouseId)) && (kind !== 'adjustment' || f.text.trim())
  const title = { receipt: 'Receive stock', adjustment: 'Adjust stock (count correction)', transfer: 'Transfer stock' }[kind]
  const body = (): StockMove => {
    const note = f.text.trim() || null
    if (kind === 'receipt') return { kind, warehouseId: f.warehouseId, itemId: f.itemId, quantity: Number(f.amount), note }
    if (kind === 'transfer') return { kind, fromWarehouseId: f.warehouseId, toWarehouseId: f.toWarehouseId, itemId: f.itemId, quantity: Number(f.amount), note }
    return { kind, warehouseId: f.warehouseId, itemId: f.itemId, quantityChange: Number(f.amount), reason: f.text.trim() }
  }
  return (
    <Dialog open onClose={onClose} title={title}>
      {mutate.isError && <Alert tone="error">{actionErrorMessage(mutate.error)}</Alert>}
      <SelectField label={kind === 'transfer' ? 'From' : 'Store / van'} value={f.warehouseId} onChange={(warehouseId) => setF({ ...f, warehouseId })} options={warehouseOptions(warehouses, 'Choose…')} />
      {kind === 'transfer' && <SelectField label="To" value={f.toWarehouseId} onChange={(toWarehouseId) => setF({ ...f, toWarehouseId })} options={warehouseOptions(warehouses?.filter((w) => w.id !== f.warehouseId), 'Choose…')} />}
      <SelectField label="Item" value={f.itemId} onChange={(itemId) => setF({ ...f, itemId })} options={itemOptions(items)} />
      <TextField label={kind === 'adjustment' ? 'Change (use − to remove, e.g. -2)' : 'Quantity'} name="amount" inputMode="decimal" value={f.amount} onChange={(e) => setF({ ...f, amount: e.target.value.trim() })}
        error={f.amount && !amountOk ? 'Up to 3 decimals' + (kind === 'adjustment' ? ', not 0' : ', more than 0') : undefined} />
      <TextField label={kind === 'adjustment' ? 'Reason' : 'Note (optional)'} name="text" maxLength={500} value={f.text} onChange={(e) => setF({ ...f, text: e.target.value })} />
      <Button className="w-full" disabled={!ready} loading={mutate.isPending} onClick={() => mutate.mutate(body(), { onSuccess: onClose })}>
        Save
      </Button>
    </Dialog>
  )
}

// ---------------------------------------------------------------- items

export function ItemsPage() {
  const [search, setSearch] = useState('')
  const q = useDebounced(search.trim())
  const [f, setF] = useState({ status: 'ACTIVE', page: 0 })
  const { data, isPending, isError, error } = useItems({ ...f, q })
  const [editing, setEditing] = useState<Item | 'new' | null>(null)
  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-end gap-3">
        <SearchBox value={search} onChange={(v) => { setSearch(v); setF({ ...f, page: 0 }) }} placeholder="SKU or name" />
        <SelectField label="Status" value={f.status} onChange={(status) => setF({ status, page: 0 })} options={[{ value: 'ACTIVE', label: 'Active' }, { value: 'INACTIVE', label: 'Inactive' }, { value: '', label: 'All' }]} />
        <Button className="ml-auto" onClick={() => setEditing('new')}><Plus className="h-4 w-4" aria-hidden /> New item</Button>
      </div>
      {isPending && <LoadingRows />}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && (
        <div tabIndex={0} className="overflow-x-auto rounded-lg border border-line bg-surface">
          <table className="w-full min-w-[36rem] text-sm">
            <thead className="border-b border-line bg-surface-2 text-left text-fg-2">
              <tr><th className="px-3 py-2 font-medium">SKU</th><th className="px-3 py-2 font-medium">Name</th><th className="px-3 py-2 text-right font-medium">Price</th><th className="px-3 py-2 text-right font-medium">Reorder at</th><th className="px-3 py-2"></th></tr>
            </thead>
            <tbody className="divide-y divide-line">
              {data.content.map((i) => (
                <tr key={i.id}>
                  <td className="px-3 py-2 font-mono text-xs">{i.sku}</td>
                  <td className="px-3 py-2">{i.name} <span className="text-fg-2">/ {i.unit}</span> {i.status !== 'ACTIVE' && <StatusBadge status={i.status} />}</td>
                  <td className="px-3 py-2 text-right">{i.unitPrice.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })}</td>
                  <td className="px-3 py-2 text-right text-fg-2">{i.reorderLevel ?? '–'}</td>
                  <td className="px-3 py-2 text-right"><Button variant="ghost" onClick={() => setEditing(i)}>Edit</Button></td>
                </tr>
              ))}
              {data.content.length === 0 && <tr><td colSpan={5} className="px-3 py-6 text-center text-fg-2">No items.</td></tr>}
            </tbody>
          </table>
        </div>
      )}
      {data && <Pager page={f.page} totalPages={data.page.totalPages} onChange={(page) => setF({ ...f, page })} />}
      {editing && <ItemDialog item={editing === 'new' ? undefined : editing} onClose={() => setEditing(null)} />}
    </div>
  )
}

function ItemDialog({ item, onClose }: { item?: Item; onClose: () => void }) {
  const save = useSaveItem()
  const [f, setF] = useState({ sku: item?.sku ?? '', name: item?.name ?? '', unit: item?.unit ?? 'pcs', unitPrice: item ? String(item.unitPrice) : '', reorderLevel: item?.reorderLevel != null ? String(item.reorderLevel) : '', status: item?.status ?? 'ACTIVE' })
  const priceOk = /^\d{1,10}(\.\d{1,2})?$/.test(f.unitPrice)
  const reorderOk = f.reorderLevel === '' || /^\d{1,9}(\.\d{1,3})?$/.test(f.reorderLevel)
  const skuOk = /^[A-Za-z0-9._/-]+$/.test(f.sku)
  const ready = skuOk && f.name.trim() && f.unit.trim() && priceOk && reorderOk
  return (
    <Dialog open onClose={onClose} title={item ? `Edit ${item.sku}` : 'New item'}>
      {save.isError && <Alert tone="error">{actionErrorMessage(save.error)}</Alert>}
      <div className="grid gap-3 sm:grid-cols-2">
        <TextField label="SKU" name="sku" maxLength={60} value={f.sku} onChange={(e) => setF({ ...f, sku: e.target.value.trim() })} error={f.sku && !skuOk ? 'Letters, digits and . _ / - only' : undefined} />
        <TextField label="Unit" name="unit" maxLength={20} value={f.unit} onChange={(e) => setF({ ...f, unit: e.target.value })} />
      </div>
      <TextField label="Name" name="name" maxLength={150} value={f.name} onChange={(e) => setF({ ...f, name: e.target.value })} />
      <div className="grid gap-3 sm:grid-cols-2">
        <TextField label="Unit price" name="unitPrice" inputMode="decimal" value={f.unitPrice} onChange={(e) => setF({ ...f, unitPrice: e.target.value.trim() })} error={f.unitPrice && !priceOk ? 'A price with up to 2 decimals' : undefined} />
        <TextField label="Reorder at (optional)" name="reorderLevel" inputMode="decimal" value={f.reorderLevel} onChange={(e) => setF({ ...f, reorderLevel: e.target.value.trim() })} error={!reorderOk ? 'Up to 3 decimals' : undefined} />
      </div>
      {item && <SelectField label="Status" value={f.status} onChange={(s) => setF({ ...f, status: s as 'ACTIVE' | 'INACTIVE' })} options={[{ value: 'ACTIVE', label: 'Active' }, { value: 'INACTIVE', label: 'Inactive (no new receipts or use)' }]} />}
      <Button className="w-full" disabled={!ready} loading={save.isPending}
        onClick={() => save.mutate({ item, status: f.status, input: { sku: f.sku, name: f.name.trim(), unit: f.unit.trim(), unitPrice: Number(f.unitPrice), reorderLevel: f.reorderLevel === '' ? null : Number(f.reorderLevel) } }, { onSuccess: onClose })}>
        {item ? 'Save changes' : 'Create item'}
      </Button>
    </Dialog>
  )
}

// ---------------------------------------------------------------- warehouses

export function WarehousesPage() {
  const { data, isPending, isError, error } = useWarehouses()
  const [editing, setEditing] = useState<Warehouse | 'new' | null>(null)
  return (
    <div className="space-y-3">
      <div className="flex justify-end"><Button onClick={() => setEditing('new')}><Plus className="h-4 w-4" aria-hidden /> New store or van</Button></div>
      {isPending && <LoadingRows />}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      <ul className="grid gap-3 sm:grid-cols-2">
        {data?.map((w) => (
          <li key={w.id} className="flex items-start justify-between gap-3 rounded-lg border border-line bg-surface p-4 text-sm">
            <span>
              <span className="block font-semibold">{w.name} <span className="font-mono text-xs text-fg-2">{w.code}</span></span>
              <span className="mt-1 flex gap-2"><StatusBadge status={w.type} />{w.status !== 'ACTIVE' && <StatusBadge status={w.status} />}</span>
              {w.address && <span className="mt-1 block text-fg-2">{w.address}</span>}
            </span>
            <Button variant="ghost" onClick={() => setEditing(w)}>Edit</Button>
          </li>
        ))}
      </ul>
      {editing && <WarehouseDialog w={editing === 'new' ? undefined : editing} onClose={() => setEditing(null)} />}
    </div>
  )
}

function WarehouseDialog({ w, onClose }: { w?: Warehouse; onClose: () => void }) {
  const save = useSaveWarehouse()
  const [f, setF] = useState({ code: w?.code ?? '', name: w?.name ?? '', type: w?.type ?? 'WAREHOUSE', address: w?.address ?? '', status: w?.status ?? 'ACTIVE' })
  const codeOk = /^[A-Za-z0-9._-]+$/.test(f.code)
  return (
    <Dialog open onClose={onClose} title={w ? `Edit ${w.name}` : 'New store or van'}>
      {save.isError && <Alert tone="error">{actionErrorMessage(save.error)}</Alert>}
      <div className="grid gap-3 sm:grid-cols-2">
        <TextField label="Code" name="code" maxLength={30} value={f.code} onChange={(e) => setF({ ...f, code: e.target.value.trim() })} error={f.code && !codeOk ? 'Letters, digits and . _ - only' : undefined} />
        <SelectField label="Type" value={f.type} onChange={(t) => setF({ ...f, type: t as 'WAREHOUSE' | 'VAN' })} options={[{ value: 'WAREHOUSE', label: 'Store' }, { value: 'VAN', label: 'Van' }]} />
      </div>
      <TextField label="Name" name="name" maxLength={150} value={f.name} onChange={(e) => setF({ ...f, name: e.target.value })} />
      <TextField label="Address (optional)" name="address" maxLength={300} value={f.address} onChange={(e) => setF({ ...f, address: e.target.value })} />
      {w && <SelectField label="Status" value={f.status} onChange={(s) => setF({ ...f, status: s as 'ACTIVE' | 'INACTIVE' })} options={[{ value: 'ACTIVE', label: 'Active' }, { value: 'INACTIVE', label: 'Inactive (must be empty)' }]} />}
      <Button className="w-full" disabled={!codeOk || !f.name.trim()} loading={save.isPending}
        onClick={() => save.mutate({ w, status: f.status, input: { code: f.code, name: f.name.trim(), type: f.type, address: f.address.trim() || null } }, { onSuccess: onClose })}>
        {w ? 'Save changes' : 'Create'}
      </Button>
    </Dialog>
  )
}

// ---------------------------------------------------------------- ledger

const moveLabel: Record<Movement['type'], string> = {
  RECEIPT: 'Received', ADJUSTMENT: 'Adjusted', TRANSFER_OUT: 'Transferred out', TRANSFER_IN: 'Transferred in',
  ISSUE_TO_WORK_ORDER: 'Used on a job', RETURN_FROM_WORK_ORDER: 'Returned from a job',
}

export function MovementsPage() {
  const tz = useTimeZone()
  const [f, setF] = useState({ itemId: '', warehouseId: '', type: '', page: 0 })
  const { data, isPending, isError, error } = useMovements(f)
  const { data: ws } = useWarehouses()
  const { data: items } = useItemOptions()
  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-end gap-3">
        <SelectField label="Store / van" value={f.warehouseId} onChange={(warehouseId) => setF({ ...f, warehouseId, page: 0 })} options={warehouseOptions(ws, 'All')} />
        <SelectField label="Item" value={f.itemId} onChange={(itemId) => setF({ ...f, itemId, page: 0 })} options={[{ value: '', label: 'All' }, ...itemOptions(items).slice(1)]} />
        <SelectField label="Type" value={f.type} onChange={(type) => setF({ ...f, type, page: 0 })} options={[{ value: '', label: 'All' }, ...Object.entries(moveLabel).map(([value, label]) => ({ value, label }))]} />
      </div>
      {isPending && <LoadingRows />}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && (
        <div tabIndex={0} className="overflow-x-auto rounded-lg border border-line bg-surface">
          <table className="w-full min-w-[44rem] text-sm">
            <thead className="border-b border-line bg-surface-2 text-left text-fg-2">
              <tr><th className="px-3 py-2 font-medium">When</th><th className="px-3 py-2 font-medium">What</th><th className="px-3 py-2 font-medium">Item</th><th className="px-3 py-2 font-medium">Store / van</th><th className="px-3 py-2 text-right font-medium">Change</th><th className="px-3 py-2 text-right font-medium">After</th><th className="px-3 py-2 font-medium">Note</th></tr>
            </thead>
            <tbody className="divide-y divide-line">
              {data.content.map((m) => (
                <tr key={m.id}>
                  <td className="whitespace-nowrap px-3 py-2 text-fg-2">{formatDateTime(m.createdAt, tz)}</td>
                  <td className="px-3 py-2">{moveLabel[m.type]}</td>
                  <td className="px-3 py-2"><span className="font-mono text-[0.85em] text-fg-2">{m.item.code}</span> {m.item.name}</td>
                  <td className="px-3 py-2">{m.warehouse.name}</td>
                  <td className={`px-3 py-2 text-right font-medium ${m.quantityChange < 0 ? 'text-danger-fg' : 'text-success-fg'}`}>{m.quantityChange > 0 ? '+' : ''}{m.quantityChange}</td>
                  <td className="px-3 py-2 text-right">{m.balanceAfter}</td>
                  <td className="px-3 py-2 text-fg-2">{m.note}</td>
                </tr>
              ))}
              {data.content.length === 0 && <tr><td colSpan={7} className="px-3 py-6 text-center text-fg-2">No movements.</td></tr>}
            </tbody>
          </table>
        </div>
      )}
      {data && <Pager page={f.page} totalPages={data.page.totalPages} onChange={(page) => setF({ ...f, page })} />}
    </div>
  )
}
