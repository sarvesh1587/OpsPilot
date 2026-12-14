import { MapPin } from 'lucide-react'
import { useState } from 'react'
import type { Customer } from '@/features/customers/api/customers'
import { actionErrorMessage } from '@/shared/api/problem'
import { Alert, Button, TextField } from '@/shared/ui/forms'
import { useSetSiteLocation } from './api'
import { MapView } from './MapView'
import { addressLine, directionsUrl, findAddress, parsePoint } from './mapUtils'

/**
 * The customer's site on a map (D-081). The office taps the map, pastes "lat, lng" copied from Google Maps, or presses
 * "Find address on map". Only that button sends the address text to OpenStreetMap's search; nothing is looked up by itself.
 */
export function SitePinCard({ customer: c }: { customer: Customer }) {
  const save = useSetSiteLocation()
  const saved = c.latitude != null && c.longitude != null ? { lat: c.latitude, lng: c.longitude } : null
  const [draft, setDraft] = useState<{ lat: number; lng: number } | null>(null)
  const [text, setText] = useState('')
  const point = draft ?? saved
  const typed = text.trim() ? parsePoint(text) : null
  const address = addressLine(c)
  const [finding, setFinding] = useState(false)
  const [found, setFound] = useState<string | null>(null)

  const lookUp = async () => {
    setFinding(true)
    setFound(null)
    try {
      const hit = await findAddress(c)
      if (!hit) setFound('This address is not on the map. Tap the map at the site instead.')
      else {
        setDraft({ lat: hit.lat, lng: hit.lng })
        setFound(hit.exact ? 'Found. Check the pin, tap the map to move it, then Save pin.' : 'Only the area was found. Tap the map at the exact site, then Save pin.')
      }
    } catch {
      setFound('Map search is not reachable right now. Tap the map at the site instead.')
    } finally {
      setFinding(false)
    }
  }

  const store = (p: { lat: number; lng: number } | null) =>
    save.mutate(
      { id: c.id, latitude: p?.lat ?? null, longitude: p?.lng ?? null, version: c.version },
      { onSuccess: () => { setDraft(null); setText(''); setFound(null) } },
    )

  return (
    <section className="space-y-3 rounded-lg border border-line bg-surface p-5 text-sm">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="flex items-center gap-2 text-lg font-semibold"><MapPin className="h-5 w-5 text-primary" aria-hidden /> Site location</h2>
        {saved && !draft && (
          <a href={directionsUrl(saved)} target="_blank" rel="noreferrer" className="text-primary hover:underline">Directions in Google Maps</a>
        )}
      </div>
      <p className="text-fg-2">
        {saved ? `Pinned at ${saved.lat}, ${saved.lng}.` : 'Not pinned yet.'} Tap the map at the site, or paste a point
        copied from Google Maps. Technicians use it for directions and the office map.
      </p>
      {address && (
        <div className="flex flex-wrap items-center gap-2">
          <Button variant="secondary" loading={finding} onClick={() => void lookUp()}>Find address on map</Button>
          <span className="text-fg-2">{address}</span>
        </div>
      )}
      {found && <Alert tone="info">{found}</Alert>}
      {save.isError && <Alert tone="error">{actionErrorMessage(save.error)}</Alert>}
      <MapView
        label={`Map of ${c.name}'s site`}
        markers={point ? [{ id: 'site', lat: point.lat, lng: point.lng, title: draft ? 'New pin (not saved)' : c.name, kind: draft ? 'pin' : 'job' }] : []}
        onPick={(lat, lng) => setDraft({ lat, lng })}
        focus={draft}
        className="h-72"
      />
      <form
        className="flex flex-wrap items-end gap-2"
        onSubmit={(e) => { e.preventDefault(); if (typed) setDraft(typed) }}
      >
        <div className="min-w-48 flex-1">
          <TextField label="Latitude, longitude" name="point" placeholder="18.921984, 72.833015" value={text} onChange={(e) => setText(e.target.value)}
            error={text.trim() && !typed ? 'Write two numbers, like 18.92, 72.83' : undefined} />
        </div>
        <Button type="submit" variant="secondary" disabled={!typed}>Show on map</Button>
      </form>
      <div className="flex flex-wrap gap-2">
        {draft && (
          <>
            <Button loading={save.isPending} onClick={() => store(draft)}>Save pin</Button>
            <Button variant="ghost" onClick={() => setDraft(null)}>Cancel</Button>
          </>
        )}
        {saved && !draft && <Button variant="ghost" className="text-danger-fg" loading={save.isPending} onClick={() => store(null)}>Remove pin</Button>}
      </div>
    </section>
  )
}
