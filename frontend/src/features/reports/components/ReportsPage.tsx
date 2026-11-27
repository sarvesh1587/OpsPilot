import { useState, type ReactNode } from 'react'
import { useInventoryReport, useOperations, useReceivables, useRevenue, useTechnicianReport } from '@/features/reports/api/reports'
import { toProblem } from '@/shared/api/problem'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { formatMoney } from '@/shared/money'
import { addDays, todayIn } from '@/shared/time'
import { Alert } from '@/shared/ui/forms'
import { SelectField } from '@/shared/ui/overlay'
import { BarList, ColumnChart } from '@/shared/ui/charts'
import { LoadingRows } from '@/shared/ui/Skeleton'

const monthLabel = (m: string) => new Date(`${m}-01T00:00:00`).toLocaleString(undefined, { month: 'short', year: '2-digit' })
const compactMoney = (currency: string) => (n: number) =>
  new Intl.NumberFormat(undefined, { style: 'currency', currency, notation: 'compact', maximumFractionDigits: 1 }).format(n)

const hours = (h: number | null) => (h == null ? '–' : h > 0 && h * 60 < 1 ? 'under 1 min' : h < 1 ? `${Math.round(h * 60)} min` : `${h.toFixed(1)} h`)

/** Every number comes from the reports API (D-043); this page only lays them out. */
export function ReportsPage() {
  const today = todayIn(useTimeZone())
  const [preset, setPreset] = useState('month')
  const [custom, setCustom] = useState({ from: addDays(today, -29), to: today })
  const range =
    preset === 'month' ? { from: `${today.slice(0, 8)}01`, to: today }
    : preset === '30' ? { from: addDays(today, -29), to: today }
    : preset === 'year' ? { from: `${today.slice(0, 4)}-01-01`, to: today }
    : custom
  const valid = range.from <= range.to

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">Reports</h1>
          <p className="text-sm text-fg-2">{range.from} to {range.to}, days in the organization's time zone.</p>
        </div>
        <div className="flex flex-wrap items-end gap-2">
          <SelectField label="Period" value={preset} onChange={setPreset}
            options={[{ value: 'month', label: 'This month' }, { value: '30', label: 'Last 30 days' }, { value: 'year', label: 'This year' }, { value: 'custom', label: 'Custom' }]} />
          {preset === 'custom' && (
            <>
              <label className="flex flex-col gap-1 text-sm font-medium text-fg">From<input type="date" value={custom.from} max={custom.to} onChange={(e) => setCustom({ ...custom, from: e.target.value })} className="field w-auto px-2 font-normal" /></label>
              <label className="flex flex-col gap-1 text-sm font-medium text-fg">To<input type="date" value={custom.to} min={custom.from} onChange={(e) => setCustom({ ...custom, to: e.target.value })} className="field w-auto px-2 font-normal" /></label>
            </>
          )}
        </div>
      </div>
      {!valid ? <Alert tone="error">"From" must be on or before "To".</Alert> : <Sections from={range.from} to={range.to} />}
    </div>
  )
}

