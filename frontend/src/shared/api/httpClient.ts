import axios from 'axios'

/**
 * The single Axios instance used by every feature.
 * Later this is where we attach the JWT access token and handle 401 -> refresh token.
 */
export const httpClient = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL ?? '/api',
  timeout: 10_000,
  headers: { 'Content-Type': 'application/json' },
})
