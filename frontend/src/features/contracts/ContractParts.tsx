import { Link } from 'react-router'
import { StatusBadge } from '@/shared/ui/overlay'
import { every, type Contract } from './api'
import { t } from '@/shared/i18n/i18n'

/** Facts about a contract, the same for office and customer. */
export function ContractFacts({ c }: { c: Contract }) {
  return (
    <dl className="grid gap-3 rounded-lg border border-line bg-surface p-5 text-sm sm:grid-cols-2">
      <div><dt className="text-xs font-semibold uppercase text-fg-2">{t('Period')}</dt><dd>{c.startDate} to {c.endDate}</dd></div>
      <div><dt className="text-xs font-semibold uppercase text-fg-2">{t('Visits')}</dt><dd>{every(c.intervalMonths)}</dd></div>
      <div><dt className="text-xs font-semibold uppercase text-fg-2">{t('Next visit due')}</dt><dd>{c.nextVisitDate ?? t('No more visits')}</dd></div>
      <div><dt className="text-xs font-semibold uppercase text-fg-2">{t('Technician')}</dt><dd>{c.technician?.name ?? t('Chosen for each visit')}</dd></div>
      <div className="sm:col-span-2"><dt className="text-xs font-semibold uppercase text-fg-2">{t('Equipment covered')}</dt><dd>{c.assets.length ? c.assets.map((a) => a.name).join(', ') : t('Not listed')}</dd></div>
      {c.notes && <div className="sm:col-span-2"><dt className="text-xs font-semibold uppercase text-fg-2">{t('Each visit covers')}</dt><dd className="whitespace-pre-line">{c.notes}</dd></div>}
    </dl>
  )
}

export function VisitList({ c, linkTo }: { c: Contract; linkTo: (workOrderId: string) => string }) {
  return (
    <section className="space-y-2">
      <h2 className="text-lg font-semibold">{t('Visits')}</h2>
      {c.visits.length === 0 ? (
        <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-4 py-6 text-center text-sm text-fg-2">
          No visit yet.{c.nextVisitDate && ` The first one is due on ${c.nextVisitDate}.`}
        </p>
      ) : (
        <ul className="divide-y divide-line rounded-lg border border-line bg-surface text-sm">
          {c.visits.map((v) => (
            <li key={v.visitNumber}>
              <Link to={linkTo(v.workOrder.id)} className="flex flex-wrap items-center gap-3 px-4 py-2 hover:bg-surface-2">
                <span className="flex-1">Visit {v.visitNumber} · due {v.dueDate}</span>
                <span className="font-mono text-xs text-fg-2">{v.workOrder.name}</span>
                <StatusBadge status={v.workOrderStatus} />
              </Link>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}
