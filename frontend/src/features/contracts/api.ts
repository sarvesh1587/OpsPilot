import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { httpClient } from '@/shared/api/httpClient'
import { pageSchema } from '@/shared/api/page'
import type { SuccessMessage } from '@/shared/ui/toast'

/** AMC (maintenance) contracts (D-079). The server creates each visit job 7 days before it is due. */
const ref = z.object({ id: z.string(), name: z.string() })
const status = z.enum(['ACTIVE', 'ENDED', 'CANCELLED'])
export const contractSchema = z.object({
  id: z.string(), reference: z.string(), customer: ref, title: z.string(), notes: z.string().nullish(), startDate: z.string(),
  endDate: z.string(), intervalMonths: z.number(), firstVisitDate: z.string(), nextVisitDate: z.string().nullish(),
  technician: ref.nullish(), contractValue: z.number().nullish(), currency: z.string(), status, cancelReason: z.string().nullish(),
  assets: z.array(ref), visits: z.array(z.object({ visitNumber: z.number(), dueDate: z.string(), workOrder: ref, workOrderStatus: z.string() })),
  createdAt: z.string(), version: z.number(),
})
export const contractSummarySchema = z.object({
  id: z.string(), reference: z.string(), customer: ref, title: z.string(), status, intervalMonths: z.number(),
  nextVisitDate: z.string().nullish(), endDate: z.string(), visitsDone: z.number(),
})
export type Contract = z.infer<typeof contractSchema>
export interface CreateContract {
  customerId: string; title: string; notes: string | null; startDate: string; endDate: string; intervalMonths: number
  firstVisitDate: string | null; technicianId: string | null; contractValue: number | null; currency: string; assetIds: string[]
}

export const intervals = [
  { value: '1', label: 'Every month' }, { value: '2', label: 'Every 2 months' }, { value: '3', label: 'Every 3 months (quarterly)' },
  { value: '4', label: 'Every 4 months' }, { value: '6', label: 'Every 6 months' }, { value: '12', label: 'Once a year' },
]
export const every = (n: number) => intervals.find((i) => i.value === String(n))?.label ?? `Every ${n} months`

export function useContracts(f: { status: string; page: number }) {
  return useQuery({
    queryKey: ['contracts', 'list', f],
    queryFn: async () => pageSchema(contractSummarySchema).parse((await httpClient.get('/v1/contracts', { params: { status: f.status || undefined, page: f.page, size: 20 } })).data),
    placeholderData: keepPreviousData,
  })
}
export const useContract = (id: string) =>
  useQuery({ queryKey: ['contracts', 'detail', id], queryFn: async () => contractSchema.parse((await httpClient.get(`/v1/contracts/${id}`)).data) })

function useContractMutation<I>(fn: (i: I) => Promise<{ data: unknown }>, success?: SuccessMessage<I>) {
  const qc = useQueryClient()
  return useMutation({
    meta: { success },
    mutationFn: async (i: I) => contractSchema.parse((await fn(i)).data),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: ['contracts'] })
      void qc.invalidateQueries({ queryKey: ['work-orders'] })
    },
  })
}
export const useCreateContract = () => useContractMutation((b: CreateContract) => httpClient.post('/v1/contracts', b), 'Contract created')
export const useUpdateContract = () =>
  useContractMutation(({ c, ...b }: { c: Contract; title: string; notes: string | null; technicianId: string | null; contractValue: number | null; assetIds: string[] }) =>
    httpClient.put(`/v1/contracts/${c.id}`, { ...b, version: c.version }), 'Contract saved')
export const useCancelContract = () =>
  useContractMutation(({ c, reason }: { c: Contract; reason: string }) => httpClient.post(`/v1/contracts/${c.id}/cancel`, { version: c.version, reason }), 'Contract cancelled')
export const useNextVisit = () =>
  useContractMutation((c: Contract) => httpClient.post(`/v1/contracts/${c.id}/next-visit`, { version: c.version }), 'Visit job created')

export function useMyContracts(page: number) {
  return useQuery({
    queryKey: ['portal-contracts', 'list', page],
    queryFn: async () => pageSchema(contractSummarySchema).parse((await httpClient.get('/v1/portal/contracts', { params: { page, size: 20 } })).data),
  })
}
export const useMyContract = (id: string) =>
  useQuery({ queryKey: ['portal-contracts', 'detail', id], queryFn: async () => contractSchema.parse((await httpClient.get(`/v1/portal/contracts/${id}`)).data) })
