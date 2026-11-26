import axios, { type AxiosRequestConfig } from 'axios'
import { authResponseSchema, type AuthResponse } from '@/shared/auth/types'
import { tokenStore } from '@/shared/auth/tokenStore'

/** The single Axios instance used by every feature. */
export const httpClient = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL ?? '/api',
  timeout: 10_000,
  headers: { 'Content-Type': 'application/json' },
  // send the HttpOnly refresh cookie (only matters if the API is on another origin; same-origin sends it anyway)
  withCredentials: true,
})

httpClient.interceptors.request.use((config) => {
  const token = tokenStore.get()
  if (token) config.headers.set('Authorization', `Bearer ${token}`)
  return config
})

/**
 * Single-flight refresh (D-054). The refresh token ROTATES: using an old one revokes the whole session (D-016).
 * So if five requests get 401 at the same moment (or React StrictMode runs an effect twice), they must all wait
 * for ONE refresh call, never send five.
 */
let refreshInFlight: Promise<AuthResponse> | null = null

export function refreshSession(): Promise<AuthResponse> {
  refreshInFlight ??= axios
    .post('/v1/auth/refresh', null, { baseURL: httpClient.defaults.baseURL, withCredentials: true })
    .then(({ data }) => {
      const parsed = authResponseSchema.parse(data)
      tokenStore.set(parsed.accessToken)
      return parsed
    })
    .finally(() => {
      refreshInFlight = null
    })
  return refreshInFlight
}

const AUTH_PATHS = ['/v1/auth/login', '/v1/auth/refresh', '/v1/auth/logout', '/v1/platform/auth/login']

httpClient.interceptors.response.use(undefined, async (error) => {
  const original = error.config as (AxiosRequestConfig & { _retried?: boolean }) | undefined
  const isAuthCall = AUTH_PATHS.some((p) => original?.url?.startsWith(p))

  // 401 on a normal call = access token expired (15 min). Refresh once, then repeat the request once.
  if (error.response?.status === 401 && original && !original._retried && !isAuthCall && tokenStore.get()) {
    original._retried = true
    try {
      await refreshSession()
    } catch {
      tokenStore.expire() // refresh token also gone/expired: back to the login page
      throw error
    }
    return httpClient(original)
  }
  throw error
})
