import { Navigation, Phone } from 'lucide-react'
import { Link } from 'react-router'
import { toProblem } from '@/shared/api/problem'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { useT } from '@/shared/i18n/i18n'
import { formatTime, todayIn } from '@/shared/time'
import { Alert } from '@/shared/ui/forms'
import { StatusBadge } from '@/shared/ui/overlay'
import { LoadingRows } from '@/shared/ui/Skeleton'
import { useMyRoute, type Stop } from './api'
import { LocationShare } from './LocationShare'
import { MapView, type MapMarker } from './MapView'
import { directionsUrl } from './mapUtils'

const pinned = (s: Stop) => s.customer.latitude != null && s.customer.longitude != null
const open = (s: Stop) => s.status !== 'COMPLETED'

/** Technician: today's visits in time order, on a map, with directions to each stop and the whole route (D-081). */
export function MyRoutePage() {
  const t = useT()
  const tz = useTimeZone()
  const { data, isPending, isError, error } = useMyRoute(todayIn(tz))
  const stops = data?.stops ?? []
  const markers: MapMarker[] = stops.filter(pinned).map((s) => ({
    id: s.workOrderId, lat: s.customer.latitude!, lng: s.customer.longitude!, kind: open(s) ? 'job' : 'done',
    badge: String(stops.indexOf(s) + 1), title: `${stops.indexOf(s) + 1}. ${formatTime(s.scheduledStart, tz)} ${s.customer.name}`,
  }))
  const ahead = stops.filter(open)
  const point = (s: Stop) => (pinned(s) ? `${s.customer.latitude},${s.customer.longitude}` : (s.customer.address ?? ''))
  const whole = ahead.length > 1
    ? directionsUrl({ lat: ahead.at(-1)!.customer.latitude, lng: ahead.at(-1)!.customer.longitude, address: ahead.at(-1)!.customer.address },
      ahead.slice(0, -1).map(point).filter(Boolean))
    : null

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-2">
        <div>
          <h1 className="text-2xl font-bold">{t("Today's route")}</h1>
          <p className="text-sm text-fg-2">{t('Visits in time order · times in {tz}', { tz })}</p>
        </div>
        {whole && (
          <a href={whole} target="_blank" rel="noreferrer" className="inline-flex items-center gap-1.5 rounded-md bg-primary px-3 py-2 text-sm font-semibold text-on-primary hover:bg-primary-hover">
            <Navigation className="h-4 w-4" aria-hidden /> {t('Whole route in Google Maps')}
          </a>
        )}
      </div>
      <LocationShare />
      {isPending && <LoadingRows />}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && stops.length === 0 && <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-6 py-10 text-center text-fg-2">{t('No visits today.')}</p>}
      {markers.length > 0 && <MapView label={t("Map of today's visits")} markers={markers} className="h-64 md:h-80" />}
      <ol className="space-y-3">
        {stops.map((s, i) => (
          <li key={s.workOrderId} className="flex gap-3 rounded-lg border border-line bg-surface p-4">
            <span aria-hidden className={`flex h-7 w-7 shrink-0 items-center justify-center rounded-full text-xs font-bold text-on-primary ${open(s) ? 'bg-primary' : 'bg-success'}`}>{i + 1}</span>
            <div className="min-w-0 flex-1 space-y-1">
              <p className="flex flex-wrap items-center gap-2">
                <span className="font-semibold">{formatTime(s.scheduledStart, tz)}–{formatTime(s.scheduledEnd, tz)}</span>
                <StatusBadge status={s.status} />
              </p>
              <Link to={`/app/technician/jobs/${s.workOrderId}`} className="block font-medium text-primary hover:underline">{s.title}</Link>
              <p className="text-sm">{s.customer.name}</p>
              {s.customer.address && <p className="text-sm text-fg-2">{s.customer.address}</p>}
              {!pinned(s) && <p className="text-xs text-fg-2">{t('No map pin yet: directions use the address.')}</p>}
              <div className="flex flex-wrap gap-3 pt-1 text-sm">
                {(pinned(s) || s.customer.address) && (
                  <a href={directionsUrl({ lat: s.customer.latitude, lng: s.customer.longitude, address: s.customer.address })} target="_blank" rel="noreferrer"
                    className="inline-flex items-center gap-1 font-medium text-primary hover:underline">
                    <Navigation className="h-4 w-4" aria-hidden /> {t('Directions')}
                  </a>
                )}
                {s.customer.phone && (
                  <a href={`tel:${s.customer.phone}`} className="inline-flex items-center gap-1 font-medium text-primary hover:underline">
                    <Phone className="h-4 w-4" aria-hidden /> {t('Call')}
                  </a>
                )}
              </div>
            </div>
          </li>
        ))}
      </ol>
    </div>
  )
}
