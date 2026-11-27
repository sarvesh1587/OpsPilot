import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Route, Routes } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import { PurchaseOrderDetailPage, ReorderPage } from '@/features/inventory/components/PurchasingPages'
import { httpClient } from '@/shared/api/httpClient'
import { page, renderAs } from '@/test/render'

const ref = (id: string, name: string) => ({ id, code: id.toUpperCase(), name })
const po = {
  id: 'po1', number: 'PO-000001', supplier: { id: 's1', name: 'Sharma Spares' }, warehouse: ref('main', 'Main store'),
  status: 'PARTIALLY_RECEIVED', currency: 'INR', total: 3000, expectedOn: null, orderedAt: '2026-11-27T10:00:00Z', createdAt: '2026-11-27T09:00:00Z',
  notes: null, cancelledAt: null, updatedAt: 'x', version: 2,
  lines: [
    { id: 'l1', item: ref('flt', 'Air filter'), unit: 'pcs', quantityOrdered: 10, quantityReceived: 4, remaining: 6, unitCost: 300, lineTotal: 3000 },
    { id: 'l2', item: ref('gas', 'R32 gas'), unit: 'kg', quantityOrdered: 2, quantityReceived: 2, remaining: 0, unitCost: 0, lineTotal: 0 },
  ],
}

describe('PurchaseOrderDetailPage', () => {
  it('receives only what is still to come, and only the lines that arrived', async () => {
    vi.spyOn(httpClient, 'get').mockResolvedValue({ data: po })
    const post = vi.spyOn(httpClient, 'post').mockResolvedValue({ data: { ...po, status: 'RECEIVED' } })
    const user = userEvent.setup()
    renderAs('MANAGER', <Routes><Route path="/app/inventory/purchase-orders/:id" element={<PurchaseOrderDetailPage />} /></Routes>, '/app/inventory/purchase-orders/po1')
    await user.click(await screen.findByRole('button', { name: /Receive goods/ }))
    const d = within(screen.getByRole('dialog'))
    // the fully received gas line is not offered again
    expect(d.queryByLabelText(/R32 gas/)).not.toBeInTheDocument()
    const filter = d.getByLabelText(/Air filter/)
    expect(filter).toHaveValue('6')
    await user.clear(filter)
    await user.type(filter, '7')
    expect(d.getByRole('button', { name: 'Add to stock' })).toBeDisabled()
    await user.clear(filter)
    await user.type(filter, '5')
    await user.click(d.getByRole('button', { name: 'Add to stock' }))
    expect(post).toHaveBeenCalledWith('/v1/purchasing/orders/po1/receipts', { lines: [{ lineId: 'l1', quantity: 5 }], note: null })
  })
})

describe('ReorderPage', () => {
  it('turns picked suggestions into a draft with the suggested quantities and last cost', async () => {
    vi.spyOn(httpClient, 'get').mockImplementation(async (url: string) => {
      if (url === '/v1/purchasing/reorder-suggestions')
        return { data: [{ warehouse: ref('main', 'Main store'), item: ref('flt', 'Air filter'), unit: 'pcs', quantity: 1, reorderLevel: 2, onOrder: 0, suggested: 3, lastUnitCost: 310 }] }
      if (url === '/v1/purchasing/suppliers') return { data: page([{ id: 's1', name: 'Sharma Spares', status: 'ACTIVE', version: 0 }]) }
      if (url === '/v1/inventory/warehouses') return { data: [{ id: 'main', code: 'MAIN', name: 'Main store', type: 'WAREHOUSE', status: 'ACTIVE', version: 0 }] }
      return { data: page([{ id: 'flt', sku: 'FLT', name: 'Air filter', unit: 'pcs', unitPrice: 500, reorderLevel: 2, status: 'ACTIVE', createdAt: 'x', updatedAt: 'x', version: 0 }]) }
    })
    const post = vi.spyOn(httpClient, 'post').mockResolvedValue({ data: { ...po, id: 'new', status: 'DRAFT' } })
    const user = userEvent.setup()
    renderAs('MANAGER', <ReorderPage />)
    await user.click(await screen.findByRole('checkbox', { name: /Air filter/ }))
    await user.click(screen.getByRole('button', { name: /Create purchase order/ }))
    const d = within(screen.getByRole('dialog'))
    expect(d.getByLabelText('Qty')).toHaveValue('3')
    expect(d.getByLabelText('Unit cost')).toHaveValue('310')
    await user.selectOptions(d.getByLabelText('Supplier'), 's1')
    await user.click(d.getByRole('button', { name: 'Create draft' }))
    expect(post).toHaveBeenCalledWith('/v1/purchasing/orders', {
      supplierId: 's1', warehouseId: 'main', currency: 'INR', expectedOn: null, notes: null, lines: [{ itemId: 'flt', quantity: 3, unitCost: 310 }],
    })
  })
})
