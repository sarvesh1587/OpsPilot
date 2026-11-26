import axios, { AxiosError, type AxiosAdapter, type InternalAxiosRequestConfig } from 'axios'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { httpClient } from '@/shared/api/httpClient'
import { tokenStore } from '@/shared/auth/tokenStore'

const user = { id: 'u1', fullName: 'Ravi Kumar', email: 'ravi@coolair.in', role: 'MANAGER', tenant: null }

function reply(config: InternalAxiosRequestConfig, status: number, data: unknown = {}) {
  const response = { config, status, statusText: String(status), headers: {}, data }
  if (status >= 400) {
    return Promise.reject(new AxiosError('fail', String(status), config, null, response))
  }
  return Promise.resolve(response)
}

/** A fake server: /v1/auth/refresh issues "new-token"; other calls accept only "new-token". */
function fakeServer(refreshWorks = true) {
  const calls: string[] = []
  const adapter: AxiosAdapter = async (config) => {
    calls.push(`${config.url} ${config.headers?.Authorization ?? ''}`.trim())
    if (config.url === '/v1/auth/refresh') {
      await new Promise((r) => setTimeout(r, 10)) // slow enough that concurrent 401s overlap
      return refreshWorks
        ? reply(config, 200, { accessToken: 'new-token', tokenType: 'Bearer', expiresIn: 900, user })
        : reply(config, 401)
    }
    return config.headers?.Authorization === 'Bearer new-token' ? reply(config, 200, { ok: true }) : reply(config, 401)
  }
  return { calls, adapter }
}

describe('httpClient session handling', () => {
  let originalAdapter: unknown
  beforeEach(() => {
    originalAdapter = axios.defaults.adapter
    tokenStore.set('expired-token')
  })
  afterEach(() => {
    axios.defaults.adapter = originalAdapter as AxiosAdapter
    httpClient.defaults.adapter = originalAdapter as AxiosAdapter
    tokenStore.set(null)
  })

  it('sends the access token and, on 401, refreshes ONCE for many parallel requests, then retries each', async () => {
    const server = fakeServer()
    axios.defaults.adapter = server.adapter
    httpClient.defaults.adapter = server.adapter

    const results = await Promise.all([
      httpClient.get('/v1/a'),
      httpClient.get('/v1/b'),
      httpClient.get('/v1/c'),
    ])

    expect(results.map((r) => r.status)).toEqual([200, 200, 200])
    expect(server.calls.filter((c) => c.startsWith('/v1/auth/refresh'))).toHaveLength(1)
    expect(server.calls).toContain('/v1/a Bearer expired-token')
    expect(server.calls).toContain('/v1/a Bearer new-token')
    expect(tokenStore.get()).toBe('new-token')
  })

  it('ends the session when the refresh token is also rejected', async () => {
    const server = fakeServer(false)
    axios.defaults.adapter = server.adapter
    httpClient.defaults.adapter = server.adapter
    const expired = vi.fn()
    const stop = tokenStore.onSessionExpired(expired)

    await expect(httpClient.get('/v1/a')).rejects.toMatchObject({ response: { status: 401 } })

    expect(expired).toHaveBeenCalledOnce()
    expect(tokenStore.get()).toBeNull()
    stop()
  })

  it('does not try to refresh when the login call itself fails', async () => {
    const server = fakeServer()
    axios.defaults.adapter = server.adapter
    httpClient.defaults.adapter = server.adapter

    await expect(httpClient.post('/v1/auth/login', {})).rejects.toMatchObject({ response: { status: 401 } })

    expect(server.calls.some((c) => c.startsWith('/v1/auth/refresh'))).toBe(false)
  })
})
