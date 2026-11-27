import { CheckCircle2, LoaderCircle, XCircle } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router'
import { toProblem } from '@/shared/api/problem'
import { codeAvailable, signup } from '@/shared/auth/authApi'
import { Alert, Button, TextField } from '@/shared/ui/forms'
import { SelectField } from '@/shared/ui/overlay'
import { AuthCard } from './PasswordPages'

const CODE = /^[a-z0-9][a-z0-9-]{1,38}[a-z0-9]$/
const browserZone = Intl.DateTimeFormat().resolvedOptions().timeZone
const zones: string[] = (() => {
  try {
    return Intl.supportedValuesOf('timeZone')
  } catch {
    return [browserZone]
  }
})()

type Availability = 'idle' | 'checking' | 'free' | 'taken' | 'invalid'

/** /signup: a company creates its own organization (D-073). The first admin's setup link arrives by email only. */
export function SignupPage() {
  const [params] = useSearchParams()
  const [f, setF] = useState({
    organizationName: '',
    code: (params.get('code') ?? '').toLowerCase(),
    timeZone: zones.includes(browserZone) ? browserZone : 'Asia/Kolkata',
    fullName: '',
    email: '',
  })
  const [errors, setErrors] = useState<Partial<Record<keyof typeof f, string>>>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [done, setDone] = useState<{ code: string; email: string } | null>(null)
  const availability = useCodeAvailability(f.code)

  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value })

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    const code = f.code.trim().toLowerCase()
    const next: typeof errors = {}
    if (!f.organizationName.trim()) next.organizationName = 'Enter your company name'
    if (!CODE.test(code)) next.code = '3-40 letters, digits or hyphens, starting and ending with a letter or digit'
    else if (availability === 'taken') next.code = 'This code is taken. Try another one.'
    if (!f.fullName.trim()) next.fullName = 'Enter your name'
    if (!/^\S+@\S+\.\S+$/.test(f.email.trim())) next.email = 'Enter a valid email address'
    setErrors(next)
    if (Object.keys(next).length) return
    setBusy(true)
    setFormError(null)
    try {
      await signup({ ...f, code, organizationName: f.organizationName.trim(), fullName: f.fullName.trim(), email: f.email.trim() })
      setDone({ code, email: f.email.trim() })
    } catch (error) {
      const p = toProblem(error)
      if (p.status === 409) setErrors({ code: 'This code is taken. Try another one.' })
      else setFormError(p.detail)
    } finally {
      setBusy(false)
    }
  }

  if (done) {
    return (
      <AuthCard title="Check your email" footer={<Link to="/login" className="font-medium text-primary hover:underline">Go to sign in</Link>}>
        <Alert tone="success">
          Your organization <strong className="font-mono">{done.code}</strong> is created. We sent a link to <strong>{done.email}</strong> to set
          your password. It works once, for 3 days.
        </Alert>
        <p className="text-sm text-fg-2">After that, sign in with the organization code <span className="font-mono font-semibold text-fg">{done.code}</span>, your email and your password. Then add your team under Employees.</p>
      </AuthCard>
    )
  }

  return (
    <AuthCard wide title="Create your workspace" subtitle="Free during the pilot. No card needed."
      footer={<>Already have an organization? <Link to="/login" className="font-medium text-primary hover:underline">Sign in</Link></>}>
      <form onSubmit={submit} noValidate className="space-y-4">
        {formError && <Alert tone="error">{formError}</Alert>}
        <TextField label="Company name" name="organizationName" autoComplete="organization" value={f.organizationName} onChange={set('organizationName')} error={errors.organizationName} />
        <div className="space-y-1">
          <TextField label="Organization code" name="code" autoCapitalize="none" spellCheck={false} className="font-mono" value={f.code}
            onChange={(e) => setF({ ...f, code: e.target.value.toLowerCase() })} error={errors.code} aria-describedby={errors.code ? 'code-error' : 'code-status'} />
          {!errors.code && <CodeStatus id="code-status" state={availability} />}
        </div>
        <SelectField label="Time zone" value={f.timeZone} onChange={(timeZone) => setF({ ...f, timeZone })} options={zones.map((z) => ({ value: z, label: z }))} />
        <TextField label="Your name" name="fullName" autoComplete="name" value={f.fullName} onChange={set('fullName')} error={errors.fullName} />
        <TextField label="Your work email" name="email" type="email" autoComplete="email" value={f.email} onChange={set('email')} error={errors.email} />
        <Button type="submit" loading={busy} className="w-full">Create workspace</Button>
        <p className="text-xs text-fg-2">You'll be the administrator. We email you a link to set your password.</p>
      </form>
    </AuthCard>
  )
}

function CodeStatus({ id, state }: { id: string; state: Availability }) {
  const view = {
    idle: { icon: null, text: 'Your team types this to sign in.', cls: 'text-fg-2' },
    checking: { icon: <LoaderCircle className="h-3.5 w-3.5 animate-spin" aria-hidden />, text: 'Checking…', cls: 'text-fg-2' },
    free: { icon: <CheckCircle2 className="h-3.5 w-3.5" aria-hidden />, text: 'Available', cls: 'text-success-fg' },
    taken: { icon: <XCircle className="h-3.5 w-3.5" aria-hidden />, text: 'Taken. Try another one.', cls: 'text-danger-fg' },
    invalid: { icon: null, text: '3-40 letters, digits or hyphens.', cls: 'text-fg-2' },
  }[state]
  return (
    <p id={id} aria-live="polite" className={`flex items-center gap-1.5 text-xs ${view.cls}`}>
      {view.icon}
      {view.text}
    </p>
  )
}

/** Asks the server 400 ms after typing stops; a slow old answer never overwrites a newer one. */
function useCodeAvailability(raw: string): Availability {
  const code = raw.trim().toLowerCase()
  const [result, setResult] = useState<{ code: string; available: boolean } | null>(null)
  useEffect(() => {
    if (!CODE.test(code)) return
    let live = true
    const t = setTimeout(() => {
      codeAvailable(code).then((r) => live && setResult({ code, available: r.available })).catch(() => {})
    }, 400)
    return () => {
      live = false
      clearTimeout(t)
    }
  }, [code])
  if (code === '') return 'idle'
  if (!CODE.test(code)) return 'invalid'
  if (result?.code !== code) return 'checking'
  return result.available ? 'free' : 'taken'
}
