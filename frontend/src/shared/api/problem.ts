import { isAxiosError } from 'axios'

/** The backend's error body (RFC 9457 + our "code"). Clients switch on code, never on the text. */
export interface ApiProblem {
  status: number
  code: string
  detail: string
  fieldErrors: { field: string; message: string }[]
  /** seconds, from the Retry-After header of a 429 */
  retryAfterSeconds: number | null
}

export function toProblem(error: unknown): ApiProblem {
  if (isAxiosError(error) && error.response) {
    const body = (error.response.data ?? {}) as Partial<{ code: string; detail: string; errors: ApiProblem['fieldErrors'] }>
    const retryAfter = Number(error.response.headers?.['retry-after'])
    return {
      status: error.response.status,
      code: body.code ?? 'UNKNOWN',
      detail: body.detail ?? 'Something went wrong',
      fieldErrors: body.errors ?? [],
      retryAfterSeconds: Number.isFinite(retryAfter) && retryAfter > 0 ? retryAfter : null,
    }
  }
  return {
    status: 0,
    code: 'NETWORK_ERROR',
    detail: 'Cannot reach the server. Check your connection.',
    fieldErrors: [],
    retryAfterSeconds: null,
  }
}
