import {
  Building, KeyRound,
  AirVent, Bell, Building2, CalendarDays, ChartColumn, ClipboardList, Home, Inbox, LayoutDashboard, LogOut, Menu,
  FileSignature, MapPinned, Package, Route, Plus, Receipt, RefreshCw, Users, Wrench, X, type LucideIcon,
} from 'lucide-react'
import { Suspense, useState } from 'react'
import { NavLink, Outlet } from 'react-router'
import { NotificationBell } from '@/features/notifications/components/NotificationBell'
import { useAuth, useSessionUser } from '@/shared/auth/AuthProvider'
import type { Role } from '@/shared/auth/types'
import { ThemeSwitch } from '@/shared/ui/ThemeSwitch'
import { ChangePasswordDialog } from '@/shared/auth/ChangePasswordDialog'
import { LoadingPage } from '@/shared/ui/Skeleton'
import { useT } from '@/shared/i18n/i18n'
import { LanguageSwitch } from '@/shared/i18n/LanguageSwitch'
import { CommandPalette, createActions } from '@/features/search/CommandPalette'

interface NavItem {
  to: string
  label: string
  icon: LucideIcon
  /** Short label for the phone tab bar */
  tab?: string
}
interface NavGroup {
  title?: string
  items: NavItem[]
}

const roleLabel: Record<Role, string> = {
  SUPER_ADMIN: 'Platform admin',
  ADMIN: 'Admin',
  MANAGER: 'Manager',
  TECHNICIAN: 'Technician',
  CUSTOMER: 'Customer',
}

/**
 * Menu per role (UI_DESIGN.md section 6). Office and platform: grouped sidebar. Technician and customer use a phone
 * most of the time: the same items become a bottom tab bar there.
 */
// eslint-disable-next-line react-refresh/only-export-components
export function navFor(role: Role): NavGroup[] {
  switch (role) {
    case 'SUPER_ADMIN':
      return [{ items: [{ to: '/platform', label: 'Organizations', icon: Building2 }] }]
    case 'ADMIN':
    case 'MANAGER':
      return [
        { items: [{ to: '/app', label: 'Dashboard', icon: LayoutDashboard }] },
        {
          title: 'Work',
          items: [
            { to: '/app/service-requests', label: 'Service requests', icon: Inbox },
            { to: '/app/work-orders', label: 'Work orders', icon: ClipboardList },
            { to: '/app/schedule', label: 'Schedule', icon: CalendarDays },
            { to: '/app/map', label: 'Map', icon: MapPinned },
            { to: '/app/quotes', label: 'Quotes', icon: FileSignature },
            { to: '/app/contracts', label: 'AMC contracts', icon: RefreshCw },
          ],
        },
        {
          title: 'Customers',
          items: [
            { to: '/app/customers', label: 'Customers', icon: Building2 },
            { to: '/app/assets', label: 'Equipment', icon: AirVent },
          ],
        },
        {
          title: 'Money and stock',
          items: [
            { to: '/app/invoices', label: 'Invoices', icon: Receipt },
            { to: '/app/inventory', label: 'Inventory', icon: Package },
            { to: '/app/reports', label: 'Reports', icon: ChartColumn },
          ],
        },
        {
          title: 'Team',
          items: [
            { to: '/app/employees', label: 'Employees', icon: Users },
            { to: '/app/settings/organization', label: 'Organization', icon: Building },
            { to: '/app/notifications', label: 'Notifications', icon: Bell },
          ],
        },
      ]
    case 'TECHNICIAN':
      return [
        {
          items: [
            { to: '/app', label: 'Today', icon: Home },
            { to: '/app/technician/jobs', label: 'My jobs', icon: Wrench, tab: 'Jobs' },
            { to: '/app/technician/route', label: "Today's route", icon: Route, tab: 'Route' },
            { to: '/app/technician/schedule', label: 'My schedule', icon: CalendarDays, tab: 'Schedule' },
            { to: '/app/notifications', label: 'Notifications', icon: Bell, tab: 'Alerts' },
          ],
        },
      ]
    case 'CUSTOMER':
      return [
        {
          items: [
            { to: '/app', label: 'Home', icon: Home },
            { to: '/app/portal/requests', label: 'Service requests', icon: Inbox, tab: 'Requests' },
            { to: '/app/portal/work-orders', label: 'Visits', icon: ClipboardList },
            // five items at most: the same list is the phone's tab bar. Quotes and contracts sit behind tabs on these pages.
            { to: '/app/portal/invoices', label: 'Invoices and quotes', icon: Receipt, tab: 'Billing' },
            { to: '/app/portal/equipment', label: 'Equipment and contracts', icon: AirVent, tab: 'Equipment' },
          ],
        },
      ]
  }
}

