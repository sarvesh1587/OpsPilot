import { buttonClass, inputClass, type ButtonVariant } from './styles'
import { t, tx, useLang } from '@/shared/i18n/i18n'
import { forwardRef, type ButtonHTMLAttributes, type InputHTMLAttributes, type ReactNode } from 'react'

type FieldProps = InputHTMLAttributes<HTMLInputElement> & { label: string; error?: string }

/** Label + input + error text, wired for screen readers (aria-invalid / aria-describedby). */
export const TextField = forwardRef<HTMLInputElement, FieldProps>(function TextField(
  { label, error, id, className, ...rest },
  ref,
) {
  useLang()
  const inputId = id ?? rest.name
  const errorId = `${inputId}-error`
  return (
    <div className="space-y-1">
      <label htmlFor={inputId} className="block text-[13px] font-medium text-fg-2">
        {t(label)}
      </label>
      <input
        ref={ref}
        id={inputId}
        aria-invalid={error ? true : undefined}
        aria-describedby={error ? errorId : undefined}
        className={`${inputClass} ${error ? 'border-danger' : ''} ${className ?? ''}`}
        {...rest}
      />
      {error && (
        <p id={errorId} className="text-sm text-danger-fg">
          {t(error)}
        </p>
      )}
    </div>
  )
})

export function Button({
  loading,
  children,
  className,
  variant = 'primary',
  ...rest
}: ButtonHTMLAttributes<HTMLButtonElement> & { loading?: boolean; variant?: ButtonVariant }) {
  useLang()
  return (
    <button disabled={loading || rest.disabled} aria-busy={loading || undefined} className={buttonClass(variant, className ?? '')} {...rest}>
      {loading ? t('Please wait…') : tx(children)}
    </button>
  )
}

export function Alert({ tone, children }: { tone: 'error' | 'success' | 'info'; children: ReactNode }) {
  useLang()
  const styles = {
    error: 'border-danger/40 bg-danger-soft text-danger-fg',
    success: 'border-success/40 bg-success-soft text-success-fg',
    info: 'border-info/40 bg-info-soft text-info-fg',
  }[tone]
  return (
    <div role={tone === 'error' ? 'alert' : 'status'} className={`rounded-md border px-3 py-2 text-sm ${styles}`}>
      {tx(children)}
    </div>
  )
}
