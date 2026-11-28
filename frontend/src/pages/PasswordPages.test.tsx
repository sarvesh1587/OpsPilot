import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { AxiosError, AxiosHeaders, type InternalAxiosRequestConfig } from 'axios'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ForgotPasswordPage, ResetPasswordPage } from '@/pages/PasswordPages'
import { SignupPage } from '@/pages/SignupPage'
import * as authApi from '@/shared/auth/authApi'

const problem = (status: number, code: string, detail = 'x') => {
  const config = { headers: new AxiosHeaders() } as InternalAxiosRequestConfig
  return new AxiosError('x', String(status), config, null, {
    config, status, statusText: '', headers: {}, data: { status, code, detail, title: code },
  })
}

const at = (ui: React.ReactNode, path = '/') => render(<MemoryRouter initialEntries={[path]}>{ui}</MemoryRouter>)

afterEach(() => {
  vi.restoreAllMocks()
  window.history.replaceState(null, '', '/')
})

describe('ForgotPasswordPage', () => {
  it('has a way back to the homepage', () => {
    at(<ForgotPasswordPage />, '/forgot-password')
    expect(screen.getByRole('link', { name: 'Back to home' })).toHaveAttribute('href', '/')
  })

  it('gives the same answer whatever the server knows, and lower-cases the code', async () => {
    const request = vi.spyOn(authApi, 'requestPasswordReset').mockResolvedValue()
    at(<ForgotPasswordPage />)
    const user = userEvent.setup()
    await user.type(screen.getByLabelText('Organization code'), 'CoolAir')
    await user.type(screen.getByLabelText('Email'), 'asha@coolair.in')
    await user.click(screen.getByRole('button', { name: 'Send reset link' }))
    expect(await screen.findByText(/a reset link is on its way/)).toBeInTheDocument()
    expect(request).toHaveBeenCalledWith('coolair', 'asha@coolair.in')
  })
})

describe('ResetPasswordPage', () => {
  it('says when the link is missing', () => {
    at(<ResetPasswordPage />)
    expect(screen.getByText(/This link is incomplete/)).toBeInTheDocument()
  })

  it('sends the token from the #fragment, then removes it from the address bar', async () => {
    window.history.replaceState(null, '', '/reset-password#token=abc123')
    const confirm = vi.spyOn(authApi, 'confirmPasswordReset').mockResolvedValue()
    at(<ResetPasswordPage />)
    const user = userEvent.setup()
    await user.type(screen.getByLabelText('New password'), 'a-long-new-passphrase')
    await user.type(screen.getByLabelText('Repeat password'), 'a-long-new-passphrase')
    await user.click(screen.getByRole('button', { name: 'Save new password' }))
    expect(await screen.findByText(/Your password is changed/)).toBeInTheDocument()
    expect(confirm).toHaveBeenCalledWith('abc123', 'a-long-new-passphrase')
    expect(window.location.hash).toBe('')
  })

  it('explains a used or expired link and offers a new one', async () => {
    window.history.replaceState(null, '', '/reset-password#token=old')
    vi.spyOn(authApi, 'confirmPasswordReset').mockRejectedValue(problem(400, 'PASSWORD_RESET_INVALID'))
    at(<ResetPasswordPage />)
    const user = userEvent.setup()
    await user.type(screen.getByLabelText('New password'), 'a-long-new-passphrase')
    await user.type(screen.getByLabelText('Repeat password'), 'a-long-new-passphrase')
    await user.click(screen.getByRole('button', { name: 'Save new password' }))
    expect(await screen.findByText(/invalid, already used or expired/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Send a new link' })).toHaveAttribute('href', '/forgot-password')
  })
})

describe('SignupPage', () => {
  it('takes the code from the homepage, checks it, and shows where the link went', async () => {
    vi.spyOn(authApi, 'codeAvailable').mockImplementation(async (code) => ({ code, available: code !== 'taken-co' }))
    const signup = vi.spyOn(authApi, 'signup').mockResolvedValue({ code: 'cool-breeze', message: '' })
    at(<SignupPage />, '/signup?code=cool-breeze')
    expect(screen.getByLabelText('Organization code')).toHaveValue('cool-breeze')
    expect(await screen.findByText('Available', {}, { timeout: 2000 })).toBeInTheDocument()

    const user = userEvent.setup()
    await user.type(screen.getByLabelText('Company name'), 'Cool Breeze')
    await user.type(screen.getByLabelText('Your name'), 'Dev')
    await user.type(screen.getByLabelText('Your work email'), 'dev@breeze.in')
    await user.click(screen.getByRole('button', { name: 'Create workspace' }))
    expect(await screen.findByText('Check your email')).toBeInTheDocument()
    expect(signup).toHaveBeenCalledWith(expect.objectContaining({ code: 'cool-breeze', organizationName: 'Cool Breeze', email: 'dev@breeze.in' }))
  })

  it('says when a code is taken', async () => {
    vi.spyOn(authApi, 'codeAvailable').mockResolvedValue({ code: 'taken-co', available: false })
    at(<SignupPage />, '/signup?code=taken-co')
    expect(await screen.findByText(/Taken/, {}, { timeout: 2000 })).toBeInTheDocument()
  })
})
