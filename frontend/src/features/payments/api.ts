import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { httpClient } from '@/shared/api/httpClient'

/** Online invoice payment, Razorpay TEST mode (D-082, API section 23). */
export const useOnlinePayments = () =>
  useQuery({
    queryKey: ['portal', 'online-payments'],
    queryFn: async () => z.object({ enabled: z.boolean(), testMode: z.boolean() }).parse((await httpClient.get('/v1/portal/online-payments')).data),
    staleTime: 5 * 60_000,
  })

export const checkoutSchema = z.object({
  keyId: z.string(), orderId: z.string(), amount: z.number(), currency: z.string(), invoiceReference: z.string(),
  customerName: z.string(), email: z.string().nullish(), phone: z.string().nullish(),
})
export type Checkout = z.infer<typeof checkoutSchema>

export const startPayment = async (invoiceId: string) =>
  checkoutSchema.parse((await httpClient.post(`/v1/portal/invoices/${invoiceId}/online-payment`)).data)

export function useConfirmPayment(invoiceId: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: async (proof: { orderId: string; paymentId: string; signature: string }) =>
      z.object({ status: z.enum(['PAID', 'REVIEW']), invoiceReference: z.string() })
        .parse((await httpClient.post(`/v1/portal/invoices/${invoiceId}/online-payment/confirm`, proof)).data),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['portal', 'invoices'] }),
  })
}
