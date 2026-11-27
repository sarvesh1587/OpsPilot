import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Route, Routes } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { InvoicePrintPage } from '@/features/billing/components/InvoicePrintPage'
import { httpClient } from '@/shared/api/httpClient'
import { ExportButton } from '@/shared/ui/ExportButton'
import { renderAs } from '@/test/render'

const invoice = {
  id: 'inv1', number: 'INV-000042', status: 'ISSUED', customer: { id: 'c1', name: 'Hotel Lakeview' }, workOrder: { id: 'w1', name: 'WO-000007' },
  currency: 'INR', issueDate: '2026-11-25', dueDate: '2026-12-10', subtotal: 5000, taxTotal: 900, total: 5900, amountPaid: 2000, balanceDue: 3900,
  overdue: false, notes: null, version: 3, issuedAt: 'x', voidReason: null, voidedAt: null, createdAt: 'x', updatedAt: 'x', payments: [],
  lines: [{ position: 1, kind: 'LABOUR', itemId: null, description: 'AC service visit', quantity: 1, unitPrice: 5000, taxRate: 18, lineSubtotal: 5000, lineTax: 900 }],
}
const org = { code: 'coolair', name: 'Cool Air Services', timeZone: 'Asia/Kolkata', contactEmail: 'office@coolair.in', contactPhone: null, address: '12 MG Road, Pune', taxId: '27ABCDE1234F1Z5', invoiceNote: 'Bank: HDFC A/c 123', version: 1 }
const customer = {
  id: 'c1', type: 'BUSINESS', name: 'Hotel Lakeview', email: null, phone: null, addressLine1: 'Lake Road', addressLine2: null, city: 'Pune', state: 'MH',
  postalCode: '411001', countryCode: 'IN', notes: 'internal: slow payer', taxId: '27LAKEV1234F1Z9', status: 'ACTIVE', createdAt: 'x', updatedAt: 'x', version: 0,
}

afterEach(() => vi.restoreAllMocks())

describe('InvoicePrintPage', () => {
  it('prints both tax numbers, the lines with GST and the balance, but no internal notes', async () => {
    vi.spyOn(httpClient, 'get').mockImplementation(async (url: string) => ({
      data: url.startsWith('/v1/invoices') ? invoice : url === '/v1/organization' ? org : customer,
    }))
    renderAs('MANAGER', <Routes><Route path="/print/invoices/:id" element={<InvoicePrintPage />} /></Routes>, '/print/invoices/inv1')
    expect(await screen.findByRole('heading', { name: 'Cool Air Services' })).toBeInTheDocument()
    expect(screen.getByText('Tax invoice')).toBeInTheDocument()
    expect(screen.getByText('27ABCDE1234F1Z5')).toBeInTheDocument()
    expect(screen.getByText('27LAKEV1234F1Z9')).toBeInTheDocument()
    expect(screen.getByText('AC service visit')).toBeInTheDocument()
    expect(screen.getByText('18%')).toBeInTheDocument()
    expect(screen.getByText('Balance due')).toBeInTheDocument()
    expect(screen.getByText('Bank: HDFC A/c 123')).toBeInTheDocument()
    expect(screen.queryByText(/slow payer/)).toBeNull()
    expect(document.title).toBe('Cool Air Services INV-000042')
  })

  it('marks a draft so it is never mistaken for a real invoice', async () => {
    vi.spyOn(httpClient, 'get').mockImplementation(async (url: string) => ({
      data: url.startsWith('/v1/invoices') ? { ...invoice, status: 'DRAFT', number: null } : url === '/v1/organization' ? org : customer,
    }))
    renderAs('MANAGER', <Routes><Route path="/print/invoices/:id" element={<InvoicePrintPage />} /></Routes>, '/print/invoices/inv1')
    expect(await screen.findByText('Draft invoice')).toBeInTheDocument()
    expect(screen.getByText('DRAFT')).toBeInTheDocument()
    expect(screen.queryByText('Balance due')).toBeNull()
  })
})

describe('ExportButton', () => {
  it('downloads the file under the name the server chose', async () => {
    const get = vi.spyOn(httpClient, 'get').mockResolvedValue({ data: new Blob(['a,b']), headers: { 'content-disposition': 'attachment; filename="coolair-customers-2026-11-27.csv"' } })
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})
    URL.createObjectURL = vi.fn(() => 'blob:x')
    URL.revokeObjectURL = vi.fn()
    renderAs('MANAGER', <ExportButton name="customers" />)
    await userEvent.click(screen.getByRole('button', { name: /Export CSV/ }))
    expect(get).toHaveBeenCalledWith('/v1/exports/customers.csv', { responseType: 'blob' })
    const a = click.mock.instances[0] as unknown as HTMLAnchorElement
    expect(a.download).toBe('coolair-customers-2026-11-27.csv')
  })
})
