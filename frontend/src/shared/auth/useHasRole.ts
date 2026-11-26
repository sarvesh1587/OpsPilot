import { useAuth } from '@/shared/auth/AuthProvider'
import type { Role } from '@/shared/auth/types'

/** Show or hide buttons by role. Only UX: the backend decides what is really allowed. */
export function useHasRole(...roles: Role[]): boolean {
  const { state } = useAuth()
  return state.status === 'authenticated' && roles.includes(state.user.role)
}
