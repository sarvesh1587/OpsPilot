import type { SuccessMessage } from '@/shared/ui/toast'
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { httpClient } from '@/shared/api/httpClient'
import { invitationSchema, pageSchema } from '@/shared/api/page'

export const employeeRoles = ['ADMIN', 'MANAGER', 'TECHNICIAN'] as const
export type EmployeeRole = (typeof employeeRoles)[number]

export const employeeSchema = z.object({
  id: z.string(),
  fullName: z.string(),
  email: z.string(),
  phone: z.string().nullish(),
  role: z.enum(employeeRoles),
  status: z.enum(['INVITED', 'ACTIVE', 'DISABLED']),
  lastLoginAt: z.string().nullish(),
  createdAt: z.string(),
  version: z.number(),
})
export type Employee = z.infer<typeof employeeSchema>

export interface EmployeeFilter {
  role: string
  status: string
  page: number
}

const keys = {
  all: ['employees'] as const,
  list: (f: EmployeeFilter) => ['employees', 'list', f] as const,
}

export function useEmployees(f: EmployeeFilter) {
  return useQuery({
    queryKey: keys.list(f),
    queryFn: async () => {
      const params = { page: f.page, size: 20, sort: 'fullName,asc', role: f.role || undefined, status: f.status || undefined }
      return pageSchema(employeeSchema).parse((await httpClient.get('/v1/users', { params })).data)
    },
    placeholderData: keepPreviousData,
  })
}

/** All employee mutations refresh every employee list afterwards. */
function useEmployeeMutation<TInput, TResult>(fn: (input: TInput) => Promise<TResult>, success?: SuccessMessage<TInput>) {
  const qc = useQueryClient()
  return useMutation({ meta: { success }, mutationFn: fn, onSuccess: () => qc.invalidateQueries({ queryKey: keys.all }) })
}

export interface InviteInput {
  fullName: string
  email: string
  phone: string | null
  role: EmployeeRole
}

const invitedSchema = z.object({ employee: employeeSchema, invitation: invitationSchema })

export const useInviteEmployee = () =>
  useEmployeeMutation(async (input: InviteInput) => invitedSchema.parse((await httpClient.post('/v1/users', input)).data), 'Invitation created')

export const useUpdateEmployee = () =>
  useEmployeeMutation(async ({ id, ...body }: { id: string; fullName: string; phone: string | null; role: EmployeeRole; version: number }) =>
    employeeSchema.parse((await httpClient.put(`/v1/users/${id}`, body)).data), 'Employee saved'
  )

export const useSetEmployeeEnabled = () =>
  useEmployeeMutation(async ({ e, enabled }: { e: Employee; enabled: boolean }) =>
    employeeSchema.parse((await httpClient.post(`/v1/users/${e.id}/${enabled ? 'enable' : 'disable'}`, { version: e.version })).data), (i) => (i.enabled ? 'Employee enabled' : 'Employee disabled, sessions ended')
  )

export const useResendInvitation = () =>
  useEmployeeMutation(async (e: Employee) => invitedSchema.parse((await httpClient.post(`/v1/users/${e.id}/invitation`)).data), 'New invitation link created')
