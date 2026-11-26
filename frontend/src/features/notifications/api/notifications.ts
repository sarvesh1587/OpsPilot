import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { httpClient } from '@/shared/api/httpClient'

const notificationSchema = z.object({
  id: z.string(),
  type: z.string(),
  title: z.string(),
  body: z.string(),
  link: z.string().nullish(),
  createdAt: z.string(),
  readAt: z.string().nullable(),
})
export type AppNotification = z.infer<typeof notificationSchema>

const pageSchema = z.object({
  content: z.array(notificationSchema),
  page: z.object({ number: z.number(), size: z.number(), totalElements: z.number(), totalPages: z.number() }),
})

const keys = {
  all: ['notifications'] as const,
  unread: ['notifications', 'unread-count'] as const,
  list: (unreadOnly: boolean, page: number) => ['notifications', 'list', { unreadOnly, page }] as const,
}

export function useUnreadCount() {
  return useQuery({
    queryKey: keys.unread,
    queryFn: async () => z.object({ unread: z.number() }).parse((await httpClient.get('/v1/notifications/unread-count')).data).unread,
    refetchInterval: 60_000, // simple polling; push (WebSocket/SSE) is not needed at this size
  })
}

export function useNotifications(unreadOnly: boolean, page: number) {
  return useQuery({
    queryKey: keys.list(unreadOnly, page),
    queryFn: async () =>
      pageSchema.parse((await httpClient.get('/v1/notifications', { params: { unreadOnly, page, size: 20 } })).data),
    placeholderData: keepPreviousData,
  })
}

export function useMarkRead() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (id: string) => httpClient.post(`/v1/notifications/${id}/read`),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.all }),
  })
}

export function useMarkAllRead() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: () => httpClient.post('/v1/notifications/read-all'),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.all }),
  })
}
