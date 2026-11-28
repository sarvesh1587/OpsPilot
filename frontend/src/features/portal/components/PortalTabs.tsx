import { NavLink } from 'react-router'

/** Two related customer pages behind one menu item (the phone tab bar holds five items at most). */
export function PortalTabs({ tabs }: { tabs: { to: string; label: string }[] }) {
  return (
    <nav aria-label="Section" className="flex gap-1 rounded-lg bg-surface-2 p-1 text-sm font-medium">
      {tabs.map((t) => (
        <NavLink key={t.to} to={t.to} end className={({ isActive }) => `flex-1 rounded-md px-3 py-2 text-center ${isActive ? 'bg-surface shadow-sm' : 'text-fg-2 hover:text-fg'}`}>
          {t.label}
        </NavLink>
      ))}
    </nav>
  )
}

export const billingTabs = [{ to: '/app/portal/invoices', label: 'Invoices' }, { to: '/app/portal/quotes', label: 'Quotes' }]
export const equipmentTabs = [{ to: '/app/portal/equipment', label: 'Equipment' }, { to: '/app/portal/contracts', label: 'Contracts' }]
