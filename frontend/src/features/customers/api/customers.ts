import type { SuccessMessage } from '@/shared/ui/toast'
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { httpClient } from '@/shared/api/httpClient'
import { invitationSchema, pageSchema } from '@/shared/api/page'

export const customerSchema = z.object({
  id: z.string(),
  type: z.enum(['BUSINESS', 'INDIVIDUAL']),
  name: z.string(),
  email: z.string().nullish(),
  phone: z.string().nullish(),
  addressLine1: z.string().nullish(),
  addressLine2: z.string().nullish(),
  city: z.string().nullish(),
  state: z.string().nullish(),
  postalCode: z.string().nullish(),
  countryCode: z.string().nullish(),
  notes: z.string().nullish(),
  taxId: z.string().nullish(),
  status: z.enum(['ACTIVE', 'INACTIVE']),
  createdAt: z.string(),
  updatedAt: z.string(),
  version: z.number(),
  // site pin (D-081); the API sends decimals
  latitude: z.coerce.number().nullish(),
  longitude: z.coerce.number().nullish(),
})
export type Customer = z.infer<typeof customerSchema>

/** Editable fields; PUT is a full replacement, so every field is always sent (API section 7). */
export type CustomerInput = Omit<Customer, 'id' | 'status' | 'createdAt' | 'updatedAt' | 'version' | 'latitude' | 'longitude'>

export const loginSchema = z.object({
  id: z.string(),
  fullName: z.string(),
  email: z.string(),
  phone: z.string().nullish(),
  status: z.enum(['INVITED', 'ACTIVE', 'DISABLED']),
  lastLoginAt: z.string().nullish(),
  createdAt: z.string(),
  version: z.number(),
})
export type CustomerLogin = z.infer<typeof loginSchema>

export interface CustomerFilter {
  q: string
  type: string
  status: string
  page: number
}

const keys = {
  all: ['customers'] as const,
  list: (f: CustomerFilter) => ['customers', 'list', f] as const,
  one: (id: string) => ['customers', 'one', id] as const,
  logins: (id: string) => ['customers', 'one', id, 'logins'] as const,
}

export function useCustomers(f: CustomerFilter) {
  return useQuery({
    queryKey: keys.list(f),
    queryFn: async () => {
      const params = { page: f.page, size: 20, sort: 'name,asc', q: f.q || undefined, type: f.type || undefined, status: f.status || undefined }
      return pageSchema(customerSchema).parse((await httpClient.get('/v1/customers', { params })).data)
    },
    placeholderData: keepPreviousData,
  })
}

export function useCustomer(id: string) {
  return useQuery({ queryKey: keys.one(id), queryFn: async () => customerSchema.parse((await httpClient.get(`/v1/customers/${id}`)).data) })
}

export function useCustomerLogins(id: string) {
  return useQuery({
    queryKey: keys.logins(id),
    queryFn: async () => z.array(loginSchema).parse((await httpClient.get(`/v1/customers/${id}/logins`)).data),
  })
}

function useCustomerMutation<TInput, TResult>(fn: (input: TInput) => Promise<TResult>, success?: SuccessMessage<TInput>) {
  const qc = useQueryClient()
  return useMutation({ meta: { success }, mutationFn: fn, onSuccess: () => qc.invalidateQueries({ queryKey: keys.all }) })
}

export const useCreateCustomer = () =>
  useCustomerMutation(async (input: CustomerInput) => customerSchema.parse((await httpClient.post('/v1/customers', input)).data), 'Customer added')

export const useUpdateCustomer = () =>
  useCustomerMutation(async ({ id, version, input }: { id: string; version: number; input: CustomerInput }) =>
    customerSchema.parse((await httpClient.put(`/v1/customers/${id}`, { ...input, version })).data), 'Customer saved'
  )

export const useSetCustomerActive = () =>
  useCustomerMutation(async ({ c, active }: { c: Customer; active: boolean }) =>
    customerSchema.parse((await httpClient.post(`/v1/customers/${c.id}/${active ? 'activate' : 'deactivate'}`, { version: c.version })).data), (i) => (i.active ? 'Customer activated' : 'Customer deactivated, logins locked')
  )

const invitedLoginSchema = z.object({ login: loginSchema, invitation: invitationSchema })

export const useInviteLogin = () =>
  useCustomerMutation(async ({ customerId, ...body }: { customerId: string; fullName: string; email: string; phone: string | null }) =>
    invitedLoginSchema.parse((await httpClient.post(`/v1/customers/${customerId}/logins`, body)).data), 'Portal login invited'
  )

export const useLoginAction = () =>
  useCustomerMutation(async ({ customerId, login, action }: { customerId: string; login: CustomerLogin; action: 'disable' | 'enable' | 'invitation' }) => {
    const { data } = await httpClient.post(`/v1/customers/${customerId}/logins/${login.id}/${action}`, action === 'invitation' ? undefined : { version: login.version })
    return action === 'invitation' ? invitedLoginSchema.parse(data) : { login: loginSchema.parse(data), invitation: null }
  }, (i) => ({ disable: 'Login disabled', enable: 'Login enabled', invitation: 'New invitation link created' })[i.action])
