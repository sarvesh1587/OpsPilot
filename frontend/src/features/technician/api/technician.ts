import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { calendarEntrySchema } from '@/features/work-orders/api/workOrders'
import { jobPartsSchema, useInventoryMutation } from '@/features/inventory/api/inventory'
import { httpClient } from '@/shared/api/httpClient'
import { pageSchema } from '@/shared/api/page'
import { priorities } from '@/shared/pickers/data'

const woStatus = z.enum(['OPEN', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED'])
const myAssignment = z.enum(['PENDING', 'ACCEPTED', 'DECLINED', 'REMOVED'])

export const jobSummarySchema = z.object({
  id: z.string(), reference: z.string(), customerName: z.string(), assetName: z.string().nullish(), title: z.string(),
  priority: z.enum(priorities), status: woStatus, scheduledStart: z.string().nullish(), scheduledEnd: z.string().nullish(), myAssignment,
})
export type JobSummary = z.infer<typeof jobSummarySchema>

export const jobSchema = z.object({
  id: z.string(), reference: z.string(),
  customer: z.object({
    id: z.string(), name: z.string(), phone: z.string().nullish(), email: z.string().nullish(), addressLine1: z.string().nullish(),
    addressLine2: z.string().nullish(), city: z.string().nullish(), state: z.string().nullish(), postalCode: z.string().nullish(), countryCode: z.string().nullish(),
  }),
  asset: z.object({ id: z.string(), name: z.string(), model: z.string().nullish(), serialNumber: z.string().nullish(), location: z.string().nullish() }).nullish(),
  title: z.string(), description: z.string().nullish(), priority: z.enum(priorities), status: woStatus,
  scheduledStart: z.string().nullish(), scheduledEnd: z.string().nullish(), myAssignment,
  teammates: z.array(z.object({ id: z.string(), name: z.string().nullish() })),
  startedAt: z.string().nullish(), completedAt: z.string().nullish(), completionNotes: z.string().nullish(),
})
export type Job = z.infer<typeof jobSchema>

export function useMyJobs(status: string, page: number) {
  return useQuery({
    queryKey: ['my-jobs', 'list', status, page],
    queryFn: async () =>
      pageSchema(jobSummarySchema).parse((await httpClient.get('/v1/technician/work-orders', { params: { status: status || undefined, page, size: 20 } })).data),
    placeholderData: keepPreviousData,
  })
}

export function useMyJob(id: string) {
  return useQuery({
    queryKey: ['my-jobs', 'detail', id],
    queryFn: async () => jobSchema.parse((await httpClient.get(`/v1/technician/work-orders/${id}`)).data),
  })
}

export function useMySchedule(fromIso: string, toIso: string) {
  return useQuery({
    queryKey: ['my-jobs', 'schedule', fromIso, toIso],
    queryFn: async () => z.array(calendarEntrySchema).parse((await httpClient.get('/v1/technician/schedule', { params: { from: fromIso, to: toIso } })).data),
  })
}

/** accept / decline / start / complete. The server locks the job, so no version is needed (API section 10). */
export function useJobAction() {
  const qc = useQueryClient()
  return useMutation({
    meta: {
      success: (i: { action: 'accept' | 'decline' | 'start' | 'complete' }) =>
        ({ accept: 'Job accepted', decline: 'Job declined', start: 'Work started', complete: 'Job completed. Well done!' })[i.action],
    },
    mutationFn: async ({ id, action, body }: { id: string; action: 'accept' | 'decline' | 'start' | 'complete'; body?: object }) =>
      (await httpClient.post(`/v1/technician/work-orders/${id}/${action}`, body)).data,
    onSuccess: () => void qc.invalidateQueries({ queryKey: ['my-jobs'] }),
  })
}

export function useMyJobParts(id: string, enabled: boolean) {
  return useQuery({
    queryKey: ['parts', id],
    queryFn: async () => jobPartsSchema.parse((await httpClient.get(`/v1/technician/work-orders/${id}/parts`)).data),
    enabled,
  })
}

export const usePartsChange = () =>
  useInventoryMutation(async ({ id, returning, ...body }: { id: string; returning: boolean; warehouseId: string; itemId: string; quantity: number; note?: string }) =>
    jobPartsSchema.parse((await httpClient.post(`/v1/technician/work-orders/${id}/parts${returning ? '/returns' : ''}`, body)).data),
    (i) => (i.returning ? 'Parts returned' : 'Parts added to the job'),
  )
