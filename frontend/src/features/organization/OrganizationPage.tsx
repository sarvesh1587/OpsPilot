import { useState, type FormEvent } from 'react'
import { toProblem } from '@/shared/api/problem'
import { useSessionUser } from '@/shared/auth/AuthProvider'
import { LoadingPage } from '@/shared/ui/Skeleton'
import { Alert, Button, TextField } from '@/shared/ui/forms'
import { useOrganization, useUpdateOrganization, type Organization } from './api'
import { EmailSettingsCard } from './EmailSettingsCard'

/** /app/settings/organization: the details printed on every invoice. ADMIN edits, MANAGER reads. */
export function OrganizationPage() {
  const { data: org, isPending, isError, error } = useOrganization()
  if (isPending) return <LoadingPage />
  if (isError) return <Alert tone="error">{toProblem(error).detail}</Alert>
  // keyed by version: after a save the form starts again from what the server stored
  return <OrganizationForm key={org.version} org={org} />
}

function OrganizationForm({ org }: { org: Organization }) {
  const user = useSessionUser()
  const canEdit = user.role === 'ADMIN'
  const save = useUpdateOrganization()
  const [f, setF] = useState({ name: org.name, contactEmail: org.contactEmail ?? '', contactPhone: org.contactPhone ?? '', address: org.address ?? '', taxId: org.taxId ?? '', invoiceNote: org.invoiceNote ?? '' })

  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value })
  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (!f.name.trim()) return
    const n = (s: string) => (s.trim() === '' ? null : s.trim())
    save.mutate({ name: f.name.trim(), contactEmail: n(f.contactEmail), contactPhone: n(f.contactPhone), address: n(f.address), taxId: n(f.taxId)?.toUpperCase() ?? null, invoiceNote: n(f.invoiceNote), version: org.version })
  }

  return (
    <div className="max-w-2xl space-y-6">
      <div>
        <h1 className="text-2xl font-bold">Organization</h1>
        <p className="text-sm text-fg-2">These details are printed on every invoice. Organization code <span className="font-mono font-semibold text-fg">{org.code}</span> · {org.timeZone}</p>
      </div>
      {!canEdit && <Alert tone="info">Only an administrator can change these details.</Alert>}
      <form onSubmit={submit} className="space-y-4 rounded-lg border border-line bg-surface p-5">
        {save.isError && <Alert tone="error">{toProblem(save.error).detail}</Alert>}
        <fieldset disabled={!canEdit} className="space-y-4">
          <TextField label="Company name" name="name" value={f.name} onChange={set('name')} error={f.name.trim() ? undefined : 'Enter the company name'} />
          <div className="space-y-1">
            <label htmlFor="org-address" className="block text-[13px] font-medium text-fg-2">Address</label>
            <textarea id="org-address" rows={3} maxLength={300} className="field" value={f.address} onChange={set('address')} />
          </div>
          <div className="grid gap-4 sm:grid-cols-2">
            <TextField label="Email on invoices" name="contactEmail" type="email" value={f.contactEmail} onChange={set('contactEmail')} />
            <TextField label="Phone on invoices" name="contactPhone" type="tel" value={f.contactPhone} onChange={set('contactPhone')} />
          </div>
          <TextField label="GSTIN / tax number" name="taxId" className="font-mono" autoCapitalize="characters" maxLength={30} value={f.taxId} onChange={set('taxId')} />
          <div className="space-y-1">
            <label htmlFor="org-note" className="block text-[13px] font-medium text-fg-2">Invoice footer (bank details, payment terms)</label>
            <textarea id="org-note" rows={3} maxLength={1000} className="field" value={f.invoiceNote} onChange={set('invoiceNote')} />
          </div>
        </fieldset>
        {canEdit && <Button type="submit" loading={save.isPending}>Save details</Button>}
      </form>
      {canEdit && <EmailSettingsCard />}
    </div>
  )
}
