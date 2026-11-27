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

/** Forgot password: the answer is the same whether or not the account exists (D-072). */
export async function requestPasswordReset(organizationCode: string, email: string) {
  await httpClient.post('/v1/auth/password-reset', { organizationCode, email })
}

export async function confirmPasswordReset(token: string, password: string) {
  await httpClient.post('/v1/auth/password-reset/confirm', { token, password })
}

/** Signed in: returns a fresh session; every other device is signed out. */
export async function changePassword(currentPassword: string, newPassword: string) {
  const { data } = await httpClient.post('/v1/auth/password', { currentPassword, newPassword })
  return authResponseSchema.parse(data)
}

export interface SignupInput {
  organizationName: string
  code: string
  timeZone: string
  fullName: string
  email: string
}

/** Company self-signup (D-073). The setup link goes only to the email address. */
export async function signup(input: SignupInput) {
  const { data } = await httpClient.post('/v1/signup', input)
  return data as { code: string; message: string }
}

export async function codeAvailable(code: string) {
  const { data } = await httpClient.get('/v1/signup/code-available', { params: { code } })
  return data as { code: string; available: boolean }
}
