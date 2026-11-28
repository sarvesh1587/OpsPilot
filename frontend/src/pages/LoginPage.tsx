import { zodResolver } from '@hookform/resolvers/zod'
import { Wrench } from 'lucide-react'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { Link, useLocation, useNavigate, useSearchParams } from 'react-router'
import { z } from 'zod'
import * as authApi from '@/shared/auth/authApi'
import { useAuth } from '@/shared/auth/AuthProvider'
import { homePathFor } from '@/shared/auth/guards'
import { loginErrorMessage } from '@/shared/auth/loginErrors'
import { Alert, Button, TextField } from '@/shared/ui/forms'
import { useT } from '@/shared/i18n/i18n'
import { LanguageSwitch } from '@/shared/i18n/LanguageSwitch'

const schema = z.object({
  organizationCode: z.string().trim(),
  email: z.string().trim().email('Enter a valid email address'),
  password: z.string().min(1, 'Enter your password'),
})
type FormValues = z.infer<typeof schema>

export function LoginPage() {
  const [params] = useSearchParams()
  const t = useT()
  const platform = params.has('platform')
  const { startSession } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const [formError, setFormError] = useState<string | null>(null)

  const {
    register,
    handleSubmit,
    setError,
    formState: { errors, isSubmitting },
  } = useForm<FormValues>({ resolver: zodResolver(schema), defaultValues: { organizationCode: '', email: '', password: '' } })

  const onSubmit = handleSubmit(async (values) => {
    setFormError(null)
    if (!platform && values.organizationCode === '') {
      setError('organizationCode', { message: 'Enter your organization code' })
      return
    }
    try {
      const response = platform
        ? await authApi.platformLogin({ email: values.email, password: values.password })
        : await authApi.login(values)
      startSession(response)
      // go back to the page that sent us here, but only if it belongs to this role's area
      const from = (location.state as { from?: string } | null)?.from
      const home = homePathFor(response.user.role)
      navigate(from?.startsWith(home) ? from : home, { replace: true })
    } catch (error) {
      setFormError(loginErrorMessage(error))
    }
  })

  return (
    <div className="relative flex min-h-screen items-center justify-center bg-bg px-4">
      <LanguageSwitch className="absolute top-3 right-3" />
      <div className="w-full max-w-sm space-y-6">
        <div className="text-center">
          <span className="inline-flex items-center gap-2 text-2xl font-bold">
            <Wrench className="h-6 w-6 text-primary" aria-hidden /> OpsPilot
          </span>
          <p className="mt-1 text-sm text-fg-2">{platform ? t('Platform administrator sign in') : t('Sign in to your organization')}</p>
        </div>

        <form onSubmit={onSubmit} noValidate className="space-y-4 rounded-lg border border-line bg-surface p-6 shadow-sm">
          {formError && <Alert tone="error">{formError}</Alert>}
          {!platform && (
            <TextField
              label="Organization code"
              autoComplete="organization"
              autoCapitalize="none"
              error={errors.organizationCode?.message}
              {...register('organizationCode')}
            />
          )}
          <TextField label="Email" type="email" autoComplete="username" error={errors.email?.message} {...register('email')} />
          <TextField
            label="Password"
            type="password"
            autoComplete="current-password"
            error={errors.password?.message}
            {...register('password')}
          />
          <Button type="submit" loading={isSubmitting} className="w-full">
            Sign in
          </Button>
          {!platform && (
            <p className="text-center text-sm">
              <Link to="/forgot-password" className="text-primary hover:underline">{t('Forgot password?')}</Link>
            </p>
          )}
        </form>

        <p className="text-center text-sm text-fg-2">
          {platform ? (
            <Link to="/login" className="text-primary hover:underline">
              {t('Organization sign in')}
            </Link>
          ) : (
            <>
              {t('New here?')} <Link to="/signup" className="text-primary hover:underline">{t('Create a workspace')}</Link>
              <span aria-hidden> · </span>
              <Link to="/login?platform" className="text-primary hover:underline">
                {t('Platform administrator?')}
              </Link>
            </>
          )}
        </p>
      </div>
    </div>
  )
}
