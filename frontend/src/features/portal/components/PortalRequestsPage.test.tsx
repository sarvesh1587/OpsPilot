import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Route, Routes } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import { NewPortalRequestPage } from '@/features/portal/components/PortalRequestsPage'
import { PortalInvoicePage } from '@/features/portal/components/PortalInvoicesPage'
import { httpClient } from '@/shared/api/httpClient'
import { renderAs } from '@/test/render'

describe('customer portal', () => {
  it('sends a request without any customer id (the server knows who is asking)', async () => {
    vi.spyOn(httpClient, 'get').mockResolvedValue({
      data: [
        { id: 'a1', name: 'Lobby AC', category: 'HVAC', location: 'Ground floor', status: 'ACTIVE' },
        { id: 'a2', name: 'Old chiller', category: 'HVAC', status: 'RETIRED' },
      ],
    })
    const post = vi.spyOn(httpClient, 'post').mockResolvedValue({
      data: { id: 'r1', reference: 'SR-000009', title: 'AC leaking', priority: 'HIGH', status: 'SUBMITTED', createdAt: '2026-11-26T05:00:00Z', version: 0 },
    })
    const user = userEvent.setup()
    renderAs('CUSTOMER', <Routes><Route path="/" element={<NewPortalRequestPage />} /><Route path="/app/portal/requests/:id" element={<p>opened</p>} /></Routes>)

    const equipment = screen.getByLabelText('Which equipment? (optional)')
    await screen.findByRole('option', { name: /Lobby AC/ })
    expect(screen.queryByRole('option', { name: /Old chiller/ })).not.toBeInTheDocument() // retired equipment isn't offered
    await user.selectOptions(equipment, 'a1')
    await user.type(screen.getByLabelText('What is the problem?'), 'AC leaking')
    await user.type(screen.getByLabelText('Details'), 'Water dripping since morning')
    await user.selectOptions(screen.getByLabelText('How urgent?'), 'HIGH')
    await user.click(screen.getByRole('button', { name: 'Send request' }))

    expect(post).toHaveBeenCalledWith('/v1/portal/service-requests', {
      assetId: 'a1', title: 'AC leaking', description: 'Water dripping since morning', priority: 'HIGH', preferredDate: null,
    })
    expect(await screen.findByText('opened')).toBeInTheDocument()
  })

  it('shows an invoice with the server totals and what is still to pay', async () => {
    vi.spyOn(httpClient, 'get').mockResolvedValue({
      data: {
        id: 'i1', number: 'INV-000001', status: 'PARTIALLY_PAID', workOrderReference: 'WO-000001', currency: 'INR', issueDate: '2026-11-25', dueDate: '2026-12-10',
        subtotal: 1451, taxTotal: 261.18, total: 1712.18, amountPaid: 500, balanceDue: 1212.18, overdue: false, notes: null,
        lines: [{ position: 1, kind: 'PART', itemId: 'x', description: 'FLT-200 Filter', quantity: 2, unitPrice: 350.5, taxRate: 18, lineSubtotal: 701, lineTax: 126.18 }],
        payments: [{ amount: 500, method: 'UPI', reference: 'UTR123', receivedOn: '2026-11-25' }],
      },
    })
    renderAs('CUSTOMER', <Routes><Route path="/i/:id" element={<PortalInvoicePage />} /></Routes>, '/i/i1')
    expect(await screen.findByText('INV-000001')).toBeInTheDocument()
    expect(screen.getByText('Still to pay').nextSibling).toHaveTextContent('1,212.18')
    expect(screen.getByText(/UTR123/)).toBeInTheDocument()
  })
})
