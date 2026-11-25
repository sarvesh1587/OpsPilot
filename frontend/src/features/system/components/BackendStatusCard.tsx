import { CircleCheck, CircleX, LoaderCircle } from 'lucide-react'
import { usePing } from '@/features/system/api/ping'

/** Shows whether the frontend can reach the Spring Boot backend. */
export function BackendStatusCard() {
  const { data, isPending, isError, error } = usePing()

  return (
    <section className="rounded-lg border border-slate-200 bg-white p-5 shadow-sm">
      <h2 className="mb-3 text-sm font-semibold uppercase tracking-wide text-slate-500">
        Backend connection
      </h2>

      {isPending && (
        <p className="flex items-center gap-2 text-slate-600">
          <LoaderCircle className="h-5 w-5 animate-spin" aria-hidden /> Checking…
        </p>
      )}

      {isError && (
        <p className="flex items-center gap-2 text-red-600" data-testid="backend-status">
          <CircleX className="h-5 w-5" aria-hidden /> Backend unreachable: {error.message}
        </p>
      )}

      {data && (
        <p className="flex items-center gap-2 text-green-700" data-testid="backend-status">
          <CircleCheck className="h-5 w-5" aria-hidden />
          {data.service} is {data.status} (server time {data.timestamp})
        </p>
      )}
    </section>
  )
}
