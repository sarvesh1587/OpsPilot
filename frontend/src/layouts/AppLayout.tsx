import { AirVent, Bell, ChartColumn, Building2, CalendarDays, ClipboardList, Inbox, LayoutDashboard, LogOut, Menu, Package, Receipt, Users, Wrench, X, type LucideIcon } from 'lucide-react'
import { useState } from 'react'
import { NavLink, Outlet } from 'react-router'
import { NotificationBell } from '@/features/notifications/components/NotificationBell'
import { useAuth, useSessionUser } from '@/shared/auth/AuthProvider'
import type { Role } from '@/shared/auth/types'
import { ThemeSwitch } from '@/shared/ui/ThemeSwitch'

interface NavItem {
  to: string
  label: string
  icon: LucideIcon
}

const roleLabel: Record<Role, string> = {
  SUPER_ADMIN: 'Platform admin',
  ADMIN: 'Admin',
  MANAGER: 'Manager',
  TECHNICIAN: 'Technician',
  CUSTOMER: 'Customer',
}

/** Menu per role. Each later screen adds its entry here (and its route in router.tsx). */
// eslint-disable-next-line react-refresh/only-export-components
export function navFor(role: Role): NavItem[] {
  if (role === 'SUPER_ADMIN') return [{ to: '/platform', label: 'Organizations', icon: Building2 }]
  const office = role === 'ADMIN' || role === 'MANAGER'
  return [
    { to: '/app', label: 'Dashboard', icon: LayoutDashboard },
    ...(office
      ? [
          { to: '/app/service-requests', label: 'Service requests', icon: Inbox },
          { to: '/app/work-orders', label: 'Work orders', icon: ClipboardList },
          { to: '/app/schedule', label: 'Schedule', icon: CalendarDays },
          { to: '/app/customers', label: 'Customers', icon: Building2 },
          { to: '/app/assets', label: 'Equipment', icon: AirVent },
          { to: '/app/inventory', label: 'Inventory', icon: Package },
          { to: '/app/invoices', label: 'Invoices', icon: Receipt },
          { to: '/app/reports', label: 'Reports', icon: ChartColumn },
          { to: '/app/employees', label: 'Employees', icon: Users },
        ]
      : []),
    ...(role === 'TECHNICIAN'
      ? [
          { to: '/app/technician/jobs', label: 'My jobs', icon: Wrench },
          { to: '/app/technician/schedule', label: 'My schedule', icon: CalendarDays },
        ]
      : []),
    ...(role === 'CUSTOMER'
      ? [
          { to: '/app/portal/requests', label: 'Service requests', icon: Inbox },
          { to: '/app/portal/work-orders', label: 'Visits', icon: ClipboardList },
          { to: '/app/portal/equipment', label: 'Equipment', icon: Wrench },
          { to: '/app/portal/invoices', label: 'Invoices', icon: Receipt },
        ]
      : []),
    { to: '/app/notifications', label: 'Notifications', icon: Bell },
  ]
}

const linkClass = ({ isActive }: { isActive: boolean }) =>
  `flex items-center gap-3 rounded-md px-3 py-2 text-sm font-medium ${
    isActive ? 'bg-primary-soft text-primary' : 'text-fg hover:bg-surface-2'
  }`

/**
 * One responsive shell for every role: sidebar on desktop, slide-in menu on phones (technicians work from a phone).
 */
export function AppLayout() {
  const user = useSessionUser()
  const { logout } = useAuth()
  const [menuOpen, setMenuOpen] = useState(false)
  const items = navFor(user.role)
  const home = items[0].to

  const nav = (
    <nav className="space-y-1" aria-label="Main">
      {items.map(({ to, label, icon: Icon }) => (
        <NavLink key={to} to={to} end={to === home} className={linkClass} onClick={() => setMenuOpen(false)}>
          <Icon className="h-4 w-4" aria-hidden /> {label}
        </NavLink>
      ))}
    </nav>
  )

  return (
    <div className="min-h-screen bg-bg text-fg">
      <header className="sticky top-0 z-20 flex h-14 items-center gap-3 border-b border-line bg-surface px-4">
        <button
          className="rounded-md p-2 text-fg-2 hover:bg-surface-2 md:hidden"
          onClick={() => setMenuOpen((o) => !o)}
          aria-label={menuOpen ? 'Close menu' : 'Open menu'}
          aria-expanded={menuOpen}
        >
          {menuOpen ? <X className="h-5 w-5" aria-hidden /> : <Menu className="h-5 w-5" aria-hidden />}
        </button>
        <span className="flex items-center gap-2 font-bold">
          <Wrench className="h-5 w-5 text-primary" aria-hidden /> OpsPilot
        </span>
        <span className="hidden truncate text-sm text-fg-2 sm:block">{user.tenant?.name ?? 'Platform'}</span>
        <div className="ml-auto flex items-center gap-2">
          <ThemeSwitch />
          {user.role !== 'SUPER_ADMIN' && <NotificationBell to="/app/notifications" />}
          <div className="hidden text-right text-sm leading-tight sm:block">
            <div className="font-medium">{user.fullName}</div>
            <div className="text-xs text-fg-2">{roleLabel[user.role]}</div>
          </div>
          <button onClick={() => void logout()} className="rounded-md p-2 text-fg-2 hover:bg-surface-2" aria-label="Sign out">
            <LogOut className="h-5 w-5" aria-hidden />
          </button>
        </div>
      </header>

      <div className="mx-auto flex max-w-6xl">
        <aside className="hidden w-56 shrink-0 p-4 md:block">{nav}</aside>
        {menuOpen && (
          <aside className="fixed inset-x-0 top-14 z-10 border-b border-line bg-surface p-4 shadow md:hidden">{nav}</aside>
        )}
        <main className="min-w-0 flex-1 px-4 py-6">
          <Outlet />
        </main>
      </div>
    </div>
  )
}
