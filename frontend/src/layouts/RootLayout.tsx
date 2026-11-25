import { Wrench } from 'lucide-react'
import { NavLink, Outlet } from 'react-router'

const linkClass = ({ isActive }: { isActive: boolean }) =>
  isActive ? 'font-semibold text-blue-600' : 'text-slate-600 hover:text-slate-900'

/** Temporary shell for Milestone 0. Replaced by role-specific layouts later. */
export function RootLayout() {
  return (
    <div className="min-h-screen bg-slate-50 text-slate-900">
      <header className="border-b border-slate-200 bg-white">
        <nav className="mx-auto flex max-w-4xl items-center gap-6 px-4 py-3">
          <span className="flex items-center gap-2 text-lg font-bold">
            <Wrench className="h-5 w-5 text-blue-600" aria-hidden />
            OpsPilot
          </span>
          <NavLink to="/" end className={linkClass}>
            Home
          </NavLink>
          <NavLink to="/about" className={linkClass}>
            About
          </NavLink>
        </nav>
      </header>
      <main className="mx-auto max-w-4xl px-4 py-8">
        {/* <Outlet /> renders whichever child route matches the URL */}
        <Outlet />
      </main>
    </div>
  )
}
