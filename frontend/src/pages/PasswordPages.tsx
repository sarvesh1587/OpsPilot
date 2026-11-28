import { zodResolver } from '@hookform/resolvers/zod'
import { useState, type ReactNode } from 'react'
import { useForm } from 'react-hook-form'
import { Link, useSearchParams } from 'react-router'
import { z } from 'zod'
import { toProblem } from '@/shared/api/problem'
import { confirmPasswordReset, requestPasswordReset } from '@/shared/auth/authApi'
import { Alert, Button, TextField } from '@/shared/ui/forms'
import { t } from '@/shared/i18n/i18n'

/** The centred card used by login, forgot, reset and sign-up, with the wordmark linking back to the homepage. */
export function AuthCard({ title, subtitle, children, footer, wide }: { title: string; subtitle?: string; children: ReactNode; footer?: ReactNode; wide?: boolean }) {
  return (
    <div className="flex min-h-dvh items-center justify-center bg-bg px-4 py-10">
      <div className={`w-full space-y-6 ${wide ? 'max-w-md' : 'max-w-sm'}`}>
        <div className="text-center">
          <Link to="/" className="inline-flex items-center gap-2 font-display text-2xl font-extrabold tracking-tight">
            <svg viewBox="0 0 24 24" className="h-6 w-6" aria-hidden>
              <rect x="1.5" y="1.5" width="21" height="21" rx="6" fill="var(--primary)" />
              <path d="M7 12.5 10.4 16 17 8.5" fill="none" stroke="var(--amber)" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round" />
            </svg>
            OpsPilot
          </Link>
        </div>
        <div className="space-y-4 rounded-lg border border-line bg-surface p-6 shadow-sm">
          <div className="space-y-1">
            <h1 className="text-xl font-bold">{title}</h1>
            {subtitle && <p className="text-sm text-fg-2">{t(subtitle)}</p>}
          </div>
          {children}
        </div>
        {footer && <p className="text-center text-sm text-fg-2">{footer}</p>}
      </div>
    </div>
  )
}

const linkClass = 'font-medium text-primary hover:underline'

const forgotSchema = z.object({
  organizationCode: z.string().trim().min(1, 'Enter your organization code'),
  email: z.string().trim().email('Enter a valid email address'),
})

/** /forgot-password: always the same answer, so nobody can use it to find out who has an account (D-072). */
export function ForgotPasswordPage() {
  const [params] = useSearchParams()
  const [sentTo, setSentTo] = useState<string | null>(null)
  const [formError, setFormError] = useState<string | null>(null)
  const { register, handleSubmit, formState: { errors, isSubmitting } } = useForm<z.infer<typeof forgotSchema>>({
    resolver: zodResolver(forgotSchema),
    defaultValues: { organizationCode: params.get('org') ?? '', email: '' },
  })
  const onSubmit = handleSubmit(async (v) => {
    setFormError(null)
    try {
      await requestPasswordReset(v.organizationCode.toLowerCase(), v.email)
      setSentTo(v.email)
    } catch (error) {
      setFormError(toProblem(error).detail)
    }
  })
  return (
    <AuthCard title={t('Reset your password')} subtitle="We'll email you a link to choose a new one." footer={<Link to="/login" className={linkClass}>{t('Back to sign in')}</Link>}>
      {sentTo ? (
        <Alert tone="success">
          If <strong>{sentTo}</strong> has an account in that organization, a reset link is on its way. It works once, for one
          hour. Check your spam folder if it doesn't arrive in a few minutes.
        </Alert>
      ) : (
        <form onSubmit={onSubmit} noValidate className="space-y-4">
          {formError && <Alert tone="error">{formError}</Alert>}
          <TextField label="Organization code" autoComplete="organization" autoCapitalize="none" error={errors.organizationCode?.message} {...register('organizationCode')} />
          <TextField label="Email" type="email" autoComplete="username" error={errors.email?.message} {...register('email')} />
          <Button type="submit" loading={isSubmitting} className="w-full">{t('Send reset link')}</Button>
        </form>
      )}
    </AuthCard>
  )
}

const newPasswordSchema = z
  .object({
    password: z.string().min(12, 'At least 12 characters').max(128, 'At most 128 characters'),
    confirm: z.string(),
  })
  .refine((v) => v.password === v.confirm, { path: ['confirm'], message: 'Passwords do not match' })

/** /reset-password#token=... The token sits in the #fragment, which browsers never send to a server. */
export function ResetPasswordPage() {
  const [token] = useState(() => new URLSearchParams(window.location.hash.replace(/^#/, '')).get('token'))
  const [done, setDone] = useState(false)
  const [formError, setFormError] = useState<string | null>(null)
  const { register, handleSubmit, formState: { errors, isSubmitting } } = useForm<z.infer<typeof newPasswordSchema>>({
    resolver: zodResolver(newPasswordSchema),
  })
  const onSubmit = handleSubmit(async ({ password }) => {
    setFormError(null)
    try {
      await confirmPasswordReset(token!, password)
      window.history.replaceState(null, '', window.location.pathname) // the used token leaves the address bar
      setDone(true)
    } catch (error) {
      const p = toProblem(error)
      setFormError(p.code === 'PASSWORD_RESET_INVALID' ? t('This link is invalid, already used or expired. Ask for a new one.') : p.detail)
    }
  })
  return (
    <AuthCard title={t('Choose a new password')} subtitle="You'll be signed out on every other device.">
      {!token && (
        <Alert tone="error">
          {t('This link is incomplete. Open the link from the email again, or')} <Link to="/forgot-password" className="font-semibold underline">ask for a new one</Link>.
        </Alert>
      )}
      {done && (
        <Alert tone="success">
          {t('Your password is changed.')} <Link to="/login" className="font-semibold underline">{t('Sign in')}</Link>
        </Alert>
      )}
      {token && !done && (
        <form onSubmit={onSubmit} noValidate className="space-y-4">
          {formError && (
            <Alert tone="error">
              {formError} {formError === t('This link is invalid, already used or expired. Ask for a new one.') && <Link to="/forgot-password" className="font-semibold underline">{t('Send a new link')}</Link>}
            </Alert>
          )}
          <TextField label="New password" type="password" autoComplete="new-password" error={errors.password?.message} {...register('password')} />
          <TextField label="Repeat password" type="password" autoComplete="new-password" error={errors.confirm?.message} {...register('confirm')} />
          <Button type="submit" loading={isSubmitting} className="w-full">{t('Save new password')}</Button>
        </form>
      )}
    </AuthCard>
  )
}
