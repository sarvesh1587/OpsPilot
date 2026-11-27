import { ArrowLeft, Printer } from 'lucide-react'
import { useEffect } from 'react'
import { Link, useParams } from 'react-router'
import { useInvoice } from '@/features/billing/api/invoices'
import type { Line } from '@/features/billing/api/invoiceSchemas'
import { useCustomer } from '@/features/customers/api/customers'
import { useOrganization, type Organization } from '@/features/organization/api'
import { useMyCustomer, useMyInvoice } from '@/features/portal/api/portal'
import { toProblem } from '@/shared/api/problem'
import { formatMoney } from '@/shared/money'
import { formatDay } from '@/shared/time'
import { Alert } from '@/shared/ui/forms'
import { buttonClass } from '@/shared/ui/styles'

interface Party {
  name: string
  addressLines: string[]
  taxId?: string | null
  email?: string | null
  phone?: string | null
}

interface PrintableInvoice {
  number?: string | null
  status: string
  currency: string
  issueDate?: string | null
  dueDate?: string | null
  workOrderReference?: string | null
  lines: Line[]
  subtotal: number
  taxTotal: number
  total: number
  amountPaid: number
  balanceDue: number
  notes?: string | null
}

const addressOf = (c: { addressLine1?: string | null; addressLine2?: string | null; city?: string | null; state?: string | null; postalCode?: string | null; countryCode?: string | null }) =>
  [c.addressLine1, c.addressLine2, [c.city, c.postalCode].filter(Boolean).join(' '), [c.state, c.countryCode].filter(Boolean).join(', ')].filter((l): l is string => !!l)

/** /print/invoices/:id (office). Same layout as the customer's copy; the browser's "Save as PDF" makes the PDF (D-076). */
export function InvoicePrintPage() {
  const { id = '' } = useParams()
  const invoice = useInvoice(id)
  const customer = useCustomer(invoice.data?.customer.id ?? '')
  const org = useOrganization()
  const error = invoice.error ?? org.error ?? customer.error
  if (error) return <PrintError message={toProblem(error).status === 404 ? 'This invoice does not exist.' : toProblem(error).detail} back={`/app/invoices/${id}`} />
  if (!invoice.data || !org.data || !customer.data) return <PrintLoading />
  const c = customer.data
  return (
    <InvoiceSheet back={`/app/invoices/${id}`} org={org.data}
      invoice={{ ...invoice.data, workOrderReference: invoice.data.workOrder?.name }}
      billTo={{ name: c.name, addressLines: addressOf(c), taxId: c.taxId, email: c.email, phone: c.phone }} />
  )
}

/** /print/portal/invoices/:id (customer login): only their own invoice, through the portal API. */
export function PortalInvoicePrintPage() {
  const { id = '' } = useParams()
  const invoice = useMyInvoice(id)
  const me = useMyCustomer()
  const org = useOrganization()
  const error = invoice.error ?? org.error ?? me.error
  if (error) return <PrintError message={toProblem(error).status === 404 ? 'This invoice does not exist.' : toProblem(error).detail} back={`/app/portal/invoices/${id}`} />
  if (!invoice.data || !org.data || !me.data) return <PrintLoading />
  const c = me.data
  return (
    <InvoiceSheet back={`/app/portal/invoices/${id}`} org={org.data} invoice={invoice.data}
      billTo={{ name: c.name, addressLines: addressOf(c), taxId: c.taxId, email: c.email, phone: c.phone }} />
  )
}

function PrintLoading() {
  return <p className="p-8 text-fg-2" role="status">Preparing invoice…</p>
}

function PrintError({ message, back }: { message: string; back: string }) {
  return (
    <div className="mx-auto max-w-lg space-y-4 p-8">
      <Alert tone="error">{message}</Alert>
      <Link to={back} className="text-primary hover:underline">Back</Link>
    </div>
  )
}

