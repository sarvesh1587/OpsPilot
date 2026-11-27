import { CheckCircle2, X, XCircle } from 'lucide-react'
import { dismissToast, useToasts } from './toast'

/**
 * Confirmation after an action ("Payment recorded"). Bottom centre on phones (above the tab bar), bottom right on
 * desktop. role="status" + aria-live: screen readers announce it without moving focus.
 */
export function Toaster() {
  const toasts = useToasts()
  return (
    <div
      role="status"
      aria-live="polite"
      className="pointer-events-none fixed inset-x-0 bottom-20 z-50 flex flex-col items-center gap-2 px-4 md:inset-x-auto md:right-6 md:bottom-6 md:items-end"
    >
      {toasts.map((t) => (
        <div
          key={t.id}
          className="pointer-events-auto flex w-full max-w-sm items-center gap-3 rounded-[10px] border border-line bg-surface px-4 py-3 text-sm text-fg shadow-lg"
        >
          {t.tone === 'success' ? (
            <CheckCircle2 className="h-5 w-5 shrink-0 text-success" aria-hidden />
          ) : (
            <XCircle className="h-5 w-5 shrink-0 text-danger" aria-hidden />
          )}
          <span className="flex-1">{t.text}</span>
          <button onClick={() => dismissToast(t.id)} className="rounded p-1 text-fg-3 hover:text-fg" aria-label="Dismiss">
            <X className="h-4 w-4" aria-hidden />
          </button>
        </div>
      ))}
    </div>
  )
}
