import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { httpClient } from '@/shared/api/httpClient'

/** Map, live location and day route (D-081, API section 22). */
const num = z.coerce.number()
const ref = z.object({ id: z.string(), name: z.string() })
export const stopSchema = z.object({
  workOrderId: z.string(),
  reference: z.string(),
  title: z.string(),
  status: z.string(),
  priority: z.string(),
  scheduledStart: z.string(),
  scheduledEnd: z.string(),
  customer: z.object({
    id: z.string(), name: z.string(), address: z.string().nullish(), phone: z.string().nullish(),
    latitude: num.nullish(), longitude: num.nullish(),
  }),
  technicians: z.array(ref),
})
export type Stop = z.infer<typeof stopSchema>
const positionSchema = z.object({
  id: z.string(), name: z.string(), latitude: num, longitude: num, accuracyMeters: z.number().nullish(), recordedAt: z.string(),
})
export type TechnicianPosition = z.infer<typeof positionSchema>
const dayMapSchema = z.object({ date: z.string(), timeZone: z.string(), jobs: z.array(stopSchema), technicians: z.array(positionSchema) })
const routeSchema = z.object({ date: z.string(), timeZone: z.string(), stops: z.array(stopSchema) })
const sharingSchema = z.object({ sharing: z.boolean(), recordedAt: z.string().nullish() })

export const useDayMap = (date: string) =>
  useQuery({
    queryKey: ['day-map', date],
    queryFn: async () => dayMapSchema.parse((await httpClient.get('/v1/map', { params: { date } })).data),
    refetchInterval: 60_000, // technicians move; one refresh a minute is plenty for an office screen
  })

export const useMyRoute = (date: string) =>
  useQuery({
    queryKey: ['my-route', date],
    queryFn: async () => routeSchema.parse((await httpClient.get('/v1/technician/route', { params: { date } })).data),
  })

export const useSharing = () =>
  useQuery({ queryKey: ['location-sharing'], queryFn: async () => sharingSchema.parse((await httpClient.get('/v1/technician/location')).data) })

export function useSendPosition() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: async (p: { latitude: number; longitude: number; accuracyMeters?: number }) =>
      sharingSchema.parse((await httpClient.put('/v1/technician/location', p)).data),
    onSuccess: (s) => qc.setQueryData(['location-sharing'], s),
  })
}

export function useStopSharing() {
  const qc = useQueryClient()
  return useMutation({
    meta: { success: 'Location sharing stopped' },
    mutationFn: async () => void (await httpClient.delete('/v1/technician/location')),
    onSuccess: () => qc.setQueryData(['location-sharing'], { sharing: false, recordedAt: null }),
  })
}

export function useSetSiteLocation() {
  const qc = useQueryClient()
  return useMutation({
    meta: { success: (i: { latitude: number | null }) => (i.latitude == null ? 'Pin removed' : 'Site location saved') },
    mutationFn: async ({ id, ...body }: { id: string; latitude: number | null; longitude: number | null; version: number }) =>
      (await httpClient.put(`/v1/customers/${id}/location`, body)).data,
    onSuccess: () => qc.invalidateQueries({ queryKey: ['customers'] }),
  })
}
