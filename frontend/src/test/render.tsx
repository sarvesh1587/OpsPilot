import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render } from '@testing-library/react'
import type { ReactNode } from 'react'
import { MemoryRouter } from 'react-router'
import { vi } from 'vitest'
import { AuthContext, type AuthContextValue } from '@/shared/auth/AuthProvider'
import type { Role } from '@/shared/auth/types'

/** Renders a screen as a signed-in user of the given role (organization in `timeZone`), with a fresh data cache. */
export function renderAs(role: Role, ui: ReactNode, path = '/', timeZone = 'Asia/Kolkata') {
  const session: AuthContextValue = {
    state: { status: 'authenticated', user: { id: 'me', fullName: 'Asha Admin', email: 'asha@x.in', role, tenant: role === 'SUPER_ADMIN' ? null : { id: 't1', code: 'demo', name: 'Demo Services', timeZone } } },
    startSession: vi.fn(),
    logout: vi.fn(),
  }
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <AuthContext.Provider value={session}>
      <QueryClientProvider client={qc}>
        <MemoryRouter initialEntries={[path]}>{ui}</MemoryRouter>
      </QueryClientProvider>
    </AuthContext.Provider>,
  )
}

export const page = <T,>(content: T[]) => ({ content, page: { number: 0, size: 20, totalElements: content.length, totalPages: 1 } })
