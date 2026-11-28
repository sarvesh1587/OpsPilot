import { LocateFixed } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { t } from '@/shared/i18n/i18n'
import { formatTime } from '@/shared/time'
import { Button } from '@/shared/ui/forms'
import { useSendPosition, useSharing, useStopSharing } from './api'

const EVERY_MS = 60_000 // at most one update a minute: enough for the office, kind to the battery

/**
 * "Share my location with the office" (D-081). Works while OpsPilot is open on the phone (a web page can't track in
 * the background). Off by default, one tap to stop; stopping deletes the position on the server.
 */
export function LocationShare() {
  const tz = useTimeZone()
  const { data } = useSharing()
  const send = useSendPosition()
  const stop = useStopSharing()
  const [problem, setProblem] = useState<string | null>(null)
  const last = useRef(0)
  const sharing = data?.sharing === true
  const supported = typeof navigator !== 'undefined' && 'geolocation' in navigator

  const post = (p: GeolocationPosition) => {
    last.current = Date.now()
    send.mutate({ latitude: round(p.coords.latitude), longitude: round(p.coords.longitude), accuracyMeters: Math.round(p.coords.accuracy) })
  }
  const failed = (e: GeolocationPositionError) =>
    setProblem(e.code === e.PERMISSION_DENIED ? t('Location is blocked for OpsPilot. Allow it in the browser settings.') : t('Could not get your location. Try again outside or near a window.'))

  // while sharing, follow the phone's position and send it at most once a minute
  useEffect(() => {
    if (!sharing || !supported) return
    const id = navigator.geolocation.watchPosition(
      (p) => { setProblem(null); if (Date.now() - last.current >= EVERY_MS) post(p) },
      failed,
      { enableHighAccuracy: true, maximumAge: 30_000 },
    )
    return () => navigator.geolocation.clearWatch(id)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [sharing, supported])

  const start = () => {
    setProblem(null)
    navigator.geolocation.getCurrentPosition(post, failed, { enableHighAccuracy: true, timeout: 20_000 })
  }

  return (
    <section className="flex flex-wrap items-center gap-3 rounded-lg border border-line bg-surface p-4 text-sm">
      <LocateFixed className={`h-5 w-5 shrink-0 ${sharing ? 'text-success' : 'text-fg-3'}`} aria-hidden />
      <div className="min-w-0 flex-1">
        <p className="font-medium">{sharing ? t('Sharing your location with the office') : t('Location not shared')}</p>
        <p className="text-fg-2">
          {!supported ? t('This browser cannot share a location.')
            : sharing && data?.recordedAt ? t('Last sent at {time}. Only while OpsPilot is open.', { time: formatTime(data.recordedAt, tz) })
            : t('The office sees where you are on its map, so it can send the nearest technician.')}
        </p>
        {problem && <p role="alert" className="mt-1 text-danger-fg">{problem}</p>}
      </div>
      {supported && (sharing
        ? <Button variant="secondary" loading={stop.isPending} onClick={() => stop.mutate()}>{t('Stop sharing')}</Button>
        : <Button loading={send.isPending} onClick={start}>{t('Share my location')}</Button>)}
    </section>
  )
}

const round = (n: number) => Math.round(n * 1e6) / 1e6
