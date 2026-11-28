import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { AxiosError, AxiosHeaders, type InternalAxiosRequestConfig } from 'axios'
import { MemoryRouter, Route, Routes } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import { LoginPage } from '@/pages/LoginPage'
import * as authApi from '@/shared/auth/authApi'
import * as auth from '@/shared/auth/AuthProvider'

function setup(path = '/login') {
  const startSession = vi.fn()
  vi.spyOn(auth, 'useAuth').mockReturnValue({ state: { status: 'anonymous', user: null }, startSession, logout: vi.fn() })
  render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/" element={<p>the homepage</p>} />
        <Route path="/login" element={<LoginPage />} />
        <Route path="/app" element={<p>app home</p>} />
        <Route path="/platform" element={<p>platform home</p>} />
      </Routes>
    </MemoryRouter>,
  )
  return { startSession, user: userEvent.setup() }
}

const response = (role: 'MANAGER' | 'SUPER_ADMIN') => ({
  accessToken: 't',
  tokenType: 'Bearer' as const,
  expiresIn: 900,
  user: { id: 'u', fullName: 'Ravi Kumar', email: 'ravi@coolair.in', role, tenant: null },
})

describe('LoginPage', () => {
  it('leads back to the homepage from the logo and from "Back to home"', async () => {
    const { user } = setup()
    expect(screen.getByRole('link', { name: 'OpsPilot' })).toHaveAttribute('href', '/')
    await user.click(screen.getByRole('link', { name: 'Back to home' }))
    expect(await screen.findByText('the homepage')).toBeInTheDocument()
  })

  it('validates before calling the server', async () => {
    const login = vi.spyOn(authApi, 'login')
    const { user } = setup()
    await user.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(await screen.findByText('Enter a valid email address')).toBeInTheDocument()
    expect(login).not.toHaveBeenCalled()
  })

  it('logs an organization user in and opens the app', async () => {
    const login = vi.spyOn(authApi, 'login').mockResolvedValue(response('MANAGER'))
    const { user, startSession } = setup()
    await user.type(screen.getByLabelText('Organization code'), 'coolair')
    await user.type(screen.getByLabelText('Email'), 'ravi@coolair.in')
    await user.type(screen.getByLabelText('Password'), 'correct-horse')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByText('app home')).toBeInTheDocument()
    expect(login).toHaveBeenCalledWith({ organizationCode: 'coolair', email: 'ravi@coolair.in', password: 'correct-horse' })
    expect(startSession).toHaveBeenCalledOnce()
  })

  it('shows the lockout time from a 429', async () => {
    const config = { headers: new AxiosHeaders() } as InternalAxiosRequestConfig
    vi.spyOn(authApi, 'login').mockRejectedValue(
      new AxiosError('x', '429', config, null, { config, status: 429, statusText: '', headers: { 'retry-after': '900' }, data: {} }),
    )
    const { user } = setup()
    await user.type(screen.getByLabelText('Organization code'), 'coolair')
    await user.type(screen.getByLabelText('Email'), 'ravi@coolair.in')
    await user.type(screen.getByLabelText('Password'), 'x')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Try again in 15 minutes')
  })

  it('platform login has no organization field and calls the platform endpoint', async () => {
    const platformLogin = vi.spyOn(authApi, 'platformLogin').mockResolvedValue(response('SUPER_ADMIN'))
    const { user } = setup('/login?platform')
    expect(screen.queryByLabelText('Organization code')).not.toBeInTheDocument()
    await user.type(screen.getByLabelText('Email'), 'root@opspilot.dev')
    await user.type(screen.getByLabelText('Password'), 'secret-secret')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByText('platform home')).toBeInTheDocument()
    expect(platformLogin).toHaveBeenCalledWith({ email: 'root@opspilot.dev', password: 'secret-secret' })
  })
})