const isOffice = (role: Role) => role === 'ADMIN' || role === 'MANAGER'
const isFieldRole = (role: Role) => role === 'TECHNICIAN' || role === 'CUSTOMER'

/** Dark sidebar link: amber marker on the active page (the design's one use of amber in the chrome). */
const sideLink = ({ isActive }: { isActive: boolean }) =>
  `relative flex items-center gap-3 rounded-md px-3 py-2 text-sm font-medium transition-colors ${
    isActive
      ? 'bg-ink-hover text-ink-fg-active before:absolute before:inset-y-1.5 before:left-0 before:w-[3px] before:rounded-full before:bg-amber'
      : 'text-ink-fg hover:bg-ink-hover hover:text-ink-fg-active'
  }`

const tabLink = ({ isActive }: { isActive: boolean }) =>
  `flex min-h-14 flex-1 flex-col items-center justify-center gap-0.5 text-[11px] font-medium ${
    isActive ? 'text-primary' : 'text-fg-2'
  }`

export function AppLayout() {
  const user = useSessionUser()
  const t = useT()
  const { logout } = useAuth()
  const [menuOpen, setMenuOpen] = useState(false)
  const [passwordOpen, setPasswordOpen] = useState(false)
  const groups = navFor(user.role)
  const items = groups.flatMap((g) => g.items)
  const home = items[0].to
  const field = isFieldRole(user.role)
  const platform = user.role === 'SUPER_ADMIN'
  // Customer portal: the organization's own site feel, so a light top bar with links instead of the dark staff sidebar
  const portal = user.role === 'CUSTOMER'

  const sidebar = (
    <nav aria-label="Main" className="space-y-5">
      {groups.map((g, i) => (
        <div key={g.title ?? i} className="space-y-1">
          {g.title && <p className="px-3 pb-1 text-[11px] font-semibold tracking-wider text-ink-fg/70 uppercase">{t(g.title)}</p>}
          {g.items.map(({ to, label, icon: Icon }) => (
            <NavLink key={to} to={to} end={to === home} className={sideLink}>
              <Icon className="h-4 w-4" strokeWidth={1.75} aria-hidden /> {t(label)}
            </NavLink>
          ))}
        </div>
      ))}
    </nav>
  )

  const brand = (
    <div className="space-y-3 px-1">
      <span className="flex items-center gap-2 font-display text-lg font-bold text-ink-fg-active">
        <Wrench className="h-5 w-5 text-amber" aria-hidden /> OpsPilot
      </span>
      {platform ? (
        <span className="inline-block rounded bg-amber/15 px-2 py-0.5 text-[11px] font-bold tracking-widest text-amber">PLATFORM</span>
      ) : (
        <div className="rounded-md border border-white/10 bg-white/5 px-3 py-2">
          <p className="truncate text-sm font-semibold text-ink-fg-active">{user.tenant?.name}</p>
          <p className="font-mono text-[11px] text-ink-fg">{user.tenant?.code}</p>
        </div>
      )}
    </div>
  )

  return (
    <div className="min-h-screen bg-bg text-fg">
      {/* WCAG 2.4.1: keyboard users can jump past the menu straight to the page */}
      <a href="#main" className="sr-only z-50 rounded-md bg-primary px-4 py-2 text-on-primary focus:not-sr-only focus:fixed focus:top-2 focus:left-2">
        {t('Skip to main content')}
      </a>
      {/* Desktop sidebar (every role); on phones only the office keeps it, as a slide-in menu */}
      <aside className={`fixed inset-y-0 left-0 z-30 hidden w-60 flex-col gap-6 overflow-y-auto bg-ink p-4 ${portal ? '' : 'md:flex'}`}>
        {brand}
        {sidebar}
      </aside>
      {menuOpen && !field && (
        <div className="fixed inset-0 z-40 md:hidden">
          <button className="absolute inset-0 bg-backdrop" aria-label={t('Close menu')} onClick={() => setMenuOpen(false)} />
          <aside
            className="absolute inset-y-0 left-0 flex w-64 flex-col gap-6 overflow-y-auto bg-ink p-4 shadow-xl"
            onClick={(e) => (e.target as HTMLElement).closest('a') && setMenuOpen(false)}
          >
            {brand}
            {sidebar}
          </aside>
        </div>
      )}

      <div className={portal ? '' : 'md:pl-60'}>
        <header className="sticky top-0 z-20 flex h-14 items-center gap-2 border-b border-line bg-surface/90 px-4 backdrop-blur">
          {!field && (
            <button
              className="-ml-2 rounded-md p-2 text-fg-2 hover:bg-surface-2 md:hidden"
              onClick={() => setMenuOpen((o) => !o)}
              aria-label={menuOpen ? t('Close menu') : t('Open menu')}
              aria-expanded={menuOpen}
            >
              {menuOpen ? <X className="h-5 w-5" aria-hidden /> : <Menu className="h-5 w-5" aria-hidden />}
            </button>
          )}
          <span className={`flex min-w-0 items-center gap-2 ${portal ? '' : 'md:hidden'}`}>
            <Wrench className="h-5 w-5 shrink-0 text-primary" aria-hidden />
            <span className="truncate font-display font-bold">{field ? user.tenant?.name : 'OpsPilot'}</span>
          </span>
          {portal && (
            <nav aria-label="Main" className="ml-6 hidden items-center gap-1 md:flex">
              {items.map(({ to, label }) => (
                <NavLink
                  key={to}
                  to={to}
                  end={to === home}
                  className={({ isActive }) =>
                    `rounded-md px-3 py-1.5 text-sm font-medium ${isActive ? 'bg-primary-soft text-primary' : 'text-fg-2 hover:bg-surface-2 hover:text-fg'}`
                  }
                >
                  {t(label)}
                </NavLink>
              ))}
            </nav>
          )}
          {isOffice(user.role) && (
            <div className="flex flex-1 items-center gap-2 md:gap-3">
              <CommandPalette pages={items.map((i) => ({ group: 'Pages', label: i.label, to: i.to }))} />
              <CreateMenu />
            </div>
          )}
          <div className="ml-auto flex items-center gap-1">
            <LanguageSwitch className="px-2" compact />
            <ThemeSwitch />
            {!platform && <NotificationBell to="/app/notifications" />}
            <div className="ml-2 hidden text-right text-sm leading-tight sm:block">
              <div className="font-medium">{user.fullName}</div>
              <div className="text-xs text-fg-2">{t(roleLabel[user.role])}</div>
            </div>
            <button onClick={() => setPasswordOpen(true)} className="rounded-md p-2 text-fg-2 hover:bg-surface-2 hover:text-fg" aria-label={t('Change password')} title={t('Change password')}>
              <KeyRound className="h-5 w-5" aria-hidden />
            </button>
            <ChangePasswordDialog open={passwordOpen} onClose={() => setPasswordOpen(false)} />
            <button onClick={() => void logout()} className="rounded-md p-2 text-fg-2 hover:bg-surface-2 hover:text-fg" aria-label={t('Sign out')}>
              <LogOut className="h-5 w-5" aria-hidden />
            </button>
          </div>
        </header>

        <main id="main" tabIndex={-1} className={`mx-auto outline-none max-w-6xl px-4 py-6 md:px-8 ${field ? 'pb-24 md:pb-6' : ''}`}>
          {/* pages are lazy chunks: show the page skeleton while one downloads, keep the menu usable */}
          <Suspense fallback={<LoadingPage />}>
            <Outlet />
          </Suspense>
        </main>
      </div>

      {/* Technician and customer on a phone: thumb-reach tab bar, 56px targets (UI_DESIGN.md: 48px minimum) */}
      {field && (
        <nav
          aria-label="Main"
          className="fixed inset-x-0 bottom-0 z-30 flex border-t border-line bg-surface/95 pb-[env(safe-area-inset-bottom)] backdrop-blur md:hidden"
        >
          {items.map(({ to, label, tab, icon: Icon }) => (
            <NavLink key={to} to={to} end={to === home} className={tabLink}>
              <Icon className="h-5 w-5" strokeWidth={1.75} aria-hidden />
              {t(tab ?? label)}
            </NavLink>
          ))}
        </nav>
      )}
    </div>
  )
}

