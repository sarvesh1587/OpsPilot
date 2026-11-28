import { NavLink } from 'react-router'
import { t } from '@/shared/i18n/i18n'

/** Two related customer pages behind one menu item (the phone tab bar holds five items at most). */
export function PortalTabs({ tabs }: { tabs: { to: string; label: string }[] }) {
  return (
    <nav aria-label={t('Section')} className="flex gap-1 rounded-lg bg-surface-2 p-1 text-sm font-medium">
      {tabs.map((tab) => (
        <NavLink key={tab.to} to={tab.to} end className={({ isActive }) => `flex-1 rounded-md px-3 py-2 text-center ${isActive ? 'bg-surface shadow-sm' : 'text-fg-2 hover:text-fg'}`}>
          {t(tab.label)}
        </NavLink>
      ))}
    </nav>
  )
}

export const billingTabs = [{ to: '/app/portal/invoices', label: 'Invoices' }, { to: '/app/portal/quotes', label: 'Quotes' }]
export const equipmentTabs = [{ to: '/app/portal/equipment', label: 'Equipment' }, { to: '/app/portal/contracts', label: 'Contracts' }]
