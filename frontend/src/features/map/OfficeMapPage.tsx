import { useState } from 'react'
import { Link } from 'react-router'
import { toProblem } from '@/shared/api/problem'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { formatTime, todayIn } from '@/shared/time'
import { Alert } from '@/shared/ui/forms'
import { StatusBadge } from '@/shared/ui/overlay'
import { LoadingRows } from '@/shared/ui/Skeleton'
import { useDayMap, type Stop, type TechnicianPosition } from './api'
import { MapView, type MapMarker } from './MapView'
import { initials } from './mapUtils'

const pinned = (s: Stop) => s.customer.latitude != null && s.customer.longitude != null

const ago = (iso: string) => {
  const min = Math.max(0, Math.round((Date.now() - new Date(iso).getTime()) / 60_000))
  return min < 1 ? 'just now' : min < 60 ? `${min} min ago` : `${Math.floor(min / 60)} h ${min % 60} min ago`
}

/** Office: the day's jobs at their sites and where technicians are now (D-081). Refreshes every minute. */
export function OfficeMapPage() {
  const tz = useTimeZone()
  const [date, setDate] = useState(todayIn(tz))
  const { data, isPending, isError, error } = useDayMap(date)
  const jobs = data?.jobs ?? []
  const techs = data?.technicians ?? []
  const markers: MapMarker[] = [
    ...jobs.filter(pinned).map((s) => ({
      id: s.workOrderId, lat: s.customer.latitude!, lng: s.customer.longitude!, kind: s.status === 'COMPLETED' ? ('done' as const) : ('job' as const),
      badge: String(jobs.indexOf(s) + 1),
      title: `${jobs.indexOf(s) + 1}. ${formatTime(s.scheduledStart, tz)} ${s.reference} ${s.customer.name}`,
    })),
    ...techs.map((p: TechnicianPosition) => ({
      id: `tech-${p.id}`, lat: p.latitude, lng: p.longitude, kind: 'tech' as const, badge: initials(p.name),
      title: `${p.name}, ${ago(p.recordedAt)}`,
    })),
  ]
  const unpinned = jobs.filter((s) => !pinned(s))

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">Map</h1>
          <p className="text-sm text-fg-2">Scheduled jobs at their sites, and technicians who share their location. Updates every minute.</p>
        </div>
        <label className="flex flex-col gap-1 text-sm font-medium">
          Day
          <input type="date" value={date} onChange={(e) => e.target.value && setDate(e.target.value)} className="field" />
        </label>
      </div>
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      <MapView label="Map of the day's jobs and technicians" markers={markers} className="h-[26rem]" />
      <p className="flex flex-wrap gap-4 text-xs text-fg-2" aria-hidden>
        <span className="flex items-center gap-1.5"><span className="op-marker !h-4 !w-4 !border" /> job</span>
        <span className="flex items-center gap-1.5"><span className="op-marker op-marker-done !h-4 !w-4 !border" /> completed</span>
        <span className="flex items-center gap-1.5"><span className="op-marker op-marker-tech !h-4 !w-4 !border" /> technician</span>
      </p>
      {isPending && <LoadingRows />}
      <div className="grid gap-4 lg:grid-cols-[2fr_1fr]">
        <section className="space-y-2">
          <h2 className="text-lg font-semibold">Jobs ({jobs.length})</h2>
          {data && jobs.length === 0 && <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-6 py-8 text-center text-fg-2">Nothing scheduled on this day.</p>}
          <ol className="divide-y divide-line rounded-lg border border-line bg-surface text-sm empty:hidden">
            {jobs.map((s, i) => (
              <li key={s.workOrderId} className="flex flex-wrap items-center gap-x-3 gap-y-1 px-4 py-3">
                <span className="w-6 font-bold text-fg-2">{i + 1}</span>
                <span className="w-24 font-semibold">{formatTime(s.scheduledStart, tz)}–{formatTime(s.scheduledEnd, tz)}</span>
                <span className="min-w-0 flex-1">
                  <Link to={`/app/work-orders/${s.workOrderId}`} className="font-medium text-primary hover:underline">{s.reference} · {s.title}</Link>
                  <span className="block text-fg-2">
                    {s.customer.name} · {s.technicians.length ? s.technicians.map((x) => x.name).join(', ') : 'nobody assigned'}
                  </span>
                </span>
                <StatusBadge status={s.status} />
              </li>
            ))}
          </ol>
          {unpinned.length > 0 && (
            <Alert tone="info">
              {unpinned.length === 1 ? '1 site is' : `${unpinned.length} sites are`} not on the map yet:{' '}
              {unpinned.map((s, i) => (
                <span key={s.workOrderId}>{i > 0 && ', '}<Link to={`/app/customers/${s.customer.id}`} className="font-semibold underline">{s.customer.name}</Link></span>
              ))}. Open the customer and pin the site.
            </Alert>
          )}
        </section>
        <section className="space-y-2">
          <h2 className="text-lg font-semibold">Technicians on the map ({techs.length})</h2>
          {data && techs.length === 0 && <p className="text-sm text-fg-2">No technician is sharing a location right now. They can switch it on from their phone's Route page.</p>}
          <ul className="space-y-2 text-sm">
            {techs.map((p) => (
              <li key={p.id} className="flex items-center gap-2 rounded-lg border border-line bg-surface px-3 py-2">
                <span className="op-marker op-marker-tech" aria-hidden>{initials(p.name)}</span>
                <span className="min-w-0 flex-1">
                  <span className="block font-medium">{p.name}</span>
                  <span className="block text-fg-2">{ago(p.recordedAt)}{p.accuracyMeters != null && ` · within ${p.accuracyMeters} m`}</span>
                </span>
              </li>
            ))}
          </ul>
        </section>
      </div>
    </div>
  )
}
