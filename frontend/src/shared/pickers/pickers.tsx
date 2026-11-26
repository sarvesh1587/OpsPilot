import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { z } from 'zod'
import { httpClient } from '@/shared/api/httpClient'
import { pageSchema } from '@/shared/api/page'
import { useActiveTechnicians } from '@/shared/pickers/data'

const refSchema = z.object({ id: z.string(), name: z.string() })
export type NamedRef = z.infer<typeof refSchema>

/** Type a few letters, pick an ACTIVE customer. */
export function CustomerPicker({ value, onChange }: { value: NamedRef | null; onChange: (c: NamedRef | null) => void }) {
  const [q, setQ] = useState('')
  const { data } = useQuery({
    queryKey: ['customers', 'picker', q],
    queryFn: async () =>
      pageSchema(refSchema.passthrough()).parse(
        (await httpClient.get('/v1/customers', { params: { q: q || undefined, status: 'ACTIVE', size: 8, sort: 'name,asc' } })).data,
      ).content,
    enabled: value === null,
  })
  if (value) {
    return (
      <div className="flex items-center justify-between rounded-md border border-slate-300 px-3 py-2 text-sm">
        <span className="font-medium">{value.name}</span>
        <button type="button" className="text-blue-600 hover:underline" onClick={() => onChange(null)}>
          Change
        </button>
      </div>
    )
  }
  return (
    <div className="space-y-1">
      <input
        type="search"
        aria-label="Find customer"
        placeholder="Type a customer name"
        value={q}
        onChange={(e) => setQ(e.target.value)}
        className="w-full rounded-md border border-slate-300 px-3 py-2 text-sm"
      />
      <ul className="max-h-40 overflow-y-auto rounded-md border border-slate-200 text-sm" aria-label="Customers">
        {(data ?? []).map((c) => (
          <li key={c.id}>
            <button type="button" className="w-full px-3 py-1.5 text-left hover:bg-slate-100" onClick={() => onChange({ id: c.id, name: c.name })}>
              {c.name}
            </button>
          </li>
        ))}
        {data?.length === 0 && <li className="px-3 py-1.5 text-slate-500">No active customer matches.</li>}
      </ul>
    </div>
  )
}

/** Optional asset of the chosen customer. */
export function AssetSelect({ customerId, value, onChange }: { customerId: string | null; value: string; onChange: (id: string) => void }) {
  const { data } = useQuery({
    queryKey: ['assets', 'picker', customerId],
    queryFn: async () =>
      pageSchema(refSchema.passthrough()).parse(
        (await httpClient.get('/v1/assets', { params: { customerId, status: 'ACTIVE', size: 100, sort: 'name,asc' } })).data,
      ).content,
    enabled: !!customerId,
  })
  return (
    <label className="flex flex-col gap-1 text-sm font-medium text-slate-700">
      Equipment (optional)
      <select value={value} onChange={(e) => onChange(e.target.value)} disabled={!customerId} className="rounded-md border border-slate-300 bg-white px-2 py-2 font-normal disabled:bg-slate-100">
        <option value="">None / not sure</option>
        {(data ?? []).map((a) => (
          <option key={a.id} value={a.id}>
            {a.name}
          </option>
        ))}
      </select>
    </label>
  )
}

/** Tick the technicians to put on a job. Only ACTIVE technicians are offered; `available` marks who is free. */
export function TechnicianChecklist({
  selected,
  onChange,
  exclude = [],
  available,
}: {
  selected: string[]
  onChange: (ids: string[]) => void
  exclude?: string[]
  available?: Set<string>
}) {
  const { data, isPending } = useActiveTechnicians()
  if (isPending) return <p className="text-sm text-slate-500">Loading technicians…</p>
  const techs = (data ?? []).filter((t) => !exclude.includes(t.id))
  if (techs.length === 0) return <p className="text-sm text-slate-500">No other active technicians.</p>
  return (
    <fieldset className="space-y-1 text-sm">
      <legend className="mb-1 font-medium text-slate-700">Technicians</legend>
      {techs.map((t) => (
        <label key={t.id} className="flex items-center gap-2">
          <input
            type="checkbox"
            checked={selected.includes(t.id)}
            onChange={(e) => onChange(e.target.checked ? [...selected, t.id] : selected.filter((x) => x !== t.id))}
          />
          {t.fullName}
          {available && (available.has(t.id) ? <span className="text-xs text-green-700">free</span> : <span className="text-xs text-red-700">busy</span>)}
        </label>
      ))}
    </fieldset>
  )
}
