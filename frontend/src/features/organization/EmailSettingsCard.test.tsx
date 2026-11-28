import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { EmailSettingsCard } from '@/features/organization/EmailSettingsCard'
import { httpClient } from '@/shared/api/httpClient'
import { renderAs } from '@/test/render'

describe('EmailSettingsCard', () => {
  it('says plainly when email is off and how to turn it on', async () => {
    vi.spyOn(httpClient, 'get').mockResolvedValue({ data: { mode: 'LOG' } })
    renderAs('ADMIN', <EmailSettingsCard />)
    expect(await screen.findByText(/Off: emails are only written to the server log/)).toBeInTheDocument()
  })

  it('sends a test email and says where it went', async () => {
    vi.spyOn(httpClient, 'get').mockResolvedValue({ data: { mode: 'SMTP' } })
    const post = vi.spyOn(httpClient, 'post').mockResolvedValue({ data: { mode: 'SMTP', sentTo: 'asha@coolair.in' } })
    const user = userEvent.setup()
    renderAs('ADMIN', <EmailSettingsCard />)
    await user.click(await screen.findByRole('button', { name: 'Send me a test email' }))
    expect(post).toHaveBeenCalledWith('/v1/email-outbox/test', { to: null })
    expect(await screen.findByText(/Test email sent to asha@coolair.in/)).toBeInTheDocument()
  })

  it('can send the test to a typed address', async () => {
    vi.spyOn(httpClient, 'get').mockResolvedValue({ data: { mode: 'SMTP' } })
    const post = vi.spyOn(httpClient, 'post').mockResolvedValue({ data: { mode: 'SMTP', sentTo: 'owner@example.com' } })
    const user = userEvent.setup()
    renderAs('ADMIN', <EmailSettingsCard />)
    await user.type(await screen.findByLabelText(/Send the test to/), 'owner@example.com')
    await user.click(screen.getByRole('button', { name: 'Send me a test email' }))
    expect(post).toHaveBeenCalledWith('/v1/email-outbox/test', { to: 'owner@example.com' })
    expect(await screen.findByText(/Test email sent to owner@example.com/)).toBeInTheDocument()
  })

  it('shows the server explanation when the password is wrong', async () => {
    vi.spyOn(httpClient, 'get').mockResolvedValue({ data: { mode: 'SMTP' } })
    vi.spyOn(httpClient, 'post').mockRejectedValue(Object.assign(new Error('422'), {
      isAxiosError: true,
      response: { status: 422, data: { title: 'Business rule violation', status: 422, detail: 'The email server did not accept the username or password. For Gmail, use a 16-letter App Password, not your normal password.' } },
    }))
    const user = userEvent.setup()
    renderAs('ADMIN', <EmailSettingsCard />)
    await user.click(await screen.findByRole('button', { name: 'Send me a test email' }))
    expect(await screen.findByText(/16-letter App Password/)).toBeInTheDocument()
  })
})
