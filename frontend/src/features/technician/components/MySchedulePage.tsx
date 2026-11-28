import { Link } from 'react-router'
import { useMySchedule } from '@/features/technician/api/technician'
import { toProblem } from '@/shared/api/problem'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { addDays, formatDay, formatTime, todayIn, utcToZonedLocal, zonedToUtcIso } from '@/shared/time'
import { Alert } from '@/shared/ui/forms'
import { StatusBadge } from '@/shared/ui/overlay'
import { LoadingRows } from '@/shared/ui/Skeleton'
import { useT } from '@/shared/i18n/i18n'

const DAYS = 14

/** The technician's next two weeks as a simple day-by-day list (fits a phone better than a grid). */
export function MySchedulePage() {
  const t = useT()
  const tz = useTimeZone()
  const today = todayIn(tz)
  const { data, isPending, isError, error } = useMySchedule(zonedToUtcIso(`${today}T00:00`, tz), zonedToUtcIso(`${addDays(today, DAYS)}T00:00`, tz))
  const days = Array.from({ length: DAYS }, (_, i) => addDays(today, i))
  const on = (day: string) => (data ?? []).filter((e) => utcToZonedLocal(e.start, tz).slice(0, 10) === day)

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-2xl font-bold">{t('My schedule')}</h1>
        <p className="text-sm text-fg-2">{t('Next two weeks · times in {tz}', { tz })}</p>
      </div>
      {isPending && <LoadingRows />}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && data.length === 0 && <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-6 py-10 text-center text-fg-2">{t('No visits planned.')}</p>}
      {data && data.length > 0 && (
        <ol className="space-y-4">
          {days.filter((d) => on(d).length > 0).map((d) => (
            <li key={d}>
              <h2 className="mb-1 text-sm font-semibold text-fg-2">{d === today ? `${t('Today')} · ${formatDay(d)}` : formatDay(d)}</h2>
              <ul className="space-y-2">
                {on(d).map((e) => (
                  <li key={e.workOrderId}>
                    <Link to={`/app/technician/jobs/${e.workOrderId}`} className="flex gap-3 rounded-lg border border-line bg-surface p-3 hover:bg-surface-2">
                      <span className="w-20 shrink-0 text-sm font-semibold">
                        {formatTime(e.start, tz)}
                        <span className="block font-normal text-fg-2">{formatTime(e.end, tz)}</span>
                      </span>
                      <span className="min-w-0 flex-1">
                        <span className="block font-medium">{e.title}</span>
                        <span className="block text-sm text-fg-2">{e.customer.name}</span>
                      </span>
                      <StatusBadge status={e.status} />
                    </Link>
                  </li>
                ))}
              </ul>
            </li>
          ))}
        </ol>
      )}
    </div>
  )
}
