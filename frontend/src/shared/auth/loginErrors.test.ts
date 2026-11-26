import { AxiosError, AxiosHeaders, type InternalAxiosRequestConfig } from 'axios'
import { describe, expect, it, vi } from 'vitest'
import { loginErrorMessage } from '@/shared/auth/loginErrors'

function httpError(status: number, headers: Record<string, string> = {}, data: unknown = {}) {
  const config = { headers: new AxiosHeaders() } as InternalAxiosRequestConfig
  return new AxiosError('x', String(status), config, null, { config, status, statusText: '', headers, data })
}

describe('loginErrorMessage', () => {
  it('turns 429 + Retry-After into minutes, rounded up', () => {
    expect(loginErrorMessage(httpError(429, { 'retry-after': '900' }))).toBe('Too many failed attempts. Try again in 15 minutes.')
    expect(loginErrorMessage(httpError(429, { 'retry-after': '61' }))).toBe('Too many failed attempts. Try again in 2 minutes.')
    expect(loginErrorMessage(httpError(429, { 'retry-after': '5' }))).toBe('Too many failed attempts. Try again in 1 minute.')
  })

  it('uses one neutral sentence for every 401, whatever the server says', () => {
    expect(loginErrorMessage(httpError(401, {}, { code: 'UNAUTHENTICATED', detail: 'anything' }))).toBe(
      'Organization, email or password is not correct.',
    )
  })

  it('reports a network failure', () => {
    expect(loginErrorMessage(new AxiosError('Network Error', 'ERR_NETWORK'))).toBe('Cannot reach the server. Check your connection.')
  })

  it('does not blame the network for a bug on the page', () => {
    vi.spyOn(console, 'error').mockImplementation(() => {})
    expect(loginErrorMessage(new TypeError('x is undefined'))).toMatch(/went wrong on this screen/)
  })
})
