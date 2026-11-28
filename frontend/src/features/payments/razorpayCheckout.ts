/**
 * Loads Razorpay's checkout script once and opens it (D-082). The card/UPI form is Razorpay's own page in an
 * overlay: card numbers never touch OpsPilot. We only get back the payment id and a signature, which the server checks.
 */
const SCRIPT = 'https://checkout.razorpay.com/v1/checkout.js'

interface RazorpaySuccess {
  razorpay_payment_id: string
  razorpay_order_id: string
  razorpay_signature: string
}
interface RazorpayInstance {
  open(): void
  on(event: 'payment.failed', cb: (r: { error: { description?: string } }) => void): void
}
type RazorpayConstructor = new (options: Record<string, unknown>) => RazorpayInstance
declare global {
  interface Window {
    Razorpay?: RazorpayConstructor
  }
}

let loading: Promise<RazorpayConstructor> | null = null

export function loadRazorpay(): Promise<RazorpayConstructor> {
  if (window.Razorpay) return Promise.resolve(window.Razorpay)
  loading ??= new Promise((resolve, reject) => {
    const s = document.createElement('script')
    s.src = SCRIPT
    s.async = true
    s.onload = () => (window.Razorpay ? resolve(window.Razorpay) : reject(new Error('Razorpay did not load')))
    s.onerror = () => {
      loading = null
      reject(new Error('Razorpay did not load'))
    }
    document.head.appendChild(s)
  })
  return loading
}

export interface CheckoutOptions {
  keyId: string
  orderId: string
  amount: number
  currency: string
  organization: string
  description: string
  prefill: { name?: string; email?: string | null; contact?: string | null }
  color: string
}

/** Resolves with the proof on success, with null when the customer closes the window; rejects when the payment fails. */
export async function openCheckout(o: CheckoutOptions): Promise<{ orderId: string; paymentId: string; signature: string } | null> {
  const Razorpay = await loadRazorpay()
  return new Promise((resolve, reject) => {
    const rzp = new Razorpay({
      key: o.keyId,
      order_id: o.orderId,
      amount: o.amount,
      currency: o.currency,
      name: o.organization,
      description: o.description,
      prefill: { name: o.prefill.name, email: o.prefill.email ?? undefined, contact: o.prefill.contact ?? undefined },
      theme: { color: o.color },
      handler: (r: RazorpaySuccess) => resolve({ orderId: r.razorpay_order_id, paymentId: r.razorpay_payment_id, signature: r.razorpay_signature }),
      modal: { ondismiss: () => resolve(null) },
    })
    rzp.on('payment.failed', (r) => reject(new Error(r.error.description ?? 'Payment failed')))
    rzp.open()
  })
}
