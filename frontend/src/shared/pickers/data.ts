import { useQuery } from '@tanstack/react-query'
import { z } from 'zod'
import { httpClient } from '@/shared/api/httpClient'
import { pageSchema } from '@/shared/api/page'

export const priorities = ['LOW', 'MEDIUM', 'HIGH', 'URGENT'] as const
export type Priority = (typeof priorities)[number]
export const priorityOptions = priorities.map((p) => ({ value: p, label: p.charAt(0) + p.slice(1).toLowerCase() }))

/** Active technicians, by name (first 100 — a small field team). */
export function useActiveTechnicians() {
  return useQuery({
    queryKey: ['employees', 'technicians'],
    queryFn: async () =>
      pageSchema(z.object({ id: z.string(), fullName: z.string() })).parse(
        (await httpClient.get('/v1/users', { params: { role: 'TECHNICIAN', status: 'ACTIVE', size: 100, sort: 'fullName,asc' } })).data,
      ).content,
  })
}
