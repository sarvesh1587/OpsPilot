import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import { useEffect, useRef } from 'react'
import type { MapViewProps } from './MapView'

/**
 * OpenStreetMap tiles through Leaflet (D-081). Markers are plain HTML (divIcon), styled with the app's tokens, so they
 * follow light/dark mode and need no image files. The map is an extra: every screen also lists the same places as text.
 * Tile server: VITE_MAP_TILE_URL, default the public OpenStreetMap tiles (fine for a demo; heavy use needs an own
 * or paid tile server, see the OSM tile usage policy).
 */
const TILE_URL = import.meta.env.VITE_MAP_TILE_URL || 'https://tile.openstreetmap.org/{z}/{x}/{y}.png'
const ATTRIBUTION = '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors'
const INDIA: [number, number] = [21.0, 78.0]

const escape = (s: string) => s.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`)

export default function LeafletMap({ markers, onPick, label, className = 'h-80', focus }: MapViewProps) {
  const box = useRef<HTMLDivElement>(null)
  const map = useRef<L.Map | null>(null)
  const layer = useRef<L.LayerGroup | null>(null)
  const pick = useRef(onPick)
  useEffect(() => {
    pick.current = onPick
  }, [onPick])

  useEffect(() => {
    if (!box.current) return
    const m = L.map(box.current, { center: INDIA, zoom: 5, scrollWheelZoom: false })
    L.tileLayer(TILE_URL, { attribution: ATTRIBUTION, maxZoom: 19 }).addTo(m)
    layer.current = L.layerGroup().addTo(m)
    m.on('click', (e: L.LeafletMouseEvent) => pick.current?.(round(e.latlng.lat), round(e.latlng.lng)))
    map.current = m
    return () => {
      m.remove()
      map.current = null
    }
  }, [])

  useEffect(() => {
    const m = map.current
    const g = layer.current
    if (!m || !g) return
    g.clearLayers()
    for (const k of markers) {
      const html = `<span class="op-marker op-marker-${k.kind}">${k.badge ? escape(k.badge) : ''}</span>`
      L.marker([k.lat, k.lng], {
        icon: L.divIcon({ html, className: '', iconSize: [28, 28], iconAnchor: [14, 14] }),
        title: k.title,
        alt: k.title,
        keyboard: true,
      }).bindPopup(escape(k.title)).addTo(g)
    }
    const points = markers.map((k) => [k.lat, k.lng] as [number, number])
    if (focus) m.setView([focus.lat, focus.lng], Math.max(m.getZoom(), 15))
    else if (points.length === 1) m.setView(points[0], 15)
    else if (points.length > 1) m.fitBounds(L.latLngBounds(points), { padding: [32, 32], maxZoom: 15 })
  }, [markers, focus])

  return <div ref={box} role="region" aria-label={label} className={`z-0 w-full overflow-hidden rounded-lg border border-line ${className}`} />
}

const round = (n: number) => Math.round(n * 1e6) / 1e6
