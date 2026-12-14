import { AssetsList } from '@/features/assets/components/AssetsPage'
import { ArrowLeft, UserPlus } from 'lucide-react'
import { useState } from 'react'
import { Link, useParams } from 'react-router'
import {
  useCustomer,
  useCustomerLogins,
  useInviteLogin,
  useLoginAction,
  useSetCustomerActive,
  useUpdateCustomer,
  type Customer,
} from '@/features/customers/api/customers'
import { CustomerForm } from '@/features/customers/components/CustomerForm'
import { SitePinCard } from '@/features/map/SitePinCard'
import type { Invitation } from '@/shared/api/page'
import { actionErrorMessage, toProblem } from '@/shared/api/problem'
import { Alert, Button, TextField } from '@/shared/ui/forms'
import { Dialog, InvitationLinkBox, StatusBadge } from '@/shared/ui/overlay'
import { LoadingRows, LoadingPage } from '@/shared/ui/Skeleton'

export function CustomerDetailPage() {
  const { id = '' } = useParams()
  const { data: c, isPending, isError, error } = useCustomer(id)
  const [editing, setEditing] = useState(false)
  const update = useUpdateCustomer()
  const setActive = useSetCustomerActive()

  if (isPending) return <LoadingPage />
  if (isError) {
    return <Alert tone="error">{toProblem(error).status === 404 ? 'This customer does not exist.' : toProblem(error).detail}</Alert>
  }

  const address = [c.addressLine1, c.addressLine2, [c.postalCode, c.city].filter(Boolean).join(' '), c.state, c.countryCode]
    .filter(Boolean)
    .join(', ')

  return (
    <div className="space-y-6">
      <Link to="/app/customers" className="inline-flex items-center gap-1 text-sm text-primary hover:underline">
        <ArrowLeft className="h-4 w-4" aria-hidden /> Customers
      </Link>

      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">{c.name}</h1>
          <p className="text-sm text-fg-2">
            {c.type === 'BUSINESS' ? 'Business' : 'Individual'} · <StatusBadge status={c.status} />
          </p>
        </div>
        <div className="flex gap-2">
          <Button variant="ghost" onClick={() => setEditing(true)}>
            Edit
          </Button>
          <Button
            variant="ghost"
            className={c.status === 'ACTIVE' ? 'text-danger-fg' : ''}
            loading={setActive.isPending}
            onClick={() => setActive.mutate({ c, active: c.status !== 'ACTIVE' })}
          >
            {c.status === 'ACTIVE' ? 'Deactivate' : 'Activate'}
          </Button>
        </div>
      </div>
      {setActive.isError && <Alert tone="error">{actionErrorMessage(setActive.error)}</Alert>}
      {c.status === 'INACTIVE' && (
        <Alert tone="info">Inactive: its logins can't sign in. Activating does not re-enable logins; enable the ones you trust below.</Alert>
      )}

      <section className="grid gap-4 rounded-lg border border-line bg-surface p-5 text-sm sm:grid-cols-2">
        <Info label="Email" value={c.email} />
        <Info label="Phone" value={c.phone} />
        <Info label="Address" value={address} />
        <Info label="GSTIN / tax number" value={c.taxId ?? ""} />
        <Info label="Internal notes" value={c.notes} />
      </section>

      <SitePinCard customer={c} />

      <section className="space-y-2">
        <h2 className="text-lg font-semibold">Equipment <span className="text-sm font-normal text-fg-2">(products the customer bought or we service)</span></h2>
        <AssetsList customer={{ id: c.id, name: c.name }} />
      </section>

      <LoginsSection customer={c} />

      <Dialog open={editing} onClose={() => { setEditing(false); update.reset() }} title={`Edit ${c.name}`}>
        {update.isError && <Alert tone="error">{actionErrorMessage(update.error)}</Alert>}
        <CustomerForm
          initial={c}
          submitLabel="Save changes"
          busy={update.isPending}
          onSubmit={(input) => update.mutate({ id: c.id, version: c.version, input }, { onSuccess: () => setEditing(false) })}
        />
      </Dialog>
    </div>
  )
}

