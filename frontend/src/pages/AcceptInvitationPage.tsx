import { zodResolver } from '@hookform/resolvers/zod'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { Link } from 'react-router'
import { z } from 'zod'
import { toProblem } from '@/shared/api/problem'
import { acceptInvitation } from '@/shared/auth/authApi'
import { Alert, Button, TextField } from '@/shared/ui/forms'
import { t } from '@/shared/i18n/i18n'

const schema = z
  .object({
    password: z.string().min(12, 'At least 12 characters').max(128, 'At most 128 characters'),
    confirm: z.string(),
  })
  .refine((v) => v.password === v.confirm, { path: ['confirm'], message: 'Passwords do not match' })
type FormValues = z.infer<typeof schema>

/**
 * The invitation email links to /accept-invitation#token=...
 * The token is in the #fragment on purpose: browsers never send the fragment to any server, so it doesn't end up in
 * access logs or in the Referer header of other sites.
 */
function tokenFromHash(hash: string): string | null {
  return new URLSearchParams(hash.replace(/^#/, '')).get('token')
}

export function AcceptInvitationPage() {
  const [token] = useState(() => tokenFromHash(window.location.hash))
  const [done, setDone] = useState(false)
  const [formError, setFormError] = useState<string | null>(null)
  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<FormValues>({ resolver: zodResolver(schema) })

  const onSubmit = handleSubmit(async ({ password }) => {
    setFormError(null)
    try {
      await acceptInvitation(token!, password)
      // remove the one-time token from the address bar and history
      window.history.replaceState(null, '', window.location.pathname)
      setDone(true)
    } catch (error) {
      const p = toProblem(error)
      setFormError(
        p.code === 'INVITATION_INVALID'
          ? t('This invitation link is invalid, already used or expired. Ask your administrator for a new one.')
          : p.detail,
      )
    }
  })

  return (
    <div className="flex min-h-screen items-center justify-center bg-bg px-4">
      <div className="w-full max-w-sm space-y-4 rounded-lg border border-line bg-surface p-6 shadow-sm">
        <h1 className="text-xl font-bold">{t('Set your password')}</h1>
        {!token && <Alert tone="error">{t('This link is incomplete. Open the link from your invitation email again.')}</Alert>}
        {done && (
          <Alert tone="success">
            Your account is ready.{' '}
            <Link to="/login" className="font-semibold underline">
              {t('Sign in')}
            </Link>
          </Alert>
        )}
        {token && !done && (
          <form onSubmit={onSubmit} noValidate className="space-y-4">
            {formError && <Alert tone="error">{formError}</Alert>}
            <TextField label="New password" type="password" autoComplete="new-password" error={errors.password?.message} {...register('password')} />
            <TextField label="Repeat password" type="password" autoComplete="new-password" error={errors.confirm?.message} {...register('confirm')} />
            <Button type="submit" loading={isSubmitting} className="w-full">
              {t('Activate account')}
            </Button>
          </form>
        )}
      </div>
    </div>
  )
}
