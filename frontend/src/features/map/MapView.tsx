import { lazy, Suspense } from 'react'

export interface MapMarker {
  id: string
  lat: number
  lng: number
  /** Shown on hover/tap and read by screen readers */
  title: string
  kind: 'job' | 'done' | 'tech' | 'pin'
  /** Short text inside the marker: stop number or initials */
  badge?: string
}

export interface MapViewProps {
  markers: MapMarker[]
  label: string
  /** Click/tap on the map picks a point (site pin) */
  onPick?: (lat: number, lng: number) => void
  focus?: { lat: number; lng: number } | null
  className?: string
}

// Leaflet (about 150 KB) loads only on screens that show a map.
const LeafletMap = lazy(() => import('./LeafletMap'))

export function MapView(props: MapViewProps) {
  return (
    <Suspense fallback={<div className={`w-full animate-pulse rounded-lg bg-surface-2 ${props.className ?? 'h-80'}`} />}>
      <LeafletMap {...props} />
    </Suspense>
  )
}
