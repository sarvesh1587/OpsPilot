import type { Line } from '@/features/billing/api/invoiceSchemas'
import { formatMoney } from '@/shared/money'

/**
 * Invoice lines and totals exactly as the server computed them (D-038). Used by staff and portal.
 * Phones get one card per line; wider screens a table. Totals sit outside both so they are never scrolled away.
 */
export function InvoiceLines({ lines, currency, subtotal, taxTotal, total }: { lines: Line[]; currency: string; subtotal: number; taxTotal: number; total: number }) {
  const m = (n: number) => formatMoney(n, currency)
  const tax = (l: Line) => (l.taxRate ? `${l.taxRate}%` : '–')
  return (
    <section className="rounded-lg border border-slate-200 bg-white text-sm" aria-label="Invoice lines">
      <ul className="divide-y divide-slate-100 sm:hidden">
        {lines.map((l) => (
          <li key={l.position} className="space-y-0.5 px-4 py-3">
            <div className="flex justify-between gap-3">
              <span className="font-medium">{l.description}</span>
              <span className="whitespace-nowrap">{m(l.lineSubtotal)}</span>
            </div>
            <div className="text-slate-500">
              {l.quantity} × {m(l.unitPrice)} · tax {tax(l)} · {l.kind.toLowerCase()}
            </div>
          </li>
        ))}
      </ul>
      <table className="hidden w-full sm:table">
        <thead className="border-b border-slate-200 bg-slate-50 text-left text-slate-600">
          <tr>
            <th className="px-3 py-2 font-medium">Item</th>
            <th className="px-3 py-2 text-right font-medium">Qty</th>
            <th className="px-3 py-2 text-right font-medium">Price</th>
            <th className="px-3 py-2 text-right font-medium">Tax</th>
            <th className="px-3 py-2 text-right font-medium">Amount</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-slate-100">
          {lines.map((l) => (
            <tr key={l.position}>
              <td className="px-3 py-2">
                {l.description} <span className="text-xs text-slate-500">{l.kind.toLowerCase()}</span>
              </td>
              <td className="px-3 py-2 text-right">{l.quantity}</td>
              <td className="px-3 py-2 text-right">{m(l.unitPrice)}</td>
              <td className="px-3 py-2 text-right">{tax(l)}</td>
              <td className="px-3 py-2 text-right">{m(l.lineSubtotal)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <dl className="space-y-1 border-t border-slate-200 px-4 py-3">
        <div className="flex justify-between text-slate-600"><dt>Subtotal</dt><dd>{m(subtotal)}</dd></div>
        <div className="flex justify-between text-slate-600"><dt>Tax</dt><dd>{m(taxTotal)}</dd></div>
        <div className="flex justify-between font-semibold"><dt>Total</dt><dd>{m(total)}</dd></div>
      </dl>
    </section>
  )
}
