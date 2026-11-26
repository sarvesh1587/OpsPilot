import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { TenantsPage } from '@/features/platform/components/TenantsPage'
import { httpClient } from '@/shared/api/httpClient'
import { page, renderAs } from '@/test/render'

describe('TenantsPage', () => {
  it('registers an organization with its first admin and shows the one-time link', async () => {
    vi.spyOn(httpClient, 'get').mockResolvedValue({ data: page([]) })
    const post = vi.spyOn(httpClient, 'post').mockResolvedValue({
      data: {
        tenant: { id: 't9', code: 'frostline', name: 'Frostline HVAC', status: 'ACTIVE', timeZone: 'Asia/Kolkata', createdAt: 'x', updatedAt: 'x', version: 0 },
        adminInvitation: { userId: 'u1', email: 'neha@frostline.example', setupUrl: 'http://localhost:5173/accept-invitation#token=abc', expiresAt: '2026-11-29T10:00:00Z' },
      },
    })
    const user = userEvent.setup()
    renderAs('SUPER_ADMIN', <TenantsPage />)
    await user.click(screen.getByRole('button', { name: /New organization/ }))
    const d = within(screen.getByRole('dialog'))
    await user.type(d.getByLabelText('Organization code'), 'FrostLine')
    expect(d.getByLabelText('Organization code')).toHaveValue('frostline')
    await user.type(d.getByLabelText('Name'), 'Frostline HVAC')
    await user.type(d.getByLabelText('Full name'), 'Neha Iyer')
    await user.type(d.getByLabelText('Email'), 'neha@frostline.example')
    await user.click(d.getByRole('button', { name: 'Create organization' }))
    expect(post).toHaveBeenCalledWith('/v1/platform/tenants', expect.objectContaining({
      code: 'frostline', name: 'Frostline HVAC', contactEmail: null, admin: { fullName: 'Neha Iyer', email: 'neha@frostline.example' },
    }))
    expect(await screen.findByDisplayValue(/#token=abc/)).toBeInTheDocument()
  })
})
