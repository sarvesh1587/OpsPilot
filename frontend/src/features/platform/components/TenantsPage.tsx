import { ArrowLeft, Plus } from 'lucide-react'
import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { useRegisterTenant, useSetTenantStatus, useTenant, useTenants } from '@/features/platform/api/tenants'
import { BackendStatusCard } from '@/features/system/components/BackendStatusCard'
import { actionErrorMessage, toProblem } from '@/shared/api/problem'
import { formatDateTime } from '@/shared/time'
import { Alert, Button, TextField } from '@/shared/ui/forms'
import { Dialog, InvitationLinkBox, Pager, SelectField, StatusBadge } from '@/shared/ui/overlay'

const browserZone = Intl.DateTimeFormat().resolvedOptions().timeZone
const zones: string[] = (() => {
  try {
    return Intl.supportedValuesOf('timeZone')
  } catch {
    return [browserZone]
  }
})()

/** SUPER_ADMIN home: every organization on the platform. Platform staff never see inside an organization (D-023). */
export function TenantsPage() {
  const [status, setStatus] = useState('')
  const [page, setPage] = useState(0)
  const { data, isPending, isError, error } = useTenants(status, page)
  const [creating, setCreating] = useState(false)
  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">Organizations</h1>
          <p className="text-sm text-slate-600">Companies using OpsPilot. You manage access; their data stays theirs.</p>
        </div>
        <Button onClick={() => setCreating(true)}><Plus className="h-4 w-4" aria-hidden /> New organization</Button>
      </div>
      <SelectField label="Status" value={status} onChange={(v) => { setStatus(v); setPage(0) }} options={[{ value: '', label: 'All' }, { value: 'ACTIVE', label: 'Active' }, { value: 'SUSPENDED', label: 'Suspended' }]} />
      {isPending && <p className="text-slate-500">Loading…</p>}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      <ul className="divide-y divide-slate-100 rounded-lg border border-slate-200 bg-white empty:hidden">
        {data?.content.map((t) => (
          <li key={t.id}>
            <Link to={`/platform/tenants/${t.id}`} className="flex flex-wrap items-center gap-x-3 gap-y-1 px-4 py-3 text-sm hover:bg-slate-50">
              <span className="min-w-0 flex-1">
                <span className="block font-medium">{t.name}</span>
                <span className="block text-slate-500">code <span className="font-mono">{t.code}</span> · {t.timeZone}</span>
              </span>
              <StatusBadge status={t.status} />
            </Link>
          </li>
        ))}
      </ul>
      {data && data.content.length === 0 && <p className="rounded-lg border border-dashed border-slate-300 p-6 text-center text-slate-500">No organizations.</p>}
      {data && <Pager page={page} totalPages={data.page.totalPages} onChange={setPage} />}
      <BackendStatusCard />
      {creating && <NewTenantDialog onClose={() => setCreating(false)} />}
    </div>
  )
}

function NewTenantDialog({ onClose }: { onClose: () => void }) {
  const register = useRegisterTenant()
  const [f, setF] = useState({ code: '', name: '', timeZone: zones.includes('Asia/Kolkata') ? 'Asia/Kolkata' : browserZone, contactEmail: '', contactPhone: '', adminName: '', adminEmail: '' })
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value })
  const codeOk = /^[a-z0-9-]{3,40}$/.test(f.code)
  const email = (s: string) => /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(s)
  const ready = codeOk && f.name.trim() && f.adminName.trim() && email(f.adminEmail) && (f.contactEmail === '' || email(f.contactEmail))
  const field = (name: string) => register.isError ? toProblem(register.error).fieldErrors.find((e) => e.field === name)?.message : undefined

  if (register.data)
    return (
      <Dialog open onClose={onClose} title="Organization created">
        <p className="text-sm">{register.data.tenant.name} is ready. Send this link to {register.data.adminInvitation.email} so they can set a password (an email is also queued).</p>
        <InvitationLinkBox setupUrl={register.data.adminInvitation.setupUrl} expiresAt={register.data.adminInvitation.expiresAt} />
        <p className="text-sm text-slate-600">They sign in with organization code <span className="font-mono font-semibold">{register.data.tenant.code}</span>.</p>
        <Button className="w-full" onClick={onClose}>Done</Button>
      </Dialog>
    )

  return (
    <Dialog open onClose={onClose} title="New organization">
      {register.isError && <Alert tone="error">{toProblem(register.error).status === 409 ? 'That organization code is taken. Choose another.' : actionErrorMessage(register.error)}</Alert>}
      <div className="grid gap-3 sm:grid-cols-2">
        <TextField label="Organization code" name="code" maxLength={40} value={f.code} onChange={(e) => setF({ ...f, code: e.target.value.toLowerCase().trim() })}
          error={(f.code && !codeOk ? '3–40 lower-case letters, digits or -' : undefined) ?? field('code')} />
        <TextField label="Name" name="name" maxLength={200} value={f.name} onChange={set('name')} error={field('name')} />
      </div>
      <SelectField label="Time zone" value={f.timeZone} onChange={(timeZone) => setF({ ...f, timeZone })} options={zones.map((z) => ({ value: z, label: z }))} />
      <div className="grid gap-3 sm:grid-cols-2">
        <TextField label="Contact email (optional)" name="contactEmail" type="email" value={f.contactEmail} onChange={set('contactEmail')} error={field('contactEmail')} />
        <TextField label="Contact phone (optional)" name="contactPhone" type="tel" value={f.contactPhone} onChange={set('contactPhone')} error={field('contactPhone')} />
      </div>
      <fieldset className="space-y-3 rounded-md border border-slate-200 p-3">
        <legend className="px-1 text-sm font-medium text-slate-700">First admin</legend>
        <TextField label="Full name" name="adminName" maxLength={150} value={f.adminName} onChange={set('adminName')} error={field('admin.fullName')} />
        <TextField label="Email" name="adminEmail" type="email" value={f.adminEmail} onChange={set('adminEmail')} error={field('admin.email')} />
      </fieldset>
      <Button className="w-full" disabled={!ready} loading={register.isPending}
        onClick={() => register.mutate({
          code: f.code, name: f.name.trim(), timeZone: f.timeZone, contactEmail: f.contactEmail.trim() || null, contactPhone: f.contactPhone.trim() || null,
          admin: { fullName: f.adminName.trim(), email: f.adminEmail.trim() },
        })}>
        Create organization
      </Button>
    </Dialog>
  )
}

