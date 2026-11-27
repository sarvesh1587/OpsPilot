/**
 * Grey placeholder in the shape of what is coming (a list of rows or a detail page), instead of a "Loading…" line
 * that makes the page jump when data arrives. Screen readers hear one "Loading" via role="status".
 */
export function LoadingRows({ rows = 4 }: { rows?: number }) {
  return (
    <div role="status" aria-label="Loading" className="divide-y divide-line overflow-hidden rounded-[10px] border border-line bg-surface">
      {Array.from({ length: rows }, (_, i) => (
        <div key={i} className="flex items-center gap-4 px-4 py-3">
          <div className="flex-1 space-y-2">
            <div className="h-3.5 w-1/2 animate-pulse rounded bg-surface-2" />
            <div className="h-3 w-1/3 animate-pulse rounded bg-surface-2" />
          </div>
          <div className="h-5 w-16 animate-pulse rounded-full bg-surface-2" />
        </div>
      ))}
    </div>
  )
}

export function LoadingPage() {
  return (
    <div role="status" aria-label="Loading" className="space-y-5">
      <div className="space-y-2">
        <div className="h-3 w-24 animate-pulse rounded bg-surface-2" />
        <div className="h-7 w-2/3 max-w-md animate-pulse rounded bg-line" />
      </div>
      <div className="h-28 animate-pulse rounded-[10px] border border-line bg-surface" />
      <div className="h-16 animate-pulse rounded-[10px] border border-line bg-surface" />
    </div>
  )
}
