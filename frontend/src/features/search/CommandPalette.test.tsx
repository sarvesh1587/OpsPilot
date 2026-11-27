import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { httpClient } from '@/shared/api/httpClient'
import { page, renderAs } from '@/test/render'
import { CommandPalette } from './CommandPalette'

const pages = [{ group: 'Pages', label: 'Schedule', to: '/app/schedule' }]

describe('CommandPalette', () => {
  it('opens with Ctrl+K and shows create actions and pages before typing', async () => {
    vi.spyOn(httpClient, 'get').mockResolvedValue({ data: page([]) })
    const user = userEvent.setup()
    renderAs('MANAGER', <CommandPalette pages={pages} />)

    await user.keyboard('{Control>}k{/Control}')
    expect(await screen.findByRole('combobox')).toHaveFocus()
    expect(screen.getByRole('option', { name: /New job/ })).toHaveAttribute('aria-selected', 'true')
    expect(screen.getByRole('option', { name: /Schedule/ })).toBeInTheDocument()
  })

  it('searches every list with q and still shows results when one list fails', async () => {
    const get = vi.spyOn(httpClient, 'get').mockImplementation(async (url: string) => {
      if (url === '/v1/invoices') throw new Error('boom')
      if (url === '/v1/customers') return { data: page([{ id: 'c1', name: 'Hotel Lakeview', city: 'Pune' }]) }
      if (url === '/v1/work-orders') return { data: page([{ id: 'w1', reference: 'WO-000001', title: 'Lobby AC', customer: { id: 'c1', name: 'Hotel Lakeview' } }]) }
      return { data: page([]) }
    })
    const user = userEvent.setup()
    renderAs('MANAGER', <CommandPalette pages={pages} />)

    await user.click(screen.getByRole('button', { name: /Search/ }))
    await user.type(screen.getByRole('combobox'), 'lake')

    expect(await screen.findByRole('option', { name: /^Hotel Lakeview/ })).toBeInTheDocument()
    expect(screen.getByRole('option', { name: /WO-000001 Lobby AC/ })).toBeInTheDocument()
    expect(get).toHaveBeenCalledWith('/v1/customers', expect.objectContaining({ params: { q: 'lake', size: 5 } }))
    expect(get).toHaveBeenCalledWith('/v1/invoices', expect.anything())

    // keyboard: second result, Enter navigates and closes
    await user.keyboard('{ArrowDown}{Enter}')
    expect(screen.queryByRole('combobox')).not.toBeInTheDocument()
  })
})
