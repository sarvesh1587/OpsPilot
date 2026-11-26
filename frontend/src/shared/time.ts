/**
 * Organization time zone helpers (no date library needed).
 * The backend speaks UTC instants; people think in the organization's local time (API section 11).
 */
const pad = (n: number) => String(n).padStart(2, '0')

function partsIn(instant: Date, timeZone: string) {
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone,
    hourCycle: 'h23',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
  }).formatToParts(instant)
  const get = (t: string) => Number(parts.find((p) => p.type === t)!.value)
  return { y: get('year'), mo: get('month'), d: get('day'), h: get('hour'), mi: get('minute'), s: get('second') }
}

/** How far ahead of UTC the zone is at that instant, in ms (e.g. +5:30 for Asia/Kolkata). */
function offsetMs(instant: Date, timeZone: string): number {
  const p = partsIn(instant, timeZone)
  return Date.UTC(p.y, p.mo - 1, p.d, p.h, p.mi, p.s) - Math.floor(instant.getTime() / 1000) * 1000
}

/** "2026-12-01T10:00" meant in timeZone → UTC ISO string. Checked twice so DST changes land on the right side. */
export function zonedToUtcIso(local: string, timeZone: string): string {
  const [date, time = '00:00'] = local.split('T')
  const [y, mo, d] = date.split('-').map(Number)
  const [h, mi] = time.split(':').map(Number)
  const asUtc = Date.UTC(y, mo - 1, d, h, mi)
  let guess = asUtc - offsetMs(new Date(asUtc), timeZone)
  guess = asUtc - offsetMs(new Date(guess), timeZone)
  return new Date(guess).toISOString()
}

/** UTC ISO → "2026-12-01T10:00" in timeZone (the value an <input type="datetime-local"> wants). */
export function utcToZonedLocal(iso: string, timeZone: string): string {
  const p = partsIn(new Date(iso), timeZone)
  return `${p.y}-${pad(p.mo)}-${pad(p.d)}T${pad(p.h)}:${pad(p.mi)}`
}

/** Today's date "YYYY-MM-DD" in timeZone. */
export function todayIn(timeZone: string, now = new Date()): string {
  return utcToZonedLocal(now.toISOString(), timeZone).slice(0, 10)
}

export function addDays(date: string, days: number): string {
  const [y, m, d] = date.split('-').map(Number)
  const t = new Date(Date.UTC(y, m - 1, d + days))
  return `${t.getUTCFullYear()}-${pad(t.getUTCMonth() + 1)}-${pad(t.getUTCDate())}`
}

/** Monday of the week containing date. */
export function mondayOf(date: string): string {
  const [y, m, d] = date.split('-').map(Number)
  const dow = new Date(Date.UTC(y, m - 1, d)).getUTCDay() // 0 = Sunday
  return addDays(date, dow === 0 ? -6 : 1 - dow)
}

export function formatDateTime(iso: string, timeZone: string): string {
  return new Intl.DateTimeFormat(undefined, { timeZone, dateStyle: 'medium', timeStyle: 'short' }).format(new Date(iso))
}

export function formatTime(iso: string, timeZone: string): string {
  return new Intl.DateTimeFormat(undefined, { timeZone, timeStyle: 'short' }).format(new Date(iso))
}

export function formatDay(date: string): string {
  const [y, m, d] = date.split('-').map(Number)
  return new Intl.DateTimeFormat(undefined, { timeZone: 'UTC', weekday: 'short', day: 'numeric', month: 'short' }).format(
    new Date(Date.UTC(y, m - 1, d)),
  )
}
