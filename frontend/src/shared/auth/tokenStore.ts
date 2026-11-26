/**
 * Where the access token lives: a plain variable in memory (D-054).
 * Not localStorage: any injected script (XSS) can read localStorage, but not a module variable that is gone on reload.
 * After a reload we get a new access token from the HttpOnly refresh cookie instead.
 */
let accessToken: string | null = null
const listeners = new Set<() => void>()

export const tokenStore = {
  get: () => accessToken,
  set(token: string | null) {
    accessToken = token
  },
  /** Called when the session is definitely over (refresh failed): the AuthProvider listens and shows the login page. */
  onSessionExpired(listener: () => void) {
    listeners.add(listener)
    return () => {
      listeners.delete(listener)
    }
  },
  expire() {
    accessToken = null
    listeners.forEach((l) => l())
  },
}
