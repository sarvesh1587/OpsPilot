import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { toProblem } from '@/shared/api/problem'
import { Alert } from '@/shared/ui/forms'
import { Pager, StatusBadge } from '@/shared/ui/overlay'
import { LoadingPage, LoadingRows } from '@/shared/ui/Skeleton'
import { every, useMyContract, useMyContracts } from './api'
import { ContractFacts, VisitList } from './ContractParts'
import { equipmentTabs, PortalTabs } from '@/features/portal/components/PortalTabs'
import { t } from '@/shared/i18n/i18n'

export function PortalContractsPage() {
  const [page, setPage] = useState(0)
  const { data, isPending, isError, error } = useMyContracts(page)
  return (
    <div className="space-y-4">
      <PortalTabs tabs={equipmentTabs} />
      <div>
        <h1 className="text-2xl font-bold">{t('Maintenance contracts')}</h1>
        <p className="text-sm text-fg-2">{t('Your AMC contracts and their visits. We plan each visit before it is due.')}</p>
      </div>
      {isPending && <LoadingRows />}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && data.content.length === 0 && <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-6 py-10 text-center text-fg-2">{t('No contracts.')}</p>}
      <ul className="divide-y divide-line rounded-lg border border-line bg-surface empty:hidden">
        {data?.content.map((c) => (
          <li key={c.id}>
            <Link to={`/app/portal/contracts/${c.id}`} className="flex flex-wrap items-center gap-x-3 gap-y-1 px-4 py-3 text-sm hover:bg-surface-2">
              <span className="min-w-0 flex-1">
                <span className="block font-medium">{c.title}</span>
                <span className="block text-fg-2">{c.reference} · {every(c.intervalMonths).toLowerCase()} · {t('until')} {c.endDate}</span>
              </span>
              {c.nextVisitDate && <span className="text-fg-2">{t('next visit')} {c.nextVisitDate}</span>}
              <StatusBadge status={c.status} />
            </Link>
          </li>
        ))}
      </ul>
      {data && <Pager page={page} totalPages={data.page.totalPages} onChange={setPage} />}
    </div>
  )
}

export function PortalContractPage() {
  const { id = '' } = useParams()
  const { data: c, isPending, isError, error } = useMyContract(id)
  if (isPending) return <LoadingPage />
  if (isError) return <Alert tone="error">{toProblem(error).status === 404 ? t('Contract not found.') : toProblem(error).detail}</Alert>
  return (
    <div className="max-w-2xl space-y-4">
      <Link to="/app/portal/contracts" className="text-sm text-primary hover:underline">← Contracts</Link>
      <div>
        <p className="text-sm text-fg-2">{c.reference}</p>
        <h1 className="text-2xl font-bold">{c.title}</h1>
        <p className="mt-1"><StatusBadge status={c.status} /></p>
      </div>
      <ContractFacts c={c} />
      <VisitList c={c} linkTo={(w) => `/app/portal/work-orders/${w}`} />
    </div>
  )
}
