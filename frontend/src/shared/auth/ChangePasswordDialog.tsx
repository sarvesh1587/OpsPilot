import { zodResolver } from '@hookform/resolvers/zod'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import { toProblem } from '@/shared/api/problem'
import { changePassword } from '@/shared/auth/authApi'
import { useAuth } from '@/shared/auth/AuthProvider'
import { Alert, Button, TextField } from '@/shared/ui/forms'
import { Dialog } from '@/shared/ui/overlay'
import { showToast } from '@/shared/ui/toast'
import { t } from '@/shared/i18n/i18n'

const schema = z
  .object({
    currentPassword: z.string().min(1, 'Enter your current password'),
    newPassword: z.string().min(12, 'At least 12 characters').max(128, 'At most 128 characters'),
    confirm: z.string(),
  })
  .refine((v) => v.newPassword === v.confirm, { path: ['confirm'], message: 'Passwords do not match' })
  .refine((v) => v.newPassword !== v.currentPassword, { path: ['newPassword'], message: 'Choose a password you are not using now' })

/** Signed in: change your own password. This device gets a new session, every other device is signed out. */
export function ChangePasswordDialog({ open, onClose }: { open: boolean; onClose: () => void }) {
  const { startSession } = useAuth()
  const [formError, setFormError] = useState<string | null>(null)
  const { register, handleSubmit, reset, setError, formState: { errors, isSubmitting } } = useForm<z.infer<typeof schema>>({
    resolver: zodResolver(schema),
  })
  const close = () => {
    reset()
    setFormError(null)
    onClose()
  }
  const onSubmit = handleSubmit(async (v) => {
    setFormError(null)
    try {
      startSession(await changePassword(v.currentPassword, v.newPassword))
      showToast('Password changed. Other devices are signed out.')
      close()
    } catch (error) {
      const p = toProblem(error)
      if (p.code === 'WRONG_PASSWORD') setError('currentPassword', { message: 'This is not your current password' })
      else setFormError(p.detail)
    }
  })
  return (
    <Dialog open={open} onClose={close} title={t('Change password')}>
      <form onSubmit={onSubmit} noValidate className="space-y-4">
        {formError && <Alert tone="error">{formError}</Alert>}
        <TextField id="cp-current" label="Current password" type="password" autoComplete="current-password" error={errors.currentPassword?.message} {...register('currentPassword')} />
        <TextField id="cp-new" label="New password" type="password" autoComplete="new-password" error={errors.newPassword?.message} {...register('newPassword')} />
        <TextField id="cp-confirm" label="Repeat new password" type="password" autoComplete="new-password" error={errors.confirm?.message} {...register('confirm')} />
        <p className="text-xs text-fg-2">{t('You stay signed in here. Every other device is signed out.')}</p>
        <div className="flex justify-end gap-2">
          <Button type="button" variant="secondary" onClick={close}>{t('Cancel')}</Button>
          <Button type="submit" loading={isSubmitting}>{t('Change password')}</Button>
        </div>
      </form>
    </Dialog>
  )
}
