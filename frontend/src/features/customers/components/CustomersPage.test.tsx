import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { CustomersPage } from '@/features/customers/components/CustomersPage'
import { httpClient } from '@/shared/api/httpClient'
import { page, renderAs } from '@/test/render'

const lakeview = {
  id: 'c1', type: 'BUSINESS', name: 'Hotel Lakeview', email: null, phone: '+91-9000000000', city: 'Pune', status: 'ACTIVE',
  createdAt: '2026-11-20T10:00:00Z', updatedAt: '2026-11-20T10:00:00Z', version: 0,
}

describe('CustomersPage', () => {
  it('lists active customers and searches by name after typing stops', async () => {
    const get = vi.spyOn(httpClient, 'get').mockResolvedValue({ data: page([lakeview]) })
    const user = userEvent.setup()
    renderAs('MANAGER', <CustomersPage />)

    expect(await screen.findByText('Hotel Lakeview')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Hotel Lakeview/ })).toHaveAttribute('href', '/app/customers/c1')
    expect(get).toHaveBeenLastCalledWith('/v1/customers', { params: expect.objectContaining({ status: 'ACTIVE', page: 0 }) })

    await user.type(screen.getByRole('searchbox'), 'lake')
    await vi.waitFor(() =>
      expect(get).toHaveBeenLastCalledWith('/v1/customers', { params: expect.objectContaining({ q: 'lake' }) }),
    )
    // one request for the final text, not one per key press
    expect(get.mock.calls.filter(([, cfg]) => (cfg as { params: { q?: string } }).params.q !== undefined)).toHaveLength(1)
  })
})