function Sections({ from, to }: { from: string; to: string }) {
  const ops = useOperations(from, to)
  const techs = useTechnicianReport(from, to)
  const revenue = useRevenue(from, to)
  const recv = useReceivables()
  const inv = useInventoryReport(from, to)
  return (
    <>
      <Section title="Operations" q={ops}>
        {ops.data && (
          <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
            <Stat label="Requests received" value={ops.data.serviceRequests.received} hint={`${ops.data.serviceRequests.approved} approved · ${ops.data.serviceRequests.rejected} rejected`} />
            <Stat label="Time to review" value={hours(ops.data.serviceRequests.avgHoursToReview)} hint="average" />
            <Stat label="Jobs created" value={ops.data.workOrders.created} hint={`${ops.data.workOrders.completed} completed in the period`} />
            <Stat label="Jobs open now" value={ops.data.workOrders.openNow + ops.data.workOrders.inProgressNow} hint={`${ops.data.workOrders.inProgressNow} in progress`} />
            <Stat label="Time on site" value={hours(ops.data.workOrders.avgHoursOnSite)} hint="average, start to complete" />
            <Stat label="Created to completed" value={hours(ops.data.workOrders.avgHoursCreatedToCompleted)} hint="average" />
          </div>
        )}
      </Section>

      <Section title="Revenue" q={revenue}>
        {revenue.data && revenue.data.currencies.length === 0 && <Empty>No invoices issued in this period.</Empty>}
        {revenue.data?.currencies.map((c) => (
          <div key={c.currency} className="space-y-3">
            <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
              <Stat label="Invoiced" value={formatMoney(c.invoiced, c.currency)} hint={`${c.invoicesIssued} invoice${c.invoicesIssued === 1 ? "" : "s"}`} />
              <Stat label="of which tax" value={formatMoney(c.tax, c.currency)} />
              <Stat label="Collected" value={formatMoney(c.collected, c.currency)} hint="payments received in the period" />
            </div>
            {c.months.length > 0 && (
              <div className="rounded-[10px] border border-line bg-surface p-4">
                <ColumnChart title={`Invoiced and collected per month (${c.currency})`} categories={c.months.map((m) => monthLabel(m.month))}
                  format={compactMoney(c.currency)}
                  series={[
                    { name: 'Invoiced', color: 'var(--chart-1)', values: c.months.map((m) => m.invoiced) },
                    { name: 'Collected', color: 'var(--chart-2)', values: c.months.map((m) => m.collected) },
                  ]} />
              </div>
            )}
            <TableToggle>
              <Table head={['Month', 'Invoiced', 'Collected']} rows={c.months.map((m) => [m.month, formatMoney(m.invoiced, c.currency), formatMoney(m.collected, c.currency)])} />
            </TableToggle>
          </div>
        ))}
      </Section>

      <Section title="Money owed to you (today)" q={recv}>
        {recv.data && recv.data.currencies.length === 0 && <Empty>Nothing outstanding.</Empty>}
        {recv.data?.currencies.map((c) => (
          <div key={c.currency} className="space-y-3">
          <div className="rounded-[10px] border border-line bg-surface p-4">
            <BarList title={`${formatMoney(c.outstanding, c.currency)} outstanding on ${c.invoices} invoice${c.invoices === 1 ? '' : 's'}, by how late`}
              rows={[['Not due yet', c.notDue], ['1–30 days late', c.days1To30], ['31–60 days late', c.days31To60], ['61–90 days late', c.days61To90], ['Over 90 days late', c.over90]]
                .map(([label, value]) => ({ label: label as string, value: value as number, display: formatMoney(value as number, c.currency) }))} />
          </div>
          <TableToggle><Table
            head={['Currency', 'Invoices', 'Outstanding', 'Not due', '1–30 days late', '31–60', '61–90', 'Over 90']}
            rows={[[c.currency, String(c.invoices), formatMoney(c.outstanding, c.currency), formatMoney(c.notDue, c.currency), formatMoney(c.days1To30, c.currency), formatMoney(c.days31To60, c.currency), formatMoney(c.days61To90, c.currency), formatMoney(c.over90, c.currency)]]} /></TableToggle>
          </div>
        ))}
      </Section>

      <Section title="Technicians" q={techs}>
        {techs.data && techs.data.technicians.length === 0 && <Empty>No technician activity in this period.</Empty>}
        {techs.data && techs.data.technicians.length > 0 && (
          <div className="grid gap-4 lg:grid-cols-2">
          <div className="rounded-[10px] border border-line bg-surface p-4">
            <BarList title="Jobs completed" rows={techs.data.technicians.map((t) => ({ label: t.name, value: t.jobsCompleted, display: String(t.jobsCompleted) }))} />
          </div>
          <Table head={['Technician', 'Jobs completed', 'Avg time on site', 'Declined', 'Active now']}
            rows={techs.data.technicians.map((t) => [t.name + (t.status !== 'ACTIVE' ? ' (disabled)' : ''), String(t.jobsCompleted), hours(t.avgHoursOnSite), String(t.declined), String(t.activeJobsNow)])} />
          </div>
        )}
      </Section>

      <Section title="Inventory" q={inv}>
        {inv.data && (
          <div className="grid gap-4 lg:grid-cols-2">
            <Table head={['Store / van', 'Stock value now']} rows={inv.data.warehouses.map((w) => [`${w.name} (${w.code})`, w.stockValue.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })])} />
            {inv.data.mostUsedParts.length === 0 ? <Empty>No parts used on jobs in this period.</Empty> : (
              <Table head={['Most used part', 'Used', 'Value at current price']}
                rows={inv.data.mostUsedParts.map((p) => [`${p.sku} ${p.name}`, `${p.quantityUsed} ${p.unit}`, p.valueAtCurrentPrice.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })])} />
            )}
          </div>
        )}
      </Section>
    </>
  )
}

function Section({ title, q, children }: { title: string; q: { isPending: boolean; isError: boolean; error: unknown }; children: ReactNode }) {
  return (
    <section className="space-y-3">
      <h2 className="text-lg font-semibold">{title}</h2>
      {q.isPending && <LoadingRows rows={2} />}
      {q.isError && <Alert tone="error">{toProblem(q.error).detail}</Alert>}
      {children}
    </section>
  )
}

export function Stat({ label, value, hint }: { label: string; value: ReactNode; hint?: string }) {
  return (
    <div className="h-full rounded-[10px] border border-line bg-surface p-4 transition-colors hover:border-line-strong">
      <div className="text-xs font-semibold uppercase tracking-wide text-fg-2">{label}</div>
      <div className="mt-1 font-display text-2xl font-bold tabular-nums">{value}</div>
      {hint && <div className="text-xs text-fg-2">{hint}</div>}
    </div>
  )
}

/** Charts first (summary before detail); the exact numbers stay one click away for reading or copying. */
function TableToggle({ children }: { children: ReactNode }) {
  return (
    <details className="group">
      <summary className="cursor-pointer text-sm font-medium text-primary">Show as table</summary>
      <div className="mt-2">{children}</div>
    </details>
  )
}

const Empty = ({ children }: { children: ReactNode }) => <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-4 py-6 text-center text-sm text-fg-2">{children}</p>

function Table({ head, rows }: { head: string[]; rows: string[][] }) {
  return (
    <div tabIndex={0} className="overflow-x-auto rounded-lg border border-line bg-surface">
      <table className="w-full text-sm">
        <thead className="border-b border-line bg-surface-2 text-fg-2">
          <tr>{head.map((h, i) => <th key={h} className={`whitespace-nowrap px-3 py-2 font-medium ${i ? 'text-right' : 'text-left'}`}>{h}</th>)}</tr>
        </thead>
        <tbody className="divide-y divide-line">
          {rows.map((r, i) => <tr key={i}>{r.map((c, j) => <td key={j} className={`whitespace-nowrap px-3 py-2 tabular-nums ${j ? 'text-right' : ''}`}>{c}</td>)}</tr>)}
        </tbody>
      </table>
    </div>
  )
}
