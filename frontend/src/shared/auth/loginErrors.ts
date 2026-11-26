import { toProblem } from '@/shared/api/problem'

/** Turns the backend's error into a sentence for a person. Switches on status/code, never on the server's text. */
export function loginErrorMessage(error: unknown): string {
  const p = toProblem(error)
  if (p.status === 429) {
    const minutes = Math.max(1, Math.ceil((p.retryAfterSeconds ?? 900) / 60))
    return `Too many failed attempts. Try again in ${minutes} minute${minutes === 1 ? '' : 's'}.`
  }
  if (p.status === 401) return 'Organization, email or password is not correct.'
  if (p.status === 400) return 'Please check the fields and try again.'
  return p.detail
}