/** The one "+ Create" button (UI_DESIGN.md: top bar holds search, Create, notifications and user menu). */
function CreateMenu() {
  const [open, setOpen] = useState(false)
  return (
    <div className="relative" onBlur={(e) => !e.currentTarget.contains(e.relatedTarget) && setOpen(false)}>
      <button
        type="button"
        onClick={() => setOpen((o) => !o)}
        aria-expanded={open}
        aria-haspopup="menu"
        className="inline-flex h-9 items-center gap-1.5 rounded-md bg-primary px-2.5 text-sm font-semibold text-on-primary hover:bg-primary-hover sm:px-3"
      >
        <Plus className="h-4 w-4" aria-hidden /> <span className="hidden sm:inline">Create</span>
        <span className="sr-only sm:hidden">Create</span>
      </button>
      {open && (
        <div role="menu" className="absolute left-0 top-11 z-40 w-56 rounded-[10px] border border-line bg-surface p-1 shadow-lg">
          {createActions.map((a) => (
            <NavLink
              key={a.to}
              to={a.to}
              role="menuitem"
              onClick={() => setOpen(false)}
              className="block rounded-md px-3 py-2 text-sm text-fg hover:bg-surface-2"
            >
              {a.label}
            </NavLink>
          ))}
        </div>
      )}
    </div>
  )
}
