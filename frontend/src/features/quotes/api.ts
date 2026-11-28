import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { httpClient } from '@/shared/api/httpClient'
import { pageSchema } from '@/shared/api/page'
import type { SuccessMessage } from '@/shared/ui/toast'

/** Quotes (D-079): the office drafts and sends; the customer approves or declines in the portal. */
const ref = z.object({ id: z.string(), name: z.string() })
export const quoteStatus = z.enum(['DRAFT', 'SENT', 'APPROVED', 'DECLINED', 'CANCELLED'])
export const quoteLineSchema = z.object({
  position: z.number(), description: z.string(), quantity: z.number(), unitPrice: z.number(), taxRate: z.number(),
  lineSubtotal: z.number(), lineTax: z.number(),
})
export const quoteSchema = z.object({
  id: z.string(), reference: z.string(), customer: ref, asset: ref.nullish(), title: z.string(), notes: z.string().nullish(),
  status: quoteStatus, expired: z.boolean(), currency: z.string(), validUntil: z.string(), subtotal: z.number(),
  taxTotal: z.number(), total: z.number(), lines: z.array(quoteLineSchema), sentAt: z.string().nullish(),
  decidedAt: z.string().nullish(), decidedByName: z.string().nullish(), declineReason: z.string().nullish(),
  workOrder: ref.nullish(), createdAt: z.string(), version: z.number(),
})
export const quoteSummarySchema = z.object({
  id: z.string(), reference: z.string(), customer: ref, title: z.string(), status: quoteStatus, expired: z.boolean(),
  currency: z.string(), total: z.number(), validUntil: z.string(), createdAt: z.string(),
})
export type Quote = z.infer<typeof quoteSchema>
export type QuoteLine = z.infer<typeof quoteLineSchema>
export interface QuoteLineInput { description: string; quantity: number; unitPrice: number; taxRate: number }
export interface SaveQuote {
  customerId: string; assetId: string | null; title: string; notes: string | null; currency: string; validUntil: string
  lines: QuoteLineInput[]; version?: number
}

/** What the customer sees: an expired quote reads "Expired" even though it is still stored as SENT. */
export const shownStatus = (q: { status: string; expired: boolean }) => (q.expired ? 'EXPIRED' : q.status)

export function useQuotes(f: { status: string; q: string; page: number }) {
  return useQuery({
    queryKey: ['quotes', 'list', f],
    queryFn: async () =>
      pageSchema(quoteSummarySchema).parse((await httpClient.get('/v1/quotes', { params: { status: f.status || undefined, q: f.q || undefined, page: f.page, size: 20 } })).data),
    placeholderData: keepPreviousData,
  })
}

export const useQuote = (id: string) =>
  useQuery({ queryKey: ['quotes', 'detail', id], queryFn: async () => quoteSchema.parse((await httpClient.get(`/v1/quotes/${id}`)).data) })

function useQuoteMutation<I>(fn: (i: I) => Promise<{ data: unknown }>, success?: SuccessMessage<I>) {
  const qc = useQueryClient()
  return useMutation({
    meta: { success },
    mutationFn: async (i: I) => quoteSchema.parse((await fn(i)).data),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: ['quotes'] })
      void qc.invalidateQueries({ queryKey: ['portal-quotes'] })
      void qc.invalidateQueries({ queryKey: ['work-orders'] })
    },
  })
}

export const useCreateQuote = () => useQuoteMutation((b: SaveQuote) => httpClient.post('/v1/quotes', b), 'Draft quote created')
export const useUpdateQuote = () =>
  useQuoteMutation(({ id, ...b }: SaveQuote & { id: string }) => httpClient.put(`/v1/quotes/${id}`, b), 'Draft saved')
export const useSendQuote = () =>
  useQuoteMutation((q: Quote) => httpClient.post(`/v1/quotes/${q.id}/send`, { version: q.version }), 'Quote sent to the customer')
export const useCancelQuote = () =>
  useQuoteMutation((q: Quote) => httpClient.post(`/v1/quotes/${q.id}/cancel`, { version: q.version }), 'Quote cancelled')
export const useQuoteToJob = () =>
  useQuoteMutation(({ q, technicianIds }: { q: Quote; technicianIds: string[] }) =>
    httpClient.post(`/v1/quotes/${q.id}/work-order`, { version: q.version, technicianIds }), 'Job created from the quote')

// ---- portal

export function useMyQuotes(page: number) {
  return useQuery({
    queryKey: ['portal-quotes', 'list', page],
    queryFn: async () => pageSchema(quoteSummarySchema).parse((await httpClient.get('/v1/portal/quotes', { params: { page, size: 20 } })).data),
    placeholderData: keepPreviousData,
  })
}

export const useMyQuote = (id: string) =>
  useQuery({ queryKey: ['portal-quotes', 'detail', id], queryFn: async () => quoteSchema.parse((await httpClient.get(`/v1/portal/quotes/${id}`)).data) })

export const useApproveQuote = () => useQuoteMutation((id: string) => httpClient.post(`/v1/portal/quotes/${id}/approve`), 'Thank you. The quote is approved.')
export const useDeclineQuote = () =>
  useQuoteMutation(({ id, reason }: { id: string; reason: string }) => httpClient.post(`/v1/portal/quotes/${id}/decline`, { reason }), 'Quote declined')
