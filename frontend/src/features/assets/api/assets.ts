import type { SuccessMessage } from '@/shared/ui/toast'
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { httpClient } from '@/shared/api/httpClient'
import { pageSchema } from '@/shared/api/page'

export const assetSchema = z.object({
  id: z.string(), customer: z.object({ id: z.string(), name: z.string().nullish() }), name: z.string(), category: z.string(),
  manufacturer: z.string().nullish(), model: z.string().nullish(), serialNumber: z.string().nullish(), installedOn: z.string().nullish(),
  warrantyExpiresOn: z.string().nullish(), location: z.string().nullish(), notes: z.string().nullish(),
  status: z.enum(['ACTIVE', 'RETIRED']), createdAt: z.string(), updatedAt: z.string(), version: z.number(),
})
export type Asset = z.infer<typeof assetSchema>

export interface AssetInput {
  customerId: string; name: string; category: string; manufacturer: string | null; model: string | null; serialNumber: string | null
  installedOn: string | null; warrantyExpiresOn: string | null; location: string | null; notes: string | null
}

export interface AssetFilter { customerId: string; status: string; category: string; q: string; page: number }

export function useAssets(f: AssetFilter) {
  return useQuery({
    queryKey: ['assets', 'list', f],
    queryFn: async () =>
      pageSchema(assetSchema).parse(
        (await httpClient.get('/v1/assets', {
          params: { customerId: f.customerId || undefined, status: f.status || undefined, category: f.category || undefined, q: f.q || undefined, page: f.page, size: 20 },
        })).data,
      ),
    placeholderData: keepPreviousData,
  })
}

export const useAsset = (id: string) =>
  useQuery({ queryKey: ['assets', 'detail', id], queryFn: async () => assetSchema.parse((await httpClient.get(`/v1/assets/${id}`)).data) })

function useAssetMutation<I>(fn: (i: I) => Promise<{ data: unknown }>, success?: SuccessMessage<I>) {
  const qc = useQueryClient()
  return useMutation({
    meta: { success }, mutationFn: async (i: I) => assetSchema.parse((await fn(i)).data),
    onSuccess: () => void qc.invalidateQueries({ queryKey: ['assets'] }),
  })
}

export const useCreateAsset = () => useAssetMutation((i: AssetInput) => httpClient.post('/v1/assets', i), 'Equipment added')
export const useUpdateAsset = () =>
  useAssetMutation(({ a, input }: { a: Asset; input: AssetInput }) => httpClient.put(`/v1/assets/${a.id}`, { ...input, version: a.version }), 'Equipment saved')
export const useRetireAsset = () =>
  useAssetMutation(({ a, retire }: { a: Asset; retire: boolean }) => httpClient.post(`/v1/assets/${a.id}/${retire ? 'retire' : 'reactivate'}`, { version: a.version }), (i) => (i.retire ? 'Equipment retired' : 'Equipment back in use'))