export function TenantDetailPage() {
  const { id = '' } = useParams()
  const { data: t, isPending, isError, error } = useTenant(id)
  const setStatus = useSetTenantStatus()
  const [confirming, setConfirming] = useState(false)
  if (isPending) return <p className="text-slate-500">Loading…</p>
  if (isError) return <Alert tone="error">{toProblem(error).status === 404 ? 'Organization not found.' : toProblem(error).detail}</Alert>
  const tz = Intl.DateTimeFormat().resolvedOptions().timeZone
  return (
    <div className="max-w-2xl space-y-5">
      <Link to="/platform" className="inline-flex items-center gap-1 text-sm text-blue-600 hover:underline">
        <ArrowLeft className="h-4 w-4" aria-hidden /> Organizations
      </Link>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">{t.name}</h1>
          <p className="mt-1 flex items-center gap-2 text-sm text-slate-600"><span className="font-mono">{t.code}</span> <StatusBadge status={t.status} /></p>
        </div>
        {t.status === 'ACTIVE' ? (
          <Button variant="ghost" className="text-red-700" onClick={() => setConfirming(true)}>Suspend</Button>
        ) : (
          <Button loading={setStatus.isPending} onClick={() => setStatus.mutate({ t, status: 'ACTIVE' })}>Reactivate</Button>
        )}
      </div>
      {setStatus.isError && <Alert tone="error">{actionErrorMessage(setStatus.error)}</Alert>}
      {t.status === 'SUSPENDED' && <Alert tone="info">Suspended: nobody in this organization can sign in. Their data is kept.</Alert>}
      <dl className="grid gap-3 rounded-lg border border-slate-200 bg-white p-5 text-sm sm:grid-cols-2">
        <div><dt className="text-xs font-semibold uppercase text-slate-500">Time zone</dt><dd>{t.timeZone}</dd></div>
        <div><dt className="text-xs font-semibold uppercase text-slate-500">Contact</dt><dd>{[t.contactEmail, t.contactPhone].filter(Boolean).join(' · ') || '–'}</dd></div>
        <div><dt className="text-xs font-semibold uppercase text-slate-500">Created</dt><dd>{formatDateTime(t.createdAt, tz)}</dd></div>
        <div><dt className="text-xs font-semibold uppercase text-slate-500">Last change</dt><dd>{formatDateTime(t.updatedAt, tz)}</dd></div>
      </dl>
      <Dialog open={confirming} onClose={() => setConfirming(false)} title={`Suspend ${t.name}?`}>
        <p className="text-sm">Everyone in this organization is signed out within 15 minutes and can't sign in until you reactivate it. Nothing is deleted.</p>
        <Button className="w-full" loading={setStatus.isPending} onClick={() => setStatus.mutate({ t, status: 'SUSPENDED' }, { onSuccess: () => setConfirming(false) })}>Suspend organization</Button>
      </Dialog>
    </div>
  )
}
