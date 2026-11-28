import { ArrowLeft, Printer } from 'lucide-react'
import { buttonClass } from '@/shared/ui/styles'
import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { useMyInvoice, useMyInvoices } from '@/features/portal/api/portal'
import { toProblem } from '@/shared/api/problem'
import { formatMoney } from '@/shared/money'
import { Alert } from '@/shared/ui/forms'
import { Pager, SelectField, StatusBadge } from '@/shared/ui/overlay'
import { InvoiceLines } from '@/features/billing/components/InvoiceLines'
import { LoadingRows, LoadingPage } from '@/shared/ui/Skeleton'
import { billingTabs, PortalTabs } from './PortalTabs'
import { PayOnlineButton } from '@/features/payments/PayOnlineButton'
import { t } from '@/shared/i18n/i18n'

export function PortalInvoicesPage() {
  const [status, setStatus] = useState('')
  const [page, setPage] = useState(0)
  const { data, isPending, isError, error } = useMyInvoices(status, page)
  return (
    <div className="space-y-4">
      <PortalTabs tabs={billingTabs} />
      <h1 className="text-2xl font-bold">{t('Invoices')}</h1>
      <SelectField
        label="Status"
        value={status}
        onChange={(v) => { setStatus(v); setPage(0) }}
        options={[{ value: '', label: t('All') }, { value: 'ISSUED', label: t('To pay') }, { value: 'PARTIALLY_PAID', label: t('Partly paid') }, { value: 'PAID', label: t('Paid') }]}
      />
      {isPending && <LoadingRows />}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && data.content.length === 0 && <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-6 py-10 text-center text-fg-2">{t('No invoices.')}</p>}
      <ul className="divide-y divide-line rounded-lg border border-line bg-surface empty:hidden">
        {data?.content.map((i) => (
          <li key={i.id}>
            <Link to={`/app/portal/invoices/${i.id}`} className="flex flex-wrap items-center gap-x-3 gap-y-1 px-4 py-3 hover:bg-surface-2">
              <span className="min-w-0 flex-1">
                <span className="block font-medium">{i.number}</span>
                <span className="block text-sm text-fg-2">
                  Issued {i.issueDate} · due {i.dueDate}
                  {i.workOrderReference && ` · ${i.workOrderReference}`}
                </span>
              </span>
              <span className="text-right text-sm">
                <span className="block font-semibold">{formatMoney(i.total, i.currency)}</span>
                {i.balanceDue > 0 && <span className="block text-fg-2">{formatMoney(i.balanceDue, i.currency)} open</span>}
              </span>
              {i.overdue ? <StatusBadge status="OVERDUE" /> : <StatusBadge status={i.status} />}
            </Link>
          </li>
        ))}
      </ul>
      {data && <Pager page={page} totalPages={data.page.totalPages} onChange={setPage} />}
    </div>
  )
}

export function PortalInvoicePage() {
  const { id = '' } = useParams()
  const { data: inv, isPending, isError, error } = useMyInvoice(id)
  if (isPending) return <LoadingPage />
  if (isError) return <Alert tone="error">{toProblem(error).status === 404 ? t('Invoice not found.') : toProblem(error).detail}</Alert>
  const m = (n: number) => formatMoney(n, inv.currency)
  return (
    <div className="max-w-3xl space-y-4">
      <Link to="/app/portal/invoices" className="inline-flex items-center gap-1 text-sm text-primary hover:underline">
        <ArrowLeft className="h-4 w-4" aria-hidden /> {t('Invoices')}
      </Link>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">{inv.number}</h1>
          <p className="text-sm text-fg-2">
            Issued {inv.issueDate} · due {inv.dueDate}
            {inv.workOrderReference && ` · for visit ${inv.workOrderReference}`}
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <StatusBadge status={inv.status} /> {inv.overdue && <StatusBadge status="OVERDUE" />}
          <Link to={`/print/portal/invoices/${inv.id}`} className={buttonClass('secondary')}><Printer className="h-4 w-4" aria-hidden /> {t('Print / PDF')}</Link>
        </div>
      </div>
      <InvoiceLines lines={inv.lines} currency={inv.currency} subtotal={inv.subtotal} taxTotal={inv.taxTotal} total={inv.total} />
      <section className="rounded-lg border border-line bg-surface p-4 text-sm">
        <h2 className="mb-2 font-semibold">{t('Payments')}</h2>
        {inv.payments.length === 0 && <p className="text-fg-2">{t('No payments recorded yet.')}</p>}
        <ul className="space-y-1">
          {inv.payments.map((p, i) => (
            <li key={i} className="flex justify-between gap-3">
              <span>
                {p.receivedOn} · {p.method === 'ONLINE' ? t('paid online') : p.method.replace('_', ' ').toLowerCase()} {p.reference && `(${p.reference})`}
              </span>
              <span>{m(p.amount)}</span>
            </li>
          ))}
        </ul>
        <p className="mt-3 flex justify-between border-t border-line pt-2 font-semibold">
          <span>{t('Still to pay')}</span>
          <span>{m(inv.balanceDue)}</span>
        </p>
        {(inv.status === 'ISSUED' || inv.status === 'PARTIALLY_PAID') && (
          <div className="mt-3"><PayOnlineButton invoiceId={inv.id} balanceDue={inv.balanceDue} currency={inv.currency} /></div>
        )}
      </section>
      {inv.notes && <p className="whitespace-pre-line text-sm text-fg-2">{inv.notes}</p>}
    </div>
  )
}
