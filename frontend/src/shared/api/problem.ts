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
  if (!isAxiosError(error)) {
    // Not an HTTP failure: a bug or a response that didn't match its schema. Say so instead of blaming the network.
    console.error(error)
    return { status: 0, code: 'CLIENT_ERROR', detail: 'Something went wrong on this screen. Reload the page and try again.', fieldErrors: [], retryAfterSeconds: null }
  }
  return {
    status: 0,
    code: 'NETWORK_ERROR',
    detail: 'Cannot reach the server. Check your connection.',
    fieldErrors: [],
    retryAfterSeconds: null,
  }
}

/** A sentence for a person, for errors of forms and actions. */
export function actionErrorMessage(error: unknown): string {
  const p = toProblem(error)
  if (p.status === 409 && p.code === 'CONFLICT' && /modified|version|changed/i.test(p.detail)) {
    return 'Someone else changed this in the meantime. Close and open it again to see the latest version.'
  }
  if (p.status === 403) return 'You are not allowed to do this.'
  if (p.status === 404) return 'This item no longer exists.'
  if (p.code === 'VALIDATION_FAILED' && p.fieldErrors.length > 0) {
    return p.fieldErrors.map((e) => `${e.field}: ${e.message}`).join('; ')
  }
  // 409 duplicates and 422 business rules carry a message written for people (e.g. "keep at least one active admin")
  return p.detail
}
