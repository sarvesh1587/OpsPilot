import { Link } from 'react-router'
import { useOperations, useReceivables } from '@/features/reports/api/reports'
import { Stat } from '@/features/reports/components/ReportsPage'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { formatMoney } from '@/shared/money'
import { todayIn } from '@/shared/time'

/** Office home: a few live numbers for this month, straight from the reports API. */
export function OfficeSnapshot() {
  const today = todayIn(useTimeZone())
  const { data: ops } = useOperations(`${today.slice(0, 8)}01`, today)
  const { data: recv } = useReceivables()
  if (!ops) return null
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
    </section>
  )
}
