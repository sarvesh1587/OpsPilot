import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { portalInvoiceSchema, portalInvoiceSummarySchema } from '@/features/billing/api/invoiceSchemas'
import { httpClient } from '@/shared/api/httpClient'
import { pageSchema } from '@/shared/api/page'
import { priorities, type Priority } from '@/shared/pickers/data'

// Everything here is the caller's own customer, worked out by the server from the token. No customer id is ever sent.

export const portalAssetSchema = z.object({
  id: z.string(), name: z.string(), category: z.string(), manufacturer: z.string().nullish(), model: z.string().nullish(),
  serialNumber: z.string().nullish(), installedOn: z.string().nullish(), warrantyExpiresOn: z.string().nullish(),
  location: z.string().nullish(), status: z.enum(['ACTIVE', 'RETIRED']),
})
export type PortalAsset = z.infer<typeof portalAssetSchema>

export const portalRequestSchema = z.object({
  id: z.string(), reference: z.string(), asset: z.object({ id: z.string(), name: z.string().nullish() }).nullish(), title: z.string(),
  description: z.string().nullish(), priority: z.enum(priorities), status: z.enum(['SUBMITTED', 'APPROVED', 'REJECTED', 'CANCELLED']),
  preferredDate: z.string().nullish(), reviewedAt: z.string().nullish(), rejectionReason: z.string().nullish(), createdAt: z.string(), version: z.number(),
})
export type PortalRequest = z.infer<typeof portalRequestSchema>

export const portalJobSchema = z.object({
  id: z.string(), reference: z.string(), serviceRequestReference: z.string().nullish(), asset: z.object({ id: z.string(), name: z.string().nullish() }).nullish(),
  title: z.string(), status: z.enum(['OPEN', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED']), scheduledStart: z.string().nullish(), scheduledEnd: z.string().nullish(),
  technicians: z.array(z.string()), startedAt: z.string().nullish(), completedAt: z.string().nullish(), completionNotes: z.string().nullish(), createdAt: z.string(),
})
export type PortalJob = z.infer<typeof portalJobSchema>

export const useMyCustomer = () =>
  useQuery({
    queryKey: ['portal', 'customer'],
    queryFn: async () => z.object({
      id: z.string(), name: z.string(), email: z.string().nullish(), phone: z.string().nullish(),
      addressLine1: z.string().nullish(), addressLine2: z.string().nullish(), city: z.string().nullish(), state: z.string().nullish(),
      postalCode: z.string().nullish(), countryCode: z.string().nullish(), taxId: z.string().nullish(),
    }).parse((await httpClient.get('/v1/portal/customer')).data),
  })

export const useMyAssets = () =>
  useQuery({ queryKey: ['portal', 'assets'], queryFn: async () => z.array(portalAssetSchema).parse((await httpClient.get('/v1/portal/assets')).data) })

const paged = <T extends z.ZodType>(key: string, url: string, schema: T) =>
  function usePaged(status: string, page: number) {
    return useQuery({
      queryKey: ['portal', key, 'list', status, page],
      queryFn: async () => pageSchema(schema).parse((await httpClient.get(url, { params: { status: status || undefined, page, size: 20 } })).data),
      placeholderData: keepPreviousData,
    })
  }
const one = <T extends z.ZodType>(key: string, url: string, schema: T) =>
  function useOne(id: string) {
    return useQuery({ queryKey: ['portal', key, 'detail', id], queryFn: async () => schema.parse((await httpClient.get(`${url}/${id}`)).data) as z.infer<T> })
  }

export const useMyRequests = paged('requests', '/v1/portal/service-requests', portalRequestSchema)
export const useMyRequest = one('requests', '/v1/portal/service-requests', portalRequestSchema)
export const useMyVisits = paged('jobs', '/v1/portal/work-orders', portalJobSchema)
export const useMyVisit = one('jobs', '/v1/portal/work-orders', portalJobSchema)
export const useMyInvoices = paged('invoices', '/v1/portal/invoices', portalInvoiceSummarySchema)
export const useMyInvoice = one('invoices', '/v1/portal/invoices', portalInvoiceSchema)

export function useRaiseRequest() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: async (b: { assetId: string | null; title: string; description: string; priority: Priority; preferredDate: string | null }) =>
      portalRequestSchema.parse((await httpClient.post('/v1/portal/service-requests', b)).data),
    onSuccess: () => void qc.invalidateQueries({ queryKey: ['portal', 'requests'] }),
  })
}

export function useCancelMyRequest() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: async (r: PortalRequest) => portalRequestSchema.parse((await httpClient.post(`/v1/portal/service-requests/${r.id}/cancel`, { version: r.version })).data),
    onSuccess: () => void qc.invalidateQueries({ queryKey: ['portal', 'requests'] }),
  })
}
