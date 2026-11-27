import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { httpClient } from '@/shared/api/httpClient'
import { pageSchema } from '@/shared/api/page'

export const tenantSchema = z.object({
  id: z.string(), code: z.string(), name: z.string(), status: z.enum(['ACTIVE', 'SUSPENDED']), timeZone: z.string(),
  contactEmail: z.string().nullish(), contactPhone: z.string().nullish(), createdAt: z.string(), updatedAt: z.string(), version: z.number(),
})
export type Tenant = z.infer<typeof tenantSchema>

export function useTenants(status: string, page: number) {
  return useQuery({
    queryKey: ['tenants', 'list', status, page],
    queryFn: async () => pageSchema(tenantSchema).parse((await httpClient.get('/v1/platform/tenants', { params: { status: status || undefined, page, size: 20, sort: 'createdAt,desc' } })).data),
    placeholderData: keepPreviousData,
  })
}

export const useTenant = (id: string) =>
  useQuery({ queryKey: ['tenants', 'detail', id], queryFn: async () => tenantSchema.parse((await httpClient.get(`/v1/platform/tenants/${id}`)).data) })

export interface NewTenant {
  code: string; name: string; timeZone: string; contactEmail: string | null; contactPhone: string | null; admin: { fullName: string; email: string }
}

export function useRegisterTenant() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: async (b: NewTenant) =>
      z.object({ tenant: tenantSchema, adminInvitation: z.object({ email: z.string(), setupUrl: z.string(), expiresAt: z.string() }) })
        .parse((await httpClient.post('/v1/platform/tenants', b)).data),
    onSuccess: () => void qc.invalidateQueries({ queryKey: ['tenants'] }),
  })
}

export function useSetTenantStatus() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: async ({ t, status }: { t: Tenant; status: Tenant['status'] }) =>
      tenantSchema.parse((await httpClient.patch(`/v1/platform/tenants/${t.id}/status`, { status, version: t.version })).data),
    onSuccess: () => void qc.invalidateQueries({ queryKey: ['tenants'] }),
  })
}
