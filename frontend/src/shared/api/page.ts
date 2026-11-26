import { z } from 'zod'

/** The backend's paged list shape (API conventions, section 1). */
export function pageSchema<T extends z.ZodType>(item: T) {
  return z.object({
    content: z.array(item),
    page: z.object({ number: z.number(), size: z.number(), totalElements: z.number(), totalPages: z.number() }),
  })
}
export type Page<T> = { content: T[]; page: { number: number; size: number; totalElements: number; totalPages: number } }

export const invitationSchema = z.object({ setupUrl: z.string(), expiresAt: z.string() })
export type Invitation = z.infer<typeof invitationSchema>
