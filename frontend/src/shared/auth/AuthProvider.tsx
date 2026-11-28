import { useQueryClient } from '@tanstack/react-query'
import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { refreshSession } from '@/shared/api/httpClient'
import * as authApi from '@/shared/auth/authApi'
import { tokenStore } from '@/shared/auth/tokenStore'
import type { AuthResponse, SessionUser } from '@/shared/auth/types'
import { setLang } from '@/shared/i18n/i18n'

type AuthState =
  | { status: 'loading'; user: null }
  | { status: 'anonymous'; user: null }
  | { status: 'authenticated'; user: SessionUser }

export interface AuthContextValue {
  state: AuthState
  /** after a successful login call */
  startSession: (response: AuthResponse) => void
  /** the server returned a changed copy of the signed-in user (e.g. a new language) */
  updateUser?: (user: SessionUser) => void
  logout: () => Promise<void>
}

/** Exported for tests, which provide a fixed session instead of the real AuthProvider. */
// eslint-disable-next-line react-refresh/only-export-components
export const AuthContext = createContext<AuthContextValue | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<AuthState>({ status: 'loading', user: null })
  const queryClient = useQueryClient()

  // On page load the in-memory token is gone. Ask for a new one with the refresh cookie; no cookie = not logged in.
  useEffect(() => {
    let cancelled = false
    refreshSession()
      .then(({ user }) => {
        if (cancelled) return
        if (user.language) setLang(user.language)
        setState({ status: 'authenticated', user })
      })
      .catch(() => !cancelled && setState({ status: 'anonymous', user: null }))
    return () => {
      cancelled = true
    }
  }, [])

  useEffect(
    () =>
      tokenStore.onSessionExpired(() => {
        queryClient.clear() // never show the previous user's cached data to the next one
        setState({ status: 'anonymous', user: null })
      }),
    [queryClient],
  )

  const startSession = useCallback(
    (response: AuthResponse) => {
      queryClient.clear()
      tokenStore.set(response.accessToken)
      if (response.user.language) setLang(response.user.language)
      setState({ status: 'authenticated', user: response.user })
    },
    [queryClient],
  )

  const logout = useCallback(async () => {
    try {
      await authApi.logout()
    } finally {
      tokenStore.expire()
    }
  }, [])

  const updateUser = useCallback((user: SessionUser) => {
    if (user.language) setLang(user.language)
    setState({ status: 'authenticated', user })
  }, [])

  const value = useMemo(() => ({ state, startSession, updateUser, logout }), [state, startSession, updateUser, logout])
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

// eslint-disable-next-line react-refresh/only-export-components
export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside <AuthProvider>')
  return ctx
}

/** For components that only render behind <RequireAuth>. */
// eslint-disable-next-line react-refresh/only-export-components
export function useSessionUser(): SessionUser {
  const { state } = useAuth()
  if (state.status !== 'authenticated') throw new Error('useSessionUser outside an authenticated route')
  return state.user
}
