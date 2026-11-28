import { formatMoney } from '@/shared/money'
import type { Quote } from './api'

/** Quote lines and totals as the server computed them (same rounding as invoices, D-038). */
export function QuoteLinesTable({ q }: { q: Quote }) {
  const m = (n: number) => formatMoney(n, q.currency)
  return (
    <section className="rounded-lg border border-line bg-surface text-sm" aria-label="Quote lines">
      <ul className="divide-y divide-line">
        {q.lines.map((l) => (
          <li key={l.position} className="flex flex-wrap justify-between gap-x-3 gap-y-0.5 px-4 py-3">
            <span className="min-w-0 flex-1">
              <span className="block font-medium">{l.description}</span>
              <span className="block text-fg-2">
                {l.quantity} × {m(l.unitPrice)}{l.taxRate ? ` · tax ${l.taxRate}%` : ''}
              </span>
            </span>
            <span className="whitespace-nowrap">{m(l.lineSubtotal)}</span>
          </li>
        ))}
      </ul>
      <dl className="space-y-1 border-t border-line px-4 py-3">
        <div className="flex justify-between text-fg-2"><dt>Subtotal</dt><dd>{m(q.subtotal)}</dd></div>
        <div className="flex justify-between text-fg-2"><dt>Tax</dt><dd>{m(q.taxTotal)}</dd></div>
        <div className="flex justify-between text-base font-semibold"><dt>Total</dt><dd>{m(q.total)}</dd></div>
      </dl>
    </section>
  )
}
