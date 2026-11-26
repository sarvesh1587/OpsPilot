import { httpClient } from '@/shared/api/httpClient'
import { authResponseSchema, sessionUserSchema } from '@/shared/auth/types'

export interface LoginInput {
  organizationCode: string
  email: string
  password: string
}

export async function login(input: LoginInput) {
  const { data } = await httpClient.post('/v1/auth/login', input)
  return authResponseSchema.parse(data)
}

export async function platformLogin(input: Omit<LoginInput, 'organizationCode'>) {
  const { data } = await httpClient.post('/v1/platform/auth/login', input)
  return authResponseSchema.parse(data)
}

export async function logout() {
  await httpClient.post('/v1/auth/logout')
}

export async function fetchMe() {
  const { data } = await httpClient.get('/v1/auth/me')
  return sessionUserSchema.parse(data)
}

export async function acceptInvitation(token: string, password: string) {
  await httpClient.post('/v1/invitations/accept', { token, password })
}
