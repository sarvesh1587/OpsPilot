import { useQuery } from '@tanstack/react-query'
import { z } from 'zod'
import { httpClient } from '@/shared/api/httpClient'

// Zod schema = runtime check that the backend really sent what TypeScript assumes.
const pingResponseSchema = z.object({
  service: z.string(),
  status: z.string(),
  timestamp: z.string(),
})

export type PingResponse = z.infer<typeof pingResponseSchema>

export async function fetchPing(): Promise<PingResponse> {
  const { data } = await httpClient.get('/v1/system/ping')
  return pingResponseSchema.parse(data)
}

/** TanStack Query hook: handles loading / error / caching for us. */
export function usePing() {
  return useQuery({ queryKey: ['system', 'ping'], queryFn: fetchPing })
}
