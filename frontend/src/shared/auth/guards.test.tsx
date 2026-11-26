import { render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import * as auth from '@/shared/auth/AuthProvider'
import { AnonymousOnly, RequireRole } from '@/shared/auth/guards'
import type { Role } from '@/shared/auth/types'

function signedInAs(role: Role | null) {
  vi.spyOn(auth, 'useAuth').mockReturnValue({
    state:
      role === null
        ? { status: 'anonymous', user: null }
        : { status: 'authenticated', user: { id: 'u', fullName: 'A B', email: 'a@b.in', role, tenant: null } },
    startSession: vi.fn(),
    logout: vi.fn(),
  })
}

function renderAt(path: string) {
  render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/login" element={<AnonymousOnly>login page</AnonymousOnly>} />
        <Route path="/platform" element={<RequireRole roles={['SUPER_ADMIN']}>platform area</RequireRole>} />
        <Route path="/app" element={<RequireRole roles={['ADMIN', 'MANAGER', 'TECHNICIAN', 'CUSTOMER']}>app area</RequireRole>} />
      </Routes>
    </MemoryRouter>,
  )
}

describe('route guards', () => {
  it('sends anonymous visitors to the login page', () => {
    signedInAs(null)
    renderAt('/app')
    expect(screen.getByText('login page')).toBeInTheDocument()
  })

  it('keeps an organization user out of the platform area', () => {
    signedInAs('ADMIN')
    renderAt('/platform')
    expect(screen.getByText('app area')).toBeInTheDocument()
  })

  it('keeps the platform admin out of the organization area', () => {
    signedInAs('SUPER_ADMIN')
    renderAt('/app')
    expect(screen.getByText('platform area')).toBeInTheDocument()
  })

  it('sends a logged-in user away from the login page to their home', () => {
    signedInAs('TECHNICIAN')
    renderAt('/login')
    expect(screen.getByText('app area')).toBeInTheDocument()
  })
})
