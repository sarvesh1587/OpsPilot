import { z } from 'zod'

export const roles = ['SUPER_ADMIN', 'ADMIN', 'MANAGER', 'TECHNICIAN', 'CUSTOMER'] as const
export type Role = (typeof roles)[number]

export const sessionUserSchema = z.object({
  id: z.string(),
  fullName: z.string(),
  email: z.string(),
  role: z.enum(roles),
  tenant: z.object({ id: z.string(), code: z.string(), name: z.string(), timeZone: z.string().optional() }).nullable(),
  /** screen language the user chose (D-080) */
  language: z.enum(['en', 'hi']).optional(),
})
export type SessionUser = z.infer<typeof sessionUserSchema>

export const authResponseSchema = z.object({
  accessToken: z.string(),
  tokenType: z.literal('Bearer'),
  expiresIn: z.number(),
  user: sessionUserSchema,
})
export type AuthResponse = z.infer<typeof authResponseSchema>
