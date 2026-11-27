import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { httpClient } from '@/shared/api/httpClient'

/** The signed-in user's own organization (D-076): what invoices print at the top and bottom. */
export const organizationSchema = z.object({
  code: z.string(),
  name: z.string(),
  timeZone: z.string(),
  contactEmail: z.string().nullish(),
  contactPhone: z.string().nullish(),
  address: z.string().nullish(),
  taxId: z.string().nullish(),
  invoiceNote: z.string().nullish(),
  version: z.number(),
})
export type Organization = z.infer<typeof organizationSchema>
export type OrganizationInput = Omit<Organization, 'code' | 'timeZone'>

const key = ['organization'] as const

export const useOrganization = () =>
  useQuery({ queryKey: key, queryFn: async () => organizationSchema.parse((await httpClient.get('/v1/organization')).data), staleTime: 5 * 60_000 })

export function useUpdateOrganization() {
  const qc = useQueryClient()
  return useMutation({
    meta: { success: 'Organization details saved' },
    mutationFn: async (input: OrganizationInput) => organizationSchema.parse((await httpClient.put('/v1/organization', input)).data),
    onSuccess: (data) => qc.setQueryData(key, data),
  })
}
