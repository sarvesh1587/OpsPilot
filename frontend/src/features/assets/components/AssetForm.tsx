import { useState } from 'react'
import type { Asset, AssetInput } from '@/features/assets/api/assets'
import { CustomerPicker, type NamedRef } from '@/shared/pickers/pickers'
import { Button, TextField } from '@/shared/ui/forms'

const blank = (s: string) => (s.trim() === '' ? null : s.trim())

/** Create and edit. Changing the customer on edit moves the equipment (API section 8). */
export function AssetForm({ initial, fixedCustomer, submitLabel, busy, onSubmit }: {
  initial?: Asset
  fixedCustomer?: NamedRef
  submitLabel: string
  busy: boolean
  onSubmit: (input: AssetInput) => void
}) {
  const [customer, setCustomer] = useState<NamedRef | null>(
    fixedCustomer ?? (initial ? { id: initial.customer.id, name: initial.customer.name ?? '' } : null),
  )
  const [f, setF] = useState({
    name: initial?.name ?? '', category: initial?.category ?? '', manufacturer: initial?.manufacturer ?? '', model: initial?.model ?? '',
    serialNumber: initial?.serialNumber ?? '', installedOn: initial?.installedOn ?? '', warrantyExpiresOn: initial?.warrantyExpiresOn ?? '',
    location: initial?.location ?? '', notes: initial?.notes ?? '',
  })
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value })
  const datesWrong = f.installedOn && f.warrantyExpiresOn && f.warrantyExpiresOn < f.installedOn
  const ready = customer && f.name.trim() && f.category.trim() && !datesWrong

  return (
    <form
      noValidate
      className="space-y-3"
      onSubmit={(e) => {
        e.preventDefault()
        if (!ready) return
        onSubmit({
          customerId: customer.id, name: f.name.trim(), category: f.category.trim(), manufacturer: blank(f.manufacturer), model: blank(f.model),
          serialNumber: blank(f.serialNumber), installedOn: blank(f.installedOn), warrantyExpiresOn: blank(f.warrantyExpiresOn),
          location: blank(f.location), notes: blank(f.notes),
        })
      }}
    >
      {!fixedCustomer && (
        <div className="space-y-1 text-sm">
          <span className="font-medium text-slate-700">Customer</span>
          <CustomerPicker value={customer} onChange={setCustomer} />
        </div>
      )}
      <div className="grid gap-3 sm:grid-cols-2">
        <TextField label="Name" name="name" maxLength={150} value={f.name} onChange={set('name')} placeholder="Lobby AC 1" />
        <TextField label="Category" name="category" maxLength={60} value={f.category} onChange={set('category')} placeholder="HVAC" />
        <TextField label="Manufacturer" name="manufacturer" maxLength={100} value={f.manufacturer} onChange={set('manufacturer')} />
        <TextField label="Model" name="model" maxLength={100} value={f.model} onChange={set('model')} />
        <TextField label="Serial number" name="serialNumber" maxLength={100} value={f.serialNumber} onChange={set('serialNumber')} />
        <TextField label="Location" name="location" maxLength={300} value={f.location} onChange={set('location')} placeholder="Ground floor" />
        <TextField label="Installed on" name="installedOn" type="date" value={f.installedOn} onChange={set('installedOn')} />
        <TextField label="Warranty until" name="warrantyExpiresOn" type="date" min={f.installedOn || undefined} value={f.warrantyExpiresOn} onChange={set('warrantyExpiresOn')}
          error={datesWrong ? 'Warranty can’t end before installation' : undefined} />
      </div>
      <label className="block space-y-1 text-sm">
        <span className="font-medium text-slate-700">Internal notes (customer doesn't see these)</span>
        <textarea rows={2} maxLength={2000} value={f.notes} onChange={set('notes')} className="block w-full rounded-md border border-slate-300 px-3 py-2" />
      </label>
      <Button type="submit" className="w-full" disabled={!ready} loading={busy}>
        {submitLabel}
      </Button>
    </form>
  )
}
