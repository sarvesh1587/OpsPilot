import { Link } from 'react-router'
import { useOperations, useReceivables, useRevenue } from '@/features/reports/api/reports'
import { ColumnChart } from '@/shared/ui/charts'
import { Stat } from '@/features/reports/components/ReportsPage'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { formatMoney } from '@/shared/money'
import { todayIn } from '@/shared/time'

/** Office home: a few live numbers for this month, straight from the reports API. */
export function OfficeSnapshot() {
  const today = todayIn(useTimeZone())
  const { data: ops } = useOperations(`${today.slice(0, 8)}01`, today)
  const { data: recv } = useReceivables()
  // last six calendar months including this one, in the organization's time zone
  const months = Array.from({ length: 6 }, (_, i) => {
    const d = new Date(Date.UTC(Number(today.slice(0, 4)), Number(today.slice(5, 7)) - 1 - (5 - i), 1))
    return d.toISOString().slice(0, 7)
  })
  const { data: revenue } = useRevenue(`${months[0]}-01`, today)
  if (!ops) return null
  const cur = revenue?.currencies[0]
  // a month missing from the report had no invoices and no payments: show it as zero rather than skip it
  const byMonth = new Map(cur?.months.map((m) => [m.month, m]) ?? [])
  const owed = recv?.currencies[0]
  return (
    <section className="space-y-2">
      <div className="flex items-center justify-between">
        <h2 className="font-semibold">This month</h2>
        <Link to="/app/reports" className="text-sm text-primary hover:underline">All reports</Link>
      </div>
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
        <Link to="/app/service-requests"><Stat label="New requests" value={ops.serviceRequests.received} hint="received this month" /></Link>
        <Link to="/app/work-orders"><Stat label="Jobs open now" value={ops.workOrders.openNow + ops.workOrders.inProgressNow} hint={`${ops.workOrders.inProgressNow} in progress`} /></Link>
        <Stat label="Jobs completed" value={ops.workOrders.completed} hint="this month" />
        <Link to="/app/invoices"><Stat label="Owed to you" value={owed ? formatMoney(owed.outstanding, owed.currency) : '–'} hint={owed ? `${owed.invoices} open invoice${owed.invoices === 1 ? "" : "s"}` : 'nothing outstanding'} /></Link>
      </div>
      {cur && (
        <div className="rounded-[10px] border border-line bg-surface p-4">
          <ColumnChart title={`Invoiced and collected, last 6 months (${cur.currency})`} height={200}
            categories={months.map((m) => new Date(`${m}-01T00:00:00`).toLocaleString(undefined, { month: 'short' }))}
            format={(n) => new Intl.NumberFormat(undefined, { style: 'currency', currency: cur.currency, notation: 'compact', maximumFractionDigits: 1 }).format(n)}
            series={[
              { name: 'Invoiced', color: 'var(--chart-1)', values: months.map((m) => byMonth.get(m)?.invoiced ?? 0) },
              { name: 'Collected', color: 'var(--chart-2)', values: months.map((m) => byMonth.get(m)?.collected ?? 0) },
            ]} />
        </div>
      )}
    </section>
  )
}
