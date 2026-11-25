import { BackendStatusCard } from '@/features/system/components/BackendStatusCard'

export function HomePage() {
  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-3xl font-bold">OpsPilot</h1>
        <p className="mt-1 text-slate-600">
          Multi-tenant field service management platform. Milestone 0: foundation.
        </p>
      </div>
      <BackendStatusCard />
    </div>
  )
}
