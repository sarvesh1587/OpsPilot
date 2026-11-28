import { test, expect } from '@playwright/test'
import { signIn } from './helpers.ts'

// D-082. The local server runs WITHOUT Razorpay keys (nothing to sign up for, nothing in the repo), so here we check
// that the feature stays out of the way and the public webhook is locked. The paying itself is tested against a fake
// Razorpay in the backend tests and with a fake checkout in the screen tests.

test('without Razorpay keys there is no pay button, and the webhook refuses unsigned calls', async ({ page, request }) => {
  await signIn(page, 'meera')
  await page.goto('/app/portal/invoices')
  await page.getByRole('link', { name: /INV-000001/ }).click()
  await expect(page.getByText('Still to pay')).toBeVisible()
  await expect(page.getByRole('button', { name: /online/ })).toHaveCount(0)

  const forged = await request.post('/api/v1/webhooks/razorpay', {
    data: { event: 'payment.captured', payload: { payment: { entity: { id: 'pay_x', order_id: 'order_x', amount: 100 } } } },
    headers: { 'X-Razorpay-Signature': 'not-a-real-signature' },
  })
  expect(forged.status()).toBe(400)
  expect((await forged.json()).code).toBe('PAYMENT_SIGNATURE_INVALID')
})
