import { X } from 'lucide-react'
import { useEffect, useRef, type ReactNode } from 'react'
import { inputClass } from './styles'
import { t, useLang } from '@/shared/i18n/i18n'

/**
 * Modal built on the native <dialog>: focus trap, Esc to close and the backdrop come from the browser for free.
 */
export function Dialog({ open, onClose, title, children }: { open: boolean; onClose: () => void; title: string; children: ReactNode }) {
  useLang()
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
      className="m-auto w-[calc(100%-2rem)] max-w-lg rounded-[10px] border border-line bg-surface p-0 text-fg shadow-xl backdrop:bg-backdrop"
    >
      {open && (
        <div className="space-y-4 p-5">
          <div className="flex items-start justify-between gap-4">
            <h2 id="dialog-title" className="text-lg font-semibold">
              {t(title)}
            </h2>
            <button onClick={onClose} className="rounded p-1 text-fg-2 hover:bg-surface-2" aria-label={t('Close')}>
              <X className="h-5 w-5" aria-hidden />
            </button>
          </div>
          {children}
        </div>
      )}
    </dialog>
  )
}

type Tone = 'success' | 'warning' | 'muted' | 'info' | 'danger' | 'violet'
const toneClass: Record<Tone, { pill: string; dot: string }> = {
  success: { pill: 'bg-success-soft text-success-fg', dot: 'bg-success' },
  warning: { pill: 'bg-warning-soft text-warning-fg', dot: 'bg-warning' },
  muted: { pill: 'bg-muted-soft text-muted-fg', dot: 'bg-muted' },
  info: { pill: 'bg-info-soft text-info-fg', dot: 'bg-info' },
  danger: { pill: 'bg-danger-soft text-danger-fg', dot: 'bg-danger' },
  violet: { pill: 'bg-violet-soft text-violet-fg', dot: 'bg-violet' },
}
/** Colour means status (UI_DESIGN.md): every state maps to one tone and is always shown with its text label too. */
const badgeTone: Record<string, Tone> = {
  ACTIVE: 'success', INVITED: 'warning', DISABLED: 'muted', INACTIVE: 'muted', RETIRED: 'muted', SUSPENDED: 'danger',
  // service requests
  SUBMITTED: 'warning', APPROVED: 'success', REJECTED: 'danger', CANCELLED: 'muted',
  // work orders and assignments
  OPEN: 'info', IN_PROGRESS: 'warning', COMPLETED: 'success', PENDING: 'warning', ACCEPTED: 'success', DECLINED: 'danger', REMOVED: 'muted',
  // priorities
  LOW: 'muted', MEDIUM: 'info', HIGH: 'warning', URGENT: 'danger',
  // invoices
  DRAFT: 'muted', ISSUED: 'info', PARTIALLY_PAID: 'warning', PAID: 'success', VOID: 'muted', OVERDUE: 'danger',
  // warehouses
  WAREHOUSE: 'muted', VAN: 'violet',
  // purchase orders
  ORDERED: 'info', PARTIALLY_RECEIVED: 'warning', RECEIVED: 'success',
  // quotes and contracts
  SENT: 'info', EXPIRED: 'danger', ENDED: 'muted',
}

export function StatusBadge({ status }: { status: string }) {
  useLang()
  const tone = toneClass[badgeTone[status] ?? 'muted']
  return (
    <span className={`inline-flex items-center gap-1.5 rounded-full px-2 py-0.5 text-xs font-semibold whitespace-nowrap ${tone.pill}`}>
      <span className={`h-1.5 w-1.5 rounded-full ${tone.dot}`} aria-hidden />
      {t((status.charAt(0) + status.slice(1).toLowerCase()).replaceAll('_', ' '))}
    </span>
  )
}

export function Pager({ page, totalPages, onChange }: { page: number; totalPages: number; onChange: (p: number) => void }) {
  useLang()
  if (totalPages <= 1) return null
  return (
    <div className="flex items-center justify-between text-sm">
      <button className="rounded px-3 py-1.5 hover:bg-surface-2 disabled:text-fg-3" disabled={page === 0} onClick={() => onChange(page - 1)}>
        {t('Previous')}
      </button>
      <span className="text-fg-2">
        {t('Page {page} of {total}', { page: page + 1, total: totalPages })}
      </span>
      <button
        className="rounded px-3 py-1.5 hover:bg-surface-2 disabled:text-fg-3"
        disabled={page + 1 >= totalPages}
        onClick={() => onChange(page + 1)}
      >
        {t('Next')}
      </button>
    </div>
  )
}

/** Shows a one-time setup link once, with a copy button. The email is also on its way (D-057). */
export function InvitationLinkBox({ setupUrl, expiresAt }: { setupUrl: string; expiresAt: string }) {
  return (
    <div className="space-y-2 rounded-md border border-success/40 bg-success-soft p-3 text-sm text-success-fg">
      <p>An invitation email is on its way. You can also share this one-time link yourself:</p>
      <div className="flex gap-2">
        <input readOnly value={setupUrl} aria-label="Setup link" className="min-w-0 flex-1 rounded border border-success/60 bg-surface px-2 py-1 font-mono text-xs" />
        <button
          type="button"
          className="rounded bg-success-fg px-3 py-1 text-xs font-semibold text-on-primary hover:opacity-90"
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
  useLang()
  return (
    <label className="flex flex-col gap-1 text-sm font-medium text-fg">
      {t(label)}
      <select
        value={value}
        onChange={(e) => onChange(e.target.value)}
        className={`${inputClass} font-normal`}
      >
        {options.map((o) => (
          <option key={o.value} value={o.value}>
            {t(o.label)}
          </option>
        ))}
      </select>
    </label>
  )
}
