import type { SuccessMessage } from '@/shared/ui/toast'
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { httpClient } from '@/shared/api/httpClient'
import { pageSchema } from '@/shared/api/page'
import { priorities, type Priority } from '@/shared/pickers/data'

const ref = z.object({ id: z.string(), name: z.string().nullish() })
export const woStatuses = ['OPEN', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED'] as const

export const workOrderSchema = z.object({
  id: z.string(),
  reference: z.string(),
  serviceRequest: ref.nullish(),
  customer: ref,
  asset: z.object({ id: z.string(), name: z.string(), model: z.string().nullish(), serialNumber: z.string().nullish(), location: z.string().nullish() }).nullish(),
  title: z.string(),
  description: z.string().nullish(),
  priority: z.enum(priorities),
  status: z.enum(woStatuses),
  scheduledStart: z.string().nullish(),
  scheduledEnd: z.string().nullish(),
  assignments: z.array(
    z.object({
      technician: ref,
      status: z.enum(['PENDING', 'ACCEPTED', 'DECLINED', 'REMOVED']),
      declineReason: z.string().nullish(),
      assignedAt: z.string(),
      respondedAt: z.string().nullish(),
    }),
  ),
  startedAt: z.string().nullish(),
  completedAt: z.string().nullish(),
  completionNotes: z.string().nullish(),
  cancellationReason: z.string().nullish(),
  createdAt: z.string(),
  version: z.number(),
})
export type WorkOrder = z.infer<typeof workOrderSchema>

export const calendarEntrySchema = z.object({
  workOrderId: z.string(),
  reference: z.string(),
  title: z.string(),
  priority: z.enum(priorities),
  status: z.enum(woStatuses),
  customer: ref,
  start: z.string(),
  end: z.string(),
  technicians: z.array(ref),
})
export type CalendarEntry = z.infer<typeof calendarEntrySchema>

export interface WoFilter {
  status: string
  technicianId: string
  q: string
  page: number
}

export function useWorkOrders(f: WoFilter) {
  return useQuery({
    queryKey: ['work-orders', 'list', f],
    queryFn: async () =>
      pageSchema(workOrderSchema).parse(
        (await httpClient.get('/v1/work-orders', {
          params: { page: f.page, size: 20, status: f.status || undefined, technicianId: f.technicianId || undefined, q: f.q || undefined },
        })).data,
      ),
    placeholderData: keepPreviousData,
  })
}

export function useWorkOrder(id: string) {
  return useQuery({ queryKey: ['work-orders', 'one', id], queryFn: async () => workOrderSchema.parse((await httpClient.get(`/v1/work-orders/${id}`)).data) })
}

export function useCalendar(fromIso: string, toIso: string) {
  return useQuery({
    queryKey: ['work-orders', 'calendar', fromIso, toIso],
    queryFn: async () => z.array(calendarEntrySchema).parse((await httpClient.get('/v1/schedule', { params: { from: fromIso, to: toIso } })).data),
  })
}

/** Technicians free for the whole window; only asked when both ends are set. */
export function useAvailableTechnicians(startIso: string | null, endIso: string | null) {
  return useQuery({
    queryKey: ['work-orders', 'available', startIso, endIso],
    queryFn: async () =>
      new Set(
        z.array(z.object({ id: z.string() }))
          .parse((await httpClient.get('/v1/schedule/available-technicians', { params: { start: startIso, end: endIso } })).data)
          .map((t) => t.id),
      ),
    enabled: !!startIso && !!endIso && startIso < endIso,
  })
}

function useWoMutation<I>(fn: (i: I) => Promise<unknown>, success?: SuccessMessage<I>) {
  const qc = useQueryClient()
  return useMutation({
    meta: { success }, mutationFn: async (i: I) => workOrderSchema.parse(await fn(i)),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: ['work-orders'] })
      void qc.invalidateQueries({ queryKey: ['service-requests'] })
    },
  })
}
const data = async (p: Promise<{ data: unknown }>) => (await p).data

export const useCreateWorkOrder = () =>
  useWoMutation((i: { customerId: string; assetId: string | null; title: string; description: string; priority: Priority; technicianIds: string[] }) =>
    data(httpClient.post('/v1/work-orders', i)), 'Work order created'
  )
export const useConvertServiceRequest = () =>
  useWoMutation((i: { serviceRequestId: string; technicianIds: string[] }) => data(httpClient.post('/v1/work-orders/from-service-request', i)), 'Work order created')
export const useUpdateWorkOrder = () =>
  useWoMutation(({ wo, ...b }: { wo: WorkOrder; title: string; description: string; priority: Priority }) =>
    data(httpClient.put(`/v1/work-orders/${wo.id}`, { ...b, version: wo.version })), 'Changes saved'
  )
export const useAssign = () =>
  useWoMutation(({ wo, technicianIds }: { wo: WorkOrder; technicianIds: string[] }) => data(httpClient.post(`/v1/work-orders/${wo.id}/assignments`, { technicianIds })), 'Technicians added')
export const useUnassign = () =>
  useWoMutation(({ wo, technicianId }: { wo: WorkOrder; technicianId: string }) => data(httpClient.delete(`/v1/work-orders/${wo.id}/assignments/${technicianId}`)), 'Technician removed')
export const useCancelWorkOrder = () =>
  useWoMutation(({ wo, reason }: { wo: WorkOrder; reason: string }) => data(httpClient.post(`/v1/work-orders/${wo.id}/cancel`, { version: wo.version, reason })), 'Work order cancelled')
export const useSchedule = () =>
  useWoMutation(({ wo, start, end }: { wo: WorkOrder; start: string; end: string }) => data(httpClient.put(`/v1/work-orders/${wo.id}/schedule`, { start, end, version: wo.version })), 'Visit time saved')
export const useUnschedule = () =>
  useWoMutation(({ wo }: { wo: WorkOrder }) => data(httpClient.post(`/v1/work-orders/${wo.id}/unschedule`, { version: wo.version })), 'Visit time removed')
