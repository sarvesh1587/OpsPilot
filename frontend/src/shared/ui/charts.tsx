import { useState } from 'react'

export interface Series {
  name: string
  /** CSS colour token: series 1 is always chart-1, series 2 chart-2 (fixed order, never by rank) */
  color: 'var(--chart-1)' | 'var(--chart-2)'
  values: number[]
}

const niceMax = (v: number) => {
  if (v <= 0) return 1
  const p = 10 ** Math.floor(Math.log10(v))
  return [1, 2, 5, 10].map((m) => m * p).find((m) => m >= v) ?? v
}

/**
 * Columns per category (e.g. months), one or two series side by side. Plain SVG on the design tokens: hairline grid,
 * columns at most 24px with a rounded top, one shared y axis from zero. Hovering (or focusing) a category shows its
 * values; the same numbers are always available as a table next to the chart.
 */
export function ColumnChart({ title, categories, series, format, height = 220 }: {
  title: string
  categories: string[]
  series: Series[]
  format: (n: number) => string
  height?: number
}) {
  const [hover, setHover] = useState<number | null>(null)
  const W = 640, H = height, left = 64, right = 8, top = 12, bottom = 28
  const plotW = W - left - right, plotH = H - top - bottom
  const max = niceMax(Math.max(0, ...series.flatMap((s) => s.values)))
  const y = (v: number) => top + plotH - (v / max) * plotH
  const band = plotW / Math.max(categories.length, 1)
  const barW = Math.min(24, (band * 0.7) / series.length)
  const ticks = [0, 0.2, 0.4, 0.6, 0.8, 1].map((t) => t * max)

  return (
    <figure className="space-y-2">
      <figcaption className="flex flex-wrap items-center justify-between gap-2">
        <span className="text-sm font-semibold">{title}</span>
        {series.length > 1 && (
          <span className="flex gap-4 text-xs text-fg-2">
            {series.map((s) => (
              <span key={s.name} className="flex items-center gap-1.5">
                <span className="h-2.5 w-2.5 rounded-sm" style={{ background: s.color }} aria-hidden /> {s.name}
              </span>
            ))}
          </span>
        )}
      </figcaption>
      <div className="relative">
        <svg viewBox={`0 0 ${W} ${H}`} className="h-auto w-full" role="img" aria-label={`${title}. ${categories.map((c, i) => `${c}: ${series.map((s) => `${s.name} ${format(s.values[i] ?? 0)}`).join(', ')}`).join('; ')}`}>
          {ticks.map((t) => (
            <g key={t}>
              <line x1={left} x2={W - right} y1={y(t)} y2={y(t)} stroke="var(--line)" strokeWidth={1} />
              <text x={left - 8} y={y(t)} dy="0.32em" textAnchor="end" fontSize={11} fill="var(--fg-3)" className="tabular">
                {format(t)}
              </text>
            </g>
          ))}
          {categories.map((c, i) => {
            const x0 = left + i * band + (band - barW * series.length - 2 * (series.length - 1)) / 2
            return (
              <g key={c}>
                {hover === i && <rect x={left + i * band} y={top} width={band} height={plotH} fill="var(--surface-2)" />}
                {series.map((s, k) => {
                  const v = s.values[i] ?? 0
                  const h = Math.max(0, y(0) - y(v))
                  const x = x0 + k * (barW + 2)
                  const r = Math.min(4, barW / 2, h)
                  // rounded data end, square at the baseline
                  return h > 0 ? (
                    <path key={s.name} fill={s.color}
                      d={`M${x},${y(0)} V${y(v) + r} Q${x},${y(v)} ${x + r},${y(v)} H${x + barW - r} Q${x + barW},${y(v)} ${x + barW},${y(v) + r} V${y(0)} Z`} />
                  ) : null
                })}
                <text x={left + i * band + band / 2} y={H - 8} textAnchor="middle" fontSize={11} fill="var(--fg-2)">{c}</text>
                {/* hit area: the whole band, bigger than the columns */}
                <rect x={left + i * band} y={top} width={band} height={plotH} fill="transparent"
                  onMouseEnter={() => setHover(i)} onMouseLeave={() => setHover(null)} />
              </g>
            )
          })}
        </svg>
        {hover !== null && (
          <div
            className="pointer-events-none absolute top-2 z-10 rounded-md border border-line bg-surface px-3 py-2 text-xs shadow-lg"
            style={{ left: `${((left + (hover + 0.5) * band) / W) * 100}%`, transform: 'translateX(-50%)' }}
          >
            <div className="mb-1 font-semibold">{categories[hover]}</div>
            {series.map((s) => (
              <div key={s.name} className="flex items-center gap-2 text-fg-2">
                <span className="h-2 w-2 rounded-sm" style={{ background: s.color }} aria-hidden />
                {s.name}: <span className="tabular font-medium text-fg">{format(s.values[hover] ?? 0)}</span>
              </div>
            ))}
          </div>
        )}
      </div>
    </figure>
  )
}

/**
 * Horizontal bars for "how much per thing" (aging buckets, jobs per technician). HTML, not SVG: the labels wrap and
 * stay readable on a phone, and the value is printed as text next to each bar, so nothing depends on colour or hover.
 */
export function BarList({ title, rows }: { title: string; rows: { label: string; value: number; display: string }[] }) {
  const max = Math.max(0, ...rows.map((r) => r.value)) || 1
  return (
    <figure className="space-y-2">
      <figcaption className="text-sm font-semibold">{title}</figcaption>
      <ul className="space-y-2">
        {rows.map((r) => (
          <li key={r.label} className="grid grid-cols-[minmax(6rem,10rem)_1fr_auto] items-center gap-3 text-sm">
            <span className="truncate text-fg-2">{r.label}</span>
            <span className="h-3 rounded-r bg-surface-2">
              <span className="block h-3 rounded-r" style={{ width: `${(r.value / max) * 100}%`, background: 'var(--chart-1)', minWidth: r.value > 0 ? 3 : 0 }} />
            </span>
            <span className="tabular text-right font-medium">{r.display}</span>
          </li>
        ))}
      </ul>
    </figure>
  )
}
