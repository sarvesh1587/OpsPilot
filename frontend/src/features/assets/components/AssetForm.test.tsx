import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { AssetForm } from '@/features/assets/components/AssetForm'
import { renderAs } from '@/test/render'

describe('AssetForm', () => {
  it('blocks a warranty that ends before installation and sends empty fields as null', async () => {
    const onSubmit = vi.fn()
    const user = userEvent.setup()
    renderAs('MANAGER', <AssetForm fixedCustomer={{ id: 'c1', name: 'Hotel Lakeview' }} submitLabel="Add equipment" busy={false} onSubmit={onSubmit} />)
    await user.type(screen.getByLabelText('Name'), 'Lobby AC 1')
    await user.type(screen.getByLabelText('Category'), 'HVAC')
    await user.type(screen.getByLabelText('Installed on'), '2025-01-10')
    await user.type(screen.getByLabelText('Warranty until'), '2024-01-09')
    expect(screen.getByText(/can’t end before installation/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Add equipment' })).toBeDisabled()

    await user.clear(screen.getByLabelText('Warranty until'))
    await user.click(screen.getByRole('button', { name: 'Add equipment' }))
    expect(onSubmit).toHaveBeenCalledWith({
      customerId: 'c1', name: 'Lobby AC 1', category: 'HVAC', manufacturer: null, model: null, serialNumber: null,
      installedOn: '2025-01-10', warrantyExpiresOn: null, location: null, notes: null,
    })
  })
})
