import type { SuccessMessage } from '@/shared/ui/toast'
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { httpClient } from '@/shared/api/httpClient'
import { pageSchema } from '@/shared/api/page'
import { priorities, type Priority } from '@/shared/pickers/data'

const ref = z.object({ id: z.string(), name: z.string().nullish() })
export const serviceRequestSchema = z.object({
  id: z.string(),
  reference: z.string(),
  customer: ref,
  asset: ref.nullish(),
  title: z.string(),
  description: z.string().nullish(),
  priority: z.enum(priorities),
  status: z.enum(['SUBMITTED', 'APPROVED', 'REJECTED', 'CANCELLED']),
  preferredDate: z.string().nullish(),
  reviewedAt: z.string().nullish(),
  rejectionReason: z.string().nullish(),
  createdAt: z.string(),
  version: z.number(),
})
export type ServiceRequest = z.infer<typeof serviceRequestSchema>

export interface SrFilter {
  status: string
  priority: string
  q: string
  page: number
}

const keys = { all: ['service-requests'] as const }

export function useServiceRequests(f: SrFilter) {
  return useQuery({
    queryKey: ['service-requests', 'list', f],
    queryFn: async () =>
      pageSchema(serviceRequestSchema).parse(
        (await httpClient.get('/v1/service-requests', {
          params: { page: f.page, size: 20, status: f.status || undefined, priority: f.priority || undefined, q: f.q || undefined },
        })).data,
      ),
    placeholderData: keepPreviousData,
  })
}

export function useServiceRequest(id: string) {
  return useQuery({
    queryKey: ['service-requests', 'one', id],
    queryFn: async () => serviceRequestSchema.parse((await httpClient.get(`/v1/service-requests/${id}`)).data),
  })
}

function useSrMutation<I, R>(fn: (i: I) => Promise<R>, success?: SuccessMessage<I>) {
  const qc = useQueryClient()
  return useMutation({
    meta: { success }, mutationFn: fn,
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: keys.all })
      void qc.invalidateQueries({ queryKey: ['work-orders'] })
    },
  })
}

export interface LogInput {
  customerId: string
  assetId: string | null
  title: string
  description: string
  priority: Priority
  preferredDate: string | null
}

export const useLogServiceRequest = () =>
  useSrMutation(async (i: LogInput) => serviceRequestSchema.parse((await httpClient.post('/v1/service-requests', i)).data), 'Request logged')

export const useReviewServiceRequest = () =>
  useSrMutation(async ({ sr, action, reason, priority }: { sr: ServiceRequest; action: 'approve' | 'reject' | 'cancel'; reason?: string; priority?: Priority }) =>
    serviceRequestSchema.parse(
      (await httpClient.post(`/v1/service-requests/${sr.id}/${action}`, { version: sr.version, ...(reason ? { reason } : {}), ...(priority ? { priority } : {}) })).data,
    ), (i) => ({ approve: 'Request approved', reject: 'Request rejected', cancel: 'Request cancelled' })[i.action]
  )
