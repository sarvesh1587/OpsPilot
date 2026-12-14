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

/** The customer's address as one line, most specific part first (empty parts left out). */
export function addressLine(c: { addressLine1?: string | null; addressLine2?: string | null; city?: string | null; state?: string | null; postalCode?: string | null; countryCode?: string | null }) {
  return [c.addressLine1, c.addressLine2, c.city, c.state, c.postalCode, c.countryCode].map((p) => p?.trim()).filter(Boolean).join(', ')
}

/**
 * Looks an address up on OpenStreetMap's public search (Nominatim). Only called when someone in the office presses
 * "Find address on map": then only the address text leaves OpsPilot. Tries the full address, then just the area
 * (city, postcode), because street names are often not on the map. Returns null when nothing is found.
 */
export async function findAddress(c: Parameters<typeof addressLine>[0]): Promise<{ lat: number; lng: number; exact: boolean } | null> {
  const tries = [
    { q: addressLine(c), exact: true },
    { q: addressLine({ city: c.city, state: c.state, postalCode: c.postalCode, countryCode: c.countryCode }), exact: false },
  ].filter((t, i, all) => t.q && all.findIndex((o) => o.q === t.q) === i)
  for (const t of tries) {
    const res = await fetch('https://nominatim.openstreetmap.org/search?' + new URLSearchParams({ format: 'jsonv2', limit: '1', q: t.q }))
    if (!res.ok) throw new Error('map search ' + res.status)
    const hits = (await res.json()) as { lat: string; lon: string }[]
    if (hits[0]) return { lat: Math.round(Number(hits[0].lat) * 1e6) / 1e6, lng: Math.round(Number(hits[0].lon) * 1e6) / 1e6, exact: t.exact }
  }
  return null
}