function InvoiceSheet({ org, invoice: inv, billTo, back }: { org: Organization; invoice: PrintableInvoice; billTo: Party; back: string }) {
  const money = (n: number) => formatMoney(n, inv.currency)
  const draft = inv.status === 'DRAFT'
  const title = draft ? 'Draft invoice' : 'Tax invoice'
  useEffect(() => {
    const before = document.title
    // the browser uses the page title as the PDF file name
    document.title = `${org.name} ${inv.number ?? 'draft'}`
    return () => { document.title = before }
  }, [org.name, inv.number])

  return (
    <div className="min-h-dvh bg-surface-2 py-6 print:bg-white print:py-0">
      <style>{'@page { size: A4; margin: 14mm; } @media print { html, body { background: #fff !important; } }'}</style>
      <div className="mx-auto mb-4 flex max-w-[210mm] items-center justify-between gap-3 px-4 print:hidden">
        <Link to={back} className="inline-flex items-center gap-1 text-sm text-primary hover:underline"><ArrowLeft className="h-4 w-4" aria-hidden /> Back</Link>
        <button type="button" onClick={() => window.print()} className={buttonClass('primary')}>
          <Printer className="h-4 w-4" aria-hidden /> Print or save as PDF
        </button>
      </div>

      <article className="relative mx-auto max-w-[210mm] overflow-hidden bg-white p-[14mm] text-[13px] leading-relaxed text-[#111] shadow-md print:max-w-none print:p-0 print:shadow-none">
        {(draft || inv.status === 'VOID') && (
          <p aria-hidden className="pointer-events-none absolute inset-0 grid place-items-center text-[110px] font-extrabold tracking-widest text-black/[0.05] select-none -rotate-[24deg]">
            {draft ? 'DRAFT' : 'VOID'}
          </p>
        )}
        <header className="flex flex-wrap items-start justify-between gap-6 border-b-2 border-[#0b6e6e] pb-5">
          <div className="min-w-0 space-y-0.5">
            <h1 className="text-[22px] font-extrabold tracking-tight text-[#0b2a2c]">{org.name}</h1>
            {org.address && <p className="whitespace-pre-line text-[#444]">{org.address}</p>}
            <p className="text-[#444]">{[org.contactPhone, org.contactEmail].filter(Boolean).join(' · ')}</p>
            {org.taxId && <p className="font-semibold">GSTIN: <span className="font-mono">{org.taxId}</span></p>}
          </div>
          <div className="text-right">
            <p className="text-[18px] font-bold uppercase tracking-wide text-[#0b6e6e]">{title}</p>
            <dl className="mt-2 grid grid-cols-[auto_auto] gap-x-4 gap-y-0.5 text-left">
              <dt className="text-[#555]">Invoice no.</dt><dd className="font-mono font-semibold">{inv.number ?? 'Not issued'}</dd>
              {inv.issueDate && <><dt className="text-[#555]">Date</dt><dd>{formatDay(inv.issueDate)}</dd></>}
              {inv.dueDate && <><dt className="text-[#555]">Due</dt><dd>{formatDay(inv.dueDate)}</dd></>}
              {inv.workOrderReference && <><dt className="text-[#555]">Job</dt><dd className="font-mono">{inv.workOrderReference}</dd></>}
            </dl>
          </div>
        </header>

        <section className="mt-5">
          <h2 className="text-[11px] font-bold uppercase tracking-wider text-[#555]">Bill to</h2>
          <p className="mt-1 text-[15px] font-semibold">{billTo.name}</p>
          {billTo.addressLines.map((l) => <p key={l} className="text-[#444]">{l}</p>)}
          {(billTo.phone || billTo.email) && <p className="text-[#444]">{[billTo.phone, billTo.email].filter(Boolean).join(' · ')}</p>}
          {billTo.taxId && <p>GSTIN: <span className="font-mono">{billTo.taxId}</span></p>}
        </section>

        <table className="mt-6 w-full border-collapse tabular-nums">
          <thead>
            <tr className="border-y border-[#ccc] bg-[#f3f6f6] text-left text-[11px] uppercase tracking-wider text-[#444]">
              <th className="px-2 py-2 font-semibold">#</th>
              <th className="px-2 py-2 font-semibold">Description</th>
              <th className="px-2 py-2 text-right font-semibold">Qty</th>
              <th className="px-2 py-2 text-right font-semibold">Rate</th>
              <th className="px-2 py-2 text-right font-semibold">Tax</th>
              <th className="px-2 py-2 text-right font-semibold">Amount</th>
            </tr>
          </thead>
          <tbody>
            {inv.lines.map((l) => (
              <tr key={l.position} className="border-b border-[#e3e3e3] align-top">
                <td className="px-2 py-2 text-[#666]">{l.position}</td>
                <td className="px-2 py-2">{l.description}<span className="block text-[11px] text-[#666]">{l.kind === 'PART' ? 'Part' : l.kind === 'LABOUR' ? 'Labour' : 'Other'}</span></td>
                <td className="px-2 py-2 text-right">{l.quantity}</td>
                <td className="px-2 py-2 text-right">{money(l.unitPrice)}</td>
                <td className="px-2 py-2 text-right">{l.taxRate != null ? `${l.taxRate}%` : '-'}<span className="block text-[11px] text-[#666]">{money(l.lineTax)}</span></td>
                <td className="px-2 py-2 text-right font-medium">{money(l.lineSubtotal + l.lineTax)}</td>
              </tr>
            ))}
          </tbody>
        </table>

        <div className="mt-4 flex justify-end">
          <dl className="grid w-72 grid-cols-[1fr_auto] gap-y-1 tabular-nums">
            <dt className="text-[#555]">Subtotal</dt><dd className="text-right">{money(inv.subtotal)}</dd>
            <dt className="text-[#555]">Tax (GST)</dt><dd className="text-right">{money(inv.taxTotal)}</dd>
            <dt className="border-t border-[#333] pt-1 font-bold">Total</dt><dd className="border-t border-[#333] pt-1 text-right font-bold">{money(inv.total)}</dd>
            {inv.amountPaid > 0 && <><dt className="text-[#555]">Paid</dt><dd className="text-right">{money(inv.amountPaid)}</dd></>}
            {!draft && inv.status !== 'VOID' && <><dt className="font-semibold text-[#0b6e6e]">Balance due</dt><dd className="text-right font-semibold text-[#0b6e6e]">{money(inv.balanceDue)}</dd></>}
          </dl>
        </div>

        {inv.notes && <section className="mt-6"><h2 className="text-[11px] font-bold uppercase tracking-wider text-[#555]">Notes</h2><p className="mt-1 whitespace-pre-line">{inv.notes}</p></section>}
        {org.invoiceNote && <footer className="mt-8 border-t border-[#ddd] pt-3 text-[12px] whitespace-pre-line text-[#444]">{org.invoiceNote}</footer>}
        <p className="mt-6 text-center text-[11px] text-[#777]">This is a computer-generated invoice.</p>
      </article>
    </div>
  )
}
