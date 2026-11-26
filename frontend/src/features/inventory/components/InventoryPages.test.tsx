import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Route, Routes } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import { StockPage } from '@/features/inventory/components/InventoryPages'
import { httpClient } from '@/shared/api/httpClient'
import { page, renderAs } from '@/test/render'

const ref = (id: string, name: string) => ({ id, code: id.toUpperCase(), name })
const w = (id: string, name: string) => ({ id, code: id.toUpperCase(), name, type: 'WAREHOUSE', status: 'ACTIVE', version: 0 })

function mockApi() {
  return vi.spyOn(httpClient, 'get').mockImplementation(async (url: string) => {
    if (url === '/v1/inventory/warehouses') return { data: [w('main', 'Main store'), w('van1', 'Van 1')] }
    if (url === '/v1/inventory/items')
      return { data: page([{ id: 'flt', sku: 'FLT-200', name: 'Air filter', unit: 'pcs', unitPrice: 350.5, reorderLevel: 2, status: 'ACTIVE', createdAt: 'x', updatedAt: 'x', version: 0 }]) }
    return { data: page([{ warehouse: ref('main', 'Main store'), item: ref('flt', 'Air filter'), unit: 'pcs', quantity: 1, reorderLevel: 2, lowStock: true, updatedAt: 'x' }]) }
  })
}

describe('StockPage', () => {
  it('opens filtered by the item from the low-stock notification link', async () => {
    const get = mockApi()
    renderAs('MANAGER', <Routes><Route path="/app/inventory/stock" element={<StockPage />} /></Routes>, '/app/inventory/stock?itemId=flt')
    expect(await screen.findByText('Low')).toBeInTheDocument()
    expect(get).toHaveBeenCalledWith('/v1/inventory/stock', { params: expect.objectContaining({ itemId: 'flt' }) })
  })

  it('a transfer needs two different places and a positive amount', async () => {
    mockApi()
    const post = vi.spyOn(httpClient, 'post').mockResolvedValue({ data: { movements: [] } })
    const user = userEvent.setup()
    renderAs('MANAGER', <StockPage />)
    await user.click(await screen.findByRole('button', { name: /Transfer/ }))
    const d = within(screen.getByRole('dialog'))
    await user.selectOptions(d.getByLabelText('From'), 'main')
    const to = d.getByLabelText('To')
    expect([...(to as HTMLSelectElement).options].map((o) => o.value)).toEqual(['', 'van1'])
    await user.selectOptions(to, 'van1')
    await user.selectOptions(d.getByLabelText('Item'), 'flt')
    await user.type(d.getByLabelText('Quantity'), '-1')
    expect(d.getByRole('button', { name: 'Save' })).toBeDisabled()
    await user.clear(d.getByLabelText('Quantity'))
    await user.type(d.getByLabelText('Quantity'), '1.5')
    await user.click(d.getByRole('button', { name: 'Save' }))
    expect(post).toHaveBeenCalledWith('/v1/inventory/transfers', { fromWarehouseId: 'main', toWarehouseId: 'van1', itemId: 'flt', quantity: 1.5, note: null })
  })
})
