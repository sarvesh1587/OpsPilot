import { LoaderCircle } from 'lucide-react'
import type { ReactNode } from 'react'
import { Navigate, useLocation } from 'react-router'
import { useAuth } from '@/shared/auth/AuthProvider'
import type { Role } from '@/shared/auth/types'

/** Where each role lands after login. */
// eslint-disable-next-line react-refresh/only-export-components
export function homePathFor(role: Role): string {
  return role === 'SUPER_ADMIN' ? '/platform' : '/app'
}

function FullPageSpinner() {
  return (
    <div className="flex min-h-screen items-center justify-center text-slate-500" role="status">
      <LoaderCircle className="h-6 w-6 animate-spin" aria-hidden />
      <span className="sr-only">Loading</span>
    </div>
  )
}

/**
 * Hides a route from users without the right role.
 * This is only for a good experience: the real protection is the backend, which checks the role on every request.
 */
export function RequireRole({ roles, children }: { roles: readonly Role[]; children: ReactNode }) {
  const { state } = useAuth()
  const location = useLocation()

  if (state.status === 'loading') return <FullPageSpinner />
  if (state.status === 'anonymous') {
    return <Navigate to="/login" replace state={{ from: location.pathname + location.search }} />
  }
  if (!roles.includes(state.user.role)) return <Navigate to={homePathFor(state.user.role)} replace />
  return children
}

/** Login page etc.: an already logged-in user goes straight to their home. */
export function AnonymousOnly({ children }: { children: ReactNode }) {
  const { state } = useAuth()
  if (state.status === 'loading') return <FullPageSpinner />
  if (state.status === 'authenticated') return <Navigate to={homePathFor(state.user.role)} replace />
  return children
}