function Info({ label, value }: { label: string; value?: string | null }) {
  return (
    <div>
      <div className="text-xs font-semibold uppercase tracking-wide text-fg-2">{label}</div>
      <div className="whitespace-pre-line">{value || <span className="text-fg-3">Not set</span>}</div>
    </div>
  )
}

/** People at the customer who can sign in to the customer portal. */
function LoginsSection({ customer }: { customer: Customer }) {
  const { data: logins, isPending } = useCustomerLogins(customer.id)
  const action = useLoginAction()
  const invite = useInviteLogin()
  const [inviting, setInviting] = useState(false)
  const [invitation, setInvitation] = useState<Invitation | null>(null)
  const [form, setForm] = useState({ fullName: '', email: '' })
  const inactive = customer.status !== 'ACTIVE'

  const closeInvite = () => {
    setInviting(false)
    setInvitation(null)
    setForm({ fullName: '', email: '' })
    invite.reset()
  }

  return (
    <section className="space-y-3">
      <div className="flex items-center justify-between">
        <h2 className="text-lg font-semibold">Portal logins</h2>
        <Button variant="ghost" disabled={inactive} onClick={() => setInviting(true)}>
          <UserPlus className="h-4 w-4" aria-hidden /> Invite login
        </Button>
      </div>
      {action.isError && <Alert tone="error">{actionErrorMessage(action.error)}</Alert>}
      {invitation && !inviting && <InvitationLinkBox {...invitation} />}
      {isPending && <LoadingRows />}
      {logins && logins.length === 0 && (
        <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-4 py-6 text-center text-sm text-fg-2">
          Nobody from this customer can sign in yet.
        </p>
      )}
      {logins && logins.length > 0 && (
        <ul className="divide-y divide-line rounded-lg border border-line bg-surface">
          {logins.map((l) => (
            <li key={l.id} className="flex flex-wrap items-center gap-3 px-4 py-3 text-sm">
              <span className="min-w-0 flex-1">
                <span className="block font-medium">{l.fullName}</span>
                <span className="block text-fg-2">{l.email}</span>
              </span>
              <StatusBadge status={l.status} />
              {l.status === 'INVITED' && (
                <Button variant="ghost" disabled={inactive} onClick={() => action.mutate({ customerId: customer.id, login: l, action: 'invitation' }, { onSuccess: (r) => setInvitation(r.invitation) })}>
                  New link
                </Button>
              )}
              {l.status === 'ACTIVE' && (
                <Button variant="ghost" className="text-danger-fg" onClick={() => action.mutate({ customerId: customer.id, login: l, action: 'disable' })}>
                  Disable
                </Button>
              )}
              {l.status === 'DISABLED' && (
                <Button variant="ghost" disabled={inactive} onClick={() => action.mutate({ customerId: customer.id, login: l, action: 'enable' })}>
                  Enable
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}

      <Dialog open={inviting} onClose={closeInvite} title="Invite a portal login">
        {invitation ? (
          <div className="space-y-4">
            <InvitationLinkBox {...invitation} />
            <Button className="w-full" onClick={closeInvite}>
              Done
            </Button>
          </div>
        ) : (
          <form
            noValidate
            className="space-y-3"
            onSubmit={(e) => {
              e.preventDefault()
              invite.mutate({ customerId: customer.id, fullName: form.fullName.trim(), email: form.email.trim(), phone: null }, {
                onSuccess: (r) => setInvitation(r.invitation),
              })
            }}
          >
            {invite.isError && <Alert tone="error">{actionErrorMessage(invite.error)}</Alert>}
            <TextField label="Full name" name="loginName" value={form.fullName} onChange={(e) => setForm({ ...form, fullName: e.target.value })} />
            <TextField label="Email" name="loginEmail" type="email" value={form.email} onChange={(e) => setForm({ ...form, email: e.target.value })} />
            <Button type="submit" loading={invite.isPending} className="w-full" disabled={!form.fullName.trim() || !form.email.trim()}>
              Send invitation
            </Button>
          </form>
        )}
      </Dialog>
    </section>
  )
}
