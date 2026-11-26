import { zodResolver } from '@hookform/resolvers/zod'
import { UserPlus } from 'lucide-react'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import {
  employeeRoles,
  useEmployees,
  useInviteEmployee,
  useResendInvitation,
  useSetEmployeeEnabled,
  useUpdateEmployee,
  type Employee,
  type EmployeeRole,
} from '@/features/employees/api/employees'
import type { Invitation } from '@/shared/api/page'
import { actionErrorMessage, toProblem } from '@/shared/api/problem'
import { useSessionUser } from '@/shared/auth/AuthProvider'
import { useHasRole } from '@/shared/auth/useHasRole'
import { Alert, Button, TextField } from '@/shared/ui/forms'
import { Dialog, InvitationLinkBox, Pager, SelectField, StatusBadge } from '@/shared/ui/overlay'

const roleLabel: Record<EmployeeRole, string> = { ADMIN: 'Admin', MANAGER: 'Manager', TECHNICIAN: 'Technician' }
const roleOptions = employeeRoles.map((r) => ({ value: r, label: roleLabel[r] }))
const dateFmt = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium' })

/** Staff list. Managers see it read-only; only admins invite, edit and disable (API section 6). */
export function EmployeesPage() {
  const isAdmin = useHasRole('ADMIN')
  const me = useSessionUser()
  const [filter, setFilter] = useState({ role: '', status: '', page: 0 })
  const { data, isPending, isError, error } = useEmployees(filter)
  const [inviting, setInviting] = useState(false)
  const [editing, setEditing] = useState<Employee | null>(null)

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">Employees</h1>
          <p className="text-sm text-slate-600">Admins, managers and technicians of your organization.</p>
        </div>
        {isAdmin && (
          <Button onClick={() => setInviting(true)}>
            <UserPlus className="h-4 w-4" aria-hidden /> Invite employee
          </Button>
        )}
      </div>

      <div className="flex flex-wrap gap-3">
        <SelectField
          label="Role"
          value={filter.role}
          onChange={(role) => setFilter({ ...filter, role, page: 0 })}
          options={[{ value: '', label: 'All roles' }, ...roleOptions]}
        />
        <SelectField
          label="Status"
          value={filter.status}
          onChange={(status) => setFilter({ ...filter, status, page: 0 })}
          options={[
            { value: '', label: 'All' },
            { value: 'ACTIVE', label: 'Active' },
            { value: 'INVITED', label: 'Invited' },
            { value: 'DISABLED', label: 'Disabled' },
          ]}
        />
      </div>

      {isPending && <p className="text-slate-500">Loading…</p>}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && data.content.length === 0 && (
        <p className="rounded-lg border border-dashed border-slate-300 p-6 text-center text-slate-500">No employees match.</p>
      )}

      {data && data.content.length > 0 && (
        <div className="overflow-x-auto rounded-lg border border-slate-200 bg-white">
          <table className="w-full text-left text-sm">
            <thead className="border-b border-slate-200 bg-slate-50 text-xs uppercase tracking-wide text-slate-500">
              <tr>
                <th className="px-4 py-2">Name</th>
                <th className="hidden px-4 py-2 md:table-cell">Email</th>
                <th className="px-4 py-2">Role</th>
                <th className="px-4 py-2">Status</th>
                <th className="hidden px-4 py-2 lg:table-cell">Last sign-in</th>
                {isAdmin && <th className="px-4 py-2 text-right">Actions</th>}
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {data.content.map((e) => (
                <tr key={e.id}>
                  <td className="px-4 py-2">
                    <div className="font-medium">
                      {e.fullName} {e.id === me.id && <span className="text-xs text-slate-500">(you)</span>}
                    </div>
                    <div className="text-xs text-slate-500 md:hidden">{e.email}</div>
                  </td>
                  <td className="hidden px-4 py-2 text-slate-600 md:table-cell">{e.email}</td>
                  <td className="px-4 py-2">{roleLabel[e.role]}</td>
                  <td className="px-4 py-2">
                    <StatusBadge status={e.status} />
                  </td>
                  <td className="hidden px-4 py-2 text-slate-600 lg:table-cell">
                    {e.lastLoginAt ? dateFmt.format(new Date(e.lastLoginAt)) : 'Never'}
                  </td>
                  {isAdmin && (
                    <td className="px-4 py-2 text-right">
                      <Button variant="ghost" onClick={() => setEditing(e)}>
                        Manage
                      </Button>
                    </td>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {data && <Pager page={filter.page} totalPages={data.page.totalPages} onChange={(page) => setFilter({ ...filter, page })} />}

      <InviteEmployeeDialog open={inviting} onClose={() => setInviting(false)} />
      {editing && <ManageEmployeeDialog employee={editing} isSelf={editing.id === me.id} onClose={() => setEditing(null)} />}
    </div>
  )
}

const inviteSchema = z.object({
  fullName: z.string().trim().min(1, 'Enter a name').max(120),
  email: z.string().trim().email('Enter a valid email address'),
  phone: z.string().trim().max(30),
  role: z.enum(employeeRoles),
})
type InviteValues = z.infer<typeof inviteSchema>

function InviteEmployeeDialog({ open, onClose }: { open: boolean; onClose: () => void }) {
  const invite = useInviteEmployee()
  const [invitation, setInvitation] = useState<Invitation | null>(null)
  const { register, handleSubmit, reset, formState: { errors } } = useForm<InviteValues>({
    resolver: zodResolver(inviteSchema),
    defaultValues: { fullName: '', email: '', phone: '', role: 'TECHNICIAN' },
  })
  const close = () => {
    reset()
    invite.reset()
    setInvitation(null)
    onClose()
  }
  const onSubmit = handleSubmit(async (v) => {
    const result = await invite.mutateAsync({ ...v, phone: v.phone || null }).catch(() => null)
    if (result) setInvitation(result.invitation)
  })

  return (
    <Dialog open={open} onClose={close} title="Invite employee">
      {invitation ? (
        <div className="space-y-4">
          <InvitationLinkBox {...invitation} />
          <Button onClick={close} className="w-full">
            Done
          </Button>
        </div>
      ) : (
        <form onSubmit={onSubmit} noValidate className="space-y-3">
          {invite.isError && <Alert tone="error">{actionErrorMessage(invite.error)}</Alert>}
          <TextField label="Full name" error={errors.fullName?.message} {...register('fullName')} />
          <TextField label="Email" type="email" error={errors.email?.message} {...register('email')} />
          <TextField label="Phone (optional)" type="tel" error={errors.phone?.message} {...register('phone')} />
          <label className="flex flex-col gap-1 text-sm font-medium text-slate-700">
            Role
            <select {...register('role')} className="rounded-md border border-slate-300 bg-white px-2 py-2 font-normal">
              {roleOptions.map((o) => (
                <option key={o.value} value={o.value}>
                  {o.label}
                </option>
              ))}
            </select>
          </label>
          <Button type="submit" loading={invite.isPending} className="w-full">
            Send invitation
          </Button>
        </form>
      )}
    </Dialog>
  )
}

const editSchema = z.object({
  fullName: z.string().trim().min(1, 'Enter a name').max(120),
  phone: z.string().trim().max(30),
  role: z.enum(employeeRoles),
})
type EditValues = z.infer<typeof editSchema>

function ManageEmployeeDialog({ employee, isSelf, onClose }: { employee: Employee; isSelf: boolean; onClose: () => void }) {
  const update = useUpdateEmployee()
  const setEnabled = useSetEmployeeEnabled()
  const resend = useResendInvitation()
  const [invitation, setInvitation] = useState<Invitation | null>(null)
  const { register, handleSubmit, formState: { errors } } = useForm<EditValues>({
    resolver: zodResolver(editSchema),
    defaultValues: { fullName: employee.fullName, phone: employee.phone ?? '', role: employee.role },
  })
  const failure = update.error ?? setEnabled.error ?? resend.error

  const onSubmit = handleSubmit(async (v) => {
    const ok = await update
      .mutateAsync({ id: employee.id, fullName: v.fullName, phone: v.phone || null, role: v.role, version: employee.version })
      .catch(() => null)
    if (ok) onClose()
  })

  return (
    <Dialog open onClose={onClose} title={employee.fullName}>
      <p className="-mt-2 text-sm text-slate-600">
        {employee.email} · <StatusBadge status={employee.status} />
      </p>
      {failure && <Alert tone="error">{actionErrorMessage(failure)}</Alert>}
      {invitation && <InvitationLinkBox {...invitation} />}

      <form onSubmit={onSubmit} noValidate className="space-y-3">
        <TextField label="Full name" error={errors.fullName?.message} {...register('fullName')} />
        <TextField label="Phone" type="tel" error={errors.phone?.message} {...register('phone')} />
        <label className="flex flex-col gap-1 text-sm font-medium text-slate-700">
          Role
          <select
            {...register('role')}
            disabled={isSelf}
            title={isSelf ? 'You cannot change your own role' : undefined}
            className="rounded-md border border-slate-300 bg-white px-2 py-2 font-normal disabled:bg-slate-100"
          >
            {roleOptions.map((o) => (
              <option key={o.value} value={o.value}>
                {o.label}
              </option>
            ))}
          </select>
        </label>
        <Button type="submit" loading={update.isPending} className="w-full">
          Save changes
        </Button>
      </form>

      <div className="flex flex-wrap gap-2 border-t border-slate-200 pt-3">
        {employee.status === 'INVITED' && (
          <Button
            variant="ghost"
            loading={resend.isPending}
            onClick={() => resend.mutate(employee, { onSuccess: (r) => setInvitation(r.invitation) })}
          >
            Send new invitation
          </Button>
        )}
        {employee.status === 'ACTIVE' && !isSelf && (
          <Button variant="ghost" className="text-red-700" loading={setEnabled.isPending} onClick={() => setEnabled.mutate({ e: employee, enabled: false }, { onSuccess: onClose })}>
            Disable account
          </Button>
        )}
        {employee.status === 'DISABLED' && (
          <Button variant="ghost" loading={setEnabled.isPending} onClick={() => setEnabled.mutate({ e: employee, enabled: true }, { onSuccess: onClose })}>
            Enable account
          </Button>
        )}
      </div>
    </Dialog>
  )
}
