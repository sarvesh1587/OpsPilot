import type { SuccessMessage } from '@/shared/ui/toast'
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { httpClient } from '@/shared/api/httpClient'
import { pageSchema } from '@/shared/api/page'
import { invoiceSchema, invoiceSummarySchema, type Invoice } from '@/features/billing/api/invoiceSchemas'

export interface LineInput {
  kind: 'PART' | 'LABOUR' | 'OTHER'; itemId: string | null; description: string; quantity: number; unitPrice: number; taxRate: number | null
}
export interface InvoiceFilter { status: string; q: string; overdue: boolean; customerId: string; page: number }

export function useInvoices(f: InvoiceFilter) {
  return useQuery({
    queryKey: ['invoices', 'list', f],
    queryFn: async () =>
      pageSchema(invoiceSummarySchema).parse(
        (await httpClient.get('/v1/invoices', {
          params: { status: f.status || undefined, q: f.q || undefined, overdue: f.overdue || undefined, customerId: f.customerId || undefined, page: f.page, size: 20 },
        })).data,
      ),
    placeholderData: keepPreviousData,
  })
}

export const useInvoice = (id: string) =>
  useQuery({ queryKey: ['invoices', 'detail', id], queryFn: async () => invoiceSchema.parse((await httpClient.get(`/v1/invoices/${id}`)).data) })

function useInvoiceMutation<I>(fn: (i: I) => Promise<{ data: unknown }>, success?: SuccessMessage<I>) {
  const qc = useQueryClient()
  return useMutation({
    meta: { success }, mutationFn: async (i: I) => invoiceSchema.parse((await fn(i)).data),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: ['invoices'] })
      void qc.invalidateQueries({ queryKey: ['work-orders'] })
    },
  })
}

export const useCreateInvoice = () =>
  useInvoiceMutation((i: { customerId: string; currency: string; notes: string | null; lines: LineInput[] }) => httpClient.post('/v1/invoices', i), 'Draft invoice created')
export const useInvoiceFromJob = () =>
  useInvoiceMutation((i: { workOrderId: string; currency: string; partsTaxRate: number | null; notes: string | null; lines: LineInput[] }) =>
    httpClient.post('/v1/invoices/from-work-order', i), 'Draft invoice created from the job'
  )
export const useUpdateDraft = () =>
  useInvoiceMutation(({ inv, ...b }: { inv: Invoice; currency: string; notes: string | null; lines: LineInput[] }) =>
    httpClient.put(`/v1/invoices/${inv.id}`, { ...b, version: inv.version }), 'Draft saved'
  )
export const useIssueInvoice = () =>
  useInvoiceMutation(({ inv, issueDate, dueDate }: { inv: Invoice; issueDate: string; dueDate: string }) =>
    httpClient.post(`/v1/invoices/${inv.id}/issue`, { issueDate, dueDate, version: inv.version }), 'Invoice issued'
  )
export const useVoidInvoice = () =>
  useInvoiceMutation(({ inv, reason }: { inv: Invoice; reason: string }) => httpClient.post(`/v1/invoices/${inv.id}/void`, { reason, version: inv.version }), 'Invoice voided')
export const useRecordPayment = () =>
  useInvoiceMutation(({ inv, ...b }: { inv: Invoice; amount: number; method: string; reference: string | null; receivedOn: string; note: string | null }) =>
    httpClient.post(`/v1/invoices/${inv.id}/payments`, b), 'Payment recorded'
  )
