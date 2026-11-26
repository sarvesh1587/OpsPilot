import { X } from 'lucide-react'
import { useEffect, useRef, type ReactNode } from 'react'

/**
 * Modal built on the native <dialog>: focus trap, Esc to close and the backdrop come from the browser for free.
 */
export function Dialog({ open, onClose, title, children }: { open: boolean; onClose: () => void; title: string; children: ReactNode }) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const d = ref.current
    if (!d) return
    if (open && !d.open) d.showModal()
    if (!open && d.open) d.close()
  }, [open])
  return (
    <dialog
      ref={ref}
      onClose={onClose}
      aria-labelledby="dialog-title"
      className="m-auto w-[calc(100%-2rem)] max-w-lg rounded-lg p-0 shadow-xl backdrop:bg-slate-900/40"
    >
      {open && (
        <div className="space-y-4 p-5">
          <div className="flex items-start justify-between gap-4">
            <h2 id="dialog-title" className="text-lg font-semibold">
              {title}
            </h2>
            <button onClick={onClose} className="rounded p-1 text-slate-500 hover:bg-slate-100" aria-label="Close">
              <X className="h-5 w-5" aria-hidden />
            </button>
          </div>
          {children}
        </div>
      )}
    </dialog>
  )
}

const green = 'bg-green-100 text-green-800'
const amber = 'bg-amber-100 text-amber-800'
const grey = 'bg-slate-200 text-slate-700'
const blue = 'bg-blue-100 text-blue-800'
const red = 'bg-red-100 text-red-800'
const badgeTone: Record<string, string> = {
  ACTIVE: green, INVITED: amber, DISABLED: grey, INACTIVE: grey, RETIRED: grey,
  // service requests
  SUBMITTED: amber, APPROVED: green, REJECTED: red, CANCELLED: grey,
  // work orders and assignments
  OPEN: blue, IN_PROGRESS: amber, COMPLETED: green, PENDING: amber, ACCEPTED: green, DECLINED: red, REMOVED: grey,
  // priorities
  LOW: grey, MEDIUM: blue, HIGH: amber, URGENT: red,
  // invoices
  DRAFT: grey, ISSUED: blue, PARTIALLY_PAID: amber, PAID: green, VOID: grey, OVERDUE: red,
  // warehouses
  WAREHOUSE: grey, VAN: blue,
}

export function StatusBadge({ status }: { status: string }) {
  return (
    <span className={`inline-block rounded-full px-2 py-0.5 text-xs font-semibold ${badgeTone[status] ?? 'bg-slate-100 text-slate-700'}`}>
      {(status.charAt(0) + status.slice(1).toLowerCase()).replace('_', ' ')}
    </span>
  )
}

export function Pager({ page, totalPages, onChange }: { page: number; totalPages: number; onChange: (p: number) => void }) {
  if (totalPages <= 1) return null
  return (
    <div className="flex items-center justify-between text-sm">
      <button className="rounded px-3 py-1.5 hover:bg-slate-100 disabled:text-slate-400" disabled={page === 0} onClick={() => onChange(page - 1)}>
        Previous
      </button>
      <span className="text-slate-600">
        Page {page + 1} of {totalPages}
      </span>
      <button
        className="rounded px-3 py-1.5 hover:bg-slate-100 disabled:text-slate-400"
        disabled={page + 1 >= totalPages}
        onClick={() => onChange(page + 1)}
      >
        Next
      </button>
    </div>
  )
}

/** Shows a one-time setup link once, with a copy button. The email is also on its way (D-057). */
export function InvitationLinkBox({ setupUrl, expiresAt }: { setupUrl: string; expiresAt: string }) {
  return (
    <div className="space-y-2 rounded-md border border-green-200 bg-green-50 p-3 text-sm text-green-900">
      <p>An invitation email is on its way. You can also share this one-time link yourself:</p>
      <div className="flex gap-2">
        <input readOnly value={setupUrl} aria-label="Setup link" className="min-w-0 flex-1 rounded border border-green-300 bg-white px-2 py-1 font-mono text-xs" />
        <button
          type="button"
          className="rounded bg-green-700 px-3 py-1 text-xs font-semibold text-white hover:bg-green-800"
          onClick={() => void navigator.clipboard?.writeText(setupUrl)}
        >
          Copy
        </button>
      </div>
      <p className="text-xs">Valid until {new Date(expiresAt).toLocaleString()}. It is shown only now.</p>
    </div>
  )
}

export function SelectField({
  label,
  value,
  onChange,
  options,
}: {
  label: string
  value: string
  onChange: (v: string) => void
  options: { value: string; label: string }[]
}) {
  return (
    <label className="flex flex-col gap-1 text-sm font-medium text-slate-700">
      {label}
      <select
        value={value}
        onChange={(e) => onChange(e.target.value)}
        className="rounded-md border border-slate-300 bg-white px-2 py-2 font-normal text-slate-900"
      >
        {options.map((o) => (
          <option key={o.value} value={o.value}>
            {o.label}
          </option>
        ))}
      </select>
    </label>
  )
}
