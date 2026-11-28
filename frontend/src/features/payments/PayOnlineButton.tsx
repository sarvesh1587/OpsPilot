import { CreditCard } from 'lucide-react'
import { useState } from 'react'
import { actionErrorMessage } from '@/shared/api/problem'
import { useSessionUser } from '@/shared/auth/AuthProvider'
import { t } from '@/shared/i18n/i18n'
import { formatMoney } from '@/shared/money'
import { Alert, Button } from '@/shared/ui/forms'
import { useConfirmPayment, useOnlinePayments, startPayment } from './api'
import { openCheckout } from './razorpayCheckout'

/** "Pay online" on the customer's invoice (D-082). Hidden when the organization hasn't switched online payment on. */
export function PayOnlineButton({ invoiceId, balanceDue, currency }: { invoiceId: string; balanceDue: number; currency: string }) {
  const user = useSessionUser()
  const { data } = useOnlinePayments()
  const confirm = useConfirmPayment(invoiceId)
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState<{ tone: 'error' | 'success' | 'info'; text: string } | null>(null)

  if (!data?.enabled || balanceDue <= 0 || currency !== 'INR') return null

  const pay = async () => {
    setMessage(null)
    setBusy(true)
    try {
      const c = await startPayment(invoiceId)
      const proof = await openCheckout({
        keyId: c.keyId, orderId: c.orderId, amount: c.amount, currency: c.currency,
        organization: user.tenant?.name ?? 'OpsPilot', description: c.invoiceReference,
        prefill: { name: c.customerName, email: c.email, contact: c.phone },
        color: getComputedStyle(document.documentElement).getPropertyValue('--primary').trim() || '#0b6e6e',
      })
      if (!proof) return // closed the window: nothing happened
      const r = await confirm.mutateAsync(proof)
      setMessage(r.status === 'PAID'
        ? { tone: 'success', text: t('Thank you. Your payment is received and the invoice is updated.') }
        : { tone: 'info', text: t('Your payment is received. The office will check it and update the invoice.') })
    } catch (e) {
      const fromRazorpay = e instanceof Error && !('isAxiosError' in e)
      setMessage({ tone: 'error', text: !fromRazorpay ? actionErrorMessage(e)
        : e.message === 'Razorpay did not load' ? t('The payment window could not open. Check your connection and try again.')
        : t('The payment did not go through: {reason}', { reason: e.message }) })
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="space-y-2">
      <Button loading={busy} onClick={() => void pay()}>
        <CreditCard className="h-4 w-4" aria-hidden /> {t('Pay {amount} online', { amount: formatMoney(balanceDue, currency) })}
      </Button>
      {data.testMode && <p className="text-xs text-fg-2">{t('Test mode: no real money is taken.')}</p>}
      {message && <Alert tone={message.tone}>{message.text}</Alert>}
    </div>
  )
}
