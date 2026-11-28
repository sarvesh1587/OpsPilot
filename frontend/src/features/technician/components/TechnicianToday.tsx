import { Link } from 'react-router'
import { LocationShare } from '@/features/map/LocationShare'
import { useMyJobs, useMySchedule } from '@/features/technician/api/technician'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { addDays, formatTime, todayIn, zonedToUtcIso } from '@/shared/time'
import { useT } from '@/shared/i18n/i18n'

/** Technician home: what needs an answer, and today's visits. */
export function TechnicianToday() {
  const t = useT()
  const tz = useTimeZone()
  const today = todayIn(tz)
  const { data: visits } = useMySchedule(zonedToUtcIso(`${today}T00:00`, tz), zonedToUtcIso(`${addDays(today, 1)}T00:00`, tz))
  const { data: open } = useMyJobs('OPEN', 0)
  const waiting = open?.content.filter((j) => j.myAssignment === 'PENDING') ?? []

  return (
    <>
      {waiting.length > 0 && (
        <Link to="/app/technician/jobs" className="block rounded-lg border border-warning/60 bg-warning-soft p-4 font-medium text-warning-fg">
          {waiting.length === 1 ? t('1 new job needs your answer') : t('{n} new jobs need your answer', { n: waiting.length })} →
        </Link>
      )}
      <LocationShare />
      <section className="rounded-lg border border-line bg-surface p-5">
        <div className="mb-3 flex items-center justify-between">
          <h2 className="font-semibold">{t("Today's visits")}</h2>
          <Link to="/app/technician/route" className="text-sm text-primary hover:underline">
            {t("Today's route")}
          </Link>
        </div>
        {visits && visits.length === 0 && <p className="text-sm text-fg-2">{t('No visits today.')}</p>}
        <ul className="space-y-2">
          {visits?.map((v) => (
            <li key={v.workOrderId}>
              <Link to={`/app/technician/jobs/${v.workOrderId}`} className="flex gap-3 text-sm hover:underline">
                <span className="w-24 shrink-0 font-semibold">
                  {formatTime(v.start, tz)}–{formatTime(v.end, tz)}
                </span>
                <span>
                  {v.title} · <span className="text-fg-2">{v.customer.name}</span>
                </span>
              </Link>
            </li>
          ))}
        </ul>
      </section>
    </>
  )
}
