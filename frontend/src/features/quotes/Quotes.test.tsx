import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Route, Routes } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import { PortalQuotePage } from '@/features/quotes/PortalQuotesPage'
import { QuoteDetailPage } from '@/features/quotes/QuotesPage'
import { httpClient } from '@/shared/api/httpClient'
import { renderAs } from '@/test/render'

const quote = (over: object) => ({
  id: 'q1', reference: 'QT-000001', customer: { id: 'c1', name: 'Hotel Lakeview' }, asset: null, title: 'Replace compressor',
  notes: 'Includes 1 year warranty.', status: 'SENT', expired: false, currency: 'INR', validUntil: '2026-12-15',
  subtotal: 6500, taxTotal: 1170, total: 7670, sentAt: '2026-11-27T05:00:00Z', decidedAt: null, decidedByName: null,
  declineReason: null, workOrder: null, createdAt: '2026-11-27T04:00:00Z', version: 1,
  lines: [{ position: 1, description: 'Compressor', quantity: 1, unitPrice: 5000, taxRate: 18, lineSubtotal: 5000, lineTax: 900 },
    { position: 2, description: 'Labour', quantity: 1, unitPrice: 1500, taxRate: 18, lineSubtotal: 1500, lineTax: 270 }],
  ...over,
})
const portal = () =>
  renderAs('CUSTOMER', <Routes><Route path="/app/portal/quotes/:id" element={<PortalQuotePage />} /></Routes>, '/app/portal/quotes/q1')

describe('quotes', () => {
  it('the customer approves a waiting quote with one tap', async () => {
    vi.spyOn(httpClient, 'get').mockResolvedValue({ data: quote({}) })
    const post = vi.spyOn(httpClient, 'post').mockResolvedValue({ data: quote({ status: 'APPROVED', decidedAt: '2026-11-28T05:00:00Z', decidedByName: 'Meera', version: 2 }) })
    const user = userEvent.setup()
    portal()
    expect(await screen.findByText('Compressor')).toBeInTheDocument()
    expect(screen.getByText('Please approve or decline by 2026-12-15.')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: /Approve/ }))
    expect(post).toHaveBeenCalledWith('/v1/portal/quotes/q1/approve')
  })

  it('declining needs a reason', async () => {
    vi.spyOn(httpClient, 'get').mockResolvedValue({ data: quote({}) })
    const post = vi.spyOn(httpClient, 'post').mockResolvedValue({ data: quote({ status: 'DECLINED', declineReason: 'Too costly' }) })
    const user = userEvent.setup()
    portal()
    await user.click(await screen.findByRole('button', { name: 'Decline' }))
    const send = screen.getByRole('button', { name: 'Decline quote' })
    expect(send).toBeDisabled()
    await user.type(screen.getByRole('textbox'), 'Too costly')
    await user.click(send)
    await waitFor(() => expect(post).toHaveBeenCalledWith('/v1/portal/quotes/q1/decline', { reason: 'Too costly' }))
  })

  it('an expired quote shows why and has no approve button', async () => {
    vi.spyOn(httpClient, 'get').mockResolvedValue({ data: quote({ expired: true }) })
    portal()
    expect(await screen.findByText(/expired on 2026-12-15/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Approve/ })).not.toBeInTheDocument()
  })

  it('office: an approved quote can become a job', async () => {
    vi.spyOn(httpClient, 'get').mockImplementation(async (url: string) =>
      url === '/v1/quotes/q1' ? { data: quote({ status: 'APPROVED', decidedByName: 'Meera', decidedAt: '2026-11-28T05:00:00Z', version: 2 }) } : { data: { content: [], page: { number: 0, size: 100, totalElements: 0, totalPages: 0 } } })
    renderAs('MANAGER', <Routes><Route path="/app/quotes/:id" element={<QuoteDetailPage />} /></Routes>, '/app/quotes/q1')
    expect(await screen.findByText(/Approved by Meera/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Create job' })).toBeInTheDocument()
  })
})
