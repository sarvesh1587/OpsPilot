import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Route, Routes } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import { InvoiceDetailPage } from '@/features/billing/components/InvoiceDetailPage'
import { httpClient } from '@/shared/api/httpClient'
import { page, renderAs } from '@/test/render'

const base = {
  id: 'i1', number: null, status: 'DRAFT', customer: { id: 'c1', name: 'Hotel Lakeview' }, workOrder: { id: 'w1', name: 'WO-000001' },
  currency: 'INR', issueDate: null, dueDate: null, subtotal: 701, taxTotal: 126.18, total: 827.18, amountPaid: 0, balanceDue: 827.18, overdue: false,
  notes: null, payments: [], createdAt: 'x', updatedAt: 'x', version: 1,
  lines: [{ position: 1, kind: 'PART', itemId: 'flt', description: 'FLT-200 Air filter', quantity: 2, unitPrice: 350.5, taxRate: 18, lineSubtotal: 701, lineTax: 126.18 }],
}
const open = (inv: object) => {
  vi.spyOn(httpClient, 'get').mockImplementation(async (url: string) =>
    url === '/v1/inventory/items' ? { data: page([{ id: 'flt', sku: 'FLT-200', name: 'Air filter', unit: 'pcs', unitPrice: 350.5, status: 'ACTIVE', createdAt: 'x', updatedAt: 'x', version: 0 }]) } : { data: inv },
  )
  renderAs('MANAGER', <Routes><Route path="/app/invoices/:id" element={<InvoiceDetailPage />} /></Routes>, '/app/invoices/i1')
}

describe('InvoiceDetailPage', () => {
  it('saves the whole draft with numbers, never totals; the server computes those', async () => {
    open(base)
    const put = vi.spyOn(httpClient, 'put').mockResolvedValue({ data: { ...base, version: 2 } })
    const user = userEvent.setup()
    await user.click(await screen.findByRole('button', { name: '+ Labour' }))
    await user.type(screen.getAllByLabelText('Description').at(-1)!, 'Service visit, 2 hours')
    await user.clear(screen.getAllByLabelText('Qty').at(-1)!)
    await user.type(screen.getAllByLabelText('Qty').at(-1)!, '2')
    await user.type(screen.getAllByLabelText('Unit price').at(-1)!, '750')
    expect(screen.getByText(/Unsaved changes/)).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Save draft' }))
    expect(put).toHaveBeenCalledWith('/v1/invoices/i1', {
      currency: 'INR', notes: null, version: 1,
      lines: [
        { kind: 'PART', itemId: 'flt', description: 'FLT-200 Air filter', quantity: 2, unitPrice: 350.5, taxRate: 18 },
        { kind: 'LABOUR', itemId: null, description: 'Service visit, 2 hours', quantity: 2, unitPrice: 750, taxRate: 18 },
      ],
    })
  })

  it('records a payment, offering the balance due and showing the server message when it is too much', async () => {
    open({ ...base, number: 'INV-000001', status: 'ISSUED', issueDate: '2026-11-26', dueDate: '2026-12-11' })
    vi.spyOn(httpClient, 'post').mockRejectedValue({ isAxiosError: true, response: { status: 422, data: { status: 422, code: 'BUSINESS_RULE_VIOLATION', detail: 'Payment is more than the balance due (827.18)' } } })
    const user = userEvent.setup()
    await user.click(await screen.findByRole('button', { name: 'Record payment' }))
    const d = within(screen.getByRole('dialog'))
    expect(d.getByLabelText('Amount')).toHaveValue('827.18')
    await user.clear(d.getByLabelText('Amount'))
    await user.type(d.getByLabelText('Amount'), '900')
    await user.click(d.getByRole('button', { name: /Record/ }))
    expect(await d.findByText(/more than the balance due/)).toBeInTheDocument()
  })
})
