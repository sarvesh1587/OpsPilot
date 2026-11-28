import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { httpClient } from '@/shared/api/httpClient'
import { renderAs } from '@/test/render'
import { PayOnlineButton } from './PayOnlineButton'

const checkout = { keyId: 'rzp_test_x', orderId: 'order_1', amount: 11800, currency: 'INR', invoiceReference: 'INV-000001', customerName: 'Hotel Taj', email: 'a@taj.in', phone: null }

/** Stands in for Razorpay's checkout: "pays" (or fails / is closed) as soon as it opens. */
function fakeRazorpay(outcome: 'pay' | 'close' | 'fail') {
  const seen: Record<string, unknown>[] = []
  window.Razorpay = class {
    private failed?: (r: { error: { description?: string } }) => void
    private o: Record<string, unknown>
    constructor(o: Record<string, unknown>) { this.o = o; seen.push(o) }
    on(_e: string, cb: (r: { error: { description?: string } }) => void) { this.failed = cb }
    open() {
      if (outcome === 'pay') (this.o.handler as (r: object) => void)({ razorpay_order_id: 'order_1', razorpay_payment_id: 'pay_1', razorpay_signature: 'sig' })
      else if (outcome === 'close') (this.o.modal as { ondismiss: () => void }).ondismiss()
      else this.failed?.({ error: { description: 'Card declined by bank' } })
    }
  }
  return seen
}

afterEach(() => { delete window.Razorpay })

describe('pay an invoice online (Razorpay test mode)', () => {
  it('opens the checkout for the balance and sends the proof to the server', async () => {
    vi.spyOn(httpClient, 'get').mockResolvedValue({ data: { enabled: true, testMode: true } })
    const post = vi.spyOn(httpClient, 'post').mockImplementation(async (url: string) =>
      url.endsWith('/confirm') ? { data: { status: 'PAID', invoiceReference: 'INV-000001' } } : { data: checkout })
    const seen = fakeRazorpay('pay')
    renderAs('CUSTOMER', <PayOnlineButton invoiceId="i1" balanceDue={118} currency="INR" />)

    await userEvent.setup().click(await screen.findByRole('button', { name: /Pay .*118\.00 online/ }))

    expect(post).toHaveBeenCalledWith('/v1/portal/invoices/i1/online-payment')
    expect(seen[0]).toMatchObject({ key: 'rzp_test_x', order_id: 'order_1', amount: 11800, currency: 'INR', description: 'INV-000001', name: 'Demo Services' })
    expect(post).toHaveBeenCalledWith('/v1/portal/invoices/i1/online-payment/confirm', { orderId: 'order_1', paymentId: 'pay_1', signature: 'sig' })
    expect(await screen.findByText('Thank you. Your payment is received and the invoice is updated.')).toBeInTheDocument()
    expect(screen.getByText('Test mode: no real money is taken.')).toBeInTheDocument()
  })

  it('closing the window does nothing, a failed payment says why', async () => {
    vi.spyOn(httpClient, 'get').mockResolvedValue({ data: { enabled: true, testMode: true } })
    const post = vi.spyOn(httpClient, 'post').mockResolvedValue({ data: checkout })
    fakeRazorpay('close')
    const user = userEvent.setup()
    renderAs('CUSTOMER', <PayOnlineButton invoiceId="i1" balanceDue={118} currency="INR" />)
    await user.click(await screen.findByRole('button', { name: /online/ }))
    expect(post).toHaveBeenCalledTimes(1) // only the order; no confirmation
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()

    fakeRazorpay('fail')
    await user.click(screen.getByRole('button', { name: /online/ }))
    expect(await screen.findByText('The payment did not go through: Card declined by bank')).toBeInTheDocument()
  })

  it('is hidden when the organization has not switched online payment on, or nothing is left to pay', async () => {
    const get = vi.spyOn(httpClient, 'get').mockResolvedValue({ data: { enabled: false, testMode: true } })
    const { unmount } = renderAs('CUSTOMER', <PayOnlineButton invoiceId="i1" balanceDue={118} currency="INR" />)
    await vi.waitFor(() => expect(get).toHaveBeenCalled())
    expect(screen.queryByRole('button')).not.toBeInTheDocument()
    unmount()
    get.mockResolvedValue({ data: { enabled: true, testMode: true } })
    renderAs('CUSTOMER', <PayOnlineButton invoiceId="i1" balanceDue={0} currency="INR" />)
    await new Promise((r) => setTimeout(r, 20))
    expect(screen.queryByRole('button')).not.toBeInTheDocument()
  })
})
