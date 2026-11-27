import { ChevronLeft, ChevronRight } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router'
import { useCalendar, type CalendarEntry } from '@/features/work-orders/api/workOrders'
import { toProblem } from '@/shared/api/problem'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { useActiveTechnicians } from '@/shared/pickers/data'
import { addDays, formatDay, formatTime, mondayOf, todayIn, utcToZonedLocal, zonedToUtcIso } from '@/shared/time'
import { Alert, Button } from '@/shared/ui/forms'
import { LoadingRows } from '@/shared/ui/Skeleton'

const UNASSIGNED = ''

/**
 * Week board: one row per technician, one column per day, in the organization's time zone.
 * A visit that spans days is shown on each day it touches.
 */
export function SchedulePage() {
  const tz = useTimeZone()
  const today = todayIn(tz)
  const [monday, setMonday] = useState(() => mondayOf(today))
  const days = Array.from({ length: 7 }, (_, i) => addDays(monday, i))
  const fromIso = zonedToUtcIso(`${monday}T00:00`, tz)
  const toIso = zonedToUtcIso(`${addDays(monday, 7)}T00:00`, tz)
  const { data: entries, isPending, isError, error } = useCalendar(fromIso, toIso)
  const { data: techs } = useActiveTechnicians()

  // Rows: every active technician, plus anyone on a job this week (e.g. since deactivated), plus "Nobody assigned".
  const rows = new Map<string, string>((techs ?? []).map((t) => [t.id, t.fullName]))
  entries?.forEach((e) => e.technicians.forEach((t) => rows.has(t.id) || rows.set(t.id, t.name ?? 'Technician')))
  const hasUnassigned = entries?.some((e) => e.technicians.length === 0)
  if (hasUnassigned) rows.set(UNASSIGNED, 'Nobody assigned')

  const cell = (techId: string, day: string) =>
    (entries ?? []).filter((e) => {
      const mine = techId === UNASSIGNED ? e.technicians.length === 0 : e.technicians.some((t) => t.id === techId)
      const startDay = utcToZonedLocal(e.start, tz).slice(0, 10)
      const lastDay = utcToZonedLocal(new Date(new Date(e.end).getTime() - 1).toISOString(), tz).slice(0, 10)
      return mine && startDay <= day && day <= lastDay
    })

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">Schedule</h1>
          <p className="text-sm text-fg-2">
            Week of {formatDay(monday)} · times in {tz}
          </p>
        </div>
        <div className="flex items-center gap-1">
          <Button variant="ghost" aria-label="Previous week" onClick={() => setMonday(addDays(monday, -7))}>
            <ChevronLeft className="h-4 w-4" aria-hidden />
          </Button>
          <Button variant="ghost" onClick={() => setMonday(mondayOf(today))}>
            This week
          </Button>
          <Button variant="ghost" aria-label="Next week" onClick={() => setMonday(addDays(monday, 7))}>
            <ChevronRight className="h-4 w-4" aria-hidden />
          </Button>
        </div>
      </div>
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {isPending && <LoadingRows />}
      {entries && rows.size === 0 && (
        <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-6 py-10 text-center text-fg-2">No technicians and no visits this week.</p>
      )}
      {entries && rows.size > 0 && (
        <div tabIndex={0} className="overflow-x-auto rounded-lg border border-line bg-surface">
          <table className="w-full min-w-[56rem] table-fixed text-sm">
            <thead>
              <tr className="border-b border-line bg-surface-2 text-left">
                <th className="w-36 px-3 py-2 font-semibold">Technician</th>
                {days.map((d) => (
                  <th key={d} className={`px-2 py-2 font-semibold ${d === today ? 'text-primary' : ''}`}>
                    {formatDay(d)}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {[...rows].map(([id, name]) => (
                <tr key={id || 'none'} className="border-b border-line align-top last:border-0">
                  <th scope="row" className={`px-3 py-2 text-left font-medium ${id === UNASSIGNED ? 'text-warning-fg' : ''}`}>
                    {name}
                  </th>
                  {days.map((d) => (
                    <td key={d} className={`space-y-1 px-1 py-1 ${d === today ? 'bg-primary-soft/40' : ''}`}>
                      {cell(id, d).map((e) => (
                        <Visit key={e.workOrderId} e={e} tz={tz} />
                      ))}
                    </td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <p className="text-sm text-fg-2">
        To put a job on the board, open it from <Link to="/app/work-orders" className="text-primary hover:underline">Work orders</Link> and choose Schedule.
      </p>
    </div>
  )
}

const priorityBar: Record<string, string> = { URGENT: 'border-danger', HIGH: 'border-warning', MEDIUM: 'border-info', LOW: 'border-muted' }

function Visit({ e, tz }: { e: CalendarEntry; tz: string }) {
  return (
    <Link
      to={`/app/work-orders/${e.workOrderId}`}
      title={`${e.reference} ${e.title} · ${e.customer.name}`}
      className={`block rounded border-l-4 bg-surface-2 px-2 py-1 hover:bg-surface-2 ${priorityBar[e.priority] ?? ''}`}
    >
      <span className="block text-xs text-fg-2">
        {formatTime(e.start, tz)}–{formatTime(e.end, tz)}
      </span>
      <span className="line-clamp-3 block font-medium hyphens-auto">{e.title}</span>
      <span className="block truncate text-xs text-fg-2">{e.customer.name}</span>
    </Link>
  )
}
