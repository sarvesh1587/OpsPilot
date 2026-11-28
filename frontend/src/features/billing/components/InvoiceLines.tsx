import type { Line } from '@/features/billing/api/invoiceSchemas'
import { formatMoney } from '@/shared/money'
import { t } from '@/shared/i18n/i18n'

/**
 * Invoice lines and totals exactly as the server computed them (D-038). Used by staff and portal.
 * Phones get one card per line; wider screens a table. Totals sit outside both so they are never scrolled away.
 */
export function InvoiceLines({ lines, currency, subtotal, taxTotal, total }: { lines: Line[]; currency: string; subtotal: number; taxTotal: number; total: number }) {
  const m = (n: number) => formatMoney(n, currency)
  const tax = (l: Line) => (l.taxRate ? `${l.taxRate}%` : '–')
  return (
    <section className="rounded-lg border border-line bg-surface text-sm" aria-label={t('Invoice lines')}>
      <ul className="divide-y divide-line sm:hidden">
        {lines.map((l) => (
          <li key={l.position} className="space-y-0.5 px-4 py-3">
            <div className="flex justify-between gap-3">
              <span className="font-medium">{l.description}</span>
              <span className="whitespace-nowrap">{m(l.lineSubtotal)}</span>
            </div>
            <div className="text-fg-2">
              {l.quantity} × {m(l.unitPrice)} · tax {tax(l)} · {l.kind.toLowerCase()}
            </div>
          </li>
        ))}
      </ul>
      <table className="hidden w-full sm:table">
        <thead className="border-b border-line bg-surface-2 text-left text-fg-2">
          <tr>
            <th className="px-3 py-2 font-medium">{t('Item')}</th>
            <th className="px-3 py-2 text-right font-medium">{t('Qty')}</th>
            <th className="px-3 py-2 text-right font-medium">{t('Price')}</th>
            <th className="px-3 py-2 text-right font-medium">{t('Tax')}</th>
            <th className="px-3 py-2 text-right font-medium">{t('Amount')}</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-line">
          {lines.map((l) => (
            <tr key={l.position}>
              <td className="px-3 py-2">
                {l.description} <span className="text-xs text-fg-2">{l.kind.toLowerCase()}</span>
              </td>
              <td className="px-3 py-2 text-right">{l.quantity}</td>
              <td className="px-3 py-2 text-right">{m(l.unitPrice)}</td>
              <td className="px-3 py-2 text-right">{tax(l)}</td>
              <td className="px-3 py-2 text-right">{m(l.lineSubtotal)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <dl className="space-y-1 border-t border-line px-4 py-3">
        <div className="flex justify-between text-fg-2"><dt>{t('Subtotal')}</dt><dd>{m(subtotal)}</dd></div>
        <div className="flex justify-between text-fg-2"><dt>{t('Tax')}</dt><dd>{m(taxTotal)}</dd></div>
        <div className="flex justify-between font-semibold"><dt>{t('Total')}</dt><dd>{m(total)}</dd></div>
      </dl>
    </section>
  )
}
