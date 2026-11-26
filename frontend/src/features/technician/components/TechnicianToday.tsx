import { Link } from 'react-router'
import { useMyJobs, useMySchedule } from '@/features/technician/api/technician'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { addDays, formatTime, todayIn, zonedToUtcIso } from '@/shared/time'

/** Technician home: what needs an answer, and today's visits. */
export function TechnicianToday() {
  const tz = useTimeZone()
  const today = todayIn(tz)
  const { data: visits } = useMySchedule(zonedToUtcIso(`${today}T00:00`, tz), zonedToUtcIso(`${addDays(today, 1)}T00:00`, tz))
  const { data: open } = useMyJobs('OPEN', 0)
  const waiting = open?.content.filter((j) => j.myAssignment === 'PENDING') ?? []

  return (
    <>
      {waiting.length > 0 && (
        <Link to="/app/technician/jobs" className="block rounded-lg border border-amber-300 bg-amber-50 p-4 font-medium text-amber-900">
          {waiting.length === 1 ? '1 new job needs' : `${waiting.length} new jobs need`} your answer →
        </Link>
      )}
      <section className="rounded-lg border border-slate-200 bg-white p-5">
        <div className="mb-3 flex items-center justify-between">
          <h2 className="font-semibold">Today's visits</h2>
          <Link to="/app/technician/schedule" className="text-sm text-blue-600 hover:underline">
            My schedule
          </Link>
        </div>
        {visits && visits.length === 0 && <p className="text-sm text-slate-500">No visits today.</p>}
        <ul className="space-y-2">
          {visits?.map((v) => (
            <li key={v.workOrderId}>
              <Link to={`/app/technician/jobs/${v.workOrderId}`} className="flex gap-3 text-sm hover:underline">
                <span className="w-24 shrink-0 font-semibold">
                  {formatTime(v.start, tz)}–{formatTime(v.end, tz)}
                </span>
                <span>
                  {v.title} · <span className="text-slate-500">{v.customer.name}</span>
                </span>
              </Link>
            </li>
          ))}
        </ul>
      </section>
    </>
  )
}
