import { useAuth } from '@/shared/auth/AuthProvider'

/** The organization's time zone; the browser's for the platform admin (who has no organization). */
export function useTimeZone(): string {
  const { state } = useAuth()
  return (state.status === 'authenticated' && state.user.tenant?.timeZone) || Intl.DateTimeFormat().resolvedOptions().timeZone
}
