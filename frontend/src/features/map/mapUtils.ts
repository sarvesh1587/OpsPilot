/** Small map helpers (D-081), kept apart from the components. */
export const initials = (name: string) => name.split(/\s+/).filter(Boolean).slice(0, 2).map((w) => w[0]!.toUpperCase()).join('')

/** "18.92, 72.83" (as copied from Google Maps) -> numbers, or null when it isn't a valid point. */
export function parsePoint(text: string): { lat: number; lng: number } | null {
  const m = text.trim().match(/^(-?\d{1,2}(?:\.\d+)?)\s*[,\s]\s*(-?\d{1,3}(?:\.\d+)?)$/)
  if (!m) return null
  const lat = Number(m[1])
  const lng = Number(m[2])
  return Math.abs(lat) <= 90 && Math.abs(lng) <= 180 ? { lat: Math.round(lat * 1e6) / 1e6, lng: Math.round(lng * 1e6) / 1e6 } : null
}

/** Google Maps directions (opens the Maps app on a phone). Destination by pin, else by address text. */
export function directionsUrl(to: { lat?: number | null; lng?: number | null; address?: string | null }, via: string[] = []) {
  const dest = to.lat != null && to.lng != null ? `${to.lat},${to.lng}` : (to.address ?? '')
  const params = new URLSearchParams({ api: '1', destination: dest, travelmode: 'driving' })
  if (via.length) params.set('waypoints', via.join('|'))
  return `https://www.google.com/maps/dir/?${params.toString()}`
}
