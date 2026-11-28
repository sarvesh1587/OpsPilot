import { Link } from 'react-router'
import { useMyAssets } from '@/features/portal/api/portal'
import { toProblem } from '@/shared/api/problem'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { todayIn } from '@/shared/time'
import { Alert } from '@/shared/ui/forms'
import { StatusBadge } from '@/shared/ui/overlay'
import { LoadingRows } from '@/shared/ui/Skeleton'
import { equipmentTabs, PortalTabs } from './PortalTabs'
import { t } from '@/shared/i18n/i18n'

export function PortalEquipmentPage() {
  const tz = useTimeZone()
  const today = todayIn(tz)
  const { data, isPending, isError, error } = useMyAssets()
  return (
    <div className="space-y-4">
      <PortalTabs tabs={equipmentTabs} />
      <div>
        <h1 className="text-2xl font-bold">{t('Your equipment')}</h1>
        <p className="text-sm text-fg-2">{t('What we look after for you. Something wrong?')} <Link to="/app/portal/requests/new" className="text-primary hover:underline">{t('Send a request')}</Link>.</p>
      </div>
      {isPending && <LoadingRows />}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && data.length === 0 && <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-6 py-10 text-center text-fg-2">{t('No equipment registered yet.')}</p>}
      <ul className="grid gap-3 sm:grid-cols-2">
        {data?.map((a) => (
          <li key={a.id} className="space-y-1 rounded-lg border border-line bg-surface p-4 text-sm">
            <div className="flex items-start justify-between gap-2">
              <span className="font-semibold">{a.name}</span>
              {a.status !== 'ACTIVE' && <StatusBadge status={a.status} />}
            </div>
            <p className="text-fg-2">{[a.category, a.manufacturer, a.model].filter(Boolean).join(' · ')}</p>
            {a.location && <p className="text-fg-2">{a.location}</p>}
            {a.serialNumber && <p className="text-fg-2">S/N {a.serialNumber}</p>}
            {a.warrantyExpiresOn && (
              <p className={a.warrantyExpiresOn < today ? 'text-fg-2' : 'text-success-fg'}>
                Warranty {a.warrantyExpiresOn < today ? 'ended' : 'until'} {a.warrantyExpiresOn}
              </p>
            )}
          </li>
        ))}
      </ul>
    </div>
  )
}
