import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { AxiosError, AxiosHeaders, type InternalAxiosRequestConfig } from 'axios'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as authApi from '@/shared/auth/authApi'
import * as auth from '@/shared/auth/AuthProvider'
import { ChangePasswordDialog } from '@/shared/auth/ChangePasswordDialog'

const config = { headers: new AxiosHeaders() } as InternalAxiosRequestConfig
const wrong = new AxiosError('x', '400', config, null, {
  config, status: 400, statusText: '', headers: {}, data: { status: 400, code: 'WRONG_PASSWORD', detail: 'no', title: 'x' },
})

async function fill(current: string, next: string) {
  const user = userEvent.setup()
  await user.type(screen.getByLabelText('Current password'), current)
  await user.type(screen.getByLabelText('New password'), next)
  await user.type(screen.getByLabelText('Repeat new password'), next)
  await user.click(screen.getByRole('button', { name: 'Change password' }))
}

describe('ChangePasswordDialog', () => {
  afterEach(() => vi.restoreAllMocks())

  it('marks a wrong current password on its field', async () => {
    vi.spyOn(auth, 'useAuth').mockReturnValue({ state: { status: 'anonymous', user: null }, startSession: vi.fn(), logout: vi.fn() })
    vi.spyOn(authApi, 'changePassword').mockRejectedValue(wrong)
    render(<ChangePasswordDialog open onClose={() => {}} />)
    await fill('not-my-password', 'a-long-new-passphrase')
    expect(await screen.findByText('This is not your current password')).toBeInTheDocument()
  })

  it('keeps this device signed in with the new session and closes', async () => {
    const startSession = vi.fn()
    const onClose = vi.fn()
    vi.spyOn(auth, 'useAuth').mockReturnValue({ state: { status: 'anonymous', user: null }, startSession, logout: vi.fn() })
    const session = { accessToken: 't', tokenType: 'Bearer' as const, expiresIn: 900, user: { id: 'u', fullName: 'A', email: 'a@b.in', role: 'ADMIN' as const, tenant: null } }
    vi.spyOn(authApi, 'changePassword').mockResolvedValue(session)
    render(<ChangePasswordDialog open onClose={onClose} />)
    await fill('my-old-password!', 'a-long-new-passphrase')
    await vi.waitFor(() => expect(onClose).toHaveBeenCalled())
    expect(startSession).toHaveBeenCalledWith(session)
  })
})
