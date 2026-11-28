import { useState, type FormEvent } from 'react'
import { toProblem } from '@/shared/api/problem'
import { Alert, Button, TextField } from '@/shared/ui/forms'
import { useMailSettings, useSendTestEmail } from './api'

/** ADMIN only: shows whether invitations / password resets really reach inboxes, and sends a test email. */
export function EmailSettingsCard() {
  const settings = useMailSettings(true)
  const test = useSendTestEmail()
  const [to, setTo] = useState('')
  if (!settings.data) return null
  const submit = (e: FormEvent) => {
    e.preventDefault()
    test.mutate(to)
  }
  const real = settings.data.mode === 'SMTP'
  return (
    <section aria-labelledby="email-heading" className="space-y-3 rounded-lg border border-line bg-surface p-5">
      <h2 id="email-heading" className="text-lg font-semibold">Email sending</h2>
      {real ? (
        <p className="text-sm text-fg-2">On: invitations, password resets and notifications are sent to people's inboxes.</p>
      ) : (
        <p className="text-sm text-fg-2">
          Off: emails are only written to the server log, nobody receives them. To turn it on, set <span className="font-mono">OPSPILOT_MAIL_MODE=smtp</span> and the <span className="font-mono">OPSPILOT_SMTP_*</span> values in <span className="font-mono">.env</span>, then restart.
        </p>
      )}
      {test.isError && <Alert tone="error">{toProblem(test.error).detail}</Alert>}
      {test.isSuccess && (
        <Alert tone={test.data.mode === 'SMTP' ? 'success' : 'info'}>
          {test.data.mode === 'SMTP' ? `Test email sent to ${test.data.sentTo}. Check the inbox (and the spam folder).` : `Test email written to the server log only (email sending is off).`}
        </Alert>
      )}
      <form onSubmit={submit} className="flex flex-wrap items-end gap-3">
        <TextField label="Send the test to (empty = your own address)" name="testTo" type="email" className="min-w-64" value={to} onChange={(e) => setTo(e.target.value)} />
        <Button type="submit" variant="secondary" loading={test.isPending}>Send me a test email</Button>
      </form>
    </section>
  )
}
